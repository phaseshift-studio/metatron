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

package studio.phaseshift.metatron.isa.m.web.space.http;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.sys.space.fsSpace;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.util.CommonUtil;

import java.io.File;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.*;
import studio.phaseshift.metatron.isa.m.mach.type.Network;

/**
 * An http_server serving a directory, read back through the web gateway — {@code http_client::[host=><http://#>]}, the
 * peer every http address a program reads goes through — and written to through that client's POST.
 */
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
public class httpServerTest extends AbstractMetatronTest {
    private static final String BASE_URL = "http://localhost:" + generatePort();
    private static final String GATEWAY = "http://#";

    /**
     * the server this class serves through — what {@code httpServer.of} answers
     */
    private static Listener SERVER;

    /**
     * Isolated copy of test resources — writes are received here, not in src/test/resources/.
     */
    private static final Path WEB_DATA_DIR = Path.of("target", "test-web-data");

    @BeforeAll
    public static void setupServer() {
        InstSet.importInstSet(WEB_ISA_TID);
        fsSpace.of(FileSystems.getDefault(), rec(
                uri(QPROC), lst(QCollection.mimeQ()),
                uri(PATTERN), uri("local:#"),
                uri(ROUTE), rec(uri("local:"), uri(WEB_DATA_DIR + "/"))), f("::mem/space/fs"));
        SERVER = httpServer.of(rec(
                uri(ORIGIN), uri(BASE_URL),
                uri(ROUTE), rec(uri("/"), uri("local:web"))));
        // the web gateway: a read never connects, so the http addresses below answer through the client constructed here
        Network.Helper.connect(Machine.current().network(), f(GATEWAY));
    }

    @AfterAll
    public static void teardownServer() {
        Machine.current().network().drop(f(GATEWAY));
        Machine.current().network().unlisten(f(BASE_URL));
    }

    @BeforeEach
    public void copyWebData() throws Exception {
        final File src = new File("src/test/resources/web");
        final File dest = new File(WEB_DATA_DIR.toFile(), "web");
        if (dest.exists())
            CommonUtil.deleteDirectory(dest.toPath());
        dest.mkdirs();
        CommonUtil.copyDirectory(src.toPath(), dest.toPath());
    }

    @Test
    public void testResourceAccess() {
        // Read from fsSpace with ?mimeq=application/x-mtron to get rec::T DOM tree.
        // The rec structure from Jsoup.parse() may differ slightly from the old
        // round-tripped HTML path; we verify the key text nodes are reachable.
        final String src = "local:web/index.html?mimeq=application/x-mtron";
        final Rec base = Machine.read(src).asRec();
        assertNotNull(base, "index.html rec should not be null");
        assertFalse(base.at(f("html")).isNoObj(), "rec should have html key");
        // Verify the text content is somewhere in the rec tree
        final String baseStr = base.toString();
        assertTrue(baseStr.contains("a1.b1.c1.text"), "should contain a1.b1.c1.text");
        assertTrue(baseStr.contains("a2.b2.c2.text"), "should contain a2.b2.c2.text");
    }

