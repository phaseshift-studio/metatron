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
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.HISTORY;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The executor is the VM's, not a console's: bootstrap files one at {@code ~/sys/executor}, a console adopts it —
 * naming where its stream is announced, the space its answers are judged against, and its user — and an access point read
 * at the executor's home is anchored at the address the stream is announced at.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MachineExecutorTest extends AbstractMetatronTest {

    @Test
    public void shouldFileTheVMsExecutorUnderItsProcessor() {
        final Obj filed = Machine.Helper.executor();
        assertInstanceOf(Executor.class, filed, "the VM files an executor at ~::proc/executor");
        assertEquals(f("::proc/executor"), ((Executor) filed).vid(), "the processor part, not the temp space");
        assertSame(filed, Machine.read(((Executor) filed).vid()), "and answers it at that address");
    }

    @Test
    public void shouldServeAConsoleWhereItsAccessPointsAreAnnounced() {
        final Executor executor = new Executor(null, f("/sys/machine_executor_test/executor"));
        assertFalse(executor.served(), "a fresh executor serves no console");
        executor.serves(f("/sys/machine_executor_test"), f("/usr/marko"));
        assertTrue(executor.served(), "an adopted one serves its console");
        assertEquals(f("/sys/machine_executor_test/executor"), executor.vid(),
                "and the adoption does not move the executor from its own address");
        assertEquals(f("/sys/machine_executor_test/#"), executor.consoleSpace(),
                "and the answer space is the console's own, never its parent's");
        assertEquals(uri("/usr/marko"), executor.defaultUser, "the adoption brings the session's user");
    }

    @Test
    public void shouldAnchorAnAccessPointWhereTheExecutorLives() {
        final Executor executor = (Executor) Machine.Helper.executor();
        final Obj view = Machine.read(executor.vid().extend(HISTORY));
        assertTrue(view.isLst(), "the access point answers at the executor's home");
        assertEquals(executor.vid().extend(HISTORY), view.vid(), "and is anchored at the address it is filed");
    }
}
