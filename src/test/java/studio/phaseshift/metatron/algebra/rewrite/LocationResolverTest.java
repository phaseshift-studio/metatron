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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlaceSet;
import studio.phaseshift.metatron.algebra.rewrite.plan.Placement;
import studio.phaseshift.metatron.algebra.rewrite.plan.Span;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.PEER_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.EVAL_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE ONE LOCATION RESOLVER — {@link LocationResolver}'s seven steps (block S2 of
 * {@code distributed-qparams-implementation.md}: <em>"specificity, exclusion, wildcard, reach-not-knowledge,
 * offline/no-eval drops"</em>).
 *
 * <p><b>Hermetic by construction.</b> Every row resolves a {@link PlaceSet} against a synthetic {@link Env} —
 * {@link Env#of} over hand-built peer and roster tables — so there is no connect, no listener and no forked peer: the
 * sweep is a pure function answering in microseconds, which is exactly the boundary C4 exists to open (the emitter is a
 * function of {@code (plan, code, env)}). The one exception is {@link #testThePeerPlaceIsThePreC4TargetList()}, which
 * writes the same four peers into the <em>live</em> map so the resolver's answer can be compared, verbatim, with the
 * filter chain it replaced: that is the "same targets" example, and it connects nothing either.
 *
 * <p><b>The synthetic universe</b> is four connected peers — the one that takes a route, and the three ways a peer fails to
 * be a target — plus a machine this one only <em>knows</em> and the machine's own listen authority:
 *
 * <table>
 *   <caption>the synthetic connects</caption>
 *   <tr><td>ginger</td><td>online, declares {@code eval}</td><td>the one target</td></tr>
 *   <tr><td>booger</td><td>online, declares {@code to} but not {@code eval}</td><td>dropped: it would store the
 *       program, not run it</td></tr>
 *   <tr><td>quiet</td><td>serves {@code eval}, offline</td><td>dropped: a shard down it answers {@code not
 *       connected}</td></tr>
 *   <tr><td>twin</td><td>online, serves {@code eval}, no {@code host}</td><td>never a target: an accepted inbound
 *       twin is a client</td></tr>
 *   <tr><td>nutmeg</td><td>a roster row only in the rich universe; a second good connect in the 0/1/2 rows</td>
 *       <td>known, not reachable — unless the author names it</td></tr>
 *   <tr><td>mantis</td><td>this machine's own listen authority</td><td>the local place</td></tr>
 * </table>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
public class LocationResolverTest extends AbstractMetatronTest {

    /**
     * Online, declares {@code eval}, carries a {@code host} — a target.
     */
    private static final fURI SERVANT = f("loop://ginger:8555");
    /**
     * Online, declares {@code to} but not {@code eval} — no target: the route is {@code eval(<target>)}.
     */
    private static final fURI WRITER = f("loop://booger:8555");
    /**
     * Serves {@code eval} but its link is down — no target.
     */
    private static final fURI SLEEPER = f("loop://quiet:8555");
    /**
     * Serves {@code eval} but carries no {@code host} — an accepted twin, never a target.
     */
    private static final fURI TWIN = f("loop://twin:8555");
    /**
     * A second good peer, used to prove order and the 0/1/2 connect counts.
     */
    private static final fURI SECOND = f("loop://nutmeg:8555");
    /**
     * This machine's own authority — what makes the local place a place.
     */
    private static final fURI MINE = f("loop://mantis:8555");

    /**
     * Two good peers on ONE host, as harvest spawns them: their transports differ only by port.
     */
    private static final fURI PAIR_0 = f("loop://pair:1111");
    private static final fURI PAIR_1 = f("loop://pair:1112");
    /**
     * A third peer on that host, serving {@code eval} with its link down.
     */
    private static final fURI PAIR_DOWN = f("loop://pair:1113");

    /**
     * The pair host's roster row, as a spawn files it: the two connected services at their mtron route, the down peer's
     * service, and one service nothing connected. A connect is the transport of the service it reaches, live or down, so only
     * the unconnected address adds a place, and the down peer's row never brings it back.
     */
    private static final Rec PAIR_ROSTER = rec(uri("pair"), objs(uri("loop://pair:1111/mtron"),
            uri("loop://pair:1112/mtron"), uri("loop://pair:1113/mtron"), uri("loop://pair:1114/mtron")));

    /**
     * A roster row for a machine this one knows and has not connected: nutmeg, at its one transport.
     */
    private static final Rec ROSTER = rec(uri("nutmeg"), objs(uri(SECOND)));

    @BeforeAll
    public static void importAllInstSets() {
        // the wildcard import is what declares the schemes' dialers (ws_client, id_client), which is the declared half
        // of the liveness test a written authority and a roster transport are admitted by
        InstSet.importInstSet(f("#"));
    }

    /**
     * THE DESIGNATOR FORMS, one row each, over the rich universe — the whole of §2's resolution table as data. Each
     * row: the place set as written % its resolution, {@code authority{demand}} per place, {@code local} for the home
     * place, in answer order.
     *
     * <p>What the rows assert, one rule at a time:
     * <ul>
     *   <li><b>expand</b> — {@code local} alone, {@code peer} alone, and their union in the design's S order
     *       ({@code local} first: the master is a place too);</li>
     *   <li><b>reach, never knowledge</b> — {@code #} is the connected set ∪ the local place and <em>not</em> nutmeg,
     *       which this machine merely knows; but {@code //nutmeg} — the author naming it — does resolve, through the
     *       roster, since an explicit address is the one way knowledge becomes a candidate;</li>
     *   <li><b>an accepted twin is no place by address either</b> — {@code //twin} names a machine this one holds an
     *       inbound session with, and that is no place to ship to: the twin has no host to connect back to, so its origin
     *       is an ephemeral port nothing answers at (the same rule {@code peer} keeps, and the reason the address
     *       branch keeps it too);</li>
     *   <li><b>no frame paths, and the port is not a selector</b> — {@code //ginger/frame/path} and
     *       {@code //ginger:9999} both answer ginger's own transport, because a place is a host and its authority
     *       ({@code Places.place} reads the same way);</li>
     *   <li><b>a written authority is normalised to its origin</b> — {@code ws://ginger:8555/mtron} and
     *       {@code ws://ginger:8555/mtron?clientq=builder} answer {@code ws://ginger:8555}, and the counted
     *       {@code {2}ws://ginger:8555/p} answers two of it: the path and the query are the shipped code's business,
     *       never a target's;</li>
     *   <li><b>liveness</b> — an unknown host is no place, and a written authority whose scheme has no connector
     *       ({@code nope://}) is no place either, while a connectable one is itself as written;</li>
     *   <li><b>specificity, not summation</b> — {@code [{2}//ginger:8555,#]} gives ginger exactly two and the pattern
     *       the rest (the local place), never three;</li>
     *   <li><b>exclusions first</b> — a zero demand removes the local place before expansion, so neither {@code peer}
     *       nor {@code #} can resurrect a home lane;</li>
     * </ul>
     *
     * <p><b>The counted written form is the LEADING one</b>, and the sweep writes it that way because that is what the
     * object grammar reads: a trailing coefficient has no projection onto the obj's {@code c} — measured here as
     * {@code //ginger{2} => c = 1} — while {@code {2}//ginger:8555 => c = 2}. The design records the same measurement
     * for a path-only designator; it holds for an addressed one too, so a counted designator is written
     * {@code {n}designator} and a zero demand in the {@code rec} written form ({@code local=>0}), which is the only
     * written form of a zero mtron can carry at all (a zero coefficient collapses to {@code noobj}).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "peer                       % loop://ginger:8555{1}",
            "local                      % local{1}",
            // //local is the current authority (ruling 22), this frame's own place; with a port it names a service, and a
            // scheme makes it an authority as written
            "//local                    % local{1}",
            "//local:8555               % ",
            "loop://local               % loop://local{1}",
            "'[local,peer]'             % local{1}, loop://ginger:8555{1}",
            "'#'                        % loop://ginger:8555{1}, local{1}",
            "[]                         % ",
            "//ginger:8555              % loop://ginger:8555{1}",
            "//ginger:9999              % loop://ginger:8555{1}",
            "//ginger/frame/path        % loop://ginger:8555{1}",
            "//nutmeg                   % loop://nutmeg:8555{1}",
            "//nobody:8555              % ",
            "//twin                     % ",
            "ws://ginger:8555           % ws://ginger:8555{1}",
            "ws://ginger:8555/mtron     % ws://ginger:8555{1}",
            "ws://ginger:8555/mtron?clientq=builder % ws://ginger:8555{1}",
            "'{2}ws://ginger:8555/p'    % ws://ginger:8555{2}",
            "nope://ginger:8555         % ",
            "'[{2}//ginger:8555,#]'    % loop://ginger:8555{2}, local{1}",
            "'[local=>0,peer=>1]'      % loop://ginger:8555{1}",
            "'[local=>0,#=>1]'         % loop://ginger:8555{1}",
            "'[//ginger,//ginger]'     % loop://ginger:8555{2}",
            "'[//ginger,//ginger,#]'   % loop://ginger:8555{2}, local{1}",
    }, delimiter = '%')
    public void testThePlaceSetResolves(final String written, final String expected) {
        assertEquals(null == expected ? "" : expected.trim(), rendered(LocationResolver.resolve(places(written), universe())),
                "resolving " + written);
    }

    /**
     * A MACHINE IS NEVER ITS OWN PEER. This machine listens on the wildcard ({@code ws://0.0.0.0:8555}); a connect back to
     * it, written as the wildcard or as a loopback alias, is the machine itself and no place, while a sibling on this
     * host at another port and another machine are peers as before, through the peer enum and by name alike. Each row:
     * the place set % its resolution.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "peer         % ws://localhost:1111{1}, loop://nutmeg:8555{1}",
            "//localhost  % ws://localhost:1111{1}",
    }, delimiter = '%')
    public void testThisMachineIsNeverItsOwnPeer(final String written, final String expected) {
        assertEquals(expected.trim(), rendered(LocationResolver.resolve(places(written), env(Set.of(f("ws://0.0.0.0:8555")), ROSTER,
                        peer(f("ws://0.0.0.0:8555"), true, true, EVAL_INST_TID),
                        peer(f("ws://localhost:8555"), true, true, EVAL_INST_TID),
                        peer(f("ws://localhost:1111"), true, true, EVAL_INST_TID),
                        peer(SECOND, true, true, EVAL_INST_TID)))),
                "resolving " + written);
    }

    /**
     * NOR IS IT A PLACE BY NAME. A machine bound to one interface files its own row, and a roster can list this machine's
     * service under a loopback name, so naming the host reads this machine's own transport back with no connect to claim
     * it. That transport is home, never a lane, while a sibling on the same host stays a place. Nothing is connected here:
     * this machine listens on the wildcard and on mantis, and each row names a host % its resolution.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//localhost % ws://localhost:1111/mtron{1}",
            "//mantis    % loop://mantis:1111/mtron{1}",
    }, delimiter = '%')
    public void testThisMachineIsNoPlaceByName(final String written, final String expected) {
        final Rec roster = rec(
                uri("localhost"), objs(uri("ws://localhost:8555/mtron"), uri("ws://localhost:1111/mtron")),
                uri("mantis"), objs(uri("loop://mantis:8555/mtron"), uri("loop://mantis:1111/mtron")));
        assertEquals(expected.trim(), rendered(LocationResolver.resolve(places(written),
                env(Set.of(f("ws://0.0.0.0:8555"), MINE), roster))), "resolving " + written);
    }

    /**
     * AN ALIAS NAMES ITS AUTHORITY. harvest spawns its peers on one host and names each in the network's prefix table
     * ({@code //0 => ws://localhost:1111}, {@code //1 => ws://localhost:1112}), so reading only the aligned host would
     * hand {@code //0} every peer on it. A prefix row that states a port names that transport; a written
     * {@code //host:port} is taken literally by the alignment, so it stays the host (the port is not a selector there),
     * an alias whose row states no port names the host, and an alias whose transport is down names nothing. The roster
     * lists the connected services again at their mtron route, as a spawn files them: a connect is its service's transport,
     * so no service is a place twice, and the one address nothing connected is a place when the host is named. Each row:
     * the place set % its resolution, with {@code //p0}, {@code //p1}, {@code //pdown} and {@code //pq} bound in the
     * current machine's prefix table ({@code ~::net/prefix}) for the row.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//p0              % loop://pair:1111{1}",
            "//p1              % loop://pair:1112{1}",
            "'[//p0,//p1]'     % loop://pair:1111{1}, loop://pair:1112{1}",
            "//pdown           % ",
            "//pq              % loop://pair:1111{1}, loop://pair:1112{1}, loop://pair:1114/mtron{1}",
            "//pair            % loop://pair:1111{1}, loop://pair:1112{1}, loop://pair:1114/mtron{1}",
            "//pair:1111       % loop://pair:1111{1}, loop://pair:1112{1}, loop://pair:1114/mtron{1}",
    }, delimiter = '%')
    public void testAnAliasNamesItsAuthority(final String written, final String expected) {
        // //pq's row states no port: it names the host, so every transport on it is the place
        final Map<fURI, fURI> aliases = Map.of(f("//p0"), PAIR_0, f("//p1"), PAIR_1, f("//pdown"), PAIR_DOWN,
                f("//pq"), f("loop://pair"));
        aliases.forEach(Machine.current().network()::registerPrefix);
        try {
            assertEquals(null == expected ? "" : expected.trim(),
                    rendered(LocationResolver.resolve(places(written), env(Set.of(MINE), PAIR_ROSTER,
                            peer(PAIR_0, true, true, EVAL_INST_TID),
                            peer(PAIR_1, true, true, EVAL_INST_TID),
                            peer(PAIR_DOWN, true, false, EVAL_INST_TID)))),
                    "resolving " + written);
        } finally {
            aliases.keySet().forEach(Machine.current().network()::unregisterPrefix);
        }
    }

    /**
     * THE DIALED COUNT AND ORDER — {@code peer} over none, one, and two connected peers. Nothing connected is nothing to ship
     * to (the empty answer, which the emitter reads as the decline); one peer is one lane; two are two lanes
     * <em>in the peer map's order</em>, which is the order the emitted routes have always had. Each row: the connects (in
     * connect order) % the place set % the answer.
     *
     * <p><b>The connect order is deliberately NOT alphabetical</b> — nutmeg before ginger — because a row whose connects were
     * already in {@code toString} order could not tell the map's order from a sort, and the routes the emitter has
     * always emitted followed the map's order.
     *
     * <p><b>{@code [{2}peer]} is resolved over TWO peers on purpose</b>: over one peer a demand of two shares
     * <em>per place</em> and a total of two shares are the same answer, so only two peers can tell them apart. The
     * rows answer {@code {2}} on both places, which is the design's "the coefficient applies per resolved place".
     */
    @ParameterizedTest
    @CsvSource(value = {
            "none             % peer        % ",
            "ginger           % peer        % loop://ginger:8555{1}",
            "nutmeg,ginger    % peer        % loop://nutmeg:8555{1}, loop://ginger:8555{1}",
            "ginger,nutmeg    % '[{2}peer]' % loop://ginger:8555{2}, loop://nutmeg:8555{2}",
    }, delimiter = '%')
    public void testTheConnectedSetIsThePeerPlace(final String connect, final String written, final String expected) {
        assertEquals(null == expected ? "" : expected.trim(),
                rendered(LocationResolver.resolve(places(written), env(Set.of(MINE), ROSTER, connected(connect)))),
                written + " over " + connect);
    }

    /**
     * THE THREE WAYS A DIALED PEER IS NOT A TARGET, and the fourth that is — resolved as {@code peer} and as the
     * wildcard, because the same liveness gate must hold in both: a peer whose client cannot {@code eval} (online is
     * not enough: the route applies a program, it does not post a value), a peer whose link is down (a shard down it
     * answers {@code not connected} and poisons the reduction), and a peer with no {@code host} (the accepted twin: the
     * far end of the socket is a client this machine cannot ship to). Each row: the peer % the place set % the answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "ginger  % peer  % loop://ginger:8555{1}",
            "ginger  % #     % loop://ginger:8555{1}, local{1}",
            "booger  % peer  % ",
            "booger  % #     % local{1}",
            "quiet   % peer  % ",
            "quiet   % #     % local{1}",
            "twin    % peer  % ",
            "twin    % #     % local{1}",
    }, delimiter = '%')
    public void testAPeerThatCannotTakeTheRouteIsDropped(final String peer, final String written, final String expected) {
        final Env env = env(Set.of(MINE), ROSTER, connected(peer));
        assertEquals(null == expected ? "" : expected.trim(), rendered(LocationResolver.resolve(places(written), env)),
                written + " over " + peer);
    }

    /**
     * THE EXCLUSION'S OTHER WRITTEN FORM — a zero demand read as a value, not as text. The design writes it
     * {@code [{0}local,peer]}; mtron's own grammar collapses a zero coefficient to {@code noobj} (measured, see
     * {@link #testALeadingZeroCollapsesToNoObj()}), so a place set read from source writes the zero the {@code rec}
     * way — {@code [local=>0,peer=>1]}. The RULE is the demand, not the written form: a designator read with an explicit
     * {@link cInt#ZERO()} is the same exclusion.
     */
    @Test
    public void testAZeroDemandIsAnExclusionWhateverItsWrittenForm() {
        assertEquals("", rendered(LocationResolver.resolve(PlaceSet.of(f("local"), cInt.ZERO()), universe())),
                "a zero demand is no lane");
        assertEquals("", rendered(LocationResolver.resolve(PlaceSet.of(f("peer"), cInt.ZERO()), universe())),
                "and no peer either");
        assertEquals("loop://ginger:8555{1}",
                rendered(LocationResolver.resolve(places("[local=>0,peer=>1]"), universe())),
                "the weighted written form removes the local place before expansion");
    }

    /**
     * AND THE DESIGN'S OWN ZERO WRITTEN FORM DOES NOT SURVIVE THE PARSER — measured here so the row above is not read as
     * an arbitrary choice: {@code {0}local} is {@code noobj} (a zero coefficient is no object at all), so a place set
     * read from source cannot carry a leading zero, and a list whose member collapsed to {@code noobj} names no
     * designator ({@link PlaceSet} refuses it). The {@code rec} written form is therefore the only textual one, and it
     * states the same zero demand the leading coefficient would.
     */
    @Test
    public void testALeadingZeroCollapsesToNoObj() {
        assertTrue(PlaceSet.of(ObjmtronSerializer.parse("{0}local")).isEmpty(),
                "a zero coefficient is noobj, so the set it names is empty rather than an exclusion");
        assertThrows(MTronException.class, () -> PlaceSet.of(ObjmtronSerializer.parse("[{0}local,peer]")),
                "a list memo that collapsed to noobj names no designator -- the rec written form is the one that reads");
    }


    /**
     * A SILENT MACHINE HAS NO LOCAL PLACE — {@code Places.self()} is {@code noobj} when nothing listens (a program on a
     * silent machine is not placeable), so {@code local} resolves to nothing and {@code #} resolves to the connects alone.
     * The rule lives in the snapshot: the empty authority set <em>is</em> the test.
     */
    @Test
    public void testASilentMachineHasNoLocalPlace() {
        final Env silent = env(Set.of(), ROSTER, connected("ginger"));
        assertEquals("", rendered(LocationResolver.resolve(places("local"), silent)),
                "nothing listens: no local place");
        assertEquals("loop://ginger:8555{1}", rendered(LocationResolver.resolve(places("#"), silent)),
                "the wildcard's universe is the connects when there is no home place");
    }

    /**
     * THE ENV IS THE WHOLE INPUT. The factory freezes the three tables (a peer or an authority added to the caller's
     * tables afterwards does not reach the snapshot), and two envs of the same tables carry the same
     * {@link Env#fingerprint()}, which is the comparison a later "re-plan iff the fingerprint differs" reads. The
     * fingerprint is taken with the snapshot: the tables are copied shallowly, so a member peer rec changed in place
     * afterwards would change a hash taken when asked.
     */
    @Test
    public void testTheFactoryFreezesTheThreeTables() {
        final Rec peers = rec(uri("connect/one"), peer(SERVANT, true, true, EVAL_INST_TID));
        final Set<fURI> authorities = new LinkedHashSet<>(List.of(MINE));
        final Env env = Env.of(peers, ROSTER, authorities);
        peers.at(uri("connect/two"), peer(SECOND, true, true, EVAL_INST_TID), MUTABLE);
        authorities.add(f("loop://elsewhere:8555"));
        assertEquals(1L, env.peers().elements().count(), "the connect set is frozen: " + env.peers());
        assertEquals(Set.of(MINE), env.authorities(), "the authority set is frozen: " + env.authorities());
        assertEquals("loop://ginger:8555{1}", rendered(LocationResolver.resolve(places("peer"), env)),
                "and the resolution reads the frozen tables, not the caller's");
        final Env same = Env.of(rec(uri("connect/one"), peer(SERVANT, true, true, EVAL_INST_TID)), ROSTER, Set.of(MINE));
        peers.atDirect(uri("connect/one")).asRec().at(uri("note"), str("rewired"), MUTABLE);
        assertEquals(env.fingerprint(), same.fingerprint(), "the same tables fingerprint the same, a member changed since included");
        assertNotEquals(env.fingerprint(), Env.of(rec(uri("connect/one"), peers.atDirect(uri("connect/one"))), ROSTER, Set.of(MINE)).fingerprint(),
                "and a snapshot of the changed member fingerprints differently");
    }

    /**
     * THE DECISION IS UNTOUCHED (the chunk's "no production behaviour change" clause, from the model's side):
     * resolution reads a placement's place set and leaves it alone — the same designators, the same obligations — so
     * the emitter's refactor is a refactor. Each row: the recorded distributing structure % the laws its axes demand.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "peer   % commutative,monoidic",
            "peers  % commutative,monoidic",
            "tree   % commutative,monoidic",
    }, delimiter = '%')
    public void testResolutionLeavesTheDecisionAlone(final String structure, final String obligations) {
        final Placement placement = switch (structure) {
            case "peer" -> Placement.peer(SERVANT, Span.at());
            case "peers" -> Placement.peers(Span.at());
            case "tree" -> Placement.tree(1, Span.at());
            default -> throw new IllegalArgumentException(structure);
        };
        final PlaceSet places = placement.place();
        final List<LocationResolver.ResolvedLocation> resolved =
                LocationResolver.resolve(places, universe(), placement.inst());
        assertFalse(resolved.isEmpty(), "a distributing decision resolves over the synthetic connects: " + structure);
        assertEquals(laws(obligations), placement.obligations(), "obligations(" + structure + ")");
        assertEquals(Placement.Structure.valueOf(structure.toUpperCase()).obligations(), placement.obligations(),
                "the axes still reproduce the recorded enum's obligations: " + structure);
    }

    /**
     * THE SAME TARGETS — the "byte-identical" example, read off the <em>live</em> peer map (the same four members the
     * sweep uses, written where a connect would write them; nothing is connected). {@link #legacyTargets} is the pre-C4 filter
     * chain kept verbatim: the resolver's {@code peer} answer must be that list, in that order — the one target, with
     * the no-{@code eval}, offline and no-{@code host} peers dropped, and the empty case when nothing serves.
     */
    @Test
    public void testThePeerPlaceIsThePreC4TargetList() {
        final Network network = Machine.current().network();
        final Placement route = Placement.tree(1, Span.at());
        // the live peer map is process-global, so this test puts its members where a connect puts one -- typed, at its
        // key's path, through the level's own access point -- and takes exactly those back out, leaving what it found
        final Rec planted = rec(
                uri("connect/one"), peer(SERVANT, true, true, EVAL_INST_TID),
                uri("connect/two"), peer(WRITER, true, true, TO_INST_TID),
                uri("connect/three"), peer(SLEEPER, true, false, EVAL_INST_TID),
                uri("connect/four"), peer(TWIN, false, true, EVAL_INST_TID));
        try {
            planted.elements().forEach(kv -> network.write(f(PEER).extend(kv.first().uriValue()), kv.second().selfTID(PEER_TID)));
            final Env env = Env.snapshot();
            assertEquals(legacyTargets(env, route), targets(env, route),
                    "the resolver answers the filter chain it replaced: " + env.peers());
            assertEquals(List.of(SERVANT), targets(env, route), "the one connected peer that serves the route");
            // the empty case: nothing connected, nothing shipped
            planted.keys().forEach(key -> network.write(f(PEER).extend(key.uriValue()), noobj()));
            assertEquals(List.of(), legacyTargets(Env.snapshot(), route), "nothing connected, nothing to ship to");
            assertEquals(List.of(), targets(Env.snapshot(), route), "and the resolver agrees");
        } finally {
            planted.keys().forEach(key -> network.write(f(PEER).extend(key.uriValue()), noobj()));
        }
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// THE SYNTHETIC UNIVERSE
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * The rich universe the designator rows resolve against: the four connected peers in their defined order, nutmeg known
     * only through the roster, and mantis as this machine's own listen authority.
     */
    private static Env universe() {
        return env(Set.of(MINE), ROSTER,
                peer(SERVANT, true, true, EVAL_INST_TID),
                peer(WRITER, true, true, TO_INST_TID),
                peer(SLEEPER, true, false, EVAL_INST_TID),
                peer(TWIN, false, true, EVAL_INST_TID));
    }

    /**
     * An environment from three tables — {@link Env#of}'s factory, which is the whole point of the heredity: the
     * resolver below reads this and nothing off the machine.
     */
    private static Env env(final Set<fURI> authorities, final Rec machines, final Obj... peers) {
        final Map<Obj, Obj> connects = new LinkedHashMap<>();
        for (int i = 0; i < peers.length; i++)
            connects.put(uri("connect/" + i), peers[i]);
        return Env.of(rec(connects), machines, authorities);
    }

    /**
     * The synthetic peers a row names, in the order it names them.
     */
    private static Obj[] connected(final String spec) {
        if (null == spec || spec.isBlank() || "none".equals(spec.trim()))
            return new Obj[0];
        return Arrays.stream(spec.split(","))
                .map(String::trim)
                .map(LocationResolverTest::peer)
                .toArray(Obj[]::new);
    }

    /**
     * One synthetic peer by name — the four failure modes and the two extra places, so a row can say {@code quiet}
     * rather than write out a rec.
     */
    private static Obj peer(final String name) {
        return switch (name) {
            case "ginger" -> peer(SERVANT, true, true, EVAL_INST_TID);
            case "nutmeg" -> peer(SECOND, true, true, EVAL_INST_TID);
            case "booger" -> peer(WRITER, true, true, TO_INST_TID);
            case "quiet" -> peer(SLEEPER, true, false, EVAL_INST_TID);
            case "twin" -> peer(TWIN, false, true, EVAL_INST_TID);
            default -> throw new IllegalArgumentException("no synthetic peer called " + name);
        };
    }

    /**
     * A connected peer as the network writes one: its {@code origin} (the wire address), a {@code host} when it was
     * <em>connected</em> (an inbound accept carries none), and the client it holds — the client's {@code inst} is what it
     * can be talked to with and its {@code status} is whether it is live.
     */
    private static Obj peer(final fURI origin, final boolean connected, final boolean online, final fURI... serves) {
        final Rec overrides = rec();
        for (final fURI instTID : serves)
            overrides.jvm().put(uri(instTID), Network.Helper.override(instTID, (lhs, inst) -> inst.arg(0).apply(lhs)));
        final Map<Obj, Obj> client = new LinkedHashMap<>();
        client.put(uri(HOST), uri(origin));
        client.put(uri(INST), overrides);
        client.put(uri(STATUS), Network.Helper.statusOf(() -> online));
        final Map<Obj, Obj> member = new LinkedHashMap<>();
        member.put(uri(ORIGIN), uri(origin));
        if (connected)
            member.put(uri(HOST), uri(origin));
        member.put(uri(CLIENT), new MRec(client, REC_TID, null));
        return new MRec(member, REC_TID, null);
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// THE ORACLE AND THE READING
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * THE PRE-C4 FILTER CHAIN, verbatim — the oracle {@link LocationResolver} must agree with. It is kept here, not in
     * {@code src/main}, because the resolver replaced it: the test's job is to say the two are the same list.
     */
    private static List<fURI> legacyTargets(final Env env, final Placement route) {
        return env.peers().values()
                .filter(peer -> peer.isRec() && peer.asRec().at(uri(HOST)).isUri())
                .filter(peer -> LocationResolver.serves(peer, route))
                .map(peer -> peer.asRec().<Obj>atDirect(uri(ORIGIN)))
                .filter(Obj::isUri)
                .map(Obj::uriValue)
                .toList();
    }

    /**
     * What the emitter now reads: the resolver's answer restricted to the places a lane can ship to — the local place
     * (no authority) is not a target until C5 emits the lane at distance zero.
     */
    private static List<fURI> targets(final Env env, final Placement route) {
        return LocationResolver.resolve(route.place(), env, route.inst()).stream()
                .filter(location -> !location.isLocal())
                .map(LocationResolver.ResolvedLocation::authority)
                .toList();
    }

    private static PlaceSet places(final String written) {
        return PlaceSet.of(ObjmtronSerializer.parse(written));
    }

    /**
     * A resolution as {@code location{demand}}, one per line of text — the form the CSV's expected column reads.
     */
    private static String rendered(final List<LocationResolver.ResolvedLocation> locations) {
        return locations.stream().map(LocationResolver.ResolvedLocation::toString).collect(Collectors.joining(", "));
    }

    private static Set<Law> laws(final String rendered) {
        if (null == rendered || rendered.isBlank())
            return Set.of();
        return Arrays.stream(rendered.split(","))
                .map(String::trim)
                .map(Law::valueOf)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

}
