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
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

/** Configures shared machine frames using the same cuts as mtron move operations. */
final class NetworkTopology {
    private static final fURI PREFIX_TABLE = f("~::net/prefix");
    private static final String DIAL = "-<[host=>_].as(ws_client::T).barrier()>>host";
    private static final String BIND = "/m/mach/inst/clique(false)";

    private NetworkTopology() {}

    static Rec clique(final Rec bindings, final boolean share) {
        final var endpoints = endpoints(bindings);
        if (share) endpoints.forEach(NetworkTopology::dial);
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
        final Map<Obj, Obj> known = Machine.read(PREFIX_TABLE).asRec().jvm();
        final Map<Obj, Obj> selected = new LinkedHashMap<>();
        prefixes.stream().forEach(prefix -> {
            final Obj listener = known.get(prefix);
            if (null == listener) throw MTronException.of("cluster prefix has no listener: %s", prefix);
            selected.put(prefix, listener);
        });
        final Rec bindings = rec(selected);
        final var endpoints = endpoints(bindings);
        endpoints.forEach(NetworkTopology::dial);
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
        final Code dial = code(DIAL);
        final Call bind = Machine.parse(BIND).asCall();
        for (final fURI endpoint : endpoints) {
            final fURI origin = endpoint.origin();
            final fURI place = origin.machine(stack.machine());
            final fURI peers = Machine.Helper.part(place, NET).extend("peer");
            runAt(place, bindings, bind);
            for (final fURI other : endpoints) {
                if (!origin.equals(other.origin())
                        && Machine.read(peers.extend(other.pathEncoding())).isNoObj())
                    runAt(place, uri(other), dial);
            }
        }
        return bindings;
    }

    private static List<fURI> frames(final fURI name) {
        final fURI stack = Machine.Helper.machineAddress(Machine.current(), name);
        final List<String> labels = stack.machine();
        if (!stack.equals(name) || stack.hasScheme() || stack.hasHost() || stack.hasQ() || stack.hasPattern()
                || stack.hasBranches() || stack.hasTemplates() || labels.size() < 3
                || !labels.getFirst().isEmpty() || labels.contains("."))
            throw MTronException.of("cluster needs a closed machine stack such as <::a::b::>, got %s", name);

        final List<fURI> frames = new ArrayList<>();
        for (fURI frame = stack; !frame.equals(machInstSet.ROOT_MACHINE_VID); frame = Machine.Helper.up(frame))
            frames.addFirst(frame);
        return frames;
    }

    private static LinkedHashSet<fURI> endpoints(final Rec bindings) {
        if (Network.Helper.storedTable(bindings).isEmpty())
            throw MTronException.of("network prefixes must be spelled //name: %s", bindings);
        final var endpoints = new LinkedHashSet<fURI>();
        for (final Obj listener : bindings.jvm().values()) {
            final fURI address = listener.uriValue();
            if (!address.hasHost() || !("ws".equals(address.scheme()) || "wss".equals(address.scheme())))
                throw MTronException.of("network peer needs a WebSocket listener uri: %s", listener);
            endpoints.add(address);
        }
        return endpoints;
    }

    private static void dial(final fURI endpoint) {
        if (!Machine.current().network().peer(endpoint.pathEncoding()).isNoObj()) return;
        final Obj answer = Machine.evaluate(uri(endpoint), code(DIAL));
        requireAnswer(endpoint, answer);
    }

    private static void runAt(final fURI target, final Obj input, final Call program) {
        final var cut = instB(CUT_INST_TID, lst(uri(target), program.tryToInst()));
        final Obj answer = Machine.Helper.evalAt(
                Machine.current(), () -> Machine.evaluate(input, code(List.of(cut))));
        requireAnswer(target, answer);
    }

    private static void requireAnswer(final fURI target, final Obj answer) {
        if (answer.isNoObj() || answer.isFail())
            throw MTronException.of("network setup failed at %s: %s", target, answer);
    }
}
