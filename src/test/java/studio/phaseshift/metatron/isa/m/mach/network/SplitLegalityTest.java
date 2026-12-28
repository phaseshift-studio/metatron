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
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlanInterpreter;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.math.cat.CatTheoryCompiler;
import studio.phaseshift.metatron.isa.m.parser.mFluent;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.BOOL_TID;
import static studio.phaseshift.metatron.Tokens.SPLIT;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * {@code ?split} AT THE EMITTER (C7 of {@code distributed-qparams-implementation.md}): the plan's partition axis is READ
 * — chain order, earliest statement, the plan's own route failing that — and only the two kinds whose premise this
 * emitter can check are LOWERED. {@code stream} is the identity, and its deal is hash's (Marko, 2026-11-28: a deal is
 * partition with p = hash(places)), each member placed at the peer it hashes to; {@code copy} is the whole seed on every
 * lane, a branch's own semantics, legal only when the cut's combiner declares {@code idempotent}; and
 * {@code block}/{@code key}/{@code owner}/{@code index} DECLINE to the unchanged chain, because their premises
 * (order, a key, an addressed seed, a generator) are not held here and a different-but-plausible layout would compute
 * an answer the listing does not say. A BRANCH states no {@code ?split} at all: the deal it once stated is a
 * partition's, and a branch that states one fails by name.
 *
 * <p><b>Why a fold is built here.</b> No shipped instruction declares an idempotent REDUCER: {@code or}/{@code and}
 * on a {@code bool} declare {@code idempotent} but are mappers ({@code bool⇒bool}), so they never reach the cut, and
 * every shardable fold ({@code sum}, {@code count}, the keyed folds) is non-idempotent. The legal-copy row therefore
 * declares one beside its body ({@link InstBuilder#create()}), the same {@code ?decq} route every shipped claim
 * takes — the production gate is exercised for real, with the one fold the tree does not ship.
 *
 * <p><b>Hermetic.</b> {@code loop://} peers only (the {@link PlacementEquivalenceTest} pattern): no forked process and
 * no cluster, and the emitter is lowered as the function of {@code (plan, code, env)} it is (C4's boundary).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class SplitLegalityTest extends AbstractMetatronTest {

    /**
     * The two loop peers a split row fans out over.
     */
    private static final fURI PEER = f("loop://localhost:8555");
    private static final fURI GINGER = f("loop://ginger:8555");
    /**
     * A stated home authority — a test VM listens on nothing.
     */
    private static final fURI MINE = f("loop://mantis:8555");

    /**
     * The whole fold that is OR: idempotent, so replicating its seed onto every lane is sound. No shipped set declares
     * it.
     */
    private static Inst disjoin;

    @BeforeEach
    void setup() {
        InstSet.importInstSet(f("/m/math"));
        InstSet.importInstSet(f("/m/math/cat"));
        Machine.current().compiler(CatTheoryCompiler.single());
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, Typer.defaultsOn(flag)));
        Network.Helper.connect(Machine.current().network(), PEER);
        Network.Helper.connect(Machine.current().network(), GINGER);
        disjoin = InstBuilder.build()
                .tid(f("/m/inst/disjoin"), "the idempotent disjunction fold")
                .dom(BOOL_TID.maybeSome(), "zero or more bools").rng(BOOL_TID, "one disjoined bool")
                .argLst().seed(bool(false))
                .body((lhs, inst) -> bool(lhs.stream().anyMatch(Obj::boolValue)))
                .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                .create();
        // A LANE IS COMPILED WHERE IT RUNS, so the fold must resolve by name there: publish the definition at its
        // contract address, as an instruction set's mount does
        PendingWrites.publish(disjoin.tid());
    }

    @AfterEach
    void teardown() {
        Machine.current().network().drop(PEER);
        Machine.current().network().drop(GINGER);
    }

    /**
     * STREAM IS THE IDENTITY — no key, the bare kind, and the unbounded coefficient are the SAME emission, byte for
     * byte: one part per lane, each member seeded into the lane of the peer it hashes to (Marko, 2026-11-28: the deal is
     * hash's, by content, where the stride it replaced dealt by position). Each row: the stated value (empty for no
     * key).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "'   '",
            "stream",
            "{*}stream",
    }, delimiter = '%')
    void testStreamIsTheIdentity(final String stated) {
        final DistributedSweep.Layout plain = DistributedSweep.layout(lower("start({1,2,3,4,5,6}).plus(1).sum()"));
        final DistributedSweep.Layout splitted = DistributedSweep.layout(
                lower("start" + (stated.isBlank() ? "" : "?split=" + stated) + "({1,2,3,4,5,6}).plus(1).sum()"));
        assertEquals(plain.routes(), splitted.routes(), "?split=" + stated + " ships to the same places: " + splitted.emitted());
        assertEquals(plain.ops(), splitted.ops(), "the master's chain is untouched: " + splitted.emitted());
        assertEquals(parts(plain), parts(splitted), "the same slices, not a second part count: " + splitted.emitted());
        assertEquals(budgets(plain), budgets(splitted), "and the same hop budgets: " + splitted.emitted());
        assertEquals(List.of(BRANCH_INST_TID, SUM_INST_TID),
                     splitted.ops(), "the layout, stated: a literal seed is dealt when it is planned: " + splitted.emitted());
        assertEquals(List.of(0L, 0L), splitted.lanes().stream().map(DistributedSweep.Lane::weight).toList(),
                     "a branch's lanes, each seeded with its part, the branch stating no ?split: " + splitted.emitted());
        hashed(splitted, "[<" + PEER + ">,<" + GINGER + ">]");
        // {1,5,6} hash to one peer and {2,3,4} to the other, three apiece as the stride once dealt them by position
        assertEquals(List.of(3, 3), parts(splitted), "the hash deal covers the seed, three at each peer: " + splitted.emitted());
        checkEquality(LOG, jnt(27), evaluate(splitted.emitted()), true);
    }

    /**
     * COPY ON AN IDEMPOTENT FOLD IS LEGAL — one part, and it is the WHOLE seed, replicated onto every lane; the
     * partials recombine through the same idempotent fold, so the answer is the undistributed one. Idempotence is what
     * makes the replicas free rather than a double count. A copy is a branch's own semantics (Marko, 2026-11-28), so
     * the layout is a plain branch.
     */
    @Test
    void testCopyOnAnIdempotentFoldReplicatesTheSeed() {
        final DistributedSweep.Layout copied = DistributedSweep.layout(lower(disjunction("copy")));
        assertEquals(2, copied.lanes().size(), "copy keeps one lane per place: " + copied.emitted());
        assertEquals(List.of(BRANCH_INST_TID, disjoin.tid().basePath()), copied.ops(), "the copy is a plain branch: " + copied.emitted());
        assertFalse(copied.emitted().insts().getFirst().tid().hasQ(SPLIT), "which states no ?split: " + copied.emitted());
        assertEquals(List.of(2, 2), parts(copied),
                     "every lane carries the whole seed (both members, no slice): " + copied.emitted());
        checkEquality(LOG, bool(true), evaluate(copied.emitted()), true);
        // THE SAME FOLD UNDER THE DEFAULT PARTITION SLICES: the copy row is the partition, not the fold. true hashes to
        // one peer and false to the other
        final DistributedSweep.Layout sliced = DistributedSweep.layout(lower(disjunction("stream")));
        assertEquals(List.of(1, 1), parts(sliced), "the stream partition divides the same seed: " + sliced.emitted());
        hashed(sliced, "[<" + PEER + ">,<" + GINGER + ">]");
        checkEquality(LOG, bool(true), evaluate(sliced.emitted()), true);
    }

    /**
     * ?split IS RETIRED (Marko, 2026-11-28): a branch hands every lane its whole lhs, so a branch, or a key of one, that
     * still states a deal (part, a weighted part, a copy, a bias) FAILS, and its refusal names partition, the
     * instruction that deals. A silent copy would double-count every fold after it. Each row: the expression.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}.branch?<=int{*}&split=part(count(),count())",
            "{1,2,3,4}.branch?split=copy(plus(1),plus(2))",
            "{1,2,3,4}.branch?<=int{*}&split=[{2}local,//left](count(),count())",
            "{1,2,3,4}.branch?<=int{*}(<~?split=part> => count(),<::> => count())",
            "{1,2,3,4}.branch?<=int{*}(<~?split={2}part> => count())",
    }, delimiter = '%')
    void testABranchThatStatesASplitFailsByName(final String expression) {
        checkCodeParseApply(LOG, expression, "<ERROR>");
        String refusal;
        try {
            refusal = Machine.Helper.evalAt(Machine.current(), () -> Machine.parse(expression).apply(noobj()))
                    .stream().filter(Obj::isFail).map(Obj::toString).reduce("", String::concat);
        } catch (final MTronException e) {
            refusal = e.getMessage();
        }
        assertTrue(refusal.contains("partition(hash("), "the refusal points at partition: " + refusal);
    }

    /**
     * A DEAL IS A PARTITION BY HASH, written by hand as the emitter writes it: each member goes down the lane of the
     * label it hashes to, a label being a place here, and each lane counts its own share. Over two labels, 1 and 4 hash
     * to the first and 2 and 3 to the second; a weight of three on the first draws 2 to it as well, as a bias did.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}.partition(hash([<local/0>,<local/1>]) => {<local/0> => count(), <local/1> => count()})       % {2}2",
            "{1,2,3,4}.partition(hash([{3}<local/0>,<local/1>]) => {<local/0> => count(), <local/1> => count()})    % {3,1}",
            "{1,2,3,4}.partition(hash([<local/0>,<local/1>]) => {<local/0> => sum(), <local/1> => sum()}).sum()     % 10",
    }, delimiter = '%')
    void testADealIsAPartitionByHash(final String expression, final String expected) {
        checkCodeParseApply(LOG, expression.trim(), expected.trim());
    }

    /**
     * COPY ON A NON-IDEMPOTENT FOLD DECLINES — {@code sum}'s partials would double count if the seed were replicated,
     * so the decision is the IDENTITY: the chain that already stands here, byte for byte, and nothing ships. A lifted
     * cut ({@code mean}, which recombines its lanes' summaries through itself) has no combiner to declare idempotent and
     * declines too; it once reached the idempotence test with none and threw, failing the whole chain's plan.
     */
    @Test
    void testCopyOnSumDeclines() {
        declines("start?split=copy({1,2,3,4,5,6}).plus(1).sum()");
        declines("start?split=copy({1,2,3,4,5,6}).count()");
        declines("start?split=copy({1,2,3,4,5,6}).mean()");
    }

    /**
     * A BAG HAS NO ORDER, so {@code block} — contiguous runs, recombined in order — DECLINES: lowering it would
     * reorder the answer. The identity, not a stream relabelled as blocks.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "block",
            "{2}block",
    }, delimiter = '%')
    void testBlockOnABagDeclines(final String stated) {
        declines("start?split=" + stated + "({1,2,3,4,5,6}).plus(1).sum()");
    }

    /**
     * THE KINDS THIS CHUNK DOES NOT LOWER decline too, and each is the unchanged chain: {@code key} needs the
     * bucketing read, {@code owner} an addressed seed, {@code index} a generator (C7b).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "key",
            "owner",
            "index",
    }, delimiter = '%')
    void testTheUnloweredKindsDecline(final String stated) {
        declines("start?split=" + stated + "({1,2,3,4,5,6}).plus(1).sum()");
    }

    /**
     * A PARTITION THAT CANNOT BE READ IS REFUSED, LOUDLY — a decision the author stated and the emitter dropped would
     * compute elsewhere than the listing says. These are the structures the object grammar leaves behind: a name that is
     * no kind ({@code abc}), a quoted str where a value was required ({@code "ab"}), a product of factors (a
     * {@code lst}, C7b's) and a value the parser cannot read ({@code \x}). Each row: the stated value % the text the
     * refusal must name.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "abc      % ?split=abc",
            "\"ab\"    % ?split=\"ab\"",
            "[block,key] % ?split=[block,key]",
            "\\x       % ?split=\\x",
    }, delimiter = '%')
    void testAnUnreadablePartitionIsRefused(final String stated, final String expected) {
        final Code code = ObjmtronSerializer.parse("start?split=" + stated + "({1,2,3,4}).plus(1).sum()").asCode();
        final MTronException refused = assertThrows(MTronException.class,
                                                    () -> PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, code, env()),
                                                    "a partition that cannot be read must be refused, not defaulted: " + stated);
        assertTrue(refused.getMessage().contains(expected),
                   "the refusal names the key and the text it could not read: " + refused.getMessage());
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// THE ONE LOWERING, THE ENVIRONMENTS AND THE ONE FOLD
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * The disjunction over a bag of bools — {@code {{2}true,{2}false}} is the seed {@code objs} folds them into.
     */
    private static Code disjunction(final String split) {
        final mFluent<?> chain = start_(objs(bool(true), bool(false), bool(true), bool(false)));
        chain.q(SPLIT, uri(split));
        chain.addInst(disjoin);
        return chain;
    }

    /**
     * EACH LANE HOLDS WHAT HASH PLACES THERE: every member of a lane's part hashes, over {@code places}, to the place the
     * lane runs at, as the instruction answers at run time.
     */
    private static void hashed(final DistributedSweep.Layout layout, final String places) {
        final Obj weighted = ObjmtronSerializer.parse(places);
        final Inst hash = instB(HASH_INST_TID, lst(List.of(weighted)));
        for (final DistributedSweep.Lane lane : layout.lanes())
            for (final Obj member : lane.part())
                assertEquals(lane.authority(), hash.apply(member.c(cInt.ONE())).uriValue(),
                             "a member is seeded where it hashes to: " + member + " in " + layout.emitted());
    }

    /**
     * The lanes' part sizes, in lane order.
     */
    private static List<Integer> parts(final DistributedSweep.Layout layout) {
        return layout.lanes().stream().map(lane -> lane.part().size()).toList();
    }

    /**
     * The lanes' stated hop budgets, in lane order.
     */
    private static List<String> budgets(final DistributedSweep.Layout layout) {
        return layout.lanes().stream().map(DistributedSweep.Lane::budget).toList();
    }

    /**
     * A row that must DECLINE: the emitted code is the chain that was handed in, byte for byte, and no lane ships.
     */
    private static void declines(final String source) {
        final Code original = ObjmtronSerializer.parse(source).asCode();
        final Code emitted = PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, original, env());
        assertEquals(original.toString(), emitted.toString(), "a decline is the unchanged chain: " + source);
        assertTrue(DistributedSweep.layout(emitted).lanes().isEmpty(), "and nothing ships: " + source);
    }

    /**
     * The one lowering, against the two live loop peers.
     */
    private static Code lower(final String source) {
        return lower(ObjmtronSerializer.parse(source).asCode());
    }

    /**
     * The same lowering of an already-built chain.
     */
    private static Code lower(final Code source) {
        return PlanInterpreter.apply(PlanInterpreter.SHARD_PLAN, source, env());
    }

    /**
     * The live peer map and the roster, with a stated home authority: the split rows ship to the peers.
     */
    private static Env env() {
        final Machine machine = Machine.current();
        return Env.of(machine.network().peers(), machine.network().machines(), java.util.Set.of(MINE));
    }

    /**
     * The value of an emitted shard, read as the harness reads it.
     */
    private static Obj evaluate(final Code code) {
        return TransportRewriteHarness.single(TransportRewriteHarness.evaluate(code)).clone().selfVID(null);
    }
}