    @Test
    public void testJsonResourceFields() {
        // Read from fsSpace with ?mimeq=application/x-mtron to get rec::T
        final Rec base = Machine.read("local:web/test.json?mimeq=application/x-mtron").asRec();
        assertNotNull(base, "test.json should be a rec");
        assertEquals((Obj) ObjmtronSerializer.parse("world"), base.at(f("hello")), "hello");
        assertEquals((Obj) ObjmtronSerializer.parse("42"), base.at(f("number")), "number");
        assertEquals((Obj) ObjmtronSerializer.parse("true"), base.at(f("active")), "active");
        assertTrue(base.at(f("nothing")).isNoObj(), "nothing");
        assertEquals((Obj) ObjmtronSerializer.parse("'2024-06-01T12:00:00Z'"), base.at(f("meta/created")), "meta/created");
        assertEquals((Obj) ObjmtronSerializer.parse("99.5"), base.at(f("meta/details/score")), "meta/details/score");
        assertEquals((Obj) ObjmtronSerializer.parse("false"), base.at(f("meta/details/valid")), "meta/details/valid");
        assertEquals((Obj) ObjmtronSerializer.parse("1"), base.at(f("items/0")), "items/0");
        assertEquals((Obj) ObjmtronSerializer.parse("two"), base.at(f("items/1")), "items/1");
        assertEquals((Obj) ObjmtronSerializer.parse("false"), base.at(f("items/2")), "items/2");
        // items/3 is out-of-bounds; returns noobj (not a fail in this path)
        assertTrue(base.at(f("items/3")).isNoObj(), "items/3 should be noobj");
        assertEquals((Obj) ObjmtronSerializer.parse("value"), base.at(f("items/4/deep")), "items/4/deep");
        assertEquals((Obj) ObjmtronSerializer.parse("alpha"), base.at(f("meta/tags/0")), "meta/tags/0");
        assertEquals((Obj) ObjmtronSerializer.parse("beta"), base.at(f("meta/tags/1")), "meta/tags/1");
    }

    @Test
    public void testIndexHTMLRedirect() {
        // Default read returns typed html::"..."
        final Obj idx = Machine.read(BASE_URL + "/index.html");
        assertNotEquals(noobj(), idx);
        assertTrue(idx.test(HTML_TYPE), "should be html::T");
        assertTrue(idx.isStr(), "html::T refines str::T");
        assertEquals(HTML_TID, idx.tid().basePath(), "TID should be HTML_TID");

        final Obj root = Machine.read(BASE_URL + "/");
        assertNotEquals(noobj(), root);

        final Obj bare = Machine.read(BASE_URL);
        assertNotEquals(noobj(), bare);
    }

    @Test
    public void testServerSideRecursion() {
        // a read through the gateway returns typed html::"..."
        assertNotEquals(noobj(), Machine.read(BASE_URL + "/#/"));
        assertNotEquals(noobj(), Machine.read(BASE_URL + "/index.html"));
        assertTrue(Machine.read(BASE_URL + "/index.html").test(HTML_TYPE));
        assertEquals(HTML_TID, Machine.read(BASE_URL + "/index.html").tid().basePath());
        assertEquals(HTML_TID, Machine.read(BASE_URL).tid().basePath());
        assertTrue(Machine.read(BASE_URL).test(HTML_TYPE));

        // Server-side recursion: use fsSpace directly with ?mimeq=application/x-mtron
        // to get rec::T DOM tree and verify text nodes are reachable
        final Rec idxMRec = Machine.read("local:web/index.html?mimeq=application/x-mtron").asRec();
        assertNotNull(idxMRec);
        final String idxStr = idxMRec.toString();
        assertTrue(idxStr.contains("a1.b1.c1.text"), "rec should contain a1.b1.c1.text");
        assertTrue(idxStr.contains("a2.b2.c2.text"), "rec should contain a2.b2.c2.text");
    }

    @Test
    public void testQueryParamsReachTheServerSide() throws Exception {
        // THE CONNECTION URI CARRIES ITS ?q PROCESSORS TO THE SERVER. A RAW jdk http client makes the
        // proof decisive: no client-side space exists to consume the processor, so whatever changes in
        // the response changed on the SERVER, driven solely by the query param. The contract being
        // stated is the handler's: web_httpHandler reads with qprocLess() and spends ?mimeq on the
        // RESPONSE — the processor negotiates the serialization, it never alters the far side's read.
        final java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
        final java.net.http.HttpResponse<String> plain = client.send(
                java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(f(BASE_URL).extend("index.html").toString())).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        final java.net.http.HttpResponse<String> typed = client.send(
                java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(f(BASE_URL).extend("index.html")
                                .q(QCollection.MIMEQ_PATTERN.toString(), MIME.MIMEType.APPLICATION_MTRON.value).toString())).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertTrue(plain.body().contains("<html"), "without a query the route serves the html source");
        final String plainType = plain.headers().firstValue(MIME.MIMEType.VALUE).orElse("");
        final String typedType = typed.headers().firstValue(MIME.MIMEType.VALUE).orElse("");
        assertTrue(typedType.startsWith(MIME.MIMEType.APPLICATION_MTRON.value),
                "?mimeq on the connection uri reached the server and picked the response serializer, got: " + typedType);
        assertNotEquals(plainType, typedType, "the query param changed the server's response content-type");
        assertNotEquals(plain.body(), typed.body(), "the query param changed the server's serialization of the same obj");
    }

