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

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.MACH_ISA_TID;
import static studio.phaseshift.metatron.Tokens.RUN;
import static studio.phaseshift.metatron.Tokens.STOP;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

/**
 * timeout(code, time): the code's answer on the lhs if it gives one within the time, and a catchable fail::T
 * otherwise. The time runs out by interrupting the evaluating thread, so the endless traversals here end where a traversal checks
 * its thread, once a run ({@code {*}neg()} never leaves int and never settles, 1 and -1 a cycle of two, which an
 * open span traversals on where it stops at a fixpoint). The time is a time::T,
 * so /m/math is imported: its units ({@code second}, {@code millis}) resolve there.
 */
public class TimeoutInstTest extends AbstractInstSetTest {

    public TimeoutInstTest() {
        super(mathInstSet::new);
    }

    @BeforeAll
    public static void importInstSets() {
        // mtron's thread instructions (stop) live in /m/mach, and sleep in /m/sys
        InstSet.importInstSet(MACH_ISA_TID);
        InstSet.importInstSet(SYS_ISA_TID);
    }

    /**
     * THE TIME IS THE CODE'S DEADLINE TOO (Marko, 2026-12-19: timeout() is the one timeout): every future the code waits
     * on waits until the time runs out, longer than the tracer's timeout/future as well as shorter. With the setting at
     * 1 ms, a partition's lane that sleeps 300 ms outlives the merge's wait, unless a timeout around the partition gives
     * it longer, or a timeout in the lane does (the merge waits as long as the lane's timeouts may run), and a timeout
     * around that one with less time keeps its earlier deadline. The rows are {@code code % what it answers}.
     */
    @ParameterizedTest
    @Timeout(30)
    @CsvSource(delimiter = '%', value = {
            "1.partition(_ => sleep(millis::300.0))                                                       % <ERROR>",
            "1.timeout(partition(_ => sleep(millis::300.0)),second::5.0)                                  % 1",
            "1.partition(_ => timeout(sleep(millis::300.0),second::5.0))                                  % 1",
            "1.partition(_ => timeout(second::5.0).sleep(millis::300.0))                                  % 1",
            "1.timeout(timeout(partition(_ => sleep(millis::300.0)),second::5.0),millis::100.0).catch(7) % 7",
            "1.timeout(partition(_ => timeout(sleep(millis::300.0),second::5.0)),millis::100.0).catch(7) % 7",
    })
    public void testTheTimeIsTheDeadlineOfEveryWaitInTheCode(final String code, final String expected) {
        final Tracer tracer = Machine.current().processor().tracer();
        final int setting = tracer.futureTimeoutMillis();
        tracer.futureTimeoutMillis(1);
        try {
            checkCodeParseApply(LOG, code, expected);
        } finally {
            tracer.futureTimeoutMillis(setting);
        }
    }

