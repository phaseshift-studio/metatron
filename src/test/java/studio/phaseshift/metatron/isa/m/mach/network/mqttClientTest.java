/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 *  You should have received a copy of the GNU Affero General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.space.mqtt.mqttClient;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer.MQTT_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The mqtt protocol client against a live {@link mqttServer}: the client contract — to, from, eval, and a
 * connection that is live while the server is up.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mqttClientTest extends AbstractClientTest {

    private static Listener server;
    private static int port;

    @BeforeAll
    static void start() {
        port = generatePort();
        server = mqttServer.serve(f("mqtt://localhost:" + port));
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @Override
    protected Client newClient() {
        return new mqttClient(mutableMap(uri(HOST), uri(f().scheme("mqtt").authority("localhost").port(port))), MQTT_CLIENT_TID, null);
    }

    @Test
    void concurrentEvaluationsReturnToTheirCallers() throws Exception {
        final Machine machine = Machine.current();
        final CountDownLatch start = new CountDownLatch(1);
        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            final List<Future<Obj>> answers = IntStream.range(0, 12)
                    .mapToObj(i -> executor.submit(() -> {
                        start.await();
                        return Machine.Helper.evalAt(machine, () -> this.client.eval(jnt(i)));
                    })).toList();
            start.countDown();
            for (int i = 0; i < answers.size(); i++)
                checkEquality(LOG, jnt(i), answers.get(i).get(10, TimeUnit.SECONDS), true);
        }
    }

    @Override
    protected boolean supportsEval() {
        return true;
    }
}
