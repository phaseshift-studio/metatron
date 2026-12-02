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
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mTool;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.AGENT;
import static studio.phaseshift.metatron.Tokens.CODE;
import static studio.phaseshift.metatron.Tokens.HISTORY;
import static studio.phaseshift.metatron.Tokens.MACHINE;
import static studio.phaseshift.metatron.Tokens.MAX;
import static studio.phaseshift.metatron.Tokens.NEXT;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.Tokens.RUN;
import static studio.phaseshift.metatron.Tokens.SEQ;
import static studio.phaseshift.metatron.Tokens.STATE;
import static studio.phaseshift.metatron.Tokens.STOP;
import static studio.phaseshift.metatron.Tokens.TOOL;
import static studio.phaseshift.metatron.Tokens.USER;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * The shared-console tools drive the console's own {@code Executor}, so an
 * agent submits, polls and reads the same ledger the console shows.  These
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
        final Map<Obj, Obj> jvm = mcpMetatronBuilder.build(new LinkedHashMap<>(), f("/test/mtool/console"));
        final Rec tools = jvm.get(uri(TOOL)).asRec();
        this.submitInst = tools.at(uri(mTool.toolName(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.extend("console_submit")))).asInst();
        this.statusInst = tools.at(uri(mTool.toolName(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.extend("console_job_status")))).asInst();
        this.haltInst = tools.at(uri(mTool.toolName(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.extend("console_halt")))).asInst();
        this.historyInst = tools.at(uri(mTool.toolName(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.extend("console_history")))).asInst();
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

    @Test
    public void submitStartsAJobStatusSettlesItHistoryReadsIt() {
        final Obj submitObj = mTool.applyArguments(this.submitInst, rec(uri(CODE), str("7.mult(6)"), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME));
        assertFalse(submitObj.isFail(), "submit should not fail: " + submitObj);
        final Rec submit = submitObj.asRec();
        checkEquality(this.LOG, submit.at(uri(STATE)), uri(RUN), true);

        final fURI machine = submit.at(uri(MACHINE)).uriValue();

        // the machine settles — wait for the system executor to list it as ended
        assertTrue(awaitsStopped(machine, 3000), "the job should settle");

        final Rec status = mTool.applyArguments(this.statusInst, rec(uri(MACHINE), uri(machine), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME)).asRec();
        checkEquality(this.LOG, status.at(uri(STATE)), uri(STOP), true);

        // history interleaves the submit and result events
        final Obj historyObj = mTool.applyArguments(this.historyInst, rec(uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME));
        assertFalse(historyObj.isFail(), "history should not fail: " + historyObj);
        final Rec history = historyObj.asRec();
        assertEquals(2L, history.at(uri(HISTORY)).asLst().count(), "one submit + one result event");
        checkEquality(this.LOG, history.at(uri(NEXT)), jnt(2), true);
        final Rec submitEvent = history.at(uri(HISTORY)).asLst().at(0).asRec();
        final Rec resultEvent = history.at(uri(HISTORY)).asLst().at(1).asRec();
        checkEquality(this.LOG, submitEvent.at(uri(USER)), uri(AGENT), true);
        assertFalse(submitEvent.at(uri(CODE)).isNoObj(), "the submit event carries the code");
        assertFalse(resultEvent.at(uri(OBJ)).isNoObj(), "the result event carries its obj");
    }

    @Test
    public void haltStopsARunningJob() {
        // an endless walk under a 3-second timeout keeps the machine running long enough to halt it
        final Obj submitObj = mTool.applyArguments(this.submitInst, rec(uri(CODE), str("1.timeout({*}plus(0), millis::3000.0)"), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME));
        assertFalse(submitObj.isFail(), "submit should not fail: " + submitObj);
        final fURI machine = submitObj.asRec().at(uri(MACHINE)).uriValue();
        CommonUtil.sleepThread(100); // let the machine start

        final Rec halt = mTool.applyArguments(this.haltInst, rec(uri(MACHINE), uri(machine), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME)).asRec();
        checkEquality(this.LOG, halt.at(uri(STATE)), uri(STOP), true);
        assertTrue(awaitsStopped(machine, 2000), "the halted job should settle");
    }

    @Test
    public void historyHonoursTheSeqCursor() {
        // two submissions → four events (submit + result each)
        mTool.applyArguments(this.submitInst, rec(uri(CODE), str("1.plus(2)"), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME));
        mTool.applyArguments(this.submitInst, rec(uri(CODE), str("3.plus(4)"), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME));

        final Rec first = mTool.applyArguments(this.historyInst, rec(uri(SEQ), jnt(0), uri(MAX), jnt(2), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME)).asRec();
        assertEquals(2L, first.at(uri(HISTORY)).asLst().count(), "max=>2 clips the first page");
        checkEquality(this.LOG, first.at(uri(NEXT)), jnt(2), true);

        final Rec rest = mTool.applyArguments(this.historyInst, rec(uri(SEQ), jnt(2), uri(mcpMetatronBuilder.MIME_ARG), JSON_MIME)).asRec();
        assertEquals(2L, rest.at(uri(HISTORY)).asLst().count(), "the second page holds the remaining events");
        checkEquality(this.LOG, rest.at(uri(NEXT)), jnt(4), true);
    }
}
