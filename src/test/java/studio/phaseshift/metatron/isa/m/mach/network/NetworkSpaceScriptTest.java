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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * THE NETWORK IS A SPACE, AND ITS MAPS ARE ITS DATA. A level's peers and its listeners are each ONE entry of the
 * level's space — {@code peer} and {@code listener}, maps keyed by a member's path encoding
 * ({@code ws/lab/8555/mtron => peer::T}) — beside {@code host}, {@code status} and the root's {@code roster}. So every
 * read is the space's own addressing and none is a bespoke access point: {@code *<::net/+>} hands the maps out with the other
 * entries, {@code *<::net/peer>} is a read like any other, a member and its fields are read at their keys' paths, and
 * the uri tree ({@code ::net.>>.>>.>>}) traversals down through a map's keys to its members and their fields, exactly
 * as it traversals a path-keyed rec in any space ({@code /a -> [b/c=>1]} traversals {@code /a/b}, then {@code /a/b/c}).
 * <p>
 * The members are connected silently ({@code [DIAL_SILENT]}: a client that declares what a peer is talked to with and is
 * never live, so no socket opens) and the hosts are dot-free, so no address in a script reads as an instruction. A
 * pushed frame's level is used where the whole level is compared, because it holds nothing a script did not put there
 * but its {@code host}, {@code status}, and {@code topology}.
 */
public class NetworkSpaceScriptTest extends NetworkScriptTest {

    /**
     * a red line aborts its script, so the pop at its end may never run: the next script starts at the root regardless
     */
    @AfterEach
    public void backToTheRoot() {
        this.resetToRoot();
    }

