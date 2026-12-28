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

package studio.phaseshift.metatron.isa.m.sys.ui.console;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The console-free executor: a line is submitted and run as one act, and every answer is received at the result ledger.
 * A value answers as itself, a code line as the started machine (whose own answer is received when it halts), and a
 * redirected line goes on to its target. The console's join, detach and display are not reachable from here.
 */
public class ExecutorTest extends AbstractMetatronTest {

    @BeforeAll
    public static void importSleep() {
        // sleep() is /m/sys's: a job still running when it is looked at
        InstSet.importInstSet(SYS_ISA_TID);
    }

    /**
     * Submit one line and answer its answer, joining a started machine.
     */
    private static Obj answerOf(final String line) {
        final Obj answer = new Executor().submit(line, uri_noobj());
        return answer instanceof Computer mach ? get(mach.future()) : answer;
    }

    /**
     * Join a started machine's future on the test thread.
     */
    private static Obj get(final FutureObj<Obj> future) {
        try {
            return future.get();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw MTronException.of("interrupted awaiting %s", future);
        } catch (final ExecutionException e) {
            throw MTronException.of(e);
        }
    }

    /**
     * The result ledger once it holds {@code count} answers: a started machine's is received when it halts, on a thread of
     * its own, so this waits for it (two seconds at most).
     */
    private static List<Rec> received(final Executor executor, final long count) {
        assertTrue(awaits(() -> executor.at(uri(RESULT)).asLst().count() >= count, 2000), "every answer is received at the history");
        return executor.at(uri(RESULT)).asLst().lstValue().stream().map(Obj::asRec).toList();
    }

    /**
     * The stream the history access point answers: every submit and answer, in seq order.
     */
    private static List<Rec> stream(final Executor executor) {
        return executor.at(uri(HISTORY)).asLst().lstValue().stream().map(Obj::asRec).toList();
    }

    @ParameterizedTest
    @CsvSource(value = {
            "7            % 7            % true",    // a bare value shows as itself, not consumed
            "{2}1         % {2}1         % true",    // its coefficient too
            "[a=>1]       % [a=>1]       % false",   // a rec an edit changes in place is never kept
            "7.mult(6)    % 42           % true",    // a code line runs on a started machine
            "lst(1, 2, 3) % lst(1, 2, 3) % true"     // a bare instruction runs as its one segment
    }, delimiter = '%')
    void aSubmittedLineAnswers(final String line, final String expected, final boolean kept) {
        // nothing compiled before this row is kept for its line: the compiler's version moves
        Machine.current().compiler().changed();
        checkEquality(this.LOG, answerOf(line), ObjmtronSerializer.parse(expected).apply(noobj()), true);
        // THE LINE IS HANDED TO THE COMPILER AS TEXT, as Machine.evaluate(String) hands it: a compile that holds nothing
        // an edit changes is kept for its text, so the same line again is the code it compiled to
        final ProcessCompiler process = Machine.current().compiler().process();
        final Code again = process.<Cache>atDirect(CACHE).get(line, Cache.Stamp.of(process));
        assertEquals(kept, null != again, line + " kept for its text");
    }

    @Test
    void aLineThatDoesNotParseAnswersItsFailAndRecordsIt() {
        final Executor executor = new Executor();
        final Obj answer = executor.submit("7.mult(", uri_noobj());
        assertTrue(answer.isUncaughtFail(), "the submitter is handed the parse fail as it came: " + answer);
        assertTrue(received(executor, 1).getFirst().at(uri(OBJ)).isCaughtFail(),
                   "the ledger holds it caught: an obj its readers can interact with, not a poisoning fail");
        assertEquals(1L, executor.at(uri(SUBMIT)).asLst().count(), "the line still stands on the history");
    }

