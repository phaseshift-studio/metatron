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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.BasicCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A PUSHED MACHINE'S COMPILE CACHE STARTS WARM (Marko, 2026-12-25: "it's possible to then create a new process/cache,
 * copy over the parent's existing cache so the child machine is "warmed" being a clone, it evolves separately from its
 * parent machine's cache."): the child answers the codes its parent kept, each machine keeps its own from then on, and
 * a parent whose codes no longer hold warms nothing. A code typed where its parent stands stays behind
 * ({@code CompilerTest#testAPlacedReadIsTypedWhereItsPlaceAnswers}, the {@code ~/qc/a} row). A cache is read as its
 * codes, its memo's instructions and its version.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class CacheTest extends AbstractMetatronTest {

    /** the instruction name a compile of plus looks up */
    private static final fURI PLUS = f("/m/inst/plus");

    /** the code {@code machine}'s cache answers {@code text} with, or null */
    private static Code kept(final Machine machine, final String text) {
        return machine.compiler().process().<Cache>atDirect(CACHE).get(text, Cache.Version.of(machine, machine.compiler()));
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
     * A COMPILE THAT READS NO DATA READS NONE ({@code ::compiler/process/data => false}; Marko, 2026-12-27): its read of
     * a value answers nothing, so it touches nothing, where the same compile with data reads the value it types by. The
     * program still runs, reading the value when it runs.
     */
    @Test
    void aCompileThatReadsNoDataReadsNone() {
        final Machine root = Machine.current();
        final Machine machine = root.push(f("~::nodata::"));
        try {
            Machine.evaluate("/nodata/v -> 42");
            checkEquality(LOG, bool(true), bool(touches("*/nodata/v.plus(1)")), true);
            Machine.evaluate("~::compiler/process/data -> false");
            checkEquality(LOG, bool(false), bool(touches("*/nodata/v.plus(1)")), true);
            checkCodeParseApply(LOG, "*/nodata/v.plus(1)", "43");
        } finally {
            Machine.current(machine);
            machine.pop();
            Machine.current(root);
        }
    }

    private static boolean touches(final String source) {
        final AtomicBoolean touched = new AtomicBoolean();
        ScopedValue.where(Cache.TOUCHED, touched).call(() -> Machine.compile(source));
        return touched.get();
    }

    /**
     * A TYPE A TEMPLATE NAMES IS RESOLVED WITH NOTHING READ (MType.T0): a template names no registered type, as it is
     * computed when its instruction binds, so a type memo's miss reads no frame's variables for it, a touch of data that
     * kept a compile resolving an edge step's range ({@code ${*args}{*}}) out of the cache while the memo was cold
     * (TinkerGrphSpaceTest#testAnEdgeStepsComputedRangeTouchesNothing). Each row names a template no other resolves, so
     * the memo misses.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"${*cold_args}{*}", "${cold_a}"})
    void aTypeATemplateNamesIsResolvedWithNothingRead(final String template) {
        final AtomicBoolean touched = new AtomicBoolean();
        ScopedValue.where(Cache.TOUCHED, touched).call(() -> T(f(template)));
        checkEquality(LOG, bool(false), bool(touched.get()), true);
    }

    /**
     * THE CACHE IS READ AS ITS CODES, ITS MEMO'S INSTRUCTIONS AND ITS VERSION (Marko, 2026-12-25: "memo is not at
     * ::compiler/process/cache?"): the code a text was kept as, each name a compile resolved to the instructions it read,
     * and the versions of the components they hold under, which the version instruction answers as well
     */
    @Test
    void theCacheIsReadAsItsCodesItsInstructionsAndItsVersion() {
        final Machine root = Machine.current();
        final Machine machine = root.push(f("~::read::"));
        try {
            final Code kept = keep("1.plus(2)");
            final Rec cache = Machine.read(f("~::compiler/process/cache")).asRec();
            assertSame(kept, cache.jvm().get(uri(CODE)).asRec().jvm().get(str("1.plus(2)")), "the code kept for its text");
            checkEquality(LOG, bool(false), bool(cache.jvm().get(uri(INST)).asRec().jvm().isEmpty()), true);
            for (final String component : List.of(INSTSET, MEM, NET, COMPILER))
                checkEquality(LOG, Machine.evaluate("*~::" + component + ".version()"),
                              cache.jvm().get(uri(VERSION)).asRec().jvm().get(uri(component)), true);
            checkCodeParseApply(LOG, "*~::compiler/process/cache/version/mem.eq(*~::mem.version())", "true");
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
            final List<Obj> read = Cache.instructions(PLUS);
            final Machine child = parent.push(f("~::child::"));
            try {
                checkEquality(LOG, bool(false), bool(Machine.read(f("~::compiler/process/cache")).asRec()
                        .jvm().get(uri(INST)).asRec().jvm().isEmpty()), true);
                assertSame(read, Cache.instructions(PLUS), "the child's lookup is answered by the memo its parent read");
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

    /**
     * A MEMO IS ITS COMPILER'S MACHINE'S (review, 2026-12-26): only the machine whose compiler holds a cache keys its memo.
     * Another machine reading through the cache first, as a pushed machine does while it bootstraps with its parent's
     * compiler, reads past a memo no machine has keyed yet, so the cache's own machine keys it and its lookups are its
     * memo's
     */
    @Test
    void aMemoIsKeyedByItsCompilersMachineAlone() {
        final Machine root = Machine.current();
        final Machine owner = root.push(f("~::owner::"));
        try {
            // a cache whose memo no machine has keyed, which another machine reads through first
            owner.compiler().process().jvm().put(uri(CACHE), new Cache());
            Machine.current(root);
            ScopedValue.where(Compiler.ACTIVE, owner.compiler()).run(() -> Cache.instructions(PLUS));
            Machine.current(owner);
            assertSame(Cache.instructions(PLUS), Cache.instructions(PLUS), "the owner's lookups are answered by its memo");
        } finally {
            Machine.current(owner);
            owner.pop();
            Machine.current(root);
        }
    }

    /**
     * A WRITE BELOW THE CACHE IS A WRITE OF THE COMPILER (review, 2026-12-26): it changes none of the cache's codes, but it
     * moves the compiler's version, so every code the cache kept is compiled again
     */
    @Test
    void aWriteBelowTheCacheCompilesItsCodesAgain() {
        final Machine root = Machine.current();
        final Machine machine = root.push(f("~::rewritten::"));
        try {
            keep("1.plus(2)");
            Machine.write(f("~::compiler/process/cache/note"), str("x"));
            assertNull(kept(machine, "1.plus(2)"), "a write below the cache moves the compiler's version");
        } finally {
            Machine.current(machine);
            machine.pop();
            Machine.current(root);
        }
    }

    /**
     * A PARENT WHOSE COMPILER CHANGED SINCE THE PUSH WARMS NOTHING (review, 2026-12-26): a pushed machine's compiler is a
     * clone of its parent's as it stood at the push, so a code its parent compiled since its compiler changed, its
     * version moved by a write below it or a check point its typer asserts, came from stages the child's clone does not
     * hold, and a warm leaves it behind. Each row: the change to the parent's compiler % what it moves.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "version % a write below the compiler moves its version",
            "checks  % a check point its typer asserts moves its checks"})
    void aParentWhoseCompilerChangedSinceThePushWarmsNothing(final String change, final String moves) {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::recompiled::"));
        try {
            final Machine child = parent.push(f("~::child::"));
            Machine.current(parent);
            final Typer typer = parent.compiler().process().typer();
            final boolean checked = typer.asserts(Typer.INST_DOM);
            try {
                if ("version".equals(change))
                    Machine.write(f("~::compiler/process/cache/note"), str("x"));
                else
                    typer.asserts(Typer.INST_DOM, !checked);
                final Code code = keep("1.plus(2)");
                assertSame(code, kept(parent, "1.plus(2)"), "the parent keeps the code its changed compiler compiled");
                Cache.warm(parent, child);
                assertNull(kept(child, "1.plus(2)"), moves + ", so the child holds no code compiled since");
            } finally {
                typer.asserts(Typer.INST_DOM, checked);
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
     * A COMPILER ITS TEMPLATE BUILDS IS ITS MACHINE'S (review, 2026-12-26), as one its slot holds is bound when the machine
     * is made: its memo is that machine's to key, so the machine's lookups are answered by it. The template is written and
     * first applied where another machine stands: where the machine itself stands, its slot's type check applies the
     * template, which asks the machine for the very compiler it is building.
     */
    @Test
    void aCompilerItsTemplateBuildsIsItsMachines() {
        final Machine root = Machine.current();
        final Machine machine = root.push(f("~::templated::"));
        try {
            Machine.current(root);
            machine.compiler(instLambda((lhs, inst) -> BasicCompiler.defaults()));
            assertSame(machine, machine.compiler().machine(), "the compiler its template built is the machine's");
            Machine.current(machine);
            assertSame(Cache.instructions(PLUS), Cache.instructions(PLUS), "so its lookups are answered by its memo");
        } finally {
            Machine.current(machine);
            machine.pop();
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
