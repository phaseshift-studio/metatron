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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.parser.mFluent;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * Equations over a theory's roles and samples. Each call builds fresh mtron code so a theory
 * can extend its rules without changing another theory's declarations.
 */
public final class AlgebraTemplates {

    private AlgebraTemplates() {
    }

    /**
     * THE RULES OF A GRAPH LAW, in the theory's role names over its samples: how many times a sample is among a
     * traversal's results, or the bag of a traversal's results, each result counted by its identity
     * ({@code group([id()=>count()])}).
     */
    public static List<Obj> graphRules(final Law law) {
        final Rec multiplicities = rec(instB(ID_INST_TID, lst()), instB(COUNT_INST_TID, lst()));
        final List<Obj> rules = new ArrayList<>();
        switch (law) {
            case incidence -> {
                // every edge joins two vertices, a loop its one vertex twice
                rules.add(graphTraversal("$ea", graphStep(INC_V, false)).count_().eq_(jnt(2)));
                // incE and incV are converses, counting multiplicity: a loop is incident twice, as bothE and bothV return it
                rules.add(graphConverse("$va", graphStep(INC_E, false), "$ea", graphStep(INC_V, false)));
                // a vertex's adjacent vertices are its incident edges' incident vertices, the vertex itself once less for
                // each incident edge: as many times less as it has incident edges when the target is the vertex itself
                rules.add(graphCount("$va", "$vb", graphStep(ADJ_V, false))
                        .eq_(graphCount("$va", "$vb", graphStep(INC_E, false), graphStep(INC_V, false))
                                .minus_(graphCount("$va", "$vb")
                                        .mult_(graphTraversal("$va", graphStep(INC_E, false)).count_()))));
                rules.add(graphSort("$va", INC_E, "$E"));
                rules.add(graphSort("$ea", INC_V, "$V"));
                rules.add(graphSort("$va", ADJ_V, "$V"));
            }
            case directed_incidence -> {
                // every edge has one tail and one head
                Stream.of(OUT_V, IN_V).forEach(role -> rules.add(graphTraversal("$ea", graphStep(role, false)).count_().eq_(jnt(1))));
                // the root's steps are the sums of their two directions, as bags
                for (final List<String> sum : List.of(List.of("$va", INC_E, OUT_E, IN_E), List.of("$ea", INC_V, OUT_V, IN_V),
                        List.of("$va", ADJ_V, OUT, IN)))
                    rules.add(graphTraversal(sum.get(0), graphStep(sum.get(1), false)).group_(multiplicities)
                            .eq_(graphTraversal(sum.get(0)).branch_(graphStep(sum.get(2), false), graphStep(sum.get(3), false))
                                    .group_(multiplicities)));
                // each direction's edge and end steps are converses, and its adjacency composes them
                rules.add(graphConverse("$va", graphStep(OUT_E, false), "$ea", graphStep(OUT_V, false)));
                rules.add(graphConverse("$va", graphStep(IN_E, false), "$ea", graphStep(IN_V, false)));
                rules.add(graphCount("$va", "$vb", graphStep(OUT, false))
                        .eq_(graphCount("$va", "$vb", graphStep(OUT_E, false), graphStep(IN_V, false))));
                rules.add(graphCount("$va", "$vb", graphStep(IN, false))
                        .eq_(graphCount("$va", "$vb", graphStep(IN_E, false), graphStep(OUT_V, false))));
                Stream.of(OUT_E, IN_E).forEach(role -> rules.add(graphSort("$va", role, "$E")));
                Stream.of(OUT_V, IN_V).forEach(role -> rules.add(graphSort("$ea", role, "$V")));
                Stream.of(OUT, IN).forEach(role -> rules.add(graphSort("$va", role, "$V")));
            }
            case labeled_incidence -> {
                // an edge has exactly one label, of the label sort
                rules.add(graphTraversal("$ea", graphStep(LABEL, false)).count_().eq_(jnt(1)));
                rules.add(graphSort("$ea", LABEL, "$L"));
                // an edge step called with a label keeps the edges that carry it
                for (final String role : List.of(OUT_E, IN_E, INC_E))
                    rules.add(graphCount("$va", "$ea", graphStep(role, true))
                            .eq_(graphCount("$va", "$ea", graphStep(role, false), is_(graphLabeled()).tryToInst().asInst())));
                // an edge's end steps return its ends only when it carries the label
                for (final String role : List.of(OUT_V, IN_V, INC_V))
                    rules.add(graphTraversal("$ea", graphStep(role, true)).group_(multiplicities)
                            .eq_(graphTraversal("$ea", is_(graphLabeled()).tryToInst().asInst(), graphStep(role, false))
                                    .group_(multiplicities)));
                // adjacency follows the matching edges
                rules.add(graphCount("$va", "$vb", graphStep(OUT, true))
                        .eq_(graphCount("$va", "$vb", graphStep(OUT_E, true), graphStep(IN_V, false))));
                rules.add(graphCount("$va", "$vb", graphStep(IN, true))
                        .eq_(graphCount("$va", "$vb", graphStep(IN_E, true), graphStep(OUT_V, false))));
                rules.add(graphTraversal("$va", graphStep(ADJ_V, true)).group_(multiplicities)
                        .eq_(graphTraversal("$va").branch_(graphStep(OUT, true), graphStep(IN, true)).group_(multiplicities)));
            }
            case boolean_adjacency -> rules.add(graphCount("$va", "$vb", graphStep(OUT, false)).lte_(jnt(1)));
            default -> throw MTronException.of("%s is no graph law", law);
        }
        return rules;
    }

