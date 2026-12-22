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

package studio.phaseshift.metatron.isa.m.iot.space;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.mqtt5.Mqtt5BlockingClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.furi.q.SubQTest;
import studio.phaseshift.metatron.isa.AbstractSpaceTest;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.iot.MoquetteServer;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.iotInstSet.IOT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * mqttSpace has different behavior (pub/sub messaging).
 * Excludes abstract tests as they don't apply to MQTT's pub/sub model.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mqttSpaceTest extends AbstractSpaceTest implements SubQTest, SweepTest {
    private static final int PORT = generatePort();
    /**
     * past the time the broker takes to hand a publish back to the client that sent it, on the loopback
     */
    private static final int ECHO_MS = 500;

    public mqttSpaceTest() {
        super(() -> {
            try {
                return mqttSpace.of(rec(
                        uri(QPROC), lst(QCollection.subQ()),
                        uri(HOST), uri("mqtt://127.0.0.1:" + PORT),
                        uri(PATTERN), uri("/t/#"),
                        uri(SERIALIZER), ObjmtronSerializer.single(), // USING MTRON SERIALIZER (JSON SERIALIZER ISN'T ONE-TO-ONE WITH TEST EXPECTATION TYPES)
                        uri(REWRITE), rel(uri("/t"), uri("/t"))), f("~/space/t"));
                //space.directWriter().apply(f("#"), noobj());
            } catch (Exception e) {
                throw MTronException.of(e);
            }
        });
        this.sleepBetweenReads = 20;
    }

    @BeforeAll
    public static void setupAll() {
        InstSet.importInstSet(IOT_ISA_TID);
        MoquetteServer.run(PORT);
    }

    @AfterAll
    public static void stopAll() {
        MoquetteServer.clear();
        MoquetteServer.stop();
        CommonUtil.sleepThread(1000);
    }

    /**
     * A SPACE NEVER HEARS ITS OWN WRITES (Marko, 2026-12-21: "please fix the mqtt subscription issue"): its subscription
     * asks the broker never to send it its own publishes (noLocal). Heard back, a write was read through the space's
     * serializer, which evaluates what it reads: a call's text evaluated to noobj, which deleted the call the write had
     * stored. Each row: the write % the key it stores a call at, which holds the same call once an echo would have come
     * back.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/held/a -> |plus(1)                     % $$/held/a",
            "$$/held/b -> |(plus(1).plus(2))           % $$/held/b",
            "<$$/held/c[int]> -> |plus(1)              % $$/held/c",
            "<$$/held/d?dom=int&rng=int> -> |plus(1)   % $$/held/d?dom=int&rng=int",
    })
    public void testACallIsNeverHeardBack(final String write, final String key) {
        final fURI address = f(this.make(key));
        final Obj written = ObjmtronSerializer.parse(this.make(write)).apply();
        assertFalse(written.isFail(), written::toString);
        final List<Obj> stored = this.stored(address);
        assertTrue(stored.stream().anyMatch(Obj::isCall), () -> write + " stored no call at " + address + ": " + stored);
        CommonUtil.sleepThread(ECHO_MS);
        assertEquals(stored, this.stored(address), () -> write + " was heard back at " + address);
    }

    /**
     * A SUBSCRIBER HEARS A WRITE ONCE: the write hands each ?subq subscription what it wrote, and the broker never hands
     * the write back (noLocal), so no echo hands it to them again. Each row: the address subscribed % the write.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/heard/a       % $$/heard/a -> 12",
            "$$/heard/b/#     % $$/heard/b/c -> 'twelve'",
            "$$/heard/+/d     % $$/heard/e/d -> [x=>12]",
    })
    public void testASubscriberHearsAWriteOnce(final String subscription, final String write) {
        final List<Obj> heard = new CopyOnWriteArrayList<>();
        Machine.write(f(this.make(subscription)).addQ(SUBQ), instLambda((pub, inst) -> {
            heard.add(pub);
            return noobj();
        }));
        final Obj written = ObjmtronSerializer.parse(this.make(write)).apply();
        assertFalse(written.isFail(), written::toString);
        CommonUtil.sleepThread(ECHO_MS);
        assertEquals(1, heard.size(), () -> write + " was heard " + heard);
    }

    /**
     * A ROUTED SPACE IS HEARD AT ITS ADDRESSES: a ?subq subscription is stored at the space's address (z:heard/+), not
     * at the topic the route publishes it at (z/heard/+). The space's own write fires the q-procs at its address, as
     * the callback fires them for another client's write, so each write is heard once, at the address written.
     */
    @Test
    public void testARoutedSpaceIsHeardAtItsAddresses() {
        final mqttSpace routed = mqttSpace.of(rec(
                uri(QPROC), lst(QCollection.subQ()),
                uri(HOST), uri("mqtt://127.0.0.1:" + PORT),
                uri(PATTERN), uri("z:#"),
                uri(SERIALIZER), ObjmtronSerializer.single(),
                uri(ROUTE), rec(uri("z:"), uri("z/"))), f("::mem/space/z"));
        try {
            final List<Obj> heard = new CopyOnWriteArrayList<>();
            Machine.write(f("z:heard/+").addQ(SUBQ), instLambda((pub, inst) -> {
                heard.add(pub);
                return noobj();
            }));
            Machine.write(f("z:heard/space"), jnt(12));
            // another client writes z:heard/device at the topic the route publishes it at
            final Mqtt5BlockingClient device = MqttClient.builder().identifier("z-device").serverHost("127.0.0.1")
                    .serverPort(PORT).useMqttVersion5().buildBlocking();
            device.connect();
            device.publishWith().topic("z/heard/device").payload("13".getBytes(StandardCharsets.UTF_8)).send();
            device.disconnect();
            CommonUtil.sleepThread(ECHO_MS);
            assertEquals(List.of("z:heard/device", "z:heard/space"),
                    heard.stream().map(pub -> pub.asLst().lstValue().getFirst().uriValue().toString()).sorted().toList(),
                    () -> "heard " + heard);
        } finally {
            routed.close();
        }
    }

    /**
     * the objs the space's store holds at an address
     */
    private List<Obj> stored(final fURI address) {
        return IteratorUtil.stream(this.space.directReader().apply(address)).map(Space.IdObj::obj).toList();
    }

}
