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

package studio.phaseshift.metatron.isa.m.space;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * MEMORY IS THE SOLE OWNER OF ITS SPACES: a space mounted at {@code ~::mem/space/<name>} IS the entry in
 * {@code Memory.spaces()}, so reading the mount address answers the live space and writing below it (appending a
 * q-proc, changing a setting) changes that space — no second copy in a store beside the index.
 */
public class MemorySpaceMountTest extends AbstractMetatronTest {

    /**
     * MEMORY'S Q-PROCS ARE READ WITH CARE, since every access memory routes reads them: a {@code q} that holds no
     * q-procs (the brackets forgotten) is taken for none, and is repaired by writing it again; and a ?analq under
     * ::mem is refused, as any space's undeclared query is, while memory declares none.
     */
    @Test
    void testMemorysQProcsCannotBreakItsRouting() {
        Machine.evaluate("memspace::[pattern=>/carea/#]@::mem/space/carea");
        final Obj refused = Machine.evaluate("::mem/space/carea?analq -> analysis::[read=>counter::T]");
        assertTrue(refused.isFail(), "memory declares no analq yet: the request is refused, never silently taken: " + refused);
        Machine.evaluate("::mem/q -> analq::[=>]");
        try {
            Machine.evaluate("/carea/a -> 1");
            assertEquals(1L, Machine.read(f("/carea/a")).intValue(), "a q that holds no q-proc list breaks no access memory routes");
        } finally {
            Machine.evaluate("::mem/q -> noobj");
        }
        assertEquals(1L, Machine.read(f("/carea/a")).intValue(), "and it is repaired by writing it again");
        Machine.evaluate("::mem/q -> [5,analq::[=>]]");
        try {
            assertEquals(1L, Machine.read(f("/carea/a")).intValue(), "a stray entry in the list breaks no access either");
            assertInstanceOf(Analyzer.class, Machine.read(f("::mem/analyzer")), "nor the analq beside it");
            assertTrue(Machine.read(f("::mem/space/carea?analq")).isRec(), "nor a query its q-procs answer");
        } finally {
            Machine.evaluate("::mem/q -> noobj");
        }
    }

    /**
     * MEMORY IS A SPACE WHOSE ADDRESSES ARE ITS SPACES (Marko, 2026-11-23). With {@code q => [analq::[=>]]} at the memory,
     * a space asks to be measured at its mount address, every access memory routes to it counts there, and the space
     * itself declares nothing. The spaces' readings collate at {@code ::mem/space/+?analq}, by address, and memory's own
     * analysis is read at its analyzer, {@code ::mem/analyzer/analysis}.
     */
    @Test
    void testMemoryMeasuresTheSpacesItRoutesTo() {
        Machine.evaluate("memspace::[pattern=>/logs/#]@::mem/space/logs");
        Machine.evaluate("::mem/q -> [analq::[=>]]");
        try {
            final Obj asked = Machine.evaluate("::mem/space/logs?analq -> analysis::[read=>counter::T,write=>counter::T]");
            assertFalse(asked.isFail(), "a space asks at its mount address: " + asked);
            Machine.evaluate("/logs/a -> 1");
            Machine.read(f("/logs/a"));
            Machine.read(f("/logs/b"));
            // an access that asks with a query no q-proc speaks is an access to the space like any other
            Machine.read(f("/logs/a?k=v"));
            Machine.write(f("/logs/c?k=v"), jnt(2));
            final Obj logs = Machine.read(f("::mem/space/logs?analq"));
            assertEquals(3L, logs.asRec().at(uri("read")).intValue(), "every read memory routed to the space counts at its address, a queried one too: " + logs);
            assertEquals(2L, logs.asRec().at(uri("write")).intValue(), "and every write: " + logs);
            final Obj spaces = Machine.read(f("::mem/space/+?analq"));
            assertEquals(List.of(logs), List.copyOf(spaces.asRec().jvm().values()), "the spaces' readings collate at ::mem/space/+: " + spaces);
            assertFalse(Machine.read(f("::mem/analyzer/analysis/read/count")).isNoObj(), "and memory's own analysis is read at its analyzer");
            assertInstanceOf(Analyzer.class, Machine.read(f("::mem/analyzer")), "memory's analyzer is read at its address: the one its analq holds");
            assertEquals(List.of(logs), List.copyOf(Machine.read(f("::mem/analyzer/reading")).asRec().jvm().values()),
                    "and its readings, each measured address's, at the analyzer's reading");
            Machine.evaluate("::mem/space/logs/q -> [analq::[=>]]");
            final Space mounted = Machine.current().memory().spaces().jvm().get(uri("logs")).as();
            assertSame(mounted.analq(), Machine.read(f("::mem/space/logs/analyzer")),
                    "a space that declares analq has its own analyzer read at its mount address");
            final Analyzer memory = (Analyzer) Machine.read(f("::mem/analyzer"));
            assertTrue(Machine.write(f("::mem/analyzer"), noobj()).isNoObj(), "an analq's analyzer is not switched off at its address");
            assertSame(memory, Machine.read(f("::mem/analyzer")), "it comes and goes with its q-proc");
            Machine.write(f("::mem/analyzer/step"), jnt(100));
            assertEquals(100L, memory.atDirect(uri("step")).intValue(), "a setting written at it is received in the analq's analyzer");
            assertNull(Machine.current().memory().analyzer(), "and installs no analyzer of memory's own beside it");
            assertTrue(Machine.write(f("::mem/analyzer"), rec(uri("step"), jnt(5))).isNoObj(), "nor does a rec written at it");
            Machine.write(f("::mem/analyzer/request"), noobj());
            assertFalse(memory.atDirect(uri("request")).isNoObj(), "the requests are derived, never written over: " + memory);
            Machine.write(f("::mem/analyzer/reading"), noobj());
            assertFalse(memory.atDirect(uri("reading")).isNoObj(), "nor are the readings: " + memory);
            assertNull(Machine.current().memory().analyzer(), "which would shadow the analq's analyzer");
            Machine.write(f("::mem/space/logs/analyzer/step"), jnt(7));
            assertEquals(7L, mounted.analq().atDirect(uri("step")).intValue(), "a setting at a space's analyzer is received in its analq's, never as data");
        } finally {
            Machine.evaluate("::mem/q -> noobj");
        }
    }

