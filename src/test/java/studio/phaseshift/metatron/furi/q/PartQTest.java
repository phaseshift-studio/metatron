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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.PARTQ_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;

public interface PartQTest extends QProcTest {

    @Test
    default void testPartQJson() {
        this.attachQ(PARTQ_TID);
        final Space space = this.getSpace();
        final fURI address = f(this.make("$$/data.jsonld"));
        space.write(address, bytes("{\"x\":\"é\"}\r\n{\"x\":\"b\"}".getBytes(StandardCharsets.UTF_8)));
        final Map<Obj, Obj> parts = space.read(address.addQ("partq", "2")).jvmAs();
        assertTrue(parts.values().stream().allMatch(part -> part.tid().basePath().equals(FROM_INST_TID)));
        final fURI first = parts.get(jnt(1)).asInst().arg(0).uriValue();
        final fURI second = parts.get(jnt(2)).asInst().arg(0).uriValue();
        assertEquals("0-12", first.q("partq"));
        assertEquals("12-21", second.q("partq"));
        assertEquals(str("{\"x\":\"é\"}", WEB_JSON_TID, null), space.read(first).stream().findFirst().orElseThrow());
        assertEquals(str("{\"x\":\"b\"}", WEB_JSON_TID, null), space.read(second).stream().findFirst().orElseThrow());
        assertEquals(2, space.read(address.addQ("partq", "1/1")).stream().count());
        assertEquals(0, space.read(address.addQ("partq", "12-12")).stream().count());
    }

    @Test
    default void testPartQMtron() {
        this.attachQ(PARTQ_TID);
        final Space space = this.getSpace();
        final fURI address = f(this.make("$$/data.mtron"));
        space.write(address, bytes("{'é,x',2,3}".getBytes(StandardCharsets.UTF_8)));
        final Map<Obj, Obj> parts = space.read(address.addQ("partq", "2")).jvmAs();
        assertEquals(List.of(str("é,x"), jnt(2), jnt(3)),
                parts.values().stream().flatMap(part -> space.read(part.asInst().arg(0).uriValue()).stream()).toList());
    }
}
