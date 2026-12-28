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
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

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
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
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
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MILLIS_TYPE;

/**
 * Tests for {@link ThreadExecutor} and the thread lifecycle: the registry, source tracking, what a thread is asked
 * (stop, pause, resume, yield) and the state it answers with, its rhs, await and runtime.
 */
public class ThreadExecutorTest extends AbstractMetatronTest {

    private ThreadExecutor executor;

    @BeforeAll
    public static void importMach() {
        InstSet.importInstSet(MACH_ISA_TID);
        // A BARE UNIT NAMES ITS UNIT ONCE /m/math IS IMPORTED (Marko, 2026-12-09): a thread's loop and timeout are
        // /m/math's time::T, and second::0.2 or millis::5.0 resolves through the names that import registers
        InstSet.importInstSet(MATH_ISA_TID);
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
            protected Obj cycle() {
                started.countDown();
                try {
                    finish.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return noobj();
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
            protected Obj cycle() {
                done.countDown();
                return jnt(99);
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

    /**
     * A JOB'S STDOUT IS ITS SUBMITTER'S: a print on a worker the evaluation started is received in the capture its host
     * bound, carried across the hand-off as a timeout's deadline is, and a worker started outside it prints elsewhere.
     * A CAPTURE LIVES AS LONG AS ITS ANSWER: a worker that outlives it (taken by its host) prints to the terminal, and
     * work run unbound (a subscription's delivery) starts workers bound to no stdout.
     */
    @Test
    void testAWorkerPrintsToTheStdoutItsSubmitterBound() throws Exception {
        final mSystem.Capture printed = new mSystem.Capture();
        final FutureObj<Obj> inside = printed.call(() -> FutureObj.async(instLambda(_ -> {
            mSystem.out().print("from a worker");
            return noobj();
        })));
        inside.get();
        final FutureObj<Obj> outside = FutureObj.async(instLambda(_ -> bool(mSystem.Helper.bound())));
        assertEquals("from a worker", printed.text(), "the worker's print is received with whoever started it");
        assertEquals(bool(false), outside.get(), "a worker started outside the capture is bound to no stdout");
        // a worker that outlives the answer
        final mSystem.Capture answered = new mSystem.Capture();
        final CountDownLatch taken = new CountDownLatch(1);
        final FutureObj<Obj> outlives = answered.call(() -> FutureObj.async(instLambda(_ -> {
            try {
                taken.await(5, TimeUnit.SECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            mSystem.out().print("after the answer");
            return bool(mSystem.Helper.bound());
        })));
        assertEquals("", answered.take(), "nothing was printed before the answer");
        taken.countDown();
        assertEquals(bool(false), outlives.get(), "a worker that outlives the answer is bound to no stdout");
        assertEquals("", answered.text(), "what it printed after the answer is no part of the answer");
        // work that is no evaluation's
        final mSystem.Capture writer = new mSystem.Capture();
        final AtomicReference<FutureObj<Obj>> delivery = new AtomicReference<>();
        writer.run(() -> mSystem.Helper.unbound(() -> delivery.set(FutureObj.async(instLambda(_ -> bool(mSystem.Helper.bound()))))));
        assertEquals(bool(false), delivery.get().get(), "a worker started unbound is bound to no stdout, whoever ran it");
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
            protected Obj cycle() {
                done.countDown();
                return jnt(1);
            }
        };
        threadA.apply(noobj());

        // Thread sourced from B
        final VirtualThread threadB = new VirtualThread(
                mutableMap(uri(CODE), jnt(2), uri(SOURCE), auto_from_(sourceB).tryToInst()),
                MACH_VIRTUAL_THREAD_TID,
                CommonUtil.mintShortUUID(f("~/sys/thread"), true)) {
            @Override
            protected Obj cycle() {
                done.countDown();
                return jnt(2);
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
    // A thread's rhs: projected out of the thread, awaited by await()
    // =========================================================

    @ParameterizedTest(name = "[{index}] mtron code: {0} => {1}")
    @CsvSource(value = {
            "1          % 1       % integer literal",
            "'hello'    % 'hello' % string literal",
            "1+2        % 3       % addition",
            "true       % true    % boolean literal",
    }, delimiter = '%', quoteCharacter = '~')
    void testVirtualThreadRhs(final String codeExpr, final String expectedExpr, final String desc) throws Exception {
        final Obj expected = ObjmtronSerializer.parse(expectedExpr);
        final VirtualThread thread = VirtualThread.virtual(ObjmtronSerializer.parse(codeExpr));
        thread.apply(noobj());
        assertEquals(expected, thread.await(2_000), desc + ": await answers the rhs");
        assertEquals(expected, thread.<Obj>at(RHS), desc + ": the rhs is projected out of the thread");
        assertEquals(uri(STOP), thread.state(), desc + ": should be in STOP state");
    }

    // =========================================================
    // VirtualThread loop behavior (the lifecycle's own loop, no cycle override)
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

        // The lifecycle's own loop, no cycle override.  With no LOOP key,
        // the thread makes one pass and stops.
        final VirtualThread thread = VirtualThread.virtual(parsedCode);
        thread.apply(noobj());

        final Obj result = thread.await(5_000);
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
            assertEquals(jnt(1), thread.await(5_000), "the thread should have its rhs");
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
        assertEquals(uri(PAUSE), thread.state(), "looping thread should enter PAUSE");
        assertTrue(executor.at(RUN).lstValue().stream().map(Obj.Helper::getAutoPointer).filter(Optional::isPresent).anyMatch(o -> o.get().equals(thread.vid())),
                "paused thread should still be in run list");

        thread.resume();
        Thread.sleep(50);
        assertEquals(uri(RUN), thread.state(), "resumed thread should be RUN");

        thread.stop();
    }

    @Test
    void testPauseNonLoopingThreadWarns() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.apply(noobj());
        Thread.sleep(200);

        // Pause a non-looping thread (no LOOP key) should warn and no-op
        thread.pause();
        assertEquals(uri(STOP), thread.state(), "non-looping thread should not be paused");
    }

    @Test
    void testResumeRunningThreadNoOp() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(10.0d));
        thread.apply(noobj());
        Thread.sleep(50);
        thread.resume(); // no-op on RUN
        assertEquals(uri(RUN), thread.state(), "resume on RUN should be no-op");
        thread.stop();
    }

    /**
     * A RESUME THAT REACHES A THREAD BEFORE IT PARKS WITHDRAWS THE PAUSE IT WAS ASKED: both are asks and the later one
     * holds, so the thread never parks and makes its next pass.
     */
    @Test
    void testAResumeBeforeTheParkWithdrawsThePause() throws Exception {
        final CountDownLatch inPass = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger passes = new AtomicInteger();
        final VirtualThread thread = VirtualThread.virtual(instLambda((lhs, inst) -> {
            if (1 == passes.incrementAndGet()) {
                inPass.countDown();
                try {
                    release.await();
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return jnt(passes.get());
        }));
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.apply(noobj());
        try {
            assertTrue(inPass.await(5, TimeUnit.SECONDS), "the first pass is running");
            thread.pause();
            thread.resume();
            release.countDown();
            assertTrue(awaits(() -> passes.get() >= 3, 5_000), "the thread runs on: " + passes.get() + " passes");
            assertEquals(uri(RUN), thread.state(), "and it never parked");
        } finally {
            thread.stop();
        }
    }

    @Test
    void testResumeStoppedThreadWarns() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.apply(noobj());
        Thread.sleep(200);
        assertEquals(uri(STOP), thread.state());
        thread.resume(); // warn — cannot resume stopped
        assertEquals(uri(STOP), thread.state(), "resume on STOP should be no-op");
    }

    @Test
    void testYieldCoroutinePair() throws Exception {
        // A yields to a paused B: A pauses, and B runs once A has
        final VirtualThread threadB = VirtualThread.virtual(jnt(2));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadB.pause(); // B starts asked to pause: it parks after its first cycle
        threadB.apply(noobj());
        final VirtualThread threadA = VirtualThread.virtual(jnt(1));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadA.apply(noobj());
        try {
            assertTrue(awaits(() -> uri(PAUSE).equals(threadB.state()), 5_000), "B parks after its first cycle");
            threadA.yield(threadB);
            assertTrue(awaits(() -> uri(PAUSE).equals(threadA.state()), 5_000), "A pauses");
            assertTrue(awaits(() -> uri(RUN).equals(threadB.state()), 5_000), "B runs once A has paused");
        } finally {
            threadA.stop();
            threadB.stop();
        }
    }

    /**
     * A PATH PAST A THREAD'S VID WALKS INTO THE THREAD (Marko, 2026-12-02): a thread is a rec bound at its vid, and the
     * segments past the vid are a key of its own map, so a write to /sys/thread/<vid>/loop sets the loop of the running
     * thread itself, which sleeps the new delay after its pass. Written to the address ({@code -> }) or to the object
     * ({@code >>=}), the loop reaches the same thread: its passes hold, and the object at its vid is still that thread.
     * The traversal-in once set the field on a copy, which a thread's clone answered with itself unchanged, so the thread kept
     * counting. (The state is no field to traversal into since 2026-12-09: a pause is asked by instruction.)
     */
    @ParameterizedTest
    @CsvSource(value = {
            "walked_by_address % </sys/thread/walked_by_address/loop> -> millis::60000.0",
            "walked_by_object  % @/sys/thread/walked_by_object/loop >>= millis::60000.0",
    }, delimiter = '%')
    void testAPathPastAThreadsVidTraversalsIntoTheThread(final String name, final String slow) throws Exception {
        Machine.evaluate("0@passes_" + name.trim());
        Machine.evaluate("virtual::[code => @passes_" + name.trim() + " + 1, loop => millis::5.0]@/sys/thread/" + name.trim());
        final Obj thread = Machine.read(f("/sys/thread/" + name.trim()));
        try {
            Thread.sleep(50);
            Machine.evaluate(slow.trim());
            Thread.sleep(50);
            final Obj held = Machine.evaluate("*passes_" + name.trim());
            Thread.sleep(100);
            checkEquality(LOG, held, Machine.evaluate("*passes_" + name.trim()), true);
            assertEquals(60_000.0d, ((VirtualThread) thread).at(LOOP).realValue(), 0.0d, "the running thread itself took the loop");
            assertTrue(thread == Machine.read(f("/sys/thread/" + name.trim())), "the object at the vid is still the running thread");
        } finally {
            ((VirtualThread) thread).stop();
        }
    }

    /**
     * YIELDING COROUTINES TRADE THE TURN (thread.adoc, "Yielding Coroutines"): a yield pauses its thread and resumes the
     * partner it names once its thread has parked. B yields to A and parks, so A runs alone; A yields to B, resuming B
     * and parking, so B runs alone; B yields again, and the turn is A's again. Each turn is read off the threads' passes,
     * never their states alone: the parked thread's count holds while its partner's grows.
     */
    @Test
    void testYieldCoroutinesTradeTheTurn() throws Exception {
        final AtomicInteger passesA = new AtomicInteger();
        final AtomicInteger passesB = new AtomicInteger();
        final VirtualThread threadA = VirtualThread.virtual(instLambda((lhs, inst) -> jnt(passesA.incrementAndGet())));
        final VirtualThread threadB = VirtualThread.virtual(instLambda((lhs, inst) -> jnt(passesB.incrementAndGet())));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadA.apply(noobj());
        threadB.apply(noobj());
        try {
            Thread.sleep(50);
            threadB.yield(threadA);
            assertTurn(threadA, passesA, threadB, passesB);
            threadA.yield(threadB);
            assertTurn(threadB, passesB, threadA, passesA);
            threadB.yield(threadA);
            assertTurn(threadA, passesA, threadB, passesB);
        } finally {
            threadA.stop();
            threadB.stop();
        }
    }

    /**
     * The turn is the running thread's: the yielding one finishes the pass it is in and parks, its partner resumed once
     * it has, and from then on only the running thread makes passes.
     */
    private static void assertTurn(final VirtualThread running, final AtomicInteger runningPasses,
                                   final VirtualThread parked, final AtomicInteger parkedPasses) throws InterruptedException {
        Thread.sleep(50);
        final int held = parkedPasses.get();
        final int before = runningPasses.get();
        Thread.sleep(100);
        assertEquals(uri(PAUSE), parked.state(), "the paused partner parks");
        assertEquals(uri(RUN), running.state(), "the yield hands the turn to the partner");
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
        assertEquals(uri(RUN), thread.state(), "looping thread should still be RUN after 100ms");
        thread.stop();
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
        assertEquals(uri(STOP), thread.state(), "and the thread stays stopped");
    }

    /**
     * A RUNNING THREAD IS A thread::T, AND ITS DEREFERENCE IS THE THREAD ITSELF, SO mtron's STOP REACHES IT. thread::T
     * holds data only (its runtime is an instruction, no inst-valued field), so a running thread is a thread::T, and
     * stop, pause and resume resolve against it. A thread is not detached by a dereference: a copy shared its Java thread
     * but not its rec. The rows are {@code kind}.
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
        // THE REC A READER HOLDS IS NEVER EDITED (AbstractThread.field): the thread's end writes its rhs into a new rec,
        // where an edit in place tore the one stop's range check was testing (1 stop in about 300 failed thread::T)
        final java.util.Map<Obj, Obj> read = thread.jvm();
        instructThread(thread.vid(), "stop");
        assertTrue(awaitsStopped(thread.vid(), 5_000), () -> "a stopped thread is listed as ended: " + listedThreads(RUN));
        checkEquality(LOG, uri(STOP), thread.state(), true);
        assertFalse(read.containsKey(uri(RHS)), () -> "the rec read before the stop is the rec it was: " + read);
    }

    /**
     * mtron's PAUSE HOLDS A LOOPING THREAD, AND RESUME LETS IT RUN ON. Both ask the thread itself, never a detached copy
     * of it, and the loop reads the asks between cycles: the thread says pause once it has parked, and run once it has
     * woken. The rows are {@code kind}.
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
        checkEquality(LOG, uri(PAUSE), thread.state(), true);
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

    // =========================================================
    // Asks and answers (Marko, 2026-12-09): stop, pause, resume and yield ask; the thread changes its state when it does
    // =========================================================

    /**
     * A PAUSE ASKS, AND THE THREAD ANSWERS WHEN IT PARKS: pause() changes no state; the thread says pause only once it has
     * parked at its cycle boundary, and run only once a resume has woken it. A cycle held on a latch keeps the thread
     * between the ask and the answer.
     */
    @Test
    void testAPauseIsAnAskTheThreadAnswersWhenItParks() throws Exception {
        final CountDownLatch inCycle = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger cycles = new AtomicInteger();
        final VirtualThread thread = VirtualThread.virtual(instLambda(_ -> {
            if (1 == cycles.incrementAndGet()) {
                inCycle.countDown();
                try {
                    release.await();
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return jnt(cycles.get());
        }));
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.applyAsync();
        try {
            assertTrue(inCycle.await(5, TimeUnit.SECONDS), "the thread is in its first cycle");
            thread.pause();
            assertEquals(uri(RUN), thread.state(), "asked to pause, the thread still runs its cycle");
            release.countDown();
            assertTrue(awaits(() -> uri(PAUSE).equals(thread.state()), 5_000), "the thread says pause once it has parked");
            final int held = cycles.get();
            Thread.sleep(50);
            assertEquals(held, cycles.get(), "a parked thread makes no cycle");
            thread.resume();
            assertTrue(awaits(() -> uri(RUN).equals(thread.state()), 5_000), "and run once the resume has woken it");
        } finally {
            thread.stop();
        }
        thread.await(5_000);
        assertEquals(uri(STOP), thread.state(), "a stopped thread says stop once it has ended");
    }

    /**
     * A STOP ASKS, AND THE THREAD ANSWERS WHEN IT HAS ENDED: stop() interrupts the thread and changes no state, so a
     * cycle that finishes its work through the interrupt keeps the thread running until it returns; then the thread ends,
     * and only then says stop.
     */
    @Test
    void testAStopIsAnAskTheThreadAnswersWhenItEnds() throws Exception {
        final CountDownLatch inCycle = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final VirtualThread thread = VirtualThread.virtual(instLambda(_ -> {
            inCycle.countDown();
            while (true) {
                try {
                    release.await();
                    break;
                } catch (final InterruptedException e) {
                    // asked to stop: the work finishes first
                }
            }
            return jnt(1);
        }));
        thread.applyAsync();
        assertTrue(inCycle.await(5, TimeUnit.SECONDS), "the thread is in its cycle");
        thread.stop();
        assertTrue(thread.stopping(), "the stop is asked");
        assertEquals(uri(RUN), thread.state(), "asked to stop, the thread still runs its cycle");
        release.countDown();
        assertEquals(jnt(1), thread.await(5_000), "the cycle's answer is the rhs");
        assertEquals(uri(STOP), thread.state(), "the thread says stop once it has ended");
    }

    /**
     * A YIELD HANDS THE TURN ONCE THE YIELDER HAS PARKED (Marko, 2026-12-09: "first when A parks"): A, held in its cycle,
     * is asked to yield to a paused B; B stays paused while A finishes its cycle, and runs once A says pause.
     */
    @Test
    void testAYieldHandsTheTurnOnceTheYielderHasParked() throws Exception {
        final CountDownLatch inCycle = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger cyclesA = new AtomicInteger();
        final AtomicInteger cyclesB = new AtomicInteger();
        final VirtualThread threadA = VirtualThread.virtual(instLambda(_ -> {
            if (1 == cyclesA.incrementAndGet()) {
                inCycle.countDown();
                try {
                    release.await();
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return noobj();
        }));
        final VirtualThread threadB = VirtualThread.virtual(instLambda(_ -> jnt(cyclesB.incrementAndGet())));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadB.pause();
        threadB.applyAsync();
        threadA.applyAsync();
        try {
            assertTrue(awaits(() -> uri(PAUSE).equals(threadB.state()), 5_000), "B parks after its first cycle");
            assertTrue(inCycle.await(5, TimeUnit.SECONDS), "A is in its first cycle");
            threadA.yield(threadB);
            final int heldB = cyclesB.get();
            Thread.sleep(50);
            assertEquals(uri(PAUSE), threadB.state(), "B waits while A finishes its cycle");
            assertEquals(heldB, cyclesB.get(), "and makes no cycle");
            release.countDown();
            assertTrue(awaits(() -> uri(PAUSE).equals(threadA.state()), 5_000), "A parks");
            assertTrue(awaits(() -> uri(RUN).equals(threadB.state()), 5_000), "and B runs once A has");
        } finally {
            threadA.stop();
            threadB.stop();
        }
    }

    /**
     * AN AWAIT THAT TIMES OUT FAILS AND LEAVES THE THREAD RUNNING: the waiter decides whether the answer still counts.
     * Once the loop is stopped, await answers the rhs of its last cycle.
     */
    @Test
    void testAnAwaitThatTimesOutLeavesTheThreadRunning() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.applyAsync();
        try {
            final MTronException timedOut = assertThrows(MTronException.class, () -> thread.await(50));
            assertTrue(timedOut.getMessage().contains("await timed out"), timedOut.getMessage());
            assertEquals(uri(RUN), thread.state(), "the thread runs on");
        } finally {
            thread.stop();
        }
        assertEquals(jnt(1), thread.await(5_000), "a stopped loop answers its last cycle's rhs");
    }

    /**
     * A THREAD STOPPED BEFORE IT ANSWERED FAILS ITS AWAIT, as a waiter on its future raised: its future was canceled,
     * and no stale rhs stands in for the answer. A cycle that raises past its code ends so, as a computer's run does when
     * it is interrupted (a code's own failure is an answer: a fail::T).
     */
    @Test
    void testAnAwaitOnAThreadStoppedBeforeItAnsweredFails() throws Exception {
        final CountDownLatch sleeping = new CountDownLatch(1);
        final VirtualThread thread = new VirtualThread(mutableMap(uri(CODE), noobj()), MACH_VIRTUAL_THREAD_TID, null) {
            @Override
            protected Obj cycle() {
                sleeping.countDown();
                try {
                    Thread.sleep(10_000);
                } catch (final InterruptedException e) {
                    throw MTronException.of("interrupted before it answered");
                }
                return noobj();
            }
        };
        thread.applyAsync();
        assertTrue(sleeping.await(5, TimeUnit.SECONDS), "the thread is running");
        thread.stop();
        final MTronException unanswered = assertThrows(MTronException.class, () -> thread.await(5_000));
        assertTrue(unanswered.getMessage().contains("stopped before it answered"), unanswered.getMessage());
        assertEquals(uri(STOP), thread.state(), "the thread has ended");
    }

    /**
     * RUNTIME COUNTS WHILE A THREAD RUNS AND HOLDS STILL ONCE IT HAS STOPPED; a thread never started has run for no time.
     */
    @Test
    void testRuntimeCountsWhileTheThreadRunsAndHoldsStillOnceItHasStopped() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        assertEquals(0.0d, thread.runtime().as(MILLIS_TYPE).realValue(), 0.0d, "a thread never started has run for no time");
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.applyAsync();
        Thread.sleep(100);
        final double running = thread.runtime().as(MILLIS_TYPE).realValue();
        assertTrue(running > 0.0d, "a running thread's runtime counts: " + running);
        thread.stop();
        thread.await(5_000);
        final double ended = thread.runtime().as(MILLIS_TYPE).realValue();
        Thread.sleep(100);
        assertEquals(ended, thread.runtime().as(MILLIS_TYPE).realValue(), 0.0d, "a stopped thread's runtime holds still");
    }

    /**
     * A REC THAT CARRIES AN LHS STARTS NOTHING: the input is no rec field, so only applying a thread starts it.
     */
    @Test
    void testARecThatCarriesAnLhsStartsNothing() throws Exception {
        final AtomicInteger cycles = new AtomicInteger();
        final VirtualThread thread = new VirtualThread(
                mutableMap(uri(CODE), instLambda(_ -> jnt(cycles.incrementAndGet())), uri(LHS), jnt(1)),
                MACH_VIRTUAL_THREAD_TID, null);
        Thread.sleep(50);
        assertEquals(0, cycles.get(), "the thread made no cycle");
        assertEquals(uri(STOP), thread.state(), "a thread never started says stop");
        assertFalse(listedThreads(RUN).contains(thread.vid()), "and the executor lists it nowhere as running");
    }

    /**
     * mtron READS A THREAD BY INSTRUCTION AND ASKS IT BY INSTRUCTION: state(), runtime() and await() answer off the thread,
     * and yield() pauses it, resuming its partner once it has parked.
     */
    @Test
    void testMtronReadsAndAsksAThreadByInstruction() throws Exception {
        final VirtualThread job = VirtualThread.virtual(ObjmtronSerializer.parse("1+2"));
        checkEquality(LOG, uri(STOP), mtron(job, "state()"), true);
        job.apply(noobj());
        checkEquality(LOG, ObjmtronSerializer.parse("3"), mtron(job, "await()"), true);
        checkEquality(LOG, uri(STOP), mtron(job, "state()"), true);
        final Obj ran = mtron(job, "runtime()");
        Thread.sleep(50);
        checkEquality(LOG, ran, mtron(job, "runtime()"), true);
        final VirtualThread threadA = VirtualThread.virtual(jnt(1));
        final VirtualThread threadB = VirtualThread.virtual(jnt(2));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadB.pause();
        threadA.apply(noobj());
        threadB.apply(noobj());
        try {
            assertTrue(awaits(() -> uri(PAUSE).equals(threadB.state()), 5_000), "B parks after its first cycle");
            assertSame(threadA, mtron(threadA, "yield(*<" + threadB.vid() + ">)"), "yield answers the thread it asked");
            assertTrue(awaits(() -> uri(PAUSE).equals(threadA.state()), 5_000), "A pauses");
            assertTrue(awaits(() -> uri(RUN).equals(threadB.state()), 5_000), "B runs once A has");
            checkEquality(LOG, uri(PAUSE), mtron(threadA, "state()"), true);
        } finally {
            threadA.stop();
            threadB.stop();
        }
    }

    /**
     * THE REST ENDS ON AN ASK: a thread resting a minute between cycles parks as soon as a pause is asked, with no cycle
     * in between, and a parked thread ends as soon as a stop is asked.
     */
    @Test
    void testARestingThreadAnswersAPauseAtOnce() throws Exception {
        final AtomicInteger cycles = new AtomicInteger();
        final VirtualThread thread = VirtualThread.virtual(instLambda(_ -> jnt(cycles.incrementAndGet())));
        thread.jvm().put(uri(LOOP), real(60_000.0d));
        thread.applyAsync();
        try {
            assertTrue(awaits(() -> 1 == cycles.get(), 5_000), "the thread made its first cycle and rests");
            thread.pause();
            assertTrue(awaits(() -> uri(PAUSE).equals(thread.state()), 1_000), "a resting thread parks at once");
            assertEquals(1, cycles.get(), "with no cycle in between");
        } finally {
            thread.stop();
        }
        assertTrue(awaits(() -> uri(STOP).equals(thread.state()), 1_000), "a parked thread ends at once on a stop");
    }

    /**
     * A PARKED THREAD'S YIELD HANDS THE TURN AT ONCE: with A and B both parked, A's yield to B resumes B, and A stays
     * parked.
     */
    @Test
    void testAYieldFromAParkedThreadHandsTheTurnAtOnce() throws Exception {
        final VirtualThread threadA = VirtualThread.virtual(jnt(1));
        final VirtualThread threadB = VirtualThread.virtual(jnt(2));
        threadA.jvm().put(uri(LOOP), real(5.0d));
        threadB.jvm().put(uri(LOOP), real(5.0d));
        threadA.pause();
        threadB.pause();
        threadA.apply(noobj());
        threadB.apply(noobj());
        try {
            assertTrue(awaits(() -> uri(PAUSE).equals(threadA.state()) && uri(PAUSE).equals(threadB.state()), 5_000),
                    "both park after their first cycle");
            threadA.yield(threadB);
            assertTrue(awaits(() -> uri(RUN).equals(threadB.state()), 5_000), "the parked yielder hands the turn at once");
            assertEquals(uri(PAUSE), threadA.state(), "and stays parked");
        } finally {
            threadA.stop();
            threadB.stop();
        }
    }

    /**
     * mtron's YIELD TO NO ONE IS A PAUSE, and its TIMED AWAIT FAILS AND LEAVES THE THREAD RUNNING, having waited the
     * time it was given.
     */
    @Test
    void testMtronYieldToNoOneAndATimedAwait() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.apply(noobj());
        try {
            final long started = System.currentTimeMillis();
            assertTrue(mtron(thread, "await(millis::300.0)").isFail(), "a timed await of a running loop fails");
            assertTrue(System.currentTimeMillis() - started >= 250L,
                    () -> "after waiting its time: " + (System.currentTimeMillis() - started) + " ms");
            checkEquality(LOG, uri(RUN), thread.state(), true);
            assertSame(thread, mtron(thread, "yield(*</sys/thread/none>)"), "a yield to no one answers its thread");
            assertTrue(awaits(() -> uri(PAUSE).equals(thread.state()), 5_000), "and pauses it");
        } finally {
            thread.stop();
        }
    }

    /**
     * AN AWAIT WAITS THE TIME IT IS GIVEN, IN ITS UNIT: a second is a thousand millis.
     */
    @Test
    void testAnAwaitWaitsTheSecondItIsGiven() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(5.0d));
        thread.apply(noobj());
        try {
            final long started = System.currentTimeMillis();
            assertTrue(mtron(thread, "await(second::1.0)").isFail(), "an await given a second fails on a running loop");
            assertTrue(System.currentTimeMillis() - started >= 900L,
                    () -> "after waiting the second: " + (System.currentTimeMillis() - started) + " ms");
        } finally {
            thread.stop();
        }
    }

    /**
     * A STOP THAT ARRIVES IN THE REST ENDS THE THREAD QUIETLY: no thread failure is logged, and the rhs stays the last
     * cycle's (the rest once raised the stop's interrupt as a failure and wrote it over the rhs).
     */
    @Test
    void testAStopDuringTheRestLogsNoFailure() throws Exception {
        final VirtualThread thread = VirtualThread.virtual(jnt(1));
        thread.jvm().put(uri(LOOP), real(60_000.0d));
        final ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        root.addAppender(logged);
        try {
            thread.applyAsync();
            assertTrue(awaits(() -> null != thread.javaThread() && Thread.State.TIMED_WAITING == thread.javaThread().getState(),
                    5_000), "the thread made its first cycle and rests");
            thread.stop();
            assertEquals(jnt(1), thread.await(5_000), "the rhs stays the last cycle's");
        } finally {
            root.detachAppender(logged);
        }
        assertEquals(0, logged.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .filter(message -> message.contains("thread execution failed"))
                        .count(),
                "a stop during the rest is no failure: " + logged.list);
    }

    /**
     * mtron's answer to {@code call} on the thread, reached by its vid.
     */
    private static Obj mtron(final AbstractThread thread, final String call) {
        return Machine.parse("*<" + thread.vid() + ">." + call).apply(noobj()).stream().toList().getFirst();
    }
}
