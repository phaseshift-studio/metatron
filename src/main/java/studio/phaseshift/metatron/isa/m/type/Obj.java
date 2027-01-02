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

import org.zeroturnaround.exec.ProcessExecutor;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.Scale;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.type.impl.*;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.*;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;
import java.util.stream.Stream;

import static java.lang.System.lineSeparator;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_SUB_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MONAD_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.Fail.FAIL_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Type.TYPE_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.type.ObjSerializer.OBJ_SERIAL_TID;
import static studio.phaseshift.metatron.util.CommonUtil.*;
import static studio.phaseshift.metatron.util.Tuple.Pair;

public interface Obj
        extends PlatonicObj, Function<Obj, Obj>, Streamable<Obj>, Iterable<Obj>, Feature.HasLogger, Cloneable,
        Predicate<Obj> {

    default <O extends Obj> O maybe() {
        return (O) this.c(cInt::maybe);
    }

    default <O extends Obj> O maybeSome() {
        return (O) this.c(cInt::maybeSome);
    }

    default <O extends Obj> O some() {
        return (O) this.c(cInt::some);
    }

    default <O extends Obj> O any() {
        return (O) this.c(cInt::any);
    }

    default <O extends Obj> O antiMaybe() {
        return (O) this.c(cInt::antiMaybe);
    }

    default <O extends Obj> O antiMaybeSome() {
        return (O) this.c(cInt::antiMaybeSome);
    }

    default <O extends Obj> O antiSome() {
        return (O) this.c(cInt::antiSome);
    }

    default boolean isResolved(final boolean nested) {
        return true;
    }

    default boolean unique() {
        return uniqueC().equals(cInt.ONE());
    }

    default cInt uniqueC() {
        return cInt.ONE();
    }

    default boolean clessEquals(final Object other) {
        return Helper.objcLessEquals(this, other);
    }

    default cInt c() {
        return this.tid().c();
    }

    default Obj c(final cInt c) {
        return this.c(x -> c);
    }

    default Obj c(final Function<cInt, cInt> func) {
        final cInt oldC = this.c();
        final cInt newC = func.apply(oldC);
        return Objects.equals(oldC, newC) ? this : this.tid(this.tid().c(null == newC || newC.isOne() ? null : newC));
    }

    default Obj c(final Long exact) {
        return this.c(cInt.of(exact));
    }

    /**
     * THE POINT, WITH THE SPAN KEPT (Marko, 2026-11-10: an obj is {s}obj{p}). {@link #c(cInt)} writes the count into the
     * point only when the obj has no span; on a spanned obj it folds the count into the point and drops the span when the
     * count does not divide. This sets the point and leaves the span alone, so {@code {?}plus(2)} at point 10 is still a
     * run of {@code {?}}.
     */
    default Obj p(final cInt point) {
        return Objects.equals(this.tid().p(), point) ? this :
                this.tid(this.tid().p(null == point || point.isOne() ? null : point));
    }

    default Obj p(final long exact) {
        return this.p(cInt.of(exact));
    }

    /**
     * UP TO THE COUNT (Marko, 2026-11-26: take(n) is "up to n", and take(-1) is no negative coefficient): the head
     * keeps at most |c| of this obj's copies and the tail keeps the rest, so {@code 1.take(5)} is 1 and
     * {@code 1.skip(5)} is nothing. Copies of one obj are the same obj from either end, so a negative count takes as
     * many as a positive one, and a count with no most takes every copy. The copies and the count are read bound for
     * bound: {@code {2,7}a.take(5)} is {@code {2,5}a}, with {@code {0,2}a} left, and a count of {@code {0,3}} (what a
     * stream has left once it took a range of copies) takes {@code {?}a} of one {@code a}. A copy keeps its sign, so
     * each bound of the head is held to [-|c|,|c|].
     */
    default Pair<Obj, Obj> take(final cInt c) {
        final cInt n = c.abs();
        if (null == n.max()) return Pair.with(this, noobj());
        final long least = n.min();
        final long most = n.max();
        final Long a = this.c().min();
        final Long b = this.c().max();
        // the low bound of the copies takes the count's least and the high bound its most (an anti-copy's the other
        // way)
        final cInt head = cInt.of(null == a ? -most : a >= 0L ? Math.min(a, least) : Math.max(-most, a),
                                  null == b ? most : b >= 0L ? Math.min(b, most) : Math.max(-least, b));
        final cInt tail = cInt.of(null == a ? null : a >= 0L ? Math.max(0L, a - most) : Math.min(0L, a + least),
                                  null == b ? null : b >= 0L ? Math.max(0L, b - least) : Math.min(0L, b + most));
        return Pair.with(head.isZero() ? noobj() : this.c(head), tail.isZero() ? noobj() : this.c(tail));
    }

    default Obj take() {
        final Obj clone = this.clone();
        this.self(this.jvm(), this.tid().zero(), this.vid());
        return clone;
    }

    default Obj resolve(final Obj lhs) {
        return this;
    }

    default fURI vidOrTid() {
        return this.vid() == null ? this.tid() : this.vid();
    }

    default fURI typeId() {
        return this.isType() ? this.vid() : this.tid();
    }

    default Type type() {
        return this.isType() ? T(this.vid())
                // null == Machine.authority() || this.isInst() ? MType.of(this.tid()) :
                // Machine.authority().read(this.tid()).orElse(MType.of(this.tid()));
                : T(this.tid());
    }

    <O extends Obj> O clone(final Object jvm, final fURI tid, final fURI vid);

    default <O extends Obj> O jvm(final Object jvm) {
        return this.clone(jvm, this.tid(), this.vid());
    }

    default <O> O jvmAs() {
        return this.jvm();
    }

    default Stream<Obj> stream() {
        return this.isNoObj() ? Stream.empty() : Stream.of(this);
    }

    /** Expand a data structure while keeping a call in a slot as one value. */
    default Stream<Obj> structureElements() {
        return this.isPolyProcess() ? this.stream() : this.elements();
    }

    default <O extends Obj> Stream<O> elements() {
        return (Stream) this.stream();
    }

    default Obj tid(final fURI tid) {
        final fURI bigTID = tid.big();
        // the mark of a literal not yet constructed is no part of a tid's equality, and a change of it is still a change
        return this.tid().equals(bigTID) && this.tid().isProto() == bigTID.isProto() ? this :
                this.clone(this.jvm(), bigTID, this.vid());
    }

    default Obj tid(final String tid) {
        return this.tid(f(tid));
    }

    default Obj vid(final fURI vid) {
        return this.clone(this.jvm(), this.tid(), vid);
    }

    default Obj selfVID(final fURI vid) {
        return this.self(this.jvm(), this.tid(), vid);
    }

    default Obj selfTID(final fURI tid) {
        return this.self(this.jvm(), tid, this.vid());
    }

    default Obj selfJVM(final Object jvm) {
        return this.self(jvm, this.tid(), this.vid());
    }

    default Obj append(final Obj obj) {
        if (obj.isNoObj()) return this;
        if (this.isObjs()) return this.<Objs>as().append(obj);
        else {
            final List<Obj> objs = new ArrayList<>();
            if (!this.isNoObj()) objs.add(this);
            if (!obj.isNoObj()) objs.add(obj);
            if (objs.isEmpty()) return noobj();
            if (objs.size() == 1) return objs.getFirst();
            return objs(objs);
        }
    }

    @Override
    default Obj apply(final Obj other) {
        // A LITERAL NOT YET CONSTRUCTED IS CONSTRUCTED BY ITS OWN APPLY where no instruction takes it (a statement that is
        // the literal alone, memspace::[pattern=>a/#]@x), anew each time: no argument slot keeps what it constructs to
        // (Helper#construct(Obj))
        final fURI tid = this.tid();
        return null != tid && tid.isProto() ? Helper.construct(this).apply(other) : this; // .c(c -> c.mult(other.c()));
    }

    default Obj apply() {
        return this.apply(noobj());
    }

    default boolean testByID(final Obj rhs) {
        if (this.isType() && !rhs.isType()) return false;
        final Type rhsType = rhs.isType() ? rhs.asType() : rhs.type();
        if (this.c().isZero()) return rhsType.c().isZeroable();
        if (rhsType.isRootType()) return this.c().within(rhsType.c());
        Type lhsType = this.isType() ? this.asType() : this.type();
        if (lhsType.isGeneric() && rhsType.isGeneric())
            // lhsType.c().within(rhsType.c());//&& lhsType.tid().basePath().equals(rhsType.tid().basePath());
            return lhsType.tid().test(rhsType.tid());

        if (rhsType.hasPredicate()) {
            if (lhsType.isType()) {
                if (!lhsType.hasPredicate() || !Objects.equals(lhsType.predicate(), rhsType.predicate())) return false;
            } else if (rhsType.predicate().apply(this).isNoObj()) return false;
        }
        while (!lhsType.isRootType()) {
            // identity, not a claim: erasure is explicit here
            if (lhsType.hasVID() && Type.Helper.testByIdentity(lhsType.vid(), rhsType.vid())) return true;
            if (rhsType.tid().isGeneric()) return lhsType.vid().c().within(rhsType.tid().c());
            if (rhsType.vid() != null && rhsType.vid().isGeneric() && lhsType.vid().c().within(rhsType.vid().c()))
                return true;
            lhsType = lhsType.parentType();
        }
        return false;
    }

    default boolean testNominally(final Obj rhs) {
        Type lhsType = Obj.Helper.specificType(this);
        final Type rhsType = Obj.Helper.specificType(rhs);
        if (lhsType.isGeneric() || rhsType.isGeneric())
            return lhsType.tid().basePath().equals(rhsType.tid().basePath()) && lhsType.c().within(rhsType.c());
        // A base type is nominally compatible with any base-or-nominal type of the same base form
        // (rec ⇝ bad_person::T is a re-tag), but NOT with a constructed/predicated subtype
        // (uri ⇝ file::T is a parse). testNominally strips coefficients.
        if (lhsType.isBaseType()) return (rhsType.isBaseType() || rhsType.isNominal())
                // identity, not a claim: erasure is explicit here. A lst's bracket is read by the one run traversal
                // (testTypePoly, Type.Helper.testTensor) and never by the fURI bracket rule, which reads a bracket
                // entry's coefficients the other way round (Marko, 2026-11-18: {4}int is a point coefficient, int{4} a span)
                && Type.Helper.testByIdentity(
                lhsType.isTensored() && rhsType.isTensored() ? lhsType.baseTypeID().polyLess() : lhsType.baseTypeID(),
                lhsType.isTensored() && rhsType.isTensored() ? rhsType.baseTypeID().polyLess() :
                        rhsType.baseTypeID()) && Type.Helper.testTypePoly(this, rhsType);
        while (true) {
            // identity, not a claim: erasure is explicit here
            if (Type.Helper.testByIdentity(lhsType.vid(), rhsType.vid()))
                return Type.Helper.testTypePoly(this, rhsType);
            if (lhsType.isBaseType()) break;
            lhsType = lhsType.parentType();
        }
        return false;
    }

    default boolean test(final Obj rhs) {
        if (this == rhs) return true;
        return Obj.Helper.testObjs(this, rhs);
    }

    @Override
    default Iterator<Obj> iterator() {
        return this.isNoObj() ? IteratorUtil.of() :
                (this.isObjs() ? this.objsValue().iterator() : IteratorUtil.of(this));
    }

    default boolean isNone() {
        return this.isUri() && this.uriValue().basePath().toString().equals("none");
    }

    static Obj none() {
        return NONE;
    }

    default Type dom() {
        return T(ALL.maybe());
    }

    default Type rng() {
        return T(this.tid());
    }

    default fURI baseTypeID() {
        if (this.type().isRootType()) return ALL.c(this.c());
            // A VALUE IS {point}value{span} (Marko, 2026-11-10): a scalar's base type keeps its span and its point apart,
            // as its tid does. c() is span times point, so the base type of 2{3} written c(3) read as the point form
            // /m/int{3}, a different type than the value's own {3}/m/int (Marko, 2026-11-11: {3}5{3} is an int)
        else if (this.isBool()) return BOOL_TID.s(this.tid().s()).p(this.tid().p());
        else if (this.isBytes()) return BYTES_TID.s(this.tid().s()).p(this.tid().p());
        else if (this.isInt()) return INT_TID.s(this.tid().s()).p(this.tid().p());
        else if (this.isReal()) return REAL_TID.s(this.tid().s()).p(this.tid().p());
        else if (this.isStr()) return STR_TID.s(this.tid().s()).p(this.tid().p());
        else if (this.isUri()) return URI_TID.c(this.c());
        else if (this.isLst()) return LST_TID.c(this.c());
        else if (this.isRec()) return REC_TID.c(this.c());
            // so does an arrow's (Marko, 2026-12-09): its span is its type's power, {-1}created the converse of created, and
            // folded into the point it read as the additive inverse, rel{-1}
        else if (this.isRel()) return REL_TID.s(this.tid().s()).p(this.tid().p());
        else if (this.isInst()) return M_ISA_INST_TID.c(this.c()).dom(this.dom().tid()).rng(this.rng().tid());
        else if (this.isCode()) return CODE_TID.c(this.c());
        else if (this.isNoObj()) return NOOBJ_TID.c(this.c());
        else if (this.isFail()) return FAIL_TID.c(this.c());
        else if (this.isType()) {
            // a base type is its own base; without this the traversal reaches root `#` (which reports
            // isBaseType() == true) and returns `#` instead of the concrete base tid
            if (this.asType().isBaseType()) return this.tid();
            final Type parent = this.asType().parentType();
            if (parent.isBaseType() || this.equals(parent)) return parent.tid();
            else return parent.baseTypeID();
        } else return this.tid();
    }

    default <O extends Obj> O orElse(final O other) {
        return this.isNoObj() ? other : (O) this;
    }

    default <O extends Obj> boolean ifPresent(final Consumer<O> consumer) {
        if (this.isNoObj()) return false;
        consumer.accept((O) this);
        return true;
    }

    default <O extends Obj> O orSupply(final Supplier<O> other) {
        return this.isNoObj() ? other.get() : (O) this;
    }

    default <O extends Obj> O orThrow(final RuntimeException e) {
        if (this.isNoObj()) throw e;
        return (O) this;
    }

    default <O extends Obj> O orThrow(final String format, final Object... params) {
        // THE EXCEPTION IS BUILT ONLY WHEN IT IS THROWN: built first, it formatted its params (a whole compiler rec for
        // compiler().process().rewriter()) and recorded its trace on every call that answered, and about a twelfth of a rewrite's
        // samples went to exceptions no one threw (2026-11-25)
        if (this.isNoObj()) throw MTronException.of(format, params);
        return (O) this;
    }

    default <O extends Obj> O as() {
        // raw by design: the engine's own fail machinery (MFail.incrStackWrap)
        // writes fails to the fail space and casts the result back with as(), so
        // this must not gate on Fail
        return (O) this;
    }

    default <O extends Obj> boolean is(final Class<O> clazz) {
        return clazz.isAssignableFrom(this.getClass());
    }

    default boolean isMono() {
        return this instanceof Mono;
    }

    default boolean isNoObj() {
        // {0} is the only zero: a zero coefficient, or a uri whose content is a zero address, whatever its name
        return this.c().isZero() || (this.jvm() instanceof fURI furi && furi.isZero());
    }

    default boolean isNothing() {
        return this.isNoObj() || this.isNone() || this.isFail();
    }

    default boolean isFail() {
        return this instanceof Fail;
    }

    default boolean isCaughtFail() {
        return this instanceof MFail.MCaughtFail;
    }

    default boolean isUncaughtFail() {
        return this.isFail() && !(this instanceof MFail.MCaughtFail);
    }

    default boolean isBool() {
        return this instanceof Bool;
    }

    default boolean isBytes() {
        return this instanceof Bytes;
    }

    default boolean isInt() {
        return this instanceof Int;
    }

    default boolean isReal() {
        return this instanceof Real;
    }

    default boolean isStr() {
        return this instanceof Str;
    }

    default boolean isUri() {
        return this instanceof Uri;
    }

    default boolean isCall() {
        return this instanceof Call;
    }

    default boolean isObjCall() {
        return this instanceof Call && !this.isNoObj();
    }

    default boolean isObjInst() {
        return this.isInst() && !this.isNoObj();
    }

    default boolean isRel() {
        return this instanceof Rel;
    }

    default boolean isLst() {
        return this instanceof Lst;
    }

    default boolean isRec() {
        return this instanceof Rec;
    }

    /**
     * Checks if current obj is an inst.
     * Note that noobj implements inst.
     * Use {@link #isObjInst} for non-noobj verification.
     *
     * @return the obj cast to an inst
     */
    default boolean isInst() {
        return this instanceof Inst;
    }

    default boolean isMonad() {
        return this instanceof StatefulMonad;
    }

    default boolean isMachine() {
        return this instanceof Machine;
    }

    default boolean isAddressable() {
        return this instanceof Addressable;
    }

    default Obj autoResolve(final Obj obj) {
        // A CODE IS AS AUTOMATIC AS ITS HEAD (Code.isAuto): !*<../b>.plus(4) fires the dereference, then adds 4 to it.
        // Only an auto head fires one; a code that starts from an initial inst stays code (a poly holds programs)
        final boolean auto = this.isAuto();
        if (!auto && !(this.isInst() && this.asInst().isInitial())) return this;
        // an auto inst reads the poly holding it; an initial inst maps nothing to objs, so it runs from noobj
        return this.apply(auto ? obj : noobj()).c(c -> obj.isNoObj() ? c : c.mult(obj.c()));
        //   return Obj.Helper.getAutoPointer(this).map(Router::read).orElse(this);
    }

    default Obj dereference() {
        return this.autoResolve(noobj());
    }

    default Obj reference() {
        return (null == this.vid() || this.isAutoFrom()) ? this : auto_from_(this.vid()).tryToInst();
    }

    default boolean isInstObj() {
        return this instanceof Inst && !this.isNoObj();
    }

    default boolean isSpace() {
        return this instanceof Space;
    }

    default boolean isInstSet() {
        return this instanceof InstSet;
    }

    default boolean isObjs() {
        return this instanceof Objs;
    }

    default boolean isCode() {
        return this instanceof Code;
    }

    default boolean isPoly() {
        return this instanceof Poly;
    }

    default boolean isPolyStruct() {
        return this instanceof PolyStruct;
    }

    default boolean isPolyProcess() {
        return this instanceof PolyProcess;
    }

    default boolean isType() {
        return this instanceof Type;
    }

    default boolean isValue() {
        return !this.isType() && !this.isCall();
    }

    default boolean isAuto() {
        return Obj.Helper.isAuto(this);
    }

    default boolean isAutoFrom() {
        return this.tid().basePath().equals(AUTO_FROM_INST_TID);
    }

    default boolean isAutoAt() {
        return this.tid().basePath().equals(AUTO_AT_INST_TID);
    }

    /**
     * THE LHS AS A {@code type}. A CAST CONSTRUCTS FIRST (Marko, 2026-12-30): a type with a constructor builds from the
     * lhs, and the type checks what was built, never the lhs ({@link Helper#construct(Obj, Type, fURI, boolean)}), so
     * {@code -3.as(pos::T)} is {@code pos::3}, and {@code 5.as(flip::T)} is refused under {@code int::T[?>0][* -1]@flip}.
     * The kind is asked first, as a literal's construction asks it: {@code 'a'} is no value to build an int from. A
     * unit builds too, measuring a value of another unit on its scale in its own ({@link Scale#convert}): {@code
     * hour::1.5.as(minute::T)} is {@code minute::90.0}. A value the type already built is not built again
     * ({@link Helper#builtBy}), and a call is never built. A type with no constructor and no unit type checks the lhs
     * itself. A filter never constructs, so {@code x.isa(T).as(T)} casts only what already is a T.
     */
    default Obj as(final Type type) {
        final fURI name = type.vidOrTid().big();
        if ((type.hasConstructor() || (this.isReal() && null != Scale.unit(type)))
                && !this.isCall()
                && !Helper.builtBy(this, type, name)) {
            // the kind, never the count, as a literal's construction asks it (Helper.construct(Class, ...))
            if (this.baseTypeID().one().test(type.baseTypeID().one())) {
                final Obj built = Helper.construct(this, type, name, true);
                if (built.isFail()) throw MTronException.of(built.<Fail>as().jvm());
                return built;
            }
        } else if (this.test(type))
            return this.tid(name);
        throw MTronException.of("%s is not a %s [%s]", this, type, type.isNominal() ? "nominal" : "structural");
    }

    default Bool asBool() {
        try {
            // a Bool casts to itself, zero or not (the zero root is a parent type); any other zero is Bool's noobj
            return this instanceof Bool || !this.isNoObj() ? (Bool) this : Bool.bool_noobj();
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Bytes asBytes() {
        try {
            // a Bytes casts to itself, zero or not (the zero root is a parent type); any other zero is Bytes's noobj
            return this instanceof Bytes || !this.isNoObj() ? (Bytes) this : Bytes.bytes_noobj();
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Int asInt() {
        try {
            return this.isNoObj() ? Int.int_noobj() : (Int) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Real asReal() {
        try {
            return this.isNoObj() ? Real.real_noobj() : (Real) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Str asStr() {
        try {
            return this.isNoObj() ? Str.str_noobj() : (Str) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Uri asUri() {
        try {
            return this.isNoObj() ? Uri.uri_noobj() : (Uri) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Rec asRec() {
        // a cast onto a fail would report as a bare ClassCastException with the
        // original failure reason lost — name it
        if (this instanceof Fail fail) throw MTronException.of("asRec onto a fail: %s", fail.message());
        try {
            return this.isNoObj() ? Rec.rec_noobj() : (Rec) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Lst asLst() {
        try {
            return this.isNoObj() ? Lst.lst_noobj() : (Lst) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Rel asRel() {
        try {
            return this.isNoObj() ? Rel.rel_noobj() : (Rel) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Poly<?, ?> asPoly() {
        try {
            return (Poly<?, ?>) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    /**
     * Casts the current obj to an inst.
     * Note that noobj implements inst.
     *
     * @return the obj cast to an inst
     */
    default Inst asInst() {
        try {
            return (Inst) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Code asCode() {
        try {
            // a Code casts to itself, zero or not (the zero root is a parent type); any other zero is Code's noobj
            return this instanceof Code || !this.isNoObj() ? (Code) this : Code.code_noobj();
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Call asCall() {
        try {
            return (Call) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default StatefulMonad asMonad() {
        try {
            return (StatefulMonad) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Machine asMachine() {
        try {
            return (Machine) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Type asType() {
        try {
            // a Type casts to itself, zero or not (the zero root is a parent type); any other zero is Type's noobj
            return this instanceof Type || !this.isNoObj() ? (Type) this : Type.type_noobj();
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Objs asObjs() {
        try {
            return (Objs) this;
        } catch (final Exception e) {
            if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
            throw MTronException.of(e);
        }
    }

    default Fail asFail() {
        try {
            return (Fail) this;
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /**
     * The conversion diagnostic. The offending obj is rendered with {@link #toCleanString()} — its TEXT, not its
     * mtron written form: a str offender used to read {@code 'a'} (quotes and all), and every message that embeds it
     * (which is then written as a str on the wire) doubled those quotes. A diagnostic says what the value IS.
     */
    String xxxValue = "%s [%s] unable to convert %s";

    default Throwable failValue() {
        if (this.isFail() || this.isCaughtFail()) return this.jvm();
        throw MTronException.of(xxxValue, this.toCleanString(), T(this.typeId()), FAIL_TYPE);
    }

    default boolean boolValue() {
        if (this.isBool()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), BOOL_TYPE);
    }

    default ByteBuffer bytesValue() {
        if (this.isBytes()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), BYTES_TYPE);
    }

    default Long intValue() {
        if (this.isInt()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), this.isType() ? "type" : "value", T(tid()), INT_TYPE);
    }

    default Double realValue() {
        if (this.isReal()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), REAL_TYPE);
    }

    default String strValue() {
        if (this.isStr()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), STR_TYPE);
    }

    default fURI uriValue() {
        if (this.isUri()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), URI_TYPE);
    }

    default List<Obj> lstValue() {
        if (this.isLst()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), LST_TYPE);
    }

    default Iterable<Obj> objsValue() {
        if (this.isObjs()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), OBJS_TID);
    }

    default Map<Obj, Obj> recValue() {
        if (this.isRec()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), REC_TYPE);
    }

    default Pair<Obj, Obj> relValue() {
        if (this.isRel()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), REL_TYPE);
    }

    default Tuple.Triplet<Poly<?, ?>, Inst.f, Obj> instValue() {
        if (this.isInst()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), INST_TYPE);
    }

    default List<Inst> codeValue() {
        if (this.isCode()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), CODE_TYPE);
    }

    default Obj typeValue() {
        if (this.isType()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), TYPE_TYPE);
    }

    default List<Obj> monadValue() {
        if (this.isMonad()) return this.jvm();
        if (this.isFail() || this.isCaughtFail()) throw this.asFail().asException();
        throw MTronException.of(xxxValue, this.toCleanString(), T(tid()), MACH_MONAD_TYPE);
    }

    default boolean hasVID() {
        return null != this.vid();
    }

    default String toCleanString() {
        return Str.Helper.cleanString(this, true);
    }

    Obj clone();

    <O extends Obj> O self(final Object jvm, final fURI tid, final fURI vid);

    default void delete() {
        // a LOCAL write: deleted from the machine's memory, where its space (~/sys, the fail stacks) is mounted
        if (null != this.vid()) Machine.current().memory().write(this.vid(), noobj());
    }

    /**
     * Returns the current obj stored at this obj's vid, or {@code this} if no vid is set.
     */
    default Obj load() {
        return null == this.vid() ? this : this.selfJVM(Machine.read(this.vid()).jvm());
    }

    default Obj save() {
        return null == this.vid() ? this : Machine.write(this.vid(), this);
    }

    default boolean booleanCheck() {
        if (this.isNoObj() || this.isFail()) return false;
        if (this.isBool()) return this.boolValue();
        else return true;
    }

    class Helper {

        private Helper() {
            // do nothing
        }

        /**
         * WHILE BOUND, A VID ADDRESSES AND STORES NOTHING: an obj built in scope takes its vid the way
         * {@code selfVID()} does, never the way {@code vid()} does. A client binds it around each frame it reads
         * ({@code WebSocketRecClient.onMessage}): a reply is the far side's answer, addressed where the far side keeps
         * it ({@code g:V/1}, its members, a constructed value, the trip's tag), and reading it must not write it into
         * this machine's spaces. A mutation made later, outside the read, writes as any mutation does, and once the vid
         * is global that write goes back to the source (Marko, 2026-11-22). Declared FIRST among Helper's statics:
         * every obj build reads this, and a later declaration is still null while an earlier one builds objs.
         */
        public static final ScopedValue<Boolean> SELF_VID = ScopedValue.newInstance();

        // Only a clone of this particular receiver gets its copies back on write. An argument may write
        // another value, even at the same address, while the instruction runs.
        public record CountedReceiver(Obj receiver, UnaryOperator<Obj> restore) {
        }

        public static final ScopedValue<CountedReceiver> COUNTED_RECEIVER = ScopedValue.newInstance();

        public static fURI specificTypeId(final Obj obj) {
            return obj.isType() && obj.hasVID() ? obj.vid() : obj.tid();
        }

        public static Type specificType(final Obj obj) {
            return obj.isType() ? obj.asType() : obj.type();
        }

        public static boolean isAuto(final Obj obj) {
            return obj.isObjCall() && obj.asCall().insts().getFirst().tid().basePath().equals(AUTO_INST_TID);
        }

        /**
         * THE COUNTS AGREE, lhs's within rhs's. An arrow is judged by its point, its point coefficient: its span is its type's power,
         * the relation it is an arrow of, and part of that type's name (Marko, 2026-12-09: {@code {-1}created::(lop=>marko)}
         * is one arrow of created's converse). Any other value's span lays copies, so its count, span times point, is
         * judged.
         */
        private static boolean countsWithin(final Obj lhs, final Obj rhs) {
            if (lhs.isRel()) return lhs.tid().p().within(rhs.tid().p());
            // a stream of arrows holds their copies, where its count, span times point, totals a converse's -1
            if (lhs.isObjs() && lhs.stream().anyMatch(Obj::isRel))
                return lhs.stream().map(Helper::copies).reduce(cInt.ZERO(), cInt::plus).within(rhs.c());
            return lhs.c().within(rhs.c());
        }

        /**
         * HOW MANY COPIES AN OBJ HOLDS: an arrow's point, as the span of its type is a power of the relation it names,
         * never a count (Marko, 2026-12-09: {@code {-1}created::(lop=>marko)} is one arrow of created's converse), and
         * any other obj's count, span times point, a value's span laying copies. c() stays span times point; this is
         * the read wherever the copies are meant.
         */
        public static cInt copies(final Obj obj) {
            return obj.isRel() ? obj.tid().p() : obj.c();
        }

        /**
         * ONE COPY OF AN OBJ: an arrow at point one, its type's span kept, and any other obj counting one. Written as
         * the count one, c(1), a converse arrow folds its span into the point, {@code {-1}created{-1}::(lop=>marko)},
         * one copy of the additive inverse.
         */
        public static Obj oneCopy(final Obj obj) {
            return obj.isRel() ? obj.p(cInt.ONE()) : obj.c(cInt::one);
        }

        /**
         * Consolidated type-check: is {@code lhs} an instance of type {@code rhs}?
         * <p>
         * Single canonical entry-point for the universal checks (auto, noobj,
         * same-VID, ObjCall, coefficient, URI) followed by delegation to
         * {@link Type.Helper#typeCheck(Obj, Obj)} for type-specific logic.
         * All {@code test()} overrides route through here for non-structural
         * comparisons.
         */
        public static boolean testObjs(final Obj lhs, final Obj rhs) {
            // ── universal quick-exits ──
            if (isAuto(rhs) || rhs instanceof FutureObj<?> || lhs instanceof FutureObj<?>) return true;
            if (lhs.isNoObj()) return rhs.tid().c().isZeroable();
            if (rhs.isNoObj()) return lhs.c().isZeroable();
            // A SUM TYPE IS ONE OF ITS TERMS (Type.Helper.testSum; Marko, 2026-12-27: "If stream().anyMatch() return
            // true"): 'a' is a </m/{int,str}>::T@ab as it is a str. A stream keeps its bag reading below, and isa asks a
            // sum of one obj at a time
            if (rhs.isType() && rhs.tid().hasBranches() && Type.Helper.testSum(lhs, rhs.asType())) return true;
            // A SPAN OF ZERO IS id() (Marko, 2026-11-17): {0}P{c} runs its filter zero times, so it holds any obj its
            // point does, {2}'a' being a {0}int{2}::T, as Type.apply and the lst index test read it. Its c(), span
            // times point, is 0, which would hold nothing
            if (rhs.isType() && rhs.tid().s().isZero()) return copies(lhs).within(rhs.tid().p());
            // a fibered rec is also what the object at one of its fibers is; the fiber of a multiplicity of recs is
            // that multiplicity of objects, judged apart so the stored object is never re-typed
            if (rhs.isType() && lhs.isRec() &&
                    (lhs.tid().hasPoly() || !REC_TID.basePath().equals(lhs.tid().basePath()))) {
                final Type type = lhs.type();
                final Rec judged = FiberedRec.Helper.own(lhs).asRec();
                if (type.isFibered() &&
                        type.fibers().stream().map(fiber -> judged.<Obj>at(fiber.basePath()))
                                .filter(at -> !at.isNoObj())
                                .anyMatch(at -> at.c().mult(lhs.c()).within(rhs.c()) && at.test(rhs.c(at.c()))))
                    return true;
            }
            // testNominally compares names, and a nominal type's coefficient is on its tid (T(person{2}) is
            // person::T with tid rec{2}), so the coefficient is checked here.
            // A VALUE OF A NOMINAL TYPE PASSES THE PREDICATES OF THE TYPES ABOVE IT (Marko, 2026-12-28): person is
            // being::T@person, and a person is still a being, so a value is a person when its name is and no level of
            // person's predicate stack rejects it, each obj of a stream (Type.Helper.rejectedBy, the level a refused
            // construction names). The predicates alone: a graph's vertex record has its label's type
            // (/tp3/modern/person, a name over V over uri), and no predicate on that path asks it to be a uri. A name
            // over a base type has no predicate above it, and an instruction is compared by name alone
            if (rhs.isType() && rhs.asType().isNominal()) {
                final Type type = rhs.asType();
                return countsWithin(lhs, rhs) && lhs.testNominally(rhs) && (lhs.isCall()
                        || BASE_TYPES.contains(rhs.tid().basePath()) || (lhs.isObjs() ?
                        lhs.stream().allMatch(one -> null == Type.Helper.rejectedBy(one, type)) :
                        null == Type.Helper.rejectedBy(lhs, type)));
            }
            // if (!lhs.baseTypeID().test(rhs.baseTypeID()))
            //    return false;
            // if (!lhs.isObjCall() && rhs.isType() && rhs.asType().isNominal() &&
            //         ((lhs.isType() && lhs.asType().isRefinementOf(rhs.asType())) ||
            // (lhs.type().isRefinementOf(rhs.asType()))))
            //    return false;
            // ── same-VID fast-path (coefficient + predicate guard) ──
            if (null != lhs.vid() && Objects.equals(lhs.vid(), rhs.vid())) return lhs.c().within(rhs.c()) &&
                    (!rhs.isType() || !rhs.asType().hasPredicate() ||
                            (lhs.isType() && Objects.equals(lhs.asType().predicate(), rhs.asType().predicate())));

            // ── ObjCall handling ──
            if (rhs.isObjCall() && !rhs.asCall().isPredicate(lhs)) {
                return ((!Typer.Helper.instDom() || Obj.Helper.specificType(lhs).test(rhs.dom())) &&
                        (!Typer.Helper.instRng() || Obj.Helper.specificType(lhs).test(rhs.rng())));
            }

            // ── non-base type with TID→VID match: predicate-aware early exit ──
            if (rhs.isType()) {
                final Type rhsType = rhs.asType();
                if (!lhs.isCall() && rhsType.isNominal()) {
                    return Type.Helper.nominalTypeChecker(lhs, rhsType);
                } else if (!rhs.asType().isBaseType() && Type.Helper.testByIdentity(lhs.tid(),
                                                                                    rhs.vid())) { // identity, not a claim: erasure is explicit here
                    // a name match says nothing of multiplicity: the coefficient is judged as on the nominal path. A
                    // stream is one of the type only when the type holds every obj in it: a type applied filters a
                    // stream obj by obj (Type.apply), so anything left over said only that SOME obj was one, and a
                    // stream's tid is the sum of its objs' ({/m/rec,being}), which a name matches when one summand
                    // does. P(a+b) = a+b exactly when P(a) = a and P(b) = b: {being::[age=>29],[blah=>'stuff']} is no
                    // being{+}::T
                    return countsWithin(lhs, rhs) && (rhs.asType().isRootType() || !rhs.asType().hasPredicate() ||
                            (lhs.isType() ? Objects.equals(lhs.asType().predicate(), rhs.asType().predicate()) :
                                    lhs.isObjs() ? lhs.stream().allMatch(one -> !rhs.asType().apply(one).isNothing()) :
                                            !rhs.asType().apply(lhs).isNothing()));
                }
            }

            // ── URI structural match ──
            if (rhs.isUri() && lhs.isUri() && !lhs.uriValue().test(rhs.uriValue()) &&
                    !lhs.uriValue().big().test(rhs.uriValue().big())) return false;

            // ── lhs is ObjCall ──
            if (lhs.isObjCall()) return lhs.tid().c().within(rhs.tid().c());

            // ── rhs is ObjCall: apply and recurse on range ──
            if (rhs.isObjCall()) return rhs.apply(lhs).test(rhs.rng());

            // ── coefficient bounds ──
            if (!countsWithin(lhs, rhs)) return false;

            // ── root type (T::T or ALL without predicate) accepts everything ──
            if (rhs.isType() && !rhs.asType().hasPredicate() &&
                    (rhs.asType().isRootType() || rhs.tid().equals(ALL) || Objects.equals(rhs.vid(), ALL))) return true;

            // ── delegate type-specific logic ──
            if (rhs.isType()) return Type.Helper.typeCheck(lhs, rhs);

            // ── fallback: TID + JVM equality ──
            if (!lhs.tid().test(rhs.tid())) return false;
            if (lhs.isUri() && rhs.isUri()) return lhs.uriValue().big().test(rhs.uriValue().big());
            if (lhs.isObjs() && rhs.isObjs()) {
                return Objects.equals(IteratorUtil.set(lhs.objsValue().iterator()),
                                      IteratorUtil.set(rhs.objsValue().iterator()));
            }
            return Objects.equals(lhs.jvm(), rhs.jvm());
        }

        public static boolean isAutoPointer(final Obj obj) {
            return obj.tid().basePath().equals(AUTO_FROM_INST_TID) || obj.tid().basePath().equals(AUTO_AT_INST_TID);
        }

        public static boolean isPointer(final Obj obj) {
            return obj.tid().path().equals(FROM_INST_TID.path()) ||
                    obj.tid().path().equals(AT_INST_TID.path()); // potentially much faster than basePath().equals()
        }

        public static fURI autoPointerVID(final Obj autoPointerInst) {
            return autoPointerInst.asInst().arg(0).uriValue();
        }

        public static Optional<Obj> getAuto(final Obj obj) {
            if (isAuto(obj)) return Optional.of(obj.asInst().arg(0));
            else return Optional.empty();
        }

        public static Optional<fURI> getAutoPointer(final Obj obj) {
            if (isAutoPointer(obj)) return Optional.of(autoPointerVID(obj));
            else return Optional.empty();
        }

        public static Optional<fURI> getPointer(final Obj obj) {
            if (isAutoPointer(obj)) return Optional.of(autoPointerVID(obj));
            else if (isPointer(obj)) return Optional.of(obj.asInst().arg(0).uriValue());
            else return Optional.empty();
        }

        /**
         * AN OBJ HASHES WHAT {@link #objEquals} COMPARES (Marko, 2026-12-24): its vid, its tid and its value, as an inst, a
         * type and a bag hash their vid. A hash of the value alone put every copy of a value in one bucket whatever its
         * vid, and a read anchors each member at its own: the Grateful Dead's 8049 edges fell into 87 buckets, and bulking
         * them compared 7.8 million pairs that equals tells apart by the vid. Every zero-coefficient obj is the one zero
         * ({@code int{0} == str{0} == noobj}), and {@link #objEquals} says so, so every zero hashes as noobj: an
         * {@code int{0}} key must find a {@code noobj} one.
         */
        public static int objHashCode(final Obj obj) {
            return obj.isNoObj() ? noobj().hashCode() : Objects.hash(obj.vid(), obj.tid(), obj.jvm());
        }

        public static boolean objEquals(final Obj obj, final Object other) {
            if (obj == other) return true;
            if (!(other instanceof Obj otherObj)) return false;
            if (obj.isNoObj() && otherObj.isNoObj()) return true;
            if (!Objects.equals(obj.vid(), otherObj.vid())) return false;
            if (obj.isObjs() && otherObj.isObjs()) {
                final Set<Obj> objSet = new HashSet<>(obj.jvm());
                final Set<Obj> otherSet = new HashSet<>(otherObj.jvm());
                return objSet.equals(otherSet);
            }
            /* if (obj.isObjs() || otherObj.isObjs()) {
                return Objects.equals(objs(obj), objs(otherObj));
            }*/
            return Objects.equals(obj.tid(), otherObj.tid()) && Objects.equals(obj.jvm(), otherObj.jvm());
        }

        public static boolean objcLessEquals(final Obj obj, final Object other) {
            return other instanceof Obj && ((obj.isNoObj() && ((Obj) other).isNoObj()) ||
                    (Objects.equals(obj.tid().one(), ((Obj) other).tid().one()) && // TODO: no vid checked ...
                            Objects.equals(obj.jvm(), ((Obj) other).jvm())));
        }

        public static String objToString(final Obj obj) {
            // THE SERIALIZER IS ASKED FOR WHEN WRITING, never held in a static: ObjmtronSerializer builds its instance
            // from objs, so when it is the first to load it initializes this Helper mid-build, and a static read of
            // single() there kept null for the life of the JVM (every later VM boot in that test fork failed)
            return ObjmtronSerializer.single().write(obj);
        }

        /**
         * A DIFF EXPLAINS A MISMATCH AND NEVER REPLACES IT: the diff a mismatch report draws, rendered for a message
         * ({@link ObjmtronUISerializer#diagnostic}), or, when computing or drawing it throws, its failure in its place, so
         * the report keeps the verdict it explains and the exception that raised it. A type mismatch draws one
         * ({@link #objTypeCheck}), and so does an instruction whose computed args miss its declared ones (Processor).
         */
        public static String diffText(final Supplier<Obj> diff) {
            try {
                return ObjmtronUISerializer.diagnostic().write(diff.get());
            } catch (final RuntimeException whyless) {
                return "diff failed: " + whyless.getMessage();
            }
        }

        /**
         * Check that {@code obj} satisfies its declared type (when type-checking is enabled).
         * Throws {@link MTronException} on failure. Does NOT trigger a space write.
         */
        public static void objTypeCheck(final Obj obj) {
            if (Machine.loaded() && null != obj.jvm() && !obj.isType() && !obj.isNoObj() && !obj.isCall() &&
                    !obj.isInstSet() && !obj.isFail() &&
                    !ObjFactory.Helper.baseTID(obj).test(obj.type().baseTypeID().basePath()))
                throw new TypeMismatchException(obj, obj.type(), "%s [%s] is not a %s", obj,
                                                obj.jvm().getClass().getSimpleName().toLowerCase(), obj.type());
            if (!obj.isType() && obj.tid().isGeneric())
                throw new TypeMismatchException(obj, obj.type(), "%s value can not be typed generic %s::T", obj.jvm(),
                                                obj.tid());
            if (Typer.Helper.typePred()) {
                // A GENERIC POLY BINDS AT CONSTRUCTION. A poly written WITH a value is a declaration, not a free
                // signature: `lst[A,A]::[1,2]` gives both indices one type, so the value's own elements decide that A
                // is int and the value is then typed `lst[int,int]` (its tid, and so what .type() reports). This is
                // the same path a concrete poly takes — a value that contradicts the declaration (`lst[A,A]::[1,'x']`)
                // or does not fill every index (`lst[A,B]::[1]`) keeps its declared tid and is failed by the verdict
                // below, so there is ONE error for "the value does not match the poly", whether the poly was concrete
                // or bound-from-generics. `rec` is deliberately not bound: its bracket names fields.
                final boolean genericPoly = Machine.loaded() && obj.isLst() && obj.tid().hasPoly() &&
                        Lst.Helper.hasGenericSlot(obj.tid().poly());
                final fURI boundTID = genericPoly ? Lst.Helper.boundTID(obj.asLst(), obj.tid()) : obj.tid();
                if (null != boundTID && !boundTID.equals(obj.tid())) obj.selfTID(boundTID);
                // ONE resolution serves the verdict AND the message. obj.type() is a live registry read, so a
                // second call can answer a DIFFERENT type than the one the verdict was computed against -- the
                // error then prints a type the verdict never saw, and its field diff shows no mismatch.
                // AN INSTRUCTION IS NOT RESOLVED (2026-12-26): its tid is its contract (/m/inst/as?dom=..&rng=..), which
                // read as a type's name answered the operation's family and then an ephemeral label, which convicts
                // nothing, for every instruction built, and watched the operation's path in the type graph
                final Type declared = Machine.loaded() && !obj.isInstSet() && !obj.isNoObj() && !obj.isType()
                        && !obj.isInst() ? obj.type() : null;
                // A SUM NARROWS AT CONSTRUCTION (Marko, 2026-12-26: <{nat,negative}>::10 constructs as nat::10;
                // 2026-12-27: "ab::1 ==>1"): a value built under a sum, where type_pred type checks construction, is
                // built as the one term that holds it, so it carries that term's name, never the sum's. A sum whose
                // own predicate does not hold it refuses it below
                final Type objType = null != declared && declared.tid().hasBranches() && obj.test(declared) ?
                        narrowed(obj, declared) : declared;
                // AN EPHEMERAL LABEL CANNOT CONVICT. the resolution answers a label (tid==vid, no predicate)
                // exactly when the registered form is unreachable at this instant -- a forward reference still
                // being declared, or a resolution racing the registration. testing a structural instance
                // against the label rejects it for a reason no diff can show, so a label's verdict is
                // "unverifiable", never "mismatch" -- the leniency the nominal fallthrough already gives these.
                if (null != objType && !objType.isEphemeral() && (null == boundTID || !obj.test(objType))) {
                    if (obj.isPolyStruct()) {
                        // THE VERDICT EXECUTES, THE DIFF COMPARES. the test path runs the type's predicate call
                        // through the processor (Type.apply -> obj.test(predicate().apply(obj))), while the
                        // recursion diff below only matches structures -- so when predicate EXECUTION is what failed
                        // (an unresolved isa inst, a deref the resolver cannot reach), the diff shows
                        // every field matching and the real reason lives in the apply result: a fail carries the
                        // resolver's own exception, which the boolean verdict swallows. re-run the apply here,
                        // for the message alone.
                        String applyNote = "";
                        try {
                            final Obj applied = objType.apply(obj);
                            if (applied.isFail() && null != applied.failValue()) applyNote =
                                    "\n" + indent("predicate apply failed: " + applied.failValue().getMessage(), 2);
                            else if (applied.isNoObj())
                                applyNote = "\n" + indent("predicate apply failed on execution", 2);
                            else if (!obj.test(applied))
                                applyNote = "\n" + indent("predicate apply failed on coercion: " + applied, 2);
                            else if (objType.vid().hasPoly())
                                applyNote = "\n" + indent("predicate apply failed on poly", 2);
                            // a predicate that passes adds no note: the structure matches and a name or a count does not,
                            // which the diff below marks (Marko, 2027-01-01, of the note that named a corrupted instset:
                            // "odd terminology")
                        } catch (final RuntimeException whyless) {
                            applyNote = "\n" + indent("predicate apply failed on re-run: " + whyless.getMessage(), 2);
                        }
                        // the type and the traversal that failed are the whole content of this message, and both are
                        // deep structures.  Rendered through toString() each collapsed onto ONE line — the type
                        // ran to ~600 columns and its diff to a run-on of nested parens — so the console showed a
                        // wall that wrapped into something no reader could follow.  toString() is the PLAIN
                        // serializer (legal mtron, deliberately one line); the diagnostic instance nests and
                        // indents, and — this text travels to logs, tests and other processes — carries no link
                        // or color markup.
                        final String matchDiffString = diffText(() -> Poly.Helper.diffTypeRecursion(obj, objType));
                        final String objTypeString = ObjmtronUISerializer.diagnostic().write(objType);
                        // the refused obj named by its base type for this message alone, on a copy in place: tid() is a
                        // construction, which writes its copy at the obj's vid, and at a ?incrq vid mints the element the
                        // type has just refused
                        final String objTidString = ObjmtronUISerializer.diagnostic().write(obj.clone().selfTID(obj.baseTypeID()));
                        final int width =
                                Math.max(Math.max(CommonUtil.width(matchDiffString), CommonUtil.width(objTypeString)),
                                         CommonUtil.width(objTidString));
                        // the bracketed wrapper is what makes indent() reach the FIRST line too: indent() leaves
                        // line one alone, so an unwrapped type would hang at column 0 while its every
                        // continuation sat at column 2.
                        throw new TypeMismatchException(obj, objType, "obj does not match %s::T\n%s\n%s\n%s\n%s\n%s%s",
                                                        obj.tid(), indent("[" + objTidString, 2), indent("X=>", 6), indent(objTypeString, 2),
                                                        indent("─".repeat(width), 2), indent(matchDiffString + "]", 2), applyNote);
                    } else {
                        // name the level that rejected the value, not just the leaf. A type's constraints are
                        // its whole predicate stack, so for a nested stack the leaf may be the very predicate
                        // that PASSED — young::-3 fails nat's ?>=0 while young's own ?<25 accepts it.
                        final Type attemptedType = objType;
                        final Type rejectedAt = Type.Helper.rejectedBy(obj, attemptedType);
                        final String level = (null == rejectedAt || rejectedAt.equals(attemptedType)) ? "" :
                                "%n\trejected at the %s level of the predicate stack (%s)".formatted(
                                        null == rejectedAt.vid() ? "root" : rejectedAt.vid().name(), rejectedAt);
                        throw new TypeMismatchException(obj, attemptedType, "%s is not a %s%s",
                                                        obj.selfTID(obj.baseTypeID()), attemptedType, level);
                    }
                }
            }
        }

        /**
         * THE TERM A VALUE BUILT UNDER A SUM IS BUILT AS (objTypeCheck): the one term of the sum that holds one of the
         * value as it is ({@link Type.Helper#termsHolding}), the value keeping its own count (Marko, 2026-12-27: "ab{2}::1 is
         * int{2}::1"): {@code sum_n::1} is {@code nat_a::1}, {@code ab::1} is {@code 1}. Several holding terms are
         * ambiguous and refuse it ({@code nn::1} under {@code <{nat_a,nat_b}>::T@nn} is a nat_a and a nat_b), and so does
         * none: a value its literal tags with a sum's own label passes that label by name and count.
         */
        private static Type narrowed(final Obj obj, final Type sum) {
            final Set<Type> holding = Type.Helper.termsHolding(obj, sum);
            if (holding.size() > 1)
                throw new TypeMismatchException(obj, sum, "%s is ambiguous under %s: it is a %s", obj, sum,
                                                String.join(" and a ", holding.stream().map(term -> term.vid().toString()).toList()));
            if (holding.isEmpty())
                throw new TypeMismatchException(obj, sum, "%s is not a %s", obj, sum);
            obj.selfTID(termTid(holding.iterator().next(), obj.tid()));
            return obj.type();
        }

        /**
         * The tid a value built under a sum takes: the name of the term that holds it, at the value's own span and point
         * (Marko, 2026-12-27: "ab{2}::1 is int{2}::1"). Construction and the binder both re-tag with it.
         */
        private static fURI termTid(final Type term, final fURI tid) {
            return term.vid().s(tid.s()).p(tid.p());
        }

        /**
         * THE TYPE A LITERAL IS CONSTRUCTED AS (Marko, 2026-12-27: "since ab::1 is being turned into ONE path of ab, that
         * is /m/int, then it IS ONE"; "ab{2}::1 is int{2}::1"): a value literal a sum tags is typed by the one term that
         * holds it, at the literal's own count, as its construction narrows it where type_pred type checks construction
         * ({@link #objTypeCheck}), so the binder types {@code ab::1} as an int, never as the sum, whose tid counts its
         * terms. Any other obj, a literal no term or several terms hold (its construction refuses it), and any literal
         * where type_pred is off (its construction keeps the sum's name) is typed by its own id.
         */
        public static fURI constructedTypeId(final Obj obj) {
            if (!Machine.loaded() || !Typer.Helper.typePred() || null == obj.jvm() || obj.isType() || obj.isCall() ||
                    obj.isObjs() || obj.isNoObj())
                return obj.typeId();
            final fURI tid = obj.tid().removeQ(PROTO);
            if (!tid.hasBranches() && BASE_TYPES.contains(tid.basePath()))
                return obj.typeId();
            final Type declared = T(tid);
            if (!declared.tid().hasBranches())
                return obj.typeId();
            final Set<Type> holding = Type.Helper.termsHolding(obj, declared);
            return 1 == holding.size() ? termTid(holding.iterator().next(), tid) : obj.typeId();
        }

        public static void objCheckAndSave(final Obj obj) {
            objCheckAndSave(obj, null);
        }

        private static void objCheckAndSave(final Obj obj, final Obj source) {
            // A LITERAL NOT YET CONSTRUCTED (?proto) is neither judged nor written: its construction does both (construct)
            if (obj.tid().isProto())
                return;
            objTypeCheck(obj);
            // RO_TEST (read-only type-test mode): check only, skip the incidental space write
            // A Space (and an InstSet, which is a Space) is a container registered via addSpace/import, not a value
            // to be written at its own vid — writing it back into itself is what a catch-all used to swallow.
            // SELF_VID bound (a client reading a reply): the vid is the far side's address, never a write here
            if (!BootLoader.RO_TEST && !SELF_VID.isBound() && null != obj.vid() && !obj.isType() && !obj.isSpace())
                Machine.write(obj.vid(), null != source && COUNTED_RECEIVER.isBound()
                        && COUNTED_RECEIVER.get().receiver() == source && obj.vid().equals(source.vid())
                        ? COUNTED_RECEIVER.get().restore().apply(obj) : obj);
        }

        public static void objCheckAndSave(final Obj obj, final Object jvm, final fURI tid, final fURI vid) {
            objCheckAndSave(obj, jvm, tid, vid, false);
        }

        public static void objCheckAndSave(final Obj obj, final Object jvm, final fURI tid, final fURI vid,
                                           final boolean forceSave) {
            objCheckAndSave(obj, jvm, tid, vid, forceSave, null);
        }

        private static void objCheckAndSave(final Obj obj, final Object jvm, final fURI tid, final fURI vid,
                                            final boolean forceSave, final Obj source) {
            final Object oldJVM = obj.jvm();
            final fURI oldTID = obj.tid();
            final fURI oldVID = obj.vid();
            final boolean save = forceSave ||
                    (!Objects.equals(obj.vid(), vid) || !Objects.equals(obj.tid().basePath(), tid.basePath()) ||
                            !Objects.equals(obj.jvm(), jvm));
            obj.self(jvm, tid, vid);
            try {
                if (save) objCheckAndSave(obj, source);
            } catch (final MTronException e) {
                obj.self(oldJVM, oldTID, oldVID);
                throw e;
            }
        }

        public static <O extends Obj> O construct(final Class<O> clazz, final Object jvm, final fURI tid,
                                                  final fURI vid) {
            // a literal not yet constructed (?proto) is built as written: no constructor runs, nothing is judged or written
            if (null != tid && !tid.isProto()) {
                final fURI bigTID = tid.big();
                if (!BASE_TYPES.contains(bigTID.basePath()) && Machine.loaded()) {
                    Obj type = Machine.read(bigTID);
                    if (!type.isNoObj() && type.isType()) {
                        // The constructor receives the vid, but only its result belongs at that address.
                        final Obj protoObj = ScopedValue.where(SELF_VID, true).call(() -> MObjFactory.of().toObj(jvm, null, vid, clazz));
                        // the kind, never the count, as construct(Obj) asks it: a sum's base counts its terms, and the
                        // count is the type check's
                        if (!protoObj.baseTypeID().one().test(type.baseTypeID().one()))
                            throw MTronException.of("%s is not a %s".formatted(protoObj, type));
                        if (type.asType().hasConstructor()) {
                            // A REPLY READ TAKES THE VALUE AS THE FAR SIDE BUILT IT (SELF_VID bound): the far side
                            // already ran the constructor and the predicate, and wnat::3 is its answer, not an input.
                            // Rebuilt here it read wnat::4, and a rebuild that left the predicate (?<10: 9 builds 10)
                            // threw, losing the literal that carries the trip's tag. The type and the vid are attached
                            // as selfVID attaches a vid, and nothing is stored (Marko, 2026-11-22).
                            if (SELF_VID.isBound()) return protoObj.self(protoObj.jvm(), bigTID, vid);
                            final Obj built = construct(protoObj, type.asType(), bigTID, false);
                            if (built.isFail())
                                // a failed constructor must not slip past the generic return
                                // cast (it would report as a bare CCE with the cause
                                // lost) — always name the reason, type_ctor or not (the
                                // objClone sibling does exactly this)
                                throw MTronException.of("unable to construct %s::T: %s", tid, built);
                            // the literal's vid is what was built's, and what was built is written there
                            final O constructedObj = built.self(built.jvm(), built.tid(), vid);
                            // the constructor's own store, outside objCheckAndSave (a reply read returned above)
                            if (null != vid) Machine.write(vid, constructedObj);
                            return constructedObj;
                        }
                    }
                }
            }
            return MObjFactory.of().toObj(jvm, tid, vid, clazz);
        }

        /**
         * THE ONE CONSTRUCTION (Marko, 2026-12-30): what {@code type}'s constructor builds from {@code obj}, measured
         * in the type's unit first when the type is a unit ({@link Scale#convert}), named {@code name} and type
         * checked. A literal's construction ({@link #construct(Class, Object, fURI, fURI)}), a cast
         * ({@link Obj#as(Type)}) and a retag to a type with a constructor or a unit ({@link #objClone}) all build here,
         * so the type checks what its constructor built, never the input, whichever way the constructor was reached,
         * and no constructor builds a value outside its own type. A cast type checks it always, as a cast always type
         * checked what it returned; a construction and a retag type check it where type_pred type checks construction
         * ({@link #objTypeCheck}). A fail or nothing the constructor returns is returned as it is, for the caller to
         * report. The name goes on a copy of what was built, as a constructor can return an obj others hold (a constant
         * of its code, a field of its input, a stored value), and in place on an obj of a class of its own (a client
         * the constructor indexed stays the one indexed). What the type check refuses is closed, so a client the
         * constructor connected is retracted from the network, and a constructor that builds its own type again stops
         * at the clone depth limit.
         */
        public static Obj construct(final Obj obj, final Type type, final fURI name, final boolean cast) {
            final int depth = CLONE_DEPTH.get() + 1;
            if (depth > MAX_CLONE_DEPTH)
                throw MTronException.of("clone depth limit exceeded (%d) — self-referential obj at %s", MAX_CLONE_DEPTH,
                                        obj);
            CLONE_DEPTH.set(depth);
            try {
                // a constructor's work is done where it runs, so a compile that runs one is never kept
                Cache.touch();
                // A UNIT MEASURES FIRST (Marko, 2026-12-30): a value of another unit on the type's scale is measured in
                // the type's unit, and a value of another scale is refused (Scale.convert)
                final Obj measured = Scale.convert(obj, type);
                if (measured.isFail())
                    return measured;
                final Obj built = type.hasConstructor() ? type.constructor().apply(measured) : measured;
                if (built.isFail() || built.isNoObj())
                    return built;
                final Obj named = (isPlain(built) || built.isMono() ? built.clone() : built)
                        .self(built.jvm(), name, built.vid());
                try {
                    if (!cast)
                        objTypeCheck(named);
                    else if (!named.test(type))
                        throw MTronException.of("%s is not a %s [%s], built from %s", named, type,
                                                type.isNominal() ? "nominal" : "structural", obj);
                } catch (final RuntimeException refusal) {
                    try {
                        CommonUtil.close(named);
                    } catch (final RuntimeException closing) {
                        refusal.addSuppressed(closing);
                    }
                    throw refusal;
                }
                return named;
            } finally {
                CLONE_DEPTH.set(depth - 1);
            }
        }

        /**
         * Whether {@code obj} is a value {@code type} already built, which a cast does not build again (a count is not a
         * construction, {@link #objClone}): it carries the type's name, or, for a type named by its base type (one held
         * at a name it does not carry, read without that name, as {@code Machine.read(natc)} answers
         * {@code natc -> int::T[...]}), its tid names that very type ({@code natc::2}).
         */
        static boolean builtBy(final Obj obj, final Type type, final fURI name) {
            final fURI tid = obj.tid().big().one();
            return BASE_TYPES.contains(name.basePath()) ?
                    !BASE_TYPES.contains(tid.basePath()) && type.equals(Machine.read(tid)) :
                    name.one().equals(tid);
        }

        /**
         * THE OBJ A LITERAL NOT YET CONSTRUCTED CONSTRUCTS TO (Marko, 2026-12-26), and any other obj with the literals
         * in it constructed ({@link #constructInside}), which is what a statement applied by itself is: the boot
         * runner, a piped {@code -p} expression, a redirected console line and the docs pass apply a statement with no
         * instruction around it, and a code or an instruction in it is itself, its instructions constructing their own.
         * A program read builds a value literal with a type other than a base type, or a {@code @vid}, with its tid
         * marked {@code ?proto} ({@link studio.phaseshift.metatron.Tokens#PROTO}): its type's constructor has not run,
         * its type's predicate has not judged it and nothing is written at its vid. Construction does what reading it
         * did before. The literals in it are constructed first ({@link #constructInside}). An int, a bool or a rec runs
         * its type's constructor, as the reader built those through {@link #construct(Class, Object, fURI, fURI)}; a
         * str, a real, a uri, a bytes, a lst or a rel runs none, as the reader built them directly. The predicate
         * judges what results, and it is written at the vid. When that is the literal itself (no constructor ran and
         * nothing in it was replaced), the literal is constructed in place under its own lock, so two threads construct
         * it once: a copy is judged and written first, and only then is its mark removed, so whatever finds it unmarked
         * finds it judged and written, with the tid the judging gave the copy ({@code lst[A,A]::[1,2]@x} is {@code
         * lst[int,int]::[1,2]}, as type checking binds a generic lst) and the vid its write left (a {@code ?incrq}
         * anchored or, refused, cleared). Otherwise construction returns another obj (a space, a client, a value a
         * constructor computed, a rec whose inside changed), the literal keeps its mark, and the
         * instruction that took it replaces it with that obj ({@link Inst.Helper#construct(Inst)}). A type that refuses
         * the literal fails its construction, located where the literal was read: {@code error at line 3, col 12: 2 is
         * not a time::T[…]@day}, then {@code while constructing: day::2}.
         */
        public static Obj construct(final Obj obj) {
            final fURI tid = obj.tid();
            if (null == tid || !tid.isProto())
                return constructInside(obj);
            final fURI constructed = tid.removeQ(PROTO);
            final fURI big = constructed.big();
            final Obj type = BASE_TYPES.contains(big.basePath()) || !Machine.loaded() ? noobj() : Machine.read(big);
            // the kinds the reader built through construct(Class, ...), so their types' constructors ran as they were read
            final boolean constructs = obj.isInt() || obj.isBool() || obj.isRec();
            final Object jvm = obj.jvm();
            final Object parts = constructInside(obj).jvm();
            if (constructs && (parts != jvm || type.isType() && type.<Type>as().hasConstructor())) {
                // a refusal names the type by its short name, as the reader named a type written short, when that name
                // reads back as this type: a small uri of two big uris reads back as the core instruction set's (redirect)
                final fURI small = constructed.small();
                final fURI named = constructed.equals(small.big()) ? small : constructed;
                return located(obj, () -> construct(obj.getClass(), parts, named, obj.vid()));
            }
            if (parts != jvm)
                return located(obj, () -> MObjFactory.of().toObj(parts, constructed, obj.vid(), obj.getClass()));
            synchronized (obj) {
                if (!obj.tid().isProto())
                    return obj;
                return located(obj, () -> {
                    // the kind, never the count: a sum's base is the root at its terms' count (</m/{int,str}>::T@ab's is
                    // #{2}), and ab::1 is one obj. The count is the type check's below, asked where type_pred is on, as
                    // it is for a str or a real, which this check never asked
                    if (constructs && type.isType() && !obj.baseTypeID().one().test(type.baseTypeID().one()))
                        throw MTronException.of("%s is not a %s".formatted(obj.clone().self(jvm, obj.baseTypeID(), obj.vid()), type));
                    final Obj judged = obj.clone().self(jvm, constructed, obj.vid());
                    objCheckAndSave(judged);
                    // the copy's state is the literal's: type checking may bind its tid, and the write may anchor it at
                    // a ?incrq's id or clear its vid (a refused write names nothing), as the write left the copy
                    return obj.self(judged.jvm(), judged.tid(), judged.vid());
                });
            }
        }

        /**
         * The construction of {@code literal}, and a refusal of it located where the literal was read: the line and
         * column that are its mark's value ({@link studio.phaseshift.metatron.Tokens#PROTO}), the refusal, and the
         * literal as written. A refused construction leaves the literal marked, so its mark still states where. An
         * interrupt keeps its thread interrupted, as a write's does ({@link Machine#write}).
         */
        private static Obj located(final Obj literal, final Supplier<Obj> construction) {
            try {
                return construction.get();
            } catch (final RuntimeException refusal) {
                final String[] read = literal.tid().qMap().getOrDefault(PROTO, "").split(",");
                final String location = 2 == read.length ? "error at line %s, col %s: ".formatted(read[0], read[1]) : "";
                throw MTronException.keepInterrupt(MTronException.of(refusal, "%s%s%n\twhile constructing: %s", location,
                                                                     refusal.getMessage(), literal));
            }
        }

        /**
         * WHETHER EVERY LITERAL IN {@code obj} IS CONSTRUCTED: obj itself, and at any depth of rec, lst, rel or bag the
         * literals in it ({@link #construct(Obj)}). A rec, a lst, a rel or a bag is no literal marked itself
         * ({@code ?proto}), but the literals in it are. Only a plain one is looked into ({@link #isPlain}): a code, an
         * instruction or a type never is, since an instruction constructs its own arguments when it applies, nor is an
         * obj a constructor made (a space, a plan, a cut). A lst or a rec whose parts are no polys, as an instruction's
         * arguments usually are, is searched making nothing.
         */
        public static boolean isConstructed(final Obj obj) {
            if (isMarked(obj))
                return false;
            if (!isPlain(obj))
                return true;
            if (obj.isLst()) {
                boolean nested = false;
                for (final Obj part : obj.<List<Obj>>jvm()) {
                    if (isPlain(part))
                        nested = true;
                    else if (isMarked(part))
                        return false;
                }
                if (!nested)
                    return true;
            } else if (obj.isRec()) {
                boolean nested = false;
                for (final Map.Entry<Obj, Obj> entry : obj.<Map<Obj, Obj>>jvm().entrySet()) {
                    final Obj key = entry.getKey();
                    final Obj value = entry.getValue();
                    if (isPlain(key) || isPlain(value))
                        nested = true;
                    if (!isPlain(key) && isMarked(key) || !isPlain(value) && isMarked(value))
                        return false;
                }
                if (!nested)
                    return true;
            }
            return new Search().constructed(obj);
        }

        /**
         * Whether {@code obj} is a literal not yet constructed. A bag never is: its tid is derived from its members
         * (MObjs.tid), so it is not read to ask.
         */
        private static boolean isMarked(final Obj obj) {
            if (obj.isObjs())
                return false;
            final fURI tid = obj.tid();
            return null != tid && tid.isProto();
        }

        /**
         * ONE SEARCH FOR LITERALS NOT YET CONSTRUCTED ({@link #isConstructed}), each poly looked into once, by identity: a
         * word repeats a sub-word as one obj (a power, Lst.Helper.power), so a search of {@code [[x,y]{100}]{100}} looks
         * into its two words, never its 20,000 letters.
         */
        private static final class Search {
            private final Set<Obj> seen = Collections.newSetFromMap(new IdentityHashMap<>());

            private boolean constructed(final Obj obj) {
                if (isMarked(obj))
                    return false;
                if (!isPlain(obj) || !this.seen.add(obj))
                    return true;
                if (obj.isLst()) {
                    for (final Obj part : obj.<List<Obj>>jvm())
                        if (!this.constructed(part))
                            return false;
                    return true;
                }
                if (obj.isRec()) {
                    for (final Map.Entry<Obj, Obj> entry : obj.<Map<Obj, Obj>>jvm().entrySet())
                        if (!this.constructed(entry.getKey()) || !this.constructed(entry.getValue()))
                            return false;
                    return true;
                }
                if (obj.isRel())
                    return this.constructed(obj.relValue().get0()) && this.constructed(obj.relValue().get1());
                for (final Obj part : obj.stream().toList())
                    if (!this.constructed(part))
                        return false;
                return true;
            }
        }

        /**
         * {@code obj} WITH THE LITERALS IN IT CONSTRUCTED, inside out, at any depth of rec, lst, rel or bag
         * ({@link #isConstructed}), and {@code obj} itself when none was: a literal's construction constructs the
         * literals in it first, as reading them once constructed them first, so {@code fsspace::[q=>[mimeq::[=>]]]@x}
         * hands its constructor a mimeq that is one, and an instruction constructs the literals in its arguments
         * ({@link Inst.Helper#construct(Inst)}). A rec, a lst, a rel or a bag that a literal in it changed is a new one.
         * A sub-word a word repeats is constructed once, by identity, and the same obj stands in each of its slots.
         */
        public static Obj constructInside(final Obj obj) {
            return constructInside(obj, new IdentityHashMap<>());
        }

        private static Obj constructInside(final Obj obj, final Map<Obj, Obj> constructed) {
            if (!isPlain(obj))
                return obj;
            final Obj known = constructed.get(obj);
            if (null != known)
                return known;
            boolean changed = false;
            final Obj inside;
            if (obj.isObjs()) {
                final List<Obj> members = new ArrayList<>();
                for (final Obj member : obj.stream().toList()) {
                    final Obj part = constructAll(member, constructed);
                    changed |= part != member;
                    members.add(part);
                }
                inside = changed ? objs(members) : obj;
            } else if (obj.isRec()) {
                final Map<Obj, Obj> entries = new LinkedHashMap<>();
                for (final Map.Entry<Obj, Obj> entry : obj.<Map<Obj, Obj>>jvm().entrySet()) {
                    final Obj key = constructAll(entry.getKey(), constructed);
                    final Obj value = constructAll(entry.getValue(), constructed);
                    changed |= key != entry.getKey() || value != entry.getValue();
                    entries.put(key, value);
                }
                inside = changed ? obj.clone().self(entries, obj.tid(), obj.vid()) : obj;
            } else if (obj.isLst()) {
                final List<Obj> members = new ArrayList<>();
                for (final Obj member : obj.<List<Obj>>jvm()) {
                    final Obj part = constructAll(member, constructed);
                    changed |= part != member;
                    members.add(part);
                }
                inside = changed ? obj.clone().self(members, obj.tid(), obj.vid()) : obj;
            } else if (obj.isRel()) {
                final Pair<Obj, Obj> ends = obj.relValue();
                final Obj first = constructAll(ends.get0(), constructed);
                final Obj second = constructAll(ends.get1(), constructed);
                inside = first != ends.get0() || second != ends.get1() ?
                        obj.clone().self(Pair.with(first, second), obj.tid(), obj.vid()) : obj;
            } else
                inside = obj;
            constructed.put(obj, inside);
            return inside;
        }

        /**
         * Whether {@code obj} is a rec, a lst, a rel or a bag as the parser builds one, plain, and not an obj of a class
         * of its own that is kept as one (a space, a plan, a cut, a vec).
         */
        private static boolean isPlain(final Obj obj) {
            final Class<?> kind = obj.getClass();
            return kind == MRec.class || kind == MRecSingle.class || kind == MLst.class || kind == MRel.class
                    || kind == MObjs.class;
        }

        /**
         * {@code obj} constructed and the literals in it ({@link #construct(Obj)}, {@link #constructInside}), once per
         * obj in one search ({@code constructed}).
         */
        private static Obj constructAll(final Obj obj, final Map<Obj, Obj> constructed) {
            if (!isMarked(obj))
                return constructInside(obj, constructed);
            final Obj known = constructed.get(obj);
            if (null != known)
                return known;
            final Obj built = construct(obj);
            constructed.put(obj, built);
            return built;
        }

        /**
         * Clone recursion depth — a self-referential obj (an inst whose tid is
         * {@code #{*}} references the inst itself) re-enters objClone without
         * end; the gauge turns that runaway into a named failure instead of a
         * StackOverflowError.
         */
        private static final int MAX_CLONE_DEPTH = 128;

        private static final ThreadLocal<Integer> CLONE_DEPTH = ThreadLocal.withInitial(() -> 0);

        public static <O extends Obj> O objClone(final Obj obj, final Object jvm, final fURI tid, final fURI vid) {
            final int depth = CLONE_DEPTH.get() + 1;
            if (depth > MAX_CLONE_DEPTH)
                throw MTronException.of("clone depth limit exceeded (%d) — self-referential obj at %s", MAX_CLONE_DEPTH,
                                        obj);
            CLONE_DEPTH.set(depth);
            try {
                // A COUNT IS NOT A CONSTRUCTION: when the target names the SAME type and only the
                // coefficient (or span) moved, the obj is retagged below, never lifted through the type's
                // constructor a second time. The constructor's dom takes a single copy (ALL.maybe), so
                // re-lifting a {2} instance compressed its lhs with c(one), which re-entered this branch
                // with the same count and cloned forever (a read's post-read bulking of two analyzers). NOR IS A CALL'S OR
                // A BASE TYPE'S: an instruction's tid names its operation, whose read is an instruction lookup with no
                // constructor in it (2026-12-25: a fifth of a compile, every clone the rewriter and resolver make), and a
                // base type has none (construct)
                if (!obj.isCall() && !tid.isProto() && !BASE_TYPES.contains(tid.basePath())
                        && !Objects.equals(tid, obj.tid()) && !Objects.equals(tid.one(), obj.tid().one())) {
                    final Obj type = Machine.read(tid);
                    if (!type.isNoObj() && type.isType()
                            && (type.<Type>as().hasConstructor() || (obj.isReal() && null != Scale.unit(type.<Type>as())))) {
                        // a retag that builds type checks what it built, as a construction does (construct), and a
                        // retag to a unit measures in it
                        final Obj built = construct(obj, type.asType(), tid, false);
                        if (built.isFail()) throw MTronException.of(built.<Fail>as().jvm());
                        return (O) built;
                    }
                }
                if (null != jvm && !Objects.equals(jvm, obj.jvm()) || !Objects.equals(tid, obj.tid()) ||
                        tid.isProto() != obj.tid().isProto() || !Objects.equals(vid, obj.vid())) {
                    try {
                        final O clone = (O) obj.clone();
                        objCheckAndSave(clone, jvm, tid, null == vid || vid.isEmpty() ? null : vid, false, obj);
                        // a value cast to a sum is narrowed to the term that holds it (objTypeCheck), whose name it keeps
                        return (O) (clone.tid().equals(tid.big()) || T(tid).tid().hasBranches() ? clone :
                                clone.selfTID(tid));
                    } catch (final Exception e) {
                        throw MTronException.of(e);
                    }
                }
                return (O) obj;
            } finally {
                CLONE_DEPTH.set(depth - 1);
            }
        }

        /**
         * A DEEP clone of {@code obj}, unbounded — see {@link #deepClone(Obj, long)}.
         */
        public static Obj deepClone(final Obj obj) {
            return deepClone(obj, Long.MAX_VALUE);
        }

        /**
         * A deep copy of {@code obj} to {@code depth} container levels, with NO vid — one that kept it would overwrite the original at that address, which is the {@code *} (anonymous copy) side rather than the {@code @} (write-back) side.
         */
        public static Obj deepClone(final Obj obj, final long depth) {
            if (null == obj) return noobj();
            final int nested = DEEP_CLONE_DEPTH.get() + 1;
            if (nested > MAX_DEEP_CLONE_DEPTH)
                // name the obj by tid and vid: rendering a cyclic obj trips the serializer's own guard in place of this
                // one
                throw MTronException.of("deep clone depth limit exceeded (%d) — self-referential obj %s@%s",
                                        MAX_DEEP_CLONE_DEPTH, obj.tid(), obj.vid());
            DEEP_CLONE_DEPTH.set(nested);
            try {
                if (obj.isObjs())
                    // materialized, not lazy: the stream must be consumed inside this thread-local frame
                    return objs(obj.stream().map(member -> deeper(member, depth)).toList());
                if (obj.isRec()) {
                    // raw recValue, not elements(): elements() multiplies each child's coefficient by the container's
                    final Map<Obj, Obj> container = new LinkedHashMap<>();
                    obj.recValue().forEach((key, value) -> container.put(key, deeper(value, depth - 1)));
                    return obj.clone().self(container, obj.tid(), null);
                }
                if (obj.isLst()) {
                    final List<Obj> container = new ArrayList<>(obj.lstValue().size());
                    obj.lstValue().forEach(member -> container.add(deeper(member, depth - 1)));
                    return obj.clone().self(container, obj.tid(), null);
                }
                if (obj.isRel()) {
                    final Pair<Obj, Obj> sides = obj.relValue();
                    return obj.clone().self(Pair.with(deeper(sides.get0(), depth - 1), deeper(sides.get1(), depth - 1)),
                                            obj.tid(), null);
                }
                return null == obj.vid() ? obj.clone() : obj.clone().selfVID(null);
            } finally {
                DEEP_CLONE_DEPTH.set(nested - 1);
            }
        }

        /**
         * the bound an unbounded deep clone descends before the structure is a cycle rather than a nesting
         */
        private static final int MAX_DEEP_CLONE_DEPTH = 128;

        private static final ThreadLocal<Integer> DEEP_CLONE_DEPTH = ThreadLocal.withInitial(() -> 0);

        /**
         * One level down: {@code depth} goes negative at the bound, and a negative depth means the recursion has
         * bottomed out there, so the child is shared as it stands rather than rebuilt.
         */
        private static Obj deeper(final Obj obj, final long depth) {
            return depth < 0 ? obj : deepClone(obj, depth);
        }
    }

    final class ObjType {
        // A URI'S >> IS ITS OWN CONTRACT (Marko, 2026-12-27): the traversal of the uri graph is uri's rshift
        // (mInsts.uri_insts) and a datetime's field selection is datetime's (mathInstSet), so each has laws of its own
        private static final BiFunction<Obj, Inst, Obj> RSHIFT = (lhs, inst) -> {
            if (lhs.isRec())
                return Rec.Helper.rshiftRec(lhs.asRec(), inst.arg(0));
            else if (lhs.isLst())
                return Lst.Helper.rshiftLst(lhs.asLst(), inst.arg(0));
            else if (lhs.isRel() && null == lhs.vid())
                return Rel.Helper.rshiftRel(lhs.asRel(), inst.arg(0));
            else if (lhs.isObjs())
                return objs(lhs.asObjs().stream().flatMap(o -> inst.apply(o).stream()));
            // A CALL BOUND ON A GUESS RUNS THE CONTRACT ITS OBJ'S TYPE DECLARES: after a step it could not bind, the
            // compiler binds this contract against #, and run time does not dispatch the call again, so an obj that is no
            // rec, lst, relation at no address or stream (each stepped into above, whatever its type) and whose type
            // declares an rshift of its own (a uri's traversal, a datetime's field selection, an edge of a graph's
            // property read, pgrph:E's) is handed to that contract. A relation at an address that declares none steps
            // into its domain, as one at no address does
            final Inst own = instB(RSHIFT_INST_TID, inst.args()).resolve(lhs);
            if (own.hasf() && !own.f().equals(inst.f()))
                return own.apply(lhs);
            return lhs.isRel() ? Rel.Helper.rshiftRel(lhs.asRel(), inst.arg(0)) : noobj();
        };

        /** The built-in take body returns the selected objs. Window rewrites recognize it by identity. */
        public static final BiFunction<Obj, Inst, Obj> TAKE = (lhs, inst) -> lhs.take(cInt.of(inst.arg(0).intValue())).get0();
        /** The built-in skip body returns the remaining objs. Window rewrites recognize it by identity. */
        public static final BiFunction<Obj, Inst, Obj> SKIP = (lhs, inst) -> lhs.take(cInt.of(inst.arg(0).intValue())).get1();
        /** The built-in range body, identified by the serializer when dispatch resolves a range. */
        public static final BiFunction<Obj, Inst, Obj> RANGE = (lhs, inst) ->
                lhs.take(cInt.of(inst.arg(0).intValue())).get1().take(cInt.of(inst.arg(1).intValue())).get0();
        private static final BiFunction<Obj, Inst, Obj> COUNT = (lhs, inst) -> inst.seed().jvm(lhs.stream()
                .reduce(inst.seed(), (a, b) -> jnt(a.intValue() + Obj.Helper.copies(b).bound())).intValue());

        /** A literal forward take consumes one prefix. Negative and computed bounds need the ordinary gather. */
        public static Long takeLimit(final Inst inst) {
            if (!TAKE_INST_TID.equals(inst.tid().basePath()) || (inst.hasf() && inst.f().func() != TAKE)
                    || !inst.tid().s().isOne() || !inst.tid().p().isOne() || inst.args().count() != 1)
                return null;
            final Obj count = inst.arg(0);
            return count.isInt() && count.intValue() >= 0L ? count.intValue() : null;
        }

        /** How many leading unit members the selected gather can use by count alone. */
        public static long skipLimit(final Inst inst) {
            if (!inst.hasf() || !inst.tid().s().isOne() || !inst.tid().p().isOne()) return 0;
            if (inst.f().func() == COUNT) return Long.MAX_VALUE;
            if (inst.f().func() == RANGE && (!inst.arg(1).isInt() || inst.arg(1).intValue() < 0)) return 0;
            return (inst.f().func() == SKIP || inst.f().func() == RANGE) && inst.arg(0).isInt()
                    ? Math.max(0L, inst.arg(0).intValue()) : 0;
        }

        /**
         * Whether dispatch selected one of the built-in coefficient windows, including in a child machine.
         */
        public static boolean isWindow(final Inst contract) {
            return contract.hasf() && (contract.f().func() == TAKE || contract.f().func() == SKIP);
        }

        public static Set<Inst> insts() {
            // THE TYPERS — as, type(), vid() and tid() have the OBJECT'S TYPE/IDENTITY as their subject, not its
            // value: each retypes the ONE obj, so they are opaque to a wrapper's {self} ∪ components fan-out, and the
            // rewriter neither floats one across a coefficient change nor merges two of them (Inst.Form.typer).
            // Declared here, beside the registrations below, because the facet is per OPERATION: every
            // specialization of `as` carries it (the `::` construction included) — a form is a fact about the
            // op, not about one dom/rng registration.
            InstBuilder.declareForm(Inst.Form.typer, AS_INST_TID, TYPE_INST_TID, PARENT_INST_TID, VID_INST_TID, TID_INST_TID);
            return new LinkedHashSet<>(List.of(InstBuilder.build().tid(NATIVE_INST_TID).dom(A.maybe(), "any obj")
                                                       .rng(B.maybeSome(), "the objs parsed from the command output")
                                                       .argLst(STR_TYPE, "the command to execute")
                                                       .desc("a command execution function \\(f(x) \\mapsto x'\\): executes the arg command and parses its output as objs")
                                                       .body((lhs, inst) -> {
                                                           final Str command = inst.arg(0).asStr();
                                                           return MTronException.wrap(() -> ObjmtronSerializer.parse(new String(
                                                                   new ProcessExecutor().commandSplit(command.strValue()).readOutput(true).execute()
                                                                           .getOutput().getBytes())));
                                                       }).create(), InstBuilder.build().tid(UNION_INST_TID).dom(A, "any obj")
                                                       .rng(A.maybe(), "the lhs if any arg type matches, noobj otherwise")
                                                       .argLst(T(B), T(B.maybe()), T(B.maybe()), T(B.maybe()), T(B.maybe()), T(B.maybe()), T(B.maybe()),
                                                               T(B.maybe()))
                                                       .desc("a union type test function \\(f(x) \\in \\{x, \\emptyset\\}\\): maps the lhs if it matches any of the arg types")
                                                       .body((lhs, inst) -> inst.args().lstValue().stream().anyMatch(o -> o.test(lhs)) ? lhs : noobj())
                                                       .create(), InstBuilder.build().tid(SERIALIZE_INST_TID).dom(A, "any obj")
                                                       .rng(B, "the serial form of the lhs obj")
                                                       .argLst(T(OBJ_SERIAL_TID), "the serializer to apply to the lhs")
                                                       .desc("a serialization function \\(f(x) \\mapsto x'\\): serializes the lhs obj with the arg serializer")
                                                       .body((lhs, inst) -> {
                                                           final Object serialization = inst.arg(0).<ObjSerializer<?>>as().write(lhs);
                                                           try {
                                                               return MObjFactory.of().toObj(serialization);
                                                           } catch (final Exception e) {
                                                               inst.logger().warn("unable to serialize %s with %s: %s", lhs, inst.arg(0), e);
                                                               return str(serialization.toString());
                                                           }
                                                       }).create(), InstBuilder.build().tid(FORK_INST_TID).dom(A.maybeSome(), "any obj")
                                                       .rng(A.maybeSome(), "the lhs obj").argLst(ALL_TYPE, "the code to apply asynchronously to the lhs")
                                                       .desc("a fork function \\(f(x) \\mapsto x\\): the arg code applied to the lhs in a virtual thread, immediately yielding the lhs")
                                                       .body((lhs, inst) -> {
                                                           VirtualThread.virtual(inst.arg(0)).applyAsync(lhs);
                                                           return lhs;
                                                       }).create(),
                                               InstBuilder.build().tid(AS_INST_TID).dom(A, "any obj").rng(NOOBJ_TID.zero(), "noobj").argLst()
                                                       .desc("a casting function \\(f(x) \\mapsto \\emptyset\\): casts the lhs obj to noobj")
                                                       .body((lhs, inst) -> noobj()).create(),
                                               InstBuilder.build().tid(AS_INST_TID).dom(A, "any obj")
                                                       .rng(STR_TID, "a clean str rendering of the lhs obj")
                                                       .argLst(STR_TYPE, "the target type (str::T)")
                                                       .desc("a string function \\(f(x) \\mapsto s\\): the lhs obj rendered as a clean str")
                                                       .body((lhs, inst) -> str(Str.Helper.cleanString(lhs),
                                                                                inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), null)).create(),
                                               InstBuilder.build().tid(AS_INST_TID).dom(A, "any obj").rng(B, "the lhs obj as the arg type")
                                                       .argLst(ALL_TYPE, "the type to cast to")
                                                       .desc("a type casting function \\(f(x) \\mapsto x'\\): the lhs as the arg type, built first by the type's constructor when it has one")
                                                       .body((lhs, inst) -> inst.arg(0).isType() ? lhs.as(inst.arg(0).asType()) :
                                                               fail(MTronException.of("%s is not a %s", lhs, inst.arg(0)))).create(),
                                               InstBuilder.build().tid(IMPORT_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(SPACE_TID.maybeSome(), "the imported instset space").argLst(ALL_TYPE,
                                                                                                                        "an instruction set object, an instruction set address, or a .instset.mtron source address",
                                                                                                                        T(URI_TID.maybe()), "an optional namespace prefix to prevent short name collisions")
                                                       .desc("mounts an instruction set object or loads one from an address in the current machine")
                                                       .body((lhs, inst) -> MTronException.wrap(() -> objs(InstSet.importInstSetStream(inst.arg(0),
                                                                                                                                       inst.arg(1).isNoObj() ? null : inst.arg(1).uriValue()).<Obj>map(isa -> isa))))
                                                       .create(),
                                               InstBuilder.build()
                                                       .tid(BARRIER_INST_TID)
                                                       .dom(A.maybeSome(), "any objs")
                                                       .rng(A.maybeSome(), "the objs as a rec")
                                                       .argLst(URI_TYPE, "the rec to merge into")
                                                       .desc("a rec merging function \\(f(X) \\mapsto X'\\)").body((lhs, inst) -> {
                                                           try {
                                                               final fURI mailbox = inst.arg(0).uriValue();
                                                               // ONE REPORT, FIRST DELIVERY WINS. A report stored between the subscribe and the
                                                               // read reaches the barrier twice -- published, and read -- and is still one report.
                                                               final CompletableFuture<Obj> report = new CompletableFuture<>();
                                                               // SUBSCRIBE FIRST. A subscription only sees writes made AFTER it is registered, so
                                                               // it must be in place before any peer can report -- otherwise a fast shard reports
                                                               // into the void. It must be a sub::T: subq takes any other obj for the code ITSELF,
                                                               // and a rec applied answers itself, so the barrier's code never ran. The code
                                                               // receives the publication, pub::[mailbox, report].
                                                               Machine.write(mailbox.addQ(SUBQ_PATTERN.toString()),
                                                                             rec(mutableMap(uri(TARGET), uri(mailbox), uri(CODE), instLambda(pub -> {
                                                                                 final Obj published = pub.asLst().at(1);
                                                                                 if (!published.isNoObj())
                                                                                     report.complete(published);
                                                                                 return noobj();
                                                                             })), SUBQ_SUB_TID, null));
                                                               // THEN READ, BEFORE WAITING. A peer may have reported before we subscribed, and
                                                               // that write is invisible to the subscription -- so reading first is what keeps the
                                                               // barrier from waiting forever. Waiting before reading inverts the whole point of
                                                               // subscribe-then-read.
                                                               final Obj already = Machine.read(mailbox);
                                                               if (!already.isNoObj()) report.complete(already);
                                                               return lhs.append(report.get());
                                                           } catch (final Exception e) {
                                                               throw MTronException.of(e);
                                                           }
                                                       }).create(),
                                               InstBuilder.build().tid(BARRIER_INST_TID)
                                                       .dom(A.maybeSome(), "any objs")
                                                       .rng(A.maybeSome(), "the objs as is")
                                                       .argLst(T(ALL.maybeSome()))
                                                       .desc("a passthrough function \\(f(X) \\mapsto X\\)").body((lhs, inst) -> inst.arg(0).isNoObj() ? lhs : inst.arg(0).apply(lhs))
                                                       .create(),
                                               InstBuilder.build().tid(AS_INST_TID).dom(A, "any obj").rng(B, "the lhs obj as the arg type")
                                                       .argLst(T(B), "the type to construct from the lhs")
                                                       .desc("a type construction function \\(f(x) \\mapsto x\\)")
                                                       .body((lhs, inst) -> lhs.tid(inst.arg(0).asType().vid()))
                                                       .create(),
                                               InstBuilder.build().tid(LOOP_INST_TID.q(MONAD_IN, "state/loop")).dom(A, "any obj")
                                                       .rng(INT_TID, "the unchanged lhs obj").argLst()
                                                       .desc("a loop state function \\(f(x) \\mapsto x\\): the loop frame marker over the monad")
                                                       .body((lhs, inst) -> lhs).create(),
                                               InstBuilder.build().tid(PATH_INST_TID.q(MONAD_IN, "state/path")).dom(A, "any obj")
                                                       .rng(LST_TID, "the unchanged lhs obj").argLst()
                                                       .desc("a path state function \\(f(x) \\mapsto x\\): the path frame marker over the monad")
                                                       .body((lhs, inst) -> lhs).create(),
                                               InstBuilder.build().tid(AUTO_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(ALL.maybeSome(), "the result of applying the arg to the lhs")
                                                       .argLst(T(ALL.maybe()), "the inst to apply to the lhs")
                                                       .desc("an auto function \\(f(x) \\mapsto x'\\): the arg applied to the lhs (sugar'd !)")
                                                       .body((lhs, inst) -> inst.arg(0).apply(lhs)).create(),
                                               InstBuilder.build().tid(AUTO_FROM_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(ALL.maybeSome(), "the obj at the arg uri")
                                                       .argLst(T(ALL.maybe()), "the uri to dereference")
                                                       .desc("an auto dereference function: reads the obj at the arg uri upon inst access (sugar'd !*)")
                                                       .body((lhs, inst) -> {
                                                           final fURI target = inst.arg(0).uriValue();
                                                           final Obj resolved;
                                                           if (lhs.isPolyStruct() && target.segments(0, "").equals(".."))
                                                               resolved = Poly.Helper.readRelative(lhs.as(), target);
                                                           else resolved = Machine.read(target).autoResolve(lhs);
                                                           // A TYPE IS ITS NAME, so it comes back as itself, as from() hands back a type: a
                                                           // dereferenced value is detached, but a type stripped of its vid is a nameless type
                                                           // that no slot can be checked against (an auto_from element in a lst type slot NPE'd
                                                           // in Type.Helper.typeCheck). A pattern's answers each carry their own anchor, so each is
                                                           // detached (Space.Helper.detach)
                                                           return Space.Helper.detach(resolved);
                                                       }).create(), InstBuilder.build().tid(AUTO_AT_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(ALL.maybeSome(), "the obj at the arg uri")
                                                       .argLst(T(ALL.maybe()), "the uri to dereference")
                                                       .desc("an auto dereference function: reads the obj at the arg uri upon inst access, preserving its spatial location (sugar'd !@)")
                                                       .body((lhs, inst) -> {
                                                           // the anchor is the address read, ~ resolved: an anchor never carries a relative ~
                                                           final fURI address =
                                                                   Machine.Helper.locate(Machine.current().vid(), inst.arg(0).uriValue());
                                                           // the anchor names the address, never its point, as @'s does
                                                           return Space.Helper.anchorRead(Machine.read(address).autoResolve(lhs), address.p(cInt.ONE()));
                                                       }).create(), InstBuilder.build().tid(AUTO_TO_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(ALL, "the uri (if possible) that refers to the obj arg")
                                                       .argLst(ALL_TYPE, "the obj to reference")
                                                       .desc("like !*(vid), except that the obj arg is converted to an !* reference (an inverse dereference) immediately upon inst access (no inst apply required).")
                                                       .body((lhs, inst) -> (null == lhs.vid() || lhs.isAutoFrom()) ? lhs :
                                                               auto_from_(lhs.vid()).tryToInst()).create(),
                                               InstBuilder.build().tid(CATCH_INST_TID).dom(A, "any obj")
                                                       .rng(C.maybeSome(), "uncaught fails go to arg, others mapped by identity")
                                                       .argLst(T(B.maybeSome()), "the obj triggered on an uncaught fail")
                                                       .desc("a catch function f(x)->x").body((lhs, inst) -> lhs.isFail() && !lhs.isCaughtFail() ?
                                                               inst.arg(0).apply(lhs.asFail().caught()).c(c -> c.mult(lhs.c())) : lhs).create(),
                                               InstBuilder.build().tid(END_INST_TID).dom(ALL.any(), "terminal objs").rng(NOOBJ_TID, "noobj")
                                                       .argLst().desc("the terminal function \\(f(x) \\mapsto \\emptyset\\): an uncaught fail goes back with the answer, uncaught, and every other obj, a caught fail too, maps to {0}")
                                                       .body((lhs, inst) -> noobj()).create(), InstBuilder.build().tid(PRINTLN_INST_TID)
                                                       // f(x) ↦ x, typed as to is: see print
                                                       .dom(A.maybe(), "the rhs obj").rng(A.maybeSome(), "the lhs obj")
                                                       .argLst(T(ALL_STAR), "concatenated args followed by newline written to stdout")
                                                       .desc("a side-effect function \\(f(x) \\mapsto x\\)").body((lhs, inst) -> {
                                // THE NEWLINE IS PRINTED WITH THE ARGS, not when the answer is
                                // read: printed lazily, once per member of the lhs, println on
                                // noobj printed none, and the line ended after the host that
                                // captured the evaluation's stdout had written its answer
                                inst.args().elements().forEach(o -> inst.logger().none(o.isStr() ? o.strValue() : o.toString()));
                                inst.logger().none(lineSeparator());
                                return objs(lhs.stream());
                            }).create(),
                                               InstBuilder.build().tid(PRINT_INST_TID)
                                                       // f(x) ↦ x, typed as to is (A{?} ⇒ A{*}): the type it takes is the type it hands on, so a
                                                       // plan reads what follows at the carrier, not at # (#{*}<=#{?} lost it, and law_shard could
                                                       // not ship a run after print). The {?} dom admits noobj, so print('…') still prints; the
                                                       // {*} rng keeps a fold after it folding the stream. A one-obj rng would state what the body
                                                       // does, but a {?} generic dom never binds per object over a stream, so the fold after it
                                                       // would run per obj ({1,2,3,4}.is(gt(0)).sum() answers {1,2,3,4}), and a one-obj dom skips
                                                       // noobj
                                                       .dom(A.maybe(), "the rhs obj").rng(A.maybeSome(), "the lhs obj")
                                                       .argLst(T(ALL_STAR), "concatenated args followed by newline written to stdout")
                                                       .desc("a side-effect function \\(f(x) \\mapsto x\\)").body((lhs, inst) -> objs(
                                                               inst.args().elements()
                                                                       .peek(o -> inst.logger().none(o.isStr() ? o.strValue() : o.toString()))
                                                                       .reduce(noobj(), (a, b) -> noobj()).orElse(lhs))).create(),
                                               InstBuilder.build().tid(CASCADE_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(ALL.maybeSome(), "the result of applying the arg to the lhs")
                                                       .argLst(T(LST_TID.maybe()), "the inst to apply to the lhs")
                                                       .desc("an auto function \\(f(x) \\mapsto x'\\): the arg applied to the lhs (sugar'd !)")
                                                       .body((lhs, inst) -> Lst.Helper.fold(inst.arg(0).orElse(lhs).asLst(), lhs))
                                                       // pure as the rel and rec cascades are (Marko, 2026-12-14: "pure is not a function of its
                                                       // arguments but a function of itself"): the fold causes no effect of its own
                                                       .law(Law.pure).create(),
                                               InstBuilder.build().tid(AT_INST_TID).dom(A.maybe(), "any obj")
                                                       .rng(B.maybeSome(), "the obj at the arg uri")
                                                       .argLst(T(URI_TID), "the uri or uri pattern to read")
                                                       .desc("a spatial read function: reads the obj at the arg uri, preserving its spatial location (sugar'd @)")
                                                       .body((lhs, inst) -> {
                                                           // A COPY IS ANCHORED, never what the source holds (Space.Helper.anchorRead): anchoring the
                                                           // answer in place wrote the vid into the store, a ~ read's relative one included. The
                                                           // address is read with ~ resolved, and a pattern answers each match at its own address,
                                                           // the pattern's head extended by the key its branch read answers (Space.Helper.head).
                                                           // THE ANCHOR NAMES THE ADDRESS, NEVER ITS POINT (Marko, 2026-12-11: "@ shouldn't alter
                                                           // the vid"): a point the processor does not count ({?}) is read as written, anchored bare
                                                           final fURI pattern =
                                                                   Machine.Helper.locate(Machine.current().vid(), inst.arg(0).uriValue());
                                                           if (!pattern.hasPattern())
                                                               return Space.Helper.anchorRead(Machine.read(pattern), pattern.p(cInt.ONE()));
                                                           // A BRANCH SET IS READ ARM BY ARM, each match anchored below its own arm's head: a read
                                                           // keys an arm's matches below that arm's head, and the head of the whole set names no
                                                           // address (x/{a,b}, whose write is received on every term)
                                                           return objs(pattern.branches()
                                                                               .flatMap(arm -> {
                                                                                   final fURI head = Space.Helper.head(arm);
                                                                                   return Machine.read(arm.asBranch()).stream()
                                                                                           .map(x -> Space.Helper.anchorRead(x.asRel().second(),
                                                                                                                         head.extend(x.asRel().first().uriValue())));
                                                                               }).toList());
                                                       }).create(),
                                               InstBuilder.build().tid(AND_INST_TID).dom(A, "any objs").rng(BOOL_TID, "true if all objs are true")
                                                       .argLst(BOOL_TYPE, BOOL_TYPE, BOOL_TYPE.maybe(), BOOL_TYPE.maybe(), BOOL_TYPE.maybe(),
                                                               BOOL_TYPE.maybe(), BOOL_TYPE.maybe(), BOOL_TYPE.maybe())
                                                       .desc("logical \\(\\texttt{and}\\) function \\(f(X) \\mapsto \\mathtt{true}\\) if all \\(X\\) are true")
                                                       .body((lhs, inst) -> bool(
                                                               inst.args().elements().map(o -> o.orElse(BOOL_TRUE)).allMatch(Obj::boolValue)))
                                                       .create(),
                                               InstBuilder.build().tid(OR_INST_TID).dom(A, "any objs").rng(BOOL_TID, "true if any objs are true")
                                                       .argLst(BOOL_TYPE, BOOL_TYPE, BOOL_TYPE.maybe(), BOOL_TYPE.maybe(), BOOL_TYPE.maybe(),
                                                               BOOL_TYPE.maybe(), BOOL_TYPE.maybe(), BOOL_TYPE.maybe())
                                                       .desc("logical \\(\\texttt{or}\\) function \\(f(X) \\mapsto \\mathtt{true}\\) if any \\(X\\) are true")
                                                       .body((lhs, inst) -> bool(
                                                               inst.args().elements().map(o -> o.orElse(BOOL_FALSE)).anyMatch(Obj::boolValue)))
                                                       .create(),
                                               // THE KEYED apply(lhs=>x, args=>a) IS RETIRED (Marko, 2026-11-22): its parameters are the call
                                               // frame's reserved keys, which every instruction now takes (Selector.Helper#tryRawRecArgs:
                                               // plus(lhs=>3, args=>[10]) is 3.plus(10)), and it never worked: the processor then added its own
                                               // lhs to a keyed call's args, so the caller's lhs=>3 and the blocked inst summed to lhs=>[3,
                                               // plus(1)]
                                               instC(APPLY_INST_TID.dom(ALL).rng(ALL_STAR), lst(ALL_MAYBE_TYPE),
                                                     (lhs, inst) -> lhs.apply(inst.arg(0))),
                                               InstBuilder.build().tid(SIDE_INST_TID).dom(A, "any obj").rng(A, "the lhs obj")
                                                       .argLst(ALL_TYPE, "any obj applied by lhs obj")
                                                       .desc("passes lhs obj through after applying itself to inst arg obj")
                                                       .example("1.side(plus(2).to(x)) [-- 1 [x=>3] --]")
                                                       .body((lhs, inst) -> Optional.of(inst.arg(0).apply(lhs)).map(x -> (Obj) null).orElse(lhs))
                                                       .create(),
                                               InstBuilder.build().tid(TID_INST_TID).dom(ALL, "any obj").rng(URI_TID, "the lhs obj type id")
                                                       .argLst().desc("the spatial location of the lhs obj [equivalent to f(x) ~ vid(type())]")
                                                       .body((lhs, inst) -> lhs.tid().toUri()).create(),
                                               InstBuilder.build().tid(VID_INST_TID).dom(A, "any obj")
                                                       .rng(URI_TID.maybe(), "a spatial location for the lhs obj")
                                                       .argLst(jnt(0), "the value id for the lhs obj").args(lst())
                                                       .desc("specifies the spatial location of the lhs obj").example("1@abc.vid() [-- abc --]")
                                                       .body((lhs, inst) -> null == lhs.vid() ? noobj() : uri(lhs.vid())).create(),
                                               InstBuilder.build().tid(VID_INST_TID).dom(A, "any obj").rng(A, "a spatial location for the lhs obj")
                                                       .argLst(T(URI_TID), "the value id for the lhs obj")
                                                       .desc("specifies the spatial location of the lhs obj").example("1@abc.vid() [-- abc --]")
                                                       .body((lhs, inst) -> lhs.vid(inst.arg(0).uriValue())).create(),
                                               InstBuilder.build().tid(ELSE_INST_TID).dom(ALL.maybe(), "maybe an obj")
                                                       .rng(ALL.maybe(), "the lhs obj else the arg obj")
                                                       .argLst(T(ALL.maybe()), "the rhs obj is the lhs is noobj").desc("""
                                                                                                                               \\[ f(\\mathtt{lhs}) = \\left\\{ \\begin{aligned} \\mathtt{lhs} & \\quad \\text{if } \\mathtt{lhs} \\neq \\emptyset \\\\ \\mathtt{arg}_0 & \\quad \\text{otherwise.} \\end{aligned} \\right. \\]
                                                                                                                               """).body((lhs, inst) -> lhs.isNoObj() ? inst.arg(0).apply(lhs) : lhs)
                                                       .create(), // TODO: rec args needs resolution on generics connected
                                               InstBuilder.build().tid(SORTA_INST_TID).dom(ALL, "an obj to match taxonomically")
                                                       .rng(ALL.maybe(), "the unaltered obj if arg matches")
                                                       .argLst(ALL_TYPE, "filter lhs if doesn't match arg")
                                                       .desc("checks whether the obj is nominally the arg type or a refinement of the arg type")
                                                       .body((lhs, inst) -> lhs.testNominally(inst.arg(0)) ? lhs : noobj()).create(),
                                               InstBuilder.build().tid(BLOCK_INST_TID).dom(A.maybe(), "maybe an obj")
                                                       .rng(B.some(), "the arg without an applied lhs").argLst(T(B.some()), "the unapplied rhs")
                                                       .desc("the lhs obj is halted and the arg is the rhs obj").body((lhs, inst) -> inst.arg(0))
                                                       .create(), InstBuilder.build().tid(SPLIT_INST_TID).dom(ALL, "any obj")
                                                       .rng(ALL.maybeSome(), "the branch results as objs")
                                                       .argLst(T(ALL.some()), "the branches to split into")
                                                       .desc("a split function \\(f(x) \\mapsto x'\\): the lhs applied through each branch (sugar'd -<[...]>-)")
                                                       .body((lhs, inst) -> objs(inst.arg(0).stream().map(o -> o.apply(lhs)))).create(),
                                               InstBuilder.build().tid(SPLIT_INST_TID).dom(ALL, "any obj")
                                                       .rng(LST_TID, "a lst of the branch results").argLst(LST_TYPE, "the branches to split into")
                                                       .desc("a branching function: the lhs applied through each branch, the results as a lst")
                                                       .body((lhs, inst) -> lst(inst.arg(0).stream().map(o -> o.apply(lhs).c(lhs.c().mult(o.c())))
                                                                                        .collect(new CommonUtil.LstCollector()))).create(),
                                               InstBuilder.build().tid(CHOOSE_INST_TID).dom(ALL, "any obj")
                                                       .rng(REL_TID.maybe(), "the split as an objs").argLst(T(REC_TID), "the branches")
                                                       .desc("a branching function f(x):g(a)->a',g(b)->b',...")
                                                       .body((lhs, inst) -> inst.arg(0).<Rec>as().elements().map(Obj::<Rel>as)
                                                               .map(e -> e.<Rel>jvm(Tuple.Pair.with(e.first().apply(lhs), e.second())))
                                                               .filter(e -> !e.first().isNoObj()).findFirst()
                                                               .map(e -> e.<Obj>jvm(Tuple.Pair.with(e.first(), e.second().apply(lhs))))
                                                               .orElse(noobj())).create(),
                                               /**
                                                * instC(MERGE_INST_TID.dom(A.maybeSome()).rng(LST_TID), lst(LST_TYPE), (lhs, inst) ->
                                                *                             inst.arg(0).clone(Stream.concat(lhs.stream(), inst.arg(0).elements()).toList(),
                                                *                                     inst.arg(0).type().isBaseType() ?
                                                *                                             inst.arg(0).tid().poly(Type.Helper.generateLCD(objs(lhs).stream().map(Obj::type).collect(Collectors.toSet()), LST_TID).vid()) :
                                                *                                             inst.arg(0).type().vid(),
                                                *                                     inst.arg(0).vid())),
                                                */
                                               InstBuilder.build().tid(MERGE_INST_TID).dom(A.maybeSome(), "any objs")
                                                       .rng(LST_TID, "the lhs objs merged into the arg lst")
                                                       .argLst(LST_TYPE, "the lst to merge into")
                                                       .desc("a merging function: prepends the lhs objs to the arg lst (sugar'd >-)")
                                                       .body((lhs, inst) -> inst.arg(0)
                                                               .jvm(Stream.concat(lhs.stream(), inst.arg(0).elements()).toList())).create(),
                                               // GIVEN NOTHING TO MERGE WITH, A MERGE FACTORS ITS MONOMIALS (Marko, 2026-12-17): a merge
                                               // compiled against an lhs it could not see takes this one, so a stream of uris, rels or recs
                                               // is factored into its one polynomial here too, never spilled into its ends
                                               InstBuilder.build().tid(MERGE_INST_TID).dom(A.maybeSome(), "objs").rng(ALL_STAR, "the merged objs")
                                                       .argLst(T(ALL_STAR), "the objs to merge with the lhs")
                                                       .desc("a merging function: combines the arg objs with the lhs objs (sugar'd >-)")
                                                       .body((lhs, inst) -> {
                                                           final Obj collected = inst.arg(0).isNoObj() ? Poly.Helper.factor(lhs) : null;
                                                           return null != collected ? collected : objs(Stream.concat(inst.args().elements(), lhs.structureElements()));
                                                       }).create(),
                                               InstBuilder.build().tid(MERGE_INST_TID).dom(A.maybeSome(), "any objs")
                                                       .rng(A.maybeSome(), "the merged objs")
                                                       .argLst(T(A.maybeSome()), "the objs to merge with the lhs")
                                                       .desc("a superposition function \\(f(X) \\mapsto X'\\): merges the lhs objs with the arg objs (sugar'd >-)")
                                                       .body((lhs, inst) -> objs(Stream.concat(lhs.stream(), inst.arg(0).stream()))).create(),
                                               InstBuilder.build().tid(TO_INST_TID).dom(A.maybe(), "any obj")
                                                       .rng(A.maybeSome(), "writes the lhs obj to the arg uri")
                                                       .argLst(URI_TYPE, "the uri to write to").desc("associates the lhs obj to the arg uri")
                                                       .body((lhs, inst) -> Machine.write(inst.arg(0).uriValue(), lhs)).create(),
                                               // instC(FROM_INST_TID.dom(ALL.maybe()).rng(ALL_STAR), lst(), (lhs, inst) ->
                                               // Router.stack().peekAll()),
                                               InstBuilder.build().tid(REF_INST_TID).dom(URI_TID, "a uri reference")
                                                       .rng(A.maybeSome(), "writes the arg obj to the lhs uri")
                                                       .argLst(T(A.maybeSome()), "an obj to be the referent of the uri")
                                                       .desc("associates the arg obj to the lhs uri (inverse of /m/inst/to)")
                                                       .body((lhs, inst) -> Machine.write(lhs.uriValue(), inst.arg(0))).create(),
                                               InstBuilder.build().tid(SOURCE_INST_TID).dom(A.maybe(), "maybe an obj")
                                                       .rng(B.maybeSome(), "result of evaluating source code")
                                                       .argLst(STR_TYPE, "the source code to evaluate").desc("evaluates source code")
                                                       .body((lhs, inst) -> {
                                                           final Str source = inst.arg(0).asStr();
                                                           final MIME.MIMEType contentType =
                                                                   MIME.MIMEType.fromType(source, MIME.MIMEType.APPLICATION_MTRON);
                                                           return contentType.exec(source);
                                                       }).create(),
                                               InstBuilder.build().tid(TYPE_INST_TID).dom(ALL, "any obj").rng(TYPE_TID, "the lhs obj type").argLst()
                                                       .desc("the type of the lhs obj").example(
                                                               "6.type()-<[tid(),vid()]      [-- [/m/int, /m/int] base types are those where vid==tid --]")
                                                       .example(
                                                               "nat::6.type()-<[tid(),vid()] [-- [/m/int, nat] non-base types tids are the types they are refining (super type) --]")
                                                       .body((lhs, inst) -> lhs.isType() ? lhs.asType().declarationType() : lhs.type()).create(),
                                               InstBuilder.build().tid(AS_INST_TID).dom(TYPE_TID, "a type declaration")
                                                       .rng(REC_TID, "the components of the type").argLst(REC_TYPE, "the rec type")
                                                       .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> noobj())).create(),
                                               InstBuilder.build().tid(PARENT_INST_TID).dom(TYPE_TID, "a type declaration")
                                                       .rng(TYPE_TID, "its immediate parent type").argLst()
                                                       .desc("the type directly refined by this declaration")
                                                       .body((lhs, inst) -> lhs.asType().parentType()).create(),
                                               InstBuilder.build().tid(THROW_INST_TID).dom(ALL.maybeSome(), "any obj")
                                                       .rng(FAIL_TID, "a fail::T carrying the arg message")
                                                       .argLst(T(ALL.maybe()), "the failure message")
                                                       .desc("a throwing function \\(f(x) \\mapsto \\bot\\): fails with the arg message")
                                                       .body((lhs, inst) -> fail(MTronException.of("%s", inst.arg(0).isStr()
                                                               // A STRING'S MESSAGE IS ITS TEXT, NOT ITS WRITTEN FORM: toString() of a str is
                                                               // its mtron literal ('bad'), and a fail's message is written as a str on
                                                               // the wire — so the quoted written form would be quoted again (fail::["'bad'"])
                                                               // and the reader would see quotes that belong to the notation.
                                                               ? inst.arg(0).strValue() : inst.arg(0).toString()))).create(),
                                               InstBuilder.build().tid(COUNT_INST_TID).dom(A.maybeSome(), "any objs")
                                                       .rng(INT_TID, "the count of objs").argLst().desc("counts the number of objs").seed(jnt(0))
                                                       .body(COUNT).law(Law.pure)
                                                       .derivation(count_(), map_(jnt(1)).sum_()).create(),
                                               // Mutation box: detach the anchor (no auto-write during compute),
                                               // compute in-memory (IMMUTABLE), then atomically write the result.
                                               InstBuilder.build().tid(UPDATE_INST_TID).dom(A).rng(B.maybeSome()).argLst(T(B.maybeSome()))
                                                       .desc("mutate a poly component or an entire mono: a key the rhs names is changed where the rec has it and added where it does not")
                                                       .example("@a >>= [b=>[c=>2]]      [-- [b=>[c=>2]]@a     --]")
                                                       .example("@a >>= [b=>[c=>+3]]     [-- [b=>[c=>5]]@a     --]")
                                                       .example("@a >>= [b=>+[c=>4]]     [-- [b=>[c=>{5,4}]]@a --]")
                                                       .example("@a >>= [b=>[c=>sum()]]  [-- [b=>[c=>9]]@a     --]")
                                                       .example("@a >>= [d=>7]           [-- [b=>[c=>9],d=>7]@a --]").body((lhs, inst) -> {
                                                           if (lhs.hasVID() && !inst.arg(0).isPolyStruct() && !inst.arg(0).isCall())
                                                               return Machine.write(lhs.vid(), inst.arg(0));
                                                           final Obj detached = lhs.clone().selfVID(null);
                                                           final Obj result = Poly.Helper.updateRecursion(detached, inst.arg(0), IMMUTABLE);
                                                           // a failed update answers its fail and writes nothing
                                                           if (lhs.hasVID() && !result.isFail())
                                                               Machine.write(lhs.vid(), result);
                                                           return result; // .selfVID(lhs.vid());
                                                       }).create(), InstBuilder.build().tid(EXPLAIN_INST_TID).dom(ALL.maybe(), "any obj")
                                                       .rng(EXPLAIN_REPORT_TID, "an explain_report::T description of the expression").argLst()
                                                       .desc("a structured explanation of the expression (an explain_report::T with desc/per_inst/format)")
                                                       .body((lhs, inst) -> {
                                                           // explain_rewrite handles normal case; bare explain() is a no-op
                                                           return lhs;
                                                       }).create(), InstBuilder.build().tid(REIFY_INST_TID).dom(A, "any obj")
                                                       .rng(REC_TID, "a rec describing the lhs obj structure").argLst()
                                                       .desc("a reify function \\(f(x) \\mapsto x'\\): describes the lhs obj as a rec of type/vid/jvm components")
                                                       .body((lhs, inst) -> rec("type", rec("tid",
                                                                                            rec("scheme", nullOrElse(lhs.tid().scheme(), NoObj::noobj, MUri::uri), "authority",
                                                                                                nullOrElse(lhs.tid().hasAuthority() ? lhs.tid() : null, NoObj::noobj,
                                                                                                           z -> rec("host", nullOrElse(z.host(), NoObj::noobj, MUri::uri),
                                                                                                                    "port",
                                                                                                                    nullOrElse(z.port() == -1 ? null : (long) lhs.tid().port(),
                                                                                                                               NoObj::noobj, MInt::jnt))), "path",
                                                                                                uri(lhs.tid().pathString()), "poly",
                                                                                                ((Optional) lhs.tid().polyParsed()).orElse(noobj()), "c",
                                                                                                rec("min", jnt(lhs.tid().c().min()), "max", jnt(lhs.tid().c().max())), "q",
                                                                                                nullOrElse(lhs.tid().qMap() == null ? null : lhs.tid().qMap(), NoObj::noobj,
                                                                                                           q -> rec(q.entrySet().stream()
                                                                                                                            .map(kv -> rel(uri(kv.getKey()), uri(kv.getValue())))))),
                                                                                            "obj", rec("value", lhs.type(), "params", nullOrElse(
                                                                                                lhs.type().predicate() == null && lhs.type().constructor() == null ? null :
                                                                                                        lhs, NoObj::noobj, t -> rec("predicate",
                                                                                                                                    nullOrElse(t.type().predicate(), NoObj::noobj, r -> r),
                                                                                                                                    "constructor",
                                                                                                                                    nullOrElse(t.type().constructor(), NoObj::noobj, r -> r))))),
                                                                                "value", rec("vid", nullOrElse(lhs.vid(), NoObj::noobj, fURI::toUri), "obj",
                                                                                             rec("value", MObjFactory.of().createOrFail(lhs.jvm()), "jvm",
                                                                                                 rec("class", uri(lhs.jvm().getClass().getCanonicalName()),
                                                                                                     "projection", lhs.jvm() instanceof Tuple ?
                                                                                                             rec(IteratorUtil.indexedStream(
                                                                                                                             lhs.<Tuple>jvmAs().iterator())
                                                                                                                         .map(p -> rel(jnt(p.get0()),
                                                                                                                                       MObjFactory.of()
                                                                                                                                               .createOrFail(p.get1())))) :
                                                                                                             rec(jnt(0), MObjFactory.of().toObj(lhs.jvm())))))))
                                                       .create(), InstBuilder.build().tid(REDUCE_INST_TID).dom(A.maybeSome(), "any objs")
                                                       .rng(A, "the result of applying the arg inst to each obj")
                                                       .argLst(T(ALL.maybe()), "the inst to apply to each obj")
                                                       .desc("a reduce function \\(f(X) \\mapsto x\\)")
                                                       .body((lhs, inst) -> Stream.concat(inst.arg(0).<Inst>as().arg(0).stream(), lhs.stream())
                                                               .reduce((a, b) -> inst.arg(0).<Inst>as().args(lst(a)).apply(b)).orElse(noobj()))
                                                       .create(), InstBuilder.build().tid(EVAL_INST_TID).dom(CODE_TID, "code")
                                                       .rng(A.maybeSome(), "the value of evaluating the lhs code, optionally at the arg uri")
                                                       .argLst((Obj) URI_TYPE.maybe(), "the uri to evaluate at (optional)")
                                                       .desc("evaluates the lhs code, optionally at the arg uri")
                                                       .body((lhs, inst) -> lhs.apply(noobj())).create(),
                                               InstBuilder.build().tid(PARSE_INST_TID).dom(ALL.maybe(), "can be any obj")
                                                       .rng(ALL.maybeSome(), "the result of parsing arg into obj")
                                                       .argLst(STR_TYPE, "a str encoding of an obj")
                                                       .desc("parses the arg str based on str mime type (default application/mtron)").example("""
                                                                                                                                                      parse(application/json::'{"a":[1,2,3]}') [-- [a=>[1,2,3]] --]
                                                                                                                                                      """).example("""
                                                                                                                                                                           parse('[a=>[b=>c]]')                     [-- [a=>[b=>c]]  --]
                                                                                                                                                                           """).body((lhs, inst) -> MIME.MIMEType.of(inst.arg(0).tid().toString(),
                                                                                                                                                                                                                     MIME.MIMEType.APPLICATION_MTRON).serializer().inputBytes(inst.arg(0).strValue())).create(),
                                               //  "|-<[_,_].swap(||mult(_))  [-- [mult(_),mult(_)] --]"
                                               // A STEP INTO AN OBJ READS ONLY THE OBJ (Marko, 2026-12-28: pure reads and writes no
                                               // state outside the stream), so record access >> runs in a lane (Marko, 2026-12-27).
                                               // Bound against an lhs the compiler cannot see (#) it may hand a uri on to uri's own
                                               // contract, a read of the uri graph, so such a call is asked of every contract
                                               // (Inst.isPure), and law_shard keeps it home (Shard)
                                               InstBuilder.build().tid(RSHIFT_INST_TID).dom(A, "any obj")
                                                       .rng(B.maybeSome(), "the obj descended into from the lhs")
                                                       .argLst(T(C.maybeSome()), "the depth or path to descend by (default 1)")
                                                       .desc("a shift function \\(f(x) \\mapsto x'\\): descends into the lhs obj (sugar'd >>); a step into an anchored poly is anchored at its own address, so @x>>a is @x/a")
                                                       .body(RSHIFT)
                                                       .law(Law.pure)
                                                       .create(), InstBuilder.build().tid(LSHIFT_INST_TID).dom(A, "any obj")
                                                       .rng(B.maybeSome(), "the keys selected from a rec, or the shortened uri")
                                                       .argLst(T(C.maybeSome()),
                                                               "the values to look up on a rec, or the count of segments to drop from a uri, or the divisor whose paths come off its terms")
                                                       .desc("a shift function \\(f(x) \\mapsto x'\\): looks up values in a rec's converse, or retracts a uri, or takes its right quotient by a uri (sugar'd <<)")
                                                       .law(Law.pure)
                                                       .body((lhs, inst) -> {
                                                           final Obj arg = inst.arg(0);
                                                           if (lhs.isRec())
                                                               return Rec.Helper.lshiftRec(lhs.asRec(), arg);
                                                           if (lhs.isUri()) {
                                                               final fURI u = lhs.uriValue();
                                                               if (arg.isNoObj() || arg.isInt())
                                                                   return uri(Uri.Helper.retract(u, arg.isNoObj() ? 1 : arg.intValue().intValue()));
                                                               if (arg.isUri()) {
                                                                   final fURI quotient = fURI.Helper.quotient(u, arg.uriValue());
                                                                   return quotient.p().isZero() ? noobj() : uri(quotient);
                                                               }
                                                               return noobj();
                                                           }
                                                           return noobj();
                                                       }).create()));
        }
    }
}
