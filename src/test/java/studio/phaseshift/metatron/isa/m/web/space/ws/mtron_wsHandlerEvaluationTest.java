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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.mach.type.network.RemotePeerNode;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.math.cat.CatTheoryCompiler;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * ONE EVALUATION PER FRAME. An mtron frame is a program: the endpoint evaluates it once and answers what it
 * evaluated to, which is what the console prints for the same line. The reply is read here by nothing that
 * evaluates (a raw socket, the way {@code bin/wsplus} reads it) and parsed, never applied, so a call-typed answer
 * shows as itself. The endpoint used to apply the frame's answer once more, so a bare lambda or a quote came back as
 * its own application: {@code [plus(2).plus(2)]==[as(inst::T)]>-} answered nothing, and {@code |start(7)} answered
 * {@code 7}.
 * <p>
 * Two endpoints, because there are two ways to get the count wrong. The forked peer runs the production compiler,
 * which reads text itself, and is where the frame was evaluated TWICE. The in-JVM endpoint runs the test-only
 * {@link CatTheoryCompiler}, which accepts only {@code code::T}: there an evaluating read of the frame's text fails
 * and leaves the frame unevaluated, so an endpoint that merely stopped re-applying would answer the program instead
 * of its result. A forked peer cannot install that compiler, which is why that half stays in this JVM.
 */
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
public class mtron_wsHandlerEvaluationTest extends AbstractMetatronTest {

    private static PeerCluster cluster;
    private static Listener local;
    private static int localPort;

    @BeforeAll
    static void startEndpoints() throws Exception {
        // a forked peer serving mtron_ws at /mtron: the production compiler, across a real process boundary
        cluster = PeerCluster.build(1).wsServers().create();
        // an in-JVM mtron_ws endpoint, for the compiler only this JVM can install
        InstSet.importInstSet(WEB_ISA_TID);
        localPort = generatePort();
        local = wsServer.of(rec(
                uri(NAME), uri("evaluation-test"),
                uri(ORIGIN), uri("ws://localhost:" + localPort),
                uri(ROUTE), rec(uri(RemotePeerNode.MTRON_ROUTE), uri(WS_MTRON_HANDLER_TID.toString()))
        ));
    }

    @AfterAll
    static void stopEndpoints() {
        if (null != local) {
            local.close();
        }
        if (null != cluster)
            cluster.close();
    }

    @ParameterizedTest
    @CsvSource(value = {
            "start(7).plus(1)                       % 8",
            "[start(7).plus(1)]==[as(inst::T)]>-    % inst?#<=#(){start(7).plus(1)}",
            "[plus(2).plus(2)]==[as(inst::T)]>-     % inst?#<=#(){plus(2).plus(2)}",
            "[plus(2).plus(2)]==[as(inst::T)]       % [inst?#<=#(){plus(2).plus(2)}]",
            "|start(7)                              % start(7)",
            "[plus(1),plus(2)]                      % [plus(1),plus(2)]",
            "[a=>plus(1)]                           % [a=>plus(1)]",
            "plus(1)                                % noobj",
            "noobj                                  % noobj",
            "34                                     % 34",
            "{1,2,3}                                % {1,2,3}",
            "fail::[a]                              % <ERROR>",
            "1.plus(b)                              % <ERROR>",
            "{3}34                                  % {3}34",
            "{-5}5                                  % {-5}5",
            "{-1}5{4}                               % {-1}5{4}",
    }, delimiter = '%')
    void testAFrameIsEvaluatedOnce(final String code, final String expected) throws Exception {
        this.checkAnswer(code, expected, ask("127.0.0.1", cluster.node(1).authority().port(), code));
    }