    @ParameterizedTest
    @CsvSource(value = {"false", "true"}, delimiter = '%')
    void aLineThatThrowsRecordsItsFailUnderItsSubmit(final boolean overflow) {
        // the parse fail above is a value; a line that THROWS reaches submit's catch: its fail is received under the submit's
        // seq, and the next line's seq follows with no gap (console_history pages by position on that)
        final Executor executor = new Executor();
        executor.input = instLambda((lhs, inst) -> {
            if (overflow)
                throw new StackOverflowError();
            throw MTronException.of("the redirect target is down");
        });
        final Obj failure = executor.submit("7.mult(6)", uri_noobj());
        assertTrue(failure.isFail(), "a line that throws answers its fail");
        if (overflow)
            assertTrue(failure.toString().contains("stack overflow evaluating console input at "), failure::toString);
        executor.input = noobj();
        executor.submit("8", uri_noobj());
        final List<Rec> stream = stream(executor);
        assertEquals(List.of(0L, 1L, 2L, 3L), stream.stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(),
                     "the thrown line's fail took its place in the stream");
        checkEquality(this.LOG, stream.get(1).at(uri(SUBMIT)), jnt(0), true);
        assertTrue(stream.get(1).at(uri(OBJ)).isCaughtFail(), "the fail was received, caught, as the thrown line's answer");
        checkEquality(this.LOG, stream.get(3).at(uri(SUBMIT)), jnt(2), true);
        checkEquality(this.LOG, stream.get(3).at(uri(OBJ)), jnt(8), true);
    }

    @Test
    void aFailedJobsAnswerArrivesCaught() {
        // a job that fails as it runs answers its fail through its future; the watcher is received it caught
        final Executor executor = new Executor();
        final Obj answer = executor.submit("7.nosuchinst_zq()", uri_noobj());
        if (answer instanceof Computer job)
            assertTrue(get(job.future()).isFail(), "the job answers its fail");
        else
            assertTrue(answer.isUncaughtFail(), "a line that cannot start answers its fail as it came: " + answer);
        final Obj received = received(executor, 1).getFirst().at(uri(OBJ));
        assertTrue(received.isCaughtFail(), "the ledger holds the job's fail caught: " + received);
    }

    @Test
    void aRedirectedLineGoesOnToItsTarget() {
        final Executor executor = new Executor();
        executor.input = instLambda((lhs, inst) -> str("redirected"));
        checkEquality(this.LOG, executor.submit("7.mult(6)", uri_noobj()), str("redirected"), true);
        final Rec answer = received(executor, 1).getFirst();
        checkEquality(this.LOG, answer.at(uri(OBJ)), str("redirected"), true);
        assertTrue(answer.at(uri(MACHINE)).isNoObj(), "the target answered it: no machine was started");
    }

    @Test
    void aRedirectedValueConstructsItsLiterals() {
        // a bare value is answered here, not by the target, and constructs its literals as a statement does: a literal
        // its type refuses, inside a rec, is the line's fail, never the rec with the literal unconstructed in it
        Machine.evaluate("int::T[?>0]@exec_pos");
        final Executor executor = new Executor();
        executor.input = instLambda((lhs, inst) -> str("redirected"));
        final Obj answer = executor.submit("[a=>exec_pos::-1]", uri_noobj());
        assertTrue(answer.isFail(), "a refused literal is the line's fail: " + answer);
        assertTrue(answer.toString().contains("while constructing: exec_pos::-1"), answer::toString);
    }

    @Test
    void aJobsAnswerArrivesWhenItHaltsNeverTheMachine() {
        final Executor executor = new Executor();
        final Computer job = (Computer) executor.submit("1.sleep(millis::300.0).mult(42)", uri_noobj());
        assertSame(job, executor.running(job.vid()), "a running job is held live, by its vid");
        assertEquals(0L, executor.at(uri(RESULT)).asLst().count(), "a job still running has answered nothing");
        final Rec answer = received(executor, 1).getFirst();
        checkEquality(this.LOG, answer.at(uri(OBJ)), jnt(42), true);
        assertFalse(answer.at(uri(OBJ)) instanceof Computer, "the ledger holds the answer, never the machine");
        checkEquality(this.LOG, answer.at(uri(MACHINE)), uri(job.vid()), true);
        checkEquality(this.LOG, answer.at(uri(SUBMIT)), jnt(0), true);
        // the job is let go in the same act its answer is received: always running or answered, never neither
        assertTrue(executor.running(job.vid()).isNoObj(), "a halted job is let go once its answer was received");
    }

