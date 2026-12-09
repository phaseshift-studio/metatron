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

            Machine.evaluate("fsspace::[pattern=>netfile:#,q=>[mimeq::[=>]],route=>[netfile:=><lib/phaseshift/clstr>]]@~::mem/space/netfile");
            checkCodeParseApply(LOG, "import(<netfile:clstr.instset.mtron>,clstr).count()", "1");

            final String prefixes = "{//32,//35,//36}";
            final String listeners =
                    "[//32=><ws://localhost:1143/mtron>,//35=><ws://localhost:1146/mtron>,//36=><ws://localhost:1147/mtron>]";
            checkCodeParseApply(LOG, "{32,35,36}.clstr:harvest(<" + boot + ">)", listeners);
            checkCodeParseApply(LOG, "*<~::net/prefix>", listeners);
            assertEquals(Machine.parse("[<" + frame.vid() + ">=>" + prefixes + "]"), frame.network().topology());
            checkCodeParseApply(LOG, listeners + ".clstr:clique()", listeners);
            checkCodeParseApply(LOG, "*<//32::net/prefix>", listeners);
            checkCodeParseApply(LOG, "*<//35::net/prefix>", listeners);

            checkCodeParseApply(LOG, "clstr:cluster({//32,//35},<::a::blue>)", "<ERROR>");
            checkCodeParseApply(LOG, "clstr:cluster({//32,//35},<blue>)", "<ERROR>");
            checkCodeParseApply(LOG, "clstr:cluster(" + prefixes + ",<::a::b::>)", listeners);
            checkCodeParseApply(LOG, "32.to(<//32::a::b::/abc>)", "32");
            checkCodeParseApply(LOG, "35.to(<//35::a::b::/abc>)", "35");
            checkCodeParseApply(LOG, "clstr:cluster(" + prefixes + ",<::a::b::>)", listeners);
            checkCodeParseApply(LOG, "*<//32::a::b::/abc>", "32");
            checkCodeParseApply(LOG, "*<//35::a::b::/abc>", "35");
            checkCodeParseApply(LOG, "0.move(<//32::a::b::>).*<//35::a::b::/abc>", "35");
            checkCodeParseApply(LOG, "0.move(<//35::a::b::>).*<//32::a::b::/abc>", "32");
            checkCodeParseApply(LOG, "*<//+::a::b::/abc>", "{32,35}");

            final String topology = "clstr:topology(" + prefixes + ",<::a::b::>)";
            checkCodeParseApply(LOG, topology, "[//32=>{//35,//36},//35=>{//32,//36},//36=>{//32,//35}]");
            checkCodeParseApply(LOG, "clstr:topology(" + prefixes + ",<::>)", "[//32=>[,],//35=>[,],//36=>[,]]");
            checkCodeParseApply(LOG, "clstr:topology({//32},<::missing::>)", "<ERROR>");

            Machine.evaluate("<//35::a::b::net/peer/ws/localhost/1147/mtron> -> noobj");
            checkCodeParseApply(LOG, topology, "[//32=>{//35,//36},//35=>//32,//36=>{//32,//35}]");

            frame.network().registerPrefix(f("//alias"), f("ws://127.0.0.1:1143/mtron"));
            checkCodeParseApply(LOG, "clstr:topology({//alias,//35},<::a::b::>)", "[//alias=>//35,//35=>//alias]");

            final String shadow = "[//32=><ws://localhost:1147/mtron>]";
            checkCodeParseApply(LOG, shadow + ".cut(<//35::a::b::>,/m/mach/inst/clique(false))", shadow);
            checkCodeParseApply(LOG, topology, "[//32=>{//35,//36},//35=>[,],//36=>{//32,//35}]");
        } finally {
            frame.pop();
        }
    }
}
