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
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * THE PORTAL'S WIRE SHAPES ARE SPELLED ONE WAY: each row of src/test/resources/portal/wire.csv is an obj the portal
 * reads (a page, a session record, the session's notification, the roster), spelled as the machine's x-mtron writer
 * spells it. Java's reader and writer give each one back as the same text, and so must the portal's JS serializer, whose
 * suite reads the same rows (docs/website/js/test/portal_app_test.js): a change that respells one of them on either
 * side breaks that side. The rows are written by hand: they pin the spelling, not what PortalSpace writes.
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
        final String written = ObjmtronSerializer.single().write(obj);
        assertEquals(spelling.trim(), written, what);
        checkEquality(LOG, ObjmtronSerializer.parse(written), obj, true);
    }

    /**
     * THE PAGE ASKS FOR THE MACHINE'S NAMES AS src/test/resources/portal/names.csv SPELLS IT (readers.js NAMES and
     * NAMES_VERSION, held to the rows by portal_app_test.js): the table, and its version, which the page asks again after
     * the console evaluates, to see a write to the table. The version moves where the names' count stands still: a name
     * re-pointed, and a name given a second home (an import's registration).
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/portal/names.csv", delimiter = '%')
    void testThePageAsksForTheMachinesNamesAsTheMachineAnswers(final String expression, final String answer) {
        final Obj answered = asked(expression);
        if ("names".equals(answer.trim())) {
            assertEquals(Machine.read(f("::mem/redirect")).asRec(), answered, expression.trim());
            return;
        }
        assertEquals(Machine.read(f("::mem/redirect_version")), answered, expression.trim());
        Machine.write(f("::mem/redirect/portal_names_row"), uri("/portal/names/a"));
        try {
            final int names = Machine.read(f("::mem/redirect")).asRec().jvm().size();
            final Obj bound = asked(expression);
            Machine.write(f("::mem/redirect/portal_names_row"), uri("/portal/names/b"));
            final Obj repointed = asked(expression);
            Machine.current().memory().registerRedirect(f("portal_names_row"), f("/portal/names/c"));
            final Obj rehomed = asked(expression);
            assertEquals(names, Machine.read(f("::mem/redirect")).asRec().jvm().size(), "the table holds as many names");
            assertNotEquals(bound, repointed, "a name re-pointed moves the version");
            assertNotEquals(repointed, rehomed, "a name given a second home moves the version");
        } finally {
            Machine.write(f("::mem/redirect/portal_names_row"), noobj());
        }
    }

    private static Obj asked(final String expression) {
        return Machine.Helper.evalAt(Machine.current(), () -> Machine.parse(expression.trim()).apply(noobj()));
    }
}
