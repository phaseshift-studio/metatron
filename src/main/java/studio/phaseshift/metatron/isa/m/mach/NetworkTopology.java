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

package studio.phaseshift.metatron.isa.m.mach;

import static studio.phaseshift.metatron.Tokens.NET;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.strct.PipeDiagramUtility;
import static studio.phaseshift.metatron.Tokens.FORMAT;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.PIPE_STR_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.util.MTronException;

/** Configures shared frames and reads their live topology through machine cuts. */
public final class NetworkTopology {
    private static final fURI PREFIX_TABLE = f("~::net/prefix");
    private static final String DIAL = "-<[host=>_].as(ws_client::T).barrier()>>host";
    private static final String BIND = "/m/mach/inst/clique(false)";
    private static final String LIVE_PREFIXES = "/m/mach/inst/topology_peers()";

    private NetworkTopology() {}

    static Rec clique(final Rec bindings, final boolean share) {
        final var endpoints = endpoints(bindings);
        if (share) endpoints.forEach(NetworkTopology::connect);
        final Network network = Machine.current().network();
        bindings.jvm().forEach((prefix, listener) -> network.registerPrefix(prefix.uriValue(), listener.uriValue()));
        if (share) {
            final Call bind = Machine.parse(BIND).asCall();
            for (final fURI endpoint : endpoints) runAt(endpoint.origin(), bindings, bind);
        }
        return bindings;
    }

    static Rec cluster(final Obj prefixes, final fURI name) {
        final var frames = frames(name);
        final fURI stack = frames.getLast();
        final Rec bindings = bindings(prefixes);
        final var endpoints = endpoints(bindings);
        endpoints.forEach(NetworkTopology::connect);
        final Code push = code("push(_).map(1)");
        for (final fURI frame : frames) {
            for (final fURI endpoint : endpoints) {
                final fURI origin = endpoint.origin();
                final Obj present = Machine.read(origin.machine(frame.machine()));
                if (present.isFail())
                    throw MTronException.of("could not read %s%s: %s", origin, frame, present);
                if (present.isNoObj()) runAt(origin, uri(frame), push);
            }
        }
        final Code connect = code(DIAL);
        final Call bind = Machine.parse(BIND).asCall();
        for (final fURI endpoint : endpoints) {
            final fURI origin = endpoint.origin();
            final fURI place = origin.machine(stack.machine());
            final fURI peers = Machine.Helper.part(place, NET).extend("peer");
            runAt(place, bindings, bind);
            for (final fURI other : endpoints) {
                if (!origin.equals(other.origin())
                        && Machine.read(peers.extend(other.pathEncoding())).isNoObj())
                    runAt(place, uri(other), connect);
            }
        }
        return bindings;
    }

    /** Read the receiver's row and ask each directly connected, named service for its row. */
    public static Rec topology(final Network network) {
        final Machine owner = network.machine();
        return null == owner ? rec() : Machine.Helper.evalAt(owner, () -> topologyHere(network, owner));
    }

    private static Rec topologyHere(final Network network, final Machine owner) {
        final fURI stack = null == owner.vid() ? machInstSet.ROOT_MACHINE_VID : owner.vid();
        final Rec names = Network.Helper.markedTable(Component.Prefix.Helper.effectivePrefixes(network));
        final var listeners = Network.Helper.authorities();
        final Obj local = names.elements()
                .filter(row -> row.second().isUri() && Network.Helper.reachesSelf(row.second().uriValue(), listeners))
                .map(Rel::first)
                .findFirst()
                .orElse(uri(stack));
        final Function<fURI, Obj> label = origin -> Network.Helper.reachesSelf(origin, listeners)
                ? local
                : names.elements()
                        .filter(row -> row.second().isUri() && Network.Helper.sameService(origin, row.second().uriValue()))
                        .map(Rel::first)
                        .findFirst()
                        .orElse(uri(origin));
        final Rec links = Network.Helper.livePrefixes(network);
        final Map<Obj, Obj> graph = new LinkedHashMap<>();
        graph.put(local, outgoing(links, local, label));
        if (links.isEmpty()) return new Snapshot(graph);

        final Call livePrefixes = Machine.parse(LIVE_PREFIXES).asCall();
        for (final fURI origin : participants(links).values()) {
            if (Network.Helper.reachesSelf(origin, listeners) || !Network.Helper.reachable(owner, origin)) continue;
            final Obj row = evaluateAt(origin.machine(stack.machine()), jnt(1), livePrefixes);
            if (row.isRec()) {
                final Obj source = label.apply(origin);
                graph.put(source, outgoing(row.asRec(), source, label));
            }
        }
        return new Snapshot(graph);
    }

    /** A local projection of the snapshot. Only adjacency rows participate in record algebra. */
    private static final class Snapshot extends MRec {
        private Snapshot(final Map<Obj, Obj> graph) {
            super(graph, null, null);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <O extends Obj> O at(final Obj key) {
            if (!uri(FORMAT).equals(key)) return super.at(key);
            // outgoing() uses an empty list for a machine with no live peers.
            return (O) str(PipeDiagramUtility.draw(this, row -> row.isLst() && row.asLst().isEmpty()
                    ? Stream.empty() : row.stream()), PIPE_STR_TID, null);
        }
    }

