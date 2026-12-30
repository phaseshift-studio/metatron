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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Objs;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static studio.phaseshift.metatron.Tokens.ALL_STAR;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

/**
 * A STREAM READ AS IT IS TAKEN (Marko, 2026-12-17): a bag whose members come from an iterator, each handed out once and
 * dropped, so a read holds no more than the members in hand. A {@code .mtron} file whose top level is a bag reads as one
 * (fsSpace). Its count is unknown, {@code {*}}, so the processor takes it from its front a dom's most at a time, as it
 * pages any bag, and a gather drains it. It bulks nothing: a member read bulked keeps its count. It is consumed as it is
 * taken, so it has no value to compare: equals is identity and the hash Java's. A member its source could not read is a
 * caught fail in its place. Every view of one stream (a clone, a resolved or recounted copy) reads on from where the
 * stream was taken. A STREAM CLOSES ITS SOURCE (2026-12-18), a cursor a read holds open: once it is spent, or when what
 * reads it stops early ({@link #close}), as take(n) does at its count and the processor does to what a stopped run left.
 */
public final class LazyObjs implements Objs, AutoCloseable {

    /** Skip one unit member that autoResolve leaves unchanged. On false the next member is still unread. */
    public interface Cursor extends Iterator<Obj> {
        boolean skip();
    }

    /**
     * the members to come, shared by every view of the stream, with what was read ahead to tell the stream's end or
     * put back by a take that cut a bulked member
     */
    private static final class Members implements Iterator<Obj> {
        private final Iterator<Obj> source;
        private final Cursor cursor;
        private final AutoCloseable closer;
        private final Deque<Obj> ahead = new ArrayDeque<>();
        private boolean closed;
        private boolean broken;

        private Members(final Iterator<Obj> source) {
            this(source, null);
        }

        private Members(final Iterator<Obj> source, final AutoCloseable closer) {
            this(source, closer, source instanceof final Cursor cursor ? cursor : null);
        }

        private Members(final Iterator<Obj> source, final AutoCloseable closer, final Cursor cursor) {
            this.source = source;
            this.closer = closer;
            this.cursor = cursor;
        }

        /**
         * A SOURCE THAT THROWS IS READ NO FURTHER (2026-12-18): what it could not read is a caught fail in its place, the
         * stream's last member, as a stream is read where what takes it runs, past the reach of the read's own fail
         */
        @Override
        public boolean hasNext() {
            while (!this.closed && !this.broken && this.ahead.isEmpty()) {
                try {
                    if (!this.source.hasNext())
                        break;
                    final Obj next = this.source.next();
                    if (null != next && !next.isNoObj())
                        this.ahead.add(next);
                } catch (final RuntimeException e) {
                    this.broken = true;
                    this.ahead.add(MFail.fail(e, "the stream's source failed").caught());
                }
            }
            if (this.ahead.isEmpty())
                this.close();
            return !this.ahead.isEmpty();
        }

        /** the source closed once, spent or left: what was read ahead is dropped with it */
        private void close() {
            if (this.closed)
                return;
            this.closed = true;
            this.ahead.clear();
            if (null != this.closer) {
                try {
                    this.closer.close();
                } catch (final Exception e) {
                    throw MTronException.of(e, "the stream's source did not close");
                }
            }
        }

        @Override
        public Obj next() {
            if (!this.hasNext())
                throw new NoSuchElementException("the stream is spent");
            return this.ahead.removeFirst();
        }

        private boolean skip() {
            if (this.closed || this.cursor == null) return false;
            if (!this.ahead.isEmpty()) {
                final Obj next = this.ahead.getFirst();
                if (!Obj.Helper.copies(next).isOne() || next.isAuto() || next.isInst()) return false;
                this.ahead.removeFirst();
                return true;
            }
            return !this.broken && this.cursor.skip();
        }

        /**
         * each member mapped as it is taken: a member the function fails on is a caught fail in its place, and the
         * stream reads on
         */
        private Members map(final UnaryOperator<Obj> function, final boolean preservesCount) {
            final Cursor mapped = new Cursor() {
                @Override
                public boolean skip() {
                    return Members.this.skip();
                }

                @Override
                public boolean hasNext() {
                    return Members.this.hasNext();
                }

                @Override
                public Obj next() {
                    final Obj member = Members.this.next();
                    try {
                        return function.apply(member);
                    } catch (final RuntimeException e) {
                        return MFail.fail(e, "unable to take %s", member).caught();
                    }
                }
            };
            return new Members(mapped, Members.this::close, preservesCount && this.cursor != null ? mapped : null);
        }
    }

    private Members members;
    private fURI tid;
    private fURI vid;

    private LazyObjs(final Members members, final fURI tid, final fURI vid) {
        this.members = members;
        this.tid = tid;
        this.vid = vid;
    }

    /**
     * The stream of what the iterator hands over: nothing is noobj, and one member is that member, as a bag of one is.
     */
    public static Obj lazyObjs(final Iterator<Obj> source) {
        return lazyObjs(source, null);
    }

    /**
     * The stream of what the iterator hands over, the closer run once the stream is spent or closed: an open cursor's
     * close. Nothing, or one member, is spent at once, so its source is closed before it is answered.
     */
    public static Obj lazyObjs(final Iterator<Obj> source, final AutoCloseable closer) {
        final Members members = new Members(source, closer);
        if (!members.hasNext())
            return noobj();
        final Obj first = members.next();
        if (!members.hasNext())
            return first;
        members.ahead.addFirst(first);
        return new LazyObjs(members, ALL_STAR, null);
    }

    private LazyObjs view(final Members members) {
        return new LazyObjs(members, this.tid, this.vid);
    }