    /**
     * A TIMEOUT OF ITS TAIL (Marko, 2026-12-19: "timeout(60).a.b.c.d would be nice"): {@code timeout(time)} times the rest
     * of its pipeline, the whole stream at once, up to the back() that closes it, a {@code ;} or the pipeline's end, as a
     * gathering {@code timeout(code, time)} times its code. What follows its back() runs untimed, so a catch() there
     * catches the timeout's fail, where a catch() inside the tail is part of what is timed. The rows are
     * {@code code % what it answers}.
     */
    @ParameterizedTest
    @Timeout(30)
    @CsvSource(delimiter = '%', value = {
            "1.timeout(second::1.0).plus(1)                                                            % 2",
            "{1,2,3}.timeout(second::1.0).plus(1)                                                      % {2,3,4}",
            "{1,2,3}.timeout(second::1.0).plus(1).sum()                                                % 9",
            "{1,2,3}.timeout?<=int{*}(sum(),second::1.0)                                               % 6",
            "timeout(second::1.0).map(5)                                                               % 5",
            "1.timeout(second::1.0).plus(1).back().plus(10)                                            % 12",
            "1.timeout(millis::100.0).{*}neg().back().catch(5)                                         % 5",
            "1.timeout(millis::100.0).{*}neg().catch(5)                                                % <ERROR>",
            "1.timeout(second::5.0).plus(1).timeout(second::5.0).plus(2).back().plus(3).back().plus(4) % 11",
            "1.timeout(millis::200.0).plus(1); 7.sleep(millis::500.0)                                  % 7",
    })
    public void testATimeoutOfItsTailTimesTheRestOfThePipeline(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ?timeout IS RETIRED (Marko, 2026-12-19): a timeout is {@code timeout(code, time)}'s, so a {@code ?timeout} on any
     * instruction, on a partition's place or on a branch's key is refused by name, never dropped in silence. The rows are
     * {@code code % what it answers}.
     */
    @ParameterizedTest
    @Timeout(30)
    @CsvSource(delimiter = '%', value = {
            "1.plus?timeout=5(1)                             % <ERROR>",
            "1.partition?timeout=5(_ => plus(1))             % <ERROR>",
            "1.partition(_ => <//local?timeout=5> => plus(1)) % <ERROR>",
            "1.branch(<~?timeout=5> => plus(1))              % <ERROR>",
            "1.partition(_ => plus(1))                       % 2",
    })
    public void testAQueryTimeoutIsRefused(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The rows are {@code code % what it answers}. A time with a unit is converted to milliseconds
     * ({@code second::1.0} is a thousand). The lhs is fed one obj at a time, each with the whole time, and with none,
     * at the head of a chain, the code runs from its own seed. An inner timeout that runs out is caught inside the outer
     * one, whose time it does not touch.
     */
    @ParameterizedTest
    @Timeout(30)
    @CsvSource(delimiter = '%', value = {
            "1.timeout(plus(1),second::1.0)                                    % 2",
            "timeout(start(5).plus(1),second::1.0)                             % 6",
            "1.timeout(plus(1).mult(3),millis::1000.0)                         % 6",
            "{1,2,3}.timeout(plus(1),second::1.0)                              % {2,3,4}",
            "1.timeout({0,3}plus(1),second::1.0)                               % {1,2,3,4}",
            "1.timeout({*}neg(),millis::100.0)                               % <ERROR>",
            "1.timeout({*}neg(),millis::100.0).catch(5)                      % 5",
            "1.timeout({*}neg(),millis::100.0).catch(5).plus(1)              % 6",
            "1.timeout(timeout({*}neg(),millis::100.0).catch(7),second::5.0) % 7",
            "1.timeout({*}neg(),millis::-1.0).catch(5)                       % 5",
    })
    public void testATimeoutAnswersInTimeOrFails(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The alarm's interrupt must not outlive the timeout: the thread that evaluated it, a pooled one most often, goes on
     * to evaluate the next program uninterrupted. An endless traversal ends after its time, and soon after.
     */
    @Test
    @Timeout(30)
    public void testATimeoutEndsOnTimeAndLeavesNoInterruptBehind() {
        final long start = System.nanoTime();
        final Obj cut = Machine.parse("1.timeout({*}neg(),millis::200.0)").apply(noobj());
        final long elapsed = (System.nanoTime() - start) / 1_000_000L;
        assertTrue(cut.isFail(), () -> "an endless traversal under a timeout answers a fail: " + cut);
        assertTrue(elapsed >= 200L && elapsed < 5_000L, () -> "it ends after its 200 ms, and soon after: " + elapsed + " ms");
        assertFalse(Thread.currentThread().isInterrupted(), "the alarm's interrupt must not outlive the timeout");
        checkCodeParseApply(LOG, "1.plus(1)", "2");
    }

    /**
     * EACH ALARM IS A METATRON THREAD, ended by the time the timeout answers: stopped when the code settled first, run out
     * when it did not. The rows are {@code code % answer % alarms}. A row runs on an evaluating thread of its own, so its
     * alarms are the threads whose source that thread is — one per lhs obj, one per timeout. A stopped alarm does not sit
     * out its time (30 s here) under the executor's run list.
     */
    @ParameterizedTest
    @Timeout(30)
    @CsvSource(delimiter = '%', value = {
            "1.timeout(plus(1),second::30.0)                                    % 2       % 1",
            "{1,2,3}.timeout(plus(1),second::30.0)                              % {2,3,4} % 3",
            "1.timeout({*}neg(),millis::200.0).catch(5)                       % 5       % 1",
            "1.timeout(timeout({*}neg(),millis::100.0).catch(7),second::30.0) % 7       % 2",
    })
    public void testEachAlarmIsAThreadThatHasEndedByTheAnswer(final String code, final String expected, final int alarms)
            throws Exception {
        final Set<fURI> listed = Set.copyOf(listedThreads(STOP));
        final VirtualThread evaluator = VirtualThread.virtual(instLambda(_ ->
                objs(Machine.parse(code).apply(noobj()).stream().toList())));
        final Obj answer = evaluator.applyAsync().get(20, TimeUnit.SECONDS);
        final Obj answers = Machine.parse(expected);
        checkEquality(LOG, answers.isCall() ? answers.apply() : answers, answer, true);
        final long deadline = System.currentTimeMillis() + 5_000;
        while (alarmsOf(evaluator, endedSince(listed)).size() < alarms
                && System.currentTimeMillis() < deadline)
            Thread.sleep(10);
        assertEquals(alarms, alarmsOf(evaluator, endedSince(listed)).size(),
                "each alarm is listed as ended, at once");
        assertEquals(List.of(), alarmsOf(evaluator, listedThreads(RUN)), "and none is still running");
    }

    /**
     * AN ALARM IS LISTED WHILE IT WAITS: a traversal that outlasts its time leaves its alarm under the executor's run list until
     * the alarm cuts it off, and the alarm is listed as ended once it has.
     */
    @Test
    @Timeout(30)
    public void testAnAlarmIsListedWhileItWaits() throws Exception {
        final VirtualThread evaluator = VirtualThread.virtual(instLambda(_ ->
                objs(Machine.parse("1.timeout({*}neg(),second::1.0).catch(5)").apply(noobj()).stream().toList())));
        final FutureObj<Obj> answer = evaluator.applyAsync();
        List<fURI> waiting = List.of();
        while (waiting.isEmpty() && !answer.isDone()) {
            waiting = alarmsOf(evaluator, listedThreads(RUN));
            Thread.sleep(5);
        }
        assertEquals(1, waiting.size(), "the alarm is listed while the traversal runs");
        checkEquality(LOG, jnt(5), answer.get(20, TimeUnit.SECONDS), true);
        assertTrue(awaitsStopped(waiting.getFirst(), 5_000),
                () -> "and listed as ended once it has cut the traversal off: " + listedThreads(STOP));
    }

    /**
     * A STOPPED ALARM RUNS THE TIME OUT AT ONCE: mtron's stop brings an alarm's deadline forward to now and never takes
     * it away, so the traversal it guards is cut off and its timeout answers then, though its time (30 s here) is far off. The
     * rows are {@code code % alarms % stopped % answer}: the code's alarms, listed in the order its timeouts start (the
     * outer first), and the one stopped. A stopped inner alarm's fail is caught inside the outer timeout; a stopped outer
     * alarm fails the outer timeout, saying it was stopped.
     */
    @ParameterizedTest
    @Timeout(30)
    @CsvSource(delimiter = '%', value = {
            "1.timeout({*}neg(),second::30.0).catch(5)                        % 1 % 0 % 5",
            "1.timeout({*}neg(),second::30.0)                                 % 1 % 0 % <ERROR>",
            "1.timeout(timeout({*}neg(),second::30.0).catch(7),second::30.0)  % 2 % 1 % 7",
            "1.timeout(timeout({*}neg(),second::30.0).catch(7),second::30.0)  % 2 % 0 % <ERROR>",
    })
    public void testAStoppedAlarmRunsTheTimeOutAtOnce(final String code, final int alarms, final int stopped,
                                                      final String expected) throws Exception {
        final VirtualThread evaluator = VirtualThread.virtual(instLambda(_ ->
                objs(Machine.parse(code).apply(noobj()).stream().toList())));
        final FutureObj<Obj> answer = evaluator.applyAsync();
        List<fURI> waiting = List.of();
        while (waiting.size() < alarms && !answer.isDone()) {
            waiting = alarmsOf(evaluator, listedThreads(RUN));
            Thread.sleep(5);
        }
        assertEquals(alarms, waiting.size(), "the alarms are listed while the traversal runs");
        instructThread(waiting.get(stopped), "stop");
        final Obj answered = answer.get(5, TimeUnit.SECONDS);
        if ("<ERROR>".equals(expected))
            assertTrue(answered.stream().anyMatch(o -> o.isFail() && o.asFail().message().contains("was stopped before")),
                    () -> "the stopped timeout fails, saying so: " + answered);
        else
            checkEquality(LOG, Machine.parse(expected), answered, true);
        assertTrue(awaitsStopped(waiting.get(stopped), 5_000),
                () -> "the stopped alarm is listed as ended: " + listedThreads(RUN));
    }

    /**
     * the threads listed as ended that {@code listed} did not hold: the executor keeps a bounded history, dropping its
     * eldest as threads end, so a position in its list bounds nothing and only the vids tell what is new
     */
    private static List<fURI> endedSince(final Set<fURI> listed) {
        return listedThreads(STOP).stream().filter(vid -> !listed.contains(vid)).toList();
    }

    /**
     * the listed threads an evaluating thread spawned: those whose source it is
     */
    private static List<fURI> alarmsOf(final AbstractThread evaluator, final List<fURI> threads) {
        return threads.stream()
                .filter(vid -> Machine.read(vid) instanceof AbstractThread thread
                        && thread.sourceVid().filter(evaluator.vid()::equals).isPresent())
                .toList();
    }
}
