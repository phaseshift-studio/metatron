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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.math.cat.Places;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import studio.phaseshift.metatron.util.MTronException;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.AUTHORITY;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.EVAL_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

/**
 * A NETWORK NAME IS DENOTATION, NOT REACH: {@code //self/a} denotes {@code loop://self/a} because a name was BOUND to
 * that origin, and the binding lives at the root so no frame can change what the written form means.
 * <p>
 * A NAME IS WRITTEN {@code //name} AND STORED {@code name}: the access point reads and writes the written form a peer is called by,
 * and the table keeps the label resolution asks for. What is read is therefore what may be written back, and a row
 * written any other way is refused rather than stored under an address no read would ever ask for.
 * <p>
 * Every row runs over the loop client — the identity peer, whose reads evaluate against this machine — so a name is
 * proved to denote exactly what its written-out twin denotes without a socket anywhere.
 */
public class NetworkPrefixTest extends AbstractMetatronTest {

    private static final fURI NAME = f("//self");
    private static final fURI LOOP = f("loop://self");
    /**
     * the reported written form, bound to a ws origin and never connected: alignment is pure, so the whole tail can be proved
     * without a socket anywhere.
     */
    private static final fURI GINGER = f("//ginger");
    private static final fURI GINGER_WS = f("ws://ginger.local:8555");
    /**
     * a second loop origin, bound to a name and never connected: a name is denotation, so a sum of names aligns without a
     * socket anywhere, and a read of this one's term finds no peer
     */
    private static final fURI OTHER = f("//other");
    private static final fURI OTHER_LOOP = f("loop://other");

    @BeforeEach
    void connect() {
        Machine.current().network().registerPrefix(NAME, LOOP);
        Machine.current().network().registerPrefix(GINGER, GINGER_WS);
        Machine.current().network().registerPrefix(OTHER, OTHER_LOOP);
        Network.Helper.connect(Machine.current().network(), LOOP);
    }

    @AfterEach
    void disconnect() {
        Machine.current().network().unregisterPrefix(NAME);
        Machine.current().network().unregisterPrefix(GINGER);
        Machine.current().network().unregisterPrefix(OTHER);
        // a row a test declared is not the next test's: the class proves the access point's dialect, so it must not inherit one
        Machine.write(f("::net/prefix"), noobj());
        Machine.current().network().drop(LOOP);
    }

    /**
     * The keys a rec holds, by text — a {@code //self} key has no path segment, so it cannot be {@code at()}'d; only
     * traversed.
     */
    private static Set<String> keys(final Rec rec) {
        return rec.jvm().keySet().stream()
                .filter(Obj::isUri)
                .map(key -> key.uriValue().toString())
                .collect(Collectors.toSet());
    }

    @Test
    void testTheNameDenotesTheOrigin() {
        assertEquals(Machine.read(f("loop://self/sys/thread/main")), Machine.read(f("//self/sys/thread/main")),
                "//self/a denotes loop://self/a");
    }

