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

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.type.impl.MUri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.ProjectionFailureException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.NOOBJ;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public interface Uri extends Mono, Comparable<Uri> {

    Uri ONE = uri();
    // THE ZERO OF THE URI RING, {1}noobj, the uri of a hole (Marko, 2026-11-25: "<noobj> might have to be a sentinel",
    // "{1}noobj"), as lst::T's is [noobj]: it adds nothing to a sum and is what a sum answers when its terms cancel
    // (plus, and the sum instruction), and it absorbs a product on either side (mult, prod, pow). It is no uri, so
    // never a component of one (Marko, 2026-11-26: "noobj + a/b/c is a/b/c not {noobj, a/b/c}"): only the uri spelled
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
     * and its negation cancel on either side. The spelling is kept, a hole a sum holds as a term too, so a negation of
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
     * {@code <//0>.mult(<//1/b>)} is {@code <//0//1/b>}, a route, and only {@code <>} is the unit. The
     * unit {@code <>}, read by its value whatever its vid, answers the other operand as written, its authority too, as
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
        if (!this.hasTemplates())
            return Mono.super.apply(lhs);
        return uri(expandTemplate(this, lhs));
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
                    default -> {
                        // COEFFICIENT, POLY, AUTHORITY - handle gracefully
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
        // and a template can spell one WITHOUT that slash — `http://api.com:${>>port}${>>version}` — which leaves the
        // path relative, so the rendering glues the port to the path (`:9000v1`). The marker goes back in here.
        // This is the THIRD site of one rule (also buildDatetimeUri and the rec round trip in UriTest.testSelect):
        // the general enforcement was tried in fURI.of and is DISABLED there — see the note in that file, it
        // double-prepends the template path — so until that is resolved the rule lives at its call sites.
        if (null != host && !normalizedPath.isEmpty() && !normalizedPath.getFirst().isEmpty())
            normalizedPath.add(0, "");
        return fURI.of(template.s(), scheme, host, finalPort, template.machine(), normalizedPath, template.p(), template.poly(), query, null);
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
                            .map(kv -> objToString(kv.first()) + "=" + objToString(kv.second()))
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


    final class UriType {
        private final static Map<String, Pattern> REGEX_CACHE = new ConcurrentHashMap<>();


        /*
         * WHAT REMAINS HERE, and why: two `as` conversions that declare nothing (uri->int, uri->uri) -- registered with
         * instC, so neither stages a `?decq` claim, no law and no inverse -- the has/split bodies, which read this
         * type's PRIVATE REGEX_CACHE, and uri->rec, whose body calls Uri.Helper.parseQ (package-private here), so it
         * is built here with its claim. The SOUND uri->str direction lives in mInsts.uri_insts(): a uri prints and the
         * same uri parses back, so it is declared WITH its inverse (str->uri) there; the LOSSY str->uri direction
         * declares none. uri->rec is the SOUND direction (a component rec reads back as its uri) and declares its
         * inverse; rec->uri declares none.
         */
        public static Set<Inst> insts() {
            return new LinkedHashSet<>(List.of(
                    instC(AS_INST_TID.dom(URI_TID).rng(INT_TID), lst(T(INT_TID)), (lhs, inst) -> jnt(Integer.parseInt(lhs.uriValue().toString()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), null)),
                    instC(AS_INST_TID.dom(URI_TID).rng(URI_TID), lst(T(URI_TID)), (lhs, inst) -> uri(lhs.uriValue(), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid())),
                    InstBuilder.build().tid(AS_INST_TID).dom(URI_TID).rng(REC_TID).argLst(REC_TYPE).body((lhs, _) -> Uri.Helper.uriToRec(lhs.asUri()))
                            .law(Law.pure)
                            .inverse(AS_INST_TID.dom(REC_TID).rng(URI_TID))
                            .create(),
                    InstBuilder.build().tid(HAS_INST_TID)
                            .dom(URI_TID, "a uri to check")
                            .rng(URI_TID.maybe(), "whether the domain matches arg regex")
                            .argLst(T(STR_TID), "the regex for matching")
                            .desc("check whether the lhs str matches the regex arg")
                            .body((lhs, inst) -> CommonUtil.findSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).strValue(), CommonUtil::guardPattern), lhs.uriValue().toString()) ? lhs : noobj())
                            .create(),
                    InstBuilder.build().tid(HAS_INST_TID)
                            .dom(URI_TID, "a uri to check")
                            .rng(URI_TID.maybe(), "whether the domain matches arg regex")
                            .argLst(T(URI_TID), "the regex for matching")
                            .desc("check whether the lhs str matches the regex arg")
                            .body((lhs, inst) -> (lhs.uriValue().test(inst.arg(0).uriValue()) || CommonUtil.findSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).uriValue().toString(), CommonUtil::guardPattern), lhs.uriValue().toString())) ? lhs : noobj())
                            .create(),
                    instC(SPLIT_INST_TID.dom(URI_TID).rng(LST_TID), lst(T(URI_TID)), (lhs, inst) -> lst(Arrays.stream(CommonUtil.splitSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).uriValue().toString(), CommonUtil::guardPattern), lhs.uriValue().toString())).map(MUri::uri)))
            ));
        }

    }

    final class Helper {

        private Helper() {
            // do nothing
        }

        /**
         * Whether a uri is the hole, the ring's zero ({@link #ZERO}), at any point but zero: a zero address is noobj,
         * not the hole. Only the uri spelled noobj alone is, as written, not as its dot segments fold: a path through a
         * segment named noobj ({@code noobj/x/..}, the wire's absent-answer mark, {@code http://h/noobj}) is an address
         * like any other, so no product of two addresses is the hole. A sum holding the hole as a term is a sum, which
         * {@link #sum} and {@link #withoutHoles} read.
         */
        public static boolean isHole(final fURI uri) {
            return !uri.p().isZero() && ZERO.uriValue().toString().equals(uri.p(cInt.ONE()).toString());
        }

        /**
         * THE WORD A URI SPELLS (Marko, 2026-11-28: a ring homomorphism onto lst::T): the uri read as a lst of letters,
         * the inverse of {@link Lst.Helper#asUri}, so a uri goes to its lst and back unchanged. Each term of the uri's sum
         * is one word: its PLACE first when it has one -- the scheme and the authority ({@code <ws://h:1>},
         * {@code <//0>}), the scheme alone ({@code <fs:>}) or the root ({@code </>}) -- then each segment, each hop of a
         * route as the authority it switches to ({@code <//1>}, {@link fURI#splitByAuthority}), and a branch's trailing
         * marker as the empty uri. The query rides on the last letter and the point on the word, where the lst sum
         * writes it, and the terms add as lsts: {@code a/{b,d}/c} is {@code [a,{b,d},c]} and {@code //0//1/data/g} is
         * {@code [<//0>,<//1>,data,g]}. The hole, the zero, is the lst of a hole. The map keeps the sum, and the product
         * whenever the right factor names no root and no scheme, which a product never reads on its right.
         */
        public static Lst asLst(final Uri uri) {
            if (isHole(uri.uriValue()))
                return lst(noobj());
            return Lst.Helper.sum(uri.uriValue().branches().filter(term -> !isHole(term)).map(term -> {
                final List<Obj> letters = new ArrayList<>();
                final List<fURI> factors = term.splitByAuthority();
                for (int i = 0; i < factors.size(); i++) {
                    final fURI factor = factors.get(i);
                    // the place is the location: its authority and its machine part (<//0::a>, <::a>)
                    if (null != factor.host() || (0 == i && !factor.machine().isEmpty()))
                        letters.add(uri(fURI.of(cInt.ONE(), 0 == i ? factor.scheme() : null, factor.host(), factor.port(),
                                factor.machine(), List.of(), cInt.ONE(), List.of(), new TreeMap<>(), List.of())));
                    else if (0 == i && null != factor.scheme())
                        letters.add(uri(f(factor.scheme() + ":" + (factor.isAbsolute() ? "/" : ""))));
                    else if (0 == i && factor.isAbsolute())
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
         * first read their operands so; the unit, a first power and a negation keep the spelling, as the rewriter does.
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
         * {@code depth} below {@code base} — the walk returns depth-N leaves, matching
         * the {@code >>.>>.>>} broadcast, so {@code >> N} is referentially the chain.
         */
        private static Obj readChildUris(final fURI pattern, final fURI base, final int depth) {
            // THE WALK IS THE SPACE'S LOGICAL TREE (Space.Helper#addresses): a stored entry, an address inside a stored
            // poly, and an interior address entries are stored below -- the directory a filesystem would materialize on
            // the way to a file -- are each a child, whatever the layout. The walk never invents an address: every one it
            // names has data at or below it. When no space supports the base uri, the walk is simply empty.
            if (!Machine.current().memory().hasSpaceFor(base))
                return noobj();
            // every address the walk names lies under the base (a + in the base stands for any one segment), so its
            // depth below the base is the difference in segment length -- the base's dots resolved, as the walk resolves
            // them (test:. is test:)
            final int baseDepth = base.resolve().segmentLength();
            final List<fURI> uris = Space.Helper.addresses(Machine.current().memory().getSpaceFor(base), pattern).stream()
                    .filter(u -> u.segmentLength() - baseDepth == depth)
                    .toList();
            // Preserve the base uri's absoluteness and branchness on every result — the
            // walk must not drift between relative/absolute or node/branch forms.
            return objs(uris.stream()
                    .map(u -> base.isRelative() ? u.asRelative() : u.asAbsolute())
                    .map(u -> base.isBranch() ? u.asBranch() : u.asNode())
                    .distinct()
                    .map(MUri::uri));
        }

        /**
         * A query value is stored as a raw string but is an mtron literal — parse it back to
         * its native type (1 → int::1, abc → uri:abc, !*test → the auto-from ref).  Fall back to
         * a plain str for anything that isn't a valid literal (free-text query values).
         */
        static Obj parseQ(final String value) {
            if (value.isEmpty())
                return Obj.none();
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
                // uri >> <int> — the walk: descend exactly <int> levels.  >> 0 is the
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
                    // uri >> <pattern> — the walk: enumerate every uri matching lhs + pattern.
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
                                Obj res = matchingRule.apply(uri(v));
                                // If an instruction is called and returns noobj, that's a failure.
                                if (res == null || res.isNothing())
                                    throw ProjectionFailureException.instance();
                                nextQMap.put(k, Str.Helper.cleanString(res));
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