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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.plus_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.type.impl.MObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;

public class ObjsTest extends AbstractObjTest {

    @BeforeAll
    public static void setup() {
        InstSet.importInstSet(MATH_ISA_TID);
    }

    @Training(
            instruction = "what is the type of the mtron expression {{{objs}}}?",
            input = "{{{objs}}}.type()",
            output = "{{{expectedType}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                "{1,1,1,1}                      |int{4}::T       |true",
                //    "{1,1,1,nat::1}                 |int{4}::T       |true",
                //    "{1,1,1,'hello'}                |#{4}::T         |true"
            },
            delimiter = '|')
    public void testType(final String objs, final String expectedType, final boolean shouldEqual) {
        AbstractMetatronTest.checkEquality(
                LOG,
                ObjmtronSerializer.parse(expectedType),
                ObjmtronSerializer.parse(objs).type(),
                shouldEqual);
    }

    @Training.SkipTraining(
            reason =
                    "asserts the (retrieved, remaining) PAIR of a Java-side take(count), whose count may be a range; the mtron take() and skip() each answer one side, so no single expression yields the expected columns")
    @ParameterizedTest
    @CsvSource(
            value = {
                "{1,1,1,1}                      |int{0}       |{,}                            |{1,1,1,1}",
                "int{4}::1                      |int{4}       |int{4}::1                      |{,}",
                "{int{2}::1,int{2}::1}          |int{4}       |int{4}::1                      |{,}",
                "{int{2}::1,int{2}::1}          |int{0}       |{,}                            |{int{4}::1}",
                "{int{2}::1,int{2}::2}          |int{0}       |{,}                            |{int{2}::1,int{2}::2}",
                "{int{2}::1,int{2}::2}          |int{4}       |{int{2}::1,int{2}::2}          |{,}",
                "{1,2,3,4}                      |int{4}       |{1,2,3,4}                      |{,}",
                "{1,2,3,4}                      |int{*}       |{1,2,3,4}                      |{,}",
                "{1,2,3,4,5,5,5,5,5}            |int{4}       |{1,2,3,4}                      |int{5}::5",
                "{1,2,3,'four',5,5,5,5,5}       |obj{4}       |{1,2,3,'four'}                 |int{5}::5",
                // UP TO THE COUNT, BOUND FOR BOUND (2026-11-26): what is left after a range of copies is a range,
                // so each member after it is maybe taken, and a count from the end meets the range first
                "{int{2,7}::1,2}                |int{5}       |{int{2,5}::1,int{?}::2}        |{int{0,2}::1,int{?}::2}",
                "{int{2,7}::1,2,3}              |int{5}       |{int{2,5}::1,int{?}::2,int{?}::3} |{int{0,2}::1,int{?}::2,int{?}::3}",
                "{2,int{2,7}::1}                |int{-5}      |{int{2,5}::1,int{?}::2}        |{int{0,2}::1,int{?}::2}",
            },
            delimiter = '|')
    public void testTake(final String current, final String remove, final String retrieved, final String remaining) {
        super.testTake(current, remove, retrieved, remaining);
    }

    /**
     * a live obj a test can watch close: it counts its closes, and a failing one throws after counting
     */
    private static final class Held extends MStr implements AutoCloseable {
        private final AtomicInteger closes = new AtomicInteger();
        private final boolean failing;

        private Held(final String value, final boolean failing) {
            super(value);
            this.failing = failing;
        }

        @Override
        public void close() {
            this.closes.incrementAndGet();
            if (this.failing) throw new IllegalStateException("cannot close " + this.strValue());
        }
    }

    /**
     * A STREAM CLOSES AS ITS MEMBERS DO (Marko, 2026-11-21): a stream at an address is each of its objs there, so closing
     * it closes each member, once -- what a delete, or a space or network closing what it holds, relies on.
     */
    @Test
    public void testClosingAStreamClosesEachMember() {
        final Held first = new Held("first", false);
        final Held second = new Held("second", false);
        CommonUtil.close(objs(List.<Obj>of(first, second)));
        assertEquals(1, first.closes.get(), "the stream's first member is closed once");
        assertEquals(1, second.closes.get(), "the stream's second member is closed once");
    }

    /**
     * every member is closed though one fails -- the address the stream was at may be gone already, and a member left
     * open would stay open -- and the failure is thrown after
     */
    @Test
    public void testClosingAStreamClosesEveryMemberThoughOneFails() {
        final Held failing = new Held("failing", true);
        final Held after = new Held("after", false);
        assertThrows(RuntimeException.class, () -> CommonUtil.close(objs(List.<Obj>of(failing, after))));
        assertEquals(1, failing.closes.get(), "the failing member is closed once");
        assertEquals(1, after.closes.get(), "the member after a failing one is closed too");
    }

    @Test
    public void testObjsGrowth() {
        Obj objs = noobj();
        for (int i = 0; i < 10000; i++) {
            objs = objs.append(jnt(i));
        }
        assertEquals(10000, objs.uniqueC().max().intValue());
        assertEquals(10000, objs.c().min().intValue());
        assertEquals(10000, objs.c().max().intValue());
        assertEquals(10000, objs.stream().count());
        assertEquals(10000, IteratorUtil.count(objs.<Iterable<Obj>>jvm()));
        /// ///////////////////////////////////////////////////////////////
        objs = noobj();
        for (int i = 0; i < 10000; i++) {
            objs = objs.append(jnt(1));
        }
        assertEquals(1, objs.uniqueC().max().intValue());
        assertEquals(10000, objs.c().min().intValue());
        assertEquals(10000, objs.c().max().intValue());
        assertEquals(1, objs.stream().count());
    }

    /**
     * COPY ON WRITE. A coefficient change is a new bag, never an edit of the bag it is asked of — that bag may be held
     * elsewhere (a rec value, a stored value, a parsed code's literal) — and the new bag counts its own total.
     */
    @Test
    public void testCoefficientCopyOnWrite() {
        final Obj bag = objs(jnt(1), jnt(2));
        final Obj tripled = bag.c(c -> c.mult(cInt.of(3)));
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("{1,2}"), bag, true);
        assertEquals(cInt.of(2), bag.c(), "the bag keeps its own total");
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("{int{3}::1,int{3}::2}"), tripled, true);
        assertEquals(cInt.of(6), tripled.c(), "the new bag counts its own total");
        assertSame(bag, bag.c(c -> c), "a change that changes nothing is the bag itself");
    }

    /**
     * The processor's compressed dispatch (Processor.invoke): a homogeneous bag is bulked by unique(), compressed to
     * its member (c(one)) for the instruction, and the result is multiplied by the BAG's total afterwards. Both must
     * hold at once — the compressed obj is the member, and the bag still holds and counts every copy.
     */
    @Test
    public void testCompressionKeepsMultiplicity() {
        final Objs bag = MObjs.objs0();
        bag.append(jnt(1));
        bag.append(jnt(1));
        bag.append(jnt(1));
        AbstractMetatronTest.checkEquality(LOG, bool(true), bool(bag.unique()), true);
        final Obj compressed = bag.c(cInt::one);
        AbstractMetatronTest.checkEquality(LOG, jnt(1), compressed, true);
        assertEquals(cInt.of(3), bag.c(), "the bag still counts every copy");
        assertEquals(List.of(jnt(1).c(cInt.of(3))), bag.stream().toList(), "the bag still holds every copy");
    }

    /**
     * LIKE INSTRUCTIONS BULK, as like objs do (the bulk axiom of stream ring theory): two copies of plus(2), at points
     * 10 and 5, are plus(2) at point 15 (Marko, 2026-11-10). An instruction is {s}inst{p}: the point p is what bulks,
     * and the span s is part of the instruction, so {?}plus(2) is no copy of plus(2), as plus(3) is none.
     */
    @Test
    public void testInstructionsBulkTheirPoints() {
        assertEquals(
                plus_(jnt(2)).tryToInst().p(15),
                objs(plus_(jnt(2)).tryToInst().p(10), plus_(jnt(2)).tryToInst().p(5)));
        assertEquals(
                2L,
                objs(plus_(jnt(2)).tryToInst().p(10), plus_(jnt(3)).tryToInst().p(5)).stream()
                        .count(),
                "plus(2) and plus(3) stay two");
        final Inst plus2 = plus_(jnt(2)).tryToInst().asInst();
        final Inst run = plus2.tid(plus2.tid().s(cInt.MAYBE()));
        assertEquals(cInt.MAYBE(), run.p(10).tid().s(), "d sets the point and keeps the span");
        assertEquals(2L, objs(run.p(10), plus2.p(5)).stream().count(), "{?}plus(2) and plus(2) stay two");
        assertEquals(run.p(15), objs(run.p(10), run.p(5)), "two {?}plus(2) bulk their points and keep their span");
    }

    /**
     * EQUALITY READS THE BULK, IT NEVER WRITES IT: bags that bulk to the same members at the same counts are equal however
     * their copies are laid out (in order, in coefficients, in copies that cancel), and comparing them leaves both lists
     * as they were.
     */
    @Test
    public void testEqualityLeavesBothBagsAsTheyAre() {
        final Objs bag = MObjs.objs0();
        bag.append(jnt(1));
        bag.append(jnt(1));
        bag.append(jnt(2));
        final Objs same = MObjs.objs0();
        same.append(jnt(2));
        same.append(jnt(1).c(cInt.of(2)));
        same.append(jnt(2).c(cInt.of(-1)));
        same.append(jnt(2));
        assertEquals(bag, same, "{1,1,2} and {2,int{2}::1,int{-1}::2,2} bulk alike");
        assertEquals(same, bag, "and alike the other way");
        assertEquals(List.of(jnt(1), jnt(1), jnt(2)), bag.stream().toList(), "the compared bag keeps its copies");
        assertEquals(
                List.of(jnt(2), jnt(1).c(cInt.of(2)), jnt(2).c(cInt.of(-1)), jnt(2)),
                same.stream().toList(),
                "and so does the other");
        assertNotEquals(bag, objs(jnt(1), jnt(2)), "{1,2} holds one copy of 1");
        assertNotEquals(bag, "{1,1,2}", "a bag equals no java string");
    }

    /**
     * a bag compares by its bulk, from the bag's side (a member's own equals does not look into a bag): a bag that
     * bulks to one member equals that member, one whose copies cancel equals noobj, and spanned instructions bulk by
     * their points and keep their spans
     */
    @Test
    public void testEqualityComparesTheBulk() {
        final Objs pair = MObjs.objs0();
        pair.append(jnt(1));
        pair.append(jnt(1));
        assertEquals(pair, jnt(1).c(cInt.of(2)), "a bag that bulks to one member equals that member");
        final Objs canceled = MObjs.objs0();
        canceled.append(jnt(1));
        canceled.append(jnt(1).c(cInt.of(-1)));
        assertEquals(canceled, noobj(), "a bag whose copies cancel equals noobj");
        final Inst plus2 = plus_(jnt(2)).tryToInst().asInst();
        final Inst run = plus2.tid(plus2.tid().s(cInt.MAYBE()));
        final Obj plus3 = plus_(jnt(3)).tryToInst();
        final Objs runs = MObjs.objs0();
        runs.append(run.p(10));
        runs.append(run.p(5));
        runs.append(plus3);
        assertEquals(runs, objs(plus3, run.p(15)), "two {?}plus(2) bulk their points");
        assertNotEquals(runs, objs(plus3, plus2.p(15)), "and keep their span");
    }

    /**
     * a comparison made while a bag is traversed leaves the traversal standing, the traversed bag on either side of it: an equals
     * that bulked both bags in place ended the traversal with ConcurrentModificationException, on one thread
     * (dckrSpaceTest.testNetworkGraphLinks, 2026-12-08)
     */
    @Test
    public void testEqualityDuringATraversalOfTheBag() {
        final Objs bag = MObjs.objs0();
        bag.append(jnt(1));
        bag.append(jnt(1));
        bag.append(jnt(2));
        final Obj same = objs(jnt(2), jnt(1), jnt(1));
        assertEquals(
                List.of(true, true, true),
                bag.stream().map(member -> bag.equals(same)).toList(),
                "the traversed bag compares");
        assertEquals(
                List.of(true, true, true),
                bag.stream().map(member -> same.equals(bag)).toList(),
                "the traversed bag is compared");
    }

    /**
     * COPIES OF ONE VALUE AT THEIR OWN ADDRESSES HASH APART (Marko, 2026-12-24), so a bag of them bulks in linear time:
     * equality tells them apart by the vid first, and the hash reads the vid too. A hash of the value alone put a read's
     * 8049 Grateful Dead edges in 87 buckets, and their bulk compared 7.8 million pairs. Each copy stays a member of its
     * own, and a copy at the same address bulks with it.
     */
    @Test
    public void testCopiesAtTheirOwnAddressesHashApart() {
        final List<Obj> anchored = IntStream.range(0, 100)
                .<Obj>mapToObj(i -> rec(uri("a"), jnt(1)).selfVID(f("/x").extend(i)))
                .toList();
        assertEquals(100L, anchored.stream().mapToInt(Obj::hashCode).distinct().count(), "a hash for each address");
        assertEquals(100L, objs(anchored).stream().count(), "a member for each address");
        assertEquals(
                List.of(rec(uri("a"), jnt(1)).selfVID(f("/x").extend(0)).c(cInt.of(2))),
                objs(anchored.getFirst(), rec(uri("a"), jnt(1)).selfVID(f("/x").extend(0))).stream().toList(),
                "a copy at the same address bulks");
    }

    /**
     * A BAG OF ONE IS ITS MEMBER, AT THE MEMBER'S OWN ADDRESS: a gather hands on a lone counted copy as a bag of one,
     * whose vid is absent, and a clone that names no vid (resolve() hands on the bag's own) collapses the bag to its
     * member and leaves the member's address where it is. A vid the clone names still addresses the member, and a bag
     * of several stays a bag, each member at its own address. Given the bag's absent vid, a counted vertex that law_bsp
     * dealt alone to a lane was received at its peer with no address, and both() traversed nothing from it
     * (SuperstepTraversalTest).
     */
    @Test
    public void testABagOfOneKeepsItsMembersAddress() {
        final Obj counted = rec(uri("a"), jnt(1)).selfVID(f("/x").extend(0)).c(cInt.of(3));
        final Objs alone = MObjs.objs0();
        alone.append(counted);
        assertEquals(counted, alone.resolve(noobj()), "a lone counted copy keeps its address and its count");
        assertEquals(counted, alone.clone(alone.jvm(), alone.tid(), null), "a clone that names no vid keeps the member's");
        assertEquals(f("/y"), alone.clone(alone.jvm(), alone.tid(), f("/y")).vid(), "a vid the clone names addresses it");
        final Objs several = MObjs.objs0();
        several.append(counted);
        several.append(rec(uri("a"), jnt(2)).selfVID(f("/x").extend(1)));
        assertEquals(
                List.of(f("/x").extend(0), f("/x").extend(1)),
                several.resolve(noobj()).stream().map(Obj::vid).toList(),
                "a bag of several stays a bag, each member at its own address");
        // the path a cut takes: it gathers its lhs whole, a lone counted copy as a bag of one, and starts its tail from it
        AbstractMetatronTest.checkCodeParseApply(LOG, "start({3}[a=>1]@h:V/5).cut(<~>,id())", "{3}[a=>1]@h:V/5");
    }

    /**
     * A CLONE HOLDS THE MEMBERS IT IS GIVEN (review, 2026-12-28): MObjs.clone(jvm, tid, vid) cloned the bag's own members,
     * whatever it was given, so jvm(members) returned the bag the members were to replace. A BAG'S MEMBERS ARE ITS DATA
     * (2026-12-28): resolving it binds none of them, as resolving a rec binds none of its values, so plus(1) and mult(2)
     * in a bag resolved on an int stay as written.
     */
    @Test
    public void testACloneHoldsTheMembersItIsGiven() {
        final Inst plus = ObjmtronSerializer.parse("plus(1)").asCode().insts().getFirst();
        final Inst mult = ObjmtronSerializer.parse("mult(2)").asCode().insts().getFirst();
        checkEquality(LOG, objs(plus, mult), objs(plus, mult).resolve(jnt(3)), true);
        checkEquality(LOG, objs(jnt(3), jnt(4)), objs(jnt(1), jnt(2)).jvm(List.of(jnt(3), jnt(4))), true);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "{1,2,3}.count()                                                     % 3",
                "{1}.count()                                                         % 1",
                "{}.count()                                                          % 0",
                "{1,1,1}.count()                                                     % 3",
                "{1,2,1,2}.count()                                                   % 4",
            },
            delimiter = '%')
    public void testCount(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN ENDLESS STREAM HAS NO COUNT (Marko, 2026-12-28): a reducer weighs each member by its copies, and an open upper
     * bound ({*}, {+}, {n,}) states no last copy, so count, sum and prod refuse (cInt#bound) rather than read the
     * missing bound. The coefficient functions refuse it too: their int has no infinity.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "{*}5.count()                       % stream runs to infinity and does not converge",
                "{+}5.count()                       % stream runs to infinity and does not converge",
                "{2,}5.count()                      % stream runs to infinity and does not converge",
                "{1,{+}2}.count()                   % stream runs to infinity and does not converge",
                "2{*}.count()                       % stream runs to infinity and does not converge",
                "{+}5.sum()                         % stream runs to infinity and does not converge",
                "{*}2.5.sum()                       % stream runs to infinity and does not converge",
                "{+}cmplx::[1.0,2.0].sum()          % stream runs to infinity and does not converge",
                "{+}2.prod()                        % stream runs to infinity and does not converge",
                "{+}2.5.prod()                      % stream runs to infinity and does not converge",
                "{*}5.cc()                          % stream runs to infinity and does not converge",
                "5{*}.cs()                          % stream runs to infinity and does not converge",
                "{*}5.cp()                          % stream runs to infinity and does not converge",
                "{+}'a'.sum()                       % stream runs to infinity and does not converge",
                "{+}cmplx::[0.0,1.0].sum()          % stream runs to infinity and does not converge",
                // a product's zero is no special case: 0ⁿ settles from n = 1, but only a one is skipped (Marko, 2026-12-29)
                "{+}0.prod()                        % stream runs to infinity and does not converge",
                "{+}0.0.prod()                      % stream runs to infinity and does not converge",
            },
            delimiter = '%')
    public void testAnEndlessStreamHasNoCount(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }

    /**
     * Only a reducer reads the bound (cInt#bound): a bounded stream weighs each member by its copies, point times span,
     * and a map over an endless stream steps each copy alone, so the stream keeps its open coefficient.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "{2}5{3}.count()                    % 6",
                "{3}2.5.sum()                       % 7.5",
                "{3}cmplx::[1.0,2.0].sum()          % cmplx::[3.0,6.0]",
                "{+}5.plus(1)                       % {+}6",
                "{+}2.5.plus(1.0)                   % {+}3.5",
            },
            delimiter = '%')
    public void testOnlyAReducerReadsTheBound(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A MEMBER THAT CHANGES NOTHING CONVERGES (Marko, 2026-12-29): zero adds nothing and one multiplies nothing, however
     * many their copies, so the int, real and complex sums skip a zero, the str sum an empty str, and the int and real
     * products a one, and an endless one reads no bound.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "{*}0.sum()                         % 0",
                "{2,{*}0}.sum()                     % 2",
                "{*}0.0.sum()                       % 0.0",
                "{+}cmplx::[0.0,0.0].sum()          % cmplx::[0.0,0.0]",
                "{2}cmplx::[2.0,0.0].sum()          % cmplx::[4.0,0.0]",
                "{+}1.prod()                        % 1",
                "{3,{+}1}.prod()                    % 3",
                "{+}1.0.prod()                      % 1.0",
                "{+}''.sum()                        % ''",
            },
            delimiter = '%', quoteCharacter = '~')
    public void testAMemberThatChangesNothingConverges(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "{1,2,3}.merge()                                                     % {1,2,3}",
                // uris collect into their sum (Marko, 2026-12-17: the polynomial merge)
                "{a,b,c}.merge()                                                     % <{a,b,c}>",
                "{}.merge()                                                          % {}",
            },
            delimiter = '%')
    public void testMerge(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }
}
