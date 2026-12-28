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

package studio.phaseshift.metatron.isa.m.math.cat;

import studio.phaseshift.metatron.isa.m.mach.type.network.Signatures;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;

import java.util.*;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.math.cat.catInstSet.PLACE_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Places — the builder of {@link Place}: the read-through projection of the network's two tables into a
 * {@code place::T} vertex. The roster's {@code machine} field is the machine's <em>identity</em> (host → addresses);
 * the peer map is its <em>reach</em> (this machine's connects). {@link #place} reads {@code obj} and {@code origin}
 * from the roster once, then hangs three derived {@code auto} insts ({@code linked_to}/{@code linked_from}/
 * {@code status}) off the rec that re-read the live peer map each dereference — the {@code object::T.morphed_to}
 * pattern. The {@link Place} facade is what the graph hands out; this class only builds it.
 *
 * <p>The alias quotient is {@link Network.Helper#sameService}: a peer connected at {@code 127.0.0.1} matches a place
 * whose roster row says {@code 0.0.0.0}, because both are the loopback service at the one port.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class Places {

    private Places() {
        // static only
    }

    /**
     * The {@code place::T} constructor: lift a machine address (a {@code //host[/path]} uri) into a {@link Place},
     * read its authorities from the roster and the peer map, and hang the three derived auto insts off it.
     * {@code noobj} when the argument is not a {@code //host[/path]} uri or nothing reaches that host.
     */
    public static Obj place(final Obj arg) {
        final Rec raw = arg.isRec() && arg.asRec().has(uri(OBJ)) ? arg.asRec() : rec(uri(OBJ), arg);
        final Obj written = raw.atDirect(OBJ);
        // A PLACE MAY BE NAMED BY AN ALIAS: resolve the machine address through the one access point, so //ginger is the
        // place its origin names. An unbound name is answered unchanged, and then simply reaches no roster row.
        final Machine current = Machine.current();
        final Obj obj = written.isUri() && null != current
                ? uri(Machine.Helper.align(current, written.uriValue()))
                : written;
        final fURI machine = obj.isUri() ? obj.uriValue() : null;
        final Lst authorities = authorities(machine);
        if (0 == authorities.count())
            return noobj();
        final Map<Obj, Obj> jvm = new LinkedHashMap<>(raw.jvm());
        jvm.put(uri(OBJ), uri(machine));
        jvm.put(uri(AUTHORITY), authorities);
        jvm.put(uri(LINKED_TO), auto_(instLambda((ignore, i) -> linkedTo(machine))).tryToInst());
        jvm.put(uri(LINKED_FROM), auto_(instLambda((ignore, i) -> linkedFrom(machine))).tryToInst());
        jvm.put(uri(STATUS), auto_(instLambda((ignore, i) -> status(machine))).tryToInst());
        return new Place(jvm, PLACE_TID, null);
    }

    /**
     * The transports that reach a machine — the union of the two tables: the roster's {@code machine} row (the
     * addresses discovery announced, if any) and the peer map (the authorities this machine actually connected to that
     * host). A machine known only by a connect is still a place: the connect *is* one of its transports. Deduped by
     * {@link fURI#basePath()} and sorted — a transport set has no order. A roster address whose service a connect reaches
     * is that connect, never a second transport, and an aligned alias whose prefix row states a port keeps only that
     * transport ({@link Network.Helper#names}).
     */
    private static Lst authorities(final fURI machine) {
        if (null == machine || !machine.hasHost())
            return lst();
        final String host = machine.host();
        final Network network = Machine.current().network();
        // the peer map (realized): the authorities this machine connected to that host
        final List<fURI> connects = network.peers().values()
                .filter(Obj::isRec)
                .map(Network.Helper::originOf)
                .filter(Objects::nonNull)
                .filter(origin -> host.equals(origin.host()))
                .toList();
        final List<fURI> transports = new ArrayList<>(connects);
        // the roster (known): a discovered row's addresses, but a service a connect reaches is the connect (a spawn files its
        // peer's mtron route beside the origin the peer is connected at, as LocationResolver reads it too)
        network.machines().elements()
                .filter(kv -> kv.first().isUri() && host.equals(kv.first().uriValue().toString()))
                .map(Rel::second)
                .forEach(value -> value.stream().filter(Obj::isUri).map(Obj::uriValue)
                        .filter(transport -> connects.stream().noneMatch(connect -> Network.Helper.sameService(connect, transport)))
                        .forEach(transports::add));
        final List<Obj> uris = transports.stream()
                .map(fURI::basePath)
                // an aligned alias whose row states a port is that one transport, the rule LocationResolver reads too
                .filter(transport -> Network.Helper.names(machine, transport))
                .distinct()
                .sorted(Comparator.comparing(fURI::toString))
                .map(a -> (Obj) uri(a))
                .toList();
        return lst(uris);
    }

    /**
     * This machine's own place — the {@code origin} a located {@code path::T} carries: the transports it answers on
     * (its listeners), never its connects. {@code noobj} when nothing listens (a program on a silent machine is not
     * placeable). The identity is the first origin's host as {@code //host}, the root frame.
     */
    public static Obj self() {
        final List<fURI> authorities = Network.Helper.authorities().stream()
                .sorted(Comparator.comparing(fURI::toString))
                .toList();
        if (authorities.isEmpty())
            return noobj();
        final String host = authorities.getFirst().host();
        if (!authorities.getFirst().hasHost())
            return noobj();
        final Map<Obj, Obj> jvm = new LinkedHashMap<>();
        jvm.put(uri(OBJ), uri("//" + host));
        jvm.put(uri(AUTHORITY), lst(authorities.stream().map(a -> (Obj) uri(a)).toList()));
        return new Place(jvm, PLACE_TID, null);
    }

    /**
     * The places this machine can distribute code to — its connected peers, one place per distinct host. {@code noobj}
     * when nothing is connected (a distribution rule has no reach). The origin is deliberately NOT here: it is where the
     * code starts, not where it can go — and a connect back to it is no reach either ({@link Network.Helper#reachesSelf}).
     */
    public static Obj reachable() {
        final Set<fURI> mine = Network.Helper.authorities();
        final Set<String> hosts = new LinkedHashSet<>();
        // the peer map (realized) alone: the authorities this machine actually connected (a connected peer carries a host).
        // The roster is knowledge, not reach: peers are explicit (Marko, 2026-11-23), so a machine nothing connected is no
        // place code can go
        Machine.current().network().peers().values()
                .filter(Obj::isRec)
                .filter(peer -> peer.asRec().has(uri(HOST)))
                .map(Network.Helper::originOf)
                .filter(Objects::nonNull)
                .filter(origin -> !Network.Helper.reachesSelf(origin, mine))
                .map(fURI::host)
                .filter(Objects::nonNull)
                .forEach(hosts::add);
        final List<Obj> places = hosts.stream()
                .map(host -> place(uri("//" + host)))
                .filter(p -> !p.isNoObj())
                .toList();
        return places.isEmpty() ? noobj() : lst(places);
    }

    /**
     * The declared-liveness test (§4): a place is an admissible candidate when some origin's scheme has a connector
     * that resolves in this machine's ISA. No connect is attempted — it reads the place's origin schemes and the ISA,
     * nothing live.
     */
    public static boolean admissible(final Obj place) {
        final Place p = Place.of(place.asRec());
        return p.authorities().stream().anyMatch(a -> Signatures.resolves(a.scheme()));
    }

    /**
     * The outbound edges — the peers this machine connected to this place. A connected peer carries a {@code host} (where
     * to connect back), which an inbound accept does not, so the {@code host} field is the out/in marker.
     */
    private static Obj linkedTo(final fURI machine) {
        return peersOf(machine, true);
    }

    /**
     * The inbound edges — the peers this machine accepted from this place (no {@code host}, an ephemeral connect-back).
     */
    private static Obj linkedFrom(final fURI machine) {
        return peersOf(machine, false);
    }

    private static Obj peersOf(final fURI machine, final boolean outbound) {
        final Lst authorities = authorities(machine);
        final List<Obj> peers = Machine.current().network().peers().values()
                .filter(Obj::isRec)
                .filter(peer -> outbound == peer.asRec().has(uri(HOST)))
                .filter(peer -> authorities.elements().anyMatch(a ->
                        Network.Helper.sameService(Network.Helper.originOf(peer), a.uriValue())))
                .toList();
        return objs(peers.toArray(Obj[]::new));
    }

    /**
     * The liveness lattice: {@code known} when the roster declares the machine but no connect reaches it, else
     * {@code up}/{@code down} from the connected peer's own {@link Network.Helper#online}.
     */
    private static Obj status(final fURI machine) {
        final Lst authorities = authorities(machine);
        final Obj peer = Machine.current().network().peers().values()
                .filter(Obj::isRec)
                .filter(p -> authorities.elements().anyMatch(a ->
                        Network.Helper.sameService(Network.Helper.originOf(p), a.uriValue())))
                .findFirst().orElse(noobj());
        return peer.isNoObj() ? uri("known") : uri(Network.Helper.online(peer) ? "up" : "down");
    }
}
