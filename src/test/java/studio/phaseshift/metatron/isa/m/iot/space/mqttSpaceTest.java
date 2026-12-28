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
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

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
     * the test broker, on the loopback
     */
    private static final fURI BROKER = f("mqtt://127.0.0.1").port(PORT);
    /**
     * past the time the broker takes to forward a publish back to the client that sent it, on the loopback
     */
    private static final int ECHO_MS = 500;
    /**
     * the longest a subscription's code, run on a thread of its own, may take to be handed a write
     */
    private static final long AWAIT_MS = 5_000;

    public mqttSpaceTest() {
        super(() -> {
            try {
                return mqttSpace.of(rec(
                        uri(QPROC), lst(QCollection.subQ()),
                        uri(HOST), uri(BROKER),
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
     * A SPACE DROPS ITS OWN PUBLISHES THE BROKER FORWARDS BACK, the fix Marko approved on 2026-12-21 ("please fix the
     * mqtt subscription issue"), on MQTT 3, which has no noLocal ("we had to move to mqtt3"). Taken back, a write was read
     * through the space's serializer, which evaluates what it reads: a call's text evaluated to noobj, which deleted the
     * call the write had stored. Each row: the write % the key it stores a call at, which stores the same call once its
     * echo has come back. The row deletes its key after, since every later space in the class is sent the broker's
     * retained messages.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/held/a -> |plus(1)                     % $$/held/a",
            "$$/held/b -> |(plus(1).plus(2))           % $$/held/b",
            "<$$/held/c[int]> -> |plus(1)              % $$/held/c",
            "<$$/held/d?dom=int&rng=int> -> |plus(1)   % $$/held/d?dom=int&rng=int",
    })
    public void testACallIsNeverForwardedBack(final String write, final String key) {
        final fURI address = f(this.make(key));
        try {
            ObjmtronSerializer.parse(this.make(write)).apply();
            final List<Obj> stored = this.stored(address);
            // the key stores one call
            checkEquality(LOG, jnt(1), jnt(stored.stream().filter(Obj::isCall).count()), true);
            CommonUtil.sleepThread(ECHO_MS);
            checkEquality(LOG, lst(stored), lst(this.stored(address)), true);
        } finally {
            Machine.write(address, noobj());
        }
    }

    /**
     * A SUBSCRIPTION FIRES ONCE FOR EACH ENTRY WRITTEN: the space's write fires each ?subq subscription at the entry it
     * writes, a pattern write at each entry it is received at and not again at the pattern, and the write's echo, which the
     * broker forwards back to the space, is dropped and fires nothing. Each row: the address subscribed % the writes % how
     * often the subscription
     * fires. The row deletes what it wrote after, since every later space in the class is sent the broker's retained
     * messages.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/fired/a       % $$/fired/a -> 12                            % 1",
            "$$/fired/b/#     % $$/fired/b/c -> 'twelve'                    % 1",
            "$$/fired/+/d     % $$/fired/e/d -> [x=>12]                     % 1",
            "$$/fired/f/a     % $$/fired/f/a -> 1; <$$/fired/f/+> -> 7      % 2",
    })
    public void testASubscriptionFiresOncePerEntryWritten(final String subscription, final String write, final int fires) {
        final List<Obj> handed = new CopyOnWriteArrayList<>();
        try {
            Machine.write(f(this.make(subscription)).addQ(SUBQ), instLambda((pub, inst) -> {
                handed.add(pub);
                return noobj();
            }));
            ObjmtronSerializer.parse(this.make(write)).apply();
            // the subscription's code runs on a thread of its own (QCollection.publish), and an echo would come after
            awaits(() -> handed.size() >= fires, AWAIT_MS);
            CommonUtil.sleepThread(ECHO_MS);
            checkEquality(LOG, jnt(fires), jnt(handed.size()), true);
        } finally {
            Machine.write(f(this.make("$$/fired/#")), noobj());
        }
    }

    /**
     * A ROUTED SPACE FIRES ITS SUBSCRIPTIONS AT ITS ADDRESSES: a ?subq subscription is stored at the space's address
     * (z:fired/+), not at the topic the route publishes it at (z/fired/+). The space's own write fires it at the address
     * written, as the callback does for another client's publish, so each write fires it once. The test guards a pair of
     * changes, dropping the space's own echo and firing at the key: with neither it passes too, as the echo fired the
     * subscription once, and it goes red when one is reverted alone (dropping the echo alone never fires it for the
     * space's own write, and firing at the key alone fires it twice).
     */
    @Test
    public void testARoutedSpaceFiresItsSubscriptionsAtItsAddresses() {
        final mqttSpace routed = mqttSpace.of(rec(
                uri(QPROC), lst(QCollection.subQ()),
                uri(HOST), uri(BROKER),
                uri(PATTERN), uri("z:#"),
                uri(SERIALIZER), ObjmtronSerializer.single(),
                uri(ROUTE), rec(uri("z:"), uri("z/"))), f("::mem/space/z"));
        try {
            final List<Obj> handed = new CopyOnWriteArrayList<>();
            Machine.write(f("z:fired/+").addQ(SUBQ), instLambda((pub, inst) -> {
                handed.add(pub);
                return noobj();
            }));
            Machine.write(f("z:fired/space"), jnt(12));
            // another client publishes z:fired/device at the topic the route publishes it at
            final Mqtt5BlockingClient device = MqttClient.builder().identifier("z-device").serverHost(BROKER.host())
                    .serverPort(PORT).useMqttVersion5().buildBlocking();
            device.connect();
            device.publishWith().topic("z/fired/device").payload("13".getBytes(StandardCharsets.UTF_8)).send();
            device.disconnect();
            awaits(() -> handed.size() >= 2, AWAIT_MS);
            CommonUtil.sleepThread(ECHO_MS);
            checkEquality(LOG, lst(uri("z:fired/device"), uri("z:fired/space")),
                    lst(handed.stream().map(pub -> pub.asLst().lstValue().getFirst()).sorted(Comparator.comparing(Obj::toString)).toList()), true);
        } finally {
            Machine.write(f("z:fired/space"), noobj());
            routed.close();
        }
    }

    /**
     * the objs the space stores at an address
     */
    private List<Obj> stored(final fURI address) {
        return IteratorUtil.stream(this.space.directReader().apply(address)).map(Space.IdObj::obj).toList();
    }

}
