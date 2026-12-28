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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;

import java.io.Closeable;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * AN OBJ LEAVING THIS HOST NAMES ITS PLACE BY THE NETWORK (open 7 of the location/data rulings, Marko 2026-12-10):
 * {@link Network.Helper#networkNormalize} renames the vid of each obj sent that names this host, written from
 * {@code ~} or {@code //local} or rooted with no host, by this host's {@code ::net/host} over the transport it leaves
 * by, and by the bare host name where no listener of this machine serves that transport, as none here serves
 * {@code nope:}. Any other vid stays, and only a copy is renamed, never the obj sent.
 */
public class NetworkNormalizeTest extends AbstractMetatronTest {

    private static String host() {
        return Machine.current().network().read(f(HOST)).uriValue().toString();
    }

    /**
     * Each row: the vid the obj is sent with % the vid it leaves with, {@code HOST} this host's {@code ::net/host}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "~                 % //HOST",
            "~/x               % //HOST/x",
            "//local/x         % //HOST/x",
            "//local::a::/x    % //HOST::a::/x",
            "::a::/x           % //HOST::a::/x",
            "/x                % //HOST/x",
            "::proc/fail/3     % //HOST::proc/fail/3",
            // a relative uri leaves as one, its machine's (ruling 23): the root's, a machine's, here's and //local's
            ":::x              % //HOST:::x",
            "::a:::x           % //HOST::a:::x",
            "~:::x             % //HOST:::x",
            "//local:::x       % //HOST:::x",
            ":::g:V/1          % //HOST:::g:V/1",
            // a loopback written form names this box: its scheme, port and path stay (Marko, 2026-12-11)
            "ws://localhost:1111/x % ws://HOST:1111/x",
            "ws://127.0.0.1:1111/x % ws://HOST:1111/x",
            // any other vid stays: a host's, a vocabulary's, and a relative one, as a reply's trip tag is, and the loop
            // client's, whose self is no loopback written form
            "ws://peer:1/x     % ws://peer:1/x",
            "loop://self/x     % loop://self/x",
            "g:V/1             % g:V/1",
            "x/y               % x/y",
            "0xa3f91c2b        % 0xa3f91c2b",
    })
    void testAVidLeavesInNetworkForm(final String sent, final String leaves) {
        final Obj obj = jnt(5).selfVID(f(sent.trim()));
        final Obj leaving = Network.Helper.networkNormalize(obj, f("nope:"));
        checkEquality(LOG, uri(f(leaves.trim().replace("HOST", host()))), uri(leaving.vid()), true);
        checkEquality(LOG, uri(f(sent.trim())), uri(obj.vid()), true);
    }

    /**
     * A STREAM IS NORMALIZED OBJ BY OBJ, an obj with no vid leaves with none, and what an obj holds is never traversed.
     */
    @Test
    void testAStreamLeavesObjByObj() {
        final Obj leaving = Network.Helper.networkNormalize(
                objs(jnt(5).selfVID(f("~/x")), jnt(6).selfVID(f("x/y")), jnt(7)), f("nope:"));
        checkEquality(LOG,
                objs(uri("//" + host() + "/x"), uri("x/y"), uri("none")),
                objs(leaving.stream().<Obj>map(obj -> null == obj.vid() ? uri("none") : uri(obj.vid())).toList()),
                true);
        // ... and a stream no member of which names this host leaves as itself
        final Obj stream = objs(jnt(5).selfVID(f("x/y")), jnt(6));
        checkEquality(LOG, bool(true), bool(stream == Network.Helper.networkNormalize(stream, f("nope:"))), true);
    }

    /**
     * NAMED AT THE LISTENER IT LEAVES BY: a reply leaves by one of this machine's own listeners (a server's, written
     * here by a loopback alias of its bind) and a request by the peer a client reaches, named at this machine's listener
     * for that scheme, so the far side can reach back; with no listener of the transport's scheme, by the bare host.
     * Each row: the transport % the vid {@code ~/x} leaves with, {@code PORT} the listener's port.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "ws://localhost:PORT  % ws://HOST:PORT/x",
            "ws://elsewhere:9999  % ws://HOST:PORT/x",
            "mqtt://elsewhere:1883 % //HOST/x",
    })
    void testAVidIsNamedAtTheListenerItLeavesBy(final String transport, final String leaves) {
        final String port = String.valueOf(generatePort());
        final Closeable listener = wsServer.serve(f("ws://0.0.0.0:" + port), rec());
        try {
            final Obj leaving = Network.Helper.networkNormalize(
                    jnt(5).selfVID(f("~/x")), f(transport.trim().replace("PORT", port)));
            checkEquality(
                    LOG,
                    uri(f(leaves.trim().replace("HOST", host()).replace("PORT", port))),
                    uri(leaving.vid()),
                    true);
        } finally {
            CommonUtil.close(listener);
        }
    }

    /**
     * A NAME TRAVELS AS WRITTEN (Marko, 2026-12-11): only plain data's vid says where it was written
     * ({@link studio.phaseshift.metatron.isa.Space.Helper#plain}). A call's, a type's or an instruction set's vid is its
     * name, the same on either side, so it leaves as it is, rooted path and all.
     */
    @Test
    void testANameTravelsAsWritten() {
        final Obj call = ObjmtronSerializer.parse("plus(2)").selfVID(f("/x"));
        final Obj leaving = Network.Helper.networkNormalize(call, f("nope:"));
        checkEquality(LOG, uri(f("/x")), uri(leaving.vid()), true);
        checkEquality(LOG, bool(true), bool(call == leaving), true);
    }

    /* another machine announcing this host's ::net/host at a port: a roster row as mDNS files it */
    private static void announced(final String port) {
        Machine.write(
                Network.ROOT_ROSTER,
                rec(mutableMap(
                        uri(MACHINE),
                        rec(mutableMap(
                                uri("otherbox.local"),
                                rec(
                                        uri(MTRON),
                                        rec(
                                                uri(WS),
                                                objs(
                                                        uri("ws://10.0.0.2:" + port + "/mtron"),
                                                        uri("ws://" + host() + ":" + port + "/mtron")))))))));
    }

    /**
     * A NAME TWO MACHINES ANSWER TO NAMES NEITHER (Marko, 2026-12-11: "fail on shipping"): while the roster lists the
     * name an obj would leave by as another machine's (mDNS files it from that machine's {@code host=}), what would leave
     * named by it leaves as a fail instead, so no far side can write back to the wrong box. The name is this host at a
     * port: the bare host, where no listener of this machine serves the transport, is any machine's at that host, and a
     * loopback vid names its own port. A vid that names another place leaves as it is.
     */
    @Test
    void testANameAnotherMachineAnswersToLeavesNothing() {
        announced("8555");
        try {
            checkEquality(LOG, bool(true),
                    bool(Network.Helper.networkNormalize(jnt(5).selfVID(f("~/x")), f("nope:")).isFail()), true);
            checkEquality(LOG, bool(true),
                    bool(Network.Helper.networkNormalize(jnt(5).selfVID(f("ws://localhost:8555/x")), f("nope:")).isFail()),
                    true);
            checkEquality(LOG, uri(f("ws://" + host() + ":1111/x")),
                    uri(Network.Helper.networkNormalize(jnt(5).selfVID(f("ws://localhost:1111/x")), f("nope:")).vid()), true);
            checkEquality(LOG, uri(f("ws://peer:1/x")),
                    uri(Network.Helper.networkNormalize(jnt(5).selfVID(f("ws://peer:1/x")), f("nope:")).vid()), true);
        } finally {
            Machine.write(Network.ROOT_ROSTER, rec(mutableMap()));
        }
    }

    /**
     * MACHINES ON ONE BOX ARE TOLD APART BY THEIR PORTS (Marko, 2026-12-16): another machine announcing this host at a
     * port of its own names another service, so an obj leaving by this machine's listener keeps its name; one announcing
     * this host at the port this machine serves contests it. Each row: the port the other machine announces % the vid
     * {@code ~/x} leaves with, {@code PORT} this machine's listener, {@code OTHER} another port, {@code fail} none.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "OTHER % ws://HOST:PORT/x",
            "PORT  % fail",
    })
    void testMachinesOnOneBoxAreToldApartByTheirPorts(final String other, final String leaves) {
        final String port = String.valueOf(generatePort());
        final Closeable listener = wsServer.serve(f("ws://0.0.0.0:" + port), rec());
        announced(other.trim().replace("OTHER", String.valueOf(Integer.parseInt(port) + 1)).replace("PORT", port));
        try {
            final Obj leaving = Network.Helper.networkNormalize(jnt(5).selfVID(f("~/x")), f("ws://localhost:" + port));
            checkEquality(LOG,
                    "fail".equals(leaves.trim()) ? uri("fail") : uri(f(leaves.trim().replace("HOST", host()).replace("PORT", port))),
                    leaving.isFail() ? uri("fail") : uri(leaving.vid()),
                    true);
        } finally {
            Machine.write(Network.ROOT_ROSTER, rec(mutableMap()));
            CommonUtil.close(listener);
        }
    }
}
