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
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.ArrayList;
import java.util.Collections;
import java.util.function.BinaryOperator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.DOM;
import static studio.phaseshift.metatron.Tokens.REL_TID;
import static studio.phaseshift.metatron.Tokens.RNG;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.A;
import static studio.phaseshift.metatron.isa.m.mInstSet.ID_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.split_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.Helper.autoToggle;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instA;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.Tuple.Pair;

public interface Rel extends PolyStruct<Rel, Tuple.Pair<Obj, Obj>> {

    // Rel with coefficient {0}: noobj typed as a Rel, for a method that answers a Rel or nothing.
    Rel REL_NOOBJ = rel(Pair.with(noobj(), noobj()), REL_TID.zero(), null);

    static Rel rel_noobj() {
        return REL_NOOBJ;
    }

    public static Rel rel0() {
        return rel(Pair.with(noobj(), noobj()), REL_TID.zero(), null);
    }

    @Override
    Rel clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Pair<Obj, Obj> jvm();

    @Override
    default boolean isResolved(final boolean nested) {
        return this.jvm().get0().isResolved(nested) && this.jvm().get1().isResolved(nested);
    }

    @Override
    default Stream<Obj> keys() {
        return this.first().stream();
    }

    @Override
    default Stream<Obj> values() {
        return this.second().stream();
    }

    @Override
    default long count() {
        return 2;
    }

    @Override
    default <OBJ extends Obj> OBJ atDirect(final Obj key) {
        return Rel.Helper.atToggle(this, key, false);
    }

    /// /////////////////////////////////////////////////////////
    /// /////////////////////////////////////////////////////////

    default Obj first() {
        return this.firstDirect().autoResolve(this);
    }

    default Obj second() {
        return this.secondDirect().autoResolve(this);
    }

    // an end carries the arrow's point, its point coefficient; the span is its type's power (Marko, 2026-12-09), no count
    default Obj firstDirect() {
        return this.tid().p().isOne() ? this.jvm().get0() : this.jvm().get0().c(c -> c.mult(this.tid().p()));
    }

    default Obj secondDirect() {
        return this.tid().p().isOne() ? this.jvm().get1() : this.jvm().get1().c(c -> c.mult(this.tid().p()));
    }

    default Rel first(final Obj key) {
        return this.jvm(Pair.with(key, this.jvm().get1()));
    }

    default Rel second(final Obj value) {
        return this.jvm(Pair.with(this.jvm().get0(), value));
    }

    @Override
    default boolean has(final Obj key) {
        return this.jvm().get0().test(key);
    }


    /*@Override
    default Rel autoResolve(final Obj obj) {
        return this.first(this.first().autoResolve(obj)).second(this.second().autoResolve(obj));
    }*/

    default <O extends Obj> O at(final Obj key) {
        return Rel.Helper.atToggle(this, key, true);
    }

    /*@Override
    default <O extends Obj> O at(final Obj key) {
        return (O) (this.first().matches(key) ? this.second() : noobj());
    }*/

    @Override
    default Obj pop() {
        final Obj value = this.second();
        this.at(this.firstDirect(), noobj(), MUTABLE);
        return value;
    }

    @Override
    default Rel push(final Obj obj) {
        this.at(this.firstDirect(), obj, MUTABLE);
        return this;
    }

    @Override
    default Rel at(final Obj first, final Obj second, final BiFunction operation) {
        return (Rel) operation.apply(this, Pair.with(first, second));
    }

    @Override
    default <O extends Obj> Stream<O> elements() {
        return Stream.of(this.jvm().get0().c(c -> c.mult(this.tid().p())).as(), this.jvm().get1().c(c -> c.mult(this.tid().p())).as());
    }

    @Override
    default <OBJ extends Obj> Stream<OBJ> valueElements() {
        return (Stream<OBJ>) this.second().stream();
    }


    /*@Override
    default Obj tid(final fURI tid) {
       return tid.isZero() ? this.zero() : PolyStruct.super.tid(tid);
    }*/

    /*default Type dom() {
        return this.value().getValue0().dom();
    }

    default Type rng() {
        return this.value().getValue1().rng();
    }*/

    ///////////////////////////////////////////////////////////////////////////
    // RING OPERATIONS
    ///////////////////////////////////////////////////////////////////////////

    /**
     * Multiplicative identity: the identity relation id()
     * For any relation r, r.mult(one()) = r and one().mult(r) = r
     */
    default Rel one() {
        return rel(instA(ID_INST_TID.dom(A).rng(A)), instA(ID_INST_TID.dom(A).rng(A)));
    }

    /**
     * Check if this relation is the multiplicative identity.
     * A relation is one if it's the identity relation id()=>id()
     */
    default boolean isOne() {
        // Check if both domain and range are id() instructions
        // Use path() to get base TID without query parameters (dom/rng qualifiers)
        return this.jvm().get0().isObjInst() &&
                this.jvm().get1().isObjInst() &&
                this.jvm().get0().asInst().tid().path().equals(ID_INST_TID.path()) &&
                this.jvm().get1().asInst().tid().path().equals(ID_INST_TID.path());
    }

    /**
     * Additive identity: the zero relation (noobj=>noobj)
     * For any relation r, r.plus(zero()) = r
     */
    @Override
    default Rel zero() {
        return rel(noobj(), noobj());//.selfTID(REL_TID.zero()).as();
    }

    /**
     * Check if this relation is the additive identity.
     * A relation is zero if both domain and range are noobj
     */
    default boolean isZero() {
        return this.jvm().get0().isNoObj() && this.jvm().get1().isNoObj();
    }

    default boolean isNoObj() {
        // The point counts arrows. A span belongs to the arrow's type, including a span of zero.
        return this.isZero() || this.tid().p().isZero();
    }

