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

import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.NOOBJ_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.UNION_INST_TID;


public class MType extends MObj implements Type {

    protected MType(final Tuple.Pair<Call, Call> jvm, final fURI tid, final fURI vid) {
        this(jvm, tid, vid, vid != null && !tid.equals(vid));
    }

    private MType(final Tuple.Pair<Call, Call> jvm, final fURI tid, final fURI vid, final boolean register) {
        super(jvm, tid.big(), null == vid ? null : vid.big());
        // Only a CANONICAL form (coefficient one) auto-registers. Resolving a coefficient variant
        // ({2}, {+}, {?*} ...) of an already-named type -- e.g. the resolver asking for
        // T(vid=nat{?*}) while scoping a `*nat` read -- must not overwrite the name's registration
        // with the variant, or every later read of the name answers with that variant's coefficient.
        // Types whose own coefficient is not one are still registered, but by the explicit write
        // (X -> Y) that defines them, not by construction. A SUM OF TYPES IS NO COEFFICIENT VARIANT (Marko,
        // 2026-12-26): a branched tid counts its terms ({a,b} counts 2), so <{a,b}>::T@ab registers at ab
        if (register && (this.tid().hasBranches() || this.c().isOne()) && Machine.loaded() && null != this.vid() && !this.vid().equals(this.tid()) /*(this.hasPredicate() || this.hasConstructor())*/ && !this.isBaseType() && !this.isGeneric() && !this.isPattern()) {
            // A TYPE OF SEVERAL NAMES IS REGISTERED UNDER EACH (Marko, 2026-12-26: "int::T@<{c,d}> ... its an integer
            // that has two names. c and d. Thats: int::T@c int::T@d"; rec::T@<{software,person}> is "a shorthand"): a
            // branched vid is unrolled into the type at each name, built as that name alone builds it (its redirect,
            // its redefinition check, its memo, a generic name binding nothing), so no sum is stored as a key
            if (this.vid().hasBranches())
                this.vid().branches().forEach(name -> T(this.jvm(), this.tid(), name));
            else
                Machine.current().memory().write(this.vid(), this);
        }
    }

    public static Type T(final Tuple.Pair<Call, Call> jvm, final fURI tid, final fURI vid) {
        // A declaration carries executable bodies. Resolve it directly so a memoized signature cannot hide a changed body.
        if (jvm instanceof Tuple.Triplet<?, ?, ?> parts && !((List<?>) parts.get2()).isEmpty())
            return T0(tid, vid, jvm.get0(), jvm.get1(), (List<Inst>) parts.get2());
        return T(tid, vid, jvm.get0(), jvm.get1());
    }

    public static Type T(final fURI vid) {
        return T(null, vid, null, null);
    }

    public static Type T(final fURI vid, final Call predicate) {
        return T(null, vid, predicate, null);
    }

    /**
     * a memoized entry point to type resolution. equal raw arguments resolve
     * to the same cached type without a space read, until the type path is
     * written or the router rebinds -- see {@link TypeGraph}.
     */
    public static Type T(final fURI tid, final fURI vid, final Call predicate, final Call constructor) {
        // A TYPE IS NO LITERAL NOT YET CONSTRUCTED (Tokens.PROTO): a literal's type is read off its tid, mark and all
        // (Obj.type()), and the memo's key ignores the mark, so a type kept with it would give the mark to every later
        // read of that type
        if (null != tid && tid.isProto() || null != vid && vid.isProto())
            return T(null == tid ? null : tid.removeQ(PROTO), null == vid ? null : vid.removeQ(PROTO), predicate, constructor);
        if (null == BootLoader.ROOT_MACHINE)
            // class-init phase, before a machine exists to hold a graph: resolve directly (no memo)
            return T0(tid, vid, predicate, constructor);
        // NOTHING REFINES TO NOTHING. a {0} point, in the tid or in the vid, is the noobj type whatever
        // it is named: there is nothing in nothing to refine, so the set cannot get any smaller. a {0} span is not
        // nothing (Marko, 2026-11-17): {0}int::T is the filter run zero times, P⁰ = id, so it is a type. a constant,
        // answered before the memo -- it needs no cache entry, no watch and no invalidation. NOOBJ_TYPE is null only
        // while it is itself being built (TypeBuilder.create() resolves through here), and that one construction takes
        // the ordinary path.
        if (null != NOOBJ_TYPE && ((null != tid && tid.p().isZero()) || (null != vid && vid.p().isZero())))
            return NOOBJ_TYPE;
        // A UNION OF TYPES IS RESOLVED DIRECTLY (review, 2026-12-26): the memo's key compares the union's members as
        // types compare, by name (MType.equals), so a union a member of which a declaration widened since answered the
        // member as it was (a graph's V re-declared with a widened label kept the label's old type)
        if (null != predicate && predicate.isObjCall() && 1 == predicate.asCall().insts().size()
                && predicate.asCall().insts().getFirst().tid().basePath().equals(UNION_INST_TID))
            return T0(tid, vid, predicate, constructor);
        final TypeGraph.Key key = new TypeGraph.Key(tid, vid, predicate, constructor);
        return Machine.current().memory().typeGraph().memo(key, () -> T0(tid, vid, predicate, constructor));
    }

