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
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.ReplicaHistory;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple.Pair;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * ALGEBRA TOOL — the claimed-law oracle: does a type's declared algebra satisfy the laws someone <em>claims</em>
 * it does?
 *
 * <p>A CLAIM IS AN ARGUMENT, NEVER A STORE READ. The laws arrive as a list, are tested against known-good probe
 * operands, and answered in a {@link Report}; nothing is written back to {@code ?decq}. That is the point: a claim
 * is a hypothesis, and an unverified hypothesis must not become a declaration.
 *
 * <p>WHERE THE ROLES COME FROM — the type's declared algebra ({@code object::T>>theory}): instance name → rec of role
 * → operation. {@link TheoryHelper#instances(Type)} serves it: the theory block of the {@code ?decq} declaration the
 * base carriers write at their type, read directly through {@code Machine.read} rather than through the categorical
 * lift only the (optional) category instset builds, so the tool answers on a plain boot. Role
 * pointers are read by {@link TheoryHelper#roleAddress} ({@code atDirect} plus {@link Obj.Helper#getPointer}).
 *
 * <p>WHICH OPERATIONS ARE ANALYZED — {@link #analyzeType(Type, List)} runs {@link #analyzeTypeInst(Type, Inst, List)}
 * for every role-bearing operation the type declares and unions the reports; {@link #analyzeTypeInst(Type, Inst,
 * List)} checks the claims against that one instruction.
 *
 * <p>PROBES — the analyzers take no sample argument, so one is looked up: first by the type's OWN address, where a
 * registration names a type and its two elements ({@link #registerSample(fURI, Obj, Obj)}, as the algebra tester
 * registers every type it verifies: a refinement whose tid is a base type, datetime's uri, is probed with values of
 * itself), then by its CARRIER tid, the built-in table, else the type's own declared {@code zero}/{@code one} — so
 * the tool answers for any mtron type, and answers {@code uncheckable "no probe"} when nothing names an element to
 * try. THE SECOND
 * OPERAND IS A SECOND, DISTINCT SAMPLE, not a derivation from the first: on a free monoid no term built from ONE
 * generator can falsify {@code a·b = b·a} (every {@code a^n} commutes with every {@code a^m}), so str's
 * concatenation — the canonical non-commutative claim — would be declared to hold if only one {@code "abc"}
 * existed. A carrier with no registered partner falls back to the probe itself (a weaker answer, and the reason
 * a validator with two distinct elements registers a sample). A DEGENERATE PAIR is refused, never compared: an
 * operand that is not a value of the carrier, or two identical operands, makes any agreement between the sides
 * evidence of nothing (see {@code AlgebraTool#degenerate}). A product that happens to EQUAL one of its operands is
 * NOT such a pair: that is absorption — a property of the operation (bool's {@code true ∨ false = true},
 * {@code true ∧ false = false}) — so the law is judged over it, never refused.
 *
 * <p>VERDICTS — {@code holds} (both sides equal), {@code failed} (they differ), {@code unchecked} (a role the law
 * needs is not declared for this operation — the over-claim case) and {@code uncheckable} (the law is about a
 * DIFFERENT SHAPE than this operation, or carries no runnable equation: {@code pure}, {@code nomadic}, …, or its
 * probe pair is degenerate — see {@link #matches} and {@code AlgebraTool#degenerate}). {@code ok} is true iff no
 * claim failed and none was unchecked: neither an uncheckable claim nor a degenerate probe is a failure. A judged
 * claim records BOTH evaluated sides as {@code got=>[lhs-result, rhs-result]}, so a broken side is visible in the
 * report instead of inferred from one rendered string.
 * <p>APPLICABILITY IS A SIGNATURE MATCH, NEVER A LADDER — {@link #matches} compares {@link Law#wrt()} with the
 * operation's contract (dom/rng with the poly {@code A} standing for the carrier, and arity only when the
 * signature declares {@code args}). A refused claim is a category error, so it answers {@code uncheckable} with
 * the law's structure named ({@code "the law is about inst?rng=bool&dom=A&args=[A]"}), and a declared law is held to the
 * same rule ({@code DeclarationValidationTest}).
 */
public final class AlgebraTool {

    private static final GraphittyLogger LOG = Graphitty.log(AlgebraTool.class);

    private AlgebraTool() {
    }

    /**
     * The roles a theory instance binds its operations under, an action's among them (action_theory).
     */
    private static final List<String> OP_ROLES = List.of(OP, ADD, MUL, OR, AND, JOIN, MEET, INV, NOT, ACTION);

    /**
     * THE LAWS AN ACTION STATES OVER TWO SORTS (Marko, 2026-12-10): the carrier's elements and the scalars the action
     * takes ({@link #action}). Its unit, {@code x·1 = x}, is the one equation it shares with a binary operation.
     */
    private static final List<Law> TWO_SORTED = List.of(Law.action, Law.absorbing, Law.left_distributive,
                                                        Law.right_distributive);

    /**
     * THE THEORY FORMS THAT STATE A GROUP — the instances an {@code inverse} claim reads ({@link #inverse}). An
     * operation bound by a lattice, boolean or plain monoid has no group inverse, so the group equation is not its law:
     * the claim is UNCHECKABLE there, never failed.
     */
    private static final List<fURI> GROUP_FORMS = List.of(mInstSet.RING_FORM, mInstSet.RING_FORM_A, mInstSet.RING_FORM_B, mInstSet.FIELD_FORM, mInstSet.NEAR_RING_FORM,
                                                          mInstSet.ADD_GROUP_FORM, mInstSet.MUL_GROUP_FORM, mInstSet.FREE_GROUPOID_FORM);
    /**
     * The additive roles of a theory instance.
     */
    private static final List<String> ADD_ROLES = List.of(ADD, OR, JOIN);
    /**
     * The multiplicative roles of a theory instance.
     */
    private static final List<String> MUL_ROLES = List.of(MUL, AND, MEET);

    /**
     * The operand slots the equations are rendered over — the same slots the algebra tests write a probe into
     * before dereferencing {@code *a}. They are ordinary memory cells: a call rewrites them. An identity or a zero
     * is read through {@link #operand}, which slots it at {@code d} or {@code z} when it is a value.
     */
    private static final String A = "*a";
    private static final String B = "*b";

    /**
     * THE PROBES — keyed by a type's address: the built-in table keys the base carriers by their tid, and a
     * registration ({@link #registerSample(fURI, Obj, Obj)}) keys any type by its own vid, so a refinement whose tid
     * is a base type (datetime's uri) is probed with values of itself, and one that registers none finds its base's.
     * Mutable, so the tool answers for ANY mtron type, not only the base carriers.
     */
    private static final Map<fURI, Pair<Obj, Obj>> SAMPLE = sample();

    /**
     * THE SCALARS AN ACTION IS PROBED WITH (Marko, 2026-12-11), keyed by carrier and operation.
     * On a uri, deriv takes prefix words while select takes masks. As a mask,
     * lst's own [1,2,3] only replaces. The first mask replaces with {@code e}, then sums three slots in a brace: code
     * ({@code plus(f)}, whose answer is itself a sum), a match ({@code ?(b)}, which keeps b and misses d) and a deletion
     * ({@code <>}). The second replaces with {@code g} and keeps the rest with a run, {@code {*}_}, so their product
     * keeps whatever the brace answered ({@link #compose}), and their sum is a sum of words. No other span is held, as
     * compose refuses one, and no code that reads its segment as an int, as the carrier's segments read as none. The
     * first leads with a uri: a mask of two instructions reads as a pair of reals, cmplx::T, whose plus a sum of masks
     * would run wherever /m/math is mounted. A carrier and operation with none here are probed as the sort's type is
     * ({@link #probe}).
     */
    private static final Map<Pair<fURI, fURI>, Pair<Obj, Obj>> SCALARS = Map.of(
            Pair.with(REL_TID.basePath(), mInstSet.DERIV_INST_TID), Pair.with(lst(rel(uri("a"), jnt(1))), lst(rel(jnt(1), uri("a")))),
            Pair.with(LST_TID.basePath(), mInstSet.DERIV_INST_TID), Pair.with(lst(jnt(1)), lst(jnt(2))),
            Pair.with(URI_TID.basePath(), mInstSet.DERIV_INST_TID), Pair.with(lst(uri("a")), lst(uri("b"))),
            Pair.with(URI_TID.basePath(), mInstSet.SELECT_INST_TID), Pair.with(
                    lst(uri("e"), objs(instB(mInstSet.PLUS_INST_TID, lst(uri("f"))),
                                       instB(mInstSet.ISA_INST_TID, lst(uri("b"))), uri())),
                    lst(uri("g"), instB(mInstSet.ID_INST_TID.s(cInt.MAYBESOME()), lst()))));

    /**
     * REGISTER A TYPE'S TWO ELEMENTS — the sample an equation's {@code *a} is written with and its distinct partner,
     * {@code *b}, keyed by the type's address (its vid), the key {@link #probe} reads first. Null
     * and {@code noobj} are ignored (an element that says nothing), which leaves what was there in charge.
     */
    public static void registerSample(final fURI type, final Obj sample, final Obj partner) {
        final Obj first = null == sample || sample.isNoObj() ? null : sample;
        final Obj second = null == partner || partner.isNoObj() ? null : partner;
        if (null == type || (null == first && null == second))
            return;
        final fURI key = null == type.basePath() ? type : type.basePath();
        SAMPLE.merge(key, Pair.with(first, second), AlgebraTool::overlay);
    }

    /**
     * Fill each missing operand in the override from the base pair.
     */
    private static Pair<Obj, Obj> overlay(final Pair<Obj, Obj> base, final Pair<Obj, Obj> override) {
        if (null == override)
            return base;
        if (null == base || (null != override.get0() && null != override.get1()))
            return override;
        return Pair.with(null == override.get0() ? base.get0() : override.get0(),
                         null == override.get1() ? base.get1() : override.get1());
    }

    private static Map<fURI, Pair<Obj, Obj>> sample() {
        final Map<fURI, Pair<Obj, Obj>> samples = new ConcurrentHashMap<>();
        samples.put(INT_TID.basePath(), Pair.with(jnt(23), jnt(12)));
        samples.put(REAL_TID.basePath(), Pair.with(real(23.5d), real(12.5d)));
        samples.put(STR_TID.basePath(), Pair.with(str("abc"), str("xyz")));
        samples.put(BOOL_TID.basePath(), Pair.with(bool(true), bool(false)));
        samples.put(BYTES_TID.basePath(), Pair.with(
                bytes(ByteBuffer.wrap(new byte[]{1, 2, 3})), bytes(ByteBuffer.wrap(new byte[]{4, 5, 6}))));
        samples.put(URI_TID.basePath(), Pair.with(uri(f("/a/b")), uri(f("/c/d"))));
        samples.put(LST_TID.basePath(), Pair.with(lst(jnt(1), jnt(2), jnt(3)), lst(jnt(4), jnt(5), jnt(6))));
        // rec's partner MEETS the probe [a=>1,b=>2]: its keys 1 and 2 are the probe's ends and its end a is a probe key,
        // so the traversal join builds traversals both ways ([a=>[1=>a],b=>[2=>c]] one way, [1=>[a=>1]] the other) and
        // associativity and distributivity are tested on traversals, not on [=>] = [=>]
        samples.put(REC_TID.basePath(), Pair.with(
                MRec.rec(uri("a"), jnt(1), uri("b"), jnt(2)), MRec.rec(jnt(1), uri("a"), jnt(2), uri("c"))));
        // rel's partner MEETS the probe a=>1 at both ends (a=>1 · 1=>a is a=>a, 1=>a · a=>1 is 1=>1), so composition
        // is tested on arrows: a partner that meets neither end composes to noobj, and every check is noobj = noobj
        samples.put(REL_TID.basePath(), Pair.with(rel(uri("a"), jnt(1)), rel(jnt(1), uri("a"))));
        samples.put(CODE_TID.basePath(), Pair.with(null, instB(mInstSet.END_INST_TID, lst())));
        return samples;
    }

    /* ------------------------------------------------------------------ the public analyzers */

    /**
     * THE AUDIT OF A TYPE'S ALGEBRA (Marko, 2026-12-02: a tool for users and for creating types, not a test's alone) —
     * where the type's algebra comes from, now that a type that declares nothing reads the first declaration on its path
     * ({@code QCollection.decQ}), and what that means for it. The report is a rec:
     * <ul>
     *   <li>{@code type} — the type audited;</li>
     *   <li>{@code obj} — the obj of the declaration the type reads, which names the type that declared it: itself, an
     *       ancestor, or noobj when nothing on its path declares one. The store does not check that name against the
     *       address, so a declaration that names another type is reported as that type's;</li>
     *   <li>{@code theory} — the names of that declaration's theory instances;</li>
     *   <li>{@code structural} — whether a predicate stands between the type and that declaration, its own included. Its
     *       operations can then leave it, so the laws it reads hold only where they stay inside, while a rewrite uses them
     *       all the same: such a type declares its own algebra to license less;</li>
     *   <li>{@code order} — whether it can be compared: the order role {@code ObjComparator} reads.</li>
     * </ul>
     * A one-off type, bound by a relative name, reads its parent's ({@link QCollection#declaration}); an unnamed
     * refinement is named by its tid, and reads that type's. An instruction set's types are audited one at a time
     * ({@code instset.types()}), which is the report of what each of them is missing.
     */
    public static Rec audit(final Type type) {
        final Rec declared = QCollection.declaration(type).orElse(rec0());
        final Obj declarer = declared.atDirect(uri(OBJ));
        // the declarer lies on the type's path, so the type's predicate stack is the larger exactly when a predicate
        // stands between them. The declarer is read again at its address: a declaration made by address (TypeBuilder's
        // declare) names a bare pointer to its type, which carries no predicate
        final boolean structural = declarer.isType() && null != declarer.asType().vid()
                && type.predicateStack().size() > T(declarer.asType().vid()).predicateStack().size();
        final Map<Obj, Obj> report = new LinkedHashMap<>();
        report.put(uri(TYPE), type);
        report.put(uri(OBJ), declarer);
        report.put(uri(THEORY), lst(new ArrayList<>(declared.atDirect(uri(THEORY)).orElse(rec0()).jvm().keySet())));
        report.put(uri(STRUCTURAL), bool(structural));
        report.put(uri(ORDER), bool(!TheoryHelper.inst(type, mInstSet.POSET_FORM, ORDER).isNoObj()));
        return MRec.rec(report);
    }

    /**
     * Validate the CLAIMED laws against a type: every role-bearing operation the type declares is analyzed and
     * the verdicts are unioned in declaration order. A type that declares no operation leaves every operation's
     * claim {@code unchecked} — a claim about an algebra that was never written is exactly the over-claim the tool
     * exists to expose. A {@code poset} claim is no operation's: it is judged once, over the order the type declares
     * ({@link #poset}), whether or not the type declares an operation.
     */
    public static Report analyzeType(final Type type, final List<Law> claimedLaws) {
        return analyzeType(type, claimedLaws, null);
    }

    /** Evaluate the selected instance's stored rules over all assignments from the supplied sample pool. */
    public static boolean verify(final Rec theoryInstance, final List<Type> carriers, final List<List<Obj>> samples) {
        return verifyInstance(theoryInstance, carriers, samples, new HashSet<>());
    }

    private static Rec instanceRules(final Rec instance) {
        final Rec rules = TheoryHelper.rules(instance.tid());
        if (!instance.type().pathIncludes(mInstSet.POSET_THEORY_TYPE)) return rules;
        if (!instance.has(ORDER) && !instance.has(LEQ) && !instance.has(GEQ))
            throw MTronException.of("poset requires order, leq, or geq");
        final Obj law = uri(Law.poset.name());
        final List<Obj> motifs = new ArrayList<>();
        // The base poset's alternatives depend on the supplied roles. Child rules are requirements in their own right.
        final List<Obj> all = rules.atDirect(law).lstValue();
        final List<Obj> base = TheoryHelper.stated(mInstSet.POSET_THEORY_TID, RULE).asRec().atDirect(law).lstValue();
        for (final Obj motif : base) {
            final Set<String> slots = new HashSet<>();
            verifySlots(motif, slots);
            if (List.of(ORDER, LEQ, GEQ).stream().noneMatch(role -> slots.contains(role) && !instance.has(role)))
                motifs.add(motif);
        }
        motifs.addAll(all.subList(base.size(), all.size()));
        final Map<Obj, Obj> selected = new LinkedHashMap<>(rules.jvm());
        selected.put(law, lst(motifs));
        return MRec.rec(selected);
    }

    private static boolean verifyInstance(final Rec instance, final List<Type> carriers, final List<List<Obj>> samples,
                                          final Set<fURI> active) {
        if (!active.add(instance.tid())) throw MTronException.of("cyclic theory binding at %s", instance.tid());
        try {
            final Rec rules = instanceRules(instance);
            final List<Obj> components = TheoryHelper.declarations(instance.tid(), THEORY);
            if (instance.type().pathIncludes(mInstSet.MONOID_ACTION_THEORY_TYPE)) {
                if (carriers.size() != 2 || samples.size() != 2)
                    throw MTronException.of("verify requires carrier and scalar sample pools for %s", instance.tid());
                final Rec scalar = scalarMonoid(instance, carriers.get(1));
                if (scalar.isEmpty()) throw MTronException.of("the scalar carrier declares no monoid for %s", instance.atDirect(uri(MONOID)));
                if (!verifyInstance(scalar, List.of(carriers.get(1)), List.of(samples.get(1)), active)) return false;
            }
            if (rules.isEmpty() && components.isEmpty()) throw MTronException.of("no stored rules for %s", instance.tid());
            if (!rules.isEmpty() && !verify(instance, carriers, samples, rules, null, false)) return false;
            for (final Obj declarations : components) {
                for (final var entry : declarations.recValue().entrySet()) {
                    final Rec specification = entry.getValue().asRec();
                    final Rec projected = project(instance, carriers.getFirst(), entry.getKey(), specification);
                    if (!projected.isEmpty() && !verifyInstance(projected, carriers, samples, active))
                        return false;
                }
            }
            return true;
        } finally {
            active.remove(instance.tid());
        }
    }

    private static Rec project(final Rec instance, final Type carrier, final Obj component, final Rec specification) {
        final Map<Obj, Obj> bindings = new LinkedHashMap<>();
        for (final var role : specification.at(uri(ROLE)).recValue().entrySet()) {
            final Obj source = role.getValue();
            final Obj value;
            if (source.isInst()) value = source.apply(instance);
            else if (source.isLst()) {
                final List<Obj> path = source.lstValue();
                if (path.size() != 2 || !path.getFirst().isUri() || !path.getLast().isUri())
                    throw MTronException.of("expected [theory form, role] in %s", source);
                value = TheoryHelper.instance(carrier, path.getFirst().uriValue()).at(path.getLast());
            } else value = source.isUri() ? instance.at(source) : source;
            if (value.isNoObj() && role.getKey().c().min() == 0) continue;
            if (value.isNoObj() && component.c().min() == 0) return rec0();
            if (value.isNoObj()) throw MTronException.of("missing role %s for %s", role.getValue(), component);
            bindings.put(role.getKey().c(cInt.ONE()), value);
        }
        return MRec.rec(bindings, specification.at(uri(TYPE)).uriValue(), null);
    }

    private static boolean verify(final Rec theoryInstance, final Type carrier, final List<Obj> samples, final Rec rules,
                                  final EquationCheck check, final boolean assigned) {
        return verify(theoryInstance, List.of(carrier), List.of(samples), rules, check, assigned);
    }

    private static boolean verify(final Rec theoryInstance, final List<Type> carriers, final List<List<Obj>> samplePools,
                                  final Rec rules, final EquationCheck check, final boolean assigned) {
        if (carriers.isEmpty() || carriers.size() != samplePools.size())
            throw MTronException.of("verify requires one sample pool per carrier");
        final List<Obj> sortDeclarations = TheoryHelper.declarations(theoryInstance.tid(), "sort");
        final Obj sorts = sortDeclarations.isEmpty() ? noobj() : sortDeclarations.getLast();
        final List<Obj> declarations = sorts.isNoObj() ? List.of(lst(uri("A"), uri("a"), uri("b"), uri("c"))) : sorts.lstValue();
        if (carriers.size() != declarations.size())
            throw MTronException.of("verify requires %s carriers for %s", declarations.size(), theoryInstance.tid());
        final Machine frame = Machine.current().push();
        try {
            final Map<String, List<Obj>> pools = new LinkedHashMap<>();
            final Map<String, Type> poolCarriers = new HashMap<>();
            final Set<String> carrierSlots = new LinkedHashSet<>();
            final Map<fURI, fURI> signedSlots = new HashMap<>();
            for (int i = 0; i < carriers.size(); i++) {
                final Type type = carriers.get(i);
                final List<Obj> pool = samplePools.get(i);
                if (pool.isEmpty()) throw MTronException.of("empty verify sample pool for %s", type);
                for (final Obj sample : pool)
                    if (sample.isFail() || !sample.test(type))
                        throw MTronException.of("verify sample %s is outside %s", sample, type);
                final List<Obj> names = declarations.get(i).lstValue();
                if (names.size() < 2) throw MTronException.of("verify sort requires carrier and sample slot names");
                for (final Obj name : names) {
                    final String key = name.uriValue().toString();
                    if (pools.containsKey(key) || carrierSlots.contains(key) || theoryInstance.has(key))
                        throw MTronException.of("duplicate verify slot %s", key);
                    if (name == names.getFirst()) {
                        carrierSlots.add(key);
                        slot("$" + key, type);
                    } else {
                        pools.put(key, pool);
                        poolCarriers.put(key, type);
                        if (type.c().min() == null || type.c().min() < 0)
                            signedSlots.put(f("$" + key), type.vid().c(type.c()));
                    }
                }
            }
            final Type carrier = carriers.getFirst();
            final List<Obj> samples = samplePools.getFirst();
            // Try the two distinct report operands first, then cover the entire Cartesian product.
            if (assigned) {
                pools.put("a", List.of(samples.get(0)));
                pools.put("b", List.of(samples.get(1)));
                pools.put("c", List.of(samples.get(2)));
            } else if (samples.size() > 1 && check != null) {
                final List<Obj> partners = new ArrayList<>(samples);
                Collections.rotate(partners, -1);
                pools.put("b", partners);
            }
            boolean streamEquality = false;
            for (final Obj key : theoryInstance.jvm().keySet()) {
                final Obj value = theoryInstance.at(key);
                if (null == carrier.c().max() && value.isObjInst() && value.asInst().isGather())
                    streamEquality = true;
                if (value.isNoObj() || value.isFail()) throw MTronException.of("unresolved verify role %s", key);
                slot("$" + key.uriValue(), value);
            }
            if (theoryInstance.type().pathIncludes(mInstSet.MONOID_ACTION_THEORY_TYPE)) {
                final Rec monoid = scalarMonoid(theoryInstance, carriers.get(1));
                if (monoid.isEmpty()) throw MTronException.of("the scalar carrier declares no monoid for %s", theoryInstance.atDirect(uri(MONOID)));
                slot("$scalar_op", monoid.at(uri(OP)));
                slot("$scalar_id", monoid.at(uri(ID)));
                carrierSlots.add("scalar_op");
                carrierSlots.add("scalar_id");
            }
            if (theoryInstance.has(OUT_I) && GRAPH_LAWS.stream().anyMatch(law -> rules.has(law.name())))
                pools.put("b", graphTargets(theoryInstance, carrier, samples, rules.has(Law.binary_incidence.name())));
            if (theoryInstance.has(ISA_EDGE)) {
                final Obj predicate = theoryInstance.at(f(ISA_EDGE));
                graphSorts(pools, predicate, samples, "va", "ea");
                graphSorts(pools, predicate, pools.get("b"), "vb", "eb");
                Stream.of("va", "ea", "vb", "eb").forEach(sort -> poolCarriers.put(sort, carrier));
            }
            // A POOL OF SEVERAL TYPES IS READ AS ITS CARRIER: a motif's code is resolved once for its every assignment,
            // so a read typed by the type the slot held first refused a sample of another (pgrph::T's vertices, a
            // person's record and then a software's: "from rhs does not match inst range"). Only its reads are typed:
            // its roles stay the slots they are
            final Map<fURI, fURI> mixed = new HashMap<>();
            pools.forEach((key, pool) -> {
                final Type poolCarrier = poolCarriers.getOrDefault(key, carrier);
                if (!signedSlots.containsKey(f("$" + key)) && pool.stream().map(Obj::tid).distinct().count() > 1)
                    mixed.put(f("$" + key), null == poolCarrier.vid() ? poolCarrier.tid() : poolCarrier.vid());
            });
            // A MOTIF IS COMPILED ONCE PER VERIFY (2026-12-16): it runs for every assignment of its pools, and its compile
            // was most of each run. The compiler types *$a by the type of the value the slot holds, so where every pool
            // holds scalars of one type the code compiled for one assignment is the code of each, and its arguments are
            // prepared once (Processor.Helper.withPreparedArguments). A pool of recs, or of mixed types, compiles every run
            final Map<Obj, Code> compiled = pools.values().stream()
                    .allMatch(pool -> pool.stream().allMatch(sample -> sample.isMono() && sample.tid().equals(pool.getFirst().tid())))
                    ? new IdentityHashMap<>() : null;
            final boolean streams = streamEquality;
            final Supplier<Obj> motifs = () -> {
                for (final Map.Entry<Obj, Obj> law : rules.jvm().entrySet()) {
                    if (!law.getValue().isLst() || law.getValue().lstValue().isEmpty())
                        throw MTronException.of("no motifs for %s", law.getKey());
                    for (final Obj motif : law.getValue().lstValue()) {
                        if (!motif.isCall()) throw MTronException.of("invalid motif for %s: %s", law.getKey(), motif);
                        final Set<String> slots = new LinkedHashSet<>();
                        verifySlots(motif, slots);
                        final List<String> variables = new ArrayList<>();
                        for (final String name : slots) {
                            if (pools.containsKey(name)) {
                                if (pools.get(name).isEmpty()) throw MTronException.of("no verify sample for $%s", name);
                                variables.add(name);
                            } else if (!carrierSlots.contains(name) && !theoryInstance.jvm().containsKey(uri(name)))
                                throw MTronException.of("missing verify role $%s for %s", name, law.getKey());
                        }
                        final Obj signed = signedSlots.isEmpty() ? motif : qualifyReads(motif, signedSlots, theoryInstance);
                        final Obj bound = mixed.isEmpty() ? signed : qualifyReads(signed, mixed, null);
                        if (!verifyAssignments(bound, variables, pools, 0, check, streams, compiled)) return bool(false);
                    }
                }
                return bool(true);
            };
            return (null == compiled ? motifs.get() : Processor.Helper.withPreparedArguments(motifs)).boolValue();
        } finally {
            frame.pop();
        }
    }

    /**
     * Carry the signed sample range through its slot reads and the operations bound by the theory; with no instance, a
     * range through the slot reads alone.
     */
    private static Obj qualifyReads(final Obj term, final Map<fURI, fURI> ranges, final Rec instance) {
        if (term.isNoObj()) return term;
        if (term.isObjInst()) {
            final Inst step = term.asInst();
            final fURI name = step.tid().basePath();
            if (mInstSet.FROM_INST_TID.equals(name) && !step.tid().hasRng() && step.arg(0).isUri()) {
                final fURI range = ranges.get(step.arg(0).uriValue());
                if (range != null) return step.tid(step.tid().rng(range));
            }
            final Poly<?, ?> args = qualifyReads(step.args(), ranges, instance).asPoly();
            if (null != instance && name.toString().startsWith("$") && name.equals(step.tid().removeQ(f(ARGS)))) {
                final Obj role = instance.at(uri(name.toString().substring(1)));
                if (role.isObjInst()) return role.asInst().args(args);
            }
            return step.args(args);
        }
        if (term.isObjCall())
            return term.jvm(term.asCall().insts().stream().map(step -> qualifyReads(step, ranges, instance).asInst()).toList());
        if (term.isLst()) return term.jvm(term.lstValue().stream().map(arg -> qualifyReads(arg, ranges, instance)).toList());
        if (term.isRec()) {
            final Map<Obj, Obj> args = new LinkedHashMap<>();
            term.recValue().forEach((key, arg) -> args.put(qualifyReads(key, ranges, instance), qualifyReads(arg, ranges, instance)));
            return term.jvm(args);
        }
        return term;
    }

    private static void verifySlots(final Obj expression, final Set<String> slots) {
        if (expression.isUri()) {
            final String name = expression.uriValue().toString();
            if (name.startsWith("$")) slots.add(name.substring(1));
        } else if (expression.isCall()) {
            for (final Inst inst : expression.asCall().insts()) {
                final String name = inst.tid().basePath().toString();
                if (name.startsWith("$")) slots.add(name.substring(1));
                verifySlots(inst.args(), slots);
            }
        } else if (expression.isLst()) {
            expression.lstValue().forEach(arg -> verifySlots(arg, slots));
        } else if (expression.isRec()) {
            expression.asRec().jvm().forEach((key, value) -> {
                verifySlots(key, slots);
                verifySlots(value, slots);
            });
        }
    }

    private static boolean verifyAssignments(final Obj motif, final List<String> variables,
                                        final Map<String, List<Obj>> pools, final int index,
                                             final EquationCheck check, final boolean streamEquality,
                                             final Map<Obj, Code> compiled) {
        if (index == variables.size()) {
            final Obj result = check == null ? (streamEquality ? streamTerm(motif, compiled) : run(motif, compiled))
                    : check.apply(motif, streamEquality, compiled);
            if (!result.isBool() || !result.c().isOne())
                throw MTronException.of("verify expected one boolean from %s, got %s", motif, result);
            return result.boolValue();
        }
        final String name = variables.get(index);
        for (final Obj sample : pools.get(name)) {
            slot("$" + name, sample);
            if (!verifyAssignments(motif, variables, pools, index + 1, check, streamEquality, compiled)) return false;
        }
        return true;
    }

    /**
     * Apply a term as {@link Machine#evaluate(Obj, Code)} does, with its compile kept in {@code compiled} for the next
     * assignment of the same verify; a null map compiles it every time.
     */
    private static Obj run(final Obj term, final Map<Obj, Code> compiled) {
        final Call call = null == compiled || !term.isCode() || null != ReplicaHistory.probe(term.tid())
                ? null : term.asCode().tryToInst();
        if (null == call || !call.isCode())
            return term.apply();
        final Machine machine = Machine.current();
        Code code = compiled.get(term);
        if (null == code) {
            final Obj made = machine.compiler().process().apply(call);
            if (!made.isCode())
                return term.apply();
            code = made.asCode();
            compiled.put(term, code);
        }
        return machine.processor().apply(code, machine.compiler().process().plan(code)).apply(noobj());
    }

    /** A closed equation on streams compares both complete sides, including the empty stream. */
    private static Obj streamTerm(final Obj term, final Map<Obj, Code> compiled) {
        if (term.isObjCall()) {
            final List<Inst> steps = term.asCall().insts();
            if (steps.size() > 1 && closedEquality(steps.getLast())) {
                final Obj left = streamTerm(Call.from(steps.subList(0, steps.size() - 1)), compiled);
                final Obj right = streamTerm(steps.getLast().arg(0), compiled);
                return equalTerms(left, right);
            }
        }
        return run(term, compiled);
    }

    private static boolean closedEquality(final Inst step) {
        if (!mInstSet.EQ_INST_TID.equals(step.tid().basePath()) || step.hasf()
                || !mInstSet.EQ_INST_TID.equals(step.tid().removeQ(f(ARGS)))) return false;
        final Obj rhs = step.arg(0);
        if (!rhs.isObjCall()) return rhs.isBool() || rhs.isRel() || rhs.isObjs() || rhs.isNoObj();
        final List<Inst> steps = rhs.asCall().insts();
        if (steps.isEmpty()) return false;
        return mInstSet.FROM_INST_TID.equals(steps.getFirst().tid().basePath())
                && steps.getFirst().arg(0).isUri() && !steps.getFirst().arg(0).asUri().hasTemplates();
    }

    private static Obj equalTerms(final Obj left, final Obj right) {
        if (left.isFail()) return left;
        if (right.isFail()) return right;
        return bool(left.equals(right) || Rel.Helper.equalGraphs(left, right));
    }

    /**
     * Samples for one graph instance. The sample binding identifies which objects play each role. A graph whose type is
     * the graph itself, a structure of several sorts, also names its elements' carrier and every element it holds
     * ({@link #of}); a graph whose type's values are its elements needs neither.
     */
    public record GraphSamples(Obj va, Obj vb, Obj ea, Obj eb, Type labelCarrier, List<Obj> labels, Type carrier,
                               List<Obj> elements) {
        public GraphSamples(final Obj va, final Obj vb, final Obj ea, final Obj eb) {
            this(va, vb, ea, eb, null, List.of());
        }

        public GraphSamples(final Obj va, final Obj vb, final Obj ea, final Obj eb, final Type labelCarrier, final List<Obj> labels) {
            this(va, vb, ea, eb, labelCarrier, labels, null, List.of());
        }

        /**
         * THE SORTS A STRUCTURE HOLDS (Marko, 2026-12-27: "pgrph::T will be the first multi-sorted algebra ... where to
         * get the two carriers from pgrph. namely V and E's data"): a graph value holds its vertices at one key and its
         * edges at another, so its elements are no values of its type. Every element it holds is a sample (Marko: "just
         * give it the tinkerpop modern graph and all vertices and all edges as samples"), the first two of each sort the
         * named pairs, and their carrier is the sum of the types the two keys' data have (pgrph::T's V and E: a vertex's
         * record and an edge's relation, rec + rel).
         *
         * @throws MTronException when the graph holds fewer than two vertices or two edges, which the named pairs need
         */
        public static GraphSamples of(final Obj graph, final Obj vertices, final Obj edges, final Type labelCarrier,
                                      final List<Obj> labels) {
            final List<Obj> vs = graph.asRec().at(vertices).stream().toList();
            final List<Obj> es = graph.asRec().at(edges).stream().toList();
            if (vs.size() < 2 || es.size() < 2)
                throw MTronException.of("a graph's samples need two vertices and two edges at least, its named pairs: "
                        + "%s holds %s at %s and %s at %s", graph.tid(), vs.size(), vertices, es.size(), edges);
            final fURI carrier = Stream.concat(vs.stream(), es.stream()).map(element -> element.baseTypeID().basePath())
                    .distinct().reduce(fURI::plus).orElseThrow();
            return new GraphSamples(vs.get(0), vs.get(1), es.get(0), es.get(1), labelCarrier, labels, T(carrier),
                    Stream.concat(vs.stream(), es.stream()).toList());
        }
    }

    public static Report analyzeType(final Type type, final List<Law> claimedLaws, final GraphSamples graphSamples) {
        return analyzeType(type, claimedLaws, graphSamples, null);
    }

    /** With a third example operand, bind a, b and c positionally to the two registered samples and that operand. */
    static Report analyzeType(final Type type, final List<Law> claimedLaws, final GraphSamples graphSamples, final Obj third) {
        final List<Law> claimed = null == claimedLaws ? List.of() : claimedLaws;
        // THE ORDER IS THE TYPE'S, NOT AN OPERATION'S (Marko, 2026-12-02): a poset claim is judged once, by the poset
        // handler, over the order the type declares and the comparisons its values dispatch to; every other claim is
        // judged per operation
        final List<Report> reports = new ArrayList<>();
        if (claimed.contains(Law.poset))
            reports.add(report(type, null, claimed, poset(type)));
        final List<Law> graph = claimed.stream().filter(GRAPH_LAWS::contains).toList();
        if (!graph.isEmpty())
            reports.add(report(type, null, graph, graph(type, graph, graphSamples)));
        // THE SUMMANDS ARE THE TYPE'S, NOT AN OPERATION'S (Marko, 2026-12-18): a polynomial's laws are about its expand
        // and factor, which no operation role names, so they are judged once, by the rules the polynomial theory states
        final List<Law> summands = TheoryHelper.instance(type, mInstSet.POLYNOMIAL_FORM).isEmpty() ? List.of()
                : claimed.stream().filter(POLYNOMIAL_LAWS::contains).toList();
        if (!summands.isEmpty())
            reports.add(report(type, null, summands, polynomial(type, summands, third)));
        final List<Law> operational = claimed.stream()
                .filter(law -> Law.poset != law && !GRAPH_LAWS.contains(law) && !summands.contains(law)).toList();
        final List<Op> ops = opsOf(type);
        if (ops.isEmpty()) {
            final List<Result> results = new ArrayList<>();
            for (final Law law : operational)
                results.add(Result.unchecked(law, OP, "the type declares no role-bearing operation"));
            reports.add(report(type, null, claimed, results));
            return merge(type, reports);
        }
        // COMMUTATIVITY IS THE INSTRUCTION'S OWN LAW (Marko, 2026-11-25): a type's claims are the laws of its theories,
        // and a commutative one is about the operation that declares it. Every operation's x·y = y·x is run, and its
        // instruction's Law.commutative reads the verdict: a declared law is judged like any other, so a wrong one
        // fails, one verified but undeclared is warned of (a declaration forgotten), and an operation that declares
        // none and does not commute answers it uncheckable, as lst's and rec's products do (concatenation and the traversal
        // join, beside a plus that declares it). A claim no bound instruction declares is the type's alone, so it is
        // judged on every operation and an over-claim is still exposed (str's concatenation). Asked of one operation
        // alone (analyzeTypeInst), the law is judged like any other. IDEMPOTENCE IS ONE TOO (2026-12-03): a lattice's
        // meet and join declare it, and rec's plus and mult (a bag's sum, the traversal join) are not idempotent. SO IS
        // ABSORPTION (2026-12-10): the hole absorbs uri's action, select, and its product, and no sum absorbs anything
        final List<Law> own = Stream.of(Law.commutative, Law.idempotent, Law.absorbing).filter(operational::contains)
                .toList();
        for (final Op op : ops) {
            final List<Law> applicable = new ArrayList<>(operational);
            applicable.removeAll(own);
            final List<Result> results = new ArrayList<>();
            // Associativity in a monoid action belongs to the scalar product. The action has its own law.
            if (ACTION.equals(op.role()) && !declares(type, op, Law.monoidic) && applicable.remove(Law.monoidic))
                results.add(Result.uncheckable(Law.monoidic, ACTION, "the action declares no monoidic law"));
            results.addAll(check(type, op, applicable, third));
            for (final Law law : own) {
                final boolean declared = ops.stream().anyMatch(other -> declares(type, other, law));
                final boolean declares = declares(type, op, law);
                for (final Result verdict : check(type, op, List.of(law), third)) {
                    if (Verdict.holds == verdict.verdict() && !declares)
                        LOG.warn("%s verified but %s doesn't declare it", law, op.inst().tid());
                    results.add(Verdict.failed == verdict.verdict() && !declares && declared
                                        ? Result.uncheckable(law, op.role(), "the instruction declares no " + law + " law")
                                        : verdict);
                }
            }
            reports.add(report(type, uri(op.inst().tid()), claimed, results));
        }
        return merge(type, reports);
    }

    /**
     * Validate the CLAIMED laws against one instruction of the type. The instruction's role in the type's algebra
     * decides which identity and inverse a law reads; an instruction the algebra does not bind is analyzed
     * against the type's declared operations alone, with no identity of its own. A targeted analysis REFUSES a
     * degenerate probe exactly as the type-level run does: the precondition lives in {@link #check}, which both
     * analyzers reach, so a claim about one instruction can never be judged over operands that are not values of
     * the carrier or are identical.
     */
    public static Report analyzeTypeInst(final Type type, final Inst inst, final List<Law> claimedLaws) {
        final List<Law> claimed = null == claimedLaws ? List.of() : claimedLaws;
        final Op op = op(type, inst);
        return report(type,
                      null == op ? null : uri(op.inst().tid()),
                      claimed, check(type, op, claimed, null));
    }

    /**
     * Whether the type's declared algebra BINDS this operation — the same role read {@link #opsOf} makes,
     * exposed because a hand-written interpretation of an equation template needs the guard the analyzer uses
     * ("does this carrier declare the operation this row is about?"). Type-agnostic: no Java interface is asked.
     */
    public static boolean binds(final Type type, final fURI operation) {
        if (null == operation || null == operation.basePath())
            return false;
        return opsOf(type).stream().anyMatch(op -> op.address().basePath().equals(operation.basePath()));
    }

    /**
     * WHETHER THE LAW IS ABOUT THIS INSTRUCTION AT ALL — the signature match, and the decision that used to be a
     * ladder of {@code op.binary()} / "is this the group operation?" / "is this the multiplicative operation?"
     * tests spread through the equations.
     * <p>
     * A law is a statement about a SHAPE ({@link Law#wrt()}), so it applies to an instruction only when the
     * instruction's contract has that structure:
     * <ol>
     *   <li>an {@code obj}-structured ({@code pure}) or bare-{@code inst}-structured ({@code floatable},
     *       {@code blocked}, {@code partial}) law is about the instruction itself, so it matches every
     *       instruction — the equations then answer with their own reason, exactly as before;</li>
     *   <li>a carrier law ({@code inst?dom=…&rng=…}) matches when the instruction's {@code dom} and {@code rng}
     *       agree with the signature's, with the poly variable {@code A} standing for the carrier — one
     *       variable, so every {@code A} in the signature must be bound to the SAME carrier type;</li>
     *   <li>arity is read ONLY from the signature's {@code args} component: {@code args=[A]} demands exactly one
     *       argument beyond the lhs (a binary operation), while a signature with no {@code args} is
     *       ARITY-AGNOSTIC and matches any arity — an element law, a unary {@code neg}, or a fold. That is what
     *       lets an idempotent {@code zero} and an idempotent {@code or} be the same law.</li>
     * </ol>
     * Each {@code args} element is compared against the instruction's DECLARED argument type when its tid carries
     * one ({@code inst?…&args=[int]}, minted under {@code MInst.ARGS_IN_TID}) and against the type of the argument
     * VALUE otherwise — so a declared contract is judged as a contract, and an undeclared one as the only
     * evidence there is.
     * A mismatch is a CATEGORY ERROR, never a counterexample: the instruction is not the kind of thing the law
     * is about, so the verdict is {@code uncheckable} with the law's structure named, and neither confirms nor
     * refutes it.
     */
    public static boolean matches(final Law law, final Inst inst) {
        return null == law || null == inst || null == signatureMismatch(law, inst);
    }

    /**
     * THE SIGNATURE MATCH — null when the law's signature names this instruction's contract, else the one-line
     * refusal that names the law's structure. The declared-law check reads this through {@link #matches}, so the rule
     * that refuses a claim at analysis time is the same rule a declaration is held to.
     */
    private static String signatureMismatch(final Law law, final Inst inst) {
        if (null == law || null == inst || null == inst.tid())
            return null;
        // A LAW ANSWERS A SET OF SHAPES: it names this instruction's contract when ANY of them matches.
        for (final fURI signature : law.wrt())
            if (null == signatureMismatch(signature, inst))
                return null;
        return about(law);
    }

    /**
     * The signature match for ONE admissible structure of the law — null when this structure names the instruction's
     * contract, else the one-line refusal.
     */
    private static String signatureMismatch(final fURI signature, final Inst inst) {
        if (!signature.hasDom() && !signature.hasRng())
            return null;                        // `inst` (form) and `obj` (effect): about the instruction itself
        final fURI dom = inst.tid().dom();
        final fURI rng = inst.tid().rng();
        final List<fURI> args = signature.args();
        // THE DECLARED CONTRACT WINS OVER THE VALUES: a tid carrying `args` states its argument types itself
        // (MInst.ARGS_IN_TID), so the signature is compared against that declaration; an inst that declares none
        // is read through the argument VALUES it was minted with, which is the only contract it has. The test is
        // the KEY, not list emptiness: a bare `args` key declares ZERO arguments, which is a claim (and a
        // different one from "no claim"), while a missing key is no claim at all.
        final boolean declares = inst.tid().hasQ(ARGS);
        final List<fURI> declared = declares ? inst.tid().args() : List.of();
        // arity is a claim ONLY when the signature carries args: no args means "any arity"
        if (!args.isEmpty() && args.size() != (declares ? declared.size() : inst.args().count()))
            return "arity";
        final Map<String, String> bound = new HashMap<>();
        if (!agrees(dom, signature.dom(), bound) || !agrees(rng, signature.rng(), bound))
            return "dom/rng";
        for (int i = 0; i < args.size(); i++)
            if (!agrees(declares ? declared.get(i) : argType(inst, i), args.get(i), bound))
                return "args";
        return null;
    }

    /**
     * Match one signature component against the instruction's component of the same slot — {@code dom} to
     * {@code dom}, {@code rng} to {@code rng}, one {@code args} element to one declared argument type.
     * <p>
     * An undeclared endpoint (the {@code #} a missing {@code dom}/{@code rng} reads as) and a GENERIC contract
     * (the {@code A}/{@code B} of a generic registration) accept anything, because they state no concrete type
     * to refuse. A signature's variable BINDS the type it is received at through {@code bound} and must agree with every
     * other place the variable stands: {@code A}, the carrier the law is written over, and {@code S}, the scalars a
     * two-sorted law reads beside it. An {@code A} carrying a coefficient ({@code A{*}}) additionally demands an
     * endpoint that can hold MANY copies — the fold structure is not the single-element one.
     */
    private static boolean agrees(final fURI actual, final fURI wanted, final Map<String, String> bound) {
        if (null == actual || null == wanted)
            return true;
        final String actualName = baseName(actual);
        if (actual.isGeneric() || "#".equals(actualName) || "+".equals(actualName))
            return true;
        if (wanted.isGeneric()) {
            final String held = bound.putIfAbsent(baseName(wanted), actualName);
            if (null != held && !held.equals(actualName))
                return false;
            return wanted.c().isOne() || admitsMany(actual);
        }
        return baseName(wanted).equals(actualName);
    }

    /**
     * The type name a signature component is compared by. A law is written in the process vocabulary
     * ({@code dom=A}, {@code rng=bool}), so its names are relative, while an instruction's contract is absolute
     * ({@code /m/bool}); the base name is what both written forms share.
     */
    private static String baseName(final fURI uri) {
        if (null == uri)
            return "";
        final fURI base = uri.basePath();
        return null == base ? uri.toString() : base.name();
    }

    /**
     * Whether an endpoint can carry more than one element — the {@code A{*}} of a fold demands it, and a
     * single-element endpoint ({@code A}, {@code A{?}}) does not satisfy it.
     */
    private static boolean admitsMany(final fURI component) {
        final cInt c = component.c();
        return !c.isZero() && (null == c.max() || c.max() > 1);
    }

    /**
     * The declared type of an instruction's argument slot, as the address the signature is compared against;
     * null when the slot declares no type (which matches anything).
     */
    private static fURI argType(final Inst inst, final int index) {
        final Obj arg = inst.arg(index);
        return null == arg || arg.isNoObj() ? null : Obj.Helper.specificTypeId(arg);
    }

    /**
     * The refusal a structure mismatch answers with — the law's own signature, so a reader can see which structure was
     * expected instead of inferring it from a law name.
     */
    private static String about(final Law law) {
        return "the law is about " + law.wrt().stream().map(fURI::toString)
                .collect(java.util.stream.Collectors.joining(" or "));
    }

    /**
     * The union of per-operation reports: the verdicts concatenate, the operations are listed, and any failure or
     * unchecked claim anywhere makes the union not ok.
     */
    private static Report merge(final Type type, final List<Report> reports) {
        final List<Obj> holds = new ArrayList<>();
        final List<Obj> failed = new ArrayList<>();
        final List<Obj> unchecked = new ArrayList<>();
        final List<Obj> uncheckable = new ArrayList<>();
        final List<Obj> ops = new ArrayList<>();
        for (final Report report : reports) {
            holds.addAll(report.holds().lstValue());
            failed.addAll(report.failed().lstValue());
            unchecked.addAll(report.unchecked().lstValue());
            uncheckable.addAll(report.uncheckable().lstValue());
            if (null != report.inst())
                ops.add(report.inst());
        }
        return new Report(null == type ? null : type.vid(), ops.isEmpty() ? null : lst(ops),
                          reports.isEmpty() ? lst() : reports.getFirst().claimed(),
                          lst(holds), lst(failed), lst(unchecked), lst(uncheckable),
                          failed.isEmpty() && unchecked.isEmpty());
    }

    /* ------------------------------------------------------------------ the report */

    /**
     * The verdict of one analyzer run, rendered by {@link #toRec()} as
     * <pre>{type=&gt;…, inst=&gt;…, claimed=&gt;[…], holds=&gt;[…], failed=&gt;[…], unchecked=&gt;[…],
     * uncheckable=&gt;[…], ok=&gt;bool}</pre>
     * where each verdict list holds one rec per law — {@code {law=&gt;"involution", role=&gt;"inv",
     * lhs=&gt;"…", rhs=&gt;"…"}} plus {@code got=&gt;[lhs-result, rhs-result]} on a judged claim and
     * {@code reason} on an unchecked/uncheckable one.
     * {@code inst} is the instruction analyzed; a type-level run carries the lst of operations it unioned.
     */
    public record Report(fURI type, Obj inst, Lst claimed, Lst holds, Lst failed, Lst unchecked,
                         Lst uncheckable, boolean ok) {

        public Obj toRec() {
            return MRec.rec(
                    uri(TYPE), null == this.type ? noobj() : uri(this.type),
                    uri(INST), null == this.inst ? noobj() : this.inst,
                    uri(CLAIMED), this.claimed,
                    uri(HOLDS), this.holds,
                    uri(FAILED), this.failed,
                    uri(UNCHECKED), this.unchecked,
                    uri(UNCHECKABLE), this.uncheckable,
                    uri(OK), bool(this.ok));
        }
    }

    private static Report report(final Type type, final Obj inst, final List<Law> claimed, final List<Result> results) {
        final List<Obj> holds = new ArrayList<>();
        final List<Obj> failed = new ArrayList<>();
        final List<Obj> unchecked = new ArrayList<>();
        final List<Obj> uncheckable = new ArrayList<>();
        for (final Result result : results) {
            switch (result.verdict()) {
                case holds -> holds.add(toRec(result));
                case failed -> failed.add(toRec(result));
                case unchecked -> unchecked.add(toRec(result));
                case uncheckable -> uncheckable.add(toRec(result));
            }
        }
        return new Report(null == type ? null : type.vid(), inst,
                          lst(claimed.stream().map(law -> (Obj) uri(law.name())).toList()),
                          lst(holds), lst(failed), lst(unchecked), lst(uncheckable),
                          failed.isEmpty() && unchecked.isEmpty());
    }

    /* ------------------------------------------------------------------ the algebra */

    /**
     * The type's declared algebra — the theory instances it models, as {@link TheoryHelper#instances(Type)} serves
     * them off the type's {@code ?decq}.
     */
    private static Rec algebra(final Type type) {
        return null == type || !Machine.loaded() ? MRec.rec0() : TheoryHelper.instances(type);
    }

    /**
     * The VALUE a role binds — a literal element ({@code zero => 0}, {@code id => ""}, {@code one => <>}) or,
     * for an operation used as a value (the code ring's {@code one => !*id}), the operation itself. Null when the
     * role is absent or names an operation the type does not register.
     */
    static Obj value(final Type type, final Rec block, final String... roles) {
        if (null == block)
            return null;
        for (final String role : roles) {
            final Obj holder = block.atDirect(uri(role));
            if (holder.isNoObj())
                continue;
            final Optional<fURI> pointer = Obj.Helper.getPointer(holder);
            if (pointer.isEmpty())
                return holder;
            final Inst target = contract(type, pointer.get());
            if (null != target)
                return target;
        }
        return null;
    }

    /**
     * The registered contract an op address names over this carrier — what decides an operation's arity, and
     * what tells a role holding a real operation from one holding a bare uri.
     */
    private static Inst contract(final Type type, final fURI address) {
        if (!Machine.loaded() || null == type || null == address || null == address.basePath())
            return null;
        try {
            // A ROLE THAT STATES ITS ARGUMENTS NAMES ONE CONTRACT (2026-12-10): uri's select takes a rec or a mask over
            // one dom, which dispatch by dom and rng does not tell apart, so the contract whose args the address states
            // answers first
            if (address.hasArgs()) {
                return Typer.Helper.admitted(Machine.current().instset().insts(address).stream(), address,
                                             type, address.hasRng() ? T(address.rng()) : null, true)
                        .findFirst()
                        .orElse(null);
            }
            return Typer.Helper.deduceTypeInst(type, address);
        } catch (final Throwable e) {
            return null;
        }
    }

    /**
     * WHETHER AN OPERATION DECLARES A LAW, read for the type, as a declaration is found by its op and carrier
     * ({@link Law.Helper#declares(Inst, Type, Law)}); an action's from its own contract, which that read does not tell
     * from another contract over the same carrier (uri's projection through a rec is a select too).
     */
    private static boolean declares(final Type type, final Op op, final Law law) {
        return ACTION.equals(op.role()) ? Law.Helper.declares(op.inst().tid(), law)
                : Law.Helper.declares(op.inst(), type, law);
    }

    /* ------------------------------------------------------------------ the operations */

    /**
     * An operation of the type: its address, its registered contract, and the role/instance that binds it.
     */
    private record Op(fURI address, Inst inst, String role, String instance, Rec block, String name,
                      boolean binary) {
    }

    /**
     * Every role-bearing operation the type declares, one per op family (a {@code plus} declared by a
     * {@code ring}, an {@code add_group} and an {@code add_monoid} is ONE operation — the richest binding wins,
     * so a monoid/group instance's own {@code id} and {@code inv} are the ones a law reads).
     */
    private static List<Op> opsOf(final Type type) {
        final Map<String, Op> ops = new LinkedHashMap<>();
        for (final Map.Entry<Obj, Obj> entry : algebra(type).jvm().entrySet()) {
            if (!entry.getKey().isUri() || !entry.getValue().isRec())
                continue;
            final Rec block = entry.getValue().asRec();
            for (final String role : OP_ROLES) {
                final fURI address = TheoryHelper.roleAddress(block, role);
                if (null == address || null == address.basePath() || ops.containsKey(address.basePath().toString()))
                    continue;
                final Op op = bind(type, address);
                if (null != op)
                    ops.put(address.basePath().toString(), op);
            }
        }
        return new ArrayList<>(ops.values());
    }

    /**
     * THE RICHEST BINDING of an operation over the type — how the type's algebra says the operation is declared.
     * An {@code op} role outranks the named roles (a group/monoid instance states the operation's own identity
     * and inverse), an identity adds, an inverse adds more: int's {@code plus} is one operation declared by a
     * {@code ring}, an {@code add_group} and an {@code add_monoid}, and the group is the binding whose
     * {@code id} (0) and {@code inv} (neg) an {@code inverse} claim reads. Null when the address names no
     * registered operation of the type.
     */
    private static Op bind(final Type type, final fURI address) {
        if (null == address || null == address.basePath())
            return null;
        final Inst inst = contract(type, address);
        if (null == inst)
            return null;
        Op best = null;
        int bestScore = -1;
        for (final Map.Entry<Obj, Obj> entry : algebra(type).jvm().entrySet()) {
            if (!entry.getKey().isUri() || !entry.getValue().isRec())
                continue;
            final Rec block = entry.getValue().asRec();
            for (final String role : OP_ROLES) {
                final fURI bound = TheoryHelper.roleAddress(block, role);
                if (null == bound || null == bound.basePath() || !bound.basePath().equals(address.basePath()))
                    continue;
                final Op candidate = new Op(address, inst, role, entry.getKey().uriValue().name(), block,
                                            address.basePath().name(), 1 == inst.args().count());
                final int score = (OP.equals(role) ? 4 : 0)
                        + (null != identity(type, candidate) ? 2 : 0)
                        + (null != TheoryHelper.roleAddress(block, INV) ? 1 : 0);
                if (score > bestScore) {
                    best = candidate;
                    bestScore = score;
                }
            }
        }
        return null == best
                ? new Op(address, inst, OP, null, MRec.rec0(), address.basePath().name(), 1 == inst.args().count())
                : best;
    }

    /**
     * One instruction of the type bound the way {@link #opsOf} binds it.
     */
    private static Op op(final Type type, final Inst inst) {
        if (null == inst || null == inst.tid() || null == inst.tid().basePath())
            return null;
        final fURI address = inst.tid();
        final Op named = bind(type, address);
        // An unbound call with no operands can still be a probe for a binary operation.
        final Op bound = null == named && !inst.hasf() && inst.args().isEmpty() && address.hasArgs() && address.args().isEmpty()
                ? bind(type, Inst.Helper.operationTid(address)) : named;
        return null != bound ? bound
                : new Op(inst.tid(), inst, OP, null, MRec.rec0(), inst.tid().basePath().name(),
                         1 == inst.args().count());
    }

    /* ------------------------------------------------------------------ the roles a law reads */

    /**
     * The type-level roles a law may need: the additive op, the multiplicative op, the inverse op, the zero.
     */
    private record Roles(fURI add, fURI mul, fURI inv, Obj zero, fURI action) {
    }

    private static Roles roles(final Type type) {
        fURI add = null;
        fURI mul = null;
        fURI inv = null;
        Obj zero = null;
        fURI action = null;
        for (final Map.Entry<Obj, Obj> entry : algebra(type).jvm().entrySet()) {
            if (!entry.getValue().isRec())
                continue;
            final Rec block = entry.getValue().asRec();
            if (null == add)
                add = first(block, ADD_ROLES);
            if (null == mul)
                mul = first(block, MUL_ROLES);
            if (null == inv)
                inv = first(block, List.of(INV, NOT));
            if (null == zero)
                zero = value(type, block, ZERO, BOTTOM);
            if (null == action)
                action = first(block, List.of(ACTION));
        }
        return new Roles(add, mul, inv, zero, action);
    }

    private static fURI first(final Rec block, final List<String> roles) {
        for (final String role : roles) {
            final fURI address = TheoryHelper.roleAddress(block, role);
            if (null != address && null != address.basePath())
                return address;
        }
        return null;
    }

    /**
     * The identity of the operation in its OWN binding: the instance's {@code id}, or — for a named additive or
     * multiplicative role — the instance's {@code zero}/{@code one} (a ring states its identities as elements, not
     * as an {@code id} role), and a lattice's {@code bottom}/{@code top}. Null when the binding declares neither: a
     * {@code unit} claim is then {@code unchecked} when the instruction declares the law and {@code uncheckable}
     * when it does not (rec's meet: no rec is above every rec), never wrong.
     */
    private static Obj identity(final Type type, final Op op) {
        final Obj direct = value(type, op.block(), ID);
        if (null != direct)
            return direct;
        // an action's identity is a scalar, the one that acts as no change (uri's mask [{*}_]); a monoid action's is
        // its monoid's id, read off the scalars' own declaration, as its one is the carrier's identity function
        if (ACTION.equals(op.role())) {
            final Rec monoid = monoidOf(op);
            if (null == monoid)
                return value(type, op.block(), ONE);
            final Obj scalar = monoid.at(uri(ID));
            return scalar.isNoObj() ? null : scalar;
        }
        if (ADD_ROLES.contains(op.role()))
            return value(type, op.block(), ZERO, BOTTOM);
        if (MUL_ROLES.contains(op.role()))
            return value(type, op.block(), ONE, TOP);
        return null;
    }

    /**
     * THE MONOID A MONOID ACTION NAMES (the article session, 2026-12-11): its {@code monoid} role holds the form of the
     * scalars' monoid, an instance of the scalars' own algebra ({@link TheoryHelper#instance}), whose op composes two
     * scalars and whose id is the identity scalar (uri's rotation: int's add_monoid, plus and 0). Null for an action
     * that names no monoid; the empty rec for a value that is no form, a pointer among them, or a form the scalars
     * model not.
     */
    private static Rec monoidOf(final Op op) {
        final Obj monoid = op.block().atDirect(uri(MONOID));
        if (monoid.isNoObj())
            return null;
        final List<fURI> args = op.inst().tid().args();
        return args.size() == 1 ? scalarMonoid(op.block(), T(args.getFirst().basePath())) : rec0();
    }

    private static Rec scalarMonoid(final Rec action, final Type scalarCarrier) {
        final Obj monoid = action.atDirect(uri(MONOID));
        if (!monoid.isUri() || Obj.Helper.getPointer(monoid).isPresent()) return rec0();
        final Rec instance = TheoryHelper.instance(scalarCarrier, monoid.uriValue());
        return instance.type().pathIncludes(mInstSet.MONOID_THEORY_TYPE) ? instance : rec0();
    }

    /* ------------------------------------------------------------------ the law tests */

    /**
     * The equations a law is tested with, rendered over the probe slots — one pair (lhs, rhs) per law. The
     * SIGNATURE is consulted first ({@link #matches}): a law whose subject structure this operation does not have is
     * {@code uncheckable} with the structure named, because it is a category error and not a counterexample. Past
     * that gate a law whose required role does not resolve is {@code unchecked}; a law this version has no
     * runnable equation for is {@code uncheckable} with its own reason.
     * <p>
     * THE BINARY GUARDS BELOW ARE NO LONGER CLASSIFICATION. A signature with no {@code args} is arity-agnostic
     * on purpose (an idempotent {@code zero}, a commutative stream reduction), so an operation it matches may
     * still not be binary; the templates below state these laws between OPERANDS, so such an operation answers
     * the same {@code "the operation is not binary"} it always did — the law applies, the equation does not.
     */
    private static List<Result> test(final Operands operands, final Op op, final Roles roles, final Law law) {
        final Type type = operands.type();
        // THE SUBJECT SHAPE DECIDES APPLICABILITY — a law about another structure is not this operation's law
        final String mismatch = signatureMismatch(law, op.inst());
        if (null != mismatch)
            return List.of(Result.uncheckable(law, op.role(), mismatch));
        if (ACTION.equals(op.role()) && TWO_SORTED.contains(law))
            return action(operands, op, roles, law);
        switch (law) {
            case magmadic, monoidic, commutative, idempotent:
                if (!op.binary()) return List.of(notBinary(law, op));
                final fURI theory = switch (law) {
                    case magmadic -> mInstSet.MAGMA_THEORY_TID;
                    case monoidic -> mInstSet.MONOID_THEORY_TID;
                    case commutative -> mInstSet.COMMUTATIVE_MONOID_THEORY_TID;
                    default -> mInstSet.SEMILATTICE_THEORY_TID;
                };
                return List.of(operationRule(operands, op, law, theory, MRec.rec(uri(OP), op.inst())));
            case unit: {
                if (!op.binary())
                    return List.of(notBinary(law, op));
                final Obj identity = identity(type, op);
                // an identity the instruction claims but the type never names is an over-claim; one it never claims is
                // no law of it (rec's meet: traversals are bounded below, and no rec is above every rec)
                if (null == identity)
                    return List.of(Law.Helper.declares(op.inst(), type, Law.unit)
                                           ? Result.unchecked(law, ID, "the operation declares no identity")
                                           : Result.uncheckable(law, op.role(), "the operation declares no identity"));
                // a monoid action's one is the carrier's identity function (Marko, 2026-12-11: a role is of the
                // carrier, or a function into it), and its identity scalar acts as it: *a.rot(*d) = *a.id()
                if (!ACTION.equals(op.role()) && !identity.isInst())
                    return List.of(operationRule(operands, op, law, mInstSet.MONOID_THEORY_TID,
                                                 MRec.rec(uri(OP), op.inst(), uri(ID), identity)));
                final Obj one = ACTION.equals(op.role()) && null != monoidOf(op) ? value(type, op.block(), ONE) : null;
                return List.of(verifyEquation(operands, law, op.role(), apply(op.name(), A, operand(operands, "d", identity)),
                                        null != one && one.isInst() ? call(one.tid().basePath().name(), A) : A));
            }
            case absorption: {
                final int direction = switch (op.role()) {
                    case MEET, AND -> 0;
                    case JOIN, OR -> 1;
                    default -> -1;
                };
                if (direction < 0) return List.of(Result.uncheckable(law, op.role(), "absorption relates meet and join"));
                Rec lattice = op.block();
                if (AND.equals(op.role()) || OR.equals(op.role())) {
                    final Obj key = uri("bounded_lattice");
                    final Obj declaration = TheoryHelper.stated(lattice.tid(), THEORY);
                    if (declaration.isRec() && declaration.asRec().has("bounded_lattice"))
                        lattice = project(lattice, type, key, declaration.asRec().at(key));
                }
                final Obj motifs = TheoryHelper.rules(lattice.tid()).atDirect(uri(law.name()));
                if (!motifs.isLst() || motifs.lstValue().size() <= direction)
                    return List.of(Result.unchecked(law, op.role(), "the theory declares no absorption motif"));
                return List.of(verifyRule(lattice, type, List.of(operands.samples().get0(), operands.samples().get1()),
                        law, op.role(), motifs.lstValue().get(direction)));
            }
            case absorbing: {
                if (!op.binary())
                    return List.of(notBinary(law, op));
                if (null == roles.zero())
                    return List.of(Result.unchecked(law, ZERO, "the type declares no zero"));
                final String zero = operand(operands, "z", roles.zero());
                return List.of(verifyEquation(operands, law, op.role(), apply(op.name(), A, zero), zero));
            }
            case inverse:
                return inverse(operands, op, roles, law);
            case involution:
                return involution(operands, op, roles, law);
            case complement:
                return complement(operands, op, roles, law);
            case left_distributive:
            case right_distributive:
            case semi_right_distributive:
                return distributive(operands, op, roles, law);
            case anti_distributive:
            case modular:
                return converse(operands, op, law);
            case action:
                return List.of(Result.uncheckable(law, op.role(), null == roles.action() ? uncheckableReason(law)
                        : "the law is about the action, which this operation is not"));
            default:
                return List.of(Result.uncheckable(law, op.role(), uncheckableReason(law)));
        }
    }

    /** Bind the operation under test to the role of the claimed law, including hypothetical claims. */
    private static Result operationRule(final Operands operands, final Op op, final Law law, final fURI theory, final Rec roles) {
        final Type type = operands.type();
        final Pair<Obj, Obj> pair = operands.samples();
        final Obj key = uri(law.name());
        final Obj stated = OP.equals(op.role()) && roles.has(OP)
                ? TheoryHelper.rules(op.block().tid()) : noobj();
        final boolean declared = stated.isRec() && stated.asRec().has(key);
        final Rec rules = declared ? stated.asRec() : TheoryHelper.rules(theory);
        final Rec bindings = declared ? op.block() : roles;
        final EquationCheck check = new EquationCheck(law, op.role(), op.inst().isGather(), side -> {
            String expression = side.toString();
            for (final String var : List.of("a", "b", "c")) {
                if (expression.contains("*$" + var))
                    expression = expression.replace("*$" + var, sampleName(operands, Machine.read(f("$" + var))));
            }
            for (final Obj role : bindings.jvm().keySet()) {
                final String name = role.uriValue().name();
                if (ID.equals(name)) expression = expression.replace("*$id", "*d");
                else expression = expression.replace(".$" + name + "(", "." + bindings.at(role).tid().basePath().name() + "(");
            }
            return expression;
        });
        try {
            final List<Obj> samples = operands.third() == null ? List.of(pair.get0(), pair.get1())
                    : List.of(pair.get0(), pair.get1(), operands.third());
            verify(bindings, type, samples, MRec.rec(key, rules.atDirect(key)), check, operands.third() != null);
            return check.result;
        } catch (final RuntimeException e) {
            return Result.uncheckable(law, op.role(), "the rule could not be evaluated: " + message(e));
        }
    }

    private static String sampleName(final Operands operands, final Obj value) {
        if (operands.samples().get0().equals(value)) return A;
        if (operands.samples().get1().equals(value)) return B;
        return "*c";
    }

    /** A report records the first assignment or the counterexample. Observe the operands passed to eq once. */
    private static final class EquationCheck {
        private final Law law;
        private final String role;
        private final boolean gather;
        private final Function<Obj, String> display;
        private Obj motif;
        private Call observed;
        private Obj lhs, rhs, left, right;
        private Result result;

        EquationCheck(final Law law, final String role, final boolean gather, final Function<Obj, String> display) {
            this.law = law;
            this.role = role;
            this.gather = gather;
            this.display = display;
        }

        Obj apply(final Obj motif, final boolean streamEquality, final Map<Obj, Code> compiled) {
            if (this.motif != motif) {
                this.motif = motif;
                final List<Inst> terms = new ArrayList<>(motif.asCall().insts());
                if (terms.size() > 1 && mInstSet.EQ_INST_TID.equals(terms.getLast().tid().basePath())) {
                    final Inst eq = terms.removeLast();
                    this.lhs = Call.from(List.copyOf(terms));
                    this.rhs = eq.arg(0);
                    final Inst capture = instLambda(lst(this.rhs), (input, args) -> {
                        this.left = input;
                        this.right = args.arg(0);
                        return this.right;
                    });
                    terms.add(eq.args(lst(capture)));
                    this.observed = Call.from(terms);
                } else {
                    this.lhs = motif;
                    this.rhs = bool(true);
                    this.observed = motif.asCall();
                }
            }
            final Obj verdict;
            if ((streamEquality || this.gather) && this.lhs != motif && closedEquality(motif.asCall().insts().getLast())) {
                this.left = streamTerm(this.lhs, compiled);
                this.right = streamTerm(this.rhs, compiled);
                verdict = equalTerms(this.left, this.right);
            } else verdict = run(this.observed, compiled);
            if (verdict.isBool() && verdict.c().isOne() && (this.result == null || !verdict.boolValue())) {
                this.result = new Result(this.law, this.role, verdict.boolValue() ? Verdict.holds : Verdict.failed,
                                         this.display.apply(this.lhs), this.display.apply(this.rhs),
                                         this.lhs == motif ? verdict : this.left, this.lhs == motif ? bool(true) : this.right, null);
            }
            return verdict;
        }
    }

    /**
     * {@code involution} is an instruction's own law, {@code f(f(a)) = a} (Marko, 2026-12-14): the operation is the
     * instance's {@code inv}/{@code not} role and states {@code inv(inv(a)) = a}, as a Boolean algebra's {@code not} and a
     * group's inverse do. Any other operation is no involution of the algebra: {@code uncheckable} with that reason, never
     * a failure. The group form, {@code a·inv(a) = id}, is {@link #inverse}. A type that declares no inverse at all leaves
     * the claim unchecked — the over-claim case.
     */
    private static List<Result> involution(final Operands operands, final Op op, final Roles roles, final Law law) {
        if (null == roles.inv())
            return List.of(Result.unchecked(law, INV, "the type declares no inverse operation"));
        final fURI bound = first(op.block(), List.of(INV, NOT));
        if (null != bound && bound.basePath().equals(op.address().basePath()))
            return List.of(verifyEquation(operands, law, op.role(), call(op.name(), call(op.name(), A)), A));
        return List.of(Result.uncheckable(law, op.role(), "the law is about the inverse, which this operation is not"));
    }

    /**
     * {@code inverse} is a group operation's law, {@code a·inv(a) = id}, decided by where the operation sits in the
     * algebra:
     * <ul>
     *   <li>(a) A GROUP OPERATION — the operation binds to a GROUP-ish instance ({@code group}, {@code ring},
     *       {@code field}, {@code near_ring}; the {@code add_group}/{@code mul_group} written forms) and has an
     *       {@code inv} role beside it, so it states {@code a·inv(a) = id}.</li>
     *   <li>(b) EVERYTHING ELSE — a lattice, Boolean, rig or monoid operation is NOT a group operation, so the
     *       group form is not its law: {@code uncheckable} with that reason, never a failure. A Boolean algebra's
     *       {@code and}/{@code or} belong here, and the complement they do satisfy is {@code Law.complement}.</li>
     * </ul>
     * The inverse itself never gets here: it is unary, and the law's structure, {@code A × A → A}, sets it aside; that it
     * undoes itself is {@link Law#involution}. A role the type does not declare at all leaves the claim unchecked — the
     * over-claim case.
     */
    private static List<Result> inverse(final Operands operands, final Op op, final Roles roles, final Law law) {
        final Type type = operands.type();
        if (null == roles.inv())
            return List.of(Result.unchecked(law, INV, "the type declares no inverse operation"));
        final fURI bound = first(op.block(), List.of(INV, NOT));
        if (null == bound || !groupish(op.instance()))
            return List.of(Result.uncheckable(law, op.role(), "the operation is not a group operation"));
        if (!op.binary())
            return List.of(notBinary(law, op));   // the group form is an OPERAND equation, so it needs two
        final Obj identity = identity(type, op);
        if (null == identity)
            return List.of(Result.unchecked(law, ID, "the group operation declares no identity"));
        return List.of(verifyEquation(operands, law, op.role(), apply(op.name(), A, call(bound.basePath().name(), A)), operand(operands, "d", identity)));
    }

    /**
     * Does the instance that binds an operation state a GROUP? Its key is one of the {@link #GROUP_FORMS}.
     */
    private static boolean groupish(final String instance) {
        return null != instance && GROUP_FORMS.contains(f(instance));
    }

    /**
     * {@code complement} is the complemented-lattice law as an OPERAND equation: {@code a·inv(a) = inv(id)} —
     * an element combined with its complement is the OTHER bound of the lattice, so for {@code and} over a
     * Boolean algebra {@code a∧¬a = ¬⊤ = ⊥}, and for {@code or} {@code a∨¬a = ¬⊥ = ⊤}. It needs no role the
     * declaration does not already carry: the operation must be BINARY, the type must declare an inverse
     * ({@code inv}/{@code not}), and the binding must state an identity ({@code id}, else the {@code zero}/
     * {@code one} its named additive/multiplicative role states). A non-binary operation (the inverse itself)
     * carries no operand equation and is {@code uncheckable}; a missing inverse or identity is the over-claim
     * case ({@code unchecked}).
     */
    private static List<Result> complement(final Operands operands, final Op op, final Roles roles, final Law law) {
        final Type type = operands.type();
        if (!op.binary())
            return List.of(notBinary(law, op));
        final fURI bound = null != TheoryHelper.roleAddress(op.block(), INV) ? TheoryHelper.roleAddress(op.block(), INV) : roles.inv();
        if (null == bound || null == bound.basePath())
            return List.of(Result.unchecked(law, INV, "the type declares no inverse operation"));
        final Obj identity = identity(type, op);
        if (null == identity)
            return List.of(Result.unchecked(law, ID, "the operation declares no identity"));
        return List.of(verifyEquation(operands, law, op.role(),
                                apply(op.name(), A, call(bound.basePath().name(), A)),
                                call(bound.basePath().name(), operand(operands, "d", identity))));
    }

    /**
     * The three distributivity laws are about the MULTIPLICATIVE operation distributing over the additive one, so
     * both roles must resolve and the analyzed operation must be the multiplicative one. A block that names the
     * operation its {@code mul} states the sum it distributes over (Marko, 2026-12-11: uri's shuffle is a second
     * product over the path ring's sum, in {@code shuffle_ring}); an operation no block names so is held to the
     * type's. {@code semi_right} is the reducer's law (Thm 19): the right side re-applies the operation.
     */
    private static List<Result> distributive(final Operands operands, final Op op, final Roles roles, final Law law) {
        final Type type = operands.type();
        final fURI own = algebra(type).jvm().values().stream()
                .filter(Obj::isRec)
                .map(Obj::asRec)
                .filter(block -> null != TheoryHelper.roleAddress(block, MUL)
                        && op.address().basePath().equals(TheoryHelper.roleAddress(block, MUL).basePath()))
                .map(block -> first(block, ADD_ROLES))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        final fURI sum = null != own ? own : roles.add();
        if (null == sum)
            return List.of(Result.unchecked(law, ADD, "the type declares no additive operation"));
        if (null == own && null == roles.mul())
            return List.of(Result.unchecked(law, MUL, "the type declares no multiplicative operation"));
        if (null == own && !roles.mul().basePath().equals(op.address().basePath()))
            return List.of(Result.uncheckable(law, op.role(), "the law is about the multiplicative operation"));
        if (law != Law.semi_right_distributive)
            return List.of(operationRule(operands, op, law, mInstSet.RIG_THEORY_TID,
                                         MRec.rec(uri(MUL), op.inst(), uri(ADD), contract(type, sum))));
        final String add = sum.basePath().name();
        final String times = op.name();
        final String lhs = apply(times, apply(add, A, B), A);
        final String rhs = apply(times, apply(add, apply(times, A, A), apply(times, B, A)), A);
        return List.of(verifyEquation(operands, law, op.role(), lhs, rhs));
    }

    /**
     * AN ACTION'S LAWS ARE TWO-SORTED (Marko, 2026-12-10: action_theory): the carrier's two elements, {@code *a} and
     * {@code *b}, and two scalars of the sort the action's argument declares, {@code *s} and {@code *t}, the ones held
     * for its carrier and operation ({@link #SCALARS}), else probed as that type is ({@link #probe}). {@code action} is
     * {@code (x·s)·t = x·(st)}, the scalars' product the op of the monoid a monoid action names by its form (uri's
     * rotation: int's add_monoid, whose op is plus, 2026-12-11), else as masks compose ({@link #compose});
     * {@code absorbing} is {@code 0·s = 0}, the
     * carrier's zero acted on; left distributivity is over the scalars' sum,
     * {@code x·(s+t) = x·s + x·t}, and right over the carrier's, {@code (x+y)·s = x·s + y·s}. The sums and the zero are
     * the ones the action's own theory names, the type's where it names none, and the scalars' sum is their carrier's.
     */
    private static List<Result> action(final Operands operands, final Op op, final Roles roles, final Law law) {
        final Type type = operands.type();
        final List<fURI> args = op.inst().tid().args();
        final fURI sort = 1 == args.size() ? args.getFirst() : null;
        final Pair<Obj, Obj> held = null == sort || null == type.tid() ? null
                : SCALARS.get(Pair.with(type.tid().basePath(), op.address().basePath()));
        final Pair<Obj, Obj> scalars = null != held ? held : null == sort ? null : probe(T(sort.one()));
        if (null == scalars || null == scalars.get0() || null == scalars.get1())
            return List.of(Result.uncheckable(law, op.role(), "no scalar probe"));
        final String reason = degenerate(T(sort.one()), scalars.get0(), scalars.get1());
        if (null != reason)
            return List.of(Result.uncheckable(law, op.role(), "the scalars: " + reason));
        operands.slots().put("s", scalars.get0());
        operands.slots().put("t", scalars.get1());
        final String act = op.name();
        final fURI own = TheoryHelper.roleAddress(op.block(), ADD);
        final fURI sum = null != own ? own : roles.add();
        switch (law) {
            case action: {
                // a monoid action names the monoid its scalars act through by its form (uri's rotation: int's
                // add_monoid), and the law reads that monoid's op from the scalars' own algebra (plus); masks have no
                // instruction for their product, and compose() writes it
                final Rec monoid = monoidOf(op);
                if (null != monoid) {
                    final Obj operation = monoid.at(uri(OP));
                    if (operation.isNoObj())
                        return List.of(Result.unchecked(law, MONOID, "the scalars' monoid "
                                + op.block().atDirect(uri(MONOID)) + " names no operation"));
                    return List.of(verifyEquation(operands, law, op.role(), apply(act, apply(act, A, "*s"), "*t"),
                                            apply(act, A, apply(operation.tid().basePath().name(), "*s", "*t"))));
                }
                final Obj product = compose(scalars.get0(), scalars.get1());
                if (null == product)
                    return List.of(Result.uncheckable(law, op.role(),
                                                      "the scalars compose slot by slot at one length alone"));
                operands.slots().put("st", product);
                return List.of(verifyEquation(operands, law, op.role(), apply(act, apply(act, A, "*s"), "*t"), apply(act, A, "*st")));
            }
            case absorbing: {
                final Obj stated = value(type, op.block(), ZERO);
                final Obj zero = null != stated ? stated : roles.zero();
                if (null == zero)
                    return List.of(Result.unchecked(law, ZERO, "the type declares no zero"));
                final String hole = operand(operands, "z", zero);
                return List.of(verifyEquation(operands, law, op.role(), apply(act, hole, "*s"), hole));
            }
            case left_distributive: {
                // The monoid supplies only the product. An action that also declares linearity in
                // its scalars (the list derivative) uses the sum declared on their type.
                if (!op.block().atDirect(uri(MONOID)).isNoObj() && !Law.Helper.declares(op.inst(), type, law))
                    return List.of(Result.uncheckable(law, op.role(),
                                                      "the law is about a sum of scalars, and a monoid action has none"));
                final fURI scaled = roles(T(sort.basePath())).add();
                if (null == scaled || null == sum)
                    return List.of(Result.unchecked(law, ADD, null == sum ? "the type declares no additive operation"
                            : "the scalars declare no sum"));
                return List.of(verifyEquation(operands, law, op.role(), apply(act, A, apply(scaled.basePath().name(), "*s", "*t")),
                                        apply(sum.basePath().name(), apply(act, A, "*s"), apply(act, A, "*t"))));
            }
            default: {
                if (null == sum)
                    return List.of(Result.unchecked(law, ADD, "the type declares no additive operation"));
                final String add = sum.basePath().name();
                return List.of(verifyEquation(operands, law, op.role(), apply(act, apply(add, A, B), "*s"),
                                        apply(add, apply(act, A, "*s"), apply(act, B, "*s"))));
            }
        }
    }

    /**
     * THE SCALARS' PRODUCT AN ACTION'S LAW READS, {@code x·(st)}, where the first keeps its positions (Marko,
     * 2026-12-10: past an insert or a delete, {@code (x·s)·t} reads its positions again), and null where it is not
     * composed. Masks of one length compose slot by slot. Under a keep of the first's, the second's slot stands. Over a
     * value of the first's that writes one segment ({@link #isSegment}), the second's keep leaves that value, and the
     * second's value stands, as it answers alike whatever segment it meets: a uri, an int, a real, a str or a bool, or a
     * brace of them, never code, a match or a type, whose answers depend on the segment. From any other slot of the
     * first's (code, a brace, a match), the second must keep the rest and close with a run, {@code {*}_}, and the
     * first's slots stand: a word meets no position past its slots, so a keep of one position would cut a term the
     * first lengthened. The keeps it reads carry no point, which a word would multiply, and the second's slots hold no
     * lst, which a word splices as a sub-word ({@link Lst.Helper#words}), moving the second's later slots. Null for
     * scalars that are no lsts of one length, that hold a span but the second's closing run, as a span lays a slot over
     * positions rather than meeting one, or whose slots meet otherwise.
     */
    static Obj compose(final Obj first, final Obj second) {
        if (!first.isLst() || !second.isLst() || first.lstValue().isEmpty()
                || first.lstValue().size() != second.lstValue().size())
            return null;
        final List<Obj> from = first.lstValue();
        final List<Obj> then = second.lstValue();
        final Predicate<Obj> keep = slot -> isIdentity(slot) && slot.tid().p().isOne();
        final boolean run = keep.test(then.getLast()) && then.getLast().tid().s().isMaybeSome();
        if (Stream.concat(from.stream(), then.subList(0, run ? then.size() - 1 : then.size()).stream())
                .anyMatch(slot -> !slot.tid().s().isOne())
                || then.stream().flatMap(Obj::stream).anyMatch(Obj::isLst))
            return null;
        final List<Obj> slots = new ArrayList<>();
        for (int i = 0; i < from.size(); i++) {
            if (run && then.subList(i, then.size()).stream().allMatch(keep)) {
                slots.addAll(from.subList(i, from.size()));
                break;
            }
            if (keep.test(from.get(i)))
                slots.add(then.get(i));
            else if (isSegment(from.get(i)) && keep.test(then.get(i)))
                slots.add(from.get(i));
            else if (isSegment(from.get(i)) && then.get(i).stream().allMatch(member -> !member.isType()
                    && (member.isUri() || member.isInt() || member.isReal() || member.isStr() || member.isBool())))
                slots.add(then.get(i));
            else
                return null;
        }
        return lst(slots);
    }

    /**
     * A slot that writes one segment at point one whatever segment it meets: an int, a real or a bool, as the text it
     * prints, or a uri of one segment with no branch, point, query, dot segment or location, and no hole. Never a str,
     * as the empty one deletes its position and a dot folds away, nor a type, which filters what it meets, a lst, code
     * or a brace.
     */
    private static boolean isSegment(final Obj slot) {
        if (slot.isType() || slot.isCall() || slot.isObjs() || !slot.c().isOne())
            return false;
        if (slot.isInt() || slot.isReal() || slot.isBool())
            return true;
        if (!slot.isUri())
            return false;
        final fURI uri = slot.uriValue();
        return !uri.hasBranches() && uri.p().isOne() && 1 == uri.segmentLength() && uri.qMap().isEmpty()
                && !uri.hasDotSegments() && null == uri.scheme() && null == uri.host() && !uri.hasMachine()
                && !Uri.Helper.isHole(uri);
    }

    private static boolean isIdentity(final Obj slot) {
        return !slot.isNoObj() && slot.isInst() && mInstSet.ID_INST_TID.equals(slot.tid().basePath());
    }

    /**
     * The laws of a converse (Marko, 2026-12-04) are about the MULTIPLICATIVE operation the graph theory declares beside
     * its converse, read from the type's graph instance, or its tensor instance when the type keeps its traversals (rec,
     * 2026-12-09), the first that holds one (a lattice's meet is no product). A role is the instruction the
     * instance holds ({@link TheoryHelper#inst}), a pointer ({@code auto_from_(…)}) or the instruction itself
     * ({@code id_()}, the converse of a one-vertex graph). anti-distributive is {@code (a·b)ᵀ = bᵀ·aᵀ}. modular, the Dedekind law
     * {@code (a·b) ∧ c = ((a ∧ c·bᵀ)·b) ∧ c}, is asked at {@code c = a·b}, the SEMIJOIN: the composite is the left
     * factor cut to the steps that reach the right one, {@code (a·b) ∧ (a·b) = ((a ∧ (a·b)·bᵀ)·b) ∧ (a·b)}. At {@code c = a} a
     * product of traversals, longer than its factors, meets nothing, and the law held of two empty sides. A type that
     * declares no converse, or no meet beside it, leaves the claim unchecked: the over-claim.
     */
    private static List<Result> converse(final Operands operands, final Op op, final Law law) {
        final Type type = operands.type();
        final fURI form = Stream.of(mInstSet.GRAPH_FORM, mInstSet.TENSOR_FORM)
                .filter(candidate -> !TheoryHelper.inst(type, candidate, CONVERSE).isNoObj())
                .findFirst()
                .orElse(mInstSet.GRAPH_FORM);
        final Function<String, String> named = role -> {
            final Inst held = TheoryHelper.inst(type, form, role);
            return held.isNoObj() || null == held.tid() || null == held.tid().basePath() ? null : held.tid().basePath().name();
        };
        final String flip = named.apply(CONVERSE);
        if (null == flip)
            return List.of(Result.unchecked(law, CONVERSE, "the type declares no converse"));
        final String mult = named.apply(MUL);
        if (null == mult)
            return List.of(Result.unchecked(law, MUL, "the type declares no product beside its converse"));
        if (!mult.equals(op.name()))
            return List.of(Result.uncheckable(law, op.role(), "the law is about the multiplicative operation"));
        if (!op.binary())
            return List.of(notBinary(law, op));
        if (Law.anti_distributive == law)
            return List.of(verifyEquation(operands, law, op.role(), call(flip, apply(mult, A, B)), apply(mult, call(flip, B), call(flip, A))));
        final String and = named.apply(MEET);
        if (null == and)
            return List.of(Result.unchecked(law, MEET, "the type declares no meet beside its converse"));
        final String product = apply(mult, A, B);
        return List.of(verifyEquation(operands, law, op.role(),
                                apply(and, product, product),
                                apply(and, apply(mult, apply(and, A, apply(mult, product, call(flip, B))), B), product)));
    }

    /**
     * THE POSET HANDLER (Marko, 2026-12-02) — a type states its order once, a {@code poset} whose {@code order} role is
     * a projection, and the comparisons its values dispatch to (its own, or the generic ones that read that order) must
     * BE that order. Judged on the probe {@code a} and its distinct partner {@code b}, as every law is:
     * <ul>
     *   <li>the order is declared at all: a poset claim with none is the over-claim, {@code unchecked};</li>
     *   <li>{@code ≤} and {@code ≥} are reflexive, {@code <} and {@code >} irreflexive;</li>
     *   <li>antisymmetric over the order: two elements are each at most the other exactly when the declared order
     *       ties them, {@code (a ≤ b ∧ b ≤ a) = (order(a) = order(b))}. A projection that merges objs (datetime's
     *       two zones' written forms of one instant) orders a preorder whose ties are its merges, and its image is the
     *       partial order;</li>
     *   <li>each comparison is its converse's: {@code a < b = b > a} and {@code a ≤ b = b ≥ a};</li>
     *   <li>FAITHFUL: the comparisons are the declared order's, {@code a < b = order(a) < order(b)}.</li>
     * </ul>
     * The order's own verdicts (the right sides of the last and the antisymmetric equation) are THE TYPE'S declared
     * projection applied once to each element as given, the readings compared as the comparator compares them
     * ({@code CommonUtil.ObjComparator.compare(order, a, b)}): never the order of the elements' own type, which for a
     * refinement probed with its base's elements is the base's, and never twice, which a projection that answers a
     * value of the type would undo. So a type whose comparisons are not the generic ones (int's own, and a refinement
     * of int's) is held to the order it declares. An order that cannot compare the type's values fails, where an
     * equation that cannot be evaluated is elsewhere only uncheckable.
     */
    private static List<Result> poset(final Type type) {
        final Inst order = TheoryHelper.inst(type, mInstSet.POSET_FORM, ORDER);
        final List<Result> induced = new ArrayList<>();
        for (final var form : algebra(type).jvm().entrySet()) {
            if (!form.getValue().isRec() || (!order.isNoObj() && form.getKey().equals(uri(mInstSet.POSET_FORM)))) continue;
            final Rec instance = form.getValue().asRec();
            final Obj motifs = instanceRules(instance).atDirect(uri(Law.poset.name()));
            if (!motifs.isLst()) continue;
            final Pair<Obj, Obj> samples = probe(type);
            final String role = form.getKey().uriValue().name();
            if (samples == null) induced.add(Result.uncheckable(Law.poset, role, "no probe"));
            else for (final Obj motif : motifs.lstValue())
                induced.add(verifyRule(instance, type, List.of(samples.get0(), samples.get1()), Law.poset, role, motif));
        }
        if (order.isNoObj())
            return induced.isEmpty() ? List.of(Result.unchecked(Law.poset, ORDER, "the type declares no order")) : induced;
        induced.addAll(projectedOrder(type, order));
        return induced;
    }

    private static List<Result> projectedOrder(final Type type, final Inst order) {
        final Pair<Obj, Obj> operands = probe(type);
        if (null == operands)
            return List.of(Result.uncheckable(Law.poset, ORDER, "no probe"));
        if (!Machine.loaded())
            return List.of(Result.uncheckable(Law.poset, ORDER, "no machine to evaluate against"));
        final Obj probe = operands.get0();
        final Obj partner = operands.get1();
        final String reason = degenerate(type, probe, partner);
        if (null != reason)
            return List.of(Result.uncheckable(Law.poset, ORDER, reason));
        final int against;
        try {
            against = CommonUtil.ObjComparator.compare(order, probe, partner);
        } catch (final Throwable e) {
            return List.of(new Result(Law.poset, ORDER, Verdict.failed, "order(" + A + ")", "order(" + B + ")", null, null,
                                      "the declared order cannot compare the carrier's values: " + message(e)));
        }
        final Operands inputs = new Operands(type, operands, null, false);
        final String lt = mInstSet.LT_INST_TID.name();
        final String lte = mInstSet.LTE_INST_TID.name();
        final String gt = mInstSet.GT_INST_TID.name();
        final String gte = mInstSet.GTE_INST_TID.name();
        final Rec instance = TheoryHelper.instance(type, mInstSet.POSET_FORM);
        final List<Result> results = new ArrayList<>();
        final Rec rules = instanceRules(instance);
        for (final Obj motif : rules.atDirect(uri(Law.poset.name())).lstValue())
            results.add(verifyRule(instance, type, List.of(probe, partner), Law.poset, ORDER, motif));
        results.addAll(List.of(
                verifyEquation(inputs, Law.poset, ORDER, apply(mInstSet.MULT_INST_TID.name(), apply(lte, A, B), apply(lte, B, A)), String.valueOf(0 == against)),
                verifyEquation(inputs, Law.poset, ORDER, apply(lt, A, B), apply(gt, B, A)),
                verifyEquation(inputs, Law.poset, ORDER, apply(lte, A, B), apply(gte, B, A)),
                verifyEquation(inputs, Law.poset, ORDER, apply(lt, A, B), String.valueOf(against < 0))));
        return results;
    }

    private static Result notBinary(final Law law, final Op op) {
        return Result.uncheckable(law, op.role(), "the operation is not binary");
    }

    /**
     * The laws this version carries no runnable equation for, and why.
     */
    private static String uncheckableReason(final Law law) {
        return switch (law) {
            case pure -> "a declared effect, not an equation";
            case nomadic -> "a declared machine change, not an equation";
            case floatable -> "a stream-ring coefficient law, not an operand equation";
            case blocked -> "a declared barrier, not an equation";
            case poset ->
                    "an order is the type's, judged over its declared order by analyzeType, not over one instruction";
            case action -> "an action needs a monoid acting on the carrier, which no role declares";
            case causal -> "a prefix property over every truncation length, not a finite operand test";
            case partial -> "the zeroable lift of a value, not an equation";
            default -> "no runnable test for this law";
        };
    }

    /* ------------------------------------------------------------------ evaluation */

    private static final double EPSILON = 1.0e-9d;

    /** Structural equality, then the middle true (two renderings of one polynomial are equal, as their normal forms
     * are), then a relative tolerance for numeric samples and the Java algebra test fixtures. Executable theory rules
     * use the comparison instruction written in the motif. */
    public static boolean equal(final Obj lhs, final Obj rhs) {
        if (null == lhs || null == rhs)
            return lhs == rhs;
        if (lhs.equals(rhs))
            return true;
        // THE MIDDLE TRUE (Marko, 2026-12-18): two renderings of one polynomial are one element of its algebra, as eq
        // reads them (Poly.Helper.normalForm)
        final Obj facts = Poly.Helper.normalForm(lhs);
        if (!facts.isNoObj() && facts.equals(Poly.Helper.normalForm(rhs)))
            return true;
        final Double left = numeric(lhs);
        final Double right = numeric(rhs);
        if (null == left || null == right)
            return false;
        final double scale = Math.max(1.0d, Math.max(Math.abs(left), Math.abs(right)));
        return Math.abs(left - right) <= EPSILON * scale;
    }

    /**
     * The double a numeric obj denotes ({@code int} or {@code real}); null for every other carrier.
     */
    private static Double numeric(final Obj obj) {
        if (null == obj)
            return null;
        try {
            if (obj.isInt())
                return obj.intValue().doubleValue();
            if (obj.isReal())
                return obj.realValue().doubleValue();
        } catch (final Throwable e) {
            return null;
        }
        return null;
    }

    private record Operands(Type type, Pair<Obj, Obj> samples, Obj third, boolean gather, Map<String, Obj> slots) {
        Operands(final Type type, final Pair<Obj, Obj> samples, final Obj third, final boolean gather) {
            this(type, samples, third, gather, new LinkedHashMap<>());
            this.slots.put("a", samples.get0());
            this.slots.put("b", samples.get1());
        }
    }

    private static final Pattern OPERAND_SLOT = Pattern.compile("\\*([a-z]+)\\b");

    /**
     * Some operation claims bind roles computed for a particular pair, including the product of two action
     * scalars and the projected order of two elements. Verify their bound equation in the same frame and
     * boolean evaluator as a stored motif. The report also records both operands of that equation.
     */
    private static Result verifyEquation(final Operands operands, final Law law, final String role, final String lhs, final String rhs) {
        final Pair<Obj, Obj> pair = operands.samples();
        try {
            final Map<Obj, Obj> bindings = new LinkedHashMap<>();
            final String equation = OPERAND_SLOT.matcher(lhs + ".eq(" + rhs + ")").replaceAll(match -> {
                final String slot = match.group(1);
                final String name = "a".equals(slot) ? "sample" : "b".equals(slot) ? "partner" : slot;
                bindings.put(uri(name), operands.slots().get(slot));
                return Matcher.quoteReplacement("*$" + name);
            });
            final Call motif = ObjmtronSerializer.parse(equation).asCall();
            final EquationCheck check = new EquationCheck(law, role, operands.gather(), Obj::toString);
            verify(MRec.rec(bindings), operands.type(), List.of(pair.get0(), pair.get1()),
                   MRec.rec(uri(law.name()), lst(motif)), check, false);
            return new Result(law, role, check.result.verdict(), lhs, rhs, check.left, check.right, null);
        } catch (final RuntimeException e) {
            // A failed lhs can stop the instruction chain before eq sees either operand.
            final Machine frame = Machine.current().push();
            try {
                operands.slots().forEach(AlgebraTool::slot);
                final Obj left = ObjmtronSerializer.parse(lhs).apply(), right = ObjmtronSerializer.parse(rhs).apply();
                if (left.isFail() || right.isFail()) return Result.failed(law, role, lhs, rhs, left, right);
            } catch (final RuntimeException ignored) {
                // Report the original verification error when a side cannot be evaluated separately.
            } finally {
                frame.pop();
            }
            return Result.uncheckable(law, role, "the equation could not be evaluated: " + message(e));
        }
    }

    /** Run a report row through the same role binding, sample pool and verdict checks as instance.verify(). */
    private static Result verifyRule(final Rec instance, final Type carrier, final List<Obj> samples,
                                     final Law law, final String role, final Obj motif) {
        try {
            final boolean holds = verify(instance, carrier, samples, MRec.rec(uri(law.name()), lst(motif)), null, false);
            final String expression = motif.toString();
            return holds ? Result.holds(law, role, expression, "true", bool(true), bool(true))
                         : Result.failed(law, role, expression, "true", bool(false), bool(true));
        } catch (final RuntimeException e) {
            return Result.uncheckable(law, role, "the rule could not be evaluated: " + message(e));
        }
    }

    private static String message(final Throwable e) {
        final String message = null == e.getMessage() ? e.getClass().getSimpleName() : e.getMessage();
        return message.length() > 160 ? message.substring(0, 160) + "..." : message;
    }

    private static void slot(final String name, final Obj value) {
        Machine.current().memory().write(name, value);
    }

    /**
     * THE OPERAND AN ELEMENT ROLE IS READ AS (Marko, 2026-12-01). A value is written to its slot and read back
     * ({@code *d}). An OPERATION is a parametric identity (Parametric Identities in Ring Theory): the element is what it
     * answers for the probe, {@code *a.zero()}. rel's zero is no arrow, which no slot holds and no rec keeps, so its
     * algebra names {@code zero()}. code's elements are operations themselves, so its roles stay slotted.
     */
    private static String operand(final Operands operands, final String name, final Obj element) {
        final Type type = operands.type();
        if (element.isInst() && !CODE_TID.basePath().equals(null == type.tid().basePath() ? type.tid() : type.tid().basePath()))
            return call(element.asInst().tid().basePath().name(), A);
        operands.slots().put(name, element);
        return "*" + name;
    }

    /**
     * The operands a check runs over: {@code *a} is the probe, {@code *b} its distinct partner, {@code *d} the
     * identity a {@code unit} law reads and {@code *z} the zero an {@code absorbing} law reads.
     *
     * <p>THE PROBE PAIR IS GUARDED FIRST ({@link #degenerate}) — a law whose operands are not values of the
     * carrier or are the same element is answered {@code uncheckable} before its equation is run. Both analyzers
     * pass through here, so {@link #analyzeTypeInst(Type, Inst, List)} refuses a degenerate probe exactly as
     * {@link #analyzeType(Type, List)} does.
     */
    private static List<Result> check(final Type type, final Op op, final List<Law> claimed, final Obj third) {
        final List<Result> results = new ArrayList<>();
        if (null == op) {
            for (final Law law : claimed)
                results.add(Result.unchecked(law, OP, "no operation is bound"));
            return results;
        }
        final Pair<Obj, Obj> operands = probe(type);
        if (null == operands) {
            for (final Law law : claimed)
                results.add(Result.uncheckable(law, op.role(), "no probe"));
            return results;
        }
        if (!Machine.loaded()) {
            for (final Law law : claimed)
                results.add(Result.uncheckable(law, op.role(), "no machine to evaluate against"));
            return results;
        }
        final Obj probe = operands.get0();
        final Obj partner = operands.get1();
        final Operands inputs = new Operands(type, operands, third, op.inst().isGather());
        final Roles roles = roles(type);
        for (final Law law : claimed) {
            final String probeReason = degenerate(type, probe, partner);
            if (null != probeReason)
                results.add(Result.uncheckable(law, op.role(), probeReason));
            else
                results.addAll(test(inputs, op, roles, law));
        }
        return results;
    }

    private static final List<Law> GRAPH_LAWS = List.of(Law.incidence, Law.binary_incidence, Law.labeled_incidence, Law.boolean_adjacency);

    /**
     * the laws polynomial_theory states of its expand and factor (Marko, 2026-12-18): a ring with orthogonal summands
     */
    private static final List<Law> POLYNOMIAL_LAWS = List.of(Law.injective, Law.orthogonal);

    /**
     * A POLYNOMIAL'S LAWS, JUDGED BY ITS OWN RULES: each claim runs the motifs the polynomial theory states for it, its
     * roles bound from the type's instance, over the type's samples (the third among them when one is registered).
     */
    private static List<Result> polynomial(final Type type, final List<Law> claims, final Obj third) {
        if (!Machine.loaded())
            return claims.stream().map(law -> Result.uncheckable(law, "polynomial", "no machine to evaluate against")).toList();
        final Rec instance = TheoryHelper.instance(type, mInstSet.POLYNOMIAL_FORM);
        final Pair<Obj, Obj> pair = probe(type);
        if (null == pair || Stream.of(pair.get0(), pair.get1()).anyMatch(x -> !isValue(type, x)))
            return claims.stream().map(law -> Result.uncheckable(law, "polynomial", "no polynomial sample")).toList();
        final List<Obj> samples = null == third ? List.of(pair.get0(), pair.get1()) : List.of(pair.get0(), pair.get1(), third);
        final Rec stated = TheoryHelper.rules(instance.tid());
        final List<Result> results = new ArrayList<>();
        for (final Law law : claims) {
            final Obj motifs = stated.atDirect(uri(law.name()));
            if (!motifs.isLst() || motifs.isNoObj()) {
                results.add(Result.unchecked(law, "polynomial", "the polynomial declares no " + law + " rule"));
                continue;
            }
            try {
                final boolean holds = verify(instance, type, samples, MRec.rec(uri(law.name()), motifs), null, false);
                results.add(new Result(law, "polynomial", holds ? Verdict.holds : Verdict.failed, motifs.toString(), "true",
                                       bool(holds), bool(true), null));
            } catch (final RuntimeException e) {
                results.add(new Result(law, "polynomial", Verdict.failed, law.name(), "true", null, null, message(e)));
            }
        }
        return results;
    }

    private static List<Result> graph(final Type type, final List<Law> claims, final GraphSamples supplied) {
        if (!Machine.loaded())
            return claims.stream().map(law -> Result.uncheckable(law, "graph", "no machine to evaluate against")).toList();
        final Rec instance = TheoryHelper.instance(type, mInstSet.GRAPH_FORM);
        for (final String role : List.of(OUT_I, IN_I, OUT_A, IN_A)) {
            final Obj bound = instance.at(f(role));
            if (!bound.isInst() || bound.isNoObj())
                return claims.stream().map(law -> Result.unchecked(law, role, "the graph declares no " + role + " instruction")).toList();
        }
        final Pair<Obj, Obj> pair = supplied == null ? probe(type) : null;
        // A STRUCTURE'S ELEMENTS ARE NO VALUES OF IT (GraphSamples.of): their carrier is the one the samples name, and
        // every element is a sample
        final Type carrier = null == supplied || null == supplied.carrier() ? type : supplied.carrier();
        final List<Obj> samples = supplied != null
                ? supplied.elements().isEmpty()
                ? Stream.of(supplied.va(), supplied.vb(), supplied.ea(), supplied.eb()).filter(Objects::nonNull).toList()
                : supplied.elements()
                : pair == null ? List.of() : List.of(pair.get0(), pair.get1());
        if (samples.isEmpty() || samples.stream().anyMatch(x -> !isValue(carrier, x) || !x.c().isOne()))
            return claims.stream().map(law -> Result.uncheckable(law, "graph", "no graph carrier sample")).toList();
        final List<Result> results = new ArrayList<>();
        final Rec stated = TheoryHelper.rules(instance.tid());
        for (final Law law : claims) {
            final Obj motifs = stated.atDirect(uri(law.name()));
            if (!motifs.isLst() || motifs.isNoObj()) {
                results.add(Result.unchecked(law, "graph", "the graph declares no " + law + " rule"));
                continue;
            }
            try {
                List<Obj> pool = samples;
                if (law != Law.incidence) {
                    final Obj predicate = instance.at(f(ISA_EDGE));
                    if (!predicate.isInst() || predicate.isNoObj()) {
                        results.add(Result.unchecked(law, ISA_EDGE, "the graph declares no edge predicate"));
                        continue;
                    }
                    if (supplied == null) {
                        final Map<Object, Obj> neighbors = new LinkedHashMap<>();
                        for (final Obj sample : samples) {
                            graphNeighbor(neighbors, type, sample);
                            graphNeighbors(instance, type, sample, OUT_I, neighbors);
                            graphNeighbors(instance, type, sample, IN_I, neighbors);
                        }
                        pool = List.copyOf(neighbors.values());
                    } else {
                        if (Stream.of(supplied.va(), supplied.vb()).filter(Objects::nonNull).anyMatch(x -> graphEdge(predicate, x))
                                || Stream.of(supplied.ea(), supplied.eb()).filter(Objects::nonNull).anyMatch(x -> !graphEdge(predicate, x)))
                            throw MTronException.of("the named graph sample has the wrong sort");
                    }
                }
                final Rec rules = MRec.rec(uri(law.name()), motifs);
                final boolean holds;
                if (stated.has(Law.labeled_incidence.name())) {
                    if (supplied == null || supplied.labelCarrier() == null || supplied.labels().isEmpty()) {
                        results.add(Result.uncheckable(law, "graph", "the labeled graph requires a label carrier and samples"));
                        continue;
                    }
                    holds = verify(instance, List.of(carrier, supplied.labelCarrier()), List.of(pool, supplied.labels()), rules, null, false);
                } else holds = verify(instance, carrier, pool, rules, null, false);
                results.add(new Result(law, "graph", holds ? Verdict.holds : Verdict.failed, motifs.toString(), "true",
                                       bool(holds), bool(true), null));
            } catch (final RuntimeException e) {
                results.add(new Result(law, "graph", Verdict.failed, law.name(), "true", null, null, message(e)));
            }
        }
        return results;
    }

    /** Compare each source with the destinations its incidence, adjacency, or composed incidence reaches. */
    private static List<Obj> graphTargets(final Rec instance, final Type carrier, final List<Obj> samples, final boolean binary) {
        final Map<Object, Obj> neighbors = new LinkedHashMap<>();
        for (final Obj sample : samples) {
            graphNeighbor(neighbors, carrier, sample);
            for (final String role : List.of(OUT_A, IN_A))
                graphNeighbors(instance, carrier, sample, role, neighbors);
            for (final String first : List.of(OUT_I, IN_I)) {
                final Map<Object, Obj> incident = new LinkedHashMap<>();
                graphNeighbors(instance, carrier, sample, first, incident);
                neighbors.putAll(incident);
                if (binary)
                    for (final Obj via : incident.values())
                        graphNeighbors(instance, carrier, via, OUT_I.equals(first) ? IN_I : OUT_I, neighbors);
            }
        }
        return List.copyOf(neighbors.values());
    }

    private static void graphSorts(final Map<String, List<Obj>> pools, final Obj predicate, final List<Obj> samples,
                                   final String vertexSlot, final String edgeSlot) {
        final List<Obj> vertices = new ArrayList<>(), edges = new ArrayList<>();
        for (final Obj sample : samples)
            (graphEdge(predicate, sample) ? edges : vertices).add(sample);
        pools.put(vertexSlot, vertices);
        pools.put(edgeSlot, edges);
    }

    private static boolean graphEdge(final Obj predicate, final Obj sample) {
        final Obj edge = predicate.apply(sample);
        if (!edge.isBool() || !edge.c().isOne())
            throw MTronException.of("isa_edge returned %s for %s", edge, sample);
        return edge.boolValue();
    }

    private static void graphNeighbor(final Map<Object, Obj> neighbors, final Type type, final Obj value) {
        if (value.isFail() || !value.c().isExact() || value.c().min() < 0L || !isValue(type, value.c(1L)))
            throw MTronException.of("invalid graph neighbor: %s", value);
        final Obj unit = value.c().isOne() ? value : value.c(1L);
        // A NEIGHBOR IS KEYED AS ITS SLOT READS IT, at no address (a slot is read with *, which strips it): an element
        // sampled at its address and the value a role returns of it are one neighbor, where keyed by the address the one,
        // and by the value the other, each pgrph element was in the pool twice
        neighbors.putIfAbsent(Space.Helper.detach(unit), unit);
    }

    private static void graphNeighbors(final Rec instance, final Type type, final Obj from, final String role,
                                       final Map<Object, Obj> neighbors) {
        instance.at(f(role)).apply(from).stream().forEach(value -> graphNeighbor(neighbors, type, value));
    }

    /* ------------------------------------------------------------------ the probe precondition */

    /**
     * THE DEGENERATE-PROBE PRECONDITION — the reasons a law's verdict would be evidence of nothing, or null when
     * the probe pair is sound. Checked per law, BEFORE the equation runs, and reported as {@code uncheckable}
     * (never {@code failed}): two sides that agree over operands the operation never received say nothing about
     * the carrier.
     *
     * <p>The motivating bug — {@code verify(plus?int<=int, [monoidic, commutative])} answered {@code commutative
     * FAILED} with {@code got=>'12'}, a str holding the partner operand, while {@code monoidic} still reported
     * {@code holds}. Equality of two expressions is no evidence when the operands are of the wrong type
     * ({@code "the probe is not a value of the carrier"}) or identical ({@code "the probe operands are
     * identical"}). There are exactly these two reasons, and no third: a product that equals one of its operands
     * is ABSORPTION, a property of the operation that a law is judged over (bool's {@code or} and {@code and}
     * collapse every probe to {@code true}/{@code false} and are still commutative), so it is never a broken
     * operand binding. Refusing it made {@code bool}'s {@code or} report {@code commutative} uncheckable on a
     * claim that in fact holds.
     */
    private static String degenerate(final Type type, final Obj a, final Obj b) {
        if (!ofCarrier(type, a) || !ofCarrier(type, b))
            return "the probe is not a value of the carrier";
        if (equal(a, b))
            return "the probe operands are identical";
        return null;
    }

    /**
     * Is this obj a value of the carrier? Two reads, both required: its tid sits on the carrier's path (a
     * refinement of the carrier's own address is still on that path), and the carrier's type test admits the
     * value's type — a {@code str("12")} registered as int's probe has neither, and a value that renders as a
     * different type (the {@code got=>'12'} symptom) is refused here rather than compared.
     */
    private static boolean ofCarrier(final Type type, final Obj operand) {
        if (null == type || null == type.tid() || !isValue(type, operand))
            return false;
        final fURI carrier = null == type.tid().basePath() ? type.tid() : type.tid().basePath();
        final fURI value = null == operand.tid() ? null
                : (null == operand.tid().basePath() ? operand.tid() : operand.tid().basePath());
        if (null == value)
            return false;
        // a value of the type's own address is one of it too: a refinement keeps its base's tid in its type, not in
        // its values (datetime::T's is uri, a datetime's is /m/math/datetime)
        return value.equals(carrier) || value.hasPrefix(carrier) || carrier.hasPrefix(value)
                || (null != type.vid() && value.equals(null == type.vid().basePath() ? type.vid() : type.vid().basePath()));
    }

    /**
     * Each probe operand is read first at the type's own address, then at its carrier
     * tid. A missing partner defaults to the first operand. A missing first operand comes from the declaration under
     * {@code zero}/{@code bottom}, then {@code one}/{@code top}/{@code id}. A
     * type whose declaration names neither, or whose {@code zero}/{@code one} is not a value of the type, answers
     * {@code uncheckable "no probe"}: the algebra never said what element to try. {@code code} carries no scalar
     * sample: its operand is the type's own identity morphism, else {@code id()}.
     */
    private static Pair<Obj, Obj> probe(final Type type) {
        if (null == type || null == type.tid())
            return null;
        final Pair<Obj, Obj> own = null == type.vid() ? null
                : SAMPLE.get(null == type.vid().basePath() ? type.vid() : type.vid().basePath());
        final fURI carrier = null == type.tid().basePath() ? type.tid() : type.tid().basePath();
        final Pair<Obj, Obj> pair = overlay(SAMPLE.get(carrier), own);
        if (null != pair && null != pair.get0() && null != pair.get1())
            return pair;
        final Obj first = null == pair || null == pair.get0() ? declaredProbe(type, carrier) : pair.get0();
        return null == first ? null : Pair.with(first, null == pair || null == pair.get1() ? first : pair.get1());
    }

    private static Obj declaredProbe(final Type type, final fURI carrier) {
        if (CODE_TID.basePath().equals(carrier)) {
            for (final Map.Entry<Obj, Obj> entry : algebra(type).jvm().entrySet()) {
                if (!entry.getValue().isRec())
                    continue;
                final Obj identity = value(type, entry.getValue().asRec(), ONE, ID);
                if (null != identity)
                    return identity;
            }
            return instB(mInstSet.ID_INST_TID, lst());
        }
        for (final List<String> roles : List.of(List.of(ZERO, BOTTOM), List.of(ONE, TOP, ID))) {
            for (final Map.Entry<Obj, Obj> entry : algebra(type).jvm().entrySet()) {
                if (!entry.getValue().isRec())
                    continue;
                final Obj candidate = value(type, entry.getValue().asRec(), roles.toArray(String[]::new));
                if (isValue(type, candidate))
                    return candidate;
            }
        }
        return null;
    }

    /**
     * Is this obj a value of the type (not an operation, not nothing, not a type)?
     */
    private static boolean isValue(final Type type, final Obj candidate) {
        if (null == candidate || candidate.isNoObj() || candidate.isInst() || candidate.isCode() || candidate.isType())
            return false;
        try {
            return candidate.test(type);
        } catch (final Throwable e) {
            return false;
        }
    }

    /**
     * {@code lhs.op(rhs)} as mtron — the chain form the algebra tests write ({@code *a.plus(*b)}).
     */
    private static String apply(final String op, final String lhs, final String rhs) {
        return lhs + "." + op + "(" + rhs + ")";
    }

    /**
     * {@code lhs.op()} as mtron — a unary operation ({@code *a.neg()}).
     */
    private static String call(final String op, final String lhs) {
        return lhs + "." + op + "()";
    }

    /* ------------------------------------------------------------------ the verdict */

    private enum Verdict {
        holds, failed, unchecked, uncheckable
    }

    /**
     * One law's verdict, with the two OBJs the equation actually evaluated to — one per side, not one rendered
     * string. Both sides are kept because a single side is not evidence: the bug this structure exists to expose
     * reported {@code "got"=>'12'} for {@code plus?int<=int}, a str holding the partner operand, and no reader
     * could tell whether the lhs had computed anything at all.
     */
    private record Result(Law law, String role, Verdict verdict, String lhs, String rhs, Obj gotL, Obj gotR,
                          String reason) {

        static Result holds(final Law law, final String role, final String lhs, final String rhs,
                            final Obj gotL, final Obj gotR) {
            return new Result(law, role, Verdict.holds, lhs, rhs, gotL, gotR, null);
        }

        static Result failed(final Law law, final String role, final String lhs, final String rhs,
                             final Obj gotL, final Obj gotR) {
            return new Result(law, role, Verdict.failed, lhs, rhs, gotL, gotR, null);
        }

        static Result unchecked(final Law law, final String role, final String reason) {
            return new Result(law, role, Verdict.unchecked, "", "", null, null, reason);
        }

        static Result uncheckable(final Law law, final String role, final String reason) {
            return new Result(law, role, Verdict.uncheckable, "", "", null, null, reason);
        }
    }

    /**
     * One law's verdict as a rec: {@code {law, role, lhs, rhs}} plus the evaluated pair {@code got=>
     * [lhs-result, rhs-result]} on a judged law, {@code reason} on an unchecked/uncheckable one. The pair is a
     * {@code lst} of the two {@code Obj}s — {@code got=>[35,35]} says both sides reached the operation, while
     * {@code got=>['12',35]} names the broken side immediately.
     */
    private static Obj toRec(final Result result) {
        final Map<Obj, Obj> map = new LinkedHashMap<>();
        map.put(uri(LAW), uri(result.law().name()));
        if (null != result.role())
            map.put(uri(ROLE), uri(result.role()));
        map.put(uri(LHS), str(result.lhs()));
        map.put(uri(RHS), str(result.rhs()));
        if (null != result.gotL() && null != result.gotR())
            map.put(uri(GOT), lst(result.gotL(), result.gotR()));
        if (null != result.reason())
            map.put(uri(REASON), str(result.reason()));
        return MRec.rec(map);
    }
}
