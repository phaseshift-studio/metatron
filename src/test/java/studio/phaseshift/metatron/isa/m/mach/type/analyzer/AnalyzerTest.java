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

package studio.phaseshift.metatron.isa.m.mach.type.analyzer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ComputerPlan;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.RawComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.SingleComputer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis.TIMER_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * analyzer::T — A COMPONENT'S STATISTICS, in the typer's and the tracer's form (Marko, 2026-11-13). The meters are
 * lock-free cells that lose no count under contention; the analysis built from them is a VALUE, nested as deep as each
 * probe's path, and merges as a monoid; every component's analyzer is answered by the machine's space — read live,
 * written in place, subscribed to through one {@code ?subq} registry — and publishes at most once per step after a
 * change; and a profile measures exactly the runs it scopes.
 * <p>
 * Each test that touches a machine's analyzers pushes a machine of its own: a pushed machine's components carry fresh
 * meters, and the methods of a class share its root.
 */
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
public class AnalyzerTest extends AbstractMetatronTest {

    /**
     * how long to wait for a publication: several steps, so a scheduled one has surely been received
     */
    private static final long PUBLISHED_MS = 4 * BasicAnalyzer.DEFAULT_STEP;

    @Test
    void shouldRetainMeasurementsWhileInactive() {
        final Analyzer analyzer = new BasicAnalyzer();
        final AtomicInteger samples = new AtomicInteger();
        analyzer.incr(f("events"), 2).record(f("duration"), 7).mean(f("average"), 4);
        analyzer.gauge(f("sample"), samples::incrementAndGet);
        assertEquals(1.0, analyzer.analysis().at("sample").realValue());
        analyzer.active(false);
        analyzer.incr(f("events"), 9).record(f("duration"), 11).mean(f("average"), 10).set(f("new"), 3);
        final Analysis paused = analyzer.analysis();
        assertEquals(2L, read(paused, "events"));
        assertEquals(7L, read(paused, "duration/total"));
        assertEquals(4.0, paused.at("average").realValue());
        assertEquals(1.0, paused.at("sample").realValue());
        assertTrue(paused.at("new").isNoObj());
        analyzer.active(true).incr(f("events"), 1).mean(f("average"), 6);
        final Analysis resumed = analyzer.analysis();
        assertEquals(3L, read(resumed, "events"));
        assertEquals(5.0, resumed.at("average").realValue());
        assertEquals(2.0, resumed.at("sample").realValue());
    }

    @Test
    void testMeanGauge() {
        final Analyzer analyzer = new BasicAnalyzer();
        final fURI probe = f("inst_per_code");
        analyzer.mean(probe, 0).mean(probe, 3);
        assertEquals(1.5d, analyzer.analysis().at(uri(probe)).realValue());
        analyzer.set(probe, 7);
        assertEquals(7.0d, analyzer.analysis().at(uri(probe)).realValue());
        analyzer.mute(probe, true).mean(probe, 20).mute(probe, false).mean(probe, 4);
        assertEquals(4.0d, analyzer.analysis().at(uri(probe)).realValue());
    }

