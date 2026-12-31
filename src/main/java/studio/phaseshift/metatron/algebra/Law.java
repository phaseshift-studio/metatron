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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.TriFunction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.id_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.sum_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.noobjRec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The law axis: the process laws a morphism obeys — a property of the operation itself, never the whole
 * algebra (those are the theory types on {@code object::T}).
 *
 * <p><b>THE VOCABULARY IS DATA.</b> This enum is the AUTHORING CONVENIENCE only: it names a law and holds its prose
 * and its admissible structures, but the runtime truth is a plain {@code uri} value per law, stored at
 * {@link #address()} — one value per address under {@link #LAW_TID} ({@code /m/law/commutative},
 * {@code /m/law/monoidic}, …). Nothing is typed per law: "law" is WHERE the uri lives, and {@link #register()} writes
 * every constant there at boot (staged through {@link PendingWrites}, so the mount that owns {@code /m} publishes it).
 * The type {@code law::T} lives beside it ({@code mInstSet.LAW_TYPE}, at {@link #LAW_TID}): a union of the constants'
 * labels, {@code uri::T[isa(<{absorbing,…,idempotent}>)]} (Marko, 2026-11-08). The vocabulary is closed: users assert these
 * labels and declare no new logics (ruling 2026-10-21).
 *
 * <p>NOTES: the structural laws — semilattice, boolean, near_ring, field, rig, lattice, ring, group, … — are not
 * process laws: they name an algebraic <em>structure</em>, so they are theory types on {@code object::T}
 * ({@code monoid_theory::T}, {@code group_theory::T}, {@code ring_theory::T}, {@code field_theory::T},
 * {@code rig_theory::T}, {@code boolean_theory::T}, {@code lattice_theory::T},
 * {@code semilattice_theory::T}, {@code near_ring_theory::T}, {@code poset_theory::T}). The former provenance axis
 * (syntactic/declared/semantic) is dropped too: an instruction set serves the declared process laws; the
 * rest are derived (syntactic) or computed (semantic) when wired.
 *
 * <p>The javadoc on each constant below is the AUTHORING SITE; {@link #documentation()} is the one source the
 * registration publishes, and the prose there is the text a reader of {@code /m/law/<label>?docq} answers.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public enum Law {
    /**
     * an annihilator: {@code a·x = a} for every {@code x} (absorbing element of the operation)
     */
    absorbing,
    /**
     * A meet absorbs a join with the same operand, and dually for join.
     */
    absorption,
    /**
     * pass-through-or-drop ({0,1}); the optional/zeroable lift of a value
     */
    partial,
    /**
     * commutes through the stream ring's parallel/serial structure — the coefficient floats off F\Fr
     */
    floatable,
    /** Selects a contiguous run of copies by position alone. */
    window,
    /**
     * cannot float past a barrier — a reduce anchors the coefficient in place
     */
    blocked,
    /**
     * the effect axis: it reads and writes no state outside the stream (Marko, 2026-12-28), so the result is a function
     * of the lhs and args alone, and applying it changes nothing else — no write, no print, no spawn. A read of the
     * machine it runs in is a read outside the stream: from() and a uri's >>, which lists the addresses below it, are
     * not pure, while a >> into a rec the stream carries is. A reference stored in that rec ({@code !*a}) is read where
     * the step that reaches it runs, in a peer's lane too: refs do not resolve before shipping (Marko, 2026-12-28).
     * Declared, never inferred: an instruction that does not declare {@code pure} is effectful, so a rule that moves,
     * drops or replicates code ({@code law_absorbing}'s swallowed prefix, {@code law_shard}'s floatable run) admits only
     * declared-pure instructions
     */
    pure,
    /**
     * An instruction declaring {@code once} fires at most once per execution of its position in the code.
     * The domain coefficient says how many objs a firing consumes. Once that firing completes, the instruction
     * requests no further input, even if the lhs has another page ready.
     *
     * <p>For example, {@code start()} consumes no input and emits its arguments in one firing. Given six objs,
     * a gather with domain {@code int{2}} can fire three times. {@code take(2)} emits the first two objs and
     * stops. A fresh execution of the same code can fire it again.
     *
     * <p>{@link #idempotent} concerns repeated composition. {@link #pure} governs whether unused upstream
     * work may be discarded. Neither follows from {@code once}.
     */
    once,
    /**
     * the machine axis (Marko, 2026-11-24): applying it changes {@code Machine.current()}, so what follows it runs in
     * another machine, with that machine's compiler, spaces, instruction set and processor. It is a compilation
     * boundary: no stage of this machine compiles past it, and the rest of the chain is cut off as written and compiled
     * where it is received ({@code nomadic_extract}). {@code move}, {@code push}, {@code pop} and {@code cut} declare it.
     * The cut-off stretch ends at {@code explain()} and {@code profile()}, the return home: they stay after the cut and
     * analyze the chain where the expression began
     */
    nomadic,
    /**
     * a monoid/group acting on a carrier — {@code f(gh)x = f(g)f(h)x}
     */
    action,
    /**
     * Every edge joins two vertices, a loop its one vertex twice; a vertex's incident edges and an edge's incident
     * vertices are converses, counting multiplicity; a vertex's adjacent vertices are its incident edges' incident
     * vertices, itself once less for each incident edge; and each step returns elements of its sort.
     */
    incidence,
    /**
     * Every edge has one tail and one head; a vertex's incident edges are its out-edges and in-edges, an edge's incident
     * vertices its tail and head, and a vertex's adjacent vertices its out- and in-adjacent ones; each direction's edge
     * and end steps are converses, and adjacency composes them.
     */
    directed_incidence,
    /**
     * Each edge has exactly one label, and a step called with labels keeps the edges that carry one of them.
     */
    labeled_incidence,
    /**
     * At most one edge connects each ordered pair of vertices.
     */
    boolean_adjacency,
    /**
     * distributes over {@code +} on the left — {@code a(b+c) = ab+ac}
     */
    left_distributive,
    /**
     * distributes over {@code +} on the right — {@code (a+b)c = ac+bc}
     */
    right_distributive,
    /**
     * the converse reverses a product — {@code (a·b)ᵀ = bᵀ·aᵀ}: the multiplicative operation, with the involution its
     * theory declares as the converse beside it (a graph's transpose, Marko 2026-12-04). A traversal run backward is the
     * backward traversals run in reverse order, so a rewrite may move a converse through a composite
     */
    anti_distributive,
    /**
     * the modular (Dedekind) law of a relation algebra — {@code (a·b) ∧ c = ((a ∧ c·bᵀ)·b) ∧ c}: a composite met with
     * a third relation keeps only the steps of its left factor from which the third is reached back through the
     * right one, so the meet may be pushed into the left factor before composing (the semijoin pushdown). Stated with
     * the product, the meet and the converse of a relation algebra
     */
    modular,
    /**
     * distributes over {@code +} on the right, with a RE-APPLICATION — {@code (a+b)c = (ac+bc)c}: the reducer's
     * distributivity, and the law a monoidic fold is allowed to declare. A reducer does NOT obey
     * {@link #right_distributive}: {@code (a+b)c} merges the branches and reduces once, while {@code ac+bc} yields
     * two reduced objects (Lemma 1, so {@code ⟨F_r, +, ·⟩} is a near-ring, left distributive only — Thm 18). The
     * inner re-application is what makes a shard sound rather than merely partitioned: the partials recombine
     * through the fold (Thm 19), which {@code law_shard} realizes via {@link Law.Helper#combiner}.
     */
    semi_right_distributive,
    /**
     * a bare binary op — a magma: closure only, neither associativity nor an identity demanded (as {@link #monoidic}
     * is a monoid). {@code mean} is the example: commutative, but neither associative nor unital
     */
    magmadic,
    /**
     * an associative binary op with an identity element
     */
    monoidic,
    /**
     * {@code a·b = b·a}
     */
    commutative,
    /**
     * the first n of the output depend only on the first n of each input — {@code f(x₁,…,xₘ)↾n = f(x₁↾n,…,xₘ↾n)↾n}
     * for every n, where {@code x↾n} keeps the first n positions: a causal (non-anticipative) stream function, as
     * Rutten's stream calculus names it. A sorted merge is causal, and so is lst concatenation; neither is monotone in
     * the prefix order ({@code [1]} is a prefix of {@code [1,2]}, yet merging each with {@code [3]} gives {@code [1,3]}
     * and {@code [1,2,3]}), so no {@link #poset} law states it. It is what lets a prefix kept after a fold ship WITH the
     * fold: keeping the first k of the merge needs only the first k of each part, so {@code law_shard} copies the
     * select that keeps them into every lane of a cut whose combiner is causal (menu entry K, top-k)
     */
    causal,
    /**
     * With its arguments fixed, the map sends distinct inputs to distinct outputs.
     */
    injective,
    /**
     * the carrier is partially ordered, and these insts are its comparisons
     */
    poset,
    /**
     * an instruction over its carrier (Marko, 2026-12-31): an operand declared with the instruction's domain is taken
     * into the lhs's type before the instruction runs, as the lhs's type has precedence. A refinement is relabeled, a
     * unit is converted, and operands that never meet are apart: eq and neq compare them as written, an order relation
     * returns false, and an operation fails. It is read where Java builds the instruction ({@code InstBuilder})
     */
    align,
    /**
     * the identity element — {@code e·x = x·e = x}
     */
    unit,
    /**
     * the inverse element — {@code a·a⁻¹ = a⁻¹·a = e}: a group's operation, applied to an element and its inverse, gives
     * the identity. A theory states it of its operation; an instruction that undoes itself states {@link #involution}
     */
    inverse,
    /**
     * self-inverse — {@code f(f(x)) = x} (period two): reserved for stating that an instruction is an involution
     * (Marko, 2026-12-14); a group's inverse law is {@link #inverse}
     */
    involution,
    /**
     * the complemented-lattice law — {@code a·inv(a) = inv(id)}: an element joined with its complement is the other
     * bound of the lattice (for a Boolean algebra, {@code a∧¬a = ¬⊤ = ⊥} and {@code a∨¬a = ¬⊥ = ⊤}). It is written
     * with the roles {@link #inverse} already reads, so it needs no new role: the binary operation, its declared
     * inverse, and the operation's bound identity.
     */
    complement,
    /**
     * the summands are orthogonal — {@code πⱼ(ιₖ(x)) = δⱼₖx}: a polynomial's monomials never interfere, so a monomial is
     * its own one summand and the summands of a sum are its parts' summands, like terms adding. A ring whose summands
     * are orthogonal is a polynomial (Marko, 2026-12-18: "if you have a ring with orthogonal summands, then you have an
     * instance of polynomial_theory")
     */
    orthogonal,
    /**
     * {@code f(f(x)) = f(x)}
     */
    idempotent;

    /*
     * THE GRAVEYARD (Marko, 2026-12-18): a law no instruction or type declares, and no rule, planner or resolver reads,
     * is not specified. Its term is kept here, so a situation that needs a new law checks the graveyard first: the term
     * may already be realized. Each entry: the definition, the structure it was declared at, and why AlgebraTool could not
     * test it.
     *
     * Retired 2026-12-18, each declared by nothing and read by nothing:
     *   kleene        the reflexive-transitive iterate: a^n over the operation (a Kleene closure).
     *                 A fold, inst?rng=A&dom=A{*}. Untestable: an unbounded iterate, not a finite operand test.
     *   prime         an atomic, indecomposable element: no b, c with a = b·c and neither a unit.
     *                 An element law, inst?rng=A&dom=A. Untestable: an element property, not an equation between
     *                 operands.
     *   nilpotent     some power is zero: f^n = 0.
     *                 A binary operation on the carrier, inst?rng=A&dom=A&args=[A]. Untestable: an unbounded iterate
     *                 to a zero power.
     *   zero_divisor  a nonzero a with a·b = 0 for some nonzero b.
     *                 A binary operation on the carrier, inst?rng=A&dom=A&args=[A]. Untestable: an existential over
     *                 distinct elements.
     *   cyclic        generated by one element: every value is g^n for a single generator g.
     *                 A binary operation on the carrier, inst?rng=A&dom=A&args=[A]. Untestable: an existential over a
     *                 generated subalgebra.
     */

    /**
     * THE LAW VOCABULARY'S ADDRESS — {@code /m/law}. The nominal type {@code law::T} is registered at exactly this
     * address ({@code mInstSet.LAW_TYPE}), and every constant's value is written at {@link #address()} beneath it: one
     * constant for the written form, so the storage address and the type address can never drift apart.
     */
    public static final fURI LAW_TID = f("/m/law");

    /**
     * A signature for a binary operation on a carrier — {@code A × A → A}: one argument beyond the lhs, an
     * {@code A} answer. The {@code args} component is what makes this structure BINARY: a law written this way is
     * refused by an operation that does not take exactly one argument.
     */
    private static final fURI BINARY_ENDO = f("inst?dom=A&rng=A&args=[A]");

    /**
     * A signature for an operation on a carrier — {@code A → A}: the carrier to itself, with the operand types
     * stated only by the {@code args} component.
     * <p>
     * With NO {@code args} this is the ARITY-AGNOSTIC structure, and that is a property of the written form, not an
     * omission: the law is about an element of the carrier ({@code zero}, {@code one}, {@code id}) or about an
     * operation on it at ANY arity — a unary {@code neg}, a binary {@code and}, a stream reduction, and the bare
     * element laws an operation's identity/annihilator/atomicity are. A law whose claims today apply to more than
     * one arity MUST use this structure: writing it with {@code args=[A]} makes every nullary claim a category error.
     */
    private static final fURI ENDO = f("inst?dom=A&rng=A");

    /**
     * A signature for a TWO-SORTED operation — {@code A × S → A}: a carrier acted on by a second sort, its scalars
     * (Marko, 2026-12-10: {@code action_theory}, uri's masks acting on its data). The scalars are a variable of their
     * own, so they need not be the carrier, and a binary operation is the carrier acting on itself.
     */
    private static final fURI TWO_SORTED = f("inst?dom=A&rng=A&args=[S]");

    /**
     * A signature for a relation on a carrier — {@code A × A → bool}: two operands, a {@code bool} answer.
     */
    private static final fURI RELATION = f("inst?dom=A&rng=bool&args=[A]");

    /**
     * A signature for a fold — {@code A{*} → A}: many copies of the carrier in, one {@code A} out.
     */
    private static final fURI FOLD = f("inst?dom=A{*}&rng=A");

    /**
     * An operation ON THE CARRIER, at the two arities the instsets provide: a binary operation ({@code A × A → A})
     * or a fold ({@code A{*} → A}). The ARITY-AGNOSTIC {@link #ENDO} is deliberately NOT in this set — an operation
     * law is about an operation, so a unary {@code neg} or a nullary element is not the kind of thing it can be
     * about.
     */
    private static final List<fURI> OPERATION = List.of(BINARY_ENDO, FOLD);

    /**
     * The steps of a graph over its two sorts, its vertices {@code V} and its edges {@code E} (Marko, 2026-12-28: "all
     * graph_theories will be vertex/edge distinctions"): a vertex's adjacent vertices ({@code V → V{*}}), a vertex's
     * incident edges ({@code V → E{*}}) and an edge's incident vertices ({@code E → V{*}}).
     */
    private static final List<fURI> GRAPH_STEPS = List.of(f("inst?dom=V&rng=V{*}"), f("inst?dom=V&rng=E{*}"),
                                                          f("inst?dom=E&rng=V{*}"));

    /**
     * A signature for a form law — {@code inst}: the law is about an instruction's form, not an operation on a
     * carrier.
     */
    private static final fURI INST_FORM = f("inst");

    /**
     * A signature for an effect — {@code obj}: the law is about what an instruction does to the world, and there is
     * no carrier at all.
     */
    private static final fURI EFFECT = f("obj");

    /**
     * THE ADDRESS THIS LAW'S VALUE IS STORED AT — {@code /m/law/<label>}, the one place the runtime asks whether the
     * vocabulary holds a law. The label is the enum constant's name, so the address, the stored value's label and the
     * name a declaration writes are all the same string.
     *
     * @return the law's address under {@link #LAW_TID}
     */
    public fURI address() {
        return LAW_TID.extend(this.name());
    }

    /**
     * THE PROSE THIS LAW PUBLISHES — the enum constant's javadoc text as a plain sentence, served through the law's
     * {@code ?docq}. It is the ONE source the registration reads: a reader asks the stored value, never this enum, for
     * a law's documentation.
     *
     * @return the law's one-sentence documentation
     */
    public String documentation() {
        return switch (this) {
            case absorption -> "meet(a, join(a, b)) and join(a, meet(a, b)) both equal a";
            case absorbing -> "an annihilator: a·x = a for every x (absorbing element of the operation)";
            case partial -> "pass-through-or-drop ({0,1}); the optional/zeroable lift of a value";
            case floatable ->
                    "commutes through the stream ring's parallel/serial structure — the coefficient floats off F\\Fr";
            case window -> "selects a contiguous run of copies by position alone. "
                    + "Nonnegative bounds count from the front and preserve order. Negative bounds count from the end";
            case blocked -> "cannot float past a barrier — a reduce anchors the coefficient in place";
            case pure -> "the effect axis: it reads and writes no state outside the stream, so the result is a function "
                    + "of the lhs and args alone, and applying it changes nothing else — no write, no print, no spawn. A "
                    + "read of the machine it runs in is a read outside the stream: from() and a uri's >> are not pure, "
                    + "while a >> into a rec the stream carries is, and a reference stored in that rec is read where the "
                    + "step that reaches it runs. Declared, never inferred: an instruction that does not "
                    + "declare pure is effectful, so a rule that moves, drops or replicates code (law_absorbing's swallowed "
                    + "prefix, law_shard's floatable run) admits only declared-pure instructions";
            case once -> "fires at most once per execution of this position in the code. The domain coefficient "
                    + "says how many objs a firing consumes. After firing, the instruction requests no further input. "
                    + "start() emits its arguments in one firing. take(2) takes the first page of up to two objs "
                    + "even when more pages are available. A fresh execution can fire it again.";
            case nomadic -> "the machine axis: applying it changes the current machine, so what follows it runs, and "
                    + "is compiled, in another machine — a compilation boundary no stage crosses";
            case incidence -> "every edge joins two vertices, incV returning a loop's one vertex twice; incE and incV are "
                    + "converses, counting multiplicity; a vertex's adjacent vertices, adjV, are its incident edges' "
                    + "incident vertices, the vertex itself once less for each incident edge; and incE returns edges, incV "
                    + "and adjV vertices";
            case directed_incidence -> "every edge has one tail and one head, outV and inV each returning one vertex; incE "
                    + "is outE + inE, incV is outV + inV and adjV is out + in, as bags; outE and outV, and inE and inV, are "
                    + "converses, counting multiplicity; out composes outE then inV, and in composes inE then outV";
            case labeled_incidence -> "each edge has exactly one label, in the label carrier; an edge step called with "
                    + "labels keeps the edges that carry one of them, an edge's end steps return its ends only when it "
                    + "carries one, and out, in and adjV follow the matching edges";
            case boolean_adjacency -> "each ordered pair of vertices has at most one edge";
            case action -> "a monoid/group acting on a carrier — f(gh)x = f(g)f(h)x";
            case left_distributive -> "distributes over + on the left — a(b+c) = ab+ac";
            case right_distributive -> "distributes over + on the right — (a+b)c = ac+bc";
            case anti_distributive -> "the converse reverses a product — (a·b)ᵀ = bᵀ·aᵀ, with the converse its theory "
                    + "declares beside the product";
            case modular ->
                    "the modular (Dedekind) law — (a·b) ∧ c = ((a ∧ c·bᵀ)·b) ∧ c: the meet with a composite may be "
                            + "pushed into its left factor before composing (the semijoin pushdown)";
            case semi_right_distributive ->
                    "distributes over + on the right, with a RE-APPLICATION — (a+b)c = (ac+bc)c: "
                            + "the reducer's distributivity, and the law a monoidic fold is allowed to declare. A reducer does NOT "
                            + "obey right_distributive: (a+b)c merges the branches and reduces once, while ac+bc yields two reduced "
                            + "objects (Lemma 1, so ⟨F_r, +, ·⟩ is a near-ring, left distributive only — Thm 18). The inner "
                            + "re-application is what makes a shard sound rather than merely partitioned: the partials recombine "
                            + "through the fold (Thm 19), which law_shard realizes through the fold's computed combiner";
            case magmadic ->
                    "a bare binary op — a magma: closure only, neither associativity nor an identity demanded (as "
                            + "monoidic is a monoid). mean is the example: commutative, but neither associative nor unital";
            case monoidic -> "an associative binary op with an identity element";
            case commutative -> "a·b = b·a";
            case injective -> "with fixed arguments, equal outputs imply equal inputs";
            case causal -> "the first n of the output depend only on the first n of each input — f(x₁,…,xₘ)↾n = "
                    + "f(x₁↾n,…,xₘ↾n)↾n for every n, a causal (non-anticipative) stream function. A sorted merge is causal "
                    + "but not monotone in the prefix order, so no poset law states it. It is what lets law_shard keep a "
                    + "prefix in every lane of a cut whose combiner is causal: the first k of the merge need only the "
                    + "first k of each part (top-k)";
            case poset -> "the carrier is partially ordered, and these insts are its comparisons";
            case align -> "an instruction over its carrier: an operand declared with the instruction's domain is taken "
                    + "into the lhs's type before the instruction runs, as the lhs's type has precedence. A refinement is "
                    + "relabeled, a unit is converted, and operands that never meet are apart: eq and neq compare them "
                    + "as written, an order relation returns false, and an operation fails";
            case unit -> "the identity element — e·x = x·e = x";
            case inverse -> "the inverse element — a·a⁻¹ = a⁻¹·a = e";
            case involution -> "self-inverse — f(f(x)) = x (period two)";
            case complement ->
                    "the complemented-lattice law — a·inv(a) = inv(id): an element joined with its complement "
                            + "is the other bound of the lattice (for a Boolean algebra, a∧¬a = ¬⊤ = ⊥ and a∨¬a = ¬⊥ = ⊤). It is "
                            + "written with the roles inverse already reads, so it needs no new role: the binary operation, its "
                            + "declared inverse, and the operation's bound identity";
            case orthogonal -> "the summands are orthogonal — πⱼ(ιₖ(x)) = δⱼₖx: a monomial is its own one summand, and "
                    + "the summands of a sum are its parts' summands, like terms adding";
            case idempotent -> "f(f(x)) = f(x)";
        };
    }

    /**
     * The signature of the thing this law is about — "with respect to".
     * <p>
     * A law is a statement about a structure of operation on a set, never about one instruction's behavior: the signature
     * names that structure, with the carrier as the poly variable {@code A}, the operand types in the {@code args} query
     * component, and {@code obj} where there is no carrier at all. A claim on an instruction whose contract does not
     * match this signature is a category error, not a counterexample — such an instruction is not the kind of thing
     * the law can be about, so it neither confirms nor refutes it.
     * <p>
     * The written forms are canonical: {@code A} (never {@code #}, which would flip {@link fURI#hasPattern()} for a query
     * value), no {@code args} key at all when there are no arguments, and one {@code args=[...]} key carrying the
     * element types in order otherwise ({@code inst?rng=A&dom=A&args=[A]}).
     * <p>
     * THE {@code args} COMPONENT IS ARITY, AND ITS ABSENCE IS A CLAIM: {@code args=[A]} says the operation takes
     * exactly one argument beyond its lhs, while no {@code args} at all says the law is arity-agnostic — an element
     * law, or one an operation may obey at any arity. That is why a law whose declarations span an idempotent
     * {@code zero} and an idempotent {@code or} must be written {@code inst?rng=A&dom=A}: the binary written form would
     * make the nullary claim a category error.
     * <p>
     * A law answers the SET of structures it is admissible on: most answer one, and the operation laws answer the two
     * arities the instsets provide (a binary op and a fold). A claim is a category error when the instruction's
     * contract matches NONE of them; matching one is necessary and never sufficient (the equations decide truth).
     *
     * @return the fURI signatures the law is about, most specific first
     */
    public List<fURI> structures() {
        return switch (this) {
            // an OPERATION on the carrier, either arity the instsets provide: a binary op or a fold. The arity is a
            // real claim here -- a commutative unary neg is a category error, and so is a monoidic element.
            case causal, commutative, magmadic, monoidic -> OPERATION;
            // range declares its optional length as code, isa(int::T).else(1).
            case window -> List.of(f("inst?dom=A{*}&rng=A{*}&args=[int]"), f("inst?dom=A{*}&rng=A{*}&args=[int,code]"));
            case injective -> List.of(f("inst?rng=B&dom=A"));
            // the laws of an action read two sorts, scalars acting on a carrier (A × S → A), as well as the carrier's
            // own operations: x·(st) = (x·s)·t, and the action distributes over either sum
            case action -> List.of(BINARY_ENDO, FOLD, TWO_SORTED);
            case left_distributive, right_distributive -> List.of(BINARY_ENDO, TWO_SORTED);
            // a binary operation on the carrier (A × A → A): the laws that read an OPERAND equation
            case absorption, anti_distributive, complement, inverse, modular ->
                    List.of(BINARY_ENDO);
            // the carrier to itself, the arity stated only by `args`: the ELEMENT laws (an identity, an
            // annihilator, an atomic element) and the process laws whose claims today span arities -- an
            // idempotent nullary zero/one AND an idempotent binary join; a self-inverse instruction
            case absorbing, idempotent, involution, unit -> List.of(ENDO);
            // the comparisons of a partially ordered carrier (A × A → bool)
            case poset -> List.of(RELATION);
            // an operand of the carrier, a relation's or an operation's (A × A → bool, A × A → A)
            case align -> List.of(RELATION, BINARY_ENDO);
            // a graph's steps over its two sorts, vertices V and edges E, and a labeled step's zero or more labels L
            case incidence, directed_incidence -> GRAPH_STEPS;
            case labeled_incidence -> List.of(f("inst?dom=V&rng=V{*}&args=[L{*}]"), f("inst?dom=V&rng=E{*}&args=[L{*}]"),
                                              f("inst?dom=E&rng=V{*}&args=[L{*}]"), f("inst?dom=E&rng=L"));
            case boolean_adjacency -> List.of(f("inst?dom=V&rng=V{*}"));
            // the expansion of the carrier into its summands
            case orthogonal -> List.of(f("inst?dom=A&rng=A{*}"));
            // the reducer's distributivity, and the closure it iterates: both are laws of an unbounded iterate
            case semi_right_distributive -> List.of(FOLD);
            // Laws of the instruction itself, independent of the carrier.
            case floatable, blocked, partial, once -> List.of(INST_FORM);
            // the effect axis and the machine axis: there is no carrier
            case pure, nomadic -> List.of(EFFECT);
        };
    }

    /**
     * {@link #structures()} under its historical name — "with respect to" the structure the law is about. It delegates so the
     * authoring call sites ({@code AlgebraTool.matches}, the declared-law check, the declaration docs) keep their
     * contract while the structure table has exactly one definition.
     *
     * @return the fURI signatures the law is about, most specific first
     */
    public List<fURI> wrt() {
        return this.structures();
    }

    /**
     * PUBLISH THE VOCABULARY AS DATA — one plain {@code uri} value per law at {@link #address()}, its prose at
     * {@code ?docq} and its admissible structures at {@code ?decq}, all staged through {@link PendingWrites}.
     * <p>
     * WHY THE QUEUE: this runs from {@code mInstSet.setup()} just before the drain that publishes {@code /m}, so the
     * writes are received in the same mount as the space that owns {@code /m/law} — the values, their documentation and their
     * structure declarations are all in the law's jurisdiction. The log is retained and keyed by address, so a second call
     * (or a re-mount) re-stages the same addresses rather than appending duplicates: registration is IDEMPOTENT.
     * <p>
     * THE SHAPE DECLARATION is the smallest rec a reader can consume: {@code decs::[obj => <the law's uri>, inst => lst(<structure uris>)]}. The
     * {@code inst} key is the existing token (no new vocabulary), and the values are the very {@link #structures()} the
     * analyzer matches against an instruction's contract, so a stored law documents its own admissibility instead of a
     * table restating it.
     */
    public static void register() {
        // the vocabulary itself, documented once at the type's address beside mInstSet's docWrap of the type
        PendingWrites.write(PendingWrites.docq(LAW_TID),
                            QCollection.Docs.doc("the process-law vocabulary: one uri per law, stored at " + LAW_TID + "/<label>"));
        for (final Law law : Law.values()) {
            final fURI address = law.address();
            PendingWrites.write(address, uri(law.name()));
            PendingWrites.write(PendingWrites.docq(address), QCollection.Docs.doc(law.documentation()));
            PendingWrites.write(PendingWrites.decq(address), rec(mutableMap(uri(OBJ), uri(law.name()),
                                                                            uri(INST), lst(law.structures().stream().map(structure -> (Obj) uri(structure)).toList())), QCollection.DECS_TID, null));
        }
    }

    /**
     * THE LAW READS — what an instruction declares beside itself ({@code ?decq}, read through {@code Machine.read}) and
     * the facts that follow from it: the inverse its carrier's algebra derives, the contract dispatch selects, a fold's
     * combiner, and every defining equation a rewrite can contract. Read-only: nothing here stores a declaration.
     */
    public static final class Helper {

        /**
         * THE CLAIMS SNAPSHOT — the equations the registered instructions' {@code ?decq} claims state: each defining
         * equation keyed by the address it is declared at, each law's claimants ({@link #claimants}) and each
         * theory's rules as its carriers' instances bind them ({@link #rules}), with each instruction's claim as the traversal read it
         * ({@link Claim}, keyed by its tid), and the staging revision and the claim writes it was taken at. Retaken when
         * a builder stages anything (the revision moves), when a {@code ?decq} write is received ({@link #evict}), or while
         * the machine was not yet up; a retake re-reads only the claims a change can have reached ({@link #claims}).
         */
        private record Claims(Map<fURI, Rec> derivations, Map<fURI, List<Rec>> contractions, Map<Law, List<Inst>> claimants,
                              Map<fURI, List<Rec>> rules, Map<fURI, Claim> read, Map<fURI, List<Claim>> once,
                              Map<Law, Map.Entry<Rec, List<Rec>>> claimed) {
        }

        /**
         * AN INSTRUCTION'S CLAIM AS A WALK READ IT — whether the store answered with the instruction's own claim (an
         * ancestor's, which a read falls back to by subsumption, is not its own), and what the answer states for it: its
         * defining equation (noobj when it states none), and its term ({@link #op}) under every law it claims.
         */
        private record Claim(Inst inst, boolean own, Rec derivation, Map<Law, Inst> claimed) {
        }

        private static volatile Claims CLAIMS = new Claims(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), new ConcurrentHashMap<>());
        private static volatile List<PendingWrites.Write> CLAIMS_AT = null;
        private static volatile long CLAIMS_SEEN = -1;
        private static volatile boolean CLAIMS_LOADED = false;
        private static final AtomicLong CLAIM_WRITES = new AtomicLong();

        /**
         * WHERE A RETAKE MUST READ AGAIN — the base paths a {@code ?decq} write was received under since the last retake
         * ({@link #evict}), and every base path a claim was ever staged or written under ({@code CLAIMED}, guarded by
         * itself, the retake's lock). The store answers an instruction whose own claim it does not hold by subsumption
         * over the claims under its base path, and type definitions decide that, so such an instruction is read again on
         * every retake.
         */
        private static final Set<fURI> EVICTED = ConcurrentHashMap.newKeySet();
        private static final Set<fURI> CLAIMED = new HashSet<>();

        // A negative filter only. A withdrawal can leave a candidate here because the selected
        // contract and its current declaration still decide every positive answer.
        private static final Set<fURI> ONCE_CANDIDATES = ConcurrentHashMap.newKeySet();

        /** Record families that may fire once, including law::T, which admits every law. */
        static void noteOnce(final fURI address, final Obj declaration) {
            if (!declaration.isRec()) return;
            final Rec row = declaration.asRec();
            final Obj laws = row.atDirect(uri(LAW));
            if (laws.isUri() && LAW_TID.equals(laws.uriValue()) || laws.isLst() && declares(row, Law.once))
                ONCE_CANDIDATES.add(address.basePath());
        }

        /**
         * A BOOT IS A FRESH WORLD — forget the claims snapshot ({@code BootLoader.resetMemos}, before any set mounts).
         */
        public static void reset() {
            synchronized (CLAIMED) {
                CLAIMS = new Claims(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), new ConcurrentHashMap<>());
                CLAIMS_AT = null;
                CLAIMS_SEEN = -1;
                CLAIMS_LOADED = false;
                EVICTED.clear();
                CLAIMED.clear();
                ONCE_CANDIDATES.clear();
                for (final PendingWrites.Write write : PendingWrites.writes())
                    if (write.address().hasQ(QCollection.DECQ)) noteOnce(write.address(), write.value());
            }
            ADMITS.clear();
        }

        /**
         * A {@code ?decq} DECLARATION WRITTEN TO {@code address} ({@code QCollection.EVICT}, which a claim the store
         * already held never reaches): the snapshot is retaken on its next read, and every instruction under the
         * address's base path is read again, since a changed claim can change an equation, a law or
         * the instructions that state one.
         */
        public static void evict(final fURI address) {
            EVICTED.add(address.basePath());
            CLAIM_WRITES.incrementAndGet();
        }

        /**
         * The {@code decs::T} an inst declares beside itself ({@code ?decq}) — its process laws, inverse and derivation —
         * the inverse replaced when its carrier's algebra derives one. {@code noobjRec} when the inst declares nothing.
         */
        public static Rec lawsOf(final fURI instTid) {
            final Rec declared = declaredRow(instTid);
            return declared.isNoObj() ? declared : algebraic(instTid, declared, algebraOf(instTid.dom()));
        }

        /**
         * THE DECLARATION OF THE OBJ DISPATCH SELECTS ({@link Typer.Helper#deduceTypeInst}): a generic's laws hold for every
         * instantiation that runs its body, a specialization answers with its own, and a refined operand gets the laws of
         * the body it runs. The answer's {@code obj} is that contract, so its tid is the address a rewrite retypes an
         * unresolved chain instruction with (its coefficient structure made legible). The INVERSE is the OPERAND's algebra, as
         * its {@code ?decq} answers it ({@link #algebraFor}): nat's rig subtracts int's add_group, and a type that declares
         * nothing returns the first declaration on its path. When dispatch names no contract, the result is the op's
         * generic claim; {@code noobjRec} when nothing declares the op, or when the specialization dispatch names declares
         * nothing.
         */
        public static Rec declared(final fURI op, final Type operand) {
            if (null == op || null == op.basePath())
                return noobjRec();
            final fURI base = op.basePath();
            if (null == operand || null == operand.vid() || DERIVING.get())
                return universalDeclared(base);
            final Inst contract = deduce(base, operand);
            final Rec row = null == contract ? noobjRec() : declaredRow(contract.tid());
            // A SPECIALIZATION THAT DECLARES NOTHING DECLARES NOTHING (2026-12-28): it runs a body of its own, so the
            // generic's laws are no claim about it, purity least of all. uri's rshift, a read of the uri graph, took the
            // generic's pure here, and law_shard shipped a traversal of home's uri graph to a peer
            if (row.isNoObj() && null != contract && !isUniversal(contract.tid().dom()))
                return noobjRec();
            return row.isNoObj() ? universalDeclared(base) : algebraic(contract.tid(), row.at(OBJ, contract), operand);
        }

        /**
         * EVERY EQUATION THE CLAIMS STATE — a traversal of the registered instructions through {@code Machine.read}, kept as the
         * {@link #CLAIMS} snapshot: a rewrite pass asks per evaluation, and a traversal per pass is a regression. Every law an
         * instruction claims records its term ({@link #op}), which a law's rule binds ({@link #claimed}); instructions
         * sharing an op share the term. The theories' rules are bound per carrier instance ({@link #rules}).
         * <p>
         * A RETAKE READS AGAIN ONLY WHERE A CHANGE CAN REACH: an instruction under a base path a builder staged anything
         * at, or a {@code ?decq} write was received under, since the last traversal, and one the store answers without its own claim
         * under a base path that holds claims ({@code CLAIMED}). Every other instruction keeps its {@link Claim} — a
         * builder stages per test, and a traversal of every claim per retake cost about half a second (2026-11-08). One
         * retake at a time, so each change is taken once; the tables are rebuilt from the claims in the instset's order.
         */
        private static Claims claims() {
            if (CLAIMS_LOADED && PendingWrites.writes() == CLAIMS_AT && CLAIM_WRITES.get() == CLAIMS_SEEN)
                return CLAIMS;
            synchronized (CLAIMED) {
                final List<PendingWrites.Write> revision = PendingWrites.writes();
                final long written = CLAIM_WRITES.get();
                if (CLAIMS_LOADED && revision == CLAIMS_AT && written == CLAIMS_SEEN)
                    return CLAIMS;
                final Set<fURI> touched = new HashSet<>();
                for (final Iterator<fURI> evicted = EVICTED.iterator(); evicted.hasNext(); ) {
                    touched.add(evicted.next());
                    evicted.remove();
                }
                CLAIMED.addAll(touched);
                // THE LOG ONLY APPENDS, so a write at an index the last revision held is the same address, re-staged
                // when it is another write -- unless the log was cleared, and then no claim is kept
                final List<PendingWrites.Write> was = null == CLAIMS_AT ? List.of() : CLAIMS_AT;
                boolean cleared = revision.size() < was.size();
                for (int i = 0; i < revision.size(); i++) {
                    final PendingWrites.Write write = revision.get(i);
                    if (i < was.size() && write == was.get(i))
                        continue;
                    cleared |= i < was.size() && !write.address().equals(was.get(i).address());
                    touched.add(write.address().basePath());
                    if (write.address().hasQ(QCollection.DECQ))
                        CLAIMED.add(write.address().basePath());
                }
                final Map<fURI, Claim> held = cleared ? Map.of() : CLAIMS.read();
                final boolean loaded = Machine.loaded();
                final Map<fURI, Claim> read = new HashMap<>();
                final Map<fURI, Rec> derivations = new LinkedHashMap<>();
                final Map<Law, Set<Inst>> claimants = new EnumMap<>(Law.class);
                final Set<fURI> carriers = new LinkedHashSet<>();
                if (loaded)
                    for (final Inst inst : Machine.current().instset().insts()) {
                        if (null == inst.tid())
                            continue;
                        if (null != inst.tid().dom() && null != algebraOf(inst.tid().dom()))
                            carriers.add(inst.tid().dom().basePath());
                        final fURI operation = Inst.Helper.operationTid(inst.tid());
                        final fURI base = operation.basePath();
                        Claim claim = held.get(inst.tid());
                        if (null == claim || claim.inst() != inst || touched.contains(base) || !claim.own() && CLAIMED.contains(base)) {
                            final Obj stored = Machine.read(PendingWrites.decq(operation));
                            final Obj claimant = stored.isRec() ? stored.asRec().atDirect(uri(OBJ)) : noobj();
                            final Rec declared = declaredEntry(stored);
                            final Inst op = stored.isRec() ? op(inst) : null;
                            final Map<Law, Inst> stated = new EnumMap<>(Law.class);
                            for (final Law law : Law.values())
                                if (declares(declared, law))
                                    stated.put(law, op);
                            claim = new Claim(inst, claimant.isInst() && Inst.Helper.operationTid(claimant.tid()).equals(operation),
                                              stored.isRec() ? declaredDerivation(stored.asRec()) : noobjRec(), stated);
                        }
                        read.put(inst.tid(), claim);
                        if (!claim.derivation().isNoObj())
                            derivations.putIfAbsent(operation, claim.derivation());
                        claim.claimed().forEach((law, term) -> claimants.computeIfAbsent(law, key -> new LinkedHashSet<>()).add(term));
                    }
                final Map<Law, List<Inst>> terms = new EnumMap<>(Law.class);
                claimants.forEach((law, term) -> terms.put(law, List.copyOf(term)));
                // THE THEORIES' RULES, FILLED IN BY EVERY INSTANCE A CARRIER DECLARES: a theory states its rules in its own
                // role names (monoid_theory's op(id) ⇝ ε) and an instance of that theory binds them (int's add_monoid
                // gives plus(0) ⇝ ε). A theory refines no other, so an instance answers only its own theory's rules, kept
                // by theory: a rewrite reads one theory's table and gates it its own way
                final Map<fURI, List<Obj>> stated = new HashMap<>();
                final Map<fURI, Set<Rec>> bound = new LinkedHashMap<>();
                for (final fURI carrier : carriers)
                    for (final Obj block : TheoryHelper.instances(T(carrier)).jvm().values()) {
                        if (!block.isRec() || null == block.asRec().tid())
                            continue;
                        for (final Obj rule : stated.computeIfAbsent(block.asRec().tid().basePath(), theory -> {
                            final Obj rewrite = TheoryHelper.stated(theory, REWRITE);
                            return rewrite.isLst() ? rewrite.lstValue() : List.of();
                        })) {
                            final Rel equation = rule.isRec() ? rule.asRec().<Rel>elements().findFirst().orElse(null) : null;
                            final List<Inst> lhs = null == equation ? null : bind(equation.first().asCall().insts(), block.asRec(), derivations);
                            final List<Inst> rhs = null == equation ? null : bind(equation.second().asCall().insts(), block.asRec(), derivations);
                            if (null != lhs && null != rhs && !lhs.isEmpty())
                                bound.computeIfAbsent(block.asRec().tid().basePath(), theory -> new LinkedHashSet<>()).add(rec(code(lhs), code(rhs)));
                        }
                    }
                final Map<fURI, List<Rec>> theories = new LinkedHashMap<>();
                bound.forEach((theory, rule) -> theories.put(theory, List.copyOf(rule)));
                // EACH DERIVATION'S CONTRACTION IS BUILT WITH THE SNAPSHOT (2026-12-24), its rhs to its lhs ({@link #contractions})
                final Map<fURI, List<Rec>> contractions = new LinkedHashMap<>();
                derivations.forEach((operation, derivation) -> contractions.put(operation,
                        List.of(rec(derivation.atDirect(uri(RHS)).asCode(), derivation.atDirect(uri(LHS)).asCode()))));
                // Keep the siblings too. A call without a selected body may retire only if every overload agrees.
                final Map<fURI, List<Claim>> once = new HashMap<>();
                for (final Inst op : terms.getOrDefault(Law.once, List.of()))
                    once.put(op.tid().basePath(), new ArrayList<>());
                for (final Claim claim : read.values()) {
                    final List<Claim> siblings = once.get(claim.inst().tid().basePath());
                    if (null != siblings) siblings.add(claim);
                }
                final Claims snapshot = new Claims(derivations, Collections.unmodifiableMap(contractions), terms, theories, read, once,
                                                   new ConcurrentHashMap<>());
                CLAIMS = snapshot;
                CLAIMS_AT = revision;
                CLAIMS_SEEN = written;
                CLAIMS_LOADED = loaded;
                return snapshot;
            }
        }

        /**
         * ONE SIDE OF A THEORY'S RULE AS AN INSTANCE BINDS IT — the rule is stated in the theory's role names and the
         * instance fills them in: an instruction a role names is that role's operation, by its base path (a unit drops by
         * its literal), and an argument naming a role is that role's value, so monoid's {@code op(id)}, bound by int's
         * {@code add_monoid}, is {@code plus(0)}. COMPOSITION IS ADJACENCY in a chain ({@code .} is compose), so an
         * operation bound to {@code compose} hands on its operations in place: code's {@code mul_monoid} gives
         * {@code id()}. AN OPERATION APPLIED TO ANOTHER ROLE'S OPERATION, {@code op(inv(a))}, is the instruction DEFINED
         * that way, read off the derivations over the operation's carrier: group's {@code op(a)·op(inv(a))}, bound by int's
         * {@code add_group}, is {@code plus(a)·minus(a)}, since {@code minus ≡ plus∘neg}. Null when the instance leaves a
         * role the rule names unbound (a pointer whose target is not registered, an inverse that is no operation), when
         * nothing defines the composite, or when a role binds {@code branch}, whose operands are lanes rather than a chain:
         * code's {@code add_monoid} means {@code branch(a, end) = a}, which no chain rule writes yet.
         */
        private static List<Inst> bind(final List<Inst> insts, final Rec instance, final Map<fURI, Rec> derivations) {
            final List<Inst> out = new ArrayList<>();
            for (final Inst inst : insts) {
                final Obj op = instance.jvm().containsKey(uri(inst.tid().name())) ? instance.at(f(inst.tid().name())) : inst;
                if (!op.isInst() || BRANCH_INST_TID.basePath().equals(op.asInst().tid().basePath()))
                    return null;
                final Obj nested = 1 == inst.args().count() && inst.arg(0).isInst() ? inst.arg(0) : noobj();
                if (nested.isInst() && instance.jvm().containsKey(uri(nested.asInst().tid().name()))) {
                    final Obj inner = instance.at(f(nested.asInst().tid().name()));
                    if (!inner.isInst())
                        return null;
                    final fURI form = derivations.keySet().stream()
                            .filter(tid -> sameCarrier(tid, op.asInst().tid()) && defined(derivations.get(tid), op.asInst().tid(), inner.asInst().tid()))
                            .findFirst()
                            .orElse(null);
                    if (null == form)
                        return null;
                    out.add(instB(form.basePath(), nested.asInst().args()));
                    continue;
                }
                final List<Obj> args = new ArrayList<>();
                for (final Obj arg : inst.args().lstValue()) {
                    final Obj value = arg.isUri() && instance.jvm().containsKey(arg) ? instance.at(arg.uriValue()) : arg;
                    if (value.isNoObj())
                        return null;
                    args.add(value);
                }
                if (!COMPOSE_INST_TID.basePath().equals(op.asInst().tid().basePath()))
                    out.add(instB(op.asInst().tid().basePath(), lst(args)));
                else
                    for (final Obj arg : args) {
                        if (!arg.isInst())
                            return null;
                        out.add(instB(arg.asInst().tid().basePath(), arg.asInst().args()));
                    }
            }
            return out;
        }

        /**
         * An instruction's op as a rule term: its address with one named hole per argument slot, so a pair of the op over
         * the same operands binds each name once ({@code plus(#::T@a0).minus(#::T@a0)}).
         */
        private static Inst op(final Inst inst) {
            return instB(inst.tid().basePath(), lst(IntStream.range(0, (int) inst.args().count())
                                                            .mapToObj(slot -> (Obj) T(ALL, f("a" + slot), null, null)).toList()));
        }

        /**
         * Whether a derivation is in flight on this thread — the guard {@link #declared} answers the generic claim under.
         */
        private static final ThreadLocal<Boolean> DERIVING = ThreadLocal.withInitial(() -> Boolean.FALSE);

        /**
         * THE CLAIM AN INSTRUCTION DECLARED BESIDE ITSELF — one {@code Machine.read} at the address a declaration is
         * staged at: the instruction's OPERATION address (its tid with the {@code args} component removed) plus
         * {@code ?decq}, where {@link InstBuilder#create()} writes and where a later boot reads. A claim that builder
         * staged and nothing has published yet is published by that read (the q-proc's lazy hook), so the store is the
         * only source.
         * <p>
         * THE STORE ANSWERS FOR THE QUERIED CONTRACT ONLY. A read of an address it holds no claim for falls back to
         * subsumption, so plus?imperial answers real's plus claim (an imperial is a real) -- but a claim is inherited
         * through the contract deduce() resolves the operand to, never through the store: an ancestor's claim is refused.
         */
        private static Rec declaredRow(final fURI instTid) {
            if (null == instTid)
                return noobjRec();
            // A LAW WRITTEN ON THE INSTRUCTION (Marko, 2026-12-03): inst?law=[pure,involution](…){…}@bob claims its laws
            // where it is written, as a java instruction claims them in its ?decq. Only an instruction defined in mtron
            // (tid /m/inst) is read so: a java instruction's claims are its ?decq's, so to?law=[pure](…) claims nothing
            if (instTid.hasQ(LAW) && M_ISA_INST_TID.equals(instTid.basePath())) {
                final Obj laws = ObjmtronSerializer.parse(instTid.q(LAW));
                laws.<Obj>stream().flatMap(Obj::<Obj>stream).map(Obj::lstValue).flatMap(List::stream).forEach(law -> {
                    if (Arrays.stream(Law.values()).noneMatch(known -> known.name().equals(law.uriValue().name())))
                        throw MTronException.of("%s is no law (the laws are %s): %s", law, Arrays.toString(Law.values()), instTid);
                });
                return declaredEntry(rec(uri(LAW), laws));
            }
            final fURI operation = Inst.Helper.operationTid(instTid);
            final Obj stored = Machine.read(PendingWrites.decq(operation));
            final Obj claimant = stored.isRec() ? stored.asRec().atDirect(uri(OBJ)) : noobj();
            return claimant.isInst() && !Inst.Helper.operationTid(claimant.tid()).equals(operation) ? noobjRec() : declaredEntry(stored);
        }

        /**
         * THE CLAIM AN INSTRUCTION DECLARED BESIDE ITSELF AS THE STORE HOLDS IT ({@code ?decq}, staged by
         * {@code InstBuilder.create}): the {@code decs::T} itself, answered only when it declares a process law, an
         * inverse or a defining equation — a claim of nothing else (a form alone) is {@code noobjRec}.
         */
        private static Rec declaredEntry(final Obj fromDecq) {
            if (!fromDecq.isRec())
                return noobjRec();
            final Obj declaredLaw = fromDecq.asRec().atDirect(uri(LAW));
            // A TYPE-VALUED SLOT MEANS "ANY LAW": a declaration may state law => uri(LAW_TID) (law::T) instead of a list,
            // so expand it to the vocabulary rather than letting a non-lst silently answer "no laws declared".
            final Rec declaration = declaredLaw.isUri() && Law.LAW_TID.equals(declaredLaw.uriValue())
                    ? fromDecq.asRec().at(LAW, lst(Arrays.stream(Law.values()).map(law -> (Obj) uri(law.name())).toList()))
                    : fromDecq.asRec();
            // the inverse is read as an ADDRESS, never as a value: at(...) auto-resolves and would follow the inverse
            // edge into the instruction it names instead of answering which instruction it is
            return declaration.atDirect(uri(LAW)).isLst() || null != TheoryHelper.roleAddress(declaration, INVERSE)
                    || !declaredDerivation(declaration).isNoObj() ? declaration : noobjRec();
        }

        /**
         * The defining equation a declaration carries — its {@code [lhs=>code, rhs=>code]} rec — or {@code noobjRec} when
         * the rec holds none. A half-written derivation answers no derivation: it states no equation, and a rewrite run
         * off half of one would be a guess.
         */
        private static Rec declaredDerivation(final Rec declaration) {
            final Obj derivation = declaration.atDirect(uri(DERIVATION));
            return derivation.isRec() && derivation.asRec().atDirect(uri(LHS)).isCode() && derivation.asRec().atDirect(uri(RHS)).isCode()
                    ? derivation.asRec() : noobjRec();
        }

        /**
         * WHAT A DECLARATION MAY STATE — the refusal a {@code ?decq} write answers, or noobj when the declaration is sound
         * (installed as {@code QCollection.VALIDATE}, so a refused claim never reaches the store):
         * <ul>
         *   <li>every law it claims is a {@code law::T}, the union of the vocabulary's labels (Marko, 2026-11-08), or the
         *       law slot is {@code law::T}'s own address, any law;</li>
         *   <li>its theories are a rec keyed by {@code theory_form::T}, the union of the theory forms (Marko, 2026-11-08):
         *       {@code ring}, {@code add_monoid}, {@code mul_monoid}, …, never what an instruction does on the carrier;</li>
         *   <li>a derivation is two codes, its lhs ends in the instruction it defines, and its sides declare the same
         *       value names, so the equation runs both ways: the write-side twin of every name binding
         *       ({@link Code.Helper#bind}).</li>
         * </ul>
         * Whether a law's structure names the instruction's contract is asked of every registered declaration instead
         * (DeclarationValidationTest): a claim no structure names is a category error it reports, and some built-in claims
         * await a structure of their own (mean's reduction), so refusing them here would drop declarations that check
         * still allows.
         */
        public static Obj validate(final Rec declaration) {
            final Obj instructionForm = declaration.atDirect(uri(FORM));
            if (!instructionForm.isNoObj() && !admits(FORM_TYPE, instructionForm))
                return fail(MTronException.of("%s is no form::T", instructionForm));
            final Obj laws = declaration.atDirect(uri(LAW));
            if (!laws.isNoObj() && !(laws.isUri() && LAW_TID.equals(laws.uriValue()))) {
                if (!laws.isLst())
                    return fail(MTronException.of("the laws a declaration claims are a lst of law::T, not %s", laws));
                for (final Obj law : laws.lstValue())
                    if (!admits(LAW_TYPE, law))
                        return fail(MTronException.of("%s is no law::T, the union of the declared labels", law));
            }
            final Obj theories = declaration.atDirect(uri(THEORY));
            if (!theories.isNoObj()) {
                if (!theories.isRec())
                    return fail(MTronException.of("the theories a declaration models are a rec keyed by theory_form::T, not %s", theories));
                for (final Obj form : theories.asRec().jvm().keySet())
                    if (!admits(THEORY_FORM_TYPE, form))
                        return fail(MTronException.of("%s is no theory_form::T, the union of the theory forms", form));
            }
            final Obj derivation = declaration.atDirect(uri(DERIVATION));
            if (derivation.isNoObj())
                return noobj();
            final Obj lhs = derivation.isRec() ? derivation.asRec().atDirect(uri(LHS)) : noobj();
            final Obj rhs = derivation.isRec() ? derivation.asRec().atDirect(uri(RHS)) : noobj();
            if (!lhs.isCode() || !rhs.isCode() || lhs.asCode().insts().isEmpty())
                return fail(MTronException.of("a derivation is [lhs=>code, rhs=>code], not %s", derivation));
            final Obj obj = declaration.atDirect(uri(OBJ));
            final Inst derived = lhs.asCode().insts().getLast();
            // by NAME: the declaration's address states the namespace, and an lhs parsed before its instruction is
            // registered carries the bare name
            if (obj.isObjInst() && !derived.tid().name().equals(obj.tid().name()))
                return fail(MTronException.of("a derivation's lhs ends in the instruction it defines: %s is not %s", derived, obj));
            final Set<fURI> lhsNames = new HashSet<>();
            final Set<fURI> rhsNames = new HashSet<>();
            if (null == Inst.Helper.declarations(lhs.asCode().insts(), lhsNames) || null == Inst.Helper.declarations(rhs.asCode().insts(), rhsNames))
                return fail(MTronException.of("a derivation declares one generic as two types: %s", derivation));
            return lhsNames.equals(rhsNames) ? noobj() :
                    fail(MTronException.of("a derivation's sides declare the same names, so it runs both ways: %s against %s", lhsNames, rhsNames));
        }

        /**
         * THE LABELS' VERDICTS, BY BOOT: {@code law::T}, {@code form::T} and {@code theory_form::T} are closed unions (ruling 2026-10-21),
         * so a label tests the same way all boot, and a boot's declarations asked some forty labels about two thousand
         * times. Cleared by {@link #reset()}, with the boot's other memos.
         */
        private static final Map<List<Object>, Boolean> ADMITS = new ConcurrentHashMap<>();

        private static boolean admits(final Type union, final Obj label) {
            final List<Object> key = List.of(union.vid(), label);
            Boolean admits = ADMITS.get(key);
            if (null == admits) {
                // never computeIfAbsent: a test runs mtron, which can publish a declaration and ask this again
                admits = label.test(union);
                ADMITS.put(key, admits);
            }
            return admits;
        }

        /**
         * THE INVERSE of an operation, read off THE OPERAND'S declared algebra ({@link #algebraFor} decides which type
         * that is) — a consequence, never a new fact.
         * <ul>
         *   <li>an operation declared {@link Law#involution} is its own inverse ({@code f·f = 1} is the law);</li>
         *   <li>a carrier declaring a <b>group</b> instance {@code (op, id, inv)} states the cancellation both ways:
         *       {@code op}'s inverse is the instruction DEFINED as {@code op} applied to its inverted argument —
         *       {@code div ≡ mult ∘ inv}, {@code minus ≡ plus ∘ neg} — and that instruction's inverse is {@code op};</li>
         *   <li>otherwise null: the carrier's algebra says nothing about an inverse, and the declaration is the
         *       source ({@code int}'s {@code mult}→{@code div}: truncating division is a retraction of multiplication,
         *       sound in that direction only, and no algebra states it).</li>
         * </ul>
         * Only a group is read: a {@code field} names {@code mul}/{@code inv} too, but {@code 0} has no {@code 1/0}, so a
         * field's multiplicative side is no group and licenses no cancellation of its own.
         * <p>
         * This is SOURCE 1 of the three {@link #algebraic} names — the algebra, and the only one that can answer for an
         * endomorphism. Source 2 (the graph's symmetric {@code coupling}, which proposes a partner but not a direction)
         * and source 3 (the declared field) are noted there.
         */
        private static fURI derivedInverse(final fURI tid, final Rec entry, final Type algebra) {
            if (null == tid)
                return null;
            if (declares(entry, Law.involution))
                return tid;
            // THE ALGEBRA IS THE OPERAND'S, NEVER THE CONTRACT'S: a type models what its ?decq answers, its own
            // declaration or the first on its path, so an operand whose answer has no group (a rig where int declares a
            // ring, or nothing on the path) derives no inverse here
            if (null == algebra || null == algebra.vid())
                return null;
            final fURI carrier = algebra.vid().basePath();
            if (null == carrier || carrier.equals(ALL.basePath()) || carrier.isGeneric())
                return null;
            for (final Obj block : TheoryHelper.instances(algebra).jvm().values()) {
                if (!block.isRec() || !GROUP_THEORY_TID.equals(block.asRec().tid().basePath()))
                    continue;
                final fURI op = TheoryHelper.roleAddress(block.asRec(), OP);
                final fURI inv = TheoryHelper.roleAddress(block.asRec(), INV);
                if (null == op || null == inv)
                    continue;
                if (op.basePath().equals(tid.basePath())) {
                    // the group's own operation: its inverse is the instruction DEFINED as it, argument inverted
                    final fURI form = inverseForm(tid, op, inv);
                    if (null != form)
                        return form;
                } else if (defined(declaredDerivation(entry), op, inv)) {
                    // this instruction IS that definition: its inverse is the group's operation
                    return null == tid.dom() || null == tid.rng() || null == op.basePath() ? null : op.basePath().dom(tid.dom()).rng(tid.rng());
                }
            }
            return null;
        }

        /**
         * Whether a derivation defines its instruction as {@code op} applied to its inverted argument — the defining
         * equation {@code div ≡ mult ∘ inv}. Read structurally, so the argument may be nested however the chain builder
         * wrote it; a derivation ending anywhere else says nothing about cancelling {@code op}.
         */
        private static boolean defined(final Rec derivation, final fURI op, final fURI inv) {
            if (derivation.isNoObj())
                return false;
            final List<Inst> steps = derivation.atDirect(uri(RHS)).asCode().insts();
            for (int i = 0; i < steps.size(); i++) {
                final Inst step = steps.get(i);
                if (step.tid().basePath().equals(op.basePath()) && step.args().elements().anyMatch(arg -> holds(arg, inv.basePath())))
                    return true;
            }
            return false;
        }

        /**
         * Whether an instruction holds the given op, in its arguments (nested code included).
         */
        private static boolean holds(final Obj arg, final fURI op) {
            if (arg.isCode())
                return arg.asCode().insts().stream().anyMatch(inst -> holds(inst, op));
            if (!arg.isInst())
                return false;
            return arg.asInst().tid().basePath().equals(op) || arg.asInst().args().elements().anyMatch(inner -> holds(inner, op));
        }

        /**
         * The instruction over {@code tid}'s carrier that is DEFINED as {@code op} applied to its inverted argument —
         * the instruction whose inverse is {@code op}. Null when nothing declares one.
         * <p>
         * THE DEFINITION IS READ WHEREVER IT IS DECLARED — among the equations every registered instruction declares
         * beside itself in {@code ?decq} ({@link #claims}). The equation lives with the SIBLING it
         * defines, not with {@code tid}: {@code mult}→{@code div} is a consequence of {@code mul_group} plus
         * {@code div ≡ mult ∘ inv}, and the equation is {@code div}'s claim, not {@code mult}'s.
         */
        private static fURI inverseForm(final fURI tid, final fURI op, final fURI inv) {
            for (final Map.Entry<fURI, Rec> entry : claims().derivations().entrySet())
                if (sameCarrier(entry.getKey(), tid) && defined(entry.getValue(), op, inv))
                    return entry.getKey();
            return null;
        }

        /**
         * Whether two n-tids address an operation over the same carrier.
         */
        private static boolean sameCarrier(final fURI a, final fURI b) {
            return null != a && null != b && null != a.dom() && null != b.dom() && null != a.rng() && null != b.rng()
                    && a.dom().basePath().equals(b.dom().basePath()) && a.rng().basePath().equals(b.rng().basePath());
        }

        /**
         * The registered contract this type is received at, or null when the machine registers none (an unbooted machine
         * included) — see {@link Typer.Helper#deduceTypeInst}.
         */
        private static Inst deduce(final fURI base, final Type operand) {
            return Machine.loaded() ? Typer.Helper.deduceTypeInst(Machine.current().instset(), operand, base) : null;
        }

        /**
         * The declaration as the OPERAND's algebra answers it: its inverse replaced when that algebra derives one, the
         * declared retraction kept when it does not, and the declaration itself when the two agree. The operand's
         * algebra as its {@code ?decq} answers it — see {@link #declared(fURI, Type)}.
         * <p>
         * THE INVERSE IS DIRECTIONAL, AND IT HAS THREE SOURCES in this order:
         * <ol>
         *   <li><b>the carrier's algebra</b> — a group instance plus the operation's defining equation
         *       ({@code div ≡ mult ∘ inv}) gives {@code mult↔div}, and an {@link Law#involution} is its own inverse.
         *       This is the only source that can answer for an ENDOMORPHISM, where the category graph has no partner
         *       to offer: {@code position} short-circuits every endo to {@code retract}, and reads {@code coupling}
         *       only when dom and rng differ — so two endos over one carrier are indistinguishable to it;</li>
         *   <li><b>the graph's {@code coupling}</b> — an edge running back over the same two objects. A CANDIDATE pair,
         *       never a decision: the relation is symmetric, so the graph can propose a partner but cannot choose the
         *       direction, and the direction is the whole content of the claim ({@code int→str→int} holds,
         *       {@code str→int→str} does not: "007" becomes 7 becomes "7");</li>
         *   <li><b>the declared field</b> — the residue neither of the above answers, e.g. int's one-way
         *       {@code mult→div} (truncating division retracts multiplication, sound in one direction only).</li>
         * </ol>
         * {@code inverse(f) = g} claims {@code f·g = ε} only — f a section, g its retraction — and never
         * {@code g·f = ε}, which is why a lossy conversion may declare one direction and answer null for the other.
         */
        private static Rec algebraic(final fURI tid, final Rec declared, final Type operand) {
            DERIVING.set(Boolean.TRUE);
            try {
                final fURI inverse = derivedInverse(tid, declared, algebraFor(operand, tid));
                return null == inverse || inverse.equals(TheoryHelper.roleAddress(declared, INVERSE)) ?
                        declared : declared.at(INVERSE, uri(inverse));
            } finally {
                DERIVING.set(Boolean.FALSE);
            }
        }

        /**
         * The type whose algebra an inverse is read from — the plain (coefficient-free, non-generic) carrier named by
         * an n-tid, or null when there is none to read.
         */
        private static Type algebraOf(final fURI carrier) {
            return null == carrier || null == carrier.basePath() || carrier.basePath().equals(ALL.basePath())
                    || carrier.basePath().isGeneric() ? null : T(carrier.basePath());
        }

        /**
         * WHICH TYPE'S ALGEBRA ANSWERS FOR AN OPERAND — THE ONE POLICY SWITCH. The policy is the single call on the last
         * line of the body: the operand itself (active), or {@link #byContract}. Both are real, compiled alternatives
         * rather than a commented-out body on purpose — a comment block holding a method is one unbalanced fence away
         * from a broken build (flipping it by hand did break this file), while a compiled alternative is type-checked on
         * every build no matter which one the switch selects.
         * <p>
         * THE OPERAND, AS ITS {@code ?decq} ANSWERS IT (Marko, 2026-12-02: a rewrite uses as much information as the
         * declarations hold): its own declaration, and when it declares nothing, the first declaration on its path, which
         * the store's read traversals (QCollection.decQ). A type that declares a block answers with it ({@code nat}'s
         * {@code rig} subtracts {@code int}'s {@code add_group}), and one that declares nothing licenses what its path
         * declares. That is exact for a refinement with no predicate on the way (grams has real's field); for a structural
         * refinement it licenses laws its partial operations may break, which its run-time check catches and a rewrite
         * does not, so such a type declares its own algebra to license less. The STRICT body (the operand's own
         * declaration only) and the INHERIT body (a traversal of its own through TheoryHelper) gave way to the store's one
         * traversal. A type whose contract declares no claim ({@code imperial}'s own {@code plus}) is still stopped at the
         * CLAIM, before any algebra is read.
         * <p>
         * {@link #byContract} is the loosest body: it hands {@code nat} int's ring, which
         * {@code catInstSetTest#testStrictLawResolution} flags.
         *
         * @param operand  the type being operated on
         * @param contract the n-tid of the claim being answered, whose dom is the implementation's carrier
         * @return the type whose algebra answers for it
         */
        private static Type algebraFor(final Type operand, final fURI contract) {
            return operand;
        }

        /**
         * PRE-SWITCH (non-strict) — exactly the read the retired LawTable made before the strict switch: the
         * CONTRACT's own carrier answers, so {@code plus?dom=/m/int} is read out of int's algebra whatever the
         * operand is and a nat operand inherits int's ring. Kept for comparison; it is the one body that changes
         * today's answers.
         */
        private static Type byContract(final fURI contract) {
            return null == contract ? null : algebraOf(contract.dom());
        }

        /**
         * Whether a declared dom ranges over every carrier: the universal type {@code #} or a generic variable.
         */
        private static boolean isUniversal(final fURI dom) {
            return null != dom && null != dom.basePath() && (dom.basePath().equals(ALL.basePath()) || dom.basePath().isGeneric());
        }

        /**
         * WHETHER EVERY CONTRACT THE OP DECLARES STATES THE LAW — the answer for an instruction that names no contract (a
         * bare chain instruction, before resolution), because the law then holds wherever dispatch resolves it. A law is
         * never guessed across types: this asks it of all of them. False when the op declares nothing, so an undeclared
         * op fails closed.
         */
        public static boolean declaresAtEveryContract(final fURI op, final Law law) {
            final List<Obj> claims = Machine.read(op.basePath().addQ(QCollection.DECQ)).stream().toList();
            return !claims.isEmpty() && claims.stream().allMatch(claim -> claim.isRec() && declares(claim.asRec(), law));
        }

        /**
         * THE GENERIC'S DECLARATION — the op's {@code ?decq} claim whose contract ranges over every carrier (a {@code #}
         * or type-variable dom), the answer when dispatch names no contract: a generic's laws hold at every instantiation
         * of its body. Dispatch misses {@code count?dom=#{*}} because {@link Type#isRootType()} compares the vid with its
         * coefficient; {@link #isUniversal} compares base paths.
         */
        private static Rec universalDeclared(final fURI base) {
            for (final Obj claim : Machine.read(base.addQ(QCollection.DECQ)).stream().toList()) {
                final Obj obj = claim.isRec() ? claim.asRec().atDirect(uri(OBJ)) : noobj();
                final Rec entry = obj.isInst() && isUniversal(obj.tid().dom()) ? declaredEntry(claim) : noobjRec();
                if (!entry.isNoObj())
                    return entry;
            }
            return noobjRec();
        }

        /**
         * A chain instruction keyed with its declared n-tid for the carrier it folds — the form {@link #combiner},
         * {@code Form.of} and every declaration lookup read before resolution. A fold whose argument holds folds,
         * {@code group([k⇒h])}, has those keyed too, since its combiner is computed from theirs. The instruction itself
         * when nothing declares it: an undeclared op matches no law-bearing slot, fail closed.
         */
        public static Inst keyed(final Inst inst, final Type carrier) {
            final Rec declared = declared(inst.tid().basePath(), carrier);
            if (declared.isNoObj())
                return inst;
            final Inst typed = inst.tid(declared.atDirect(OBJ).tid());
            if (!GROUP_INST_TID.equals(typed.tid().basePath()) || 1 != typed.args().count() || !typed.arg(0).isRec())
                return typed;
            final Map<Obj, Obj> spec = new LinkedHashMap<>();
            typed.arg(0).asRec().elements().forEach(kv -> spec.put(kv.jvm().get0(),
                                                                   kv.secondDirect().isInst() ? keyed(kv.secondDirect().asInst(), carrier) : kv.secondDirect()));
            return typed.args(lst(rec(spec)));
        }

        /**
         * THE COMBINER of a fold, computed and never declared: the fold its partials recombine through, so that
         * {@code (a ⊎ b)·r = (a·r ⊎ b·r)·combiner(r)} — Thm 19 with the re-application read off the theory. A stream is a
         * bag, so this is the universal property of the free commutative monoid: a fold that distributes is
         * {@code map(g)} followed by the fold of a commutative monoid, and its partials recombine through that fold.
         * <ul>
         *   <li>a fold declaring the laws itself is its own combiner — {@code sum}, {@code prod} — and the answer is
         *       {@code keyed} itself;</li>
         *   <li>a fold DEFINED as a pointwise map into one — its declared derivation, {@code r ↦ map(g)·f} —
         *       recombines through {@code f}, read off {@code r}'s target object (the carrier {@code f} folds): the
         *       equation run forward as an {@code update()} rule, its holes filled from {@code keyed}'s own arguments —
         *       {@code count ↦ map(1)·sum}, {@code order(#{?}::T@b) ↦ split([_])·kmerge(#{?}::T@b)}, which a bare
         *       {@code order()} matches too;</li>
         *   <li>a fold whose argument holds folds recombines POINTWISE through theirs — {@code group([k⇒h])}, see
         *       {@link #pointwise} — and its combiner is a chain rather than one instruction.</li>
         * </ul>
         * {@code keyed} carries its declared n-tid ({@link #keyed}). Null when the fold has none: {@code str} {@code sum}
         * (not commutative), an undeclared or non-reducing instruction, and {@code mean}, whose partials are no means at
         * all but a lift of each part ({@link #lifted}), so a lane does not run the fold as written.
         */
        public static Call combiner(final Inst keyed, final Law... laws) {
            final Rec entry = lawsOf(keyed.tid());
            if (entry.isNoObj() || Inst.Form.reducer != Inst.Form.of(keyed))
                return null;
            // a self-combining fold re-applies its own arguments at home, so a key among them must be blind to the point coefficient:
            // kmerge(cc()) would merge each lane's runs by partial point coefficients and home's by whole ones
            if (Arrays.stream(laws).allMatch(law -> declares(entry, law)))
                return keyed.args().elements().allMatch(Helper::coefficientBlind) ? keyed : null;
            if (GROUP_INST_TID.equals(keyed.tid().basePath()))
                return pointwise(keyed, laws);
            final Rec derivation = declaredDerivation(entry);
            if (derivation.isNoObj())
                return null;
            // the equation run forward: keyed binds the lhs's last instruction as update() binds a run (every name bound),
            // and the names its holes matched fill the rhs's last instruction -- the fold the partials recombine through
            final Inst derived = derivation.atDirect(uri(LHS)).asCode().insts().getLast();
            // A KEY THE COMBINER RE-APPLIES TO EACH MEMBER MUST BE BLIND TO POINT COEFFICIENT (coefficientBlind): order(cc()) would sort each
            // lane by its partial point coefficients and kmerge(cc()) would merge the runs by the whole ones, so nothing recombines it
            final Map<fURI, Obj> holes = Code.Helper.bind(List.of(keyed), List.of(derived));
            if (null == holes || !holes.values().stream().allMatch(Helper::coefficientBlind))
                return null;
            final Inst fold = Call.Helper.update(List.of(keyed),
                                                 rec(code(List.of(derived)), code(List.of(derivation.atDirect(uri(RHS)).asCode().insts().getLast())))).getFirst();
            // the definition's last step must itself be a FOLD of the target, declaring the laws -- a mapper that
            // happens to be monoidic and commutative (bool plus) recombines nothing
            final Rec declared = declared(fold.tid().basePath(), keyed.rng());
            return !declared.isNoObj() && Inst.Form.reducer == Inst.Form.of(fold.tid(declared.atDirect(OBJ).tid()))
                    && Arrays.stream(laws).allMatch(law -> declares(declared, law)) ? fold : null;
        }

        /**
         * A LIFTED CUT: what every lane runs in the cut's place, a summary of its part, and what home runs over the lanes'
         * summaries ({@link #lifted}).
         */
        public record Lift(List<Inst> lane, List<Inst> home) {
        }

        /**
         * THE FOLD, LIFTED, when it recombines through ITSELF (menu entry J, algebraic aggregates): read off a declared
         * derivation {@code r ↦ ℓ·r} whose rhs ends in the lhs's own fold, its holes filled from {@code keyed}'s
         * arguments. Every lane runs the lift {@code ℓ} in the fold's place, and home runs the rhs's last instruction, the
         * fold as the equation states it, over the lanes' summaries, whose type need not be the carrier's (an int's mean
         * lifts to reals). A keyed fold whose values are one lifted fold lifts per key ({@link #pointwiseLift}). The
         * equation alone is true of folds that do not distribute ({@code median ↦ split([median()])>>0·median}), so
         * declared in this form it states more: {@code ℓ} is a SUFFICIENT STATISTIC of {@code r}, itself a
         * self-combining fold, {@code (a+b)ℓ = (aℓ+bℓ)ℓ}. Then {@code (a+b)r = (a+b)ℓr = (aℓ+bℓ)ℓr = (aℓ+bℓ)r}, Thm 19
         * with every lane running {@code ℓ} and home re-applying {@code r}:
         * {@code mean?<=int{*}() ↦ split?<=int{*}([mean(),count()])·cc(_>>1)·>>0·mean()}. A lane answers its mean weighted
         * by its count, {@code {n}m}; the stream's sum adds the weights of equal means; and the weighted mean of the
         * partials is the mean of the whole. Null when the fold declares no such derivation, as every fold
         * {@link #combiner} recombines does: a lane runs that fold as written.
         */
        public static Lift lifted(final Inst keyed) {
            final Rec entry = lawsOf(keyed.tid());
            if (entry.isNoObj() || Inst.Form.reducer != Inst.Form.of(keyed))
                return null;
            if (GROUP_INST_TID.equals(keyed.tid().basePath()))
                return pointwiseLift(keyed);
            final Rec derivation = declaredDerivation(entry);
            if (derivation.isNoObj())
                return null;
            final Inst derived = derivation.atDirect(uri(LHS)).asCode().insts().getLast();
            final List<Inst> rhs = derivation.atDirect(uri(RHS)).asCode().insts();
            // a lift that already ends in the fold (r ↦ …·r·r) ships the fold's plain partials, which is self-combining
            // and is declared by laws, never by this form: the median and an unweighted mean would pass as sound
            if (2 > rhs.size() || !Inst.Helper.sameOp(derived, rhs.getLast()) || Inst.Helper.sameOp(derived, rhs.get(rhs.size() - 2)))
                return null;
            // its lanes re-apply the holes to parts whose point coefficients are partial, so each must be blind to the point coefficient (coefficientBlind)
            final Map<fURI, Obj> holes = Code.Helper.bind(List.of(keyed), List.of(derived));
            if (null == holes || !holes.values().stream().allMatch(Helper::coefficientBlind))
                return null;
            final List<Inst> lifted = Call.Helper.update(List.of(keyed), rec(code(List.of(derived)), code(rhs)));
            return new Lift(lifted.subList(0, lifted.size() - 1), List.of(lifted.getLast()));
        }

        /**
         * THE POINTWISE LIFT (menu entries G and J composed): a keyed fold whose values are one lifted fold,
         * {@code group([k⇒mean()])}, recombines per key through that fold after its lift. Every lane runs
         * {@code group([k⇒ℓ])}, answering each key's summary ({@code {n}m} for a mean), and home merges the lanes' recs,
         * which bags colliding summaries with their weights intact, then runs the fold per key over each bag:
         * {@code sum()==[_=>mean()]}, as {@link #pointwise} runs a combiner. The keys must be blind to the point coefficient
         * ({@link #coefficientBlind}), as a lane holds part of a value's. Null when a value is no lifted fold, or the values
         * differ, or a key reads the point coefficient.
         */
        private static Lift pointwiseLift(final Inst keyed) {
            if (1 != keyed.args().count() || !keyed.arg(0).isRec())
                return null;
            final List<Rel> spec = keyed.arg(0).asRec().elements().toList();
            final Obj fold = spec.isEmpty() ? null : spec.getFirst().secondDirect();
            if (null == fold || !fold.isInst() || !spec.stream().allMatch(kv -> kv.secondDirect().isInst()
                    && Inst.Helper.same(kv.secondDirect().asInst(), fold.asInst()) && coefficientBlind(kv.first())))
                return null;
            final Lift per = lifted(fold.asInst());
            if (null == per)
                return null;
            // the lane's group: each key's value is the lift, written as the chain writes it (resolved where it runs)
            final Map<Obj, Obj> lanes = new LinkedHashMap<>();
            spec.forEach(kv -> lanes.put(kv.first(), code(per.lane())));
            final Call merge = sum_().select_(rec(id_().tryToInst(), 1 == per.home().size() ? per.home().getFirst() : code(per.home())));
            return new Lift(List.of(instB(GROUP_INST_TID, lst(rec(lanes)))),
                            List.of(keyed(merge.insts().getFirst(), T(REC_TID)), merge.insts().getLast()));
        }

        /**
         * WHETHER A CODE IS BLIND TO POINT COEFFICIENT: the test a key passes before a combiner may re-apply it to each member, as
         * {@code order(s) ↦ split([_])·kmerge(s)} re-applies the sort's key at home. A shard parts a value's point coefficient across
         * its lanes, since equal members from two parts meet only in the branch's merge, so a lane holds part of a
         * coefficient, and a key whose answer reads it compares partial point coefficients in the lanes and whole ones at home. Each
         * instruction is judged by the contracts its op declares AT ITS ARITY ({@code cc()} by its reader alone), read
         * off each contract's own coefficients, never the op's declared form, which is one form per op. Each must be
         * unable to read the point coefficient: it takes one copy (a mapper, filter or flatmapper by its structure: the processor hands it a
         * single copy and the coefficient floats past it, Thm 6), or it is a typer (one copy too), or it is an identity
         * that hands every copy back ({@code id}'s barrier, which declares {@code unit}). A gather that reads copies is
         * refused: {@code cc()} answers the point coefficient, {@code count()} counts copies, and {@code skip(2)} drops them, so a lane
         * holding {@code {2}1} of a value's {@code {4}1} would skip all of it. Every code an instruction is handed must
         * be blind too. A literal is blind, and so is noobj, the absent key. An instruction nothing declares is not.
         */
        public static boolean coefficientBlind(final Obj code) {
            final List<Inst> insts = code.isObjInst() ? List.of(code.asInst()) : code.isCode() ? code.asCode().insts() : List.of();
            if (insts.isEmpty())
                return true;
            final Map<fURI, Claim> read = claims().read();
            return insts.stream().allMatch(inst -> {
                final List<Claim> contracts = read.entrySet().stream()
                        .filter(claim -> inst.tid().basePath().equals(claim.getKey().basePath())
                                && claim.getValue().inst().args().count() == inst.args().count())
                        .map(Map.Entry::getValue).toList();
                // each contract takes one copy by its own structure (Thm 6's floatable set, read off its coefficients, never
                // the op's declared form), or is a typer, or is an identity that hands every copy back
                return !contracts.isEmpty() && contracts.stream().allMatch(claim -> (!claim.inst().isGather()
                        && (claim.inst().isFilter() || claim.inst().isMap() || claim.inst().isFlatMap() || claim.inst().isScatter()))
                        || Inst.Form.typer == Inst.Form.of(claim.inst()) || claim.claimed().containsKey(Law.unit))
                        && inst.args().elements().allMatch(arg -> arg.isRel()
                        ? coefficientBlind(arg.asRel().first()) && coefficientBlind(arg.asRel().secondDirect())
                        : coefficientBlind(arg));
            });
        }

        /**
         * THE POINTWISE COMBINER. {@code group([k⇒h])} is a homomorphism from the bag into the recs of {@code h}'s monoid,
         * keyed by {@code k}: the partials merge by key, and each key's partials fold through {@code h}'s own combiner. So
         * it is computed from that combiner, never named — {@code sum()==[_=>combiner(h)]}: the rec {@code sum} (the deep
         * merge, which appends colliding partials into a bag — a lst kept whole, so an {@code order}'s sorted runs reach
         * {@code kmerge} as runs — and reads a bulked partial as its copies), then a per-key fold. Null, so nothing shards,
         * when a key reads the point coefficient ({@link #coefficientBlind}), when a value is not a fold with a combiner (a constant; {@code mean}
         * recombines per key through its lift, {@link #pointwiseLift}), or when the spec's entries fold differently
         * (a key keeps no record of the entry that claimed it, and the claim falls differently in every part, so even folds
         * with one combiner would mix).
         */
        private static Call pointwise(final Inst keyed, final Law... laws) {
            if (1 != keyed.args().count() || !keyed.arg(0).isRec())
                return null;
            final List<Obj> folds = keyed.arg(0).asRec().elements().map(Rel::secondDirect).toList();
            final Obj fold = folds.isEmpty() ? null : folds.getFirst();
            if (null == fold || !fold.isInst() || !folds.stream().allMatch(f -> f.isInst() && Inst.Helper.same(f.asInst(), fold.asInst())))
                return null;
            // A KEY THAT READS THE POINT COEFFICIENT PARTS ITS GROUPS ACROSS LANES (coefficientBlind): a lane keys a value by part of its point coefficient
            if (!keyed.arg(0).asRec().elements().allMatch(kv -> coefficientBlind(kv.first())))
                return null;
            final Obj perKey = perKey(fold, laws);
            if (null == perKey)
                return null;
            // THE PARTIALS ARE RECS, one per part, so the merge is rec's sum, keyed at rec as a chain instruction is
            // before resolution (keyed). Left bare behind a branch that hands on #{*}, the merge kept no range, and
            // the select after it bound the first contract of its family, uri's projection, which a rec cannot enter
            final Call merge = sum_().select_(rec(id_().tryToInst(), perKey));
            return code(List.of(keyed(merge.insts().getFirst(), T(REC_TID)), merge.insts().getLast()));
        }

        /**
         * The per-key fold of one spec value: its combiner, a self-combining fold emitted as the chain wrote it (its op
         * address, resolved where it runs). Null when the value is no fold with a combiner.
         */
        private static Obj perKey(final Obj value, final Law... laws) {
            if (!value.isInst())
                return null;
            final Call fold = combiner(value.asInst(), laws);
            if (null == fold)
                return null;
            return fold == value ? value.asInst().tid(value.asInst().tid().basePath()) : fold;
        }

        /**
         * The combiner under Thm 19's hypothesis — a partial recombines through a commutative monoid's fold.
         */
        public static Call combiner(final Inst keyed) {
            return combiner(keyed, Law.monoidic, Law.commutative);
        }

        /**
         * The combiner as the category names it — the declared n-tid of the edge the partials recombine through, an
         * address as {@code analysis.inverse} is one — or null when the fold has no combiner, or recombines through a
         * chain ({@link #pointwise}) that no single edge names.
         */
        public static fURI combinerOf(final Inst keyed) {
            final Call fold = combiner(keyed);
            if (null == fold || !fold.isInst())
                return null;
            if (fold == keyed)
                return keyed.tid();
            final Rec declared = declared(fold.asInst().tid().basePath(), keyed.rng());
            return declared.isNoObj() ? null : declared.atDirect(OBJ).tid();
        }

        /**
         * Read {@code once} on the selected contract. A resolved call can have a narrower domain than its
         * declaration. Match its body as well as its operation so a sibling overload inherits no claim.
         * The claims snapshot follows {@code ?decq} writes. An inline mtron instruction carries its own laws.
         */
        public static boolean firesOnce(final Inst inst) {
            final fURI tid = inst.tid();
            if (tid.hasQ(LAW) && M_ISA_INST_TID.equals(tid.basePath()))
                return declares(declaredRow(tid), Law.once);
            if (!Machine.loaded() || Thread.holdsLock(CLAIMED)) return false;
            // InstBuilder asks for the form while mounting each contract. Rebuilding all the
            // theory bindings after every staged write makes boot quadratic.
            if (!ONCE_CANDIDATES.contains(tid.basePath())) return false;
            final List<Claim> contracts = claims().once().get(tid.basePath());
            if (null == contracts) return false;
            boolean matched = false;
            for (final Claim claim : contracts) {
                if (inst.hasf() && (!claim.inst().hasf() || claim.inst().f().func() != inst.f().func())) continue;
                if (!claim.own() || !claim.claimed().containsKey(Law.once)) return false;
                matched = true;
            }
            return matched;
        }

        /**
         * Whether the inst declares the given process law — the guard a law-driven rewrite tests before firing.
         */
        public static boolean declares(final fURI instTid, final Law law) {
            return declares(lawsOf(instTid), law);
        }

        /**
         * Whether an instruction declares a process law for the carrier's type. The chain instruction carries no
         * endpoints (the rewriter runs before resolution), so the declaration is resolved by op address,
         * disambiguated by the operand type — never guessed across types.
         */
        public static boolean declares(final Inst inst, final Type carrier, final Law law) {
            return declares(declared(inst.tid().basePath(), carrier), law);
        }

        /**
         * Whether a declaration ({@link #lawsOf}, {@link #declared}) states the given process law in its {@code law} lst.
         */
        public static boolean declares(final Rec declared, final Law law) {
            final Obj laws = declared.atDirect(uri(LAW));
            return laws.isLst() && laws.asLst().lstValue().stream().anyMatch(l -> l.isUri() && l.uriValue().name().equals(law.name()));
        }

        /**
         * ALL DERIVATIONS A REWRITE CAN APPLY — the equations instructions declare beside themselves ({@code ?decq}),
         * each keyed by the contract that declares it, in the order the machine's instset lists them ({@link #claims}).
         * The key is where the equation speaks ({@link #selects}).
         */
        public static Map<fURI, Rec> derivations() {
            return Collections.unmodifiableMap(claims().derivations());
        }

        /**
         * EACH DERIVATION AS THE CONTRACTION A REWRITE APPLIES — its rhs, the primitive composition, to its lhs, the
         * derived instruction ({@code [rhs => lhs]}), keyed and ordered as {@link #derivations} keys them, and built once a
         * snapshot ({@link #claims}): built on every pass of every compile, they were a tenth of a one-step graph read's
         * compile (2026-12-23 profile).
         */
        public static Map<fURI, List<Rec>> contractions() {
            return claims().contractions();
        }

        /**
         * A LAW'S CLAIMANTS — the term ({@link #op}: its address with one named hole per argument slot) of every
         * registered instruction whose claim states {@code law} ({@link #claims}). Instructions sharing an op share the
         * term.
         */
        public static List<Inst> claimants(final Law law) {
            return claims().claimants().getOrDefault(law, List.of());
        }

        /**
         * A LAW'S RULES AS ITS CLAIMANTS BIND THEM (Marko, 2026-11-09) — a law's rules are stated in the name {@code op},
         * the instruction whose claim states the law (the law's rewrite, one of /m's), and every claimant fills {@code op} wherever it
         * stands. An {@code op} that states no argument is the claimant's term, holes and all, so a pair binds its operands
         * equal: involution's {@code op·op ⇝ ε}, bound by {@code neg}, is {@code neg()·neg() ⇝ ε}, and idempotent's
         * {@code op·op ⇝ op}, bound by bool's {@code plus}, is {@code plus(a0)·plus(a0) ⇝ plus(a0)}. An {@code op} that
         * states its own arguments is the claimant's operation over them: poset's {@code is(op(#::T@a))}, bound by
         * {@code gt}, is {@code is(gt(#::T@a))}. A rewrite matches and applies them in Java ({@code Call.Helper.update}),
         * where the law holds at the carrier.
         */
        public static List<Rec> claimed(final Rec rule, final Law law) {
            // BOUND ONCE PER SNAPSHOT: the binding is a function of the rule and the claims alone, and a law's rewrite asks
            // it on every pass with the same rule (its declared argument), so the snapshot keeps the last binding per law
            // for the rule it was made from; a retaken snapshot starts with none
            final Claims claims = claims();
            final Map.Entry<Rec, List<Rec>> kept = claims.claimed().get(law);
            if (null != kept && kept.getKey() == rule)
                return kept.getValue();
            final List<Rec> bound = new ArrayList<>();
            for (final Rel equation : rule.<Rel>elements().toList())
                if (equation.first().isCall() && equation.second().isCall())
                    for (final Inst term : claims.claimants().getOrDefault(law, List.of()))
                        bound.add(rec(fill(equation.first(), term), fill(equation.second(), term)));
            final List<Rec> claimed = List.copyOf(bound);
            claims.claimed().put(law, Map.entry(rule, claimed));
            return claimed;
        }

        /**
         * One side of a law's rule with {@code op} filled by a claimant's term, at any depth ({@link #claimed}).
         */
        private static Obj fill(final Obj side, final Inst term) {
            if (side.isInst()) {
                final Inst inst = side.asInst();
                if (OP.equals(inst.tid().name()))
                    return inst.args().isEmpty() ? term : instB(term.tid(), inst.args());
                return inst.args().isLst() ? inst.args(lst(inst.args().<Obj>elements().map(arg -> fill(arg, term)).toList())) : inst;
            }
            return side.isCall() ? code(side.asCall().insts().stream().map(inst -> fill(inst, term).asInst()).toList()) : side;
        }

        /**
         * A LAW'S LOCAL EQUATIONS, APPLIED IN JAVA (Marko, 2026-11-08): each {@code [lhs => rhs]} rule is a
         * {@link Call.Helper#update} over the chain's Code objects (matched and changed there, nothing evaluated), and a
         * matched run changes only where {@code admits} the code at the run's start, the law read at the carrier there. A
         * run whose instructions carry a coefficient stays: the rule's terms are unscaled, and {@code f{2}·f{2}} is no
         * {@code f·f}. EACH EQUATION RUNS ON ITS OWN, over the code the last one left, so the scan, the unscaled check and
         * {@code admits} all index the code that equation matches: a rec of two equations handed to {@code update} whole
         * was scanned for its first alone and checked against the code before the first had changed it.
         */
        public static Code rewrite(final Code code, final List<Rec> rules, final TriFunction<Code, Integer, Integer, Boolean> admits) {
            Code out = code;
            // THE EQUATIONS ARE READ OFF EACH RULE'S RAW MAP (Marko, 2026-11-25): elements() minted, and type-checked, a rel
            // per entry on every pass, about a sixth of the rewrite stage. A rel answers its raw entry unchanged when neither
            // side is an auto or an initial inst and the rec sits at coefficient one, which holds for every rule rec /m builds
            // (its constants, claimed()'s fill with its claimant insts, the theory rules, derivation_contraction's and
            // form_map_unwrap's recs) while no law claimant is an initial or an auto inst. A
            // user's ?decq derivation is read raw too, so the read fires no auto head in its rule
            for (final Map.Entry<Obj, Obj> equation : rules.stream().flatMap(rule -> rule.recValue().entrySet().stream()).toList()) {
                final Code scanned = out;
                // the chain's instructions, read once: insts() answers a copy per call
                final List<Inst> chain = scanned.insts();
                final List<Inst> pattern = equation.getKey().asCall().insts();
                // a rule naming an op the chain does not hold cannot match it, so it is not scanned at all: every element a
                // run must take ({+}# takes one at least, {*}# may take none) tests an instruction of the chain
                if (pattern.isEmpty() || !pattern.stream().allMatch(element -> element.tid().s().isZeroable()
                        || chain.stream().anyMatch(inst -> inst.tid().basePath().test(element.tid().basePath()))))
                    continue;
                final boolean unspanned = pattern.stream().allMatch(element -> element.tid().s().isOne());
                // A NAME INSIDE A CODE ARGUMENT BINDS ONLY FROM A CALL ({@link Code.Helper#bind}: a name declared inside a
                // code has nothing to bind in a value). So an unspanned rule whose code argument declares a name no other
                // place of the rule declares matches only where the chain holds a call in that argument's place, and a
                // chain with no such run is not bound against the rule at all: binding type-tests each value against the
                // code, and that test resolves the code. derivation_contraction's plus(map(#::T@b).neg()) against every
                // plus(2) was a quarter of a rewrite's samples (2026-11-25)
                if (unspanned) {
                    final Map<fURI, Integer> places = new HashMap<>();
                    final List<int[]> codes = new ArrayList<>();
                    final List<Set<fURI>> inside = new ArrayList<>();
                    for (int k = 0; k < pattern.size(); k++) {
                        final fURI own = Inst.Helper.name(pattern.get(k));
                        if (null != own)
                            places.merge(own, 1, Integer::sum);
                        if (!pattern.get(k).args().isLst())
                            continue;
                        for (int slot = 0; slot < pattern.get(k).args().count(); slot++) {
                            final Obj arg = pattern.get(k).arg(slot);
                            final Set<fURI> declared = new HashSet<>();
                            if (arg.isCall()) {
                                Inst.Helper.declarations(arg.asCall().insts(), declared);
                                codes.add(new int[]{k, slot});
                                inside.add(declared);
                            } else if (null != Inst.Helper.name(arg))
                                declared.add(Inst.Helper.name(arg));
                            declared.forEach(name -> places.merge(name, 1, Integer::sum));
                        }
                    }
                    final List<int[]> calls = IntStream.range(0, codes.size())
                            .filter(c -> inside.get(c).stream().anyMatch(name -> 1 == places.get(name)))
                            .mapToObj(codes::get)
                            .toList();
                    if (!calls.isEmpty() && IntStream.rangeClosed(0, chain.size() - pattern.size()).noneMatch(start ->
                                                                                                                      IntStream.range(0, pattern.size()).allMatch(k -> chain.get(start + k).tid().basePath().test(pattern.get(k).tid().basePath()))
                                                                                                                              && calls.stream().allMatch(place -> {
                                                                                                                          final Inst inst = chain.get(start + place[0]);
                                                                                                                          return inst.args().isLst() && place[1] < inst.args().count() && inst.arg(place[1]).isCall();
                                                                                                                      })))
                        continue;
                }
                // A LITERAL IN A RULE IS THAT VALUE (2026-11-25): the matcher type-tests an argument, and a call tests as any
                // value of its coefficient, since it computes later. So count = map(1).sum(), run backward, took
                // map(plus(2).mult(3)).sum() for map(1).sum(), and {1,2,3} answered 3, not 36. In an unspanned rule, a
                // number, a str, a bool or bytes holds only an equal argument in its place; a type is a hole and a code a
                // pattern, and the matcher binds both as before
                final List<Inst> next = Call.Helper.update(chain, equation.getKey(), equation.getValue(), (start, length) ->
                        chain.subList(start, start + length).stream().allMatch(inst -> inst.tid().s().isOne() && inst.tid().p().isOne())
                                && (!unspanned || IntStream.range(0, length).allMatch(k -> !pattern.get(k).args().isLst()
                                || IntStream.range(0, (int) pattern.get(k).args().count()).allMatch(slot -> {
                            final Obj literal = pattern.get(k).arg(slot);
                            return literal.isType() || !literal.isMono() || literal.isUri()
                                    || literal.equals(chain.get(start + k).arg(slot));
                        })))
                                && admits.apply(scanned, start, length));
                out = next.equals(chain) ? scanned : code(next);
            }
            return out;
        }

        /**
         * TWO ADDITIVE MEMBERS BEING THE SAME ELEMENT — the one test two of /m's branch rewrites share: {@code branch_collapse}
         * sums the members it finds the same, and {@code branch_factor} shares a head only when every member's head is the
         * same. An instruction is the same as {@link Inst.Helper#same} has it, the refined endpoints compared too, minus the
         * positional vid. A code member is the same when its instruction list is pairwise the same, the points
         * included up to the last inst: only the last inst's point is the member's multiplicity, as a point ahead of a
         * reducer is what the reducer reads ({@code 5.plus(1).count()} is 1 and {@code 5.plus{2}(1).count()} is 2). A
         * non-call member is the same when it is coefficient-less equal AND has the same span: its point is the
         * multiplicity the law sums, so it is deliberately OUT of the test, but a span is part of the term, as it is part
         * of an instruction. A type's span is its filter's power, so {@code {0}nat::T}, the identity, is no
         * {@code nat::T}, and a value's span is a run a branch keeps curled for the processor that unrolls it (Marko,
         * 2026-11-18), so {@code 6{2}} is no {@code 6}.
         */
        public static boolean sameMember(final Obj a, final Obj b) {
            if (a.isInst() && b.isInst()) {
                final Inst ai = a.asInst();
                final Inst bi = b.asInst();
                return Inst.Helper.same(ai, bi)
                        && ai.dom().equals(bi.dom())
                        && ai.rng().equals(bi.rng())
                        && Objects.equals(ai.f(), bi.f());
            }
            if (a.isCode() && b.isCode()) {
                final List<Inst> ai = a.asCode().insts();
                final List<Inst> bi = b.asCode().insts();
                if (ai.size() != bi.size())
                    return false;
                for (int i = 0; i < ai.size(); i++)
                    if (!sameMember(ai.get(i), bi.get(i)) || (i < ai.size() - 1 && !ai.get(i).tid().p().equals(bi.get(i).tid().p())))
                        return false;
                return true;
            }
            if (a instanceof Inst || b instanceof Inst || a instanceof Code || b instanceof Code)
                return false;
            return a.clessEquals(b) && Objects.equals(a.tid().s(), b.tid().s());
        }

        /**
         * A TERM AT ANOTHER POINT, its span kept ({@link Obj#p(cInt)}). A base type keeps its counts on its vid too (it is
         * named by it), so a type whose vid names its own type moves the point there as well, or {@code int{3}::T} at the
         * point 4 would be a type no {@code int{4}::T} equals.
         */
        public static Obj withPoint(final Obj term, final cInt point) {
            final Obj pointed = term.p(point);
            return pointed.isType() && null != pointed.vid() && pointed.vid().basePath().equals(pointed.tid().basePath()) ?
                    pointed.vid(pointed.vid().p(null == point || point.isOne() ? null : point)) : pointed;
        }

        /**
         * A THEORY'S RULES, BOUND — the rules the theory states in its own type ({@link TheoryHelper#stated}), filled in by
         * every instance of it a carrier declares ({@link #bind}). monoid_theory's {@code op(id) ⇝ ε} gives {@code plus(0)},
         * {@code mult(1)}, {@code plus("")}, …, and code's {@code id()}, since composition is adjacency; group_theory's
         * {@code op(a)·op(inv(a)) ⇝ ε} and {@code op(inv(a))·op(a) ⇝ ε} give int's {@code plus·minus} and {@code minus·plus},
         * and real's {@code mult·div} and {@code div·mult}. The rules are op-level, so a rewrite gates each at the chain's
         * carrier: a unit compares its operand, which a match only type-tests, and an inverse pair is the inverse the
         * carrier derives. Read off the carriers of the registered instructions ({@link #claims}).
         */
        public static List<Rec> rules(final fURI theory) {
            return claims().rules().getOrDefault(theory.basePath(), List.of());
        }

        /**
         * WHERE A CONTRACT'S CLAIM SPEAKS FOR A CHAIN — whether dispatch of {@code contract}'s op on {@code carrier} runs
         * that very contract ({@link #deduce}). A claim about an op the chain does not hold yet, a derivation's lhs,
         * holds only there: real's {@code div ≡ mult·inv} contracts a real's {@code mult(map(2.0).inv())}, never an
         * int's, whose truncating div declares no such equation. A contract whose dom ranges over every carrier speaks
         * at each; an unknown carrier ({@code #}) selects no other.
         */
        public static boolean selects(final Type carrier, final fURI contract) {
            if (isUniversal(contract.dom()))
                return true;
            final Inst selected = deduce(contract.basePath(), carrier);
            return null != selected && contract.equals(Inst.Helper.operationTid(selected.tid()));
        }
    }
}
