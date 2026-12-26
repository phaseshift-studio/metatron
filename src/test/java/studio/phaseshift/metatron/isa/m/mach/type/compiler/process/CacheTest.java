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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.process;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Code;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.Tokens.CACHE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * A PUSHED MACHINE'S COMPILE CACHE STARTS WARM (Marko, 2026-12-25: "it's possible to then create a new process/cache,
 * copy over the parent's existing cache so the child machine is "warmed" being a clone, it evolves separately from its
 * parent machine's cache."): the child answers the codes its parent kept, each machine keeps its own from then on, and
 * a parent whose codes no longer hold warms nothing. A code typed where its parent stands stays behind
 * ({@code CompilerTest#testAPlacedReadIsTypedWhereItsPlaceAnswers}, the {@code ~/qc/a} row).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class CacheTest extends AbstractMetatronTest {

    /** the code {@code machine}'s cache answers {@code text} with, or null */
    private static Code kept(final Machine machine, final String text) {
        return machine.compiler().process().<Cache>atDirect(CACHE).get(text, Cache.Stamp.of(machine, machine.compiler()));
    }

    /** {@code text} compiled where the thread stands until its cache keeps it, and the code it keeps */
    private static Code keep(final String text) {
        final ProcessCompiler process = Machine.current().compiler().process();
        process.apply(str(text));
        return process.apply(str(text));
    }

    @Test
    void aPushedMachineStartsWithItsParentsCodesAndKeepsItsOwn() {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::warm::"));
        try {
            final Code one = keep("1.plus(2)");
            assertSame(one, kept(parent, "1.plus(2)"), "the parent keeps its code");
            final Machine child = parent.push(f("~::child::"));
            try {
                assertSame(one, kept(child, "1.plus(2)"), "the child answers the code its parent kept");
                final Code two = keep("2.plus(3)");
                assertSame(two, kept(child, "2.plus(3)"), "the child keeps a code of its own");
                assertNull(kept(parent, "2.plus(3)"), "which its parent does not hold");
                Machine.current(parent);
                final Code three = keep("3.plus(4)");
                assertSame(three, kept(parent, "3.plus(4)"), "the parent keeps a code after the push");
                assertNull(kept(child, "3.plus(4)"), "which its child does not hold");
                assertSame(one, kept(child, "1.plus(2)"), "and the child still answers the one it started with");
            } finally {
                Machine.current(child);
                child.pop();
                Machine.current(parent);
            }
        } finally {
            Machine.current(parent);
            parent.pop();
            Machine.current(root);
        }
    }

    @Test
    void aParentWhoseCodesNoLongerHoldWarmsNothing() {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::stale::"));
        try {
            keep("1.plus(2)");
            // the parent's instruction set changes after it kept the code, and it compiles nothing since
            Machine.evaluate("*~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float)");
            final Machine child = parent.push(f("~::child::"));
            try {
                assertNull(kept(child, "1.plus(2)"), "a code its parent no longer holds is no code of the child's");
            } finally {
                Machine.current(child);
                child.pop();
                Machine.current(parent);
            }
        } finally {
            Machine.current(parent);
            parent.pop();
            Machine.current(root);
        }
    }
}