    /**
     * THE WHOLE TAIL RIDES: a name resolves the ORIGIN and nothing else, so every segment after the name is the far
     * side's to serve — {@code //ginger/a/b/c} is {@code ws://ginger.local:8555/a/b/c}, never the origin's root.
     * <p>
     * Asserted at {@link Machine.Helper#align} — the ONE access point {@code read}, {@code write} and the nomadic extractor all
     * ask — because alignment is pure: the far machine need not exist to prove what the written form denotes.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//ginger/${_}              % //ginger/${_}",
            "//ginger/a                 % ws://ginger.local:8555/a",
            "//ginger/a/b/c             % ws://ginger.local:8555/a/b/c",
            "//ginger/a/b/c?depth=3     % ws://ginger.local:8555/a/b/c?depth=3",
            // EXPLICIT AND SCHEMED WRITTEN FORMS ARE NOT NAMES: a port names a service, a scheme names its transport
            "//ginger:8555/a            % //ginger:8555/a",
            "loop://ginger/a            % loop://ginger/a",
            "http://ginger/a/b/c        % http://ginger/a/b/c",
            // AN UNBOUND NAME IS ANSWERED AS WRITTEN, and fails closed downstream
            "//nobody/a/b/c             % //nobody/a/b/c",
            // A DOTTED HOST IS A HOSTNAME, never a name a binding may shadow
            "//ginger.local/a           % //ginger.local/a",
            // A SUM OF NAMES ALIGNS TO THE SUM OF WHAT EACH NAMES: a point rides on its name's term, and an unbound
            // name is answered as written inside the sum, as it is alone
            "//{other,self}/a           % <loop://{other,self}/a>",
            "//{{2}other,self}/a        % <loop://{{2}other,self}/a>",
            "//{other,nobody}/a         % <{//nobody/a,loop://other/a}>",
            "//{other}/a                % loop://other/a",
            // A HOST HOLDS NO COEFFICIENT: a numeric brace is names too (a spawn names its peers //0 and //1), never the
            // range the uri algebra alone reads, which aligned it to a hostless read of this machine's /a. Unbound
            // here, each is answered as written inside the sum
            "//{0,1}/a                  % <//{0,1}/a>",
            "//{{2}0,1}/a               % <//{{2}0,1}/a>",
            // //LOCAL IS THE CURRENT AUTHORITY (ruling 22), bound by no table: it aligns to here, as ~ is read, and a
            // machine part is this host's own. With a port or a scheme it is no name, as any other written form is
            "//local                    % ~",
            "//local/a                  % ~/a",
            "//local/a/b?depth=3        % ~/a/b?depth=3",
            "//local::a::               % ::a::",
            "//local::a::/b             % ::a::/b",
            // ... and so is a relative uri, the root's or a machine's (Marko, 2026-12-21: "//1:::fs:asfas"), as a name
            // aligns to its origin with its relative uri kept
            "//local:::x                % :::x",
            "//local::a:::fs:x          % ::a:::fs:x",
            "//ginger:::x               % ws://ginger.local:8555:::x",
            "//ginger::a:::fs:x?k=v     % ws://ginger.local:8555::a:::fs:x?k=v",
            "//local:8555/a             % //local:8555/a",
            "loop://local/a             % loop://local/a",
            // a hop to the current authority is no hop: a route from //local is its next hops
            "//local//self/a            % loop://self/a",
            "//local//ginger/a/b        % ws://ginger.local:8555/a/b",
            "//local//local/a           % ~/a",
    })
    void testTheNameResolvesTheWholeTail(final String written, final String resolved) {
        assertEquals(f(resolved), Machine.Helper.align(Machine.current(), f(written)), written);
    }

    /**
     * a host its branches hand back whole fails once, never loops: a point before a name is a legal host, yet no branch
     * takes it apart, so the alignment cannot progress. A point after a host is the uri's (//ginger{2}), and a brace of
     * names glued to a name is refused as the uri is built (fURITest).
     */
    @Test
    void anUnexpandableHostFailsOnce() {
        final fURI vid = f("//{2}east/data");
        final MTronException error = assertThrows(MTronException.class,
                () -> Machine.current().network().alignPrefix(vid));
        assertEquals("cannot expand network prefix " + vid, error.getMessage());
    }

    /**
     * {@code //+} IS EVERY NAME THIS LEVEL SEES (Marko, 2026-11-26): the sum of what each one denotes. With no name
     * bound it is the empty sum, which denotes nothing.
     */
    @Test
    void testTheWildcardNameIsEveryName() {
        Machine.write(f("::net/prefix"), noobj());
        Machine.current().network().registerPrefix(NAME, LOOP);
        Machine.current().network().registerPrefix(OTHER, OTHER_LOOP);
        assertEquals(f("<loop://{other,self}/a>"), Machine.Helper.align(Machine.current(), f("//+/a")),
                "//+/a is every name's /a");
        // the path's branch flattens first (//+/{a,b} is //+/a + //+/b), and each term is every name's: every name at
        // every path, a sum the product of the names and the paths writes (issue 6 of the fURI probe, Marko 2026-12-10)
        assertEquals(f("<loop://{other,self}/{a,b}>"),
                Machine.Helper.align(Machine.current(), f("//+/{a,b}")), "//+/{a,b} is every name's /a and /b");
        assertEquals(4L, Machine.Helper.align(Machine.current(), f("//+/{a,b}")).branches().count(), "four terms");
        Machine.write(f("::net/prefix"), noobj());
        assertEquals(fURI.Singleton.NOOBJ, Machine.Helper.align(Machine.current(), f("//+/a")), "no name, no term");
    }

