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

package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.util.MTronException;

import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.ACTION;
import static studio.phaseshift.metatron.Tokens.GOT;
import static studio.phaseshift.metatron.Tokens.LHS;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MONOID_ACTION_FORM_B;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_PREFIX_STEPS_TID;
import static studio.phaseshift.metatron.isa.m.mTypes.URI_TYPE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import studio.phaseshift.metatron.algebra.AlgebraTester;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class UriTest extends AbstractObjTest {
    @ParameterizedTest
    @CsvSource(value = {
            "{2}<a/b> % rot(1) % {2}<b/a>",
            "<a/b/c> % rot(1) % <c/a/b>",
            "<a/b/c> % reassoc() % <a/b/c>",
            "<a/b> % mult(c) % <a/b/c>",
            "<a/b> % conv() % <b/a>",
            "<a/b> % deriv(a) % <b>",
            "<a/b> % one() % <>",
            "<a/b> % zero() % <noobj>"
    }, delimiter = '%')
    public void testAnchoredResult(final String value, final String operation, final String expected) {
        this.checkAnchoredResult(value, operation, expected);
    }


    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<a/b/c>.reassoc() % <a/b/c>",
            "<a/{b,c}/d>.{-1}reassoc() % <a/{b,c}/d>",
            "<a/b{3,6}/c>.reassoc() % <a/b{3,6}/c>",
            "{3}<//1::m::/a/b/c?k=v>.{2}reassoc().{-2}reassoc() % {3}<//1::m::/a/b/c?k=v>",
            "<>.reassoc() % <>",
            "<a/b>.mult(c).reassoc().eq(a.mult(<b/c>)) % true"
    })
    void testReassociate(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*uri?decq.>>theory/ring_b.verify(carrier=>[uri::T],sample=>[[<a/+>,<b/c>,<+/d>]]) % true",
            "<a/b>.link(<b/c>) % <a/b/c>",
            "a/b ~* b/c % <a/b/c>",
            "<a/b>~*<b/c>~*<c/d> % <a/b/c/d>",
            "a/b ~* b/c ~* d/e % <noobj>",
            "<a/+> ~* <b/c> % <a/b/c>",
            "<a/{2}b>.link(<b/{-3}c>) % <a/b/{-6}c>",
            "<a/b>.link(<b/c>).link(<d/e>) % <noobj>",
            "<a/b>.link(<b/c>).link(<c/d>) % <a/b/c/d>",
            "<a/+>.link(<b/c>) % <a/b/c>",
            "<a/b>.link(<+/c>) % <a/b/c>",
            "<a/+>.link(<+/c>) % <a/+/c>",
            "<a/+>.link(<{c,d,e}>) % <a/{c,d,e}>",
            "<a/{b,c}>.link(<c/d>) % <a/c/d>",
            "<noobj>.link(<a/+>) % <noobj>",
            "<a/+>.link(<noobj>) % <noobj>",
            "<+>.link(<a/#>) % <a/#>",
            "<a/#>.link(<+>) % <a/#>",
            "<a/#>.link(<noobj>) % <noobj>",
            "<noobj>.link(<#>) % <noobj>",
            "<a/b/#>.link(<c/d/e>) % <ERROR>",
            "<a/b/+{*}>.link(<c/d/e>) % <ERROR>",
            "/a/b/c ~* /c/e/f % </a/b/c/e/f>",
            "/a/b/c ~* /d/e/f % <noobj>",
            "/a/b/c.link(/c/e/f) % </a/b/c/e/f>",
            "//h/a/b ~* //h/b/c % <//h/a/b/c>",
            "//h/a/b ~* //k/b/c % <noobj>",
            // the ring's laws on routes and machine stacks that link with each other, as row one's data do
            "*uri?decq.>>theory/ring_b.verify(carrier=>[uri::T],sample=>[[<//a//+>,<//b//c>,<//+//d>,<::a::+::>,<::b::c::>,<::+::d::>]]) % true"
    })
    void testLink(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A ROUTE LINKS AT A SHARED HOP (Marko, 2026-12-23): a coordinator names a node by its route through the spawn tree,
     * {@code //a//b} the child {@code //b} of {@code //a}, and a uri with no data traversals its hops, so the last hop on the
     * left meets the first on the right and the linked route writes it once. The hop names are distinct, so a link that
     * read the wrong end of either route answers the zero, and a name repeated away from the junction stays. A route
     * meets no data, and both written forms reach one instruction. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//a//b ~* //b//c % <//a//b//c>",
            "//a//b.link(//b//c) % <//a//b//c>",
            "<//a//b>.link(<//b//c>) % <//a//b//c>",
            "//a//b ~* //x//c % <noobj>",
            "//b//c ~* //a//b % <noobj>",
            "//a//b ~* //b % <//a//b>",
            "//a ~* //a//b % <//a//b>",
            "//a//a ~* //a//b % <//a//a//b>",
            "//a//b ~* //b//a % <//a//b//a>",
            "//a//b ~* //b//c ~* //c//d % <//a//b//c//d>",
            "<//a//b>.link(<//b//c>.link(<//c//d>)) % <//a//b//c//d>",
            // + is one hop and accepts the other; # is any number of hops, a recursive pattern
            "<//a//+> ~* <//b//c> % <//a//b//c>",
            "<//a//b> ~* <//+//c> % <//a//b//c>",
            "<//a//+> ~* <//+//c> % <//a//+//c>",
            "<//a//#> ~* <//b//c> % <ERROR>",
            // <+> is the ring's one on every component
            "<+> ~* //a//b % <//a//b>",
            "//a//b ~* <+> % <//a//b>",
            // a hop keeps its port and the machine it connects from
            "<//a:1//b:2> ~* <//b:2//c> % <//a:1//b:2//c>",
            "<//a//b:2> ~* <//b//c> % <noobj>",
            "//a::m:://b ~* //b//c % <//a::m:://b//c>",
            // a named host is a hop, with or without a scheme, and the scheme is the rest of a route, which both agree on
            "<ws://localhost//www.com> ~* <ws://www.com//a.org> % <ws://localhost//www.com//a.org>",
            "<ws://localhost//www.com>.link(<ws://www.com//a.org>) % <ws://localhost//www.com//a.org>",
            "<//localhost//www.com> ~* <//www.com//a.org> % <//localhost//www.com//a.org>",
            "<ws://localhost//www.com> ~* <ws://localhost//a.org> % <noobj>",
            "<ws://localhost//www.com> ~* <//www.com//a.org> % <noobj>",
            "<//localhost//www.com> ~* <ws://www.com//a.org> % <noobj>",
            "<ws://localhost//www.com> ~* <http://www.com//a.org> % <noobj>",
            // what a route leads from without a host, an empty authority or a machine part, is no hop of it but its place
            "<file:////a//b> ~* <file:////b//c> % <file:////a//b//c>",
            "<file:////a//b> ~* <//b//c> % <noobj>",
            "<::p:://a//b> ~* <::p:://b//c> % <::p:://a//b//c>",
            "<::p:://a//b> ~* <//b//c> % <noobj>",
            // a later hop is written as a first hop is, b:: as b, so the link meets it at b
            "<//x//b::> ~* <//b:://c> % <//x//b//c>",
            // a route and data are two components: the hop b is no segment b
            "//a//b ~* //b//c/x % <noobj>",
            "//a//b/x ~* //b//c % <noobj>",
            "//a//b ~* <b/c> % <noobj>",
            "<a/b> ~* //b//c % <noobj>"
    })
    void testALinkJoinsRoutesAtASharedHop(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A MACHINE STACK LINKS AT A SHARED MACHINE (Marko, 2026-12-23): a uri that ends at a machine part traversals its
     * machines, so the last machine on the left meets the first on the right, written once, and the rest of each uri, its
     * hops, its anchor and its closing, must agree. The machine names are distinct, a name repeated away from the
     * junction stays, and a matching name in another component (a hop, a segment) never meets a machine. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "::a::b:: ~* ::b::c:: % <::a::b::c::>",
            "::a::b::.link(::b::c::) % <::a::b::c::>",
            "<::a::b::>.link(<::b::c::>) % <::a::b::c::>",
            "::a::b:: ~* ::x::c:: % <noobj>",
            "::a::b::.link(::x::c::) % <noobj>",
            "::b::c:: ~* ::a::b:: % <noobj>",
            "::a::a::b:: ~* ::b::c:: % <::a::a::b::c::>",
            "::c::a::b:: ~* ::b::c:: % <::c::a::b::c::>",
            "::a::b:: ~* ::b:: % <::a::b::>",
            "<::a::+::> ~* <::b::c::> % <::a::b::c::>",
            "::a::b:: ~* ::b::c:: ~* ::c::d:: % <::a::b::c::d::>",
            // a here-anchored stack is bracketed: bare, ~::a::b:: before ~* read as grph's smooth wrap where it was loaded
            "<~::a::b::> ~* <~::b::c::> % <~::a::b::c::>",
            "<+> ~* ::a::b:: % <::a::b::>",
            // the machines of a route's last hop, at one route
            "//h::a::b:: ~* //h::b::c:: % <//h::a::b::c::>",
            "//h::a::b:: ~* //k::b::c:: % <noobj>",
            "//1//2::a::b::c ~* //1//2::c::d % <//1//2::a::b::c::d>",
            // a matching name in another component never meets a machine
            "::a::b:: ~* <b/c> % <noobj>",
            "<a/b> ~* ::b::c:: % <noobj>",
            "//a//b ~* ::b::c:: % <noobj>",
            "::a::b:: ~* //b//c % <noobj>",
            "::a::x::/b ~* ::b::c:: % <noobj>",
            "<~::a::b::> ~* ::b::c:: % <noobj>",
            "::a::b:: ~* ::b::proc % <noobj>"
    })
    void testALinkJoinsMachineStacksAtASharedMachine(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @TestData({"paths -> </a/{{2}b,c}/d>"})
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*paths.plus({-1}</a/b/d>) % </a/{b,c}/d>",
            "*paths.plus({-2}</a/b/d>) % </a/c/d>",
            "*paths.plus({2}</a/c/d>)  % </a/{{2}b,{3}c}/d>",
            "*paths.minus({2}</a/b/d>) % </a/c/d>",
            "*paths.plus({2}</a/c/d>).{-1}plus({2}</a/c/d>)     % </a/{{2}b,c}/d>",
            "*paths.minus({-1}</a/b/d>).{-1}minus({-1}</a/b/d>) % </a/{{2}b,c}/d>"
    })
    void testStoredUriAddsAndSubtractsCountedTerms(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * EVERY URI THIS TEST MINTS GOES TO ITS WORD AND BACK (Marko, 2026-11-28): the lst a uri writes
     * ({@link Uri.Helper#asLst}) writes the uri again ({@link Lst.Helper#asUri}), so every value the rows build checks
     * the map. A literal held off its normal form, a sum that holds the hole as a term, is minted as written, since its
     * word is the normal form's.
     */
    public static Uri idem(final fURI furi) {
        final Lst lst = Uri.Helper.asLst(uri(furi));
        final Uri uri = Lst.Helper.asUri(lst);
        assertEquals(furi, uri.uriValue());
        return uri;
    }

    /**
     * THE MAP GOES BOTH WAYS on every form a uri takes: relative and rooted paths, a branch's marker, schemes, ports,
     * queries and points, sums, patterns, and routes over every authority pattern (a name, a port, a dotted host, an
     * address). Each row is a uri that comes back from its word unchanged.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a", "a/b/c", "/a/b", "/", "a/b/", "/a/b/", "a/b{2}", "a/b{-1}",
            "http://h", "http://h/c", "ws://localhost:1111/a?x=1", "a/b?x=1",
            "a/{b,d}/c", "/a/{b,d}/c", "+/x", "a/#",
            "//0", "//0/data/g", "//0//1/data/g", "//1/a/b", "//1/a", "ws://h:1//b:2/c",
            "//abc.com:234//12.34.5.4:1111", "//ginger//ginger:1111/a",
            // a location's point is written after its last host, as a data path's is after its data
            "//a{2}", "//a//b{2}", "ws://h//b{2}",
            // a location's place letter holds its machine part (docs/design/furi-location-data.md)
            "::a::/x", "::a::b::", "~::c::/x", "//0::a::/x", "//0::a:://1/x", "//0//1::b::/x", "//0::a:://1::b:://2/x",
            "::a::proc/fail",
    }, delimiter = '%')
    public void testTheWordGoesBackToItsUri(final String furi) {
        idem(f(furi));
    }

    /**
     * THE WORD A URI WRITES (Marko, 2026-11-28), {@code as?lst<=uri}, and the uri a lst writes, {@code as?uri<=lst}: a
     * uri's place, its segments and its hops are letters, and the map keeps the ring. It keeps the sum always and the
     * product when the right factor names no root, which a product never reads on its right, while the lst keeps every
     * letter: the last two rows are that boundary. A uri is a pair, its location and its data (ruling 20), so its word
     * is its hops and then its data, and lsts multiply as words do; a lst turned back into a uri sorts each letter into
     * its part, a hop into the location and a segment into the data, so the word of a product comes back as the
     * product (ruling 21, Marko 2026-12-05: "when you turn the lst::t back into a uri::T, then it sorts itself back
     * out"). Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b/c>.as(lst::T)                                % [a,b,c]",
            "</a/b>.as(lst::T)                                 % [</>,a,b]",
            "<//0/a>.as(lst::T)                                % [<//0>,a]",
            "<//0//1/data/g>.as(lst::T)                        % [<//0>,<//1>,data,g]",
            "<ws://h:1/a>.as(lst::T)                           % [<ws://h:1>,a]",
            "<::a::b::/x>.as(lst::T)                           % [<::a::b::>,x]",
            "<//0::a::/x>.as(lst::T)                           % [<//0::a::>,x]",
            "[<::a::>,x].as(uri::T)                            % <::a::/x>",
            "<a/b/>.as(lst::T)                                 % [a,b,<>]",
            "<a/{b,d}/c>.as(lst::T)                            % [a,{b,d},c]",
            "<noobj>.as(lst::T)                                % [noobj]",
            "</a/b/c>.plus(</a/d/c>).as(lst::T)                % </a/b/c>.as(lst::T).plus(</a/d/c>.as(lst::T))",
            "<a/b>.mult(<c>).as(lst::T)                        % <a/b>.as(lst::T).mult(<c>.as(lst::T))",
            "<//0>.mult(<//1/b>).as(lst::T)                    % <//0>.as(lst::T).mult(<//1/b>.as(lst::T))",
            "<a/b>.neg().as(lst::T)                            % <a/b>.as(lst::T).neg()",
            "[a,b,c].as(uri::T)                                % <a/b/c>",
            "[</>,a,b].as(uri::T)                              % </a/b>",
            "[<//0>,<//1>,data,g].as(uri::T)                   % <//0//1/data/g>",
            "[a,{b,d},c].as(uri::T)                            % <a/{b,d}/c>",
            "<ws://h:1/a/b?x=1>.as(lst::T).as(uri::T)          % <ws://h:1/a/b?x=1>",
            "<//a/b/c>.mult(<//d>).as(lst::T)                  % [<//a>,<//d>,b,c]",
            "<//a/b/c>.as(lst::T).mult(<//d>.as(lst::T))       % [<//a>,b,c,<//d>]",
            "[<//a>,b,c,<//d>].as(uri::T)                      % <//a//d/b/c>",
            "<//a/b/c>.as(lst::T).mult(<//d/e>.as(lst::T)).as(uri::T) % <//a/b/c>.mult(<//d/e>)",
            "[a,<//1>,b].as(uri::T)                            % <//1:::a/b>",
            // a namespace prefix is the data's (ruling 23; Marko, 2026-12-21: "keep the namespace prefix")
            "[<fs:>,a,<//1>].as(uri::T)                        % <//1:::fs:a>",
            "[<fs:>,<//1>,a].as(uri::T)                        % <//1:::fs:/a>",
            // an empty segment of the data has no letter of its own: its letter is the product's unit
            "<a//b>.as(lst::T).as(uri::T)                      % <a/b>",
            "<a>.mult(</b>).as(lst::T)                         % [a,b]",
            "[a].mult([</>,b])                                 % [a,</>,b]",
    }, delimiter = '%')
    public void testTheWordAUriWrites(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A POINTED ROUTE READS BACK AS IT IS WRITTEN: a uri with no data has its point written after its last host
     * ({@code //a//b + //a//b} is {@code <//a//b{2}>}), and a brace there is the uri's point, so the written uri is the sum
     * again. Text after a hop's point or an IP literal's point is no uri, and the data after the location takes its span
     * after its atom. Each row: the expression % its result.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<//a>.plus(<//a>)                % <//a{2}>",
            "<//a{2}>                         % <//a>.plus(<//a>)",
            "<//a//b>.plus(<//a//b>)          % <//a//b{2}>",
            "<//a//b{2}>                      % <//a//b>.plus(<//a//b>)",
            "<ws://h//b>.plus(<ws://h//b>)    % <ws://h//b{2}>",
            "<ws://h//b{2}>                   % <ws://h//b>.plus(<ws://h//b>)",
            "<//a//b{2}>.plus(<//a//b>)       % <//a//b{3}>",
            "<//a//b{2}/x>                    % <ERROR>",
            "<//[::1]{2}/x>                   % <ERROR>",
            "<//a//b/c{2}>                    % <//a//b/c/c>",
    }, delimiter = '%')
    public void testAPointedRouteReadsBackAsItIsWritten(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "bool::abc/def                                                | <ERROR>",
            "/m/bool::abc/def                                             | <ERROR>",
            "bytes::<abc/def>                                             | <ERROR>",
            "/m/bytes::<abc/def>                                          | <ERROR>",
            "int::<abc/def>                                               | <ERROR>",
            "/m/int::<abc/def>                                            | <ERROR>",
            "real::<abc/def>                                              | <ERROR>",
            "/m/real::<abc/def>                                           | <ERROR>",
            "str::<abc/def>                                               | <ERROR>",
            "/m/str::<abc/def>                                            | <ERROR>",
            "lst::<abc/def>                                               | <ERROR>",
            "/m/lst::<abc/def>                                            | <ERROR>",
            "lst::<abc/def>                                               | <ERROR>",
            "/m/lst::<abc/def>                                            | <ERROR>",
            "inst::<abc/def>                                              | <ERROR>",
            "/m/inst::<abc/def>                                           | <ERROR>",
            //  "code::<abc/def>                                          | <ERROR>",
            "uri::<http://webpage.com>                                    | <http://webpage.com>",
            "uri::<http://webpage.com>.type()                             | start(uri::T[])",
            "<http://webpage.com>.type()                                  | start(uri::T[])",
            "\"http://webpage.com\".type()                                | start(str::T[])",
            //"a/b.plus(c/d)                                              | {a/b,c/d}",
            // "a/b.plus(noobj)                                              | a/b",
            "a/b/c.plus(a/c/c)                                            | a/{b,c}/c",
            "a/{b,d}/c.plus(a/c/c)                                        | a/{b,c,d}/c",
            "a/{b,d}/c.plus(a/e/c)                                        | a/{b,d,e}/c",
            "a/{b,d,e}/c.plus(a/f/c)                                      | a/{b,d,e,f}/c",
            "a/{x,y,z}/p/q.plus(a/w/p/q)                                  | a/{w,x,y,z}/p/q",
            "a/{m,n}/c/d.plus(a/o/c/d)                                    | a/{m,n,o}/c/d",
            "a/b/c/d.plus(a/e/c/d)                                        | a/{b,e}/c/d",
            "a/c/c.plus(a/{b,d}/c)                                        | a/{b,c,d}/c",
            // a point the terms do not share stays in the branch, as each term's prefix
            "a/b/{2,3}c.plus(a/d/{-3,-2}c)                                | a/{{2,3}b,{-3,-2}d}/c",
            "a/b/{2}c.plus(a/d/{3}c)                                      | a/{{2}b,{3}d}/c",
            "a/{b,d}/{2}c.plus(a/e/{3}c)                                  | a/{{2}b,{2}d,{3}e}/c",
            "a/e/{2}c.plus(a/{b,d}/{3}c)                                  | a/{{3}b,{3}d,{2}e}/c",
            // a point every term shares stays in the value, while the uri's own coefficient floats over the sum
            "a/b/c{2}.plus(a/d/c{2})                                      | a/{b,d}/c{2}",
            "{2}a/b/c.plus(a/b/c)                                         | {2}a/b/{2}c",
            "a/b/c/d.plus(a/e/f/g)                                        | a/{b/c/d,e/f/g}",
            "<a/{b,d}/c>.mult(d/e).plus(a/c/c/d/e)                         | a/{b,c,d}/c/d/e",
            "a/b.mult(c/d)                                                | a/b/c/d",
            "a/b.mult(noobj)                                              | noobj",
            "a/b.one()                                                    | <>",
            "a.mult(<../b>)                                               | b",
            "a.mult(<../b/c>)                                             | b/c",
            "a.mult(<../../b>)                                            | <../b>"
    }, delimiter = '|')
    public void testCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c.split(/)                          % [a,b,c]",
            // the regex must reach split as a uri (mtron has no f() to build one)
            "a/b/c.split('(a+)+$'.as(uri::T))        % <ERROR>",
            "a/b/c.split('(x?)*y'.as(uri::T))        % <ERROR>",
            "a/b/c.split('(.*)*'.as(uri::T))         % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testSplitRegexGuard(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // has and the select projection's q rules take a regex too, so they refuse the same structure split does
            "a/b/c.has('(a+)+$')                                        % <ERROR>",
            "<http://webpage.com/a?debug=true>.select([q=>['(d+)+'=>_]]) % <ERROR>",
            "a/b/c.has('b/c$')                                          % a/b/c",
            "a/b/c.has('^b')                                            % noobj",
            "<http://webpage.com/a?debug=true>.select([q=>['de.*'=>_]]) % <http://webpage.com/a?debug=true>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testRegexGuard(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a.pow(0)                         % <.>",
            "/a.pow(1)                        % /a",
            "/a/.pow(1)                       % /a/",
            "/a/.pow(2)                       % /a/a/",
            "a.pow(2)                         % a/a",
            "a.pow(3)                         % a/a/a",
            "a/b.pow(2)                       % a/b/a/b",
            "a/b.pow(3)                       % a/b/a/b/a/b",
            "a/b.pow(3)                       % a/b/a/b/a/b",
            "a/b/c.pow(2)                     % a/b/c/a/b/c",
            "a/b/c.pow(3)                     % a/b/c/a/b/c/a/b/c",
            "a/b/c/.pow(3)                    % a/b/c/a/b/c/a/b/c/",
            "/a/b/c/.pow(3)                   % /a/b/c/a/b/c/a/b/c/",
            "a/b/c/d.pow(2)                   % a/b/c/d/a/b/c/d",
            "a/b/c/d.pow(3)                   % a/b/c/d/a/b/c/d/a/b/c/d",
            "<a/b/../c/d>.pow(3)              % a/c/d/a/c/d/a/c/d",
    }, delimiter = '%')
    public void testMath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE URI RING'S ZERO IS {@code {1}noobj}, the uri of a hole (Marko, 2026-11-25; Uri.ZERO), as lst::T's is
     * {@code [noobj]}: it adds nothing on either side, a sum whose terms cancel answers it, it absorbs an extension on
     * either side, and it is its own negation. It is no noobj, so it flows as a left operand, where a zero address
     * ({@code {0}<>}) flows nothing. A negation counts against a term's own point, so a term and its negation cancel in
     * either order, and minus is the sum with the negated argument. A product distributes over a sum, extension keeping
     * a branch one segment
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b>.zero()                                % <noobj>",
            "<noobj>.plus(<a/b>)                         % <a/b>",
            "<a/b>.plus(<noobj>)                         % <a/b>",
            "<a/b>.mult(<noobj>)                         % <noobj>",
            "<noobj>.mult(<a/b>)                         % <noobj>",
            "<a/b>.plus(<a/b>.neg())                     % <noobj>",
            "<a/b>.neg().plus(<a/b>)                     % <noobj>",
            "<a/b>.minus(<a/b>)                          % <noobj>",
            "<noobj>.minus(<a/b>)                        % <a/{-1}b>",
            "<a/b>.plus(<c/d>).minus(<c/d>)              % <a/b>",
            "<a/b>.neg().neg()                           % <a/b>",
            "<noobj>.neg()                               % <noobj>",
            // a negative point on any segment negates its term (Marko: /a/b/c + /a/{-1}b/c), so the ring has its
            // inverses in the points, and the cancelled sum still flows: on a zero address, noobj, the /x would be lost.
            // neg negates the whole value's point, written last, and keeps the path as written: /a/{-1}b/c is another
            // written form of the same term, which a sum reads alike and equality keeps apart until resolve() (Marko,
            // 2026-11-08)
            "</a/b/c>.plus(</a/{-1}b/c>)                 % <noobj>",
            "</a/b/c>.plus(</a/{-1}b/c>).plus(</x>)      % </x>",
            "</a/b/c>.neg()                              % </a/b/{-1}c>",
            "</a/b/c>.neg().plus(</a/{-1}b/c>)           % </a/b/{-2}c>",
            // the obj's coefficient is not the address's point (Marko: {-1}<a/b/c> is different than <{-1}a/b/c>):
            // neg negates the point, while a coefficient on the lhs floats over the sum, so it cancels nothing
            "<a/b/c>.plus(<{-1}a/b/c>)                   % <noobj>",
            "<a/b/c>.neg().plus(<{-1}a/b/c>)             % <a/b/{-2}c>",
            "{-1}<a/b/c>.plus(<a/b/c>)                   % {-1}<a/b/{2}c>",
            // a product carries the argument's point (fURI's product), so it distributes over a sum whose terms
            // collapsed into one point, and x(-y) is -(xy)
            "<a>.mult(<b>.neg())                         % <a/{-1}b>",
            "<a>.neg().mult(<b>)                         % <a/{-1}b>",
            "<a>.mult(<b>.plus(<b>))                     % <a/{2}b>",
            "<a>.mult(<b>).plus(<a>.mult(<b>))           % <a/{2}b>",
            "<a/{2}b>.mult(<a/{2}b>)                     % <a/b/a/{4}b>",
            "<{2}a>.mult(<{3}b>)                         % <a/{6}b>",
            // the algebra is on the path (Marko, 2026-11-26): this uri's scheme, authority and root stay, the
            // argument's scheme and root are not read, and a product keeps the written form of both paths. The argument's
            // authority is a hop (Marko, 2026-11-28), // switching machines, its scheme left to the prefix table
            "<http://h>.mult(<a>)                        % <http://h/a>",
            "<http://h/x>.mult(<a>.neg())                % <http://h/x/{-1}a>",
            "</>.mult(<a>)                               % </a>",
            "</>.mult(</>)                               % </>",
            "<a/>.mult(<b>)                              % <a/b>",
            "<a>.mult(</b>)                              % <a/b>",
            "</b[y]>.mult(</a[x]>)                       % </b/a[y,x]>",
            "<[y]>.mult(<[x]>)                           % <[y,x]>",
            "<[x]>.mult(</a>)                            % </a[x]>",
            "</a>.mult(<[x]>)                            % </a[x]>",
            "<a[x]>.mult(<b>)                            % <a/b[x]>",
            "<a>.mult(<b[x]>)                            % <a/b[x]>",
            "<a[x]>.mult(<b[x]>)                         % <a/b[x,x]>",
            "<//1/a[x]>.mult(<//2/b[y]>)                 % <//1//2/a/b[x,y]>",
            "<a[{2}x{3}]>.mult(<b[{y,z},w{0,3}]>)        % <a/b[{2}x{3},{y,z},w{0,3}]>",
            "<a[x]>.mult(<b[y]>).mult(<c[z]>)            % <a[x]>.mult(<b[y]>.mult(<c[z]>))",
            "<{a[x],b}[x]>.mult(<c[z]>)                  % <a/c[x,z]>.plus(<b/c[x,z]>)",
            "<c[z]>.mult(<{a[x],b}[x]>)                  % <c/a[z,x]>.plus(<c/b[z,x]>)",
            "<a[x]>.plus(<b[y]>).mult(<c[z]>)            % <a/c[x,z]>.plus(<b/c[y,z]>)",
            "<a[x]>.mult(<b[y]>.plus(<c[z]>))            % <a/b[x,y]>.plus(<a/c[x,z]>)",
            "<a>.mult(<http://g/b>)                      % <//g:::a/b>",
            "<http://h/x>.mult(<http://g/b>)             % <http://h//g/x/b>",
            "<a>.mult(<b/../c>).as(str::T)               % 'a/b/../c'",
            // a sum whose terms carry a root, an authority or a machine part of their own is multiplied term by
            // term, so a product distributes over it on either side: z//x is no term of these products, //g is a
            // hop, and a term at a machine stacks its machine with the other side's, as a single term does, where
            // the sum's text would write that machine into a data segment
            "<z>.mult(</x>.plus(<y>))                    % <z/{x,y}>",
            "<z>.mult(</x>).plus(<z>.mult(<y>))          % <z/{x,y}>",
            "<z>.mult(<http://g/x>)                      % <//g:::z/x>",
            "<z>.mult(<http://g/x>.plus(<y>))            % <//g:::z/x>.plus(<z/y>)",
            "<//h/{b,a}>.mult(<c>).as(str::T)            % '//h/{a,b}/c'",
            "<::a:::x>.mult(<{::a:::y,::b:::z}>)         % <{::a::a:::x/y,::a::b:::x/z}>",
            "<{::a:::y,::b:::z}>.mult(<::a:::x>)         % <{::a::a:::y/x,::b::a:::z/x}>",
            "<x>.mult(<::m:::y>.plus(<x>))               % <::m:::x/y>.plus(<x/x>)",
            "<::m:::y>.plus(<x>).mult(<z>).as(str::T)    % '{::m:::y/z,x/z}'",
            // a term that branches() returns whole, one a coefficient ends (//h/x{2} of //h/{x{2},y}, as the address
            // grammar reads it) or a host a point leads (//{2}east/data), is a single term, its text extended as
            // written on either side, while a brace of one name is a sum of a term other than itself, multiplied term
            // by term on either side
            "<z>.mult('//h/{x{2},y}'.as(uri::T)).as(str::T)        % '//h:::z/{x{2},y}'",
            "<z>.mult('::m::/{x{2},y}'.as(uri::T)).as(str::T)      % '::m:::z/{x{2},y}'",
            "'//h/{x{2},y}'.as(uri::T).mult(<z>).as(str::T)        % '//h/{x{2},y}/z'",
            "'::m::/{x{2},y}'.as(uri::T).mult(<::b::>).as(str::T)  % '::m::b::/{x{2},y}'",
            "<z>.mult('//{2}east/data'.as(uri::T)).as(str::T)      % '//{2}east:::z/data'",
            "'//{2}east/data'.as(uri::T).mult(<z>).as(str::T)      % '//{2}east/data/z'",
            "<z>.mult('//{h}/a'.as(uri::T)).as(str::T)             % '//h:::z/a'",
            "'//{h}/a'.as(uri::T).mult(<z>).as(str::T)             % '//h/a/z'",
            // a segment's open span is no branch, so the product extends it, as before: the reading furi.js matches
            "<z>.mult(</a/x{*}/b>).as(str::T)            % 'z/a/x{*}/b'",
            // the unit on the left answers the argument whole, its authority too, so <> is a unit on both sides. The
            // unit is computed (one()), as the rewriter removes a literal <> before the product runs
            "<a>.one().mult(<http://g/b>)                % <http://g/b>",
            "<http://g/b>.mult(<a>.one())                % <http://g/b>",
            // A ROUTE (Marko, 2026-11-28): an authority on the right is a hop, every authority pattern alike, so a
            // path-less //0 is no unit, a route's product is associative and distributes over a sum of hops, and the
            // hole absorbs it. A URI IS A PAIR, ITS LOCATION AND ITS DATA (ruling 20, Marko 2026-12-05): the product
            // chains the locations, a //.. dropping the stop before it, and concatenates the data, and a uri that names
            // no location takes the right's
            "<//0>.mult(<//1>)                           % <//0//1>",
            "<//0/a>.mult(<//1/b>)                       % <//0//1/a/b>",
            "<//a/b/c>.mult(<//d>)                       % <//a//d/b/c>",
            "<//a/b/c>.mult(<//d/e>)                     % <//a//d/b/c/e>",
            "<//a/b/>.mult(<//d>)                        % <//a//d/b/>",
            "<//1//2/c/d>.mult(<//..>)                   % <//1/c/d>",
            "<//1//2>.mult(<//..>)                       % <//1>",
            "<//h/x>.mult(<//..>)                        % </x>",
            "<::a::/x>.mult(<//1>)                       % <::a:://1/x>",
            "<//0::a::>.mult(<//1::b::/x>)               % <//0::a:://1::b::/x>",
            "<a>.mult(<//1/b>)                           % <//1:::a/b>",
            "</a>.mult(<//1>)                            % <//1/a>",
            "<a>.mult(<//1>.mult(<//2>))                 % <ERROR>",
            "<a>.mult(<//1>).mult(<//2>)                 % <ERROR>",
            // a .. drops the stop before it, the left's own authority too, which goes with its scheme, and a machine
            // stood on here, and a step back with nothing to drop is kept, as is one after a step back
            "<//a/b/>.mult(<//d/e>)                      % <//a//d/b/e>",
            "<//h/x>.mult(<//..//2>)                     % <//2/x>",
            "<//h>.mult(<//..>).as(str::T)               % ''",
            "</x>.mult(<//..>).as(str::T)                % '//../x'",
            "<::a::/x>.mult(<//..>)                      % </x>",
            "<::a::>.mult(<//..>).mult(<//..>)           % <::a::>.mult(<//..>.mult(<//..>))",
            "<//..>.mult(<//..>).as(str::T)              % '//..//..'",
            "<//h>.mult(<//..>).mult(<//..>)             % <//h>.mult(<//..>.mult(<//..>))",
            "<ws://h:1/x>.mult(<//..>).mult(<//2>)       % <ws://h:1/x>.mult(<//..>.mult(<//2>))",
            "<ws://h:1/x>.mult(<//..>.mult(<//2>))       % <//2/x>",
            "<fs:/a>.mult(<//1>)                         % <//1:::fs:/a>",
            "<//0//1/>.mult(<//..>)                      % <//0/>",
            "</>.mult(<//1/b>)                           % <//1/b>",
            "<//0>.mult(<//0>)                           % <//0//0>",
            "<//0>.mult(<ws://h:1/b>)                    % <//0//h:1/b>",
            "<//abc.com:234>.mult(<//12.34.5.4:1111>)    % <//abc.com:234//12.34.5.4:1111>",
            "<//ginger>.mult(<//ginger:1111/a>)          % <//ginger//ginger:1111/a>",
            "<//0//1>.mult(<data/g>)                     % <//0//1/data/g>",
            "<//0>.mult(<//1>).mult(<//2>)               % <//0//1//2>",
            "<//0>.mult(<//1>.mult(<//2>))               % <//0//1//2>",
            "<a>.one().mult(<//1>)                       % <//1>",
            "<//1>.mult(<a>.one())                       % <//1>",
            "<//0>.mult(<//1>.plus(<//2>))               % <//0//1>.plus(<//0//2>)",
            "<//0>.plus(</c/d>).mult(<//1>)              % <//0//1>.plus(<//1/c/d>)",
            // a sum on the left whose terms carry roots of their own distributes against a location: the data follows
            // the location's root, where a term's root would write a hop (//2/{/0,/1} holds the routes //2//0 and //2//1)
            "<{/0,/1}>.mult(<//2>)                       % <//2/0>.plus(<//2/1>)",
            "</x>.plus(<y>).mult(<//2>)                  % <//2/x>.plus(<//2:::y>)",
            "<{,/a}>.mult(<//2>)                         % <//2>.plus(<//2/a>)",
            "<{/0,/1}>.mult(<::b::>)                     % <::b::/0>.plus(<::b::/1>)",
            // an empty authority on the right is no hop: its path is data, as a path-less authority's is
            "<//0>.mult(<file:///b>)                     % <//0/b>",
            // a machine part on the right joins the stop the left stands at, its last, and a right that a machine part
            // leads into hops follows it there, before the left's data (Claude's reading of ruling 20)
            "<//0>.mult(<//1>).mult(<::b::>)             % <//0//1::b::>",
            "<//0>.mult(<//1>.mult(<::b::>))             % <//0//1::b::>",
            "<//0//1/x>.mult(<::b::/y>)                  % <//0//1::b::/x/y>",
            "<//0::a:://1>.mult(<::b::>)                 % <//0::a:://1::b::>",
            "<//0>.mult(<::b::>)                         % <//0::b::>",
            "</x>.mult(<::b:://1>)                       % <::b:://1/x>",
            "</x>.mult(<::b::>.mult(<//1>))              % </x>.mult(<::b::>).mult(<//1>)",
            "<//0>.mult(<::b:://1/y>)                    % <//0::b:://1/y>",
            // relative data stays relative under a location, its variable (Marko, 2026-12-10), so a .. that drops the
            // location leaves it as it was, however the product is grouped, and data on the right is the location's own
            "<a>.mult(<//1>)                             % <//1:::a>",
            "<a>.mult(<//1>).mult(<//..>)                % <a>",
            "<a>.mult(<//1>.mult(<//..>))                % <a>",
            "<a>.mult(<//1>).mult(<//..>).eq(</a>)       % false",
            "<a>.mult(<//1::m::>)                        % <//1::m:::a>",
            "<{a,b}>.mult(<//1>)                         % <//1:::{a,b}>",
            "<::m:::x>.mult(<//..>)                      % <x>",
            "<//1>.mult(<a>)                             % <//1/a>",
            "<a>.mult(<//1::proc>)                       % <ERROR>",
            "<//1:::a>.mult(<//2>)                       % <ERROR>",
            "<a>.mult(<//1//2>)                          % <ERROR>",
            // a route's dots fold in its data, never across its hops, so a .. never pops a hop, in equality as in resolve()
            "<//1/../x>.mult(<//2>).eq(<//1//x>)                    % false",
            "</x>.mult(<//..>.mult(<//..>)).eq(</x>.mult(<//..>))   % false",
            "<//1/a/../x>.mult(<//2>).eq(<//1//2/x>)                % true",
            "<//0>.mult(<noobj>)                         % <noobj>",
            "<noobj>.mult(<//0>)                         % <noobj>",
            // only the uri written noobj alone is the hole: a path through a segment named noobj is an address, kept
            // by the unity and the negation as the rewriter keeps it, and so is a product that folds onto noobj, as the
            // product is associative on what it writes: (noobj/x)(..)(b) is noobj/x/../b however it is grouped
            "<a/noobj>.mult(<a>.one())                   % <a/noobj>",
            "<a/noobj>.neg()                             % <a/{-1}noobj>",
            "<a/noobj>.plus(<b>)                         % <{a/noobj,b}>",
            "<http://h/noobj>.plus(<b>)                  % <{b,http://h/noobj}>",
            "<noobj/x>.mult(<..>).mult(<b>).as(str::T)   % 'noobj/x/../b'",
            "<noobj/x>.mult(<../b>).as(str::T)           % 'noobj/x/../b'",
            // noobj is no uri, never a component (Marko, 2026-11-26: noobj + a/b/c is a/b/c, not {noobj, a/b/c}): a
            // hole a sum holds as a term adds nothing to it, so it is gone from a sum, a product and a power past the
            // first, while a literal, a negation and the unit keep the written form, as the rewriter does
            "<{a,noobj}>.as(str::T)                      % '{a,noobj}'",
            "'{a,noobj}'.as(uri::T).eq(<{a,noobj}>)      % true",
            "<{a,noobj}>.plus(<b>)                       % <{a,b}>",
            "<a>.minus(<{a,noobj}>)                      % <noobj>",
            "<{a,noobj}>.neg().as(str::T)                % '{a,noobj}{-1}'",
            "<{a,noobj}>.neg().plus(<a>)                 % <noobj>",
            "<{a,noobj}>.mult(<a>.one()).as(str::T)      % '{a,noobj}'",
            "<x>.mult(<{a,noobj}>)                       % <x/a>",
            "<{a,noobj}>.mult(<x>)                       % <a/x>",
            "<x>.mult(<{noobj,noobj}>)                   % <noobj>",
            "<{a,noobj}>.pow(2)                          % <a/a>",
            "<{a/b,noobj}>.pow(-1)                       % <b/a>",
            // the ring's zero is every power of itself but the zeroth, which is the unit
            "<noobj>.pow(2)                              % <noobj>",
            "<noobj>.pow(-1)                             % <noobj>",
            "<noobj>.pow(0)                              % <>",
            // the sum and the product of a stream know the zero, as plus and mult do
            "{<a/b>,<a/{-1}b>}.sum()                     % <noobj>",
            "{<a/b>,<noobj>}.sum()                       % <a/b>",
            "{<a/b>,<noobj>}.prod()                      % <noobj>",
            // plus and minus are each other's converse
            "<a/b>.plus(<c>).{-1}plus(<c>)               % <a/b>",
            "<a/b>.{-1}minus(<c>)                        % <{a/b,c}>",
            "<a/b>.mult(<c/d>.plus(<a/b>))               % <a/b/{a/b,c/d}>",
            "<a/b>.mult(<c/d>).plus(<a/b>.mult(<a/b>))   % <a/b/{a/b,c/d}>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheZeroIsTheUriOfAHole(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A POINTED URI MULTIPLIES (2026-12-01). The points multiply along the path (Claim 1 of the structures article), and an
     * argument's point is the ring's scalar, so the product takes it inside its brackets, the path's own point. A uri
     * times its converse negated is the negated round trip, which a sum with the round trip cancels; a point inside the
     * brackets stays inside. A point before the lhs's brackets is the stream's point coefficient and rides it, one uri at a time, so
     * it stays before the brackets: two negated factors are a point coefficient of -1 on a path of point -1. A uri never cancels its
     * reflection under the product: the cancellation is the quotient, u << u is the unit, and a mismatch is the zero.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b/b/c>.mult({-1}<a/b/b/c>{-1})                                  % <a/b/b/c/c/b/b/{-1}a>",
            "<a/b/b/c>.mult({-1}<a/b/b/c>{-1}).plus(<a/b/b/c/c/b/b/a>)          % <noobj>",
            "<a/b>.mult({3}<c/d>)                                               % <a/b/c/{3}d>",
            "{-1}<a/b>.mult(<c/d>)                                              % {-1}<a/b/c/d>",
            "{2}<a/b>.mult({3}<c/d>)                                            % {2}<a/b/c/{3}d>",
            "{-1}<a/b>.mult({-1}<c/d>)                                          % {-1}<a/b/c/{-1}d>",
            "<a/b>.mult(<c/d{-1}>)                                              % <a/b/c/d{-1}>",
            "<a/b>.mult(<c/d>.neg()).plus(<a/b/c/d>)                            % <noobj>",
            "<a/b/b/c> << <a/b/b/c>                                             % <>",
            "<a/b/b/c> << <b/x>                                                 % noobj",
    }, delimiter = '%')
    public void testAPointedUriMultiplies(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/a/{b,c}/d . << % </a/{b,c}>",
            "/a/{b,c}/d . << . << % </{2}a>",
            "</a/{b,c}/d>.lshift(2) % </{2}a>",
            "</a/{{2}b,{3}c}/d>.lshift(2) % </{5}a>",
            "</a/{b,{-1}c}/d>.lshift(2) % <noobj>",
            "</{a/b,c/d}/x>.lshift(2) % </{a,c}>",
            "</a/{b,c}>.lshift(0) % </a/{b,c}>",
            "<{noobj,a}/x>.lshift() % a",
            "<noobj/x/..>.lshift() % <noobj>",
            "<a/x/..>.lshift() % <>",
            "<a/x/..>.plus(<b/y/..>).lshift() % <>.plus(<>)",
            "<noobj>.lshift() % <noobj>",
    }, delimiter = '%')
    public void testLshiftAddsRetractedBranches(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Test
    public void testLshiftPreservesFactoredPrefix() {
        final String prefix = "/{a,b}".repeat(28);
        assertEquals(prefix, Uri.Helper.retract(f(prefix + "/tail"), 1).toString());
    }

    /**
     * THE QUOTIENT IS LINEAR ON EITHER SIDE (Marko, 2026-12-11; Definition 2 of The Functional URI): each path of the
     * divisor comes off every term that ends with it, segment for segment, and a term that ends with none is zero, so
     * two written forms of one uri have one quotient. Over {b,c}/y, x/{a,b,c}/y is x twice, x/a/y being the remainder, and
     * over {a,b,c}/y it is x three times. A suffix is whole segments, never text, and a divisor of one path that the
     * written form ends with keeps the rest of the written form and its points. The converse turns it into the left quotient.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<x/{a,b,c}/y> << <{b,c}/y>                                         % <{2}x>",
            "<x/{a,b,c}/y> << <{a,b,c}/y>                                       % <{3}x>",
            "<{io/radius,europa/period}> << <radius>                            % <io>",
            "<{a/b/c,d/b/c}> << <b/c>                                           % <{a,d}>",
            "<{a,d}/b/c> << <b/c>                                               % <{a,d}>",
            "<a/{x,b}/c> << <b/c>                                               % <a>",
            "<a/{b,c}> << <{b,c}>                                               % <{2}a>",
            "<io/radius> << <dius>                                              % noobj",
            "</bodies/jupiter/moons/{{2}io,{3}europa}/radius> << <radius>       % </bodies/jupiter/moons/{{2}io,{3}europa}>",
            "<{{2}jupiter/moons/io,{3}jupiter/moons/europa,{5}mars/moons/phobos}>.conv().lshift(<jupiter/moons>.conv()).conv() % <{{2}io,{3}europa}>",
    }, delimiter = '%')
    public void testTheQuotientIsLinearOnEitherSide(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE EMPTY URI IS THE PRODUCT'S UNIT IN A BRANCH TOO (ruling 18, Marko 2026-12-05: the empty path is "the
     * multiplicative identity path"): the unit times {@code c} is {@code c}, never {@code /c}, so a sum on the left
     * whose last branch holds the unit is multiplied term by term and summed
     * again, {@code <{,b}>} times {@code <c>} being {@code c + b/c}, which the sum writes {@code {,b/}c}. The products of
     * such sums are convolutions: {@code (1+b)} squared and cubed are the binomial's, and
     * {@code (1+b+b²)(1+b+b²+b³)} counts {@code b⁰} to {@code b⁵} 1, 2, 3, 3, 2 and 1 times. So does a term that ends
     * at a separator, the root or a directory, which the separator the right's data brings would double. What was a
     * product already stays as it was: the right's unit, the unit times data it roots ({@code /c}), and a variable
     * under the right's location. The empty uri is the unit under a location too, its variable kept.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<{,b}>.mult(<c>)                                          % <{,b/}c>",
            "<{,b}>.mult(<c>).as(str::T)                               % '{,b/}c'",
            "<{,b}>.mult(<c>).eq(<c>.plus(<b/c>))                      % true",
            "<{,b}>.mult(<c>).eq(</c>.plus(<b/c>))                     % false",
            "<{,b}>.mult(<{,c}>)                                       % <{,b,b/c,c}>",
            "<{,b}>.mult(<{,b}>)                                       % <{,{2}b,b/b}>",
            "<{,b}>.mult(<{,b}>).mult(<{,b}>)                          % <{,{3}b,{3}b/b,b/b/b}>",
            "<{,b}>.mult(<{,b}>.mult(<{,b}>))                          % <{,{3}b,{3}b/b,b/b/b}>",
            "<{,b}>{3}                                                 % <{,{3}b,{3}b/b,b/b/b}>",
            "<{,b}>.pow(2)                                             % <{,{2}b,b/b}>",
            "<>.{0,2}mult(b).sum().mult(<>.{0,3}mult(b).sum())         % <{,{2}b,{3}b/b,{3}b/b/b,{2}b/b/b/b,b/b/b/b/b}>",
            "<>.{0,2}mult(b).sum().mult(<>.{0,3}mult(b).sum()).eq(<{,b,b/b,b/b/b,b/b/b/b,b/b/b/b/b}>) % false",
            "<{{2},b}>.mult(<c>)                                       % <{{2},b/}c>",
            "<{,{2}b}>.mult(<c>)                                       % <{,{2}b/}c>",
            "<{,b/x}>.mult(<c>)                                        % <{,b/x/}c>",
            "<{,b}>.mult(<c>{2})                                       % <{,b/}c/c>",
            "<{,b}>.mult(<{c,d}>)                                      % <{,b/}{c,d}>",
            "<::a::/{,b}>.mult(<c>)                                    % <::a::/{,b/}c>",
            "<::a::/{,b}>.mult(</c>)                                   % <::a::/{,b/}c>",
            "<{,b}>.mult(<::m:::c>)                                    % <::m:::{,b/}c>",
            "<{/,a}>.mult(<c>)                                         % <{,a}/c>",
            "<{/,a}>.mult(</c>)                                        % <{,a}/c>",
            "<{a/,b}>.mult(<c>)                                        % <{a,b}/c>",
            "</{,b}>.mult(<c>)                                         % </{,b/}c>",
            "</>.mult(</c>)                                            % </c>",
            "<>.mult(<::b:::c>)                                        % <::b:::c>",
            // what was a product already: the right's unit, the unit times data it roots, the unit as a whole operand,
            // and a variable under the right's location
            "<>.mult(<c>)                                              % c",
            "<c>.mult(<{,b}>)                                          % <c{,/b}>",
            "<{,b}>.mult(</c>)                                         % <{,b}/c>",
            "<{,b}>.mult(</c/d>)                                       % <{,b}/c/d>",
            "<{,b}/>.mult(<c>)                                         % <{,b}/c>",
            "<{,b}/x>.mult(<c>)                                        % <{,b}/x/c>",
            "<a{,/b}>.mult(<c>)                                        % <a{,/b}/c>",
            "<{,a}>.mult(<::b::>)                                      % <::b:::{,a}>",
            "<{,b}>.mult(<::m::/c>)                                    % <::m:::{,b}/c>",
            "<//h/{,b}>.mult(<c>)                                      % <//h/{,b/}c>",
            "<{,b}>.mult(<?x=1>)                                       % <{,b}?x=1>",
            "<{b,a}>.mult(<c>).as(str::T)                              % '{b,a}/c'",
            // a location's data is absolute and its variable relative, so a sum that holds both branches at the root
            "<::m::/c>.plus(<::m:::b/c>)                               % <{::m::/c,::m:::b/c}>",
            "<//h/c>.plus(<//h:::b/c>)                                 % <{//h/c,//h:::b/c}>",
            "<{/,a}>.mult(<::m:::c>)                                   % <{::m::/c,::m:::a/c}>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheEmptyUriIsTheUnitInABranchToo(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A MACHINE PART THAT STEPS UP IS A WALK from the machine the left stands at (ruling 18, Marko 2026-12-05, and the
     * product's pop, Marko 2026-12-10): {@code ::..} is the anti-machine {@code {-1}::}, whose span pops a label, so
     * {@code ::a::b::} times {@code ::..} is {@code ::a::}, as {@code ::a::b::..} reads, and past the root the traversal
     * reaches the anti-machine. A pop and a push associate, and a route's later hop cannot write an anti-machine.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<::a::b::>.mult(<::..>)                   % <::a::>",
            "<::a::b::>.mult(<::..>).eq(<::a::b::>)    % false",
            "<::a::b::/x>.mult(<::..>)                 % <::a::/x>",
            "<::>.mult(<::..>)                         % <{-1}::>",
            "<::a::>.mult(<::..::..>)                  % <{-1}::>",
            "<::a::>.mult(<::..>).mult(<::..>)         % <{-1}::>",
            "<::a::b::>.mult(<::..>).mult(<::b::>)     % <::a::b::>",
            "<::a::b::>.mult(<::..>.mult(<::b::>))     % <::a::b::>",
            "<::>.mult(<::..>).mult(<::a::>)           % <{-1}::a::>",
            "<::>.mult(<::..>.mult(<::a::>))           % <{-1}::a::>",
            "<//0//1::a::>.mult(<::..>)                % <//0//1>",
            "<//0//1>.mult(<::..>)                     % <ERROR>",
    }, delimiter = '%')
    public void testAMachinePartThatStepsUpIsATraversal(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A URI IS NOOBJ ONLY WHEN NO TERM SURVIVES (Marko, 2026-11-26), its like terms cancelled, not when its terms'
     * points add to zero: a difference of unlike terms is two terms and flows as one uri,
     * as its literal written form does
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b>.minus(<c>)                            % <{a/b,{-1}c}>",
            "<a/b>.minus(<c>).count()                    % 1",
            "<a/b>.minus(<c>).plus(<d>)                  % <{a/b,{-1}c,d}>",
            "<a/b>.plus(<c>.neg())                       % <{a/b,{-1}c}>",
            "{<a/b>,<{-1}c>}.sum()                       % <{a/b,{-1}c}>",
            "<{a/b,{-1}c}>                               % <{a/b,{-1}c}>",
            "<x/{a,{-1}b}/y>.count()                     % 1",
            "<{a,{-1}a}>                                 % noobj",
            "<{a,a{-1}}>                                 % <{2}a>",
            "<{a,{-1}a}>.count()                         % 0",
    }, delimiter = '%')
    public void testAUriIsNoObjOnlyWhenNoTermSurvives(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AT THE ZERO AND THE UNIT AN OPERAND KEEPS ITS VID, as every other answer of the ring's operations does, and as a
     * lst's do: the sum's identity answers the argument's value under this uri's vid, a cancelled sum, an absorbed
     * product and the hole's negation the hole under it, and a product by the unit this uri. The unit, read by its
     * value at a vid or none, answers the argument's value whole on the left, its authority too, under the unit's own
     * vid. A uri made at a vid is written there, so the vids sit under the test's own path
     */
    @Test
    public void testTheZeroKeepsTheOperandsVid() {
        final fURI v = f("/tmp/uri_ring/v");
        final fURI w = f("/tmp/uri_ring/w");
        AbstractMetatronTest.checkEquality(LOG, idem(f("c")).vid(v), Uri.ZERO.vid(v).plus(idem(f("c"))), true);
        AbstractMetatronTest.checkEquality(LOG, Uri.ZERO.vid(v), idem(f("a/b")).vid(v).plus(idem(f("a/b")).neg()), true);
        AbstractMetatronTest.checkEquality(LOG, Uri.ZERO.vid(v), idem(f("a/b")).vid(v).mult(Uri.ZERO), true);
        AbstractMetatronTest.checkEquality(LOG, Uri.ZERO.vid(v), Uri.ZERO.vid(v).neg(), true);
        AbstractMetatronTest.checkEquality(LOG, idem(f("a/b")).vid(v), idem(f("a/b")).vid(v).mult(Uri.ONE), true);
        AbstractMetatronTest.checkEquality(LOG, idem(f("http://h/c")), Uri.ONE.mult(idem(f("http://h/c")).vid(w)), true);
        AbstractMetatronTest.checkEquality(LOG, idem(f("http://h/c")).vid(w), Uri.ONE.vid(w).mult(idem(f("http://h/c"))), true);
        AbstractMetatronTest.checkEquality(LOG, idem(f("a/b")).vid(v), idem(f("a/b")).vid(v).mult(Uri.ONE.vid(w)), true);
    }

    /**
     * A HOLE A SUM HOLDS AS A TERM ADDS NOTHING TO IT, so the ring's operations read the sum without it and never write
     * noobj as a component of a product or a power (Marko, 2026-11-26), called on a value the parser did not make. The
     * unit, a first power and a negation keep the written form, as the rewriter's unit removal and involution leave it, and
     * the negated hole adds nothing to a sum
     */
    @Test
    public void testAHoleHeldAsATermIsReadWithoutIt() {
        AbstractMetatronTest.checkEquality(LOG, idem(f("x/a")), idem(f("x")).mult(uri(f("{a,noobj}"))), true);
        AbstractMetatronTest.checkEquality(LOG, idem(f("a/x")), uri(f("{a,noobj}")).mult(idem(f("x"))), true);
        AbstractMetatronTest.checkEquality(LOG, Uri.ZERO, idem(f("x")).mult(uri(f("{noobj,noobj}"))), true);
        AbstractMetatronTest.checkEquality(LOG, idem(f("a/a")), uri(fURI.Helper.power(f("{a,noobj}"), 2)), true);
        AbstractMetatronTest.checkEquality(LOG, uri(f("{a,noobj}")), uri(fURI.Helper.power(f("{a,noobj}"), 1)), true);
        AbstractMetatronTest.checkEquality(LOG, uri(f("{a,noobj}")), uri(f("{a,noobj}")).mult(Uri.ONE), true);
        AbstractMetatronTest.checkEquality(LOG, uri(f("{a,noobj}")), uri(f("{a,noobj}")).neg().neg(), true);
        AbstractMetatronTest.checkEquality(LOG, Uri.ZERO, uri(f("{a,noobj}")).neg().plus(idem(f("a"))), true);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c.-</                        % [a,b,c]",
            "ab/c.-</                         % [ab,c]",
            "abc.-</                          % [abc]",
            // no lhs: -</abc is split(/abc) applied to nothing, and nothing splits to nothing
            "-</abc                           % noobj",
            "<http://www.com/a/b/c>.-</       % [http:,<>,<www.com>,a,b,c]",
            "<////>.-</                       % [<>]",
            "<////a>.-</                      % [<>,<>,<>,<>,a]",
    }, delimiter = '%')
    public void testSplit(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A URI IS A POLYNOMIAL OF WORDS (Marko, 2026-12-17: "single_polynomial -< a 'sum' of monomials >- single_polynomial"):
     * split expands it into its words, each with its point, and merge collects a stream of uris back into one, their
     * sum, however the stream was grouped. A separator makes merge the product instead, the words joined end to end.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<x/{a,b}>-<                                  % {<x/a>,<x/b>}",
            "{<x/a>,<x/b>}>-                              % <x/{a,b}>",
            "<x/{a,b}>.split().merge()                    % <x/{a,b}>",
            "pq -> <x/{a,b}>;*pq.split().merge()          % <x/{a,b}>",
            "<x/a>.merge()                                % <x/a>",
            "{<x/{a,b}>,<x/c>}>-                          % <x/{a,b,c}>",
            "{<x/{a,b}>,<x/c>}.sum()                      % <x/{a,b,c}>",
            "<x/{{a,b},c}>-<                              % {<x/a>,<x/b>,<x/c>}",
            "{{2}<x/a>,<x/b>}>-                           % <x/{{2}a,b}>",
            "{<x/a>,{-1}<x/a>,<x/b>}>-                    % <x/b>",
            "{<a/b>,<c/d>}.merge(<x>)                     % <a/b/x/c/d>",
    }, delimiter = '%')
    public void testSplitMergePolynomial(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(reason = "the rows dereference *test and *b, values bound by @TestData; the extractor splices @TestData entries newline-joined with no statement separator, so the write-then-read setup cannot be composed into one parseable input")
    @ParameterizedTest
    @TestData({
            "test -> <http://www.marko.com:90/a/b/c?w=abc&x=1&y=2&z=!*test>",
            "b -> 42"})
    @CsvSource(value = {
            "*test.as(rec::T)>>scheme                   % http",
            "*test.as(rec::T)>>authority                % <www.marko.com:90>",
            "*test.as(rec::T)>>host                      % <www.marko.com>",
            "*test.as(rec::T)>>sub                       % <www>",
            "*test.as(rec::T)>>{sub,port}                % {<www>,90}",
            "*test.as(rec::T)>>port                      % 90",
            //"*test.as(rec::T).>>path>-.as(uri::T).prod()          % </a/b/c>",
            "*test.as(rec::T)>>q                         % [w=><abc>,x=>1,y=>2,z=>!*test]",
            "*test.as(rec::T).>>q>>w                     % <abc>",
            "*test.as(rec::T).>>q>>x                     % 1",
            "*test.as(rec::T)>>q>>y                      % 2",
            "*test.as(rec::T).>>q>>z                     % *test",
            "*test.as(rec::T).>>path>>2.*(_)             % 42",
            "*test.as(rec::T)>>path>>1                   % a",
            "*test.as(rec::T)>>path>>{2,3}               % {b,c}",
            "*test.as(rec::T)>>path>>(-1)                % c",
            "*test.as(rec::T)>>path>>{-1,-3}             % {c,a}",
            "*test.as(rec::T)>>path>>{-2,-3}             % {b,a}",
            "*test.as(rec::T)>>path>>{-2,-5}             % b",
            "*test.as(rec::T)>>path>>{-100,100}          % noobj",
            //    "*test.as(rec::T)>>=[q=>none].as?uri<=rec(uri::T)                               % <http://www.marko.com:90/a/b/c>",
            //    "*test.as(rec::T)==[q=>none,_=>_].as?uri<=rec(uri::T)                           % <http://www.marko.com:90/a/b/c>",
            //"*test.as(rec::T)>>=[scheme=>none,q=>none,authority=>none].as?uri<=rec(uri::T)  % a/b/c"
    }, delimiter = '%')
    public void testGet(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE CONVERSE AT RUN TIME IS {@code pow(-1)} (Marko, 2026-11-25): the span a literal's {@code <w>{-1}} realizes, so
     * a computed uri reverses its path the same way, and the bolt-on {@code reverse()} is retired.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c.pow(-1)                   % c/b/a/",
            "aaa/bbb/ccc.pow(-1)              % ccc/bbb/aaa",
            "<http://m.com/a/b/c>.pow(-1)     % <http://m.com/c/b/a>",
            "a.pow(-1)                        % a",
            "a/b.pow(-1)                      % b/a",
            "/a.pow(-1)                       % a/",
            "a/b.reverse()                    % <ERROR>",
    }, delimiter = '%')
    public void testReverse(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A SPAN AFTER THE BRACKETS IS A POWER (Marko, 2026-11-24): {@code <w>{n}} is the path concatenated n times, the
     * unit {@code <>} at zero, and a negative span its converse (ring-theoretic-distributed-structures, Definition 3),
     * which on paths with no host is an involution that reverses a product and distributes over a sum (its Claim 3).
     * It reverses the path alone (Marko, 2026-11-24), so a scheme and a host stay and a uri with a host keeps its root
     * in front, and a parent step the fold keeps has none. A uri retyped onto an exact span, as an answer is when it
     * takes its lhs's ({@code 'a.b'{3}.as(uri::T)}), holds the power the same way. {@code pow(n)} is the span at run
     * time, so {@code {-1}} is {@code pow(-1)} and {@code {n}} is {@code pow(n)}. The brackets mark the locus: the obj's point
     * before them is on the run ({@code c·aⁿ}), a point inside runs with the path ({@code (ca)ⁿ}, span-and-point
     * Theorems 7 and 13), and a converse is no inverse.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // a power: n copies, the unit at zero
            "<a/b/c>{1}                  % a/b/c",
            "<a/b/c>{2}                  % a/b/c/a/b/c",
            "<a/b/c>{0}                  % <>",
            "</a/>{2}                    % /a/a/",
            // the converse: the path reversed, an absolute path's root moved to its far end, and its powers
            "<a/b/c>{-1}                 % c/b/a",
            "</a/b/c>{-1}                % c/b/a/",
            "<a/b/c>{-2}                 % c/b/a/c/b/a",
            "<a/{b,c}>{2}                % <a/{b,c}/a/{b,c}>",
            // the path alone reverses: a scheme and an authority stay, and a host keeps its root in front
            "<http://m.com/a/b/c>{-1}    % <http://m.com/c/b/a>",
            "<http://m.com/c/b/a>{-1}    % <http://m.com/a/b/c>",
            "<http://m.com/a/b/c>{-1}.pow(-1) % <http://m.com/a/b/c>",
            "<http://m.com/a/b/c/>{-1}   % <http://m.com/c/b/a/>",
            "<http://m.com/>{-1}         % <http://m.com/>",
            "<test:a/b/c>{-1}            % <test:c/b/a>",
            // an empty authority is an authority: file:/// keeps its root in front, as a host does
            "<file:///a/b/c>{-1}         % <file:///c/b/a>",
            "<file:///a/b/c/>{-1}        % <file:///c/b/a/>",
            // no converse: a parent step the fold keeps names no step to undo, and a span with no positive counterpart
            "<../a>.count()              % 1",
            "<../a>{-1}                  % <ERROR>",
            "<../a>.pow(-1)              % <ERROR>",
            // pow(n) declares no involution, so no rewrite cancels a pair before it runs: a kept .. has no converse,
            // reversed twice or once
            "<../a>.pow(-1).pow(-1)      % <ERROR>",
            "<a>{-9223372036854775808}   % <ERROR>",
            // the span at run time agrees: pow(n) is {n}, so pow(-1) is the converse
            "a/b/c.pow(-1).pow(-1)       % a/b/c",
            "<a/b/c>{-1}.pow(-1)         % a/b/c",
            "</a/b/c>{-1}.pow(-1)        % /a/b/c",
            "a/b/c.pow(2)                % a/b/c/a/b/c",
            "a/b/c.pow(-1)               % c/b/a",
            "a/b/c.pow(-2)               % c/b/a/c/b/a",
            // the converse reads the value, not the written form (dot segments fold first), and it is additive
            "<a/x/../b/c>{-1}            % c/b/a",
            "<a/x/../b/c>.pow(-1)        % c/b/a",
            "<a/{b/c,d}>{-1}             % <{c/b,d}/a>",
            "<a/{x/../b,c}>{-1}          % <{b,c}/a>",
            "<a/{./b,c}>{-1}             % <{b,c}/a>",
            // a span reads only after the brackets: a bare uri keeps its trailing brace as its point
            "a/b{2}{3}                   % <ERROR>",
            // the converse reverses a product, and it is no inverse
            "<a/b/c/d>{-1}               % d/c/b/a",
            "<c/d>{-1}.mult(<a/b>{-1})   % d/c/b/a",
            "<a/b>.mult(<a/b>{-1})       % a/b/b/a",
            // the locus: the obj's point before the brackets is on the run, a point inside runs with the path
            "{2}<a/b>{-1}                % {2}b/a",
            "{2}<a/b>{2}                 % {2}a/b/a/b",
            "<{2}a/b>{2}                 % <{2}a/b/{2}a/b>",
            "{2}<a/b>{-2}                % {2}b/a/b/a",
            "<{2}a/b>{-2}                % <b/a/b/{4}a>",
            "<a/{2}b>{2}                 % <a/b/a/{4}b>",
            "<a/{2}b>{-1}                % <b/{2}a>",
            "<a/{2}b>{-2}                % <b/a/b/{4}a>",
            // inside the brackets a trailing {n} is still the path's own point
            "<a/b{2}>                    % <a/b{2}>",
            // a span a uri takes from its lhs is its power too, the lhs's point on the run
            "\"a.b\"{3}.as(uri::T)       % <a.b/a.b/a.b>",
            "\"ab\"{3}.as(uri::T)        % ab/ab/ab",
            "{2}\"ab\"{3}.as(uri::T)     % {2}ab/ab/ab",
            "5{3}.tid().eq(5.tid().pow(3)) % true",
            // ... and a span range it takes from its lhs is the sum of its powers, as a quoted uri's range is, while an open
            // one has no finite sum and is refused
            "\"ab\"{1,2}.as(uri::T)      % <ab>{1,2}",
            "{2}\"ab\"{0,1}.as(uri::T)   % {2}<ab>{0,1}",
            "\"ab\"{+}.as(uri::T)        % <ERROR>",
    }, delimiter = '%')
    public void testASpanAfterTheBracketsIsAPower(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A SPAN RANGE AFTER THE BRACKETS IS THE SUM OF ITS POWERS (Marko, 2026-12-15; span-and-point Definition 3):
     * {@code <w>{m,n}} is {@code w^m + ... + w^n}, a branched uri, the sum plus computes, so it splits into its words and
     * each power carries its own power of the point (Corollary 6). The zeroth power is the unit {@code <>}, the sum's empty
     * member, so {@code <rev>{0,2}} is the fURI article's box {@code 1 + rev + rev^2}, and a negative power is the
     * converse's, so a range across zero traversals both ways (Corollary 10). An open range has no finite sum and is refused at
     * the typer's unfold bound for uris, as a lst's is, but for the hole, whose every power but the unit is the hole. A
     * range is bounded by its farthest power, its copies together and its words together, in copies of the uri's own.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the sum of the powers, which -< splits into its words
            "<left>{3,5}                                              % <left/left/left{,/left,/left/left}>",
            "<left>{3,5}.eq(<left>{3}.plus(<left>{4}).plus(<left>{5})) % true",
            "<left>{3,5}.-<                                           % {left/left/left,left/left/left/left,left/left/left/left/left}",
            "<{left,right}>{1,2}                                      % <{left,right}{,/left,/right}>",
            "<{left,right}>{1,2}.-<                                   % {left,left/left,left/right,right,right/left,right/right}",
            "<a>{2,2}                                                 % a/a",
            // each power carries its own power of the point, and the obj's point before the brackets is on the sum
            "<a/{2}b>{1,2}                                            % <a/b{{2},{4}/a/b}>",
            "<a/b{2}>{1,2}.eq(<a/b{2}>.plus(<a/b{2}>{2}))             % true",
            "{2}<a>{1,2}                                              % {2}<a{,/a}>",
            // the zeroth power is the unit, the sum's empty member: the box, and two boxes convolve to the trapezoid
            "<a>{0,0}                                                 % <>",
            "<a>{?}                                                   % <{,a}>",
            "<rev>{0,2}                                               % <{,rev,rev/rev}>",
            "<rev>{0,2}.eq(<>.{0,2}mult(rev).sum())                   % true",
            "<rev>{0,2}.mult(<rev>{0,3}).eq(<>.{0,2}mult(rev).sum().mult(<>.{0,3}mult(rev).sum())) % true",
            "<http://m.com/a>{0,1}                                    % <{,http://m.com/a}>",
            // a negative power is the converse's, so a range across zero traversals both ways
            "<a/b>{-1,1}                                              % <{,a/b,b/a}>",
            "<a/b>{??}                                                % <{,a/b,b/a}>",
            "<a/b>{-?}                                                % <{,b/a}>",
            "<a/b>{-2,-1}.eq(<b/a>.plus(<b/a/b/a>))                   % true",
            "<a/b>{-2,1}.eq(<a/b>{-2}.plus(<a/b>{-1}).plus(<>).plus(<a/b>)) % true",
            "<../a>{0,1}                                              % <{,../a}>",
            "<../a>{-1,1}                                             % <ERROR>",
            // a uri that holds no word has the ring's zero, the hole, for every power but the unit, so an open range of
            // it is finite: the hole, a sum whose terms cancel, and a zero point
            "<noobj>{1,3}                                             % <noobj>",
            "<noobj>{0,3}                                             % <>",
            "<noobj>{+}                                               % <noobj>",
            "<noobj>{*}                                               % <>",
            "<{a,{-1}a}>{+}                                           % <noobj>",
            "<{a,{-1}a}>{0,2}                                         % <>",
            "<{0}a>{2,3}                                              % <noobj>",
            "<{0}a>{0,1}                                              % <>",
            // a span written right after the brackets is the uri's, and one after a dot is the instruction's run
            "<a>{0,1}plus(<b>).eq(<{,a}>.plus(<b>))                   % true",
            "<a>.{0,1}plus(<b>).count()                               % 2",
            "<a>{5,3}                                                 % <ERROR>",
    }, delimiter = '%')
    public void testASpanRangeAfterTheBracketsIsTheSumOfItsPowers(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A SPAN RANGE IS BOUNDED BEFORE ITS POWERS ARE BUILT, by the typer's unfold for uris: its farthest power and the
     * copies of the path its powers hold together, both sides of zero (Typer.Helper.unfolds), then the words their sum
     * expands into, in copies of the uri's own words, as a lst's range is (LstTest). An open side has no farthest power,
     * so it is refused at any bound. A refusal is stated by the copies it names, {@code <BOUND n>}, so a row fails if the
     * bound that refuses it is gone; any other row is checked as it answers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the farthest power, and an open side, which has none
            "<a>{0,101}                     % <BOUND 101>",
            "<a>{-101,-100}                 % <BOUND 101>",
            "<a>{+}                         % <BOUND 9223372036854775807>",
            "<a>{*}                         % <BOUND 9223372036854775807>",
            "<a>{2,}                        % <BOUND 9223372036854775807>",
            "<a>{,2}                        % <BOUND 9223372036854775807>",
            "<a>{-}                         % <BOUND 9223372036854775807>",
            "<a>{**}                        % <BOUND 9223372036854775807>",
            // the copies all the powers hold together
            "<a>{1,13}.-<.count()           % 13",
            "<a>{1,14}                      % <BOUND 105>",
            "<a>{-14,-1}                    % <BOUND 105>",
            // the words their sum expands into, in copies of the uri's own: a branch multiplies them at every power
            "<{a,b}>{1,6}.-<.count()        % 126",
            "<{a,b}>{1,7}                   % <BOUND 127>",
            "<{a,b,c}>{1,4}.-<.count()      % 120",
            "<{a,b,c}>{1,5}                 % <BOUND 121>",
    }, delimiter = '%')
    public void testASpanRangeIsBoundedBeforeItsPowersAreBuilt(final String code, final String expected) {
        final Machine machine = Machine.current();
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Machine.Helper.evalAt(machine, () -> {
            if (!expected.trim().startsWith("<BOUND "))
                AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
            else {
                String refusal;
                try {
                    refusal = Machine.parse(code).apply(noobj()).stream()
                            .map(o -> ObjmtronSerializer.single().write(o)).toList().toString();
                } catch (final Exception e) {
                    refusal = String.valueOf(e.getMessage());
                }
                final String bound = refusal;
                final Pattern copies = Pattern.compile("(?<![0-9])" + expected.trim().substring(
                        "<BOUND ".length(), expected.trim().length() - 1) + " copies unfold past the typer's bound for uri");
                assertTrue(copies.matcher(bound).find(), () -> code + " => " + bound);
            }
            return noobj();
        }), code);
    }

    /**
     * A URI RETYPED ONTO A SPAN HOLDS ITS POWER (Marko, 2026-11-24): retyped onto an exact span, as an answer is when
     * it takes its lhs's, a uri holds its path's power and its tid no span, so the span is raised once though a clone
     * sets its fields twice, and a negative span, which no value literal can carry onto a uri, is its converse.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/b              % 2  % a/b/a/b",
            "a/b/c            % -1 % c/b/a",
            "/a/b             % -1 % b/a/",
            "http://m.com/a/b % -1 % http://m.com/b/a",
            "a/b              % 1  % a/b",
    }, delimiter = '%')
    public void testAUriMadeWithASpanHoldsItsPower(final String path, final long span, final String power) {
        AbstractMetatronTest.checkEquality(LOG, uri(path).tid(URI_TID.s(cInt.of(span))), uri(power), true);
    }

    /**
     * THE CONVERSE OF A LOCATED URI REVERSES ITS DATA ALONE (Marko, 2026-12-10): a route's hops and their machine parts
     * stay where they are, so {@code <//a//b>{-1}} is {@code //a//b} and {@code <//a//b/x/y>{-1}} is
     * {@code //a//b/y/x}, and a machine is a sub-authority (docs/design/furi-location-data.md §3), whose data keeps its
     * root in front as an authority's does ({@code <::a::b::/x/y>{-1}} is {@code ::a::b::/y/x}, never
     * {@code ::a::b::/y/x/}). A variable reverses as the relative data it is, and a parent step in the data still has no
     * converse. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<//a//b/x/y>{-1}                          % <//a//b/y/x>",
            "<//a//b/x/y>{-1}.eq(<//a/y/x/b>)          % false",
            "<//a//b>{-1}                              % <//a//b>",
            "<//a//b>{-1}.eq(<//a/b>)                  % false",
            "<//a//b/x/y/>{-1}                         % <//a//b/y/x/>",
            "<//1//2/c/d>{-1}                          % <//1//2/d/c>",
            "<//0::a:://1::b::/x/y>{-1}                % <//0::a:://1::b::/y/x>",
            "<::a:://1/x/y>{-1}                        % <::a:://1/y/x>",
            "<//a//b/x/{y,z}>{-1}                      % <//a//b/{y,z}/x>",
            "<//a//b/x/y>{-1}.pow(-1)                  % <//a//b/x/y>",
            "<//a//b/x/y>.mult(<//a//b/x/y>{-1})       % <//a//b//a//b/x/y/y/x>",
            "<::a::b::/x/y>{-1}                        % <::a::b::/y/x>",
            "<::a::b::/x/y>{-1}.eq(<::a::b::/y/x/>)    % false",
            "<::a::b::/x/y/>{-1}                       % <::a::b::/y/x/>",
            "<::a::b::/x/y>{-1}.pow(-1)                % <::a::b::/x/y>",
            "<~::c::/x/y>{-1}                          % <~::c::/y/x>",
            "<::a::proc/x/y>{-1}                       % <::a::proc/y/x>",
            "<::a::/{x/y,z}>{-1}                       % <::a::/{y/x,z}>",
            "<::a:::x/y>{-1}                           % <::a:::y/x>",
            "<//0:::c/d>{-1}                           % <//0:::d/c>",
            "<::a::b::>{-1}                            % <::a::b::>",
            "<::a::/x>{-1}                             % <::a::/x>",
            "<::a::/x/../y/z>{-1}                      % <::a::/z/y>",
            "<//a//b/../x>{-1}                         % <ERROR>",
            // what reversed as it should already: an authority, a machine on a host, and data with no location
            "<//a::m::/x/y>{-1}                        % <//a::m::/y/x>",
            "<//a/x/y>{-1}                             % <//a/y/x>",
            "</x/y>{-1}                                % <y/x/>",
            "<x/y>{-1}                                 % <y/x>",
    }, delimiter = '%')
    public void testTheConverseOfALocatedUriReversesItsDataAlone(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * CONV IS THE SPAN {@code {-1}} AT RUN TIME (Marko, 2026-12-10: {@code .conv()} and {@code {-1}} are equivalent):
     * {@code conv()}, {@code pow(-1)} and a literal's {@code {-1}} are one algorithm, the power -1
     * ({@link fURI.Helper#power}), on every kind of uri, plain, rooted, hosted, routed, located on a machine and branched.
     * Each row: a uri.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c", "a", "/a/b/c", "/a/b/c/", "a/b{2}", "{2}a/b", "http://m.com/a/b/c", "http://m.com/c/b/a/",
            "file:///a/b/c", "test:a/b/c", "//a/x/y", "//a//b/x/y", "//a//b", "//1//2/c/d/", "//0::a:://1::b::/x/y",
            "::a::b::/x/y", "::a::b::/x/y/", "//a::m::/x/y", "~::c::/x/y", "::a:::x/y", "//0:::c/d", "::a::proc/x/y",
            "::a::b::", "a/{b/c,d}", "{a/b,c}", "/a/{b,c}/d", "//h/{x,y/z}", "::a::/{x/y,z}", "//a//b/x/{y,z}",
            "{a,noobj}", "noobj",
    }, delimiter = '%')
    public void testConvIsTheSpanMinusOne(final String furi) {
        AbstractMetatronTest.checkCodeParseApply(LOG, "<" + furi + ">.conv()", "<" + furi + ">{-1}");
        AbstractMetatronTest.checkCodeParseApply(LOG, "<" + furi + ">.pow(-1)", "<" + furi + ">{-1}");
    }

    /**
     * CONV KEEPS WHAT {@code {-1}} KEEPS: the obj's point before the brackets is on the run, and a parent step in the
     * data has no converse either way.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{2}<a/b>.conv()                           % {2}<a/b>{-1}",
            "{2}<::a::/x/y>.conv()                     % {2}<::a::/y/x>",
            "<../a>.conv()                             % <ERROR>",
            "<//a//b/x/y>.conv()                       % <//a//b/y/x>",
            "<//a//b/x/y>.conv().eq(<//a/y/x/b//>)     % false",
            "<//a//b/x/y>.conv().conv()                % <//a//b/x/y>",
            // a factored sum whose branch holds a word of two segments reverses each term whole, where the raw path's
            // reversal flipped the factors and left the word as it was (<mars/{earth,{-1}mars/earth}>)
            "<{earth,{-1}mars/earth}>.mult(mars).conv()               % <mars/earth{,{-1}/mars}>",
            "<{earth,{-1}mars/earth}>.mult(mars).conv().eq(<{earth,{-1}mars/earth}>.mult(mars).pow(-1)) % true",
    }, delimiter = '%')
    public void testConvKeepsWhatTheSpanKeeps(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "ab/cd.has('ab.*')                                                             % ab/cd",
            "ab/cd.has('bb')                                                               % noobj",
            "{abc/d,aaa}.has('a\\.')                                                       %  noobj",
            "{abc3d,aaa}.has('a.*')                                                        % {abc3d,aaa}",
            "{abc3d,aaa}.has('a(b)?(a|c).?')                                               % {abc3d,aaa}",
            "{abc3d,aaa}.has('b.*')                                                        % {abc3d}",
            "{abc3d,aaa}.has('c.*')                                                        % {abc3d}",
            "{abc3d,aaa}.has('d.*')                                                        % abc3d",
            "{abc3d,aaa}.has('d.?')                                                        % abc3d",
            "{abc3d,aaa}.has('e.*')                                                        % noobj"
            // "{'abc3d','aaa'}.where(not(has('e.')))                                          % {\"abc3d\",\"aaa\"}",
            // "{'abc3d','aaa'}.where(has('e.'))                                               % noobj",
    }, delimiter = '%')
    public void testHasInst(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "[path=>[x],q=>[a=>{b,c}]].as(uri::T)                     % <x?a=b;c>",
            "[path=>[x],q=>[a=>{2}b]].as(uri::T)                      % <x?a=b&a=b>",
            "[path=>[x],q=>[a=>[c,b]]].as(uri::T)                     % <x?a=[c,b]>",
            "<x?a=1;2>.select([q=>[a=>_]])                            % <x?a=1;2>",
            "<x?a=b;c>.select([q=>[a=>_]])                            % <x?a=b;c>",
            "<x?a=[1,2];[1,2]>.as(rec::T)>>q                          % [a=>{2}[1,2]]",
            "<x?a={2}[1,2]>.as(rec::T).as(uri::T)                     % <x?a=[1,2]&a=[1,2]>",
            "<x?a=b;{-1}b>.eq(x)                                      % true",
            "<x?a=b;c>.as(rec::T)>>q.eq([a=>{c,b}])                   % true",
            "<x?a=b;a>.as(rec::T)>>q                                  % [a=>{a,b}]",
            "<x?a=b&a=c>.as(rec::T)>>q                                % [a=>b].plus([a=>c])",
            "<x?a=b;b>.as(rec::T)>>q                                  % [a=>{2}b]",
            "<x?a=b;c>.eq(<x?a=c&a=b>)                                % true",
            "<x?a=b;b>.eq(<x?a={2}b>)                                 % true",
            "<x?a=b;b>.eq(<x?a=b{2}>)                                 % false",
            "<x?a=[b,c]>.eq(<x?a=[c,b]>)                              % false",
            "<x?a=b;c>.eq(<x?a=[b,c]>)                                % false",
            "<x?a=c;b&k=[2,1]>.as(rec::T).as(uri::T)                  % <x?a=b&a=c&k=[2,1]>",
            "<x?a=b&a=b>.as(rec::T).as(uri::T)                        % <x?a={2}b>",
            "<x?a=1;2>.as(rec::T)>>q                                  % [a=>{1,2}]",
            "<a://b.com:123/c/d?x=1&y=2>                               % <a://b.com:123/c/d?x=1&y=2>",
            "<a://b.com:123/c/d?x=1&y=2>.as(rec::T)>>scheme            % a",
            "<a://b.com:123/c/d?x=1&y=2>.scheme(abc)                   % <abc://b.com:123/c/d?x=1&y=2>",
            "<a://b.com:123/c/d?x=1&y=2>.as(rec::T)>>port              % 123",
            "<a://b.com:123/c/d?x=1&y=2>.port(666)                     % <a://b.com:666/c/d?x=1&y=2>",
            "<a://b.com:123/c/d?x=1&y=2>.as(rec::T)>>host              % <b.com>",
            "<a://b.com:123/c/d?x=1&y=2>.host(<abc.org>)               % <a://abc.org:123/c/d?x=1&y=2>",
            // an empty authority's host is the empty uri in both views; a path with no authority has none
            "<file:///a/b>.as(rec::T)>>host                            % <>",
            "<file:///a/b>.host()                                      % <>",
            "<a/b>.host()                                              % noobj",
            "<a://b.com:123/c/d?x=1&y=2>.as(rec::T)>>q                 % [x=>1,y=>2]",
            "{23,56}<a://b.com:123/c/d?x=1&y=2>.as(rec::T)>>q          % {23,56}[x=>1,y=>2]",
            // "<a://b.com:123/c/d?x=1&y=2>.query(x=3)                 % <a://b.com:123/c/d?x=3&y=2>",
    }, delimiter = '%')
    public void testAsRec(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "<x?a=b%3Bc>.as(rec::T)>>q             | [a=>'b;c']",
            "<x?a=b%3Bc>.as(rec::T).as(uri::T)     | <x?a=b%3Bc>",
            "<x?a='b;c'>.as(rec::T)>>q             | [a=>'b;c']"
    })
    public void testQuerySeparator(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<1>                                                        % <1>",
            "<1>.as(int::T)                                             % int::1",
            "<3>.as(int::T).plus(<6>.as(int::T))                        % int::9",
            "<3a>.as(int::T)                                            % <ERROR>",
    }, delimiter = '%')
    public void testAsInt(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c.count()                                              % 1",
            "a.count()                                                  % 1",
            "/a/b.count()                                               % 1",
            //  "<http://example.com/a/b/c>.count()                         % 6",
    }, delimiter = '%')
    public void testCount(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b.eq(a/b)                                                % true",
            "a/b.eq(b/a)                                                % false",
            "/a/b.eq(a/b)                                               % false",
            "<http://a.com>.eq(<http://a.com>)                          % true",
    }, delimiter = '%')
    public void testEquality(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Test
    public void testHasTemplates() {
        // Templates contain ${...} expressions
        assertTrue(uri("http://example.com/${user}").uriValue().hasTemplates());
        assertTrue(uri("/api/${version}/users").uriValue().hasTemplates());
        assertTrue(uri("http://blah.com:${+10}").uriValue().hasTemplates());

        // Non-templates
        assertFalse(uri("http://example.com/static").uriValue().hasTemplates());
        assertFalse(uri("/api/v1/users").uriValue().hasTemplates());

        // fURI coefficients are NOT templates
        assertFalse(uri("/path{?}").uriValue().hasTemplates());  // {?} = maybe coefficient
        assertFalse(uri("/path{+}").uriValue().hasTemplates());  // {+} = some coefficient
        assertFalse(uri("/path{*}").uriValue().hasTemplates());  // {*} = maybe some coefficient
    }

    @Test
    public void testTemplateExtraction() {
        // Extract template expressions with component locations
        final var templates = uri("http://example.com:${+10}/${user}").uriValue().templates();
        assertEquals(2, templates.size());

        // First template is in PORT component
        assertEquals(fURI.Component.PORT, templates.get(0).get0());
        assertEquals("+10", templates.get(0).get1());

        // Second template is in PATH component
        assertEquals(fURI.Component.PATH, templates.get(1).get0());
        assertEquals("user", templates.get(1).get1());
    }

    /**
     * Test URI template expansion with ${expr} syntax.
     * Format: lhs_value.template_uri % expected_result
     * <p>
     * Examples:
     * - 70.<http://blah.com:${+10}> → evaluates ${+10} as 70.plus(10) = 80, coerced to int for PORT
     * - rec(user:alice).<http://example.com/${user}> → evaluates ${user} as rec.apply(uri("user")) = "alice"
     * - 5.<http://api.com/${*2}/data> → evaluates ${*2} as 5.mult(2) = 10
     */
    @ParameterizedTest
    @CsvSource(value = {
            // PORT component - must coerce to integer
            "a.-<[<${_}://${_}:${10}/${_}/${_}>]                                         % [<a://a:10/a/a>]",
            //  "a.-<[<${_}://${_}.${_}:${10}/${_}/${_}>]                                         % [<a://a.a:10/a/a>]",
            "70-<[<http://blah.com:${plus(10)}>]                                         % [<http://blah.com:80>]",
            "70.map(<http://blah.com:${plus(10)}>)                                       % <http://blah.com:80>",
            "100.map(<http://api.com:${minus(20)}>)                                      % <http://api.com:80>",

            // PATH component - toString coercion
            "5.map(<http://example.com/${mult(2)}/data>)                                  % <http://example.com/10/data>",
            "10.map(<http://api.com/v${plus(1)}/users>)                                   % <http://api.com/v11/users>",

            "[user=>alice].map(<http://example.com/${>>user}/s{2}>)                       % <http://example.com/alice/s/s>",
            "[user=>alice].map(<http://example.com/${>>user}/s{2}/z>)                     % <http://example.com/alice/s/s/z>",
            "[user=>alice].map(<http://example.com/${>>user}{2}>)                         % <http://example.com/alice/alice>",
            // a brace right after a templated host or hop is the uri's point, kept by the expansion, while a brace that
            // is a hop's whole name names it, and one before the data's first atom is that atom's point
            "[h=>ginger].map(<//${>>h}{2}>)                                               % <//ginger{2}>",
            "[h=>ginger].map(<//a//${>>h}{2}>)                                            % <//a//ginger{2}>",
            "[h=>ginger].map(<//${>>h}//{2}>)                                             % <//ginger//2>",
            "[x=>b].map(<{2}a/${>>x}>)                                                    % <{2}a/b>",
            // a template inside the brackets computes entries: a lst's members, or one entry, or an entry's text
            "5.map(<lst[${[int,int]}]>)                                                   % <lst[int,int]>",
            "[x=>[int,str]].map(<lst[${>>x}]>)                                            % <lst[int,str]>",
            "[x=>int].map(<lst[${>>x},str]>)                                              % <lst[int,str]>",
            "[t=>int].map(<lst[{2}${>>t}]>)                                               % <lst[{2}int]>",
            "[x=>[int,str]].map(<lst[{2}${>>x}]>)                                         % <ERROR>",
            // the computed entries are cut as the bracket's text is read, and none left is the bracket of no entries
            "[x=>\"int,str\"].map(<lst[${>>x}]>)                                          % <lst[int,str]>",
            "[x=>[\"a,b\",c]].map(<lst[${>>x}]>)                                          % <lst[a,b,c]>",
            "5.map(<lst[${[,]}]>)                                                         % <lst[,]>",
            // a template after the path is the path's, where a lst is its segments
            "5.map(<lst/${[int,int]}>)                                                    % <lst/int/int>",
            // Variable reference in PATH
            "[user=>alice].map(<http://example.com/${>>user}>)                             % <http://example.com/alice>",
            "[user=>alice].map(<http://example.com/${user}>)                               % <http://example.com/user>",
            "[id=>42].map(<http://api.com/users/${>>id}>)                                  % <http://api.com/users/42>",
            "[id=>42].map(<http://api.com/users/${id}>)                                    % <http://api.com/users/id>",
            // TODO: QUERY component templates need more parser work
            // The mParser needs to be updated to handle ${...} in query strings
            // "70.map(<http://api.com/search?${[q=>hello,lang=>en]}>                      % <http://api.com/search?q=hello&lang=en>",
            // "[x=>10,y=>20].map(<http://map.com/point?${x}>                              % <http://map.com/point?x=10>",

            // Multiple templates in same URI
            "5.map(<http://example.com:${plus(75)}/${mult(10)}>)                           % <http://example.com:80/50>",

            // Non-template URIs pass through unchanged
            "anything.map(<http://example.com/static>)                                   % <http://example.com/static>",
            "42.map(</api/v1/users>)                                                     % </api/v1/users>"
    }, delimiter = '%')
    public void testTemplateExpansion(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<http://dev.local:8080/v1/search?q=metatron&debug=true>as(rec::T)>>=[host=><prod.net>,port=>443,path=>[api,v2],q=>[debug=>false]].as(uri::T)    % <http://prod.net:443/api/v2?q=metatron&debug=false>",
            "<http://api.local/v1/user/marko?auth=true&debug=true>.as(rec::T)>>=[path=>-<[>>0,>>1,profile,>>3],q=>[debug=>false]].as(uri::T)                 % <http://api.local/v1/profile/marko?debug=false&auth=true>",
            "<http://api.local/v1/user/marko?auth=true&debug=true>.as(rec::T)>>=[path=>-<[>>0,>>1,profile,>>3],q=>[auth=>xyz,debug=>false]].as(uri::T)       % <http://api.local/v1/profile/marko?debug=false&auth=xyz>",
            "<http://api.local/v1/user/marko?auth=true&debug=true>.as(rec::T)>>=[path=>-<[>>0,>>1,profile,>>3],q=>[auth=>none,debug=>false]].as(uri::T)      % <http://api.local/v1/profile/marko?debug=false>"
    }, delimiter = '%', quoteCharacter = '~')
    public void testSelect(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE SEGMENT-WISE SELECT (Marko, 2026-12-10), {@code select?uri<=uri[lst]}: a lst of slots acts on a uri's data
     * segment by segment, beside the projection through a rec above. The location and the query ride along, the
     * positions present in both survive, a branched position is one uri that keeps its point coefficient, a match keeps what a
     * position shares with its pattern (the slot-level Hadamard product, points multiplied), dots fold first, a run of
     * {@code _} covers positions, and code may answer an int, which is a segment. Each row: the expression % its answer.
     * The rows number Marko's behaviors; an answer whose literal written form is no canonical sum is computed (#13d's
     * {@code </flybys/{1,2}>} reads {@code {1,2}} as a range point, and #28's {@code <{a/x,c/x}>} factors to
     * {@code <{a,c}/x>}), and #28's operand is a uri sum, {@code <{a/b,c/d/e}>}, where a bare brace is a stream.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // slots
            "a/b/c ==[_,_,_]                                        % a/b/c",                               // 1
            "a/b/c ==[_,x,_]                                        % a/x/c",                               // 2
            "a/b/c ==[_,<>,_]                                       % a/c",                                 // 3
            "a/b/c ==[<>,<>,<>]                                     % <>",                                  // 4
            "a/b/c ==[_,mult(x),_]                                  % a/b/x/c",                             // 5
            "a/b/c ==[_,x/y,_]                                      % a/x/y/c",                             // 6
            "a/b/c ==[_,map(x/y).pow(-1),_]                         % a/y/x/c",                             // 7
            "a/b/c ==[_,{x,y},_]                                    % <a/{x,y}/c>",                         // 8
            "a/b/c ==[_,plus(x),_]                                  % <a/{b,x}/c>",                         // 9
            "a/b/c ==[_,noobj,_]                                    % <noobj>",                             // 10
            "a/b/c ==[_,?(b),_]                                     % a/b/c",                               // 11
            "a/b/c ==[_,?(x),_]                                     % <noobj>",                             // 12
            "a/b/c ==[_,count(),_]                                  % <a/1/c>",                             // 13
            "/flybys/1 ==[_,plus(1)]                                % /flybys/2",                           // 13b
            "/flybys/1 ==[_,plus(<1>)]                              % </flybys/{2}1>",                      // 13c
            "/flybys/1 ==[_,plus(<2>)]                              % </flybys/1>.plus(</flybys/2>)",       // 13d
            // the location rides along
            "/a/b/c ==[_,<>,_]                                      % /a/c",                                // 14
            "/a/b/c ==[<>,<>,<>]                                    % /",                                   // 15
            "<//jupiter//io::lander::/quakes/today> ==[_,yesterday] % <//jupiter//io::lander::/quakes/yesterday>", // 16
            "<http://h/a/b> ==[<>,_]                                % <http://h/b>",                        // 17
            "<ws://jupiter.local:8555::juno::/flybys/1> ==[_,2]     % <ws://jupiter.local:8555::juno::/flybys/2>", // 18
            // length: the positions present in both survive
            "a/b/c ==[_,_]                                          % a/b",                                 // 19
            "a/b ==[_,_,x]                                          % a/b",                                 // 20
            "/bodies/jupiter/moons/io ==[{*}_]                      % /bodies/jupiter/moons/io",            // 21
            "/bodies/jupiter/moons/io ==[{2}_,<>,_]                 % /bodies/jupiter/io",                  // 22
            "/bodies/jupiter/moons/io ==[{*}_,mult(radius)]         % /bodies/jupiter/moons/io/radius",     // 23
            "<> ==[_,x]                                             % <>",                                  // 24
            // a branched position is one uri that keeps its point coefficient
            "<a/{b,d}/c> ==[_,x,_]                                  % <a/x/{2}c>",                          // 25
            "<a/{b,d}/c> ==[_,<>,_]                                 % <a/{2}c>",                            // 26
            "<a/{b,d}/..> ==[_]                                     % <{2}a>",                              // 26, its dots
            "<a/{b,d}/c> ==[_,?(b),_]                               % a/b/c",                               // 27
            "<{a/b,c/d/e}> ==[_,x]                                  % <a/x>.plus(<c/x>)",                   // 28
            "</a/b>.plus(</c/d/e>).select([_,x])                    % </a/b>.select([_,x]).plus(</c/d/e>.select([_,x]))", // 29
            // coefficients
            "<a/b/{3}c> ==[x,_,_]                                   % <x/b/{3}c>",                          // 30
            "a/b/c ==[_,<{2}x>,_]                                   % <a/x/{2}c>",                          // 31
            "<a/b>{2} ==[_,_,x,_]                                   % a/b/x/b",                             // 32
            "<a/b/c?k=v> ==[_,_,x]                                  % <a/b/x?k=v>",                         // 33
            "<stations/+/temp:A> ==[_,_,heat]                       % <stations/+/heat>",                   // 34
            "<a/b/c{-1}> ==[_,?(b),_]                               % <a/b/c{-1}>",                         // 35
            // patterns and dots
            "</bodies/+/moons/+> ==[_,?(jupiter),_,_]               % </bodies/jupiter/moons/+>",           // 36
            "<a/#/c> ==[_,?(b),_]                                   % a/b/c",                               // 37
            // a # met by a + match narrows to the +, the meet's (Marko, 2026-12-24: wildcards are never literals)
            "<a/#/c> ==[_,?(<+>),_]                                 % <a/+/c>",                             // 37
            "a/b/c ==[_,+,_]                                        % <a/+/c>",                             // 38
            "<a/b/..> ==[x]                                         % x",                                   // 39
            // the laws
            "<noobj> ==[_,x]                                        % <noobj>",                             // 40
            "<a/b/c>.select([_,<>,_]).select([_,x])                 % a/x",                                 // 41, re-indexed
            "<a/b/c>.select([x,_,_]).select([_,_,y])                % <a/b/c>.select([x,_,y])",             // 41, composed
            "<a/b>.mult(<c/d>).select([_,x].mult([y,_]))            % <a/b>.select([_,x]).mult(<c/d>.select([y,_]))", // 42
            "<a/b/c>.select([x,_,<>]).pow(-1)                       % b/x",                                 // 43
            "<c/b/a>.select([<>,_,x])                               % b/x",                                 // 43
            "a/b/c ==[?(a),?(b),?(c)]                               % a/b/c",                               // 44
            "a/b/c ==[?(a),?(x),?(c)]                               % <noobj>",                             // 44
            // the article's
            "/bodies/jupiter/moons/io ==[_,_,_,europa]              % /bodies/jupiter/moons/europa",        // 45
            "/bodies/jupiter/moons/io ==[_,saturn,_,titan]          % /bodies/saturn/moons/titan",          // 46
            "/bodies/jupiter/moons/io ==[_,?(mars),_,_]             % <noobj>",                             // 47
            "</bodies/jupiter/moons/{io,europa}> ==[_,_,_,?(io)]    % /bodies/jupiter/moons/io",            // 48
            // a sum of masks selects as its words do, and the projection through a rec is still the other select
            "<a/b/c>.select([_,x,_].plus([_,y,_]))                  % <a/{x,y}/c>",
            "<a/b/c>.select([x,_].plus([_,y]))                      % <x/b>.plus(<a/y>)",
            // any lst is a mask (Marko, 2026-12-11): a sum of words written as it prints, and values that print as segments
            "<a/b/c> ==[{[x,_],[_,y]}]                              % <x/b>.plus(<a/y>)",
            "a/b/c ==[1,_,3]                                        % <1/b/3>",
            "<{noobj,noobj}> ==[x]                                  % <a>.zero()",
            "a/b/c ==['x',_,_]                                      % <x/b/c>",
            "a/b/c ==['',_,_]                                       % <b/c>",
            "a/b/c ==[_,1.5,_]                                      % <a/1.5/c>",
            // AlgebraTool's first mask for the action: a replacement, then a brace that sums code, a match and a deletion
            "</a/b> ==[e,{plus(<f>),?(<b>),<>}]                     % </e/b>.plus(</e/f>).plus(</e/b>).plus(</e>)",
            "</c/d> ==[e,{plus(<f>),?(<b>),<>}]                     % </e/d>.plus(</e/f>).plus(</e>)",
            // and its second: a run keeps every position a first mask answered, where a keep of one position cuts
            "</e/f/h> ==[g,{*}_]                                    % </g/f/h>",
            "</e/f/h> ==[g,_]                                       % </g/f>",
            "<a/b/c>.select([path=>_])                              % a/b/c",
            // what a slot cannot answer: a segment that reads as no int, a location, a lst
            "/flybys/b ==[_,plus(1)]                                % <ERROR>",
            "a/b/c ==[_,<//h/x>,_]                                  % <ERROR>",
            "a/b/c ==[_,map([x]),_]                                 % <ERROR>",
    }, delimiter = '%')
    public void testASelectActsOnTheDataSegmentBySegment(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE SELECT'S NEGATIVE CONTROLS: each row is an answer the select must not give, the one a reading Marko ruled
     * out would give. A brace position keeps its point coefficient (lst's select answers {@code [a,x,c]}), a match narrows a pattern
     * and never only filters it, the root rides along, {@code plus(1)} reads an int where {@code plus(<1>)} reads a uri,
     * and the product keeps a sign; a span on {@code _} is a run of positions, never the power lst's slots read
     * ({@code [{2}_,<>,_]} as {@code [_,<>,_]}). Each row: the expression % the answer it is not.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/{b,d}/c> ==[_,x,_]                     % a/x/c",
            "</bodies/+/moons/+> ==[_,?(jupiter),_,_]  % </bodies/+/moons/+>",
            "/a/b/c ==[<>,<>,<>]                       % <>",
            "/flybys/1 ==[_,plus(1)]                   % </flybys/1{2}>",
            "<a/b/{-1}c> ==[_,?(b),_]                  % a/b/c",
            "/bodies/jupiter/moons/io ==[{2}_,<>,_]    % /bodies/moons",
    }, delimiter = '%')
    public void testASelectAnswersNoReadingMarkoRuledOut(final String code, final String not) {
        AbstractMetatronTest.checkEquality(
                LOG, ObjmtronSerializer.parse(not).apply(), ObjmtronSerializer.parse(code).apply(), false);
    }

    /**
     * THE SHUFFLE PRODUCT (Marko, 2026-12-11): every interleaving of two uris' data, each keeping the order of its own
     * segments, summed, at one place: a side at no place (none, or the root alone) takes the other's (a route rides
     * along), the root and the branch marker are kept if either has one, and two places (two schemes, hosts, ports,
     * machines or queries) interleave nothing. The root is no part of a place, so the grouping never decides the zero,
     * and each word is written from the term whose place it takes, so a variable stays relative. Two routes with no
     * data interleave their hops (Marko, 2026-12-23), each word the last component its term defines, while a route and
     * data, two components, interleave nothing, and so do two machines, a stack. It is bilinear (a sum shuffles term
     * by term, a sign or a point coefficient scales, the hole absorbs), commutative and associative, and {@code <>} is its one. Dot
     * segments fold first; a dot left after the fold is no letter, and is refused. Each row: the expression % its
     * answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a>.shuffle(<b>)                  % <a/b>.plus(<b/a>)",
            "<a/b>.shuffle(<c>)                % <a/b/c>.plus(<a/c/b>).plus(<c/a/b>)",
            "<a/b>.shuffle(<c/d>)              % <a/b/c/d>.plus(<a/c/b/d>).plus(<a/c/d/b>).plus(<c/a/b/d>).plus(<c/a/d/b>).plus(<c/d/a/b>)",
            "<a>.shuffle(<a>)                  % <a/a>.plus(<a/a>)",
            "<a/b>.shuffle(<c>)                % <c>.shuffle(<a/b>)",
            "<a>.shuffle(<b>).shuffle(<c>)     % <a>.shuffle(<b>.shuffle(<c>))",
            "</a/b>.shuffle(<>)                % </a/b>",
            "<>.shuffle(</a/b>)                % </a/b>",
            // the data interleaves at one place: a bare side takes the other's, the root kept if either has one, and two
            // places interleave nothing (Marko, 2026-12-11)
            "</a>.shuffle(<b>)                 % </a/b>.plus(</b/a>)",
            "<b>.shuffle(</a>)                 % </a/b>.plus(</b/a>)",
            "<//jupiter//io::lander::/quakes>.shuffle(<today>) % <//jupiter//io::lander::/quakes/today>.plus(<//jupiter//io::lander::/today/quakes>)",
            "<//0/a>.shuffle(<//0/b>)          % <//0/a/b>.plus(<//0/b/a>)",
            "<//0/a>.shuffle(<//1/b>)          % <a>.zero()",
            "<a/>.shuffle(<b>)                 % <a/b/>.plus(<b/a/>)",
            "<a?q=1>.shuffle(<b>)              % <a/b?q=1>.plus(<b/a?q=1>)",
            "<a?q=1>.shuffle(<b?q=2>)          % <a>.zero()",
            "<fs:a>.shuffle(<http://h/b>)      % <a>.zero()",
            "<::a::/x>.shuffle(<::b::/y>)      % <a>.zero()",
            "<//h:1/a>.shuffle(<//h/b>)        % <a>.zero()",
            "<//0/a>.plus(<b>).shuffle(<//1/c>) % <//1/b/c>.plus(<//1/c/b>)",
            // the root is no part of a place, and the grouping never decides the zero
            "<//0::m::>.shuffle(<//0::m::/b>)  % <//0::m::/b>",
            "<a?q=1>.shuffle(<b?q=1>).shuffle(</c>) % <a?q=1>.shuffle(<b?q=1>.shuffle(</c>))",
            // two routes with no data interleave their hops (Marko, 2026-12-23), as two words of hosts, at one place
            "<//a>.shuffle(<//b>)              % <//a//b>.plus(<//b//a>)",
            "<//a>.shuffle(<//b>)              % <//b//a>.plus(<//a//b>)",
            "<//a//b>.shuffle(<//c//d>)        % <//a//b//c//d>.plus(<//a//c//b//d>).plus(<//a//c//d//b>).plus(<//c//a//b//d>).plus(<//c//a//d//b>).plus(<//c//d//a//b>)",
            "<//a>.shuffle(<//a>)              % <//a//a>.plus(<//a//a>)",
            "<//a//b>.shuffle(<//c>)           % <//c>.shuffle(<//a//b>)",
            "<//a>.shuffle(<//b>).shuffle(<//c>) % <//a>.shuffle(<//b>.shuffle(<//c>))",
            "<//a//b>.shuffle(<>)              % <//a//b>",
            "<>.shuffle(<//a//b>)              % <//a//b>",
            // a route's own root is kept; a lone root is at no place and follows no hop, as //a/ reads //a
            "<//a//c/>.shuffle(<//b>)          % <//a//c//b/>.plus(<//a//b//c/>).plus(<//b//a//c/>)",
            "</>.shuffle(<//a//b>)             % <//a//b>",
            "</>.shuffle(<//a>)                % <//a>",
            "</>.shuffle(<//a>).shuffle(<//b//c>) % </>.shuffle(<//a>.shuffle(<//b//c>))",
            "<//a?q=1>.shuffle(<//b>)          % <//a//b?q=1>.plus(<//b//a?q=1>)",
            "<//a?q=1>.shuffle(<//b?q=2>)      % <a>.zero()",
            "<//a::m:://b>.shuffle(<//c>)      % <//a::m:://b//c>.plus(<//a::m:://c//b>).plus(<//c//a::m:://b>)",
            // a named host is a hop, with or without a scheme; the scheme is the rest of a route, a bare side taking it
            "<ws://localhost>.shuffle(<ws://www.com>) % <ws://localhost//www.com>.plus(<ws://www.com//localhost>)",
            "<//localhost>.shuffle(<//www.com>) % <//localhost//www.com>.plus(<//www.com//localhost>)",
            "<ws://localhost>.shuffle(<//www.com>) % <ws://localhost//www.com>.plus(<ws://www.com//localhost>)",
            "<ws://localhost//www.com>.shuffle(<//a.org>) % <ws://localhost//www.com//a.org>.plus(<ws://localhost//a.org//www.com>).plus(<ws://a.org//localhost//www.com>)",
            "<ws://localhost>.shuffle(<http://www.com>) % <a>.zero()",
            "<ws://localhost//www.com>.shuffle(<ws://localhost/a>) % <a>.zero()",
            // what a route leads from without a host, an empty authority or a machine part, is its place
            "<file:////a>.shuffle(<>)          % <file:////a>",
            "<file:////a>.shuffle(<file:////b>) % <file:////a//b>.plus(<file:////b//a>)",
            "<::p:://a>.shuffle(<//b>)         % <::p:://a//b>.plus(<::p:://b//a>)",
            "<::p:://a>.shuffle(<~::p:://b>)   % <a>.zero()",
            // a route and data are two components, so they interleave nothing: //a with itself is //a//a twice, so
            // //a with //a/b can be no term, or the ring would not associate
            "<//0>.shuffle(<//0/b>)            % <a>.zero()",
            "<a>.shuffle(<//b>)                % <a>.zero()",
            "<a>.shuffle(<//b>).shuffle(<//c>) % <a>.shuffle(<//b>.shuffle(<//c>))",
            "<//0>.shuffle(<c>).shuffle(<//0/b>) % <//0>.shuffle(<c>.shuffle(<//0/b>))",
            // machines are a stack, which no interleaving keeps (Marko, 2026-12-23): two machines interleave nothing
            "<::a::>.shuffle(<::b::>)          % <a>.zero()",
            "<//h::a::>.shuffle(<//h::b::>)    % <a>.zero()",
            "<//a>.shuffle(<//h::b::>)         % <a>.zero()",
            "*uri?decq.>>theory/shuffle_ring.verify(carrier=>[uri::T],sample=>[[<//a>,<//b//c/>,<d>,</>]]) % true",
            // a word is written from the term whose place it takes: a variable stays relative, a route keeps its marker
            "<a>.mult(<//1>).shuffle(<>)       % <//1:::a>",
            "<::m:::b>.shuffle(<>)             % <::m:::b>",
            "<a>.mult(<//1>).shuffle(<b>.mult(<//1>)) % <a/b>.mult(<//1>).plus(<b/a>.mult(<//1>))",
            "<//0//1/>.shuffle(<>)             % <//0//1/>",
            // the hole absorbs on either side, a sum of holes too, and a point coefficient on either side rides, as mult's does
            "<a>.zero().shuffle(<a>)           % <a>.zero()",
            "<{noobj,noobj}>.shuffle(<a>)      % <a>.zero()",
            "<a>.shuffle({3}<b>)               % <a/{3}b>.plus(<b/{3}a>)",
            "{2}<a>.shuffle(<b>)               % {2}<a/b>.plus(<b/a>)",
            "<a>.plus(<b>).shuffle(<c>)        % <a/c>.plus(<c/a>).plus(<b/c>).plus(<c/b>)",
            "<a>.shuffle(<b>.neg())            % <a/b>.plus(<b/a>).neg()",
            "<a>.shuffle(<a>.zero())           % <a>.zero()",
            "<a/b/..>.shuffle(<c>)             % <a/c>.plus(<c/a>)",
            "<a>.shuffle(<../b>)               % <ERROR>",
    }, delimiter = '%')
    public void testAShuffleSumsEveryInterleaving(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE SHUFFLE'S NEGATIVE CONTROLS: each row is an answer the shuffle must not give. The concatenation alone is one
     * interleaving of many, a word two interleavings write counts twice, and no interleaving reorders one uri's own
     * segments. Each row: the expression % the answer it is not.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a>.shuffle(<b>)         % <a/b>",
            "<a>.shuffle(<a>)         % <a/a>",
            "<a/b>.shuffle(<c>)       % <a/b/c>.plus(<a/c/b>).plus(<c/a/b>).plus(<b/a/c>)",
    }, delimiter = '%')
    public void testAShuffleAnswersNoNarrowerProduct(final String code, final String not) {
        AbstractMetatronTest.checkEquality(
                LOG, ObjmtronSerializer.parse(not).apply(), ObjmtronSerializer.parse(code).apply(), false);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<//h/a/b>.deriv([,]) % <//h/a/b>",
            "<//h/a/b> ∂ [<//h>,a] % </b>",
            "<//h/a/b>.deriv([<//h>].mult([a])) % <//h/a/b>.deriv([<//h>]).deriv([a])",
            "<a/b/c>.deriv([b,a]) % <noobj>",
            "<//h/a>.deriv([<//h>,a]) % </>",
            "<a/b/c>.deriv([a,b]) % c",
            "<noobj>.deriv([a,b]) % <noobj>",
            "<a/{b,c}/d>.deriv([a,<{b,c}>]) % <{2}d>",
            "<a/b>.deriv([a,42]) % <ERROR>",
            "<//{0//a,1//b}> ∂ <//0> % //a",
            "<//h/a/b>.deriv(a) % <//h/b>",
            "<//h/a/b>.deriv(<//h>) % </a/b>",
            "<//a//b//c>.deriv(<//a//b>) % //c",
            "<//h>.deriv(<//h>) % <>",
            "<//h>.deriv(<//x>) % <noobj>",
            "<ws://h:1234/a>.deriv(<ws://h:1234>) % </a>",
            "<ws://h:1234/a>.deriv(<ws://h:1235>) % <noobj>",
            "<ws://h:1234/a>.deriv(<ws:>) % <noobj>",
            "<//h>.plus(<//h//a>).deriv(<//h>) % <>.plus(<//a>)",
            "<{a,b}/x>.deriv(<{a,b}>) % <{2}x>",
            "<a/b>.deriv(a).deriv(b) % <>",
            "a.mult(<b/c>).deriv(a) % <b/c>",
            "<{a,b}/x>.deriv(a).eq(<{a,b}/x>.conv().lshift(a.conv()).conv()) % true",
            "<::a::b::c::>.deriv(<::a::b::>) % <::c::>",
            "<::a::b::c::>.deriv([<::a::>,<::b::>,<::c::>]) % <>",
            "<::a::b::c::/x/y>.deriv([<::a::b::>,x]) % <::c::/y>",
            "<::a::b::c::/x>.deriv([<::a::>,<::c::>]) % <noobj>",
            "<::a::b::c::>.deriv(<::a::b::c::d::>) % <noobj>",
            "<//h::a::b::c:://peer/x>.deriv([<//h>,<::a::b::c::>,<//peer>]) % </x>",
            "<//0::m::/x>.deriv(<//0>) % <::m::/x>",
            "<//h/a/b>.deriv(a).deriv(<//h>) % </b>",
            "<a/b>.deriv(<>) % <a/b>",
            "</x>.deriv(</x>) % </>",
            "</a>.mult(b).deriv(</a>) % </b>",
            "<a/b>.deriv(</>) % <noobj>",
            "<a/b?k=blue&q=red&n=one>.deriv(<?q=red&k=blue>) % <a/b?n=one>",
            "<a/b?q=red>.deriv(<?q>) % <noobj>",
            "<//h//peer/x[int,str]?q=red>.deriv(<//h>) % <//peer/x[int,str]?q=red>",
            "<a/b?q=red&k=blue>.deriv(<?q=red>) % <a/b?k=blue>",
            "<a/b?q=red>.deriv(<?q=blue>) % <noobj>",
            "<a/b?q=red>.deriv(<?missing>) % <noobj>",
            "<a/b?q>.deriv(<?q>) % <a/b>",
            "<a/b[int,int,str]>.deriv(<[int]>) % <a/b[int,str]>",
            "</b[y]>.mult(</a[x]>).deriv(</b[y]>) % </a[x]>",
            "<a/b/c[x,z]>.mult(<d[y]>).deriv(<a/b/c[x,z]>) % <d[y]>",
            "<[x]>.mult(<[{2}y{3}]>).deriv(<[x]>) % <[{2}y{3}]>",
            "<d[{2}a{3},b]>.deriv(<d[a]>) % <noobj>",
            "<d[{2}a{3},b]>.deriv(<d[{2}a{3}]>) % <[b]>",
            "<a/b[int,str]>.deriv(<[str]>) % <noobj>",
            "<a/b[int]>.deriv(<[int,str]>) % <noobj>",
            "<a/b[int,str]>.deriv(<[int,str]>) % <a/b>",
            "<//h::a::b::/x/y[int,str]?q=red&k=blue>.deriv(<//h::a::/x[int]?q=red>) % <::b::/y[str]?k=blue>",
            "<a/b[int,str]?q=red>.deriv([<[int]>,<?q=red>]) % <a/b[str]>",
            "<//x/a>.deriv(<//x/a>) % </>",
            "<::a::b::c::/x/y> ∂ <::a::b::/x> % <::c::/y>",
            "<//h::a::b::c:://peer/x>.deriv(<//h::a::b::c:://peer>) % </x>",
            "<//h::a::b::c:://peer/x/y>.deriv(<//h::a::b::c:://peer/x>) % </y>",
            "<//h::a::b::/x/y?q=keep>.deriv(<//h::a::/x>) % <::b::/y?q=keep>",
            "<//h/x/y>.deriv(<//j/x>) % <noobj>",
            "<//h/x/y>.deriv(<//h/z>) % <noobj>",
            "<//h/x/y>.deriv([<//h/x>,y]) % </>",
            "a.plus(<>).mult(<a/b>).deriv(a) % <a/b>.plus(b)",
            "a.shuffle(a).deriv(a) % <{2}a>",
            "<{a,b}/x>.deriv(<{a,b}>).minus(<{2}x>) % <noobj>",
            "<a/b/c>.deriv(<b/c>) % <noobj>",
            "<//north//{leaf,peer}>.deriv(<//north>).deriv(<//leaf>) % <>",
            "<//north/a/b?q=here>.deriv(a) % <//north/b?q=here>",
            "<a/bee>.deriv(<a/b>) % <noobj>",
    }, delimiter = '%')
    public void testDeriv(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "action             % /tail",
            "unit               % /a/b/tail",
            "absorbing          % noobj",
            "right_distributive % /b/tail"
    }, delimiter = '%')
    public void testDerivMonoidAction(final String law, final String expected) {
        AlgebraTool.registerSample(URI_TID, uri(f("/a/b/tail")), uri(f("/c/d")));
        final fURI address = TheoryHelper.roleAddress(TheoryHelper.instance(URI_TYPE, MONOID_ACTION_FORM_B), ACTION);
        assertEquals(List.of(URI_PREFIX_STEPS_TID), address.args());
        final Inst action = instB(address, lst());
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(URI_TYPE, action, List.of(Law.valueOf(law)));
        assertEquals(1, report.holds().lstValue().size(), () -> report.toRec().toString());
        final Rec verdict = report.holds().lstValue().getFirst().asRec();
        assertTrue(verdict.atDirect(uri(LHS)).strValue().contains(".deriv("), () -> verdict.toString());
        assertEquals(List.of(uri(f(expected)), uri(f(expected))), verdict.atDirect(uri(GOT)).lstValue(),
                () -> verdict.toString());
    }

    /**
     * THE ROTATION (Marko, 2026-12-11): rot(k) pushes each term's data forward k positions, cyclically, the last wrapping
     * to the front (a/b/c.rot(1) is c/a/b), while its location, query and branch marker ride along. The integers act
     * through it: rot(j) then rot(k) is rot(j+k), rot(0) and a full turn leave it, and a negative k turns back. It is
     * linear (a sum turns term by term, each by its own length, a point rides, the hole absorbs), and with the converse
     * it generates the dihedral group: conv after rot(k) is rot(-k) after conv. Dot segments fold first. A dot left
     * after the fold, an empty segment and # are no letters a rotation can turn, and a shift with a point coefficient is no integer:
     * each is refused. A route with no data turns its hops (Marko, 2026-12-23), the last defined component, its scheme,
     * query and root riding along, while a term that ends at a machine stays, a stack having no turn, and a hop's machine
     * part, which a turn would leave last, is refused. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b/c>.rot(1)                    % <c/a/b>",
            "<a/b/c>.rot(2)                    % <b/c/a>",
            "<a/b/c>.rot(-1)                   % <b/c/a>",
            "<a/b/c>.rot(0)                    % <a/b/c>",
            "<a/b/c>.rot(3)                    % <a/b/c>",
            "<a/b/c>.rot(7)                    % <c/a/b>",
            "<a/b/c>.rot(1).rot(1)             % <a/b/c>.rot(2)",
            "<a/b/c>.rot(1).rot(-1)            % <a/b/c>",
            "</bodies/jupiter/moons/io>.rot(1) % </io/bodies/jupiter/moons>",
            "<//jupiter//io::lander::/quakes/today>.rot(1) % <//jupiter//io::lander::/today/quakes>",
            "<a/b/>.rot(1)                     % <b/a/>",
            "<a/b?q=1>.rot(1)                  % <b/a?q=1>",
            "<a/{b,d}/c>.rot(1)                % <c/a/b>.plus(<c/a/d>)",
            "<a/b>.plus(<c/d/e>).rot(1)        % <b/a>.plus(<e/c/d>)",
            "<a/b/c{-1}>.rot(1)                % <c/a/b{-1}>",
            // a shift is an integer: one with a point coefficient is a sum of shifts, and {0}1 fills no int slot
            "<a/b>.rot({2}1)                   % <ERROR>",
            "<a/b>.rot({0}1)                   % <ERROR>",
            // an empty segment would turn to an end and read as the root, the marker or a hop; # matches many segments
            "<a//b>.rot(1)                     % <ERROR>",
            "<//0/a//1/b>.rot(3)               % <ERROR>",
            "<a/b/#>.rot(1)                    % <ERROR>",
            // a scheme, a port and a variable under a host ride along; a shift turns modulo the term's length
            "<fs:a/b>.rot(1)                   % <fs:b/a>",
            "<http://h:8080/a/b/c>.rot(1)      % <http://h:8080/c/a/b>",
            "<a/b>.mult(<//1>).rot(1)          % <b/a>.mult(<//1>)",
            "<a/b/c>.rot(-7)                   % <b/c/a>",
            "<a/b/c>.rot(9223372036854775807)  % <c/a/b>",
            "<a>.zero().rot(1)                 % <a>.zero()",
            "<>.rot(5)                         % <>",
            "</a/b/c>.conv().rot(1)            % </a/b/c>.rot(-1).conv()",
            "<a/b/..>.rot(1)                   % <a>",
            "<../a/b>.rot(1)                   % <ERROR>",
            // a route with no data turns its hops (Marko, 2026-12-23): the console answered //1//2//3 for rot(2)
            "//1//2//3.rot(2)                  % <//2//3//1>",
            "<//1//2//3>.rot(2)                % <//2//3//1>",
            "<//1//2//3>.rot(1)                % <//3//1//2>",
            "<//1//2//3>.rot(-1)               % <//2//3//1>",
            "<//1//2//3>.rot(3)                % <//1//2//3>",
            "<//1//2//3>.rot(4)                % <//3//1//2>",
            "<//1//2//3>.rot(0)                % <//1//2//3>",
            "<//1//2//3>.rot(1).rot(1)         % <//1//2//3>.rot(2)",
            "<//1//2//3>.rot(1).rot(-1)        % <//1//2//3>",
            "<//1//2//3/>.rot(1)               % <//3//1//2/>",
            "<//a:1//b//c?q=1>.rot(1)          % <//c//a:1//b?q=1>",
            "<//1//2>.plus(<//a//b//c>).rot(1) % <//2//1>.plus(<//c//a//b>)",
            "<//1>.rot(5)                      % <//1>",
            // a named host is a hop, with or without a scheme, which rides along at the front
            "<ws://localhost//www.com>.rot(1)  % <ws://www.com//localhost>",
            "<ws://localhost//www.com>.rot(2)  % <ws://localhost//www.com>",
            "<//localhost//www.com>.rot(1)     % <//www.com//localhost>",
            "<ws://localhost:8555//www.com//a.org>.rot(-1) % <ws://www.com//a.org//localhost:8555>",
            // what a route leads from without a host, an empty authority or a machine part, stays in front
            "<file:////a//b>.rot(0)            % <file:////a//b>",
            "<file:////a//b>.rot(1)            % <file:////b//a>",
            "<::p:://a//b>.rot(1)              % <::p:://b//a>",
            // a later hop is written as a first hop is, b:: as b and a port as its digits, so the turns compose
            "<//a//b::>.rot(1).rot(1)          % <//a//b::>.rot(2)",
            "<//a//b:0080>.rot(2)              % <//a//b:80>",
            // a hop's machine part would turn last and end the route at a machine; a machine stack has no turn
            "<//1::a:://2>.rot(1)              % <ERROR>",
            "<//1//2::a::b::c::>.rot(1)        % <//1//2::a::b::c::>",
            "<::a::b::c::>.rot(1)              % <::a::b::c::>",
            "*uri?decq.>>theory/monoid_action_a.verify(carrier=>[uri::T,int::T],sample=>[[<//1//2//3>,<a/b>],[0,1,-2]]) % true",
    }, delimiter = '%')
    public void testARotationPushesTheDataForward(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE ROTATION'S NEGATIVE CONTROLS: each row is an answer rot must not give. rot(1) pushes forward and never pulls
     * back, it is no reversal (the converse is conv's), and the root rides along. Each row: the expression % the answer
     * it is not.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b/c>.rot(1)           % <b/c/a>",
            "<a/b/c>.rot(1)           % <c/b/a>",
            "</a/b/c>.rot(1)          % <c/a/b>",
    }, delimiter = '%')
    public void testARotationAnswersNoOtherTurn(final String code, final String not) {
        AbstractMetatronTest.checkEquality(
                LOG, ObjmtronSerializer.parse(not).apply(), ObjmtronSerializer.parse(code).apply(), false);
    }

    /**
     * THE LATTICE OF PATHS (2026-12-11; the article session, at Marko's delegation): meet keeps each path at the lesser
     * of the points two uris give it and join at the greater, rec's rule read through a uri's patterns, + always one
     * segment and # a tail. A path's point is the sum of the points of the terms that match it, so the bound is path by
     * path, never term by term ((a/+ + a/b) ∧ a/b is a/b), a join of overlapping patterns reads their common path once
     * (P + Q - P ∧ Q), and P + Q is (P ∧ Q) + (P ∨ Q). A path is at one location: two locations, or a root and none, meet
     * at the zero. A query constrains the paths a pattern holds (Marko, 2026-12-24: test's rule), a branch marker that
     * closes a literal is one position more, which + meets and # covers, and one after a wildcard reads relations, no part
     * of the paths held, kept where either side reads so. The argument's coefficient is its point, and the lhs's rides
     * along, as rec's does. The hole is the zero point and no bottom: {@code P ∨ <noobj>} and
     * {@code P ∧ <noobj>} are P's positive and negative parts, which add to P. The fURI article's rows come first. The
     * lattice is associative over three operands, distributive, and plus distributes over it
     * ((P + R) ∧ (Q + R) is (P ∧ Q) + R). A dot folds first (a/x/../b meets as a/b), the first stop's machine labels
     * meet as the data's do, and a # scheme is every path. A ranged point, a dot the fold keeps and a segment after a #
     * are refused on either side, as is a closure of more than 2^10 patterns. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the article's rows
            "<bodies/+/moons/io/radius>.meet(<bodies/jupiter/moons/+/radius>)  % <bodies/jupiter/moons/io/radius>",
            "<bodies/+/moons/io/radius>.join(<bodies/jupiter/moons/+/radius>)  % <bodies/+/moons/io/radius>.plus(<bodies/jupiter/moons/+/radius>).plus(<bodies/jupiter/moons/io/radius>.neg())",
            "<bodies/+/moons/io/radius>.plus(<bodies/jupiter/moons/+/radius>).eq(<bodies/+/moons/io/radius>.meet(<bodies/jupiter/moons/+/radius>).plus(<bodies/+/moons/io/radius>.join(<bodies/jupiter/moons/+/radius>)))  % true",
            "<bodies/jupiter/moons/{io,{-1}europa}/radius>.join(<noobj>)  % <bodies/jupiter/moons/io/radius>",
            "<bodies/jupiter/moons/{io,{-1}europa}/radius>.meet(<noobj>)  % <bodies/jupiter/moons/europa/{-1}radius>",
            "<bodies/jupiter/moons/{io,{-1}europa}/radius>.join(<noobj>).plus(<bodies/jupiter/moons/{io,{-1}europa}/radius>.meet(<noobj>)).eq(<bodies/jupiter/moons/{io,{-1}europa}/radius>)  % true",
            "<bodies/jupiter/moons/io/radius>.meet(<bodies/jupiter/moons/europa/radius>)  % <noobj>",
            "<a/+>.plus(<a/b>).meet(<a/b>)               % <a/b>",
            // with no wildcard, rec's rule: each path at the lesser (the greater) of its two points
            "<a/{{3}b,c}>.meet(<a/{b,{2}d}>)             % <a/b>",
            "<a/{{3}b,c}>.join(<a/{b,{2}d}>)             % <a/{3}b>.plus(<a/c>).plus(<a/{2}d>)",
            "<{-1}a>.meet(<{2}a>)                        % <{-1}a>",
            "<{-1}a>.join(<{2}a>)                        % <{2}a>",
            "<a>.join({2}<a>)                            % <{2}a>",
            "<{3}a>.meet({2}<a>)                         % <{2}a>",
            "<a>.meet({-1}<a>)                           % <{-1}a>",
            "{2}<a>.join({2}<a>)                         % {2}<{2}a>",
            // + meets a segment at that segment, # a tail, the empty one too
            "<a/+>.meet(<+/b>)                           % <a/b>",
            "<+/b>.meet(<a/+>)                           % <a/b>",
            "<a/+>.join(<+/b>)                           % <a/+>.plus(<+/b>).plus(<a/{-1}b>)",
            "<a/+>.meet(<a/+/c>)                         % <noobj>",
            "<a/#>.meet(<a/b/c>)                         % <a/b/c>",
            "<a/#>.meet(<a>)                             % <a>",
            "<a/#>.meet(<+/b/#>)                         % <a/b/#>",
            "<a/#>.meet(<b/#>)                           % <noobj>",
            "<a/#>.join(<a/b>)                           % <a/#>",
            "<a/+/#>.meet(<a>)                           % <noobj>",
            // a trailing slash and a query may follow a #
            "</#/>.meet(</a/>)                           % </a/>",
            "</#?x=1>.meet(</a?x=1>)                     % </a?x=1>",
            "</#?x=1>.meet(</a>)                         % </a?x=1>",
            // a path is at one location
            "<//jupiter/io>.meet(<io>)                   % <noobj>",
            "</a/b>.meet(<a/b>)                          % <noobj>",
            "<//jupiter/+>.meet(<//jupiter/io>)          % <//jupiter/io>",
            "<//jupiter/+>.meet(<//saturn/io>)           % <noobj>",
            "<a/b?x=1>.meet(<a/+>)                       % <a/b?x=1>",
            "<a/b/>.meet(<a/+>)                          % <noobj>",
            "<a/b/>.meet(<a/+/>)                         % <noobj>",
            "<//0//1/>.meet(<//0//1/>)                   % <//0//1/>",
            "<//0//1/a/+>.meet(<//0//1/+/b>)             % <//0//1/a/b>",
            "<//0//1/a/b>.meet(<//0/a/b>)                % <noobj>",
            "<::m:::a/+>.meet(<::m:::+/b>)               % <::m:::a/b>",
            // A MATCH (Marko, 2026-12-24): a bare # matches every path, so it meets any pattern as that pattern, and a
            // location meets letter by letter, its + one letter and its # every one after, the data with them; hops and
            // data never meet each other
            "<#>.meet(<//1/a>)                           % <//1/a>",
            "<//1>.meet(<#>)                             % <//1>",
            "<#>.meet(<a>)                               % <a>",
            "<#>.join(<a>)                               % <#>",
            "<//+/a>.meet(<//1/a>)                       % <//1/a>",
            "<//#>.meet(<//1//2/a>)                      % <//1//2/a>",
            "<//1//#>.meet(<//1>)                        % <//1>",
            "<//1/a>.meet(<+/+>)                         % <noobj>",
            "<+://h/a>.meet(<http://h/a>)                % <http://h/a>",
            "<http://h/a>.meet(<//h/a>)                  % <noobj>",
            "<//+/a>.plus(<//1/a>).meet(<//1/a>)         % <//1/a>",
            // the hole is the zero point
            "<noobj>.meet(<a>)                           % <noobj>",
            "<noobj>.join(<a>)                           % <a>",
            "<noobj>.join(<{-1}a>)                       % <noobj>",
            "<noobj>.meet(<noobj>)                       % <noobj>",
            "<a/+>.plus(<a/b>.neg()).join(<noobj>)       % <a/+>.plus(<a/b>.neg())",
            "<a/b>.plus(<a/+>.neg()).join(<noobj>)       % <noobj>",
            "<a/+>.plus(<a/b>.neg()).meet(<a/b>)         % <noobj>",
            // a distributive lattice, which plus distributes over
            "<a/+>.plus(<+/b>).meet(<a/+>.plus(<+/b>))   % <a/+>.plus(<+/b>)",
            "<a/+>.meet(<+/b>).meet(<a/b>)               % <a/+>.meet(<+/b>.meet(<a/b>))",
            "<a/+>.meet(<a/+>.join(<+/b>))               % <a/+>",
            "<a/+>.join(<a/+>.meet(<+/b>))               % <a/+>",
            "<a/+>.meet(<+/b>.join(<a/c>))               % <a/+>.meet(<+/b>).join(<a/+>.meet(<a/c>))",
            "<a/+>.plus(<a/b>).meet(<+/b>.plus(<a/b>))   % <a/{2}b>",
            // associative over three operands, overlapping, a tail and a negative point
            "<a/+>.join(<+/b>).join(<a/#>.plus(<a/b>.neg()))   % <a/#>.plus(<+/b>).plus(<a/b>.neg())",
            "<a/+>.join(<+/b>.join(<a/#>.plus(<a/b>.neg())))   % <a/#>.plus(<+/b>).plus(<a/b>.neg())",
            "<a/+>.plus(<a/b>).meet(<+/b>.plus(<a/#>)).meet(<a/{3}b>.plus(<a/c>))   % <a/{2}b>.plus(<a/c>)",
            "<a/+>.plus(<a/b>).meet(<+/b>.plus(<a/#>).meet(<a/{3}b>.plus(<a/c>)))   % <a/{2}b>.plus(<a/c>)",
            "<a/+/+>.plus(<+/b/+>).join(<+/+/c>)   % <a/+/+>.plus(<+/b/+>).plus(<+/+/c>).plus(<a/+/c>.neg()).plus(<+/b/c>.neg()).plus(<a/b/c>)",
            // a branch marker after a wildcard reads relations, no part of the paths a pattern holds: either side's is
            // kept, and written where the path met still ends at a wildcard, as after a literal a marker names the branch
            "</#>.meet(</>)                              % </>",
            "</#/>.meet(</#>).meet(</>)                  % </>",
            "</#/>.meet(</#>.meet(</>))                  % </>",
            "<a/#/>.meet(<a/+>)                          % <a/+/>",
            "<a/+>.meet(<a/#/>)                          % <a/+/>",
            "<a/+/>.meet(<a/b>)                          % <a/b>",
            // a marker that closes a literal is one position more, which + meets and # covers
            "<a/+>.meet(<a/>)                            % <a/>",
            "<a/#>.meet(<a/b/>)                          % <a/b/>",
            // A DOT FOLDS FIRST AND A QUERY CONSTRAINS (Marko, 2026-12-24): a key either names is kept, a key both name
            // meets at its value, + or none any one, and two other values meet nowhere
            "<a/x/../b>.meet(<a/+>)                      % <a/b>",
            "<a/+?x=1>.meet(<+/b?y=2>)                   % <a/b?x=1&y=2>",
            "<a/+?x=+>.meet(<a/b?x=1>)                   % <a/b?x=1>",
            "<a/+?x=1>.meet(<a/b?x=2>)                   % <noobj>",
            "<a?x=1>.meet(<a>)                           % <a?x=1>",
            "<a?x=1>.join(<a>)                           % <a>",
            // the first stop's machine labels meet as the data's do, unlocated data is the root's under a pattern
            // that hangs from the root, and a # scheme is every path, two written forms of it meeting at the lesser
            "<::+:::a>.meet(<::m:::a>)                   % <::m:::a>",
            "<::+:::a>.meet(<::+:::a>)                   % <::+:::a>",
            "<::#/x>.meet(</x>)                          % </x>",
            "<::+/x>.meet(</x>)                          % <noobj>",
            "<#://h/a>.meet(<http://h/a>)                % <http://h/a>",
            "<#://h/a>.meet(<#>)                         % <#://h/a>",
            "<#>.meet(<#://h/a>)                         % <#://h/a>",
            // a lone # path is every path at its location, rooted or not, and an empty authority is none; a path written
            // past a letter keeps its root
            "<test:#>.meet(<test:/a/b/c>)                % <test:/a/b/c>",
            "<fs:#>.meet(<fs:///etc/hosts>)              % <fs:///etc/hosts>",
            "<fs:#>.meet(<fs://h/x>)                     % <noobj>",
            "<a/#>.meet(</a/b>)                          % <noobj>",
            // every path and a lone # in a read mode hold the paths they hold without it, and keep it where the path met
            // still ends at a wildcard
            "<#/>.meet(</a>)                             % </a>",
            "<#/>.meet(</a/+>)                           % </a/+/>",
            "<fs:#/>.meet(<fs:/a/+>)                     % <fs:/a/+/>",
            // associative over three operands: a query, the first stop's machine labels, a # scheme and a lone #
            "<a/+?x=1>.meet(<+/b>).meet(<a/b?y=2>)             % <a/b?x=1&y=2>",
            "<a/+?x=1>.meet(<+/b>.meet(<a/b?y=2>))             % <a/b?x=1&y=2>",
            "<::+:::a/+>.meet(<::m:::+/b>).meet(<::m:::a/+>)   % <::m:::a/b>",
            "<::+:::a/+>.meet(<::m:::+/b>.meet(<::m:::a/+>))   % <::m:::a/b>",
            "<#://h/a>.meet(<+://h/+>).meet(<http://h/a>)      % <http://h/a>",
            "<#://h/a>.meet(<+://h/+>.meet(<http://h/a>))      % <http://h/a>",
            "<fs:#>.meet(<fs:/a/+>).meet(<fs:///+/b>)          % <fs:/a/b>",
            "<fs:#>.meet(<fs:/a/+>.meet(<fs:///+/b>))          % <fs:/a/b>",
            // a ranged point, a dot and a segment after a # are refused
            "<{2,5}a>.meet(<a>)                          % <ERROR>",
            "<../a>.meet(<../a>)                         % <ERROR>",
            "<../a>.meet(<../b>)                         % <ERROR>",
            "<a/#/b>.meet(<a/c/b>)                       % <ERROR>",
            "<a>.meet(<../b>)                            % <ERROR>",
            "<a/c/b>.meet(<a/#/b>)                       % <ERROR>",
            // ten one-c patterns of ten segments meet in 2^10 - 1 patterns, and eleven in more than a bound reads
            "<{c/+/+/+/+/+/+/+/+/+,+/c/+/+/+/+/+/+/+/+,+/+/c/+/+/+/+/+/+/+,+/+/+/c/+/+/+/+/+/+,+/+/+/+/c/+/+/+/+/+,+/+/+/+/+/c/+/+/+/+,+/+/+/+/+/+/c/+/+/+,+/+/+/+/+/+/+/c/+/+,+/+/+/+/+/+/+/+/c/+,+/+/+/+/+/+/+/+/+/c}>.meet(<noobj>)   % <noobj>",
            "<{c/+/+/+/+/+/+/+/+/+/+,+/c/+/+/+/+/+/+/+/+/+,+/+/c/+/+/+/+/+/+/+/+,+/+/+/c/+/+/+/+/+/+/+,+/+/+/+/c/+/+/+/+/+/+,+/+/+/+/+/c/+/+/+/+/+,+/+/+/+/+/+/c/+/+/+/+,+/+/+/+/+/+/+/c/+/+/+,+/+/+/+/+/+/+/+/c/+/+,+/+/+/+/+/+/+/+/+/c/+,+/+/+/+/+/+/+/+/+/+/c}>.meet(<noobj>)   % <ERROR>",
    }, delimiter = '%')
    public void testTheMeetAndTheJoinGoPathByPath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE HADAMARD PRODUCT (Marko, 2026-12-24), {@code hmult}, sugar {@code =o=}: each term of the lhs uri meets each
     * term of the argument as a match, at the paths both match, their points multiplied. A location meets letter by
     * letter as the data does, {@code //+/a} matching {@code //1/a}; the root must agree, a query constrains, a branch
     * marker that closes a literal is one position more and one after a wildcard reads relations; hops and data never
     * meet each other; a span is its extension. The bare {@code #} is the one and the hole the zero.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // Marko's matches, as products
            "<//1> =o= <#>                     % <//1>",
            "<//1> =o= <//+>                   % <//1>",
            "<//1> =o= <//+/+>                 % <noobj>",
            "<//1> =o= <//#>                   % <//1>",
            "<//1> =o= <//a/#>                 % <noobj>",
            "<//+/a> =o= <//1/a>               % <//1/a>",
            "<//1/a> =o= <//+/a>               % <//1/a>",
            // the one, on either side, and the zero
            "<a/b/c> =o= <#>                   % <a/b/c>",
            "<#> =o= </a/b/>                   % </a/b/>",
            "<#> =o= <#>                       % <#>",
            "<a/b> =o= <noobj>                 % <noobj>",
            // a path meets itself, two paths are none, and the points multiply
            "<a/b> =o= <a/b>                   % <a/b>",
            "<a/b> =o= <a/c>                   % <noobj>",
            "<a/b> =o= <a/b/c>                 % <noobj>",
            "<a/{2}b> =o= <a/{3}+>             % <a/{6}b>",
            "<a/{b,c}> =o= <a/+>               % <a/{b,c}>",
            "<a/{b,c}> =o= <a/{c,d}>           % <a/c>",
            // the data's wildcards, as the meet's
            "<a/+> =o= <+/b>                   % <a/b>",
            "<a/#> =o= <a/b/c>                 % <a/b/c>",
            // the root must agree, a marker that closes a literal is one position more, and a query constrains
            "</a> =o= <a>                      % <noobj>",
            "<a/b/> =o= <a/b>                  % <noobj>",
            "<a/b/> =o= <a/+/>                 % <noobj>",
            "<a/b/> =o= <a/+/+>                % <a/b/>",
            "<a/b?x=1> =o= <a/+>               % <a/b?x=1>",
            // a location's letters: hops meet hops, a # every hop after it, and never the data
            "<//1/a> =o= <+/+>                 % <noobj>",
            "<//1//2/a> =o= <//1//#>           % <//1//2/a>",
            "<//1//2/a> =o= <//+//+/a>         % <//1//2/a>",
            "<//0/a> =o= <//1/a>               % <noobj>",
            "<http://h/a> =o= <+://h/a>        % <http://h/a>",
            "<http://h/a> =o= <//h/a>          % <noobj>",
            // a span is its extension
            "<a/b>{2} =o= <a/+/a/+>            % <a/b/a/b>",
            // a + host with no port takes the other's port, and two ports are two locations
            "<ws://+:1234/abc> =o= <ws://metatron.org:1234/abc>   % <ws://metatron.org:1234/abc>",
            "<//+/a> =o= <//h:29/a>            % <//h:29/a>",
            "<//h:28/a> =o= <//h:29/a>         % <noobj>",
            // an empty authority is none (Marko, 2026-12-24: "one uri"), in either order
            "<file:/a/+> =o= <file:///a/b>     % <file:///a/b>",
            "<file:///a/b> =o= <file:/a/+>     % <file:///a/b>",
            "<file:///a/+> =o= <file:///a/b>   % <file:///a/b>",
            // a # host or hop covers the root and the data after it, its read mode no part of them, but not the machine
            // it leads from; the first stop's machine labels meet as the data's do, and a # scheme is every path
            "<//#> =o= </a>                    % </a>",
            "<//1//#/> =o= <//1//2/a>          % <//1//2/a>",
            "<//1//#/> =o= <//1//2/+>          % <//1//2/+/>",
            "<::+:::a> =o= <::m:::a>           % <::m:::a>",
            "<#://h/a> =o= <http://h/a>        % <http://h/a>",
            "<//1//#/> =o= <//1//2/a/>         % <//1//2/a/>",
            "<//1::m:://#> =o= <//1//2/a>      % <noobj>",
            "<+://h/a> =o= <+://h/a>           % <+://h/a>",
    }, delimiter = '%')
    public void testHmult(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * WHAT THE HADAMARD PRODUCT DOES NOT TAKE YET IS REFUSED BY NAME, as the meet refuses it, the lattice's too: an
     * open span, a wildcard machine past the first stop, a wildcard query key, and anything after a # host or hop
     * (Marko, 2026-12-24: the meet takes a dot that folds, the first stop's machine labels and a # scheme).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<a/b{*}> =o= <a/b>                % a meet does not take an open span yet",
            "<//0//1::+::/a> =o= <//0//1::m::/a>   % a meet does not take a wildcard machine past the first stop yet",
            "<a?+=1> =o= <a?x=1>               % a meet does not take a wildcard query key yet",
            "<//#/a> =o= <//#/b>               % holds a dot or a segment after a #",
            "<//1//#//2> =o= <//1//2//2>       % holds a dot or a segment after a #",
            "<a/b{*}>.meet(<a/b>)              % a meet does not take an open span yet",
    }, delimiter = '%')
    public void testHmultRefusesWhatItDoesNotTakeYet(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }

    /**
     * A template is refused by the meet itself, as mtron may expand one before an instruction reads it.
     */
    @Test
    void theMeetRefusesATemplate() {
        final MTronException refused = assertThrows(MTronException.class,
                () -> fURI.Helper.meet(f("a/${x}"), f("a/b")));
        assertTrue(refused.getMessage().contains("a meet does not take a template yet"), refused::getMessage);
    }

    // a/b/c.~rec~>
    @ParameterizedTest
    @CsvSource(value = {
            "<http://dev.local:8080/v1/search?q=metatron&debug=true>.as(rec::T)?[host=>_,port=>_,path=>_,q=>_].as(uri::T)                                % <http://dev.local:8080/v1/search?q=metatron&debug=true>",
            "<http://api.local/v1/user/marko?auth=true&debug=true>.as(rec::T)?[path=>-<[>>0,>>1,profile,>>3],q=>[debug=>is(not(_))]].as(uri::T)          % noobj",
            "<http://api.local/v1/user/marko?auth=true&debug=true>.as(rec::T)?[path=>-<[>>0,>>1,>>2,>>3],q=>[debug=>?_,_=>?_]].as(uri::T)                % <http://api.local/v1/user/marko?auth=true&debug=true>",
            "<http://api.local/v1/user/marko?auth=true&debug=true>.as(rec::T)?[path=>-<[>>0,>>1,profile,>>3],q=>[debug=>false,_=>none]].as(uri::T)       % noobj"
    }, delimiter = '%', quoteCharacter = '~')
    public void testIsA(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    /**
     * THE URI SUM is one uri whose value counts its terms (Marko 2026-11-08, option A): a point the terms share and a
     * point they do not both stay in the value, the argument counts as often as its coefficient, and the uri's own
     * coefficient floats over the sum (Thm 6). A split hands every term back with its point, so {@code (x + y).-<} is x
     * and y again. {@code *} concatenates the values and multiplies the coefficients, an argument's point arrival
     * inside the product's brackets as it is received inside the sum's (2026-12-01): the ring's scalar, which a later sum adds.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<{a}> + <>                     % <{,a}>",
            "<{a}> + <{b}>                  % <{a,b}>",
            "<> + <>                        % <{2}>",
            "<> + <> + <>                   % <{3}>",
            "/a + /a + /a                   % </{3}a>",
            "/a + /a + a/                   % <{{2}/a,a/}>",
            "{2}a/b/c + <> + <>             % {2}<{{2},a/b/c}>",
            "<{a,b}/c> + <e/c/f>            % <{a/c,b/c,e/c/f}>",
            "{2}/a/b + /a/c                 % {2}</a/{b,c}>",
            "/a/b + {2}/a/c                 % </a/{b,{2}c}>",
            "<http://a.com/a> + <ws://a.com/a> % <{http://a.com/a,ws://a.com/a}>",
            "<{a,b}> * c                    % <{a,b}/c>",
            "<{a,b}/c> * <>                 % <{a,b}/c>",
            "<> * <{a,b}/c>                 % <{a,b}/c>",
            "<a/b/{{2}c,d}> * {4}e          % <a/b/{{2}c,d}/{4}e>",
            "<a/b/{c,d}> * {10}<>           % <a/b/{c,d}{10}>",
            // a split hands every term back with its point, so a sum splits into what was added
            "</a/{{2}b,c}>.-<               % {/a/{2}b,/a/c}",
            "/a/b{2}.plus(/a/c).-<          % {/a/b{2},/a/c}",
            "/a/b{2}.plus(/a/c{2}).-<       % {/a/b{2},/a/c{2}}",
            // a host branch is a sum of names, a numeric one too, and hosts with a common path can be factored
            "<//{east,west}/a/b>.-<         % {<//east/a/b>,<//west/a/b>}",
            "<//{0,1}/a>.-<                 % {<//0/a>,<//1/a>}",
            "<//{${'0,1'}}/a>.-<            % {<//0/a>,<//1/a>}",
            "<{ws,http}://{hostA,hostB}/a/b>.-< % {<ws://hostA/a/b>,<ws://hostB/a/b>,<http://hostA/a/b>,<http://hostB/a/b>}",
            "<//{ginger,chibi}/a/{b,c}>.-<  % {<//ginger/a/b>,<//ginger/a/c>,<//chibi/a/b>,<//chibi/a/c>}",
            "<//+/{a,b}>.-<                 % {<//+/a>,<//+/b>}",
            "<//east/a> + <//west/a>        % <//{east,west}/a>",
            "//1/data/weather + //0/data/weather % <//{0,1}/data/weather>",
            "<::a::b::/x> + <::a::c::/x>          % <::a::{b,c}::/x>",
            "<//0::a::/x>.plus(<//1::b::/x>).plus(<//0::b::/x>).plus(<//1::a::/x>).-< % {<//0::a::/x>,<//0::b::/x>,<//1::a::/x>,<//1::b::/x>}",
            // a location with no data sums to a root branch of whole terms, a route whose path is all hops too: a branch
            // after a location's root writes its terms' roots as hops (//2/{,/a} read //2//a). Data under a route is
            // factored as data under a host is, as the product writes it, its path cut as the parser cuts one (parsed as a
            // uri, its leading //1 read as an authority). Each sum splits back into what was added, and a product
            // distributes over it
            "<//2>.plus(<//2/a>)                         % <{//2,//2/a}>",
            "<//2>.plus(<//2/a>).-<                      % {<//2>,<//2/a>}",
            "<//2>.plus(<//2/a>).mult(<x>)               % <//2/x>.plus(<//2/a/x>)",
            "<ws://h:1>.plus(<ws://h:1/x>).-<            % {<ws://h:1>,<ws://h:1/x>}",
            "<file://>.plus(<file:///a>).-<              % {<file://>,<file:///a>}",
            "<//0//1/a>.plus(<//0//1/b>)                 % <//0//1/{a,b}>",
            "<//0//1/a>.plus(<//0//1/b>).-<              % {<//0//1/a>,<//0//1/b>}",
            "<//0//1/a>.plus(<//0//1/b>).eq(<//0//1>.mult(<a>.plus(<b>)))   % true",
            "<//2>.plus(<//2:::a>).eq(<{,a}>.mult(<//2>))                    % true",
            "<//2>.plus(<//2/a>).eq(<{,a}>.mult(<//2>))                      % false",
            "<//2>.plus(<//2/a>).eq(<//2>.mult(<{,a}>))                      % true",
            "<//0/a>.plus(<//0//1/b>).-<                 % {<//0//1/b>,<//0/a>}",
            "<//0//1/c>.plus(<//0//1/b/c>).-<            % {<//0//1/c>,<//0//1/b/c>}",
            "<//0//1>.plus(<//0//1/x>).-<                % {<//0//1>,<//0//1/x>}",
            "<//0//east>.plus(<//0//west>).-<            % {<//0//east>,<//0//west>}",
            "<//0//1>.plus(<//0//2>)                     % <//0//{1,2}>",
            "<//0//1>.plus(<//0//2>).eq(<{//0//1,//0//2}>.-<.sum()) % true",
            "<::b:://1>.plus(<::b:://1/x>).-<            % {<::b:://1>,<::b:://1/x>}",
            "<//me//g:V/marko>.plus(<//me//g:V/josh>).-< % {<//me//g:V/josh>,<//me//g:V/marko>}",
            "<//2/b>.plus(<//2/a>)                       % <//2/{a,b}>",
            // a sum that is a product of branches is written as it (issue 6 of the probe, Marko 2026-12-10), and a route,
            // a word of stops, branches on whole stops (issue 7); a sum that is no product stays as it was
            "<a/c> + <a/d> + <b/c> + <b/d>               % <{a,b}/{c,d}>",
            "</mars/orbiter> + </mars/lander> + </jupiter/orbiter> + </jupiter/lander> % </{jupiter,mars}/{lander,orbiter}>",
            "<a/{2}c> + <a/{6}d> + <b/{3}c> + <b/{9}d>   % <{{2}a,{3}b}/{c,{3}d}>",
            "<a/{2}c> + <a/{6}d> + <b/{3}c> + <b/{8}d>   % <{{2}a/c,{6}a/d,{3}b/c,{8}b/d}>",
            "<{a,b}/{c,d}>.-<.sum()                      % <{a,b}/{c,d}>",
            "<a/{b,c}/{d,e}>.-<.sum()                    % <a/{b,c}/{d,e}>",
            "<//{a,b}//{c,d}/x>.-<.sum()                 % <//{a,b}//{c,d}/x>",
            "<//east//{1,2}/x>.-<.sum()                  % <//east//{1,2}/x>",
            "<//a::c::/{2}x> + <//a::d::/{4}x> + <//b::c::/{3}x> + <//b::d::/{6}x> % <//{{2}a,{3}b}::{c,{2}d}::/x>",
            "<//mars//{phobos,deimos}/radius>.plus(<//earth//moon/radius>) % <{//earth//moon/radius,//mars//deimos/radius,//mars//phobos/radius}>",
            // a host branch whose members are routes is a sum of routes (issue 9 of the probe, 2026-12-10)
            "<//{earth//moon,mars//{phobos,deimos},jupiter//{io,europa,ganymede,callisto}}/radius>.-<.count() % 7",
            "<//{earth//moon,mars//{phobos,deimos}}/radius>.-< % {<//earth//moon/radius>,<//mars//phobos/radius>,<//mars//deimos/radius>}",
            "<//{earth//moon,mars//{phobos,deimos}}/radius>.eq(<{//earth//moon,//mars//{phobos,deimos}}/radius>) % true",
            "{/a/b,/a/c,/a/b}.sum()         % </a/{{2}b,c}>",
            "{/a/b,/a/c}.sum()              % </a/{b,c}>",
            "{/a/b,{0}/a/c}.sum()           % /a/b",
    }, delimiter = '%')
    void testBasicAlgebra(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * uri's declared algebra, over two of its words, registered twice: its route form too
     */
    @Override
    protected AlgebraTester algebra() {
        return new AlgebraTester()
                .register(URI_TYPE, idem(f("/a/b")), idem(f("/c/d")))
                .register(URI_TYPE, idem(f("a/+")), idem(f("b/c")), idem(f("+/d")))
                .register(URI_TYPE, idem(f("//0//1/a/b")), idem(f("/c/d")));
    }
}
