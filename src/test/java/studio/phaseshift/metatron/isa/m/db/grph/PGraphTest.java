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

import org.apache.tinkerpop.gremlin.structure.Graph;
import org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.CONFIG;
import static studio.phaseshift.metatron.Tokens.IN_A;
import static studio.phaseshift.metatron.Tokens.OUT_A;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.SCHEMA;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.GRAPH_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * pgrph::T, A LABELED BINARY GRAPH (Marko, 2026-12-27): the type is held to the algebra it declares
 * ({@link grphTypes#declareAlgebras()}) over the TinkerPop modern graph, its two sorts the data at its V and at its E,
 * and every vertex and every edge a sample (Marko: "just give it the tinkerpop modern graph and all vertices and all
 * edges as samples"), with knows and created its labels.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class PGraphTest extends AbstractObjTest {

    private static grphSpace modern;

    @BeforeAll
    public static void mountModern() {
        InstSet.importInstSet(GRPH_ISA_TID);
        // the schema is a module read through fs:, which a test VM lacks
        ObjmtronSerializer.eval("fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs");
        InstSet.importInstSet(f("fs:boot/space/grph/modern.instset.mtron"));
        modern = grphSpace.of(rec(uri(PATTERN), uri(f("pg:#")),
                uri(CONFIG), rec(uri(grphSpace.DATASET), uri(GraphLoader.MODERN), uri(Graph.GRAPH), uri(TinkerGraph.class.getName())),
                uri(SCHEMA), uri(f("/tp3/modern")),
                uri(ROUTE), rec(uri(f("pg:")), uri(""))), f("/sys/space/grph/pgraph/pg"));
    }

    @AfterAll
    public static void unmountModern() {
        Machine.current().memory().removeSpace(modern.vid());
    }

    @Override
    protected AlgebraTester algebra() {
        return new AlgebraTester().register(grphTypes.PGRPH_TYPE, samples());
    }

    /**
     * A ROLE BOUND TO THE WRONG STEP FAILS THE THEORY: outA bound to inA's step reads a vertex's in-adjacent vertices,
     * which are no converse of the out-adjacent ones, so the theory's stored rules refuse it over the same samples.
     */
    @Test
    public void testARoleBoundToTheWrongStepFailsTheTheory() {
        final Rec declared = TheoryHelper.instance(grphTypes.PGRPH_TYPE, GRAPH_FORM);
        final Map<Obj, Obj> roles = new LinkedHashMap<>(declared.jvm());
        roles.put(uri(OUT_A), declared.at(uri(IN_A)));
        final AlgebraTool.GraphSamples samples = samples();
        checkEquality(LOG, bool(false), bool(AlgebraTool.verify(rec(roles, declared.tid(), null),
                List.of(samples.carrier(), samples.labelCarrier()), List.of(samples.elements(), samples.labels()))), true);
    }

    /**
     * A STRUCTURE'S NAMED PAIRS ARE TWO OF EACH SORT ({@link AlgebraTool.GraphSamples#of}): the first two vertices and the
     * first two edges, so a structure with fewer than two of either is refused by name, where its second sample was an
     * index past the end.
     */
    @Test
    public void testAStructureWithFewerThanTwoOfASortIsRefused() {
        final Obj lone = ObjmtronSerializer.parse("[V=>{[name=>'kit']},E=>{(a=>b),(b=>c)}]");
        final MTronException refused = assertThrows(MTronException.class,
                () -> AlgebraTool.GraphSamples.of(lone, uri("V"), uri("E"), URI_TYPE, List.of(uri("knows"))));
        assertTrue(refused.getMessage().contains("two vertices and two edges"), refused::getMessage);
    }

    /** the modern graph, every vertex and every edge a sample, and knows and created its labels */
    private static AlgebraTool.GraphSamples samples() {
        return AlgebraTool.GraphSamples.of(Machine.read(f("pg:")), uri("V"), uri("E"), URI_TYPE,
                List.of(uri("knows"), uri("created")));
    }

}
