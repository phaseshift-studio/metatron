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

package studio.phaseshift.metatron.isa.m.math.cat;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.algebra.rewrite.plan.*;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;
import studio.phaseshift.metatron.isa.m.mach.network.TransportRewriteHarness;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Signatures;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

/**
 * The geometry coordinate (§11.4, Phase 5): an abstraction's {@code where} is the α place-class word — the places the
 * code can be distributed TO, read off the machine's connected peers, never its origin. With no reach there is no word,
 * and the distribution rewrite ({@code law_shard}) is not a live morphism: a rewrite that cannot move code is the
 * identity, so it is pruned from the path's out-edges (§4 liveness).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class AbstractPlacementTest extends AbstractInstSetTest {

    public AbstractPlacementTest() {
        super(catInstSet::new);
    }

    @BeforeEach
    public void clearNetwork() {
        Machine.write(Network.ROOT_ROSTER, rec(mutableMap()));
        Machine.current().network().write(f(PEER), noobj());
    }

    /**
     * Leave the network as the test found it: every connect a test made (ginger.local, localhost, and the demand row's
     * ginger and booger) and the roster it declared. The methods of a class share the root's network, so a connect left
     * behind makes a later test's lone machine shard.
     */
    @AfterEach
    public void clearConnects() {
        Machine.write(Network.ROOT_ROSTER, rec(mutableMap()));
        Machine.current().network().write(f(PEER), noobj());
    }

    /**
     * No reach, no word: a machine with nothing connected lifts to an abstraction with no place-class word.
     */
    @Test
    public void testNoReachNoWord() {
        final Code code =
                ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum()").asCode();
        final Obj abstraction = catInstSet.ABSTRACTION_TYPE.constructor().apply(code);
        assertTrue(abstraction.isRec(), "the code lifts: " + abstraction);
        assertTrue(abstraction.asRec().at(uri(WHERE)).isNoObj(), "no peers → no place-class word: " + abstraction);
    }

    /**
     * A connected peer is the word: the place the code can ship to, one entry per distinct host.
     */
    @Test
    public void testConnectedPeerIsTheWord() {
        Network.Helper.connect(Machine.current().network(), f("loop://ginger.local:8555"));
        final Code code =
                ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum()").asCode();
        final Obj abstraction = catInstSet.ABSTRACTION_TYPE.constructor().apply(code);
        final Obj word = abstraction.asRec().at(uri(WHERE));
        assertTrue(word.isLst() && 1 == word.asLst().count(), "the word is the connected peer: " + word);
        final Obj member = word.asLst().elements().findFirst().orElse(noobj());
        assertTrue(member.isRec(), "the word member is a place: " + member);
        assertEquals(f("//ginger.local"), Place.of(member.asRec()).obj(), "the word names the peer, not the origin");
    }

    /**
     * Liveness (§4): {@code law_shard} is a live out-edge only when there is reach — with nothing connected it is the
     * identity and is pruned; a connected peer makes it live.
     */
    @Test
    public void testLawShardRequiresReach() {
        final Code code =
                ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum()").asCode();
        final Obj unpeered = catInstSet.PATH_TYPE.constructor().apply(code);
        assertTrue(unpeered.asRec().at(uri("law_shard")).isNoObj(), "no peers → law_shard is pruned: " + unpeered);
        Network.Helper.connect(Machine.current().network(), f("loop://ginger.local:8555"));
        final Obj peered = catInstSet.PATH_TYPE.constructor().apply(code);
        assertTrue(peered.asRec().has(uri("law_shard")), "a connected peer makes law_shard live: " + peered);
    }

    /**
     * An abstraction carrying a place-class word is a valid {@code abstraction::T}.
     */
    @Test
    public void testAbstractionWithWordIsAbstractionT() {
        Network.Helper.connect(Machine.current().network(), f("loop://ginger.local:8555"));
        final Code code =
                ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum()").asCode();
        final Obj abstraction = catInstSet.ABSTRACTION_TYPE.constructor().apply(code);
        assertTrue(
                abstraction.test(catInstSet.ABSTRACTION_TYPE),
                "an abstraction with a word is abstraction::T: " + abstraction);
    }

    /**
     * The structure half of {@code law_shard}'s guard, judged with reach present: a keyed fold's combiner is pointwise,
     * computed from its spec's folds — count, sum and order recombine, and a bare key does not. A mean recombines
     * through itself after its lift (menu entry J), alone or per key, and a key that reads the point coefficient ({@code cc()}) keeps
     * the group home.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "start({1,2,3}).mean()  % true",
                "start({1,2,3}).group([mod(2)=>count()])                   % true",
                "start({1,2,3}).plus(1).group([mod(2)=>sum()])             % true",
                "start({1,2,3}).group([mod(2)=>group([mod(3)=>sum()])])    % true",
                "start({1,2,3}).group([mod(2)=>mean()])                    % true",
                "start({1,2,3}).group([cc()=>count()])                     % false",
                "start({1,2,3}).group([cc()=>mean()])                      % false",
                "start({1,2,3}).group([mod(2)=>mean(),mod(3)=>count()])    % false",
                "start({1,2,3}).group([mod(2)=>sum(),mod(3)=>sum()])       % true",
                "start({1,2,3}).group([mod(2)=>sum(),mod(3)=>count()])     % false",
                "start({1,2,3}).group([mod(2)=>order(_)])                  % true",
                "start({1,2,3}).group([mod(2)=>_])                         % false",
                "start({[a=>1],[b=>2]}).sum()                              % true",
            },
            delimiter = '%')
    void testShardStructurePruning(final String code, final boolean live) {
        Network.Helper.connect(Machine.current().network(), f("loop://localhost:8555"));
        final Obj path = catInstSet.PATH_TYPE.constructor().apply(ObjmtronSerializer.parse(code));
        checkEquality(LOG, bool(path.asRec().has(uri("law_shard"))), bool(live), true);
    }

    /**
     * The realized placement: a shipped shard writes {@code path.where} = {@code {[span=>at] => [peer place]}}.
     */
    @Test
    public void testLoweredShardCarriesRealizedWhere() {
        Network.Helper.connect(Machine.current().network(), f("loop://localhost:8555"));
        final Code code =
                ObjmtronSerializer.parse("start({1,2,3,4,5,6}).plus(1).sum()").asCode();
        final Obj lifted = catInstSet.realized(PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN, code));
        assertTrue(
                lifted.isRec() && lifted.asRec().has(uri(WHERE)), "a shipped shard writes a realized where: " + lifted);
        final Obj places =
                lifted.asRec().at(uri(WHERE)).asRec().values().findFirst().orElse(noobj());
        assertEquals(
                "[//localhost:8555=>1]",
                places.toString(),
                "the AT span maps to the one place that ran, with the lane it ran: " + lifted);
    }

    /**
     * A HOME LANE'S KEY IS READ, NOT SKIPPED BY FAILURE — {@code ?place=[local,peer]} emits a home lane (the lane at
     * distance zero, no move) beside the peer's. The realized read-back must traversal the home key as the local place,
     * a path rather than a host, so no authority is ever asked of it. The local place is {@link Places#self()}, which a
     * listener-less test VM does not have: the peer is what this row can assert, and the home lane's own key is the
     * branch's first, asserted first.
     */
    @Test
    public void testLoweredShardWithAHomeLaneReadsTheAddresslessRoute() {
        Network.Helper.connect(Machine.current().network(), f("loop://localhost:8555"));
        // a synthetic home authority: a test VM listens on nothing, so `local` would name no place on its own
        final Env env = Env.of(
                Machine.current().network().peers(),
                Machine.current().network().machines(),
                java.util.Set.of(f("loop://mantis:8555")));
        final Code emitted = PlanInterpreter.apply(
                PlanInterpreter.SHARD_PLAN,
                ObjmtronSerializer.parse("start?place=[local,peer]({1,2,3,4,5,6}).plus(1).sum()")
                        .asCode(),
                env);
        // the home lane is the lane with no place: no move, as a home lane gets none (BranchInst#lanes)
        assertTrue(
                BranchInst.lanes(emitted.insts().getFirst()).getFirst().home(), "the home lane runs here: " + emitted);
        final Obj lifted = catInstSet.realized(emitted);
        assertTrue(lifted.isRec() && lifted.asRec().has(uri(WHERE)), "a home lane writes a realized where: " + lifted);
        final Obj places =
                lifted.asRec().at(uri(WHERE)).asRec().values().findFirst().orElse(noobj());
        assertEquals(
                "[local=>1,//localhost:8555=>1]",
                places.toString(),
                "both lanes are realized: the home one as `local`, the shipped one by its authority: " + lifted);
    }

    /**
     * THE REALIZED DEMANDS, NOT JUST WHO RAN — {@code ?place=[//ginger,//ginger,//booger]} asks ginger for two shares
     * and booger for one, and the emitted layout runs exactly that: a computed bag (what {@code side} hands on) is dealt
     * by a partition whose hash weighs ginger two (Marko, 2026-11-28: a bias is hash's weights), so {@code path.where}
     * records the COUNTS against the designators: {@code [[span=><at]=>[//ginger:8555=>2,//booger:8555=>1]]}. This is
     * the realized share count the emitter clamped to, not the declared band — the rec is the weighted {@code ?place}
     * written form, so the read-back is a place set again. A LITERAL seed is dealt when it is planned, by the same weights,
     * and its branch's lanes hold the parts the deal made: each realizes one share.
     */
    @Test
    public void testRealizedWhereRecordsTheRealizedDemands() {
        Network.Helper.connect(Machine.current().network(), f("loop://ginger:8555"));
        Network.Helper.connect(Machine.current().network(), f("loop://booger:8555"));
        final Code emitted = PlanInterpreter.lower(
                PlanInterpreter.SHARD_PLAN,
                ObjmtronSerializer.parse(
                                "start?place=[//ginger,//ginger,//booger]({1,2,3,4,5,6}).side(plus(1)).plus(1).sum()")
                        .asCode());
        final Obj lifted = catInstSet.realized(emitted);
        final Obj demands =
                lifted.asRec().at(uri(WHERE)).asRec().values().findFirst().orElse(noobj());
        assertEquals(
                "[//ginger:8555=>2,//booger:8555=>1]",
                demands.toString(),
                "each realized place carries the shares it actually ran: " + lifted);
        assertEquals(2, demands.asRec().jvm().size(), "and only the places that ran are recorded: " + lifted);
        final Obj literal = catInstSet.realized(PlanInterpreter.lower(
                PlanInterpreter.SHARD_PLAN,
                ObjmtronSerializer.parse("start?place=[//ginger,//ginger,//booger]({1,2,3,4,5,6}).plus(1).sum()")
                        .asCode()));
        assertEquals(
                "[//ginger:8555=>1,//booger:8555=>1]",
                literal.asRec()
                        .at(uri(WHERE))
                        .asRec()
                        .values()
                        .findFirst()
                        .orElse(noobj())
                        .toString(),
                "a literal deal's lanes hold their parts, one share apiece: " + literal);
    }

    /**
     * A lower that ships nothing writes no {@code where}: copy on a fold that is not idempotent declines, so no
     * {@code branch} is emitted and the code stays un-rec'd.
     */
    @Test
    public void testUnshippedLowerHasNoWhere() {
        Network.Helper.connect(Machine.current().network(), f("loop://localhost:8555"));
        final Code code = ObjmtronSerializer.parse("start?split=copy({1,2,3,4,5,6}).plus(1).sum()")
                .asCode();
        final Obj lifted = catInstSet.realized(PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN, code));
        assertTrue(lifted.isCode(), "an unshipped lower leaves the code as-is (no realized where): " + lifted);
    }

    /**
     * A DECLARED (ROSTER) MACHINE IS KNOWLEDGE, NOT REACH: with nothing connected it is no distribution candidate, so the
     * place-class word is empty and {@code law_shard} is not live. Peers are explicit (Marko, 2026-11-23): a suite that
     * needs them connects them, e.g. {@code *~::net/roster/machine/+/mtron/ws.-<[host=>_].as(ws_client::T)} in a
     * {@code @BeforeAll}, and a roster machine is a target only when a place set names it ({@code //host}).
     */
    @Test
    public void testRosterMachineAloneIsNoReach() {
        Machine.write(
                Network.ROOT_ROSTER,
                rec(mutableMap(
                        uri(MACHINE),
                        rec(mutableMap(
                                uri("known.test"), rec(uri(MTRON), rec(uri(WS), uri("ws://known.test:8555"))))))));
        final Code code =
                ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum()").asCode();
        final Obj abstraction = catInstSet.ABSTRACTION_TYPE.constructor().apply(code);
        checkEquality(LOG, noobj(), abstraction.asRec().at(uri(WHERE)), true);
        final Obj path = catInstSet.PATH_TYPE.constructor().apply(code);
        checkEquality(LOG, noobj(), path.asRec().at(uri("law_shard")), true);
    }

    /**
     * A FIRST RUN DOES NOT REACH THE ROSTER EITHER: a place set stated on a later cut lets the chain past the
     * lone-machine guard, but the first run's place set is still the peer enum, the connected set, so with nothing connected
     * it declines rather than plan onto a machine the roster only knows. The later run's {@code [peer]} declines too,
     * so nothing ships.
     */
    @Test
    public void testALaterPlaceSetDoesNotLetTheRosterIn() {
        Machine.write(
                Network.ROOT_ROSTER,
                rec(mutableMap(
                        uri(MACHINE),
                        rec(mutableMap(
                                uri("known.test"), rec(uri(MTRON), rec(uri(WS), uri("ws://known.test:8555"))))))));
        final Code code = ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum().{0,3}plus(1).sum?place=[peer]()")
                .asCode();
        final Obj lifted = catInstSet.realized(PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN, code));
        assertTrue(lifted.isCode(), "nothing connected, so nothing ships, roster or not: " + lifted);
    }

    /**
     * A ROSTER MACHINE IS A TARGET WHEN A PLACE SET NAMES IT: knowledge becomes a candidate exactly when the author
     * writes it ({@code //host}), connected or not, so the fold ships its one share to the machine's roster transport. The
     * host is undotted because a bare {@code //host} in mtron ends at a dot; a dotted host is named through a prefix
     * alias.
     */
    @Test
    public void testANamedRosterMachineIsATarget() {
        Machine.write(
                Network.ROOT_ROSTER,
                rec(mutableMap(
                        uri(MACHINE),
                        rec(mutableMap(uri("known"), rec(uri(MTRON), rec(uri(WS), uri("ws://known:8555"))))))));
        final Obj lifted = catInstSet.realized(PlanInterpreter.lower(
                PlanInterpreter.SHARD_PLAN,
                ObjmtronSerializer.parse("start?place=[//known]({1,2,3,4}).plus(1).sum()")
                        .asCode()));
        final Obj demands =
                lifted.asRec().at(uri(WHERE)).asRec().values().findFirst().orElse(noobj());
        assertEquals(
                "[//known:8555=>1]", demands.toString(), "the named machine takes the fold's one share: " + lifted);
    }

    /**
     * {@code ?hop=0} opts the fold out, so {@code law_shard} is a proof of identity — pruned even with reach present.
     */
    @Test
    public void testZeroHopPrunesDistribution() {
        Network.Helper.connect(Machine.current().network(), f("loop://localhost:8555"));
        final Code code =
                ObjmtronSerializer.parse("start?hop=0({1,2,3,4}).plus(1).sum()").asCode();
        final Obj path = catInstSet.PATH_TYPE.constructor().apply(code);
        assertTrue(path.asRec().at(uri("law_shard")).isNoObj(), "?hop=0 opts the fold out: " + path);
    }

    /**
     * The parser memo must not leak a q from one parse into the next: a {@code ?hop=0} on one source must not make
     * the next source's seed carry it (the position-keyed memo was cleared by buffer identity, which two consecutive
     * parses can defeat).
     */
    @Test
    public void testHopQDoesNotLeakAcrossParses() {
        final Code first =
                ObjmtronSerializer.parse("start?hop=0({1,2,3,4}).plus(1).sum()").asCode();
        assertTrue(first.insts().getFirst().tid().hasQ(HOP), "the first parse declares ?hop=0: " + first);
        final Code second =
                ObjmtronSerializer.parse("start({1,2,3,4}).plus(1).sum()").asCode();
        assertFalse(second.insts().getFirst().tid().hasQ(HOP), "?hop=0 must not leak into the next parse: " + second);
    }

    /**
     * The declared-liveness test (§4): a scheme is connectable only when its connector resolves in the ISA; an unknown
     * scheme never is.
     */
    @Test
    public void testSchemeSignatureResolves() {
        assertTrue(Signatures.resolves("ws"), "the ws connector resolves: /m/web/ws/ws_client");
        assertFalse(Signatures.resolves("nope"), "an unknown scheme has no connector");
    }

    /**
     * A place is an admissible candidate when some authority's scheme has a connector in the ISA.
     */
    @Test
    public void testPlaceAdmissibility() {
        Machine.write(
                Network.ROOT_ROSTER,
                rec(mutableMap(
                        uri(MACHINE),
                        rec(mutableMap(
                                uri("ginger.local"), rec(uri(MTRON), rec(uri(WS), uri("ws://ginger.local:8555"))))))));
        final Obj place = Places.place(uri("//ginger.local"));
        assertTrue(Places.admissible(place), "a ws place is admissible: " + place);
    }

    /**
     * {@code move}: a cut-less plan with a {@code chain} decision ships the whole code to the target place — the
     * receiver re-plans it. Over a loop peer the shipped program evaluates locally, so the value is the local fold's.
     */
    @Test
    public void testMoveShipsWholeCodeToTarget() {
        Network.Helper.connect(Machine.current().network(), f("loop://localhost:8555"));
        final Code code = ObjmtronSerializer.parse("start(5).plus(1)").asCode();
        final Code emitted = PlanInterpreter.bind(
                PlanBuilder.plan("move")
                        .where(Placement.chain(f("loop://localhost:8555"), Span.at()))
                        .create(),
                code);
        checkEquality(
                LOG,
                jnt(6),
                TransportRewriteHarness.single(TransportRewriteHarness.evaluate(emitted))
                        .clone()
                        .selfVID(null),
                true);
    }
}