    /**
     * {@code *<::net/+>} HANDS OUT THE PEER MAP, and the map is read like any entry. Its members sit at their keys,
     * and the uri tree enters the map through those keys, a path segment at a time, down to the members and then into
     * their fields: the http member's key is one segment shorter than the ws member's, so the fourth step reaches the
     * ws member and the http member's fields at once.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[DIAL_SILENT ws://lab:8555/mtron]",
            "[DIAL_SILENT http://quarry:8777]",
            "*::net/+.>>ws/lab/8555/mtron.>>origin             % <ws://lab:8555>             [-- ::net/+ hands out the peer map, its member at its key --]",
            "*::net/peer.>>.count()                             % 2                           [-- the map is read like any entry --]",
            "*::net/peer/ws/lab/8555/mtron/origin               % <ws://lab:8555>             [-- a member's field, at its key's path --]",
            "::net/peer.>>                                      % {<::net/peer/ws>,<::net/peer/http>}",
            "::net/peer.>>.>>.>>                                % {<::net/peer/ws/lab/8555>,<::net/peer/http/quarry/8777>}",
            "::net/peer.>>.>>.>>.>>                             % {<::net/peer/ws/lab/8555/mtron>,<::net/peer/http/quarry/8777/origin>,<::net/peer/http/quarry/8777/host>,<::net/peer/http/quarry/8777/client>}",
            "::net/peer/ws/lab/8555/mtron.>>                    % {<::net/peer/ws/lab/8555/mtron/origin>,<::net/peer/ws/lab/8555/mtron/host>,<::net/peer/ws/lab/8555/mtron/client>}"
    })
    void testThePeerMapIsAnEntryOfTheRootLevel() {
    }

    /**
     * A LEVEL'S URI TREE IS ITS ENTRIES. A fresh frame's level holds its own {@code host}, {@code status}, and {@code topology}. The
     * first connect adds the {@code peer} entry, and the last hang-up takes it away again, because a map with no member
     * is an absent field, not an empty one.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] *~.push(~::network_lab::)",
            "::network_lab::net.>>                               % {<::network_lab::net/host>,<::network_lab::net/status>,<::network_lab::net/topology>}                               [-- nothing connected --]",
            "*::network_lab::net/peer.count()                    % 0",
            "[DIAL_SILENT ws://lab:8555/mtron]",
            "::network_lab::net.>>                               % {<::network_lab::net/host>,<::network_lab::net/peer>,<::network_lab::net/status>,<::network_lab::net/topology>}  [-- the map is an entry of the level --]",
            "*<::network_lab::net/peer/>.>>                      % *<::network_lab::net/peer/ws>   % true   [-- x/ reads the arrows below x: ws => what lies below peer/ws --]",
            "*<::network_lab::net/peer/>.>>lab/8555/mtron.>>origin  % <ws://lab:8555>",
            "[STATE] <::network_lab::net/peer/ws/lab/8555/mtron> -> noobj",
            "*::network_lab::net/peer.count()                    % 0                           [-- the last member gone, the map is gone with it --]",
            "::network_lab::net.>>                               % {<::network_lab::net/host>,<::network_lab::net/status>,<::network_lab::net/topology>}",
            "[STATE] *~.pop(_)"
    })
    void testALevelsUriTreeIsItsEntries() {
    }

    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] *~.push(~::topology_lab::)",
            "<::topology_lab::net/topology> -> 1       % noobj",
            "<::topology_lab::net/topology> -> noobj   % noobj",
            "*<::topology_lab::net/topology>           % [<::topology_lab::>=>[,]]",
            "*<::topology_lab::net/topology> >> format % /m/struct/pipe_str::'::topology_lab::'",
            "<::topology_lab::net/+> -> noobj          % noobj",
            "*<::topology_lab::net/host>.count()       % 0",
            "*<::topology_lab::net/topology>           % [<::topology_lab::>=>[,]]",
            "*<::topology_lab::net>.dom().?=topology   % topology",
            "[STATE] *~.pop(_)"
    })
    void testRetractionPreservesTheTopologyMethod() {
    }

    /**
     * A PATTERN REACHES THE MEMBERS AT THEIR KEYS' DEPTH, and a hang-up is a deletion at a member's key — one API
     * leaves and its sibling under the same service stays.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] *~.push(~::network_lab::)",
            "[DIAL_SILENT ws://lab:8555/mtron]",
            "[DIAL_SILENT ws://lab:8555/mcp]",
            "*::network_lab::net/peer/ws/lab/8555/+.>>host       % {<ws://lab:8555/mtron>,<ws://lab:8555/mcp>}",
            "::network_lab::net/peer/ws/lab/8555.>>              % {<::network_lab::net/peer/ws/lab/8555/mtron>,<::network_lab::net/peer/ws/lab/8555/mcp>}",
            "[STATE] <::network_lab::net/peer/ws/lab/8555/mcp> -> noobj",
            "::network_lab::net/peer/ws/lab/8555.>>              % <::network_lab::net/peer/ws/lab/8555/mtron>               [-- one API hung up, its sibling stays --]",
            "*::network_lab::net/peer.>>.count()                 % 1",
            "[STATE] <::network_lab::net/peer/#> -> noobj",
            "*::network_lab::net/peer.count()                    % 0",
            "[STATE] *~.pop(_)"
    })
    void testAPatternReachesTheMembersAtTheirKeysDepth() {
    }

    /**
     * A WILDCARD KEY IS A KEY. The web gateway keys as {@code http/#}, and hanging it up retracts that member alone —
     * as a pattern, the same address would take every http member with it — while {@code http/+} takes the one segment
     * the gateway's key writes, read literally (fURI.matches, Marko 2026-12-24: stored keys keep the literal matcher). The map stays the level's to construct:
     * neither a member's field nor the map itself takes a written value, and the Java accessor reads the entry the
     * space holds.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] *~.push(~::network_lab::)",
            "[DIAL_SILENT http://#]",
            "[DIAL_SILENT http://quarry:8777]",
            "[PROBE_PEERCOUNT]",
            "*/m/networkProbe/peercount                             % 2                           [-- the accessor reads the entry the space holds --]",
            "[STATE] <::network_lab::net/peer/http/#> -> noobj",
            "*<::network_lab::net/peer>.>>.>>host                 % <http://quarry:8777>        [-- the gateway alone left: its key is literal, not a pattern --]",
            "[DIAL_SILENT http://#]",
            "[STATE] <::network_lab::net/peer/http/+> -> noobj",
            "*<::network_lab::net/peer>.>>.>>host                 % <http://quarry:8777>        [-- a + takes the one segment the gateway's key writes, #, and not quarry/8777 --]",
            "[STATE] <::network_lab::net/peer/http/quarry/8777/host> -> <http://elsewhere:1>",
            "*<::network_lab::net/peer/http/quarry/8777/host>     % <http://quarry:8777>        [-- a member's field is not written --]",
            "[STATE] <::network_lab::net/peer> -> [quarry=>1]",
            "*<::network_lab::net/peer>.>>.count()                % 1                           [-- nor is the map --]",
            "[PROBE_PEERCOUNT]",
            "*/m/networkProbe/peercount                             % 1",
            "[STATE] *~.pop(_)"
    })
    void testAWildcardKeyIsAKey() {
    }

    /**
     * THE LISTENER MAP IS AN ENTRY TOO. A socket this machine serves through is its {@code listener} member, keyed by
     * the socket's path encoding (a loopback host keys as {@code localhost}), so it is handed out by
     * {@code *<::net/+>}, read at {@code *<::net/listener>}, and traversed to by the uri tree.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*::net/listener.>>.count()                         % 1",
            "*::net/+.>>ws/localhost/{{port}}.>>origin          % <ws://127.0.0.1:{{port}}>",
            "::net/listener.>>.>>.>>                            % <::net/listener/ws/localhost/{{port}}>",
            "*::net/listener/ws/localhost/{{port}}/origin       % <ws://127.0.0.1:{{port}}>",
    }, delimiter = '%')
    void testTheListenerMapIsAnEntry(final String code, final String expected) {
        final String port = String.valueOf(generatePort());
        final fURI socket = f("ws://127.0.0.1:" + port);
        try {
            this.script("[STATE] ws_server::[origin=><" + socket + ">]");
            checkCodeParseApply(LOG, code.replace("{{port}}", port), expected.replace("{{port}}", port));
        } finally {
            Machine.current().network().unlisten(socket);
        }
    }
}
