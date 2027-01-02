/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.process;

import com.google.common.math.LongMath;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.TypeHelper;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.util.MTronException;

import java.util.*;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Typer — the compiler's fourth stage and the ONE GATEWAY for type-checking/inference: the utilities the rewriter,
 * the resolver and the processor call, at compile time or at run time, with the typer's own STATE deciding how far
 * the assertions go.
 * <p>
 * THE STATE IS THE TYPER'S REC ({@code ::compiler/process/typer}), not a registry: a {@code check} field holds one flag per
 * type-check point ({@link #CODE_RESOLVE}, {@link #INST_RNG}, {@link #INST_DOM}, {@link #TYPE_PRED},
 * {@link #OBJ_WRITE}). Each flag is a {@code bool::T} today — a more fine-grained realization later (a level, a
 * predicate) is a stronger value at the same key, not a new grammar — and grouping them under {@code check} leaves
 * the typer free to acquire more orthogonal features beside it.
 * <pre>
 * typer::[check=>[code_resolve=>bool::T, inst_rng=>bool::T, inst_dom=>bool::T,
 *                 type_pred=>bool::T, obj_write=>bool::T],
 *         unfold=>[uri=>int::T, lst=>int::T, rec=>int::T, str=>int::T]]
 * </pre>
 * Beside {@code check}, {@code unfold} bounds how many copies a span may unfold into ({@link #UNFOLD}), and the typer's
 * {@code analyzer} keeps what it is asked: the type at an address ({@link #type}).
 * <p>
 * {@link Helper} is the funnel. It also holds the stage's <b>deduction rule</b> — which instruction <em>implementation</em>
 * a type resolves to (the contract between a family read and the resolver).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Typer extends Component, Compiler.Stage<Code> {

    @Override
    default Code apply(final Obj source, final Report report) {
        if (report == Report.NoopReport.INSTANCE) return Compiler.Stage.super.apply(source, report);
        return report.within(() -> ProcessCompiler.observe(TYPER, source, report, () -> this.apply(source)));
    }

    // ======================== the typer's state ========================

    /**
     * the state field: one flag per type-check point.
     */
    fURI CHECK = f("check");
    /**
     * require code to be fully resolved before evaluation.
     */
    fURI CODE_RESOLVE = f("code_resolve");
    /**
     * require the result to match the instruction's range.
     */
    fURI INST_RNG = f("inst_rng");
    /**
     * require the object to match the instruction's domain.
     */
    fURI INST_DOM = f("inst_dom");
    /**
     * require a value to match its type's predicate.
     */
    fURI TYPE_PRED = f("type_pred");
    /**
     * require a value to match its type on a space write.
     */
    fURI OBJ_WRITE = f("obj_write");
    fURI REFUSE_REDEFINITION = f("refuse_redefinition");

    /**
     * every type-check point, in the order the boot profile and the console present them.
     */
    List<fURI> CHECKS = List.of(CODE_RESOLVE, INST_RNG, INST_DOM, TYPE_PRED, OBJ_WRITE);

    /**
     * the state field: HOW FAR A SPAN MAY UNFOLD (Marko, 2026-11-24), one {@code int::T} bound per carrier, the most
     * copies the span of an obj may unfold into. A span past its bound fails rather than building an outsized obj.
     */
    fURI UNFOLD = f("unfold");
    /**
     * the most copies a uri's span unfolds its path into: {@code <a/b>{n}}, {@code pow(n)}, and a span a uri takes
     * from its lhs ({@code 'a'{n}.as(uri::T)}). A span range ({@code <a/b>{m,n}}) is bounded by its farthest power, the
     * copies its powers hold together and the words their sum expands into, counted in copies of the uri's own words
     * ({@code Uri.Helper.power}), so an open range is refused, but on the hole, whose every power but the unit is the
     * hole.
     */
    fURI UNFOLD_URI = f(URI);
    /**
     * the most copies a span lays along a lst axis ({@code [5{n}]}, an argument list), and a lst's span unfolds as its
     * power ({@code [1,2]{n}}, {@code pow(n)}), as does the count a stream's product takes for a lst's power
     * ({@code {n}[a].prod()} is {@code [a]{n}}). As {@link #UNFOLD_REC} does a rec's, it also bounds the words a sum or
     * {@code as(uri::T)} expands a lst into, by the copies of the lst's own letters it holds, since its braces multiply
     * its words and a span's copies share its sub-words ({@code Lst.Helper.words}), and the sum a range builds, by its
     * powers' copies together.
     */
    fURI UNFOLD_LST = f("lst");
    /**
     * the most powers a rec's span joins: {@code [a=>b]{n}}, each power of a span range, and an open span's powers
     * ({@code [a=>b]{+}}), which stop at the first that holds no traversal, so a cycle's closure fails at the bound. It also
     * bounds each power past the first, and the sum a range builds, by the copies of the rec's own traversals it holds,
     * since a cycle with a branch doubles them at every power.
     */
    fURI UNFOLD_REC = f("rec");
    /**
     * the most copies of a str the str sum lays end to end: {@code {n}'a'.sum()} is n a's (Marko, 2026-12-29: the str
     * sum weighs its copies, "like {3}2.sum() yields 6"), so the copies past the bound fail as a lst's do.
     */
    fURI UNFOLD_STR = f("str");
    /**
     * the bound an unfold the state does not name reads.
     */
    long UNFOLD_DEFAULT = 100L;

    /**
     * the boot default: every assertion on except {@link #CODE_RESOLVE}.
     */
    static boolean defaultsOn(final fURI flag) {
        return !CODE_RESOLVE.equals(flag);
    }

    /**
     * the boot default as a rec — LAZY, and never on an assertion read path: building the flags mints bools, whose
     * construction runs a type check, so a static field here would re-enter the typer's own initialization.
     */
    static Rec defaults() {
        return Defaults.CHECK;
    }

    final class Defaults {
        private static final Rec CHECK = rec(
                uri(CODE_RESOLVE), BOOL_FALSE,
                uri(INST_RNG), BOOL_TRUE,
                uri(INST_DOM), BOOL_TRUE,
                uri(TYPE_PRED), BOOL_TRUE,
                uri(OBJ_WRITE), BOOL_TRUE);

        private Defaults() {}
    }

    /**
     * this typer's state — its {@code check} rec, the boot defaults when it declares none.
     */
    default Rec check() {
        final Obj check = this.at(uri(CHECK));
        return check.isNoObj() ? rec() : check.asRec();
    }

    /**
     * is a type-check point on IN THIS TYPER? A point the state does not name falls back to the boot default.
     */
    default boolean asserts(final fURI flag) {
        final Obj check = this.at(uri(CHECK));
        final Obj on = check.isNoObj() ? noobj() : Helper.raw(check.asRec(), flag.name());
        return on.isNoObj() ? defaultsOn(flag) : on.boolValue();
    }

    /**
     * turn a type-check point on or off IN THIS TYPER — the state is the typer's own rec, so a machine, a pushed
     * frame, or a test boot can each set its own degree of checking.
     */
    default Typer asserts(final fURI flag, final boolean value) {
        if (this.at(uri(CHECK)).isNoObj())
            this.at(uri(CHECK), rec(new LinkedHashMap<>(defaults().jvm())), MUTABLE);
        this.check().at(uri(flag), bool(value), MUTABLE);
        return this;
    }

    // ======================== the type at an address ========================

    /**
     * THE TYPER'S STATISTICS ARE ITS ANALYZER'S, as the processor's are its own: each {@link #type} a declaration
     * answered ({@code type/known}), and each nothing is declared for ({@code type/unknown}), together every ask.
     */
    fURI TYPE_KNOWN_PROBE = f(TYPE).extend("known");
    fURI TYPE_UNKNOWN_PROBE = f(TYPE).extend("unknown");

    /**
     * THE TYPE AT AN ADDRESS (Marko, 2026-12-24): what the {@code ?typeq} of the space that holds the address declares
     * there, its form in its span and its point coefficient in its point, read as {@code ?typeq} reads it: up the
     * address's path to the nearest declaration, and a union or a sum as its members, a stream of types being their
     * coproduct. {@code g:V} declares {@code {2}} the sum of its labels' prop types, so the type at {@code g:V/1} is
     * person/prop's and software/prop's, a level below.
     * It is the declaration as the space's {@code ?typeq} holds it ({@link QCollection#held}): no data is read, and no
     * type is inferred, which a table space does when its {@code ?typeq} is first read through it. A COLLECTION THAT
     * READS AS ITS RECORDS ({@link SchemaSpace#readsRecords}, a graph's label as its elements) is typed by them (Marko,
     * 2026-12-25): at the collection's own address, where nothing holds but its records, the level below it
     * ({@code {2}T{*}}), the type is theirs, so the type at {@code g:person} is the person elements' type; any other
     * address of the space (an element, a flat entry) reads as itself. Anything ({@code #{*}})
     * where nothing is declared, as {@code ?typeq} answers, and in a space that keeps no {@code ?typeq}. The address is
     * the one a read names (Machine.read): its prefix aligned and {@code ~} located, as the selector names it.
     */
    default Obj type(final fURI address) {
        final Space space = Machine.current().memory().getSpaceFor(address);
        final Obj held = TypeHelper.expanded(QCollection.held(space, address));
        final Obj declared = space instanceof final SchemaSpace schema && schema.readsRecords()
                && address.equals(SchemaSpace.Helper.address(schema, address.name()))
                && held.stream().noneMatch(term -> cInt.ONE().within(term.tid().s()))
                ? TypeHelper.below(held, 1)
                : held;
        Analyzer.Helper.incr(this.analyzer(), declared.isNoObj() ? TYPE_UNKNOWN_PROBE : TYPE_KNOWN_PROBE, 1L);
        return declared.isNoObj() ? T(ALL.maybeSome()) : declared;
    }

    /**
     * Type-check {@code code} according to this typer's enabled assertions.
     *
     * @param code the code to type-check
     * @return the type-checked code
     */
    Code apply(Obj code);

    /**
     * the deduction rule: for a type, which instruction implementation it reaches, given the instruction sets
     * mounted on the machine.
     */
    final class Helper {

        private Helper() {}

        /**
         * THE INSTRUCTION A TYPE RESOLVES TO — the most specific registered contract of {@code genericInst}'s family
         * whose {@code dom} lies on {@code type}'s single path to the root ({@code nat -> int -> #}), ranked
         * closest-to-the-token first. {@code nat::T}'s {@code plus} is the {@code int}-dom contract; an
         * {@code imperial} {@code plus} is its own, {@code real}'s is next, and its sibling {@code metric}'s is
         * never admitted. So a type with no implementation of its own continues up its path until it resolves to a
         * base type's — which is what makes {@code ?dom=nat} resolve at all.
         * <p>
         * The returned instruction is the registered contract itself: its {@code tid} names the endpoints it was
         * registered over (the implementation's, not the query's) and its function is the implementation that
         * runs. A caller keying on the address reads {@code returned.tid()}; one that sets a chain instruction's tid
         * writes {@code genericInst.tid(returned.tid())}.
         * <p>
         * {@code null} when nothing is admitted — never a guess: a family read and a resolver must both decline,
         * so that no law-driven rewrite fires on the wrong type. {@code type} decides the dom axis; a dom/rng
         * already on {@code genericInst} decides the rng axis (an exact rng match ranks first).
         *
         * @param instSet     the instruction set to search — the machine's union ({@link Machine#instset()}) in
         *                    production, where one family may be registered across several sets
         * @param type        the type being typed (the operand, e.g. {@code nat::T})
         * @param genericInst the underspecified instruction ({@code |plus}); its family name and any rng it
         *                    already carries are the query
         * @return the most specific admitted contract, or null when none is admitted
         */
        public static Inst deduceTypeInst(final InstSet instSet, final Type type, final Inst genericInst) {
            return null == genericInst ? null : deduceTypeInst(instSet, type, genericInst.tid());
        }

        /**
         * {@link #deduceTypeInst(InstSet, Type, Inst)} from an op address alone — what {@code Law.Helper.declared} has
         * before resolution, when it knows the family ({@code /m/inst/plus}) and the operand but holds no instruction.
         */
        public static Inst deduceTypeInst(final InstSet instSet, final Type type, final fURI op) {
            if (null == instSet || null == op || null == op.basePath()) return null;
            final Type dom = null != type ? type : (op.hasDom() ? T(op.dom()) : null);
            if (null == dom) // nothing to deduce from: fail closed
                return null;
            final Type rng = op.hasRng() ? T(op.rng()) : null;
            // the family alone: a union answers it from its memoized merge, where streaming insts() scanned every
            // instruction of every level per deduction
            return admitted(instSet.insts(op).stream(), op, dom, rng)
                    .findFirst()
                    .orElse(null);
        }

        /**
         * {@link #deduceTypeInst(InstSet, Type, Inst)} over the current machine's instset — the union of every
         * mounted set, which is where a family's contracts actually live together.
         */
        public static Inst deduceTypeInst(final Type type, final Inst genericInst) {
            return null == genericInst ? null : deduceTypeInst(Machine.current().instset(), type, genericInst.tid());
        }

        /**
         * {@link #deduceTypeInst(InstSet, Type, Inst)} over the current machine's instset, from an op address.
         */
        public static Inst deduceTypeInst(final Type type, final fURI op) {
            return deduceTypeInst(Machine.current().instset(), type, op);
        }

        /**
         * THE ADMISSION RULE — the contracts of one family that may legally run for {@code queriedDom}, ranked.
         * <ul>
         *   <li><b>dom</b> is a PATH relation, not a name match: a contract's dom is admitted iff it lies on
         *       {@code queriedDom}'s single path to the root ({@link Type#pathIncludes}), so {@code nat} admits
         *       the {@code int} contract and {@code imperial} admits {@code real}'s — while siblings never admit
         *       each other ({@code metric} is off {@code imperial}'s path);</li>
         *   <li><b>rng</b> is admitted by the same rule, and a root or generic rng ({@code #}, {@code A}) admits
         *       nothing specific — it is the weakest claim, not a match for everything;</li>
         *   <li><b>ranking</b>: an exact rng match first (that is what {@code ?rng=} asks for), then
         *       closest-to-the-token on the dom axis ({@link Type#pathTo}), then on the rng axis. Deterministic
         *       on purpose — a family read, a resolver and {@code Law.Helper.declared} must agree on the winner.</li>
         * </ul>
         * A null {@code queriedDom} admits the whole family, unranked (a bare family read).
         *
         * @param insts      the candidate instructions — a set's whole table, as the stream a family is cut from
         * @param pattern    the query instruction, read for its base path and any rng it carries
         * @param queriedDom the type being typed, or null for an unranked family read
         * @param queriedRng the type on whose path to the root a contract's rng must lie, or null when the rng is unconstrained
         * @return the admitted contracts, ranked when a dom is queried
         */
        public static Stream<Inst> admitted(
                final Stream<Inst> insts, final fURI pattern, final Type queriedDom, final Type queriedRng) {
            return admitted(insts, pattern, queriedDom, queriedRng, false);
        }

        /**
         * The same admission, with GENERIC BINDING ON OR OFF for the <em>read</em> path. A call's contract is
         * selected with binding off: a generic declaration is the weakest claim and must not be chosen for a call
         * where a specific contract fits (or a call on a generic lhs re-selects its own declaration forever). A
         * space read asks a different question — "the declaration behind this address" — and there the generic
         * binds: a queried {@code A} admits every concrete declaration, and a declared {@code A} is admitted for a
         * concrete query. Two generics never bind each other (there is nothing to bind).
         */
        public static Stream<Inst> admitted(
                final Stream<Inst> insts,
                final fURI pattern,
                final Type queriedDom,
                final Type queriedRng,
                final boolean bindGeneric) {
            Objects.requireNonNull(insts, "insts");
            Objects.requireNonNull(pattern, "pattern");
            final boolean genericDom = bindGeneric && null != queriedDom && queriedDom.isGeneric();
            final boolean genericRng = bindGeneric && null != queriedRng && queriedRng.isGeneric();
            // A GENERIC IS BOUND, EVEN BY ANOTHER GENERIC (Marko, 2026-11-29): A and B are alpha-equivalent when
            // neither carries another constraint, so a queried B binds the declared A (and a queried A binds a
            // declared B) — the read answers the declaration with its variables renamed, nothing cycles because
            // only the READ path admits generics (a call's contract selection never does)
            final Stream<Inst> family = family(insts, pattern);
            final List<fURI> requestedArgs = bindGeneric && pattern.hasArgs() ? pattern.args() : null;
            final Stream<Inst> contracts = null == requestedArgs ? family
                    : family.filter(inst -> argumentRank(requestedArgs, inst) < Integer.MAX_VALUE);
            final Stream<Inst> candidates = genericDom || genericRng
                    ? contracts
                    .filter(i -> genericDom
                            || null == queriedDom
                            || queriedDom.pathIncludes(i.dom())
                            || i.dom().isGeneric())
                    .filter(i -> genericRng
                            || (null == queriedRng
                            ? (!pattern.hasRng()
                            || pattern.rng().generalizes(i.rng().vidOrTid()))
                            : (queriedRng.pathIncludes(i.rng())
                            || i.rng().isGeneric())))
                    : contracts
                    .filter(i -> null == queriedDom || queriedDom.pathIncludes(i.dom()))
                    .filter(i -> null == queriedRng
                            ? (!pattern.hasRng() || pattern.rng().generalizes(i.rng().vidOrTid()))
                            : (queriedRng.pathIncludes(i.rng())
                            && !i.rng().isRootType()
                            && !i.rng().isGeneric()));
            return genericDom || null == queriedDom
                    ? candidates
                    : candidates.sorted(rank(bindGeneric ? pattern : Inst.Helper.operationTid(pattern), queriedDom, queriedRng));
        }

        /**
         * WHAT A READ OF A CONTRACT'S ADDRESS ANSWERS — the admitted contracts tied with the best one under the ranking
         * {@link #admitted} sorts by, never one the best outranks (Marko, 2026-12-02: {@code *as?datetime<=uri} answered
         * {@code as?uri<=uri} too, admitted as uri lies on datetime's path, but outranked by the exact contract). The
         * access point takes the cut ({@code Machine.read}), over whatever answered: memory's most specific claimant or the
         * instset's union, each of which answers every contract the dom admits. A ranking is ONE family's, so only a
         * read that names one family is cut: a patterned name ({@code /m/inst/+}, {@code /m/inst/#}) reads every family
         * at once, and the category's morphed_to and the console's completion read it whole. A read with no concrete dom
         * is unranked and answered whole too, an answer with fewer than two contracts has nothing to rank, and a
         * candidate that is not a contract always passes. A node read answers its contracts bare, a branch read as
         * rels (key => contract, the key its path below the read's head).
         */
        public static List<Obj> winners(final List<Obj> candidates, final fURI pattern) {
            if (!pattern.hasDom() || pattern.hasPattern()) return candidates;
            final List<Inst> contracts = candidates.stream()
                    .map(candidate ->
                                 pattern.isNode() ? candidate : candidate.asRel().second())
                    .filter(Obj::isObjInst)
                    .map(Obj::asInst)
                    .toList();
            final Type queriedDom = contracts.size() < 2 ? null : T(pattern.dom());
            if (null == queriedDom || queriedDom.isGeneric()) return candidates;
            final Comparator<Inst> rank = rank(pattern, queriedDom, pattern.hasRng() ? T(pattern.rng()) : null);
            final Inst best = contracts.stream().min(rank).orElseThrow();
            return candidates.stream()
                    .filter(candidate -> {
                        final Obj contract =
                                pattern.isNode() ? candidate : candidate.asRel().second();
                        return !contract.isObjInst() || 0 == rank.compare(best, contract.asInst());
                    })
                    .toList();
        }

        /**
         * THE RANKING of a contract read with a concrete dom: the closest argument contracts if the address qualifies
         * them, then an exact rng match, then closest-to-the-token on the dom and rng axes.
         */
        private static Comparator<Inst> rank(final fURI pattern, final Type queriedDom, final Type queriedRng) {
            final List<fURI> requestedArgs = pattern.hasArgs() ? pattern.args() : null;
            final Comparator<Inst> arguments = null == requestedArgs ? (a, b) -> 0
                    : Comparator.comparingInt(i -> argumentRank(requestedArgs, i));
            return arguments.thenComparingInt(i -> pattern.hasRng() && pattern.rng().generalizes(i.rng().vidOrTid()) ? 0 : 1)
                    .thenComparingInt(i -> queriedDom.pathTo(i.dom()))
                    .thenComparingInt(i -> null == queriedRng ? 0 : queriedRng.pathTo(i.rng()));
        }

        /**
         * A declaration read prefers the written signature over a wider coefficient of the same argument type.
         */
        private static int argumentRank(final List<fURI> requested, final Inst inst) {
            final fURI signature = inst.tid().hasArgs() ? inst.tid() : MInst.signature(inst.tid(), inst.args());
            if (!signature.hasArgs()) return Integer.MAX_VALUE;
            final List<fURI> declared = signature.args();
            if (requested.size() != declared.size()) return Integer.MAX_VALUE;
            int rank = 0;
            for (int index = 0; index < requested.size(); index++) {
                final fURI query = requested.get(index);
                final fURI slot = declared.get(index);
                if (!query.one().bimatches(slot.one()) || !query.c().within(slot.c())) return Integer.MAX_VALUE;
                if (!query.c().equals(slot.c())) rank++;
            }
            return rank;
        }

        /**
         * The instructions of one family — every registration sharing the family name of {@code pattern}'s base
         * path (bidirectional names included, {@link fURI#bimatches}). An instruction set's table is keyed by this
         * name, and a set traversals its keys by the same test, so a patterned name reads several families; both are the
         * same family.
         */
        public static Stream<Inst> family(final Stream<Inst> insts, final fURI pattern) {
            return insts.filter(
                            i -> null != i && null != i.tid() && null != i.tid().basePath())
                    .filter(i -> i.tid().basePath().bimatches(pattern.basePath().asNode()));
        }

        /**
         * DOM/RNG ADMISSION — does {@code obj} satisfy {@code type} as a runtime value? The fast-out trusts
         * construction-time validation when the labels and the coefficient already agree, and falls back to the full
         * structural test otherwise. It lives here, not on the executor: the question is a TYPE question, and the
         * typer is the one funnel every type check goes through ({@link Type}, {@link Obj#test(Obj)}).
         * <p>
         * The label comparison is the INSTANTIATION MATCH: a value of {@code object[/m/code]} is an {@code object},
         * so a bracketed id is compared against its erasure (identity, not a claim — the bracket rule in
         * {@link studio.phaseshift.metatron.furi.fURI#test} still refuses {@code object[/m/code].test(object)} at the
         * claim position). A bracketed CONTRACT still fails this fast-out and falls through to the structural test,
         * which is the claim.
         *
         * @param obj  the value being admitted
         * @param type the expected type
         * @return true when the value satisfies the type
         */
        // ======================== the state gateway ========================

        /**
         * THE CURRENT MACHINE'S TYPE-CHECK STATE — read off {@code ::compiler/process/typer/check}. The state is the typer's
         * rec, not a registry, so a pushed frame (its own machine) or a test boot carries its own degree of checking.
         */
        /**
         * A RAW FIELD LOOKUP — name compared, no obj minted. The assertion path must not CONSTRUCT anything: minting
         * a uri or a bool runs a type check, which asks the typer again, which would mint again (a stack overflow at
         * class-init time, and a per-check allocation ever after). The typer's recs are a handful of entries, so the
         * traversal is the cheaper read as well as the safe one.
         */
        /**
         * drop the cached state rec — a write that REPLACES the {@code check} rec (the address write the mtron form
         * makes) must be seen by the next assertion. An in-place flag write ({@code at("check/inst_dom", …)}) needs no
         * invalidation: the cached rec is the object that changed.
         */
        private static Obj raw(final Rec rec, final String name) {
            for (final java.util.Map.Entry<Obj, Obj> entry : rec.recValue().entrySet())
                if (entry.getKey().isUri()
                        && name.equals(entry.getKey().uriValue().name())) return entry.getValue();
            return noobj();
        }

        /**
         * the state is read LIVE, every time: a write is an ordinary rec write, and a rec write REPLACES the node it
         * writes ({@code at("check/inst_dom", …)} swaps the check rec out), so a cached rec would go stale behind the
         * caller's back. The traversals below are over recs with a handful of entries each.
         */
        private static Obj state(final fURI field) {
            // BEFORE OR DURING BOOT there is no machine to ask, and asking would recurse into the very machine being
            // constructed (a bool's construction runs a type check). The boot default is the only safe answer then.
            if (!Machine.loaded()) return noobj();
            final Machine machine = Machine.current();
            if (null == machine) return noobj();
            final Obj stage = typer(machine);
            return stage.isRec() ? raw(stage.asRec(), field.name()) : noobj();
        }

        /** Only an explicit false permits replacing a type without clearing its name first. */
        public static boolean refuseRedefinition() {
            final Obj refuse = state(REFUSE_REDEFINITION);
            return !refuse.isBool() || refuse.boolValue();
        }

        /**
         * is a type-check point on? The one question every stage (rewriter, resolver, processor, space write) asks.
         */
        public static boolean asserts(final fURI flag) {
            final Obj check = state(CHECK);
            final Obj on = check.isNoObj() ? noobj() : raw(check.asRec(), flag.name());
            return on.isNoObj() ? defaultsOn(flag) : on.boolValue();
        }

        /**
         * MAY THIS SPAN UNFOLD? A span of n unfolds into |n| copies, and the bound is the current machine's
         * {@code ::compiler/process/typer/unfold} entry for {@code carrier} ({@link #UNFOLD_URI}, {@link #UNFOLD_LST}, {@link #UNFOLD_REC},
         * {@link #UNFOLD_STR}),
         * {@link #UNFOLD_DEFAULT} when the state names none, read raw as the check points are, since it is asked while
         * objs are being built. A span of at most one copy (the unit, the obj itself, its converse, which reverses each
         * brace and sub-word a lst holds once) unfolds nothing, so it is never refused and reads no state.
         *
         * @param carrier what the span unfolds into
         * @param span    the span
         * @return {@code span}, when the bound admits its copies
         * @throws MTronException when its copies pass the bound
         */
        public static long unfolds(final fURI carrier, final long span) {
            final long copies = Math.abs(span);
            if (copies <= 1L) return span;
            final Obj unfold = state(UNFOLD);
            final Obj bound = unfold.isRec() ? raw(unfold.asRec(), carrier.name()) : noobj();
            final long most = bound.isInt() ? bound.intValue() : UNFOLD_DEFAULT;
            if (copies > most)
                throw MTronException.of(
                        "%s copies unfold past the typer's bound for %s: ::compiler/process/typer/%s/%s is %s",
                        copies, carrier.name(), UNFOLD.name(), carrier.name(), most);
            return span;
        }

        /**
         * MAY THIS SPAN RANGE UNFOLD? A range [m,n] unfolds into its powers m to n, so it is bounded by its farthest power
         * and by the copies all of its powers hold together, both sides of zero, each read as {@link #unfolds(fURI, long)}
         * reads one span, before any power is built. An open side has no farthest power, so it is refused whatever the
         * bound. A lst's range and a uri's are bounded here (Lst.Helper.power, Uri.Helper.power), and then by the words
         * their sum expands into, which only the carrier counts.
         *
         * @param carrier what the span unfolds into
         * @param span    the range
         * @return the powers the range unfolds into, m to n
         * @throws MTronException when an open side, the farthest power or the copies pass the bound
         */
        public static LongStream unfolds(final fURI carrier, final cInt span) {
            final Long low = span.min();
            final Long high = span.max();
            unfolds(carrier, null == low || null == high ? Long.MAX_VALUE :
                    Math.max(Math.abs(Math.max(low, -Long.MAX_VALUE)), Math.abs(Math.max(high, -Long.MAX_VALUE))));
            if (null == low || null == high)
                throw MTronException.of("%s has no farthest power to unfold into a %s", span, carrier.name());
            unfolds(carrier, LongStream.rangeClosed(low, high).map(Math::abs).reduce(0L, LongMath::saturatedAdd));
            return LongStream.rangeClosed(low, high);
        }

        public static boolean codeResolve() {
            return asserts(CODE_RESOLVE);
        }

        public static boolean instDom() {
            return asserts(INST_DOM);
        }

        public static boolean instRng() {
            return asserts(INST_RNG);
        }

        public static boolean typePred() {
            return asserts(TYPE_PRED);
        }

        public static boolean objWrite() {
            return asserts(OBJ_WRITE);
        }

        /**
         * turn one type-check point on or off in the current machine's typer. The state is the typer's rec, so this
         * is the ordinary nested write — {@code Machine.current().compiler().process().typer().at("check/inst_dom", BOOL_TRUE,
         * MUTABLE)} — and the mtron written form is the same act:
         * <pre>
         * &#64;::compiler/process/typer/check >>= +[inst_dom => true]
         * </pre>
         * The console, the docs runner and the tests therefore all write the place the stages read, and a check point
         * this sets to a new value is a stage written, so it moves the compiler's version ({@link Component#version()}),
         * as the mtron write does. Setting a point to the value it holds changes nothing, so it moves nothing: the docs
         * runner sets its points before every example. A stage's own {@link Typer#asserts(fURI, boolean)} moves no
         * version; the compile cache's version reads the check points themselves.
         */
        public static void set(final fURI flag, final boolean value) {
            if (!Machine.loaded()) return;
            final Machine machine = Machine.current();
            if (null == machine) return;
            final Obj stage = typer(machine);
            // the point as the typer asserts it, its default where its check rec names none (BasicTyper.of)
            if (stage.isRec() && value != asserts(flag)) {
                stage.asRec().at(uri(CHECK.name() + "/" + flag.name()), bool(value), MUTABLE);
                machine.compiler().changed();
            }
        }

        private static Obj typer(final Machine machine) {
            final Obj compiler = raw(machine, COMPILER);
            final Obj process = compiler.isRec() ? raw(compiler.asRec(), PROCESS) : noobj();
            return process.isRec() ? raw(process.asRec(), TYPER) : noobj();
        }

        /**
         * turn every type-check point on (the start of a debugging session).
         */
        public static void enableAll() {
            CHECKS.forEach(flag -> set(flag, true));
        }

        /**
         * the type-check points currently on, in declaration order.
         */
        public static Set<fURI> enabled() {
            final Set<fURI> enabled = new LinkedHashSet<>();
            CHECKS.stream().filter(Typer.Helper::asserts).forEach(enabled::add);
            return enabled;
        }

        /**
         * the type-check point named {@code name}, when it is one.
         */
        public static Optional<fURI> flag(final String name) {
            return CHECKS.stream()
                    .filter(flag -> flag.name().equalsIgnoreCase(name))
                    .findFirst();
        }

        /**
         * how many type-check points are on (the console's strictness level).
         */
        public static int level() {
            return enabled().size();
        }

        /**
         * the console's color for the current strictness.
         */
        public static String colorLevel() {
            return switch (level()) {
                case 0 -> "w";
                case 1 -> "k";
                case 2 -> "r";
                case 3 -> "m";
                case 4 -> "y";
                default -> "g";
            };
        }

        public static boolean domRngMatch(final Obj obj, final Type type) {
            // A STREAM IS NEVER READ TO BE CHECKED (2026-12-19): a member looked at is a member taken, so a range check
            // that tested a from()'s stream (a .mtron bag) member by member handed the next instruction nothing: where
            // inst_rng held, [1=><fs:…>].rng?<=rec().*_.count(), a move's tail as it ships, counted 0, as its from()
            // ranged over the generic B{*}, which the #{*} shortcut below misses. Its count is judged here, and where
            // inst_dom holds, its members are checked by the dom of the instruction that takes them
            if (obj instanceof LazyObjs) return obj.c().within(type.c());
            if (TYPE_TID.equals(type.tid().basePath())) {
                if (obj.isType()) return type.acceptsDeclaration(obj.asType());
                if (obj.isObjs()) return obj.c().within(type.c()) &&
                        obj.stream().allMatch(o -> o.isType() && type.acceptsDeclaration(o.asType()));
            }
            if (type.tid().poly().isEmpty()
                    // identity, not a claim: erasure is explicit here
                    && Type.Helper.testByIdentity(Obj.Helper.specificTypeId(obj), Obj.Helper.specificTypeId(type))
                    && obj.c().within(type.c())) return true;
            if (obj.test(type)) return true;
            // A TYPE VALUE INHABITS EACH TYPE ON ITS PATH, as dispatch admits it on the dom axis (Type.pathIncludes): the
            // binder types it by the type it refines (Type.type()), and Obj.test reads a type lhs as a type, predicate for
            // predicate, which no refinement passes, so under the dom check the type /m/theory/monoid_theory failed vid()'s
            // dom magma_theory
            return obj.isType() && type.tid().poly().isEmpty() && obj.c().within(type.c())
                    && obj.asType().pathIncludes(type);
        }
    }
}
