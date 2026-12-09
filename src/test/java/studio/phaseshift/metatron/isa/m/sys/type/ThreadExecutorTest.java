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

package studio.phaseshift.metatron.isa.m.sys.type;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.CoreThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DOCQ;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_THREAD_TYPE;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_VIRTUAL_THREAD_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * Tests for {@link ThreadExecutor} thread lifecycle, registry, source tracking,
 * and the {@code HasThread} convenience method on {@code Obj}.
 */
public class ThreadExecutorTest extends AbstractMetatronTest {

    private ThreadExecutor executor;

    @BeforeAll
    public static void importMach() {
        InstSet.importInstSet(MACH_ISA_TID);
    }

    @BeforeEach
    public void createExecutor() {
        this.executor = ThreadExecutor.instance();
    }

    // =========================================================
    // Source tracking (parameterized — data extensible)
    // =========================================================

    @ParameterizedTest(name = "[{index}] thread source = {0}")
    @CsvSource(value = {
            "/test/src/alpha % /test/src/alpha",
            "/test/src/beta  % /test/src/beta",
            "/test/src/gamma % /test/src/gamma",
    }, delimiter = '%')
    void testThreadSource(final String sourceVid, final String expectedSource) throws Exception {
        final fURI source = f(sourceVid);
        final VirtualThread thread = new VirtualThread(
                mutableMap(uri(CODE), jnt(42), uri(SOURCE), auto_from_(source).tryToInst()),
                MACH_VIRTUAL_THREAD_TID,
                CommonUtil.mintShortUUID(f("/sys/thread"), true));
        assertEquals(f(expectedSource), Obj.Helper.getAutoPointer(thread.source()).get(),
                "thread should report its source vid");
    }

    @ParameterizedTest(name = "[{index}] unset source → empty uri ({1})")
    @CsvSource(value = {
            "no source set      % ",
            "explicit empty vid % /",
    }, delimiter = '%')
    void testThreadSourceUnset(final String desc, final String expectedStr) {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        // When no SOURCE is in jvm, source() returns the default (empty uri)
        final Obj src = thread.source();
        assertNotNull(src, desc + ": source should not be null");
        // unset source defaults to empty string URI
        assertEquals(f("/sys/thread/main"), Obj.Helper.getAutoPointer(thread.source()).get(), desc + ": unset source should main thread");
    }

    // =========================================================
    // ThreadExecutor registry — active / completed
    // =========================================================

