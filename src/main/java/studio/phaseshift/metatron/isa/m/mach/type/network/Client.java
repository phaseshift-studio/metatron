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
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.InstSetProviderObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import static studio.phaseshift.metatron.Tokens.INST;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * CLIENT — the one Java API every protocol client answers, the harness's own line to a peer: the three
 * instructions a metatron node must serve for universal computing, exposed as methods. {@code ws_client},
 * {@code mcp_client} and {@code http_client} each implement it.
 * <p>
 * A capability a client does not serve is a refusal, not a read of nothing: {@link #eval(Obj)} on a client with no
 * {@code eval} (the {@code http_client}, whose POST stores and evaluates nothing) throws, mirroring the mtron layer,
 * where the same absence is the missing {@code inst => eval} override and {@code law_shard} declines to ship code
 * there. The two expressions of the fact never drift.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Client extends InstSetProviderObj {

    /** Index the existing network overrides when the client installs them. */
    static void installInstSet(final Rec client) {
        final Obj overrides = client.atDirect(uri(INST));
        if (overrides.isRec() && !client.jvm().containsKey(uri(INSTSET))) {
            final InstSet isa = InstSet.of(overrides.asRec().jvm().values().stream().filter(Obj::isObjInst).map(Obj::asInst).toList());
            if (!isa.isNoObj()) client.jvm().put(uri(INSTSET), isa);
        }
    }

    /**
     * Evaluate {@code code} where the client reaches, and answer its result. A client that serves no {@code eval}
     * refuses: {@link studio.phaseshift.metatron.util.MTronException}.
     */
    Obj eval(Obj code);

    /**
     * Write {@code obj} at {@code address} through the client, and answer the write's answer (the obj written).
     */
    Obj to(Obj obj, fURI address);

    /**
     * Read {@code address} through the client.
     */
    Obj from(fURI address);

    /**
     * Whether the client's connection is live right now.
     */
    boolean isConnected();
}
