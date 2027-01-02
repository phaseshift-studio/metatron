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


import studio.phaseshift.metatron.furi.C;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.impl.MFiberedRec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.type.impl.MRecSingle;
import studio.phaseshift.metatron.isa.m.type.impl.MUri;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.ProjectionFailureException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.ID_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.ObjFactory.LOG;
import static studio.phaseshift.metatron.isa.m.type.Poly.Helper.FAIL;
import static studio.phaseshift.metatron.isa.m.type.Poly.Helper.GOOD;
import static studio.phaseshift.metatron.isa.m.type.Poly.Helper.SORTA;
import static studio.phaseshift.metatron.isa.m.type.Poly.Helper.autoToggle;
import static studio.phaseshift.metatron.isa.m.type.Rel.rel_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRecSingle.single;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.immutableMap;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

public interface Rec extends PolyStruct<Rec, Map<Obj, Obj>> {

    Rec EMPTY_REC = rec(immutableMap());
    // Rec with coefficient {0}: noobj typed as a Rec, for a method that answers a Rec or nothing.
    // cast, not asRec(): asRec() answers a zero with noobjRec(), i.e. this field, which is still null while it initializes
    Rec REC_NOOBJ = (Rec) rec(immutableMap()).c(cInt.ZERO());

    static Rec rec_noobj() {
        return REC_NOOBJ;
    }

    @Override
    default Obj pop() {
        final Map.Entry<Obj, Obj> entry = IteratorUtil.findFirst(this.recValue().entrySet().iterator()).orElse(null);
        if (null == entry) return rel_noobj();
        return rel(entry.getKey(), this.recValue().remove(entry.getKey()));
    }

    @Override
    default Rec push(final Obj relation) {
        this.recValue().put(relation.asRel().firstDirect(), relation.asRel().secondDirect());
        return this;
    }

    @Override
    default Stream<Rel> indexedStream() {
        return this.jvm().entrySet().stream().map(kv -> rel(kv.getKey(), kv.getValue()).c(this.c()).as());
    }

    @Override
    default Rec zero() {
        return rec();
    }

    @Override
    Rec clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Map<Obj, Obj> jvm();

    @Override
    default long count() {
        return this.jvm().size();
    }

    /**
     * THE CYCLES OF A REC (Marko, 2026-12-04): its traversals' cycles summed ({@link Helper#pointCoefficients}), each traversal from its key
     * read as the word of its objects ({@link Helper#letters}), by the traversals' multiplicities and the rec's own
     * coefficient: {@code [a=>[b=>a]]} has one, {@code [a=>b,b=>a]} none, as neither traversal comes back, and
     * {@code [a=>{b,a}]} one.
     */
    @Override
    default long cycles() {
        final Map<List<Obj>, cInt> words = new LinkedHashMap<>();
        Helper.pointCoefficients(this).forEach((traversal, pointCoefficient) -> words.merge(Helper.letters(traversal), pointCoefficient, cInt::plus));
        return Poly.Helper.cycles(words);
    }

    @Override
    default Stream<Rel> elements() {
        return this.recValue().entrySet().stream().map(kv -> rel(kv.getKey(), kv.getValue()).c(c -> c.mult(this.c())).as());
    }

    @Override
    default <OBJ extends Obj> Stream<OBJ> valueElements() {
        return this.elements().map(r -> (OBJ) r.second());
    }

    @Override
    default <O extends Obj> O jvm(final Object jvm) {
        return (O) this.clone(jvm, this.tid(), this.vid());
    }

    @Override
    default Stream<Obj> values() {
        return this.elements().map(Rel::second);
    }

    @Override
    default Stream<Obj> keys() {
        return this.elements().map(Rel::first);
    }

    @Override
    default boolean test(final Obj rhs) {
        if (Obj.Helper.isAuto(rhs))
            return true;
        if (rhs.isRec()) {
            // a structure is judged on a bundle's own fields: a fiber's keys answer reads, never a structure check
            final Rec judged = FiberedRec.Helper.own(this).asRec();
            // a run is no single match: Helper.runs counts the entries that fill its slots
            return rhs.asRec().elements().allMatch(r -> Helper.isRun(r.jvm().get0()) || Helper.match(judged, r.jvm().get0(), r.jvm().get1()).holds())
                    && Helper.runs(judged, rhs.asRec());
        } else {
            return PolyStruct.super.test(rhs);
        }
    }

