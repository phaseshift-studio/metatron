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

import static studio.phaseshift.metatron.Tokens.ALL_STAR;
import static studio.phaseshift.metatron.Tokens.ANY_TID;
import static studio.phaseshift.metatron.Tokens.PROTO;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Objs;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

public class MObjs implements Objs, AutoCloseable {

    private fURI vid;
    private fURI tid;
    private cInt internalC = null;
    private List<Obj> jvm;

    protected MObjs(final List<Obj> jvm) {
        this(jvm, ALL_STAR, null);
    }

    protected MObjs(final List<Obj> jvm, final fURI tid, final fURI vid) {
        this.jvm = flatten(jvm);
        this.vid = vid;
        this.tid = tid;
        if (null != vid) Machine.write(vid, this);
    }

    /**
     * A STREAM CLOSES AS ITS MEMBERS DO (Marko, 2026-11-21): a stream at an address is each of its objs there, so
     * closing it closes each member, once -- every member, though one fails: the address the stream was at may be
     * gone already, and a member left open would stay open. The first failure is thrown after, the rest suppressed in it.
     */
    @Override
    public void close() {
        final List<RuntimeException> failures = new ArrayList<>();
        this.jvm.forEach(member -> {
            try {
                CommonUtil.close(member);
            } catch (final RuntimeException e) {
                failures.add(e);
            }
        });
        if (!failures.isEmpty()) {
            failures.subList(1, failures.size()).forEach(failures.getFirst()::addSuppressed);
            throw failures.getFirst();
        }
    }

    @Override
    public boolean isNoObj() {
        return this.jvm.isEmpty();
    }

    private MObjs computeC() {
        if (null == internalC) {
            this.internalC = cInt.ZERO();
            for (final Obj o : this.jvm) {
                this.internalC = this.internalC.plus(o.c());
            }
        }
        return this;
    }

    /**
     * FLATTEN THE NESTING, THEN COUNT WHAT THE BAG HOLDS. Accumulating the coefficient while DESCENDING the nest
     * let a nested objs's total overwrite the enclosing one — the recursion shares this object's accumulator — so
     * {@code {true,false,{1,0},{-100,12.35,-12.35}}} (seven objects) reported {@code c()} = 3, the size of its last
     * nested group. The sum is taken over the FLATTENED members instead: that is what the bag contains, it is what
     * {@code attemptBulk} and {@code take} preserve, and it is the multiplicity the bag's type must carry
     * ({@code Obj.c()} IS {@code tid().c()}) or the type it derives from itself rejects it.
     */
    private List<Obj> flatten(final List<Obj> list) {
        final List<Obj> flat = new ArrayList<>();
        collect(list, flat);
        this.internalC = cInt.ZERO();
        for (final Obj o : flat) this.internalC = this.internalC.plus(o.c());
        return flat;
    }

    /**
     * One level of the flattening traversal: a member that is itself an objs contributes its own members, not its
     * coefficient — the count is summed once, from the flattened result.
     */
    private static void collect(final List<Obj> list, final List<Obj> flat) {
        for (final Obj o : list) {
            if (o.isNoObj()) continue;
            if (o.isObjs()) collect((List<Obj>) o.objsValue(), flat);
            else flat.add(o);
        }
    }

    /* public Obj done() {
        return this.attemptBulk().tryToShrink();
    }*/

    private MObjs attemptBulk() {
        final Map<Obj, cInt> bulk = this.bulk();
        this.jvm.clear();
        bulk.forEach((obj, count) -> this.jvm.add(member(obj, count)));
        return this;
    }

