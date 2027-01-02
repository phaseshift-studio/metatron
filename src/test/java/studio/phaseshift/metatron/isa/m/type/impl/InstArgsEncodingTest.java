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

package studio.phaseshift.metatron.isa.m.type.impl;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.GenericBinder;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Type;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Instruction signatures, argument admission and law matching.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class InstArgsEncodingTest extends AbstractMetatronTest {

    /**
     * A minting address no instset registers, so a probe is a fresh contract and never a write into a live space.
     */
    private static final fURI PROBE_TID = f("/m/declared_arg_probe");

    /**
     * The address a USER call is minted at — an inst that names an operation without claiming its declaration.
     */
    private static final fURI CALL_TID = f("/m/declared_arg_call");

    /**
     * A probe instruction: {@code int x int -> int}, with the given declared arguments.
     */
    private Inst probe(final Poly<?, ?> args) {
        return MInst.instC(this.probeTid(), args, (lhs, inst) -> lhs);
    }

    private fURI probeTid() {
        return PROBE_TID.dom(INT_TYPE.vid()).rng(INT_TYPE.vid());
    }

    @Test
    void theDeclaredArgumentTypesAreWrittenIntoTheTid() {
        final Inst inst = this.probe(lst(STR_TYPE));
        assertTrue(inst.tid().hasArgs());
        assertEquals(List.of(STR_TYPE.vid()), inst.tid().args());
        final String rendered = inst.tid().toString();
        assertTrue(rendered.contains("[" + STR_TYPE.vid() + "]"), rendered);
        // the canonical render round-trips: one fURI has exactly one written form
        assertEquals(rendered, f(rendered).toString());
    }

    @Test
    void severalDeclaredArgumentTypesKeepTheirOrder() {
        final Inst inst = this.probe(lst(STR_TYPE, URI_TYPE));
        assertEquals(List.of(STR_TYPE.vid(), URI_TYPE.vid()), inst.tid().args());
        final String rendered = inst.tid().toString();
        assertTrue(rendered.contains("[" + STR_TYPE.vid() + "," + URI_TYPE.vid() + "]"), rendered);
        assertEquals(rendered, f(rendered).toString());
    }

    @Test
    void aKnownZeroArgumentListDeclaresTheBareArgsKey() {
        // ZERO IS A CLAIM: the empty bracket says "takes no arguments", which is not the same as no claim at all
        final Inst inst = this.probe(lst());
        assertTrue(inst.tid().hasArgs(), inst.tid().toString());
        assertTrue(inst.tid().hasArgs());
        assertTrue(inst.tid().args().isEmpty());
        final String rendered = inst.tid().toString();
        assertTrue(rendered.contains("[,]"), rendered);
        assertFalse(rendered.contains("args="), rendered);          // the query carries no argument types
        assertEquals(rendered, f(rendered).toString());             // and the empty bracket round-trips
        // NO CLAIM is a tid minted with no argument Poly at all
        final Inst unknown = MInst.instC(this.probeTid(), null, (lhs, ignored) -> lhs);
        assertFalse(unknown.tid().hasArgs());
        assertEquals(this.probeTid(), unknown.tid());
    }

    @Test
    void aValueArgumentIsEncodedByItsSpecificTypeId() {
        final Inst inst = this.probe(lst(jnt(5)));
        assertEquals(List.of(INT_TYPE.vid()), inst.tid().args());
        final String rendered = inst.tid().toString();
        assertTrue(rendered.contains("[/m/int]"), rendered);
    }

    @Test
    void aNamedArgumentListIsEncodedPositionallyInInsertionOrder() {
        // NAMES ARE NOT REPRESENTABLE in an ordered component: the types are written in insertion order, and the
        // names stay on the argument Poly
        final Inst inst = MInst.instC(this.probeTid(),
                rec(uri("first"), T(STR_TID.maybe()), uri("age"), T(INT_TID)), (lhs, ignored) -> lhs);
        assertFalse(inst.args().isLst());
        assertTrue(inst.tid().hasArgs());
        assertEquals(List.of(T(STR_TID.maybe()).vid(), INT_TYPE.vid()), inst.tid().args());
        final String rendered = inst.tid().toString();
        assertTrue(rendered.contains("str{?}"), rendered);          // the coefficient survives the trip
        assertEquals(rendered, f(rendered).toString());
    }

    @Test
    void nestedTypesKeepTheirBrackets() {
        final fURI slot = f("/m/lst[/m/int,/m/str]");
        final Inst nested = this.probe(lst(T(slot)));
        assertEquals(List.of(slot), nested.tid().args());
        assertEquals(nested.tid(), f(nested.tid().toString()));
    }

    @Test
    void anIsaPredicateIsRecognizedWhenItsInstDeclaresArgs() {
        // the SQL schema generator reads a type's isa predicate object; a predicate inst whose tid declares its
        // argument types must still be recognized as an isa (the tid equality that answered "no predicate" was the NPE)
        final Type type = TypeBuilder.build()
                .tid(REC_TID)
                .vid(f("/m/type_test/an_isa_with_args"))
                .isaPredicate(rec(T(URI_TID.maybe()), ALL_TYPE))
                .create();
        assertTrue(type.isIsaPredicate(), type.toString());
        assertTrue(type.isPredicateObj().isRec(), "the predicate object is the rec the schema generator traversals");
    }

    @Test
    void fullSignatureCompletesAnErasedInst() {
        final Inst plain = this.probe(lst(STR_TYPE, URI_TYPE)).tid(this.probeTid()).as();
        assertFalse(plain.tid().hasArgs());
        final Inst completed = Inst.Helper.fullSignature(plain);
        assertEquals(List.of(STR_TYPE.vid(), URI_TYPE.vid()), completed.tid().args());
        assertEquals(this.probeTid().args(List.of(STR_TYPE.vid(), URI_TYPE.vid())), completed.tid());
        // idempotent: a tid that already carries its args is returned as it stands
        assertSame(completed, Inst.Helper.fullSignature(completed));
        // zero IS a claim: an empty argument list, and an inst minted with a null argument slot (which now reads an
        // empty lst), both complete to the empty bracket
        assertTrue(Inst.Helper.fullSignature(this.probe(lst())).tid().hasArgs());
        final Inst nullArgs = MInst.instC(this.probeTid(), null, (lhs, ignored) -> lhs);
        final Inst completedNullArgs = Inst.Helper.fullSignature(nullArgs);
        assertTrue(completedNullArgs.tid().hasArgs(), "a null argument slot reads an empty lst, a zero claim");
        assertSame(completedNullArgs, Inst.Helper.fullSignature(completedNullArgs));
    }

    @Test
    void aDeclaredArgumentContractAdmitsOnlyItsStructure() {
        final Inst candidate = this.probe(lst(URI_TYPE));
        assertTrue(candidate.tid().hasArgs());
        // the right base form at the right arity
        assertTrue(Inst.Helper.admitsArgs(candidate, MInst.instB(CALL_TID, lst(uri("mtron.phaseshift.studio")))));
        // the wrong base form
        assertFalse(Inst.Helper.admitsArgs(candidate, MInst.instB(CALL_TID, lst(jnt(5)))));
        // the wrong arity
        assertFalse(Inst.Helper.admitsArgs(candidate, MInst.instB(CALL_TID,
                lst(uri("mtron.phaseshift.studio"), uri("metatron.phaseshift.studio")))));
        // a nested call's argument type cannot be read here, so it admits
        assertTrue(Inst.Helper.admitsArgs(candidate, MInst.instB(CALL_TID, lst(MInst.instB(f("/m/plus"), lst())))));
        // a candidate that declares ZERO admits a zero-argument call and refuses one that supplies an argument
        final Inst declaresZero = this.probe(lst());
        assertTrue(declaresZero.tid().hasArgs());
        assertTrue(Inst.Helper.admitsArgs(declaresZero, MInst.instB(CALL_TID, lst())));
        assertFalse(Inst.Helper.admitsArgs(declaresZero, MInst.instB(CALL_TID, lst(jnt(5)))));
        // a candidate that declares NOTHING (no argument Poly at all) claims nothing and admits anything
        final Inst undeclared = MInst.instC(this.probeTid(), null, (lhs, ignored) -> lhs);
        assertFalse(undeclared.tid().hasArgs());
        assertTrue(Inst.Helper.admitsArgs(undeclared, MInst.instB(CALL_TID, lst(jnt(5)))));
        assertTrue(Inst.Helper.admitsArgs(undeclared, MInst.instB(CALL_TID, lst(
                uri("mtron.phaseshift.studio"), uri("metatron.phaseshift.studio")))));
    }

    @Test
    void computedArgumentsSupplyTheLastRangeWithoutRunning() {
        final Inst integer = this.probe(lst(INT_TYPE));
        final Inst text = this.probe(lst(STR_TYPE));
        final Inst twice = MInst.instC(f("/m/probe").dom(INT_TID).rng(INT_TID), lst(),
                (lhs, inst) -> fail("resolution evaluated an argument"));
        final Inst word = twice.rng(STR_TYPE);
        final Inst named = this.probe(rec(uri("n"), INT_TYPE));
        final Inst wrong = MInst.instB(CALL_TID, rec(uri("n"), word));
        assertFalse(Inst.Helper.admitsArgs(named, wrong));
        assertTrue(Inst.Helper.admitsArgs(named, MInst.instB(CALL_TID, rec(uri("n"), twice))));
        assertNull(Inst.Helper.resolveArgs(wrong, named, jnt(3)));
        final GenericBinder binder = GenericBinder.single();
        assertNull(binder.apply(jnt(3), wrong, named));
        assertNull(binder.apply(jnt(3), MInst.instB(CALL_TID, lst(word)), integer));
        assertNotNull(binder.apply(jnt(3), MInst.instB(CALL_TID, lst(twice)), integer));
        assertTrue(Inst.Helper.admitsArgs(integer, MInst.instB(CALL_TID, lst(twice))));
        assertFalse(Inst.Helper.admitsArgs(text, MInst.instB(CALL_TID, lst(twice))));
        final Inst call = MInst.instB(CALL_TID, lst(MCode.code(List.of(word, twice))));
        assertTrue(Inst.Helper.admitsArgs(integer, call));
        assertFalse(Inst.Helper.admitsArgs(text, call));
        assertTrue(Inst.Helper.admitsArgs(this.probe(lst(T(CODE_TID))), call));
        assertTrue(Inst.Helper.admitsArgs(text, call.tid(CALL_TID.addQ(BLOCK)).asInst()));
        assertTrue(Inst.Helper.admitsArgs(text, MInst.instB(CALL_TID, lst(twice.<Inst>rng(T(f("A")))))));
        assertFalse(Inst.Helper.admitsArgs(integer, MInst.instB(CALL_TID, lst(twice.<Inst>rng(T(f("/m/int{2}")))))));
        assertTrue(Inst.Helper.admitsArgs(integer, MInst.instB(CALL_TID, lst(twice.<Inst>rng(T(INT_TID.maybe()))))));
    }

    @Test
    void theArgumentBracketUsesTheDomainBinding() {
        final Inst generic = MInst.instB(PROBE_TID.dom(f("A")).rng(f("A")), lst(T(f("A"))));
        final Inst bound = Inst.Helper.bindGenerics(jnt(1), generic, MInst.instB(CALL_TID, lst(jnt(2))));
        assertEquals(List.of(INT_TID), bound.tid().args());
        assertEquals(INT_TID, bound.tid().dom());
        assertEquals(INT_TID, bound.tid().rng());
        assertEquals(List.of(f("A")), generic.tid().args());
    }

    @Test
    void nestedMultiplicationSuppliesAnInteger() {
        checkCodeParseApply(LOG, "3.plus(mult(2))", "9");
    }

    @Test
    void theLawMatcherReadsTheDeclaredArgumentContract() {
        // magmadic is the binary carrier law: inst[A]?dom=A&rng=A
        final Inst intArgument = this.probe(lst(INT_TYPE));
        assertTrue(intArgument.tid().hasArgs());
        assertTrue(AlgebraTool.matches(Law.magmadic, intArgument));
        // the same dom/rng, a declared argument of another base form: the contract does not have the law's structure
        final Inst uriArgument = this.probe(lst(URI_TYPE));
        assertTrue(uriArgument.tid().hasArgs());
        assertFalse(AlgebraTool.matches(Law.magmadic, uriArgument));
        // with no declaration the argument VALUE is the only contract, and an int value still matches
        final Inst valueArgument = this.probe(lst(jnt(5))).tid(this.probeTid()).as();
        assertFalse(valueArgument.tid().hasArgs());
        assertTrue(AlgebraTool.matches(Law.magmadic, valueArgument));
    }

    @Test
    void theDeclaredContractWinsOverTheArgumentValues() {
        // the tid is written by hand here, so the argument VALUES cannot re-key it: what the law reads is the claim
        final Inst inst = this.probe(lst(URI_TYPE, URI_TYPE)).tid(this.probeTid().args(INT_TYPE.vid())).as();
        assertTrue(inst.tid().hasArgs());
        assertEquals(List.of(INT_TYPE.vid()), inst.tid().args());
        assertEquals(2, inst.args().count());
        // one declared int argument is the contract, so the binary carrier law matches despite two uri values
        assertTrue(AlgebraTool.matches(Law.magmadic, inst));
    }

    @Test
    void aDeclaredContractLeavesAMintedInstItsArgumentValues() {
        final Inst inst = this.probe(lst(STR_TYPE));
        // the declaration is an ADDITION to the tid: the inst still carries the argument Poly it was minted with
        assertEquals(1, inst.args().count());
        assertEquals(STR_TYPE, inst.args().lstValue().getFirst());
    }
}
