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

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.Scale;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Binder;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Resolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Selector;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import com.google.common.collect.Iterators;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.REPLY_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.TIMEOUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.LazyObjs.lazyObjs;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.Tuple.Triplet;

public interface Inst extends PolyProcess<Inst, Triplet<Poly, Inst.f, Obj>> {

    @Override
    default long count() {
        return this.args().count();
    }

    @Override
    default long cycles() {
        return this.args().cycles();
    }

    @Override
    default Stream<Rel> indexedStream() {
        return this.args().indexedStream();
    }

    @Override
    default <O extends Obj> Stream<O> elements() {
        return (Stream<O>) Helper.arguments(this);
    }

    @Override
    default <O extends Obj> O atDirect(final Obj key) {
        return this.args().atDirect(key);
    }

    @Override
    default Inst at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        if (this.isNoObj()) return this;
        final Poly<?, ?> updated = this.args().at(key, value, operation == REPLACE_VALUE ? REPLACE_VALUE : IMMUTABLE);
        return (Inst) operation.apply(this, Triplet.with(updated, this.f(), this.seed()));
    }


    public record ArgsFunction(Poly<?, ?> args, f f) {
    }

    enum Form {
        initial("maps nothing to objs (dom_c = 0)"), terminal("maps objs to nothing (rng_c = 0)"), fork(
                "splits objs across parallel streams"), join(
                "merges parallel streams of objs into a single stream"), reducer(
                "gathers objs and produces a single output (rng_c = 1)"), gather(
                "gathers objs and emits zero or more objs, as range and dedup do"), scatter("maps an obj to objs (rng_c = {0,})"), catcher(
                "intercepts fail obj for recovery"), filter(
                "conditionally passes or drops an obj (dom_c = 1, rng_c = {0,1})"), mapper(
                "one-to-one obj transformation (dom_c = 1, rng_c = 1 or -1, a signed map)"), flatmapper(
                "one-to-many obj transformation (dom_c = 1, rng_c > 1)"), typer(
                "retypes the obj's type/identity, not its value"), standard(
                "an instruction with no well-defined classification");

        public final String description;

        Form(final String description) {
            this.description = description;
        }

        private static boolean gathers(final cInt domain) {
            return null == domain.max();
        }

        public static Form of(final Inst inst) {
            // A DECLARED FORM WINS OVER THE STRUCTURAL ONE. A typer's subject is the OBJECT'S TYPE/IDENTITY, not its
            // value, and no coefficient structure tells it apart from an ordinary type-changing instruction
            // (as?dom=A&rng=B is structured like any mapper), so it is DECLARED through InstBuilder, never derived.
            final Form declared = InstBuilder.declaredForm(inst.tid());
            if (null != declared) return declared;
            if (inst.isInitial()) return initial;
            if (inst.isTerminal()) return terminal;
            if (inst.isBranching()) return fork;
            // MERGE IS A FLATMAPPER (Marko, 2026-11-18): it unrolls the lst a split built (or any lst) into the objs
            // its
            // indices hold, one obj to many, so a pure merge floats with a run like any flatmapper
            if (inst.isJoining()) return flatmapper;
            if (inst.isReducing()) return reducer;
            if (inst.isGather()) return gather;
            if (inst.isScatter()) return scatter;
            if (inst.isCatch()) return catcher;
            if (inst.isFilter()) return filter;
            if (inst.isMap()) return mapper;
            if (inst.isFlatMap()) return flatmapper;
            return standard;
        }

        /**
         * Whether execution needs the monad rather than just its current obj.
         */
        public static boolean isMonadInspecting(final Inst inst) {
            return inst.tid().hasQ(MONAD_IN) || inst.tid().hasQ(MONAD_OUT);
        }

        /**
         * Project this form onto the stream-ring's function subrings — the article's five sets
         * {@code F_m ∪ F_f ∪ F_fm ∪ F_r ∪ F_b}, the smaller set the rewrite algebra operates on. A form
         * already in the subrings is its own image; the structural near-misses collapse onto their set
         * ({@code scatter} is the linearized one-to-many = {@code flatmapper}; {@code join} is the
         * many-to-many merge = {@code gather}); a form with no subring (the stream endpoints, the {@code fork}
         * split, error recovery, unclassified) is its own image — it lies outside {@code F}.
         *
         * <p>{@code fork} stays its own image: it is the structural fan-out of {@code +} into parallel streams,
         * not a data-transforming flatmap, so a coefficient does not float through it. {@code gather} is the
         * code's name for the barrier near-ring {@code F_b} ({@code X* → Y*}), so {@code join} and
         * {@code gather} share one image — no separate {@code barrier} form is needed. {@code typer} too is its
         * own image and lies outside {@code F}: it retypes the ONE obj, so it is neither a leg of the replicable
         * run nor a cut that drains one — the rewriter must not hoist it across a coefficient change or merge two
         * of them.
         */
        public Form subring() {
            return switch (this) {
                case scatter -> flatmapper;
                case join -> gather;
                default -> this;
            };
        }

        /**
         * Thm 6 — the universal functional commutativity of coefficients holds across this form: the
         * coefficient floats through it ({@code ca = a·c}). The replicable run, {@code F_m ∪ F_f ∪ F_fm}.
         * {@code typer} is excluded: {@code ca.as(B) ≠ a.as(B)·c}, since {@code as} decides what the value IS.
         */
        public boolean isFloatable() {
            return switch (this.subring()) {
                case mapper, filter, flatmapper -> true;
                default -> false;
            };
        }

        /**
         * Thm 17 — the coefficient cannot commute past this form: a reduce/gather drains the stream and
         * anchors the coefficient in place ({@code c1·1a ≠ 1a·c1}). The cut, {@code F_r ∪ F_b}.
         * {@code typer} is excluded: it neither floats nor drains, and two typers never merge.
         */
        public boolean isBlocked() {
            return switch (this.subring()) {
                case reducer, gather -> true;
                default -> false;
            };
        }
    }

    // resolveArgs moved to Helper class for use by InstResolver implementations

    @Override
    Inst clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Triplet<Poly, f, Obj> jvm();

    /// ////////////////////////////////////////////////////////////
    /// ////////////////////////////////////////////////////////////

    @Override
    default Type dom() {
        // if(!this.tid().hasDom())
        //    return T(ALL.maybe());
        final fURI domain = this.tid().dom();
        // return MType.of(domain);
        return T(domain);
    }

    @Override
    default Type rng() {
        final fURI range = this.tid().rng();
        return T(range);
        // return MType.of(range);
    }

    /**
     * The instruction's argument POLY — a positionally ordered {@code lst} or a named {@code rec}.
     * <p>
     * ONE REPRESENTATION FOR "NO ARGUMENTS": an inst minted with a null argument slot reads an EMPTY lst. It reads
     * {@code lst_noobj()} today — a one-element lst holding {@code noobj} — which is not "no arguments" at any call
     * site that asks: {@code isEmpty()} answers false for an instruction that takes none, {@code fullSignature} reads
     * the noobj slot as an unreadable argument and claims nothing, and two instructions that agree on everything
     * compare unequal (a parsed call carries an empty lst, a sugar-minted one carries the noobj wrapper).
     */
    default Poly<?, ?> args() {
        final Poly<?, ?> args = this.jvm().get0();
        return null == args ? lst() : args;
    }

    default Inst args(final Poly<?, ?> args) {
        return this.clone(Triplet.with(args, this.f(), this.seed()), this.tid(), this.vid());
    }

    default Obj arg(final int index) {
        return this.args().isLst() ?
                (this.args().lstValue().size() > index ? this.args().lstValue().get(index) : noobj()) :
                IteratorUtil.index(this.args().elements().iterator(), index, noobj()).orElse(rel(noobj(), noobj()))
                        .second();
    }

    @Override
    default Inst c(final cInt c) {
        return this.tid(this.tid().c(c));
    }

    default Obj arg(final fURI key, final int index) {
        return this.args().isRec() ? this.args().<Rec>as().at(key.toUri()) : this.arg(index);
    }

    default Obj arg(final String key, final int index) {
        return this.arg(fURI.Singleton.f(key), index);
    }

    default Inst.f f() {
        return null == this.jvm() ? null : this.jvm().get1();
    }

    default Inst f(final Inst.f func) {
        return this.clone(Triplet.with(this.args(), func, this.seed()), this.tid(), this.vid());
    }

    default boolean hasf() {
        return null != this.jvm() && null != this.jvm().get1();
    }

    /**
     * Returns true if this instruction's function is a native Java lambda
     * (as opposed to mtron code). Requires {@link #hasf()} to be true.
     */
    default boolean isJavaFunction() {
        return this.hasf() && this.f().isLambda();
    }

    /**
     * Returns true if this instruction's function is a native Java lambda ({@link #isJavaFunction()}), or if one of its
     * arguments is an instruction or a code that contains one, at any depth. A chain-built instruction may carry no
     * function of its own while its argument does (a status is {@code auto_(instLambda(...))}), so
     * {@code isJavaFunction()} implies {@code containsJavaFunction()}, never the reverse. The arguments are read as
     * written ({@link Helper#arguments}), so a pointer argument is asked as the pointer and not evaluated; a keyed
     * argument is listed as its rel, which contains no Java function.
     */
    @Override
    default boolean containsJavaFunction() {
        return this.isJavaFunction() || Helper.arguments(this).anyMatch(
                arg -> arg.isObjInst() ? arg.asInst().containsJavaFunction() :
                        arg.isCode() && arg.asCode().containsJavaFunction());
    }

    /**
     * PURE, DECLARED OR DERIVED ({@link Law#pure}): the result is a function of the lhs and the args alone, and applying
     * the instruction changes nothing else. The instruction itself decides it in four ways:
     * <ul>
     *   <li>it names a contract that declares its laws beside itself ({@code ?decq}): pure exactly when that contract
     *       declares {@code pure}, and a Java body is opaque, so its purity is only ever declared;</li>
     *   <li>it has an mtron body: pure when that body is, because a composition of pure instructions is pure. An
     *       instruction made of instructions is deduced, never declared (Marko, 2026-12-03), so a body that writes is
     *       not pure whatever its ?law= says;</li>
     *   <li>it is bound to a domain its tid states apart from any contract's (a hint, {@code rshift?dom=/m/rec}): pure
     *       when the contract dispatch selects for that domain declares {@code pure} ({@link Law.Helper#declared});</li>
     *   <li>it names no contract (a bare instruction, before resolution), or is bound against {@code #}: pure when every
     *       contract its op declares is, since dispatch may resolve to any of them; an undeclared op fails closed.</li>
     * </ul>
     * Either way every argument must be pure too ({@link Helper#isPure(Obj)}): an instruction that runs code is only as
     * pure as that code, so {@code is(gt(1))} is pure and {@code is(to(x).gt(1))} is not.
     */
    @Override
    default boolean isPure() {
        // A CALL BOUND AGAINST # MAY RUN ANY CONTRACT (2026-12-28): the generic rshift hands a uri on to uri's own, so
        // such a call is asked of every contract, as a bare one is
        final boolean unseen = this.hasDom() && !this.tid().hasQ(LAW)
                && ALL.basePath().equals(Obj.Helper.specificTypeId(this.dom()).basePath());
        final Rec named = unseen ? MRec.noobjRec() : Law.Helper.lawsOf(this.tid());
        final Rec declared = named.isNoObj() && this.hasDom() && !unseen ? Law.Helper.declared(this.tid(), this.dom()) : named;
        final Obj body = this.getMtronFunctionObj();
        // noobj is a call too (the code ring's zero) and has no body of its own, so only a body that is there is read
        final boolean itself = !body.isNoObj() && body.isCall() ? body.<Call>as().isPure() :
                !declared.isNoObj() ? Law.Helper.declares(declared, Law.pure) :
                        Law.Helper.declaresAtEveryContract(this.tid(), Law.pure);
        return itself && this.args().elements().allMatch(Helper::isPure);
    }

    /**
     * Returns the mtron code Obj stored in this instruction's function,
     * or {@code noobj()} if the function is a Java lambda or absent.
     */
    default Obj getMtronFunctionObj() {
        if (!this.hasf() || this.f().isLambda()) return noobj();
        return (Obj) this.f().func;
    }

    /**
     * Returns the class name of the underlying function object.
     * For Java lambdas this is the synthetic lambda class name.
     * Returns null if no function is present.
     */
    default String functionClassName() {
        if (!this.hasf()) return null;
        return this.f().func.getClass().getName();
    }

    default Obj seed() {
        return null == this.jvm() ? noobj() : this.jvm().get2();
    }

    /**
     * Whether this instruction is bound to a body, and with {@code nested}, every instruction in its arguments too.
     * A BLOCKING INSTRUCTION'S ARGUMENTS ARE NOT THIS RESOLUTION'S: it applies them itself, where and when they run (a
     * cut's tail in the machine it is received in, a branch's lanes at their places, a profile's program on each timed run),
     * so it is resolved once it is bound itself, and the console reports no dynamic resolution for them.
     */
    default boolean isResolved(final boolean nested) {
        final boolean resolved = this.hasf();
        if (!nested || !resolved || this.isBlocking()) return resolved;
        // the arguments as written: asking whether a pointer argument is bound evaluates it not (Helper.arguments)
        return Helper.arguments(this).allMatch(c -> c.isResolved(true))
                && (!this.f().appliesArgumentElements() || !this.arg(0).isLst()
                || this.arg(0).lstValue().stream().allMatch(slot -> slot.isResolved(true)));
    }

    default boolean isBlocking() {
        if (this.tid().hasQ(BLOCK)) return true;
        return Helper.BLOCKING_INST.contains(this.tid().basePath());
    }

    /**
     * A SPAN OF ZERO IS id() (Marko, 2026-11-16), AND A ZERO POINT ANNIHILATES WHATEVER THE SPAN (Marko, 2026-11-17):
     * {@code {n}f{c}} is c·fⁿ, so {@code {0}f} is f⁰, the identity, and {@code {0}f{0}} is 0·f⁰, nothing. An instruction
     * is the zero exactly when its point is. {@link Obj#isNoObj()} tests c(), which is span x point, and read
     * {@code {0}f} as noobj, so a {@code {0}f} built after parsing (a lane narrowed to [0,0]) was taken for nothing.
     */
    @Override
    default boolean isNoObj() {
        return this.tid().p().isZero();
    }

    @Override
    default boolean isAuto() {
        if (this.isNoObj()) return false;
        final fURI base = this.tid().basePath();
        return base.equals(AUTO_FROM_INST_TID) || base.equals(AUTO_AT_INST_TID) || base.equals(AUTO_INST_TID);
    }

    /**
     * RUNTIME RESOLUTION GOES THROUGH THE MACHINE (Marko, 2026-11-10): the current machine's resolver, its selector and
     * binder ({@code ~::compiler/process/resolver}), so an instruction resolved at run time meets the strategy its compile did.
     */
    @Override
    default Inst resolve(final Obj lhs) {
        final Resolver resolver = Machine.current().compiler().process().resolver();
        return this.resolve(lhs, resolver.selector(), resolver.binder());
    }

    /**
     * Resolve against an explicit {@link Selector} and {@link Binder}: one step of a resolver's traversal, which hands each
     * instruction its own two sub-stages.
     */
    default Inst resolve(final Obj lhs, final Selector sel, final Binder binder) {
        if (this.hasf()) return this;
        // ?timeout IS RETIRED (Marko, 2026-12-19): a timeout is timeout(code, time)'s, so a call that states one is
        // refused by name, before the selector's catch, where its query would ride onto the contract and time nothing
        if (this.tid().hasQ(TIMEOUT))
            throw MTronException.of("?%s is retired: time the code with timeout(code, time): %s", TIMEOUT, this);
        final GraphittyLogger LOG = Graphitty.log(lhs);

        // Resolution cache: DISABLED
        //
        // Attempted to enable cache only after rewrites complete, but still causes hangs.
        // The issue is complex - rewrites call apply() which triggers resolution, and even
        // with the REWRITE_MODE flag, there are circular dependencies or infinite loops.
        //
        // The parser optimization (500ms -> 3ms) is the main performance win.
        // Execution time (308ms) is acceptable for an interpreted language with rewrites.
        //
        // To re-enable, would need deeper investigation of the rewrite->apply->resolve cycle.
        /*
        final boolean inRewriteMode = REWRITE_MODE.get();
        final boolean allArgsLiteral = this.args().stream().noneMatch(Obj::isObjCall);
        final fURI basePath = this.tid().basePath();
        final boolean isDynamicInst = basePath.equals(FROM_INST_TID)
                || basePath.equals(AUTO_FROM_INST_TID)
                || basePath.toString().contains("rewrite")
                || basePath.equals(AS_INST_TID);
        final boolean canUseCache = !inRewriteMode
                && allArgsLiteral
                && !lhs.tid().isGeneric() && !this.tid().isGeneric()
                && !isDynamicInst
                && !this.hasDom() && !this.hasRng();
        final String cacheKey = canUseCache ? lhs.tid() + "|" + this.tid().basePath() + "|" + this.args() : null;
        if (cacheKey != null) {
            final Inst cached = RESOLUTION_CACHE.get(cacheKey);
            if (cached != null) {
                return cached.c(this.c());
            }
        }
        */

        Inst selected = null;
        try {
            selected = sel.apply(lhs, this, binder);
            if (null == selected) LOG.trace("unable to resolve: %s", this);
        } catch (final Exception e) {
            this.logger().error(e);
        }
        if (null != selected) {
            final Inst resolved = selected;
            LOG.trace("%s => %s is %s resolved", lhs, resolved,
                      CommonUtil.lambda(() -> resolved.isResolved(false) ? "" : "not"));
            // Cache disabled - see comment above
            /*if (cacheKey != null) {
                RESOLUTION_CACHE.putIfAbsent(cacheKey, resolved);
            }*/
            // A PEER'S INSTRUCTION BINDS HERE, AT COMPILE TIME: a from/to whose address names a connected peer that
            // overrides it keeps this resolution's signature and binding, with f() swapped for the peer's body. It
            // binds
            // OUTSIDE THE SELECTOR'S CATCH (Marko, 2026-11-26: "the user should know that their expression fails"): a
            // selector that cannot choose falls back below, but an address no peer answers is a refusal, not a miss, so
            // it leaves resolve() and the caller's code answers it as a fail::T -- caught, it ran the native from,
            // which
            // read nothing here and answered as if nothing were there
            final Inst bound = Network.Helper.atPeer(resolved);
            // the call's own query rides onto the contract, the contract's keys winning — set on a COPY (tid
            // clones), never written into the contract: a definition without a vid is bound as itself
            final Map<String, String> query = new HashMap<>(this.tid().qMap());
            query.putAll(bound.tid().qMap());
            return Helper.grained(this, bound.tid(bound.tid().q(query)), lhs);
        }
        // find all other insts of the same name: a domain coefficient they all share can be hard coded into the
        // compilation (ONE GRAIN, STATED, below)
        // A call's bracket describes its supplied values. This fallback still needs to find the declaration.
        Obj resolved2 = Machine.read(Helper.operationTid(this.tid()));
        // THE CONTRACTS THAT TAKE THEIR LHS WHOLE ARE ITS OWN KIND'S (2026-12-18): plus takes one int at a time and a
        // bag of rels or each rec whole, so its grains mix, and a plus whose argument computes reached the executor
        // unbound for every lhs, an int's and a lst's too (the bag carrier, parked 2026-12-01). Where the grains mix, the
        // contracts that state their form over a dom of any count (InstBuilder.takesWhole) answer an lhs they admit,
        // one alone bound as a lone definition always was, and drop out for any other lhs, one the compiler could not
        // see (#) included: the rest are voted on as they always were (Helper.answering), so an int's plus takes one
        // obj at a time, a bundle's eq binds the generic eq, which no fiber lifts, and a fibered rec's *marko + 3.5,
        // whose 3.5 fills no rec slot, lifts into its real fiber
        if (!resolved2.isObjInst() && null == Helper.grain(resolved2.stream().map(v -> v.tid().dom().c()).distinct().toList()))
            resolved2 = Helper.answering(resolved2, lhs, this);
        // A VALUE THE SELECTOR BINDS NOTHING FOR TAKES THE ONE DEFINITION THAT ADMITS IT (2026-12-27): a call that runs
        // cannot be left for later, and definitions of one cardinality stood in each other's way where a lone one was bound
        // ({'a','b'}.dedup(>>active) failed once rshift had a uri contract beside its generic one): the one definition
        // that admits the value and the call's arguments is bound, as a lone definition always was, and where several do,
        // or none, the call stays unbound. A type is what the compiler meets, and a call it cannot bind is left for the
        // run, as before. A cast is left as it is: the processor completes a cast that has no function by retagging the
        // value (1.as(ab::T) is 1)
        if (!resolved2.isObjInst() && !lhs.isType() && !lhs.isNoObj() && !AS_INST_TID.equals(this.tid().basePath())) {
            final List<Inst> admitting = resolved2.stream().filter(Obj::isObjInst).map(Obj::asInst)
                    .filter(definition -> Helper.admitsIgnoringCoefficient(definition, lhs) && Helper.admitsArgs(definition, this))
                    .toList();
            if (1 == admitting.size())
                resolved2 = admitting.getFirst();
        }
        // re-typed and re-argued below: an unaddressed copy, or the re-typed definition writes itself back
        if (resolved2.isObjInst()) {
            resolved2 = Helper.unaddressed(resolved2.asInst());
            // a declared domain is a contract: this fallback adapts a coefficient or binds an undeclared domain, but
            // it never re-types a declared one to an lhs that domain refuses ("abc".band on an int band)
            if (!Helper.admitsIgnoringCoefficient(resolved2.asInst(), lhs)) return noobj();
        }
        final List<cInt> uniqueDomains = resolved2.stream().map(v -> v.tid().dom().c()).distinct().toList();
        // ONE GRAIN, STATED (2026-12-02): a grain equal to the lhs's coefficient is hard coded as the lhs's type, as it
        // always was, and a call that states no dom now also takes the grain wherever it admits the lhs's coefficient.
        // The traversal types an obj, not its stream (a filter hands on A{?} cut to A), and an unstated dom reads as one obj
        // at a time, so after a filter a fold no overload took folded each obj alone: *<x>.is(true).sum() answered x's
        // members, over nothing nothing, and {'a','bb'}.prod() failed twice. The new rule never replaces a dom the call
        // states (sum?<=int{2} sums pairs), and an lhs of nothing, a nested code compiled before it is fed, takes none
        // A DOM OF ONE OR NONE VOTES ONE OBJ (2026-12-04): {?} is one obj at a time ({@link Helper#oneAtATime}), so
        // overloads that declare {1} and {?} share the grain {1}. Read as two grains, rel's plus?rel<=rel{?} (its zero
        // on the left) left every unbound plus untyped, and an untyped ex::[o=>12].plus(45) lifted into its int fiber.
        // A lone {?} still votes itself: one declared grain is hard coded as declared, a mix has none to take
        final cInt count = lhs.tid().c();
        final cInt grain = Helper.grain(uniqueDomains);
        // AN UNSEEN LHS NEVER RE-TYPES A DECLARED DOMAIN (2026-12-15): # is a type the compiler could not see, and
        // stated as the dom it re-typed one definition's named domain to any obj, so a bundle met at run time took the
        // call as its own (*kai.as(person[mount]::T).feed() ran feed's body on the person, never on its horse). There
        // the definition's own domain is stated, its grain with it (a fold's real{*} still gathers)
        final boolean kept = resolved2.isObjInst() && resolved2.asInst().tid().hasDom()
                && !resolved2.asInst().dom().isGeneric()
                && !ALL.equals(Obj.Helper.specificTypeId(resolved2.asInst().dom()).basePath())
                && ALL.equals(Obj.Helper.specificTypeId(lhs).basePath());
        final Type stated = kept ? resolved2.asInst().dom() : lhs.type();
        // ... and a dom the call states is never replaced: sum?<=int{1,3} over a read pages by three, where a read is #{*}
        // and int sum's grain {*} equals its count
        final Inst domainInst = null == grain || this.hasDom() ? this : grain.equals(count) ? this.dom(stated) :
                !this.hasDom() && !count.isZero() && grain.contains(count) ? this.dom(stated.c(grain).asType()) :
                        this;
        this.logger().trace("performing runtime resolution of %s => %s", lhs, domainInst);
        // A CALL THAT STATES ITS DOMAIN ALONE KEEPS THE DEFINITION'S RANGE (2026-12-17): its tid replaces the
        // definition's, so sum?<=int{2}, pages of two ints, lost int sum's int and answered #{*}, and the call after it
        // resolved blind: a pager right after it took its definition's int{*} for its own stated {2}. A range the
        // definition leaves open (a generic, a lst of one) stays the call's
        // A computed operand can leave the call without a bracket. Keep the selected
        // declaration's slots when applying the call's domain and range hints.
        final fURI written = resolved2.isObjInst() && !domainInst.tid().hasArgs() && resolved2.tid().hasArgs()
                ? domainInst.tid().poly(resolved2.tid().poly()) : domainInst.tid();
        final fURI range = resolved2.isObjInst() && resolved2.asInst().tid().hasRng() ? resolved2.asInst().tid().rng() : null;
        resolved2 = !domainInst.hasDomOrRng() ? resolved2
                : !written.hasRng() && null != range && !range.isGeneric() && !range.hasPoly() ? resolved2.tid(written.rng(range))
                : resolved2.tid(written);
        // the call's own query rides onto the definition read here, the definition's keys winning — set on a COPY
        // (tid clones): unaddressed() hands back a vid-less definition AS ITSELF, so writing the query into it in
        // place (selfTID) left one call's ?hop on the stored sum, and every later sum resolved to that budget
        final Map<String, String> query = new HashMap<>(this.tid().qMap());
        query.putAll(resolved2.tid().qMap());
        resolved2 = resolved2.tid(resolved2.tid().q(query));
        if (resolved2.isNoObj()) {
            LOG.trace("%s could not be resolved in any space", domainInst);
            return noobj();
        } else if (!resolved2.isObjInst()) {
            LOG.trace("unable to resolve %s to a single inst in %s", domainInst, resolved2);
            final Poly args = Helper.resolveArgs(domainInst, domainInst, lhs);
            return null == args ? domainInst : domainInst.args(args);
        } else {
            LOG.debug("resolved %s from global router", resolved2);
            // the closest match relaxes kind and type, but nothing fills a slot that takes something: the selector's
            // binder refuses a zero operand, and attaching it here would hand the definition the zero's payload
            if (!Helper.argsFillSlots(resolved2.asInst(), domainInst)) return noobj();
            // A NAMED ARG WRAPPER STILL TAKES AN ORDERED CALL: when the definition declares its parameters by name
            // ({@code (amt=>?real::T)}) and the caller provides no keys ({@code f(5.6)}), the parameters are bound in
            // declaration order — {@code [amt=>5.6]} — the same binding the selector's binder performs. Attaching
            // the caller's list verbatim would leave the definition's own parameter names unbound, so a body that
            // reads one by name ({@code *amt}) would find nothing.
            final Poly bound =
                    resolved2.asInst().args().isRec() ? Helper.resolveArgs(domainInst, resolved2.asInst(), lhs) :
                            domainInst.args();
            if (null == bound) return noobj();
            final Poly callArgs = Helper.contract(resolved2.asInst(), bound, lhs);
            // the call's span and point ride on as written: c(count) would fold a span into the point
            final Inst argued = resolved2.<Inst>as().args(callArgs);
            final Inst resolve2 = argued.tid(argued.tid().s(domainInst.tid().s()).p(domainInst.tid().p()));
            return Helper.grained(this, resolve2.hasRng() ? resolve2 : resolve2.rng(T(ALL_STAR)), lhs);
        }
    }

    @Override
    default boolean test(final Obj other) {
        // AN INST TESTS A CODE AS THE INSTRUCTION THE CODE IS, and fails when the code is not one
        if (other.isCode()) {
            final Call inst = other.asCode().tryToInst();
            return inst.isObjInst() && this.test(inst);
        }
        if (!other.isInst()) return Obj.Helper.testObjs(this, other);
        else {
            if (!this.tid().basePath().test(other.tid().basePath())) return false;
            if (!this.tid().dom().isGeneric() && !other.tid().dom().isGeneric()) {
                if (!this.dom().test(other.dom())) return false;
            }
            if (!this.tid().rng().isGeneric() && !other.rng().dom().isGeneric()) {
                if (!this.rng().test(other.rng())) return false;
            }
            final Inst otherInst = other.asInst();
            if (this.args().isLst() && otherInst.args().isLst() &&
                    otherInst.args().lstValue().stream().anyMatch(arg -> !arg.tid().s().isOne())) {
                // AN ARG'S SPAN IS A RUN OF ARGS (Marko 11-08: plus({2}str::T) is plus(str::T,str::T)), laid over the
                // args as a lst type's entries are, but closed: an instruction's arity is its own, so every arg is
                // claimed
                if (!Type.Helper.runs(this.args().lstValue(), otherInst.args().lstValue())
                        .contains(this.args().lstValue().size())) return false;
            } else {
                final int maxArgs = (int) Math.max(this.args().count(), otherInst.args().count());
                for (int i = 0; i < maxArgs; i++) {
                    final Obj aArg = this.arg(i);
                    final Obj bArg = otherInst.arg(i);
                    if (!aArg.test(bArg)) return false;
                }
            }
            if (this.hasf() && otherInst.hasf()) return Objects.equals(this.f(), otherInst.f());
            return true;
        }
    }

    @Override
    default Obj apply(final Obj lhs) {
        // [Compiler] resolution + [Processor] computeArgs + f().apply + runtime check/coefficient
        // all live on the machine now (Processor.Helper); the type layer's apply is a handoff. A SPANNED instruction
        // is the sum of its runs (Helper.runs), and each step of a run is that handoff. FIRST, THE INSTRUCTION
        // CONSTRUCTS THE LITERALS IT TAKES (Helper.construct), and a literal its type refuses is this instruction's
        // fail, which a catch() after it takes
        return Helper.apply(lhs, this, false);
    }

    default boolean isCatch() {
        return this.tid().basePath().equals(CATCH_INST_TID);
    }

    default boolean isGather() {
        // A CONTRACT THAT TAKES EACH OBJ WHOLE IS NO GATHER (Marko, 2026-12-18): rec's sum states a mapper over a dom of
        // any count, as a rec is one rec and its coefficient its monomials' (InstBuilder.takesEachWhole)
        // A finite domain normally pages. A once instruction consumes just the first page.
        final cInt domain = this.dom().c();
        if (Form.gathers(domain)) return !InstBuilder.takesEachWhole(this.tid());
        return !domain.isZero() && Law.Helper.firesOnce(this);
    }

    default boolean isBatching() {
        final Long max = this.dom().c().max();
        return this.isGather() || (null != max && max > 1);
    }

    default boolean isScatter() {
        return this.dom().c().isOne() && this.rng().c().max() == null; // one → {0,}
    }

    default boolean isInitial() {
        return this.dom().c().isZero(); // || this.dom().typeId().coefficientValue().isQuestion();
    }

    default boolean isFilter() {
        return this.rng().c().lte(this.dom().c()) && this.rng().c().isMaybe() &&
                this.dom().typeId().basePath().equals(this.rng().tid().basePath());
    }

    default boolean isMap() {
        // A SIGNED MAP IS A MAP (Marko, 2026-12-04: neg is {-1}<={1}): one copy in, one copy out, its sign flipped, so
        // a coefficient floats past it times -1 (Thm 6) as it floats past {1}<={1}
        return this.dom().c().isOne() && (this.rng().c().isOne() || cInt.ANTIONE().equals(this.rng().c()));
    }

    default boolean isFlatMap() {
        return this.dom().c().isOne() && this.rng().c().gt(this.rng().c().one());
    }

    default boolean isTerminal() {
        return this.rng().c().isZero();
    }

    default boolean isReducing() {
        return this.isGather() && this.rng().c().isOne();
    }

    default boolean isBranching() {
        return this.tid().basePath().equals(SPLIT_INST_TID);
    }

    default boolean isJoining() {
        return this.tid().basePath().equals(MERGE_INST_TID);
    }

    /**
     * The instruction's {@link Form} — the declared facet when the operation declared one (a {@code typer}),
     * otherwise the form its n-tid coefficient structure derives.
     */
    default Form form() {
        return Form.of(this);
    }

    @Override
    default Inst tid(final fURI tid) {
        return this.clone(this.jvm(), tid /*tid.rng(this.tid().rng().c(c -> c.mult(tid.c())))*/, this.vid());
    }

    final class Helper {

        /**
         * AN INSTRUCTION'S ARGUMENTS AS WRITTEN, NONE OF THEM EVALUATED (2026-12-29): a pointer argument is listed as the
         * pointer, never as the obj at its address, as one in a rec or a lst is written. {@link Lst#elements()} evaluates
         * every pointer in the lst, runs a code that starts with one and runs an initial instruction, which a writer, a
         * lane step's statement, an equation or a profile listing a program's arguments must not do; applying the
         * instruction computes its arguments, and that is where they run. Only a lst evaluates what it lists: a keyed
         * argument is listed as its rel, whose ends are read with {@link Rel#firstDirect()} and {@link Rel#secondDirect()}.
         *
         * @param inst the instruction read
         * @return its arguments in order
         */
        public static Stream<Obj> arguments(final Inst inst) {
            return inst.args().isLst() ? argumentElements(inst.args()).stream() : inst.args().<Obj>elements();
        }

        /**
         * AN INSTRUCTION CONSTRUCTS THE LITERALS IT TAKES, RIGHT BEFORE IT APPLIES (Marko, 2026-12-26). A program read
         * builds a value literal with a type other than a base type, or a {@code @vid}, unconstructed, its tid marked
         * {@code ?proto} (Tokens.PROTO). Every literal so marked in this instruction's arguments, an argument or one in
         * a rec, lst, rel or bag argument at any depth, is constructed ({@link Obj.Helper#constructInside(Obj)}), once,
         * however many objs the instruction is applied to: {@code {1,2,3}..memspace::[pattern=>a/#]@x} mounts one
         * space. A literal that construction returns as itself is constructed in place, so everything that refers to it
         * sees it constructed (a program compiled again among them). Any other obj construction returns replaces the
         * literal in this instruction's arguments: another instruction with the literal as an argument constructs its
         * own. A block ({@code |}) constructs its argument as every instruction does, and returns it unapplied. A code
         * in an argument is not looked into: its instructions construct their own arguments when they apply. The
         * arguments are replaced under the instruction's lock, so two threads applying it at once construct each
         * literal once, and the second finds what the first constructed. Once its arguments are constructed, an
         * instruction records it ({@link MInst#constructed()}), under its lock, and its later applies do not search
         * them again. A refusal records nothing, so each apply refuses as the first did.
         */
        public static void construct(final Inst inst) {
            final MInst flagged = inst instanceof MInst minst ? minst : null;
            if (null != flagged ? flagged.constructed() : Obj.Helper.isConstructed(inst.args()))
                return;
            synchronized (inst) {
                if (null != flagged && flagged.constructed())
                    return;
                final Poly<?, ?> args = inst.args();
                final Obj constructed = Obj.Helper.constructInside(args);
                if (constructed != args)
                    inst.self(Triplet.with(constructed, inst.f(), inst.seed()), inst.tid(), inst.vid());
                if (null != flagged)
                    flagged.constructed(true);
            }
        }

        /**
         * The elements as stored, before the container's coefficient or auto resolution is applied.
         */
        public static List<Obj> argumentElements(final Obj argument) {
            if (argument.isLst()) return argument.lstValue();
            if (argument.isRel()) {
                final var ends = argument.relValue();
                return List.of(ends.get0(), ends.get1());
            }
            return List.of();
        }

        /**
         * THE GRAIN THE CODES AN INSTRUCTION APPLIES ADMIT (Marko, 2026-12-27): the meet of their domains, so a call
         * holds as much of the lhs as every code admits. A code's domain is its head's: the rest of it is fed at its
         * own level, as {@code plus(1)} drains into {@code count()} in {@code plus(1).count()}, and a code runs
         * against its holder's obj, which at a gather is the stream. A head reads as the processor feeds it, the dom
         * coefficient of a contract that batches ({@link Inst#isBatching}) and one obj at a time otherwise, so a
         * contract that takes each obj whole (rec's plus) takes one. Codes are unresolved when their holder is bound,
         * so a head that states no domain is read off the contract dispatch selects for an obj of the carrier
         * ({@link Typer.Helper#deduceTypeInst}), and a head no contract admits, an empty code and a value (it runs as
         * the map that emits it) take one obj at a time, as an unstated domain does. A seeded code takes none of the
         * lhs. The meet runs from the greatest of the minimums to the least of the maximums, an unbounded bound
         * constraining nothing: {@code {1,2,3,4,5}.{sum(),count()}} folds the stream once, {@code {15,5}}, and
         * {@code {1,2,3}.{sum(),plus(1)}} stays one obj at a time.
         *
         * @param codes   the codes an instruction applies to its obj
         * @param carrier the type of one obj flowing into the instruction
         * @return the meet, or null when no code takes the lhs
         * @throws MTronException when no point coefficient lies in every code's domain, {@code {2}} beside {@code {3}}
         */
        public static cInt grainOf(final List<Obj> codes, final Type carrier) {
            final List<cInt> domains = codes.stream()
                    .filter(code -> !code.isCall() || code.asCall().insts().isEmpty()
                            || !START_INST_TID.equals(code.asCall().insts().getFirst().tid().basePath()))
                    .map(code -> !code.isCall() || code.asCall().insts().isEmpty() ? cInt.MAYBE()
                            : headGrain(code.asCall().insts().getFirst(), carrier))
                    .toList();
            if (domains.isEmpty())
                return null;
            final Long min = domains.stream().map(cInt::min).filter(Objects::nonNull).max(Long::compare).orElse(null);
            final Long max = domains.stream().map(cInt::max).filter(Objects::nonNull).min(Long::compare).orElse(null);
            if (null != min && null != max && min > max)
                throw MTronException.of("no point coefficient satisfies the requirements of all branches: %d > %d", min, max);
            return cInt.of(min, max);
        }

        /**
         * Whether codes applied together take one obj at a time ({@link #grainOf}): true when none takes the lhs, false
         * when no point coefficient serves them all.
         */
        public static boolean takesOneObj(final List<Obj> codes, final Type carrier) {
            try {
                final cInt grain = grainOf(codes, carrier);
                return null == grain || (null != grain.max() && grain.max() <= 1L);
            } catch (final MTronException e) {
                return false;
            }
        }

        private static cInt headGrain(final Inst head, final Type carrier) {
            final Inst contract = head.tid().hasDom() ? head : Typer.Helper.deduceTypeInst(carrier, head);
            if (null == contract)
                return cInt.MAYBE();
            // A HEAD THAT APPLIES CODES OF ITS OWN takes the grain they admit, as it is bound to: a branch in a
            // repeat's code gathers when its members do
            if (!head.tid().hasDom() && contract.hasf() && null != contract.f().appliedCodes()) {
                final List<Obj> codes = contract.f().appliedCodes().apply(head);
                final cInt grain = codes.isEmpty() ? null : grainOf(codes, carrier);
                if (null != grain && (null == grain.max() || grain.max() > 1L))
                    return grain;
            }
            return contract.isBatching() ? contract.tid().dom().c() : cInt.MAYBE();
        }

        /**
         * A CALL OF AN INSTRUCTION THAT APPLIES CODES TO ITS OBJ TAKES THE GRAIN THEY ADMIT ({@link #grainOf}) when it
         * states no domain, the codes its definition declares ({@link InstBuilder#appliedCodes}): a branch applies its
         * members, a repeat its code, a template its slots. Applied to what the call resolved to, selected or found,
         * outside the selector's catch, so a refusal reaches the caller. A grain of one obj at a time keeps the
         * definition's domain. A range the definition's template states is computed first ({@link #ranged}).
         */
        static Inst grained(final Inst call, final Inst bound, final Obj lhs) {
            final Inst resolved = ranged(bound, lhs);
            if (!call.hasDom() && resolved.hasf() && TAKE_INST_TID.equals(resolved.tid().basePath())) {
                final Long limit = Obj.ObjType.takeLimit(resolved);
                if (null != limit && limit > 0)
                    return resolved.dom(resolved.dom().c(cInt.of(0L, limit)).asType());
            }
            if (call.hasDom() || !resolved.hasf() || null == resolved.f().appliedCodes())
                return resolved;
            final List<Obj> codes = resolved.f().appliedCodes().apply(resolved);
            if (codes.isEmpty())
                return resolved;
            final cInt grain = grainOf(codes, T(lhs.type().typeId().one()));
            return null == grain || (null != grain.max() && grain.max() <= 1L) ? resolved
                    : resolved.dom(resolved.dom().c(grain).asType());
        }


        public static final Set<fURI> BLOCKING_INST =
                new HashSet<>(List.of(BLOCK_INST_TID,
                                      // these store thunks (callables) as args and apply them lazily in their
                                      // function — they must be blocking so applyArgs does NOT eagerly apply them:
                                      //   auto/auto_from/auto_at:  inst.arg(0).apply(lhs)  (lazy payload)
                                      //   map:                     inst.arg(0).apply(lhs)  (x.map(f) = f(x))
                                      //   select:                  rec arg whose VALUES are per-element projections
                                      AUTO_INST_TID, CUT_INST_TID, REPLY_INST_TID,
                                      // the anchor stores the SHIPPED PROGRAM as arg(0) and evaluates it in its function: applying
                                      // it here would evaluate the payload before the anchor could wrap its answer (and a second
                                      // time after), which is the double apply the mtron frame handler documents
                                      AUTO_FROM_INST_TID, AUTO_AT_INST_TID,
                                      // a profile's minted instruction carries the program it times as its argument and runs it itself, at
                                      // home (profileTable): applied here, the program ran once more, untimed and unscoped, and a machine
                                      // change in it left the caller in another machine
                                      PROFILE_ANALYSIS_TID, PROFILE_COLLATE_TID,
                                      // higher order instructions are intended to have code that operates on lhs structures.
                                      // thus, their args should not pre-process the structure (their args should operate in the inst body)
                                      MAP_INST_TID, FILTER_INST_TID, ORDER_INST_TID, KMERGE_INST_TID, ISA_INST_TID, MAPP_INST_TID,
                                      // args are projections and should operate in the inst body.
                                      SUP_INST_TID, INF_INST_TID, SELECT_INST_TID, FORK_INST_TID, UPDATE_INST_TID, GROUP_INST_TID,
                                      ////////////////
                                      AS_INST_TID, WITHIN_INST_TID, SORTA_INST_TID, REPEAT_INST_TID, TIMEOUT_INST_TID, BRANCH_INST_TID, CHOOSE_INST_TID,
                                      // a partition applies its function to each member and runs its lanes itself
                                      PARTITION_INST_TID, ELSE_INST_TID, CATCH_INST_TID));

        /**
         * Two chain elements are the same operation, whatever their operands — the guard for a law that
         * relates an operation to itself (poset comparison composition).
         */
        public static boolean sameOp(final Inst a, final Inst b) {
            return a.tid().basePath().equals(b.tid().basePath());
        }

        /**
         * Two chain elements are the same operation AND the same operands, as {s}inst{p} instructions (Marko,
         * 2026-11-10): the span s is part of the function, so {@code {?}plus(1)} is not {@code plus(1)}. The point p is
         * not: it is the multiplicity the like-term law sums, so {@code plus{4}(2)} and {@code plus(2)} are like terms.
         */
        public static boolean same(final Inst a, final Inst b) {
            return sameOp(a, b) && a.tid().s().equals(b.tid().s()) && a.args().equals(b.args());
        }

        private Helper() {
            // do nothing
        }

        public static Inst idInst(final fURI vid) {
            return MInst.instC(ID_INST_TID, lst(), lhs -> lhs).selfVID(vid).as();
        }

        /** An operation name selects all its signatures. An explicit bracket selects a contract. */
        public static boolean matchesSignature(final fURI signature, final fURI pattern) {
            return (pattern.hasPoly() ? signature : signature.polyLess()).test(pattern);
        }

        /** The operation retains its domain and range when its argument bracket is erased. */
        public static fURI operationTid(final fURI tid) {
            return null == tid || !tid.hasArgs() ? tid : tid.polyLess();
        }

        /**
         * THE CONVERSE A STEP DECLARES, the operation its backward run takes ({@link #runs}), as its ?decq claim names it
         * for the contract a lhs dispatches to; null when it declares none.
         * <p>
         * A GENERIC DECLARATION LIVES AT THE BASE PATH: a contract resolved from an A-typed inst (is, filter) carries
         * concrete types in its tid, while its claim was published at the bare operation (is?decq) — fall back there so a
         * converse declared once for every specialization is found. A backward run's lhs is in the step's range, not its
         * domain (outE's is an edge, its domain a vertex), so a step no contract takes the lhs of is read by its own
         * operation.
         */
        public static fURI converse(final Inst contract, final Inst step) {
            final fURI opTid = operationTid((contract.isNoObj() ? step : contract).tid());
            Obj claim = null == opTid ? noobj() : Machine.read(PendingWrites.decq(opTid));
            if (claim.isNoObj() && null != opTid) {
                // THE DECLARATION THE CONTRACT WAS RESOLVED FROM: an inst read at the resolved address now binds the
                // declaration's generic types (Typer.Helper.admitted), and its own operation address is where the claim
                // was published — the base path is the last resort for a bare declaration
                final Obj declared = Machine.read(opTid);
                final fURI declOp = declared.isObjInst() ? operationTid(declared.asInst().tid()) : opTid.basePath();
                claim = Machine.read(PendingWrites.decq(declOp));
                if (claim.isNoObj()) claim = Machine.read(PendingWrites.decq(opTid.basePath()));
            }
            return claim.isRec() ? TheoryHelper.roleAddress(claim.asRec(), CONVERSE) : null;
        }

        /**
         * A SPAN IS A RUN, COMPUTED, NEVER WRITTEN INTO THE CODE (Marko, 2026-11-10), AND WALKED ONCE (Marko,
         * 2026-11-15): {@code {m,n}inst} is the sum of the runs of lengths m to n of the inst without its span, each
         * run one step past the last, so a step runs once however many runs share it and {@code {1,1000}f} costs a
         * thousand steps. The zero-step run is the lhs, {@code {2,3}plus(1)} at 1 is {@code {3,4}}, and an exact span is
         * the same traversal with one run kept. The code keeps the span, so a code pattern still reads {@code {?}neg()} as a
         * run of none or one.
         * <p>
         * A POINT IS PARALLEL, A SPAN SERIAL (Marko, 2026-11-17): {@code {n}a{c}} is c lanes of the n-step run, c·aⁿ,
         * never (ca)ⁿ. {@code 5.{2}plus{3}(1)} is {@code 5.branch({2}plus(1),{2}plus(1),{2}plus(1))}, so {@code {3}7}: the
         * traversal steps without the point, and each kept run takes it once, the zero-step run too ({@code 5.{0}plus{3}(1)} is
         * {@code {3}5}, {@code 5.{0,1}plus{3}(1)} is {@code {{3}5,{3}6}}). It is the point as map carries it, floated to
         * the end of the run ({@code map{3}(plus(1).plus(1))}). Only a run of a sum compounds, its every step a branch:
         * {@code 1.{2}branch(plus(0),plus(0))} is {@code {4}1}.
         * <p>
         * A NEGATIVE SPAN RUNS BACKWARD (Marko, 2026-11-13): a run of -k steps is k steps of the instruction's CONVERSE,
         * the relation it states reversed: its dom and rng flipped, the same arguments ({@code plus(2)} backward is
         * {@code minus(2)}, {@code out()} is {@code in()}), as its ?decq claim names it for the contract the lhs
         * dispatches to. An instruction that declares none has no backward run to compute, so that part of the span
         * stays as code on its lhs, {@code start(x).{m,-1}inst}: in limbo.
         */
        public static Obj runs(final Obj lhs, final Inst inst, final boolean streams) {
            final cInt span = inst.tid().s();
            final cInt point = inst.tid().p();
            if (point.isZero()) return noobj();
            final Inst step = inst.tid(inst.tid().s(null).cLess());
            Obj limbo = noobj();
            Obj lanes = noobj();
            final Obj sample = lhs.stream().findFirst().orElse(null);
            if (span.min() < 0 && null != sample) {
                final long nearest = null == span.max() ? 1L : Math.max(1L, -span.max());
                final fURI converse = converse(step.hasf() ? step : Selector.Helper.resolve(sample, step), step);
                // the limbo is BLOCKED: run, it answers itself, so a stream that iterated it would never end
                // (Code.iterator). Its instruction is built as the parser builds one (instB): a retyping clone reads
                // its new tid from memory, and a tid with a negative span is no address that read can take. It keeps
                // the instruction whole, its point too, so the limbo takes the point when it runs, and only then
                if (null == converse) limbo = objs(lhs.stream().map(o -> (Obj) MCode.of(
                        List.of(instB(START_INST_TID, lst(o)),
                                instB(inst.tid().s(cInt.of(span.min(), -nearest)), inst.args())), CODE_TID.addQ(BLOCK),
                        null)));
                else
                    // the converse is declared as its contract (minus?int<=int(int)), and called as any call is
                    // keyed: that operation, with the call's own arguments
                    lanes = traversal(lhs, instB(Helper.operationTid(converse), step.args()), nearest, -span.min(), lanes, false);
            }
            if (null == span.max() || 0L <= span.max())
                lanes = traversal(lhs, step, Math.max(0L, span.min()), span.max(), lanes, streams);
            // each kept run takes the point once, as the processor puts an inst's point on its answer, and an open
            // span's runs stay the stream they are (traversal), read as far as they are taken
            if (lanes instanceof final LazyObjs stream)
                return lazyObjs(Iterators.concat(limbo.stream().iterator(),
                        (point.isOne() ? stream : stream.map(copies(point))).iterator()));
            return objs(Stream.concat(limbo.stream(), pointed(lanes, point).stream()));
        }

        /**
         * AN INSTRUCTION'S POINT ON ITS ANSWER: copies of each obj it answered, as the processor puts an inst's point on
         * its answer (Processor.Helper.apply). The span of a mono value, curled on its tid, stays its span, so such a
         * value takes the point on its own point. A point of one is the answer as it is.
         */
        public static Obj pointed(final Obj answer, final cInt point) {
            return point.isOne() ? answer : objs(answer.stream().map(copies(point)));
        }

        /**
         * the copies of one obj a point makes ({@link #pointed})
         */
        private static UnaryOperator<Obj> copies(final cInt point) {
            return o -> o.tid().s().isOne() || !o.isMono() ? o.c(c -> c.mult(point)) : o.p(o.tid().p().mult(point));
        }

        /**
         * The runs of lengths {@code from..to} of one step ({@code to} null: open), traversed from the lhs: each run one
         * step past the last, kept from {@code from} on, and appended after what came {@code before} in a FRESH stream.
         * An Objs appends in place, and the zero-step run is the lhs itself, a barrier's bag the next step reads:
         * appended into, {1,2,3}.{0,2}sum() was {1,2,3,6,12}.
         * <p>
         * A RUN THAT LEAVES THE STEP'S DOMAIN HALTS (Marko, 2026-11-15), as out() halts on noobj where a tree's links
         * run out. noobj steps on only into a step whose dom admits {0} (count() counts it, start(x) starts from it),
         * and halts there too when the step answers nothing again. A FAIL IS NO LINK TO FOLLOW: stepped again it answers
         * itself, never noobj, so it ends the traversal and APIs once, even short of the first kept run. A cycle in the
         * data loops, as the expression says.
         * <p>
         * AN OPEN SPAN STOPS WHEN NOTHING CHANGES (Marko, 2026-12-14): a span with no last run ({@code {*}},
         * {@code {n,}}) over a step that answers an obj unchanged would add that obj forever, so the obj, at its fixpoint,
         * leaves the traversal once its run is kept, and the traversal halts when no obj is left. Its endless tail is the
         * obj one or more times, {@code {+}} (Marko, 2026-12-28; {@link #endless}): {@code 5.{*}is(gt(0))} is
         * {@code {+}5}, {@code {1,2,3}.{*}sum()} is {@code {1,2,3,{+}6}}, and {@code (1=>plus(2)).{*}>|} is the trace
         * {@code {1=>plus(2),{+}3}}, the mono's cascade being the mono. A bounded span keeps every run
         * ({@code 5.{0,3}is(gt(0))} is {@code {4}5}), and a cycle longer than one still loops.
         * <p>
         * AN OPEN SPAN A TAKE() READS HANDS ITS RUNS ON AS IT MAKES THEM (Marko, 2026-12-29: "the consumer already knows
         * when to stop. The producer needs to become lazy enough to listen."): asked ({@link #apply}), it returns the
         * stream of its runs ({@link LazyObjs}), each made as it is read, so the take, which fires once
         * ({@link Law#once}), takes its prefix and cuts the traversal off: {@code 0.{*}plus(1).take(5)} is
         * {@code {0,1,2,3,4}}. Unasked, a span is spent at once, its runs bulked run by run, as they always were.
         */
        private static Obj traversal(final Obj lhs, final Inst step, final long from, final Long to, final Obj before,
                                     final boolean streams) {
            final Runs runs = new Runs(lhs, step, from, to);
            return null == to && streams ? lazyObjs(Iterators.concat(before.iterator(), runs)) : runs.drain(before);
        }

        /**
         * AN INSTRUCTION APPLIED ({@link Inst#apply}): the literals it takes constructed, a literal its type refuses being
         * its fail, then the processor's handoff, or the runs of a span. ASKED ({@code streams}), an open span returns its
         * runs as a stream ({@link #traversal}): a processor's monad asks when the span's step is pure and the step after
         * it is a take(n) whose read the swarm cuts (StatefulMonad.apply), as the swarm asks the from() it runs for a
         * stream (Space.Helper#streamed). The ask is the span's alone: what it constructs and what its runs step are
         * applied as any step is, spent at once.
         */
        public static Obj apply(final Obj lhs, final Inst inst, final boolean streams) {
            try {
                construct(inst);
            } catch (final MTronException refusal) {
                return MFail.transientFail(refusal);
            }
            final cInt span = inst.tid().s();
            return span.isOne() || null == span.min() ? Processor.Helper.apply(lhs, inst) : runs(lhs, inst, streams);
        }

        /**
         * A SPAN'S RUNS, ONE AT A TIME ({@link #traversal}): what a run keeps is ready before the next run is stepped, so
         * a reader that has enough stops the traversal there, and a drain takes every run.
         */
        private static final class Runs implements Iterator<Obj> {
            private final Inst step;
            private final long from;
            private final Long to;
            private final Deque<Obj> ready = new ArrayDeque<>();
            private Obj current;
            private Obj interrupted;
            private long k;
            private boolean done;

            private Runs(final Obj lhs, final Inst step, final long from, final Long to) {
                this.current = lhs;
                this.step = step;
                this.from = from;
                this.to = to;
            }

            @Override
            public boolean hasNext() {
                while (this.ready.isEmpty() && !this.done)
                    this.run();
                return !this.ready.isEmpty();
            }

            @Override
            public Obj next() {
                if (!this.hasNext()) throw new NoSuchElementException();
                return this.ready.poll();
            }

            /**
             * every run at once, after what came before, in a FRESH stream bulked run by run: a cycle's runs stay a few
             * objs ({@code 1.{*}neg()} spins in constant memory until its interrupt, which is returned alone)
             */
            private Obj drain(final Obj before) {
                Obj result = before;
                while (!this.done) {
                    this.run();
                    result = objs(Stream.concat(result.stream(), this.ready.stream()));
                    this.ready.clear();
                }
                return null == this.interrupted ? result : this.interrupted;
            }

            /**
             * run k: what it keeps is ready, and the next run is stepped from it, or the traversal is done
             */
            private void run() {
                // A TRAVERSAL IS INTERRUPTIBLE (2026-11-16): a run that never leaves the step's domain runs on inside one
                // monad's apply, where the swarm's STOP check never comes round, so the traversal asks once a run whether
                // its thread was interrupted (a machine's stop() interrupts it, as a console ctrl-c does). The flag
                // stays set for the callers above it
                if (Thread.currentThread().isInterrupted()) {
                    this.interrupted = fail("span traversal interrupted at run %s of %s", this.k, this.step);
                    this.ready.add(this.interrupted);
                    this.done = true;
                    return;
                }
                final boolean kept = this.k >= this.from;
                this.current.stream().filter(o -> kept || o.isUncaughtFail()).forEach(this.ready::add);
                if ((null != this.to && this.k == this.to) || this.current.stream().anyMatch(Obj::isUncaughtFail)) {
                    this.done = true;
                    return;
                }
                this.k++;
                if (this.current.isNoObj()) {
                    // a step left to run time is resolved against nothing, to say whether it takes it
                    final Inst taker = this.step.hasDom() ? this.step : Selector.Helper.resolve(this.current, this.step);
                    this.current = taker.hasDom() && taker.dom().c().isZeroable() ? taker.apply(this.current) : noobj();
                    this.done = this.current.isNoObj();
                    return;
                }
                // HOW MUCH OF A RUN A STEP TAKES IS ITS DOM'S COEFFICIENT (Marko, 2026-11-15), as the swarm feeds it:
                // inst?A<=A{*}() takes the run whole ({1,2,3}.{0,1}sum() is {1,2,3,6}), as does a dom of more than one,
                // and plus?int<=int() takes one obj at a time, so a flatmap's stream feeds the next step obj by obj
                final cInt takes = this.step.dom().c();
                // AN OPEN SPAN STOPS WHEN NOTHING CHANGES (Marko, 2026-12-14): with no last run to reach, an obj a step
                // answers unchanged is at its fixpoint, so once its run is kept it leaves the traversal, and a step that
                // takes the run whole halts when the run comes back unchanged
                final boolean settles = null == this.to && kept;
                if (null == takes.max() || 1L < takes.max()) {
                    final Obj next = admitted(this.current, this.step);
                    if (settles && unchanged(next, this.current)) {
                        endless(this.current).stream().forEach(this.ready::add);
                        this.done = true;
                    } else
                        this.current = next;
                } else {
                    final List<Obj> fixed = new ArrayList<>();
                    this.current = this.current.stream().map(o -> {
                        final Obj next = admitted(o, this.step);
                        if (!settles || !unchanged(next, o)) return next;
                        fixed.add(o);
                        return noobj();
                    }).reduce(noobj(), Obj::append);
                    if (!fixed.isEmpty()) endless(objs(fixed.stream())).stream().forEach(this.ready::add);
                }
            }
        }

        /**
         * THE ENDLESS TAIL OF AN OPEN SPAN (Marko, 2026-12-28): an obj at its fixpoint repeats without end, so its copies
         * from the run it settled in on are one or more, {+}. The run kept it once, and {*} more copies of it, put on it as
         * an instruction's point is ({@link #pointed}), add up with that copy to {+}.
         */
        private static Obj endless(final Obj fixed) {
            return pointed(fixed, cInt.MAYBESOME());
        }

        /**
         * Whether a step returned its run unchanged. The zero-step run of a step that takes it whole is the barrier's
         * bag, and the step returns a value, so equality is asked both ways: a bag's reads a bag of one as its member, a
         * value's does not. Asked one way, 1.{*}sum() settled a run later than 1.{*}id() and was {2,}1.
         */
        private static boolean unchanged(final Obj next, final Obj current) {
            return next.equals(current) || current.equals(next);
        }

        /**
         * One step on what a run holds. A step that takes one obj at a time takes each copy of a bulked one alone
         * ({@code {3}35} is three 35s, as invoke compresses it), so its dom is asked of one copy and it resolves for one.
         * The step was compiled for the type the run came in with, so what its dom refuses is resolved again for what it
         * is, as each copy of an unrolled run was (Marko, 2026-11-15): its f set to null and its dom kept, and where that
         * resolves nothing, its dom dropped. {@code 1.{2}as(str)} compiles {@code as?uri<=int}, and its second run is the
         * {@code as?uri<=uri} the first never was. What no overload of the call takes has left the step's domain: its
         * traversal halts there. A step left to run time has no domain to leave, and resolves, or fails, as any call does.
         */
        private static Obj admitted(final Obj obj, final Inst step) {
            final cInt takes = step.dom().c();
            final Obj one = null != takes.max() && 1L >= takes.max() ? obj.c(cInt.ONE()) : obj;
            if (!step.hasDom() || Helper.filterOnDomainAllowUnique(one, step.dom())) return step.apply(obj);
            final Inst call = step.f(null);
            final Inst kept = Selector.Helper.resolve(one, call);
            final Inst again = kept.hasf() ? kept : Selector.Helper.resolve(one, call.tid(call.tid().removeQ(DOM)));
            return again.hasf() ? again.apply(obj) : noobj();
        }

        /**
         * WHAT AN INSTRUCTION IS UNIQUE UP TO, its body aside (Marko, 2026-12-26: tid[args]?dom&rng): its tid with the
         * argument types its args hold, which the tid states itself. An
         * argument list no signature can state leaves the tid as written ({@link MInst#signature}).
         */
        public static fURI signature(final Inst inst) {
            return MInst.signature(inst.tid(), inst.args());
        }

        public static Inst fullSignature(final Inst inst) {
            if (null == inst || null == inst.tid() || inst.args().isNoObj()) return inst;
            final fURI keyed = signature(inst);
            return keyed.equals(inst.tid()) ? inst : ((Inst) inst.clone()).selfTID(keyed).asInst();
        }

        /**
         * A DECLARED SPAN IS A RUN OF ARGS (Marko, 2026-11-08: args unfold, so {@code plus({2}str::T)} is
         * {@code plus(str::T,str::T)}): the declaration read at the call's structure, one declared arg for each arg the call
         * holds ({@link Type.Helper#unfold}), with the tid's {@code args} signed to agree. Every positional reading after
         * it (a selector's pre-filter, {@link #admitsArgs}, {@link #bindGenerics}, {@link #resolveArgs}) is then the one
         * it always was. A declaration that spans nothing, or a call that is not ordered, is the declaration itself.
         *
         * @return the declaration at the call's structure, or null when no runs of its args claim the call's args
         */
        public static Inst unfold(final Inst declaration, final Inst call) {
            if (!declaration.args().isLst() || !call.args().isLst() ||
                    declaration.args().lstValue().stream().allMatch(arg -> arg.tid().s().isOne())) return declaration;
            final List<Obj> unfolded = Type.Helper.unfold(call.args().lstValue(), declaration.args().lstValue());
            if (null == unfolded) return null;
            final Inst structured = declaration.args(lst(unfolded));
            return declaration.tid().hasArgs() ? fullSignature(structured) : structured;
        }

        /**
         * The inst's address for origin context in fail messages: the vid if
         * it is a clean full address (no query), otherwise the tid base with
         * the vid's index appended ("plus@1" — the inst plus its slot in the
         * resolution). The inst query can carry sensitive state
         * (?env=[...=>...]) so it is never rendered into a failure text.
         */
        public static String instContext(final Inst cinst) {
            final String vid = Optional.ofNullable(cinst.vid()).map(Object::toString).orElse("");
            if (vid.startsWith("/") && !vid.contains("?")) return vid;
            final String tid = Optional.ofNullable(cinst.tid()).map(Object::toString).orElse("");
            final int q = tid.indexOf('?');
            final String base = q < 0 ? tid : tid.substring(0, q);
            return vid.isEmpty() ? base : base + "@" + vid;
        }

        /**
         * A CLOSED ARGUMENT reads no lhs: a call that starts with a value (start, map) or reads a uri (from), with no
         * template in its seed. A gather computes it once for its whole lhs ({@code Processor.Helper.applyArg}).
         */
        public static boolean isClosed(final Obj arg) {
            if (!arg.isObjCall() || arg.asCall().insts().isEmpty())
                return false;
            final Inst first = arg.asCall().insts().getFirst();
            final fURI op = first.tid().basePath();
            if (!START_INST_TID.equals(op) && !MAP_INST_TID.equals(op) && !FROM_INST_TID.equals(op))
                return false;
            final Obj seed = first.arg(0);
            return seed.isValue() && (!FROM_INST_TID.equals(op) || seed.isUri())
                    && !(seed.isUri() && seed.asUri().hasTemplates()) && !(seed.isStr() && seed.asStr().hasTemplates());
        }

        public static Optional<fURI> isFromOrAtInstToUri(final Inst inst) {
            return Optional.ofNullable(
                    (inst.tid().basePath().equals(FROM_INST_TID) || inst.tid().basePath().equals(AT_INST_TID)) &&
                            inst.arg(0).isUri() ? inst.arg(0).uriValue() : null);
        }

        public static Rec rectifyLstArgs(final Lst lstArgs, final Rec recArgs) {
            final AtomicInteger counter = new AtomicInteger(0);
            return recArgs.elements().map(r -> rel(r.first(), lstArgs.at(counter.getAndIncrement())))
                    .collect(new CommonUtil.RecCollector());
        }

        /**
         * THE DOMAIN GATE: whether {@code lhs} is in {@code dom}, a bulk lhs of a one-obj domain asked one copy at a time
         * ({@link #appliesPerObject}), so {@code {3}5.plus(_)} operates as {@code 5.plus(_)} does (Marko, 2026-11-17). A
         * type applied as a filter asks its membership here too ({@link Type#apply}), as a lst asks each of its indices.
         */
        public static boolean filterOnDomainAllowUnique(final Obj lhs, final Obj dom) {
            if (lhs.isNoObj()) return true; // noobj lhs means "any domain is acceptable"
            return (lhs.testByID(dom) && vouches(lhs, dom)) || lhs.test(dom) ||
                    (Helper.appliesPerObject(lhs, dom) && lhs.c(cInt.ONE()).testByID(dom) && vouches(lhs, dom));
        }

        /**
         * A VALUE'S TYPE VOUCHES FOR IT ONLY WHEN THE VALUE IS MADE OF THAT TYPE (2026-12-28): a value whose carrier is
         * not its type's base is one {@link Obj.Helper#objTypeCheck} refuses to construct, so the type its tid names
         * admits it to no domain that names a type, and the value itself is type checked ({@link Obj#test}), as the processor's
         * domain check type checks it. A graph that names no schema read its vertex's record as /tp3/modern/person once the
         * modern schema was loaded, a uri type, and by that type the binder took uri's own rshift for the record, which
         * the processor then refused ("lhs range does not match inst domain").
         */
        private static boolean vouches(final Obj lhs, final Obj dom) {
            if (lhs.isType() || null == lhs.jvm() || lhs.isCall() || lhs.isObjs() || lhs.isInstSet() || lhs.isFail()
                    || !dom.isType() || dom.asType().isGeneric() || dom.asType().isRootType())
                return true;
            return ObjFactory.Helper.baseTID(lhs).test(lhs.type().baseTypeID().basePath());
        }

        /**
         * Whether a one-obj domain ({@code {1}}, or {@code {?}}, one or none) meets a bulk lhs ({@code c > 1}): the processor applies the inst to
         * the lhs one obj at a time (or once and multiplies, for a bulked obj), so the inst sees the lhs's ELEMENT
         * type. The domain gate ({@link #filterOnDomainAllowUnique}) and the generic binder ({@link #bindGenerics})
         * must agree on this. When only the gate admitted it, a generic {@code A => A} inst (side, filter, ...) right
         * after a seed resolved with {@code A} unbound, its rng fell back to {@code #}, and the reducer after it could
         * not resolve, so it ran per obj: {@code {1,2,3}.side(plus(1)).sum()} answered {@code {1,2,3}}, not {@code 6}.
         * <p>
         * A STREAM THAT MAY BE EMPTY IS LEFT TO RUNTIME. {@code gt(1)} holds for an lhs of at least one obj that may
         * hold more ({@code {2}}, {@code {+}}, {@code {1,7}}), not for {@code {*}} or a page {@code {0,500}}, so the
         * inst after such a stream (a read emits {@code #{*}}) resolves when its objs arrive and their own types pick
         * the overload. Reading those ranges as bulk here commits at compile time against their declared element
         * type, and 2026-11-07 that broke 36 tests (fibered recs, an inst body's {@code *1.as(int::T)}).
         * <p>
         * A STREAM OF MONOS A CONTRACT'S RANGE TYPES IS ONE OBJ AT A TIME TOO (Marko, 2026-12-28: "it needs to compile to
         * a set instruction"). While the resolver compiles a step whose lhs is the range a bound contract declares
         * ({@link Resolver.Helper#DECLARED}), a stream of monos it types, a bool, an int, a real, a str, a uri or bytes,
         * or a refinement of one ({@code uri{*}}, the uris a uri's {@code >>} returns), names its element, so the step
         * binds the contract that element selects and selects nothing per obj when it runs. A stream a read types by
         * the data it holds now, an unread stream ({@code #{*}}) and a stream of recs, lsts or rels are still left to
         * run time.
         * <p>
         * A DOM OF ONE OR NONE IS ONE OBJ AT A TIME TOO (2026-12-02). A filter declares {@code A{?}} ({@code is}, and
         * {@code map}, a mid-expression start), and the processor takes it one obj at a time as it takes a {@code {1}}
         * dom. Read as no per-obj dom, {@code is}'s {@code A} went unbound after a bulk lhs, as {@code side}'s had:
         * {@code {1,2,4}.is(gt(1)).sum()} answered {@code {2,4}}, the sum run once per obj. The domain gate runs on every
         * resolve, so the dom's bounds are read, never compared with a minted {1} or {?}.
         */
        public static boolean appliesPerObject(final Obj lhs, final Obj dom) {
            return oneAtATime(dom.c()) && (lhs.c().gt(cInt.ONE())
                    || (Resolver.Helper.DECLARED.isBound() && Resolver.Helper.DECLARED.get() && monoStream(lhs)));
        }

        /** a type of monos whose count may be more than one, and may be none ({@link #appliesPerObject}) */
        private static boolean monoStream(final Obj lhs) {
            if (!lhs.isType() || lhs.asType().isGeneric() || (null != lhs.c().max() && lhs.c().max() <= 1L))
                return false;
            return MONO_BASES.contains(lhs.asType().baseTypeID().basePath());
        }

        /** the base types of the monos: a bool, an int, a real, a str, a uri and bytes */
        public static final Set<fURI> MONO_BASES = Set.of(BOOL_TID.basePath(), INT_TID.basePath(), REAL_TID.basePath(),
                STR_TID.basePath(), URI_TID.basePath(), BYTES_TID.basePath());

        /**
         * THE DEFINITIONS THAT ANSWER A CALL WHOSE OPERATION MIXES ITS GRAINS, the fallback's ({@link Inst#resolve}): the
         * contracts that take their lhs whole ({@link InstBuilder#takesWhole}) that admit the lhs and whose slots the
         * call's literal arguments fill, so 3.5 takes rec's sum away; else the operation's other definitions, for an lhs
         * the compiler could not see (#) too, which every definition admits. One answers as itself, several as their
         * stream, and an operation with no such contract answers as all its definitions.
         */
        public static Obj answering(final Obj definitions, final Obj lhs, final Inst call) {
            final List<Obj> all = definitions.stream().filter(Obj::isObjInst).toList();
            final List<Obj> whole = all.stream().filter(definition -> InstBuilder.takesWhole(definition.tid())).toList();
            if (whole.isEmpty())
                return definitions;
            final List<Obj> own = unseen(lhs) ? List.of() : whole.stream()
                    .filter(definition -> admitsIgnoringCoefficient(definition.asInst(), lhs)
                            && literalArgsFit(definition.asInst(), call))
                    .toList();
            final List<Obj> answering = !own.isEmpty() ? own
                    : all.stream().filter(definition -> !InstBuilder.takesWhole(definition.tid())).toList();
            return answering.isEmpty() ? definitions : 1 == answering.size() ? answering.getFirst() : objs(answering);
        }

        /**
         * whether the compiler could not see the lhs's type: # or nothing yet (a nested code compiled before it is fed),
         * or only a generic type, which every definition admits. No contract that takes its lhs whole is chosen for it
         * while another remains ({@link #answering}, and the selector's candidates)
         */
        public static boolean unseen(final Obj lhs) {
            if (lhs.isNoObj())
                return true;
            final fURI lhsId = Obj.Helper.specificTypeId(lhs);
            return null == lhsId || lhsId.isGeneric() || ALL.basePath().equals(lhsId.basePath());
        }

        /**
         * whether the call's literal arguments fill the definition's declared slots, each read as {@link #admitsArgs}
         * reads a position: a value of another type does not (3.5 in rec plus's rec slot), and a computed argument or
         * nothing is read where it runs
         */
        private static boolean literalArgsFit(final Inst definition, final Inst call) {
            if (!definition.args().isLst() || !call.args().isLst())
                return true;
            final List<Obj> slots = definition.args().lstValue();
            final List<Obj> given = call.args().lstValue();
            for (int i = 0; i < Math.min(slots.size(), given.size()); i++)
                if (slots.get(i).isType() && !given.get(i).isType()
                        && !(given.get(i).isObjCall() && (definition.isBlocking() || call.isBlocking()))
                        && !slotAdmits(Obj.Helper.specificTypeId(slots.get(i)), given.get(i)))
                    return false;
            return true;
        }

        /**
         * THE GRAIN A RESOLUTION'S DEFINITIONS VOTE ({@link Inst#resolve}): their one domain coefficient, {1} when each
         * takes one obj at a time, and for gathers the intersection of their domains: their upper bounds are open, so
         * the greatest lower bound among them starts the common range, and counts outside it keep their unstated domain
         * for runtime resolution, typed converse arrows included. Null for a mix, and for several exact grains other
         * than one; no domain at all votes {1}.
         */
        public static cInt grain(final List<cInt> domains) {
            if (domains.size() == 1) return domains.getFirst();
            if (domains.stream().allMatch(Helper::oneAtATime)) return cInt.ONE();
            if (domains.stream().allMatch(Form::gathers))
                return domains.stream()
                        .max(Comparator.comparing(cInt::min, Comparator.nullsFirst(Comparator.naturalOrder())))
                        .orElse(null);
            return null;
        }

        /**
         * Whether a dom coefficient takes one obj at a time: {@code {1}}, or {@code {?}}, one or none. The domain gate
         * ({@link #appliesPerObject}) and the fallback's grain vote ({@link Inst#resolve}) read it alike, without
         * allocating.
         */
        public static boolean oneAtATime(final cInt c) {
            return Long.valueOf(1L).equals(c.max()) &&
                    (Long.valueOf(1L).equals(c.min()) || Long.valueOf(0L).equals(c.min()));
        }

        /**
         * Whether an argument is pure ({@link Inst#isPure()}): an instruction or a code answers for itself, a lst or a rec
         * for everything it holds (a keyed spec carries code as keys and values: {@code group([mod(3)=>sum()])}), and a
         * value (noobj included) runs nothing, so it is pure.
         */
        public static boolean isPure(final Obj arg) {
            if (arg.isNoObj()) return true;
            if (arg.isObjInst()) return arg.asInst().isPure();
            if (arg.isCode()) return arg.asCode().isPure();
            if (arg.isLst()) return arg.asLst().lstValue().stream().allMatch(Helper::isPure);
            if (arg.isRec()) return arg.asRec().jvm().entrySet().stream()
                    .allMatch(entry -> isPure(entry.getKey()) && isPure(entry.getValue()));
            // A KEYED ARGUMENT IS A REL: a rec's elements() are its key=>value pairs, so an instruction with keyed args
            // (repeat's code=>, a branch's //0=>) hands each pair here. Read as a plain value, the code a pair holds
            // was
            // never checked, and repeat(code=>plus(1).print(_)) answered pure (Marko, 2026-11-22: repeat is pure)
            if (arg.isRel()) return isPure(arg.asRel().first()) && isPure(arg.asRel().second());
            // A BAG OF ARGUMENTS IS ITS MEMBERS: a partition's table {k => v, …} is an objs, and read as a plain value
            // the
            // code its routes hold was never checked, so mod(2) => {<0> => plus(1), <1> => print(_)} answered pure
            if (arg.isObjs()) return arg.stream().allMatch(Helper::isPure);
            return true;
        }

        /**
         * Whether two objs may be compared by the order their types declare: one carrier, and the lhs's count within the
         * rhs's. The comparator ({@code CommonUtil.ObjComparator}) meets two types of the carrier itself.
         */
        public static boolean comparable(final Obj lhs, final Obj rhs) {
            return lhs.c().within(rhs.c()) && lhs.baseTypeID().equals(rhs.baseTypeID());
        }

        /**
         * HOW TWO OPERANDS MEET, as {@link #align} decides it: the operand relabeled into the lhs's type, measured in
         * the lhs's unit, taken in where one value is the other's type's member, or apart, and why.
         */
        private enum Meeting {
            RELABEL, CONVERT, MEMBER, SCALES, MIXED, NO_UNIT
        }

        /**
         * a meeting, and the generation of the type graph and the count of unit declarations it was recorded with: a
         * type or a unit declared since decides it again
         */
        private record Met(Meeting meeting, long types, long units) {
        }

        /**
         * THE MEETINGS DECIDED, a relation's and an operation's, by the lhs's tid and then the operand's: what two
         * operands meet as is a function of their types alone, so it is decided once per pair ({@link #meeting}).
         */
        private static final Map<fURI, Map<fURI, Met>> RELATIONS = new ConcurrentHashMap<>();
        private static final Map<fURI, Map<fURI, Met>> OPERATIONS = new ConcurrentHashMap<>();

        /**
         * A BOOT IS A FRESH WORLD ({@code BootLoader.resetMemos}): the meetings its types decided are forgotten.
         */
        public static void resetMeetings() {
            RELATIONS.clear();
            OPERATIONS.clear();
        }

        /**
         * THE OPERAND IN THE LHS'S TYPE (Marko, 2026-12-31: the lhs has precedence on the type, {@link Law#align}):
         * what an aligned instruction's body is handed. An operand with the lhs's tid is itself (the fast path). Two
         * types one of which lies on the other's path share one representation, so the operand is relabeled into the
         * lhs's type, no constructor run and no membership asked: the result is type checked, as an anchored
         * {@code nat::33@x} plus -456 fails at -423. Two units of one scale meet in the lhs's unit
         * ({@link Scale#convert}), and any two other types of one carrier meet where one value is a member of the
         * other's type, as a sum's value is its term's. Otherwise the two are apart, and the fail says why: two
         * carriers, two scales, a unit and a value in no unit, two types neither of which holds the other's value, or,
         * for an operation, two units of an interval scale counting from different zeros ({@link Scale#mixesUnits}).
         */
        public static Obj align(final Obj lhs, final Obj operand, final boolean arithmetic) {
            final fURI lt = lhs.tid();
            final fURI ot = operand.tid();
            if (lt == ot || null == lt || null == ot || lt.equals(ot) || lhs.isObjs() || operand.isObjs())
                return operand;
            // THE CARRIER IS THE VALUE'S, as a value of a sum is the term that holds it (sum_ab::1 is an int), so it is
            // asked of the two values, never of their tids
            if (!lhs.baseTypeID().basePath().equals(operand.baseTypeID().basePath()))
                return apart(arithmetic, Obj.xxxValue, operand.toCleanString(), T(ot), T(lhs.baseTypeID()));
            return switch (meeting(lhs, operand, arithmetic)) {
                case RELABEL -> named(operand, lt);
                case CONVERT -> {
                    final Obj measured = Scale.convert(operand, lhs.type());
                    yield measured.isFail() ? measured : named(measured, lt);
                }
                // membership is a value's, so it is asked of the two values each time
                case MEMBER -> operand.test(lhs.type()) || lhs.test(operand.type()) ? named(operand, lt) :
                        apart(arithmetic, "%s and %s never meet: neither type holds the other's value", lhs, operand);
                case SCALES -> apart(arithmetic, "%s and %s never meet: they share no scale", lhs, operand);
                case MIXED -> apart(true, "%s and %s are two units of an interval scale, which arithmetic does not "
                                            + "mix: state both in one unit", lhs, operand);
                case NO_UNIT -> apart(arithmetic, "%s and %s never meet: only one measures in a unit", lhs, operand);
            };
        }

        /**
         * TWO OPERANDS APART, as a fail that is minted and never filed. An operation's call fails with the reason, and
         * reports it where it is shown ({@link MFail#reported}). A relation reads its operands as false, or compares
         * them as written, so it is told no more: one fail serves every relation, and no reason is written.
         */
        private static Fail apart(final boolean operation, final String reason, final Object... args) {
            return operation ? MFail.transientFail(MTronException.of(reason, args)) : NoMeeting.FAIL;
        }

        /**
         * the fail of two operands of a relation apart ({@link #apart}), held so it is minted when two operands first
         * fail to meet, never while the classes load
         */
        private static final class NoMeeting {
            private static final Fail FAIL = MFail.transientFail(MTronException.of("the operands never meet"));
        }

        /**
         * what two operands meet as, decided once per pair of absolute types and recorded with the generations it was
         * decided at. A relative name is a machine's own, so the meetings of its types are decided each time ({@link
         * Scale#unit} memoizes the same way), and so are those decided while the type graph records no generation.
         */
        private static Meeting meeting(final Obj lhs, final Obj operand, final boolean arithmetic) {
            final fURI lt = plain(lhs.tid());
            final fURI ot = plain(operand.tid());
            if (!lt.isAbsolute() || !ot.isAbsolute() || !TypeGraph.memoizes())
                return decide(lhs, operand, arithmetic);
            final long types = Machine.loaded() ? Machine.current().memory().typeGraph().generation() : 0L;
            final long units = Scale.declarations();
            final Map<fURI, Met> decided =
                    (arithmetic ? OPERATIONS : RELATIONS).computeIfAbsent(lt, t -> new ConcurrentHashMap<>());
            final Met known = decided.get(ot);
            if (null != known && types == known.types() && units == known.units())
                return known.meeting();
            final Meeting meeting = decide(lhs, operand, arithmetic);
            decided.put(ot, new Met(meeting, types, units));
            return meeting;
        }

        /**
         * what two operands meet as, by their types alone ({@link #align})
         */
        private static Meeting decide(final Obj lhs, final Obj operand, final boolean arithmetic) {
            final Type lt = lhs.type();
            final Type ot = operand.type();
            final Scale.Unit lu = lhs.isReal() ? Scale.unit(lt) : null;
            final Scale.Unit ou = operand.isReal() ? Scale.unit(ot) : null;
            if (null != lu && null != ou && !lu.vid().equals(ou.vid())) {
                if (!Scale.shareScale(lu, ou))
                    return Meeting.SCALES;
                return arithmetic && Scale.mixesUnits(operand, lt) ? Meeting.MIXED : Meeting.CONVERT;
            }
            // a unit meets a bare value of its carrier, which it labels, and nothing else that measures in no unit,
            // whichever side either is on: a currency is no hour, and no time in no unit is one
            final Obj unitless = null == lu ? lhs : operand;
            if ((null == lu) != (null == ou) && !REAL_TID.basePath().equals(unitless.tid().basePath()))
                return Meeting.NO_UNIT;
            // two refinements of one unit meet as any two types of one carrier do
            return lt.equals(ot) || lt.pathIncludes(ot) || ot.pathIncludes(lt) ? Meeting.RELABEL : Meeting.MEMBER;
        }

        /**
         * a tid without its coefficients: two operands meet as their types do, whatever each counts, so the meetings
         * decided are as many as the pairs of types
         */
        private static fURI plain(final fURI tid) {
            return tid.p().isOne() && tid.s().isOne() ? tid : tid.cLess().s(null);
        }

        /**
         * {@code operand} labeled by the lhs's tid {@code type}, with its own count
         */
        private static Obj named(final Obj operand, final fURI type) {
            return operand.clone().self(operand.jvm(), type.s(operand.tid().s()).p(operand.tid().p()), operand.vid());
        }

        /**
         * Whether a declared argument list is OPEN-KEYED: a rec whose KEY is a TYPE rather than a name —
         * {@code branch(uri::T => B)}. The declaration states the SHAPE of the caller's keys (every key
         * conforms to the key type), never a key SET: the caller supplies the keys, keeps every one, and
         * may supply more than the contract names (a rec is open-world). An ordered call is admitted too,
         * since the same declaration is the positional branch's contract.
         */
        public static boolean isOpenArgs(final Poly<?, ?> args) {
            return null != args && args.isRec() && args.asRec().elements().anyMatch(kv -> kv.first().isType());
        }

        /**
         * Resolve arguments from the user instruction against the API instruction signature.
         * Used by InstResolver implementations during instruction resolution.
         *
         * @param userInst the user instruction containing actual arguments
         * @param apiInst  the API instruction containing expected argument types
         * @param lhs      the left-hand-side object for argument resolution
         * @return resolved arguments as Poly, or null if arguments don't match
         */
        public static Poly resolveArgs(final Inst userInst, final Inst apiInst, final Obj lhs) {
            final GraphittyLogger LOG = Graphitty.log(userInst);
            if (apiInst.args().isRec() && !namedRangesFit(apiInst, userInst)) return null;
            if (apiInst.args().isLst()) {
                LOG.trace("resolving lst args of %s", apiInst);
                final List<Obj> resolvedArgs = new ArrayList<>();
                for (int i = 0; i < apiInst.args().count(); i++) {
                    final Obj usrArg = Optional.ofNullable(userInst.arg(i)).orElse(noobj());
                    final Obj apiArg = Optional.ofNullable(apiInst.arg(i)).orElse(noobj());
                    // Coefficient quick-reject REMOVED for nested calls: executor
                    // handles uniqueC() compression (e.g., {2}2.plus(x) runs once
                    // and multiplies). Type compatibility checked per-branch below.
                    if (userInst.isBlocking()) {
                        resolvedArgs.add(usrArg);
                    } else if (apiArg.isObjCall() &&
                            usrArg.isNoObj()) { // used for default args (when user arg is noobj)
                        final Obj r = apiArg.apply(usrArg).resolve(lhs);
                        if (typeCompatibleIgnoreCoefficient(r.rng(), apiArg)) resolvedArgs.add(r);
                        else return null;
                    } else if (usrArg.isObjCall()) {
                        final Inst firstInst = usrArg.<Call>as().insts().getFirst();
                        if (!firstInst.hasDomAndRng() && (firstInst.tid().basePath().equals(FROM_INST_TID))) {
                            // A READ STARTS ITS OWN CHAIN (2026-12-18): its compile-time type never depends on the lhs
                            // (a template reads the lhs where it runs, Processor.applyArg), so it compiles as a program
                            // does (Resolver.apply), against nothing. Compiled against an lhs of
                            // open count (rel{**}), a read that writes its range met a from dom (#{?}) that refuses it,
                            // and the fallback found no declaration under the written range, so verify's signed slot
                            // reads (AlgebraTool.qualifyReads) reached rel's eq as noobj
                            final Obj read = usrArg.resolve(noobj());
                            if (!apiInst.isBlocking() && apiArg.isType() && read.isObjCall()
                                    && !admitsRange(apiArg.asType().vidOrTid(), read.asCall())) return null;
                            resolvedArgs.add(read);
                        } else {
                            final Obj r = usrArg.resolve(lhs);
                            if (apiArg.isType() && r.isObjCall()
                                    ? apiInst.isBlocking() || admitsRange(apiArg.asType().vidOrTid(), r.asCall())
                                    : typeCompatibleIgnoreCoefficient(r.rng(), apiArg)) resolvedArgs.add(r);
                            else return null;
                        }
                    } else {
                        if (!acceptsArgument(apiArg, usrArg)) return null;
                        resolvedArgs.add(apiInst.isBlocking() ? usrArg : literalArgument(apiArg, usrArg.resolve(lhs)));
                    }
                }
                return lst(resolvedArgs);
            } else if (apiInst.args().isRec()) {
                LOG.trace("processing rec args of %s", apiInst);
                // OPEN KEYED ARGS: a KEY THAT IS A TYPE names the structure of the caller's keys, not their names.
                // The caller owns the key set (open world), so every entry is kept and only its value is bound.
                if (isOpenArgs(apiInst.args())) {
                    final Obj valueSpec =
                            apiInst.args().asRec().elements().filter(kv -> kv.first().isType()).findFirst()
                                    .map(Rel::second).orElse(noobj());
                    if (!userInst.args().isRec())
                        // AN ORDERED CALL HAS NO KEYS: it is the positional branch, resolved slot-wise against
                        // the declaration's value spec, exactly as an ordered declaration's call is resolved.
                        return resolveArgs(userInst,
                                           apiInst.args(lst(Collections.nCopies((int) userInst.args().count(), valueSpec))), lhs);
                    return rec(userInst.args().asRec().elements()
                                       .map(kv -> rel(kv.first(), Helper.bindParam(kv.first(), valueSpec, kv.second()))));
                }
                // NAMED PARAMS: bind the declared entries and KEEP the caller's undeclared keys — a rec is
                // open-world, so a caller may carry more than the contract names.
                final Map<Obj, Obj> given =
                        userInst.args().isRec() ? new LinkedHashMap<>(userInst.args().asRec().recValue()) :
                                new LinkedHashMap<>();
                final AtomicInteger counter = new AtomicInteger(0);
                apiInst.args().asRec().elements().forEach(kv -> {
                    final Obj thisArg = userInst.arg(kv.first().uriValue(), counter.getAndIncrement());
                    // THE BOUND VALUE IS FILED UNDER THE PARAMETER'S NAME, never under the declared key: an optional
                    // key is declared with its coefficient ({?}until), and filed under it the bound value sat BESIDE
                    // the caller's own entry instead of over it, so every compiled repeat carried until and {?}until
                    // (Marko, 2026-11-22: "this is strange. until and {?}until.")
                    given.put(uri(kv.first().uriValue()), Helper.bindParam(kv.first(), kv.second(), thisArg));
                });
                return rec(given);
            } else throw MTronException.of("inst args must be a lst or rec: %s", apiInst);
        }

        /**
         * A SIGNATURE WRITTEN IN MTRON IS A CONTRACT (Marko, 2026-12-03): a slot declared with a bare type admits what
         * that type admits and refuses the rest with a type error, where {@code ?T} filters to nothing. Each slot is
         * filled by the call's arg, else by the lhs: a slot the call leaves empty keeps its declared type, which the
         * processor then applies to the lhs (Processor.applyArgs), so a stored call binds as an inline one does. A
         * zeroable key ({@code {?}max}) may stay empty. Positional slots are laid against the call: a slot takes one
         * arg, a range span ({@code {0,2}int::T}) between its bounds, and any other count is an arity error. A slot
         * whose type is a template is typed by the arguments before it ({@link #computedType}), as the binder types it.
         * A java body states its own contract, so only a body written in mtron is held to this.
         */
        public static Poly contract(final Inst definition, final Poly callArgs, final Obj lhs) {
            if (!definition.hasf() || definition.f().isLambda() || null == callArgs) return callArgs;
            final Poly<?, ?> declared = definition.args();
            if (declared.isRec()) {
                // an open-keyed declaration (uri::T => int::T) names the structure of the caller's keys, never a key set
                if (!callArgs.isRec() || isOpenArgs(declared)) return callArgs;
                final Map<Obj, Obj> bound = new LinkedHashMap<>(callArgs.asRec().recValue());
                // a row keyed by an instruction (?>0 => …, as(uri::T) => …) keys its frame by what the key computes
                // against the lhs, so only a row keyed by a name is a slot the call can fill
                declared.asRec().elements().filter(row -> row.first().isUri() && row.second().isType()).forEach(row -> {
                    final Uri name = uri(row.first().uriValue());
                    final Obj value = bound.getOrDefault(name, noobj());
                    if (value.isNoObj()) {
                        if (!row.first().c().isZeroable()) bound.put(name, row.second());
                    } else if (value.isObjCall() ? !definition.isBlocking()
                            && !admitsRange(row.second().asType().vidOrTid(), value.asCall())
                            : !acceptsArgument(row.second(), value))
                        bound.put(name, fail("%s is not a %s (%s)", value, row.second(), name));
                });
                return rec(bound);
            }
            if (!declared.isLst() || !callArgs.isLst()) return callArgs;
            final List<Obj> slots = declared.lstValue();
            final List<Obj> given = callArgs.lstValue();
            // A SLOT TAKES BETWEEN ITS SPAN'S BOUNDS: a value or a plain type one, {n}T n, a range {m,n}T from m to n.
            // Every slot first takes its minimum, and what the call gives beyond the minimums goes to the slots left to
            // right, each up to its maximum, so a range never takes what a later slot needs
            final long[] min = new long[slots.size()];
            final long[] max = new long[slots.size()];
            for (int i = 0; i < slots.size(); i++) {
                final cInt span = slots.get(i).isType() ? slots.get(i).tid().s() : cInt.ONE();
                min[i] = null == span.min() ? 0L : Math.max(0L, span.min());
                max[i] = null == span.max() ? Long.MAX_VALUE : span.max();
            }
            long spare = given.size() - Arrays.stream(min).sum();
            final List<Obj> laid = new ArrayList<>();
            int next = 0;
            for (int i = 0; i < slots.size(); i++) {
                final Obj slot = slots.get(i);
                final long extra = Math.max(0L, Math.min(spare, max[i] - min[i]));
                spare -= extra;
                final Obj stated = slot.isType() ? slot.tid(slot.tid().s(null)) : slot;
                // A TYPE AN ARGUMENT'S TEMPLATE COMPUTES (2026-12-30) holds a definition bound as it stands to it, as
                // the binder's refusal holds the definitions it binds: (uri::T,${*0}::T) refuses 5.typed(int,'seven')
                final fURI computed = slot.isType() && slot.tid().hasTemplates()
                        ? computedType(slot.tid(), lhs, lst(given.subList(0, next))) : null;
                final Obj type = !slot.isType() || !slot.tid().hasTemplates() ? stated
                        : T((null == computed ? ALL : computed).c(stated.c()));
                for (long t = 0; t < min[i] + extra; t++) {
                    if (next < given.size()) {
                        final Obj value = given.get(next++);
                        final boolean admitted = !slot.isType() || (value.isObjCall()
                                ? definition.isBlocking() || admitsRange(type.asType().vidOrTid(), value.asCall())
                                : acceptsDeclarationArgument(definition, slot, value) && acceptsArgument(type, value));
                        laid.add(admitted ? literalArgument(type, value) :
                                         fail("%s is not a %s (arg %s)", value, type, laid.size()));
                    } else
                        // an empty slot: an optional type ({?}) is nothing, a type is the lhs (applyArgs applies it)
                        laid.add(!slot.isType() || type.c().isZeroable() ? noobj() : type);
                }
            }
            if (next < given.size()) return lst(
                    List.of(fail("%s takes at most %s args, given %s", definition.tid().basePath().name(),
                                 Arrays.stream(max).sum(), given.size())));
            return lst(laid);
        }

        /** A declaration is a literal in a type slot. A blocking instruction also accepts patterns. */
        private static boolean acceptsDeclarationArgument(final Inst definition, final Obj slot, final Obj arg) {
            return !arg.isType() || !slot.isType() || slot.asType().isGeneric() || ALL.equals(slot.tid().basePath())
                    || TYPE_TID.equals(slot.tid().basePath()) || (definition.hasf() && null != definition.f().alignment()
                    && definition.f().alignment().apart() == Alignment.Apart.FALSE)
                    || definition.isBlocking();
        }

        private static Obj literalArgument(final Obj slot, final Obj arg) {
            return arg.isType() && slot.isType() && TYPE_TID.equals(slot.tid().basePath())
                    ? instB(BLOCK_INST_TID, lst(arg)) : arg;
        }

        private static boolean acceptsArgument(final Obj slot, final Obj arg) {
            if (slot.isType() && TYPE_TID.equals(slot.tid().basePath()) && !arg.isObjCall())
                return arg.isType() && slot.asType().acceptsDeclaration(arg.asType());
            return arg.test(slot);
        }

        /**
         * Bind one argument to its named parameter. A filter ({@code ?T}), a default ({@code else(x)}) or any other
         * call parameter is applied to the argument, as it always was. A CONVERSION ({@code as(T)}) is strict, since
         * the argument must convert:
         * <ul>
         * <li>after a code argument it runs on the code's value, not on the code itself: {@code as(T)} applied to
         * {@code _} only relabeled the code, so {@code -5.band(_,_)} bound -5 as a nat;</li>
         * <li>a missing argument is a failure, not a noobj that every later step reads as nothing.</li>
         * </ul>
         */
        private static Obj bindParam(final Obj name, final Obj param, final Obj arg) {
            if (!param.isObjCall()) {
                if (param.isType() && TYPE_TID.equals(param.tid().basePath()) && !arg.isObjCall() && !arg.isNoObj()
                        && !acceptsArgument(param, arg)) return fail("%s is not a %s (%s)", arg, param, name);
                return literalArgument(param, arg);
            }
            if (!Helper.isConversion(param)) return param.apply(arg);
            if (arg.isNoObj()) return fail("missing argument %s for %s", name, param);
            return arg.isObjCall() ? arg.<Call>as().mult(param.as()) : param.apply(arg);
        }

        private static boolean isConversion(final Obj param) {
            final List<Inst> insts = param.<Call>as().insts();
            return !insts.isEmpty() && insts.getFirst().tid().basePath().equals(AS_INST_TID);
        }

        /**
         * Whether a definition's declared domain admits an lhs, or a caller's domain hint, coefficients aside. A
         * declared domain is a contract: resolution may adapt a coefficient or bind a generic, but re-typing a declared
         * domain to something it refuses runs the definition on a value it was never written for ({@code "abc".band}
         * on an int band). Undeclared and generic domains admit anything, and so do the lhs kinds resolution passes
         * through on their way elsewhere: noobj (the empty set), a fail or the fail type (resolved only so the fail
         * can propagate through the inst) and code (higher-order).
         *
         * @param definition the definition as declared
         * @param lhs        the lhs, or the domain a caller hinted
         * @return false only when the declared domain refuses it outright
         */
        /**
         * Whether the user's literal arguments can fill the definition's declared slots. A slot that takes something
         * cannot be filled by nothing: {@code plus(int::T)} takes one int, and a {@code {0}2} (or noobj) brings none,
         * whatever payload the zero carries, and nor does a call that leaves the slot out (Marko, 2026-11-17:
         * {@code 1.plus()} fails, there is no plus of zero arguments; it ran the int plus on noobj's 0). An argument past
         * the last slot passes: a call is open, as a lst is ({@code [2,2]?[int::T]}). This is existence, not type
         * checking, which stays on kind and type: only nothing against a declared, non-zeroable type slot is refused.
         * Computed args (calls), call-structured slots and rec-structured (named) args pass, and a {@code {?}} slot still opts
         * into absence.
         *
         * @param definition the definition as declared
         * @param userInst   the call whose args would fill its slots
         * @return false only when nothing, a literal zero or a missing argument, would fill a slot that takes something
         */
        public static boolean argsFillSlots(final Inst definition, final Inst userInst) {
            // a body written in mtron lays its call against its own signature (contract): an empty slot there is the
            // lhs's
            if (!definition.args().isLst() || !userInst.args().isLst() ||
                    (definition.hasf() && !definition.f().isLambda())) return true;
            final List<Obj> slots = definition.args().lstValue();
            final List<Obj> given = userInst.args().lstValue();
            for (int i = 0; i < slots.size(); i++) {
                final Obj slot = slots.get(i);
                final Obj arg = i < given.size() ? given.get(i) : noobj();
                if (slot.isType() && arg.isObjCall() && !definition.isBlocking() && !userInst.isBlocking()
                        && !admitsRange(slot.asType().vidOrTid(), arg.asCall())) return false;
                if (!acceptsDeclarationArgument(definition, slot, arg)) return false;
                if (arg.isNoObj() && !arg.isObjCall() && slot.isType() && !slot.c().isZeroable()) return false;
            }
            return true;
        }

        /**
         * The candidate's poly bracket declares its argument types in order. A missing bracket
         * leaves the arity open. An empty bracket declares zero arguments.
         * <p>
         * A SLOT ADMITS WHAT CONFORMS TO IT, by the type hierarchy and then by structure — never by name. A name is
         * the carrier's own written form and states nothing about refinement, so name comparison refused exactly the
         * arguments a contract exists to accept: {@code plus(cmphx::[...])} against a slot declaring {@code cmplx}
         * (cmphx IS a cmplx), a {@code datetime} against a slot declaring {@code time}, a {@code meter} against one
         * declaring {@code metric}. Each refusal fell through to the ancestor's operation — {@code lst} plus
         * concatenated two complex numbers. The rule is: the argument's type tests by ID against the declared type
         * (nominal subsumption), or the argument itself satisfies it (structural, so a value carrying an unresolvable
         * label is still admitted when its structure conforms). BASE-NAME equality survives only as the last resort, for
         * a declaration that cannot be resolved as a type at all.
         *
         * @param candidate the candidate definition as declared
         * @param user      the call whose arguments would fill its slots
         * @return false only when the declaration claims an arity or a base type the call's arguments contradict
         */
        public static boolean admitsArgs(final Inst candidate, final Inst user) {
            if (null == candidate || null == user || null == candidate.tid() || !candidate.tid().hasArgs())
                return true;
            // OPEN-KEYED ARGS admit any caller structure and arity: the keys are the caller's, and the declaration
            // states only their type (see {@link #isOpenArgs(Poly)}).
            if (isOpenArgs(candidate.args())) return true;
            // An explicit empty bracket admits no supplied arguments.
            final List<fURI> declared = candidate.tid().args();
            final Poly<?, ?> given = user.args();
            if (candidate.args().isRec()) return namedRangesFit(candidate, user);
            if (null == given || !given.isLst()) return true;
            final List<Obj> values = given.lstValue();
            // A CALL MAY SUPPLY FEWER ARGUMENTS THAN THE CONTRACT DECLARES: the contract's remaining positions are
            // the binder's to fill (that is what makes a zero-argument call of a one-argument operation legal), so
            // only the positions the caller actually supplies are held to the declaration. Supplying MORE than the
            // contract declares is still a refusal.
            if (values.size() > declared.size()) return false;
            for (int i = 0; i < values.size(); i++)
                if (!(values.get(i).isObjCall() && (candidate.isBlocking() || user.isBlocking()))
                        && !slotAdmits(declared.get(i), values.get(i)))
                    return false;
            return true;
        }

        private static boolean namedRangesFit(final Inst candidate, final Inst user) {
            if (candidate.isBlocking() || user.isBlocking() || isOpenArgs(candidate.args())) return true;
            int position = 0;
            for (final Map.Entry<Obj, Obj> slot : candidate.args().asRec().recValue().entrySet()) {
                final int i = position++;
                if (!slot.getKey().isUri() || !slot.getValue().isType()) continue;
                final Obj value = user.arg(slot.getKey().uriValue(), i);
                if (null != value && value.isObjCall()
                        && !admitsRange(slot.getValue().asType().vidOrTid(), value.asCall())) return false;
            }
            return true;
        }

        /**
         * A computed argument supplies the range of its last step. Inspection never applies the step.
         * An unresolved range or an overlapping count leaves the decision to evaluation. The processor
         * receives a quoted call or an explicit code operand as data.
         */
        private static boolean admitsRange(final fURI wanted, final Call call) {
            final fURI slot = wanted.basePath();
            if (slot.equals(CODE_TID) || slot.equals(INST_TID) || slot.equals(TYPE_TID)
                    || wanted.isGeneric() || wanted.hasTemplates() || wanted.hasPattern()) return true;
            final List<Inst> steps = call.insts();
            if (steps.isEmpty()) return true;
            final Inst last = steps.getLast();
            if (!last.hasRng() || last.tid().basePath().equals(BLOCK_INST_TID)) return true;
            final fURI range = last.tid().rng();
            if (range.isGeneric() || range.hasPattern() || range.hasTemplates() || range.hasBranches()) return true;
            final cInt out = range.c();
            final cInt in = wanted.c();
            if ((null != out.max() && null != in.min() && out.max() < in.min())
                    || (null != in.max() && null != out.min() && in.max() < out.min())) return false;
            if (range.isZero() || slot.equals(range.basePath())) return true;
            final Type actual = T(range.one());
            final Type expected = T(wanted.one());
            return actual.isEphemeral() || expected.isEphemeral() || actual.isRootType() || expected.isRootType()
                    || actual.baseTypeID().equals(expected.baseTypeID())
                    || actual.testByID(expected) || expected.testByID(actual);
        }

        /**
         * Whether one declared slot admits one argument, as {@link #admitsArgs} and the fallback's vote
         * ({@link #answering}) read each position.
         */
        private static boolean slotAdmits(final fURI wanted, final Obj arg) {
            if (null == wanted || wanted.isGeneric()) return true; // a generic slot accepts anything
            final String wantedName = baseName(wanted);
            if (wantedName.isEmpty() || "#".equals(wantedName) || "+".equals(wantedName))
                return true; // an undeclared endpoint accepts anything
            if (null == arg || arg.isNoObj()) return true;
            if (arg.isObjCall()) return admitsRange(wanted, arg.asCall());
            if (TYPE_TID.equals(wanted.basePath())) return arg.isType() && T(wanted).acceptsDeclaration(arg.asType());
            final fURI actual = Obj.Helper.specificTypeId(arg);
            if (null == actual || actual.isGeneric()) return true;
            // A DECLARED SLOT ADMITS WHAT CONFORMS TO IT — the TYPE HIERARCHY, not the name. A name is the
            // carrier's own written form and says nothing about refinement: `plus(cmphx::[...])` must satisfy a slot
            // declaring `cmplx` (cmphx IS a cmplx), a `datetime` must satisfy a slot declaring `time`, and a
            // `meter` must satisfy one declaring `metric`. Comparing base names refused all of those and sent
            // the call to the ancestor's operation (lst plus concatenated two cmplx values).
            return conforms(arg, wanted) || wantedName.equals(baseName(actual));
        }

        /**
         * Whether {@code arg} is an instance of the DECLARED type {@code declared} — the conformance test a slot
         * makes, by the hierarchy rather than by name ({@code cmphx} conforms to {@code cmplx}, {@code datetime} to
         * {@code time}, {@code meter} to {@code metric}). A declaration that cannot be resolved as a type states
         * nothing, so it refuses nothing and the name comparison decides.
         */
        private static boolean conforms(final Obj arg, final fURI declared) {
            try {
                final Type declaredType = T(declared);
                if (declaredType.isRootType()) return true; // a slot declaring the root type admits anything
                // NOMINAL first (cheap: the hierarchy traversal), then STRUCTURAL — a value whose own label states no
                // useful type (an unknown name, `cmphx::[0.0,0.0]`) is still a cmplx if it satisfies cmplx's
                // predicate, and the slot is about what the argument IS, not what it is called.
                return Obj.Helper.specificType(arg).testByID(declaredType) || arg.test(declaredType);
            } catch (final Exception e) {
                return false; // an unresolvable declaration: let the caller fall back to names
            }
        }

        /**
         * The type name a declared contract and an argument are compared by: a declaration is written as a type's
         * own address ({@code /m/int}) while a value's specific type id may name the same carrier elsewhere, so the
         * base PATH's name is what both written forms share. Empty for a uri with no base (an endpoint that states
         * nothing, and therefore refuses nothing).
         */
        private static String baseName(final fURI uri) {
            final fURI base = uri.basePath();
            if (null == base) return "";
            final String name = base.name();
            return null == name ? "" : name;
        }

        public static boolean admitsIgnoringCoefficient(final Inst definition, final Obj lhs) {
            if (!definition.hasDom() || lhs.isNoObj() || lhs.isFail() || lhs.isCall()) return true;
            // an initial (dom {0}) consumes nothing, so resolution refuses it no lhs: a code headed by an initial
            // applies
            // to any lhs (a template's nested {{{ 1 }}} under 1.map(...)). its domain is the noobj type, which rightly
            // admits only nothing -- the admission is the initial's, not the type's. (mid-chain, the processor still
            // refuses to split a {1} obj into a {0} dom: x.start(1) is not a chain step.)
            if (definition.isInitial()) return true;
            final fURI lhsId = Obj.Helper.specificTypeId(lhs);
            if (lhsId.isGeneric() || lhsId.basePath().equals(FAIL_TID) ||
                    Obj.Helper.specificTypeId(definition.dom()).isGeneric()) return true;
            // coefficients aside means on BOTH sides: #{*} is the wildcard a gather hints, and # still admits it
            final Obj lhsOne = lhs.isType() ? lhs.asType().c(cInt.ONE()) : lhs.c(cInt.ONE());
            return typeCompatibleIgnoreCoefficient(lhsOne, definition.dom().c(cInt.ONE()));
        }

        /**
         * Check type compatibility, ignoring coefficient. Unbound generics match any type, and so does {@code #}, the
         * type that names none: an argument computed by a step left to run time ({@code conv()} after a read) is
         * typed {@code #} until its objs arrive, so it is checked when it runs, as a generic is. Tested with its
         * coefficient, {@code #{1}} refused a {@code rec{+}} slot that {@code #{*}} passed ({1} is within {+}), so the
         * {@code mult(pure_from(…).conv())} law_shard writes bound no mult (2026-12-02). Executor handles uniqueC()
         * compression.
         */
        private static boolean typeCompatibleIgnoreCoefficient(final Obj a, final Obj b) {
            if (a.isNoObj() || b.isNoObj()) return true;
            // Use specificTypeId for isGeneric check — avoids a.type() which
            // triggers MType.T() construction and can cause StackOverflow with
            // typed values like nat::2.
            final fURI aId = Obj.Helper.specificTypeId(a);
            final fURI bId = Obj.Helper.specificTypeId(b);
            if (aId.isGeneric() || bId.isGeneric() || ALL.basePath().equals(aId.basePath()) ||
                    ALL.basePath().equals(bId.basePath())) return true;
            if (a.testByID(b) || b.testByID(a)) return true;
            if (a.c().within(b.c()) || b.c().within(a.c())) return a.test(b);
            final Obj aNorm = a.c(cInt.ONE());
            final Obj bNorm = b.isType() ? b.asType().c(cInt.ONE()) : b.c(cInt.ONE());
            return aNorm.test(bNorm);
        }

        /**
         * The definition dispatch is about to change, without the address it was read from. Hinting, binding and
         * re-typing all copy the definition, and a copy that kept the definition's vid would write itself back there
         * as it is constructed ({@link Obj.Helper#objCheckAndSave(Obj)}), so every call would add its own variant to
         * the instruction table. A call site is not the definition: it must never claim the definition's address.
         *
         * @param candidate the definition as read from its space
         * @return the same inst with no vid ({@code candidate} itself when it has none)
         */
        public static Inst unaddressed(final Inst candidate) {
            return null == candidate.vid() ? candidate : ((Inst) candidate.clone()).selfVID(null).as();
        }

        public static Inst bindQ(final Obj lhs, final Inst userInst, final Inst apiInst) {
            if (userInst.tid().hasQ(BLOCK)) return apiInst.tid(apiInst.tid().addQ(BLOCK));
            return apiInst;
        }

        /**
         * A PATTERN'S DECLARATIONS, BOUND BEFORE ANY INSTRUCTION BINDS: an argument written X::T@A ("A is X", a generic
         * name over a concrete type) fixes A, so every use of A, earlier or later in the sequence, answers to it. A bare
         * A::T is a label (its tid is its own generic name) and declares nothing. The binding {@link #bindGenerics}
         * starts from, for the compiler's binder and for {@link Code#test} alike.
         *
         * @return the generics the pattern declares, or null when it declares one generic as two types
         */
        public static Map<fURI, fURI> declarations(final List<Inst> pattern) {
            return declarations(pattern, new HashSet<>());
        }

        /**
         * {@link #declarations(List)}, with the VALUE NAMES the pattern declares gathered into {@code names} by the same
         * traversal: the names a binding must bind, every one of them, for the pattern to match ({@link Code.Helper#bind}).
         */
        public static Map<fURI, fURI> declarations(final List<Inst> pattern, final Set<fURI> names) {
            final Map<fURI, fURI> generics = new HashMap<>();
            final Deque<Obj> pending = new ArrayDeque<>(pattern);
            while (!pending.isEmpty()) {
                final Obj next = pending.pop();
                final fURI name = Helper.name(next);
                if (null != name) names.add(name);
                if (next.isObjInst()) next.asInst().args().elements().forEach(pending::push);
                else if (next.isCode()) next.asCode().insts().forEach(pending::push);
                else if (next.isType() && null != next.vid() && next.vid().one().isGeneric() &&
                        !next.tid().one().isGeneric()) {
                    // ONE LETTER, ONE MEANING: a pattern declaring one generic as two types contradicts itself
                    final fURI prior = generics.putIfAbsent(next.vid().one(), next.tid().one());
                    if (null != prior && !prior.equals(next.tid().one())) return null;
                }
            }
            return generics;
        }

        /**
         * THE VALUE NAME AN ELEMENT CARRIES, or null (Marko, 2026-11-08): a vid that resolves as a binding (relative, as
         * {@code Memory} routes it), not all caps (a generic names a type) and not a pattern ({@code #}, {@code +}).
         * {@code int::T@a} and {@code plus(2)@a} name {@code a}; {@code int::T} ({@code /m/int}), {@code int::T@A} and
         * {@code #::T} name nothing.
         */
        public static fURI name(final Obj element) {
            final fURI vid = element.vid();
            return null == vid || vid.isAbsolute() || vid.hasScheme() || vid.hasHost() || vid.isGeneric() ||
                    vid.hasPattern() ? null : vid;
        }

        /**
         * The value names a call's positional arguments carry when every one carries one ({@code (plus(2)@a,
         * mult(10)@b)}), or null: a call with an unnamed argument stays positional.
         */
        public static List<fURI> slotNames(final Poly<?, ?> args) {
            // every instruction application asks, so an unnamed first argument answers before anything is allocated
            if (null == args || !args.isLst() || args.isEmpty() || null == Helper.name(args.lstValue().getFirst()))
                return null;
            final List<fURI> names = args.lstValue().stream().map(Helper::name).toList();
            return names.contains(null) ? null : names;
        }

        /**
         * Record what an element's value name matched, false when the name already holds another obj: a name met twice
         * must meet the same obj, as a generic met twice must meet the same type.
         */
        private static boolean named(final Map<fURI, Obj> names, final Obj element, final Obj matched,
                                     final Set<fURI> conflicts) {
            final fURI name = Helper.name(element);
            return null == name || bindName(names, name, matched, conflicts);
        }

        private static boolean bindName(final Map<fURI, Obj> names, final fURI name, final Obj matched,
                                        final Set<fURI> conflicts) {
            final Obj prior = names.putIfAbsent(name, matched);
            final boolean consistent = null == prior || prior.equals(matched);
            // A nested predicate may have a different structure from its match. A conflicting name is different:
            // it invalidates the whole code pattern even if the nested binding itself is optional.
            if (!consistent && null != conflicts) conflicts.add(name);
            return consistent;
        }

        /**
         * COEFFICIENT VARIABLES BIND (Marko, 2026-11-09) — a pattern endpoint whose coefficient names its bounds
         * ({@code X{a,b}::T} a minimum and a maximum, {@code X{a}} a point) binds each name to what the call states there,
         * into {@code names} as a value name binds, so a name met twice must meet what it bound: {@code inst?X{a}<=Y{a}()}
         * holds where the dom and rng are one point ({@code plus?int<=int}), not where they differ
         * ({@code is?int{?}<=int}) or are no point. A variable binds only an endpoint the call states, and an unresolved
         * instruction states none.
         */
        private static boolean coefficients(final Map<fURI, Obj> names, final Obj pattern, final Obj call,
                                            final Set<fURI> conflicts) {
            if (!pattern.isInst() || !call.isInst()) return true;
            final fURI declared = pattern.tid();
            final fURI stated = call.tid();
            return coefficient(names, declared.hasDom() ? declared.dom().c() : null,
                               stated.hasDom() ? stated.dom().c() : null, conflicts) &&
                    coefficient(names, declared.hasRng() ? declared.rng().c() : null,
                                stated.hasRng() ? stated.rng().c() : null, conflicts);
        }

        /**
         * One endpoint's coefficient variable bound to the coefficient the call states there ({@link #coefficients}).
         */
        private static boolean coefficient(final Map<fURI, Obj> names, final cInt variable, final cInt stated,
                                           final Set<fURI> conflicts) {
            if (null == variable || !variable.isVariable()) return true;
            if (null == stated) return false;
            final BiPredicate<String, Long> bind =
                    (name, bound) -> bindName(names, fURI.Singleton.f(name), null == bound ? noobj() : jnt(bound),
                                              conflicts);
            // a point names both bounds alike, and binds only a point
            if (null != variable.minName() && variable.minName().equals(variable.maxName()))
                return null != stated.min() && stated.min().equals(stated.max()) &&
                        bind.test(variable.minName(), stated.min());
            return (null == variable.minName() || bind.test(variable.minName(), stated.min())) &&
                    (null == variable.maxName() || bind.test(variable.maxName(), stated.max()));
        }

        /**
         * THE REWRITE A SHADOW SWITCHES OFF, or noobj when the rewrite is no shadow (Marko, 2026-11-10). A shadow is the
         * identity on code under a rewrite's own tid, carrying that rewrite as its one argument, {@code [inactive=>rewrite]}:
         * a pool keys its rewrites by tid, and a machine's own level wins over what it imports, so a shadow written there
         * stands in the rewrite's place, listed and switched off.
         */
        public static Obj shadowed(final Inst rewrite) {
            return 1 == rewrite.args().count() && rewrite.arg(0).isRec() ?
                    rewrite.arg(0).asRec().<Obj>atDirect(uri(INACTIVE)) : noobj();
        }

        /**
         * A RANGE A TEMPLATE COMPUTES (Marko, 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)"): a call bound to a definition
         * whose range is a {@code ${...}} template hands on the type the template computes from the call
         * ({@link #computedType}). Every resolution passes through {@link #grained}, the binder's and the one that binds a
         * definition as it stands (a read's stream meets a step that takes one obj at a time, and resolve reads the
         * definition), so the range is computed here for both. A range it cannot compute is #, as an unstated one is.
         */
        static Inst ranged(final Inst inst, final Obj lhs) {
            final String stated = inst.tid().qMap().get(RNG);
            if (null == stated || !stated.contains("${"))
                return inst;
            final fURI computed = computedType(inst.tid().rng(), lhs, inst.args().isLst() ? inst.args() : lst());
            return inst.rng(T((null == computed ? ALL : computed).c(inst.rng().c())));
        }

        /** the instructions a template reads with: {@code *a}, {@code @a}, {@code !a}, and their pure and auto forms */
        private static final Set<fURI> READS = Set.of(FROM_INST_TID, AT_INST_TID, PURE_FROM_INST_TID, AUTO_INST_TID,
                AUTO_FROM_INST_TID, AUTO_AT_INST_TID);

        /**
         * A TYPE A SIGNATURE COMPUTES (Marko, 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)", "Turing complete type
         * system"): a {@code ${...}} template written where a type is, evaluated as the call binds, as a change's
         * parameter is ({@link Call.Helper#template}). It reads the call as the call writes it, as a body reads its call
         * (Processor: {@code *lhs}, {@code *args}, {@code *0}...), so an argument that is itself a call is not run and
         * names no type, and a name the call does not write is no frame's below it (Memory.withoutArgs). Its value names
         * the type: a type, a name declared as a type where the lhs is ({@link #namedType}), or a lst of them, their sum.
         * Null where the template reads anything but its call or calls an instruction not pure at every contract
         * ({@link #computesFromItsCall}), does not evaluate, or names no declared type: the call then types what it would
         * without it. It reads the call, which is the compile's own text, and does nothing else outside its stream, so its
         * evaluation touches no state the compile is kept apart from ({@link Cache#touch}), and the compile is kept.
         *
         * @param template the type as written, its coefficient the caller's
         * @param lhs      what the call takes, a type as it compiles
         * @param args     the call's arguments, as written
         * @return the name of the type the template computes, or null
         */
        static fURI computedType(final fURI template, final Obj lhs, final Poly<?, ?> args) {
            final fURI type = template.one();
            final List<Tuple.Pair<fURI.Component, String>> templates = type.templates();
            if (null == templates || templates.isEmpty())
                return null;
            final Obj value;
            try {
                if (!templates.stream().allMatch(part -> computesFromItsCall(ObjmtronSerializer.parse(part.get1()))))
                    return null;
                value = ScopedValue.where(Cache.TOUCHED, new AtomicBoolean()).call(() -> Memory.withoutArgs(() -> {
                    Memory.argStack().pushCall(lhs, args);
                    try {
                        return Call.Helper.template(uri(type), noobj());
                    } finally {
                        Memory.argStack().popCall();
                    }
                }));
            } catch (final RuntimeException e) {
                Graphitty.log(lhs).debug("%s computed no type: %s", type, e.getMessage());
                return null;
            }
            final fURI scope = scope(lhs);
            final List<fURI> types = (value.isLst() ? value.lstValue().stream() : value.stream())
                    .map(named -> named.isType() ? named.vid() : named.isUri() ? namedType(named.uriValue(), scope) : null)
                    .toList();
            return types.isEmpty() || types.contains(null) ? null : fURI.Helper.sum(types.stream().distinct());
        }

        /**
         * Whether a template computes from its call alone: each read it makes, at any depth, is of the frame a call's body
         * reads ({@link Memory#argStack}), its lhs, its args or an argument by position, and every other instruction it
         * calls is pure at every contract it may bind (Law.Helper.declaresAtEveryContract), so it reads and writes nothing
         * outside its stream. An absolute read ({@code *}/m/int), a variable ({@code *Zz}), a write ({@code to}) and an
         * instruction a frame defines, which declares no law, are not.
         */
        private static boolean computesFromItsCall(final Obj template) {
            if (template.isInst()) {
                final Inst inst = template.asInst();
                if (READS.contains(inst.tid().basePath())) {
                    final Obj read = inst.args().isEmpty() ? noobj() : inst.arg(0);
                    final String name = read.isUri() ? read.uriValue().toString() : read.isInt() ? read.toString() : "";
                    return LHS.equals(name) || ARGS.equals(name) || name.matches("\\d+");
                }
                return Law.Helper.declaresAtEveryContract(inst.tid(), Law.pure)
                        && inst.args().values().allMatch(Helper::computesFromItsCall);
            }
            if (template.isCode())
                return template.asCode().insts().stream().allMatch(Helper::computesFromItsCall);
            return !template.isPolyStruct() || Stream.concat(template.asPoly().keys(), template.asPoly().values())
                    .allMatch(Helper::computesFromItsCall);
        }

        /**
         * WHERE A TEMPLATE'S NAMES ARE READ (review, 2026-12-30): where the lhs's type is declared (a
         * /tp3/modern/person/prop as a call compiles, an int's /m/int), and for a value its type does not vouch for
         * ({@link #vouches}), where what it is made of is: a graph that names no schema tags its vertex's record with the
         * uri type another schema declares for its label (/tp3/modern/person), and the record is read as a rec, so its
         * knows is no modern knows.
         */
        private static fURI scope(final Obj lhs) {
            return lhs.isType() || vouches(lhs, lhs.type()) ? Obj.Helper.specificTypeId(lhs).one()
                    : ObjFactory.Helper.baseTID(lhs);
        }

        /**
         * THE DECLARED TYPE A NAME NAMES WHERE A SCOPE IS (review, 2026-12-30), as a scope reads a name: of the big uris
         * the machine gives its small uri ({@link InstSet#redirects}), those in a namespace that encloses the scope (a big
         * uri's path but its last segment is a prefix of the scope's path), the deepest, so knows at a
         * /tp3/modern/person/prop is /tp3/modern/knows, at a /tp3/grateful/song/prop no type, as /tp3/modern does not
         * enclose it, and str at a /tp3/modern/person/prop none, as /m does not. A name written in full is its own big uri
         * where the machine has a small uri for it, so a data address names no type and is never read. Null where no
         * declared type is found.
         *
         * @param name  a type's name, short ({@code knows}) or in full ({@code /tp3/modern/knows})
         * @param scope the type id the name is read where, its namespaces enclosing it
         * @return the declared type's vid, or null
         */
        public static fURI namedType(final fURI name, final fURI scope) {
            final fURI written = name.one().basePath();
            final InstSet names = Machine.current().instset();
            // a big uri the machine has a small uri for is written by it, so one written in full is its own big uri
            fURI big = written.isAbsolute() && !names.small(written).basePath().equals(written) ? written : null;
            final List<String> at = scope.path();
            int depth = -1;
            for (final fURI candidate : written.isAbsolute() ? List.<fURI>of() : names.redirects(written)) {
                final List<String> namespace = candidate.path().subList(0, Math.max(0, candidate.path().size() - 1));
                if (namespace.size() > depth && namespace.size() <= at.size()
                        && at.subList(0, namespace.size()).equals(namespace)) {
                    depth = namespace.size();
                    big = candidate;
                }
            }
            if (null == big)
                return null;
            final Obj declared = Machine.read(big);
            return declared.isType() ? (null == declared.vid() ? big : declared.vid()) : null;
        }

        /**
         * The arguments a call writes before the one at {@code index}, as the parser lays them, which that argument's
         * template reads: {@code (uri::T,${*0}::T)} types the second argument by the type the first one names.
         */
        private static Poly<?, ?> written(final Obj userInst, final int index) {
            if (!userInst.isObjInst() || !userInst.<Inst>as().args().isLst())
                return lst();
            final List<Obj> args = userInst.<Inst>as().args().lstValue();
            return lst(args.subList(0, Math.min(index, args.size())));
        }

        public static Inst bindGenerics(final Obj lhs, final Inst apiInst, final Obj userInst) {
            return bindGenerics(lhs, apiInst, userInst, new HashMap<>(), new HashMap<>());
        }

        /**
         * BIND A CALL AGAINST A DECLARATION, slot by slot: the one binding traversal of dispatch ({@code GenericBinder}), of a
         * code tested against a code pattern ({@link Code.Helper#bind}), and so of {@code update()} and the derivations.
         * An all-caps generic binds a TYPE into {@code generics}; an element carrying a value name binds what it matched
         * into {@code names} (Marko, 2026-11-08: names in any instruction), at any depth, a code argument's instructions
         * included. A name binds only a place the call holds (a value holds none), and a name or generic met twice
         * must meet what it bound.
         *
         * @return the declaration with its generics bound, or null when the call does not bind it
         */
        public static Inst bindGenerics(final Obj lhs, final Inst apiInst, final Obj userInst,
                                        final Map<fURI, fURI> generics, final Map<fURI, Obj> names) {
            return bindGenerics(lhs, apiInst, userInst, generics, names, null);
        }

        static Inst bindGenerics(final Obj lhs, final Inst apiInst, final Obj userInst, final Map<fURI, fURI> generics,
                                 final Map<fURI, Obj> names, final Set<fURI> conflicts) {
            final GraphittyLogger LOG = Graphitty.log(lhs);
            if (!Helper.named(names, apiInst, userInst, conflicts) ||
                    !Helper.coefficients(names, apiInst, userInst, conflicts)) return null;
            Inst apiInstTemp = apiInst;
            if (apiInstTemp.dom().typeId().one().isGeneric() && !lhs.isNoObj() &&
                    (lhs.type().c().within(apiInstTemp.dom().c()) ||
                            Helper.appliesPerObject(lhs.type(), apiInstTemp.dom()))) {
                // A GENERIC IS PINNED for the length of its binding: a dom naming one already bound (by this
                // signature's
                // other slots, or by an earlier candidate of a sequence) must be what it bound
                final fURI prior = generics.putIfAbsent(apiInstTemp.dom().typeId().one(), lhs.type().typeId().one());
                if (null != prior && !prior.generalizes(lhs.type().typeId().one())) return null;
                apiInstTemp = apiInstTemp.dom(lhs.type().c(apiInstTemp.dom().c()).as());
            }
            // A VARIABLE A LST BRACKET NAMES binds to the type of the lhs's indices its run claims, read the way the
            // bracket tests them (Lst.LstType.bindings): merge's A{*}<=lst[{**}A{*}] over order's lst[{*}int{*}] binds
            // A to int, so the objs it unrolls are typed (Marko, 2026-11-18). A contradiction binds nothing here: the
            // domain gate is what refuses it
            if (!lhs.isNoObj() && apiInstTemp.tid().hasDom() && apiInstTemp.tid().dom().hasPoly()) {
                final Map<fURI, fURI> indexed = Lst.Helper.bindings(lhs, apiInstTemp.tid().dom());
                if (null != indexed) indexed.forEach(generics::putIfAbsent);
            }
            if (apiInstTemp.rng().typeId().one().isGeneric() &&
                    generics.containsKey(apiInstTemp.rng().typeId().one())) {
                apiInstTemp =
                        apiInstTemp.rng(T(generics.get(apiInstTemp.rng().typeId().one()).c(apiInstTemp.rng().c())));
            }
            if (!apiInst.args().isEmpty()) if (apiInst.args().isRec()) {
                final Map<Obj, Obj> newArgs = new LinkedHashMap<>();
                for (final Map.Entry<Obj, Obj> kv : apiInst.args().recValue().entrySet()) {
                    Obj argD = kv.getValue();
                    //  Obj argS = userInst.isInst() ? userInst.<Inst>as().arg(kv.getKey().uriValue()) : userInst;
                    // if (argD.tid().one().isGeneric()) {
                    // final fURI lastBinding = generics.get(argD.tid().one());
                    //   if (null != lastBinding && !argS.tid().one().matches(lastBinding))
                    //  LOG.debug("existing generic doesn't match current usage: [{{m}}generic{{/m}}] %s
                    // [{{m}}past{{/m}}] %s [{{m}}present{{/m}}] %s", argS.tid(), lastBinding, argD.tid());
                    // generics.computeIfAbsent(argD.tid().one(), k -> argS.tid().one()); // beware of int[0]
                    // yielding noobj across all bindings
                    // }
                        /* if (argD.isInst()) {
                            argD = Helpers.bindGenerics(lhs, argD.<Inst>as(), argS);
                        } else if (argD.tid().one().isGeneric()) {
                            argD = argD.tid(generics.getOrDefault(argD.tid().one(), argS.tid())).c(argD.c());
                        }*/
                    newArgs.put(kv.getKey(), argD);
                }
                apiInstTemp = apiInstTemp.args(rec(newArgs));
            } else if (apiInst.args().isLst()) {
                final List<Obj> resolvedArgs = new ArrayList<>();
                for (int i = 0; i < apiInst.args().count(); i++) {
                    Obj apiArg = apiInst.arg(i);
                    Obj userArg = userInst.isObjInst() ? userInst.<Inst>as().arg(i) : userInst;
                    // A TYPE AN ARGUMENT'S TEMPLATE COMPUTES (Marko, 2026-12-30) reads the arguments before it:
                    // (uri::T, ${*0}::T) takes a second argument of the type the first one names
                    if (apiArg.isType() && apiArg.tid().hasTemplates()) {
                        final fURI computed = Helper.computedType(apiArg.tid(), lhs, Helper.written(userInst, i));
                        apiArg = T((null == computed ? ALL : computed).c(apiArg.c()));
                    }
                    // a name binds what the call holds in its place, and a call that is no instruction holds no
                    // places:
                    // mult(neg(#::T@b)) against mult(2) leaves b unbound, never bound to the 2
                    if (userInst.isObjInst() && !Helper.named(names, apiArg, userArg, conflicts)) return null;
                    if (!acceptsDeclarationArgument(apiInst, apiArg, userArg)) return null;
                    if (apiArg.isType() && TYPE_TID.equals(apiArg.tid().basePath()) && userArg.isType() && apiArg.tid().hasPoly()) {
                        final fURI variable = fURI.Singleton.f(apiArg.tid().poly().getFirst());
                        if (variable.isGeneric()) {
                            final fURI binding = generics.computeIfAbsent(variable, k -> userArg.vidOrTid());
                            apiArg = T(apiArg.tid().poly(binding));
                        }
                    }
                    if (apiArg.typeId().isGeneric()) {
                        final fURI lastBinding = generics.get(apiArg.typeId().one());
                        if (null != lastBinding && !userArg.typeId().test(lastBinding)) LOG.debug(
                                "existing generic doesn't match current usage: [{{m}}generic{{/m}}] %s [{{m}}past{{/m}}] %s [{{m}}present{{/m}}] %s",
                                userArg.tid(), lastBinding, apiArg.tid());
                        if (!userArg.isObjCall()) // TODO: can this be more specialized (currently necessary for when
                            // arg is a call and we want the result of the call to be the binding,
                            // not the call itself
                            generics.computeIfAbsent(apiArg.typeId().one(),
                                                     k -> userArg.typeId().one()); // beware of int[0] yielding noobj across all bindings
                    }
                    if (apiArg.isObjInst()) { // todo: isCall()?
                        // a nested instruction is part of the same signature, so its generics and names are the
                        // same variables
                        apiArg = Helper.bindGenerics(lhs, apiArg.asInst(), userArg, generics, names, conflicts);
                    } else if (apiArg.isCode() && userArg.isCall()) {
                        // so is a code argument, instruction by instruction, traversed for its names and generics;
                        // each
                        // instruction's lhs is the one before it, never the call's, so none binds a domain. Like a
                        // nested instruction, it refuses nothing: a declared spec such as is's
                        // isa(bool::T).else(false)
                        // is traversed against the caller's eq(10) and binds nothing, which is no refusal
                        final List<Inst> userInsts = userArg.asCall().insts();
                        for (int k = 0; k < Math.min(apiArg.asCode().insts().size(), userInsts.size()); k++)
                            Helper.bindGenerics(noobj(), apiArg.asCode().inst(k), userInsts.get(k), generics, names,
                                                conflicts);
                    } else {
                        if (apiArg.typeId().one().isGeneric()) {
                            // A BOUND GENERIC IS ENFORCED. Its binding is written into the argument as the
                            // declaration
                            // int::T@A ("A is int"), but the generic NAME still matches anything, so the user's
                            // argument
                            // is tested against what the binding names. A call is exempt (resolveArgs compiles it
                            // later,
                            // so its result is not known here), and a type argument binds by its name, compared
                            // below.
                            final fURI binding = generics.get(apiArg.typeId().one());
                            if (null != binding && !userArg.isObjCall() && !userArg.isType() &&
                                    !userArg.typeId().one().isGeneric() && !userArg.test(T(binding.c(apiArg.c()))))
                                return null;
                            apiArg = apiArg.tid(generics.getOrDefault(apiArg.typeId().one(), userArg.typeId()))
                                    .c(apiArg.c());
                        }
                        // A TYPE-NAMED ARGUMENT IS COMPARED AS A TYPE: when both the declared argument and the
                        // caller's argument are TYPES (`as(rec::T)`), the same type NAME is the same request —
                        // object identity is too strict, since an instset constructed a second time re-registers
                        // its types (AbstractInstSetTest builds one per test) and the registered contracts then
                        // hold the earlier Type objects. Otherwise the ordinary test decides.
                        // A TYPE-NAMED ARGUMENT IS COMPARED AS A TYPE: when both the declared argument and the
                        // caller's argument are TYPES (`as(rec::T)`), the same type NAME is the same request --
                        // object identity is too strict, since an instset constructed a second time re-registers
                        // its types (AbstractInstSetTest builds one per test) and the registered contracts then
                        // hold the earlier Type objects. Otherwise the ordinary test decides.
                        final boolean sameTypeName = apiArg.isType() && userArg.isType() &&
                                Obj.Helper.specificTypeId(userArg).basePath()
                                        .equals(Obj.Helper.specificTypeId(apiArg).basePath());
                        if (null != apiArg && !apiArg.isObjCall() && !userArg.typeId().one().isGeneric() &&
                                !sameTypeName && !acceptsArgument(apiArg, userArg)) {
                            // TODO: isClessGeneric() and cLess.isGeneric() behave differently
                            return null;
                        }
                    }
                    resolvedArgs.add(apiArg);
                }
                apiInstTemp = apiInstTemp.args(lst(resolvedArgs));
            }

            if (apiInstTemp.rng().typeId().one().isGeneric()) {
                apiInstTemp = apiInstTemp.rng(
                        T(generics.getOrDefault(apiInstTemp.rng().typeId().one(), userInst.rng().typeId())
                                  .c(apiInstTemp.rng().c())));
            }
            // A VARIABLE INSIDE A LST RANGE is the variable outside it (Lst.LstType.bound): order's lst[{*}A{*}] over
            // an int stream answers lst[{*}int{*}], so the instruction after it reads the index type, not an open A
            if (apiInstTemp.tid().hasRng() && apiInstTemp.tid().rng().hasPoly()) {
                final fURI range = Lst.Helper.bound(apiInstTemp.tid().rng(), generics);
                if (range != apiInstTemp.tid().rng()) apiInstTemp = apiInstTemp.rng(T(range));
            }
            ///  hail mary
            if (apiInstTemp.dom().typeId().one().isGeneric() || apiInstTemp.dom().typeId().one().equals(ALL)) {
                // a zero lhs binds nothing (the first branch above refuses it too): binding here would mint a noobj
                // type present once, which nothing inhabits, so the generic stays open for the runtime lhs to bind.
                // the call's own ?rng<=dom hints still apply
                if (!lhs.isNoObj()) apiInstTemp = apiInstTemp.dom(lhs.type().c(apiInstTemp.dom().c()).as());
                apiInstTemp = apiInstTemp.tid(Helper.apiOrUser(apiInstTemp.typeId(), userInst.typeId(), generics));
            }
            // Bind the bracket from the same variables as the endpoints. A type argument can
            // carry the variable one level deeper, as in type[B].
            if (!generics.isEmpty() && apiInstTemp.tid().hasArgs()) {
                final fURI signature = Lst.Helper.bound(apiInstTemp.tid(), generics);
                final fURI bound = signature.poly().stream().anyMatch(slot -> slot.contains("["))
                        ? signature.args(signature.args().stream().map(slot -> Lst.Helper.bound(slot, generics)).toList())
                        : signature;
                if (!bound.equals(apiInstTemp.tid())) apiInstTemp = apiInstTemp.tid(bound);
            }
            LOG.trace("generic specification mapped %s => %s to %s via %s", lhs, userInst, apiInstTemp, apiInst);
            return apiInstTemp;
        }

        private static fURI apiOrUser(final fURI apiInstTid, final fURI userInstTid, final Map<fURI, fURI> bindings) {
            fURI result = apiInstTid;
            if (userInstTid.hasDom()) {
                if (apiInstTid.dom().one().isGeneric()) bindings.put(apiInstTid.dom().one(), userInstTid.dom().one());
                result = result.dom(userInstTid.dom());

            } else if (apiInstTid.dom().one().isGeneric()) {
                result = result.dom(
                        bindings.getOrDefault(apiInstTid.dom().one(), apiInstTid.dom()).c(apiInstTid.dom().c()));
            }
            /// /////
            if (userInstTid.hasRng()) {
                if (apiInstTid.rng().one().isGeneric()) bindings.put(apiInstTid.rng().one(), userInstTid.rng().one());
                result = result.rng(userInstTid.rng());

            } else if (apiInstTid.rng().one().isGeneric()) {
                result = result.rng(
                        bindings.getOrDefault(apiInstTid.rng().one(), apiInstTid.rng()).c(apiInstTid.rng().c()));
            } else if (result.dom().one().isGeneric()) {
                result = result.dom(bindings.getOrDefault(result.dom().one(), result.dom()).c(result.dom().c()));
            }
            return result;
        }

        /**
         * The projection API of an inst as a rec — what a bare {@code inst>>} yields. This is
         * the structure an as-graph edge record mirrors, so {@code edge>>rng} and {@code edge>>inst>>rng}
         * agree.
         */
        public static Obj descriptor(final Obj inst) {
            return rec(uri(DOM), inst.dom(), uri(RNG), inst.rng(), uri(ARGS), inst.asInst().args(), uri(TID),
                       uri(inst.tid()), uri(VID), null == inst.vid() ? noobj() : uri(inst.vid()));
        }

        /**
         * One field of {@link #descriptor(Obj)}, selected by an rshift key ({@code inst>>rng}). A
         * noobj key yields the whole descriptor and an unknown key yields noobj — {@code >>} is a
         * projection, not an assertion, so a bad key must not throw.
         */
        public static Obj project(final Obj inst, final Obj key) {
            if (null == key || key.isNoObj()) return descriptor(inst);
            if (!key.isUri()) return noobj();
            return switch (key.uriValue().name()) {
                case DOM -> inst.dom();
                case RNG -> inst.rng();
                case ARGS -> inst.asInst().args();
                case TID -> uri(inst.tid());
                case VID -> null == inst.vid() ? noobj() : uri(inst.vid());
                default -> noobj();
            };
        }
    }

    /**
     * HOW AN ALIGNED INSTRUCTION MEETS ITS OPERANDS ({@link Law#align}, Marko, 2026-12-31): the argument positions
     * declared with its domain, each taken into the lhs's type as it is bound ({@link Helper#align}), and what a call
     * returns when an operand there never meets the lhs. An order relation returns false, a relation that orders
     * nothing (equality) is handed the operand as it is, and an operation fails.
     */
    record Alignment(int operands, Apart apart) {

        public enum Apart {
            FALSE, AS_IS, FAIL
        }

        /**
         * the alignment of a contract declared over {@code dom} to {@code rng} with {@code args}, ordering when it is
         * one of its carrier's comparisons ({@link Law#poset}); null when no argument is declared with the domain
         */
        public static Alignment of(final fURI dom, final fURI rng, final Poly<?, ?> args, final boolean orders) {
            if (null == dom || null == args || !args.isLst())
                return null;
            final List<Obj> declared = args.lstValue();
            int operands = 0;
            for (int i = 0; i < declared.size() && i < Integer.SIZE; i++) {
                final Obj arg = declared.get(i);
                final fURI type = arg.isType() ? arg.asType().vidOrTid() : Obj.Helper.specificTypeId(arg);
                if (null != type && type.basePath().equals(dom.basePath()))
                    operands |= 1 << i;
            }
            if (0 == operands)
                return null;
            return new Alignment(operands, orders ? Apart.FALSE :
                    null != rng && BOOL_TID.basePath().equals(rng.basePath()) ? Apart.AS_IS : Apart.FAIL);
        }

        /**
         * whether the argument at {@code position} is declared with the domain
         */
        public boolean aligns(final int position) {
            return position < Integer.SIZE && 0 != (this.operands & 1 << position);
        }

        /**
         * the operand bound at an aligned position, in the lhs's type: an operation's operand is one obj, as the stream
         * has the count (Marko, 2026-12-26: {@code 2.5.plus({2}1.5)} is 4.0), and a relation's lhs counts within its
         * operand's count, as {@link Helper#comparable} asks. A type, a call or a caught fail handed as an argument is
         * no value of the carrier, so it is apart. Null when the call returns false; an apart operation's operand fails
         * it.
         */
        public Obj align(final Obj lhs, final Obj operand) {
            // an uncaught fail fails the call as it is (Processor.failedArg)
            if (operand.isFail() || lhs.isFail())
                return operand;
            final boolean operation = Apart.FAIL == this.apart;
            final Obj met;
            if (operand.isType() || operand.isObjCall() || operand.isCaughtFail())
                met = Helper.apart(operation, "%s is no value to meet %s", operand, lhs);
            else if (operation)
                met = Helper.align(lhs, operand.c().isOne() ? operand : operand.c(cInt.ONE()), true);
            else
                met = lhs.c().within(operand.c()) ? Helper.align(lhs, operand, false) : Helper.apart(false, null);
            if (!met.isFail())
                return met;
            return switch (this.apart) {
                case FALSE -> null;
                case AS_IS -> operand;
                case FAIL -> throw met.asFail().asException();
            };
        }
    }

    final class f implements BiFunction<Obj, Inst, Obj> {
        public static f UNKNOWN = null;
        final Object func;
        private final boolean bi;
        private final boolean appliesArgumentElements;
        private final Function<Inst, List<Obj>> appliedCodes;
        private final Alignment alignment;

        private f(final BiFunction<Obj, Inst, Obj> func, final boolean appliesArgumentElements,
                  final Function<Inst, List<Obj>> appliedCodes, final Alignment alignment) {
            this.bi = true;
            this.func = func;
            this.appliesArgumentElements = appliesArgumentElements;
            this.appliedCodes = appliedCodes;
            this.alignment = alignment;
        }

        /**
         * How the body's operands are taken into the lhs's type as they are bound, or null when they are not
         * ({@link Law#align}).
         */
        public Alignment alignment() {
            return this.alignment;
        }

        /**
         * The body applies each element of its list argument to the same lhs.
         */
        public boolean appliesArgumentElements() {
            return this.appliesArgumentElements;
        }

        /**
         * The codes the body applies to the lhs of a call, as a branch applies its members, or null when it declares
         * none: a call that states no domain takes the grain they admit ({@link Helper#grainOf}).
         */
        public Function<Inst, List<Obj>> appliedCodes() {
            return this.appliedCodes;
        }

        public boolean isLambda() {
            return !(this.func instanceof Obj);
        }

        private f(final Function<Obj, Obj> func) {
            this.bi = false;
            this.func = func;
            this.appliesArgumentElements = false;
            this.appliedCodes = null;
            this.alignment = null;
        }

        private f(final String func) {
            this.bi = false;
            this.func = ObjmtronSerializer.parse(func);
            this.appliesArgumentElements = false;
            this.appliedCodes = null;
            this.alignment = null;
        }

        public static f of(final BiFunction<Obj, Inst, Obj> func) {
            return of(func, false, null, null);
        }

        public static f of(final BiFunction<Obj, Inst, Obj> func, final boolean appliesArgumentElements,
                           final Function<Inst, List<Obj>> appliedCodes, final Alignment alignment) {
            return null == func ? null : new f(func, appliesArgumentElements, appliedCodes, alignment);
        }

        public static f of(final String func) {
            return null == func ? null : new f(func);
        }

        public static f of(final Function<Obj, Obj> func) {
            return null == func ? null : new f(func);
        }

        public Object func() {
            return this.func;
        }

        @Override
        public int hashCode() {
            return this.appliesArgumentElements ? Objects.hash(this.bi, this.func, true) : Objects.hash(this.bi, this.func);
        }

        @Override
        public boolean equals(final Object other) {
            return other != null && (other.hashCode() == this.hashCode());
        }

        public Obj apply(final Obj lhs, final Inst cinst) {
            return lhs.isFail() && !cinst.isCatch() ? lhs :
                    (this.bi ? ((BiFunction<Obj, Inst, Obj>) this.func).apply(lhs, cinst) :
                            ((Function<Obj, Obj>) this.func).apply(lhs));
        }

        @Override
        public String toString() {
            return this.func instanceof Obj ? this.func.toString() : "<j>";
        }
    }
}