    /**
     * Relation multiplication: composition, with each arrow read as the stream function {@code is(dom)·rng} — keep
     * what matches the domain, then apply the range. When this arrow's range is an object, the JOIN, the argument's
     * domain filters it and the argument's range is APPLIED to it: {@code (a=>b)·(c=>d)} is {@code a=>b.d}, one
     * arrow per object {@code d} yields, and nothing when {@code b} does not match {@code c}. A value range is a
     * constant, so arrows between values compose as they always have ({@code (1=>2)·(2=>3)} is {@code 1=>3}), and a
     * code range consumes the join ({@code (a=>2)·(int::T=>plus(1))} is {@code a=>3}). When this arrow's range is code,
     * the join is still to come, so the composite defers this very step: its range runs the code, lifts each object
     * it yields into that object's own arrow, composes it with the argument, and reads the range —
     * {@code (a=>f)·(c=>d)} is {@code a=>f.-<(id()=>id()).mult((c=>d)).rng()}. Either way the join propagates
     * forward, and the product is the stream ring's composition: associative, with the unity id()=>id() and the zero
     * noobj=>noobj.
     * <p>
     * BILINEAR IN THE MIDDLE (Marko, 2026-12-01): a rel is a sum of its {@link Helper#arrows}, so every member of the
     * join meets every member of the argument's domain, and a meeting counts by both members' counts and both
     * arrows' points: {@code (a=>{b,c})·(b=>x)} is {@code a=>x}, {@code (a=>{2}b)·(b=>x)} is {@code {2}(a=>x)}. Arrows
     * that do not meet compose to the zero.
     */
    default Obj mult(final Rel rhs) {
        if (this.isOne()) return rhs;
        if (rhs.isOne()) return this;
        if (this.isZero() || rhs.isZero()) return this.zero();
        final Obj domain = this.jvm().get0();
        final Obj join = this.jvm().get1();
        if (join.isObjCall())
            return rel(domain, code(Stream.concat(join.asCall().insts().stream(),
                    split_(this.one()).mult_(rhs).rng_().insts().stream()).toList()));
        final List<Obj> arrows = new ArrayList<>();
        for (final Obj member : join.stream().toList()) {
            for (final Obj pattern : rhs.jvm().get0().stream().toList()) {
                if (!member.c(cInt.ONE()).test(pattern.c(cInt.ONE())))
                    continue;
                final Obj image = rhs.jvm().get1().apply(member.c(cInt.ONE()));
                if (image.isFail())
                    return image;
                // an arrow's span is its type's power, never a count (Marko, 2026-12-09), so paths count by points
                final cInt count = this.tid().p().mult(rhs.tid().p()).mult(member.c()).mult(pattern.c());
                image.stream().forEach(y -> arrows.add(rel(domain, y, Helper.productType(this, rhs, y).c(count), null)));
            }
        }
        return arrows.isEmpty() ? this.zero() : 1 == arrows.size() ? arrows.getFirst() : objs(arrows);
    }

    /**
     * Additive inverse: -1 on the arrow's point, so an arrow and its inverse cancel in a sum,
     * {@code (a=>b) + -(a=>b)} is the zero (Marko, 2026-11-28). The flip is the {@link #conv()}.
     */
    // @Override
    default Rel neg() {
        return rel(this.jvm(), this.tid().c(c -> c.inv()), this.vid());
    }

    /**
     * The converse: the ends swapped and the point kept, {@code (a=>b)} to {@code (b=>a)}. It is the transpose of
     * the arrow's matrix and an involution. At an arrow whose ends are no rels it is the inverse under composition at
     * those ends: {@code (a=>b)·(b=>a)} is {@code a=>a}.
     * <p>
     * A NESTED REL IS CONVERSED THROUGH (Marko, 2026-12-04): {@code (x=>y)ᵀ = yᵀ=>xᵀ}, each rel an end holds (or a
     * stream of ends holds) conversed in turn, so a chain runs back nested to the left, {@code a=>(b=>(c=>d))} to
     * {@code ((d=>c)=>b)=>a}, and the converse is anti-distributive where a nested end is a vertex of a composition.
     * Swapping only the outer ends answered {@code (b=>(c=>d))=>a}. A nested end is conversed too, while composition
     * meets an end as a vertex, so a rel with a nested end composes with its converse to nothing:
     * {@code (a=>(b=>c))·((c=>b)=>a)} meets {@code b=>c} with {@code c=>b}.
     * <p>
     * A TYPED ARROW RUNS BACK IN ITS TYPE'S CONVERSE (Marko, 2026-12-09): {@code created::(marko=>lop)} is
     * {@code {-1}created::(lop=>marko)}, the span of its type negated and its point kept, so the converse is still an
     * involution. rel is every pair, its own converse, so an untyped arrow keeps its tid.
     */
    default Rel conv() {
        final UnaryOperator<Obj> through = end -> objs(end.stream().map(member -> member.isRel() ? member.asRel().conv() : member));
        final fURI tid = REL_TID.equals(this.tid().basePath()) ? this.tid() : this.tid().s(this.tid().s().neg());
        // the ends as stored: firstDirect()/secondDirect() carry the rel's point onto them, which the tid already keeps,
        // so read through them a pointed rel's converse compounded its point ({2}(a=>b) twice was {2}({4}a=>{4}b))
        return this.clone(Pair.with(through.apply(this.jvm().get1()), through.apply(this.jvm().get0())), tid, this.vid());
    }

    /**
     * THE CYCLES OF A REL (Marko, 2026-12-04): how often its tail, the value its first end traversals back to, comes back
     * along the chain, its ends' values read in order ({@link Helper#words}). {@code a=>(b=>(c=>b))} has none, its tail
     * {@code a} met once, and its converse {@code ((b=>c)=>b)=>a} has one, its tail {@code b} met again. A stream end is
     * a sum, so {@code a=>{b,a}} has the cycles of {@code a=>b} and {@code a=>a}, one, and a point weights its word.
     */
    @Override
    default long cycles() {
        return Poly.Helper.cycles(Helper.words(this));
    }

    /**
     * Addition: combine relations into an Objs collection.
     * (a=>b).plus(c=>d) = {(a=>b), (c=>d)}
     * Special case: zero + a = a (additive identity)
     */
    default Rel plus(final Rel rhs) {
        // Handle additive identity: 0 + a = a and a + 0 = a
        if (this.isZero()) return rhs;
        if (rhs.isZero()) return this;
        // create objs collection from both relations
        return this;// objs(this, rhs);
    }

