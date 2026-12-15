/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.decider;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.LinkedHashMap;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** Caller-observed latency of complete replicated sums, keyed by logical read and executable owner. */
public final class ReplicaHistory {
    public static final String PROBE = "latency_probe";

    private static final String PREFIX = "decider/sum";
    /** The coordinator owns execution history across all compilers that plan on it. */
    public static Analyzer analyzer() {
        return Machine.current().compiler().activeAnalyzer();
    }

    /** Only keys in the shape emitted by probe(read, choice) can select measured execution. */
    public static String probe(final fURI codeType) {
        final String key = codeType.q(PROBE);
        if (key == null || !key.startsWith(PREFIX + "/")) return null;
        final String[] parts = key.substring(PREFIX.length() + 1).split("/", -1);
        return parts.length == 2 && isSegment(parts[0]) && isSegment(parts[1]) ? key : null;
    }

    private static boolean isSegment(final String segment) {
        if (segment.isEmpty()) return false;
        try {
            final byte[] bytes = Base64.getUrlDecoder().decode(segment);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(segment);
        } catch (final IllegalArgumentException invalid) {
            return false;
        }
    }

    private ReplicaHistory() {
    }

    /** Encode each entire URI as one literal probe segment, including its authority, branches and query. */
    public static fURI probe(final Obj read, final Obj choice) {
        return f(PREFIX).extend(segment(read)).extend(segment(choice));
    }

    private static String segment(final Obj key) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(key.uriValue().toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Price only the complete alternatives already admitted by the structure compiler. */
    static void score(final Report report, final Compiler compiler) {
        final Obj policy = compiler.decider().policy();
        final Analyzer analyzer = policy.isUri() && !Decider.DISTRIBUTED.equals(policy) ? analyzer() : null;
        final boolean enabled = policy.isUri() && analyzer != null && report.reads().jvm().size() == 1
                && report.reads().jvm().getFirst().isUri();
        if (!enabled && report.candidates().jvm().values().stream().noneMatch(c -> c.asRec().atDirect(PROBE).isUri())) return;
        final Rec candidates = rec();
        report.candidates().jvm().forEach((key, value) -> {
            final Rec candidate = rec(new LinkedHashMap<>(value.asRec().jvm()));
            final Rec cost = rec(new LinkedHashMap<>(candidate.atDirect("cost").asRec().jvm()));
            if (uri("history").equals(cost.atDirect("basis"))) {
                cost.jvm().remove(uri("latency_ns"));
                cost.jvm().remove(uri("basis"));
            }
            candidate.jvm().put(uri("cost"), cost);
            candidate.jvm().remove(uri("evidence"));
            candidate.jvm().remove(uri(PROBE));
            candidates.jvm().put(key, candidate);
        });
        report.candidates(candidates);
        if (!enabled) return;
        final Obj read = report.reads().jvm().getFirst();
        final Rec history = analyzer.analysis();
        final Rec timers = rec();
        candidates.jvm().forEach((choice, candidate) -> {
            final fURI probe = probe(read, choice);
            candidate.asRec().jvm().put(uri(PROBE), uri(probe));
            final Obj timer = history.atDirect(probe);
            if (timer.isRec() && timer.asRec().atDirect("count").isInt() && timer.asRec().atDirect("count").intValue() > 0)
                timers.jvm().put(choice, timer);
        });
        candidates.jvm().forEach((choice, candidate) -> price(read, choice, candidate.asRec(), timers, policy.uriValue()));
    }

    private static void price(final Obj read, final Obj choice, final Rec candidate, final Rec timers, final fURI policy) {
        final boolean local = choice.equals(uri("local"));
        final List<fURI> paths = local ? List.of(f("sum/owner_history/local")) : policy.branches().toList();
        final Rec contributions = rec();
        BigDecimal numerator = BigDecimal.ZERO;
        BigDecimal denominator = BigDecimal.ZERO;
        boolean complete = true;
        for (final fURI path : paths) {
            final List<String> steps = path.segments();
            if (steps.size() != 3 || !steps.getFirst().equals("sum") || !uri(steps.getLast()).equals(candidate.atDirect("mode"))) continue;
            final String source = steps.get(1);
            if ((!source.equals("owner_history") && !source.equals("peer_history")) || !path.p().isExact()
                    || path.p().min() == null || path.p().min() <= 0) {
                complete = false;
                break;
            }
            BigDecimal elapsed = BigDecimal.ZERO;
            BigDecimal samples = BigDecimal.ZERO;
            final Rec observations = rec();
            for (final var observation : timers.jvm().entrySet()) {
                final Obj owner = observation.getKey();
                if (source.equals("owner_history") ? !owner.equals(choice) : owner.equals(choice) || owner.equals(uri("local"))) continue;
                final Rec timer = observation.getValue().asRec();
                observations.jvm().put(owner, timer);
                elapsed = elapsed.add(BigDecimal.valueOf(timer.atDirect("total").intValue()));
                samples = samples.add(BigDecimal.valueOf(timer.atDirect("count").intValue()));
            }
            if (samples.signum() == 0) {
                complete = false;
                continue;
            }
            // Contract the middle vertex. The endpoint arrow carries the policy path's multiplicity.
            final Obj visit = rel(read, uri("sum")).mult(rel(uri(steps.getFirst()), uri(source)));
            final Obj arrow = visit.asRel().mult(
                    rel(uri(source), candidate.atDirect("mode")).c(path.p()).asRel());
            final BigDecimal weight = BigDecimal.valueOf(arrow.c().min());
            final BigDecimal mean = elapsed.divide(samples, MathContext.DECIMAL128);
            contributions.jvm().put(uri(path), rec("observations", observations, "mean_ns", jnt(nanos(mean)), "arrow", arrow));
            numerator = numerator.add(mean.multiply(weight));
            denominator = denominator.add(weight);
        }
        candidate.jvm().put(uri("evidence"), contributions);
        final Rec cost = candidate.atDirect("cost");
        if (complete && denominator.signum() > 0 && cost.atDirect("latency_ns").isNoObj()) {
            cost.jvm().put(uri("latency_ns"), jnt(nanos(numerator.divide(denominator, MathContext.DECIMAL128))));
            cost.jvm().put(uri("basis"), uri("history"));
        }
    }

    private static long nanos(final BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
