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

package studio.phaseshift.metatron.isa.m.db.grph;

import org.apache.tinkerpop.gremlin.structure.Direction;
import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import java.util.Map;
import java.util.function.BiFunction;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * THE /m/db/grph TYPE DECLARATIONS, the sibling of {@link grphInstSet} as {@code mTypes} is {@code mInstSet}'s: the
 * instset's file stays the instset (its instructions, its rewrites, its Gremlin table), and its types are declared
 * here with their algebra, the theory instances each models. The addresses are declared against the {@code Tokens}
 * addresses only, and the algebra is staged by {@link #declareAlgebras()}, which the instset calls when it is set up.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class grphTypes {

    private grphTypes() {
    }

    public static final fURI PGRPH_TID = DB_ISA_TID.extend("grph").extend("pgrph");

    /**
     * A PROPERTY GRAPH IS ITS VERTICES AND ITS EDGES (Marko, 2026-12-24: "make *g yield [V=>rec::T, E=>rec::T] .. a
     * /m/db/grph/pgrph::T type with structure [V => rec::T, E=>rec::T]. that will set the stage nicely for expanding the
     * algebra of tp graphs"): what a graph's root reads as, each key a stream that the graph generates when the key is
     * accessed (an auto instruction: {@link studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace#vertices},
     * {@link studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace#edges}). It is a labeled binary graph
     * ({@link #declareAlgebras()}), its two sorts the data at V and at E.
     */
    public static final Type PGRPH_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(PGRPH_TID, "a property graph: its vertices V and its edges E, as a graph's root reads")
            .isaPredicate(rec(uri("V"), T(REC_TID.maybeSome()), uri("E"), T(REL_TID.maybeSome())))
            .create();

    /**
     * A PROPERTY GRAPH IS A LABELED BINARY GRAPH (Marko, 2026-12-27: "We should attach labeled_binary_graph_theory to
     * grphspace? Then grphspace's theory can be tested by our AlgebraTool test framework"): pgrph::T declares the theory,
     * each of its roles an instruction of the graph over both of its sorts ({@link #roles()}). It is staged at every set
     * up, as the /m algebras are, so a later boot reads its own roles.
     */
    public static void declareAlgebras() {
        TypeBuilder.declare(PGRPH_TYPE, Algebra.of(rec(mutableMap(
                uri(GRAPH_FORM), rec(roles(), LABELED_BINARY_GRAPH_THEORY_TID, null)))));
    }

    /**
     * THE ROLES OF A LABELED BINARY GRAPH, OVER BOTH OF A PROPERTY GRAPH'S SORTS. The theory's carrier is the graph's
     * elements, a vertex's record and an edge's relation, and each role is the graph's incidences OUT (a tail to its
     * edge) and IN (an edge to its head) read in either direction, as RelTest's model of the theory reads them: the edge
     * steps on a vertex and the endpoint steps on an edge. No one grph instruction is a role on both sorts (out() on an
     * edge reads its tail's in-edges, where outA reads the edges out of its head), so each role is an instruction of its
     * own, held by the theory instance and addressed below pgrph::T.
     * <ul>
     *   <li>outI = OUT + OUTᵀ: a vertex's out-edges (outE), an edge's tail (outV); inI = INᵀ + IN: a vertex's in-edges
     *   (inE), an edge's head (inV).</li>
     *   <li>outA = OUT·IN + IN·OUT: a vertex's out-adjacent vertices (out), the edges out of an edge's head; inA =
     *   INᵀ·OUTᵀ + OUTᵀ·INᵀ: a vertex's in-adjacent vertices (in), the edges into an edge's tail.</li>
     *   <li>Each labeled role takes a label and keeps the edges that carry it, and an edge's own tail or head only when it
     *   carries the label (outV(l), inV(l)).</li>
     *   <li>isa_edge: an edge is its relation.</li>
     * </ul>
     * A role returns values, as {@code *} reads them ({@link Space.Helper#detach}): an element is compared by what it is,
     * and the samples a theory is verified over are read so.
     */
    private static Map<Obj, Obj> roles() {
        final BiFunction<Obj, Inst, Obj> outIncidence = (lhs, inst) -> !lhs.isRel() ? grphInstSet.edgeTraversal(lhs, inst, Direction.OUT)
                : grphInstSet.labeled(lhs, inst) ? grphInstSet.edgeVertex(lhs, Direction.OUT) : noobj();
        final BiFunction<Obj, Inst, Obj> inIncidence = (lhs, inst) -> !lhs.isRel() ? grphInstSet.edgeTraversal(lhs, inst, Direction.IN)
                : grphInstSet.labeled(lhs, inst) ? grphInstSet.edgeVertex(lhs, Direction.IN) : noobj();
        final BiFunction<Obj, Inst, Obj> outAdjacency = (lhs, inst) -> !lhs.isRel() ? grphInstSet.vertexTraversal(lhs, inst, Direction.OUT)
                : grphInstSet.edgeTraversal(grphInstSet.edgeVertex(lhs, Direction.IN), inst, Direction.OUT);
        final BiFunction<Obj, Inst, Obj> inAdjacency = (lhs, inst) -> !lhs.isRel() ? grphInstSet.vertexTraversal(lhs, inst, Direction.IN)
                : grphInstSet.edgeTraversal(grphInstSet.edgeVertex(lhs, Direction.OUT), inst, Direction.IN);
        return mutableMap(
                uri(OUT_I), role(OUT_I, false, outIncidence),
                uri(IN_I), role(IN_I, false, inIncidence),
                uri(OUT_A), role(OUT_A, false, outAdjacency),
                uri(IN_A), role(IN_A, false, inAdjacency),
                uri(ISA_EDGE), instC(PGRPH_TID.extend(ISA_EDGE).dom(ALL).rng(BOOL_TID), lst(), lhs -> bool(lhs.isRel())),
                uri(OUT_IL), role(OUT_IL, true, outIncidence),
                uri(IN_IL), role(IN_IL, true, inIncidence),
                uri(OUT_AL), role(OUT_AL, true, outAdjacency),
                uri(IN_AL), role(IN_AL, true, inAdjacency));
    }

    /** A role over either sort, a labeled one taking the label its edges carry. */
    private static Inst role(final String role, final boolean labeled, final BiFunction<Obj, Inst, Obj> body) {
        return instC(PGRPH_TID.extend(role).dom(ALL).rng(ALL.maybeSome()), labeled ? lst(URI_TYPE) : lst(),
                (lhs, inst) -> Space.Helper.detach(body.apply(lhs, inst)));
    }
}
