/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.type.impl;

import studio.phaseshift.metatron.algebra.rewrite.PlaceResolver;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlaceSet;
import studio.phaseshift.metatron.algebra.rewrite.plan.Shard;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Resolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.*;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MOVE_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.TIMEOUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.millis;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.map_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Rec.rec_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * BRANCH — the instruction that applies its lhs to each of its arguments, as a class rather than a lambda: the branch
 * definition is minted as a BranchInst ({@code InstBuilder.inst}), and a call bound from it is a clone of it, so the
 * body runs on the bound call itself ({@link #route}).
 * <ul>
 *     <li>A BRANCH IS THE + OF ITS MEMBERS (Marko, 2026-11-28): every member is handed the WHOLE lhs, a copy, and the
 *     branch's one modulation is its dom coefficient, the shipment grain: {@code {?}} one obj per call; {@code {n}} a
 *     page; {@code {*}} the whole lhs, a barrier a DISTRIBUTION REWRITE states on the branch it emits. A call that
 *     states none takes the meet of its members' domains (Marko, 2026-12-27, {@link #dom}): one obj at a time unless
 *     every member takes more, so a branch of folds folds the whole lhs once. An ORDERED call is the local branch:
 *     each member applied where the code stands. A branch deals nothing: a deal is a {@link PartitionInst}'s,
 *     {@code partition(hash(<places>) => {<place> => code, …})}, and the retired {@code ?split} is refused by name
 *     ({@link #lanes}), as is the retired {@code ?timeout}: a timeout is {@code timeout(code, time)}'s.</li>
 *     <li>A LAYOUT routes its lanes ({@link #lanes}): a member headed by a move, or the cut it compiles to, runs where
 *     that cut carries it, a path to that local machine, a host to that peer, every machine change on the one
 *     mechanism, and a member headed by neither is a home lane; a lane's point is copies of what it answers. A KEYED
 *     call is read as the lanes it means, {@code <p> => program} the lane {@code cut(<p>, program)}, and a lane keyed
 *     {@code <~>} or {@code <//local>} a home lane. A branch that takes nothing, its every
 *     lane starting from its own part, is the deal a plan already made, and is a layout too ({@link #isLayout}).</li>
 *     <li>EVERY LANE IS A {@code virtual::T}, submitted before any is awaited, so the lanes overlap and the branch
 *     waits once, for the slowest; each answers through its {@code rhs} (the {@code >>rhs} await). A
 *     {@code timeout(code, time)} in a lane times it, and the merge waits as long as it may run ({@link #run}).</li>
 * </ul>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BranchInst extends MInst {

    public BranchInst(final Tuple.Triplet<Poly, Inst.f, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
    }

    /**
     * The keyed routes, {@code place => program}, as each lane sees them: the args of a keyed call, each key carrying the branch's own query as its default,
     * which a key's own query overrides (Marko, 2026-11-05). An ordered call has none. Any keyed branch has them, bound
     * or as written: a branch inside a repeat's blocked code is never bound.
     */
    public static Rec routes(final Inst branch) {
        final Map<String, String> defaults = branch.tid().qMap();
        return !branch.args().isRec() ? rec_noobj() : branch.args().asRec().elements()
                // the branch's query first, then the key's own on top (addQ puts its map over what is there)
                .map(kv -> rel(uri(kv.first().uriValue().q(defaults).addQ(kv.first().uriValue().qMap())), kv.second()))
                .collect(new CommonUtil.RecCollector());
    }

    /**
     * ONE LANE, as the branch runs it and as every reader of a layout reads it (Law.nomadic, stage 2): the place it
     * runs at ({@code null} at home), the program it runs there and the member the branch runs on the lane's thread. A
     * branch's lane is handed the whole lhs, and a partition's lane the share its key routes it
     * ({@link PartitionInst#route}).
     */
    public record Lane(fURI place, List<Inst> program, Obj member) {

        public boolean home() {
            return null == this.place;
        }

        /**
         * Whether the program starts from its own seed, a {@code start(...)}, rather than from the lhs it is handed.
         */
        public boolean seeded() {
            return !this.program.isEmpty() && START_INST_TID.equals(this.program.getFirst().tid().basePath());
        }
    }

    /**
     * THE BRANCH'S LANES, in order (Marko, 2026-11-24): a lane is a MEMBER HEADED BY A MOVE, or the cut a move
     * compiles to, so its place is the cut's target and the program is the cut's tail. A member headed by neither is a
     * HOME LANE, and so is one whose move's target is computed when it runs (it names no place yet), as is a cut to
     * {@code <~>} (a stay). Every lane is handed the whole lhs: a lane's point is copies of what it answers ("cut{2}()
     * will duplicate data"), never a share of the lhs. A KEYED branch is read as the lanes it means: each key
     * {@code <p>} the lane {@code cut(<p>, program)}, and a home key's ({@code <~>} or {@code <//local>}) program the
     * home lane. A DESIGNATOR KEY, {@code <peer>} or {@code <#>}, is a lane at each place it names when the branch
     * runs, as {@code ?place} resolves it: no place, no lane. A {@code ?split}, on the branch or on a key, is refused:
     * the deal it stated is a partition's (Marko, 2026-11-28). So is a {@code ?timeout}: a timeout is
     * {@code timeout(code, time)}'s (Marko, 2026-12-19).
     */
    public static List<Lane> lanes(final Inst branch) {
        // a partition is a layout too, and its lanes are its routes (PartitionInst#lanes)
        if (PARTITION_INST_TID.equals(branch.tid().basePath()))
            return PartitionInst.lanes(branch);
        // ?split IS RETIRED (Marko, 2026-11-28): a branch hands every lane its whole lhs, so a deal stated on it or on a
        // key is refused by name, where a silent copy would hand every lane the whole lhs and double-count its fold
        if (branch.tid().hasQ(SPLIT) || routes(branch).<Rel>elements().anyMatch(route -> route.first().uriValue().hasQ(SPLIT)))
            throw MTronException.of("a branch hands every lane its whole lhs and states no ?%s: deal the lhs by partition(hash(<places>) => {<place> => code, ...}): %s",
                                    SPLIT, branch);
        // ?timeout IS RETIRED (Marko, 2026-12-19): a timeout is timeout(code, time)'s, so one stated on the branch or on a
        // key is refused by name, where silence would leave the lane waiting the machine's future timeout
        if (branch.tid().hasQ(TIMEOUT) || routes(branch).<Rel>elements().anyMatch(route -> route.first().uriValue().hasQ(TIMEOUT)))
            throw MTronException.of("?%s is retired: time the code with timeout(code, time): %s", TIMEOUT, branch);
        if (branch.args().isRec()) {
            return routes(branch).<Rel>elements().flatMap(route -> {
                final fURI key = route.first().uriValue();
                final List<Inst> program = program(route.second());
                final Obj tail = program.isEmpty() ? code(new ArrayList<>()) : code(program).tryToInst();
                // A DESIGNATOR KEY NAMES ITS PLACES WHEN THE BRANCH RUNS (stage 3): peer is every dialed peer and # every
                // reachable place, as ?place resolves them (PlaceResolver), one lane at each; any other key is the one
                // place its path names (none at home), aligned as a move's target
                final List<fURI> places = PEER.equals(key.qLess().toString()) || HASH_FURI.equals(key.qLess())
                        ? PlaceResolver.resolve(PlaceSet.of(uri(key.qLess())), Env.snapshot()).stream().map(PlaceResolver.ResolvedPlace::authority).toList()
                        : Collections.singletonList(home(key) ? null : key.qLess());
                // a home program whose head names another place would read as a lane there once its key is gone, so a cut
                // that stays keeps it home; a head that names home or a computed place reads as home already, and stays
                // bare
                final fURI headed = program.isEmpty() ? null : headed(program.getFirst());
                final boolean leaves = null != headed && !home(headed);
                return places.stream().map(at -> {
                    // the hop budget the key states rides with its place
                    final fURI place = null == at || null == key.q(HOP) ? at : at.q(HOP, key.q(HOP));
                    return new Lane(place, program,
                                    null != place ? instB(CUT_INST_TID, lst(uri(Machine.Helper.align(Machine.current(), place)), tail))
                                            : !leaves ? tail : instB(CUT_INST_TID, lst(uri(fURI.Singleton.f("~")), tail)));
                });
            }).toList();
        }
        return branch.args().<Obj>elements().map(member -> {
            final List<Inst> insts = program(member);
            final fURI place = insts.isEmpty() ? null : headed(insts.getFirst());
            return new Lane(null != place && !home(place) ? place : null,
                            null == place ? insts : CUT_INST_TID.equals(insts.getFirst().tid().basePath()) ? program(insts.getFirst().arg(1))
                                    : insts.subList(1, insts.size()),
                            member);
        }).toList();
    }

    /**
     * The place a member's head names when it is a move, or the cut a move compiles to: {@code move()} is
     * {@code move(<..>)}, and a target computed when the move runs names no place here ({@code null}, as for any other
     * head).
     */
    private static fURI headed(final Inst head) {
        final fURI base = head.tid().basePath();
        return (CUT_INST_TID.equals(base) || MOVE_INST_TID.equals(base))
                && head.arg(0).isUri() && !head.arg(0).uriValue().hasTemplates() ? head.arg(0).uriValue()
                : MOVE_INST_TID.equals(base) && head.arg(0).isNoObj() ? fURI.Singleton.f("..")
                : null;
    }

    /**
     * Whether a branch is a LAYOUT: it routes its lanes (a key, a lane headed by a move or a cut), or it is a DEAL A PLAN
     * ALREADY MADE, a branch that takes nothing whose every lane starts from its own part (Shard: a literal seed dealt by
     * hash when it was planned), whose lanes run as lanes though every one runs here (a peerless machine's). Either way a
     * planner does not plan around it, a rewrite neither sums nor factors its members, and only a lone lane that runs
     * here is inlined. A branch that states the retired {@code ?split} is laid out as written too, so no rule rewrites
     * it past its refusal, and it is refused where it runs ({@link #lanes}). A PARTITION is a layout when a key of its
     * names a place ({@link PartitionInst#lanes}), or when it partitions by {@code hash()}, the placement function, whose
     * every key is a place, a label run here included.
     */
    public static boolean isLayout(final Inst inst) {
        final fURI base = inst.tid().basePath();
        // A PARTITION WHOSE LANES LEAVE FOR PLACES ROUTES THEM, as a keyed branch does (PartitionInst#lanes), and so does
        // one whose key is a place hash() answers, though every place it answers runs here
        if (PARTITION_INST_TID.equals(base))
            return PartitionInst.lanes(inst).stream().anyMatch(lane -> !lane.home())
                    || inst.args().<Obj>elements().anyMatch(arg -> arg.isRel() && arg.asRel().first().isObjCall()
                    && arg.asRel().first().asCall().insts().stream().anyMatch(step -> HASH_INST_TID.equals(step.tid().basePath())));
        if (!BRANCH_INST_TID.equals(base))
            return false;
        if (inst.args().isRec() || inst.tid().hasQ(SPLIT))
            return true;
        final List<Lane> lanes = lanes(inst);
        return lanes.stream().anyMatch(lane -> !lane.home())
                || (inst.isInitial() && !lanes.isEmpty() && lanes.stream().allMatch(Lane::seeded));
    }

    /**
     * Whether a keyed branch names a place by DESIGNATOR, a key {@code <peer>} or {@code <#>}: a designator is the
     * places it names when the branch runs ({@link #lanes}), so the branch stays keyed until then, neither desugared nor
     * inlined as the places it would name when it compiles.
     */
    public static boolean designated(final Inst branch) {
        return routes(branch).<Rel>elements().map(route -> route.first().uriValue().qLess())
                .anyMatch(key -> PEER.equals(key.toString()) || HASH_FURI.equals(key));
    }

    /**
     * Whether a member CHANGES MACHINES: a Law.nomadic instruction anywhere in it ({@link Shard#departure}), an
     * argument's code included, as a map's move re-homes the thread the map runs on. A cut or a move to {@code <~>} stays
     * ({@link #home}), and its tail is read in turn; a move whose target is computed when it runs is a
     * move.
     */
    public static boolean moves(final Obj member) {
        return -1 != Shard.departure(insts(member).filter(inst -> !((CUT_INST_TID.equals(inst.tid().basePath())
                || MOVE_INST_TID.equals(inst.tid().basePath())) && inst.arg(0).isUri() && home(inst.arg(0).uriValue()))).toList());
    }

    /**
     * Every instruction in an obj, each before those in its arguments: a call's own, the code a keyed argument's value or
     * a poly argument holds, and so on down.
     */
    private static Stream<Inst> insts(final Obj obj) {
        return obj.isNoObj() ? Stream.empty()
                : obj.isCall() ? obj.asCall().insts().stream().flatMap(inst -> Stream.concat(Stream.of(inst), insts(inst.args())))
                : obj.isPoly() ? obj.<Obj>elements().flatMap(BranchInst::insts)
                : Stream.empty();
    }

    /**
     * A member's instructions: a call's own, else the map that emits the value.
     */
    public static List<Inst> program(final Obj member) {
        return member.isCall() ? member.asCall().insts() : List.of((Inst) map_(member).tryToInst());
    }

    /**
     * THE DOMAIN OF A BRANCH NO CALL STATES (Marko, 2026-12-27): the meet of its members' domains, so a call holds as
     * much of the lhs as every member admits. A member's domain is its head's: the rest of its program is fed at the
     * member's own level, as {@code plus(1)} drains into {@code count()} in {@code plus(1).count()}, and an argument
     * code runs against its holder's obj, which at a gather is the stream. A branch's members are resolved where it
     * runs, so a head that states no domain reads the one of the contract dispatch selects for an obj of the carrier
     * ({@link Typer.Helper#deduceTypeInst}), and a head no contract admits constrains nothing. An initial head takes
     * none of the lhs, and a member that is no call runs as the map that emits it ({@link #program}), one obj at a time.
     * The meet runs from the greatest of the members' minimums to the least of their maximums, an unbounded bound
     * constraining nothing, and the processor feeds a call its largest point coefficient:
     * {@code {1,2,3,4,5}.{sum(),count()}} folds the stream once, {@code {15,5}}, and {@code {1,2,3}.{sum(),plus(1)}}
     * stays one obj at a time.
     *
     * @param branch  a branch whose members are its args
     * @param carrier the type of one obj flowing into the branch
     * @return the meet, or null when no member states a domain
     * @throws MTronException when no point coefficient lies in every member's domain, {@code {2}} beside {@code {3}}
     */
    public static cInt dom(final Inst branch, final Type carrier) {
        Long min = null;
        Long max = null;
        boolean stated = false;
        for (final Obj member : branch.args().<Obj>elements().toList()) {
            final Inst head = member.isCall() && !member.asCall().insts().isEmpty() ? member.asCall().insts().getFirst() : null;
            final Inst contract = null == head || head.isInitial() ? null
                    : head.tid().hasDom() ? head : Typer.Helper.deduceTypeInst(carrier, head);
            final cInt c = !member.isCall() ? cInt.MAYBE() : null == contract ? null : contract.tid().dom().c();
            if (null == c)
                continue;
            stated = true;
            if (null != c.min() && (null == min || c.min() > min))
                min = c.min();
            if (null != c.max() && (null == max || c.max() < max))
                max = c.max();
        }
        if (null != min && null != max && min > max)
            throw MTronException.of("no point coefficient satisfies the requirements of all branches: %d > %d", min, max);
        return stated ? cInt.of(min, max) : null;
    }

    /**
     * THE BODY: route the lhs through the branches, every lane handed the whole lhs. Every lane is submitted on its own
     * {@code virtual::T} before any is awaited. A SEEDED lane — a program that starts from its own {@code start(...)} —
     * takes none of the lhs: it was dealt its part when it was planned, so a branch of seeded lanes alone needs no lhs
     * at all.
     */
    public Obj route(final Obj lhs) {
        if (!isLayout(this)) {
            // the member's own application already carries its multiplicity (an inst's coefficient, or a code's
            // head-inst coefficient); the branch contributes its lhs. UNDER A BATCHING GRAIN ({n} a page, {*} the whole
            // lhs) the lhs is a bag, and a member runs over it as a lane does, start(bag).member: the start streams the
            // bag, so a map meets one obj at a time and a fold the whole bag, and the objs carry their own multiplicity.
            // Applied to the bag whole, a one-instruction member read it as one lhs (plus(1) against int{2}), and the
            // bag's count multiplied what its objs already count ({3,2}.branch?<=int{*}(id()) was {{2}3,{2}2}).
            // THE MERGE IS A RETURN HOME (Marko, 2026-11-24): a member runs on the caller's thread, and a cut into
            // another machine persists there, as a move does, so each member runs from the machine the branch stands
            // in and the caller is left there: the next member and the instruction after the branch start from home
            final Machine home = Machine.current();
            // A COMPILED MEMBER RUNS AS COMPILED (Marko, 2026-11-25): the resolver held it resolved in this branch's args,
            // so it runs in its own chain, the processor seeding its first instruction with the lhs, never wrapped in a new
            // start(lhs) and compiled again as Code.apply did for every obj. The empty code is resolved and numbered with no
            // instruction to seed: it is the unit, which Code.apply answers as id{c}()
            return objs(this.args().elements().map(o -> Machine.Helper.evalAt(home, () -> this.isBatching()
                    ? start_(lhs).addInsts(program(o)).apply(noobj())
                    : (o.isCode() && !o.asCode().jvm().isEmpty() && o.asCode().isResolved(true) && Resolver.Helper.isNumbered(o.asCode())
                    ? home.processor().apply(home.compiler().process().typer().apply(o.asCode())).apply(lhs)
                    : o.apply(lhs)).c(c -> lhs.c().mult(c)))));
        }
        return await(lanes(this).stream().map(lane -> lane(lane, lhs)).toList());
    }

    /**
     * A STARTED LANE: its thread, and how long the merge waits for the thread to stop ({@link #lane})
     */
    public record Run(AbstractThread thread, long millis) {
    }

    /**
     * THE MERGE: every lane's answer, each awaited once all were submitted (its rhs, once its thread has stopped). A
     * partition merges its lanes the same way ({@link PartitionInst}), and so does a cut whose place spells a sum, a
     * lane at each of its terms ({@code machInstSet}).
     */
    public static Obj await(final List<Run> runs) {
        return objs(runs.stream().map(run -> {
            // A LANE WHOSE WAIT FAILED IS STOPPED, AND ITS FAILURE HELD IN ITS PLACE: nothing the lane does after counts,
            // and the merge goes on to await, and stop if need be, every lane after it
            try {
                return run.thread().await(run.millis());
            } catch (final RuntimeException e) {
                run.thread().stop();
                return transientFail(e);
            }
        }));
    }

    /**
     * ONE LANE: a {@code virtual::T} running the lane's member, submitted and not awaited (Marko, 2026-11-05). A LANE IS
     * A MOVE (Law.nomadic, stage 2): its member is headed by the cut its move compiles to ({@code <p> => program} is
     * {@code cut(<p>, program)}), so the cut routes it as it routes any move: a path is a machine of this server's tree
     * ({@code <~::..>} its parent, {@code <::>} the root, {@code <::abc::>} from the root, {@code <~::abc::>} a child), switched to
     * and compiled there, and a host is a peer, which compiles what it is shipped. The member runs over
     * {@code start(input)}, so a {@code {*}} dom's bag reaches a
     * {@code {1}} program member by member and the input's coefficient rides the start; a SEEDED lane starts from its own
     * part, so its member runs as it stands. A keyed lane's program is its cut's whole tail: its own {@code explain()}
     * or {@code profile()} run where the lane runs (a profiled lane answers its place's report, which nests the place's
     * own lanes), where the extractor would end a moved chain's stretch before them, the return home.
     * <p>
     * A HOME LANE GETS NO MOVE ({@link #home}): it runs in the machine the branch runs in. The lane's thread starts
     * where the caller stands, so a lane whose cut moves into another machine moves only its own thread: the caller is
     * never left anywhere else.
     */
    static Run lane(final Lane lane, final Obj input) {
        final List<Inst> member = program(lane.member());
        return run(lane.member(), lane.seeded() ? code(member) : start_(input).addInsts(member));
    }

    /**
     * A LANE STARTED: {@code code} on a {@code virtual::T} of its own, submitted and not awaited, with the wait the merge
     * gives it read off {@code member} before anything runs. A branch's lane and each lane of a cut whose place spells
     * a sum ({@code machInstSet}) start here.
     */
    public static Run run(final Obj member, final Obj code) {
        // THE MERGE WAITS FOR THE LANE AS LONG AS ITS TIMEOUTS MAY RUN, and a second more (Marko, 2026-12-19: timeout()
        // is the one timeout): a timeout(code, time) written in the lane, wherever it stands (insts), times its code from
        // when it starts, after the lane has compiled, so the merge must not cut a timed lane short, and the lane's thread
        // runs under that deadline, so a placed lane's round trip from here waits as long as the timeout it ships may run
        // there. An enclosing deadline that comes first is kept. A lane with no written time waits the machine's future
        // timeout (an enclosing timeout's time left, else the tracer's setting). A lane holds its program as written, so
        // a timeout of its tail, timeout(time), is read too: its time is its one argument
        final long millis = insts(member)
                .filter(inst -> TIMEOUT_INST_TID.equals(inst.tid().basePath()))
                .map(inst -> inst.arg(1).isNoObj() ? inst.arg(0) : inst.arg(1))
                .filter(Obj::isReal)
                .mapToLong(time -> (long) millis(time))
                .max().orElse(-1L);
        final VirtualThread thread = VirtualThread.virtual(code);
        if (0 > millis) {
            thread.apply(noobj());
            return new Run(thread, thread.future().timeout());
        }
        final long now = System.currentTimeMillis();
        final long deadline = Math.min(now + millis + 1000L,
                Tracer.Helper.DEADLINE.isBound() ? Tracer.Helper.DEADLINE.get() : Long.MAX_VALUE);
        ScopedValue.where(Tracer.Helper.DEADLINE, deadline).run(() -> thread.apply(noobj()));
        return new Run(thread, Math.max(1L, deadline - now));
    }

    /**
     * Whether a key names the machine the branch runs in: {@code <~>}, or {@code <//local>}, the current authority,
     * which aligns to it, whatever its query ({@code .} is reserved for switching dimensions, ruling 18). Every other
     * place is another machine, even one that turns out to be this one ({@code <::>} at the root).
     */
    public static boolean home(final fURI key) {
        final fURI place = key.qLess();
        // only //local is aligned here: the planners ask this of every key, and any other stays a comparison
        return fURI.Singleton.f("~")
                .equals(Network.Helper.fromLocal(place) ? Machine.Helper.align(Machine.current(), place) : place);
    }

}
