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

package studio.phaseshift.metatron.isa.m.space;

import studio.phaseshift.metatron.AbstractMetatronTest;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.MTronException;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

public class SpaceCacheTest extends AbstractMetatronTest {
    @Test
    public void snapshotsLogicalAddressesAndWritesThrough() {
        final fURI pattern = f("/snapshot/#");
        final fURI a = f("/snapshot/a");
        final fURI b = f("/snapshot/b");
        final memSpace source = memSpace.of(pattern, f("~::mem/space/snapshot"));
        try {
            source.write(a, jnt(1));
            source.write(f("/snapshot/deep/leaf"), jnt(7));
            final SpaceCache ordinary = new SpaceCache(pattern);
            for (final fURI traversal : new fURI[]{f("/snapshot/+/"), f("/snapshot/+/#/")})
                checkEquality(LOG, source.read(traversal), ordinary.read(traversal), true);
            source.write(b, jnt(2));
            final fURI bag = f("/snapshot/bag");
            source.write(bag, objs(jnt(4), jnt(4), jnt(6)));
            final SpaceCache cache = new SpaceCache(pattern, true);
            checkEquality(LOG, source.read(bag), cache.read(bag), true);
            source.write(b, jnt(3));
            assertEquals(1, cache.read(a).intValue());
            assertTrue(cache.read(f("/snapshot/missing")).isNoObj());
            for (final fURI wildcard : new fURI[]{pattern, f("/snapshot/+")}) {
                assertThrows(MTronException.class, () -> cache.read(wildcard));
                assertThrows(MTronException.class, () -> cache.directReader().apply(wildcard));
                assertThrows(MTronException.class, () -> cache.write(wildcard, jnt(0)));
                assertThrows(MTronException.class, () -> cache.directWriter().apply(wildcard, noobj()));
            }
            cache.write(a, jnt(4));
            assertEquals(4, source.read(a).intValue());
            assertEquals(4, cache.directReader().apply(a).next().obj().intValue());
            assertEquals(2, cache.read(b).intValue());
            cache.directWriter().apply(a, noobj());
            assertTrue(cache.read(a).isNoObj());
            assertTrue(source.read(a).isNoObj());
            assertThrows(MTronException.class, () -> cache.write(f("/outside"), jnt(1)));
        } finally {
            source.close();
        }
    }

    @Test
    public void aRawCacheWriteUpdatesARelativeBinding() {
        final fURI binding = f("cache_binding");
        Machine.write(binding, jnt(3));
        try {
            final SpaceCache cache = new SpaceCache(binding, true);
            cache.directWriter().apply(binding, jnt(9));
            assertEquals(9, Machine.read(binding).intValue());
            checkEquality(LOG, jnt(9).selfVID(binding), cache.read(binding), true);
        } finally {
            Machine.write(binding, noobj());
        }
    }

    @Test
    public void mapsLeavesOfAMachineComponent() {
        final fURI halt = f("~::proc/tracer/fail/halt");
        final SpaceCache cache = new SpaceCache(f("~::proc/tracer/fail/#"), true);
        assertEquals(Machine.read(halt).intValue(), cache.read(halt).intValue(), () -> cache.sjvm().keySet().toString());
        final SpaceCache ordinary = new SpaceCache(f("~::proc/tracer/fail/#"));
        assertTrue(ordinary.read(f("~::proc/tracer/fail/+")).stream().anyMatch(o -> o.isInt()));
    }
}