    @Training.SkipTraining(reason = "the rows of testAFrameIsEvaluatedOnce, under a test-only compiler")
    @ParameterizedTest
    @CsvSource(value = {
            "start(7).plus(1)                       % 8",
            "[start(7).plus(1)]==[as(inst::T)]>-    % inst?#<=#(){start(7).plus(1)}",
            "|start(7)                              % start(7)",
            "fail::[a]                              % <ERROR>",
    }, delimiter = '%')
    void testAFrameIsEvaluatedOnceByTheMachinesOwnCompiler(final String code, final String expected) throws Exception {
        // the frame's text is handed to the compiler the machine holds, which reads it with its own parser stage
        final Compiler previous = Machine.current().compiler();
        Machine.current().compiler(CatTheoryCompiler.single());
        try {
            this.checkAnswer(code, expected, ask("127.0.0.1", localPort, code));
        } finally {
            Machine.current().compiler(previous);
        }
    }

    /**
     * AN IPv6 CLIENT IS ANSWERED. A session names its peer from the socket's remote address, and it used to do so by
     * parsing that address's {@code toString()}: for an IPv6 peer that is {@code /[0:0:0:0:0:0:0:1]:45960}, which is
     * no uri, so the session threw on every frame before {@code on_message} ran and the client heard nothing. The
     * name is now built as an authority with an RFC 3986 IP-literal host ({@code ws://[0:0:0:0:0:0:0:1]:45960}).
     * Skipped where the peer cannot be reached over IPv6 loopback.
     */
    @Training.SkipTraining(reason = "the scenario is the client's address family; the rows repeat testAFrameIsEvaluatedOnce")
    @ParameterizedTest
    @CsvSource(value = {
            "start(7).plus(1)                       % 8",
            "[plus(2).plus(2)]==[as(inst::T)]>-     % inst?#<=#(){plus(2).plus(2)}",
            "noobj                                  % noobj",
    }, delimiter = '%')
    void testAnIPv6ClientIsAnswered(final String code, final String expected) throws Exception {
        assumeTrue(reachable("::1", cluster.node(1).authority().port()), "the peer is not reachable over IPv6 loopback here");
        this.checkAnswer(code, expected, ask("[::1]", cluster.node(1).authority().port(), code));
    }

