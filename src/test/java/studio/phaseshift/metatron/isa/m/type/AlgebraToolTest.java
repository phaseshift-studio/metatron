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

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.q.QCollection.DECQ;
import static studio.phaseshift.metatron.furi.q.QCollection.DECS_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.ADD_MONOID_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.RIGHT_MONOID_ACTION_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TENSOR_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.TENSOR_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.DIRECTED_GRAPH_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.DIRECTED_LABELED_GRAPH_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.BOOLEAN_GRAPH_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.mInstSet.CONV_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.HMULT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.GRAPH_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.GRAPH_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.ID_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.JOIN_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.LATTICE_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.LTE_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.LATTICE_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.BOUNDED_LATTICE_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MEET_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MINUS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MONOID_ACTION_FORM_A;
import static studio.phaseshift.metatron.isa.m.mInstSet.MONOID_ACTION_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MONOID_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MUL_MONOID_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.MULT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.NEG_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.PLUS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MERGE_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.POLYNOMIAL_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.POLYNOMIAL_THEORY_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.SPLIT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mTypes.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.eq_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.gte_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.id_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.is_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.lt_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.mod_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongFunction;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.parser.mFluent;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

/**
 * THE CLAIMED-LAW ORACLE — a claimed law is an argument, never a store read: {@link AlgebraTool} tests it against
 * known-good probe operands and answers {@code holds}, {@code failed}, {@code unchecked} (a role the law needs is not
 * declared) or {@code uncheckable} (no runnable test). The cases below are the faces of that report: a true claim, a
 * false one, an over-claim, a claim with no equation behind it, and one instruction analyzed on its own.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class AlgebraToolTest extends AbstractMetatronTest {

    // each test's own machine is named apart, so no test pushes a machine an earlier test of the class used
    private static final AtomicLong MACHINES = new AtomicLong();

    /**
     * EVERY TEST RUNS IN A MACHINE OF ITS OWN (Marko, 2026-11-11: push, run, pop). The tool writes its probes to
     * {@code a} and {@code b} in the current machine, and the methods of a class share its root, where those names
     * would be every later test's too.
     */
    @BeforeEach
    protected void pushOwnMachine() {
        Machine.current().push(f("~::algebra_tool_" + MACHINES.incrementAndGet() + "::"));
    }

    @AfterEach
    protected void popOwnMachine() {
        Machine.current().pop();
    }

    @Test
    void theOperationReportReadsTheInstancesOwnBooleanRule() {
        final fURI namespace = f("/m/algebratool");
        final fURI theory = namespace.extend("sampled_monoid");
        final Obj predicate = ObjmtronSerializer.parse("*$a.lt(*$a)");
        TypeBuilder.build().tid(MONOID_THEORY_TID).vid(theory)
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), T(ALL), uri(RULE).maybe(),
                                  rec(uri(Law.monoidic.name()), lst(predicate)))).create();
        final Rec instance = rec(mutableMap(uri(OP), auto_from_(PLUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                            uri(ID), jnt(0)), theory, null);
        final fURI id = namespace.extend("sampled_int");
        final Type type = TypeBuilder.build().tid(INT_TID).vid(id).law(rec(uri(ADD_MONOID_FORM), instance)).create();
        PendingWrites.drainUnder(namespace);
        final Obj a = jnt(2).tid(id), b = jnt(3).tid(id);
        AlgebraTool.registerSample(id, a, b);
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(type, instB(PLUS_INST_TID, lst()), List.of(Law.monoidic));
        assertFalse(AlgebraTool.verify(instance, List.of(type), List.of(List.of(a, b))));
        assertEquals(List.of("monoidic"), laws(report.failed()), () -> report.toRec().toString());
        assertEquals(List.of(bool(false), bool(true)), report.failed().lstValue().getFirst().asRec().atDirect(uri(GOT)).lstValue());
    }

    /**
     * A POLYNOMIAL IS JUDGED BY ITS OWN RULES (Marko, 2026-12-18: "add a polynomial handler to AlgebraTool"): its laws,
     * injective and orthogonal, are about its expand and factor, which no operation role names, so the tool runs the
     * rules polynomial_theory states over the samples. A factor that gathers nothing (split again) answers a stream where
     * one polynomial is due, over a sample of two monomials, so both laws, each read through factor, fail
     */
    @Test
    void aPolynomialIsJudgedByItsOwnRules() {
        final fURI namespace = f("/m/algebratool");
        for (final boolean gathers : List.of(true, false)) {
            final fURI id = namespace.extend(gathers ? "factored_uri" : "unfactored_uri");
            final Call split = auto_from_(SPLIT_INST_TID.dom(URI_TID).rng(URI_TID.maybeSome())).tryToInst();
            final Rec instance = rec(mutableMap(
                    uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                    uri(MUL), auto_from_(MULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                    uri(ZERO), Uri.ZERO,
                    uri(ONE), uri(),
                    uri(EXPAND), split,
                    uri(FACTOR), gathers ? auto_from_(MERGE_INST_TID.dom(URI_TID.maybeSome()).rng(URI_TID)).tryToInst() : split),
                    POLYNOMIAL_THEORY_TID, null);
            final Type type = TypeBuilder.build().tid(URI_TID).vid(id).law(rec(uri(POLYNOMIAL_FORM), instance)).create();
            PendingWrites.drainUnder(namespace);
            AlgebraTool.registerSample(id, uri(f("x/{a,b}")).tid(id), uri(f("c/d")).tid(id));
            final AlgebraTool.Report report = AlgebraTool.analyzeType(type, List.of(Law.injective, Law.orthogonal));
            assertEquals(gathers ? List.of("injective", "orthogonal") : List.of(), laws(report.holds()),
                         () -> report.toRec().toString());
            assertEquals(gathers ? List.of() : List.of("injective", "orthogonal"), laws(report.failed()),
                         () -> report.toRec().toString());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"{0}23", "23{0}", "{0}23{0}"})
    public void testBareZeroCoefficients(final String source) {
        assertEquals(List.of(), Machine.evaluate(source).stream().toList(), source);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*rel?decq.>>theory/lattice.verify(carrier=>[rel{**}::T],sample=>[[(a=>b),{-1}(b=>c),{a=>b,b=>c}]]) % true",
            "*rel?decq.>>theory/lattice.verify(carrier=>[rel{**}::T],sample=>[[(a=>{b,c}),(a=>{2}b),{a=>b,a=>c}]]) % true"
    })
    void verifyRelLattice(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*$a.dom().eq('${_}') % true",
            "*$a.{2}eq(*$a) % false"
    })
    void verifyGraphRule(final String motif, final String expected) {
        final fURI theory = f("/m/algebratool/graph_rule");
        // every row declares the theory with its own rule, and the typer refuses a redefinition by default: clear the
        // name first, or a later row is verified against the first row's rule
        Machine.write(theory, noobj());
        TypeBuilder.build().tid(THEORY_TID).vid(theory)
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(RULE).maybe(),
                                  rec(uri(Law.idempotent.name()), lst(ObjmtronSerializer.<Obj>parse(motif))))).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final Rec bounds = TheoryHelper.instance(REL_TYPE, LATTICE_FORM);
        Machine.write(f("graph_rule"), rec(mutableMap(uri(OP), bounds.at(uri(MEET))), theory, null));
        AbstractMetatronTest.checkCodeParseApply(LOG, "*graph_rule.verify(carrier=>[rel{**}::T],sample=>[[('a'=>b)]])", expected);
    }

    @Test
    void readSignedGraphSlot() {
        final Obj arrow = rel(uri("a"), uri("b")).p(-1);
        Machine.write(f("signed_arrow"), arrow);
        AbstractMetatronTest.checkCodeParseApply(LOG, "from?rel{**}<=(signed_arrow)", "{-1}(a=>b)");
    }

    /**
     * A READ STARTS ITS OWN CHAIN (2026-12-18): a read that writes its range compiles as an argument as it does as a
     * program, against nothing, so verify's signed slot reads (AlgebraTool's qualifyReads) reach the contracts that take
     * their lhs whole, rel's equality and sum and rec's sum, with the value they read. Compiled against the lhs's open
     * count, the argument was noobj, and x.eq(x) was false.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "from?rel{**}<=(signed_arrow).eq(from?rel{**}<=(signed_arrow))     % true",
            "from?rel{**}<=(signed_arrow).{2}eq(from?rel{**}<=(signed_arrow))  % false",
            "from?rel{**}<=(an_arrow).plus(from?rel{**}<=(an_arrow))           % {2}(a=>b)",
            "from?rec{**}<=(a_rec).plus(from?rec{**}<=(a_rec))                 % [a=>{2}1]",
    })
    void aTypedReadIsAnArgumentAsItIsAProgram(final String code, final String expected) {
        Machine.write(f("signed_arrow"), rel(uri("a"), uri("b")).p(-1));
        Machine.write(f("an_arrow"), rel(uri("a"), uri("b")));
        Machine.write(f("a_rec"), rec(uri("a"), jnt(1)));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void relationAdditionHoldsTheMagmaLawOverBags() {
        final Type carrier = T(REL_TID.maybeSome());
        final Obj arrow = rel(uri("a"), jnt(1)), converse = rel(jnt(1), uri("a"));
        final Rec instance = ObjmtronSerializer.parse("magma_theory::[op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>]").asRec();
        assertTrue(AlgebraTool.verify(instance, List.of(carrier), List.of(List.of(arrow, converse))), carrier::toString);
        AlgebraTool.registerSample(carrier.vid(), arrow, converse);
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(carrier, instB(PLUS_INST_TID, lst()), List.of(Law.magmadic));
        assertEquals(List.of("magmadic"), laws(report.holds()), () -> report.toRec().toString());
    }

    @Test
    void verifyUsesTheSamplePoolOfEachSort() {
        final fURI theory = f("/m/algebratool/two_sorts");
        TypeBuilder.build().tid(THEORY_TID).vid(theory)
                .isaPredicate(rec(uri("sort").maybe().asUri(), lst(lst(uri("A"), uri("a")), lst(uri("S"), uri("s"))),
                                  uri(RULE).maybe(), rec(uri(Law.magmadic.name()), lst(
                            ObjmtronSerializer.parse("*$a.test(*$A)"), ObjmtronSerializer.parse("*$s.test(*$S)"),
                            ObjmtronSerializer.parse("*$s.neq('bad')"))))).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final fURI refinement = f("/m/algebratool/refined_two_sorts");
        TypeBuilder.build().tid(theory).vid(refinement)
                .isaPredicate(rec(uri(RULE).maybe().asUri(), rec(uri(Law.magmadic.name()),
                        lst(ObjmtronSerializer.<Obj>parse("*$s.neq('child')"))))).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final Rec instance = rec().tid(refinement).asRec();
        Machine.write(f("sorted_instance"), instance);
        assertEquals(bool(false), ObjmtronSerializer.eval("*sorted_instance.verify(carrier=>[int::T,str::T],sample=>[[1],['child']])"));
        assertEquals(bool(true), ObjmtronSerializer.eval("*sorted_instance.verify(carrier=>[int::T,str::T],sample=>[[1,2],['ok']])"));
        assertEquals(bool(false), ObjmtronSerializer.eval("*sorted_instance.verify(carrier=>[int::T,str::T],sample=>[[1],['ok','bad']])"));
        final List<Type> carriers = List.of(INT_TYPE, STR_TYPE);
        assertTrue(AlgebraTool.verify(instance, carriers, List.of(List.of(jnt(1)), List.of(str("ok")))));
        assertFalse(AlgebraTool.verify(instance, carriers, List.of(List.of(jnt(1)), List.of(str("ok"), str("bad")))));
        assertThrows(MTronException.class, () -> AlgebraTool.verify(instance, carriers, List.of(List.of(jnt(1)), List.of(jnt(2)))));
    }

    @Test
    void monoidInheritsClosureFromMagma() {
        final Rec monoid = TheoryHelper.instance(INT_TYPE, ADD_MONOID_FORM);
        assertFalse(TheoryHelper.stated(MONOID_THEORY_TID, RULE).asRec().has(Law.magmadic.name()));
        final Type belowThree = TypeBuilder.build().tid(INT_TID).predicate(is_(lt_(jnt(3))).tryToInst()).create();
        assertTrue(AlgebraTool.verify(monoid, List.of(belowThree), List.of(List.of(jnt(0), jnt(1)))));
        assertFalse(AlgebraTool.verify(monoid, List.of(belowThree), List.of(List.of(jnt(0), jnt(2)))));
    }

    @Test
    void aRightIdentityAloneFailsTheStoredUnitLaw() {
        final fURI id = f("/m/algebratool/right_identity");
        final Rec minus = rec(mutableMap(uri(OP), auto_from_(MINUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                         uri(ID), jnt(0)), MONOID_THEORY_TID, null);
        final Type carrier = TypeBuilder.build().tid(INT_TID).vid(id)
                .law(rec(uri("add_monoid"), minus)).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        AlgebraTool.registerSample(id, jnt(2).tid(id), jnt(3).tid(id));
        Machine.write(f("a"), str("caller"));
        Machine.write(f("$a"), str("framed caller"));
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(carrier, instB(MINUS_INST_TID, lst()), List.of(Law.unit));
        assertEquals(str("caller"), Machine.read(f("a")));
        assertEquals(str("framed caller"), Machine.read(f("$a")));
        assertEquals(List.of("unit"), laws(report.failed()), () -> report.toRec().toString());
        final List<Obj> got = report.failed().lstValue().getFirst().asRec().atDirect(uri(GOT)).lstValue();
        assertEquals(-2L, got.getFirst().intValue().longValue());
        assertEquals(2L, got.getLast().intValue().longValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
        "poset_theory::[leq=>!*</m/inst/lte?rng=/m/bool&dom=/m/int>,geq=>!*</m/inst/gte?rng=/m/bool&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2,3]]) % true",
        "poset_theory::[order=>id(),leq=>!*</m/inst/gte?rng=/m/bool&dom=/m/int>,geq=>!*</m/inst/lte?rng=/m/bool&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2]]) % false",
        "poset_theory::[geq=>!*</m/inst/gte?rng=/m/bool&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2]]) % true",
        "poset_theory::[leq=>!*</m/inst/lt?rng=/m/bool&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2]]) % false",
        "poset_theory::[leq=>!*</m/inst/lte?rng=/m/bool&dom=/m/int>,geq=>!*</m/inst/lte?rng=/m/bool&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2]]) % false",
        "poset_theory::[,].verify(carrier=>[int::T],sample=>[[1,2]]) % <ERROR>",
        "commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0].verify(carrier=>[int::T[is(lte(1))]],sample=>[[0,1]]) % false",
        "commutative_group_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0,inv=>!*</m/inst/neg?rng=/m/int&dom=/m/int>].verify(carrier=>[int::T],sample=>[[-2,0,3]]) % true",
        "commutative_group_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0,inv=>!*</m/inst/zero?rng=/m/int&dom=/m/int>].verify(carrier=>[int::T],sample=>[[2]]) % false",
        "semilattice_theory::[op=>!*</m/inst/plus?rng=/m/bool&dom=/m/bool>].verify(carrier=>[bool::T],sample=>[[false,true]]) % true",
        "semilattice_theory::[op=>!*</m/inst/plus?rng=/m/bool&dom=/m/bool>,id=>true].verify(carrier=>[bool::T],sample=>[[false,true]]) % false",
        "action_theory::[action=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,zero=>0,one=>1,scalar_add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,monoid=>mul_monoid].verify(carrier=>[int::T,int::T],sample=>[[1,2],[0,2,3]]) % true",
        // Concatenation distinguishes the order of the two scalars: (x·a)·b = x·(ab), and ab differs from ba.
        "right_monoid_action_theory::[action=>!*</m/inst/plus?rng=/m/str&dom=/m/str>,monoid=>add_monoid].verify(carrier=>[str::T,str::T],sample=>[['x'],['a','b']]) % true",
        // With only zero in the scalar pool, multiplication composes but the identity fails: 2·0 differs from 2.
        "right_monoid_action_theory::[action=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,monoid=>add_monoid].verify(carrier=>[int::T,int::T],sample=>[[2],[0]]) % false",
        // Forward skips count copies. Signed skips still fix the stream at zero, but skipping 1 then -1 loses data.
        "*/m/inst/skip?decq.>>theory/right_monoid_action.verify(carrier=>[int{*}::T,nat::T],sample=>[[{int{4}::1,2}],[0,1,3,5]]) % true",
        "*/m/inst/skip?decq.>>theory/right_monoid_action.verify(carrier=>[int{*}::T,int::T],sample=>[[{1,2,3,4}],[-1,0,1]]) % false",
        // A valid form must name a monoid on the scalar carrier. Strings only declare add_monoid.
        "right_monoid_action_theory::[action=>!*</m/inst/plus?rng=/m/str&dom=/m/str>,monoid=>mul_monoid].verify(carrier=>[str::T,str::T],sample=>[['x'],['a','b']]) % <ERROR>",
        "*uri?decq.>>theory/monoid_action_a.verify(carrier=>[uri::T,int::T],sample=>[[<a/b>,<c/d>],[0,1]]) % true",
        // uri is a ring: its sum is a group, <a/b/c> - <a/b/c> being the hole, and so is its shuffle ring
        "*uri?decq.>>theory/ring_a.verify(carrier=>[uri::T],sample=>[[</a/b>,</c/d>]]) % true",
        "*uri?decq.>>theory/shuffle_ring.verify(carrier=>[uri::T],sample=>[[</a/b>,</c/d>]]) % true",
        // and its product distributes over a sum of relative uris at two machines, each term's machine stacked with the
        // other side's as a single term's is (::+:::a times ::m:::+ is ::+::m:::a/+)
        "*uri?decq.>>theory/ring_a.verify(carrier=>[uri::T],sample=>[[<::+:::a>,<::m:::+>]]) % true",
        // and the product stays a monoid over sums whose terms stand at machines: its unit and associativity hold over
        // every assignment of the pool, ({/x,y}·::m::)·w and {/x,y}·(::m::·w) both {::m::/x/w,::m:::y/w}
        "*uri?decq.>>theory/mul_monoid.verify(carrier=>[uri::T],sample=>[[<{/x,y}>,<::m::>,<w>]]) % true",
        "*bool?decq.>>theory/boolean.verify(carrier=>[bool::T],sample=>[[false,true]]) % true",
        "*int?decq.>>theory/ring.verify(carrier=>[int::T],sample=>[[-2,0,3]]) % true",
        "rig_theory::[add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,mul=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,zero=>0,one=>1].verify(carrier=>[nat::T],sample=>[[0,1,2]]) % true",
        "rig_theory::[add=>!*</m/inst/plus?rng=/m/bool&dom=/m/bool>,mul=>!*</m/inst/plus?rng=/m/bool&dom=/m/bool>,zero=>false,one=>false].verify(carrier=>[bool::T],sample=>[[false,true]]) % false",
        "*rec?decq.>>theory/tensor.verify(carrier=>[rec::T],sample=>[[[a=>b],[b=>c]]]) % true",
        "*rel?decq.>>theory/shuffle_monoid.verify(carrier=>[rel{**}::T],sample=>[[(a=>b),(c=>d)]]) % true",
        // rel's shuffle_ring: the shuffle associates, has its one and absorbs the zero, and PLUS takes a shuffle's bag of
        // traversals whole since 2026-12-18, adding its argument once. The row stays false on its additive identity: the
        // probe's zero is computed at run time (*a.zero()), an empty stream no instruction is applied to, as rel's own
        // algebra registration waits on
        "*rel?decq.>>theory/shuffle_ring.verify(carrier=>[rel{**}::T],sample=>[[(a=>b),(c=>d)]]) % false",
        "*real?decq.>>theory/field.verify(carrier=>[real::T[is(gte(1.0))]],sample=>[[2.0]]) % false",
        "*real?decq.>>theory/field.verify(carrier=>[real::T],sample=>[[0.0,0.5,4.0]]) % true",
        "field_theory::[add=>!*</m/inst/plus?rng=/m/real&dom=/m/real>,mul=>!*</m/inst/mult?rng=/m/real&dom=/m/real>,zero=>0.0,one=>1.0,inv=>!*</m/inst/neg?rng=/m/real&dom=/m/real>].verify(carrier=>[real::T],sample=>[[2.0]]) % false",
        "magma_theory::[op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>].verify(carrier=>[rel{*}::T],sample=>[[(a=>b),(c=>d)]]) % true",
        "magma_theory::[op=>!*</m/inst/mult?rng=/m/rel&dom=/m/rel>].verify(carrier=>[rel{*}::T],sample=>[[(a=>b),(c=>d)]]) % true",
        "magma_theory::[op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>].verify(carrier=>[rel::T],sample=>[[(a=>b),(c=>d)]]) % false",
        "magma_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2]]) % true",
        "magma_theory::[op=>!*</m/inst/minus?rng=/m/int&dom=/m/int>].verify(carrier=>[nat::T],sample=>[[1,2]]) % false",
        // a pool of one scalar type runs each motif compiled once: the first assignments hold and a later one fails,
        // so code that kept a sample would hold, as the pool with one sample retyped (compiled every run) does not
        "magma_theory::[op=>!*</m/inst/minus?rng=/m/int&dom=/m/int>].verify(carrier=>[nat::T],sample=>[[2,1,3]]) % false",
        "magma_theory::[op=>!*</m/inst/minus?rng=/m/int&dom=/m/int>].verify(carrier=>[nat::T],sample=>[[2,nat::1,3]]) % false",
        "magma_theory::[op=>!*</m/inst/minus?rng=/m/int&dom=/m/int>].verify(carrier=>[nat::T],sample=>[[3,2,1]]) % false",
        "commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0].verify(carrier=>[int::T],sample=>[[-3,0,4,9]]) % true",
        "*rec?decq.>>theory/mul_monoid.verify(carrier=>[rec::T],sample=>[[[a=>b],[b=>d]]]) % true",
        "*int?decq.>>theory/mul_monoid.verify(carrier=>[int::T],sample=>[[2,3]]) % true",
        "*int?decq.>>theory/add_monoid.verify(carrier=>[int::T],sample=>[[2,3]]) % true",
        "*int?decq.>>theory/add_monoid.verify(carrier=>[int::T],sample=>[[*$a,3]]) % true",
        "commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0].verify(carrier=>[int::T],sample=>[[1,2]]) % true",
        "commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>1].verify(carrier=>[int::T],sample=>[[1,2]]) % false",
        "commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/str&dom=/m/str>,id=>''].verify(carrier=>[str::T],sample=>[['a','b']]) % false",
        "*int?decq.>>theory/add_monoid.verify(carrier=>[int::T],sample=>[[2,'bad']]) % <ERROR>",
        "*int?decq.>>theory/add_monoid.verify(int::T,1,2,3) % <ERROR>",
        "*int?decq.>>theory/add_monoid.verify(carrier=>[int::T],sample=>[]) % <ERROR>",
        "*int?decq.>>theory/add_monoid.verify(carrier=>[int::T],sample=>[[]]) % <ERROR>",
        "monoid_theory::[op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,id=>0].verify(carrier=>[int::T],sample=>[[0,2]]) % false"
    })
    @TestData({"import(/m/math)"})
    void verifySelectedTheory(final String expression, final String expected) {
        Machine.write(f("$a"), jnt(73));
        final Obj result = ObjmtronSerializer.eval(expression);
        assertEquals(jnt(73), Machine.read(f("$a")));
        if ("<ERROR>".equals(expected)) assertTrue(result.isFail(), result::toString);
        else assertEquals(bool(Boolean.parseBoolean(expected)), result, result::toString);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"add_monoid % true", "mul_monoid % true", "mul_monoid % false"})
    public void storedMonoidUnitRules(final String form, final boolean declaredIdentity) {
        final Rec instance = Machine.read(INT_TID.addQ(DECQ)).asRec().at(uri(THEORY)).asRec().at(uri(form));
        final Rec rules = TheoryHelper.stated(instance.tid(), RULE).asRec();
        final List<Obj> motifs = rules.atDirect(uri(Law.unit.name())).lstValue();
        assertEquals(2, motifs.size());
        final Obj sample = jnt(2);
        Machine.write(f("$a"), sample);
        Machine.write(f("$op"), instance.at(uri(OP)));
        Machine.write(f("$id"), declaredIdentity ? instance.at(uri(ID)) : jnt(0));
        for (final Obj motif : motifs) {
            assertTrue(motif.isCode(), motif::toString);
            assertEquals(bool(declaredIdentity), motif.apply(), motif::toString);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "group_theory % monoidic % plus % true % 1",
            "group_theory % monoidic % minus % false % 1",
            "group_theory % inverse % plus % true % 2",
            "group_theory % inverse % minus % false % 2",
            "commutative_group_theory % commutative % plus % true % 1",
            "commutative_group_theory % commutative % minus % false % 1",
            "commutative_monoid_theory % commutative % plus % true % 1",
            "commutative_monoid_theory % commutative % minus % false % 1"
    })
    public void storedGroupAndCommutativeMonoidRules(final String theory, final String law, final String operation,
                                                     final boolean expected, final int count) {
        final Rec rules = TheoryHelper.rules(THEORY_TID.extend(theory));
        final Rec group = TheoryHelper.instance(INT_TYPE, f("add_group"));
        Machine.write(f("$a"), jnt(2));
        Machine.write(f("$b"), jnt(3));
        Machine.write(f("$c"), jnt(5));
        Machine.write(f("$op"), operation.equals("plus") ? group.at(uri(OP)) :
                ObjmtronSerializer.parse("|minus?int<=int(int::T)").apply());
        Machine.write(f("$inv"), group.at(uri(INV)));
        Machine.write(f("$id"), group.at(uri(ID)));
        final List<Obj> motifs = rules.atDirect(uri(law)).lstValue();
        assertEquals(count, motifs.size());
        for (final Obj motif : motifs)
            assertEquals(bool(expected), motif.apply(), motif::toString);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"ring % true", "rig % true", "ring % false"})
    public void storedRingAndRigRules(final String form, final boolean declaredProduct) {
        final boolean ring = form.equals("ring");
        final Rec instance = TheoryHelper.instance(ring ? INT_TYPE : BOOL_TYPE, f(form));
        final Rec rules = TheoryHelper.rules(instance.tid());
        for (final String role : List.of(ADD, MUL, ZERO, ONE))
            Machine.write(f("$" + role), instance.at(uri(role)));
        Machine.write(f("$a"), ring ? jnt(2) : bool(false));
        Machine.write(f("$b"), ring ? jnt(3) : bool(true));
        Machine.write(f("$c"), ring ? jnt(5) : bool(true));
        if (!declaredProduct)
            Machine.write(f("$mul"), instance.at(uri(ADD)));
        // the zero absorbs the declared product on either side, int's 0·2 = 2·0 = 0, while the sum in its place leaves
        // each motif false on its own: 0+2 = 2+0 = 2
        for (final Law law : List.of(Law.unit, Law.monoidic, Law.commutative, Law.absorbing, Law.left_distributive,
                                     Law.right_distributive)) {
            final List<Obj> motifs = rules.atDirect(uri(law.name())).lstValue();
            assertEquals(law == Law.unit ? 4 : law == Law.monoidic || law == Law.absorbing ? 2 : 1, motifs.size());
            for (int i = 0; i < motifs.size(); i++) {
                final boolean expected = declaredProduct || law == Law.monoidic || law == Law.commutative || (law == Law.unit && i < 2);
                assertEquals(bool(expected), motifs.get(i).apply(), motifs.get(i)::toString);
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "lattice_theory % true", "lattice_theory % false",
            "semilattice_theory % true", "semilattice_theory % false"
    })
    public void storedLatticeRules(final String theory, final boolean declaredIdentity) {
        final Rec lattice = TheoryHelper.instance(BOOL_TYPE, LATTICE_FORM);
        final boolean twoOperations = theory.equals("lattice_theory");
        final Rec rules = TheoryHelper.stated(THEORY_TID.extend(theory), RULE).asRec();
        Machine.write(f("$b"), bool(false));
        Machine.write(f("$c"), bool(true));
        for (final String role : List.of(MEET, JOIN))
            Machine.write(f("$" + role), lattice.at(uri(role)));
        Machine.write(f("$op"), lattice.at(uri(JOIN)));
        Machine.write(f("$id"), lattice.at(uri(declaredIdentity ? BOTTOM : TOP)));
        Machine.write(f("$top"), lattice.at(uri(declaredIdentity ? TOP : BOTTOM)));
        Machine.write(f("$bottom"), lattice.at(uri(declaredIdentity ? BOTTOM : TOP)));
        for (final Law law : twoOperations ? List.of(Law.absorption)
                : List.of(Law.monoidic, Law.commutative, Law.idempotent)) {
            final List<Obj> motifs = rules.atDirect(uri(law.name())).lstValue();
            assertEquals((twoOperations ? 2 : 1) * (law == Law.unit ? 2 : 1), motifs.size());
            for (final Obj motif : motifs) {
                // A wrong boolean identity still works for one sample. Check both.
                Machine.write(f("$a"), bool(false));
                final Obj onFalse = motif.apply();
                Machine.write(f("$a"), bool(true));
                final Obj onTrue = motif.apply();
                assertTrue(onFalse.isBool() && onTrue.isBool(), motif::toString);
                assertEquals(declaredIdentity || law != Law.unit, onFalse.boolValue() && onTrue.boolValue(), motif::toString);
            }
        }
    }

    @Test
    void latticeBoundsAndAbsorption() {
        final Rec bounded = TheoryHelper.instance(BOOL_TYPE, LATTICE_FORM);
        assertEquals(BOUNDED_LATTICE_THEORY_TID, bounded.tid());
        assertEquals(LATTICE_THEORY_TID, T(BOUNDED_LATTICE_THEORY_TID).tid());
        final List<Type> carriers = List.of(BOOL_TYPE);
        final List<List<Obj>> samples = List.of(List.of(bool(false), bool(true)));
        final Map<Obj, Obj> operations = mutableMap(uri(MEET), bounded.at(uri(MEET)), uri(JOIN), bounded.at(uri(JOIN)));
        assertTrue(AlgebraTool.verify(bounded, carriers, samples));
        assertTrue(AlgebraTool.verify(rec(operations, LATTICE_THEORY_TID, null), carriers, samples));
        for (final String bound : List.of(TOP, BOTTOM)) {
            final Map<Obj, Obj> oneBound = new LinkedHashMap<>(operations);
            oneBound.put(uri(bound), bounded.at(uri(bound)));
            assertThrows(MTronException.class, () -> rec(oneBound, BOUNDED_LATTICE_THEORY_TID, null));
            assertTrue(AlgebraTool.verify(rec(oneBound, LATTICE_THEORY_TID, null), carriers, samples));
            oneBound.put(uri(bound), bounded.at(uri(TOP.equals(bound) ? BOTTOM : TOP)));
            assertFalse(AlgebraTool.verify(rec(oneBound, LATTICE_THEORY_TID, null), carriers, samples));
            final Map<Obj, Obj> wrongBound = new LinkedHashMap<>(bounded.jvm());
            wrongBound.put(uri(bound), oneBound.get(uri(bound)));
            assertFalse(AlgebraTool.verify(rec(wrongBound, BOUNDED_LATTICE_THEORY_TID, null), carriers, samples),
                    "the bounded lattice must check its " + bound + " identity");
        }
        // Both operations are semilattice operations; two copies of join violate absorption.
        operations.put(uri(MEET), bounded.at(uri(JOIN)));
        assertFalse(AlgebraTool.verify(rec(operations, LATTICE_THEORY_TID, null), carriers, samples));
    }

    @Test
    void binaryPosetKeepsItsRefinementsOwnMotif() {
        final fURI child = f("/m/algebratool/refined_poset");
        TypeBuilder.build().tid(THEORY_TID.extend("poset_theory")).vid(child)
                .isaPredicate(rec(uri(RULE).maybe().asUri(), rec(uri(Law.poset.name()),
                        lst(ObjmtronSerializer.<Obj>parse("*$a.neq(*$a)"))))).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final Rec instance = rec(mutableMap(uri(LEQ), auto_from_(LTE_INST_TID.dom(INT_TID).rng(BOOL_TID)).tryToInst()), child, null);
        assertFalse(AlgebraTool.verify(instance, List.of(INT_TYPE), List.of(List.of(jnt(1), jnt(2)))));
    }

    @Test
    void rightActionPreservesStreamOrderAtZero() {
        final fURI stream = INT_TID.maybeSome();
        final Inst reverse = instC(f("/m/algebratool/reverse").dom(stream).rng(stream), lst(INT_TYPE),
                (lhs, _) -> objs(lhs.stream().toList().reversed()));
        final Rec action = rec(mutableMap(uri(ACTION), reverse, uri(MONOID), uri(ADD_MONOID_FORM)), RIGHT_MONOID_ACTION_THEORY_TID, null);
        checkEquality(LOG, bool(false), bool(AlgebraTool.verify(action, List.of(T(stream), INT_TYPE),
                List.of(List.of(objs(jnt(1), jnt(2))), List.of(jnt(0))))), true);
    }

    @Test
    void projectionDoesNotHideAFailingLatticeOrder() {
        final fURI path = f("/m/algebratool/projected_lattice");
        final Inst minimum = instC(path.extend(MEET).dom(INT_TID).rng(INT_TID), lst(INT_TYPE),
                (x, inst) -> jnt(Math.min(x.intValue(), inst.arg(0).intValue())));
        final Rec lattice = rec(mutableMap(uri(MEET), minimum, uri(JOIN), minimum), LATTICE_THEORY_TID, null);
        final Type type = TypeBuilder.build().tid(INT_TID).vid(path)
                .law(rec(uri(LATTICE_FORM), lattice, uri("poset"), TheoryHelper.instance(INT_TYPE, f("poset")))).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        AlgebraTool.registerSample(path, jnt(1), jnt(2));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(type, List.of(Law.poset));
        assertTrue(report.failed().lstValue().stream().anyMatch(row -> uri(LATTICE_FORM).equals(row.asRec().atDirect(uri(ROLE)))),
                () -> report.toRec().toString());
    }

    @Test
    void actionVerifiesTheMonoidOnItsScalarPool() {
        final fURI scalar = f("/m/algebratool/subtractive_scalar");
        final Rec subtraction = rec(mutableMap(uri(OP), auto_from_(MINUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                uri(ID), jnt(0)), MONOID_THEORY_TID, null);
        final Type type = TypeBuilder.build().tid(INT_TID).vid(scalar)
                .law(rec(uri(ADD_MONOID_FORM), subtraction)).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final Rec action = TheoryHelper.instance(URI_TYPE, MONOID_ACTION_FORM_A);
        assertFalse(AlgebraTool.verify(action, List.of(URI_TYPE, type),
                List.of(List.of(uri("a/b")), List.of(jnt(1).tid(scalar), jnt(2).tid(scalar)))));
    }

    @Test
    void subsetsInduceAPartialOrder() {
        // Bit masks for the four subsets of a two-element set. 1 and 2 are incomparable.
        final fURI path = f("/m/algebratool/subsets");
        final Inst meet = instC(path.extend(MEET).dom(INT_TID).rng(INT_TID), lst(INT_TYPE),
                (x, inst) -> jnt(x.intValue() & inst.arg(0).intValue()));
        final Inst join = instC(path.extend(JOIN).dom(INT_TID).rng(INT_TID), lst(INT_TYPE),
                (x, inst) -> jnt(x.intValue() | inst.arg(0).intValue()));
        final Rec lattice = rec(mutableMap(uri(MEET), meet, uri(JOIN), join), LATTICE_THEORY_TID, null);
        assertTrue(AlgebraTool.verify(lattice, List.of(INT_TYPE), List.of(List.of(jnt(0), jnt(1), jnt(2), jnt(3)))));
    }

    @Test
    public void storedBooleanRulesHoldOnEveryInput() {
        final Rec instance = TheoryHelper.instance(BOOL_TYPE, f("boolean"));
        final Rec rules = TheoryHelper.stated(instance.tid(), RULE).asRec();
        for (final String role : List.of(AND, OR, NOT, ZERO, ONE))
            Machine.write(f("$" + role), instance.at(uri(role)));
        final Rec magmas = TheoryHelper.stated(instance.tid(), THEORY).asRec();
        for (final String role : List.of(AND, OR)) {
            final Rec binding = magmas.at(uri(role + "_magma"));
            assertEquals(uri(THEORY_TID.extend("magma_theory")), binding.at(uri(TYPE)));
            assertEquals(uri(role), binding.at(uri(ROLE)).asRec().at(uri(OP)));
        }
        assertEquals(4, rules.jvm().size());
        assertTrue(AlgebraTool.verify(instance, List.of(BOOL_TYPE), List.of(List.of(bool(false), bool(true)))));
        for (int bits = 0; bits < 8; bits++) {
            Machine.write(f("$a"), bool((bits & 4) != 0));
            Machine.write(f("$b"), bool((bits & 2) != 0));
            Machine.write(f("$c"), bool((bits & 1) != 0));
            for (final Obj law : rules.jvm().values())
                for (final Obj motif : law.lstValue())
                    assertEquals(bool(true), motif.apply(), motif::toString);
        }
        Machine.write(f("$zero"), instance.at(uri(ONE)));
        final Obj meetComplement = rules.atDirect(uri(Law.complement.name())).lstValue().getFirst();
        assertEquals(bool(false), meetComplement.apply(), meetComplement::toString);
    }

    /**
     * The traversal converse is an involution that reverses a product, {@code (a·b)ᵀ = bᵀ·aᵀ}: rec's tensor satisfies both
     * rules tensor_theory states, and neg, an involution standing in for the converse, reverses no product.
     */
    @Test
    public void storedTensorRulesHoldOnTraversals() {
        final Rec instance = TheoryHelper.instance(REC_TYPE, TENSOR_FORM);
        final Rec rules = TheoryHelper.stated(TENSOR_THEORY_TID, RULE).asRec();
        assertEquals(2, rules.jvm().size());
        Machine.write(f("$mul"), instance.at(uri(MUL)));
        Machine.write(f("$converse"), instance.at(uri(CONVERSE)));
        Machine.write(f("$a"), rec(uri("a"), uri("b")));
        Machine.write(f("$b"), rec(uri("b"), uri("c")));
        for (final Obj law : rules.jvm().values())
            for (final Obj motif : law.lstValue())
                assertEquals(bool(true), motif.apply(), motif::toString);
        Machine.write(f("$converse"), instB(NEG_INST_TID.dom(REC_TID).rng(REC_TID), lst()));
        Machine.write(f("$b"), rec(uri("b"), uri("a")));
        final Obj reversal = rules.atDirect(uri(Law.anti_distributive.name())).lstValue().getFirst();
        assertEquals(bool(false), reversal.apply(), reversal::toString);
    }

    /**
     * A TRUE CLAIM — int declares a ring (an add_group and a mul_monoid), so its declared monoidicity,
     * commutativity and (multiplicative) distributivity all hold.
     */
    @Test
    public void intDeclaresTheLawsItClaims() {
        final AlgebraTool.Report report =
                AlgebraTool.analyzeType(INT_TYPE, List.of(Law.monoidic, Law.commutative, Law.right_distributive));
        assertTrue(report.ok(), "int's declared ring holds the claims, got " + report.toRec());
        assertFalse(report.holds().lstValue().isEmpty(), "int's ring must hold something, got " + report.toRec());
        assertTrue(report.failed().lstValue().isEmpty(), "no claim fails on int, got " + report.toRec());
        assertTrue(report.unchecked().lstValue().isEmpty(), "no claim is unchecked on int, got " + report.toRec());
        assertTrue(
                laws(report.holds()).contains(Law.right_distributive.name()),
                "int's multiplication distributes over addition, got " + report.toRec());
        // the rec is the report's interface to mtron: every documented key is there
        for (final Obj key : List.<Obj>of(
                uri(TYPE), uri(INST), uri(CLAIMED), uri(HOLDS), uri(FAILED), uri(UNCHECKED), uri(UNCHECKABLE), uri(OK)))
            assertFalse(
                    report.toRec().asRec().atDirect(key).isNoObj(),
                    "the report carries " + key + ", got " + report.toRec());
    }

    /**
     * A DELIBERATELY FALSE CLAIM — str concatenation is a monoid, not a commutative one: {@code "abc"·"xyz"} is
     * {@code "abcxyz"} while {@code "xyz"·"abc"} is {@code "xyzabc"}. The failure names the law and records what was
     * actually computed.
     */
    @Test
    public void strConcatenationIsNotCommutative() {
        final AlgebraTool.Report report = AlgebraTool.analyzeType(STR_TYPE, List.of(Law.commutative));
        assertFalse(report.ok(), "str concat is not commutative, got " + report.toRec());
        assertTrue(
                laws(report.failed()).contains(Law.commutative.name()),
                "the failure names commutative, got " + report.toRec());
        final Obj failure = report.failed().lstValue().getFirst();
        final Lst got = failure.asRec().atDirect(uri(GOT)).asLst();
        assertEquals(2, got.lstValue().size(), "a failure records BOTH computed sides, got " + failure);
        assertNotEquals(got.lstValue().get(0), got.lstValue().get(1), "a failure's two sides differ, got " + failure);
        assertFalse(
                failure.asRec()
                        .atDirect(uri(LHS))
                        .strValue()
                        .equals(failure.asRec().atDirect(uri(RHS)).strValue()),
                "a failure's two sides differ, got " + failure);
    }

    /**
     * AN OVER-CLAIM — str's algebra declares a concatenation monoid and no inverse, so an {@code inverse} claim is
     * not false, it is unsupported: the missing {@code inv} role is named in {@code unchecked}.
     */
    @Test
    public void inverseOnStrIsUnchecked() {
        final AlgebraTool.Report report = AlgebraTool.analyzeType(STR_TYPE, List.of(Law.inverse));
        assertFalse(report.ok(), "str declares no inverse, so the inverse law cannot be verified, got " + report.toRec());
        assertTrue(
                laws(report.unchecked()).contains(Law.inverse.name()),
                "the unchecked claim names inverse, got " + report.toRec());
        assertTrue(report.failed().lstValue().isEmpty(), "an unchecked claim is not a failure, got " + report.toRec());
        final Obj entry = report.unchecked().lstValue().getFirst();
        assertTrue(
                entry.asRec().has(uri(ROLE))
                        && entry.asRec().atDirect(uri(ROLE)).uriValue().name().equals("inv"),
                "the unchecked claim names the missing role, got " + entry);
    }

    /**
     * AN UNCHECKABLE CLAIM — {@code pure} is a declared effect, not an equation, so it carries no runnable test: it is
     * reported with a reason and is NOT a failure, so the report stays {@code ok}.
     */
    @Test
    public void pureIsUncheckableNotAFailure() {
        final AlgebraTool.Report report = AlgebraTool.analyzeType(STR_TYPE, List.of(Law.pure));
        assertTrue(report.ok(), "an uncheckable claim is not a failure, got " + report.toRec());
        assertTrue(
                laws(report.uncheckable()).contains(Law.pure.name()),
                "the uncheckable claim names pure, got " + report.toRec());
        assertTrue(
                report.failed().lstValue().isEmpty(), "an uncheckable claim is not a failure, got " + report.toRec());
        final Obj entry = report.uncheckable().lstValue().getFirst();
        assertFalse(
                entry.asRec().atDirect(uri(REASON)).strValue().isBlank(),
                "an uncheckable law records a one-line reason, got " + entry);
    }

    /**
     * A POSET CLAIM IS JUDGED OVER THE DECLARED ORDER (Marko, 2026-12-02) — an order is the type's, not an operation's,
     * so the poset handler runs once: int's own comparisons are held to the order int declares ({@code id()}), and every
     * equation it runs holds (reflexive, irreflexive, antisymmetric, the two converses, and faithful to the declared
     * projection). A type that declares no order makes the claim an over-claim, named in {@code unchecked}.
     */
    @Test
    public void aPosetClaimIsJudgedOverTheDeclaredOrder() {
        final AlgebraTool.Report report = AlgebraTool.analyzeType(INT_TYPE, List.of(Law.poset));
        assertTrue(report.ok(), "int's comparisons are its declared order's, got " + report.toRec());
        assertEquals(
                8,
                report.holds().lstValue().size(),
                "each of the eight equations the poset handler runs holds on int, got " + report.toRec());
        assertTrue(
                laws(report.holds()).stream().allMatch(Law.poset.name()::equals),
                "every verdict is the poset's, got " + report.toRec());
        AlgebraTool.registerSample(URI_TID, uri(f("/a/b")), uri(f("/a/c")));
        final AlgebraTool.Report lattice = AlgebraTool.analyzeType(URI_TYPE, List.of(Law.poset));
        assertTrue(lattice.ok(), () -> lattice.toRec().toString());
        assertTrue(laws(lattice.holds()).contains(Law.poset.name()), () -> lattice.toRec().toString());
        final AlgebraTool.Report undeclared = AlgebraTool.analyzeType(BYTES_TYPE, List.of(Law.poset));
        assertFalse(
                undeclared.ok(), "bytes declares no order, so a poset claim is an over-claim, got " + undeclared.toRec());
        assertTrue(
                laws(undeclared.unchecked()).contains(Law.poset.name()),
                "the unchecked claim names poset, got " + undeclared.toRec());
        assertTrue(
                undeclared.failed().lstValue().isEmpty(), "an over-claim is not a failure, got " + undeclared.toRec());
    }

    /**
     * AN UNFAITHFUL ORDER FAILS — refinements whose declared orders their own comparisons do not keep. An int refinement
     * that declares the reversal {@code neg()} is still compared by int's own {@code lt}, so the faithful equation
     * fails, and only it: registered with two values of itself (its address set in their tid, which {@code neg()}
     * keeps, so the order must be read once), and registered with none, probed with int's own elements, which its
     * nominal test admits (the path the typer's verify takes). The algebra tester refuses such a declaration, naming it.
     */
    @Test
    public void anUnfaithfulOrderFails() {
        final fURI namespace = f("/m/algebratool");
        final fURI reversed = namespace.extend("reversed");
        final fURI unregistered = namespace.extend("unregistered");
        final Type reversedType = TypeBuilder.build()
                .tid(INT_TID)
                .vid(reversed)
                .poset(instB(NEG_INST_TID, lst()))
                .create();
        final Type unregisteredType = TypeBuilder.build()
                .tid(INT_TID)
                .vid(unregistered)
                .poset(instB(NEG_INST_TID, lst()))
                .create();
        PendingWrites.drainUnder(namespace);
        AlgebraTool.registerSample(reversed, jnt(23).tid(reversed), jnt(12).tid(reversed));
        for (final Type type : List.of(reversedType, unregisteredType)) {
            final AlgebraTool.Report unfaithful = AlgebraTool.analyzeType(type, List.of(Law.poset));
            assertEquals(
                    List.of("*a.lt(*b) = true"),
                    equations(unfaithful.failed()),
                    "int's own lt keeps int's order, not the declared reversal, got " + unfaithful.toRec());
            assertEquals(
                    7,
                    unfaithful.holds().lstValue().size(),
                    "the rest of the poset holds on int's own comparisons, got " + unfaithful.toRec());
        }
        final AssertionError refused = assertThrows(
                AssertionError.class,
                () -> new AlgebraTester()
                        .register(reversedType, jnt(23).tid(reversed), jnt(12).tid(reversed))
                        .verify());
        assertTrue(
                refused.getMessage().contains(reversedType.namedType())
                        && refused.getMessage().contains("*a.lt(*b)"),
                "the tester names the type and the equation it fails, got " + refused.getMessage());
    }

    /**
     * URI IS A POSET UNDER ITS ORDER OF SPECIFICITY (Marko, 2026-12-24: "now that we have a sound compareTo for fURI, can
     * you add an order to uri's ?decq"): uri::T declares its order as itself, so the comparator hands it a fURI, whose
     * compareTo is a total order (it answered less in both directions before), and the poset holds whole: antisymmetry,
     * both converses and every element at most itself.
     */
    @Test
    public void uriIsAPosetUnderItsOrderOfSpecificity() {
        AlgebraTool.registerSample(URI_TID, uri(f("/a/+")), uri(f("/a/#")));
        try {
            final AlgebraTool.Report ordered = AlgebraTool.analyzeType(URI_TYPE, List.of(Law.poset));
            assertEquals(List.of(), equations(ordered.failed()), () -> "fURI.compareTo is a total order, got " + ordered.toRec());
            assertEquals(
                    8,
                    ordered.holds().lstValue().stream().filter(verdict -> ORDER.equals(verdict.asRec().atDirect(uri(ROLE)).toString())).count(),
                    "the declared order's eight equations hold beside the lattice's own, got " + ordered.toRec());
        } finally {
            // the fork's other uri tests read uri's registered pair: give back the default
            AlgebraTool.registerSample(URI_TID, uri(f("/a/b")), uri(f("/c/d")));
        }
    }

    /**
     * A DECLARED ORDER MUST BE JUDGED (2026-12-24): an uncheckable verdict leaves a report ok, so the tester names a type
     * that declares an order and holds other laws, but none of whose order equations held, and passes one whose order
     * held. int declares its order, id().
     */
    @Test
    public void aDeclaredOrderThatWasNeverJudgedFailsTheTester() {
        final Algebra instances = TheoryHelper.instances(INT_TYPE);
        final Rec monoidic = rec(uri(LAW), uri(Law.monoidic.name()), uri(ROLE), uri(OP));
        final Rec ordered = rec(uri(LAW), uri(Law.poset.name()), uri(ROLE), uri(ORDER));
        final Rec unprobed = rec(uri(LAW), uri(Law.poset.name()), uri(ROLE), uri(ORDER), uri(REASON), str("no probe"));
        final AlgebraTool.Report unjudged = new AlgebraTool.Report(INT_TID, noobj(), lst(), lst(monoidic), lst(), lst(), lst(unprobed), true);
        assertTrue(AlgebraTester.judgesNoOrder(instances, List.of(Law.monoidic, Law.poset), unjudged),
                   () -> "an order none of whose equations was judged is named, got " + unjudged.toRec());
        final AlgebraTool.Report judged = new AlgebraTool.Report(INT_TID, noobj(), lst(), lst(monoidic, ordered), lst(), lst(), lst(), true);
        assertFalse(AlgebraTester.judgesNoOrder(instances, List.of(Law.monoidic, Law.poset), judged),
                    () -> "an order whose equations held passes, got " + judged.toRec());
        assertFalse(AlgebraTester.judgesNoOrder(instances, List.of(Law.monoidic), unjudged),
                    () -> "an order whose poset was not claimed is not asked of, got " + unjudged.toRec());
    }

    /**
     * A ROLE THAT POINTS AT NOTHING FAILS THE TESTER (2026-12-09) — an int refinement whose add_monoid binds int's plus
     * and whose mul_monoid binds an operation no instruction registers. The tool binds no operation for that pointer,
     * so the monoid laws hold on plus alone and the analysis passes: only the tester's role check names the role, as it
     * named element::T's {@code proj}.
     */
    @Test
    public void aRoleThatPointsAtNothingFailsTheTester() {
        final fURI stray = f("/m/algebratool/stray");
        final fURI nonesuch = M_ISA_INST_TID.extend("nonesuch").dom(INT_TID).rng(INT_TID);
        final Type strayType = TypeBuilder.build()
                .tid(INT_TID)
                .vid(stray)
                .law(rec(
                        uri(ADD_MONOID_FORM), rec(mutableMap(
                                uri(OP), auto_from_(PLUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                uri(ID), jnt(0)), MONOID_THEORY_TID, null),
                        uri(MUL_MONOID_FORM), rec(mutableMap(
                                uri(OP), auto_from_(nonesuch).tryToInst(),
                                uri(ID), jnt(1)), MONOID_THEORY_TID, null)))
                .create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final AssertionError refused = assertThrows(
                AssertionError.class,
                () -> new AlgebraTester()
                        .register(strayType, jnt(23).tid(stray), jnt(12).tid(stray))
                        .verify());
        assertTrue(
                refused.getMessage().contains(strayType.namedType() + ".mul_monoid.op => " + nonesuch + " points at nothing"),
                "the tester names the role and where it points, got " + refused.getMessage());
        assertFalse(
                refused.getMessage().contains("fails its declared algebra"),
                "the tool binds no operation for the role, so its claims hold on plus, got " + refused.getMessage());
    }

    /**
     * AN INSTRUCTION'S OWN LAWS ARE JUDGED WHERE THEY ARE DECLARED (2026-12-03) — idempotence, like commutativity, is
     * about the operation that declares it. No str instruction declares it, so the claim is str's alone and its
     * concatenation fails it. rec's meet and join declare it and hold it, while plus, mult and shuffle, which declare none,
     * are not its subject. Its Hadamard product (2026-12-24) declares none either, as its points multiply ({2}·{2} is
     * {4}), and holds it on rec's samples, whose entries are at point one: a verdict verified but undeclared, which the
     * tool keeps and warns of. A lattice declared with no bottom leaves its join, which declares a unit, an identity it
     * never names: the over-claim stays unchecked, and the meet, which declares none, is uncheckable.
     */
    @Test
    public void anInstructionsOwnLawIsJudgedWhereItIsDeclared() {
        final AlgebraTool.Report str = AlgebraTool.analyzeType(STR_TYPE, List.of(Law.idempotent));
        assertFalse(
                str.ok(),
                "no str instruction declares idempotence, so concatenation is judged and fails, got " + str.toRec());
        assertTrue(
                laws(str.failed()).contains(Law.idempotent.name()), "the failure names idempotent, got " + str.toRec());
        final AlgebraTool.Report rec = AlgebraTool.analyzeType(REC_TYPE, List.of(Law.idempotent));
        assertTrue(rec.ok(), "rec's meet and join hold the idempotence they declare, got " + rec.toRec());
        assertEquals(
                List.of("*a.join(*a) = *a", "*a.meet(*a) = *a", "*a.hmult(*a) = *a"),
                equations(rec.holds()),
                "meet and join each hold it, and hmult on point-one samples, got " + rec.toRec());
        assertEquals(
                3,
                rec.uncheckable().lstValue().stream()
                        .filter(result -> uri(OP).equals(result.asRec().atDirect(uri(ROLE))))
                        .filter(result -> result.asRec()
                                .at(uri(REASON))
                                .equals(str("the instruction declares no idempotent law")))
                        .count(),
                "plus, mult and shuffle declare no idempotence, got " + rec.toRec());
        final fURI bottomless = f("/m/algebratool/bottomless");
        final Type bottomlessType = TypeBuilder.build()
                .tid(REC_TID)
                .vid(bottomless)
                .law(rec(
                        uri(LATTICE_FORM),
                        rec(
                                mutableMap(
                                        uri(MEET),
                                                auto_from_(MEET_INST_TID
                                                                .dom(REC_TID)
                                                                .rng(REC_TID))
                                                        .tryToInst(),
                                        uri(JOIN),
                                                auto_from_(JOIN_INST_TID
                                                                .dom(REC_TID)
                                                                .rng(REC_TID))
                                                        .tryToInst()),
                                LATTICE_THEORY_TID,
                                null)))
                .create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        AlgebraTool.registerSample(
                bottomless,
                rec(uri("a"), uri("b")).tid(bottomless),
                rec(uri("b"), uri("c")).tid(bottomless));
        final AlgebraTool.Report unit = AlgebraTool.analyzeType(bottomlessType, List.of(Law.unit));
        assertFalse(unit.ok(), "the join declares a unit its lattice never names, got " + unit.toRec());
        assertEquals(
                List.of(Law.unit.name()),
                laws(unit.unchecked()),
                "the join's unit is the over-claim, got " + unit.toRec());
        assertTrue(
                laws(unit.uncheckable()).contains(Law.unit.name()), "the meet declares no unit, got " + unit.toRec());
        assertTrue(unit.failed().lstValue().isEmpty(), "an identity never named is no failure, got " + unit.toRec());
    }

    /**
     * THE CONVERSE'S LAWS ARE THE GRAPH'S (Marko, 2026-12-04) — anti_distributive, {@code (a·b)ᵀ = bᵀ·aᵀ}, and modular,
     * the Dedekind law asked as the semijoin {@code (a·b) ∧ (a·b) = ((a ∧ (a·b)·bᵀ)·b) ∧ (a·b)}, are judged on the
     * product the graph theory declares beside its converse, never on a lattice's meet, and a role is the instruction
     * declared, a pointer or the instruction itself ({@code id_().tryToInst()}).
     * <ul>
     *   <li>rec's tensor of traversals holds anti_distributive, its products' traversals reversed: the converse is read under
     *       tensor, where rec keeps its traversals, as under graph (2026-12-09);</li>
     *   <li>bool models relations on one vertex: {@code and} is its product and its meet, {@code id} its converse,
     *       and it holds both;</li>
     *   <li>a graph whose converse is {@code id} keeps a product's order and fails anti_distributive, and with no meet
     *       declared it over-claims modular;</li>
     *   <li>rec's traversals keep their middles, so a product met back through the converse meets none of the left factor's
     *       traversals: with the traversals' meet in its relation algebra, rec fails modular. The equation is stated as written,
     *       since no carrier today holds modular with a converse that is not the identity;</li>
     *   <li>int declares no graph, so neither law is checked on it: the over-claim.</li>
     * </ul>
     */
    @Test
    public void theConversesLawsAreJudgedOnTheGraphsProduct() {
        final List<Law> claims = List.of(Law.anti_distributive, Law.modular);
        final AlgebraTool.Report rec = AlgebraTool.analyzeType(REC_TYPE, List.of(Law.anti_distributive));
        assertTrue(rec.ok(), "rec's converse reverses its products, got " + rec.toRec());
        assertEquals(
                List.of(Law.anti_distributive.name()), laws(rec.holds()), "judged once, on mult, got " + rec.toRec());
        final fURI namespace = f("/m/algebratool");
        final fURI vertex = namespace.extend("vertex");
        final Type vertexType = graph(
                vertex,
                BOOL_TID,
                MULT_INST_TID,
                id_().tryToInst(),
                auto_from_(MULT_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                bool(false),
                bool(true));
        AlgebraTool.registerSample(vertex, bool(true).tid(vertex), bool(false).tid(vertex));
        final AlgebraTool.Report one = AlgebraTool.analyzeType(vertexType, claims);
        assertTrue(one.ok(), "a one-vertex binary graph holds both, got " + one.toRec());
        assertEquals(
                List.of(Law.anti_distributive.name(), Law.modular.name()),
                laws(one.holds()),
                "both judged on and, got " + one.toRec());
        final fURI flipless = namespace.extend("flipless");
        final Type fliplessType = graph(
                flipless,
                REC_TID,
                MULT_INST_TID,
                id_().tryToInst(),
                null,
                rec(),
                rec(id_().tryToInst(), id_().tryToInst()));
        traversals(flipless);
        final AlgebraTool.Report kept = AlgebraTool.analyzeType(fliplessType, claims);
        assertEquals(
                List.of(Law.anti_distributive.name()),
                laws(kept.failed()),
                "id keeps a product's order, got " + kept.toRec());
        assertEquals(
                List.of(Law.modular.name()),
                laws(kept.unchecked()),
                "no meet is declared beside the converse, got " + kept.toRec());
        final fURI binary = namespace.extend("binary");
        final Type binaryType = graph(
                binary,
                REC_TID,
                MULT_INST_TID,
                auto_from_(CONV_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                auto_from_(MEET_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                rec(),
                rec(id_().tryToInst(), id_().tryToInst()));
        traversals(binary);
        final AlgebraTool.Report traversals = AlgebraTool.analyzeType(binaryType, claims);
        assertEquals(
                List.of(Law.anti_distributive.name()),
                laws(traversals.holds()),
                "its converse still reverses products, got " + traversals.toRec());
        assertEquals(
                List.of(Law.modular.name()),
                laws(traversals.failed()),
                "traversals keep their middles: the modular law fails, got " + traversals.toRec());
        final Rec semijoin = traversals.failed().lstValue().getFirst().asRec();
        assertEquals(
                str("*a.mult(*b).meet(*a.mult(*b))"),
                semijoin.atDirect(uri(LHS)),
                "the composite met with itself, got " + semijoin);
        assertEquals(
                str("*a.meet(*a.mult(*b).mult(*b.conv())).mult(*b).meet(*a.mult(*b))"),
                semijoin.atDirect(uri(RHS)),
                "the left factor cut to the steps the composite reaches back through b's converse, got " + semijoin);
        final AlgebraTool.Report flat = AlgebraTool.analyzeType(INT_TYPE, claims);
        assertFalse(flat.ok(), "int claims laws its algebra cannot state, got " + flat.toRec());
        assertTrue(
                flat.unchecked().lstValue().stream()
                        .allMatch(entry ->
                                entry.asRec().atDirect(uri(REASON)).equals(str("the type declares no converse"))),
                "int declares no converse, got " + flat.toRec());
        assertTrue(
                laws(flat.unchecked()).containsAll(List.of(Law.anti_distributive.name(), Law.modular.name())),
                "both unchecked, got " + flat.toRec());
    }

    /**
     * A carrier with a declared product, converse and optional meet for the converse-law checks.
     */
    private static Type graph(
            final fURI vid,
            final fURI carrier,
            final fURI product,
            final Call converse,
            final Call meet,
            final Obj zero,
            final Obj one) {
        final Map<Obj, Obj> roles = mutableMap(
                uri(ADD), auto_from_(PLUS_INST_TID.dom(carrier).rng(carrier)).tryToInst(),
                uri(MUL), auto_from_(product.dom(carrier).rng(carrier)).tryToInst(),
                uri(ZERO), zero,
                uri(ONE), one,
                uri(CONVERSE), converse);
        if (null != meet) roles.put(uri(MEET), meet);
        final Type type = TypeBuilder.build()
                .tid(carrier)
                .vid(vid)
                .law(rec(uri(TENSOR_FORM), rec(roles, TENSOR_THEORY_TID, null)))
                .create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        return type;
    }

    private static final String MODERN = "[marko=>knows=>josh,marko=>created=>lop,marko=>knows=>vadas,"
            + "josh=>created=>ripple,josh=>created=>lop,peter=>created=>ripple]";

    /**
     * A GRAPH OVER THE INTEGERS, its vertices the even integers and its edges the odd ones: an edge leaves the even
     * integer below it and enters the one above, so a vertex's out-edge is its successor and its in-edge its
     * predecessor, and its adjacent vertices are two away. A row is the offset of a vertex's adjacent vertices, the bound
     * the edges are below, if any, the edge samples, and the laws the graph fails, each theory the graph can state (every
     * one but the labeled one, which needs labels) failing those of its laws. At an offset of zero a vertex is adjacent
     * to itself, which none of its incident edges reaches (incidence), and its out-adjacent vertex is no head of its
     * out-edge (directed_incidence); with the edges below 5, the vertex 4's incident edge 5, its out-edge, is no edge, so
     * its incident and its out-edges leave their sort, though its converses and its adjacency hold over the same samples.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "2 %   % 3,5 % ",
            "0 %   % 3,5 % incidence,directed_incidence",
            "2 %   % 3   % ",
            "2 % 5 % 3   % incidence,directed_incidence"
    }, delimiter = '%')
    void graphTheoriesOverIntegers(final long offset, final Long below, final String edges, final String failing) {
        final List<String> fails = null == failing ? List.of() : Stream.of(failing.split(",")).map(String::trim).toList();
        final Map<Obj, Obj> roles = integerGraph(offset);
        final AlgebraTool.GraphSamples samples = new AlgebraTool.GraphSamples(
                integers(0, null), List.of(jnt(2), jnt(4)),
                integers(1, below), Stream.of(edges.split(",")).map(edge -> (Obj) jnt(Long.parseLong(edge.trim()))).toList(),
                null, List.of());
        final fURI graph = f("/m/algebratool/int_graph_" + offset + "_" + below + "_" + edges.replace(',', '_'));
        for (final fURI theory : List.of(GRAPH_THEORY_TID, DIRECTED_GRAPH_THEORY_TID, BOOLEAN_GRAPH_THEORY_TID)) {
            final Type type = TypeBuilder.build().tid(INT_TID).vid(graph.extend(theory.name()))
                    .law(rec(uri(GRAPH_FORM), rec(roles, theory, null))).create();
            PendingWrites.drainUnder(f("/m/algebratool"));
            final List<Law> claims = axiomsOf(theory);
            final AlgebraTool.Report report = AlgebraTool.analyzeType(type, claims, samples);
            assertEquals(claims.stream().map(Enum::name).filter(fails::contains).toList(), laws(report.failed()),
                         () -> theory + ": " + report.toRec());
        }
    }

    /** The integer graph's steps, its adjacent vertices the offset away. */
    private static Map<Obj, Obj> integerGraph(final long offset) {
        final fURI graph = f("/m/algebratool/int_graph");
        final Map<Obj, Obj> roles = new LinkedHashMap<>();
        roles.put(uri(ADJ_V), integerGraphStep(graph, ADJ_V, n -> LongStream.of(n + offset, n - offset)));
        roles.put(uri(INC_E), integerGraphStep(graph, INC_E, n -> LongStream.of(n + 1, n - 1)));
        roles.put(uri(INC_V), integerGraphStep(graph, INC_V, n -> LongStream.of(n - 1, n + 1)));
        roles.put(uri(OUT_E), integerGraphStep(graph, OUT_E, n -> LongStream.of(n + 1)));
        roles.put(uri(IN_E), integerGraphStep(graph, IN_E, n -> LongStream.of(n - 1)));
        roles.put(uri(OUT_V), integerGraphStep(graph, OUT_V, n -> LongStream.of(n - 1)));
        roles.put(uri(IN_V), integerGraphStep(graph, IN_V, n -> LongStream.of(n + 1)));
        roles.put(uri(OUT), integerGraphStep(graph, OUT, n -> LongStream.of(n + offset)));
        roles.put(uri(IN), integerGraphStep(graph, IN, n -> LongStream.of(n - offset)));
        return roles;
    }

    private static Inst integerGraphStep(final fURI graph, final String role, final LongFunction<LongStream> step) {
        return instC(graph.extend(role).dom(INT_TID).rng(INT_TID.maybeSome()), lst(),
                     input -> objs(step.apply(input.intValue()).mapToObj(n -> (Obj) jnt(n)).toList()));
    }

    /** The integers of one parity, below a bound when one is given. */
    private static Type integers(final long parity, final Long below) {
        final mFluent<?> sort = is_(mod_(jnt(2)).eq_(jnt(parity)));
        if (null != below)
            sort.is_(lt_(jnt(below)));
        return TypeBuilder.build().tid(INT_TID).predicate(sort.tryToInst()).create();
    }

    /**
     * One vertex and one loop, with an integer label so graph verification cannot depend on URI labels: the loop is the
     * vertex's out-edge and its in-edge, so it is incident twice, and the vertex is adjacent to itself twice, once each
     * way. A step called with the loop's label, 7, returns what it returns with none, and with any other label nothing.
     */
    @Test
    void labeledGraphRegistration() {
        final fURI vid = f("/m/algebratool/labeled_loop");
        final Map<Obj, Obj> roles = new LinkedHashMap<>();
        roles.put(uri(ADJ_V), loopStep(vid, ADJ_V, 0, 2));
        roles.put(uri(INC_E), loopStep(vid, INC_E, 1, 2));
        roles.put(uri(INC_V), loopStep(vid, INC_V, 0, 2));
        roles.put(uri(OUT_E), loopStep(vid, OUT_E, 1, 1));
        roles.put(uri(IN_E), loopStep(vid, IN_E, 1, 1));
        roles.put(uri(OUT_V), loopStep(vid, OUT_V, 0, 1));
        roles.put(uri(IN_V), loopStep(vid, IN_V, 0, 1));
        roles.put(uri(OUT), loopStep(vid, OUT, 0, 1));
        roles.put(uri(IN), loopStep(vid, IN, 0, 1));
        roles.put(uri(LABEL), instC(vid.extend(LABEL).dom(INT_TID).rng(INT_TID), lst(), x -> jnt(7)));
        final Type carrier = TypeBuilder.build().tid(INT_TID).vid(vid)
                .law(rec(uri(GRAPH_FORM), rec(roles, DIRECTED_LABELED_GRAPH_THEORY_TID, null))).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        final Type vertex = TypeBuilder.build().tid(INT_TID).predicate(is_(eq_(jnt(0))).tryToInst()).create();
        final Type edge = TypeBuilder.build().tid(INT_TID).predicate(is_(eq_(jnt(1))).tryToInst()).create();
        new AlgebraTester().register(carrier, new AlgebraTool.GraphSamples(vertex, List.of(jnt(0)), edge, List.of(jnt(1)),
                                                                           INT_TYPE, List.of(jnt(7), jnt(9)))).verify();
    }

    /** A step of the loop graph: its one target, as many times as the loop gives it, for no label or the label 7. */
    private static Inst loopStep(final fURI vid, final String role, final long target, final int copies) {
        return instC(vid.extend(role).dom(INT_TID).rng(INT_TID.maybeSome()), lst(T(INT_TID.maybeSome())),
                     (x, inst) -> inst.arg(0).isNoObj() || inst.arg(0).intValue() == 7
                             ? objs(Stream.generate(() -> (Obj) jnt(target)).limit(copies).toList()) : noobj());
    }

    /**
     * THE MODERN GRAPH'S STEPS, BY SORT: TinkerPop's modern graph held as tables, its vertices, its edges and its labels
     * uris of sorts of their own, an edge named by its tail, its label and its head. outE, inE, outV, inV and label are
     * read off the tables, and incE, incV, out, in and adjV are derived from them as the theories state, so a variant
     * that changes one step's results changes the steps derived from it too. A row is a variant, of the tables or of one
     * step's results at one element (ModernGraph.changed), and the laws it fails. Each law is checked once a row, where a
     * theory states it: boolean_adjacency on boolean_graph_theory, and incidence, directed_incidence and
     * labeled_incidence on directed_labeled_graph_theory, which refines the other two (catInstSetTest asserts each
     * theory's axioms), and a law it fails meets a counterexample: its rules evaluate to false, and nothing throws. Every
     * motif of every graph law fails alone in some row, as a model of the steps (outside the tree) and the review's hand
     * trace (2026-12-28) found, so deleting a motif should turn a row red; no run has deleted them one at a time. incE's
     * sort is graphTheoriesOverIntegers's.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the modern graph, and the graph with a loop at josh, hold every theory; a second knows edge from marko to
            // josh holds every theory but the boolean one
            "modern              % ",
            "loop                % ",
            "parallel            % boolean_adjacency",
            // an edge with no head has one end and no head (incV's count, inV's count); an edge with two tails has
            // three ends and two tails (incV's count, outV's count)
            "missing_head        % incidence,directed_incidence",
            "two_tails           % incidence,directed_incidence",
            // incE returns josh's loop once (incE = outE + inE); incE and adjV return it once (incE and incV are
            // converses); incV drops a head incE keeps (incV = outV + inV)
            "incE_loop_once      % incidence,directed_incidence,labeled_incidence",
            "incE_adjV_loop_once % incidence,directed_incidence,labeled_incidence",
            "incV_drops_head     % incidence,directed_incidence,labeled_incidence",
            // adjV drops a vertex (adjacency; adjV = out + in), or returns an edge (adjV's sort)
            "adjV_drops          % incidence,directed_incidence",
            "adjV_edge           % incidence,directed_incidence",
            // an edge's head or tail is an edge, the vertex steps keeping to vertices (incV's sort; inV's or outV's sort)
            "head_edge           % incidence,directed_incidence",
            "tail_edge           % incidence,directed_incidence",
            // outE returns an edge of another tail, inE of another head (outE and outV, inE and inV, are converses)
            "outE_foreign        % incidence,directed_incidence,labeled_incidence",
            "inE_foreign         % incidence,directed_incidence,labeled_incidence",
            // out or in drops a vertex its edges reach (out = outE.inV, in = inE.outV)
            "out_drops           % incidence,directed_incidence",
            "in_drops            % incidence,directed_incidence",
            // outE or inE returns a vertex (their sorts), out or in an edge (theirs)
            "outE_vertex         % incidence,directed_incidence",
            "inE_vertex          % incidence,directed_incidence",
            "out_edge            % incidence,directed_incidence",
            "in_edge             % incidence,directed_incidence",
            // an edge with no label or two (label's count), or a label of the vertex sort (label's sort)
            "no_label            % labeled_incidence",
            "two_labels          % labeled_incidence",
            "foreign_label       % labeled_incidence",
            // a step that ignores the label it is called with, the incident steps derived from it kept right
            "outE_ignores_label  % labeled_incidence",
            "inE_ignores_label   % labeled_incidence",
            "incE_ignores_label  % labeled_incidence",
            "outV_ignores_label  % labeled_incidence",
            "inV_ignores_label   % labeled_incidence",
            "incV_ignores_label  % labeled_incidence",
            "out_ignores_label   % labeled_incidence",
            "in_ignores_label    % labeled_incidence",
            "adjV_ignores_label  % labeled_incidence"
    }, delimiter = '%')
    void modernGraphLaws(final String variant, final String failing) {
        final List<String> fails = null == failing ? List.of() : Stream.of(failing.split(",")).map(String::trim).toList();
        final Rec modern = ObjmtronSerializer.eval(MODERN).asRec();
        checkCodeParseApply(LOG, MODERN + ">>marko", "{[knows=>josh],[created=>lop],[knows=>vadas]}");
        checkCodeParseApply(LOG, MODERN + ">>marko>>knows", "{josh,vadas}");
        final ModernGraph graph = ModernGraph.of(modern, variant);
        final Type vertexType = TypeBuilder.build().tid(URI_TID).vid(ModernGraph.VERTEX).create();
        final Type edgeType = TypeBuilder.build().tid(URI_TID).vid(ModernGraph.EDGE).create();
        final Type labelType = TypeBuilder.build().tid(URI_TID).vid(ModernGraph.LABELS).create();
        final AlgebraTool.GraphSamples samples = new AlgebraTool.GraphSamples(
                vertexType, graph.vertices(), edgeType, graph.edges(), labelType, List.of(ModernGraph.label("knows"), ModernGraph.label("created")));
        final fURI steps = f("/m/algebratool/modern_" + variant);
        final Map<Obj, Obj> roles = new LinkedHashMap<>();
        for (final String role : List.of(ADJ_V, INC_E, INC_V, OUT_E, IN_E, OUT_V, IN_V, OUT, IN))
            roles.put(uri(role), instC(steps.extend(role).dom(URI_TID).rng(URI_TID.maybeSome()), lst(T(URI_TID.maybeSome())),
                                       (input, inst) -> objs(graph.step(role, input, inst.args().orElse(lst()).values()
                                               .flatMap(Obj::stream).map(label -> label.uriValue().toString()).toList()))));
        roles.put(uri(LABEL), instC(steps.extend(LABEL).dom(URI_TID).rng(URI_TID.maybeSome()), lst(),
                                    input -> objs(graph.step(LABEL, input, List.of()))));
        // each law once a row, where a theory states it; the modern graph itself registers every theory whole
        final boolean unvaried = "modern".equals(variant);
        final Map<fURI, List<Law>> checks = new LinkedHashMap<>();
        if (unvaried)
            for (final fURI theory : List.of(GRAPH_THEORY_TID, DIRECTED_GRAPH_THEORY_TID, BOOLEAN_GRAPH_THEORY_TID,
                                             DIRECTED_LABELED_GRAPH_THEORY_TID))
                checks.put(theory, axiomsOf(theory));
        else {
            checks.put(BOOLEAN_GRAPH_THEORY_TID, List.of(Law.boolean_adjacency));
            checks.put(DIRECTED_LABELED_GRAPH_THEORY_TID, List.of(Law.incidence, Law.directed_incidence, Law.labeled_incidence));
        }
        assertTrue(checks.values().stream().flatMap(List::stream).map(Enum::name).toList().containsAll(fails),
                   () -> "a row names only the graph laws it checks: " + fails);
        for (final Map.Entry<fURI, List<Law>> check : checks.entrySet()) {
            final fURI theory = check.getKey();
            final List<Law> claims = check.getValue();
            final Type type = TypeBuilder.build().tid(URI_TID).vid(steps.extend(theory.name()))
                    .law(rec(uri(GRAPH_FORM), rec(roles, theory, null))).create();
            PendingWrites.drainUnder(f("/m/algebratool"));
            final AlgebraTool.Report report = AlgebraTool.analyzeType(type, claims, samples);
            final List<String> failed = claims.stream().map(Enum::name).filter(fails::contains).toList();
            assertEquals(failed, laws(report.failed()), () -> theory + ": " + report.toRec());
            assertEquals(failed.isEmpty(), report.ok(), () -> theory + ": " + report.toRec());
            assertEquals(List.of(), laws(report.uncheckable()), () -> report.toRec().toString());
            // a law it fails meets a counterexample: its rules evaluate to false, where a verify that threw is reported
            // failed with a reason and no result
            for (final Obj counterexample : report.failed().lstValue())
                assertEquals(List.of(bool(false), bool(true)), counterexample.asRec().atDirect(uri(GOT)).lstValue(),
                             counterexample::toString);
            if (!unvaried)
                continue;
            new AlgebraTester().register(type, samples).verify();
            if (theory.equals(DIRECTED_GRAPH_THEORY_TID)) {
                final Rec instance = TheoryHelper.instance(type, GRAPH_FORM);
                // the directed theory holds over its vertex and edge sorts
                checkEquality(LOG, bool(true), bool(AlgebraTool.verify(instance, List.of(vertexType, edgeType),
                                                                       List.of(samples.vertices(), samples.edges()))), true);
                assertThrows(MTronException.class, () -> AlgebraTool.verify(instance, List.of(vertexType), List.of(samples.vertices())));
                // a graph's elements are no values of its type, so a graph given no samples is checked on none
                final AlgebraTool.Report unsampled = AlgebraTool.analyzeType(type, claims);
                assertEquals(claims.stream().map(Enum::name).toList(), laws(unsampled.uncheckable()), () -> unsampled.toRec().toString());
            }
        }
    }

    /**
     * The modern graph's tables, each edge's labels, tails and heads, and the variant that changes them or one step's
     * results. Every element is a uri of its sort, and an edge's end is an edge where a variant has it.
     */
    private record ModernGraph(Map<String, List<Obj>> labels, Map<String, List<Obj>> tails, Map<String, List<Obj>> heads,
                               String variant) {

        private static final fURI VERTEX = f("/m/algebratool/modern_vertex");
        private static final fURI EDGE = f("/m/algebratool/modern_edge");
        private static final fURI LABELS = f("/m/algebratool/modern_label");
        /** the edge most variants change: marko knows josh */
        private static final String EA = "marko/knows/josh";
        /** a knows loop at josh */
        private static final String LOOP = "josh/knows/josh";
        /** an edge where a vertex belongs */
        private static final Obj AN_EDGE = edge("peter/created/ripple");

        private static ModernGraph of(final Rec modern, final String variant) {
            final ModernGraph graph = new ModernGraph(new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), variant);
            for (final Map.Entry<Obj, Obj> row : modern.jvm().entrySet()) {
                final String tail = row.getKey().uriValue().toString();
                for (final Obj labeled : row.getValue().stream().toList()) {
                    // a labeled edge is a rec of one key, [knows=>josh], and its entry is the edge
                    final Rel rel = labeled.asRec().elements().findFirst().orElseThrow();
                    final String label = rel.first().uriValue().toString();
                    graph.add(tail + "/" + label + "/" + rel.second().uriValue(), label, tail, rel.second().uriValue().toString());
                }
            }
            switch (variant) {
                case "parallel" -> graph.add("second_knows", "knows", "marko", "josh");
                case "loop", "incE_loop_once", "incE_adjV_loop_once" -> graph.add(LOOP, "knows", "josh", "josh");
                case "missing_head" -> graph.heads.put(EA, List.of());
                case "two_tails" -> graph.tails.put(EA, List.of(vertex("marko"), vertex("peter")));
                case "head_edge" -> graph.heads.put(EA, List.of(AN_EDGE));
                case "tail_edge" -> graph.tails.put(EA, List.of(AN_EDGE));
                case "no_label" -> graph.labels.put(EA, List.of());
                case "two_labels" -> graph.labels.put(EA, List.of(label("knows"), label("created")));
                case "foreign_label" -> graph.labels.put(EA, List.of(vertex("likes")));
                default -> {
                }
            }
            return graph;
        }

        private static Obj vertex(final String name) {
            return uri(name).tid(VERTEX);
        }

        private static Obj edge(final String name) {
            return uri(name).tid(EDGE);
        }

        private static Obj label(final String name) {
            return uri(name).tid(LABELS);
        }

        private void add(final String edge, final String label, final String tail, final String head) {
            this.labels.put(edge, List.of(label(label)));
            this.tails.put(edge, List.of(vertex(tail)));
            this.heads.put(edge, List.of(vertex(head)));
        }

        /** every vertex an edge ends at */
        private List<Obj> vertices() {
            return Stream.concat(this.tails.values().stream(), this.heads.values().stream()).flatMap(List::stream)
                    .filter(end -> !AN_EDGE.equals(end)).distinct().toList();
        }

        private List<Obj> edges() {
            return this.labels.keySet().stream().map(ModernGraph::edge).toList();
        }

        /** Whether an edge carries one of the labels, none meaning every edge. */
        private boolean carries(final String edge, final List<String> called) {
            return called.isEmpty() || this.labels.getOrDefault(edge, List.of()).stream()
                    .anyMatch(label -> called.contains(label.uriValue().toString()));
        }

        /** The edges the vertex is an end of, in the order the edges were added, as many times as it is one. */
        private List<Obj> incident(final Map<String, List<Obj>> ends, final String vertex, final List<String> called) {
            return this.labels.keySet().stream().filter(edge -> this.carries(edge, called))
                    .flatMap(edge -> ends.get(edge).stream().filter(end -> vertex.equals(end.uriValue().toString())).map(end -> edge(edge)))
                    .toList();
        }

        /**
         * A role's step from an element, called with labels, none meaning every edge: outE, inE, outV, inV and label read
         * off the tables, the other steps derived from them as the theories state, and each changed as the variant has it.
         */
        private List<Obj> step(final String role, final Obj from, final List<String> called) {
            final String at = from.uriValue().toString();
            final List<Obj> derived = switch (role) {
                case OUT_E -> this.incident(this.tails, at, called);
                case IN_E -> this.incident(this.heads, at, called);
                case INC_E -> Stream.concat(this.step(OUT_E, from, called).stream(), this.step(IN_E, from, called).stream()).toList();
                case OUT_V -> this.carries(at, called) ? this.tails.getOrDefault(at, List.of()) : List.of();
                case IN_V -> this.carries(at, called) ? this.heads.getOrDefault(at, List.of()) : List.of();
                case INC_V -> Stream.concat(this.step(OUT_V, from, called).stream(), this.step(IN_V, from, called).stream()).toList();
                case OUT -> this.step(OUT_E, from, called).stream().flatMap(edge -> this.step(IN_V, edge, List.of()).stream()).toList();
                case IN -> this.step(IN_E, from, called).stream().flatMap(edge -> this.step(OUT_V, edge, List.of()).stream()).toList();
                case ADJ_V -> Stream.concat(this.step(OUT, from, called).stream(), this.step(IN, from, called).stream()).toList();
                case LABEL -> this.labels.getOrDefault(at, List.of());
                default -> throw MTronException.of("%s is no step of the modern graph", role);
            };
            return this.changed(role, from, called, derived);
        }

        /**
         * The variant's change to one step's results at one element, each case its variant, its step and its element; the
         * steps derived from the step follow it. A step that ignores its labels ignores them at the element whose results
         * they narrow (marko's out-steps, josh's in-steps, the end steps of marko knows josh), and the incident step
         * derived from it is kept right, so the step is the one wrong.
         */
        private List<Obj> changed(final String role, final Obj from, final List<String> called, final List<Obj> derived) {
            final String at = from.uriValue().toString();
            if (this.variant.endsWith("_ignores_label")) {
                final String ignoring = this.variant.substring(0, this.variant.indexOf("_ignores_label"));
                final String element = switch (ignoring) {
                    case IN_E, IN -> "josh";
                    case OUT_V, IN_V, INC_V -> EA;
                    default -> "marko";
                };
                if (called.isEmpty() || !element.equals(at))
                    return derived;
                if (ignoring.equals(role))
                    return this.step(role, from, List.of());
                final boolean incident = INC_E.equals(role) && List.of(OUT_E, IN_E).contains(ignoring)
                        || INC_V.equals(role) && List.of(OUT_V, IN_V).contains(ignoring);
                return incident ? new ModernGraph(this.labels, this.tails, this.heads, "modern").step(role, from, called) : derived;
            }
            if (!called.isEmpty())
                return derived;
            return switch (this.variant + " " + role + " " + at) {
                case "incE_loop_once incE josh", "incE_adjV_loop_once incE josh" -> less(derived, edge(LOOP));
                case "incE_adjV_loop_once adjV josh" -> less(derived, vertex("josh"));
                case "incV_drops_head incV " + EA, "adjV_drops adjV marko", "out_drops out marko" -> less(derived, vertex("josh"));
                case "in_drops in josh" -> less(derived, vertex("marko"));
                case "head_edge out marko", "tail_edge in josh" -> less(derived, AN_EDGE);
                case "adjV_edge adjV marko", "out_edge out marko", "in_edge in josh" -> more(derived, AN_EDGE);
                case "outE_foreign outE josh", "inE_foreign inE marko" -> more(derived, edge(EA));
                case "outE_vertex outE marko" -> more(derived, vertex("lop"));
                case "inE_vertex inE josh" -> more(derived, vertex("marko"));
                default -> derived;
            };
        }

        private static List<Obj> less(final List<Obj> results, final Obj result) {
            final List<Obj> fewer = new ArrayList<>(results);
            fewer.remove(result);
            return fewer;
        }

        private static List<Obj> more(final List<Obj> results, final Obj result) {
            return Stream.concat(results.stream(), Stream.of(result)).toList();
        }
    }

    /**
     * rec's sample, one of its ends its own key, so its products hold traversals.
     */
    private static void traversals(final fURI vid) {
        AlgebraTool.registerSample(
                vid,
                rec(uri("a"), jnt(1), uri("b"), jnt(2), jnt(1), uri("a")).tid(vid),
                rec(jnt(1), uri("a"), jnt(2), uri("c")).tid(vid));
    }

    /**
     * AN OPERATION THAT LEAVES THE TYPE FAILS ITS CLAIM (Marko, 2026-12-02) — a structural type is enforced at run time,
     * so int's neg on a value of {@code int[?>=0]} answers a fail ({@code -23} is no such value), the side of the
     * equation that ran it is that fail, and an add_group declared with neg as its inverse fails its inverse law, never
     * uncheckable. The law is plus's: neg is the inverse it reads, set aside, and that neg undoes itself is its own
     * involution.
     */
    @Test
    public void anOperationThatLeavesTheTypeFailsItsClaim() {
        final fURI namespace = f("/m/algebratool");
        final fURI natural = namespace.extend("natural");
        final Type naturalType = TypeBuilder.build()
                .tid(INT_TID)
                .vid(natural)
                .predicate(is_(gte_(jnt(0))).tryToInst())
                .add(instB(PLUS_INST_TID.dom(INT_TID).rng(INT_TID), lst()))
                .zero(jnt(0))
                .inv(instB(NEG_INST_TID.dom(INT_TID).rng(INT_TID), lst()))
                .create();
        PendingWrites.drainUnder(namespace);
        AlgebraTool.registerSample(natural, jnt(23).tid(natural), jnt(12).tid(natural));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(naturalType, List.of(Law.inverse));
        assertFalse(
                report.ok(),
                "neg leaves int[?>=0], so the declared group is no algebra of the type, got " + report.toRec());
        assertTrue(
                report.failed().lstValue().stream()
                        .anyMatch(entry -> entry.asRec()
                                .atDirect(uri(GOT))
                                .asLst()
                                .lstValue()
                                .getFirst()
                                .toString()
                                .contains("-23 is not a")),
                "the failing side is the fail neg answered, naming the value that left the type, got "
                        + report.toRec());
        // the inverse law is the group operation's: only neg, a unary inverse its structure refuses, is set aside
        checkEquality(
                LOG,
                lst(str(INV + ": the law is about inst?rng=A&dom=A&args=[A]")),
                lst(report.uncheckable().lstValue().stream()
                            .map(entry -> (Obj) str(entry.asRec().atDirect(uri(ROLE)).uriValue().name() + ": "
                                    + entry.asRec().atDirect(uri(REASON)).strValue()))),
                true);
    }

    /**
     * THE AUDIT SAYS WHERE A TYPE'S ALGEBRA COMES FROM (Marko, 2026-12-02: a tool for users and for creating types): its
     * own declaration; an ancestor's read exactly, with no predicate between; an ancestor's read across a predicate,
     * where the type's operations can leave it; or nothing on its whole path. A user asks it through the typer, as
     * {@code ~::compiler/process/typer/audit(T)}.
     */
    @Test
    public void theAuditSaysWhereATypesAlgebraComesFrom() {
        final fURI namespace = f("/m/algebratool");
        final fURI ordered = namespace.extend("ordered");
        final fURI grams = namespace.extend("grams");
        final fURI age = namespace.extend("age");
        final fURI elder = namespace.extend("elder");
        final fURI anything = namespace.extend("anything");
        TypeBuilder.build()
                .tid(INT_TID)
                .vid(ordered)
                .poset(instB(ID_INST_TID, lst()))
                .create();
        TypeBuilder.build().tid(REAL_TID).vid(grams).create();
        TypeBuilder.build()
                .tid(INT_TID)
                .vid(age)
                .predicate(is_(lt_(jnt(120))).tryToInst())
                .create();
        TypeBuilder.build().tid(age).vid(elder).create();
        TypeBuilder.build().tid(ALL).vid(anything).create();
        PendingWrites.drainUnder(namespace);
        final Rec own = AlgebraTool.audit(T(ordered));
        assertEquals(
                ordered,
                own.atDirect(uri(OBJ)).asType().vid().basePath(),
                "a type that declares answers with its own, got " + own);
        assertEquals(bool(false), own.atDirect(uri(STRUCTURAL)), "its own declaration is its own claim, got " + own);
        assertEquals(bool(true), own.atDirect(uri(ORDER)), "and it declared an order, got " + own);
        final Rec exact = AlgebraTool.audit(T(grams));
        assertEquals(
                REAL_TID,
                exact.atDirect(uri(OBJ)).asType().vid().basePath(),
                "a nominal refinement reads real's declaration, got " + exact);
        assertEquals(
                bool(false),
                exact.atDirect(uri(STRUCTURAL)),
                "with no predicate between, real's laws hold as they are, got " + exact);
        assertEquals(bool(true), exact.atDirect(uri(ORDER)), "and it sorts as real does, got " + exact);
        final Rec across = AlgebraTool.audit(T(age));
        assertEquals(
                INT_TID,
                across.atDirect(uri(OBJ)).asType().vid().basePath(),
                "an age reads int's declaration, got " + across);
        assertEquals(
                bool(true),
                across.atDirect(uri(STRUCTURAL)),
                "across its own predicate: its operations can leave it, got " + across);
        final Rec above = AlgebraTool.audit(T(elder));
        assertEquals(
                INT_TID,
                above.atDirect(uri(OBJ)).asType().vid().basePath(),
                "an elder reads int's declaration through age, got " + above);
        assertEquals(
                bool(true),
                above.atDirect(uri(STRUCTURAL)),
                "across age's predicate, though it carries none of its own, got " + above);
        // an unnamed refinement is named by its tid (int::T[?>=0] is an int), so it reads int's declaration as int
        // does.
        // It is structural all the same: its own predicate stands between it and that declaration, though both carry
        // the name int, so a traversal that stops at the declarer's name stops at once and misses it
        final Type positive = TypeBuilder.build()
                .tid(INT_TID)
                .predicate(is_(gte_(jnt(0))).tryToInst())
                .create();
        assertEquals(INT_TID, positive.vid().basePath(), "an unnamed refinement is named by its tid");
        assertEquals(
                TheoryHelper.instances(T(INT_TID)).jvm().keySet(),
                TheoryHelper.instances(positive).jvm().keySet(),
                "so it models int's algebra");
        final Rec unnamed = AlgebraTool.audit(positive);
        assertEquals(
                INT_TID,
                unnamed.atDirect(uri(OBJ)).asType().vid().basePath(),
                "its audit names int's declaration, got " + unnamed);
        assertEquals(bool(true), unnamed.atDirect(uri(STRUCTURAL)), "across its own predicate, got " + unnamed);
        final Rec none = AlgebraTool.audit(T(anything));
        assertTrue(none.atDirect(uri(OBJ)).isNoObj(), "a type refining the root reads no declaration, got " + none);
        assertTrue(none.atDirect(uri(THEORY)).asLst().lstValue().isEmpty(), "so it names no instances, got " + none);
        assertEquals(bool(false), none.atDirect(uri(ORDER)), "so it cannot be compared, got " + none);
        final Obj asked =
                ObjmtronSerializer.parse("~::compiler/process/typer/audit(int::T)").apply();
        assertEquals(
                INT_TID,
                asked.asRec().atDirect(uri(OBJ)).asType().vid().basePath(),
                "the typer answers the same report, got " + asked);
    }

    /**
     * A ONE-OFF TYPE READS ITS PARENT'S ALGEBRA (Marko, 2026-12-02): a type bound by a relative name has no stable
     * address (the frame's stack answers its name with the binding), so unless its frame declared one for it, it reads its
     * nearest addressed ancestor's declaration: it sorts by that order, and its audit names that declaration.
     */
    @Test
    public void aOneOffTypeReadsItsParentsAlgebra() {
        ObjmtronSerializer.parse("real::T@grams").apply();
        checkCodeParseApply(LOG, "{grams::61.5,grams::57.25}.order()", "[grams::57.25,grams::61.5]");
        // ... and an addressed type refining it reads through it: its own ?decq traversal steps past the one-off as
        // QCollection.declaration does (a ?decq read of the one-off itself answers its binding)
        final fURI kilo = f("/m/algebratool/kilo");
        TypeBuilder.build().tid(f("grams")).vid(kilo).create();
        PendingWrites.drainUnder(f("/m/algebratool"));
        checkCodeParseApply(LOG, "~::compiler/process/typer/audit(/m/algebratool/kilo::T)>>obj.vid()", "/m/real");
        final Obj audited =
                ObjmtronSerializer.parse("~::compiler/process/typer/audit(grams::T)").apply();
        assertEquals(
                REAL_TID,
                audited.asRec().atDirect(uri(OBJ)).asType().vid().basePath(),
                "a one-off type's audit names its parent's declaration, got " + audited);
        assertEquals(
                bool(false), audited.asRec().atDirect(uri(STRUCTURAL)), "with no predicate between, got " + audited);
    }

    /**
     * ONE INSTRUCTION AT A TIME — {@code analyzeTypeInst} checks the claims against exactly one operation of the
     * type, so the same law can be asked of the additive and the multiplicative side separately. int's {@code plus}
     * is a commutative monoid; str's concatenation is a monoid but not a commutative one.
     */
    @Test
    public void oneInstructionAtATime() {
        final AlgebraTool.Report intPlus = AlgebraTool.analyzeTypeInst(
                INT_TYPE, instB(PLUS_INST_TID, lst()), List.of(Law.monoidic, Law.commutative));
        assertTrue(intPlus.ok(), "int's plus is a commutative monoid, got " + intPlus.toRec());
        assertEquals(2, intPlus.holds().lstValue().size(), "both claims hold on plus, got " + intPlus.toRec());
        assertTrue(
                intPlus.inst().isUri() && intPlus.inst().uriValue().basePath().equals(PLUS_INST_TID.basePath()),
                "the report names the instruction analyzed, got " + intPlus.toRec());

        final AlgebraTool.Report strPlus =
                AlgebraTool.analyzeTypeInst(STR_TYPE, instB(PLUS_INST_TID, lst()), List.of(Law.commutative));
        assertFalse(strPlus.ok(), "str's concat is not commutative, got " + strPlus.toRec());
        assertTrue(
                laws(strPlus.failed()).contains(Law.commutative.name()),
                "the failure names commutative, got " + strPlus.toRec());
    }

    /**
     * THE NUMERIC PIN — a law's report carries the OBJs each side evaluated to, one per side, so the verdict can be
     * read instead of trusted. int's addition commutes as {@code 23+12 = 12+23 = 35}, and the pair says exactly that;
     * a {@code str} on either side would fail the assertion. Then the same claim over a probe that is NOT an int (the
     * {@code verify(plus?int<=int, …) "got"=>'12'} bug) is REFUSED as {@code uncheckable} with the carrier mismatch
     * named, because two sides agreeing over a str operand are no evidence about int's addition.
     */
    @Test
    public void intPlusReportsBothSidesAndRefusesAStrProbe() {
        final AlgebraTool.Report report =
                AlgebraTool.analyzeTypeInst(INT_TYPE, instB(PLUS_INST_TID, lst()), List.of(Law.commutative));
        assertTrue(report.ok(), "int's plus commutes, got " + report.toRec());
        assertTrue(
                laws(report.holds()).contains(Law.commutative.name()),
                "commutative holds on plus, got " + report.toRec());
        final Lst got =
                report.holds().lstValue().getFirst().asRec().atDirect(uri(GOT)).asLst();
        assertEquals(2, got.lstValue().size(), "the report records BOTH evaluated sides, got " + report.toRec());
        assertEquals(jnt(35), got.lstValue().get(0), "23.plus(12) is 35, got " + report.toRec());
        assertEquals(jnt(35), got.lstValue().get(1), "12.plus(23) is 35, got " + report.toRec());
        assertEquals(2, got.toString().split("35", -1).length - 1, "both sides render as 35, got " + report.toRec());

        // a str probe is not an int operand: the pair is refused, never compared
        final AlgebraTool.Report degenerate;
        AlgebraTool.registerSample(INT_TID, str("23"), null);
        try {
            degenerate = AlgebraTool.analyzeTypeInst(INT_TYPE, instB(PLUS_INST_TID, lst()), List.of(Law.commutative));
        } finally {
            AlgebraTool.registerSample(
                    INT_TID, jnt(23),
                    null); // int's real sample (as IntTest registers it), restored for any test order
        }
        assertTrue(degenerate.ok(), "a degenerate probe is uncheckable, not a failure, got " + degenerate.toRec());
        assertTrue(
                degenerate.holds().lstValue().isEmpty(),
                "a str operand cannot make plus commute, got " + degenerate.toRec());
        assertTrue(
                laws(degenerate.uncheckable()).contains(Law.commutative.name()),
                "the degenerate claim is uncheckable, got " + degenerate.toRec());
        assertEquals(
                "the probe is not a value of the carrier",
                degenerate
                        .uncheckable()
                        .lstValue()
                        .getFirst()
                        .asRec()
                        .atDirect(uri(REASON))
                        .strValue(),
                "the refusal names the carrier mismatch, got " + degenerate.toRec());
    }

    /**
     * ABSORPTION IS A PROPERTY OF THE OPERATION, NOT A BROKEN PROBE — bool's {@code or} absorbs its probe
     * ({@code true ∨ false = true}), and the claim is still TRUE. A precondition that refuses a law whenever
     * {@code a·b = a} (the retired {@code "the operand does not reach the operation"} reason) turned this holding
     * claim into {@code uncheckable}; this test is the assertion that the rule stays gone, so the claim is JUDGED with both
     * evaluated sides rendering {@code true}.
     */
    @Test
    public void boolOrAbsorbsItsProbeAndStillCommutes() {
        final AlgebraTool.Report report =
                AlgebraTool.analyzeTypeInst(BOOL_TYPE, instB(PLUS_INST_TID, lst()), List.of(Law.commutative));
        assertTrue(report.ok(), "bool's or commutes, got " + report.toRec());
        assertTrue(
                report.uncheckable().lstValue().isEmpty(),
                "an absorbing probe is not a degenerate one, so nothing is refused, got " + report.toRec());
        assertTrue(
                laws(report.holds()).contains(Law.commutative.name()),
                "commutative holds on or, got " + report.toRec());
        final Lst got = got(report, Law.commutative);
        assertEquals(2, got.lstValue().size(), "the report records BOTH evaluated sides, got " + report.toRec());
        assertEquals(
                List.of(bool(true), bool(true)),
                got.lstValue(),
                "true∨false and false∨true are both true, got " + report.toRec());
        assertEquals(
                2, got.toString().split("true", -1).length - 1, "both sides render as true, got " + report.toRec());
    }

    /**
     * THE SAME GUARD ON THE OTHER BOOLEAN OPERATION — bool's {@code and} is commutative and absorbing on
     * {@code false}: it collapses {@code true ∧ false} to its absorbing element exactly as {@code or} collapses to
     * {@code true}, which is why a rule keyed on "the product equals an operand" must judge both operations instead
     * of refusing them. Both claims are judged, both sides rendering {@code false}.
     */
    @Test
    public void boolAndIsCommutativeAndAbsorbingOnFalse() {
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(
                BOOL_TYPE, instB(MULT_INST_TID, lst()), List.of(Law.commutative, Law.absorbing));
        assertTrue(report.ok(), "bool's and commutes and false absorbs it, got " + report.toRec());
        assertTrue(
                report.uncheckable().lstValue().isEmpty(),
                "an absorbing probe is not a degenerate one, so nothing is refused, got " + report.toRec());
        assertEquals(2, report.holds().lstValue().size(), "both claims hold on and, got " + report.toRec());
        assertTrue(
                laws(report.holds()).containsAll(List.of(Law.commutative.name(), Law.absorbing.name())),
                "the holds name commutative and absorbing, got " + report.toRec());
        final Lst commutative = got(report, Law.commutative);
        assertEquals(
                List.of(bool(false), bool(false)),
                commutative.lstValue(),
                "true∧false and false∧true are both false, got " + report.toRec());
        assertEquals(
                2,
                commutative.toString().split("false", -1).length - 1,
                "both sides render as false, got " + report.toRec());
        final Lst absorbing = got(report, Law.absorbing);
        assertEquals(
                List.of(bool(false), bool(false)),
                absorbing.lstValue(),
                "true∧false is the absorbing false, got " + report.toRec());
    }

    /**
     * A RIG'S PRODUCT DECLARES THE ZERO IT ABSORBS (2026-12-14): rig_theory states {@code absorbing},
     * {@code 0·a = a·0 = 0}, and each rig carrier's product declares it, so the claim analysis attributes the law to the
     * product, never the sum. uri's mult and shuffle absorb the hole, and lst's mult the lst of a hole: each declares the
     * law, and its claim holds, both sides the zero.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "uri % mult    % [monoidic,absorbing,pure]",
            "uri % shuffle % [monoidic,commutative,absorbing,pure]",
            "lst % mult    % [monoidic,absorbing,pure]"})
    void aRigsProductDeclaresTheZeroItAbsorbs(final String carrier, final String product, final String laws) {
        final boolean path = "uri".equals(carrier);
        final Type type = path ? URI_TYPE : LST_TYPE;
        if (path)
            AlgebraTool.registerSample(URI_TID, uri(f("/a/b")), uri(f("/c/d")));
        else
            AlgebraTool.registerSample(LST_TID, lst(jnt(1), jnt(2), jnt(3)), lst(jnt(4), jnt(5), jnt(6)));
        final Inst inst = instB(M_ISA_INST_TID.extend(product), lst());
        checkEquality(
                LOG,
                ObjmtronSerializer.parse(laws),
                lst(Law.Helper.declared(inst.tid(), type).atDirect(uri(LAW)).lstValue().stream()
                            .map(law -> (Obj) uri(law.uriValue().name()))),
                true);
        final Obj zero = path ? Uri.ZERO : lst(noobj());
        checkEquality(
                LOG,
                lst(zero, zero),
                got(AlgebraTool.analyzeTypeInst(type, inst, List.of(Law.absorbing)), Law.absorbing),
                true);
    }

    /**
     * URI'S MASKS ACT ON ITS DATA (Marko, 2026-12-10: action_theory). {@code select?uri<=uri[lst]} is the action, judged
     * over two sorts: the carrier's two elements, and the two masks AlgebraTool holds for an action of lst on uri (Marko,
     * 2026-12-11). {@code [e,{plus(f),?(b),<>}]} replaces and then sums code, a match and a deletion;
     * {@code [g,{*}_]} replaces and keeps the rest with a run. Every law of the theory holds over them, on {@code /a/b}
     * and on the route form UriTest registers too, {@code //0//1/a/b}, whose hops ride along. No side of a law is
     * a fail, nor the zero but absorbing's, as either would hold of itself. {@code (x·s)·t = x·(st)} composes the masks
     * slot by slot to {@code [g,{plus(f),?(b),<>}]}, and both of its sides are the row's terms summed. The negative
     * controls: the sum is no action and absorbs nothing, and neither claim fails on it, as the select declares both and
     * the sum neither.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/a/b         % /g/b,/g/b,/g/f,/g",
            "//0//1/a/b   % //0//1/g/b,//0//1/g/b,//0//1/g/f,//0//1/g",
    }, delimiter = '%')
    public void uriSelectIsAnActionOfMasks(final String carrier, final String terms) {
        AlgebraTool.registerSample(URI_TID, uri(f(carrier)), uri(f("/c/d")));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(
                URI_TYPE, List.of(Law.action, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive));
        assertTrue(report.ok(), "uri's action holds its theory's laws, got " + report.toRec());
        final Lst acted = lst(report.holds().lstValue().stream()
                .filter(verdict -> ACTION.equals(verdict.asRec().atDirect(uri(ROLE)).uriValue().name())
                        && verdict.asRec().atDirect(uri(LHS)).strValue().contains(".select("))
                .toList());
        assertEquals(
                List.of(
                        "*a.select(*s).select(*t) = *a.select(*st)",
                        "*a.select(*d) = *a",
                        "*a.select(*s.plus(*t)) = *a.select(*s).plus(*a.select(*t))",
                        "*a.plus(*b).select(*s) = *a.select(*s).plus(*b.select(*s))",
                        "*z.select(*s) = *z"),
                equations(acted),
                "the action's five laws hold, each over two sorts, got " + report.toRec());
        assertTrue(
                acted.lstValue().stream()
                        .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                        .noneMatch(side -> side.stream().anyMatch(Obj::isFail)),
                "no side of the action's laws is a fail, which would hold of a fail on both, got " + report.toRec());
        assertTrue(
                acted.lstValue().stream()
                        .filter(verdict -> !Law.absorbing.name()
                                .equals(verdict.asRec().atDirect(uri(LAW)).uriValue().name()))
                        .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                        .noneMatch(side -> Uri.Helper.isHole(side.uriValue())),
                "every law but absorbing is judged over a uri that is no zero, got " + report.toRec());
        final fURI composed = Uri.Helper.sum(Stream.of(terms.split(",")).map(term -> f(term.trim())));
        assertEquals(
                List.of(composed, composed),
                acted.lstValue().getFirst().asRec().atDirect(uri(GOT)).lstValue().stream().map(Obj::uriValue).toList(),
                "(" + carrier + "·[e,{plus(f),?(b),<>}])·[g,{*}_] and " + carrier + "·[g,{plus(f),?(b),<>}] are both "
                        + composed + ", got " + report.toRec());
        final List<String> refused = report.uncheckable().lstValue().stream()
                .filter(verdict -> verdict.asRec().atDirect(uri(LHS)).strValue().isEmpty()
                        && verdict.asRec().atDirect(uri(REASON)).strValue().startsWith("the "))
                .map(verdict -> verdict.asRec().atDirect(uri(LAW)).uriValue().name() + ": "
                        + verdict.asRec().atDirect(uri(REASON)).strValue())
                .toList();
        assertTrue(refused.contains("action: the law is about the action, which this operation is not"),
                "the sum is no action, got " + report.toRec());
        assertTrue(refused.contains("absorbing: the instruction declares no absorbing law"),
                "the sum absorbs nothing and declares no absorption, got " + report.toRec());
    }

    /**
     * THE RING'S VERDICTS ARE AS THEY WERE (2026-12-10, 2026-12-11, 2026-12-24): with the action, the shuffle ring, the
     * rotation, the lattice and the Hadamard ring declared beside uri's ring, its group and its monoids, every claim of
     * theirs reads the sum, the product and the negation as before,
     * and the select answers only the laws an action shares with them (its unit, its distributivity on both sides). The
     * rest are no laws of it. The shuffle answers its own ({@link #uriShuffleIsASecondRingOverTheSum}), and so do the
     * meet and the join ({@link #uriMeetAndJoinAreALatticeOfPaths}), and the Hadamard product
     * ({@link #uriHmultIsASecondRingOverTheSum}).
     */
    @Test
    public void uriRingVerdictsAreUnchangedBesideItsOtherAlgebras() {
        AlgebraTool.registerSample(URI_TID, uri(f("/a/b")), uri(f("/c/d")));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(URI_TYPE, List.of(Law.monoidic, Law.unit,
                Law.commutative, Law.left_distributive, Law.right_distributive, Law.inverse, Law.involution));
        assertTrue(report.ok(), "uri's ring holds, got " + report.toRec());
        final List<String> ring = equations(report.holds()).stream()
                .filter(e -> !e.contains(".select(") && !e.contains(".shuffle(") && !e.contains(".rot(")
                        && !e.contains(".meet(") && !e.contains(".join(") && !e.contains(".deriv(") && !e.contains(".link(")
                        && !e.contains(".hmult("))
                .toList();
        assertEquals(
                List.of(
                        "*a.plus(*b).plus(*a) = *a.plus(*b.plus(*a))",
                        "*a.plus(*d) = *a",
                        "*a.plus(*a.neg()) = *d",
                        "*a.plus(*b) = *b.plus(*a)",
                        "*a.mult(*b).mult(*a) = *a.mult(*b.mult(*a))",
                        "*a.mult(*d) = *a",
                        "*a.mult(*b.plus(*a)) = *a.mult(*b).plus(*a.mult(*a))",
                        "*a.plus(*b).mult(*a) = *a.mult(*a).plus(*b.mult(*a))",
                        "*a.neg().neg() = *a"),
                ring,
                "the sum, the product and the negation answer as before, got " + report.toRec());
        assertEquals(
                List.of(
                        "*a.select(*d) = *a",
                        "*a.select(*s.plus(*t)) = *a.select(*s).plus(*a.select(*t))",
                        "*a.plus(*b).select(*s) = *a.select(*s).plus(*b.select(*s))"),
                equations(report.holds()).stream().filter(e -> e.contains(".select(")).toList(),
                "the select holds an action's unit and distributivity alone, got " + report.toRec());
    }

    /**
     * URI'S SHUFFLE IS A SECOND RING OVER ITS SUM (Marko, 2026-12-11): shuffle_ring and shuffle_commutative_monoid declare
     * it beside mult's ring, and each of its laws is judged in its own block, its distributivity over the sum its
     * shuffle_ring names. It associates, has the path ring's one, distributes on both sides and commutes, against the
     * rooted /c/d: on /a/b, on the route form UriTest registers, whose data interleaves at the route, on the
     * relative a/b, whose place is bare and takes the root, and on a variable under a machine, ::m:::a/b, which the root
     * makes rooted data. No side of its laws is a fail or the zero, either of which would hold of itself.
     */
    @ParameterizedTest
    @CsvSource(value = {"/a/b", "//0//1/a/b", "a/b", "::m:::a/b"}, delimiter = '%')
    public void uriShuffleIsASecondRingOverTheSum(final String carrier) {
        AlgebraTool.registerSample(URI_TID, uri(f(carrier)), uri(f("/c/d")));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(URI_TYPE,
                List.of(Law.monoidic, Law.unit, Law.commutative, Law.left_distributive, Law.right_distributive));
        assertTrue(report.ok(), "uri's shuffle ring holds, got " + report.toRec());
        final Lst shuffled = lst(report.holds().lstValue().stream()
                .filter(verdict -> verdict.asRec().atDirect(uri(LHS)).strValue().contains(".shuffle("))
                .toList());
        assertEquals(
                List.of(
                        "*a.shuffle(*b).shuffle(*a) = *a.shuffle(*b.shuffle(*a))",
                        "*a.shuffle(*d) = *a",
                        "*a.shuffle(*b.plus(*a)) = *a.shuffle(*b).plus(*a.shuffle(*a))",
                        "*a.plus(*b).shuffle(*a) = *a.shuffle(*a).plus(*b.shuffle(*a))",
                        "*a.shuffle(*b) = *b.shuffle(*a)"),
                equations(shuffled),
                "the shuffle's five laws hold, got " + report.toRec());
        assertTrue(
                shuffled.lstValue().stream()
                        .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                        .noneMatch(side -> side.stream().anyMatch(Obj::isFail) || Uri.Helper.isHole(side.uriValue())),
                "no side of the shuffle's laws is a fail or the zero, got " + report.toRec());
    }

    /**
     * LST'S HADAMARD PRODUCT IS A SECOND RING OVER ITS SUM (Marko, 2026-12-23): hadamard_ring and
     * hadamard_commutative_monoid declare hmult beside the word ring, and each of its laws is judged in its own block.
     * It associates, has its one, [{*}_], distributes over the sum on both sides and commutes, on two lsts that write one
     * word once and twice, [1,2,3] and [{2}1,2,3], so each product is that word, its points multiplied. No side of its
     * laws is a fail or the zero, [noobj], either of which would hold of itself. It is asked of hmult alone, so the
     * equations listed are its own; LstTest's algebra() judges every law lst declares, braced samples included.
     */
    @Test
    public void lstHmultIsASecondRingOverTheSum() {
        AlgebraTool.registerSample(LST_TID, lst(jnt(1), jnt(2), jnt(3)), ObjmtronSerializer.parse("[{2}1,2,3]"));
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(LST_TYPE, instB(HMULT_INST_TID, lst()),
                List.of(Law.monoidic, Law.unit, Law.left_distributive, Law.right_distributive, Law.commutative));
        assertTrue(report.ok(), "lst's Hadamard ring holds, got " + report.toRec());
        final Lst hmult = lst(report.holds().lstValue());
        assertEquals(
                List.of(
                        "*a.hmult(*b).hmult(*a) = *a.hmult(*b.hmult(*a))",
                        "*a.hmult(*d) = *a",
                        "*a.hmult(*b.plus(*a)) = *a.hmult(*b).plus(*a.hmult(*a))",
                        "*a.plus(*b).hmult(*a) = *a.hmult(*a).plus(*b.hmult(*a))",
                        "*a.hmult(*b) = *b.hmult(*a)"),
                equations(hmult),
                "the Hadamard product's five laws hold, got " + report.toRec());
        assertTrue(
                hmult.lstValue().stream()
                        .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                        .noneMatch(side -> side.stream().anyMatch(Obj::isFail) || lst(noobj()).equals(side)),
                "no side of the Hadamard product's laws is a fail or the zero, got " + report.toRec());
    }

    /**
     * URI'S HADAMARD PRODUCT IS A SECOND RING OVER ITS SUM (Marko, 2026-12-24), as lst's and rel's are: hadamard_ring and
     * hadamard_commutative_monoid declare hmult beside the path ring. It associates, has its one, the bare #, distributes
     * over the sum on both sides and commutes, on two patterns that match one path, so every product is that path or a
     * pattern and none is the hole: two located patterns, //+/a and //1/+, two whose queries constrain, a read mode
     * beside a pattern of the paths it reads, two first stops' machine labels, and a # scheme, every path, beside a
     * pattern. No side of its laws is a fail or the hole.
     */
    @ParameterizedTest
    @CsvSource(value = {"//+/a % //1/+", "/a/+?x=1 % /+/b?y=2", "/a/#/ % /a/+", "::+:::a % ::m:::+", "#://h/a % /a/+"},
            delimiter = '%')
    public void uriHmultIsASecondRingOverTheSum(final String first, final String second) {
        AlgebraTool.registerSample(URI_TID, uri(f(first.strip())), uri(f(second.strip())));
        try {
            final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(URI_TYPE, instB(HMULT_INST_TID, lst()),
                    List.of(Law.monoidic, Law.unit, Law.left_distributive, Law.right_distributive, Law.commutative));
            assertTrue(report.ok(), "uri's Hadamard ring holds, got " + report.toRec());
            final Lst hmult = lst(report.holds().lstValue());
            assertEquals(
                    List.of(
                            "*a.hmult(*b).hmult(*a) = *a.hmult(*b.hmult(*a))",
                            "*a.hmult(*d) = *a",
                            "*a.hmult(*b.plus(*a)) = *a.hmult(*b).plus(*a.hmult(*a))",
                            "*a.plus(*b).hmult(*a) = *a.hmult(*a).plus(*b.hmult(*a))",
                            "*a.hmult(*b) = *b.hmult(*a)"),
                    equations(hmult),
                    "the Hadamard product's five laws hold, got " + report.toRec());
            assertTrue(
                    hmult.lstValue().stream()
                            .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                            .noneMatch(side -> side.stream().anyMatch(Obj::isFail) || Uri.Helper.isHole(side.uriValue())),
                    "no side of the Hadamard product's laws is a fail or the hole, got " + report.toRec());
        } finally {
            // the fork's other uri tests read uri's registered pair: give back the default
            AlgebraTool.registerSample(URI_TID, uri(f("/a/b")), uri(f("/c/d")));
        }
    }

    /**
     * REL'S HADAMARD PRODUCT IS A SECOND RING OVER ITS SUM (Marko, 2026-12-23), as lst's is: hadamard_ring and
     * hadamard_commutative_monoid declare hmult beside composition's ring. It associates, has its one, (_=>_),
     * distributes over the sum on both sides and commutes, on two rels that share one of their two arrows, a=>{1,2} and
     * a=>{2,3}, so no product is the zero: the zero of rel is no arrow, an empty stream no instruction is applied to,
     * which RelTest's registration names as its gap. No side of its laws is a fail or nothing.
     */
    @Test
    public void relHmultIsASecondRingOverTheSum() {
        AlgebraTool.registerSample(REL_TID, rel(uri("a"), objs(jnt(1), jnt(2))), rel(uri("a"), objs(jnt(2), jnt(3))));
        try {
            final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(REL_TYPE, instB(HMULT_INST_TID, lst()),
                    List.of(Law.monoidic, Law.unit, Law.left_distributive, Law.right_distributive, Law.commutative));
            assertTrue(report.ok(), "rel's Hadamard ring holds, got " + report.toRec());
            final Lst hmult = lst(report.holds().lstValue());
            assertEquals(
                    List.of(
                            "*a.hmult(*b).hmult(*a) = *a.hmult(*b.hmult(*a))",
                            "*a.hmult(*d) = *a",
                            "*a.hmult(*b.plus(*a)) = *a.hmult(*b).plus(*a.hmult(*a))",
                            "*a.plus(*b).hmult(*a) = *a.hmult(*a).plus(*b.hmult(*a))",
                            "*a.hmult(*b) = *b.hmult(*a)"),
                    equations(hmult),
                    "the Hadamard product's five laws hold, got " + report.toRec());
            assertTrue(
                    hmult.lstValue().stream()
                            .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                            .noneMatch(side -> side.isNoObj() || side.stream().anyMatch(Obj::isFail)),
                    "no side of the Hadamard product's laws is a fail or nothing, got " + report.toRec());
        } finally {
            // the fork's other rel tests read rel's registered pair: give back the default, one traversal each
            AlgebraTool.registerSample(REL_TID, rel(uri("a"), jnt(1)), rel(jnt(1), uri("a")));
        }
    }

    /**
     * REC'S HADAMARD PRODUCT IS A SECOND RING OVER ITS SUM (Marko, 2026-12-24), as lst's, rel's and uri's are:
     * hadamard_ring and hadamard_commutative_monoid declare hmult beside the traversal join's ring. It associates, has its one,
     * [_=>_], distributes over the merge on both sides and commutes, on two recs that share one of their two entries,
     * [a=>{1,2}] and [a=>{2,3}], so no product is the zero, [=>]. No side of its laws is a fail or the zero.
     */
    @Test
    public void recHmultIsASecondRingOverTheSum() {
        AlgebraTool.registerSample(REC_TID, rec(uri("a"), objs(jnt(1), jnt(2))), rec(uri("a"), objs(jnt(2), jnt(3))));
        try {
            final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(REC_TYPE, instB(HMULT_INST_TID, lst()),
                    List.of(Law.monoidic, Law.unit, Law.left_distributive, Law.right_distributive, Law.commutative));
            assertTrue(report.ok(), "rec's Hadamard ring holds, got " + report.toRec());
            final Lst hmult = lst(report.holds().lstValue());
            assertEquals(
                    List.of(
                            "*a.hmult(*b).hmult(*a) = *a.hmult(*b.hmult(*a))",
                            "*a.hmult(*d) = *a",
                            "*a.hmult(*b.plus(*a)) = *a.hmult(*b).plus(*a.hmult(*a))",
                            "*a.plus(*b).hmult(*a) = *a.hmult(*a).plus(*b.hmult(*a))",
                            "*a.hmult(*b) = *b.hmult(*a)"),
                    equations(hmult),
                    "the Hadamard product's five laws hold, got " + report.toRec());
            assertTrue(
                    hmult.lstValue().stream()
                            .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                            .noneMatch(side -> side.stream().anyMatch(Obj::isFail) || (side.isRec() && side.asRec().isEmpty())),
                    "no side of the Hadamard product's laws is a fail or the zero, got " + report.toRec());
        } finally {
            // the fork's other rec tests read rec's registered pair: give back the default
            AlgebraTool.registerSample(REC_TID, rec(uri("a"), jnt(1), uri("b"), jnt(2)), rec(jnt(1), uri("a"), jnt(2), uri("c")));
        }
    }

    /**
     * URI'S MEET AND JOIN ARE A LATTICE OF PATHS (2026-12-11): its lattice block declares them with no bottom and no
     * top, and each holds the equations AlgebraTool states of the laws it declares, commutative, idempotent and
     * associative: on two patterns that share a path (/a/+ and /+/b, at /a/b), on a pattern and a path below it, on two
     * points of one path, one negative, on two paths at two locations, where the meet is the zero, and on the forms the
     * meet takes as test reads them (Marko, 2026-12-24): two patterns whose queries constrain, a read mode beside a
     * pattern of the paths it reads, a # scheme, every path, and two first stops' machine labels (::+:::a and ::m:::+),
     * which every algebra judged here is asked of too: the path ring's mult multiplies their sum term by term, each
     * term's machine stacked as a single term's is (UriTest.testTheZeroIsTheUriOfAHole). The associativity
     * equation, two operands deep, holds of any commutative operation, so UriTest holds three distinct operands. Its
     * unit is no law of it, as no uri is below or above every uri, and the ring's distributivity is about mult: both
     * are uncheckable for the meet and the join, never failed.
     */
    @ParameterizedTest
    @CsvSource(value = {"/a/+ % /+/b", "/a/+ % /a/b", "/a/b{-1} % /a/b{2}", "/a/b % //0/a/b", "/a/+?x=1 % /+/b?y=2",
            "/a/+/ % /+/+", "#://h/a % /a/+", "::+:::a % ::m:::+"}, delimiter = '%')
    public void uriMeetAndJoinAreALatticeOfPaths(final String first, final String second) {
        AlgebraTool.registerSample(URI_TID, uri(f(first.strip())), uri(f(second.strip())));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(URI_TYPE,
                List.of(Law.monoidic, Law.unit, Law.commutative, Law.idempotent, Law.left_distributive));
        assertTrue(report.ok(), "uri's lattice holds, got " + report.toRec());
        assertEquals(
                Set.of(
                        "*a.meet(*b).meet(*a) = *a.meet(*b.meet(*a))",
                        "*a.meet(*b) = *b.meet(*a)",
                        "*a.meet(*a) = *a",
                        "*a.join(*b).join(*a) = *a.join(*b.join(*a))",
                        "*a.join(*b) = *b.join(*a)",
                        "*a.join(*a) = *a"),
                equations(report.holds()).stream()
                        .filter(e -> e.contains(".meet(") || e.contains(".join("))
                        .collect(Collectors.toSet()),
                "the meet and the join hold their three laws, got " + report.toRec());
        assertEquals(
                List.of(Law.left_distributive.name(), Law.left_distributive.name(), Law.unit.name(), Law.unit.name()),
                report.uncheckable().lstValue().stream()
                        .map(Obj::asRec)
                        .filter(verdict -> verdict.atDirect(uri(ROLE)).isUri()
                                && Set.of(MEET, JOIN).contains(verdict.atDirect(uri(ROLE)).uriValue().toString()))
                        .map(verdict -> verdict.atDirect(uri(LAW)).uriValue().name())
                        .sorted()
                        .toList(),
                "the unit and the ring's distributivity are no laws of the lattice, got " + report.toRec());
    }

    /**
     * THE INTEGERS ACT ON URI BY ROTATION (2026-12-11): rot?uri<=uri[int] is a monoid action (monoid_action_theory),
     * the integers acting through their add_monoid (its monoid role), plus adding two shifts, and its one the identity
     * function, id(), which the identity shift, 0, read off int's own add_monoid, acts as. Its four
     * laws hold over int's two samples, 23 and 12, on every carrier the shuffle is judged on and on /a/b/c/d/e. There
     * the shifts 23, 12, their sum 35 and their product 276 turn the term four different ways, so a product read as
     * mult, as minus or as either shift alone fails the action law. No side but absorbing's is the zero. Left
     * distributivity is no law of it, as its scalars have no sum: the type's claim of it answers uncheckable for the
     * rotation, never failed.
     */
    @ParameterizedTest
    @CsvSource(value = {"/a/b", "//0//1/a/b", "a/b", "::m:::a/b", "/a/b/c/d/e"}, delimiter = '%')
    public void uriRotationIsAMonoidActionOfTheIntegers(final String carrier) {
        AlgebraTool.registerSample(URI_TID, uri(f(carrier)), uri(f("/c/d")));
        final AlgebraTool.Report report = AlgebraTool.analyzeType(
                URI_TYPE, List.of(Law.action, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive));
        assertTrue(report.ok(), "uri's rotation holds its theory's laws, got " + report.toRec());
        final Lst turned = lst(report.holds().lstValue().stream()
                .filter(verdict -> verdict.asRec().atDirect(uri(LHS)).strValue().contains(".rot("))
                .toList());
        assertEquals(
                List.of(
                        "*a.rot(*s).rot(*t) = *a.rot(*s.plus(*t))",
                        "*a.rot(*d) = *a.id()",
                        "*a.plus(*b).rot(*s) = *a.rot(*s).plus(*b.rot(*s))",
                        "*z.rot(*s) = *z"),
                equations(turned),
                "the rotation's four laws hold, got " + report.toRec());
        assertTrue(
                turned.lstValue().stream()
                        .filter(verdict -> !Law.absorbing.name()
                                .equals(verdict.asRec().atDirect(uri(LAW)).uriValue().name()))
                        .flatMap(verdict -> verdict.asRec().atDirect(uri(GOT)).lstValue().stream())
                        .noneMatch(side -> side.stream().anyMatch(Obj::isFail) || Uri.Helper.isHole(side.uriValue())),
                "no side of the rotation's laws but absorbing's is a fail or the zero, got " + report.toRec());
        assertTrue(
                report.uncheckable().lstValue().stream()
                        .map(verdict -> verdict.asRec().atDirect(uri(LAW)).uriValue().name() + ": "
                                + verdict.asRec().atDirect(uri(REASON)).strValue())
                        .anyMatch("left_distributive: the law is about a sum of scalars, and a monoid action has none"::equals),
                "the rotation's scalars have no sum, so left distributivity is no law of it, got " + report.toRec());
    }

    /**
     * A MONOID ACTION'S MONOID IS READ OFF THE SCALARS' OWN DECLARATION: a form they do not model (int declares no
     * mul_group), or a pointer the theory admits as it admits every role's, names no operation, so the action law answers
     * unchecked, never judged against some other product, and left distributivity is still no law of it. uri's
     * declaration is written back with that monoid and restored.
     */
    @ParameterizedTest
    @CsvSource(value = {"ring", "mul_group", "!*</m/inst/plus?rng=/m/int&dom=/m/int>"}, delimiter = '%', quoteCharacter = '~')
    public void aMonoidTheScalarsDoNotModelLeavesTheActionUnchecked(final String named) {
        final fURI address = URI_TID.addQ(DECQ);
        final Obj original = Machine.read(address);
        final Map<Obj, Obj> theories = mutableMap(original.asRec().atDirect(uri(THEORY)).asRec().jvm());
        final Map<Obj, Obj> action = mutableMap(theories.get(uri(MONOID_ACTION_FORM_A)).asRec().jvm());
        action.put(uri(MONOID), ObjmtronSerializer.parse(named));
        theories.put(uri(MONOID_ACTION_FORM_A), rec(action, MONOID_ACTION_THEORY_TID, null));
        final Map<Obj, Obj> claim = mutableMap(original.asRec().jvm());
        claim.put(uri(THEORY), rec(theories));
        try {
            assertFalse(Machine.write(address, rec(claim, DECS_TID, null)).isFail(),
                    "the monoid action is admitted, its monoid read where it is used");
            AlgebraTool.registerSample(URI_TID, uri(f("/a/b")), uri(f("/c/d")));
            final AlgebraTool.Report report =
                    AlgebraTool.analyzeType(URI_TYPE, List.of(Law.action, Law.left_distributive));
            assertTrue(
                    report.unchecked().lstValue().stream()
                            .map(verdict -> verdict.asRec().atDirect(uri(LAW)).uriValue().name() + ": "
                                    + verdict.asRec().atDirect(uri(REASON)).strValue())
                            .anyMatch(verdict -> verdict.startsWith("action: the scalars' monoid ")
                                    && verdict.endsWith(" names no operation")),
                    named + " names no monoid of int's, so the rotation's action law is unchecked, got " + report.toRec());
            assertTrue(
                    report.uncheckable().lstValue().stream()
                            .map(verdict -> verdict.asRec().atDirect(uri(LAW)).uriValue().name() + ": "
                                    + verdict.asRec().atDirect(uri(REASON)).strValue())
                            .anyMatch("left_distributive: the law is about a sum of scalars, and a monoid action has none"::equals),
                    "a monoid action has no sum of scalars, whatever its monoid role holds, got " + report.toRec());
        } finally {
            Machine.write(address, noobj());
            Machine.write(address, original);
        }
    }

    /**
     * The {@code got} pair a judged claim in the report carries, for the named law.
     */
    private static Lst got(final AlgebraTool.Report report, final Law law) {
        return report.holds().lstValue().stream()
                .filter(entry ->
                        entry.asRec().atDirect(uri(LAW)).uriValue().name().equals(law.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no judged " + law.name() + " claim in " + report.toRec()))
                .asRec()
                .atDirect(uri(GOT))
                .asLst();
    }

    /**
     * The law names a verdict list carries — one {@code {law=>…}} rec per claim tried.
     */
    private static List<String> laws(final Lst laws) {
        return laws.lstValue().stream()
                .map(obj -> obj.asRec().atDirect(uri(LAW)).uriValue().name())
                .toList();
    }

    /**
     * The equations of a report's verdicts, {@code lhs = rhs}, in the order the tool ran them.
     */
    private static List<String> equations(final Lst results) {
        return results.lstValue().stream()
                .map(obj -> obj.asRec().atDirect(uri(LHS)).strValue() + " = "
                        + obj.asRec().atDirect(uri(RHS)).strValue())
                .toList();
    }
}