    /**
     * each member mapped as it is taken: a view of the stream, read on from where it was taken, as a recount or a
     * resolve is
     */
    public LazyObjs map(final UnaryOperator<Obj> function) {
        return this.view(this.members.map(function, false));
    }

    /** Only for a transformation such as detaching an address that leaves every member's count intact. */
    public LazyObjs mapPreservingCount(final UnaryOperator<Obj> function) {
        return this.view(this.members.map(function, true));
    }

    /** Advance over the unit members the cursor can identify without reading their values. */
    public long skip(final long limit) {
        long skipped = 0;
        while (skipped < limit && this.members.skip()) skipped++;
        return skipped;
    }

    /**
     * STOP READING (2026-12-18): the source is closed and what was not read is dropped, so the stream answers nothing
     * more. Every view of the stream is closed with it.
     */
    @Override
    public void close() {
        this.members.close();
    }

    @Override
    public boolean isNoObj() {
        return !this.members.hasNext();
    }

    /**
     * A STREAM'S COUNT IS UNKNOWN, {@code {*}}, until it is spent: what reads it takes a page at a time
     * (BasicSwarmComputer.split), and a gather drains it.
     */
    @Override
    public cInt c() {
        return cInt.MAYBESOME();
    }

    @Override
    public cInt uniqueC() {
        return cInt.MAYBESOME();
    }

    /**
     * a count on the stream counts each member as it is taken
     */
    @Override
    public Obj c(final Function<cInt, cInt> func) {
        return this.map(member -> member.c(func));
    }

    @Override
    public Obj take() {
        return this.members.hasNext() ? this.members.next() : noobj();
    }

    /**
     * TAKEN FROM ITS FRONT, UP TO THE COUNT, as a bag is taken (MObjs.take): a bulked member the count cuts is split,
     * and its rest is the stream's next member. What is left is this stream, or noobj once it is spent. A stream has no
     * back to take a negative count from.
     */
    @Override
    public Tuple.Pair<Obj, Obj> take(final cInt c) {
        final Obj prefix = this.takePrefix(c);
        return Tuple.Pair.with(prefix, this.members.hasNext() ? this : noobj());
    }

    /** Consume only the requested prefix, without decoding another member to find out whether a tail exists. */
    public Obj takePrefix(final cInt c) {
        if (c.lt(cInt.ZERO()))
            throw MTronException.of("a stream is taken from its front, never by %s", c);
        final List<Obj> taken = new ArrayList<>();
        cInt total = cInt.ZERO();
        while (true) {
            final cInt left = c.minus(total);
            if ((null != left.max() && left.max() <= 0L) || !this.members.hasNext())
                break;
            final Tuple.Pair<Obj, Obj> split = this.members.next()
                    .take(cInt.of(null == left.min() ? 0L : Math.max(0L, left.min()), left.max()));
            if (!split.get0().isNoObj()) {
                taken.add(split.get0());
                total = total.plus(split.get0().c());
            }
            if (!split.get1().isNoObj()) {
                this.members.ahead.addFirst(split.get1());
                break;
            }
        }
        return objs(taken);
    }

    @Override
    public Iterator<Obj> iterator() {
        return this.members;
    }

    @Override
    public Stream<Obj> stream() {
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(this.members, Spliterator.ORDERED), false);
    }

    @Override
    public Iterable<Obj> jvm() {
        return this::iterator;
    }

    /**
     * what is appended follows what the stream still holds
     */
    @Override
    public Obj append(final Obj obj) {
        if (obj.isNoObj())
            return this;
        final Members before = this.members;
        final Iterator<Obj> after = obj.iterator();
        this.members = new Members(new Iterator<>() {
            @Override
            public boolean hasNext() {
                return before.hasNext() || after.hasNext();
            }

            @Override
            public Obj next() {
                return before.hasNext() ? before.next() : after.next();
            }
        }, () -> {
            before.close();
            if (obj instanceof final LazyObjs stream)
                stream.close();
        });
        return this;
    }

    @Override
    public Obj resolve(final Obj obj) {
        return this.map(member -> member.resolve(obj));
    }

    /**
     * each member resolves as it is taken, never the stream at once
     */
    @Override
    public Obj autoResolve(final Obj obj) {
        return this.mapPreservingCount(member -> member.autoResolve(obj));
    }

    @Override
    public Type rng() {
        return T(this.tid);
    }

    @Override
    public Type dom() {
        return T(this.tid);
    }

    @Override
    public fURI tid() {
        return this.tid;
    }

    @Override
    public fURI vid() {
        return this.vid;
    }

    @Override
    public Obj vid(final fURI vid) {
        return new LazyObjs(this.members, this.tid, vid);
    }

    @Override
    public Obj clone(final Object jvm, final fURI tid, final fURI vid) {
        return new LazyObjs(jvm == this.members || !(jvm instanceof Iterable<?> iterable) ? this.members
                : new Members((Iterator<Obj>) iterable.iterator()), tid, vid);
    }

    @Override
    public Objs clone() {
        return new LazyObjs(this.members, this.tid, this.vid);
    }

    @Override
    public Objs self(final Object jvm, final fURI tid, final fURI vid) {
        if (jvm instanceof Iterable<?> iterable && jvm != this.members)
            this.members = new Members((Iterator<Obj>) iterable.iterator());
        this.tid = tid;
        this.vid = vid;
        return this;
    }

    /**
     * a stream is never read to be printed: a log line would read the file
     */
    @Override
    public String toString() {
        return "{…}";
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this);
    }

    @Override
    public boolean equals(final Object other) {
        return this == other;
    }
}
