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

package studio.phaseshift.metatron.isa.m.web.space.ws.handler;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.Handshakedata;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.space.PortalSpace;

import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** A portal client bound to one accepted mtron websocket. */
public final class portal_wsHandler extends mtron_wsHandler implements PortalSpace.Client {
    private final PortalSpace portal;
    private final fURI session;

    public portal_wsHandler(final PortalSpace portal, final Rec config, final fURI request, final fURI vid) {
        super(mutableMap(config.jvm()), vid);
        this.portal = portal;
        this.session = portal.connect(request, this);
    }

    @Override
    public void onOpen(final WebSocket conn, final Handshakedata handshake) {
        super.onOpen(conn, handshake);
        this.send(uri(this.session));
    }

    @Override
    public void close() {
        super.close();
    }

    @Override
    public void changed() {
        if (null != this.getWebSocket() && this.state())
            Network.Helper.dispatch(Network.Helper.overrideIn(this, TO_INST_TID),
                    instB(TO_INST_TID, lst(uri("/session"))), bool(true));
    }

    @Override
    public void onClose(final WebSocket conn, final int code, final String reason, final boolean remote) {
        try {
            super.onClose(conn, code, reason, remote);
        } finally {
            this.portal.disconnect(this.session, this);
        }
    }
}
