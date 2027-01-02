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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.REDIRECT;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE NAME INDEX IS AN OBJ — a PROJECTION of the machine's small uris at {@code *<::instset/redirect>} (Marko,
 * 2027-01-01: "::instset/redirect instead of ::mem/redirect"). The resolver reads the raw tables directly
 * ({@code fURI.big()/small()}), because an {@code Obj}-keyed lookup re-enters {@code MObj}'s constructor and the
 * lookup becomes a recursion; the {@code Obj}-keyed rows are built only when this rec is dereferenced, and a Java field
 * cannot be read from the language, which is why the projection exists at all.
 * <p>
 * What these tests assert is that the two views agree: the address responds, a small uri's row is the big uris it may
 * denote, {@code uri{*}}, led by the one {@code big()} gives, and which one that is the precedence at
 * {@code ::instset/precedence} decides (Marko, 2027-01-01: "the precedence is at the instset URI level, NOT the
 * individual instruction level").
 */
public class RedirectTableTest extends AbstractMetatronTest {

    /**
     * A SMALL URI'S ROW IS ITS BIG URIS, {@code uri{*}} (Marko, 2027-01-01: "should it be key => uri{*}::T"): a small
     * uri of one big uri is that big uri, so {@code >>count} is {@code /m/inst/count}.
     */
    @Test
    void testTheIndexAnswersAtItsAddress() {
        final Obj table = Machine.read(f("::instset/redirect"));
        assertTrue(table.isRec(), "the name index is an obj: " + table);
        // `count` is an inst of the core instruction set, so its small uri is in the table, its one big uri its value
        checkEquality(LOG, uri("/m/inst/count"), table.asRec().at(uri("count")), true);
    }

    @Test
    void testTheIndexBacksBig() {
        // the relation the table exposes IS the one big() consults
        assertEquals(f("/m/inst/count"), f("count").big(), "count's big uri is /m/inst/count");
        assertEquals(f("/m/inst/count"), Machine.read(f("::instset/redirect")).asRec().at(uri("count")).uriValue(),
                "and the exposed row is the same big uri");
    }

    /**
     * THE INVARIANT THE EAGER WIRING BROKE. The index is an obj, and an obj can be saved back to the address it names
     * — which for an instruction set is a row of the machine's own component rec. So the index carries NO vid and is
     * built only when something dereferences it: an instruction set, with its index built, must leave
     * {@code processor} exactly where the machine put it.
     */
    @Test
    void testAnInstSetLeavesItsMachineWhole() {
        final Machine machine = Machine.current();
        final BasicInstSet instset = new BasicInstSet();
        assertFalse(machine.processor().isNoObj(), "an instset's construction keeps the machine's processor: " + machine.processor());
        final Obj table = instset.at(uri(REDIRECT));
        assertTrue(table.isRec(), "the index responds at its address, minted on dereference: " + table);
        assertFalse(machine.processor().isNoObj(), "and dereferencing it does not write back into the machine: " + machine.processor());
    }

    /**
     * THE HOT INDEX IS THE ONE {@code big()} READS, and the exposed rows say the same thing it does — checked over every
     * row rather than a sample. Every row is a small uri's big uris (`stdout` lives in both /sys/io and /m/sys/inst), led
     * by the one it resolves to, so the first is what {@code big()} gives.
     */
    @Test
    void testEveryExposedRowAgreesWithTheIndex() {
        final Obj table = Machine.read(f("::instset/redirect"));
        assertTrue(table.isRec(), "the name index is an obj: " + table);
        int rows = 0;
        for (final Obj key : table.asRec().jvm().keySet().stream().toList()) {
            if (!key.isUri())
                continue;
            final fURI name = key.uriValue();
            final List<fURI> bigs = table.asRec().at(key).stream().map(Obj::uriValue).toList();
            rows++;
            assertFalse(bigs.isEmpty(), "the row for " + name + " holds a big uri");
            assertEquals(bigs.getFirst(), name.big(), "the row for " + name + " leads with what big() gives: " + bigs);
        }
        assertTrue(rows > 100, "the core instruction set is in the table: " + rows + " rows");
    }

    /**
     * THE DELIBERATE WRITE, through the address: {@code <::instset/redirect/count> -> <new/big>} retargets what the small
     * uri means, and {@code -> noobj} unbinds it. The projection follows because the write bumps the table version; the
     * reverse is pruned so the small uri's OLD big uri keeps no stale alias.
     */
    @Test
    void testARewriteThroughTheAddressRetargetsTheName() {
        final fURI name = f("count");
        final fURI big = f("/m/inst/count");
        final fURI moved = f("/m/inst/sum");
        assertEquals(big, name.big(), "count starts at " + big);
        Machine.write(f("::instset/redirect/count"), uri(moved.toString()));
        try {
            assertEquals(moved, name.big(), "the rewrite is what the name means now");
            checkEquality(LOG, uri(moved.toString()), Machine.read(f("::instset/redirect")).asRec().at(uri("count")), true);
            assertEquals(big, big.small(), "the old big uri keeps no stale alias");
        } finally {
            Machine.write(f("::instset/redirect/count"), noobj());
            assertEquals(name, name.big(), "an unbound name denotes nothing, so big() returns the written form");
            // RESTORE THE NAME: this row unbinds `count` on purpose, and every other row in the class reads it
            Machine.write(f("::instset/redirect/count"), uri(big.toString()));
        }
    }

    /**
     * A SMALL URI'S BIG URIS ARE A FACT, THE ONE IT RESOLVES TO THE PRECEDENCE'S (Marko, 2027-01-01: "the sort order is
     * determined else where"). With none, a small uri resolves as it always has (the /m big uri, then the shortest path,
     * then the text); with one, to its big uri under the earliest instruction-set URI listed, a big uri of the core
     * instruction set before any, and as with none where it lists none of them. A row lists the big uris in that order,
     * however they were written; {@code @::instset/precedence.rot(1)} cycles it; a pushed machine's precedence is its
     * own; and noobj withdraws one.
     */
    @Test
    void testAPrecedenceChoosesAmongANamesHomes() {
        final fURI name = f("rt_pair");
        final fURI precedence = f("::instset/precedence");
        final InstSet instset = Machine.current().instset();
        instset.registerRedirect(name, f("/rt/b/pair"));
        instset.registerRedirect(name, f("/rt/a/pair"));
        try {
            assertEquals(f("/rt/a/pair"), name.big(), "with no precedence, big uris of one length resolve by their text");
            assertEquals(List.of(f("/rt/a/pair"), f("/rt/b/pair")), bigs(name), "and the row leads with that big uri");
            Machine.write(precedence, lst(uri("/rt/b")));
            assertEquals(f("/rt/b/pair"), name.big(), "a precedence resolves a small uri to its big uri under the first uri listed");
            assertEquals(List.of(f("/rt/b/pair"), f("/rt/a/pair")), bigs(name), "and the row leads with that big uri");
            Machine.write(f("::instset/redirect/rt_pair"), lst(uri("/rt/a/pair"), uri("/rt/b/pair")));
            assertEquals(List.of(f("/rt/b/pair"), f("/rt/a/pair")), bigs(name), "written big uris are a set the precedence orders");
            Machine.write(precedence, lst(uri("/rt/a"), uri("/rt/b")));
            assertEquals(f("/rt/a/pair"), name.big(), "the precedence's order is the order the big uris are preferred in");
            // Marko, 2027-01-01: "the user can easily cycle through the list of uris that expand to"
            ObjmtronSerializer.parse("@::instset/precedence.rot(1)").apply();
            assertEquals(f("/rt/b/pair"), name.big(), "a rotation through the anchor hands the name to the next uri listed");
            ObjmtronSerializer.parse("@::instset/precedence.rot(1)").apply();
            assertEquals(f("/rt/a/pair"), name.big(), "and cycles it back");
            instset.registerRedirect(name, f("/m/rt/pair"));
            assertEquals(f("/m/rt/pair"), name.big(), "a big uri of the core instruction set comes before any precedence");
            instset.unregisterRedirect(name, f("/m/rt/pair"));
            Machine.write(precedence, lst(uri("/rt/c")));
            assertEquals(f("/rt/a/pair"), name.big(), "a precedence listing none of a small uri's big uris decides nothing");
            Machine.write(precedence, lst(uri("/rt/b")));
            final Machine child = Machine.current().push(f("~::rt_precedence::"));
            try {
                checkEquality(LOG, lst(uri("/rt/b")), Machine.read(f("~::instset/precedence")), true);
                Machine.write(f("~::instset/precedence"), lst(uri("/rt/a")));
                assertEquals(f("/rt/a/pair"), name.big(), "a pushed machine reads its parent's precedence until it writes its own");
            } finally {
                child.pop();
            }
            assertEquals(f("/rt/b/pair"), name.big(), "which never reaches its parent");
            Machine.write(precedence, noobj());
            checkEquality(LOG, lst(), Machine.read(precedence), true);
            assertEquals(f("/rt/a/pair"), name.big(), "noobj withdraws the precedence");
        } finally {
            Machine.write(precedence, noobj());
            Machine.write(f("::instset/redirect/rt_pair"), noobj());
        }
        assertEquals(name, name.big(), "and noobj unbinds the name");
    }

    /**
     * A SMALL URI NO LEVEL HOLDS IS ITS WRITTEN FORM, and a big uri is a path: a relative one names nothing outside the level it
     * is written at, so it is no row.
     */
    @Test
    void testAShortNamesHomeIsAPath() {
        final fURI unknown = f("rt_unknown");
        assertEquals(unknown, unknown.big(), "a name no level holds is its written form");
        Machine.current().instset().registerRedirect(unknown, f("just_a_relative_path"));
        assertEquals(unknown, unknown.big(), "a relative big uri is no row");
        checkEquality(LOG, noobj(), Machine.read(f("::instset/redirect/rt_unknown")), true);
    }

    /**
     * EVERY WRITE TO THE TABLE MOVES ITS VERSION COUNTER at {@code ::instset/redirect_version}, the three a count of
     * small uris misses among them: a small uri re-pointed through the address, a small uri given a second big uri (an import's
     * registration) and a precedence. A reader holding a copy of the table compares the counter, as the portal does with
     * its names.
     */
    @Test
    void testEveryWriteToTheTableMovesItsVersion() {
        final fURI row = f("::instset/redirect/redirect_table_row");
        final fURI precedence = f("::instset/precedence");
        final Obj before = version();
        try {
            Machine.write(row, uri("/redirect/table/a"));
            final Obj bound = version();
            final int names = Machine.read(f("::instset/redirect")).asRec().jvm().size();
            Machine.write(row, uri("/redirect/table/b"));
            final Obj repointed = version();
            Machine.current().instset().registerRedirect(f("redirect_table_row"), f("/redirect/table/c"));
            final Obj rehomed = version();
            assertEquals(names, Machine.read(f("::instset/redirect")).asRec().jvm().size(),
                    "a re-point and a second big uri leave the table as many small uris as it had");
            Machine.write(precedence, lst(uri("/redirect/table")));
            final Obj preferred = version();
            Machine.write(row, noobj());
            // bound, re-pointed, given a second big uri, preferred and unbound: each write moves the counter
            checkEquality(LOG, before, bound, false);
            checkEquality(LOG, bound, repointed, false);
            checkEquality(LOG, repointed, rehomed, false);
            checkEquality(LOG, rehomed, preferred, false);
            checkEquality(LOG, preferred, version(), false);
        } finally {
            Machine.write(precedence, noobj());
            Machine.write(row, noobj());
        }
    }

    /**
     * THE NAMES AT THEIR ADDRESSES (Marko, 2027-01-01: "::instset/redirect>>V and ::instset/redirect/V both work"): a
     * small uri's row reads at its address and in the table, one of several segments included; its big uris are paths, as a
     * precedence's roots are; the converse names a big uri's small uri; the version counter moves with the small uris' writes and
     * takes none; and a pushed machine reads the names it resolves, its own before its parent's, and the precedence it
     * resolves by, its own over its parent's, writing its own at its level, which its parent never sees.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "*::instset/redirect.type()                         % rec::T             [-- the table is a rec --]",
            "*::instset/redirect/count                          % /m/inst/count      [-- a name's row at its address --]",
            "*::instset/redirect>>count                         % /m/inst/count      [-- and read from the table --]",
            "*<::instset/redirect>.<</m/inst/count              % count              [-- the converse names a big uri's small uri --]",
            "[STATE] <::instset/redirect/rt/two> -> /rt/x/two",
            "*::instset/redirect/rt/two                         % /rt/x/two          [-- a name of two segments at its address --]",
            "*::instset/redirect>><rt/two>                      % /rt/x/two          [-- and in the table --]",
            "@::instset/redirect/rt/two.vid()                   % <::instset/redirect/rt/two> [-- read anchored at its row --]",
            "<::instset/redirect/rt/two> -> 5                   % <ERROR>            [-- a small uri's big uri is a path --]",
            "<::instset/redirect/rt/two> -> a/b                 % <ERROR>            [-- an absolute one --]",
            "<::instset/redirect> -> [rt_whole=>/a/b]           % <ERROR>            [-- written at a name's row, never whole --]",
            "[STATE] <::instset/redirect/rt/three> -> [/rt/y/three,/rt/x/three]",
            "*::instset/redirect/rt/three.count()               % 2                  [-- a small uri of two big uris --]",
            "~::instset/redirect_version -> 0                   % <ERROR>            [-- moved by the names' writes, never written --]",
            "~::instset/redirect_version/x -> 1                 % <ERROR>            [-- nor below it --]",
            "[STATE] <::instset/precedence> -> [/rt/p,/rt/q]",
            "*::instset/precedence                              % [/rt/p,/rt/q]      [-- the precedence at its address --]",
            "@::instset/precedence.rot(1)                       % [/rt/q,/rt/p]      [-- rotated through its anchor --]",
            "*::instset/precedence                              % [/rt/q,/rt/p]      [-- which writes it back --]",
            "[STATE] @::instset/precedence.rot(1)",
            "*::instset/precedence                              % [/rt/p,/rt/q]      [-- a second rotation cycles it back --]",
            "<::instset/precedence> -> 5                        % <ERROR>            [-- a precedence is instruction-set URIs --]",
            "<::instset/precedence> -> [a/b]                    % <ERROR>            [-- absolute ones --]",
            "*::instset/precedence                              % [/rt/p,/rt/q]      [-- a refused write leaves it as it was --]",
            "[STATE] push(~::rt-pushed::)",
            "*~::instset/redirect_version.?int::T.count()       % 1                  [-- a pushed machine reads the names it resolves --]",
            "*~::instset/redirect/rt/two                        % /rt/x/two          [-- its parent's among them --]",
            "*~::instset/precedence                             % [/rt/p,/rt/q]      [-- and its parent's precedence --]",
            "[STATE] <~::instset/redirect/rt/two> -> /rt/y/two",
            "[STATE] <~::instset/precedence> -> [/rt/q]",
            "*~::instset/redirect/rt/two.count()                % 2                  [-- its own write, then its parent's big uri --]",
            "*~::instset/redirect/rt/two.take(1)                % /rt/y/two          [-- its own first, as it resolves --]",
            "*~::instset/redirect>><rt/two>.count()             % 2                  [-- and the same in the table --]",
            "*~::instset/precedence                             % [/rt/q]            [-- and so does its own precedence --]",
            "[STATE] <~::instset/redirect/rt/two> -> noobj",
            "[STATE] <~::instset/precedence> -> noobj",
            "*~::instset/redirect/rt/two                        % /rt/x/two          [-- withdrawing its own gives its parent's back --]",
            "*~::instset/precedence                             % [/rt/p,/rt/q]      [-- its precedence too --]",
            "[STATE] pop()",
            "*::instset/redirect/rt/two                         % /rt/x/two          [-- its writes never reached its parent --]",
            "*::instset/precedence                              % [/rt/p,/rt/q]      [-- nor its precedence --]",
            "[STATE] <::instset/precedence> -> noobj",
            "[STATE] <::instset/redirect/rt/two> -> noobj",
            "[STATE] <::instset/redirect/rt/three> -> noobj",
            "*::instset/redirect/rt/two.count()                 % 0                  [-- noobj unbinds the name --]"
    })
    void testTheNamesAreReadAndWrittenAtTheirAddresses() {
    }

    private static Obj version() {
        return Machine.read(f("::instset/redirect_version"));
    }

    /** a small uri's row at its address, its big uris in the order it lists them */
    private static List<fURI> bigs(final fURI name) {
        return Machine.read(f("::instset/redirect/" + name)).stream().map(Obj::uriValue).toList();
    }
}
