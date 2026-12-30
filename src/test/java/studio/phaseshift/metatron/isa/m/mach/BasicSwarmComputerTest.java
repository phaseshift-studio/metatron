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

package studio.phaseshift.metatron.isa.m.mach;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_COMPUTER_TYPE;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SWARM_COMPUTER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_THREAD_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_THREAD_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.LazyObjs.lazyObjs;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.noobjRec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * Verifies that BasicSwarmComputer's monadic state (running, barriers, halted)
 * lives in the jvm map, survives pause/resume, and is cloneable.
 */
public class BasicSwarmComputerTest extends AbstractMetatronTest {

    // ======================== Sync execution ========================

    @Test
    public void testSyncApplyReturnsExpectedResult() {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);
        final Obj result = mach.apply(noobj());
        assertFalse(result.isNoObj(), "expected non-noobj result from 1+2");
        assertTrue(result.toString().contains("3"), "expected result to contain 3");
    }

    /**
     * A CODE HEADED BY A FOLD, APPLIED TO NOTHING, FOLDS ONCE: the fold's barrier is where its stream gathers, so what
     * started joins it, and the fold is never reached a second way (count().plus(1) answered {2}1). Each row: the code
     * % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "count().plus(1)          % 1",
            "sum().plus(1)            % 1",
            "count().plus(1).count()  % 1",
            "count().plus(1).plus(1)  % 2",
            "{1,2}.count().plus(1)    % 3",
    }, delimiter = '%')
    public void testAFoldAtTheHeadFoldsOnce(final String code, final String answer) {
        checkCodeParseApply(LOG, code.trim(), answer.trim());
    }

    // ======================== Opt-in path tracking ========================

    @Test
    public void testAbsentMonadStateUsesTheSharedEmptyRecord() {
        final BasicSwarmComputer computer = BasicSwarmComputer.of(ObjmtronSerializer.parse("1.plus(2)").as());
        computer.resolve(noobj());
        final StatefulMonad monad = computer.running().elements().findFirst().orElseThrow().as();
        final StatefulMonad absent = monad.state(noobjRec());
        assertSame(rec0(), absent.state());
        assertSame(rec0(), StatefulMonad.of(absent.jvm()).state());
        assertEquals(jnt(2), absent.incrLoop(2).loop());
        assertEquals(jnt(0), absent.loop(), "updating the monad leaves the empty state untouched");
    }

    @Test
    public void testPathAccrualIsOptIn() {
        // code without path(): resolve must not tag ?path, and stepping must not accrue a path
        final BasicSwarmComputer mach = BasicSwarmComputer.of(ObjmtronSerializer.parse("1.plus(2)").as());
        mach.resolve(noobj());
        final StatefulMonad monad = mach.running().elements().findFirst().orElseThrow().as();
        assertFalse(monad.code().tid().hasQ(PATH), "code without path() must not be tagged ?path");
        final StatefulMonad stepped = monad.next(jnt(3));
        assertTrue(stepped.state().at(uri(PATH)).isNoObj(), "monad state must not gather a path when path() is absent");
    }

    @Test
    public void testPathAccruesWhenRead() {
        // code with path(): resolve must tag ?path, and stepping must accrue a path
        final BasicSwarmComputer mach = BasicSwarmComputer.of(ObjmtronSerializer.parse("1.plus(2).path()").as());
        mach.resolve(noobj());
        final StatefulMonad monad = mach.running().elements().findFirst().orElseThrow().as();
        assertTrue(monad.code().tid().hasQ(PATH), "code with path() must be tagged ?path");
        final StatefulMonad stepped = monad.next(jnt(3));
        assertFalse(stepped.state().at(uri(PATH)).isNoObj(), "monad state must gather a path when path() is read");
    }

    // ======================== Monadic queues in jvm ========================

    @Test
    public void testMachineStateIsInJvm() {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);
        LOG.warn(mach);
        assertTrue(mach.at(f(CACHE).extend(RUN)).isNoObj());
        assertFalse(mach.at(f(CACHE).extend(BARRIER)).isNoObj());
        assertTrue(mach.at(f(CACHE).extend(HALTED)).isNoObj());
        assertFalse(mach.at(CODE).isNoObj());
        // Execute synchronously
        mach.apply(noobj());
        // After execution: halted should have results
        final Obj halted = mach.at(f(CACHE).extend(HALTED));
        assertNotNull(halted, "halted should exist after execution");
        assertFalse(halted.isNoObj(), "halted should not be noobj after execution");
    }

    // ======================== Clone preserves state ========================

    @Test
    public void testClonePreservesMachineState() {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);
        mach.apply(noobj());

        // Clone with the same jvm
        final BasicSwarmComputer clone = mach.clone(mach.jvm(), mach.tid(), mach.vid());

        // Clone should have same halted result
        assertFalse(clone.halted().isNoObj(), "clone should preserve halted");
        assertEquals(mach.halted().toString(), clone.halted().toString(), "clone halted should match original");

        // Clone should have its own running queue (not shared reference for new clones)
        assertNotNull(clone.running(), "clone should have a running queue");

        // Clone should be independently executable with new code
        final Code newCode = ObjmtronSerializer.parse("3.plus(4)").as();
        final BasicSwarmComputer reclone = clone.code(newCode);
        final Obj result = reclone.apply();
        assertFalse(result.isNoObj(), "reclone with new code should execute");
    }

    // ======================== Pause / resume lifecycle ========================

    /**
     * A PAUSE ASKED OF A COMPUTER HOLDS ITS RUN BETWEEN MONAD STEPS until a resume, looping or not: the run, made on
     * another thread, parks at its first step and says pause, and resumed, it finishes and answers its rhs.
     */
    @Test
    public void testAPausedComputerHoldsItsRunUntilResumed() throws Exception {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);
        mach.pause();
        final AtomicReference<Obj> answer = new AtomicReference<>();
        final Thread caller = runOn(Machine.current(), () -> answer.set(mach.apply(noobj())));
        assertTrue(awaits(() -> uri(PAUSE).equals(mach.state()), 5_000), "the run parks at a monad step");
        Thread.sleep(100);
        assertNull(answer.get(), "and holds there");
        mach.resume();
        caller.join(5_000);
        assertFalse(caller.isAlive(), "resumed, the run finishes");
        assertFalse(answer.get().isNoObj(), "and answers");
        assertSame(answer.get(), mach.<Obj>at(RHS), "a run's answer is the computer's rhs");
    }

    @Test
    public void testPauseMidExecutionPreservesQueues() throws Exception {
        final Code code = ObjmtronSerializer.parse("{1,2,3,4,5,6,7,8,9}.repeat(code=>+1,until=>?>200).count()").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);

        record Snap(String phase, long running, long barriers, long halted, String state, String result) {
        }
        final var snaps = new java.util.ArrayList<Snap>();

        // --- before ---
        snaps.add(new Snap("before",
                mach.running().elements().count(),
                mach.barriers().elements().count(),
                mach.halted().elements().count(), "-", "-"));

        // --- start async, then pause ---
        mach.applyAsync();
        Thread.sleep(50);
        mach.pause();

        // --- paused: the computer says so once it has parked between monad steps ---
        awaits(() -> !uri(RUN).equals(mach.state()), 5_000);
        final String statePaused = mach.state().toString();
        snaps.add(new Snap("paused",
                mach.running().elements().count(),
                mach.barriers().elements().count(),
                mach.halted().elements().count(), statePaused, "-"));
        assertTrue(statePaused.contains("pause"), "state should be PAUSE");

        // --- resume ---
        mach.resume();
        final Obj result = mach.await(30_000);
        final String stateDone = mach.state().toString();

        // --- done ---
        snaps.add(new Snap("done",
                mach.running().elements().count(),
                mach.barriers().elements().count(),
                mach.halted().elements().count(), stateDone, result.toString()));

        // --- after ---
        snaps.add(new Snap("after",
                mach.running().elements().count(),
                mach.barriers().elements().count(),
                mach.halted().elements().count(), stateDone, "-"));

        // --- display ---
        final String fmt = "%-8s %-8s %-9s %-8s %-6s %s%n";
        System.out.printf("%n" + fmt, "phase", "running", "barriers", "halted", "state", "result");
        System.out.println("-------- -------- --------- -------- ------ ------");
        snaps.forEach(s -> System.out.printf(fmt, s.phase, s.running, s.barriers, s.halted, s.state, s.result));

        // --- verify ---
        assertTrue(snaps.get(2).halted > 0, "should have halted output after completion");
        assertFalse(result.isNoObj(), "should produce non-noobj result");
    }

    @Test
    public void testAStoppedComputerRunsNoFurther() {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);

        mach.stop();
        assertTrue(mach.stopping(), "the stop is asked, for good");
        assertEquals(uri(STOP), mach.state(), "a computer never started says stop");
        assertTrue(mach.apply(noobj()).isFail(), "a stopped computer's run answers the interruption");
    }

    /**
     * A COMPUTER'S CLONE KEEPS THE RUN AND STARTS ITS OWN LIFECYCLE: the run's state is in the rec, which the clone
     * carries, and the asks are the computer's own, so a stop asked of the original is no stop of its clone.
     */
    @Test
    public void testAComputerCloneKeepsTheRunAndStartsItsOwnLifecycle() {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);

        // Execute to populate halted, then ask a stop
        mach.apply(noobj());
        mach.stop();

        // Count what's in the queues
        final long haltedCount = mach.halted().stream().count();

        // Clone the machine: another computer, whose asks are its own
        final BasicSwarmComputer clone = mach.clone(mach.jvm(), mach.tid(), mach.vid());
        assertNotSame(mach, clone, "a computer's clone is another computer");
        assertFalse(clone.stopping(), "and a stop asked of the original is not the clone's");

        // Verify queues survived the clone — counts preserved
        assertEquals(haltedCount, clone.halted().stream().count(),
                "clone should preserve halted count");
    }

    // ======================== Machine IS-A Thread ========================

    @Test
    public void testMachineHasThreadLifecycle() {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);

        // Machine has thread lifecycle operations, and computer::T refines thread::T
        assertTrue(mach.test(MACH_THREAD_TYPE), "a computer is a thread::T");
        assertEquals(MACH_THREAD_TID, MACH_COMPUTER_TYPE.tid(), "computer::T's parent is thread::T");
        assertNotNull(mach.state(), "machine should have thread state");
        assertNotNull(mach.future(), "machine should have a future");
        assertNotNull(mach.source(), "machine should have a source");
    }

    @Test
    public void testAsyncExecutionProducesResult() throws Exception {
        final Code code = ObjmtronSerializer.parse("1.plus(2)").as();
        final BasicSwarmComputer mach = BasicSwarmComputer.of(code);

        // Async execution
        mach.applyAsync(noobj());

        // Block for result
        final Obj result = mach.await(30_000);
        assertFalse(result.isNoObj(), "async execution should produce non-noobj result");
    }

    /**
     * Run {@code body} on a new platform thread that stands in {@code machine}, as the test thread does.
     */
    private static Thread runOn(final Machine machine, final Runnable body) {
        return Thread.ofPlatform().start(() -> {
            Machine.current(machine);
            body.run();
        });
    }

    /**
     * a source that hands over 1 and 2 and then throws, as a cursor whose connection broke
     */
    private static Iterator<Obj> breaking() {
        return new Iterator<>() {
            private int at = 0;

            @Override
            public boolean hasNext() {
                return true;
            }

            @Override
            public Obj next() {
                if (++this.at > 2)
                    throw MTronException.of("the cursor broke");
                return jnt(this.at);
            }
        };
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{1,2,3}.inst?int<=int&law=[once](){plus(1)} % 2",
            "{1,2,3,4,5,6}.plus(1).inst?lst<=int{2}&law=[once](){>-[,]} % [2,3]",
            "{1,2,3,4}.inst?lst<=int{2}&law=[pure](){>-[,]} % {[1,2],[3,4]}",
            "{1,2,3,4,5,6}.inst?lst<=int{2}(){>-[,]} % {[1,2],[3,4],[5,6]}",
            "{1,2,3,4,5,6}.inst?lst<=int{2}&law=[once](){>-[,]} % [1,2]",
            "{1,2,3,4,5,6}.inst?lst<=int{2}&law=[once](){>-[,]}.count() % 1",
            "{1,2,3,4,5}.take?int{3}<=int{3}(3) % {1,2,3}",
            "{1,2,3,4,5,6}.take?int{3}<=int{3}(3) % {1,2,3}",
            "{1,2,3,4,5,6}.skip?int{*}<=int{2}(1).take(2) % {2,4}",
            "{1,2,3,4,5}.take(3).count() % 3",
            "{1,2}.take(5) % {1,2}",
            "{1,2,3}.take(1) % 1",
            "{1,2,3}.take(0).count() % 0",
            "{1,2,3}.take(-2) % {2,3}"
    })
    public void testOnceAndRepeatedPages(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    public void testOnceClosesALazyPage() {
        final Call page = ObjmtronSerializer.parse("inst?lst<=int{2}&law=[once](){>-[,]}").as();
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        assertEquals(lst(jnt(1), jnt(2)), BasicSwarmComputer.of(page).apply(hundred(read, closed)));
        assertEquals(2, read.get());
        assertEquals(1, closed.get());
    }

    /** A hundred lazy objs with counters for reads and closes. */
    private static Obj hundred(final AtomicInteger read, final AtomicInteger closed) {
        return lazyObjs(IntStream.rangeClosed(1, 100).mapToObj(i -> {
            read.incrementAndGet();
            return (Obj) jnt(i);
        }).iterator(), closed::incrementAndGet);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "take?int{3}<=int{3}(3).take(1) % 3 % 1",
            "skip(3).take(200).take(2) % 5 % {4,5}",
            "skip(5).take(5)            % 10 % {6,7,8,9,10}",
            "range(5,5)                 % 10 % {6,7,8,9,10}",
            "skip(3).range(2,5).take(2) % 7 % {6,7}",
            "take(20).skip(3).take(2) % 5 % {4,5}",
            "skip(100).take(0)        % 0 % noobj",
            "range(100,0)             % 0 % noobj",
            "skip(3).take(2).skip(1)  % 5 % 5",
            "skip(3).count()          % 100 % 97",
            "skip(-2).take(2)         % 100 % {98,97}"
    })
    void testWindowDemand(final String code, final int count, final String expected) {
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final Call windows = ObjmtronSerializer.parse(code).as();
        // Construction peeks twice to distinguish an empty stream, a singleton and a stream.
        final Obj source = hundred(read, closed);
        final int peeked = read.get();
        final Obj result = BasicSwarmComputer.of(windows).apply(source);
        checkEquality(LOG, ObjmtronSerializer.parse(expected), result, true);
        assertEquals(Math.max(peeked, count), read.get(), code);
        assertEquals(1, closed.get(), code);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"skip(50).take(2)", "range(50,2)"})
    void testBoundedSkipUsesTheCursor(final String code) {
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final Call windows = ObjmtronSerializer.parse(code).as();
        final Obj result = BasicSwarmComputer.of(windows).apply(lazyObjs(cursor(read, false), closed::incrementAndGet));
        checkEquality(LOG, objs(jnt(51), jnt(52)), result, true);
        assertEquals(4, read.get(), "two members read ahead and two returned");
        assertEquals(1, closed.get());
    }

    @Test
    void testWindowClosesAFailingCursor() {
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final Call windows = ObjmtronSerializer.parse("skip(50).take(2)").as();
        final Obj stream = lazyObjs(cursor(read, true), closed::incrementAndGet);
        assertThrows(IllegalStateException.class, () -> BasicSwarmComputer.of(windows).apply(stream));
        assertEquals(2, read.get());
        assertEquals(1, closed.get());
    }

    private static LazyObjs.Cursor cursor(final AtomicInteger read, final boolean broken) {
        return new LazyObjs.Cursor() {
            private int at;

            @Override
            public boolean hasNext() {
                return this.at < 100;
            }

            @Override
            public Obj next() {
                read.incrementAndGet();
                return jnt(++this.at);
            }

            @Override
            public boolean skip() {
                if (broken) throw new IllegalStateException("cursor failed");
                if (!this.hasNext()) return false;
                this.at++;
                return true;
            }
        };
    }

    /**
     * TAKE STOPS READING A STREAM AT ITS COUNT (2026-12-18): take(2) reads two of a hundred and closes the stream,
     * where it drained all hundred before. A take at the head of the code is handed the stream whole (split), and a take
     * past the head is handed it by the instruction before, as a read hands its stream over, at its barrier.
     */
    @Test
    public void testATakeReadsAStreamToItsCountAndClosesIt() {
        final Call take = ObjmtronSerializer.parse("take(2)").as();
        assertEquals(objs(jnt(1), jnt(2)), BasicSwarmComputer.of(take).apply(objs(jnt(1), jnt(2), jnt(3), jnt(4))));
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        assertEquals(objs(jnt(1), jnt(2)), BasicSwarmComputer.of(take).apply(hundred(read, closed)));
        assertEquals(2, read.get(), "the head must not read a third record");
        assertEquals(1, closed.get(), "and closed the stream");
        read.set(0);
        closed.set(0);
        final Inst stream = MInst.instLambda((lhs, inst) -> hundred(read, closed));
        assertEquals(objs(jnt(1), jnt(2)), BasicSwarmComputer.of(MCode.of(List.of(stream, take.insts().getFirst()))).apply(noobj()));
        assertEquals(2, read.get(), "the barrier must not read a third record");
        assertEquals(1, closed.get(), "and closed the stream");
        read.set(0);
        closed.set(0);
        final Call five = ObjmtronSerializer.parse("take(5)").as();
        assertEquals(objs(jnt(1), jnt(2), jnt(3), jnt(4), jnt(5)), BasicSwarmComputer.of(five).apply(hundred(read, closed)));
        assertEquals(5, read.get(), "no sixth record was decoded");
        assertEquals(1, closed.get());
    }

    /**
     * A READ THE PROCESSOR TAKES AS IT COMES (2026-12-18): a stream a space holds is handed on by *x as a stream, so
     * *x.take(2) reads two of a hundred and closes it, through the space's post-read too, which maps each member
     * as it is taken. The stream is that read's alone: a read nested in it, as a template's or a program's the read
     * starts, is read whole, so the template renders the names it read, never a stream. A read the swarm does not run,
     * the one-step *x, answers the stream whole, as its caller may count it or traversal it twice, and so does a traversal that
     * keeps its path, as its path keeps what each step answered. A source that throws ends its stream with a caught fail
     * in its place, streamed or read whole. Each read opens a stream of its own, as a file or a cursor does, so the
     * run's is the last opened, and every one opened, the compile's too, is closed.
     */
    @Test
    public void testAStreamReadIsTakenAsItComes() {
        final memSpace space = memSpace.of(f("/streamed/#"), f("/streamed"));
        // a q-proc declared, so a read runs the post-read, never the layer's shortcut for a space that declares none
        space.addQ(QProc.Helper.build(f("/m/qproc/tenfold"), f("tenfold"))
                           .postRead((vid, obj) -> jnt(10L * obj.intValue()))
                           .create());
        Machine.current().memory().addSpace(space);
        try {
            final List<AtomicInteger[]> opened = new CopyOnWriteArrayList<>();
            space.directWriter().apply(f("/streamed/x"), auto_(MInst.instC(M_ISA_INST_TID.rng(ALL_STAR), lst(), (lhs, inst) -> {
                final AtomicInteger[] counts = {new AtomicInteger(), new AtomicInteger()};
                opened.add(counts);
                return hundred(counts[0], counts[1]);
            })).tryToInst());
            checkCodeParseApply(LOG, "*</streamed/x>.take(2)", "{1,2}");
            // the compile types the read by reading it (SpecificitySelector's fast from() resolution), and closes what it read
            opened.forEach(counts -> assertEquals(1, counts[1].get(), "every stream opened is closed"));
            final AtomicInteger[] run = opened.getLast();
            assertTrue(run[0].get() <= 4, "the read's take(2) read " + run[0].get() + " of a hundred");
            assertEquals(1, run[1].get(), "and closed the stream");
            checkCodeParseApply(LOG, "*</streamed/x?tenfold>.take(2)", "{10,20}");
            assertTrue(opened.getLast()[0].get() <= 4, "the post-read's take(2) read " + opened.getLast()[0].get() + " of a hundred");
            assertEquals(1, opened.getLast()[1].get(), "and closed the stream");
            // a template's read, nested in the read the processor runs, reads whole
            space.directWriter().apply(f("/streamed/names"), auto_(MInst.instC(M_ISA_INST_TID.rng(ALL_STAR), lst(),
                    (lhs, inst) -> lazyObjs(List.<Obj>of(uri("a"), uri("b"), uri("c")).iterator()))).tryToInst());
            space.directWriter().apply(f("/streamed/a"), jnt(1));
            space.directWriter().apply(f("/streamed/b"), jnt(2));
            space.directWriter().apply(f("/streamed/c"), jnt(3));
            checkCodeParseApply(LOG, "*</streamed/${*/streamed/names}>.sum()", "6");
            final Obj whole = ObjmtronSerializer.parse("*</streamed/x>").apply();
            assertFalse(whole instanceof LazyObjs, "the one-step *x answers its stream whole");
            assertEquals(100, opened.getLast()[0].get(), "having read all of it");
            assertEquals(1, opened.getLast()[1].get(), "a read answered whole spends its stream, and closes it");
            // a program the read starts reads whole, a from() of its own: the ask is the outer read's alone
            space.directWriter().apply(f("/streamed/via"), auto_(from_(f("/streamed/x")).tryToInst()).tryToInst());
            checkCodeParseApply(LOG, "*</streamed/via>.take(2)", "{1,2}");
            assertEquals(100, opened.getLast()[0].get(), "a program the read starts reads its stream whole");
            // a traversal that keeps its path reads whole: the read's step keeps the hundred, never a stream the steps after
            // it spent ([*</streamed/x>, {1,…,100}, plus(1), 2])
            final Obj traversed = ObjmtronSerializer.parse("*</streamed/x>.plus(1).path().take(1)").apply();
            final Obj kept = traversed.lstValue().get(1);
            assertFalse(kept instanceof LazyObjs, "the path keeps the read's answer whole: " + traversed);
            assertEquals(cInt.of(100L), kept.c(), "all of it");
            // a source that throws ends its stream with a caught fail in its place, streamed and read whole alike
            final AtomicInteger breaks = new AtomicInteger();
            final AtomicInteger broken = new AtomicInteger();
            space.directWriter().apply(f("/streamed/broken"), auto_(MInst.instC(M_ISA_INST_TID.rng(ALL_STAR), lst(), (lhs, inst) -> {
                breaks.incrementAndGet();
                return lazyObjs(breaking(), broken::incrementAndGet);
            })).tryToInst());
            for (final String code : List.of("*</streamed/broken>.take(5)", "*</streamed/broken>")) {
                final List<Obj> members = ObjmtronSerializer.parse(code).apply().stream().toList();
                assertEquals(List.of(jnt(1), jnt(2)), members.subList(0, 2), code);
                assertEquals(3, members.size(), code + " reads its source no further: " + members);
                assertTrue(members.get(2).isCaughtFail(), code + " ends with a caught fail: " + members.get(2));
            }
            assertEquals(breaks.get(), broken.get(), "every stream of a broken source is closed");
        } finally {
            Machine.current().memory().removeSpace(space.vid());
        }
    }

    /**
     * A FULL TAKE STOPS ITS UPSTREAM (2026-12-18): a filter between a read and take(2) takes the stream a member at a
     * time, and once take(2) holds two, what runs before it is dropped and the stream closed, so it reads about three of
     * a hundred. A filter, as filter_float never slides a take past one. An upstream that writes runs to the end, as it
     * would with no take after it: every member is written.
     */
    @Test
    public void testAFullTakeStopsItsUpstream() {
        final memSpace space = memSpace.of(f("/cut/#"), f("/cut"));
        Machine.current().memory().addSpace(space);
        try {
            final List<AtomicInteger[]> opened = new CopyOnWriteArrayList<>();
            space.directWriter().apply(f("/cut/x"), auto_(MInst.instC(M_ISA_INST_TID.rng(ALL_STAR), lst(), (lhs, inst) -> {
                final AtomicInteger[] counts = {new AtomicInteger(), new AtomicInteger()};
                opened.add(counts);
                return hundred(counts[0], counts[1]);
            })).tryToInst());
            checkCodeParseApply(LOG, "*</cut/x>.is(gt(0)).take(2)", "{1,2}");
            assertTrue(opened.getLast()[0].get() <= 4, "a full take(2) past a filter read " + opened.getLast()[0].get() + " of a hundred");
            assertEquals(1, opened.getLast()[1].get(), "and closed the stream");
            checkCodeParseApply(LOG, "*</cut/x>.is(gt(0)).take?int{3}<=int{3}(3)", "{1,2,3}");
            assertTrue(opened.getLast()[0].get() <= 4, "the explicit take must close the upstream");
            assertEquals(1, opened.getLast()[1].get());
            ObjmtronSerializer.parse("*</cut/x>.to(/cut/last).take(2)").apply();
            assertEquals(100, opened.getLast()[0].get(), "an upstream that writes reads to the end");
            assertEquals(jnt(100), ObjmtronSerializer.parse("*</cut/last>").apply(), "and writes every member");
        } finally {
            Machine.current().memory().removeSpace(space.vid());
        }
    }

    @Test
    public void testAComputerRefusesALoop() {
        final MTronException refused = assertThrows(MTronException.class, () -> new BasicSwarmComputer(
                mutableMap(uri(CODE), ObjmtronSerializer.parse("1.plus(2)"), uri(LOOP), real(5.0d)),
                MACH_SWARM_COMPUTER_TID, null));
        assertTrue(refused.getMessage().contains("loop is refused"), refused.getMessage());
    }
}
