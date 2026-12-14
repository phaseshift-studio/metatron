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
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.*;
import studio.phaseshift.metatron.Tokens;

import static studio.phaseshift.metatron.Tokens.FUTURE;
import static studio.phaseshift.metatron.Tokens.RUN;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * V1's contract: a job that halts inside its budget answers the manifest; one that does not is pinned at
 * {@code <executor>/future/<id>}, answers that address as a handle, and lands its whole answer in the same slot
 * when it finishes. A pinned future travels as its address on the wire.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ExecutorPromiseTest extends AbstractMetatronTest {

    private static Executor executor() {
        return (Executor) Machine.Helper.executor();
    }

    private static Obj submit(final String line, final long budgetMs) {
        return executor().submit(ObjmtronSerializer.parse(line), uri_noobj(), budgetMs);
    }

    @Test
    public void aJobInsideItsBudgetAnswersTheManifest() {
        checkEquality(this.LOG, submit("1.plus(2)", 5000), jnt(3), true);
    }

    @Test
    public void aPendingJobIsPinnedAndItsSlotSaysRun() {
        final Obj answer = submit("1.sleep(millis::30000.0).mult(42)", 100);
        assertInstanceOf(FutureObj.class, answer, "a job past its budget answers its future");
        final fURI handle = ((FutureObj<?>) answer).vid();
        assertNotNull(handle, "and the future is pinned at an address");
        assertTrue(handle.toString().startsWith(executor().vid().extend(FUTURE).toString() + "/"),
                "under the executor's future door: " + handle);
        final Obj pending = Machine.read(handle);
        assertTrue(pending.isRec() && uri(RUN).equals(pending.asRec().at(uri(Tokens.STATE))),
                "the slot says run while the job runs: " + pending);
        assertTrue(executor().halt(handle), "and its handle halts it");
        assertTrue(awaits(() -> Machine.read(handle).isFail() || Machine.read(handle).isCaughtFail(), 5000),
                "the slot answers the fail once the halted job lands");
    }

    @Test
    public void aFinishedJobSettlesItsSlotWithTheWholeAnswer() {
        final Obj answer = submit("1.sleep(millis::300.0).mult(42)", 10);
        final fURI handle = ((FutureObj<?>) answer).vid();
        checkEquality(this.LOG, executor().resolve(handle, 5000), jnt(42), true);
        assertTrue(awaits(() -> jnt(42).equals(Machine.read(handle)), 3000),
                "the slot answers the whole answer once it lands");
    }

    @Test
    public void aPinnedFutureWritesAsItsAddress() {
        final Obj answer = submit("1.sleep(millis::800.0).mult(7)", 100);
        final FutureObj<?> future = (FutureObj<?>) answer;
        assertEquals(ObjmtronSerializer.single().write(uri(future.vid())),
                ObjmtronSerializer.single().write(future), "a pinned future travels as where it lives");
    }

}
