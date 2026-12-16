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

package studio.phaseshift.metatron.isa.m.web.space.ws;

import java.net.URI;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.space.PortalSpace;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_PUB_TID;
import static studio.phaseshift.metatron.Tokens.ID;
import static studio.phaseshift.metatron.Tokens.ORIGIN;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * {@code wsServer}'s route dispatch, the ws twin of {@code httpRouteLadderTest}.
 * <p>
 * A connection takes the most specific route of every machine sharing the socket ({@code Listener#route}: whole
 * segments, {@code +} and {@code #} wildcards) and is served as the machine whose route it took. The route's value
 * is resolved through {@code webHelper.align} → {@code Machine.read}; an {@code mcp_server} type is materialized,
 * and a value that is neither a portal, an mcp server nor a handler {@code Type} is refused with
 * {@code "websocket handler type required"}.
 * <p>
 * The lanes characterized here:
 * <ul>
 *   <li>{@code /mcp} — an {@code mcp_server} type is materialized and wrapped in {@code mcp_wsHandler}, so a
 *   json-rpc request over the socket gets a json-rpc reply;</li>
 *   <li>{@code /mtron} — a handler {@code Type} with a constructor is built per connection, so an mtron
 *   expression sent over the socket evaluates and returns. This lane exists only on ws, and it also re-verifies
 *   that {@code WS_MTRON_HANDLER_TYPE}'s re-parenting onto {@code mtron::T} left it constructible;</li>
 *   <li>{@code /portal} — a {@code PortalSpace} serves one session record per connection, its renderers pinned,
 *   its cards bound to their subscriptions, and its snapshots restored by name.</li>
 * </ul>
 * Runs on the standard ws integration scaffolding (ephemeral port, settled server, latched client), so it never
 * collides with a running server.
 */
@Timeout(60)
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
class wsRouteLadderTest extends AbstractWebSocketServerIntegrationTest {

    private static final String INITIALIZE =
            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}";

    @Override
    protected Listener createWSServer() {
        studio.phaseshift.metatron.isa.m.sys.space.fsSpace.of(java.nio.file.FileSystems.getDefault(),
                rec("pattern", uri("cardfs:#"), "route", rec(uri("cardfs:"), uri(java.nio.file.Path.of("").toAbsolutePath().toString()))),
                f("~::mem/space/fs/cards"));
        final PortalSpace portal = Machine.evaluate("portal::[pattern=></portal/#>,"
                + "library=>[js=></portal/js/cards/panels.js>],"
                + "route=>[</portal/js/cards/panels.js>=><cardfs:docs/website/js/ui/mtron-obj-panels.js>,"
                + "</portal/js/cards>=><cardfs:boot/space/web/cards>]]@~::mem/space/portal").as();
        return wsServer.of(rec(mutableMap(
                uri(ORIGIN), uri(f("ws://127.0.0.1:" + generatePort())),
                uri(ROUTE), rec(
                        uri(f("/mcp")), uri(f("mcp_mtron")),
                        uri(f("/portal")), uri(portal.vid()),
                        uri(f("/mtron")), uri(f("mtron_ws"))))));
    }

    @Test
    void testNativeClientReadsTuiRendererAndReleasesItsBranch() {
        final PortalSpace portal = Machine.read(f("~::mem/space/portal")).as();
        final var updates = new java.util.concurrent.atomic.AtomicInteger();
        final PortalSpace.Client client = new PortalSpace.Client() {
            public void changed() { updates.incrementAndGet(); }
            public void close() { }
        };
        Machine.write(f("/portal/tui/cards/counter"), str("counter widget"));
        Machine.write(f("/portal/card/m/demo/counter"), rec("tui", uri("/portal/tui/cards/counter")));
        final var session = portal.connect(f("/portal"), client);
        try {
            assertEquals("counter widget", Machine.read(session.extend("renderer")).asRec().jvm().get(uri("/m/demo/counter")).asRec().at("tui").strValue());
            Machine.write(session.extend("page"), rec("title", str("TUI"), "layout", lst()));
            assertEquals(1, updates.get());
        } finally {
            portal.disconnect(session, client);
        }
        assertTrue(Machine.read(session).isNoObj());
    }

    @Test
    void testSnapshotsRequireKnownRenderersAndSessionsOverridePrefixRoutes() {
        Machine.evaluate("memspace::[pattern=></catalog/#>]@~::mem/space/catalog");
        final PortalSpace portal = Machine.evaluate("portal::[pattern=></desk/#>,route=>[</desk>=></catalog>]]@~::mem/space/desk").as();
        final PortalSpace.Client client = new PortalSpace.Client() {
            public void changed() { }
            public void close() { }
        };
        final var request = f("/desk");
        portal.write(f("/desk/card/demo"), rec("js", uri("/catalog/module")));
        Machine.write(f("/catalog/module"), str("first"));
        final var session = portal.connect(request, client);
        portal.write(session.extend("page"), rec("title", str("saved"), "layout", lst()));
        assertEquals("saved", portal.read(session.extend("page/title")).strValue());
        portal.write(f("/desk/snapshot/demo"), portal.read(session));
        portal.disconnect(session, client);
        Machine.write(f("/catalog/module"), str("second"));
        final var restored = portal.connect(request.q("snapshot", "demo"), client);
        assertEquals("first", portal.read(restored.extend("renderer/demo/js")).strValue());
        portal.disconnect(restored, client);
        portal.write(f("/desk/snapshot/demo/renderer/demo/js"), str("unregistered"));
        assertThrows(studio.phaseshift.metatron.util.MTronException.class, () -> portal.connect(request.q("snapshot", "demo"), client));
        assertTrue(portal.read(session).isNoObj());
    }

    @Test
    void testSubscriptionDeliveryStopsAfterOneForwardAndAfterRemoval() throws InterruptedException {
        final PortalSpace portal = Machine.evaluate("portal::[pattern=></feed/#>,q=>[subq::[=>]]]@~::mem/space/feed").as();
        final PortalSpace.Client client = new PortalSpace.Client() {
            public void changed() { }
            public void close() { }
        };
        final var request = f("/feed");
        final var first = portal.connect(request, client);
        final var second = portal.connect(request, client);
        assertFalse(first.equals(second));
        assertTrue(first.name().matches("[0-9a-f]{5}"), first.toString());
        final var feed = f("/feed/#?subq");
        try {
            final var page = rec("layout", lst(rec("vid", uri(feed))));
            portal.write(first.extend("page"), page);
            portal.write(second.extend("page"), page);
            final var callbacks = Machine.read(feed).lstValue().stream()
                    .map(sub -> sub.asRec().atDirect("code").asInst()).toList();
            assertEquals(2, callbacks.size());
            final var key = portal.read(first.extend("card")).asRec().elements().findFirst().orElseThrow().first().uriValue();
            final var firstValue = first.extend("card").extend(key).extend("value");
            final var secondValue = second.extend("card").extend(key).extend("value");
            final var origin = first.extend("message");
            final var delivered = new CountDownLatch(2);
            final var repeated = new CountDownLatch(1);
            final Set<studio.phaseshift.metatron.furi.fURI> recipients = ConcurrentHashMap.newKeySet();
            Machine.write(feed, instLambda((event, inst) -> {
                final var at = event.lstValue().getFirst().uriValue();
                if (!firstValue.equals(at) && !secondValue.equals(at)) return noobj();
                final var value = event.lstValue().getLast();
                if (!SUBQ_PUB_TID.equals(value.tid().basePath())) return noobj();
                if (origin.equals(value.lstValue().getFirst().uriValue())) {
                    if (recipients.add(at)) delivered.countDown();
                    else repeated.countDown();
                } else if (SUBQ_PUB_TID.equals(value.lstValue().getLast().tid().basePath())) repeated.countDown();
                return noobj();
            }));
            Machine.write(origin, str("hello"));
            assertTrue(delivered.await(10, TimeUnit.SECONDS), recipients.toString());
            assertFalse(repeated.await(500, TimeUnit.MILLISECONDS), "a delivery to a card was forwarded again");
            portal.write(first.extend("page"), rec("layout", lst()));
            portal.write(second.extend("page"), rec("layout", lst()));
            // A callback already queued before removal may still run.
            final var publication = lst(List.of(uri(origin), str("queued")), SUBQ_PUB_TID, null);
            callbacks.forEach(callback -> callback.apply(publication));
            assertTrue(portal.read(firstValue.retract(1)).isNoObj());
            assertTrue(portal.read(secondValue.retract(1)).isNoObj());
        } finally {
            portal.disconnect(first, client);
            portal.disconnect(second, client);
            Machine.write(feed, noobj());
        }
    }

    /**
     * A SESSION NAMES THE PAGE IT OPENED ON: the portal's default page is copied into the session as its page, and the
     * session keeps the address it was copied from, which the browser offers when the page is saved, so it never
     * guesses a page's address from a scheme. An address that holds no page yet is named all the same, with no page
     * copied: it is where the first save writes one.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "/pages/home    % 'home'",
            "/pages/nowhere % noobj",
    })
    void testASessionNamesThePageItOpenedOn(final String opened, final String title) {
        Machine.write(f("/pages/home"), rec("title", str("home"), "layout", lst()));
        final PortalSpace portal = Machine.evaluate("portal::[pattern=></opened/#>,default_page=><" + opened.trim() + ">]@~::mem/space/opened").as();
        final PortalSpace.Client client = new PortalSpace.Client() {
            public void changed() { }
            public void close() { }
        };
        final fURI session = portal.connect(f("/opened"), client);
        try {
            checkEquality(LOG, uri(Machine.read(session.extend("default_page")).uriValue()), uri(f(opened.trim())), true);
            checkEquality(LOG, Space.Helper.strip(Machine.read(session.extend("page").extend("title"))), ObjmtronSerializer.parse(title.trim()), true);
        } finally {
            portal.disconnect(session, client);
            Machine.write(f("~::mem/space/opened"), noobj());
        }
    }

    @Test
    void testPortalSessionsPinTheirRenderer() throws Exception {
        Machine.write(f("/portal/module"), str("first"));
        Machine.write(f("/portal/card"), rec("counter", rec("js", uri("/portal/module"))));
        connectToServer("/portal");
        final String address = ObjmtronSerializer.parse(awaitResponse()).uriValue().toString();
        assertTrue(sendAndReceive("*<" + address + "/renderer/counter/js>").contains("first"));
        Machine.write(f("/portal/module"), str("second"));
        assertTrue(sendAndReceive("*<" + address + "/renderer/counter/js>").contains("first"));
        this.webSocket.sendClose(1000, "test complete").join();
        connectToServer("/portal");
        final String next = ObjmtronSerializer.parse(awaitResponse()).uriValue().toString();
        assertTrue(sendAndReceive("*<" + next + "/renderer/counter/js>").contains("second"));
    }

    @Test
    void testConsoleWritesSessionPageAndSnapshotsIt() throws Exception {
        final var frames = new LinkedBlockingQueue<String>();
        final var opened = new java.util.concurrent.CompletableFuture<String>();
        final var socket = this.httpClient.newWebSocketBuilder().buildAsync(
                URI.create("ws://" + this.wsHost + ":" + this.wsPort + "/portal"),
                new WebSocket.Listener() {
                    private final StringBuilder message = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(final WebSocket peer,
                                                                           final CharSequence data, final boolean last) {
                        this.message.append(data);
                        if (last) {
                            final String frame = this.message.toString();
                            this.message.setLength(0);
                            if (frame.contains("reply(")) {
                                frames.add(frame);
                                final var reply = ObjmtronSerializer.parse(frame).asInst();
                                peer.sendText("true@<" + reply.arg(1).uriValue() + ">", true);
                            } else opened.complete(frame);
                        }
                        peer.request(1);
                        return null;
                    }
                }).join();
        final String id;
        try {
            final String root = ObjmtronSerializer.parse(opened.get(10, TimeUnit.SECONDS)).uriValue().toString();
            Machine.write(f(root + "/page"), rec("title", str("operations"), "layout",
                    lst(rec("tid", uri("/m/int"), "vid", uri("counter")), rec("tid", uri("/m/int"), "vid", uri("counter")))));
            final String frame = frames.poll(10, TimeUnit.SECONDS);
            assertNotNull(frame, "the existing to() override must reach the browser");
            assertTrue(frame.contains("/session"), frame);
            // A CARD'S RECORD IS NAMED BY THE ID ITS SESSION MINTED INTO THE PAGE, a short uri: two cards on one vid
            // are two records
            final List<String> ids = Machine.read(f(root + "/page/layout")).lstValue().stream()
                    .map(card -> card.asRec().<Obj>atDirect(ID)).map(card -> card.isUri() ? card.uriValue().toString() : "no id").toList();
            assertEquals(2, ids.stream().filter(name -> name.matches("[0-9a-f]{5}")).distinct().count(), "two minted ids: " + ids);
            id = ids.getFirst();
            assertEquals("counter", Machine.read(f(root + "/card/" + id + "/vid")).uriValue().toString());
            Machine.write(f(root + "/card/" + id + "/value"), str("42"));
            assertEquals("42", Machine.read(f(root + "/card/" + id + "/value")).strValue());
            Machine.write(f("/portal/snapshot/operations"), Machine.read(f(root)));
        } finally {
            socket.sendClose(1000, "done").join();
        }
        connectToServer("/portal?snapshot=operations");
        final String next = ObjmtronSerializer.parse(awaitResponse()).uriValue().toString();
        final String restored = sendAndReceive("*<" + next + "/card/" + id + "/value>");
        assertTrue(restored.contains("42"), "a snapshot keeps the page's ids, so a card keeps its record: " + restored);
    }

    @Test
    void testPortalBrowserSubscribesThroughTheSession() throws Exception {
        Machine.write(f("/portal/card"), rec(uri("/m/web/portal_page/hello"), rec("js", uri("/portal/js/cards/hello.js"))));
        Machine.evaluate("memspace::[pattern=></events/#>,q=>[subq::[=>]]]@~::mem/space/events");
        final Process peer = new ProcessBuilder("node", "src/test/js/portal_session_peer.mjs",
                "ws://" + this.wsHost + ":" + this.wsPort + "/mtron").redirectErrorStream(true).start();
        try {
            assertTrue(peer.waitFor(25, TimeUnit.SECONDS));
            assertEquals(0, peer.exitValue(), new String(peer.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        } finally {
            peer.destroyForcibly();
        }
    }

    /**
     * The inherited 5s latch is marginal for this class: the {@code /mcp} lane materializes an {@code mcp_server}
     * on the first connection, and under a loaded container (a batch of a dozen classes) that has been observed to
     * cross 5s — which surfaces as a null response and an NPE on {@code response.contains(...)}, not as anything
     * that names the cause. Observed once, at 5.016s, passing in isolation; the http integration base allows 10s
     * for the same reason.
     */
    @Override
    protected int getWsTimeoutSeconds() {
        return 15;
    }

    /**
     * an mcp_server type is materialized and wrapped in mcp_wsHandler
     */
    @Test
    void testMcpLaneHandshakes() throws Exception {
        connectToServer("/mcp");
        final String response = sendAndReceive(INITIALIZE);
        assertTrue(response.contains("protocolVersion"), response);
    }

    /**
     * a handler Type with a constructor is built per connection: mtron expressions evaluate
     */
    @Test
    void testMtronLaneEvaluates() throws Exception {
        connectToServer("/mtron");
        assertEquals("3", sendAndReceive("1.plus(2)"));
    }
}
