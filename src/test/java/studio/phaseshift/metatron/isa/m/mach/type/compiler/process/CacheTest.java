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
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A PUSHED MACHINE'S COMPILE CACHE STARTS WARM (Marko, 2026-12-25: "it's possible to then create a new process/cache,
 * copy over the parent's existing cache so the child machine is "warmed" being a clone, it evolves separately from its
 * parent machine's cache."): the child answers the codes its parent kept, each machine keeps its own from then on, and
 * a parent whose codes no longer hold warms nothing. A code typed where its parent stands stays behind
 * ({@code CompilerTest#testAPlacedReadIsTypedWhereItsPlaceAnswers}, the {@code ~/qc/a} row). A cache is read as its
 * codes, its memo's instructions and its stamp.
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

    /**
     * THE CACHE IS READ AS ITS CODES, ITS MEMO'S INSTRUCTIONS AND ITS STAMP (Marko, 2026-12-25: "memo is not at
     * ::compiler/process/cache?"): the code a text was kept as, each name a compile resolved to the instructions it read,
     * and the versions of the components they hold under, which the version instruction answers as well
     */
    @Test
    void theCacheIsReadAsItsCodesItsInstructionsAndItsStamp() {
        final Machine root = Machine.current();
        final Machine machine = root.push(f("~::read::"));
        try {
            final Code kept = keep("1.plus(2)");
            final Rec cache = Machine.read(f("~::compiler/process/cache")).asRec();
            assertSame(kept, cache.jvm().get(uri(CODE)).asRec().jvm().get(str("1.plus(2)")), "the code kept for its text");
            checkEquality(LOG, bool(false), bool(cache.jvm().get(uri(INST)).asRec().jvm().isEmpty()), true);
            for (final String component : List.of(INSTSET, MEM, NET, COMPILER))
                checkEquality(LOG, Machine.evaluate("*~::" + component + ".version()"),
                              cache.jvm().get(uri(STAMP)).asRec().jvm().get(uri(component)), true);
            checkCodeParseApply(LOG, "*~::compiler/process/cache/stamp/mem.eq(*~::mem.version())", "true");
        } finally {
            Machine.current(machine);
            machine.pop();
            Machine.current(root);
        }
    }

    /**
     * A PUSHED MACHINE STARTS WITH ITS PARENT'S MEMO TOO (review, 2026-12-26): the instructions its parent's compiles read
     * are read in the child from the push on, before the child compiles anything
     */
    @Test
    void aPushedMachineStartsWithItsParentsInstructions() {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::memo::"));
        try {
            keep("1.plus(2)");
            final Machine child = parent.push(f("~::child::"));
            try {
                checkEquality(LOG, bool(false), bool(Machine.read(f("~::compiler/process/cache")).asRec()
                        .jvm().get(uri(INST)).asRec().jvm().isEmpty()), true);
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

    /**
     * A TYPE ITS PARENT REDEFINES TAKES BACK THE CODES A CHILD WARMED WITH (review, 2026-12-26): a pushed machine's codes
     * hold under its type graph's generation, which is its own graph's and every graph's above it (TypeGraph#previous),
     * so a type redefined standing in the parent, itself a pushed machine, drops the child's copy of a code that holds it
     */
    @Test
    void aTypeItsParentRedefinesTakesBackTheCodesAChildWarmedWith() {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::retyped::"));
        final String text = "5.?(/cachetest/pos::T).plus(1)";
        try {
            Machine.evaluate("int::T[?>0]@/cachetest/pos");
            final Code code = keep(text);
            assertSame(code, kept(parent, text), "the parent keeps a code that holds the type");
            final Machine child = parent.push(f("~::child::"));
            try {
                assertSame(code, kept(child, text), "the child starts with its parent's code");
                Machine.current(parent);
                Machine.write(f("/cachetest/pos"), noobj());
                Machine.evaluate("int::T[?>1]@/cachetest/pos");
                assertNull(kept(child, text), "a type its parent redefined takes the child's copy back");
            } finally {
                Machine.current(child);
                child.pop();
                Machine.current(parent);
            }
        } finally {
            Machine.write(f("/cachetest/pos"), noobj());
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