    /**
     * A role's step, called with the label {@code $l} when labeled.
     */
    private static Inst graphStep(final String role, final boolean labeled) {
        return instB(f("$" + role), labeled ? lst(from_(f("$l")).tryToInst()) : lst());
    }

    private static <F extends mFluent<F>> F graphTraversal(final String start, final Inst... steps) {
        final F traversal = from_(f(start));
        for (final Inst step : steps)
            traversal.addInst(step);
        return traversal;
    }

    /**
     * How many times the target sample is among a traversal's results, each result compared by its identity: equal to
     * the target, and at the target's address, 0 standing for the address of an element that has none. eq compares a
     * relation's or a record's facts, never its address, so two parallel edges, or two vertices with one record, are
     * equal and still two elements.
     */
    private static <F extends mFluent<F>> F graphCount(final String start, final String target, final Inst... steps) {
        final F traversal = graphTraversal(start, steps);
        traversal.is_(eq_(from_(f(target)).tryToInst()))
                .is_(vid_().else_(jnt(0)).eq_(from_(f(target)).vid_().else_(jnt(0)).tryToInst()).tryToInst())
                .count_();
        return traversal;
    }

    private static Code graphConverse(final String start, final Inst forward, final String end, final Inst reverse) {
        final mFluent<?> count = graphCount(start, end, forward);
        count.eq_(graphCount(end, start, reverse));
        return count;
    }

    /**
     * Each result of a role's step is of its sort: as many results test true against the sort's carrier as the step
     * returns. Each result is tested where the step hands it on, so the test meets the result's own type.
     */
    private static Code graphSort(final String start, final String role, final String carrier) {
        final mFluent<?> sorted = graphTraversal(start, graphStep(role, false));
        sorted.addInst(instB(TEST_INST_TID, lst(from_(f(carrier)).tryToInst())));
        sorted.is_(eq_(bool(true)));
        sorted.count_();
        sorted.eq_(graphTraversal(start, graphStep(role, false)).count_());
        return sorted;
    }

    /**
     * Whether an edge carries the label {@code $l}.
     */
    private static Call graphLabeled() {
        return MCode.code(List.of(graphStep(LABEL, false), eq_(from_(f("$l")).tryToInst()).tryToInst().asInst()));
    }

    private static Code ruleTerm(final Call left, final fURI instruction, final Call right) {
        final List<Inst> term = new ArrayList<>(left.insts());
        term.add(instB(instruction, lst(right.tryToInst())));
        return MCode.code(term);
    }

    public static Rec posetRules() {
        final Call a = from_(f("$a")), b = from_(f("$b"));
        final Code x = from_(f("$order")).apply_(a), y = from_(f("$order")).apply_(b);
        final List<Obj> rules = new ArrayList<>(List.of(ruleTerm(x, LTE_INST_TID, x), ruleTerm(x, GTE_INST_TID, x),
                from_(f("$order")).apply_(a).lt_(x).eq_(bool(false)),
                from_(f("$order")).apply_(a).gt_(x).eq_(bool(false))));
        for (final String role : List.of(LEQ, GEQ)) {
            final fURI op = f("$" + role);
            rules.addAll(partialOrderMotifs((lhs, rhs) -> ruleTerm(lhs, op, rhs)).lstValue());
            rules.add(ruleTerm(ruleTerm(a, op, b), EQ_INST_TID, ruleTerm(x, LEQ.equals(role) ? LTE_INST_TID : GTE_INST_TID, y)));
        }
        rules.add(ruleTerm(ruleTerm(a, f("$leq"), b), EQ_INST_TID, ruleTerm(b, f("$geq"), a)));
        return rec(uri(Law.poset.name()), lst(rules));
    }