    /**
     * Subtraction: r1.minus(r2) = r1.plus(r2.neg())
     * Inherited from Ring interface.
     */
   /* @Override
    default Rel minus(final Rel r) {
        return Ring.O.super.minus(r);
    }*/

    public static final class Helper {
        // Only a single relation updates the receiver. Coupling can widen the tail and a derivative can change its type.
        public static Obj result(final Obj lhs, final Obj value) {
            if (!lhs.isRel() || lhs.isNoObj() || !value.isRel() || value.isNoObj() || value == lhs
                    || (null == lhs.vid() && null == value.vid()))
                return value;
            return lhs.tid().equals(value.tid()) ? lhs.jvm(value.relValue()) : value.vid(lhs.vid());
        }

        private Helper() {
            // do nothing
        }

        /**
         * Composition consumes the entire left range and the right domain. For instance, the product of
         * rel[str,int] and rel[int,bool,uri] has path rel[str,bool,uri]. The point of the join counts
         * the product, while each member of a stream at the right end is emitted separately.
         */
        private static fURI productType(final Rel lhs, final Rel rhs, final Obj image) {
            if (!lhs.tid().hasPoly() || !rhs.tid().hasPoly() || rhs.jvm().get1().isObjCall())
                return REL_TID;
            if (!REL_TID.equals(lhs.tid().basePath()) || !REL_TID.equals(rhs.tid().basePath()))
                return REL_TID;
            final List<String> left = lhs.tid().poly();
            final List<String> right = rhs.tid().poly();
            final List<String> path = new ArrayList<>();
            if (singleVertex(left.getFirst()))
                path.add(left.getFirst());
            else if (!addVertex(path, lhs.jvm().get0(), cInt.ONE()))
                return REL_TID;
            // A run or alternative can cross the join. Keep the declared suffix whenever the
            // join consumes exactly its first entry. Otherwise read the surviving vertices.
            if (singleVertex(right.getFirst()) && !rhs.jvm().get1().isObjs())
                path.addAll(right.subList(1, right.size()));
            else {
                Obj tail = image;
                cInt point = cInt.ONE();
                while (tail.isRel()) {
                    point = point.mult(tail.tid().p());
                    if (!addVertex(path, tail.asRel().jvm().get0(), point))
                        return REL_TID;
                    tail = tail.asRel().jvm().get1();
                }
                if (!addVertex(path, tail, point))
                    return REL_TID;
            }
            return REL_TID.poly(path);
        }

        private static boolean singleVertex(final String entry) {
            final fURI vertex = fURI.Singleton.polyEntry(entry);
            return vertex.p().isOne() && !vertex.c().isZeroable() && !vertex.hasBranches();
        }

        private static boolean addVertex(final List<String> path, final Obj vertex, final cInt point) {
            if (vertex.isObjs() || vertex.isAuto() || vertex.tid().hasPoly())
                return false;
            // A bracket entry is a URI value. Its leading coefficient counts values at the vertex.
            path.add(vertex.tid().s(vertex.c().mult(point)).p(cInt.ONE()).toString());
            return true;
        }

        /** Rotate at the selected relation using its stored ends, so neither navigation nor rotation evaluates an end. */
        public static Obj reassociate(final Rel lhs, final Obj path, final boolean converse) {
            if (path.isNoObj())
                return reassociate(lhs, List.of(), 0, converse);
            final fURI address = path.uriValue();
            final List<String> steps = address.path();
            if (!path.tid().s().isOne() || !path.tid().p().isOne()
                    || !address.equals(f(String.join("/", steps))))
                return noobj();
            return reassociate(lhs, steps, 0, converse);
        }

        private static Obj reassociate(final Rel lhs, final List<String> path, final int depth, final boolean converse) {
            final Obj dom = lhs.jvm().get0();
            final Obj rng = lhs.jvm().get1();
            if (depth == path.size()) {
                final Obj inner = converse ? dom : rng;
                if (!inner.isRel() || inner.hasVID() || !REL_TID.equals(inner.tid()))
                    return noobj();
                final var ends = inner.asRel().jvm();
                return converse
                        ? reassociated(lhs, ends.get0(), rel(ends.get1(), rng))
                        : reassociated(lhs, rel(dom, ends.get0()), ends.get1());
            }
            final Obj child = switch (path.get(depth)) {
                case DOM -> dom;
                case RNG -> rng;
                default -> noobj();
            };
            if (!child.isRel())
                return noobj();
            final Obj rotated = reassociate(child.asRel(), path, depth + 1, converse);
            if (rotated.isNoObj())
                return noobj();
            return DOM.equals(path.get(depth)) ? reassociated(lhs, rotated, rng) : reassociated(lhs, dom, rotated);
        }

        private static Rel reassociated(final Rel lhs, final Obj dom, final Obj rng) {
            final fURI tid = REL_TID.s(lhs.tid().s()).p(lhs.tid().p());
            return rel(dom, rng, tid, null);
        }

        /**
         * THE WORDS A REL WRITES ({@link Rel#cycles}, and a rec's traversals in {@link Rec#cycles}): its ends' values in
         * order, a nested rel writing its own ends in turn, each word with the points along it multiplied. A stream end
         * is a sum, so each of its members writes words of its own, and an end that is no rel is one letter, a lst or a
         * rec among them.
         */
        public static Map<List<Obj>, cInt> words(final Obj end) {
            final Map<List<Obj>, cInt> words = new LinkedHashMap<>();
            end.stream().forEach(member -> {
                final Obj unit = member.p(cInt.ONE());
                if (!unit.isRel())
                    words.merge(List.of(unit), member.tid().p(), cInt::plus);
                else
                    words(unit.asRel().jvm().get0()).forEach((first, before) -> words(unit.asRel().jvm().get1()).forEach((second, after) ->
                            words.merge(Stream.concat(first.stream(), second.stream()).toList(), member.tid().p().mult(before).mult(after), cInt::plus)));
            });
            return words;
        }

