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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.INST;
import static studio.phaseshift.metatron.Tokens.INSTSET_TID;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;

class MTestRunnerTest extends AbstractMetatronTest {

    @Test
    void wireReportIdentifiesAnInstructionWithAJavaBody() {
        final var nativeInst = InstBuilder.build()
                .tid(f("/wire-test/inst/native"))
                .dom(INT_TID)
                .rng(INT_TID)
                .argLst()
                .body((lhs, inst) -> lhs)
                .create();
        final var isa = new AbstractInstSet(mutableMap(uri(INST), lst(nativeInst)), INSTSET_TID, f("/wire-test")) {
            @Override
            public void setup() {}
        };
        final var report = MTestRunner.wireReport(isa, Machine.current());
        final var check = report.at(uri(INST)).asLst().lstValue().getFirst().asRec();
        assertEquals(false, report.at(uri("friendly")).boolValue(), report::toString);
        assertEquals(false, check.at(uri("friendly")).boolValue(), check::toString);
        assertEquals("contains a Java function", check.at(uri("message")).strValue());
    }
}
