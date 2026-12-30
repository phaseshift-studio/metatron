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

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.math.cat.catInstSet;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.RelTest;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.HOP;
import static studio.phaseshift.metatron.Tokens.PEER;
import static studio.phaseshift.metatron.Tokens.REL_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

/**
 * THE REWRITE POOL, ONE RULE AT A TIME — each rewrite of the machine's pool ({@code Machine.current().instset().rewrites()}),
 * found by its name and applied once to a chain, exactly as the compiler's rewriter applies it: no plan and no plan
 * interpreter in between. /m's rules all run here: the unit, inverse and derivation laws, the law, form and plain rows,
 * the branch normal forms (branch_factor, branch_collapse, branch_inline), and since 2026-11-24 the distribution rules.
 * <p>
 * The cases are PlanBuilderTest's rewrite cases, carried from the plans to the pool: its emitted-code snapshot, and its
 * hop-budget cases, read off the code law_shard emits rather than off the plan. PlanBuilderTest's other cases test the
 * plan vocabulary itself (Cut, Span, Placement, PlaceSet, Hop, Partition, bind) and stay with it.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mInstSetRewriteTest extends AbstractInstSetTest {

    /**
     * The one loop peer law_shard fans out over: a fold is distributed only where a peer it can ship to is connected.
     */
    private static final fURI LOOP_PEER = f("loop://localhost:8555");

    public mInstSetRewriteTest() {
        // the category is mounted per test beside /m, as it always was; every rule this class reads is /m's
        super(catInstSet::new);
    }

    @BeforeAll
    public static void importMath() {
        // cmplx's derivations are /m/math's
        InstSet.importInstSet(MATH_ISA_TID);
    }

    @BeforeEach
    public void clearPeers() {
        // a connect an earlier test of this class left in the root would make this lone machine shard
        Machine.current().network().write(f(PEER), noobj());
    }

    /**
     * What law_shard answers for {@code code} with {@link #LOOP_PEER} connected, the connect dropped after.
     */
    private static Obj shard(final Obj code) {
        Network.Helper.connect(Machine.current().network(), LOOP_PEER);
        try {
            return rewrite("law_shard", code);
        } finally {
            Machine.current().network().drop(LOOP_PEER);
        }
    }

    /**
     * What the rewrite of the machine's pool named {@code rule} answers, applied once to {@code code}: the code it leaves,
     * or the fail its body refused with (the processor answers a body's exception as a fail).
     */
    private static Obj rewrite(final String rule, final Obj code) {
        assertTrue(code.isCode(), () -> "the chain does not parse: " + code);
        return Machine.current().instset().rewrites().stream()
                .filter(rewrite -> rule.equals(rewrite.tid().name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no rewrite named " + rule + " in the machine's pool"))
                .apply(code);
    }

    /**
     * Every message along a refusal's cause chain: the processor wraps the body's exception in its own.
     */
    private static String refusal(final Obj answered) {
        assertTrue(answered.isFail(), () -> "a refusal answers a fail, not " + answered);
        return Stream.iterate(answered.asFail().jvm(), Objects::nonNull, Throwable::getCause)
                .map(Throwable::getMessage)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" | "));
    }

    /**
     * EACH RULE, APPLIED ONCE. The first eleven rows are PlanBuilderTest's emitted-code snapshot: the chain each plan
     * lowered to is the chain the pool's rewrite of the same name leaves. The rest assert where a rule holds and where it
     * must not. The unit law compares the operand, and end is composition's zero, never its identity. A declared inverse
     * cancels either way round, but it is one-sided (int's div truncates) and a type's zero never cancels. A derivation
     * folds back only where its contract runs. Rules that no plan ever named are in the pool too. A rule leaves the
     * instances of other rules as they stand (map_nest and form_map_unwrap are two rules), each gate written beside its
     * rule refuses what its law does not license at the carrier, and law_shard leaves a fold where it stands on a lone
     * machine or under {@code ?hop=0}. Each row: the rule % the chain % the chain the rule leaves.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "law_window % {1,2,3}.skip(1).skip(2) % start({1,2,3}).skip(3)",
            "law_window % {1,2,3}.take(2).take(3) % start({1,2,3}).take(2)",
            "law_window % {1,2,3}.take(2).skip(3) % start({1,2,3}).skip(2).take(0)",
            "law_window % {1,2,3}.skip(100).take(500).skip(50).take(200).skip(25).count() % start({1,2,3}).skip(175).take(175).count()",
            "law_window % {1,2,3}.skip(-1).take(2) % start({1,2,3}).skip(-1).take(2)",
            "law_window % {1,2,3}.take(count()).skip(2) % start({1,2,3}).take(count()).skip(2)",
            "law_window % {1,2,3}.take(2).is(gt(1)).skip(1) % start({1,2,3}).take(2).is(gt(1)).skip(1)",
            "filter_float % {1,2,3}.plus(1).minus(2).take(2).plus(4) % start({1,2,3}).take(2).plus(1).minus(2).plus(4)",
            "filter_float % {1,2,3}.sum().plus(1).minus(2).skip(-1) % start({1,2,3}).sum().skip(-1).plus(1).minus(2)",
            "filter_float % {1,2,3}.is(gt(1)).plus(1).take(0) % start({1,2,3}).is(gt(1)).take(0).plus(1)",
            "filter_float % {1,2,3}.plus{2}(1).take(2) % start({1,2,3}).plus{2}(1).take(2)",
            "filter_float % {1,2,3}.plus(1).skip(1).take(1) % start({1,2,3}).skip(1).plus(1).take(1)",
            "filter_float % {1,2,3}.is(gt(1)).isa(2) % start({1,2,3}).isa(2).is(gt(1))",
            "filter_float % {1,2,3}.is(gt(1)).plus(1).isa(2) % start({1,2,3}).is(gt(1)).plus(1).isa(2)",
            "filter_float % {1,2,3}.isa(1).isa(2) % start({1,2,3}).isa(1).isa(2)",
            "filter_float % {1,2,3}.is(gt(1)).is(lt(3)) % start({1,2,3}).is(gt(1)).is(lt(3))",
            "filter_float % {1,2,3}.plus(1).take(count()) % start({1,2,3}).plus(1).take(count())",
            // div and int's plus declare one copy per copy, so a window slides past them: div(0) answers nothing, and
            // plus('x') binds no body, either way round. rel's sum takes its bag of rels whole (Marko, 2026-12-18), so a
            // window never slides past one
            "filter_float % {1,2,3}.div(0).skip(2) % start({1,2,3}).skip(2).div(0)",
            "filter_float % {1,2,3}.plus('x').take(1) % start({1,2,3}).take(1).plus('x')",
            "filter_float % {(a=>1),(b=>2)}.plus((c=>3)).take(1) % start({(a=>1),(b=>2)}).plus((c=>3)).take(1)",
            // A PREDICATE FILTER SORTS AMONG THE FILTERS BESIDE IT, the cheapest first (Marko, 2026-12-18): a type check
            // is the dearest test, so it stays behind a comparison; a disequality drops little, so it goes last
            "filter_float % {1,2,3}.is(gt(1)).isa(int::T) % start({1,2,3}).is(gt(1)).isa(int::T)",
            "filter_float % {1,2,3}.isa(int::T).is(gt(1)) % start({1,2,3}).is(gt(1)).isa(int::T)",
            "filter_float % {1,2,3}.is(neq(2)).isa(int::T) % start({1,2,3}).isa(int::T).is(neq(2))",
            "filter_float % {1,2,3}.isa(int::T).isa(2) % start({1,2,3}).isa(2).isa(int::T)",
            "filter_float % {1,2,3}.is(print(_).gt(1)).isa(2) % start({1,2,3}).is(print(_).gt(1)).isa(2)",
            "filter_float % {1,2,3}.gt(1).skip(1) % start({1,2,3}).skip(1).gt(1)",
            "filter_float % {'a','b','c'}.plus('!').skip(1) % start({'a','b','c'}).skip(1).plus('!')",
            "filter_float % {1,2,3}.is(plus(1).gt(1)).is(eq(2)).isa(2) % start({1,2,3}).is(eq(2)).isa(2).is(plus(1).gt(1))",
            "filter_float % {1,2,3}.is(mod(0).gt(1)).isa(2) % start({1,2,3}).is(mod(0).gt(1)).isa(2)",
            "filter_float % {1,2,3}.neg().take(1) % start({1,2,3}).take(1).neg()",
            "filter_float % {'a','b'}.plus('${print(_)}').take(1) % start({'a','b'}).plus('${print(_)}').take(1)",
            "filter_float % {1,2,3}.plus(int::T).take(0) % start({1,2,3}).plus(int::T).take(0)",
            "filter_float % {1,2,3}.is(gt(int::T)).isa(99) % start({1,2,3}).is(gt(int::T)).isa(99)",
            "filter_float % {1,2,3}.plus(1).take(n=>2) % start({1,2,3}).plus(1).take(n=>2)",
            // A META-FILTER SLIDES LEFT, WHATEVER THE TYPE (Marko, 2026-12-18): past >>, whose answer the chain cannot
            // type, the steps it crosses are judged by every contract they declare
            "filter_float % {1=>2,3=>4}.>>.plus(1).take(1) % start({1=>2,3=>4}).>>.take(1).plus(1)",
            "filter_float % *</no/such/x>.plus(1).take(1) % *</no/such/x>.take(1).plus(1)",
            "filter_float % {1=>'a',3=>'b'}.>>.ucase().take(1) % start({1=>'a',3=>'b'}).>>.take(1).ucase()",
            // ... and never past a step that answers more or fewer copies than it takes, nor does a predicate filter
            // move past anything but a filter
            "filter_float % {[1,2],[3,4]}.>-.take(1) % start({[1,2],[3,4]}).>-.take(1)",
            "filter_float % {1,2,3,4}.take(2).is(gt(1)) % start({1,2,3,4}).take(2).is(gt(1))",
            "filter_float % {1,2,3}.plus(1).is(gt(2)) % start({1,2,3}).plus(1).is(gt(2))",
            // PlanBuilderTest's snapshot, one row per rule
            "theory_unit_removal     % 5.plus(0)                          % start(5)",
            "law_involution          % 5.neg().neg()                       % start(5)",
            "law_idempotent          % \"ab\".ucase().ucase()                % start(\"ab\").ucase()",
            "law_absorbing           % 5.plus(3).zero()                    % start(5).zero()",
            "law_monoidic            % {1,2,3}.sum().sum()                 % start({1,2,3}).sum()",
            "inverse_cancellation    % 5.plus(3).minus(3)                  % start(5)",
            "form_map_unwrap         % 5.map(neg)                          % start(5).neg()",
            "derivation_contraction  % 6.plus(3.neg())                     % start(6).minus(3)",
            "law_poset               % {1,2,3,4,5}.is(gt(1)).is(gt(3))     % start({1,2,3,4,5}).is(gt(3))",
            "branch_inline           % 1.branch(+2)                        % start(1).plus(2)",
            "branch_collapse         % 1.branch(+2,+2)                     % start(1).branch(plus{2}(2))",
            // the unit law: every declared monoid's identity drops, and its operand is compared, not type-tested
            "theory_unit_removal     % 5.mult(1)                           % start(5)",
            "theory_unit_removal     % 5.plus(0).mult(3)                   % start(5).mult(3)",
            "theory_unit_removal     % \"ab\".plus(\"\")                       % start(\"ab\")",
            "theory_unit_removal     % true.mult(true)                     % start(true)",
            "theory_unit_removal     % 5.id()                              % start(5)",
            "theory_unit_removal     % 5.plus(1)                           % start(5).plus(1)",
            "theory_unit_removal     % 5.mult(0)                           % start(5).mult(0)",
            // ... and a coefficient keeps a unit, the span and the point each: {-1}plus{-1}(0) is a backward run with a
            // negated point, whose span x point is 1, and taking that product for "no coefficient" dropped it
            "theory_unit_removal     % 5.{-1}plus{-1}(0)                   % start(5).{-1}plus{-1}(0)",
            "theory_unit_removal     % 5.plus{-1}(0)                       % start(5).plus{-1}(0)",
            "theory_unit_removal     % 5.{2}plus(0)                        % start(5).{2}plus(0)",
            // ... and end is the additive group's id, composition's zero: never the identity
            "theory_unit_removal     % 5.end()                             % start(5).end()",
            "theory_unit_removal     % 5.id().end()                        % start(5).end()",
            // the inverse law: either order cancels, an unequal pair stays, the declared inverse is one-sided (int's div
            // truncates, so neither div·mult nor mult·div cancels on int), real's does, and a zero never cancels
            "inverse_cancellation    % 5.minus(3).plus(3)                  % start(5)",
            "inverse_cancellation    % 5.plus(3).minus(2)                  % start(5).plus(3).minus(2)",
            "inverse_cancellation    % 5.div(2).mult(2)                    % start(5).div(2).mult(2)",
            "inverse_cancellation    % 6.mult(2).div(2)                    % start(6).mult(2).div(2)",
            "inverse_cancellation    % 5.as(real::T).mult(2).div(2)        % start(5).as(real::T)",
            "inverse_cancellation    % 5.0.mult(0.0).div(0.0)              % start(5.0).mult(0.0).div(0.0)",
            // a derivation folds back where its contract runs: real's div, never an int's or a lst's
            "derivation_contraction  % 6.0.mult(2.0.inv())                 % start(6.0).div(2.0)",
            "derivation_contraction  % 7.mult(2.inv())                     % start(7).mult(2.inv())",
            "derivation_contraction  % [1,2,3].plus([2].neg())             % start([1,2,3]).plus([2].neg())",
            "derivation_contraction  % nat::6.plus(3.neg())                % start(nat::6).minus(3)",
            "derivation_contraction  % {'a','b'}.map(1).sum()              % start({'a','b'}).count()",
            // ... and a literal in an equation is that value: a code tests as any value of its coefficient, so count's
            // map(1) never takes a map of a code, even one that answers 1 for every obj, nor another literal
            "derivation_contraction  % {1,2,3}.map(plus(2).mult(3)).sum()  % start({1,2,3}).map(plus(2).mult(3)).sum()",
            "derivation_contraction  % {1,2,3}.map(mult(0).plus(1)).sum()  % start({1,2,3}).map(mult(0).plus(1)).sum()",
            "derivation_contraction  % {1,2,3}.map(2).sum()                % start({1,2,3}).map(2).sum()",
            "derivation_contraction  % cmplx::[1.0,2.0].mult(cmplx::[1.0,1.0].inv())  % start(cmplx::[1.0,2.0]).div(cmplx::[1.0,1.0])",
            // rules no plan ever named: the pool is the table
            "else_after_count        % {1,2,3}.count().else(0)             % start({1,2,3}).count()",
            "derivation_contraction  % {1,2,3,4,5}.skip(1).take(4)         % start({1,2,3,4,5}).skip(1).take(4)",
            "range_skip_take         % {1,2,3,4,5}.range(1,4)              % start({1,2,3,4,5}).skip(1).take(4)",
            "branch_factor           % 1.branch(plus(1).mult(2),plus(1).mult(3))  % start(1).plus(1).branch(mult(2),mult(3))",
            // a head handed an effect is not factored: the effect would run once instead of once per lane
            "branch_factor           % 1.branch(plus(print(_)).mult(2),plus(print(_)).mult(3))  % start(1).branch(plus(print(_)).mult(2),plus(print(_)).mult(3))",
            // map_nest: a mapping of a mapping is the mapping, whatever it maps, a stream's fold among them
            "map_nest                % 5.map(map(plus(2)))                 % start(5).map(plus(2))",
            "map_nest                % {1,2,3}.map(map(sum()))             % start({1,2,3}).map(sum())",
            // a rule is no other rule: each leaves the others' instances as they stand
            "law_involution          % 5.plus(0)                           % start(5).plus(0)",
            "theory_unit_removal     % 5.neg().neg()                       % start(5).neg().neg()",
            "inverse_cancellation    % 6.plus(3.neg())                     % start(6).plus(3.neg())",
            "derivation_contraction  % 5.plus(3).minus(3)                  % start(5).plus(3).minus(3)",
            "form_map_unwrap         % {1,2,3}.map(sum())                  % start({1,2,3}).map(sum())",
            "branch_collapse         % 1.branch(+2,+4)                     % start(1).branch(plus(2),plus(4))",
            "map_nest                % 5.map(neg)                          % start(5).map(neg)",
            // ... and map is no mapper (its {?} => {?} structure is standard), so a nested mapping is map_nest's alone
            "form_map_unwrap         % 5.map(map(neg))                     % start(5).map(map(neg))",
            // each gate holds where its law does, read at the carrier, and refuses everywhere else: bool's plus is
            // idempotent and int's is not, str's plus is monoidic but no fold, a computed bound is not compared, a str
            // declares no neg, and an effectful instruction stops an absorbed run
            "law_idempotent          % true.plus(false).plus(false)        % start(true).plus(false)",
            "law_idempotent          % 5.plus(3).plus(3)                   % start(5).plus(3).plus(3)",
            "law_monoidic            % \"ab\".plus(\"c\").plus(\"c\")          % start(\"ab\").plus(\"c\").plus(\"c\")",
            "law_poset               % {1,2,3,4,5}.is(gt(3)).is(gt(1))     % start({1,2,3,4,5}).is(gt(3))",
            "law_poset               % {1,2,3,4,5}.is(gt(plus(1))).is(gt(3))  % start({1,2,3,4,5}).is(gt(plus(1))).is(gt(3))",
            // isa is idempotent (Marko, 2026-11-28): a filter run twice by the same value or code is run once, and two
            // by different values both stay. A type argument does not contract yet: 5.?(int::T).?(int::T) keeps both
            "law_idempotent          % 5.?(5).?(5)                         % start(5).isa(5)",
            "law_idempotent          % 5.?(plus(1)).?(plus(1))             % start(5).isa(plus(1))",
            "law_idempotent          % 5.?(5).?(6)                         % start(5).isa(5).isa(6)",
            "law_involution          % \"ab\".neg().neg()                    % start(\"ab\").neg().neg()",
            "law_absorbing           % 5.plus(1).side(plus(1)).plus(2).zero()  % start(5).plus(1).side(plus(1)).zero()",
            // law_shard: a lone machine does not fan out
            "law_shard               % {1,2,3,4}.plus(1).sum()             % start({1,2,3,4}).plus(1).sum()",
            // uri's ring binds the same rules: the hole is its add_monoid's unit and <> its mul_monoid's, neg is an
            // involution, minus is plus's inverse, and plus of a negation contracts to minus
            "theory_unit_removal     % <a/b>.plus(<noobj>)                 % start(<a/b>)",
            "theory_unit_removal     % <a/b>.mult(<>)                      % start(<a/b>)",
            "law_involution          % <a/b>.neg().neg()                   % start(<a/b>)",
            "inverse_cancellation    % <a/b>.plus(<c>).minus(<c>)          % start(<a/b>)",
            "inverse_cancellation    % <a/b>.minus(<c>).plus(<c>)          % start(<a/b>)",
            "derivation_contraction  % <a/b>.plus(<c>.neg())               % start(<a/b>).minus(<c>)",
    }, delimiter = '%')
    void testEachRuleRewritesItsChain(final String rule, final String chain, final String rewritten) {
        final Obj answered = rewrite(rule, ObjmtronSerializer.parse(chain));
        assertTrue(answered.isCode(), () -> rule + " answers code, not " + answered);
        checkEquality(LOG, ObjmtronSerializer.parse(rewritten), answered.asCode().tryToInst(), true);
    }

    /**
     * rel's conv declares its equation ({@link RelTest#conversesEquation}), and derivation_contraction runs it backward:
     * the declared rhs folds back to {@code conv()} on a rel carrier. It stays where a carrier's conv is another contract
     * (a lst's reversal, a rec's traversals turned), and on a near miss over a rel: the ends unswapped, which is the identity
     * and no converse, or an end that drops its branch for an end that is no rel.
     */
    @Test
    void testTheConversesEquationContractsOnARelOnly() {
        final Obj[] ends = {isa_(T(REL_TID)).conv_(), is_(not_(isa_(T(REL_TID))))};
        for (final String carrier : List.of("(a=>(b=>c))", "{2}(a=>b)", "[a,b]", "[a=>b]")) {
            final Obj start = Machine.parse(carrier).apply(noobj());
            final Code declared = start_(start).addInsts(RelTest.conversesEquation().insts());
            checkEquality(LOG, start.isRel() ? start_(start).conv_() : declared, rewrite("derivation_contraction", declared), true);
        }
        final Obj chain = Machine.parse("(a=>(b=>c))").apply(noobj());
        for (final Code nearMiss : List.<Code>of(
                start_(chain).split_(rel(dom_().branch_(ends), rng_().branch_(ends))),
                start_(chain).split_(rel(rng_().branch_(isa_(T(REL_TID)).conv_()), dom_().branch_(ends)))))
            checkEquality(LOG, nearMiss, rewrite("derivation_contraction", nearMiss), true);
    }

    /**
     * THE POOL TO A FIXPOINT: the machine's own rewriter ({@code code.rewrite()}, fixpoint_rewriter::T over the whole
     * pool) leaves each chain in its normal form, and the normal form means what the chain meant. Rules meet here: a
     * member law_involution empties is the unit, which branch_collapse then sums with the id() beside it, and
     * branch_inline unwraps what the collapse leaves alone. These rows were PlanRewriterTest's, when plan_rewriter::T ran
     * the plans alone; the pool runs every rule, so else_after_count drops the else after a total count, where the
     * plans kept it. Each row: the chain % the chain the pool leaves % what it evaluates to.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.plus(0)                        % start(5)                          % 5",
            "5.plus(0).mult(3)                % start(5).mult(3)                  % 15",
            "{1,2,3}.plus(1).plus(3).take(2).plus(1) % start({1,2,3}).take(2).plus(1).plus(3).plus(1) % {6,7}",
            "{{3}1,5}.plus(2).skip(2) % start({{3}1,5}).skip(2).plus(2) % {3,7}",
            "{1,2,3}.plus(2).take(-2) % start({1,2,3}).take(-2).plus(2) % {5,4}",
            "{1,2,3}.plus(2).skip(-2) % start({1,2,3}).skip(-2).plus(2) % 3",
            "{1,2,3}.is(gt(1)).isa(2) % start({1,2,3}).isa(2).is(gt(1)) % 2",
            "5.id()                           % start(5)                          % 5",
            "5.neg().neg().plus(2)            % start(5).plus(2)                  % 7",
            "2.zero().zero()                  % start(2).zero()                   % 0",
            "\"ab\".ucase().ucase()           % start(\"ab\").ucase()             % \"AB\"",
            "5.plus(3).zero()                 % start(5).zero()                   % 0",
            "{1,2,3}.is(gt(1)).zero()         % start({1,2,3}).is(gt(1)).zero()   % {2}0",
            "{1,2,3}.sum().sum()              % start({1,2,3}).sum()              % 6",
            // a uri chain the pool rewrites evaluates to what the chain means
            "<a/b>.plus(<noobj>).mult(<c>)    % start(<a/b>).mult(<c>)            % <a/b/c>",
            "<a/b>.minus(<c>).plus(<c>)       % start(<a/b>)                      % <a/b>",
            "<a/b>.neg().neg().plus(<c>)      % start(<a/b>).plus(<c>)            % <{a/b,c}>",
            "{1,2,3,4,5}.is(gt(1)).is(gt(3))  % start({1,2,3,4,5}).is(gt(3))     % {4,5}",
            "5.plus(3).minus(3)               % start(5)                          % 5",
            "5.div(2).mult(2)                 % start(5).div(2).mult(2)           % 4",
            "5.map(neg)                       % start(5).neg()                    % -5",
            "{1,2,3}.map(map(sum()))          % start({1,2,3}).map(sum())         % {1,2,3}",
            "6.plus(3.neg())                  % start(6).minus(3)                 % 3",
            "1+2.branch(+2,+2,+2)             % start(1).plus(2).plus{3}(2)       % {3}5",
            "1.branch(+2.+2,+2.+2)            % start(1).plus(2).plus{2}(2)       % {2}5",
            "1.branch(id(),neg(),neg().neg()) % start(1).branch(id{2}(),neg())    % {{2}1,-1}",
            "{1,2,3}.count().else(0)          % start({1,2,3}).count()            % 3",
            "{1,2,3}.isa(int::T).is(gt(1))    % start({1,2,3}).is(gt(1)).isa(int::T) % {2,3}",
    }, delimiter = '%')
    void testThePoolRewritesToAFixpoint(final String chain, final String rewritten, final String value) {
        final Code normal = ObjmtronSerializer.<Code>parse(chain).rewrite();
        checkEquality(LOG, ObjmtronSerializer.parse(rewritten), normal.tryToInst(), true);
        checkEquality(LOG, ObjmtronSerializer.parse(value), normal.apply(noobj()), true);
    }

    @ParameterizedTest
    @CsvSource({"take", "skip"})
    void testFilterFloatHonorsWindowOverrides(final String name) {
        final Machine child = Machine.current().push(f("~::window_override::"));
        try {
            final fURI address = "take".equals(name) ? mInstSet.TAKE_INST_TID : mInstSet.SKIP_INST_TID;
            final Inst original = child.instset().read(address).asInst();
            final Inst replacement = original.f(Inst.f.of((lhs, inst) -> inst.arg(0)));
            child.instset().write(address, replacement);
            assertSame(replacement.f().func(), child.instset().read(address).asInst().f().func());
            final Code chain = ObjmtronSerializer.parse("{1,2,3}.plus(1)." + name + "(2)");
            checkEquality(LOG, chain, rewrite("filter_float", chain), true);
            final Code windows = ObjmtronSerializer.parse("{1,2,3}.take(2).skip(1)");
            checkEquality(LOG, windows, rewrite("law_window", windows), true);
        } finally {
            child.pop();
        }
    }

    // Compare both executions in a child so the rule's shadow cannot change another test's compiler.
    @ParameterizedTest
    @CsvSource(value = {
            "{{3}1,5}.plus(2).skip(2)",
            "{1,2,3}.minus(2).take(-2)",
            "{1,2,3}.sum().plus(1).skip(1)",
            "{1,2,3}.is(plus(1).gt(1)).isa(2)",
    }, delimiter = '%')
    void testFilterFloatPreservesCopies(final String chain) {
        final Machine child = Machine.current().push(f("~::filter_float_test::"));
        try {
            final Obj enabled = ObjmtronSerializer.<Code>parse(chain).rewrite().apply(noobj());
            Machine.evaluate(ObjmtronSerializer.<Code>parse(
                    "*~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float)"));
            final Obj disabled = ObjmtronSerializer.<Code>parse(chain).rewrite().apply(noobj());
            assertFalse(enabled.isFail(), enabled::toString);
            checkEquality(LOG, disabled, enabled, true);
            assertEquals(disabled.stream().toList(), enabled.stream().toList());
        } finally {
            child.pop();
        }
    }

    /**
     * LAW_SHARD RESTATES ITS HOP, ONE HEIGHT DOWN. The budget is read in chain order: {@code ?hop}, or its deprecated
     * read-only alias {@code ?hops}, on any instruction of the fold. The earliest statement wins, and the new written form is
     * preferred at one position. A chain that states neither takes the plan's one level, the star. Each lane's FIRST
     * instruction restates the budget one height down — the code says where its metadata lives — so the lane is planned
     * again where it is received, and a height of one leaves the leaf's bare {@code 0}. The counted written form's leading
     * coefficient is the arity, and it rides along. A loop peer is connected, since a silent machine has no place of its
     * own to shard over. PlanBuilderTest read the budget off the plan ({@code PlanInterpreter.hop}); here it is read off
     * the code the rewrite emits. Each row: the chain % the budget every lane's head states.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?hop=2({1,2,3,4}).plus(1).sum()             % 1",
            "start?hops=2({1,2,3,4}).plus(1).sum()            % 1",
            "start?hop=2&hops=3({1,2,3,4}).plus(1).sum()      % 1",
            "start?hops=2({1,2,3,4}).plus(1).sum?hop=3()      % 1",
            "start?hop=4({1,2,3,4}).plus(1).sum()             % 3",
            "start?hop={2}4({1,2,3,4}).plus(1).sum()          % {2}3",
            "start?hops={2}4({1,2,3,4}).plus(1).sum()         % {2}3",
            "{1,2,3,4}.plus(1).sum()                          % 0",
    }, delimiter = '%')
    void testTheShardRestatesItsHop(final String chain, final String budget) {
        final Obj answered = shard(ObjmtronSerializer.parse(chain));
        assertTrue(answered.isCode(), () -> "law_shard answers code, not " + answered);
        final Inst branch = answered.asCode().insts().stream()
                .filter(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("law_shard emitted no branch for " + chain));
        // a remote lane is the cut its move compiles to, its budget on the cut's target; a home lane's is on its head
        final List<String> folds = BranchInst.lanes(branch).stream()
                .map(lane -> lane.home() ? lane.program().getFirst().tid().q(HOP) : lane.place().q(HOP))
                .toList();
        assertFalse(folds.isEmpty(), "the branch has lanes: " + branch);
        assertEquals(Collections.nCopies(folds.size(), budget), folds, "every lane restates the budget: " + branch);
    }

    /**
     * WHERE A PEER IS DIALED AND THE FOLD STILL STAYS WHERE IT STANDS: a zero hop opts the run out, on the seed or on the
     * reducer, with a fold or without one; a chain with no fold ships its run (W) only when that run floats, so one
     * whose first instruction is an effect has nothing to distribute; a seed of one member has nothing to part; and a
     * split the shard does not lower ({@code block}) declines to the chain as written, never a plausible other layout.
     * Each row: the chain law_shard leaves as it is.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?hop=0({1,2,3,4}).plus(1).sum()",
            "start({1,2,3,4}).plus(1).sum?hop=0()",
            "start?hop=0({1,2,3,4}).plus(1)",
            "start({1,2,3,4}).print(_)",
            "start(1).plus(1).sum()",
            "start?split=block({1,2,3,4}).plus(1).sum()",
    }, delimiter = '%')
    void testTheShardLeavesAFoldWhereItStands(final String chain) {
        final Obj answered = shard(ObjmtronSerializer.parse(chain));
        assertTrue(answered.isCode(), () -> "law_shard answers code, not " + answered);
        checkEquality(LOG, ObjmtronSerializer.parse(chain), answered.asCode().tryToInst(), true);
    }

    /**
     * A HOP BUDGET THAT CANNOT BE READ IS REFUSED, LOUDLY, never answered {@code 0}: {@code hop} is the tree's height, and
     * a silent zero plans no distribution at all. These are the structures the object grammar leaves behind: a bare
     * non-numeric uri ({@code abc}), a list that is not the pair form ({@code [1,2,3]}; the pair
     * {@code [height, arity]} is a hop), a quoted str where a value was required, a backslash value the parser cannot
     * read, and a span on a number it is written with ({@code 4{2}}, {@code 4{1,2}}, {@code 1{*}},
     * {@code [4{1,2},2]}): a span multiplies and a point adds, so a hop's arity is its point, {@code {2}4} (Marko,
     * 2026-12-28). The rewrite returns the refusal as a fail. Each row: the chain % the text the refusal must name.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?hop=abc({1,2,3,4}).plus(1).sum()          % ?hop=abc",
            "start?hop=[1,2,3]({1,2,3,4}).plus(1).sum()      % ?hop=[1,2,3]",
            "start?hop=\"ab\"({1,2,3,4}).plus(1).sum()       % ?hop=\"ab\"",
            "start?hop=\\x({1,2,3,4}).plus(1).sum()          % ?hop=\\x",
            "start?hop=4{1,2}({1,2,3,4}).plus(1).sum()       % ?hop=4{1,2}",
            "start?hop=4{2}({1,2,3,4}).plus(1).sum()         % ?hop=4{2}",
            "start?hop=1{*}({1,2,3,4}).plus(1).sum()         % ?hop=1{*}",
            "start?hop=[4{1,2},2]({1,2,3,4}).plus(1).sum()   % ?hop=[4{1,2},2]",
    }, delimiter = '%')
    void testTheShardRefusesAnUnreadableHop(final String chain, final String stated) {
        final String refusal = refusal(shard(ObjmtronSerializer.parse(chain)));
        assertTrue(refusal.contains(stated), () -> "the refusal names the key and the text it could not read: " + refusal);
    }

    /**
     * AN EMPTY STATED BUDGET IS REFUSED TOO. The source grammar cannot write it ({@code ?hop=} is a pair with no value),
     * so the key is stated on the instruction directly.
     */
    @Test
    void testTheShardRefusesAnEmptyStatedHop() {
        final List<Inst> insts = new ArrayList<>(ObjmtronSerializer.<Code>parse("start({1,2,3,4}).plus(1).sum()").insts());
        insts.set(0, insts.getFirst().tid(insts.getFirst().tid().q(HOP, "")));
        final String refusal = refusal(shard(code(insts)));
        assertTrue(refusal.contains("?hop="), () -> "the refusal names the key: " + refusal);
    }
}
