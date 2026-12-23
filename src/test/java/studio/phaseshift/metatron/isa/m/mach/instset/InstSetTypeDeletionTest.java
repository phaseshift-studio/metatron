/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.mach.instset;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * DELETING A TYPE DECLARED IN AN INSTRUCTION SET — a {@code -> noobj} at a type's address must clear it, as it
 * does for a relative type, so the name can be defined again. The declaration is kept in the instruction set's
 * own type table, not in a frame binding, so the delete has to reach that table.
 */
public class InstSetTypeDeletionTest extends AbstractMetatronTest {

    private static final GraphittyLogger LOG = Graphitty.log(InstSetTypeDeletionTest.class);

    @Test
    public void deletingAnInstsetTypeClearsItAndAllowsRedefinition() {
        final Machine child = Machine.current().push();
        try {
            checkCodeParseApply(LOG,
                    "/m/instset::[pattern=>/deltest/#,type=>[rec::T[?[name=>str::T,age=>int::T]]@/deltest/human]]@/deltest",
                    "noobj");
            assertTrue(Machine.read(f("/deltest/human")).isType(), "the declared type is readable");

            checkCodeParseApply(LOG, "/deltest/human -> noobj", "noobj");
            assertTrue(Machine.read(f("/deltest/human")).isNoObj(), "deleting the type clears it");
            assertTrue(Machine.root().memory().read(f("/deltest/human")).isNoObj(),
                    "no copy in a data space below resurfaces after the delete");

            checkCodeParseApply(LOG,
                    "rec::T[?[name=>str::T,age=>int::T,fun=>#{*}::T]]@/deltest/human", "noobj");
            assertTrue(Machine.read(f("/deltest/human")).isType(), "the name can be defined again");
            assertTrue(Machine.read(f("/deltest/human")).toString().contains("fun"),
                    "the redefinition, not the deleted one, is what is read back");
        } finally {
            child.pop();
        }
    }
}
