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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Referencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.HOP;
import static studio.phaseshift.metatron.Tokens.PARTS;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.Rewriter.Helper.contracts;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Partitioner.Helper.written;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.cut_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * law_parts, A PLACED ARGUMENT IS JOINED WHERE ITS PARTS LIVE (Marko, 2026-11-30): a walk join whose argument reads a
 * placed data set ({@code route=>[/data/g=>hash(<//{0,1}/data/g>)]}, or an alias of it), and whose left side is not itself
 * placed, runs at the places that hold the argument's parts, each lane joining the part its place holds:
 * <pre>
 *   a.mult(*g).sum()   |-&gt;  a.branch(cut(&lt;//0?hop=0&gt;, mult(*&lt;/data/g?hop=0&gt;)), …).sum()
 *   xs.mult(*g)        |-&gt;  xs.partition?&lt;=A{*}(rshift().hash(&lt;//{0,1}&gt;) =&gt; {&lt;//0?hop=0&gt; =&gt; mult(*&lt;/data/g?hop=0&gt;), …})
 * </pre>
 * ONE REC IS COPIED, A(Δ_p A): a matrix the join's left side is whole goes to every place, which joins it with the
 * rows it owns, so each place answers the walks through its vertices, and the fold after the join (sum) adds them, as
 * A·(B₀ + B₁) = A·B₀ + A·B₁. A STREAM IS ROUTED, (AΔ_p)(Δ_p A): each obj of a stream is a walk that ends at one vertex
 * (an edge, a traverser at its vertex), so it is sent to the place the route places that vertex at, the route's own
 * call keying the vertex as it keys the vertex's row (hash places a uri by its name), and joins only that place's part:
 * each obj answers there what it answers at home. CAPPED WITH end() (;), the chain after the join runs in the lanes,
 * its end() included, so a lane answers nothing: its results stay at the places and nothing comes home. A join whose
 * left side is the placed data set's own read is law_shard's (rows stay where they are). A JOIN WHOSE LEFT SIDE IS THE
 * CONVERSE OF ROWS PLACED AS ITS ARGUMENT runs where the rows are, (Δ_p A)ᵀ(Δ_p W): the shuffle between places.
 */
public final class Parts {

    private Parts() {
    }

    public static Code apply(final Code code) {
        final List<Inst> insts = code.insts();
        if (insts.stream().noneMatch(inst -> MULT_INST_TID.equals(inst.tid().basePath())))
            return code;
        final List<Inst> contracts = 2 > insts.size() ? List.of() : contracts(code);
        final StructureCompiler structure = Machine.current().compiler().structure();
        final Assigner assigner = structure.assigner();
        final Referencer referencer = structure.referencer();
        for (int i = 1; i < insts.size() && i - 1 < contracts.size(); i++) {
            final Inst join = insts.get(i);
            final Inst flowing = contracts.get(i - 1);
            if (!MULT_INST_TID.equals(join.tid().basePath()) || 1 != join.args().count() || null == flowing || !flowing.tid().hasRng()
                    || (1 == i && !placement(insts.getFirst(), assigner).isEmpty()))
                continue;
            final Rec right = placement(join.arg(0), assigner);
            final boolean capped = END_INST_TID.equals(insts.getLast().tid().basePath());
            // A CONVERSE OF ROWS PLACED AS THE ARGUMENT IS JOINED WHERE THE ROWS ARE: the converse turns a place's rows
            // around, so each arrow ends at a vertex the place owns, and the product joins that end with the argument's
            // entry keyed by the vertex. When one hash deals both, over the same places at the same weights (a term
            // read at its place, Assigner.Helper.samePlacement), that entry is at the same place, so the product is
            // (Δ_p A)ᵀ(Δ_p W) at each place: each lane takes the converse of its own rows and joins its own part of the
            // argument, and nothing is read home. The shuffle between places is this, its walks written below their
            // new ends' inboxes
            final Rec left = 2 == i && CONV_INST_TID.equals(insts.get(1).tid().basePath())
                    ? placement(insts.getFirst(), assigner) : rec();
            if (Assigner.Helper.samePlacement(left, right)) {
                final List<Obj> lanes = new ArrayList<>();
                for (final Map.Entry<fURI, fURI> pair : Assigner.Helper.colocatedParts(left, right)) {
                    final fURI own = pair.getKey();
                    // each lane reads in the two reads' place, so it carries their reading objs' copies
                    final List<Inst> lane = new ArrayList<>(from_(uri(referencer.read(own)).c(copies(insts.getFirst())))
                            .addInst(Shard.stated(insts.get(1), contracts.get(1)))
                            .mult_(from_(uri(referencer.read(pair.getValue())).c(copies(join.arg(0)))))
                            .insts());
                    if (capped)
                        for (int k = i + 1; k < insts.size(); k++)
                            lane.add(Shard.stated(insts.get(k), k < contracts.size() ? contracts.get(k) : null));
                    Shard.stampHop(lane, null);
                    lanes.add(cut_(uri(own.origin().q(HOP, jnt(0))), code(lane)).tryToInst());
                }
                final List<Inst> parted = new ArrayList<>(List.of(instB(BRANCH_INST_TID.dom(InstSet.A.maybe()), lst(lanes))));
                if (!capped && (i + 1 == insts.size() || !SUM_INST_TID.equals(insts.get(i + 1).tid().basePath())))
                    parted.add(instB(SUM_INST_TID.dom(REC_TID.maybeSome()).rng(REC_TID), lst()));
                if (!capped)
                    parted.addAll(insts.subList(i + 1, insts.size()));
                return code(parted);
            }
            final fURI carrier = flowing.rng().typeId();
            if (right.isEmpty() || !REC_TID.basePath().equals(carrier.basePath()))
                continue;
            final boolean one = carrier.c().isOne();
            // ONE REC TIMES A PLACED SET IS ONE REC (Marko, 2026-12-02: "*g * *g shouldn't require sum()"): the places' walks
            // join at home, as the product joins them when the set is kept whole, unless a sum after it joins them already
            final boolean joins = one && !capped && (i + 1 == insts.size() || !SUM_INST_TID.equals(insts.get(i + 1).tid().basePath()));
            final Obj call = right.atDirect(ROUTE);
            if (!one && !call.isCall())
                continue;
            final List<Obj> lanes = new ArrayList<>();
            for (final fURI part : Assigner.Helper.parts(right)) {
                final List<Inst> lane = new ArrayList<>(List.of(instB(MULT_INST_TID,
                        lst(instB(FROM_INST_TID, lst(uri(referencer.read(part)).c(copies(join.arg(0)))))))));
                // a capped join's chain runs in the lane, each step stating the types this machine typed it with, as a
                // law_shard lane's do (Shard.stated)
                if (capped)
                    for (int k = i + 1; k < insts.size(); k++)
                        lane.add(Shard.stated(insts.get(k), k < contracts.size() ? contracts.get(k) : null));
                Shard.stampHop(lane, null);
                final Obj place = uri(part.origin().q(HOP, jnt(0)));
                lanes.add(one ? instB(CUT_INST_TID, lst(place, code(lane).tryToInst())) : rel(place, code(lane).tryToInst()));
            }
            final List<Inst> key = new ArrayList<>(List.of(instB(RSHIFT_INST_TID, lst())));
            if (!one)
                key.addAll(call.asCall().insts());
            final List<Inst> parted = new ArrayList<>(insts.subList(0, i));
            parted.add(one ? instB(BRANCH_INST_TID.dom(InstSet.A.maybe()), lst(lanes))
                    : instB(PARTITION_INST_TID.dom(InstSet.A.maybeSome()), rec(code(key), objs(lanes))));
            if (joins)
                parted.add(instB(SUM_INST_TID.dom(REC_TID.maybeSome()).rng(REC_TID), lst()));
            if (!capped)
                parted.addAll(insts.subList(i + 1, insts.size()));
            return code(parted);
        }
        return code;
    }

    /**
     * Inspect a literal read to see whether its parts live at two or more places.
     */
    private static Rec placement(final Obj read, final Assigner assigner) {
        final Inst from = from(read);
        if (null == from || !from.arg(0).isUri())
            return rec();
        final fURI address = written(from.arg(0).uriValue());
        if (address.hasHost() || address.hasTemplates())
            return rec();
        final Rec placement = assigner.placement(address);
        return 2 > placement.atDirect(PARTS).lstValue().size() ? rec() : placement;
    }

    /**
     * The read a literal read makes: a lone from with one argument, or null.
     */
    private static Inst from(final Obj read) {
        final Inst from = read.isInst() ? read.asInst()
                : read.isCode() && 1 == read.asCode().insts().size() ? read.asCode().insts().getFirst() : null;
        return null != from && FROM_INST_TID.equals(from.tid().basePath()) && 1 == from.args().count() ? from : null;
    }

    /**
     * The copies of a read's reading obj, which a lane reading in its place carries (Space.Helper.counted).
     */
    private static cInt copies(final Obj read) {
        final Inst from = from(read);
        return null == from ? cInt.ONE() : from.arg(0).c();
    }
}
