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
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.TypeHelper;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MLst;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.ProjectionFailureException;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.google.common.math.LongMath.saturatedAdd;
import static com.google.common.math.LongMath.saturatedMultiply;
import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.ID_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.Helper.autoToggle;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public interface Lst extends PolyStruct<Lst, List<Obj>> {

    // Lst with coefficient {0}: noobj typed as a Lst, for a method that answers a Lst or nothing.
    // a poly's payload is read unguarded (count(), isEmpty()), so it is empty and immutable rather than null
    Lst LST_NOOBJ = new MLst(List.of(), LST_TID.zero(), null);

    static Lst lst_noobj() {
        return LST_NOOBJ;
    }

    @Override
    default Stream<Rel> indexedStream() {
        final AtomicInteger i = new AtomicInteger(0);
        return this.jvm().stream().map(e -> rel(jnt(i.getAndIncrement()), e).c(c -> this.c()).as());
    }

    @Override
    default <OBJ extends Obj> Stream<OBJ> valueElements() {
        return this.elements();
    }

    @Override
    Lst clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    List<Obj> jvm();

    @Override
    default long count() {
        return this.jvm().size();
    }

    /**
     * THE CYCLES OF A LST (Marko, 2026-12-04): how often the letter at {@code [0]} comes back in the word, summed over
     * the words the lst is ({@link Helper#words}) by their coefficients: {@code [a,b,a]} has one, {@code [a,{a,b}]} the
     * cycles of {@code [a,a]} and {@code [a,b]}, one, and a sub-word is spliced into its word, so {@code [a,[b,a]]}
     * holds the letter {@code [b,a]} and has none, while {@code [a,{[b,a],c}]} has one.
     */
    @Override
    default long cycles() {
        return Poly.Helper.cycles(Helper.words(this.lstValue(), this.tid().p()));
    }

    default Lst add(final Obj obj) {
        return this.add(obj, IMMUTABLE);
    }

    default Lst add(final Obj obj, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        final ArrayList<Obj> newList = new ArrayList<>(this.lstValue());
        newList.add(obj);
        return (Lst) operation.apply(this, newList);
    }

    @Override
    default boolean has(final Obj key) {
        return key.isInt() ? this.jvm().size() > key.intValue().intValue() :
                key.isUri() &&
                        !key.uriValue().isEmpty() &&
                        CommonUtil.isInt(key.uriValue().path().getFirst()) &&
                        this.jvm().size() > Integer.valueOf(key.uriValue().path().getFirst());
    }

    default <OBJ extends Obj> Stream<OBJ> elements() {
        return (Stream) this.jvm().stream().map(e -> (null == e ? noobj() : e).autoResolve(this).c(c -> c.mult(this.c())));
    }

    @Override
    default Obj pop() {
        return this.lstValue().removeFirst();
    }

    @Override
    default Lst push(final Obj obj) {
        this.lstValue().add(obj);
        return this;
    }

    @Override
    default Stream<Obj> values() {
        return this.elements();
    }

    @Override
    default Stream<Obj> keys() {
        return this.indexedStream().map(Rel::first);
    }

    @Override
    default <OBJ extends Obj> OBJ atDirect(final Obj key) {
        return Lst.Helper.atToggle(this, key, false);
    }

    default Lst at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        if (key.isInt()) {
            final int keyIndex = key.intValue().intValue();
            final int effectiveIdx = keyIndex < 0 ? this.jvm().size() + keyIndex : keyIndex;
            if (effectiveIdx < 0)
                throw MTronException.of("lst index out of bounds: %d > %d", Math.abs(keyIndex), this.jvm().size());
            // A WRITE PAST THE END GROWS THE LST (Marko, 2026-12-02): the positions between hold noobj, the holes a lst
            // keeps at its ordinals, so index == size appends. A noobj written past the end deletes nothing
            if (effectiveIdx >= this.jvm().size() && value.isNoObj())
                return this;
            final ArrayList<Obj> newList = new ArrayList<>(this.lstValue());
            while (newList.size() <= effectiveIdx)
                newList.add(noobj());
            if (value.isNoObj())
                newList.remove(effectiveIdx);
            else
                newList.set(effectiveIdx, value);
            return (Lst) operation.apply(this, newList);
        } else if (key.isUri()) {
            final Int k = jnt(Long.parseLong(key.uriValue().path().get(0)));
            if (key.uriValue().path().size() == 1) {
                return this.at(k, value, operation);
            } else {
                // the slot is read as a read finds it (a negative index counts from the end, past the end is noobj),
                // so a write below a slot that holds no poly is refused by name, never by an IndexOutOfBounds
                final Obj v = this.atDirect(k);
                if (v.isPolyStruct()) {
                    return this.at(k, v.<Poly<?, ?>>as().at(uri(key.<Uri>as().uriValue().pretract(1)), value, operation), operation).as();
                } else {
                    throw MTronException.of("unknown key value for lst: %s => %s", key, value);
                }
            }
        } else {
            throw MTronException.of("unknown key for lst: %s", key);
        }
    }

    default <OBJ extends Obj> OBJ at(final int index) {
        return this.at(jnt(index));
    }

    @Override
    default <OBJ extends Obj> OBJ at(final Obj key) {
        return Lst.Helper.atToggle(this, key, true);
    }

    @Override
    default Lst c(final Function<cInt, cInt> f) {
        return (Lst) PolyStruct.super.c(f);
    }

    /**
     * THE WORD RING'S SUM (Marko, 2026-11-24 and 11-25; Claim 19 of ring-theoretic-distributed-structures.md): two
     * lsts add as two timelines, the prefix and suffix their words share factored out around one brace of what lies
     * between, as a uri's sum factors its paths: {@code [a,b,c] + [a,d,c]} is {@code [a,{b,d},c]}. Lsts that share no
     * moment are one lst whose slot branches them, {@code [1,2,3] + [4,5,6]} is {@code [{[1,2,3],[4,5,6]}]}, as
     * {@code <1/2/3> + <4/5/6>} is {@code <{1/2/3,4/5/6}>}: a stream of the two would not stay their sum under the
     * next plus, which maps over a stream. The sum reads its letters only by equality and applies none of their
     * operations ({@link Helper#sum}). This lst's own point floats over it (Theorem 3), as a uri's does, while the
     * argument counts by its point and the sum keeps that point coefficient on its letters: {@code [a,b,c] + {2}[a,d,c]} is
     * {@code [a,{b,{2}d},c]}, and {@code [a,b] + [a,b]} is {@code [{2}a,b]}.
     */
    default Lst plus(final Lst rhs) {
        return Helper.add(this, rhs, rhs.tid().p());
    }

    /**
     * THE WORD RING'S DIFFERENCE, the sum with the argument's additive inverse ({@link #neg}): {@code [a,b,c] - [a,b,c]}
     * is the zero, and {@code [a,b,c] - [a,d,c]} is {@code [a,{b,{-1}d},c]}.
     */
    default Lst minus(final Lst rhs) {
        return Helper.add(this, rhs, rhs.tid().p().mult(cInt.of(-1L)));
    }

    /**
     * THE ZERO OF THE WORD RING, {@code [noobj]}, the lst of a hole (Marko, 2026-11-25: "noobj is not in the carrier set
     * of lst::T. [noobj] is."): no word runs through a hole, so it is the sum of nothing and what a sum answers when its
     * words cancel ({@link Helper#sum}), it absorbs a product on either side ({@link #mult}), and every power of it is
     * itself but the unity. Any lst through a hole holds no word, so it is the zero too: a product with it, and a
     * power of it past one copy, answer {@code [noobj]}, its normal form, as the sum does, so
     * {@code [1,2] * [noobj,noobj]} is {@code [noobj]}, while the unity, the converse and the negation keep it as it is
     * written. noobj, nothing, stays the stream's: a product with noobj is noobj. The empty lst {@code [,]} is the
     * unity ({@link #one()}).
     */
    @Override
    default Lst zero() {
        return this.jvm(List.of(noobj()));
    }

    /**
     * THE WORD RING'S PRODUCT, concatenation: one timeline after another, {@code [1,2,3] * [4,5,6]} is
     * {@code [1,2,3,4,5,6]}, with the empty lst as its unity ({@link #one()}) and the zero absorbing it on either side:
     * {@code [1,2] * [noobj]} is {@code [noobj]} ({@link #zero()}), and so is a product with any lst through a hole,
     * which holds no word: {@code [1,2] * [noobj,noobj]} is {@code [noobj]}. The unity passes a lst on as it is
     * written, {@code [1,noobj] * [,]} is {@code [1,noobj]}, as the rewriter drops it. It splices the slots as they are,
     * braces included, so it distributes over the sum on both sides, and it applies none of its letters' operations:
     * {@code [[a=>b],c] * [[b=>e]]} is {@code [[a=>b],c,[b=>e]]}, the records' join left to a fold. This lst's own point
     * floats over it, and the argument's multiplies into the product's first letter, as a lst is multilinear in its
     * letters (Claim 24). A product with noobj, nothing, is nothing.
     */
    default Lst mult(final Lst rhs) {
        if (this.isNoObj() || rhs.isNoObj())
            return lst_noobj();
        return this.jvm(Helper.product(this.lstValue(), rhs.lstValue(), rhs.tid().p()));
    }

    /**
     * THE UNITY OF THE WORD RING, the empty word {@code [,]}: the identity of concatenation on both sides.
     */
    default Lst one() {
        return this.jvm(List.of());
    }

    /**
     * THE ADDITIVE INVERSE, -1 on the lst's point coefficient where the sum keeps it (Marko, 2026-11-25): on its first letter, as a
     * lst is multilinear in its letters (Claim 24), so {@code [1,2,3].neg()} is {@code [{-1}1,2,3]} and
     * {@code x + x.neg()} is the zero, while a point -1 on every slot is (-1)^n of the lst.
     */
    default Lst neg() {
        return this.isNoObj() ? this : this.jvm(Helper.scaled(this.lstValue(), cInt.of(-1L)));
    }

    @Override
    default boolean test(final Obj rhs) {
        if (this == rhs)
            return true;
        return rhs.isLst() ? Lst.Helper.testIndices(this, rhs.asLst()) : PolyStruct.super.test(rhs);
    }

    public static final class Helper {

        private Helper() {
            // do nothing
        }

        /**
         * A SPAN EXTENDS AN OBJ ALONG ITS OWN AXIS, AND A TOKEN, WHICH HAS NONE, ALONG ITS CONTAINER'S (Marko,
         * 2026-11-17 for values, 2026-11-18 for types, 2026-12-03 for instructions). A value, and a type read as a token,
         * has no axis of its own, so a lst, or an argument list, lays it: {@code [3{2}]} is {@code [3,3]}, a lst of two,
         * while {@code [{2}3]} keeps two 3s at its one index, and {@code [{4}int::T]} is
         * {@code [int::T,int::T,int::T,int::T]}, so {@code 1-<[{4}int::T]} is {@code [1,1,1,1]} as
         * {@code 1-<[int{4}::T]} is {@code [{4}1]}. A span of zero lays nothing ({@code [{0}int::T]} is {@code [,]}). An
         * instruction's axis is code, so its span stays on it, wherever it is written: {@code [{2}plus(1)]} is
         * {@code [plus(1).plus(1)]}, one slot, and the lst's own span lays slots ({@code [plus(1)]{2}} is
         * {@code [plus(1),plus(1)]}). Only an exact span lays; a range ({@code {*}int::T}, {@code {?}int::T}) stays a
         * run, so a declared {@code {*}int::T} takes any number of arguments. The entries as they are when none lays.
         */
        public static List<Obj> laid(final List<Obj> entries) {
            // an arrow's span is its type's power, no layout (Marko, 2026-12-09): {-1}created::(lop=>marko) is one slot
            final Predicate<Obj> lays = entry -> (entry.isMono() || entry.isPolyStruct() || entry.isType()) && !entry.isRel() &&
                    !entry.tid().s().isOne() && entry.tid().s().isExact() && null != entry.tid().s().min();
            return entries.stream().noneMatch(lays) ? entries : entries.stream()
                    // each index of a laid run is the entry without its span (TypeHelper.span: a base type's vid loses
                    // it too, as a base type is named by its tid)
                    .flatMap(entry -> lays.test(entry) ?
                            Stream.generate(() -> TypeHelper.span(entry, null)).limit(Typer.Helper.unfolds(Typer.UNFOLD_LST, Math.max(0L, entry.tid().s().min()))) :
                            Stream.of(entry))
                    .collect(Collectors.toCollection(ArrayList::new));
        }

        /**
         * A WORD'S SLOTS LAID OVER A TERM'S POSITIONS (Marko, 2026-12-10): a span on the keep slot {@code _} is a run of
         * positions, {@code {n}_} keeping n and a range as many as the slots after it leave, so {@code [{*}_,x]} keeps
         * every segment but the last, which x meets. Any other slot takes one position, its span its power, as a lst's
         * slots read an instruction's ({@link Lst.Helper#laid}). No more are laid than the term has positions.
         */
        static List<Obj> lay(final List<Obj> slots, final int positions) {
            long spare = positions - slots.stream().mapToLong(Helper::least).sum();
            final List<Obj> laid = new ArrayList<>();
            for (final Obj slot : slots) {
                long copies = least(slot);
                final cInt span = slot.tid().s();
                if (isKeep(slot) && !span.isExact() && 0L < spare) {
                    final long more = null == span.max() ? spare : Math.max(0L, Math.min(spare, span.max() - copies));
                    copies += more;
                    spare -= more;
                }
                for (long copy = 0L; copy < copies && laid.size() < positions; copy++)
                    laid.add(slot);
            }
            return laid;
        }

        /**
         * The positions a slot takes at least: one, or the least of a keep slot's span.
         */
        private static long least(final Obj slot) {
            return !isKeep(slot) ? 1L : Math.max(0L, null == slot.tid().s().min() ? 0L : slot.tid().s().min());
        }

        /**
         * The keep slot, {@code _}: the identity, which hands its segment on as it is written.
         */
        static boolean isKeep(final Obj slot) {
            return !slot.isNoObj() && slot.isInst() && ID_INST_TID.equals(slot.tid().basePath());
        }

        /**
         * THE CANONICAL SUM OF LSTS ({@link Lst#plus}), uri's {@code fURI.Helper.sum} over objects instead of segments,
         * with its scans for the shared prefix and suffix ({@link fURI.Helper#sharedPrefix}). Each lst counts as its
         * words ({@link #words}): like words add their coefficients, and a word at zero drops. What is left is written as
         * one lst, the prefix and suffix every word shares around one brace of the middles, sorted by their text. A
         * middle of one letter is that letter, and any other is a sub-word lst. So is one letter that is itself a lst,
         * wrapped as {@code [[x,y]]}, since a brace splices the lsts it holds. A single word is written alone, its
         * coefficient on its first letter ({@link #scaled}), and a sum of nothing, or of words that cancel, is the zero,
         * {@code [noobj]} ({@link Lst#zero()}).
         * Summing a stream at once is the fold of {@link Lst#plus} without re-expanding each partial sum.
         */
        public static List<Obj> sum(final Stream<Lst> lsts) {
            return collect(lsts.flatMap(lst -> words(lst.lstValue(), lst.tid().p()).entrySet().stream()));
        }

        public static List<Obj> product(final List<Obj> left, final List<Obj> right, final cInt point) {
            if (!left.isEmpty() && !(right.isEmpty() && point.isOne()) && (isZero(left) || isZero(right)))
                return List.of(noobj());
            final List<Obj> slots = new ArrayList<>(left);
            slots.addAll(right);
            return scaled(slots, point);
        }

        private static Lst add(final Lst lhs, final Lst rhs, final cInt point) {
            final Stream<Map.Entry<List<Obj>, cInt>> left = lhs.isNoObj() ? Stream.empty()
                    : words(lhs.lstValue(), cInt.ONE()).entrySet().stream();
            final List<Obj> slots = collect(Stream.concat(left, words(rhs.lstValue(), point).entrySet().stream()));
            return lhs.isNoObj() ? lst(slots) : lhs.jvm(slots);
        }

        // Combine weighted words before constructing the result. Only the final slots must satisfy the lhs type.
        private static List<Obj> collect(final Stream<Map.Entry<List<Obj>, cInt>> terms) {
            final Map<List<Obj>, cInt> words = new LinkedHashMap<>();
            terms.forEach(term -> words.merge(term.getKey(), term.getValue(), cInt::plus));
            final List<Map.Entry<List<Obj>, cInt>> live = words.entrySet().stream().filter(word -> !word.getValue().isZero()).toList();
            if (live.isEmpty())
                return List.of(noobj());
            if (1 == live.size())
                return scaled(live.getFirst().getKey(), live.getFirst().getValue());
            final List<List<Obj>> letters = live.stream().map(Map.Entry::getKey).toList();
            final int prefix = fURI.Helper.sharedPrefix(letters);
            final int suffix = fURI.Helper.sharedSuffix(letters, prefix);
            final List<Obj> first = letters.getFirst();
            final List<Obj> slots = new ArrayList<>(first.subList(0, prefix));
            // the middles in the order of their letters' text, a middle before every middle it begins, as a path sorts. A
            // brace is a sum, so its members may all be negative, as a negated brace's are: it is no stream of objs
            slots.add(objs(live.stream()
                    .map(word -> Map.entry(word.getKey().subList(prefix, word.getKey().size() - suffix), word.getValue()))
                    .sorted(Comparator.comparing(middle -> middle.getKey().stream().map(Obj::toString).toArray(String[]::new), Arrays::compare))
                    .map(middle -> 1 == middle.getKey().size() && !middle.getKey().getFirst().isLst()
                            ? middle.getKey().getFirst().p(middle.getValue())
                            : lst(new ArrayList<>(middle.getKey())).p(middle.getValue()))));
            slots.addAll(first.subList(first.size() - suffix, first.size()));
            return slots;
        }

        /**
         * Rotate each word by {@code k} positions modulo its own length and collect the sum again.
         * A nested lst letter moves as one slot. The processor carries the outer point of the lhs.
         */
        public static List<Obj> rot(final Lst lhs, final long k) {
            return collect(words(lhs.lstValue(), cInt.ONE()).entrySet().stream().map(term -> {
                final List<Obj> rotated = new ArrayList<>(term.getKey());
                if (!rotated.isEmpty())
                    Collections.rotate(rotated, Math.floorMod(k, rotated.size()));
                return Map.entry(rotated, term.getValue());
            }));
        }

        /**
         * The left quotient, linear in both word polynomials. The processor carries the outer lhs point.
         */
        public static List<Obj> derivative(final Lst lhs, final Lst prefix) {
            final Map<List<Obj>, cInt> prefixes = words(prefix.lstValue(), prefix.tid().p());
            return collect(words(lhs.lstValue(), cInt.ONE()).entrySet().stream().flatMap(term -> {
                final List<Obj> word = term.getKey();
                return prefixes.entrySet().stream()
                        .filter(p -> word.size() >= p.getKey().size()
                                && word.subList(0, p.getKey().size()).equals(p.getKey()))
                        .map(p -> Map.entry(word.subList(p.getKey().size(), word.size()), term.getValue().mult(p.getValue())));
            }));
        }

        /**
         * THE HADAMARD PRODUCT (Marko, 2026-12-23), {@code hmult}, sugar {@code =o=}: a second product over the word
         * ring's sum, linear in both lsts. Each word of one meets each word of the other position by position, and a pair
         * makes a word only where their lengths agree, a run of keeps ({@code {*}_}, {@code {2,5}_}) stretched to the
         * other's length ({@link #lay}). At a position the keep {@code _} hands the other letter on, two values meet
         * when they are equal, two uris with a wildcard between them where either tests the other, keeping the one the
         * other generalizes ({@link #letter}), and code or a type meets a value for which it returns something, keeping
         * the value, as the rec join's acting keys do. A letter that meets nothing is a hole, and no word runs through a hole, so a
         * pair that differs anywhere, in a letter or in its length, adds nothing, and a product of no word is the zero,
         * {@code [noobj]}. The words' coefficients multiply, and {@code [{*}_]}, every word at point one, is the one: it
         * meets every word as that word. Two instructions or types at one position, two runs of keeps neither of which
         * is the one, and a run stretched past the typer's bound for lsts are refused. The lhs's own point is left out
         * here: the instruction writes the product into the lhs, which keeps it, as plus does.
         */
        public static List<Obj> hmult(final Lst lhs, final Lst rhs) {
            final List<Term> right = terms(words(rhs.lstValue(), rhs.tid().p()));
            // a word of one length meets only the words of that length and the runs, so the exact words are read by it
            final Map<Long, List<Term>> exact = right.stream().filter(term -> term.length().isExact())
                    .collect(Collectors.groupingBy(term -> term.length().min()));
            final List<Term> runs = right.stream().filter(term -> !term.length().isExact()).toList();
            final List<Term> left = terms(words(lhs.lstValue(), cInt.ONE()));
            return collect(left.stream().flatMap(u -> {
                if (Thread.currentThread().isInterrupted())
                    throw MTronException.of("the Hadamard product of %s words and %s words was interrupted", left.size(),
                            right.size());
                final Stream<Term> partners = u.length().isExact()
                        ? Stream.concat(exact.getOrDefault(u.length().min(), List.of()).stream(), runs.stream())
                        : right.stream();
                return partners.flatMap(v -> hmult(u, v).map(word -> Map.entry(word, u.coefficient().mult(v.coefficient()))));
            }));
        }

        /**
         * A word of a lst as the Hadamard product reads it ({@link #hmult(Lst, Lst)}): its letters, those letters laid
         * ({@link #laid}), the positions they take ({@link #length}) and its coefficient
         */
        private record Term(List<Obj> letters, List<Obj> laid, cInt length, cInt coefficient) {
        }

        private static List<Term> terms(final Map<List<Obj>, cInt> words) {
            return words.entrySet().stream().map(word -> {
                final List<Obj> laid = laid(word.getKey());
                return new Term(word.getKey(), laid, length(laid), word.getValue());
            }).toList();
        }

        /**
         * Two words met position by position ({@link #hmult(Lst, Lst)}): the word their letters make, or none. The one,
         * {@code [{*}_]}, meets any word as that word. Otherwise a word with a run of keeps meets a word of any length its
         * run reaches, stretched as a span is, within the typer's bound for lsts in copies of the slots the two words
         * hold. Two runs of keeps meet at every length both reach, a product not taken yet.
         */
        private static Stream<List<Obj>> hmult(final Term u, final Term v) {
            if (isEveryWord(u.laid()))
                return Stream.of(v.letters());
            if (isEveryWord(v.laid()))
                return Stream.of(u.letters());
            if (!u.length().isExact() && !v.length().isExact())
                throw MTronException.of("the Hadamard product of two runs of keeps, %s and %s, is not taken yet",
                        lst(new ArrayList<>(u.letters())), lst(new ArrayList<>(v.letters())));
            final long positions = u.length().isExact() ? u.length().min() : v.length().min();
            final cInt at = cInt.of(positions);
            if (!at.within(u.length()) || !at.within(v.length()))
                return Stream.empty();
            Typer.Helper.unfolds(Typer.UNFOLD_LST,
                    Math.ceilDiv(positions, Math.max(1L, Math.max(u.laid().size(), v.laid().size()))));
            final int width = Math.toIntExact(positions);
            final List<Obj> a = lay(u.laid(), width);
            final List<Obj> b = lay(v.laid(), width);
            final List<Obj> word = new ArrayList<>(width);
            for (int i = 0; i < width; i++) {
                final Obj letter = letter(a.get(i), b.get(i));
                if (letter.isNoObj())
                    return Stream.empty();
                word.add(letter);
            }
            return Stream.of(word);
        }

        /**
         * Two letters met at one position ({@link #hmult(Lst, Lst)}, and the ends of two arrows,
         * {@link Rel.Helper#hmult(Rel, Obj)}): the keep hands the other on, a value meets a value it equals, and code or
         * a type meets a value for which it returns something, keeping the value, where a fail it returns comes back
         * (Marko, 2026-12-23). Two uris with a wildcard between them meet where either tests the other
         * ({@link fURI#bimatches}), keeping the more specific, the one the other generalizes ({@link fURI#generalizes};
         * Marko, 2026-12-24): {@code a} over {@code +}, {@code +} over {@code #}, and the left where neither generalizes
         * the other. Two without one meet where they are equal, as test reads no literal's query ({@code a?x=1} passes
         * {@code a?x=2}). Two instructions or types meet only where they are one; any other two are a product not taken
         * yet. noobj where they do not meet.
         */
        static Obj letter(final Obj left, final Obj right) {
            if (isKeep(left) && isKeep(right))
                return TypeHelper.span(left, null);
            if (isKeep(left))
                return right;
            if (isKeep(right))
                return left;
            final boolean leftActs = left.isCall() || left.isType();
            final boolean rightActs = right.isCall() || right.isType();
            if (leftActs && rightActs) {
                if (left.equals(right))
                    return left;
                throw MTronException.of(
                        "the Hadamard product of two instructions or types at one position, %s and %s, is not taken yet",
                        left, right);
            }
            if (leftActs)
                return kept(left, right);
            if (rightActs)
                return kept(right, left);
            if (left.isUri() && right.isUri() && (left.uriValue().hasPattern() || right.uriValue().hasPattern()))
                return !left.uriValue().bimatches(right.uriValue()) ? noobj() : left.uriValue().generalizes(right.uriValue()) ? right : left;
            return left.equals(right) ? left : noobj();
        }

        /**
         * The value code or a type keeps: itself where the code returns something for it; a fail it returns is thrown.
         */
        private static Obj kept(final Obj acting, final Obj value) {
            final List<Obj> answers = acting.apply(value).stream().toList();
            answers.stream().filter(Obj::isFail).findFirst().ifPresent(fail -> {
                throw fail.<Fail>as().asException();
            });
            return answers.stream().allMatch(Obj::isNothing) ? noobj() : value;
        }

        /**
         * The positions a word takes, from the least to the most: one a letter, and a keep its span's, open for an open
         * run ({@link #lay})
         */
        private static cInt length(final List<Obj> word) {
            final long least = word.stream().mapToLong(Helper::least).reduce(0L, (a, b) -> saturatedAdd(a, b));
            final long most = word.stream().mapToLong(Helper::most).reduce(0L, (a, b) -> saturatedAdd(a, b));
            return cInt.of(least, Long.MAX_VALUE == most ? null : most);
        }

        /**
         * The positions a slot takes at most: one, or the most of a keep slot's span, unbounded for an open run.
         */
        private static long most(final Obj slot) {
            final cInt span = slot.tid().s();
            if (!isKeep(slot) || span.isExact())
                return least(slot);
            return null == span.max() ? Long.MAX_VALUE : Math.max(0L, span.max());
        }

        /**
         * The word of one open run of keeps from none, {@code [{*}_]}: every word at point one, the Hadamard product's one
         */
        private static boolean isEveryWord(final List<Obj> word) {
            return 1 == word.size() && isKeep(word.getFirst()) && word.getFirst().tid().s().isMaybeSome();
        }

        /**
         * THE WORDS A LST IS (Definition 11), each its letters at point one with its coefficient, the product of the
         * points along it and the lst's own: {@code [{2}a,b]} is the word {@code a b} twice, as a lst is multilinear in
         * its letters (Claim 24). A brace is a sum at one moment whose members are letters, or lsts, which are sub-words
         * that splice (Marko, 2026-11-25): {@code [x,{[a,b],c}]} is {@code x a b + x c}, as {@code <x/{a/b,c}>} is. A
         * brace of equal sub-words is bulked into one lst with a point ({@link #isSubWord}), spliced with that point coefficient:
         * {@code [x,{[a,b],[a,b]}]} is {@code 2 x a b}. A hole, noobj, is the zero letter, so no word runs through it.
         * A brace multiplies the words, and a span's copies share one sub-word, so a lst can stand for more words than it
         * holds: the words are measured before any is built ({@link #measure}) and bounded by the typer's unfold for lsts,
         * as a rec's power is by the copies of its own traversals it holds (Typer.UNFOLD_REC), in copies of the lst's own
         * letters it holds, laid out as the sum lays them ({@link #held}): a brace of many members is as many words,
         * linear in the lst, while k braces of two are 2^k words of k letters, held in 2k, and five nested spans of 100
         * over a sub-word, [{-1}[{-1}[{-1}[{-1}[x,y]{100}]{100}]{100}]{100}]{100}, one word of 2·10^10 letters, held in 596.
         * A lst with a hole is no word at all, so none is built, however many its braces before the hole would make.
         */
        public static Map<List<Obj>, cInt> words(final List<Obj> slots, final cInt coefficient) {
            final Map<Obj, long[]> measured = new IdentityHashMap<>();
            if (0L == Typer.Helper.unfolds(Typer.UNFOLD_LST, unfolded(slots, measured)))
                return new LinkedHashMap<>();
            final Map<List<Obj>, cInt> words = new LinkedHashMap<>();
            expand(slots, coefficient, measured).forEach(word -> words.merge(word.getKey(), word.getValue(), cInt::plus));
            return words;
        }

        /**
         * the copies of the lst's own letters it holds ({@link #held}) that its words come to ({@link #measure}), the
         * typer's unfold for lsts reading them ({@link #words}, a range's sum in {@link #power}): none for a lst that is
         * no word, and one at least for a lst that is
         */
        private static long unfolded(final List<Obj> slots, final Map<Obj, long[]> measured) {
            final long[] measure = measure(slots, measured);
            return 0L == measure[0] ? 0L : Math.ceilDiv(Math.max(measure[0], measure[1]), Math.max(1L, held(slots, new IdentityHashMap<>())));
        }

        /**
         * the words a lst's slots are, measured before any is built ({@link #words}): how many, and how many letters they
         * hold together. A slot of m moments makes w words of l letters m w words of m l letters and w times the moments'
         * letters, and a hole, a slot of no moment, makes no word, while a lst letter is one letter, as the sum lays it
         * out. Each brace and each sub-word is measured once, however many slots hold it ({@code measured}, by identity),
         * as a span's copies share them, so the measure reads each slot once and the members of each brace and the slots
         * of each sub-word once, as building the lst wrote them. Counted in saturating longs, as the word count can pass
         * any long: a product with a zero factor is zero, whatever the other, and one past a long's range is the long's
         * largest, past the bound, so no measure is undefined, and a hole is no word in whatever order it meets an
         * unbounded count
         */
        private static long[] measure(final List<Obj> slots, final Map<Obj, long[]> measured) {
            final Function<Obj, long[]> moments = slot -> slot.stream()
                    .map(member -> isSubWord(slot, member) ? measured.computeIfAbsent(member, sub -> measure(sub.lstValue(), measured)) : new long[]{1L, 1L})
                    .reduce(new long[]{0L, 0L}, (a, b) -> new long[]{saturatedAdd(a[0], b[0]), saturatedAdd(a[1], b[1])});
            return slots.stream()
                    .map(slot -> slot.isObjs() ? measured.computeIfAbsent(slot, moments) : moments.apply(slot))
                    .reduce(new long[]{1L, 0L}, (at, slot) -> new long[]{saturatedMultiply(at[0], slot[0]),
                            saturatedAdd(saturatedMultiply(at[1], slot[0]), saturatedMultiply(at[0], slot[1]))});
        }

        /**
         * the lst's own letters it holds ({@link #words}), laid out as the sum lays them: each letter one, a lst letter
         * among them, and each sub-word its own letters the first time and one, a reference, at every later place that
         * holds it, so a span's copies of a sub-word hold its letters once. A brace held before holds its members as
         * references, as many as it has, so its members are read once however many slots hold it ({@code seen}, by
         * identity, what a later place holds)
         */
        private static long held(final List<Obj> slots, final Map<Obj, Long> seen) {
            return slots.stream().map(slot -> {
                if (seen.containsKey(slot))
                    return seen.get(slot);
                final long first = slot.stream()
                        .map(member -> isSubWord(slot, member) && null == seen.putIfAbsent(member, 1L) ? Math.max(1L, held(member.lstValue(), seen)) : 1L)
                        .reduce(0L, (a, b) -> saturatedAdd(a, b));
                if (slot.isObjs())
                    seen.put(slot, slot.stream().count());
                return first;
            }).reduce(0L, (a, b) -> saturatedAdd(a, b));
        }

        /**
         * the words of a lst's slots as they are built ({@link #words}), each its own letters at point one with its
         * coefficient, like words merged after: a slot of one moment extends every word in place, so a lst without braces
         * is one word built once, linear in its length, and a slot of many moments copies each word once per moment. A
         * sub-word that is no word ({@link #measure}) is never built
         */
        private static List<Map.Entry<List<Obj>, cInt>> expand(final List<Obj> slots, final cInt coefficient, final Map<Obj, long[]> measured) {
            final List<Map.Entry<List<Obj>, cInt>> words = new ArrayList<>(List.of(Map.<List<Obj>, cInt>entry(new ArrayList<>(), coefficient)));
            for (final Obj slot : slots) {
                if (Thread.currentThread().isInterrupted())
                    throw MTronException.of("the words of %s slots were interrupted as they were built", slots.size());
                final List<Map.Entry<List<Obj>, cInt>> moments = slot.stream().flatMap(member -> !isSubWord(slot, member)
                        ? Stream.of(Map.<List<Obj>, cInt>entry(List.of(member.p(cInt.ONE())), member.tid().p()))
                        : 0L == measured.computeIfAbsent(member, sub -> measure(sub.lstValue(), measured))[0] ? Stream.empty()
                        : expand(member.lstValue(), member.tid().p(), measured).stream()).toList();
                final List<Map.Entry<List<Obj>, cInt>> longer = words.stream().flatMap(word -> moments.stream().map(moment -> {
                    final List<Obj> letters = 1 == moments.size() ? word.getKey() : new ArrayList<>(word.getKey());
                    letters.addAll(moment.getKey());
                    return Map.entry(letters, word.getValue().mult(moment.getValue()));
                })).toList();
                words.clear();
                words.addAll(longer);
            }
            return words;
        }

        /**
         * A LST THAT HOLDS NO WORD IS THE ZERO ({@link Lst#zero()}): a hole, noobj, where every word must pass, as
         * {@code [noobj]}, {@code [noobj,noobj]} and {@code [1,noobj]} are ({@link #measure}), so a product with it
         * ({@link Lst#mult}) and a power of it past one copy ({@link #copies}) answer {@code [noobj]}, as the sum does
         */
        private static boolean isZero(final List<Obj> slots) {
            return 0L == measure(slots, new IdentityHashMap<>())[0];
        }

        /**
         * A LST WITH A POINT IS A BRACE: a brace of equal sub-words is bulked into one lst with a point,
         * {@code {[a,b],[a,b]}} being {@code {2}[a,b]}, so a lst slot whose point is not one is a sub-word with that point coefficient,
         * as a lst member of a brace is, while a lst slot at point one is a letter: {@code [[a,b]]} is the word of one
         * letter, the lst {@code [a,b]}. A brace of one sub-word at point one is that letter ({@code [x,{[a,b]},y]} is
         * {@code [x,[a,b],y]}). The words ({@link #words}), the converse, the fold and a scaled word read a slot so
         */
        private static boolean isSubWord(final Obj slot, final Obj member) {
            return member.isLst() && (slot.isObjs() || !member.tid().p().isOne());
        }

        /**
         * THE COMPONENT A WORD'S LETTER WRITES ({@link #asUri}): a uri letter is itself, a hole is the zero the word
         * dies through, an lst letter is the WORD it is — the components of its own letters written alike,
         * {@code [a,[b,c],d]} denoting {@code a/b/c/d}, for the lst is concatenative where a brace is additive; a str
         * an int a real or a bool is the uri its text reads, as {@code as?uri<=str} writes it ({@code 233} reads
         * {@code <233>}, {@code 'http://'} reads {@code <http://>}); the rest holds no path text
         */
        private static fURI component(final Obj letter) {
            if (letter.isUri() || letter.isNoObj())
                return letter.uriValue();
            if (letter.isLst())
                return asUri(letter.asLst()).uriValue();
            if (letter.isFail() || letter.isCaughtFail())
                throw letter.asFail().asException();
            if (letter.isStr() || letter.isInt() || letter.isReal() || letter.isBool())
                return Singleton.f(Uri.objToString(letter));
            throw MTronException.of("the letter %s writes no uri component", letter.toCleanString());
        }

        /**
         * THE URI A LST WRITES (Marko, 2026-11-28 and 11-29), the word ring's embedding in the uri ring and the
         * inverse of {@link Uri.Helper#asLst}: the uri sum of the lst's words, each word the product of the components
         * its letters write ({@link #component}, joined by {@link fURI#mult}), so a place letter ({@code </>},
         * {@code <//0>}, {@code <ws://h:1>}) roots the path, a hop letter switches machines, a mono letter holds its
         * text as a segment, an lst letter is the word it is, and a last letter that is empty but for a query is
         * a branch's trailing marker: {@code [a,b,c]} writes {@code a/b/c}, {@code [a,{b,d},c]} writes
         * {@code a/{b,d}/c}, {@code [a,[b,c],d]} writes {@code a/b/c/d} and
         * {@code [<//0>,<//1>,data,g]} writes {@code //0//1/data/g}. A word's coefficient is its point (the lst's own
         * point is the processor's to carry, as any lhs's is), and a lst with no live word writes the hole, the zero.
         */
        public static Uri asUri(final Lst lst) {
            final List<fURI> terms = words(lst.lstValue(), cInt.ONE()).entrySet().stream()
                    .filter(word -> !word.getValue().isZero())
                    .map(word -> {
                        final List<Obj> letters = word.getKey();
                        final fURI last = letters.isEmpty() || !letters.getLast().isUri() ? null : letters.getLast().uriValue();
                        final boolean marker = letters.size() > 1 && null != last && last.path().isEmpty()
                                && null == last.host() && null == last.scheme();
                        final fURI written = (marker ? letters.subList(0, letters.size() - 1) : letters).stream()
                                .map(Lst.Helper::component).reduce(fURI::mult).orElse(Singleton.f(""));
                        return (marker ? written.asBranch().addQ(last.qMap()) : written).p(word.getValue());
                    }).toList();
            return terms.isEmpty() ? Uri.ZERO : uri(fURI.Helper.sum(terms.stream()));
        }

        /**
         * A word times a coefficient, written where a lst keeps its point coefficient: on its first letter, as a lst is multilinear in
         * its letters (Claim 24), so {@code [a,b]} twice is {@code [{2}a,b]}, and a brace there scales each member. A lst
         * with a point is a sub-word ({@link #isSubWord}), so the point coefficient never is received at a lst letter: a lst letter is wrapped
         * as the sub-word that holds it ({@code [[x,y],z]} twice is {@code [{2}[[x,y]],z]}), a sub-word's point takes the
         * point coefficient, and one back at point one is spliced into its letters ({@code [{-1}[a,b],c].neg()} is {@code [a,b,c]}).
         * The unity has no letter, so it carries its point coefficient as the sub-word it is, as {@code <> + <>} is {@code <{2}>}:
         * {@code [,] + [,]} is {@code [{2}[,]]}.
         */
        private static List<Obj> scaled(final List<Obj> slots, final cInt coefficient) {
            if (coefficient.isOne())
                return slots;
            if (slots.isEmpty())
                return List.of(lst().p(coefficient));
            final Obj first = slots.getFirst();
            final List<Obj> scaled = new ArrayList<>(slots.subList(1, slots.size()));
            if (isSubWord(first, first) && first.tid().p().mult(coefficient).isOne())
                scaled.addAll(0, first.lstValue());
            else
                scaled.addFirst(first.isLst() && !isSubWord(first, first)
                        ? lst(first).p(coefficient)
                        : objs(first.stream().map(member -> member.p(member.tid().p().mult(coefficient)))));
            return scaled;
        }

        /**
         * A LST'S SPAN IS ITS POWER in the word ring (Marko, 2026-11-24 and 11-25; Definition 11), as a uri's is:
         * realized as a literal is parsed ({@code [1,2]{2}} is {@code [1,2,1,2]}), and by {@code pow(n)} at run time. A
         * power is n copies of the lst concatenated, the unity {@code [,]} at zero, and a negative span the converse's
         * power, so {@code [1,2,3]{-1}} is {@code [3,2,1]} ({@link #converse}). A span range is the sum of its powers,
         * {@code [a]{1,2}} being {@code [a,{[,],a}]}, a + a a. A power copies the lst's letters with their points, and
         * keeps the lst's own point once, outside it. Every power of a lst that holds no word is the zero but the unity, so
         * only the lst itself is read for one, and every power of a lst that holds a word holds one, so an open side never
         * ends and is refused at the bound. A range is bounded before any of its powers is built, by the typer's unfold
         * for lsts: its farthest power, then the copies all of them hold, both sides of zero together. Its sum is bounded
         * before any of its words is built, as a rec's range is by the traversals its powers hold together
         * (Rec.Helper.power): each power's words come to copies of the letters that power holds ({@link #words}), and the
         * powers' copies together are bounded, so {@code [{a,b}]{1,7}}, 254 words, 127 copies of [{a,b}]'s two, is
         * refused, while each of its powers alone sums.
         */
        public static Lst power(final Lst lst, final cInt span) {
            return lst.jvm(power(lst.lstValue(), span));
        }

        public static List<Obj> power(final List<Obj> slots, final cInt span) {
            if (span.isExact() && null != span.min())
                return copies(slots, span.min());
            if (words(slots, cInt.ONE()).values().stream().allMatch(cInt::isZero))
                return span.isZeroable() ? List.of() : List.of(noobj());
            final List<List<Obj>> powers = Typer.Helper.unfolds(Typer.UNFOLD_LST, span).mapToObj(k -> copies(slots, k)).toList();
            powers.stream().map(power -> unfolded(power, new IdentityHashMap<>()))
                    .reduce(0L, (together, more) -> Typer.Helper.unfolds(Typer.UNFOLD_LST, saturatedAdd(together, more)));
            return collect(powers.stream().flatMap(power -> words(power, cInt.ONE()).entrySet().stream()));
        }

        /**
         * the lst's exact power n ({@link #power}): n copies of it, of its converse for a negative n, a span bounded by its
         * own |n| copies, as the typer's unfold for lsts reads it, and one of at most a copy reading no bound at all
         */
        private static List<Obj> copies(final List<Obj> slots, final long n) {
            if (Long.MIN_VALUE == n)
                throw MTronException.of("%s has no power at %s: the span has no positive counterpart", slots, n);
            if (Math.abs(n) > 1L && isZero(slots))
                return List.of(noobj());
            Typer.Helper.unfolds(Typer.UNFOLD_LST, n);
            final List<Obj> word = n < 0L ? converse(slots, new IdentityHashMap<>()) : slots;
            final List<Obj> result = new ArrayList<>();
            for (long i = 0L; i < Math.abs(n); i++)
                result.addAll(word);
            return result;
        }

        /**
         * THE FOLD, {@code >|} (Claim 22 of ring-theoretic-distributed-structures.md): a lst run as a program, each slot a
         * step applied to what the steps before it answered, a value the constant that answers it and an instruction
         * itself. A brace is a branch, each member stepping from what reached it, and a sub-word ({@link #isSubWord}) is
         * folded as the program it is and counted by its point, so the fold of a sum is the sum of the folds:
         * {@code [1,{[plus(2),plus(3)],[mult(2),plus(5)]}]>|} is {@code {6,7}}, as
         * {@code {[1,plus(2),plus(3)],[1,mult(2),plus(5)]}>|} is. A branch answers a stream, and an instruction runs over
         * what reached it as its code runs over a stream, a map on each obj and a reducer on them all:
         * {@code [1,{plus(1),plus(2)},sum()]>|} is {@code 5}, as {@code {2,3}.sum()} is. Nothing is still one input, so a
         * constant answers it. A record of traversals ({@code Rec.Helper.holdsWalks}) that meets a record of traversals is their
         * join, a record's product, so a lst of them folds to their product (Claim 28): {@code [[a=>b],[b=>e]]>|} is
         * {@code [a=>[b=>e]]}, and {@code [[a=>b],[c=>d]]>|} the zero, the empty rec. The join runs no code a record holds
         * as a value ({@code [[x=>a],[a=>plus(1)]]>|} is {@code [x=>[a=>plus(1)]]}), while a key that acts, code or a type,
         * runs as a WHERE on the ends it meets, as in the product. A live rec holds no traversals, so it applies as itself,
         * running whatever its apply runs: a space, a network among them, passes a value on and runs the code it meets
         * ({@code Space.Helper.resolveApply}), and a parser parses a str. The zero drops from a stream that holds anything else, and a stream of zeros is the zero,
         * as in a sum: {@code [[x=>a],{[a=>b],[a=>c]},[b=>e]]>|} is {@code [x=>[a=>[b=>e]]]}, and
         * {@code [[x=>a],{[b=>c],[d=>e]}]>|} is {@code [=>]}.
         */
        public static Obj fold(final Lst word, final Obj lhs) {
            final Predicate<Obj> zero = obj -> Rec.Helper.holdsTraversals(obj) && obj.asRec().isEmpty();
            return word.values().reduce(lhs, (at, slot) -> {
                final Obj answered = objs(slot.stream().flatMap(member -> isSubWord(slot, member)
                        ? fold(member.p(cInt.ONE()).asLst(), at).stream().map(folded -> folded.c(c -> c.mult(member.tid().p())))
                        : member.isCall() && !at.isNoObj()
                        ? Code.wrapStart(at, MCode.code(member.p(cInt.ONE()).asCall().insts())).apply(noobj())
                        .stream().map(out -> out.c(c -> c.mult(member.tid().p())))
                        : (at.isNoObj() ? Stream.of(at) : at.stream()).map(obj -> Rec.Helper.holdsTraversals(member) && Rec.Helper.holdsTraversals(obj)
                        ? obj.asRec().mult(member.asRec()) : member.apply(obj))));
                return answered.stream().noneMatch(zero) ? answered
                        : answered.stream().allMatch(zero) ? rec() : objs(answered.stream().filter(zero.negate()));
            });
        }

        /**
         * THE CONVERSE OF A LST, its span -1 (Claim 21): its letters in the reverse order, each held as it is, since a
         * letter's own converse is never needed, and the sub-words in a brace reversed with it, since a brace splices
         * them: {@code [x,{[a,b],c}]{-1}} is {@code [{[b,a],c},x]}, as is a lst slot with a point, a brace of equal
         * sub-words ({@link #isSubWord}). Points stay with their letters. A brace or a sub-word is reversed once however
         * many slots hold it ({@code reversed}, by identity), so the converse writes the slots the lst holds, sharing the
         * braces and sub-words it shares, and never the letters a span's copies stand for. The converse is an
         * involution and reverses a product, (u v)^-1 = v^-1 u^-1, but it is no inverse: {@code [a,b]} times its converse
         * is {@code [a,b,b,a]}.
         */
        private static List<Obj> converse(final List<Obj> slots, final Map<Obj, Obj> reversed) {
            final Function<Obj, Obj> word = sub -> reversed.computeIfAbsent(sub, lst -> lst.<Lst>jvm(converse(lst.lstValue(), reversed)));
            return slots.reversed().stream()
                    .map(slot -> slot.isObjs() ? reversed.computeIfAbsent(slot, brace -> objs(brace.stream().map(member -> isSubWord(brace, member) ? word.apply(member) : member)))
                            : isSubWord(slot, slot) ? word.apply(slot) : slot)
                    .collect(Collectors.toCollection(ArrayList::new));
        }

        /**
         * A LST TESTS A LST INDEX BY INDEX (Marko, 2026-11-17), traversed as a bracket is (Marko, 2026-11-18). An index is
         * an address that is not the obj, so a point is a point coefficient AT an index and a span a run OF indices: {@code [{2}3]} is
         * two 3s at index 0, a lst of one index, and {@code [3{2}]} a 3 at each of indices 0 and 1, a lst of two. A
         * type's and an instruction's exact span lay the same way ({@link #laid}): {@code [{2}int::T]} is
         * {@code [int::T,int::T]}. A ranged span cannot lay, so it is a run, and the patterns are the entries of the run
         * traversal ({@link Type.Helper#runs}): {@code [str::T,{?}int::T]} reads as {@code lst[str,int{?}]} does. Each index
         * holds what its pattern expects ({@link Type.Helper#holds}): its point coefficient is within the pattern's and every copy
         * it holds is one of the pattern's: {@code [{2}3]} is an {@code [int{2}::T]}, {@code [3{2}]} is not, and
         * {@code [{2}3,5]} is no {@code [int::T,int::T,int::T]}. Past the last pattern the lhs is open, even inside a
         * value's run ({@code [3{2}]} is an {@code [int::T]}), and a pattern past the last lhs index is one the lhs
         * leaves empty, so it passes only if its point coefficient admits zero. A lst TYPE's bracket reads its types as values
         * ({@link Type.Helper#testTensor}).
         */
        public static boolean testIndices(final Lst lhs, final Lst rhs) {
            final Function<Lst, List<Obj>> resolved = lst ->
                    laid(lst.lstValue().stream().map(entry -> (Obj) entry.autoResolve(lhs)).toList());
            return !Type.Helper.runs(resolved.apply(lhs), resolved.apply(rhs)).isEmpty();
        }

        public static <OBJ extends Obj> OBJ atToggle(final Lst alst, final Obj key, final boolean doAuto) {
            final cInt cKey = key.c();
            if (key.isInt())
                return (OBJ) autoToggle(alst, key.intValue() < 0 ?
                        ((alst.jvm().size() + 1 > (-1 * key.intValue())) ? alst.jvm().get((int) (alst.jvm().size() + key.asInt().intValue())) : noobj()) :
                        ((alst.jvm().size() > key.intValue()) ? alst.jvm().get(key.asInt().intValue().intValue()) : noobj()), doAuto)
                        .c(c -> c.mult(cKey));
            else if (key.isType()) {
                return (OBJ) objs(doAuto ? alst.elements().filter(e -> !key.apply(e).isNoObj()) : alst.lstValue().stream().filter(e -> !key.apply(e).isNoObj()));
            } else if (key.isUri()) {
                // LOG.info("key: %s", key);
                // if (key.uriValue().isEmpty())
                //            return this.c(c -> c.mult(cKey)).as();

                // a lst's keys are its indices, so an address with a location names none of them: //1 is a host, never
                // the index 1 (Marko, 2026-12-22), and [x,y]>>//1/1 is noobj
                if (key.uriValue().segmentLength() == 0 || key.uriValue().hasLocation())
                    return (OBJ) noobj();
                // A TRAILING '/' NAMES THE RELATION OF THE WHOLE READ (Marko, 2026-11-25), keyed by the whole address as a
                // rec's read is, so the read that runs through a slot is one rel: [[a=>[b=>1]]]>>(0/a/b/) is 0/a/b=>1, not
                // the a/b=>1 the rec below would key. A pattern's read keys each match as it always has
                if (key.uriValue().isBranch() && key.uriValue().segmentLength() > 1 && !key.uriValue().hasPattern()) {
                    final Uri address = uri(key.uriValue().asNode());
                    final Obj read = atToggle(alst, address, doAuto);
                    return (OBJ) (read.isNoObj() ? noobj() : rel(address, read).c(c -> c.mult(cKey)));
                }
                final String step = key.uriValue().segments().getFirst();
                final boolean isBranch = key.uriValue().isBranch();
                // a trailing '/' asks for rels at the LAST step only: an earlier step hands its elements on, and the
                // traversal below carries the branch to the step it belongs to (+/+/ is each inner lst's entries)
                final boolean rels = isBranch && key.uriValue().segmentLength() == 1;
                Stream<Obj> result;
                // LOG.info("step: %s", step);
                if (step.equals(Singleton.WILD_ONE.toString()) || step.equals(ALL.toString())) {
                    result = rels ? (Stream) alst.indexedStream() : doAuto ? alst.elements() :
                            alst.jvm().stream().map(e -> null == e ? noobj() : e.c(c -> c.mult(alst.c())));
                } else {
                    if (!CommonUtil.isInt(step))
                        return (OBJ) noobj();
                    //throw MTronException.of("path segment is not an int: %s", step);
                    final long position = Long.parseLong(step);
                    final long index = position < 0 ? alst.count() + position : position;
                    if (index < 0 || index >= alst.count()) return (OBJ) noobj();
                    final Obj member = autoToggle(alst, alst.jvm().get((int) index), doAuto);
                    result = Stream.of(rels ? rel(uri(step), member) : member);
                }
                if (key.uriValue().segmentLength() == 1) {
                    return (OBJ) objs(result.filter(x -> !x.isNoObj()).map(x -> x.c(c -> c.mult(cKey))));
                } else {
                    // Multi-segment path: recurse into the matched element keeping the
                    // doAuto toggle — atDirect must stay raw to the very end (only the
                    // final stored value is resolved/unresolved by the toggle).
                    final fURI next = key.uriValue().pretract(1);
                    final Uri nextKey = uri(isBranch ? next.asBranch() : next);
                    return (OBJ) objs(result.filter(Obj::isPolyStruct).map(x -> (Poly<?, ?>) x.c(c -> c.mult(cKey)))
                            .map(r -> Poly.Helper.readBelow(doAuto ? alst : null, r,
                                    child -> doAuto ? child.at(nextKey) : child.atDirect(nextKey))));
                }
            } else {
                throw MTronException.of("unknown key for lst: %s", key);
            }
        }

        /**
         * a step into an anchored lst is anchored at its slot's address
         * ({@link Space.Helper#anchorRead(Obj, Obj, Obj)}): {@code @x>>0} is {@code @x/0}
         */
        public static Obj rshiftLst(final Lst lhs, final Obj arg) {
            if (!arg.isNoObj())
                return objs(arg.stream().map(k -> Space.Helper.anchorRead(lhs.at(k), lhs, k)));
            // an unanchored lst's slots need no index, so the traversal of a literal builds none
            if (null == lhs.vid())
                return objs(lhs.valueElements());
            final AtomicInteger slot = new AtomicInteger(0);
            return objs(lhs.<Obj>valueElements().map(element -> Space.Helper.anchorRead(element, lhs, jnt(slot.getAndIncrement()))));
        }

        /**
         * Universal Structural Projection for Lists.
         */
        public static List<Obj> project(final Lst lhs, final Obj rulesObj, boolean verify) {
            if (rulesObj == null || rulesObj.isNoObj()) {
                return lhs.elements().toList();
            }
            Rec rulesRec;
            try {
                rulesRec = rulesObj.asRec();
            } catch (Exception e) {
                if (verify) throw ProjectionFailureException.instance();
                return lhs.elements().toList();
            }
            List<Obj> resultElements = new ArrayList<>();
            // We'll use this to track which indices were actually transformed
            // so we can handle identity pass-through for non-matched elements in select mode.
            Set<Integer> matchedIndices = new HashSet<>();

            // Iterate through the la-palette rules (the "Contract")
            for (Map.Entry<Obj, Obj> entry : rulesRec.recValue().entrySet()) {
                Obj predicate = entry.getKey();
                Obj constraintOrTransform = entry.getValue();

                // Find all indices in the target list that match this predicate
                List<Integer> matchingIndices = new ArrayList<>();
                int idx = 0;
                for (Obj element : lhs.elements().toList()) {
                    if (jnt(idx).test(predicate)) {
                        matchingIndices.add(idx);
                    }
                    idx++;
                }
                if (verify) {
                    /* --- VERIFY MODE: Structural Validation --- */
                    // 1. MANDATORY EXISTENCE: The la-palette requires this predicate to match something.
                    if (matchingIndices.isEmpty()) {
                        throw ProjectionFailureException.instance();
                    }
                    // 2. CONSTRAINT SATISFACTION: Every matched element must satisfy the rule.
                    for (Integer index : matchingIndices) {
                        Obj val = lhs.elements().toList().get(index);
                        if (!val.test(constraintOrTransform)) {
                            throw ProjectionFailureException.instance();
                        }
                    }
                } else {
                    /* --- TRANSFORM MODE:L surgical mutation --- */
                    for (Integer index : matchingIndices) {
                        Obj val = lhs.elements().toList().get(index);
                        if (constraintOrTransform.isNone()) {
                            // Marked for removal - we don't add it to the result list
                        } else {
                            Obj resVal = constraintOrTransform.apply(val);
                            if (resVal == null || resVal.isNothing()) {
                                if (!constraintOrTransform.isNone())
                                    throw ProjectionFailureException.instance();
                            } else {
                                // We'll handle the final ordering in the reassembly phase
                                resultElements.add(resVal); // Note: Simple add is for logic; see below for order
                            }
                        }
                        matchedIndices.add(index);
                    }
                }
            }

            if (!verify) {
                // REASSEMBLY: Preserve original elements that weren't matched by any la-palette rule
                List<Obj> finalElements = new ArrayList<>();
                int idx = 0;
                for (Obj element : lhs.elements().toList()) {
                    if (matchedIndices.contains(idx)) {
                        // Find the transformation for this specific index
                        for (Map.Entry<Obj, Obj> entry : rulesRec.recValue().entrySet()) {
                            if (jnt(idx).test(entry.getKey())) {
                                Obj transformation = entry.getValue();
                                if (!transformation.isNone()) {
                                    finalElements.add(transformation.apply(element));
                                }
                                break;
                            }
                        }
                    } else {
                        // Identity pass-through for non-matched elements
                        finalElements.add(element);
                    }
                    idx++;
                }
                return finalElements;
            }
            return resultElements;
        }

        /**
         * A SLOT IS A VARIABLE WHEN IT IS WRITTEN AS ONE: {@code A} — or {@code A{2}} — is a generic, which is
         * exactly what {@link fURI#isGeneric()} recognizes (all-caps segments), while {@code int} and {@code /m/int}
         * are concrete types. {@code A}..{@code G} are the constants on {@link InstSet}; reading them by written form
         * means a type reached through a scheme or a query is never mistaken for a variable.
         */
        public static boolean hasGenericSlot(final List<String> poly) {
            for (final String slot : poly)
                if (isVariable(slot))
                    return true;
            return false;
        }

        /**
         * An index written as a variable: {@code A}, {@code A{2}}, or {@code {*}A{*}} — a bracket writes an index
         * {@code {point}value{span}}, so its name is read past a leading point. A cheap written form guard comes first:
         * only an all-caps NAME can be a variable, so the text is read before the furi parser is asked about it (a
         * {@code ,} or a {@code +} index is not a name at all).
         */
        private static boolean isVariable(final String index) {
            String text = null == index ? "" : index.trim();
            if (text.startsWith("{"))
                text = text.indexOf('}') < 0 ? "" : text.substring(text.indexOf('}') + 1);
            return !text.isEmpty() && Character.isUpperCase(text.charAt(0)) && Singleton.f(text).isGeneric();
        }

        /**
         * THE BINDINGS A LST BRACKET'S VARIABLES TAKE FROM THE LST IT MEETS: the bracket's own test, binding
         * ({@link Type.Helper#testTensor(List, List, Map)}), so a lst binds a bracket exactly when it is one (one
         * algorithm). The lst's indices are a value's entries laid ({@link Helper#laid}) or a lst type's own bracket
         * ({@link Type#lstIndices}). {@code lst[A{2},str]} over {@code [1,2,'hello']} binds A to int,
         * {@code lst[A{*},B{?}]} over {@code [1,1,'hello']} binds A to int and B to str, and over {@code [1,1]} A to
         * int alone; {@code lst[{*}A{*}]} over order's {@code lst[{*}int{*}]} binds A to int.
         *
         * @return the bindings, empty when the bracket names no variable or the lhs holds no lst indices to read; null
         * when the lst is not the bracket ({@code lst[A{2},str]} over {@code [1,'hello']})
         */
        public static Map<fURI, fURI> bindings(final Obj lhs, final fURI bracket) {
            if (null == bracket || !bracket.hasPoly() || !hasGenericSlot(bracket.poly()) || !isLst(bracket))
                return Map.of();
            final List<? extends Obj> indices = lhs.isType()
                    ? (isLst(lhs.tid()) && lhs.tid().hasPoly() ? lhs.asType().lstIndices() : List.of())
                    : lhs.isLst() ? laid(lhs.asLst().lstValue()) : List.of();
            if (indices.isEmpty())
                return Map.of();
            final Map<fURI, fURI> bindings = new LinkedHashMap<>();
            return Type.Helper.testTensor(indices, T(bracket).lstIndices(), bindings) ? bindings : null;
        }

        /**
         * A BRACKET WITH ITS VARIABLES BOUND: each index naming a bound variable names its binding, with the index's
         * own point and span as written ({@code lst[{*}A{*}]} with A bound to int is {@code lst[{*}int{*}]}); the id
         * itself when no index is bound.
         */
        public static fURI bound(final fURI tid, final Map<fURI, fURI> bindings) {
            if (null == tid || !tid.hasPoly() || null == bindings || bindings.isEmpty())
                return tid;
            boolean changed = false;
            final List<String> indices = new ArrayList<>(tid.poly().size());
            for (final String index : tid.poly()) {
                final fURI declared = isVariable(index) ? Singleton.f(index.trim()) : null;
                final fURI binding = null == declared ? null : bindings.get(declared.basePath());
                if (null == binding) {
                    indices.add(index);
                    continue;
                }
                indices.add(binding.basePath().s(declared.s()).p(declared.p()).toString());
                changed = true;
            }
            return changed ? tid.poly(indices) : tid;
        }

        private static boolean isLst(final fURI tid) {
            return LST_TID.basePath().equals(tid.polyLess().basePath());
        }

        /**
         * BIND a list poly's generics against the slots of {@code value} — {@code lst[A,B]::[1,'x']} is
         * {@code lst[int,str]::[1,'x']}. The poly IS the value's structure, position by position (see
         * {@code fURI.Helper.validatePoly}), so slot {@code i} of the poly is determined by slot {@code i} of the
         * value: a generic binds to that value's {@code tid()}, a variable occurring in several positions must bind to
         * the SAME type (unified here), and a concrete slot must already accept its value (today's behavior).
         * <p>
         * NO GENERAL INFERENCE: only the declared poly's OWN variables bind, from the positions that determine them.
         * Nothing is inferred from the value into the surrounding code, and {@code rec} polys are deliberately not
         * bound (traits are nominal — a generic trait is either in scope or an error, a separate decision).
         *
         * @param value the lst being typed
         * @param tid   the type id it was declared with
         * @return the bound type id; {@code tid} itself when there is nothing to bind (no poly, or no generic slot);
         * or {@code null} when the value contradicts the poly (arity, or one variable bound to two types) — the
         * caller then fails it through the ordinary "does not match the poly" verdict
         */
        public static fURI boundTID(final Lst value, final fURI tid) {
            if (null == tid || !tid.hasPoly() || !hasGenericSlot(tid.poly()))
                return tid;
            // the one traversal a bracket is tested through: a lst[A,B]::[1] leaves an index no value fills (arity), and a
            // concrete index its value does not hold fails the unfold, so both answer null, as a contradiction does
            final Map<fURI, fURI> bindings = bindings(value, tid);
            return null == bindings ? null : bound(tid, bindings);
        }

        /**
         * {@link #boundTID} for a construction site that must still SET a type: the bound id when the value binds,
         * otherwise the id as declared — so a contradiction is reported by the type check that follows (one error for
         * "the value does not match the poly", whether the poly was concrete or bound-from-generics), not here.
         */
        public static fURI boundOrDeclared(final Lst value, final fURI tid) {
            final fURI bound = boundTID(value, tid);
            return null == bound ? tid : bound;
        }
    }
}
