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

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.algebra.rewrite.plan.Placement;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.form.*;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.ARGS;
import static studio.phaseshift.metatron.Tokens.COEFFICIENT;
import static studio.phaseshift.metatron.Tokens.CONSTQ;
import static studio.phaseshift.metatron.Tokens.DOM;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.Tokens.PATH;
import static studio.phaseshift.metatron.Tokens.POLY;
import static studio.phaseshift.metatron.Tokens.PORT;
import static studio.phaseshift.metatron.Tokens.PROTO;
import static studio.phaseshift.metatron.Tokens.QUERY;
import static studio.phaseshift.metatron.Tokens.RNG;
import static studio.phaseshift.metatron.Tokens.SCHEME;
import static studio.phaseshift.metatron.Tokens.SPAN;
import static studio.phaseshift.metatron.Tokens.T;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface fURI extends Cloneable, Comparable<fURI>, Predicate<fURI> {

    /**
     * URI components that can contain template expressions.
     * Used to identify which part of the URI a template belongs to for proper coercion during expansion.
     */
    enum Component {
        SCHEME, // URI scheme (e.g., http, https, file)
        SUB, // Host subdomain
        HOST, // Host name or IP address
        PORT, // Port number (must coerce to integer)
        AUTHORITY, // Combined user-info, host, and port
        PATH, // Path segments (can have multiple templates)
        QUERY, // Query parameters (coerce to k=v pairs)
        COEFFICIENT, // fURI coefficient {min,max}
        POLY; // Polynomial type annotation [type=>type]
    }

    default boolean classAgnosticEquals(final Object other) {
        if (other instanceof fURI) return this.equals(other);
        if (other instanceof Uri) return this.equals(((Uri) other).uriValue());
        if (other instanceof String) return this.toString().equals(other);
        throw MTronException.of("unable to compare %s to %s", this, other);
    }

    static boolean isPattern(final String piece) {
        return piece.equals("#") || piece.equals("+");
    }

    static boolean isOnePattern(final String piece) {
        return piece.equals("+");
    }

    static boolean isAllPattern(final String piece) {
        return piece.equals("#");
    }

    static boolean manyMatches(final List<fURI> firstList, final List<fURI> secondList) {
        if (firstList.size() != secondList.size()) return false;
        for (int i = 0; i < firstList.size(); i++) {
            if (!firstList.get(i).basePath().test(secondList.get(i).basePath())) return false;
        }
        return true;
    }

    ////////////////////////////////////////
    // URI TEMPLATE SUPPORT (${expr} syntax)
    ////////////////////////////////////////

    /**
     * Check if this URI contains template expressions (e.g., ${var}, ${+10}, ${[a=>b]})
     * Uses ${...} syntax to signal arbitrary Metatron code evaluation.
     * Distinguished from fURI coefficients: {?}, {*}, {+}, {0}, {1,3}, etc.
     *
     * @return true if this fURI contains at least one ${...} template expression
     */
    default boolean hasTemplates() {
        return null != templates() && !templates().isEmpty();
    }

    /**
     * Extract all template expressions from this URI with their component locations.
     * Each template is a pair of (Component, expression_string) where the expression
     * is the raw Metatron code inside ${...} (without the delimiters).
     * <p>
     * Templates are parsed at the fURI level (structural) but evaluated at the Uri level (monadic).
     * The Component enum indicates which part of the URI the template belongs to, enabling
     * context-aware coercion during expansion (e.g., PORT→int, QUERY→k=v pairs).
     *
     * @return List of template pairs, empty if no templates present
     */
    default List<Tuple.Pair<Component, String>> templates() {
        return List.of();
    }

    default fURI segments(final List<String> segments) {
        final List<String> newPath = new ArrayList<>(segments);
        if (!this.path().isEmpty()) {
            if (this.path().getFirst().isEmpty()) {
                if (!newPath.getFirst().isEmpty()) newPath.addFirst("");
            } else if (newPath.getFirst().isEmpty()) newPath.removeFirst();
            if (this.path().getLast().isEmpty()) {
                if (!newPath.getLast().isEmpty()) newPath.addLast("");
            } else if (newPath.getLast().isEmpty()) newPath.removeLast();
        }
        return this.path(newPath);
    }

    default fURI toPath() {
        fURI temp = f("");
        temp = temp.extend(this.hasScheme() ? this.scheme().replace("[", "/").replace("]", "/") : null).asNode();
        temp = temp.extend(this.hasHost() ? this.host().replace(".", "/").replace(":", "/") : null);
        if (-1 != this.port()) temp = temp.extend(this.port());
        temp = temp.extend(this.pathString().replace(".", "/").replace(":", "/").replace("[", "/").replace("]", "/")
                                   .replace("//", "/"));
        return temp;
    }

    /**
     * WHETHER THE HOST NAMES THIS MACHINE'S LOOPBACK — one socket under several written forms ({@code 0.0.0.0},
     * {@code 127.0.0.1}, {@code localhost}, {@code ::1}, …), so two written forms of the same service must agree.
     */
    default boolean isLoopbackHost() {
        return Singleton.isLoopbackHost(this.host());
    }

    /**
     * THE KEY A DIAL IS HELD UNDER: the address as a LEGAL local path, one per API — {@link #toPath()}, with a
     * loopback host written {@code localhost} FIRST so {@code 127.0.0.1} and {@code [::1]} encode to the connection
     * {@code localhost} already holds. {@code ws://peer.local:8555/mtron?clientq=me} encodes to
     * {@code ws/peer/local/8555/mtron}.
     * <p>
     * LEGAL MEANS NO DOTS AND NO COLONS IN A SEGMENT: {@link #toPath()} splits the host into its labels in order
     * ({@code 10.0.0.7} is {@code 10/0/0/7}) — never kept whole, and never merged, since a dropped boundary lets two
     * machines share a key and the reconnect of one would hang up the other. A q is dropped: the identity a connect spends
     * and the serializers that ride the session name no connection (a {@code ?clientq} once leaked into the key this
     * way — measured).
     */
    default fURI pathEncoding() {
        return (this.isLoopbackHost() ? this.host("localhost") : this).toPath();
    }

    default fURI removeSubpath(final fURI subpath) {
        String newPath = this.toString();
        return Singleton.of(newPath.replace(subpath.asBranch().toString(), Tokens.EMPTY));
    }

    default Uri toUri(final boolean schemeType) {
        final String scheme = this.scheme();
        return schemeType && null != scheme ? uri(this.scheme(null), Singleton.of(scheme)) : uri(this);
    }

    default fURI noQ() {
        return this.q(Map.of());
    }

    default boolean hasAuthority() {
        return null != this.host() && -1 != this.port();
    }

    /**
     * A local furi carries no authority — neither a scheme nor a host — so its address is elided to the machine it is
     * evaluated in ({@code /a/b}, {@code a/b}, {@code ~/x}). This is the predicate a distribution scan reads to reject
     * an <em>implicit</em> local reference: one whose denotation silently changes when the code ships to another
     * machine. The authority-qualified written forms of the same place ({@code loop:/…}, {@code ws://host:port/…}) are not
     * local.
     *
     * @return whether the furi has neither a scheme nor a host
     */
    default boolean isLocal() {
        return !this.hasScheme() && !this.hasHost();
    }

    /**
     * An addressed furi names a machine by its host (scheme and port optional) — the authority-qualified form a
     * shipped tail may use, since the host's denotation is independent of where the code runs.
     *
     * @return whether the furi carries a host
     */
    default boolean isAddressed() {
        return this.hasHost();
    }

    /**
     * A HOSTED furi names a service rather than being one: <b>no scheme, a host, no port</b> — the path is free, since
     * the name is the host and everything after it is the address the far side serves ({@code //ginger/mtron}).
     * <p>
     * It is {@link #isAddressed()} NARROWED, and the difference is the whole point: {@code ws://host:8555/a} is
     * addressed (it says which transport and which port, so it IS the service), while {@code //ginger/a} is only a
     * name — the port, and therefore the service, is supplied by a table that may answer nothing at all. A scheme is
     * likewise already a transport, so a written scheme can never be a name.
     *
     * @return whether this is a host with no scheme and no port
     */
    default boolean isHosted() {
        return !this.hasScheme() && this.hasHost() && !this.hasPort();
    }

    /**
     * A prefixed furi has a scheme but no host: an alias or prefix written form ({@code ide:command}, {@code loop:/x})
     * rather than a machine address. It is neither local (it names a scheme) nor addressed (it names no host).
     *
     * @return whether the furi has a scheme but no host
     */
    default boolean isPrefixed() {
        return this.hasScheme() && !this.hasHost();
    }

    /**
     * A named step of a single URI term. Its key is an ordinary fURI.
     */
    record SegmentTag(int index, String segment, fURI key) {
    }

    default SegmentTag firstTag() {
        final List<String> path = this.path();
        final int hops = Helper.hopsEnd(path);
        for (int i = hops; i < path.size(); i++) {
            final String segment = path.get(i);
            final int colon = Helper.tagColon(segment);
            if (colon >= 0 && colon > Helper.dataOffset(this, path, hops, i))
                return new SegmentTag(i, segment.substring(0, colon), f(segment.substring(colon + 1)));
        }
        return null;
    }

    /**
     * Whether this is the tid of a literal not yet constructed ({@link studio.phaseshift.metatron.Tokens#PROTO}), a mark
     * no equality, hash, match or written uri sees.
     */
    default boolean isProto() {
        return this.hasQ(PROTO);
    }

    default boolean isGeneric() {
        if (this.hasScheme() || this.hasAuthority() || this.path().isEmpty()) return false;
        if (this.segmentLength() == 1 && (this.path().getFirst().equals("#") || this.path().getFirst().equals("+")))
            return false;
        boolean hasCapitalGeneric = false;
        for (final String seg : this.path()) {
            // plain char loop (the chars() stream allocates a pipeline per segment)
            if (seg.isEmpty()) continue;
            boolean allUpper = true;
            for (int i = 0; i < seg.length(); i++) {
                final char c = seg.charAt(i);
                if (c != '#' && c != '+' && !Character.isAlphabetic(c) || Character.isLowerCase(c)) return false;
                if (!Character.isUpperCase(c)) allUpper = false;
            }
            if (allUpper) hasCapitalGeneric = true;
        }
        return hasCapitalGeneric;
    }

    default fURI origin() {
        return fURI.of(null, this.scheme(), this.host(), this.port(), List.of(), List.of(), null, null, Map.of(), null);
    }

    default fURI origin(final fURI origin) {
        return fURI.of(this.s(), origin.scheme(), origin.host(), origin.port(), this.machine(), this.path(), this.p(),
                       this.poly(), this.qMap(), this.templates());
    }

    default boolean hasAnchor() {
        if (this.hasScheme()) return this.scheme().startsWith("@");
        else if (this.hasHost()) return this.host().startsWith("@");
        else if (!this.segments().isEmpty()) return this.segments().getFirst().startsWith("@");
        return false;
    }

    default fURI stripAnchor() {
        return this.hasAnchor() ? f(this.toString().substring(1)) : this;
    }

    default fURI addAnchor() {
        return this.hasAnchor() ? this : f("@" + this.toString());
    }

    /**
     * THE LITERAL MATCHER (Marko, 2026-12-24: "keep a literal matcher"): this uri read as an address against a pattern,
     * each wildcard this one writes a literal letter of it, as a stored key that writes # is the segment # (Space's keys,
     * the peer map's http/# gateway), while the pattern's wildcards match: + one segment, label or hop, # every one after
     * it, a + or # scheme or host any, and the pattern's bracket entries accept this one's claims ({@link Helper#accepts}).
     * It is the matcher {@link #test} reads with, and the one the Python port names {@code matches}.
     */
    boolean matches(final fURI pattern);

    default boolean bimatches(final fURI other) {
        return this.test(other) || other.test(this);
    }

    /**
     * WHETHER THIS URI GENERALIZES THE OTHER (Marko, 2026-12-24): every path the other holds, this one holds too, so the
     * other is the more specific of the two. It is the meet's order ({@link Helper#meet}), this one met with the other
     * being the other, a read mode no part of the paths either holds and a span erased, as test erases it: # generalizes
     * every uri, + a segment and +, a + never a # (which stands for any number of letters), {@code a/+?x=+} generalizes
     * {@code a/b?x=1}, which its query narrows, and {@code fs:#} every path at its location. The bracket is read by test's
     * rule ({@link Helper#accepts}; Marko, 2026-12-24): the other's entries are
     * claims this one's must accept, so a bracketed pattern holds the bare uri, which claims nothing, and
     * {@code person[A]} holds {@code person[ninja]}, while a bare {@code person} does not, erasure being explicit. Points
     * are read as test reads them. A DATUM, a uri with no wildcard, a sum of them too, is held as test holds it, by its
     * fast matcher, test's reading of data, which item 3 makes the meet's (until then {@code //1//#} holds the pattern
     * {@code //1/x/+} and not the datum {@code //1/x}): a sum is held where any of its terms is, as a union type's member
     * asserts a generic. Between patterns, a sum generalizes a sum whose every term some term of it does. A term the meet
     * does not take yet ({@link Helper#refusal}) is read by the literal matcher ({@link #matches}), the other's match of
     * this one, a + of this one still never taking a # of the other.
     */
    default boolean generalizes(final fURI other) {
        return Helper.generalizes(this, other);
    }

    /**
     * True when this uri is the uri ring's IDENTITY — `<.>`, i.e. "here".
     * <p>
     * Note the NAME, because the obvious one is taken: `one()` and `isOne()` are the COEFFICIENT ring's unit
     * (`one()` is `this.c(cInt.ONE())`, with `isNeg()`/`isMaybe()` beside it), so naming this `isOne()` makes one
     * interface speak for two rings — and it collides at compile time, which is the lucky version of that mistake.
     * The identity here is the uri ring's, and uri::T's law rec already declares it as `id`. `.` and the empty path denote the SAME
     * displacement (a path is a displacement, and `.` displaces nothing), so both answer true, while the root's
     * vid `[""]` does not: that is the absolute marker, a KIND marker, not a place. Resolving first is what makes
     * `a/./b` and `./` answer correctly too; resolve() is memoized, so this is a field read after the first call.
     */
    default boolean isId() {
        return this.resolve().path().isEmpty();
    }

    default fURI id() {
        return f(".");
    }

    default boolean hasDotSegments() {
        for (final String segment : this.path()) {
            if (segment.equals(".") || segment.equals("..")) return true;
        }
        return false;
    }

    /**
     * The normal form: the dot segments folded ({@code a/b/../c} is {@code a/c}) and the branches summed into their one
     * written form ({@code a/{c,b}}, {@code {a/b,a/c}} and {@code a{/b,/c}} are {@code a/{b,c}}). Equality compares a uri
     * that writes a sum by this form ({@link Helper#writesASum}), so two written forms of one sum are one uri (Marko,
     * 2026-12-11), while each keeps its written form. A span never moves, so {@code {2}int{3}} and {@code int{6}} stay
     * apart.
     *
     * @return this uri in its normal form
     */
    fURI resolve();

    default fURI resolve(final Map<fURI, fURI> generics) {
        final fURI cless = this.one();
        // Graphitty.log(this).trace("resolving generics: %s", generics);
        if (cless.isGeneric()) {
            fURI lhs = cless.basePath().isGeneric() ? cless.basePath().path(cless.basePath().path().stream()
                                                                                    .map(s -> generics.computeIfAbsent(Singleton.f(s), k -> Singleton.f(s)).toString())
                                                                                    .reduce("", (a, b) -> a + "/" + b).substring(1)) : cless.basePath();
            if (cless.hasDom()) lhs = cless.dom().isGeneric() ? lhs.dom(cless.dom().path(cless.dom().path().stream()
                                                                                                 .map(s -> generics.computeIfAbsent(Singleton.f(s), k -> Singleton.f(s)).toString())
                                                                                                 .reduce("", (a, b) -> a + "/" + b).substring(1))) : lhs.dom(cless.dom());
            if (cless.hasRng()) lhs = cless.rng().isGeneric() ? lhs.rng(cless.rng().path(cless.rng().path().stream()
                                                                                                 .map(s -> generics.computeIfAbsent(Singleton.f(s), k -> Singleton.f(s)).toString())
                                                                                                 .reduce("", (a, b) -> a + "/" + b).substring(1))) : lhs.rng(cless.rng());
            // Graphitty.log(this).trace("generics after resolution: %s", generics);
            return lhs.qString(this.hasQ() ? this.qString() : null).p(this.p());
        } else {
            return this;
        }
    }

    String scheme();

    fURI scheme(final String scheme);

    default boolean hasScheme() {
        return null != this.scheme();
    }

    /**
     * Whether the scheme is the given wildcard — a scheme-pattern ({@code +} or {@code #}) rather than a concrete
     * transport.
     *
     * @param wildcard the scheme character to test for
     * @return whether the scheme is present and equals the wildcard character
     */
    default boolean hasScheme(final char wildcard) {
        return null != this.scheme() && this.scheme().equals(String.valueOf(wildcard));
    }

    default fURI big() {
        if (!Machine.loaded()) return this;
        final Machine machine = Machine.current();
        final fURI aligned =
                this.isPrefixed() && null != machine.instset() ? Machine.Helper.align(machine, this) : this;
        final fURI temp = aligned.hasPoly() ?
                aligned.poly(aligned.poly().stream().map(p -> Singleton.f(p).big()).map(fURI::toString).toList()) :
                aligned;
        return machine.memory().redirect(temp, true);
    }

    default fURI small() {
        if (!Machine.loaded()) return this;
        final fURI temp = this.hasPoly() ? this.poly(
                this.poly().stream().map(p -> Machine.current().memory().redirect(Singleton.f(p), false))
                        .map(fURI::toString).toList()) : this;
        return Machine.current().memory().redirect(temp, false);
    }

    default boolean isEmpty() {
        return !this.hasScheme() && !this.hasHost() && !this.hasPort() && !this.hasMachine() && this.path().isEmpty() &&
                !this.hasQ();
    }

    /**
     * The authority this uri reaches, as a string: {@code host:port} when a port is specified, {@code host} alone when
     * it is not, or {@code null} when there is no host. This is the string form of the complete authority
     * ({@link #hasAuthority()}), which additionally demands a port.
     *
     * @return the host and (when specified) port, or null when there is no host
     */
    default String authority() {
        if (this.hasHost()) return this.hasPort() ? this.host() + ":" + this.port() : this.host();
        return null;
    }

    default fURI authority(final String authority) {
        if (null == authority)
            return null == this.authority() ? this :
                    fURI.of(this.s(), this.scheme(), null, -1, this.machine(), this.path(), this.p(), this.poly(),
                            this.qMap(), this.templates());
        // the port's colon is the first one AFTER the host: past the closing bracket of an IP-literal ([::1]:8555),
        // whose own colons are the address, not a separator. An authority is its host and its port, so one written
        // without a port has none: 1 written over ws://localhost:1223/a is ws://1/a, not ws://1:1223/a
        final int colon = authority.indexOf(':', authority.startsWith("[") ? Math.max(0, authority.indexOf(']')) : 0);
        return -1 == colon ? this.host(authority).port(-1) :
                this.host(authority.substring(0, colon)).port(Integer.parseInt(authority.substring(colon + 1)));
    }

    /**
     * The host a socket address reports, written as a fURI host. An IPv6 address is bracketed (the RFC 3986
     * IP-literal) because its colons would otherwise read as the port separator; any other host is as reported. A
     * socket address is never parsed through its {@code toString()}: that is {@code hostname/ip:port}, which a fURI
     * reads as a path, and for an IPv6 peer ({@code /[0:0:0:0:0:0:0:1]:45960}) is no uri at all.
     */
    static String hostOf(final InetSocketAddress address) {
        final String host = address.getHostString();
        return host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host;
    }

    /**
     * Strip the scheme and authority, yielding the address as the <em>owner</em> of that authority would write
     * it: {@code ws://hostB:8555/usr/x} becomes {@code /usr/x}, a machine part and a relative uri staying as written
     * ({@code //1::a:::x} becomes {@code ::a:::x}). This is the transport boundary operation — what is sent over the wire
     * is the destination-relative address, and the receiver resolves that against its own spaces. A URI with neither
     * scheme nor host is already local and is returned unchanged. A retired prefix path ({@code //1//fs:abc}) is refused,
     * naming its relative uri ({@code //1:::fs:abc}). Mirrors {@link #basePath()} but keeps the query/coefficient/poly,
     * which are address semantics rather than pattern semantics.
     */
    default fURI localize() {
        if (null == this.scheme() && null == this.host()) return this;
        // A ROUTE LOCALIZES TO ITS REST (Marko, 2026-11-28: one access point for one hop and many): the machine this authority
        // names is handed the route past it, //1/data/g for //0//1/data/g, and reads it through its own access point, so each
        // machine takes one hop. Past the data a // is data (ruling 6), so //0/a//1/b hands its host the data /a//1/b,
        // and a first machine part is kept with it, the machine the rest is connected from: //0::a:://1/x hands its host
        // ::a:://1/x
        final List<fURI> factors = this.splitByAuthority();
        if (factors.size() > 1) {
            final fURI rest = factors.subList(1, factors.size()).stream().reduce(fURI::mult).orElseThrow();
            return !factors.getFirst().hasMachine() ? rest :
                    Singleton.empty().machine(factors.getFirst().machine()).mult(rest);
        }
        // A PREFIX PATH IS RETIRED (Marko, 2026-12-21: "make //1//fs:abc not work"): a namespace prefix at a host is a
        // relative uri there, //1:::fs:abc, which that host expands. What else follows a host's // is read as
        // the address it writes, as before
        if (this.path().size() > 2 && path().get(0).isEmpty() && path().get(1).isEmpty()) {
            final fURI written = Singleton.f(String.join("/", this.path().subList(2, this.pathLength())));
            final fURI local = fURI.of(this.s(), written.scheme(), written.host(), written.port(), written.machine(),
                                       written.path(), this.p(), this.poly(), this.qMap(), this.templates());
            if (written.hasScheme() && !written.hasHost())
                throw MTronException.of("a prefix path is retired: %s is written %s", this, local.location(this.location()));
            return local;
        }
        return fURI.of(this.s(), null, null, -1, this.machine(), this.path(), this.p(), this.poly(), this.qMap(),
                       this.templates());
    }

    String host();

    fURI host(final String host);

    /**
     * Whether the furi names a host. An empty authority ({@code file:///a/b/c}) is an authority with no host: its
     * {@link #host()} is the empty string, which this answers false, so the uri is addressed to no machine.
     *
     * @return whether the host is present and not empty
     */
    default boolean hasHost() {
        return null != this.host() && !this.host().isEmpty();
    }

    /**
     * Whether the host is the given wildcard — a host-pattern ({@code +} or {@code #}) that broadcasts over machines
     * rather than naming one.
     *
     * @param wildcard the host character to test for
     * @return whether the host is present and equals the wildcard character
     */
    default boolean hasHost(final char wildcard) {
        return null != this.host() && this.host().equals(String.valueOf(wildcard));
    }

    default boolean hasSubdomain() {
        return this.subdomain() != null;
    }

    default String subdomain() {
        final String hostString = this.host();
        // an IP-literal ([::ffff:192.0.2.128]) is an address, not a name: its dots are not domain labels
        if (null == hostString || hostString.startsWith("[")) return null;
        Matcher m = fURI.Singleton.HOST_PATTERN.matcher(hostString);
        if (m.matches() && m.group(1) != null) {
            return m.group(1).replace(".", ""); // "a.b." → "a.b"
        }
        return null;
    }

    default String domain() {
        if (this.hasHost() && this.host().contains(".")) {
            final String[] split = this.host().split("\\.");
            if (split.length > 2) return split[1];
            return split[0];
        } else if (this.hasHost()) return this.host();
        return null;
    }

    default String tldomain() {
        if (this.hasHost() && this.host().contains(".")) return this.host().substring(this.host().lastIndexOf(".") + 1);
        return null;
    }

    int port();

    default boolean hasPort() {
        return this.port() != -1;
    }

    fURI port(final int port);

    default int portOrDefault(final int defaultPort) {
        return this.hasPort() ? this.port() : defaultPort;
    }

    /**
     * THE MACHINE PART (docs/design/furi-location-data.md): the location's sub-authority, a machine on its host, written
     * {@code ::a::b::} after the authority or leading the uri. Its labels follow the anchor they hang from, the host's root
     * {@code ""} ({@code ::a::b::} is {@code ["", "a", "b", ""]}, {@code ::} alone {@code [""]}) or here {@code "~"}
     * ({@code ~::c::} is {@code ["~", "c", ""]}). A MACHINE CLOSES WITH {@code ::} (ruling 11), its closing the empty
     * last label, while a label left unclosed is a part ({@code ::a::proc} is {@code ["", "a", "proc"]}). A uri with none
     * answers the empty list, and so does a bare root before data: after a host {@code ::} is that host's root, so
     * {@code //0::/x} is {@code //0/x} (Marko, 2026-12-04), and with none {@code ::/x} is {@code /x} (ruling 9).
     *
     * @return the anchor and the labels, or the empty list
     */
    List<String> machine();

    /**
     * @return whether the uri names a machine: its {@link #machine()} part is not empty ({@code ::} alone is the root's,
     * while a bare root before data is none, {@code ::/x} being {@code /x})
     */
    boolean hasMachine();

    fURI machine(final List<String> machine);

    /**
     * {@code f().machine("","proc").extend("executor")}
     **/
    default fURI machine(final String... machines) {
        return this.machine(List.of(machines));
    }

    List<String> path();

    fURI path(final List<String> path);

    fURI path(final String path);

    String pathString();

    default String name() {
        return this.path().isEmpty() ? Tokens.EMPTY : this.path().getLast();
    }

    /**
     * The terms of the sum this uri writes, each with its point as its coefficient: {@code a/{{2}b,c}/d{3}} is
     * {@code a/b/d{6}} and {@code a/c/d{3}}. A uri without branches is its own single term. {@link #plus(fURI)} is
     * the inverse: the sum of a uri's branches is that uri, and the branches of a sum are its terms.
     */
    default Stream<fURI> branches() {
        return Helper.branches(this).stream();
    }

    /**
     * THE MACHINES A ROUTE PASSES (Marko, 2026-11-28): the uri cut at every {@code //} that switches machines (the
     * hop of {@link #mult(fURI)}), each factor a machine-local uri. The first keeps this uri's scheme, authority and
     * root, each later one is its hop's authority, and the last holds the data, the query and the point:
     * {@code //ab:12//bb:13//c.d/ab} is {@code //ab:12}, {@code //bb:13} and {@code //c.d/ab}. A route's hops lead its
     * path, ending where its data begins (ruling 20, {@link Helper#hopsEnd}), so past the data a {@code //} is data
     * (ruling 6) and {@code //0/a//1/b} is one machine's address. Neither the root marker nor a branch's trailing one is
     * a hop, and neither is a retired prefix path, {@code //host//fs:README.txt}, and a hop's machine part rides with it
     * ({@code //0::a:://1::b::/x} is {@code //0::a::} and {@code //1::b::/x}). A uri with no hop is its own one factor;
     * a sum is split term by term.
     */
    default List<fURI> splitByAuthority() {
        final List<String> path = this.path();
        final int end = Helper.hopsEnd(path);
        final List<Integer> hops = IntStream.iterate(1, i -> i < end, i -> i + 2).boxed().toList();
        if (hops.isEmpty()) return List.of(this);
        final List<fURI> factors = new ArrayList<>();
        // the hops lead the path, so the first factor holds no data: its root, which a location of its own writes as
        // none
        factors.add(fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(),
                            null != this.host() || this.hasMachine() ? List.of() : List.of(""), cInt.ONE(), this.poly(),
                            new TreeMap<>(), this.templates()));
        for (int h = 0; h < hops.size(); h++) {
            final int at = hops.get(h);
            final boolean last = h + 1 == hops.size();
            final List<String> place = new ArrayList<>(path.subList(at + 2, last ? path.size() : hops.get(h + 1)));
            if (!place.isEmpty()) place.addFirst("");
            final fURI hop = Singleton.f("//" + path.get(at + 1));
            factors.add(fURI.of(cInt.ONE(), null, hop.host(), hop.port(), hop.machine(), place,
                                last ? this.p() : cInt.ONE(), List.of(), last ? this.qMap() : new TreeMap<>(), List.of()));
        }
        return factors;
    }

    /**
     * Whether the uri has a location, a host or a machine part: {@code //a/x} and {@code ::a::/x} have one, {@code a/x}
     * and {@code /x} none, and so does {@code file:///x}, whose empty authority names no host ({@link #hasHost()}).
     */
    default boolean hasLocation() {
        return this.hasHost() || this.hasMachine();
    }

    /**
     * A URI'S FIRST STEP AND WHAT FOLLOWS IT, the rest null where nothing does: a relative path's first segment and the
     * segments after it, or a uri's first hop ({@link #of}). Where {@link #localize()} hands a hop's machine part on with
     * the rest, the machine the rest is connected from, a step keeps it with its hop, as {@link #splitByAuthority()}
     * cuts a route.
     */
    record Step(fURI first, fURI rest) {
        /**
         * A URI WITH A LOCATION AS ITS FIRST HOP, a location of its own, AND WHAT FOLLOWS IT (Marko, 2026-12-22):
         * {@code //a//b/c} is the hop {@code //a} and the route {@code //b/c}, {@code //a/c} the hop {@code //a} and
         * the data {@code c}, and {@code //a} the hop alone. The rest keeps its hops as hops: past {@code //1} the rest
         * of {@code //1//2/x} is {@code //2/x}, never {@code 2/x}, as //1 is a host and 1 an index. A host's root is the
         * host ({@code //1:::x} steps through {@code //1}, as {@code //0::/x} is {@code //0/x}), and a rest with no data
         * segment is none: {@code //a?x=1} steps to {@code //a}, as a write drops an address's query.
         */
        public static Step of(final fURI located) {
            final List<fURI> hops = located.splitByAuthority();
            final fURI hop = (hops.size() > 1 ? hops.getFirst() : located).location();
            final fURI rest = hops.size() > 1 ? hops.subList(1, hops.size()).stream().reduce(fURI::mult).orElseThrow()
                    : located.location(null).asRelative();
            return new Step(hop.hasHost() && List.of("").equals(hop.machine()) ? hop.machine(List.of()) : hop,
                            hops.size() > 1 || !rest.path().isEmpty() ? rest : null);
        }
    }

    default fURI location() {
        // A ROUTE IS LOCATED AT EVERY STOP (ruling 20; Marko, 2026-12-21): the location is the scheme, the authority, the
        // machine part and a route's hops, which lead its path (Helper.hopsEnd), so //0//1/x is at //0//1, as
        // <//0>.mult(<//1/x>) wrote it. A SCHEME COMES WITH AN AUTHORITY (Marko, 2026-12-21: "scheme is xyz:// ... xyz:abc
        // is a ... namespace prefix"): ws://h:1/a is at ws://h:1 and file:///a at file://, while fs:README.txt has no
        // location, its namespace prefix the data's. ONE CONSTRUCTION, as origin() builds: an empty authority (file:///a)
        // is a host of its own, which authority() reads as none
        final int end = Helper.hopsEnd(this.path());
        return fURI.of(null, null == this.host() ? null : this.scheme(), this.host(), this.port(), this.machine(),
                       end < 2 ? List.of() : this.path().subList(0, end), null, null, Map.of(), null);
    }

    default fURI location(final fURI location) {
        // ONE CONSTRUCTION, as origin(fURI) builds: each setter checks the uri it builds (Helper.machine), so a scheme set
        // over a machine part with no host yet, or a host set over a ~ machine, was refused part way. The data is what
        // follows a route's last hop, rooted, and it is written after the location's own hops
        final List<String> path = this.path();
        final int end = Helper.hopsEnd(path);
        final List<String> past = path.subList(end, path.size());
        // a namespace prefix (fs:) is the data's, a scheme (ws://) the location's: a relative uri (//1:::fs:a) writes the
        // prefix into its first segment (Helper.leadingPrefix), and its data keeps it where fs:a keeps it
        final String leading = Helper.leadingPrefix(this);
        final String prefix = null != leading ? leading : null == this.host() ? this.scheme() : null;
        final List<String> data = null != leading ? Helper.unprefixed(leading, path) :
                end < 2 ? path : past.isEmpty() ? List.of() : Stream.concat(Stream.of(""), past.stream()).toList();
        if (null == location)
            return fURI.of(this.s(), prefix, null, -1, List.of(), data, this.p(), this.poly(), this.qMap(), this.templates());
        final int stops = Helper.hopsEnd(location.path());
        // RELATIVE DATA AT A LOCATION IS A NAME THERE (ruling 23; Marko, 2026-12-21: "//1:::fs:asfas ... has to be 3 or
        // //1::a::b:::fs:asdfad"): x at //1 is //1:::x, a relative uri at the root, and fs:a at ::a:: is ::a:::fs:a, a
        // namespace prefix relative uri only the machine that binds fs: expands, as the product writes them. A later hop's
        // relative uri waits for the variables of §8, as it does in the product, and an empty authority names no machine,
        // so data written there is rooted (file:// writes x as file:///x)
        if ((null != prefix || this.isRelative()) && (location.hasHost() || location.hasMachine() || stops > 1)) {
            if (stops > 1)
                throw MTronException.of("%s at %s gives a later hop a variable, which waits for the variables of §8", this, location);
            return fURI.of(this.s(), location.hasHost() ? location.scheme() : null, location.host(), location.port(),
                           location.hasMachine() ? location.machine() : List.of(""),
                           null == prefix ? data : Helper.prefixed(prefix, data),
                           this.p(), this.poly(), this.qMap(), this.templates());
        }
        // the root alone keeps its marker after the hops: / at //0//1 is //0//1/, never //0//1
        final List<String> after = 1 == end && past.isEmpty() ? List.of("") : past;
        final boolean rooted = null != location.host() && this.isRelative();
        return fURI.of(this.s(), null == location.host() ? prefix : location.scheme(), location.host(), location.port(),
                       location.machine(),
                       stops > 1 ? Stream.concat(location.path().subList(0, stops).stream(), after.stream()).toList() :
                       rooted ? Stream.concat(Stream.of(""), data.stream()).toList() : data,
                       this.p(), this.poly(), this.qMap(), this.templates());
    }

    boolean test(final fURI lhs);

    fURI extend(final String segment);

    default fURI extend(final int indexSegment) {
        return this.extend("" + indexSegment);
    }

    default fURI extend(final fURI segments) {
        // return this.extend(null == segments ? null : segments.toString());
        return this.extend(segments.pathString()).addQ(segments.qMap());
    }

    default fURI extendBranch(final String... siblings) {
        if (siblings.length < 2) return this.extend(siblings[0]);
        return this.extend("{" + String.join(",", siblings) + "}");
    }

    fURI head(final int steps);

    fURI tail(final int steps);

    fURI retract(final int steps);

    fURI retractPattern();

    fURI retract(final String segment);

    fURI prepend(final String segment);

    fURI pretract(final String segment);

    fURI pretract(final int steps);

    default fURI qprocLess() {
        if (!this.hasQProc()) return this;
        return this.q(this.qMap().entrySet().stream().filter(kv -> !kv.getKey().endsWith("q"))
                              .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a, AbstractfURI::sortedQ)));
    }

    /**
     * Does this uri ask a q-proc anything? A q-suffixed query key names one ({@code ?docq}, {@code ?subq}): the keys
     * {@link #qprocLess()} removes.
     */
    default boolean hasQProc() {
        for (final String key : this.qMap().keySet())
            if (key.endsWith("q")) return true;
        return false;
    }

    /*default fURI removePrefix(final fURI prefix) {
        if (null == prefix)
            return this;
        final String newPath = this.toString();
        final String pre = prefix.toString();
        //return new fURI(newPath.startsWith(prefix.toString()) ? newPath.substring(prefix.send ? prefix.toString().length() +1 : prefix.toString().length()) : newPath);
        if (!newPath.startsWith(pre))
            return this;
        final fURI newURI = Singleton.of(newPath.substring(pre.length() + (newPath.charAt(pre.length()) == '/' ? 1 : 0)));
        return newURI;
    }*/

    default fURI removePrefix(final fURI prefix) {
        if (null == prefix) return this;
        if (!prefix.hasPattern())
            return Helper.stripped(this, prefix);
        // THE LONGEST HEAD THE PATTERN HOLDS, matched literally and stripped as written: a pattern head (this uri a
        // pattern, /i/w2/+ under /i/+/+) is stripped by its written form too, where removing it as a prefix asked the same
        // question of itself without end
        fURI running = this;
        while (!running.isEmpty() && running.segmentLength() > 0) {
            if (running.matches(prefix) || prefix.matches(running)) return Helper.stripped(this, running);
            running = running.isBranch() ? running.asNode() : running.retract(1).asBranch();
        }
        return this;
    }

    default boolean hasPoly() {
        return null != this.poly() && !this.poly().isEmpty();
    }

    default boolean hasPrefix(final String prefix) {
        return this.hasPrefix(f(prefix));
    }

    boolean hasPrefix(final fURI prefix);

    boolean hasPostfix(final String postfix);

    default boolean hasPostfix(final fURI postfix) {
        return this.hasPostfix(postfix.toString());
    }

    boolean hasPattern();

    boolean hasPattern(final String pattern);

    fURI basePath();

    List<String> poly();

    default Optional<Poly<?, ?>> polyParsed() {
        // if (null != this.parsedPoly)
        //    return this.parsedPoly;
        if (!this.hasPoly()) return Optional.empty();
        final List<String> poly = this.poly();
        if (poly.size() == 1) {
            if (poly.getFirst().trim().equals(",")) return Optional.of(lst0());
            else if (poly.getFirst().trim().equals("=>")) return Optional.of(rec0());
        }
        if (poly.getFirst().contains("=>")) {
            final Map<Obj, Obj> map = new LinkedHashMap<>();
            for (final String s : poly) {
                final String[] kv = s.split("=>");
                if (kv.length != 2) throw MTronException.of("invalid rec type poly %s", s);
                map.put(uri(f(kv[0].trim()).big()), T(f(kv[1].trim()).big()));
            }
            return Optional.of(rec(map));
        } else {
            final List<Obj> list = new ArrayList<>();
            for (final String s : poly) {
                list.add(T(f(s.trim()).big()));
            }
            return Optional.of(lst(list));
        }
    }

    int pathLength();

    List<String> segments();

    default String segments(final int index, final String defaultSegment) {
        return this.segmentLength() > index ? this.segments().get(index) : defaultSegment;
    }

    int segmentLength();

    default fURI asRelativeNode() {
        return this.asRelative().asNode();
    }

    fURI poly(final List<String> poly);

    default fURI poly(final fURI polynomial, final fURI... polynomials) {
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(),
                       Stream.concat(Stream.of(polynomial), Stream.of(polynomials)).map(fURI::toString).toList(), this.qMap(),
                       this.templates());
    }

    fURI neg();

    fURI mult(final fURI other);

    fURI plus(final fURI other);

    /**
     * The coefficient: how many this uri counts. It is the product of the coefficients written in place, the span
     * {@link #s()} and the point {@link #p()}, summed over the branches: {@code {2}int{3}} counts 6, and
     * {@code {2}/m/{{3}int,str}} counts {@code 2·3 + 2·1} = 8, the paths through it.
     *
     * @return the product of the in-place coefficients, summed over the branches
     */
    cInt c();

    /**
     * This uri counting {@code coefficient}. A coefficient floats (Stream Ring Theory, Thm 6: {@code ca·1b = 1a·1b·c1}),
     * so it is written into the point: over the span and the branch points when they divide it ({@code {2}int{3}} at
     * 8 is {@code {2}int{4}}), else alone ({@code {2}int{3}} at 7 is {@code int{7}}). A branched uri whose points do
     * not divide it keeps them, and the coefficient becomes their common factor.
     *
     * @param coefficient what this uri is to count, {@code {1}} when null
     * @return this uri counting {@code coefficient}
     */
    fURI c(final cInt coefficient);

    /**
     * The point as written: the coefficient after the path, {@code {s}path[poly]{p}}, how many at each. Printing,
     * equality and every uri derived from this one carry it as written; {@link #c()} is what it counts.
     *
     * @return the point, {@code {1}} when none is written
     */
    cInt p();

    fURI p(final cInt point);

    /**
     * The span as written: how many in a row, beside the point {@link #p()} (how many at each). The span s is
     * written before the point p, {@code {s}path[poly]{p}}, so the type {@code {2}int{3}::T} has the one id {@code {2}/m/int{3}}:
     * two slots in a row, each holding an int{3}. A value shows the same two fields the other way around,
     * {@code {point}value{span}}.
     *
     * @return the span, {@code {1}} when none is written
     */
    cInt s();

    fURI s(final cInt span);

    default fURI cLess() {
        return this.p((cInt) null);
    }

    /**
     * This uri with its TYPE ARGUMENT list (bracket) stripped, keeping the coefficient, path, query and templates —
     * the third of the three lessers {@link #basePath()} is built from, beside {@link #cLess()} (coefficient) and
     * {@link #qLess()} (query). {@code person[ninja]?rng=person} erases to {@code person?rng=person}.
     * <p>
     * This is the ERASURE the bracket rule in {@code test} needs: a bracket is a declaration's parameter list
     * ({@code person[role]::T}) or an instantiation's type arguments ({@code person[ninja]}), so erasing it is
     * exactly what "person[ninja] is a person::T" means at the type level.
     *
     * @return this uri without its bracket, or this uri when it has none
     */
    default fURI polyLess() {
        return this.poly(List.of());
    }

    default fURI c(final Function<cInt, cInt> func) {
        return this.c(func.apply(this.c()));
    }

    fURI dom();

    fURI dom(final fURI dom);

    default boolean hasDom() {
        return this.hasQ(DOM);
    }

    default boolean hasRng() {
        return this.hasQ(RNG);
    }

    fURI rng();

    fURI rng(final fURI rng);

    /**
     * The argument TYPES an instruction signature declares, in order — the {@code args} query component read as
     * types, the peer of {@link #dom()} / {@link #rng()} ({@code inst?rng=int&dom=int&args=[int,rec]}).
     * <p>
     * An ABSENT component reads as an empty list, and so does the BARE key ({@code args}) and an empty body
     * ({@code args=[]}): the list reader cannot tell them apart — ask {@link #hasArgs()} for the claim. The
     * distinction matters: a bare key declares ZERO arguments (a claim the contract makes), while an absent key is
     * no argument claim at all. The canonical written form omits the key entirely when there is nothing to declare (see
     * {@link #args(List)}), which is what keeps every uri that carries no arguments rendering byte-identically.
     * <p>
     * The component is a SINGLE lst-valued query key: one uri text per element, comma separated inside {@code [ ]}
     * ({@code [int,rec]}, {@code [/m/int,A]}). It is parsed here, in this lower layer, straight from the query
     * string — no {@code isa.m} type is built — and the rendering is stable: {@code parse(toString()).toString()}
     * equals {@code toString()}.
     *
     * @return the argument types in declaration order, empty when the component is absent
     */
    default List<fURI> args() {
        return Helper.args(this.q(ARGS));
    }

    /**
     * Whether this uri DECLARES its argument types — the key is present, however many types it lists.
     * <p>
     * THE KEY, NOT THE LIST, because {@code zero} and {@code unknown} are different claims: a BARE {@code args} key
     * ({@code inst?rng=A&dom=A&args}) declares that the operation takes NO arguments, while an ABSENT key is no
     * argument claim at all. Both read as an empty {@link #args()} list, so this is the only way to tell them apart;
     * {@link #args(List)} cannot write the bare key (an empty list removes it) — a caller that means ZERO uses
     * {@link #addQ(String) addQ("args")}.
     *
     * @return whether the {@code args} key is present
     */
    default boolean hasArgs() {
        return this.hasQ(ARGS);
    }

    /**
     * This uri with its argument TYPES set — the peer of {@link #dom(fURI)} / {@link #rng(fURI)}. The arguments
     * render as one lst-valued {@code args} query component ({@code inst?rng=int&dom=int&args=[int,rec]}), one uri
     * text per element and in order.
     * <p>
     * An empty (or null) list REMOVES the component: the canonical form carries no {@code args} key at all, which
     * is a hard requirement — every pre-existing tid must render byte-identically, so an empty argument list can
     * never add a {@code ?args=[]} to the query. A caller that means to DECLARE ZERO arguments (a claim, distinct
     * from no claim) therefore writes the bare key with {@link #addQ(String) addQ("args")}, not this method.
     *
     * @param args the argument types in order; empty (or null) omits the component
     * @return a new fURI carrying the component, or this uri when there is nothing to remove
     */
    default fURI args(final List<fURI> args) {
        if (null == args || args.isEmpty()) return this.hasQ(ARGS) ? this.removeQ(ARGS) : this;
        // the canonical map puts args in normal-form position (after rng/dom) whatever the insertion order
        final SortedMap<String, String> query = AbstractfURI.mutableQ(this.qMap());
        query.put(ARGS, Helper.argsString(args));
        return this.q(query);
    }

    /**
     * {@link #args(List)} for a fixed, hand-written signature: {@code inst.args(int, rec)}. Call {@link #args()}
     * with no arguments for the READER — the no-arg call is the getter, not an empty varargs array.
     *
     * @param arg0 the first argument type
     * @param more the remaining argument types in order
     * @return a new fURI carrying the component
     */
    default fURI args(final fURI arg0, final fURI... more) {
        return this.args(Stream.concat(Stream.of(arg0), Stream.of(more)).toList());
    }

    String qString();

    /**
     * The query components in NORMAL FORM — a {@link SortedMap} ordered by the canonical query comparator
     * ({@code rng}, {@code dom}, {@code args}, then the remaining keys in reverse alphabetical order). The order is
     * established when the uri is constructed ({@code AbstractfURI.canonicalQ}), never when it is read, so
     * {@link #qString()} is a plain join.
     */
    SortedMap<String, String> qMap();

    fURI q(final Map<String, String> query);

    default fURI addQ(final Map<String, String> query) {
        if (query.isEmpty()) return this;
        final SortedMap<String, String> map = AbstractfURI.mutableQ(this.qMap());
        query.forEach((key, value) -> map.compute(key, (k, prior) -> Helper.canonicalQueryValue(k, value)));
        return this.q(map);
    }

    default fURI qLess() {
        return this.q(Map.of());
    }

    default fURI qLessExceptDomRng() {
        return this.qLess(DOM, RNG);
    }

    default fURI qLess(final String... except) {
        if (!this.hasQ()) return this;
        return this.q(
                this.qMap().entrySet().stream().filter(kv -> Stream.of(except).anyMatch(e -> e.equals(kv.getKey())))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> b,
                                                  AbstractfURI::sortedQ)));
    }

    fURI removeQ(final String key);

    default fURI removeQ(final fURI key) {
        return this.removeQ(key.toString());
    }

    default fURI qString(final String query) {
        if (null == query || query.isEmpty())
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(),
                           this.poly(), Map.of(), this.templates());
        else {
            // Extract and merge any templates from the query string
            List<Tuple.Pair<Component, String>> mergedTemplates = null;
            if (query.contains("${")) {
                mergedTemplates = new ArrayList<>(this.templates());
                for (final String template : Singleton.queryTemplates(query))
                    mergedTemplates.add(Tuple.Pair.with(Component.QUERY, template));
            }
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(),
                           this.poly(), Singleton.parseQuery(query),
                           mergedTemplates != null && !mergedTemplates.isEmpty() ? mergedTemplates : this.templates());
        }
    }

    <T> T qValue(final String key, final Class<T> valueClass);

    default <T> T qValue(final fURI key, final Class<T> valueClass) {
        return this.qValue(key.toString(), valueClass);
    }

    String q(final String key);

    default String q(final fURI key) {
        return this.q(key.toString());
    }

    fURI q(final String key, final Object value);

    default fURI addQ(final String key) {
        return this.q(key, null);
    }

    default fURI addQ(final String key, final Object value) {
        return this.q(key, value);
    }

    boolean hasQ(final String key);

    default boolean hasQ(final fURI key) {
        return this.hasQ(key.toString());
    }

    default boolean hasQ() {
        return !this.qMap().isEmpty();
    }

    default boolean hasNonDomRngQ() {
        int counter = 0;
        if (this.hasRng()) counter++;
        if (this.hasDom()) counter++;
        return this.qMap().size() > counter;
    }

    default fURI copyQ(final fURI furi) {
        if (!furi.hasQ()) return this;
        // a TreeMap accumulator: the lhs keys win (put second) and the order is canonical regardless of that order
        final SortedMap<String, String> newQ = AbstractfURI.sortedQ();
        newQ.putAll(furi.qMap());
        newQ.putAll(this.qMap());
        return this.q(newQ);
    }

    /**
     * A relative furi has no leading /
     *
     * @return whether the furi path has a leading /
     */
    boolean isRelative();

    /**
     * An absolute furi has a leading /
     *
     * @return whether the furi path has a leading /
     */
    default boolean isAbsolute() {
        return !this.isRelative();
    }

    /**
     * A branch furi has a trailing /
     *
     * @return whether the furi path has a trailing /
     */
    boolean isBranch();

    /**
     * A node furi has no trailing /
     *
     * @return whether the furi path has no trailing /
     */
    default boolean isNode() {
        return !this.isBranch();
    }

    /**
     * A furi has branches when some path segment carries a {@code {…}} branch: the whole segment ({@code a/{b,c}}),
     * attached to it ({@code a{,/b}}), or a coefficient-marked atom ({@code {2}c}), or when the host is a branch of
     * names ({@code //{ginger,chibi}/a}). Such a uri must be {@code < >}-quoted to be re-readable, since a bare token
     * leading with {@code {…}} is a stream, not a uri.
     *
     * @return whether the path or the host carries a branch
     */
    default boolean hasBranches() {
        // a loop, not a stream: c() and c(k) ask this of every uri they count
        if (this.hasTemplates()) return false;
        final String host = this.host();
        if (null != host && 0 <= host.indexOf('{')) return true;
        for (int i = 0; i < this.machine().size(); i++)
            if (this.machine().get(i).indexOf('{') >= 0) return true;
        for (final String segment : this.path())
            if (segment.indexOf('{') >= 0 && !Singleton.openSpan(segment)) return true;
        return false;
    }

    /**
     * The written form of a uri value, with its traversal point on a data segment.
     */
    default String valueString() {
        if (this.p().isOne()) return toString();
        final List<String> data = new ArrayList<>(Helper.positions(this));
        if (data.isEmpty() || data.getLast().isEmpty()) return toString();
        final String last = data.getLast();
        if (last.contains("{") && !Singleton.openSpan(last)) return toString();
        data.set(data.size() - 1, "{" + this.p() + "}" + data.getLast());
        return Helper.rewritten(this.p(cInt.ONE()), data).toString();
    }

    /**
     * Stored uri values use brackets when a symbolic segment span needs the value grammar on read.
     */
    default String storedValueString() {
        return this.path().stream().anyMatch(Singleton::containsOpenSpan) ? "<" + valueString() + ">" : toString();
    }

    default fURI trim() {
        final List<String> trimmed = new ArrayList<>(this.path());
        return trimmed.removeIf(String::isEmpty) ?
                (this.isAbsolute() ? this.path(trimmed).asAbsolute() : this.path(trimmed).asRelative()) : this;
    }

    fURI asAbsolute();

    fURI asRelative();

    fURI asNode();

    fURI asBranch();

    /// /////////////////////////////////////////////

    default fURI any() {
        return this.c(cInt.ANY());
    }

    default fURI zero() {
        return this.c(cInt.ZERO());
    }

    default fURI one() {
        return this.c(cInt.ONE());
    }

    default fURI maybe() {
        return this.c(cInt.MAYBE());
    }

    default fURI maybeMaybe() {
        return this.c(cInt.of(-1, 1));
    }

    default fURI some() {
        return this.c(cInt.SOME());
    }

    default fURI maybeSome() {
        return this.c(cInt.MAYBESOME());
    }

    default Uri toUri() {
        return uri(this);
    }

    /// ///////////////////////////////////

    default boolean isZero() {
        // ZERO IS NO TERM SURVIVING (Marko, 2026-11-26): a branched uri is zero when its like terms cancel, not when
        // its terms' points add to zero, as c() adds them: {a/b,c{-1}} is two terms. A zero count is necessary, so only
        // a branched uri with a zero count asks its normal form (resolve(), the canonical sum, memoized) which terms
        // survive
        if (!this.c().isZero() || !this.hasBranches()) return this.c().isZero();
        final fURI sum = this.resolve();
        return !sum.hasBranches() && sum.c().isZero();
    }

    default boolean isOne() {
        return this.c().isOne();
    }

    default boolean isAny() {
        return this.c().isAny();
    }

    default boolean isZeroable() {
        return this.c().isZeroable();
    }

    default boolean isSome() {
        return this.c().isSome();
    }

    default boolean isMaybe() {
        return this.c().isMaybe();
    }

    default boolean isMaybeSome() {
        return this.c().isMaybeSome();
    }

    /// ///////////////////////////////////////////////////

    default fURI constant() {
        return this.q(CONSTQ, null);
    }

    default fURI type(final fURI type) {
        return this.q(T, type);
    }

    /// ////////////////////////////////////////////////

    /**
     * The algorithms behind the contract: the poly rule and the branch algebra ({@link #branches(fURI)},
     * {@link #sum(Stream)}). A branch is the text {@code {…}} already carried in {@link fURI#path()}; the algebra re-reads
     * it.
     */
    final class Helper {
        private static int tagColon(final String segment) {
            final int colon = segment.lastIndexOf(':');
            if (colon < 1 || colon + 1 == segment.length() || segment.charAt(colon - 1) == ':') return -1;
            for (int i = colon + 1; i < segment.length(); ) {
                final int c = segment.codePointAt(i);
                if (!Character.isUpperCase(c)) return -1;
                i += Character.charCount(c);
            }
            return colon;
        }

        // A NAMESPACE PREFIX IS NO TAG: it leads a relative uri's data (//h:::g:V/marko:M, which its machine reads as
        // g:V/marko:M), as it led a prefix path's (//h//g:V/marko:M), and only the text after it is data
        private static int dataOffset(final fURI address, final List<String> path, final int hops, final int index) {
            if (address.hasMachine() && address.isRelative()) {
                final String prefix = 0 == index ? leadingPrefix(address) : null;
                return null == prefix ? 0 : prefix.length() + 1;
            }
            if (index != hops + 1 || !address.hasHost() || !path.get(hops).isEmpty() ||
                    path.get(index).indexOf(':') < 0) return 0;
            final String scheme = f(path.get(index)).scheme();
            return null == scheme ? 0 : scheme.length() + 1;
        }

        /**
         * THE NAMESPACE PREFIX A RELATIVE URI'S DATA LEADS WITH, read by the parser's own scheme rule: {@code //1:::fs:a}
         * leads with fs, as fs:a's scheme is fs. Null for any other uri, and for a first segment the parser reads no
         * scheme in.
         */
        public static String leadingPrefix(final fURI name) {
            if (!name.hasMachine() || !name.isRelative() || name.path().getFirst().indexOf(':') < 0) return null;
            return f(name.path().getFirst()).scheme();
        }

        /**
         * DATA WITH ITS NAMESPACE PREFIX WRITTEN INTO ITS FIRST SEGMENT, as a relative uri writes it: fs and a/b are
         * fs:a/b, fs and /x are fs:/x, and fs with no data is fs: ({@link #unprefixed} reads it back).
         */
        public static List<String> prefixed(final String prefix, final List<String> data) {
            return Stream.concat(Stream.of(prefix + ":" + (data.isEmpty() ? "" : data.getFirst())), data.stream().skip(1)).toList();
        }

        /**
         * A RELATIVE URI'S DATA WITH ITS NAMESPACE PREFIX TAKEN OUT of its first segment, the converse of
         * {@link #prefixed}: fs: alone is no data.
         */
        static List<String> unprefixed(final String prefix, final List<String> path) {
            final String first = path.getFirst().substring(prefix.length() + 1);
            return first.isEmpty() && 1 == path.size() ? List.of() :
                    Stream.concat(Stream.of(first), path.stream().skip(1)).toList();
        }

        // Only the reserved tag delimiter is interpreted implicitly in data. Each extra %25 quotes one more
        // literal percent: reading x%3AA addresses x:A, and reading x%253AA addresses the key literally named x%3AA.
        private static final Pattern QUOTED_TAG = Pattern.compile(".+%(?:25)*3[aA].+", Pattern.DOTALL);

        /**
         * Quote physical keys for a public address, or unquote them for a read or write to the raw store.
         */
        public static fURI literalTagPath(final fURI address, final boolean encode) {
            List<String> mapped = null;
            final List<String> path = address.path();
            final int hops = hopsEnd(path);
            for (int i = hops; i < path.size(); i++) {
                final int offset = dataOffset(address, path, hops, i);
                final String segment = path.get(i).substring(offset);
                if (tagColon(segment) >= 0) {
                    if (!encode) continue;
                } else {
                    String literal = segment;
                    while (literal.indexOf('%') >= 0 && QUOTED_TAG.matcher(literal).matches()) {
                        literal = percentDecode(literal);
                        if (tagColon(literal) >= 0) break;
                    }
                    if (literal == segment || tagColon(literal) < 0) continue;
                }
                if (null == mapped) mapped = new ArrayList<>(path);
                final String component = encode ? percentEncode(segment) : percentDecode(segment);
                if (component.indexOf('/') >= 0 || component.indexOf('\\') >= 0 || component.indexOf(0) >= 0)
                    throw MTronException.of("quoted segment cannot introduce a path separator or NUL: %s", segment);
                mapped.set(i, path.get(i).substring(0, offset) + component);
            }
            return null == mapped ? address : address.path(mapped);
        }

        /**
         * Encode one literal URI component as UTF-8; only RFC 3986 unreserved bytes pass through.
         */
        public static String percentEncode(final String component) {
            final StringBuilder encoded = new StringBuilder();
            final HexFormat hex = HexFormat.of().withUpperCase();
            for (final byte octet : component.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
                final int c = Byte.toUnsignedInt(octet);
                if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-' || c == '.' ||
                        c == '_' || c == '~') encoded.append((char) c);
                else encoded.append('%').append(hex.toHexDigits(octet));
            }
            return encoded.toString();
        }

        /**
         * Decode one URI component once. A plus is literal and malformed percent escapes stay literal.
         */
        public static String percentDecode(final String component) {
            return AbstractfURI.decodeQueryComponent(component);
        }

        private Helper() {
        }

        /**
         * A PATH'S TEXT CUT INTO ITS SEGMENTS, as {@code String.split("/")} cuts it, but only at a {@code /} outside braces:
         * the {@code /} inside a branch ({@code {a/b,c/d}}, a sum of sub-paths) is the branch's, so the branch stays one
         * segment, as the parser cuts it. A naive split made {@code {a/b,c/d}} the three segments
         * <code>&#123;a</code>, {@code b,c} and <code>d&#125;</code>.
         * Otherwise it is {@code split}'s exactly: no {@code /} answers the text itself, and trailing empty segments drop.
         */
        public static List<String> split(final String path) {
            if (path.indexOf('{') < 0) return List.of(path.split("/"));
            final List<String> segments = new ArrayList<>();
            int depth = 0;
            int start = 0;
            for (int i = 0; i < path.length(); i++) {
                final char ch = path.charAt(i);
                if ('{' == ch) depth++;
                else if ('}' == ch) depth = Math.max(0, depth - 1);
                else if ('/' == ch && 0 == depth) {
                    segments.add(path.substring(start, i));
                    start = i + 1;
                }
            }
            segments.add(path.substring(start));
            while (!segments.isEmpty() && segments.getLast().isEmpty()) segments.removeLast();
            return segments;
        }

        /**
         * THE LATER HOPS, EACH HELD TO THE HOST'S RULE AND WRITTEN AS A FIRST HOP IS (Marko, 2026-12-23): a later hop's
         * host is a name, a branch of names or a name its point leads ({@link #validateHost(String)}), and the hop is
         * written with its port's digits and its machine part, the root alone collapsing after the host, so
         * {@code //a//b::} is {@code //a//b} and {@code //a//b:0080} is {@code //a//b:80}, as {@code //b::} is
         * {@code //b}. A hop whose text reads no single host and port ({@code 12:05:30}, {@code a:b:1::}) or whose host
         * holds a brace ({@code {a}::}) is kept as written. The path itself where every hop is written so, read in one
         * traversal.
         */
        static List<String> normalHops(final List<String> path) {
            List<String> normal = path;
            for (int at = 1, end = null == path ? 0 : hopsEnd(path); at < end; at += 2) {
                final String hop = path.get(at + 1);
                validateHost(hop.substring(0, hostEnd(hop)));
                final int host = hop.startsWith("[") ? Math.max(0, hop.indexOf(']')) + 1 : hostEnd(hop);
                final int machine = hop.indexOf("::", host);
                final int portEnd = -1 == machine ? hop.length() : machine;
                int digit = host + 1;
                while (digit < portEnd && '0' <= hop.charAt(digit) && hop.charAt(digit) <= '9')
                    digit++;
                final boolean padded = portEnd - host > 2 && '0' == hop.charAt(host + 1);
                final boolean root = -1 != machine && machine + 2 == hop.length();
                if ((portEnd > host && ':' != hop.charAt(host)) || digit < portEnd || hop.indexOf('{') >= 0 ||
                        (!padded && !root))
                    continue;
                int first = host + 1;
                while (first < portEnd - 1 && '0' == hop.charAt(first))
                    first++;
                if (normal == path)
                    normal = new ArrayList<>(path);
                normal.set(at + 1, hop.substring(0, host) + (portEnd == host ? "" : ":" + hop.substring(first, portEnd)) +
                        (root || -1 == machine ? "" : hop.substring(machine)));
            }
            return normal;
        }

        /**
         * A HOST IS A NAME, A BRANCH OF NAMES, OR A NAME ITS POINT LEADS (Marko, 2026-12-11: "//peer{a,b}/data <-- that
         * shouldn't parse. That's a bad URI", and "//ginger{a} is bad"): a brace in a host is the whole host, a branch of
         * names ({@code //{a,b}}) whose members are hosts in turn after the point each leads with, or a point leading a
         * name ({@code //{2}east}). A point after a host is the uri's own, as {@code a/b{2}} is a data path's ("//ginger{2}
         * would be on the fURI of the Uri", Marko 2026-12-11), so the parse takes it from the name (FURI_PATTERN's
         * HOST_NAME), and it closes the uri: {@code //ginger{2}/data} is no uri, as mtron refuses {@code <a{2}/b>}. A brace
         * of names glued to a name ({@code //peer{a,b}}, {@code //ginger{a}}) names no host, and a branch could not take
         * it apart. A later hop's host is held to the same rule. A host that holds a template is the template's.
         */
        private static void validateHost(final String host) {
            if (null == host || (host.indexOf('{') < 0 && host.indexOf('}') < 0) || host.contains("${")) return;
            final int open = host.indexOf('{');
            final int close = closingBrace(host, open);
            if (0 == open && close == host.length() - 1) {
                for (final String member : Singleton.splitBranchElements(host.substring(1, close)))
                    validateHost(member.substring(leadingCoefficient(member) + 1));
                return;
            }
            if (0 == open && -1 != close &&
                    Singleton.COEFFICIENT_BODY_PATTERN.matcher(host).region(1, close).matches()) {
                final String name = host.substring(close + 1);
                if (name.indexOf('{') < 0 && name.indexOf('}') < 0) return;
            }
            throw MTronException.of("%s names no host: a brace in a host is the whole host ({a,b}) or a point before "
                                            + "its name ({2}east), and a point after it closes the uri (//ginger{2})", host);
        }

        // the brace that closes the one opening at open, or -1 when none opens there or none closes it
        private static int closingBrace(final String text, final int open) {
            for (int i = Math.max(0, open), depth = 0; 0 <= open && i < text.length(); i++) {
                if ('{' == text.charAt(i)) depth++;
                else if ('}' == text.charAt(i) && 0 == --depth) return i;
            }
            return -1;
        }

        // a hop's host ends at its port or its machine part, the first : outside a brace ({c::m::,d::m::} is stops)
        private static int hostEnd(final String hop) {
            for (int i = 0, depth = 0; i < hop.length(); i++) {
                final char ch = hop.charAt(i);
                if ('{' == ch) depth++;
                else if ('}' == ch) depth--;
                else if (':' == ch && 0 == depth) return i;
            }
            return hop.length();
        }

        /**
         * THE POLY RULE — the poly component of a fURI types PARAMETER POSITIONS, never a keyed map. The legal
         * readings, and why each is what it is:
         * <ul>
         *   <li>{@code lst[x,y,z]} — the types at the list's INDICES, index by index, so {@code lst[A,A]} is a pair
         *       of equal types (not a map from A to A);</li>
         *   <li>{@code rec[x,y,z]} — the rec's FIELDS; a fibered declaration's fields are its fibers
         *       ({@code rec[role]::T[…]@person}), and an instance's entries are the types at those fibers
         *       ({@code person[ninja]});</li>
         *   <li>{@code rel[x,y,z]} — the VERTICES of a right-nested path, {@code x => (y => z)};</li>
         *   <li>{@code object[int]} — the instantiation parameter ({@code int::T.as(object::T)} yields
         *       {@code object[int]::[obj=>int::T, law=>…]}), the argument the object is built from.</li>
         * </ul>
         * A {@code key=>value} pair inside {@code [ ]} therefore mangles every one: it reads a position as a key and
         * a type as a value. The per-key VALUE types of a rec belong in the rec's own structure (or in the
         * instruction's {@code args}), and a {@code [ } inside a poly is a second list, not a poly element. Both are
         * category errors, rejected here so every construction path — string parse, {@link #poly(List)}, a form's
         * derived uri — gets the same diagnostic instead of silently round-tripping a structure that means nothing.
         * <p>
         * The check is on the element's OWN text — its path and poly, the part before a {@code ?}. An element that is
         * itself a full type uri may carry a QUERY ({@code /m/inst/order?rng=/m/lst[/m/int{*}]&dom=/m/int{*}}): those
         * brackets are a query VALUE (a type uri's poly, written inside a query string), not a second poly on this
         * one, and a {@code =>} there is data. Only the pre-query text can nest a list or write a keyed map.
         */
        static void validatePoly(final List<String> poly, final String scheme, final String host, final int port,
                                 final List<String> path, final C<?, ?> coefficient, final Map<String, String> query) {
            if (null == poly || poly.isEmpty()) return;
            for (final String element : poly) {
                if (null == element) continue;
                final String polyElement = element.trim();
                // a template's expression is no type: what it computes is checked as the uri it expands to is built
                final String typed = polyElement.contains("${") ?
                        Singleton.TEMPLATE_PATTERN.matcher(polyElement).replaceAll("") : polyElement;
                final int queryStart = typed.indexOf('?');
                final String head = queryStart < 0 ? typed : typed.substring(0, queryStart);
                if (head.contains("=>") || head.indexOf('[') >= 0 || head.indexOf(']') >= 0)
                    throw polyTypeError(polyElement, polyFuri(scheme, host, port, path, poly, coefficient, query));
            }
        }

        /**
         * A BRACKET'S TEMPLATES (Marko, 2026-12-23: a template inside the brackets computes the poly,
         * {@code <lst[${[int,int]}]>} is {@code lst[int,int]}): the templates of the other components as given, and a
         * POLY template for each {@code ${...}} in an entry of the poly the uri is built with. A bracket attached after
         * the rest of the uri (mParser reads it apart, poly(List) replaces it) so has its templates as a parsed whole
         * does, and a replaced bracket's templates leave with it. A uri with no template in a poly keeps its list.
         */
        static List<Tuple.Pair<Component, String>> polyTemplates(final List<String> poly,
                                                                 final List<Tuple.Pair<Component, String>> templates) {
            boolean held = false;
            for (int i = 0; !held && null != poly && i < poly.size(); i++)
                held = null != poly.get(i) && poly.get(i).contains("${");
            boolean replaced = false;
            for (int i = 0; !replaced && null != templates && i < templates.size(); i++)
                replaced = Component.POLY == templates.get(i).get0();
            if (!held && !replaced) return templates;
            final List<Tuple.Pair<Component, String>> all = new ArrayList<>();
            if (null != templates)
                for (final Tuple.Pair<Component, String> template : templates)
                    if (Component.POLY != template.get0()) all.add(template);
            for (int i = 0; held && i < poly.size(); i++) {
                final Matcher expression = Singleton.TEMPLATE_PATTERN.matcher(null == poly.get(i) ? "" : poly.get(i));
                while (expression.find()) all.add(Tuple.Pair.with(Component.POLY, expression.group(1)));
            }
            return all;
        }

        /**
         * The diagnostic for a poly element that is not a type: names the rule, the offending element and the fURI it
         * was found in. {@code element} is {@code "nested '['"} when the string grammar itself could not separate the
         * element — a closed nested list never reaches {@link #validatePoly} (the pattern stops at the inner
         * {@code ]}) — so the parse-failure path reports the same rule rather than a generic "unable to parse".
         */
        static MTronException polyTypeError(final String element, final String furi) {
            return MTronException.of(
                    "poly types parameter positions (lst indices, rec fields, rel vertices, object instantiation), never a keyed map: \"%s\" is a category error in %s — a poly element is a TYPE, not a key=>value pair and not a nested [ ... ]",
                    element, furi);
        }

        /**
         * WHERE A ROUTE'S HOPS END, the index of the first segment past them. A hop is an empty segment and then the
         * authority it switches to, a host and at most a numeric port, with its machine part ({@code 1::b::},
         * {@code [::1]:8555::b::}); a hop's variable waits for §8 ({@code 1:::c} is no hop). A uri is a pair, its location
         * and its data (ruling 20, Marko 2026-12-05), so a route's hops lead its path and end where its data begins:
         * {@code //0//1::b::/x} holds the hop {@code 1::b::} and then the data {@code x}, and past the data a {@code //} is
         * data (ruling 6), so {@code //0/a//1/b} holds none. A path that does not open with its root holds no hop, and
         * neither does the crossroads' here: {@code .} folds where the uri is read, and under a scheme, where it does not
         * fold, RFC 3986 reads it ({@code ws://h//./x}).
         *
         * @param path a uri's path
         * @return 1 for an absolute path with no hop, 0 for a relative or empty one
         */
        public static int hopsEnd(final List<String> path) {
            if (path.isEmpty() || !path.getFirst().isEmpty()) return 0;
            // a path with no hop, the common one, answers without allocating: equality folds every uri through here
            if (path.size() < 3 || !path.get(1).isEmpty()) return 1;
            return IntStream.iterate(1, at -> at + 2).takeWhile(at -> {
                if (at + 1 >= path.size() || !path.get(at).isEmpty()) return false;
                final String next = path.get(at + 1);
                final int bracket = next.startsWith("[") ? Math.max(0, next.indexOf(']')) : 0;
                final int machine = next.indexOf("::", bracket);
                final String authority = -1 == machine ? next : next.substring(0, machine);
                final int colon = next.startsWith("[") ? authority.indexOf(':', bracket) : authority.lastIndexOf(':');
                return !authority.isEmpty() && !".".equals(authority) && (-1 == colon ||
                        (colon + 1 < authority.length() &&
                                authority.substring(colon + 1).chars().allMatch(Character::isDigit))) &&
                        (-1 == machine || next.substring(machine).replace("::", "").indexOf(':') < 0);
            }).map(at -> at + 2).max().orElse(1);
        }

        /**
         * A TERM'S DATA, its positions: its path past its location ({@link #hopsEnd}), the word a mask lays its slots over
         * ({@code Uri.Helper.select}) and a shuffle interleaves ({@link #shuffle}). A branch's trailing marker
         * ({@code a/b/}) rides along as the root does, so no position is it.
         */
        public static List<String> positions(final fURI term) {
            final List<String> path = term.path();
            return path.subList(hopsEnd(path), isMarked(path) ? path.size() - 1 : path.size());
        }

        /**
         * A term whose positions write the data given ({@link #positions}): its location, its point, its query and its
         * branch marker kept, the marker only where some data follows the location.
         */
        public static fURI rewritten(final fURI term, final List<String> data) {
            final List<String> path = term.path();
            final List<String> full = new ArrayList<>(path.subList(0, hopsEnd(path)));
            full.addAll(data);
            if (isMarked(path) && !data.isEmpty())
                full.add("");
            return term.path(full);
        }

        /**
         * A TERM'S WORD, the letters of the last component it defines (Marko, 2026-12-23: link, shuffle and rot "operate
         * on the last defined component (//host, ::machine::, /data being the three components)"), the component named
         * by its delimiter: its data, {@code /} ({@code //1//2::a::b::c::/x/y/z} is x, y and z), else the machine part
         * of its last hop, {@code ::} ({@code //1//2::a::b::c} is a, b and c), else its hops, {@code //}
         * ({@code //1//2} is 1 and 2), each read alike wherever it stands, its authority and its machine part
         * ({@code //a//b::} is a and b, as {@code //b::} is {@code //b}). What a route's first hop leads from without
         * a host, an empty authority ({@code file:////1}) or a machine part ({@code ::p:://1}), is no hop of it. A term
         * that defines none has the empty word of its data. Machines are a stack (Marko, 2026-12-23), whose order an
         * interleaving or a turn would break, so only link reads them: for shuffle and rot a term that ends at a machine
         * has the empty word of its data.
         */
        public record Word(fURI term, String component, List<String> letters) {

            /**
             * @param machines whether a machine part is read, as link reads one
             */
            public static Word of(final fURI term, final boolean machines) {
                final List<String> data = positions(term);
                if (!data.isEmpty())
                    return new Word(term, "/", data);
                final List<fURI> stops = term.splitByAuthority();
                // the anchor, the labels and a machine's closing: past its anchor a machine part holds a label
                final List<String> machine = stops.getLast().machine();
                if (machine.size() > 1)
                    return !machines ? new Word(term, "/", data) : new Word(term, "::",
                            machine.subList(1, machine.getLast().isEmpty() ? machine.size() - 1 : machine.size()));
                final List<String> hops = stops.subList(term.hasHost() ? 0 : 1, stops.size()).stream()
                        .map(hop -> hop.authority() + machineText(hop.machine())).toList();
                return new Word(term, hops.isEmpty() ? "/" : "//", hops);
            }

            /**
             * The term with its component written by the letters given, the rest of it kept: its data as
             * {@link Helper#rewritten} writes it, its last hop's machines between their anchor and their closing, or its
             * hops, the first its authority and the rest later hops.
             */
            public fURI written(final List<String> letters) {
                if ("//".equals(this.component))
                    return routed(this.term, letters, isMarked(this.term.path()));
                if (!"::".equals(this.component))
                    return rewritten(this.term, letters);
                final List<String> path = this.term.path();
                final int end = hopsEnd(path);
                final fURI hop = this.term.splitByAuthority().getLast();
                final List<String> machine = new ArrayList<>(List.of(hop.machine().getFirst()));
                machine.addAll(letters);
                if (hop.machine().getLast().isEmpty())
                    machine.add("");
                if (end < 2)
                    return this.term.machine(machine);
                final List<String> written = new ArrayList<>(path);
                written.set(end - 1, hop.authority() + machineText(machine));
                return this.term.path(written);
            }
        }

        /**
         * A term whose hops are the ones given: the first its authority and its machine part, unless the route leads
         * from an empty authority or a machine part without a host ({@code file:////1}, {@code ::p:://1}), which stays,
         * and the rest later hops, its scheme, query and point kept, and the root after its hops as asked. A lone host
         * holds no root, as {@code //a/} reads {@code //a}.
         */
        private static fURI routed(final fURI term, final List<String> hops, final boolean rooted) {
            final boolean led = !term.hasHost() && (term.hasMachine() || null != term.host());
            final List<String> later = led ? hops : hops.subList(1, hops.size());
            final List<String> path = new ArrayList<>();
            if (!later.isEmpty())
                path.add("");
            for (final String hop : later) {
                path.add("");
                path.add(hop);
            }
            if (rooted && !later.isEmpty())
                path.add("");
            if (led)
                return term.path(path);
            final fURI first = f("//" + hops.getFirst());
            return fURI.of(term.s(), term.scheme(), first.host(), first.port(), first.machine(), path, term.p(),
                           term.poly(), term.qMap(), term.templates());
        }

        /**
         * A TERM ROTATED (Marko, 2026-12-11): its word pushed forward k positions, cyclically ({@code rot(k)}), the rest
         * of it kept ({@link Word}): its data, so {@code a/b/c} pushed by 1 is {@code c/a/b}, by -1 {@code b/c/a}, and
         * by its length itself, or, with no data, its hops ({@code //1//2//3} pushed by 1 is {@code //3//1//2}; Marko,
         * 2026-12-23), while a term that ends at a machine stays, as a stack has no turn. Its letters are segments or
         * hosts: a dot left after folding ({@code ../b}) is none, an empty segment ({@code a//b}) would turn to an end
         * and read as the root, the marker or a hop, {@code #} matches many, and a hop's machine part would turn last
         * and end the route at a machine, so a term that holds one is refused. The rotation of a uri, its sums and its
         * zero, is {@code Uri.Helper.rot}'s.
         */
        public static fURI rotated(final fURI term, final long k) {
            final Word word = Word.of(term, false);
            final List<String> letters = new ArrayList<>(word.letters());
            if (term.hasDotSegments() || letters.contains("") || letters.contains("#"))
                throw MTronException.of("a rotation turns words of segments, and %s holds a dot, an empty segment or #",
                                        term);
            if ("//".equals(word.component()) && letters.stream().anyMatch(hop -> f("//" + hop).hasMachine()))
                throw MTronException.of("a rotation turns a route's hosts, and %s holds a machine part a turn would end at",
                                        term);
            if (letters.isEmpty())
                return term;
            Collections.rotate(letters, Math.floorMod(k, letters.size()));
            return word.written(letters);
        }

        /**
         * A term with a head stripped as written ({@link fURI#removePrefix}): what its written form holds past the head's, the
         * empty uri where the two are one, and the term itself where its written form does not start with the head's.
         */
        static fURI stripped(final fURI term, final fURI head) {
            final String written = term.toString();
            final String pre = head.toString();
            if (!written.startsWith(pre)) return term;
            if (f(pre).equals(term)) return f("");
            return Singleton.of(written.substring(pre.length() + (written.charAt(pre.length()) == '/' ? 1 : 0)));
        }

        /**
         * THE BRACKET RULE ({@link fURI#matches}; Marko, 2026-12-24, for {@link fURI#generalizes} too). A uri's bracket
         * is its TYPE ARGUMENT list: `person[role]::T` declares a type parameterized by `role`, and `person[ninja]`
         * instantiates it, where `ninja` refines `role`. So the matched uri's entries are CLAIMS that the pattern's entry
         * at the same position must ACCEPT, traversed claim by claim. The three cases:
         * <pre>
         *   1. a bare uri claims nothing, so it passes a bracketed pattern     person.test(person[ninja])    -> true
         *   2. a bracketed uri matched against a bare pattern has no acceptor  person[ninja].test(person)    -> false
         *   3. a generic pattern entry accepts any claim within its coefficient person[ninja].test(person[A]) -> true
         * </pre>
         * The direction is ASYMMETRIC because an instantiation is a SPECIALIZATION: it passes where the parameter is
         * expected, never the reverse. Erasure ("person[ninja] is a person::T") is therefore explicit at the type level --
         * vid().polyLess() -- while covariance (ninja refines role) stays Obj.test's: this compares names, never types. #
         * (ALL) accepts this and every remaining claim, + (WILD_ONE) accepts exactly one, and an entry is matched
         * literally ({@link fURI#matches}).
         */
        public static boolean accepts(final List<String> claims, final List<String> acceptors) {
            if (claims.isEmpty()) // case 1: a bare uri claims nothing, so there is nothing to check
                return true;
            if (acceptors.isEmpty()) // case 2: a specialization matched where the erased parameter is expected
                return false;
            for (int i = 0, n = Math.max(claims.size(), acceptors.size()); i < n; i++) { // traversal the CLAIMS
                // the acceptor at a claim's position; past the last one, the last one if its span is unbounded: a {*}
                // tail claims the rest, as it does a lst's indices
                final fURI rp = f(acceptors.get(Math.min(i, acceptors.size() - 1)));
                if (i >= acceptors.size() && null != rp.s().max()) // a claim with no acceptor at its position
                    return false;
                if (rp.equals(Singleton.ALL)) // # accepts this and every remaining claim
                    return true;
                if (i >= claims.size()) { // an argument the uri supplies no claim for, unless its span admits none
                    if (!rp.s().isZeroable())
                        return false;
                    continue;
                }
                if (rp.equals(Singleton.WILD_ONE)) // + accepts exactly one
                    continue;
                final fURI lp = f(claims.get(i));
                // case 3: a generic pattern entry (A, B, ...) accepts any NAME within its coefficient; two generics still
                // compare names, as a parameter claim is a specific variable, not any variable. Either way a claim's span
                // (how many in a row) is within its acceptor's, as its point is.
                if (!lp.s().within(rp.s()) || !(rp.isGeneric() && !lp.isGeneric() ? lp.p().within(rp.p()) : lp.matches(rp)))
                    return false;
            }
            return true;
        }

        /**
         * TWO TERMS MET (2026-12-11; the article session, at Marko's delegation), AS A MATCH (Marko, 2026-12-24): the
         * pattern of the paths both match, at point one, or the first term at a zero point where they share none, as
         * {@link #quotient} returns nothing. A dot folds first, so {@code a/x/../b} meets as the path {@code a/b}, as
         * equality reads it. Every path, the bare {@code #} or a term at the {@code #} scheme ({@code #://h/a}, which
         * {@code test} reads no further than its scheme), meets any pattern as that pattern, the Hadamard product's one
         * ({@code Uri.Helper.hmult}), and two written forms of it meet at the lesser ({@link fURI#compareTo}), so the meet
         * commutes. A term's location is a word of letters, its host and each later hop, met as its data is: {@code +}
         * meets one at that one, a {@code +} host with no port taking the other's port, and a {@code #} host or hop
         * meets every letter after it, none too, with the root and the data that follow them, so {@code //+/a} and
         * {@code //1/a} meet at {@code //1/a}, and {@code //1//#} and {@code //1//2/a} at {@code //1//2/a}; a {@code +}
         * scheme meets any scheme at it. The machine part the first stop leads from meets label by label
         * ({@link #machines}). The data is met position by position ({@link #letterwise}): {@code +} meets a segment at
         * that segment, and always one (Marko, 2026-12-11: it has to match something), {@code #} meets any tail, the
         * empty one too ({@code a/#} meets {@code a} at {@code a}), and two other segments meet nowhere, so {@code a/+}
         * and {@code +/b} meet at {@code a/b}. A branch marker that closes a literal ({@code a/b/}, the branch b) is one
         * position more ({@link #data}), and one after a wildcard a read mode ({@link #isRead}), kept where either term
         * reads so. A query constrains ({@link #constraints}). A lone {@code #} path is every path at its location, rooted
         * or not ({@code fs:#} reaches {@code fs:///etc/hosts}), and an empty authority is none ({@code file:///a} is
         * {@code file:/a}; Marko, 2026-12-24). The rest of a term, its root, its bracket and its span, are compared
         * exactly.
         * <p>
         * WHERE THE MATCH IS NOT {@code test}'s (Marko, 2026-12-24): a location and its data are two components, and a
         * letter of one never meets a letter of the other, where {@code test} reads {@code //1/a} under {@code +/+}; a
         * {@code #} hop meets no later hop as a {@code #} segment meets the empty tail, where {@code test} asks for a hop
         * past it; a read mode holds the paths its pattern holds without it, where {@code test} reads {@code a/b/} under
         * {@code a/+/}; and a literal's query constrains as a pattern's does, where {@code test} reads none.
         * <p>
         * A dot the fold keeps ({@code ../a}) is no segment of a path, and neither is anything after a {@code #}, a
         * segment, a hop or a machine label (Marko, 2026-12-11: only a trailing slash and a query follow one, so
         * {@code /#/} and {@code /#?x=1} are patterns, and a machine's closing, so {@code ::#::} is), so a term that holds
         * either is refused, as is one that holds a template, an open span, a wildcard machine past its first stop or a
         * wildcard query key, which the meet does not take yet. The bound of two uris, their meet or their join, is
         * {@code Uri.Helper.bound}'s.
         */
        public static fURI meet(final fURI x, final fURI y) {
            final fURI first = x.resolve();
            final fURI second = y.resolve();
            final Optional<String> refused = refusal(first, second);
            if (refused.isPresent())
                throw MTronException.of("%s", refused.get());
            return met(first, second);
        }

        /**
         * The meet of two folded terms it takes ({@link #meet}, past {@link #refusal}).
         */
        private static fURI met(final fURI first, final fURI second) {
            final List<String> a = letters(first);
            final List<String> b = letters(second);
            // a read mode is no part of the paths a pattern holds, so every path and a lone # are read without it, and the
            // path met keeps it where either term reads so
            final boolean read = isRead(first) || isRead(second);
            final fURI one = unread(first).p(cInt.ONE());
            final fURI other = unread(second).p(cInt.ONE());
            final boolean every = Singleton.ALL.equals(one) || "#".equals(one.scheme());
            final boolean everyOther = Singleton.ALL.equals(other) || "#".equals(other.scheme());
            if (every || everyOther)
                return reading(every && everyOther ? (one.compareTo(other) <= 0 ? one : other) : every ? other : one, read);
            final fURI none = first.p(cInt.ZERO());
            final Optional<SortedMap<String, String>> query = constraints(first.qMap(), second.qMap());
            if (query.isEmpty() || !Objects.equals(first.poly(), second.poly()) || !Objects.equals(first.s(), second.s())
                    || !"+".equals(first.scheme()) && !"+".equals(second.scheme()) && !Objects.equals(first.scheme(), second.scheme()))
                return none;
            final String scheme = "+".equals(first.scheme()) ? second.scheme() : first.scheme();
            final Optional<List<String>> machine = machines(first.machine(), second.machine());
            // A LONE # PATH is every path at its location, rooted or not (Marko, 2026-12-24), so fs:# reaches
            // fs:///etc/hosts, as test reads it; a path written past a letter keeps its root
            final boolean lone = List.of("#").equals(one.path());
            final boolean loneOther = List.of("#").equals(other.path());
            // THE LOCATION, letter by letter: a + host with no port takes the other's port, and a # host or hop meets the
            // rest of the other term, its later hops, its root and its data. An empty authority is none (Marko,
            // 2026-12-24: "one uri"), so file:///a meets file:/a
            final List<String> location = new ArrayList<>();
            int port = first.port();
            for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
                final boolean left = i < a.size() && "#".equals(a.get(i));
                if (left || i < b.size() && "#".equals(b.get(i))) {
                    final fURI rest = left ? second : first;
                    final List<String> letters = left ? b : a;
                    if (0 < i && machine.isEmpty())
                        return none;
                    location.addAll(letters.subList(Math.min(i, letters.size()), letters.size()));
                    return located(rest, scheme, location, 0 < i ? port : rest.port(), 0 < i ? machine.get() : rest.machine(),
                                   data(rest), read, query.get());
                }
                if (i == a.size() || i == b.size())
                    return none;
                if (0 == i && null == a.get(i) && null == b.get(i))
                    location.add(null);
                else if (null == a.get(i) || null == b.get(i))
                    return none;
                else if ("+".equals(a.get(i)))
                    location.add(b.get(i));
                else if ("+".equals(b.get(i)) || a.get(i).equals(b.get(i)))
                    location.add(a.get(i));
                else
                    return none;
                if (0 == i && first.port() != second.port()) {
                    if ("+".equals(a.get(i)) && -1 == first.port())
                        port = second.port();
                    else if (!"+".equals(b.get(i)) || -1 != second.port())
                        return none;
                }
            }
            if (machine.isEmpty())
                return none;
            if (lone || loneOther) {
                final fURI rest = lone ? second : first;
                return located(rest, scheme, location, port, machine.get(), data(rest), read, query.get());
            }
            if (hopsEnd(first.path()) != hopsEnd(second.path()))
                return none;
            final Optional<List<String>> data = letterwise(data(first), data(second));
            return data.isEmpty() ? none : located(first, scheme, location, port, machine.get(), data.get(), read, query.get());
        }

        /**
         * WHAT A MEET DOES NOT TAKE YET, named ({@link #meet}), in either of two folded terms: a dot the fold keeps, a
         * letter after a # (a segment, a hop, or a machine label other than a machine's closing), a template, an open
         * span, a wildcard machine past the first stop or a wildcard query key. {@link fURI#generalizes} reads such a
         * term by the literal matcher instead.
         */
        static Optional<String> refusal(final fURI first, final fURI second) {
            final List<String> u = positions(first);
            final List<String> v = positions(second);
            final List<String> a = letters(first);
            final List<String> b = letters(second);
            final Function<List<String>, List<String>> unclosed = machine -> 1 < machine.size() && machine.getLast().isEmpty()
                    ? machine.subList(0, machine.size() - 1) : machine;
            if (first.hasDotSegments() || second.hasDotSegments()
                    || Stream.of(u, v, unclosed.apply(first.machine()), unclosed.apply(second.machine()))
                    .anyMatch(word -> word.contains("#") && word.indexOf("#") != word.size() - 1)
                    || a.contains("#") && (a.indexOf("#") != a.size() - 1 || !u.isEmpty())
                    || b.contains("#") && (b.indexOf("#") != b.size() - 1 || !v.isEmpty()))
                return Optional.of(String.format("a meet compares paths, and %s or %s holds a dot or a segment after a #",
                                                 first, second));
            for (final fURI term : List.of(first, second)) {
                if (term.hasTemplates())
                    return Optional.of(String.format("a meet does not take a template yet: %s", term));
                if (term.path().stream().anyMatch(Singleton::openSpan))
                    return Optional.of(String.format("a meet does not take an open span yet: %s", term));
                if (term.splitByAuthority().stream().skip(1).anyMatch(stop -> stop.machine().stream().anyMatch(fURI::isPattern)))
                    return Optional.of(String.format("a meet does not take a wildcard machine past the first stop yet: %s", term));
                if (term.qMap().keySet().stream().anyMatch(fURI::isPattern))
                    return Optional.of(String.format("a meet does not take a wildcard query key yet: %s", term));
            }
            return Optional.empty();
        }

        /**
         * A term without its read mode ({@link #isRead}), denoting the paths it holds alone ({@link fURI#generalizes}).
         */
        static fURI unread(final fURI term) {
            return isRead(term) ? term.asNode() : term;
        }

        /**
         * WHETHER THE GENERAL URI GENERALIZES THE SPECIFIC ONE ({@link fURI#generalizes}): a datum by test, two patterns
         * by the meet's order on their terms, their points and brackets as test reads them, and a term the meet does not
         * take by the literal matcher.
         */
        static boolean generalizes(final fURI general, final fURI specific) {
            if (!specific.hasPattern())
                return specific.test(general);
            if (general.hasBranches() || specific.hasBranches()) {
                final List<fURI> terms = general.branches().toList();
                final List<fURI> held = specific.branches().toList();
                if (1 < terms.size() || 1 < held.size())
                    return held.stream().allMatch(term -> terms.stream().anyMatch(each -> generalizes(each, term)));
            }
            if (specific.p().isZero() && general.p().isZero())
                return true;
            if (!specific.p().within(general.p()))
                return false;
            if (specific.p().isZero())
                return true;
            if (!accepts(specific.poly(), general.poly()))
                return false;
            final fURI paths = unread(general.polyLess().s(null).resolve());
            final fURI under = unread(specific.polyLess().s(null).resolve());
            if (refusal(paths, under).isEmpty())
                return under.p(cInt.ONE()).equals(met(paths, under));
            if (!specific.matches(general))
                return false;
            if (("+".equals(general.scheme()) && "#".equals(specific.scheme())) || ("+".equals(general.host()) && "#".equals(specific.host())))
                return false;
            final List<String> machine = general.machine();
            final List<String> path = general.path();
            for (int i = 0; i < machine.size() && i < specific.machine().size() && !"#".equals(machine.get(i)); i++)
                if ("+".equals(machine.get(i)) && "#".equals(specific.machine().get(i)))
                    return false;
            for (int i = 0; i < path.size() && i < specific.path().size() && !"#".equals(path.get(i)); i++)
                if ("+".equals(path.get(i)) && "#".equals(specific.path().get(i)))
                    return false;
            return true;
        }

        /**
         * TWO WORDS MET LETTER BY LETTER ({@link #meet}), two terms' data or the labels of two machine parts: {@code +}
         * meets one letter at that letter, {@code #} every letter after it, none too, and two other letters, or two words
         * of two lengths, meet nowhere.
         */
        private static Optional<List<String>> letterwise(final List<String> first, final List<String> second) {
            final List<String> met = new ArrayList<>();
            for (int i = 0; ; i++) {
                if (i < first.size() && "#".equals(first.get(i))) {
                    met.addAll(second.subList(i, second.size()));
                    return Optional.of(met);
                }
                if (i < second.size() && "#".equals(second.get(i))) {
                    met.addAll(first.subList(i, first.size()));
                    return Optional.of(met);
                }
                if (i == first.size() || i == second.size())
                    return first.size() == second.size() ? Optional.of(met) : Optional.empty();
                if ("+".equals(first.get(i)))
                    met.add(second.get(i));
                else if ("+".equals(second.get(i)) || first.get(i).equals(second.get(i)))
                    met.add(first.get(i));
                else
                    return Optional.empty();
            }
        }

        /**
         * THE MACHINE PARTS TWO FIRST STOPS LEAD FROM, MET (Marko, 2026-12-24) as {@code test} matches them, label by
         * label ({@link #letterwise}), a machine's closing a label among them: {@code ::+:::a} and {@code ::m:::a} meet
         * at {@code ::m:::a}. A term with none is the root's where the other hangs a pattern from the root (ruling 9:
         * {@code /x} is under {@code ::#/x}), and keeps its own written form where the root is all the two share; two
         * literal machine parts meet where they are one.
         */
        private static Optional<List<String>> machines(final List<String> first, final List<String> second) {
            final boolean rooted = first.isEmpty() != second.isEmpty() && Stream.of(first, second).anyMatch(machine ->
                    !machine.isEmpty() && machine.getFirst().isEmpty() && machine.stream().anyMatch(fURI::isPattern));
            final Optional<List<String>> met = letterwise(rooted && first.isEmpty() ? List.of("") : first,
                                                          rooted && second.isEmpty() ? List.of("") : second);
            return rooted ? met.map(machine -> List.of("").equals(machine) ? List.of() : machine) : met;
        }

        /**
         * TWO QUERIES MET AS CONSTRAINTS (Marko, 2026-12-24: {@code test}'s rule, everywhere): the query a term names
         * constrains the paths it holds, and a key it does not name is free. So a key either names is kept, and a key
         * both name meets at its value, {@code +} or none being any value and two other values meeting nowhere:
         * {@code a/b?x=1} meets {@code a/+} at {@code a/b?x=1}, {@code a/+?x=1} meets {@code +/b?y=2} at
         * {@code a/b?x=1&y=2}, and {@code a?x=1} meets {@code a?x=2} nowhere.
         */
        private static Optional<SortedMap<String, String>> constraints(final Map<String, String> first,
                                                                     final Map<String, String> second) {
            final Predicate<String> any = value -> value.isEmpty() || "+".equals(value);
            final SortedMap<String, String> query = AbstractfURI.mutableQ(first);
            for (final Map.Entry<String, String> constraint : second.entrySet()) {
                final String key = constraint.getKey();
                final String value = constraint.getValue();
                if (!query.containsKey(key) || any.test(query.get(key)) && (!any.test(value) || "+".equals(value)))
                    query.put(key, value);
                else if (!any.test(value) && !query.get(key).equals(value))
                    return Optional.empty();
            }
            return Optional.of(query);
        }

        /**
         * A READ MODE (Marko, 2026-12-24: {@code *a/#} reads the data at each address, {@code *a/#/} its relations): a
         * branch marker after a trailing wildcard, of the data or, past none, of the hops ({@code //1//#/}). It changes
         * how a path is read, never which paths a pattern holds ({@link #meet}).
         */
        private static boolean isRead(final fURI term) {
            return isMarked(term.path()) && fURI.isPattern(last(term));
        }

        /**
         * A term in the read mode where either term met reads so ({@link #isRead}), written where it still ends at a
         * wildcard, as after a literal a marker names its branch, as {@link #located} writes it.
         */
        private static fURI reading(final fURI term, final boolean read) {
            if (!read || isMarked(term.path()) || !fURI.isPattern(last(term)))
                return term;
            final List<String> marked = new ArrayList<>(term.path());
            marked.add("");
            return term.path(marked);
        }

        /**
         * The letter a term ends at: its last position, else, past no data, its last hop, else none ({@link #isRead}).
         */
        private static String last(final fURI term) {
            final List<String> path = term.path();
            final List<String> data = positions(term);
            return !data.isEmpty() ? data.getLast() : 1 < hopsEnd(path) ? path.get(hopsEnd(path) - 1) : "";
        }

        /**
         * A TERM'S DATA AS A MEET READS IT ({@link #meet}): its positions, and a branch marker that closes a literal as
         * one position more, the empty segment, which {@code +} meets and {@code #} covers as {@code test} reads it
         * ({@code a/b/} is a, b and the marker); a marker after a wildcard is a read mode ({@link #isRead}), no position.
         */
        private static List<String> data(final fURI term) {
            final List<String> positions = positions(term);
            if (!isMarked(term.path()) || isRead(term))
                return positions;
            final List<String> data = new ArrayList<>(positions);
            data.add("");
            return data;
        }

        /**
         * A TERM'S LOCATION AS LETTERS ({@link #meet}): its host, none where it names none, and then each later hop, its
         * machine part with it ({@code //0//1::b::/x} is {@code 0} and {@code 1::b::}). The port rides beside the host.
         */
        private static List<String> letters(final fURI term) {
            final List<String> path = term.path();
            final List<String> letters = new ArrayList<>();
            letters.add(term.hasHost() ? term.host() : null);
            for (int at = 2; at < hopsEnd(path); at += 2)
                letters.add(path.get(at));
            return letters;
        }

        /**
         * A term with the scheme, the location, the port, the machine part, the data and the query given ({@link #meet}),
         * at point one, with the root, the bracket and the span of the term given. A read mode is written after the data,
         * or past none after the hops, only where the path still ends at a wildcard, as after a literal a marker names its
         * branch.
         */
        private static fURI located(final fURI term, final String scheme, final List<String> location, final int port,
                                    final List<String> machine, final List<String> data, final boolean read,
                                    final Map<String, String> query) {
            final List<String> path = new ArrayList<>();
            if (0 < hopsEnd(term.path()))
                path.add("");
            for (final String hop : location.subList(1, location.size())) {
                path.add("");
                path.add(hop);
            }
            path.addAll(data);
            if (read && fURI.isPattern(!data.isEmpty() ? data.getLast() : 1 < location.size() ? location.getLast() : ""))
                path.add("");
            final String host = location.getFirst();
            final fURI written = fURI.of(term.s(), scheme, term.host(), term.port(), machine, path, cInt.ONE(),
                                         term.poly(), query, term.templates());
            return null == host ? written : written.authority(-1 == port ? host : host + ":" + port);
        }

        /**
         * TWO TERMS SHUFFLED (Marko, 2026-12-11): every interleaving of their data, each keeping the order of its own
         * segments, at ONE PLACE ({@link #place}): a term whose place is bare, the empty uri's, takes the other's, and two
         * places interleave nothing. The root, which is no part of a place, is kept if either term has one, and so is the
         * branch marker, even past no data, while the point is theirs multiplied. Each word is written from the term whose
         * place it takes, so a variable under a machine stays relative ({@code //1:::a}) unless the root is kept. A dot
         * left after folding ({@code ../b}) is no letter of a word, and is refused, as is a shuffle of more than 2^20
         * words. TWO ROUTES WITH NO DATA INTERLEAVE THEIR HOPS (Marko, 2026-12-23), each word the last component its
         * term defines ({@link Word}), at one place, the rest of a route (its scheme, its query and a machine it leads
         * from), a route's own root kept if either has one, while a term at no place and with no word ({@code <>},
         * {@code /}) takes the route's, its lone root following no hop: {@code //a} with {@code //b} is
         * {@code //a//b + //b//a}. A route and a term with data are
         * two components, so they interleave nothing, as the ring's associativity requires: {@code //a} with itself is
         * {@code //a//a} twice, so {@code //a} with {@code //a/b} can be no term. The shuffle of two uris, its sums and
         * its zero, is {@code Uri.Helper.shuffle}'s.
         */
        public static Stream<fURI> shuffle(final fURI first, final fURI second) {
            if (first.hasDotSegments() || second.hasDotSegments())
                throw MTronException.of("a shuffle interleaves words, and a dot left after folding (%s, %s) is no letter",
                                        first, second);
            final Word u = Word.of(first, false);
            final Word v = Word.of(second, false);
            // a route's hops interleave with another route's, or with a term at no place and with no word (<>, /)
            final boolean routes = "//".equals(u.component()) || "//".equals(v.component());
            if (routes && Stream.of(u, v).anyMatch(word -> !"//".equals(word.component()) &&
                    (!word.letters().isEmpty() || !place(f("")).equals(place(word.term())))))
                return Stream.empty();
            final Function<fURI, fURI> placed = routes ? Helper::routePlace : Helper::place;
            final fURI here = placed.apply(first);
            final fURI there = placed.apply(second);
            final fURI bare = placed.apply(f(""));
            final fURI supplier = here.equals(there) || bare.equals(there) ? first : bare.equals(here) ? second : null;
            if (null == supplier)
                return Stream.empty();
            final cInt point = first.p().mult(second.p());
            final List<List<String>> words = new ArrayList<>();
            IteratorUtil.interleave(u.letters(), v.letters(), words::add);
            if (routes) {
                // a route's own root is kept, never a lone root's: //a/ reads //a, so a root that followed no later hop
                // would be lost to some groupings and kept by others
                final boolean rooted = Stream.of(u, v)
                        .anyMatch(word -> "//".equals(word.component()) && isMarked(word.term().path()));
                return words.stream().map(word -> routed(supplier, word, rooted).p(point));
            }
            final List<String> path = supplier.path();
            final List<String> location = new ArrayList<>(path.subList(0, hopsEnd(path)));
            if (location.isEmpty() && Stream.of(first, second)
                    .anyMatch(term -> !term.path().isEmpty() && term.path().getFirst().isEmpty()))
                location.add("");
            final boolean marked = isMarked(first.path()) || isMarked(second.path());
            return words.stream().map(word -> {
                final List<String> written = new ArrayList<>(location);
                written.addAll(word);
                if (marked)
                    written.add("");
                return supplier.path(written).p(point);
            });
        }

        /**
         * A term's place, what two terms share for their data to interleave: its location (the scheme, the authority,
         * the hops and the machine), its query, its bracket and its span, at point one. Its data, its branch marker and a
         * lone root are no part of it, so a rooted and an unrooted term at one location meet.
         */
        private static fURI place(final fURI term) {
            final List<String> path = term.path();
            final int hops = hopsEnd(path);
            return term.path(1 == hops ? List.of() : path.subList(0, hops)).p(cInt.ONE());
        }

        /**
         * A route's place, what two routes share for their hops to interleave: its scheme, its query, its bracket, its
         * span and what it leads from without a host, an empty authority or a machine part, at point one. Its hops and
         * its root are no part of it.
         */
        private static fURI routePlace(final fURI route) {
            return fURI.of(route.s(), route.scheme(), route.hasHost() ? null : route.host(), -1,
                           route.hasHost() ? List.of() : route.machine(), List.of(), cInt.ONE(), route.poly(),
                           route.qMap(), route.templates());
        }

        /**
         * A path closed by a branch's trailing marker ({@code a/b/}): an empty last segment past its location.
         */
        private static boolean isMarked(final List<String> path) {
            return path.size() > hopsEnd(path) && path.getLast().isEmpty();
        }

        /**
         * A machine part as written: the anchor, then {@code ::} before each label ({@code ::a::b}, {@code ~::c}, the root
         * alone {@code ::}), the closing {@code ::} of a machine an empty last label ({@code ::a::}), and nothing for none.
         */
        public static String machineText(final List<String> machine) {
            return machine.isEmpty() ? "" :
                    machine.getFirst() + "::" + String.join("::", machine.subList(1, machine.size()));
        }

        /**
         * THE MACHINE PART'S RULE (docs/design/furi-location-data.md), checked where every fURI is built: none is the
         * empty list, and any other names its anchor first, the host's root {@code ""} or here {@code "~"}, then one label
         * per step below it, none crossing into another context (no {@code /} and no {@code :}). A brace label is a sum of
         * labels ({@code ::a::{b,c}}), whole or not at all. A MACHINE CLOSES WITH {@code ::} (ruling 11): an empty last
         * label is that closing ({@code ::a::} is machine a), the anchor alone is a machine already ({@code ::},
         * {@code ~::}), and a label left unclosed is a part, a component ({@code ::a::proc}); no other label is
         * empty. A variable hangs from a machine ({@code ::a:::c}), never from a part. Here hangs from no host, a scheme
         * with no authority names data ({@code fs:README}), and an empty authority has no text a machine part could
         * follow ({@code file://::a} reads no host), so none of them takes a machine part. A bare root before data is
         * unlocated: after a host it is that host's root (Marko, 2026-12-04: {@code //0::} is {@code //0}), and with none
         * it is this host's, whose data is the unlocated data (ruling 9: {@code ::/x} is {@code /x}), unless relative data
         * hangs from it ({@code //0:::c}, the root's variable, as {@code //0:c} reads a port).
         */
        static List<String> machine(final List<String> machine, final String scheme, final String host,
                                    final List<String> path) {
            if (null == machine || machine.isEmpty()) return List.of();
            final String anchor = machine.getFirst();
            if (!anchor.isEmpty() && !"~".equals(anchor))
                throw MTronException.of("a machine part hangs from the root (::) or from here (~::), not from %s",
                                        anchor);
            if ((null != host && (!anchor.isEmpty() || host.isEmpty())) || (null != scheme && null == host))
                throw MTronException.of("%s takes no machine part %s",
                                        null == host ? "a scheme with no authority" : host.isEmpty() ? "an empty authority" : "a host",
                                        machine);
            // an empty label is a closing, so it ends a machine part and follows a label: the anchor alone is a machine
            // already, and ["",""] would print as :: and be no ::
            for (int i = 1; i < machine.size(); i++) {
                final String label = machine.get(i);
                if (label.isEmpty() ? (1 == i || i < machine.size() - 1) :
                        (label.indexOf('/') >= 0 || label.indexOf(':') >= 0 || (label.indexOf('{') >= 0 &&
                                ('{' != label.charAt(0) || '}' != label.charAt(label.length() - 1)))))
                    throw MTronException.of("'%s' is no machine label: a label is a name, or a sum of names in braces",
                                            label);
            }
            final boolean relative = null != path && !path.isEmpty() && !path.getFirst().isEmpty();
            if (relative && 1 < machine.size() && !machine.getLast().isEmpty() && !"..".equals(machine.getLast()))
                throw MTronException.of("the part %s keeps no variable: a variable hangs from a machine (%s::)",
                                        machineText(machine), machineText(machine));
            // with no host, a hop that follows the bare root connects from this host's root (:://1/x), which //1/x, a
            // first host, does not say: the root stays written
            final boolean hop =
                    null == host && null != path && 1 < path.size() && path.get(0).isEmpty() && path.get(1).isEmpty();
            if (1 == machine.size() && anchor.isEmpty() && !relative && !hop &&
                    (null != host || (null != path && !path.isEmpty()))) return List.of();
            return List.copyOf(machine);
        }

        /**
         * Renders the fURI whose poly was rejected, so the diagnostic can name it even from the component-level
         * construction funnel ({@link fURI#of(cInt, String, String, int, List, List, C, List, Map, List)}), which no longer holds
         * the original text. Only called on the failure path.
         */
        private static String polyFuri(final String scheme, final String host, final int port, final List<String> path,
                                       final List<String> poly, final C<?, ?> coefficient, final Map<String, String> query) {
            final StringBuilder sb = new StringBuilder();
            if (null != scheme) sb.append(scheme).append(':');
            if (null != host) {
                sb.append("//").append(host);
                if (port >= 0) sb.append(':').append(port);
            }
            final String pathText = null == path ? "" : String.join("/", path);
            if (!pathText.isEmpty()) {
                if ((null != host || null != scheme) && !pathText.startsWith("/")) sb.append('/');
                sb.append(pathText);
            }
            if (null != poly && !poly.isEmpty()) sb.append('[').append(String.join(",", poly)).append(']');
            if (null != coefficient && !coefficient.isOne()) sb.append('{').append(coefficient).append('}');
            if (null != query && !query.isEmpty()) {
                sb.append('?');
                boolean first = true;
                for (final Map.Entry<String, String> kv : query.entrySet()) {
                    if (!first) sb.append('&');
                    first = false;
                    sb.append(kv.getKey()).append('=').append(kv.getValue());
                }
            }
            return sb.toString();
        }

        /**
         * Whether the poly region of an otherwise-unparseable fURI text nests a second {@code [ }. The strict grammar
         * ({@code [^]]+} for the poly) cannot capture a closed nested list, so the only route to the same diagnostic
         * is to look at the raw text when {@code FURI_PATTERN} has already failed. Query values ({@code ?args=[…]}),
         * template bodies ({@code $&#123;…&#125;}) and an RFC 3986 IP-literal host ({@code //[::1]}) are not poly
         * regions and are skipped; this runs only after the pattern failed, so it can never change a successful parse.
         */
        static boolean nestedPolyBracket(final String furi) {
            final int query = topLevel(furi, '?');
            final int limit = query < 0 ? furi.length() : query;
            final int open = polyOpen(furi, limit);
            if (open < 0) return false;
            int depth = 0;
            for (int i = open; i < limit; i++) {
                final char ch = furi.charAt(i);
                if ('[' == ch) {
                    if (++depth > 1) return true;
                } else if (']' == ch && 0 == --depth) return false;
            }
            return false;
        }

        private static int topLevel(final String text, final char target) {
            int template = 0;
            for (int i = 0; i < text.length(); i++) {
                final char ch = text.charAt(i);
                if ('$' == ch && i + 1 < text.length() && '{' == text.charAt(i + 1)) {
                    template++;
                    i++;
                } else if ('}' == ch && template > 0) template--;
                else if (target == ch && 0 == template) return i;
            }
            return -1;
        }

        private static int polyOpen(final String text, final int limit) {
            int template = 0;
            for (int i = 0; i < limit; i++) {
                final char ch = text.charAt(i);
                if ('$' == ch && i + 1 < limit && '{' == text.charAt(i + 1)) {
                    template++;
                    i++;
                } else if ('}' == ch && template > 0) template--;
                else if ('[' == ch && 0 == template) {
                    // an IP-literal host is `//[...]`, where no poly can stand
                    if (i >= 2 && '/' == text.charAt(i - 1) && '/' == text.charAt(i - 2)) continue;
                    return i;
                }
            }
            return -1;
        }

        /**
         * Renders argument types as the lst-valued query text the {@code args} component stores: one uri text per
         * element, comma separated inside the brackets lst notation uses ({@code [int,rec]}). Never called with an
         * empty list — the component is omitted rather than written empty — but an empty list would render
         * {@code []}, which {@link #args(String)} reads back as no arguments either.
         */
        static String argsString(final List<fURI> args) {
            return args.stream().map(fURI::toString).collect(Collectors.joining(",", "[", "]"));
        }

        /**
         * Reads the {@code args} query value back into argument types. Absent (null), empty and {@code []} all
         * answer an empty list, so they are indistinguishable to a caller. The body splits on TOP-LEVEL commas
         * only: a coefficient ({@code A{2,3}}), a nested branch, or a type with brackets keeps its own commas. This does not
         * wait on a {@code isa.m} lst parse. An element is read by {@link Singleton#f(String)}, the same string
         * route every other query component takes.
         */
        static List<fURI> args(final String value) {
            if (null == value) return List.of();
            String body = value.trim();
            if (body.startsWith("[") && body.endsWith("]")) body = body.substring(1, body.length() - 1);
            if (body.isBlank()) return List.of();
            final List<fURI> args = new ArrayList<>();
            int depth = 0;
            int start = 0;
            for (int i = 0; i < body.length(); i++) {
                final char ch = body.charAt(i);
                if ('{' == ch || '[' == ch) depth++;
                else if ('}' == ch || ']' == ch) depth = Math.max(0, depth - 1);
                else if (',' == ch && 0 == depth) {
                    args.add(Singleton.f(body.substring(start, i).trim()));
                    start = i + 1;
                }
            }
            args.add(Singleton.f(body.substring(start).trim()));
            return List.copyOf(args);
        }

        /**
         * THE BRANCH ALGEBRA. A uri writes a formal sum of terms: a branch {@code {x,y}} is a parenthesized sum, the
         * empty uri is the identity of {@code /}, and a zero point drops a term. Every term carries a POINT, its
         * multiplicity: the uri's coefficient times the points written inside it. A branch element leads with its
         * point ({@code {{2}b,c}}), and mid-path a coefficient before an atom is a point too ({@code {0}a/b}); any other
         * coefficient is the uri's own span or coefficient, left to the parser. A path-level branch expands to paths
         * under this uri's other components; a root branch expands to whole uris, whose own components win.
         */
        static List<fURI> branches(final fURI furi) {
            return branches(furi, false);
        }

        private static List<fURI> branches(final fURI furi, final boolean valueSyntax) {
            if (!furi.hasBranches()) return List.of(furi);
            // A HOST BRANCH IS A SUM OF NAMES (Marko, 2026-11-26): //{ginger,chibi}/a is //ginger/a + //chibi/a. A host
            // holds no coefficient, so a numeric brace is names too ({0,1}, the names a spawn gives), never the range a
            // path reads it as. Each name leads with its point, and each term's own branches expand in turn
            final String host = furi.host();
            if (null != host && 1 < host.length() && '{' == host.charAt(0) && '}' == host.charAt(host.length() - 1)) {
                final List<fURI> terms = new ArrayList<>();
                for (final String element : Singleton.splitBranchElements(host.substring(1, host.length() - 1))) {
                    final int end = leadingCoefficient(element);
                    final cInt point = -1 == end ? cInt.ONE() : cInt.of(element.substring(1, end));
                    terms.addAll(branches(furi.host(element.substring(end + 1)).p(furi.p().mult(point)), valueSyntax));
                }
                return terms;
            }
            // A MACHINE BRANCH IS A SUM OF LABELS, as a host branch is of names: ::a::{b,c} is ::a::b + ::a::c, and a
            // brace after :: is labels, never a coefficient (::{0,1} is ::0 + ::1), save one whole number last, after a
            // closing, with nothing after it: the location's point, which the parse has already taken (::a::{2})
            final List<String> machine = furi.machine();
            for (int i = 1; i < machine.size(); i++) {
                if (machine.get(i).isEmpty() || '{' != machine.get(i).charAt(0)) continue;
                final List<fURI> terms = new ArrayList<>();
                for (final String element : Singleton.splitBranchElements(
                        machine.get(i).substring(1, machine.get(i).length() - 1))) {
                    final int end = leadingCoefficient(element);
                    final List<String> labels = new ArrayList<>(machine);
                    labels.set(i, element.substring(end + 1));
                    terms.addAll(branches(furi.machine(labels)
                                                  .p(furi.p().mult(-1 == end ? cInt.ONE() : cInt.of(element.substring(1, end)))), valueSyntax));
                }
                return terms;
            }
            final List<fURI> branches = new ArrayList<>();
            // A TERM IS A PATH OF THIS URI, under its own scheme and location: a branch past a route's first host keeps
            // the hosts before it (//east//{1,2}/x is //east//1/x + //east//2/x, where read alone //1/x would name
            // host 1 as the reader does), a variable keeps its colon (//h::a:::{b,c} is //h::a:::b + //h::a:::c), and a
            // member that holds a crossroads is read again in place, so it folds as its dots do (//a::b::/c/{d//.//e,f}
            // is //a//e::b::/c/d + //a::b::/c/f). A uri with no scheme and no location reads each term alone, so a root
            // branch sums whole uris
            final String text = furi.pathString();
            final boolean alone = null == furi.scheme() && null == furi.host() && !furi.hasMachine();
            for (final Tuple.Pair<String, cInt> term : expand(text, text.startsWith("//"))) {
                if (alone) {
                    final fURI element = valueSyntax || Singleton.containsOpenSpan(term.get0()) ?
                            Singleton.valueOf(term.get0()) : Singleton.f(term.get0());
                    final fURI whole = fURI.of(element.s().isOne() ? furi.s() : element.s(),
                                               null == element.scheme() ? furi.scheme() : element.scheme(),
                                               null == element.host() ? furi.host() : element.host(),
                                               -1 == element.port() ? furi.port() : element.port(),
                                               !element.hasMachine() ? furi.machine() : element.machine(), element.path(),
                                               furi.p().mult(term.get1()).mult(element.p()),
                                               element.poly().isEmpty() ? furi.poly() : element.poly(),
                                               element.qMap().isEmpty() ? furi.qMap() : element.qMap(), furi.templates());
                    // a member that names a branch of hosts is a sum of its own, a numeric one too, which the text keeps
                    // whole as it reads like a coefficient there ({//{0,1}//2,//3}/x holds //0//2/x and //1//2/x)
                    if (null != whole.host() && 0 <= whole.host().indexOf('{'))
                        branches.addAll(branches(whole, valueSyntax));
                    else branches.add(whole);
                } else {
                    final fURI placed = furi.path(Singleton.pathOf(term.get0())).p(furi.p().mult(term.get1()));
                    branches.add(term.get0().contains("//.") || term.get0().contains("::.") ?
                                         (valueSyntax ? Singleton.valueOf(placed.valueString()) : Singleton.f(placed.toString())) :
                                         valueSyntax ? Singleton.segmentCoefficients(placed) : placed);
                }
            }
            return branches;
        }

        /**
         * Fold the written factors of a uri without enumerating their product. A query and bracketed data stay
         * literal. A numeric pair names alternatives in a host or machine label but can be a coefficient in a path.
         */
        public static <T> T foldBranches(final String text, final Function<String, T> literal,
                                         final Function<List<T>, T> sum, final Function<List<T>, T> product) {
            final List<T> factors = new ArrayList<>();
            int start = 0;
            int square = 0;
            for (int i = 0; i < text.length(); i++) {
                final char ch = text.charAt(i);
                if ('[' == ch) square++;
                else if (']' == ch) square--;
                else if (0 != square) continue;
                else if ('?' == ch) break;
                else if ('{' == ch) {
                    final int end = closingBrace(text, i);
                    if (end < 0) break;
                    final String body = text.substring(i + 1, end);
                    // A third colon starts a relative path. Only a route can introduce another host or machine.
                    final boolean names = (text.startsWith("//", i - 2) ||
                            (text.startsWith("::", i - 2) && !text.startsWith(":::", i - 3)))
                            && (end + 1 == text.length() || "/:?[{".indexOf(text.charAt(end + 1)) >= 0)
                            && Singleton.HOP_RUN_PATTERN.matcher(text).region(0, i).matches();
                    if ((0 == i || '$' != text.charAt(i - 1)) &&
                            (names || !Singleton.COEFFICIENT_BODY_PATTERN.matcher(body).matches())) {
                        final List<String> terms = Singleton.splitBranchElements(body);
                        if (terms.size() > 1) {
                            if (start < i) factors.add(literal.apply(text.substring(start, i)));
                            factors.add(sum.apply(terms.stream().map(term -> foldBranches(term, literal, sum, product)).toList()));
                            start = end + 1;
                        }
                    }
                    i = end;
                }
            }
            if (factors.isEmpty()) return literal.apply(text);
            if (start < text.length()) factors.add(literal.apply(text.substring(start)));
            return product.apply(factors);
        }

        /**
         * Expands the first branch of a text, and recursively the rest, into every text it writes with that text's
         * point: the text before the branch, then each element, then each expansion of the text after it. A poly and
         * a query are literal. {@code hops} says the text opens in a route's later hops (a path that starts with
         * {@code //}), where a brace that is a whole host name names hosts.
         */
        private static List<Tuple.Pair<String, cInt>> expand(final String text, final boolean hops) {
            int open = -1;
            int close = -1;
            int depth = 0;
            int square = 0;
            for (int i = 0; i < text.length() && -1 == close; i++) {
                final char ch = text.charAt(i);
                if ('[' == ch) square++;
                else if (']' == ch) square--;
                else if (0 != square) continue;
                else if ('?' == ch && 0 == depth) break;
                else if ('{' == ch) {
                    if (0 == depth) open = i;
                    depth++;
                } else if ('}' == ch && 0 == --depth) close = i;
            }
            if (-1 == close) return List.of(Tuple.Pair.with(text, cInt.ONE()));
            final String head = text.substring(0, open);
            final String body = text.substring(open + 1, close);
            // A BRACE THAT IS A WHOLE LATER HOST NAMES HOSTS, a numeric one too (//east//{1,2}), as a first host's
            // brace does and as a host holds no coefficient. Only the route's own hops count: once the data starts a //
            // is data (ruling 6), and there a coefficient before an atom is still a point (/a//{2}b is /a//b, point 2)
            final boolean run = hops && Singleton.HOP_RUN_PATTERN.matcher(head).matches();
            final boolean names = run && head.endsWith("//") &&
                    (close + 1 == text.length() || "/:?[{".indexOf(text.charAt(close + 1)) >= 0);
            final List<Tuple.Pair<String, cInt>> tails = expand(text.substring(close + 1), run);
            final List<Tuple.Pair<String, cInt>> expanded = new ArrayList<>();
            if (Singleton.COEFFICIENT_BODY_PATTERN.matcher(body).matches() && !names) {
                // a coefficient that opens a location is its span, as a uri is written ({s}::a::{p}): a sum's element
                // {1}{-1}:: is the anti-machine at the point 1, never the root at the point -1
                final boolean point = close + 1 < text.length() && "/{},?[]&".indexOf(text.charAt(close + 1)) < 0 &&
                        !(0 == open && (text.startsWith("::", close + 1) || text.startsWith("~::", close + 1)));
                for (final Tuple.Pair<String, cInt> tail : tails)
                    expanded.add(point ? Tuple.Pair.with(head + tail.get0(), cInt.of(body).mult(tail.get1())) :
                                         Tuple.Pair.with(head + '{' + body + '}' + tail.get0(), tail.get1()));
                return expanded;
            }
            for (final String element : Singleton.splitBranchElements(body)) {
                final int end = leadingCoefficient(element);
                final cInt point = -1 == end ? cInt.ONE() : cInt.of(element.substring(1, end));
                for (final Tuple.Pair<String, cInt> alternative : expand(element.substring(end + 1), false))
                    for (final Tuple.Pair<String, cInt> tail : tails)
                        expanded.add(Tuple.Pair.with(head + alternative.get0() + tail.get0(),
                                                     point.mult(alternative.get1()).mult(tail.get1())));
            }
            return expanded;
        }

        /**
         * THE POWER OF A PATH (Marko, 2026-11-24), the one algorithm behind a uri's span ({@code <w>{n}}, realized where
         * the uri is made) and {@code pow(n)}, its run-time written form: n copies of the path concatenated, the unit {@code <>}
         * at zero, and a negative n the converse taken n times. The converse reverses the path alone and reads its
         * value, not its written form: each term of the uri's branches, its dot segments folded ({@code a/x/../b/c}
         * reverses as {@code a/b/c} does, and so does a branch's {@code {x/../b,c}}), reversed, and the terms summed
         * again ({@code <a/{b/c,d}>{-1}} is {@code {c/b,d}/a}). A scheme and a location stay where they are, so a uri
         * with an authority keeps its root in front ({@code http://m.com/a/b/c} and {@code http://m.com/c/b/a} are each
         * other's converse, as are {@code file:///a/b/c} and {@code file:///c/b/a}, whose authority is empty), and so does
         * a machine, a sub-authority ({@code ::a::b::/x/y} and {@code ::a::b::/y/x}), and a route, whose hops and their
         * machine parts stay as they are while its data reverses ({@code //a//b/x/y} and {@code //a//b/y/x}; a route with
         * no data is its own converse). A path with no location moves its root to the far end ({@code /a/b/c} is
         * {@code c/b/a/}). A parent step the fold keeps in the data ({@code ../a}) has no converse, as it does not name
         * the step it undoes. The
         * converse is no inverse: {@code <a/b>} followed by {@code <a/b>{-1}} is {@code a/b/b/a}. The copies are joined
         * by the product of paths ({@link fURI#mult(fURI)}), as written. The first power is the path as written, as a
         * bracketed uri is its own first power ({@code mParser.m_uri}). The uri ring's zero ({@link Uri#ZERO}) is every
         * other power of itself but the zeroth, and a hole a sum holds as a term adds nothing to the path raised
         * ({@link Uri.Helper#withoutHoles}).
         */
        public static fURI power(final fURI path, final long n) {
            if (0 == n) return Singleton.f("");
            if (1 == n) return path;
            if (Long.MIN_VALUE == n)
                throw MTronException.of("%s has no power at %s: the span has no positive counterpart", path, n);
            final fURI operand = Uri.Helper.withoutHoles(path);
            if (Uri.Helper.isHole(operand)) return operand;
            final fURI base = n > 0 ? operand : sum(operand.resolve().branches().map(fURI::resolve).map(term -> {
                final List<String> written = term.path();
                final int hops = hopsEnd(written);
                if (written.subList(hops, written.size()).contains(".."))
                    throw MTronException.of("%s has no converse: its parent step (..) does not name the step it undoes",
                                            term);
                if (null == term.host() && !term.hasMachine() && hops < 2) return term.path(written.reversed());
                // a location keeps its hops and its data's root in front, and the data's own letters reverse between
                // them and a trailing marker
                final boolean marker = hops < written.size() && written.getLast().isEmpty();
                final List<String> letters = written.subList(hops, written.size() - (marker ? 1 : 0));
                if (letters.size() < 2) return term;
                final List<String> converse = new ArrayList<>(written.subList(0, hops));
                converse.addAll(letters.reversed());
                if (marker) converse.add("");
                return term.path(converse);
            }));
            return LongStream.range(1, Math.abs(n)).mapToObj(i -> base).reduce(base, fURI::mult);
        }

        /**
         * WHETHER A URI WRITES A SUM that equality compares by its normal form (Marko, 2026-12-11, reversing his
         * 2026-11-08 "two written forms of one sum are two uris until resolve()"): two written forms of one sum are one uri, as
         * two written forms of one dotted path are ({@code a/b/..} is {@code a}), while each keeps its written form. A uri writes
         * a sum when it holds a branch of names or data ({@code {a,b}}, {@code //{a,b}}) and
         * <ul>
         *   <li>no dot in its data or its machine labels, a member {@code ..} included ({@code a/{b,c}/..},
         *       {@code Data::{x,..}}): its dots fold before its terms sum (resolve()), so equality asks this of a uri's
         *       fold;</li>
         *   <li>no coefficient before an atom outside a branch ({@code {0}a/b}, {@code {2}a/{c,b}}, {@code a/{1,5}d}):
         *       the 2026-11-23 ruling reads it as a span ({@code {0}a/b} is the identity, no zero) and the branches as a
         *       point, so the sum would read another uri, and such a written form compares as written;</li>
         *   <li>no zero point, as every zero already is the one zero;</li>
         * </ul>
         * and its branches are two terms at least: a brace of one member is a grouping ({@code //{other}/a} is
         * {@code //other/a} as written, and {@code //h::{2}} is the label 2). So {@link fURI#resolve()} is the canonical
         * sum of its terms, and no term of it writes a sum again: comparing and hashing a sum by its normal form cannot
         * recurse. A uri with templates has no branches.
         */
        public static boolean writesASum(final fURI uri) {
            if (!uri.hasBranches() || uri.p().isZero()) return false;
            for (final String label : uri.machine())
                if (DOT_MEMBER.matcher(label).find()) return false;
            for (final String segment : uri.path()) {
                if (DOT_MEMBER.matcher(segment).find()) return false;
                for (int i = 0, depth = 0, open = -1; i < segment.length(); i++) {
                    final char ch = segment.charAt(i);
                    if ('{' == ch && 0 == depth++) open = i;
                    else if ('}' == ch && 0 == --depth &&
                            Singleton.COEFFICIENT_BODY_PATTERN.matcher(segment).region(open + 1, i).matches())
                        return false;
                }
            }
            return 1 < branches(uri).size();
        }

        // a dot as a whole step of a path's text, a segment or a branch's member: a/./b, a/{b,..}, Data::{x,..}
        private static final Pattern DOT_MEMBER = Pattern.compile("(?:^|[/{,])\\.\\.?(?:$|[/},])");

        /**
         * THE RIGHT QUOTIENT {@code p << v} (Marko, 2026-12-11; Definition 2 of The Functional URI): each path of the
         * divisor comes off every term of {@code p} that ends with it, segment for segment, their points multiplying,
         * and a term that ends with no path of the divisor is zero. So the quotient is linear on either side:
         * {@code x/{a,b,c}/y << {b,c}/y} is {@code x{2}}, as two terms each end with one path of the divisor, and
         * {@code x/{a,b,c}/y << {a,b,c}/y} is {@code x{3}}, while {@code x/a/y}, which the divisor does not reach, is the
         * remainder and no part of the quotient. A path with a location comes off a term at that location alone. A
         * divisor of one path that the written form ends with outside every brace comes off the written form, as every term ends
         * with it, and the rest of the written form stays as written.
         *
         * @return the quotient, at a zero point when no term ends with a path of the divisor
         */
        public static fURI quotient(final fURI p, final fURI v) {
            if (!v.hasBranches() && v.p().isOne() && endsWith(p, v))
                return p.retract(v.segmentLength());
            return sum(p.branches().flatMap(term -> v.branches().filter(path -> endsWith(term, path))
                    .map(path -> term.retract(path.segmentLength()).p(term.p().mult(path.p())))));
        }

        // whether a path comes off the end of a uri: its segments end the uri's, and its location, if it has one, is the uri's
        private static boolean endsWith(final fURI uri, final fURI path) {
            if ((null != path.scheme() || null != path.host() || path.hasMachine()) &&
                    !(Objects.equals(uri.scheme(), path.scheme()) && Objects.equals(uri.host(), path.host()) &&
                            uri.port() == path.port() && uri.machine().equals(path.machine())))
                return false;
            final List<String> segments = uri.segments();
            final List<String> tail = path.segments();
            return tail.size() <= segments.size() &&
                    segments.subList(segments.size() - tail.size(), segments.size()).equals(tail);
        }

        /**
         * The canonical sum of uris, so that equal sums are written equally and {@link fURI#branches()} gives every
         * term back with its point. Each uri counts as its terms, so a branched one (a mixed stream's tid inside
         * another's) is summed branch by branch. Like terms add their points and a zero term drops; a sum of nothing but zeros is
         * its first term at zero, and a sum of nothing is the zero. Summing a stream at once is the fold of
         * {@link fURI#plus(fURI)} without re-expanding each partial sum. Terms that differ only in their path are one
         * branch ({@link #pathSum(List)}), unless one is a location with no data (a route whose path is all hops is
         * one, beside data or a route of other hops). A common data path can also ride under a sum of hosts or machine
         * labels when their combinations reproduce the original terms, and a sum that is every such location at every
         * path is their product ({@link #gridSum(List)}). Other sums branch at the root, one element per term, sorted:
         * {@code {{5}http://a.com/a,{4}ws://a.com/a}} or {@code {//2,//2/a}}.
         */
        public static fURI sum(final Stream<fURI> uris) {
            final Map<fURI, cInt> points = new LinkedHashMap<>();
            uris.flatMap(fURI::branches).forEach(term -> points.merge(term.p(cInt.ONE()), term.p(), cInt::plus));
            final List<fURI> live = points.entrySet().stream().filter(entry -> !entry.getValue().isZero())
                    .map(entry -> entry.getKey().p(entry.getValue())).toList();
            if (live.isEmpty())
                return points.isEmpty() ? Singleton.NOOBJ : points.keySet().iterator().next().p(cInt.ZERO());
            if (1 == live.size() ||
                    (1 == live.stream().map(term -> term.p(cInt.ONE()).path(List.of())).distinct().count() && pathed(live))) {
                final fURI path = pathSum(live);
                // routes with no data branch on whole stops alone, a hop's brace a sum of names (//0//{1,2}); stops that
                // would stand in a brace as routes are no product of stops, so those routes keep their root branch
                if (live.stream().anyMatch(term -> term.path().size() != hopsEnd(term.path())) ||
                        path.path().stream().noneMatch(segment -> 0 <= segment.indexOf('{') && 0 <= segment.indexOf('/')))
                    return path;
            }
            final fURI location = locationSum(live);
            if (null != location) return location;
            final fURI grid = gridSum(live);
            if (null != grid) return grid;
            final boolean shared = 1 == live.stream().map(fURI::p).distinct().count();
            return Singleton.f(live.stream().sorted(Comparator.comparing(term -> term.p(cInt.ONE()).toString()))
                                       .map(term -> element(term.p(cInt.ONE()).toString(), shared ? cInt.ONE() : term.p(), false))
                                       .collect(Collectors.joining(",", "{", "}"))).p(shared ? live.getFirst().p() : cInt.ONE());
        }

        /**
         * WHETHER ONE PATH BRANCH WRITES THE TERMS' PATHS under their common location. A LOCATION WITH NO DATA BRANCHES AT
         * THE ROOT: a path branch would hold the empty path beside the others, and a location's data is absolute
         * (ruling 11), so ::a::+ + ::a::+/# would read ::a::+/{,/#}, which no data matches, and //2 + //2/a would read
         * //2/{,/a}, whose /a is a hop (//2//a). A route whose path is all hops has no data either, so it branches at
         * the root beside data or beside a route of other hops (//0//1 + //0//1/x is {//0//1,//0//1/x}), while routes of
         * as many hops branch on their stops (//0//1 + //0//2 is //0//{1,2}, issue 7 of the probe, Marko 2026-12-10), and
         * data under a route is factored as data under a host is (//0//1/a + //0//1/b is //0//1/{a,b}, as //0//1 times
         * {a,b} is). A location's data is absolute and its variable relative, so terms that hold both branch at the root
         * too: under the location a path branch would root the variable and make the root a hop (::m::/c + ::m:::b/c is
         * no ::m::/{,b}/c). Any other term is written as before ({,a} is a + <>).
         */
        private static boolean pathed(final List<fURI> terms) {
            final fURI first = terms.getFirst();
            final long routes = terms.stream()
                    .filter(term -> 1 < term.path().size() && term.path().size() == hopsEnd(term.path())).count();
            return terms.stream().noneMatch(term -> term.path().isEmpty() && (null != term.host() || term.hasMachine())) &&
                    (0 == routes ||
                            (routes == terms.size() && 1 == terms.stream().map(term -> term.path().size()).distinct().count())) &&
                    !((null != first.host() || first.hasMachine()) &&
                            1 < terms.stream().map(fURI::isRelative).distinct().count());
        }

        /**
         * Factor one branch per location slot under a shared data path. Distinct terms can fill at most one combination
         * each, so the product of the slot sizes must equal the term count. A point all the terms share is the uri's own,
         * or each name's where a bare host has no outer point; otherwise the points are a rank-one grid over the slots
         * ({@link #slots}).
         */
        private static fURI locationSum(final List<fURI> terms) {
            final fURI first = terms.getFirst();
            if (terms.stream().anyMatch(term -> !term.path().equals(first.path()))) return null;
            final boolean shared = terms.stream().allMatch(term -> term.p().equals(first.p()));
            // A bare host has no outer point in the grammar. Put its point on each name in the branch.
            final boolean outerPoint = shared && (first.hasMachine() || first.hasPort() || !first.path().isEmpty());
            final fURI location = slots(terms, shared ? outerPoint ? cInt.ONE() : first.p() : null);
            return null == location ? null : location.p(outerPoint ? first.p() : cInt.ONE());
        }

        /**
         * THE LOCATION SLOTS OF TERMS THAT DIFFER ONLY THERE, each varying slot one branch of its labels, sorted. With a
         * weight every label carries it; with none a lone varying slot carries its terms' own points, a range too, and
         * several carry a rank-one grid, which factors as issue 6 of the probe has it (Marko, 2026-12-10): the first slot
         * carries the points and every later one is primitive, the gcd of its points 1 and its first point positive, so
         * {@code //a::c::/x{2}}, {@code //a::d::/x{4}}, {@code //b::c::/x{3}} and {@code //b::d::/x{6}} are
         * {@code //{{2}a,{3}b}::{c,{2}d}::/x}. The anchor and the closing are structural, a host with delimiters needs its
         * whole uri, a dot in a machine branch is a traversal, a host's name carries no point that holds a {@code ?} (it
         * would open the query, so the text would not read back), and a grid with a hole or points of no rank one has
         * no slots.
         *
         * @return the terms' first, its slots branched and its point left as it was, or null
         */
        private static fURI slots(final List<fURI> terms, final cInt weight) {
            final fURI first = terms.getFirst();
            if (terms.stream().anyMatch(
                    term -> !Objects.equals(term.scheme(), first.scheme()) || term.port() != first.port() ||
                            term.machine().size() != first.machine().size() || !term.s().equals(first.s()) ||
                            !term.poly().equals(first.poly()) || !term.qMap().equals(first.qMap()) ||
                            term.hasTemplates() || !term.path().equals(first.path()))) return null;
            final int width = 1 + first.machine().size();
            final List<List<String>> labels = new ArrayList<>(width);
            int combinations = 1;
            for (int i = 0; i < width; i++) {
                final int slot = i;
                final List<String> distinct = terms.stream().map(term -> label(term, slot)).distinct().toList();
                if (1 < distinct.size() && (1 == slot || distinct.stream().anyMatch(name -> null == name || name.isEmpty() ||
                        name.chars().anyMatch(c -> ",{}:[]".indexOf(c) >= 0) ||
                        (0 < slot && (".".equals(name) || "..".equals(name)))) ||
                        combinations > terms.size() / distinct.size()))
                    return null;
                combinations *= distinct.size();
                labels.add(1 == distinct.size() ? distinct : distinct.stream().sorted().toList());
            }
            if (combinations != terms.size()) return null;
            final List<Integer> varying = IntStream.range(0, width).filter(slot -> 1 < labels.get(slot).size()).boxed().toList();
            // a lone varying slot carries its terms' own points, a range too ({{?}a,b}); several carry a rank-one grid's
            final Map<Integer, Map<String, cInt>> weights = new HashMap<>();
            if (null == weight && 1 == varying.size()) {
                final Map<String, cInt> own = new HashMap<>();
                terms.forEach(term -> own.put(label(term, varying.getFirst()), term.p()));
                weights.put(varying.getFirst(), own);
            } else if (null == weight) {
                if (terms.stream().anyMatch(term -> !exact(term.p()))) return null;
                final Map<List<String>, Long> grid = new HashMap<>();
                terms.forEach(term -> grid.put(IntStream.range(0, width).mapToObj(slot -> label(term, slot)).toList(),
                                               term.p().min()));
                // the weights of each varying slot: a later slot's points along the first combination, made primitive,
                // and the first slot's what they leave
                final List<String> origin = labels.stream().map(List::getFirst).toList();
                final Map<Integer, Map<String, Long>> grids = new HashMap<>();
                for (final int slot : varying.subList(1, varying.size())) {
                    final Map<String, Long> along = new LinkedHashMap<>();
                    labels.get(slot).forEach(name -> along.put(name, grid.get(with(origin, slot, name))));
                    grids.put(slot, primitive(along));
                }
                final int lead = varying.getFirst();
                final long rest = varying.subList(1, varying.size()).stream()
                        .mapToLong(slot -> grids.get(slot).get(origin.get(slot))).reduce(1L, Math::multiplyExact);
                final Map<String, Long> leading = new LinkedHashMap<>();
                for (final String name : labels.get(lead)) {
                    final long point = grid.get(with(origin, lead, name));
                    if (0 != point % rest) return null;
                    leading.put(name, point / rest);
                }
                grids.put(lead, leading);
                if (grid.entrySet().stream().anyMatch(cell -> cell.getValue() != varying.stream()
                        .mapToLong(slot -> grids.get(slot).get(cell.getKey().get(slot))).reduce(1L, Math::multiplyExact)))
                    return null;
                grids.forEach((slot, along) -> {
                    final Map<String, cInt> points = new HashMap<>();
                    along.forEach((name, point) -> points.put(name, cInt.of(point)));
                    weights.put(slot, points);
                });
            }
            // a host holds no ?, which would open the query, so a branch of names one of which carries it has no written form
            if (1 < labels.getFirst().size() && labels.getFirst().stream().map(name -> null == weight ?
                    weights.get(0).get(name) : weight).anyMatch(point -> !point.isOne() && point.toString().contains("?")))
                return null;
            final List<String> location = IntStream.range(0, width).mapToObj(slot -> 1 == labels.get(slot).size() ?
                    labels.get(slot).getFirst() : labels.get(slot).stream().map(name -> element(name,
                                                                                                null == weight ? weights.get(slot).get(name) : weight, false))
                    .collect(Collectors.joining(",", "{", "}"))).toList();
            return first.host(location.getFirst()).machine(location.subList(1, location.size()));
        }

        // a term's label at a location slot: its host, then each label of its machine part
        private static String label(final fURI term, final int slot) {
            return 0 == slot ? term.host() : term.machine().get(slot - 1);
        }

        // a combination with one slot's label changed
        private static List<String> with(final List<String> combination, final int slot, final String name) {
            final List<String> changed = new ArrayList<>(combination);
            changed.set(slot, name);
            return changed;
        }

        /**
         * A SUM THAT IS EVERY LOCATION AT EVERY PATH is their product (issue 7 of the probe, Marko 2026-12-10: a route is a
         * word of stops, factored as data is): routes whose first stops differ factor as those stops times the paths
         * that follow them, so {@code //a//c/x}, {@code //a//d/x}, {@code //b//c/x} and {@code //b//d/x} are
         * {@code //{a,b}//{c,d}/x}, each part written as a sum alone ({@link #slots}, {@link #pathSum}). A point all the
         * terms share is the uri's own; otherwise the locations carry the points and the paths are primitive.
         */
        private static fURI gridSum(final List<fURI> terms) {
            final Map<fURI, Map<List<String>, cInt>> rows = new LinkedHashMap<>();
            terms.forEach(term -> rows.computeIfAbsent(term.p(cInt.ONE()).path(List.of()), location -> new LinkedHashMap<>())
                    .put(term.path(), term.p()));
            final Set<List<String>> paths = rows.values().iterator().next().keySet();
            if (rows.size() < 2 || paths.size() < 2 || rows.values().stream().anyMatch(row -> !row.keySet().equals(paths)) ||
                    !pathed(terms) || terms.stream().anyMatch(fURI::isRelative))
                return null;
            final boolean shared = 1 == terms.stream().map(fURI::p).distinct().count();
            if (!shared && terms.stream().anyMatch(term -> !exact(term.p()))) return null;
            final List<fURI> locations = List.copyOf(rows.keySet());
            final List<List<String>> columns = paths.stream().sorted(WORD_ORDER).toList();
            // the paths' points along the first location, made primitive, and each location's what they leave
            final Map<String, Long> along = new LinkedHashMap<>();
            columns.forEach(path -> along.put(String.join("/", path), shared ? 1L : rows.get(locations.getFirst()).get(path).min()));
            final Map<String, Long> primitive = primitive(along);
            final long unit = primitive.get(String.join("/", columns.getFirst()));
            final List<fURI> stops = new ArrayList<>();
            for (final fURI location : locations) {
                final long point = shared ? 1L : rows.get(location).get(columns.getFirst()).min();
                if (0 != point % unit) return null;
                for (final List<String> path : columns)
                    if (!shared && rows.get(location).get(path).min() != point / unit * primitive.get(String.join("/", path)))
                        return null;
                stops.add(location.path(columns.getFirst()).p(cInt.of(point / unit)));
            }
            final fURI stop = slots(stops, shared ? cInt.ONE() : null);
            if (null == stop) return null;
            final fURI data = pathSum(columns.stream()
                                              .map(path -> locations.getFirst().path(path).p(cInt.of(primitive.get(String.join("/", path))))).toList());
            return stop.path(data.path()).p(shared ? terms.getFirst().p() : data.p());
        }

        /**
         * The sum of terms that differ only in their path ({@link #written}), cut from its text: a route's hops lead the
         * path, and a uri's text reads a leading //1 as an authority (//0//1/a + //0//1/b lost its hop as //0/{a,b}).
         */
        private static fURI pathSum(final List<fURI> terms) {
            if (1 == terms.size()) return terms.getFirst();
            final boolean shared = 1 == terms.stream().map(fURI::p).distinct().count();
            // the root's one blank is both its absolute and its directory marker: as a path among paths it is both
            final String path = written(terms.stream().map(term -> Tuple.Pair.with(
                                                List.of("").equals(term.path()) ? List.of("", "") : term.path(), shared ? cInt.ONE() : term.p())).toList(),
                                        terms.stream().mapToInt(term -> hopsEnd(term.path())).min().orElse(0));
            return terms.getFirst().path(Singleton.pathOf(path)).p(shared ? terms.getFirst().p() : cInt.ONE());
        }

        /**
         * THE TEXT OF A SUM OF WORDS, each with its point: the common prefix and suffix around one branch of the middles,
         * sorted by their text, the empty middle first. {@code a/b/c + a/d/c} is {@code a/{b,d}/c}, and middles that are a
         * product of branches are written as it ({@link #product}): {@code a/c + a/d + b/c + b/d} is {@code {a,b}/{c,d}}.
         * An empty middle is the empty uri, which a separator would make an empty segment, so its branch attaches to a
         * neighbor and every element brings its own separator: {@code a + a/b} is {@code a{,/b}} (and {@code /c + /b/c}
         * is {@code /{,b/}c}), while {@code a/ + a/b} is {@code a/{,b}}. A branch that would read as a coefficient attaches
         * too, {@code a{/0,/1}} and not {@code a/{0,1}}, or with nothing to attach to writes its points:
         * {@code /{{1}0,{1}1}}. A branch where a route's hop stands branches on whole stops, its members the hops' names,
         * a numeric one too, so it stands right after the {@code //}: {@code //east//1/x + //east//2/x} is
         * {@code //east//{1,2}/x}.
         *
         * @param region how many of the words' leading letters lie among a route's hops, its stops' names and the
         *               separators before them
         */
        private static String written(final List<Tuple.Pair<List<String>, cInt>> words, final int region) {
            final List<List<String>> paths = words.stream().map(Tuple.Pair::get0).toList();
            final List<String> first = paths.getFirst();
            final int prefix = sharedPrefix(paths);
            final int suffix = sharedSuffix(paths, prefix);
            final List<Tuple.Pair<List<String>, cInt>> middles = words.stream()
                    .map(word -> Tuple.Pair.with(word.get0().subList(prefix, word.get0().size() - suffix), word.get1()))
                    .sorted(Comparator.comparing((Tuple.Pair<List<String>, cInt> middle) -> middle.get0(), WORD_ORDER))
                    .toList();
            final String head = String.join("/", first.subList(0, prefix));
            final String tail = String.join("/", first.subList(first.size() - suffix, first.size()));
            final boolean empty = middles.stream().anyMatch(middle -> middle.get0().isEmpty());
            final boolean hop = 0 < prefix && prefix < region && first.get(prefix - 1).isEmpty() &&
                    middles.stream().allMatch(middle -> !middle.get0().isEmpty() && !middle.get0().getFirst().isEmpty());
            final boolean numeric = !hop && Singleton.COEFFICIENT_BODY_PATTERN.matcher(
                    middles.stream().map(middle -> element(String.join("/", middle.get0()), middle.get1(), false))
                            .collect(Collectors.joining(","))).matches();
            // a branch never attaches to a hop: glued to its authority, the brace would read as a host's name
            final boolean leading = (empty || numeric) && !head.isEmpty() && prefix != hopsEnd(first);
            final boolean trailing = empty && !leading && 0 < suffix;
            final String factored = empty || numeric ? null : product(middles, hop, region - prefix);
            final String branch = null != factored ? factored : middles.stream().map(middle -> element(
                    middle.get0().isEmpty() ? "" : (leading ? "/" : "") + String.join("/", middle.get0()) + (trailing ? "/" : ""),
                    middle.get1(), numeric && !leading && !trailing)).collect(Collectors.joining(",", "{", "}"));
            return (0 < prefix ? head + (leading ? "" : "/") : "") + branch + (0 < suffix ? (trailing ? "" : "/") + tail : "");
        }

        /**
         * A SUM THAT IS A PRODUCT OF BRANCHES IS WRITTEN AS IT (issue 6 of the probe, Marko 2026-12-10: data and locations
         * factor "consistently"): words that are each word of a left sum followed by each word of a right sum, at the
         * product of their points, are the product of the two branches, {@code {a,b}/{c,d}}. The left factor is the
         * shortest that divides the sum, so the right one, written again as a sum ({@link #written}), holds whatever
         * factors further ({@code {a,b}/{c,d}/{e,f}}), a route's hops running on into it ({@code //0//{a,b}//{1,2}}). The
         * points are the caller's, one for each word when they are the uri's own; otherwise the left factor carries them
         * and the right one is primitive, the gcd of its points 1 and its first point positive (Marko, 2026-12-10), so
         * {@code (2a+3b)(c+3d)} is {@code {{2}a,{3}b}/{c,{3}d}}. The empty word rides in either factor and its neighbors
         * bring the separator ({@code {,b/}{c,d}}, {@code {a,b}{,/c}}), and the caller writes a sum that holds it alone, so
         * no factor pair holds it twice. Points of no rank one, a range of points and a side of fewer than two words
         * factor nothing.
         *
         * @param hop    whether the left factor stands where a route's hop does, its brace a sum of names
         * @param region how many of the words' leading letters lie among the route's hops
         * @return the written form of the product, or null when the words are none
         */
        private static String product(final List<Tuple.Pair<List<String>, cInt>> words, final boolean hop,
                                      final int region) {
            if (words.size() < 4 || words.stream().anyMatch(word -> !exact(word.get1())))
                return null;
            final Map<List<String>, Long> points = new HashMap<>();
            words.forEach(word -> points.put(word.get0(), word.get1().min()));
            // each opening of a word names a pair of factors; the shortest left factor of those that divide the sum wins,
            // then the first by its text
            final Optional<Tuple.Pair<List<List<String>>, List<List<String>>>> factors = points.keySet().stream()
                    .flatMap(word -> IntStream.rangeClosed(1, word.size()).mapToObj(cut -> word.subList(0, cut))).distinct()
                    .map(opening -> factors(opening, points)).filter(Objects::nonNull)
                    .min(Comparator.comparingInt((Tuple.Pair<List<List<String>>, List<List<String>>> pair) ->
                                                         pair.get0().stream().mapToInt(List::size).sum()).thenComparing(pair -> pair.get0().toString()));
            if (factors.isEmpty()) return null;
            final List<List<String>> left = factors.get().get0();
            final List<List<String>> right = factors.get().get1();
            final Tuple.Pair<long[], long[]> weights = weights(left, right, points);
            final boolean leftEmpty = left.contains(List.of());
            final boolean rightEmpty = right.contains(List.of());
            final List<String> texts = left.stream()
                    .map(x -> x.isEmpty() ? "" : String.join("/", x) + (leftEmpty ? "/" : "")).toList();
            final boolean names = hop || !Singleton.COEFFICIENT_BODY_PATTERN.matcher(IntStream.range(0, texts.size())
                                                                                             .mapToObj(i -> element(texts.get(i), cInt.of(weights.get0()[i]), false)).collect(Collectors.joining(",")))
                    .matches();
            final String x = IntStream.range(0, texts.size()).mapToObj(i -> element(texts.get(i), cInt.of(weights.get0()[i]),
                                                                                    !names)).collect(Collectors.joining(",", "{", "}"));
            // the hops the left factor leaves run on into the right one, when its words are of one length
            final int rest = 1 == left.stream().mapToInt(List::size).distinct().count() ? region - left.getFirst().size() : 0;
            final String y = rightEmpty ? IntStream.range(0, right.size()).mapToObj(j -> element(
                            right.get(j).isEmpty() ? "" : "/" + String.join("/", right.get(j)), cInt.of(weights.get1()[j]), false))
                    .collect(Collectors.joining(",", "{", "}")) : written(IntStream.range(0, right.size())
                                                                                  .mapToObj(j -> Tuple.Pair.with(right.get(j), cInt.of(weights.get1()[j]))).toList(), rest);
            return x + (leftEmpty || rightEmpty ? "" : "/") + y;
        }

        /**
         * The factors an opening names: the right, what follows the opening in each word it opens, and the left, every
         * word that each right word completes; null unless every left word followed by every right word is a word of the
         * sum, each once, at points of rank one.
         */
        private static Tuple.Pair<List<List<String>>, List<List<String>>> factors(final List<String> opening,
                                                                                  final Map<List<String>, Long> points) {
            final List<List<String>> right = points.keySet().stream()
                    .filter(word -> word.size() >= opening.size() && word.subList(0, opening.size()).equals(opening))
                    .map(word -> word.subList(opening.size(), word.size())).sorted(WORD_ORDER).toList();
            if (right.size() < 2 || 0 != points.size() % right.size()) return null;
            final List<String> closing = right.getFirst();
            final List<List<String>> left = points.keySet().stream()
                    .filter(word -> word.size() >= closing.size() &&
                            word.subList(word.size() - closing.size(), word.size()).equals(closing))
                    .map(word -> word.subList(0, word.size() - closing.size()))
                    .filter(x -> right.stream().allMatch(y -> points.containsKey(joined(x, y))))
                    .distinct().sorted(WORD_ORDER).toList();
            return left.size() < 2 || left.size() * right.size() != points.size() ||
                    left.size() * right.size() != left.stream().flatMap(x -> right.stream().map(y -> joined(x, y))).distinct()
                            .count() || null == weights(left, right, points) ? null : Tuple.Pair.with(left, right);
        }

        /**
         * The weights of a rank-one grid of words: the right factor's, the points along the first left word made
         * primitive, and the left's, what they leave, so that left times right is every word's point; null when the
         * points are no such grid.
         */
        private static Tuple.Pair<long[], long[]> weights(final List<List<String>> left, final List<List<String>> right,
                                                          final Map<List<String>, Long> points) {
            final Map<String, Long> along = new LinkedHashMap<>();
            right.forEach(y -> along.put(y.toString(), points.get(joined(left.getFirst(), y))));
            final Map<String, Long> primitive = primitive(along);
            final long[] g = right.stream().mapToLong(y -> primitive.get(y.toString())).toArray();
            final long[] f = new long[left.size()];
            for (int i = 0; i < left.size(); i++) {
                final long point = points.get(joined(left.get(i), right.getFirst()));
                if (0 != point % g[0]) return null;
                f[i] = point / g[0];
                for (int j = 0; j < right.size(); j++)
                    if (points.get(joined(left.get(i), right.get(j))) != f[i] * g[j]) return null;
            }
            return Tuple.Pair.with(f, g);
        }

        /**
         * Points made primitive, divided by their gcd and signed so that the first is positive.
         */
        private static Map<String, Long> primitive(final Map<String, Long> points) {
            final long gcd = points.values().stream().mapToLong(Math::abs).reduce(0L, (a, b) -> BigInteger.valueOf(a)
                    .gcd(BigInteger.valueOf(b)).longValueExact());
            final long sign = points.values().iterator().next() < 0 ? -1L : 1L;
            final Map<String, Long> primitive = new LinkedHashMap<>();
            points.forEach((key, point) -> primitive.put(key, sign * point / gcd));
            return primitive;
        }

        // a point that is one whole number, as a factor's weight must be
        private static boolean exact(final cInt point) {
            return point.isExact() && null != point.min();
        }

        // two words written one after the other
        private static List<String> joined(final List<String> first, final List<String> second) {
            return Stream.concat(first.stream(), second.stream()).toList();
        }

        // words in the order a branch writes them: by their text, the shorter first
        private static final Comparator<List<String>> WORD_ORDER =
                Comparator.comparing((List<String> word) -> String.join("/", word)).thenComparingInt(List::size);

        /**
         * THE PREFIX A SUM'S TERMS SHARE ({@link #pathSum}, and a lst's sum, {@code Lst.Helper.sum}): how many leading
         * letters every word holds alike, the first word's own length at most.
         */
        public static int sharedPrefix(final List<? extends List<?>> words) {
            final List<?> first = words.getFirst();
            return (int) IntStream.range(0, first.size()).takeWhile(
                            i -> words.stream().allMatch(word -> i < word.size() && Objects.equals(word.get(i), first.get(i))))
                    .count();
        }

        /**
         * THE SUFFIX A SUM'S TERMS SHARE past their shared prefix ({@link #sharedPrefix}): how many trailing letters every
         * word holds alike, none of them a letter of the prefix.
         */
        public static int sharedSuffix(final List<? extends List<?>> words, final int prefix) {
            final List<?> first = words.getFirst();
            return (int) IntStream.range(0, first.size() - prefix).takeWhile(j -> words.stream().allMatch(
                    word -> j < word.size() - prefix &&
                            Objects.equals(word.get(word.size() - 1 - j), first.get(first.size() - 1 - j)))).count();
        }

        /**
         * The parallel terms at one query key. A semicolon separates values at the outer level only.
         * A quoted, nested or percent-escaped semicolon belongs to its value.
         */
        public static List<String> queryValues(final String value) {
            final List<String> terms = splitQuery(value, ';');
            return value.indexOf('%') < 0 ? terms : terms.stream().map(Helper::literalQueryValue).toList();
        }

        /** Recover the two escapes retained in the query map so a literal semicolon survives a read and a write. */
        public static String literalQueryValue(final String value) {
            return null == value || value.indexOf('%') < 0 ? value : value.replace("%3B", ";").replace("%25", "%");
        }

        /**
         * Write the values at one key in the same normal form as repeated query keys. A bare flag has an
         * empty value. If every term cancels, the key disappears and the result is null.
         */
        public static String queryValue(final List<String> values) {
            if (values.isEmpty()) return null;
            if (values.size() == 1) return canonicalQueryValue(null, quoteQueryValue(values.getFirst()));
            return canonicalQueryValue(null, values.stream().map(Helper::quoteQueryValue).collect(Collectors.joining(";")));
        }

        private static String quoteQueryValue(final String term) {
            final String escaped = term.contains("%3B") || term.contains("%3b") || term.contains("%25")
                    ? term.replace("%", "%25") : term;
            return escaped.indexOf(';') < 0 ? escaped : String.join("%3B", splitQuery(escaped, ';'));
        }

        /** A query range is a sum. Collect equal terms by point, leaving spans and list positions intact. */
        public static String canonicalQueryValue(final String key, final String value) {
            if (value == null) return "";
            // A signature names types. In rng={0}/m/int, zero describes the type and cannot erase the range.
            if (DOM.equals(key) || RNG.equals(key) || ARGS.equals(key)) return value;
            // A hop states the arity of the fold in its coefficient. Even {0}3 describes a tree of height three.
            if (Tokens.HOP.equals(key) || Placement.HOP_ALIAS.equals(key)) return value;
            if (value.indexOf(';') < 0 && (!value.startsWith("{") || value.indexOf('}') == value.length() - 1))
                return value;
            final SortedMap<String, cInt> points = new TreeMap<>();
            for (final String term : splitQuery(value, ';')) {
                if (term.isEmpty()) continue;
                final int close = leadingCoefficient(term);
                if (close < 0 || close == term.length() - 1)
                    points.merge(term, cInt.ONE(), cInt::plus);
                else
                    points.merge(term.substring(close + 1), cInt.of(term.substring(1, close)), cInt::plus);
            }
            if (points.isEmpty()) return "";
            final StringJoiner sum = new StringJoiner(";");
            points.forEach((term, point) -> {
                if (!point.isZero()) sum.add(element(term, point, false));
            });
            return sum.length() == 0 ? null : sum.toString();
        }

        /** Only an outer delimiter separates query entries or the terms of an entry. */
        private static List<String> splitQuery(final String text, final char delimiter) {
            if (text.indexOf(delimiter) < 0) return List.of(text);
            final List<String> parts = new ArrayList<>();
            int start = 0;
            int depth = 0;
            char quote = 0;
            for (int i = 0; i < text.length(); i++) {
                final char ch = text.charAt(i);
                if (quote != 0) {
                    if (ch == '\\') i++;
                    else if (ch == quote) quote = 0;
                } else if ((ch == '\'' || ch == '"') && (i == 0 || "=;,[({}: ".indexOf(text.charAt(i - 1)) >= 0))
                    quote = ch;
                else if (ch == '[' || ch == '{' || ch == '(') depth++;
                else if (ch == ']' || ch == '}' || ch == ')') depth = Math.max(0, depth - 1);
                else if (ch == delimiter && depth == 0) {
                    parts.add(text.substring(start, i));
                    start = i + 1;
                }
            }
            parts.add(text.substring(start));
            return parts;
        }

        /**
         * A branch element: its point, then its text. A point of one goes unwritten, unless {@code explicit} or the
         * text itself leads with a coefficient (a span), which would otherwise read as the point.
         */
        private static String element(final String text, final cInt point, final boolean explicit) {
            return explicit || !point.isOne() || -1 != leadingCoefficient(text) ? "{" + point + "}" + text : text;
        }

        /**
         * Where the coefficient a text leads with closes ({@code {2}b} → 2), or -1 when it leads with none.
         */
        private static int leadingCoefficient(final String text) {
            final int end = text.startsWith("{") ? text.indexOf('}') : -1;
            return 0 < end && Singleton.COEFFICIENT_BODY_PATTERN.matcher(text).region(1, end).matches() ? end : -1;
        }
    }

    class Singleton {
        public static final Pattern MERGE_PATTERN = Pattern.compile("\\$\\{([^}]+)}");

        /**
         * THE TEMPLATES A QUERY HOLDS AS THE URI'S OWN: a {@code ${...}} anywhere but in the value of an instruction
         * signature's {@code dom=}, {@code rng=} or {@code args=}, a query that states a dom or a rng, whose templates
         * are the signature's, computed as a call binds (Inst.Helper.computedType), never expanded as a uri's (Marko,
         * 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)"). Any other query's are its own, an args= value's among them
         * ({@code <http://api.com/get?args=${q}>}).
         */
        public static List<String> queryTemplates(final String query) {
            if (!query.contains("${"))
                return List.of();
            final boolean signature = Stream.of(DOM, RNG)
                    .anyMatch(key -> query.startsWith(key + "=") || query.contains("&" + key + "="));
            final List<String> templates = new ArrayList<>();
            final Matcher matcher = MERGE_PATTERN.matcher(query);
            while (matcher.find()) {
                final int pair = query.lastIndexOf('&', matcher.start()) + 1;
                if (!signature || (!query.startsWith(DOM + "=", pair) && !query.startsWith(RNG + "=", pair)
                        && !query.startsWith(ARGS + "=", pair)))
                    templates.add(matcher.group(1));
            }
            return templates;
        }

        /**
         * THE LOOPBACK WRITTEN FORMS: one socket, many names. A socket reports IPv6 loopback uncompressed (and
         * {@code fURI.hostOf} brackets it), so both written forms are here. The wildcard binds are too, IPv4's and IPv6's:
         * a connect back to one reaches this machine as a loopback does.
         */
        private static final Set<String> LOOPBACK_HOSTS =
                Set.of("0.0.0.0", "127.0.0.1", "localhost", "::1", "[::1]", "0:0:0:0:0:0:0:1", "[0:0:0:0:0:0:0:1]",
                       "::", "[::]", "0:0:0:0:0:0:0:0", "[0:0:0:0:0:0:0:0]");

        /**
         * Whether a bare host string names loopback — the check {@link fURI#isLoopbackHost()} delegates to.
         */
        public static boolean isLoopbackHost(final String host) {
            return null != host && LOOPBACK_HOSTS.contains(host);
        }

        // One poly element: the leading run stops at `,` so the separator is never swallowed, and the trailing run is
        // optional so a ONE-CHARACTER element (`lst[A,A]`, `rec[#,#]`) is an entry like any other. The element keeps
        // any whitespace around it, so a reader trims it.
        // an entry may lead with its span, {span}type{point}: a range in either brace keeps its comma inside the entry.
        // An entry may also lead with a branch, a brace that holds more than a coefficient's digits and signs
        // (rec[{left,right}{+}], a slot of the words left and right), whose comma stays inside the entry too, as it
        // does in any brace the entry holds: a point may come before the branch ({0}{left,right}) and a path, a
        // branch or a span after it ({left,right}/val{+})
        public static final Pattern POLY_PATTERN =
                Pattern.compile("(?<poly>(?:\\{[^{}]*})?\\{[^{}]*[^{}0-9,\\-?*+\\s][^{}]*}(?:[^,{]|\\{[^{}]*})*"
                                        + "|(\\{[^}\\]]+})?[^\\[{?&*+},]+(\\{([^}\\]]+))?}?[^,]*)");
        // OLD FURI_PATTERN (pre-branch): the path excluded `{`, so a trailing `{...}` was always the coefficient.
        // Kept for reference; replaced below by the branch-aware pattern that admits `{c,d}` segments in the path.
        /*public static final Pattern FURI_PATTERN = Pattern.compile(
        "((?<scheme>[^:/.]+):)?" +
                "(//((?<host>[^?\\[&<>:/]+)(:(?<port>\\d+))?))?" +
                "(?<path>[^?\\[{&]+)?" +
                "(\\[(?<poly>[^]]+)])?" +
                "(\\{(?<coefficient>[^}\\]]+)})?" +
                "(\\?" +
                "((?<rng>[^<&]+)<=(?<dom>[^&?]+))?" +
                "&?" +
                "(?<query>[^&=]+(?:=(?:\\[[^\\]]*\\]|[^&=]+))?(&[^&=]+(?:=(?:\\[[^\\]]*\\]|[^&=]+))?)*)?)?");*/

        // A coefficient body is exactly one cInt (see m_furi_coefficient / cInt.of): a signed exact or range, or a
        // shorthand. The path now allows `{...}` branch segments (with one level of nesting for `{{2}c,d}`), but a
        // `{...}` whose body IS a cInt is the trailing coefficient, not a branch — the negative lookahead makes the
        // coefficient win at the end, so `a/b/{c,d}` is path `a/b/{c,d}` while `a/b/c{2}` is path `a/b/c` + coeff
        // `{2}`.
        private static final String COEFFICIENT_BODY =
                "-?\\d+,-?\\d+|,-?\\d+|-?\\d+,|,|-?\\d+|\\*\\*|-\\*|-\\?|\\?\\?|\\*|\\+|\\?|-";
        private static final Pattern COEFFICIENT_BODY_PATTERN = Pattern.compile(COEFFICIENT_BODY);
        // a location's point after its closing, ::a::{2}: one whole number in braces (a range reads as a branch of
        // labels)
        private static final Pattern POINT_LABEL_PATTERN = Pattern.compile("\\{-?\\d+}");
        // a private-use character standing in for a brace while the fold says whether a .. pops it (a text that holds
        // one itself is left as written)
        private static final String PLACEHOLDER_LABEL = "\uE000";
        // a private-use character standing in for a template while a bracket's entries are cut
        private static final char PLACEHOLDER_TEMPLATE = '\uE001';
        // a .. as a label of a brace's body: a term, a term behind its point ({2}..), a label of a term (b::..) or a
        // term of a nested brace ({..,c})
        private static final Pattern DOTS_LABEL_PATTERN = Pattern.compile("(?:^|[{,}]|::)\\.\\.(?:$|[},]|::)");
        // a route's hop text, where every / is half of a //: a brace past it is still in the route's later hops
        private static final Pattern HOP_RUN_PATTERN = Pattern.compile("[^/]*+(?://[^/]*+)*+");
        // An RFC 3986 IP-literal host: `[` an IPv6 address `]`, with an optional zone (`%eth0`, or `%25eth0` as RFC
        // 6874 encodes it). Everywhere else in a fURI brackets open the poly annotation, but directly after `//` a
        // poly cannot stand, and an IPv6 address needs them: its colons would otherwise read as the port separator.
        // Only hex digits, colons and dots, and at least one colon, so nothing that writes a poly can match.
        private static final String IP_LITERAL = "\\[(?=[^\\]]*:)[0-9A-Fa-f:.]+(?:%[0-9A-Za-z._~%-]+)?\\]";
        // A LEADING coefficient is the span, {span}path[poly]{point}: it stands before a `/`, or before a lone atom
        // that ends the path (`{3}int{2}`, a slot entry). Before an atom the path continues past (`{0}a/b`) it stays
        // that first segment's coefficient-marked atom, and with nothing after it (`{*}`) the coefficient. A scheme
        // never leads with a brace, so a root branch of whole uris (`{http://a.com/a,ws://a.com/a}`) is a path, not the
        // scheme `{http`. The
        // path reads plain text in possessive runs: the engine recurses once per loop iteration, so one character per
        // iteration overflows the stack on a long branch (a stream of overloads sums to one element per signature).
        private static final String SPAN_PREFIX =
                "(\\{(?<span>" + COEFFICIENT_BODY + ")}(?=/|~?::|[^/{}?&\\[\\]:]+(?:$|[\\[{?])))?";
        // A POINT AFTER A HOST IS THE URI'S POINT (Marko, 2026-12-11: //ginger{2} is "same as a data path", a/b{2}): a
        // host's name runs to its port, its path or its query, and stops at a coefficient that closes the uri after it,
        // which the coefficient group takes, as mParser reads <//ginger{2}>. A brace that opens the host is the host's: a
        // brace that is the whole host is names (//{1,2} is the names 1 and 2, and //{1,2}{3} those names at the point
        // 3), and one that leads a name is that name's point ({2}east). Any other brace stays in the name for the host
        // rule (Helper.validateHost), which refuses the ones that name no host. The name reads in possessive runs
        // between braces, so a long host branch costs one iteration per brace, not per character (as the path's runs)
        private static final String HOST_NAME =
                "[^?\\[&<>:/](?:[^?\\[&<>:/{]++|\\{(?!(?:" + COEFFICIENT_BODY + ")}(?:\\?|$)))*";
        // AN EMPTY AUTHORITY IS AN AUTHORITY (Marko, 2026-11-24): file:///a/b/c is the scheme file, an empty authority
        // and the path /a/b/c (RFC 3986), so the host reads empty, not the path ///a/b/c. It reads empty only between a
        // scheme's :// and a / or the end (the lookaround), so a schemeless //// stays a path, and ws://:8555,
        // file://?x and file://[a,b] keep their readings. An empty host names no machine: hasHost() is false, and the
        // uri still prints its //. A ROUTE'S LATER HOPS OPEN THE PATH (//east//{1,2}/x): a brace that is a whole host
        // name there names hosts, a numeric one too, as a first host's brace does. Once the data starts a // is data
        // (ruling 6), so a brace after it reads as data's: a point before an atom (/a//{2}b), and at the end the uri's
        // own coefficient (/a//{2})
        public static final Pattern FURI_PATTERN = addressPattern(false);
        private static final Pattern VALUE_PATTERN = addressPattern(true);
        private static final Pattern VALUE_SEGMENT = Pattern.compile(
                "(?:\\{(" + COEFFICIENT_BODY + ")})?([^/{}]+?)(?:\\{(" + COEFFICIENT_BODY + ")})?");

        private static final Pattern NESTED_SEGMENT_SPAN = Pattern.compile(
                "[^/{},$:\\[\\]]\\{(?:" + COEFFICIENT_BODY + ")}(?=[/,}])");

        private static final Pattern SEGMENT_SPAN = Pattern.compile("[^/{},$:\\[\\]]\\{(" + COEFFICIENT_BODY + ")}(?=$|[/,}])");

        private static boolean containsOpenSpan(final String text) {
            if (text.indexOf('{') < 0) return false;
            final Matcher spans = SEGMENT_SPAN.matcher(text);
            while (spans.find()) {
                final cInt span = cInt.of(spans.group(1));
                if (null == span.min() || null == span.max()) return true;
            }
            return false;
        }

        /**
         * An unbounded segment span stays symbolic when finite runs are expanded.
         */
        public static boolean openSpan(final String segment) {
            if (!segment.endsWith("}")) return false;
            final Matcher slot = VALUE_SEGMENT.matcher(segment);
            if (!slot.matches() || slot.group(3) == null) return false;
            final cInt span = cInt.of(slot.group(3));
            return null == span.min() || null == span.max();
        }

        private static Pattern addressPattern(final boolean value) {
            final String span = value ? "(?:\\{(?<span>" + COEFFICIENT_BODY + ")}(?=/|~?::))?" : SPAN_PREFIX;
            final String data = "[^?\\[{&]++|(?<=::)\\{(?:[^{}]++|\\{[^{}]*})*}|\\{(?!(?:" + COEFFICIENT_BODY +
                    ")})(?:[^{}]++|\\{[^{}]*})*}|(?<![^/])\\{(?:" + COEFFICIENT_BODY + ")}[^/{}?&]+";
            // A VALUE'S SPAN FOLLOWS A DATA SEGMENT'S ATOM (a/b{2} is a/b/b), so it never opens the data: a brace right
            // after a host or a route's hop is the uri's point, as in an address (//a//b{2} is //a//b at the point 2),
            // where valueString() writes a location's point, so the value reads back
            final String dataRun = value ? "(?:(?:" + data + ")(?:(?<=[^/{}:])\\{(?:" + COEFFICIENT_BODY + ")}|" + data +
                    ")*)?" : "(?:" + data + ")*";
            return Pattern.compile(
                    span + "((?<scheme>(?!\\{|~::)[^:/.]+):)?" + "(//((?<host>" + IP_LITERAL +
                            "|" + HOST_NAME + "|(?<=://)(?=/|$))(:(?<port>\\d+))?))?" +
                            "(?<path>(?://(?:\\{(?:[^{}]++|\\{[^{}]*})*}(?=[/:?\\[{]|$))?[^/?\\[{&]*+)*" + dataRun + ")?" +
                            "(\\[(?<poly>[^]]+)])?" + "(\\{(?<coefficient>" + COEFFICIENT_BODY + ")})?" + "(\\?" +
                            "((?<rng>[^<&]+)<=(?<dom>[^&?]+))?" + "&?" +
                            "(?<query>[^&=]+(?:=(?:\\[[^]]*]|[^&=]+))?(&[^&=]+(?:=(?:\\[[^]]*]|[^&=]+))?)*)?)?");
        }

        // Template-aware pattern: allows ${...} in scheme, host, port, path, query components
        // Key differences from FURI_PATTERN:
        // - scheme: allows ${...} via alternation
        // - host: allows ${...} via alternation
        // - port: stops at / to not consume path, allows ${...}
        // - path: allows ${...} and captures them fully (including at end of path)
        // - coefficient: only matches {..} NOT preceded by $ (negative lookbehind)
        public static final Pattern FURI_TEMPLATE_PATTERN = templatePattern(false);
        private static final Pattern VALUE_TEMPLATE_PATTERN = templatePattern(true);

        private static Pattern templatePattern(final boolean value) {
            final String atom = "[^?\\[&{]|\\$\\{[^}]+}";
            final String slot = "\\{(?:" + COEFFICIENT_BODY + ")}";
            // as in addressPattern, a value's span follows a data atom and never opens the data: a route's hops lead the
            // path, so a brace right after a host or a hop is the uri's point (//${h}//b{2} is //${h}//b at the point 2),
            // while the data opens with an atom or with the point before one ({2}a/${x}), and a hop named by a whole brace
            // keeps its name (//${h}//{2}). The hops are read once, atomically, so a text that does not parse is not
            // re-read from every position in them
            final String run = "(?:" + atom + "|(?<![^/:])" + slot + "(?=[^?\\[&{/]|\\$\\{))(?:" + atom + "|" + slot + ")*";
            final String path = value ? "(?>(?://(?:" + slot + "(?=[/:?\\[{]|$))?(?:\\$\\{[^}]+}|[^/?\\[&{])*)+)(?:" + run +
                    ")?|" + run : "(" + atom + ")+";
            // a template inside the brackets computes entries, and its expression may contain a ]
            // (lst[${[int,int]}]), so the bracket reads a template whole before it looks for its close
            return Pattern.compile(SPAN_PREFIX + "((?<scheme>\\$\\{[^}]+}|[^:/.]+):)?" + "(//((?<host>\\$\\{[^}]+}|" + IP_LITERAL +
                                           "|" + HOST_NAME + "|(?<=://)(?=/|$))(:(?<port>\\$\\{[^}]+}|\\d+))?))?" +
                                           "(?<path>" + path + ")?" + "(\\[(?<poly>(?:\\$\\{[^}]+}|[^]])++)])?" +
                                           "((?<!\\$)\\{(?<coefficient>[^}\\]]+)})?" + "(\\?" + "((?<rng>[^<&]+)<=(?<dom>[^&?]+))?" +
                                           "&?" + "(?<query>.+)?)?");
        }

        // The String -> fURI cache is not a grammar rule, so it is not here: see fURICache, whose only caller is
        // Singleton.of(String) below.
        public static final fURI ALL = new XXXPXXXfURI(List.of("#"));
        public static final fURI WILD_ONE = new XXXPXXXfURI(List.of("+"));
        public static final fURI NOOBJ =
                fURI.of(null, null, null, -1, List.of(), List.of("noobj"), cInt.ZERO(), List.of(), Map.of(), null);

        public static fURI empty() {
            return XXXXXXXfURI.INSTANCE;
        }

        public static fURI f(final String furi) {
            return null == furi || furi.isEmpty() ? Singleton.empty() : of(furi);
        }

        public static fURI f(final int index) {
            return f("" + index);
        }

        public static fURI f() {
            return f(null);
        }

        /**
         * The cache entry point: the interned fURI for a string. Identity is stable across calls —
         * {@code of(s) == of(s)} — which is what lets the cached instance's lazy derivations be shared and gives
         * {@link #equals} a reference-equality fast path. The caching policy itself (bounds, generations) lives in
         * {@link fURICache}; all this has to do is hand it the key and the parser.
         */
        public static fURI of(final String furi) {
            if (null == furi || furi.isEmpty()) return Singleton.empty();
            final String furiParse =
                    furi.startsWith("<") && furi.endsWith(">") ? furi.substring(1, furi.length() - 1) : furi;
            if (furiParse.isEmpty()) return Singleton.empty();
            return fURICache.cached(furiParse, Singleton::parse);
        }

        /**
         * Read a serialized value, including unbracketed values written with a trailing traversal point.
         */
        public static fURI storedValueOf(final String source) {
            return source.startsWith("<") && source.endsWith(">") ? valueOf(source) : f(source);
        }

        /**
         * Read a uri value. A data segment takes a point before its name and a span after it.
         */
        public static fURI valueOf(final String source) {
            if (null == source || source.indexOf('{') < 0) return f(source);
            final String body = source.startsWith("<") && source.endsWith(">")
                    ? source.substring(1, source.length() - 1) : source;
            if (body.contains("::")) {
                final Matcher address = FURI_PATTERN.matcher(body);
                if (address.matches() && address.group(COEFFICIENT) != null) {
                    final fURI located = f(body);
                    if (Helper.positions(located).isEmpty()) return located;
                }
            }
            return parse(body, true);
        }

        /**
         * Realize the points and spans on a value’s data segments once its templates have expanded.
         */
        public static fURI segmentCoefficients(final fURI value) {
            if (value.hasTemplates()) return value;
            final List<String> data = Helper.positions(value);
            if (data.stream().anyMatch(segment -> segment.indexOf('{') >= 0 && NESTED_SEGMENT_SPAN.matcher(segment).find()))
                return Helper.sum(Helper.branches(value, true).stream());
            List<List<String>> words = new ArrayList<>();
            words.add(new ArrayList<>());
            cInt point = value.p();
            boolean changed = false;
            for (final String segment : data) {
                final Matcher slot = VALUE_SEGMENT.matcher(segment);
                if (segment.indexOf('{') < 0 || !slot.matches()) {
                    for (final List<String> word : words) word.add(segment);
                    continue;
                }
                changed = true;
                if (slot.group(1) != null) point = point.mult(cInt.of(slot.group(1)));
                final String atom = slot.group(2);
                final cInt span = null == slot.group(3) ? cInt.ONE() : cInt.of(slot.group(3));
                if (null == span.min() || null == span.max()) {
                    for (final List<String> word : words) word.add(atom + "{" + span + "}");
                    continue;
                }
                final long[] powers = Typer.Helper.unfolds(Typer.UNFOLD_URI, span).toArray();
                Typer.Helper.unfolds(Typer.UNFOLD_URI, (long) words.size() * powers.length);
                final List<List<String>> expanded = new ArrayList<>();
                for (final List<String> prefix : words) {
                    for (final long power : powers) {
                        final List<String> word = new ArrayList<>(prefix);
                        word.addAll(Collections.nCopies(Math.toIntExact(Math.abs(power)), atom));
                        expanded.add(word);
                    }
                }
                words = expanded;
            }
            if (!changed) return value;
            final fURI weighted = value.p(point);
            if (words.size() == 1) return Helper.rewritten(weighted, words.getFirst());
            return Helper.sum(words.stream().map(word -> Helper.rewritten(weighted, word)));
        }

        /**
         * The root branch a host branch writes when a member of it holds a {@code //}, a route or a host whose data holds
         * one ({@code //{a//b,c}/x} is {@code {//a//b,//c}/x}): each member led by the transport's scheme and the {@code //}
         * they share, behind its point if it has one. A brace that opens a member is its point only before a name: before
         * a {@code //} it is the member's own branch of hosts, a numeric one too ({@code //{{0,1}//2,3}/x} is
         * {@code //0//2/x + //1//2/x + //3/x}). Null when the text opens with no host branch, or no member of it holds a
         * {@code //}.
         */
        private static String routeBranch(final String text) {
            final int open = text.indexOf("//{");
            if (-1 == open || (0 < open && !text.substring(0, open).matches("[^:/.{}\\[\\]?&]+:"))) return null;
            int close = open + 2;
            for (int depth = 0; close < text.length(); close++) {
                depth += '{' == text.charAt(close) ? 1 : '}' == text.charAt(close) ? -1 : 0;
                if (0 == depth) break;
            }
            if (close >= text.length()) return null;
            final List<String> members = splitBranchElements(text.substring(open + 3, close));
            if (members.stream().noneMatch(member -> member.contains("//"))) return null;
            final String lead = text.substring(0, open) + "//";
            return members.stream().map(member -> {
                final int brace = Helper.leadingCoefficient(member);
                final int point = -1 == brace || brace + 1 == member.length() || '/' == member.charAt(brace + 1) ? -1 : brace;
                return member.substring(0, point + 1) + lead + member.substring(point + 1);
            }).collect(Collectors.joining(",", "{", "}")) + text.substring(close + 1);
        }

        /**
         * THE ENTRIES OF A BRACKET'S TEXT, cut as the parse cuts them. AN EMPTY BRACKET (Marko, 2026-12-15): {@code [,]} is a
         * bracket of no entries, the poly "," that polyParsed reads as the empty lst (person[,] fibers no slot), never no
         * bracket. A template is one atom of an entry, whatever commas and brackets its expression contains
         * ({@code lst[${[a,b].plus([c,d])}]}): it is set aside while the entries are cut and put back in its entry, unless
         * the text contains the character that stands in for it, which is then cut as written. Null when no entry is cut.
         */
        public static List<String> polyEntries(final String text) {
            if (",".equals(text.trim())) return new ArrayList<>(List.of(","));
            final List<String> expressions = new ArrayList<>();
            final String cut = text.contains("${") && text.indexOf(PLACEHOLDER_TEMPLATE) < 0 ?
                    TEMPLATE_PATTERN.matcher(text).replaceAll(found -> {
                        expressions.add(found.group());
                        return String.valueOf(PLACEHOLDER_TEMPLATE);
                    }) : text;
            List<String> entries = null;
            int expression = 0;
            final Matcher entry = POLY_PATTERN.matcher(cut);
            while (entry.find()) {
                if (null == entries) entries = new ArrayList<>();
                if (null == entry.group(POLY)) continue;
                if (expressions.isEmpty()) {
                    entries.add(entry.group(POLY));
                    continue;
                }
                final StringBuilder restored = new StringBuilder();
                for (final char ch : entry.group(POLY).toCharArray())
                    if (PLACEHOLDER_TEMPLATE == ch) restored.append(expressions.get(expression++));
                    else restored.append(ch);
                entries.add(restored.toString());
            }
            return entries;
        }

        /**
         * Parse a uri string with no recourse to the intern pool — the pre-cache path. Called by {@link #of(String)}
         * on a miss; retained as package-private so fURIPerformanceTest can measure the cached and uncached paths
         * against each other in one JVM.
         */
        static fURI parse(final String furiParse) {
            return parse(furiParse, false);
        }

        private static fURI parse(final String furiParse, final boolean value) {
            if ("{0}".equals(furiParse)) return Singleton.NOOBJ;

            if ("/".equals(furiParse))
                return fURI.of(null, null, null, -1, List.of(), List.of("", ""), cInt.ONE(), List.of(), Map.of(), null);

            // A HOST BRANCH WHOSE MEMBERS ARE ROUTES IS A SUM OF ROUTES (issue 9 of the probe, 2026-12-10), as a data
            // branch of words is a sum of words: //{earth//moon,mars//{phobos,deimos}}/radius is //earth//moon/radius,
            // //mars//phobos/radius and //mars//deimos/radius, each member a route whose own braces expand in turn. It is
            // read as the root branch of those routes; a branch of names stays the host's
            final String routes = routeBranch(furiParse);
            if (null != routes) return parse(routes, value);

            // Quick check: does this fURI contain templates?
            final boolean hasTemplates = furiParse.contains("${");
            final Matcher matcher = hasTemplates ? (value ? VALUE_TEMPLATE_PATTERN : FURI_TEMPLATE_PATTERN).matcher(furiParse) :
                    (value ? VALUE_PATTERN : FURI_PATTERN).matcher(furiParse);

            if (!matcher.matches()) {
                // a closed nested list cannot be captured by the strict poly group, so report the poly rule rather
                // than a generic parse failure when that is what the text is trying to write
                if (Helper.nestedPolyBracket(furiParse)) throw Helper.polyTypeError("nested '['", furiParse);
                throw MTronException.of("unable to parse %s to a furi: %s", furiParse, furiParse);
            }
            final String scheme = matcher.group(SCHEME);
            final String host = matcher.group(HOST);
            // THE CROSSROADS (ruling 7): a location and its data that hold a dot read as moves first, and the normal
            // form they fold to is what is parsed. RFC 3986 reads a uri wherever it can (Marko, 2026-12-04: "stick to
            // RFC if possible and natural"), so a scheme's text folds only where it writes a metatron location, a
            // machine part after its host, its scheme kept on its first host (ws://h::a::/x//.//e is ws://h//e::a::/x);
            // https://h/docs//./x, fs:a//.//b and file:///a//./b read as RFC 3986 reads them. A leading //.. stays as
            // written: it goes back past this text's own hosts, which only a trail answers
            // (docs/design/furi-location-data.md §15)
            final boolean locatable = (null == scheme ||
                    (null != host && !host.isEmpty() && null != matcher.group(PATH) &&
                            matcher.group(PATH).startsWith("::"))) && !hasTemplates && !"..".equals(host) &&
                    null != matcher.group(PATH);
            if (locatable && furiParse.contains("::{") && furiParse.contains("..")) {
                final fURI distributed =
                        distributed(furiParse, null == host ? matcher.start(PATH) : matcher.start(HOST) - 2,
                                    matcher.start(PATH), matcher.end(PATH));
                if (null != distributed) return distributed;
            }
            if (locatable && (furiParse.contains("//.") || furiParse.contains("::."))) {
                final int from = null == host ? matcher.start(PATH) : matcher.start(HOST) - 2;
                final String location = furiParse.substring(from, matcher.end(PATH));
                final Tuple.Pair<String, Integer> folded = crossroads(location);
                if (null != scheme && !folded.get0().startsWith("//"))
                    throw MTronException.of("%s goes back past its transport's host, and a transport names a host",
                                            furiParse);
                // A WALK PAST THE ROOT REACHES THE ANTI-MACHINE (Marko, 2026-12-05: "the furi level should return the
                // negatively spanned uri"): the location carries its span -n after n steps, and only a use of the
                // location as a machine refuses it
                if (!folded.get0().equals(location) || 0 < folded.get1()) {
                    final fURI parsed = parse(furiParse.substring(0, from) + folded.get0() +
                                                      furiParse.substring(matcher.end(PATH)), value);
                    return 0 == folded.get1() ? parsed : parsed.s(parsed.s().mult(cInt.of(-folded.get1())));
                }
            }
            final String portStr = matcher.group(PORT);
            final int port =
                    portStr == null ? -1 : (hasTemplates && portStr.contains("${") ? -1 : Integer.parseInt(portStr));
            // a scheme with no authority names opaque data (RFC 3986), so only a location's text holds a machine part
            final String pathGroup = matcher.group(PATH);
            final Tuple.Pair<List<String>, String> located =
                    null == pathGroup || hasTemplates || (null != scheme && null == host) ?
                            Tuple.Pair.with(List.of(), pathGroup) : machineOf(pathGroup);
            final String pathStr = located.get1();
            final boolean templatePath = null != pathStr && hasTemplates && pathStr.contains("${");
            final List<String> path = null == pathStr ? List.of() :
                    templatePath ? List.of(pathStr) : splitPath(pathStr);
            if (null != pathStr) {
                if (!templatePath && pathStr.endsWith("/")) path.add("");
                if (path.stream().allMatch(String::isEmpty)) {
                    path.clear();
                }
            }
            final String polyStr = matcher.group(POLY);
            final List<String> poly = null == polyStr ? null : polyEntries(polyStr);
            if (value && null != pathStr && null == polyStr && pathStr.endsWith("}") &&
                    null != matcher.group(COEFFICIENT) && !path.isEmpty() &&
                    VALUE_SEGMENT.matcher(path.getLast()).matches())
                throw MTronException.of("two spans on the same uri segment: %s", pathStr);
            final cInt written = matcher.group(COEFFICIENT) == null ? cInt.ONE() : cInt.of(matcher.group(COEFFICIENT));
            // A LOCATION'S POINT FOLLOWS ITS CLOSING (::a::{2}), as a path's follows its last segment (/a{2}): a last
            // label that is a whole number in braces, with no data after it, is the point of the location before it,
            // never a part, so a sum's ::a:: + ::a:: reads back as written
            final List<String> labels = located.get0();
            // ... save after a host's bare root, which is written as the host itself (ruling 1): //h::{2} stays the
            // label it is. That was so when a point after a host read as part of the host's name; since HOST_NAME
            // (2026-12-11), //h{2} reads as //h at the point 2
            final boolean pointed = 1 < labels.size() && (null == pathStr || pathStr.isEmpty()) &&
                    POINT_LABEL_PATTERN.matcher(labels.getLast()).matches() && !(null != host && 2 == labels.size());
            final cInt coefficient =
                    pointed ? written.mult(cInt.of(labels.getLast().substring(1, labels.getLast().length() - 1))) :
                            written;
            final List<String> machine = pointed ? new ArrayList<>(labels.subList(0, labels.size() - 1)) : labels;
            if (pointed && 1 < machine.size()) machine.add("");
            final cInt span = matcher.group(SPAN) == null ? null : cInt.of(matcher.group(SPAN));
            final String queryStr = matcher.group(QUERY);
            final String dom = matcher.group(DOM);
            final String rng = matcher.group(RNG);
            final Map<String, String> query;
            if (dom != null || rng != null || queryStr != null) {
                // the parser builds the canonical map directly: the shorthand's dom/rng are written in normal-form position
                // whatever order the grammar captured them in, and the explicit `&` tail is already sorted
                final SortedMap<String, String> parsedQuery = AbstractfURI.sortedQ();
                if (dom != null) parsedQuery.put(DOM, dom);
                if (rng != null) parsedQuery.put(RNG, rng);
                if (queryStr != null) parsedQuery.putAll(parseQuery(queryStr));
                query = parsedQuery;
            } else {
                query = Map.of();
            }

            // Extract templates if present
            final List<Tuple.Pair<Component, String>> templates =
                    hasTemplates ? extractTemplates(scheme, host, portStr, pathStr, queryStr) : null;

            final fURI parsed = fURI.of(span, scheme, host, port, machine, path, coefficient, poly, query, templates);
            return value ? segmentCoefficients(parsed) : parsed;
        }

        /**
         * A BRANCH IN THE MACHINE PART DISTRIBUTES OVER THE DOTS THAT MEET IT (ruling 18, Marko 2026-12-05: "a branch
         * distributes", and "a/{b,c}/.. is {2}a"): a braced label that a later {@code ..} pops, or one that holds a
         * {@code ..} itself, is the sum of its terms, each parsed, and so folded, alone. {@code ::a::{b,c}::..} is
         * {@code ::a::} twice, {@code ::a::{2}}; {@code ::a::{..,b}::} is {@code ::} and {@code ::a::b::}; a term's point
         * goes with it ({@code {{2}b,c}}). The fold itself says whether a label is popped: the brace is read as one plain
         * label, and a label gone from the folded text was popped. A brace no dot meets stays a brace.
         *
         * @return the sum of the terms, or {@code null} when no brace in the location is to be distributed
         */
        private static fURI distributed(final String furiParse, final int from, final int pathStart, final int end) {
            final String location = furiParse.substring(from, end);
            // THE MACHINE PART THE LOCATION LEADS WITH, read as machineOf reads it: a brace in the data is the data's,
            // where a :: is any other character (/a/Data::{x,..}), and the data's dots fold in resolve()
            final int lead = furiParse.startsWith("::", pathStart) ? pathStart :
                    furiParse.startsWith("~::", pathStart) ? pathStart + 1 : -1;
            if (-1 == lead || location.contains(PLACEHOLDER_LABEL)) return null;
            int machineEnd = lead;
            while (machineEnd < end && furiParse.startsWith("::", machineEnd)) {
                machineEnd += 2;
                for (int depth = 0; machineEnd < end && (0 != depth ||
                        ('/' != furiParse.charAt(machineEnd) && ':' != furiParse.charAt(machineEnd))); machineEnd++)
                    depth += '{' == furiParse.charAt(machineEnd) ? 1 : '}' == furiParse.charAt(machineEnd) ? -1 : 0;
            }
            for (int open = furiParse.indexOf("::{", lead);
                 open >= 0 && open < machineEnd; open = furiParse.indexOf("::{", open + 1)) {
                // the brace whole, as a label only when it is the whole label: a / or a : ends it, or the text does
                int close = open + 2;
                for (int depth = 0; close < machineEnd; close++) {
                    depth += '{' == furiParse.charAt(close) ? 1 : '}' == furiParse.charAt(close) ? -1 : 0;
                    if (0 == depth) break;
                }
                if (close >= machineEnd ||
                        (close + 1 < end && '/' != furiParse.charAt(close + 1) && ':' != furiParse.charAt(close + 1)))
                    continue;
                final String body = furiParse.substring(open + 3, close);
                // a .. anywhere in the brace, behind a term's point or in a nested brace, is a term that traversals
                if (!DOTS_LABEL_PATTERN.matcher(body).find()) {
                    if (!location.contains("::.")) continue;
                    final boolean popped;
                    try {
                        popped = !crossroads(furiParse.substring(from, open + 2) + PLACEHOLDER_LABEL +
                                                     furiParse.substring(close + 1, end)).get0().contains(PLACEHOLDER_LABEL);
                    } catch (final MTronException refused) {
                        // what the fold refuses is refused as written, by the parse that follows
                        return null;
                    }
                    if (!popped) continue;
                }
                // each term in the brace's place, with its point: an empty term is the location without the label,
                // closed unless what follows brings its own closing
                final String before = furiParse.substring(0, open);
                final String after = furiParse.substring(close + 1);
                return fURI.Helper.sum(splitBranchElements(body).stream().map(term -> {
                    final int point = term.startsWith("{") ? term.indexOf('}') : -1;
                    final boolean pointed =
                            0 < point && COEFFICIENT_BODY_PATTERN.matcher(term.substring(1, point)).matches();
                    final String label = pointed ? term.substring(point + 1) : term;
                    final fURI parsed =
                            f(before + (!label.isEmpty() ? "::" + label : after.startsWith("::") ? "" : "::") + after);
                    return pointed ? parsed.p(parsed.p().mult(cInt.of(term.substring(1, point)))) : parsed;
                }));
            }
            return null;
        }

        /**
         * THE CROSSROADS (docs/design/furi-location-data.md §4, ruling 7): a location and its data read as moves along
         * three dimensions, the network, the machine and the data. A {@code .} is "here" on the dimension its delimiter
         * names. On the dimension the text is on it is a no-op ({@code //a//.//e} is {@code //a//e}, {@code ::a::.::c::} is
         * {@code ::a::c::}); on one the text already passed it is the crossroads, after which each part is a move from here
         * along its own dimension, the other two riding along:
         * <ul>
         *   <li>{@code //e} appends e, as the last host names it, connected from that host's root, so the machine moves on
         *       to e ({@code //a::b::/c/d//.//e} is {@code //a//e::b::/c/d});</li>
         *   <li>{@code //..} drops the last host, the machine riding back
         *       ({@code //e::a::b::/d/e/f//.//..//f} is {@code //f::a::b::/d/e/f});</li>
         *   <li>{@code ::x::} sets the machine from the host's root, {@code ~::x::} goes below it, {@code ~::x} names here's
         *       part x, {@code ::..} goes up to a machine, and {@code ~::} alone is here, no move (ruling 11);</li>
         *   <li>{@code /x} sets the data, and {@code :x} sets a variable, which hangs from the root when the host wrote
         *       no machine part ({@code //a/c::.:v} is {@code //a:::v}).</li>
         * </ul>
         * Written without a crossroads, a route is as it was taken: {@code //..} drops a hop with its machine part
         * ({@code //0::a::b:://1::c::d:://..} is {@code //0::a::b::}). A {@code ..} past what the text wrote stays a reference
         * below here ({@code ~::..}), and each one past the root is counted: the location reached is the anti-machine, the
         * root's span -n after n steps ({@code ::..} is {@code {-1}::}, ruling 18 as Marko refined it 2026-12-05), which
         * the parse writes into the span and whatever needs a machine there refuses. Past the data only a crossroads is a
         * move (ruling 6). The answer is the normal form's text, its crossroads and its no-op dots folded, with the steps
         * taken past the root. Refused: going back past the text's own first host, which only a trail answers; a machine
         * below here moved onto a host, where here is not; a variable right after a host, where a colon reads a port; and a
         * later hop's variable, which waits for §8.
         */
        private static Tuple.Pair<String, Integer> crossroads(final String text) {
            final List<String> hosts = new ArrayList<>(Collections.singletonList(null)); // the reader's own stop first
            final List<List<String>> machines = new ArrayList<>(Collections.singletonList(null));
            final StringBuilder data = new StringBuilder();
            boolean relative = false;
            boolean moving = false; // past a crossroads, every part is a move
            boolean fresh = true; // the next ::label opens a machine part from the host's root
            int dimension = 0; // 0 the network, 1 the machine, 2 the data
            int pastRoot = 0; // the steps taken above the root, the anti-machine's negated span
            int i = 0;
            while (i < text.length()) {
                if (2 == dimension) {
                    // data runs on to the next crossroads, a //. or ::. outside braces (ruling 6)
                    int at = i;
                    for (int depth = 0; at < text.length(); at++) {
                        depth += '{' == text.charAt(at) ? 1 : '}' == text.charAt(at) && 0 < depth ? -1 : 0;
                        if (0 == depth && (text.startsWith("//.", at) || text.startsWith("::.", at)) &&
                                (at + 3 == text.length() || '/' == text.charAt(at + 3) || ':' == text.charAt(at + 3) ||
                                        text.startsWith("~::", at + 3))) break;
                    }
                    data.append(text, i, at);
                    if (at == text.length()) break;
                    dimension = text.startsWith("//", at) ? 0 : 1;
                    // here on the machine, where a host wrote none, is that host's root
                    if (1 == dimension && null != hosts.getLast() && null == machines.getLast())
                        machines.set(machines.size() - 1, new ArrayList<>(List.of("")));
                    moving = true;
                    fresh = true;
                    i = at + 3;
                } else if (text.startsWith("//", i)) {
                    // an authority as a uri reads one: a host, an IP literal's colons its own, and at most a numeric
                    // port
                    int end = i + 2;
                    if (end < text.length() && '[' == text.charAt(end))
                        end = Math.max(end + 1, text.indexOf(']', end) + 1);
                    while (end < text.length() && "?[&<>:/".indexOf(text.charAt(end)) < 0) end++;
                    if (end + 1 < text.length() && ':' == text.charAt(end) && Character.isDigit(text.charAt(end + 1)))
                        for (end++; end < text.length() && Character.isDigit(text.charAt(end)); end++)
                            ;
                    final String authority = text.substring(i + 2, end);
                    i = end;
                    if (".".equals(authority)) moving |= 0 != dimension;
                    else if ("..".equals(authority)) {
                        if (1 == hosts.size())
                            throw MTronException.of("%s goes back past its own first host, which only a trail answers",
                                                    text);
                        hosts.removeLast();
                        final List<String> back = machines.removeLast();
                        if (moving) machines.set(machines.size() - 1, back);
                    } else {
                        final List<String> carried = moving ? machines.set(machines.size() - 1, null) : null;
                        if (null != carried && "~".equals(carried.getFirst()))
                            throw MTronException.of("%s moves a machine below here onto a host, where here is not",
                                                    text);
                        hosts.add(authority);
                        machines.add(carried);
                        fresh = true;
                    }
                    dimension = 0;
                } else if (text.startsWith("::", i) || text.startsWith("~::", i)) {
                    if ('~' == text.charAt(i)) {
                        if (null == machines.getLast())
                            machines.set(machines.size() - 1, new ArrayList<>(List.of("~")));
                        fresh = false;
                        i++;
                        // here alone names no move: the :: after ~ is the anchor's own, never a closing (~:: after a
                        // crossroads leaves the part or machine stood on as it is)
                        if (text.startsWith("::", i) && (i + 2 == text.length() || '/' == text.charAt(i + 2) ||
                                (':' == text.charAt(i + 2) && !text.startsWith("::", i + 2)))) i += 2;
                    }
                    while (text.startsWith("::", i)) {
                        int end = i + 2;
                        for (int brace = 0; end < text.length() &&
                                (0 != brace || ('/' != text.charAt(end) && ':' != text.charAt(end))); end++)
                            brace += '{' == text.charAt(end) ? 1 : '}' == text.charAt(end) ? -1 : 0;
                        final String label = text.substring(i + 2, end);
                        i = end;
                        if (".".equals(label)) {
                            // here on the machine dimension: the :: before the dot closed the label it follows, so
                            // ::a::. is ::a::, as RFC 3986 folds /a/. to /a/
                            final List<String> machine = machines.getLast();
                            if (null != machine && 1 < machine.size() && !machine.getLast().isEmpty() &&
                                    !"..".equals(machine.getLast())) machine.add("");
                            continue;
                        }
                        // A MACHINE CLOSES WITH :: (ruling 11): a closed machine's list ends in "", and a label left
                        // unclosed is a part; the anchor alone and a .. reference below here (~::..) are machines
                        // without one. A label goes on below a closed machine, and an empty one closes the machine it
                        // ends
                        if ((fresh && !"..".equals(label)) || null == machines.getLast())
                            machines.set(machines.size() - 1, new ArrayList<>(List.of("")));
                        final List<String> machine = machines.getLast();
                        if (1 < machine.size() && machine.getLast().isEmpty() && !label.isEmpty()) machine.removeLast();
                        if ("..".equals(label)) {
                            // up from the machine the text stands on, to a machine: past what the text wrote, a
                            // reference below here stays as written, and up from the root is a step into the
                            // anti-machine (Marko, 2026-12-05: "it's {-n} for each backwards step past the root"),
                            // counted, not refused here
                            if (1 < machine.size() && !"..".equals(machine.getLast())) machine.removeLast();
                            else if ("~".equals(machine.getFirst())) machine.add(label);
                            else pastRoot++;
                            if (1 < machine.size() && !"..".equals(machine.getLast())) machine.add("");
                        } else if (!label.isEmpty() ||
                                (1 < machine.size() && !machine.getLast().isEmpty() && !"..".equals(machine.getLast())))
                            machine.add(label);
                        fresh = false;
                    }
                    dimension = 1;
                } else {
                    // the data opens: from a crossroads it is set anew, and a single colon opens a variable, which
                    // hangs from a machine part, as right after a host a colon reads a port (§8)
                    if (':' == text.charAt(i) && null != hosts.getLast() && null == machines.getLast())
                        throw MTronException.of("%s puts a variable right after a host, where a colon reads a port",
                                                text);
                    if (moving) data.setLength(0);
                    relative = '/' != text.charAt(i);
                    i += ':' == text.charAt(i) ? 1 : 0;
                    dimension = 2;
                }
            }
            final StringBuilder normal = new StringBuilder();
            for (int h = 0; h < hosts.size(); h++) {
                if (null != hosts.get(h)) normal.append("//").append(hosts.get(h));
                // after a host its bare root is the host itself (ruling 1), written only for a variable to hang from
                final List<String> machine = machines.get(h);
                if (null != machine && !(null != hosts.get(h) && 1 == machine.size() && machine.getFirst().isEmpty() &&
                        !(relative && !data.isEmpty() && h == hosts.size() - 1)))
                    normal.append(Helper.machineText(machine));
            }
            if (!data.isEmpty()) {
                if (relative && 2 < hosts.size())
                    throw MTronException.of("%s gives a later hop a variable, which waits for the variables of §8",
                                            text);
                normal.append(!relative ? "" : null != machines.getLast() ? ":" : null != hosts.getLast() ? ":::" : "")
                        .append(data);
            }
            return Tuple.Pair.with(normal.toString(), pastRoot);
        }

        /**
         * THE MACHINE PART A LOCATION LEADS WITH (docs/design/furi-location-data.md): the text after the authority, or the
         * uri's whole text, opens with {@code ::} from the root or {@code ~::} from here, then one label after each
         * {@code ::}, a brace whole ({@code ::a::{b,c}}). It ends at the data: a {@code /} opens absolute data
         * ({@code ::a::/x}), a single {@code :} a variable, data relative from there ({@code ::a:::c/d}), and a {@code //} a
         * later hop. Past it a {@code ::} is data like any other character, as RFC 3986 reads a path: file names and links
         * hold them ({@code fs:/usr/share/man/man3/Data::Dumper.3perl.gz}, {@code https://metacpan.org/pod/Data::Dumper}).
         */
        private static Tuple.Pair<List<String>, String> machineOf(final String text) {
            final int open = text.startsWith("::") ? 0 : text.startsWith("~::") ? 1 : -1;
            if (-1 == open) return Tuple.Pair.with(List.of(), text);
            final List<String> machine = new ArrayList<>();
            machine.add(0 == open ? "" : "~");
            int i = open;
            while (text.startsWith("::", i)) {
                final int start = i += 2;
                for (int brace = 0;
                     i < text.length() && (0 != brace || ('/' != text.charAt(i) && ':' != text.charAt(i))); i++)
                    brace += '{' == text.charAt(i) ? 1 : '}' == text.charAt(i) ? -1 : 0;
                final String label = text.substring(start, i);
                if (label.isEmpty() && text.startsWith("::", i))
                    throw MTronException.of("an empty machine label in %s", text);
                // a closing :: makes the labels before it a machine (ruling 11): ::a:: is machine a and ::a its part a,
                // while the anchor alone is a machine already (::, ~::)
                if (!label.isEmpty() || 1 < machine.size()) machine.add(label);
            }
            // a single colon after the machine part opens a variable, the data relative from there
            return Tuple.Pair.with(machine, text.startsWith(":", i) ? text.substring(i + 1) : text.substring(i));
        }

        /**
         * A PATH CUT FROM ITS TEXT as the parser cuts one: split at depth zero ({@link #splitPath}), a final {@code /} an
         * empty last segment, and all empty none. The text is cut alone, never parsed as a uri, which would read a
         * route's leading {@code //1} as an authority and a prefix path's {@code //g:V} as a host and its port: a term of
         * a sum ({@code Helper.branches}) and a sum's own path ({@code Helper.pathSum}) are cut so.
         */
        private static List<String> pathOf(final String pathStr) {
            final List<String> path = splitPath(pathStr);
            if (pathStr.endsWith("/")) path.add("");
            if (path.stream().allMatch(String::isEmpty)) path.clear();
            return path;
        }

        /**
         * Splits a path string on {@code /} at depth zero only — a {@code /} inside a {@code {…}} branch (a sub-path
         * element, e.g. {@code {b/c,d/e}}) or inside {@code ${…}} stays part of its segment. The naive
         * {@code String.split("/")} would slice a branch like {@code {b/c,d/e}} into {@code ["{b", "c,d", "e}"]}.
         * Each branch segment is then normalized as a set: a singleton collapses to its atom, and a leading {@code /}
         * on an element is a separator (hoisting into a leading empty segment when it leads the branch).
         */
        private static List<String> splitPath(final String pathStr) {
            final List<String> raw = new ArrayList<>();
            int depth = 0;
            final StringBuilder sb = new StringBuilder();
            for (int i = 0; i < pathStr.length(); i++) {
                final char ch = pathStr.charAt(i);
                if ('{' == ch) depth++;
                else if ('}' == ch) depth = Math.max(0, depth - 1);
                if ('/' == ch && 0 == depth) {
                    raw.add(sb.toString());
                    sb.setLength(0);
                } else sb.append(ch);
            }
            // mimic String.split("/"): a trailing empty segment (a final `/`) is dropped — f(String) re-adds it when
            // the path string actually ends with `/`.
            if (sb.length() > 0 || raw.isEmpty()) raw.add(sb.toString());

            final List<String> segments = new ArrayList<>();
            for (int i = 0; i < raw.size(); i++) segments.addAll(normalizeBranch(raw.get(i), 0 == i));
            return segments;
        }

        /**
         * Normalizes one segment as a set of paths: a non-branch segment is itself. A branch segment ({@code {…}})
         * collapses a singleton ({@code {a}} → {@code a}). A leading branch whose every element is absolute is an
         * absolute path of relative elements, its marker hoisted into a leading empty segment ({@code <{/a,/b}/c>} →
         * {@code ["", {a,b}, c]}), unless those elements would read as a coefficient ({@code {/0,/1}} is not
         * {@code /{0,1}}). Any other branch keeps its elements verbatim: {@code {,/b}} is the empty uri and {@code /b},
         * and {@code a/{/b,/c}/d} is {@code [a, {/b,/c}, d]}. AN ELEMENT LEADING WITH {@code //} NAMES A HOST, a whole
         * uri and never an absolute path: {@code {//chibi/a,//ginger/a}} is the sum of two machines' {@code /a}, which
         * the hoist read as the paths {@code /chibi/a} and {@code /ginger/a}.
         */
        private static List<String> normalizeBranch(final String segment, final boolean leading) {
            if (segment.length() < 2 || segment.charAt(0) != '{' || segment.charAt(segment.length() - 1) != '}' ||
                    Helper.closingBrace(segment, 0) != segment.length() - 1)
                return List.of(segment);
            final List<String> elements = splitBranchElements(segment.substring(1, segment.length() - 1));
            final List<String> relative =
                    elements.stream().map(element -> element.startsWith("/") ? element.substring(1) : element).toList();
            final boolean absolute = leading &&
                    elements.stream().allMatch(element -> element.startsWith("/") && !element.startsWith("//")) &&
                    (1 == elements.size() || !COEFFICIENT_BODY_PATTERN.matcher(String.join(",", relative)).matches());
            final List<String> atoms = absolute ? relative : elements;
            final String branch = 1 == atoms.size() ? atoms.getFirst() : "{" + String.join(",", atoms) + "}";
            return absolute ? List.of("", branch) : List.of(branch);
        }

        /**
         * Splits a branch body on its top-level {@code ,}: a comma inside a nested branch or a poly stays in its
         * element, so {@code a[x,y],{b,c}/d} is two elements.
         */
        private static List<String> splitBranchElements(final String inner) {
            final List<String> elements = new ArrayList<>();
            int depth = 0;
            final StringBuilder sb = new StringBuilder();
            for (int i = 0; i < inner.length(); i++) {
                final char ch = inner.charAt(i);
                if ('{' == ch || '[' == ch) depth++;
                else if ('}' == ch || ']' == ch) depth = Math.max(0, depth - 1);
                if (',' == ch && 0 == depth) {
                    elements.add(sb.toString());
                    sb.setLength(0);
                } else sb.append(ch);
            }
            elements.add(sb.toString());
            return elements;
        }

        public static SortedMap<String, String> parseQuery(final String query) {
            if (null == query) return AbstractfURI.canonicalQ(null);
            final SortedMap<String, String> parsed = AbstractfURI.sortedQ();
            Map<String, StringJoiner> repeated = null;
            boolean collect = false;
            for (final String pair : Helper.splitQuery(query, '&')) {
                final int separator = pair.indexOf('=');
                final String key = AbstractfURI.decodeQueryComponent(separator < 0 ? pair : pair.substring(0, separator));
                final String value = separator < 0 ? "" : pair.substring(separator + 1);
                // Split before decoding so %3B contributes a literal semicolon to one term.
                final String written = value.indexOf('%') < 0 ? value : Helper.splitQuery(value, ';').stream()
                        .map(AbstractfURI::decodeQueryComponent).map(Helper::quoteQueryValue).collect(Collectors.joining(";"));
                final String previous = parsed.putIfAbsent(key, written);
                if (previous != null) {
                    if (repeated == null) repeated = new HashMap<>();
                    repeated.computeIfAbsent(key, k -> new StringJoiner(";").add(previous)).add(written);
                }
                collect |= previous != null || written.indexOf(';') >= 0 || written.startsWith("{");
            }
            if (repeated != null) repeated.forEach((key, sum) -> parsed.put(key, sum.toString()));
            if (collect) {
                parsed.replaceAll(Helper::canonicalQueryValue);
                parsed.values().removeIf(Objects::isNull);
            }
            return parsed;
        }

        /**
         * Pattern to match template expressions: ${...}
         * Captures the content inside the braces (without the ${ and } delimiters)
         */
        private static final Pattern TEMPLATE_PATTERN = Pattern.compile("\\$\\{([^}]+)}");

        /**
         * Pattern to match components of host
         **/
        private static final Pattern HOST_PATTERN =
                Pattern.compile("((?:[^.]+\\.)+)" + // group 2: subdomain (one or more labels ending with dot)
                                        "([^.]+\\.[^.]+)" + // group 3: registered domain (e.g. example.com)
                                        "(?::(\\d+))?"); // group 4: optional port

        /**
         * Extract all template expressions from URI components.
         * Returns a list of pairs containing the component type and the expression string.
         * Templates are extracted in order: SCHEME, HOST, PORT, PATH, QUERY
         *
         * @param schemeStr The scheme string (may contain ${...})
         * @param hostStr   The host string (may contain ${...})
         * @param portStr   The port string (may contain ${...})
         * @param pathStr   The path string (may contain ${...})
         * @param queryStr  The query string (may contain ${...})
         * @return List of (Component, expression) pairs, or null if no templates found
         */
        static List<Tuple.Pair<Component, String>> extractTemplates(final String schemeStr, final String hostStr,
                                                                    final String portStr, final String pathStr, final String queryStr) {
            final List<Tuple.Pair<Component, String>> templates = new ArrayList<>();

            // Extract templates from SCHEME
            if (schemeStr != null) {
                final Matcher schemeMatcher = TEMPLATE_PATTERN.matcher(schemeStr);
                while (schemeMatcher.find()) {
                    templates.add(Tuple.Pair.with(Component.SCHEME, schemeMatcher.group(1)));
                }
            }

            // Extract templates from HOST
            if (hostStr != null) {
                final Matcher hostMatcher = TEMPLATE_PATTERN.matcher(hostStr);
                while (hostMatcher.find()) {
                    templates.add(Tuple.Pair.with(Component.HOST, hostMatcher.group(1)));
                }
            }

            // Extract templates from PORT
            if (portStr != null) {
                final Matcher portMatcher = TEMPLATE_PATTERN.matcher(portStr);
                while (portMatcher.find()) {
                    templates.add(Tuple.Pair.with(Component.PORT, portMatcher.group(1)));
                }
            }

            // Extract templates from PATH
            if (pathStr != null) {
                final Matcher pathMatcher = TEMPLATE_PATTERN.matcher(pathStr);
                while (pathMatcher.find()) {
                    templates.add(Tuple.Pair.with(Component.PATH, pathMatcher.group(1)));
                }
            }

            // Extract templates from QUERY, but a signature's own (dom=, rng=, args=), computed as its call binds
            if (queryStr != null)
                for (final String template : Singleton.queryTemplates(queryStr))
                    templates.add(Tuple.Pair.with(Component.QUERY, template));

            return templates.isEmpty() ? null : templates;
        }
    }

    static boolean validatefURI(final fURI furi) {
        final String furiString = furi.toString();
        char last = '/';
        for (int i = 0; i < furiString.length(); i++) {
            char current = furiString.charAt(i);
            if ((current == '#' || current == '+') && last != '/') return false;
            if ((last == '#' || last == '+') && current != '/') return false;
            last = furiString.charAt(i);
        }
        return true;
    }

    static fURI of(final cInt span, final String scheme, final String host, final int port, final List<String> machine,
                   final List<String> written, final C<?, ?> coefficient, final List<String> poly,
                   final Map<String, String> query, final List<Tuple.Pair<Component, String>> given) {
        // THE ONE POLY GATE: every poly-bearing fURI is built here — string parse, poly(List), and every form's
        // derived uri — so the parameter-position rule is enforced once, on the way in.
        Helper.validatePoly(poly, scheme, host, port, written, coefficient, query);
        // ... and so the templates in its brackets are read here
        final List<Tuple.Pair<Component, String>> templates = Helper.polyTemplates(poly, given);
        // ... and the one host gate, for the authority and every later hop, each later hop written as the first is
        Helper.validateHost(host);
        final List<String> path = Helper.normalHops(written);
        final List<String> machines = Helper.machine(machine, scheme, host, path);
        // a machine part is rare until vids are locations: with a path, and a scheme and an authority, it has a form of
        // its own, and beside anything else it takes the full form
        if (!machines.isEmpty()) {
            if ((null != templates && !templates.isEmpty()) || (null != span && !span.isOne()) ||
                    (null != poly && !poly.isEmpty()) || (null != coefficient && !coefficient.isOne()) ||
                    (null != query && !query.isEmpty()))
                return new SAMPPCQTfURI(span, scheme, host, port, machines, path, poly, coefficient, query, templates);
            return null == host ? new XXMPXXXfURI(machines, path) : new SAMPXXXfURI(scheme, host, port, machines, path);
        }
        // a span is rare (a type's slot run), so only the full form carries the field
        if ((null != templates && !templates.isEmpty()) || (null != span && !span.isOne()))
            return new SAMPPCQTfURI(span, scheme, host, port, List.of(), path, poly, coefficient, query, templates);
        if (null != poly && !poly.isEmpty()) return new SAXPPCQfURI(scheme, host, port, path, poly, coefficient, query);
        if (null != coefficient && !coefficient.isOne()) {
            if (!query.isEmpty()) {
                if (null != poly && !poly.isEmpty())
                    return new SAXPPCQfURI(scheme, host, port, path, poly, coefficient, query);
                else return new SAXPXCQfURI(scheme, host, port, path, coefficient, query);
            } else {
                if (null == scheme && null == host) return new XXXPXCXfURI(path, coefficient);
                else if (null == host) return new SXXPXCXfURI(scheme, path, coefficient);
                else return new SAXPXCXfURI(scheme, host, port, path, coefficient);
            }
        } else {
            if (query.isEmpty()) {
                if (null != scheme) {
                    if (null == host) return new SXXPXXXfURI(scheme, path);
                    else return new SAXPXXXfURI(scheme, host, port, path);
                } else if (null == host) {
                    // the empty uri is one value: a pathless build is the singleton, which hashes as one
                    return null == path || path.isEmpty() ? Singleton.empty() : new XXXPXXXfURI(path);
                } else return new SAXPXXXfURI(null, host, port, path);
            } else {
                return new SAXPXCQfURI(scheme, host, port, path, coefficient, query);
            }
        }
    }
}
