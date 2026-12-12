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

import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.Tuple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractObjTest extends AbstractMetatronTest {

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
