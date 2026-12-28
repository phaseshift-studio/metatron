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

package studio.phaseshift.metatron.algebra.rewrite;

import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlaceSet;
import studio.phaseshift.metatron.algebra.rewrite.plan.Placement;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Signatures;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rel;

import java.util.*;

import static studio.phaseshift.metatron.Tokens.CLIENT;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.Tokens.LOCAL;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * LocationResolver — <em>the one location resolver</em>: a {@link PlaceSet} and an {@link Env}, answered as the ordered
 * list of places a distribution's shares may be received at, each with the demand it carries. This is §7 of
 * {@code distributed-computing-qparams.md} as code, and it is the boundary the emitter reads instead of
 * {@code Machine.current()} (C4 of {@code distributed-qparams-implementation.md}).
 *
 * <p><b>The seven steps, and where each one lives:</b>
 *
 * <ol>
 *   <li><b>Exclusions first</b> — {@link #resolve}: a designator whose demand is exactly zero ({@code local=>0}, the
 *       {@code rec} written form, or a leading {@code {0}} read back as {@code cInt.ZERO()}) is expanded <em>before</em>
 *       anything else and its places are subtracted from every other designator's answer, so neither an enum nor the
 *       wildcard can resurrect a place an exclusion removed.</li>
 *   <li><b>Expand</b> — {@link #named}: the one place a designator names. {@code local} → this machine's own place
 *       ({@link #self}: {@code Places.self()}'s reading, taken from the snapshot's authorities); {@code peer} → the
 *       connected set ({@link #connected}); {@code #} → every remaining reachable place ({@link #reachable}); an address →
 *       the transports that host answers at ({@link #address}); a written authority → itself ({@link #authority}). A
 *       demand applies <em>per resolved place</em>, so {@code peer{2}} is each peer asking two shares.</li>
 *   <li><b>Specificity, not summation</b> — {@link #resolve}'s three passes and {@link #specificity}: an explicit
 *       address is resolved before an enum, and an enum before the pattern, and each pass <em>claims</em> the places it
 *       answered. So {@code [{2}//ginger:8555,#]} gives ginger exactly 2 and the pattern the rest — never 3. (The
 *       counted written form is the <em>leading</em> one: a trailing coefficient has no projection onto the obj's
 *       {@code c}, measured.) <em>Within</em> a pass, two designators of the same form that name the same place
 *       <em>sum</em> their demands on it, which is the brace-free written form of the same weight:
 *       {@code [//ginger,//ginger,//booger]} is ginger{2}, booger{1}. Specificity decides <em>across</em> forms;
 *       a duplicate of one form is a weight, not a second place.</li>
 *   <li><b>Reach, never knowledge</b> — {@link #reachable}: the wildcard's universe is the connected set ∪ the local
 *       place, never {@link Env#machines() the roster}. The roster is what this machine <em>knows</em>; shipping there
 *       is the accepted-twin failure. Knowledge is reachable only when the author names it, which is exactly what an
 *       explicit {@code //host} address is.</li>
 *   <li><b>No frame paths</b> — {@link #address} selects on {@link fURI#host()} alone, and {@link #origin} strips the
 *       path and the query off a written authority. A place is a host and its authority; {@code //host/a/b} names the
 *       same place as {@code //host}, and the port is not a selector either ({@code //host:9999} resolves through the
 *       host's transports — {@code Places.place}'s own reading). The one exception is an alias whose prefix row states
 *       a port ({@code //0 => ws://localhost:1111}): it names that transport, since peers spawned on one host differ
 *       only by port.</li>
 *   <li><b>Liveness</b> — {@link #connected}: a place is a candidate only when {@link LocationResolver#serves} says so — the client
 *       is <em>online</em> ∧ declares the instructions the route requires (a shipped shard travels to its place's
 *       {@code eval}, so {@code eval}). An offline peer is dropped (a shard shipped down it answers
 *       {@code not connected} and poisons the reduction) and so is a client that cannot {@code eval}. A {@code //host}
 *       row the machine only <em>knows</em> is admitted by {@link Signatures#resolves} instead — the declared half of
 *       the liveness test — because there is no connected client to ask.</li>
 *   <li><b>Clamp</b> — the final loop of {@link #resolve}: zero demands are dropped, and when nothing would ship the
 *       answer is empty and the caller declines (as the emitter always did, by returning the code unchanged). The data
 *       clamp — {@code min(Σ demands, seed.size())} — is the emitter's, which is the only place that holds the
 *       seed.</li>
 * </ol>
 *
 * <p><b>The resolution is a function of the {@link Env}.</b> It reads the snapshot's peer map, roster and authority set
 * and nothing else off the machine; {@link Places} is consulted for its <em>predicates</em> ({@code serves}) and
 * {@link Signatures} for the declared liveness of a scheme, both of which are reads of an obj and the ISA rather than
 * of the network. So the same place set resolves over the same <em>membership and reach</em> twice off one
 * {@code Env} — but a member's liveness is read <em>when it is asked</em> ({@code LocationResolver.serves} reads the client's own
 * status), so a peer that goes offline between the snapshot and the resolution is dropped, exactly as it always was.
 * That is what makes a sweep over synthetic peers — no connect, no forked peer — the same question the emitter asks.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class LocationResolver {

    /**
     * What a shipped route requires of its target: the distributing structure's own {@code inst} — {@code eval}, because
     * the route carries a program the far side must apply ({@link Placement.Structure#inst()}). A caller with a richer
     * requirement (a plan that adds one) passes it to the three-argument {@link #resolve}.
     */
    private static final Set<fURI> SHIPPED_INST = Placement.Structure.TREE.inst();

    private LocationResolver() {
        // static only
    }

    /**
     * ONE LOCATION A SHARE MAY BE RECEIVED AT: the wire {@code authority} a share travels to, and the {@code demand}
     * its designators stated for this location (two of one form sum on it, step 3). A {@code null} authority is
     * {@code local}, the location nothing ships to, because the code already stands there (the home key {@code <~>} the
     * layout reads as a lane at distance zero, {@code DistributedSweep.Lane}).
     *
     * @param authority where the share travels, or {@code null} for {@code local}
     * @param demand    the shares this location is asked for
     */
    public record ResolvedLocation(fURI authority, cInt demand) {

        public ResolvedLocation {
            Objects.requireNonNull(demand, "a resolved location states a demand");
        }

        /**
         * Whether this is the location the code already stands on rather than a location it ships to.
         */
        public boolean isLocal() {
            return null == this.authority;
        }

        /**
         * The location as written for a lane: {@code local}, or the authority.
         */
        public String name() {
            return this.isLocal() ? LOCAL : this.authority.toString();
        }

        @Override
        public String toString() {
            return this.name() + "{" + this.demand + "}";
        }
    }

    /**
     * Resolve {@code places} against {@code env} for a shipped route — the demand being what a distributing structure
     * requires of its target ({@code eval}).
     */
    public static List<ResolvedLocation> resolve(final PlaceSet places, final Env env) {
        return resolve(places, env, SHIPPED_INST);
    }

    /**
     * The seven steps over one snapshot: the ordered places, each with the demand the designator gave it, empty when
     * nothing would ship (the caller's decline). The order is the order the designators were <em>written</em> — so
     * {@code [local,peer]} answers the local place first, the design's S order — with each designator's own places in
     * their source order (the peer map's, the roster's-and-connects' canonical sort, or the local place alone). A
     * duplicate designator of one form joins the place it duplicates, its demand added to that place's (see step 3),
     * so the answer keeps one entry per resolved place — and the emitter, which owns the lane order, is what repeats
     * it into one lane per share.
     *
     * @param places the place set a placement's {@code place} axis holds
     * @param env    the frozen environment ({@code Env.snapshot()} or {@link Env#of})
     * @param inst   what a target must serve to take a share ({@link Placement#inst()})
     */
    public static List<ResolvedLocation> resolve(final PlaceSet places, final Env env, final Set<fURI> inst) {
        if (null == places || places.isEmpty())
            return List.of();
        final Placement requires = requires(inst);
        final List<PlaceSet.Designator> designators = places.designators();
        // STEP 1 — EXCLUSIONS FIRST: a zero demand is expanded before anything else and subtracted from every other
        // designator's answer, so neither an enum nor the wildcard can resurrect the place it removed
        final Set<fURI> excluded = new LinkedHashSet<>();
        for (final PlaceSet.Designator designator : designators)
            if (designator.demand().isZero())
                excluded.addAll(named(designator, env, requires));
        // STEP 3 — SPECIFICITY, NOT SUMMATION: explicit address, then enum, then pattern, and each PASS claims what it
        // answered, so a less specific designator cannot count a place twice. Inside a pass the written order decides,
        // and two designators of the SAME form that name the same place SUM their demands on it (step 3's other half):
        // `[//ginger,//ginger,//booger]` is ginger{2}, booger{1} — the brace-free written form of the weight a leading
        // coefficient states (`[{2}//ginger,//booger]`), which is the same 2:1 bias over three lanes.
        final Set<fURI> claimed = new LinkedHashSet<>();
        final List<List<ResolvedLocation>> resolved = new ArrayList<>(designators.size());
        for (int i = 0; i < designators.size(); i++)
            resolved.add(new ArrayList<>());
        for (int pass = 0; 3 > pass; pass++) {
            // what the MORE SPECIFIC passes claimed: a place a narrower designator named is not this pass's to count
            final Set<fURI> claimedEarlier = new LinkedHashSet<>(claimed);
            // where each authority was received IN THIS PASS, so a duplicate designator accumulates instead of being starved
            final Map<fURI, int[]> received = new LinkedHashMap<>();
            final Set<fURI> answered = new LinkedHashSet<>();
            for (int i = 0; i < designators.size(); i++) {
                final PlaceSet.Designator designator = designators.get(i);
                if (specificity(designator.form()) != pass || designator.demand().isZero())
                    continue;
                final List<fURI> named = named(designator, env, requires);
                for (final fURI authority : named) {
                    if (excluded.contains(authority) || claimedEarlier.contains(authority))
                        continue;
                    final int[] at = received.get(authority);
                    if (null == at) {
                        resolved.get(i).add(new ResolvedLocation(authority, designator.demand()));
                        received.put(authority, new int[]{i, resolved.get(i).size() - 1});
                    } else if (at[0] == i) {
                        // a REPEATED PLACE INSIDE ONE DESIGNATOR is two places, not one: two connects of one service are
                        // two lanes, exactly as they always were
                        resolved.get(i).add(new ResolvedLocation(authority, designator.demand()));
                    } else {
                        // a DUPLICATE DESIGNATOR of the same form: one place, the demands summed on it
                        final List<ResolvedLocation> owner = resolved.get(at[0]);
                        final ResolvedLocation location = owner.get(at[1]);
                        owner.set(at[1], new ResolvedLocation(authority, location.demand().plus(designator.demand())));
                    }
                }
                answered.addAll(named);
            }
            claimed.addAll(answered);
        }
        // STEP 7 — CLAMP: an answer that names no place is the empty answer (the decline). Zero demands never reach
        // here: step 1 expanded them and step 3 skipped their designators, so this is the concatenation in written
        // order and nothing else. The data clamp (min of Σ demands and the seed) belongs to the emitter, which holds
        // the seed.
        final List<ResolvedLocation> answer = new ArrayList<>();
        for (final List<ResolvedLocation> designator : resolved)
            answer.addAll(designator);
        return List.copyOf(answer);
    }

    /**
     * The places one designator names, in its own order — step 1's input and step 3's answer. A designator with no
     * candidate (the connected set with nothing connected, an unknown host, a silent machine's local place) names nothing.
     */
    private static List<fURI> named(final PlaceSet.Designator designator, final Env env, final Placement requires) {
        return switch (designator.form()) {
            case LOCAL -> self(env);
            case PEER -> connected(env, requires);
            case ANY -> reachable(env, requires);
            case ADDRESS -> address(designator.uri(), env, requires);
            case AUTHORITY -> authority(designator.uri());
        };
    }

    /**
     * The specificity class of a designator form: {@code 0} explicit (an address or a written authority), {@code 1}
     * enum ({@code local}, {@code peer}), {@code 2} pattern ({@code #}). The design's "explicit address beats an enum
     * beats a pattern".
     */
    public static int specificity(final PlaceSet.Form form) {
        return switch (form) {
            case ADDRESS, AUTHORITY -> 0;
            case LOCAL, PEER -> 1;
            case ANY -> 2;
        };
    }

    /**
     * {@code local} — this frame's own place, as {@link Places#self()} reads it: the transports the machine answers on,
     * and <b>no place on a silent machine</b> (a program there is not placeable, so there is nothing to be a place
     * <em>of</em>). Read off the snapshot: the empty authority set is exactly {@code Places.self()}'s {@code noobj}
     * test, so the resolution stays a function of the {@code Env}. The place itself is the {@code null} authority —
     * the lane at distance zero, never a wire address.
     */
    private static List<fURI> self(final Env env) {
        return env.authorities().isEmpty() ? List.of() : Collections.singletonList(null);
    }

    /**
     * {@code #} — every remaining <em>reachable</em> place: the connected set ∪ the local place, in that order. The roster
     * is deliberately absent (step 4): reach is what this machine holds, not what it has heard about, and a shard
     * shipped to a known-but-unreachable machine is the accepted-twin failure the connected set exists to prevent.
     *
     * <p><b>This is NOT {@link Places#reachable()}.</b> That reading is the connected <em>hosts</em>, each lifted to a
     * {@code place::T} — the place-class word a placement guard reads — while this one answers "which authorities can a
     * share travel to", the connected set ∪ the local place, one entry per authority. Neither reads the roster: peers are
     * explicit (Marko, 2026-11-23), and a machine nothing connected is knowledge, not reach.
     *
     * <p>The order is the resolver's written order — the connects as the peer map holds them, then the local place — and
     * it is not the <em>lane</em> order: the emitter canonicalises lanes (the home place's shares first) because it must
     * do so for {@code [peer,local]} as well, where the design's S order does not hold either.
     */
    private static List<fURI> reachable(final Env env, final Placement requires) {
        final List<fURI> reachable = new ArrayList<>(connected(env, requires));
        reachable.addAll(self(env));
        return reachable;
    }

    /**
     * {@code peer} — THE DIALED SET, one place per connected peer that can take a share, in the peer map's own order (the
     * order the emitted routes have always had; the emitter canonicalises the lanes it emits, home shares first, which
     * is its rule and not this one's): a peer is a target when it carries a {@code host} (where to connect back from
     * here — an inbound accept carries none, being a client we cannot ship to) and {@link LocationResolver#serves} it (online ∧
     * declaring the route's {@code inst}). The authority is the peer's {@code origin}: the wire address it answers at,
     * never its key, which is a local path.
     * <p>
     * No dedupe: two connects of one service are two lanes, which is what the pre-resolver filter chain answered and what
     * the emitter's stride expects.
     * <p>
     * A MACHINE IS NEVER ITS OWN PEER ({@link Network.Helper#reachesSelf}): a connect that reaches one of this machine's
     * own listen authorities (its wildcard bind connected back, or a loopback alias of it) is the machine itself.
     */
    private static List<fURI> connected(final Env env, final Placement requires) {
        return env.peers().values()
                .filter(peer -> peer.isRec() && peer.asRec().at(uri(HOST)).isUri())
                .filter(peer -> serves(peer, requires))
                .map(Network.Helper::originOf)
                .filter(Objects::nonNull)
                .filter(origin -> !Network.Helper.reachesSelf(origin, env.authorities()))
                .toList();
    }

    /**
     * {@code //host[:port]} — the addressing redirect, read as {@code Places.place} reads it: the union of the two
     * tables for that host, a roster address whose service a connect reaches dropped for the connect, deduped by transport
     * and sorted (the canonical order {@code Places} gives an authority set). The <em>host</em> is the selector: a path in the designator names no frame and the port names no socket
     * ({@code //ginger:9999} resolves through ginger's transports), so a place is an authority, never a frame path.
     * An alias is the exception ({@link Network.Helper#names}): when the prefix table maps it to an authority that
     * states a port ({@code //0 => ws://localhost:1111}), the place is that one transport.
     * <p>
     * The two tables are gated by the half of liveness each one can answer: a connected peer by {@link LocationResolver#serves}
     * (there is a client to ask), a roster row by {@link Signatures#resolves} (there is none — the declared half of the
     * test is all a machine this one only knows can be asked for).
     */
    private static List<fURI> address(final fURI address, final Env env, final Placement requires) {
        // A DESIGNATOR MAY BE AN ALIAS: resolve it through the one access point before reading its host, so //ginger names
        // the place its origin names. An unbound name is answered unchanged, and then matches nothing.
        final fURI aligned = Machine.Helper.align(Machine.current(), address);
        final String host = aligned.host();
        if (!aligned.hasHost())
            return List.of();
        // the peer map (realized): the authorities this machine actually connected to that host, if it serves the route.
        // A DIALED PEER, NOT EVERY PEER — the same `host` marker connected() keeps: an accepted inbound session serves
        // everything a shard needs (LocationResolver.serves says yes), but it has no host to connect back to, so its origin is an
        // ephemeral port nothing answers at.
        // Every such connect claims its service; only the connects that serve the route are places (connected()).
        final List<fURI> connects = env.peers().values()
                .filter(peer -> peer.isRec() && peer.asRec().at(uri(HOST)).isUri())
                .map(Network.Helper::originOf)
                .filter(Objects::nonNull)
                .filter(origin -> host.equals(origin.host()))
                .toList();
        final List<fURI> transports = new ArrayList<>(connected(env, requires).stream()
                .filter(origin -> host.equals(origin.host()))
                .toList());
        // the roster (known): the addresses discovery announced for the host, each admitted only if it can be connected.
        // A SERVICE A DIAL REACHES IS THE DIAL, live or down: a spawn files its peer's mtron route
        // (ws://localhost:1111/mtron) beside the origin the peer is connected at, and the two are one place, never two
        // lanes; a down connect is no place, and the address filed for it must not bring it back
        env.machines().elements()
                .filter(kv -> kv.first().isUri() && host.equals(kv.first().uriValue().toString()))
                .map(Rel::second)
                .forEach(reach -> reach.stream()
                        .filter(Obj::isUri)
                        .map(Obj::uriValue)
                        // a transport with no scheme names no connector at all, so it is no place to ship to
                        .filter(transport -> null != transport.scheme())
                        .filter(transport -> Signatures.resolves(transport.scheme()))
                        .filter(transport -> connects.stream().noneMatch(connect -> Network.Helper.sameService(connect, transport)))
                        // NOR BY NAME: a machine bound to one interface files its own row, so naming its host would
                        // read its own service back as a transport that no connect claims
                        .filter(transport -> !Network.Helper.reachesSelf(transport, env.authorities()))
                        .forEach(transports::add));
        return transports.stream()
                .map(fURI::basePath)
                // an aligned alias whose row states a port is that one transport, the rule Places reads too
                .filter(transport -> Network.Helper.names(aligned, transport))
                .distinct()
                .sorted(Comparator.comparing(fURI::toString))
                .toList();
    }

    /**
     * {@code scheme://host:port} — one authority, as written, so it is the author's own transport that is shipped to
     * and not a redirect through the two tables. Only the liveness declaration is read: a scheme whose connector does not
     * resolve in this machine's ISA ({@link Signatures#resolves}) is no place at all, the same refusal
     * {@code relocate} makes of a move's target. The path and the query are normalised away — an authority names a
     * process boundary, never a place in a tree (step 5).
     */
    private static List<fURI> authority(final fURI authority) {
        if (!Signatures.resolves(authority.scheme()))
            return List.of();
        return List.of(origin(authority));
    }

    /**
     * The authority a written place names: scheme, host and port, with the coefficient, the path and the query gone.
     */
    private static fURI origin(final fURI place) {
        return place.qLess().path(List.of()).basePath();
    }

    /**
     * The requirement a target must satisfy, in the one form {@link LocationResolver#serves} reads it — a placement carrying the
     * {@code inst} set. The decision is not resolved here: this placement is a value handed to a predicate, never
     * emitted.
     */
    private static Placement requires(final Set<fURI> inst) {
        return Placement.peers().inst(null == inst ? new fURI[0] : inst.toArray(fURI[]::new));
    }

    /**
     * The realized half of the liveness test (§4) — {@code Places.admissible} is the declared half: a connected {@code peer}
     * can take {@code placement} when its client SERVES every instruction the placement requires
     * ({@link Placement#inst()}: a distributing structure ships through {@code to(<target>)} a program the target applies,
     * so it must serve {@code to} and {@code eval}) and is ONLINE — the client's own {@code status}
     * ({@link Network.Helper#online}). Serving is the client's mini-instset declaring an override the type system
     * accepts ({@link Network.Helper#overrideIn}). Read off this peer's own client — not the first peer of its service.
     */
    public static boolean serves(final Obj peer, final Placement placement) {
        if (!peer.isRec())
            return false;
        // what the client DECLARES first — a map read — and only then whether it is live: a status may be a round
        // trip (an http client's HEAD), and a client that cannot serve the placement is never worth asking
        final Obj client = peer.asRec().at(uri(CLIENT));
        return placement.inst().stream().allMatch(instTID -> Network.Helper.overrideIn(client, instTID).isObjInst())
                && Network.Helper.online(peer);
    }
}
