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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRecClient;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A self-loop — a {@code ws_client} connecting this machine's own server — must hold ONE peer, not two. The connector's
 * constructor indexes the OUTBOUND peer (keyed by our own authority); the listener must not co-mount a second
 * inbound peer keyed by the connector's ephemeral source port, or sharding would fan out over a socket nobody answers.
 */
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
public class SelfLoopPeerTest extends AbstractMetatronTest {

    private Listener self;

    /**
     * THIS MACHINE'S OWN LISTENER, bound to the wildcard as a boot binds it, and named three ways: by the loopback name
     * a peer connects it at ({@code //me}), by another loopback alias ({@code //loopme}), and by a closed port on the same
     * host ({@code //notme}), which is some other service. Nothing is connected.
     */
    @BeforeEach
    void listen() {
        InstSet.importInstSet(WEB_ISA_TID);
        final int port = generatePort();
        this.self = wsServer.of(rec(mutableMap(
                uri(ORIGIN), uri("ws://0.0.0.0:" + port),
                uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString())))));
        CommonUtil.sleepThread(500);
        Machine.current().network().registerPrefix(f("me"), f("ws://localhost:" + port));
        Machine.current().network().registerPrefix(f("loopme"), f("ws://127.0.0.1:" + port));
        Machine.current().network().registerPrefix(f("notme"), f("ws://localhost:" + generatePort()));
    }

    @AfterEach
    void close() {
        Machine.current().network().unregisterPrefix(f("me"));
        Machine.current().network().unregisterPrefix(f("loopme"));
        Machine.current().network().unregisterPrefix(f("notme"));
        this.self.close();
    }

    /**
     * A MACHINE IS NEVER ITS OWN PEER, AT RUN TIME TOO: a cut whose target reaches this machine's own listener -- the
     * wildcard bind named by localhost or 127.0.0.1 -- runs its tail here with no connect back to itself, whether a move
     * compiles to it, it is written by hand, or a partition routes a lane to its own name. A loopback name at another
     * port is another service, which no peer was connected at, so its cut still fails. Each row: the expression % its
     * answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.move(<//me>).plus(1)                                % 6",
            "5.cut(<//me>,plus(1))                                 % 6",
            "5.move(<//loopme>).plus(1)                            % 6",
            "{1,2}.partition(_ => //me => plus(10))                % {11,12}",
            "5.move(<//notme>).plus(1)                             % <ERROR>",
            // a route through this machine runs on at its next hop: to itself again here, to another service not at all
            "5.cut(<//me//loopme>,plus(1))                         % 6",
            "5.cut(<//me//notme>,plus(1))                          % <ERROR>",
    }, delimiter = '%')
    void testACutToThisMachineRunsHere(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A SELF-LOOP IS RECEIVED IN THE MACHINE IT NAMES: a cut whose target reaches this machine's own listener and names
     * a machine in its tree, {@code //me::kid::}, runs its tail in that machine, which reads its own data there. Here
     * it would read the root's, which holds none. A path names data, never a machine (rulings 6 and 10, phase 3 (b)
     * retired the legacy route {@code //me/kid}), so a cut there is refused rather than received somewhere else. A
     * route that leads on past the machine, {@code //me::kid:://me::kid::}, is no data: a cut is received in one
     * machine, so it is refused as a route (a move takes one hop by hop), where the base was received in the first
     * machine and dropped the rest. Each refusal is read by its reason, as {@code <ERROR>}
     * alone would pass for any failure.
     */
    @Test
    void testASelfLoopCutIsReceivedInTheMachineItNames() {
        final Machine root = Machine.current();
        final Machine kid = root.push(f("~::self_loop_kid::"));
        Machine.write(f("~/probe"), jnt(41));
        try {
            Machine.current(root);
            checkCodeParseApply(LOG, "5.cut(<//me::self_loop_kid::>,map(*~/probe))", "41");
            Machine.current(root);
            final Obj refused = Machine.evaluate("5.cut(<//me/self_loop_kid>,map(*~/probe))");
            assertTrue(refused.isFail() && refused.toString().contains("/self_loop_kid names data there"), "a path is data: " + refused);
            Machine.current(root);
            final Obj route = Machine.evaluate("5.cut(<//me::self_loop_kid:://me::self_loop_kid::>,map(*~/probe))");
            assertTrue(route.isFail() && route.toString().contains("routes on past it"), "a route is no data: " + route);
        } finally {
            Machine.current(kid);
            kid.pop();
        }
    }

    /**
     * A MACHINE READS AND WRITES ITS OWN ADDRESS HERE (Marko, 2026-11-28): an authority that reaches this machine's own
     * listener is no peer's, so the access point reads and writes the localized address here, as a peer reads the address it
     * is sent. A route through itself takes each hop here, and a cut to this machine reads its own address too, as a
     * lane sent to the place that holds a shared variable does. A loopback name at another port is another service,
     * which no peer was connected at, so its write and its read still fail. A write the access point hands a machine's part meets
     * the part's own refusals: below a label where nothing is mounted it fails. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(<//me/tmp/entry/a>).map(*/tmp/entry/a)                         % 5",
            "5.to(</tmp/entry/b>).map(*//me/tmp/entry/b)                         % 5",
            "5.to(<//me//loopme/tmp/entry/c>).map(*//loopme/tmp/entry/c)         % 5",
            "5.to(<//me/tmp/entry/d>).cut(<//me>,plus(*//me/tmp/entry/d))        % 10",
            "5.to(<//me::entry_none/x>)                                         % <ERROR>",
            "5.to(<//notme/tmp/entry/e>)                                        % <ERROR>",
            "*//notme/tmp/entry/b                                               % <ERROR>",
    }, delimiter = '%')
    void testThisMachineReadsAndWritesItsOwnAddress(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    @Test
    void testSelfLoopConnectMintsOnePeer() {
        InstSet.importInstSet(WEB_ISA_TID);
        final int port = generatePort();
        Listener space = null;
        try {
            space = wsServer.of(rec(mutableMap(
                    uri(ORIGIN), uri("ws://localhost:" + port),
                    uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString())))));
            CommonUtil.sleepThread(500);

            // the idiomatic self-loop connect (ws_client::[host=><ws://localhost:<port>/mtron>]): the constructor
            // connects, then indexes the OUTBOUND peer; the listener must decline its own co-mount.
            final WebSocketRec wsRec = new WebSocketRec(mutableMap(
                    uri(HOST), uri("ws://localhost:" + port + "/mtron"),
                    uri(IN), uri(MIME.MIMEType.APPLICATION_MTRON.value),
                    uri(OUT), uri(MIME.MIMEType.APPLICATION_MTRON.value)), WS_CLIENT_TID, null);
            final WebSocketRecClient client = new WebSocketRecClient(wsRec);
            Network.Helper.index(client);
            CommonUtil.sleepThread(500);

            final Set<fURI> peers = Network.Helper.peerAuthorities(Machine.current().network());
            assertEquals(1, peers.size(), "a self-loop must mint exactly one peer, got: " + peers);
            final fURI only = peers.iterator().next();
            assertTrue("localhost".equals(only.host()) && only.port() == port,
                    "the sole peer must be the authority we connected (our own), got: " + only);
        } finally {
            if (null != space) {
                Machine.current().network().drop(f("ws://localhost:" + port));
                space.close();
            }
        }
    }
}
