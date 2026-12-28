/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 *  You should have received a copy of the GNU Affero General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.mach.network;

import dev.langchain4j.exception.ToolExecutionException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mcp.mcpClient;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder.MCP_MTRON_SERVER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MCP_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The mcp protocol client against a live mcp_mtron server (over websocket): to, from and eval through eval_mtron, and
 * health-checked liveness. And over stdio, the environment the client's server process runs with.
 */
public class McpClientTest extends AbstractClientTest implements mInstSetCases {

    private static Listener server;
    private static int port;

    @BeforeAll
    static void start() {
        InstSet.importInstSet(WEB_ISA_TID);
        port = generatePort();
        server = wsServer.of(rec(
                uri(ORIGIN), uri("ws://localhost:" + port),
                uri(ROUTE), rec(uri("/mcp"), uri(MCP_MTRON_SERVER_TID.toString()))));
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @Override
    protected Client newClient() {
        return new mcpClient(mutableMap(uri(HOST), uri("ws://localhost:" + port + "/mcp")), MCP_CLIENT_TID, null);
    }

    @Override
    public void checkExpression(final String code, final String expected) {
        try {
            super.checkExpression(code, expected);
        } catch (final ToolExecutionException e) {
            if (!"<ERROR>".equals(expected)) throw e;
            assertEquals(-32603, e.errorCode(), e::getMessage);
            assertEquals(Machine.evaluate(code).asFail().message(), e.getMessage(), code);
        }
    }

    @Override
    protected boolean supportsEval() {
        return true;
    }

    /**
     * A STDIO SERVER RUNS WITH ITS ENV: the process a stdio client starts gets the client's env (the mcp.json key) over
     * its header, env winning a name both give. The far side is a stdio mcp server in a few lines of bash whose one
     * tool, probe, is described by the two variables it reads.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "env=>[MTRON_ENV_PROBE=>'env']                                      % env/none",
            "header=>[MTRON_HEADER_PROBE=>'header']                             % none/header",
            "header=>[MTRON_ENV_PROBE=>'header'],env=>[MTRON_ENV_PROBE=>'env']  % env/none",
    })
    void testAStdioServerRunsWithItsEnv(final String spec, final String described) throws Exception {
        final String server = Path.of("src/test/resources/isa/m/mach/network/mcp-stdio-env-server.sh").toAbsolutePath().toString();
        try (final mcpClient stdio = ObjmtronSerializer.parse("mcp_client::[command=>['bash','" + server + "']," + spec + "]").apply().as()) {
            checkEquality(LOG, stdio.at(TOOL).asRec().at(f("probe")).asRec().at(DESC), str(described), true);
        }
    }

    /**
     * AN MCP.JSON KEEPS THE PROTOCOL'S HEADERS (Marko, 2026-12-25: the client's own field is header): a client imported
     * from its json reads them as its header, so the stdio process it starts gets them as it gets a header written in
     * mtron, and the client exported writes its header back as headers. Each row: the json's fields beside its command
     * (' standing for ") % what the probe tool's description reads.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "'headers':{'MTRON_HEADER_PROBE':'header'}                              % none/header",
            "'headers':{'MTRON_ENV_PROBE':'header'},'env':{'MTRON_ENV_PROBE':'env'} % env/none",
    })
    void testAnMcpJsonsHeadersAreItsClientsHeader(final String fields, final String described) throws Exception {
        final String server = Path.of("src/test/resources/isa/m/mach/network/mcp-stdio-env-server.sh").toAbsolutePath().toString();
        final String json = ("{'command':['bash','" + server + "']," + fields + "}").replace('\'', '"');
        try (final mcpClient stdio = ObjmtronSerializer.parse("'" + json + "'.as(json::T).as(mcp_client::T)").apply().as()) {
            checkEquality(LOG, stdio.at(TOOL).asRec().at(f("probe")).asRec().at(DESC), str(described), true);
            final Obj exported = ObjJSONSerializer.simple().inputBytes(ObjmtronSerializer.parse("as(json::T)").apply(stdio).strValue());
            checkEquality(LOG, ObjJSONSerializer.simple().inputBytes(json).asRec().at(HEADERS), exported.asRec().at(HEADERS), true);
        }
    }
}