    /**
     * WHAT THE BAG BULKS TO, READ WITHOUT WRITING IT: each member at coefficient one, keyed to the count its copies sum
     * to. {@link #attemptBulk} lays the bag out as this bulk and {@link #equals} compares it, so the two judge one bulk.
     */
    private Map<Obj, cInt> bulk() {
        final Map<Obj, cInt> bulk = new LinkedHashMap<>();
        // A SPAN IS PART OF THE OBJ ({s}inst{p}, Marko 2026-11-10): a spanned obj bulks by its point p and keeps its
        // span. c(one) folds a span into the point and drops it, so {?}plus(2) bulked with plus(2)
        for (final Obj o : this.jvm) {
            final boolean spanned = !o.tid().s().isOne();
            bulk.merge(
                    spanned ? o.p(cInt.ONE()) : o.c(studio.phaseshift.metatron.furi.C::one),
                    spanned ? o.tid().p() : o.c(),
                    cInt::plus);
        }
        // COPIES THAT CANCEL ARE GONE: zero copies of an obj is noobj, the ring's zero, and noobj is no member of a
        // stream (Marko, 2026-11-22) -- {2,[a,b,c]} with {-1}2 is [a,b,c], never {[a,b,c],noobj}
        bulk.values().removeIf(cInt::isZero);
        return bulk;
    }

    /**
     * one member of a bulk: the obj at its count, a spanned obj at its point
     */
    private static Obj member(final Obj obj, final cInt count) {
        return obj.tid().s().isOne() ? obj.c(count) : obj.p(count);
    }

    /**
     * a bulk of one member or none as the obj it is, as {@link #tryToShrink} answers a bulked bag
     */
    private static Obj shrink(final Map<Obj, cInt> bulk) {
        if (bulk.isEmpty()) return noobj();
        final Map.Entry<Obj, cInt> only = bulk.entrySet().iterator().next();
        return member(only.getKey(), only.getValue());
    }

    private Obj tryToShrink() {
        if (this.jvm.isEmpty()) return noobj();
        if (1 == this.jvm.size()) return this.jvm.getFirst();
        return this;
    }

    public static Objs objs0() {
        return new MObjs(new ArrayList<>(), ALL_STAR, null); // a noobj that can be appended
    }

    public static Obj objs(final Obj... objs) {
        return objs(new ArrayList<Obj>(List.of(objs)));
    }

    public static Obj objs(final Iterable<Obj> objs) {
        return objs(objs.iterator());
    }

    public static Obj objs(final Iterator<Obj> objs) {
        if (!objs.hasNext()) return noobj();
        final Obj o = objs.next();
        if (!objs.hasNext()) return o;
        else {
            final List<Obj> temp = new ArrayList<>();
            temp.add(o);
            IteratorUtil.fill(objs, temp);
            return new MObjs(temp, ALL_STAR, null).attemptBulk().tryToShrink();
        }
    }

    public static Obj objs(final List<Obj> objs) {
        return objs(objs, ALL_STAR, null);
    }

    public static Obj objs(final List<Obj> objs, final fURI tid, final fURI vid) {
        if (objs.isEmpty()) return noobj();
        if (objs.size() == 1) return objs.getFirst();
        final fURI newTID = fURI.Helper.sum(objs.stream().map(Obj::tid));
        // A BAG IS SIGNED (Marko, 2026-12-04: neg is {-1}<={1}): a difference can leave a point no #{*} holds,
        // {{-2}1,2}, so a bag its tid does not hold takes any sign, #{**}
        final fURI bigTID = newTID.test(tid.big()) ? tid.big() : ANY_TID.big();
        if (!newTID.test(bigTID)) throw MTronException.of("tid does not match objs tid: %s != %s", bigTID, newTID);
        return new MObjs(objs, bigTID, vid).attemptBulk().tryToShrink();
    }

    public static Obj objs(final Stream<Obj> objs) {
        return objs(objs.iterator());
    }

    @Override
    public Obj resolve(final Obj obj) {
        // A BAG'S MEMBERS ARE ITS DATA (2026-12-28): resolving a bag binds none of them, as resolving a rec binds none of
        // its values. A call's literal argument is resolved while the call compiles, so once this kept what its members
        // resolved to, a bag written as a value, {[cb=>0,cc=>2],plus([cb=>plus(1)])} (AbstractSpaceTest M48), was stored
        // with its plus bound to rec's contract
        return this.clone(this.jvm, ALL_STAR, this.vid);
    }

