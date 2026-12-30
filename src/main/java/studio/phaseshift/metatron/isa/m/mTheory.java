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

import studio.phaseshift.metatron.algebra.AlgebraTemplates;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.algebra.Law.LAW_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.ALL_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.THEORY_FORM_TYPE;
import static studio.phaseshift.metatron.isa.m.mTypes.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.id_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.union_;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The algebraic theories and the forms that name their instances. Only addresses are initialized here.
 * {@link mInstSet} builds the types in order, after the types and instruction addresses their rules use.
 * {@link mTypes#declareAlgebras()} binds the roles to each carrier's operations.
 */
public final class mTheory {

    private mTheory() {
    }

    // ---------- the FOUNDATIONAL ALGEBRA VOCABULARY: the theories a type models ----------
    // These live with the instruction set, not with the category: the category is OPTIONAL (mounted only by
    // importing /m/math/cat), while a type's algebra is a fact about the type. The category renders them
    // (object::T>>theory, morphism::T.law); it does not own them.
    public static final fURI THEORY_TID = M_ISA_TID.extend("theory");
    public static final fURI RING_THEORY_TID = THEORY_TID.extend("ring_theory");
    public static final fURI GROUP_THEORY_TID = THEORY_TID.extend("group_theory");
    public static final fURI COMMUTATIVE_GROUP_THEORY_TID = THEORY_TID.extend("commutative_group_theory");
    public static final fURI MAGMA_THEORY_TID = THEORY_TID.extend("magma_theory");
    public static final fURI MONOID_THEORY_TID = THEORY_TID.extend("monoid_theory");
    public static final fURI COMMUTATIVE_MONOID_THEORY_TID = THEORY_TID.extend("commutative_monoid_theory");
    public static final fURI FIELD_THEORY_TID = THEORY_TID.extend("field_theory");
    public static final fURI RIG_THEORY_TID = THEORY_TID.extend("rig_theory");
    public static final fURI BOOLEAN_THEORY_TID = THEORY_TID.extend("boolean_theory");
    public static final fURI LATTICE_THEORY_TID = THEORY_TID.extend("lattice_theory");
    public static final fURI BOUNDED_LATTICE_THEORY_TID = THEORY_TID.extend("bounded_lattice_theory");
    public static final fURI SEMILATTICE_THEORY_TID = THEORY_TID.extend("semilattice_theory");
    public static final fURI NEAR_RING_THEORY_TID = THEORY_TID.extend("near_ring_theory");
    public static final fURI POSET_THEORY_TID = THEORY_TID.extend("poset_theory");
    public static final fURI GRAPH_THEORY_TID = THEORY_TID.extend("graph_theory");
    public static final fURI DIRECTED_GRAPH_THEORY_TID = THEORY_TID.extend("directed_graph_theory");
    public static final fURI DIRECTED_LABELED_GRAPH_THEORY_TID = THEORY_TID.extend("directed_labeled_graph_theory");
    public static final fURI BOOLEAN_GRAPH_THEORY_TID = THEORY_TID.extend("boolean_graph_theory");
    public static final fURI TENSOR_THEORY_TID = THEORY_TID.extend("tensor_theory");
    public static final fURI POLYNOMIAL_THEORY_TID = THEORY_TID.extend("polynomial_theory");
    public static final fURI ACTION_THEORY_TID = THEORY_TID.extend("action_theory");
    public static final fURI RIGHT_MONOID_ACTION_THEORY_TID = THEORY_TID.extend("right_monoid_action_theory");
    public static final fURI MONOID_ACTION_THEORY_TID = THEORY_TID.extend("monoid_action_theory");
    public static final fURI THEORY_FORM_TID = M_ISA_TID.extend("theory_form");
    // THE THEORY FORMS (theory_form::T), the keys of a type's theory block: a theory's own name, or add_/mul_ and a
    // one-op theory's name. A second structure over the same sum is keyed by its operation's family and its theory's
    // name (Marko, 2026-12-11): uri's shuffle is a second product beside mult, its ring shuffle_ring. Every declaration
    // and every reader keys by these, never by a string literal
    public static final fURI RING_FORM = f("ring");
    public static final fURI RING_FORM_A = f("ring_a");
    public static final fURI RING_FORM_B = f("ring_b");
    public static final fURI FIELD_FORM = f("field");
    public static final fURI RIG_FORM = f("rig");
    public static final fURI BOOLEAN_FORM = f("boolean");
    public static final fURI LATTICE_FORM = f("lattice");
    public static final fURI NEAR_RING_FORM = f("near_ring");
    public static final fURI POSET_FORM = f("poset");
    public static final fURI ADD_GROUP_FORM = f("add_group");
    public static final fURI MUL_GROUP_FORM = f("mul_group");
    public static final fURI ADD_MONOID_FORM = f("add_monoid");
    public static final fURI MUL_MONOID_FORM = f("mul_monoid");
    public static final fURI ADD_COMMUTATIVE_MONOID_FORM = f("add_commutative_monoid");
    public static final fURI MUL_COMMUTATIVE_MONOID_FORM = f("mul_commutative_monoid");
    public static final fURI ADD_SEMILATTICE_FORM = f("add_semilattice");
    public static final fURI MUL_SEMILATTICE_FORM = f("mul_semilattice");
    public static final fURI FREE_GROUPOID_FORM = f("free_groupoid");
    public static final fURI GRAPH_FORM = f("graph");
    public static final fURI TENSOR_FORM = f("tensor");
    public static final fURI POLYNOMIAL_FORM = f("polynomial");
    public static final fURI ACTION_FORM = f("action");
    public static final fURI RIGHT_MONOID_ACTION_FORM = f("right_monoid_action");
    public static final fURI MONOID_ACTION_FORM = f("monoid_action");
    public static final fURI MONOID_ACTION_FORM_A = f("monoid_action_a");
    public static final fURI MONOID_ACTION_FORM_B = f("monoid_action_b");
    public static final fURI SHUFFLE_RIG_FORM = f("shuffle_rig");
    public static final fURI SHUFFLE_RING_FORM = f("shuffle_ring");
    public static final fURI SHUFFLE_MONOID_FORM = f("shuffle_monoid");
    public static final fURI SHUFFLE_COMMUTATIVE_MONOID_FORM = f("shuffle_commutative_monoid");
    public static final fURI HADAMARD_RING_FORM = f("hadamard_ring");
    public static final fURI HADAMARD_COMMUTATIVE_MONOID_FORM = f("hadamard_commutative_monoid");

    /**
     * THE ALGEBRAIC THEORIES ARE /m's (Marko, 2026-11-08): the core types declare their algebras over them (int's ring,
     * add_group, …), and every instruction set inherits them for its own types; the category instruction set keeps
     * category theory (adjunctions, pullbacks, products, …). A theory is a named tuple of roles (role => op or element),
     * and {@code theory::T} is their nominal super-type.
     * <p>
     * A THEORY'S LAWS AND RULES ARE ITS OWN DATA (Marko, 2026-11-08). {@code ?decq} holds what is declared ABOUT a type
     * (int's algebras, an instruction's claims), but a theory is itself data about types, so what it uses to do its job
     * sits in its definition beside its roles: the roles are its fields (templates), its {@code rewrite} rules its methods
     * (what to do with those templates), and its {@code law} battery the process laws an instance of it entails. Both
     * are the theory's, never an instance's, so they sit under optional keys no instance carries ({@code MObj} checks a
     * theory instance built at runtime against its theory). The batteries, each defensible on its own terms:
     * <ul>
     *   <li>MONOID — an associative operation with an identity: {@code monoidic} + {@code unit}; its identity drops out,
     *       {@code op(id) ⇝ ε}.</li>
     *   <li>COMMUTATIVE_MONOID — the monoid's laws plus {@code commutative}: lst under concatenation is not one (append is
     *       ordered), rec under deep merge is (merge is keyed).</li>
     *   <li>GROUP — a monoid with inverses: those two + {@code inverse} ({@code a·a⁻¹ = a⁻¹·a = id}).</li>
     *   <li>RING — an abelian additive group and a multiplicative monoid distributing over it. The battery is FLAT — a law
     *       is not attributed to a role — so a type-level analysis answers {@code commutative}, the +'s law,
     *       uncheckable on the operation a ring binds as its mul (rec's traversal join), while an operation another instance
     *       binds as its op (code's compose, under mul_monoid) is held to all of it.</li>
     *   <li>FIELD — a commutative ring whose non-zero elements are a multiplicative group: the ring's laws, the extra
     *       structure being the {@code inv} role.</li>
     *   <li>RIG — monoids with distributivity and an absorbing zero, {@code absorbing} ({@code 0·a = a·0 = 0}), which
     *       only additive inverses derive, so the rig states it; no {@code inverse} (a ring adds it), and no
     *       {@code idempotent} (nat is a rig and is not idempotent).</li>
     *   <li>BOOLEAN — a complemented distributive lattice: commutative idempotent monoids, distributivity,
     *       {@code involution} for the complement and {@code complement} for {@code b∧¬b = ⊥}, {@code b∨¬b = ⊤}.</li>
     *   <li>LATTICE / SEMILATTICE — join and meet are each an idempotent commutative monoid.</li>
     *   <li>NEAR_RING — one-sided distributivity only; its signature declares no identity and no inverse, and
     *       {@code semi_right_distributive} is an instruction claim about reducers (Thm 19), not an axiom (Thm 18).</li>
     *   <li>POSET — {@code poset}: the carrier is ordered, and its comparisons are the order's. Its one role, {@code order},
     *       is a projection, not an operation, so the law is judged over the type (AlgebraTool's poset handler), never
     *       over one instruction. The order it states, {@code x ≤ y ⇔ order(x) ≤ order(y)}, is a preorder whose ties
     *       are what the projection merges, and its image is the partial order.</li>
     *   <li>ACTION — two-sorted, scalars acting on a carrier: {@code action} ({@code (x·s)·t = x·(st)}),
     *       {@code unit} ({@code x·1 = x}), {@code absorbing} ({@code 0·s = 0}), and distributivity on both sides, over
     *       the carrier's sum and over the scalars'. No {@code monoidic}: the action is no operation of one carrier.</li>
     *   <li>RIGHT_MONOID_ACTION — a monoid acts on a set X. Its identity fixes each x and its product
     *       composes successive actions in execution order. X needs no addition or zero.</li>
     *   <li>MONOID_ACTION — the ACTION with no sum of scalars: {@code action} ({@code (x·s)·t = x·(s∘t)}, the
     *       product the op of the scalars' monoid its {@code monoid} role names by form), {@code unit},
     *       {@code absorbing}, and distributivity over the carrier's sum alone. Its {@code one} is of the carrier, the
     *       identity function the identity scalar (the monoid's {@code id}) acts as. uri's rotation is one: the integers
     *       act through their {@code add_monoid}, and {@code id()} is its one.</li>
     * </ul>
     */
    static Type theoryType() {
        return TypeBuilder.build().tid(REC_TID).vid(THEORY_TID,
                        "the nominal super-type of the algebraic theories: a theory names its operations by role, e.g. \\(\\mathrm{ring} \\mapsto \\{\\mathrm{add}, \\mathrm{mul}, \\mathrm{zero}, \\mathrm{one}\\}\\)")
                .isaPredicate(rec(uri(LAW).maybe().asUri(), T(LST_TID.poly(LAW_TID.s(cInt.C_SOME))),
                        uri(THEORY).maybe(), rec(URI_TYPE, REC_TYPE), uri("sort").maybe(), LST_TYPE, uri(RULE).maybe(), rec(URI_TYPE, LST_TYPE))).create();
    }

    // A THEORY'S LAW BATTERY AND ITS REWRITE RULES ARE THE THEORY'S OWN DATA: an instance rec carries the theory's
    // roles (e.g. add/mul/zero/one) and never its `law` or `rewrite` slots, so those keys are OPTIONAL in the structure an
    // instance is held to. The battery is read from the type (TheoryHelper.stated), never matched against the value.
    static Type ringTheoryType() {
        return TypeBuilder.build().tid(RIG_THEORY_TID).vid(RING_THEORY_TID,
                        "the theory of rings \\(\\langle R, +, \\cdot, 0, 1 \\rangle\\): \\(+\\) an abelian group, \\(\\cdot\\) a monoid, distributive on both sides: \\(a \\cdot (b + c) = a \\cdot b + a \\cdot c\\) and \\((a + b) \\cdot c = a \\cdot c + b \\cdot c\\)")
                .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                        uri(LAW).maybe(),
                        laws(Law.inverse), uri(THEORY).maybe(),
                        rec(uri(ADD_GROUP_FORM), rec(uri(TYPE), uri(COMMUTATIVE_GROUP_THEORY_TID), uri(ROLE),
                                rec(uri(OP), uri(ADD), uri(ID), uri(ZERO), uri(INV), lst(uri(ADD_GROUP_FORM), uri(INV))))))).create();
    }

    static Type groupTheoryType() {
        return TypeBuilder.build().tid(MONOID_THEORY_TID).vid(GROUP_THEORY_TID,
                        "the theory of groups \\(\\langle G, \\cdot, 1, {}^{-1} \\rangle\\): \\(g \\cdot g^{-1} = g^{-1} \\cdot g = 1\\)")
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(INV), INST_TYPE, uri(LAW).maybe(),
                        laws(Law.inverse),
                        uri(RULE).maybe(), AlgebraTemplates.groupRules(),
                        // an element and its inverse cancel on either side, a·a⁻¹ = 1 and a⁻¹·a = 1, in the theory's own
                        // role names over a named operand: op(inv(a)) binds the instruction DEFINED that way (minus ≡
                        // plus∘neg, div ≡ mult∘inv), so int's add_group gives plus(a)·minus(a) and minus(a)·plus(a)
                        uri(REWRITE).maybe(), lst(rec(MCode.code(List.of(instB(f(OP), lst(T(ALL, f("a"), null, null))),
                                        instB(f(OP), lst(instB(f(INV), lst(T(ALL, f("a"), null, null))))))),
                                MCode.code(List.<Inst>of())), rec(MCode.code(
                                List.of(instB(f(OP), lst(instB(f(INV), lst(T(ALL, f("a"), null, null))))),
                                        instB(f(OP), lst(T(ALL, f("a"), null, null))))), MCode.code(List.<Inst>of())))))
                .create();
    }

    static Type magmaTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID)
                .vid(MAGMA_THEORY_TID, "a binary operation with exactly one result in its carrier")
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(LAW).maybe(), laws(Law.magmadic),
                        uri(RULE).maybe(), rec(uri(Law.magmadic.name()), AlgebraTemplates.magmaMotifs()))).create();
    }

    static Type monoidTheoryType() {
        return TypeBuilder.build().tid(MAGMA_THEORY_TID).vid(MONOID_THEORY_TID,
                        "the theory of monoids \\(\\langle M, \\cdot, 1 \\rangle\\): \\(m \\cdot 1 = 1 \\cdot m = m\\) and \\((m \\cdot n) \\cdot p = m \\cdot (n \\cdot p)\\)")
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(LAW).maybe(), laws(Law.monoidic, Law.unit),
                        uri(RULE).maybe(), rec(AlgebraTemplates.monoidRules()),
                        // the monoid's identity drops out, op(id) ⇝ ε, in the theory's own role names: every monoid
                        // instance binds op and id (Law.Helper.bind)
                        uri(REWRITE).maybe(),
                        lst(rec(MCode.code(List.of(instB(f(OP), lst(uri(ID))))), MCode.code(List.<Inst>of()))))).create();
    }

    static Type commutativeMonoidTheoryType() {
        return TypeBuilder.build().tid(MONOID_THEORY_TID)
                .vid(COMMUTATIVE_MONOID_THEORY_TID,
                        "the theory of commutative monoids \\(\\langle M, \\cdot, 1 \\rangle\\): a monoid whose operation commutes, \\(m \\cdot n = n \\cdot m\\)")
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(LAW).maybe(),
                        laws(Law.commutative), uri(RULE).maybe(), AlgebraTemplates.commutativeRules())).create();
    }

    static Type commutativeGroupTheoryType() {
        return TypeBuilder.build().tid(GROUP_THEORY_TID)
                .vid(COMMUTATIVE_GROUP_THEORY_TID, "a group whose operation commutes")
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(INV), INST_TYPE,
                        uri(LAW).maybe(), laws(Law.commutative), uri(RULE).maybe(), AlgebraTemplates.commutativeRules())).create();
    }

    static Type fieldTheoryType() {
        return TypeBuilder.build().tid(RING_THEORY_TID).vid(FIELD_THEORY_TID,
                        "the theory of fields \\(\\langle F, +, \\cdot, 0, 1, {}^{-1} \\rangle\\): a commutative ring where every non-\\(0\\) element has a multiplicative inverse, \\(x \\cdot x^{-1} = 1\\)")
                .isaPredicate(
                        rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE, uri(INV),
                                INST_TYPE, uri(LAW).maybe(),
                                laws(Law.commutative, Law.unit, Law.inverse), uri(RULE).maybe(), AlgebraTemplates.fieldRules())).create();
    }

    static Type rigTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(RIG_THEORY_TID,
                        "the theory of rigs (semirings) \\(\\langle S, +, \\cdot, 0, 1 \\rangle\\): a commutative additive monoid and a multiplicative monoid, with \\(\\cdot\\) distributive over \\(+\\) and \\(0\\) absorbing, \\(0 \\cdot a = a \\cdot 0 = 0\\); additive inverses are not required")
                .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                        uri(LAW).maybe(),
                        laws(Law.monoidic, Law.unit, Law.commutative, Law.absorbing, Law.left_distributive,
                                Law.right_distributive),
                        uri(RULE).maybe(), AlgebraTemplates.rigRules()))
                .create();
    }

    static Type booleanTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(BOOLEAN_THEORY_TID,
                        "the theory of Boolean algebras \\(\\langle B, \\lor, \\land, \\lnot, 0, 1 \\rangle\\): a complemented distributive lattice, \\(b \\lor \\lnot b = 1\\) and \\(b \\land \\lnot b = 0\\)")
                .isaPredicate(
                        rec(uri(OR), INST_TYPE, uri(AND), INST_TYPE, uri(NOT), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE),
                                ALL_TYPE, uri(LAW).maybe(),
                                laws(Law.monoidic, Law.unit, Law.commutative, Law.idempotent, Law.involution,
                                        Law.complement, Law.absorption, Law.left_distributive, Law.right_distributive), uri(RULE).maybe(), AlgebraTemplates.booleanRules(),
                                uri(THEORY).maybe(), rec(uri("and_magma"), magmaBinding(AND), uri("or_magma"), magmaBinding(OR),
                                        uri("bounded_lattice"), rec(uri(TYPE), uri(BOUNDED_LATTICE_THEORY_TID), uri(ROLE),
                                                rec(uri(MEET), uri(AND), uri(JOIN), uri(OR), uri(TOP), uri(ONE), uri(BOTTOM), uri(ZERO)))))).create();
    }

    static Type latticeTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(LATTICE_THEORY_TID,
                        "a lattice has a meet and a join, each associative, commutative and idempotent, with both absorption identities")
                .isaPredicate(rec(uri(MEET), INST_TYPE, uri(JOIN), INST_TYPE, uri(BOTTOM).maybe(), ALL_TYPE, uri(TOP).maybe(), ALL_TYPE,
                        uri(LAW).maybe(), laws(Law.monoidic, Law.commutative, Law.idempotent, Law.absorption, Law.poset),
                        uri(RULE).maybe(), AlgebraTemplates.latticeOrderRules(),
                        uri(THEORY).maybe(), rec(uri("meet_semilattice"), semilatticeBinding(MEET, TOP),
                                uri("join_semilattice"), semilatticeBinding(JOIN, BOTTOM)))).create();
    }

    static Type boundedLatticeTheoryType() {
        return TypeBuilder.build().tid(LATTICE_THEORY_TID).vid(BOUNDED_LATTICE_THEORY_TID,
                        "a lattice with a greatest element (the meet identity) and a least element (the join identity)")
                .isaPredicate(rec(uri(MEET), INST_TYPE, uri(JOIN), INST_TYPE, uri(TOP), ALL_TYPE, uri(BOTTOM), ALL_TYPE,
                        uri(LAW).maybe(), laws(Law.unit))).create();
    }

    static Type semilatticeTheoryType() {
        return TypeBuilder.build().tid(MAGMA_THEORY_TID).vid(SEMILATTICE_THEORY_TID,
                        "an associative, commutative, idempotent operation, with an identity when one is supplied")
                .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID).maybe(), ALL_TYPE, uri("join_order").maybe(), BOOL_TYPE, uri(LAW).maybe(),
                        laws(Law.monoidic, Law.commutative, Law.idempotent, Law.poset), uri(RULE).maybe(), AlgebraTemplates.semilatticeRules(),
                        uri(THEORY).maybe(), rec(uri("commutative_monoid").maybe().asUri(), rec(uri(TYPE), uri(COMMUTATIVE_MONOID_THEORY_TID),
                                        uri(ROLE), rec(uri(OP), uri(OP), uri(ID), uri(ID))),
                                uri("poset"), rec(uri(TYPE), uri(POSET_THEORY_TID), uri(ROLE),
                                        rec(uri(LEQ), orderBinding(LEQ), uri(GEQ), orderBinding(GEQ)))))).create();
    }

    static Type nearRingTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(NEAR_RING_THEORY_TID,
                        "the theory of near-rings \\(\\langle N, +, \\cdot, 0 \\rangle\\): \\(+\\) a group, \\(\\cdot\\) a semigroup, one-sided distributivity, no multiplicative \\(1\\) (reserved for barrier types)")
                .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(LAW).maybe(),
                        laws(Law.monoidic, Law.left_distributive))).create();
    }

    // A TYPE STATES ITS ORDER ONCE (Marko, 2026-12-02): its order role is the projection the comparator reads
    // (CommonUtil.ObjComparator), so gt/gte/lt/lte and order/kmerge/sup/inf compare any type that declares one, and a
    // type that declares none cannot be compared. A projection that merges objs orders them as equals: two zones'
    // written forms of one instant are each at least the other
    static Type posetTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(POSET_THEORY_TID,
                        "a partial order given by binary leq or geq predicates, or by a unary order projection for the comparator")
                .isaPredicate(rec(uri(ORDER).maybe().asUri(), INST_TYPE, uri(LEQ).maybe(), INST_TYPE, uri(GEQ).maybe(), INST_TYPE,
                        uri(LAW).maybe(), laws(Law.poset), uri(RULE).maybe(), AlgebraTemplates.posetRules())).create();
    }

    // THE GRAPH THEORIES ARE VERTEX/EDGE DISTINCTIONS (Marko, 2026-12-28: "all graph_theories will be vertex/edge
    // distinctions. they have to be"): two sorts, vertices V and edges E, and a labeled graph's labels L, so no role
    // works on both sorts. Every edge has two ends, so no theory states its arity; the root assumes no direction ("we
    // can't assume directed in graph_theory"), and the hierarchy is a simple one ("hopefully we can simplify our
    // graph_theory hierarchy (its a bit over the top)" ... "okay. I like it."): graph_theory > directed_graph_theory, and
    // directed_labeled_graph_theory and boolean_graph_theory each refine the directed one
    static Type graphTheoryType() {
        return graphTheory(THEORY_TID, GRAPH_THEORY_TID,
                "the theory of graphs over two sorts, vertices and edges, every edge joining two vertices in no stated direction, a loop its one vertex twice: adjV returns a vertex's adjacent vertices, incE its incident edges and incV an edge's incident vertices. incE and incV are converses, counting multiplicity, so a loop is incident twice, and a vertex's adjacent vertices are its incident edges' incident vertices, the vertex itself once less for each incident edge",
                Law.incidence);
    }

    static Type directedGraphTheoryType() {
        return graphTheory(GRAPH_THEORY_TID, DIRECTED_GRAPH_THEORY_TID,
                "a graph whose every edge has one tail and one head: outE and inE return a vertex's out-edges and in-edges, outV and inV an edge's tail and head, and out and in a vertex's out-adjacent and in-adjacent vertices. The graph's steps are their sums, incE = outE + inE, incV = outV + inV and adjV = out + in, each direction's edge and end steps are converses, and out composes outE then inV, in composes inE then outV",
                Law.directed_incidence);
    }

    static Type directedLabeledGraphTheoryType() {
        return graphTheory(DIRECTED_GRAPH_THEORY_TID, DIRECTED_LABELED_GRAPH_THEORY_TID,
                "a directed graph whose every edge has exactly one label, label, of a third sort. Every step takes zero or more labels, none meaning every edge: an edge step keeps the edges that carry one of them, an edge's end steps return its ends only when it carries one, and out, in and adjV follow the matching edges",
                Law.labeled_incidence);
    }

    static Type booleanGraphTheoryType() {
        return graphTheory(DIRECTED_GRAPH_THEORY_TID, BOOLEAN_GRAPH_THEORY_TID,
                "a directed graph with at most one edge for each ordered pair of vertices",
                Law.boolean_adjacency);
    }

    // A tensor product retains each intermediate vertex of a composed traversal.
    static Type tensorTheoryType() {
        return TypeBuilder.build().tid(RIG_THEORY_TID).vid(TENSOR_THEORY_TID,
                        "the theory of traversal tensors \\(\\langle T, +, \\cdot, 0, 1, {}^{\\top} \\rangle\\): an involutive rig whose product keeps the traversals it composes, the join vertex staying in the traversal, \\([a \\Rightarrow b] \\cdot [b \\Rightarrow c] = [a \\Rightarrow b \\Rightarrow c]\\), where a relation's keeps only their ends; \\(+\\) the union, \\(1\\) the diagonal, and \\({}^{\\top}\\) the converse, which reverses every traversal, \\(T^{\\top\\top} = T\\) and \\((S \\cdot T)^{\\top} = T^{\\top} \\cdot S^{\\top}\\)")
                .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                        uri(CONVERSE), INST_TYPE, uri(LAW).maybe(),
                        laws(Law.involution, Law.anti_distributive), uri(RULE).maybe(), AlgebraTemplates.tensorRules())).create();
    }

    // THE POLYNOMIAL THEORY (Marko, 2026-12-17: "single_polynomial -< a 'sum' of monomials >- single_polynomial") is a
    // ring whose summands are orthogonal (Marko, 2026-12-18: "if you have a ring with orthogonal summands, then you have
    // an instance of polynomial_theory"). Its roles take algebra's names, as add and mul do (Marko: "whatever the algebra
    // names are"): expand, the split instruction (-<), multiplies a polynomial out into the stream of its monomials, and
    // factor, the merge instruction (>-), or sum() for a lst, whose >- spills its slots, its inverse ("The inverse of
    // expansion is factoring"), gathers such a stream
    // back into one polynomial, common factors pulled out (x/a + x/b is x/{a,b}) and like terms added, each in its own
    // carrier. Its laws beyond the ring's are injective, as factor undoes expand, and orthogonal, as its summands never
    // interfere, each stated in the theory's role names (polynomialRules) and judged by them (AlgebraTool.polynomial)
    static Type polynomialTheoryType() {
        return TypeBuilder.build().tid(RING_THEORY_TID).vid(POLYNOMIAL_THEORY_TID,
                        "the theory of polynomials \\(\\langle P, +, \\cdot, 0, 1, \\mathrm{expand}, \\mathrm{factor} \\rangle\\): a ring whose summands are orthogonal, expand multiplying a polynomial out into its monomials and factor, its inverse, gathering them into one polynomial, common factors pulled out: \\(\\mathrm{factor}(\\mathrm{expand}(p)) = p\\), a monomial is its own one summand, and the summands of \\(p + q\\) are those of \\(p\\) and of \\(q\\), like terms adding")
                .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                        uri(EXPAND), INST_TYPE, uri(FACTOR), INST_TYPE, uri(LAW).maybe(),
                        laws(Law.injective, Law.orthogonal), uri(RULE).maybe(), AlgebraTemplates.polynomialRules())).create();
    }

    // THE ACTION THEORY (Marko, 2026-12-10) is two-sorted, the first theory that is: scalars with a sum of their own act
    // on a carrier by additive maps, as a semiring does on a semimodule (a monoid action keeps no sum of scalars, the
    // monoid action theory beside it). Its roles are the action, the carrier's
    // sum and zero, and the scalars' one; its laws are the action's (the scalars' product read through the action), its
    // unit, the zero it absorbs, and its distributivity on both sides, over the carrier's sum and over the scalars'. uri
    // declares it, its masks acting on its data (select?uri<=uri[lst], Uri.Helper.select), and AlgebraTool judges it over
    // the carrier's two elements and two scalars of the sort the action's argument declares
    static Type actionTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(ACTION_THEORY_TID,
                        "the theory of semimodule actions \\(\\langle X, S, \\cdot, +, 0, 1 \\rangle\\): scalars \\(S\\), a monoid with a sum of its own, acting on \\(X\\) by additive maps, \\(x \\cdot 1 = x\\), \\((x \\cdot s) \\cdot t = x \\cdot (st)\\), \\((x + y) \\cdot s = x \\cdot s + y \\cdot s\\), \\(x \\cdot (s + t) = x \\cdot s + x \\cdot t\\) and \\(0 \\cdot s = 0\\)")
                .isaPredicate(rec(uri(ACTION), INST_TYPE, uri(ADD), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                        uri(MONOID).maybe(), URI_TYPE, uri("scalar_add"), INST_TYPE,
                        uri("sort").maybe(), lst(lst(uri("X"), uri("a"), uri("b")), lst(uri("S"), uri("s"), uri("t"))),
                        uri(LAW).maybe(), laws(Law.action, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive),
                        uri(RULE).maybe(), AlgebraTemplates.actionRules(), uri(THEORY).maybe(), rec(uri("monoid_action"),
                                rec(uri(TYPE), uri(MONOID_ACTION_THEORY_TID), uri(ROLE),
                                        rec(uri(MONOID), uri(MONOID), uri(ACTION), uri(ACTION), uri(ADD), uri(ADD),
                                                uri(ZERO), uri(ZERO), uri(ONE), instLambda("carrier_identity", REC_TID, INST_TID,
                                                        (instance, factory) -> id_().tryToInst())))))).create();
    }

    /**
     * A GRAPH THEORY OVER ITS SORTS (Marko, 2026-12-28): vertices V and edges E, each a carrier with samples of its own
     * ({@code va} and {@code vb} vertices, {@code ea} an edge), and a labeled graph's labels L ({@code l}). A refinement
     * holds every role of the theories it refines and states its own law, so a verify runs its rules and theirs
     * ({@link TheoryHelper#rules}).
     */
    private static Type graphTheory(final fURI parent, final fURI address, final String description, final Law law) {
        final Map<Obj, Obj> roles = new LinkedHashMap<>();
        Stream.of(ADJ_V, INC_E, INC_V).forEach(role -> roles.put(uri(role), INST_TYPE));
        if (Law.incidence != law)
            Stream.of(OUT_E, IN_E, OUT_V, IN_V, OUT, IN).forEach(role -> roles.put(uri(role), INST_TYPE));
        if (Law.labeled_incidence == law)
            roles.put(uri(LABEL), INST_TYPE);
        roles.put(uri(LAW).maybe(), laws(law));
        final Lst vertices = lst(uri("V"), uri("va"), uri("vb")), edges = lst(uri("E"), uri("ea"));
        if (Law.incidence == law)
            roles.put(uri("sort").maybe(), lst(vertices, edges));
        if (Law.labeled_incidence == law)
            roles.put(uri("sort").maybe(), lst(vertices, edges, lst(uri("L"), uri("l"))));
        roles.put(uri(RULE).maybe(), rec(uri(law.name()), lst(AlgebraTemplates.graphRules(law))));
        return TypeBuilder.build().tid(parent).vid(address, description).isaPredicate(rec(roles)).create();
    }

    private static Rec magmaBinding(final String operation) {
        return rec(uri(TYPE), uri(MAGMA_THEORY_TID), uri(ROLE), rec(uri(OP), uri(operation)));
    }

    private static Rec semilatticeBinding(final String operation, final String identity) {
        return rec(uri(TYPE), uri(SEMILATTICE_THEORY_TID), uri(ROLE), rec(uri(OP), uri(operation), uri(ID).maybe(), uri(identity),
                uri("join_order"), bool(JOIN.equals(operation))));
    }

    private static Inst orderBinding(final String comparison) {
        return instLambda("semilattice_" + comparison, REC_TID, INST_TID, (instance, factory) -> {
            final boolean joinOrder = bool(true).equals(instance.asRec().at(uri("join_order")));
            final boolean equalsLeft = LEQ.equals(comparison) != joinOrder;
            final Inst op = instance.asRec().at(uri(OP)).asInst();
            final fURI carrier = op.tid().dom();
            return instLambda(carrier, BOOL_TID, lst(T(carrier)), (lhs, call) -> {
                final Obj rhs = call.arg(0);
                final Obj product = op.args(lst(rhs)).apply(lhs);
                final Obj bound = equalsLeft ? lhs : rhs;
                return product.isFail() ? product : bool(product.equals(bound)
                        || (REL_TID.equals(carrier.basePath()) && Rel.Helper.equalGraphs(product, bound)));
            });
        });
    }

    /**
     * A theory's law battery as its type states it: the labels, a lst of {@code law::T}.
     */
    private static Lst laws(final Law... laws) {
        return lst(Arrays.stream(laws).map(law -> (Obj) uri(law.name())).toList());
    }

    /**
     * {@code theory_form::T} — THE KEYS OF A TYPE'S THEORY BLOCK (Marko, 2026-11-08). A theory with several op roles is
     * keyed by its own name ({@code ring}); a theory with one {@code op} role by the instruction family that op binds,
     * {@code add} for {@code plus} and {@code mul} for {@code mult} ({@code add_group}, {@code mul_monoid}). The key is
     * the only thing that tells two instances of one theory apart (int's {@code add_monoid} and {@code mul_monoid}), so
     * it is stated in the theory's vocabulary, never in what an instruction does on a carrier. A second structure over
     * the same sum is keyed by its operation's family and its theory's name (Marko, 2026-12-11): uri's shuffle product
     * is a second ring beside mult's, {@code shuffle_ring}, and a commutative monoid, {@code shuffle_commutative_monoid}.
     * rel's shuffle, over its group sum, is a {@code shuffle_ring} too, and the Hadamard product of lsts, rels, uris and
     * recs (Marko, 2026-12-23, 2026-12-24) is {@code hadamard_ring} and {@code hadamard_commutative_monoid}, keyed by the
     * product's name.
     * Each is judged in its own block ({@code AlgebraTool}), so the first structure's verdicts do not move.
     * {@code free_groupoid} is the machine's frame groupoid, until the category instruction set has a groupoid
     * theory. The union IS the predicate, as it is {@code law::T}'s, and a {@code ?decq} write keyed by anything else
     * is refused.
     */
    static Type theoryFormType() {
        return TypeBuilder.build().tid(URI_TID).vid(THEORY_FORM_TID).predicate(
                union_(Stream.of(RING_FORM, RING_FORM_A, RING_FORM_B, FIELD_FORM, RIG_FORM, BOOLEAN_FORM, LATTICE_FORM, NEAR_RING_FORM, POSET_FORM,
                                ADD_GROUP_FORM, MUL_GROUP_FORM, ADD_MONOID_FORM, MUL_MONOID_FORM, ADD_COMMUTATIVE_MONOID_FORM,
                                MUL_COMMUTATIVE_MONOID_FORM, ADD_SEMILATTICE_FORM, MUL_SEMILATTICE_FORM, FREE_GROUPOID_FORM,
                                GRAPH_FORM, TENSOR_FORM, POLYNOMIAL_FORM, ACTION_FORM, RIGHT_MONOID_ACTION_FORM, MONOID_ACTION_FORM, MONOID_ACTION_FORM_A, MONOID_ACTION_FORM_B, SHUFFLE_RIG_FORM,
                                SHUFFLE_RING_FORM, SHUFFLE_MONOID_FORM, SHUFFLE_COMMUTATIVE_MONOID_FORM, HADAMARD_RING_FORM,
                                HADAMARD_COMMUTATIVE_MONOID_FORM)
                        .map(form -> (Obj) uri(form)).toList()).tryToInst()).create();
    }

    // Both actions name a scalar monoid by form, so their predicates follow THEORY_FORM_TYPE.
    static Type rightMonoidActionTheoryType() {
        return TypeBuilder.build().tid(THEORY_TID).vid(RIGHT_MONOID_ACTION_THEORY_TID,
                "the theory of right monoid actions \\(\\langle X, S, \\cdot, \\circ, 1 \\rangle\\): a monoid \\((S, \\circ, 1)\\) acting on a set \\(X\\), \\(x \\cdot 1 = x\\) and \\((x \\cdot s) \\cdot t = x \\cdot (s \\circ t)\\)")
                .isaPredicate(rec(uri(ACTION), INST_TYPE, uri(MONOID), THEORY_FORM_TYPE,
                                  uri(LAW).maybe(), laws(Law.action, Law.unit),
                                  uri("sort").maybe(), lst(lst(uri("X"), uri("a")), lst(uri("S"), uri("s"), uri("t"))),
                                  uri(RULE).maybe(), AlgebraTemplates.rightMonoidActionRules())).create();
    }

    // THE MONOID ACTION THEORY (2026-12-11; the name the article session chose, Marko delegating) is the action theory
    // with the scalars' sum forgotten: a monoid acts on a carrier by additive maps, and the monoid is named by its form,
    // the monoid role (the article session: a structure acts, not one of its operations), read off the scalars' own
    // algebra, its op the scalars' product and its id the identity scalar. Its one is of the carrier, the identity
    // function that scalar acts as (Marko, 2026-12-11: a role holds a uri, or a function into one). Its laws are the
    // action's, its unit, the zero it absorbs, and its distributivity over the carrier's sum. uri declares it for its
    // rotation (rot?uri<=uri[int], Uri.Helper.rot): the integers act through their add_monoid, so the action theory's
    // x·(s+t) = x·s + x·t would read the shifts' plus as a sum of scalars, and fail. It is declared after
    // THEORY_FORM_TYPE, whose union its monoid role reads: a T(THEORY_FORM_TID) built while this class initializes reads
    // no registry, holds no union, and would admit anything
    static Type monoidActionTheoryType() {
        return TypeBuilder.build().tid(RIGHT_MONOID_ACTION_THEORY_TID).vid(MONOID_ACTION_THEORY_TID,
                        "the theory of monoid actions by additive maps \\(\\langle X, S, \\cdot, +, \\circ, 0, 1 \\rangle\\): a monoid \\((S, \\circ, 1)\\) acting on \\(X\\), \\(x \\cdot 1 = x\\), \\((x \\cdot s) \\cdot t = x \\cdot (s \\circ t)\\), \\((x + y) \\cdot s = x \\cdot s + y \\cdot s\\) and \\(0 \\cdot s = 0\\), with no sum of scalars")
                .isaPredicate(rec(uri(ACTION), INST_TYPE, uri(ADD), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                        uri(MONOID), THEORY_FORM_TYPE, uri(LAW).maybe(),
                        laws(Law.action, Law.unit, Law.absorbing, Law.right_distributive),
                        uri("sort").maybe(), lst(lst(uri("X"), uri("a"), uri("b")), lst(uri("S"), uri("s"), uri("t"))),
                        uri(RULE).maybe(), AlgebraTemplates.monoidActionRules())).create();
    }
}
