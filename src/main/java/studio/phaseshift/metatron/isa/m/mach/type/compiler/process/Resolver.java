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

import static studio.phaseshift.metatron.Tokens.BINDER;
import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.Tokens.SELECTOR;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.AT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.ISA_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.PURE_FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import static studio.phaseshift.metatron.Tokens.RESOLVER;

import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.Tuple.Pair;

/**
 * InstResolver — the resolution stage of {@code compiler::T}: lowers {@code code::T} to
 * {@code code::T} by threading the type through the instruction chain and resolving one inst at a
 * time. A resolver is a machine component ({@code resolver::T}); {@link Helper#resolveCode} owns
 * the threading algorithm, and the per-instruction work is delegated to a {@link Selector} (which
 * fetches and orders the candidates) and a {@link Binder} (which makes the chosen candidate
 * concrete or rejects it). The two are collaborators of the one stage, not stages themselves:
 * binding gates selection, so it runs inside the selector's candidate traversal. Any selector therefore
 * composes with any binder — {@code resolver::[selector=>specificity_selector::T,
 * binder=>generic_binder::T]}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Resolver extends Component, Compiler.Stage<Code> {

    @Override
    default Code apply(final Obj source, final Report report) {
        if (report == Report.NoopReport.INSTANCE) return Compiler.Stage.super.apply(source, report);
        return report.within(() -> ProcessCompiler.observe(RESOLVER, source, report, () -> this.apply(source)));
    }

    /**
     * Resolve {@code code} against {@code noobj} (the compile-time lhs — the element type threads
     * through the initial inst's own argument).
     *
     * @param code the code to resolve
     * @return the resolved code
     */
    @Override
    default Code apply(final Obj code) {
        return this.apply(noobj(), code.asCode());
    }

    default Code apply(final Obj lhs, final Code code) {
        // compile-once: already fully-resolved code skips the resolve traversal — but "resolved" is not
        // the whole precondition. The resolver is also what NUMBERS a chain: resolveCode marks each
        // inst with its position vid (selfVID), and the processor traversals a chain by that number
        // (Code.nextInst). A whole-chain rewriter (explain_analysis/profile_analysis) mints its
        // replacement with instC, whose lambda makes it read as resolved (Inst.isResolved == hasf)
        // while its vid is still null — so a bare `1.plus(2).explain()`, whose rewrite output is that
        // one inst, short-circuited here and reached the processor un-numbered:
        //   NullPointerException: Inst.vid() is null   (Code.nextInst -> StatefulMonad.next)
        // Requiring the numbering keeps the gate from accepting a chain the processor cannot traversal.
        if (code.isResolved(true) && Helper.isNumbered(code)) return code;
        final fURI typeId = Obj.Helper.specificTypeId(lhs);
        if (!typeId.isGeneric()) {
            final Resolver.Helper.ResolveKey key =
                    new Resolver.Helper.ResolveKey(code, typeId, this.selector(), this.binder());
            final Code cached = Resolver.Helper.RESOLVE_CACHE.get(key);
            if (cached != null) return cached;
            final Code resolved = Resolver.Helper.resolveCode(lhs, code, this);
            if (resolved.isResolved(true)) {
                if (Resolver.Helper.RESOLVE_CACHE.size() >= Resolver.Helper.RESOLVE_CACHE_MAX)
                    Resolver.Helper.RESOLVE_CACHE.clear();
                Resolver.Helper.RESOLVE_CACHE.putIfAbsent(key, resolved);
            }
            return resolved;
        }
        return Resolver.Helper.resolveCode(lhs, code, this);
    }

    default Selector selector() {
        return this.at(Helper.SELECTOR_KEY.clone()).orThrow("resolver has no selector: %s", this);
    }

    default Binder binder() {
        return this.at(Helper.BINDER_KEY.clone()).orThrow("resolver has no binder: %s", this);
    }

    public static class Helper {

        /**
         * WHETHER THE TYPE A STEP MEETS IS A RANGE A BOUND CONTRACT DECLARES (2026-12-28), bound by
         * {@link #resolveCode} around each step's resolution: such a stream's element is the type the contract names, so a
         * stream of monos it types ({@code uri{*}}, the uris a uri's >> returns) is met one obj at a time while it compiles
         * ({@link Inst.Helper#appliesPerObject}), where a stream a read types by the data it holds now is still left to run
         * time.
         */
        public static final ScopedValue<Boolean> DECLARED = ScopedValue.newInstance();

        private static final Obj SELECTOR_KEY = uri(SELECTOR);
        private static final Obj BINDER_KEY = uri(BINDER);

        private Helper() {
            // do nothing
        }

        // compile-once memo of nested-code resolution, keyed by (the instructions a code holds with its tid and vid, the
        // runtime lhs type id, and the selector and binder that resolve it): every machine owns its compiler, so one code
        // resolved by two machines is two entries
        public static final ConcurrentHashMap<ResolveKey, Code> RESOLVE_CACHE = new ConcurrentHashMap<>();
        public static final int RESOLVE_CACHE_MAX = 4096;

        /**
         * THE TYPE OF WHAT A FILTER PASSES, as the step after it resolves against it: what came in, or nothing, which ends
         * the chain, so the filter's range with its none dropped. An isa by a type passes only what satisfies the type,
         * so it passes the meet of what came in and the type (Marko, 2026-12-26: "isa(T) forces isa's rng to be T{?}";
         * Type.Helper.meet): a rec filtered by pet is a pet, a pet filtered by rec stays a pet, and what a filter by a
         * union passes is typed as it came. The filter itself keeps its declared range, so it is still read as a filter. A
         * step bound to the meet is not dispatched again at run time, so the meet holds every value the filter passes.
         */
        static Obj passed(final Obj in, final Inst filter) {
            final Obj passes = ISA_INST_TID.equals(filter.tid().basePath()) && filter.arg(0).isType()
                    ? Type.Helper.meet(in, filter.arg(0).asType())
                    : filter.rng();
            return passes.c(filter.tid().p().max());
        }

        /**
         * Whether every inst of {@code code} carries the position vid the resolver sets on it.
         * A null vid means the chain has not been through {@link #resolveCode} — a rewrite's freshly
         * minted insts are exactly that — and the processor traversals a chain by that number
         * ({@code Code.nextInst}), so such a chain must not be treated as compile-once.
         */
        public static boolean isNumbered(final Code code) {
            // NO TWO SHARE A NUMBER (2026-11-26): Code.nextInst finds an instruction by its vid, so a repeated vid
            // traversals
            // back to its first holder and the chain never ends. A rewrite that splices a compiled branch member into
            // the
            // chain brings the member's own numbers (start@<0>.plus@<0>.mult@<1>). No set: this runs on every resolve
            final List<Inst> insts = code.jvm();
            for (int i = 0; i < insts.size(); i++) {
                final fURI vid = insts.get(i).vid();
                if (null == vid) return false;
                for (int j = 0; j < i; j++) if (vid.equals(insts.get(j).vid())) return false;
            }
            return true;
        }

        /**
         * A CODE IS MEMOIZED BY THE INSTRUCTIONS IT HOLDS (Marko, 2026-12-24: the native plans run): a rewrite changes a
         * code in place ({@code selfJVM} swaps in its new instructions, the code object the same: DBRewriteBuilder's plans,
         * split_merge_*, pred_extract), so a key by the code object answered the chain branch_factor's typing probe had
         * resolved before the rewrite, and the plan never ran (e70959af9, 983f8083e). A hit is the same instructions, by
         * identity, in order, as the rewriter's typing memo keys its own, under the same tid and vid, which a resolution
         * keeps: a chain a rule changed is resolved again, and a code of the same instructions is answered the same
         * resolution, so the compile's resolve stage is answered the probe's. A branch member a rule rewrote in place is
         * not seen yet: the compile still holds the traversal it was (open: AbstractTbleSpaceTest.testABranchMembersPlanRuns).
         */
        public static final class ResolveKey {
            final List<Inst> insts;
            final fURI tid;
            final fURI vid;
            final fURI typeId;
            final Selector selector;
            final Binder binder;
            final int identity;

            ResolveKey(final Code code, final fURI typeId, final Selector selector, final Binder binder) {
                this.insts = List.copyOf(code.codeValue());
                this.tid = code.tid();
                this.vid = code.vid();
                this.typeId = typeId;
                this.selector = selector;
                this.binder = binder;
                int identity = 31 * System.identityHashCode(selector) + System.identityHashCode(binder);
                for (final Inst inst : this.insts)
                    identity = 31 * identity + System.identityHashCode(inst);
                this.identity = identity;
            }

            @Override
            public int hashCode() {
                return 31 * this.identity + this.typeId.hashCode();
            }

            @Override
            public boolean equals(final Object other) {
                return other instanceof ResolveKey k
                        && k.selector == this.selector
                        && k.binder == this.binder
                        && k.insts.size() == this.insts.size()
                        && IntStream.range(0, this.insts.size()).allMatch(i -> k.insts.get(i) == this.insts.get(i))
                        && Objects.equals(k.tid, this.tid)
                        && Objects.equals(k.vid, this.vid)
                        && k.typeId.equals(this.typeId);
            }
        }

        public static Inst getPolyAutoInst(final Poly<?, ?> poly, final Obj key) {
            final Obj slot = poly.atDirect(key);
            if (slot.isObjInst()) {
                if (slot.asInst().isInitial()) {
                    return slot.asInst();
                } else if (slot.isAuto()) {
                    return Obj.Helper.getAuto(slot)
                            .filter(Obj::isInst)
                            .orElse(noobj())
                            .as();
                }
            }
            return noobj();
        }

        /**
         * whether a form takes a stream an obj at a time, never whole: the run a coefficient floats through
         * ({@link Inst.Form#isFloatable}) and the typer, which retypes the one obj it is given. The form is the one
         * declared (as is a typer however its dom is bound), else the contract's structure, so a reducer or a gather takes
         * the stream whole
         */
        private static boolean perObj(final Inst.Form form) {
            return form.isFloatable() || Inst.Form.typer == form;
        }

        /**
         * THE LCD OF A STREAM OF SEVERAL TYPES, at the stream's coefficient, or null when the token is one type: what a
         * call that takes the stream an obj at a time meets (Marko, 2026-12-13: a mixed bag's element type is the lcd of
         * its terms). Each term is read for its type alone, never for its written count, which the token's own carries
         */
        private static Obj lcd(final Obj token) {
            if (!token.isType()) return null;
            final fURI sum = Obj.Helper.specificTypeId(token);
            if (!sum.hasBranches()) return null;
            return Type.Helper.findLCD(sum.branches().map(term -> T(term.cLess())).toList()).c(token.c());
        }

        /**
         * THE LCD'S BINDING STANDS WHERE EVERY MEMBER RESOLVES THE CALL TO IT (Marko, 2026-12-26: rule (i)). A bound call
         * is not dispatched again at run time, so the lcd's overload would stand in for one a member has of its own: a
         * stream of persons and softwares meets rec, and rec's describe would answer for a person, whose own describe is
         * more specific. Each member is resolved, and where one resolves the call to an instruction that runs another
         * function than the lcd's binding does (each registration holds its own), or to none, the call stays as written,
         * resolved at run time on the obj it is given.
         *
         * @param inst   the call as written
         * @param token  the sum of the stream's types
         * @param atLcd  the call bound against the sum's lcd
         * @param sel    the resolver's selector
         * @param binder the resolver's binder
         * @return the lcd's binding, or the call as written
         */
        private static Inst agreed(final Inst inst, final Obj token, final Inst atLcd, final Selector sel, final Binder binder) {
            if (!atLcd.hasf())
                return atLcd;
            // each member at the stream's coefficient, as the lcd is (lcd)
            return Obj.Helper.specificTypeId(token).branches()
                    .map(member -> inst.resolve(T(member.cLess()).c(token.c()), sel, binder))
                    .allMatch(member -> member.hasf() && atLcd.f() == member.f()) ? atLcd : inst;
        }

        /** A type can stand in for each receiver only if it cannot supply its own instruction. */
        private static boolean usesGlobalDispatch(final Obj input, final Call call) {
            Obj receiver = input;
            for (final Inst step : call.insts()) {
                if (!usesGlobalDispatch(receiver, step)) return false;
                receiver = step.rng();
            }
            return true;
        }

        private static boolean usesGlobalDispatch(final Obj input, final Inst step) {
            final fURI type = Obj.Helper.specificType(input).baseTypeID().one();
            if (Inst.Helper.MONO_BASES.contains(type.basePath())) return true;
            final fURI address = step.tid().basePath();
            return LST_TID.equals(type) && !address.hasPattern() && !address.isBranch()
                    && !address.path().isEmpty() && !CommonUtil.isInt(address.path().getFirst());
        }

        private static Inst prepareArgumentElements(final Inst inst, final Obj carrier, final boolean unseen) {
            if (unseen || !inst.hasf() || !inst.f().appliesArgumentElements() || inst.isBlocking()
                    || inst.isBatching() || !inst.tid().s().isOne()
                    || Obj.Helper.specificTypeId(carrier).hasBranches())
                return inst;
            final Obj argument = inst.arg(0);
            final List<Obj> slots = Inst.Helper.argumentElements(argument);
            if (slots.isEmpty()) return inst;
            final Obj input;
            if (carrier.c().isOne()) input = carrier;
            else if (Inst.Helper.appliesPerObject(carrier, inst.dom())) input = carrier.c(cInt.ONE());
            else return inst;
            final List<Obj> prepared = slots.stream().map(slot -> {
                if (!slot.isObjCall() || slot.isResolved(true) || (argument.isRel() && slot.isAuto())
                        || !usesGlobalDispatch(input, slot.asCall().insts().getFirst())) return slot;
                final Obj resolved = slot.resolve(input);
                return resolved.isObjCall() && resolved.isResolved(true) && usesGlobalDispatch(input, resolved.asCall())
                        ? resolved : slot;
            }).toList();
            if (slots.equals(prepared)) return inst;
            final Obj preparedArgument = argument.isRel()
                    ? argument.jvm(Pair.with(prepared.getFirst(), prepared.getLast()))
                    : argument.jvm(prepared);
            return inst.args(lst(preparedArgument));
        }

        /**
         * Resolve a full instruction chain — threads the output type of each instruction as the
         * input type of the next via {@code Inst.resolve(Obj, Selector, Binder)}, selecting and
         * binding each inst with {@code sel} and {@code binder}. An inst that resolves without a
         * dom stays unresolved (resolved again at runtime); a filter's {0,1} wing is dropped for
         * compile-time typing only.
         *
         * @param lhs      the compile-time lhs ({@code noobj()} at the machine level)
         * @param code     the code to resolve
         * @param resolver the resolver for this stage
         * @return the resolved (or semi-resolved) code
         */
        public static Code resolveCode(final Obj lhs, final Code code, final Resolver resolver) {
            final Selector sel = resolver.selector();
            final Binder binder = resolver.binder();
            final GraphittyLogger LOG = Graphitty.log(Resolver.class);
            Obj token = lhs.isType() ? lhs : lhs.type();
            final List<Inst> resolvedCode = new ArrayList<>();
            boolean fullResolution = true;
            // A STEP THE COMPILER COULD NOT BIND TYPES NOTHING AFTER IT (Marko, 2026-12-09): its output is unknown, #,
            // which every domain admits, so the overloads of a base domain tied and the first registered was bound, and
            // run time never chose again for the object it was given ((created::(marko=>lop)).conv().conv() ran uri's conv)
            boolean unbound = false;
            // A STREAM A BOUND CONTRACT'S RANGE TYPES NAMES ITS ELEMENT (Marko, 2026-12-28: "it needs to compile to a set
            // instruction"): the step after it binds the contract that element selects, once, where the uris a >> returned
            // each ran the selector again. A range a read states, typed by the data it holds now, is not one, nor is an
            // initial step's, its seed, nor a move's or a cut's: what follows a step that changes the machine compiles
            // where it is received, where a name it reads may be another. A contract whose range is a type variable hands on the
            // type it met, so its range is declared only where that type was (*x.dedup() hands on what the read typed)
            // (DECLARED)
            boolean declared = false;
            int i = 0;
            for (final Inst inst : code.insts()) {
                final Obj before = token;
                final int added = resolvedCode.size();
                final boolean declaredIn = declared;
                declared = false;
                try {
                    // A SUM NAMES NO ONE MEMBER (Marko, 2026-12-13): a stream of several types ({1,'a'} is int + str) meets
                    // a call that takes it an obj at a time as the lcd of its terms, which is what a bound dom reads. Bound
                    // against the sum, one term's overload was chosen for every member, and each member of another term
                    // failed its domain ({1,2.5}.plus(1) answered 2 and a fail, 2026-12-26). Met as the lcd, a generic
                    // overload binds, and an operation whose overloads each take one term is left to run time, where each
                    // member takes its own. A reducer gathers the stream whole and is bound against the sum as before. A
                    // call takes the form of its binding at the lcd where it binds there: bound against the sum, its dom
                    // is the sum, which counts each of its branches ({car,pet} is two), so a call taken an obj at a time
                    // read as one taking a pair, and the sum bound an overload of any obj where a pet has its own. The
                    // lcd's binding stands only where every member resolves the call to it (Helper.agreed, Marko
                    // 2026-12-26: rule (i))
                    final Obj lcd = Helper.lcd(token);
                    final Obj meeting = token;
                    final Inst gathered = ScopedValue.where(DECLARED, declaredIn).call(() -> inst.resolve(meeting, sel, binder));
                    final Inst atLcd = null == lcd ? null : inst.resolve(lcd, sel, binder);
                    final boolean perMember = null != lcd && Helper.perObj((atLcd.hasf() ? atLcd : gathered).form());
                    final Obj meets = perMember ? lcd : token;
                    // a cast with no written domain waits for its members (below), so its members are not resolved here
                    final boolean cast = !inst.hasf() && !inst.hasDom() && AS_INST_TID.equals(inst.tid().basePath());
                    final Inst bound = !perMember ? gathered : cast ? atLcd : Helper.agreed(inst, token, atLcd, sel, binder);
                    // A RANGE THE CALLER WRITES IS FOR WHAT THE CALL MEETS TO READ (Marko, 2026-12-15): bound against
                    // a type the compiler cannot see (a step it could not bind before it, or #), an overload of a named
                    // or base domain is a guess whose own range would stand in for the written one, so the call stays
                    // for run time, where a bundle reads it as written (FiberedRec.Helper.written). A reducer gathers
                    // its stream here or never, and a domain of # or a generic binds as before (2026-12-09)
                    final boolean unseen = unbound || meets.isType()
                            && (ALL.equals(Obj.Helper.specificTypeId(meets).basePath()) || meets.asType().isGeneric());
                    if (unseen && bound.hasf() && !bound.isBatching() && null != FiberedRec.Helper.written(inst)
                            && !bound.dom().isGeneric()
                            && !ALL.equals(Obj.Helper.specificTypeId(bound.dom()).basePath())) {
                        resolvedCode.add(inst.clone().selfVID(f(i++)).as());
                        token = inst.rng();
                        fullResolution = false;
                        continue;
                    }
                    // A CALL A BUNDLE'S TYPE BINDS THROUGH ONE OF ITS FIBERS COMPILES TO THE LIFT OF THE CALL
                    // (FiberedRec):
                    // left bound, one fiber's overload would be offered to every fiber. An unbound call stays for run
                    // time
                    final Inst liftedInst =
                            bound.hasf() ? FiberedRec.Helper.resolve(token.asType(), bound, inst) : bound;
                    final Inst resolvedInst = prepareArgumentElements(liftedInst, token, unseen);
                    // A LIFT IS TYPED BY THE BUNDLE IT LIFTS ON (Marko, 2026-12-15): its instruction takes any obj, so
                    // the type it answers on this bundle's type is the compiler's alone, and the call after it resolves
                    // against that. A {?} answer drops its 0 wing for the next step as a filter's does
                    final Type lifted = liftedInst != bound && liftedInst.hasf()
                            ? FiberedRec.Helper.range(token.asType(), inst) : null;
                    // A CAST ON A STREAM OF SEVERAL TYPES IS LEFT TO ITS MEMBERS AND ANSWERS ITS TARGET (2026-12-26):
                    // each member needs its own converter ('12' and 3 to an int), and what comes out is the target at
                    // the stream's count, which types the step after it. Typed by the sum instead, a reducer after it
                    // bound one term's overload ({1,'a',2}.as(str::T).sum() took int's sum and failed on the cast's
                    // strs). A target no type names types nothing after it, as a step left unbound does
                    if (perMember && cast) {
                        resolvedCode.add(inst.clone().selfVID(f(i++)).as());
                        fullResolution = false;
                        final Obj target = inst.arg(0);
                        final cInt count = token.c();
                        token = target.isType() ? target.c(c -> c.mult(count)) : inst.rng();
                        unbound = !target.isType();
                        continue;
                    }
                    // After an unbound step a base-domain overload is a guess. A cast with no written domain must
                    // also wait: its generic fallback can hide the converter for the actual input, e.g. bytes to str.
                    if (unbound && resolvedInst.hasf() && !resolvedInst.isBatching()
                            && ((resolvedInst.dom().isBaseType() && !resolvedInst.dom().isRootType() && !resolvedInst.dom().isGeneric())
                            || cast)) {
                        resolvedCode.add(inst.clone().selfVID(f(i++)).as());
                        fullResolution = false;
                        continue;
                    }
                    // An overloaded map can acquire the provisional domain # from the preceding
                    // step while still lacking a function. Retry the original call on the runtime value.
                    if (!resolvedInst.hasDom() || (!resolvedInst.hasf() && !inst.hasDom()
                            && resolvedInst.dom().typeId().basePath().equals(ALL) && !resolvedInst.isBatching())) {
                        resolvedCode.add(inst.clone().selfVID(f(i)).as());
                        // A deferred call can change type (e.g. dom() maps a network record to URI keys).
                        // Its range defaults to # when the call supplies no hint.
                        token = inst.rng();
                    } else {
                        // A BRANCH'S OWN MEMBERS COMPILE WITH IT (Marko, 2026-11-25): a positional member of a branch
                        // that
                        // is no layout runs here, so it is resolved against the carrier flowing in and held in the
                        // branch's
                        // args, and route runs it as compiled rather than compiling it again for every obj. A keyed or
                        // a
                        // laid-out member runs where its place is, so it compiles there (ed27688a1). The carrier must
                        // be
                        // the type of each obj a member is fed, which holds for a branch that feeds its members one obj
                        // at
                        // a time, once: a batching branch feeds them a bag, a spanned one feeds its later runs its own
                        // output, and a stream of two types ({2,'ab'} carries </m/{int,str}>::T) has no one type. A
                        // member
                        // is held compiled only when the carrier resolves it whole and it reads no traversed path (its
                        // path
                        // starts at Code.apply's start(lhs), a step the compiled member never takes); any other member
                        // is
                        // held as written and compiles per obj, as before
                        final Obj carrier = token;
                        final List<Obj> members =
                                BRANCH_INST_TID.equals(inst.tid().basePath())
                                        && resolvedInst.args().isLst()
                                        && !resolvedInst.isBatching()
                                        && resolvedInst.tid().s().isOne()
                                        && !carrier.tid().hasBranches()
                                        && resolvedInst.args().lstValue().stream()
                                        .anyMatch(member -> member.isCode()
                                                && 1
                                                < member.asCode()
                                                .insts()
                                                .size())
                                        && !BranchInst.isLayout(resolvedInst)
                                        ? resolvedInst.args().lstValue()
                                        : List.of();
                        final List<Obj> compiledMembers = members.stream()
                                .map(member -> {
                                    if (!member.isCode()
                                            || 2 > member.asCode().insts().size()) return member;
                                    final Code compiledMember = resolver.apply(carrier, member.asCode());
                                    return compiledMember.isResolved(true) && !Code.Helper.computesPath(compiledMember)
                                            ? compiledMember
                                            : member;
                                })
                                .toList();
                        // the args are rebuilt only when a member compiled: an untouched branch keeps its own args poly
                        final Inst compiled = IntStream.range(0, members.size())
                                .allMatch(k -> members.get(k) == compiledMembers.get(k))
                                ? resolvedInst
                                : resolvedInst.args(lst(compiledMembers));
                        resolvedCode.add(compiled.clone().selfVID(f(i)).as());
                        // A filter's rng is X{0,1} ("one-or-none": emit the object or ∅). Threading that
                        // {0,1} into the next inst makes a map's dom X{1,1} fail to match, but the ∅ branch
                        // can never reach the map — a filter that emits ∅ short-circuits the chain. So drop
                        // the 0 wing ({0,n} → {n,n}) for compile-time typing only, leaving rng() itself maybe
                        // so isFilter()/isPredicate()/gather-classification still read the filter cardinality.
                        // LANDMINE, MIXED STREAMS (2026-12-15): a call bound on a guess hands its overload's range on.
                        // A stream of several types is typed # (start(<human>,<ninja>) is #{*}), the fallback in
                        // Inst#resolve binds a call against # to a definition it cannot check (hurt's only one, the
                        // ninja's), and this rng then types the call after it as if every member answered it. A bundle
                        // lifts that guess and answers itself, so greet binds the ninja's overload too, and the human,
                        // lifted again, answers its ninja's 'hai' rather than its own 'hello'
                        // (FiberedRecTest.testWhereTheLiftDoesNotReachYet). A lane ships that stated range, where
                        // FiberedRec.Helper.written reads it as written. The cure, a step bound on a guess typing
                        // nothing after it (as a step left unbound does), defers every call that follows # to run time
                        token = null != lifted
                                ? (lifted.c().isMaybe() ? lifted.c(lifted.c().max()) : lifted)
                                : resolvedInst.isFilter()
                                ? Helper.passed(before, resolvedInst)
                                : resolvedInst.rng();
                        final fURI operation = resolvedInst.tid().basePath();
                        // a nomadic step is known by its operation, as the nomadic extractor knows it: a generic move bound to
                        // an int states the int in its tid, where its claim is published at the bare operation
                        declared = null == lifted && resolvedInst.hasf() && !resolvedInst.isInitial()
                                && !FROM_INST_TID.equals(operation) && !AT_INST_TID.equals(operation)
                                && !PURE_FROM_INST_TID.equals(operation)
                                && Law.Helper.claimants(Law.nomadic).stream().noneMatch(term -> operation.equals(term.tid().basePath()));
                        if (declared && !declaredIn) {
                            // the contract dispatch selects for the type the step met hands that type on where it declares
                            // a type variable for its range (dedup's A{*}), as a step no contract is found for does
                            final Inst contract = before.isType() ? Typer.Helper.deduceTypeInst(before.asType(), operation) : null;
                            declared = null != contract && !contract.rng().isGeneric();
                        }
                        if (resolvedInst.isInitial()
                                && !resolvedInst.hasRng()
                                && resolvedInst.tid().basePath().equals(START_INST_TID)) {
                            LOG.trace("  {{g}}==>{{/g}} marking {{y}}initial{{/y}} at %s", resolvedInst);
                            token = resolvedInst.arg(0).isType()
                                    ? resolvedInst.arg(0)
                                    : resolvedInst.arg(0).type();
                        }
                    }
                    // A SPAN TYPES ITS RUNS (Marko, 2026-11-15), never span × point copies: c() counts a value's
                    // copies,
                    // while a run of a one-to-one step emits one obj, at the step's point. The zero-step run is the lhs
                    // as
                    // it came and a backward run is a run of the converse, so {10}plus(4) types one int, {2,3}plus(1)
                    // two,
                    // and {?}plus(1) the lhs and one more. A step whose type changes between runs is resolved once per
                    // run
                    // type, until the runs' common type stops changing. A CALL RESOLVED TO NOOBJ IS COUNTED AS WRITTEN
                    // (2026-12-27): the compiler keeps such a call as written (a bundle's hurt?human<=(2), whose fiber
                    // takes the call when it runs), and counted by noobj's zero point, the step after it met a type of no
                    // obj, which every domain admits, and bound an overload on a guess: an rshift bound uri's contract for
                    // a human, and the argument of is(test(uri::T)) after a uri step left as written took int's test,
                    // which failed when it ran. The run's span and point are the written call's
                    final Inst counted = resolvedInst.isNoObj() ? inst : resolvedInst;
                    final cInt span = counted.tid().s();
                    if (span.isOne() || null == span.min()) token = token.c(c -> c.mult(counted.c()));
                    else {
                        final boolean zero = span.min() <= 0 && (null == span.max() || span.max() >= 0);
                        Type met = span.min() <= 0 ? before.c(cInt.ONE()).asType() : null;
                        // A BACKWARD RUN IS A RUN OF THE STEP'S CONVERSE (Inst.Helper.runs), typed by what the converse
                        // returns on the lhs: the lhs's type where the step takes a type to itself (plus, out), an edge
                        // where outV takes one to a vertex. A step that declares none has no backward run, and its limbo
                        // keeps the lhs's type
                        if (span.min() < 0) {
                            final Inst step = inst.tid(inst.tid().s(null).cLess());
                            final fURI converse = Inst.Helper.converse(step.hasf() ? step : step.resolve(before, sel, binder), step);
                            if (null != converse) {
                                final Type back = instB(Inst.Helper.operationTid(converse), step.args())
                                        .resolve(before, sel, binder).rng().c(cInt.ONE()).asType();
                                met = zero ? Type.Helper.findLCD(List.of(met, back)) : back;
                            }
                        }
                        Obj run = token;
                        for (long k = 1; null == span.max() || k <= span.max(); k++) {
                            final Type joined = null == met
                                    ? run.c(cInt.ONE()).asType()
                                    : Type.Helper.findLCD(
                                    List.of(met, run.c(cInt.ONE()).asType()));
                            if (joined.equals(met)) break;
                            met = joined;
                            if (!resolvedInst.hasDom() || (null != span.max() && k == span.max())) break;
                            final Inst again = inst.resolve(run, sel, binder);
                            if (!again.hasDom()) break;
                            run = again.isFilter()
                                    ? Helper.passed(run, again)
                                    : again.rng();
                        }
                        final cInt runs = null == span.max()
                                ? cInt.MAYBESOME()
                                : cInt.of(span.max() - span.min() + (zero ? 0L : 1L));
                        token = met.c(runs.mult(counted.tid().p()).plus(zero ? before.c() : cInt.ZERO()));
                    }
                    unbound = (!resolvedInst.hasf() && !inst.hasRng() && !resolvedInst.isInitial())
                            || (unbound && token.isType() && token.asType().isRootType());
                } catch (final Exception e) {
                    // A STEP IS LEFT FOR RUN TIME ONCE (review, 2026-12-28): a failure past the step's binding (a backward
                    // run typed by a converse whose binding is refused) drops what the step added here, so the step stands
                    // once at its position, by which Code.nextInst finds an instruction
                    resolvedCode.subList(added, resolvedCode.size()).clear();
                    resolvedCode.add(inst.clone().selfVID(f(i)).as());
                    LOG.debug("runtime resolution of %s required", inst);
                    fullResolution = false;
                }
                i++;
            }
            final Code resolved = code.jvm(resolvedCode);
            // the code is printed only when it is logged: its constants may be as large as a lst a span's copies share,
            // whose text is every letter it stands for
            if (LOG.logger().isDebugEnabled())
                LOG.debug(
                        "%s code:\n        [{{g}}COMPILED{{/g}}]\n%s",
                        fullResolution ? "{{g}}resolved{{/g}}" : "{{y}}semi-resolved{{/y}}",
                        ObjmtronSerializer.prettyPrintCode(resolved));
            return resolved;
        }
    }
}
