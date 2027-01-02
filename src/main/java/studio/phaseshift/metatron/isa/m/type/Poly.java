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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.impl.MRecSingle;
import studio.phaseshift.metatron.util.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRecSingle.single;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public interface Poly<P extends Poly<P, J>, J> extends Obj {

    BiFunction<Poly<?, ?>, Object, Poly<?, ?>> APPEND = (poly, jvm) -> {
        Obj.Helper.objCheckAndSave(poly, jvm, poly.tid(), poly.vid());
        return poly;
    };

    BiFunction<Poly<?, ?>, Object, Poly<?, ?>> MUTABLE = (poly, jvm) -> {
        Obj.Helper.objCheckAndSave(poly, jvm, poly.tid(), poly.vid());
        return poly;
    };

    BiFunction<Poly<?, ?>, Object, Poly<?, ?>> IMMUTABLE = (poly, jvm) -> poly.clone(jvm, poly.tid(), poly.vid());

    /**
     * Copy a poly while replacing an existing addressed value, including a record's bag.
     */
    BiFunction<Poly<?, ?>, Object, Poly<?, ?>> REPLACE_VALUE = (poly, jvm) -> IMMUTABLE.apply(poly, jvm);

    long count();

    /**
     * THE CYCLES OF A POLY (Marko, 2026-12-04): how often its tail, the first value it reaches, comes back along it,
     * summed over the words it is by their coefficients, so the count is linear in the poly. A rel reads its ends in
     * order ({@link Rel#cycles}), a lst its words relative to {@code [0]} ({@link Lst#cycles}), and a rec its traversals, each
     * from its key ({@link Rec#cycles}). The converse chooses the other end as the reference.
     */
    long cycles();

    default boolean isEmpty() {
        return 0 == this.count();
    }

    <O extends Obj> Stream<O> elements();

    <O extends Obj> Stream<O> valueElements();


    default <O extends Obj> O pop() {
        return (O) noobj();
    }

    default Poly<?, ?> push(final Obj obj) {
        return this;
    }

    /// ////////////////////////////////////////////////////////////////////////////////////

    Poly<?, ?> zero();

    <O extends Obj> O atDirect(final Obj key);

    default <O extends Obj> O atDirect(final String key) {
        return this.atDirect(uri(key));
    }

    default <O extends Obj> O atDirect(final fURI key) {
        return this.atDirect(uri(key));
    }

    <O extends Obj> O at(final Obj key);

    default <O extends Obj> O at(final String key) {
        return this.at(uri(key));
    }

    default <O extends Obj> O at(final fURI key) {
        return this.at(uri(key));
    }

    /// ////////////////////////////////////////////////////////////////////////////////////

    P at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation);

    default P at(final fURI key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        return this.at(uri(key), value, operation);
    }

    default P at(final String key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        return this.at(uri(key), value, operation);
    }

    default P at(final Obj key, final Obj value) {
        return this.at(key, value, IMMUTABLE);
    }

    default P at(final fURI key, final Obj value) {
        return this.at(uri(key), value, IMMUTABLE);
    }

    default P at(final String key, final Obj value) {
        return this.at(uri(key), value, IMMUTABLE);
    }

    /// ////////////////////////////////////////////////////////////////////////////////////

    default boolean has(final Obj key) {
        return !this.at(key).isNoObj();
    }

    default boolean has(final String key) {
        return this.has(uri(key));
    }

    default boolean has(final fURI key) {
        return this.has(uri(key));
    }

    default boolean has(final long index) {
        return index < this.count();
    }

    /// /////////////////////////////////////////////////////////////////////////////////////

    default Stream<Rel> indexedStream() {
        return Stream.of(rel(this.vid().toUri(), this));
    }

    Stream<Obj> values();

    Stream<Obj> keys();

    @Override
    default boolean isResolved(final boolean nested) {
        return true;
    }//return this.elements().allMatch(x -> x.isResolved(nested));


    /// ///////////////////////////////////////////////////////////////////////////////////////

    class Helper {
        /**
         * THE MIDDLE TRUE (Marko, 2026-12-18): a polynomial's one rendering among all of them, the round trip of its
         * expansion, as values compare by their facts. A rel's arrows, or a bag of rels', are summed one rel per head
         * ({@link Rel.Helper#sum}); a rec's arrows, or a bag of recs' of one type, are merged into one rec of that type
         * ({@link Rel.Helper#merge}), each member's count on its arrows once, as {@link Rec#elements()} reads them.
         * Every rendering of one polynomial, factored, expanded or mixed, has this one: {@code (1=>{1,2,3})} and
         * {@code {(1=>1),(1=>2),(1=>3)}}, {@code [{b,c}=>d]} and {@code [b=>d,c=>d]}. A lst's words are summed in the
         * sum's own form ({@link Lst.Helper#sum}, Marko, 2026-12-23), its own point among them, so {@code [1,{2,5},3]}
         * and {@code [{[1,2,3],[1,5,3]}]} have one, and a lst with no word, a hole's or one whose words cancel, has the
         * zero, {@code [noobj]}. Nothing (noobj) for anything else: a scalar, which pays nothing, a bag of mixed
         * carriers, of lsts or of recs of other types, and a live rec, an atom read where it lives. Whatever must stay
         * associated shares a reference, so co-occurrence in a value is no fact: two records with no key are the sum of
         * their arrows.
         */
        public static Obj normalForm(final Obj obj) {
            if (obj.isLst() && !obj.isNoObj()) {
                final Lst sum = lst(Lst.Helper.sum(Stream.of(obj.asLst())));
                return sum.self(sum.jvm(), obj.tid().one(), null);
            }
            if (!obj.isRec() && !obj.isRel() && !obj.isObjs())
                return noobj();
            final List<Obj> members = obj.stream().toList();
            if (members.isEmpty())
                return noobj();
            if (members.stream().allMatch(Obj::isRel))
                return Rel.Helper.sum(objs(members.stream().flatMap(member -> traversals(member.asRel())).map(Obj::as)));
            final fURI type = members.getFirst().tid().one();
            if (!members.stream().allMatch(member -> Rec.Helper.holdsTraversals(member) && type.equals(member.tid().one())))
                return noobj();
            // A NORMAL FORM IS A SHAPE TO COMPARE, NO VALUE TO CHECK (2026-12-18): it is merged untyped and takes its type in
            // place, so it never runs its type's predicate, which may ask eq of it again. Checked as it was built,
            // mtrx:mtrx's is(eq([=>])) asked eq of the matrix, eq built the matrix's normal form, and checking that
            // asked eq again, until the stack ran out
            final Obj merged = Rel.Helper.merge(objs(members.stream().flatMap(member -> member.asRec().<Rel>elements()
                    .flatMap(Helper::traversals).map(Obj::as))), rec(new LinkedHashMap<>()));
            return merged.self(merged.jvm(), type, null);
        }

        /**
         * a traversal's monomials, each step one obj: a rel's arrows ({@link Rel.Helper#arrows}), and a rel at a
         * relation's end expanded too, as b·(c+d) is b·c + b·d: {@code a=>({b,c}=>d)} is {@code a=>(b=>d) + a=>(c=>d)}.
         * A plain rec at a relation's end is expanded the same way, each step a rec of one key (Marko, 2026-12-19:
         * "nested rec::T throughout"), so the free form of the rec product ({@link Rec#mult(Rec)}) and its factored
         * postfix expand to one trie: {@code [a=>[b=>d,c=>d]]} and {@code [a=>[{b,c}=>d]]}. A typed rec keeps its type,
         * an atom of the traversal. A monomial's count goes onto its outermost relation, so every rendering expands to
         * one trie. The ends are read raw, as arrows() leaves them: firstDirect() and secondDirect() would scale them
         * by the relation's point a second time, and [a=>{2}(b=>c)] read as {8}.
         */
        private static Stream<Rel> traversals(final Rel rel) {
            return Rel.Helper.arrows(rel).flatMap(arrow -> {
                final Obj end = arrow.jvm().get1();
                if (end.isRel())
                    return traversals(end.asRel()).map(step -> rel(arrow.jvm().get0(), step.c(cInt.ONE()), arrow.tid().c(c -> c.mult(step.c())), null));
                if (Rec.Helper.holdsTraversals(end) && REC_TID.one().equals(end.tid().one()))
                    return end.asRec().<Rel>elements().flatMap(Helper::traversals)
                            .map(step -> rel(arrow.jvm().get0(), single(step.jvm().get0(), step.jvm().get1()), arrow.tid().c(c -> c.mult(step.c())), null));
                return Stream.of(arrow);
            });
        }

        /**
         * THE CYCLES OF A SUM OF WORDS ({@link Poly#cycles}): each word's tail, its first letter, counted where it comes
         * back, the counts summed by the words' coefficients, so the count is linear in the sum. A sum whose coefficients
         * are ranges counts a range, which is no count.
         */
        public static long cycles(final Map<List<Obj>, cInt> words) {
            final cInt cycles = words.entrySet().stream()
                    .filter(word -> !word.getKey().isEmpty())
                    .map(word -> word.getValue().mult(cInt.of(word.getKey().stream().skip(1L).filter(word.getKey().getFirst()::equals).count())))
                    .reduce(cInt.of(0L), cInt::plus);
            if (!(cycles.isExact() && null != cycles.min()))
                throw MTronException.of("a sum whose coefficients are ranges counts no cycles: %s", cycles);
            return cycles.min();
        }

        public static <OBJ extends Obj> OBJ autoToggle(final Obj holder, final Obj obj, final boolean autoResolve) {
            return (OBJ) (null == obj ? noobj() : null != holder && autoResolve ? obj.autoResolve(holder) : obj);
        }

        private record ReadScope(Poly<?, ?> holder, ReadScope enclosing) {
        }

        private static final ScopedValue<ReadScope> READ_SCOPE = ScopedValue.newInstance();

        /**
         * The first dot step leaves the reference. Further dot steps climb the lexical holders of this read.
         */
        public static Obj readRelative(final Poly<?, ?> holder, final fURI target) {
            fURI rest = target.pretract(1);
            if (!rest.segments(0, "").equals(".."))
                return 0 == rest.segmentLength() ? holder : holder.at(rest.toUri());
            ReadScope scope = READ_SCOPE.isBound() ? READ_SCOPE.get() : null;
            if (null == scope || scope.holder() != holder)
                return noobj();
            while (rest.segments(0, "").equals("..")) {
                scope = scope.enclosing();
                if (null == scope)
                    return noobj();
                rest = rest.pretract(1);
            }
            final ReadScope home = scope;
            final fURI path = rest;
            return 0 == path.segmentLength() ? home.holder()
                    : ScopedValue.where(READ_SCOPE, home).call(() -> home.holder().at(path.toUri()));
        }

        /**
         * Carry the lexical holder into the nested read for relative auto_from. A raw traversal does not bind a holder.
         */
        public static Obj readBelow(final Poly<?, ?> holder, final Poly<?, ?> below,
                                    final Function<Poly<?, ?>, Obj> read) {
            if (null == holder)
                return read.apply(below);
            final ReadScope active = READ_SCOPE.isBound() ? READ_SCOPE.get() : null;
            final ReadScope enclosing = null != active && active.holder() == holder ? active : new ReadScope(holder, null);
            return ScopedValue.where(READ_SCOPE, new ReadScope(below, enclosing)).call(() -> read.apply(below));
        }

        public static Rec transformLstToRec(final Lst lhs, final fURI tid, final fURI vid) {
            return IteratorUtil.indexedStream(lhs.lstValue().iterator())
                    .map(r -> rel(jnt(r.get0()), r.get1()))
                    .collect(new CommonUtil.RecCollector(tid, vid, () -> new TreeMap<>(CommonUtil.REC_KEY_ORDER)));
        }

        public static Lst transformRecToLst(final Rec lhs, final fURI tid, final fURI vid) {
            final List<Map.Entry<Obj, Obj>> entries = new ArrayList<>(lhs.recValue().entrySet());
            // int keys ascending; non-int keys stable at the tail (original map
            // order — List.sort is stable, and this comparator never throws)
            entries.sort((e1, e2) -> {
                final boolean i1 = e1.getKey().isInt();
                final boolean i2 = e2.getKey().isInt();
                if (i1 != i2)
                    return i1 ? 1 : -1;
                if (!i1)
                    return 0;
                try {
                    return Long.compare(((Number) e1.getKey().jvm()).longValue(), ((Number) e2.getKey().jvm()).longValue());
                } catch (final Exception ex) {
                    return 0;
                }
            });
            return lst(IteratorUtil.indexedStream(entries.iterator())
                    .map(r -> rel(jnt(r.get0()), rel(r.get1().getKey(), r.get1().getValue())))
                    .reduce(new ArrayList<>(), (a, b) -> {
                        a.add(b);
                        return a;
                    }, (a, b) -> {
                        a.addAll(b);
                        return a;
                    }), tid, vid);
        }

        public static Obj selectPolyRecursion(final Poly<?, ?> lhs, final Poly<?, ?> rhs, final boolean verify) {
            if (lhs.isRec()) {
                if (rhs.isRec())
                    return selectRecRecursion(lhs.asRec(), rhs.asRec(), verify);
            } else if (lhs.isLst()) {
                if (rhs.isLst())
                    return selectLstLstRecursion(lhs.asLst(), rhs.asLst(), verify);
                else if (rhs.isRec())
                    return selectLstRecRecursion(lhs.asLst(), rhs.asRec(), verify);
            } else if (lhs.isRel() && rhs.isRel())
                return selectRelRecursion(lhs.asRel(), rhs.asRel(), verify);
            if (verify)
                throw ProjectionFailureException.instance();
            return noobj();
        }

        public static Obj selectLstLstRecursion(final Lst lhs, final Lst rhs, final boolean verify) {
            final List<Obj> result = selectLstLstRecursionRaw(lhs, rhs, (a, b) -> selectPolyRecursion(a.as(), b.as(), verify), verify);
            return lst(result, rhs.tid(), rhs.vid());
        }

        public static List<Obj> selectLstLstRecursionRaw(final Lst lhs, final Lst rhs, final BiFunction<Poly<?, ?>, Poly<?, ?>, Obj> polyRecursion, final boolean verify) {
            final List<Obj> result = new ArrayList<>();
            final List<Obj> rhsList = rhs.lstValue();
            final List<Obj> lhsList = lhs.lstValue();
            for (int i = 0; i < Math.min(lhsList.size(), rhsList.size()); i++) {
                final Obj selectKey = jnt(i);
                final Obj rhsValue = rhs.at(selectKey);
                final Obj lhsValue = lhs.at(selectKey).selfVID(null);
                final Obj newValue = (lhsValue.isPolyStruct() && rhsValue.isPolyStruct() ? polyRecursion.apply(lhsValue.as(), rhsValue.as()) : rhsValue.apply(lhsValue)).selfVID(null);
                if (verify && newValue.isNothing())
                    throw ProjectionFailureException.instance();
                if (!newValue.isNone())
                    result.add(newValue);
            }
            return result;
        }

        /**
         * A REL PATTERN ACTS ON BOTH ENDS AND KEEPS BOTH: each end of the pattern meets the matching end of the lhs, by
         * recursion where both are polys and by {@code leaf} otherwise. A poly range once answered its recursion alone,
         * so {@code (1=>(2=>3)).select((mult(4)=>(_=>plus(10))))} lost its domain to {@code 2=>13}.
         */
        public static Tuple.Pair<Obj, Obj> selectRelRecursionRaw(final Rel lhs, final Rel rhs, final BiFunction<Poly<?, ?>, Poly<?, ?>, Obj> polyRecursion, final BinaryOperator<Obj> leaf) {
            final BinaryOperator<Obj> end = (value, pattern) -> value.isPolyStruct() && pattern.isPolyStruct() ?
                    polyRecursion.apply(value.as(), pattern.as()) : leaf.apply(value, pattern);
            return Tuple.Pair.with(end.apply(lhs.first(), rhs.jvm().get0()), end.apply(lhs.second(), rhs.jvm().get1()));
        }

        /**
         * A SELECT MATCHES (Marko, 2026-12-02): an end of the pattern that is code or a type is applied to the matching
         * end, while a constant end is a match, keeping the end it equals, so {@code (a=>b).select((c=>_))} is noobj.
         * An end that comes to nothing selects nothing: the answer is the selected rel, or noobj.
         */
        public static Obj selectRelRecursion(final Rel lhs, final Rel rhs, final boolean verify) {
            final Tuple.Pair<Obj, Obj> ends = selectRelRecursionRaw(lhs, rhs, (a, b) -> selectPolyRecursion(a.as(), b.as(), verify),
                    (value, pattern) -> pattern.isCall() || pattern.isType() ? pattern.apply(value) : value.test(pattern) ? value : noobj());
            if (ends.get0().isNoObj() || ends.get1().isNoObj()) {
                if (verify)
                    throw ProjectionFailureException.instance();
                return noobj();
            }
            return rel(ends.get0(), ends.get1());
        }

        public static Obj selectRecRecursion(final Rec lhs, final Rec rhs, final boolean verify) {
            final Map<Obj, Obj> result = selectRecRecursionRaw(lhs, rhs, (a, b) -> selectPolyRecursion(a.as(), b.as(), verify), verify);
            return result.isEmpty() ? noobj() : rec(result, rhs.tid(), rhs.vid());
        }

        public static Lst selectLstRecRecursion(final Lst lhs, final Rec rhs, final boolean verify) {
            final List<Obj> result = new ArrayList<>();
            IteratorUtil.indexedStream(lhs.jvm().iterator()).forEach(pair -> {
                final Obj newElement = rhs.jvm().entrySet().stream()
                        .filter(kv -> jnt(pair.get0()).test(kv.getKey()))
                        .map(kv -> (pair.get1().isPolyStruct() && kv.getValue().isPolyStruct()) ?
                                Poly.Helper.selectPolyRecursion(pair.get1().asPoly(), kv.getValue().asPoly(), verify) :
                                kv.getValue().apply(pair.get1())).findFirst().orElse(noobj());
                if (verify && newElement.isNoObj())
                    throw ProjectionFailureException.instance();
                if (!newElement.isNone())
                    result.add(newElement);
            });
            return lst(result);
        }

        public static Map<Obj, Obj> selectRecRecursionRaw(final Rec lhs, final Rec rhs, final BiFunction<Poly<?, ?>, Poly<?, ?>, Obj> polyRecursion, final boolean verify) {
            final Map<Obj, Obj> result = new LinkedHashMap<>();
            rhs.jvm().forEach((rKey, rValue) -> {
                final AtomicBoolean found = new AtomicBoolean(false);
                final Obj lSelectKeys = objs(lhs.jvm().keySet().stream().map(rKey).filter(lKey -> !lKey.isNoObj()));
                lSelectKeys.stream().filter(k -> !k.isNoObj()).forEach(lSelectKey -> {
                    final Obj selectKeyOne = lSelectKey.c(cInt::one);
                    if (!lSelectKey.isNoObj()) {
                        final Obj lhsValue = lhs.asRec().at(selectKeyOne);
                        if (!lhsValue.isNoObj()) {
                            found.set(true);
                            final Obj rhsValue = rValue.autoResolve(rhs);
                            final Obj selectValue = (lhsValue.isPolyStruct() && rhsValue.isPolyStruct() ?
                                    polyRecursion.apply(lhsValue.as(), rhsValue.as()) :
                                    verify ? (lhsValue.test(rhsValue) ? lhsValue : noobj()) :
                                            rhsValue.apply(lhsValue)).selfVID(null);
                            if (selectValue.isNoObj() && verify)
                                throw ProjectionFailureException.instance();
                            if (!selectValue.isNoObj() && (!selectValue.isRec() || !selectValue.asRec().isEmpty()))
                                result.compute(selectKeyOne, (a, b) -> null == b ? selectValue : (b.isObjCall() ? b.apply(selectValue) : b.append(selectValue))); // TODO: the c(1) may not be necessary
                        } else if (verify)
                            throw ProjectionFailureException.instance();
                    }
                });
                if (!found.get() && verify)
                    throw ProjectionFailureException.instance();

            });
            return result;
        }

        /**
         * THE HADAMARD PRODUCT'S RECURSION (Marko, 2026-12-24): select's ({@link #selectPolyRecursion}) with its data
         * mapping and its storage taken out, so a pattern only tests. Two polys of one kind meet as their carrier's
         * Hadamard product meets them, written into the lhs: two recs entry by entry ({@link Rec.Helper#hmult}), two rels
         * end by end ({@link Rel.Helper#hmult}), and two lsts by lst's own product ({@link Lst.Helper#hmult(Lst, Lst)}).
         * A product of no entry, arrow or word is noobj, as are two polys of two kinds. A live rec (a space, a machine)
         * is an atom, as the traversals read it ({@code Rec.Helper.holdsWalks}), met as a letter is: where the two are equal
         * at point one, their points multiplied.
         */
        public static Obj filterPolyRecursion(final Poly<?, ?> lhs, final Poly<?, ?> rhs) {
            if (lhs.isRec() && rhs.isRec()) {
                if (!Rec.Helper.holdsTraversals(lhs) || !Rec.Helper.holdsTraversals(rhs))
                    return lhs.p(cInt.ONE()).equals(rhs.p(cInt.ONE())) ? lhs.p(lhs.tid().p().mult(rhs.tid().p())) : noobj();
                final Obj product = Rec.Helper.hmult(lhs.asRec(), rhs);
                return product.asRec().isEmpty() ? noobj() : product;
            }
            if (lhs.isRel() && rhs.isRel()) {
                final Obj cell = Rel.Helper.cell(lhs.asRel(), rhs.asRel());
                return cell.isNoObj() ? cell : lhs.<Obj>jvm(cell.asRel().jvm()).p(cell.tid().p());
            }
            if (lhs.isLst() && rhs.isLst()) {
                final List<Obj> product = Lst.Helper.hmult(lhs.asLst(), rhs.asLst());
                return product.equals(List.of(noobj())) ? noobj() : lhs.<Obj>jvm(product);
            }
            return noobj();
        }

        /// //////////////////////////////////////////////////////////////////////////

        public static Obj updateRecursion(final Obj lhs, final Obj rhs, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            final Obj result;
            if (lhs.isObjs() && rhs.isPolyStruct())
                result = objs(lhs.asObjs().elements()
                        .map(e -> {
                            final Obj updated = updateRecursion(e, rhs, operation);
                            return updated.isFail() ? updated : updated.vid(e.vid());
                        })
                        .filter(e -> !e.isNoObj()));
            else if (lhs.isPolyStruct() && (rhs.isPolyStruct() || rhs.isObjCall()))
                result = updatePolyRecursion(lhs.as(), rhs, operation);
            else
                result = rhs.apply(lhs);
            // A FAILED UPDATE IS ITS FAIL, never addressed: vid() writes what it addresses, so a fail re-vid'd here was stored
            if (result.isFail())
                return result;
            return (lhs.baseTypeID().basePath().equals(result.baseTypeID().basePath()) ? result.tid(lhs.tid().c(result.c())) : result).vid(lhs.vid());
        }


        public static Obj updatePolyRecursion(final Poly<?, ?> lhs, final Obj rhs, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            final Obj result;
            if (rhs.isNoObj() || rhs.isNone())
                result = rhs;
            else if (rhs.isObjCall()) {
                // Structural instruction — compute against LHS directly, don't
                // recurse into updateRecRecursion (which SELECT-filters).
                // The top-level UPDATE instruction handles the space write.
                final Obj computed;
                /*if (lhs.isRec() && rhs.tid().basePath().toString().endsWith("/plus")) {
                    computed = lhs.asRec().plus(rhs.asInst().arg(0).asRec());
                } else {*/
                computed = rhs.apply(lhs);
                //}
                // A FAILED COMPUTATION IS THE UPDATE'S ANSWER (Marko, 2026-12-02): answered with the lhs, the fail of a
                // typed lst's concatenation (lst[int{*}] * [a,b,c]) was written back as a no-op and never seen
                result = computed;
            } else if (lhs.isRec() && rhs.isRec())
                result = FiberedRec.Helper.isBundle(lhs.tid())
                        ? updateBundleRecursion(lhs.asRec(), rhs.asRec(), operation)
                        : updateRecRecursion(lhs.asRec(), rhs.asRec(), operation);
            else if (lhs.isLst() && rhs.isLst())
                result = updateLstRecursion(lhs.asLst(), rhs.asLst(), operation);
            else if (lhs.isLst() && rhs.isRec())
                result = updateLstRecRecursion(lhs.asLst(), rhs.asRec(), operation);
            else if (lhs.isRel() && rhs.isRel())
                result = updateRelRecursion(lhs.asRel(), rhs.asRel(), operation);
            else
                result = rhs.apply(lhs);
            return result;
        }

        /**
         * AN UPDATE RUNS WHERE A READ READS (Marko, 2026-12-15: "writes take the same obj"), one level, as
         * {@link FiberedRec.Helper#read} reads: each rec a fiber holds takes the rules for the keys it holds, at its own
         * level, and the bundle's own fields take the rules for the keys they hold and for the keys no fiber takes,
         * which the update adds to the bundle. Only a fiber the bundle writes back takes rules
         * ({@link FiberedRec.Helper#writtenBack}). A rule that names a fiber's slot goes there, and the value answers as
         * itself.
         */
        private static Obj updateBundleRecursion(final Rec bundle, final Rec rhs, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            final Map<fURI, List<Obj>> fibers = new LinkedHashMap<>();
            for (final fURI fiber : bundle.type().fibers())
                if (FiberedRec.Helper.writtenBack(fiber))
                    fibers.put(fiber, FiberedRec.Helper.reach(bundle, fiber));
            final Map<Obj, Obj> own = new LinkedHashMap<>();
            final Set<fURI> taking = new LinkedHashSet<>();
            for (final Map.Entry<Obj, Obj> rule : rhs.jvm().entrySet()) {
                boolean taken = false;
                for (final Map.Entry<fURI, List<Obj>> fiber : fibers.entrySet())
                    if (fiber.getValue().stream().anyMatch(member -> FiberedRec.Helper.holds(member, rule.getKey()))) {
                        taking.add(fiber.getKey());
                        taken = true;
                    }
                if (!taken || FiberedRec.Helper.holds(bundle, rule.getKey()))
                    own.put(rule.getKey(), rule.getValue());
            }
            // each rec a fiber reaches takes the rules for the keys it holds, as the rec it is, once however many spans
            // reach it; then the bundle's own fields take theirs, under the bundle's type and address
            final Rec moved = FiberedRec.Helper.moved(bundle, taking, member -> {
                final Map<Obj, Obj> rules = new LinkedHashMap<>();
                rhs.jvm().forEach((key, rule) -> {
                    if (FiberedRec.Helper.holds(member, key))
                        rules.put(key, rule);
                });
                if (rules.isEmpty())
                    return member;
                // a member's failed rule fails the bundle's update, its own fail, as a rec's does
                final Obj updated = updateRecRecursion(member, rec(rules), operation);
                if (updated.isFail())
                    throw updated.asFail().asException();
                return updated.asRec();
            });
            return updateRecRecursion(moved.<Rec>self(moved.jvm(), bundle.tid(), bundle.vid()), taking.isEmpty() ? rhs : rec(own), operation);
        }

        /**
         * A PATH RULE IS THE NESTED RULE IT WRITES, as flat, path-keyed and nested recs are one term (Marko, 2026-11-24:
         * [a/b=>35]>>a is [b=>35]): {@code q/tz=>'+0000'} is {@code q=>[tz=>'+0000']}, so it updates what q holds as
         * q's own update does, a lst or a bundle at q too, and the rules below one key gather into one. A rule stays as
         * written where its path is a key of the rec, where its first key holds no poly ({@code [a=>5] >>= [a/b=>6]}
         * keeps a's 5 beside the a/b it adds), or where that key's own rule is no rec to gather into.
         */
        private static Rec nestedRules(final Rec lhs, final Rec rhs) {
            final Map<Obj, Obj> rules = new LinkedHashMap<>();
            final Map<Obj, fURI.Step> paths = new LinkedHashMap<>();
            rhs.jvm().forEach((key, rule) -> {
                final fURI.Step step = key.isUri() && !key.uriValue().hasPattern() && !key.uriValue().isBranch()
                        ? firstStep(key.uriValue()) : null;
                if (null != step && key.c().isOne() && !lhs.jvm().containsKey(key)
                        && Rec.Helper.atToggle(lhs, uri(step.first()), false).isPolyStruct())
                    paths.put(key, step);
                else
                    rules.put(key, rule);
            });
            paths.forEach((key, step) -> {
                final Obj head = uri(step.first());
                final Obj gathered = rules.get(head);
                if (null != gathered && !gathered.isRec()) {
                    rules.put(key, rhs.jvm().get(key));
                    return;
                }
                final Map<Obj, Obj> below = null == gathered ? new LinkedHashMap<>() : new LinkedHashMap<>(gathered.asRec().jvm());
                below.put(uri(step.rest()), rhs.jvm().get(key));
                rules.put(head, rec(below));
            });
            return rec(rules);
        }

        /**
         * a path rule's first step and its rest: a hop and what follows it, as a key with a location is read
         * ({@link fURI.Step#of}), or a relative path's first segment and the segments after it; null for one step
         */
        private static fURI.Step firstStep(final fURI path) {
            if (path.hasLocation()) {
                final fURI.Step hop = fURI.Step.of(path);
                return null == hop.rest() ? null : hop;
            }
            return path.isRelative() && 1 < path.segmentLength() ? new fURI.Step(path.head(1), path.pretract(1)) : null;
        }

        private static Obj updateRecRecursion(final Rec lhs, final Rec pathRhs, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            final Rec rhs = nestedRules(lhs, pathRhs);
            final Rec lhsClone = lhs.jvm().entrySet().stream().map(kv -> rel(kv.getKey().clone(), kv.getValue().clone())).collect(new CommonUtil.RecCollector());
            final Map<Obj, Obj> rhsApplied = Poly.Helper.selectRecRecursionRaw(lhsClone, rhs, (a, b) -> updatePolyRecursion(a.as(), b.as(), operation), false);
            // A FAILED RULE FAILS THE UPDATE (Marko, 2026-12-23: "on a failed write, back out"): a rule that computes to a
            // fail is the update's result, never a value in the rec, so the update writes nothing, as a write whose value
            // computes to a fail writes nothing (6248aa692)
            for (final Obj applied : rhsApplied.values()) {
                // two rules that meet one key append their values, so a fail can be one member of a key's value
                final Obj failed = applied.stream().filter(Obj::isFail).findFirst().orElse(noobj());
                if (!failed.isNoObj())
                    return failed;
            }
            lhsClone.jvm().forEach((lhsKey, lhsValue) -> rhsApplied.compute(lhsKey.c(cInt::one), (rhsKey, rhsValue) -> {
                if (null == rhsValue)
                    return lhsValue;
                if (rhsValue.isNoObj())
                    return noobj();
                if (rhsValue.isNone())
                    return noobj();
                return rhsValue;

            }));
            // A DIRECT UPDATE ADDS WHAT IT NAMES (Marko, 2026-12-02: "let's do the @x >>= [not_there => 34]"): a key the rec
            // lacks, named as a value, is put with its value, as a longer rhs grows a list. A pattern (+, #), a predicate
            // or _ (calls) names no key, and a call on a missing key has nothing to apply to, so neither adds one; a rec
            // named under a missing key is added as an update of the empty rec, so only what it names as values is received
            rhs.jvm().forEach((rKey, rValue) -> {
                final Obj key = rKey.c(cInt::one);
                if (rhsApplied.containsKey(key) || rKey.isType() || rKey.isCall() || (rKey.isUri() && rKey.uriValue().hasPattern())
                        || rValue.isCall() || rValue.isNoObj() || rValue.isNone())
                    return;
                final Obj added = rValue.isRec() ? updateRecRecursion(rec(), rValue.asRec(), operation) : rValue;
                if (!added.isNoObj() && (!added.isRec() || !added.asRec().isEmpty()))
                    rhsApplied.put(key, added);
            });
            final Obj result = operation.apply(lhsClone, rhsApplied);
            return CommonUtil.orderIntRec(result, lhs).vid(lhs.vid()).tid(lhs.tid());
        }

        private static Obj updateLstRecursion(final Lst lhs, final Lst rhs, BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            final List<Obj> lhsList = lhs.lstValue();
            final List<Obj> rhsList = rhs.lstValue();
            final List<Obj> result = new ArrayList<>();
            // The rhs IS the list's new structure: it is traversed element-by-element (a `_` keeps the lhs
            // element, `none` drops it), so a shorter rhs shortens the list and a longer one grows
            // it.  This is asserted by mInstSetTest's update rows — do NOT append the lhs tail here:
            // mInstSetTest.testUpdate (`>>= [b=>[c=>[_,parent...]]]`) and testPolySpace
            // (`@a>>=[_,7,_,_]`) both depend on the rhs defining the arity.
            for (int i = 0; i < Math.min(lhsList.size(), rhsList.size()); i++) {
                final Obj newElement = updateRecursion(lhs.at(i), rhs.at(i), operation);
                // a failed rule fails the update, as a rec's does
                if (newElement.isFail())
                    return newElement;
                if (!newElement.isNone())
                    result.add(newElement);
            }
            return operation.apply(lhs, result).vid(lhs.vid()).tid(lhs.tid());
        }

        public static Obj updateLstRecRecursion(final Lst lhs, final Rec rhs, BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            final List<Obj> result = new ArrayList<>();
            IteratorUtil.indexedStream(lhs.jvm().iterator()).forEach(pair -> {
                final Obj newElement = rhs.jvm().entrySet().stream()
                        .filter(kv -> jnt(pair.get0()).test(kv.getKey()))
                        .map(kv -> (pair.get1().isPolyStruct() && kv.getValue().isPolyStruct()) ?
                                Poly.Helper.updatePolyRecursion(pair.get1().asPoly(), kv.getValue().asPoly(), operation) :
                                kv.getValue().apply(pair.get1())).findFirst().orElse(pair.get1());
                if (!newElement.isNone())
                    result.add(newElement);
            });
            // a failed rule fails the update, as a rec's does
            for (final Obj element : result)
                if (element.isFail())
                    return element;
            return operation.apply(lhs, result);
        }

        private static Obj updateRelRecursion(final Rel lhs, final Rel rhs, BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            // an update writes: a constant end replaces the end it meets, as a rec update's constant value does, and an
            // end that computes to a fail fails the update, as a rec's rule does
            final Tuple.Pair<Obj, Obj> ends = Poly.Helper.selectRelRecursionRaw(lhs, rhs, (a, b) -> updatePolyRecursion(a.as(), b.as(), operation),
                    (value, pattern) -> pattern.apply(value));
            if (ends.get0().isFail())
                return ends.get0();
            if (ends.get1().isFail())
                return ends.get1();
            return operation.apply(lhs, ends);
        }

        /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////

        // the marks of a diff, which Rec.Helper.diff draws too. A row is a nested rec, a mark to what it marks
        // ([==>1], [a=>[X=>str::T]]), not a rel chain (Marko, 2026-12-19: nested rec::T throughout)
        static final Uri GOOD = uri("=");
        static final Uri SORTA = uri("/");
        static final Uri FAIL = uri("X");

        public static Obj diffTypeRecursion(final Obj lhs, final Type rhs) {
            return lhs.isRec() ? diffTypeRecRecursion(lhs.asRec(), rhs)
                    : lhs.isRel() ? diffTypeRelRecursion(lhs.asRel(), rhs)
                    // a lst's bracket names the types at its indices, each with its own coefficient
                    : rhs.isTensored() ? diffTypeLstPolyRecursion(lhs.asLst(), rhs)
                    : diffTypeLstRecursion(lhs.asLst(), rhs);
        }

        /**
         * THE PATH DIFF, vertex by vertex — the index diff's structure, chain-structured. A rel poly names the vertex types
         * ({@link Type.Helper#testPaths} is the verdict), so the failure report pairs each vertex of the path
         * with the type at its depth, {@code =} where they agree and {@code X} where they do not, and shows an
         * ordinary {@code second} as the closing vertex. Diagnostic only: it must never throw.
         */
        public static Lst diffTypeRelRecursion(final Rel lhs, final Type rhs) {
            final Lst result = lst();
            Obj vertex = lhs;
            for (final Obj expected : rhs.relPaths()) {
                final Obj actual = vertex.isRel() ? vertex.asRel().first() : vertex;
                result.jvm().add(new MRecSingle(actual.test(expected) ? GOOD : FAIL, actual));
                if (!vertex.isRel())
                    break;
                vertex = vertex.asRel().second();
            }
            return result;
        }

        /**
         * THE INDEX DIFF, read as the run traversal reads a bracket ({@link Type.Helper#testTensor}), so the report blames
         * what the verdict failed — the tensor's answer to the path diff above. A lst poly IS the value's structure
         * ({@code lst[int,str]} is a two-index list holding an int and a str): each entry takes its run, as many values
         * as its span allows that each fill one of its slots, the entry without its span, by the judgment the traversal asks
         * of an index ({@link Type.Helper#fills}), {@code =} on each. A run short of its span's least is marked
         * {@code X} on the value that broke it, or on the entry when no value is left, and a trailing entry that admits
         * zero may take none. Past the last entry a value is marked only where the bracket closes, at an unbounded last
         * run: an open bracket says nothing of it. Held against the whole spanned entry, a run of {@code int{2}} took
         * no int while {@code {1,2}}, two ints at one position, passed for one. Diagnostic only: it must never throw.
         */
        public static Lst diffTypeLstPolyRecursion(final Lst lhs, final Type rhs) {
            final List<Type> indices = rhs.lstIndices();
            final List<Obj> values = lhs.lstValue();
            final Lst result = lst();
            boolean conforming = true;
            int v = 0;
            for (final Type declared : indices) {
                // AN INDEX THAT ADMITS MANY ELEMENTS TAKES THE CONFORMING RUN (Marko, 2026-12-02), as the traversal lays it
                // (Type.Helper.run): a value that is itself a run takes the entry whole, a signature against a
                // signature, and otherwise each value fills one slot, up to the span's most
                final cInt span = declared.tid().s();
                final Obj slot = declared.tid(declared.tid().s(null));
                final long least = null == span.min() ? 0L : Math.max(0L, span.min());
                long taken = 0;
                if (v < values.size() && !values.get(v).tid().s().isOne() && values.get(v).test(declared)) {
                    result.jvm().add(new MRecSingle(GOOD, values.get(v++)));
                    taken = least;
                } else
                    while (v < values.size() && (null == span.max() || taken < span.max()) && Type.Helper.fills(values.get(v), slot)) {
                        result.jvm().add(new MRecSingle(GOOD, values.get(v++)));
                        taken++;
                    }
                if (taken < least && !(0 == taken && v == values.size() && declared.c().isZeroable())) {
                    conforming = false;
                    result.jvm().add(new MRecSingle(FAIL, v < values.size() ? values.get(v++) : declared));
                }
            }
            // past the last entry a closed bracket has no place for a value, and an open one says nothing of it
            final boolean open = indices.isEmpty() || null != indices.getLast().tid().s().max();
            for (; v < values.size(); v++) {
                conforming &= open;
                result.jvm().add(new MRecSingle(open ? GOOD : FAIL, values.get(v)));
            }
            // EVERY INDEX CONFORMS while the value still failed, so the failure is the type's own predicates: the
            // index reading alone would show no X at all, so keep the predicate chain's reading too.
            if (conforming)
                result.jvm().addAll(diffTypeLstRecursion(lhs, rhs).jvm());
            return result;
        }

        public static Lst diffTypeLstRecursion(final Lst lhs, final Type rhs) {
            Type temp = rhs;
            final Lst result = lst();
            while (!temp.isRootType() && !temp.isNoObj() && !temp.isNone() && temp.asType().hasPredicate()) {
                // a predicate that is no lst pattern (lst::T[is(lt(5))]) is code, held against the whole lst as the rec
                // branch holds one; cast to a lst, it threw in place of the mismatch it was to explain
                final Obj typePredObj = Type.Helper.typePredicateObj(temp);
                if (typePredObj.isLst())
                    result.jvm().addAll(Poly.Helper.diffLstRecursion(lhs.asLst(), typePredObj.asLst()).jvm());
                else
                    result.jvm().add(Poly.Helper.diffObjRecursion(lhs, typePredObj));
                temp = temp.parentType();
            }
            return result;
        }

        public static Rec diffTypeRecRecursion(final Rec lhs, final Type rhs) {
            Type temp = rhs;
            final Rec result = rec();
            while (!temp.isRootType() && !temp.isNoObj() && !temp.isNone() && temp.asType().hasPredicate()) {
                final Obj typePredObj = Type.Helper.typePredicateObj(temp);
                if (typePredObj.isRec())
                    result.jvm().putAll(Rec.Helper.diff(lhs.asRec(), typePredObj.asRec()).jvm());
                else
                    result.jvm().put(lhs, Poly.Helper.diffObjRecursion(lhs, typePredObj));
                temp = temp.parentType();
            }
            return result;
        }

        public static Obj diffObjRecursion(final Obj lhs, final Obj rhs) {
            if (lhs.isRec() && rhs.isRec())
                return Rec.Helper.diff(lhs.asRec(), rhs.asRec());
            else if (lhs.isLst() && rhs.isLst())
                return diffLstRecursion(lhs.asLst(), rhs.asLst());
            else {
                if (lhs.test(rhs)) {
                    return new MRecSingle(lhs, new MRecSingle(GOOD, rhs));
                } else {
                    return new MRecSingle(lhs, new MRecSingle(FAIL, rhs));
                }
            }
        }

        /**
         * The failed child expression inside obj, if any: when an argument
         * is itself a fail, the deepest such (one that carries its own
         * cause chain wins over a bare one). This is what belongs in the
         * parent's cause chain — never stringified into the parent's
         * message.
         */
        public static Fail failChild(final Obj obj) {
            final Fail[] found = {null, null};
            obj.stream().forEach(o -> {
                if (o.isFail()) {
                    final Fail f = o.asFail();
                    if (null == found[0])
                        found[0] = f;
                    if (f.cause().isPresent())
                        found[1] = f;
                }
            });
            return null != found[1] ? found[1] : found[0];
        }

        /**
         * Compact one-line description of an args/rng mismatch: which slot
         * failed, the expected type, and — only when the failing value is a
         * plain value — a short rendering of it. A fail value is described
         * as "fail": its own text lives in the cause chain (the next
         * bracket), not duplicated here.
         */
        public static String mismatchText(final Obj expected, final Obj actual) {
            final List<String> notes = new ArrayList<>();
            if (expected.isRec() && actual.isRec()) {
                final Rec exp = expected.asRec();
                actual.asRec().elements().forEach(kv -> {
                    final Obj slotExpect = exp.at(kv.first());
                    if (null == slotExpect || !slotExpect.test(kv.second()))
                        notes.add(slotName(kv.first()) + " expected " + (null == slotExpect ? "?" : slotExpect.tid()) + " (got " + compactValue(kv.second()) + ")");
                });
            } else if (expected.isRec() || actual.isRec())
                notes.add("expected " + (expected.isRec() ? expected.tid() : actual.tid()) + " (got " + compactValue(actual) + ")");
            else
                notes.add("expected " + expected.tid() + " (got " + compactValue(actual) + ")");
            return notes.isEmpty() ? "type mismatch" : String.join("; ", notes);
        }

        private static String slotName(final Obj key) {
            return key.c().isZeroable() ? "arg" : key.toCleanString();
        }

        private static String compactValue(final Obj value) {
            if (value.isFail())
                return "fail";
            final String text = value.toCleanString();
            final int nl = text.indexOf('\n');
            final String single = nl < 0 ? text : text.substring(0, nl);
            return single.length() > 40 ? single.substring(0, 40) + "…" : single;
        }

        public static Lst diffLstRecursion(final Lst lhs, final Lst rhs) {
            final List<Obj> result = new ArrayList<>();
            final int max = Math.max(lhs.lstValue().size(), rhs.lstValue().size());
            for (int i = 0; i < max; i++) {
                final Obj x = i < lhs.lstValue().size() ? lhs.lstValue().get(i) : noobj();
                final Obj y = i < rhs.lstValue().size() ? rhs.lstValue().get(i) : noobj();
                if (!x.test(y))
                    result.add(new MRecSingle(FAIL, x));
                else
                    result.add(new MRecSingle(GOOD, x));
            }
            return lst(result);
        }

        /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////

        public static Obj applyObjRecursion(final Obj lhs, final Obj rhs) {
            if (lhs.isRec() && rhs.isRec())
                return applyRecRecursion(lhs.asRec(), rhs.asRec());
            else if (lhs.isLst() && rhs.isLst())
                return applyLstRecursion(lhs.asLst(), rhs.asLst());
            else {
                final Obj result = rhs.apply(lhs);
                if (result.isNone())
                    return noobj();
                return result;
            }
        }

        public static Lst applyLstRecursion(final Lst lhs, final Lst rhs) {
            final List<Obj> result = new ArrayList<>();
            final int max = Math.max(lhs.lstValue().size(), rhs.lstValue().size());
            for (int i = 0; i < max; i++) {
                final Obj x = i < lhs.lstValue().size() ? lhs.lstValue().get(i) : noobj();
                final Obj y = i < rhs.lstValue().size() ? rhs.lstValue().get(i) : noobj();
                if (!x.test(y))
                    result.add(fail(MTronException.of("lhs does not match rhs: %s %s", x, y)));
                else
                    result.add(applyObjRecursion(x, y));
            }
            return lst(result);
        }


        public static Rec applyRecRecursion(final Rec lhs, final Rec rhs) {
            final Rec result = rec();
            rhs.asRec().elements().forEach(x -> {
                try {
                    final Optional<Rel> kvMatch = lhs.asRec().elements()
                            .filter(y -> y.first().test(x.first()))
                            .filter(y -> y.second().test(x.second()))
                            .map(y -> rel(applyObjRecursion(y.first(), x.second()), applyObjRecursion(y.second(), x.second())))
                            .findFirst();
                    if (kvMatch.isPresent())
                        result.at(kvMatch.get().first(), kvMatch.get().jvm().get1().isNone() ? noobj() : kvMatch.get().second(), MUTABLE);
                    else {
                        if (x.first().c().isZeroable())
                            result.at(x.first(), x.jvm().get1().isNone() ? noobj() : x.second().apply(), MUTABLE);
                        else
                            result.at(x.first(), noobj(), MUTABLE);
                    }
                } catch (final Exception e) {
                    result.at(x.first(), fail(MTronException.of("error applying %s to %s", x.second(), x.first()), fail(e)), MUTABLE);
                }
            });
            return result;
        }

        /**
         * The deep union of two colliding values: recs merge key-by-key (recursing), and anything else appends into an
         * objs set. This is the flattening behind {@code rec + rec} — e.g. {@code [a=>[c=>e]] + [a=>[c=>d]]} yields
         * {@code [a=>[c=>{e,d}]]} in one pass instead of {@code [a=>{[c=>e],[c=>d]}]}.
         * <p>
         * A LST IS AN ATOM OF THE MERGE: two colliding lsts make a bag of lsts, each kept whole —
         * {@code [a=>[1,2,3]] + [a=>[2,3]]} is {@code [a=>{[1,2,3],[2,3]}]} — so the union is commutative and its fold
         * ({@code sum}) is defined over a bag. Concatenating lst values is a select's {@code *}, said by the expression:
         * {@code [a=>[1,2,3]]==[a=>_ * [2,3]]} is {@code [a=>[1,2,3,2,3]]}, while a select's {@code +} is the lst's sum in
         * the word ring, {@code [a=>[1,2,3]]==[a=>+[2,3]]} being {@code [a=>[{[,],1},2,3]]}.
         * <p>
         * A COEFFICIENT IS A MULTIPLICITY, read as every access reads it: the outer {@code c} multiplied into what it
         * holds ({@code {2}[a=>2]} holds {@code a=>{2}2}). A bulked operand therefore merges as the copies it stands for —
         * {@code [=>] + {2}[a=>[b=>2]]} is {@code [a=>[b=>{2}2]]}, the value {@code [a=>[b=>2]] + [a=>[b=>2]]} computes —
         * so a fold over a bulked stream ({@code sum}) answers what it answers over the copies.
         * <p>
         * COPIES THAT CANCEL ARE GONE. The union of two values is built as a stream, bulked and shrunk, never appended
         * onto the lhs's bag (which the lhs rec still holds): rec minus is the inverse of rec plus, so
         * {@code [b=>{2,[a,b,c]}] - [b=>2]} is {@code [b=>[a,b,c]]}, not a bag holding a zero.
         * <p>
         * AN EMPTY SUB-REC IS NO VALUE (Marko, 2026-11-24 and 25: "maintaining associativity is key"). A rec value is
         * the traversals through its keys, so an empty one holds none, and the merge stores none at any depth or in a bag,
         * whether copies cancelled it or it arrived empty ({@link #withWalks}). {@code [a=>[b=>1]] - [a=>[b=>1]]} and
         * {@code [a=>[=>]] + [b=>1]} both drop {@code a}. Dropping only what cancelled would make the merge
         * non-associative: {@code ([a=>[=>]] + [a=>[b=>1]]) - [a=>[b=>1]]} would answer {@code [=>]} and the other
         * bracketing {@code [a=>[=>]]}. A KEY'S RECS ARE ONE REC, for the same reason: recs side by side in a bag fuse,
         * so a rec arriving at a bag merges with the rec it holds, and {@code [a=>1] + [a=>[b=>1]] + [a=>[c=>2]]} is
         * {@code [a=>{1,[b=>1,c=>2]}]} however it is bracketed. A literal keeps what it is written with until a merge
         * reads it (Marko, 2026-11-24: normalize in the merge), so the ring's carrier is the recs in this normal form.
         */
        public static Obj mergeObjRecursion(final Obj lhs, final Obj rhs) {
            if (lhs.isRec() && rhs.isRec())
                return mergeRecRecursion(lhs.asRec(), rhs.asRec());
            else if (rhs.isNoObj() || lhs.isNoObj())
                return rhs.isNoObj() ? lhs : rhs;
            else
                return objs(lhs, rhs);
        }

        /**
         * The rhs's entries merged into the lhs's. The lhs's own coefficient stays on the result, as copies of the
         * merge, where rec's sum carries every operand's onto its monomials first ({@link Rec.Helper#sum}). Each rhs
         * entry is read through its rel — {@link Rel#secondDirect()}: the rhs's {@code c} multiplied in, nothing
         * auto-resolved. What the union multiplies
         * is {@link #distributed} — the values of a bulked rhs, which are its copies, and both values of a collision, so
         * no deeper merge is handed a coefficient — and a value it does not multiply is stored as it is, from either side.
         */
        private static Rec mergeRecRecursion(final Rec lhs, final Rec rhs) {
            final boolean bulked = !rhs.c().isOne();
            final Map<Obj, Obj> newMap = new LinkedHashMap<>();
            lhs.p(cInt.ONE()).asRec().elements().forEach(entry -> {
                final Obj traversals = withTraversals(entry.secondDirect());
                if (null != traversals)
                    newMap.put(entry.firstDirect(), traversals);
            });
            rhs.elements().forEach(o -> newMap.compute(o.jvm().get0(), (k, v) -> withTraversals(null == v
                    ? (bulked ? distributed(o.secondDirect()) : o.secondDirect())
                    : mergeObjRecursion(distributed(v), distributed(o.secondDirect())))));
            // build a fresh rec (not this.jvm()/clone(), which a Space no-ops) and re-tag it in place
            return rec(newMap).self(newMap, lhs.tid(), lhs.vid());
        }

        /**
         * A VALUE AS THE WALKS IT HOLDS, the form the merge stores ({@link #mergeObjRecursion}): an empty rec holds no
         * traversal and is dropped at any depth, from a bag too, and anything else is kept as it is. Null when nothing is
         * left, so the merge drops the key. A value with nothing to drop comes back as itself, unrebuilt. Only a rec of
         * data is traversed ({@link Rec.Helper#holdsWalks}): a live one is an atom of the merge, read where it lives.
         */
        static Obj withTraversals(final Obj value) {
            if (value.isObjs()) {
                final List<Obj> original = value.stream().toList();
                final List<Obj> traversed = original.stream().map(Helper::withTraversals).filter(Objects::nonNull).toList();
                // A KEY'S RELS OF ONE ROOT ARE ONE REL (Marko, 2026-12-04): rels at a root that repeats couple below it
                final List<Obj> members = Rel.Helper.coupled(traversed, false);
                // A KEY'S RECS ARE ONE REC: recs side by side in a bag fuse, each multiplicity carried into what it holds
                final List<Obj> recs = members.stream().filter(Rec.Helper::holdsTraversals).toList();
                if (recs.size() > 1) {
                    final Obj fused = withTraversals(recs.stream().map(Helper::distributed).reduce(Helper::mergeObjRecursion).orElseThrow());
                    final List<Obj> kept = Stream.concat(members.stream().filter(member -> !Rec.Helper.holdsTraversals(member)),
                            Stream.ofNullable(fused)).toList();
                    return kept.isEmpty() ? null : objs(kept);
                }
                if (members.isEmpty())
                    return null;
                return members.size() == original.size() && IntStream.range(0, members.size()).allMatch(i -> members.get(i) == original.get(i))
                        ? value : objs(members);
            }
            if (!Rec.Helper.holdsTraversals(value))
                return value;
            // A BULKED REC'S COPIES ARE ITS WALKS, so its multiplicity is carried into what it holds and the normal form
            // is one: {2}[b=>1] is stored as [b=>{2}1], the rec two copies merge to
            if (!value.c().isOne()) {
                final Obj spread = distributed(value);
                return spread.isRec() && spread.asRec().isEmpty() ? null : spread;
            }
            final List<Rel> entries = value.p(cInt.ONE()).asRec().elements().toList();
            final Map<Obj, Obj> kept = new LinkedHashMap<>();
            entries.forEach(entry -> {
                final Obj traversals = withTraversals(entry.secondDirect());
                if (null != traversals)
                    kept.put(entry.firstDirect(), traversals);
            });
            if (kept.isEmpty())
                return null;
            return kept.size() == entries.size() && entries.stream().allMatch(entry -> kept.get(entry.firstDirect()) == entry.secondDirect())
                    ? value : rec(kept).self(kept, value.tid(), value.vid());
        }

        /**
         * READS ADD AS TERMS DO (a read is linear: Claim 4 of ring-theoretic-distributed-structures.md). The reads of one
         * address from the terms of one structure (a rec's keys, Rec.at, and a space's entries, Space.Helper) add into
         * one answer, the merge's normal form of their sum: the recs of data among them, a bag's included, fold onto an
         * unbulked rec, so a bulked one's copies spread into its own traversals and no typed term types the sum, and any
         * other read gathers beside them. A read that is noobj adds nothing, and a lone read is itself, unrebuilt: a
         * literal keeps its form until a merge reads it (Marko, 2026-11-24).
         */
        public static Obj added(final List<Obj> reads) {
            final List<Obj> found = reads.stream().filter(read -> !read.isNoObj()).toList();
            if (found.size() < 2)
                return found.isEmpty() ? noobj() : found.getFirst();
            final List<Obj> terms = found.stream().flatMap(Obj::stream).toList();
            final Obj recs = terms.stream().filter(Rec.Helper::holdsTraversals).reduce((Obj) rec(), Helper::mergeObjRecursion);
            return objs(Stream.concat(terms.stream().filter(term -> !Rec.Helper.holdsTraversals(term)),
                    recs.asRec().isEmpty() ? Stream.empty() : Stream.of(recs)));
        }

        /**
         * THE MERGE'S NORMAL FORM OF A VALUE, AS A READ BELOW IT SEES IT ({@link #withWalks}): the recs of data a bag
         * holds fused into one rec, a bulked rec's multiplicity spread into its traversals, and anything else as it is. A read
         * below a key reads its value in this form (Marko, 2026-11-25, "read the normal form"). A single unbulked value is
         * not rewritten: a literal keeps its form until a merge reads it (Marko, 2026-11-24), and a key a read runs
         * through inside it is read in this form in turn, so only the value a path ends at keeps a form the merge would
         * change ({@code [a=>[b=>{[x=>1],[y=>2]}]]>>(a/b)} is the bag as written, and {@code [a=>[b=>[=>],c=>1]]>>(a/b)}
         * is {@code [=>]}, which a merge drops).
         */
        public static Obj normal(final Obj value) {
            if (!value.isObjs() && value.c().isOne())
                return value;
            final Obj traversals = withTraversals(value);
            return null == traversals ? noobj() : traversals;
        }

        /**
         * THE ONE POLYNOMIAL A STREAM OF MONOMIALS FACTORS INTO (Marko, 2026-12-17: "single_polynomial -< a 'sum' of
         * monomials >- single_polynomial"), in its own carrier ("we don't want to jump carrier sets"), or null when its
         * members are no one polynomial's: uris sum to one uri, each counted by its multiplicity, rels to their sum, one
         * rel per head ({@link Rel.Helper#sum}), and recs to one rec, a key's values gathered ({@link Rel.Helper#merge}):
         * polynomial_theory's factor, expand's inverse. A merge given nothing to merge with factors so whichever overload
         * took the call, as a merge compiled against an lhs it could not see takes the generic one:
         * {@code *a.split().merge()} is {@code *a}.
         */
        public static Obj factor(final Obj monomials) {
            final List<Obj> members = monomials.stream().toList();
            if (members.isEmpty())
                return null;
            if (members.stream().allMatch(Obj::isUri))
                return uri(Uri.Helper.sum(members.stream().map(member -> member.uriValue().p(member.uriValue().p().mult(member.c())))));
            if (members.stream().allMatch(Obj::isRel))
                return Rel.Helper.sum(objs(members.stream()));
            if (members.stream().allMatch(Obj::isRec))
                return Rel.Helper.merge(objs(members.stream().flatMap(member -> member.asRec().elements()).map(Obj::as)), rec());
            return null;
        }

        /**
         * THE READS BELOW A KEY, one per poly its value holds in the merge's normal form ({@link #normal}). The recs of
         * a bag read as their one fused rec, and a bulked rec as the rec its copies spread into, so
         * {@code [a=>{2}[b=>[x=>1]]]} reads {@code a/b} as {@code [x=>{2}1]}, as {@code [a=>[b=>[x=>{2}1]]]} does. The
         * callers are the keys an address runs through, in Rec.at and in Space.Helper.within, and the polys
         * Space.Helper.held reads at an address. A holder supplies the enclosed read with its lexical scope.
         */
        public static List<Obj> readsBelow(final Obj value, final Poly<?, ?> holder, final Function<Poly<?, ?>, Obj> read) {
            return normal(value).stream()
                    .filter(Obj::isPolyStruct)
                    .map(poly -> readBelow(holder, poly.as(), read))
                    .toList();
        }

        /**
         * A value with its coefficient carried into what it holds — the form the union stores, so that a bulked operand
         * and the copies it stands for merge to the same value. A rec pushes it into its entries, all the way down
         * ({@code {2}[b=>[c=>1]]} is {@code [b=>[c=>{2}1]]}), read through its rels so nothing is auto-resolved; anything
         * else keeps it — an atom of the merge, a lst included, whose coefficient already is its multiplicity in an objs
         * set ({@code {2}1}, {@code {2}[1,2]}). It is the law that a polynomial's coefficient distributes across its
         * monomials, {c}[x=>y,w=>z] = [x=>{c}y,w=>{c}z] (Marko, 2026-12-18), which rec's sum applies to every operand.
         */
        static Obj distributed(final Obj value) {
            if (value.c().isOne() || !value.isRec())
                return value;
            final Map<Obj, Obj> none = new LinkedHashMap<>();
            return mergeRecRecursion(rec(none).self(none, value.c(cInt::one).tid(), value.vid()), value.asRec());
        }
    }
}
