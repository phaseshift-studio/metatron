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

package studio.phaseshift.metatron.isa.m.web.space;

import com.google.gson.JsonParser;
import dev.langchain4j.mcp.client.McpBlobResourceContents;
import dev.langchain4j.mcp.client.McpReadResourceResult;
import dev.langchain4j.mcp.client.McpTextResourceContents;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mTool;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.EvalMtronCases;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mcp.mcpClient;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.web.space.ws.handler.mcp_emulator_wsHandler;
import studio.phaseshift.metatron.isa.m.web.space.http.httpServer;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder;
import studio.phaseshift.metatron.isa.m.web.type.mcpServer;
import studio.phaseshift.metatron.util.CommonUtil;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.EVAL_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.PATH_ENCODING_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.block_;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder.EVAL_MTRON_TID;
import static studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder.MCP_MTRON_SERVER_TID;
import static studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder.MCP_MTRON_SERVER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.*;

/**
 * Integration tests for the transport-agnostic {@code mcp_mtron} server,
 * exercised over both transports — Streamable HTTP (via an {@link httpServer}) and
 * WebSocket (via a {@link wsServer}).
 * <p>
 * The direct-invocation (protocol-level) tests are inherited from
 * {@link AbstractMcpMtronHandlerTest}.  This class adds the type-level checks
 * and the live round-trips proving that both servers wrap the same {@code
 * mcp_server} in their respective transport handler.
 */
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class mcp_mtronTest extends AbstractMcpMtronHandlerTest implements mInstSetCases {

    private Listener httpListener;
    private String httpHost;
    private int httpPort;

    private Listener wsListener;
    private String wsHost;
    private int wsPort;

    private mcpClient httpEval;
    private mcpClient wsEval;
    private HttpClient httpClient;
    private WebSocket webSocket;

    // ========================================
    // Transport infrastructure
    // ========================================

    private Listener createHTTPServer() {
        final fURI hostUri = f("http://localhost:" + generatePort());
        return httpServer.of(rec(
                uri(ORIGIN), uri(hostUri.toString()),
                uri(ROUTE), rec(uri("/mcp"), uri(MCP_MTRON_SERVER_TID.toString()))));
    }

    private Listener createWSServer() {
        final fURI hostUri = f("ws://localhost:" + generatePort());
        return wsServer.of(rec(
                uri(ORIGIN), uri(hostUri.toString()),
                uri(ROUTE), rec(uri("/mcp-mtron"), uri(MCP_MTRON_SERVER_TID.toString()))));
    }

    @BeforeAll
    public void setupSpaces() {
        InstSet.importInstSet(WEB_ISA_TID);
        this.httpListener = createHTTPServer();
        assertNotNull(this.httpListener, "the http_server should be created");
        this.httpHost = this.httpListener.origin().host();
        this.httpPort = this.httpListener.origin().port();

        this.wsListener = createWSServer();
        assertNotNull(this.wsListener, "the ws_server should be created");
        this.wsHost = this.wsListener.origin().host();
        this.wsPort = this.wsListener.origin().port();

        CommonUtil.sleepThread(100);
        this.httpClient = HttpClient.newHttpClient();
        this.httpEval = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(this.httpListener.origin().extend(f("/mcp")))), MCP_CLIENT_TID, null);
        this.wsEval = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(this.wsListener.origin().extend(f("/mcp-mtron")))),
                MCP_CLIENT_TID, null);
    }

    @AfterAll
    public void teardownSpaces() {
        if (this.httpEval != null) this.httpEval.close();
        if (this.wsEval != null) this.wsEval.close();
        if (this.httpListener != null) {
            this.httpListener.close();
            this.httpListener = null;
        }
        if (this.wsListener != null) {
            this.wsListener.close();
            this.wsListener = null;
        }
        Machine.current().memory().removeSpace(WEB_ISA_TID);
        if (this.httpClient != null) {
            this.httpClient.close();
            this.httpClient = null;
        }
    }

    @AfterEach
    public void closeClientWebSocket() {
        if (this.webSocket != null) {
            try {
                this.webSocket.sendClose(10, "test complete");
            } catch (final Exception ignored) {
            }
            this.webSocket = null;
        }
    }

    // ========================================
    // Type-level checks
    // ========================================

    @Test
    public void testMcpMtronTypeIsAMcpServer() {
        assertEquals(MCP_SERVER_TID, MCP_MTRON_SERVER_TYPE.tid(),
                "mcp_mtron type should declare mcp_server as its parent type");
    }

    @Test
    public void testServerIsAMcpMtron() {
        final fURI vid = createTestVid();
        final mcpServer server = new mcpServer(mcpMetatronBuilder.build(
                new LinkedHashMap<>(Map.of(
                        uri(IN), uri(MIME.MIMEType.APPLICATION_JSON.value),
                        uri(OUT), uri(MIME.MIMEType.APPLICATION_JSON.value))),
                vid), MCP_SERVER_TID, vid);
        assertTrue(server.test(MCP_MTRON_SERVER_TYPE), "server should be a mcp_mtron::T");
        assertTrue(server.test(MCP_SERVER_TYPE), "server should be a mcp_server::T");
    }

    // ========================================
    // Caller-supplied tools override the defaults (direct invocation)
    // ========================================

    @Test
    public void testCallerSuppliedToolsWin() {
        // If the caller provides their own tool rec, build() should not overwrite it.
        final fURI vid = f("/test/" + getClass().getSimpleName() + "/custom-" + System.nanoTime());
        final mcpServer customServer = new mcpServer(mcpMetatronBuilder.build(
                new LinkedHashMap<>(Map.of(
                        uri(IN), uri(MIME.MIMEType.APPLICATION_JSON.value),
                        uri(OUT), uri(MIME.MIMEType.APPLICATION_JSON.value),
                        uri(TOOL), rec(uri("custom_only"),
                                instC(
                                        f("custom_only")
                                                .dom(ALL.maybe())
                                                .rng(ALL.maybe()),
                                        lst(),
                                        (lhs, inst) -> str("custom"))))),
                vid), MCP_SERVER_TID, vid);

        final Obj response = customServer.handleMessage(rec(
                uri(JSONRPC), str("2.0"),
                uri(ID), jnt(1),
                uri("method"), uri("tools/list")));
        assertTrue(response.isRec());
        final boolean hasCustom = response.asRec().at(uri(RESULT)).asRec().at(uri("tools")).asLst().lstValue()
                .stream()
                .anyMatch(t -> t.isRec() && str("custom_only").equals(t.asRec().at(uri(NAME))));
        assertTrue(hasCustom, "caller-supplied 'custom_only' tool should be present");
        // Default tools should NOT be injected when caller provides own tool rec
        final boolean hasListSpace = response.asRec().at(uri(RESULT)).asRec().at(uri("tools")).asLst().lstValue()
                .stream()
                .anyMatch(t -> t.isRec() && str("m_inst_list_space").equals(t.asRec().at(uri(NAME))));
        assertFalse(hasListSpace, "default tools should not be injected when caller provides a tool rec");
    }

    // ========================================
    // Live Streamable-HTTP round-trips
    // ========================================

    private String baseUrl() {
        return "http://" + this.httpHost + ":" + this.httpPort;
    }

    private HttpResponse<String> httpPost(final String path, final String body, final String sessionId)
            throws IOException, InterruptedException {
        final HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(java.net.URI.create(baseUrl() + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .timeout(Duration.ofSeconds(10));
        if (sessionId != null) {
            builder.header("Mcp-Session-Id", sessionId);
        }
        return this.httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> httpDelete(final String path, final String sessionId)
            throws IOException, InterruptedException {
        final HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(java.net.URI.create(baseUrl() + path))
                .timeout(Duration.ofSeconds(2))
                .DELETE();
        if (sessionId != null) {
            builder.header("Mcp-Session-Id", sessionId);
        }
        return this.httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    public void testHttpPostInitialize() throws Exception {
        final var resp = httpPost("/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"," +
                        "\"params\":{\"protocolVersion\":\"2025-03-26\"," +
                        "\"clientInfo\":{\"name\":\"test\",\"version\":\"0\"}}}", null);
        assertEquals(200, resp.statusCode(), "initialize should return 200");
        assertTrue(resp.body().contains("\"result\""), "should have a result");
        assertTrue(resp.body().contains("\"capabilities\""), "should have capabilities");
    }

    /**
     * every client that initializes gets its own session — sixteen at once, through the one handler their mount
     * shares: a session id belongs to the request that opened it, never to the handler
     */
    @Test
    public void testConcurrentInitializesGetTheirOwnSessions() throws Exception {
        final String initialize = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"," +
                "\"params\":{\"protocolVersion\":\"2025-03-26\",\"clientInfo\":{\"name\":\"test\",\"version\":\"0\"}}}";
        final int clients = 16;
        final List<CompletableFuture<HttpResponse<String>>> responses = IntStream.range(0, clients)
                .mapToObj(i -> this.httpClient.sendAsync(HttpRequest.newBuilder()
                                .uri(java.net.URI.create(baseUrl() + "/mcp"))
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(initialize))
                                .timeout(Duration.ofSeconds(10))
                                .build(),
                        HttpResponse.BodyHandlers.ofString()))
                .toList();
        final Set<String> sessions = new HashSet<>();
        for (final CompletableFuture<HttpResponse<String>> response : responses) {
            final HttpResponse<String> resp = response.get(10, TimeUnit.SECONDS);
            assertEquals(200, resp.statusCode(), resp.body());
            sessions.add(resp.headers().firstValue("Mcp-Session-Id").orElse("<absent>"));
        }
        assertFalse(sessions.contains("<absent>"), "every initialize should answer a session id");
        assertEquals(clients, sessions.size(), "every client should get its own session: " + sessions);
    }

    @Test
    public void testHttpPostToolsList() throws Exception {
        final var resp = httpPost("/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}", null);
        assertEquals(200, resp.statusCode(), "tools/list should return 200");
        assertTrue(resp.body().contains("\"result\""), "should have a result");
        assertTrue(resp.body().contains("m_web_mcp_mcp_mtron_list_space") &&
                        resp.body().contains("m_web_mcp_mcp_mtron_machine_info") &&
                        resp.body().contains("m_web_mcp_mcp_mtron_find_inst"),
                "tools/list should include the metatron-native tools");
    }

    @Test
    public void testHttpPostCallListSpace() throws Exception {
        final var resp = httpPost("/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\"," +
                        "\"params\":{\"name\":\"m_web_mcp_mcp_mtron_list_space\",\"arguments\":{}}}", null);
        assertEquals(200, resp.statusCode());
        assertFalse(resp.body().contains("\"error\""), "list_space should not error: " + resp.body());
    }

    @Test
    public void testHttpPostCallMachineInfo() throws Exception {
        final var resp = httpPost("/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\"," +
                        "\"params\":{\"name\":\"m_web_mcp_mcp_mtron_machine_info\",\"arguments\":{}}}", null);
        assertEquals(200, resp.statusCode());
        assertFalse(resp.body().contains("\"error\""), "machine_info should not error");
    }

    /**
     * eval_mtron's mime ARGUMENT PICKS THE RENDERING ON THE WIRE: a JSON mime answers the value itself, which the mcp
     * layer writes as JSON ({@code 3}), and application/x-mtron, the default, its mtron text, a str it writes as a JSON
     * string ({@code "3"}). Keyed by the q-proc tid, the argument was never read, and both answered the str.
     */
    @Test
    public void testEvalMtronsMimePicksTheRenderingOnTheWire() throws Exception {
        final String json = this.evalMtronOverHttp("1.plus(2)", "application/json");
        assertTrue(json.contains("\"text\":\"3\""), "a JSON mime answers the value as JSON: " + json);
        final String mtron = this.evalMtronOverHttp("1.plus(2)", "application/x-mtron");
        assertTrue(mtron.contains("\"text\":\"\\\"3\\\"\""), "application/x-mtron answers mtron text, a JSON string: " + mtron);
        // A TOOL'S ANSWER LEADS WITH WHAT IT PRINTED, the std:out of a source header in front of the answer's text,
        // and one that printed nothing answers as before
        final String printed = toolText(this.evalMtronOverHttp("1.print(+2)", "application/json"));
        assertEquals("3", mSystem.Helper.printed(printed), printed);
        assertEquals("1", mSystem.Helper.body(printed).strip(), printed);
        assertEquals("3", toolText(json), json);
    }

    /**
     * The text of a tools/call answer: its first content item's, read off the http response (plain or an SSE frame).
     */
    private static String toolText(final String response) {
        return JsonParser.parseString(response.substring(response.indexOf('{')).strip())
                .getAsJsonObject().getAsJsonObject("result").getAsJsonArray("content")
                .get(0).getAsJsonObject().get("text").getAsString();
    }

    private String evalMtronOverHttp(final String code, final String mime) throws Exception {
        final var resp = httpPost("/mcp", "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\",\"params\":{\"name\":\""
                + mTool.toolName(EVAL_MTRON_TID) + "\",\"arguments\":{\"code\":\"" + code + "\",\"mime\":\"" + mime + "\"}}}", null);
        assertEquals(200, resp.statusCode(), resp.body());
        return resp.body();
    }

    @Test
    public void testHttpPostPing() throws Exception {
        final var resp = httpPost("/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"ping\"}", null);
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"result\""), "ping should return result");
    }

    @Test
    public void testHttpPostUnknownMethod() throws Exception {
        final var resp = httpPost("/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":99,\"method\":\"bogus/method\"}", null);
        assertTrue(resp.body().contains("\"error\""), "unknown method should produce an error");
    }

    @Test
    public void testHttpDeleteSession() throws Exception {
        final var resp = httpDelete("/mcp", "test-session");
        assertEquals(204, resp.statusCode(), "DELETE should return 204 No Content");
    }

    // ========================================
    // Live WebSocket round-trips
    // ========================================

    private final AtomicReference<String> lastResponse = new AtomicReference<>(null);
    private volatile CountDownLatch responseLatch = new CountDownLatch(1);

    private WebSocket connectToServer(final String path) throws Exception {
        final java.net.URI wsUri = java.net.URI.create("ws://" + this.wsHost + ":" + this.wsPort + path);
        final CountDownLatch openLatch = new CountDownLatch(1);
        final AtomicReference<WebSocket> wsRef = new AtomicReference<>();
        final AtomicReference<Throwable> errorRef = new AtomicReference<>();

        this.lastResponse.set(null);
        this.responseLatch = new CountDownLatch(1);

        this.httpClient.newWebSocketBuilder()
                .buildAsync(wsUri, new WebSocket.Listener() {
                    @Override
                    public void onOpen(final WebSocket webSocket) {
                        wsRef.set(webSocket);
                        webSocket.request(1);
                        openLatch.countDown();
                    }

                    @Override
                    public CompletionStage<?> onText(final WebSocket webSocket,
                                                     final CharSequence data,
                                                     final boolean last) {
                        lastResponse.set(data.toString());
                        responseLatch.countDown();
                        webSocket.request(1);
                        return WebSocket.Listener.super.onText(webSocket, data, last);
                    }

                    @Override
                    public void onError(final WebSocket webSocket, final Throwable error) {
                        errorRef.set(error);
                        openLatch.countDown();
                        responseLatch.countDown();
                    }
                });

        final boolean opened = openLatch.await(getWsTimeoutSeconds(), TimeUnit.SECONDS);
        assertTrue(opened, "websocket connection should open within timeout");
        assertNull(errorRef.get(), "websocket connection should not error: " + errorRef.get());

        this.webSocket = wsRef.get();
        assertNotNull(this.webSocket, "websocket should be connected");
        return this.webSocket;
    }

    private String sendAndReceive(final String message) throws Exception {
        assertNotNull(this.webSocket, "websocket must be connected before sending");
        this.responseLatch = new CountDownLatch(1);
        this.lastResponse.set(null);
        this.webSocket.sendText(message, true);
        final boolean received = this.responseLatch.await(getWsTimeoutSeconds(), TimeUnit.SECONDS);
        if (!received) return null;
        return this.lastResponse.get();
    }

    private int getWsTimeoutSeconds() {
        return 5;
    }

    @Test
    public void testInitializeRoundTrip() throws Exception {
        connectToServer("/mcp-mtron");
        final String req = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                + "\"params\":{\"protocolVersion\":\"2025-03-26\","
                + "\"clientInfo\":{\"name\":\"test\",\"version\":\"0\"}}}";
        final String resp = sendAndReceive(req);
        assertNotNull(resp, "should receive a response");
        assertTrue(resp.contains("\"result\""), "initialize response should have result");
        assertTrue(resp.contains("\"capabilities\""), "initialize response should have capabilities");
    }

    @Test
    public void testToolsListRoundTrip() throws Exception {
        connectToServer("/mcp-mtron");
        final String resp = sendAndReceive("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        assertNotNull(resp, "tools/list should return a response");
        assertTrue(resp.contains("\"result\""), "tools/list should have a result");
        assertTrue(
                resp.contains("m_web_mcp_mcp_mtron_list_space") && resp.contains("m_web_mcp_mcp_mtron_machine_info") && resp.contains("m_web_mcp_mcp_mtron_find_inst"),
                "tools/list should include the metatron-native tools");
    }

    @Test
    public void testCallListSpaceRoundTrip() throws Exception {
        connectToServer("/mcp-mtron");
        final String req = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"m_web_mcp_mcp_mtron_list_space\",\"arguments\":{}}}";
        final String resp = sendAndReceive(req);
        assertNotNull(resp, "list_space call should return a response");
        assertFalse(resp.contains("\"error\""), "list_space should not error: " + resp);
        assertTrue(resp.contains("\"result\""), "list_space should return a result");
    }

    @Test
    public void testCallMachineInfoRoundTrip() throws Exception {
        connectToServer("/mcp-mtron");
        final String req = "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"m_web_mcp_mcp_mtron_machine_info\",\"arguments\":{}}}";
        final String resp = sendAndReceive(req);
        assertNotNull(resp, "machine_info call should return a response");
        assertFalse(resp.contains("\"error\""), "machine_info should not error: " + resp);
        assertTrue(resp.contains("\"result\""), "machine_info should return a result");
    }

    @Test
    public void testCallFindInstRoundTrip() throws Exception {
        connectToServer("/mcp-mtron");
        final String req = "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"m_web_mcp_mcp_mtron_find_inst\",\"arguments\":{\"pattern\":\"plus\"}}}";
        final String resp = sendAndReceive(req);
        assertNotNull(resp, "find_inst call should return a response");
        assertFalse(resp.contains("\"error\""), "find_inst should not error: " + resp);
        assertTrue(resp.contains("\"result\""), "find_inst should return a result");
    }

    @Test
    public void testPingRoundTrip() throws Exception {
        connectToServer("/mcp-mtron");
        final String resp = sendAndReceive("{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"ping\"}");
        assertNotNull(resp);
        assertTrue(resp.contains("\"result\""), "ping should return result");
    }

    // ========================================
    // eval_mtron — full-stack corner cases (mcpClient → http_server + ws_server)
    // ========================================

    /**
     * Drive {@code eval_mtron} through a live {@link mcpClient} connected to the
     * {@link httpServer} route, exercising the full transport + JSON parse +
     * handler + protocol stack — not just {@code mcpServer.handleMessage}, which
     * hides the string⇄type serialization issues that only API on the wire.
     */
    @Test
    public void testEvalMtronOverHttpStack() {
        try (final mcpClient client = new mcpClient(
                CommonUtil.mutableMap(uri(HOST), uri(baseUrl() + "/mcp")),
                MCP_CLIENT_TID, null)) {
            EvalMtronCases.run(LOG, "http", code -> evalMtron(client, code));
        }
    }

    /**
     * Same corner cases over the WebSocket transport — the schema-aware argument
     * parse must hold for both stacks, not just Streamable HTTP.
     */
    @Test
    public void testEvalMtronOverWsStack() {
        try (final mcpClient client = new mcpClient(
                CommonUtil.mutableMap(uri(HOST), uri("ws://" + wsHost + ":" + wsPort + "/mcp-mtron")),
                MCP_CLIENT_TID, null)) {
            EvalMtronCases.run(LOG, "ws", code -> evalMtron(client, code));
        }
    }

    /**
     * EVAL_MTRON IS LISTED WITH ITS DOCS: a client's tools/list carries the tool's description and its code argument's,
     * over both transports. Its docs are filed under its tid, so a tid no space covers (its bare tool name, once) filed
     * them nowhere, and the list answered "<no description>" and the argument's type in place of its description.
     */
    @ParameterizedTest
    @CsvSource(value = {"http", "ws"}, delimiter = '%')
    public void testEvalMtronIsListedWithItsDocs(final String transport) {
        final fURI host = "http".equals(transport)
                ? f(baseUrl()).extend(f("/mcp"))
                : f("").scheme("ws").host(this.wsHost).port(this.wsPort).extend(f("/mcp-mtron"));
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(host)), MCP_CLIENT_TID, null)) {
            final var spec = client.client().listTools().stream()
                    .filter(tool -> tool.name().equals(mTool.toolName(EVAL_MTRON_TID))).findFirst().orElseThrow();
            assertEquals("returns the result of evaluating the provided mtron expression", spec.description(), transport + ": " + spec);
            assertTrue(spec.parameters().toString().contains("mtron code to evaluate"), transport + ": " + spec.parameters());
        }
    }

    /**
     * A SERVER'S RESOURCES ARE LISTED ON ITS CLIENT: the client's {@code resource} rec carries the
     * resources the server exposes (the mtron server's skill documents), so its portal card shows them
     * beside its tools, over both transports.
     */
    @ParameterizedTest
    @CsvSource(value = {"http", "ws"}, delimiter = '%')
    public void testClientCarriesServerResources(final String transport) {
        final fURI host = "http".equals(transport)
                ? f(baseUrl()).extend(f("/mcp"))
                : f("").scheme("ws").host(this.wsHost).port(this.wsPort).extend(f("/mcp-mtron"));
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(host)), MCP_CLIENT_TID, null)) {
            final var listed = client.client().listResources();
            checkEquality(LOG, jnt(listed.size()), jnt(0), false);
            final Rec carried = client.at(uri(RESOURCE)).asRec();
            checkEquality(LOG, jnt(listed.size()), jnt(carried.elements().count()), true);
            listed.forEach(r -> {
                final Rec resource = carried.at(uri(r.uri())).orElse(rec()).asRec();
                checkEquality(LOG, uri(r.uri()), resource.at(uri(URI)), true);
                if (null != r.name() && !r.name().isBlank())
                    checkEquality(LOG, str(r.name()), resource.at(uri(NAME)), true);
                if (null != r.description() && !r.description().isBlank())
                    checkEquality(LOG, str(r.description()), resource.at(uri(DESC)), true);
            });
        }
    }

    /**
     * A RESOURCE'S CONTENT IS READ WHEN WANTED (MCP {@code resources/read}): the catalog holds only
     * metadata, and the client's {@code resources/read} — called by the resource's uri, as the portal
     * card does — answers the resource record with its text.
     */
    @ParameterizedTest
    @CsvSource(value = {"http", "ws"}, delimiter = '%')
    public void testClientResourceReadsItsContent(final String transport) {
        final fURI host = "http".equals(transport)
                ? f(baseUrl()).extend(f("/mcp"))
                : f("").scheme("ws").host(this.wsHost).port(this.wsPort).extend(f("/mcp-mtron"));
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(host)), MCP_CLIENT_TID, null)) {
            final var first = client.client().listResources().getFirst();
            final McpReadResourceResult expected = client.client().readResource(first.uri());
            final String content = expected.contents().getFirst() instanceof McpTextResourceContents text
                    ? text.text() : ((McpBlobResourceContents) expected.contents().getFirst()).blob();

            final fURI where = f("/test/portal/client");
            try {
                Machine.write(where, client);
                final Rec read = Machine.evaluate(
                        where + "/resources/read(uri=><" + first.uri() + ">)").asRec();
                checkEquality(LOG, str(content), read.at(uri(TEXT)), true);
                checkEquality(LOG, uri(first.uri()), read.at(uri(URI)), true);
                final Rec entry = client.at(uri(RESOURCE)).asRec().at(uri(first.uri())).orElse(rec()).asRec();
                checkEquality(LOG, entry.at(uri(NAME)), read.at(uri(NAME)), true);
                checkEquality(LOG, entry.at(uri(DESC)), read.at(uri(DESC)), true);
                checkEquality(LOG, entry.at(uri(MIME_TYPE)), read.at(uri(MIME_TYPE)), true);
                checkEquality(LOG, bool(true),
                        bool(Machine.evaluate(where + "/resources/read(uri=>'not a uri')").isFail()), true);
                checkEquality(LOG, bool(true),
                        bool(Machine.evaluate(where + "/resources/read(uri=><no-such-resource>)").isFail()), true);
            } finally {
                Machine.write(where, noobj());
            }
        }
    }

    /**
     * A HEADER-AWARE CLIENT PRINTS WHAT THE TOOL PRINTED, on the stdout of whoever called it (bound here as an
     * evaluation's host binds it), over both transports, and answers what the tool answered: the header never changes the
     * value. A failing tool's prints travel the same way (the header leads the error's message, which the client throws),
     * and its fail never carries the header. A client that is not header aware drops it. Each row: the transport %
     * header_aware % the program % what it answers (a fail: {@code <ERROR>}) % what is printed here.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "http % true  % 1.print(+2)          % 1       % 3",
            "ws   % true  % 1.print(+2)          % 1       % 3",
            "http % false % 1.print(+2)          % 1       %",
            "ws   % false % 1.print(+2)          % 1       %",
            "http % true  % 1.print(+2).plus(b)  % <ERROR> % 3",
            "ws   % true  % 1.print(+2).plus(b)  % <ERROR> % 3",
            "http % false % 1.print(+2).plus(b)  % <ERROR> %",
            "ws   % false % 1.print(+2).plus(b)  % <ERROR> %",
    })
    public void testAHeaderAwareClientPrintsWhatTheToolPrinted(final String transport, final boolean aware, final String code,
                                                              final String expected, final String printed) {
        final fURI host = "http".equals(transport)
                ? f(baseUrl()).extend(f("/mcp"))
                : f("").scheme("ws").host(this.wsHost).port(this.wsPort).extend(f("/mcp-mtron"));
        try (final mcpClient client = new mcpClient(
                CommonUtil.mutableMap(uri(HOST), uri(host), uri(HEADER_AWARE), bool(aware)), MCP_CLIENT_TID, null)) {
            final mSystem.Capture here = new mSystem.Capture();
            final Obj answer = here.call(() -> evalMtron(client, code));
            if ("<ERROR>".equals(expected)) {
                assertTrue(answer.isFail() || answer.isCaughtFail(), transport + ": a failing program answers a fail, not " + answer);
                assertFalse(answer.asFail().message().contains("[=="), transport + ": the fail carries the header: " + answer);
            } else
                checkEquality(LOG, evalMtron(client, expected), answer, true);
            assertEquals(null == printed ? "" : printed, here.text(), transport + " " + code);
        }
    }

    /**
     * THE CLIENT TYPE DECLARES ITS FIELDS: the fields the constructor installs (`resource`, `resources`) and every key it
     * reads from its spec, under the name an mcp client config gives it, so the type (and its ?docq) says what a client
     * takes.
     */
    @Test
    public void testClientTypeDeclaresItsFields() {
        final Rec predicate = MCP_CLIENT_TYPE.predicate().asInst().arg(0).asRec();
        for (final String field : List.of(RESOURCE, "resources", PATTERN, URL, TYPE, HEADER, VERSION, HEADER_AWARE, "inst_map"))
            checkEquality(LOG, predicate.at(uri(field)), noobj(), false);
    }

    /**
     * EVAL_MTRON RUNS ITS CODE AS A PROGRAM: through a live client, each program answers what it answers here. Applied
     * as the tool's argument, in its args rec, a stream of recs came back joined into one rec, a fold of nothing
     * answered noobj where its seed is due, and a str program expanded its own template against nothing. Each row: the
     * transport % the program.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "http % {[a=>1],[b=>2]}",
            "ws   % {[a=>1],[b=>2]}",
            "http % {[a=>1],[c=>3]}.plus([z=>9])",
            "ws   % {[a=>1],[c=>3]}.plus([z=>9])",
            "http % {[a=>1],[b=>2]}.is(false).sum()",
            "ws   % {[a=>1],[b=>2]}.is(false).sum()",
            "http % {1,2}.is(false).sum()",
            "ws   % {1,2}.is(false).sum()",
            "http % {1,2}.map(</mcp/kv/${_}>)",
            "ws   % {1,2}.map(</mcp/kv/${_}>)",
    })
    public void testEvalMtronAnswersAsAtHome(final String transport, final String code) {
        final fURI host = "http".equals(transport)
                ? f(baseUrl()).extend(f("/mcp"))
                : f("").scheme("ws").host(this.wsHost).port(this.wsPort).extend(f("/mcp-mtron"));
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(host)), MCP_CLIENT_TID, null)) {
            checkEquality(LOG, Machine.evaluate(code), client.eval(mParser.parse(code)), true);
        }
    }

    /**
     * A METATRON SERVER MAKES ITS CLIENT A NODE (Marko, 2026-11-22): from, to and eval are what a peer needs to compute
     * as a metatron node, and the client declares all three on the native signatures, so the network reaches the
     * server through them as it reaches any peer:
     * <ul>
     *   <li>a read ships {@code from(</path>)} through eval_mtron and answers what it read, its type kept;</li>
     *   <li>a write ships {@code start(obj).to(</path>)} through eval_mtron and is received at the address it names;</li>
     *   <li>an eval ships its lhs code to eval_mtron, which evaluates it there.</li>
     * </ul>
     * Server and client share this VM, so what the server reads and writes is this class's test space. Closing the
     * client retracts its peer, or a closed client would keep answering for its origin.
     */
    @ParameterizedTest
    @CsvSource(value = {"http", "ws"}, delimiter = '%')
    public void testAMetatronServerMakesItsClientANode(final String transport) {
        final fURI host = "http".equals(transport)
                ? f(baseUrl()).extend(f("/mcp"))
                : f("").scheme("ws").host(this.wsHost).port(this.wsPort).extend(f("/mcp-mtron"));
        final fURI origin = host.origin();
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(host)), MCP_CLIENT_TID, null)) {
            // the client is a peer once indexed: the mtron mcp_client::T constructor indexes, a bare Java construction
            // does not, so the test that treats it as a node indexes it
            Network.Helper.index(client);
            // through the network's own lookup, which also checks the signature it accepts
            Stream.of(EVAL_INST_TID, FROM_INST_TID, TO_INST_TID).forEach(primitive ->
                    assertTrue(Network.Helper.overrideIn(client, primitive).isObjInst(),
                            transport + " — the client declares " + primitive + ": " + client.at(uri(INST))));
            Machine.write(f("/test/node/read"), jnt(7));
            checkEquality(LOG, jnt(7), Machine.read(origin.extend(f("/test/node/read"))), true);
            // A READ KEEPS WHAT IT READS: a str stays a str (through the mcp layer's JSON it came back the uri
            // zarathustra), and a rec keeps its keys and values
            Machine.write(f("/test/node/str"), str("zarathustra"));
            checkEquality(LOG, str("zarathustra"), Machine.read(origin.extend(f("/test/node/str"))), true);
            Machine.write(f("/test/node/rec"), rec(uri("name"), str("zarathustra"), uri("age"), jnt(33)));
            checkEquality(LOG, rec(uri("name"), str("zarathustra"), uri("age"), jnt(33)),
                    Machine.read(origin.extend(f("/test/node/rec"))), true);
            // A MULTI-MATCH READ ANSWERS EACH MATCH, and a TYPED VALUE KEEPS ITS TID: through read_memory's JSON the
            // first came back as one lst and the second as a plain rec
            Machine.write(f("/test/node/many/a"), jnt(1));
            Machine.write(f("/test/node/many/b"), jnt(2));
            assertEquals(List.of(1L, 2L), Machine.read(origin.extend(f("/test/node/many/+"))).stream()
                    .map(Obj::intValue).sorted().toList(), transport + " — each match, as itself");
            Machine.write(f("/test/node/typed"), uri("ws/typed/8555/mtron").tid(PATH_ENCODING_TID));
            final Obj typed = Machine.read(origin.extend(f("/test/node/typed")));
            assertEquals(PATH_ENCODING_TID, typed.tid().basePath(), transport + " — the typed value keeps its tid: " + typed);
            assertEquals("ws/typed/8555/mtron", typed.uriValue().toString(), transport + " — and its value: " + typed);
            Machine.write(origin.extend(f("/test/node/written")), jnt(9));
            checkEquality(LOG, jnt(9), Space.Helper.detach(Machine.read(f("/test/node/written"))), true);
            checkEquality(LOG, jnt(3), Machine.current().network().submit(origin, mParser.parse("1.plus(2)")), true);
        }
        // closing the client retracts its peer
        checkEquality(LOG, noobj(), Machine.current().network().peerOf(origin), true);
    }

    /**
     * A SERVER WITHOUT METATRON'S TOOLS MAKES NO NODE: from, to and eval are each a program sent to eval_mtron, so a
     * client of another mcp server (the emulator) declares none of them, and the network finds nothing to dispatch to.
     */
    @Test
    public void testAServerWithoutMetatronsToolsMakesNoNode() {
        final fURI origin = f("").scheme("ws").host("localhost").port(generatePort());
        final Listener emulator = wsServer.of(rec(
                uri(ORIGIN), uri(origin),
                uri(ROUTE), rec(uri("/emulator"), uri(mcp_emulator_wsHandler.WS_MCP_EMULATOR_TID.toString()))));
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(uri(HOST), uri(origin.extend(f("/emulator")))),
                MCP_CLIENT_TID, null)) {
            assertFalse(client.at(uri(TOOL)).isNoObj(), "the emulator answers with tools of its own");
            // none is declared
            Stream.of(EVAL_INST_TID, FROM_INST_TID, TO_INST_TID).forEach(primitive ->
                    checkEquality(LOG, noobj(), Network.Helper.overrideIn(client, primitive), true));
        } finally {
            emulator.close();
        }
    }

    /**
     * AN inst_map ENTRY WINS: a caller that names the tool standing in for an instruction keeps it, and the derived
     * declaration does not replace it. Here eval is list_space, so eval answers the space index, not 3.
     */
    @Test
    public void testAnInstMapEntryWins() {
        final fURI host = f(baseUrl()).extend(f("/mcp"));
        try (final mcpClient client = new mcpClient(CommonUtil.mutableMap(
                uri(HOST), uri(host),
                uri("inst_map"), rec(uri(EVAL_INST_TID), str(mTool.toolName(MCP_MTRON_SERVER_TID.extend("list_space"))))),
                MCP_CLIENT_TID, null)) {
            final Obj answer = Network.Helper.evaluate(Network.Helper.overrideIn(client, EVAL_INST_TID), host.origin(),
                    mParser.parse("1.plus(2)"));
            assertTrue(answer.isRec(), "eval is the inst_map's list_space, not eval_mtron: " + answer);
        }
    }

    /**
     * Invoke the {@code eval_mtron} tool registered on the given {@code mcpClient}.
     */
    private static Obj evalMtron(final mcpClient client, final String code) {
        final Rec tools = client.at(uri(TOOL)).asRec();
        final Inst evalInst = tools.at(uri(mTool.toolName(EVAL_MTRON_TID))).asRec().at(uri(INST)).asInst();
        // Pass source literally so applying the tool arguments leaves templates for the server.
        return evalInst.args(rec(uri(CODE), block_(str(code)).tryToInst())).apply(noobj());
    }

    @Override
    public void checkExpression(final String code, final String expected) {
        assertAll(code,
                () -> mcp_stdioHandlerTest.checkStdio(this.mcp, mTool.toolName(EVAL_MTRON_TID),
                        rec(uri(CODE), str(code)), code, expected,
                        text -> {
                            final var value = JsonParser.parseString(text);
                            assertTrue(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString(), code);
                            mInstSetCases.checkCodeResult(LOG, "stdio " + code, expected, idem(value.getAsString()));
                        }),
                () -> checkEvalMtron(this.httpEval, "http", code, expected),
                () -> checkEvalMtron(this.wsEval, "ws", code, expected));
    }

    private void checkEvalMtron(final mcpClient client, final String transport, final String code, final String expected) {
        final Obj result = evalMtron(client, code);
        if ("<ERROR>".equals(expected)) {
            mInstSetCases.checkCodeResult(LOG, transport + " " + code, expected, result);
            return;
        }
        final Obj answer = mInstSetCases.expectedResult(expected);
        // The generic JSON reader keeps the entire rendering as text when any member parses as a fail.
        // Both a caught fail and a stream carrying a fail are successful tool replies.
        if (answer.isCaughtFail() || (answer.isObjs() && answer.stream().anyMatch(Obj::isFail))) {
            assertTrue(result.isStr(), () -> transport + " expected a rendered fail for " + code + ", got " + result);
            mInstSetCases.checkCodeResult(LOG, transport + " " + code, answer, idem(result.strValue()));
        } else
            mInstSetCases.checkCodeResult(LOG, transport + " " + code, answer, result);
    }
}