    public static Rec semilatticeRules() {
        final Map<Obj, Obj> rules = monoidRules();
        rules.remove(uri(Law.unit.name()));
        rules.putAll(commutativeRules().jvm());
        final Call a = from_(f("$a"));
        rules.put(uri(Law.idempotent.name()), lst(ruleTerm(ruleTerm(a, f("$op"), a), EQ_INST_TID, a)));
        return rec(rules);
    }

    private static Lst partialOrderMotifs(final BiFunction<Call, Call, Code> relation) {
        final Call a = from_(f("$a")), b = from_(f("$b")), c = from_(f("$c"));
        final Code ab = relation.apply(a, b);
        final Code chain = ruleTerm(ab, MULT_INST_TID, relation.apply(b, c));
        return lst(relation.apply(a, a),
                ruleTerm(ruleTerm(ab, MULT_INST_TID, relation.apply(b, a)), EQ_INST_TID, ruleTerm(a, EQ_INST_TID, b)),
                ruleTerm(chain, EQ_INST_TID, ruleTerm(chain, MULT_INST_TID, relation.apply(a, c))));
    }

    public static Rec actionRules() {
        final Call a = from_(f("$a")), s = from_(f("$s")), t = from_(f("$t"));
        final fURI act = f("$action");
        return rec(uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, act, from_(f("$one"))), EQ_INST_TID, a)),
                uri(Law.left_distributive.name()), lst(ruleTerm(ruleTerm(a, act, ruleTerm(s, f("$scalar_add"), t)),
                        EQ_INST_TID, ruleTerm(ruleTerm(a, act, s), f("$add"), ruleTerm(a, act, t)))));
    }

    public static Rec rightMonoidActionRules() {
        final Call a = from_(f("$a")), s = from_(f("$s")), t = from_(f("$t"));
        final fURI act = f("$" + ACTION);
        final Code as = ruleTerm(a, act, s);
        return rec(uri(Law.action.name()), lst(ruleTerm(ruleTerm(as, act, t), EQ_INST_TID,
                                                        ruleTerm(a, act, ruleTerm(s, f("$scalar_op"), t)))),
                   uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, act, from_(f("$scalar_id"))), EQ_INST_TID, a)));
    }

    public static Rec monoidActionRules() {
        final Call a = from_(f("$a")), b = from_(f("$b")), s = from_(f("$s"));
        final fURI act = f("$" + ACTION), add = f("$" + ADD);
        final Code as = ruleTerm(a, act, s);
        final Call zero = from_(f("$" + ZERO));
        return rec(uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, act, from_(f("$scalar_id"))), EQ_INST_TID,
                                                      from_(f("$one")).apply_(a))),
                   uri(Law.absorbing.name()), lst(ruleTerm(ruleTerm(zero, act, s), EQ_INST_TID, zero)),
                   uri(Law.right_distributive.name()), lst(ruleTerm(ruleTerm(ruleTerm(a, add, b), act, s), EQ_INST_TID,
                                                                    ruleTerm(as, add, ruleTerm(b, act, s)))));
    }

    public static Rec latticeOrderRules() {
        final Call a = from_(f("$a")), b = from_(f("$b"));
        final Map<Obj, Obj> rules = mutableMap(uri(Law.absorption.name()), lst(
                ruleTerm(ruleTerm(a, f("$meet"), ruleTerm(a, f("$join"), b)), EQ_INST_TID, a),
                ruleTerm(ruleTerm(a, f("$join"), ruleTerm(a, f("$meet"), b)), EQ_INST_TID, a)));
        final Code meetOrder = ruleTerm(ruleTerm(a, f("$meet"), b), EQ_INST_TID, a);
        final Code joinOrder = ruleTerm(ruleTerm(a, f("$join"), b), EQ_INST_TID, b);
        rules.put(uri(Law.poset.name()), lst(ruleTerm(meetOrder, EQ_INST_TID, joinOrder)));
        return rec(rules);
    }

    public static Rec booleanRules() {
        final Map<Obj, Obj> rules = new LinkedHashMap<>();
        final Call a = from_(f("$a")), b = from_(f("$b")), c = from_(f("$c"));
        final Inst not = instB(f("$not"), lst());
        final Code complement = from_(f("$a")).addInst(not);
        rules.put(uri(Law.involution.name()), lst(from_(f("$a")).addInst(not).addInst(not).eq_(a)));
        rules.put(uri(Law.complement.name()), lst(ruleTerm(ruleTerm(a, f("$and"), complement), EQ_INST_TID, from_(f("$zero"))),
                ruleTerm(ruleTerm(a, f("$or"), complement), EQ_INST_TID, from_(f("$one")))));
        final List<Obj> left = new ArrayList<>(), right = new ArrayList<>();
        for (final String role : List.of(AND, OR)) {
            final fURI op = f("$" + role), other = f(role.equals(AND) ? "$or" : "$and");
            final Code ac = ruleTerm(a, op, c);
            left.add(ruleTerm(ruleTerm(a, op, ruleTerm(b, other, c)), EQ_INST_TID, ruleTerm(ruleTerm(a, op, b), other, ac)));
            right.add(ruleTerm(ruleTerm(ruleTerm(a, other, b), op, c), EQ_INST_TID, ruleTerm(ac, other, ruleTerm(b, op, c))));
        }
        rules.put(uri(Law.left_distributive.name()), lst(left));
        rules.put(uri(Law.right_distributive.name()), lst(right));
        return rec(rules);
    }

    public static Rec fieldRules() {
        final Call a = from_(f("$a")), b = from_(f("$b")), zero = from_(f("$zero")), one = from_(f("$one"));
        final fURI mul = f("$mul");
        final Code inverse = from_(f("$a")).addInst(instB(f("$inv"), lst()));
        final Code reciprocal = ruleTerm(ruleTerm(a, mul, inverse), EQ_INST_TID, one);
        final Code member = ruleTerm(inverse, TEST_INST_TID.dom(ALL.maybeSome()).rng(BOOL_TID), from_(f("$A")));
        final Code nonzeroInverse = from_(f("$a")).choose_(rec(is_(eq_(zero)).tryToInst(), bool(true), id_(),
                ruleTerm(member, MULT_INST_TID, reciprocal))).rng_();
        return rec(uri(Law.commutative.name()), lst(ruleTerm(ruleTerm(a, mul, b), EQ_INST_TID, ruleTerm(b, mul, a))),
                uri(Law.unit.name()), lst(from_(f("$zero")).neq_(one)),
                uri(Law.inverse.name()), lst(nonzeroInverse));
    }

    public static Rec rigRules() {
        final Call a = from_(f("$a")), b = from_(f("$b")), c = from_(f("$c"));
        final Call zero = from_(f("$zero")), one = from_(f("$one"));
        final fURI add = f("$add"), mul = f("$mul");
        final Code abSum = ruleTerm(a, add, b), bcSum = ruleTerm(b, add, c);
        final Code ab = ruleTerm(a, mul, b), ac = ruleTerm(a, mul, c), bc = ruleTerm(b, mul, c);
        return rec(uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, add, zero), EQ_INST_TID, a),
                        ruleTerm(ruleTerm(zero, add, a), EQ_INST_TID, a),
                        ruleTerm(ruleTerm(a, mul, one), EQ_INST_TID, a),
                        ruleTerm(ruleTerm(one, mul, a), EQ_INST_TID, a)),
                uri(Law.monoidic.name()), lst(ruleTerm(ruleTerm(abSum, add, c), EQ_INST_TID, ruleTerm(a, add, bcSum)),
                        ruleTerm(ruleTerm(ab, mul, c), EQ_INST_TID, ruleTerm(a, mul, bc))),
                uri(Law.commutative.name()), lst(ruleTerm(abSum, EQ_INST_TID, ruleTerm(b, add, a))),
                // zero annihilates: a ring derives it from its additive inverses, so a rig states it
                uri(Law.absorbing.name()), lst(ruleTerm(ruleTerm(zero, mul, a), EQ_INST_TID, zero),
                        ruleTerm(ruleTerm(a, mul, zero), EQ_INST_TID, zero)),
                uri(Law.left_distributive.name()), lst(ruleTerm(ruleTerm(a, mul, bcSum), EQ_INST_TID, ruleTerm(ab, add, ac))),
                uri(Law.right_distributive.name()), lst(ruleTerm(ruleTerm(abSum, mul, c), EQ_INST_TID, ruleTerm(ac, add, bc))));
    }

    public static Rec tensorRules() {
        final Call a = from_(f("$a")).tryToInst(), b = from_(f("$b")).tryToInst();
        final Inst converse = instB(f("$converse"), lst());
        final Code aConverse = from_(f("$a")).addInst(converse);
        final Code involution = from_(f("$a")).addInst(converse).addInst(converse).eq_(a);
        final Code reversed = from_(f("$b")).addInst(converse).addInst(instB(f("$mul"), lst(aConverse)));
        final Code antiDistributive = from_(f("$a")).addInst(instB(f("$mul"), lst(b))).addInst(converse).eq_(reversed);
        return rec(uri(Law.involution.name()), lst(involution), uri(Law.anti_distributive.name()), lst(antiDistributive));
    }

    /**
     * THE POLYNOMIAL'S RULES, in its role names: expand loses nothing, as factor undoes it (injective), and its summands
     * never interfere (orthogonal): a monomial is its own one summand, and the summands of a and of b, taken together,
     * factor into a + b, like terms adding. A rule answers one boolean, so a stream of summands is gathered by factor or
     * counted; a like term's count is the carrier's to carry (uri's {@code </a/b> + </a/b>} is {@code </{2}a/b>}, one
     * summand), so a sum's summands are compared through factor, never counted
     */
    public static Rec polynomialRules() {
        final Call a = from_(f("$a")).tryToInst();
        final Inst expand = instB(f("$expand"), lst()), factor = instB(f("$factor"), lst());
        final Inst sum = instB(f("$add"), lst(from_(f("$b")).tryToInst()));
        return rec(uri(Law.injective.name()), lst(from_(f("$a")).addInst(expand).addInst(factor).eq_(a)),
                uri(Law.orthogonal.name()), lst(
                        from_(f("$a")).addInst(expand).addInst(expand).count_()
                                .eq_(from_(f("$a")).addInst(expand).count_()),
                        from_(f("$a")).branch_(expand, from_(f("$b")).addInst(expand)).addInst(factor)
                                .eq_(from_(f("$a")).addInst(sum))));
    }

    private static Inst ruleOp(final Obj argument) {
        return instB(f("$op"), lst(argument));
    }

    public static Lst magmaMotifs() {
        final Call a = from_(f("$a")).tryToInst(), b = from_(f("$b")).tryToInst();
        // Gather the result for one membership test. The carrier supplies its own cardinality.
        return lst(ruleTerm(ruleTerm(a, f("$op"), b), TEST_INST_TID.dom(ALL.any()).rng(BOOL_TID), from_(f("$A"))));
    }

    public static Map<Obj, Obj> monoidRules() {
        final Call a = from_(f("$a")).tryToInst();
        final Call b = from_(f("$b")).tryToInst();
        final Call c = from_(f("$c")).tryToInst();
        final Call id = from_(f("$id")).tryToInst();
        final Code rightUnit = from_(f("$a")).addInst(ruleOp(id)).eq_(a);
        final Code leftUnit = from_(f("$id")).addInst(ruleOp(a)).eq_(a);
        final Code bc = from_(f("$b")).addInst(ruleOp(c));
        final Code associative = from_(f("$a")).addInst(ruleOp(b)).addInst(ruleOp(c))
                .eq_(from_(f("$a")).addInst(ruleOp(bc)));
        return mutableMap(uri(Law.unit.name()), lst(rightUnit, leftUnit), uri(Law.monoidic.name()), lst(associative));
    }

    public static Rec groupRules() {
        final Call a = from_(f("$a")).tryToInst();
        final Call id = from_(f("$id")).tryToInst();
        final Inst inverse = instB(f("$inv"), lst());
        final Code rightInverse = from_(f("$a")).addInst(ruleOp(from_(f("$a")).addInst(inverse))).eq_(id);
        final Code leftInverse = from_(f("$a")).addInst(inverse).addInst(ruleOp(a)).eq_(id);
        return rec(uri(Law.inverse.name()), lst(rightInverse, leftInverse));
    }

    public static Rec commutativeRules() {
        final Code ba = from_(f("$b")).addInst(ruleOp(from_(f("$a")).tryToInst()));
        return rec(uri(Law.commutative.name()), lst(from_(f("$a")).addInst(ruleOp(from_(f("$b")).tryToInst())).eq_(ba)));
    }
}
