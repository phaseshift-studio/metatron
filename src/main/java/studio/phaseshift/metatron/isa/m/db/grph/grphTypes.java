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

import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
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
     * {@link studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace#edges}). It is a directed labeled graph
     * ({@link #declareAlgebras()}), its two sorts the data at V and at E.
     */
    public static final Type PGRPH_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(PGRPH_TID, "a property graph: its vertices V and its edges E, as a graph's root reads")
            .isaPredicate(rec(uri("V"), T(REC_TID.maybeSome()), uri("E"), T(REL_TID.maybeSome())))
            .create();

    public static final fURI PGRPH_E_TID = PGRPH_TID.extend("E");

    /**
     * AN EDGE OF A GRAPH (Marko, 2026-12-28: "pgrph:E"): its relation, a tail's id to a head's, at the graph's
     * E/&lt;id&gt;, where a traversal and a step into a vertex anchor it and {@code @} reads it. Its properties are below
     * that address, at its prop, so its {@code >>} reads them there ({@link grphInstSet}). {@code *} strips the address,
     * so {@code *g:E/7} is a relation and no edge of a graph, as is a relation the graph holds as a property's value.
     */
    public static final Type PGRPH_E_TYPE = TypeBuilder.build()
            .tid(REL_TID)
            .vid(PGRPH_E_TID, "an edge of a graph: its relation, at the graph's E/<id>")
            .predicate((lhs, inst) -> grphInstSet.isEdge(inst.arg(0)) ? lhs : noobj())
            .create();

    /**
     * A PROPERTY GRAPH IS A DIRECTED LABELED GRAPH (Marko, 2026-12-27: "We should attach
     * labeled_binary_graph_theory to grphspace? Then grphspace's theory can be tested by our AlgebraTool test
     * framework"; 2026-12-28: its roles are grph's own instructions, and every edge of every graph theory has two ends,
     * so directed_labeled_graph_theory states no arity of its own): pgrph::T declares the theory over its two sorts, a
     * vertex's record and an edge's relation, and each role names the grph instruction that is it, as real's ring names
     * plus and mult. Each step takes zero or more edge labels, and an edge's label is its relation's type's name.
     * <ul>
     *   <li>adjV is both(), incE bothE() and incV bothV(): a loop is incident twice, as Gremlin returns it;</li>
     *   <li>outE(), inE(), outV(), inV(), out() and in() are their own roles;</li>
     *   <li>label is label().</li>
     * </ul>
     * It is staged at every set up, as the /m algebras are, so a later boot reads its own roles.
     */
    public static void declareAlgebras() {
        TypeBuilder.declare(PGRPH_TYPE, Algebra.of(rec(mutableMap(
                uri(GRAPH_FORM), rec(mutableMap(
                        uri(ADJ_V), auto_from_(grphInstSet.BOTH_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome())).tryToInst(),
                        uri(INC_E), auto_from_(grphInstSet.BOTHE_INST_TID.dom(REC_TID)
                                .rng(grphInstSet.LABELED_EDGES)).tryToInst(),
                        uri(INC_V), auto_from_(grphInstSet.BOTHV_INST_TID.dom(ALL).rng(REC_TID.maybeSome())).tryToInst(),
                        uri(OUT_E), auto_from_(grphInstSet.OUTE_INST_TID.dom(REC_TID)
                                .rng(grphInstSet.LABELED_EDGES)).tryToInst(),
                        uri(IN_E), auto_from_(grphInstSet.INE_INST_TID.dom(REC_TID)
                                .rng(grphInstSet.LABELED_EDGES)).tryToInst(),
                        uri(OUT_V), auto_from_(grphInstSet.OUTV_INST_TID.dom(ALL).rng(REC_TID.maybe())).tryToInst(),
                        uri(IN_V), auto_from_(grphInstSet.INV_INST_TID.dom(ALL).rng(REC_TID.maybe())).tryToInst(),
                        uri(OUT), auto_from_(grphInstSet.OUT_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome())).tryToInst(),
                        uri(IN), auto_from_(grphInstSet.IN_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome())).tryToInst(),
                        uri(LABEL), auto_from_(grphInstSet.LABEL_INST_TID.dom(ALL).rng(URI_TID)).tryToInst()),
                                     DIRECTED_LABELED_GRAPH_THEORY_TID, null)))));
    }
}
