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

package studio.phaseshift.metatron.furi.form;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Component.HOST;
import static studio.phaseshift.metatron.furi.fURI.Component.PORT;
import static studio.phaseshift.metatron.furi.fURI.Component.QUERY;
import static studio.phaseshift.metatron.furi.fURI.Component.SCHEME;
import static studio.phaseshift.metatron.furi.fURI.Singleton.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;


/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractfURI implements fURI {

    /**
     * The keys that lead the canonical query, in the order the instruction signature names them:
     * {@code inst?rng<=dom(args)} reads rng before dom, and {@code args} is the parenthesized tail.
     */
    private static final List<String> Q_LEAD = List.of(RNG, DOM, ARGS);

    /**
     * the root's machine part, which unlocated data meets a root-anchored pattern as (ruling 9): held once, as test() runs
     * on every routed address
     */
    private static final List<String> ROOT_MACHINE = List.of("");

    /**
     * THE query-order comparator, held as a constant so a map can be recognized as already being in normal form (a
     * {@code TreeMap} answers the very comparator it was built with) — which is what keeps a write path that already
     * produced a canonical map from sorting it a second time.
     */
    static final Comparator<String> Q_ORDER = AbstractfURI::compareQKeys;

    /**
     * An EMPTY query map in normal form — the map every query-bearing uri extends, and the answer for a uri that
     * carries no query at all.
     */
    public static SortedMap<String, String> sortedQ() {
        // TreeMap, not an immutable sorted copy: a TreeMap's iteration order is a function of the COMPARATOR, so no
        // put/remove/putAll — by us or by anyone holding qMap() — can produce a differently ordered query. The order
        // is enforced by the data structure, not by a convention every future construction path must remember.
        return new TreeMap<>(Q_ORDER);
    }

    /**
     * THE canonical query map: {@code query} in the normal form {@link #compareQKeys} defines. This is the one and
     * only way a q map enters a uri (every form with a query is a {@code SAXPXCQfURI}, whose constructor calls here),
     * so the order is established ONCE, at write time, and every later read — {@link #qString()} above all — is a
     * plain iteration with no comparator, sort or temporary list. {@code null} and empty are the shared empty sorted
     * map; a map already ordered by {@link #Q_ORDER} is adopted as is.
     */
    public static SortedMap<String, String> canonicalQ(final Map<String, String> query) {
        if (null == query || query.isEmpty())
            return Collections.emptySortedMap();
        if (query instanceof SortedMap<String, String> sorted && sorted.comparator() == Q_ORDER)
            return sorted;
        final SortedMap<String, String> canonical = sortedQ();
        query.forEach((key, value) -> {
            final String sum = fURI.Helper.canonicalQueryValue(key, value);
            if (sum != null) canonical.put(key, sum);
        });
        return canonical;
    }

    /**
     * A MUTABLE canonical map seeded with {@code query} — the accumulator for the write paths that add, remove or
     * merge query components ({@code q}, {@code plus}, {@code mult}, {@code removeQ}, {@code extend}, {@code addQ},
     * {@code copyQ}, {@code args}, {@link #qMap()}). The order is the map's own, so the mutation order cannot matter.
     */
    public static SortedMap<String, String> mutableQ(final Map<String, String> query) {
        final SortedMap<String, String> canonical = sortedQ();
        if (null != query)
            canonical.putAll(query);
        return canonical;
    }

    @Override
    public List<String> segments() {
        if (this.isEmpty())
            return List.of();
        final List<String> path = this.path();
        if (path.isEmpty() || (!path.getFirst().isEmpty() && !path.getLast().isEmpty()))
            return path;
        if (path.getFirst().isEmpty() && path.getLast().isEmpty() && path.size() > 1)
            return path.subList(1, path.size() - 1);
        if (path.getFirst().isEmpty())
            return path.subList(1, path.size());
        if (path.getLast().isEmpty())
            return path.subList(0, path.size() - 1);
        throw MTronException.of("invalid path: %s", path);
    }

    /**
     * {@link #segments()}'s size without building the sublist: the branches mirror segments() one for one, guard
     * included. The root {@code /} is the one-element path {@code [""]}, whose single blank is both the absolute and
     * the branch marker; without {@code size() > 1} it is dropped twice and the root answers -1.
     */
    @Override
    public int segmentLength() {
        if (this.isEmpty())
            return 0;
        final List<String> path = this.path();
        if (path.isEmpty() || (!path.getFirst().isEmpty() && !path.getLast().isEmpty()))
            return path.size();
        if (path.getFirst().isEmpty() && path.getLast().isEmpty() && path.size() > 1)
            return path.size() - 2;
        if (path.getFirst().isEmpty())
            return path.size() - 1;
        if (path.getLast().isEmpty())
            return path.size() - 1;
        throw MTronException.of("invalid path: %s", path);
    }


    @Override
    public fURI asAbsolute() {
        if (!this.path().isEmpty() && this.path().getFirst().isEmpty())
            return this;
        final List<String> newPath = new ArrayList<>(this.path());
        if (!newPath.isEmpty() && !newPath.getFirst().isEmpty())
            newPath.addFirst("");
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI asRelative() {
        if (this.path().isEmpty() || !this.path().getFirst().isEmpty())
            return this;
        final List<String> newPath = new ArrayList<>(this.path());
        if (!newPath.isEmpty() && newPath.getFirst().isEmpty())
            newPath.removeFirst();
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI asNode() {
        if (this.path().isEmpty() || !this.path().getLast().isEmpty())
            return this;
        final List<String> newPath = new ArrayList<>(this.path());
        if (!newPath.isEmpty() && newPath.getLast().isEmpty())
            newPath.removeLast();
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI asBranch() {
        if (!this.path().isEmpty() && this.path().getLast().isEmpty())
            return this;
        final List<String> newPath = new ArrayList<>(this.path());
        if (!newPath.isEmpty() && !newPath.getLast().isEmpty())
            newPath.add("");
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    /*
     * The canonical (dot-free) form, computed AT MOST ONCE per uri.
     *
     * A uri is compared and hashed far more often than it is created, and the canonical form is what equality
     * MEANS. resolve() used to be called from equals() (both sides, every comparison) and built a whole new fURI
     * whenever a dot was present — inside the resolver's inner loop that is not merely slow, it hangs: see
     * target/hang-stack.txt, where ScoringResolver.checkArgs -> Type.isRootType -> Objects.equals -> fURI.equals
     * -> resolve -> hasSentinel spun for 472s of CPU with a SHALLOW stack (a loop, not recursion).
     *
     * Both fields are volatile and the computation is pure, so a race between threads recomputes the same value
     * instead of corrupting one. `canonical` is written LAST: a reader that sees it is guaranteed to see
     * `dotFound` too, and folded() can then return the cached instance without touching the path at all. `normal`
     * is the branch normal form resolve() adds on request, and `equal` is the form equality and hashing compare
     * (equalForm()), so a uri expands its branches for a comparison once, not at every one.
     */
    private transient volatile fURI canonical;
    private transient volatile fURI normal;
    private transient volatile boolean dotFound;
    private transient volatile fURI equal;

    /*
     * The other cached-derivation slots, all pure functions of this instance's (final) fields, so a race can only
     * recompute the same value. `hash` and `string` are set last-after-compute so a reader either sees the finished
     * value or recomputes it. `hash` uses 0 as "not computed" and is never stored as 0 (a computed 0 becomes -1,
     * which satisfies the hashCode contract just as well and keeps the sentinel unambiguous).
     */
    private transient volatile int hash;
    private transient volatile String string;
    private transient volatile cInt count;
    private transient volatile fURI base;
    private transient volatile Boolean generic;
    private transient volatile Boolean branched;
    private transient volatile Boolean patterned;

    /**
     * THE NORMAL FORM, made only on request: the dot segments folded and the branches summed into their one written form
     * ({@link fURI.Helper#sum(java.util.stream.Stream)}), so {@code a/{c,b}}, {@code {a/b,a/c}} and {@code a{/b,/c}}
     * all resolve to {@code a/{b,c}}. Equality compares a uri that writes a sum by this form, so two written forms of one
     * sum are one uri (Marko, 2026-12-11, reversing 2026-11-08), and each keeps its written form.
     */
    @Override
    public fURI resolve() {
        if (!this.hasBranches())
            return this.folded();
        final fURI cached = this.normal;
        if (null != cached)
            return cached;
        // A BRANCH DISTRIBUTES OVER THE DOTS THAT MEET IT (Marko, 2026-12-05: "a/{b,c}/.. is {2}a"): each term's dots fold
        // before the terms are summed, so a .. that pops a branch counts every term it popped. A term is folded, never
        // resolved again: a term can still hold a brace its own branches() hands back whole (a coefficient that ends an
        // element, //h/{x{2},y}), and resolving it would recurse without end
        final fURI computed = fURI.Helper.sum(this.branches().map(term -> term instanceof AbstractfURI form ? form.folded() : term));
        this.normal = computed;
        return computed;
    }

    /**
     * The written form equality and hashing compare: the written form with its dots folded ({@link #folded()}), and when the
     * fold writes a sum ({@link fURI.Helper#writesASum}), the canonical sum of its terms ({@link #resolve()}), so two
     * written forms of one sum are one uri (Marko, 2026-12-11), a dotted one ({@code a/x/../{c,b}}) as its fold
     * ({@code a/{c,b}}) is, and an empty authority read as none ({@code file:///a} is {@code file:/a}; Marko,
     * 2026-12-24). Memoized.
     */
    private fURI equalForm() {
        final fURI cached = this.equal;
        if (null != cached)
            return cached;
        final fURI fold = this.folded();
        final fURI resolved = fURI.Helper.writesASum(fold) ? fold.resolve() : fold;
        // AN EMPTY AUTHORITY IS NONE (Marko, 2026-12-24: fs:#, fs: and fs:// are all empty authorities, "one uri"), so
        // file:///a is file:/a, as a/x/../b is a/b, and each still prints as it is written
        final fURI computed = "".equals(resolved.host()) && -1 == resolved.port() ? resolved.host(null) : resolved;
        this.equal = computed;
        return computed;
    }

    /**
     * This uri with its dot segments folded: the written form equality and hashing compare for a uri that writes no sum.
     * The fold is memoized with what it found, so {@link #hasDotSegments()} answers from the same pass.
     */
    private fURI folded() {
        final fURI cached = this.canonical;
        if (null != cached)
            return cached;
        if (this.isEmpty()) {
            this.dotFound = false;
            this.canonical = this;
            return this;
        }
        final List<String> folded = foldDotSegments(this.path());
        // Return `this` not merely when no dot was SEEN but when the fold CHANGES NOTHING. A leading `..` is
        // kept by the fold, so it survives with an identical path — and rebuilding an equal-but-fresh instance
        // there made resolve() non-idempotent (resolve(resolve(x)) != resolve(x) by identity) and cost an
        // allocation per call. Anything that reasons about whether a resolve changed the uri depends on this.
        final fURI canonical = (null == folded || folded.equals(this.path())) ? this : this.path(folded);
        this.dotFound = (null != folded); // `..` present but kept still IS a dot
        this.canonical = canonical;
        return canonical;
    }

    @Override
    public boolean hasDotSegments() {
        this.folded(); // answers both questions from the same pass, and caches it
        return this.dotFound;
    }

    @Override
    public boolean isGeneric() {
        // Consulted first thing on every RedirectTable.resolve (the big()/small() hot path) and pure in the path, so
        // the character scan is done once per uri rather than once per clone.
        final Boolean cached = this.generic;
        if (null != cached)
            return cached;
        final boolean computed = fURI.super.isGeneric();
        this.generic = computed;
        return computed;
    }

    @Override
    public boolean hasBranches() {
        // Asked of both sides of every test(), so an instset read asks it of every key its tables hold, and pure in the
        // host, machine, path and templates: the character scan is done once per uri
        final Boolean cached = this.branched;
        if (null != cached)
            return cached;
        final boolean computed = fURI.super.hasBranches();
        this.branched = computed;
        return computed;
    }

    /**
     * The folded segments, or null when nothing folds — i.e. when there is no `.` or `..` segment at all, which is
     * the common case and must stay allocation-free. A route's hops lead its path and are its location, never data
     * ({@link fURI.Helper#hopsEnd}), so the fold starts past them and a {@code ..} never pops one: {@code //1//2/../x}
     * keeps its {@code ..}, where popping the hop would write the route {@code //1//x}, and the step back
     * {@code //..//..} is two hops, not one folded away.
     */
    private static List<String> foldDotSegments(final List<String> path) {
        final int hops = fURI.Helper.hopsEnd(path);
        final int from = 1 < hops ? hops : 0;
        List<String> folded = null;
        for (int i = from; i < path.size(); i++) {
            final String seg = path.get(i);
            if (seg.equals(".")) {
                if (null == folded) folded = new ArrayList<>(path.subList(0, i)); // the `.` is dropped
                continue;
            }
            if (seg.equals("..")) {
                // materialize the prefix BEFORE deciding: a `..` must be able to pop a segment that precedes it,
                // whether or not an earlier `.`/`..` had already started the fold. Getting this wrong is silent —
                // the `..` is dropped and the path is returned unfolded, which reads as "the dot was ignored".
                if (null == folded) folded = new ArrayList<>(path.subList(0, i));
                if (folded.size() > from && !folded.getLast().equals("..")) {
                    // THE DATA ABSORBS AT ITS ROOT (RFC 3986: /.. is /, Marko 2026-12-11): an absolute path's root
                    // marker is no segment, so a `..` that meets it is dropped, never popping the path into a
                    // relative one (/a/../../b was the relative b)
                    if (!(0 == from && 1 == folded.size() && folded.getFirst().isEmpty()))
                        folded.removeLast();
                } else
                    folded.add(seg); // a leading `..`, or one after another `..`, is KEPT (a displacement)
                continue;
            }
            if (null != folded)
                folded.add(seg);
        }
        return (null == folded) ? null : List.copyOf(folded); // null <=> no `.` or `..` segment at all
    }

    @Override
    public fURI scheme(final String scheme) {
        return fURI.of(this.s(), scheme, this.host(), this.port(), this.machine(), this.path(), this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public String scheme() {
        return null;
    }

    @Override
    public fURI host(final String host) {
        return fURI.of(this.s(), this.scheme(), host, this.port(), this.machine(), this.path(), this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public String host() {
        return null;
    }


    @Override
    public int port() {
        return -1;
    }

    @Override
    public fURI port(final int port) {
        return fURI.of(this.s(), this.scheme(), this.host(), port, this.machine(), this.path(), this.p(), this.poly(), this.qMap(), this.templates());
    }


    @Override
    public List<String> machine() {
        return List.of();
    }

    @Override
    public boolean hasMachine() {
        return false;
    }

    @Override
    public fURI machine(final List<String> machine) {
        if (Objects.equals(this.machine(), machine))
            return this;
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), machine, this.path(), this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public List<String> path() {
        return List.of();
    }

    @Override
    public int pathLength() {
        return this.path().size();
    }

    @Override
    public fURI path(final List<String> path) {
        if ((!this.hasMachine() ? this.host() != null : !this.isRelative()) && (!path.isEmpty() && !path.getFirst().isEmpty() && !path.getFirst().startsWith("/"))) {
            final List<String> newPath = new ArrayList<>(path);
            newPath.addFirst("");
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
        }
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), path, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI path(final String path) {
        return this.path(fURI.Helper.split(path));
    }

    @Override
    public fURI p(final cInt point) {
        // A uri is immutable, so re-applying the point it already carries is the identity — returning `this`
        // instead of a fresh equal copy is what keeps RedirectTable.resolve allocation-free on an address no name holds.
        if (Objects.equals(this.p(), point))
            return this;
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), point, this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI c(final cInt coefficient) {
        // the common uri, no span and no branch, counts its point: the count is written there as it always was
        if (this.s().isOne() && !this.hasBranches())
            return this.p(coefficient);
        final cInt count = null == coefficient ? cInt.ONE() : coefficient;
        if (this.c().equals(count))
            return this;
        // the coefficient floats into the point, over what the point does not carry (the span and the branch
        // points) when that divides it. A RANGE NEVER DIVIDES ONE NONZERO COUNT: x·{1,2} is a single count only at
        // x = 0, and div has no quotient to answer ({1}/{1,2} is {1,0}), so one() threw on a {1,n} span, the read
        // that resolves a spanned call failed, and {1,2,3}.{1,2}count() was left to run one obj at a time
        final cInt rest = this.p(cInt.ONE()).c();
        // ...and A RANGE DIVIDES A RANGE ONLY IN ORDER: div pairs the bounds (after flipping a negative span, as div
        // does), so {1,2}/{1,3} is {1,0} and threw; a take hands a spanned type such a range of copies
        // ({1,3}int::T.take(2) keeps {1,2})
        final boolean flip = null != rest.max() && rest.max() < 0L;
        final cInt k = flip ? count.neg() : count;
        final cInt r = flip ? rest.neg() : rest;
        final boolean crosses = null != k.min() && null != k.max() && null != r.min() && null != r.max() && k.min() >= 0L
                && r.min() > 0L && k.min() / r.min() > k.max() / r.max();
        if (!rest.isZeroable() && !crosses && (rest.isExact() || count.isRange() || count.isZero()) && rest.mult(count.div(rest)).equals(count))
            return this.p(count.div(rest));
        return this.hasBranches() ? this.p(count) : this.s(cInt.ONE()).p(count);
    }

    @Override
    public fURI s(final cInt span) {
        if (this.s().equals(null == span ? cInt.ONE() : span))
            return this;
        return fURI.of(span, this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI q(final Map<String, String> query) {
        // normal form on the way in: every caller (parser, setters, copyQ, algebra on the query) is received here
        final SortedMap<String, String> newQ = canonicalQ(query);
        if (Objects.equals(this.qMap(), newQ))
            return this;
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(), this.poly(), newQ, this.templates());
    }

    @Override
    public fURI dom(final fURI dom) {
        return this.q(DOM, dom);

    }

    protected static List<String> cleanPath(final List<String> path) {
        if (null == path || path.size() < 2)
            return path;
        if (path.size() == 2 && path.getFirst().isEmpty() && path.getLast().isEmpty())
            return path.subList(0, path.size() - 1);
        /*List<String> newPath = path;
        if (newPath.getFirst().isEmpty() && newPath.get(1).isEmpty())
            newPath = newPath.subList(1, newPath.size());
        if (newPath.getLast().isEmpty() && newPath.get(newPath.size() - 2).isEmpty())
            newPath = newPath.subList(0, newPath.size() - 1);*/
        return path;
    }

    @Override
    public fURI rng(final fURI rng) {
        return this.q(RNG, rng);
    }

    @Override
    public boolean hasPattern() {
        // Asked of both sides of every test(), as hasBranches() is, and pure in this instance's components: the traversal of
        // its segments and its query is done once per uri
        final Boolean cached = this.patterned;
        if (null != cached)
            return cached;
        boolean computed = Objects.equals(this.scheme(), "#") || Objects.equals(this.scheme(), "+")
                || Objects.equals(this.host(), "#") || Objects.equals(this.host(), "+")
                || this.machine().contains("#") || this.machine().contains("+")
                || this.path().contains("#") || this.path().contains("+") || this.path().stream().anyMatch(fURI.Singleton::openSpan);
        // plain loop over the query (a stream allocates a pipeline per call)
        for (final Map.Entry<String, String> kv : this.qMap().entrySet())
            computed |= kv.getValue().equals("#") || kv.getValue().equals("+") || kv.getKey().equals("#") || kv.getKey().equals("+");
        this.patterned = computed;
        return computed;
    }

    @Override
    public boolean hasPattern(final String pattern) {
        if (Objects.equals(this.scheme(), pattern))
            return true;
        if (Objects.equals(this.host(), pattern) || this.machine().contains(pattern))
            return true;
        for (String segment : this.path()) {
            if (Objects.equals(segment, pattern))
                return true;
        }
        return this.qMap().entrySet().stream().anyMatch(kv -> {
            if (Objects.equals(kv.getValue(), pattern))
                return true;
            if (Objects.equals(kv.getKey(), pattern))
                return true;
            return false;
        });
    }

    @Override
    public List<String> poly() {
        return List.of();
    }

    @Override
    public fURI poly(final List<String> poly) {
        if (Objects.equals(this.poly(), poly))
            return this;
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(), poly, this.qMap(), this.templates());
    }


    /**
     * THE ORDER OF SPECIFICITY (Marko, 2026-12-24: "make fURI.compareTo legit"): a total order, consistent with equals,
     * over the forms equals compares. The scheme, the host, the first stop's machine labels and the path are weighed in
     * turn, each letter by letter from the left: a literal before +, + before # or a template (which may splice any word,
     * wildcards included: {@code <a/${b/c/#}>} is {@code a/b/c/#}; Marko, 2026-12-24), and a word that ends before one
     * that goes on, so /a/b, /a/+, /a/+/# and /a/# sort in that order, and /a/b/+ before /a/+/c. Over those letters a
     * pattern sorts before the patterns that hold it, as {@link #test} reads them, so the least of the patterns that hold
     * an address is the most specific ({@code Memory.mostSpecific}). The path is one word, its hops and its data alike, as
     * test reads it, where a data # holds a later hop ({@code //1//2/a} passes {@code //1/#}, so {@code //1//#} sorts
     * first); the meet keeps the two apart, and this order follows test when test follows the meet. The port comes after
     * the path, a port-less pattern first, as it holds port-less addresses alone where a port's pattern holds them too,
     * and a port 0, any port, last. Then the text, its wildcards (#, + and *) after every other character, which reads the
     * bracket, the query, the point and the span as text where test reads them otherwise, and last the point and the span
     * themselves, which two texts may share. A zero point, which holds no uri, sorts first, and the bare #, which holds
     * every one, last.
     */
    @Override
    public int compareTo(final fURI furi) {
        if (null == furi) return -1;
        if (furi == this || this.equals(furi)) return 0;
        return Integer.signum(SPECIFICITY.compare(this.equalForm(), ((AbstractfURI) furi).equalForm()));
    }

    private static final Comparator<fURI> SPECIFICITY = Comparator
            .comparing((fURI uri) -> !uri.p().isZero())
            .thenComparing(AbstractfURI::isAll)
            .thenComparing(fURI::scheme, AbstractfURI::compareLetters)
            .thenComparing(fURI::host, AbstractfURI::compareLetters)
            .thenComparing(fURI::machine, AbstractfURI::compareWords)
            .thenComparing(fURI::path, AbstractfURI::compareWords)
            .thenComparingInt(uri -> 0 == uri.port() ? Integer.MAX_VALUE : uri.port())
            .thenComparing(fURI::toString, AbstractfURI::compareText)
            .thenComparing(uri -> uri.p().toString(), AbstractfURI::compareText)
            .thenComparing(uri -> uri.s().toString(), AbstractfURI::compareText);

    /**
     * Whether the uri is the bare #, which holds every uri: test's first match and the order's last uri. A machine's
     * relative # ({@code ::m:::#}) passes too, as test has read it; the meet refuses it as a wildcard machine.
     */
    private static boolean isAll(final fURI uri) {
        return 1 == uri.path().size() && fURI.isAllPattern(uri.path().getFirst()) && null == uri.scheme() && null == uri.host()
                && uri.poly().isEmpty() && uri.qMap().isEmpty() && (null == uri.templates() || uri.templates().isEmpty());
    }

    /** Two words letter by letter from the left, an ended word first. */
    private static int compareWords(final List<String> x, final List<String> y) {
        for (int i = 0; i < x.size() || i < y.size(); i++) {
            final int order = compareLetters(i < x.size() ? x.get(i) : null, i < y.size() ? y.get(i) : null);
            if (0 != order)
                return order;
        }
        return 0;
    }

    /** Two letters, none (null) before a literal, a literal before +, + before # or a template, and two of a rank by text. */
    private static int compareLetters(final String x, final String y) {
        final int order = Integer.compare(rank(x), rank(y));
        return 0 != order || null == x || null == y ? order : compareText(x, y);
    }

    private static int rank(final String letter) {
        if (null == letter)
            return -1;
        if (fURI.isAllPattern(letter) || letter.contains("${"))
            return 2;
        return fURI.isOnePattern(letter) || fURI.Singleton.openSpan(letter) ? 1 : 0;
    }

    /** Two texts character by character, the wildcards #, + and * after every other character, a shorter text first. */
    private static int compareText(final String x, final String y) {
        for (int i = 0; i < x.length() && i < y.length(); i++) {
            final int order = Integer.compare(character(x.charAt(i)), character(y.charAt(i)));
            if (0 != order)
                return order;
        }
        return Integer.compare(x.length(), y.length());
    }

    private static int character(final char c) {
        return '#' == c ? Character.MAX_VALUE + 3 : '+' == c ? Character.MAX_VALUE + 2 : '*' == c ? Character.MAX_VALUE + 1 : c;
    }


    @Override
    public fURI basePath() {
        // THE LESSERS, composed: basePath is exactly cLess + qLess + polyLess + the span erased -- the coefficient,
        // the query, the bracket and the span gone, and nothing else (scheme, host, port, path and templates
        // survive). Writing it as the composition is what ENFORCES that relationship instead of leaving it to a
        // hand-built fURI.of(...) that happens to agree today: add another lesser and basePath must take it, or a
        // lesser's contract changes and basePath follows.
        // Pure in this instance's own fields, and hit on every RedirectTable.resolve (once per machine level), so it
        // is derived once. The derived uri is a different object, so no recursion back into this slot.
        final fURI cached = this.base;
        if (null != cached)
            return cached;
        final fURI computed = this.cLess().qLess().polyLess().s(null);
        this.base = computed;
        return computed;
    }

    @Override
    public boolean test(final fURI rhs) {
        return this.matches(rhs);
    }

    @Override
    public boolean matches(final fURI rhs) {
        if (null == rhs)
            return false;
        if (rhs.hasBranches()) {
            if (this.hasBranches())
                return this.branches().anyMatch(b -> rhs.branches().anyMatch(c -> ((AbstractfURI) b).testHarness(c)));
            return rhs.branches().anyMatch(this::testHarness);
        } else if (this.hasBranches()) {
            return this.branches().anyMatch(b -> ((AbstractfURI) b).testHarness(rhs));
        } else
            return this.testHarness(rhs);
    }

    private boolean testHarness(final fURI rhs) {
        if (null == rhs)
            return false;
        // points as written: a span is judged beside them, by the bracket rule and Type.test
        final cInt point = this.p();
        final cInt rhsPoint = rhs.p();
        if (point.isZero() && rhsPoint.isZero())
            return true;
        if (point.within(rhsPoint)) { // no need to check path as its noobj
            if (point.isZero())
                return true;
        } else
            return false;
        // the bare # holds every uri (isAll, the predicate compareTo sorts it last by), asked of the rhs as it is: rhs.one()
        // would allocate a fresh fURI per call
        if (isAll(rhs))
            return true;
        if (!rhs.hasPattern() && !this.hasPattern()) {
            if (!this.name().equals(rhs.name()))
                return false;
        }
        // THE BRACKET RULE (fURI.Helper.accepts): this uri's bracket entries are claims the pattern's must accept
        if (!fURI.Helper.accepts(this.poly(), rhs.poly()))
            return false;
        if (Objects.equals(rhs.scheme(), "#"))
            return true;
        if (!Objects.equals(this.scheme(), rhs.scheme()) && !Objects.equals(rhs.scheme(), "+"))
            return false;
        if (Objects.equals(rhs.host(), "#"))
            return true;
        // an empty authority names no host, so it matches a pattern with none (fs:///etc/hosts reaches fs:#), and back
        if (!Objects.equals(this.hasHost() ? this.host() : null, rhs.hasHost() ? rhs.host() : null) && !Objects.equals(rhs.host(), "+"))
            return false;
        if (!(rhs.port() == -1) || !Objects.equals(rhs.host(), "+"))
            if (this.port() != -1 && (rhs.port() == -1 || (rhs.port() != 0 && this.port() != rhs.port())))
                return false;
        // a machine part matches label by label, as a path does: + is one label, a machine's closing among them as /a/+
        // matches /a/, and # every one after it. Unlocated data is the root's (ruling 9), so it meets a pattern that hangs
        // from the root as the root does (/x under ::#/x)
        final List<String> rhsMachine = rhs.machine();
        final List<String> machine = !this.hasMachine() && !rhsMachine.isEmpty() && rhsMachine.getFirst().isEmpty()
                ? ROOT_MACHINE : this.machine();
        final int rest = rhsMachine.indexOf("#");
        if (-1 == rest ? machine.size() != rhsMachine.size() : machine.size() < rest)
            return false;
        for (int i = 0; i < (-1 == rest ? rhsMachine.size() : rest); i++)
            if (!rhsMachine.get(i).equals("+") && !rhsMachine.get(i).equals(machine.get(i)))
                return false;
        if (!rhs.hasPattern())
            return this.path().equals(rhs.path());
        if (rhs.path().size() == 1 && rhs.path().getFirst().equals("#"))
            return true;
        if (this.isAbsolute() != rhs.isAbsolute())
            return false;
        if (rhs.path().stream().anyMatch(fURI.Singleton::openSpan)) {
            if (!matchesSegmentSpans(this.path(), rhs.path())) return false;
        } else {
            for (int i = 0; i < rhs.path().size(); i++) {
                if (rhs.path().get(i).equals("#")) // #
                    return true;
                if (!rhs.path().get(i).equals("+")) {
                    if (this.pathLength() <= i) // a/b a/b/c
                        return false;
                    else if (!this.path().get(i).equals(rhs.path().get(i))) // a a
                        return false;
                }  // +
            }
            if (this.path().size() != rhs.path().size()) // && this.path().getLast().isEmpty() == rhs.path().getLast().isEmpty();
                return false;
        }
        // TODO: this is a later addition to the matching semantics of furi.
        // currently this behavior is handled specially for inst sets (dom/rng-selection).
        // by having it here, this allows any space to leverage query pattern matching.
        for (final Map.Entry<String, String> kv : rhs.qMap().entrySet()) {
            // the mark of a literal not yet constructed is no part of the uris a pattern matches (PROTO)
            if (PROTO.equals(kv.getKey()))
                continue;
            if (this.qMap().entrySet().stream().noneMatch(xy -> f(xy.getKey()).matches(f(kv.getKey())) &&
                    (kv.getValue().isEmpty() || kv.getValue().equals("+") || Objects.equals(xy.getValue(), kv.getValue()))))
                return false;
        }
        return true;
    }

    /** Reachable offsets after each pattern segment. An open run may end at any offset after its minimum. */
    private static boolean matchesSegmentSpans(final List<String> path, final List<String> pattern) {
        BitSet offsets = new BitSet();
        offsets.set(0);
        for (final String segment : pattern) {
            if ("#".equals(segment)) return !offsets.isEmpty();
            final BitSet next = new BitSet();
            if (fURI.Singleton.openSpan(segment)) {
                final int brace = segment.lastIndexOf('{');
                final String atom = segment.substring(0, brace);
                final cInt span = cInt.of(segment.substring(brace + 1, segment.length() - 1));
                final long minimum = span.isZeroable() ? 0L : span.min() == null ? Math.abs(span.max()) : span.min();
                int start = 0;
                for (int end = 0; end <= path.size(); end++) {
                    if (end > 0 && !"+".equals(atom) && !atom.equals(path.get(end - 1))) start = end;
                    final int first = offsets.nextSetBit(start);
                    if (first >= 0 && end - (long) first >= minimum) next.set(end);
                }
            } else {
                for (int i = offsets.nextSetBit(0); i >= 0 && i < path.size(); i = offsets.nextSetBit(i + 1))
                    if (segment.equals(path.get(i)) || "+".equals(segment)) next.set(i + 1);
            }
            offsets = next;
        }
        return offsets.get(path.size());
    }

    @Override
    public fURI prepend(final String segment) {
        if (null == segment)
            return this;
        if (segment.isEmpty() && this.path().getFirst().isEmpty())
            return this;
        final List<String> newPath = new ArrayList<>();
        final List<String> prefix = fURI.Helper.split(segment);
        // an authority's path is absolute, an empty one's too (file:///a prepended with x is file:///x/a)
        if ((segment.startsWith("/") && !this.pathString().startsWith("/")) || (!this.hasMachine() ? null != this.host() : !this.isRelative()))
            newPath.add("");
        newPath.addAll(prefix);
        //   if (segment.endsWith("/"))
        //  newPath.add("");
        newPath.addAll(this.path().getFirst().isEmpty() ? this.path().subList(1, this.path().size()) : this.path());
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI extend(final String segment) {
        if (null == segment)
            return this;
        if (segment.isEmpty() && !this.path().isEmpty() && this.path().getLast().isEmpty())
            return this.asBranch();
        final List<String> newPath = new ArrayList<>(this.path());
        final List<String> prefix = new ArrayList<>(fURI.Helper.split(segment));
        if (!newPath.isEmpty() && newPath.getLast().isEmpty())
            newPath.removeLast();
        if (!newPath.isEmpty() && (!prefix.isEmpty() && prefix.getFirst().isEmpty()))
            prefix.removeFirst();
        // the root alone is its one blank, which the segment's own root stands for once the root is extended (/ by /c is
        // /c, where a second blank would make c a hop)
        final boolean rooted = newPath.isEmpty() && !prefix.isEmpty() && prefix.getFirst().isEmpty();
        newPath.addAll(prefix);
        if (segment.endsWith("/"))
            newPath.add("");
        if (this.path().size() == 1 && this.path().getFirst().isEmpty() && !rooted)
            newPath.addFirst("");
        // a location's data is absolute (::a:: extended by x is ::a::/x), unless it is a variable, which stays one
        // (::a:::c by d is ::a:::c/d): made so before the uri is built, as a part keeps no variable (ruling 11)
        if ((!this.hasMachine() ? null != this.host() : !this.isRelative()) && !newPath.isEmpty() && !newPath.getFirst().isEmpty())
            newPath.addFirst("");
        if (segment.contains("?")) {
            final SortedMap<String, String> qs = mutableQ(this.qMap());
            qs.putAll(f(segment).qMap());
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), qs, this.templates());
        }
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public boolean hasPrefix(final fURI prefix) {
        if (null == prefix)
            return false;
        if (prefix.hasPattern()) {
            fURI running = this;
            while (!running.isEmpty() && running.segmentLength() > 0) {
                // running is this uri or a retraction of it, so a match is a prefix; a pattern running (this uri a
                // pattern, /i/w2/+ under /i/+/+) is asked no further, as asking recursed on itself without end
                if (running.bimatches(prefix))
                    return running.hasPattern() || this.hasPrefix(running);
                running = running.isBranch() ? running.asNode() : running.retract(1).asBranch();
            }
            return false;
        } else {
            final fURI prefixURI = prefix;
            if (prefixURI.hasScheme() && (!this.hasScheme() || !this.scheme().equals(prefixURI.scheme())))
                return false;
            if (prefixURI.hasAuthority() && (!this.hasAuthority() || !this.authority().equals(prefixURI.authority())))
                return false;
            if (!this.machine().equals(prefixURI.machine()))
                return false;
            int prefixLen = prefixURI.pathLength();
            // A trailing empty segment (artifact of a trailing slash like
            // "/usr/dr/" -> ["","usr","dr",""]) should not block matching
            // the next real segment in the target URI.
            if (prefixLen > 0 && prefixURI.path().get(prefixLen - 1).isEmpty())
                prefixLen--;
            for (int i = 0; i < prefixLen; i++) {
                if (this.pathLength() <= i)
                    return false;
                if (!this.path().get(i).equals(prefixURI.path().get(i)))
                    return false;
            }
            return true;
        }
    }

    @Override
    public fURI neg() {
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p().neg(), this.poly(), this.qMap(), this.templates());
    }

    /**
     * THE PRODUCT OF PATHS (Marko, 2026-11-26: "the algebra is on the path component of a URI (with equals being
     * respective of scheme://authority)"): this uri's path extended by the other's as they are written
     * ({@link #extend(fURI)}), their points multiplied. This uri's scheme, authority and root stay, and the other's are
     * not read, so {@code http://h} times {@code a} is {@code http://h/a} and {@code /} times {@code a} is {@code /a}.
     * That holds term by term of a sum, so a sum whose terms carry a root, an authority or a machine part of their own
     * is multiplied term by term and summed again: {@code z} times {@code {/x,y}} is {@code z/{x,y}}, where its text
     * extended would hold the term {@code z//x}, and {@code ::a:::x} times {@code {::a:::y,::b:::z}} is
     * {@code {::a::a:::x/y,::a::b:::x/z}}, each term's machine stacked on this uri's as a single term's is, where its
     * text extended would write a machine into a data segment. A machine part is a term's own where the sum names none:
     * a sum that stands at one machine shares it with every term, so that machine part alone takes no sum term by term
     * ({@code ::m:::{b,a}} times {@code z} is {@code ::m:::{b,a}/z}). A sum on the left whose last branch holds the
     * empty uri, the product's unit, is multiplied term by term too: the unit times {@code c} is {@code c}, so
     * {@code {,b}} times {@code c} is {@code c + b/c}, {@code {,b/}c}, where its text extended would read
     * {@code /c + b/c}.
     * <p>
     * AN OTHER THAT NAMES AN AUTHORITY IS A HOP (Marko, 2026-11-28): {@code //} switches machines, {@code //0 * //1/b}
     * being {@code //0//1/b}, the traversal from //0 to //1, and only the empty uri {@code <>} is the unit (a path-less //0
     * was a right unit and no left one). A uri is a pair, its location and its data (ruling 20, Marko 2026-12-05): the
     * other's authority and hops follow this uri's hops, before its data, and the other's data follows this uri's data,
     * {@code //a/b/c * //d} being {@code //a//d/b/c}. The hop's scheme is not read: {@code //name} is a namespace prefix, and the prefix table resolves its
     * transport where the hop is reached. The root alone holds no letter, so the hop from it is the hop itself
     * ({@link #splitByAuthority()} takes a route apart). An other with neither a path nor an authority adds its query.
     * A machine part on the right joins the stop this uri stands at, its last ({@code //0//1 * ::b::} is
     * {@code //0//1::b::}), and its hops follow that stop. One that steps up traversals from there (ruling 18):
     * {@code ::a::b:: * ::..} is {@code ::a::}, and past the root it reaches the anti-machine ({@code :: * ::..} is
     * {@code {-1}::}), which a route's later hop cannot write. Relative data stays relative under a location it meets,
     * that location's variable (Marko, 2026-12-10), as it is under a machine ({@code x * ::b::} is {@code ::b:::x}):
     * {@code a * //1} is {@code //1:::a}, and a {@code ..} that drops the location again leaves {@code a}, however the
     * product is grouped. A later hop's variable waits for the variables of the design's §8, so
     * {@code a * //1 * //2} is refused.
     * <p>
     * AN OPEN AUTHORITY IS A SLOT (Marko, 2026-11-29): a scheme's {@code //} still without a name is an authority
     * waiting for one (an empty authority is an authority, {@code file:///a/b/c}), so the product names it with the
     * other's first segment and reads the rest as the path, {@code http:// times a.com/b} being {@code http://a.com/b}
     * and {@code [http://,<a.com>,b,c]} denoting {@code <http://a.com/b/c>}; a path with its own root and a bare
     * query stay under the empty authority, {@code http:// times /a} being {@code http:///a}.
     */
    @Override
    public fURI mult(final fURI other) {
        if (other.isZero())
            return Singleton.NOOBJ;
        // the empty uri is the unit, as the uri ring's one is: the other as written, the points multiplied (<> times
        // ::b:::c is ::b:::c, where extended under the location its variable would be rooted)
        if (this.isEmpty() && this.s().isOne() && !this.hasPoly())
            return other.p(this.p().mult(other.p()));
        if (other.hasBranches()) {
            // a term that branches() returns whole, one a coefficient ends (//h/{x{2},y} holds //h/x{2}) or a host a point
            // leads (//{2}east/data), is a single term, its text extended as written, where taken term by term it would be
            // multiplied again without end
            final List<fURI> terms = other.branches().toList();
            if (!(1 == terms.size() && other.equals(terms.getFirst())) && (hasBranchPoly(other, terms) || terms.stream().anyMatch(term ->
                    term.isAbsolute() || null != term.host() || (term.hasMachine() && !other.hasMachine()))))
                return fURI.Helper.sum(terms.stream().map(this::mult));
        }
        // and so is a sum on the left whose terms name authorities of their own: such terms share no path to extend,
        // as the canonical sum factors none across two authorities, so (a + b)·c is a·c + b·c term by term. So are terms
        // that stand at machines of their own, a sum with no scheme, host or machine of its own reading each term
        // whole, machine part and all: a machine part on the right stacks on each term's machine ({::a:::y,::b:::z}
        // times ::a:::x is {::a::a:::y/x,::b::a:::z/x}), where it would join the sum's text once. Against a host every
        // sum on the left is one, so the product sums its terms as plus does ({,a} times //2 is {//2,//2/a}, as
        // //2 + //2/a is), and
        // against a machine a term with a root of its own: its data follows the location's root, where the term's root
        // would write a hop ({/0,/1} times //2 is //2/{0,1}, never the routes //2//0, //2//1)
        final boolean hosted = null != other.host() && !other.host().isEmpty();
        if (this.hasBranches()) {
            // a term that branches() returns whole is a single term here too
            final List<fURI> terms = this.branches().toList();
            if (!(1 == terms.size() && this.equals(terms.getFirst())) && (hosted || hasBranchPoly(this, terms) || terms.stream().anyMatch(term ->
                    null != term.host() || (term.hasMachine() && !this.hasMachine())
                    || (other.hasMachine() && !term.path().isEmpty() && term.path().getFirst().isEmpty()))))
                return fURI.Helper.sum(terms.stream().map(term -> term.mult(other)));
        }
        // A poly alone has an empty path but still contributes positions. Multiply the routes
        // independently, then attach the ordered slots once, leaving each point and span as written.
        if (this.hasPoly() || other.hasPoly()) {
            final fURI product = this.polyLess().mult(other.polyLess());
            if (product.isZero()) return product;
            return product.poly(!this.hasPoly() ? other.poly() : !other.hasPoly() ? this.poly() :
                    Stream.concat(this.poly().stream(), other.poly().stream()).toList());
        }
        // and so is a sum on the left whose last branch holds the empty uri, the product's unit, or a term that ends at a
        // separator (the root, a directory): the separator the other's data brings would follow it, rooting that data
        // or making it a hop, where the unit times c is c ({,b} times c is c + b/c, {,b/}c, never /c + b/c). The empty uri
        // alone is the unit already (<> times c is c), and a relative path's empty term under the other's location
        // writes its data as the other wrote it (::m:::{,b}/c), so only data that the unit would root is taken apart
        if (this.hasBranches() && !other.path().isEmpty() && !this.path().isEmpty() && !this.path().getLast().isEmpty() &&
                this.branches().anyMatch(term -> term.path().isEmpty() ? other.isRelative() || null != this.host() ||
                        this.hasMachine() : term.path().getLast().isEmpty()))
            return fURI.Helper.sum(this.branches().map(term -> term.mult(other)));
        // A MACHINE PART LEADING THE RIGHT JOINS THE STOP THIS URI STANDS AT, its last (Claude's reading of ruling 20's
        // locations chaining): //0//1 times ::b:: is //0//1::b::, where the machine part once joined the first stop. A
        // right that a machine part leads into hops is that machine times the rest of its route, so its hops follow the
        // joined stop, before this uri's data (/x times ::b:://1 is ::b:://1/x, as (/x times ::b::) times //1 is). Each
        // factor this takes apart has one stop at most, so the joins below are the single-stop products that follow
        if (other.hasMachine() && null == other.host()) {
            final List<fURI> mine = this.splitByAuthority();
            final List<fURI> theirs = other.splitByAuthority();
            if (1 < mine.size() || 1 < theirs.size()) {
                final fURI last = mine.getLast().mult(theirs.getFirst());
                // a traversal past a later hop's root reaches an anti-machine a route cannot write, as its span is the whole
                // uri's: refused, where the hop would drop it
                if (1 < mine.size() && 0 < pastRoot(last))
                    throw MTronException.of("%s times %s steps past a later hop's root, an anti-machine a route has no written form for", this, other);
                final fURI joined = 1 == mine.size() ? last
                        : mine.subList(0, mine.size() - 1).stream().reduce(fURI::mult).orElseThrow().mult(last);
                return theirs.subList(1, theirs.size()).stream().reduce(joined, fURI::mult);
            }
        }
        // A NAMESPACE PREFIX IS THE DATA'S (ruling 23; Marko, 2026-12-21: "keep the namespace prefix"): data written at a
        // location keeps it as the first segment of its relative uri there, so g:V/1 times //1 is //1:::g:V/1 and fs:a
        // times ::b:: is ::b:::fs:a
        if (null == this.host() && null != this.scheme() && !this.hasTemplates() && (other.hasHost() || other.hasMachine()))
            return fURI.of(this.s(), null, null, -1, List.of(), fURI.Helper.prefixed(this.scheme(), this.path()), this.p(),
                           this.poly(), this.qMap(), this.templates()).mult(other);
        if (null != other.host() && !other.host().isEmpty()) {
            if (this.isEmpty())
                return other;
            final SortedMap<String, String> qs = mutableQ(this.qMap());
            qs.putAll(other.qMap());
            if (null == this.host() && !this.hasMachine() && 0 == this.segmentLength())
                return fURI.of(other.s(), null, other.host(), other.port(), other.machine(), other.path(), this.p().mult(other.p()), other.poly(), qs, other.templates());
            // a later hop carries its machine part in the route's text (//0 times //1::b::/x is //0//1::b::/x), which
            // splitByAuthority reads back; a variable there waits for the variables of docs/design/furi-location-data.md §8
            if (other.hasMachine() && other.isRelative())
                throw MTronException.of("a route's later hop takes no variable yet: %s times %s", this, other);
            // A URI IS A PAIR, ITS LOCATION AND ITS DATA (ruling 20, Marko 2026-12-05): the product chains the locations and
            // concatenates the data, //a/b/c times //d/e being //a//d/b/c/e. Each side is taken apart into its stops, a
            // route's hops leading its path (splitByAuthority): the right's stops follow this uri's hops, each .. dropping
            // the stop before it (//1//2/c/d times //.. is //1/c/d), this uri's own authority too (//h/x times //.. is /x),
            // which goes with its scheme, and a machine stood on here as well (::a::/x times //.. is /x: a step back is
            // written as an authority, //.., and a path's .. would read as data). A step back is no stop a .. drops, so a ..
            // with nothing to drop is kept, a step back still to take (/x times //.. is //../x). A uri with no authority and
            // no machine of its own takes the first stop as its own (/c/d times //1 is //1/c/d), a namespace prefix kept with
            // its data, above. The right's data follows this uri's
            final List<fURI> mine = this.splitByAuthority();
            final List<fURI> theirs = other.splitByAuthority();
            final fURI own = mine.getFirst();
            final boolean droppable = null != this.host() ? !"..".equals(this.host()) : this.hasMachine();
            final List<fURI> stops = new ArrayList<>(droppable ? mine : mine.subList(1, mine.size()));
            for (final fURI stop : theirs) {
                if (!"..".equals(stop.host()))
                    stops.add(stop);
                else if (!stops.isEmpty() && !"..".equals(stops.getLast().host()))
                    stops.removeLast();
                else
                    stops.add(stop);
            }
            final boolean kept = (null != this.host() || this.hasMachine()) && (!droppable || (!stops.isEmpty() && own == stops.getFirst()));
            if (kept && droppable)
                stops.removeFirst();
            final fURI head = kept || stops.isEmpty() ? null : stops.removeFirst();
            final List<String> left = mine.getLast().path();
            final List<String> right = theirs.getLast().path();
            final List<String> data = new ArrayList<>(!left.isEmpty() && left.getFirst().isEmpty() ? left.subList(1, left.size()) : left);
            final List<String> more = !right.isEmpty() && right.getFirst().isEmpty() ? right.subList(1, right.size()) : right;
            if (!more.isEmpty() && !data.isEmpty() && data.getLast().isEmpty())
                data.removeLast();
            data.addAll(more);
            // RELATIVE DATA STAYS RELATIVE UNDER A LOCATION (Marko, 2026-12-10): the variable hangs from the machine of the
            // stop it is received at, its root where the stop names none (a times //1 is //1:::a, as x times ::b:: is ::b:::x),
            // so a .. that drops that stop leaves a, however the product is grouped. A later hop's variable waits for the
            // variables of docs/design/furi-location-data.md §8, so relative data that is received past the first stop is refused
            if (!left.isEmpty() && !left.getFirst().isEmpty()) {
                if (!stops.isEmpty())
                    throw MTronException.of("%s times %s is received relative data at a route's later hop, whose variable waits for the variables of §8", this, other);
                final fURI stop = kept ? this : head;
                return null == stop ? fURI.of(this.s(), null, null, -1, List.of(), data, this.p().mult(other.p()), this.poly(), qs, this.templates())
                        : fURI.of(this.s(), kept ? this.scheme() : null, stop.host(), stop.port(), stop.hasMachine() ? stop.machine() : List.of(""), data,
                                this.p().mult(other.p()), this.poly(), qs, this.templates());
            }
            final List<String> path = new ArrayList<>(List.of(""));
            stops.forEach(stop -> {
                path.add("");
                path.add(stop.authority() + fURI.Helper.machineText(stop.machine()));
            });
            path.addAll(data);
            // a location with no hop and no data writes no path, as its text reads back (//0/ is //0): a path is never the
            // root and a bare branch marker alone (cleanPath), so the data is never a bare marker either
            final List<String> written = stops.isEmpty() && data.isEmpty() ? List.of() : path;
            return kept ? fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), written, this.p().mult(other.p()), this.poly(), qs, this.templates())
                    : null == head ? fURI.of(this.s(), null, null, -1, List.of(), written, this.p().mult(other.p()), this.poly(), qs, this.templates())
                    : fURI.of(this.s(), null, head.host(), head.port(), head.machine(), written, this.p().mult(other.p()), this.poly(), qs, this.templates());
        }
        // the open authority's slot: named by the other's first segment, the rest the path (Marko, 2026-11-29)
        if (null != this.host() && this.host().isEmpty() && 0 < other.path().size() && !other.path().getFirst().isEmpty()) {
            final List<String> name = other.path();
            final List<String> path = 1 < name.size() ? new ArrayList<>(name.subList(1, name.size())) : List.of();
            if (0 < path.size())
                path.addFirst("");
            final SortedMap<String, String> qs = mutableQ(this.qMap());
            qs.putAll(other.qMap());
            return fURI.of(this.s(), this.scheme(), name.getFirst(), -1, this.machine(), path, this.p().mult(other.p()), this.poly(), qs, other.templates());
        }
        // a machine part on the right joins this one below its closing, as the normal form appends it (::a:: times ::b::/x
        // is ::a::b::/x); a right that names no label below its anchor joins nothing, so the closing stays (::a:: times ::
        // is ::a::), and one that steps up traversals from the machine this uri stands at (::a::b:: times ::.. is ::a::)
        final List<String> left = this.machine();
        final boolean below = 1 < other.machine().size();
        final fURI located = !other.hasMachine() ? this :
                0 < pastRoot(other) || other.machine().contains("..") ? this.traversal(other) :
                this.machine(left.isEmpty() ? other.machine() :
                Stream.concat(left.subList(0, below && 1 < left.size() && left.getLast().isEmpty() ? left.size() - 1 : left.size()).stream(),
                        other.machine().stream().skip(1)).toList());
        final fURI product = other.path().isEmpty() ? located.addQ(other.qMap()) : located.extend(other);
        return product.p(this.p().mult(other.p()));
    }

    // Remove inherited positions before checking for a term's own poly. Both can spell [x].
    private static boolean hasBranchPoly(final fURI uri, final List<fURI> terms) {
        return (uri.hasPoly() ? uri.polyLess().branches() : terms.stream()).anyMatch(fURI::hasPoly);
    }

    /**
     * HOW FAR PAST THE ROOT A URI STANDS: a location whose span is a whole negative number -n is the anti-machine n steps
     * above the root (ruling 18, Marko 2026-12-05: "it's {-n} for each backwards step past the root"), so {@code ::..}
     * is {@code {-1}::}, and any other uri stands at none.
     */
    private static long pastRoot(final fURI uri) {
        final cInt span = uri.s();
        return null != span.min() && span.min().equals(span.max()) && span.min() < 0L ? -span.min() : 0L;
    }

    /**
     * A MACHINE PART THAT STEPS UP IS A WALK from the machine this uri stands at (ruling 18): the other's anti-machine
     * span -n pops n labels first, and then each {@code ..} pops one and each label pushes one, so {@code ::a::b::} times
     * {@code ::..} is {@code ::a::} and times {@code ::..::d::} is {@code ::a::d::}, as {@code ::a::b::..} and
     * {@code ::a::b::..::d::} read. A pop past the root is a step into the anti-machine, counted in the span ({@code ::}
     * times {@code ::..} is {@code {-1}::}, a host's root too: {@code //32} times {@code ::..} is {@code {-1}//32}), and
     * one past here stays a reference above it ({@code ~::} times {@code ::..} is {@code ~::..}), as the parse folds them.
     */
    private fURI traversal(final fURI other) {
        final List<String> left = this.machine();
        final String anchor = left.isEmpty() ? "" : left.getFirst();
        final List<String> labels = new ArrayList<>(left.isEmpty() ? List.of() : left.subList(1, left.size()));
        if (!labels.isEmpty() && labels.getLast().isEmpty())
            labels.removeLast();
        long past = pastRoot(this);
        boolean closed = true;
        final List<String> steps = new ArrayList<>(Collections.nCopies((int) pastRoot(other), ".."));
        steps.addAll(other.machine().subList(1, other.machine().size()));
        for (final String step : steps) {
            if ("..".equals(step)) {
                if (!labels.isEmpty() && !"..".equals(labels.getLast()))
                    labels.removeLast();
                else if ("~".equals(anchor))
                    labels.add(step);
                else
                    past++;
                closed = true;
            } else if (!step.isEmpty()) {
                labels.add(step);
                closed = false;
            } else
                closed = true;
        }
        final List<String> machine = new ArrayList<>(List.of(anchor));
        machine.addAll(labels);
        if (closed && !labels.isEmpty() && !"..".equals(labels.getLast()))
            machine.add("");
        final fURI traversed = this.machine(machine);
        return 0L < past ? traversed.s(cInt.of(-past)) : traversed;
    }

    @Override
    public fURI removeQ(final String key) {
        if (this.qMap().isEmpty() || !this.qMap().containsKey(key))
            return this;
        final SortedMap<String, String> newQ = mutableQ(this.qMap());
        newQ.remove(key);
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(), this.poly(), newQ, this.templates());
    }

    /**
     * The canonical sum of every term of both uris ({@link fURI.Helper#sum(Stream)}): like terms add
     * their points, zero terms drop, and the rest branch. {@code a/b/c + a/d/c} is {@code a/{b,d}/c}, and
     * {@link #branches()} gives each term back with its point.
     */
    @Override
    public fURI plus(final fURI other) {
        return fURI.Helper.sum(Stream.of(this, other));
    }

    @Override
    public boolean hasPostfix(final String postfix) {
        if (null == postfix)
            return false;
        return this.toString().endsWith(postfix);
        /*
        final List<String> postfixSegments = new ArrayList<>();
        Collections.addAll(postfixSegments, postfix.split("/"));
        if (postfix.endsWith("/"))
            postfixSegments.add("");
        if (postfixSegments.size() > this.path().size())
            return false;
        for (int i = 0; i < postfixSegments.size(); i++) {
            final String postfixSegment = postfixSegments.get(i);
            // if (postfixSegment.equals("#") || postfixSegment.equals("+"))
            //     continue;
            final String pathSegment = this.path().get(this.path().size() - postfixSegments.size() + i);
            if (!Objects.equals(postfixSegment, pathSegment))
                return false;
        }
        return true;*/
    }

    @Override
    public fURI pretract(final String segment) {
        if (null == segment)
            return this;
        if (segment.isEmpty() && !this.path().isEmpty() && this.path().getFirst().isEmpty())
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path().subList(1, this.path().size()), this.p(), this.poly(), this.qMap(), this.templates());
        if (this.hasPrefix(segment))
            return this.pretract(fURI.Helper.split(segment).size());
        return this;
    }

    private boolean hasBlankCap(final boolean prefix) {
        return !this.path().isEmpty() && (prefix ? this.path().getFirst().isEmpty() : this.path().getLast().isEmpty());
    }

    @Override
    public fURI pretract(final int steps) {
        if (steps == 0)
            return this;
        if (steps >= this.pathLength())
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), List.of(), this.p(), this.poly(), this.qMap(), this.templates());
        boolean hasBlank = this.hasBlankCap(true);
        List<String> newPath = new ArrayList<>(this.path());
        if (hasBlank) newPath.removeFirst();
        for (int i = 0; i < steps; i++) {
            newPath.removeFirst();
        }
        if (hasBlank && !newPath.isEmpty() && !newPath.getFirst().isEmpty()) newPath.addFirst("");
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }


    @Override
    public fURI retract(int steps) {
        if (steps == 0)
            return this;
        if (steps >= this.pathLength())
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), List.of(), this.p(), this.poly(), this.qMap(), this.templates());
        boolean hasBlank = this.hasBlankCap(false);
        List<String> newPath = new ArrayList<>(this.path());
        if (hasBlank) newPath.removeLast();
        for (int i = 0; i < steps; i++) {
            newPath.removeLast();
        }
        if (hasBlank) newPath.addLast("");
        if (newPath.stream().allMatch(String::isEmpty)) {
            newPath.clear();
        }
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    @Override
    public fURI retractPattern() {
        if (this.path().isEmpty())
            return this;
        final List<String> newPath = new ArrayList<>(this.path());
        boolean hasBlank = this.hasBlankCap(false);
        while (!newPath.isEmpty() && (newPath.getLast().isEmpty() || newPath.getLast().equals("#") || newPath.getLast().equals("+"))) {
            newPath.removeLast();
        }
        if (hasBlank && !newPath.isEmpty() && !newPath.getLast().isEmpty())
            newPath.addLast("");
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }


    @Override
    public fURI retract(final String segment) {
        if (this.hasPrefix(segment))
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path().subList(0, this.path().size() - fURI.Helper.split(segment).size()), this.p(), this.poly(), this.qMap(), this.templates());
        return this;
    }


    @Override
    public cInt p() {
        return cInt.ONE();
    }

    @Override
    public cInt c() {
        // memoized like the rendering: Obj.c() is tid().c(), so this is on every multiplicity question
        final cInt cached = this.count;
        if (null != cached)
            return cached;
        final cInt computed = this.hasBranches() ?
                this.branches().map(term -> term.s().mult(term.p())).reduce(cInt.ZERO(), cInt::plus) :
                this.s().isOne() ? this.p() : this.s().mult(this.p());
        this.count = computed;
        return computed;
    }

    @Override
    public cInt s() {
        return cInt.ONE();
    }

    @Override
    public boolean hasQ(final String key) {
        return this.qMap().containsKey(key);
    }

    @Override
    public fURI dom() {
        if (this.hasQ(DOM))
            return this.qValue(DOM, fURI.class);
        return ALL;
    }


    @Override
    public fURI rng() {
        if (this.hasQ(RNG))
            return this.qValue(RNG, fURI.class);
        return ALL;
    }


    /**
     * The query components in CANONICAL order, so that a uri has one written form and not as many as there are ways to
     * fill its map.
     * <p>
     * THE STORAGE IS IN NORMAL FORM. {@link #qMap()} is a {@link SortedMap} ordered by {@link #compareQKeys}, built
     * once by {@link #canonicalQ(Map)} when the uri is constructed — never re-derived here. This method is therefore
     * a plain join over the map's iteration order: no comparator, no sort, no temporary list. Formatting is an O(n)
     * read of a structure whose order was established at write time.
     * <p>
     * THE ORDER IS THE SIGNATURE'S. A query is read as an instruction's signature — {@code inst?rng<=dom(args)}, the
     * shorthand for {@code inst?dom=…&rng=…&args=[…]} written as an arrow — and it is stored, hence rendered, in
     * that same order: {@code rng}, then {@code dom}, then {@code args}, then every remaining key in REVERSE
     * ALPHABETICAL (descending natural string) order. {@code rng} precedes {@code dom} because the arrow reads
     * rng-FROM-dom: the result type is named first, the input type after, exactly as {@code a<=b} names its output on
     * the left. Everything else sorts descending rather than ascending so the fixed trio leads and the tail is a
     * stable, obviously-not-insertion order — the point is one authority, not a pretty tail.
     * <p>
     * WHY CANONICAL AT ALL: {@code equals} compares the query MAP, so two uris that differ only in the order their
     * keys were inserted are the same uri — but they used to render as different text, and {@link
     * studio.phaseshift.metatron.furi.fURICache} interns by TEXT. Two written forms of one fURI were therefore two cache
     * entries (and two instances, two {@code toString} results, two hash maps on the way to one answer). Storing the
     * map in normal form is what makes equal uris render identically, and identical text is what lets them intern as
     * one key.
     */
    @Override
    public String qString() {
        final StringBuilder sb = new StringBuilder();
        for (final Map.Entry<String, String> kv : this.qMap().entrySet()) {
            // the mark of a literal not yet constructed is never written (PROTO)
            if (PROTO.equals(kv.getKey()))
                continue;
            if (!sb.isEmpty())
                sb.append('&');
            sb.append(kv.getKey());
            if (!kv.getValue().isEmpty())
                sb.append('=').append(kv.getValue());
        }
        return sb.toString();
    }

    /**
     * Percent-decode a query component. {@code %XX} is the byte XX (UTF-8), and only that is special: {@code +} is a
     * literal plus (a space is {@code %20}, never form encoding), and a {@code %} that does not open a valid escape
     * stays literal.
     * <p>
     * DECODE ONLY. A metatron uri NEVER percent-encodes its own components on render: {@code ?rng=+&dom=+} is an
     * internal address whose written form is part of the contract (signatures, equality, the doc examples), so encoding
     * {@code +} as {@code %2B} on the way out changes every rendered uri. {@code %} is therefore an INPUT escape —
     * a caller may write a structural character as {@code %XX} to get the literal, and the literal is handed back
     * as itself. A literal semicolon is the exception in a query range. Its escape survives in the map so
     * {@link fURI.Helper#queryValues(String)} can distinguish it from a separator before decoding it.
     */
    public static String decodeQueryComponent(final String value) {
        if (null == value || value.indexOf('%') < 0)
            return value;
        final StringBuilder decoded = new StringBuilder(value.length());
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            final int hi = '%' == c && i + 2 < value.length() ? Character.digit(value.charAt(i + 1), 16) : -1;
            final int lo = 0 <= hi ? Character.digit(value.charAt(i + 2), 16) : -1;
            if (0 <= hi && 0 <= lo) {
                bytes.write(hi << 4 | lo);
                i += 2;
            } else {
                flushUtf8(decoded, bytes);
                decoded.append(c);
            }
        }
        flushUtf8(decoded, bytes);
        return decoded.toString();
    }

    private static void flushUtf8(final StringBuilder out, final ByteArrayOutputStream bytes) {
        if (bytes.size() == 0)
            return;
        out.append(bytes.toString(StandardCharsets.UTF_8));
        bytes.reset();
    }

    /**
     * THE ordering authority for query components — the comparator of the stored map, so the order is a property of
     * the STORAGE rather than of the render. A key in {@link #Q_LEAD} sorts by its position there, before every other
     * key; every remaining key sorts in descending natural string order. The order is total, and it is consistent
     * with {@code equals} (it answers 0 only for equal keys), which a {@code Map} comparator must be.
     */
    private static int compareQKeys(final String lhs, final String rhs) {
        final int lhsRank = Q_LEAD.indexOf(lhs);
        final int rhsRank = Q_LEAD.indexOf(rhs);
        if (lhsRank >= 0 || rhsRank >= 0) {
            if (lhsRank < 0)
                return 1;                       // a lead key precedes everything else
            if (rhsRank < 0)
                return -1;
            return Integer.compare(lhsRank, rhsRank);
        }
        return rhs.compareTo(lhs);              // descending: reverse alphabetical
    }

    @Override
    public SortedMap<String, String> qMap() {
        return Collections.emptySortedMap();
    }

    @Override
    public fURI q(final String key, final Object value) {
        // the canonical map is the accumulator too: the key is received in normal-form position whatever its name
        final SortedMap<String, String> newQ = mutableQ(this.qMap());
        final String sum = null == value ? "" : fURI.Helper.canonicalQueryValue(key, value.toString());
        if (sum == null) newQ.remove(key);
        else newQ.put(key, sum);
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), this.path(), this.p(), this.poly(), newQ, this.templates());
    }

    @Override
    public <T> T qValue(final String key, final Class<T> valueClass) {
        if (!this.hasQ(key))
            return null;
        // MTRON OBJECTS /////////////////////////////////
        if (Str.class.isAssignableFrom(valueClass))
            return (T) str(this.q(key));
        else if (Uri.class.isAssignableFrom(valueClass))
            return (T) uri(this.qMap().get(key));
        else if (Int.class.isAssignableFrom(valueClass))
            return (T) jnt(Long.valueOf(this.qMap().get(key)));
        else if (Real.class.isAssignableFrom(valueClass))
            return (T) real(Double.valueOf(this.qMap().get(key)));
        else if (Bool.class.isAssignableFrom(valueClass))
            return (T) bool(Boolean.valueOf(this.qMap().get(key)));
        else if (Lst.class.isAssignableFrom(valueClass)) {
            final String listValue = this.qMap().get(key);
            return (T) (null == listValue ? null : ObjmtronSerializer.parse(listValue));
        } else if (Rec.class.isAssignableFrom(valueClass)) {
            final String recValue = this.qMap().get(key);
            return (T) (null == recValue ? null : ObjmtronSerializer.parse(recValue));
        }
        // NATIVE JAVA OBJECTS ////////////////////////////
        else if (String.class.isAssignableFrom(valueClass))
            return (T) this.q(key);
        else if (fURI.class.isAssignableFrom(valueClass))
            return (T) f(this.qMap().get(key));
        else if (Integer.class.isAssignableFrom(valueClass))
            return (T) Integer.valueOf(this.qMap().get(key));
        else if (Long.class.isAssignableFrom(valueClass))
            return (T) Long.valueOf(this.qMap().get(key));
        else if (Double.class.isAssignableFrom(valueClass))
            return (T) Double.valueOf(this.qMap().get(key));
        else if (Boolean.class.isAssignableFrom(valueClass))
            return (T) Boolean.valueOf(this.qMap().get(key));
        else if (List.class.isAssignableFrom(valueClass)) {
            // a [{+}uri::T]: the fURIs it names, so ?pre=[/m/db/+/inst/rewrite] reads as a list of prefixes (Marko,
            // 2026-11-24). Anything else is refused by name, since a rule's declaration is read on every pass
            final Obj value = ObjmtronSerializer.parse(this.qMap().get(key));
            if (!value.isLst() || !value.asLst().<Obj>elements().allMatch(Obj::isUri))
                throw MTronException.of("?%s of %s is a [{+}uri::T], not %s", key, this.basePath(), value);
            return (T) value.asLst().<Obj>elements().map(Obj::uriValue).toList();
        } else
            throw MTronException.of("no known conversion of %s to %s", this.qMap().get(key), valueClass);
    }


    @Override
    public String q(final String key) {
        if (null == key)
            return null;
        return fURI.Helper.literalQueryValue(this.qMap().get(key));
    }

    @Override
    public boolean isRelative() {
        return !this.path().isEmpty() && !this.path().getFirst().isEmpty();
    }

    @Override
    public boolean isBranch() {
        return !this.path().isEmpty() && this.path().getLast().isEmpty();
    }

    @Override
    public String pathString() {
        return String.join("/", this.path());
    }


    @Override
    public fURI head(final int steps) {
        if (steps == 0)
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), List.of(), this.p(), this.poly(), this.qMap(), this.templates());
        if (steps >= this.pathLength())
            return this;
        boolean hasBlankRight = this.hasBlankCap(false);
        boolean hasBlankLeft = this.hasBlankCap(true);
        final List<String> newPath = new ArrayList<>(this.path().subList(0, steps + (hasBlankLeft ? 1 : 0)));
        if (hasBlankRight && !newPath.isEmpty() && !newPath.getLast().isEmpty())
            newPath.addLast("");
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
        // return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.path().subList(0, steps + (hasBlank ? 1 : 0)), this.c(), List.of(), this.qMap());
    }

    @Override
    public fURI tail(final int steps) {
        if (steps == 0)
            return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), List.of(), this.p(), this.poly(), this.qMap(), this.templates());
        if (steps >= this.pathLength())
            return this;
        boolean hasBlankRight = this.hasBlankCap(false);
        boolean hasBlankLeft = this.hasBlankCap(true);
        final List<String> newPath = new ArrayList<>(this.path().subList(((this.path().size() - steps) - (hasBlankRight ? 1 : 0)), this.path().size()));
        if (hasBlankLeft && !newPath.isEmpty() && !newPath.getFirst().isEmpty())
            newPath.addFirst("");
        return fURI.of(this.s(), this.scheme(), this.host(), this.port(), this.machine(), newPath, this.p(), this.poly(), this.qMap(), this.templates());
    }

    private Optional<String> getTemplate(final Component component) {
        return this.templates().stream().filter(t -> t.get0() == component).map(Tuple.Pair::get1).findFirst();
    }

    @Override
    public String toString() {
        // Rendering is pure and this is on every string-keyed path (logging, serialization, f(uri.toString()) in
        // RedirectTable.resolve's poly branch), so it is built once per uri.
        final String cached = this.string;
        if (null != cached)
            return cached;
        final StringBuilder sb = new StringBuilder();
        if (!this.s().isOne())
            sb.append("{").append(this.s().toString()).append("}");
        if (this.hasTemplates()) {
            this.getTemplate(SCHEME).map(s -> "${" + s + "}").or(() -> Optional.ofNullable(this.scheme())).ifPresent(s -> sb.append(s).append(":"));
            this.getTemplate(HOST).map(s -> "${" + s + "}").or(() -> Optional.ofNullable(this.host())).ifPresent(s -> sb.append("//").append(s));
            this.getTemplate(PORT).map(s -> "${" + s + "}").or(() -> Optional.ofNullable(-1 == this.port() ? null : "" + this.port())).ifPresent(s -> sb.append(":").append(s));
            sb.append(fURI.Helper.machineText(this.machine())).append(this.hasMachine() && this.isRelative() ? ":" : "");
            // Output path for template URIs (same logic as non-template)
            if (this.path().size() == 1 && this.path().getFirst().isEmpty())
                sb.append("/");
            else
                sb.append(this.path().stream().collect(Collectors.joining("/")));
            // the poly and the point are written where the non-template branch writes them, so a templated uri reads back
            // with its bracket (lst[${[int,int]}]) and its point (//${h}{2})
            if (!this.poly().isEmpty())
                sb.append("[").append(String.join(",", this.poly())).append("]");
            if (!this.p().isOne())
                sb.append("{").append(this.p().toString()).append("}");
            this.getTemplate(QUERY).map(s -> "${" + s + "}").or(() -> Optional.ofNullable(this.qString().isEmpty() ? null : this.qString())).ifPresent(s -> sb.append("?").append(s));
        } else {
            if (null != scheme())
                sb.append(scheme()).append(":");
            if (null != host()) {
                sb.append("//");
                sb.append(host());
                if (-1 != port())
                    sb.append(":").append(port());
            }
            // THE NORMAL FORM (docs/design/furi-location-data.md): the location, then the data. The machine part follows
            // the authority, and relative data after it is a variable, opened by a single colon (::a:::c)
            sb.append(fURI.Helper.machineText(this.machine())).append(this.hasMachine() && this.isRelative() ? ":" : "");
            // NOTE: the leading separator for an authority-bearing uri is NOT added here. "An authority implies an
            // absolute path" is enforced once, in fURI.of, for every construction — so by the time anything renders,
            // an authority's path already begins with the empty marker and the join below supplies the `/`. Adding
            // it here as well is the natural mistake (this is where it was first noticed) and it DOUBLES the slash.
            if (this.path().size() == 1 && this.path().getFirst().isEmpty())
                sb.append("/");
            else
                sb.append(this.path().stream().collect(Collectors.joining("/")));
            if (!this.poly().isEmpty())
                sb.append("[").append(String.join(",", this.poly())).append("]");
            if (!this.p().isOne())
                sb.append("{").append(this.p().toString()).append("}");
            final String query = this.qString();
            if (!query.isEmpty())
                sb.append("?").append(query);
        }
        final String rendered = sb.toString();
        this.string = rendered;
        return rendered;
    }

    @Override
    public int hashCode() {
        // Memoized: a uri is compared and hashed far more often than it is built, and this is the HashMap probe cost.
        int h = this.hash;
        if (0 != h)
            return h;
        // the components equals compares, host, port and poly aside, without Objects.hash's Object[] allocation
        final fURI thisResolved = this.equalForm();
        // EVERY ZERO IS THE ONE ZERO (equals), so every zero hashes alike
        if (thisResolved.p().isZero()) {
            this.hash = 1;
            return 1;
        }
        h = 1;
        h = 31 * h + (null == thisResolved.scheme() ? 0 : thisResolved.scheme().hashCode());
        h = 31 * h + (null == thisResolved.path() ? 0 : thisResolved.path().hashCode());
        h = 31 * h + (null == thisResolved.p() ? 0 : thisResolved.p().hashCode());
        h = 31 * h + thisResolved.s().hashCode();
        h = 31 * h + (null == thisResolved.templates() ? 0 : thisResolved.templates().hashCode());
        if (thisResolved.hasMachine())
            h = 31 * h + thisResolved.machine().hashCode();
        // THE QUERY IS HASHED AS EQUALS READS IT, the q map by content (Marko, 2026-12-26): an operation's overloads
        // differ only there (/m/inst/as?dom=..&rng=..), and hashed alike, a bag of as's 72 bulked by comparing pairs.
        // The mark of a literal not yet constructed is no part of it (qHash), as it is none of equals' (sameQ)
        h = 31 * h + qHash(thisResolved.qMap());
        if (0 == h)
            h = -1; // keep 0 as the not-yet-computed sentinel; any stable value satisfies the contract
        this.hash = h;
        return h;
    }


    @Override
    public boolean equals(final Object other) {
        if (!(other instanceof fURI that))
            return false;
        if (this == that)
            return true;
        final fURI thisResolved = this.equalForm();
        final fURI thatResolved = ((AbstractfURI) that).equalForm();
        if (thisResolved.p().isZero())
            return thatResolved.p().isZero();
        return Objects.equals(thisResolved.scheme(), thatResolved.scheme())
                && Objects.equals(thisResolved.host(), thatResolved.host())
                && thisResolved.port() == thatResolved.port()
                && thisResolved.machine().equals(thatResolved.machine())
                && Objects.equals(thisResolved.path(), thatResolved.path())
                && ((!thisResolved.hasPoly() && !thatResolved.hasPoly()) || Objects.equals(thisResolved.poly(), thatResolved.poly()))
                && Objects.equals(thisResolved.p(), thatResolved.p())
                && thisResolved.s().equals(thatResolved.s())
                && ((!thisResolved.hasTemplates() && !thatResolved.hasTemplates()) || Objects.equals(thisResolved.templates(), thatResolved.templates()))
                // Map.equals is defined by CONTENT across implementations, and TreeMap inherits it from AbstractMap
                // (unlike compareTo, it does not consult the comparator), so a sorted q map compares equal to any
                // Map with the same entries — the SAME semantics as before the order became part of the storage.
                // The defensive copies that used to sit here were pure allocation: two maps per comparison, on the
                // equality that runs in the resolver's inner loop.
                && sameQ(thisResolved.qMap(), thatResolved.qMap());
    }

    /**
     * THE QUERIES AGREE, read without the mark of a literal not yet constructed ({@code proto}, Tokens.PROTO): it is no
     * part of the uri, so {@code nat?proto} is {@code nat}, before the construction that removes it and after, and an
     * obj keeps its equality and its hash when it is constructed.
     */
    private static boolean sameQ(final SortedMap<String, String> query, final SortedMap<String, String> other) {
        // the maps as they are first, as before the mark: the resolver's inner loop compares instruction tids, which
        // are never marked, so the mark is looked for only where they differ
        if (query.equals(other))
            return true;
        if (!query.containsKey(PROTO) && !other.containsKey(PROTO))
            return false;
        final SortedMap<String, String> read = mutableQ(query);
        final SortedMap<String, String> otherRead = mutableQ(other);
        read.remove(PROTO);
        otherRead.remove(PROTO);
        return read.equals(otherRead);
    }

    /**
     * THE QUERY'S HASH, read without the mark of a literal not yet constructed ({@code proto}), as {@link #sameQ} reads
     * the query, so a literal hashes as the obj it constructs to. A map's hash is the sum of its entries' (key ^ value),
     * so the mark's entry is taken off its sum, with no copy of the map.
     */
    private static int qHash(final SortedMap<String, String> query) {
        final int hash = query.hashCode();
        return query.containsKey(PROTO) ? hash - (PROTO.hashCode() ^ Objects.hashCode(query.get(PROTO))) : hash;
    }

}
