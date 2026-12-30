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

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.LazyObjs.lazyObjs;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

/**
 * A STREAM READ AS IT IS TAKEN (Marko, 2026-12-17): its count is {*}, it is taken from its front and handed out once,
 * nothing reads it that does not take it, it bulks nothing, and it compares as itself alone.
 */
public class LazyObjsTest extends AbstractMetatronTest {

    /**
     * a source that counts what it has handed over, so a test can see how far a stream was read
     */
    private static Iterator<Obj> counted(final AtomicInteger read, final Obj... members) {
        final Iterator<Obj> source = List.of(members).iterator();
        return new Iterator<>() {
            @Override
            public boolean hasNext() {
                return source.hasNext();
            }

            @Override
            public Obj next() {
                read.incrementAndGet();
                return source.next();
            }
        };
    }

    @Test
    void testSkipUsesTheCursorOnlyWhenTheMapPreservesCount() {
        final AtomicInteger reads = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final LazyObjs.Cursor cursor = new LazyObjs.Cursor() {
            private int at;

            @Override
            public boolean hasNext() {
                return this.at < 10;
            }

            @Override
            public Obj next() {
                reads.incrementAndGet();
                return jnt(++this.at);
            }

            @Override
            public boolean skip() {
                if (!this.hasNext()) return false;
                this.at++;
                return true;
            }
        };
        final LazyObjs stream = (LazyObjs) lazyObjs(cursor, closed::incrementAndGet);
        assertEquals(0, stream.map(member -> member.c(2L)).skip(5));
        final LazyObjs view = (LazyObjs) stream.autoResolve(stream);
        assertEquals(7, view.skip(7));
        assertEquals(2, reads.get(), "only the two members read ahead were decoded");
        assertEquals(jnt(8), view.take());
        assertEquals(2, view.skip(10));
        assertTrue(view.isNoObj());
        assertEquals(1, closed.get());
    }

    @Test
    void testNothingIsNoobjAndOneIsItself() {
        assertEquals(noobj(), lazyObjs(List.<Obj>of().iterator()));
        assertEquals(jnt(1), lazyObjs(List.<Obj>of(jnt(1)).iterator()));
        assertTrue(lazyObjs(List.<Obj>of(jnt(1), jnt(2)).iterator()) instanceof LazyObjs);
    }

    @Test
    void testAStreamIsTakenFromItsFrontAPageAtATime() {
        final AtomicInteger read = new AtomicInteger();
        final Obj stream = lazyObjs(counted(read, jnt(1), jnt(2), jnt(3), jnt(4), jnt(5)));
        assertEquals(cInt.MAYBESOME(), stream.c());
        assertEquals(2, read.get(), "the stream reads two ahead to tell it is a stream");
        final Tuple.Pair<Obj, Obj> first = stream.take(cInt.of(2));
        assertEquals(objs(jnt(1), jnt(2)), first.get0());
        assertSame(stream, first.get1());
        assertEquals(3, read.get(), "a page reads one past itself, to tell the stream goes on");
        final Tuple.Pair<Obj, Obj> second = stream.take(cInt.of(2));
        assertEquals(objs(jnt(3), jnt(4)), second.get0());
        final Tuple.Pair<Obj, Obj> last = stream.take(cInt.of(2));
        assertEquals(jnt(5), last.get0());
        assertEquals(noobj(), last.get1());
        assertTrue(stream.isNoObj());
        assertThrows(MTronException.class, () -> lazyObjs(List.<Obj>of(jnt(1), jnt(2)).iterator()).take(cInt.of(-1)));
    }

    @Test
    void testABulkedMemberIsKeptAndCutWhereATakeEnds() {
        final Obj stream = lazyObjs(List.<Obj>of(jnt(7).c(3L), jnt(8)).iterator());
        final Tuple.Pair<Obj, Obj> page = stream.take(cInt.of(2));
        assertEquals(jnt(7).c(2L), page.get0());
        assertEquals(objs(jnt(7), jnt(8)), stream.take(cInt.of(2)).get0());
    }

    @Test
    void testWhatIsHandedOutIsGone() {
        final Obj stream = lazyObjs(List.<Obj>of(jnt(1), jnt(2), jnt(3)).iterator());
        final Iterator<Obj> members = stream.iterator();
        assertEquals(jnt(1), members.next());
        assertEquals(objs(jnt(2), jnt(3)), objs(stream.stream().toList()));
        assertTrue(stream.isNoObj());
        assertFalse(stream.iterator().hasNext());
    }

    @Test
    void testAStreamComparesAsItselfAloneAndPrintsWithoutReading() {
        final AtomicInteger read = new AtomicInteger();
        final Obj stream = lazyObjs(counted(read, jnt(1), jnt(2), jnt(3)));
        final Obj same = lazyObjs(List.<Obj>of(jnt(1), jnt(2), jnt(3)).iterator());
        assertNotEquals(same, stream);
        assertEquals(stream, stream);
        assertEquals(System.identityHashCode(stream), stream.hashCode());
        assertEquals("{…}", stream.toString());
        assertEquals(2, read.get(), "printing and comparing read nothing");
        assertEquals(jnt(1), stream.take());
    }

