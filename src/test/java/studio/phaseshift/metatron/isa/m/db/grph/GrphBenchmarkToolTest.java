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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.CONFIG;
import static studio.phaseshift.metatron.Tokens.LOCATION;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.SCHEMA;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE GRAPH BENCHMARK ON EMBEDDED TINKERGRAPHS ({@link AbstractGrphBenchmarkToolTest}): each dataset is loaded into a
 * TinkerGraph in this JVM, so a row's traversal side is Gremlin as Java code runs it on {@code graph.traversal()}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class GrphBenchmarkToolTest extends AbstractGrphBenchmarkToolTest {

    @BeforeAll
    public static void mountGraphs() {
        modern = graph(f("g:#"), f("g:"), f("/sys/space/grph/benchmark/g"), GraphLoader.MODERN, MODERN_SCHEMA);
        grateful = graph(f("gd:#"), f("gd:"), f("/sys/space/grph/benchmark/gd"), GraphLoader.GRATEFUL, GRATEFUL_SCHEMA);
    }

    private static grphSpace graph(final fURI pattern, final fURI route, final fURI vid, final fURI dataset,
                                   final fURI schema) {
        return grphSpace.of(rec(uri(PATTERN), uri(pattern),
                uri(CONFIG), rec(uri(grphSpace.DATASET), uri(dataset), uri(Graph.GRAPH), uri(TinkerGraph.class.getName())),
                uri(SCHEMA), rec(uri(LOCATION), uri(schema)),
                uri(ROUTE), rec(uri(route), uri(""))), vid);
    }

    @AfterAll
    public static void unmountGraphs() {
        report("embedded TinkerGraph");
        Machine.current().memory().removeSpace(modern.vid());
        Machine.current().memory().removeSpace(grateful.vid());
    }

    /**
     * The table reports what the fused side pushed down, each side's median and 95th percentile run in microseconds, and
     * each Gremlin-answering side's median over the traversal's: of two runs, the median is the faster and the 95th
     * percentile the slower. A side not run is a dash, and so is a fused side that pushed nothing down.
     */
    @Test
    public void testTheTableReportsMediansAndRatios() {
        final String table = GrphBenchmarkTool.table(List.of(
                new GrphBenchmarkTool.Measurement("*g:V/1", "g.V(1)", "gremlin_count",
                        noobj(), noobj(), noobj(), noobj(), noobj(), new long[]{9_000L, 7_000L}, new long[]{4_000L, 2_000L},
                        new long[]{8_000L, 6_000L}, new long[]{1_000L, 3_000L}, new long[]{3_000L, 2_000L},
                        new long[]{1_000L, 1_000L}),
                new GrphBenchmarkTool.Measurement("*g:V/2", "g.V(2)", "-",
                        noobj(), noobj(), noobj(), noobj(), noobj(), new long[]{9_000L, 7_000L}, new long[]{4_000L, 2_000L},
                        new long[0], new long[]{1_000L, 3_000L}, new long[]{3_000L, 2_000L}, new long[]{1_000L, 1_000L})));
        final List<List<String>> rows = table.lines().skip(1).map(line -> List.of(line.trim().split("\\s+"))).toList();
        assertEquals(List.of("*g:V/1", "gremlin_count", "7.0", "9.0", "2.0", "4.0", "6.0", "8.0", "1.0", "3.0", "2.0", "3.0",
                "1.0", "1.0", "2.0x", "6.0x", "1.0x", "2.0x"), rows.get(0));
        assertEquals(List.of("*g:V/2", "-", "7.0", "9.0", "2.0", "4.0", "-", "-", "1.0", "3.0", "2.0", "3.0",
                "1.0", "1.0", "2.0x", "-", "1.0x", "2.0x"), rows.get(1));
    }
}
