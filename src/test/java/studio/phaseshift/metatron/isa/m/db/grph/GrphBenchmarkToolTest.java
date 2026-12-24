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
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.CONFIG;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * EVERY ROW IS ONE TRAVERSAL WRITTEN TWICE, as an mtron expression and as the raw Gremlin it stands for, and its
 * expected result ({@link GrphBenchmarkTool}). The mtron expression runs with the gremlin pushdown on and off, the
 * Gremlin through the space and raw, and the four results each equal the expected one. Every side's timings are kept,
 * and the class ends by logging them as one table.
 * <p>
 * The graphs are TinkerGraphs loaded with TinkerPop's toy datasets: the modern graph at {@code g:} and the Grateful
 * Dead graph at {@code gd:}, neither with a schema, so each label's type is inferred.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class GrphBenchmarkToolTest extends AbstractMetatronTest {

    private static final GraphittyLogger REPORT = Graphitty.log(GrphBenchmarkToolTest.class);
    private static final List<GrphBenchmarkTool.Measurement> MEASUREMENTS = new ArrayList<>();
    private static grphSpace modern;
    private static grphSpace grateful;

    @BeforeAll
    public static void mountGraphs() {
        InstSet.importInstSet(GRPH_ISA_TID);
        modern = graph(f("g:#"), f("g:"), f("/sys/space/grph/benchmark/g"), GraphLoader.MODERN);
        grateful = graph(f("gd:#"), f("gd:"), f("/sys/space/grph/benchmark/gd"), GraphLoader.GRATEFUL);
    }

    private static grphSpace graph(final fURI pattern, final fURI route, final fURI vid, final fURI dataset) {
        return grphSpace.of(rec(uri(PATTERN), uri(pattern),
                uri(CONFIG), rec(uri(grphSpace.DATASET), uri(dataset), uri(Graph.GRAPH), uri(TinkerGraph.class.getName())),
                uri(ROUTE), rec(uri(route), uri(""))), vid);
    }

    @AfterAll
    public static void report() {
        REPORT.warn("the grph benchmark in microseconds:\n%s", GrphBenchmarkTool.table(MEASUREMENTS));
        Machine.current().memory().removeSpace(modern.vid());
        Machine.current().memory().removeSpace(grateful.vid());
    }

    @ParameterizedTest
    @CsvSource(value = {
            // reads
            "*g:V/1>>name                              % g.V(1).values('name')                                      % 'marko' % -",
            "*g:V/1/age                                % g.V(1).values('age')                                       % 29 % -",
            "*g:V/+.count()                            % g.V().count()                                              % 6 % gremlin_count",
            "*g:E/+.count()                            % g.E().count()                                              % 6 % gremlin_count",
            "*g:person/+>>name                         % g.V().hasLabel('person').values('name')                    % {'marko','vadas','josh','peter'} % -",
            // the graph's root is the graph, a pgrph of its vertices and its edges (Marko, 2026-12-24)
            "*g:>>V.count()                            % g.V().count()                                              % 6 % -",
            // a read of edges' slice is one projection, and a product of reads of edges the product of their slices, each
            // arrow's range its head (2026-12-24)
            "*g:knows.-<(outV().vid() => inV().vid()).rng() % g.E().hasLabel('knows').inV()                       % {g:V/2,g:V/4} % gremlin",
            "*g:knows.mult(*g:created).rng()           % g.V().out('knows').out('created')                          % {g:V/5,g:V/3} % gremlin",
            "*g:E.mult(*g:E).rng()                     % g.V().out().out()                                          % {g:V/5,g:V/3} % gremlin",
            // a label's address is the stream of its elements (Marko, 2026-12-23)
            "*g:person.count()                         % g.V().hasLabel('person').count()                           % 4 % -",
            "*g:knows.count()                          % g.E().hasLabel('knows').count()                            % 2 % -",
            // path traversals
            "*g:V/1/OUT/knows/IN/name                  % g.V(1).outE('knows').inV().values('name')                  % {'vadas','josh'} % -",
            "*g:V/1/OUT/knows/IN/+.count()             % g.V(1).outE('knows').inV().count()                         % 2 % -",
            "*g:E/7/IN/name                            % g.E(7).inV().values('name')                                % 'vadas' % -",
            // instruction traversals
            "*g:V/1.out(knows)>>name                   % g.V(1).out('knows').values('name')                         % {'vadas','josh'} % gremlin",
            "*g:V/4.in(knows)>>name                    % g.V(4).in('knows').values('name')                          % 'marko' % gremlin",
            "*g:V/4.both(knows)>>name                  % g.V(4).both('knows').values('name')                        % 'marko' % gremlin",
            "*g:V/1.out()                              % g.V(1).out()                                               % {g:V/2,g:V/3,g:V/4} % gremlin",
            "*g:V/1.outE(knows)                        % g.V(1).outE('knows')                                       % {g:E/7,g:E/8} % gremlin",
            "*g:V/4.inE(knows)                         % g.V(4).inE('knows')                                        % g:E/8 % gremlin",
            "*g:V/1.outE(knows)>>weight                % g.V(1).outE('knows').values('weight')                      % {0.5,1.0} % gremlin",
            "*g:E/9.inV()>>name                        % g.E(9).inV().values('name')                                % 'lop' % gremlin",
            "*g:V/1.out(knows).out(created)>>name      % g.V(1).out('knows').out('created').values('name')          % {'ripple','lop'} % gremlin",
            "*g:V/+.out(created)>>name                 % g.V().out('created').values('name')                        % {'lop','lop','lop','ripple'} % gremlin",
            "*g:V/+.out(created).count()               % g.V().out('created').count()                               % 4 % gremlin",
            "*g:V/+.out().out()>>name                  % g.V().out().out().values('name')                           % {'ripple','lop'} % gremlin",
            // spans
            "*g:V/1.{2}out()>>name                     % g.V(1).out().out().values('name')                          % {'ripple','lop'} % gremlin",
            "*g:V/1.{0,2}out()>>name                   % g.V(1).emit().repeat(out()).times(2).values('name')        % {'marko','vadas','lop','josh','ripple','lop'} % gremlin",
            // filters and barriers
            "*g:person/+.isa([name=>'marko']).count()  % g.V().hasLabel('person').has('name','marko').count()       % 1 % gremlin_where_count",
            "*g:person/+.isa([age=>?>30])>>name        % g.V().hasLabel('person').has('age',P.gt(30)).values('name') % {'josh','peter'} % gremlin_where",
            "*g:V/+.take(2).count()                    % g.V().limit(2).count()                                     % 2 % gremlin_limit",
            "*g:person/+.skip(1).count()               % g.V().hasLabel('person').skip(1).count()                   % 3 % gremlin_skip",
    }, delimiter = '%', quoteCharacter = '"')
    public void testModern(final String mtron, final String gremlin, final String expected, final String pushdown) {
        this.check(modern, mtron, gremlin, expected, pushdown, 10, 30, true);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "*gd:V/+.count()                                    % g.V().count()                                          % 808 % gremlin_count",
            "*gd:E/+.count()                                    % g.E().count()                                          % 8049 % gremlin_count",
            "*gd:song/+.count()                                 % g.V().hasLabel('song').count()                         % 584 % gremlin_count",
            "*gd:artist/+.count()                               % g.V().hasLabel('artist').count()                       % 224 % gremlin_count",
            "*gd:V/+.out(followedBy).count()                    % g.V().out('followedBy').count()                        % 7047 % gremlin",
            "*gd:V/+.out(sungBy).count()                        % g.V().out('sungBy').count()                            % 501 % gremlin",
            "*gd:V/+.out(writtenBy).count()                     % g.V().out('writtenBy').count()                         % 501 % gremlin",
            "*gd:song/+.isa([name=>'DARK STAR'])>>performances  % g.V().hasLabel('song').has('name','DARK STAR').values('performances') % 219 % gremlin_where",
    }, delimiter = '%', quoteCharacter = '"')
    public void testGratefulDead(final String mtron, final String gremlin, final String expected, final String pushdown) {
        // one run a side: the Grateful Dead graph is 808 vertices and 8049 edges, and *gd:E/+.count() alone compiled for
        // about 3 s (a JFR profile, 2026-12-23)
        this.check(grateful, mtron, gremlin, expected, pushdown, 0, 1, true);
    }

    /**
     * THE TWO-STEP'S UNFUSED SIDE RUNS ON DEMAND (Marko, 2026-12-23): step by step, through 7047 followedBy edges to
     * 314932 paths, it takes half a minute and more, so each run checks its raw, space and fused sides, and
     * {@code -Dmetatron.grph.benchmark.unfused=true} runs its unfused side too.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*gd:V/+.out(followedBy).out(followedBy).count()    % g.V().out('followedBy').out('followedBy').count()      % 314932 % gremlin",
    }, delimiter = '%', quoteCharacter = '"')
    public void testGratefulDeadTwoStep(final String mtron, final String gremlin, final String expected, final String pushdown) {
        this.check(grateful, mtron, gremlin, expected, pushdown, 0, 1, Boolean.getBoolean("metatron.grph.benchmark.unfused"));
    }

    /**
     * The table reports what the fused side pushed down, each side's median and 95th percentile run in microseconds, and
     * each other side's median over raw's: of two runs, the median is the faster and the 95th percentile the slower. A
     * side not run is a dash, and so is a fused side that pushed nothing down.
     */
    @Test
    public void testTheTableReportsMediansAndRatios() {
        final String table = GrphBenchmarkTool.table(List.of(
                new GrphBenchmarkTool.Measurement("*g:V/1", "g.V(1)", "gremlin_count",
                        noobj(), noobj(), noobj(), noobj(), new long[]{4_000L, 2_000L}, new long[]{8_000L, 6_000L},
                        new long[]{1_000L, 3_000L}, new long[]{1_000L, 1_000L}),
                new GrphBenchmarkTool.Measurement("*g:V/2", "g.V(2)", "-",
                        noobj(), noobj(), noobj(), noobj(), new long[]{4_000L, 2_000L}, new long[0],
                        new long[]{1_000L, 3_000L}, new long[]{1_000L, 1_000L})));
        final List<List<String>> rows = table.lines().skip(1).map(line -> List.of(line.trim().split("\\s+"))).toList();
        assertEquals(List.of("*g:V/1", "gremlin_count", "2.0", "4.0", "6.0", "8.0", "1.0", "3.0", "1.0", "1.0", "2.0x", "6.0x", "1.0x"), rows.get(0));
        assertEquals(List.of("*g:V/2", "-", "2.0", "4.0", "-", "-", "1.0", "3.0", "1.0", "1.0", "2.0x", "-", "1.0x"), rows.get(1));
    }

    private void check(final grphSpace space, final String mtron, final String gremlin, final String expected,
                       final String pushdown, final int warmups, final int runs, final boolean withUnfused) {
        final Set<fURI> checks = Typer.Helper.enabled();
        final GrphBenchmarkTool.Measurement measurement = GrphBenchmarkTool.measure(space, mtron, gremlin, warmups, runs, withUnfused);
        MEASUREMENTS.add(measurement);
        assertEquals(checks, Typer.Helper.enabled(), "the type checks are back as they were");
        // A LOST PUSHDOWN FAILS ITS ROW (2026-12-24): what the fused side compiles to is part of the row, so a count the
        // plans stop taking shows here, not as a slower timing
        assertEquals(pushdown, measurement.pushdown(), () -> "the fused side's pushdown: " + mtron);
        final Obj result = objs(idem(expected).stream());
        LOG.warn("%s => %s", mtron, measurement.raw());
        assertEquals(result, measurement.raw(), () -> "raw gremlin: " + gremlin);
        assertEquals(result, measurement.space(), () -> "gremlin through the space: " + gremlin);
        assertEquals(result, measurement.fused(), () -> "pushed down: " + mtron);
        if (withUnfused)
            assertEquals(result, measurement.unfused(), () -> "unfused: " + mtron);
        else
            assertEquals(0, measurement.unfusedNanos().length, () -> "unfused, not run: " + mtron);
    }
}