    private static Obj outgoing(final Rec links, final Obj source, final Function<fURI, Obj> label) {
        return objs(links.values().map(value -> value.uriValue().origin()).map(label)
                        .filter(destination -> !source.equals(destination)).distinct())
                .orElse(lst());
    }

    static Rec topology(final Obj prefixes, final fURI name) {
        final fURI stack = closedStack(name);
        final Map<Obj, fURI> participants = participants(bindings(prefixes));

        final Network coordinator = Machine.current().network();
        final Call livePrefixes = Machine.parse(LIVE_PREFIXES).asCall();
        final Map<Obj, Obj> graph = new LinkedHashMap<>();
        participants.forEach((source, origin) -> {
            final fURI target = origin.machine(stack.machine());
            if (!Network.Helper.reachesSelf(origin) && !Network.Helper.online(coordinator.peerOf(origin)))
                throw MTronException.of("could not read topology of %s at %s: peer is unavailable", source, target);
            final Obj row = evaluateAt(target, jnt(1), livePrefixes);
            if (!row.isRec())
                throw MTronException.of("could not read topology of %s at %s: %s", source, target, row);
            final List<fURI> neighbors = row.asRec().values().map(Obj::uriValue).toList();
            final Obj destinations = objs(participants.entrySet().stream()
                    .filter(entry -> !Network.Helper.sameService(origin, entry.getValue())
                            && neighbors.stream().anyMatch(peer -> Network.Helper.sameService(peer, entry.getValue())))
                    .map(Map.Entry::getKey));
            graph.put(source, destinations.orElse(lst()));
        });
        return rec(graph);
    }

    private static Map<Obj, fURI> participants(final Rec bindings) {
        final Map<Obj, fURI> participants = new LinkedHashMap<>();
        bindings.jvm().forEach((prefix, listener) -> {
            final fURI origin = listener.uriValue().origin();
            if (!origin.hasScheme() || !origin.hasHost())
                throw MTronException.of("topology prefix %s needs a listener origin, got %s", prefix, listener);
            if (participants.values().stream().noneMatch(existing -> Network.Helper.sameService(existing, origin)))
                participants.put(prefix, origin);
        });
        return participants;
    }

    private static Rec bindings(final Obj prefixes) {
        final Map<Obj, Obj> known = Machine.read(PREFIX_TABLE).asRec().jvm();
        final Map<Obj, Obj> selected = new LinkedHashMap<>();
        prefixes.stream().forEach(prefix -> {
            final Obj listener = known.get(prefix);
            if (null == listener) throw MTronException.of("network prefix has no listener: %s", prefix);
            selected.put(prefix, listener);
        });
        return rec(selected);
    }

    private static fURI closedStack(final fURI name) {
        final fURI stack = Machine.Helper.machineAddress(Machine.current(), name);
        final List<String> labels = stack.machine();
        if (!stack.equals(name) || stack.hasScheme() || stack.hasHost() || stack.hasQ() || stack.hasPattern()
                || stack.hasBranches() || stack.hasTemplates() || labels.isEmpty()
                || !labels.getFirst().isEmpty() || labels.contains(".")
                || (labels.size() < 3 && !stack.equals(machInstSet.ROOT_MACHINE_VID)))
            throw MTronException.of("expected a closed machine stack such as <::a::b::>, got %s", name);
        return stack;
    }

    private static List<fURI> frames(final fURI name) {
        final fURI stack = closedStack(name);
        if (stack.equals(machInstSet.ROOT_MACHINE_VID))
            throw MTronException.of("cluster needs a child stack such as <::a::b::>, got %s", name);
        final List<fURI> frames = new ArrayList<>();
        for (fURI frame = stack; !frame.equals(machInstSet.ROOT_MACHINE_VID); frame = Machine.Helper.up(frame))
            frames.addFirst(frame);
        return frames;
    }

    private static LinkedHashSet<fURI> endpoints(final Rec bindings) {
        if (Network.Helper.storedTable(bindings).isEmpty())
            throw MTronException.of("network prefixes must be written //name: %s", bindings);
        final var endpoints = new LinkedHashSet<fURI>();
        for (final Obj listener : bindings.jvm().values()) {
            final fURI address = listener.uriValue();
            if (!address.hasHost() || !("ws".equals(address.scheme()) || "wss".equals(address.scheme())))
                throw MTronException.of("network peer needs a WebSocket listener uri: %s", listener);
            endpoints.add(address);
        }
        return endpoints;
    }

    private static void connect(final fURI endpoint) {
        if (!Machine.current().network().peer(endpoint.pathEncoding()).isNoObj()) return;
        final Obj answer = Machine.evaluate(uri(endpoint), code(DIAL));
        requireAnswer(endpoint, answer);
    }

    private static void runAt(final fURI target, final Obj input, final Call program) {
        requireAnswer(target, evaluateAt(target, input, program));
    }

    private static Obj evaluateAt(final fURI target, final Obj input, final Call program) {
        final var cut = instB(CUT_INST_TID, lst(uri(target), program.tryToInst()));
        return Machine.Helper.evalAt(Machine.current(), () -> Machine.evaluate(input, code(List.of(cut))));
    }

    private static void requireAnswer(final fURI target, final Obj answer) {
        if (answer.isNoObj() || answer.isFail())
            throw MTronException.of("network setup failed at %s: %s", target, answer);
    }
}
