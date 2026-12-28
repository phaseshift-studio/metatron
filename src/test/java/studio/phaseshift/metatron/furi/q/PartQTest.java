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

package studio.phaseshift.metatron.furi.q;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class PartQTest extends AbstractMetatronTest {

    @Test
    public void testPartsAcrossSpaces(@TempDir final Path dir) throws Exception {
        final String json = "{\"x\":\"é\"}\r\n{\"x\":\"b\"}";
        Files.writeString(dir.resolve("data.jsonld"), json);
        Machine.evaluate("fsspace::[pattern=>pf:#,q=>[partq::[=>]],route=>[pf:=><" + dir + ">]]@::mem/space/pf");
        Machine.evaluate("memspace::[pattern=>/parts/#,q=>[partq::[=>]]]@::mem/space/parts");
        try {
            Machine.write(f("/parts/data.jsonld"), str(json));
            for (final String name : List.of("pf:data.jsonld", "/parts/data.jsonld")) {
                final Map<Obj, Obj> parts = Machine.read(f(name + "?partq=2")).jvmAs();
                final fURI first = parts.get(jnt(1)).uriValue();
                final fURI second = parts.get(jnt(2)).uriValue();
                assertEquals("0-12", first.q("partq"));
                assertEquals("12-21", second.q("partq"));
                assertEquals(uri("é"), Machine.read(first).stream().findFirst().orElseThrow().asRec().at("x"));
                assertEquals(uri("b"), Machine.read(second).stream().findFirst().orElseThrow().asRec().at("x"));
                assertEquals(2, Machine.read(f(name + "?partq=1/1")).stream().count());
                assertEquals(0, Machine.read(f(name + "?partq=12-12")).stream().count());
            }
            Machine.write(f("/parts/bag"), Machine.evaluate("{1,2,3,4}"));
            assertEquals(List.of(jnt(1), jnt(2)), Machine.read(f("/parts/bag?partq=2/1")).stream().toList());
            Machine.write(f("/parts/data.mtron"), str("{'é,x',2,3}"));
            final Map<Obj, Obj> parts = Machine.read(f("/parts/data.mtron?partq=2")).jvmAs();
            assertEquals(List.of(str("é,x"), jnt(2), jnt(3)), parts.values().stream()
                    .flatMap(part -> Machine.read(part.uriValue()).stream()).toList());
        } finally {
            Machine.current().memory().removeSpace(f("::mem/space/parts"));
            Machine.current().memory().removeSpace(f("::mem/space/pf"));
        }
    }
}