        /** The pointwise bound of two sums of arrows. An absent arrow has point zero. */
        public static Obj bound(final Obj lhs, final Obj rhs, final boolean meet) {
            final Map<Obj, Long> left = points(lhs);
            final Map<Obj, Long> right = points(rhs);
            final Set<Obj> arrows = new LinkedHashSet<>(left.keySet());
            arrows.addAll(right.keySet());
            return objs(arrows.stream().map(arrow -> {
                final long a = left.getOrDefault(arrow, 0L);
                final long b = right.getOrDefault(arrow, 0L);
                return arrow.p(meet ? Math.min(a, b) : Math.max(a, b));
            }).filter(arrow -> !arrow.tid().p().isZero()));
        }

        /**
         * THE HADAMARD PRODUCT (Marko, 2026-12-23), {@code hmult}, sugar {@code =o=}: a second product over the sum of
         * arrows, linear in both rels, their arrows multiplied as the cells of two matrices are. A rel's jvm is the pair of
         * its ends, so the lhs meets each rel of the argument end by end, first with first and second with second, at the
         * lhs's point times the argument's. A nested rel meets a nested rel the same way, written into itself, a lst end
         * meets a lst end by lst's own product ({@link Lst.Helper#hmult(Lst, Lst)}), and a rec end a rec end by rec's
         * ({@link Rec.Helper#hmult}; Marko, 2026-12-24), all by the Hadamard product's recursion
         * ({@link Poly.Helper#filterPolyRecursion}), and a stream end meets the other end
         * member by member, as => is bilinear: {@code (a=>{b,c}) =o= (_=>c)} is {@code a=>c}. Other ends meet as lst's
         * letters do ({@link Lst.Helper#letter}), their points multiplied. A rel with an end that meets nothing is no
         * arrow, and {@code (_=>_)}, every arrow, is the one.
         * <p>
         * THE LHS REL'S MUTATED FORM (Marko, 2026-12-23): its products with the argument's rels are summed as plus sums
         * rels. One rel is written into the lhs, which keeps its type and its vid (the lhs type is what passes through);
         * several rels are no one form of it, so they keep its type and drop its vid, as objs reduced to new objs do.
         */
        public static Obj hmult(final Rel lhs, final Obj rhs) {
            final List<Obj> cells = rhs.stream().map(member -> cell(lhs, member.asRel())).filter(cell -> !cell.isNoObj()).toList();
            final List<Obj> product = 1 >= cells.size() ? cells : sum(objs(cells)).stream().toList();
            return 1 == product.size()
                    ? result(lhs, product.getFirst().tid(lhs.tid().p(product.getFirst().tid().p())))
                    : objs(product.stream().map(rel -> rel.tid(lhs.tid().p(rel.tid().p()))));
        }

        /**
         * One rel by one rel, end by end: the rel of their met ends at the product of their points, or noobj. A rec's
         * entries meet as these arrows do ({@link Rec.Helper#hmult}).
         */
        static Obj cell(final Rel lhs, final Rel rhs) {
            final Obj first = ends(lhs.jvm().get0(), rhs.jvm().get0());
            final Obj second = ends(lhs.jvm().get1(), rhs.jvm().get1());
            return first.isNoObj() || second.isNoObj() ? noobj() : rel(first, second).p(lhs.tid().p().mult(rhs.tid().p()));
        }

        /**
         * Two ends met member by member: two polys of one kind by the Hadamard product's recursion
         * ({@link Poly.Helper#filterPolyRecursion}), written into the left one, and any other two as letters, their
         * points multiplied.
         */
        private static Obj ends(final Obj left, final Obj right) {
            return objs(left.stream().flatMap(u -> right.stream().map(v -> {
                if (u.isPolyStruct() && v.isPolyStruct())
                    return Poly.Helper.filterPolyRecursion(u.asPoly(), v.asPoly());
                final Obj letter = Lst.Helper.letter(u.p(cInt.ONE()), v.p(cInt.ONE()));
                return letter.isNoObj() ? letter : letter.p(u.tid().p().mult(v.tid().p()));
            })).filter(end -> !end.isNoObj()));
        }

        /** Compare sums of arrows by their signed points, including factored stream ends. */
        public static boolean equalGraphs(final Obj left, final Obj right) {
            return left.stream().allMatch(Obj::isRel) && right.stream().allMatch(Obj::isRel)
                    && traversalPoints(left).equals(traversalPoints(right));
        }

        private static Map<Obj, Long> points(final Obj end) {
            return points(end, member -> {
                final cInt point = member.tid().p();
                if (!point.isExact() || null == point.min())
                    throw MTronException.of("a meet and a join compare points, and %s holds a range", member);
                return point.min();
            }, Math::addExact, Math::multiplyExact, 0L);
        }

        private static Map<Obj, cInt> traversalPoints(final Obj end) {
            return points(end, member -> member.tid().p(), cInt::plus, cInt::mult, cInt.ZERO());
        }

        /** Expand stream ends in place, keeping the type and bracketing of every nested arrow. */
        private static <P> Map<Obj, P> points(final Obj end, final Function<Obj, P> pointOf,
                                              final BinaryOperator<P> plus, final BinaryOperator<P> mult, final P zero) {
            final Map<Obj, P> points = new LinkedHashMap<>();
            end.stream().forEach(member -> {
                final P point = pointOf.apply(member);
                final Obj unit = member.p(cInt.ONE());
                if (member.isRel()) {
                    final var ends = member.asRel().jvm();
                    final Map<Obj, P> ranges = points(ends.get1(), pointOf, plus, mult, zero);
                    points(ends.get0(), pointOf, plus, mult, zero).forEach((dom, a) -> ranges.forEach((rng, b) ->
                            points.merge(rel(dom, rng, unit.tid(), null), mult.apply(point, mult.apply(a, b)), plus)));
                } else points.merge(unit, point, plus);
            });
            points.values().removeIf(zero::equals);
            return points;
        }

