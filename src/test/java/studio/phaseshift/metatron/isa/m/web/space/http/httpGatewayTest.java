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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.web.type.MIME;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.http.httpServer.HTTP_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * THE WEB GATEWAY IS A CLIENT SOMEONE CONSTRUCTED. {@code http_client::[host=><https://#>]} is a peer for every https
 * authority: an https read goes through its {@code from} (a GET over tls) and an https write through its {@code to} (a
 * POST), and a read with no client to go through answers nothing — a read never connects. A client built for one site
 * answers for that site before the wildcard does.
 * <p>
 * The far side is a plain JDK {@link HttpsServer} with the self-signed test certificate ({@link TlsTestKeys}), trusted
 * through the JDK's default context — which Jsoup and HttpClient both take — for the class.
 */
public class httpGatewayTest extends AbstractMetatronTest {

    private static final String GATEWAY = "https://#";
    private static final String LINES = "{\"n\":1}\n".repeat(300000) + "{\"n\":2}\n";
    private static final String MOTTO = "address first, then tls";
    private static final AtomicReference<String> POSTED = new AtomicReference<>();
    /**
     * the header a site's client declares, and what the far side heard of it on the last request that was no read
     */
    private static final String HEARD_NAME = "X-Metatron";
    private static final AtomicReference<String> HEARD = new AtomicReference<>();

    private static HttpsServer far;
    /**
     * another origin, plain http, that a redirect of the far side's sends a read to
     */
    private static HttpServer near;
    private static SSLContext jdkDefault;

    @BeforeAll
    public static void setup() throws Exception {
        InstSet.importInstSet(WEB_ISA_TID);
        jdkDefault = SSLContext.getDefault();
        SSLContext.setDefault(TlsTestKeys.trusting());
        near = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        near.createContext("/heard", httpGatewayTest::heard);
        near.start();
        far = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        far.setHttpsConfigurator(new HttpsConfigurator(httpServer.tls(rec(
                uri(KEYSTORE), uri(TlsTestKeys.keystore().toAbsolutePath().toString()),
                uri(PASS), str(TlsTestKeys.PASS)))));
        far.createContext("/lines.json", exchange -> respond(exchange, MIME.MIMEType.TEXT_PLAIN.value, LINES));
        far.createContext("/large", exchange -> {
            final byte[] block = new byte[65536];
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                for (int i = 0; i < 1024; i++)
                    exchange.getResponseBody().write(block);
                exchange.getResponseBody().write(1);
            }
        });
        far.createContext("/motto", exchange -> respond(exchange, MIME.MIMEType.TEXT_PLAIN.value, MOTTO));
        far.createContext("/decide", exchange -> {
            POSTED.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, MIME.MIMEType.APPLICATION_JSON.value, "{\"ok\":true}");
        });
        far.createContext("/heard", httpGatewayTest::heard);
        // the root is what a client's status asks, with a HEAD
        far.createContext("/", httpGatewayTest::heard);
        // a redirect within the far side's origin, and one to another origin
        far.createContext("/back", exchange -> redirect(exchange, "/heard"));
        far.createContext("/away", exchange -> redirect(exchange, "http://127.0.0.1:" + near.getAddress().getPort() + "/heard"));
        // a server's handler reading the request it serves: its request rec's header entry for X-Metatron
        far.createContext("/request", new HttpRec(new LinkedHashMap<>(), HTTP_HANDLER_TID, null) {
            @Override
            protected void doGet(final HttpExchange exchange) throws IOException {
                final Obj heard = this.buildRequest(exchange).asRec().<Obj>at(uri(HEADER)).asRec().<Obj>at(str("X-metatron"));
                respond(exchange, MIME.MIMEType.TEXT_PLAIN.value, heard.isStr() ? heard.strValue() : "none");
            }
        }::handle);
        far.start();
    }

    @AfterAll
    public static void teardown() {
        Machine.current().network().drop(f(GATEWAY));
        if (null != far)
            far.stop(0);
        if (null != near)
            near.stop(0);
        if (null != jdkDefault)
            SSLContext.setDefault(jdkDefault);
    }

    /**
     * what a request said in its X-Metatron header ('none' when it sent none): a read is answered it, and any other
     * request (a write's POST, a status HEAD) records it and is answered nothing
     */
    private static void heard(final HttpExchange exchange) throws IOException {
        exchange.getRequestBody().readAllBytes();
        final String heard = Optional.ofNullable(exchange.getRequestHeaders().getFirst(HEARD_NAME)).orElse("none");
        if ("GET".equals(exchange.getRequestMethod()))
            respond(exchange, MIME.MIMEType.TEXT_PLAIN.value, heard);
        else {
            HEARD.set(heard);
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        }
    }

    private static void redirect(final HttpExchange exchange, final String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    /**
     * the text a read of the far side's {@code path} answers
     */
    private static String read(final String path) {
        return Machine.read(far() + path).strValue();
    }

    private static void respond(final HttpExchange exchange, final String contentType, final String body) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set(MIME.MIMEType.VALUE, contentType);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String far() {
        return HTTPS + "://127.0.0.1:" + far.getAddress().getPort();
    }

    private static Network network() {
        return Machine.current().network();
    }

    /**
     * a wildcard authority covers the services its pattern matches — a host wildcard any host, a port only that port —
     * and a literal authority covers nothing (an exact match is sameService's)
     */
    @ParameterizedTest
    @CsvSource(value = {
            "http://#                  % http://markorodriguez.com      % true",
            "http://#                  % http://markorodriguez.com:8080 % true",
            "http://#                  % https://markorodriguez.com     % false",
            "https://#                 % https://127.0.0.1:8443         % true",
            "http://+:8777             % http://ginger.local:8777       % true",
            "http://+:8777             % http://ginger.local:8555       % false",
            "http://markorodriguez.com % http://markorodriguez.com      % false",
    }, delimiter = '%')
    void testAWildcardCoversWhatItMatches(final String authority, final String service, final boolean covers) {
        assertEquals(covers, Network.Helper.covers(f(authority), f(service)), authority + " covers " + service);
    }

    @Test
    public void testAReadWithNoClientAnswersNothing() {
        network().drop(f(GATEWAY));
        // A READ NEVER DIALS: no client covers the address, so nothing answers it and no peer is left behind
        checkEquality(LOG, Machine.read(far() + "/motto"), noobj(), true);
        checkEquality(LOG, network().peerOf(f(far())), noobj(), true);
    }

    @Test
    void explicitPlainTextPreservesAllJsonLines() {
        Network.Helper.connect(network(), f(GATEWAY));
        final String text = read("/lines.json?mimeq=text/plain");
        assertEquals(LINES.length(), text.length());
        assertEquals(LINES, text);
    }

    @Test
    void readHttpPartsDirectlyOrFromOneDownload() {
        Network.Helper.connect(network(), f(GATEWAY));
        final byte[] body = "{\"n\":1}\n{\"n\":2}\n".getBytes(StandardCharsets.UTF_8);
        final List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
        far.createContext("/records", exchange -> {
            try (exchange) {
                final String range = exchange.getRequestHeaders().getFirst("Range");
                requests.add(exchange.getRequestURI() + " " + range);
                if (null == range) exchange.getResponseHeaders().set("Content-Type", MIME.MIMEType.APPLICATION_LD_JSON.value);
                if (null == range || exchange.getRequestURI().getPath().endsWith(".jsonld")) {
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } else {
                    final int start = range.equals("bytes=0-7") ? 0 : 8;
                    exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + (start + 7) + (exchange.getRequestURI().getPath().endsWith("bad") ? "/3" : "/16"));
                    exchange.sendResponseHeaders(206, 8);
                    exchange.getResponseBody().write(body, start, 8);
                }
            }
        });
        Machine.evaluate("memspace::[pattern=>/downloads/#,q=>[partq::[=>]]]@::mem/space/downloads");
        try {
            final String endpoint = far() + "/records";
            final Map<Obj, Obj> parts = Machine.evaluate("*<" + endpoint + "?partq=2>").jvmAs();
            assertEquals(List.of("/records null"), requests);
            assertEquals(List.of("{\"n\":1}", "{\"n\":2}"), parts.values().stream().flatMap(part -> part.apply(noobj()).stream())
                    .map(Obj::strValue).toList());
            assertEquals(List.of("/records null", "/records bytes=0-7", "/records bytes=8-15"), requests);
            assertEquals("{\"n\":2}", Machine.read(endpoint + ".jsonld?partq=8-16").stream().findFirst().orElseThrow()
                    .strValue());
            assertTrue(httpClient.get(f(endpoint + "/bad?partq=0-8"), rec()).isFail());
            requests.clear();
            Machine.evaluate("*<" + endpoint + "?mimeq=text/plain>.to(</downloads/data.jsonld>).count()");
            final Map<Obj, Obj> local = Machine.evaluate("*</downloads/data.jsonld?partq=2>").jvmAs();
            assertEquals(List.of("{\"n\":1}", "{\"n\":2}"), local.values().stream().flatMap(part -> part.apply(noobj()).stream())
                    .map(Obj::strValue).toList());
            assertEquals(1, requests.size());
        } finally {
            far.removeContext("/records");
            Machine.current().memory().removeSpace(f("::mem/space/downloads"));
        }
    }

    @Test
    void oversizedTextFailsInsteadOfReturningAPrefix() {
        final Obj result = httpClient.get(f(far() + "/large?mimeq=text/plain"), rec());
        assertTrue(result.isFail() && result.toString().contains("exceeds 67108864"), "oversized text must fail");
    }

    @Test
    void retryTextDownloadAfterAnUnavailableResponse() {
        Network.Helper.connect(network(), f(GATEWAY));
        final var unavailable = new java.util.concurrent.atomic.AtomicBoolean(true);
        far.createContext("/retry.json", exchange -> {
            if (unavailable.getAndSet(false)) {
                try (exchange) {
                    exchange.sendResponseHeaders(503, 4);
                    exchange.getResponseBody().write("busy".getBytes(StandardCharsets.UTF_8));
                }
            } else respond(exchange, MIME.MIMEType.TEXT_PLAIN.value, MOTTO);
        });
        try {
            final String cache = "from(download).else(*<" + far() + "/retry.json?mimeq=text/plain>.to(download)).count()";
            checkCodeParseApply(LOG, cache, "0");
            checkEquality(LOG, Machine.read("download"), noobj(), true);
            checkCodeParseApply(LOG, cache, "1");
            checkEquality(LOG, Machine.read("download"), str(MOTTO), true);
        } finally {
            far.removeContext("/retry.json");
        }
    }

    @Test
    public void testTheGatewayIsAPeer() {
        Network.Helper.connect(network(), f(GATEWAY));
        final Obj gateway = network().peer(f(GATEWAY).pathEncoding());
        assertFalse(gateway.isNoObj(), "the constructed gateway should be a peer");
        checkEquality(LOG, uri(Network.Helper.originOf(gateway)), uri(f(GATEWAY)), true);
        // a wildcard host names no one server to ask: the gateway is live
        assertTrue(Network.Helper.online(gateway), "the gateway should read live");
        // and it covers the far side, whose origin no client was built for
        assertSame(gateway, network().peerOf(f(far())), "the gateway should answer for an https origin");
    }

    /**
     * the boots' written form: a client constructed from mtron with a wildcard host registers itself as the gateway peer
     */
    @Test
    public void testTheBootsWrittenFormConstructsTheGateway() {
        final fURI web = f("http://#");
        try {
            checkCodeEvaluate(LOG, "http_client::[host=><http://#>]", "noobj", "noobj");
            final Obj gateway = network().peer(web.pathEncoding());
            assertFalse(gateway.isNoObj(), "the constructed client should be a peer");
            assertSame(gateway, network().peerOf(f("http://markorodriguez.com")), "it should cover every http origin");
        } finally {
            network().drop(web);
        }
    }

    @Test
    public void testReadsHttpsThroughTheGateway() {
        Network.Helper.connect(network(), f(GATEWAY));
        final Obj motto = Machine.read(far() + "/motto");
        assertTrue(motto.isStr(), "the read should reach the tls server through the gateway, got: " + motto);
        assertEquals(MOTTO, motto.strValue());
    }

    @Test
    public void testWritesHttpsThroughTheGateway() {
        Network.Helper.connect(network(), f(GATEWAY));
        POSTED.set(null);
        final Obj written = ObjmtronSerializer.parse("<" + far() + "/decide?mimeq=" + MIME.MIMEType.APPLICATION_JSON.value + "> -> [verdict=>'tls']").apply();
        assertFalse(written.isFail(), "the post should reach the tls server through the gateway, got: " + written);
        assertEquals("{\"verdict\":\"tls\"}", POSTED.get());
    }

    /**
     * A SITE'S CLIENT ANSWERS BEFORE THE GATEWAY, WITH ITS HEADERS: built for one site from the mtron written form, the client
     * sends the headers that site needs with its every request (the read's GET, the write's POST, the HEAD its status
     * asks), a server's handler reads them in its request rec under header, a redirect within the site keeps them and one
     * to another origin goes without them, and the gateway, once the site's client is gone, sends none of them.
     */
    @Test
    public void testASiteClientAnswersBeforeTheGateway() {
        Network.Helper.connect(network(), f(GATEWAY));
        final fURI site = f(far());
        ObjmtronSerializer.parse("http_client::[host=><" + far() + ">,header=>['" + HEARD_NAME + "'=>'site']]").apply();
        try {
            final Obj member = network().peerOf(site);
            checkEquality(LOG, uri(Network.Helper.originOf(member)), uri(Network.Helper.serviceOf(site)), true);
            // the headers are the client's own state, kept in its rec
            checkEquality(LOG, member.asRec().<Obj>at(uri(CLIENT)).asRec().<Obj>at(uri(HEADER)), rec(str(HEARD_NAME), str("site")), true);
            checkEquality(LOG, str(read("/motto")), str(MOTTO), true);
            checkEquality(LOG, str(read("/heard")), str("site"), true);
            HEARD.set(null);
            final Obj written = ObjmtronSerializer.parse("<" + far() + "/heard?mimeq=" + MIME.MIMEType.APPLICATION_JSON.value + "> -> [verdict=>'tls']").apply();
            checkEquality(LOG, bool(written.isFail()), bool(false), true);
            checkEquality(LOG, str(String.valueOf(HEARD.get())), str("site"), true);
            HEARD.set(null);
            checkEquality(LOG, bool(Network.Helper.online(member)), bool(true), true);
            checkEquality(LOG, str(String.valueOf(HEARD.get())), str("site"), true);
            checkEquality(LOG, str(read("/request")), str("site"), true);
            checkEquality(LOG, str(read("/back")), str("site"), true);
            checkEquality(LOG, str(read("/away")), str("none"), true);
        } finally {
            network().drop(site);
        }
        checkEquality(LOG, uri(Network.Helper.originOf(network().peerOf(site))), uri(f(GATEWAY)), true);
        checkEquality(LOG, str(read("/heard")), str("none"), true);
    }
}