    @Test
    public void testFsSpaceDirectRead() {
        final Obj direct = Machine.read("local:web/test.txt");
        assertNotEquals(noobj(), direct, "direct fsSpace read should not be noobj");
        assertTrue(direct.isStr(), "test.txt should be a string, got: " + direct.tid());
    }

    // ===================================================================
    //  POST body: the MIME serialization of the obj, sent verbatim
    // ===================================================================

    /**
     * A json POST used to fail before the client connected: the writer re-parsed the serialized body and called
     * {@code JsonElement.getAsString()} on it, which throws for the JsonObject a rec serializes to. These rows
     * assert the bytes that actually reach the socket, for the structures a body comes in as — a rec (the document), a
     * str already typed json (a document too), and a plain str (a JSON string) — and for the two things a body
     * must survive on the way: a quote inside a <em>value</em> (escaped once, as JSON requires — the document
     * itself is never quoted again) and non-ASCII text (the bytes must not go through a decode/encode pair).
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '~', delimiter = '%', value = {
            "[model=>'laya:en',state=>[message=>\"I want money.\"]]  %  {\"model\":\"laya:en\",\"state\":{\"message\":\"I want money.\"}}",
            "[model=>'laya:en'].as(json::T)                          %  {\"model\":\"laya:en\"}",
            "'a/b'                                                   %  \"a/b\"",
            "[message=>'he said \"money\".']                         %  {\"message\":\"he said \\\"money\\\".\"}",
            "[message=>'caf\u00e9 \u00a55']                          %  {\"message\":\"caf\u00e9 \u00a55\"}",
    })
    void testJsonPostBodyBytes(final String mtron, final String expectedBody) throws Exception {
        final AtomicReference<String> body = new AtomicReference<>();
        final AtomicReference<String> contentType = new AtomicReference<>();
        final HttpServer echo = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        echo.createContext("/decide", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            contentType.set(exchange.getRequestHeaders().getFirst(MIME.MIMEType.VALUE));
            final byte[] out = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        echo.start();
        try {
            final String uri = "http://127.0.0.1:" + echo.getAddress().getPort() + "/decide?mimeq=" + MIME.MIMEType.APPLICATION_JSON.value;
            final Obj response = ObjmtronSerializer.parse("<" + uri + "> -> " + mtron).apply();
            assertFalse(response.isFail(), "POST must reach the server, got: " + response);
            assertEquals(expectedBody, body.get(), "body for " + mtron);
            assertEquals(MIME.MIMEType.APPLICATION_JSON.value, contentType.get(), "content-type for " + mtron);
        } finally {
            echo.stop(0);
        }
    }

    @Test
    public void testFsSpaceDirectReadTypedStr() {
        // .html files default to typed html::T (str refinement)
        final Obj direct = Machine.read("local:web/index.html");
        assertNotEquals(noobj(), direct, "direct fsSpace read should not be noobj");
        assertTrue(direct.isStr(), "html should be a str, got: " + direct.tid());
        assertTrue(direct.test(HTML_TYPE), "should be html::T");
        assertEquals(HTML_TID, direct.tid().basePath());
    }

    /**
     * A SERVER'S METRICS ARE ITS OWN. The socket is an addressable source on its own address ({@code <origin>/#}),
     * instrumented at birth: a served request is a READ there, timed where the handling ran — in the analyzer the
     * socket's own {@code ?analq} holds, never the network's shared one, and read by the socket's registry key.
     */
    @Test
    public void testEachSocketAnswersItsOwnAnalysis() {
        assertNotNull(SERVER, "the http server this class serves through");
        assertNotNull(SERVER.analyzer(), "a socket carries an access analyzer from birth");
        assertNotSame(Machine.current().network().analyzer(), SERVER.analyzer(),
                "and it is the socket's own, not the network's shared one");
        // one request served through the socket
        assertNotEquals(noobj(), Machine.read(BASE_URL + "/index.html"), "the socket serves a request");
        final fURI analysisAddress = f("::net/listener").extend(f(BASE_URL).pathEncoding()).addQ("analq");
        assertTrue(Machine.read(analysisAddress).isRec(), "the socket's analysis is read by its registry key");
        // the response is sent on a socket thread, so the meter may be written a moment after the client returns
        // a timer counts an observation before it adds its nanos, and its max is the last it writes: wait on the max
        for (int waited = 0; waited < 5_000
                && Machine.read(analysisAddress).asRec().at(uri("read")).asRec().at(uri("max")).intValue() <= 0L
                ; waited += 50)
            CommonUtil.sleepThread(50);
        final Rec analysis = Machine.read(analysisAddress).asRec();
        final Rec read = analysis.at(uri("read")).asRec();
        assertTrue(read.at(uri("count")).intValue() >= 1L,
                "the request is a read in the socket's analysis: " + analysis);
        assertTrue(read.at(uri("total")).intValue() > 0L,
                "and the read is timed where the handling ran");
    }