        /** A traversal in vertex order. Each boundary between adjacent vertices carries the type of its arrow. */
        private record Traversal(Obj tree, List<Obj> vertices, List<fURI> arrows) {
            Traversal(final Obj tree) {
                this(tree, new ArrayList<>(), new ArrayList<>());
                read(tree);
            }

            private void read(final Obj node) {
                if (node.isRel()) {
                    read(node.asRel().first());
                    arrows.add(node.tid());
                    read(node.asRel().second());
                } else vertices.add(node);
            }

            Obj project(final List<Obj> selected) {
                final List<Part> leaves = new ArrayList<>(selected.size());
                for (int i = 0; i < selected.size(); i++)
                    leaves.add(new Part(selected.get(i), i, i));
                final Part part = rebuild(tree, leaves.iterator());
                return part.first == part.last ? rel_noobj().zero() : part.value;
            }

            private static Part rebuild(final Obj node, final Iterator<Part> leaves) {
                if (!node.isRel()) return leaves.next();
                final Part left = rebuild(node.asRel().first(), leaves);
                final Part right = rebuild(node.asRel().second(), leaves);
                if (left.value.isNoObj()) return right;
                if (right.value.isNoObj()) return left;
                final fURI type = left.last + 1 == right.first ? node.tid() : REL_TID;
                return new Part(rel(left.value, right.value, type, null), left.first, right.last);
            }
        }

        private record Part(Obj value, int first, int last) { }

        /** Each word of the mask acts on the vertices of each traversal, at the product of their points. */
        public static Obj select(final Obj graph, final Obj argument) {
            // a closed mask is computed once for the whole graph, as a gather's argument is (Inst.Helper.isClosed): applied
            // to the gathered graph, it ran once per member, at the member's point, which the traversals already count
            final Obj rules = !argument.isCall() ? argument : Inst.Helper.isClosed(argument) ? argument.apply() : argument.apply(graph);
            if (rules.isRel()) return Poly.Helper.selectRelRecursion(graph.asRel(), rules.asRel(), false);
            final Lst mask = rules.asLst();
            final var masks = Lst.Helper.words(mask.lstValue(), mask.tid().p());
            final List<Obj> result = new ArrayList<>();
            traversalPoints(graph).forEach((tree, point) -> {
                final Traversal traversal = new Traversal(tree);
                masks.forEach((word, weight) -> {
                    final List<Obj> slots = Lst.Helper.lay(Lst.Helper.laid(word), traversal.vertices.size());
                    final List<Obj> selected = new ArrayList<>(Collections.nCopies(traversal.vertices.size(), noobj()));
                    select(traversal, slots, 0, selected, point.mult(weight), result);
                });
            });
            return objs(result.stream());
        }

        private static void select(final Traversal traversal, final List<Obj> slots, final int index,
                                   final List<Obj> selected, final cInt weight, final List<Obj> result) {
            if (index == slots.size()) {
                traversalPoints(traversal.project(selected)).forEach((arrow, pointCoefficient) -> result.add(arrow.p(weight.mult(pointCoefficient))));
                return;
            }
            final Obj slot = slots.get(index);
            final Obj vertex = traversal.vertices.get(index);
            if (Lst.Helper.isKeep(slot)) {
                selected.set(index, vertex);
                select(traversal, slots, index + 1, selected, weight, result);
                return;
            }
            slot.apply(vertex).stream().forEach(answer -> {
                if (answer.isFail()) {
                    result.add(answer);
                    return;
                }
                final Obj value = answer.p(cInt.ONE());
                selected.set(index, value.equals(Uri.ONE) ? noobj() : value);
                select(traversal, slots, index + 1, selected, weight.mult(answer.tid().p()), result);
            });
        }

        /** Consume each prefix in order, multiplying points and retaining the vertex at the join. */
        public static Obj derivative(final Obj graph, final Obj prefix) {
            if (!prefix.isLst()) return consume(graph, prefix);
            final Lst steps = prefix.asLst();
            final List<Obj> result = new ArrayList<>();
            Lst.Helper.words(steps.lstValue(), steps.tid().p()).forEach((word, weight) -> {
                Obj suffix = graph;
                for (final Obj step : word) {
                    if (!step.isRel()) throw MTronException.of("rel deriv expects a rel prefix, got %s", step);
                    suffix = consume(suffix, step);
                }
                suffix.stream().map(term -> term.p(term.tid().p().mult(weight))).forEach(result::add);
            });
            return objs(result.stream());
        }

        private static Obj consume(final Obj graph, final Obj prefixes) {
            final var terms = traversalPoints(graph);
            final List<Obj> result = new ArrayList<>();
            traversalPoints(prefixes).forEach((prefix, coefficient) -> {
                final Traversal head = new Traversal(prefix);
                terms.forEach((tree, pointCoefficient) -> {
                    final Traversal traversal = new Traversal(tree);
                    final Obj residual;
                    if (prefix.tid().equals(REL_TID) && prefix.asRel().isOne()) residual = tree;
                    else if (head.vertices.size() > traversal.vertices.size()
                            || !traversal.vertices.subList(0, head.vertices.size()).equals(head.vertices)
                            || !traversal.arrows.subList(0, head.arrows.size()).equals(head.arrows)) return;
                    else if (head.vertices.size() == traversal.vertices.size()) residual = rel_noobj().one();
                    else {
                        final List<Obj> suffix = new ArrayList<>(traversal.vertices);
                        Collections.fill(suffix.subList(0, head.arrows.size()), noobj());
                        residual = traversal.project(suffix);
                    }
                    result.add(residual.p(pointCoefficient.mult(coefficient)));
                });
            });
            return objs(result.stream());
        }