    @Override
    public Obj append(final Obj obj) {
        if (obj.isNoObj()) return this;
        // A STREAM OF UNKNOWN COUNT ({*}, a LazyObjs) is drained into the bag, counted by what it hands over
        if (obj instanceof Objs && this != obj && null == obj.c().max()) {
            obj.iterator().forEachRemaining(this::append);
            return tryToShrink();
        }
        this.internalC = this.computeC().internalC.plus(obj.c());
        if (obj instanceof Objs) {
            if (this != obj) IteratorUtil.fill(((Iterable<Obj>) obj.jvm()).iterator(), this.jvm);
        } else {
            this.jvm.add(obj);
        }
        return tryToShrink();
    }

    @Override
    public cInt uniqueC() {
        /*Map<Obj, cInt> map = new LinkedHashMap<>();
        this.jvm.stream().map(x -> Tuple.Pair.with(x.c(cInt.ONE()), x.c())).filter(x -> !x.get1().isZero()).forEach(x -> map.compute(x.get0(), (k, v) -> v == null ? x.get1() : v.plus(x.get1())));
        this.jvm.clear();
        map.forEach((k, v) -> this.jvm.add(k.c(v)));*/
        attemptBulk();
        return cInt.of(this.jvm.size());
    }

    @Override
    public Iterable<Obj> jvm() {
        return this.jvm;
    }

    @Override
    public cInt c() {
        return this.computeC().internalC;
        //   return this.jvm.stream().map(Obj::c).reduce(cInt.ZERO(), cInt::plus);
    }

    /**
     * COPY ON WRITE: a coefficient change is a new bag, never an edit of this one. This bag may be held elsewhere — a
     * rec value read through its rel, a stored value, a parsed code's literal, or the processor's lhs, whose total
     * {@code Processor.invoke} multiplies the result by after compressing it with {@code c(one)} — so its members and its
     * cached total stay as they are. A change that changes no member is this bag (no allocation); otherwise the new bag
     * counts its own total and keeps this bag's vid WITHOUT the write the constructor makes when handed one.
     * <p>
     * The bag's other edits stay in place, as they must: {@code append} accumulates, {@code take} consumes (the
     * processor's split re-queues the remainder; a take of every copy is the bag itself), and {@code attemptBulk}
     * reorganizes.
     */
    @Override
    public Obj c(final Function<cInt, cInt> func) {
        final List<Obj> members =
                this.jvm.stream().map(obj -> obj.c(func)).collect(Collectors.toCollection(ArrayList::new));
        if (IntStream.range(0, members.size()).allMatch(i -> members.get(i) == this.jvm.get(i)))
            return this.tryToShrink();
        final MObjs copy = new MObjs(members, this.tid, null);
        copy.vid = this.vid;
        return copy.tryToShrink();
    }

    @Override
    public Obj take() {
        final Obj temp = this.jvm.isEmpty() ? null : this.jvm.removeFirst();
        this.internalC = temp == null ? cInt.ZERO() : this.computeC().internalC.minus(temp.c());
        return temp;
    }

