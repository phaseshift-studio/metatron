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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.mach.type.network.NetworkSupervisor;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_DATETIME_TID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.EVAL_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * PEER SUPERVISION AND ADDRESSING, OVER LIVE SOCKETS — connection on creation, destruction on deletion, and everything
 * between kept true. A member sits at its connect's own path ({@code ~::net/peer/ws/localhost/<port>/mtron}), one per
 * API: it is read and deleted there, and connecting the same API again replaces it. {@code NetworkWireScriptTest} asserts what a connected connection CARRIES; this suite asserts what happens to
 * it when it breaks: a far side that goes away is a failure (the peer stays listed, offline, and is reconnected in
 * place), until recovery or exhaustion. The owner's hang-up retracts it immediately.
 * <p>
 * The far side is this JVM's own machine behind a real websocket, so a server can be stopped and started again ON
 * THE SAME PORT — which is exactly a peer restarting.
 *
 * <pre>
 *   [RESERVE a]             allocate a port with nothing listening yet; binds {{a}} = ws://localhost:port, {{a_port}}
 *   [WS_SERVER a]           RESERVE a, then serve /mtron and /eval (two APIs of one service) on it
 *   [WS_SERVER_STOP a]      close a's server: the far side goes away
 *   [WS_SERVER_START a]     serve /mtron on a's port again: the far side comes back
 *   [AWAIT_PEERS n]         wait until this machine holds exactly n peers
 *   [AWAIT_ONLINE uri]      wait until the peer for uri's service is online (a reconnect has the backoff cap to connect)
 *   [AWAIT_OFFLINE uri]     wait until the peer for uri's service is listed and offline
 *   [HANG_UP uri]           the owner's close of that peer's client
 *   [HOLD uri name]         keep that peer's client (and this level) under a name, to watch it from elsewhere
 *   [PROBE_PEERS]           /m/networkProbe/peers      = how many peers this machine holds
 *   [PROBE_ONLINE uri]      /m/networkProbe/online     = is the peer for uri online
 *   [PROBE_HELD name]       /m/networkProbe/connected, hungup, supervised = the held client's link and its level
 *   [PROBE_STATUS]          /m/networkProbe/status     = the kind the status method reports for the first peer
 *   [NETWORK_CLEAR]         disconnect every peer and close every server
 * </pre>
 */
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
public class NetworkSupervisorScriptTest extends AbstractMetatronTest {

    private static final fURI PROBE = f("/m/networkProbe");
    /**
     * longer than the backoff cap, so an awaited reconnect is always given its next attempt
     */
    private static final long AWAIT_LINK_MS = NetworkSupervisor.BACKOFF_MAX_MS + 5_000L;

    private final Map<String, Integer> ports = new LinkedHashMap<>();
    private final Map<String, Listener> servers = new LinkedHashMap<>();
    private final Map<String, Obj> held = new LinkedHashMap<>();
    private final Map<String, Network> heldLevels = new LinkedHashMap<>();
    /**
     * a fresh space vid for every server start, so a restart never collides with the one it replaces
     */
    private int generation = 0;

    @BeforeAll
    public static void importWeb() {
        InstSet.importInstSet(WEB_ISA_TID);
        // the scripts' store: a space must CLAIM /t/peer/# or the far side's localized read has nowhere to resolve
        final boolean booting = BootLoader.BOOTING;
        BootLoader.BOOTING = true;
        try {
            Machine.current().memory().addSpace(memSpace.of(rec(uri(PATTERN), uri("/t/peer/#")), f("/t/peer")));
        } finally {
            BootLoader.BOOTING = booting;
        }
    }

    private Network network() {
        return Machine.current().network();
    }

    private Obj peer(final String address) {
        return this.network().peerOf(Network.Helper.serviceOf(f(address)));
    }

    private Obj client(final String address) {
        final Obj peer = this.peer(address);
        if (!peer.isRec())
            fail("no peer for " + address + " among " + this.network().peers());
        return peer.asRec().atDirect(uri(CLIENT));
    }

