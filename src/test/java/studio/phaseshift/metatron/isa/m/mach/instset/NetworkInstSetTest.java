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

package studio.phaseshift.metatron.isa.m.mach.instset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;

@Isolated("Imports the network module and starts WebSocket peers")
class NetworkInstSetTest extends AbstractMetatronTest {

    @Test
    void testSharedMachineStack(@TempDir final Path directory) throws IOException {
        final Path boot = directory.resolve("network.boot.mtron");
        Files.writeString(boot, "memspace::[pattern=>/abc]@::mem/space/cluster_test;\n");
        final Machine frame = Machine.current().push(f("~::network_test::"));
        try {
            InstSet.importInstSet(f("/m/math"));
            final int futureTimeout = frame.processor().tracer().futureTimeoutMillis();
            Machine.evaluate("@<~::proc/tracer> >>= [timeout=>[future=>millis::" + futureTimeout + ".0]]");
            final var update = Machine.evaluate("@<~::proc/tracer/timeout/future> + second::10.0");
            assertEquals(futureTimeout + 10_000, frame.processor().tracer().futureTimeoutMillis(), update::toString);

            Machine.evaluate("fsspace::[pattern=>netfile:#,q=>[mimeq::[=>]],route=>[netfile:=><lib/phaseshift>]]@~::mem/space/netfile");
            checkCodeParseApply(LOG, "import(<netfile:network.instset.mtron>,netx).count()", "1");

            final String listeners = "[//32=><ws://localhost:1143/mtron>,//35=><ws://localhost:1146/mtron>]";
            checkCodeParseApply(LOG, "{32,35}.netx:harvest(<" + boot + ">)", listeners);
            checkCodeParseApply(LOG, listeners + ".netx:clique()", listeners);
            checkCodeParseApply(LOG, "*<//32::net/prefix>", listeners);
            checkCodeParseApply(LOG, "*<//35::net/prefix>", listeners);

            checkCodeParseApply(LOG, "netx:cluster({//32,//35},<::a::blue>)", "<ERROR>");
            checkCodeParseApply(LOG, "netx:cluster({//32,//35},<blue>)", "<ERROR>");
            checkCodeParseApply(LOG, "netx:cluster({//32,//35},<::a::b::>)", listeners);
            checkCodeParseApply(LOG, "32.to(<//32::a::b::/abc>)", "32");
            checkCodeParseApply(LOG, "35.to(<//35::a::b::/abc>)", "35");
            checkCodeParseApply(LOG, "netx:cluster({//32,//35},<::a::b::>)", listeners);
            checkCodeParseApply(LOG, "*<//32::a::b::/abc>", "32");
            checkCodeParseApply(LOG, "*<//35::a::b::/abc>", "35");
            checkCodeParseApply(LOG, "0.move(<//32::a::b::>).*<//35::a::b::/abc>", "35");
            checkCodeParseApply(LOG, "0.move(<//35::a::b::>).*<//32::a::b::/abc>", "32");
            checkCodeParseApply(LOG, "*<//+::a::b::/abc>", "{32,35}");
        } finally {
            frame.pop();
        }
    }
}
