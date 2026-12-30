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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.grph.GrphBenchmarkTool.Runs;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

/**
 * EVERY ROW IS ONE TRAVERSAL WRITTEN TWICE, as an mtron expression and as the Gremlin it stands for, and its expected
 * result ({@link GrphBenchmarkTool}). The mtron expression runs with the gremlin pushdown on and off, the Gremlin
 * through the space, as a script and as a traversal, and the five results each equal the expected one. Every side's
 * timings are kept, and a backend's class ends by logging them as one table ({@link #report}).
 * <p>
 * The graphs are TinkerPop's toy datasets, mounted by the backend's class: the modern graph at {@code g:} and the
 * Grateful Dead graph at {@code gd:}, each with its schema ({@code /tp3/modern}, {@code /tp3/grateful}, modules in
 * boot/space/grph), so each label is declared when its graph mounts and a read of it is typed with nothing read (Marko,
 * 2026-12-25). A row names an element by the id TinkerGraph gives it, and a backend that mints its own ids reads each
 * row through {@link #ids}.
 * <p>
 * The mtron sides run with every type check off, as Gremlin checks nothing (Marko, 2026-12-23), with the machine's own
 * under {@code -Dmetatron.grph.benchmark.checks=on}, and both ways under {@code -Dmetatron.grph.benchmark.checks=both}:
 * each row then runs with them off and at once with them on, so the host's load is the same for the two, and the class
 * logs a table of each. The Grateful Dead rows run each side once, and
 * {@code -Dmetatron.grph.benchmark.warmups=<n>} and {@code -Dmetatron.grph.benchmark.runs=<n>} warm and time every
 * row's sides but its unfused one that many times. Every imported instruction set's rewrites are tried in each compile
 * (Marko, 2026-12-24: "if you import other instsets like tble or dcmnt, you have all their rewrites firing during
 * compilation"), so {@code -Dmetatron.grph.benchmark.imports=/m/db/tble,/m/db/dcmnt} imports them beside grph's, and
 * the table names the rewrites each instruction set adds.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractGrphBenchmarkToolTest extends AbstractMetatronTest {

    private static final GraphittyLogger REPORT = Graphitty.log(AbstractGrphBenchmarkToolTest.class);
    private static final List<GrphBenchmarkTool.Measurement> MEASUREMENTS = new ArrayList<>();
    private static final List<GrphBenchmarkTool.Measurement> CHECKED_MEASUREMENTS = new ArrayList<>();
    private static final String CHECKS = System.getProperty("metatron.grph.benchmark.checks", "off");
    protected static final fURI MODERN_SCHEMA = f("/tp3/modern");
    protected static final fURI GRATEFUL_SCHEMA = f("/tp3/grateful");
    protected static grphSpace modern;
    protected static grphSpace grateful;

    @BeforeAll
    public static void importGrph() {
        InstSet.importInstSet(GRPH_ISA_TID);
        // the schemas are modules read through fs:, which a test VM lacks
        ObjmtronSerializer.eval("fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs");
        InstSet.importInstSet(f("fs:boot/space/grph/modern.instset.mtron"));
        InstSet.importInstSet(f("fs:boot/space/grph/grateful.instset.mtron"));
        Stream.of(System.getProperty("metatron.grph.benchmark.imports", "").split(","))
                .filter(vid -> !vid.isBlank())
                .forEach(vid -> InstSet.importInstSet(f(vid.trim())));
    }

    /**
     * Log the measurements as a table for each way the type checks ran, named by the backend they ran on, the checks
     * they ran with, and the rewrites each compile tried: how many, by the instruction set each is a rewrite of.
     */
    protected static void report(final String backend) {
        final Map<String, Long> rewrites = Machine.current().instset().rewrites().stream()
                .map(rewrite -> rewrite.tid().toString())
                .collect(Collectors.groupingBy(tid -> tid.contains("/rewrite") ? tid.substring(0, tid.indexOf("/rewrite")) : tid,
                        TreeMap::new, Collectors.counting()));
        final long count = rewrites.values().stream().mapToLong(Long::longValue).sum();
        if (!MEASUREMENTS.isEmpty())
            REPORT.warn("the grph benchmark on %s in microseconds, type checks off, %d rewrites %s:\n%s", backend, count,
                    rewrites, GrphBenchmarkTool.table(MEASUREMENTS));
        if (!CHECKED_MEASUREMENTS.isEmpty())
            REPORT.warn("the grph benchmark on %s in microseconds, type checks %s, %d rewrites %s:\n%s", backend,
                    Typer.Helper.enabled(), count, rewrites, GrphBenchmarkTool.table(CHECKED_MEASUREMENTS));
    }

    /**
     * A row's text as this backend names its elements: each id TinkerGraph gives an element of the dataset, as the id
     * this backend gave it. A TinkerGraph names them as the rows do.
     */
    protected String ids(final grphSpace graph, final String text) {
        return text;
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
        this.check(modern, mtron, gremlin, expected, pushdown, new Runs(10, 30), new Runs(10, 30));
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
            // A KEYED READ THE SCHEMA TYPES IS GREMLIN'S (Marko, 2026-12-29): /tp3/grateful declares followedBy's weight
            // an int, so the run reads every weight with values('weight') in its one traversal, where the edges' own >>
            // read them one prop at a time (5.6 s on embedded TinkerGraph)
            "*gd:V/+.outE(followedBy)>>weight.count()           % g.V().outE('followedBy').values('weight').count()      % 7047 % gremlin",
            // A LABEL'S READ IS TYPED BY ITS SCHEMA'S DECLARATION, NOTHING READ (Marko, 2026-12-25): read to type it, as it
            // was on 2026-12-24, each compile of these read 224 artists and 501 writtenBy edges
            "*gd:artist.count()                                 % g.V().hasLabel('artist').count()                       % 224 % -",
            "*gd:writtenBy.count()                              % g.E().hasLabel('writtenBy').count()                    % 501 % -",
    }, delimiter = '%', quoteCharacter = '"')
    public void testGratefulDead(final String mtron, final String gremlin, final String expected, final String pushdown) {
        // one run a side: the Grateful Dead graph is 808 vertices and 8049 edges, and *gd:E/+.count() alone compiled for
        // about 3 s (a JFR profile, 2026-12-23)
        this.check(grateful, mtron, gremlin, expected, pushdown, new Runs(0, 1), new Runs(0, 1));
    }

    /**
     * THE TWO-STEP'S UNFUSED SIDE RUNS ON DEMAND (Marko, 2026-12-23): step by step, through 7047 followedBy edges to
     * 314932 paths, it takes half a minute and more, so each run checks its other sides, and
     * {@code -Dmetatron.grph.benchmark.unfused=true} runs its unfused side too.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*gd:V/+.out(followedBy).out(followedBy).count()    % g.V().out('followedBy').out('followedBy').count()      % 314932 % gremlin",
    }, delimiter = '%', quoteCharacter = '"')
    public void testGratefulDeadTwoStep(final String mtron, final String gremlin, final String expected, final String pushdown) {
        this.check(grateful, mtron, gremlin, expected, pushdown, new Runs(0, 1),
                Boolean.getBoolean("metatron.grph.benchmark.unfused") ? new Runs(0, 1) : Runs.NONE);
    }

    /**
     * A KEYED READ FOLDS WHERE THE LABELS ITS EDGE STEP NAMES DECLARE IT (review, 2026-12-30): /tp3/grateful declares a
     * weight on followedBy alone, so a run reads outE(followedBy)>>weight with values('weight'), and a run that reaches
     * a label declaring none, sungBy named or every label of E (outE()), ends before >>weight. Compiled, not run: the
     * edges' own >> reads 7047 weights in seconds. Each row: the chain % the script its gremlin call runs.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*gd:V/+.outE(followedBy)>>weight.count()         % g.V().outE('followedBy').values('weight').count()",
            "*gd:V/+.outE(followedBy,sungBy)>>weight.count()  % g.V().outE('followedBy','sungBy')",
            "*gd:V/+.outE(sungBy)>>weight.count()             % g.V().outE('sungBy')",
            "*gd:V/+.outE()>>weight.count()                   % g.V().outE()",
    }, delimiter = '%', quoteCharacter = '"')
    public void testAKeyedReadFoldsWhereItsLabelsDeclareIt(final String mtron, final String script) {
        final Obj compiled = Machine.compile(mtron);
        final List<Inst> calls = (compiled.isCall() ? compiled.asCall().insts() : List.<Inst>of()).stream()
                .filter(inst -> grphInstSet.GREMLIN_INST_TID.equals(inst.tid().basePath()))
                .toList();
        assertEquals(1, calls.size(), () -> "one gremlin call: " + compiled);
        assertEquals(script, calls.getFirst().arg((int) calls.getFirst().args().count() - 1).strValue(),
                () -> "the run's script: " + compiled);
    }

    private void check(final grphSpace graph, final String row, final String script, final String expected,
                       final String pushdown, final Runs runs, final Runs unfusedRuns) {
        final String mtron = this.ids(graph, row);
        final String gremlin = this.ids(graph, script);
        final Set<fURI> checks = Typer.Helper.enabled();
        final Obj result = objs(idem(this.ids(graph, expected)).stream());
        for (final boolean checked : "both".equals(CHECKS) ? List.of(false, true) : List.of("on".equals(CHECKS))) {
            final GrphBenchmarkTool.Measurement measurement = GrphBenchmarkTool.measure(graph, mtron, gremlin,
                    checked ? checks : Set.of(),
                    new Runs(Integer.getInteger("metatron.grph.benchmark.warmups", runs.warmups()),
                            Integer.getInteger("metatron.grph.benchmark.runs", runs.runs())), unfusedRuns);
            (checked ? CHECKED_MEASUREMENTS : MEASUREMENTS).add(measurement);
            assertEquals(checks, Typer.Helper.enabled(), "the type checks are back as they were");
            // A LOST PUSHDOWN FAILS ITS ROW (2026-12-24): what the fused side compiles to is part of the row, so a count
            // the plans stop taking shows here, not as a slower timing
            assertEquals(pushdown, measurement.pushdown(), () -> "the fused side's pushdown: " + mtron);
            LOG.warn("%s => %s", mtron, measurement.traversal());
            assertEquals(result, measurement.traversal(), () -> "gremlin as a traversal: " + gremlin);
            assertEquals(result, measurement.script(), () -> "gremlin as a script: " + gremlin);
            assertEquals(result, measurement.space(), () -> "gremlin through the space: " + gremlin);
            assertEquals(result, measurement.fused(), () -> "pushed down: " + mtron);
            if (Runs.NONE.equals(unfusedRuns))
                assertEquals(0, measurement.unfusedNanos().length, () -> "unfused, not run: " + mtron);
            else
                assertEquals(result, measurement.unfused(), () -> "unfused: " + mtron);
        }
    }
}