    @Override
    protected Map<String, Directive> directives() {
        final Map<String, Directive> all = new LinkedHashMap<>();
        all.put("RESERVE", args -> this.reserve(args[0]));
        all.put("WS_SERVER", args -> {
            this.reserve(args[0]);
            this.start(args[0]);
        });
        all.put("WS_SERVER_STOP", args -> CommonUtil.close(this.servers.remove(args[0])));
        all.put("WS_SERVER_START", args -> this.start(args[0]));
        all.put("AWAIT_PEERS", args -> this.await("peers == " + args[0], 5_000L,
                () -> this.network().peers().elements().count() == Long.parseLong(args[0])));
        all.put("AWAIT_ONLINE", args -> this.await(args[0] + " online", AWAIT_LINK_MS,
                () -> Network.Helper.online(this.peer(args[0]))));
        all.put("AWAIT_OFFLINE", args -> this.await(args[0] + " offline", AWAIT_LINK_MS,
                () -> this.peer(args[0]).isRec() && !Network.Helper.online(this.peer(args[0]))));
        all.put("AWAIT_RETRYING", args -> this.await("retrying " + args[0], AWAIT_LINK_MS,
                () -> Machine.read(f("~::net/supervisor/retrying").extend(f(args[0]).pathEncoding())).isRec()));
        all.put("AWAIT_RETRY_CLEARED", args -> this.await("cleared retry for " + args[0], AWAIT_LINK_MS,
                () -> Machine.read(f("~::net/supervisor/retrying").extend(f(args[0]).pathEncoding())).isNoObj()));
        all.put("HANG_UP", args -> CommonUtil.close(this.client(args[0])));
        all.put("HOLD", args -> {
            this.held.put(args[1], this.client(args[0]));
            this.heldLevels.put(args[1], this.network());
        });
        all.put("PROBE_PEERS", args -> this.probe("peers", jnt(this.network().peers().elements().count())));
        all.put("PROBE_ONLINE", args -> this.probe("online", bool(Network.Helper.online(this.peer(args[0])))));
        all.put("PROBE_HELD", args -> {
            final Network.Link link = (Network.Link) this.held.get(args[0]);
            this.probe("connected", bool(link.connected()));
            this.probe("hungup", bool(link.hungUp()));
            // supervised = the level's filed supervisor rec is live (~::net/supervisor), read through the level's own
            // access point rather than the static registry
            this.probe("supervised", bool(this.heldLevels.get(args[0]).read(f(SUPERVISOR)) instanceof NetworkSupervisor supervisor && supervisor.supervising()));
        });
        // the status METHOD, applied to this level the way `*::net/status` applies it
        all.put("PROBE_STATUS", args -> {
            final Obj first = this.network().status(this.network()).stream().findFirst().orElse(noobj());
            final Obj status = first.isRec() ? first.asRec().at(uri(STATUS)) : noobj();
            this.probe("status", status.isRec() ? status.asRec().at(uri(KIND)) : noobj());
        });
        all.put("NETWORK_CLEAR", args -> this.clear());
        return all;
    }

    private void reserve(final String name) {
        final int port = generatePort();
        this.ports.put(name, port);
        this.bind(name, "ws://localhost:" + port);
        this.bind(name + "_port", String.valueOf(port));
    }