    /**
     * the names THIS thread is resolving through the registry right now -- the in-flight brake's state,
     * see the comment at the registry read in {@code T0}. per thread because the recursion it breaks is
     * a single call stack; two threads resolving the same name are independent and both read.
     */
    private static final ThreadLocal<Set<String>> RESOLVING = ThreadLocal.withInitial(LinkedHashSet::new);

    /**
     * REFUSE a defining request ({@code X::T[...]@name}) that differs from the registered type, or only report
     * it? The rule is "clear the name first": {@code name -> noobj()}, then redefine.
     * <p>
     * OFF BY DEFAULT, because the test fixtures (and, for now, parts of the instsets) re-declare names with a
     * different predicate and rely on the replacement arrival — e.g. {@code mortal} as
     * {@code human::T[?<120]@mortal} over an earlier {@code mortal}. With the flag on, the registered type is
     * kept and the attempt is warned; the kill then lets the next definition through. The warning fires either way,
     * so the offenders are findable before the switch is turned on.
     */
    public static volatile boolean REFUSE_REDEFINITION = Boolean.getBoolean("mtron.type.refuse-redefinition");
    private static final Set<fURI> POLY_BASE_TYPES = Set.of(LST_TID, REC_TID, REL_TID);

    private static Type checkPolyPoly(final Type type) {
        if (!type.vid().hasPoly() && !type.tid().hasPoly())
            return type;
        // A LABEL CANNOT BE ASKED FOR ITS BASE. an ephemeral type (tid == vid: the label this method's caller builds
        // for a name the registry did not answer) is a REFERENCE, not a definition. Traversing its base type resolves
        // the name it IS, which is the very resolution asking the question: T(person[ninja]) finds no declaration,
        // builds this label, and baseTypeID() -> type() -> T(person[ninja]) starts over -- an unbounded regress that
        // ends in a StackOverflowError (the parser reports it as recursive grammar, which it never was). The bracket
        // is a type-argument request; the only place that can judge it is the declaration, so the registry branch
        // of T0 validates it there, on the resolved (non-ephemeral) form.
        if (type.asType().isEphemeral())
            return type;
        if (type.vid().hasPoly() && !POLY_BASE_TYPES.contains(type.baseTypeID().basePath()))
            throw MTronException.of("only poly types can have polynomials: %s X=> %s", type.vid().basePath(), type.vid().poly());
        // every construction path reaches this point, so a bracket is validated here whether the type is written,
        // resolved or built, and whether the bracket is on the vid (rel[A]::T) or only on the tid (rel[A]::T@route)
        Type.Helper.validatePoly(type);
        return type;
    }

    private static Type T0(final fURI tid, final fURI vid, final Call predicate, final Call constructor) {
        return T0(tid, vid, predicate, constructor, List.of());
    }

    private static Tuple.Pair<Call, Call> parts(final Call predicate, final Call constructor, final List<Inst> insts) {
        return insts.isEmpty() ? Tuple.Pair.with(predicate, constructor) :
                Tuple.Triplet.with(predicate, constructor, List.copyOf(insts));
    }

