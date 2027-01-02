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

package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.type.processor.monad.BasicStatefulMonad.statefulMonad;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class PolyProcessTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(value = {
            "1                % false % false",
            "[1,2]            % true  % false",
            "[a=>1]           % true  % false",
            "a=>1             % true  % false",
            "plus(1)          % false % true",
            "plus(1).mult(2)  % false % true",
    }, delimiter = '%')
    void membership(final String source, final boolean structure, final boolean process) {
        final Obj obj = ObjmtronSerializer.parse(source);
        assertEquals(structure, obj.isPolyStruct(), source);
        assertEquals(process, obj.isPolyProcess(), source);
        assertEquals(structure || process, obj.isPoly(), source);
        assertEquals(process, obj.isCall(), source);
    }

    @Test
    void inspectingCallsKeepsPointersAndBodiesDormant() {
        final AtomicInteger runs = new AtomicInteger();
        final Inst pointer = auto_(() -> jnt(runs.incrementAndGet())).tryToInst().asInst();
        final Inst step = instC(f("probe"), lst(pointer), (lhs, inst) -> jnt(runs.incrementAndGet()));
        final Code code = MCode.of(List.of(step, pointer, step));
        assertEquals(3, code.count());
        assertEquals(1, code.cycles());
        assertEquals(List.of(jnt(0), jnt(1), jnt(2)), code.keys().toList());
        assertEquals(List.of(step, pointer, step), code.elements().toList());
        assertEquals(pointer, code.atDirect(jnt(1)));
        assertEquals(pointer, step.at(jnt(0)));
        assertEquals(List.of(pointer), step.elements().toList());
        assertEquals(List.of(pointer), step.values().toList());
        for (final String wildcard : List.of("+", "#")) {
            assertEquals(pointer, step.atDirect(uri(wildcard)));
            assertEquals(pointer, MCode.of(List.of(pointer)).atDirect(uri(wildcard)));
        }
        assertEquals(0, runs.get(), "structural reads must not run the call or its argument");
        checkEquality(LOG, jnt(1), pointer.autoResolve(step), true);
    }

    @Test
    void changingAnArgumentPreservesTheInstructionAndItsSeed() {
        final Obj key = uri("n");
        final Inst step = instC(f("probe"), rec(key, jnt(2)), (lhs, inst) -> inst.arg("n", 0), jnt(42));
        final Inst updated = step.at(key, jnt(3));
        assertEquals(List.of(key), updated.keys().toList());
        assertEquals(List.of(jnt(3)), updated.values().toList());
        assertEquals(updated.args().elements().toList(), updated.elements().toList());
        assertEquals(step.tid(), updated.tid());
        assertSame(step.f(), updated.f());
        assertEquals(step.seed(), updated.seed());
        checkEquality(LOG, jnt(2), step.at(key), true);
        checkEquality(LOG, jnt(3), updated.at(key), true);
    }

    @Test
    void noobjHaltsAtTheInstructionAndKillsAtTheObj() {
        final Inst step = ObjmtronSerializer.parse("plus(1)");
        final var halted = statefulMonad(jnt(1), step.zero(), rec(), noobj());
        final var dead = statefulMonad(noobj(), step, rec(), noobj());
        assertSame(noobj(), halted.inst());
        assertEquals(List.of(true, false), List.of(halted.halted(), halted.dead()));
        assertEquals(List.of(false, true), List.of(dead.halted(), dead.dead()));
    }

    @Test
    void anArgumentIsInspectedAsACallAndAppliedAsItsRange() {
        final Inst outer = ObjmtronSerializer.parse("plus(mult(2))");
        final Obj inner = outer.atDirect(jnt(0));
        assertEquals(ObjmtronSerializer.<Obj>parse("mult(2)"), inner);
        checkEquality(LOG, jnt(6), inner.apply(jnt(3)), true);
        checkEquality(LOG, jnt(9), outer.apply(jnt(3)), true);
        checkEquality(LOG, lst(jnt(11), jnt(20)), ObjmtronSerializer.parse("[plus(1),mult(2)].mapp(apply(10))").apply(), true);
    }

    @Test
    void dataExpansionKeepsCallsWhole() {
        final Inst step = ObjmtronSerializer.parse("plus(1)");
        final Code code = MCode.of(List.of(step, step));
        assertEquals(List.of(step, code), objs(step, code).elements().toList());
        assertEquals(List.of(step), step.structureElements().toList());
        assertEquals(List.of(code), code.structureElements().toList());
    }

    @Test
    void anAnchoredEditWritesTheWholeInstruction() {
        final var address = f("poly_process_test");
        try {
            final Inst step = ObjmtronSerializer.parse("plus(1)");
            final Inst anchored = step.vid(address).asInst();
            final Inst updated = anchored.at(jnt(0), jnt(2));
            assertEquals(address, updated.vid());
            assertEquals(step.tid(), updated.tid());
            checkEquality(LOG, jnt(2), Machine.read(address).asInst().arg(0), true);
        } finally {
            Machine.write(address, noobj());
        }
    }

    @Test
    void codeSlotsAcceptOnlyInstructions() {
        final Inst a = ObjmtronSerializer.parse("plus(1)");
        final Inst b = ObjmtronSerializer.parse("mult(2)");
        final Code original = MCode.of(List.of(a, b));
        final Code changed = original.at(jnt(0), b);
        assertEquals(List.of(a, b), original.jvm());
        assertEquals(List.of(b, b), changed.jvm());
        assertThrows(MTronException.class, () -> original.at(jnt(1), jnt(7)));
        assertThrows(MTronException.class, () -> original.at(jnt(3), a));
        for (final Obj key : List.of(jnt(1L << 32), uri("4294967296"), jnt(Integer.MAX_VALUE))) {
            assertThrows(MTronException.class, () -> original.at(key, a));
            assertSame(original, original.at(key, noobj()));
            assertEquals(noobj(), original.atDirect(key));
        }
        assertEquals(List.of(a, a), original.at(jnt(-1), a).jvm());
        assertEquals(List.of(a, b, a), original.at(uri("2"), a).jvm());
        assertEquals(List.of(b), changed.at(jnt(1), noobj()).jvm());
        assertSame(noobj(), changed.zero());
        assertEquals(0, noobj().count());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[{2}plus(1)] % 1",
            "[plus(1)]{2} % 2",
    }, delimiter = '%')
    void instructionSpanStaysOnCode(final String source, final int slots) {
        assertEquals(slots, ObjmtronSerializer.parse(source).apply().asLst().count(), source);
    }
}