    private void start(final String name) {
        final int port = this.ports.get(name);
        this.servers.put(name, wsServer.of(rec(
                uri(NAME), uri("supervision-" + name),
                uri(ORIGIN), uri("ws://localhost:" + port),
                // two APIs of one service, so a script can connect both and see two members
                uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString()),
                        uri("/eval"), uri(WS_MTRON_HANDLER_TID.toString()))
        )));
        CommonUtil.sleepThread(300);
    }

    private void clear() {
        this.network().peers().keys().map(Obj::uriValue).toList().forEach(key -> this.network().drop(key));
        this.servers.values().forEach(CommonUtil::close);
        this.servers.clear();
        this.held.clear();
        this.heldLevels.clear();
    }

    @AfterEach
    public void cleanup() {
        // a script that failed inside a pushed frame must not leave the next one standing there
        this.resetToRoot();
        this.clear();
    }

    private void probe(final String name, final Obj value) {
        Machine.write(PROBE.extend(name), value);
    }

    /**
     * A bounded wait for a condition a reconnect or a close is still settling into — the script waits rather than
     * racing, and fails in the condition's own words rather than with a timeout stack.
     */
    private void await(final String what, final long ms, final BooleanSupplier condition) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean())
                return;
            Thread.sleep(50);
        }
        fail("timed out awaiting " + what + " (peers " + this.network().peers() + ")");
    }

    /**
     * A FAR SIDE THAT GOES AWAY IS A FAILURE, NOT A HANG-UP: the peer stays listed, offline, while the supervisor
     * reconnects it — and when the far side comes back on the same port the same one peer is online again, carrying
     * reads, with no second socket and nothing re-declared.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[STATE] </t/peer/x> -> 42",
            "*<{{a}}/t/peer/x> % 42                        [-- the wire answers --]",
            "[WS_SERVER_STOP a]",
            "[AWAIT_OFFLINE {{a}}]                         [-- the far side went away: the link is down --]",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 1                    [-- a failure, not a hang-up: the peer stays listed --]",
            "[AWAIT_RETRYING {{a}}/mtron]",
            "[WS_SERVER_START a]",
            "[AWAIT_ONLINE {{a}}]                          [-- the supervisor reconnected it, in place --]",
            "[AWAIT_RETRY_CLEARED {{a}}/mtron]",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 1                    [-- the same one peer, never a second --]",
            "*<{{a}}/t/peer/x> % 42                        [-- and the wire answers again --]"
    })
    public void testAFarSideRestartIsReconnected() {
    }

    @Test
    public void testAnExhaustedWebSocketLeavesPeerPrefixAndRoster() throws Exception {
        this.reserve("lost");
        this.start("lost");
        final fURI endpoint = f("ws://localhost:" + this.ports.get("lost") + "/mtron");
        final fURI alias = f("ws://127.0.0.1:" + endpoint.port() + "/mtron");
        final fURI other = f("ws://localhost:" + endpoint.port() + "/eval");
        final fURI http = f("http://127.0.0.1:" + endpoint.port() + "/mtron");
        final Obj previousRoster = Machine.read(Network.ROOT_ROSTER);
        final fURI row = Network.ROOT_ROSTER.extend("machine/supervision_test");
        try {
            Network.Helper.connect(this.network(), endpoint, wsServer.WS_CLIENT_TID);
            final Network.Link link = (Network.Link) this.client(endpoint.toString());
            assertTrue(link.connected(), "the peer is established before the outage");
            this.network().registerPrefix(f("//lost"), alias);
            this.network().registerPrefix(f("//http"), http);
            this.network().registerPrefix(f("//other"), other);
            Machine.write(Network.ROOT_ROSTER, this.network().roster().at(uri("machine/supervision_test"),
                    rec(uri(MTRON), rec(uri("ws"), objs(uri(alias), uri(other))))));
            assertEquals(java.util.Set.of(alias, other),
                    java.util.Set.copyOf(Network.Helper.listed(this.network()).get(uri("supervision_test"))));
            CommonUtil.close(this.servers.remove("lost"));
            this.await("the exhausted websocket to leave the peer map", 45_000L,
                    () -> this.network().peer(endpoint.pathEncoding()).isNoObj()
                            && endpoint.equals(Machine.read(f("~::net/supervisor/last/drop/peer")).orElse(uri("pending")).uriValue()));
            assertTrue(link.hungUp(), "the exhausted connection is closed");
            assertEquals(noobj(), Machine.read(f("~::net/prefix/lost")));
            assertEquals(other, Machine.read(f("~::net/prefix/other")).uriValue());
            assertEquals(http, Machine.read(f("~::net/prefix/http")).uriValue());
            assertEquals(other, Machine.read(row.extend("mtron/ws")).uriValue());
        } finally {
            this.network().unregisterPrefix(f("//lost"));
            this.network().unregisterPrefix(f("//http"));
            this.network().unregisterPrefix(f("//other"));
            Machine.write(Network.ROOT_ROSTER, previousRoster);
        }
    }

    @Test
    public void testChildExpiryPreservesTheParentsReachInTheSharedRoster() throws Exception {
        this.reserve("shared");
        this.start("shared");
        final fURI endpoint = f("ws://localhost:" + this.ports.get("shared") + "/mtron");
        final Obj previousRoster = Machine.read(Network.ROOT_ROSTER);
        final Network parent = this.network();
        try {
            final Machine child = Machine.current().push(f("~::expiry::"));
            try {
                final Network network = child.network();
                NetworkSupervisor.watch(network, jnt(0));
                network.registerPrefix(f("//lost"), endpoint);
                final VirtualThread supervisor = Machine.read(f("~/sys/thread/supervisor_thread")).as();
                final Network.Link live;
                synchronized (Network.ROOT_ROSTER) {
                    network.index(new DownLink(endpoint));
                    // The child has retracted its own peer and is waiting for our roster publication.
                    this.await("child expiry to reach the shared roster", 5_000L, () ->
                            network.peer(endpoint.pathEncoding()).isNoObj()
                                    && supervisor.javaThread().getState() == Thread.State.BLOCKED);
                    Machine.current(parent.machine());
                    try {
                        Network.Helper.connect(parent, endpoint, wsServer.WS_CLIENT_TID);
                        live = (Network.Link) this.client(endpoint.toString());
                        Machine.write(Network.ROOT_ROSTER, parent.roster().at(uri("machine/shared"),
                                rec(uri(MTRON), rec(uri("ws"), uri(endpoint)))));
                    } finally {
                        Machine.current(child);
                    }
                }
                this.await("child supervisor to record exhaustion", 5_000L,
                        () -> network.read(f("supervisor/last/drop")).isRec());
                assertEquals(noobj(), network.peer(endpoint.pathEncoding()));
                assertEquals(noobj(), network.read(f("prefix/lost")));
                assertEquals(endpoint, Machine.read(Network.ROOT_ROSTER.extend("machine/shared/mtron/ws")).uriValue());
                assertTrue(live.connected(), "the parent still owns an open connection");
            } finally {
                child.pop();
            }
        } finally {
            Machine.write(Network.ROOT_ROSTER, previousRoster);
        }
    }

    @Test
    public void testSupervisorReportsTheStateOfItsThread() throws Exception {
        final Network network = this.network();
        NetworkSupervisor.watch(network);
        final NetworkSupervisor supervisor = network.read(f(SUPERVISOR)).as();
        final VirtualThread thread = Machine.read(f("~/sys/thread/supervisor_thread")).as();
        final fURI status = f("~::net/supervisor/status");
        final fURI check = f("~::net/supervisor/last/check");
        try {
            this.await("first supervisor check", 5_000L, () -> MATH_DATETIME_TID.equals(Machine.read(check).tid()));
            thread.pause();
            this.await("paused supervisor", 5_000L, () -> f(PAUSE).equals(Machine.read(status).uriValue()));
            final Obj pausedAt = Machine.read(check);
            CommonUtil.sleepThread(2 * NetworkSupervisor.TICK_MS);
            assertEquals(pausedAt, Machine.read(check));
            thread.resume();
            this.await("supervisor resumed checking", 5_000L, () ->
                    f(RUN).equals(Machine.read(status).uriValue()) && !pausedAt.equals(Machine.read(check)));
        } finally {
            NetworkSupervisor.release(network);
        }
        this.await("stopped supervisor", 5_000L, () -> uri(STOP).equals(supervisor.at(STATUS)));
    }

    @Test
    public void testEachFailedReconnectCountsOnce() throws Exception {
        final fURI host = f("loop://unreachable");
        final DownLink link = new DownLink(host);
        NetworkSupervisor.release(this.network());
        ScopedValue.where(Tracer.Helper.DEADLINE, System.currentTimeMillis() + 100L)
                .run(() -> this.network().index(link));
        try {
            assertTrue(link.reconnected.await(5, TimeUnit.SECONDS), "the first attempt started");
            assertEquals(false, link.inheritedDeadline.get(), "background reconnects outlive the request that indexed the peer");
            CommonUtil.sleepThread(2 * NetworkSupervisor.TICK_MS);
            assertEquals(1, link.attempts.get(), "ticks do not duplicate an outstanding attempt");
            final fURI row = f("~::net/supervisor/retrying").extend(host.pathEncoding());
            assertEquals(f(DIALING), Machine.read(row.extend(STATUS)).uriValue());
            assertEquals(0L, Machine.read(row.extend(FAILURES)).intValue());
            assertEquals(noobj(), Machine.read(row.extend(NEXT_RETRY)));
            link.answer.countDown();
            this.await("a failed attempt waiting for its next reconnect", 5_000L, () -> {
                final Obj snapshot = Machine.read(row);
                return snapshot.isRec()
                        && uri(WAITING).equals(snapshot.asRec().at(uri(STATUS)))
                        && MATH_DATETIME_TID.equals(snapshot.asRec().at(uri(NEXT_RETRY)).tid());
            });
            this.await("the failed link to exhaust its retries", 25_000L,
                    () -> this.network().peer(host.pathEncoding()).isNoObj());
            assertEquals(5, link.attempts.get(), "the default retry limit");
            assertEquals(host, Machine.read(f("~::net/supervisor/last/failure/peer")).uriValue());
            assertEquals(MATH_DATETIME_TID, Machine.read(f("~::net/supervisor/last/failure/time")).tid());
            this.await("the supervisor to publish the drop", 5_000L, () ->
                    !Machine.read(f("~::net/supervisor/last/drop/peer")).isNoObj() && Machine.read(row).isNoObj());
            assertEquals(host, Machine.read(f("~::net/supervisor/last/drop/peer")).uriValue());
            assertEquals(MATH_DATETIME_TID, Machine.read(f("~::net/supervisor/last/drop/time")).tid());
            assertEquals(5L, Machine.read(f("~::net/supervisor/last/drop/failures")).intValue());
        } finally {
            link.answer.countDown();
            this.network().drop(host);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    public void testConfiguredRetryLimit(final int limit) throws Exception {
        final Network network = this.network();
        final fURI host = f("loop://configured");
        final DownLink link = new DownLink(host);
        link.answer.countDown();
        try {
            NetworkSupervisor.watch(network);
            Machine.evaluate("network_supervisor::[retry=>" + limit + "]");
            network.index(link);
            assertEquals((long) limit, Machine.read(f("~::net/supervisor/retry")).intValue());
            this.await("peer removal at its configured retry limit", 10_000L,
                    () -> network.peer(host.pathEncoding()).isNoObj());
            assertEquals(limit, link.attempts.get());
        } finally {
            network.drop(host);
            NetworkSupervisor.release(network);
        }
    }

    /**
     * A REQUEST DOES NOT WAIT FOR THE BACKOFF. While the far side is down a request fails fast (its on-demand reconnect
     * is refused); the first request after the far side is back reconnects on demand and goes out on the connection
     * that answers.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[STATE] </t/peer/y> -> 7",
            "[WS_SERVER_STOP a]",
            "[AWAIT_OFFLINE {{a}}]",
            "*<{{a}}/t/peer/y>.catch('down') % 'down'      [-- the far side is down: the request fails, and fast --]",
            "[WS_SERVER_START a]",
            "*<{{a}}/t/peer/y> % 7                         [-- the first request after the restart reconnects on demand --]"
    })
    public void testTheFirstRequestAfterARestartReconnects() {
    }

    /**
     * A DIAL THAT DID NOT TAKE IS STILL A DECLARED PEER. Constructing a client before its far side is up indexes an
     * offline peer, and the peer comes online when the far side does — construction is connection, eventually.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[RESERVE a]                                   [-- a port with nothing behind it yet --]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]                               [-- declared, though nothing answered --]",
            "[PROBE_ONLINE {{a}}]",
            "*/m/networkProbe/online % false",
            "[WS_SERVER_START a]",
            "[AWAIT_ONLINE {{a}}]                          [-- it came up when the far side did --]",
            "[STATE] </t/peer/z> -> 'late'",
            "*<{{a}}/t/peer/z> % 'late'"
    })
    public void testAConnectBeforeTheFarSideIsUpComesOnline() {
    }

    /**
     * DESTRUCTION ON DELETION. A client held at an address is deleted there, close-before-clear closes it, and the
     * owner's close retracts its peer at once — no supervisor tick, no dead member left behind.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] </t/peer/handle> -> ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[STATE] </t/peer/handle> -> noobj              [-- deleting the handle closes the client --]",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 0                    [-- and the owner's hang-up took its peer out of the map --]"
    })
    public void testDeletingTheClientRetractsItsPeer() {
    }

    /**
     * A HANG-UP IS FINAL, AND A FRESH DIAL IS FRESH. The owner's close drops the peer; constructing a client for the
     * same service afterwards is a new connection with a new peer, not the dead one handed back.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[HANG_UP {{a}}]                               [-- the owner closes the client --]",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 0                    [-- an explicit shutdown removes the peer --]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]                               [-- a fresh construction is a fresh connection --]",
            "[PROBE_ONLINE {{a}}]",
            "*/m/networkProbe/online % true",
            "[STATE] </t/peer/w> -> 3",
            "*<{{a}}/t/peer/w> % 3"
    })
    public void testAHangUpIsFinalAndAFreshConnectIsFresh() {
    }

    /**
     * A FRAME'S REACH ENDS WITH THE FRAME. A client connected standing in a pushed machine belongs to that machine's
     * level; the pop hangs it up as a retraction (so nothing reconnects it) and stops the level's supervision.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] *~.push(~::connector::)",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]                               [-- the connect is the child frame's own reach --]",
            "[HOLD {{a}} framed]",
            "[PROBE_HELD framed]",
            "*/m/networkProbe/supervised % true            [-- the child's level is supervised --]",
            "[STATE] *~.pop(_)",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 0                    [-- the root never held it --]",
            "[PROBE_HELD framed]",
            "*/m/networkProbe/connected % false            [-- the pop hung the child's connection up --]",
            "*/m/networkProbe/hungup % true                [-- as a retraction, so nothing will reconnect it --]",
            "*/m/networkProbe/supervised % false           [-- and the level's supervision ended with it --]"
    })
    public void testAPopHangsUpTheFramesConnects() {
    }

    /**
     * THE STATUS METHOD REPORTS THE LINK. A connected peer is probed through the transport its peer::T carries (it was
     * reported `known`, the rec mistaken for a transport), and a link that is down reports down without a trip.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[PROBE_STATUS]",
            "*/m/networkProbe/status % 'up'                [-- the connected peer answered the probe --]",
            "[WS_SERVER_STOP a]",
            "[AWAIT_OFFLINE {{a}}]",
            "[PROBE_STATUS]",
            "*/m/networkProbe/status % 'down'              [-- and a link that is down reports down --]"
    })
    public void testTheStatusMethodReportsTheLink() {
    }

    /**
     * A PEER SITS AT ITS DIAL'S OWN PATH. The key is the connect uri as a path, one per API — scheme, host, port,
     * route, no {@code ?q} — so the member is addressable at {@code ::net/peer/...}, field by field.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "*<::net/peer/ws/localhost/{{a_port}}/mtron/origin> % <{{a}}>   [-- the connect's own path names the member --]",
            "*<::net/peer/ws/localhost/{{a_port}}/mtron/host> % <{{a}}/mtron> [-- the connect, identity included, is its host --]"
    })
    public void testAPeerIsAddressableAtItsConnectsPath() {
    }

    /**
     * DESTRUCTION ON DELETION, AT THE PEER'S OWN ADDRESS: writing noobj there is the owner's hang-up — the member
     * leaves the map and its client is closed for good.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[HOLD {{a}} deleted]",
            "[STATE] <::net/peer/ws/localhost/{{a_port}}/mtron> -> noobj",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 0                    [-- the member left the map --]",
            "[PROBE_HELD deleted]",
            "*/m/networkProbe/connected % false            [-- its connection is closed --]",
            "*/m/networkProbe/hungup % true                [-- as the owner's hang-up: nothing will reconnect it --]"
    })
    public void testDeletingThePeersAddressHangsItUp() {
    }

    /**
     * NO TWO EQUIVALENT CONNECTIONS. Connecting the same API again closes the connection the level held and the
     * new one takes its place — the identity a connect announces is not part of the API.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "[HOLD {{a}} first]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[PROBE_PEERS]",
            "*/m/networkProbe/peers % 1                    [-- one member for the API, never two --]",
            "[PROBE_HELD first]",
            "*/m/networkProbe/connected % false            [-- the connection it replaced was closed --]",
            "[STATE] </t/peer/r> -> 5",
            "*<{{a}}/t/peer/r> % 5                         [-- and the new one carries the wire --]"
    })
    public void testARedialOfTheSameApiReplacesIt() {
    }

    /**
     * ONE MEMBER PER SURFACE: two routes of one service are two members, side by side, and each is retracted on
     * its own.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[STATE] ws_client::[pattern=><{{a}}/eval>]",
            "[AWAIT_PEERS 2]                               [-- the two APIs of one service coexist --]",
            "[STATE] <::net/peer/ws/localhost/{{a_port}}/eval> -> noobj",
            "[AWAIT_PEERS 1]                               [-- deleting one leaves the other --]",
            "*<::net/peer/ws/localhost/{{a_port}}/mtron/origin> % <{{a}}>",
            "[STATE] </t/peer/s> -> 'API'",
            "*<{{a}}/t/peer/s> % 'API'                 [-- and the wire still reaches the service --]"
    })
    public void testTwoApisOfOneServiceAreTwoPeers() {
    }

    /**
     * A FRAME'S MEMBERS SIT AT ITS OWN PATH. {@code ~} is the frame's own reach; the root's map never held them.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] *~.push(~::connector::)",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "*<~::net/peer/ws/localhost/{{a_port}}/mtron/origin> % <{{a}}>   [-- the frame's own member --]",
            "*<::net/peer/ws/localhost/{{a_port}}/mtron/origin> % noobj      [-- the root never held it --]",
            "[STATE] *~.pop(_)"
    })
    public void testAFramesPeersSitAtItsOwnPath() {
    }

    /**
     * CONSTRUCTION IS CONNECTION. {@code network_supervisor::[=>]} mints the level's supervisor, files it at
     * {@code ~::net/supervisor}, and its {@code status} reads {@code run} — a first-class rec, not a
     * sidecar.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[STATE] network_supervisor::[retry=>3]",
            "[STATE] network_supervisor::[=>]",
            "*<~::net/supervisor/retry> % 3",
            "network_supervisor::[retry=>-1] % <ERROR>",
            "network_supervisor::[retry=>'five'] % <ERROR>",
            "*<~::net/supervisor/retry> % 3",
            "[STATE] network_supervisor::[retry=>5]",
            "*<~::net/supervisor/status> % <run>   [-- construction filed it, supervising --]"
    })
    public void testAConstructionFilesTheSupervisor() {
    }

    /**
     * A DIAL FILES THE SUPERVISOR. Indexing a link starts the supervision, which mints and files the supervisor —
     * the address is live from the first connection, not only from an explicit construction.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[NETWORK_CLEAR]",
            "[WS_SERVER a]",
            "[STATE] ws_client::[pattern=><{{a}}/mtron>]",
            "[AWAIT_PEERS 1]",
            "*<~::net/supervisor/status> % <run>   [-- the connect's supervision filed it --]"
    })
    public void testAConnectFilesTheSupervisor() {
    }

    /**
     * A REDIAL RUNS ON A METATRON THREAD. A link that is down is reconnected on a virtual thread of the system executor (the
     * attempt mostly waits on the far side), spawned by the supervisor's own thread and standing in the supervised
     * level's machine; the attempt is listed as running while it waits for its answer, and as ended once it has one.
     */
    @Test
    public void testAReconnectRunsOnAThreadTheExecutorLists() throws Exception {
        final fURI host = f("loop://kiln");
        final DownLink link = new DownLink(host);
        this.network().index(link);
        try {
            assertTrue(link.reconnected.await(5, TimeUnit.SECONDS), "the supervisor reconnects a link that is down");
            final AbstractThread attempt = assertInstanceOf(VirtualThread.class, link.reconnectedOn.get(),
                    "the attempt is a virtual thread");
            // the supervisor's thread is named by the address it is filed at, its level's own, not by the minted ~
            final fURI supervisor = this.network().machine().vid().extend(f("sys/thread/supervisor_thread")).resolve();
            assertEquals(Optional.of(supervisor), attempt.sourceVid(), "spawned by the supervisor's own thread");
            assertInstanceOf(VirtualThread.class, Machine.read(supervisor), "whose vid reads it back: " + supervisor);
            assertEquals(this.network().machine().vid(), link.reconnectedIn.get().vid(), "standing in the level's machine");
            assertTrue(listedThreads(RUN).contains(attempt.vid()),
                    () -> "listed as running while it waits on the far side: " + listedThreads(RUN));
            link.answer.countDown();
            assertTrue(awaitsStopped(attempt.vid(), 5_000), () -> "and listed as ended once it has its answer: " + listedThreads(STOP));
        } finally {
            link.answer.countDown();
            this.network().drop(host);
        }
    }

    /**
     * A REDIAL THAT CANNOT BE MADE IS A FAILED ATTEMPT, NOT ONE IN FLIGHT FOREVER. Making the attempt's thread writes it
     * at its vid; with that write refused, no attempt is made and its claim is given back, so once threads can be made
     * again the next attempt its backoff allows reconnects the link.
     */
    @Test
    public void testAReconnectThatCannotBeMadeIsMadeLater() throws Exception {
        // the level's supervisor is started first: it makes a thread of its own, which the guard would refuse, so the
        // test would otherwise rest on an earlier test having connected the level
        NetworkSupervisor.watch(this.network());
        final AtomicBoolean refusing = new AtomicBoolean(true);
        refuseThreads(this.network().machine(), refusing);
        final fURI host = f("loop://cold_kiln");
        final DownLink link = new DownLink(host);
        try {
            this.network().index(link);
            // the first attempt is due at once, and each refused one is due again a backoff later
            CommonUtil.sleepThread(3 * NetworkSupervisor.TICK_MS);
            assertEquals(1L, link.reconnected.getCount(), "no attempt is made while its thread cannot be");
            refusing.set(false);
            assertTrue(link.reconnected.await(15, TimeUnit.SECONDS), "its claim was given back: the link is reconnected once it can be");
        } finally {
            refusing.set(false);
            link.answer.countDown();
            this.network().drop(host);
        }
    }

    /**
     * A client whose link stays down: its reconnect records the thread it runs on and the machine that thread stands in,
     * then waits for the test to let it answer (that it is still down).
     */
    private static final class DownLink extends MRec implements Network.Link {

        private final AtomicBoolean inheritedDeadline = new AtomicBoolean();
        private final AtomicInteger attempts = new AtomicInteger();
        private final AtomicReference<AbstractThread> reconnectedOn = new AtomicReference<>();
        private final AtomicReference<Machine> reconnectedIn = new AtomicReference<>();
        private final CountDownLatch reconnected = new CountDownLatch(1);
        private final CountDownLatch answer = new CountDownLatch(1);

        private DownLink(final fURI host) {
            super(mutableMap(uri(HOST), uri(host), uri(INST), rec(uri(EVAL_INST_TID),
                    Network.Helper.override(EVAL_INST_TID, (lhs, inst) -> inst.arg(0).apply(lhs)))), REC_TID, null);
        }

        @Override
        public boolean connected() {
            return false;
        }

        @Override
        public boolean hungUp() {
            return false;
        }

        @Override
        public boolean reconnectLink() {
            this.inheritedDeadline.set(Tracer.Helper.DEADLINE.isBound());
            this.attempts.incrementAndGet();
            this.reconnectedOn.compareAndSet(null, BootLoader.CURRENT_THREAD.get());
            this.reconnectedIn.compareAndSet(null, Machine.current());
            this.reconnected.countDown();
            try {
                this.answer.await(10, TimeUnit.SECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }
}
