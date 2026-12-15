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

package studio.phaseshift.metatron.isa.m.web.space;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * THE PORTAL'S WIRE SHAPES ARE SPELLED ONE WAY: each row of src/test/resources/portal/wire.csv is an obj the portal
 * reads (a page, a session record, the session's notification, the roster), as the machine writes it. Java's reader
 * and writer give each one back as the same text, and so must the portal's JS serializer, whose suite reads the same
 * rows (docs/website/js/test/portal_app_test.js): a change that respells one of them on either side breaks that side.
 */
public class PortalWireRowsTest extends AbstractMetatronTest {

    @BeforeAll
    static void web() {
        InstSet.importInstSet(WEB_ISA_TID);
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/portal/wire.csv", delimiter = '%')
    void testAWireShapeIsSpelledOneWay(final String spelling, final String what) {
        final Obj obj = ObjmtronSerializer.parse(spelling.trim());
        assertFalse(obj.isFail(), what + " parses: " + obj);
        assertEquals(spelling.trim(), ObjmtronSerializer.single().write(obj), what);
    }
}
