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

package studio.phaseshift.metatron;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.console.CommandPalette;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * -w does what its revamp says: after boot it connects the websocket, names it {@code //0} in the prefix table, and
 * points the console's lines at it ({@code :remote //0}) — an ordinary ws client, no wire change.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BootLoaderWebSocketTest extends AbstractMetatronTest {

    @Test
    public void theWebSocketTargetIsConnectedNamedAndTheConsoleMovesThere() {
        final fURI socket = f("ws://localhost:" + generatePort());
        wsServer.serve(socket, rec(uri("/mtron"), uri(mtron_wsHandler.WS_MTRON_HANDLER_TID.toString())));
        final Console console = new Console(rec(), f("/sys/console_ws_flag_test"));
        new CommandPalette(console).attach(rec());
        try {
            BootLoader.attachWebSocket(socket);
            checkEquality(this.LOG, uri(console.remote), uri("//0"), true);
            checkEquality(this.LOG, str(console.prefix), str("move(//0).."), true);
            final Obj named = Component.Prefix.Helper.effectivePrefix(Machine.current().network(), f("0"));
            assertFalse(named.isNoObj(), "the //0 prefix names the target: " + named);
        } finally {
            closeConsole(console);
        }
    }
}