    private static Type T0(final fURI tid, final fURI vid, final Call predicate, final Call constructor,
                           final List<Inst> insts) {
        if (null != NOOBJ_TYPE && ((tid != null && tid.p().isZero()) || (vid != null && vid.p().isZero())))
            return NOOBJ_TYPE;
        final fURI bigTID = null == tid ? vid.big() : tid.big();
        final fURI bigVID = null == vid ? null : vid.big();
        final fURI checkID = null == bigVID ? bigTID : bigVID;
        assert checkID != null;
        // A GENERIC NAME IS A BINDER VARIABLE, never a machine type, so it is neither looked up nor registered. A bare A::T
        // is a label (its tid is its own name); X::T@A DECLARES it ("A is X"), so the type it names over is kept
        if (checkID.isGeneric())
            return checkPolyPoly(new MType(parts(null, null, insts), null == tid || null == vid ? checkID : bigTID, checkID));
        // THE IN-FLIGHT BRAKE. the registry read below can re-enter this very resolution: a space read
        // traversals its q-proc list, which constructs objs whose type checks resolve this same name, which
        // reads the registry, which traversals the q-proc list... the memoized first lap broke that cycle BY
        // ACCIDENT (the second lap hit the cache); this is the same brake made deliberate and scoped: a
        // re-entered name answers the label immediately and nothing is stored, so the brake holds even
        // when a racing write keeps the first lap out of the cache.
        // A BRANCHED NAME IS A SUM, the set of its branches' types ({1,'a'} is int + str): it is not one registered
        // type, and read as an address it would match only the branches its points admit
        if (!checkID.hasPattern() && !checkID.hasBranches() && !BASE_TYPES.contains(checkID.basePath()) && Machine.loaded()
                && RESOLVING.get().add(checkID.toString())) { // TODO: remove the pattern constraint - why not a type be the set of other types?
            try {
                // a name is registered without a span ({2}nat is two nats in a row), so it is read without one
                Obj obj = Machine.read(checkID.s(null));
                // THE BRACKET IS AN ARGUMENT LIST, NOT AN ADDRESS. a declaration is registered under its NAME
                // (person), while an instantiation writes its type arguments (person[ninja]). The address carries no
                // bracket, so the read of the written form answers nothing for a name the registry does hold, and
                // the branches below would never run: their whole job is to substitute the request's bracket into the
                // declaration's ({@code Type.Helper.instantiate(registered.vid(), checkID)}). Ask again with the
                // bracket erased -- exactly the erasure the bracket rule already defines for a type name.
                if (!obj.isType() && checkID.hasPoly())
                    obj = Machine.read(checkID.polyLess().s(null));
                // clone before re-typing: self() mutates in place, and the obj just read is the SHARED
                // registered type (often also referenced from another type's predicate). Re-typing it with
                // this request's coefficient would rewrite that shared type -- e.g. resolving the two-being
                // multiplicity being{2} would rewrite the registered being, and team's member=>being{+}
                // predicate with it. The request's span goes on with its point: both are the request's.
                // ONLY A TYPE IS RE-TYPED (2026-12-25): anything else stored at the name answers nothing here (the
                // label below), and an obj whose clone is itself was re-typed in place. A json serializer's clone is
                // itself (AbstractObjSerializer.clone) and its vid was its tid, /m/web/serializer/obj_json, so a
                // resolution of that name rewrote another thread's serializer from a stale read of its map, and the
                // json serializer in its simple configuration wrote the lossless form. obj_json is now a nominal type
                // at that address, each serializer at its own obj_json_<configuration> (2026-12-26)
                if (obj.isType()) {
                    obj = obj.clone().selfTID(obj.tid().p(checkID.p()).s(checkID.s()));
                    // A DEFINITION WINS OVER THE REGISTERED NAME. A request that names BOTH a base type and a vid
                    // (X::T[...]@name) says what the name IS, so the registered form answers it only when it already
                    // IS that type. The bracket may sit on the TID rather than the vid (rel[int,str]::T@route), and
                    // checkID is the vid (no bracket of its own), so the TID is what the registered form is compared
                    // against -- otherwise a name that already holds a different base type (web's rec route) silently
                    // answers a rel declaration, dropping its path.
                    final boolean sameTID = null == tid || null == vid || Objects.equals(bigTID, obj.tid());
                    if (sameTID && checkID.c().equals(obj.c()) &&
                            Objects.equals(obj.asType().predicate(), predicate) &&
                            Objects.equals(obj.asType().constructor(), constructor) &&
                            (insts.isEmpty() && (tid == null || vid == null || obj.asType().insts().isEmpty()))) {
                        // THE REQUESTED BRACKET SURVIVES THE REGISTERED FORM. The read answers with the
                        // declaration; a request that named type arguments (person[ninja] against a
                        // registered person[role]) must keep them on what it gets back, or the instantiation
                        // it asked for silently becomes the bare declaration. A bare request (no bracket)
                        // takes the registered form untouched and allocates nothing.
                        final Type registered = obj.asType();
                        if (checkID.poly().isEmpty())
                            return checkPolyPoly(registered);
                        final fURI instVID = Type.Helper.instantiate(registered.vid(), checkID);
                        // a base type's name IS its type, so its tid carries the same arguments; a named
                        // type keeps the base its declaration refined
                        final fURI instTID = Objects.equals(registered.vid(), registered.tid()) ? instVID : registered.tid();
                        return checkPolyPoly(new MType(registered.jvm(), instTID, instVID, false).as());
                    } else {
                        // A DEFINITION MAY NOT REPLACE A REGISTERED TYPE. A request that names BOTH a base type
                        // and a vid (X::T[...]@name) is a DEFINITION, and when it differs from the registered one
                        // the registered type is KEPT and the attempt is reported: the escape hatch is to clear
                        // the name first (`name -> noobj()`), which makes the next definition the first one.
                        // A name-only request (T(name), or X::T with no @name) is a REFERENCE, not a definition, so
                        // it keeps deriving freely below.
                        boolean sameDeclaration = false;
                        if (null != tid && null != vid) {
                            // A DEFINING REQUEST THAT DIFFERS FROM THE REGISTERED TYPE IS A REDEFINITION, and the
                            // rule is to clear the name first: `name -> noobj()`, then redefine. DETECT it here and
                            // REPORT it; whether to also REFUSE it is a policy the suite does not yet keep (many
                            // fixtures deliberately re-declare a name with a different predicate, e.g. mortal as
                            // human::T[?<120]@mortal over an earlier mortal), so the replacement still happens.
                            // THE SAME DECLARATION IS NOT A REDEFINITION: two parses of one declaration build
                            // different Call objects (the bodies are distinct lambdas), so object equality cannot
                            // tell them apart from a genuine change -- the RENDERED form can.
                            sameDeclaration = String.valueOf(obj.asType().predicate()).equals(String.valueOf(predicate))
                                    && String.valueOf(obj.asType().constructor()).equals(String.valueOf(constructor))
                                    && obj.asType().insts().toString().equals(insts.toString());
                            if (!sameDeclaration) {
                                LOG.warn("unable to redefine %s without first performing %s -> noobj", obj.asType().vid(), obj.asType().vid());
                                if (REFUSE_REDEFINITION)
                                    return checkPolyPoly(obj.asType());
                            }
                        }
                        // A request that names BOTH a base type and a vid (X::T[...]@name) is a DEFINITION: it wins
                        // over the registered form, so a re-registration may rebase a name onto a different type.
                        // A name-only request (T(name), or X::T with no @name) is a REFERENCE, not a definition: it
                        // derives from the registered form (the stored ids, since the "tid" argument here is the name
                        // being looked up) and NEVER registers what it derives. Registering it by construction (canonical coefficient,
                        // vid != tid) claimed an address the request never defined: a call-site refinement replaced
                        // its name's definition (nat::T[is(gt(100))] made nat "an int over 100"), and a name holding
                        // a variant re-registered that variant at the other type's address (bignat, seeded with
                        // nat::T[is(gt(100))], wrote it over /m/math/nat whenever bignat::T resolved). A request that
                        // DOES define (X::T[...]@name) has already been answered or refused above.
                        // The coefficient is folded into the tid BEFORE construction so the constructor's
                        // canonical-only registration rule sees the final coefficient -- a variant must not
                        // register itself after the fact.
                        final boolean useRequested = null != tid && null != vid;
                        final fURI derivedTID = (useRequested ? bigTID : obj.tid()).p(checkID.p());
                        final fURI derivedVID = useRequested ? bigVID : Type.Helper.instantiate(obj.vid(), checkID);
                        // A TYPE THAT ARRIVES AS TEXT STILL KEEPS ITS PREDICATE. The rendered form of a declared type
                        // states its predicate as the CONTRACT ADDRESS alone (`uri::T[/m/inst/pred?...]@datetime`), so
                        // a request built by parsing that text -- a type read off the wire with its inst set, a
                        // declaration written into a doc rec -- holds a predicate with no Java function behind it.
                        // Taking it would leave the name refined by an instruction nothing can run, and every
                        // instance of the type is then rejected: `nowDatetime()` died "is not a
                        // uri::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@datetime" as soon as a peer handed the math set back
                        // over the socket. The rendering says it is the SAME declaration, so the REGISTERED predicate
                        // and constructor -- the ones that carry their functions -- are what the request resolves to.
                        final Call keptPredicate = sameDeclaration ? obj.asType().predicate() : predicate;
                        final Call keptConstructor = sameDeclaration ? obj.asType().constructor() : constructor;
                        return checkPolyPoly(new MType(parts(
                                null == keptPredicate || keptPredicate.isNoObj() ? obj.asType().predicate() : keptPredicate,
                                null == keptConstructor || keptConstructor.isNoObj() ? obj.asType().constructor() : keptConstructor,
                                useRequested || !insts.isEmpty() ? insts : obj.asType().insts()),
                                                       derivedTID, derivedVID, useRequested && null != derivedVID && !derivedTID.equals(derivedVID)).as());
                    }
                }
            } finally {
                RESOLVING.get().remove(checkID.toString());
            }
        }
        // A NAME OVER THE ROOT KEEPS ITS NAME (Marko, 2026-11-08): #::T@b is a b that is anything, vid b over tid #. Anything
        // constrains nothing, so it defines no type of the machine and is not registered, as a generic is not
        if (BASE_TYPES.contains(checkID.basePath()) || bigTID.basePath().equals(ALL)) {
            final fURI named = null == bigVID || BASE_TYPES.contains(checkID.basePath()) ? bigTID : bigVID;
            return checkPolyPoly(new MType(parts(predicate, constructor, insts), bigTID, named, false));
        }
        //if (Objects.equals(bigVID, bigTID))
        //    return new MType(Tuple.Pair.with(predicate, constructor), bigTID, bigVID);
        //if ((null != vid && null != tid) || checkID.hasPattern())
        //    return new MType(Tuple.Pair.with(predicate, constructor), bigTID, bigVID);
        //throw MTronException.of("type not found: %s@%s", tid, vid); // TODO: a few cases fail --namely around equality checks. fix and then replace the bottom with this/
        return checkPolyPoly(new MType(parts(predicate, constructor, insts), bigTID, null == bigVID ? checkID : bigVID))/*.c(checkID.c()).as()*/;
    }

