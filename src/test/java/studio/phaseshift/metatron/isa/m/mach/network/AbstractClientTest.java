/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 *  You should have received a copy of the GNU Affero General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.EVAL_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE CLIENT CONTRACT — one test per method of {@link Client}, run against each protocol's live server by a subclass.
 * A subclass brings its server up in {@code @BeforeAll}, answers {@link #newClient()} and {@link #supportsEval()}, and
 * (for a client that reads and writes the web rather than a store) overrides {@link #testTo()} and {@link #testFrom()}.
 */
public abstract class AbstractClientTest extends AbstractMetatronTest {

    protected Client client;

    protected abstract Client newClient() throws Exception;

    /**
     * whether the client serves {@code eval} — an http client does not, and its subclass answers false to skip the test
     */
    protected abstract boolean supportsEval();

    @BeforeEach
    void setUpClient() throws Exception {
        this.client = newClient();
    }

    @AfterEach
    void tearDownClient() throws Exception {
        if (this.client instanceof AutoCloseable closeable)
            closeable.close();
        this.client = null;
    }

    @Test
    void testClientInstructionSet() {
        final Rec receiver = (Rec) this.client;
        final InstSet isa = this.client.instset();
        assertSame(isa, receiver.atDirect(uri(INSTSET)));
        assertEquals(1, isa.insts(FROM_INST_TID).size());
        assertEquals(1, isa.insts(TO_INST_TID).size());
        assertEquals(this.supportsEval() ? 1 : 0, isa.insts(EVAL_INST_TID).size());
        for (final var tid : List.of(FROM_INST_TID, TO_INST_TID, EVAL_INST_TID)) {
            final var override = Network.Helper.overrideIn(receiver, tid);
            if (isa.insts(tid).isEmpty()) assertTrue(override.isNoObj());
            else assertSame(override.f(), isa.insts(tid).getFirst().f());
        }
    }

    @Test
    void testTo() {
        checkEquality(LOG, jnt(42), this.client.to(jnt(42), f("/client/to")), true);
        checkEquality(LOG, jnt(42), Space.Helper.detach(Machine.read(f("/client/to"))), true);
    }

    @Test
    void testFrom() {
        Machine.write(f("$from"), jnt(7));
        checkEquality(LOG, jnt(7), this.client.from(f("$from")), true);
    }

    public void checkExpression(final String code, final String expected) {
        mInstSetCases.checkCodeResult(LOG, code, expected, this.client.eval(Machine.parse(code)));
    }

    @Test
    void testEval() {
        Assumptions.assumeTrue(supportsEval());
        checkEquality(LOG, jnt(3), this.client.eval(Machine.parse("1.plus(2)")), true);
    }

    @Test
    void testIsConnected() {
        assertTrue(this.client.isConnected(), "the client is live while its server is up");
    }
}
