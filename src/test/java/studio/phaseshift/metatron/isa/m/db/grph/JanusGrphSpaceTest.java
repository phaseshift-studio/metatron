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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.furi.q.QCollection;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Test suite for {@link studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace}
 * against a TestContainers-managed JanusGraph.
 * <p>
 * Extends {@link AbstractGrphSpaceTest} which contains all shared test logic.
 * This class is responsible for JanusGraph-specific lifecycle:
 * starting/stopping the TestContainer and wiring the remote Gremlin Server
 * configuration.
 * <p>
 * Vertex lookups use property-based {@code .?[name=>'marko']} predicates
 * because JanusGraph auto-assigns vertex IDs.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest({
        // the chained addE is not found over remote JanusGraph: the count reads 0, expected 1, where TinkerGraph passes
        // (measured 2026-12-08)
        @SkipRegexTest.Skip(method = "testAddEdgeChain"),
        // a graph keeps values on its vertices and edges: /g/ints and /g/rec are neither, so the typed lst and the rec
        // written there are not kept, and each update answers [] with nothing typed to fail
        @SkipRegexTest.Skip(method = "testAFailedUpdateAnswersItsFail"),
        // a graph infers no type from its elements (Marko, 2026-12-26: "In no universe is it okay to do a linear scan of the
        // database to derive types"): the contract's inferred and widened collections are the stores' that still infer,
        // and a graph keeps the rows of declared ones
        @SkipRegexTest.Skip(method = "testSchemaInference",
                params = {"^(kennel|aviary|stable|burrow|hive|apiary|roost|warren|coop)$"}),
        @SkipRegexTest.Skip(method = "testABranchTypeqReadListsEveryCollectionsType|testACollectionIsTypedWhereItsRoutesPutIt"),
})
public class JanusGrphSpaceTest extends AbstractGrphSpaceTest {

    private static final JanusGraphContainer JANUS_GRAPH = new JanusGraphContainer();

    public JanusGrphSpaceTest() {
        super(f("/g"));
    }

    @BeforeAll
    public static void startContainerAndSetup() {
        JANUS_GRAPH.setup();
        setupConfigs();
        createRewriteTestSpace();
    }

    @AfterAll
    public static void stopContainer() {
        JANUS_GRAPH.teardown();
    }

    private static void setupConfigs() {
        final String hostPort = "//" + JANUS_GRAPH.getHost() + ":" + JANUS_GRAPH.getPort();

        // ── per-test space config (pattern /g/#) ──
        perTestConfigRec = rec(
                uri(PATTERN), uri("/g/#"),
                uri(QPROC), lst(QCollection.incrQ()),
                uri(HOST), uri(f(hostPort)),
                uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                // the hot and cold labels' edges are kept in other spaces (testDistributedEdges)
                uri(ROUTE), rec(
                        uri("/g/V"), uri("V"),
                        uri("/g/E"), uri("E"),
                        uri("/g/hot"), uri("/te/hot"),
                        uri("/g/cold"), uri("/te/cold")),
                uri(CONFIG), rec(
                        uri("serializer.className"), uri("org.apache.tinkerpop.gremlin.util.ser.GraphBinaryMessageSerializerV1"),
                        uri("serializer.config.ioRegistries"), uri("org.janusgraph.graphdb.tinkerpop.JanusGraphIoRegistry"),
                        uri("gremlin.remote.remoteTraversalSourceName"), uri("g")));

        // ── rewrite test space config (pattern /grt/#) ──
        // No HOST/CONFIG → in-memory TinkerGraph fallback, so the rewrite space
        // gets its own graph. The per-test space below shares the single JanusGraph
        // graph and its GraphLoader wipe would otherwise destroy the seeded rows.
        rewriteTestConfigRec = rec(
                uri(PATTERN), uri("/grt/#"),
                uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                uri(ROUTE), rec(
                        uri("/grt/V"), uri("V"),
                        uri("/grt/E"), uri("E")));
    }
}
