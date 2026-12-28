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
import studio.phaseshift.metatron.isa.m.ai.llm.type.mcp.mcpClient;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.space.http.HttpClient;
import studio.phaseshift.metatron.isa.m.web.space.http.httpClient;
import studio.phaseshift.metatron.isa.m.web.space.mqtt.mqttClient;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRecClient;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer.MQTT_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.web.type.MIME.MIMEType.APPLICATION_MTRON;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MCP_CLIENT_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A cluster of peer nodes — one {@link RemotePeerNode} (a forked JVM) per member — built by the fluent
 * {@link Builder}, connected by {@link Builder#interconnect()}, and reaped by {@link #close()}. A node can spawn a
 * cluster of its own ({@code node(i).build(...)}), so a cluster is one level of a tree.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class PeerCluster implements AutoCloseable {

    /** the namespace every node owns */
    public static final String ROOT = "/n";

    private final List<PeerNode> nodes;

    private PeerCluster(final List<PeerNode> nodes) {
        this.nodes = List.copyOf(nodes);
    }

    public static Builder build(final int count) {
        return new Builder(count);
    }

    public List<PeerNode> nodes() {
        return this.nodes;
    }

    public PeerNode node(final int oneBased) {
        return this.nodes.get(oneBased - 1);
    }

    /** run mtron source on one node */
    public Obj script(final int oneBased, final String... lines) {
        Obj last = noobj();
        for (final String line : lines)
            last = this.node(oneBased).script(line);
        return last;
    }

    /** run mtron source on every node */
    public Obj scriptAll(final String... lines) {
        Obj last = noobj();
        for (final PeerNode node : this.nodes)
            for (final String line : lines)
                last = node.script(line);
        return last;
    }

    /** reap one node's process, leaving its connect up — an outage, not a teardown */
    public void close(final int oneBased) {
        RemotePeerNode.cleanup(this.node(oneBased).authority().origin());
    }

    @Override
    public void close() {
        for (final PeerNode node : this.nodes)
            node.close();
    }

    /** the protocol a cluster serves and connects — one client type per node and n-1 clients per node on interconnect */
    private enum Protocol {
        WS("ws", "/mtron", a -> new WebSocketRecClient(new WebSocketRec(mutableMap(uri(HOST), uri(a)), WS_CLIENT_TID, null)),
                a -> new MRec(mutableMap(uri(HOST), uri(a)), WS_CLIENT_TID, null)),
        MQTT("mqtt", "", a -> new mqttClient(mutableMap(uri(HOST), uri(a), uri(OUT), uri(APPLICATION_MTRON.value)), MQTT_CLIENT_TID, null),
                a -> new MRec(mutableMap(uri(HOST), uri(a), uri(OUT), uri(APPLICATION_MTRON.value)), MQTT_CLIENT_TID, null)),
        MCP("ws", "/mcp", a -> new mcpClient(mutableMap(uri(HOST), uri(a)), MCP_CLIENT_TID, null),
                a -> new MRec(mutableMap(uri(HOST), uri(a)), MCP_CLIENT_TID, null)),
        HTTP("http", "/mtron", a -> new HttpClient(uri(a), rec0()),
                a -> new MRec(mutableMap(uri(HOST), uri(a)), httpClient.HTTP_CLIENT_TID, null));

        private final String scheme;
        private final String route;
        private final Function<fURI, Client> connect;
        private final Function<fURI, Obj> clientRec;

        Protocol(final String scheme, final String route, final Function<fURI, Client> connect, final Function<fURI, Obj> clientRec) {
            this.scheme = scheme;
            this.route = route;
            this.connect = connect;
            this.clientRec = clientRec;
        }

        Client connect(final fURI authority) {
            return this.connect.apply(authority);
        }

        /** a client VALUE (typed, never constructed) — shipped to a node, constructed there, so it connects from there */
        Obj clientRec(final fURI endpoint) {
            return this.clientRec.apply(endpoint);
        }
    }

    public static final class Builder {

        private final int count;
        private Protocol protocol = Protocol.WS;
        private int[] ports = new int[0];
        private fURI boot;
        private fURI[] prefixes = new fURI[0];
        private boolean byPort;
        private boolean mesh;

        private Builder(final int count) {
            this.count = count;
        }

        public Builder wsServers(final int... ports) { this.protocol = Protocol.WS; this.ports = ports; return this; }
        public Builder mcpServers(final int... ports) { this.protocol = Protocol.MCP; this.ports = ports; return this; }
        public Builder mqttServers(final int... ports) { this.protocol = Protocol.MQTT; this.ports = ports; return this; }
        public Builder httpServers(final int... ports) { this.protocol = Protocol.HTTP; this.ports = ports; return this; }

        public Builder bootAll(final String boot) { this.boot = f(boot); return this; }

        public Builder prefixes(final fURI... prefixes) { this.prefixes = prefixes; return this; }

        public Builder prefixesByPort() { this.byPort = true; return this; }

        public Builder interconnect() { this.mesh = true; return this; }

        public PeerCluster create() {
            final List<fURI> addresses = addresses();
            final List<PeerNode> nodes = new ArrayList<>(this.count);
            final List<Client> clients = new ArrayList<>(this.count);
            for (int i = 0; i < this.count; i++) {
                final fURI requested = f("").scheme(this.protocol.scheme).host("localhost").port(addresses.get(i).port()).extend(f(ROOT));
                final fURI endpoint = RemotePeerNode.spawn(requested, this.boot, Rec.rec_noobj()).origin().extend(this.protocol.route);
                final Client client = this.protocol.connect(endpoint);
                clients.add(client);
                nodes.add(new RemotePeerNode(endpoint, client));
            }
            if (this.mesh)
                interconnect(nodes, addresses);
            registerPrefixes(clients, addresses);
            return new PeerCluster(nodes);
        }

        /** explicit ports, or a free port per node */
        private List<fURI> addresses() {
            final List<fURI> out = new ArrayList<>(this.count);
            for (int i = 0; i < this.count; i++) {
                final int port = i < this.ports.length ? this.ports[i] : freePort();
                out.add(f("").scheme(this.protocol.scheme).host("localhost").port(port).extend(f(this.protocol.route)));
            }
            return out;
        }

        /** each node connects every other — the full mesh of n-1 clients per node, shipped and constructed where they run */
        private void interconnect(final List<PeerNode> nodes, final List<fURI> addresses) {
            for (int i = 0; i < nodes.size(); i++)
                for (int j = 0; j < nodes.size(); j++)
                    if (i != j)
                        nodes.get(i).eval(start_(this.protocol.clientRec(addresses.get(j))).count_());
        }

        /** connect each named node into the peer map and name it: {@code //<name>} maps to the node's endpoint */
        private void registerPrefixes(final List<Client> clients, final List<fURI> addresses) {
            final fURI[] names = this.byPort
                    ? addresses.stream().map(address -> f("//" + address.port())).toArray(fURI[]::new)
                    : this.prefixes;
            for (int i = 0; i < clients.size() && i < names.length; i++) {
                Network.Helper.index((Obj) clients.get(i));
                Machine.current().network().registerPrefix(names[i], addresses.get(i));
            }
        }

        private static int freePort() {
            try (final java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
                return socket.getLocalPort();
            } catch (final Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
