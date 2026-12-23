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

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * DELETING A TYPE DECLARED IN AN INSTRUCTION SET — a {@code -> noobj} at a type's address must clear it, as it
 * does for a relative type, so the name can be defined again. The declaration is kept in the instruction set's
 * own type table, not in a frame binding, so the delete has to reach that table (and not leave a copy in a
 * data space below for the union read to fall through to).
 */
public class InstSetTypeDeletionTest extends AbstractMetatronTest {

    private static final GraphittyLogger LOG = Graphitty.log(InstSetTypeDeletionTest.class);

    @Test
    public void deletingAnInstsetTypeClearsItAndAllowsRedefinition() {
        final Machine child = Machine.current().push();
        try {
            checkCodeParseApply(LOG,
                    "/m/instset::[pattern=>/deltest/#,type=>[rec::T[?[name=>str::T,age=>int::T]]@/deltest/human,"
                            + "rec::T[?[name=>str::T,age=>int::T]]@/deltest/hen]]@/deltest",
                    "noobj");
            checkCodeParseApply(LOG, "*/deltest/human.vid()", "/deltest/human");

            checkCodeParseApply(LOG, "/deltest/human -> noobj", "noobj");
            checkCodeParseApply(LOG, "*/deltest/human", "noobj");
            assertTrue(Machine.root().memory().read(f("/deltest/human")).isNoObj(),
                    "no copy in a data space below resurfaces after the delete");
            checkCodeParseApply(LOG, "*/deltest/hen.vid()", "/deltest/hen");

            checkCodeParseApply(LOG,
                    "rec::T[?[name=>str::T,age=>int::T,fun=>#{*}::T]]@/deltest/human", "noobj");
            checkCodeParseApply(LOG, "*/deltest/human.vid()", "/deltest/human");
            assertTrue(Machine.read(f("/deltest/human")).asType().predicate().toString().contains("fun=>"),
                    "the redefinition's predicate, not the deleted one's, is what is read back");
        } finally {
            child.pop();
        }
    }

    @Test
    public void deletingAnInstsetConstClearsIt() {
        final Machine child = Machine.current().push();
        try {
            checkCodeParseApply(LOG, "/m/instset::[pattern=>/delconst/#]@/delconst", "noobj");
            checkCodeParseApply(LOG, "/delconst/answer -> 42", "42");
            checkCodeParseApply(LOG, "*/delconst/answer", "42");

            checkCodeParseApply(LOG, "/delconst/answer -> noobj", "noobj");
            checkCodeParseApply(LOG, "*/delconst/answer", "noobj");
        } finally {
            child.pop();
        }
    }

    @Test
    public void deletingByVidClearsATypeStoredUnderAnotherAddress() {
        final Machine child = Machine.current().push();
        try {
            checkCodeParseApply(LOG,
                    "/m/instset::[pattern=>/delalias/#,type=>[rec::T[?[name=>str::T]]@/delalias/human]]@/delalias",
                    "noobj");
            checkCodeParseApply(LOG, "*/delalias/human.to(/delalias/alias).vid()", "/delalias/human");
            checkCodeParseApply(LOG, "*/delalias/alias.vid()", "/delalias/human");

            checkCodeParseApply(LOG, "/delalias/human -> noobj", "noobj");
            checkCodeParseApply(LOG, "*/delalias/alias", "noobj");
            checkCodeParseApply(LOG, "*/delalias/human", "noobj");
        } finally {
            child.pop();
        }
    }

    @Test
    public void deletingByPatternClearsEveryMatchingType() {
        final Machine child = Machine.current().push();
        try {
            checkCodeParseApply(LOG,
                    "/m/instset::[pattern=>/delpat/#,type=>[rec::T[?[name=>str::T]]@/delpat/human,"
                            + "rec::T[?[name=>str::T]]@/delpat/hen]]@/delpat",
                    "noobj");
            checkCodeParseApply(LOG, "*/delpat/human.vid()", "/delpat/human");
            checkCodeParseApply(LOG, "*/delpat/hen.vid()", "/delpat/hen");

            checkCodeParseApply(LOG, "/delpat/# -> noobj", "noobj");
            checkCodeParseApply(LOG, "*/delpat/human", "noobj");
            checkCodeParseApply(LOG, "*/delpat/hen", "noobj");
        } finally {
            child.pop();
        }
    }
}
