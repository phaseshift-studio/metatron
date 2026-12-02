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
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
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
import static studio.phaseshift.metatron.Tokens.CODE;
import static studio.phaseshift.metatron.Tokens.CONSOLE;
import static studio.phaseshift.metatron.Tokens.HISTORY;
import static studio.phaseshift.metatron.Tokens.MACHINE;
import static studio.phaseshift.metatron.Tokens.MAX;
import static studio.phaseshift.metatron.Tokens.NEXT;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.Tokens.RESULT;
import static studio.phaseshift.metatron.Tokens.RUN;
import static studio.phaseshift.metatron.Tokens.SEQ;
import static studio.phaseshift.metatron.Tokens.STATE;
import static studio.phaseshift.metatron.Tokens.STOP;
import static studio.phaseshift.metatron.Tokens.SUBMIT;
import static studio.phaseshift.metatron.Tokens.TIME;
import static studio.phaseshift.metatron.Tokens.TOOL;
import static studio.phaseshift.metatron.Tokens.USER;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_ISA_TID;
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
    }

    private Inst tool(final Rec tools, final String name) {
        return tools.at(uri(mTool.toolName(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.extend(name)))).asInst();
    }

    @BeforeEach
    public void freshConsole() {
        this.console = new Console(rec(), f("/sys/console_mcp_test_" + (VID_COUNTER++)));
        // collab defaults off; the shared-console tools need it on to submit
        this.console.executor().collab(true);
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
     * The history once it holds {@code count} events: a job's answer lands when it halts, on a thread of its own.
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
        final Obj submitObj = call(this.submitInst, uri(CODE), str("7.mult(6)"));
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
    }

    @Test
    public void aSlowJobHandsBackItsTicketThenItsAnswer() {
        // the submit waits 3 s for an answer, and this job takes 4: its machine comes back instead, the ticket to poll
        final Rec ticket = call(this.submitInst, uri(CODE), str("1.sleep(millis::4000.0)")).asRec();
        checkEquality(this.LOG, ticket.at(uri(STATE)), uri(RUN), true);
        final fURI machine = ticket.at(uri(MACHINE)).uriValue();
        final Rec running = call(this.statusInst, uri(MACHINE), uri(machine)).asRec();
        checkEquality(this.LOG, running.at(uri(STATE)), uri(RUN), true);
        assertFalse(running.at(uri(TIME)).isNoObj(), "a running job says when it started");
        // once it halted, its status answers as a submit that waited would have: the answer
        final Rec done = this.statusOnceHalted(machine, 3000).asRec();
        checkEquality(this.LOG, done.at(uri(STATE)), uri(STOP), true);
        checkEquality(this.LOG, done.at(uri(RESULT)), jnt(1), true);
    }

    @Test
    public void haltStopsTheLiveJob() {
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
    public void theConsoleArgNamesWhoseJobsStatusAndHaltReach() {
        // the console built before this test is not the live one any more: a second console is. A job submitted to the
        // first is reached by naming its console, and the live console, which never ran it, answers no job
        final Console older = this.console;
        final Console live = new Console(rec(), f("/sys/console_mcp_test_live_" + (VID_COUNTER++)));
        live.executor().collab(true);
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
    public void aJobThisConsoleNeverRanIsNoJob() {
        final Obj never = uri("~/processor/computer/987654321");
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
            "console_history    % "
    }, delimiter = '%')
    void aConsoleToolRequiresOnlyItsRequiredArgs(final String tool, final String required) {
        // the tools declare their optional args on the KEY (uri(USER).maybe()); the schema an MCP client reads must not
        // ask for them, or a client fills them with "" (console: "" named no console at all)
        final Inst inst = switch (tool) {
            case "console_submit" -> this.submitInst;
            case "console_job_status" -> this.statusInst;
            case "console_halt" -> this.haltInst;
            default -> this.historyInst;
        };
        assertEquals(null == required ? List.of() : List.of(required),
                mTool.mtronInstToolSpecification(mTool.mtronInstToDocs(inst)).get0().parameters().required());
    }
}
