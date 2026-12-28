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

package studio.phaseshift.metatron.algebra;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE LAW BLOCK AS A VALUE — what an {@link Algebra} says about the theories a type models, and the two properties
 * that make it safe to hand around: it is the rec it views (so nothing about introspection, serialization or selection
 * changes), and every change is a copy (so a view can never write back into the block a {@code ?decq} declaration
 * holds).
 *
 * <p>The fixture is the structure {@code TheoryHelper.instances} answers — theory-instance name to declaration rec, in
 * declaration order — modeled on int's declared ring: {@code ring => [zero => 0, one => 1]} and
 * {@code group => [op => plus, id => 0]}. A real block is read by the sibling {@code AlgebraTester}, which instruction set tests register their types with;
 * here the block is written by hand so the order and the values under test are unambiguous.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class AlgebraTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "23    % ring          % 23{0}        % 1",
            "23    % ring          % {0}23        % 0",
            "23    % ring          % {0}23{0}     % 0",
            "23    % add_monoid    % {0}23{0}     % 0",
            "23    % mul_monoid    % 23{0}        % 1",
            "<a/b> % ring_a        % <a/b>{0}     % <>",
            "<a/b> % ring_b        % <a/b>{0}     % <+>",
            "<a/b> % ring_b        % {0}<a/b>{0}  % <noobj>"
    })
    void coefficientIdentitiesInTheSelectedInstance(final String literal, final String form, final String expression, final String expected) {
        final Obj sample = Machine.parse(literal);
        final Rec instance = TheoryHelper.instance(sample.type(), f(form));
        final Obj actual = AlgebraTester.coefficientValue(expression, sample, sample.type(), f(form), instance);
        assertEquals(Machine.parse(expected), actual, expression);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"{0}(a=>1)", "{0}(a=>1){0}"})
    void coefficientUsesTheEvaluatedRelationZero(final String expression) {
        final Obj arrow = Machine.parse("(a=>1)");
        final Rec ring = TheoryHelper.instance(arrow.type(), RING_FORM);
        final Obj actual = AlgebraTester.coefficientValue(expression, arrow, arrow.type(), RING_FORM, ring);
        assertEquals(arrow.asRel().zero(), actual, expression);
        assertFalse(actual.isObjCall(), expression);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "add_monoid % {0}/m/inst/plus(1){0} % /m/inst/end",
            "mul_monoid % /m/inst/plus(1){0}    % /m/inst/id"
    })
    void coefficientKeepsTheCodeIdentityAsAnInstruction(final String form, final String expression, final String expected) {
        final Code sample = code(Machine.parse("plus(1)").asCall());
        final Rec instance = TheoryHelper.instance(sample.type(), f(form));
        final Obj actual = AlgebraTester.coefficientValue(expression, sample, sample.type(), f(form), instance);
        assertEquals(f(expected), actual.asInst().tid().basePath(), expression);
    }

    /**
     * A type's law block: two theory instances, ring before group — the order the declaration was written in.
     */
    private static Rec laws() {
        // A THEORY INSTANCE IS AN EXAMPLE, NOT A VIEW: a ring states its operations (add/mul are inst::T) and a
        // group states its inverse -- a rec that omits them is a fragment, and the theory type is right to refuse it.
        final Map<Obj, Obj> ring = new LinkedHashMap<>();
        ring.put(uri(ADD), plus_(INT_TYPE).tryToInst());
        ring.put(uri(MUL), mult_(INT_TYPE).tryToInst());
        ring.put(uri(ZERO), jnt(0));
        ring.put(uri(ONE), jnt(1));
        final Map<Obj, Obj> group = new LinkedHashMap<>();
        group.put(uri(OP), plus_(INT_TYPE).tryToInst());
        group.put(uri(ID), jnt(0));
        group.put(uri(INV), neg_().tryToInst());
        final Map<Obj, Obj> block = new LinkedHashMap<>();
        block.put(uri(RING_FORM), rec(ring, RING_THEORY_TID, null));
        block.put(uri("group"), rec(group, GROUP_THEORY_TID, null));
        return rec(block);
    }

    /**
     * A ring with one more role — the declaration a copy-on-write extension writes in place of the original.
     */
    private static Rec richerRing() {
        final Map<Obj, Obj> ring = new LinkedHashMap<>();
        ring.put(uri(ADD), plus_(INT_TYPE).tryToInst());
        ring.put(uri(MUL), mult_(INT_TYPE).tryToInst());
        ring.put(uri(ZERO), jnt(0));
        ring.put(uri(ONE), jnt(1));
        ring.put(uri(INV), neg_().tryToInst());   // the extra role this extension adds
        return rec(ring, RING_THEORY_TID, null);
    }

    /**
     * A block declares its theories in its own write order, and each name answers through both written forms — the address
     * the block is keyed by and the language text a reader has in hand.
     */
    @Test
    void theoriesAreListedInDeclarationOrder() {
        final Algebra algebra = Algebra.of(laws());

        assertEquals(List.of(RING_FORM, f("group")), algebra.theories());
        assertTrue(algebra.models(RING_FORM));
        assertTrue(algebra.models(f("group")));
        assertFalse(algebra.models(FIELD_FORM));

        final Obj zero = algebra.theory(RING_FORM).at(uri(ZERO));
        final Obj one = algebra.theory(RING_FORM).at(uri(ONE));
        final Obj op = algebra.theory(f("group")).at(uri(OP));
        assertEquals(jnt(0), zero);
        assertEquals(jnt(1), one);
        assertEquals(plus_(INT_TYPE).tryToInst(), op);
    }

    /**
     * A value that declares no theory answers an empty algebra rather than a null, so a caller never has to test the
     * view before asking it a question — the same answer for a noobj, for an empty rec, and for no rec at all.
     */
    @Test
    void aValueThatDeclaresNoTheoriesAnswersEmpty() {
        final Algebra fromNoObj = Algebra.of(noobj().asRec());
        final Algebra fromEmptyRec = Algebra.of(rec());
        final Algebra fromNothing = Algebra.of(null);

        assertTrue(fromNoObj.theories().isEmpty());
        assertEquals(rec0(), fromNoObj.theory(RING_FORM));
        assertFalse(fromNoObj.models(RING_FORM));
        assertTrue(fromEmptyRec.theories().isEmpty());
        assertTrue(fromNothing.theories().isEmpty());
        assertEquals(rec0(), fromNothing.theory(RING_FORM));
    }

    /**
     * A change is a copy: the receiver keeps the declaration it had, the child answers the one written over it, and
     * neither writes into the block the view was built from.
     */
    @Test
    void withIsCopyOnWrite() {
        final Rec laws = laws();
        final Algebra original = Algebra.of(laws);
        final Rec declaredRing = original.theory(RING_FORM);

        final Rec richerRing = richerRing();
        final Algebra amended = original.with(RING_FORM, richerRing);
        assertEquals(richerRing, amended.theory(RING_FORM));
        // the extension adds a FIFTH role (neg); mul is part of every legitimate ring, so it cannot be the added one
        assertEquals(neg_().tryToInst(), amended.theory(RING_FORM).at(uri(INV)));
        assertEquals(declaredRing, original.theory(RING_FORM));
        assertTrue(original.theory(RING_FORM).at(uri(INV)).isNoObj());

        final Algebra extended = original.with(FIELD_FORM, rec(new LinkedHashMap<>()));
        assertTrue(extended.models(FIELD_FORM));
        assertFalse(original.models(FIELD_FORM));
        assertEquals(2, original.theories().size());
        assertEquals(3, extended.theories().size());
        // the source block keeps its two theories: the copy-on-write never reaches it
        assertEquals(2, laws.jvm().size());
        assertEquals(declaredRing, Algebra.of(laws).theory(RING_FORM));
    }

    /**
     * The view IS the rec — an Algebra answers itself as the rec it already is, and is handed back unchanged when it
     * comes in through the factory again, so no boundary in the JVM can tell the two apart.
     */
    @Test
    void theViewIsTheRecItViews() {
        final Algebra algebra = Algebra.of(laws());

        assertSame(algebra, algebra.toRec());
        assertSame(algebra, Algebra.of(algebra));
    }

    /**
     * The view still inspects as the rec it is: the block's entries read back at their addresses exactly as the Java
     * accessors answer them, and the view owns its map — a write through it never reaches the block it came from.
     */
    @Test
    void theViewInspectsAsTheRecItIs() {
        final Rec laws = laws();
        final Algebra algebra = Algebra.of(laws);

        assertTrue(algebra.isRec());
        assertEquals(REC_TID, algebra.tid());
        final Obj ring = algebra.at(uri(RING_FORM));
        assertTrue(ring.isRec());
        assertEquals(algebra.theory(RING_FORM), ring.asRec());
        assertEquals(jnt(1), ring.asRec().at(uri(ONE)));

        algebra.jvm().put(uri("semilattice"), rec(new LinkedHashMap<>()));
        assertEquals(3, algebra.theories().size());
        assertEquals(2, laws.jvm().size());
    }
}
