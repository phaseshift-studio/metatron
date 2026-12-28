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

package studio.phaseshift.metatron.isa.m.parse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.Tokens.INSTSET_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The write chain: a poly can reach itself (a mutable rec that holds itself, two recs that hold
 * each other, a lst whose member is the lst), and no text carries such a value.  By default the
 * writer reports the chain instead of overflowing the java stack; with {@link
 * ObjmtronSerializer#SKIP_RECURSION} on it leaves the entry that closes the cycle out and writes
 * the rest.
 * <p>
 * Every case here is built in Java, because a cycle is exactly what an mtron expression cannot
 * write — that is the point of the guard.
 */
public class ObjmtronSerializerRecursionTest extends AbstractMetatronTest {

    /**
     * The plain serializer and the UI one: both descend through the same writers, and both must
     * answer a cycle the same way.
     */
    private static List<ObjmtronSerializer> serializers() {
        return List.of(ObjmtronSerializer.single(), ObjmtronUISerializer.single());
    }

    /**
     * The two writers whose text is asserted exactly: the plain one and the diagnostic UI one
     * (no link tags, no color, no pager — what a log line or a test sees).
     */
    private static List<ObjmtronSerializer> exactWriters() {
        return List.of(ObjmtronSerializer.single(), ObjmtronUISerializer.diagnostic());
    }

    @AfterEach
    void restoreTheDefault() {
        ObjmtronSerializer.SKIP_RECURSION = false;
    }

    /**
     * A rec that holds itself as {@code self}.  The map is changed directly: a type-checked write
     * would ask the value's type, and the value's type is the value.
     */
    private static Rec selfHoldingRec() {
        final Rec rec = rec("a", jnt(1));
        final Map<Obj, Obj> fields = rec.jvm();
        fields.put(uri("self"), rec);
        return rec;
    }

    /** Two recs that hold each other: the first cycle whose length is more than one. */
    private static Rec mutuallyHoldingRec() {
        final Rec one = rec("a", jnt(1));
        final Rec two = rec("b", jnt(2));
        one.<Map<Obj, Obj>>jvm().put(uri("next"), two);
        two.<Map<Obj, Obj>>jvm().put(uri("next"), one);
        return one;
    }

    private static Lst selfHoldingLst() {
        final Lst lst = lst(jnt(1));
        final List<Obj> members = lst.jvm();
        members.set(0, lst);
        return lst;
    }

    /** A rec that holds a rel whose rng is the rec itself. */
    private static Rec recHoldingARelToItself() {
        final Rec rec = rec("a", jnt(1));
        final Rel cycle = rel(uri("back"), rec);
        final Map<Obj, Obj> fields = rec.jvm();
        fields.put(uri("ref"), cycle);
        return rec;
    }

    private static Rel selfHoldingRel() {
        final Rel rel = rel(uri("back"), uri("here"));
        // self(), not at(): the pair is replaced without asking the value to type-check itself
        return rel.self(Tuple.Pair.with((Obj) uri("back"), (Obj) rel), rel.tid(), rel.vid());
    }

    /** A rec that holds a rel whose rng is the rel itself. */
    private static Rec recHoldingASelfHoldingRel() {
        final Rec rec = rec("a", jnt(1));
        final Map<Obj, Obj> fields = rec.jvm();
        fields.put(uri("ref"), selfHoldingRel());
        return rec;
    }

    private static Inst instHoldingItself() {
        final Inst inst = instB(START_INST_TID, lst(jnt(1)));
        final List<Obj> args = ((Lst) inst.args()).jvm();
        args.add(inst);
        return inst;
    }

    // ── the default: the cycle is reported, with the chain that closed it ──────

    @Test
    @Training.SkipTraining(reason = "a java-built value that holds itself — an mtron expression cannot write a cycle, "
            + "which is exactly the case the guard exists for")
    void testARecThatHoldsItselfIsReported() {
        for (final ObjmtronSerializer serializer : serializers()) {
            final MTronException thrown = assertThrows(MTronException.class, () -> serializer.write(selfHoldingRec()),
                    serializer.getClass().getSimpleName() + " must refuse a rec that holds itself");
            assertTrue(thrown.getMessage().contains("prevented infinite recursion"), thrown.getMessage());
            assertTrue(thrown.getMessage().contains(" -> "), "the report names the chain: " + thrown.getMessage());
        }
    }

    @Test
    @Training.SkipTraining(reason = "a java-built mutual cycle: two recs that hold each other")
    void testTwoRecsThatHoldEachOtherAreReported() {
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(mutuallyHoldingRec()),
                    serializer.getClass().getSimpleName() + " must refuse two recs that hold each other");
    }

    @Test
    @Training.SkipTraining(reason = "a java-built cycle through a lst: the member is the lst")
    void testALstThatHoldsItselfIsReported() {
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(selfHoldingLst()),
                    serializer.getClass().getSimpleName() + " must refuse a lst that holds itself");
    }

    @Test
    @Training.SkipTraining(reason = "a java-built cycle through a rel: the rng is the rec that holds it")
    void testARecThatHoldsItselfThroughARelIsReported() {
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(recHoldingARelToItself()),
                    serializer.getClass().getSimpleName() + " must refuse a rel whose rng is an ancestor");
    }

    @Test
    @Training.SkipTraining(reason = "a java-built rel that holds itself")
    void testARelThatHoldsItselfIsReported() {
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(selfHoldingRel()),
                    serializer.getClass().getSimpleName() + " must refuse a rel whose rng is itself");
        // nested, the UI draws the rel with its own writer, not the plain one's
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(recHoldingASelfHoldingRel()),
                    serializer.getClass().getSimpleName() + " must refuse a rel in a rec whose rng is itself");
    }

    @Test
    @Training.SkipTraining(reason = "a java-built inst whose argument is itself")
    void testAnInstWhoseArgumentHoldsItIsReported() {
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(instHoldingItself()),
                    serializer.getClass().getSimpleName() + " must refuse an inst whose argument is itself");
    }

    @Test
    @Training.SkipTraining(reason = "a java-built rec whose KEY is the rec that holds it — the key is written through "
            + "the same writers as a value")
    void testARecWhoseKeyHoldsItIsReported() {
        final Rec parent = rec("a", jnt(1));
        final Rec child = rec();
        final Map<Obj, Obj> childFields = child.jvm();
        childFields.put(parent, jnt(2));
        final Map<Obj, Obj> parentFields = parent.jvm();
        parentFields.put(uri("child"), child);
        for (final ObjmtronSerializer serializer : serializers())
            assertThrows(MTronException.class, () -> serializer.write(parent),
                    serializer.getClass().getSimpleName() + " must refuse a key that holds its holder");
    }

    // ── the rest of the traversal is unaffected ────────────────────────────────────

    /**
     * A SHARED VALUE IS NOT A CYCLE: the same rec as two entries, and as an entry and a key, is a
     * value seen twice, not a value that holds itself.  The chain is pushed and popped per write,
     * so the second sight is written in full.
     */
    @Test
    @Training.SkipTraining(reason = "java-built aliasing (the same rec twice, and as a key) — a DAG, not a cycle")
    void testASharedValueIsWrittenEveryTimeItAppears() {
        final Rec shared = rec("x", jnt(1));
        final Rec both = rec("a", shared, "b", shared);
        // the same rec as a KEY and as a value of the same write
        final Rec keyed = rec(shared, jnt(2), uri("b"), shared);
        for (final ObjmtronSerializer serializer : exactWriters()) {
            assertEquals("[a=>[x=>1],b=>[x=>1]]", serializer.write(both),
                    serializer.getClass().getSimpleName() + " must write a shared value twice");
            assertEquals(2, occurrences(serializer.write(keyed), "x=>1"),
                    serializer.getClass().getSimpleName() + " must write a shared key and value twice");
        }
    }

    private static int occurrences(final String text, final String needle) {
        int count = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length()))
            count++;
        return count;
    }

    /**
     * NO DEPTH CAP: 200 levels of nesting is a deep value, not a cycle, and the write is whole.
     * (A cap would be the easy way to stop a recursion, and it would silently clip this.)
     */
    @Test
    @Training.SkipTraining(reason = "java-built deep nesting: the guard detects identity, never a depth ceiling")
    void testADeepButFiniteValueIsWrittenWhole() {
        Obj nested = jnt(1);
        for (int i = 0; i < 200; i++)
            nested = rec("next", nested);
        for (final ObjmtronSerializer serializer : exactWriters()) {
            final String written = serializer.write(nested);
            assertTrue(written.contains("next=>[next=>"), serializer.getClass().getSimpleName() + " wrote: " + written);
            assertTrue(written.contains("1"), written);
        }
    }

    /**
     * THE CHAIN IS CLEANED UP by the failed write: a cycle that threw must not leave the obj on the
     * chain, or the next write of an unrelated value would be refused as a cycle too.
     */
    @Test
    @Training.SkipTraining(reason = "asserts the guard's state after a failure — a java-level contract")
    void testTheGuardIsCleanAfterAFailedWrite() {
        final Rec cyclic = selfHoldingRec();
        for (final ObjmtronSerializer serializer : exactWriters()) {
            assertThrows(MTronException.class, () -> serializer.write(cyclic));
            assertThrows(MTronException.class, () -> serializer.write(cyclic), "the same value is still a cycle");
            // THE CHAIN IS EMPTY: were the failed write's entries still on it, the top-level value
            // itself would read as its own ancestor and the skip would answer noobj instead
            ObjmtronSerializer.SKIP_RECURSION = true;
            try {
                assertEquals("[a=>1]", serializer.write(cyclic),
                        "the failed write must leave nothing on the chain");
            } finally {
                ObjmtronSerializer.SKIP_RECURSION = false;
            }
        }
    }

    // ── SKIP_RECURSION: the entry that closes the cycle is left out ───────────

    @Test
    @Training.SkipTraining(reason = "the skip config applied to a java-built self-holding rec")
    void testSkipRecursionLeavesTheCyclicEntryOut() {
        ObjmtronSerializer.SKIP_RECURSION = true;
        final Rec rec = selfHoldingRec();
        for (final ObjmtronSerializer serializer : exactWriters())
            assertEquals("[a=>1]", serializer.write(rec),
                    serializer.getClass().getSimpleName() + " must drop the self entry, not the value");
    }

    @Test
    @Training.SkipTraining(reason = "the skip config applied to a java-built mutual cycle")
    void testSkipRecursionCutsAnIndirectCycle() {
        ObjmtronSerializer.SKIP_RECURSION = true;
        for (final ObjmtronSerializer serializer : exactWriters())
            assertEquals("[a=>1,next=>[b=>2]]", serializer.write(mutuallyHoldingRec()),
                    serializer.getClass().getSimpleName() + " must drop the entry that closes the cycle");
    }

    @Test
    @Training.SkipTraining(reason = "the skip config applied to a java-built lst that holds itself")
    void testSkipRecursionWritesTheEmptiestLst() {
        ObjmtronSerializer.SKIP_RECURSION = true;
        for (final ObjmtronSerializer serializer : exactWriters())
            assertEquals("[,]", serializer.write(selfHoldingLst()),
                    serializer.getClass().getSimpleName() + " must write the lst with no writable member");
    }

    @Test
    @Training.SkipTraining(reason = "a Java-built cycle through an instruction set declaration")
    void testSkipRecursionKeepsTheEnclosingChainInADeclaration() {
        final Rec outer = rec("a", jnt(1));
        final var declaration = new AbstractInstSet(
                Map.of(uri("const"), lst(outer, jnt(2))), INSTSET_TID, f("/wire-cycle")) {};
        outer.jvm().put(uri("module"), declaration);
        final ObjmtronSerializer serializer = ObjmtronSerializer.single();
        assertThrows(MTronException.class, () -> serializer.write(outer));
        ObjmtronSerializer.SKIP_RECURSION = true;
        assertEquals("[a=>1,module=>/m/instset::[const=>[2]]@/wire-cycle]", serializer.write(outer));
    }

    @Test
    @Training.SkipTraining(reason = "the skip config applied to a java-built rec whose key is its holder")
    void testSkipRecursionLeavesACyclicKeyOut() {
        ObjmtronSerializer.SKIP_RECURSION = true;
        final Rec parent = rec("a", jnt(1));
        final Rec child = rec();
        final Map<Obj, Obj> childFields = child.jvm();
        childFields.put(parent, jnt(2));
        final Map<Obj, Obj> parentFields = parent.jvm();
        parentFields.put(uri("child"), child);
        assertEquals("[a=>1,child=>[=>]]", ObjmtronSerializer.single().write(parent));
    }

    /**
     * A REL HAS NO ENTRY TO DROP: its two sides are the value, so the side that closes the cycle is
     * written as the absent value.  The whole rec is written once, with the rel's rng cut, by the
     * plain writer and by the UI's own rel writer alike.
     */
    @Test
    @Training.SkipTraining(reason = "the skip config applied to a java-built rel cycle")
    void testSkipRecursionEndsARelAtNoobj() {
        ObjmtronSerializer.SKIP_RECURSION = true;
        for (final ObjmtronSerializer serializer : exactWriters())
            assertEquals("[a=>1,ref=>(back=>noobj)]", serializer.write(recHoldingARelToItself()),
                    serializer.getClass().getSimpleName() + " must end the rel at noobj");
        // the UI's rel writer: the side that is the rel itself closes the cycle, and is drawn as the absent value
        assertEquals("[a=>1,ref=>(back=>noobj)]", ObjmtronUISerializer.diagnostic().write(recHoldingASelfHoldingRel()));
    }

    @Test
    @Training.SkipTraining(reason = "the skip config applied to a java-built inst whose argument is itself")
    void testSkipRecursionLeavesACyclicArgumentOut() {
        ObjmtronSerializer.SKIP_RECURSION = true;
        final String written = ObjmtronSerializer.single().write(instHoldingItself());
        // its arguments were {1, itself}: the inst is gone, the 1 is not, and no dangling comma stays
        assertTrue(written.endsWith("(1)"), written);
        assertFalse(written.contains(","), written);
    }

    /**
     * THE FLAG DOES NOT MOVE A FINITE VALUE: with a skip enabled, an ordinary write is the write it
     * always was — only the entry that points back is dropped.
     */
    @Test
    @Training.SkipTraining(reason = "the skip config must not change the text of a finite value")
    void testSkipRecursionLeavesAFiniteValueAlone() {
        final Rec plain = rec("a", rec("x", jnt(1)), "b", lst(jnt(2), jnt(3)));
        for (final ObjmtronSerializer serializer : exactWriters()) {
            final String before = serializer.write(plain);
            ObjmtronSerializer.SKIP_RECURSION = true;
            try {
                assertEquals(before, serializer.write(plain), "a finite value has no cycle to skip");
            } finally {
                ObjmtronSerializer.SKIP_RECURSION = false;
            }
        }
    }
}
