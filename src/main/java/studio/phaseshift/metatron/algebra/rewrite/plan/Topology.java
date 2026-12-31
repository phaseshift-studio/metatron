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

import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;
import studio.phaseshift.metatron.isa.m.strct.PipeDiagramUtility;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE DISTRIBUTION TOPOLOGY OF A COMPILED CHAIN (Marko, 2026-11-20), the explain extension read at
 * {@code explain()>>ext/topology/format}. It draws no instructions, only the point coefficients they leave: the seed,
 * each lane's share and what each of its instructions leaves, the lanes merging at home, and what the master's
 * instructions leave.
 * <pre>
 *       ┌─►//0─{10}─{1}─┐
 * {15}──┼─►//1─{2}──{1}─┼─►//local─{3}─{1}
 *       └─►//2─{3}──{1}─┘
 * </pre>
 * A REPEAT IS DRAWN AS A LOOP (Marko, 2026-11-22): its body once, as any flow, with a back edge from where it leaves
 * to where it enters, so law_bsp's superstep reads as what it is, a fan run again and again
 * ({@code {1,2,3}.repeat?<=int{*}(code=>plus(1),…)} dealt over two peers, each member reaching a lane at most once):
 * <pre>
 *        ┌─►//0─{0,3}─{0,3}─┐
 * {3}─┬──┤                  ├─►//local─{0,6}─┬─{*}
 *     ▲  └─►//1─{0,3}─{0,3}─┘                │
 *     └──────────────────────────────────────┘
 * </pre>
 * A COEFFICIENT IS A PRODUCT, READ LEFT TO RIGHT (Marko): each instruction's contract states the coefficient it takes
 * and the one it answers. One that takes at most one obj applies once per obj, so its range multiplies the stream's
 * ({@code {3}} through {@code plus}, {@code int{1} => int{1}}, stays {@code {3}}); one that takes the stream whole
 * applies once and leaves its range ({@code {15}} through {@code sum} is {@code {1}}); one that takes nothing starts a
 * stream ({@code start({1,2,3})} is {@code {3}}); a point copies what it answers. A branch is the ring's sum: its
 * lanes' coefficients add where they merge. A lane keeps its place and the prefix its planning machine gives that place.
 * A child fan therefore reads in its parent's namespace even when the coordinator uses the same names differently. An address means what it meant to the machine that planned the fan: one with no host is
 * that machine ({@code //local} for this one, the child's own place inside its subtree), and a loopback one is on
 * that machine's host, so a peer's localhost is never read as this machine's.
 * <p>
 * THE TOPOLOGY IS DATA, ITS DRAWING IS DERIVED (Marko, 2026-11-20: get back the explain rec, recreate the format
 * locally). The extension's rec is {@code [flow => …, format => <the drawing>]}: the flow travels where a drawing, a
 * lambda, cannot. A lane that still carries a hop budget re-plans where it runs, which only that machine can compile,
 * so that machine explains the lane: a peer sends its flow back, a machine here explains it in place. The flow is drawn
 * inside the lane, a tree within the tree whose merge is the lane's own place. Each child does the same for its own
 * lanes, so the whole tree comes back.
 */
public final class Topology {

    private Topology() {
        // static only
    }

    /**
     * The extension's rec, or noobj for a chain that fans out nowhere: a chain that runs in one place has no topology.
     */
    public static Obj explain(final Code code) {
        final List<Inst> insts = code.insts();
        if (insts.stream().noneMatch(Topology::fansAnywhere))
            return noobj();
        final List<Obj> flow = new ArrayList<>();
        traversal(insts, Rewriter.Helper.contracts(code), null, flow); // nothing flows before the head
        return topology(lst(flow));
    }

    /**
     * THE FLOW of a run of instructions, appended to {@code flow} from the coefficient {@code in} flowing into it:
     * runs and fans in chain order. A run is the coefficients one place's instructions leave; a fan is the lst of its
     * lanes, each naming its place (two lanes may share a name, as two home lanes do), its stage (what the lane's
     * instructions leave) and, when the lane re-plans where it runs, that machine's own topology. A REPEAT IS A LOOP
     * (Marko, 2026-11-22): its body is traversed as a flow of its own, from the frontier flowing into it, into the segment
     * {@code [loop => <the body's flow>]}, drawn once with a back edge; the run after it starts from what the repeat
     * leaves.
     */
    private static void traversal(final List<Inst> insts, final List<Inst> contracts, final cInt in, final List<Obj> flow) {
        cInt c = in;
        List<Obj> run = new ArrayList<>();
        for (int i = 0; i < insts.size(); i++) {
            if (loops(insts.get(i))) {
                if (!run.isEmpty())
                    flow.add(lst(run));
                final List<Inst> body = insts.get(i).arg(f(CODE), 1).asCall().insts();
                final List<Obj> inner = new ArrayList<>();
                traversal(body, Rewriter.Helper.contracts(code(body)), c, inner);
                flow.add(rec(uri(LOOP), lst(inner)));
                run = new ArrayList<>();
                run.add(label(c = leaves(c, insts.get(i), contracts.get(i))));
                continue;
            }
            if (!fans(insts.get(i))) {
                run.add(label(c = leaves(c, insts.get(i), contracts.get(i))));
                continue;
            }
            final List<Obj> fan = new ArrayList<>();
            final List<Obj> seeds = new ArrayList<>();
            cInt firsts = cInt.ZERO();
            cInt lasts = cInt.ZERO();
            cInt first = null;
            // a partition deals what flows into it, and a branch hands each lane all of it
            final boolean deals = PARTITION_INST_TID.equals(insts.get(i).tid().basePath());
            for (final BranchInst.Lane lane : BranchInst.lanes(insts.get(i))) {
                final List<Inst> program = lane.program();
                final boolean seeded = lane.seeded();
                final List<Inst> laneContracts = Rewriter.Helper.contracts(code(program));
                // a seeded lane's share is its start; a lane a partition deals a computed bag is dealt it when the
                // partition runs, so each member reaches it at most once ({n} times {?}), and a branch's lane takes the bag
                cInt s = seeded ? null
                        : null == c ? cInt.MAYBESOME()
                        : deals ? c.mult(c.maybe())
                        : c;
                final List<cInt> stages = new ArrayList<>();
                if (!seeded)
                    stages.add(s);
                for (int j = 0; j < program.size(); j++)
                    stages.add(s = leaves(s, program.get(j), laneContracts.get(j)));
                seeds.add(seeded ? program.getFirst().arg(0) : null);
                first = null == first ? stages.getFirst() : first;
                firsts = firsts.plus(stages.getFirst());
                lasts = lasts.plus(stages.getLast());
                final fURI address = lane.home() ? f("~") : lane.place().resolve().qLess();
                final fURI prefix = address.hasHost() ? Network.Helper.nameOf(Machine.current().network(), address) : null;
                fan.add(rec(uri(PLACE), uri(address), uri(PREFIX), null == prefix ? noobj() : uri(prefix),
                            uri(STAGE), lst(stages.stream().map(t -> (Obj) label(t)).toList()),
                            uri(TOPOLOGY), seeded || (deals && !lane.home() && lane.place().hasQ(HOP))
                                    ? theirs(lane, seeded ? null : stages.getFirst()) : noobj()));
            }
            // a head branch's seed: lanes that all start from one seed hold it once (a copy, or the run axis, whose
            // lanes split a span's exponent), and lanes that start from parts of it sum to it
            final boolean oneSeed = !seeds.isEmpty() && seeds.stream().allMatch(Objects::nonNull)
                    && 1 == seeds.stream().distinct().count();
            if (null == c)
                run.add(label(oneSeed ? first : firsts));
            if (!run.isEmpty())
                flow.add(lst(run));
            flow.add(lst(fan));
            run = new ArrayList<>();
            run.add(label(c = lasts));
        }
        flow.add(lst(run));
    }

    /**
     * A topology rec over its flow, the format drawn from the flow wherever the rec stands.
     */
    private static Rec topology(final Lst flow) {
        return rec(uri(FLOW), flow, uri(FORMAT),
                   auto_(() -> str(PipeDiagramUtility.drawFlow(flow, Machine.current().network()))));
    }

    /**
     * A LANE WITH LEVELS LEFT RE-PLANS WHERE IT RUNS (BranchInst#lane), so the machine it runs in explains it, by its
     * own compiler and network: the lane's code with {@code explain()>>ext/topology/flow} goes there through the cut
     * that carries the lane, a peer's eval or a machine of this server's tree, which answers the flow; a home lane is
     * explained here. Only a leaf whose hop the planner set is left alone (Shard#hop: a point on its cut's
     * target or its head, and no other budget), since every run of it inherits that point. The planner reads any other lane's budgets
     * run by run (Shard#apply), at cuts only that machine types, so any other lane is asked, and its machine answers
     * what it plans. A partition lane with a remaining target budget is explained from its input contract: the
     * share is a computed bag, so its child lanes have coefficient ranges until the partition runs. A refusal is kept as its message: a
     * peer's, a path that names no machine, and a head budget that cannot be read, this machine's own diagnosis (the
     * planner there declines it, the rewriter keeps the code as written, and the lane runs unplanned).
     */
    private static Obj theirs(final BranchInst.Lane lane, final cInt share) {
        final List<Inst> program = lane.program();
        try {
            // a planned remote lane's budget rides on its cut's target (Marko, 2026-11-24); any other lane states its own
            // on its head, a home lane's and a hand-written one's alike
            final boolean targeted = !lane.home() && lane.place().hasQ(HOP);
            final Hop head = targeted ? Shard.hopAxis(lane.place(), HOP) : Shard.hopAxis(List.of(program.getFirst()), null);
            if (null != head && (head.isPoint() || head.arity().isZero()) && program.stream().skip(targeted ? 0 : 1)
                    .noneMatch(inst -> inst.tid().hasQ(HOP) || inst.tid().hasQ(Placement.HOP_ALIAS)))
                return noobj();
            if (lane.home())
                return explain(code(program).rewrite().resolve(noobj()));
            // a peer nothing connected explains nothing: the drawing is no move, which would refuse it
            if (lane.place().isAddressed() && !Network.Helper.reachable(Machine.current(), lane.place().origin()))
                return noobj();
            // THE PLACE IS ASKED THROUGH THE CUT that carries the lane there (Law.nomadic, stage 2): the lane's code and
            // explain()>>ext/topology/flow, compiled and explained where it is received, its budget handed on by the cut. A cut
            // into this server's tree persists its move, so the caller is put back
            final List<Inst> asked = new ArrayList<>();
            if (null != share) {
                if (null == head || head.isPoint() || (null != share.max() && share.max() <= 1))
                    return noobj();
                // A computed seed lets the peer plan a partition without hashing invented frontier values.
                final fURI carrier = program.getFirst().tid().dom().c(share);
                asked.add(instB(START_INST_TID.rng(carrier), lst(instB(ID_INST_TID, lst()))));
            }
            asked.addAll(program);
            asked.add(instB(EXPLAIN_INST_TID, lst()));
            asked.add(instB(RSHIFT_INST_TID, lst(uri(f(EXT).extend(TOPOLOGY).extend(FLOW)))));
            final Obj flow = Machine.Helper.evalAt(Machine.current(), () -> instB(CUT_INST_TID,
                                                                                  lst(uri(Machine.Helper.align(Machine.current(), lane.place())), code(asked))).apply(noobj()));
            return flow.isLst() ? topology(flow.asLst()) : flow.isFail() ? str(flow.toString()) : noobj();
        } catch (final MTronException e) {
            return str(e.getMessage());
        }
    }

    private static boolean fans(final Inst inst) {
        // by its address, not its class: a branch inside a repeat's (blocked) code is never bound to a BranchInst
        return BranchInst.isLayout(inst);
    }

    /**
     * A repeat with a code to traversal: drawn as a loop.
     */
    private static boolean loops(final Inst inst) {
        return REPEAT_INST_TID.equals(inst.tid().basePath()) && inst.arg(f(CODE), 1).isCall();
    }

    /**
     * A chain has a topology when something in it fans out: a branch, or a branch inside a repeat's body.
     */
    private static boolean fansAnywhere(final Inst inst) {
        return fans(inst) || (loops(inst)
                && inst.arg(f(CODE), 1).asCall().insts().stream().anyMatch(Topology::fansAnywhere));
    }

    /**
     * THE COEFFICIENT AN INSTRUCTION LEAVES, from its contract's: a dom of none starts a stream (its range is the
     * stream), a dom of at most one applies per obj (its range multiplies the stream's), and any other dom takes the
     * stream whole (its range is what is left). The instruction's own coefficients then apply: a point copies, and a
     * span range is a sum of terms, one per exponent, as Inst traversals it: the zero step is the lhs itself, each positive
     * step leaves what the instruction leaves ({@code {0,8}plus} turns one obj into nine; {@code {0,1}sum} over three
     * is the three and their sum, four), and the negative steps traversal the declared converse, one pointed step per
     * exponent, else run as one blocked limbo per obj, which takes its point only when it runs. An exact span is one
     * composition and keeps the count. An instruction no contract types leaves any number.
     */
    private static cInt leaves(final cInt in, final Inst inst, final Inst contract) {
        if (null == contract || !contract.tid().hasDom() || !contract.tid().hasRng())
            return cInt.MAYBESOME();
        final cInt dom = contract.dom().c();
        final cInt rng = contract.rng().c();
        final cInt out = null == in || dom.isZero() ? rng
                : dom.within(dom.maybe()) ? in.mult(rng)
                : rng;
        final cInt point = inst.tid().p();
        final cInt span = inst.tid().s();
        final cInt pointed = null == point || point.isOne() ? out : out.mult(point);
        if (null == span || span.isExact())
            return pointed;
        if (null == in || null == span.min() || null == span.max())
            return pointed.mult(span.maybeSome());
        final long below = Math.max(0L, Math.min(span.max(), -1L) - span.min() + 1);
        final long above = Math.max(0L, span.max() - Math.max(span.min(), 1L) + 1);
        final cInt pointedIn = null == point || point.isOne() ? in : in.mult(point);
        final cInt zero = span.min() <= 0 && 0 <= span.max() ? pointedIn : cInt.ZERO();
        // the converse is claimed by the bare operation, read as Inst reads it (no span, no point)
        final Obj claim = 0 < below
                ? Machine.read(PendingWrites.decq(Inst.Helper.operationTid(contract.tid().s(null).cLess())))
                : noobj();
        final cInt negative = 0 >= below ? cInt.ZERO()
                : claim.isRec() && null != TheoryHelper.roleAddress(claim.asRec(), CONVERSE)
                ? pointedIn.mult(cInt.of(below))
                : in;
        return pointed.mult(cInt.of(above)).plus(zero).plus(negative);
    }

    private static Obj label(final cInt c) {
        return str("{" + c + "}");
    }
}