    default Rec at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        if (key.isUri()) {
            final fURI k = key.uriValue().resolve();
            // a key with a location is written hop by hop, as it is read (Helper.readLocated): //a//b/c is written as
            // [//a=>[//b=>[c=>v]]], and //a alone as [//a=>v]
            final fURI.Step hop = k.hasLocation() ? fURI.Step.of(k) : null;
            if (null == hop && k.path().isEmpty())
                return this;
            final fURI rest = null != hop ? hop.rest() : 1 == k.path().size() ? null : k.pretract(1);
            final Map<Obj, Obj> map = new LinkedHashMap<>(this.recValue());
            map.compute(null != hop ? uri(hop.first()) : uri(k.path().getFirst()), (k1, v) ->
                    null == rest ?
                            (value.isNoObj() ? null : (operation != REPLACE_VALUE && null != v && v.isObjs() ? v.append(value) : value)) :
                            (null != v && v.isPolyStruct()
                                    ? v.<Poly<?, ?>>as().at(rest.toUri(), value, operation)
                                    : rec().at(rest.toUri(), value, operation)));
            final Poly<?, ?> applied1 = operation.apply(this, map);
            if (applied1 instanceof Fail fail)
                throw MTronException.of("rec at(%s): operation failed: %s", key, fail.message());
            return (Rec) applied1;
        } else {
            final Map<Obj, Obj> map = new LinkedHashMap<>(this.recValue());
            map.put(key, value);
            final Poly<?, ?> applied2 = operation.apply(this, map);
            if (applied2 instanceof Fail fail)
                throw MTronException.of("rec at(%s): operation failed: %s", key, fail.message());
            return (Rec) applied2;
        }
    }

    @Override
    default <OBJ extends Obj> OBJ at(final Obj key) {
        return Rec.Helper.atToggle(this, key, true);
    }

    @Override
    default <O extends Obj> O atDirect(final Obj key) {
        return Rec.Helper.atToggle(this, key, false);
    }

    default Rec plus(final Rec rhs) {
        return Poly.Helper.mergeObjRecursion(this, rhs).asRec();
    }

    default Rec minus(final Rec rhs) {
        return this.plus(Space.Helper.detach(rhs).asRec().neg());
    }

    default Rec neg() {
        final Map<Obj, Obj> inverse = new LinkedHashMap<>();
        this.elements().forEach(entry -> inverse.put(entry.first(), entry.second().c(C::inv)));
        return this.jvm(inverse);
    }

    /**
     * THE WALK JOIN (Marko, 2026-11-24): a rec is a sum of traversals, and the product joins each traversal of this rec to each
     * traversal of the argument where the first ends at an object the second's key meets, KEEPING the middle, and keeping
     * it in the rec's own carrier (Marko, 2026-12-19: "enforce the same carrier set over operations. Thus, nested
     * rec::T throughout"): {@code [a=>b]·[b=>c]} is {@code [a=>[b=>c]]}, each step a rec of one key
     * ({@link MRecSingle}), never a rel. A traversal is the chain of objects its arrow steps through: a rec range steps
     * through each of its keys ({@code [a=>[b=>1]]} holds the traversal a·b·1, the trie reading the merge keeps), a rel range
     * steps on as the rec of its one arrow does, and any other range ends the traversal, CODE INCLUDED: a range is a value
     * and is never run, so {@code [a=>5]·[_=>plus(1)]} is {@code [a=>[5=>plus(1)]]}. A span is the object's, never the
     * traversal's: {@code <b>{5}} is the one uri {@code b/b/b/b/b}. A traversal reads the argument at its end BY ADDRESS, as
     * at()/atDirect() read ({@link Helper#steps}; Marko, 2026-11-24), so flat, path-keyed and nested arguments join
     * alike: {@code [x=>a]·[a/b=>1]} is {@code [x=>[a=>[b=>1]]]}. An absolute path is no address in the argument but
     * the name of one place, met only where the two bimatch (Marko, 2026-12-15). Only an acting key (code, a type)
     * meets an end it answers ({@code ?>1} meets 5 and not 0), and the identity {@code _} meets every end. The join
     * splices at a traversal's innermost rec, so joined traversals concatenate and the product is associative: the path algebra
     * of the keys' graph. An identity term
     * {@code _=>_} adds no step, so the other term passes as it is, scaled, and {@code [_=>_]} is the unity
     * ({@link #one()}); the empty rec, with no traversal to join, is the zero. The ring is that of the recs the merge
     * normalizes (no empty sub-rec, a key's recs one rec): on a literal that holds an empty sub-rec,
     * {@code [a=>[=>]]·[_=>_]} is its normal form {@code [=>]}.
     * <p>
     * MULTIPLICITIES ARE POINTS, and they multiply onto the joined traversal, never onto a key, and the merge carries a traversal's
     * onto its last object, as it carries a bulked rec's onto its values. A rec's own coefficient is read as the merge
     * reads it: this rec's is the stream's and stays on the product, and the argument's is its copies' and multiplies
     * onto the traversals it joins, so {@code [a=>1]·{2}[1=>c]} is {@code [a=>[1=>{2}c]]}. The product is bilinear and
     * distributes over the sum of recs, which carries each rec's multiplicity onto its values ({@code {2}y + z} is
     * {@code 2y + z}, never {@code {2}(y + z)}, Marko 2026-12-18; {@link Helper#sum}), so a bulked summand counts its
     * own traversals alone: {@code [a=>b]·({2}[b=>c] + [b=>d])} is {@code [a=>[b=>{{2}c,d}]]}.
     */
    default Rec mult(final Rec rhs) {
        // the argument at point one: its own coefficient is its copies, multiplied onto every traversal it joins
        final Rec right = rhs.p(cInt.ONE()).asRec();
        final cInt copies = rhs.tid().p();
        final List<Rel> nexts = right.elements().toList();
        final List<Rel> acting = nexts.stream()
                .filter(next -> next.firstDirect().isObjCall() || next.firstDirect().isType())
                .toList();
        final Rec product = this.p(cInt.ONE()).asRec().elements().flatMap(arrow -> arrow.secondDirect().stream().flatMap(value -> {
            if (rel(arrow.firstDirect(), value).isOne())
                return nexts.stream().flatMap(next -> next.secondDirect().stream().map(range ->
                                                                                               rec(next.firstDirect(), range.p(range.tid().p().mult(copies).mult(value.tid().p())))));
            final Stream<Rec> passed = acting.stream().flatMap(next -> next.secondDirect().stream()
                    .filter(range -> rel(next.firstDirect(), range).isOne())
                    .map(range -> rec(arrow.firstDirect(), value.p(value.tid().p().mult(copies).mult(range.tid().p())))));
            final Stream<Rec> joined = Helper.traversals(value).flatMap(traversal -> {
                final Obj unit = traversal.p(cInt.ONE());
                return Helper.steps(nexts, Helper.end(unit)).map(step -> rec(arrow.firstDirect(),
                                                                             Helper.spliced(unit, step.p(cInt.ONE())).p(copies.mult(traversal.tid().p()).mult(step.tid().p()))));
            });
            return Stream.concat(passed, joined);
        })).reduce(rec0(), Rec::plus);
        return Helper.result(this, product);
    }

    /**
     * THE UNITY OF THE WALK JOIN: the identity arrow {@code _=>_}, the traversal of length zero at every object, as a rec,
     * {@code [_=>_]}, written as {@code _} parses (an {@code id()} of no args), so it is the rec ring's declared one.
     * {@link Rel#one()} writes its {@code id()} over {@code A}, and the join reads either as the identity, since
     * {@link Rel#isOne()} compares paths.
     */
    default Rec one() {
        final Obj id = instB(ID_INST_TID, lst());
        return rec(id, id);
    }

    @Override
    default Rec vid(final fURI vid) {
        return (Rec) PolyStruct.super.vid(vid);
    }

    @Override
    default Rec tid(final fURI tid) {
        return (Rec) PolyStruct.super.tid(tid);
    }

    @Override
    default Rec selfVID(final fURI vid) {
        return (Rec) PolyStruct.super.selfVID(vid);
    }

    @Override
    default Obj append(final Obj obj) {
        if (obj.isNoObj())
            return this;
        if (this.isNoObj())
            return obj;
        return objs(this, obj);
    }

    @Override
    Rec self(final Object jvm, final fURI tid, final fURI vid);

    static <T> T wrap(final Obj obj, final Class<T> t) {
        if (null == obj || obj.isNoObj() || !obj.isRec())
            throw MTronException.of("%s is not a rec::T", obj);
        if (t.isAssignableFrom(obj.getClass()))
            return (T) obj;
        try {
            return t.getConstructor(Map.class, fURI.class, fURI.class).newInstance(new LinkedHashMap<>(obj.jvm()), obj.tid(), obj.vid());
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    final class Helper {
        public Helper() {
            // do nothing
        }

        /**
         * THE SUM OF A REC AND THE ARGUMENT (Marko, 2026-12-18: "it can be expanded or factored, but its one rec"): the deep
         * merge of the rec and the argument's recs, each coefficient carried onto its monomials before it merges, as the
         * polynomial coefficient distributes across them, {c}[x=>y,w=>z] = [x=>{c}y,w=>{c}z] ({@link Poly.Helper#distributed}),
         * so a counted rec and the copies it stands for sum alike: {2}[a=>b] + [b=>c] is [a=>{2}b,b=>c]. The rec keeps its
         * type and vid, so an edit writes back to its place ({@code @x >>= +[y=>1]}). A stream is summed a rec at a time,
         * never merged into one: no rec is another's monomial.
         */
        public static Obj sum(final Obj lhs, final Obj arg) {
            return objs(lhs.stream().<Obj>map(member -> {
                final Rec sum = Stream.concat(Stream.of(member), arg.stream()).map(Poly.Helper::distributed)
                        .map(Obj::asRec).reduce(Rec::plus).orElseThrow();
                return holdsTraversals(member) ? member.clone(sum.jvm(), sum.tid(), member.vid()) : sum;
            }));
        }

        /**
         * THE MATCH OF A KEY THAT IS NOT A RUN, as {@link Rec#test} judges one: an entry whose key and value fill the
         * key; else, for an optional key no entry's key holds, nothing, and the key holds; else the read of the key's
         * address ({@link Rec#at}, which reads at, below and above it), which holds when it holds the key's value, or
         * when it is nothing and the key is optional. A value is tested only under a key that matched: pairing it with
         * every value of the pattern ran unrelated predicates on it (an instset tested against itself ran
         * percent::T's ?>=0 on its docq), and a predicate that runs as code is an evaluation, which files its miss. A
         * MISSING KEY DOES NOT MATCH A VALUE PATTERN: only an optional key may be absent -- a rec without
         * {@code services} is not a compose, and a rec without {@code b} is not a {@code [b=>2]}. The diff shows the
         * match ({@link #diff}): the entry that fills the key, else the entry whose key holds it, else the read
         * under the key.
         */
        private static Match match(final Rec value, final Obj key, final Obj pattern) {
            final Rel filled = value.elements().filter(l -> l.jvm().get0().test(key) && l.jvm().get1().test(pattern)).findFirst().orElse(null);
            if (null != filled)
                return new Match(filled, true);
            final Rel holder = value.elements().filter(l -> l.jvm().get0().test(key)).findFirst().orElse(null);
            if (null == holder && key.c().isZeroable())
                return new Match(null, true);
            final Obj read = value.at(key); // can't make this jvm()-based
            return new Match(null != holder ? holder : read.isNoObj() ? null : rel(key, read),
                               (read.isNoObj() && key.c().isZeroable()) || read.test(pattern));
        }

        /**
         * What answers a key that is not a run ({@link #match}): an entry of the rec, or the read of the key's address
         * under the key, null where nothing does; and whether the key holds.
         */
        private record Match(Rel entry, boolean holds) {
        }

        /**
         * THE RUNS OF A REC PATTERN (Marko, 2026-12-12). A key whose type has a span other than one lays a run of slots
         * along the rec's keys, as a lst lays a span along its indices ({@link Type.Helper#runs}): {@code
         * {2}uri::T=>str::T} is two uri keys holding a str. A tail, a span without a bound, {@code {*}uri::T} (its span
         * {*}, its point {1}), lays one without end, so {@code [name=>str::T,{*}uri::T=>int::T]} is
         * {@code [name=>str::T,{?}uri::T=>int::T,{?}uri::T=>int::T,...]}. A slot is the key without its span, as a span on
         * a predicate is its power and a predicate's power is itself; a key that is itself a run fills the run whole, a
         * signature tested against a signature.
         * <p>
         * The keys are independent checks, as a refinement's levels are (Marko, 2026-12-13): a run holds when as many
         * entries as its span's least fill it, and one entry may fill several keys ({@code name=>'io'} is a
         * {@code name=>str::T} and a {@code uri::T=>str::T}). Only a tail closes the pattern: every entry no other key
         * specifies must fill a slot of a tail, or it traversals the slots forever and the rec fails. Most specific first: a
         * named key specifies the entries at, below or above its address, one above opened into its parts
         * ({@link #opened}); a typed key, {@code [uri::T=>str::T]} a span of one, specifies as many of the others as its
         * span's most ({@link #owners}); a tail takes every other. A pattern without a tail ends, and a rec is open past
         * its end ({@code [uri::T=>str::T]} admits {@code 445=>[22,3]} beside its str). The diff that explains a failed
         * test reads the keys the same way ({@link #diff}).
         */
        static boolean runs(final Rec value, final Rec pattern) {
            // a rec test whose matches held passes here, so a pattern without a run leaves before any rel is built
            if (pattern.jvm().keySet().stream().noneMatch(Helper::isRun))
                return true;
            final List<Slot> keys = pattern.elements().map(Slot::of).toList();
            final List<Rel> entries = opened(value, keys);
            return keys.stream().noneMatch(key -> isShort(key, entries))
                    && (keys.stream().noneMatch(key -> isTail(key.key())) || Arrays.stream(owners(keys, entries)).allMatch(Objects::nonNull));
        }

        /**
         * Whether a pattern key is a run ({@link #runs}): a type whose span is not one and holds no negative count.
         */
        static boolean isRun(final Obj key) {
            return key.isType() && !key.tid().s().isOne() && null != key.tid().s().min() && key.tid().s().min() >= 0;
        }

        /**
         * Whether a pattern key is a tail ({@link #runs}): a run without a bound.
         */
        static boolean isTail(final Obj key) {
            return isRun(key) && null == key.tid().s().max();
        }

        /**
         * Whether a pattern key names one address: a uri with no {@code #} or {@code +} in it, which claims its entry by
         * that address.
         */
        private static boolean isNamed(final Obj key) {
            return key.isUri() && !key.uriValue().hasPattern();
        }

        /**
         * Whether a named key claims an entry: the entry's key is the address, or lies below it (a flat {@code a/b}
         * under a key {@code a}).
         */
        private static boolean claims(final Obj name, final Obj key) {
            return key.test(name) || (key.isUri() && Space.Helper.runsThrough(name.uriValue(), key.uriValue()));
        }

        /**
         * The rec's entries, every one whose key the address of a named key of the pattern runs through opened into its
         * parts, one level a segment ({@code a=>[b=>1,c=>2]} is {@code a/b=>1} and {@code a/c=>2} before a key
         * {@code a/b}), so a nested rec judges as its paths do, as a space reads them both.
         */
        private static List<Rel> opened(final Rec value, final List<Slot> keys) {
            final List<Rel> entries = new ArrayList<>(value.elements().toList());
            for (int i = 0; i < entries.size(); i++) {
                final Obj key = entries.get(i).jvm().get0();
                final Obj inner = entries.get(i).jvm().get1();
                if (key.isUri() && inner.isRec() && inner.asRec().jvm().keySet().stream().allMatch(Obj::isUri)
                        && keys.stream().anyMatch(name -> isNamed(name.key()) && Space.Helper.runsThrough(key.uriValue(), name.key().uriValue()))) {
                    entries.remove(i--);
                    inner.asRec().jvm().forEach((part, at) -> entries.add(rel(uri(key.uriValue().extend(part.uriValue())), at)));
                }
            }
            return entries;
        }

        /**
         * Whether a run holds fewer entries than its span's least: the entries that fill it, shared with any key, as the
         * keys are independent checks, unless one is itself a run that fills it whole.
         */
        private static boolean isShort(final Slot key, final List<Rel> entries) {
            if (!isRun(key.key()))
                return false;
            final long least = Math.max(0L, key.key().tid().s().min());
            return least > 0 && entries.stream().noneMatch(entry -> isRun(entry.jvm().get0()) && key.fills(entry))
                    && entries.stream().filter(key::fills).limit(least).count() < least;
        }

        /**
         * The key that takes each entry in a pattern a tail closes, most specific first ({@link #runs}): a named key the
         * entries it claims, a tail the others it fills, and the typed keys the rest, each key as many as its span's
         * most, by a bipartite matching grown by augmenting paths. The matching is maximum, so how many entries no key
         * takes does not hang on the order of the keys; which ones are left follows the order of the entries. Null
         * where no key takes the entry.
         */
        private static Slot[] owners(final List<Slot> keys, final List<Rel> entries) {
            final Slot[] owners = new Slot[entries.size()];
            for (int i = 0; i < entries.size(); i++) {
                final Rel entry = entries.get(i);
                owners[i] = keys.stream().filter(key -> isNamed(key.key()) && claims(key.key(), entry.jvm().get0())).findFirst()
                        .or(() -> keys.stream().filter(key -> isTail(key.key()) && key.fills(entry)).findFirst())
                        .orElse(null);
            }
            final int[] rest = IntStream.range(0, entries.size()).filter(i -> null == owners[i]).toArray();
            final List<Slot> typed = keys.stream().filter(key -> !isNamed(key.key()) && !isTail(key.key())).toList();
            final long[] most = typed.stream().mapToLong(key -> key.key().isType() ? Math.max(0L, key.key().tid().s().max()) : 1L).toArray();
            final boolean[][] fits = new boolean[rest.length][typed.size()];
            for (int i = 0; i < rest.length; i++)
                for (int j = 0; j < typed.size(); j++)
                    fits[i][j] = most[j] > 0 && typed.get(j).fills(entries.get(rest[i]));
            final int[] owner = new int[rest.length];
            Arrays.fill(owner, -1);
            final long[] load = new long[typed.size()];
            // an entry no augmenting path reaches stays unmatched, and one pass leaves the matching maximum
            for (int i = 0; i < rest.length; i++)
                augment(i, fits, most, owner, load, new boolean[typed.size()]);
            for (int i = 0; i < rest.length; i++)
                if (owner[i] >= 0)
                    owners[rest[i]] = typed.get(owner[i]);
            return owners;
        }

        /**
         * An augmenting path for one entry: a key with a free slot takes it, or a full key takes it once an entry it
         * holds moves to another of its keys.
         */
        private static boolean augment(final int entry, final boolean[][] fits, final long[] most, final int[] owner,
                                       final long[] load, final boolean[] seen) {
            for (int key = 0; key < most.length; key++) {
                if (!fits[entry][key] || seen[key])
                    continue;
                seen[key] = true;
                if (load[key] < most[key]) {
                    owner[entry] = key;
                    load[key]++;
                    return true;
                }
                for (int other = 0; other < owner.length; other++) {
                    if (owner[other] == key && augment(other, fits, most, owner, load, seen)) {
                        owner[entry] = key;
                        return true;
                    }
                }
            }
            return false;
        }

        /**
         * A pattern key and the slot its run lays, the key without its span, built once a test.
         */
        private record Slot(Obj key, Obj value, Obj slot) {
            static Slot of(final Rel entry) {
                final Obj key = entry.jvm().get0();
                return new Slot(key, entry.jvm().get1(), isRun(key) ? key.tid(key.tid().s(null)) : key);
            }

            /**
             * Whether an entry's key holds one of this key's slots: the slot, or the whole key when it is itself a run.
             */
            boolean holds(final Obj at) {
                return at.test(isRun(at) ? this.key : this.slot);
            }

            /**
             * Whether an entry fills one of this key's slots: its key holds the slot and its value the key's value.
             */
            boolean fills(final Rel entry) {
                return this.holds(entry.jvm().get0()) && entry.jvm().get1().test(this.value);
            }
        }

        /**
         * THE DIFF OF A REC AGAINST A PATTERN, read as {@link Rec#test} reads the pattern, so the report of a failed test
         * blames what its verdict failed ({@link Poly.Helper#diffTypeRecursion} draws it). A row pairs an entry of the
         * rec with a key of the pattern, {@code =} where the entry fills the key, {@code /} where its key holds the key
         * and its value does not, and {@code X} where its key does not, or where nothing answers the key. A key that is
         * not a run pairs with its match ({@link #match}), so {@code [a=>[b=>1]]} answers {@code a/b} as
         * {@code [a/b=>1]} does, and a typed key in a pattern a tail closes with the entries it takes, its match
         * shown too where the match fails. A run pairs with the entries it takes, as many as its span, a tail with the
         * rest, every entry no key takes marked against it, and a run short of its span's least shows the slot nothing
         * fills. Diagnostic only: it must never throw.
         */
        static Rec diff(final Rec value, final Rec pattern) {
            final Rec result = rec();
            final List<Slot> keys = pattern.elements().map(Slot::of).toList();
            // the entries the runs read: a pattern without a run reads none, as its keys are only matched
            final List<Rel> entries = keys.stream().anyMatch(key -> isRun(key.key())) ? opened(value, keys) : List.of();
            final boolean closed = keys.stream().anyMatch(key -> isTail(key.key()));
            final Slot[] owners = closed ? owners(keys, entries) : new Slot[entries.size()];
            for (final Slot key : keys) {
                final Obj k = key.key();
                final Obj p = key.value();
                final Long most = k.tid().s().max();
                long held = 0;
                for (int i = 0; i < entries.size(); i++) {
                    final Rel entry = entries.get(i);
                    // closed, a key takes the entries it owns, a named key's claims aside (its match reads them); open,
                    // a run takes as many entries that fill it as its span's most
                    if (closed ? key == owners[i] && !isNamed(k) : isRun(k) && (null == most || held < most) && key.fills(entry)) {
                        result.at(new MRecSingle(entry.jvm().get0(), new MRecSingle(GOOD, k)), new MRecSingle(entry.jvm().get1(), new MRecSingle(GOOD, p)), MUTABLE);
                        held++;
                    } else if (closed && null == owners[i] && isTail(k))
                        result.at(new MRecSingle(entry.jvm().get0(), new MRecSingle(key.holds(entry.jvm().get0()) ? SORTA : FAIL, k)),
                                  Poly.Helper.diffObjRecursion(entry.jvm().get1(), p), MUTABLE);
                }
                if (isRun(k)) {
                    // the keys are independent checks, so a run's least also counts the entries other keys take
                    final long least = Math.max(0L, k.tid().s().min());
                    for (int i = 0; closed && held < least && i < entries.size(); i++)
                        if (key != owners[i] && key.fills(entries.get(i))) {
                            result.at(new MRecSingle(entries.get(i).jvm().get0(), new MRecSingle(GOOD, k)), new MRecSingle(entries.get(i).jvm().get1(), new MRecSingle(GOOD, p)), MUTABLE);
                            held++;
                        }
                    if (isShort(key, entries))
                        result.at(new MRecSingle(noobj(), new MRecSingle(FAIL, k)), new MRecSingle(noobj(), new MRecSingle(FAIL, p)), MUTABLE);
                    continue;
                }
                // the key's own check: shown where the key took nothing, and always where it fails
                final Match match = match(value, k, p);
                if (match.holds() && held > 0)
                    continue;
                if (null != match.entry())
                    result.at(new MRecSingle(match.entry().jvm().get0(), new MRecSingle(match.holds() ? GOOD : SORTA, k)),
                              match.holds() ? new MRecSingle(match.entry().jvm().get1(), new MRecSingle(GOOD, p)) : Poly.Helper.diffObjRecursion(match.entry().jvm().get1(), p),
                              MUTABLE);
                else if (!match.holds())
                    result.at(new MRecSingle(noobj(), new MRecSingle(FAIL, k)), new MRecSingle(noobj(), new MRecSingle(FAIL, p)), MUTABLE);
                else if (!p.c().isZeroable())
                    result.at(new MRecSingle(noobj(), new MRecSingle(GOOD, k)), new MRecSingle(noobj(), new MRecSingle(SORTA, p)), MUTABLE);
                else
                    result.at(new MRecSingle(noobj(), new MRecSingle(k.c().isZeroable() ? GOOD : SORTA, k)), new MRecSingle(noobj(), new MRecSingle(GOOD, p)), MUTABLE);
            }
            return result;
        }

        /**
         * THE LATTICE OF WALKS (Marko, 2026-12-03): a rec is a bag of traversals ({@link #traversals}), so its meet keeps each traversal
         * both recs hold at the lesser of its two point coefficients, and its join keeps every traversal either holds at the greater.
         * {@code [a=>{{2}b,c}].meet([a=>{b,d}])} is {@code [a=>b]} and the join is {@code [a=>{{2}b,c,d}]}. The recs'
         * own coefficients are read as the traversal join reads them: the lhs's is the stream's and stays on the bound, and
         * the argument's is its copies, so {@code [a=>b].join({2}[a=>b])} is {@code [a=>{2}b]}. A point coefficient is a range, met
         * (or joined) bound by bound. An operand that bounds the other IS the bound, its layout kept (a ≤ b: a∧b = a,
         * a∨b = b), so the laws hold on nested recs; an argument is kept only at point one, and any other bound is built
         * from its traversals, each a rec of one key per step: {@code [a=>[b=>c],d=>e].meet([a=>[b=>c]])} and
         * {@code [a=>[b=>c],d=>e].meet([a=>[b=>c],f=>g])} are both {@code [a=>[b=>c]]}. A path key is one step, so
         * {@code [a/b=>c]} and {@code [a=>[b=>c]]} hold different traversals. The empty rec is the bottom,
         * the join's identity and the meet's zero; there is no top.
         */
        public static Rec bound(final Rec lhs, final Rec rhs, final boolean meet) {
            final Map<Obj, cInt> left = pointCoefficients(lhs.p(cInt.ONE()).asRec());
            final Map<Obj, cInt> right = pointCoefficients(rhs);
            final Map<Obj, cInt> bound = new LinkedHashMap<>();
            left.forEach((traversal, pointCoefficient) -> {
                final cInt other = right.get(traversal);
                if (null != other)
                    bound.put(traversal, meet ? cInt.of(null == pointCoefficient.min() || null == other.min() ? null : Math.min(pointCoefficient.min(), other.min()),
                                                   null == pointCoefficient.max() ? other.max() : null == other.max() ? pointCoefficient.max() : Math.min(pointCoefficient.max(), other.max()))
                            : cInt.of(null == pointCoefficient.min() ? other.min() : null == other.min() ? pointCoefficient.min() : Math.max(pointCoefficient.min(), other.min()),
                                      null == pointCoefficient.max() || null == other.max() ? null : Math.max(pointCoefficient.max(), other.max())));
                else if (!meet)
                    bound.put(traversal, pointCoefficient);
            });
            if (!meet)
                right.forEach(bound::putIfAbsent);
            if (bound.equals(left))
                return lhs;
            final Rec unit = bound.equals(right) && cInt.ONE().equals(rhs.tid().p())
                    ? rhs
                    : bound.entrySet().stream()
                    .map(traversal -> rec(((MRecSingle) traversal.getKey()).key(), ((MRecSingle) traversal.getKey()).value().p(traversal.getValue())))
                    .reduce(rec0(), Rec::plus);
            return result(lhs, unit);
        }

        /**
         * A rec's traversals at point one, each with its point coefficient: the traversals it holds more than once summed, times the rec's own
         * copies. The traversals start at the rec's own keys whatever the rec (a live rec too), as the traversal join's lhs does.
         */
        private static Map<Obj, cInt> pointCoefficients(final Rec rec) {
            final Map<Obj, cInt> pointCoefficients = new LinkedHashMap<>();
            final cInt copies = rec.tid().p();
            rec.p(cInt.ONE()).asRec().elements().flatMap(Helper::traversals)
                    .forEach(traversal -> pointCoefficients.merge(traversal.p(cInt.ONE()), traversal.tid().p().mult(copies), cInt::plus));
            return pointCoefficients;
        }

        /**
         * THE WALKS A RANGE HOLDS ({@link Rec#mult(Rec)}), each the chain of objects it steps through as nested recs of one
         * key ({@link MRecSingle}; Marko, 2026-12-19: "nested rec::T throughout"), with its multiplicity on the outermost
         * and every object inside at point one. A rec of traversals ({@link #holdsWalks}) steps through each of its keys to the
         * traversals of that key's value, and a rel steps from its key to the traversals of its range. Any other object, code and a
         * live rec included, ends the traversal. The empty rec holds no traversal.
         */
        static Stream<Obj> traversals(final Obj range) {
            return range.stream().flatMap(member -> {
                final Obj unit = member.p(cInt.ONE());
                if (!unit.isRel() && !holdsTraversals(unit))
                    return Stream.of(member);
                return (unit.isRel() ? Stream.of(unit.asRel()) : unit.asRec().elements())
                        .flatMap(step -> traversals(step.secondDirect()).map(rest ->
                                                                                single(step.firstDirect(), rest.p(cInt.ONE())).p(member.tid().p().mult(rest.tid().p()))));
            });
        }

        /**
         * WHETHER AN OBJ IS A REC OF WALKS, the traversals through its keys ({@link #traversals}, and the merge's
         * {@code Poly.Helper.withWalks}): a plain rec, a step of a traversal ({@link MRecSingle}), or a fibered bundle. A live
         * one (a space, a machine, a socket, any component built on a rec) is an atom to both traversals, read where it lives;
         * two live recs that collide at one key still merge as recs, as they always have.
         */
        static boolean holdsTraversals(final Obj obj) {
            return obj.isRec() && (MRec.class == obj.getClass() || obj instanceof MRecSingle || obj instanceof MFiberedRec);
        }

        /**
         * THE HADAMARD PRODUCT (Marko, 2026-12-24), {@code hmult}, sugar {@code =o=}: rel's over a rec's entries, a second
         * product over the deep merge, linear in both recs. A rec is a sum of its entries, so each entry of the lhs meets
         * each entry of the argument as two arrows do ({@link Rel.Helper#cell}), key with key and value with value: a
         * nested rec meets a nested rec entry by entry, written into itself, a stream meets the other member by member,
         * and the rest meet as lst's letters do ({@link Lst.Helper#letter}), their points multiplied, so
         * {@code [a=>{1,2},b=>3] =o= [a=>_]} is {@code [a=>{1,2}]}. A path key is one letter, as the lattice reads it
         * ({@link #bound}), so {@code [a/b=>1] =o= [a=>[b=>1]]} is the zero. An entry with a side that meets nothing is
         * none, the empty rec {@code [=>]} is the zero, and {@code [_=>_]}, every entry, is the one. A run of keys is
         * refused, as a product not taken yet.
         * <p>
         * THE LHS REC'S MUTATED FORM (Marko, 2026-12-23): the products sum into one rec, written into the lhs, which keeps
         * its type, its vid and its point, and the argument's point is carried onto its values, as the sum carries it
         * ({@link Poly.Helper#distributed}).
         */
        public static Obj hmult(final Rec lhs, final Obj rhs) {
            final List<Rel> left = lhs.p(cInt.ONE()).asRec().elements().toList();
            final List<Rel> right = rhs.stream().map(Poly.Helper::distributed).flatMap(rec -> rec.asRec().elements()).toList();
            Stream.concat(left.stream(), right.stream()).map(entry -> entry.jvm().get0()).filter(Helper::isRun).findFirst()
                    .ifPresent(key -> {
                        throw MTronException.of("the Hadamard product of a run of keys, %s, is not taken yet", key);
                    });
            final Rec product = left.stream().flatMap(entry -> right.stream().map(other -> Rel.Helper.cell(entry, other)))
                    .filter(cell -> !cell.isNoObj())
                    .map(cell -> rec(cell.asRel().jvm().get0(), cell.asRel().jvm().get1()))
                    .reduce(rec0(), Rec::plus);
            return lhs.<Obj>jvm(product.jvm());
        }

        /**
         * >| ON A REC (Marko, 2026-12-14): every key applied to its corresponding value, each entry as the rel's
         * {@link Rel.Helper#cascade} applies it. The rels it answers gather back into a rec; the other answers sit beside it.
         */
        public static Obj cascade(final Rec lhs) {
            if (lhs.isEmpty()) return lhs;
            final Map<Obj, List<Obj>> values = new LinkedHashMap<>();
            final List<Obj> answers = new ArrayList<>();
            for (final Rel entry : lhs.elements().toList()) {
                final Obj answered = Rel.Helper.cascade(entry);
                if (answered.isFail()) return answered;
                for (final Obj answer : answered.stream().toList()) {
                    if (!answer.isRel()) {
                        answers.add(answer);
                        continue;
                    }
                    final Rel rel = answer.asRel();
                    for (final Obj key : rel.jvm().get0().stream().toList())
                        for (final Obj value : rel.jvm().get1().stream().toList())
                            values.computeIfAbsent(key.c(cInt.ONE()), _ -> new ArrayList<>())
                                    .add(value.p(value.tid().p().mult(rel.tid().p()).mult(key.c())));
                }
            }
            final Map<Obj, Obj> gathered = new LinkedHashMap<>();
            values.forEach((key, members) -> gathered.put(key, objs(members)));
            return objs(Stream.concat(answers.stream(), gathered.isEmpty() ? Stream.<Obj>empty() : Stream.<Obj>of(rec(gathered))).toList());
        }

        /**
         * THE WALKS THE ARGUMENT HOLDS AT AN END ({@link Rec#mult(Rec)}), term by term, so terms that overlap each join
         * and the product stays bilinear. A term whose key is a value is read at a uri end by address, as at()/atDirect()
         * read (Marko, 2026-11-24): an exact key, a path, an interior subtree, a stored pattern, so a term's layout does
         * not matter. An absolute path names one place, so as an end or as a term's key it meets only where the two
         * bimatch, the end's dot segments folded as an address's are ({@link #isAbsolutePath}):
         * {@code [y=>/m/inst]·[/m/inst/plus=>x]} and {@code [y=>m]·[/m/inst=>x]} join nothing. An end that is no uri has
         * no address, and meets a value key it tests as. A term whose key acts
         * (code, a type) meets an end the key answers. The identity {@code _} answers every end, code included: the
         * processor resolves no {@code id()} on an instruction, so {@code [a=>plus(1)]·[_=>x]} joins by this clause
         * alone. An end that is code meets only a key that acts: {@code count()} answers an instruction, while
         * {@code neg()}, {@code plus(1)} and {@code ?>1} do not. An identity term is passed whole by the product, never
         * joined.
         */
        static Stream<Obj> steps(final List<Rel> nexts, final Obj end) {
            return nexts.stream().flatMap(next -> {
                final Obj key = next.firstDirect();
                // A SUM OF KEYS IS A SUM OF ARROWS (Marko, 2026-12-18): (b+c)=>d is b=>d + c=>d, as the rec's expand reads
                // it, so a traversal ending at b meets {b,c}=>d through its term b, each term's point carried onto the range,
                // since a multiplicity never sits on a key. A lone counted key is a sum of one term: [a=>b]·[{2}b=>c] is
                // [a=>{2}(b=>c)], as (a=>b)·({2}b=>c) is {2}(a=>c), where the join dropped the 2
                if (key.isObjs() || Processor.Helper.counts(key.tid().p()))
                    return key.stream().flatMap(term -> steps(List.of(rel(term.p(cInt.ONE()),
                                                                          Inst.Helper.pointed(next.secondDirect(), term.tid().p()))), end));
                if (key.isObjCall() || key.isType())
                    return isIdentity(key) || !key.apply(end).isNothing()
                            ? next.secondDirect().stream().filter(range -> !rel(key, range).isOne()).flatMap(Helper::traversals)
                            : Stream.empty();
                if (end.isObjCall())
                    return Stream.empty();
                if (end.isUri() && (isAbsolutePath(end) || isAbsolutePath(key)))
                    return key.isUri() && key.uriValue().bimatches(end.uriValue().resolve()) ? traversals(next.secondDirect()) : Stream.empty();
                if (end.isUri())
                    return traversals(rec(key, next.secondDirect()).atDirect(end));
                return end.test(key) ? traversals(next.secondDirect()) : Stream.empty();
            });
        }

        /**
         * A REC'S SPAN IS ITS POWER under the traversal join (Marko, 2026-11-24: record spans, Claim 18 of
         * ring-theoretic-distributed-structures.md), as a uri's span is its power: {@code r{n}} is the join of n copies of
         * r, {@code r{0}} the unity [_=>_], and a negative span a power of the converse ({@link #conv}), so
         * {@code [a=>b]{-1}} is {@code [b=>a]}. A span range is the sum of its powers: {@code {1,2}} is r + r·r. An open
         * side sums its powers until one holds no traversal, so {@code [a=>b,b=>c]{+}}, the transitive closure, is
         * {@code [a=>{b,[b=>c]},b=>c]}. A finite span past the typer's unfold bound for recs fails, and so does an open
         * one with a power past the bound that holds a traversal, as a cycle's closure does, and every power past the first
         * is bounded by the copies of the rec's own traversals it holds as well, since a cycle with a branch doubles them at
         * every power, and so is the whole span a range realizes, its two sides of zero together. The parser realizes a
         * literal's span here, so a rec literal never holds one. A power is the
         * product's, so code the rec holds as a value joins as the code it is, as in r·r: a range is a value, never run,
         * and a literal's code stays code when the rec is applied ({@code [a=>*x,b=>c]{2}} is {@code [=>]}, as
         * {@code [a=>*x,b=>c] * [a=>*x,b=>c]} is). A key that acts runs as the join tests the ends it meets, and the
         * parser runs no code, so a span is refused over a rec with a key that is code (the identity aside), a type that
         * is no plain base type (its predicate runs, {@code nat::T}'s {@code ?>=0} on every end, and may read memory
         * before the statements ahead of it have run), or a poly (it tests an end with its entries, code among them).
         */
        public static Rec power(final Rec rec, final cInt span) {
            rec.p(cInt.ONE()).asRec().elements().map(Rel::firstDirect)
                    .filter(key -> (key.isObjCall() && !isIdentity(key)) || key.isPolyStruct()
                            || (key.isType() && (key.asType().hasPredicate() || !key.asType().isBaseType())))
                    .findFirst()
                    .ifPresent(key -> {
                        throw MTronException.of("a rec's span is realized as it is parsed, and its key %s would run as the join tests the ends it meets", key);
                    });
            final Long low = span.min();
            final Long high = span.max();
            final Rec ahead = null != high && high < 0L ? rec() : powers(rec, null == low || low < 0L ? 0L : low, high);
            final Rec behind = null != low && low >= 0L ? rec()
                    : powers(conv(rec), null == high || high >= 0L ? 1L : -high, null == low ? null : -low);
            // each side bounds its own sum, and a range across zero sums both: the span is bounded as one
            final Rec spanned = ahead.plus(behind);
            Typer.Helper.unfolds(Typer.UNFOLD_REC, Math.ceilDiv(traversals(spanned).count(), Math.max(1L, traversals(rec).count())));
            return spanned;
        }

        /**
         * the sum of base^k for k from {@code from} to {@code to} ({@link #power}), {@code to} null running until a power
         * holds no traversal (every later one holds none). A finite span is bounded once, by its largest power, and an open
         * one by each power that holds a traversal, so the empty power that ends a closure is never refused. Every power past
         * the first is bounded by its traversals too, counted in copies of the base's: a power holds at most the bound's
         * multiple of them, so the square of a chain, never larger than the chain, passes, while a cycle with a branch,
         * which doubles its traversals at every power, is refused within a few powers. So is the sum this side of a range
         * builds, however many powers it sums; {@link #power} bounds the two sides of zero together
         */
        private static Rec powers(final Rec base, final long from, final Long to) {
            if (null != to)
                Typer.Helper.unfolds(Typer.UNFOLD_REC, to);
            final long size = Math.max(1L, traversals(base).count());
            long held = 0L;
            Rec sum = rec();
            Rec term = base.one();
            for (long k = 0L; null == to || k <= to; k++) {
                if (k > 0L) {
                    term = term.mult(base);
                    if (term.isEmpty())
                        break;
                    if (null == to)
                        Typer.Helper.unfolds(Typer.UNFOLD_REC, k);
                }
                final long traversals = traversals(term).count();
                if (k > 1L)
                    Typer.Helper.unfolds(Typer.UNFOLD_REC, Math.ceilDiv(traversals, size));
                if (k >= from) {
                    sum = sum.plus(term);
                    held += traversals;
                    Typer.Helper.unfolds(Typer.UNFOLD_REC, Math.ceilDiv(held, size));
                }
            }
            return sum;
        }

        /**
         * THE CONVERSE OF A REC, its span -1 (Claim 18): each traversal reversed, its multiplicity kept, so
         * {@code [a=>[b=>c]]{-1}} is {@code [c=>[b=>a]]}, and the converse reverses a join: (r·s)^-1 is s^-1·r^-1. The
         * unity is its own converse. It reverses a traversal letter by letter ({@link #letter}), so a traversal through code, a
         * type, a pattern, or a relative path of more than one segment has no converse a rec can list, while an absolute
         * path is one letter: {@code [plus=>/m/inst/plus]{-1}} is {@code [/m/inst/plus=>plus]}. A traversal is a rec of one
         * key per step, as the rec's traversals are, so the converse is an involution on the recs the merge normalizes:
         * {@code [a=>[b=>c]]} comes back as itself. This rec's own coefficient is the stream's, as in the product.
         */
        public static Rec conv(final Rec rec) {
            return result(rec, conv(rec.p(cInt.ONE()).asRec(), Helper::letter));
        }

        /**
         * the converse ({@link #conv}) with each object it moves taken by {@code letter}: {@link #letter} for the span
         * -1, {@link #letterConverse} for the lookup ({@link #lshiftRec})
         */
        private static Rec conv(final Rec rec, final UnaryOperator<Obj> letter) {
            return rec.p(cInt.ONE()).asRec().elements().flatMap(arrow -> arrow.secondDirect().stream().flatMap(value -> {
                if (rel(arrow.firstDirect(), value).isOne())
                    return Stream.of(rec(arrow.firstDirect(), value));
                return traversals(value).map(traversal -> {
                    final MRecSingle back = reversed(traversal.p(cInt.ONE()), letter.apply(arrow.firstDirect()), letter);
                    return rec(letter.apply(back.key()), back.value().p(traversal.tid().p()));
                });
            })).reduce(rec(), Rec::plus).p(rec.tid().p()).asRec();
        }

        /**
         * a traversal reversed onto what came before it ({@link #conv}): its end becomes the key, and the rest runs back
         * to {@code back}, each object it moves taken by {@code letter}
         */
        private static MRecSingle reversed(final Obj traversal, final Obj back, final UnaryOperator<Obj> letter) {
            return traversal instanceof MRecSingle step
                    ? reversed(step.value(), new MRecSingle(letter.apply(step.key()), back), letter)
                    : new MRecSingle(traversal, back);
        }

        /**
         * an object as the lookup's converse moves it ({@link #lshiftRec}): a relative path of more than one segment is
         * the word its segments write, so it moves as its own converse, reversed as uri's {@code {-1}} reverses it
         * ({@code <b/c>{-1}} is {@code c/b}; Marko, 2026-12-15), and any other object as a letter ({@link #letter})
         */
        private static Obj letterConverse(final Obj obj) {
            return obj.isUri() && obj.uriValue().isRelative() && obj.uriValue().segmentLength() > 1 && !obj.uriValue().isBranch()
                    && !obj.uriValue().hasPattern() && !obj.uriValue().hasAuthority() ? obj.asUri().conv() : letter(obj);
        }

        /**
         * an object the converse can move ({@link #conv}): a letter, a mono a join meets only at itself. Code and a type
         * meet every object they answer, a poly every end its entries test as (a lst key holding b/+ meets the end
         * [b/c], while [b/+] meets no key [b/c]), a pattern every path it matches, and a relative path of more than one
         * segment the paths through it and under it, which its own segments, reversed, never meet, so a traversal through any
         * of them has no converse a rec can list: the law (r·s)^-1 = s^-1·r^-1 and flat, path-keyed and nested layouts
         * would disagree. An absolute path is one letter however many segments it has (Marko, 2026-12-15), since the
         * join meets it only where the two bimatch ({@link #isAbsolutePath}), and so is one relative segment whatever
         * its scheme: {@code uri:c}, the name of {@code /m/inst/uri:c}, is one step, as {@code field:A} is to a read.
         * A bare authority such as {@code //6} names one vertex. It has no path to traverse.
         */
        private static Obj letter(final Obj obj) {
            if (obj.isObjCall() || obj.isType() || obj.isPolyStruct())
                throw MTronException.of("a traversal through code, a type or a poly has no converse a rec can list: %s", obj);
            if (obj.isUri() && !isAbsolutePath(obj)) {
                final fURI path = obj.uriValue();
                if (path.hasHost() && !path.hasScheme() && !path.hasPattern() && path.toString().equals(path.origin().toString()))
                    return obj;
                if (1 != path.segmentLength() || !path.isRelative() || path.isBranch() || path.hasPattern() || path.hasAuthority())
                    throw MTronException.of("a traversal through a path or a pattern has no converse a rec can list: %s", obj);
            }
            return obj;
        }

        /**
         * AN ABSOLUTE PATH NAMES ONE PLACE (Marko, 2026-12-15), so the traversal join meets it as a letter ({@link #steps}):
         * an end that is one meets only a term's key it bimatches, and a term's key that is one only an end it
         * bimatches, never an address that runs through it or under it. Between two of them bimatching is equality, so
         * the converse lists one as a letter ({@link #letter}). A key below a term's key is read only by an end that runs
         * through that key, a relative path of more than one segment, which is no letter. It is a plain path, written as
         * its path alone as {@link Space.Helper#anchorRead(Obj, Obj, Obj)} reads a step: a node with a segment,
         * no scheme, host, query, bracket or point, no pattern, branch or dot segment, so {@code <>}, {@code //h/m/x}
         * and {@code /m/x?a=1} are none.
         */
        private static boolean isAbsolutePath(final Obj obj) {
            if (!obj.isUri())
                return false;
            final fURI path = obj.uriValue();
            return path.isAbsolute() && path.isNode() && path.segmentLength() > 0 && !path.hasPattern() && !path.hasBranches()
                    && !path.segments().contains(".") && !path.segments().contains("..") && path.toString().equals(path.pathString());
        }

        /**
         * the identity {@code _}, matched by its path, so {@link Rel#one()}'s id over A counts too ({@link #steps},
         * {@link #power})
         */
        static boolean isIdentity(final Obj obj) {
            return obj.isObjCall() && obj.asCall().tryToInst().tid().path().equals(ID_INST_TID.path());
        }

        /**
         * a traversal's last object ({@link Rec#mult(Rec)})
         */
        static Obj end(final Obj traversal) {
            return traversal instanceof MRecSingle step ? end(step.value()) : traversal;
        }

        /**
         * Free algebras on the elements of a rec (Marko, 2026-12-31). A path's vertices are letters, including
         * instructions. Only their point coefficients multiply. The unit [_=>_] writes the empty word.
         */
        private static Map<List<Obj>, cInt> words(final Obj recs) {
            final Map<List<Obj>, cInt> words = new LinkedHashMap<>();
            recs.stream().forEach(rec -> pointCoefficients(rec.asRec()).forEach((path, point) ->
                    words(path, new ArrayList<>(), point, words)));
            return words;
        }

        // Expand a sum of keys at any depth. Only the point moves to the word, so a stored instruction keeps its span.
        private static void words(final Obj path, final List<Obj> prefix, final cInt point, final Map<List<Obj>, cInt> words) {
            if (path instanceof MRecSingle step) {
                step.key().stream().forEach(key -> {
                    prefix.add(key.p(cInt.ONE()));
                    words(step.value(), prefix, point.mult(key.tid().p()), words);
                    prefix.removeLast();
                });
            } else if (prefix.size() == 1 && rel(prefix.getFirst(), path).isOne())
                words.merge(List.of(), point, cInt::plus);
            else {
                final List<Obj> word = new ArrayList<>(prefix);
                word.add(path);
                words.merge(word, point, cInt::plus);
            }
        }

        // Only the final map is a value of the receiver's type. Live spaces supply their own clone semantics.
        private static Rec result(final Rec lhs, final Rec value) {
            return holdsTraversals(lhs) ? lhs.jvm(value.jvm()) : value;
        }

        private static Rec factor(final Map<List<Obj>, cInt> words) {
            return words.entrySet().stream().filter(term -> !term.getValue().isZero()).map(term -> {
                final List<Obj> word = term.getKey();
                if (word.isEmpty())
                    return Poly.Helper.distributed(rec0().one().p(term.getValue())).asRec();
                Obj path = word.getLast().p(term.getValue());
                for (int i = word.size() - 2; i >= 0; i--)
                    path = single(word.get(i), path);
                return path.asRec();
            }).reduce(rec0(), Rec::plus);
        }

        /** Ordered prefixes act on the residual words. Only the final sum needs factoring. */
        public static Rec derivative(final Rec rec, final Obj prefix) {
            // The empty list acts before factoring, preserving even a rel value or an empty nested rec.
            if (prefix.isLst() && prefix.lstValue().isEmpty() && prefix.tid().p().isOne())
                return rec;
            final Map<List<Obj>, cInt> paths = words(rec.p(cInt.ONE()));
            if (!prefix.isLst())
                return result(rec, factor(consume(paths, prefix)));
            final Map<List<Obj>, cInt> result = new LinkedHashMap<>();
            Lst.Helper.words(prefix.lstValue(), prefix.tid().p()).forEach((steps, weight) -> {
                Map<List<Obj>, cInt> residual = paths;
                for (final Obj step : steps) {
                    if (!step.isRec())
                        throw MTronException.of("rec deriv expects a rec prefix, got %s", step);
                    residual = consume(residual, step);
                }
                residual.forEach((word, point) -> result.merge(word, point.mult(weight), cInt::plus));
            });
            return result(rec, factor(result));
        }

        private static Map<List<Obj>, cInt> consume(final Map<List<Obj>, cInt> paths, final Obj prefixes) {
            final Map<List<Obj>, cInt> result = new LinkedHashMap<>();
            words(prefixes).forEach((prefix, weight) -> paths.forEach((path, point) -> {
                if (prefix.size() > path.size() || !path.subList(0, prefix.size()).equals(prefix))
                    return;
                // Retain the vertex at the join. A complete match leaves the empty word.
                final List<Obj> suffix = prefix.isEmpty() ? path : prefix.size() == path.size() ? List.of()
                        : path.subList(prefix.size() - 1, path.size());
                result.merge(suffix, point.mult(weight), cInt::plus);
            }));
            return result;
        }

        public static Rec rot(final Rec rec, final long k) {
            final Map<List<Obj>, cInt> result = new LinkedHashMap<>();
            words(rec.p(cInt.ONE())).forEach((word, point) -> {
                final List<Obj> rotated = new ArrayList<>(word);
                if (!word.isEmpty())
                    Collections.rotate(rotated, Math.floorMod(k, word.size()));
                if (!rotated.isEmpty() && (holdsTraversals(rotated.getLast()) || rotated.getLast().isRel()))
                    throw MTronException.of("rotation would expand a rec or rel key into a path: %s", rotated.getLast());
                result.put(rotated, point);
            });
            return result(rec, factor(result));
        }

        public static Rec shuffle(final Rec lhs, final Obj rhs) {
            final Map<List<Obj>, cInt> result = new LinkedHashMap<>();
            final Map<List<Obj>, cInt> right = words(rhs);
            words(lhs.p(cInt.ONE())).forEach((u, a) -> right.forEach((v, b) -> {
                final cInt point = a.mult(b);
                if (!point.isZero())
                    IteratorUtil.interleave(u, v, word -> result.merge(word, point, cInt::plus));
            }));
            return result(lhs, factor(result));
        }

        /**
         * a traversal at point one with a step after its last object ({@link Rec#mult(Rec)})
         */
        static Obj spliced(final Obj traversal, final Obj step) {
            return traversal instanceof MRecSingle node ? single(node.key(), spliced(node.value(), step)) : single(traversal, step);
        }

        /**
         * a traversal's objects in order, its word ({@link Rec#cycles})
         */
        static List<Obj> letters(final Obj traversal) {
            return traversal instanceof MRecSingle step ? Stream.concat(Stream.of(step.key()), letters(step.value()).stream()).toList() : List.of(traversal);
        }

        public static Obj typeToRec(final Obj maybeType, final Supplier<Obj> notType) {
            if (maybeType.isType()) {
                final Type type = maybeType.asType();
                return rec(
                        uri(TID), uri(type.tid()),
                        uri(VID), uri(type.vid()),
                        uri(PRED), !type.hasPredicate() ? noobj() : type.isIsaPredicate() ?
                                rec(uri(CODE), type.predicate(), uri(ARGS), Type.Helper.typePredicateObj(type)) :
                                rec(uri(CODE), type.predicate()),
                        uri(CTOR), type.hasConstructor() ? type.constructor() : noobj());
            }
            return notType.get();
        }

        /**
         * whether a key has a location ({@link fURI#hasLocation()}), which is part of its name (Marko, 2026-12-22):
         * //local is not local, and //1 is a host, never the index 1
         */
        private static boolean located(final Obj key) {
            return key.isUri() && key.uriValue().hasLocation();
        }

        /**
         * AN ADDRESS WITH A LOCATION READS HOP BY HOP (Marko, 2026-12-22): {@code //a//b/c/d/e} is the hop {@code //a},
         * the hop {@code //b} and the data {@code c/d/e} ({@link fURI.Step}), so {@code [//a=>[//b=>[c=>[d=>[e=>6]]]]]},
         * {@code [//a//b=>[c=>[d=>[e=>6]]]]} and {@code [//a=>[//b=>[c/d/e=>6]]]} are one term, each reading 6 there. The
         * keys whose first hop matches the address's read as one rec under that hop, keyed by what follows the hop, and
         * a key that is the hop alone has its value there. The rest of the address is read below them, and the hop alone
         * reads its values and that rec, added as the terms of a read are ({@code [//a=>5,//a/b=>6]>>//a} is
         * {@code {5,[b=>6]}}), a key whose rest is a pattern responding only where nothing else does
         * ({@code [//b/#=>x]>>//b} is x, as {@code [b/#=>x]>>b} is). A hop is a host, never data, so a key with no
         * location matches no address with one. The hop the address names responds first, and a hop that only matches
         * it, a pattern ({@code [//+=>1]>>//a} is 1) or a host without a port ({@code [//h=>1]>>//h:1} is 1), only where
         * that one does not. A pattern is positional, {@code //+} one hop and {@code +} one segment
         * ({@code [//a//b/c=>1,//b//d/e=>2,//x/z=>3]>><//+//+/+>} is {@code {1,2}}, and {@code >><//+/+>} is 3), and the
         * reads of the hops it matches gather apart, where {@code //#} matches every key with a location, as written. A
         * trailing {@code /} reads the relation of the address.
         */
        private static Obj readLocated(final Rec arec, final fURI address, final boolean doAuto) {
            // //# matches every key with a location, whatever follows its host, and reads its value as written, as #
            // reads every key's value and /# every key's of data (Marko, 2026-12-22)
            if (address.hasHost('#') && 0 == address.segmentLength() && !address.hasMachine())
                return objs(arec.jvm().entrySet().stream().filter(e -> located(e.getKey()))
                                    .map(e -> (Obj) autoToggle(arec, e.getValue(), doAuto)));
            final boolean whole = address.isBranch() && !address.hasPattern();
            final fURI.Step at = fURI.Step.of(whole ? address.asNode() : address);
            final Map<fURI, List<Obj>> values = new LinkedHashMap<>();
            final Map<fURI, Map<Obj, Obj>> longer = new LinkedHashMap<>();
            arec.jvm().forEach((k, v) -> {
                if (!located(k))
                    return;
                final fURI.Step step = fURI.Step.of(k.uriValue());
                if (!step.first().bimatches(at.first()))
                    return;
                if (null == step.rest())
                    values.computeIfAbsent(step.first(), first -> new ArrayList<>()).add(v);
                else
                    longer.computeIfAbsent(step.first(), first -> new LinkedHashMap<>()).put(uri(step.rest()), v);
            });
            final List<fURI> hops = Stream.concat(values.keySet().stream(), longer.keySet().stream()).distinct().toList();
            final boolean pattern = at.first().hasPattern();
            final Obj named = pattern ? noobj() : Poly.Helper.added(hops.stream().filter(at.first()::equals)
                    .map(hop -> readHop(arec, at.rest(), values.get(hop), longer.get(hop), doAuto)).toList());
            final Obj read = !named.isNoObj() ? named : objs(hops.stream()
                    .filter(hop -> pattern || !at.first().equals(hop))
                    .flatMap(hop -> readHop(arec, at.rest(), values.get(hop), longer.get(hop), doAuto).stream()));
            return read.isNoObj() ? noobj() : whole ? rel(uri(address.asNode()), read) : read;
        }

        /**
         * what one hop has at the rest of an address: below its values, and in the rec keyed by what follows the hop in
         * its longer keys; with no rest, its values and that rec, where a key whose rest is a pattern responds only if
         * nothing else does
         */
        private static Obj readHop(final Rec arec, final fURI rest, final List<Obj> values, final Map<Obj, Obj> longer,
                                   final boolean doAuto) {
            final List<Obj> reads = new ArrayList<>();
            final Uri below = null == rest ? null : uri(rest);
            if (null != values)
                values.forEach(v -> {
                    if (null == below)
                        reads.add(autoToggle(arec, v, doAuto));
                    else
                        reads.addAll(Poly.Helper.readsBelow(autoToggle(arec, v, doAuto), doAuto ? arec : null,
                                                            poly -> doAuto ? poly.at(below) : poly.atDirect(below)));
                });
            if (null != longer && null != below)
                reads.add(atToggle(rec(longer), below, doAuto));
            if (null != longer && null == below)
                longer.forEach((k, v) -> {
                    if (!k.uriValue().hasPattern())
                        reads.add(rec().at(k, v));
                });
            final Obj read = Poly.Helper.added(reads);
            return !read.isNoObj() || null != below || null == longer ? read
                    : objs(longer.entrySet().stream().filter(e -> e.getKey().uriValue().hasPattern())
                                   .map(e -> (Obj) autoToggle(arec, e.getValue(), doAuto)));
        }

        public static <OBJ extends Obj> OBJ atToggle(final Rec arec, final Obj key, final boolean doAuto) {
            if (!key.isUri())
                return autoToggle(arec, arec.jvm().getOrDefault(key, NoObj.noobj()), doAuto);
            else {
                //if (key.uriValue().isEmpty())
                //   return this.c(c -> c.mult(key.c())).as();
                final fURI keyF = key.uriValue().resolve();
                // an address with a location reads hop by hop (readLocated), and one without reads the keys without
                if (keyF.hasLocation())
                    return (OBJ) readLocated(arec, keyF, doAuto).c(c -> c.mult(key.c()));
                if (keyF.segmentLength() == 0)
                    return (OBJ) noobj();
                final boolean singleSegment = keyF.segmentLength() == 1;
                final fURI node = keyF.asNode();
                final String step = singleSegment ? node.toString() : keyF.path().getFirst();
                Obj result;
                // A plain node key already is the unaddressed uri used for the map lookup.
                final Uri asNode = node == key.uriValue() && key.getClass() == MUri.class && URI_TID.equals(key.tid())
                        && !key.hasVID() && !keyF.isBranch() ? key.asUri() : uri(node);
                final cInt cKey = key.c();
                final boolean isBranch = keyF.isBranch();
                if (step.equals("+") || step.equals("#") || step.equals("/#")) {
                    // a trailing '/' asks for rels at the LAST step only: an earlier step hands its values on, and the
                    // traversal below carries the branch to the step it belongs to (z/+/ is z's entries, not z as a rel). #
                    // matches every key, one with a location among them, where + is one segment of data and /# every key
                    // of data, so neither matches a key with a location (Marko, 2026-12-22: //+ matches one hop and //#
                    // every key with a location, readLocated)
                    final boolean data = !step.equals("#");
                    result = objs(isBranch && singleSegment ?
                                          arec.jvm().entrySet().stream().filter(e -> !data || !located(e.getKey())).map(e -> rel(
                                                          autoToggle(arec, e.getKey(), doAuto),
                                                          autoToggle(arec, e.getValue(), doAuto)))
                                                  .map(o -> o.c(c -> c.mult(cKey))) :
                                          arec.jvm().entrySet().stream().filter(e -> !data || !located(e.getKey()))
                                                  .map(e -> (Obj) autoToggle(arec, e.getValue(), doAuto))
                                                  // a step that hands its values on hands each in the merge's normal form
                                                  // (Poly.Helper.normal); a path key the wildcard would match is not read here
                                                  // (open: [a=>[b=>[x=>1]],a/b=>[y=>2]]>><+/b> is [x=>1], where a/b reads [x=>1,y=>2])
                                                  .map(o -> singleSegment ? o : Poly.Helper.normal(o))
                                                  .map(o -> o.c(c -> c.mult(cKey))));
                } else {
                    // A READ IS LINEAR (Claim 4 of ring-theoretic-distributed-structures.md), and flat, path-keyed and
                    // nested recs are one term (Marko, 2026-11-24: [a/b=>35]>>a is [b=>35]), so an address without a
                    // pattern reads every key it meets, and the reads add as the terms do (Poly.Helper.added): the key it
                    // names; each key it runs through, the rest read below it ([a=>[x=>1],a/b=>[c=>2]]>>(a/b/c) is 2, as
                    // [a/b=>[c=>2]]>>(a/b/c) is); and the keys under it, its subtree, a value among them kept (Marko,
                    // 2026-11-25: [a=>5,a/b=>6]>>a is {5,[b=>6]}). Below a key the rest reads the key's value in the
                    // merge's normal form (Marko, 2026-11-25, "keep the sum"; Poly.Helper.readsBelow), so
                    // [a=>{[b=>[x=>1]],[b=>[y=>2]]}] reads a/b as [x=>1,y=>2], as [a/b/x=>1,a/b/y=>2] does. A trailing
                    // '/' names the relation of the whole read, x/ being x=>*x. A key whose rest past the address is a
                    // pattern is a pattern key ([b/#=>x]>>b is x), and pattern keys answer only when no key answers the
                    // address, so a key that names the address overrides a pattern. An address holding a pattern past its
                    // first segment reads below each key the same way, and its reads gather, as values at the addresses
                    // they match (open: two keys that reach one matched address gather rather than add)
                    final int length = keyF.segmentLength();
                    final boolean whole = isBranch && !keyF.hasPattern();
                    // A key written from a path segment such as field:A is stored as uri("field:A").
                    // Inside x/field:A the same text is one data step and carries no scheme of its own.
                    final Uri literal = keyF.isRelative() && !keyF.hasScheme() && step.indexOf(':') >= 0 ? uri(step) : null;
                    final Obj named = null != literal && singleSegment && !arec.jvm().containsKey(asNode)
                            ? arec.jvm().get(literal) : arec.jvm().get(asNode);
                    final Obj direct = null == named ? noobj() : isBranch && !whole
                            ? rel(asNode, autoToggle(arec, named, doAuto)) : autoToggle(arec, named, doAuto);
                    class FieldReads {
                        List<Obj> reads;
                        List<Space.IdObj> under;

                        List<Obj> reads() {
                            if (null == reads) {
                                reads = new ArrayList<>();
                                if (null != named) reads.add(direct);
                            }
                            return reads;
                        }

                        void accept(final Obj k, final Obj v) {
                            // a key is read only where it can meet the address, so the usual rec, its keys and its address of
                            // one segment each and its values monos, is a loop of field reads (the resolver reads recs so)
                            if (!k.isUri() || k.uriValue().segmentLength() == length)
                                return;
                            final fURI kF = k.uriValue();
                            // a key's location is part of its name, so an address with none meets no key with one: local
                            // runs through no //local and reads nothing below //local/local
                            if (kF.hasLocation())
                                return;
                            if (kF.segmentLength() < length && (v.isPolyStruct() || v.isObjs() || v.isObjCall()) && (k.equals(literal) || Space.Helper.runsThrough(kF, keyF))) {
                                // the raw toggle runs the whole path: atDirect stays raw below the key, as on a flat key
                                final Uri rest = uri(isBranch && !whole ? keyF.pretract(kF.segmentLength()).asBranch() : keyF.pretract(kF.segmentLength()).asNode());
                                reads().addAll(Poly.Helper.readsBelow(autoToggle(arec, v, doAuto), doAuto ? arec : null,
                                                                    poly -> doAuto ? poly.at(rest) : poly.atDirect(rest)));
                            } else if (kF.segmentLength() > length && Space.Helper.runsThrough(keyF, kF) && !kF.pretract(length).hasPattern()) {
                                if (null == under) under = new ArrayList<>();
                                under.add(new Space.IdObj(kF.pretract(length), v));
                            }
                        }
                    }
                    final FieldReads fields = new FieldReads();
                    arec.jvm().forEach(fields::accept);
                    if (null != fields.under) {
                        final Obj subtree = Space.Helper.sum(fields.under);
                        fields.reads().add(isBranch && !whole ? rel(asNode, subtree) : subtree);
                    }
                    final List<Obj> reads = fields.reads;
                    final Obj sum = null == reads ? (keyF.hasPattern() ? objs(direct.stream()) : direct)
                            : keyF.hasPattern() ? objs(reads.stream().flatMap(Obj::stream)) : Poly.Helper.added(reads);
                    // a sum whose terms cancel answered the address; only an address no key answers falls to the patterns
                    // (a key with a location matches no address without one, even through a host pattern: [//#=>1]>>a and
                    // [//+/x=>1]>></x> are noobj, where a.test(//#) and /x.test(//+/x) are true)
                    if (sum.isNoObj() && (null == reads ? direct.isNoObj() : reads.stream().allMatch(Obj::isNoObj)))
                        return (OBJ) objs(arec.jvm().entrySet()
                                                  .stream()
                                                  .filter(kv -> kv.getKey().isUri() && !kv.getKey().uriValue().hasLocation())
                                                  .filter(kv -> kv.getKey().uriValue().bimatches(node))
                                                  .map(kv -> isBranch ? rel(
                                                          kv.getKey(), autoToggle(arec, kv.getValue(), doAuto)) :
                                                          autoToggle(arec, kv.getValue(), doAuto)));
                    return (OBJ) (whole ? rel(asNode, sum) : sum).c(c -> c.mult(cKey));
                }
                /// ///////////////////////////////////////////////////////////////////////////////////////////////////////
                if (singleSegment) {
                    // Each wildcard match already carries the selector coefficient.
                    return result.as();
                } else {
                    final fURI nextKey = isBranch ? keyF.pretract(1).asBranch() : keyF.pretract(1);
                    // the raw toggle runs the whole path: atDirect stays raw past the first hop, as on a flat key
                    return (OBJ) objs(IteratorUtil.stream(result.iterator()).filter(Obj::isPolyStruct).map(o -> o.<Poly<?, ?>>as())
                                              .map(r -> Poly.Helper.readBelow(doAuto ? arec : null, r,
                                                                              child -> doAuto ? child.at(uri(nextKey)) : child.atDirect(uri(nextKey)))));
                }
            }
        }

        public static Map<Obj, Obj> cleanMap(final Map<Obj, Obj> jvm) {
            if (jvm.isEmpty())
                return jvm;
            try {
                jvm.remove(noobj());
                jvm.entrySet().stream().filter(e -> e.getValue() == null || e.getValue().isNoObj()).map(Map.Entry::getKey).toList().forEach(jvm::remove);
            } catch (final UnsupportedOperationException e) {
                LOG.error("underlying jvm object is immutable: %s %s", jvm.getClass().getName().toLowerCase(), jvm);
            }
            return jvm;
        }

        public static Rec stripNone(final Rec rec) {
            rec.recValue().entrySet().stream().filter(e -> e.getValue().isNone()).toList().forEach(e -> rec.jvm().remove(e.getKey()));
            return rec;
        }

        /**
         * a step into an anchored rec is anchored at its key's address
         * ({@link Space.Helper#anchorRead(Obj, Obj, Obj)}): {@code @x>>a} is {@code @x/a}
         */
        public static Obj rshiftRec(final Rec lhs, final Obj arg) {
            if (arg.isNoObj() || (arg.isUri() && arg.c().isOne() && HASH_FURI.equals(arg.uriValue())))
                return objs(lhs.elements().map(entry -> Space.Helper.anchorRead(entry.second(), lhs, entry.first())));
            return objs(arg.stream().map(key -> {
                // Uri lookup handles selector points itself. A bulked scalar repeats an ordinary lookup
                // when its exact written form names no stored key.
                final cInt point = key.tid().p();
                if (!key.isUri() && !point.isOne() && !lhs.jvm().containsKey(key))
                    return lhs.at(key.p(cInt.ONE())).c(c -> c.mult(point));
                return Space.Helper.anchorRead(lhs.at(key), lhs, key);
            }));
        }

        /**
         * THE KEYS OF A REC, EACH AS MANY AS THE MONOMIALS IT HEADS (Marko, 2026-12-18: [a=>{1,2,3,4}].<< is {4}a): the
         * count on a row's values moves onto its key with the row's own point, as {c}[x=>y] = [{c}x=>y], so the keys
         * count as the values do ([a=>{1,2},b=>2] has the keys {{2}a,b} and the values {1,{2}2}), and the keys of every
         * value answer as a lookup of every value does.
         */
        public static Obj keys(final Rec rec) {
            return objs(rec.elements().flatMap(row -> row.second().stream()
                    .<Obj>map(value -> row.firstDirect().c(c -> c.mult(value.c())))));
        }

        /**
         * An explicit value selects through the converse. With no selector or with #, enumerate the keys, each as many as
         * the values it heads ({@link #keys}), as the lookup of every value answers them. A uri selects, among the traversals the lookup's
         * converse lists ({@link #letterConverse}), those whose end it bimatches, its dot segments folded, never an
         * address (Marko, 2026-12-15): {@code *<::instset/redirect>.<</m/inst} is {@code inst}, the small uri of that big uri
         * alone, and {@code .<</m/inst/+} the small uris of the big uris one segment below it. A relative path traversals back reversed, so
         * {@code [a=>b/c].<<b/c} is {@code a} and {@code [a/b=>c].<<c} is {@code b/a}, while the span -1 lists no such
         * traversal, since the join meets a relative path by its prefix. A bare + or # reads every value, and a trailing /
         * the relation of the read, by address as >> reads the converse. A traversal the converse cannot list, through code,
         * a type, a poly or a pattern, fails the lookup whatever the selector.
         */
        public static Obj lshiftRec(final Rec lhs, final Obj arg) {
            if (arg.isNoObj() || (arg.isUri() && arg.c().isOne() && HASH_FURI.equals(arg.uriValue())))
                return keys(lhs);
            final Rec back = conv(lhs, Helper::letterConverse);
            return objs(arg.stream().map(value -> {
                if (!value.isUri() || value.uriValue().isBranch() || HASH_FURI.equals(value.uriValue()) || PLUS_FURI.equals(value.uriValue()))
                    return rshiftRec(back, value);
                final fURI selector = value.uriValue().resolve();
                // a key of the lookup's converse is an end moved by letterConverse, so moved again it is the end, its
                // dot segments folded as the selector's are
                return objs(back.elements()
                                    .filter(row -> row.firstDirect().isUri()
                                            && letterConverse(row.firstDirect()).uriValue().bimatches(selector))
                                    .flatMap(row -> row.secondDirect().stream())).c(c -> c.mult(value.c()));
            }));
        }

        /**
         * The Universal Structural Projection logic for Records.
         *
         * @param lhs      The target record to be projected.
         * @param rulesRec The la-palette projector (a rec of predicate -> transformation/constraint).
         * @param verify   If true, operates in 'where' mode (strict validation).
         *                 If false, operates in 'select' mode (structural mutation).
         * @return A map containing the results of the projection. In verify mode,
         * this is primarily used for internal state; the real result is either
         * success or a ProjectionFailureException.
         * @throws ProjectionFailureException if verification fails or a transformation errors.
         */
        public static Map<Obj, Obj> project(final Rec lhs, final Rec rulesRec, boolean verify) {
            if (rulesRec.isNoObj()) {
                if (verify) throw ProjectionFailureException.instance();
                return mutableMap();
            }
            if (verify) {
                for (final Map.Entry<Obj, Obj> entry : rulesRec.recValue().entrySet()) {
                    if (entry.getKey().isUri()) {
                        final Obj foundValue = lhs.at(entry.getKey());
                        if (foundValue.isNoObj() || !foundValue.test(entry.getValue()))
                            throw ProjectionFailureException.instance();
                    }
                }
            }
            final Map<Obj, Obj> result = mutableMap();
            for (final Rel rel : lhs.elements().toList()) {
                for (final Map.Entry<Obj, Obj> entry : rulesRec.recValue().entrySet()) {
                    final Obj predicate = entry.getKey();
                    final Obj transformOrConstrain = entry.getValue();
                    if (predicate.test(rel.first())) {
                        if (verify) {
                            if (transformOrConstrain.isRec() && rel.second().isRec()) {
                                project(rel.second().asRec(), transformOrConstrain.asRec(), true);
                            } else if (!rel.second().test(transformOrConstrain))
                                throw ProjectionFailureException.instance();
                        } else {
                            if (transformOrConstrain.isRec() && rel.second().isRec()) {
                                result.put(rel.first(), rec(project(rel.second().asRec(), transformOrConstrain.asRec(), false)));
                            } else {
                                final Obj transformedValue = transformOrConstrain.apply(rel.second());
                                if (!transformedValue.isNothing())
                                    result.put(rel.first(), transformedValue);
                            }
                        }
                        break;
                    } else if (predicate.isUri()) {
                        final Obj newValue = lhs.at(predicate);
                        if (!newValue.isNoObj()) {
                            if (verify) {
                                if (!newValue.test(transformOrConstrain))
                                    throw ProjectionFailureException.instance();
                            } else {
                                if (transformOrConstrain.isRec() && rel.second().isRec()) {
                                    result.put(rel.first(), rec(project(rel.second().asRec(), transformOrConstrain.asRec(), false)));
                                } else {
                                    final Obj transformedValue = transformOrConstrain.apply(newValue);
                                    if (!transformedValue.isNothing())
                                        result.put(predicate, transformedValue);
                                }
                            }
                        }
                    }
                }
            }
            // In verify mode, if we reached this point without throwing an exception, the profile is satisfied.
            return result;
        }
    }

}
