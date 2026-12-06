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
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.web.space.mqtt.mqttClient;

import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer.MQTT_CLIENT_TID;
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

    @Override
    protected boolean supportsEval() {
        return true;
    }
}