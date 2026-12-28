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

package studio.phaseshift.metatron.isa.m.space;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.Int;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs0;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * The variable stack (the machine's arg stack) is where a relative write ({@code a -> 14}) must persist
 * its binding so a later relative read ({@code *a}) finds it — the write is received in the stack's persistent
 * root, not in a frame that a subsequent evaluation pops away.
 */
public class variableStackTest extends AbstractMetatronTest {

    @ParameterizedTest
    @TestData(value = {"a -> 14"}, oneTime = true)
    @CsvSource(value = {
            "*a             % 14",
            "a->13; *a      % 13",
            "*a             % 13",
    }, delimiter = '%')
    void testVariablePersistence(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // A BRANCH URI IS A SUM OF ADDRESSES (Marko, 2026-11-10): br/{a,b}/c -> 23 binds br/a/c and br/b/c, and
            // *br/{a,b}/c reads both into one stream
            "br/{a,b}/c -> 23; *br/{a,b}/c                 % {2}23",
            "br/{a,b}/c -> 23; *br/a/c                     % 23",
            "br/{a,b}/c -> 23; *br/b/c                     % 23",
            // an unbound branch adds nothing
            "br/{a,b}/c -> 23; *br/{b,q}/c                 % 23",
            // the branches are separate bindings: rebinding one leaves the other
            "br/{a,b}/c -> 23; br/a/c -> 7; *br/{a,b}/c    % {7,23}",
            // the write answers its obj, as any write does (x -> y is y), however many bindings it made
            "br/{a,b}/c -> 23                              % 23",
    }, delimiter = '%')
    void testBranchBindings(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A TRAILING / READS THE ARROWS BELOW A HEAD (Marko, 2026-12-05), a variable's as a space's: vs/ reads as vs/+/,
     * each arrow keyed by its path below the pattern's literal head, a dot segment no level of the tree, and a mono has
     * nothing below it where a rec holds it (a path written below a bound mono is read by
     * testAPathBelowAValueIsWrittenBesideIt). Each row: the expression % its result.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "vs -> [a=>[b=>1],c=>2]; *vs/                % {a=>[b=>1],c=>2}",
            "vs -> [a=>[b=>1],c=>2]; *vs/a/              % b=>1",
            "vs -> [a=>[b=>1],c=>2]; *vs/+/+/            % <a/b>=>1",
            "vs -> [a=>[b=>1],c=>2]; *vs/c/              % noobj",
            "vs -> [1,2]; *vs/+/                         % {<0>=>1,<1>=>2}",
            "vs -> [1,2]; *<vs/./+/>                     % {<0>=>1,<1>=>2}",
            "vs -> [1,2]; *<vs/0/../+/>                  % {<0>=>1,<1>=>2}",
    }, delimiter = '%')
    void testATrailingSlashReadsBelowTheHead(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PATH BELOW A VALUE IS WRITTEN BESIDE IT (Marko, 2026-12-28: "keep both, read the sum"): a path that meets a
     * value that is no poly above its end, at any depth, is a binding of its own, as a store of flat keys keeps it, and a
     * later write or delete at that path replaces or removes that binding. A read adds the value and what is below it, as
     * Rec.at reads {@code [pa=>5,pa/x=>6]>>pa}, and rebinding or deleting the name leaves the bindings beside it. Merged,
     * the value was replaced by the nesting ({@code *pa} read {@code [x=>6]}). A path below a rec still goes into the rec,
     * and goes with it when the name is rebound, as does a path below a deleted name, which holds nothing. A pattern path
     * is a path, kept beside a value as a pattern key, and the nesting is read no further than a pattern segment. Each
     * row binds names of its own, as the bindings persist. Each row: the expression % its result.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "pa -> 5; pa/x -> 6; *pa                                 % {5,[x=>6]}",
            "pb -> 5; pb/x -> 6; *pb/x                               % 6",
            "pc -> 5; pc/x -> 6; *pc/                                % x=>6",
            "pd -> 5; pd/x -> 6; pd/x -> noobj; *pd                  % 5",
            "pe -> 5; pe/x -> 6; pe -> noobj; *pe/x                  % 6",
            "pf -> 5; pf/x -> 6; pf -> 7; *pf                        % {7,[x=>6]}",
            "pg -> [a=>1]; pg/b -> 2; *pg                            % [a=>1,b=>2]",
            "ph -> {int::1,int::2}; ph/b -> 3; *ph                   % {1,2,[b=>3]}",
            "pi -> 5; pi/x -> 6; pi -> noobj; pi/x -> noobj; *pi/x   % noobj",
            "pj -> 5; pj/x -> 6; pj -> [y=>1]; pj/x -> 7; *pj/x      % 7",
            "pk/m/r -> 1; pk/m/r/s -> 2; *pk/m/r                     % {1,[s=>2]}",
            // uri.adoc's example of a branch read: *n/m read [r=>[s=>2]] while the nesting replaced the 1
            "pm/m/r -> 1; pm/m/r/s -> 2; *pm/m                       % [r=>{1,[s=>2]}]",
            "pl -> 5; <pl/b/..> -> 22; *pl                           % 22",
            "pn -> [a=>1]; pn/b -> 2; pn -> 7; *pn                   % 7",
            // the path is resolved before the nesting is read below it: po/x/../b is po/b, merged into the rec
            "po -> [x=>1]; <po/x/../b> -> 6; po -> 7; *po            % 7",
            "pq -> 5; pq/x -> noobj; *pq                             % 5",
            "pr -> 5; pr -> noobj; pr/y -> 1; pr -> 7; *pr           % 7",
            "pp -> 5; <pp/+> -> 6; *pp                               % 5",
            "pt -> 5; <pt/+> -> 6; *pt/x                             % 6",
            "pu -> [a=>[q=>1],b=>[r=>2]]; <pu/+/c> -> 6; pu -> 7; *pu/a/c  % noobj",
    }, delimiter = '%')
    void testAPathBelowAValueIsWrittenBesideIt(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void nestedCallsAndLiveStackInspectionSeeBothFrames() {
        final variableStack stack = new variableStack(f("+/#"));
        final var args = rec("lhs", jnt(90), "k", jnt(42));
        stack.pushCall(jnt(7), args);
        checkEquality(LOG, jnt(7), stack.read(f("lhs")), true);
        checkEquality(LOG, jnt(42), stack.read(f("k")), true);
        checkEquality(LOG, args, stack.binding(f("args")), true);
        stack.pushCall(jnt(11), rec("k", jnt(9)));
        checkEquality(LOG, jnt(11), stack.read(f("lhs")), true);
        checkEquality(LOG, jnt(9), stack.read(f("args/k")), true);
        stack.popCall();
        checkEquality(LOG, jnt(7), stack.read(f("lhs")), true);

        final var frames = stack.sjvm();
        assertEquals(2, frames.size());
        checkEquality(LOG, args, frames.peek().atDirect("args"), true);
        stack.popCall();
        assertEquals(0, frames.size());
        stack.pushCall(jnt(8), args);
        assertEquals(2, frames.size());
        checkEquality(LOG, jnt(8), frames.peek().atDirect("lhs"), true);
        stack.popCall();
        assertEquals(0, frames.size());
    }

    @Test
    void inspectingAPendingCallImmediatelyExposesBothFrames() {
        final var stack = new variableStack(f("+/#"));
        final var args = rec("k", jnt(3));
        stack.pushCall(jnt(7), args);
        final var frames = stack.sjvm();
        assertEquals(2, frames.size());
        checkEquality(LOG, args, frames.getFirst(), true);
        checkEquality(LOG, rec("lhs", jnt(7), "args", args), frames.peek(), true);
        stack.popCall();
        assertEquals(0, frames.size());
    }

    @Test
    void mutableBagBindingsObserveCallEntryAndSingletonReads() {
        final var stack = new variableStack(f("+/#"));
        final var args = rec("lhs", jnt(99));
        final var empty = objs0();
        stack.pushCall(empty, args);
        empty.append(jnt(7));
        checkEquality(LOG, jnt(99), stack.binding(f("lhs")), true);
        stack.popCall();

        final var bag = objs(jnt(3), jnt(7));
        stack.pushCall(bag, args);
        bag.take();
        final var single = bag.stream().findFirst().orElseThrow();
        checkEquality(LOG, single, assertInstanceOf(Int.class, stack.binding(f("lhs"))), true);
        stack.sjvm();
        checkEquality(LOG, single, assertInstanceOf(Int.class, stack.binding(f("lhs"))), true);
        stack.popCall();
    }

    @Test
    void failedMaterializationPreservesTheEnclosingFrame() {
        final var args = rec("k", jnt(3));
        final var outer = rec("outer", jnt(11));
        final var stack = new variableStack(f("+/#")) {
            @Override
            public void push(final Poly frame) {
                if (frame != args && frame != outer) throw MTronException.of("caller frame rejected");
                super.push(frame);
            }
        };
        stack.push(outer);
        stack.pushCall(jnt(7), args);
        try {
            assertThrows(MTronException.class, stack::sjvm);
        } finally {
            stack.popCall();
        }
        checkEquality(LOG, outer, stack.peek(), true);
        // An eager call after live exposure must unwind its arguments even though pushCall never returned.
        stack.sjvm();
        assertThrows(MTronException.class, () -> stack.pushCall(jnt(7), args));
        assertEquals(1, stack.sjvm().size());
        checkEquality(LOG, outer, stack.pop(), true);
    }

    @Test
    void testConstructingAStackInAChildDoesNotShadowTheParent() {
        final Machine parent = Machine.current();
        final Machine child = parent.push();
        try {
            // The arg stack is the thread's local variables, reached via Memory.argStack(), not a machine space.
            // Constructing one while a child is current must not put a +/# into the child's index — its +/# would
            // match /sys/log and /m/inst and shadow the parent's real spaces.
            new variableStack(f("+/#"));

            final boolean stackSpaceInIndex = child.memory().spaces().jvm().values().stream()
                    .map(o -> (Space) o)
                    .anyMatch(s -> f("+/#").equals(s.pattern()));
            assertFalse(stackSpaceInIndex, "the arg stack must not register +/# into the frame's space index");
        } finally {
            child.pop();
        }
    }
}
