/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.algebra.rewrite.plan;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.rewrite.InstPattern;
import studio.phaseshift.metatron.algebra.rewrite.LocationResolver;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.algebra.Law.Helper.declares;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter.Helper.carriers;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter.Helper.contracts;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Partitioner.Helper.written;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Shard — the distribution rule's emitter, the one body behind {@code law_shard}. It lowers a plan onto a chain over one
 * immutable {@link Env} snapshot: guard on the connected peers, match the chain structure, locate the multiplicity to factor,
 * emit the layout — a {@code branch} whose lanes hold the seed or its parts, or the {@code partition} a computed bag is
 * dealt by, {@code hash()} its partition function — and leave everything else where it stood.
 *
 * <p><b>Every cut plans the run before it.</b> A chain may fold more than once: {@code a.r.b.s} has two cuts, {@code r}
 * and {@code s}, and each plans the floatable run before it without reaching back past the cut before. A run ships
 * through its own branch, and its cut's combiner brings the computation home, where the next run starts (the run
 * between two cuts, {@link Span.Kind#BETWEEN}). One application plans every cut.
 *
 * <p><b>The partitions are one funnel.</b> A distribution factors an index set over its places: the seed's point
 * ({@code p()} instances, the initial value's members), a run's span range ({@code s()} instances, the unrolls
 * {@code a^[m,n] = Σ a^k}) and a run instruction's point ({@code p()} copies, {@code a{p} = a + … + a}) are index sets,
 * and a lane's program is the chain with its share projected onto it — {@code start(part)} projects the members,
 * {@code {p,q}step} the unrolls, {@code step{k}} the copies. A lane may carry more than one projection. v1 factors one
 * axis per run: the seed first, the run's span range or point when the seed is one obj. A fold answers one obj, so the
 * run after a cut factors its span range or point, with that obj copied to every lane.
 *
 * <p><b>A prefix the combiner respects joins the cut.</b> A select keeping the first k positions right after a fold
 * whose combiner is {@link Law#causal} ships with the fold: {@code order(s)==[_]{k}} runs in every lane and
 * {@code kmerge(s)==[_]{k}} at home, so each lane sends at most k members. The combiner of the longer cut is the
 * combiner's own law at work, {@code combiner(r·t) = combiner(r)·t}, and no instruction declares it (menu entry K).
 *
 * <p><b>The lane's budget is stated on its first instruction</b> ({@code ?hop}, {@code 0} at a leaf), so the metadata
 * is where a human and a re-planning peer read it. A copied instruction carries no budget of its own: both written forms
 * ({@code hop} and the deprecated {@code hops}) are stripped as the lane is written, or a peer handed a lane would
 * re-plan with the root's height.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class Shard {

    private static final Logger log = LoggerFactory.getLogger(Shard.class);

    /**
     * the floatable form, of which a run is made (Thm 6)
     */
    private static final InstPattern FLOATS = InstPattern.law(Law.floatable);

    private Shard() {
        // do nothing
    }

    /**
     * A LONE MACHINE DOES NOT FAN OUT — unless the decision states its own place set, whose HOME lane is the lanes case
     * ({@code ?place=[{4}local]}: a peerless machine shards), or names a machine it knows ({@code //host}). PEERS ARE
     * EXPLICIT (Marko, 2026-11-23): the roster is knowledge, not reach, so a machine nothing connected is never a
     * candidate on its own; a program that wants peers connects them. One rule, read by {@link #apply} off its snapshot
     * and by the pool off the peer map before any snapshot is taken (mInstSet's law_shard).
     * <p>
     * A PEER NO LANE CAN BE DEALT TO LEAVES THE MACHINE LONE: one that carries no host (an accepted session, with no
     * address to connect back) or whose client serves none of what a shipped route needs (the web's gateways,
     * {@code http_client}, serve {@code to} but no {@code eval}) is no place {@link LocationResolver} resolves, so
     * planning over it declines at every cut. Only the declared half of {@link LocationResolver#serves} is read here, a
     * map read: whether a connect is online is asked when the plan resolves its places. Four of the stock boots
     * (boot.mtron, dev.mtron, docker.boot.mtron, agent-ide.boot.mtron) connect both gateways, so a machine with them
     * and nothing else planned every chain on every pass, and declined (2026-11-25: a third of a rewrite's samples).
     */
    public static boolean lone(final Rec peers, final Code code) {
        return code.insts().stream().noneMatch(inst -> inst.tid().hasQ(PLACE))
                && peers.values().noneMatch(peer -> peer.isRec() && peer.asRec().at(uri(HOST)).isUri()
                && Placement.Structure.TREE.inst().stream().allMatch(inst -> Network.Helper.overrideIn(peer.asRec().at(uri(CLIENT)), inst).isObjInst()));
    }

    /**
     * A LANE CARRIES A READ ONLY AS ITS ADDRESS (Marko, 2026-11-28). from() is read where it runs, so a run whose
     * argument reads stays home. A read in an argument whose literal address names a machine, a //name this machine's
     * prefix table binds or a scheme and a host, each term of a sum alike, is the same read at every place once its
     * names are this machine's, so the planner is handed pure_from of its aligned address and the run may float. So is a
     * read of a placed data set, the sum of its parts, and an alias of either, the read it names (terms). The chain's own
     * instructions keep their reads, as the source placement reads them, and any other relative or rooted address, or a
     * name no row binds, stays from().
     */
    public static Code pureReads(final Code code) {
        return MCode.of(code.insts().stream().map(Shard::argsRead).toList(), code.tid(), code.vid());
    }

    private static Inst argsRead(final Inst inst) {
        if (!inst.args().isLst())
            return inst;
        final Lst args = inst.args().asLst();
        return inst.args(lst(args.lstValue().stream().map(Shard::pureRead).toList(), args.tid(), args.vid()));
    }

    private static Obj pureRead(final Obj arg) {
        if (arg.isInst())
            return pureInst(arg.asInst());
        if (!arg.isCode())
            return arg;
        final Code code = arg.asCode();
        return MCode.of(code.insts().stream().map(Shard::pureInst).toList(), code.tid(), code.vid());
    }

    private static Inst pureInst(final Inst inst) {
        if (FROM_INST_TID.equals(inst.tid().basePath()) && inst.args().isLst() && 1 == inst.args().asLst().lstValue().size()
                && inst.arg(0).isUri() && !written(inst.arg(0).uriValue()).hasTemplates()
                // a uri holding copies its address could not take (Space.Helper.folded) is read at home, counted there
                && inst.arg(0).c().isOne()) {
            final StructureCompiler structure = Machine.current().compiler().structure();
            final List<fURI> terms = structure.apply(inst.arg(0)).asRec().atDirect(PARTS).lstValue().stream()
                    .map(part -> part.asRel().secondDirect().uriValue())
                    .toList();
            // ... and a copy at every place reads the same wherever it is read, as its route states:
            // bound by its path, each lane reads its own place's copy
            if (!terms.isEmpty() && terms.stream().allMatch(term -> term.hasScheme() && term.hasHost() && 1 == term.splitByAuthority().size()
                    || !term.hasHost() && structure.assigner().route(term).isUri()))
                return instB(PURE_FROM_INST_TID, lst(uri(fURI.Helper.sum(terms.stream()))));
        }
        return argsRead(inst);
    }

    /**
     * A LAYOUT A PLANNER MADE STATES ITS LANES' HOP BUDGET, where {@link #hop} and {@link Bsp} write it: a remote
     * lane's on its target ({@code cut(<p?hop=n>, …)}, a route {@code <p?hop=n> => …}) and a home lane's on its head
     * ({@code start(part)?hop=n}). A layout the program writes states none. Read off the layout's routes as written,
     * where {@link BranchInst#lanes} would refuse a retired query here rather than where the layout runs.
     */
    static boolean planned(final Inst layout) {
        return layout.args().<Obj>elements().anyMatch(Shard::statesHop);
    }

    /**
     * whether a route of a layout, or a lane it holds, states a hop budget: a target, a lane's head, or a route found in
     * a table of routes (a partition's deal holds its routes under the hash that places them)
     */
    private static boolean statesHop(final Obj route) {
        if (route.isUri())
            return route.uriValue().hasQ(HOP);
        if (route.isRel())
            return statesHop(route.asRel().first()) || statesHop(route.asRel().second());
        if (route.isRec() || route.isLst() || route.isObjs())
            return route.<Obj>elements().anyMatch(Shard::statesHop);
        if (!route.isCall() || route.asCall().insts().isEmpty())
            return false;
        final Inst head = route.asCall().insts().getFirst();
        return head.tid().hasQ(HOP) || (CUT_INST_TID.equals(head.tid().basePath()) && statesHop(head.arg(0)));
    }

    /**
     * WHERE THIS MACHINE'S PLAN ENDS: the first instruction that changes the current machine ({@link Law#nomadic}:
     * move, push, pop, cut), or -1. The nomadic extractor leaves a cut last, or before the explain() or profile() that
     * analyze the chain at home (Marko, 2026-11-24), so a cut can stand inside a run this rule would ship, and copied
     * into lanes its machine change would run at every peer. No run of a statement starts past its return home
     * ({@link machInstSet.Helper#returnHome}), which {@link #apply} reads once the statement is split from the others.
     */
    public static int departure(final List<Inst> insts) {
        final List<fURI> nomadic = Law.Helper.claimants(Law.nomadic).stream().map(term -> term.tid().basePath()).toList();
        for (int i = 0; i < insts.size(); i++)
            if (nomadic.contains(insts.get(i).tid().basePath()))
                return i;
        return -1;
    }

    /**
     * WHERE THE STATEMENTS OF A CHAIN START, its size last: ';' writes a boundary as an end() followed by an initial
     * form (mParser.startAfterEnd), read off the {@code contracts} the chain's typing resolved. law_shard plans each
     * statement alone ({@link #apply}), and law_bsp reads a repeat's return home in its own ({@link Bsp#apply}).
     */
    static List<Integer> statements(final List<Inst> insts, final List<Inst> contracts) {
        return Stream.of(Stream.of(0), IntStream.range(1, insts.size())
                        .filter(i -> END_INST_TID.equals(insts.get(i - 1).tid().basePath())
                                && null != contracts.get(i) && contracts.get(i).isInitial())
                        .boxed(), Stream.of(insts.size()))
                .flatMap(bound -> bound)
                .toList();
    }

    /**
     * The one body (§12.1): {@code apply(plan, env) = locate → resolve → emit}, over one immutable {@link Env}
     * snapshot of the peers, and the structure compiler supplies each read's placed terms from the machine's bindings, prefixes, and routes. The chain is traversed cut by cut, and each cut's run is emitted
     * ({@link #emit}) or left as written.
     */
    public static Code apply(final Plan plan, final Code code, final Env env) {
        // A CHAIN A PLANNER LAID OUT IS PLANNED: the fixpoint hands this rule every layout it emitted (planned), and one
        // application plans every cut, so such a layout holds nothing left to plan. What it kept home before that layout
        // it kept for what follows it, which planning that stretch alone would not see: a pager before a step that does
        // not float stays home, and alone it floats.
        if (code.insts().stream().anyMatch(inst -> BranchInst.isLayout(inst) && planned(inst)))
            return code;
        // A MACHINE CHANGE ENDS WHAT IS PLANNED HERE (departure): the tail is the cut's argument, compiled where it
        // is received, and the cut and the explain() or profile() after it stay as written. This machine plans the stretch
        // before it
        final int departs = departure(code.insts());
        if (0 == departs)
            return code;
        if (0 < departs) {
            final Code here = apply(plan, code(new ArrayList<>(code.insts().subList(0, departs))), env);
            if (here.insts().equals(code.insts().subList(0, departs)))
                return code;
            final List<Inst> relocated = new ArrayList<>(here.insts());
            relocated.addAll(code.insts().subList(departs, code.insts().size()));
            return code(relocated);
        }
        // A LAYOUT THE PROGRAM WRITES IS KEPT, AND THE PLAN STARTS AGAIN AFTER IT (Marko, 2026-12-19: "keep the layout
        // prior, then compute a new one from there"): a branch by place routes its lanes where their cuts carry them
        // (BranchInst#isLayout), so it stays as written, and planning around it would wrap it in another. The stretch
        // before it is planned as a chain of its own, so a layout later in the chain no longer leaves the placed read
        // before it at home, and so is the stretch after it, which starts from what the layout's lanes merged.
        final int layout = IntStream.range(0, code.insts().size())
                .filter(i -> BranchInst.isLayout(code.insts().get(i)))
                .findFirst().orElse(-1);
        if (0 <= layout) {
            final List<Inst> planned = new ArrayList<>(apply(plan, code(new ArrayList<>(code.insts().subList(0, layout))), env).insts());
            planned.add(code.insts().get(layout));
            planned.addAll(apply(plan, code(new ArrayList<>(code.insts().subList(layout + 1, code.insts().size()))), env).insts());
            return planned.equals(code.insts()) ? code : code(planned);
        }
        // a lone machine does not fan out (lone)
        if (lone(env.peers(), code))
            return code;
        final List<Inst> insts = code.insts();
        // THE SEED IS THE INITIAL FORM (dom {0}) at the head of the chain, read off the contract the chain's own typing
        // resolved it to — never off its name — or AN ADDRESSED READ (B, C): a from whose address names the machines
        // that hold what it reads (owners)
        final List<Inst> contracts = 2 > insts.size() ? List.of() : contracts(code);
        if (contracts.isEmpty())
            return code;
        // A STATEMENT IS PLANNED ALONE: ';' is end(), and the initial form right after it starts afresh
        // (mParser.startAfterEnd) once end() hands it the drained statement's noobj (BasicSwarmComputer.runMonads),
        // so a later statement's seed is never the bag a run before it hands on. Planned as one chain, 5; 1+1 shipped the plus as a run of 5's chain, fed by a start(1) its
        // partition took for a mapper, and answered nothing; 1+199.to(w) after a ';' lost its write. Each statement is
        // planned alone, split only where ';' writes a boundary (an end(), then an initial form), and the chain stays one.
        // EVERY ';' CAPS ITS STATEMENT (Marko, 2026-12-04: "; is to prevent having a distributed computation's data all
        // flood back to a single source (the master)"): a statement is planned with its end(), so its lanes answer nothing
        // (capped, below), and home keeps an end() after a statement whose cap shipped. end() absorbs, so the home one
        // only ends the statement: without it the lanes' answers flowed into the next statement, which ran once per lane
        // ({4,5}.plus(1); 1 answered {2}1). A machine change still ends what is planned here (departure, above)
        final List<Integer> bounds = statements(insts, contracts);
        if (2 < bounds.size()) {
            final List<Inst> planned = new ArrayList<>(insts.size());
            for (int k = 0; k + 1 < bounds.size(); k++) {
                final List<Inst> statement = apply(plan, code(new ArrayList<>(insts.subList(bounds.get(k), bounds.get(k + 1)))), env).insts();
                planned.addAll(statement);
                if (k + 2 < bounds.size() && !END_INST_TID.equals(statement.getLast().tid().basePath()))
                    planned.add(insts.get(bounds.get(k + 1) - 1));
            }
            return planned.equals(insts) ? code : code(planned);
        }
        // NO RUN STARTS PAST THE RETURN HOME (Marko, 2026-11-24: explain() and profile() are the return home): they
        // analyze the chain before them where it began, and what follows them reads their report, whose format is a
        // Java body the wire does not carry, so emit keeps a run that would start past them home, as written. A
        // statement capped with ; is planned whole (Marko, 2026-12-27: "end() needs to stay remote", so the peers do not
        // send their data home only to have home sink it to {0}), save that THE RETURN HOME WINS (Marko, 2026-12-28): a
        // cutless run that starts before it stops there, and the return home runs at home with the cap after it, so the
        // lanes never carry explain() or profile() to a peer, which holds no report of its own
        final int home = machInstSet.Helper.returnHome(insts);
        if (null == contracts.getFirst())
            return code;
        // the placement that ships — the plan's distributing route — states what its targets must serve
        final Placement route = plan.where().stream().filter(placement -> placement.structure().distributes()).findFirst().orElse(null);
        if (null == route)
            return code;
        final Lst owners = contracts.getFirst().isInitial() ? lst() : ownerReads(insts.getFirst(), route, env);
        if (!contracts.getFirst().isInitial() && owners.isEmpty())
            return code;
        // each instruction keyed at the carrier flowing into it, not the seed's
        final List<Type> carriers = carriers(code);
        final List<Inst> typed = IntStream.range(0, insts.size())
                .mapToObj(i -> 0 == i ? insts.getFirst() : retype(insts.get(i), carriers.get(i)))
                .toList();
        // A PAGED FOLD FLOATS (Marko, 2026-12-17): a fold whose call states a bounded domain folds a page at a time and
        // answers one partial per page, so it contracts nothing to one. Distributed, each place pages its own share and
        // home adds only the branch's merge, a·r{n} + b·r{n}, never r{n} again over the partials: Marko's ruling on what
        // a paged answer is, not a law (a reducer is not right distributive, Law.right_distributive), so which members
        // share a page is the deal's. It ships in the run, whatever laws its op declares, where an unbounded fold, a cut,
        // recombines through its combiner. Its bound is the one the call states: the typed copy is the op's contract,
        // whose domain is the whole stream
        final List<Boolean> paged = IntStream.range(0, insts.size())
                .mapToObj(i -> 0 < i && paged(insts.get(i), typed.get(i)))
                .toList();
        final Chain chain = new Chain(insts, typed, contracts, carriers, plan.cut().laws().toArray(Law[]::new), route, env, owners, paged, home);
        // EVERY CUT PLANS THE RUN BEFORE IT. A cut is a fold whose partials recombine through a fold declaring the cut's
        // laws: its run ships, and its combiner brings the computation home, where the next run starts. A run states its
        // own axes; one that states none keeps the axes the run before it resolved, else the plan's, so a budget or a
        // place set stated at the head governs the whole chain, and a ?hop=0 on a later fold keeps its run home and
        // every run after it that states none, never a run before it.
        // A run that declines stays as written. PAST THE LAST CUT (W) the rest is floatable runs and the home stretches
        // between them: each run ships on a partition of its own, dealing the bag the stretch before it hands on, so an
        // effect brings the members home and the run after it goes out again; once nothing floats, the tail stays home.
        // CAPPED WITH end() (;), NOTHING COMES HOME (Marko, 2026-12-01): past the last cut the chain runs in the lanes,
        // an effect included, so a write keeps its results at the places that answer them, as law_parts runs a capped
        // join's chain. The cap ships too, so a lane answers nothing and nothing it wrote travels home to be dropped
        final InstPattern recombines = InstPattern.law(Law.blocked).combinedBy(chain.laws());
        final boolean capped = END_INST_TID.equals(insts.getLast().tid().basePath());
        Axes axes = new Axes(plan.where().stream()
                                     .filter(placement -> Placement.Structure.TREE == placement.structure())
                                     .map(Placement::hopAxis)
                                     .findFirst().orElse(Hop.point()), route.split(), null);
        final List<Inst> master = new ArrayList<>(insts.size());
        boolean planned = false;
        int from = 0;
        while (from < insts.size()) {
            final int start = Math.max(1, from);
            final int cut = IntStream.range(start, insts.size()).filter(i -> !paged.get(i) && recombines.matches(typed.get(i))).findFirst().orElse(-1);
            final int run = 0 <= cut ? -1 : IntStream.range(start, insts.size()).filter(chain::floats).findFirst().orElse(-1);
            if (0 > cut && 0 > run)
                break;
            // PROFILING IS AN END CAP, NOT A TAIL: when the instruction after the cut is profile(), each lane answers a
            // profile_report::T, and the master's run is timed around its branch and nests the reports (emit), so the run
            // reaches the end
            final boolean profiling = 0 <= cut && insts.size() > cut + 1
                    && PROFILE_INST_TID.equals(insts.get(cut + 1).tid().basePath());
            // A PREFIX THE COMBINER RESPECTS JOINS THE CUT (K, top-k): a select keeping the first k positions, right after
            // a fold whose combiner is causal, ships with the fold. Each lane keeps its own first k and home keeps the
            // first k of the merge, so combiner(r·t) = combiner(r)·t -- computed from the combiner's law, never declared
            final boolean absorbs = 0 <= cut && !profiling && insts.size() > cut + 1
                    && keepsPrefix(insts.get(cut + 1)) && causalCombiner(typed.get(cut), chain.laws());
            final int end = 0 > cut ? (capped ? (0 <= home && run < home ? home : insts.size()) : runEnd(chain, run))
                    : profiling ? insts.size() : absorbs ? cut + 2 : cut + 1;
            final List<Inst> own = insts.subList(from, end);
            axes = new Axes(hopAxis(own, axes.hop()), split(own, axes.split()), place(own, axes.statedPlace()));
            final List<Inst> emitted = emit(chain, from, cut, end, axes, profiling, absorbs);
            master.addAll(null == emitted ? own : emitted);
            planned |= null != emitted;
            from = end;
        }
        if (!planned)
            return code;
        master.addAll(insts.subList(from, insts.size()));
        return code(master);
    }

    /**
     * ONE CUT'S RUN, EMITTED: the instructions that replace {@code [from, end)} — the run's home prefix, the layout the
     * run ships through, and the combiner that brings it home — or null when the run declines and stays as written.
     * A {@code cut} of -1 is a stretch past the last cut, {@code [from, end)}: the home instructions before one floatable
     * run, and the run itself, which ends at {@code end}. It ships as the cutless run partition (an index set at the
     * head) or dealt over places (W), with nothing to recombine but the layout's own merge. When the cut {@code absorbs}
     * the select right after it (a prefix kept after a causal combiner, K), every lane ends in that select too, and the
     * master's combiner is followed by it, as the stretch {@code [from, end)} already holds it.
     */
    private static List<Inst> emit(final Chain chain, final int from, final int cut, final int end, final Axes axes,
                                   final boolean profiling, final boolean absorbs) {
        final List<Inst> insts = chain.insts();
        final List<Inst> typed = chain.typed();
        // THE HOP AXIS: how many more levels of the tree may be planned from here, and how many children one level may
        // fan out to. A height of zero is a leaf and an arity of zero is a point: the identity, byte for byte.
        final Hop hop = axes.hop();
        if (hop.isPoint() || hop.arity().isZero())
            return null;
        // THE ARITY CAPS THE FAN-OUT: at most `w` lanes leave one node; the data still clamps it (`k = min(shares, seed)`).
        final int fanout = (int) Math.min(null == hop.arity().max() ? Integer.MAX_VALUE : hop.arity().max(), Integer.MAX_VALUE);
        // THE PARTITION AXIS: what counts as one place's share. This chunk lowers STREAM and COPY; the other kinds
        // DECLINE TO THE IDENTITY -- the unchanged chain, never a different-but-plausible layout. AN ADDRESSED SEED IS
        // PARTED BY ITS OWNERS (owner, the default reading as owner there), and a copy of it declines
        final Partition split = axes.split();
        final boolean owned = 0 == from && !chain.owners().isEmpty();
        if (!(owned ? EnumSet.of(Partition.Kind.STREAM, Partition.Kind.OWNER) : EnumSet.of(Partition.Kind.STREAM, Partition.Kind.COPY))
                .contains(split.kind())) {
            log.debug("?split={} does not lower in this chunk: the fold stays where it stands ({})", split, insts.subList(from, end));
            return null;
        }
        // THE RUN is the floatable stretch right before the cut (past the last cut, the stretch's first floatable
        // instruction up to end), never reaching back past its first instruction: the one after the seed at the head, the
        // one after the cut before it elsewhere. Whatever lies between that instruction and the run stays home.
        final int first = Math.max(1, from);
        int runIndex = 0 <= cut ? cut : IntStream.range(first, end).filter(chain::floats).findFirst().orElse(end);
        while (runIndex > first && chain.floats(runIndex - 1))
            runIndex--;
        runIndex = expanded(chain, from, cut, runIndex);
        // NO RUN STARTS PAST THE RETURN HOME: such a run reads the report, and its format, a Java body, does not travel,
        // so the stretch stays home, as written. Neither explain() nor profile() floats, so no run reaches back past them
        if (0 <= chain.home() && runIndex > chain.home())
            return null;
        // a self-combining fold re-applies the chain's own instruction; a fold defined by derivation recombines through
        // the fold its definition names; a keyed fold through the chain its pointwise combiner computes. A FOLD THAT
        // RECOMBINES THROUGH ITSELF AFTER A LIFT (J, mean ↦ ℓ·mean) has every lane run the lift in its place, so a lane
        // answers a summary of its part, and home runs the fold as its equation states it, over the summaries
        // A POINT OR A SPAN ON A KEYED FOLD'S VALUE (group([k=>mean{2}()]), group([k=>{2}count()])) is written over when
        // the spec is keyed, so neither a lane nor the per-key combiner carries it: such a group stays home and answers
        // as home does (a point multiplies each key's answer; a span, home's group drops, applying the value once). A span on the cut itself ({2}count(), count twice) is the cut run
        // again over its own answer, which no lane can run on a part: it stays home too
        if (0 <= cut && (pointedValues(insts.get(cut)) || !insts.get(cut).tid().s().isOne()))
            return null;
        final Call combined = 0 > cut ? null : Law.Helper.combiner(typed.get(cut), chain.laws());
        final Law.Helper.Lift lifted = 0 > cut || null != combined ? null : Law.Helper.lifted(typed.get(cut));
        final List<Inst> combiner = null != lifted ? pointed(lifted.home(), insts.get(cut))
                : null == combined ? List.of()
                : typed.get(cut) == combined ? List.of(insts.get(cut)) : pointed(combined.insts(), insts.get(cut));
        final Report report = Report.current();
        if (!combiner.isEmpty() && report != Report.NoopReport.INSTANCE)
            report.record(PROCESS, COMBINER, typed.get(cut), code(combiner));
        // THE SEED: a literal at the head is dealt by the plan; anything else is the bag the layout takes when it runs.
        // ONE OBJ HAS NOTHING TO DEAL -- a literal of one member, or what a fold answers (a gather whose rng is one, or a declared reducer whose rng is at most one: sup, inf),
        // carried to the run by the instructions that stay home before it: its one multiplicity is a span range in the run.
        final Inst head = insts.getFirst();
        final boolean literal = 0 == from && 1 == runIndex && literal(head);
        // AN ADDRESSED SEED (B, C) IS READ WHERE IT LIVES: each lane reads its owner's part of the address, so the lanes
        // are the owners, and none is dropped or dealt another's part. Its run must start at the read, or the read stays
        // home, and what it hands on is a bag the partition after it deals as any other
        final boolean addressed = owned && 1 == runIndex;
        // Projecting a field is pure, but shipping its enclosing obj can construct a new client or lose a
        // native body. Keep a projection of a computed input here unless the program specifies ?place.
        // A literal is already known, and an addressed lane reads its own part at the owner.
        if (!literal && !addressed && runIndex < end && RSHIFT_INST_TID.equals(insts.get(runIndex).tid().basePath())
                && null == axes.statedPlace())
            return null;
        if (owned && !addressed && Partition.Kind.OWNER == split.kind())
            return null;
        // A PLACED SET IS ONE VALUE (Marko, 2026-12-02: "*g * *g shouldn't require sum()"): a read of its own address
        // folds its parts under the rec's join, so its run splits over the parts only where every step distributes over
        // that join (a keyed read is one part, the value whole, and a pattern's matches stream, so neither is held) -- a product
        // on the right, (Σₚ Δₚ A)·B = Σₚ (Δₚ A)·B, a converse, (Σₚ Δₚ A)ᵀ = Σₚ (Δₚ A)ᵀ, a fold that recombines through
        // the join (sum), and a capped write of each place's part. Any other step (count, a filter on the whole) reads
        // the set at home, folded, where it answers what a set kept whole answers
        final StructureCompiler structure = Machine.current().compiler().structure();
        final fURI set = addressed ? written(head.arg(0).uriValue()) : null;
        final boolean folded = null != set && !set.hasHost() && !set.hasBranches() && !set.hasPattern()
                && structure.assigner().route(set).isCall()
                && 1 < structure.assigner().placement(set).atDirect(PARTS).lstValue().size();
        if (folded && insts.subList(runIndex, 0 > cut ? end : cut + 1).stream()
                .anyMatch(step -> !List.of(MULT_INST_TID, CONV_INST_TID, SUM_INST_TID, TO_INST_TID, END_INST_TID).contains(step.tid().basePath())))
            return null;
        final long seed = literal ? head.arg(0).stream().count() : Long.MAX_VALUE;
        final boolean one = literal ? 1 == seed : one(chain, runIndex);
        // THE RUN AXIS: a closed span range or a point in the run, factored when the seed is one obj. The unrolls a^[m,n]
        // are independent terms, so a share is a subrange of the exponent, not a part of the seed; a point a{p} is p copies
        // of one term, and points add across a branch, so a share is a count of copies. Every lane carries the whole seed
        // and a narrowed span or point. Under a cut the run is the stretch the cut planned. NO TYPED CUT IS NEEDED at a
        // head with no cut, where the run must start at the seed (a prefix that does not float would have to be
        // broadcast) and ends at its first instruction that does not float, the tail running at home over the branch's bag.
        final RunRange range = one ? runRange(insts, runIndex, 0 > cut ? end : cut) : null;
        // THE SEED AXIS PAST THE LAST CUT (W, embarrassingly parallel): a bag of many members and no fold, so the run is the
        // floatable stretch [runIndex, end), each lane takes its share of the bag (a literal seed dealt by the plan, any
        // other bag by the partition when it runs), and nothing recombines but the layout's own merge -- (a+b)f = af + bf,
        // right distributivity alone.
        final boolean cutless = 0 > cut && null == range && !one;
        final int runEnd = null != range ? (0 <= cut ? cut : runEnd(chain, range.index()))
                : cutless && runIndex < end ? end : -1;
        final boolean runAxis = null != range && (0 <= cut || (1 == runStart(chain, range.index())
                && range.index() < runEnd && chain.floats(range.index())));
        if (!runAxis && (one || (0 > cut && !(cutless && runIndex < runEnd))))
            return null;
        // a copy has no fold to absorb the duplicates, so with no cut every member would come home once per lane
        final boolean copy = Partition.Kind.COPY == split.kind();
        // a lifted cut has no combiner of its own to declare idempotent (its fold recombines summaries), so it declines
        if (!runAxis && copy && (0 > cut || null == combined || !idempotentCombiner(combined, chain.carriers().get(cut))))
            return null;
        final long members = runAxis ? range.count() : seed;
        if (2 > members)
            return null;
        final Assigner.Helper.Run run = runAxis ? new Assigner.Helper.Run(range.min(), range.max(), range.point()) : null;
        final Rec lanes = Assigner.Helper.lanes(addressed ? chain.owners() : lst(), chain.env(), chain.route().inst(),
                                                null == axes.statedPlace() ? chain.route().place() : axes.statedPlace(),
                                                fanout, copy, members, run, literal ? head.arg(0) : noobj());
        if (lanes.isEmpty())
            return null;
        if (report != Report.NoopReport.INSTANCE) {
            final List<Obj> references = new ArrayList<>();
            for (final Obj part : lanes.atDirect(PARTS).lstValue()) {
                final Rec lane = part.asRec();
                final fURI owner = lane.atDirect(PLACE).uriValue();
                final Rec refs = rec(PLACE, auto_from_(owner).tryToInst());
                final Obj read = lane.atDirect(FROM);
                if (read.isUri()) {
                    final fURI target = BranchInst.home(owner) ? read.uriValue()
                            : fURI.Helper.sum(read.uriValue().branches().map(term -> term.hasHost() ? owner.mult(term)
                                    : term.hasScheme() ? Space.Helper.atPlace(owner, term) : term.origin(owner)));
                    refs.jvm().put(uri(FROM), auto_from_(target).tryToInst());
                }
                references.add(refs);
            }
            final Rec data = rec("lane_count", jnt(references.size()), REFERENCES, lst(references));
            if (literal || runAxis) data.jvm().put(uri("members"), jnt(members));
            report.record(PROCESS, "lanes", head, lanes, data);
        }
        final Obj hash = lanes.atDirect(ROUTE);
        final boolean deals = !hash.isNoObj();
        // Keep the stated arity, decrement the height, and represent a leaf by the bare point.
        final Obj budget = 1 == hop.height() ? jnt(0) : Hop.of(hop.height() - 1, hop.arity()).toObj();
        // emit [prefix·]branch(cut(<place>, [start(part)·]run·fold), …)·combiner, or for a bag the run deals,
        // [prefix·]partition(hash(<places>) => {<place> => run·fold, …})·combiner — each lane runs the floatable run (its
        // share of a span range projected onto it) and a local partial reduce where its cut carries it, so one partial
        // per lane travels home, where the master recombines them through the combiner. A LANE IS A MOVE (Law.nomadic,
        // stage 2), emitted as the cut it compiles to, or as the hosted key a partition compiles to one, so a profiled
        // lane's profile() stays the place's: a remote lane's budget rides on its cut's target, and a home lane gets no
        // move, its budget on its head. A LANE'S SHARE IS NEVER A POINT on its cut, which would be copies of its answer
        // (Marko, 2026-11-24: "cut{2}() will duplicate data")
        final int stop = 0 > cut ? runEnd : cut;
        final List<Obj> routes = new ArrayList<>();
        for (final Obj part : lanes.atDirect(PARTS).lstValue()) {
            final Rec arranged = part.asRec();
            final List<Inst> lane = new ArrayList<>();
            if (literal)
                lane.add(instB(START_INST_TID, lst(arranged.<Obj>atDirect(START))));
            if (addressed)
                lane.add(instB(FROM_INST_TID, lst(arranged.<Obj>atDirect(FROM))));
            final List<Obj> share = runAxis ? arranged.atDirect(SPAN).lstValue() : List.of();
            for (int i = runIndex; i < stop; i++) {
                final Inst written = stated(insts.get(i), chain.contracts().get(i));
                // A ROW THAT STAYS IS WRITTEN AT ITS PLACE (Marko, 2026-12-02: a write at a set's address replaces the whole
                // set): an owner's run of products keeps its rows' keys, and a set placed as the seed's set is places them
                // where the seed's rows are, so a lane writes its rows as its own place's part, marked placed, and never
                // clears the parts the other lanes write
                final Obj placement = addressed && TO_INST_TID.equals(written.tid().basePath()) && written.arg(0).isUri()
                        && insts.subList(runIndex, i).stream().allMatch(step -> MULT_INST_TID.equals(step.tid().basePath()))
                        ? structure.assigner().route(written.arg(0).uriValue()) : noobj();
                final Inst inst = !placement.isNoObj() && placement.equals(structure.assigner().route(written(head.arg(0).uriValue())))
                        ? written.args(lst(uri(structure.referencer().write(written.arg(0).uriValue())))) : written;
                // a NARROWED span or point is a fresh instruction, never a clone: Inst.tid(fURI) clones (and the clone
                // reads the vid, which recomputes a coefficient being rewritten out of it) — instB writes the tid.
                if (runAxis && i == range.index()) {
                    final long min = share.getFirst().intValue();
                    final long max = share.getLast().intValue();
                    lane.add(instB(range.point() ? inst.tid().p(cInt.of(max - min + 1))
                                           : inst.tid().s(cInt.of(min, max)), inst.args()));
                } else
                    lane.add(inst);
            }
            if (0 <= cut)
                lane.addAll(null == lifted ? List.of(unpointed(stated(insts.get(cut), chain.contracts().get(cut)))) : lifted.lane().stream().map(step -> stated(step, null)).toList());
            if (absorbs)
                lane.add(stated(insts.get(cut + 1), chain.contracts().get(cut + 1)));
            if (profiling)
                lane.add(instB(PROFILE_INST_TID, lst()));
            final fURI place = arranged.atDirect(PLACE).uriValue();
            final boolean home = BranchInst.home(place);
            Shard.hop(lane, home ? budget : null);
            final Obj program = code(lane).tryToInst();
            routes.add(deals ? rel(home ? arranged.atDirect(KEY) : uri(place.q(HOP, budget)), program)
                               : home ? program : instB(CUT_INST_TID, lst(uri(place.q(HOP, budget)), program)));
        }
        // lanes seeded with a literal take nothing, so the branch is the initial form; otherwise the layout takes the bag
        // whole (a {*} dom over the carrier flowing into the run): a partition deals it by hash, and a branch copies it
        // to every lane, as under the run axis, whose shares of the exponent are disjoint.
        // THE LAYOUT STATES ITS TYPES IN GENERICS, NEVER #{*} (Marko, 2026-11-20), so compilation carries real types
        // past it. Its dom is the carrier flowing into the run, or A{*} when the probe could not type it (#). Its rng
        // is what each lane's last instruction answers, once per lane: the branch's own B{*} is bound by nothing and
        // resolves to #{*}, which the combiner after it cannot bind (kmerge's lst[{*}A{*}]{*} fell back to # => #, a
        // lst{1} read as {*}). Profiling lanes answer reports, so they state none.
        // AN ADDRESSED SEED'S BRANCH TAKES WHAT ITS READ TOOK (A{?}, one obj at a time): a from accepts an input and
        // ignores it, so the code it heads may be a branch member or a lambda applied to one, where an initial form,
        // which takes nothing, refused the input the read accepted (1.branch(*//east/p.count()) failed)
        final fURI carrier = chain.carriers().get(runIndex).typeId();
        final fURI dom = literal ? fURI.Singleton.NOOBJ
                : addressed ? InstSet.A.maybe()
                : null == carrier || fURI.Singleton.ALL.basePath().equals(carrier.basePath()) ? InstSet.A.maybeSome()
                : carrier.maybeSome();
        // an absorbed select keeps a prefix of the cut's lst, so the cut's contract states what those lanes answer too;
        // a lst select declares no element type, and its own contract would state a bare lst the combiner cannot bind
        final Inst answers = profiling ? null : chain.contracts().get(0 <= cut ? cut : runEnd - 1);
        final fURI lane = null == answers || !answers.tid().hasRng() ? null : answers.rng().typeId();
        // THE LAYOUT STATES NO QUERY (Marko, 2026-11-28: a branch is the + of its members and takes none): a peer's n
        // shares are its weight in the hash a partition deals by, {n}<authority> (the written authority, which names that
        // one service, where an address would name every transport of its host), and each home lane one
        final fURI layout = (deals ? PARTITION_INST_TID : BRANCH_INST_TID).dom(dom);
        final List<Inst> master = new ArrayList<>();
        if (!literal && !addressed)
            master.addAll(insts.subList(from, runIndex));
        master.add(instB(null == lane || fURI.Singleton.ALL.basePath().equals(lane.basePath()) ? layout : layout.rng(lane.maybeSome()),
                         deals ? rec(hash, objs(routes)) : lst(routes)));
        if (profiling) {
            // THE MASTER'S RUN IS TIMED AROUND ITS BRANCH, whichever axis the run factored (a seed's members, a span's
            // unrolls, a point's copies): the lanes answer reports, not partials, so no combiner runs, and a bare
            // profile_collate() marks where the master's run ends. The profile_analysis rule, whose ?zindex runs it
            // after this one, captures everything before the marker (the master's whole run, the branch's gather
            // wait included), times it as profile() times a local run and nests the lanes' reports under it
            // (mInstSet.profileCollate). Whatever followed profile(), a >>format, follows the marker.
            master.add(instB(PROFILE_COLLATE_TID, lst()));
            master.addAll(insts.subList(cut + 2, end));
        } else {
            // ... and the lanes' parts of a placed set's product join at home into the one rec it is, as a sum after the
            // product joined them when it was written (a capped run answers nothing, and a cut recombines its own). A
            // paged fold over a lane's part pages one value, the part itself, so the join rebuilds the set as home reads it
            if (folded && 0 > cut && !END_INST_TID.equals(insts.getLast().tid().basePath())
                    && null != lane && REC_TID.basePath().equals(lane.basePath()))
                master.add(instB(SUM_INST_TID.dom(lane.maybeSome()).rng(lane), lst()));
            master.addAll(combiner);
            master.addAll(insts.subList(0 > cut ? runEnd : cut + 1, end));
        }
        return master;
    }

    /**
     * A POINT ON THE CUT IS A MULTIPLICITY OF ITS ANSWER: {@code r{c}} answers {@code {c}} copies of what {@code r} does,
     * so {@code (a+b)·r{c} = {c}((a·r + b·r)·C)}. No lane carries it ({@link #unpointed}; {@link #stated} keeps it, and only
     * a remote lane's text once dropped it, so a home lane folded with it twice), and home's combiner does. A
     * self-combining fold re-applies the cut as written, point and all; a derived or a lifted combiner is another
     * instruction, so the point moves onto its last: {@code count{2}()} recombines through {@code sum{2}()}, and
     * {@code mean{2}()} through {@code mean{2}()} over the lanes' summaries.
     */
    private static List<Inst> pointed(final List<Inst> combiner, final Inst cut) {
        final cInt point = cut.tid().p();
        if (combiner.isEmpty() || null == point || point.isOne())
            return combiner;
        final List<Inst> out = new ArrayList<>(combiner);
        out.set(out.size() - 1, instB(out.getLast().tid().p(point), out.getLast().args()));
        return out;
    }

    /**
     * Whether a keyed fold's spec holds a value with a point ({@code group([k=>count{2}()])}), at any depth of nested
     * groups.
     */
    private static boolean pointedValues(final Inst cut) {
        return GROUP_INST_TID.equals(cut.tid().basePath()) && 1 == cut.args().count() && cut.arg(0).isRec()
                && cut.arg(0).asRec().elements().anyMatch(kv -> {
            final Obj value = kv.secondDirect();
            final List<Inst> folds = value.isObjInst() ? List.of(value.asInst()) : value.isCode() ? value.asCode().insts() : List.of();
            return folds.stream().anyMatch(fold -> (null != fold.tid().p() && !fold.tid().p().isOne())
                    || !fold.tid().s().isOne() || pointedValues(fold));
        });
    }

    /**
     * THE CUT A LANE RUNS: its point dropped, as the point multiplies the whole answer and home's combiner carries it
     * ({@link #pointed}).
     */
    private static Inst unpointed(final Inst cut) {
        return null == cut.tid().p() || cut.tid().p().isOne() ? cut : instB(cut.tid().p(cInt.ONE()), cut.args());
    }

    /**
     * A LITERAL SEED: {@code start(x)} whose argument is a value, not a call the branch would have to run first.
     */
    private static boolean literal(final Inst head) {
        return START_INST_TID.equals(head.tid().basePath()) && !head.args().isEmpty() && !head.arg(0).isCall();
    }

    /**
     * The owner reads that can run as lanes. An unresolved owner leaves the whole read as written.
     * A read of only home data has no remote lane.
     */
    private static Lst ownerReads(final Inst head, final Placement route, final Env env) {
        if (!FROM_INST_TID.equals(head.tid().basePath()) || 1 != head.args().count() || !head.arg(0).isUri()
                || head.arg(0).uriValue().hasTemplates() || !head.arg(0).c().isOne())
            return lst();
        return StructureCompiler.Helper.executableOwners(Machine.current().compiler().structure(), head.arg(0), env, route.inst());
    }

    /**
     * ONE OBJ FLOWS INTO THE RUN. Traversing back from the run, each instruction that stays home before it hands on at
     * most one obj for the one it takes — its contract maps one to one or to none ({@code print(_)}, a filter), and its
     * own coefficient states no copies and no unrolls — until a fold, which answers one, or the seed, a literal of one
     * member. So any number of home instructions may stand between a fold and the run after it. Anything else (a scatter,
     * a point or span range, an instruction no contract types) leaves a bag of unknown size, which a partition deals.
     */
    private static boolean one(final Chain chain, final int runIndex) {
        for (int i = runIndex - 1; 0 <= i; i--) {
            if (0 == i)
                return literal(chain.insts().getFirst()) && 1 == chain.insts().getFirst().arg(0).stream().count();
            final Inst contract = chain.contracts().get(i);
            if (null == contract)
                return false;
            // a fold answers one obj, at most: so does a contract whose declared form is reducer (InstBuilder records the
            // form a contract states, else its operation's), sup and inf among them, whose range admits none (A{?}).
            // A paged fold answers one obj per page, a bag of unknown size
            if (!chain.paged().get(i) && (contract.isReducing() || Inst.Form.reducer == Inst.Form.of(contract)))
                return true;
            if (!handsOnOne(contract, chain.insts().get(i)))
                return false;
        }
        return false;
    }

    /**
     * A RUN THAT TURNS ONE OBJ INTO MANY STARTS AFTER THE TURN. With one obj flowing in and no index set to factor, the
     * run's flatmappers ({@code merge} unrolling the lst a fold answered) stay home and expand the obj into a bag, which
     * the rest of the run deals by member: {@code order(neg()).merge().plus(1).sum()} merges at home and ships
     * {@code plus(1).sum()}. What hands on one obj for one before the turn stays home with it, as one obj has nothing
     * to deal: {@code ==[mult(-1)]{4}>-.order(neg())} maps the lst and merges it at home and ships the sort (Marko,
     * 2026-11-20, two top-ks in one job). With no turn, the run starts where it stood.
     */
    private static int expanded(final Chain chain, final int from, final int cut, final int runIndex) {
        if (0 > cut)
            return runIndex;
        final Inst head = chain.insts().getFirst();
        final boolean one = 0 == from && 1 == runIndex && literal(head)
                ? 1 == head.arg(0).stream().count()
                : one(chain, runIndex);
        if (!one || null != runRange(chain.insts(), runIndex, cut))
            return runIndex;
        int turn = runIndex;
        while (turn < cut && Inst.Form.flatmapper != Inst.Form.of(chain.typed().get(turn)).subring()
                && null != chain.contracts().get(turn) && handsOnOne(chain.contracts().get(turn), chain.insts().get(turn)))
            turn++;
        int start = turn;
        while (start < cut && Inst.Form.flatmapper == Inst.Form.of(chain.typed().get(start)).subring())
            start++;
        return turn == start ? runIndex : start;
    }

    private static boolean handsOnOne(final Inst contract, final Inst inst) {
        if (!contract.tid().hasDom() || !contract.tid().hasRng() || contract.isInitial())
            return false;
        final cInt point = inst.tid().p();
        final cInt span = inst.tid().s();
        return atMostOne(contract.dom().c()) && atMostOne(contract.rng().c())
                && (null == point || atMostOne(point) && !point.isZero())
                && (null == span || !span.isVariable() && null != span.min() && span.min().equals(span.max()));
    }

    private static boolean atMostOne(final cInt count) {
        return null != count && !count.isVariable() && null != count.max() && 1 >= count.max();
    }

    /**
     * THE RUN'S START: the first instruction after the seed of the maximal floatable stretch holding the span. A
     * non-floatable instruction before the span keeps the run from the seed, and this run partition declines — its
     * prefix would have to be broadcast (the next chunk's copy case).
     */
    private static int runStart(final Chain chain, final int spanIndex) {
        int start = spanIndex;
        while (start > 1 && chain.floats(start - 1))
            start--;
        return start;
    }

    /**
     * THE RUN'S END: the first instruction after the span that does not float. From there the chain runs at home over
     * the branch's bag — a reducer folds the union in the lanes' order, which is the serial unroll's order.
     */
    private static int runEnd(final Chain chain, final int spanIndex) {
        int end = spanIndex + 1;
        while (end < chain.insts().size() && chain.floats(end))
            end++;
        return end;
    }

    /**
     * THE FIRST INDEX SET of the run: an instruction whose span {@code s()} states both bounds with
     * {@code 0 <= min < max}, or whose point {@code p()} is exactly two or more. A point span ({@code {n}}) is a lone
     * compose chain, an open range ({@code {+}}, {@code {*}}) has no last unroll, and a point of one is one term: none
     * is a branch. Null when the run has neither.
     */
    private static RunRange runRange(final List<Inst> insts, final int from, final int to) {
        for (int i = Math.max(1, from); i < to; i++) {
            final cInt span = insts.get(i).tid().s();
            if (null != span && !span.isVariable() && null != span.min() && null != span.max()
                    && 0 <= span.min() && span.min() < span.max())
                return new RunRange(i, span.min(), span.max(), false);
            final cInt point = insts.get(i).tid().p();
            if (null != point && !point.isVariable() && null != point.min() && point.min().equals(point.max())
                    && 2 <= point.min())
                return new RunRange(i, 1, point.min(), true);
        }
        return null;
    }

    /**
     * An index set of the run at {@code index}: the unrolls {@code [min, max]} of a span range, or the copies
     * {@code [1, p]} of a {@code point}.
     */
    private record RunRange(int index, long min, long max, boolean point) {
        long count() {
            return this.max - this.min + 1;
        }
    }

    /**
     * THE CHAIN a traversal plans over, read once: its instructions, each one typed at the carrier flowing into it, the
     * contract each resolved to, the carriers, the cut's laws, the plan's distributing route, the snapshot, the owner
     * reads of an addressed seed, empty for any other head, which instructions are paged folds ({@link #paged}), and
     * the statement's return home ({@link machInstSet.Helper#returnHome}), or -1: no run starts past it ({@link #emit}).
     */
    private record Chain(List<Inst> insts, List<Inst> typed, List<Inst> contracts, List<Type> carriers, Law[] laws,
                         Placement route, Env env, Lst owners, List<Boolean> paged, int home) {

        /**
         * whether the instruction at {@code i} floats: its form is floatable, or it is a paged fold, which recombines
         * nothing
         */
        boolean floats(final int i) {
            return Shard.floats(this.typed.get(i), this.carriers.get(i)) || this.paged.get(i);
        }
    }

    /**
     * WHETHER A STEP FLOATS AT THE CARRIER FLOWING INTO IT, for law_shard and law_bsp alike: its typed contract is
     * floatable and pure, and a carrier the planner cannot see, {@code #}, a type variable (a generic range, B{*}) or a sum
     * of types ({@code </m/{rec,uri}>}), may meet any contract of the step's op, so there the step floats only where every
     * contract of the op is pure (2026-12-28). Typed by the generic contract's claim, a >> floated on such a carrier, and
     * the generic hands a uri on to uri's own contract, a read of the uri graph (Marko, 2026-12-28: pure reads and writes
     * no state outside the stream).
     */
    static boolean floats(final Inst typed, final Type carrier) {
        if (!FLOATS.matches(typed))
            return false;
        final fURI type = null == carrier || carrier.isGeneric() ? null : Obj.Helper.specificTypeId(carrier);
        return null != type && !fURI.Singleton.ALL.basePath().equals(type.basePath()) && !type.hasBranches()
                || Law.Helper.declaresAtEveryContract(typed.tid(), Law.pure);
    }

    /**
     * WHETHER A FOLD IS PAGED: a reducer whose call states a domain with a bound, a page of at most that many objs
     * (Marko, 2026-12-11: the domain coefficient is the window, {@code {n}} a tumbling page, {@code {*}} the whole
     * barrier). The call is read as written, since its typed copy states the op's contract, the whole stream. A pager
     * ships as a floatable step does, so it must be pure as one must ({@link InstPattern}): spawn's first contract reads
     * as a reducer, and spawn?uri<=int states a bound, but it forks a process, so it stays home.
     */
    private static boolean paged(final Inst written, final Inst typed) {
        return written.tid().hasDom() && !written.isGather() && Inst.Form.reducer == Inst.Form.of(typed) && typed.isPure();
    }

    /**
     * THE THREE AXES a run is planned under (§2–§4) — how far and how wide, what counts as one share, and where.
     * The place set stays null until a run specifies {@code ?place}. Until then the route supplies its default.
     */
    private record Axes(Hop hop, Partition split, PlaceSet statedPlace) {
    }

    /**
     * THE INSTRUCTION AS WRITTEN, STATING THE TYPES THIS MACHINE TYPED IT WITH (Marko, 2026-12-02: "type the post-parse
     * code::T instructions, just don't rewrite them"). A lane is compiled where it runs, so the program it carries holds
     * nothing this machine bound: not the resolved args, not a bound function and not a position vid. What it states is
     * the dom and rng its {@code contract} resolved to here, where they name a type ({@link Rewriter.Helper#typed}), else
     * the ones its caller wrote, and so does every instruction in its arguments, each against the argument the contract
     * resolved in its place, a code argument instruction for instruction. With no contract it is the instruction as
     * written: a lift read off a declared derivation (J) keeps the domain its equation states, {@code split?<=int{*}},
     * which gathers the lane's whole part where a bare {@code split} would take one member at a time, and a keyed lift's
     * group holds it inside its rec, which rides untouched. A part with no objs folds the seed of the sum home
     * recombines with, the empty rec, where untyped it folded the int overload's 0. Its arguments are read as written
     * ({@link Inst.Helper#arguments}), the contract's too: a pointer argument is stated as the pointer, shipped as it,
     * and read where the lane runs (Marko, 2026-12-29).
     */
    static Inst stated(final Inst inst, final Inst contract) {
        final Poly resolved = null == contract ? null : contract.args();
        final Poly args;
        if (inst.args().isRec()) {
            final Map<Obj, Obj> keyed = null != resolved && resolved.isRec() ? resolved.asRec().recValue() : Map.of();
            args = rec(inst.args().asRec().elements().map(kv -> rel(kv.firstDirect(),
                    statedArg(kv.secondDirect(), keyed.get(kv.firstDirect())))));
        } else {
            final List<Obj> written = Inst.Helper.arguments(inst).toList();
            final List<Obj> placed = null != resolved && resolved.isLst() ? Inst.Helper.arguments(contract).toList() : List.of();
            args = lst(IntStream.range(0, written.size())
                               .mapToObj(k -> statedArg(written.get(k), k < placed.size() ? placed.get(k) : null)).toList());
        }
        return instB(Rewriter.Helper.typed(inst.tid().removeQ(ARGS), contract), args);
    }

    /**
     * AN ARGUMENT AS WRITTEN, its instructions stating the types of the ones {@code resolved} holds in their place, a
     * code instruction for instruction when the two are as long; any other argument is as written.
     */
    private static Obj statedArg(final Obj written, final Obj resolved) {
        final List<Inst> insts = written.isObjInst() ? List.of(written.asInst()) : written.isCode() ? written.asCode().insts() : null;
        if (null == insts)
            return written;
        final List<Inst> typed = null == resolved ? List.of() : resolved.isObjInst() ? List.of(resolved.asInst())
                : resolved.isCode() ? resolved.asCode().insts() : List.of();
        final List<Inst> stated = IntStream.range(0, insts.size())
                .mapToObj(k -> stated(insts.get(k), typed.size() == insts.size() ? typed.get(k) : null)).toList();
        return written.isObjInst() ? stated.getFirst() : code(stated);
    }

    /**
     * THE BUDGET, STATED ON THE LANE'S HEAD. A leaf states {@code 0} and an interior lane the decremented form, on the
     * first instruction the lane carries ({@code start(part)?hop=n}) — the metadata a human and a re-planning peer read
     * in the same place, and where the received lane's own {@link #hopAxis} finds it. Every copied instruction is
     * stripped of both written forms first: the root has already read the level above's budget, and a slave handed to a
     * peer must not carry it (under either written form, or the peer would re-plan with the root's height). A REMOTE LANE'S
     * BUDGET RIDES ON ITS CUT'S TARGET (Marko, 2026-11-24), which states it on the head of what it ships: its chain is
     * only stripped, a {@code null} budget.
     */
    static void hop(final List<Inst> chain, final Obj budget) {
        if (chain.isEmpty())
            return;
        for (int i = 0; i < chain.size(); i++) {
            final Inst inst = chain.get(i);
            final fURI tid = inst.tid().removeQ(HOP).removeQ(Placement.HOP_ALIAS);
            chain.set(i, inst.tid(0 == i && null != budget ? tid.q(HOP, budget) : tid));
        }
    }

    /**
     * THE HOP AXIS of a run, resolved in chain order: the earliest {@code ?hop} (or its deprecated alias) among its
     * instructions wins, else the axis it {@code inherits}. A value the projection cannot read is REFUSED — {@code hop}
     * is the tree's height and a silent zero is the point topology.
     */
    static Hop hopAxis(final List<Inst> insts, final Hop inherited) {
        for (final Inst inst : insts) {
            if (inst.tid().hasQ(HOP))
                return hopAxis(inst.tid(), HOP);
            if (inst.tid().hasQ(Placement.HOP_ALIAS))
                return hopAxis(inst.tid(), Placement.HOP_ALIAS);
        }
        return inherited;
    }

    @SuppressWarnings("unchecked")
    static Hop hopAxis(final fURI tid, final String key) {
        // NOT THE STRICT READ: a zero coefficient is the hop's arity ({0}3 is the point, height 3), but a zero streams as
        // nothing, which the strict read refuses as an empty value. Hop.of refuses what it cannot read, noobj included
        final Obj value = tid.qValue(key, (Class<Obj>) (Class<?>) Lst.class);
        try {
            return Hop.of(value);
        } catch (final MTronException e) {
            throw MTronException.of("?%s=%s cannot be read as a hop: %s", key, tid.q(key), e.getMessage());
        }
    }

    /**
     * THE PARTITION AXIS of a run, resolved in chain order exactly as the hop axis is: a {@code ?split} on any of its
     * instructions, else the axis it {@code inherits}. It is the plan's own axis: a branch states no {@code ?split}
     * (BranchInst#lanes refuses one), so a chain holding one is refused before it is planned.
     */
    private static Partition split(final List<Inst> insts, final Partition inherited) {
        for (final Inst inst : insts)
            if (inst.tid().hasQ(SPLIT))
                return split(inst.tid(), SPLIT);
        return inherited;
    }

    private static Partition split(final fURI tid, final String key) {
        final Obj value = strictQValue(tid, key);
        try {
            return Partition.of(value);
        } catch (final MTronException e) {
            throw MTronException.of("?%s=%s cannot be read as a partition: %s", key, tid.q(key), e.getMessage());
        }
    }

    /**
     * THE PLACE SET of a run, resolved in chain order: a {@code ?place} on any of its instructions, else the set it
     * {@code inherits}. A set the projection cannot read is REFUSED, never silently ignored.
     */
    private static PlaceSet place(final List<Inst> insts, final PlaceSet inherited) {
        for (final Inst inst : insts)
            if (inst.tid().hasQ(PLACE))
                return place(inst.tid(), PLACE);
        return inherited;
    }

    private static PlaceSet place(final fURI tid, final String key) {
        final Obj value = strictQValue(tid, key);
        try {
            return PlaceSet.of(value);
        } catch (final MTronException e) {
            throw MTronException.of("?%s=%s cannot be read as a place set: %s", key, tid.q(key), e.getMessage());
        }
    }

    /**
     * THE STRICT Q READ: the object a q key states, or a refusal naming the key and the text. The whole value is taken
     * — {@code [local,peer]} is one value holding two designators — and a {@code fail}, a {@code str} and an empty value
     * are refused here, so a reader only checks the structure it needs.
     */
    @SuppressWarnings("unchecked")
    private static Obj strictQValue(final fURI tid, final String key) {
        final Obj value = tid.qValue(key, (Class<Obj>) (Class<?>) Lst.class);
        final List<Obj> members = value.stream().toList();
        if (members.stream().anyMatch(member -> member.isFail() || member.isStr()))
            throw MTronException.of("?%s=%s cannot be read", key, tid.q(key));
        if (members.isEmpty())
            throw MTronException.of("?%s=%s states no value", key, tid.q(key));
        return value;
    }

    /**
     * Whether the cut's COMBINER declares {@code idempotent}: its terminal instruction is the fold that recombines,
     * read through the carrier-resolved claim and the instruction's own {@code ?decq} declaration.
     */
    private static boolean idempotentCombiner(final Call combined, final Type carrier) {
        final List<Inst> folds = combined.insts();
        return !folds.isEmpty() && (declares(folds.getLast(), carrier, Law.idempotent)
                || Law.Helper.declares(folds.getLast().tid(), Law.idempotent));
    }

    /**
     * A SELECT THAT KEEPS A PREFIX: one positional pattern whose every slot is a bare {@code id()} -- {@code ==[_]{k}},
     * the lst's span laying k identity slots. A positional select keeps only the positions its pattern covers, so this
     * one keeps the first k and leaves each as it was: a projection. A slot that maps ({@code ==[plus(1)]{2}}) is none
     * -- pushed into the lanes it would map twice -- a point ({@code id{2}()}) copies, and a keyed pattern
     * ({@code ==[?<2=>_]}) keeps every position, as a hole where its key fails. An empty pattern ({@code ==[_]{0}})
     * stays home for now: shipping it is sound at k = 0, but empty partials through the branch and the merge are
     * untested.
     */
    private static boolean keepsPrefix(final Inst inst) {
        if (!SELECT_INST_TID.equals(inst.tid().basePath()) || 1 != inst.args().count() || !inst.arg(0).isLst())
            return false;
        final List<Obj> slots = inst.arg(0).asLst().<Obj>elements().toList();
        return !slots.isEmpty() && slots.stream().allMatch(slot -> {
            final Obj step = slot.isCode() && 1 == slot.asCode().insts().size() ? slot.asCode().insts().getFirst() : slot;
            // a laid slot states its point as one: no point and a point of one are the same single copy
            return step.isObjInst() && ID_INST_TID.equals(step.tid().basePath())
                    && step.asInst().args().isEmpty() && (null == step.tid().p() || step.tid().p().isOne());
        });
    }

    /**
     * THE CUT'S COMBINER IS CAUSAL: the first n of its output depend only on the first n of each input, so a prefix kept
     * after it may be kept in every lane first. Read where {@link Law.Helper#combiner} reads the combiner's own laws: a
     * self-combining fold at its declared n-tid, a derived one ({@code order ↦ kmerge}) at the cut's range. A chain
     * combiner, a keyed fold's pointwise merge, is no one fold and declares nothing.
     */
    private static boolean causalCombiner(final Inst keyed, final Law[] laws) {
        final Call combined = Law.Helper.combiner(keyed, laws);
        if (null == combined)
            return false;
        if (keyed == combined)
            return Law.Helper.declares(keyed.tid(), Law.causal);
        final List<Inst> folds = combined.insts();
        return 1 == folds.size() && Law.Helper.declares(folds.getFirst(), keyed.rng(), Law.causal);
    }

    /**
     * Retype a bare chain instruction with its declared (dom/rng-qualified) tid, so {@code Form.of} and
     * {@code Law.Helper.declares} read its coefficient structure and laws before resolution.
     */
    private static Inst retype(final Inst inst, final Type carrier) {
        return Law.Helper.keyed(inst, carrier);
    }

}
