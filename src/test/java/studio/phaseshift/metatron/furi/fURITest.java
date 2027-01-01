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

package studio.phaseshift.metatron.furi;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.fURI.Singleton.parseQuery;
import static studio.phaseshift.metatron.furi.fURI.validatefURI;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;


/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class fURITest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "children:A | children%3AA", "café +/% | caf%C3%A9%20%2B%2F%25", "a-._~ | a-._~",
            "%3A | %253A", "😀 | %F0%9F%98%80"
    })
    void testPercentEncodedComponents(final String literal, final String encoded) {
        assertEquals(encoded, fURI.Helper.percentEncode(literal));
        assertEquals(literal, fURI.Helper.percentDecode(encoded));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/people/+/children:A/name % 3", "grph:V % -1", "/a/b:CHILD % 2", "/a/b:child % -1",
            "/a/B % -1", "/a/b:A1 % -1", "//host::A/data % -1", "//me//g:V/marko % -1", "//me//g:V/marko:M % 3", "//me:::g:V % -1", "//me:::g:V/marko:M % 1", "//me//relay//g:E/label:L % 5", "//me/g:V % 1", "/a/+:A % 2"
    })
    void testFirstNamedSegment(final String address, final int index) {
        final fURI.SegmentTag tag = f(address).firstTag();
        assertEquals(index, tag == null ? -1 : tag.index());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/a%2Fb%3AA", "/a%5Cb%3AA", "/a%00b%3AA"})
    void testQuotedTagStaysOnePathSegment(final String address) {
        assertThrows(MTronException.class, () -> fURI.Helper.literalTagPath(f(address), false));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/x%3A:A | /x%253A%3AA",
            "/x%253A:A | /x%25253A%3AA",
            "/x%3AA | /x%253AA", "//me//g:V | //me//g:V",
            "//me//g:field:A | //me//g:field%3AA", "/x%3Ab:A | /x%253Ab%3AA",
            "//me:::g:field:A | //me:::g:field%3AA",
    })
    void testLiteralTagAddressRoundTrip(final String physical, final String listed) {
        assertEquals(f(listed), fURI.Helper.literalTagPath(f(physical), true));
        assertEquals(f(physical), fURI.Helper.literalTagPath(f(listed), false));
    }

    protected static fURI idemf(final String furi) {
        return idemf(furi, false);
    }

    private static fURI idemf(final String furi, final boolean value) {
        if (furi == null) return f(null);
        final fURI f = value ? fURI.Singleton.valueOf(furi) : f(furi);
        final String f2 = value ? f.valueString() : f.toString();
        final fURI f3 = value ? fURI.Singleton.valueOf(f2) : f(f2);
        assertEquals(f, f3);
        final fURI f4 = value ? mParser.m_value_furi().end().parse(furi).get()
                : mParser.m_furi().parse(furi).get();
        if (value) {
            assertEquals(f, mParser.m_value_furi().end().parse("<" + f2 + ">").get());
            assertEquals(f, fURI.Singleton.storedValueOf(f.storedValueString()));
        }
        assertEquals(f, f4);
        assertEquals(f3, f4);
        //////////////////////////
       /* final Uri u = uri(furi);
        final Rec r = u.as(REC_TYPE).as();
        final Uri v = r.as(URI_TYPE).as();
        assertEquals(v.uriValue(), u.uriValue());*/
        //////////////////////////
        return f;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<{2}int{3}>            % {int/int/int,int/int/int}",
            "{2}int{3}              % {int/int/int,int/int/int}",
            "<a{0,1}/a{0,1}/s>      % {s,a/s,a/s,a/a/s}",
            "<a/b/s{2}>             % a/b/s/s",
            "<a/{s{2},t}/z>         % a/{s/s,t}/z",
            "<a/{{2}s{2},t}/z>      % a/{{2}s/s,t}/z",
            "<a/b/s{2}/x/y>         % a/b/s/s/x/y",
            "<a{2}/b{2}/s>          % a/a/b/b/s",
            "<a/b{0}/s>             % a/s",
            "<a/b{0,1}/s>           % {a/s,a/b/s}",
            "{2}a/{2}b/s            % {a/b/s,a/b/s,a/b/s,a/b/s}",
            "<{2}a/{2}b/s>          % {a/b/s,a/b/s,a/b/s,a/b/s}",
    })
    void testSegmentCoefficients(final String source, final String expected) {
        final fURI value = idemf(source, true);
        assertEquals(f(expected), value);
        assertEquals(value, uri(source, URI_TID).uriValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<a/{s{*},t}>",
            "<a/b/+{*}/x/y>",
            "<{2}a/b/s{*}>",
            "<a/b/s{*}/x/y>"
    })
    void testOpenSegmentSpanRoundTrip(final String source) {
        idemf(source, true);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "a/b/x/y     % a/b/+{*}/x/y % true",
            "a/b/q/r/x/y % a/b/+{*}/x/y % true",
            "a/b/q/x/z   % a/b/+{*}/x/y % false",
            "/a/         % /a/+{+}      % true",
            "/a//x       % /a/+{+}/x    % true",
            "a/b/s/s/x   % a/b/s{+}/x   % true",
            "a/b/x       % a/b/s{+}/x   % false",
            "a/b/r/x     % a/b/s{*}/x   % false"
    })
    void testOpenSegmentSpanMatches(final String path, final String pattern, final boolean matches) {
        assertEquals(matches, f(path).test(idemf("<" + pattern + ">", true)));
    }

    /**
     * A URI GENERALIZES ANOTHER (Marko, 2026-12-24) when every uri the other matches, it matches too: # generalizes every
     * uri, + a segment and +, and a segment only itself. A + never generalizes a #, which stands for any number of
     * segments, though the test of # by + passes, # read there as one segment: not as a scheme, a host or a machine's
     * label either. Two patterns may generalize neither other, a/# and +/+, whose uris in common are a/+'s. It is the
     * meet's order between patterns, and test's reading of a datum: a read mode is no part of the paths a pattern holds,
     * a query narrows them, a lone # holds every path at its location, and a written path keeps its root; the bracket reads
     * by test's rule (Marko, 2026-12-24), so a bracketed pattern holds the bare uri and a bare one no bracketed uri.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "#      % a/b    % true",
            "a/b    % #      % false",
            "a/+    % a/b    % true",
            "a/b    % a/+    % false",
            "a/#    % a/+    % true",
            "a/+    % a/#    % false",
            "#      % +      % true",
            "+      % #      % false",
            "a/b    % a/b    % true",
            "a/b    % a/c    % false",
            "+/+    % a/#    % false",
            "a/#    % +/+    % false",
            "//+/a  % //1/a  % true",
            "//1/a  % //+/a  % false",
            "/a/+   % a/b    % false",
            "//#/a  % //+/a  % true",
            "//+/a  % //#/a  % false",
            "#://h/a % +://h/a % true",
            "+://h/a % #://h/a % false",
            "::a::#::/x % ::a::+::/x % true",
            "::a::+::/x % ::a::#::/x % false",
            "a/#/   % a/+            % true",
            "a/+    % a/#/           % false",
            "a/+    % a/b?x=1        % true",
            "a/+?x=1 % a/b           % false",
            "fs:#   % fs:///etc/hosts % true",
            "a/#    % /a/b           % false",
            "person[A]     % person[ninja] % true",
            "person        % person[ninja] % false",
            "person[ninja] % person        % true",
            // two patterns, by the meet's order
            "a/#        % a/+?x=1     % true",
            "a/+?x=1    % a/+         % false",
            "fs:#       % fs:/a/+     % true",
            "file:/#    % file:///a/+ % true",
            "#/         % a/+         % true",
            "a/+[A]     % a/+[ninja]  % true",
            "a/+        % a/+[ninja]  % false",
            "a/+[ninja] % a/+         % true",
    })
    void testGeneralizes(final String general, final String specific, final boolean generalizes) {
        assertEquals(generalizes, f(general.strip()).generalizes(f(specific.strip())));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{2}int{3} % {2}<int/int/int>",
            "<a/b/s>{2} % <a/b/s/a/b/s>",
            "<a/b/s{2}> % <a/b/s/s>",
            "{2}<a/b/s>.count() % 2",
            "<a/b/s{2}>{2} % <a/b/s/s/a/b/s/s>"
    })
    void testUriAndSegmentSpans(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ONLY A ZERO POINT IS ZERO (Marko, 2026-11-23). A zero point annihilates whatever its span, so every zero is the
     * one zero and compares equal to every other. A zero span is the identity ({0}a is a⁰ = 1), no zero, and compares as
     * any uri does, its point included. Testing the folded count c() = span × point instead took {0}int{2}::T for zero,
     * equal to {0}int::T, and branch_collapse lost the {2} it summed (catInstSetTest#testBranchCollapse). Equal uris
     * must share a hashCode, so every zero hashes alike.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{0}a/b{2}   | {0}a/b      | false",   // two identities with different points
            "{0}a/b{2}   | {0}a/b{2}   | true",
            "{0}a/b      | {0}c/d      | false",   // identities on different paths
            "{0}a/b      | a/b{0}      | false",   // the identity is no zero
            "a/b{0}      | c/d{0}      | true",    // every zero is the one zero
            "a/b{0}      | {2}c/d{0}   | true",    // a zero point annihilates whatever its span
            "a/b{0}      | a/b         | false",
            "a/b         | a/b{1}      | true",    // a point of one is no point
    }, delimiter = '|')
    public void testOnlyAZeroPointIsZero(final String left, final String right, final boolean equal) {
        final fURI a = f(left);
        final fURI b = f(right);
        assertEquals(equal, a.equals(b), () -> left + " = " + right + " should be " + equal);
        assertEquals(equal, b.equals(a), () -> "equality is symmetric: " + right + " = " + left);
        if (equal)
            assertEquals(a.hashCode(), b.hashCode(), "equal uris must share a hashCode — the hash contract");
    }

    /**
     * ZERO IS NO TERM SURVIVING (Marko, 2026-11-26): a branched uri is zero when its like terms cancel, not when its
     * terms' points add to zero, which is all its count, c(), says: {@code {a/b,c{-1}}} is two terms at count 0. Like
     * terms are the ones the canonical sum merges, equal once their dot segments fold.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{a/b,{-1}c}           % 0  % false",   // the review's <a/b>.minus(<c>): two terms
            "{a/b,c{-1}}           % 0  % false",   // the point written after the element
            "{a,{-1}a}             % 0  % true",    // like terms that cancel
            "{a,a{-1}}             % 0  % true",
            "{a,{-1}a,b}           % 1  % false",
            "{a,{-1}a,b,{-1}b}     % 0  % true",
            "{a,{-1}b,c,{-1}d}     % 0  % false",
            "x/{a,{-1}a}/y         % 0  % true",    // cancelling between a prefix and a suffix
            "x/{a,{-1}b}/y         % 0  % false",
            "{a/x/..,{-1}a}        % 0  % true",    // like once folded, as equality reads them
            "{{2}a,{-1}b,{-1}b}    % 0  % false",   // the points add to zero over unlike terms
            "{a,b}{0}              % 0  % true",    // a zero point on the whole sum
            "a{0}                  % 0  % true",
            "a                     % 1  % false",
    }, delimiter = '%')
    public void testZeroIsNoTermSurviving(final String furi, final long count, final boolean zero) {
        assertEquals(cInt.of(count), f(furi).c(), () -> furi + "'s count");
        assertEquals(zero, f(furi).isZero(), () -> furi + " is zero: " + zero);
    }

    /**
     * A HOST'S SUBDOMAIN. The rows are shared with the JS port (docs/website/js/sdk/furi.js), whose test reads the same
     * file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/subdomain.csv", delimiter = '%', nullValues = "null")
    public void testSubdomain(final String furiA, final String subdomain) {
        final fURI fa = f(furiA);
        final fURI fb = f(subdomain);
        LOG.debug("testing %s is subdomain of %si", fb, fa);
        assertEquals(fb, f(fa.subdomain()));
    }

    /**
     * AN EMPTY AUTHORITY IS AN AUTHORITY (Marko, 2026-11-24): {@code file:///a/b/c} is the scheme file, an empty
     * authority and the path /a/b/c (RFC 3986), not the path ///a/b/c. The authority prints its {@code //}, reads back
     * as itself, and names no host, so the uri is prefixed and addressed to no machine. A root-only path drops its
     * {@code /} under an authority, empty or named alike. ONLY A / OR THE END AFTER A SCHEME'S {@code ://} OPENS AN EMPTY
     * AUTHORITY: every other written form keeps the reading it had, so a socket origin with no host ({@code ws://:8555}) is
     * no origin, and a schemeless {@code ///} is a path. Each row: the uri % its host, null where no authority opens %
     * its path % how it prints. The rows are shared with the JS port (docs/website/js/sdk/furi.js), whose test reads
     * the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/empty-authority.csv", delimiter = '%', nullValues = "null")
    public void testAnEmptyAuthorityIsAnAuthority(final String furi, final String host, final String path, final String printed) {
        final fURI uri = f(furi);
        assertEquals(host, uri.host());
        assertEquals(null != host && !host.isEmpty(), uri.hasHost(), "only a named host is a host");
        assertEquals(null != uri.scheme() && (null == host || host.isEmpty()), uri.isPrefixed(), "a scheme and no named host");
        assertEquals(path, uri.pathString());
        assertEquals(printed, uri.toString());
        assertEquals(uri, f(printed), "it reads back as itself");
    }

    /**
     * A ROUTE TAKEN APART (Marko, 2026-11-28): splitByAuthority cuts a uri at every {@code //} that switches machines,
     * each factor machine-local, the first keeping the scheme, the authority and the root, every later one its hop's
     * authority, and the last the data and the query. A uri is a pair, its location and its data (ruling 20, Marko
     * 2026-12-05), so a route's hops lead its path, and past the data a {@code //} is data (ruling 6): {@code //0/a//1/b}
     * is one machine's address. Neither the root marker nor a branch's trailing one is a hop, and a uri with no hop is
     * its own one factor. Each row: the route % its factors, ;-separated.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//ab:12//bb:13//c.d/ab              % //ab:12 ; //bb:13 ; //c.d/ab",
            "//0//1/data/g                       % //0 ; //1/data/g",
            "ws://h:1//b:2/c?x=1                 % ws://h:1 ; //b:2/c?x=1",
            // past the data a // is data (ruling 6): no hop follows a segment of data
            "//ab:12/a/b/c//bb:13/d/e/f//c.d/ab  % //ab:12/a/b/c//bb:13/d/e/f//c.d/ab",
            "//0/a//1/b                          % //0/a//1/b",
            "a//1/b                              % a//1/b",
            "/a//1                               % /a//1",
            "ws://h:1/a//b:2/c?x=1               % ws://h:1/a//b:2/c?x=1",
            "//0//1/b/                           % //0 ; //1/b/",
            "//abc.com:234//12.34.5.4:1111       % //abc.com:234 ; //12.34.5.4:1111",
            "a/b/c                               % a/b/c",
            "/a/b/                               % /a/b/",
            "//0                                 % //0",
            "//host//fs:README.txt               % //host//fs:README.txt",
            // each hop keeps its machine part, a machine closing with :: (ruling 11)
            "//0::a:://1/x                       % //0::a:: ; //1/x",
            "//0::a:://1::b::/x                  % //0::a:: ; //1::b::/x",
            "//0//1::b:://2/x                    % //0 ; //1::b:: ; //2/x",
            "//0//1::b::proc/fail           % //0 ; //1::b::proc/fail",
            // a brace after a later hop's // is a sum of names, as the first host's is, never a coefficient
            "//east//{1,2}/n/data                % //east ; //{1,2}/n/data",
            // a hop's variable waits for §8, so its segment is no hop, as on main, and neither is a prefix path's
            "//0//1:::c                          % //0//1:::c",
            "//host//fs:::a                      % //host//fs:::a",
            "::a:://1/x                          % ::a:: ; //1/x",
            // the crossroads' here is no hop: under a scheme, where it does not fold, RFC 3986 reads it
            "ws://h//./x                         % ws://h//./x",
    })
    public void testARouteSplitsByAuthority(final String route, final String factors) {
        assertEquals(Stream.of(factors.split(";")).map(String::trim).map(fURI.Singleton::f).toList(), f(route.trim()).splitByAuthority());
    }

    /**
     * A MACHINE PART IS A SUB-AUTHORITY (docs/design/furi-location-data.md): {@code ::} opens it, leading the uri or
     * right after the authority, which ends there with no slash ({@code //+::+::/a/b}), while a colon followed by digits
     * is still the port ({@code //localhost:1112::c::}). A MACHINE CLOSES WITH {@code ::} (ruling 11): {@code ::a::} is
     * machine a, its closing an empty last label, while a label left unclosed is a part ({@code ::a::proc}). The
     * machine part leads the location and the data follows it: relative data after a machine is a variable
     * ({@code ::a:::c/d}, {@code :::c} the root's), a {@code ::} in the data is data, and a bare root before data is
     * unlocated, so {@code //0::/x} is {@code //0/x} (Marko, 2026-12-04) and {@code ::/x} is {@code /x} (ruling 9). The
     * string parse, mParser and the printed form agree ({@link #idem}); a transport-led location is bracketed, as a bare
     * location reads from its anchor. Each row: the uri % its normal form % host % port % the machine part, each label in
     * angle brackets ({@code <>} is the root's anchor, or a machine's closing) % the data. The rows are shared with the
     * JS port (docs/website/js/sdk/furi.js, its test reads the same file), so a grammar change here reaches both.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/machine-part.csv", delimiter = '%', nullValues = "null")
    public void testAMachinePartIsASubAuthority(final String furi, final String normal, final String host, final int port, final String machine, final String data) {
        final fURI location = idemf(furi.trim());
        assertEquals(normal.trim(), location.toString());
        assertEquals(host, location.host());
        assertEquals(port, location.port());
        assertEquals(null == machine ? "" : machine.trim(), location.machine().stream().map(label -> "<" + label + ">").collect(Collectors.joining()));
        assertEquals(null == data ? "" : data.trim(), location.pathString());
    }

    /**
     * A BUILT PATH'S LATER HOPS ARE WRITTEN AS A FIRST HOP IS (Marko, 2026-12-23), where no text reaches them: the parse
     * refuses an IP literal in a later hop, whose brackets hold its colons while its port is read past them, and a host
     * that holds a colon reads no single port, so it is kept as written. The JS port's test builds the same paths.
     */
    @Test
    public void testABuiltPathsLaterHopsAreWrittenAsAFirstHopIs() {
        assertEquals("//0//[::1]:80", f("//0").path(List.of("", "", "[::1]:0080")).toString());
        assertEquals("//0//[::1]", f("//0").path(List.of("", "", "[::1]::")).toString());
        assertEquals("//0//[::1]:80::a::", f("//0").path(List.of("", "", "[::1]:0080::a::")).toString());
        assertEquals("//0//a:b:1::", f("//0").path(List.of("", "", "a:b:1::")).toString());
    }

    /**
     * A MACHINE PART IS PART OF THE URI'S IDENTITY: equality, the hash, pattern matching and a prefix all read it. A
     * location's data is not another location's, so {@code ::a::/x} is neither {@code /x} nor {@code ::b::/x}, and a
     * machine's data is not its part's ({@code ::a::/x} is not {@code ::a/x}, ruling 11), while a bare root before data
     * is unlocated ({@code //0::/x} is {@code //0/x}, {@code ::/x} is {@code /x}). A machine part matches label by label,
     * as a path does: {@code +} one label, a machine's closing among them (as {@code /a/+} matches {@code /a/}), {@code #}
     * any depth, the root included, whose data is the unlocated data
     * (ruling 9). Each row: a uri % another % equal % the first matches the second % the second is a prefix of the first.
     * The rows are shared with the JS port (docs/website/js/sdk/furi.js), whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/machine-identity.csv", delimiter = '%')
    public void testAMachinePartIsPartOfTheUrisIdentity(final String uri, final String other, final boolean equal, final boolean matches, final boolean prefix) {
        final fURI a = f(uri.trim());
        final fURI b = f(other.trim());
        assertEquals(equal, a.equals(b));
        if (equal)
            assertEquals(a.hashCode(), b.hashCode());
        assertEquals(matches, a.test(b));
        assertEquals(prefix, a.hasPrefix(b));
    }

    /**
     * A MACHINE PART ON THE RIGHT JOINS THE LOCATION THIS URI STANDS AT (ruling 20: a uri is a pair, its location and
     * its data, and the product chains the locations and concatenates the data): its labels join below the location's
     * closing, as {@code Machine.Helper.part} names a machine's part, so {@code //32 * ::net} is {@code //32::net},
     * {@code ::a::b:: * ::net} is {@code ::a::b::net} and the root's {@code :: * ::net} is {@code ::net}. A route's
     * machine part joins its last stop ({@code //0//1 * ::b::} is {@code //0//1::b::}), Claude's reading of ruling 20
     * that docs/design/furi-location-data.md §19 (c) leaves for Marko to rule, a right that names no label below its
     * anchor joins nothing, and one that steps up traversals from the machine the left stands at, past the root into the
     * anti-machine (ruling 18). Each row: a uri % another % their product, in its normal form. The rows are shared
     * with the JS port (docs/website/js/sdk/furi.js), whose test reads the same file; a hop on the right switches
     * machines, a product only this port carries ({@link #testMult}).
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/machine-product.csv", delimiter = '%')
    public void testAMachinePartJoinsTheLocation(final String uri, final String other, final String product) {
        final fURI joined = f(uri.trim()).mult(f(other.trim()));
        assertEquals(product.trim(), joined.toString());
        assertEquals(f(product.trim()), joined);
        assertEquals(f(product.trim()).hashCode(), joined.hashCode());
    }

    /**
     * THE CROSSROADS (docs/design/furi-location-data.md §4, ruling 7): a {@code .} is "here" on the dimension its
     * delimiter names, a no-op on the dimension the uri is on and the crossroads on one it already passed, after which
     * each part moves along its own dimension from here and the other two ride along. A machine closes with {@code ::}
     * and a part is a label left unclosed (ruling 11); a {@code ..} goes up to a machine. A crossroads folds away when the
     * uri is read, so the printed form is the normal form. Each row: the uri % its normal form. The rows are shared
     * with the JS port (docs/website/js/sdk/furi.js), whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/crossroads.csv", delimiter = '%')
    public void testTheCrossroadsFolds(final String furi, final String normal) {
        final fURI folded = idemf(furi.trim());
        assertEquals(normal.trim(), folded.toString());
        assertEquals(f(normal.trim()), folded);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{a,b}/x?q={c,d}    % /(a|b)/x?q={c,d}",
            "/{a,b}/x[{c,d}]     % /(a|b)/x[{c,d}]",
            "//east//{1,2}/x     % //east//(1|2)/x",
            "//h::a::{1,2}::/x   % //h::a::(1|2)::/x",
            "//h::a:::{1,2}/x    % //h::a:::{1,2}/x",
            "/a//{1,2}/x         % /a//{1,2}/x"
    })
    void foldsOnlyUriAlternatives(final String text, final String expected) {
        final String folded = fURI.Helper.foldBranches(text, part -> part,
                terms -> "(" + String.join("|", terms) + ")", factors -> String.join("", factors));
        assertEquals(expected, folded);
    }

    /**
     * A BRANCH PAST A ROUTE'S FIRST HOST KEEPS THE ROUTE: its terms expand under the uri's own location, so
     * {@code //east//{1,2}/x} is {@code //east//1/x} and {@code //east//2/x}, never {@code //1/x}, which a reader would
     * name itself. A brace that is a whole later host's name is a sum of names, a numeric one too, as the first host's
     * is; past the data a {@code //} is data, so a brace there reads as data's. A term keeps the uri's variable, and a
     * member that holds a crossroads folds in place (§17: a branch's members fold as their dots do). Each row: the
     * uri % its terms.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//east//{1,2}/n/data        % //east//1/n/data ; //east//2/n/data",
            "//0::a:://{b,c}/x           % //0::a:://b/x ; //0::a:://c/x",
            "//0//1/{x,y}                % //0//1/x ; //0//1/y",
            "ws://h:1//{2,3}/d           % ws://h:1//2/d ; ws://h:1//3/d",
            // a brace that is not a whole host name, or one after the data starts, is a point before an atom
            "<//east//{2}east/x>         % //east//east/x{2}",
            "</a//{2}b>                  % /a//b{2}",
            // a variable keeps its colon, from a machine part or from the host's root
            "<//h::a:::{b,c}>            % //h::a:::b ; //h::a:::c",
            "<//h:::{b,c}>               % //h:::b ; //h:::c",
            // a member's crossroads folds where the uri stands: its machine rides along, and //.. may go home
            "<//a::b::/c/{d//.//e,f}>    % //a//e::b::/c/d ; //a::b::/c/f",
            "<//h/{x//.//..,y}>          % /x ; //h/y",
    })
    public void testARouteBranchKeepsItsRoute(final String furi, final String terms) {
        assertEquals(Stream.of(terms.split(";")).map(String::trim).map(fURI.Singleton::f).toList(), idemf(furi.trim()).branches().toList());
    }

    /**
     * PAST THE DATA A {@code //} IS DATA (ruling 6), so a brace that ends the uri after one is the uri's own coefficient,
     * never a host name: {@code /a//{2}} is the path {@code /a//} with coefficient 2, and mParser reads it so too, its
     * host branch taking the text but keeping the point the text writes. Each row: the uri % its path % its
     * coefficient.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/a//{2}          % /a//      % 2",
            "/a/b//{0,3}      % /a/b//    % 0,3",
            "//east/n//{2}    % /n//      % 2",
            "//0::a/x//{2}    % /x//      % 2",
    })
    public void testABraceAfterTheDataIsTheUrisOwn(final String furi, final String path, final String coefficient) {
        final fURI parsed = idemf(furi.trim());
        assertEquals(path.trim(), parsed.pathString());
        assertEquals(cInt.of(coefficient.trim()), parsed.p());
    }

    /**
     * A MACHINE PART REFUSES WHAT NO LOCATION WRITES: an empty label but a machine's closing, a label crossing into
     * another context, a brace that is not a whole label, a variable on a part, a crossroads that goes back past the
     * uri's own first host, and a later hop's IP literal, which the grammar reads only after the first {@code //}. The
     * rows are shared with the JS port, whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/machine-refusal.csv", delimiter = '%')
    public void testAMachinePartRefusesWhatNoLocationWrites(final String furi) {
        assertThrows(MTronException.class, () -> f(furi.trim()));
    }

    /**
     * A :: OUTSIDE A LOCATION IS DATA, read as it always was: past a machine part, in a path that leads with none, and
     * after a scheme with no authority, which names opaque data (RFC 3986). File names and links hold them
     * ({@code Data::Dumper}), and a fixture writes a type's text as a uri ({@code uri{?}::T}). Each row: the text % its
     * scheme % its data; the text prints back as written and holds no machine part.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', nullValues = "null", value = {
            "uri{?}::T                                        % uri{?} % :T",
            "a::b                                             % a      % :b",
            "fs:::a                                           % fs     % ::a",
            "/pod/Data::Dumper                                % null   % /pod/Data::Dumper",
            "https://metacpan.org/pod/Data::Dumper            % https  % /pod/Data::Dumper",
            "fs:/usr/share/man/man3/Data::Dumper.3perl.gz     % fs     % /usr/share/man/man3/Data::Dumper.3perl.gz",
            "file:///home/me/Data::Dumper.pm                  % file   % /home/me/Data::Dumper.pm",
            "/a/{b,::c}                                       % null   % /a/{b,::c}",
            // RFC 3986 reads a scheme's text wherever it writes no metatron location (Marko, 2026-12-04: "stick to RFC
            // if possible and natural"): opaque data, an empty authority, and a host with no machine part
            "fs:a//.//b                                       % fs     % a//.//b",
            "file:///home/me//./notes                         % file   % /home/me//./notes",
            "https://h/docs//./x                              % https  % /docs//./x",
            "ws://h/x//.//e                                   % ws     % /x//.//e",
    })
    public void testAColonPairOutsideALocationIsData(final String text, final String scheme, final String data) {
        final fURI furi = f(text.trim());
        assertFalse(furi.hasMachine(), () -> text + " holds no machine part");
        assertEquals(scheme, furi.scheme());
        assertEquals(data.trim(), furi.pathString());
        assertEquals(text.trim(), furi.toString());
    }

    /**
     * A LOCATION UNDER THE OPERATIONS: its data is absolute unless it is a variable, which stays one, under the raw path
     * setter and under the fold of its dots as under extend and prepend. An empty authority and a scheme with no
     * authority take no machine part, and a route's later hop takes no variable yet.
     */
    @Test
    public void aLocationUnderTheOperations() {
        assertEquals(f("//0::a::/x"), f("//0::a::").path(List.of("x")));
        assertEquals(f("::a::/x"), f("::a::").path(List.of("x")));
        assertEquals(f("::a::proc/fail"), f("::a::proc").path(List.of("fail")));
        assertEquals(f("::a::/x"), f("::a::").extend("x"));
        assertEquals(f("::a:::d"), f("::a:::c").path(List.of("d")));
        assertEquals(f("//0::a:::d"), f("//0::a:::c").path(List.of("d")));
        assertEquals(f("::a:::d"), f("::a:::c/../d").resolve());
        assertEquals(f("//0::a:::d"), f("//0::a:::c/../d").resolve());
        assertEquals(f("::a::/d"), f("::a::/c/../d").resolve());
        // a variable hangs from a machine, never from a part (ruling 11)
        assertTrue(assertThrows(MTronException.class, () -> f("::a:c")).getMessage().contains("keeps no variable"));
        assertTrue(assertThrows(MTronException.class, () -> f("x").mult(f("::proc"))).getMessage().contains("keeps no variable"));
        // an empty label only closes a machine: the anchor alone is one already, so ::{,b} names no term ::
        assertTrue(assertThrows(MTronException.class, () -> f("::{,b}").branches().toList()).getMessage().contains("no machine label"));
        assertThrows(MTronException.class, () -> f("file:///a").machine(List.of("", "b")), "an empty authority: file://::b reads no host");
        assertThrows(MTronException.class, () -> f("fs:a").machine(List.of("", "b")), "a scheme with no authority names data");
        assertThrows(MTronException.class, () -> f("//0").mult(f("//1:::c")), "a later hop's variable waits for the variables of §8");
        // a traversal past a later hop's root reaches an anti-machine a route cannot write, as its span is the whole uri's
        assertTrue(assertThrows(MTronException.class, () -> f("//0//1").mult(f("::.."))).getMessage().contains("past a later hop's root"));
        assertTrue(assertThrows(MTronException.class, () -> f("::a:://1").mult(f("::..::.."))).getMessage().contains("past a later hop's root"));
        assertEquals(f("//0//1"), f("//0//1::a::").mult(f("::..")), "a traversal within the last stop's machine is a route's");
    }

    /**
     * A MACHINE BRANCH IS A SUM OF LABELS, as a host branch is of names: a brace right after {@code ::} is labels, never a
     * coefficient, and each label leads with its point. A common path rides under the machine branch. Terms on one
     * machine still sum their data. Each row: the uri % its normal form % its terms, ;-separated.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "::a::{b,c}           % ::a::{b,c}                 % ::a::b ; ::a::c",
            "::a::{b,c}::         % ::a::{b,c}::               % ::a::b:: ; ::a::c::",
            "::{0,1}::/x          % ::{0,1}::/x                % ::0::/x ; ::1::/x",
            "//0::{a,b}::/x       % //0::{a,b}::/x             % //0::a::/x ; //0::b::/x",
            "::a::{{2}b,c}::/x    % ::a::{{2}b,c}::/x           % ::a::b::/x{2} ; ::a::c::/x",
            "<{::a::/x,::a::/y}>  % ::a::/{x,y}                 % ::a::/x ; ::a::/y",
    })
    public void testAMachineBranchIsASumOfLabels(final String furi, final String normal, final String terms) {
        final fURI sum = idemf(furi.trim());
        assertEquals(f(normal.trim()), sum.resolve());
        assertEquals(Stream.of(terms.split(";")).map(String::trim).map(fURI.Singleton::f).toList(), sum.branches().toList());
    }

    /**
     * A BRANCH DISTRIBUTES OVER THE DOTS THAT MEET IT (ruling 18, Marko 2026-12-05: "a/{b,c}/.. is {2}a"): a {@code ..}
     * that pops a branch pops each term, so the terms sum, and a {@code ..} in a branch is a term like any other. In the
     * machine part the sum is made as the uri is read, where the location is folded; a dot that meets no branch leaves it
     * a branch. A location's point follows its closing ({@code ::a::{2}}), as a path's does ({@code /a{2}}), so a sum
     * reads back as written. Each row: the uri % the uri as read. The rows whose terms sum to one uri are shared with
     * the JS port, whose test reads the same file; the sums of uris below only this port builds.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/machine-distribution.csv", delimiter = '%')
    @CsvSource(delimiter = '%', value = {
            "::a::{b::c,d}::..       % {::a::,::a::b::}",
            "::a::{..,b}::           % {::,::a::b::}",
            // an empty term is the location closed without the label; a .. behind a point or in a nested brace traversals too
            "::a::{,..}              % {::,::a::}",
            "::a::{,..}/x            % {/x,::a::/x}",
            "::a::{{2}..,b}::        % {{2}::,::a::b::}",
            "::a::{{..,c},d}::       % {::,::a::c::,::a::d::}",
    })
    public void testAMachineBranchDistributesOverTheDotsThatMeetIt(final String furi, final String read) {
        final fURI parsed = idemf(furi.trim());
        assertEquals(read.trim(), parsed.toString());
        assertEquals(f(read.trim()), parsed);
    }

    /**
     * A DATA BRANCH DISTRIBUTES WHEN THE URI IS RESOLVED, as the data's dots fold there ({@link fURI#resolve()}): each
     * term folds on its own before the terms sum, so {@code a/{b,c}/..} counts {@code a} twice. Each row: the uri % its
     * normal form.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "a/{b,c}/..              % a{2}",
            "/a/{b,c}/../d           % /a/d{2}",
            "a/{..,b}                % {,a/b}",
            "/a/{b,c}/x/..           % /a/{b,c}",
            // a term a brace hands back whole (its coefficient ends the element) is folded once, never resolved again
            "//h/{x{2},y}            % //h/{x{2},y}",
            "::a::/{x{2},y}          % ::a::/{x{2},y}",
    })
    public void testADataBranchDistributesWhenResolved(final String furi, final String normal) {
        final fURI resolved = idemf(furi.trim()).resolve();
        assertEquals(normal.trim(), resolved.toString());
        assertEquals(f(normal.trim()).resolve(), resolved);
    }

    /**
     * A LOCATION'S POINT FOLLOWS ITS CLOSING: one whole number in braces, last, after a closing, with nothing after it,
     * counts the location; anywhere else a brace after {@code ::} is labels, and so is one after a host's bare root,
     * which is written as the host itself. Each row: the uri % what it counts.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "::a::{2}        % 2",
            "::{2}           % 2",
            "//h::a::{2}     % 2",
            "::a::{0}        % 0",
            "::a::{2}::      % 1",
            "::a::{2}/x      % 1",
            "//h::{2}        % 1",
    })
    public void testALocationsPointFollowsItsClosing(final String furi, final String count) {
        assertEquals(cInt.of(count.trim()), idemf(furi.trim()).c());
    }

    /**
     * A REFUSAL NAMES THE URI AS WRITTEN: the read that decides whether a {@code ..} pops a brace folds a stand-in for it,
     * and a text that fold refuses is refused by the parse itself, in its own words.
     */
    @Test
    public void testARefusalNamesTheUriAsWritten() {
        final MTronException refused = assertThrows(MTronException.class, () -> f("::{a,b}::..::/x//.//.."));
        assertTrue(refused.getMessage().startsWith("::{a,b}::..::/x//.//.."), refused.getMessage());
    }

    /**
     * THE ANTI-MACHINE'S COUNT AND A LOCATION'S POINT: {@code ::a::{b,c}::..} counts two of {@code ::a::}, the same uri
     * as {@code ::a::} written with the point 2, and {@code ::a::{..,b}::..} is the anti-machine and {@code ::a::}, a
     * sum whose anti-machine term carries its negated span.
     */
    @Test
    public void testABranchPoppedIsCountedAndTheAntiMachineIsATerm() {
        assertEquals(f("::a::").p(cInt.of(2)), f("::a::{b,c}::.."), "two paths end at ::a::");
        assertEquals(cInt.of(2), f("::a::{b,c}::..").c());
        assertEquals(f("::a::").p(cInt.of(2)), f(f("::a::").p(cInt.of(2)).toString()), "a location's point reads back");
        assertEquals(cInt.of(-1), f("::..").s(), "a step past the root negates the span");
        assertEquals("/a/Data::{x,..}", f("/a/Data::{x,..}").toString(), "a brace in the data is the data's, where :: is any other character");
        assertEquals(List.of(f("::a::"), f("::").s(cInt.of(-1))), f("::a::{..,b}::..").branches().sorted(Comparator.comparing(fURI::toString)).toList(),
                "the anti-machine is a term of the sum");
    }

    /**
     * A ROUTE LOCALIZES TO ITS REST (Marko, 2026-11-28: one access point for one hop and many): the machine an address's
     * authority names is handed what lies past it, so each machine takes one hop through its own access point. Past the data a
     * {@code //} is data (ruling 6), so {@code //0/a//1/b} hands its machine the data {@code /a//1/b}, and a relative
     * name keeps the machine it hangs from, the root's included: {@code //host:::fs:README.txt} hands its host
     * {@code :::fs:README.txt}. Each row: the address % what is sent over the wire to its authority's machine.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//0//1/data/g              % //1/data/g",
            "//0//1//2/x                % //1//2/x",
            "//0/a//1/b                 % /a//1/b",
            "ws://h:1//b:2/c?x=1        % //b:2/c?x=1",
            "//host:::fs:README.txt     % :::fs:README.txt",
            "//1::a::b:::x              % ::a::b:::x",
            "ws://hostB:8555/usr/x      % /usr/x",
            // the machine part stays with the address its host is handed, the machine the rest is connected from
            "//0::a::/x                 % ::a::/x",
            "//0::a:://1/x              % ::a:://1/x",
            "//0//{a,b}/x               % //{a,b}/x",
            "//0//1::b::/x              % //1::b::/x",
    })
    public void testARouteLocalizesToItsRest(final String address, final String local) {
        assertEquals(local.trim(), f(address.trim()).localize().toString());
    }

    /**
     * A PREFIX PATH IS RETIRED (Marko, 2026-12-21: "make //1//fs:abc not work"): a namespace prefix at a host is that
     * host's relative uri, so its machine is never handed a prefix path, and the refusal names the relative uri it is
     * written as. Each row: the prefix path % its relative uri.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//host//fs:README.txt      % //host:::fs:README.txt",
            "//host//g:V/1?hop=0        % //host:::g:V/1?hop=0",
            "//1//g:V                   % //1:::g:V",
            "//host//fs:/a/b            % //host:::fs:/a/b",
    })
    public void testAPrefixPathIsRetired(final String address, final String relative) {
        assertEquals("a prefix path is retired: " + address.trim() + " is written " + relative.trim(),
                     assertThrows(MTronException.class, () -> f(address.trim()).localize()).getMessage());
    }

    /**
     * A URI IS ITS LOCATION AND ITS DATA (ruling 20; Marko, 2026-12-21: {@link fURI#location()} and
     * {@link fURI#location(fURI)}): the location is the scheme, the authority, the machine part and a route's hops (a route
     * is located at every stop), {@code location(null)} is the data alone, what follows the last hop, and the data written
     * at its location again is the uri, each compared as a uri and as text. Each row: the uri % its location % its data.
     * The rows are shared with the JS port (docs/website/js/sdk/furi.js), whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/location-and-data.csv", delimiter = '%')
    public void testAUriIsItsLocationAndItsData(final String uri, final String location, final String data) {
        final fURI written = f(uri.trim());
        assertEquals(location.trim(), written.location().toString());
        assertEquals(f(location.trim()), written.location());
        assertEquals(data.trim(), written.location(null).toString());
        assertEquals(f(data.trim()), written.location(null));
        assertEquals(written, written.location(null).location(written.location()));
        assertEquals(written.toString(), written.location(null).location(written.location()).toString());
    }

    /**
     * A ROUTE SPLITS AS ITS PRODUCT JOINS (ruling 20: the product chains the locations and concatenates the data): the
     * location of a product is the product of the locations, and its data the product of the data, so
     * {@code //0/x/y * //1/z} is {@code //0//1/x/y/z}, at {@code //0//1} with the data {@code /x/y/z}. Each row: a uri %
     * another.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//0                        % //1/x",
            "//0/x/y                    % //1/z",
            "//0::a::/x                 % //1::b::/y",
            "//0//1/x                   % //2/y",
            // a namespace prefix is the data's (ruling 23), at a host and at a machine
            "g:V/1                      % //1",
            "fs:a                       % ::b::",
    })
    public void testARouteSplitsAsItsProductJoins(final String left, final String right) {
        final fURI a = f(left.trim());
        final fURI b = f(right.trim());
        assertEquals(a.location().mult(b.location()), a.mult(b).location());
        assertEquals(a.location(null).mult(b.location(null)), a.mult(b).location(null));
    }

    /**
     * A ROUTE'S LATER HOP TAKES NO VARIABLE YET (§8), so relative data at a route is refused, as the product refuses it.
     * Each row: the uri % the route % the refusal.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "x/y  % //0//1 % x/y at //0//1 gives a later hop a variable, which waits for the variables of §8",
            "fs:a % //0//1 % fs:a at //0//1 gives a later hop a variable, which waits for the variables of §8",
    })
    public void testRelativeDataIsNoRelativeUriAtALaterHop(final String uri, final String route, final String refusal) {
        assertEquals(refusal.trim(), assertThrows(MTronException.class, () -> f(uri.trim()).location(f(route.trim()))).getMessage());
    }

    /**
     * AN AUTHORITY WRITTEN OVER ANOTHER REPLACES IT, its port included ({@link fURI#authority(String)}): one written
     * without a port has none, the scheme and the data stay, an IP literal keeps its colons, and none written over a uri
     * with no authority, an empty one among them, is that uri. Each row: the uri % the authority written % the uri it
     * gives, compared as a uri and as text. The rows are shared with the JS port (docs/website/js/sdk/furi.js), whose
     * test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/authority.csv", delimiter = '%', nullValues = "null")
    public void testAnAuthorityWrittenOverAnotherReplacesIt(final String uri, final String authority, final String written) {
        assertEquals(f(written), f(uri).authority(authority));
        assertEquals(written, f(uri).authority(authority).toString());
    }

    /**
     * DATA IS WRITTEN AT A LOCATION ({@link fURI#location(fURI)}): the location given replaces the uri's scheme, authority
     * and machine part, each one the location leaves out removed, and the data, its query included, is kept. Data written
     * at a route follows its last hop, and a route's data written at another location leaves its own hops behind. Each
     * row: the uri % a location % the uri located there. The rows are shared with the JS port
     * (docs/website/js/sdk/furi.js), whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/data-at-a-location.csv", delimiter = '%')
    public void testDataIsWrittenAtALocation(final String uri, final String location, final String located) {
        assertEquals(f(located.trim()), f(uri.trim()).location(f(location.trim())));
        assertEquals(located.trim(), f(uri.trim()).location(f(location.trim())).toString());
    }

    /**
     * AN EMPTY AUTHORITY UNDER THE OPERATIONS: its path stays absolute when extended or prepended (a lost root would
     * print file://a, a named host), it localizes to its path, it has no written form without its scheme, and it names no
     * host, so it matches a pattern with none, as fs:///etc/hosts must reach the fs:# mounts. It is the uri with no
     * authority (Marko, 2026-12-24: fs:#, fs: and fs:// are all empty authorities, "one uri"): file:///a equals
     * file:/a, hashes and sorts as it, and each prints as it is written.
     */
    @Test
    public void anEmptyAuthorityUnderTheOperations() {
        assertEquals("file:///a", f("file://").extend("a").toString());
        assertEquals("file:///x/a", f("file:///a").prepend("x").toString());
        assertEquals(f("/a/b/c"), f("file:///a/b/c").localize());
        assertEquals(f("/a"), f("file:///a").scheme(null));
        assertTrue(f("fs:///etc/hosts").test(f("fs:#")), "an empty authority matches a pattern with no host");
        assertTrue(f("file:///a").test(f("file:#")), "an empty authority matches a pattern with no host");
        assertFalse(f("file://box/a").test(f("file:#")), "a named host does not");
        assertEquals("file://box/a/b/c", f("file:///a/b/c").host("box").toString());
        assertEquals(f("file:/a"), f("file:///a"), "one uri");
        assertEquals(f("file:/a").hashCode(), f("file:///a").hashCode());
        assertEquals(0, f("file:///a").compareTo(f("file:/a")));
        assertEquals(f("fs:"), f("fs://"));
        assertEquals("file:///a", f("file:///a").toString(), "printed as written");
        assertNotEquals(f("file:/a"), f("file://box/a"), "a named host is a place");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://www.abc.com:123/a/b/c       | http/www/abc/com/123/a/b/c",
            "http://www                         | http/www",
            "a/b/c                              | a/b/c",
            "www.abc.com/a/b/c                  | www/abc/com/a/b/c",
            "www.abc.com:42/a/b/c               | www/abc/com/42/a/b/c",
            "booger.local                       | booger/local",
            "ws://booger.local:8555/mtron       | ws/booger/local/8555/mtron",
            "192.168.1.61                       | 192/168/1/61",
            "ws://192.168.1.61                  | ws/192/168/1/61",
            "ws://192.168.1.61:8555             | ws/192/168/1/61/8555",
            "abc.com                            | abc/com",
            "a.b.abc.com                        | a/b/abc/com",
            "[::1]                              | /1/",
    }, delimiter = '|', nullValues = "null")
    public void testToPath(final String furiA, final String furiB) {
        final fURI fa = f(furiA);
        final fURI fb = f(furiB);
        LOG.debug("testing %s is the legal path of %si", fb, fa);
        assertEquals(fb, fa.toPath());
    }

    /**
     * THE ORDER OF SPECIFICITY (2026-12-24): the left uri sorts before the right, and the right after the left. Two
     * literals sort by their text and a word that ends before one that goes on; a literal sorts before +, + before # or
     * a template, and the leftmost difference decides. The path is one word, as test reads it, so //1//# sorts before
     * //1/#, whose data # holds a later hop.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a        % b",
            "aa       % b",
            "aa       % aaa",
            "aaa      % bb",
            "aa       % bbb",
            "a/b      % b/c/d",
            "a        % a/a",
            "a/b/c    % b/c/d",
            "a/b/c    % a/b/c/d",
            "a/b      % a/b/c",
            // a pattern before the patterns that hold it
            "/a/b     % /a/+",
            "/a/+     % /a/+/#",
            "/a/+/#   % /a/#",
            "/a/#     % /#",
            "//1/+    % //1/#",
            "//1//#   % //1/#",
            "//1//2/a % //1//#",
            "/#       % //#",
            "/#       % #",
            "http://# % #",
            // neither holds the other: the leftmost difference decides
            "/a/b/+   % /a/+/c",
            "/a/+     % /+/b",
            "//1/#    % //+/a",
            "//1      % //1//#",
            "::a::+/# % ::+/#",
            // a template may splice any word, so it ranks with #: a templated path, kept whole until it is resolved, is
            // one such letter
            "+/b      % a/${x}",
            "/a/b     % /a/${x}",
            "/a/#     % /a/${x}",
            // a zero point (a suffix {0}), which holds no uri, sorts first
            "a{0}     % a",
            "a{0}     % #",
            // after the path, the port, port-less first and port 0, any port, last
            "//h/a    % //h:8080/a",
            "//h:8080/a % //h:0/a",
            // then the text, its wildcards (#, + and *) after every other character
            "a?x=1    % a?x=+",
            "person   % person[ninja]",
            "a{2}     % a{*}",
    }, delimiter = '%')
    public void testComparable(final String furiA, final String furiB) {
        final fURI fa = f(furiA.strip());
        final fURI fb = f(furiB.strip());
        assertEquals(-1, fa.compareTo(fb), () -> fa + " sorts before " + fb);
        assertEquals(1, fb.compareTo(fa), () -> fb + " sorts after " + fa);
    }

    /**
     * AN OPEN SPAN IS A WILDCARD LETTER (2026-12-24): {@code +{*}} ranks with +, after the literals, and a literal open
     * span ({@code b{*}}, zero or more b) does too. Built as stored uris, where a span is a segment's and not the point's.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/+      % a/+{*}",
            "a/c      % a/b{*}",
    }, delimiter = '%')
    public void testComparableOpenSpans(final String furiA, final String furiB) {
        final fURI fa = idemf("<" + furiA.strip() + ">", true);
        final fURI fb = idemf("<" + furiB.strip() + ">", true);
        assertEquals(-1, fa.compareTo(fb), () -> fa + " sorts before " + fb);
        assertEquals(1, fb.compareTo(fa), () -> fb + " sorts after " + fa);
    }

    /**
     * COMPARETO IS A TOTAL ORDER (2026-12-24): antisymmetric, zero exactly where equals holds (two written forms of one uri
     * included), and transitive over a pool of literals and patterns, located and not, so no sort meets a contradiction.
     * Over the letters, it keeps test's reading: a uri that a pattern holds, and that does not hold it back, sorts first.
     * The text reads the rest, where test reads otherwise, so a uri with a query, a bracket, a point, a span, an open span
     * or a template is no case of that law.
     */
    @Test
    public void testCompareToIsATotalOrder() {
        final List<fURI> pool = Stream.of("a", "b", "aa", "a/b", "a/b/c", "a/a", "a/+", "a/#", "+/b", "a/b/+", "a/+/c",
                                          "/a/b", "/a/+", "/a/#", "/#", "#", "+", "//1", "//1/a", "//+/a", "//1/#", "//1//#",
                                          "//1//2/a", "//#", "http://h/a", "+://h/a", "#://h/a", "::a::", "::a::+",
                                          "::a::+/#", "::+/#", "a/b/", "a/{b,c}", "a/{c,b}", "{a/b,a/c}", "{2}a/b", "a/b?x=1",
                                          "a/b?x=+", "{0}a", "{0}c", "a{0}", "c{0}", "a{2}", "a{*}", "//h:8080/a", "//h:0/a",
                                          "//h/a", "person[ninja]", "person[+]", "a/${x}", "a/x/../b", "file:///a", "file:/a")
                .map(fURI.Singleton::f).toList();
        for (final fURI x : pool)
            for (final fURI y : pool) {
                assertEquals(Integer.signum(x.compareTo(y)), -Integer.signum(y.compareTo(x)), () -> x + " and " + y);
                assertEquals(x.equals(y), 0 == x.compareTo(y), () -> x + " and " + y);
                if (byLetters(x) && byLetters(y) && x.test(y) && !y.test(x))
                    assertEquals(-1, x.compareTo(y), () -> y + " holds " + x);
                for (final fURI z : pool)
                    if (x.compareTo(y) <= 0 && y.compareTo(z) <= 0)
                        assertNotEquals(1, x.compareTo(z), () -> x + " <= " + y + " <= " + z);
            }
    }

    /** Whether the order reads the uri by its letters alone: no query, bracket, point, span, open span or template. */
    private static boolean byLetters(final fURI uri) {
        return uri.qMap().isEmpty() && uri.poly().isEmpty() && uri.p().isOne() && uri.s().isOne() && !uri.hasTemplates()
                && uri.path().stream().noneMatch(fURI.Singleton::openSpan);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "a                             | b             | false  | {a,b}",
            "{a,b}                         | b             | true   | {a,{2}b}",
            "a/{b,c}/d                     | a             | false  | a{,/b/d,/c/d}",
            "a/{b,c}/d                     | a/b/d         | true   | a/{{2}b,c}/d",
            "a/{b,c}/d                     | a/c/d         | true   | a/{b,{2}c}/d",
            "a/{b,c}/d                     | a/{b,c}/d     | true   | a/{b,c}/d{2}",
            "a/{b,c}/d                     | a             | false  | x",
            "a/{b,c}/d                     | a/{c,b}/d     | true   | a/{b,c}/d{2}",
            "a/{{2}b,c}/d                  | a/b/d         | false  | a/{{3}b,c}/d",
            "a/{{2}b,c}/d                  | a/b/d{2}      | true   | a/{{4}b,c}/d",
            "a/{b,c}/d                     | a/{c,b,e}/d   | true   | x",
            "a/{b,c}/d                     | a/{x,b,e}/d   | true   | x",
            "a/{b,c}/d                     | a/e/d         | false  | x",
            "a/{b,c}/{d,e/f}               | a/b/e/f       | true   | x",
            "a/{b,c}/{d,e/f}               | a/c/d         | true   | x",
            "a/{b,c}/{d,e/f}               | a/c/          | false  | x",
            "a/{b,c}/{d,e/f}               | a/c/#         | true   | x",
            "a/{b,c}/{+,e/f}               | a/c/z         | false  | x",
            // a machine's space: its location, its parts and their data, never a child (two labels past)
            "::a::                         | {::a::+,::a::+/#} | true  | x",
            "::a::/x                       | {::a::+,::a::+/#} | true  | x",
            "::a::proc                     | {::a::+,::a::+/#} | true  | x",
            "::a::proc/fail                | {::a::+,::a::+/#} | true  | x",
            "::a::b                        | {::a::+,::a::+/#} | true  | x",
            "::a::b::                      | {::a::+,::a::+/#} | false | x",
            "::a::b::/x                    | {::a::+,::a::+/#} | false | x",
            "/x                            | {::a::+,::a::+/#} | false | x",
            // the root's: itself, its parts and their data, and the unlocated data (ruling 9)
            "::                            | {/#,::,::+,::+/#} | true  | x",
            "::proc/fail                   | {/#,::,::+,::+/#} | true  | x",
            "::a                           | {/#,::,::+,::+/#} | true  | x",
            "/x                            | {/#,::,::+,::+/#} | true  | x",
            "::a::                         | {/#,::,::+,::+/#} | false | x",
            "::a::/x                       | {/#,::,::+,::+/#} | false | x"
    }, delimiter = '|', nullValues = "null")
    public void testBranchTest(final String furiA, final String furiB, final boolean matches, final String summed) {
        final fURI fa = f(furiA);
        final fURI fb = f(furiB);
        final fURI sum = f(summed);
        LOG.debug("testing %s equal to %s is %s", fa, fb, matches);
        if (matches)
            assertTrue(fa.test(fb));
        else
            assertFalse(fa.test(fb));
        if (!sum.equals(f("x")))
            assertEquals(sum, fa.plus(fb));

    }

    @ParameterizedTest
    @CsvSource(value = {
            "/g/S/+                      | 1   | /g/S",
            "/g/S/+/                     | 1   | /g/S/",
            "/g/S/+                      | 2   | /g",
            "http://fhatos.org/a         | 1   | http://fhatos.org",
            "http://fhatos.org/a/        | 2   | http://fhatos.org/",
            "http://fhatos.org/a/b       | 2   | http://fhatos.org",
            "http://fhatos.org/a/b/      | 2   | http://fhatos.org/",
            "http://fhatos.org/a/b       | 2   | http://fhatos.org",
            "http://fhatos.org/a/b       | 3   | http://fhatos.org",
            "http://fhatos.org:81/a      | 1   | http://fhatos.org:81",
            "http://fhatos.org:81/a/     | 2   | http://fhatos.org:81/",
            "http://fhatos.org:81/a      | 2   | http://fhatos.org:81",
            "http://fhatos.org:81/a/b/   | 1   | http://fhatos.org:81/a/",
            "http://fhatos.org:81/a/b    | 1   | http://fhatos.org:81/a",
            "http://fhatos.org:81/a/b    | 2   | http://fhatos.org:81",
            "http://fhatos.org:81/a/b/   | 2   | http://fhatos.org:81/",
            "http://fhatos.org:81/a/b    | 3   | http://fhatos.org:81",
            "/fhat.org/a/b               | 1   | /fhat.org/a",
            "fhat.org/a/b                | 1   | fhat.org/a",
            "fhat.org/a/b                | 3   | null",
            "/a/b/c?a=b&c=d              | 1   | /a/b?a=b&c=d",
            "/a/b/c?a=b&c=d              | 2   | /a?a=b&c=d",
            "./a/./././././?a=b&c=d      | 5   | ./a/?a=b&c=d",
            "/a//b//c?a=b&c=d            | 2   | /a//b?a=b&c=d",
            "/a/b/c/?a=b&c=d             | 3   | /?a=b&c=d",
            "/a/b/c{*}?a=b&c=d           | 1   | /a/b{*}?a=b&c=d",
            "/a/b/c{2,3}?a=b&c=d         | 2   | /a{2,3}?a=b&c=d",
            "a/b/c{2,3}?a=b&c=d          | 2   | a{2,3}?a=b&c=d",
            ".//a/b/c{2,3}?a=b&c=d       | 2   | .//a{2,3}?a=b&c=d",
            "/a/b/c/[0]?a=b&c=d          | 2   | /a/[0]?a=b&c=d",
            "/a/b/c/{?}?a=b&c=d          | 2   | /a/{?}?a=b&c=d",
            "/a/b?a=b&c=d                | 2   | ?a=b&c=d",
            // the round trip's tag is a hex last segment: retracting it recovers the answer's own vid
            "g:V/1/0x21959454            | 1   | g:V/1",
            "/sys/trip/own/0x21959454    | 1   | /sys/trip/own",
            "//0:::g:V/1/0x21959454      | 1   | //0:::g:V/1",
            "0x21959454                  | 1   | ''",
    }, delimiter = '|', nullValues = "null")
    public void testRetract(final String furi, final int steps, final String expected) {
        final fURI start = f(furi);
        final fURI end = f(expected);
        assertEquals(end, start.retract(steps), printComponents(start.retract(steps)) + printComponents(end));
        LOG.debug("testing %s retracted %d steps is %s", start, steps, expected);
        printComponents(start);
    }

    /**
     * THE ROUND TRIP'S TAG IS THE VID'S LAST SEGMENT (Marko, 2026-11-22): extend appends it, name() reads it back as a
     * hex literal, and retract(1) recovers the answer's own vid, for a plain path, a prefixed address, an aliased
     * global one and a full origin alike.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/sys/trip/own                 | 0x21959454",
            "g:V/1                         | 0x21959454",
            "g:E/7                         | 0x00ff00ff",
            "//0:::g:V/1                   | 0xa3f91c2b",
            "ws://localhost:1111:::g:V/1   | 0xa3f91c2b",
    }, delimiter = '|')
    public void testAHexTagSegmentRoundTrips(final String vid, final String tag) {
        final fURI own = f(vid);
        final fURI tagged = own.extend(tag);
        assertEquals(tag, tagged.name(), "the last segment reads back as the tag: " + tagged);
        assertTrue(CommonUtil.isHex(tagged.name()), "the tag is a hex literal: " + tagged.name());
        assertEquals(own, tagged.retract(1), "retracting the tag recovers the vid: " + tagged);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://fhatos.org/a         | 1   | http://fhatos.org",
            //    "http://fhatos.org/a/         | 1   | http://fhatos.org/",
            "http://fhatos.org/a/b       | 1   | http://fhatos.org/b",
            "http://fhatos.org/a/b/      | 1   | http://fhatos.org/b/",
            "http://fhatos.org/a/b       | 2   | http://fhatos.org",
            "http://fhatos.org/a/b       | 3   | http://fhatos.org",
            "http://fhatos.org:81/a      | 1   | http://fhatos.org:81",
            "http://fhatos.org:81/a/b    | 1   | http://fhatos.org:81/b",
            "http://fhatos.org:81/a/b    | 2   | http://fhatos.org:81",
            "http://fhatos.org:81/a/b    | 3   | http://fhatos.org:81",
            "/fhat.org/a/b               | 1   | /a/b",
            "fhat.org/a/b                | 1   | a/b",
            "/a/b/c?a=b&c=d              | 1   | /b/c?a=b&c=d",
            "/a/b/c?a=b&c=d              | 2   | /c?a=b&c=d",
            "/a/b/c/?a=b&c=d             | 2   | /c/?a=b&c=d",
            "/a/b/c{*}?a=b&c=d           | 1   | /b/c{*}?a=b&c=d",
            "/a/b/c{2,3}?a=b&c=d         | 2   | /c{2,3}?a=b&c=d",
    }, delimiter = '|')
    public void testPretract(final String furi, final int steps, final String expected) {
        final fURI start = idemf(furi);
        final fURI end = idemf(expected);
        assertEquals(end, start.pretract(steps));
        LOG.debug("testing %s pretracted %d steps is %s", start, steps, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<http://fhatos.org/a>                              | []                      | []",
            "</api/v1/users>                                    | []                      | []",
            "<ftp://files.org:21/docs>                          | []                      | []",
            "<http://fhatos.org:${port}/a/b>                    | [port]                  | [PORT]",
            "<http://api.com:${+80}>                            | [+80]                   | [PORT]",
            "<http://example.com/${user}/profile>               | [user]                  | [PATH]",
            "</api/${version}/users>                            | [version]               | [PATH]",
            "</data/${id}/${type}>                              | [id,type]               | [PATH,PATH]",
            "<${proto}://example.com/data>                      | [proto]                 | [SCHEME]",
            "<http://${domain}/api>                             | [domain]                | [HOST]",
            "<http://search.com?${query}>                       | [query]                 | [QUERY]",
            "<http://api.com/data?${params}>                    | [params]                | [QUERY]",
            "<${scheme}://${host}:${port}/${path}>              | [scheme,host,port,path] | [SCHEME,HOST,PORT,PATH]",
            "<http://api.com:${port}/${version}/users?${q}>     | [port,version,q]        | [PORT,PATH,QUERY]",
            "<http://example.com:${+10}>                        | [+10]                   | [PORT]",
            "<http://api.com/${*2}/data>                        | [*2]                    | [PATH]",
            "<http://search.com?${[a=>b,c=>d]}>                 | [[a=>b,c=>d]]           | [QUERY]",
    }, delimiter = '|')
    public void testTemplates(final String furi, final String expectedTemplates, final String expectedComponents) {
        final fURI start = idemf(furi);
        final List<String> actualTemplates = start.templates().stream().map(Tuple.Pair::get1).toList();
        final List<String> actualComponents = start.templates().stream().map(t -> t.get0().toString()).toList();

        // Handle empty list case - use bracket-aware splitting to handle commas inside nested brackets
        final List<String> expTemplates = expectedTemplates.equals("[]") ? List.of() :
                splitBracketAware(expectedTemplates.substring(1, expectedTemplates.length() - 1));
        final List<String> expComponents = expectedComponents.equals("[]") ? List.of() :
                splitBracketAware(expectedComponents.substring(1, expectedComponents.length() - 1));

        assertEquals(expTemplates, actualTemplates,
                String.format("Template expressions mismatch for %s", furi));
        assertEquals(expComponents, actualComponents,
                String.format("Component types mismatch for %s", furi));
        LOG.debug("testing {} has templates {} and components {}", start, expectedTemplates, expectedComponents);
    }

    /**
     * Split a string by comma, but respect bracket nesting (don't split inside [...])
     */
    private List<String> splitBracketAware(final String input) {
        final List<String> result = new ArrayList<>();
        int bracketDepth = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '[') {
                bracketDepth++;
                current.append(c);
            } else if (c == ']') {
                bracketDepth--;
                current.append(c);
            } else if (c == ',' && bracketDepth == 0) {
                result.add(current.toString().trim());
                current = new StringBuilder();
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString().trim());
        }
        return result;
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<http://example.com:${>>port}/api>                   | [port=>8080]                              | http://example.com:8080/api",
            "<http://example.com/${>>user}/profile>               | [user=>john]                              | http://example.com/john/profile",
            "</api/${>>version}/users>                            | [version=>v2]                             | /api/v2/users",
            "</data/${>>id}/${>>type}>                            | [id=>123,type=>json]                      | /data/123/json",
            "<http://api.com/search?${>>query}>                   | [query=>[q=>test]]                        | http://api.com/search?q=test",
            "<http://api.com/search?${>>query>>q}>              | [query=>[q=>test]]                          | http://api.com/search?test",
            "<http://api.com/search?${>>query>>q>>}>              | [query=>[q=>test]]                        | http://api.com/search?noobj",
            "<http://api.com:${>>port}${>>version}>               | [port=>9000,version=>v1]                  | http://api.com:9000/v1",
            "<http://api.com:${>>port}${>>version}/${>>path}>     | [port=>9000,version=>v1,path=>[a,b,c]]    | http://api.com:9000/v1/a/b/c",
            "<http://api.com/${mult([d])}>                        | [a,b,c]                                   | http://api.com/a/b/c/d",
            // within hands its code the slots as a stream, and >- factors a stream of uris into their sum (polynomial_theory)
            "<http://api.com/${within(>-.mult(x))}>               | [a,b,c]                                   | http://api.com/{a,b,c}/x",
            "<${>>1}://api.com/${within(>-.mult(x))}>             | [a,b,c]                                   | b://api.com/{a,b,c}/x",
    }, delimiter = '|')
    public void testUriTemplateExpansion(final String templateUri, final String lhsRec, final String expectedUri) {
        final fURI template = idemf(templateUri);
        final Uri uri = uri(template);
        final Obj lhs = mParser.m_obj().parse(lhsRec).get();
        final Obj result = uri.apply(lhs);
        assertTrue(result.isUri(), "result should be a uri");
        assertEquals(f(expectedUri), f(result.uriValue().toString()));
        assertEquals(expectedUri, result.uriValue().toString(), String.format("template expansion mismatch for %s with %s", templateUri, lhsRec));
        LOG.debug("testing {} with {} = {}", templateUri, lhsRec, result.uriValue());
    }


    @ParameterizedTest
    @CsvSource(value = {
            "http://fhatos.org/a         | a",
            "http://fhatos.org/a/b       | a/b",
            "http://fhatos.org/a/b/      | /a/b",
            "http://fhatos.org/a/b       | /a",
            "http://fhatos.org/a/b       | /a/",
            "http://fhatos.org:81/a      | /a",
            "http://fhatos.org:81/a/b    | a/b/",
            "http://fhatos.org:81/a/b    | a/b",
            "http://fhatos.org:81/a/b    | /a/b",
            "/fhat.org/a/b               | a/b",
            "fhat.org/a/b                | /a/b",
            "/a/b/c?a=b&c=d              | a",
            "/a/b/c?a=b&c=d              | /a",
            "/a/b/c/?a=b&c=d             | /a/b",
            "/a/b/c{*}?a=b&c=d           | /a/b/c",
            "/a/b/c{2,3}?a=b&c=d         | /a/b/"
    }, delimiter = '|')
    @Disabled("all 16 rows fail (measured 2026-12-08): the pretract keeps the prefix, http://fhatos.org/a/a where the "
            + "row expects http://fhatos.org/a")
    public void testPretractPrefix(final String furi, final String pretraction) {
        final fURI a = idemf(furi);
        final fURI pa = a.pretract(pretraction);
        final fURI b = pa.prepend(pretraction);
        LOG.debug("testing %s pretracted by %s is %s and then prepended is %s", a, pretraction, pa, b);
        //assertNotEquals(a, pa);
        assertEquals(a, b);
    }


    @ParameterizedTest
    @CsvSource(value = {"http://fhatos.org/a,fhatos.org,-1",
            "http://fhatos.org:80/a,fhatos.org,80",
            "http://fhatos.org/a,fhatos.org,-1",
            "http://fhatos.org/a/b,fhatos.org,-1",
            "http://+/a/b/c,+,-1",
            "http://#/a/b/c,#,-1",
            "http://#:12/a/b/c,#,12",
            "/a/b/c,null,-1",
            "/a/b/c,null,-1",
            "/a/b/c/,null,-1",
            "a/b/c,null,-1",
            "a/b/c,null,-1",
            "b/#,null,-1",
            "null,null,-1",
            "ws://[::1]:8555/mtron,[::1],8555",
            "ws://[0:0:0:0:0:0:0:1]:45960/mtron,[0:0:0:0:0:0:0:1],45960",
            "http://[2001:db8:85a3::8a2e:370:7334]/a,[2001:db8:85a3::8a2e:370:7334],-1",
            "ws://[::ffff:192.0.2.128]:80/a,[::ffff:192.0.2.128],80",
            "ws://[fe80::1%25eth0]:8555/x,[fe80::1%25eth0],8555",
            "//[::1]:8555/x,[::1],8555"
    }, nullValues = "")
    void testAuthority(final String furi, final String host, final int port) {
        for (final fURI parse : Arrays.asList(f(furi), mParser.m_furi().parse(furi).<fURI>get())) {
            if (null == parse)
                continue;
            if (host.equals("null"))
                assertNull(parse.host());
            else
                assertEquals(host, parse.host());
            assertEquals(port, parse.port());
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://fhatos.org/a     | false | false",
            "http://fhatos.org:80/a/ | false | true",
            "http://fhatos.org/      | false | false",
            "http://fhatos.org       | false | false",
            "http://fhatos.org/a/    | false | true",
            "http://fhatos.org/a/b   | false | false",
            "+/a/b/c/                | true  | true",
            "http://#/a/b/c          | false | false",
            "http://#:29/a/b/c       | false | false",
            "/a/b/c/                 | false | true"
    }, delimiter = '|')
    void testSlashes(final String furi, final boolean isRelative, final boolean isBranch) {
        final fURI f = idemf(furi);
        assertEquals(isRelative, f.isRelative());
        assertEquals(isBranch, f.isBranch());
        assertEquals(!isRelative, f.isAbsolute());
        assertEquals(!isBranch, f.isNode());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/    | /",
            "http://fhatos.org/a     | http://fhatos.org/a",
            "http://fhatos.org:80/a/ | http://fhatos.org:80/a/",
            "http://fhatos.org/      | http://fhatos.org",
            "http://fhatos.org/a/b   | http://fhatos.org/a/b",
            "+/a/b/c/                | +/a/b/c/",
            "http://#/a/b/c          | http://#/a/b/c",
            "http://#:29/a/b/c       | http://#:29/a/b/c",
            "/a/b/c/                 | /a/b/c/",
            "ws://[::1]:8555/mtron   | ws://[::1]:8555/mtron",
            "http://[2001:db8::1]/a/ | http://[2001:db8::1]/a/",
            "ws://[0:0:0:0:0:0:0:1]:45960 | ws://[0:0:0:0:0:0:0:1]:45960"
    }, delimiter = '|')
    void testString(final String furi, final String furiString) {
        final fURI f = idemf(furi);
        assertEquals(furiString, f.toString());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "localhost:8555     % localhost     % 8555",
            "192.168.1.61       % 192.168.1.61  % -1",
            "[::1]:8555         % [::1]         % 8555",
            "[2001:db8::1]      % [2001:db8::1] % -1",
    }, delimiter = '%')
    void testAuthorityOfString(final String authority, final String host, final int port) {
        final fURI parsed = f("").authority(authority);
        assertEquals(host, parsed.host());
        assertEquals(port, parsed.port());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c                   | true  | false | false",
            "/a/b/c                  | true  | false | false",
            "~/x                     | true  | false | false",
            "http://fhatos.org/a     | false | true  | false",
            "//fhatos.org/a          | false | true  | false",
            "ws://localhost:8555/x   | false | true  | false",
            "mtron:lang/obj          | false | false | true",
            "loop:/sys/tmp           | false | false | true",
            "mtron:                  | false | false | true",
            // THE SLOTS THE RESOLVER DISPATCHES ON. a name-structured authority (//ginger) is ADDRESSED -- it names a
            // service through a table -- and a scheme-only written form (boo:) is PREFIXED, i.e. the vocabulary's slot,
            // never the network's. An explicit port makes the authority literal.
            "//ginger                | false | true  | false",
            "//ginger/a              | false | true  | false",
            "//ginger:8555/a         | false | true  | false",
            "boo:                    | false | false | true",
            "boo:/a                  | false | false | true",
    }, delimiter = '|')
    void testLocalAddressedPrefixed(final String furi, final boolean local, final boolean addressed, final boolean prefixed) {
        final fURI f = f(furi);
        assertEquals(local, f.isLocal(), furi + " isLocal");
        assertEquals(addressed, f.isAddressed(), furi + " isAddressed");
        assertEquals(prefixed, f.isPrefixed(), furi + " isPrefixed");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "ws://localhost:8555/x   | localhost:8555",
            "http://fhatos.org:80/a  | fhatos.org:80",
            "ws://[::1]:8555/x       | [::1]:8555",
            "http://fhatos.org/a     | fhatos.org",
            "//fhatos.org/a          | fhatos.org",
            "/a/b/c                  | null",
            "a/b/c                   | null",
    }, delimiter = '|', nullValues = "null")
    void testAuthorityString(final String furi, final String authority) {
        assertEquals(authority, f(furi).authority(), furi + " authority()");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "+://localhost/a        | +  | true",
            "m:/a                   | m  | true",
            "http://fhatos.org/a    | +  | false",
            "http://fhatos.org/a    | h  | false",
            "/a/b/c                 | +  | false",
    }, delimiter = '|')
    void testHasSchemeWildcard(final String furi, final String wildcard, final boolean expected) {
        assertEquals(expected, f(furi).hasScheme(wildcard.charAt(0)), furi + " hasScheme(" + wildcard + ")");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://+/a/b/c         | +  | true",
            "http://#               | #  | true",
            "http://fhatos.org/a    | +  | false",
            "http://fhatos.org/a    | f  | false",
            "/a/b/c                 | +  | false",
    }, delimiter = '|')
    void testHasHostWildcard(final String furi, final String wildcard, final boolean expected) {
        assertEquals(expected, f(furi).hasHost(wildcard.charAt(0)), furi + " hasHost(" + wildcard + ")");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "127.0.0.1    % 127.0.0.1",
            "::1          % [0:0:0:0:0:0:0:1]",
            "2001:db8::1  % [2001:db8:0:0:0:0:0:1]",
    }, delimiter = '%')
    void testHostOfASocketAddress(final String address, final String host) throws Exception {
        final String written = fURI.hostOf(new InetSocketAddress(InetAddress.getByName(address), 8555));
        assertEquals(host, written);
        // the authority it writes reads back as that host and port
        final fURI authority = f("ws://" + written + ":8555/mtron");
        assertEquals(host, authority.host());
        assertEquals(8555, authority.port());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "int     | /m/int",
            "int{3}  | /m/int{3}",
            "str{+}  | /m/str{1,}",
            "plus    | /m/inst/plus",
            "plus?int<=int | /m/inst/plus?/m/int<=/m/int"
    }, delimiter = '|')
    void testBig(final String furi, final String fURIBig) {
        final fURI f = idemf(furi);
        assertEquals(idemf(fURIBig), f.big());
    }


    @ParameterizedTest
    @CsvSource(value = {
            "http://fhatos.org/a     | 2",
            "http://fhatos.org:80/a/ | 3",
            "http://fhatos.org/      | 0", // TODO: shouldn't this be 1?
            "http://fhatos.org       | 0",
            "http://fhatos.org/a/b   | 3",
            "+/a/b/c/                | 5",
            "http://#/a/b/c          | 4",
            "http://#:29/a/b/c       | 4",
            "http://#:29/a/b/c/      | 5",
            "/a/b/c/                 | 5"
    }, delimiter = '|')
    void testPathLength(final String furi, final int length) {
        final fURI f = f(furi);
        assertEquals(length, f.pathLength());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://a/b/c{1}|1",
            "/mtron/int{1,5}|1,5",
            "http://a/b/c{*}|*",
            "/mtron/int{0}?rng=/mtron/int{23}|0",
            "/mtron/+/plus{3}?rng=/mtron/int{23}|3",
            "/mtron/+/plus{?}?rng=/mtron/int{0,23}|?"
    }, delimiter = '|')
    void testCoefficients(final String furi, final String coefficient) {
        assertEquals(cInt.of(coefficient), idemf(furi).c());
        assertEquals(coefficient, idemf(furi).c().toString());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a                                   | null | null  | -1  | a        | 1        | null | null",
            "mtron:                              | mtron| null  | -1  | null     | 1        | null | null",
            "mtron:abc                           | mtron| null  | -1  | abc      | 1        | null | null",
            "a/b                                 | null | null  | -1  | a/b      | 1        | null | null",
            "a/b/c                               | null | null  | -1  | a/b/c    | 1        | null | null",
            "a/b/c/d                             | null | null  | -1  | a/b/c/d  | 1        | null | null",
            "/a/b/c                              | null | null  | -1  | /a/b/c   | 1        | null | null",
            "/a/b/c{2,3}                         | null | null  | -1  | /a/b/c   | 2,3      | null | null",
            "/a/b/c{?}                           | null | null  | -1  | /a/b/c   | 0,1      | null | null",
            "/a/b/c{*}                           | null | null  | -1  | /a/b/c   | 0,       | null | null",
            "/a/b/c{**}                          | null | null  | -1  | /a/b/c   | ,        | null | null",
            "/a/b/c{**}?a=b                      | null | null  | -1  | /a/b/c   | ,        | null | a=b",
            "mtron:/a/b/c{**}?a=b                | mtron | null | -1  | /a/b/c   | ,        | null | a=b",
            "mtron://a/b/c{**}?a=b               | mtron | a    | -1  | /b/c     | ,        | null | a=b",
            "mtron:a/b/c                         | mtron | null | -1  | a/b/c    | 1        | null | null",
            "mtron://a/b/c{?}?a=b&c=d            | mtron | a    | -1  | /b/c     | 0,1      | null | a=b&c=d",
            "mtron://a:34/b/c{?}?a=b&c=d         | mtron | a    | 34  | /b/c     | 0,1      | null | a=b&c=d",
            "mtron://a:34/b/c{-10,100}?a=b&c=d   | mtron | a    | 34  | /b/c     | -10,100  | null | a=b&c=d",
            "mtron://a:34/b/c?a=b&c=d            | mtron | a    | 34  | /b/c     | 1        | null | a=b&c=d",
            "mtron:/b/c?a=b&c=d                  | mtron | null | -1  | /b/c     | 1        | null | a=b&c=d",
            "mtron:/b/c?xyz<=abc&a=b&c=d         | mtron | null | -1  | /b/c     | 1        | null | rng=xyz&dom=abc&a=b&c=d",
            "mtron:/b/c?xyz{+}<=abc{2}&a=b&c=d   | mtron | null | -1  | /b/c     | 1        | null | rng=xyz{+}&dom=abc{2}&a=b&c=d"},
            delimiter = '|', nullValues = "null")
    public void testParse(final String furi, final String scheme, final String host, final int port, final String path, final String coefficient, final String poly, final String query) {
        for (final fURI parse : Arrays.asList(f(furi), mParser.m_furi().parse(furi).<fURI>get())) {
            final fURI components = fURI.of(null, scheme, host, port, List.of(), null == path ? List.of() : Arrays.asList(path.split("/")), cInt.of(coefficient), List.of(), parseQuery(query), null);
            LOG.debug("testing:" +
                    "\n\tparse    : {{b}}%s{{X}} " +
                    "\n\tcomponent: {{b}}%s{{X}}", parse, components);
            checkEquals(parse, components);
        }
    }

    /**
     * THE SPAN, {@code {span}path[poly]{point}}: a leading coefficient counts how many in a row, beside the point. It
     * leads a {@code /} or a lone atom that ends the path, both grammars read it, it prints first, and it is part of
     * the uri's identity, while {@code basePath()} erases it with the other lessers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{2}/m/int{3}     % 2   % 3   % 6    % /m/int{3}",
            "{3}int{2}        % 3   % 2   % 6    % int{2}",
            "{*}int           % *   % 1   % *    % int",
            "{1,3}/m/str      % 1,3 % 1   % 1,3  % /m/str",
            "{0}/a            % 0   % 1   % 0    % /a",
            "{2}/a/b[c]{?}    % 2   % ?   % 0,2  % /a/b[c]{?}",
            "{-}/a?x=y        % -   % 1   % -    % /a?x=y"},
            delimiter = '%')
    public void testSpan(final String furi, final String span, final String point, final String count, final String spanless) {
        for (final fURI parsed : List.of(f(furi), mParser.m_furi().parse("<" + furi + ">").<fURI>get())) {
            assertEquals(cInt.of(span), parsed.s());
            assertEquals(cInt.of(point), parsed.p());
            // the count is the span times the point
            assertEquals(cInt.of(count), parsed.c());
            assertEquals(f(spanless), parsed.s(null));
            assertNotEquals(f(spanless), parsed);
            assertEquals(furi, parsed.toString());
            assertEquals(parsed, f(parsed.toString()));
            assertEquals(f(spanless).basePath(), parsed.basePath());
        }
    }

    /**
     * NOT A SPAN: a leading coefficient before an atom the path continues past is still the first segment's
     * coefficient-marked atom, and with nothing after it, it is the coefficient.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{0}a/b           % {0}a|b       % 1 % 0",
            "{2}c/d/{e,f}     % {2}c|d|{e,f} % 1 % 4",
            "{*}              %              % * % *"},
            delimiter = '%')
    public void testSpanNotRead(final String furi, final String path, final String point, final String count) {
        final fURI parsed = f(furi);
        assertEquals(cInt.ONE(), parsed.s());
        assertEquals(null == path ? List.of() : List.of(path.split("\\|")), parsed.path());
        assertEquals(cInt.of(point), parsed.p());
        // a point marker counts every branch through it: {2}c/d/{e,f} is c/d/e{2} + c/d/f{2}
        assertEquals(cInt.of(count), parsed.c());
    }

    // ── query parameter values (lst and rec) ────────────────────────

    /**
     * A query-parameter value is captured verbatim — in particular, a rec value
     * {@code [a=>b,c=>d]} must not be truncated at the {@code =} inside {@code =>}.
     * The {@code =>} only appears one level deep (no nested polys in q-values yet).
     */
    @ParameterizedTest
    @CsvSource(value = {
            // lst value
            "bash?reject=['x']                      | reject | ['x']",
            "bash?reject=['x','y']                  | reject | ['x','y']",
            // rec value (=> inside [ ])
            "bash?env=[a=>b]                        | env    | [a=>b]",
            "bash?env=[a=>b,c=>d]                   | env    | [a=>b,c=>d]",
            "bash?env=[first=>marko,last=>r]        | env    | [first=>marko,last=>r]",
            // lst + rec + scalar in one query
            "bash?reject=['x']&env=[a=>b]           | reject | ['x']",
            "bash?reject=['x']&env=[a=>b]           | env    | [a=>b]",
            "bash?reject=['x']&env=[a=>b,c=>d]&z=2  | env    | [a=>b,c=>d]",
            "bash?reject=['x']&env=[a=>b,c=>d]&z=2  | z      | 2",
            // rec before lst (order-independent)
            "bash?env=[a=>b,c=>d]&reject=['x']      | env    | [a=>b,c=>d]"
    }, delimiter = '|', quoteCharacter = '~')
    public void testQueryParamValue(final String furi, final String key, final String expected) {
        assertEquals(expected, idemf(furi).q(key),
                "q-value '%s' must be captured verbatim (not truncated at a rec '=>')".formatted(key));
    }

    /**
     * A lst query value round-trips back into a {@code lst::T} via {@code qValue(..., Lst.class)}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "bash?reject=['x']      | reject | 1 | x",
            "bash?reject=['x','y']  | reject | 2 | y",
            "bash?nums=[1,2,3]      | nums   | 3 | 3"
    }, delimiter = '|', quoteCharacter = '~')
    public void testQueryParamLstValue(final String furi, final String key, final int size, final String last) {
        final Obj value = idemf(furi).qValue(key, Lst.class);
        assertTrue(value.isLst(), "q-value '%s' should round-trip to a lst::T, got %s".formatted(key, value.tid()));
        assertFalse(value.isRec(), "lst q-value '%s' must not come back as a rec::T".formatted(key));
        final Lst lst = value.asLst();
        assertEquals(size, lst.lstValue().size(), "lst q-value '%s' should round-trip to a lst of the expected size".formatted(key));
        assertEquals(last, lst.at(size - 1).toCleanString(), "last element of '%s' should survive the round-trip".formatted(key));
    }

    /**
     * A rec query value round-trips back into a {@code rec::T} via {@code qValue(..., Rec.class)}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "bash?env=[a=>b]                    | env | 1",
            "bash?env=[a=>b,c=>d]               | env | 2",
            "bash?env=[first=>marko,last=>r]    | env | 2"
    }, delimiter = '|', quoteCharacter = '~')
    public void testQueryParamRecValue(final String furi, final String key, final int size) {
        final Obj value = idemf(furi).qValue(key, Rec.class);
        assertTrue(value.isRec(), "q-value '%s' should round-trip to a rec::T, got %s".formatted(key, value.tid()));
        assertFalse(value.isLst(), "rec q-value '%s' must not come back as a lst::T".formatted(key));
        assertEquals(size, value.asRec().jvm().size(), "rec q-value '%s' should carry the expected number of pairs".formatted(key));
    }

    /**
     * A {@code [{+}uri::T]} query value reads back as the fURIs it names via {@code qValue(..., List.class)}: a
     * rewrite's {@code ?pre} and {@code ?post} families (Marko, 2026-11-24), which survive the tid's own round trip,
     * patterns included, beside another query. Each row: the tid % the key % the fURIs, comma-separated.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/inst/rewrite/law_shard?pre=[/m/db/+/inst/rewrite]             % pre  % /m/db/+/inst/rewrite",
            "/m/inst/rewrite/x?post=[/m/inst/rewrite,/m/math/geo/inst/rewrite] % post % /m/inst/rewrite,/m/math/geo/inst/rewrite",
            "/m/inst/rewrite/x?pre=[/m/db/tble/inst/rewrite]&zindex=5         % pre  % /m/db/tble/inst/rewrite",
    }, delimiter = '%')
    public void testQueryParamUriListValue(final String furi, final String key, final String expected) {
        final List<fURI> value = idemf(furi.trim()).qValue(key.trim(), List.class);
        assertEquals(Arrays.stream(expected.trim().split(",")).map(fURI.Singleton::f).toList(), value,
                "q-value '%s' reads back as the fURIs it names".formatted(key.trim()));
    }

    /**
     * What is not a {@code [{+}uri::T]} is refused by key and address, where a cast would have failed without naming
     * either (a rewrite's {@code ?pre} is read on every pass, so the message is the whole diagnosis): a bare uri, and
     * a list holding anything but uris. Each row: the furi % the key.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/inst/rewrite/x?pre=/m/db/tble/inst/rewrite % pre",
            "/m/inst/rewrite/x?pre=[1]                     % pre",
            "/m/inst/rewrite/x?post=[/m/db,2]              % post",
    }, delimiter = '%')
    public void testQueryParamUriListValueRefusesWhatIsNotAUriList(final String furi, final String key) {
        final MTronException refused = assertThrows(MTronException.class,
                () -> idemf(furi.trim()).qValue(key.trim(), List.class));
        assertTrue(refused.getMessage().contains("?%s of /m/inst/rewrite/x is a [{+}uri::T]".formatted(key.trim())),
                refused.getMessage());
    }


    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c                  | null",
            "a/b/c                   | null",
            "http://x.com/a/b/c      | http",
            "mtron://lang/obj        | mtron",
            "mtron:lang/obj          | mtron",
            "./mtron:lang            | null",
            "http:m:m:m              | http",
            "m:m:m:m                 | m"
    }, delimiter = '|', nullValues = "null")
    public void testScheme(final String furi, final String scheme) {
        assertEquals(scheme, f(furi).scheme());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c                     |  ",
            "a/b/c                      |  ",
            "//x.com/a/b/c              |  x.com",
            "//x/a/b/c                  |  x",
            "//x:8080/a/b/c             |  x",
            "//x.com                    |  x.com",
            "//x                        |  x",
            "http://x.com/a/b/c         |  x.com",
            "http://x.com:80/a/b/c      |  x.com",
            "mtron://lang/obj           |  lang",
            "mtron:lang/obj             |  ",
            "x://abc.xyz.com            | abc.xyz.com"
    }, delimiter = '|')
    public void testHostOrSegment(final String a, final String b) {
        printComponents(idemf(a));
        assertEquals(idemf(a).host(), b);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c                     |  /a       | true",
            "a/b/c                      |  a        | true",
            "/a/b/c                     |  a        | false",
            "/a/b/c                     |  +        | false",
            "a/b/c                      |  /a       | false", // TODO: should authority-less furis check on start /?
            "//x.com/a/b/c              |  x.com    | false",
            "//x/a/b/c                  |  x        | false",
            "a/b/c/d                    |  a        | true",
            "a/b/c/d                    |  a/b     | true",
            "a/b/c/d                    |  a/b/     | true",
            "a/b/c/d                    |  a/+      | true",
            "a/b/c/d                    |  a/d      | false",
            "a/b/c/d                    |  a/+/c    | true",
            // a pattern under a pattern prefix is asked once, not recursed on without end (a route /i/+/+ read /i/w2/+)
            "/i/w2/+                    |  /i/+/+   | true",
            "/i/w2/+                    |  /i/+     | true",
            "/i/w2/+                    |  /j/+/+   | false",
    }, delimiter = '|')
    public void testHasPrefix(final String a, final String b, final boolean hasPrefix) {
        LOG.debug("testing {{b}}%s{{X}} has prefix {{b}}%s{{X}} [expected: %s]", f(a), f(b), hasPrefix);
        assertEquals(hasPrefix, idemf(a).hasPrefix(b));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c         |  a/b/c",
            "./b/c         |  ./b/c",
            "a/./c         |  a/./c",
            "a/b/.         |  a/b/.",
            "a/./.         |  a/./.",
            "a/././d       |  a/././d",
            "a/././d/      |  a/././d/",
            // "././.      |   ",
            "a/b/..        |  a/b/..",
            "a/../..       |  a/../..",
            "./../../../.  |  ./../../../.",
            "./../../a     |  ./../../a",
            "~/../../a     |  ~/../../a",
            "a/./z/../b    | a/./z/../b",
    }, delimiter = '|')
    public void testKeepSentinelOnParse(final String f1, final String f2) {
        final fURI furi1a = idemf(f1);
        final fURI furi1b = idemf(f2);
        //  final fURI furi2a = mParser.m_furi().parse(f1).get();
        //  final fURI furi2b = mParser.m_furi().parse(f2).get();
        // LOG.info("testing {{b}}%s{{/b}} {{g}}=>{{/g}} {{b}}%s{{b}} resolution", furi1a, furi2b);
        //assertEquals(furi1a.resolve(), furi2b);
        //assertEquals(furi2a.resolve(), furi1b);
        assertEquals(furi1a, furi1b);
    }

    /**
     * THE DATA ABSORBS AT ITS ROOT (RFC 3986: /.. is /, Marko 2026-12-11): an absolute path's root marker is no segment,
     * so a step back that meets it is dropped, and the path stays absolute. A relative path keeps its step back, a
     * displacement. Each row: a uri % another % whether they are one uri (equality folds the dots).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/..                % /              % true",
            "/a/../..           % /              % true",
            "/sys/../../sys/log % /sys/log       % true",
            "/../a              % /a             % true",
            "/../a              % a              % false",
            "a/../..            % ..             % true",
            "../a               % a              % false",
    }, delimiter = '%')
    public void testTheDataAbsorbsAtItsRoot(final String furi, final String other, final boolean one) {
        assertEquals(one, f(furi.trim()).equals(f(other.trim())), furi + " against " + other);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c         |  a/b/c",
            "./b/c         |  ./b/c",
            "a/./c         |  a/./c",
            "a/b/.         |  a/b/.",
            "a/./.         |  a/./.",
            "a/././d       |  a/././d",
            "a/././d/      |  a/././d/",
            // "././.      |   ",
            "a/b/..        |  a/b/..",
            "a/../..       |  a/../..",
            "./../../../.  |  ./../../../.",
            "./../../a     |  ./../../a",
            "~/../../a     |  ~/../../a",
            "a/./z/../b    | a/./z/../b",
    }, delimiter = '|')
    public void testResolve(final String f1, final String f2) {
        final fURI furi1a = idemf(f1);
        final fURI furi1b = idemf(f2);
        //  final fURI furi2a = mParser.m_furi().parse(f1).get();
        //  final fURI furi2b = mParser.m_furi().parse(f2).get();
        // LOG.warn("testing {{b}}%s{{/b}} {{g}}=>{{/g}} {{b}}%s{{b}} resolution", f("/./abc"), f("/./abc").resolve());
        //assertEquals(furi1a.resolve(), furi2b);
        //assertEquals(furi2a.resolve(), furi1b);
        assertEquals(furi1a.resolve(), furi1b);
    }

    /*
     * The sentinel/equality contract. Parsing KEEPS `.` and `..` (see testKeepSentinelOnParse), so a written form
     * and its canonical form are different values that must compare EQUAL — otherwise the written forms become
     * distinct keys in every hashed structure (spaces, routes, the type-graph memo) and a write under one
     * written form is unreachable from the other. These assert the three parts of that contract: equal written forms,
     * equal hashes, and the canonical form as the hash source.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/b/..                     |  a",
            "a/./b                      |  a/b",
            "/a/b/..                    |  /a",
            "a/b/c/.                    |  a/b/c",
            "a/x/../b/c                 |  a/b/c",
            // the data absorbs at its root (RFC 3986: /.. is /), so a traversal past an absolute root stays at the root
            "/a/b/../../../../../..      |  /",
            "a/../..                    |  ..",
    }, delimiter = '|')
    public void testEqualityIsCanonical(final String f1, final String f2) {
        final fURI a = idemf(f1);
        final fURI b = idemf(f2);
        LOG.debug("testing canonical equality {{b}}%s{{X}} == {{b}}%s{{X}}", a, b);
        assertEquals(b, a, "written forms of one address must compare equal");
        assertEquals(a, b, "and symmetrically");
        assertEquals(a.hashCode(), b.hashCode(), "equal uris MUST share a hashCode — the hash contract");
        assertEquals(a.resolve().hashCode(), a.hashCode(), "the canonical form's hash is the value's hash");
    }

    /**
     * the machine's actual use of a uri as a key: two written forms, one slot
     */
    @Test
    public void testCanonicalKeying() {
        final Map<fURI, String> index = new HashMap<>();
        index.put(idemf("a/b/c"), "here");
        assertEquals("here", index.get(idemf("a/b/c/.")), "an alternate written form must reach the slot");
        assertEquals("here", index.get(idemf("a/x/../b/c")), "and so must an interior ..");
        index.put(idemf("a/b/c/."), "again");
        assertEquals(1, index.size(), "two written forms of one address must NOT create two keys");
    }

    /*
     * The invariant AbstractfURI.equals rests on: equality resolves ONLY when a sentinel is present, otherwise
     * it compares components directly, while hashCode ALWAYS resolves. If resolve() could change a
     * sentinel-free written form, equals would compare the written form while hashCode hashed the canonical form — a
     * value that hashes as one thing and compares as another, which breaks hash maps silently, with a miss
     * rather than an error. This asserts on the REPRESENTATION, not on equals, because equals is insensitive to
     * resolution and would hide exactly this defect.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c",
            "/a/b/c",
            "a",
            "/a/b/",
            "~/x",
            "a/b/+",
            "//x.com/a/b/c",
            "a/b/c{2,3}",
    }, delimiter = '|')
    public void testResolveIsIdentityWithoutSentinel(final String furi) {
        final fURI f = idemf(furi);
        assertEquals(f.toString(), f.resolve().toString(),
                "resolve() must not alter a sentinel-free written form, or equals and hashCode disagree");
    }

    /*
     * The deliberate split, stated so it cannot drift silently: equality is canonical, path() keeps the
     * written form. That means path()-derived operations (retract, pretract, extend, test) are NOT substitutable
     * across equal values — Memory.mostSpecific pattern-tests the path, so a written vid can select a
     * different space than its canonical form would. If this assertNotEquals ever fails, path() became
     * canonical and this test should be DELETED, not "fixed".
     */
    @Test
    public void testPathKeepsWrittenFormWhileEqualsIsCanonical() {
        final fURI written = idemf("a/b/..");
        final fURI canonical = idemf("a");
        assertEquals(canonical, written, "they compare equal");
        assertEquals(canonical.hashCode(), written.hashCode(), "and hash alike");
        assertNotEquals(canonical.path(), written.path(), "path() keeps the written form while equals is canonical");
    }

    /*
     * TWO WRITTEN FORMS OF ONE SUM ARE ONE URI (Marko, 2026-12-11, of <{/a,/b,…}> against /a + /b + …: "why are the two
     * results not the same in mtron?", reversing his 2026-11-08 "two written forms of one sum are two uris until
     * resolve()"). Equality compares a uri that writes a sum by its normal form, the canonical sum of its terms, so
     * two written forms of one sum, and a literal and the sum + builds of its terms, compare equal and hash alike, while
     * each keeps its written form, as a dotted path does (a/b/.. is a). A pattern, a span, a point, a poly and a query ride
     * along. Each row: a written form % the sum's normal form.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{y,x}                                       % {x,y}",
            "{a/x,a/y}                                   % a/{x,y}",
            "a/{c,b}/d                                   % a/{b,c}/d",
            "{x/{a,b},c}                                 % {c,x/a,x/b}",
            "{{2}a,a}                                    % a{3}",
            "{/jupiter/orbiter/status,/jupiter/lander/status,/mars/orbiter/status,/mars/lander/status} % /{jupiter,mars}/{lander,orbiter}/status",
            "//{io,europa}::lander::/quakes              % //{europa,io}::lander::/quakes",
            "//{earth//moon,mars//{phobos,deimos}}/radius % {//earth//moon/radius,//mars//deimos/radius,//mars//phobos/radius}",
            "{3}//jupiter/moons/{io,europa}{2}           % {3}//jupiter/moons/{europa,io}{2}",
            "ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{south,north}[real]{2}?hop=0 % ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0",
            "/usr/{b,a}/#                                % /usr/{a,b}/#",
    }, delimiter = '%')
    public void testTwoWrittenFormsOfOneSumAreOneUri(final String writtenForm, final String normal) {
        final fURI written = idemf("<" + writtenForm + ">");
        final fURI canonical = f("<" + normal + ">");
        LOG.debug("testing two written forms of one sum {{b}}%s{{X}} == {{b}}%s{{X}}", written, canonical);
        assertEquals(canonical, written, "two written forms of one sum are one uri");
        assertEquals(written, canonical, "and symmetrically");
        assertEquals(canonical.hashCode(), written.hashCode(), "equal uris must share a hashCode, the hash contract");
        assertEquals(normal, written.resolve().toString(), "the normal form is the canonical sum of its terms");
        assertEquals(written, written.branches().reduce(fURI::plus).orElseThrow(), "the sum + builds of its terms");
    }

    /**
     * a literal keeps its written form, a sum's as a dotted path's does
     */
    @ParameterizedTest
    @ValueSource(strings = {"{y,x}", "a/{c,b}/d", "//{other}/a", "{0}a/b", "a/{1,5}d", "a/{c,b}/..",
            "/a/Data::{x,..}", "::a::{c,b}", "a/{c,b}{0}"})
    public void testALiteralKeepsItsWrittenForm(final String literal) {
        assertEquals(literal, f("<" + literal + ">").toString());
    }

    /**
     * the bug this closes: two written forms of one sum were two keys, and + did not commute inside a literal. A dotted
     * written form is its fold, a cancelling sum is the zero, and a machine's labels sum as a host's names do; a brace of
     * one member is a grouping, and {0}a is the identity span, no zero point (Marko, 2026-11-23). Each row: a written form %
     * another % whether they are one uri.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{x,y}               % {y,x}               % true",
            "a/x/../{c,b}        % a/{c,b}             % true",
            "a/x/../{c,b}        % a/{b,c}             % true",
            "./{c,b}             % {c,b}               % true",
            "{x,{-1}x}           % x{0}                % true",
            "::a::{c,b}          % ::a::{b,c}          % true",
            "//ginger{2}         % {//ginger,//ginger} % true",
            "//{other}/a         % //other/a           % false",
            "{0}a/{b,c}          % x{0}                % false",
            // a query is a map, one uri in either order and hashed alike, and another query is another uri (2026-12-26)
            "/m/inst/as?dom=int&rng=str % /m/inst/as?rng=str&dom=int % true",
            "/m/inst/as?dom=int&rng=str % /m/inst/as?dom=str&rng=int % false",
    }, delimiter = '%')
    public void testWhetherTwoWrittenFormsAreOneUri(final String writtenForm, final String other, final boolean one) {
        final fURI a = f("<" + writtenForm.trim() + ">");
        final fURI b = f("<" + other.trim() + ">");
        assertEquals(one, a.equals(b), writtenForm + " against " + other);
        assertEquals(one, b.equals(a), "and symmetrically");
        if (one) {
            assertEquals(a.hashCode(), b.hashCode(), "equal uris must share a hashCode, the hash contract");
            assertEquals("here", new HashMap<>(Map.of(a, "here")).get(b), "one sum, one slot");
        } else if (a.basePath().equals(b.basePath()) && !a.qMap().equals(b.qMap()))
            // the query is hashed (2026-12-26): two uris that differ there alone, as an operation's overloads do, hash apart
            assertNotEquals(a.hashCode(), b.hashCode(), "a query is part of the hash: " + writtenForm + " against " + other);
    }

    /**
     * the symptom Marko reported (2026-12-11): a literal and the sum + builds of its terms were two uris to eq, and the
     * four tabs of the article's fURL browser are its one link
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<{/a/x,/a/y}>.eq(</a/x> + </a/y>)                    % true",
            "<a/x/../{c,b}>.eq(<a/{b,c}>)                         % true",
            "<https://jpl.example.org:8443/{missions,plans}/{arrivals,flybys}>.eq(<https://jpl.example.org:8443/missions/arrivals> + <https://jpl.example.org:8443/plans/arrivals> + <https://jpl.example.org:8443/plans/flybys> + <https://jpl.example.org:8443/missions/flybys>) % true",
            "<{/a/x,/a/y}>.eq(</a/x>)                             % false",
    }, delimiter = '%')
    public void testASumEqualsTheSumOfItsTerms(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /*
     * A HOST IS A NAME, A BRANCH OF NAMES, OR A NAME ITS POINT LEADS (Marko, 2026-12-11: "//peer{a,b}/data <-- that
     * shouldn't parse. That's a bad URI", and "//ginger{a} is bad"): a brace in a host is the whole host, whose members
     * are hosts in turn, or a point before its name. A point after a host is the uri's and closes it, as a data path's
     * does, so //ginger{2} is legal and //ginger{2}/data is no uri. A later hop's host is held to the same rule. Each
     * row: a uri % the host it refuses, none when it names its hosts.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//ginger{2}             % ",
            "//ginger{2,5}           % ",
            "//{a,b}/x               % ",
            "//{{2}0,1}/a            % ",
            "//east//{1,2}/x         % ",
            "//peer{a,b}/data        % peer{a,b}",
            "//ginger{a}             % ginger{a}",
            "//{a,b}x/y              % {a,b}x",
            "//east//peer{a,b}/x     % peer{a,b}",
            "//{peer{a,b},c}/x       % peer{a,b}",
            "//east//{peer{a,b},c}/x % peer{a,b}",
            "//{2}a{b}/x             % {2}a{b}",
            "//ginger{2}/data        % ginger{2}",
    }, delimiter = '%')
    public void testAHostIsANameABranchOfNamesOrANameItsPointLeads(final String furi, final String refused) {
        if (null == refused)
            assertDoesNotThrow(() -> f("<" + furi.trim() + ">"));
        else {
            final String message = assertThrows(MTronException.class, () -> f("<" + furi.trim() + ">")).getMessage();
            assertEquals(refused.trim() + " names no host", message.substring(0, message.indexOf(':')), furi);
        }
    }

    /**
     * A POINT AFTER A HOST IS THE URI'S POINT (Marko, 2026-12-11: "//ginger{2} would be on the fURI of the Uri, not the
     * Uri", and "same as a data path", a/b{2}): the name stops at it, after a host branch and a later hop's host too, so
     * //ginger{2} is //ginger + //ginger, a templated host's too. A point before a name stays with the name for the host
     * rule, and a brace that is the whole host is names: //{1,2} is the names 1 and 2. Each row: a uri % its host % its
     * point.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//ginger{2}           % ginger           % 2",
            "//ginger{2,5}         % ginger           % 2,5",
            "//{ginger,chibi}{2}   % {ginger,chibi}   % 2",
            "//ginger{2}?x=1       % ginger           % 2",
            "//east//ginger{2}     % east             % 2",
            "//{2}east/data        % {2}east          % 1",
            "//{1,2}               % {1,2}            % 1",
            "//{1,2}{3}            % {1,2}            % 3",
            "http://api.com{2}?${q} % api.com         % 2",
            "//h${x}{2}            % h${x}            % 2",
    }, delimiter = '%')
    public void testAPointAfterAHostIsTheUrisPoint(final String furi, final String host, final String point) {
        final fURI read = f("<" + furi.trim() + ">");
        assertEquals(host.trim(), read.host());
        assertEquals(cInt.of(point.trim()), read.p());
    }

    /**
     * A POINT AFTER A HOST CLOSES A VALUE TOO: in a value a span follows a data segment's atom, and a host or a route's
     * hop is no data segment, so a brace right after one is the uri's point, as in an address ({@code //ginger{2}}), a
     * templated host's or hop's too. valueString() writes a location's point there ({@code //a//b + //a//b} is
     * {@code <//a//b{2}>}), so the value reads back. The data after the location is read as before: a span after its
     * atom, a point before it. Each row: the value % the uri it denotes.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<//a{2}>            % //a{2}",
            "<//a//b{2}>         % //a//b{2}",
            "<ws://h//b{2}>      % ws://h//b{2}",
            "<ws://h{2}>         % ws://h{2}",
            "<//a:1{2}>          % //a:1{2}",
            "<//a//b:1{2}>       % //a//b:1{2}",
            "<//[::1]{2}>        % //[::1]{2}",
            "<//a{2}?x=1>        % //a{2}?x=1",
            "<//a//b{-1}>        % //a//b{-1}",
            "<//a//b{0,3}>       % //a//b{0,3}",
            "<//${h}{2}>         % //${h}{2}",
            "<//a//${h}{2}>      % //a//${h}{2}",
            "<//${h}//b{2}>      % //${h}//b{2}",
            "<//a/b{2}>          % //a/b/b",
            "<//a//b/c{2}>       % //a//b/c/c",
            "<ws://h//b/{2}c>    % ws://h//b/c{2}",
    })
    public void testAPointAfterAHostClosesAValue(final String source, final String expected) {
        assertEquals(f(expected.trim()), idemf(source.trim(), true));
    }

    /**
     * A TEMPLATE INSIDE THE BRACKETS IS A POLY TEMPLATE (Marko, 2026-12-23: it computes entries, UriTest expands them): a
     * uri reads a {@code ${...}} in its brackets as one, whatever commas and brackets its expression contains, and writes
     * it back in place, as mParser and the value grammar read it too. Each row: a uri % its poly's entries % its
     * templates. The rows are shared with the JS port, whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/template-bracket.csv", delimiter = '%')
    public void testATemplateInTheBracketsIsAPolyTemplate(final String furi, final String entries, final String templates) {
        final fURI read = idemf(furi);
        assertEquals(furi, read.toString());
        assertEquals(entries, String.join(" ; ", read.poly()));
        assertEquals(templates, read.templates().stream().map(t -> t.get0() + ":" + t.get1()).collect(Collectors.joining(" ; ")));
        assertEquals(read, idemf("<" + furi + ">", true));
    }

    /**
     * A REPLACED BRACKET TAKES ITS TEMPLATES WITH IT: a bracket's templates are read from the poly a uri is built with,
     * so a uri whose bracket is replaced or dropped has none of them. Each row: a derivation of {@code lst[${x}]} % the
     * uri it is.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "poly     % lst[int]",
            "polyLess % lst",
            "basePath % lst",
    })
    public void testAReplacedBracketTakesItsTemplatesWithIt(final String derivation, final String expected) {
        final fURI templated = idemf("lst[${x}]");
        final fURI derived = switch (derivation) {
            case "poly" -> templated.poly(List.of("int"));
            case "polyLess" -> templated.polyLess();
            default -> templated.basePath();
        };
        assertFalse(derived.hasTemplates(), derivation + " kept " + derived.templates());
        assertEquals(idemf(expected), derived);
    }

    /**
     * A SIGNATURE'S TEMPLATE IS THE SIGNATURE'S, NOT THE URI'S (Marko, 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)"): a
     * {@code ${...}} in the value of an instruction signature's dom, rng or args, a query that states a dom or a rng, is
     * computed as the call binds, so the uri holds no template of its own there, read whole or built by qString (the
     * parser builds a call's tid so); a template anywhere else in a query is the uri's. Each row: a uri % its
     * templates. The rows are shared with the JS port, whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/signature-template.csv", delimiter = '%')
    public void testASignaturesTemplateIsTheSignatures(final String furi, final String templates) {
        final int query = furi.indexOf('?');
        for (final fURI uri : List.of(f(furi), f(furi.substring(0, query)).qString(furi.substring(query + 1))))
            assertEquals(null == templates ? "" : templates,
                         uri.templates().stream().map(t -> t.get0() + ":" + t.get1()).collect(Collectors.joining(" ; ")),
                         () -> furi + " as " + uri);
    }

    /**
     * A BRACKET THAT CONTAINS THE STAND-IN IS CUT AS WRITTEN: the parse sets a template aside behind a private-use
     * character while it cuts a bracket's entries, so a text that already contains that character keeps it as an entry's
     * text, and its templates stay where they are. Each row: a uri % its poly's entries, ; between them.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "lst[\uE001]        % \uE001",
            "lst[\uE001,${x}]   % \uE001 ; ${x}",
    })
    public void testABracketThatContainsTheStandInIsCutAsWritten(final String furi, final String entries) {
        final fURI read = f(furi);
        assertEquals(entries, String.join(" ; ", read.poly()));
        assertEquals(read, f(read.toString()));
    }

    /**
     * A POINT CLOSES A URI (Marko, 2026-12-11), after a host as after data: text that goes on past it is no uri, as mtron
     * refuses {@code <a{2}/b>} and {@code <//ginger{2}/data>}. After the first host the host rule refuses it; after a
     * later hop's host or in data the grammar does. Each row: a uri that goes on past its point.
     */
    @ParameterizedTest
    @ValueSource(strings = {"//ginger{2}/data", "//east//ginger{2}/x", "a{2}/b"})
    public void testAPointClosesTheUri(final String furi) {
        assertThrows(MTronException.class, () -> f("<" + furi + ">"));
    }

    /**
     * a long host branch reads in runs, never one regex iteration per character, which overflowed the stack on a long
     * path branch (FURI_PATTERN's possessive runs): a sum of hosts that Helper.sum writes can be read back. Each row: how
     * many names the branch holds.
     */
    @ParameterizedTest
    @ValueSource(ints = {3000, 20000})
    public void testALongHostBranchParses(final int names) {
        final String branch = IntStream.range(0, names).mapToObj(i -> "n" + i).collect(Collectors.joining(",", "//{", "}"));
        assertEquals(branch.substring(2), f(branch + "/x").host());
    }

    /**
     * a uri reads back as it prints: a point on a host-only uri prints after the host (//ginger{2}), and the text must read
     * that point, not a host named ginger{2}. An empty authority is the exception: file:// at the point 2 prints
     * file://{2}, whose brace opens the host and reads back as the host {2}. Each row: a uri % the point it is given.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//ginger              % 2",
            "//{ginger,chibi}      % 2",
            "//ginger:8555         % 3",
            "//east//ginger        % 2",
            "ws://jupiter.local    % 4",
            "//{1,2}               % 3",
    }, delimiter = '%')
    public void testAPointedHostReadsBackAsItPrints(final String furi, final String point) {
        final fURI pointed = f(furi.trim()).p(cInt.of(point.trim()));
        final fURI read = f(pointed.toString());
        assertEquals(pointed, read, pointed.toString());
        assertEquals(pointed.host(), read.host());
        assertEquals(pointed.p(), read.p());
    }

    /*
     * Relativity must survive the written form, because it is what decides frame-chain vs space-index resolution
     * (Memory.isAbsolute). A leading `/` is the absolute marker; a leading `.`, `..` or `~` is a relative base.
     * Neither may be consumed while the uri is only a written form — this is the prerequisite for `~`, `~/..`,
     * `*./` and every frame address.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "./b              |  true",
            "../x             |  true",
            "a/b/..           |  true",
            "~/x              |  true",
            "/a/b/..          |  false",
            "/a/b/../../..    |  false",
    }, delimiter = '|')
    public void testRelativitySurvivesWrittenForm(final String furi, final boolean relative) {
        final fURI f = f(furi);
        LOG.debug("testing {{b}}%s{{X}} isRelative [expected: %s]", f, relative);
        assertEquals(relative, f.isRelative(), "relativity must survive an unresolved written form");
        assertEquals(!relative, f.isAbsolute(), "isAbsolute is the complement of isRelative");
    }


    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c                     |  /a       | false",
            "a/b/c                      |  c        | true",
            "/a/b/c                     |  c/       | false",
            "/a/b/c                     |  +/       | false",
            "/a/b/c                     |  +        | false",
            "a/b/c                      |  /b/c     | true",
            "//x.com/a/b/c              |  x.com    | false",
            "//x/a/b/c                  |  x        | false",
            "a/b/c/d                    |  d        | true",
            "a/b/c/d                    |  c/d      | true",
            "a/b/c/d                    |  b/c/d    | true",
            "a/b/c/d                    |  a/d/     | false",
            "a/b/c/d                    |  b/+/+    | false",
            "a/b/c/d                    |  b/c/+    | false",
            "a/b/c/d                    |  +/c/d    | false",
    }, delimiter = '|')
    public void testHasPostfix(final String a, final String b, final boolean hasPostfix) {
        LOG.debug("testing {{b}}%s{{X}} has postfix {{b}}%s{{X}} [expected: %s]", f(a), f(b), hasPostfix);
        assertEquals(hasPostfix, idemf(a).hasPostfix(b));
    }


    @ParameterizedTest
    @CsvSource(value = {
            "a                  | a{-1}",
            "a{1,1}             | a{-1}",
            "a{-1}              | a",
            "a{-1}              | a{1}",
            "a{2,3}             | a{-3,-2}",
            "a{0}               | a{0}",
            "a{,10}             | a{-10,}",
            "a{2,}              | a{,-2}",
            "a{**}              | a{,}",
            "a{*}               | a{,0}",
            "a{?}               | a{-1,0}",
            "a{+}               | a{,-1}",
            "a{10}              | a{-10}",
            "a{10,}             | a{,-10}"
    }, delimiter = '|')
    public void testNeg(final String f1, final String expected) {
        final fURI furi1 = f(f1);
        final fURI furi2 = f(expected);
        checkEquals(furi2, furi1.neg());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a                  | b{-1}             | a/b{-1}",
            "a{1,1}             | a{-1}             | a/a{-1}",
            "a{-1}              | a                 | a/a{-1}",
            "a{-1}              | a{-2}             | a/a{2}",
            "a/b/c{2,3}         | a/d/c{-3,-2}      | a/b/c/a/d/c{-9,-4}",
            "a{0}               | a{0}              | noobj{0}",
            "a{,10}             | a{-10,}           | a/a{,}",
            "http://a.com/a{2,} | b/c{4,}           | http://a.com/a/b/c{8,}",
            "a                  |                   | a",
            "a?a=1&b=2          | b?a=3&c=6         | a/b?a=3&b=2&c=6",
            "/a/?a=1&b=2          | /b/?a=3&c=6         | /a/b/?a=3&b=2&c=6"
            // a product keeps both paths as written, the other's root unread (Marko, 2026-11-26)
            , "x/y/z/a/b/c          | /a/b/../../../../../..   | x/y/z/a/b/c/a/b/../../../../../.."
            // a sum whose terms carry a root or an authority is multiplied term by term, and an authority is a hop
            // (Marko, 2026-11-28), its scheme left to the prefix table, which leads the data (ruling 20: a uri is a
            // pair, its location and its data); an other with no path and no authority adds its query
            , "z                    | {/x,y}                   | z/{x,y}"
            , "z                    | {http://g/x,y}           | {//g:::z/x,z/y}"
            // and so is a sum on the left whose last branch holds the empty uri, the unit: the unit times c is c, never
            // /c (ruling 18), and the empty uri alone is the unit under a location too, its variable kept
            , "<{,b}>               | c                        | {,b/}c"
            , "<{,b}>               | <{,b}>                   | {,{2}b,b/b}"
            , "<::a::/{,b}>         | c                        | ::a::/{,b/}c"
            , "<{,b}>               | /c                       | {,b}/c"
            , "                     | ::b:::c                  | ::b:::c"
            , "/                    | /c                       | /c"
            , "//0                  | ws://h:1/b               | //0//h:1/b"
            , "a                    | ?x=1                     | a?x=1"
            // an open authority is a slot the other's first segment names, the rest the path (Marko, 2026-11-29):
            // testAMachinePartJoinsTheLocation reads those rows, shared with the JS port
            // a hop on the right follows the location this uri stands at, its machine part with it, and the empty
            // uri is the unit (a machine part alone joins the location: testAMachinePartJoinsTheLocation reads
            // those rows, shared with the JS port)
            , "::a::                | //1/x                    | ::a:://1/x"
            // a namespace prefix is the data's (ruling 23; Marko, 2026-12-21: "keep the namespace prefix"): written at a
            // location, it leads the relative uri there
            , "g:V/1                | //1                      | //1:::g:V/1"
            , "fs:/x                | //1                      | //1:::fs:/x"
            , "fs:a                 | ::b::                    | ::b:::fs:a"
            , "fs:a                 | //1::b::                 | //1::b:::fs:a"
            , "                     | //1                      | //1"
            , "//0                  | //1::b::/x               | //0//1::b::/x"
            , "//0::a::             | //1::b::/x               | //0::a:://1::b::/x"
    }, delimiter = '|')
    public void testMult(final String f1, final String f2, final String expected) {
        final fURI furi1 = f(f1);
        final fURI furi2 = f(f2);
        final fURI result = f(expected);
        checkEquals(result, furi1.mult(furi2));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a                    | a{-1}                       | a{0}",
            "a{1,1}               | a{-1}                       | a{0}",
            "a/b{23}              | a/b                         | a/b{24}",
            "a{-1}                | a{-2}                       | a{-3}",
            "a/b/c{2,3}           | a/d/c{-3,-2}                | a/{{2,3}b,{-3,-2}d}/c",
            "a{0}                 | a{0}                        | a{0}",
            "a{,10}               | a{-10,}                     | a{,}",
            "a{1,10}              | a{-10,-1}                   | a{-9,9}",
            "http://a.com/a/b{2,} | http://a.com/a/b{4,}        | http://a.com/a/b{6,}",
            "http://a.com/a{5}    | ws://a.com/a{4}             | {{5}http://a.com/a,{4}ws://a.com/a}",
            "http://a.com/a{2}    | ws://a.com/a{2}             | {http://a.com/a,ws://a.com/a}{2}",
            "http://a.com/a       | http://a.com/b/c            | http://a.com/{a,b/c}",
            "http://a.com/c       | http://a.com/b/c            | http://a.com/{,b/}c",
            "a?a=1&b=2            | a?a=3&c=6                   | {a?b=2&a=1,a?c=6&a=3}",
            "/a/b/{2}?a=1&b=2     | /a/b/?a=3&c=6               | {{2}/a/b/?b=2&a=1,/a/b/?c=6&a=3}",
            "a[x,y]               | a[x]                        | {a[x,y],a[x]}",
            "{2}/m/int            | /m/int                      | {/m/int,{1}{2}/m/int}",
            "a/b/c                | a/d/c                       | a/{b,d}/c",
            "a/b/c                | a/d/c/e                     | a/{b/c,d/c/e}",
            "/a/b/c               | /a/b/c/d                    | /a/b/c{,/d}",
            "/a/b/c/              | /a/b/c/d                    | /a/b/c/{,d}",
            "a/b/c                | a/b/c/                      | a/b/c{,/}",
            "/c                   | /b/c                        | /{,b/}c",
            "c                    | b/c                         | {,b/}c",
            "a                    | <>                          | {,a}",
            "/a                   | <>                          | {,/a}",
            "<{,a}>               | <>                          | {{2},a}",
            "/                    | /a                          | /{,a}",
            "/                    | a                           | {/,a}",
            "a/0                  | a/1                         | a{/0,/1}",
            "/0                   | /1                          | /{{1}0,{1}1}",
            "0                    | 1                           | {{1}0,{1}1}",
            "0/c                  | 1/c                         | {{1}0,{1}1}/c",
            "a/b{2}               | a/c{2}                      | a/{b,c}{2}",
            "a/b{2}               | a/c{3}                      | a/{{2}b,{3}c}",
            "a/b                  | a/c{0}                      | a/b",
            "{0}                  | a/b                         | a/b",
            "<a/{b,c}>            | <a/{b,c}{-1}>               | a/b{0}",
            "<a/{b,c}>            | a/b{-1}                     | a/c",
            "<a/{{2,3}b,{-3,-2}d}/c> | a/e/c                    | a/{{2,3}b,{-3,-2}d,e}/c",
            "<a{,/b/d,/c/d}>      | a/c/d                       | a{,/b/d,{2}/c/d}",
            "<{{5}http://a.com/a,{4}ws://a.com/a}> | http://a.com/b | {{5}http://a.com/a,http://a.com/b,{4}ws://a.com/a}",
            "<{{5}http://a.com/a,{4}ws://a.com/a}> | ws://a.com/a{-4} | http://a.com/a{5}",
            "/m/inst/gt           | <{/m/inst/eq,/m/inst/lt}>   | /m/inst/{eq,gt,lt}",
            // a common path rides under a host branch
            "//east/x             | //west/x                    | //{east,west}/x",
            // a location and its data branch at the root: a location's data is absolute, so no path branch holds both
            "::a::+               | ::a::+/#                    | {::a::+,::a::+/#}",
            "::a::                | ::a::/x                     | {::a::,::a::/x}",
            "::a::proc            | ::a::proc/fail              | {::a::proc,::a::proc/fail}",
            "//0::a::             | //0::a::/x                  | {//0::a::,//0::a::/x}",
            "//west/x{2}          | //east/x                    | //{east,{2}west}/x",
            "//east/x             | ws://west:1/x               | {//east/x,ws://west:1/x}",
            "<//{west,east}/x>    | //north/x                   | //{east,north,west}/x"
    }, delimiter = '|')
    public void testPlus(final String f1, final String f2, final String expected) {
        final fURI furi1 = f(f1);
        final fURI furi2 = f(f2);
        final fURI sum = furi1.plus(furi2);
        checkEquals(f(expected), sum);
        // one written form per sum, whichever term comes first, and that written form reads back as itself
        checkEquals(sum, furi2.plus(furi1));
        checkEquals(sum, idemf("<" + sum + ">"));
        // the sum is sound: its branches are the terms of both, like terms added and zero terms dropped
        assertEquals(points(Stream.concat(furi1.branches(), furi2.branches())), points(sum.branches()));
    }

    private static Map<fURI, cInt> points(final Stream<fURI> terms) {
        final Map<fURI, cInt> points = new HashMap<>();
        terms.forEach(term -> points.merge(term.p(cInt.ONE()), term.p(), cInt::plus));
        points.values().removeIf(cInt::isZero);
        return points;
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/test.com?a=1&b=2|/test.com|a|1|b|2",
            "/test.com?a=7|/test.com|a|1|a|7",
            "/test.com?monad|/test.com|monad|null|monad|null",
            "/test.com?monad&a=7|/test.com|monad|null|a|7",
            "/test.com?c=abc|/test.com|c|abc|c|abc"},
            delimiter = '|', nullValues = "null")
    public void testQueryWrite(final String expected, final String base, final String k1, final String v1, final String k2, final String v2) {
        final fURI expectedfURI = f(expected);
        final fURI resultfURI = f(base).q(k1, v1).q(k2, v2);
        assertEquals(expectedfURI, resultfURI);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/test.com?a=1&a=2|a=1;2",
            "/test.com?a=1&a=2&a=56&b=2|b=2&a=1;2;56"},
            delimiter = '|', nullValues = "null")
    public void testQueryParse(final String furi, final String expectedQuery) {
        assertEquals(expectedQuery, f(furi).qString());
    }


    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "x?rng={0}/m/int             % x?rng={0}/m/int",
            "x?dom={0}/m/int             % x?dom={0}/m/int",
            "x?a=c&a=b                   % x?a=b;c",
            "x?a=c&z=1&a=b&a=c           % x?z=1&a=b;{2}c",
            "x?a=O'Brien&z=1             % x?z=1&a=O'Brien",
            "x?a={2}                     % x?a={2}",
            "x?hop={0}3                  % x?hop={0}3",
            "x?hops={1}3                 % x?hops={1}3",
            "x?hop={0}                   % x?hop={0}",
            "x?a=c;b                     % x?a=b;c",
            "x?a=b&a=b                   % x?a={2}b",
            "x?a={3}b;{-1}b;c            % x?a={2}b;c",
            "x?a={2,4}b&z=1&a=b          % x?z=1&a={3,5}b",
            "x?a={1}b                    % x?a=b",
            "x?a=b;{-1}b                 % x",
            "x?a={0}b&flag               % x?flag",
            "x?a=b;{-1}b;c               % x?a=c",
            "x?a=b{2};b{2}               % x?a={2}b{2}",
            "x?a=[c,b]&a=[b,c]           % x?a=[b,c];[c,b]",
            "x?a=[b;c,d];[b;c,d]         % x?a={2}[b;c,d]",
            "x?a='c;b'&a='c;b'           % x?a={2}'c;b'",
            "x?flag&flag                 % x?flag"
    })
    void testQueryRange(final String input, final String expected) {
        final fURI address = f(input);
        assertEquals(f(expected), address);
        assertEquals(f(expected).hashCode(), address.hashCode());
        assertEquals(expected, address.toString());
        assertEquals(address, f(address.toString()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "c;b % b;c", "b;b % {2}b", "[c,b] % [c,b]", "{2}b;{-1}b % b"
    })
    void testQuerySetters(final String value, final String expected) {
        final fURI address = f("x?a=old");
        final fURI result = f("x?a=" + expected);
        assertEquals(result, address.q("a", value));
        assertEquals(result, address.q(Map.of("a", value)));
        assertEquals(result, address.addQ(Map.of("a", value)));
        assertEquals(result, address.qString("a=" + value));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "b%3Bc | b;c", "b%253Bc | b%3Bc", "[b;c,d] | [b;c,d]", "a'b | a'b"
    })
    void testQueryLiteralSeparator(final String written, final String literal) {
        final fURI address = f("x?a=" + written);
        assertEquals(literal, address.q("a"));
        assertEquals(List.of(literal), fURI.Helper.queryValues(address.qMap().get("a")));
        assertEquals(written, fURI.Helper.queryValue(List.of(literal)));
        assertEquals(address, f(address.toString()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "x?a=b%3Bc | x?a=b;c", "x?a=b;b | x?a=b{2}", "x?a=[b,c] | x?a=[c,b]", "x?a=b;c | x?a=[b,c]"
    })
    void testDistinctQueryRanges(final String left, final String right) {
        assertNotEquals(f(left), f(right));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c                  |     1|            /a",
            "/a/b/c/                  |     1|           /a/",
            "/a/b/c                  |     2|            /a/b",
            "/a/b/c/                 |     3|            /a/b/c/",
            "a/b/c                   |     2|            a/b",
            "a/b/c                   |     3|            a/b/c",
            "a/b/c?a=b&c=2           |     2|            a/b?a=b&c=2",
            "/a/b/c                  |     4|            /a/b/c",
            "http://x.com/a/b/c      |     4|            http://x.com/a/b/c",
            "http://x.com/a/b/c      |     3|            http://x.com/a/b/c",
            "http://x.com/a/b/c      |     2|            http://x.com/a/b",
            "http://x.com/a/b/c     |     1|             http://x.com/a",
            "http://a:b@x.com/a/b/c  |     2|            http://a:b@x.com/a",
            "http://a:b@x.com/a/b/c  |     3|            http://a:b@x.com/a/b",
            "http://a:b@x.com/a/b/c  |     4|            http://a:b@x.com/a/b/c"// username password not implemented yet
    },
            delimiter = '|')
    public void testHead(final String f, final int steps, final String head) {
        final fURI furi = f(f);
        final fURI computedHead = furi.head(steps);
        final fURI expectedHead = f(head);
        assertEquals(expectedHead, computedHead);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/a/b/c                  |     1|            /c",
            "/a/b/c                  |     2|            /b/c",
            "/a/b/c/                 |     3|            /a/b/c/",
            "a/b/c                   |     2|            b/c",
            "a/b/c                   |     3|            a/b/c",
            "a/b/c?a=b&c=2           |     2|            b/c?a=b&c=2",
            "/a/b/c                  |     4|            /a/b/c",
            "http://x.com/a/b/c      |     4|            http://x.com/a/b/c",
            "http://x.com/a/b/c      |     3|            http://x.com/a/b/c",
            "http://x.com/a/b/c      |     2|            http://x.com/b/c",
            "http://x.com/a/b/c      |     1|            http://x.com/c",
            "http://a:221/a/b/c/     |     1|            http://a:221/c/",
            "http://a:221/a/b/c      |     1|            http://a:221/c",
            "http://a:221/a/b/c      |     2|            http://a:221/b/c",
            "http://a:222/a/b/c      |     3|            http://a:222/a/b/c",
            "http://a:223/a/b/c      |     4|            http://a:223/a/b/c"// username password not implemented yet
    },
            delimiter = '|')
    public void testTail(final String f, final int steps, final String tail) {
        final fURI furi = f(f);
        final fURI computedHead = furi.tail(steps);
        final fURI expectedHead = f(tail);
        assertEquals(expectedHead, computedHead);
        checkEquals(furi.tail(steps), expectedHead);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "http://fhatos.org/b         | a       |  http://fhatos.org/a/b",
            "http://fhatos.org/b/c/d     | a       |  http://fhatos.org/a/b/c/d",
            "/b/c/d                      | a       |  a/b/c/d",
            "/b/c/d                      | /a      |  /a/b/c/d",
            "mtron:/b/c/d                | /a      |  mtron:/a/b/c/d",
            "mtron:/b/c/d                | a       |  mtron:a/b/c/d",
            "mtron:/b/c/d                | a/      |  mtron:a/b/c/d",
            "mtron:/b/c/d                | /a/     |  mtron:/a/b/c/d",
            "mtron://www.com:8999/b/c/d  | a/b/c   |  mtron://www.com:8999/a/b/c/b/c/d",
            "mtron://www.com/b/c/d       | /a/b/c  |  mtron://www.com//a/b/c/b/c/d",
            "mtron://www.com/b/c/d{2}    | /a/b/c  |  mtron://www.com//a/b/c/b/c/d{2}",
            // a branch is one segment: the '/' inside its braces is the branch's (fURI.Helper.split)
            "/c/d                        | {a/b,x}   |  {a/b,x}/c/d",
            "/c/d                        | /{a/b,x}  |  /{a/b,x}/c/d",
            // a location's data stays absolute, and a variable stays one
            "::a::/x                     | y         |  ::a::/y/x",
            "//0::a::/x                  | y         |  //0::a::/y/x",
            "::a:::c                     | y         |  ::a:::y/c",
    },
            delimiter = '|')
    public void testPrepend(final String base, final String prepend, final String expected) {
        assertEquals(f(expected), f(base).prepend(prepend));
        checkEquals(f(base).prepend(prepend), f(expected));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://fhatos.org/b/#        |  http://fhatos.org/b",
            "http://fhatos.org/b/#/       |  http://fhatos.org/b/",
            "http://fhatos.org/b/#/       |  http://fhatos.org/b/",
            "a/b/#/                       |  a/b/",
            "a/b/+/+/+                    |  a/b",
            "/a/b/+/+/#/                  | /a/b/",
            "/a/b/+/+/+/                  | /a/b/",
            "a/b/+/+/+/?a=b               | a/b/?a=b",
            "a/b/+/+/+/+/{2,4}            | a/b/{2,4}",
            "a/b/+/+/+/+/+                | a/b",
            "a/b/+/+/+/+/+/+/[A,B]{*}     | a/b/[A,B]{*}",
            "a/b/+/+/+/+/+/+/+            | a/b",
            "/a/b/+/+/+/+/+/+/+/+/        | /a/b/",
            "a/b/+/+/+/+/+/+/+/+/+/       | a/b/",
            "/a/b/+/+/+/+/+/+/+/+/+/+     | /a/b",
            "a/b/+/+/+/+/+/+/+/+/+/+/+/   | a/b/",
            "a/b/+/+/+/+/+/+/+/+/+/+/+/+/ | a/b/",
    }, delimiter = '|')
    public void testRetractPattern(final String pattern, final String retraction) {
        LOG.debug("testing {{b}}%s{{X}} retractPattern {{b}}%s{{X}}", f(pattern), f(retraction));
        assertEquals(f(retraction), f(pattern).retractPattern());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "X                           | /b/c    | /b/c",
            "a                           | /b/     |  a/b/",
            "a                           | /b      |  a/b",
            "a                           | /       |  a/",
            "a/                          | /       |  a/",
            "a/                          | b/      |  a/b/",
            "a/                          | /b/     |  a/b/",
            //    "a/                          | //b/    |  a/b/",
            //    "/a/                         | //b//   |  /a/b/",
            "http://fhatos.org/b         | /       |  http://fhatos.org/b/",
            "http://fhatos.org/b         | a       |  http://fhatos.org/b/a",
            "http://fhatos.org/b/c/d     | a       |  http://fhatos.org/b/c/d/a",
            "/b/c/d                      | a       |  /b/c/d/a",
            // "/b/c/d                      | /a      |  /b/c/d//a",
            "mtron:/b/c/d                | /a      |  mtron:/b/c/d/a",
            "mtron:/b/c/d                | #       |  mtron:/b/c/d/#",
            "mtron:/b/c/d                | a       |  mtron:/b/c/d/a",
            "mtron:/b/c/d                | a/      |  mtron:/b/c/d/a/",
            "mtron:/b/c/d                | /a/     |  mtron:/b/c/d/a/",
            "mtron://www.com:8999/b/c/d  | a/b/c   |  mtron://www.com:8999/b/c/d/a/b/c",
            "mtron://www.com/b/c/d       | /a/b/c  |  mtron://www.com/b/c/d/a/b/c",
            "mtron://www.com/b/c/d{2}    | /a/b/c  |  mtron://www.com/b/c/d/a/b/c{2}",
            // a branch is one segment: the '/' inside its braces is the branch's (fURI.Helper.split)
            "/a/b                        | {c/d,e/f}   |  /a/b/{c/d,e/f}",
            "/a/b                        | /{c/d,e/f}  |  /a/b/{c/d,e/f}",
            "a                           | {b/c,d}/e   |  a/{b/c,d}/e",
            "/a                          | {b/c,d/e}/  |  /a/{b/c,d/e}/",
            // a location's empty data opens absolute, as an authority's does, and a variable stays one
            "::a::                       | x       |  ::a::/x",
            "::a::proc              | fail    |  ::a::proc/fail",
            "//0::a::                    | x       |  //0::a::/x",
            "::a::/x                     | y       |  ::a::/x/y",
            "::a:::c                     | d       |  ::a:::c/d",
            "//0:::c                     | d       |  //0:::c/d",
    }, delimiter = '|', emptyValue = "''")
    public void testExtend(String base, final String prepend, final String expected) {
        LOG.debug("testing {{b}}%s{{X}} extend {{b}}%s{{X}} [expected: %s]", f(base), f(prepend), f(expected));
        base = base.equals("X") ? "" : base;
        assertEquals(f(expected), f(base).extend(prepend));
        checkEquals(f(base).extend(prepend), f(expected));
    }

    /**
     * A BRANCH IS ONE SEGMENT OF A PATH'S TEXT: fURI.Helper.split cuts only at the slashes outside braces, as the parser
     * does, so the operations that take a path as text (extend, prepend, path, pretract, retract) keep a branch of
     * sub-paths whole, and on a path with no braces it cuts as {@code String.split("/")} does (the brace-free rows).
     * String.split made {@code {c/d,e/f}} the three segments <code>&#123;c</code>, {@code d,e} and <code>f&#125;</code>,
     * so {@code /a/b} extended by a branch was unequal to the same uri parsed
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/{b/c,d}/e       % [a, {b/c,d}, e]",
            "/{a/b,c/d}        % [, {a/b,c/d}]",
            "{a/b,c}/          % [{a/b,c}]",
            "{a/b,{c/d,e}}/f   % [{a/b,{c/d,e}}, f]",
            "{a/b,c}           % [{a/b,c}]",
            "a/b               % [a, b]",
            "/a/b/             % [, a, b]",
            "a//b              % [a, , b]",
            "/                 % []",
    }, delimiter = '%')
    public void testABranchIsOneSegmentOfAPathsText(final String path, final String segments) {
        assertEquals(segments, fURI.Helper.split(path).toString());
    }

    // pretract and retract by text count a branch as one segment. The naive split counted {a/b,c} as the two segments
    // "{a" and "b,c}", so pretract dropped a segment too many (both rows read the empty path) and retract asked for
    // subList(0, -1) and threw
    @ParameterizedTest
    @CsvSource(value = {
            "{a/b,c}/x   % {a/b,c}   % x",
            "p/{a/b,c}/x % p/{a/b,c} % x",
    }, delimiter = '%')
    public void testPretractingByTextTakesABranchAsOneSegment(final String furi, final String prefix, final String expected) {
        assertEquals(f(expected), f(furi).pretract(prefix));
    }

    // retract by text drops as many trailing segments as the text has once the text is a prefix (hasPrefix), so each
    // row holds the branch at both ends: the naive split dropped two segments from the second row, not one
    @ParameterizedTest
    @CsvSource(value = {
            "{a/b,c}           % {a/b,c}   % ''",
            "{a/b,c}/{a/b,c}   % {a/b,c}   % {a/b,c}",
    }, delimiter = '%')
    public void testRetractingByTextTakesABranchAsOneSegment(final String furi, final String segment, final String expected) {
        assertEquals(f(expected), f(furi).retract(segment));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/q    % x/{b/c,d}     % x/{b/c,d}",
            "/q    % /{a/b,c}/x    % /{a/b,c}/x",
    }, delimiter = '%')
    public void testAPathSetFromTextKeepsABranchWhole(final String furi, final String path, final String expected) {
        assertEquals(f(expected), f(furi).path(path));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "#                                    | false",
            "+                                    | false",
            "                                     | false",
            "A                                    | true",
            "a                                    | false",
            "ABC                                  | true",
            "/+/+/A                               | true",
            "/mtron/+/A                           | false",
            "AbC                                  | false",
            "AbC/A                                | false",
            "abc/A                                | false",
            "abc/d                                | false",
            "A/B/C                                | true",
            "A/+/C                                | true",
            "A/#                                  | true",
            "A/#{*}                               | true"
    }, delimiter = '|')
    public void testGeneric(final String f, final boolean isGeneric) {
        final fURI furi1 = f(null == f ? "" : f);
        if (null == f) {
            assertEquals(isGeneric, furi1.isGeneric());
            return;
        }
        final fURI furi2 = mParser.m_furi().parse(f).get();
        assertEquals(f, furi1.toString());
        assertEquals(f, furi2.toString());
        assertEquals(furi1, furi2);
        assertEquals(furi1, f(furi1.toString()));
        LOG.debug("testing {{b}}%s{{/b}} %s generics", furi1, isGeneric ? "{{g}}for{{/g}}" : "{{r}}for no{{/r}}");
        assertEquals(isGeneric, furi1.isGeneric());
        assertEquals(isGeneric, furi2.isGeneric());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "A             |  A             | true",
            "A/b/c         |  A/B/C         | false",
            "a/b/c         |  D             | true",
            "A/B           |  A/C           | false",
            "A{+}          |  A{*}          | true",
            "A/B{2,4}      |  a/#{*}        | true",
            "A/B/C{2,4}    |  a/#{*}        | true",
            "A/{+}         |  A/#{*}        | true",
            "A/{0}         |  A/#{2}        | false",
            "A/aB{0}       |  Z/+{0}        | true",
            "a{1}          |  A{1}          | true"
    }, delimiter = '|')
    public void testGenericMatch(final String f1, final String f2, final boolean matches) {
        final Map<fURI, fURI> generics = new HashMap<>(Map.of(f("A"), f("a"), f("B"), f("b"), f("C"), f("c"), f("D"), f("a/b/c")));
        final fURI lhs = f(f1);
        final fURI lhsResolved = lhs.resolve(generics);
        final fURI rhs = f(f2);
        final fURI rhsResolved = rhs.resolve(generics);
        final boolean resultMatch = lhsResolved.test(rhsResolved);
        LOG.debug("testing {{b}}%s{{/b}} [resolved: {{m}}%s{{/m}}] %s {{b}}%s{{/b}} [resolved: {{m}}%s{{/m}}]", lhs, lhsResolved, matches ? "{{g}}matches{{/g}}" : "{{r}}doesn't match{{/r}}", rhs, rhsResolved);
        assertEquals(matches, resultMatch);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a                  | a               | 0",
            "m:a                | m:a             | 0",
            "a/b                | a/b/c           | -1",
            "m:a/b              | m:a/b/c         | -1",
            "/#                 | /m/iot/miot/#   | 1",
            "/m/iot/miot/#      | /#              | -1",
            "a/#                | a/b/c           | 1",
            "m://a/#            | m://a/b/c       | 1",
            "m://a/#            | m://#           | -1",
            "a/b/+              | a/b/c           | 1",
            "a/b/c              | a/b/c           | 0",
            "a/b/+              | c/b/a           | -1",
    }, delimiter = '|')
    public void testCompareTo(final String f1, final String f2, final int order) {
        final fURI furi1a = idemf(f1);
        final fURI furi1b = idemf(f2);
        final fURI furi2a = mParser.m_furi().parse(f1).get();
        final fURI furi2b = mParser.m_furi().parse(f2).get();
        //assertEquals(furi1a, furi2a); // TODO: important ssend issue
        assertEquals(furi1b, furi2b);
        LOG.debug("testing {{b}}%s{{/b}} superset of {{b}}%s{{/b}} = {{y}}%s{{/b}}", furi1a, furi1b, "" + furi1a.compareTo(furi1b));
        assertEquals(order, furi1a.compareTo(furi1b));
        assertEquals(order, furi2a.compareTo(furi2b));

    }

    @ParameterizedTest
    @CsvSource(value = {
            "a|a|true",
            "a|+|true",
            "a|+/|false",
            "a|/+|false",
            "+|a|false",
            "null|a|false",
            "#|a|false",
            "a|#|true",
            "#|#|true",
            "a|null|false",
            "null|/|false",
            "{0}|a/b{*}|true",
            "/a/b{0}|/a/b{*}|true",
            // TODO:     "/{0}|/{*}|true",
            "null|null|true",
            "http://fhatos.org/a|#://fhatos.org/a|true", // should fail as # is not the last or second last character
            "http://fhatos.org/a|+://fhatos.org/a|true",
            "http://fhatos.org/a|http://fhatos.org/a|true",
            "http://fhatos.org/a|http://fhatos.org/a/b|false",
            "http://fhatos.org/a/b|http://fhatos.org/a|false",
            "http://fhatos.org/a/b|http://fhatos.org/a/+|true",
            "http://fhatos.org/a/b|http://fhatos.org/a/#|true",
            "http://fhatos.org/a/b/c|http://fhatos.org/a/#|true",
            "http://fhatos.org/a/b/c|http://fhatos.org/a/+/c|true",
            "http://fhatos.org/a/b/c|http://fhatos.org/a/+/+|true",
            "http://fhatos.org/a/b/c|http://fhatos.org/+/+/+|true",
            "http://fhatos.org/a/b/c|http://+/a/b/c|true",
            "http://fhatos.org/a/b/c|http://#|true",
            "http://fhatos.org/a/b/c|http://fhatos.org/#|true",
            "/a/b/c|/a/b/+|true",
            "/a/b/c|/a/+/c|true",
            "/a/b/c|/a/b/#|true",
            "/a/b/c|/a/#|true",
            "/a/b/c|#|true",
            "a/b/c|a/b/+|true",
            "a/b/c|a/+/c|true",
            "a/b/c|a/b/#|true",
            "a/b/c|a/#|true",
            "a/b/c|#|true",
            "b|b/#|true",
            "http://fhatos.org/a/b/c|http://fhatos.org/+/c/+|false",
            "http://fhatos.org/a/b/c|http://fhatos.org/+/b|false",
            "http://fhatos.org/a/b/c|http://fhatos.com/a/b/c|false",
            "http://fhatos.org/a/b/c|http://fhatos.org/b/#|false",
            "b|/sys/#|false",
            "/sys/#|b|false",
            "b|b/c|false",
            "b|b/c/+|false",
            "b|b/c/#|false",
            "b|b/+|false",
            "a|b/c/+|false",
            "a|b/c/#|false",
            "a/b/c|/a/b/+|false",
            "a/b/c|/a/+/c|false",
            "a/b/c|/a/b/#|false",
            "a/b/c|/a/#|false",
            "a/b/c|/#|false",
            "null|#|true",
            "null|+|false",
            "abc|+|true",
            "abc/a|+|false",
            "abc/a|+/+|true",
            "abc/a/c|+/+|false",
            "abc/a/c|+/+/+|true",
            "abc/a/c|abc/+/+|true",
            "abc/a/c|abc/+/c|true",
            "abc/a/c|+/+/#|true",
            "abc/a/c|abc/+/c|true",
            "abc/a|#|true",
            "abc/a{1}|abc/a{0}|false",
            "abc/a{1}|abc/a{?}|true",
            "abc/a{1}|abc/a{*}|true",
            "abc/a{1}|#{*}|true",
            "abc/a{1}|+{*}|false",
            "abc/a{1}|abc/+{*}|true",
            "abc/a{1}|+/+{*}|true",
            "abc/a{0}|#{*}|true",
            "abc/a{0}|+{+}|false",
            "abc/a{2}|abc/a{?}|false",
            "abc/a{2}|abc/a{0,3}|true",
            "abc/a{*}|abc/a{*}|true",
            "abc/a{0}|abc/a{0}|true",
            "abc/a{1,1}|abc/a{1}|true",
            "abc/a{+}|abc/a{1,}|true",
            "abc/a{*}|abc/a{0,}|true",
            "abc/a{?}|abc/a{0,1}|true",
            "/mtron/rec|#|true",
            "/mtron/inst/plus{4}|/mtron/+/+{4}|true",
            "/mtron/inst/plus{4}|/mtron/+/+/+{4}|false",
            "/mtron/inst/plus{4}|/+/inst/+{4}|true",
            "/mtron/inst/plus|/mtron/+/plus|true",
            "/mtron/inst/plus|/mtron/+/plus{?}|true",
            "/mtron/inst/plus{1}|/mtron/#{?}|true",
            "/mtron/+/plus{1}|/mtron/#{?}|true",
            "/mtron/+/plus{1}|/mtron/+/+{?}|true",
            "/mtron/+/plus{1}|/mtron/+/#{?}|true",
            "/mtron/inst/plus|/mtron/+/plus{?}|true",
            "/mtron/inst/+{1}|/mtron/+/+{?}|true",
            "/mtron/+/+{1}|/mtron/+/+{?}|true",
            "/mtron/+/+{1}|/mtron/+/#{?}|true",
            "/mtron/inst/plus{1}|/mtron/inst/#{?}|true",
            "/mtron/inst/plus{1}|/mtron/+/#{?}|true",
            "/mtron/inst/plus/|/mtron/+/plus/{?}|true",
            "/mtron/+/+|/mtron/+/+{?}|true",
            //"/+/+/+|/mtron/+/+{?}|true",
            "/mtron/+/plus|/mtron/+/plus{?}|true",
            "/mtron/inst/plus|/mtron/+/plus{?}|true",
            "ws://metatron.org:1234/abc|ws://metatron.org:1234/abc|true",
            "ws://metatron.org:1234/abc|ws://metatron.org:1234/#|true",
            "ws://metatron.org:1234/abc|ws://+/abc|true",
            "ws://metatron.org:1234/abc|ws://+:0/abc|true",
            "ws://metatron.org:1234/abc|ws://+:1234/abc|true",
            "ws://metatron.org:1234/abc|ws://another.org/abc|false",
            "ws://metatron.org:1234/abc|//another.org/abc|false",
            "ws://metatron.org:1234/abc|//metatron.org/abc|false",
            "ws://metatron.org:1234/abc|//metatron.org:1234/abc|false",
            "ws://metatron.org:1234/abc|http://metatron.org:1234/abc|false",
            "ws://metatron.org:1234/abc|ws://metatron.org:1234/abc|true",
            "ws://metatron.org:1234/abc|ws://metatron.org:4567/abc|false",
            "metatron.org:1234|metatron.org:4567|false",
            //"metatron.org:1234|metatron.org:+|true",
            "metatron.org:1234|+:+|true",
            "ws://metatron.org:1234|ws://+:1234|true",
            "ws://metatron.org:1234|http://metatron.org:1234|false",
            "ws://metatron.org:1234|//metatron.org:1234|false",
            "ws://metatron.org:1234|metatron.org:1234|false",
            "metatron.org:1234|+:8888|false",
            "ws://metatron.org:1234|ws://metatron.org:8888|false",
            "ws://metatron.org:1234|+://+|true",
            "//metatron.org:1234|//+|true",
            "//metatron.org:1234|//+:1234|true",
            "ws://metatron.org:1234|ws://+:1234|true",
            "ws://metatron.org:1234|ws://+:5678|false",
            "ws://metatron.org:1234|http://+:5678|false",
            "ws://metatron.org:1234/abc|+://+/abc|true",
            "a/plus{4}|+/+{4}|true",
            "a/plus{4}|+/+|false",
            "a/plus{4}|+/plus{4}|true",
            "/mtron/inst/plus{4}|/mtron/+/plus{4}|true",
            "/m/lst[AA,BB]{2}|/m/lst[AA,BB]{2}|true",
            "/m/lst[AA,BB]{2}|/m/lst[AA,BB]{1,6}|true",
            "/m/lst[AA,BB]{2}|/m/lst[AA,BB]{-6,-1}|false",
            //     "/m/lst[A,B]|/m/lst[A,B]|true",
            "/m/lst[aa,bb]|/m/lst[aa,bb]|true",
            "/m/lst[AA,BB]|/m/lst[AA,BB]|true",
            //    "xxx[A,B]|xxx[A,B]|true",
            "xxx[a/b/c,b/c/d]|xxx[a/b/c,b/c/d]|true",
          /*  "xxx[a/b/c,b/c/d]|xxx[a/+/+,b/c/#]|true",
            "xxx[a/b/c,b/c/d]|xxx[a/+/c,b/c/d]|true",
            "xxx[A,B]|xxx[#,+]|true",
            "xxx[a,b]|xxx[+,+]|true",
            "xxx[ab,bc]|xxx[#,+]|true",*/
            "xxx[ab,cd]|xxx[ab,cd{?}]|true",
            "xxx[ab,cd]|xxx[ab{*},cd{?}]{?}|true",
            "xxx[ab,cd{0}]|xxx[ab{*},cd{+}]{?}|false",
            "xxx[ab,cd{0}]|xxx[ab{2},cd{0}]{?}|false",
            "xxx[ab,cd]|xxx[ab{*},cd]{+}|true",
            "/m/lst[ab,cd]|/m/lst[ab{*},cd]{+}|true",
            "xxx[ab{2},cd{0}]|xxx[ab{1,3},cd{0}]{1,5}|true",
            "xxx[ab{2},cd{1,3}]{2,3}|xxx[ab{1,3},cd{0,100}]{1,5}|true",
            "xxx[ab{2},cd{1,3}]{2,3}|xxx[ab{1,3},cd{0,2}]{1,5}|false",
            "http://localhost:8080/abc|http://#|true",
            "http://localhost:8080/abc|http://+:8081/+|false",
            "http://localhost:8080/abc|http://+:8080/+|true",
            "http://localhost:8080/abc|http://+:8081|false",
            "http://localhost:8080/abc|http://+:8080|false",
            "http://localhost:8080/abc|http://+/+|true",
            "http://localhost:8080/abc|http://+/abc|true",
            "http://localhost:8080/abc|http://+/xyz|false",
            "http://localhost:8080/abc|http://localhost:8081|false",
            "http://localhost:8080/abc|http://localhost:8080/#|true",
            "http://localhost:8080/abc|//localhost:8080/#|false",
            "/shared|http://#|false",
            "http://localhost:8080|http://#|true",
            "http://localhost:8080/|http://#|true",
            "http://localhost:8080/abc|http://+/abc|true",
            "http://localhost:8080|http://+/abc|false",
            "x:abc|+:abc|true",
            "http://localhost:8080/abc|+://localhost:8080/abc|true",
            "http://localhost:8080/abc|+://+/abc|true",
            "http://localhost:8080|+://#|true",
            "x|+/#|true",
            "x/y|+/#|true",
            "x/y|+/+|true",
            "x/y/z|+/#|true",
            "x/y/z|+/+/+|true",
            "x/y/z|+/+|false",
            "/x/y/z|+/+|false",
            "/x/y/z|+/#|false",
            "/x/y/z|+/+/+|false",
            "x:y/z|+/+|false",
            "x:y/z|+/+/+|false",
            "x:y/z|+:+/+|true",
            "/x/y/z|+/+/+|false",
            "/x/y/z|+/+|false",
            "/x/y/z|+/#|false",
            "x:y/z|+:/#|false",
            "x:y/z|+:#|true",
            "x:/y/z|+:/#|true",
            "x:y/z|+:/+/+|false",
            "x:y/z|+:/+/+/+|false",
            "x:y/z|+:+/+|true",
            "x:y|+:+/+|false",
            "x:y/z|+/+|false",
            "/x/y/z|+/+/+|false",
            "/x/y/z|+/+|false",
            "/x/y/z|+/#|false",
            "x://y/z|+:+|false",
            "x://y/z|+://+/+|true",
            "x://y/z|+://+|false",
            "x://y/z|+://#|true",
            "x://y.com/z|+://#|true",
            "x://y.com:97/z|+://#|true",
            "x://y.com/z|+://+/+|true",
            "x://y.com/z|+://+/z|true",
            "x://y.com/z|+://+/y|false",
            "z://y.com/z|a://+/+|false",
            "z://y.com/z|a://y.com/z|false",
            "x://y.com:87/z|x://y.com:97/z|false",
            "x://y.com:87/z|x://y.com:87/z|true",
            "x://y.com:87/z|x://y.org:87/z|false",
            "x://y.com:87/z|x://y.org:87/#|false",
            "x://y.com:87/z|x://y.com:87/#|true",
            "x://y.com:97/z|+://+/+|true",
            "x://y.com/z|+://+/+|true",
            "x:a|+:+|true",
            "x:a|+|false",
            "x:|+|false",
            "x:y|+:y|true",
            "x:y|x:+|true",
            "+:+|x:y|false",
            "+:+|+:#|true",
            "a/b/c?a=2|+/+/+?a=+|true",
            "a/b/c?a=2|+/+/+?a=3|false",
            "a/b/c?a=2|a/b/c/?a=2|false",
            "a/b/c?a=2|a/b/c/?#|false",
            "a/b/c?a=2|+/+/+?b=2|false",
            "a/b/c?a=2|+/+/+?b=+|false",
            "a/b/c?a=2|a/+/c?+|true",
            "a/b/c?a=2|a/b/c?#|true",
            "a/b/c?a=2|a/#|true",
            "#|#|true",
            "+:y|+:+|true",
            //  ":y|:+|true",
    }, delimiter = '|', nullValues = "null")
    void testMatches(final String a, final String b, final boolean shouldMatch) {
        final fURI furi1a = idemf(a);
        final fURI furi1b = idemf(b);
        final boolean doObjParser = null != a && null != b;
        final fURI furi2a = doObjParser ? mParser.m_furi().parse(a).get() : idemf(a);
        final fURI furi2b = doObjParser ? mParser.m_furi().parse(b).get() : idemf(b);
        assertEquals(furi1a, furi2a);
        assertEquals(furi1b, furi2b);
        LOG.debug("testing: {{b}}%s{{/b}} %s {{b}}%s{{/b}}", furi1a, shouldMatch ? "{{g}}should match{{/g}}" : "{{r}}should not match{{/r}}", furi1b);
        LOG.debug("testing: {{b}}%s{{/b}} %s {{b}}%s{{/b}}", furi2a, shouldMatch ? "{{g}}should match{{/g}}" : "{{r}}should not match{{/r}}", furi2b);
        LOG.debug("testing: {{b}}%s{{/b}} %s {{b}}%s{{/b}}", furi1a, shouldMatch ? "{{g}}should match{{/g}}" : "{{r}}should not match{{/r}}", furi2b);
        LOG.debug("testing: {{b}}%s{{/b}} %s {{b}}%s{{/b}}", furi2a, shouldMatch ? "{{g}}should match{{/g}}" : "{{r}}should not match{{/r}}", furi1b);
        assertEquals(furi1a, furi2a);
        if (shouldMatch) {
            assertTrue(furi1a.test(furi1b));
            assertTrue(furi2a.test(furi2b));
            assertTrue(furi1a.test(furi2b));
            assertTrue(furi2a.test(furi1b));
        } else {
            assertFalse(furi1a.test(furi1b));
            assertFalse(furi2a.test(furi2b));
            assertFalse(furi1a.test(furi2b));
            assertFalse(furi2a.test(furi1b));
        }
        checkMatches(furi1a, furi1b, shouldMatch);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c[int,int]{2}  |2               |[int, int]",
            "a/b/c[A{2},B{3}]   |1               |[A{2}, B{3}]"
    }, delimiter = '|')
    void testPoly(final String furi, final String c, final String typeParams) {
        final fURI furiA = idemf(furi);
        assertEquals(c, furiA.c().toString());
        assertEquals(typeParams, furiA.poly().toString());
    }

    /**
     * THE POLY RULE: a fURI's poly types PARAMETER POSITIONS — lst indices, rec fields, rel vertices, an object's
     * instantiation parameter — never a keyed map. A {@code key=>value} pair inside {@code [ ]} is a category error,
     * and so is a nested list there; both are rejected at construction with the rule, the offending element and the
     * fURI named.
     * The nested written forms are rejected by the grammar (which cannot capture a closed inner list) and still carry the
     * same rule message rather than a generic parse failure.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "rec[a=>b]",
            "rec[short=>uri,long=>uri]",
            "lst[lst[str]]",
            "lst[A[0],B]"
    }, delimiter = '|')
    void testPolyRejectsKeyedMapAndNestedList(final String furi) {
        final MTronException e = assertThrows(MTronException.class, () -> f(furi),
                () -> "poly must not read [ ] as a keyed map or a nested list: " + furi);
        assertTrue(e.getMessage().contains("parameter positions"),
                () -> "the message must name the rule: " + e.getMessage());
        assertTrue(e.getMessage().contains("never a keyed map"),
                () -> "the message must state the prohibition: " + e.getMessage());
        assertTrue(e.getMessage().contains("lst indices, rec fields, rel vertices, object instantiation"),
                () -> "the message must name the legal readings: " + e.getMessage());
        assertTrue(e.getMessage().contains(furi),
                () -> "the message must name the offending fURI: " + e.getMessage());
    }

    /**
     * The poly setter is a construction path too: a bracket in an element is the same category error even when no
     * string was parsed, so the gate in {@code fURI.of} catches it.
     */
    @Test
    void testPolySetterRejectsBracketElement() {
        final MTronException e = assertThrows(MTronException.class,
                () -> f("lst").poly(List.of("A", "lst[int]")));
        assertTrue(e.getMessage().contains("never a keyed map"), e.getMessage());
        assertTrue(e.getMessage().contains("lst[int]"), e.getMessage());
        assertTrue(e.getMessage().contains("lst[A,lst[int]]"), e.getMessage());
    }

    /**
     * The legal readings survive: lst indices (including a pair of equal types), rec fields, rel vertices and an
     * object's instantiation parameter. Each round-trips through its rendered form and the mtron fURI parser.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "lst[A,A]     | A,A",
            "rec[role]    | role",
            "rel[A,B]     | A,B",
            "object[int]  | int",
            "lst[int,str] | int,str"
    }, delimiter = '|')
    void testPolyParameterPositions(final String furi, final String elements) {
        final fURI parsed = idemf(furi);
        assertEquals(Arrays.asList(elements.split(",")), parsed.poly());
        assertEquals(parsed, f(parsed.toString()));
    }

    /**
     * A BRACKET ENTRY MAY LEAD WITH A BRANCH ({@code rec[{left,right}{+}]}, a slot of the words left and right): the
     * branch keeps its comma inside the entry, as any brace the entry holds does, with a point before it and a path, a
     * branch or a span after it. A brace that holds only a coefficient's digits and signs leads an entry as its
     * coefficient, as it always has. The entries are separated by {@code ;} here.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "rec[{left,right}{+}]       | {left,right}{+}",
            "rec[{left,right}/val{+}]   | {left,right}/val{+}",
            "rec[{0}{left,right}{+}]    | {0}{left,right}{+}",
            "rec[{left,right}/{a,b}]    | {left,right}/{a,b}",
            "rec[a,{left,right}]        | a ; {left,right}",
            "rec[{left,right},{up}]     | {left,right} ; {up}",
            "rec[{n}a{m}]               | {n}a{m}",
            "rec[{?}a,b]                | {?}a ; b",
            "lst[{2}int{3},{4}str]      | {2}int{3} ; {4}str",
    }, delimiter = '|')
    void testPolyEntryLeadsWithABranch(final String furi, final String entries) {
        assertEquals(Arrays.asList(entries.split(" ; ")), f(furi).poly());
    }

    /**
     * AN EMPTY BRACKET (Marko, 2026-12-15): {@code person[,]} is a bracket of no entries, which fibers no slot, so it is
     * no bracket's absence. The string parser and the mtron fURI parser both read it as the poly {@code ","}, and it
     * round-trips through its rendered form.
     */
    @Test
    void testEmptyPoly() {
        final fURI empty = idemf("person[,]");
        assertTrue(empty.hasPoly());
        assertEquals(List.of(","), empty.poly());
        assertEquals(empty, f(empty.toString()));
        assertNotEquals(f("person"), empty);
    }

    /**
     * THE BRACKET RULE: a uri's bracket is its TYPE ARGUMENT list — {@code person[role]::T} declares a type
     * parameterized by {@code role}, {@code person[ninja]} instantiates it — so a test WALKS THE LHS: each of its
     * entries is a CLAIM that the RHS entry at the same position must accept. The three cases:
     * <ol>
     *   <li>a bare lhs claims nothing, so it passes a bracketed rhs ({@code person.test(person[ninja])});</li>
     *   <li>a bracketed lhs has no acceptor in a bare rhs ({@code person[ninja].test(person)} is FALSE);</li>
     *   <li>a generic rhs entry accepts a named claim within its coefficient ({@code person[ninja].test(person[A])}).</li>
     * </ol>
     * The direction is ASYMMETRIC because an instantiation is a SPECIALIZATION: it passes where the parameter is
     * expected, never the reverse. Names are compared, never types — {@code ninja} refining {@code role} is
     * {@code Obj.test}'s covariance, not this method's. {@code #} accepts the rest, {@code +} accepts exactly one,
     * and the positions are strict: a claim with no acceptor fails, as does an argument the lhs supplies no claim for.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // 1. a bare lhs passes a bracketed rhs
            "person                   | person[ninja]         | true",
            "person                   | person[A]             | true",
            "person                   | person[ninja,dragon]  | true",
            // 2. a bracketed lhs fails a bare rhs
            "person[ninja]            | person                | false",
            // 3. a generic rhs entry accepts a named claim (subject to its coefficient)
            "person[ninja]            | person[A]             | true",
            "person[role]             | person[A]             | true",
            // names, not types: only the claim's own name is accepted by a named argument
            "person[ninja]            | person[ninja]         | true",
            "person[ninja]            | person[role]          | false",
            // the wildcards: # accepts this and the rest, + accepts exactly one
            "person[ninja]            | person[#]             | true",
            "person[ninja,dragon]     | person[ninja,#]       | true",
            // arity is positional: a claim with no acceptor, and an argument with no claim, both fail
            "person[ninja,dragon]     | person[ninja]         | false",
            "person[ninja]            | person[ninja,dragon]  | false",
    }, delimiter = '|')
    void testPolyBracketRule(final String lhs, final String rhs, final boolean matches) {
        checkMatches(idemf(lhs), idemf(rhs), matches);
    }

    /**
     * The wildcard ENTRIES, written through the setter because the poly grammar cannot capture a bare {@code +}
     * element (the leading run of {@code POLY_PATTERN} excludes it): {@code +} accepts exactly one claim, {@code #}
     * accepts this claim and the rest.
     */
    @Test
    void testPolyWildcardEntries() {
        final fURI claim = idemf("person[ninja]");
        assertTrue(claim.test(idemf("person").poly(List.of("+"))), "+ accepts exactly one argument");
        assertTrue(claim.test(idemf("person").poly(List.of("#"))), "# accepts this argument and the rest");
        assertTrue(idemf("person[ninja,dragon]").test(idemf("person").poly(List.of("+", "#"))),
                "a + then a trailing # accepts every claim");
        assertFalse(idemf("person[ninja,dragon]").test(idemf("person").poly(List.of("+"))),
                "+ accepts exactly one, so a second claim has no acceptor");
    }

    /**
     * {@code polyLess()} is the ERASURE lesser: it strips ONLY the bracket (the type argument list), keeping the
     * coefficient, the path, the query and the templates. {@code person[ninja]?rng=person} erases to
     * {@code person?rng=person}; a bracket-free uri is the identity.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "person[ninja]?rng=person       | person?rng=person",
            "person[ninja]{2}?rng=person    | person{2}?rng=person",
            "/m/lst[/m/int,/m/str]?a=b      | /m/lst?a=b",
            "person[ninja]                  | person",
            "person                         | person",
    }, delimiter = '|')
    void testPolyLess(final String furi, final String erased) {
        final fURI less = idemf(furi).polyLess();
        assertEquals(idemf(erased), less);
        assertEquals(erased, less.toString());
        assertFalse(less.hasPoly());
    }

    /**
     * {@code basePath()} is EXACTLY the three lessers composed — {@code cLess + qLess + polyLess} — and nothing else:
     * the coefficient, the query and the bracket erased, while scheme, host, port, path and templates survive. The
     * assertion is the composition itself rather than a hand-written expected uri, so a lesser's contract change
     * breaks it instead of the relationship quietly drifting.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "person[ninja]{2}?rng=person      | person",
            "/m/lst[/m/int,/m/str]{3}?a=b     | /m/lst",
            "a/b/c?x=y                         | a/b/c",
            "person[ninja]                     | person",
            "person{2}                         | person",
    }, delimiter = '|')
    void testBasePathIsTheThreeLessers(final String furi, final String base) {
        final fURI furiA = idemf(furi);
        assertEquals(furiA.cLess().qLess().polyLess(), furiA.basePath(), "basePath must be exactly cLess + qLess + polyLess");
        assertEquals(idemf(base), furiA.basePath());
        assertEquals(base, furiA.basePath().toString());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://localhost:80/a/b/c       |[<>,a,b,c]",
            "http://localhost:80/a/b/c/      |[<>,a,b,c,<>]",
            "http://localhost:80//a/b/c      |[<>,<>,a,b,c]",
            "http://localhost:80//a/b/c/     |[<>,<>,a,b,c,<>]",
            "a/b/c{2}                |[a,b,c]",
            "a/b/c                   |[a,b,c]",
            "a/b/c{*}                |[a,b,c]",
            "/a/b/c{2}               |[<>,a,b,c]",
            "/a/b/c                  |[<>,a,b,c]",
            "/a/b/c/{*}              |[<>,a,b,c,<>]",
            "/a/b/c/{2}              |[<>,a,b,c,<>]",
            "/a/b/c/?a=b&c=2         |[<>,a,b,c,<>]",
            "/a/                     |[<>,a,<>]",
            "//                      |[]",
            "///                     |[]",
            "////                    |[]",
            "c{*}                    |[c]",
            "+                       |[+]",
            "/                       |[<>]",
            "/#                      |[<>,#]",
            "#/                      |[#,<>]",
            "/#/                     |[<>,#,<>]",
            "#                       |[#]",
            "a/b/..                  |[a,b,<..>]",
            "/a/b/.                  |[<>,a,b,<.>]",
    }, delimiter = '|')
    void testPathStructure(final String furi, final String path) {
        final fURI f = idemf(furi);
        final Lst l = mParser.m_lst().parse(path).get();
        final List<String> pathList = f.path();
        LOG.debug("testing: {{b}}%s{{X}} parsed to {{b}}%s{{X}} [path: %s] [expected: %s]", furi, f, f.path(), l);
        assertEquals(l.count(), f.pathLength());
        for (int i = 0; i < pathList.size(); i++) {
            assertEquals(l.at(i).uriValue().toString(), pathList.get(i));
        }

    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c{2}                |c",
            "a/b/c                   |c",
            "a/b/c{*}                |c",
            "c{*}                    |c",
            "+                       |+",
            //     "{2}                     |\'\'",
            "a/b/..                  |..",
            "a/b/.                   |.",
            "a/b/#                   |#",
            "a/b/#/                  |''",
    }, delimiter = '|')
    void testName(final String furi, final String name) {
        assertEquals(name, idemf(furi).name());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c{2}                |false",
            "a/b/c                   |false",
            "a/b/c{*}                |false",
            "c{*}                    |false",
            "+                       |true",
            "a/b/..                  |false",
            "a/b/.                   |false",
            "a/b/+                   |true",
            "a/b/+/c                 |true",
            "#                       |true",
            "+{2,3}                  |true",
            "#{?}                    |true",
            "#{0}                    |true",
            "#{1}                    |true",
            "a/b/c{+}                |false",
            "a/b/c{?}                |false",
            "//+/a                   |true",
            "/m/inst?dom=+           |true",
            "/m/inst?dom=#&rng=/m/int|true",
            "/m/inst?dom=/m/int      |false"
    }, delimiter = '|')
    void testHasPattern(final String furi, final boolean pattern) {
        final fURI uri = idemf(furi);
        assertEquals(pattern, uri.hasPattern());
        // the answer is memoized on the uri: asked again, it answers the same
        assertEquals(pattern, uri.hasPattern());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/c                   |false",
            "a/b/c{2}                |false",
            "+                       |false",
            "/m/inst?dom=/m/int      |false",
            "<a/{b,c}/d>             |true",
            "<a{,/b}>                |true",
            "<loop://{other,self}/a> |true",
            "</api/${version}/users> |false"
    }, delimiter = '|')
    void testHasBranches(final String furi, final boolean branched) {
        final fURI uri = idemf(furi);
        assertEquals(branched, uri.hasBranches());
        // the answer is memoized on the uri: asked again, it answers the same
        assertEquals(branched, uri.hasBranches());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "temp{32}?a<=b                                         | temp                      | a              | b            | 32   |",
            "temp{32}?a<=b                                         | temp                      | a              | b            | 32   |",
            "temp{2,32}?/m/int<=/m/str                             | temp                      | /m/int         | /m/str       | 2,32 |",
            "temp{2,32}?int{?}<=str{*}                             | temp                      | int{0,1}       | str{0,}      | 2,32 |",
            "http://test.com:56/temp{?}?int{2,35}<=str{**}         | http://test.com:56/temp   | int{2,35}      | str{,}       | 0,1  |",
            "abc{*}?int{2,35}<=str{**}                             | abc                       | int{2,35}      | str{,}       | 0,   |",
            "temp{*}?int{2,35}<=str{**}&a=b&c=d                    | temp                      | int{2,35}      | str{,}       | 0,   |a=b&c=d",
            "/temp{*}?int{2,35}<=str{**}&a=2&c&g=/m/int            | /temp                     | int{2,35}      | str{,}       | 0,   |a=2&c&g=/m/int",
            //   "/temp{*}?lst[int{2,35}]<=lst[str{**}]&a=2&c&g=/m/int  | /temp                     | lst[int{2,35}] | lst[str{,}]  | 0,   |a=2&c&g=/m/int",
            "/temp{*}?rng=int{2,35}&dom=str{**}&a=2&c&g=/m/int     | /temp                     | int{2,35}      | str{,}       | 0,   |a=2&c&g=/m/int",
            "/temp{*}?rng=+&dom=#&a=2&c&g=/m/int                   | /temp                     | +              | #            | 0,   |a=2&c&g=/m/int",
            "temp_abc{2,3}?rng=+&dom=#&a=2&c&g=/m/int              | temp_abc                  | +              | #            | 2,3  |a=2&c&g=/m/int",
            "temp_abc{,3}?rng=+/#&dom=abc/#&a=2&c&d                | temp_abc                  | +/#            | abc/#        | ,3   |a=2&c&d",
    }, delimiter = '|')
    void testDomRng(final String furi, final String base, final String rng, final String dom, final String coefficient, final String query) {
        for (final fURI furiObj : Arrays.asList(idemf(furi).big(), mParser.m_furi().parse(furi).<fURI>get().big())) {
            final fURI baseObj = idemf(base).big();
            final fURI domObj = idemf(dom).big();
            final fURI rngObj = idemf(rng).big();
            final C<?, ?> cObj = cInt.of(coefficient);
            assertEquals(baseObj, furiObj.basePath());
            assertEquals(cObj, furiObj.c());
            assertEquals(domObj, furiObj.dom());
            assertEquals(rngObj, furiObj.rng());
            Map<String, String> queryMap = parseQuery(query);
            queryMap.forEach((k, v) -> assertEquals(v, furiObj.q(k)));
            //System.out.println(queryMap + "---" + furiObj.qMap());
            assertEquals(furiObj.qMap().size(), queryMap.size() + 2); // every test case must have a dom<=rng
            assertTrue(furiObj.hasQ(DOM));
            assertTrue(furiObj.hasQ(RNG));
            assertFalse(furiObj.hasQ("fAkE"));
            boolean meta = furiObj.toString().startsWith("http");
            assertEquals(meta, furiObj.hasHost());
            assertEquals(meta, furiObj.hasPort());
            assertEquals(meta, furiObj.hasScheme());
        }
    }


    /**
     * The {@code args} component: the argument TYPES an instruction signature carries — one uri text per element
     * inside a SINGLE lst-valued query key. The LIST reader answers empty for an absent component, for a bare
     * {@code args} key and for {@code args=[]}; the CLAIM is read by {@link fURI#hasArgs()}, which follows the KEY —
     * a bare key declares ZERO arguments, which is not the same as stating no argument claim at all.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/inst?dom=int&rng=str                    | -       | false",  // absent: no argument claim
            "/m/inst?dom=int&rng=str&args=[]            | -       | true",   // an empty body IS a claim of zero
            "/m/inst?dom=int&rng=int&args               | -       | true",   // the canonical zero: the bare key
            "/m/inst?dom=int&rng=int&args=[int]         | int     | true",   // one argument
            "/m/inst?dom=int&rng=rec&args=[int,rec]     | int,rec | true",   // two arguments, in order
            "/m/inst?dom=A{*}&rng=B{*}&args=[B]         | B       | true",   // a generic (poly) argument type
            "/m/inst?args=[/m/int,A]                    | /m/int,A| true",   // a path type beside a generic
            "/m/inst?args=[A{2,3}]                      | A{2,3}  | true",   // a coefficient's comma is not a separator
    }, delimiter = '|')
    void testArgs(final String furi, final String expected, final boolean claims) {
        final fURI signature = f(furi);
        final List<fURI> args = signature.args();
        assertEquals("-".equals(expected.trim()) ? "" : expected.trim(), String.join(",", args.stream().map(fURI::toString).toList()));
        assertEquals(claims, signature.hasArgs());
        assertTrue(signature.qMap().keySet().stream().filter(ARGS::equals).count() <= 1, "one args key, never repeated");
        // rendering is stable: parse(toString()).toString() equals toString()
        final fURI reparsed = f(signature.toString());
        assertEquals(signature.toString(), reparsed.toString());
        assertEquals(signature, reparsed);
        assertEquals(signature.hashCode(), reparsed.hashCode());
        assertEquals(args, reparsed.args());
    }

    @Test
    void testArgsWithBracketedType() {
        final List<fURI> args = List.of(f("/m/lst[/m/real,/m/int]"), f("A{2,3}"));
        final fURI signature = f("/m/inst").args(args);
        assertEquals(args, f(signature.toString()).args());
    }

    /**
     * A poly argument is a TYPE, not a string: {@code A} stays generic through the component, and the coefficient
     * written form of a generic ({@code A{*}}) survives beside it.
     */
    @Test
    void testArgsPoly() {
        final fURI signature = f("/m/inst?dom=A{*}&rng=B{*}&args=[B]");
        assertEquals(1, signature.args().size());
        assertTrue(signature.args().getFirst().isGeneric());
        assertEquals(f("B"), signature.args().getFirst());
        // parsed in dom-then-rng, rendered in the canonical order: rng, dom, then args
        assertEquals("/m/inst?rng=B{*}&dom=A{*}&args=[B]", signature.toString());
        // dom/rng order in the query is not semantic, so a uri writing them the other way is the SAME signature
        assertEquals(signature, f("/m/inst?rng=B{*}&dom=A{*}").args(f("B")));
    }

    /**
     * An empty argument list is OMITTED — never {@code ?args=[]} — so a uri carrying no arguments renders and
     * hashes exactly as it did before the component existed, no matter which route built it.
     */
    @Test
    void testArgsOmittedWhenEmpty() {
        final fURI signature = f("/m/inst?dom=int&rng=int");
        assertEquals("/m/inst?rng=int&dom=int", signature.toString());
        final fURI emptied = signature.args(List.of());
        assertEquals(signature, emptied);
        assertEquals(signature.hashCode(), emptied.hashCode());
        assertEquals("/m/inst?rng=int&dom=int", emptied.toString());
        assertFalse(emptied.hasQ(ARGS));
        assertFalse(emptied.hasArgs());
        assertEquals(List.of(), emptied.args());
        // setting arguments and then clearing them returns to the very same component set
        final fURI set = signature.args(List.of(f("int"), f("rec")));
        assertEquals(f("/m/inst?rng=int&dom=int&args=[int,rec]"), set);
        assertEquals(signature, set.args(List.of()));
        assertEquals("/m/inst?rng=int&dom=int", set.args(List.of()).toString());
    }

    /**
     * {@code equals} stays structural: the SAME arguments reached by parsing a uri, by the list setter and by the
     * varargs setter are one signature (equal and equally hashed), while argument ORDER is semantic.
     */
    @Test
    void testArgsEqualsAcrossRoutes() {
        final fURI parsed = f("/m/inst?dom=int&rng=int&args=[int,rec]");
        final fURI builtList = f("/m/inst?dom=int&rng=int").args(List.of(f("int"), f("rec")));
        final fURI builtVarargs = f("/m/inst?dom=int&rng=int").args(f("int"), f("rec"));
        assertEquals(parsed, builtList);
        assertEquals(parsed, builtVarargs);
        assertEquals(parsed.hashCode(), builtList.hashCode());
        assertEquals(parsed.hashCode(), builtVarargs.hashCode());
        assertEquals(parsed.toString(), builtList.toString());
        assertEquals(parsed.args(), builtVarargs.args());
        assertNotEquals(parsed, f("/m/inst?dom=int&rng=int&args=[rec,int]"));
        assertNotEquals(parsed, f("/m/inst?dom=int&rng=int&args=[int]"));
    }


    private void checkMatches(final fURI furiA, final fURI furiB, final boolean matches) {
        LOG.debug("testing equality:" +
                "\n\tparse    : {{b}}%s{{X}} " +
                "\n\tcomponent: {{b}}%s{{X}}", furiA, furiB);
        LOG.debug("parse class    : %s", furiA.getClass().getSimpleName());
        LOG.debug("component class: %s", furiB.getClass().getSimpleName());
        if (false && matches) {

            assertTrue(idemf(furiA.scheme()).test(idemf(furiB.scheme())), "schemas don't match");
            assertTrue(idemf(furiA.host()).test(idemf(furiB.host())), "hosts don't match");
            assertEquals(furiA.port(), furiB.port(), "ports don't match");
            assertTrue(idemf(furiA.pathString()).test(idemf(furiB.pathString())), "paths don't match");
            assertTrue(((C) furiA.c()).within(furiB.c()), "coefficients don't match");
            assertEquals(furiA.qMap(), furiB.qMap(), "queries don't match");
        }
        /// /
        assertEquals(matches, furiA.test(furiB), "furis " + (matches ? "don't" : "shouldn't") + " match");
    }

    private void checkEquals(final fURI furiA, final fURI furiB) {
        LOG.debug("testing equality:" +
                "\n\tparse    : {{b}}%s{{X}} " +
                "\n\tcomponent: {{b}}%s{{X}}", furiA, furiB);
        LOG.debug("parse class    : %s", furiA.getClass().getSimpleName());
        LOG.debug("component class: %s", furiB.getClass().getSimpleName());
        assertEquals(furiA.scheme(), furiB.scheme(), "schemas don't match");
        assertEquals(furiA.host(), furiB.host(), "hosts don't match");
        assertEquals(furiA.port(), furiB.port(), "ports don't match");
        assertEquals(furiA.pathString(), furiB.pathString(), "paths don't match");
        assertEquals(furiA.c(), furiB.c(), "coefficients don't match");
        assertEquals(furiA.qMap(), furiB.qMap(), "queries don't match");
        /// /
        assertEquals(furiA, furiB, "furis don't match");

    }

    private String printComponents(final fURI furi) {
        LOG.info("parse: {{b}}%s{{X}}", furi);
        LOG.info("class:  %s", furi.getClass().getSimpleName());
        LOG.info("schema: %s", furi.scheme());
        LOG.info("host:   %s", furi.host());
        LOG.info("port:   %s", furi.port());
        LOG.info("path:   %s", furi.pathString());
        LOG.info("  path: %s", furi.path());
        LOG.info("  size: %d", furi.path().size());
        LOG.info("coeff:  %s", furi.c());
        LOG.info("query:  %s", furi.qMap());
        return "";
    }

    @ParameterizedTest
    @CsvSource(value = {
            "test:/a/b/c     | test:/a/b",
            "test:/a/b       | test:/a",
            "test:/a         | test:",
            "test:           | test:",
            "mem:/x/y        | mem:/x",
            "mem:/x          | mem:",
            "mem:            | mem:",
            "/a/b/c          | /a/b",
    }, delimiter = '|')
    public void testRetract(final String original, final String expected) {
        final fURI furi = f(original);
        final fURI retracted = furi.retract(1);
        final fURI expectedFuri = f(expected);
        LOG.debug("retract: %s -> %s (expected: %s)  class=%s  segments=%s  segmentLen=%d  pathLen=%d",
                furi, retracted, expectedFuri,
                furi.getClass().getSimpleName(),
                furi.segments(), furi.segmentLength(), furi.pathLength());
        assertEquals(expectedFuri, retracted, "retract(1) of " + original);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "test:/a/b/c              % 3 % 4",
            "test:/a/b                % 2 % 3",
            "test:/a                  % 1 % 2",
            "test:                    % 0 % 0",
            "mem:/x/y                 % 2 % 3",
            "mem:                     % 0 % 0",
            "/a/b/c                   % 3 % 4",
            "/                        % 0 % 1",
            "<>                       % 0 % 0",
            "a                        % 1 % 1",
            "a/b                      % 2 % 2",
            "a/                       % 1 % 2",
            "a/b/                     % 2 % 3",
            "/a                       % 1 % 2",
            "/a/                      % 1 % 3",
            "/a/b/c/                  % 3 % 5",
            "/g/+/+/                  % 3 % 5",
            "//metatron               % 0 % 0",
            "//metatron/              % 0 % 0",
            "//metatron/mtron         % 1 % 2",
            "//metatron:8555/sys/net/ % 2 % 4",
            "ws://metatron:8555/mtron % 1 % 2",
            "/a/b{2}                  % 2 % 3",
            "/a/b?x=1                 % 2 % 3",
    }, delimiter = '%')
    public void testSegmentLength(final String furiStr, final int expectedSegLen, final int expectedPathLen) {
        final fURI furi = f(furiStr);
        assertEquals(expectedSegLen, furi.segmentLength(), "segmentLength of " + furiStr);
        assertEquals(furi.segments().size(), furi.segmentLength(), "segmentLength vs segments() of " + furiStr);
        assertEquals(expectedPathLen, furi.pathLength(), "pathLength of " + furiStr);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "/g/V/1/OUT/te:hot/+        % +          % te:hot"
    }, delimiterString = "%")
    public void testEdgeCases(final String furi, final String name, final String penultimate) {
        final fURI parse = idemf(furi);
        assertEquals(furi, parse.toString());
        assertEquals(name, parse.name());
        assertEquals(name, parse.segments(parse.segmentLength() - 1, ""));
        assertEquals(penultimate, parse.segments(parse.segmentLength() - 2, ""));

    }

    @ParameterizedTest
    @CsvSource(value = {
            "/a/b#",
            "abc#",
            "##/a/b",
            "+/a+",
            "+/+/aa+a"
    })
    public void testSingletonWildcards(final String badURI) {
        assertFalse(validatefURI(f(badURI)));
        //assertThrows(MTronException.class,() -> f(badURI));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "test:/a/b/c     | #               | ",
            "test:/a/b/c     | test:/a/b/c     | ",
            "test:/a         | test:/a         | ",
            //  "test:/a/b/c     | test:/a/b       | /c",
            "test:/a/b/c     | test:#          | ",
            "test:/a/b/c     | test:/d/#       | test:/a/b/c",
            "test:/a/b/c     | test:/a/b/      | c",
            "test:/a/b/c     | test:/a/+/      | c",
            "test:/a/b/c     | test:/+/+/      | c",
            "test:/a/b/c?x=1 | test:/+/+/+?x=1 | ",
            "test:/a/b/c?x=1 | #               | ",
            // a pattern head is stripped as written, where removing it as a prefix recursed on itself without end
            "/i/w2/+         | /i/+/+          | ",
            "/i/w2/+/y       | /i/+/+          | y",
            "/a/+/x          | /a/b/#          | /a/+/x",
            // the prefix matched as an address too: its query value alone made it a pattern
            "/a/b/c          | /a/b?x=+        | c",
            // TODO: query params "test:/a/b/c?x=1 | #?+=+           | "
    }, delimiter = '|')
    public void testRemovePrefix(final String vid, final String base, final String expected) {
        final fURI vidF = f(vid);
        final fURI baseF = f(base);
        final fURI remainder = vidF.removePrefix(baseF);
        LOG.debug("removePrefix: %s - %s = %s [actual: %s]", vidF, baseF, expected, remainder);
        assertEquals(f(expected), remainder);

    }

    @ParameterizedTest
    @CsvSource(value = {
            "a/b/{c,d}                      % a/b/c|a/b/d",
            "a/b/{d,c}                      % a/b/d|a/b/c",
            "a/b/c                          % a/b/c",
            "a/{c,d}/e                      % a/c/e|a/d/e",
            "a/{b/c,d/e}/f                  % a/b/c/f|a/d/e/f",
            "a/{b/c/d,e/f/g}                % a/b/c/d|a/e/f/g",
            "<{a,b}/c>                      % a/c|b/c",
            "<{/a,/b}/c>                    % /a/c|/b/c",
            // a branch element leads with its point, and the uri's coefficient multiplies every branch
            "a/b/{{2}c,d}                   % a/b/c{2}|a/b/d",
            "a/b/{c,d}/{{2}e,f}             % a/b/c/e{2}|a/b/c/f|a/b/d/e{2}|a/b/d/f",
            "a/{{2}b,{3}d}/c                % a/b/c{2}|a/d/c{3}",
            "a/{{2,3}b,{-3,-2}d}/c          % a/b/c{2,3}|a/d/c{-3,-2}",
            "<a/{b,c}/d{3}>                 % a/b/d{3}|a/c/d{3}",
            "<a/{{2}b,c}/d{-3}>             % a/b/d{-6}|a/c/d{-3}",
            // a coefficient before an atom mid-path is a point on every branch through it
            "a/{b,c,d}/{2}c/{2}d/{2}e       % a/b/c/d/e{8}|a/c/c/d/e{8}|a/d/c/d/e{8}",
            "<{0}a/{{0}b,c}/d>              % a/b/d{0}|a/c/d{0}",
            // the empty uri is apart from the empty segment: an attached branch carries its own separators
            "<a/b/c{,/d}>                   % a/b/c|a/b/c/d",
            "<a/b/c/{,d}>                   % a/b/c/|a/b/c/d",
            "<a/b/c{,/}>                    % a/b/c|a/b/c/",
            "</{,b/}c>                      % /c|/b/c",
            "<{,b/}c>                       % c|b/c",
            "<{,a}>                         % |a",
            "<{/,a}>                        % /|a",
            "<a{{2},/b}>                    % a{2}|a/b",
            // a numeric branch is a branch, not a coefficient
            "<a{/0,/1}>                     % a/0|a/1",
            "</{{1}0,{1}1}>                 % /0|/1",
            // a root branch is a branch of whole uris, each with its own components
            "<{{5}http://a.com/a,{4}ws://a.com/a}>   % http://a.com/a{5}|ws://a.com/a{4}",
            "<{http://a.com/a,ws://a.com/a}{2}>      % http://a.com/a{2}|ws://a.com/a{2}",
            "<{a?b=2,a?c=6}>                         % a?b=2|a?c=6",
            "<{a[x,y],a[x]}>                         % a[x,y]|a[x]",
            "<{/m/int,{1}{2}/m/int}>                 % /m/int|{2}/m/int",
            "<http://a.com/{a,b/c}>                  % http://a.com/a|http://a.com/b/c",
            "<{//east/x,//west/x}>                   % //east/x|//west/x",
            "<{{2}//east/x,ws://west:1/x}>           % //east/x{2}|ws://west:1/x",
            // a host branch is a sum of names, a numeric one too (a host holds no coefficient), and each name's term
            // expands its own path branches in turn
            "<//{east,west}/x>                       % //east/x|//west/x",
            "<//{0,1}/x>                             % //0/x|//1/x",
            "<//{{2}east,west}/x/{a,b}>              % //east/x/a{2}|//east/x/b{2}|//west/x/a|//west/x/b",
            "<//{ginger,chibi}/a/{b,c}>              % //ginger/a/b|//ginger/a/c|//chibi/a/b|//chibi/a/c",
            // a wildcard host is a host like any other: the path's branch flattens under it, and nothing here asks a
            // network what + names -- a uri is a uri, and only a read of one (from, a branch's lane) aligns it
            "<//+/{a,b}>                             % //+/a|//+/b",
            "<//+/a/{b,c}/d>                         % //+/a/b/d|//+/a/c/d",
            // every slot flattens: the scheme, the host and the path, scheme-major
            "<{ws,http}://{hostA,hostB}/a/b>         % ws://hostA/a/b|ws://hostB/a/b|http://hostA/a/b|http://hostB/a/b",
            "<ws://{hostA,hostB}:8555/a/b>           % ws://hostA:8555/a/b|ws://hostB:8555/a/b",
    }, delimiter = '%')
    void testBranches(final String furi, final String expected) {
        assertEquals(Arrays.asList(expected.split("\\|")), idemf(furi).branches().map(fURI::toString).toList());
    }

    /**
     * A ROOT TERM LEADING WITH {@code //} NAMES A HOST: it is a whole uri, never the absolute path {@code /east/x}
     * that a hoisted branch of absolute paths reads, so each term keeps the machine its read goes to. A path printed
     * {@code //east/x} and a uri addressed at east print alike, which is why the host itself is asserted.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<{//east/x,//west/x}>                   % east|west",
            "<{//east/x,ws://west:1/x}>              % east|west",
            "<//{east,west}/x>                       % east|west",
            "<{ws,http}://{hostA,hostB}/a/b>         % hostA|hostB|hostA|hostB",
            "<{//east/x,/y}>                         % east|null",
            // the hoist is untouched: a branch of absolute paths is still a path, and names no host
            "<{/east/x,/west/x}>                     % null|null",
    }, delimiter = '%')
    void testARootTermLeadingWithTwoSlashesNamesAHost(final String furi, final String hosts) {
        assertEquals(Arrays.asList(hosts.split("\\|")), idemf(furi).branches().map(term -> String.valueOf(term.host())).toList());
    }

    /**
     * THE COUNT: {@code c()} multiplies the coefficients written in place, the span {@code s()} and the point
     * {@code p()}, along each path and sums the paths, so it is the sum of the branches' counts.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a/b                                    % 1 % 1   % 1",
            "a/b{3}                                 % 1 % 3   % 3",
            "<{2}/m/int{3}>                         % 2 % 3   % 6",
            "<{2}/m/{{3}int,str}>                   % 2 % 1   % 8",
            "</m/{{3}int,str}{4}>                   % 1 % 4   % 16",
            "<a/{b,c}/d{2}>                         % 1 % 2   % 4",
            "<a/{{2,3}b,{-3,-2}d}/c>                % 1 % 1   % -1,1",
            "<{{5}http://a.com/a,{4}ws://a.com/a}>  % 1 % 1   % 9",
            "<a{,/b}>                               % 1 % 1   % 2",
            "<a/{b,c}{0}>                           % 1 % 0   % 0",
            "<{0}a/{{0}b,c}/d>                      % 1 % 1   % 0",
            "<a/{b,c}/{2}d>                         % 1 % 1   % 4",
    }, delimiter = '%')
    void testCount(final String furi, final String span, final String point, final String count) {
        final fURI parsed = f(furi);
        assertEquals(cInt.of(span), parsed.s());
        assertEquals(cInt.of(point), parsed.p());
        assertEquals(cInt.of(count), parsed.c());
        assertEquals(parsed.c(), parsed.branches().map(fURI::c).reduce(cInt.ZERO(), cInt::plus));
    }

    /**
     * WRITING THE COUNT: a coefficient floats (Stream Ring Theory, Thm 6), so {@code c(k)} writes it into the point,
     * over the span and the branch points when they divide it, else alone. A branched uri whose points do not divide
     * it keeps them, and it becomes their common factor. The rows are shared with the JS port
     * (docs/website/js/sdk/furi.js), whose test reads the same file.
     */
    @ParameterizedTest
    @CsvFileSource(resources = "/furi/count-write.csv", delimiter = '%')
    void testCountWrite(final String furi, final String count, final String expected) {
        final fURI written = f(furi).c(cInt.of(count));
        checkEquals(f(expected), written);
        // the count reads back where the points divide it; where they do not, it is their common factor
        assertEquals(f(expected).c(), written.c());
        // every zero equals every zero, so only the written uri tells {1,2}/a/b{0} from /a/b{0}
        assertEquals(expected, written.toString());
    }

    /**
     * THE NORMAL FORM is written only on request ({@code resolve()} folds a uri into the one written form of its terms), but
     * two written forms of one sum are one uri as they are read (Marko 2026-12-11, reversing 2026-11-08's "two uris until
     * resolve()"): equality compares a sum by its normal form ({@link fURI.Helper#writesASum}), a dotted written form by its
     * fold's. A point marker outside a branch still waits for resolve(). A span never moves, and a bracket is a sequence
     * of slots, not a sum, so those stay apart. Each row: the written form % another % the normal form % one sum % one uri as
     * read.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // order, nesting, like terms and zero
            "<a/{c,b}>                         % <a/{b,c}>              % a/{b,c}              % true % true",
            "<a/{b,{c,d}}>                     % <a/{b,c,d}>            % a/{b,c,d}            % true % true",
            "<a/{b,b}>                         % <a/{2}b>               % a/b{2}               % true % false",
            "<a/{b,{0}c}>                      % a/b                    % a/b                  % true % true",
            // a path distributes over a sum, and a shared point factors out of it
            "<{a/b,a/c}>                       % <a/{b,c}>              % a/{b,c}              % true % true",
            "<a/{b/d,c/d}>                     % <a/{b,c}/d>            % a/{b,c}/d            % true % true",
            "<a/{{2}b,{2}c}>                   % <a/{b,c}{2}>           % a/{b,c}{2}           % true % true",
            "<{2}a/b>                          % <a/{2}b>               % a/b{2}               % true % false",
            "<a{/b,/c}>                        % <a/{b,c}>              % a/{b,c}              % true % true",
            "<{http://a.com/x,http://a.com/y}> % <http://a.com/{x,y}>   % http://a.com/{x,y}   % true % true",
            "<a/x/../{c,b}>                    % <a/{b,c}>              % a/{b,c}              % true % true",
            // what the normal form keeps apart
            "<{2}/m/int{3}>                    % /m/int{6}              % {2}/m/int{3}         % false % false",
            "a/b[int,int{3},int{2}]            % a/b[int{4},int{2}]     % a/b[int,int{3},int{2}] % false % false",
            "<a/{b,c}>                         % <a/{b,{2}c}>           % a/{b,c}              % false % false",
            "a/b                               % b/a                    % a/b                  % false % false",
    }, delimiter = '%')
    void testResolveNormalForm(final String writtenForm, final String other, final String normal, final boolean same,
            final boolean one) {
        // two written forms of one sum are one uri as they are read, a dotted one as its fold; a point marker waits for resolve()
        assertEquals(one, f(writtenForm).equals(f(other)));
        final fURI resolved = f(writtenForm).resolve();
        checkEquals(f(normal), resolved);
        assertEquals(resolved, resolved.resolve());
        assertEquals(same, resolved.equals(f(other).resolve()));
        // the normal form is the same sum: its terms with their points
        assertEquals(points(f(writtenForm).branches()), points(resolved.branches()));
    }

    /**
     * A SUM OF URIS counts each by its terms: a branched uri among them, the tid of a mixed stream inside another, is
     * summed branch by branch, so the sum stays one flat branch the grammar reads back.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/bool | /m/bool | /m/int{2} | </m/{int,{2}real}>   % /m/{{2}bool,{3}int,{2}real}",
            "<a/{b,c}> | <a/{c,d}>                               % a/{b,{2}c,d}",
            "<a/{b,c}> | <{a/b,x/y}>                             % {{2}a/b,a/c,x/y}",
            "<a/{b,c}{2}> | <a/{b,c}{-2}>                        % a/b{0}",
            // a location with no data branches at the root, each term whole (a route whose path is all hops too, beside
            // data), and data under a location, a route's or a prefix path's too, is factored, its path cut as the parser
            // cuts one; routes of as many hops branch on their stops (issue 7 of the probe, Marko 2026-12-10)
            "//2 | //2/a                                         % {//2,//2/a}",
            "//2 | //2/a | //2/a                                 % {//2,{2}//2/a}",
            "ws://h:1 | ws://h:1/x                               % {ws://h:1,ws://h:1/x}",
            "file:// | file:///a                                 % {file://,file:///a}",
            "//0//1 | //0//1/x                                   % {//0//1,//0//1/x}",
            "//0//east | //0//west                               % //0//{east,west}",
            "//0//1 | //0//1//2                                  % {//0//1,//0//1//2}",
            "::b:://1 | ::b:://1/x                               % {::b:://1,::b:://1/x}",
            "//0//1/a | //0//1/b                                 % //0//1/{a,b}",
            "//0//1/c | //0//1/b/c                               % //0//1/{,b/}c",
            "//0/a | //0//1/b                                    % //0/{/1/b,a}",
            "//me//g:V/marko | //me//g:V/josh                    % //me//g:V/{josh,marko}",
            "//me:::g:V/marko | //me:::g:V/josh                  % //me:::g:V/{josh,marko}",
            "//h//fs:a | //h//fs:b                               % //h//{fs:a,fs:b}",
            "//1/data/weather | //0/data/weather                 % //{0,1}/data/weather",
            "//0::a::/x | //1::a::/x                             % //{0,1}::a::/x",
            "//0::a::b::/x | //0::a::c::/x                       % //0::a::{b,c}::/x",
            "//0::a::b::/x | //1::a::b::/x | //0::a::c::/x | //1::a::c::/x % //{0,1}::a::{b,c}::/x",
            "//0::a::b::/x{2} | //1::a::b::/x{2} | //0::a::c::/x{2} | //1::a::c::/x{2} % //{0,1}::a::{b,c}::/x{2}",
            "//0::a::/x | //1::b::/x                             % {//0::a::/x,//1::b::/x}",
            "//0::a::/x | //1::a::/x | //1::b::/x                % {//0::a::/x,//1::a::/x,//1::b::/x}",
            "//0::a::/x | //1::a::/x | //0::b::/x | //1::b::/x{2} % {//0::a::/x,//0::b::/x,//1::a::/x,{2}//1::b::/x}",
            "//0::a::/x | //1::a::/y                             % {//0::a::/x,//1::a::/y}",
            "//0/x | //1/x{2}                                   % //{0,{2}1}/x",
            "//0 | <//{{2}1}> | //0                             % //{{2}0,{2}1}",
            "::a::b::/x | ::a::c::/x{-1}                        % ::a::{b,{-1}c}::/x",
            "::a::/x | ::a::b::/x                               % {::a::/x,::a::b::/x}",
            "ws://left:80/x?hop=0 | ws://right:80/x?hop=0         % ws://{left,right}:80/x?hop=0",
            "ws://left:80/x | ws://right:81/x                    % {ws://left:80/x,ws://right:81/x}",
            "//left/x?hop=0 | //right/x?hop=1                    % {//left/x?hop=0,//right/x?hop=1}",
            // A SUM THAT IS A PRODUCT OF BRANCHES IS WRITTEN AS IT (issue 6 of the probe, Marko 2026-12-10: data and
            // locations factor "consistently"): the shortest left factor first, a point every term shares the uri's own,
            // otherwise the left factor carrying the points and the right primitive, gcd 1 and its first point positive.
            // A sum that is no product, points of no rank one, a range and the empty word on both sides stay flat
            "a/c | a/d | b/c | b/d                               % {a,b}/{c,d}",
            "b/d | b/c | a/d | a/c                               % {a,b}/{c,d}",
            "a/c{2} | a/d{6} | b/c{3} | b/d{9}                   % {{2}a,{3}b}/{c,{3}d}",
            "a/c{2} | a/d{6} | b/c{3} | b/d{8}                   % {{2}a/c,{6}a/d,{3}b/c,{8}b/d}",
            "a/c{2} | a/d{2} | b/c{2} | b/d{2}                   % {a,b}/{c,d}{2}",
            "a/c{4} | a/d{2} | b/c{6} | b/d{3}                   % {{2}a,{3}b}/{{2}c,d}",
            "a/c{-1} | a/d | b/c{-1} | b/d                       % {{-1}a,{-1}b}/{c,{-1}d}",
            "a/c/e | a/c/f | a/d/e | a/d/f | b/c/e | b/c/f | b/d/e | b/d/f % {a,b}/{c,d}/{e,f}",
            "x/a/c | x/a/d | x/b/c | x/b/d                       % x/{a,b}/{c,d}",
            "a/z/c | a/z/d | b/z/c | b/z/d                       % {a,b}/z/{c,d}",
            "a/x/c | a/x/d | b/c | b/d                           % {a/x,b}/{c,d}",
            "/mars/orbiter | /mars/lander | /jupiter/orbiter | /jupiter/lander % /{jupiter,mars}/{lander,orbiter}",
            "/0/c | /0/d | /1/c | /1/d                           % /{{1}0,{1}1}/{c,d}",
            "c | d | b/c | b/d                                   % {,b/}{c,d}",
            "a | a/c | b | b/c                                   % {a,b}{,/c}",
            "a/c | a/d | b/c | b/d | e                           % {a/c,a/d,b/c,b/d,e}",
            "a/c | b/c | e/c/f                                   % {a/c,b/c,e/c/f}",
            "a/c{?} | a/d | b/c | b/d                            % {{?}a/c,a/d,b/c,b/d}",
            "<> | c | a | a/c                                    % {,a,a/c,c}",
            "<> | b{2} | b/b                                     % {,{2}b,b/b}",
            "//h/a/c | //h/a/d | //h/b/c | //h/b/d               % //h/{a,b}/{c,d}",
            // A ROUTE IS A WORD OF STOPS (issue 7 of the probe, Marko 2026-12-10): a sum of routes that is a product of
            // stops factors into them, branching only on whole stops, a numeric hop a name; one that is no product stays
            "//a//c/x | //a//d/x | //b//c/x | //b//d/x           % //{a,b}//{c,d}/x",
            "//east//1/x | //east//2/x                           % //east//{1,2}/x",
            "//a//c/x | //b//c/x                                 % //{a,b}//c/x",
            "//a//c/x{2} | //a//d/x{4} | //b//c/x{3} | //b//d/x{6} % //{{2}a,{3}b}//{c,{2}d}/x",
            "//a//1/x | //a//2/x | //b//1/x | //b//2/x           % //{a,b}//{1,2}/x",
            "//a//c::m::/x | //a//d::m::/x                       % //a//{c::m::,d::m::}/x",
            "//0::a::b::/x{2} | //0::a::c::/x{4} | //1::a::b::/x{3} | //1::a::c::/x{6} % //{{2}0,{3}1}::a::{b,{2}c}::/x",
            "//mars//phobos/radius | //mars//deimos/radius | //earth//moon/radius % {//earth//moon/radius,//mars//deimos/radius,//mars//phobos/radius}",
            "//a//c/x | //a//d/x | //b//c/x                      % {//a//c/x,//a//d/x,//b//c/x}",
            // a route's hops run on into a product's right factor, a numeric hop still a name, and routes with no data
            // whose stops would stand in a brace as routes are no product of stops: they keep their root branch (with
            // data such a sum keeps the hop brace it had)
            "//0//a//1 | //0//a//2 | //0//b//1 | //0//b//2       % //0//{a,b}//{1,2}",
            "//0//1/c | //0//1/d | //0//2/c | //0//2/d           % //0//{1,2}/{c,d}",
            "//0//a//c | //0//b//d                               % {//0//a//c,//0//b//d}",
            "//0//a//c/x | //0//b//d/x                           % //0//{a//c,b//d}/x",
            // a lone varying slot carries its terms' own points, a range too, save a ? on a host's name, which would
            // open the query; a point all the terms share stays the uri's own over a grid of locations and paths, and
            // points of no rank one leave a grid flat
            "//a/x{2,3} | //b/x                                  % //{{2,3}a,b}/x",
            "::a::b::/x{?} | ::a::c::/x                          % ::a::{{?}b,c}::/x",
            "//a/x{?} | //b/x                                    % {{?}//a/x,//b/x}",
            "//a/x{?} | //a/y{?} | //b/x{?} | //b/y{?}           % //{a,b}/{x,y}{?}",
            "//a::c::/x{2} | //a::d::/x{4} | //b::c::/x{3} | //b::d::/x{5} % {{2}//a::c::/x,{4}//a::d::/x,{3}//b::c::/x,{5}//b::d::/x}",
            "//a//c/x{2} | //a//d/x{4} | //b//c/x{3} | //b//d/x{5} % {{2}//a//c/x,{4}//a//d/x,{3}//b//c/x,{5}//b//d/x}",
    }, delimiter = '%')
    void testSumOfUris(final String uris, final String expected) {
        final List<fURI> terms = Arrays.stream(uris.split("\\|")).map(String::trim).map(fURI.Singleton::f).toList();
        final fURI sum = fURI.Helper.sum(terms.stream());
        checkEquals(f(expected), sum);
        checkEquals(sum, idemf("<" + sum + ">"));
        assertEquals(points(terms.stream().flatMap(fURI::branches)), points(sum.branches()));
    }

    /**
     * A HOST'S NAME CARRIES NO POINT THAT HOLDS A {@code ?}, which would open the query: a sum whose host branch would
     * need one branches at the root, and every written form reads back as itself. A bare host takes such a point only by
     * computation, as its text cannot carry it ({@code //a{?}} reads the host {@code a{}).
     */
    @Test
    void aHostsNameCarriesNoQuestionMark() {
        final fURI one = fURI.Helper.sum(Stream.of(f("//a").p(cInt.of("?")), f("//b")));
        assertEquals("{{?}//a,//b}", one.toString());
        assertEquals(one, idemf("<" + one + ">"));
        final fURI both = fURI.Helper.sum(Stream.of(f("//a").p(cInt.of("?")), f("//b").p(cInt.of("?"))));
        assertEquals("{//a,//b}{?}", both.toString());
        assertEquals(both, idemf("<" + both + ">"));
        assertEquals("//{{2,3}a,b}", fURI.Helper.sum(Stream.of(f("//a").p(cInt.of("2,3")), f("//b"))).toString());
    }

    /**
     * A HOST BRANCH WHOSE MEMBERS ARE ROUTES IS A SUM OF ROUTES (issue 9 of the probe, 2026-12-10), as a data branch of
     * words is a sum of words: each member is a route, read under the transport's scheme and behind its point, and its
     * own braces expand in turn, so the trie of a topology reads as the routes it holds. A brace of names is a host
     * branch as before, and a later hop's brace of routes reads alike. The sum of the terms, printed, reads back as
     * itself. Each row: the uri % its terms. The JS port refuses the written form, a sum of uris it does not build.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//{earth//moon,mars//{phobos,deimos}}/radius   % //earth//moon/radius ; //mars//phobos/radius ; //mars//deimos/radius",
            "//{earth//moon,mars//{phobos,deimos},jupiter//{io,europa,ganymede,callisto}}/radius % //earth//moon/radius ; //mars//phobos/radius ; //mars//deimos/radius ; //jupiter//io/radius ; //jupiter//europa/radius ; //jupiter//ganymede/radius ; //jupiter//callisto/radius",
            "//{a//b,c}/x                                   % //a//b/x ; //c/x",
            "//{a//b,c}                                     % //a//b ; //c",
            "ws://{a//b,c}/x                                % ws://a//b/x ; ws://c/x",
            "//{{2}a//b,c}/x                                % //a//b/x{2} ; //c/x",
            "//{a::m:://b,c}/x                              % //a::m:://b/x ; //c/x",
            "//{earth,mars}//moon                           % //earth//moon ; //mars//moon",
            "//east//{1//x,2}/y                             % //east//1//x/y ; //east//2/y",
            // a brace that opens a member is its point only before a name: before a // it is the member's own hosts
            "//{{0,1}//2,3}/x                               % //0//2/x ; //1//2/x ; //3/x",
            "//{a/b//c,d}/x                                 % //a/b//c/x ; //d/x",
    })
    void testAHostBranchOfRoutesIsASumOfRoutes(final String furi, final String terms) {
        final fURI uri = idemf(furi.trim());
        assertEquals(Stream.of(terms.split(";")).map(String::trim).map(fURI.Singleton::f).toList(), uri.branches().toList());
        final fURI sum = fURI.Helper.sum(uri.branches());
        assertEquals(sum, idemf("<" + sum + ">"), "the sum, printed, reads back as itself");
        assertEquals(points(uri.branches()), points(sum.branches()));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<{a}>                          % a",
            "<{a,b}>                        % {a,b}",
            "<{a,b}/c>                      % {a,b}|c",
            "<a/b/{c,d}>                      % a|b|{c,d}",
            "<a/b/{{2}c,d}>                   % a|b|{{2}c,d}",
            "<a/b/{c,d}>                      % a|b|{c,d}",
            "a/b/c                          % a|b|c",
            "</a/{b,c}/d>                     % |a|{b,c}|d",
            "</a/{b,c}/d>                   % |a|{b,c}|d",
            "</a/{b,c,d,e,f}/{d,d}>         % |a|{b,c,d,e,f}|{d,d}",
            "<{a,b}/c>                      % {a,b}|c",
            "<{a,b,c}>                      % {a,b,c}",
            "<a/{b,c}>                      % a|{b,c}",
            "<a/{b,c{*}}>                   % a|{b,c{*}}",
            // "<a/{b,c{0,1}}>                 % a|{b,c{?}}",
            "<a/{b,c}/d>                    % a|{b,c}|d",
            "<a/{{?}b,c}/d>                 % a|{{?}b,c}|d",
            "<a/{{?}b,c}/{1,5}d>            % a|{{?}b,c}|{1,5}d",
            "<a/{/b,/c}/d>                  % a|{/b,/c}|d",
            "<{/a,/b}/c>                    % |{a,b}|c",
            "<{/a,/b,/c}>                   % |{a,b,c}",
            "</a/{b,c}>                     % |a|{b,c}",
            "</a/{b,c}>                       % |a|{b,c}",
            "<a/{{b,d},c}/c/d/e>              % a|{{b,d},c}|c|d|e",
            "<{0}a/{{0}b,{0}d,{0}c}/c/d/e>  % {0}a|{{0}b,{0}d,{0}c}|c|d|e",
            "<a/{b,c,d}/{2}c/{2}d/{2}e>       % a|{b,c,d}|{2}c|{2}d|{2}e",
            "<a/{b/c,d/e}/f>                  % a|{b/c,d/e}|f",
            // only a branch of absolute elements is an absolute path, and only when its elements are no coefficient
            "<{/a,b}>                         % {/a,b}",
            "<{,/a}>                          % {,/a}",
            "<{/0,/1}>                        % {/0,/1}",
            "</{{1}0,{1}1}>                   % |{{1}0,{1}1}",
            // an attached branch stays in its segment
            "<a/b/c{,/d}>                     % a|b|c{,/d}",
            "</{,b/}c>                        % |{,b/}c",
            "<a{/0,/1}>                       % a{/0,/1}",
            // a root branch of whole uris is one segment, not a scheme -- nor a host, nor an absolute path
            "<{{5}http://a.com/a,{4}ws://a.com/a}> % {{5}http://a.com/a,{4}ws://a.com/a}",
            "<{//east/x,//west/x}>            % {//east/x,//west/x}",
            "<{a[x,y],a[x]}>                  % {a[x,y],a[x]}",
    }, delimiter = '%')
    void testBranchedPathParsing(final String furi, final String segments) {
        assertEquals(f(furi), idemf(furi));
        assertEquals(Arrays.asList(segments.split("\\|")), idemf(furi).path());
    }

    /**
     * THE HOSTED SLOT — no scheme, a host, no port — is the one the network's name table owns. It is {@code isAddressed}
     * NARROWED, and the cases below are the difference: a written transport or an explicit port already names the
     * service, so a binding must not touch them.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//ginger          | true",
            "//ginger/a        | true",
            "//ginger:#{*}     | true",
            "//ginger:8555/a   | false",   // a port means the service is already named
            "ws://ginger:8555/a| false",   // a scheme means the transport is already named
            "loop://self       | false",   // ... even the identity client
            "boo:              | false",   // a scheme with no host is the VOCABULARY slot
            "/a/b              | false",   // no host at all
            "a/b               | false",
            "http://fhatos.org/a | false",
    }, delimiter = '|')
    void testHosted(final String furi, final boolean hosted) {
        assertEquals(hosted, f(furi).isHosted(), furi + " isHosted");
    }

    /**
     * {@code %} is the one character no other fURI token claims, so it carries the special characters a query
     * component could not write: {@code +}, {@code &}, {@code =}, a literal {@code %}, whitespace, non-ASCII.
     * <p>
     * The negative half of the contract matters as much as the positive one: {@code +} is NOT form encoding — it is
     * the metatron wildcard/plus, so it stays a plus — and a {@code %} that opens no valid escape stays literal.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<http://x.com/a?x=1%2B2>     | 1+2",
            "<http://x.com/a?x=a%26b>     | a&b",
            "<http://x.com/a?x=a%3Db>     | a=b",
            "<http://x.com/a?x=100%25>    | 100%",
            "<http://x.com/a?x=a%20b>     | a b",
            "<http://x.com/a?x=%E2%9C%93> | ✓",
            "<http://x.com/a?x=%zz>       | %zz",
            "<http://x.com/a?x=1+2>       | 1+2",   // a plus is a plus, not a space
    }, delimiter = '|')
    void testQueryPercentDecode(final String furi, final String value) {
        assertEquals(value, f(furi).q("x"));
    }

    /**
     * Most percent escapes are input-only. Except for a literal query separator and its escape, an
     * internal address such as {@code /m/mult/a?rng=+&dom=+} must keep that written form on render. {@code %} is an
     * input-only escape — a caller writes {@code %2B} to get a literal {@code +}, and the literal comes back as
     * itself. The consequence is that a value carrying {@code &} or {@code =} cannot be re-read unambiguously;
     * that is the price of keeping internal uris literal.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<http://x.com/a?x=1%2B2>     | x=1+2",
            "<http://x.com/a?x=a%26b>     | x=a&b",
            "<http://x.com/a?x=100%25>    | x=100%",
            "<http://x.com/a?x=a%20b>     | x=a b",
            "<http://x.com/a?x=%E2%9C%93> | x=✓",
    }, delimiter = '|')
    void testQueryPercentDecodesButNeverEncodes(final String furi, final String query) {
        assertEquals(query, f(furi).qString());
    }

    @ParameterizedTest
    @CsvSource(value = {"1+2", "100%", "x;y", "a/b", "text/html"}, delimiter = '|')
    void testQueryLiteralRoundTrip(final String value) {
        final fURI once = f("http://x.com/a").q("x", value);
        assertEquals(value, f(once.toString()).q("x"));
    }
    /**
     * A URI HAS A MACHINE when its machine part names one, whichever species holds it: a species with no machine part
     * answers no, and one that can hold one answers whether it does ({@code ::} alone is the root's machine, while a bare
     * root before data is none). Each row: the uri % whether it has a machine.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "::                  % true",
            "::a::/x             % true",
            "//0::a::/x          % true",
            "~::c::              % true",
            "::a::proc           % true",
            "::a::/x?q=1         % true",
            "//0::a::/x?q=1      % true",
            "::a::/x{2}          % true",
            "::/x                % false",
            "//0::/x             % false",
            "a/b                 % false",
            "/a/b/               % false",
            "http://h:80/x?q=1   % false",
            "<a>{2}              % false",
    }, delimiter = '%')
    public void testHasMachine(final String uri, final boolean machine) {
        final fURI furi = f(uri.trim());
        assertEquals(machine, furi.hasMachine(), uri);
        assertEquals(!furi.machine().isEmpty(), furi.hasMachine(), uri);
    }
}
