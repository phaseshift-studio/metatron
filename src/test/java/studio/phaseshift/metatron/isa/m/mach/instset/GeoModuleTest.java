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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;

@Isolated("Imports the geo module and runs its mtron tests")
class GeoModuleTest extends AbstractMetatronTest {

    @Test
    void runsGeoModuleTests() {
        InstSet.importInstSet(f("/m/math"));
        InstSet.importInstSet(f("/m/web"));
        final Machine frame = Machine.current().push(f("~::geo_module_test::"));
        try {
            Machine.evaluate("fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/geo>]]@~::mem/space/modules");
            final var report = Machine.evaluate("mtest::[module=><modules:geo.instset.mtron>].run()");
            assertTrue(report.isRec(), report::toString);
            assertEquals(0L, report.asRec().at(uri("failed")).intValue(), report::toString);
            assertEquals(78L, report.asRec().at(uri("passed")).intValue(), report::toString);
            checkCodeParseApply(LOG, "import(<modules:geo.instset.mtron>,geo).count()", "1");
            checkCodeParseApply(LOG, "geo:point::[1.0]", "<ERROR>");
            checkCodeParseApply(LOG, "geo:point::[1,2]", "<ERROR>");
            checkCodeParseApply(LOG, "geo:line::[1.0,2.0]", "<ERROR>");
            checkCodeParseApply(LOG, "geo:polygon::[[1.0,2.0]]", "<ERROR>");
            checkCodeParseApply(LOG, "'POINT (1 2)'.as(geo:line::T)", "<ERROR>");
            checkCodeParseApply(LOG, "'POINT (1 junk 2)'.as(geo:point::T)", "<ERROR>");
        } finally {
            frame.pop();
        }
    }
}