    /**
     * The console flow: mount a space under the memory's index, write a q-proc at its {@code q}, then use it. The
     * analysis must answer, which it cannot if the write was received at a copy of the space.
     */
    @Test
    void testAQProcAppendedAtTheMountAddressReachesTheLiveSpace() {
        Machine.evaluate("memspace::[pattern=>/dev/#]@::mem/space/dev");
        final Space dev = Machine.current().memory().spaces().jvm().get(uri("dev")).as();
        assertEquals(f("/dev/#"), dev.pattern(), "the space is indexed by its name below the mount root");
        assertEquals(0, dev.qs().lstValue().size(), "no q-procs yet");

        Machine.evaluate("::mem/space/dev/q -> [analq::[=>]]");
        assertTrue(dev.hasQ(QCollection.ANALQ_PATTERN), "the q-proc written at the mount address is on the LIVE space");

        Machine.evaluate("/dev/x -> 1");
        Machine.read(f("/dev/x"));
        final Obj analysis = Machine.read(f("::mem/space/dev/analyzer/analysis"));
        assertEquals(1L, analysis.asRec().at(uri("read")).asRec().at(uri("count")).intValue(),
                "one read recorded under read/count");
        assertEquals(1L, analysis.asRec().at(uri("write")).asRec().at(uri("count")).intValue(),
                "one write recorded under write/count");
    }

    @Test
    void testAQProcAppendedAtTheMountAddressReachesTheLiveSpaceUpdate() {
        Machine.evaluate("memspace::[pattern=>/dev/#]@::mem/space/dev");
        final Space dev = Machine.current().memory().read("::mem/space/dev").as();
        assertEquals(f("/dev/#"), dev.pattern(), "the space is indexed by its name below the mount root");
        assertEquals(0, dev.qs().lstValue().size(), "no q-procs yet");

        Machine.evaluate("@::mem/space/dev/q >>= mult([analq::[=>]])");
        assertTrue(dev.hasQ(QCollection.ANALQ_PATTERN), "the q-proc written at the mount address is on the LIVE space");

        Machine.evaluate("/dev/x -> 1");
        Machine.read(f("/dev/x"));
        final Obj analysis = Machine.read(f("::mem/space/dev/analyzer/analysis"));
        assertEquals(1L, analysis.asRec().at(uri("read")).asRec().at(uri("count")).intValue(),
                "one read recorded under read/count");
        assertEquals(1L, analysis.asRec().at(uri("write")).asRec().at(uri("count")).intValue(),
                "one write recorded under write/count");
    }

    /**
     * One owner, not two: the object at the mount address is the space the memory indexes, so an append read back
     * through either path is the same list.
     */
    @Test
    void testTheMountAddressAnswersTheIndexedSpace() {
        Machine.evaluate("memspace::[pattern=>/dev/#]@::mem/space/dev");
        final Obj indexed = Machine.current().memory().spaces().jvm().get(uri("dev"));
        final Obj atMount = Machine.read(f("::mem/space/dev"));
        assertEquals(indexed.tid().toString(), atMount.tid().toString(), "the mount address answers the space, not a data copy");
        assertEquals(indexed.asRec().at(uri("pattern")).toString(), atMount.asRec().at(uri("pattern")).toString(),
                "the same pattern, read through the index or through the mount address");
    }

    /**
     * The machine-relative written form ({@code ~::mem/space/<name>}) mounts at the same index entry.
     */
    @Test
    void testTheMachineRelativeWrittenFormMountsUnderTheMemory() {
        Machine.evaluate("memspace::[pattern=>/dev2/#]@~::mem/space/dev2");
        assertTrue(Machine.current().memory().spaces().jvm().containsKey(uri("dev2")),
                "~::mem/space/dev2 is the index entry, not a separate address");
    }

    /**
     * A NESTED mount address ({@code ~::mem/space/web/http}) registers and routes: the intermediate grouping in the
     * index must not make it unreadable (the boot files mount at nested names).
     */
    @Test
    void testANestedMountIsIndexedAndRoutable() {
        Machine.evaluate("memspace::[pattern=>/web/#]@::mem/space/web/http");
        assertTrue(Memory.spaces(Machine.current().memory().spaces()).stream()
                        .anyMatch(space -> f("/web/#").equals(space.pattern())),
                "the nested mount is in the index");
        Machine.evaluate("/web/x -> 1");
        assertEquals(1, Machine.read(f("/web/x")).intValue(), "the nested space routes its own data");
    }
}