    @Test
    void anAnswerIsAwaitedUntilItArrivesAndNoLonger() throws InterruptedException {
        final Executor executor = new Executor();
        final Computer job = (Computer) executor.submit("1.sleep(millis::300.0).mult(42)", uri_noobj());
        assertTrue(executor.answered(job.vid(), 0).isEmpty(), "a job still running has been received no answer");
        // the arrival wakes the waiter: a 300 ms job awaited for up to 10 s answers in well under that
        final long asked = System.currentTimeMillis();
        checkEquality(this.LOG, executor.answered(job.vid(), 10_000).at(uri(OBJ)), jnt(42), true);
        assertTrue(System.currentTimeMillis() - asked < 5_000, "the waiter woke when the answer was received, not at its budget's end");
        assertEquals(1L, executor.at(uri(RESULT)).asLst().count(), "whoever is handed the answer finds it on the ledger too");
        assertTrue(executor.answered(f("~::proc/comp/987654321"), 50).isEmpty(), "a job this executor never ran never answers");
    }

    @Test
    void theLedgersAreOneStreamInTheOrderThingsHappened() {
        final Executor executor = new Executor();
        executor.submit("7", uri("/usr/marko"));                                                                // 0, answered at 1
        final Computer job = (Computer) executor.submit("1.sleep(millis::300.0)", uri("/usr/claude")); // 2
        executor.submit("8", uri("/usr/marko"));                                                                // 3, answered at 4
        received(executor, 3);                                                                                       // the job's: 5
        final List<Rec> stream = stream(executor);
        assertEquals(List.of(0L, 1L, 2L, 3L, 4L, 5L), stream.stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(),
                     "one count numbers every entry of both ledgers, each once");
        assertEquals(List.of("submit", "answer", "submit", "submit", "answer", "answer"),
                     stream.stream().map(entry -> entry.at(uri(CODE)).isNoObj() ? "answer" : "submit").toList(),
                     "a turn reads submit then answer, and the slow job's answer is received after the line that came after it");
        checkEquality(this.LOG, stream.get(4).at(uri(SUBMIT)), jnt(3), true);
        checkEquality(this.LOG, stream.get(5).at(uri(SUBMIT)), jnt(2), true);
        checkEquality(this.LOG, stream.get(5).at(uri(MACHINE)), uri(job.vid()), true);
        checkEquality(this.LOG, stream.get(5).at(uri(OBJ)), jnt(1), true);
        checkEquality(this.LOG, stream.get(2).at(uri(USER)), uri("/usr/claude"), true);
    }

    @Test
    void theAccessPointsAnswerTheLedgersAsTheyStand() {
        final Executor executor = new Executor();
        executor.submit("7", uri("/usr/marko"));
        final Obj submits = executor.at(uri(SUBMIT));
        final Obj answers = executor.at(uri(RESULT));
        executor.submit("8", uri_noobj());
        // each access point holds its own ledger's entries: the submit access point the lines, the result access point their answers
        final Rec submit = submits.asLst().lstValue().getFirst().asRec();
        checkEquality(this.LOG, submit.at(uri(CODE)), str("7"), true);
        checkEquality(this.LOG, submit.at(uri(USER)), uri("/usr/marko"), true);
        assertTrue(submit.at(uri(SUBMIT)).isNoObj(), "a submit names no submit");
        final Rec answer = answers.asLst().lstValue().getFirst().asRec();
        checkEquality(this.LOG, answer.at(uri(OBJ)), jnt(7), true);
        checkEquality(this.LOG, answer.at(uri(SUBMIT)), submit.at(uri(SEQ)), true);
        assertTrue(answer.at(uri(CODE)).isNoObj(), "an answer carries no code");
        // what a reader read stays what it read; a later read sees the later entries
        assertEquals(1L, submits.asLst().count(), "what a reader read of the submits stays what it read");
        assertEquals(1L, answers.asLst().count(), "what a reader read of the answers stays what it read");
        assertEquals(2L, executor.at(uri(SUBMIT)).asLst().count(), "a later read sees the later submit");
        assertEquals(2L, executor.at(uri(RESULT)).asLst().count(), "a later read sees the later answer");
        assertEquals(4L, executor.at(uri(HISTORY)).asLst().count(), "the history access point holds both ledgers");
        assertNotSame(executor.history, executor.at(uri(HISTORY)), "the access point answers a copy, never the ledger itself");
        assertNotSame(executor.chat, executor.at(uri(CHAT)), "the access point answers a copy, never the ledger itself");
    }

