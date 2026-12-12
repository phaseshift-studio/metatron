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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.math.cat.CatTheoryCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * PARALLEL FAN-OUT (Thm 5, entry D). The shard's branch submits every round trip at once — each keyed lane is a
 * virtual thread — and awaits them all through their {@code rhs}, so latency is the slowest shard, not the sum. A loop peer
 * whose {@code eval} sleeps before it answers makes the serial-vs-parallel difference measurable without the wire: two
 * {@code delayMs} shards dispatched together start within microseconds of each other, while a serial fan-out would
 * separate their start times by a full delay. The fan-out is measured through the emitted layout
 * ({@code branch(place => start(part)·program, …) · combiner}) and through the gap between the two {@code eval} bodies
 * running.
 */
//@Isolated
//@Execution(ExecutionMode.SAME_THREAD)
public class ParallelFanOutTest extends AbstractMetatronTest {

    private static final fURI SLOW_A = f("loop://slow-a");
    private static final fURI SLOW_B = f("loop://slow-b");
    /**
     * Two services on ONE host: the port is what makes them two places.
     */
    private static final fURI PORT_A = f("loop://localhost:1111");
    private static final fURI PORT_B = f("loop://localhost:1112");

    @BeforeEach
    void setup() {
        // the boot default: every type check on except code_resolve (Marko, 2026-11-18)
        InstSet.importInstSet(f("/m/math"));
        InstSet.importInstSet(f("/m/math/cat"));
        Machine.current().compiler(CatTheoryCompiler.single());
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, Typer.defaultsOn(flag)));
    }

    @AfterEach
    void teardown() {
        Machine.current().network().drop(SLOW_A);
        Machine.current().network().drop(SLOW_B);
        Machine.current().network().drop(PORT_A);
        Machine.current().network().drop(PORT_B);
    }

    /**
     * Two slow peers, two shards. The layout fans out through one branch, a lane per peer, each lane its own virtual
     * thread; the two {@code eval} bodies start together (their gap is a scheduling epsilon, far under one delay),
     * never one delay apart. The recombined value is the value the undistributed fold answers.
     */
    @Test
    void testFanOutDispatchesConcurrently() {
        final long delayMs = 500;
        final List<Long> starts = Collections.synchronizedList(new ArrayList<>());
        Network.Helper.index(slowPeer(SLOW_A, delayMs, starts));
        Network.Helper.index(slowPeer(SLOW_B, delayMs, starts));

        final Code compiled = Machine.current().compiler().process().rewriter()
                .apply(ObjmtronSerializer.parse("{1,2,3,4,5,6}.plus(1).sum()").asCode()).asCode();
        // the fan-out is one branch, a keyed lane per peer, then the combiner
        final DistributedSweep.Layout layout = DistributedSweep.layout(compiled);
        assertEquals(List.of(BRANCH_INST_TID, SUM_INST_TID),
                     layout.ops(), "the master fans out then recombines: " + compiled);
        assertEquals(List.of(SLOW_A, SLOW_B), layout.routes(),
                     "one lane per peer, keyed by its place: " + compiled);

        checkEquality(LOG, jnt(27),
                      TransportRewriteHarness.single(TransportRewriteHarness.evaluate(compiled)).clone().selfVID(null), true);

        assertEquals(2, starts.size(), "two peers, two shards");
        final List<Long> ordered = new ArrayList<>(starts);
        Collections.sort(ordered);
        final long gapMs = (ordered.get(1) - ordered.get(0)) / 1_000_000L;
        assertTrue(gapMs < delayMs / 2,
                   "the two shards were dispatched together (gap=" + gapMs + "ms < " + (delayMs / 2) + "ms), not serially: " + starts);
    }

    /**
     * EACH PEER RECEIVES ITS OWN PART (Marko, 2026-11-05: two services on one host are two places). Two peers that differ
     * only by port each get exactly one shipped program. A literal seed is dealt by the plan, so each program starts from
     * its own part: {1,3,5} to the first peer and {2,4} to the second. A computed prefix is dealt by the partition when
     * it runs, so each program starts from its hash-decided share of the 22 the repeat emits — and runs it as the leaf
     * the plan made it, because the lane states {@code ?hop=0}: a route key that names a place keeps its qualifiers as
     * its lane's place ({@code PartitionInst}), so the receiving peer does not re-plan a lane with no budget left. Each
     * row: the source % the parts the peers receive, in key order, as their sizes % the value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5}.plus(10).sum()                                        % 3,2   % 65",
            "0.repeat(code=>+1,until=>loop().?>20,emit=>true).plus(10).sum()   % 15,7  % 451",
    }, delimiter = '%')
    void testEachPeerReceivesItsOwnPart(final String source, final String sizes, final int expected) {
        final List<Obj> atA = Collections.synchronizedList(new ArrayList<>());
        final List<Obj> atB = Collections.synchronizedList(new ArrayList<>());
        Network.Helper.index(recordingPeer(PORT_A, atA));
        Network.Helper.index(recordingPeer(PORT_B, atB));
        final Code compiled = Machine.current().compiler().process().rewriter()
                .apply(ObjmtronSerializer.parse(source).asCode()).asCode();
        assertEquals(List.of(PORT_A, PORT_B), DistributedSweep.layout(compiled).routes(), "one lane per place: " + compiled);
        checkEquality(LOG, jnt(expected),
                      TransportRewriteHarness.single(TransportRewriteHarness.evaluate(compiled)).clone().selfVID(null), true);
        assertEquals(1, atA.size(), "the first peer receives one program: " + atA);
        assertEquals(1, atB.size(), "the second peer receives one program: " + atB);
        assertEquals(List.of(sizes.trim().split(",")),
                     List.of(String.valueOf(TransportRewriteHarness.seedOf(atA.getFirst().asCode()).size()),
                             String.valueOf(TransportRewriteHarness.seedOf(atB.getFirst().asCode()).size())),
                     "each peer starts from its own part: " + atA + " / " + atB);
    }

    /**
     * A loop-style peer whose {@code eval} records the program shipped to it, then evaluates it locally.
     */
    private static Obj recordingPeer(final fURI host, final List<Obj> received) {
        final Rec overrides = rec();
        overrides.jvm().put(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, (lhs, inst) -> {
            received.add(lhs);
            return lhs.apply(noobj());
        }));
        return rec(uri(HOST), uri(host), uri(INST), overrides, uri(STATUS), Network.Helper.statusOf(() -> true));
    }

    /**
     * A loop-style peer whose {@code eval} sleeps {@code delayMs} then evaluates the shipped code locally, recording
     * when its override body ran — the observable that separates parallel dispatch (starts together) from serial
     * (each start a delay after the last).
     */
    private static Obj slowPeer(final fURI host, final long delayMs, final List<Long> starts) {
        final Rec overrides = rec();
        overrides.jvm().put(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, (lhs, inst) -> {
            starts.add(System.nanoTime());
            CommonUtil.sleepThread(delayMs);
            return lhs.apply(noobj());
        }));
        return rec(uri(HOST), uri(host), uri(INST), overrides, uri(STATUS), Network.Helper.statusOf(() -> true));
    }
}
