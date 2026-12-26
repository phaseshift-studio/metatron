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

package studio.phaseshift.metatron.isa.m.mach.type;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.util.MTronException;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * ONE VERSION, EVERY COMPONENT (Marko, 2026-12-25: "We should simply add a method to Components interface.
 * Component.version() ... This way it trickles down to all components nicely and we have one instruction we write in
 * mtron to check component versioning."): every component of a machine answers {@link Component#version()}, read in
 * mtron as {@code *~::<component>.version()}. It moves when something big happens to the component and never while the
 * component is only used. A pushed machine's instruction set, memory and network names move with its parent's and never
 * move them; its compiler and its processor are its own from the push.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ComponentVersionTest extends AbstractMetatronTest {

    /** a program the compile cache keeps for its text: it reads nothing and holds only ints */
    private static final String KEPT = "1.plus(2).mult(3)";

    private static Component component(final Machine machine, final String component) {
        return switch (component) {
            case INSTSET -> machine.instset();
            case MEM -> machine.memory();
            case NET -> machine.network();
            case COMPILER -> machine.compiler();
            case PROC -> machine.processor();
            default -> throw MTronException.of("a machine has no component %s", component);
        };
    }

    /**
     * the instruction answers the version the component holds, every component of the machine
     */
    @ParameterizedTest
    @CsvSource(value = {"instset", "mem", "net", "compiler", "proc"}, delimiter = '%')
    void everyComponentAnswersItsVersion(final String component) {
        checkEquality(LOG, Machine.evaluate("*~::" + component + ".version()"),
                      jnt(component(Machine.current(), component).version()), true);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // an instruction set and a memory were written at boot, and no version is less than 0
            "*~::instset.version().gt(0)    % true",
            "*~::mem.version().gt(0)        % true",
            "*~::compiler.version().lt(0)   % false",
            // what is not a machine's component has no version
            "[a=>1].version()               % <ERROR>",
            "5.version()                    % <ERROR>"
    }, delimiter = '%')
    void aVersionIsAComponentsInt(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A COMPONENT MOVES WHEN SOMETHING BIG HAPPENS TO IT, AND WHAT A FRAME HOLDS OF ITS PARENT'S MOVES WITH IT. The
     * program runs in one of two frames pushed below the class's machine, the parent or the child below it: a use moves
     * nothing; a change moves the component where it is made; a change in the parent's instruction set, memory or
     * network names moves the child's, never the other way; a frame's compiler and processor are its own.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // used, a component keeps its version
            "instset  % parent % 1.plus(2).mult(3)                                                         % false % false",
            "mem      % parent % *~::mem/space                                                             % false % false",
            "net      % parent % *~::net/prefix                                                            % false % false",
            "compiler % parent % 1.plus(2).mult(3)                                                         % false % false",
            // ... and a processor's computers and fails are what it ran, not what it is
            "proc     % parent % ~::proc/fail -> noobj                                                     % false % false",
            // an instruction set's door written
            "instset  % parent % *~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float) % true  % true",
            "instset  % child  % *~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float) % true  % false",
            // a space mounted
            "mem      % parent % memspace::[pattern=></vprobe/#>]@~::mem/space/vprobe                      % true  % true",
            "mem      % child  % memspace::[pattern=></vprobe/#>]@~::mem/space/vprobe                      % true  % false",
            // a service named: a child inherits its parent's prefix table
            "net      % parent % ~::net/prefix -> [//vprobe => <loop://vprobe>]                            % true  % true",
            "net      % child  % ~::net/prefix -> [//vprobe => <loop://vprobe>]                            % true  % false",
            // a typer check written: the child's compiler is its own
            "compiler % parent % ~::compiler/process/typer/check/inst_dom -> true                          % false % true",
            "compiler % child  % ~::compiler/process/typer/check/inst_dom -> true                          % true  % false",
            // a tracer point written: the child's processor is its own
            "proc     % parent % @~::proc/tracer/stack >>= [java_stack => false]                           % false % true",
            "proc     % child  % @~::proc/tracer/stack >>= [java_stack => false]                           % true  % false"
    }, delimiter = '%')
    void aComponentMovesWhenItChanges(final String component, final String where, final String program,
                                      final boolean child, final boolean parent) {
        final Machine root = Machine.current();
        final Machine above = root.push(f("~::versioned::"));
        final Machine below = above.push(f("~::frame::"));
        try {
            final long aboveBefore = component(above, component).version();
            final long belowBefore = component(below, component).version();
            Machine.current("parent".equals(where) ? above : below);
            checkEquality(LOG, bool(false), bool(Machine.evaluate(program).isFail()), true);
            checkEquality(LOG, bool(child), bool(belowBefore != component(below, component).version()), true);
            checkEquality(LOG, bool(parent), bool(aboveBefore != component(above, component).version()), true);
        } finally {
            Machine.current(below);
            below.pop();
            Machine.current(above);
            above.pop();
            Machine.current(root);
        }
    }

    /**
     * A FRAME'S CHANGE KEEPS ITS PARENT'S CODES (Marko, 2026-12-25: "the instruction set of the parent is inherited by
     * the child. So any mutations to the instruction set at the child could invalidate the cache without invaliadting
     * the parent's intsruction set cache."): a code a machine kept for its text is answered again after a frame below it
     * writes its instruction set, mounts a space and names a service, and is compiled again once the machine's own
     * instruction set changes.
     */
    @Test
    void aFramesChangeKeepsItsParentsCodes() {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::kept::"));
        try {
            final ProcessCompiler process = parent.compiler().process();
            process.apply(str(KEPT));
            final Code kept = process.apply(str(KEPT));
            assertSame(kept, process.apply(str(KEPT)), KEPT + " is kept for its text");
            final Machine child = parent.push(f("~::below::"));
            try {
                Machine.evaluate("*~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float)");
                Machine.evaluate("memspace::[pattern=></kprobe/#>]@~::mem/space/kprobe");
                Machine.evaluate("~::net/prefix -> [//kprobe => <loop://kprobe>]");
            } finally {
                Machine.current(child);
                child.pop();
                Machine.current(parent);
            }
            assertSame(kept, process.apply(str(KEPT)), "a frame's changes keep its parent's codes");
            Machine.evaluate("*~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float)");
            assertNotSame(kept, process.apply(str(KEPT)), "the machine's own instruction set changed, so it compiles again");
        } finally {
            Machine.current(parent);
            parent.pop();
            Machine.current(root);
        }
    }
}
