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

package studio.phaseshift.metatron.isa.m.iot.space.mqtt;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.CoreThread;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.DESC;
import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.Tokens.MACH_ISA_TID;
import static studio.phaseshift.metatron.Tokens.NOOBJ_TID;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.RUN;
import static studio.phaseshift.metatron.Tokens.STOP;
import static studio.phaseshift.metatron.Tokens.SUBQ;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DOCQ;
import static studio.phaseshift.metatron.isa.m.iot.space.mqtt.MqttPacket.Qos.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The mqtt_server, one component per test: a live socket against a live server, each test exercising a single
 * behavior — CONNECT/CONNACK, PINGREQ/PINGRESP, DISCONNECT retiring the session, a PUBLISH landing in the space
 * graph, the acknowledgment a qos-bearing PUBLISH earns, a SUBSCRIBE granted or refused, and the full delivery
 * loop (a subscriber's filter hearing a publish and the PUBLISH it earns in return).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mqttServerTest extends AbstractMetatronTest {

    private static final int WINDOW_MS = 5_000;

    /**
     * the subq-bearing space the server projects onto — mqtt topics are its addresses
     */
    private static final fURI FOUNDRY = f("/foundry");
    /**
     * a plain space without subq — a filter over it must be refused, not mutated
     */
    private static final fURI PLAIN = f("/plain");

    @BeforeAll
    public static void importMach() {
        // mtron's thread instructions (stop) live in /m/mach
        InstSet.importInstSet(MACH_ISA_TID);
    }

    public mqttServerTest() {
        final memSpace foundry = memSpace.of(FOUNDRY.extend(ALL), f("~::mem/space/mqtt/foundry"));
        foundry.addQ(QCollection.subQ());
        memSpace.of(PLAIN.extend(ALL), f("~::mem/space/mqtt/plain"));
    }

    // ======================== one exchange at a time ========================

    @Test
    public void connectAnswersConnAck() throws Exception {
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("kiln-gauge"));
                final MqttPacket connAck = MqttCodec.read(client.getInputStream());
                assertInstanceOf(MqttPacket.ConnAck.class, connAck);
                assertEquals(0, ((MqttPacket.ConnAck) connAck).returnCode());
            }
        }
    }

    @Test
    public void pingReqAnswersPingResp() throws Exception {
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("kiln-gauge"));
                readConnAck(client);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.PingReq());
                assertInstanceOf(MqttPacket.PingResp.class, MqttCodec.read(client.getInputStream()));
            }
        }
    }

    @Test
    public void disconnectRetiresTheSession() throws Exception {
        try (final Live live = serve()) {
            final Socket client = open(live.port());
            MqttCodec.write(client.getOutputStream(), connect("kiln-gauge"));
            readConnAck(client);
            assertTrue(awaitsCount(live.server(), 1), "session should be live after CONNECT");
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Disconnect());
            assertTrue(awaitsCount(live.server(), 0), "session should retire after DISCONNECT");
            client.close();
        }
    }

    /**
     * A SESSION READS ON A METATRON THREAD. A client's publish is written by its session's reader, a core thread of the
     * system executor (it blocks on the socket for the connection's life), which a subscriber's thread names as its
     * source; the reader is listed as running while the session lives and as ended once the client hangs up. The reader
     * was started by the handshake, a core thread too, which ended once the session was up.
     */
    @Test
    public void aSessionReadsOnAThreadTheExecutorLists() throws Exception {
        final fURI topic = FOUNDRY.extend("kiln/4/temp");
        final AtomicReference<AbstractThread> heardOn = new AtomicReference<>();
        // a typed subscription (pub in, noobj out), as the server registers its own
        Machine.write(topic.addQ(SUBQ), instLambda("kiln_watch", LST_TID, NOOBJ_TID, (pub, inst) -> {
            heardOn.compareAndSet(null, BootLoader.CURRENT_THREAD.get());
            return noobj();
        }));
        try (final Live live = serve()) {
            final Socket client = open(live.port());
            MqttCodec.write(client.getOutputStream(), connect("kiln-gauge"));
            readConnAck(client);
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic,
                    "{\"temp\":1180}".getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
            final long deadline = System.currentTimeMillis() + WINDOW_MS;
            while (null == heardOn.get() && System.currentTimeMillis() < deadline)
                Thread.sleep(20);
            assertNotNull(heardOn.get(), "the subscriber hears the publish");
            final fURI reader = heardOn.get().sourceVid().orElseThrow();
            final CoreThread readerThread = assertInstanceOf(CoreThread.class, Machine.read(reader),
                    "the publish is written on the session's reader, a core thread");
            assertTrue(listedThreads(RUN).contains(reader),
                () -> "listed as running while the session lives: " + listedThreads(RUN));
            final fURI handshake = readerThread.sourceVid().orElseThrow();
            assertInstanceOf(CoreThread.class, Machine.read(handshake), "the handshake started it, a core thread too");
            assertTrue(awaitsStopped(handshake, WINDOW_MS),
                () -> "and listed as ended once the session was up: " + listedThreads(STOP));
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Disconnect());
            assertTrue(awaitsStopped(reader, WINDOW_MS),
                () -> "the hang-up ends the reader: " + listedThreads(STOP));
            client.close();
        } finally {
            Machine.write(topic.addQ(SUBQ), noobj());
        }
    }

    /**
     * A STOPPED READER CLOSES ITS SESSION. mtron's stop on a session's reader closes the session's socket, which wakes
     * the read it is blocked in (a core thread's interrupt alone would not): the reader is listed as ended, the session
     * is retired and its client hung up on, while another client's session goes on being served.
     */
    @Test
    public void aStopOnTheReaderClosesItsSession() throws Exception {
        try (final Live live = serve();
             final Socket stopped = open(live.port());
             final Socket other = open(live.port())) {
            stopped.setSoTimeout(WINDOW_MS);
            other.setSoTimeout(WINDOW_MS);
            MqttCodec.write(stopped.getOutputStream(), connect("annealer-probe"));
            readConnAck(stopped);
            MqttCodec.write(other.getOutputStream(), connect("quench-gauge"));
            readConnAck(other);
            assertTrue(awaitsCount(live.server(), 2), "both sessions are live");
            final fURI reader = awaitsReader("annealer-probe");
            instructThread(reader, "stop");
            assertTrue(awaitsStopped(reader, WINDOW_MS),
                    () -> "a stopped reader is listed as ended: " + listedThreads(RUN));
            assertTrue(awaitsCount(live.server(), 1), "its session is retired");
            assertEquals(-1, stopped.getInputStream().read(), "its client is hung up on");
            MqttCodec.write(other.getOutputStream(), new MqttPacket.PingReq());
            assertInstanceOf(MqttPacket.PingResp.class, MqttCodec.read(other.getInputStream()),
                    "the other client's session is still served");
        }
    }

    /**
     * A STOP DURING A PUBLISH SERVES NOTHING BEHIND IT. The reader is held in a publish (a guard on the topic's space
     * waits, swallowing any interrupt) with another PUBLISH buffered behind it when it is stopped. Its stop closes the
     * session before it interrupts, so the held publish finishes and the reader then finds the session hung up: the
     * buffered packet never lands, and the stop is not lost to the swallowed interrupt.
     */
    @Test
    public void aStopDuringAPublishServesNothingBehindIt() throws Exception {
        final fURI held = FOUNDRY.extend("annealer/3/temp");
        final fURI behind = FOUNDRY.extend("annealer/4/temp");
        final CountDownLatch writing = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicBoolean holding = new AtomicBoolean(true);
        Machine.current().memory().<Space>getSpaceFor(held).addQ(QProc.Helper.build(f("/m/qproc/kiln_hold"), f("kiln_hold"))
                .qlessWrite((vid, obj) -> {
                    if (holding.get() && vid.hasPrefix(held)) {
                        writing.countDown();
                        try {
                            release.await(WINDOW_MS, TimeUnit.MILLISECONDS);
                        } catch (final InterruptedException e) {
                            // swallowed: the stop's interrupt never reaches the reader's loop
                        }
                    }
                    return noobj();
                }).create());
        try (final Live live = serve();
             final Socket client = open(live.port())) {
            client.setSoTimeout(WINDOW_MS);
            MqttCodec.write(client.getOutputStream(), connect("annealer-probe"));
            readConnAck(client);
            final fURI reader = awaitsReader("annealer-probe");
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(held,
                    "{\"temp\":1040}".getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
            assertTrue(writing.await(WINDOW_MS, TimeUnit.MILLISECONDS), "the reader is held in the publish");
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(behind,
                    "{\"temp\":1120}".getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
            instructThread(reader, "stop");
            release.countDown();
            assertTrue(awaitsStopped(reader, WINDOW_MS),
                    () -> "a stopped reader is listed as ended: " + listedThreads(RUN));
            assertTrue(awaitsCount(live.server(), 0), "its session is retired");
            assertTrue(await(behind).isNoObj(), "the packet behind the held publish never lands");
        } finally {
            holding.set(false);
            release.countDown();
        }
    }

    /**
     * A HANDSHAKE THAT CANNOT BE MADE REFUSES ITS CONNECTION, NEVER THE ACCEPTOR. Making the handshake's thread writes
     * it at its vid; with that write refused, the connection is closed unanswered, and the next client, once threads
     * can be made again, is answered by the same acceptor.
     */
    @Test
    public void aHandshakeThatCannotBeMadeRefusesOnlyItsConnection() throws Exception {
        final AtomicBoolean refusing = new AtomicBoolean(false);
        try (final Live live = serve()) {
            refuseThreads(Machine.current(), refusing);
            refusing.set(true);
            try (final Socket refused = open(live.port())) {
                // well inside the handshake's own connect timeout: a close seen here is the refusal, at once, never a
                // handshake that gave up on a client that sent nothing
                refused.setSoTimeout(1_000);
                assertEquals(-1, refused.getInputStream().read(), "the refused connection is closed unanswered");
            }
            refusing.set(false);
            try (final Socket client = open(live.port())) {
                client.setSoTimeout(WINDOW_MS);
                MqttCodec.write(client.getOutputStream(), connect("kiln-gauge"));
                readConnAck(client);
            }
        } finally {
            refusing.set(false);
        }
    }

    // ======================== the write half: a publish is a space write ========================

    @Test
    public void publishLandsInTheSpaceGraph() throws Exception {
        final fURI topic = FOUNDRY.extend("press/1/temp");
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("press-arm"));
                readConnAck(client);
                final byte[] payload = "{\"temp\":907}".getBytes(StandardCharsets.UTF_8);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic, payload, AT_MOST_ONCE, false, false, 0));
                final Obj value = await(topic);
                assertEquals(907, value.asRec().at(uri("temp")).intValue());
            }
        }
    }

    @Test
    public void qos1PublishEarnsAPubAck() throws Exception {
        final fURI topic = FOUNDRY.extend("press/1/temp");
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("press-arm"));
                readConnAck(client);
                final byte[] payload = "{\"temp\":907}".getBytes(StandardCharsets.UTF_8);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic, payload, AT_LEAST_ONCE, false, false, 41));
                final MqttPacket reply = MqttCodec.read(client.getInputStream());
                assertInstanceOf(MqttPacket.PubAck.class, reply);
                assertEquals(41, ((MqttPacket.PubAck) reply).packetId());
            }
        }
    }

    @Test
    public void qos2PublishEarnsAPubRec() throws Exception {
        final fURI topic = FOUNDRY.extend("press/1/temp");
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("press-arm"));
                readConnAck(client);
                final byte[] payload = "{\"temp\":907}".getBytes(StandardCharsets.UTF_8);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic, payload, EXACTLY_ONCE, false, false, 42));
                final MqttPacket reply = MqttCodec.read(client.getInputStream());
                assertInstanceOf(MqttPacket.PubRec.class, reply);
                assertEquals(42, ((MqttPacket.PubRec) reply).packetId());
            }
        }
    }

    // ======================== the read half: a subscribe, granted or refused ========================

    @Test
    public void subscribeIsGrantedOverASubqSpace() throws Exception {
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("melter"));
                readConnAck(client);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(7,
                        List.of(new MqttPacket.Subscription(FOUNDRY.extend("press/#"), AT_MOST_ONCE))));
                readSubAck(client, 7, List.of(0));
            }
        }
    }

    @Test
    public void subscribeIsRefusedOverAPlainSpace() throws Exception {
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())
            ) {
                MqttCodec.write(client.getOutputStream(), connect("melter"));
                readConnAck(client);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(8,
                        List.of(new MqttPacket.Subscription(PLAIN.extend("press/#"), AT_MOST_ONCE))));
                // 0x80 — the address is not subscribable, not a silent no-op
                readSubAck(client, 8, List.of(0x80));
            }
        }
    }

    // ======================== the whole loop: subscribe + publish = delivery ========================

    @Test
    public void subscriberHearsThePublishItsFilterCovers() throws Exception {
        final fURI topic = FOUNDRY.extend("press/1/temp");
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())) {
                MqttCodec.write(client.getOutputStream(), connect("melter"));
                readConnAck(client);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(9,
                        List.of(new MqttPacket.Subscription(FOUNDRY.extend("press/#"), AT_MOST_ONCE))));
                readSubAck(client, 9, List.of(0));
                final byte[] payload = "{\"temp\":907}".getBytes(StandardCharsets.UTF_8);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic, payload, AT_MOST_ONCE, false, false, 0));
                // the delivery rides the subq virtual thread, the queue and the dispatch thread — poll for it
                final MqttPacket delivered = readWithin(client, WINDOW_MS);
                assertInstanceOf(MqttPacket.Publish.class, delivered);
                final MqttPacket.Publish pub = (MqttPacket.Publish) delivered;
                assertEquals(topic, pub.topic());
                final Obj value = ObjJSONSerializer.simple().inputBytes(pub.payload());
                assertEquals(907, value.asRec().at(uri("temp")).intValue());
            }
        }
    }

    @Test
    public void rootWildcardHearsAnyTopicOnASubqSpace() throws Exception {
        final fURI topic = FOUNDRY.extend("anneal/1/temp");
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())) {
                MqttCodec.write(client.getOutputStream(), connect("root-listener"));
                readConnAck(client);
                // a root # fans the delivery code out to every space that declares subq — granted, and a write to
                // any topic the foundry space covers reaches the subscriber (a topic no subq space covers would not)
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(31,
                        List.of(new MqttPacket.Subscription(ALL, AT_MOST_ONCE))));
                readSubAck(client, 31, List.of(0));
                final byte[] payload = "{\"temp\":820}".getBytes(StandardCharsets.UTF_8);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic, payload, AT_MOST_ONCE, false, false, 0));
                final MqttPacket delivered = readWithin(client, WINDOW_MS);
                assertInstanceOf(MqttPacket.Publish.class, delivered);
                final MqttPacket.Publish pub = (MqttPacket.Publish) delivered;
                assertEquals(topic, pub.topic());
                assertEquals(820, ObjJSONSerializer.simple().inputBytes(pub.payload()).asRec().at(uri("temp")).intValue());
            }
        }
    }

    // ======================== the broker's own namespace: $SYS ========================

    @Test
    public void sysServesTheBrokerItself() throws Exception {
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())) {
                MqttCodec.write(client.getOutputStream(), connect("dial-thermometer"));
                readConnAck(client);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(21,
                        List.of(new MqttPacket.Subscription(f("$SYS/broker/#"), AT_MOST_ONCE))));
                // Nine broker leaves and the SUBACK share this socket. The ACK can arrive after all nine.
                final List<MqttPacket> burst = readSubAckBurst(client, 21, List.of(0), 10);
                final Map<String, Obj> tree = new LinkedHashMap<>();
                burst.stream().filter(MqttPacket.Publish.class::isInstance).map(MqttPacket.Publish.class::cast)
                        .forEach(pub -> tree.put(pub.topic().toString(), ObjJSONSerializer.simple().inputBytes(pub.payload())));
                assertEquals("mqtt 3.1.1 / metatron", tree.get("$SYS/broker/version").strValue());
                assertEquals(1, tree.get("$SYS/broker/load/clients").intValue());
            }
        }
    }

    @Test
    public void sysClientsClimbAsASecondClientJoins() throws Exception {
        try (final Live live = serve()) {
            final Socket watcher = open(live.port());
            final Socket joiner = open(live.port());
            MqttCodec.write(watcher.getOutputStream(), connect("tally-keeper"));
            readConnAck(watcher);
            MqttCodec.write(watcher.getOutputStream(), new MqttPacket.Subscribe(22,
                    List.of(new MqttPacket.Subscription(f("$SYS/broker/load/clients"), AT_MOST_ONCE))));
            // the ack and the initial leaf race on the same socket — judge both from the burst
            final List<MqttPacket> burst = readSubAckBurst(watcher, 22, List.of(0), 2);
            final MqttPacket first = burst.stream().filter(MqttPacket.Publish.class::isInstance).findFirst()
                    .orElseThrow(() -> new AssertionError("no initial leaf in the burst: " + burst));
            assertEquals(1, ObjJSONSerializer.simple().inputBytes(((MqttPacket.Publish) first).payload()).intValue());
            MqttCodec.write(joiner.getOutputStream(), connect("second-hand"));
            readConnAck(joiner);
            // the join is the moment that earns the watcher its push — the new count, derived on read
            final MqttPacket pushed = readWithin(watcher, WINDOW_MS);
            assertInstanceOf(MqttPacket.Publish.class, pushed);
            assertEquals(2, ObjJSONSerializer.simple().inputBytes(((MqttPacket.Publish) pushed).payload()).intValue());
            joiner.close();
            watcher.close();
        }
    }

    @Test
    public void aForgedSysPublishSpendsNothing() throws Exception {
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())) {
                MqttCodec.write(client.getOutputStream(), connect("forged-entry"));
                readConnAck(client);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(23,
                        List.of(new MqttPacket.Subscription(f("$SYS/broker/version"), AT_MOST_ONCE))));
                // the ack and the leaf race on the same socket — read the burst and judge both from it
                readSubAckBurst(client, 23, List.of(0), 2);
                // the forged publish is dropped, never written — so the broker's own value answers a fresh read
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(f("$SYS/broker/version"),
                        "a forged entry".getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(24,
                        List.of(new MqttPacket.Subscription(f("$SYS/broker/version"), AT_MOST_ONCE))));
                final List<MqttPacket> burst = readSubAckBurst(client, 24, List.of(0), 2);
                final MqttPacket still = burst.stream().filter(MqttPacket.Publish.class::isInstance).findFirst()
                        .orElseThrow(() -> new AssertionError("no version leaf in the burst: " + burst));
                assertEquals("mqtt 3.1.1 / metatron",
                        ObjJSONSerializer.simple().inputBytes(((MqttPacket.Publish) still).payload()).strValue());
            }
        }
    }

    @Test
    public void theRouteRemapsSysOntoTheServer() throws Exception {
        try (final Live live = serve()) {
            final Obj table = live.server().atDirect(uri(ROUTE));
            assertInstanceOf(Rec.class, table);
            // the listener's table is <level> => <path => target>: this level's row carries the $SYS remap
            final boolean hasSys = table.asRec()
                    .elements()
                    .map(Rel::second)
                    .anyMatch(row -> row.isRec() && row.asRec().keys().anyMatch(key -> key.isUri()
                            && "$SYS".equals(key.uriValue()
                                    .path()
                                    .stream()
                                    .filter(segment -> !segment.isEmpty())
                                    .findFirst()
                                    .orElse(""))));
            assertTrue(hasSys, "the broker's own $SYS route is in its table: " + table);
            assertTrue(live.server().sys().atDirect(uri("broker")).isRec(), "the SYS tree hangs off the broker itself");
        }
    }

    /**
     * THE ROW ANSWERS THE TREE AT ITS OWN PATH. {@code $SYS/broker} already names the broker segment, so its target
     * is the SYS rec's broker child — never the SYS field, which would serve that segment twice.
     */
    @Test
    public void theSysRouteAnswersTheBrokerSubtree() throws Exception {
        try (final Live live = serve()) {
            final Obj row = live.server()
                    .atDirect(uri(ROUTE))
                    .asRec()
                    .elements()
                    .map(Rel::second)
                    .filter(Obj::isRec)
                    .flatMap(level -> level.asRec().elements())
                    .filter(rel -> rel.first().isUri() && "$SYS/broker".equals(rel.first().uriValue().toString()))
                    .map(Rel::second)
                    .findFirst()
                    .orElse(noobj());
            assertInstanceOf(Rec.class, row, "the $SYS/broker row names a rec");
            assertEquals("mqtt 3.1.1 / metatron", row.asRec().atDirect(uri("version")).strValue());
            assertTrue(row.asRec().atDirect(uri("broker")).isNoObj(),
                    "the row is the broker subtree, not the SYS field that starts with broker");
        }
    }

    // ======================== the socket's own analysis: message directions are accesses ========================

    /**
     * A MESSAGE'S DIRECTION IS ITS ACCESS. A received message is a READ at its topic, the delivery it earns a WRITE
     * at the topic it carries, a live connection the one gauge — all in the analyzer the socket's own {@code ?analq}
     * holds. The MQTT-standard counters ({@code messages/received}, {@code messages/sent}) are recorded beside them,
     * and the {@code $SYS} leaves mirror those same probes.
     */
    @Test
    public void theSocketAnalysisCountsMessagesInAndOut() throws Exception {
        final fURI topic = FOUNDRY.extend("press/1/temp");
        try (final Live live = serve()) {
            try (final Socket client = open(live.port())) {
                MqttCodec.write(client.getOutputStream(), connect("meter-minder"));
                readConnAck(client);
                // a subscriber, so the message in earns a message out — both directions of the access
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(12,
                        List.of(new MqttPacket.Subscription(FOUNDRY.extend("press/#"), AT_MOST_ONCE))));
                readSubAck(client, 12, List.of(0));
                final byte[] payload = "{\"temp\":907}".getBytes(StandardCharsets.UTF_8);
                MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(topic, payload, AT_MOST_ONCE, false, false, 0));
                // the delivery rides the queue and the dispatch thread — drain it, then poll the analysis it moved
                assertInstanceOf(MqttPacket.Publish.class, readWithin(client, WINDOW_MS));
                final fURI analysisAddress = live.server().origin().extend(ALL).addQ("analq");
                assertTrue(awaitsAnalysis(analysisAddress, analysis ->
                                count(analysis, "read/count") >= 1L
                                        && count(analysis, "write/count") >= 1L
                                        && count(analysis, "messages/received") >= 1L
                                        && count(analysis, "messages/sent") >= 1L
                                        && analysis.at(uri("connections")).realValue() >= 1.0d),
                        "the socket's own analysis counts the message in, the delivery out and the live connection");
                final Rec analysis = Machine.read(analysisAddress).asRec();
                assertInstanceOf(Rec.class, analysis.at(uri("messages")), "messages is a rec of its own probes: " + analysis);
                assertTrue(analysis.at(uri("messages")).asRec().at(uri("received")).isInt(),
                        "the received message is a counter: " + analysis);
                // THE $SYS SOURCE IS THE SAME ANALYZER: the leaf the wire serves resolves the flat probe
                assertTrue(live.server().sys().at(uri("broker/messages/received")).intValue() >= 1L,
                        "the $SYS leaf mirrors the analyzer's messages/received: " + live.server().sys());
            }
        }
    }

    // ======================== the request topics: $eval and $from ========================

    /**
     * An $eval request: the payload IS the mtron expression; the answer rides back on the topic the request came
     * from, straight down the requesting session's socket — the client never subscribes.
     */
    @Test
    public void anEvalRequestIsAnsweredOnTheTopicItWasSentTo() throws Exception {
        try (final Live live = serve();
             final Socket client = open(live.port())) {
            client.setSoTimeout(WINDOW_MS);
            MqttCodec.write(client.getOutputStream(), connect("annealer-probe"));
            readConnAck(client);
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(f("$eval"),
                    "{1040,1120,980}.sum()".getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
            final MqttPacket answer = MqttCodec.read(client.getInputStream());
            assertInstanceOf(MqttPacket.Publish.class, answer);
            assertEquals(f("$eval"), ((MqttPacket.Publish) answer).topic());
            assertEquals(jnt(3140), ObjJSONSerializer.simple().inputBytes(((MqttPacket.Publish) answer).payload()));
        }
    }

    /**
     * A $from request: the payload IS the address; the value at that address rides back on the topic the request
     * came from. The data itself was laid by an ordinary publish — the request topics read the space graph, they
     * do not store.
     */
    @Test
    public void aFromRequestIsAnsweredWithTheValueAtTheAddressItWasSent() throws Exception {
        try (final Live live = serve();
             final Socket client = open(live.port())) {
            client.setSoTimeout(WINDOW_MS);
            MqttCodec.write(client.getOutputStream(), connect("kiln-gauge"));
            readConnAck(client);
            final fURI crucible = FOUNDRY.extend("crucible/7");
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(crucible,
                    "{\"charge\":42}".getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Publish(f("$from"),
                    crucible.toString().getBytes(StandardCharsets.UTF_8), AT_MOST_ONCE, false, false, 0));
            final MqttPacket answer = MqttCodec.read(client.getInputStream());
            assertInstanceOf(MqttPacket.Publish.class, answer);
            assertEquals(f("$from"), ((MqttPacket.Publish) answer).topic());
            // a value that crosses the wire carries no vid (Space.Helper.strip) — the read at home stamps one
            assertEquals(Machine.read(crucible).vid(null), ObjJSONSerializer.simple().inputBytes(((MqttPacket.Publish) answer).payload()));
        }
    }

    /**
     * The request topics are publish-only: a subscription to $eval or $from is refused (0x80), the same refusal a
     * filter over a space without subq earns — a request topic asks for an answer, not a fan-out.
     */
    @Test
    public void subscriptionsToTheRequestTopicsAreRefused() throws Exception {
        try (final Live live = serve();
             final Socket client = open(live.port())) {
            client.setSoTimeout(WINDOW_MS);
            MqttCodec.write(client.getOutputStream(), connect("annealer-probe"));
            readConnAck(client);
            MqttCodec.write(client.getOutputStream(), new MqttPacket.Subscribe(1,
                    List.of(new MqttPacket.Subscription(f("$eval"), AT_MOST_ONCE),
                            new MqttPacket.Subscription(f("$from"), AT_MOST_ONCE))));
            readSubAck(client, 1, List.of(0x80, 0x80));
        }
    }

    // ======================== stress: many parallel subscribers and publishers ========================

    @Test
    public void stressManyParallelSubscribersAndPublishers() throws Exception {
        final int subscribers = 8;
        final int publishers = 8;
        final int topicsPerPublisher = 40;
        final int total = publishers * topicsPerPublisher;
        final Random random = new Random(0x575E55);

        try (final Live live = serve()) {
            // the publish plan — every topic is unique (publisher, index) and carries a distinct value, to prove the
            // round-trip
            final Map<fURI, Long> plan = new LinkedHashMap<>();
            for (int p = 0; p < publishers; p++)
                for (int t = 0; t < topicsPerPublisher; t++) {
                    final fURI topic = FOUNDRY.extend("mill").extend(Integer.toHexString(random.nextInt()))
                            .extend(String.valueOf(p)).extend(String.valueOf(t));
                    plan.put(topic, random.nextLong(1_000_000L));
                }
            final List<Map.Entry<fURI, Long>> entries = new ArrayList<>(plan.entrySet());

            // connect and subscribe every watcher up front, so no publish lands before its filter is registered
            final List<Socket> watchers = new ArrayList<>();
            for (int s = 0; s < subscribers; s++) {
                final Socket socket = open(live.port());
                MqttCodec.write(socket.getOutputStream(), connect("watcher-" + s));
                readConnAck(socket);
                MqttCodec.write(socket.getOutputStream(), new MqttPacket.Subscribe(70 + s,
                        List.of(new MqttPacket.Subscription(FOUNDRY.extend(ALL), AT_MOST_ONCE))));
                readSubAck(socket, 70 + s, List.of(0));
                watchers.add(socket);
            }

            final ExecutorService pool = Executors.newFixedThreadPool(subscribers + publishers);
            try {
                // every watcher drains the same full stream, concurrently
                final List<Future<Map<fURI, Long>>> reads = new ArrayList<>();
                for (final Socket socket : watchers)
                    reads.add(pool.submit(() -> {
                        final Map<fURI, Long> seen = new HashMap<>();
                        for (int i = 0; i < total; i++) {
                            final MqttPacket.Publish pub = (MqttPacket.Publish) readWithin(socket, WINDOW_MS);
                            seen.put(pub.topic(), ObjJSONSerializer.simple().inputBytes(pub.payload())
                                    .asRec().at(uri("temp")).intValue());
                        }
                        return seen;
                    }));

                // and every publisher writes its own slice, concurrently
                final List<Future<?>> writes = new ArrayList<>();
                for (int p = 0; p < publishers; p++) {
                    final int from = p * topicsPerPublisher;
                    final int to = from + topicsPerPublisher;
                    final String clientId = "caster-" + p;
                    writes.add(pool.submit(() -> {
                        try (final Socket socket = open(live.port())) {
                            MqttCodec.write(socket.getOutputStream(), connect(clientId));
                            readConnAck(socket);
                            for (int i = from; i < to; i++) {
                                final Map.Entry<fURI, Long> entry = entries.get(i);
                                MqttCodec.write(socket.getOutputStream(), new MqttPacket.Publish(entry.getKey(),
                                        ("{\"temp\":" + entry.getValue() + "}").getBytes(StandardCharsets.UTF_8),
                                        AT_MOST_ONCE, false, false, 0));
                            }
                        }
                        return null;
                    }));
                }

                for (final Future<?> write : writes)
                    write.get(); // surface any publisher failure
                for (final Future<Map<fURI, Long>> read : reads)
                    assertEquals(plan, read.get(), "every watcher must hear every publish exactly once");
            } finally {
                pool.shutdownNow();
                for (final Socket socket : watchers)
                    socket.close();
            }
        }
    }

    // ======================== plumbing ========================

    /**
     * A served server plus the port it listens on — closed on exit.
     */
    private static final class Live implements AutoCloseable {
        private final mqttServer server;
        private final int port;

        private Live(final mqttServer server, final int port) {
            this.server = server;
            this.port = port;
        }

        mqttServer server() {
            return this.server;
        }

        int port() {
            return this.port;
        }

        @Override
        public void close() {
            this.server.close();
        }
    }

    /**
     * Serve a fresh server on a probe-verified free port — the origin built with the fURI API, never string
     * concatenation.
     */
    private Live serve() {
        final int port = generatePort();
        final fURI origin = f("mqtt://127.0.0.1").port(port);
        return new Live((mqttServer) mqttServer.serve(origin), port);
    }

    private static Socket open(final int port) throws IOException {
        return new Socket("127.0.0.1", port);
    }

    private static MqttPacket.Connect connect(final String clientId) {
        return new MqttPacket.Connect(clientId, true, 30, null, null, AT_MOST_ONCE, false, null, null);
    }

    private static void readConnAck(final Socket client) throws IOException {
        assertInstanceOf(MqttPacket.ConnAck.class, MqttCodec.read(client.getInputStream()));
    }

    private static void readSubAck(final Socket client, final int packetId, final List<Integer> codes) throws IOException {
        final MqttPacket reply = MqttCodec.read(client.getInputStream());
        assertInstanceOf(MqttPacket.SubAck.class, reply);
        final MqttPacket.SubAck subAck = (MqttPacket.SubAck) reply;
        assertEquals(packetId, subAck.packetId());
        assertEquals(codes, subAck.returnCodes());
    }

    /**
     * Read a burst holding a SubAck and the $SYS leaves its subscription immediately earned — the ack and the
     * leaves race on the same socket, so the SubAck is judged from the burst, not as the first packet. A leaf can
     * also be pushed twice around the connect/subscribe race, so the ack is found by its packet id and the window
     * keeps reading until it arrives. The burst is returned so the caller can judge the leaves too.
     */
    private static List<MqttPacket> readSubAckBurst(final Socket client, final int packetId, final List<Integer> codes,
                                                    final int count) throws IOException {
        final List<MqttPacket> burst = new ArrayList<>(readBurst(client, count));
        final long deadline = System.currentTimeMillis() + WINDOW_MS;
        while (burst.stream().noneMatch(packet -> packet instanceof MqttPacket.SubAck ack && ack.packetId() == packetId)) {
            final long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0)
                break;
            client.setSoTimeout((int) remaining);
            try {
                burst.add(MqttCodec.read(client.getInputStream()));
            } catch (final SocketTimeoutException e) {
                break; // the window closed; whatever arrived stands
            }
        }
        final MqttPacket subAck = burst.stream()
                .filter(packet -> packet instanceof MqttPacket.SubAck ack && ack.packetId() == packetId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no SubAck in the burst: " + burst));
        assertEquals(codes, ((MqttPacket.SubAck) subAck).returnCodes());
        return burst;
    }

    private static MqttPacket readWithin(final Socket client, final int windowMs) throws IOException {
        final long deadline = System.currentTimeMillis() + windowMs;
        while (true) {
            final long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0)
                throw new AssertionError("no packet within " + windowMs + " ms");
            client.setSoTimeout((int) remaining);
            try {
                return MqttCodec.read(client.getInputStream());
            } catch (final SocketTimeoutException e) {
                // keep polling — the delivery may still be on its way
            }
        }
    }

    /**
     * Read packets off the wire until enough arrive or the window closes — a $SYS burst is ack-and-leaves
     * in whatever order the dispatch thread and the reader thread choose.
     */
    private static List<MqttPacket> readBurst(final Socket client, final int count) throws IOException {
        final List<MqttPacket> burst = new ArrayList<>();
        final long deadline = System.currentTimeMillis() + WINDOW_MS;
        while (burst.size() < count) {
            final long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0)
                break;
            client.setSoTimeout((int) remaining);
            try {
                burst.add(MqttCodec.read(client.getInputStream()));
            } catch (final SocketTimeoutException e) {
                break; // the window closed; whatever arrived stands
            }
        }
        return burst;
    }

    /**
     * Poll an address until it answers, or noobj once the deadline passes.
     */
    private static Obj await(final fURI address) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + WINDOW_MS;
        while (System.currentTimeMillis() < deadline) {
            final Obj value = Machine.read(address);
            if (!value.isNoObj())
                return value;
            Thread.sleep(20);
        }
        return noobj();
    }

    /**
     * The vid of a client's session reader once the executor lists it as running: the running thread documented as
     * {@code mqtt-session-<client>-reader}. Asserted present.
     */
    private static fURI awaitsReader(final String clientId) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + WINDOW_MS;
        while (System.currentTimeMillis() < deadline) {
            final Optional<fURI> reader = listedThreads(RUN).stream()
                    .filter(vid -> str("mqtt-session-" + clientId + "-reader")
                            .equals(Machine.read(vid.addQ(DOCQ)).orElse(rec0()).at(uri(DESC))))
                    .findFirst();
            if (reader.isPresent())
                return reader.get();
            Thread.sleep(20);
        }
        return fail("the session reader of " + clientId + " is not listed as running: " + listedThreads(RUN));
    }

    private static boolean awaitsCount(final mqttServer server, final int count) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + WINDOW_MS;
        while (System.currentTimeMillis() < deadline) {
            if (server.sessionCount() == count)
                return true;
            Thread.sleep(20);
        }
        return false;
    }

    /**
     * Poll a socket's own access analysis until its meters satisfy the condition — the message and the delivery are
     * counted on their own threads, so a probe cannot judge the counters the moment the wire goes quiet.
     */
    private static boolean awaitsAnalysis(final fURI analysisAddress, final Predicate<Rec> ready) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + WINDOW_MS;
        while (System.currentTimeMillis() < deadline) {
            final Obj analysis = Machine.read(analysisAddress);
            if (analysis.isRec() && ready.test(analysis.asRec()))
                return true;
            Thread.sleep(20);
        }
        return false;
    }

    /**
     * One counter's value at a nested probe ({@code read/count}, {@code messages/received}), 0 while the probe is absent.
     */
    private static long count(final Rec analysis, final String probe) {
        final Obj meter = analysis.at(uri(probe));
        return meter.isInt() ? meter.intValue() : 0L;
    }

    /**
     * A MQTT SERVER TAKES THE ANALQ ITS CONFIG DECLARES, as every server does (Listener.declare): its cap is the
     * one stated, in place of the analq it is built with
     */
    @Test
    void testAMqttServerTakesTheAnalqItsConfigDeclares() throws Exception {
        final int port;
        try (final java.net.ServerSocket free = new java.net.ServerSocket(0)) {
            port = free.getLocalPort();
        }
        final studio.phaseshift.metatron.furi.fURI origin = studio.phaseshift.metatron.furi.fURI.Singleton.f("mqtt://127.0.0.1:" + port);
        final studio.phaseshift.metatron.furi.QProc declared = studio.phaseshift.metatron.furi.q.QCollection.analQ(
                studio.phaseshift.metatron.isa.m.type.impl.MRec.rec(studio.phaseshift.metatron.isa.m.type.impl.MUri.uri("read"),
                        studio.phaseshift.metatron.isa.m.type.impl.MType.T(studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis.COUNTER_TID)));
        final studio.phaseshift.metatron.isa.m.mach.type.network.Listener server = mqttServer.of(studio.phaseshift.metatron.isa.m.type.impl.MRec.rec(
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
