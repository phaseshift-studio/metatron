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

package studio.phaseshift.metatron.isa.m.mach.type.network;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;

/**
 * A metatron node this machine can talk to and that can spawn peers of its own: the contract is {@link Client}'s
 * (eval, to, from, liveness) plus an identity ({@link #authority()}) and a teardown ({@link #close()}). A node is
 * either this machine ({@link LocalPeerNode}) or a forked one ({@link RemotePeerNode}).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface PeerNode extends Client, AutoCloseable {

    /**
     * the authority this node answers at — the home key for the local node, a connect uri for a forked one
     */
    fURI authority();

    /**
     * evaluate one line of mtron source on this node — an {@link #eval(Obj)} of the parsed line
     */
    default Obj script(final String line) {
        return this.eval(Machine.parse(line));
    }

    @Override
    void close();
}
