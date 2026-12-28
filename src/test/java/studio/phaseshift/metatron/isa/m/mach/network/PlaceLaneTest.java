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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlanInterpreter;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.math.cat.CatTheoryCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.HOP;
import static studio.phaseshift.metatron.Tokens.SPLIT;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.math.cat.catInstSet.CAT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * {@code ?place} AT THE EMITTER (C5 of {@code distributed-qparams-implementation.md}): the place set a fold states —
 * the plan's distributing set, overridden by a {@code ?place} on any instruction of the chain — resolved into
 * <em>lanes</em> of one branch, a peer's shares one lane and home's one lane apiece, the home place first.
 *
 * <p><b>The oracle is the law, not the layout.</b> Every row that emits also asserts the value, because a place axis
 * is result-preserving (Thm 19): {@code distribute(c) ≡ c}. The lane <em>structure</em> is the other half — a home
 * lane has no move (the lane at distance zero), a peer's lane is the cut its move to the peer compiles to, and a peer
 * with demand n is one lane whose weight is n in the hash that deals the seed ({@code hash([{n}<loop://peer:8555>,…])},
 * Marko 2026-11-28: a bias is hash's weights), a literal seed dealt so when it is planned.
 *
 * <p><b>Hermetic where it can be.</b> The {@code local} rows resolve against a synthetic {@link Env} — the boundary C4
 * opened — because a test VM has no listening authority, so {@code Places.self()} is {@code noobj} unless the env
 * states one. The rows that need a real shipped lane connect a {@code loop://} peer (the
 * {@link PlacementEquivalenceTest} pattern: no forked process, no new cluster) and take the live peer map into the
 * same synthetic env.
 *
 * <p>The counts are the design's: a share is a weight, so {@code [local,peer]} is two lanes and
 * {@code [local,local,local,local]} is four home lanes of one share each — the lanes case, a peerless machine
 * sharding, each home lane local's one share.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class PlaceLaneTest extends AbstractMetatronTest {

    /**
     * A stated home authority — what makes {@code local} a place in a synthetic env. Loopback only: the loop transport
     * is the identity client, so a place is a label here, never a LAN host.
     */
    private static final fURI MINE = f("loop://localhost:8556");
    /**
     * The two loop peers the duplicate-designator row names by address.
     */
    private static final fURI PEER_B = f("loop://localhost:8557");
    private static final fURI PEER_C = f("loop://localhost:8558");
    /**
     * The one loop peer the default and S rows fan out over.
     */
    private static final fURI PEER = f("loop://localhost:8555");

    /**
     * The compiler this test found, put back when it ends: each test installs the category compiler for its own
     * lowering, and the next test of the class, on the same root, must not inherit it.
     */
    private Compiler previousCompiler;

    @BeforeEach
    void setup() {
        // A FRESH PEER TABLE: the root network is shared by the methods of this class, and a peer an earlier test left
        // connected is one more place this test's place set would deal over. Each method connects its own.
        dropConnectedPeers();
        this.previousCompiler = Machine.current().compiler();
        // the boot default: every type check on except code_resolve (Marko, 2026-11-18)
        InstSet.importInstSet(MATH_ISA_TID);
        InstSet.importInstSet(CAT_ISA_TID);
        Machine.current().compiler(CatTheoryCompiler.single());
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, Typer.defaultsOn(flag)));
    }

    @AfterEach
    void teardown() {
        Machine.current().network().drop(PEER);
        Machine.current().network().drop(PEER_B);
        Machine.current().network().drop(PEER_C);
        Machine.current().compiler(this.previousCompiler);
    }

    /**
     * Drop every member this level holds, whatever test connected it: this class's place sets are functions of the peer
     * table, so a leak from an earlier test would make this one a different test.
     */
    private static void dropConnectedPeers() {
        final Network network = Machine.current().network();
        network.peers()
                .jvm()
                .keySet()
                .stream()
                .filter(Obj::isUri)
                .map(Obj::uriValue)
                .toList()
                .forEach(network::drop);
    }

    /**
     * S — {@code ?place=[local,peer]}: the master is a place at distance zero. Each row: the fold % its value. The
     * layout is the same mechanism with one more lane: the master's chain is still {@code branch·<combiner>},
     * lane 0 is the home key {@code <~>} and lane 1 travels to the connected peer. The value is the local fold's, because
     * a share is a share wherever it runs.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "plus(1).sum() % 27",
            "count()       % 6",
    }, delimiter = '%')
    void testTheMasterIsAPlaceAtDistanceZero(final String tail, final int expected) {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code emitted = lower(homeAndPeer(), "start?place=[local,peer]({1,2,3,4,5,6})." + tail);
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(2, layout.lanes().size(), "one lane per share: " + emitted);
        assertTrue(layout.lane(0).local(), "the home place's share comes first: " + emitted);
        assertEquals(PEER, layout.lane(1).authority(), "then the peers in resolution order: " + emitted);
        assertEquals(List.of(BRANCH_INST_TID, SUM_INST_TID),
                     layout.ops(), "the master's chain is unchanged by the extra lane: " + emitted);
        assertEquals("0", layout.lane(0).budget(), "every lane is one level down: " + emitted);
        checkEquality(LOG, jnt(expected),
                      evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE LANES — {@code ?place=[local,local,local,local]} on a <b>peerless</b> machine: four home shares are four home
     * lanes of one share each, each its own label in the hash that deals the seed (local/0 … local/3), so the four run
     * concurrently, recombined at home through the same combiner. A hash deals by content, not by position, so the
     * eight members are dealt 3, 1, 1 and 3 ({1,4,8}, {3}, {7}, {2,5,6}), where the stride dealt two apiece. The value is
     * the local fold's. Each row: the fold % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "plus(1).sum() % 44",
            "count()       % 8",
    }, delimiter = '%')
    void testFourHomeLanesOnAPeerlessMachine(final String tail, final int expected) {
        final Code emitted = lower(alone(), "start?place=[local,local,local,local]({1,2,3,4,5,6,7,8})." + tail);
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(4, layout.lanes().size(), "four home shares are four home lanes: " + emitted);
        assertEquals(List.of(true, true, true, true), layout.lanes().stream().map(DistributedSweep.Lane::local).toList(),
                     "a peerless machine's lanes stay home: " + emitted);
        hashed(layout, "[<local/0>,<local/1>,<local/2>,<local/3>]");
        assertEquals(List.of(3, 1, 1, 3), layout.lanes().stream().map(lane -> lane.part().size()).toList(),
                     "the plan deals the eight by hash: " + emitted);
        checkEquality(LOG, jnt(expected),
                      evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * A COPY ON A PEERLESS MACHINE IS STILL A LAYOUT: its home shares are one lane holding the whole seed, which runs on
     * a lane's thread as every lane of a planned deal does (a branch that takes nothing, its lanes seeded). The value is
     * the local fold's.
     */
    @Test
    void testAPeerlessCopyIsStillALayout() {
        final Code emitted = lower(alone(), "start?place=[local,local]({3,1,4,1,5}).sup?split=copy()");
        assertEquals(List.of(0L), DistributedSweep.layout(emitted).lanes().stream().map(DistributedSweep.Lane::weight).toList(),
                     "one home lane, a branch's, copies the seed: " + emitted);
        checkEquality(LOG, jnt(5), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * DUPLICATES SUM — {@code ?place=[loop://localhost:8557,loop://localhost:8557,loop://localhost:8558]} over two loop
     * peers: two lanes, the first peer's weighted two shares. The brace-free written form of the same 2:1 weight
     * {@code [{2}loop://localhost:8557,loop://localhost:8558]} states, so the second 8557 is a share, not a starved
     * duplicate: 8557 weighs two in the hash that deals the seed, and draws four of the six. Each row: the fold % its
     * value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "plus(1).sum() % 27",
    }, delimiter = '%')
    void testDuplicateDesignatorsSumTheirShare(final String tail, final int expected) {
        Network.Helper.connect(Machine.current().network(), PEER_B);
        Network.Helper.connect(Machine.current().network(), PEER_C);
        final Code emitted = PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN,
                                                   ObjmtronSerializer.parse("start?place=[loop://localhost:8557,loop://localhost:8557,loop://localhost:8558]({1,2,3,4,5,6})." + tail).asCode());
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(List.of(PEER_B, PEER_C), layout.routes(), "one lane per place: " + emitted);
        // THE SHARES ARE HASH'S WEIGHTS, each peer named by its authority, never a point on a lane's cut, which would be
        // copies of its answer, nor a query on the branch, which states none
        hashed(layout, "[{2}<" + PEER_B + ">,<" + PEER_C + ">]");
        assertEquals(List.of(4, 2), layout.lanes().stream().map(lane -> lane.part().size()).toList(),
                     "8557 takes two shares and 8558 one: " + emitted);
        final Inst branch = emitted.insts().stream().filter(BranchInst::isLayout).findFirst().orElseThrow();
        assertFalse(branch.tid().hasQ(SPLIT), "the branch states no ?split: " + emitted);
        assertEquals(List.of(true, true), branch.args().<Obj>elements().map(lane -> lane.tid().p().isOne()).toList(),
                     "no lane's cut is pointed: " + emitted);
        checkEquality(LOG, jnt(expected),
                      evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE WEIGHTS law_shard DEALS BY ARE THE PLACE SET'S, lane by lane: home's two shares are two home lanes, each a
     * label of one (local/0, local/1), beside a peer whose two shares are its weight of two in the same hash.
     */
    @Test
    void testHomeLanesBesideAWeightedPeer() {
        Network.Helper.connect(Machine.current().network(), PEER_B);
        final Code emitted = lower(homeAndPeer(), "start?place=[local,local,loop://localhost:8557,loop://localhost:8557]({1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16}).plus(1).sum()");
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        hashed(layout, "[<local/0>,<local/1>,{2}<" + PEER_B + ">]");
        // a hash deals by content: the home labels take their one share each and the peer its two
        assertEquals(List.of(4, 2, 10), layout.lanes().stream().map(lane -> lane.part().size()).toList(),
                     "each home lane takes its label's one share and the peer two: " + emitted);
        checkEquality(LOG, jnt(152), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * TWO TRANSPORTS OF ONE HOST ARE TWO PLACES IN THE HASH: law_shard names each peer by its authority, which names
     * that one service, where an address would name every transport of the host, so the 2:1 a place set states for two
     * ports of localhost is the 2:1 the hash weighs.
     */
    @Test
    void testTwoTransportsOfOneHostKeepTheirShares() {
        final fURI peerBToo = f("loop://localhost:8559");
        Network.Helper.connect(Machine.current().network(), PEER_B);
        Network.Helper.connect(Machine.current().network(), peerBToo);
        try {
            final Code emitted = lower(homeAndPeer(), "start?place=[{2}loop://localhost:8557,loop://localhost:8559]({1,2,3,4,5,6,7,8}).plus(1).sum()");
            final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
            hashed(layout, "[{2}<" + PEER_B + ">,<" + peerBToo + ">]");
            // the hash weighs 8557 two and 8559 one
            assertEquals(List.of(7, 1), layout.lanes().stream().map(lane -> lane.part().size()).toList(),
                         "8557 takes two shares and 8559 one: " + emitted);
            checkEquality(LOG, jnt(44), evaluate(emitted).clone().selfVID(null), true);
        } finally {
            Machine.current().network().drop(peerBToo);
        }
    }

    /**
     * A LITERAL SEED OPENS NO EMPTY LANE (Marko, 2026-11-20: "don't use all peers if we don't need to"): three connected
     * peers and a seed of two members take two places, and a place hash deals no member opens no lane. 2 and 3 hash to
     * the two places apart, two lanes of one member each, and 1 and 2 hash to one of them together, one lane. Every peer
     * used to take a lane, and the third was seeded with nothing. Each row: the chain % its lanes % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({2,3}).plus(1).sum() % 2 % 7",
            "start({2,3}).count()       % 2 % 2",
            "start({1,2}).plus(1).sum() % 1 % 5",
    }, delimiter = '%')
    void testALiteralSeedOpensNoEmptyLane(final String source, final int lanes, final int expected) {
        connectAll();
        final Code emitted = PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN,
                                                   ObjmtronSerializer.parse(source.trim()).asCode());
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(lanes, layout.lanes().size(), "a lane per place a member hashes to: " + emitted);
        assertTrue(layout.lanes().stream().noneMatch(lane -> lane.part().isEmpty()), "and no empty one: " + emitted);
        checkEquality(LOG, jnt(expected),
                      evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE RUN AXIS KEEPS A LANE PER PLACE, AND ONE PER EXPONENT AT MOST: every lane holds the whole seed and takes a
     * share of the span's exponent, so a weighted place set is not clamped by the seed's one member, and a span with
     * fewer exponents than places opens no empty lane. Three home shares and three peers are four keys: the three
     * exponents of {0,2} plan three lanes, the home key and two peers, and the two of {0,1} plan two. Each row: the fold
     * % its lanes % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{0,2}plus(1).sum() % 3 % 3",
            "{0,1}plus(1).sum() % 2 % 1",
    }, delimiter = '%')
    void testTheRunAxisIsNotClampedByTheSeed(final String tail, final int lanes, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), "start?place=[local,local,local,peer](0)." + tail);
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(lanes, layout.lanes().size(), "one lane per exponent, across the places: " + emitted);
        checkEquality(LOG, jnt(expected),
                      evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE DEFAULT — no {@code ?place}: the plan's own distributing set (the connected peers), one lane per peer, no home
     * lane, and the master chain every literal seed emits ({@code branch·<combiner>}). This is C0's assertion, re-read where
     * the place axis is received, so a change to the default would be a diff here and not only in the suites that assert it too.
     */
    @Test
    void testTheDefaultEmitsTheLayoutItAlwaysDid() {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code emitted = PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN,
                                                   ObjmtronSerializer.parse("start({1,2,3,4,5,6}).plus(1).sum()").asCode());
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(List.of(PEER), layout.routes(), "the connected set, and no home lane: " + emitted);
        assertEquals(List.of(BRANCH_INST_TID, SUM_INST_TID),
                     layout.ops(), "the default layout is the branch: " + emitted);
        checkEquality(LOG, jnt(27),
                      evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * A PLACE SET THAT CANNOT BE READ IS REFUSED, NOT IGNORED — a decision the author stated and the emitter dropped
     * would compute somewhere other than the listing says. These are the structures the object grammar leaves behind: a
     * bare non-designator ({@code abc}), a value the parser cannot read ({@code \x}), and a quoted {@code str} where a
     * value was required ({@code "ab"}). Each row: the stated value % the key the refusal must name.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "abc   % ?place=abc",
            "\\x   % ?place=\\x",
            "\"ab\" % ?place=\"ab\"",
    }, delimiter = '%')
    void testAnUnreadablePlaceSetIsRefused(final String stated, final String expected) {
        final Code code = ObjmtronSerializer.parse("start?place=" + stated + "({1,2,3,4}).plus(1).sum()").asCode();
        final MTronException refused = assertThrows(MTronException.class,
                                                    () -> PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, code, alone()),
                                                    "a place set that cannot be read must be refused, not ignored: " + stated);
        assertTrue(refused.getMessage().contains(expected),
                   "the refusal names the key and the text it could not read: " + refused.getMessage());
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// THE HOP AXIS — height{arity}
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * THE ARITY CAPS THE FAN-OUT, AND THE FORM IS RESTATED, NEVER THE NUMBER (C6 of the plan). Over three loop peers
     * an uncapped budget takes three children; {@code {2}3} takes two, and the slave states {@code {2}2} — the same
     * arity with the height decremented — on its FOLD. A band restates as a band ({@code {2,4}3} ⇒ {@code {2,4}2}),
     * and a bare or {@code {*}} budget is the schedule that has always been: three children, and a leaf at zero. Each
     * row: the fold % the lanes one node takes % the budget the lane's fold states % the value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5,6,7,8}).plus(1).sum()            % 3 % 0       % 44",
            "start?hop=1({1,2,3,4,5,6,7,8}).plus(1).sum()      % 3 % 0       % 44",
            "start?hop={*}1({1,2,3,4,5,6,7,8}).plus(1).sum()   % 3 % 0       % 44",
            "start?hop={2}3({1,2,3,4,5,6,7,8}).plus(1).sum()   % 2 % {2}2    % 44",
            "start?hop={2,4}3({1,2,3,4,5,6,7,8}).plus(1).sum() % 3 % {2,4}2  % 44",
    }, delimiter = '%')
    void testTheArityCapsTheFanOutAndTheFormIsRestated(final String source, final int lanes, final String budget, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(lanes, layout.lanes().size(), "one lane per child, capped by the arity: " + emitted);
        assertEquals(budget, layout.lane(0).budget(), "the slave restates the same arity one height down: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * EVERY NODE TAKES AT MOST {@code w} CHILDREN — the cap is the axis, not the root's arithmetic: re-planning the
     * lane the root emitted answers two children again, with the form restated one height further down. The lane is
     * re-planned as the machine it is received at plans it, over that machine's peers, which never include itself: a hash
     * re-deals a part over the place set that dealt it to one place, its own.
     */
    @Test
    void testTheArityCapsEveryNodeNotOnlyTheRoot() {
        connectAll();
        final DistributedSweep.Lane root = DistributedSweep.layout(lower(homeAndPeer(),
                                                                         "start?hop={2}3({1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16}).plus(1).sum()")).lane(0);
        assertEquals("{2}2", root.budget(), "the root states the form one height down: " + root.code());
        Machine.current().network().drop(root.authority());
        final Code replanned = Machine.current().compiler().process().rewriter().apply(root.code()).asCode();
        final DistributedSweep.Layout interior = DistributedSweep.layout(replanned);
        assertEquals(2, interior.lanes().size(), "an interior node takes two children too: " + replanned);
        assertEquals("{2}1", interior.lane(0).budget(), "and restates the form once more: " + replanned);
    }

    /**
     * THE BUDGET IS STATED ON THE LANE'S FIRST INSTRUCTION — the code that ships and re-plans says where its metadata
     * lives, so a human and a peer read the same place, and a leaf says {@code ?hop=0} instead of hiding the budget.
     * A copied instruction is not stripped of a budget it carries (the first statement wins); the authored budget here
     * is on the seed, which the lane rebuilds, so the head is the only statement. The master recombines with none of
     * its own.
     */
    @Test
    void testTheBudgetIsStatedOnTheLanesFirstInstruction() {
        connectAll();
        final Code emitted = lower(homeAndPeer(), "start?hop={2}3({1,2,3,4,5,6,7,8}).plus(1).sum()");
        final DistributedSweep.Lane lane = DistributedSweep.layout(emitted).lane(0);
        assertTrue(lane.code().insts().getFirst().tid().hasQ(HOP), "the head states the budget: " + lane.code());
        assertEquals("{2}2", lane.budget(), "the head states the restated form: " + lane.code());
        assertFalse(lane.code().insts().subList(1, lane.code().insts().size()).stream()
                            .anyMatch(inst -> inst.tid().hasQ(HOP)),
                    "no copied instruction carries a budget: " + lane.code());
        assertFalse(emitted.insts().stream().anyMatch(inst -> inst.tid().hasQ(HOP)),
                    "the master recombines with no budget of its own: " + emitted);
    }

    /**
     * THE IDENTITY — a height of zero and an arity of zero are the same point: no level and no branch means
     * {@code D(c) = c}, the original chain byte for byte (§9), and nothing ships. Each row: the whole expression.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?hop=0({1,2,3,4}).plus(1).sum()",
            // an arity of zero in both written forms, on the seed and on the fold: the coefficient ({0}3, read as {2}2 is now
            // that {x}y is tried before the bare {0}; before, {0}3 ended at the {0} and parsed `3(…)` as an instruction, so
            // the row passed only because the broken chain typed no cut) and the pair ([3,0])
            "start?hop={0}3({1,2,3,4}).plus(1).sum()",
            "start({1,2,3,4}).plus(1).sum?hop={0}3()",
            "start({1,2,3,4}).plus(1).sum?hop=[3,0]()",
            "start?hop=[3,0]({1,2,3,4}).plus(1).sum()",
            "start?hop=0({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum()",
    }, delimiter = '%')
    void testNoLevelOrNoBranchIsTheIdentity(final String source) {
        connectAll();
        final Code original = ObjmtronSerializer.parse(source).asCode();
        final Code emitted = PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, original, homeAndPeer());
        assertEquals(original.toString(), emitted.toString(), "the point is the original chain, byte for byte: " + emitted);
        assertTrue(DistributedSweep.layout(emitted).lanes().isEmpty(), "and nothing ships: " + emitted);
    }

    /**
     * THE CHAIN — arity one, the structure that did not exist before C6: each node hands its WHOLE part to exactly one
     * child, so the tree is a line as long as the height. Re-planning the one lane answers one lane again, one height
     * down ({@code [3,1] ⇒ [2,1] ⇒ [1,1]}), and the value is the undistributed fold's to the last link.
     */
    @Test
    void testAChainHandsOffToOneChildAtEachNode() {
        connectAll();
        final Code emitted = lower(homeAndPeer(), "start?hop=[3,1]({1,2,3,4,5,6,7,8}).plus(1).sum()");
        final DistributedSweep.Layout root = DistributedSweep.layout(emitted);
        assertEquals(1, root.lanes().size(), "arity one is a single child: " + emitted);
        assertEquals(8, root.lane(0).part().size(), "and that child takes the whole part: " + emitted);
        assertEquals("[2,1]", root.lane(0).budget(), "the chain restates its own form, one height down: " + emitted);
        final Code second = Machine.current().compiler().process().rewriter().apply(root.lane(0).code()).asCode();
        final DistributedSweep.Layout next = DistributedSweep.layout(second);
        assertEquals(1, next.lanes().size(), "the next node is a link of the same line: " + second);
        assertEquals("[1,1]", next.lane(0).budget(), "the line restates again: " + second);
        checkEquality(LOG, jnt(44), evaluate(emitted).clone().selfVID(null), true);
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// THE RUN PARTITION — a span range is an index set too
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * THE RUN PARTITION — a span range on an instruction is an index set, and with a singleton seed it is the only
     * multiplicity there is: each lane carries the whole seed and the run with its span narrowed to a WORK-weighted
     * subrange of the unroll index ({@code a^[m,n] = Σ a^k}), folds its unrolls through the cut so one partial travels
     * home, the branch recombines through the cut's combiner, and the value is the serial one. Each row: the chain % its
     * value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?place=[local,peer](0).{0,4}plus(1).sum()          % 10",    // 0+1+2+3+4
            "start?place=[local,peer](0).{1,4}plus(1).sum()          % 10",    // 1+2+3+4
            "start?place=[local,peer](0).{0,4}plus(1).mult(10).sum() % 100",   // 10·(0+…+4)
    }, delimiter = '%')
    void testTheRunPartitionFactorsTheUnrollIndex(final String source, final int expected) {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code emitted = lower(homeAndPeer(), source);
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(2, layout.lanes().size(), "the unrolls are factored over the two places: " + emitted);
        assertEquals(List.of(BRANCH_INST_TID, SUM_INST_TID), layout.ops(),
                     "the branch recombines through the cut's combiner: " + emitted);
        assertTrue(layout.lanes().stream().allMatch(lane -> SUM_INST_TID.equals(lane.code().insts().getLast().tid().basePath())),
                   "each lane folds its unrolls through the cut: " + emitted);
        assertEquals("0", layout.lane(0).budget(), "a leaf states 0 on its first instruction: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE RUN PARTITION SPLITS BY THE WORK OF A WALK (Marko, 2026-11-15): each lane traversals its runs from the whole seed,
     * each step once, so a share {@code {a,b}} costs the {@code b} steps it traversals and the {@code b - a + 1} runs it
     * emits, and the lane nearer the top takes fewer runs. Each row: the chain % the lanes' narrowed spans, home first.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?place=[local,peer](0).{0,4}plus(1).sum()   % 0..2|3..4",
            "start?place=[local,peer](0).{1,4}plus(1).sum()   % 1..3|4..4",
            "start?place=[local,peer](0).{0,9}plus(1).sum()   % 0..6|7..9",
    }, delimiter = '%')
    void testTheRunPartitionSplitsByTheWorkOfATraversal(final String source, final String expected) {
        Network.Helper.connect(Machine.current().network(), PEER);
        final DistributedSweep.Layout layout = DistributedSweep.layout(lower(homeAndPeer(), source));
        assertEquals(expected, spans(layout), "the shares of the unroll index: " + layout.emitted());
    }

    /**
     * THE CUTLESS RUN PARTITION — the branch IS the recombination: no combiner, the lanes' narrowed spans are the
     * additive terms, and the value is the unroll's formal sum.
     */
    @Test
    void testTheCutlessRunPartitionIsTheBranchItself() {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code emitted = lower(homeAndPeer(), "start?place=[local,peer](0).{0,4}plus(1)");
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(2, layout.lanes().size(), "the unrolls are factored over the two places: " + emitted);
        assertEquals(List.of(BRANCH_INST_TID), layout.ops(), "the branch is the sum: " + emitted);
        checkEquality(LOG, ObjmtronSerializer.parse("{0,1,2,3,4}"),
                      TransportRewriteHarness.evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE SEED AXIS WINS WHEN THE SEED HAS MEMBERS — the two multiplicities are one funnel, but v1 factors one axis per
     * application: a seed of two members is dealt two ways and each lane runs the whole span, so the value is
     * {@code (0+…+4) + (2+…+6)}. The members differ because a hash deals by content: two equal members are one place's
     * ({0,0} was once dealt one member to each place, by position), and 0 hashes home while 2 hashes to the peer.
     */
    @Test
    void testTheSeedAxisIsFactoredBeforeTheRunAxis() {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code emitted = lower(homeAndPeer(), "start?place=[local,peer]({0,2}).{0,4}plus(1).sum()");
        final DistributedSweep.Layout layout = DistributedSweep.layout(emitted);
        assertEquals(2, layout.lanes().size(), "the two seed members are two lanes: " + emitted);
        assertEquals(List.of(BRANCH_INST_TID, SUM_INST_TID), layout.ops(), "the fold recombines at home: " + emitted);
        checkEquality(LOG, jnt(30), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * EQUAL MEMBERS ARE ONE PLACE'S: a hash deals by content, so a seed of two equal members is received at one place, and a
     * deal that leaves every member at the one home lane is the code that already stands here: it declines.
     */
    @Test
    void testEqualMembersHashToOnePlace() {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code original = ObjmtronSerializer.parse("start?place=[local,peer]({0,0}).plus(1).sum()").asCode();
        final Code emitted = PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, original, homeAndPeer());
        assertEquals(original.toString(), emitted.toString(), "both zeros hash home, so nothing ships: " + emitted);
    }

    /**
     * WHERE THE RUN PARTITION STANDS STILL: a point span ({@code {3}} is a lone compose chain, not an index set) and an
     * open range ({@code +}: no last unroll to plan). Each row: the chain, unchanged.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?place=[local,peer](0).{3}plus(1).sum()",
            "start?place=[local,peer](0).{+}plus(1).sum()",
    }, delimiter = '%')
    void testTheRunPartitionLeavesAPointOrOpenSpanWhereItStands(final String source) {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code original = ObjmtronSerializer.parse(source).asCode();
        final Code emitted = lower(homeAndPeer(), source);
        checkEquality(LOG, original.tryToInst(), emitted.tryToInst(), true);
    }

    /**
     * A RUN PARTITION NEEDS A SECOND PLACE: one home lane is the code that already stands here, so a singleton place
     * set declines even when the span is a range.
     */
    @Test
    void testTheRunPartitionNeedsASecondPlace() {
        final Code original = ObjmtronSerializer.parse("start?place=[local](0).{0,4}plus(1).sum()").asCode();
        final Code emitted = PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, original, alone());
        checkEquality(LOG, original.tryToInst(), emitted.tryToInst(), true);
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// EVERY CUT PLANS THE RUN BEFORE IT
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * EVERY CUT SHIPS ITS RUN — a chain that folds more than once is planned cut by cut: each run ships through its own
     * branch, and its cut's combiner brings the computation home, where the next run starts. A fold answers one obj, so
     * the run after it ships the span range it carries. Over the three loop peers, the connected set being the default
     * place. Each row: the chain % the master's ops % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum()                    % branch,sum,branch,sum            % 86",     // 20+21+22+23
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).prod()                   % branch,sum,branch,prod           % 212520", // 20·21·22·23
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).count()                  % branch,sum,branch,sum            % 4",
            "start({1,2,3,4,5}).plus(1).count().{0,3}mult(2).sum()                  % branch,sum,branch,sum            % 75",     // 5+10+20+40
            "start({1,2,3,4}).sum().{0,3}plus(1).sum()                              % branch,sum,branch,sum            % 46",     // 10+11+12+13
            "start(0).{0,4}plus(1).sum().{0,3}plus(1).sum()                         % branch,sum,branch,sum            % 46",     // 10, then 10+…+13
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum().{0,1}plus(1).sum() % branch,sum,branch,sum,branch,sum % 173",    // 86+87
    }, delimiter = '%')
    void testEveryCutShipsItsRun(final String source, final String ops, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        assertEquals(List.of(ops.trim().split(",")), TransportRewriteHarness.ops(emitted).stream().map(fURI::name).toList(),
                     "each cut's run ships through its own branch: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * THE RUN AFTER A CUT COPIES ITS ONE OBJ TO EVERY LANE — there is no seed to deal, so the branch hands every lane the
     * obj whole, a branch's own semantics, and every lane traversals its WORK-weighted share of the span range and folds it through the cut:
     * over the three loop peers, {@code {0,3}} is {@code {0,1}}, {@code {2,2}} and {@code {3,3}}. No lane holds a part of
     * its own, and each states the leaf's budget on its first instruction.
     */
    @Test
    void testTheRunAfterACutCopiesItsOneObjToEveryLane() {
        connectAll();
        final Code emitted = lower(homeAndPeer(), "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum()");
        final DistributedSweep.Layout second = layoutAt(emitted, 1);
        assertEquals(3, second.lanes().size(), "one lane per peer: " + emitted);
        assertTrue(second.lanes().stream().allMatch(lane -> 0 == lane.weight()),
                   "the branch copies the one obj to every lane: " + emitted);
        assertEquals(BRANCH_INST_TID, second.ops().getFirst(), "a plain branch: " + emitted);
        assertTrue(second.lanes().stream().allMatch(lane -> lane.part().isEmpty()),
                   "no lane holds a part of its own: " + emitted);
        assertEquals("0..1|2..2|3..3", spans(second), "the shares of the unroll index: " + emitted);
        assertTrue(second.lanes().stream().allMatch(lane -> SUM_INST_TID.equals(lane.code().insts().getLast().tid().basePath())),
                   "each lane folds its share through the cut: " + emitted);
        assertEquals("0", second.lane(0).budget(), "a leaf states 0 on its first instruction: " + emitted);
    }

    /**
     * HOME INSTRUCTIONS BEFORE A RUN KEEP ITS ONE OBJ — an instruction that does not float ({@code side} declares no
     * laws, so it is not pure) stays home, and the run after it still splits its index set, however many stand between:
     * each hands on the one obj it takes (a one-obj dom and range, no copies, no unrolls), so the fold's one obj (or a
     * literal of one member, at the head) is still one when the run starts, the branch copies it to every lane, and the
     * lanes split the span range as they do with nothing between. A floatable instruction behind one that stays home
     * stays with it; after it, it floats into the run. Over the three loop peers. Each row: the chain % the master's
     * ops % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().side(plus(1)).{0,3}plus(1).sum()                % branch,sum,side,branch,sum       % 86",     // 20+21+22+23
            "start({1,2,3,4,5}).plus(1).sum().side(plus(1)).side(plus(1)).{0,3}plus(1).prod() % branch,sum,side,side,branch,prod % 212520", // 20·21·22·23
            "start({1,2,3,4,5}).plus(1).sum().plus(1).side(plus(1)).{0,3}plus(1).sum()        % branch,sum,plus,side,branch,sum  % 90",     // 21+22+23+24
            "start({1,2,3,4,5}).plus(1).sum().side(plus(1)).plus(1).{0,3}plus(1).sum()        % branch,sum,side,branch,sum       % 90",
            "start(5).side(plus(1)).{0,3}plus(1).sum()                                        % start,side,branch,sum            % 26",     // 5+6+7+8
    }, delimiter = '%')
    void testHomeInstructionsBeforeARunKeepItsOneObj(final String source, final String ops, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        assertEquals(List.of(ops.trim().split(",")), TransportRewriteHarness.ops(emitted).stream().map(fURI::name).toList(),
                     "the home instructions stay home and the run after them ships: " + emitted);
        final DistributedSweep.Layout run = layoutAt(emitted, branches(emitted).size() - 1);
        assertTrue(run.lanes().stream().allMatch(lane -> 0 == lane.weight()),
                   "the branch copies the one obj to every lane: " + emitted);
        assertEquals("0..1|2..2|3..3", spans(run), "the lanes split the span range: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * A RUN AFTER PRINT SHIPS — print is effectful, so it stays home, and its range carries the type it takes
     * ({@code A{?} ⇒ A{*}}, as {@code to}'s does), so the run after it is read at that type and ships through its own
     * layout. That {@code {*}} range promises no one obj, so a partition deals what print hands on by hash rather than a
     * branch copying it to every lane. Over the three loop peers. Each row: the chain % the master's ops % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().print(_).{0,3}plus(1).sum()                 % branch,sum,print,partition,sum      % 86",
            "start({1,2,3,4,5}).plus(1).sum().side(plus(1)).print(_).{0,3}plus(1).prod()  % branch,sum,side,print,partition,prod % 212520",
    }, delimiter = '%')
    void testARunAfterPrintShips(final String source, final String ops, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        assertEquals(List.of(ops.trim().split(",")), TransportRewriteHarness.ops(emitted).stream().map(fURI::name).toList(),
                     "print stays home and the run after it ships: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * A RUN THAT TURNS ONE OBJ INTO MANY DEALS WHAT IT TURNS IT INTO — the run after order's fold has one obj, its sorted
     * lst, and no index set, so the run's leading flatmapper ({@code merge}, which unrolls the lst into the ints its
     * indices hold) stays home, and the rest of the run ships through a partition that deals the unrolled ints by hash.
     * Over the three loop peers. Each row: the chain % the master's ops % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(10).order(neg()).merge().plus(1).sum()  % branch,kmerge,merge,partition,sum % 70", // 12+…+16
            "start({1,2,3,4,5}).plus(10).order().merge().plus(1).prod()      % branch,kmerge,merge,partition,prod % 524160", // 12·13·14·15·16
    }, delimiter = '%')
    void testALeadingFlatmapperOverOneObjStaysHome(final String source, final String ops, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        assertEquals(List.of(ops.trim().split(",")), TransportRewriteHarness.ops(emitted).stream().map(fURI::name).toList(),
                     "merge unrolls the sorted lst at home and the run after it ships: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * ONE OBJ AND NO INDEX SET STAYS HOME — the run after a fold has one obj and, with no span range and no point,
     * nothing to factor, so dealing it would hand the whole run to one lane: a round trip and no parallelism. A point
     * span ({@code {3}}, one compose chain) is no index set either. The run before still ships. Each row: the chain %
     * its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().plus(10).prod()  % 30",
            "start({1,2,3,4,5}).plus(1).sum().{3}plus(1).sum() % 23",
    }, delimiter = '%')
    void testARunWithOneObjAndNoIndexSetStaysHome(final String source, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        assertEquals(1, branches(emitted).size(), "only the first run ships: " + emitted);
        assertEquals(BRANCH_INST_TID, emitted.insts().getFirst().tid().basePath(), "and it is the first: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * A RUN STATES ITS OWN AXES, AND ONE THAT STATES NONE KEEPS THOSE OF THE RUN BEFORE IT — a statement governs from
     * where it stands onward. {@code ?hop=0} on the last fold keeps only that run home, though its span range or its
     * computed prefix would otherwise ship it; at the head, or on the first fold, it reaches every run after it, so
     * nothing ships. Behind a keyed branch, a reducer after a span range that stays home once folded each obj alone and
     * answered 20 here, typer checks on or off (Marko, 2026-11-18: a bug), and the first row stated its barrier
     * ({@code sum?int<=int{*}}) as a workaround until it answered 86 unaided (2026-12-02). Each row: the chain % how
     * many runs ship % its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum?hop=0()                                        % 1 % 86",
            "start({1,2,3}).plus(1).sum().repeat(code=>+1,until=>loop().?>20,emit=>true).plus(10).sum?hop=0() % 1 % 649",
            "start?hop=0({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum()                                       % 0 % 86",
            "start({1,2,3,4,5}).plus(1).sum?hop=0().{0,3}plus(1).sum()                                       % 0 % 86",
    }, delimiter = '%')
    void testARunStatesItsOwnAxesOrKeepsThoseBeforeIt(final String source, final int shipped, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        assertEquals(shipped, branches(emitted).size(), "the runs that ship: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
    }

    /**
     * A FOLD AFTER A SPAN RANGE HELD HOME IS TYPED BY THE RUN (the 11-19 span-range handoff): behind the branch a shipped
     * run answers through, the tail's last fold compiles bound, a gather of the run's type, where it once compiled with no
     * dom and folded each obj alone ({20,21,22,23} for 86). Each row: the chain % the dom its last fold compiles to.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum?hop=0()          % /m/int{*}",
            "start({1,2,3,4,5}).plus(1).sum().{0,3}plus?place=[local](1).sum()  % /m/int{*}",
            "start({1.5,2.5}).plus(1.0).sum().{0,3}plus(1.0).sum?hop=0()        % /m/real{*}",
    }, delimiter = '%')
    void testAFoldAfterASpanRangeIsTypedByTheRun(final String source, final String dom) {
        connectAll();
        final Code compiled = lower(homeAndPeer(), source).resolve(noobj());
        final Inst fold = compiled.insts().getLast();
        checkEquality(LOG, bool(true), bool(fold.hasf()), true);
        checkEquality(LOG, str(dom.trim()), str(Obj.Helper.specificTypeId(fold.dom()).one() + "{" + fold.dom().c() + "}"), true);
    }

    /**
     * A POINT IS SPLIT ACROSS THE LANES — {@code a{p}} is p copies of one term and points add across a branch, so with one
     * obj to start from the copies are the index set: every lane takes the whole obj and an even share of the point
     * ({@code {5}} over the three loop peers is 2, 2 and 1), folds its copies through the cut, and the master recombines.
     * At the head the lanes are seeded; after a fold the branch copies the obj. Each row: the chain % the lanes' points %
     * its value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3,4,5}).plus(1).sum().id{5}().plus(10).prod()  % 2|2|1 % 24300000", // 30^5
            "start({1,2,3,4,5}).plus(1).sum().id{5}().plus(10).count() % 2|2|1 % 5",
            "start(20).id{5}().plus(10).prod()                         % 2|2|1 % 24300000",
            "start(20).plus{5}(1).prod()                               % 2|2|1 % 4084101",  // 21^5
    }, delimiter = '%')
    void testAPointIsSplitAcrossTheLanes(final String source, final String points, final int expected) {
        connectAll();
        final Code emitted = lower(homeAndPeer(), source);
        final DistributedSweep.Layout last = layoutAt(emitted, branches(emitted).size() - 1);
        assertEquals(points.trim(), last.lanes().stream()
                .map(lane -> lane.code().insts().stream().map(inst -> inst.tid().p()).filter(point -> !point.isOne())
                        .map(point -> String.valueOf(point.min())).findFirst().orElse("1"))
                .collect(Collectors.joining("|")), "the shares of the point: " + emitted);
        checkEquality(LOG, jnt(expected), evaluate(emitted).clone().selfVID(null), true);
        // AND THE LAYOUT READ BACK FROM ITS WIRE FORM ANSWERS THE SAME: a lane reaches its peer as text, so a point the
        // writer drops is a point the peer never runs, and the loop transport, handing objects over, never sees it
        final Code wired = ObjmtronSerializer.parse(ObjmtronSerializer.single().write(emitted)).asCode();
        checkEquality(LOG, jnt(expected), evaluate(wired).clone().selfVID(null), true);
    }

    /**
     * A PLACE SET STATED AT THE HEAD GOVERNS EVERY RUN — over one loop peer, {@code ?place=[local,peer]} gives the second
     * run its home lane too, where the connected set alone would be one place and the run partition would decline.
     */
    @Test
    void testAPlaceSetStatedAtTheHeadGovernsEveryRun() {
        Network.Helper.connect(Machine.current().network(), PEER);
        final Code emitted = lower(homeAndPeer(), "start?place=[local,peer]({1,2,3,4,5}).plus(1).sum().{0,3}plus(1).sum()");
        final DistributedSweep.Layout second = layoutAt(emitted, 1);
        assertEquals(2, second.lanes().size(), "the inherited place set is two places: " + emitted);
        assertTrue(second.lane(0).local(), "the home place's share comes first: " + emitted);
        assertEquals(PEER, second.lane(1).authority(), "then the peer: " + emitted);
        assertEquals("0..2|3..3", spans(second), "the shares of the unroll index: " + emitted);
        checkEquality(LOG, jnt(86), evaluate(emitted).clone().selfVID(null), true);
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// THE ENVIRONMENTS AND THE ONE LOWERING
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * The {@link Env} the {@code ?place} emitter is a function of: the live peer map (so a {@code loop://} lane is a
     * real shipped lane), the live roster, and one synthetic authority — a test VM listens on nothing, and a machine
     * that answers nowhere has no place to be the home lane's.
     */
    private static Env homeAndPeer() {
        final Machine machine = Machine.current();
        return Env.of(machine.network().peers(), machine.network().machines(), Set.of(MINE));
    }

    /**
     * A peerless machine that still answers: the lanes case, with no connected set at all.
     */
    private static Env alone() {
        return Env.of(rec(), rec(), Set.of(MINE));
    }

    /**
     * The three loop peers the hop rows fan out over — more than a {@code {2}} cap takes, so the cap is visible, and
     * none of them a forked process: the local transport, exactly as the place rows connect one.
     */
    private static void connectAll() {
        Network.Helper.connect(Machine.current().network(), PEER);
        Network.Helper.connect(Machine.current().network(), PEER_B);
        Network.Helper.connect(Machine.current().network(), PEER_C);
    }

    /**
     * Lower a chain through the law shard plan against {@code env} — the emitter as a function of
     * {@code (plan, code, env)}, with no rewriter dispatch and no connect.
     */
    private static Code lower(final Env env, final String source) {
        return PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN,
                                     ObjmtronSerializer.parse(source).asCode(), env);
    }

    /**
     * The value of a code, as the harness reads it (a distributed computation's answer).
     */
    private static Obj evaluate(final Code code) {
        return TransportRewriteHarness.single(TransportRewriteHarness.evaluate(code));
    }

    /**
     * The indices of the layouts an emitted chain holds — one per run that shipped (BranchInst#isLayout).
     */
    private static List<Integer> branches(final Code emitted) {
        return IntStream.range(0, emitted.insts().size())
                .filter(i -> BranchInst.isLayout(emitted.insts().get(i)))
                .boxed().toList();
    }

    /**
     * The layout of the {@code k}-th keyed branch: the reader peels the first one it meets, so it reads the chain from
     * that branch on.
     */
    private static DistributedSweep.Layout layoutAt(final Code emitted, final int k) {
        return DistributedSweep.layout(code(emitted.insts().subList(branches(emitted).get(k), emitted.insts().size())));
    }

    /**
     * EACH LANE HOLDS WHAT HASH PLACES THERE (Marko, 2026-11-28: a deal is partition with p = hash(places)): every
     * member of a seeded lane's part hashes, over {@code places} (a home lane's label being {@code local/i}), to the
     * place the lane runs at, as the instruction answers at run time.
     */
    private static void hashed(final DistributedSweep.Layout layout, final String places) {
        final Obj weighted = ObjmtronSerializer.parse(places);
        final Inst hash = instB(HASH_INST_TID, lst(List.of(weighted)));
        int home = 0;
        for (final DistributedSweep.Lane lane : layout.lanes()) {
            final fURI at = lane.local() ? f("local/" + home++) : lane.authority();
            for (final Obj member : lane.part())
                assertEquals(at, hash.apply(member.c(cInt.ONE())).uriValue(),
                             "a member is seeded where it hashes to: " + member + " in " + layout.emitted());
        }
    }

    /**
     * Each lane's narrowed span, {@code min..max}, joined in lane order.
     */
    private static String spans(final DistributedSweep.Layout layout) {
        return layout.lanes().stream()
                .map(lane -> lane.code().insts().stream().map(inst -> inst.tid().s()).filter(span -> !span.isOne())
                        .map(span -> span.min() + ".." + span.max()).findFirst().orElse("no span"))
                .collect(Collectors.joining("|"));
    }
}