    @Override
    public Type clone(final Object jvm, final fURI tid, final fURI vid) {
        // a type derived to point {0} (c(0) writes the point, tid(x{0})) is the noobj type, as T() answers it; a span of
        // {0} is id. NOOBJ_TYPE is null only while it is itself being built
        if (null != NOOBJ_TYPE && null != tid && tid.p().isZero())
            return NOOBJ_TYPE;
        return new MType((Tuple.Pair<Call, Call>) jvm, tid, null == vid ? this.vid() : vid, false);
    }

    /**
     * A TYPE'S VID IS ITS NAME, so it can't be set to null: a null vid leaves the name in place, as a space's
     * {@code self} does. {@code vid(null)} and {@code selfVID(null)} answer the type still named, so a detach that strips
     * a value's address (a deep clone, a poly merge, a space write) hands a type back named.
     */
    @Override
    public <O extends Obj> O self(final Object jvm, final fURI tid, final fURI vid) {
        return super.self(jvm, tid, null == vid ? this.vid() : vid);
    }

    @Override
    public Tuple.Pair<Call, Call> jvm() {
        return (Tuple.Pair<Call, Call>) this.jvm;
    }

    @Override
    public boolean equals(final Object other) {
        //return other instanceof Type && (Objects.equals(this.vid(), ((Type) other).vid()) || (Objects.equals(this.tid, ((Type) other).tid()) && Objects.equals(this.jvm(), ((Type) other).jvm())));
        if (!(other instanceof Obj))
            return false;
        if (this.isNoObj() && ((Obj) other).isNoObj())
            return true;
        return other instanceof Type && Objects.equals(this.vid, ((Type) other).vid()) && Objects.equals(this.tid, ((Type) other).tid());
    }

    @Override
    public int hashCode() {
        // a zero-coefficient type equals every zero (above), so it hashes as one
        return this.isNoObj() ? Obj.Helper.objHashCode(this) : Objects.hash(this.vid(), this.tid());
    }

}
