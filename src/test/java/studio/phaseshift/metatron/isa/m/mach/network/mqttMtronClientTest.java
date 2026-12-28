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
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.web.space.mqtt.mqttClient;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.Tokens.ORIGIN;
import static studio.phaseshift.metatron.Tokens.OUT;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.web.type.MIME.MIMEType.APPLICATION_MTRON;
import static studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer.MQTT_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** MQTT with mtron payloads preserves a fail as a fail. The default JSON client is covered by {@link mqttClientTest}. */
public class mqttMtronClientTest extends AbstractClientTest implements mInstSetCases {

    private static Listener server;

    @BeforeAll
    static void start() {
        final var origin = f().scheme("mqtt").authority("localhost").port(generatePort());
        server = mqttServer.of(rec(uri(ORIGIN), uri(origin), uri(OUT), uri(APPLICATION_MTRON.value)));
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @Override
    protected Client newClient() {
        return new mqttClient(mutableMap(uri(HOST), uri(server.origin()),
                uri(OUT), uri(APPLICATION_MTRON.value)), MQTT_CLIENT_TID, null);
    }

    @Override
    protected boolean supportsEval() {
        return true;
    }
}