    @Override
    public Tuple.Pair<Obj, Obj> take(final cInt c) {
        boolean isNegative = c.lt(cInt.ZERO());
        final cInt abs = c.abs();
        if (abs.isZero()) return Tuple.Pair.with(noobj(), this);
        // A TAKE OF EVERY COPY IS THE BAG ITSELF, ITS COUNT WITH IT: zeroed here as a partial take zeroes what it takes
        // away, the count was the head's, so the last page the processor's split takes of a bag counted {0}, and a span
        // over a dom of {2} refused it ({1,2,3,4,5,6}.{0,1}inst?int<=int{2}(){ sum() } never answered 11)
        if (abs.isMaybeSome() || Objects.equals(abs.max(), this.c().max())) return Tuple.Pair.with(this, noobj());
        final List<Obj> retrieved = new ArrayList<>();
        final List<Obj> remaining = new ArrayList<>();
        cInt total = cInt.ZERO();
        this.internalC = cInt.ZERO();
        for (Obj entry : (isNegative ? this.jvm.reversed() : this.jvm)) {
            // what the take has left: a range once it took a range of copies, and never less than none
            final cInt toTake = abs.minus(total);
            if (null == toTake.max() || toTake.max() > 0L) {
                // a member is taken as one obj is (Obj.take), so a range of copies is never set to the count
                final Tuple.Pair<Obj, Obj> split =
                        entry.take(cInt.of(null == toTake.min() ? 0L : Math.max(0L, toTake.min()), toTake.max()));
                if (!split.get0().isNoObj()) {
                    retrieved.add(split.get0());
                    total = total.plus(split.get0().c());
                }
                if (!split.get1().isNoObj()) {
                    this.internalC = this.internalC.plus(split.get1().c());
                    remaining.add(split.get1());
                }
            } else {
                this.internalC = this.internalC.plus(entry.c());
                remaining.add(entry);
            }
        }
        this.jvm = isNegative ? remaining.reversed() : remaining;
        return Tuple.Pair.with(objs(retrieved), objs(remaining));
    }

    @Override
    public Stream<Obj> stream() {
        return this.jvm.stream();
    }

    @Override
    public Iterator<Obj> iterator() {
        return this.jvm.iterator();
    }

    /**
     * A BAG'S TYPE IS THE UNION OF ITS MEMBERS' TYPES, AT THE BAG'S OWN MULTIPLICITY. The fold factors differing
     * paths into a branch segment and — since a factored branch already encodes the union there — leaves the
     * overall coefficient at ONE, while {@link #c()} is the count the bag itself holds (the sum of its members').
     * Without it the objs can not satisfy the type it was just derived from: {@code {[a,b,c],a,b,c}} typed as
     * {@code {lst,uri,uri,uri}} is four objects, and the range/domain and type-predicate assertions judge the value
     * against exactly this type — nominally, by name, so an uncounted name loses to the counted one the seed carries
     * ({4} within {1}) and the value is reported as "not a {lst,uri,uri,uri}{4}::T". A single-path fold is
     * unaffected: it has already summed the count ({a,b,c} is {@code str{3}}), and {@code fURI.c} is the identity
     * when the coefficient already matches.
     */
    @Override
    public fURI tid() {
        /* if (null == this.tid || ALL_STAR == this.tid) {
            List<Type> types = this.jvm.stream().map(o -> o.isType() ? o.asType() : o.type()).toList();
            final Type lcd = Type.Helper.findLCD(types);
            this.tid = lcd.vid();
        }*/
        // TODO: messes up at reduction instructions
        // A BAG IS NO LITERAL NOT YET CONSTRUCTED (Marko, 2026-12-26): its tid sums its members', without the mark one
        // of them may have (Tokens.PROTO), as a poly never takes its members' mark
        try {
            return fURI.Helper.sum(this.jvm.stream().map(Obj::tid)).c(this.c()).removeQ(PROTO);
        } catch (final Exception e) {
            return fURI.Helper.sum(this.jvm.stream().map(Obj::tid)).c(this.c()).removeQ(PROTO);
        }
        //  return this.tid;
    }

    @Override
    public Obj vid(final fURI vid) {
        final MObjs temp = new MObjs(new ArrayList<Obj>(this.jvm), this.tid, vid);
        return temp.tryToShrink();
    }