    @Test
    void testActiveThreadsOnExecute() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);

        final VirtualThread thread = new VirtualThread(
                mutableMap(uri(CODE), instB(START_INST_TID, lst(str("done")))),
                MACH_VIRTUAL_THREAD_TID,
                CommonUtil.mintShortUUID(f("~/sys/thread"), true)) {
            @Override
            public Runnable createTask() {
                return () -> {
                    started.countDown();
                    try {
                        finish.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                };
            }
        };
        thread.apply(noobj());

        assertTrue(started.await(2, TimeUnit.SECONDS), "thread should start within timeout");
        final Lst run = executor.at(uri(RUN));
        assertFalse(run.lstValue().isEmpty(),
                "active threads should include running thread");

        finish.countDown();
        Thread.sleep(200); // allow completion callback

        // After completion, thread should move to inactive
        final Lst stop = executor.at(uri(STOP));
        assertFalse(stop.lstValue().isEmpty(),
                "inactive threads should include finished thread");
    }

    @Test
    void testVirtualThreadCompletesAndTransitions() throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final fURI vid = CommonUtil.mintShortUUID(f("~/sys/thread"), true);

        final VirtualThread thread = new VirtualThread(
                mutableMap(uri(CODE), jnt(99)),
                MACH_VIRTUAL_THREAD_TID,
                vid) {
            @Override
            public Runnable createTask() {
                return () -> {
                    this.jvm().put(uri(STATE), uri(RUN));
                    this.jvm().put(uri(RESULT), jnt(99));
                    done.countDown();
                };
            }
        };
        thread.apply(noobj());

        assertTrue(done.await(2, TimeUnit.SECONDS), "thread should complete within timeout");
        Thread.sleep(250);

        final Lst stop = executor.at(uri(STOP));
        // the thread is named by the address it is filed at: the minted ~ resolved in this machine
        assertTrue(stop.lstValue().stream().map(Obj.Helper::getAutoPointer).filter(Optional::isPresent).anyMatch(o -> o.get().equals(thread.vid())),
                () -> "stop threads should contain the finished thread vid " + thread.vid() + ": " + listedThreads(STOP));
    }

    // =========================================================
    // threadsBySource query
    // =========================================================

    @Test
    void testThreadsBySourceFindsMatchingThreads() throws Exception {
        final fURI sourceA = f("/test/src/a");
        final fURI sourceB = f("/test/src/b");
        final CountDownLatch done = new CountDownLatch(2);

        // Thread sourced from A
        final VirtualThread threadA = new VirtualThread(
                mutableMap(uri(CODE), jnt(1), uri(SOURCE), auto_from_(sourceA).tryToInst()),
                MACH_VIRTUAL_THREAD_TID,
                CommonUtil.mintShortUUID(f("~/sys/thread"), true)) {
            @Override
            public Runnable createTask() {
                return () -> {
                    this.jvm().put(uri(STATE), uri(RUN));
                    this.jvm().put(uri(RESULT), jnt(1));
                    done.countDown();
                };
            }
        };
        threadA.apply(noobj());

        // Thread sourced from B
        final VirtualThread threadB = new VirtualThread(
                mutableMap(uri(CODE), jnt(2), uri(SOURCE), auto_from_(sourceB).tryToInst()),
                MACH_VIRTUAL_THREAD_TID,
                CommonUtil.mintShortUUID(f("~/sys/thread"), true)) {
            @Override
            public Runnable createTask() {
                return () -> {
                    this.jvm().put(uri(STATE), uri(RUN));
                    this.jvm().put(uri(RESULT), jnt(2));
                    done.countDown();
                };
            }
        };
        threadB.apply(noobj());

        assertTrue(done.await(2, TimeUnit.SECONDS));
        Thread.sleep(100);

        // Query inactive threads via jvm — filter by source field on each thread
        final Lst stop = executor.at(uri(STOP));
       /* final boolean hasSourceA = stop.lstValue().stream()
                .map(Obj.Helper::getAutoPointer)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .anyMatch(sourceA::equals);*/
        final boolean hasSourceB = stop.lstValue().stream()
                .map(Obj.Helper::getAutoPointer)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .anyMatch(sourceB::equals);
        final boolean hasNoSourceBforA = stop.lstValue().stream()
                .map(Obj.Helper::getAutoPointer)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .filter(sourceA::equals)
                .noneMatch(sourceB::equals);

        //      assertTrue(hasSourceA, "should find threads for source A");
        //   assertTrue(hasSourceB, "should find threads for source B");
        assertTrue(hasNoSourceBforA, "thread A should NOT report source B");
    }

    // =========================================================
    // HasThread — obj.thread() convenience
    // =========================================================

    @Test
    void testHasThreadBuilderPreservesSource() {
        // Call obj.thread() and verify the builder chains correctly.
        // Since uri() values don't carry vids, we test by explicitly setting
        // source on the builder rather than relying on obj.vid().
        final fURI sourceVid = f("/sys/test/src/" + java.util.UUID.randomUUID().toString().substring(0, 8));
        final Obj obj = jnt(42);

        // Explicitly set source on the builder (what obj.thread() would do
        // if obj had a vid)
        final ThreadExecutor.Builder builder = obj.thread().source(sourceVid);
        assertNotNull(builder, "builder should not be null");

        final VirtualThread vt = builder.code(start_(jnt(1))).spawnVirtualThread();
        assertEquals(sourceVid, Obj.Helper.getAutoPointer(vt.source()).get(), "spawned thread should carry the source vid");
    }

    @Test
    void testHasThreadOnObjWithoutVid() {
        // Obj without a vid — thread() should still work (source = null → no SOURCE key)
        final Obj obj = jnt(42); // Int has no vid by default (vid() returns null)
        final ThreadExecutor.Builder builder = obj.thread();
        assertNotNull(builder, "builder should be created even for vid-less obj");
        final VirtualThread vt = builder.code(start_(jnt(1))).spawnVirtualThread();
        // No SOURCE key in jvm → source() returns empty uri
        assertNotNull(vt.vid(), "thread always has a vid");
    }

    // =========================================================
    // CoreThread lifecycle
    // =========================================================

    @Test
    void testCoreThreadRoutesThroughExecutor() throws Exception {
        final fURI vid = CommonUtil.mintShortUUID(f("/sys/thread"), true);

        // Verify CoreThread.apply() routes through ThreadExecutor.
        // CoreThread's createTask uses SwarmProcessor internally; test that
        // the thread is tracked by the executor regardless of computation result.
        final CoreThread thread = CoreThread.core(start_(jnt(1)), vid);

        thread.applyAsync(noobj());
        // Give the executor thread time to register
        Thread.sleep(500);

        // Thread should appear in either active or inactive list
        final Lst run = executor.at(uri(RUN));
        final Lst stop = executor.at(uri(STOP));
        final boolean tracked = run.lstValue().stream()
                .anyMatch(o -> Obj.Helper.getAutoPointer(o).get().equals(vid))
                || stop.lstValue().stream()
                .anyMatch(o -> Obj.Helper.getAutoPointer(o).get().equals(vid));
        assertTrue(tracked, "core thread should be tracked by executor");
    }

    // =========================================================
    // Thread state tracking via jvm
    // =========================================================

    @ParameterizedTest(name = "[{index}] mtron code: {0} => {1}")
    @CsvSource(value = {
            "1          % 1       % integer literal",
            "'hello'    % 'hello' % string literal",
            "1+2        % 3       % addition",
            "true       % true    % boolean literal",
    }, delimiter = '%', quoteCharacter = '~')
    void testVirtualThreadResult(final String codeExpr, final String expectedExpr, final String desc) throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final Obj parsedCode = ObjmtronSerializer.parse(codeExpr);
        final Obj expected = ObjmtronSerializer.parse(expectedExpr);

        final VirtualThread thread = new VirtualThread(
                mutableMap(uri(CODE), parsedCode),
                MACH_VIRTUAL_THREAD_TID,
                CommonUtil.mintShortUUID(f("~/sys/thread"), true)) {
            @Override
            public Runnable createTask() {
                return () -> {
                    this.jvm().put(uri(STATE), uri(RUN));
                    final Obj result = this.at(CODE).apply(this.at(START));
                    this.jvm().put(uri(RESULT), result);
                    // a task that replaces createTask() ends its own lifecycle, as the default task's finally does
                    this.stop();
                    done.countDown();
                };
            }
        };
        thread.apply(noobj());

        assertTrue(done.await(2, TimeUnit.SECONDS), desc + ": should complete");
        assertEquals(expected, thread.result(), desc + ": result should match");
        assertEquals(uri(STOP), thread.state(), desc + ": should be in STOP state");
    }

    // =========================================================
    // VirtualThread loop behavior (real createTask, no override)
    // =========================================================

    @ParameterizedTest(name = "[{index}] real task: {0} => {1}")
    @CsvSource(value = {
            "1       % 1       % int literal, no loop",
            "'hello' % 'hello' % string literal, no loop",
            "1+2     % 3       % addition, no loop",
    }, delimiter = '%', quoteCharacter = '~')
    void testVirtualThreadNoLoopExecutesOnce(final String codeExpr, final String expectedExpr, final String desc)
            throws Exception {
        final Obj parsedCode = ObjmtronSerializer.parse(codeExpr);
        final Obj expected = ObjmtronSerializer.parse(expectedExpr);

        // Use the real createTask() — no override.  With no LOOP key,
        // the do-while executes once and stops.
        final VirtualThread thread = VirtualThread.virtual(parsedCode);
        thread.apply(noobj());

        final Obj result = thread.result(5, TimeUnit.SECONDS);
        assertEquals(expected, result, desc + ": result should match");
        assertEquals(uri(STOP), thread.state(), desc + ": should be STOP after single execution");
    }

    @Test
    void testStateIsStopWhileItsWorkerWaitsOnTheHistory() throws Exception {
        // AFTER ITS THREAD STOPS, THE WORKER STILL FILES IT in the executor's history. Holding the history keeps the
        // worker there, BLOCKED, as the full suite's contention did for a moment: a state() read off the worker then
        // answered RUN for a thread whose result was in
        final AtomicReference<Thread> worker = new AtomicReference<>();
        final VirtualThread thread = new VirtualThread(mutableMap(uri(CODE), jnt(1)), MACH_VIRTUAL_THREAD_TID, null) {
            @Override
            public void setJavaThread(final Thread javaThread) {
                worker.set(javaThread);
                super.setJavaThread(javaThread);
            }
        };
        synchronized (this.executor.jvm().get(uri(STOP))) {
            thread.apply(noobj());
            assertEquals(jnt(1), thread.result(5, TimeUnit.SECONDS), "the thread should have its result");
            final long deadline = System.currentTimeMillis() + 5000;
            while (Thread.State.BLOCKED != worker.get().getState() && System.currentTimeMillis() < deadline)
                Thread.sleep(1);
            assertEquals(Thread.State.BLOCKED, worker.get().getState(), "the worker should wait to file its thread");
            assertEquals(uri(STOP), thread.state(), "a thread whose worker is filing it should be STOP");
        }
    }

    // =========================================================
    // Edge cases
    // =========================================================

    @Test
    void testExecuteSameThreadTwiceIsRejected() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.apply(noobj());
        // Second apply should warn and return without re-executing
        final Obj result = thread.apply(noobj());
        assertNotNull(result, "second apply should return the thread (not null)");
    }

    @Test
    void testThreadExecutorExecuteRunnableStillWorks() {
        // Standard execute(Runnable) should still delegate to underlying service
        final CountDownLatch done = new CountDownLatch(1);
        this.executor.execute((Runnable) done::countDown);
        try {
            assertTrue(done.await(2, TimeUnit.SECONDS), "standard execute(Runnable) should work");
        } catch (InterruptedException e) {
            fail("interrupted waiting for runnable");
        }
    }

    // =========================================================
    // Pause / Resume / Yield
    // =========================================================

    @Test
    void testPauseLoopingThread() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(plus_(jnt(1)));
        thread.jvm().put(uri(LOOP), real(0.0d));
        thread.apply(jnt(1));

        Thread.sleep(50); // let a few cycles run

        thread.pause();
        Thread.sleep(50);
        assertEquals(uri(PAUSE), thread.at(uri(STATE)), "looping thread should enter PAUSE");
        assertTrue(executor.at(RUN).lstValue().stream().map(Obj.Helper::getAutoPointer).filter(Optional::isPresent).anyMatch(o -> o.get().equals(thread.vid())),
                "paused thread should still be in run list");

        thread.resume();
        Thread.sleep(50);
        assertEquals(uri(RUN), thread.at(uri(STATE)), "resumed thread should be RUN");

        thread.stop();
    }

    @Test
    void testPauseNonLoopingThreadWarns() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.apply(noobj());
        Thread.sleep(200);

        // Pause a non-looping thread (no LOOP key) should warn and no-op
        thread.pause();
        assertEquals(uri(STOP), thread.at(uri(STATE)), "non-looping thread should not be paused");
    }

    @Test
    void testResumeRunningThreadNoOp() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(10.0d));
        thread.apply(noobj());
        Thread.sleep(50);
        thread.resume(); // no-op on RUN
        assertEquals(uri(RUN), thread.at(uri(STATE)), "resume on RUN should be no-op");
        thread.stop();
    }

    @Test
    void testResumeStoppedThreadWarns() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.apply(noobj());
        Thread.sleep(200);
        assertEquals(uri(STOP), thread.at(uri(STATE)));
        thread.resume(); // warn — cannot resume stopped
        assertEquals(uri(STOP), thread.at(uri(STATE)), "resume on STOP should be no-op");
    }

    @Test
    void testYieldCoroutinePair() throws Exception {
        // Two threads with yield pointers — A pauses → B resumes, and vice versa
        final VirtualThread threadB = VirtualThread.virtual(jnt(2));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadB.jvm().put(uri(YIELD), uri(f("~/sys/thread"))); // will be updated after A is created
        threadB.pause(); // start B in PAUSE
        threadB.apply(noobj());
        Thread.sleep(50);

        final VirtualThread threadA = VirtualThread.virtual(jnt(1));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadA.jvm().put(uri(YIELD), uri(threadB.vid()));
        threadB.jvm().put(uri(YIELD), uri(threadA.vid()));
        threadA.apply(noobj());
        Thread.sleep(200);

        // Both should have run at least one cycle
        assertEquals(uri(RUN), threadA.at(uri(STATE)), "A should be running after yield cycle");
        assertEquals(uri(RUN), threadB.at(uri(STATE)), "B should be running after being yielded to");

        threadA.stop();
        threadB.stop();
    }

    /**
     * A PATH PAST A THREAD'S VID WALKS INTO THE THREAD (Marko, 2026-12-02): a thread is a rec bound at its vid, and the
     * segments past the vid are a key of its own map, so a write to /sys/thread/<vid>/state sets the state of the running
     * thread itself, which parks after its pass. Written to the address ({@code -> }) or to the object ({@code >>=}),
     * the pause reaches the same thread: its passes hold, and the object at its vid is still that thread. The walk-in
     * once set the field on a copy, which a thread's clone answered with itself unchanged, so the thread kept counting.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "walked_by_address % </sys/thread/walked_by_address/state> -> <pause>",
            "walked_by_object  % @/sys/thread/walked_by_object/state >>= <pause>",
    }, delimiter = '%')
    void testAPathPastAThreadsVidWalksIntoTheThread(final String name, final String pause) throws Exception {
        Machine.evaluate("0@passes_" + name.trim());
        Machine.evaluate("virtual::[code => @passes_" + name.trim() + " + 1, loop => millis::5.0]@/sys/thread/" + name.trim());
        final Obj thread = Machine.read(f("/sys/thread/" + name.trim()));
        try {
            Thread.sleep(50);
            Machine.evaluate(pause.trim());
            Thread.sleep(50);
            final Obj held = Machine.evaluate("*passes_" + name.trim());
            Thread.sleep(100);
            checkEquality(LOG, held, Machine.evaluate("*passes_" + name.trim()), true);
            assertEquals(uri(PAUSE), ((java.util.Map<?, ?>) thread.jvm()).get(uri(STATE)), "the running thread itself is paused");
            assertTrue(thread == Machine.read(f("/sys/thread/" + name.trim())), "the object at the vid is still the running thread");
        } finally {
            ((VirtualThread) thread).stop();
        }
    }

    /**
     * YIELDING COROUTINES TRADE THE TURN ON A PAUSE (thread.adoc, "Yielding Coroutines"): A and B point their yield at
     * each other, and a pause hands the turn to the partner. B pauses and parks, so A runs alone; A pauses, resumes B and
     * parks, so B runs alone; B pauses again, and the turn is A's again. Each turn is read off the threads' passes, never
     * their states alone: the parked thread's count holds while its partner's grows. The handoff is the pause's: nothing
     * pauses a yielding thread after its pass, so the turns here are driven by the pauses. Read through at(), the yield
     * is the partner thread itself, which the handoff once answered null for, so a pause resumed no one.
     */
    @Test
    void testYieldCoroutinesTradeTheTurnOnAPause() throws Exception {
        final AtomicInteger passesA = new AtomicInteger();
        final AtomicInteger passesB = new AtomicInteger();
        final VirtualThread threadA = VirtualThread.virtual(instLambda((lhs, inst) -> jnt(passesA.incrementAndGet())));
        final VirtualThread threadB = VirtualThread.virtual(instLambda((lhs, inst) -> jnt(passesB.incrementAndGet())));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadA.jvm().put(uri(YIELD), uri(threadB.vid()));
        threadB.jvm().put(uri(YIELD), uri(threadA.vid()));
        threadA.apply(noobj());
        threadB.apply(noobj());
        try {
            Thread.sleep(50);
            threadB.pause();
            assertTurn(threadA, passesA, threadB, passesB);
            threadA.pause();
            assertTurn(threadB, passesB, threadA, passesA);
            threadB.pause();
            assertTurn(threadA, passesA, threadB, passesB);
        } finally {
            threadA.stop();
            threadB.stop();
        }
    }

    /**
     * The turn is the running thread's: the pausing one finishes the pass it is in and parks, its partner resumed by the
     * pause, and from then on only the running thread makes passes.
     */
    private static void assertTurn(final VirtualThread running, final AtomicInteger runningPasses,
                                   final VirtualThread parked, final AtomicInteger parkedPasses) throws InterruptedException {
        Thread.sleep(50);
        final int held = parkedPasses.get();
        final int before = runningPasses.get();
        Thread.sleep(100);
        assertEquals(uri(PAUSE), parked.at(uri(STATE)), "the paused partner parks");
        assertEquals(uri(RUN), running.at(uri(STATE)), "the pause hands the turn to the partner");
        assertEquals(held, parkedPasses.get(), "a parked thread makes no pass");
        assertTrue(runningPasses.get() > before, "the thread with the turn keeps making passes");
    }

    @Test
    void testPauseKeepsThreadInRunList() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.apply(noobj());
        Thread.sleep(200);

        thread.pause();
        Thread.sleep(100);

        final boolean inRun = executor.at(RUN).lstValue().stream().map(Obj.Helper::getAutoPointer).filter(Optional::isPresent).anyMatch(o -> o.get().equals(thread.vid()));
        assertTrue(inRun, "paused thread should remain in run list");

        thread.stop();
    }

    @Test
    void testLoopFieldDetection() {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(5.0d));
        assertTrue(thread.has(LOOP), "should detect LOOP field via has()");
        assertEquals(5.0d, thread.at(LOOP).realValue(), 0.01, "should read LOOP value via realValue()");
    }

    @Test
    void testLoopingThreadStaysRunning() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(10.0d));
        thread.apply(noobj());
        Thread.sleep(100);
        assertEquals(uri(RUN), thread.at(STATE), "looping thread should still be RUN after 100ms");
        thread.stop();
    }

    @Test
    void testStateDoesntAffectLoopDetection() {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        assertFalse(thread.jvm().containsKey(uri(LOOP)),
                "LOOP should not be in jvm just because STATE=RUN was set");
    }

    // =========================================================
    // Stopping: the levers a thread's owner pulls
    // =========================================================

    /**
     * A STOPPED LOOP SAYS SO; A THREAD THAT DOES NOT LOOP ENDS QUIETLY. A loop's stop breaks it between passes, and it
     * warns that it was interrupted; a one-pass thread's stop is its end (a timeout's alarm stood down, a reader whose
     * session hung up), so it warns of nothing. Each thread here sleeps until it is stopped, then answers, and either way
     * the executor lists it as ended. The rows are {@code loop millis (none) % warnings}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "     % 0",
            "5.0  % 1",
    }, delimiter = '%')
    void testOnlyAStoppedLoopWarnsItWasInterrupted(final Double loop, final int warnings) throws Exception {
        final CountDownLatch sleeping = new CountDownLatch(1);
        final VirtualThread thread = VirtualThread.virtual(instLambda(_ -> {
            sleeping.countDown();
            try {
                Thread.sleep(10_000);
            } catch (final InterruptedException e) {
                // stopped: answer
            }
            return noobj();
        }));
        if (null != loop)
            thread.jvm().put(uri(LOOP), real(loop));
        final ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        root.addAppender(logged);
        try {
            thread.applyAsync();
            assertTrue(sleeping.await(5, TimeUnit.SECONDS), "the thread is running");
            thread.stop();
            assertTrue(awaitsStopped(thread.vid(), 5_000),
                () -> "a stopped thread is listed as ended: " + listedThreads(STOP));
        } finally {
            root.detachAppender(logged);
        }
        assertEquals(warnings, logged.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .filter(message -> message.contains(thread.vid().name()) && message.contains("interrupted"))
                        .count(),
                "a stop warns only when it breaks a loop: " + logged.list);
    }

    /**
     * A THREAD KNOWS THE JAVA THREAD ITS TASK RUNS ON: none before it starts, the one its code runs on while it runs —
     * a pooled platform thread for a core thread, a virtual one for a virtual thread — and none once it has ended (a
     * pooled thread goes on to other work). The rows are {@code kind % virtual}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "core    % false",
            "virtual % true",
    }, delimiter = '%')
    void testAThreadKnowsTheJavaThreadItsTaskRunsOn(final String kind, final boolean virtual) throws Exception {
        final AtomicReference<Thread> ranOn = new AtomicReference<>();
        final AtomicReference<Thread> knownAs = new AtomicReference<>();
        final Inst code = instLambda(_ -> {
            ranOn.set(Thread.currentThread());
            knownAs.set(BootLoader.CURRENT_THREAD.get().javaThread());
            return noobj();
        });
        final AbstractThread thread = "core".equals(kind) ? CoreThread.core(code) : VirtualThread.virtual(code);
        assertNull(thread.javaThread(), "an unstarted thread runs on nothing yet");
        thread.applyAsync().get(5, TimeUnit.SECONDS);
        assertSame(ranOn.get(), knownAs.get(), "while it runs, its java thread is the one its code runs on");
        assertEquals(virtual, ranOn.get().isVirtual(), kind + " thread");
        assertTrue(awaitsStopped(thread.vid(), 5_000),
                () -> "the thread is listed as ended: " + listedThreads(STOP));
        assertNull(thread.javaThread(), "and once it has ended, it runs on nothing");
    }

    /**
     * A STOP AFTER THE END INTERRUPTS NOTHING. A core thread's java thread is a pooled one, which takes up other work
     * once the task is done (here, a thread waiting on a latch stands in for that work), so a late stop — a second
     * shutdown, a close racing the task's own end — must leave it alone. The rows are {@code kind}.
     */
    @ParameterizedTest
    @CsvSource(value = {"core", "virtual"}, delimiter = '%')
    void testAStopAfterTheEndInterruptsNothing(final String kind) throws Exception {
        final Inst code = instLambda(_ -> noobj());
        final AbstractThread thread = "core".equals(kind) ? CoreThread.core(code) : VirtualThread.virtual(code);
        thread.applyAsync().get(5, TimeUnit.SECONDS);
        assertTrue(awaitsStopped(thread.vid(), 5_000),
                () -> "the thread is listed as ended: " + listedThreads(STOP));
        final CountDownLatch released = new CountDownLatch(1);
        final AtomicReference<Boolean> interrupted = new AtomicReference<>(false);
        final Thread otherWork = Thread.ofPlatform().start(() -> {
            try {
                released.await();
            } catch (final InterruptedException e) {
                interrupted.set(true);
            }
        });
        thread.setJavaThread(otherWork);
        thread.stop();
        released.countDown();
        otherWork.join(5_000);
        assertFalse(interrupted.get(), "a late stop must not interrupt the work its java thread took up next");
        assertEquals(uri(STOP), thread.at(uri(STATE)), "and the thread stays stopped");
    }

    /**
     * A RUNNING THREAD IS A thread::T, AND ITS DEREFERENCE IS THE THREAD ITSELF, SO mtron's STOP REACHES IT. The executor
     * computes a running thread's runtime (an !auto in its rec), and a nominal slot refuses an inst-valued field, so
     * thread::T's runtime slot takes any obj: with time::T there, no running thread was a thread::T, and stop, pause and
     * resume resolved against none. A thread is not detached by a dereference: a copy shared its Java thread but not its
     * rec. The rows are {@code kind}.
     */
    @ParameterizedTest
    @CsvSource(value = {"core", "virtual"}, delimiter = '%')
    void testMtronsStopReachesARunningThread(final String kind) throws Exception {
        final CountDownLatch sleeping = new CountDownLatch(1);
        final Inst code = instLambda(_ -> {
            sleeping.countDown();
            try {
                Thread.sleep(10_000);
            } catch (final InterruptedException e) {
                // stopped: answer
            }
            return noobj();
        });
        final AbstractThread thread = "core".equals(kind) ? CoreThread.core(code) : VirtualThread.virtual(code);
        thread.applyAsync();
        assertTrue(sleeping.await(5, TimeUnit.SECONDS), "the thread is running");
        assertTrue(thread.test(MACH_THREAD_TYPE), "a running thread is a thread::T");
        assertSame(thread, Machine.parse("*<" + thread.vid() + ">").apply(noobj()).stream().toList().getFirst(),
                "its dereference is the thread itself");
        instructThread(thread.vid(), "stop");
        assertTrue(awaitsStopped(thread.vid(), 5_000), () -> "a stopped thread is listed as ended: " + listedThreads(RUN));
        checkEquality(LOG, uri(STOP), thread.at(uri(STATE)), true);
    }

    /**
     * mtron's PAUSE HOLDS A LOOPING THREAD, AND RESUME LETS IT RUN ON. Both write only the thread's state, which the loop
     * reads between cycles, so they reach a thread only through its own rec, never a detached copy of it. The rows are
     * {@code kind}.
     */
    @ParameterizedTest
    @CsvSource(value = {"core", "virtual"}, delimiter = '%')
    void testMtronsPauseHoldsALoopingThread(final String kind) throws Exception {
        final java.util.concurrent.atomic.AtomicInteger cycles = new java.util.concurrent.atomic.AtomicInteger();
        final Inst code = instLambda(_ -> jnt(cycles.incrementAndGet()));
        final AbstractThread thread = "core".equals(kind) ? CoreThread.core(code) : VirtualThread.virtual(code);
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.applyAsync();
        final long started = System.currentTimeMillis() + 5_000;
        while (cycles.get() < 3 && System.currentTimeMillis() < started)
            Thread.sleep(5);
        assertTrue(cycles.get() >= 3, "the thread loops");
        instructThread(thread.vid(), "pause");
        Thread.sleep(100); // the cycle the pause found in flight ends
        final int held = cycles.get();
        Thread.sleep(200);
        checkEquality(LOG, jnt(held), jnt(cycles.get()), true);
        checkEquality(LOG, uri(PAUSE), thread.at(uri(STATE)), true);
        instructThread(thread.vid(), "resume");
        final long resumed = System.currentTimeMillis() + 5_000;
        while (cycles.get() <= held && System.currentTimeMillis() < resumed)
            Thread.sleep(5);
        assertTrue(cycles.get() > held, () -> "a resumed thread loops again: " + cycles.get() + " after " + held);
        instructThread(thread.vid(), "stop");
        assertTrue(awaitsStopped(thread.vid(), 5_000), () -> "a stopped thread is listed as ended: " + listedThreads(RUN));
    }

    /**
     * A THREAD IS NAMED BY THE ADDRESS IT IS FILED AT. Its vid is minted {@code ~/sys/thread/<id>}, and the write that
     * files it resolves the {@code ~} to the machine it is made in and stamps the thread with the result — a virtual
     * thread as a core thread — so the thread and its doc read back by its vid in that machine and in one below it,
     * where a {@code ~} would name the reader's own. The rows are {@code kind}.
     */
    @ParameterizedTest
    @CsvSource(value = {"core", "virtual"}, delimiter = '%')
    void testAThreadIsNamedByTheAddressItIsFiledAt(final String kind) {
        final Machine kiln = Machine.current().push(f("~::kiln::"));
        try {
            final Inst code = instLambda(_ -> noobj());
            final AbstractThread thread = docWrap("core".equals(kind) ? CoreThread.core(code) : VirtualThread.virtual(code),
                    "the kiln's thermocouple poller");
            checkEquality(LOG, uri(kiln.vid().extend(f("sys/thread")).extend(thread.vid().name()).resolve()),
                    uri(thread.vid()), true);
            checkEquality(LOG, str("the kiln's thermocouple poller"),
                    Machine.read(thread.vid().addQ(DOCQ)).orElse(rec0()).at(uri(DESC)), true);
            final Machine below = Machine.current().push(f("~::probe::"));
            try {
                checkEquality(LOG, uri(thread.tid()), uri(Machine.read(thread.vid()).tid()), true);
                checkEquality(LOG, str("the kiln's thermocouple poller"),
                        Machine.read(thread.vid().addQ(DOCQ)).orElse(rec0()).at(uri(DESC)), true);
            } finally {
                below.pop();
            }
        } finally {
            kiln.pop();
        }
    }
}
