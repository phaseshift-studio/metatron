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
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

/**
 * This JVM as a peer node — the root of a cluster. Nothing is forked: its methods act on {@link Machine} directly and
 * its close is a no-op.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class LocalPeerNode implements PeerNode {

    public static LocalPeerNode spawn() {
        return new LocalPeerNode();
    }

    private LocalPeerNode() {
    }

    @Override public fURI authority() { return fURI.Singleton.f("~"); }
    @Override public InstSet instset() { return Machine.current().instset(); }
    @Override public Obj eval(final Obj code) { return Machine.evaluate(code.asCode()); }
    // a line of source is its text, this machine's to compile
    @Override public Obj script(final String line) { return Machine.evaluate(line); }
    @Override public Obj to(final Obj obj, final fURI address) { Machine.write(address, obj); return obj; }
    @Override public Obj from(final fURI address) { return Machine.read(address); }
    @Override public boolean isConnected() { return true; }
    @Override public void close() { }
}