    @Test
    void twoSubmittersNeverCrossAnswers() throws InterruptedException {
        // the console and an agent submit at once, each line a value that answers as itself: each submitter must be
        // handed its own line's answer, and every answer must name the submit it answers
        final Executor executor = new Executor();
        final List<String> crossed = Collections.synchronizedList(new ArrayList<>());
        final List<Thread> submitters = new ArrayList<>();
        for (final long base : List.of(0L, 1000L))
            submitters.add(Thread.ofPlatform().start(() -> {
                for (long i = base; i < base + 200; i++) {
                    final Obj answer = executor.submit(Long.toString(i), uri(0L == base ? "/usr/marko" : "/usr/claude"));
                    if (!jnt(i).equals(answer))
                        crossed.add(i + " was answered " + answer);
                }
            }));
        for (final Thread submitter : submitters)
            submitter.join();
        assertEquals(List.of(), crossed, "no submitter is handed another's answer");
        // 800 entries outrun the history: it keeps the newest 100, every one numbered once by the one count
        final List<Rec> stream = stream(executor);
        assertEquals(LongStream.range(700, 800).boxed().toList(), stream.stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(),
                     "the newest 100 of the 800 entries, each once, in order");
        // an answer still held beside its submit names it; an answer whose submit was dropped still names its seq
        for (final Rec answer : stream.stream().filter(entry -> entry.has(uri(SUBMIT))).toList()) {
            assertTrue(answer.at(uri(SUBMIT)).intValue() < answer.at(uri(SEQ)).intValue(), "an answer comes after its submit");
            stream.stream().filter(candidate -> candidate.at(uri(SEQ)).equals(answer.at(uri(SUBMIT)))).findFirst()
                    .ifPresent(submit -> assertEquals(Long.parseLong(submit.<Obj>at(uri(CODE)).strValue()), answer.<Obj>at(uri(OBJ)).intValue(), "an answer names the submit it answers"));
        }
    }

    @Test
    void twoSubmittersNeverCrossJobs() throws InterruptedException {
        // the same race with started machines: each submitter is handed its own job, and each job's answer is received
        // beside its own machine (a sleep is a job: i.plus(0) compiles to start(i), a value, which starts none)
        final Executor executor = new Executor();
        final Map<fURI, Long> jobs = new ConcurrentHashMap<>();
        final List<String> crossed = Collections.synchronizedList(new ArrayList<>());
        final List<Thread> submitters = new ArrayList<>();
        for (final long base : List.of(0L, 1000L))
            submitters.add(Thread.ofPlatform().start(() -> {
                for (long i = base; i < base + 10; i++) {
                    final Obj answer = executor.submit(i + ".sleep(millis::1.0)", uri_noobj());
                    if (!(answer instanceof Computer job)) {
                        crossed.add(i + " started no job: " + answer);
                        continue;
                    }
                    jobs.put(job.vid(), i);
                    if (!jnt(i).equals(get(job.future())))
                        crossed.add(i + "'s job answered " + get(job.future()));
                }
            }));
        for (final Thread submitter : submitters)
            submitter.join();
        assertEquals(List.of(), crossed, "no submitter is handed another's job");
        for (final Rec answer : received(executor, 20))
            assertEquals(jnt(jobs.get(answer.at(uri(MACHINE)).uriValue())), answer.<Obj>at(uri(OBJ)),
                         "each job's answer is received beside its own machine");
    }

    @Test
    void theHistoryKeepsTheNewestHundredInOrder() throws InterruptedException {
        // 150 values: 300 entries (each submit and its answer), of which the newest 100 remain, the access points split from them
        final Executor executor = new Executor();
        for (long i = 0; i < 150; i++)
            executor.submit(Long.toString(i), uri_noobj());
        final List<Rec> stream = stream(executor);
        assertEquals(LongStream.range(200, 300).boxed().toList(), stream.stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(),
                     "the newest 100 entries remain, in the order they were posted");
        assertEquals(50L, executor.at(uri(SUBMIT)).asLst().count(), "the submit access point holds the submits that remain");
        assertEquals(50L, executor.at(uri(RESULT)).asLst().count(), "the result access point holds the answers that remain");
        checkEquality(this.LOG, stream.getLast().at(uri(OBJ)), jnt(149), true);
        assertTrue(executor.answered(f("~::proc/comp/987654321"), 0).isEmpty(), "nothing answers for a job it never ran");
    }