    /**
     * A HTTP SERVER TAKES THE ANALQ ITS CONFIG DECLARES, as every server does (Listener.declare): its cap is the
     * one stated, in place of the analq it is built with
     */
    @Test
    public void testAHttpServerTakesTheAnalqItsConfigDeclares() throws Exception {
        final int port;
        try (final java.net.ServerSocket free = new java.net.ServerSocket(0)) {
            port = free.getLocalPort();
        }
        final studio.phaseshift.metatron.furi.fURI origin = studio.phaseshift.metatron.furi.fURI.Singleton.f("http://127.0.0.1:" + port);
        final studio.phaseshift.metatron.furi.QProc declared = studio.phaseshift.metatron.furi.q.QCollection.analQ(
                studio.phaseshift.metatron.isa.m.type.impl.MRec.rec(studio.phaseshift.metatron.isa.m.type.impl.MUri.uri("read"),
                        studio.phaseshift.metatron.isa.m.type.impl.MType.T(studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis.COUNTER_TID)));
        final studio.phaseshift.metatron.isa.m.mach.type.network.Listener server = httpServer.of(studio.phaseshift.metatron.isa.m.type.impl.MRec.rec(
                studio.phaseshift.metatron.isa.m.type.impl.MUri.uri(studio.phaseshift.metatron.Tokens.ORIGIN), studio.phaseshift.metatron.isa.m.type.impl.MUri.uri(origin),
                studio.phaseshift.metatron.isa.m.type.impl.MUri.uri(studio.phaseshift.metatron.Tokens.QPROC), studio.phaseshift.metatron.isa.m.type.impl.MLst.lst(java.util.List.of(declared))));
        try {
            org.junit.jupiter.api.Assertions.assertSame(declared, server.qs().lstValue().stream()
                    .filter(q -> q instanceof studio.phaseshift.metatron.furi.QProc proc && proc.pattern().equals(studio.phaseshift.metatron.furi.q.QCollection.ANALQ_PATTERN))
                    .findFirst().orElseThrow(), "the declared analq, in place of the one the server is built with");
        } finally {
            studio.phaseshift.metatron.isa.m.mach.type.Machine.current().network().unlisten(origin);
        }
    }
}