        /** The traversals in the box product, one coordinate moving at each step. */
        public static Obj shuffle(final Obj lhs, final Obj rhs) {
            final List<Obj> traversals = new ArrayList<>();
            final List<Rel> rights = rhs.stream().map(Obj::asRel).toList();
            for (final Obj member : lhs.stream().toList()) {
                final Rel left = member.asRel();
                final Map<List<Obj>, cInt> leftWords = words(left);
                for (final Rel right : rights) {
                    if (left.isOne())
                        traversals.add(right.p(right.tid().p().mult(identityPoint(left))));
                    else if (right.isOne())
                        traversals.add(left.p(left.tid().p().mult(identityPoint(right))));
                    else {
                        final Map<List<Obj>, cInt> rightWords = words(right);
                        leftWords.forEach((u, a) -> rightWords.forEach((v, b) -> {
                            final cInt copies = a.mult(b);
                            if (!copies.isZero())
                                IteratorUtil.interleave(Collections.nCopies(u.size() - 1, true),
                                        Collections.nCopies(v.size() - 1, false),
                                        steps -> traversals.add(shuffleTraversal(u, v, steps).p(copies)));
                        }));
                    }
                }
            }
            return objs(traversals);
        }

        private static cInt identityPoint(final Rel unit) {
            return unit.tid().p().mult(unit.jvm().get0().tid().p()).mult(unit.jvm().get1().tid().p());
        }

        private static Obj shuffleTraversal(final List<Obj> u, final List<Obj> v, final List<Boolean> steps) {
            int i = u.size() - 1;
            int j = v.size() - 1;
            Obj traversal = pairVertex(u.get(i), v.get(j));
            for (final boolean first : steps.reversed()) {
                if (first) i--;
                else j--;
                traversal = rel(pairVertex(u.get(i), v.get(j)), traversal);
            }
            return traversal;
        }

        private static Uri pairVertex(final Obj a, final Obj b) {
            if (!a.isUri() || !b.isUri())
                throw MTronException.of("rel shuffle requires a uri vertex, got %s", a.isUri() ? b : a);
            return a.asUri().mult(b.asUri());
        }

        /**
         * {@code at} with an auto-resolve toggle: {@code doAuto=true} resolves the matched value
         * (the {@code at} behavior), {@code doAuto=false} returns it raw ({@code atDirect}).
         * A rel is a pair — the first element is the key, the second is the value.
         */
        public static <OBJ extends Obj> OBJ atToggle(final Rel arel, final Obj key, final boolean doAuto) {
            if (key.isUri()) {
                // an empty path is one step too: nothing below it to traversal
                final boolean singleSegment = key.uriValue().path().size() <= 1;
                final String step = singleSegment ? key.uriValue().toString() : key.uriValue().path().getFirst();
                final Uri asNode = uri(key.uriValue().asNode());
                if (arel.jvm().get0().test(asNode))
                    return autoToggle(arel,
                            key.uriValue().isBranch() ? rel(asNode, arel.jvm().get1()) : arel.jvm().get1(), doAuto);
                final boolean stepped = arel.jvm().get0().test(uri(f(step).asNode()));
                if (singleSegment) {
                    final Obj temp = autoToggle(arel, stepped ? arel.jvm().get1() : NoObj.noobj(), doAuto);
                    return (OBJ) (key.uriValue().isBranch() ? rel(key.uriValue().asNode().toUri(), temp) : temp);
                }
                // A PATH DESCENDS ONLY THROUGH WHAT IT MATCHED (2026-12-03): the rest of the key is read below this
                // rel's second only when its first is the key's first step. Descending regardless read (a=>(b=>c)) at
                // x/b as c, and peeled an absolute key (whose first step is the blank before its leading /) down to an
                // empty path on a traversal deeper than the key, where getFirst() threw: the selector's atDirect probe of a
                // split's lhs met that on a=>b=>c=>d=>e
                final fURI nextKey = key.uriValue().isBranch() ? key.uriValue().pretract(1).asBranch() : key.uriValue().pretract(1);
                if (!stepped || !arel.jvm().get1().isPolyStruct())
                    return (OBJ) noobj();
                final Poly below = arel.jvm().get1().as();
                return (OBJ) Poly.Helper.readBelow(doAuto ? arel : null, below,
                        child -> doAuto ? child.at(uri(nextKey)) : child.atDirect(uri(nextKey)));
            } else {
                return autoToggle(arel, arel.jvm().get0().test(key) ? arel.jvm().get1() : noobj(), doAuto);
            }
        }

        public static Obj rshiftRel(final Rel lhs, final Obj arg) {
            if (arg.isNoObj())
                return lhs.asRel().second();
            final Obj firstMatch = lhs.asRel().at(arg);
            if (!firstMatch.isNoObj())
                return firstMatch;
            if (lhs.asRel().second().isPolyStruct()) {
                return lhs.asRel().second().asPoly().at(arg);
            }
            return noobj();
        }

        /**
         * THE ARROWS OF A REL (Marko, 2026-12-01): a rel is bilinear in its ends, so {@code {a,b}=>c} is
         * {@code (a=>c) + (b=>c)}. One rel per member of the domain and member of the range, each end one obj, the
         * arrow counted by the two members' counts and its own point: {@code {2}(a=>{{3}b,c})} is {@code {6}(a=>b)}
         * and {@code {2}(a=>c)}. A noobj end has no members, so the zero rel has no arrows. The ends are read raw
         * ({@code jvm()}): {@code first()} and {@code second()} would scale them by the point a second time.
         */
        public static Stream<Rel> arrows(final Rel rel) {
            return rel.jvm().get0().stream().flatMap(dom -> rel.jvm().get1().stream()
                    .map(rng -> rel(dom.c(cInt.ONE()), rng.c(cInt.ONE()), rel.tid().c(c -> c.mult(dom.c()).mult(rng.c())), null)));
        }

        /**
         * >| ON A REL (Marko, 2026-12-14): the rel dom applied to the rel rng, as {@code x.>|[f]} applies {@code f}
         * ({@link Lst.Helper#fold}). A rel rng keeps its own rng: {@code 1=>(plus(2)=>neg())} answers {@code 3=>neg()}.
         */
        public static Obj cascade(final Rel lhs) {
            final List<Obj> answers = new ArrayList<>();
            for (final Obj dom : lhs.jvm().get0().stream().toList())
                for (final Obj rng : lhs.jvm().get1().stream().toList()) {
                    final Obj fail = applyTo(dom.c(cInt.ONE()), rng.p(cInt.ONE()),
                                             lhs.tid().p().mult(dom.c()).mult(rng.tid().p()), answers);
                    if (null != fail) return fail;
                }
            return objs(answers);
        }

