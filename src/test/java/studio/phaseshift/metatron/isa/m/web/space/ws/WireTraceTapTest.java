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

import studio.phaseshift.metatron.isa.m.mach.type.network.WireTrace;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.function.ToLongFunction;

import static org.junit.jupiter.api.Assertions.*;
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
 * The TAP, not the ring: a real {@code sendRecv} against a real loopback peer must be recorded in the trace as one
 * exchange in that peer's lane, carrying the request that was sent and the reply that came back — and in the
 * network's meters ({@code ~::net/analyzer/analysis/wire}) as the frames it was.
 * <p>
 * {@link WireTraceTest} proves the window; this proves that the window and the meters are fed by the wire they claim
 * to watch.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
public class WireTraceTapTest extends AbstractMetatronTest {

    @Test
    void shouldRecordARealRoundTripInItsPeerLane() {
        InstSet.importInstSet(WEB_ISA_TID);
        final int port = generatePort();
        Listener space = null;
        try {
            space = wsServer.of(rec(mutableMap(
                    uri(ORIGIN), uri("ws://localhost:" + port),
                    uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString())))));
            CommonUtil.sleepThread(500);
            final WebSocketRec wsRec = new WebSocketRec(mutableMap(
                    uri(HOST), uri("ws://localhost:" + port + "/mtron"),
                    uri(IN), uri(MIME.MIMEType.APPLICATION_MTRON.value),
                    uri(OUT), uri(MIME.MIMEType.APPLICATION_MTRON.value)), WS_CLIENT_TID, null);
            final WebSocketRecClient client = new WebSocketRecClient(wsRec);
            Network.Helper.index(client);
            CommonUtil.sleepThread(300);
            // from here on, whatever crosses the wire is this test's: the window starts empty, and the meters --
            // monotonic, never reset -- are read as what this round trip adds to them
            WireTrace.clear();
            final ToLongFunction<String> wire = probe ->
                    Machine.read(f("::net/analyzer/analysis/wire").extend(probe)).orElse(jnt(0)).intValue();
            final long sent = wire.applyAsLong(SENT);
            final long received = wire.applyAsLong(RECV);

            final Obj reply = FutureObj.resolveFuture(wsRec.sendRecv(ObjmtronSerializer.parse("1.plus(1)")));
            assertFalse(reply.isNoObj(), "the peer answered");
            assertFalse(reply.isFail(), "the peer answered without failing: " + reply);

            final WireTrace.Snapshot snapshot = WireTrace.snapshot(20);
            final WireTrace.Lane lane = snapshot.lanes().stream()
                    .filter(l -> l.peer().contains("localhost:" + port))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no lane for the connected peer in " + snapshot.lanes()));
            assertEquals(1L, lane.exchanges(), "one round trip, one exchange in the lane");
            // A SELF-LOOP SENDS BOTH HALVES FROM THIS VM: the request leaves the client and the reply leaves the
            // server, and each also arrives here. So the wire's meters see two frames each way for one conversation —
            // which is what a FRAME count means, and why the panel's unit is the exchange, not the frame.
            assertEquals(sent + 2L, wire.applyAsLong(SENT), "the request left, and so did the reply (same VM)");
            assertEquals(received + 2L, wire.applyAsLong(RECV), "the request arrived, and so did the reply (same VM)");

            final WireTrace.Row row = lane.rows().getFirst();
            assertTrue(row.ok(), "the row records a completed trip");
            assertEquals("sent", row.kind(), "as a round trip this machine sent, not a recv");
            assertTrue(row.request().contains("plus"), "the row holds the request that was sent: " + row.request());
            // the reply is anchored to the tag it was asked under: `2@<tag>` — the answer, then its correlation
            assertTrue(row.reply().startsWith("2@"), "and the answer the peer computed, anchored to its tag: " + row.reply());
            assertNotNull(row.tag(), "the tag is the address the request was correlated by");
            assertEquals(0L, lane.timeouts(), "nothing timed out");
        } finally {
            Machine.current().network().drop(f("ws://localhost:" + port));
            if (null != space) {
                space.close();
            }
        }
    }

    /**
     * THE SERVED SIDE IS A PEER TOO. A frame arriving on a socket this machine SERVES has no round trip waiting for it
     * here — the far side connected us — so the window records it as a recv in that session's lane. Without this tap a
     * machine whose traffic is entirely inbound (every portal server) shows the wire's meters moving and a trace with
     * no lanes: the "no exchanges seen" a person reads while their own console is the traffic.
     */
    @Test
    void shouldRecordAnInboundFrameInTheServingSessionsLane() {
        InstSet.importInstSet(WEB_ISA_TID);
        final int port = generatePort();
        Listener space = null;
        try {
            space = wsServer.of(rec(mutableMap(
                    uri(ORIGIN), uri("ws://localhost:" + port),
                    uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString())))));
            CommonUtil.sleepThread(500);
            final WebSocketRec wsRec = new WebSocketRec(mutableMap(
                    uri(HOST), uri("ws://localhost:" + port + "/mtron"),
                    uri(IN), uri(MIME.MIMEType.APPLICATION_MTRON.value),
                    uri(OUT), uri(MIME.MIMEType.APPLICATION_MTRON.value)), WS_CLIENT_TID, null);
            final WebSocketRecClient client = new WebSocketRecClient(wsRec);
            Network.Helper.index(client);
            CommonUtil.sleepThread(300);
            WireTrace.clear();

            final Obj reply = FutureObj.resolveFuture(wsRec.sendRecv(ObjmtronSerializer.parse("1.plus(1)")));
            assertFalse(reply.isFail(), "the peer answered: " + reply);

            final WireTrace.Snapshot snapshot = WireTrace.snapshot(20);
            // the lane the SERVED session opened: not the connected authority, the caller's own socket
            final WireTrace.Lane served = snapshot.lanes().stream()
                    .filter(lane -> !lane.peer().contains("localhost:" + port))
                    .filter(lane -> lane.rows().stream().anyMatch(row -> "recv".equals(row.kind())))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no served lane for the inbound frame in " + snapshot.lanes()));
            final WireTrace.Row row = served.rows().stream()
                    .filter(candidate -> "recv".equals(candidate.kind()))
                    .findFirst().orElseThrow();
            assertTrue(row.reply().contains("plus"), "the row carries the frame that arrived: " + row.reply());
            assertEquals(1L, served.exchanges(), "one inbound frame, one exchange in the served lane");
        } finally {
            Machine.current().network().drop(f("ws://localhost:" + port));
            if (null != space) {
                space.close();
            }
        }
    }
}
