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

import com.google.common.math.LongMath;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.type.impl.MUri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.ProjectionFailureException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.NOOBJ;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.ISA_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.rec;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public interface Uri extends Mono, Comparable<Uri> {

    Uri ONE = uri();
    // THE ZERO OF THE URI RING, {1}noobj, the uri of a hole (Marko, 2026-11-25: "<noobj> might have to be a sentinel",
    // "{1}noobj"), as lst::T's is [noobj]: it adds nothing to a sum and is what a sum answers when its terms cancel
    // (plus, and the sum instruction), and it absorbs a product on either side (mult, prod, pow). It is no uri, so
    // never a component of one (Marko, 2026-11-26: "noobj + a/b/c is a/b/c not {noobj, a/b/c}"): only the uri written
    // noobj alone is the hole (Helper.isHole), a sum that holds it as a term reads without it (Helper.withoutHoles), and
    // a path through a segment named noobj is an address like any other. At point 1 it is no noobj ({0} is, and stays
    // the stream's zero), so a rec names it and it flows as an operand
    Uri ZERO = uri(f("noobj"));

    // Uri with coefficient {0}: noobj typed as a Uri, for a method that answers a Uri or nothing.
    // its payload is the zero address itself (the MUri constructor reads its payload)
    Uri URI_NOOBJ = new MUri(NOOBJ, URI_TID.zero(), null);

    static Uri uri_noobj() {
        return URI_NOOBJ;
    }

    static Uri uri0() {
        return (Uri) uri("").c(cInt.ZERO());
    }

    @Override
    Uri clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    fURI jvm();

    @Override
    default int compareTo(final Uri other) {
        return this.uriValue().compareTo(other.uriValue());
    }

    /*default Obj at(final Obj key) {
        final fURI k = key.uriValue();
        if (k.equals(f(SCHEME)))
            return uri(this.uriValue().scheme());
        else if (k.equals(f(SUB)))
            return uri(this.uriValue().subdomain());
        else if (k.equals(f(AUTHORITY)))
            return uri(f(this.uriValue().host()).port(this.uriValue().port()));
        else if (k.equals(f(HOST)))
            return uri(this.uriValue().host());
        else if (k.equals(f(PORT)))
            return jnt(this.uriValue().port());
        else if (k.equals(f(PATH)))
            return lst(this.uriValue().path().stream().map(MUri::uri).map(Obj::<Obj>as).toList());
        else if (k.equals(f(COEFF)))
            return rec(
                    MIN, null == this.uriValue().c().min() ? noobj() : jnt((Long) this.uriValue().c().min()),
                    MAX, null == this.uriValue().c().max() ? noobj() : jnt((Long) this.uriValue().c().max()));
        else if (k.equals(f(QPROC)))
            return rec(this.uriValue().qMap().entrySet().stream().map(kv -> rel(uri(kv.getKey()), Helper.parseQ(kv.getValue()))));
        else
            throw MTronException.of("unknown uri component: %s", k);
    }*/

    default Uri jvm(final fURI jvm) {
        return this.clone(jvm, this.tid(), this.vid());
    }

    @Override
    default Uri tid(final fURI tid) {
        return this.clone(this.jvm(), tid, this.vid());
    }

    @Override
    default Uri vid(final fURI vid) {
        return this.clone(this.jvm(), this.tid(), vid);
    }

    default Uri one() {
        return ONE;
    }

    default Uri zero() {
        return ZERO;
    }

    /**
     * THE ADDITIVE INVERSE: the value's point negated ({@link fURI#neg}, {@code /a/b} at -1), because the sum
     * ({@link #plus}) counts the argument's terms by their points while this uri's own coefficient floats, so a term
     * and its negation cancel on either side. The written form is kept, a hole a sum holds as a term too, so a negation of
     * a negation is the uri as it was written, as the rewriter's involution leaves it, and the hole adds nothing to the
     * sum it is negated into ({@link Helper#sum}). The uri of a hole is its own negation, as zero is.
     */
    default Uri neg() {
        return Helper.isHole(this.uriValue()) ? this : this.jvm(this.uriValue().neg());
    }

    /**
     * The product of two uris is the product of their paths ({@link fURI#mult}, as pow and prod take it): this uri's
     * path extended by the argument's as written, their points multiplied, so {@code <a>.mult(<b{2}>)} is
     * {@code <a/b{2}>} and a product distributes over a sum whose terms collapsed into one point. The algebra is on
     * the path (Marko, 2026-11-26): this uri's scheme, authority and root stay, and the argument's scheme and root are
     * not read. The argument's authority is a hop (Marko, 2026-11-28): {@code //} switches machines, so
     * {@code <//0>.mult(<//1/b>)} is {@code <//0//1/b>}, a route, and only {@code <>} is the unit. A uri is a pair, its
     * location and its data (ruling 20, Marko 2026-12-05), so the hop goes in after this uri's hops and before its data,
     * the data concatenating: {@code <//a/b/c>.mult(<//d>)} is {@code <//a//d/b/c>}, and a {@code //..} drops the stop
     * before it. The poly positions concatenate independently of the path, preserving the coefficients of each
     * position as written. For example, {@code <a[x]>.mult(<b[y{3}]>)} gives {@code <a/b[x,y{3}]>}.
     * The unit {@code <>}, read by its value whatever its vid, answers the other operand as written, its authority too, as
     * the rewriter's unit removal leaves it. The uri of a hole absorbs a product on either side, and a hole a sum holds
     * as a term adds nothing to it ({@link Helper#withoutHoles}): {@code <a>.mult(<{b,noobj}>)} is {@code <a/b>}. This
     * uri's vid is kept, and the coefficients multiply.
     */
    default Uri mult(final Uri rhs) {
        if (ONE.uriValue().equals(rhs.uriValue()) || ONE.uriValue().equals(this.uriValue()))
            return this.jvm(ONE.uriValue().equals(rhs.uriValue()) ? this.uriValue() : rhs.uriValue()).c(c -> c.mult(rhs.c())).asUri();
        final fURI lhs = Helper.withoutHoles(this.uriValue());
        final fURI arg = Helper.withoutHoles(rhs.uriValue());
        if (Helper.isHole(lhs) || Helper.isHole(arg))
            return this.jvm(ZERO.uriValue());
        return this.jvm(lhs.mult(arg)).c(c -> c.mult(rhs.c())).asUri();
    }

    /**
     * The sum of two uris is one uri whose value is the canonical sum of both values ({@link fURI.Helper#sum}), so its
     * count lives in the value's points: {@code /a + /a} is {@code </a{2}>}, {@code /a/b{2} + /a/c} is
     * {@code </a/{{2}b,c}>}, and split ({@code -<}) hands each term back. The argument counts as often as its
     * coefficient says, while this uri's own coefficient floats (Stream Ring Theory, Thm 6): {@code {2}/a/b + /a/c} is
     * {@code {2}</a/{b,c}>}, two of the sum (Marko 2026-11-08, option A). The sum knows the ring's zero
     * ({@link Helper#sum}): the uri of a hole adds nothing, inside a branch too, and terms that cancel answer it:
     * {@code /a/b + {-1}/a/b} is the sentinel {@code {1}noobj}, where the canonical sum's zero address would be noobj,
     * nothing on the stream. This uri's vid is kept, as every operand's is.
     */
    default Uri plus(final Uri rhs) {
        final fURI counted = rhs.uriValue().p(rhs.uriValue().p().mult(rhs.c()));
        return this.jvm(Helper.sum(Stream.of(this.uriValue(), counted))).asUri();
    }

    @Override
    default boolean test(final Obj obj) {
        if (obj.isUri())
            return this.uriValue().test(obj.uriValue()) || this.uriValue().big().test(obj.uriValue().big());
        return Mono.super.test(obj);
    }

    default boolean hasTemplates() {
        return this.uriValue().hasTemplates();
    }

    default List<studio.phaseshift.metatron.util.Tuple.Pair<fURI.Component, Obj>> parsedTemplates() {
        return List.of();
    }

    @Override
    default Obj apply(final Obj lhs) {
        // a literal not yet constructed is constructed by its own apply where no instruction takes it (Obj#apply)
        if (this.tid().isProto())
            return Obj.Helper.construct(this).apply(lhs);
        if (!this.hasTemplates())
            return Mono.super.apply(lhs);
        // the expansion is this uri with its template filled, its count kept, as an untemplated uri answers itself
        return uri(expandTemplate(this, lhs)).c(this.c());
    }

    /**
     * Expand all template expressions in this URI by evaluating them against lhs.
     *
     * @param templateUri The Uri containing templates
     * @param lhs         The left-hand side object to apply templates against
     * @return A new fURI with all templates expanded
     */
    static fURI expandTemplate(final Uri templateUri, final Obj lhs) {
        final fURI template = templateUri.uriValue();
        final List<Tuple.Pair<fURI.Component, Obj>> parsedTemplates = templateUri.parsedTemplates();

        if (parsedTemplates.isEmpty())
            return template;

        final List<Tuple.Pair<fURI.Component, String>> rawTemplates = template.templates();
        String scheme = template.scheme();
        String host = template.host();
        // For port: if there's a PORT template, the raw port was ${expr}, not -1
        String portStr = null;
        for (var t : rawTemplates) {
            if (t.get0() == fURI.Component.PORT) {
                portStr = "${" + t.get1() + "}";
                break;
            }
        }
        if (portStr == null && template.port() != -1) {
            portStr = String.valueOf(template.port());
        }
        List<String> path = new ArrayList<>(templateUri.uriValue().path());
        List<String> poly = template.poly();
        boolean computed = false;
        Map<String, String> query = new LinkedHashMap<>(template.qMap());
        for (int i = 0; i < parsedTemplates.size(); i++) {
            final Tuple.Pair<fURI.Component, Obj> parsed = parsedTemplates.get(i);
            final fURI.Component component = parsed.get0();
            final Obj expr = parsed.get1();
            final String exprStr = rawTemplates.get(i).get1();
            try {
                final Obj result = expr.apply(lhs);
                final String replacement = coerceByComponent(result, component);
                final String templatePlaceholder = "${" + exprStr + "}";
                switch (component) {
                    case SCHEME ->
                            scheme = scheme != null ? scheme.replace(templatePlaceholder, replacement) : replacement;
                    case HOST -> host = host != null ? host.replace(templatePlaceholder, replacement) : replacement;
                    case PORT ->
                            portStr = portStr != null ? portStr.replace(templatePlaceholder, replacement) : replacement;
                    case PATH -> {
                        path.replaceAll(s -> s.replace(templatePlaceholder, replacement));
                    }
                    case QUERY -> {
                        Map<String, String> newQuery = new LinkedHashMap<>();
                        for (Map.Entry<String, String> entry : query.entrySet()) {
                            String key = entry.getKey().replace(templatePlaceholder, replacement);
                            String val = entry.getValue().replace(templatePlaceholder, replacement);
                            // A query template occupies the QUERY slot, so its expansion is a query STRING
                            // (`q=test&r=2`), not one component. Parse it into pairs — the expanded uri must be a
                            // proper uri (`q("q")` answers `test`), not a map holding a fake key `q=test`.
                            if (key.indexOf('=') >= 0 && val.isEmpty()) {
                                for (Map.Entry<String, String> pair : fURI.Singleton.parseQuery(key).entrySet())
                                    newQuery.merge(pair.getKey(), pair.getValue(), (v1, v2) -> v1 + ";" + v2);
                            } else {
                                newQuery.put(key, val);
                            }
                        }
                        query = newQuery;
                    }
                    // A TEMPLATE INSIDE THE BRACKETS COMPUTES ENTRIES (Marko, 2026-12-23): one that is a whole entry is
                    // an entry for each member of a lst (<lst[${[int,int]}]> is lst[int,int]) and one entry for any other
                    // value, and one inside an entry's text is text, as a path's is
                    case POLY -> {
                        final List<String> entries = new ArrayList<>();
                        for (final String entry : poly)
                            if (entry.trim().equals(templatePlaceholder) && result.isLst())
                                result.lstValue().forEach(member -> entries.add(objToString(member)));
                            else
                                entries.add(entry.replace(templatePlaceholder, replacement));
                        poly = entries;
                        computed = true;
                    }
                    default -> {
                        // COEFFICIENT, AUTHORITY - handle gracefully
                    }
                }
            } catch (Exception e) {
                throw MTronException.of("failed to expand template ${%s}: %s", exprStr, MTronException.translateMessage(e));
            }
        }

        // Construct new fURI with expanded values
        int finalPort = -1;
        if (portStr != null && !portStr.isEmpty()) {
            try {
                finalPort = Integer.parseInt(portStr);
            } catch (NumberFormatException e) {
                throw MTronException.of("PORT template did not evaluate to integer: %s", portStr);
            }
        }
        // Normalize path: split any elements containing "/" so the path representation
        // matches what you'd get from parsing the URI string directly
        final List<String> normalizedPath = new ArrayList<>();
        for (final String segment : path) {
            if (segment.contains("/")) {
                // A segment may itself carry separators: a template parses `/users/${id}` as ONE segment. Splitting is
                // needed, but a segment that BEGINS with `/` carries the path's OWN leading separator, so its empty
                // first part must be dropped once the path is already absolute — otherwise the split contributes a
                // SECOND empty segment and every authority-bearing expansion renders as `api.com//users`.
                for (final String part : segment.split("/", -1)) {
                    normalizedPath.add(part);
                }
                // KNOWN CAUSE OF UriTest.testSelect/testWhere (6 rows): a template parses `/users/${id}` as ONE
                // segment, so splitting it here contributes a SECOND empty leading segment and every
                // authority-bearing expansion renders as `api.com//users`. Dropping that leading empty part fixes all
                // 6 — but it must be conditional on the template form, because the fURITest template rows
                // (`<http://api.com//${mult([d])}>`) DEPEND on the doubled form surviving the string round trip.
                // Two naive conditions were tried and each regressed those 10 rows; the rule needs both cases in it.
                // Trace evidence is in this task's history (bash-229): TMPL templatePath=[, /users/${>>id}].
            } else {
                normalizedPath.add(segment);
            }
        }
        // An authority implies an ABSOLUTE path: `scheme://host:port/path` separates authority from path with `/`,
        // and a template can write one WITHOUT that slash — `http://api.com:${>>port}${>>version}` — which leaves the
        // path relative, so the rendering glues the port to the path (`:9000v1`). The marker goes back in here.
        // This is the THIRD site of one rule (also buildDatetimeUri and the rec round trip in UriTest.testSelect):
        // the general enforcement was tried in fURI.of and is DISABLED there — see the note in that file, it
        // double-prepends the template path — so until that is resolved the rule lives at its call sites.
        if (null != host && !normalizedPath.isEmpty() && !normalizedPath.getFirst().isEmpty())
            normalizedPath.add(0, "");
        // A BRACKET'S COMPUTED ENTRIES ARE CUT AS ITS TEXT IS READ, so the uri is the one its text reads as: the value
        // 'int,str' is two entries, and a bracket left with none is the bracket of no entries, [,] (Marko, 2026-12-15)
        if (computed) {
            final List<String> entries = fURI.Singleton.polyEntries(String.join(",", poly));
            poly = null == entries || entries.isEmpty() ? List.of(",") : entries;
        }
        final fURI expanded = fURI.of(template.s(), scheme, host, finalPort, template.machine(), normalizedPath,
                template.p(), poly, query, null);
        return fURI.Singleton.segmentCoefficients(expanded);
    }

    /**
     * THE CONVERSE, the span {@code {-1}} at run time: the power -1 ({@link fURI.Helper#power}), the one algorithm behind
     * {@code <u>{-1}} and {@code pow(-1)}, so the data alone reverses and a location stays where it is
     * ({@code <//a//b/x/y>.conv()} is {@code //a//b/y/x}, as {@code <//a//b/x/y>{-1}} is).
     */
    default Uri conv() {
        return this.jvm(fURI.Helper.power(this.uriValue(), -1));
    }

    /**
     * Coerce evaluation result based on URI component type.
     *
     * @param result    The result of lhs.apply(expr)
     * @param component The URI component where this template appears
     * @return String representation appropriate for the component
     */
    static String coerceByComponent(final Obj result, final fURI.Component component) {
        return switch (component) {
            case PORT -> {
                // Port must be an integer
                if (result.isInt()) {
                    yield String.valueOf(result.intValue());
                }
                // Try to coerce from string
                if (result.isStr()) {
                    try {
                        Integer.parseInt(result.strValue());
                        yield result.strValue();
                    } catch (NumberFormatException e) {
                        // fall through to error
                    }
                }
                throw MTronException.of("PORT template must evaluate to Int, got %s: %s", result.tid(), result);
            }
            case QUERY -> {
                // Query parameters: Rec → k1=v1&k2=v2, otherwise toString
                if (result.isRec()) {
                    yield result.asRec().elements()
                            .map(kv -> objToString(kv.first()) + "=" + Helper.writeQ(kv.second()))
                            .collect(Collectors.joining("&"));
                }
                yield objToString(result);
            }
            case PATH -> {
                if (result.isLst()) {
                    yield result.lstValue().stream().map(Uri::objToString).collect(Collectors.joining("/"));
                } else
                    yield objToString(result);
            }
            case SCHEME, SUB, HOST, AUTHORITY -> {
                // Simple toString for these components
                if (result.isLst()) {
                    final String x = result.lstValue().stream().map(Uri::objToString).collect(Collectors.joining("/"));
                    yield x;
                } else
                    yield objToString(result);
            }
            case COEFFICIENT, POLY -> {
                // These are unlikely but handle gracefully
                yield objToString(result);
            }
        };
    }

    /**
     * Convert an Obj to its string representation for URI components.
     */
    static String objToString(final Obj obj) {
        if (obj.isStr()) return obj.strValue();
        if (obj.isInt()) return String.valueOf(obj.intValue());
        if (obj.isReal()) return String.valueOf(obj.realValue());
        if (obj.isBool()) return String.valueOf(obj.boolValue());
        if (obj.isUri()) return obj.uriValue().toString();
        return obj.toString();
    }

    final class Helper {

        private Helper() {
            // do nothing
        }

        /**
         * Whether a uri is the hole, the ring's zero ({@link #ZERO}), at any point but zero: a zero address is noobj,
         * not the hole. Only the uri written noobj alone is, as written, not as its dot segments fold: a path through a
         * segment named noobj ({@code noobj/x/..}, the wire's absent-answer mark, {@code http://h/noobj}) is an address
         * like any other, so no product of two addresses is the hole. A sum holding the hole as a term is a sum, which
         * {@link #sum} and {@link #withoutHoles} read.
         */
        public static boolean isHole(final fURI uri) {
            return !uri.p().isZero() && ZERO.uriValue().toString().equals(uri.p(cInt.ONE()).toString());
        }

        /**
         * THE WORD A URI WRITES (Marko, 2026-11-28: a ring homomorphism onto lst::T): the uri read as a lst of letters,
         * the inverse of {@link Lst.Helper#asUri}, so a uri goes to its lst and back unchanged. Each term of the uri's sum
         * is one word: its PLACE first when it has one -- the scheme and the authority ({@code <ws://h:1>},
         * {@code <//0>}), the scheme alone ({@code <fs:>}) or the root ({@code </>}) -- then each segment, each hop of a
         * route as the authority it switches to ({@code <//1>}, {@link fURI#splitByAuthority}), and a branch's trailing
         * marker as the empty uri. The query rides on the last letter and the point on the word, where the lst sum
         * writes it, and the terms add as lsts: {@code a/{b,d}/c} is {@code [a,{b,d},c]} and {@code //0//1/data/g} is
         * {@code [<//0>,<//1>,data,g]}. The hole, the zero, is the lst of a hole. The map keeps the sum, and the product
         * whenever the right factor names no root, no scheme and no hop, which a product never reads on its right. A uri
         * is a pair, its location and its data (ruling 20), so a hop on the right goes in before the data while lsts
         * multiply as words: there the lst turned back into a uri sorts each letter into its part (ruling 21, Marko
         * 2026-12-05), and {@code [<//a>,b,c,<//d>]} writes {@code <//a//d/b/c>}, the product. An empty segment of the
         * data has no letter of its own (its letter is the product's unit), so a uri whose data holds one does not come
         * back from its word: {@code <a//b>} writes {@code [a,<>,b]}, which is {@code <a/b>}.
         */
        public static Lst asLst(final Uri uri) {
            if (isHole(uri.uriValue()))
                return lst(noobj());
            return Lst.Helper.sum(lst(), uri.uriValue().branches().filter(term -> !isHole(term)).map(term -> {
                final List<Obj> letters = new ArrayList<>();
                final List<fURI> factors = term.splitByAuthority();
                for (int i = 0; i < factors.size(); i++) {
                    final fURI factor = factors.get(i);
                    // the place is the location: its authority and its machine part (<//0::a>, <::a>)
                    if (null != factor.host() || (0 == i && factor.hasMachine()))
                        letters.add(uri(fURI.of(cInt.ONE(), 0 == i ? factor.scheme() : null, factor.host(), factor.port(),
                                factor.machine(), List.of(), cInt.ONE(), List.of(), new TreeMap<>(), List.of())));
                    else if (0 == i && null != factor.scheme())
                        letters.add(uri(f(factor.scheme() + ":" + (factor.isAbsolute() ? "/" : ""))));
                    else if (0 == i && !factor.path().isEmpty() && factor.isAbsolute())
                        letters.add(uri(f("/")));
                    factor.segments().forEach(segment -> letters.add(uri(f(segment))));
                }
                if (term.isBranch() && 0 < term.segmentLength())
                    letters.add(uri(f("")));
                if (!term.qMap().isEmpty())
                    if (letters.isEmpty())
                        letters.add(uri(f("").addQ(term.qMap())));
                    else
                        letters.set(letters.size() - 1, uri(letters.getLast().uriValue().addQ(term.qMap())));
                return lst(letters).p(term.p()).asLst();
            }));
        }

        /**
         * A URI AS A PRODUCT'S OPERAND READS IT, WITHOUT ITS HOLES: a sum that holds the hole as a term
         * ({@code {a,noobj}}) is the sum of its other terms ({@link #sum}), as {@code noobj + a/b/c} is {@code a/b/c},
         * and the hole when none is left. A uri with no hole term is kept as it is written. mult and a power past the
         * first read their operands so; the unit, a first power and a negation keep the written form, as the rewriter does.
         */
        public static fURI withoutHoles(final fURI uri) {
            return uri.hasBranches() && uri.branches().anyMatch(Helper::isHole) ? sum(Stream.of(uri)) : uri;
        }

        /**
         * THE SUM OF URIS, KNOWING THE RING'S ZERO: the canonical sum ({@link fURI.Helper#sum}) of their terms but the
         * holes, which add nothing, or the hole itself when nothing is left (no term, or terms that cancel), where the
         * canonical sum would answer a zero address, noobj, which flows nothing. plus sums its two operands so, and the
         * sum instruction a stream's members.
         */
        public static fURI sum(final Stream<fURI> uris) {
            final fURI sum = fURI.Helper.sum(uris.flatMap(fURI::branches).filter(term -> !isHole(term)));
            return sum.p().isZero() ? ZERO.uriValue() : sum;
        }

        /**
         * A URI'S SPAN IS ITS POWER (Marko, 2026-11-24), AND A SPAN RANGE IS THE SUM OF ITS POWERS (Marko, 2026-12-15;
         * span-and-point Definition 3), realized as a quoted uri is parsed ({@code mParser.m_uri}): an exact span is the
         * path's power ({@link fURI.Helper#power}), and a range [m,n] the {@link #sum} of the powers k = m to n, as plus
         * adds them, so {@code <left>{3,5}} is {@code left/left/left + left/left/left/left + left/left/left/left/left},
         * which the sum writes {@code <left/left/left{,/left,/left/left}>}. A negative power is the converse's, so a range
         * across zero traversals both ways ({@code <a/b>{-1,1}} is {@code <{,a/b,b/a}>}, Corollary 10), and the zeroth is the
         * unit, the sum's empty member ({@code <rev>{0,2}} is {@code <{,rev,rev/rev}>}). A uri that holds no word, the
         * hole or a sum whose terms cancel or count zero, has the ring's zero, the hole, for every power but the unit, as
         * the sum of its powers is, so only the uri itself is read for one (a lst with no word answers its hole so,
         * Lst.Helper.power). Every power of a uri that holds a word holds one, so an open side never ends and is refused
         * at the bound, as a lst's is. A range is bounded before any of its powers is built, by the typer's unfold for
         * uris: its farthest power and the copies of the path all of them hold, both sides of zero together
         * ({@link Typer.Helper#unfolds(fURI, cInt)}), then the words their sum expands into, counted in copies of the
         * uri's own words, since a branch multiplies the words at every power: {@code <{a,b}>{1,7}}, 254 words, 127
         * copies of {a,b}'s two, is refused, as {@code [{a,b}]{1,7}} is, while each of its powers alone is raised.
         */
        public static fURI power(final fURI uri, final cInt span) {
            if (span.isExact() && null != span.min())
                return fURI.Helper.power(uri, Typer.Helper.unfolds(Typer.UNFOLD_URI, span.min()));
            if (isHole(sum(Stream.of(uri))))
                return span.isZeroable() ? f("") : ZERO.uriValue();
            final long[] powers = Typer.Helper.unfolds(Typer.UNFOLD_URI, span).toArray();
            final long words = uri.branches().count();
            Typer.Helper.unfolds(Typer.UNFOLD_URI, Arrays.stream(powers)
                    .map(k -> 0L == k ? 1L : LongMath.saturatedPow(words, (int) Math.min(Integer.MAX_VALUE, Math.abs(k) - 1L)))
                    .reduce(0L, LongMath::saturatedAdd));
            return sum(Arrays.stream(powers).mapToObj(k -> fURI.Helper.power(uri, k)));
        }

        /**
         * THE SEGMENT-WISE SELECT (Marko, 2026-12-10), {@code select?uri<=uri[lst]}: a lst of slots, a mask, acts on a
         * uri's data segment by segment, while its location (the scheme, the authority, the hops, the machine and the
         * root) and its query ride along. The action is linear in both, as {@code action_theory} states it: each term of
         * the uri's sum meets each word of the mask's ({@link Lst.Helper#words}), their points multiply and the answers
         * add ({@link #sum}), so a branched position is one uri that keeps its point coefficient ({@code a/{b,d}/c ==[_,x,_]} is
         * {@code <a/x/c{2}>}), and a sum of masks selects as its words do. Dot segments fold first, as the converse reads
         * a uri's value ({@code <a/b/..> ==[x]} is {@code x}), and the hole, the zero, absorbs every mask. A word lays its
         * slots over a term's data ({@link Lst.Helper#lay}), and the positions present in both survive: {@code a/b/c ==[_,_]} is
         * {@code a/b}, and {@code a/b ==[_,_,x]} is {@code a/b}.
         */
        public static fURI select(final fURI uri, final Lst mask) {
            final Map<List<Obj>, cInt> words = Lst.Helper.words(mask.lstValue(), mask.tid().p());
            return termwise(uri, term -> words.entrySet().stream()
                    .flatMap(word -> act(term, word.getKey(), word.getValue())));
        }

        /**
         * THE SHUFFLE PRODUCT (Marko, 2026-12-11), {@code shuffle?uri<=uri[uri]}: the sum of every interleaving of two
         * terms' data, each keeping the order of its own segments, a second product over the same sum as the
         * concatenation. The data interleaves at ONE PLACE (Marko, 2026-12-11; {@link fURI.Helper#shuffle}): a term at
         * no place (none, or the root alone) takes the other's place, the root and the branch marker are kept if either
         * has one, and two places (two hosts, two machines, two queries) interleave nothing, the zero. The point is theirs
         * multiplied. So it commutes and associates, {@code <>} is its one, and it is bilinear: a sum shuffles term by
         * term and the hole absorbs. {@code a/b} shuffled with {@code c} is {@code a/b/c + a/c/b + c/a/b}, {@code a} with
         * itself is {@code <a/a{2}>}, and {@code //0/a} with {@code //1/b} is the zero. Two routes with no data
         * interleave their hops (Marko, 2026-12-23): {@code //a} with {@code //b} is {@code //a//b + //b//a}, and a
         * route with data is the zero. Dot segments fold first, and a dot left after the fold ({@code ../b}) is no
         * letter of a word, so a term that holds one is refused.
         */
        public static fURI shuffle(final fURI left, final fURI right) {
            final fURI rhs = withoutHoles(right);
            if (isHole(rhs))
                return ZERO.uriValue();
            final List<fURI> rights = rhs.resolve().branches().map(fURI::resolve).toList();
            return termwise(left, first -> rights.stream().flatMap(second -> fURI.Helper.shuffle(first, second)));
        }

        /**
         * THE HADAMARD PRODUCT (Marko, 2026-12-24), {@code hmult}, sugar {@code =o=}: lst's and rel's over uris, a second
         * product over the same sum, linear in both uris. Each term of the lhs meets each term of the argument as a match
         * ({@link fURI.Helper#meet}), at the paths both match, and their points multiply: {@code //+/a} and {@code //1/a}
         * multiply to {@code //1/a}, and two paths at two locations, or at two lengths, to the zero. The hole absorbs, and
         * the bare {@code #}, every path, is the one.
         */
        public static fURI hmult(final fURI left, final fURI right) {
            final fURI rhs = withoutHoles(right);
            if (isHole(rhs))
                return ZERO.uriValue();
            final List<fURI> rights = rhs.resolve().branches().map(fURI::resolve).toList();
            return termwise(left, first -> rights.stream().map(second -> {
                final fURI met = fURI.Helper.meet(first.p(cInt.ONE()), second.p(cInt.ONE()));
                return met.p().isZero() ? met : met.p(first.p().mult(second.p()));
            }).filter(met -> !met.p().isZero()));
        }

        /**
         * Compose pairs of traversals at a common endpoint and sum their points. A traversal is the word of the last component its
         * term defines ({@link fURI.Helper.Word}; Marko, 2026-12-23), its data, else its last hop's machines, else its
         * hops: {@code a/b} meets {@code b/c} at the segment b, {@code ::a::b::} meets {@code ::b::c::} at the machine
         * b, and {@code //a//b} meets {@code //b//c} at the hop b, the shared letter written once. Two traversals in two
         * components, or at two places (the rest of each term), meet nowhere.
         */
        public static fURI link(final fURI left, final fURI right) {
            final fURI rhs = withoutHoles(right);
            if (isHole(rhs))
                return ZERO.uriValue();
            final List<fURI> rights = rhs.resolve().branches().map(fURI::resolve).toList();
            return termwise(left, first -> rights.stream().flatMap(second -> {
                final cInt point = first.p().mult(second.p());
                if (first.p(cInt.ONE()).equals(PLUS_FURI))
                    return Stream.of(second.p(point));
                if (second.p(cInt.ONE()).equals(PLUS_FURI))
                    return Stream.of(first.p(point));
                final fURI.Helper.Word u = fURI.Helper.Word.of(first, true);
                final fURI.Helper.Word v = fURI.Helper.Word.of(second, true);
                if (Stream.of(u, v).flatMap(word -> word.letters().stream())
                        .anyMatch(letter -> "#".equals(letter) || fURI.Singleton.openSpan(letter)))
                    throw MTronException.of("link of recursive uri patterns is undefined: %s and %s", first, second);
                if (u.letters().isEmpty() || v.letters().isEmpty() || !u.component().equals(v.component()))
                    return Stream.empty();
                final String tail = u.letters().getLast();
                final String head = v.letters().getFirst();
                if (!tail.equals(head) && !"+".equals(tail) && !"+".equals(head))
                    return Stream.empty();
                final List<String> traversal = new ArrayList<>(u.letters());
                traversal.set(traversal.size() - 1, "+".equals(tail) ? head : tail);
                traversal.addAll(v.letters().subList(1, v.letters().size()));
                final fURI result = u.written(traversal).p(cInt.ONE());
                if (!result.equals(v.written(traversal).p(cInt.ONE())))
                    return Stream.empty();
                return Stream.of(result.p(point));
            }));
        }

        private static final Pattern DATA_LETTER = Pattern.compile("[a-zA-Z0-9_-]+");
        private static final Pattern DATA_CHOICE = Pattern.compile("\\{[a-zA-Z_][a-zA-Z0-9_-]*(?:,[a-zA-Z_][a-zA-Z0-9_-]*)+\\}");

        /**
         * Numeric lshift retracts each path. Terms that reach the same prefix add their points.
         */
        public static fURI retract(final fURI uri, final int steps) {
            if (steps <= 0) return uri;
            if (!uri.hasBranches()) {
                final fURI word = uri.resolve();
                return isHole(word) ? word : word.retract(steps);
            }
            // A literal suffix retracts from every alternative in the same way. Keep the
            // product factored when each remaining position is one ordinary data letter.
            final List<String> path = uri.path();
            final int cut = path.size() - steps;
            if (cut > 0 && !uri.hasHost() && !uri.hasMachine() && !uri.hasTemplates()
                    && (cut > 1 || !path.getFirst().contains(ZERO.uriValue().toString()))
                    && path.subList(cut, path.size()).stream().allMatch(s -> DATA_LETTER.matcher(s).matches())
                    && path.subList(0, cut).stream().allMatch(s -> s.isEmpty() || DATA_LETTER.matcher(s).matches()
                    || DATA_CHOICE.matcher(s).matches()))
                return uri.retract(steps);
            return termwise(uri, term -> Stream.of(term.retract(steps)));
        }

        /**
         * The component-wise left quotient, linear in each operand.
         */
        public static fURI derivative(final fURI uri, final fURI prefix) {
            if (prefix.toString().isEmpty()) return uri;
            final fURI prefixes = withoutHoles(prefix);
            if (isHole(prefixes)) return ZERO.uriValue();
            final List<fURI> terms = prefixes.resolve().branches().map(fURI::resolve).toList();
            return termwise(uri, word -> terms.stream().flatMap(term -> residual(word, term)));
        }

        /**
         * Consume the evaluated prefix argument. A list composes its steps in order and weights each word by its point.
         */
        public static fURI derivative(final fURI uri, final Obj prefix) {
            if (!prefix.isLst()) {
                final fURI word = prefix.uriValue();
                return derivative(uri, word.p(word.p().mult(prefix.c())));
            }
            final Lst steps = prefix.asLst();
            if (steps.lstValue().isEmpty() && steps.tid().p().isOne()) return uri;
            return sum(Lst.Helper.words(steps.lstValue(), steps.tid().p()).entrySet().stream().map(word -> {
                fURI rest = uri;
                for (final Obj step : word.getKey()) {
                    if (!step.isUri()) throw MTronException.of("deriv expects a URI prefix, got %s", step);
                    rest = derivative(rest, step.uriValue());
                }
                return rest.p(rest.p().mult(word.getValue()));
            }));
        }

        private static Stream<fURI> residual(final fURI word, final fURI prefix) {
            final List<String> letters = fURI.Helper.positions(prefix);
            final boolean location = prefix.hasLocation() || null != prefix.scheme();
            final List<String> poly = word.poly();
            final int consumed = prefix.poly().size();
            if (consumed > poly.size() || !poly.subList(0, consumed).equals(prefix.poly())
                    || !word.qMap().entrySet().containsAll(prefix.qMap().entrySet())) return Stream.empty();
            fURI rest = word;
            if (location) {
                for (final fURI stop : prefix.splitByAuthority()) {
                    final boolean authority = stop.hasHost() || null != stop.scheme();
                    if (authority && (!Objects.equals(stop.host(), rest.host()) || stop.port() != rest.port()
                            || !Objects.equals(stop.scheme(), rest.scheme()))) return Stream.empty();
                    final List<String> stack = rest.machine();
                    if (stop.hasMachine()) {
                        final List<String> prefixStack = stop.machine();
                        // A trailing empty label closes a machine. In ::a::b:: that closing is shared
                        // with the next frame when ::a::b::c:: is read as a word.
                        final boolean anchorOnly = prefixStack.size() == 1;
                        final boolean closed = !anchorOnly && prefixStack.getLast().isEmpty();
                        final int depth = prefixStack.size() - (closed ? 1 : 0);
                        if (depth > stack.size() || !stack.subList(0, depth).equals(prefixStack.subList(0, depth)))
                            return Stream.empty();
                        if (closed && depth == stack.size() || !closed && !anchorOnly && depth != stack.size())
                            return Stream.empty();
                        final List<String> tail = stack.subList(depth, stack.size());
                        final boolean exhausted = tail.isEmpty() || tail.size() == 1 && tail.getFirst().isEmpty();
                        if (exhausted) {
                            final List<fURI> hops = rest.splitByAuthority();
                            rest = !rest.hasHost() && rest.scheme() == null && hops.size() > 1
                                    ? hops.subList(1, hops.size()).stream().reduce(fURI::mult).orElseThrow()
                                    : rest.machine(List.of());
                        } else {
                            final List<String> machine = new ArrayList<>(tail);
                            machine.addFirst(stack.getFirst());
                            rest = rest.machine(machine);
                        }
                    }
                    if (authority) rest = rest.localize();
                }
            }
            if (!letters.isEmpty() || !location && !prefix.path().isEmpty()) {
                final List<String> data = fURI.Helper.positions(rest);
                if ((prefix.isAbsolute() && !rest.isAbsolute()) || letters.size() > data.size()
                        || !data.subList(0, letters.size()).equals(letters)) return Stream.empty();
                rest = fURI.Helper.rewritten(rest, data.subList(letters.size(), data.size()));
            }
            final List<String> remainingPoly = poly.subList(consumed, poly.size());
            if (!rest.poly().equals(remainingPoly)) rest = rest.poly(remainingPoly);
            if (prefix.hasQ()) {
                final Map<String, String> remainingQuery = new TreeMap<>(word.qMap());
                remainingQuery.keySet().removeAll(prefix.qMap().keySet());
                rest = rest.q(remainingQuery);
            } else if (!rest.qMap().equals(word.qMap())) rest = rest.q(word.qMap());
            return Stream.of(rest.p(word.p().mult(prefix.p())));
        }

        /**
         * THE ROTATION (Marko, 2026-12-11), {@code rot?uri<=uri[int]}: each term's data pushed forward k positions,
         * cyclically, its location, query and branch marker riding along ({@link fURI.Helper#rotated}): {@code a/b/c}
         * rotated by 1 is {@code c/a/b}, by -1 it turns back, and by 0 or 3 it stays. A term with no data turns its hops
         * ({@code //1//2//3} by 1 is {@code //3//1//2}; Marko, 2026-12-23). The integers act through it, rot(j)
         * then rot(k) being rot(j+k), and it is linear: a sum turns term by term, each by its own length, and the hole
         * absorbs. A shift is an element of the integers, so one with a point coefficient, a sum of shifts, is refused where the
         * instruction reads it.
         */
        public static fURI rot(final fURI uri, final long k) {
            return termwise(uri, term -> Stream.of(fURI.Helper.rotated(term, k)));
        }

        /**
         * A MAP OVER THE URI RING'S TERMS, linear in the uri: each term of its sum, its dots folded, answers terms of its
         * own, and they add ({@link #sum}). The hole, or a sum of holes, answers the zero. The select, the shuffle and the
         * rotation read a uri so.
         */
        private static fURI termwise(final fURI uri, final Function<fURI, Stream<fURI>> each) {
            final fURI terms = withoutHoles(uri);
            return isHole(terms) ? ZERO.uriValue() : sum(terms.resolve().branches().map(fURI::resolve).flatMap(each));
        }

        /**
         * THE MOST PATTERNS A BOUND READS WHERE A TERM HOLDS A WILDCARD, its terms' and their meets: their closure and
         * their order are quadratic in them, so more than 2^10 is refused. A bound of paths alone meets none of them.
         */
        private static final int MOST_PATTERNS = 1 << 10;

        /**
         * THE LATTICE OF PATHS ON THE PATH RING (2026-12-11; the article session, at Marko's delegation), the meet
         * ({@code meet?uri<=uri[uri]}) and the join ({@code join?uri<=uri[uri]}) of two uris: rec's
         * ({@link Rec.Helper#bound}) read through patterns. A uri is a sum of patterns over paths, and the point it gives
         * a path is the sum of the points of the terms that match it, so the meet keeps each path at the lesser of its
         * two points and the join at the greater, never term by term: {@code (a/+ + a/b) ∧ a/b} is {@code a/b}, two
         * names meet at the zero, and {@code a/+ ∨ +/b} is {@code a/+ + +/b - a/b}, the path both match read once.
         * With no wildcard and no query each term is a path, and the bound is rec's, path by path; a query constrains the
         * paths a term holds ({@code a?x=1} is under {@code a}), as a wildcard does. Otherwise the terms' patterns,
         * closed under the meet of two terms ({@link fURI.Helper#meet}), cut the paths into cells, each matched by the
         * same patterns, and the bound is taken cell by cell and read back as a sum of those patterns, each at its cell's
         * bound less the points of the patterns above it (a Möbius inversion). As the lesser plus the greater is the
         * sum, {@code (x ∧ y) + (x ∨ y)} is {@code x + y}. The hole is the zero point and no bottom, as a point may be
         * negative: {@code x ∨ <noobj>} is x's positive part and {@code x ∧ <noobj>} its negative part, which add to
         * x. There is no top either, as no point is greatest. A ranged point is refused.
         */
        public static fURI bound(final fURI left, final fURI right, final boolean meet) {
            final Map<fURI, Long> lhs = points(left);
            final Map<fURI, Long> rhs = points(right);
            final List<fURI> patterns = new ArrayList<>(lhs.keySet());
            rhs.keySet().stream().filter(pattern -> !lhs.containsKey(pattern)).forEach(patterns::add);
            // paths alone, with no wildcard and no query, as a query constrains (a?x=1 is under a): no two meet, so each
            // is a cell of its own, at the lesser (the greater) of its two points. A wildcard in a location meets as one
            // in the data does (fURI.Helper.meet)
            if (patterns.stream().noneMatch(pattern -> pattern.hasPattern() || !pattern.qMap().isEmpty()))
                return sum(patterns.stream().map(pattern -> {
                    final long x = lhs.getOrDefault(pattern, 0L);
                    final long y = rhs.getOrDefault(pattern, 0L);
                    return pattern.p(cInt.of(meet ? Math.min(x, y) : Math.max(x, y)));
                }).filter(term -> !term.p().isZero()));
            if (patterns.size() > MOST_PATTERNS)
                throw MTronException.of("a meet or a join over wildcards reads at most %s patterns", MOST_PATTERNS);
            final Map<fURI, Integer> index = new HashMap<>();
            final List<Set<Integer>> above = new ArrayList<>();
            for (final fURI pattern : patterns) {
                index.put(pattern, above.size());
                above.add(new HashSet<>());
            }
            // the closure under the meet, every pair met once, each meet that is one of the pair stating their order:
            // above.get(k) holds the patterns strictly wider than pattern k
            for (int i = 1; i < patterns.size(); i++)
                for (int j = 0; j < i; j++) {
                    final fURI met = fURI.Helper.meet(patterns.get(i), patterns.get(j));
                    if (met.p().isZero())
                        continue;
                    if (met.equals(patterns.get(i)))
                        above.get(i).add(j);
                    else if (met.equals(patterns.get(j)))
                        above.get(j).add(i);
                    else if (!index.containsKey(met)) {
                        if (patterns.size() >= MOST_PATTERNS)
                            throw MTronException.of("a meet or a join over wildcards reads at most %s patterns",
                                    MOST_PATTERNS);
                        index.put(met, patterns.size());
                        patterns.add(met);
                        above.add(new HashSet<>());
                    }
                }
            final int size = patterns.size();
            final long[] bounds = new long[size];
            for (int k = 0; k < size; k++) {
                final fURI pattern = patterns.get(k);
                final Set<Integer> wider = above.get(k);
                final long x = lhs.getOrDefault(pattern, 0L)
                        + wider.stream().mapToLong(w -> lhs.getOrDefault(patterns.get(w), 0L)).sum();
                final long y = rhs.getOrDefault(pattern, 0L)
                        + wider.stream().mapToLong(w -> rhs.getOrDefault(patterns.get(w), 0L)).sum();
                bounds[k] = meet ? Math.min(x, y) : Math.max(x, y);
            }
            // read back the widest first: a pattern below another has every pattern above that one above it too
            final List<Integer> order = new ArrayList<>(index.values());
            order.sort(Comparator.comparingInt(k -> above.get(k).size()));
            final long[] written = new long[size];
            final List<fURI> terms = new ArrayList<>();
            for (final int k : order) {
                written[k] = bounds[k];
                for (final int wider : above.get(k))
                    written[k] -= written[wider];
                if (0L != written[k])
                    terms.add(patterns.get(k).p(cInt.of(written[k])));
            }
            return sum(terms.stream());
        }

        /**
         * A uri's terms at point one, each with its point, the hole's none: the points of a term written twice add,
         * and a term whose points cancel is dropped. Each term is its meet with itself ({@link fURI.Helper#meet}), which
         * refuses a dot left after folding and a segment after a #, as a meet of two terms does, so a uri met with
         * itself is refused where it is with another. A ranged point is refused, as no path is at the lesser of two
         * ranges.
         */
        private static Map<fURI, Long> points(final fURI uri) {
            final fURI terms = withoutHoles(uri);
            final Map<fURI, Long> points = new LinkedHashMap<>();
            if (isHole(terms))
                return points;
            terms.resolve().branches().map(fURI::resolve).forEach(term -> {
                final cInt point = term.p();
                if (!point.isExact() || null == point.min())
                    throw MTronException.of("a meet and a join compare points, and %s holds a range", term);
                points.merge(fURI.Helper.meet(term.p(cInt.ONE()), term.p(cInt.ONE())), point.min(), Long::sum);
            });
            points.values().removeIf(point -> 0L == point);
            return points;
        }

        /**
         * One term of a uri met by one word of a mask: the term's location, then each position's answer in turn, then
         * its query and its branch marker, at the term's point times the word's. It writes the terms its answers
         * multiply out to, and none when an answer is nothing.
         */
        private static Stream<fURI> act(final fURI term, final List<Obj> word, final cInt coefficient) {
            final List<String> data = fURI.Helper.positions(term);
            final List<Obj> slots = Lst.Helper.lay(Lst.Helper.laid(word), data.size());
            List<Written> written = List.of(new Written(List.of(), cInt.ONE(), Map.of()));
            for (int i = 0; i < slots.size(); i++) {
                final String segment = data.get(i);
                if (Lst.Helper.isKeep(slots.get(i))) {
                    written = written.stream().map(prefix -> prefix.then(List.of(segment), cInt.ONE(), Map.of()))
                            .toList();
                    continue;
                }
                final fURI answer = answer(slots.get(i), segment);
                if (null == answer)
                    return Stream.empty();
                final List<fURI> terms = answer.branches().toList();
                written = written.stream().flatMap(prefix -> terms.stream()
                        .map(each -> prefix.then(data(each), each.p(), each.qMap()))).toList();
            }
            return written.stream().map(writtenForm -> fURI.Helper.rewritten(term, writtenForm.data())
                    .p(term.p().mult(coefficient).mult(writtenForm.point())).addQ(writtenForm.query()));
        }

        /**
         * The data a term's positions have written so far, its point and the query its answers carried.
         */
        private record Written(List<String> data, cInt point, Map<String, String> query) {

            Written then(final List<String> more, final cInt times, final Map<String, String> carried) {
                final List<String> longer = new ArrayList<>(this.data);
                longer.addAll(more);
                final Map<String, String> query = new LinkedHashMap<>(this.query);
                query.putAll(carried);
                return new Written(longer, this.point.mult(times), query);
            }
        }

        /**
         * WHAT A SLOT ANSWERS AT A POSITION, the factor of the product there: a match keeps what its position shares
         * with its pattern ({@link #shared}), and any other slot is applied to the segment as its argument reads it
         * ({@link #read}), its answer written as a uri ({@link #written}). Null when it answers nothing, which sends the
         * term to the zero.
         */
        private static fURI answer(final Obj slot, final String segment) {
            final fURI at = segment(segment);
            return isMatch(slot) ? shared(at, slot.asInst().arg(0)) : written(slot.apply(read(at, slot)));
        }

        /**
         * A segment as a uri of its own, built rather than parsed, so it reads as itself ({@code temp:A} names no
         * scheme); an empty one is the unit, as its word writes it ({@link #asLst}).
         */
        private static fURI segment(final String segment) {
            return segment.isEmpty() ? ONE.uriValue() : fURI.of(cInt.ONE(), null, null, -1, List.of(),
                    List.of(segment), cInt.ONE(), List.of(), Map.of(), List.of());
        }

        /**
         * A match slot, {@code ?(σ)}: an isa of one uri.
         */
        private static boolean isMatch(final Obj slot) {
            return !slot.isNoObj() && slot.isInst() && ISA_INST_TID.equals(slot.tid().basePath())
                    && slot.tid().s().isOne() && 1L == slot.asInst().args().count()
                    && !slot.asInst().arg(0).isType() && slot.asInst().arg(0).isUri();
        }

        /**
         * A MATCH IS THE SLOT-LEVEL HADAMARD PRODUCT (Marko, 2026-12-10): {@code ?(σ)} keeps what its position shares
         * with each of σ's terms, the narrower of the two where one matches the other ({@code +} and {@code jupiter}
         * share {@code jupiter}), at the term's point times σ's point coefficient, multiplied ({@link cInt#mult}), so a sign survives
         * and the select stays additive in its mask. Null when nothing is shared.
         */
        private static fURI shared(final fURI segment, final Obj pattern) {
            final fURI shared = sum(pattern.uriValue().resolve().branches().map(term -> {
                final fURI each = term.p(cInt.ONE());
                final fURI narrower = each.generalizes(segment) ? segment : segment.generalizes(each) ? each : null;
                return null == narrower ? ZERO.uriValue() : narrower.p(term.p().mult(pattern.c()));
            }));
            return isHole(shared) ? null : shared;
        }

        /**
         * THE ARGUMENT'S TYPE DECIDES HOW A SEGMENT IS READ (Marko, 2026-12-10): a slot whose first instruction takes
         * an int, a real, a str or a bool reads its segment as one, as a lst is indexed by integer segments in space, so
         * {@code /flybys/1 ==[_,plus(1)]} is {@code /flybys/2}; any other slot reads it as a uri
         * ({@code /flybys/1 ==[_,plus(<1>)]} is {@code </flybys/1{2}>}).
         */
        private static Obj read(final fURI segment, final Obj slot) {
            final Inst first = slot.isNoObj() ? null : slot.isCode() ? slot.asCode().insts().stream().findFirst()
                    .orElse(null) : slot.isInst() ? slot.asInst() : null;
            final Obj arg = null == first || 0L == first.args().count() ? noobj() : first.arg(0);
            final String text = segment.toString();
            if (arg.isType() || !(arg.isInt() || arg.isReal() || arg.isStr() || arg.isBool()))
                return uri(segment);
            try {
                if (arg.isInt())
                    return jnt(Long.parseLong(text));
                if (arg.isReal())
                    return real(Double.parseDouble(text));
            } catch (final NumberFormatException e) {
                throw MTronException.of("the segment %s reads as no %s, which %s takes", text, arg.tid(), slot);
            }
            if (arg.isBool() && !"true".equals(text) && !"false".equals(text))
                throw MTronException.of("the segment %s reads as no %s, which %s takes", text, arg.tid(), slot);
            return arg.isBool() ? bool(Boolean.parseBoolean(text)) : str(text);
        }

        /**
         * A slot's answer as the uri it writes at its position: a uri as it is, its point coefficient in its point; an int, a real, a
         * str or a bool as the segment it prints to; a stream as the sum of its members; nothing (noobj, or the hole) as
         * null.
         */
        private static fURI written(final Obj answer) {
            if (answer.isNoObj())
                return null;
            if (answer.isObjs()) {
                final fURI sum = sum(answer.stream().map(Helper::written).filter(Objects::nonNull));
                return isHole(sum) ? null : sum;
            }
            if (answer.isUri()) {
                final fURI value = withoutHoles(answer.uriValue());
                return isHole(value) ? null : value.p(value.p().mult(answer.c()));
            }
            if (answer.isInt() || answer.isReal() || answer.isStr() || answer.isBool())
                return segment(objToString(answer)).p(answer.c());
            throw MTronException.of("a slot answers a uri, or a value a segment prints, not %s", answer);
        }

        /**
         * The data an answer's term adds at its position, its segments: its root and its branch marker are not read, as
         * a product does not read its right factor's root, and a location is no data.
         */
        private static List<String> data(final fURI answer) {
            if (null != answer.scheme() || null != answer.host() || answer.hasMachine())
                throw MTronException.of("a slot answers data, and %s names a location", answer);
            return answer.segments();
        }

        public static Rec uriToRec(final Uri u) {
            final fURI lhsUri = u.uriValue();
            return rec(
                    SCHEME, lhsUri.scheme() == null ? noobj() : uri(lhsUri.scheme()),
                    SUB, lhsUri.subdomain() == null ? noobj() : uri(lhsUri.subdomain()),
                    HOST, lhsUri.host() == null ? noobj() : uri(lhsUri.host()),
                    PORT, lhsUri.port() == -1 ? noobj() : jnt(lhsUri.port()),
                    AUTHORITY, lhsUri.authority() == null ? noobj() : uri(lhsUri.authority()),
                    PATH, lhsUri.path().isEmpty() ? noobj() : lst(lhsUri.path().stream().map(MUri::uri)),
                    COEFF, rec(MIN, null == lhsUri.c().min() ? noobj() : jnt(lhsUri.c().min()), MAX, null == lhsUri.c().max() ? noobj() : jnt(lhsUri.c().max())),
                    QPROC, lhsUri.qMap().isEmpty() ? noobj() : rec(lhsUri.qMap().entrySet().stream().map(kv -> rel(uri(kv.getKey()), Helper.parseQ(kv.getValue())))).c(c -> c.mult(u.c())));
        }

        /**
         * Enumerate the uris matching {@code pattern}, keeping only those at exactly
         * {@code depth} below {@code base} — the traversal returns depth-N leaves, matching
         * the {@code >>.>>.>>} broadcast, so {@code >> N} is referentially the chain.
         */
        private static Obj readChildUris(final fURI pattern, final fURI base, final int depth) {
            // THE WALK IS THE SPACE'S LOGICAL TREE (Space.Helper#addresses): a stored entry, an address inside a stored
            // poly, and an interior address entries are stored below -- the directory a filesystem would materialize on
            // the way to a file -- are each a child, whatever the layout. The traversal never invents an address: every one it
            // names has data at or below it. When no space supports the base uri, the traversal is simply empty.
            if (!Machine.current().memory().hasSpaceFor(base))
                return noobj();
            // every address the traversal names lies under the base (a + in the base stands for any one segment), so its
            // depth below the base is the difference in segment length -- the base's dots resolved, as the traversal resolves
            // them (test:. is test:)
            final int baseDepth = base.resolve().segmentLength();
            final List<fURI> uris = Space.Helper.addresses(Machine.current().memory().getSpaceFor(base), pattern).stream()
                    .filter(u -> u.segmentLength() - baseDepth == depth)
                    .toList();
            // Preserve the base uri's absoluteness and branchness on every result — the
            // traversal must not drift between relative/absolute or node/branch forms.
            return objs(uris.stream()
                    // A SCHEME'D CHILD IS ALREADY ABSOLUTE: asAbsolute() would force a path slash into it
                    // (`g:V` reads back as `g:/V`), so the scheme's own anchoring is left alone
                    .map(u -> base.isRelative() ? u.asRelative() : (u.hasScheme() ? u : u.asAbsolute()))
                    .map(u -> base.isBranch() ? u.asBranch() : u.asNode())
                    .distinct()
                    .map(MUri::uri));
        }

        /**
         * Each query key names one range. A semicolon joins its members without evaluating them as statements.
         */
        private static Obj parseQ(final String value) {
            if (value.indexOf(';') < 0 && value.indexOf('%') < 0)
                return parseQueryTerm(value);
            return objs(fURI.Helper.queryValues(value).stream().map(Helper::parseQueryTerm));
        }

        /**
         * Write the members of a range independently. A list is a single member and retains its order.
         */
        public static String writeQ(final Obj range) {
            if (range.isNothing()) return "";
            return fURI.Helper.queryValue(range.stream().map(term ->
                    term.c().isOne() && !term.isLst() ? term.toCleanString() : term.toString()).toList());
        }

        private static Obj parseQueryTerm(final String value) {
            if (value.isEmpty()) return Obj.none();
            // An escaped delimiter belongs to the text, even when both halves are valid mtron.
            if (value.indexOf(';') >= 0 && !value.startsWith("[") && !value.startsWith("'") && !value.startsWith("\""))
                return str(value);
            final Obj parsed = ObjmtronSerializer.parse(value);
            // the parser reports an unparseable literal as a fail::T VALUE, not a throw, so the
            // free-text fallback tests the result rather than catching
            return parsed.stream().anyMatch(Obj::isFail) ? str(value) : parsed;
        }

        public static Obj rshiftUri(final Uri lhs, final Obj arg) {
            if (arg.isNoObj()) {
                // uri >> — the edge: the child uris emanating from this uri, obj-less.
                // Reference-side navigation: the additive enumeration of the uri's children,
                // no referents resolved.  e.g. a/b/c >> = {a/b/c/e, a/b/c/g}.
                return readChildUris(lhs.uriValue().extend("+/"), lhs.uriValue(), 1);
            }
            if (arg.isInt()) {
                // uri >> <int> — the traversal: descend exactly <int> levels.  >> 0 is the
                // identity (zero compositions of the edge) — the uri itself.
                final int depth = arg.intValue().intValue();
                if (depth == 0)
                    return uri(lhs.uriValue());
                final StringBuilder pattern = new StringBuilder();
                for (int i = 0; i < depth; i++) {
                    if (i > 0) pattern.append("/");
                    pattern.append("+");
                }
                return readChildUris(lhs.uriValue().extend(pattern.toString()), lhs.uriValue(), depth);
            }
            if (arg.isUri()) {
                final fURI argUri = arg.uriValue();
                if (argUri.hasPattern()) {
                    // uri >> <pattern> — the traversal: enumerate every uri matching lhs + pattern.
                    final int depth = (int) argUri.asNode().path().stream().filter("+"::equals).count();
                    return readChildUris(lhs.uriValue().extend(argUri.toString()), lhs.uriValue(), depth);
                }
                // uri >> <uri> — navigate to a child: a/b/c >><2> => a/b/c/2 — but only a
                // real child, never a fabricated address.  Uri components (scheme, host, …)
                // live in rec space, not uri space — use .as(rec::T)>>component for those.
                final fURI target = lhs.uriValue().extend(argUri.toString());
                return Machine.read(target).isNoObj() ? noobj() : uri(target);
            }
            return noobj();
        }

        // Use the same singleton exception from StrProjectionHelper or a shared one
        private static final Map<String, Pattern> REGEX_CACHE = new ConcurrentHashMap<>();

        public record UriProjected(String scheme, String host, int port, List<String> path, Map<String, String> query) {
        }

        public static UriProjected project(final fURI lhsURI, final Obj rulesObj) {
            if (rulesObj == null || rulesObj.isNoObj()) {
                return new UriProjected(lhsURI.scheme(), lhsURI.host(), lhsURI.port(), lhsURI.path(), lhsURI.qMap());
            }

            // 1. Basic Components: Scheme & Host
            String scheme = lhsURI.scheme();
            String host = lhsURI.host();
            final Rec rulesRec = rulesObj.asRec();
            if (rulesRec.has(SCHEME)) {
                Obj res = rulesRec.at(SCHEME).apply(str(scheme));
                // Use a helper to check for actual failures vs purposeful 'none'
                if (res == null || (res.isNothing() && !rulesRec.at(SCHEME).isNone()))
                    throw ProjectionFailureException.instance();
                scheme = Str.Helper.cleanString(res);
            }
            if (rulesRec.has(HOST)) {
                Obj res = rulesRec.at(HOST).apply(str(host));
                if (res == null || (res.isNothing() && !rulesRec.at(HOST).isNone()))
                    throw ProjectionFailureException.instance();
                host = Str.Helper.cleanString(res);
            }

            // 2. Port
            int port = lhsURI.port();
            if (rulesRec.has(PORT)) {
                Obj res = rulesRec.at(PORT).apply(jnt(port));
                if (res == null || (res.isNothing() && !rulesRec.at(PORT).isNone()))
                    throw ProjectionFailureException.instance();
                String newPortStr = Str.Helper.cleanString(res);
                if (CommonUtil.isInt(newPortStr)) {
                    port = Integer.parseInt(newPortStr);
                } else if (!res.isNone()) { // Only throw error if it wasn't intentionally 'none'
                    throw MTronException.of("unable to convert to a port value: %s", newPortStr);
                }
            }

            // 3. Path
            List<String> newPath = null;
            if (rulesRec.has(PATH)) {
                final Lst pathSegments = lst((List) lhsURI.path().stream().map(MStr::str).toList());
                final Obj pathResult = rulesRec.at(PATH).apply(pathSegments);
                if (pathResult == null || (pathResult.isNothing() && !rulesRec.at(PATH).isNone()))
                    throw ProjectionFailureException.instance();
                newPath = pathResult.isLst() ?
                        pathResult.elements().map(Str.Helper::cleanString).toList() :
                        Arrays.asList(Str.Helper.cleanString(pathResult).split("/"));
            } else {
                newPath = lhsURI.path();
            }
            if (rulesRec.has(NAME)) {
                if (null == newPath)
                    newPath = new ArrayList<>(lhsURI.path());
                final Str nameSegment = str(lhsURI.name());
                final Obj nameResult = rulesRec.at(NAME).apply(nameSegment);
                if (nameResult == null || (nameResult.isNothing() && !rulesRec.at(NAME).isNone()))
                    throw ProjectionFailureException.instance();
                newPath.removeLast();
                newPath.add(nameResult.strValue());
            }
            // 4. Query: Predicate-based matching
            Map<String, String> queryMap = new HashMap<>(lhsURI.qMap());
            if (rulesRec.has(QPROC)) {
                final Obj qRules = rulesRec.at(QPROC);
                if (qRules.isRec()) {
                    final Map<String, String> nextQMap = new HashMap<>();
                    queryMap.forEach((k, v) -> {
                        Obj matchingRule = null;
                        for (Map.Entry<Obj, Obj> entry : qRules.asRec().recValue().entrySet()) {
                            final String entryKeyString = Str.Helper.cleanString(entry.getKey());
                            final Pattern pattern = REGEX_CACHE.computeIfAbsent(entryKeyString, CommonUtil::guardPattern);
                            if (CommonUtil.findSafely(pattern, k)) {
                                matchingRule = entry.getValue();
                                break;
                            }
                        }

                        if (null != matchingRule) {
                            if (!matchingRule.isNone()) {
                                final Obj res = matchingRule.apply(parseQ(v));
                                // If an instruction is called and returns noobj, that's a failure.
                                if (res == null || res.isNothing())
                                    throw ProjectionFailureException.instance();
                                nextQMap.put(k, writeQ(res));
                            }
                            // Note: matchingRule.isNone() is handled by simply NOT adding it to nextQMap (removal)
                        } else {
                            nextQMap.put(k, v);
                        }
                    });
                    queryMap = nextQMap;
                } else {
                    Obj res = qRules.apply(str(lhsURI.qString()));
                    if (res == null || (res.isNothing() && !qRules.isNone()))
                        throw ProjectionFailureException.instance();
                    queryMap = f("?" + Str.Helper.cleanString(res)).qMap();
                }
            }
            return new UriProjected(scheme, host, port, newPath, queryMap);
        }
    }
}
