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

package studio.phaseshift.metatron.isa.m.space;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A ROUTE THAT IS A CALL PLACES ITS KEYS (Marko, 2026-11-28): {@code route=>[/r/g=>hash(<//me/r/g>)]} stores each key
 * below /r/g at the place the call answers for it, the same route mounted at every place. This machine listens, and is
 * named //me; //notme is a closed port, which no peer serves. Rendezvous hashing over {@code <//{me,notme}>} places
 * lop, kuppitz, stephen, marko, josh and ripple at //me, and peter and vadas at //notme, each by its name (the hash
 * rows assert it).
 */
public class RoutedSpaceTest extends AbstractMetatronTest {

    private Listener self;

    @BeforeEach
    void mount() {
        InstSet.importInstSet(WEB_ISA_TID);
        final int port = generatePort();
        this.self = wsServer.of(rec(mutableMap(
                uri(ORIGIN), uri("ws://0.0.0.0:" + port),
                uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString())))));
        CommonUtil.sleepThread(500);
        Machine.current().network().registerPrefix(f("me"), f("ws://localhost:" + port));
        Machine.current().network().registerPrefix(f("notme"), f("ws://localhost:" + generatePort()));
        Machine.evaluate("memspace::[pattern=>/r/#,route=>[/r/f=></r/x>,/r/g=>hash(<//me/r/g>),/r/h=>hash(<//{me,notme}/r/h>),/r/w/+=>hash(<//me/r/w/+>),/r/n=>hash(<//me/r/m>),/r/a=><//{me,notme}/r/a>,/r/b=><//me/r/b>,/r/z=>hash(<//me>),/r/c=>hash(<//{me,notme}>) * /r/c]]@::mem/space/r");
        Machine.evaluate("memspace::[pattern=>g:#,route=>[g:+=>hash(<//me>)]]@::mem/space/g");
    }

    @AfterEach
    void unmount() {
        Machine.current().memory().removeSpace(f("::mem/space/r"));
        Machine.current().memory().removeSpace(f("::mem/space/g"));
        Machine.current().network().unregisterPrefix(f("me"));
        Machine.current().network().unregisterPrefix(f("notme"));
        this.self.close();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "7.to(/r/g/vertex).map(*</r/g/vertex?hop=0>) % 7",
            "7.to(//me/r/g/vertex).map(*/r/g/vertex) % 7",
            "7.to(/r/g/vertex).map(*<//me/r/g/+>).count() % 1",
            "7.to(/r/b/vertex).map(*//me/r/b/vertex) % 7"
    })
    void testLocalAuthorityAlias(final String code, final String expected) {
        Machine.current().network().registerPrefix(f("me"), f("//local"));
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void testLocalAliasSelectsTheSecondCopy() {
        Machine.current().network().registerPrefix(f("me"), f("ws://localhost:" + generatePort()));
        Machine.current().network().registerPrefix(f("notme"), f("//local"));
        checkCodeParseApply(LOG, "7.to(</r/a/vertex?hop=0>).map(*/r/a/vertex)", "7");
    }

    @Test
    void testBindingsAcrossSeparateMounts() {
        Machine.evaluate("memspace::[pattern=>/catalog/left/#,route=>[/catalog/left/stations/x/temp=>hash(<//me/catalog/right/value>)]]@::mem/space/left");
        Machine.evaluate("memspace::[pattern=>/catalog/right/#]@::mem/space/right");
        try {
            Machine.evaluate("/catalog/left/value -> 3");
            Machine.evaluate("/catalog/right/value -> 7");
            Machine.evaluate("/catalog/left/stations -> [x=>[temp=>4]]");
            checkCodeParseApply(LOG, "*/catalog/left/stations/x/temp", "7");
            checkCodeParseApply(LOG, "*</catalog/left/stations/+:S/temp>", "x=>[S=>temp=>7]");
            checkCodeParseApply(LOG, "*/catalog", "noobj");
            checkCodeParseApply(LOG, "*</catalog/{left/value:L,right/value:R}>", "catalog=>[L=>left=>value=>3,R=>right=>value=>7]");
        } finally {
            Machine.current().memory().removeSpace(f("::mem/space/left"));
            Machine.current().memory().removeSpace(f("::mem/space/right"));
        }
    }

    /**
     * ONE PLACE, THIS MACHINE: a key is written and read at //me, which is this store (a read marked placed, ?hop=0,
     * reads the store itself), a whole rec at the prefix is its entries, a field is placed with its entry, and the part
     * read at the place ({@code *<//me/r/g>}) is the whole read through the route ({@code *</r/g>}). Each row: the expression % its
     * answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</r/g/marko>).map(*/r/g/marko)                               % 5",
            "5.to(</r/g/marko>).map(*</r/g/marko?hop=0>)                       % 5",
            "5.to(</r/g/marko>).map(*//me/r/g/marko)                           % 5",
            "[marko=>1,josh=>2].to(</r/g>).map(*/r/g/josh)                     % 2",
            "[marko=>1,josh=>2].to(</r/g>).map(*/r/g)                          % [marko=>1,josh=>2]",
            "[marko=>1,josh=>2].to(</r/g>).map(*//me/r/g)                      % [marko=>1,josh=>2]",
            "[marko=>[age=>29]].to(</r/g>).map(*/r/g/marko/age)                % 29",
            "29.to(</r/g/marko/age>).map(*</r/g/marko?hop=0>)                  % [age=>29]",
            // a route maps prefix/postfix => new_prefix/postfix (Marko, 2026-12-02): a wildcard of the new prefix takes
            // the segment the key's wildcard matched, and a new prefix may name the set otherwise at its place
            "[marko=>1].to(</r/w/x>).map(*/r/w/x/marko)                        % 1",
            "[marko=>1].to(</r/w/x>).map(*</r/w/x/marko?hop=0>)               % 1",
            "[marko=>1].to(</r/w/x>).map(*</r/w/y/marko?hop=0>)               % noobj",
            "5.to(</r/n/marko>).map(*</r/m/marko?hop=0>)                       % 5",
            "5.to(</r/n/marko>).map(*/r/n/marko)                               % 5",
            "5.to(</r/n/marko>).map(*</r/n/marko?hop=0>)                       % noobj",
    }, delimiter = '%')
    void testARouteToThisMachineStoresHere(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * AN UPDATE IS APPLIED AT ITS PLACE (Machine.Helper#update): the route ships {@code ?update} with the address, the
     * place applies the code to its own slot, and the write answers what the place answered, anchored at the place's
     * address. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</r/g/ua>); </r/g/ua?update> -> |plus(2); */r/g/ua                    % 7",
            "5.to(</r/g/ub>); </r/g/ub?update>.ref(|plus(2)).vid()                      % </r/g/ub>",
            // a route that names another path: the update is received at the place's own address
            "5.to(</r/n/uc>); </r/n/uc?update> -> |plus(2); *</r/m/uc?hop=0>            % 7",
            "5.to(</r/n/ud>); </r/n/ud?update>.ref(|plus(2)).vid()                      % </r/m/ud>",
            "5.to(</r/g/ue>); </r/g/ue?update> -> |count()                              % 1",
            "5.to(</r/b/uf>); </r/b/uf?update> -> |count()                              % 1",
    }, delimiter = '%')
    void testAnUpdateAppliesAtItsPlace(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A MERGE APPENDS AT ITS PLACE (Machine.Helper#merge): a set merged at its prefix is split by its keys, each key
     * merged at the place its address is placed, so two writes of parts of one key both stay there.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>{1}].to(</r/g/?merge>); [a=>{2}].to(</r/g/?merge>); */r/g/a          % {1,2}",
            "5.to(</r/n/mb>); 6.to(</r/n/mb?merge>); *</r/m/mb?hop=0>                 % {5,6}",
            // a replace that names its condition holds at the place, and answers what was received there
            "5.to(</r/g/qa>); 3.to(</r/g/qa?replace=min>); */r/g/qa                    % 3",
            "[a=>5,b=>5].to(</r/g/>); [a=>3,b=>7].to(</r/g/?replace=min>)               % [a=>3]",
    }, delimiter = '%')
    void testAMergeAppendsAtItsPlace(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * TWO PLACES, ONE OF THEM NO PEER: a key placed at //me is received in this store, a key placed at //notme is sent
     * through the access point and refused loudly (never dropped), the whole fans out to both places and is refused with
     * notme, while the part read at //me is this store's own, never fanned out. A whole rec scatters each entry to its
     * place, and an access marked placed is this store's whatever the call answers. Each row: the expression % its
     * answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "</r/h/lop>.hash(<//{me,notme}>)                                   % <//me>",
            "</r/h/peter>.hash(<//{me,notme}>)                                 % <//notme>",
            "5.to(</r/h/lop>).map(*/r/h/lop)                                   % 5",
            "5.to(</r/h/lop>).map(*</r/h/lop?hop=0>)                           % 5",
            "5.to(</r/h/peter>)                                                % <ERROR>",
            "*/r/h/peter                                                       % <ERROR>",
            "5.to(</r/h/lop>).map(*//me/r/h)                                   % [lop=>5]",
            "5.to(</r/h/lop>).map(*/r/h)                                       % <ERROR>",
            // a write at the set's address replaces the whole set, so it clears every place, and notme, unserved, refuses
            // its clearing even when no key is placed there (Marko, 2026-12-02)
            "[lop=>1,kuppitz=>2].to(</r/h>)                                    % <ERROR>",
            "[lop=>1,kuppitz=>2].to(</r/h>).map(*//me/r/h)                     % <ERROR>",
            "[lop=>1,peter=>2].to(</r/h>)                                      % <ERROR>",
            // a rec written at the set's BRANCH is a merge: each place is written its own keys, so notme, given none, is
            // not written and refuses nothing, while a key placed there is still refused
            "[lop=>1,kuppitz=>2].to(</r/h/>).map(*//me/r/h)                    % [lop=>1,kuppitz=>2]",
            "[lop=>1,peter=>2].to(</r/h/>)                                     % <ERROR>",
            "5.to(</r/h/peter?hop=0>).map(*</r/h/peter?hop=0>)                 % 5",
    }, delimiter = '%')
    void testARouteOverAnUnservedPlaceRefusesItsKeys(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A ROUTE RUNS ON THE ACCESS (Marko, 2026-12-17: {@code route.at(incomingURI).apply() => routedUri}): /r/c =>
     * hash(<//{me,notme}>) * /r/c places as /r/h => hash(<//{me,notme}/r/h>) does, a key at the place it answers for the
     * key's entry, and the set, run on its every entry (/r/c/+), at every place. So a write of the set is split by its
     * keys, a key placed at notme refused there while me keeps its own share, and a read of the set reaches every part,
     * notme refusing it. A write at an entry's branch (/r/h/lop/) is placed by the entry's key, with the entry, where its
     * trailing / once named no key. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</r/c/lop>).map(*/r/c/lop)                                   % 5",
            "5.to(</r/c/lop>).map(*</r/c/lop?hop=0>)                           % 5",
            "5.to(</r/c/lop>).map(*//me/r/c)                                   % [lop=>5]",
            "5.to(</r/c/peter>)                                                % <ERROR>",
            "5.to(</r/c/lop>).map(*/r/c)                                       % <ERROR>",
            "[lop=>1,kuppitz=>2].to(</r/c/>).map(*//me/r/c)                    % [lop=>1,kuppitz=>2]",
            "[lop=>1,peter=>2].to(</r/c/>)                                     % <ERROR>",
            "[lop=>1,peter=>2].to(</r/c/>).catch(0).map(*//me/r/c)             % [lop=>1]",
            "[lop=>1,kuppitz=>2].to(</r/c>)                                    % <ERROR>",
            "[age=>29].to(</r/h/lop/>).map(*/r/h/lop/age)                      % 29",
            "[age=>29].to(</r/c/lop/>).map(*//me/r/c/lop)                      % [age=>29]",
    }, delimiter = '%')
    void testARouteRunsOnTheAccess(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * BOTH WRITTEN FORMS OF A HASH ROUTE PLACE ALIKE: hash(<//{me,notme}>) * /r/c answers, for the set, its branch, a pattern
     * below it, a key, a field and a key's branch, the places hash(<//{me,notme}/r/h>) answers, each at its own prefix,
     * and the set's are every place, in the route's order.
     */
    @Test
    void testBothWrittenFormsOfAHashRoutePlaceAlike() {
        final Space space = (Space) Machine.read(f("::mem/space/r"));
        assertEquals(List.of("//me/r/c?hop=0", "//notme/r/c?hop=0"),
                Space.Helper.places(space.routes(), f("/r/c"), true).stream().map(Object::toString).toList());
        for (final String below : List.of("", "/", "/+", "/#", "/+/age", "/lop", "/peter", "/lop/age", "/lop/"))
            assertEquals(Space.Helper.places(space.routes(), f("/r/h" + below), true).stream().map(target -> target.toString().replace("/r/h", "/r/c")).toList(),
                    Space.Helper.places(space.routes(), f("/r/c" + below), true).stream().map(Object::toString).toList(), below);
    }

    /**
     * A KEY PLACES ITS MEMBER BY THE ADDRESS IT WRITES (Marko, 2026-12-17): an int, str or bool key writes its jvm value,
     * so 0=>a written at /r/h/ is placed where a written at /r/h/0 is, and a set of such keys splits by its keys as a set of
     * uri keys does. The ints 0 and 1 hash to //me and 5 to //notme, and true and lop to //me. A set written at the branch
     * is a merge, so a place given no key is not written, and a key placed at notme is refused there while me keeps its
     * own share, never the whole. The store lays each key out at the address it writes, so a read of the place answers
     * the address (the int 0 as the uri 0), and a read through the route by that address answers the value. Each row:
     * the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "</r/h/0>.hash(<//{me,notme}>)                                     % <//me>",
            "</r/h/1>.hash(<//{me,notme}>)                                     % <//me>",
            "</r/h/5>.hash(<//{me,notme}>)                                     % <//notme>",
            "</r/h/true>.hash(<//{me,notme}>)                                  % <//me>",
            "[0=>a,1=>b].to(</r/h/>).map(*//me/r/h)                            % [<0>=>a,<1>=>b]",
            "[0=>a,1=>b].to(</r/h/>).map(*/r/h/1)                              % b",
            "(0=>a).to(</r/h/>).map(*//me/r/h)                                 % [<0>=>a]",
            "(0=>a).to(</r/h/>).map(*/r/h/0)                                   % a",
            "[true=>1].to(</r/h/>).map(*/r/h/true)                             % 1",
            "['lop'=>1].to(</r/h/>).map(*//me/r/h)                             % [lop=>1]",
            "['lop'=>1].to(</r/h/>).map(*/r/h/lop)                             % 1",
            "[0=>a,5=>b].to(</r/h/>)                                           % <ERROR>",
            "[0=>a,5=>b].to(</r/h/>).catch(0).map(*//me/r/h)                   % [<0>=>a]",
    }, delimiter = '%')
    void testASetIsPlacedByTheAddressesItsKeysWrite(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A KEY THAT WRITES NO ONE ADDRESS REFUSES THE WRITE BEFORE ANY PLACE IS WRITTEN (Marko, 2026-12-17): a placed key is
     * an int, str, uri or bool whose written form is a path of plain segments. A real or a rec key, and a written form that is
     * empty, a dot segment, a pattern (a str's or a uri's), a branch, a trailing /, a scheme, a host or a query, fail the
     * set, so //me, where 0 is placed, keeps nothing. Each row: the expression % this place's part after the write.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[0=>a,1.5=>b].to(</r/h/>).catch(0).map(*//me/r/h)                 % noobj",
            "[0=>a,[x=>1]=>b].to(</r/h/>).catch(0).map(*//me/r/h)              % noobj",
            "[0=>a,''=>b].to(</r/h/>).catch(0).map(*//me/r/h)                  % noobj",
            "[0=>a,'.'=>b].to(</r/h/>).catch(0).map(*//me/r/h)                 % noobj",
            "[0=>a,'..'=>b].to(</r/h/>).catch(0).map(*//me/r/h)                % noobj",
            "[0=>a,'+'=>b].to(</r/h/>).catch(0).map(*//me/r/h)                 % noobj",
            "[0=>a,'#'=>b].to(</r/h/>).catch(0).map(*//me/r/h)                 % noobj",
            "[0=>a,<+>=>b].to(</r/h/>).catch(0).map(*//me/r/h)                 % noobj",
            "[0=>a,'{x,y}'=>b].to(</r/h/>).catch(0).map(*//me/r/h)             % noobj",
            "[0=>a,'x/'=>b].to(</r/h/>).catch(0).map(*//me/r/h)                % noobj",
            "[0=>a,'x:y'=>b].to(</r/h/>).catch(0).map(*//me/r/h)               % noobj",
            "[0=>a,'//x'=>b].to(</r/h/>).catch(0).map(*//me/r/h)               % noobj",
            "[0=>a,'x?y=z'=>b].to(</r/h/>).catch(0).map(*//me/r/h)             % noobj",
    }, delimiter = '%')
    void testAKeyThatWritesNoAddressRefusesTheWrite(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A REFUSED KEY IS NAMED, with the set it was written to. A bytes key is refused until bytes have a written form: a
     * ByteBuffer's text names the buffer, not its bytes, so two bytes keys of one length would write one address.
     */
    @Test
    void testARefusedKeyIsNamed() {
        final Space space = (Space) Machine.read(f("::mem/space/r"));
        final MTronException real = assertThrows(MTronException.class,
                () -> Space.Helper.shares(space.routes(), f("/r/h/"), rec(jnt(0), str("a"), real(1.5), str("b"))));
        assertTrue(real.getMessage().contains("1.5") && real.getMessage().contains("/r/h"), real::getMessage);
        final MTronException pattern = assertThrows(MTronException.class,
                () -> Space.Helper.shares(space.routes(), f("/r/h/"), rec(jnt(0), str("a"), uri("+"), str("b"))));
        assertTrue(pattern.getMessage().contains("+") && pattern.getMessage().contains("/r/h"), pattern::getMessage);
        assertThrows(MTronException.class,
                () -> Space.Helper.shares(space.routes(), f("/r/h/"), rec(jnt(0), str("a"), bytes(new byte[]{1, 2}), str("b"))));
    }

    /**
     * A TERM NAMES THE PATH AT ITS PLACE (Marko, 2026-12-03): /r/z => hash(<//me>) names no path at //me, so it would
     * write the set at the place's root, and shipped to a peer the write's address would be the query-only <?hop=0>.
     * Refused where the route maps, for a write and a read alike, and the refusal names the route it means.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</r/z>)                                                      % <ERROR>",
            "[a=>1,b=>2].to(</r/z>)                                            % <ERROR>",
            "5.to(</r/z/a>)                                                    % <ERROR>",
            "*/r/z                                                             % <ERROR>",
            // a route whose term names the path is untouched
            "5.to(</r/b/marko>).map(*/r/b/marko)                               % 5",
    }, delimiter = '%')
    void testARouteToAPlacesRootIsRefused(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    @Test
    void testARouteToAPlacesRootNamesTheRouteItMeans() {
        final Space space = (Space) Machine.read(f("::mem/space/r"));
        final MTronException refused = assertThrows(MTronException.class, () -> Space.Helper.places(space.routes(), f("/r/z"), true));
        assertTrue(refused.getMessage().contains("/r/z => //me/r/z"), refused::getMessage);
    }

    /**
     * A PLACED READ OF A WHOLE IS THIS PLACE'S SHARE (Marko, 2026-12-01): a store may hold keys its route places
     * elsewhere (peter's, at //notme, written here marked placed), and a placed read of a pattern keeps the entries the
     * route places at this machine, lop's, by their keys: an anchored value's own address, or the address of each
     * relation a read postfixed with / answers, its head extended by the relation's key. A clone read keeps this place's
     * share too: the space stamps each answer with its address (Space.Helper.stamp, Marko 2026-12-05) before * detaches
     * it, where it once answered bare values. A keyed placed
     * read is its key's, whatever the call answers, and a whole rec at the prefix is one obj, kept whole. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</r/h/peter?hop=0>).map(6.to(</r/h/lop?hop=0>)).map(@</r/h/+?hop=0>.count())   % 1",
            "5.to(</r/h/peter?hop=0>).map(6.to(</r/h/lop?hop=0>)).map(*</r/h/+/?hop=0>.count())  % 1",
            "5.to(</r/h/peter?hop=0>).map(6.to(</r/h/lop?hop=0>)).map(*</r/h/+?hop=0>.count())   % 1",
            "5.to(</r/h/peter?hop=0>).map(*</r/h/peter?hop=0>)                                    % 5",
            "[lop=>1,peter=>2].to(</r/h?hop=0>).map(*</r/h?hop=0>)                                % [lop=>1,peter=>2]",
    }, delimiter = '%')
    void testAPlacedReadOfAWholeIsThisPlacesShare(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * AN ADDRESS WITH A NAMESPACE PREFIX OF ITS OWN KEEPS IT AT ITS LOCATION (Marko, 2026-12-01, whole; ruling 23,
     * 2026-12-21, as a relative uri): g:+ => hash(<//me>) writes g:V/1 to this machine as the relative uri
     * //me:::g:V/1, which this machine reads as g:V/1, so the key keeps its prefix: written and read through the route,
     * read marked as this location's own (?hop=0), and read by the relative uri, while the retired prefix path is
     * refused, and a rec written at such a prefix is read by its keys. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(<g:V/marko>).map(*g:V/marko)                                 % 5",
            "5.to(<g:V/marko>).map(*<g:V/marko?hop=0>)                         % 5",
            "5.to(<g:V/marko>).map(*<//me:::g:V/marko>)                        % 5",
            "5.to(<g:V/marko>).map(*<//me:::g:V/marko:M>)                      % <g:V>=>[M=>marko=>5]",
            "5.to(<g:V/marko>).map(*<//me//g:V/marko>)                         % <ERROR>",
            "5.to(<g:V/1>).map(*g:V/1)                                         % 5",
            "[a=>1,b=>2].to(<g:E>).map(*g:E/b)                                 % 2",
    }, delimiter = '%')
    void testAnAddressWithASchemeKeepsItAtItsPlace(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A COPY AT EVERY PLACE (Marko, 2026-12-02): a route to places, {@code /r/a=><//{me,notme}/r/a>}, keeps the whole set
     * at each place it names. A write reaches every copy, so notme refuses it loudly; a read is served by one copy, this
     * machine's own, so it never reaches notme, where a read of a call route's whole reaches every part and is refused
     * ({@code *</r/h>} above). A route to one place, {@code /r/b=><//me/r/b>}, keeps its whole set there. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</r/b/marko>).map(*/r/b/marko)                               % 5",
            "[marko=>1,josh=>2].to(</r/b>).map(*/r/b)                          % [marko=>1,josh=>2]",
            "[marko=>1,josh=>2].to(</r/b>).map(*</r/b?hop=0>)                  % [marko=>1,josh=>2]",
            "5.to(</r/a/marko>)                                                % <ERROR>",
            "5.to(</r/a/marko?hop=0>).map(*/r/a/marko)                         % 5",
            "5.to(</r/a/marko?hop=0>).map(*/r/a)                               % [marko=>5]",
            "5.to(</r/a/marko?hop=0>).map(*//me/r/a/marko)                     % 5",
    }, delimiter = '%')
    void testACopyAtEveryPlaceIsWrittenAllAndReadOne(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A ROUTE TO PLACES SUBSTITUTES NO PREFIX, and a planner sees one copy: mapped at the access point, /r/a/x would be
     * //{me,notme}/r/a/x, a sum read as both copies. A write reaches both copies, and a read, as a planner reads a placed
     * set's parts, is served by one, so no plan sums the copies.
     */
    @Test
    void testARouteToPlacesSubstitutesNoPrefix() {
        final Space space = (Space) Machine.read(f("::mem/space/r"));
        assertEquals(f("/r/a/x"), space.redirect(f("/r/a/x"), true));
        assertEquals(2, Space.Helper.places(space.routes(), f("/r/a/x"), true).size());
        assertEquals(1, Space.Helper.places(f("/r/a/x")).size());
    }

    /**
     * AN ADDRESS ROUTE IS STILL A PREFIX SUBSTITUTION: /r/f=>/r/x redirects both ways as before, a call route
     * substitutes no prefix, and memspace stores an address-routed key where it is written.
     */
    @Test
    void testAnAddressRouteStillSubstitutes() {
        final Space space = (Space) Machine.read(f("::mem/space/r"));
        assertEquals(f("/r/x/a"), space.redirect(f("/r/f/a"), true));
        assertEquals(f("/r/f/a"), space.redirect(f("/r/x/a"), false));
        assertEquals(f("/r/g/a"), space.redirect(f("/r/g/a"), true));
        assertEquals(f("/r/h/a"), space.redirect(f("/r/h/a"), false));
        checkCodeParseApply(LOG, "5.to(</r/f/a>).map(*/r/f/a)", "5");
        checkCodeParseApply(LOG, "5.to(</r/f/b>).map(*</r/x/b>)", "noobj");
    }
}