        // the dom applied to one member of the rng; a rec is applied entry by entry, a rel or rec at the head of the rng is
        // entered by associativity, and a member counts by its point (parallel), keeping its span (serial)
        private static Obj applyTo(final Obj dom, final Obj rng, final cInt count, final List<Obj> answers) {
            if (Rec.Helper.holdsTraversals(rng)) {
                for (final Rel entry : rng.asRec().elements().toList()) {
                    final Obj fail = applyTo(dom, entry.p(cInt.ONE()), count.mult(entry.tid().p()), answers);
                    if (null != fail) return fail;
                }
                return null;
            }
            if (!rng.isRel()) return applied(dom, rng, count, null, answers);
            final Obj rest = rng.asRel().jvm().get1();
            for (final Obj member : rng.asRel().jvm().get0().stream().toList()) {
                final Obj head = member.p(cInt.ONE());
                final cInt along = count.mult(member.tid().p());
                if (head.isRel() || Rec.Helper.holdsTraversals(head)) {
                    for (final Rel entry : (head.isRel() ? Stream.of(head.asRel()) : head.asRec().elements()).toList()) {
                        final Obj fail = applyTo(dom, rel(entry.jvm().get0(), rel(entry.jvm().get1(), rest)), along.mult(entry.tid().p()), answers);
                        if (null != fail) return fail;
                    }
                } else {
                    final Obj fail = applied(dom, head, along, rest, answers);
                    if (null != fail) return fail;
                }
            }
            return null;
        }

        // the dom applied to the head of the rng, each answer kept with the rest of the rng
        private static Obj applied(final Obj dom, final Obj head, final cInt count, final Obj rest, final List<Obj> answers) {
            final Obj answered = Lst.Helper.fold(head.isLst() ? head.asLst() : lst(head), dom);
            for (final Obj answer : answered.stream().toList()) {
                if (answer.isFail()) return answer;
                answers.add(null == rest ? answer.c(c -> c.mult(count)) : rel(answer.c(cInt.ONE()), rest).c(count.mult(answer.c())));
            }
            return null;
        }

        /**
         * MERGE RELS INTO A REC (Marko, 2026-12-01): a stream of rels is a relation's expanded form and a rec of rels
         * its compressed one, so a merge into a rec gathers. Every rel is split into its {@link #arrows}. An arrow of
         * the argument rec whose ends are each {@code _} or {@code #} is a LAYOUT: it keeps a {@code _} end one obj and
         * gathers a {@code #} end, so {@code [_=>#]} gathers a domain's ranges, {@code [#=>_]} a range's domains, and
         * {@code [#=>#]} answers the marginals ({@code {(a=>b),(c=>b)}} as {@code [{a,c}=>{2}b]}). A rec is a sum, so
         * every layout lays the arrows out and the rec holds them all. With no layout, a domain's ranges gather, as
         * {@code [_=>#]} gathers them: the fold is then rec's own sum of the arrows, {@code {x,y}>-[=>]} is
         * {@code x>-[=>] + y>-[=>]}, and the empty bag folds to {@code [=>]} (Marko, 2026-12-01: tried, it is additive,
         * where also gathering the domains of equal ranges was not). Every other arrow of the argument is data, merged
         * with the lhs's. A count rides on the gathered member, once: {@code {{2}(a=>b),(a=>c)}} is
         * {@code [a=>{{2}b,c}]}.
         */
        public static Obj merge(final Obj rels, final Rec into) {
            final Map<Boolean, List<Rel>> arg = into.elements().map(Obj::<Rel>as).flatMap(Helper::arrows).collect(Collectors.partitioningBy(arrow ->
                    Stream.of(arrow.jvm().get0(), arrow.jvm().get1()).allMatch(end -> Rec.Helper.isIdentity(end) || (end.isUri() && end.uriValue().equals(ALL)))));
            final List<Rel> arrows = Stream.concat(rels.stream().map(Obj::<Rel>as).flatMap(Helper::arrows), arg.get(false).stream()).toList();
            final Stream<Rel> entries = arg.get(true).isEmpty() ? layout(arrows, true, false) :
                    arg.get(true).stream().flatMap(structure -> layout(arrows, Rec.Helper.isIdentity(structure.jvm().get0()), Rec.Helper.isIdentity(structure.jvm().get1())));
            // a gathered value is read in the merge's normal form, so the fold is rec's sum: rels of one root coupled
            final Map<Obj, Obj> gathered = entries.collect(Collectors.toMap(entry -> entry.jvm().get0(), entry -> entry.jvm().get1(), Obj::append, LinkedHashMap::new));
            gathered.replaceAll((_, value) -> Poly.Helper.normal(value));
            gathered.values().removeIf(Obj::isNoObj);
            return into.jvm(gathered);
        }

        /**
         * THE SUM OF RELS, ITS HEADS COUPLED (Marko, 2026-12-04): rec's merge joins the heads and the rec is unwrapped
         * back into rels, so the sum is a bag of rels with one rel per head and type, every rel {@link #coupled}:
         * {@code (a=>b) + (c=>d)} is {@code {a=>b,c=>d}}, {@code (a=>b) + (a=>c)} is {@code a=>{b,c}},
         * {@code (a=>(b=>c)) + (a=>(b=>d))} is {@code a=>(b=>{c,d})}, and arrows that cancel, like the zero rel with no
         * arrows at all, are noobj.
         */
        public static Obj sum(final Obj rels) {
            return objs(coupled(rels.stream().toList(), true));
        }