    private static boolean reachable(final String host, final int port) {
        try (final Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getByName(host), port), 2_000);
            return true;
        } catch (final IOException e) {
            return false;
        }
    }

    /**
     * A COEFFICIENT CROSSES THE WIRE. The handler is applied to the message, and with a {@code #{?}} domain a
     * {@code {3}34} message did not match it: while {@code inst_dom} is checked the processor compresses the
     * coefficient away, so the handler saw and sent {@code 34}. Checked against the in-JVM endpoint with
     * {@code inst_dom} stated on; the forked peer's rows in {@link #testAFrameIsEvaluatedOnce} run with every type
     * check off.
     * <p>
     * A NEGATIVE POINT CROSSES IT TOO, AND A SPAN WITH IT. {@code #{*}} takes zero to unbounded, so a negative
     * coefficient, or a range reaching below zero, never matched it: the handler ran on one copy and sent
     * {@code 5} for {@code {-5}5} and for {@code {-1}5{4}}, where the console printed them as written. That held
     * with the check off as well, where a dom that takes one runs a count it does not take on one copy, so the domain
     * is {@code #{**}}, any coefficient.
     */
    @Training.SkipTraining(reason = "the scenario is a type-check mode of the endpoint; the rows are plain values")
    @ParameterizedTest
    @CsvSource(value = {
            "{3}34                                  % {3}34",
            "{2}\"quirky\"                            % {2}\"quirky\"",
            "{4}1.5                                 % {4}1.5",
            "34                                     % 34",
            "{-5}5                                  % {-5}5",
            "{-1}5{4}                               % {-1}5{4}",
            "{-2,3}5                                % {-2,3}5",
    }, delimiter = '%')
    void testACoefficientCrossesTheWire(final String code, final String expected) throws Exception {
        final boolean checked = Typer.Helper.instDom();
        Typer.Helper.set(Typer.INST_DOM, true);
        try {
            this.checkAnswer(code, expected, ask("127.0.0.1", localPort, code));
        } finally {
            if (!checked)
                Typer.Helper.set(Typer.INST_DOM, false);
        }
    }

    /**
     * A COEFFICIENT COMES BACK. The other half of the wire: a Java client hands every inbound frame to its router (an
     * inst, applied to the frame), which fills the waiting round trip with what the router's body saw, so the router's
     * domain decides what the caller receives. A negative point lay outside its {@code #{*}} and came back as one
     * copy, {@code 5} for {@code start({-5}5)}, and outside the round trip's own range, also {@code #{*}}, which
     * failed it while {@code inst_rng} is checked; both are {@code #{**}}, as the server handler's domain is.
     * {@code inst_dom} is stated on in the client's JVM; the forked peer runs unchecked.
     * <p>
     * A counted VALUE never carries its count across: the round trip runs on one copy of the message and the client
     * multiplies its count back onto the answer, so a value row passes whatever the wire does to a count. The rows that
     * see the wire ship a program, a call of count one, whose answer is counted on the far side.
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip")
    @ParameterizedTest
    @CsvSource(value = {
            "{3}34                                  % {3}34",
            "34                                     % 34",
            "start({3}34)                           % {3}34",
            "start({-5}5)                           % {-5}5",
            "start({-1}5{4})                        % {-1}5{4}",
            // three fails of one message come back bulked, as fails, not as a parse error (Marko, 2026-12-21)
            "{1,2,3}.map(throw('bad'))              % fail{3}::['bad']",
    }, delimiter = '%')
    void testACoefficientComesBack(final String code, final String expected) {
        final boolean checked = Typer.Helper.instDom();
        Typer.Helper.set(Typer.INST_DOM, true);
        final WebSocketRec wsRec = new WebSocketRec(mutableMap(
                uri(HOST), uri("ws://127.0.0.1:" + cluster.node(1).authority().port() + RemotePeerNode.MTRON_ROUTE),
                uri(IN), uri(MIME.MIMEType.APPLICATION_MTRON.value),
                uri(OUT), uri(MIME.MIMEType.APPLICATION_MTRON.value)), WS_CLIENT_TID, null);
        final WebSocketRecClient client = new WebSocketRecClient(wsRec);
        try {
            final Obj reply = FutureObj.resolveFuture(wsRec.sendRecv(ObjmtronSerializer.parse(code), 15_000L));
            checkEquality(LOG, ObjmtronSerializer.parse(expected), reply, true);
        } finally {
            client.close();
            if (!checked)
                Typer.Helper.set(Typer.INST_DOM, false);
        }
    }

    /**
     * AN ABSENT ANSWER COMES BACK, ADDRESSED. A round trip whose answer is {@code noobj} used to be untaggable: the
     * shipped program was anchored at its END, and nothing can carry an address (noobj is the coefficient-zero
     * singleton, which no writer renders with a vid), so the reply arrived bare. It is now WRAPPED in
     * {@code reply?block(<program>, <tag>)} — the tag addresses the ANSWER — and an absent answer travels as the
     * round trip's mark, which the socket's router turns back into {@code noobj}.
     * <p>
     * The rows cover both halves: a payload that answers nothing directly ({@code plus(1)} on the frame's noobj), and
     * one that dies MID-CHAIN ({@code map(noobj).plus(1)} — the {@code plus} is where the monad is killed, which is
     * why a trailing anchor could not work), beside the ordinary answers that already worked.
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip; the rows are plain values")
    @ParameterizedTest
    @CsvSource(value = {
            "plus(1)                                    % noobj",
            "map(noobj).plus(1)                         % noobj",
            "{3}34                                      % {3}34",
            "34                                         % 34",
    }, delimiter = '%')
    void testAnAbsentAnswerComesBackAddressed(final String code, final String expected) {
        try (final RoundTripClient client = this.roundTripClient()) {
            final Obj reply = FutureObj.resolveFuture(client.wsRec.sendRecv(ObjmtronSerializer.parse(code), 15_000L));
            checkEquality(LOG, ObjmtronSerializer.parse(expected), reply, true);
        }
    }

    /**
     * AN EMPTY PROGRAM TRAVELS AS THE UNIT, id() (Marko, 2026-11-24). The client wraps each shipped program as
     * {@code reply(program, tag)}, and an empty code was written as nothing, {@code reply(,<0x…>)}, which the peer's
     * parser refused. Written as id(), the peer runs it as the identity: an empty program answers nothing, and a cut
     * whose tail is empty answers its lhs, as both do where they are built. No literal writes an empty code, so both are
     * built in Java, as the client and the cut build them.
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip of a code no literal writes")
    @Test
    void testAnEmptyProgramTravelsAsTheUnit() {
        try (final RoundTripClient client = this.roundTripClient()) {
            checkEquality(LOG, noobj(), FutureObj.resolveFuture(client.wsRec.sendRecv(code(List.of()), 15_000L)), true);
            final Obj cut = code(List.of(instB(START_INST_TID, lst(jnt(5))), instB(CUT_INST_TID, lst(uri("~"), code(List.of())))));
            checkEquality(LOG, jnt(5), FutureObj.resolveFuture(client.wsRec.sendRecv(cut, 15_000L)), true);
        }
    }

    /**
     * AN ANSWER KEEPS ITS OWN VID. The trip's tag rides the answer's vid as its last segment, a hex literal
     * ({@code /sys/trip/own/0xa3f91c2b}), and the client's air lock retracts it, so an answer the far side addressed
     * arrives addressed. A lane that answered one graph element ({@code @g:V/1}) used to arrive detached, because the
     * tag REPLACED its vid and the client then stripped the tag (Marko, 2026-11-22). An answer with no address arrives
     * with none. ITS ADDRESS IS THE FAR SIDE'S, NAMED BY THE NETWORK (open 7 of the location/data rulings, Marko
     * 2026-12-10 and 2026-12-11): {@code /sys/trip/own} is a place on the server, so the answer leaves it as
     * {@code ws://<::net/host>:<port>/sys/trip/own}, and a client that mutates it writes back to the server, never to
     * its own {@code /sys/trip/own}. Each row: the program % its answer, {@code HOST} and {@code PORT} the server's.
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip")
    @ParameterizedTest
    @CsvSource(value = {
            "5.vid(</sys/trip/own>)                     % 5@<ws://HOST:PORT/sys/trip/own>",
            "34                                         % 34",
            "plus(1)                                    % noobj",
    }, delimiter = '%')
    void testAnAnswerKeepsItsOwnVid(final String code, final String expected) {
        try (final RoundTripClient client = this.roundTripClient()) {
            final Obj reply = FutureObj.resolveFuture(client.wsRec.sendRecv(ObjmtronSerializer.parse(code), 15_000L));
            final Obj expect = ObjmtronSerializer.parse(served(expected));
            checkEquality(LOG, expect, reply, true);
            // the address is the point: the answer's own vid, or none at all, never the trip's placeholder
            checkEquality(LOG, uri(String.valueOf(expect.vid())), uri(String.valueOf(reply.vid())), true);
        }
    }

    /**
     * THE CLIENT READS A REPLY WITHOUT A WRITE. The far side keeps its answer where it stores it ({@code 5.vid(...)}
     * writes 5 at {@code /sys/trip/unstored}) and answers it tagged, {@code 5@/sys/trip/unstored/0x…}, named by the
     * network as it leaves ({@code ws://<::net/host>:<port>/sys/trip/unstored/0x…}, open 7). The tagged address exists
     * only in the frame, so anything stored under it was stored by the client's read. The client binds
     * {@code Obj.Helper.SELF_VID} around each frame it reads ({@code WebSocketRecClient.onMessage}), so nothing is, and
     * no rule about the tag is needed (Marko, 2026-11-22).
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip")
    @Test
    void testTheClientReadsAReplyWithoutAWrite() {
        try (final RoundTripClient client = this.roundTripClient()) {
            final Obj reply = FutureObj.resolveFuture(client.wsRec.sendRecv(ObjmtronSerializer.parse("5.vid(</sys/trip/unstored>)"), 15_000L));
            checkEquality(LOG, jnt(5).selfVID(f(served("ws://HOST:PORT/sys/trip/unstored"))), reply, true);
            final Obj underTheTag = Machine.read(f("/sys/trip/unstored/+"));
            assertTrue(underTheTag.isNoObj(), "the client's read stored the tagged answer: " + underTheTag);
        } finally {
            Machine.write(f("/sys/trip/unstored"), noobj());
        }
    }

    /**
     * A FAIL COMES BACK AS THE PEER'S FAIL. The far side catches a fail before answering (an uncaught fail would skip
     * the handler's function — no reply at all), and catching used to DROP THE ADDRESS ({@code MCaughtFail}
     * forced a null vid), so the frame could not be matched to its trip and the caller saw a deadline instead of the
     * diagnostic. It is the peer's message that must arrive — not a parse error, not "no reply from" — which is what
     * distinguishes "the fail travelled" from "the transport timed out".
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip")
    @Test
    void testAFailComesBackAsThePeersFail() {
        try (final RoundTripClient client = this.roundTripClient()) {
            // `plus(a)` on the frame's noobj is NOOBJ (plus's domain refuses a noobj lhs), not a fail: the payload
            // has to produce a value first for the argument to be the thing that breaks
            final Obj reply = FutureObj.resolveFuture(client.wsRec.sendRecv(ObjmtronSerializer.parse("1.plus(a)"), 15_000L));
            LOG.debug("the peer's fail over the wire: %s", reply);
            assertTrue(reply.isFail() || reply.isCaughtFail(), Graphitty.string("a fail must come back as a fail, not %s", reply));
            final String message = reply.asFail().message();
            assertTrue(message.contains("unable to convert"), Graphitty.string("the peer's diagnostic must travel, got %s", message));
            assertFalse(message.contains("parse error"), Graphitty.string("the fail did not survive the wire: %s", message));
            assertFalse(message.contains("no reply from"), Graphitty.string("the trip timed out instead of matching its answer: %s", message));
            // THE TRIP'S TAG IS THE TRANSPORT'S, NOT THE FAIL'S: what comes back is addressed in THIS machine's fail
            // stack (~::proc/fail/_?incrq), never at the tag the connection minted to find the slot
            assertNotNull(reply.vid(), Graphitty.string("the re-homed fail must carry the stack address: %s", reply));
            assertTrue(reply.vid().toString().contains("::proc/fail/"),
                       Graphitty.string("a received fail belongs at the receiving machine's fail stack, got %s", reply.vid()));
        }
    }

    /**
     * TWO TRIPS IN FLIGHT, ONE OF THEM ABSENT. This is the case arrival order cannot serve: with more than one trip
     * outstanding an unanchored reply is not guessed at, so the absent one must arrive carrying its own tag. It is the
     * round trip equivalent of the pipelining a sharded scatter does — {@code cut} fires one {@code eval} per shard,
     * all awaited through futures on the same socket.
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's two overlapping round trips")
    @ParameterizedTest
    @CsvSource(value = {
            "plus(1)   % 1.plus(1)   % noobj  % 2",
            "34        % 1.plus(1)   % 34     % 2",
    }, delimiter = '%')
    void testOverlappingTripsEachAnswerThemselves(final String absentCode, final String presentCode,
                                                  final String absentExpected, final String presentExpected) {
        try (final RoundTripClient client = this.roundTripClient()) {
            // BOTH ARE SENT BEFORE EITHER IS INSPECTED: sendRecv hands back a future and ships on a virtual thread
            final Obj absent = client.wsRec.sendRecv(ObjmtronSerializer.parse(absentCode), 15_000L);
            final Obj present = client.wsRec.sendRecv(ObjmtronSerializer.parse(presentCode), 15_000L);
            checkEquality(LOG, ObjmtronSerializer.parse(presentExpected), FutureObj.resolveFuture(present), true);
            checkEquality(LOG, ObjmtronSerializer.parse(absentExpected), FutureObj.resolveFuture(absent), true);
        }
    }

    /**
     * A connected client for the round-trip rows, closed by try-with-resources. The rec is what a console connects with, so
     * {@code sendRecv} installs the socket's router here exactly as it does in the console.
     */
    /**
     * {@code HOST} and {@code PORT} as the round trip's server names itself: this box's {@code ::net/host}, as every
     * node of the cluster runs on it, and node 1's listener port
     */
    private static String served(final String text) {
        return text.replace("HOST", Machine.current().network().read(f(HOST)).uriValue().toString())
                .replace("PORT", String.valueOf(cluster.node(1).authority().port()));
    }

    private RoundTripClient roundTripClient() {
        return this.roundTripClient(false);
    }

    private RoundTripClient roundTripClient(final boolean headerAware) {
        final WebSocketRec wsRec = new WebSocketRec(mutableMap(
                uri(HOST), uri("ws://127.0.0.1:" + cluster.node(1).authority().port() + RemotePeerNode.MTRON_ROUTE),
                uri(IN), uri(MIME.MIMEType.APPLICATION_MTRON.value),
                uri(OUT), uri(MIME.MIMEType.APPLICATION_MTRON.value),
                uri(HEADER_AWARE), bool(headerAware)), WS_CLIENT_TID, null);
        return new RoundTripClient(wsRec, new WebSocketRecClient(wsRec));
    }

    private record RoundTripClient(WebSocketRec wsRec, WebSocketRecClient client) implements AutoCloseable {
        @Override
        public void close() {
            this.client.close();
        }
    }

    /**
     * JSON ALWAYS ANSWERS. JSON is lossy by design (that is what {@code out=application/x-mtron} is for), but a fail
     * must still produce a reply: the handler sends a CAUGHT fail, the json writer did not recognize one (a caught
     * fail answers {@code isFail()} false) and threw, {@code send} swallowed it, and the client waited out its deadline.
     * The text is compared as json, not parsed as mtron.
     */
    @Training.SkipTraining(reason = "the rows are json text, not mtron results")
    @ParameterizedTest
    @CsvSource(value = {
            "fail::[a]                              % \"a\"",
            "[a=>34]                                % {\"a\":34}",
            "34                                     % 34",
            // json has no comment to carry what a program printed: the answer is the value alone
            "1.print(+2)                            % 1",
    }, delimiter = '%')
    void testJsonAlwaysAnswers(final String code, final String expected) throws Exception {
        assertEquals(expected, ask("127.0.0.1", cluster.node(1).authority().port(), "?out=application/json", code));
    }

    /**
     * AN ANSWER THAT PRINTED LEADS WITH WHAT IT PRINTED, as {@code bin/wsplus} reads it: the frame's program printed on
     * the far side, not on its terminal, and the answer carries it as the std:out of its source header
     * ({@code [== | [std:out=>'3'] | ==] 1}), which the value's reader drops. An answer that printed nothing leads with
     * nothing, and a fail leads with what was printed before it. {@code \n} in the printed column is a line break.
     */
    @Training.SkipTraining(reason = "the rows are raw frames, read as bin/wsplus reads them")
    @ParameterizedTest
    @CsvSource(value = {
            "1.print(+2)                            % 1         % 3",
            "{1,2,3}.print(_).sum()                 % 6         % 123",
            "println(\"a\")                         % noobj     % a\\n",
            "1.print(\"before\").plus(b)            % <ERROR>   % before",
            "34                                     % 34        %",
    }, delimiter = '%')
    void testAnAnswerLeadsWithWhatItPrinted(final String code, final String expected, final String printed) throws Exception {
        final String reply = ask("127.0.0.1", cluster.node(1).authority().port(), code);
        this.checkAnswer(code, expected, reply);
        assertEquals(null == printed ? "" : printed.replace("\\n", "\n"), mSystem.Helper.printed(reply), reply);
        assertEquals(null != printed, reply.startsWith("[== | "), reply);
    }

    /**
     * A HEADER-AWARE CLIENT PRINTS WHAT THE FAR SIDE PRINTED, on the stdout of whoever asked (bound here as an
     * evaluation's host binds it), and answers the value alone: a print in a lane travels home. A client that is not
     * header aware answers the same value and drops the header with the frame's comments.
     */
    @Training.SkipTraining(reason = "the scenario is a Java client's round trip")
    @ParameterizedTest
    @CsvSource(value = {
            "true   % 1.print(+2)                    % 1     % 3",
            "false  % 1.print(+2)                    % 1     %",
            "true   % {1,2}.print(_).plus(1)         % {2,3} % 12",
            "true   % 34                             % 34    %",
    }, delimiter = '%')
    void testAHeaderAwareClientPrintsWhatTheFarSidePrinted(final boolean aware, final String code, final String expected,
                                                           final String printed) {
        try (final RoundTripClient client = this.roundTripClient(aware)) {
            final mSystem.Capture here = new mSystem.Capture();
            final Obj reply = here.call(() -> FutureObj.resolveFuture(client.wsRec.sendRecv(ObjmtronSerializer.parse(code), 15_000L)));
            checkEquality(LOG, ObjmtronSerializer.parse(expected), reply, true);
            assertEquals(null == printed ? "" : printed, here.text(), code);
        }
    }

    /**
     * The answer is a VALUE: it is parsed and compared, never applied (the suite's usual helpers apply an expected
     * call, which would hide exactly the difference this test is about).
     */
    private void checkAnswer(final String code, final String expected, final String reply) {
        LOG.debug("over the wire: %s => %s [expected:%s]", code, reply, expected);
        assertNotNull(reply, Graphitty.string("no reply to %s", code));
        final Obj answer = ObjmtronSerializer.parse(reply);
        if (expected.trim().equals("<ERROR>"))
            assertTrue(answer.stream().anyMatch(Obj::isFail), Graphitty.string("%s should answer a fail, but answered %s", code, reply));
        else
            checkEquality(LOG, ObjmtronSerializer.parse(expected), answer, true);
    }

    /**
     * One frame out, one frame back, over a raw socket: the reply's TEXT, as {@code bin/wsplus} prints it.
     * <p>
     * Every wait is bounded. The client is shut down with {@code shutdownNow()}, never {@code close()}: close waits
     * for every operation to finish, and the socket of a peer that never answered never finishes, so a failing row
     * would hang the suite instead of failing it.
     */
    private static String ask(final String host, final int port, final String code) throws Exception {
        return ask(host, port, "", code);
    }

    private static String ask(final String host, final int port, final String query, final String code) throws Exception {
        final CompletableFuture<String> reply = new CompletableFuture<>();
        final StringBuilder frame = new StringBuilder();
        final HttpClient http = HttpClient.newHttpClient();
        try {
            final WebSocket socket = http.newWebSocketBuilder()
                    .buildAsync(java.net.URI.create("ws://" + host + ":" + port + RemotePeerNode.MTRON_ROUTE + query), new WebSocket.Listener() {
                        @Override
                        public CompletionStage<?> onText(final WebSocket webSocket, final CharSequence data, final boolean last) {
                            frame.append(data);
                            if (last)
                                reply.complete(frame.toString());
                            webSocket.request(1);
                            return null;
                        }
                    }).get(10, TimeUnit.SECONDS);
            try {
                socket.sendText(code, true);
                return reply.get(30, TimeUnit.SECONDS);
            } finally {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "answered");
            }
        } finally {
            http.shutdownNow();
        }
    }
}
