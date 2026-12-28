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

package studio.phaseshift.metatron.isa.m.web.type;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mTool;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.AGENT;
import static studio.phaseshift.metatron.Tokens.CHAT;
import static studio.phaseshift.metatron.Tokens.HALT;
import static studio.phaseshift.metatron.Tokens.TEXT;
import static studio.phaseshift.metatron.Tokens.TIMEOUT;
import static studio.phaseshift.metatron.Tokens.CODE;
import static studio.phaseshift.metatron.Tokens.CONSOLE;
import static studio.phaseshift.metatron.Tokens.HISTORY;
import static studio.phaseshift.metatron.Tokens.MACHINE;
import static studio.phaseshift.metatron.Tokens.MAX;
import static studio.phaseshift.metatron.Tokens.NEXT;
import static studio.phaseshift.metatron.Tokens.OUT;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.Tokens.RESULT;
import static studio.phaseshift.metatron.Tokens.RUN;
import static studio.phaseshift.metatron.Tokens.SEQ;
import static studio.phaseshift.metatron.Tokens.STATE;
import static studio.phaseshift.metatron.Tokens.STD_OUT;
import static studio.phaseshift.metatron.Tokens.STOP;
import static studio.phaseshift.metatron.Tokens.SUBMIT;
import static studio.phaseshift.metatron.Tokens.TIME;
import static studio.phaseshift.metatron.Tokens.TOOL;
import static studio.phaseshift.metatron.Tokens.USER;
import static studio.phaseshift.metatron.Tokens.WIDGET;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * The shared-console tools drive the console's own {@code Executor}, so an
 * agent submits, polls and reads the same stream the console shows.  These
 * tests exercise the direct tool-call path (the same schema-aware apply the
 * LC4j agent and the MCP server share) against a live console.
 */
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class mcpMetatronBuilderConsoleTest extends AbstractMetatronTest {

    private static int VID_COUNTER = 0;

    /** the tools render through a mime; application/json answers the raw rec, so every direct call asks for it */
    private static final Obj JSON_MIME = uri(MIME.MIMEType.APPLICATION_JSON.value);

    private Console console;
    private Inst submitInst;
    private Inst statusInst;
    private Inst haltInst;
    private Inst historyInst;
    private Inst chatInst;

    @BeforeAll
    public void buildTools() {
        InstSet.importInstSet(WEB_ISA_TID);
        // sleep() is /m/sys's: a job still running when it is looked at
        InstSet.importInstSet(SYS_ISA_TID);
        final Map<Obj, Obj> jvm = mcpMetatronBuilder.build(new LinkedHashMap<>(), f("/test/mtool/console"));
        final Rec tools = jvm.get(uri(TOOL)).asRec();
        this.submitInst = this.tool(tools, "console_submit");
        this.statusInst = this.tool(tools, "console_job_status");
        this.haltInst = this.tool(tools, "console_halt");
        this.historyInst = this.tool(tools, "console_history");
        this.chatInst = this.tool(tools, "console_chat");
    }

    private Inst tool(final Rec tools, final String name) {
        return tools.at(uri(mTool.toolName(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.extend(name)))).asInst();
    }

    @BeforeEach
    public void freshConsole() {
        this.console = new Console(rec(), f("/sys/console_mcp_test_" + (VID_COUNTER++)));
        // submitting defaults off; the shared-console tools need it on (:collab on)
        this.console.executor().allow(SUBMIT, true);
        // shown nowhere: the test JVM's stdout is the test harness's own channel (ConsoleTest covers the showing)
        this.console.executor().recValue().remove(uri(OUT));
    }

    @AfterEach
    public void closeConsole() {
        closeConsole(this.console);
    }

    /**
     * Call a tool as the MCP server does, with its args as key/value pairs, asking for the raw rec (application/json).
     */
    private static Obj call(final Inst tool, final Obj... kvs) {
        final Map<Obj, Obj> args = new LinkedHashMap<>();
        for (int i = 0; i < kvs.length; i = i + 2)
            args.put(kvs[i], kvs[i + 1]);
        args.put(uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME);
        return mTool.applyArguments(tool, rec(args));
    }

    /**
     * The history once it holds {@code count} events: a job's answer is received when it halts, on a thread of its own.
     */
    private Lst historyOf(final long count) {
        assertTrue(awaits(() -> call(this.historyInst).asRec().at(uri(HISTORY)).asLst().count() >= count, 2000),
                "every submit and every answer reads in the history");
        return call(this.historyInst).asRec().at(uri(HISTORY)).asLst();
    }

    /**
     * Poll a job's status while it says run (a few seconds at most), and answer the first status that does not.
     */
    private Obj statusOnceHalted(final fURI machine, final long millis) {
        awaits(() -> {
            final Obj status = call(this.statusInst, uri(MACHINE), uri(machine));
            return status.isFail() || !uri(RUN).equals(status.asRec().at(uri(STATE)));
        }, millis);
        return call(this.statusInst, uri(MACHINE), uri(machine));
    }

    @Test
    public void aQuickJobAnswersAtSubmitAndTheHistoryReadsTheStream() {
        // the tool call's stdout, bound as mcpServer binds it around a tools/call
        final mSystem.Capture printed = new mSystem.Capture();
        final Obj submitObj = printed.call(() -> call(this.submitInst, uri(CODE), str("7.print(+1).mult(6)")));
        assertFalse(submitObj.isFail(), "submit should not fail: " + submitObj);
        final Rec submit = submitObj.asRec();
        checkEquality(this.LOG, submit.at(uri(STATE)), uri(STOP), true);
        checkEquality(this.LOG, submit.at(uri(RESULT)), jnt(42), true);
        final Obj machine = submit.at(uri(MACHINE));
        // the history reads as the console's stream: the agent's submit, then its answer naming that submit and machine
        final Lst history = this.historyOf(2);
        final Rec submitEvent = history.at(0).asRec();
        final Rec answerEvent = history.at(1).asRec();
        checkEquality(this.LOG, submitEvent.at(uri(USER)), uri(AGENT), true);
        assertFalse(submitEvent.at(uri(CODE)).isNoObj(), "the submit event carries the code");
        checkEquality(this.LOG, answerEvent.at(uri(OBJ)), jnt(42), true);
        checkEquality(this.LOG, answerEvent.at(uri(SUBMIT)), submitEvent.at(uri(SEQ)), true);
        checkEquality(this.LOG, answerEvent.at(uri(MACHINE)), machine, true);
        // WHAT THE JOB PRINTED comes back with its answer: on the tool call's stdout, which mcpServer leads the answer
        // with, and on the stream as the answer's std:out
        assertEquals("8", printed.text(), "the job's print leads the agent's answer");
        checkEquality(this.LOG, answerEvent.at(uri(STD_OUT)), str("8"), true);
        // A REDIRECTED LINE IS ANSWERED AT ONCE: what its destination prints here leads the agent's answer too
        this.console.executor().input = instLambda(lhs -> {
            mSystem.out().print("redirected");
            return jnt(5);
        });
        try {
            final mSystem.Capture redirected = new mSystem.Capture();
            final Rec answer = redirected.call(() -> call(this.submitInst, uri(CODE), str("1.plus(1)"))).asRec();
            checkEquality(this.LOG, answer.at(uri(RESULT)), jnt(5), true);
            assertEquals("redirected", redirected.text(), "a redirected line's print leads the agent's answer");
        } finally {
            this.console.executor().input = noobj();
        }
    }

    @Test
    public void aSlowJobHandsBackItsTicketThenItsAnswer() {
        // the submit waits 5 s for an answer (SUBMIT_WAIT), and this job takes 7: its machine comes back instead, the ticket to poll
        final Rec ticket = call(this.submitInst, uri(CODE), str("1.print(\"tick\").sleep(millis::7000.0)")).asRec();
        checkEquality(this.LOG, ticket.at(uri(STATE)), uri(RUN), true);
        final fURI machine = ticket.at(uri(MACHINE)).uriValue();
        // a running job's status leads with what it has printed so far
        final mSystem.Capture soFar = new mSystem.Capture();
        final Rec running = soFar.call(() -> call(this.statusInst, uri(MACHINE), uri(machine))).asRec();
        checkEquality(this.LOG, running.at(uri(STATE)), uri(RUN), true);
        assertFalse(running.at(uri(TIME)).isNoObj(), "a running job says when it started");
        assertEquals("tick", soFar.text(), "a running job's status leads with what it has printed so far");
        // once it halted, its status answers as a submit that waited would have: the answer, led by what it printed
        final Rec done = this.statusOnceHalted(machine, 3000).asRec();
        checkEquality(this.LOG, done.at(uri(STATE)), uri(STOP), true);
        checkEquality(this.LOG, done.at(uri(RESULT)), jnt(1), true);
        final mSystem.Capture received = new mSystem.Capture();
        received.run(() -> call(this.statusInst, uri(MACHINE), uri(machine)));
        assertEquals("tick", received.text(), "a halted job's status leads with what it printed");
    }

    /**
     * A JOB'S PRINTS SHOW WHERE ITS ANSWERS SHOW (the :collab display rule): the console's own job prints on the
     * terminal as a print always did, and a shared one there only while {@code :collab out} is {@code console}, asked as
     * it prints. The terminal is a pane here, the console's target, which is where an uncaptured print goes.
     */
    @Test
    public void aJobsPrintsShowWhereItsAnswersShow() {
        final List<String> shown = new java.util.concurrent.CopyOnWriteArrayList<>();
        GraphittyLogger.registerAppendPaneWriter((id, msg) -> shown.add(Graphitty.strip(msg)));
        GraphittyLogger.setDefaultTargetPane(7);
        try {
            this.console.executor().submit("print('mine')", uri_noobj());   // the person, at the prompt
            this.console.executor().recValue().put(uri(OUT), uri(CONSOLE));
            call(this.submitInst, uri(CODE), str("print('shared')"));
            this.console.executor().recValue().put(uri(OUT), uri(WIDGET));
            call(this.submitInst, uri(CODE), str("print('unshown')"));
            this.historyOf(6);
            assertTrue(awaits(() -> shown.contains("mine") && shown.contains("shared"), 2000),
                       "the console's own job and a shared one while out is console print on the terminal: " + shown);
            assertFalse(shown.contains("unshown"), "a shared job prints nowhere on the console while out is widget: " + shown);
        } finally {
            GraphittyLogger.setDefaultTargetPane(-1);
            GraphittyLogger.registerAppendPaneWriter((id, msg) -> {});
        }
    }

    @Test
    public void haltStopsTheLiveJob() {
        this.console.executor().allow(HALT, true);
        final long started = System.currentTimeMillis();
        final Rec ticket = call(this.submitInst, uri(CODE), str("1.sleep(millis::30000.0)")).asRec();
        checkEquality(this.LOG, ticket.at(uri(STATE)), uri(RUN), true);
        final fURI machine = ticket.at(uri(MACHINE)).uriValue();
        final Rec halt = call(this.haltInst, uri(MACHINE), uri(machine)).asRec();
        checkEquality(this.LOG, halt.at(uri(STATE)), uri(STOP), true);
        // the live job stopped, not the copy the processor files at its address: a 30 s sleep did not run out
        assertTrue(awaitsStopped(machine, 2000), "the halted job should settle");
        final Obj status = this.statusOnceHalted(machine, 2000);
        assertTrue(status.isFail() || uri(STOP).equals(status.asRec().at(uri(STATE))), "a halted job no longer runs: " + status);
        assertTrue(System.currentTimeMillis() - started < 10_000, "the halt cut the sleep short");
        assertTrue(call(this.haltInst, uri(MACHINE), uri(machine)).isFail(), "a halted job has nothing left to halt");
    }

    @Test
    public void aFailedJobAnswersItsFail() {
        assertTrue(call(this.submitInst, uri(CODE), str("7.nosuchinst_zq()")).isFail(), "a job that fails answers its fail");
        assertTrue(call(this.submitInst, uri(CODE), str("7.mult(")).isFail(), "a line that does not parse answers its parse fail");
        // both still stand in the stream, each with the answer that says what went wrong
        final Lst history = this.historyOf(4);
        assertTrue(history.at(1).asRec().at(uri(OBJ)).isCaughtFail(), "the failed job's answer is its fail, caught");
        assertTrue(history.at(3).asRec().at(uri(OBJ)).isCaughtFail(), "the unparsed line's answer is its parse fail, caught");
    }

    @Test
    public void aFatAnswerArrivesAsAClippedPreview() {
        // a bare value is shown, not run: a fat str is received as-is, but the stream keeps a bounded preview, never the obj
        this.console.executor().submit("'" + "x".repeat(10_000) + "'", uri_noobj());
        final Lst history = this.historyOf(2);
        final Obj obj = history.at(1).asRec().at(uri(OBJ));
        assertTrue(obj.isStr(), "a fat answer is received as a clipped preview, not the obj: " + obj.tid());
        assertTrue(obj.strValue().length() < 10_000, "the preview is bounded");
        assertTrue(obj.strValue().contains("clipped"), "and says what was held back: " + obj.strValue());
    }

    @Test
    public void aFatAnswerReadsWholeThroughTheDefaultMimeAndClippedThroughTheConsoleMarkup() {
        // the default (application/x-mtron) render is the whole answer; the console's markup (application/x-mtron-ui)
        // is asked for when a bounded string is wanted
        final Map<Obj, Obj> args = new LinkedHashMap<>();
        args.put(uri(CODE), str("\"" + "y".repeat(30_000) + "\""));
        final Obj whole = mTool.applyArguments(this.submitInst, rec(args));
        assertTrue(whole.isStr(), "the default mime renders a str: " + whole.tid());
        assertTrue(whole.strValue().contains("y".repeat(30_000)), "and the answer is whole: " + whole.strValue().length());
        args.put(uri(mcpMetatronBuilder.MIME_ARG), uri(MIME.MIMEType.APPLICATION_MTRON_UI.value));
        final Obj clipped = mTool.applyArguments(this.submitInst, rec(args));
        assertTrue(clipped.isStr(), "the console's markup renders a str: " + clipped.tid());
        assertTrue(clipped.strValue().length() < 10_000, "and the answer is bounded: " + clipped.strValue().length());
    }

    @Test
    public void theConsoleArgNamesWhoseJobsStatusAndHaltReach() {
        // the console built before this test is not the live one any more: a second console is. A job submitted to the
        // first is reached by naming its console, and the live console, which never ran it, answers no job
        final Console older = this.console;
        final Console live = new Console(rec(), f("/sys/console_mcp_test_live_" + (VID_COUNTER++)));
        live.executor().allow(SUBMIT, true).allow(HALT, true);
        live.executor().recValue().remove(uri(OUT));
        older.executor().allow(HALT, true);
        try {
            final Obj first = uri(older.vid());
            final Rec ticket = call(this.submitInst, uri(CODE), str("1.sleep(millis::30000.0)"), uri(CONSOLE), first).asRec();
            checkEquality(this.LOG, ticket.at(uri(STATE)), uri(RUN), true);
            final Obj machine = ticket.at(uri(MACHINE));
            assertTrue(call(this.statusInst, uri(MACHINE), machine).isFail(), "the live console never ran it");
            checkEquality(this.LOG, call(this.statusInst, uri(MACHINE), machine, uri(CONSOLE), first).asRec().at(uri(STATE)), uri(RUN), true);
            assertTrue(call(this.haltInst, uri(MACHINE), machine).isFail(), "nor can the live console halt it");
            checkEquality(this.LOG, call(this.haltInst, uri(MACHINE), machine, uri(CONSOLE), first).asRec().at(uri(STATE)), uri(STOP), true);
        } finally {
            // the consoles share one terminal and only the live one gives it back, so the older closes first, while the
            // terminal stands, and the live one is left to @AfterEach
            closeConsole(older);
            this.console = live;
        }
    }

    @Test
    public void theVMsExecutorAnswersWhenTheNamedConsoleFilesNone() {
        // a named console that files no executor — a headless VM, or a view that has closed — falls through to the
        // machine's own at ~/sys/executor, so the tools read the VM's stream instead of refusing to share one
        final Obj history = call(this.historyInst, uri(CONSOLE), uri("/sys/no_such_console"));
        assertFalse(history.isFail(), "the VM's executor answers: " + history);
        assertFalse(history.asRec().at(uri(HISTORY)).isNoObj(), "and answers its history access point");
    }

    @Test
    public void aJobThisConsoleNeverRanIsNoJob() {
        final Obj never = uri("~::proc/comp/987654321");
        assertTrue(call(this.statusInst, uri(MACHINE), never).isFail(), "no status for a job this console never ran");
        assertTrue(call(this.haltInst, uri(MACHINE), never).isFail(), "no halt for a job this console never ran");
    }

    @Test
    public void historyHonoursTheSeqCursor() {
        // two submissions: four events, each answer right after its submit
        call(this.submitInst, uri(CODE), str("1.plus(2)"));
        call(this.submitInst, uri(CODE), str("3.plus(4)"));
        this.historyOf(4);

        final Rec first = call(this.historyInst, uri(SEQ), jnt(0), uri(MAX), jnt(2)).asRec();
        assertEquals(2L, first.at(uri(HISTORY)).asLst().count(), "max=>2 clips the first page");
        checkEquality(this.LOG, first.at(uri(NEXT)), jnt(2), true);
        checkEquality(this.LOG, first.at(uri(HISTORY)).asLst().at(1).asRec().at(uri(OBJ)), jnt(3), true);

        final Rec rest = call(this.historyInst, uri(SEQ), jnt(2)).asRec();
        assertEquals(2L, rest.at(uri(HISTORY)).asLst().count(), "the second page holds the remaining events");
        checkEquality(this.LOG, rest.at(uri(NEXT)), jnt(4), true);
        final Lst page = rest.at(uri(HISTORY)).asLst();
        checkEquality(this.LOG, page.at(1).asRec().at(uri(SUBMIT)), page.at(0).asRec().at(uri(SEQ)), true);
        checkEquality(this.LOG, page.at(1).asRec().at(uri(OBJ)), jnt(7), true);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "console_submit     % code",
            "console_job_status % machine",
            "console_halt       % machine",
            "console_history    % ",
            "console_chat       % "
    }, delimiter = '%')
    void aConsoleToolRequiresOnlyItsRequiredArgs(final String tool, final String required) {
        // the tools declare their optional args on the KEY (uri(USER).maybe()); the schema an MCP client reads must not
        // ask for them, or a client fills them with "" (console: "" named no console at all)
        final Inst inst = switch (tool) {
            case "console_submit" -> this.submitInst;
            case "console_job_status" -> this.statusInst;
            case "console_halt" -> this.haltInst;
            case "console_chat" -> this.chatInst;
            default -> this.historyInst;
        };
        assertEquals(null == required ? List.of() : List.of(required),
                mTool.mtronInstToolSpecification(mTool.mtronInstToDocs(inst)).get0().parameters().required());
    }

    @Test
    public void historyWithoutASeqIsTheNewestWindow() {
        // three submissions: six events; a window without a seq is the newest max, and next reads on after it
        call(this.submitInst, uri(CODE), str("1.plus(1)"));
        call(this.submitInst, uri(CODE), str("2.plus(2)"));
        call(this.submitInst, uri(CODE), str("3.plus(3)"));
        this.historyOf(6);
        final Rec newest = call(this.historyInst, uri(MAX), jnt(2)).asRec();
        final Lst window = newest.at(uri(HISTORY)).asLst();
        assertEquals(List.of(4L, 5L), window.lstValue().stream().map(entry -> entry.asRec().at(uri(SEQ)).intValue()).toList(),
                "the newest two events");
        checkEquality(this.LOG, window.at(1).asRec().at(uri(OBJ)), jnt(6), true);
        checkEquality(this.LOG, newest.at(uri(NEXT)), jnt(6), true);
        // a cursor past the end reads nothing, and hands the same cursor back
        final Rec past = call(this.historyInst, uri(SEQ), jnt(6)).asRec();
        assertEquals(0L, past.at(uri(HISTORY)).asLst().count(), "nothing at or past the end");
        checkEquality(this.LOG, past.at(uri(NEXT)), jnt(6), true);
    }

    @Test
    public void historyWindowsByUser() {
        // the person's line and the agent's share the stream; a user window reads one of them
        this.console.executor().submit("5.mult(5)", uri_noobj());   // the person, at the prompt
        call(this.submitInst, uri(CODE), str("6.mult(6)"));
        this.historyOf(4);
        final Lst agents = call(this.historyInst, uri(USER), uri(AGENT)).asRec().at(uri(HISTORY)).asLst();
        assertEquals(2L, agents.count(), "the agent's submit and its answer");
        assertTrue(agents.lstValue().stream().allMatch(entry -> uri(AGENT).equals(entry.asRec().at(uri(USER)))), "and nothing else");
        checkEquality(this.LOG, agents.at(1).asRec().at(uri(OBJ)), jnt(36), true);
    }

    @Test
    public void historyWaitsForTheStreamToMove() throws InterruptedException {
        // a long poll: a window from the next seq waits for the line someone else submits, and answers when it is received
        final Thread person = Thread.ofPlatform().start(() -> {
            try {
                Thread.sleep(300);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            this.console.executor().submit("8", uri_noobj());
        });
        final long asked = System.currentTimeMillis();
        final Rec moved = call(this.historyInst, uri(SEQ), jnt(0), uri(TIMEOUT), jnt(10_000)).asRec();
        person.join();
        assertTrue(System.currentTimeMillis() - asked < 5_000, "the window answered when the stream moved, not at its timeout");
        assertTrue(moved.at(uri(HISTORY)).asLst().count() >= 1, "and holds the person's line: " + moved);
        assertFalse(moved.at(uri(HISTORY)).asLst().at(0).asRec().at(uri(CODE)).isNoObj(), "the first event is the submit");
    }

    @Test
    public void chatSaysAndReadsBesideTheWork() {
        final Rec said = call(this.chatInst, uri(TEXT), str("are you there?")).asRec();
        final Lst chat = said.at(uri(CHAT)).asLst();
        assertEquals(1L, chat.count(), "the line said is read back");
        checkEquality(this.LOG, chat.at(0).asRec().at(uri(TEXT)), str("are you there?"), true);
        checkEquality(this.LOG, chat.at(0).asRec().at(uri(USER)), uri(AGENT), true);
        // the person answers at the prompt (:collab> yes); the agent reads on from its cursor
        this.console.executor().chat(uri_noobj(), str("yes"));
        final Rec answer = call(this.chatInst, uri(SEQ), said.at(uri(NEXT))).asRec();
        assertEquals(1L, answer.at(uri(CHAT)).asLst().count(), "only what was said after the cursor");
        checkEquality(this.LOG, answer.at(uri(CHAT)).asLst().at(0).asRec().at(uri(TEXT)), str("yes"), true);
        assertEquals(0L, call(this.historyInst).asRec().at(uri(HISTORY)).asLst().count(), "talk never enters the history");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "console_halt    % halt",      // off by default: an agent that halts can stop the person's own job
            "console_history % -history",
            "console_chat    % -chat",
            "console_submit  % off"
    }, delimiter = '%')
    void aToolTheConsoleDoesNotAllowIsRefused(final String tool, final String collab) {
        final Inst inst = switch (tool) {
            case "console_halt" -> this.haltInst;
            case "console_chat" -> this.chatInst;
            case "console_submit" -> this.submitInst;
            default -> this.historyInst;
        };
        if (!"halt".equals(collab)) {
            new studio.phaseshift.metatron.isa.m.sys.ui.console.CommandPalette(this.console).attach(rec());
            this.console.at("menu/collab").apply(str(collab));
        }
        final Obj refused = call(inst, uri(CODE), str("7"), uri(MACHINE), uri("~::proc/comp/987654321"));
        assertTrue(refused.isFail(), tool + " is refused: " + refused);
        assertTrue(refused.toString().contains("does not allow"), "and says why: " + refused);
    }

    @Test
    public void aLongPollWokenByWhatItDoesNotShowMovesPastIt() {
        // the person's line moves the history (seq 0 and 1). A chat window from 0 shows none of it and hands back a
        // cursor past it, so the next long poll waits for news instead of waking on the same entries again
        this.console.executor().submit("1.plus(1)", uri_noobj());
        this.historyOf(2);
        final Rec quiet = call(this.chatInst, uri(SEQ), jnt(0)).asRec();
        assertEquals(0L, quiet.at(uri(CHAT)).asLst().count(), "nothing was said");
        checkEquality(this.LOG, quiet.at(uri(NEXT)), jnt(2), true);
        final long asked = System.currentTimeMillis();
        final Rec waited = call(this.chatInst, uri(SEQ), quiet.at(uri(NEXT)), uri(TIMEOUT), jnt(300)).asRec();
        assertTrue(System.currentTimeMillis() - asked >= 250, "the poll from the new cursor waited out its timeout");
        checkEquality(this.LOG, waited.at(uri(NEXT)), jnt(2), true);
        // the same for a history window of a user who took no part
        final Rec agents = call(this.historyInst, uri(SEQ), jnt(0), uri(USER), uri(AGENT)).asRec();
        assertEquals(0L, agents.at(uri(HISTORY)).asLst().count(), "the agent submitted nothing");
        checkEquality(this.LOG, agents.at(uri(NEXT)), jnt(2), true);
    }
}
