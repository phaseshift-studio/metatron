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
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A console is one consumer of its executor, not the executor itself: it
 * references the one that stands on its own rec, and the turns it takes stay
 * on that executor's ledgers after the turn is over — so a read of the
 * executor's doors (the submit and the result ones) sees the whole session,
 * not just the last line.
 */
public class ConsoleTest extends AbstractMetatronTest {

    private static final fURI VID = f("/sys/console_test");

    /**
     * Join a started machine's answer on the test thread; pass any other
     * answer through as itself.
     */
    private static Obj answer(final Obj obj) {
        final Obj value = obj.asRec().at(uri(OBJ));
        if (!(value instanceof Computer mach))
            return value;
        try {
            return mach.future().get();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw MTronException.of("interrupted awaiting %s", mach);
        } catch (final ExecutionException e) {
            throw MTronException.of(e);
        }
    }

    @Test
    void theConsoleKeepsOneExecutorOnItsOwnRec() {
        final Console console = new Console(rec(), VID);
        try {
            final Executor executor = console.<Executor>at(uri("executor"));
            assertSame(console.executor(), executor, "the rec's executor is the console's own");
            assertSame(executor.queue, executor.<Lst>at(uri("submit")),
                    "the submit door is the ledger the console pushes onto");
            assertSame(executor.results, executor.<Lst>at(uri("result")),
                    "the result door is the ledger the console takes from");
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theConsolesTurnsStayOnThatExecutorsLedgers() {
        final Console console = new Console(rec(), VID);
        try {
            console.execute("7.mult(6)");
            console.execute("2.plus(3)");
            console.execute("7");
            final Executor executor = console.executor();
            assertEquals(3L, executor.queue.count(), "every executed unit stands on the submit ledger");
            assertEquals(3L, executor.results.count(), "every answer stands on the result ledger");
            assertEquals(3L, executor.at(uri("submit")).asLst().count(), "the submit door reads that same ledger ...");
            assertEquals(3L, executor.at(uri("result")).asLst().count(), "... as does the result door");
            checkEquality(this.LOG, answer(executor.results.at(0)), jnt(42), true);
            checkEquality(this.LOG, answer(executor.results.at(1)), jnt(5), true);
            checkEquality(this.LOG, executor.results.at(2).asRec().at(uri(OBJ)), jnt(7), true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theConsolesExecutorIsReadableWhereTheConsoleStands() {
        final Console console = new Console(rec(), VID);
        try {
            console.execute("7.mult(6)");
            Machine.write(VID, console);
            final Obj read = Machine.read(VID.extend("executor"));
            checkEquality(this.LOG, read, console.executor(), true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void aDetachedTurnLeavesTheRemainderOnTheLedgers() {
        final Console console = new Console(rec(), VID);
        try {
            final Executor executor = console.executor();
            executor.push(ObjmtronSerializer.parse("7.mult(6)"));
            executor.push(ObjmtronSerializer.parse("2.plus(3)"));
            executor.step();
            executor.clear();
            assertFalse(executor.ready(), "the detached line's remainder does not run");
            assertEquals(2L, executor.queue.count(), "but it stays on the submit ledger ...");
            assertEquals(2L, executor.<Lst>at(uri("submit")).count(), "... visible on the door");
            assertEquals(1L, executor.results.count(), "and the unit that did run keeps its answer");
        } finally {
            closeConsole(console);
        }
    }
}