    private static Analysis measured(final long sent, final long... splits) {
        final Analyzer analyzer = new BasicAnalyzer();
        analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), sent);
        for (final long split : splits)
            analyzer.record(f(APPLY).extend(f(SPLIT)), split);
        return analyzer.analysis();
    }

    private static long read(final Obj analysis, final String path) {
        return analysis.asRec().at(uri(path)).orElse(jnt(0)).intValue();
    }

    /**
     * wait for {@code done}, a few seconds at most: a barrier where a fixed sleep would race a late thread
     */
    private static void await(final BooleanSupplier done, final String what) {
        final long deadline = System.currentTimeMillis() + 5000L;
        while (!done.getAsBoolean()) {
            assertTrue(System.currentTimeMillis() < deadline, "timed out waiting for " + what);
            CommonUtil.sleepThread(10L);
        }
    }

    /**
     * the count once it holds for two steps, a few seconds at most: quiet is a count that stops moving, which a late
     * publication only delays and a loop never reaches
     */
    private static long quiet(final LongSupplier count, final String what) {
        final long deadline = System.currentTimeMillis() + 10_000L;
        long before = count.getAsLong();
        while (true) {
            CommonUtil.sleepThread(2 * BasicAnalyzer.DEFAULT_STEP);
            final long now = count.getAsLong();
            if (now == before)
                return now;
            assertTrue(System.currentTimeMillis() < deadline, what + " never went quiet: " + before + " -> " + now);
            before = now;
        }
    }

    /**
     * the probes a processor that profiles nothing keeps: the machine's evaluations, counted and timed
     */
    private static final Set<Obj> PROCESSOR_TOTALS = Set.of(uri(COMPUTER), uri(Processor.EVAL_PROBE), uri(Processor.TIME_PROBE));

    /**
     * the computers of {@code machine}'s processor that hold a profile, in the order they were minted — what
     * {@code ~::proc/comp/+/analyzer} reads
     */
    private static List<BasicSwarmComputer> profiled(final Machine machine) {
        return machine.processor().computers().jvm().values().stream()
                .filter(obj -> obj instanceof BasicSwarmComputer computer && computer.jvm().get(Analyzer.KEY) instanceof Analyzer)
                .map(obj -> (BasicSwarmComputer) obj)
                .toList();
    }

    /**
     * a format's table, a row a list of cells: each cut where its column's name starts in the header, which names
     * {@code columns} in turn, so a blank cell stays blank and a column the header names beyond them shows in the last
     */
    private static List<List<String>> cells(final String format, final List<String> columns) {
        final List<String> lines = format.lines().filter(line -> !line.isBlank()).toList();
        final List<Integer> starts = new ArrayList<>();
        int from = 0;
        for (final String column : columns) {
            final int start = lines.getFirst().indexOf(column, from);
            assertTrue(start >= 0, "the header names " + columns + ": " + format);
            starts.add(start);
            from = start + column.length();
        }
        return lines.stream().map(line -> IntStream.range(0, starts.size()).mapToObj(i -> line.substring(
                Math.min(line.length(), starts.get(i)),
                i + 1 < starts.size() ? Math.min(line.length(), starts.get(i + 1)) : line.length()).strip()).toList()).toList();
    }

    // ======================== the types ========================

    @ParameterizedTest
    @CsvSource(value = {
            // a meter's tid is its kind
            "counter::5                                              % counter::5",
            "gauge::0.5                                              % gauge::0.5",
            "timer::[count=>2,total=>30,min=>10,max=>20]>>total      % 30",
            "timer::[count=>2]                                       % <ERROR>",
            "timer::[count=>2,total=>'long',min=>10,max=>20]         % <ERROR>",
            // an analyzer's settings are typed
            "analyzer::[step=>500]>>step                             % 500",
            "analyzer::[profile=>/p/run_1]>>profile                  % /p/run_1",
            "analyzer::[step=>'fast']                                % <ERROR>",
            "analyzer::[profile=>true]                               % <ERROR>",
            "analyzer::[profile=>3]                                  % <ERROR>",
    }, delimiter = '%')
    void testMeterAndAnalyzerTypes(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // ======================== the meters ========================

    /**
     * A PROBE NESTS AS DEEP AS ITS PATH: per_inst/0/time is per_inst => [0 => [time => timer]], which is what a read
     * traversals — a flat key holding slashes would be a key no path reaches.
     */
    @Test
    void shouldNestAProbeAsDeepAsItsPath() {
        final Analyzer analyzer = new BasicAnalyzer();
        analyzer.incr(f(PER_INST).extend(f("0").extend(MONAD_IN)), 3L);
        analyzer.record(f(PER_INST).extend(f("0").extend(TIME)), 40L);
        analyzer.record(f(PER_INST).extend(f("0").extend(TIME)), 10L);
        analyzer.record(f(PER_INST).extend(f("1").extend(TIME)), 7L);
        final Analysis analysis = analyzer.analysis();
        assertEquals(3L, read(analysis, "per_inst/0/monad_in"), "the counter sits at its path: " + analysis);
        assertEquals(TIMER_TID, analysis.at(uri("per_inst/0/time")).tid().basePath(), "a timer is typed by its kind");
        assertEquals(2L, read(analysis, "per_inst/0/time/count"), "two observations");
        assertEquals(50L, read(analysis, "per_inst/0/time/total"), "their sum");
        assertEquals(10L, read(analysis, "per_inst/0/time/min"), "the least");
        assertEquals(40L, read(analysis, "per_inst/0/time/max"), "the greatest");
        assertEquals(7L, read(analysis, "per_inst/1/time/max"), "and a sibling probe is its own");
    }

    /**
     * A gauge is a point in time: the last reading stands.
     */
    @Test
    void shouldKeepTheLastReadingOfAGauge() {
        final Analyzer analyzer = new BasicAnalyzer();
        analyzer.set(f(WIRE).extend(f(OPEN)), 3.5d);
        analyzer.set(f(WIRE).extend(f(OPEN)), 1.25d);
        assertEquals(1.25d, analyzer.analysis().at(uri("wire/open")).realValue(), 0.0d);
    }

    /**
     * THE METERS LOSE NOTHING UNDER CONTENTION: eight threads hammer one counter and one timer, and every increment
     * and every observation is in the analysis — which a read-modify-write rec could not promise.
     */
    @Test
    void shouldLoseNoCountUnderContention() throws Exception {
        final Analyzer analyzer = new BasicAnalyzer();
        final int threads = 8;
        final int each = 25_000;
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            final List<Future<?>> running = IntStream.range(0, threads).<Future<?>>mapToObj(t -> pool.submit(() -> {
                for (int i = 1; i <= each; i++) {
                    analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
                    analyzer.record(f(APPLY).extend(f(SPLIT)), i);
                }
            })).toList();
            for (final Future<?> run : running)
                run.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        final Analysis analysis = analyzer.analysis();
        assertEquals((long) threads * each, read(analysis, "wire/message/sent"), "every increment counted");
        assertEquals((long) threads * each, read(analysis, "apply/split/count"), "every observation counted");
        assertEquals((long) threads * each * (each + 1) / 2, read(analysis, "apply/split/total"), "and summed");
        assertEquals(1L, read(analysis, "apply/split/min"), "the least kept");
        assertEquals(each, read(analysis, "apply/split/max"), "the greatest kept");
    }

    /**
     * AN ANALYSIS IS A VALUE: a read is the meters as they stood, the next read is fresh, and nothing a reader does
     * to the value it holds reaches the meters.
     */
    @Test
    void shouldHandAReaderAValue() {
        final Analyzer analyzer = new BasicAnalyzer();
        analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
        final Analysis before = analyzer.analysis();
        analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
        assertEquals(1L, read(before, "wire/message/sent"), "a read is the meters as they stood");
        assertEquals(2L, read(analyzer.analysis(), "wire/message/sent"), "and the next read is fresh");
        before.at(uri("wire/message")).asRec().jvm().put(uri(SENT), BasicAnalysis.counter(99L));
        assertEquals(2L, read(analyzer.analysis(), "wire/message/sent"), "a reader's write never reaches the meters");
    }

    // ======================== the monoid ========================

    @Test
    void shouldMergeAsAMonoid() {
        final Analysis a = measured(1L, 10L);
        final Analysis b = measured(2L, 30L, 5L);
        final Analysis c = measured(4L, 20L);
        final Analysis ab = Analysis.Helper.merge(a, b);
        assertEquals(3L, read(ab, "wire/message/sent"), "counters add");
        assertEquals(3L, read(ab, "apply/split/count"), "timers combine their counts");
        assertEquals(45L, read(ab, "apply/split/total"), "and their totals");
        assertEquals(5L, read(ab, "apply/split/min"), "the least of the leasts");
        assertEquals(30L, read(ab, "apply/split/max"), "the greatest of the greatests");
        assertEquals(Analysis.Helper.merge(ab, c), Analysis.Helper.merge(a, Analysis.Helper.merge(b, c)), "associative");
        assertEquals(ab, Analysis.Helper.merge(b, a), "commutative: counters and timers are order-free");
        final Analysis empty = new BasicAnalyzer().analysis();
        assertEquals(a, Analysis.Helper.merge(a, empty), "the empty analysis is the identity on the right");
        assertEquals(a, Analysis.Helper.merge(empty, a), "and on the left");
        // disjoint probes are a union
        final Analyzer flow = new BasicAnalyzer();
        flow.incr(f(FLOW).extend(f(MONADS)), 6L);
        final Analysis union = Analysis.Helper.merge(a, flow.analysis());
        assertEquals(1L, read(union, "wire/message/sent"), "a's probes survive");
        assertEquals(6L, read(union, "flow/monads"), "and so do the other's");
    }

    @Test
    void shouldKeepTheLaterGaugeWhenMerging() {
        final Analyzer x = new BasicAnalyzer();
        x.set(f(WIRE).extend(f(OPEN)), 2.0d);
        final Analyzer y = new BasicAnalyzer();
        y.set(f(WIRE).extend(f(OPEN)), 5.0d);
        assertEquals(5.0d, Analysis.Helper.merge(x.analysis(), y.analysis()).at(uri("wire/open")).realValue(), 0.0d,
                "a gauge is no monoid: the later reading stands");
    }

    // ======================== the address ========================

    /**
     * EVERY COMPONENT'S ANALYZER IS READ AT ITS ADDRESS, the network's included though everything else below the
     * network is the network's: the machine's space answers it, live.
     */
    @ParameterizedTest
    @CsvSource(value = {"net", "proc"}, delimiter = '%')
    void shouldReadAnAnalyzerLiveAtItsAddress(final String component) {
        final Machine machine = Machine.current().push(f("~::analyzer_read::"));
        try {
            final Analyzer analyzer = machine.<Component>at(uri(component)).analyzer();
            final fURI at = f("~::" + component).extend(ANALYZER);
            assertInstanceOf(Analyzer.class, Machine.read(at), "the analyzer is read at its address");
            analyzer.incr(f(FLOW).extend(f(MONADS)), 7L);
            assertEquals(7L, Machine.read(at.extend(ANALYSIS).extend(FLOW).extend(MONADS)).intValue(),
                    "and its meters through it, as they stand");
            analyzer.incr(f(FLOW).extend(f(MONADS)), 1L);
            assertEquals(8L, Machine.read(at.extend(ANALYSIS).extend(FLOW).extend(MONADS)).intValue(), "live");
        } finally {
            machine.pop();
        }
    }

    /**
     * A COMPONENT'S ANALYZER IS WRITTEN IN PLACE, NEVER REPLACED: a field write sets the field, a write at the analyzer
     * declares its settings (the analyzer and its meters stay the component's), and its analysis takes no write.
     */
    @ParameterizedTest
    @CsvSource(value = {"net", "proc"}, delimiter = '%')
    void shouldWriteAnAnalyzersSettingsInPlace(final String component) {
        final Machine machine = Machine.current().push(f("~::analyzer_write::"));
        try {
            final Analyzer analyzer = machine.<Component>at(uri(component)).analyzer();
            analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 2L);
            final fURI at = f("~::" + component).extend(ANALYZER);
            Machine.write(at.extend(STEP), jnt(400));
            assertEquals(400L, analyzer.atDirect(uri(STEP)).intValue(), "a field write is received in the analyzer itself");
            assertEquals(400L, Machine.read(at.extend(STEP)).intValue(), "and is read back at its address");
            Machine.write(at, rec(uri(STEP), jnt(300)));
            assertSame(analyzer, machine.<Component>at(uri(component)).analyzer(), "a write at the analyzer never replaces it");
            assertEquals(300L, analyzer.atDirect(uri(STEP)).intValue(), "it declares the settings");
            assertEquals(2L, read(analyzer.analysis(), "wire/message/sent"), "and the meters behind it are kept");
            Machine.write(at.extend(ANALYSIS), jnt(5));
            assertEquals(2L, Machine.read(at.extend(ANALYSIS).extend(WIRE).extend(MESSAGE).extend(SENT)).intValue(),
                    "an analysis is derived from its meters, and takes no write");
            // the mtron written form of the same declaration: an update of the analyzer read where it lives
            ObjmtronSerializer.parse("@~::" + component + "/analyzer >>= [step => 200]").apply();
            assertEquals(200L, machine.<Component>at(uri(component)).analyzer().atDirect(uri(STEP)).intValue(),
                    "an update declares a setting");
            assertEquals(2L, read(machine.<Component>at(uri(component)).analyzer().analysis(), "wire/message/sent"),
                    "and keeps the meters");
        } finally {
            machine.pop();
        }
    }

    // ======================== the publication ========================

    /**
     * THE PUBLICATION IS A STEP, NOT AN ECHO: a burst of changes rides one publication, which carries every change
     * before it, and a quiet analyzer publishes nothing.
     */
    @Test
    void shouldPublishBothCompilerBranchesInOneAnalysis() {
        final Machine machine = Machine.current().push(f("~::compiler_feed::"));
        final fURI address = f("~::compiler/analyzer/analysis");
        final AtomicReference<Obj> latest = new AtomicReference<>(noobj());
        try {
            Machine.write(address.addQ(SUBQ), instLambda((pub, inst) -> {
                latest.set(pub.asLst().lstValue().get(1));
                return noobj();
            }));
            machine.compiler().apply(ObjmtronSerializer.parse("start(1).plus(1)"));
            machine.compiler().structure().apply(uri("/g/{a,b}"));
            await(() -> latest.get().isRec() && read(latest.get(), "structure/partition/keys") == 2,
                  "compiler publication after partitioning two keys");
            assertTrue(read(latest.get(), "process/code/count") > 0);
            assertEquals(2L, read(Machine.read(address), "structure/partition/keys"));
        } finally {
            Machine.write(address.addQ(SUBQ), noobj());
            machine.pop();
        }
    }

    @Test
    void shouldPublishOneAnalysisPerStepAfterAChange() {
        final Machine machine = Machine.current().push(f("~::analyzer_publish::"));
        try {
            final AtomicInteger heard = new AtomicInteger();
            final AtomicReference<Obj> last = new AtomicReference<>(noobj());
            Machine.write(f("~::net/analyzer/analysis").addQ(SUBQ), instLambda((pub, inst) -> {
                heard.incrementAndGet();
                last.set(pub.asLst().lstValue().get(1));
                return noobj();
            }));
            final Analyzer network = machine.network().analyzer();
            for (int i = 0; i < 200; i++)
                network.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(1, heard.get(), "a burst rides one publication, not one per change");
            assertEquals(200L, read(last.get(), "wire/message/sent"), "and the publication carries every change before it");
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(1, heard.get(), "a quiet analyzer publishes nothing");
            network.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(2, heard.get(), "the next change is the next publication");
            assertEquals(201L, read(last.get(), "wire/message/sent"), "carrying the meters as they stand");
            Machine.write(f("~::net/analyzer/analysis").addQ(SUBQ), noobj());
            network.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(2, heard.get(), "an unsubscribed analyzer reaches no one");
        } finally {
            machine.pop();
        }
    }

    /**
     * THE STEP IS A SETTING, and any int the type admits is a step: a shorter one publishes sooner, and one that cannot
     * be waited (negative) publishes at once rather than losing the publication.
     */
    @ParameterizedTest
    @CsvSource(value = {"50", "0", "-5"}, delimiter = '%')
    void shouldPublishAtTheStepTheAnalyzerStates(final long step) {
        final Machine machine = Machine.current().push(f("~::analyzer_step::"));
        try {
            final AtomicInteger heard = new AtomicInteger();
            Machine.write(f("~::proc/analyzer/step"), jnt(step));
            Machine.write(f("~::proc/analyzer/analysis").addQ(SUBQ), instLambda((pub, inst) -> {
                heard.incrementAndGet();
                return noobj();
            }));
            machine.processor().analyzer().incr(f(FLOW).extend(f(MONADS)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(1, heard.get(), "a step of " + step + " publishes the change");
        } finally {
            machine.pop();
        }
    }

    /**
     * THE PUBLICATION IS A METATRON THREAD: a subscriber hears it on a thread whose source is a virtual thread (it mostly
     * sleeps), which the executor listed as running the moment the change scheduled it and as ended once it had
     * published.
     */
    @Test
    void shouldPublishFromAThreadTheExecutorLists() {
        final Machine machine = Machine.current().push(f("~::analyzer_thread::"));
        try {
            final AtomicReference<AbstractThread> heardOn = new AtomicReference<>();
            Machine.write(f("~::net/analyzer/analysis").addQ(SUBQ), instLambda((pub, inst) -> {
                heardOn.compareAndSet(null, BootLoader.CURRENT_THREAD.get());
                return noobj();
            }));
            final List<fURI> running = listedThreads(RUN);
            machine.network().analyzer().incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            final List<fURI> scheduled = listedThreads(RUN).stream().filter(thread -> !running.contains(thread)).toList();
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertNotNull(heardOn.get(), "the subscriber hears the change");
            final fURI publication = heardOn.get().sourceVid().orElseThrow();
            assertTrue(scheduled.contains(publication), "the change lists its publication at once: " + scheduled);
            assertInstanceOf(VirtualThread.class, Machine.read(publication), "a virtual thread");
            assertTrue(awaitsStopped(publication, PUBLISHED_MS),
                    () -> "listed as ended once it has published: " + listedThreads(STOP));
        } finally {
            machine.pop();
        }
    }

    /**
     * Record a change on a metatron thread of its own, which is where an evaluation records (the processor counts each
     * run on the thread that runs it), and hear {@code component}'s publication: its source is the analyzer's address,
     * and the recording thread, which starts no thread itself, is the source of none. Answers the analyzer's address.
     */
    private static fURI publishedFromItsAnalyzer(final Machine machine, final String component, final Runnable record)
            throws Exception {
        final AtomicReference<AbstractThread> heardOn = new AtomicReference<>();
        Machine.write(f("~::" + component).extend(ANALYZER).extend(ANALYSIS).addQ(SUBQ), instLambda((pub, inst) -> {
            heardOn.compareAndSet(null, BootLoader.CURRENT_THREAD.get());
            return noobj();
        }));
        final VirtualThread recorder = VirtualThread.virtual(instLambda(_ -> {
            record.run();
            return noobj();
        }));
        recorder.applyAsync().get(5, TimeUnit.SECONDS);
        await(() -> null != heardOn.get(), "the subscriber to hear the change");
        final AbstractThread publication = assertInstanceOf(AbstractThread.class,
                Machine.read(heardOn.get().sourceVid().orElseThrow()), "the delivery's source is the publication");
        final fURI analyzer = Machine.Helper.part(machine.vid(), component).extend(ANALYZER);
        assertEquals(Optional.of(analyzer), publication.sourceVid(), "the publication is its analyzer's thread");
        // run before stop: the executor takes an ended thread off run before it lists it under stop
        final List<fURI> running = listedThreads(RUN);
        assertEquals(List.of(), Stream.concat(running.stream(), listedThreads(STOP).stream())
                        .filter(vid -> Machine.read(vid) instanceof AbstractThread thread
                                && thread.sourceVid().filter(recorder.vid()::equals).isPresent())
                        .toList(),
                "and the thread that recorded the change is the source of none");
        return analyzer;
    }

    /**
     * A PUBLICATION IS ITS ANALYZER'S THREAD, never the thread that recorded the change, and its source reads back as the
     * analyzer that counted the change.
     */
    @Test
    void shouldSourceAPublicationAtItsAnalyzerNotAtTheThreadThatRecorded() throws Exception {
        final Machine machine = Machine.current().push(f("~::analyzer_source::"));
        try {
            final fURI analyzer = publishedFromItsAnalyzer(machine, NET,
                    () -> machine.network().analyzer().incr(f(FLOW).extend(f(MONADS)), 1L));
            assertEquals(1L, Machine.read(analyzer.extend(ANALYSIS).extend(FLOW).extend(MONADS)).intValue(),
                    "the source reads back as the analyzer that counted the change");
        } finally {
            machine.pop();
        }
    }

    /**
     * AN EVALUATION IS THE SOURCE OF NO THREAD FOR BEING COUNTED. The processor counts each run on the thread that runs
     * it, and the publication that count schedules is the processor analyzer's: code that starts no thread of its own,
     * evaluated on a metatron thread, is the source of none. The machine is let go quiet first, so the run's count is the
     * one that schedules the publication.
     */
    @ParameterizedTest
    @CsvSource(value = {"1.plus(1)", "{1,2,3}.plus(1)", "[1,2,3].sum()"}, delimiter = '%')
    void shouldSourceAnEvaluationsPublicationAtTheProcessor(final String code) throws Exception {
        final Machine machine = Machine.current().push(f("~::analyzer_eval::"));
        try {
            final Analyzer processor = machine.processor().analyzer();
            final long before = quiet(() -> read(processor.analysis(), "eval"), "the processor's eval");
            final fURI analyzer = publishedFromItsAnalyzer(machine, PROC,
                    () -> Machine.parse(code).apply(noobj()).stream().toList());
            assertTrue(Machine.read(analyzer.extend(ANALYSIS).extend(Processor.EVAL_PROBE)).intValue() > before,
                    "the source reads back as the processor's analyzer, which counted the run");
        } finally {
            machine.pop();
        }
    }

    /**
     * A PUBLICATION THAT CANNOT BE MADE HOLDS BACK NONE AFTER IT. Making a publication's thread writes it at its vid;
     * with that write refused, the change is still counted and goes unpublished, and the next change, once threads can
     * be made again, publishes both.
     */
    @Test
    void shouldPublishAfterAPublicationThatCouldNotBeMade() {
        final Machine machine = Machine.current().push(f("~::analyzer_refused::"));
        try {
            final AtomicInteger heard = new AtomicInteger();
            final AtomicReference<Obj> last = new AtomicReference<>(noobj());
            Machine.write(f("~::net/analyzer/analysis").addQ(SUBQ), instLambda((pub, inst) -> {
                heard.incrementAndGet();
                last.set(pub.asLst().lstValue().get(1));
                return noobj();
            }));
            final AtomicBoolean refusing = new AtomicBoolean(true);
            refuseThreads(machine, refusing);
            final Analyzer network = machine.network().analyzer();
            network.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(0, heard.get(), "a change whose publication cannot be made goes unpublished");
            refusing.set(false);
            network.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(1, heard.get(), "and the next change publishes");
            assertEquals(2L, read(last.get(), "wire/message/sent"), "carrying the change that went unpublished");
        } finally {
            machine.pop();
        }
    }

    /**
     * ONE REGISTRY HEARS EVERY ANALYZER: the machine's space answers each component's analyzer, so a single wildcard
     * subscription is the machine's metric bus — the network's analyzer included.
     */
    @Test
    void shouldHearEveryComponentOnTheWildcardBus() {
        final Machine machine = Machine.current().push(f("~::analyzer_bus::"));
        try {
            final Set<String> heard = ConcurrentHashMap.newKeySet();
            Machine.write(f("~::+/analyzer/analysis").addQ(SUBQ), instLambda((pub, inst) -> {
                heard.add(pub.asLst().lstValue().getFirst().uriValue().toString());
                return noobj();
            }));
            machine.network().analyzer().incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 1L);
            machine.processor().analyzer().incr(f(FLOW).extend(f(MONADS)), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            final fURI root = machine.vid().resolve();
            assertTrue(heard.contains(Machine.Helper.part(root, NET).extend(ANALYZER).extend(ANALYSIS).toString()),
                    "the network's analyzer is heard on the bus: " + heard);
            assertTrue(heard.contains(Machine.Helper.part(root, PROC).extend(ANALYZER).extend(ANALYSIS).toString()),
                    "and the processor's: " + heard);
        } finally {
            machine.pop();
        }
    }

    // ======================== the verbs ========================

    /**
     * EVERY VERB GATES ITSELF, so no producer tests for an analyzer before it records: an absent analyzer (none kept, or
     * switched off) records nothing and the work a verb wraps still runs, and a live one keeps each verb's meter. A
     * block that throws is timed too, and its throw passes through.
     */
    @Test
    void shouldGateEveryVerbOnTheAnalyzerItIsHanded() {
        final fURI counted = f("verb/counted");
        final fURI gauged = f("verb/gauged");
        final fURI timed = f("verb/timed");
        final fURI region = f("verb/region");
        final fURI recorded = f("verb/recorded");
        // absent: nothing to record into, and the work is still the work
        Analyzer.Helper.incr(null, counted, 1L);
        Analyzer.Helper.set(null, gauged, 1.0d);
        Analyzer.Helper.record(null, recorded, 5L);
        assertEquals("done", Analyzer.Helper.timed(null, timed, () -> "done"), "an unmeasured block runs bare");
        assertEquals(0L, Analyzer.Helper.start(null), "an unmeasured region never reads the clock");
        Analyzer.Helper.stop(null, region, 0L);
        assertTrue(Analyzer.Helper.analysis(null).isEmpty(), "and an absent analyzer reads as nothing measured");
        // live: each verb keeps its meter
        final Analyzer live = new BasicAnalyzer();
        Analyzer.Helper.incr(live, counted, 2L);
        Analyzer.Helper.set(live, gauged, 0.5d);
        Analyzer.Helper.record(live, recorded, 5L);
        assertEquals("done", Analyzer.Helper.timed(live, timed, () -> "done"), "a measured block answers what it answers");
        Analyzer.Helper.stop(live, region, Analyzer.Helper.start(live));
        assertThrows(MTronException.class, () -> Analyzer.Helper.timed(live, timed, () -> {
            throw MTronException.of("the block failed");
        }));
        final Analysis analysis = live.analysis();
        assertEquals(2L, read(analysis, "verb/counted"), "the counter: " + analysis);
        assertEquals(0.5d, analysis.at(uri("verb/gauged")).realValue(), 0.0d, "the gauge: " + analysis);
        assertEquals(2L, read(analysis, "verb/timed/count"), "both blocks timed, the one that threw included: " + analysis);
        assertEquals(1L, read(analysis, "verb/region/count"), "the region: " + analysis);
        assertEquals(5L, read(analysis, "verb/recorded/total"), "the duration measured elsewhere: " + analysis);
    }

    /**
     * A MUTED PROBE IS AN ANALYSIS KEY WRITTEN NOOBJ: it records nothing, and neither does any probe below it, while its
     * siblings record on (a probe is muted by its path, never by a prefix of its name); what it counted is dropped, so
     * written back it counts from zero; and a sampled gauge it covers is hidden, never dropped, because nothing would
     * register it again.
     */
    @Test
    void shouldMuteAProbeAndItsSubtreeUntilItIsWrittenBack() {
        final Analyzer analyzer = new BasicAnalyzer();
        final AtomicLong held = new AtomicLong(3L);
        Analyzer.Helper.incr(analyzer, f("verb/counted"), 2L);
        Analyzer.Helper.gauge(analyzer, f("verb/sampled"), held::get);
        analyzer.mute(f("verb"), true);
        Analyzer.Helper.incr(analyzer, f("verb/counted"), 1L);
        Analyzer.Helper.set(analyzer, f("verb/gauged"), 1.0d);
        Analyzer.Helper.record(analyzer, f("verb/recorded"), 5L);
        Analyzer.Helper.stop(analyzer, f("verb/region"), Analyzer.Helper.start(analyzer));
        Analyzer.Helper.incr(analyzer, f("verbose/counted"), 1L);
        final Analysis muted = analyzer.analysis();
        assertTrue(muted.at(uri("verb")).isNoObj(), "a muted probe and its subtree leave the analysis: " + muted);
        assertEquals(1L, read(muted, "verbose/counted"), "a sibling its name prefixes records on: " + muted);
        analyzer.mute(f("verb/counted"), false);
        Analyzer.Helper.incr(analyzer, f("verb/counted"), 1L);
        assertTrue(analyzer.analysis().at(uri("verb")).isNoObj(),
                "a probe below a muted one stays muted: " + analyzer.analysis());
        analyzer.mute(f("verb"), false);
        Analyzer.Helper.incr(analyzer, f("verb/counted"), 1L);
        final Analysis lifted = analyzer.analysis();
        assertEquals(1L, read(lifted, "verb/counted"), "written back, a probe counts from zero: " + lifted);
        assertTrue(lifted.at(uri("verb/gauged")).isNoObj(), "a gauge set while muted was never set: " + lifted);
        assertTrue(lifted.at(uri("verb/recorded")).isNoObj(), "a duration recorded while muted was never recorded: " + lifted);
        assertTrue(lifted.at(uri("verb/region")).isNoObj(), "nor a region timed while muted: " + lifted);
        assertEquals(3.0d, lifted.at(uri("verb/sampled")).realValue(), 0.0d, "and a gauge it hid is sampled again: " + lifted);
    }

    /**
     * A MUTED PROBE ANNOUNCES NOTHING: whatever verb hands it a recording, a publishing analyzer schedules no publication
     * for it (what it was handed is dropped as the mute lifts, so the publication is where a muted recording would show),
     * while a recording at a probe the mute does not cover is announced. The analyzer is the test's alone, published under
     * a name no component records into, so every publication heard is one this test caused.
     */
    @Test
    void shouldAnnounceNothingAMutedProbeIsHanded() {
        final Machine machine = Machine.current().push(f("~::analyzer_muted_quiet::"));
        try {
            final Analyzer network = new BasicAnalyzer("muted_quiet");
            final AtomicInteger heard = new AtomicInteger();
            final AtomicReference<Obj> last = new AtomicReference<>(noobj());
            Machine.write(f("~::muted_quiet/analyzer/analysis").addQ(SUBQ), instLambda((pub, inst) -> {
                heard.incrementAndGet();
                last.set(pub);
                return noobj();
            }));
            network.mute(f("verb"), true);
            Analyzer.Helper.incr(network, f("verb/counted"), 1L);
            Analyzer.Helper.set(network, f("verb/gauged"), 1.0d);
            Analyzer.Helper.record(network, f("verb/recorded"), 5L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(0, heard.get(), "a muted probe announces nothing it is handed: " + last.get());
            Analyzer.Helper.incr(network, f("other/counted"), 1L);
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(1, heard.get(), "while a probe the mute does not cover is announced: " + last.get());
        } finally {
            machine.pop();
        }
    }

    /**
     * A SAMPLED GAUGE IS READ, NEVER RECORDED: its value is the sample's as the analysis is built, it follows what it
     * samples with no event, a stray recording at its probe changes nothing, and a sample that fails drops the probe
     * from that read rather than breaking it.
     */
    @Test
    void shouldSampleAGaugeAsTheAnalysisIsRead() {
        final Analyzer analyzer = new BasicAnalyzer();
        final AtomicLong held = new AtomicLong(2L);
        Analyzer.Helper.gauge(analyzer, f("level/peer"), held::get);
        final Obj first = analyzer.analysis().at(uri("level/peer"));
        assertEquals(Analysis.GAUGE_TID, first.tid().basePath(), "a sampled meter is a gauge: " + first);
        assertEquals(2.0d, first.realValue(), 0.0d, "read as the analysis is built");
        held.set(5L);
        assertEquals(5.0d, analyzer.analysis().at(uri("level/peer")).realValue(), 0.0d, "and it follows what it samples");
        Analyzer.Helper.incr(analyzer, f("level/peer"), 1L);
        assertEquals(5.0d, analyzer.analysis().at(uri("level/peer")).realValue(), 0.0d,
                "a stray recording at a sampled probe changes nothing");
        Analyzer.Helper.gauge(analyzer, f("level/broken"), () -> {
            throw MTronException.of("what it sampled is gone");
        });
        final Analysis analysis = analyzer.analysis();
        assertTrue(analysis.at(uri("level/broken")).isNoObj(), "a sample that fails drops its probe: " + analysis);
        assertEquals(5.0d, analysis.at(uri("level/peer")).realValue(), 0.0d, "and the rest of the read stands");
        Analyzer.Helper.gauge(null, f("level/peer"), held::get);
    }

    // ======================== the profile ========================

    /**
     * A PROFILE MEASURES EXACTLY THE RUNS IT SCOPES: a processor whose profile is off keeps its aggregate
     * evaluation and computer totals, and a scoped run measures its stages and its flow into the scope's analyzer alone, and
     * nothing of it leaks into the processor's.
     */
    @Test
    void shouldMeasureOnlyTheRunsAProfileScopes() {
        final Machine machine = Machine.current().push(f("~::analyzer_scope::"));
        try {
            final Analyzer processor = machine.processor().analyzer();
            Machine.parse("{1,2,3}.plus(1).sum()").apply(noobj());
            assertEquals(PROCESSOR_TOTALS, processor.analysis().jvm().keySet(),
                    "a processor whose profile is off keeps the evaluation and computer totals: " + processor.analysis());
            final Analyzer profile = new BasicAnalyzer();
            Analyzer.PROFILE.set(profile);
            try {
                Machine.parse("{1,2,3}.plus(1).sum()").apply(noobj());
            } finally {
                Analyzer.PROFILE.remove();
            }
            final Analysis measured = profile.analysis();
            assertTrue(read(measured, "flow/monads") > 0, "the run's monads were counted: " + measured);
            assertTrue(read(measured, "flow/processors") > 0, "and its computers: " + measured);
            assertTrue(read(measured, "apply/apply/count") > 0, "its applies timed: " + measured);
            assertTrue(read(measured, "resolve/inst_resolve/count") > 0, "its resolution timed: " + measured);
            assertTrue(read(measured, "cache/hits") + read(measured, "cache/misses") > 0,
                    "its type lookups counted: " + measured);
            assertFalse(measured.at(uri(PER_INST)).isNoObj(), "and each instruction's flow kept: " + measured);
            assertEquals(PROCESSOR_TOTALS, processor.analysis().jvm().keySet(),
                    "nothing of the profile leaked into the processor's own analyzer: " + processor.analysis());
            final long monads = read(measured, "flow/monads");
            Machine.parse("{1,2,3}.plus(1).sum()").apply(noobj());
            assertEquals(monads, read(profile.analysis(), "flow/monads"), "and a run outside the scope is not the scope's");
        } finally {
            machine.pop();
        }
    }

    /**
     * A PROCESSOR THAT PROFILES TO A URI keeps one analyzer there for every evaluation it mints (Marko, 2026-12-18): the
     * address holds it, so no computer does, its analysis is read where it is kept, and the processor's own analyzer keeps
     * the machine's totals alone. A pushed machine profiles under the setting it was pushed with, into the same analyzer.
     * Off, it records nothing more, and the same uri named again resumes it.
     */
    @Test
    void shouldProfileEveryEvaluationIntoTheAnalyzerAUriKeeps() {
        final Machine machine = Machine.current().push(f("~::analyzer_profile_uri::"));
        try {
            final String monads = FLOW + "/" + MONADS;
            Machine.evaluate("memspace::[pattern=>/p/#]@~::mem/space/p");
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run_1")));
            Machine.parse("{1,2,3}.plus(2.plus(3).mult(4)).count()").apply(noobj());
            final Analyzer kept = assertInstanceOf(Analyzer.class, Machine.read(f("/p/run_1")),
                    "the first evaluation writes an analyzer at the uri");
            final long first = read(kept.analysis(), monads);
            assertTrue(first > 0, "the evaluation recorded into it: " + kept.analysis());
            assertTrue(profiled(machine).isEmpty(), "the address holds it, so no computer does: " + profiled(machine));
            assertTrue(read(Machine.read(f("/p/run_1").extend(ANALYSIS)), monads) >= first,
                    "and its analysis is read where it is kept: " + Machine.read(f("/p/run_1").extend(ANALYSIS)));
            assertEquals(PROCESSOR_TOTALS, machine.processor().analyzer().analysis().jvm().keySet(),
                    "while the processor's own analyzer keeps the totals alone: " + machine.processor().analyzer().analysis());
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final long second = read(kept.analysis(), monads);
            assertTrue(second > first, "the next evaluation records into the same analyzer: " + first + " then " + second);
            final Machine child = machine.push(f("~::kid::"));
            final long third;
            try {
                assertEquals(uri(f("/p/run_1")), child.processor().analyzer().atDirect(uri(PROFILE)),
                        "a pushed machine is pushed with the setting");
                Machine.parse("{1,2,3}.plus(1)").apply(noobj());
                third = read(kept.analysis(), monads);
                assertTrue(third > second, "and profiles into the analyzer the uri keeps: " + second + " then " + third);
            } finally {
                child.pop();
            }
            Machine.write(f("~::proc/analyzer/profile"), noobj());
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertEquals(third, read(kept.analysis(), monads), "off, nothing more is recorded: " + kept.analysis());
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run_1")));
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final long fourth = read(kept.analysis(), monads);
            assertTrue(fourth > third, "the same uri named again resumes it: " + third + " then " + fourth);
            assertSame(kept, Machine.read(f("/p/run_1")), "into the analyzer kept there");
            Machine.write(f("~::proc/analyzer/profile"), noobj());
        } finally {
            machine.pop();
        }
    }

    /**
     * A PROFILE KEEPS THE PLAN (Marko, 2026-12-20): every computer records its steps into the run's profile, so a raw
     * chain minted under a profile is still a raw computer, a single one a single computer, and each row the raw run keeps
     * reads as the single computer's monads record it for the same chain, under the same keys (the times are each run's
     * own): the flow in and out, and the time. Two differences remain: a raw chain moves to its next step by index, so it
     * records no apply/next, and it returns at a fail where a monad traversals the fail on, so its rows end at the step that
     * failed. A chain that answers code continues from the code's answers, and the run that iterates them records into the
     * same profile on both sides.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // chain                              % the raw run's steps % the single run's steps % the rows the raw run keeps
            "5.plus(1).mult(2)                    % 3 % 3 % 0,1,2",
            // a filter drops the value before a step that takes none: both runs record that step's in-flow, and stop
            "5.is(gt(10)).plus(1)                 % 2 % 2 % 0,1,2",
            // the answer is code: the run that iterates it records its two steps under the same indexes
            "[start(7).plus(1)].as(code::T)       % 4 % 4 % 0,1",
            // the cast fails: the raw run returns at it, while the monad traversals the fail through plus and mult
            "'abc'.as(int::T).plus(1).mult(2)     % 2 % 4 % 0,1"}, delimiter = '%', quoteCharacter = '~')
    void shouldKeepTheRawPlanUnderAProfile(final String chain, final long rawSteps, final long singleSteps, final String rows) {
        final Machine machine = Machine.current().push(f("~::analyzer_profile_raw::"));
        try {
            final Code compiled = machine.compiler().process().apply(Machine.parse(chain));
            assertEquals(ComputerPlan.RAW, machine.compiler().process().plan(compiled), "a stateless scalar chain plans raw");
            final Analyzer raw = new BasicAnalyzer();
            final Analyzer single = new BasicAnalyzer();
            assertEquals(runProfiled(machine, compiled, ComputerPlan.SINGLE, SingleComputer.class, single),
                    runProfiled(machine, compiled, ComputerPlan.RAW, RawComputer.class, raw), "both answer alike");
            assertEquals(rawSteps, read(raw.analysis(), FLOW + "/" + MONADS), "the raw run's propagations: " + raw.analysis());
            assertEquals(rawSteps, read(raw.analysis(), APPLY + "/" + APPLY + "/" + COUNT), "and applies: " + raw.analysis());
            assertEquals(singleSteps, read(single.analysis(), FLOW + "/" + MONADS), "the monads': " + single.analysis());
            assertEquals(0L, read(raw.analysis(), APPLY + "/" + NEXT + "/" + COUNT), "a raw run moves by index: " + raw.analysis());
            assertEquals(Set.of(rows.split(",")), Set.copyOf(raw.analysis().at(uri(PER_INST)).orElse(rec()).asRec().jvm()
                    .keySet().stream().map(row -> row.uriValue().toString()).toList()), "the rows the raw run keeps: " + raw.analysis());
            for (final String row : rows.split(","))
                for (final String meter : List.of(MONAD_IN, C_IN, MONAD_OUT, C_OUT, TIME + "/" + COUNT)) {
                    final String probe = PER_INST + "/" + row + "/" + meter;
                    assertEquals(read(single.analysis(), probe), read(raw.analysis(), probe),
                            probe + ": " + raw.analysis() + " against " + single.analysis());
                }
        } finally {
            machine.pop();
        }
    }

    /**
     * the answer of {@code compiled} run on the computer {@code plan} names, minted and run under {@code profile}, read
     * in the run's scope (an answer a run iterates lazily records there too): a fail and noobj by their kind
     */
    private static String runProfiled(final Machine machine, final Code compiled, final ComputerPlan plan,
                                      final Class<? extends Computer> minted, final Analyzer profile) {
        Analyzer.PROFILE.set(profile);
        try {
            final Computer computer = machine.processor().apply(compiled, plan);
            assertEquals(minted, computer.getClass(), plan + " mints its own computer under a profile");
            final Obj answer = computer.apply(noobj());
            return answer.isFail() ? "fail" : answer.isNoObj() ? "noobj" : answer.toString();
        } finally {
            Analyzer.PROFILE.remove();
        }
    }

    /**
     * AN EVALUATION UNDER A PROFILE'S URI KEEPS ITS PLAN: a raw chain evaluated while the processor profiles into the
     * analyzer a uri keeps mints a raw computer and no swarm one, and its steps record into that analyzer.
     */
    @Test
    void shouldMintARawComputerUnderAProfilesUri() {
        final Machine machine = Machine.current().push(f("~::analyzer_profile_raw_uri::"));
        try {
            Machine.evaluate("memspace::[pattern=>/p/#]@~::mem/space/p");
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/raw")));
            Machine.evaluate("1.plus(1)");
            final Analyzer kept = assertInstanceOf(Analyzer.class, Machine.read(f("/p/raw")),
                    "the first evaluation writes an analyzer at the uri");
            final String raws = COMPUTER + "/raw_computer/" + COUNT;
            final String swarms = COMPUTER + "/swarm_computer/" + COUNT;
            final long rawsBefore = read(machine.processor().analyzer().analysis(), raws);
            final long swarmsBefore = read(machine.processor().analyzer().analysis(), swarms);
            final long monadsBefore = read(kept.analysis(), FLOW + "/" + MONADS);
            assertEquals(12L, Machine.evaluate("5.plus(1).mult(2)").intValue());
            assertEquals(rawsBefore + 1, read(machine.processor().analyzer().analysis(), raws),
                    "an evaluation under a profile's uri keeps its raw plan: " + machine.processor().analyzer().analysis());
            assertEquals(swarmsBefore, read(machine.processor().analyzer().analysis(), swarms),
                    "and mints no swarm computer: " + machine.processor().analyzer().analysis());
            // a lower bound: compiling the chain may record evaluations of its own
            assertTrue(read(kept.analysis(), FLOW + "/" + MONADS) >= monadsBefore + 3,
                    "its three steps record into the analyzer the uri keeps: " + kept.analysis());
            Machine.write(f("~::proc/analyzer/profile"), noobj());
        } finally {
            machine.pop();
        }
    }

    /**
     * A PROFILE'S URI IS LOOKED UP WHEN ITS SETTING IS WRITTEN: written again, the processor reads the uri again, so it
     * profiles into an analyzer written over the one it kept, and fills a uri emptied while it was off. A uri that holds
     * other data keeps it and, like a uri no space keeps, profiles nothing, while every evaluation still runs.
     */
    @Test
    void shouldLookAProfilesUriUpAgainWhenItsSettingIsWritten() {
        final Machine machine = Machine.current().push(f("~::analyzer_profile_lookup::"));
        try {
            final String monads = FLOW + "/" + MONADS;
            Machine.evaluate("memspace::[pattern=>/p/#]@~::mem/space/p");
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run")));
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final Analyzer first = assertInstanceOf(Analyzer.class, Machine.read(f("/p/run")), "the uri keeps an analyzer");
            final Analyzer replaced = new BasicAnalyzer();
            Machine.write(f("/p/run"), noobj());
            Machine.write(f("/p/run"), replaced);
            assertSame(replaced, Machine.read(f("/p/run")), "an analyzer written over the one kept");
            final long before = read(first.analysis(), monads);
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertTrue(read(first.analysis(), monads) > before, "is not read until the setting is written again: " + first.analysis());
            assertEquals(0L, read(replaced.analysis(), monads), "the processor profiles into the one it looked up: " + replaced.analysis());
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run")));
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertTrue(read(replaced.analysis(), monads) > 0, "written again, the uri is read again: " + replaced.analysis());
            Machine.write(f("~::proc/analyzer/profile"), noobj());
            Machine.write(f("/p/run"), noobj());
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run")));
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final Analyzer fresh = assertInstanceOf(Analyzer.class, Machine.read(f("/p/run")),
                    "a uri emptied while the profile was off is filled again when it is named");
            assertNotSame(replaced, fresh, "with a new analyzer");
            assertTrue(read(fresh.analysis(), monads) > 0, "that the evaluation records into: " + fresh.analysis());
            final long recorded = read(fresh.analysis(), monads);
            Machine.write(f("/p/data"), jnt(5));
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/data")));
            assertEquals(jnt(3), Machine.parse("{1,2,3}.count()").apply(noobj()), "a uri that holds other data leaves evaluations running");
            assertEquals(5L, Machine.read(f("/p/data")).intValue(), "and its data where it was");
            assertEquals(recorded, read(fresh.analysis(), monads), "profiling nothing: " + fresh.analysis());
            Machine.write(f("~::proc/analyzer/profile"), uri(f("nowhere:run")));
            assertEquals(jnt(3), Machine.parse("{1,2,3}.count()").apply(noobj()), "a uri no space keeps leaves evaluations running");
            assertFalse(Machine.read(f("nowhere:run")) instanceof Analyzer, "keeps no analyzer: " + Machine.read(f("nowhere:run")));
            assertEquals(recorded, read(fresh.analysis(), monads), "and profiles nothing: " + fresh.analysis());
            Machine.write(f("~::proc/analyzer/profile"), noobj());
        } finally {
            machine.pop();
        }
    }

    /**
     * AN EVALUATION A PROFILE'S LOOKUP RUNS IS NO PART OF THE RUN: a uri whose read evaluates (an auto field, a route)
     * answers the analyzer it keeps, and the evaluations the read ran go unprofiled rather than looking the uri up again
     * from inside the lookup.
     */
    @Test
    void shouldLeaveTheEvaluationsAProfilesLookupRunsUnprofiled() {
        final Machine machine = Machine.current().push(f("~::analyzer_profile_guard::"));
        try {
            final Analyzer held = new BasicAnalyzer();
            final AtomicLong evaluated = new AtomicLong();
            Machine.write(f("~::proc/analyzer/held"), auto_(instLambda(lhs -> {
                evaluated.addAndGet(Machine.parse("{1,2,3}.count()").apply(noobj()).intValue());
                return held;
            })).tryToInst());
            Machine.write(f("~::proc/analyzer/profile"), uri(f("~::proc/analyzer/held")));
            assertEquals(jnt(3), Machine.parse("{1,2,3}.plus(1).count()").apply(noobj()), "the evaluation that looks the uri up runs");
            assertTrue(evaluated.get() > 0, "its lookup's read ran an evaluation: " + evaluated);
            assertTrue(read(held.analysis(), FLOW + "/" + MONADS) > 0, "and it is profiled into what the read answered: " + held.analysis());
            Machine.write(f("~::proc/analyzer/profile"), noobj());
        } finally {
            machine.pop();
        }
    }

    /**
     * ONE LOOKUP, WHATEVER THREADS MINT: evaluations minted at once on a processor that has looked nothing up, while the
     * setting is switched off and on, all run, and the uri keeps the one analyzer the processor profiles into.
     */
    @Test
    void shouldProfileEvaluationsMintedAtOnceIntoOneAnalyzer() throws Exception {
        final Machine machine = Machine.current().push(f("~::analyzer_profile_threads::"));
        final int threads = 4;
        final ExecutorService pool = Executors.newFixedThreadPool(threads + 1);
        try {
            final String monads = FLOW + "/" + MONADS;
            Machine.evaluate("memspace::[pattern=>/p/#]@~::mem/space/p");
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run")));
            final CountDownLatch start = new CountDownLatch(1);
            final List<Future<Obj>> running = IntStream.range(0, threads).mapToObj(t -> pool.submit(() -> {
                Machine.current(machine);
                start.await();
                Obj answer = noobj();
                for (int i = 0; i < 25; i++)
                    answer = Machine.parse("{1,2,3}.plus(1).count()").apply(noobj());
                return answer;
            })).toList();
            final Future<Obj> switching = pool.submit(() -> {
                Machine.current(machine);
                start.await();
                for (int i = 0; i < 25; i++) {
                    Machine.write(f("~::proc/analyzer/profile"), noobj());
                    Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/run")));
                }
                return noobj();
            });
            start.countDown();
            for (final Future<Obj> run : running)
                assertEquals(jnt(3), run.get(60, TimeUnit.SECONDS), "every evaluation runs");
            switching.get(60, TimeUnit.SECONDS);
            final Analyzer kept = assertInstanceOf(Analyzer.class, Machine.read(f("/p/run")), "the uri keeps an analyzer");
            final long before = read(kept.analysis(), monads);
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertTrue(read(kept.analysis(), monads) > before, "the one the processor profiles into: " + kept.analysis());
            Machine.write(f("~::proc/analyzer/profile"), noobj());
        } finally {
            pool.shutdownNow();
            machine.pop();
        }
    }

    /**
     * A PROFILE COLLATED WITH ITS PEERS (Marko, 2026-12-18): the analyses written at an analyzer's peer, each under the
     * name its writer gave it, stay beside its analysis, which holds its own probes alone, and its format prints a row a
     * probe (a nested one by its path), a column for its own reading, one for each peer and one for the total: a counter
     * by its count, a gauge by its value and a timer by its total, blank where a place has none. A peer's value that is
     * no rec is left out, and with none left the analysis renders alone. A network's peer gauge is no peer.
     */
    @Test
    void shouldCollateThePeersWrittenAtAnAnalyzer() {
        final Machine machine = Machine.current().push(f("~::analyzer_peer::"));
        try {
            Machine.evaluate("memspace::[pattern=>/p/#]@~::mem/space/p");
            Machine.evaluate("/p/run -> analyzer::[=>]");
            final Analyzer run = Machine.read(f("/p/run")).as();
            run.incr(f("eval"), 3L).incr(f(FLOW).extend(MONADS), 2L).set(f("load"), 0.5).record(f("time"), 10L);
            Machine.evaluate("/p/run/peer -> [a=>analysis::[eval=>counter::5,flow=>[monads=>counter::4],"
                    + "time=>timer::[count=>1,total=>40,min=>40,max=>40]],b=>analysis::[eval=>counter::7,load=>gauge::0.25],c=>3]");
            assertSame(run, Machine.read(f("/p/run")), "the write traversals into the analyzer kept there");
            assertEquals(5L, Machine.read(f("/p/run/peer/a/eval")).intValue(), "the peers are read where they were written");
            assertTrue(Machine.read(f("/p/run/analysis/peer")).isNoObj(), "beside an analysis that holds its own probes alone");
            final List<String> collated = List.of("probe", "meter", "//local", "a", "b", "total");
            final List<List<String>> table = cells(Machine.read(f("/p/run/format")).strValue(), collated);
            assertEquals(collated, table.getFirst(), "a column a place, and the total: " + table);
            assertEquals(Set.of(
                            List.of("eval", "counter", "3", "5", "7", "15"),
                            List.of(FLOW + "/" + MONADS, "counter", "2", "4", "", "6"),
                            List.of("load", "gauge", "0.5", "", "0.25", "0.25"),
                            List.of("time", "timer", "10", "40", "", "50")),
                    Set.copyOf(table.subList(1, table.size())), "a row a probe: " + table);
            assertEquals(5, table.size(), "each probe once: " + table);
            Machine.evaluate("/p/run/peer -> [c=>3]");
            final List<String> alone = List.of("probe", "meter", "value", "count", "total ns", "min ns", "max ns");
            final List<List<String>> plain = cells(Machine.read(f("/p/run/format")).strValue(), alone);
            assertEquals(alone, plain.getFirst(), "a peer that holds no analysis leaves the analysis to render alone: " + plain);
            assertEquals(Set.of(
                            List.of("eval", "counter", "3", "", "", "", ""),
                            List.of(FLOW + "/" + MONADS, "counter", "2", "", "", "", ""),
                            List.of("load", "gauge", "0.5", "", "", "", ""),
                            List.of("time", "timer", "", "1", "10", "10", "10")),
                    Set.copyOf(plain.subList(1, plain.size())), "a row a probe: " + plain);
            Machine.evaluate("~::net/analyzer/peer -> [x=>analysis::[eval=>counter::1]]");
            assertEquals(Analysis.GAUGE_TID, Machine.read(f("~::net/analyzer/analysis/peer")).tid().basePath(),
                    "a network's analysis keeps its peer gauge: " + Machine.read(f("~::net/analyzer/analysis")));
            final List<List<String>> network = cells(Machine.read(f("~::net/analyzer/format")).strValue(),
                    List.of("probe", "meter", "//local", "x", "total"));
            assertTrue(network.stream().anyMatch(row -> row.equals(List.of("eval", "counter", "", "1", "1"))),
                    "and collates with its peers: " + network);
            assertTrue(network.stream().anyMatch(row -> row.getFirst().equals(PEER) && row.get(1).equals("gauge")),
                    "its peer gauge a row of its own: " + network);
        } finally {
            machine.pop();
        }
    }

    /**
     * A COMPUTER'S PROFILE IS WRITTEN AS A COMPONENT'S ANALYZER IS: a probe written noobj at its analysis is muted (the
     * analysis stays derived, the analyzer stays the one the run measured into), the analysis as a whole takes no write,
     * and noobj written at the analyzer removes the profile.
     */
    @Test
    void shouldWriteAComputersProfileAsAComponentsAnalyzer() {
        final Machine machine = Machine.current().push(f("~::analyzer_computer_write::"));
        try {
            // a profile()'s analyzer is held by the first computer its timed runs mint
            Machine.parse("{1,2,3}.plus(1).profile()").apply(noobj());
            final BasicSwarmComputer computer = profiled(machine).getFirst();
            final Analyzer profile = computer.analyzer();
            final fURI at = computer.vid().extend(ANALYZER);
            Machine.write(at.extend(ANALYSIS).extend(FLOW), noobj());
            assertTrue(Machine.read(at.extend(ANALYSIS).extend(FLOW)).isNoObj(), "a probe written noobj is muted");
            assertFalse(Machine.read(at.extend(ANALYSIS).extend(PER_INST)).isNoObj(), "and the analysis stays derived, the rest of it read");
            assertSame(profile, Machine.read(at), "from the analyzer the run measured into");
            assertTrue(Machine.write(at.extend(ANALYSIS), jnt(5)).isNoObj(), "the analysis as a whole takes no write");
            assertFalse(Machine.read(at.extend(ANALYSIS).extend(PER_INST)).isNoObj(), "so it is still the profile");
            Machine.write(at, noobj());
            assertNull(computer.analyzer(), "noobj removes the profile from its computer");
            assertTrue(Machine.read(at).isNoObj(), "and from its address");
        } finally {
            machine.pop();
        }
    }

    /**
     * A PROFILE()'S ANALYZER IS HELD BY THE FIRST COMPUTER ITS TIMED RUNS MINT, the first claim being the one that holds:
     * the report is read off that analyzer, which stays at the computer's address after the report is made, and the
     * computers its other runs mint record into it without holding it.
     */
    @Test
    void shouldHoldAProfileAtTheFirstComputerItsRunsMint() {
        final Analyzer claimed = new BasicAnalyzer();
        assertTrue(claimed.claim(f("~::proc/comp/1")), "the first claim holds an analyzer");
        assertTrue(claimed.claim(f("~::proc/comp/1")), "and holds it again");
        assertFalse(claimed.claim(f("~::proc/comp/2")), "and no later one does");
        final Machine machine = Machine.current().push(f("~::analyzer_claim::"));
        try {
            final Obj flow = ObjmtronSerializer.eval("{1,2,3}.plus(1).profile()>>flow");
            final List<BasicSwarmComputer> held = profiled(machine);
            assertEquals(1, held.size(), "one computer holds the profile: " + held);
            assertTrue(held.getFirst().code().toString().contains("plus"),
                    "a computer of the timed runs, which ran the profiled code: " + held.getFirst().code());
            final long processors = flow.asRec().at(uri(PROCESSORS)).intValue();
            assertTrue(processors > 1, "the timed runs minted several computers: " + flow);
            assertEquals(processors,
                    Machine.read(held.getFirst().vid().extend(ANALYZER).extend(ANALYSIS).extend(FLOW).extend(PROCESSORS)).intValue(),
                    "and the one that holds the profile holds what the report was read from");
        } finally {
            machine.pop();
        }
    }

    // ======================== the processor's evaluations ========================

    /**
     * THE PROCESSOR COUNTS THE MACHINE'S EVALUATIONS, profile or not: each run counted as it starts and timed to its end,
     * and each fail counted where it is filed — once, though the evaluation answers it on. The counts are the
     * processor's, so they outlive the computers that ran them.
     */
    @Test
    void shouldCountEveryEvaluationAtTheProcessor() {
        final Machine machine = Machine.current().push(f("~::analyzer_evaluations::"));
        try {
            final Analyzer processor = machine.processor().analyzer();
            final long before = read(processor.analysis(), "eval");
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final long one = read(processor.analysis(), "eval") - before;
            assertTrue(one > 0, "an evaluation is counted: " + processor.analysis());
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final Analysis three = processor.analysis();
            assertEquals(before + 3 * one, read(three, "eval"), "each one: " + three);
            assertEquals(read(three, "eval"), read(three, "time/count"), "each run timed to its end: " + three);
            assertTrue(three.at(uri("fail")).isNoObj(), "and no fail counted where none was filed: " + three);
            final Obj failed = Machine.parse("1.plus(b)").apply(noobj());
            assertEquals(1L, read(processor.analysis(), "fail"), "an evaluation that fails counts its fail once: " + processor.analysis());
            MFail.reported(failed);
            assertEquals(1L, read(processor.analysis(), "fail"),
                    "and a boundary that files the answer again (the console's, a reply's) counts nothing: " + processor.analysis());
            final long evalsBefore = read(processor.analysis(), "eval");
            final long failsBefore = read(processor.analysis(), "fail");
            Machine.parse("1.plus(2.plus(b).mult(3))").apply(noobj());
            assertEquals(read(processor.analysis(), "eval") - evalsBefore, read(processor.analysis(), "fail") - failsBefore,
                    "a nested fail counts once in each run it fails, as each run counts once: " + processor.analysis());
            // a statement's uncaught fail halts at its end(), counted and filed there once, and the next statement runs
            final long endedBefore = read(processor.analysis(), "fail");
            final Obj ended = Machine.parse("1.throw('bad');5").apply(noobj());
            assertEquals(1L, read(processor.analysis(), "fail") - endedBefore,
                    "a fail a statement's end() hands back counts once: " + processor.analysis());
            assertTrue(ended.stream().anyMatch(o -> o.isFail() && o.hasVID()) && ended.stream().anyMatch(o -> o.equals(jnt(5))),
                    "it is filed, and the answer holds the next statement's 5: " + ended);
            final long evaluations = read(processor.analysis(), "eval");
            machine.processor().close();
            assertTrue(machine.processor().computers().isEmpty(), "with the computers that ran them reaped");
            assertEquals(evaluations, read(processor.analysis(), "eval"), "the counts stand");
        } finally {
            machine.pop();
        }
    }

    /**
     * OFF IS NOOBJ: a processor whose analyzer is written noobj keeps none — its address reads noobj, and it counts no
     * evaluation and profiles none, profile on or not — and a field written while it is off is refused. A rec written at
     * the analyzer installs a new one, which counts from zero under the settings the rec states.
     */
    @Test
    void shouldSwitchAnAnalyzerOffAndOnByWritingIt() {
        final Machine machine = Machine.current().push(f("~::analyzer_off::"));
        try {
            Machine.evaluate("memspace::[pattern=>/p/#]@~::mem/space/p");
            final Analyzer original = machine.processor().analyzer();
            Machine.write(f("~::proc/analyzer/profile"), uri(f("/p/off")));
            final long evals = read(original.analysis(), "eval");
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            final long one = read(original.analysis(), "eval") - evals;
            final Analyzer kept = Machine.read(f("/p/off")).as();
            final String monads = FLOW + "/" + MONADS;
            final long profiledOne = read(kept.analysis(), monads);
            assertTrue(one > 0 && profiledOne > 0, "an evaluation is counted and profiled while the analyzer is on");
            Machine.write(f("~::proc/analyzer"), noobj());
            assertNull(machine.processor().analyzer(), "noobj removes the analyzer");
            assertTrue(Machine.read(f("~::proc/analyzer")).isNoObj(), "so its address reads noobj");
            final long counted = read(original.analysis(), "eval");
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            Machine.parse("1.plus(b)").apply(noobj());
            assertEquals(counted, read(original.analysis(), "eval"), "an evaluation is counted nowhere");
            assertTrue(original.analysis().at(uri("fail")).isNoObj(), "nor a fail");
            assertEquals(profiledOne, read(kept.analysis(), monads), "and profiled nowhere, though the profile named a uri");
            assertTrue(Machine.write(f("~::proc/analyzer/step"), jnt(100)).isNoObj(), "a field written while it is off is refused");
            assertNull(machine.processor().analyzer(), "and installs nothing");
            Machine.write(f("~::proc/analyzer"), rec(uri(PROFILE), uri(f("/p/off"))));
            final Analyzer installed = machine.processor().analyzer();
            assertNotNull(installed, "a rec written at the analyzer installs one");
            assertNotSame(original, installed, "a new one");
            assertEquals(uri(f("/p/off")), installed.atDirect(uri(PROFILE)), "under the settings the rec states");
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertEquals(one, read(installed.analysis(), "eval"), "counting from zero: " + installed.analysis());
            assertTrue(read(kept.analysis(), monads) > profiledOne, "and profiling again, into the analyzer the uri keeps");
        } finally {
            machine.pop();
        }
    }

    /**
     * A PROBE IS MUTED AT ITS ADDRESS: noobj written at {@code analysis/<probe>} stops it while its siblings record on,
     * and any other value written there lifts the mute, the probe counting again from zero; the analysis as a whole
     * still takes no write.
     */
    @Test
    void shouldMuteAProbeWrittenNoobjAtItsAddress() {
        final Machine machine = Machine.current().push(f("~::analyzer_mute::"));
        try {
            final Analyzer processor = machine.processor().analyzer();
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertFalse(Machine.read(f("~::proc/analyzer/analysis/time")).isNoObj(), "an evaluation is timed");
            Machine.write(f("~::proc/analyzer/analysis/time/count"), noobj());
            assertTrue(Machine.read(f("~::proc/analyzer/mute")).isNoObj(), "a key inside a meter's reading is no probe to mute");
            assertTrue(Machine.write(f("~::proc/analyzer"), bool(true)).isNoObj(), "an analyzer is written a rec or noobj, never a bool");
            assertSame(processor, machine.processor().analyzer(), "and the refused write changed nothing");
            Machine.write(f("~::proc/analyzer/analysis/time"), noobj());
            assertTrue(Machine.read(f("~::proc/analyzer/analysis/time")).isNoObj(), "until its probe is written noobj");
            assertEquals(List.of(f(TIME)), Machine.read(f("~::proc/analyzer/mute")).asLst().elements().map(Obj::uriValue).toList(),
                    "and the mute is read where the analyzer is");
            Machine.write(f("~::proc/analyzer/mute"), lst(List.of(uri("eval"))));
            assertEquals(List.of(f(TIME)), Machine.read(f("~::proc/analyzer/mute")).asLst().elements().map(Obj::uriValue).toList(),
                    "derived, and so never written: a probe is muted at the analysis");
            final Machine child = machine.push(f("~::kid::"));
            try {
                Machine.parse("{1,2,3}.plus(1)").apply(noobj());
                assertTrue(Machine.read(f("~::proc/analyzer/analysis/time")).isNoObj(), "a pushed machine mutes what its parent did");
                assertFalse(Machine.read(f("~::proc/analyzer/analysis/eval")).isNoObj(), "and counts the rest");
            } finally {
                child.pop();
            }
            final long evals = read(processor.analysis(), "eval");
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertTrue(Machine.read(f("~::proc/analyzer/analysis/time")).isNoObj(), "then it times nothing: " + processor.analysis());
            assertTrue(read(processor.analysis(), "eval") > evals, "while its sibling counts on: " + processor.analysis());
            Machine.write(f("~::proc/analyzer/analysis/time"), bool(true));
            final long lifted = read(processor.analysis(), "eval");
            Machine.parse("{1,2,3}.plus(1)").apply(noobj());
            assertEquals(read(processor.analysis(), "eval") - lifted, read(processor.analysis(), "time/count"),
                    "written back, it times again, from zero: " + processor.analysis());
            assertTrue(Machine.write(f("~::proc/analyzer/analysis"), noobj()).isNoObj(), "the analysis as a whole takes no write");
            assertFalse(processor.analysis().isEmpty(), "so nothing is muted by one");
        } finally {
            machine.pop();
        }
    }

    /**
     * AN OBSERVER'S WORK IS COUNTED, NEVER ANNOUNCED (Marko, 2026-11-23): a code subscriber to the processor's analysis
     * is evaluated on each delivery, and that evaluation is the machine's — counted in the very analysis it reads — but it
     * schedules no publication. So a change something else makes is heard once and the machine goes quiet: no
     * publication of its own delivery, and no computer minted for one, step after step.
     */
    @Test
    void shouldCountAnObserversWorkWithoutAnnouncingIt() {
        final Machine machine = Machine.current().push(f("~::analyzer_observer::"));
        final fURI heard = f("/usr/analyzer_observer");
        Machine.write(heard, noobj());
        try {
            final Analyzer processor = machine.processor().analyzer();
            ObjmtronSerializer.parse("~::proc/analyzer/analysis?subq -> sub::[code=>>>1.to(/usr/analyzer_observer)]").apply();
            // the subscription's own evaluation is a change; its delivery is counted as it starts, before its write is received
            await(() -> !Machine.read(heard).isNoObj(), "the first delivery");
            final long settled = quiet(() -> read(processor.analysis(), "eval"), "the processor's eval");
            final int computers = machine.processor().computers().jvm().size();
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(settled, read(processor.analysis(), "eval"),
                    "a delivery announces nothing, so the machine goes quiet: " + processor.analysis());
            assertEquals(computers, machine.processor().computers().jvm().size(), "and mints no computer while it is");
            final long before = Machine.read(heard).asRec().at(uri("eval")).intValue();
            Machine.parse("1.plus(1)").apply(noobj());
            await(() -> before != Machine.read(heard).asRec().at(uri("eval")).intValue(), "the next delivery");
            assertEquals(settled + 2, read(processor.analysis(), "eval"),
                    "a change something else makes is heard once, and both evaluations count, the delivery's too: " + processor.analysis());
            assertEquals(read(processor.analysis(), "eval"), Machine.read(heard).asRec().at(uri("eval")).intValue() + 1,
                    "the subscriber heard the analysis as it stood before its own delivery: " + Machine.read(heard));
            CommonUtil.sleepThread(PUBLISHED_MS);
            assertEquals(settled + 2, read(processor.analysis(), "eval"), "and then nothing: " + processor.analysis());
        } finally {
            Machine.write(f("~::proc/analyzer/analysis").addQ(SUBQ), noobj());
            Machine.write(heard, noobj());
            machine.pop();
        }
    }

    /**
     * THE MARK IS CARRIED INTO EVERY THREAD THE EXECUTOR STARTS, a pooled one included, and nowhere else: each task sees
     * the mark of the thread that started it, so a pooled thread reused after an observer's task is left unmarked.
     */
    @Test
    void shouldCarryTheObserverMarkIntoEveryThreadItStarts() throws Exception {
        int reused = 0;
        Thread marked = null;
        for (int i = 0; i < 24; i++) {
            final boolean mark = 0 == i % 2;
            final AtomicReference<Boolean> seen = new AtomicReference<>();
            final AtomicReference<Thread> ran = new AtomicReference<>();
            final CountDownLatch done = new CountDownLatch(1);
            Analyzer.OBSERVING.set(mark);
            try {
                ThreadExecutor.instance().execute(() -> {
                    seen.set(Analyzer.OBSERVING.get());
                    ran.set(Thread.currentThread());
                    done.countDown();
                });
            } finally {
                Analyzer.OBSERVING.set(false);
            }
            assertTrue(done.await(5, TimeUnit.SECONDS), "task " + i + " ran");
            assertEquals(mark, seen.get(), "task " + i + " saw the mark of the thread that started it");
            if (mark)
                marked = ran.get();
            else if (ran.get() == marked)
                reused++;
        }
        assertTrue(reused > 0, "a pooled thread that ran a marked task ran an unmarked one after it, so the reset was tried");
    }

    /**
     * A NETWORK SWITCHED BACK ON GAUGES ITS PEERS AGAIN: the peer gauge is registered with every analyzer the network
     * is given, so one written at {@code ~::net/analyzer} after a noobj samples them as the first did.
     */
    @Test
    void shouldGaugePeersThroughAReinstalledNetworkAnalyzer() {
        final Machine machine = Machine.current().push(f("~::analyzer_network_on::"));
        try {
            assertEquals(0.0d, Machine.read(f("~::net/analyzer/analysis/peer")).realValue(), 0.0d, "a level with no peer gauges none");
            Machine.write(f("~::net/analyzer"), noobj());
            assertNull(machine.network().analyzer(), "noobj removes the network's analyzer");
            assertTrue(Machine.read(f("~::net/analyzer/analysis/peer")).isNoObj(), "and its gauge with it");
            Machine.write(f("~::net/analyzer"), rec());
            assertNotNull(machine.network().analyzer(), "an empty rec installs one");
            final Obj peer = Machine.read(f("~::net/analyzer/analysis/peer"));
            assertEquals(Analysis.GAUGE_TID, peer.tid().basePath(), "which gauges the peers again: " + peer);
        } finally {
            machine.pop();
        }
    }

    // ======================== derived fields ========================

    /**
     * A DERIVED FIELD IS A CUSTOM ANALYSIS OVER THE ANALYSIS: a metric no producer records can be attached to the
     * analyzer as an auto field, computed on read over the live analysis — a sibling of the analysis, never part of its
     * mergeable core.
     */
    @Test
    void shouldComputeADerivedFieldOverTheAnalysis() {
        final Machine machine = Machine.current().push(f("~::analyzer_derived::"));
        try {
            // a pushed machine's network is a level of its own, with meters of its own: they start at zero
            final Analyzer analyzer = machine.network().analyzer();
            analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 100L);
            analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(RECV)), 50L);
            // total = wire/message/sent + wire/message/recv, attached to the analyzer as a derived (auto) field
            Machine.write(f("~::net/analyzer/total"),
                    auto_(instLambda(lhs -> {
                        final Analysis analysis = analyzer.analysis();
                        return jnt(analysis.at(uri("wire/message/sent")).intValue() + analysis.at(uri("wire/message/recv")).intValue());
                    })).tryToInst());
            assertEquals(150L, Machine.read(f("~::net/analyzer/total")).intValue(),
                    "a derived field computes over the live analysis");
            analyzer.incr(f(WIRE).extend(MESSAGE).extend(f(SENT)), 5L);
            assertEquals(155L, Machine.read(f("~::net/analyzer/total")).intValue(),
                    "and re-derives as the meters move");
            assertTrue(Machine.read(f("~::net/analyzer/analysis")).asRec().at(uri("total")).isNoObj(),
                    "a derived field is a sibling of the analysis, never inside it");
        } finally {
            machine.pop();
        }
    }
}
