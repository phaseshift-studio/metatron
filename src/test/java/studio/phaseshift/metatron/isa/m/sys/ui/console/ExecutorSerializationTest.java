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

package studio.phaseshift.metatron.isa.m.sys.ui.console;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.Tokens.RESULT;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The executor stands on a console that stands in the machine's memory, and
 * everything it holds — including where a turn left it — must WRITE: a read
 * of the console's {@code executor} key serializes exactly this graph.  A rec
 * with a
 * cycle in it is unserializable (the serializer guards only a direct
 * self-reference), so the graph the executor carries must terminate: these
 * probes traversal it the way the serializer does and name any loop they find.
 */
public class ExecutorSerializationTest extends AbstractMetatronTest {

    private static final fURI VID = f("/sys/console_probe");

    /**
     * A console with one completed code turn, stored where it stands — the
     * same structure the REPL hands the machine.
     */
    private Console aConsoleWithATurn() {
        final Console console = new Console(rec(), VID);
        Machine.write(VID, console);
        console.execute("7.mult(6)");
        return console;
    }

    @Test
    void theExecutorsWriteFinite() {
        final Console console = this.aConsoleWithATurn();
        try {
            assertDoesNotThrow(() -> {
                final String data = ObjmtronSerializer.single().write(console.executor());
                assertTrue(data.length() > 0, "the write produced data");
            }, "writing the executor — whatever a turn left in it — terminates");
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theExecutorsGraphHasNoCycle() {
        final Console console = this.aConsoleWithATurn();
        try {
            final String[] cycle = new String[1];
            traversal(console.executor(), new HashMap<>(), new ArrayList<>(), cycle, new int[1]);
            assertNull(cycle[0],
                    "no cycle through the executor" + (null != cycle[0] ? " — found:\n" + cycle[0] : ""));
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void aJobThatReadsTheConsoleWritesAPointerNeverACopy() {
        // */usr/marko/console/executor/result once failed with "prevented infinite recursion": the ledger held the live
        // machine of that very read, whose answer was the ledger. With answers only, a copy still nested every earlier
        // read in every later one (k reads rendered 2^k times over). An answer that lives in the console's space now
        // is received as a lazy pointer to where it lives, so repeated reads stay one level deep
        final Console console = this.aConsoleWithATurn();
        try {
            final Executor executor = console.executor();
            awaitAnswers(executor, 1);
            // read through the console's alias; an access point names the executor's own address, below the processor
            final fURI home = executor.vid();
            final fURI address = VID.extend("executor").extend("result");
            // a * read clones what it reads, so each place below is found by Java identity, not by a vid
            for (int read = 0; read < 3; read++)
                console.execute("*" + address);
            console.execute("*" + VID.extend("executor"));
            console.execute("*" + VID);
            console.execute("*" + VID.extend("executor").extend("history"));
            awaitAnswers(executor, 7);
            final List<Rec> answers = executor.at(uri(RESULT)).asLst().lstValue().stream().map(Obj::asRec).toList();
            checkEquality(this.LOG, answers.get(0).at(uri(OBJ)), jnt(42), true);
            for (int read = 1; read <= 3; read++)
                checkEquality(this.LOG, answers.get(read).atDirect(uri(OBJ)), auto_from_(home.extend("result")).tryToInst(), true);
            checkEquality(this.LOG, answers.get(4).atDirect(uri(OBJ)), auto_from_(home).tryToInst(), true);
            checkEquality(this.LOG, answers.get(5).atDirect(uri(OBJ)), auto_from_(VID).tryToInst(), true);
            checkEquality(this.LOG, answers.get(6).atDirect(uri(OBJ)), auto_from_(home.extend("history")).tryToInst(), true);
            // the whole ledger writes, finitely and flat: one entry per answer, none nested in another
            final Obj ledger = executor.at(uri(RESULT));
            final String written = ObjmtronSerializer.single().write(ledger);
            assertEquals(7, written.split("seq=>", -1).length - 1, "every answer's entry, and no nested copy of one:\n" + written);
            final String[] cycle = new String[1];
            traversal(ledger, new HashMap<>(), new ArrayList<>(), cycle, new int[1]);
            assertNull(cycle[0], "no cycle through the result ledger" + (null != cycle[0] ? " — found:\n" + cycle[0] : ""));
        } finally {
            closeConsole(console);
        }
    }

    /**
     * Wait up to two seconds for {@code count} answers: a job's is received when it halts, on a thread of its own.
     */
    private static void awaitAnswers(final Executor executor, final long count) {
        assertTrue(awaits(() -> executor.at(uri(RESULT)).asLst().count() >= count, 2000), "every answer is received at the result ledger");
    }

    /**
     * Traversal the graph the way the serializer does — a rec's stored entries in
     * order, a list's members in order — remembering the current path by
     * identity; the first repeat on the path is the cycle, reported with its
     * body.
     */
    private static void traversal(final Obj obj, final Map<Integer, Integer> onPath, final List<String> path, final String[] cycle, final int[] count) {
        count[0]++;
        if (count[0] > 100_000)
            throw new AssertionError("traversed 100k nodes without a cycle — the traversal and the serializer's structure disagree");
        final int id = System.identityHashCode(obj);
        path.add(label(obj));
        final Integer at = onPath.get(id);
        if (null != at) {
            cycle[0] = " ... " + String.join(" -> ", path.subList(Math.max(0, at - 3), path.size()));
        }
        onPath.put(id, path.size() - 1);
        if (null == cycle[0]) {
            if (obj.isRec()) {
                for (final Map.Entry<Obj, Obj> entry : obj.asRec().jvm().entrySet())
                    traversal(entry.getValue(), onPath, path, cycle, count);
            } else if (obj.isLst()) {
                for (final Obj member : obj.asLst().jvm())
                    traversal(member, onPath, path, cycle, count);
            }
        }
        path.remove(path.size() - 1);
        onPath.remove(id);
    }

    private static String label(final Obj obj) {
        return obj.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(obj));
    }
}