        /**
         * THE RELS OF ONE HEAD AND ONE GENERIC ARE ONE REL (Marko, 2026-12-04): => is bilinear, so {@code (b=>c) + (b=>d)}
         * is {@code b=>{c,d}}, the tails merging below the head as a rec's values merge ({@link Poly.Helper#withWalks}).
         * Each rel that couples ({@link #couples}) is split into its {@link #arrows}, their counts carried onto their
         * tails, and the tails of one head and generic merge into that head's one rel ({@link #headed}):
         * {@code {2}(b=>c) + (b=>d)} is {@code b=>{{2}c,d}}. Every rel couples in a sum; in a merge only the rels at a
         * head that repeats do, the others kept as they are written. A rel that does not couple and every member that
         * is no rel are kept as they are.
         */
        public static List<Obj> coupled(final List<Obj> members, final boolean every) {
            final Map<fURI, fURI> generics = new HashMap<>();
            members.stream().filter(Obj::isRel).map(Obj::asRel).forEach(rel -> {
                final fURI tid = rel.c(cInt.ONE()).tid();
                if (!generics.containsKey(tid))
                    generics.put(tid, couples(rel));
            });
            final Function<Obj, fURI> generic = member -> generics.get(member.c(cInt.ONE()).tid());
            final Predicate<Obj> couples = member -> member.isRel() && null != generic.apply(member);
            final Map<List<Obj>, Long> heads = members.stream().filter(couples).flatMap(rel -> rel.asRel().jvm().get0().stream()
                            .map(head -> List.of(head.c(cInt.ONE()), uri(generic.apply(rel)))))
                    .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
            final Predicate<Obj> kept = member -> !couples.test(member) || (!every && member.asRel().jvm().get0().stream()
                    .allMatch(head -> 1 == heads.get(List.of(head.c(cInt.ONE()), uri(generic.apply(member))))));
            if (!every && members.stream().allMatch(kept))
                return members;
            // each rel read as its arrows, as arrows() reads it, but never built: a typed arrow may not be of its rel's
            // type ({@code 1=>'tally'} is no rel[int,{2}str]), so only its tail, counted, and its rel's type are kept
            final Map<List<Obj>, List<Obj>> tails = new LinkedHashMap<>();
            final Map<List<Obj>, Set<fURI>> tids = new HashMap<>();
            members.stream().filter(kept.negate()).map(Obj::asRel).forEach(rel -> rel.jvm().get0().stream().forEach(head -> {
                final List<Obj> key = List.of(head.c(cInt.ONE()), uri(generic.apply(rel)));
                tids.computeIfAbsent(key, _ -> new LinkedHashSet<>()).add(rel.c(cInt.ONE()).tid());
                rel.jvm().get1().stream().forEach(tail -> tails.computeIfAbsent(key, _ -> new ArrayList<>())
                        .add(tail.c(tail.c().mult(head.c()).mult(rel.c()))));
            }));
            final List<Obj> coupled = new ArrayList<>(members.stream().filter(kept).toList());
            tails.forEach((head, counted) -> {
                final Obj tail = Poly.Helper.withTraversals(objs(counted.stream()));
                if (null != tail && !tail.isNoObj())
                    coupled.add(headed(head.getFirst(), tail, tids.get(head), head.getLast().uriValue()));
            });
            return coupled;
        }

        /**
         * THE GENERIC A REL COUPLES UNDER (Marko, 2026-12-04): rels couple when their types refine one generic, the
         * point of its tail's generic aside, and the coupled rel is typed by that generic, its tail's generic pointed by
         * the tail's count: {@code route::(1=>'tally') + route::(1=>'mark')}, a route a {@code rel[int,str]}, is
         * {@code rel[int,{2}str]::(1=>{'tally','mark'})}, which couples with a further route in turn. A plain rel
         * couples as a rel. A type with no one tail generic (a path type, {@code rel[int,str{?},bool]}) does not
         * couple: null.
         */
        public static fURI couples(final Rel rel) {
            if (REL_TID.equals(rel.c(cInt.ONE()).tid()))
                return REL_TID;
            final fURI type = rel.type().tid();
            return type.hasPoly() && 2 == type.poly().size()
                    ? type.poly(List.of(type.poly().getFirst(), f(type.poly().getLast()).s(cInt.ONE()).toString()))
                    : null;
        }

        /**
         * THE ONE REL OF A HEAD (Marko, 2026-12-04): the coupled rels of one head are one rel, {@code head=>tail}. A
         * lone tail's point is the rel's, as a lone traversal keeps its point on its outermost range, and the rel keeps its
         * rels' type when they share one: {@code (a=>b) + (a=>b)} is {@code {2}(a=>b)}, as {@code -(a=>b)} is
         * {@code {-1}(a=>b)}, so one sum is written one way. A tail that is a stream keeps its members' points, and a
         * typed rel is typed by its generic ({@link #couples}), the tail's generic pointed by the tail's count.
         */
        public static Obj headed(final Obj head, final Obj tail, final Set<fURI> tids, final fURI generic) {
            if (!tail.isObjs()) {
                final fURI tid = 1 == tids.size() ? tids.iterator().next() : generic;
                return tail.c().isOne() ? rel(head, tail, tid, null) : rel(head, tail.c(cInt.ONE()), tid, null).c(tail.c());
            }
            if (REL_TID.equals(generic))
                return rel(head, tail);
            final fURI tailType = f(generic.poly().getLast());
            return rel(head, tail, generic.poly(List.of(generic.poly().getFirst(), tailType.s(tail.c()).toString())), null);
        }

        /**
         * the arrows laid out as a {@link #merge} layout orders: grouped by their one-obj ends, the members of a
         * gathered end counted by their arrows
         */
        private static Stream<Rel> layout(final List<Rel> arrows, final boolean oneDom, final boolean oneRng) {
            return arrows.stream().collect(Collectors.groupingBy(arrow -> List.of(oneDom ? arrow.jvm().get0() : noobj(), oneRng ? arrow.jvm().get1() : noobj()), LinkedHashMap::new, Collectors.toList()))
                    .values().stream().map(group -> rel(
                            oneDom ? group.getFirst().jvm().get0() : objs(group.stream().map(arrow -> arrow.jvm().get0().c(arrow.c()))),
                            oneRng && !oneDom ? group.getFirst().jvm().get1() : objs(group.stream().map(arrow -> arrow.jvm().get1().c(arrow.c())))));
        }
    }

}
