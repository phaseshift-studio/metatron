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

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.Tuple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractObjTest extends AbstractMetatronTest {

    /**
     * THE TYPE'S DECLARED ALGEBRA, registered by its own test (Marko, 2026-12-18: "have AbstractObjTest call
     * AlgebraTester on its subclass's mtron type"): the type with two or three of its elements, and the gaps its claims
     * wait on. A test of an obj that declares no algebra answers null.
     */
    protected AlgebraTester algebra() {
        return null;
    }

    /**
     * A TYPE HOLDS THE ALGEBRA IT DECLARES (Marko, 2026-12-02): registered with its elements ({@link #algebra()}), the
     * tester holds it to its ?decq and runs the templates about it.
     */
    @Test
    public void testTheTypeHoldsItsDeclaredAlgebra() {
        final AlgebraTester algebra = this.algebra();
        Assumptions.assumeTrue(null != algebra, "the obj declares no algebra");
        algebra.verify();
    }

    /** A same-carrier instruction must return the anchor and leave the same typed value at its address. */
    protected void checkAnchoredResult(final String value, final String operation, final String expected) {
        final fURI address = f("anchored_" + this.getClass().getSimpleName());
        final Obj input = idem(value);
        final Obj answer = idem(expected);
        try {
            Machine.write(address, input);
            final Obj result = Machine.parse("@" + address + "." + operation).apply();
            assertEquals(answer, Space.Helper.detach(result), operation);
            assertEquals(answer.tid(), result.tid(), operation);
            assertEquals(address, result.vid(), operation);
            final Obj stored = Machine.read(address);
            assertEquals(answer, Space.Helper.detach(stored), operation);
            assertEquals(answer.tid(), stored.tid(), operation);
        } finally {
            Machine.write(address, noobj());
        }
    }

    public void testTake(final String current, final String remove, final String retrieved, final String remaining) {
        final Obj currentF = mParser.m_obj().parse(current).get();
        final fURI removeF = f(remove);
        final Obj retrievedF = mParser.m_obj().parse(retrieved).get();
        final Obj remainingF = mParser.m_obj().parse(remaining).get();
        final Tuple.Pair<Obj, Obj> taken = currentF.take(removeF.c());
        assertEquals(Tuple.Pair.with(retrievedF, remainingF), taken);
        // EACH SIDE COUNTS WHAT IT HOLDS: a bag equals another by its members, so a head that kept the members of a
        // whole bag and counted {0} was equal to the bag it should be
        assertEquals(retrievedF.c(), taken.get0().c(), "the count taken");
        assertEquals(remainingF.c(), taken.get1().c(), "the count left");
        Machine.current().at(uri("primary"), uri("/m"));
    }
}