    @Override
    public fURI vid() {
        return this.vid;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Obj clone(final Object jvm, final fURI tid, final fURI vid) {
        // A CLONE HOLDS THE MEMBERS IT IS GIVEN (review, 2026-12-28): resolve() hands it the members it resolved, and
        // jvm(members) the members that replace the bag's. Cloned from the bag's own members whatever it was given, a
        // bag resolved was the bag unresolved.
        // A BAG OF ONE IS ITS MEMBER, AND THE MEMBER KEEPS ITS OWN ADDRESS: objs() collapses the bag to its member, so a
        // clone that names no vid (resolve() hands on the bag's own, and a gathered bag has none) leaves the member's
        // vid where it is, as vid(null) does. Given the bag's absent vid, a counted vertex a cut gathered alone was
        // received at its peer with no address, and both() traversed nothing from it
        final Obj bag = objs(IteratorUtil.list(((Iterable<Obj>) jvm).iterator()));
        return null == vid ? bag : bag.vid(vid);
    }

    @Override
    public String toString() {
        return Helper.objToString(this);
    }

    /**
     * THE HASH IS THE LAYOUT'S, NOT THE BULK'S (open, 2026-12-08). {@link #equals} compares what a bag bulks to, but
     * this hashes the list as laid out, its size and vid. So these equal pairs hash apart: bags laid out differently
     * ({1,1,2} and {int{2}::1,2}), equal bags with different vids, a bag that bulks to one member and that member, and
     * a bag whose copies cancel and noobj. A hashed collection holding the one misses the other. {@code dedup} is
     * Stream.distinct(), hash then equals, so two equal recs whose bags are laid out differently both survive it, and a
     * bag a HashSet holds is lost once {@link #uniqueC} compacts it. It rarely bites: every {@code objs(...)} factory
     * bulks at creation, so most bags share a layout. Only a bag built by {@link #append} (a barrier's slice, Rec.at
     * appending to a held bag) or compacted by uniqueC differs.
     * <p>
     * Hashing the bulk would close it: noobj's hash for an empty bulk, the member's for a bulk of one, the bulk map's
     * otherwise, with no vid, as equals reads none. The cost is O(n) and a map allocation per hash, against O(1) now,
     * paid wherever a bag or a poly holding one is hashed (distinct, hash keys, memo keys). A hash cached as
     * {@code internalC} is, reset by append, take and self, would make it O(1) again, at the price of state that every
     * new mutator must reset. Either way {@code member.equals(bag)} stays false, so a member key never finds a bag, and
     * any hashed collection holding bags would iterate in a new order.
     */
    @Override
    public int hashCode() {
        return this.isNoObj() ? noobj().hashCode() : Objects.hash(this.jvm.size(), this.vid);
    }

    /**
     * EQUALITY READS THE BULK, IT NEVER WRITES IT (2026-12-08): two bags are equal when they bulk to the same members at
     * the same counts, in any order ({@link #bulk}), and a bag that bulks to one member or none compares as that member
     * or noobj. Bulking both bags in place to compare them cleared and refilled their lists, so a comparison ended every
     * traversal over either bag -- a variable-stack merge comparing a rec that held the bag {@link Objs#autoResolve} was
     * traversing threw ConcurrentModificationException on one thread (dckrSpaceTest.testNetworkGraphLinks) -- and changed
     * the hashCode of a bag a hashed collection held.
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) return true;
        if (!(other instanceof Obj that)) return false;
        // zero members is the one zero: equal to any zero-coefficient obj, no bulking needed
        if (this.isNoObj() && that.isNoObj()) return true;
        final Map<Obj, cInt> bulk = this.bulk();
        if (that instanceof MObjs thatBag) {
            final Map<Obj, cInt> thatBulk = thatBag.bulk();
            if (bulk.size() > 1 && thatBulk.size() > 1) return bulk.equals(thatBulk);
            return (thatBulk.size() > 1 ? that : shrink(thatBulk)).equals(bulk.size() > 1 ? this : shrink(bulk));
        }
        return that.equals(bulk.size() > 1 ? this : shrink(bulk));
    }

    @Override
    public Objs clone() {
        return (Objs) this.clone(this.jvm, this.tid, this.vid);
    }

    @Override
    public Objs self(final Object jvm, final fURI tid, final fURI vid) {
        this.jvm = (List<Obj>) jvm;
        this.tid = tid;
        this.vid = vid;
        return this;
    }
}
