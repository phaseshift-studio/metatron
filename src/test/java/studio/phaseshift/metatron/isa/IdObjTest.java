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

package studio.phaseshift.metatron.isa;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

/**
 * A ROW AND ITS ADDRESS (Space.IdObj), its value decoded when it is first touched (Marko, 2026-12-18: "making IdObj and
 * the whole Space read lazy would be awesome").
 */
public class IdObjTest extends AbstractMetatronTest {

    /**
     * the address is there at once, the value decoded once when it is first asked for, and two rows are equal by address
     * and value, as they were
     */
    @Test
    void testARowsValueIsDecodedOnceWhenFirstTouched() {
        final AtomicInteger decoded = new AtomicInteger();
        final Space.IdObj row = Space.IdObj.lazy(f("kv/a"), () -> {
            decoded.incrementAndGet();
            return (Obj) jnt(1);
        });
        assertEquals(f("kv/a"), row.furi());
        assertEquals(0, decoded.get(), "the address is read without the value");
        assertEquals(jnt(1), row.obj());
        assertEquals(jnt(1), row.obj());
        assertEquals(1, decoded.get(), "the value is decoded once");
        assertEquals(Space.IdObj.of(f("kv/a"), jnt(1)), row);
        assertNotEquals(Space.IdObj.of(f("kv/b"), jnt(1)), row);
        assertNotEquals(Space.IdObj.of(f("kv/a"), jnt(2)), row);
    }
}
