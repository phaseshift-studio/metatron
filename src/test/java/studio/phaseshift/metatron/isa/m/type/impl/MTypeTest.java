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

package studio.phaseshift.metatron.isa.m.type.impl;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

public class MTypeTest extends AbstractMetatronTest {

    /**
     * A RESOLUTION RE-TYPES ONLY A TYPE (2026-12-25): anything else stored at the name it resolves is left as it is. A
     * json serializer's clone is itself, so the json serializer in its simple configuration is the obj stored at its
     * address, /m/web/serializer/obj_json_simple (2026-12-26: each configuration at its own), and a resolution of that
     * name with a span re-typed it in place, to {3}/m/web/serializer/obj_json.
     */
    @Test
    void testAResolutionRetypesOnlyAType() {
        final ObjJSONSerializer simple = ObjJSONSerializer.simple();
        assertSame(simple, Machine.read(ObjJSONSerializer.OBJ_JSON_SIMPLE_VID));
        MType.T(ObjJSONSerializer.OBJ_JSON_SIMPLE_VID.s(cInt.of(3)));
        assertEquals(ObjJSONSerializer.OBJ_JSON_SERIALIZER_TID, simple.tid());
    }
}
