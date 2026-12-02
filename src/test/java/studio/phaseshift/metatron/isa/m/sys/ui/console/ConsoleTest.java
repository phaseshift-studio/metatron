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
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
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

    @Test
    void theConsoleKeepsOneExecutorOnItsOwnRec() {
        final Console console = new Console(rec(), VID);
        try {
            final Executor executor = console.<Executor>at(uri("executor"));
            assertSame(console.executor(), executor, "the rec's executor is the console's own");
            console.execute("7");
            // the doors read the ledgers as they stand: the submit door the line, the result door its answer
            final Lst submits = executor.at(uri("submit"));
            final Lst answers = executor.at(uri("result"));
            assertEquals(1L, submits.count(), "the console's line stands on the submit ledger");
            checkEquality(this.LOG, submits.lstValue().getFirst().asRec().at(uri(CODE)), jnt(7), true);
            assertFalse(submits.lstValue().getFirst().asRec().at(uri(USER)).isNoObj(), "the line names who submitted it");
            assertEquals(1L, answers.count(), "and its answer on the result ledger");
            checkEquality(this.LOG, answers.lstValue().getFirst().asRec().at(uri(OBJ)), jnt(7), true);
            checkEquality(this.LOG, answers.lstValue().getFirst().asRec().at(uri(SUBMIT)),
                    submits.lstValue().getFirst().asRec().at(uri(SEQ)), true);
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
            assertEquals(3L, executor.queue.count(), "every executed line stands on the submit ledger");
            assertEquals(3L, executor.at(uri("submit")).asLst().count(), "the submit door reads that same ledger");
            // a job's answer lands when it halts, on a thread of its own: wait for all three
            assertTrue(awaits(() -> executor.results.count() >= 3, 2000), "every answer lands");
            assertEquals(3L, executor.at(uri("result")).asLst().count(), "every answer lands, read through the result door");
            // each answer names the submit it answers, whatever order the jobs halted in
            final Map<Obj, Obj> answers = new HashMap<>();
            executor.results.lstValue().forEach(landed -> answers.put(landed.asRec().at(uri(SUBMIT)), landed.asRec().at(uri(OBJ))));
            final List<Obj> submits = executor.queue.lstValue().stream().map(submit -> submit.asRec().<Obj>at(uri(SEQ))).toList();
            checkEquality(this.LOG, answers.get(submits.get(0)), jnt(42), true);
            checkEquality(this.LOG, answers.get(submits.get(1)), jnt(5), true);
            checkEquality(this.LOG, answers.get(submits.get(2)), jnt(7), true);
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
}