    @Test
    void anAnswerSaysWhoSubmittedItsLine() {
        // every entry of the stream names its user, so a reader can window by who took part (console_history's user)
        final Executor executor = new Executor(f("/usr/marko"), null);
        executor.submit("7", uri("/usr/claude"));
        executor.submit("8", uri_noobj());
        final List<Rec> stream = stream(executor);
        assertEquals(List.of(uri("/usr/claude"), uri("/usr/claude"), uri("/usr/marko"), uri("/usr/marko")),
                     stream.stream().map(entry -> entry.<Obj>at(uri(USER))).toList(),
                     "a submit and its answer name who submitted; no user is the console's own");
    }

    @Test
    void chatIsBesideTheWorkNeverInIt() {
        // talk takes its place in the one count but never in the history: the work reads without it, and it reads alone
        final Executor executor = new Executor(f("/usr/marko"), null);
        executor.submit("7", uri_noobj());                                    // 0, answered at 1
        final Rec said = executor.chat(uri("/usr/claude"), str("are you there?"));  // 2
        executor.chat(uri_noobj(), str("yes"));                                  // 3
        executor.submit("8", uri("/usr/claude"));                             // 4, answered at 5
        assertEquals(List.of(0L, 1L, 4L, 5L), stream(executor).stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(),
                     "the history holds the work only");
        final List<Rec> chat = executor.at(uri(CHAT)).asLst().lstValue().stream().map(Obj::asRec).toList();
        assertEquals(List.of(2L, 3L), chat.stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(), "the chat holds the talk only");
        checkEquality(this.LOG, said.at(uri(TEXT)), str("are you there?"), true);
        checkEquality(this.LOG, chat.get(1).at(uri(USER)), uri("/usr/marko"), true);
        assertTrue(chat.get(0).at(uri(CODE)).isNoObj(), "a chat line is never run: it carries no code");
    }