    /**
     * A SUM OF NAMES IS READ TERM BY TERM, each term through its own origin: the loop peer answers {@code //self}'s,
     * and {@code //other}, a name no peer is connected at, answers nothing to a read the run computed.
     */
    @Test
    void testASumOfNamesIsReadTermByTerm() {
        assertFalse(Machine.read(f("loop://self/sys/thread/main")).isNoObj(), "the loop peer answers");
        assertEquals(Machine.read(f("loop://self/sys/thread/main")), Machine.read(f("//{self,other}/sys/thread/main")),
                "the sum reads each name's term");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"//{self,other}::net/prefix", "//+::net/prefix"})
    void readsThePrefixTableAtEachNamedPeer(final String address) {
        final Network network = Machine.current().network();
        network.unregisterPrefix(GINGER);
        Network.Helper.connect(network, OTHER_LOOP);
        try {
            final Obj table = Machine.read(f("::net/prefix"));
            final Obj expected = objs(table, table);
            assertEquals(expected, Machine.read(f(address)), address);
            assertEquals(expected, Machine.evaluate("*<" + address + ">"), address);
        } finally {
            network.drop(OTHER_LOOP);
        }
    }

    /**
     * A READ OF A MACHINE NO PEER ANSWERS FAILS, by the address it named (Marko, 2026-11-26: "the user should know
     * that their expression fails"). The refusal was logged and swallowed, and the read answered nothing, as if
     * nothing were there. In a sum, one term no peer answers fails the whole read; a term with no host is this
     * machine's own, read as any local address is.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*//nobody/sys/thread/main                                    % <ERROR>",
            "*//{self,nobody}/sys/thread/main                             % <ERROR>",
            // a name is not a connect: other is bound, and nothing is connected there
            "*//{self,other}/sys/thread/main                              % <ERROR>",
            "*//{self}/sys/thread/main.count()                            % 1",
    })
    void testAReadOfAMachineNoPeerAnswersFails(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A TERM WITH NO HOST IS THIS MACHINE'S OWN, read beside the terms its names reach: {@code //self} is the loop
     * peer, which reads this machine, so the sum holds the one value twice.
     */
    @Test
    void testASumMayHoldThisMachinesOwnTerm() {
        Machine.write(f("/n/x"), jnt(5));
        Network.Helper.connect(Machine.current().network(), OTHER_LOOP);
        try {
            checkCodeParseApply(LOG, "*<{//self/n/x,/n/x}>.sum()", "10");
            checkCodeParseApply(LOG, "*//{other,self}/n/x.sum()", "10");
            checkCodeParseApply(LOG, "*<loop://{other,self}/n/x>.sum()", "10");
        } finally {
            Machine.current().network().drop(OTHER_LOOP);
            Machine.write(f("/n/x"), noobj());
        }
    }

    /**
     * A ROW KEEPS WHAT WAS DECLARED, ITS ROUTE INCLUDED (Marko, 2026-11-27): a value written with the route its connect
     * carries ({@code ws_client::[…]>>host}) is stored as written, so a connect by name keeps it, while a name's tail aligns
     * to the row's origin alone, as a route spliced in front of every tail read {@code //svc/a} under it. Stored as the
     * origin, the deployed peers' connects by name lost their /mtron and reached no endpoint.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // the value written | the row stored | what the name's tail aligns to
            "loop://self/mtron                % loop://self/mtron         % loop://self/sys/thread/main",
            "loop://other:1/mtron             % loop://other:1/mtron      % loop://other:1/sys/thread/main",
            "loop://other/a/b?c=1             % loop://other/a/b?c=1      % loop://other/sys/thread/main",
    })
    void testTheAccessPointKeepsTheRowAsDeclared(final String written, final String stored, final String aligned) {
        Machine.write(f("::net/prefix"), rec(uri("//svc"), uri(written)));
        assertEquals(f(stored), Machine.read(f("::net/prefix/svc")).uriValue(), "the row is what was declared");
        assertEquals(f(aligned), Machine.Helper.align(Machine.current(), f("//svc/sys/thread/main")), "the tail rides on the origin");
    }

    /**
     * A NAME DIALS ITS ROW AS DECLARED (Marko, 2026-11-27): connect(//svc) connects the row's route, where an address the
     * name aligns takes the origin alone, so a connect by name reaches the endpoint its row was declared with.
     */
    @ParameterizedTest
    @CsvSource({"//svc", "//alias"})
    void testANameConnectsItsRowAsDeclared(final String name) {
        Machine.write(f("::net/prefix"), rec(uri("//alias"), uri("//svc"), uri("//svc"), uri("loop://self/mtron")));
        final Obj client = Network.Helper.connect(f(name), null);
        assertTrue(client.isRec(), () -> "the connect answers a client: " + client);
        assertEquals(f("loop://self/mtron"), client.asRec().atDirect(uri(HOST)).uriValue(), "the connect keeps the declared route");
        assertEquals(f("loop://self/sys/thread/main"), Machine.Helper.align(Machine.current(), f("//svc/sys/thread/main")),
                "while an address aligns to the origin");
    }

    /**
     * THE REPORTED ZERO (Marko, 2026-11-26): with a row written as its connect's address, {@code <//name/p>.*_.count()}
     * answered 0 where {@code *<//name/p>.count()} answered 101. A read the run computes aligns the name, and the route
     * the row kept put every tail under it, while a read bound at compile time hands the peer the written form as written.
     */
    @Test
    void testARowWrittenWithItsRouteReadsWhereItsOriginDoes() {
        Machine.write(f("::net/prefix"), rec(uri("//svc"), uri("loop://self/mtron")));
        assertFalse(Machine.read(f("loop://self/sys/thread/main")).isNoObj(), "the origin answers");
        assertEquals(Machine.read(f("loop://self/sys/thread/main")), Machine.read(f("//svc/sys/thread/main")),
                "the name reads where its origin does, not under the route");
    }

    @Test
    void testAnExplicitPortBeatsTheName() {
        // EXPLICIT ALWAYS BEATS NAMED: a port means the address names a service already, so the table must not touch it
        assertTrue(Machine.read(f("//self:8555/sys/thread/main")).isNoObj(), "an explicit port is taken literally");
    }

    @Test
    void testAnUnboundNameFailsClosed() {
        // knowledge is declared, never emergent: nothing may resolve a name just because a peer happens to answer
        assertTrue(Machine.read(f("//nobody/sys/thread/main")).isNoObj(), "an unbound name denotes nothing");
        // ... AND AN UNKNOWN SCHEME IS INERT: a written form no table holds denotes nothing rather than exploding
        assertTrue(Machine.read(f("boo:")).isNoObj(), "an unbound scheme-only written form is noobj");
        assertTrue(Machine.read(f("boo:/x")).isNoObj(), "an unbound scheme-only written form is noobj");
    }

    /**
     * A SCHEME-ONLY WRITTEN FORM IS NOT A PEER, so a move to one must fail BY ADDRESS — never be shipped, and never reach
     * the origin arithmetic with no host to compute from (which is how it crashed before: "Index -1 out of bounds").
     */
    @Test
    void testAMoveToAnUnresolvedWrittenFormFailsCleanly() {
        final Obj moved = Machine.evaluate("move(boo:)");
        assertTrue(moved.isFail(), "an unresolvable move fails: " + moved);
        assertFalse(moved.toString().contains("Index"), "it must fail by address, not by list arithmetic: " + moved);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//1/data/g/42?depth=3 % ws://ginger.local:8555/data/g/42?depth=3",
            "//1::a:::fs:x % ws://ginger.local:8555::a:::fs:x",
            "//1//other/a % ws://ginger.local:8555//other/a"
    })
    void testNetworkPrefixChain(final String input, final String expected) {
        final Network network = Machine.current().network();
        network.registerPrefix(f("//1"), f("//2"));
        network.registerPrefix(f("//2"), GINGER);
        network.registerPrefix(GINGER, f("ws://ginger.local:8555/mtron"));
        assertEquals(f(expected), network.alignPrefix(f(input)));
    }

    @Test
    void testNetworkPrefixChainThroughAccessPoint() {
        Machine.write(f("::net/prefix"), rec(uri("//1"), uri("//2"), uri("//2"), uri("//local")));
        checkCodeParseApply(LOG, "3.move(//1).plus(1)", "4");
        Machine.write(f("//1/tmp/chain"), jnt(17));
        try {
            checkCodeParseApply(LOG, "*//local/tmp/chain", "17");
        } finally {
            Machine.write(f("//local/tmp/chain"), noobj());
        }
    }

    @Test
    void testNetworkPrefixCycleAndMissingTarget() {
        final Network network = Machine.current().network();
        network.registerPrefix(f("//1"), f("//2"));
        assertEquals("network prefix //1 refers to unbound //2",
                assertThrows(MTronException.class, () -> network.alignPrefix(f("//1/a"))).getMessage());
        network.registerPrefix(f("//2"), f("//1"));
        assertEquals("cyclic network prefix: 1 -> 2 -> 1",
                assertThrows(MTronException.class, () -> network.alignPrefix(f("//1/a"))).getMessage());
        network.registerPrefix(f("//2"), f("//local"));
        assertEquals(f("~/a"), network.alignPrefix(f("//1/a")));
    }

    @Test
    void testLocalAliasThroughThePrefixTable() {
        Machine.write(f("::net/prefix"), rec(uri("//1"), uri("//local")));
        final Obj anchored = jnt(7).selfVID(f("//1/tmp/local/alias"));
        try {
            Machine.write(anchored.vid(), anchored);
            checkCodeParseApply(LOG, "*//local/tmp/local/alias", "7");
            checkEquality(LOG, uri(Machine.Helper.locate(Machine.current().vid(), f("~/tmp/local/alias"))),
                    uri(anchored.vid()), true);
            checkCodeParseApply(LOG, "3.move(//1).plus(1)", "4");
        } finally {
            Machine.write(f("~/tmp/local/alias"), noobj());
        }
    }

    /**
     * //LOCAL IS THE CURRENT AUTHORITY (ruling 22, Marko 2026-12-10: "treat it like ~"): written and read here, a vid
     * written from it is located as a ~ vid is, here's or a machine's, a sum holds it beside a name, push takes it as
     * this host, a route that leaves from one of its machines is refused, and no accessor binds it.
     */
    @Test
    void testLocalIsTheCurrentAuthority() {
        try {
            checkCodeParseApply(LOG, "//local/tmp/local/a -> 5", "5");
            checkCodeParseApply(LOG, "*~/tmp/local/a", "5");
            checkCodeParseApply(LOG, "*//local/tmp/local/a", "5");
            final Obj seven = jnt(7).selfVID(f("//local/tmp/local/v"));
            checkEquality(LOG, seven, Machine.write(f("//local/tmp/local/v"), seven), true);
            checkEquality(LOG, uri(Machine.Helper.locate(Machine.current().vid(), f("~/tmp/local/v"))),
                    uri(seven.vid()), true);
            checkCodeParseApply(LOG, "*~/tmp/local/v", "7");
            checkEquality(LOG, objs(uri("~/a"), uri("loop://self/a")),
                    objs(Machine.Helper.align(Machine.current(), f("//{local,self}/a")).branches().map(term -> (Obj) uri(term)).toList()),
                    true);
            Machine.Helper.evalAt(Machine.current(), () -> {
                Machine.evaluate("push(<//local::lq::>)");
                checkEquality(LOG, uri("::lq::"), uri(Machine.current().vid()), true);
                final Obj eight = jnt(8).selfVID(f("//local::lq::/v"));
                Machine.write(f("//local::lq::/v"), eight);
                checkEquality(LOG, uri("::lq::/v"), uri(eight.vid()), true);
                return Machine.evaluate("pop()");
            });
            assertThrows(MTronException.class, () -> Machine.Helper.align(Machine.current(), f("//local::a:://self/a")),
                    "a route leaves //local from here, never from one of its machines");
            assertThrows(MTronException.class, () -> Machine.current().network().registerPrefix(f("//local"), LOOP),
                    "no table holds the current authority");
        } finally {
            Machine.write(f("~/tmp/local/a"), noobj());
            Machine.write(f("~/tmp/local/v"), noobj());
        }
    }

    /**
     * PUSH SPEAKS THE SAME ADDRESS DIALECT AS MOVE, and it has no compile-time extractor to lean on — so the
     * canonicalization has to live in the frame arithmetic itself, or a named peer would be refused as "not a
     * descendant" instead of as what it is: another process.
     */
    @Test
    void testPushSeesTheSameResolvedName() {
        final Obj pushed = Machine.evaluate("push(<//self/a>)");
        assertTrue(pushed.isFail(), "a peer is not a frame: " + pushed);
        assertTrue(pushed.toString().contains("authority"), "it is refused as an authority, not as a bad descendant: " + pushed);
    }

    @Test
    void testTheSlotIsExactAndNeverRewritesAScheme() {
        // A REAL SCHEME IS NOT A NAME FOR A PROTOCOL: a binding called `self` must not touch `loop://self/...`, which
        // already says which transport it means. Only an address in the ADDRESSED slot -- no scheme, no port -- is a
        // name a binding may stand in for.
        Machine.current().network().registerPrefix(NAME, f("ws://gingersnap.local:8555"));
        assertEquals(f("loop://self/sys/thread/main"),
                Machine.Helper.align(Machine.current(), f("loop://self/sys/thread/main")),
                "a scheme-bearing address is taken literally");
        assertEquals(f("//self:8555/sys/thread/main"),
                Machine.Helper.align(Machine.current(), f("//self:8555/sys/thread/main")),
                "an explicit port is taken literally");
    }

    /**
     * THE DECLARATION IS A WRITE. A name is denotation, so it is bound where denotation lives — the network's own rec —
     * and the connect stays a separate act: {@code ws_client::[pattern= ><ws://…>]} connects, this names. The field is
     * also the unbinding access point: writing {@code noobj} at it retracts every name at once, the universal close.
     */
    @Test
    void testTheNameIsDeclaredAndRetractedByAWrite() {
        this.script(
                "[STATE] <::net/prefix/svc> -> <loop://self>",
                "//svc/sys/thread/main % loop://self/sys/thread/main % true",
                "[STATE] <::net/prefix> -> noobj",
                "//svc/sys/thread/main % noobj % true");
    }

    /**
     * THE TABLE IS READ IN THE WRITTEN FORM IT IS WRITTEN IN, and stored in the one resolution asks for. A row is
     * {@code //self => origin} when read through the access point and {@code self => origin} in the component's own rec —
     * that strip IS the lookup: {@code //self/a} asks the table for {@code self}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // the written form a peer is called by | the label the table stores | the origin it denotes
            "//self                     % self                   % loop://self",
            "//ginger                   % ginger                 % ws://ginger.local:8555",
    })
    void testTheAccessPointShowsTheMarkerAndTheTableStoresTheLabel(final String shownKey, final String storedKey,
                                                            final String origin) {
        final Obj shown = Machine.read(f("::net/prefix"));
        assertTrue(shown.isRec(), "the network keeps its names: " + shown);
        assertTrue(keys(shown.asRec()).contains(shownKey), "the access point reads the written form a peer is called by: " + shown);
        assertTrue(keys(Machine.current().network().prefixes()).contains(storedKey),
                "the table stores the label resolution asks for: " + Machine.current().network().prefixes());
        // AN ENTRY IS ADDRESSED BY THE LABEL -- the only form a path can carry
        final Obj entry = Machine.read(f("::net/prefix/" + storedKey));
        assertTrue(entry.isUri(), "the entry is the row: " + entry);
        assertEquals(origin, entry.uriValue().toString(), "the entry is the origin it denotes");
    }

    @Test
    void testTheTableIsAddressableAndRetractable() {
        final Obj table = Machine.read(f("::net/prefix"));
        assertTrue(table.isRec(), "the network keeps its names: " + table);
        final Obj entry = table.asRec().elements()
                .filter(row -> row.first().isUri() && row.first().uriValue().toString().equals("//self"))
                .map(row -> row.second()).findFirst().orElse(noobj());
        assertTrue(entry.isUri(), "the row is the origin: " + entry);
        assertNotNull(entry.uriValue().host(), "the row names a host");
        // THE UNIVERSAL CLOSE, at the same address a peer is hung up at: a retracted name denotes nothing
        Machine.current().network().unregisterPrefix(NAME);
        assertTrue(Machine.read(f("//self/sys/thread/main")).isNoObj(), "a retracted name denotes nothing");
    }

    /**
     * THE ACCESS POINT TAKES THE WRITTEN FORM, NOT THE KEY. A table written with markers is stripped once, on the way in, so the
     * row it creates is one resolution will ask for — and reading the access point back answers exactly what was written.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // the key as written | the label it is stored under
            "//svc                  % svc",
            "//ginger2              % ginger2",
    })
    void testTheWholeDeclarationTableStripsTheMarker(final String written, final String stored) {
        final Obj answer = Machine.write(f("::net/prefix"), rec(uri(written), uri(LOOP.toString())));
        assertFalse(answer.isNoObj(), written + " is a prefix and is accepted: " + answer);
        assertTrue(keys(answer.asRec()).contains(written), "the write answers the written form it was given: " + answer);
        assertTrue(keys(Machine.read(f("::net/prefix")).asRec()).contains(written), "what is written is what is read");
        assertTrue(keys(Machine.current().network().prefixes()).contains(stored), "the row is stored as its label");
        assertFalse(Machine.read(f(written + "/sys/thread/main")).isNoObj(), "the row the access point wrote resolves");
    }

    /**
     * THE REPORTED CONSOLE LINE, END TO END: the expression form binds the row, echoes the written form it was written in,
     * and the name then reads through to the origin the row names.
     */
    @Test
    void testTheConsoleLineBindsAndEchoesTheMarkedWrittenForm() {
        final Obj echo = Machine.evaluate("::net/prefix -> [//svc => <loop://self>]");
        assertTrue(echo.isRec(), "the write answers the table it wrote: " + echo);
        assertTrue(keys(echo.asRec()).contains("//svc"), "the echo keeps the written form: " + echo);
        assertTrue(keys(Machine.current().network().prefixes()).contains("svc"), "the table keeps the label");
        assertFalse(Machine.read(f("//svc/sys/thread/main")).isNoObj(), "and the named tail reads through");
    }

    /**
     * ANYTHING THAT IS NOT A NAME IS REFUSED — not repaired. An unprefixed key, a scheme, an explicit port, a dotted
     * host: storing one would be the silent, unaddressable table this dialect exists to prevent, and the refusal must
     * leave the table it declined to write untouched.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "svc",           // no marker: not a name, however label-structured it looks
            "loop://svc",    // a scheme is a transport, already named
            "//svc:8555",    // an explicit port names a service: explicit always beats named
            "ginger.local",  // a dotted host is a HOSTNAME, which a binding must not shadow
            "//local",       // the current authority, which no table holds (ruling 22)
    })
    void testAKeyThatIsNotANameIsRefused(final String written) {
        final Obj refused = Machine.write(f("::net/prefix"), rec(uri(written), uri(LOOP.toString())));
        assertTrue(refused.isNoObj(), written + " is not a prefix: " + refused);
        assertTrue(Machine.read(f("//svc/sys/thread/main")).isNoObj(), "nothing was stored under it");
        assertEquals(Machine.read(f("loop://self/sys/thread/main")), Machine.read(f("//self/sys/thread/main")),
                "the bindings the write declined to replace are still there");
    }

    /**
     * THE JAVA ACCESSORS SPEAK THE SAME DIALECT AS THE ACCESS POINT: a name is given written {@code //name} or as the label
     * the table stores, and either way ONE row is bound — not a second key beside the first.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // registered by | unbound by: each row crosses the two written forms on purpose
            "//bound        % bound",
            "bound          % //bound",
    })
    void testTheAccessorsTakeEitherWrittenFormAndBindOneRow(final String registered, final String unbound) {
        Machine.current().network().registerPrefix(f(registered), LOOP);
        assertEquals(1, keys(Machine.current().network().prefixes()).stream().filter("bound"::equals).count(),
                "the label and its written form are one row: " + Machine.current().network().prefixes());
        Machine.current().network().unregisterPrefix(f(unbound));
        assertTrue(Machine.read(f("//bound/sys/thread/main")).isNoObj(),
                "unbinding by either written form removes the one row");
    }

    /**
     * THE ROOT MOVE — the whole point of a name. `move(<//boo/>)` ships the tail to the peer's ROOT machine: the
     * aligned path is empty, so the far side localizes the move to its own root (CUT's ROOT_MACHINE_VID branch).
     */
    @Test
    void testARootMoveShipsToThePeersRoot() {
        assertEquals(6, Machine.evaluate("5.move(<//self/>).plus(1)").intValue(),
                "a root move is received at the peer's root machine and the tail runs there");
    }

    /**
     * `//boo:a` IS NOT "NAME: PATH" — the colon is the PORT separator, and `a` is no port, so the written form parses as
     * host `boo` with a path whose first segment is `:a`. A move to it must therefore FAIL BY ADDRESS. It used to crash
     * in the printer ("Index -1 out of bounds") when the resolved code rendered that segment as nothing, which hid the
     * diagnostic entirely; the failure itself is correct and unchanged.
     */
    @Test
    void testAColonAfterTheNameIsAPathSegmentNotAPort() {
        Machine.current().network().registerPrefix(f("boo"), f("ws://booger.local:8555"));
        final fURI colon = f("//boo:a");
        assertEquals("boo", colon.host(), "the name is the host");
        assertFalse(colon.hasPort(), "`a` is no port, so the colon is received in the path");
        final Obj moved = Machine.evaluate("move(//boo:a)");
        assertTrue(moved.isFail(), "a move to a path that is not a machine fails: " + moved);
        assertFalse(moved.toString().contains("Index"), "it must fail by address, not crash the printer: " + moved);
    }

    /**
     * THE MEMBERSHIP ACCESS POINT SPEAKS NAMES TOO: {@code overrideOf} / {@code submit} / {@code reachable} ask
     * {@link Network#peerOf}, which aligns at its boundary — so a caller may address a peer by its bound alias exactly
     * as by its origin, and no consumer has to remember the prefix table.
     */
    @Test
    void testTheAliasAnswersTheMembershipLookup() {
        final Network network = Machine.current().network();
        assertTrue(network.overrideOf(NAME, EVAL_INST_TID).isObjInst(), "an alias is a peer for overrideOf");
        assertTrue(Network.Helper.reachable(Machine.current(), NAME), "an alias is reachable");
        assertEquals(jnt(3), network.submit(NAME, ObjmtronSerializer.parse("1.plus(2)")),
                "submit evaluates on the aliased peer (the loop identity)");
    }

    /**
     * THE SUBSTITUTION CARRIES THE QUALIFIERS, and a second pass is the identity — the two properties that let any
     * boundary align defensively: {@code //ginger/a{2}} means {@code ws://ginger.local:8555/a{2}}, coefficient and
     * query included.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//ginger/a{2}          % ws://ginger.local:8555/a{2}",
            "//ginger/a/b?depth=3   % ws://ginger.local:8555/a/b?depth=3",
            "//local/a{2}           % ~/a{2}",
    })
    void testTheAlignmentCarriesTheQualifiersAndIsIdempotent(final String written, final String resolved) {
        final fURI once = Machine.Helper.align(Machine.current(), f(written));
        assertEquals(f(resolved), once, written);
        assertEquals(once, Machine.Helper.align(Machine.current(), once),
                "align is the identity on an aligned address: " + written);
    }

    /**
     * A BRANCH ROUTES BY ALIAS: the key is a place, and the place is resolved where the branch runs. The shipped tail
     * evaluates on the loop peer's own machine, so no socket is needed to prove the route.
     */
    @Test
    void testABranchRoutesByAlias() {
        final Network network = Machine.current().network();
        final fURI alias = f("//worker");
        final fURI origin = f("loop://worker");
        network.registerPrefix(alias, origin);
        Network.Helper.connect(network, origin);
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG,
                    "1.plus(2).branch(<//worker> => plus(3).plus(6)).sum()", "12");
        } finally {
            network.drop(origin);
            network.unregisterPrefix(alias);
        }
    }

    /**
     * A PLACE MAY BE NAMED BY AN ALIAS: {@code Places.place} resolves the machine address through the one access point, so
     * {@code //self} is the place its origin names.
     */
    @Test
    void testAPlaceMayBeNamedByAlias() {
        final Obj place = Places.place(uri("//self"));
        assertTrue(place.isRec(), "an alias names a place: " + place);
        assertTrue(place.asRec().at(uri(AUTHORITY)).toCleanString().contains("loop://self"),
                "the place answers the origin's authority: " + place);
    }
}
