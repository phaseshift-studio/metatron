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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.Tokens.CONFIG;
import static studio.phaseshift.metatron.Tokens.LOCATION;
import static studio.phaseshift.metatron.Tokens.IN;
import static studio.phaseshift.metatron.Tokens.LAW;
import static studio.phaseshift.metatron.Tokens.OUT;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.REASON;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.SCHEMA;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.GRAPH_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.REC_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.REL_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * pgrph::T, A DIRECTED LABELED GRAPH (Marko, 2026-12-27; 2026-12-28: "all graph_theories will be vertex/edge
 * distinctions"): the type is held to the algebra it declares ({@link grphTypes#declareAlgebras()}), each role grph's own
 * instruction, over the TinkerPop modern graph, its two sorts the data at its V and at its E, and every vertex and every
 * edge a sample, as the graph returns it (Marko: "just give it the tinkerpop modern graph and all vertices and all edges
 * as samples"), with knows and created its labels.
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
                uri(SCHEMA), rec(uri(LOCATION), uri(f("/tp3/modern"))),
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
     * THE SAMPLES ARE THE GRAPH'S ELEMENTS AS ITS STEPS RETURN THEM: a vertex's record anchored at its V/&lt;id&gt; and an
     * edge's relation at its E/&lt;id&gt;, so marko's out-edges, as outE() returns them, are samples. The vertices' carrier
     * is a record's and the edges' a relation's.
     */
    @Test
    public void testTheSamplesAreTheGraphsElements() {
        final AlgebraTool.GraphSamples samples = samples();
        checkEquality(LOG, REC_TYPE, samples.vertexCarrier(), true);
        checkEquality(LOG, REL_TYPE, samples.edgeCarrier(), true);
        assertEquals(Set.of("pg:V/1", "pg:V/2", "pg:V/3", "pg:V/4", "pg:V/5", "pg:V/6"), addresses(samples.vertices()));
        assertEquals(Set.of("pg:E/7", "pg:E/8", "pg:E/9", "pg:E/10", "pg:E/11", "pg:E/12"), addresses(samples.edges()));
        final List<Obj> outE = ObjmtronSerializer.eval("@pg:V/1.outE()").stream().toList();
        assertEquals(Set.of("pg:E/7", "pg:E/8", "pg:E/9"), addresses(outE));
        assertEquals(Set.copyOf(outE), samples.edges().stream().filter(outE::contains).collect(Collectors.toSet()));
    }

    /**
     * ELEMENTS ARE COUNTED BY THEIR IDENTITY, AND A LOOP IS INCIDENT TWICE (review, 2026-12-28): eq compares a relation's
     * or a record's facts, never its address, so the rules count each element at its address. The theory holds over the
     * modern graph with a second knows edge from marko to vadas, the same label and the same ends as E/7, with a vertex
     * whose record is vadas's, and with a knows loop at josh, which bothE() and bothV() return twice.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "parallel % 6 % 7",
            "twin     % 7 % 6",
            "loop     % 6 % 7",
    }, delimiter = '%')
    public void testTheTheoryHoldsOverEqualElementsAndALoop(final String variant, final int vertices, final int edges) {
        final var g = modern.sjvm();
        switch (variant) {
            case "parallel" -> g.V(1).as("m").V(2).addE("knows").from("m").property(org.apache.tinkerpop.gremlin.structure.T.id, 13)
                    .property("weight", 0.5).iterate();
            case "twin" -> g.addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 13).property("name", "vadas")
                    .property("age", 27).iterate();
            case "loop" -> g.V(4).as("j").addE("knows").from("j").to("j").property(org.apache.tinkerpop.gremlin.structure.T.id, 13)
                    .property("weight", 1.0).iterate();
            default -> throw MTronException.of("%s is no variant of the modern graph", variant);
        }
        try {
            final AlgebraTool.GraphSamples samples = samples();
            assertEquals(List.of(vertices, edges), List.of(samples.vertices().size(), samples.edges().size()));
            new AlgebraTester().register(grphTypes.PGRPH_TYPE, samples).verify();
        } finally {
            if ("twin".equals(variant)) g.V(13).drop().iterate();
            else g.E(13).drop().iterate();
        }
    }

    /**
     * A ROLE BOUND TO THE WRONG STEP FAILS THE THEORY: out bound to in() returns a vertex's in-adjacent vertices, which
     * are no heads of its out-edges, so the laws that read out fail over the same samples, directed_incidence (out =
     * outE.inV, adjV = out + in) and labeled_incidence (out(l) = outE(l).inV), and incidence, which reads no out, holds.
     */
    @Test
    public void testARoleBoundToTheWrongStepFailsTheTheory() {
        final Rec declared = TheoryHelper.instance(grphTypes.PGRPH_TYPE, GRAPH_FORM);
        final Map<Obj, Obj> roles = new LinkedHashMap<>(declared.jvm());
        roles.put(uri(OUT), declared.at(uri(IN)));
        final Type wrong = TypeBuilder.build().tid(REC_TYPE.tid()).vid(f("/pgraph_test/out_bound_to_in"))
                .law(rec(uri(GRAPH_FORM), rec(roles, declared.tid(), null))).create();
        PendingWrites.drainUnder(f("/pgraph_test"));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(wrong, GRAPH_LAWS, samples());
        assertEquals(List.of(Law.directed_incidence.name(), Law.labeled_incidence.name()), laws(report.failed()),
                     () -> report.toRec().toString());
        assertEquals(List.of(Law.incidence.name()), laws(report.holds()), () -> report.toRec().toString());
    }

    /**
     * ONE VERTEX AND ONE EDGE ARE SAMPLES ENOUGH ({@link AlgebraTool.GraphSamples#of}): every graph law reads a vertex
     * and an edge, and a verify draws its samples with repeats.
     */
    @Test
    public void testOneVertexAndOneEdgeAreSamplesEnough() {
        final AlgebraTool.GraphSamples lone = AlgebraTool.GraphSamples.of(ObjmtronSerializer.parse("[V=>[name=>'kit'],E=>(a=>b)]"),
                                                                          uri("V"), uri("E"), URI_TYPE, List.of(uri("knows")));
        assertEquals(List.of(1, 1), List.of(lone.vertices().size(), lone.edges().size()));
    }

    /**
     * A STRUCTURE WITH NO VERTEX OR NO EDGE IS REFUSED BY NAME ({@link AlgebraTool.GraphSamples#of}), the counts it holds
     * at each sort's key in the message. Each row: the structure % its vertices % its edges.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[V=>[name=>'kit']]  % 1 % 0",
            "[E=>(a=>b)]         % 0 % 1",
    })
    public void testAStructureWithNoVertexOrNoEdgeIsRefused(final String structure, final int vertices, final int edges) {
        final Obj graph = ObjmtronSerializer.parse(structure);
        final MTronException refused = assertThrows(MTronException.class,
                () -> AlgebraTool.GraphSamples.of(graph, uri("V"), uri("E"), URI_TYPE, List.of(uri("knows"))));
        assertEquals(MTronException.of("a graph's samples need a vertex and an edge at least, as every graph law reads one of "
                                               + "each: %s holds %s at %s and %s at %s", graph.tid(), vertices, uri("V"), edges, uri("E")).getMessage(),
                     refused.getMessage());
    }

    /**
     * SAMPLES A GRAPH LAW CANNOT READ LEAVE IT UNCHECKABLE, never failed. Each row: the samples, the modern graph's but
     * for one change (no label; an edge, no value of the vertex carrier, as the vertex sample; a vertex sample counted
     * twice) % the reason every law gives.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "no_labels            % the labeled graph requires a label carrier and samples",
            "edge_among_vertices  % each sort needs samples, each one value of its carrier",
            "vertex_counted_twice % each sort needs samples, each one value of its carrier",
    })
    public void testSamplesTheLawsCannotReadLeaveThemUncheckable(final String change, final String reason) {
        final AlgebraTool.GraphSamples given = samples();
        final AlgebraTool.GraphSamples unreadable = switch (change) {
            case "no_labels" -> new AlgebraTool.GraphSamples(given.vertexCarrier(), given.vertices(), given.edgeCarrier(),
                                                             given.edges(), given.labelCarrier(), List.of());
            case "edge_among_vertices" -> new AlgebraTool.GraphSamples(given.vertexCarrier(), List.of(given.edges().getFirst()),
                                                                       given.edgeCarrier(), given.edges(), given.labelCarrier(), given.labels());
            case "vertex_counted_twice" -> new AlgebraTool.GraphSamples(given.vertexCarrier(), List.of(given.vertices().getFirst().c(2L)),
                                                                        given.edgeCarrier(), given.edges(), given.labelCarrier(), given.labels());
            default -> throw MTronException.of("%s is no change to the modern graph's samples", change);
        };
        final AlgebraTool.Report report = AlgebraTool.analyzeType(grphTypes.PGRPH_TYPE, GRAPH_LAWS, unreadable);
        assertEquals(GRAPH_LAWS.stream().map(Enum::name).toList(), laws(report.uncheckable()), () -> report.toRec().toString());
        for (final Obj entry : report.uncheckable().lstValue())
            assertEquals(reason, entry.asRec().atDirect(uri(REASON)).strValue(), () -> report.toRec().toString());
    }

    /** the laws pgrph::T states, as directed_labeled_graph_theory refines directed_graph_theory, which refines graph_theory */
    private static final List<Law> GRAPH_LAWS = List.of(Law.incidence, Law.directed_incidence, Law.labeled_incidence);

    /** each verdict's law */
    private static List<String> laws(final Lst verdicts) {
        return verdicts.lstValue().stream().map(verdict -> verdict.asRec().atDirect(uri(LAW)).uriValue().name()).toList();
    }

    /** each element's address */
    private static Set<String> addresses(final List<Obj> elements) {
        return elements.stream().map(element -> String.valueOf(element.vid())).collect(Collectors.toSet());
    }

    /** the modern graph, every vertex and every edge a sample, and knows and created its labels */
    private static AlgebraTool.GraphSamples samples() {
        return AlgebraTool.GraphSamples.of(Machine.read(f("pg:")), uri("V"), uri("E"), URI_TYPE,
                List.of(uri("knows"), uri("created")));
    }

}