    @Test
    void aRedirectThatHangsHoldsUpNoOtherSubmitter() throws InterruptedException {
        // a redirect to a remote peer is a round trip: while it hangs, another submitter's line, a chat line, and the
        // access points still answer (the executor's lock covers the funnel only, never a compile or a redirect)
        final Executor executor = new Executor();
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        executor.input = instLambda((lhs, inst) -> {
            try {
                release.await();
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return str("redirected");
        });
        final Thread hung = Thread.ofPlatform().start(() -> executor.submit("7.mult(6)", uri("/usr/marko")));
        try {
            assertTrue(awaits(() -> executor.at(uri(SUBMIT)).asLst().count() == 1, 2000), "the hung line was submitted");
            final long asked = System.currentTimeMillis();
            checkEquality(this.LOG, executor.submit("8", uri("/usr/claude")), jnt(8), true);
            executor.chat(uri("/usr/claude"), str("still here"));
            assertEquals(1L, executor.at(uri(CHAT)).asLst().count(), "the chat answered");
            assertTrue(System.currentTimeMillis() - asked < 1000, "nothing waited on the hung redirect");
        } finally {
            release.countDown();
            hung.join();
        }
        final List<Rec> answers = received(executor, 2);
        checkEquality(this.LOG, answers.getLast().at(uri(OBJ)), str("redirected"), true);
        checkEquality(this.LOG, answers.getLast().at(uri(SUBMIT)), jnt(0), true);
    }

    @Test
    void aWaiterWakesWhenTheStreamMovesAndNoLater() throws InterruptedException {
        final Executor executor = new Executor();
        executor.submit("7", uri_noobj());                                    // 0, 1
        assertEquals(2L, executor.await(1, 10_000), "an entry already at the seq answers at once");
        final long asked = System.currentTimeMillis();
        assertEquals(2L, executor.await(2, 100), "nothing posted: the waiter gives up at its budget");
        assertTrue(System.currentTimeMillis() - asked >= 90, "and waited it out");
        final Thread poster = Thread.ofPlatform().start(() -> {
            try {
                Thread.sleep(200);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            executor.chat(uri("/usr/claude"), str("ping"));
        });
        final long waited = System.currentTimeMillis();
        assertEquals(3L, executor.await(2, 10_000), "a post wakes the waiter");
        assertTrue(System.currentTimeMillis() - waited < 5_000, "the waiter woke at the post, not at its budget's end");
        poster.join();
    }

    @ParameterizedTest
    @CsvSource(value = {
            "submit  % false",   // off until the console turns it on (:collab on)
            "status  % true",
            "halt    % false",   // an agent that halts can stop the person's own job
            "history % true",
            "chat    % true",
            "unknown % false"    // a tool the rec says nothing of is refused
    }, delimiter = '%')
    void anAgentIsAllowedWhatTheExecutorsRecSays(final String tool, final boolean allowed) {
        final Executor executor = new Executor();
        assertEquals(allowed, executor.allows(tool), tool + " by default");
        assertEquals(!allowed, executor.allow(tool, !allowed).allows(tool), tool + " once flipped");
    }

    @Test
    void theAllowancesAreTheExecutorsRec() {
        // the rec is the state: what :collab sets, a read of the executor shows, and a write to the rec sets
        final Executor executor = new Executor();
        executor.allow(HALT, true);
        checkEquality(this.LOG, executor.at(uri(ALLOW)).asRec().at(uri(HALT)), bool(true), true);
        executor.at(uri(ALLOW)).asRec().at(uri(HISTORY), bool(false), MUTABLE);
        assertFalse(executor.allows(HISTORY), "a write to the rec refuses the tool");
        checkEquality(this.LOG, executor.at(uri(OUT)), uri(CONSOLE), true);
    }

    @Test
    void anAllowRecWrittenAwayIsMadeAgainNeverTheEmptyRec() {
        // allow() writes; the empty rec answers reads only. Written through, it would turn every empty rec in the VM
        // into [halt=>true]
        final Executor executor = new Executor();
        executor.recValue().remove(uri(ALLOW));
        assertFalse(executor.allows(HALT), "no allow rec allows nothing");
        executor.allow(HALT, true);
        assertTrue(executor.allows(HALT), "the allow rec is made again");
        checkEquality(this.LOG, rec0().at(uri(HALT)), noobj(), true);
        assertTrue(rec0().isEmpty(), "the empty rec stays empty");
    }

    @Test
    void theEntriesAreBothLedgersInSeqOrder() {
        final Executor executor = new Executor();
        executor.chat(uri("/usr/claude"), str("first"));        // 0
        executor.submit("7", uri_noobj());                   // 1, 2
        executor.chat(uri("/usr/claude"), str("last"));         // 3
        assertEquals(List.of(0L, 1L, 2L, 3L), executor.entries().stream().map(entry -> entry.at(uri(SEQ)).intValue()).toList(),
                     "the chat and the history, merged on the one count");
    }

    @Test
    void theLevelIsTheSubmittingThreadsOwn() throws InterruptedException {
        // a submit that needs dynamic resolution runs at WARN; another thread's plain submit between it and its read of
        // the level must not reset it (the console and an agent submit at once)
        assumeFalse(Typer.Helper.codeResolve(), "with code resolution asserted the line fails instead of warning");
        final Executor executor = new Executor();
        final java.util.concurrent.CountDownLatch warned = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch passed = new java.util.concurrent.CountDownLatch(1);
        final List<String> levels = Collections.synchronizedList(new ArrayList<>());
        final Thread agent = Thread.ofPlatform().start(() -> {
            final Obj answer = executor.submit("7.nosuchinst_zq()", uri("/usr/claude"));
            levels.add((answer instanceof Computer ? "started " : "refused ") + executor.state());
            warned.countDown();
            try {
                passed.await();
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            levels.add(executor.state().toString());
        });
        warned.await();
        executor.submit("8", uri_noobj());
        levels.add(executor.state().toString());
        passed.countDown();
        agent.join();
        assertEquals(List.of("started WARN", "INFO", "WARN"), levels,
                     "each thread reads the level of its own submit, whatever the other submitted between");
    }
}