    /**
     * A STREAM CLOSES ITS SOURCE (2026-12-18), a cursor a read holds open: once it is spent, and once only
     */
    @Test
    void testASpentStreamClosesItsSourceOnce() {
        final AtomicInteger closed = new AtomicInteger();
        final Obj stream = lazyObjs(List.<Obj>of(jnt(1), jnt(2), jnt(3)).iterator(), closed::incrementAndGet);
        assertEquals(0, closed.get(), "a stream still to be read holds its source open");
        assertEquals(objs(jnt(1), jnt(2), jnt(3)), objs(stream.stream().toList()));
        assertEquals(1, closed.get(), "a spent stream closes its source");
        assertTrue(stream.isNoObj());
        assertEquals(1, closed.get(), "and closes it once");
        final AtomicInteger none = new AtomicInteger();
        assertTrue(lazyObjs(List.<Obj>of().iterator(), none::incrementAndGet).isNoObj());
        assertEquals(1, none.get(), "nothing is spent at once, its source closed before it is answered");
    }

    /**
     * STOP READING (2026-12-18): a closed stream answers nothing more, and what was not read is never read
     */
    @Test
    void testAClosedStreamIsReadNoFurther() {
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final LazyObjs stream = (LazyObjs) lazyObjs(counted(read, jnt(1), jnt(2), jnt(3), jnt(4), jnt(5)), closed::incrementAndGet);
        assertEquals(jnt(1), stream.take());
        stream.close();
        assertEquals(1, closed.get());
        assertTrue(stream.isNoObj(), "a closed stream answers nothing more");
        assertEquals(2, read.get(), "nothing past what was read ahead is read");
        stream.close();
        assertEquals(1, closed.get(), "closing twice closes once");
    }

    /**
     * A MAP IS A VIEW (2026-12-18): each member mapped as it is taken, read on from where the stream was taken, and the
     * view closed closes the stream. A member the function fails on is a caught fail in its place, and the view reads on
     */
    @Test
    void testAMapIsAViewTakenAsItComes() {
        final AtomicInteger read = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
        final LazyObjs stream = (LazyObjs) lazyObjs(counted(read, jnt(1), jnt(2), jnt(3), jnt(4), jnt(5)), closed::incrementAndGet);
        assertEquals(jnt(1), stream.take());
        final LazyObjs tenfold = stream.map(member -> {
            if (3L == member.intValue())
                throw MTronException.of("three is refused");
            return jnt(10L * member.intValue());
        });
        assertEquals(jnt(20), tenfold.take(), "the view reads on from where the stream was taken");
        final Obj refused = tenfold.take();
        assertTrue(refused.isCaughtFail(), "a member the function fails on is a caught fail in its place: " + refused);
        assertEquals(jnt(40), tenfold.take(), "and the view reads on");
        tenfold.close();
        assertEquals(1, closed.get(), "the view closed closes the stream's source");
        assertTrue(stream.isNoObj(), "and the stream answers nothing more");
        assertEquals(4, read.get(), "nothing past what was taken is read");
    }

    /**
     * A SOURCE THAT THROWS IS READ NO FURTHER (2026-12-18): what it could not read is a caught fail in its place, the
     * stream's last member, and the stream closes its source once
     */
    @Test
    void testASourceThatThrowsEndsItsStreamWithACaughtFail() {
        final AtomicInteger closed = new AtomicInteger();
        final Iterator<Obj> broken = new Iterator<>() {
            private int at = 0;

            @Override
            public boolean hasNext() {
                return true;
            }

            @Override
            public Obj next() {
                if (++this.at > 2)
                    throw MTronException.of("the cursor broke");
                return jnt(this.at);
            }
        };
        // a bounded take, so a stream that read on past the throw fails here rather than reading forever
        final List<Obj> members = lazyObjs(broken, closed::incrementAndGet).take(cInt.of(5)).get0().stream().toList();
        assertEquals(3, members.size(), "the source is read no further: " + members);
        assertEquals(List.of(jnt(1), jnt(2)), members.subList(0, 2));
        assertTrue(members.get(2).isCaughtFail(), "what it could not read is a caught fail in its place: " + members.get(2));
        assertEquals(1, closed.get(), "and the stream closes its source once");
    }

    @Test
    void testACountAndAnAppendApplyAsItIsTaken() {
        final Obj stream = lazyObjs(List.<Obj>of(jnt(1), jnt(2)).iterator()).c(c -> c.mult(cInt.of(2)));
        stream.append(jnt(3));
        assertEquals(objs(jnt(1).c(2L), jnt(2).c(2L), jnt(3)), objs(stream.stream().toList()));
    }
}
