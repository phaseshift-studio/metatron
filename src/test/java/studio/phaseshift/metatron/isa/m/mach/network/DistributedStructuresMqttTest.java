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

import org.junit.jupiter.api.BeforeAll;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;

/** The structures menu over the peers' MQTT brokers. */
@SkipRegexTest({
        // a write over MQTT is a publish, one way, so it answers the obj it was handed: an update is applied at the peer
        // (its effect is read back in the other rows), but its answer has no way home
        @SkipRegexTest.Skip(method = "testAnUpdateIsAppliedAtThePeer", params = {"\\|count\\(\\)$"})
})
public class DistributedStructuresMqttTest extends AbstractDistributedStructuresTest {

    @BeforeAll
    static void connect() {
        startPeers(PeerCluster.build(2).mqttServers());
    }
}
