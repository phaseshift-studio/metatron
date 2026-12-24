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

package studio.phaseshift.metatron.isa.m.db.grph;

import org.apache.tinkerpop.gremlin.jsr223.GremlinScriptEngine;
import org.apache.tinkerpop.gremlin.process.traversal.Traversal;
import org.apache.tinkerpop.gremlin.structure.Element;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.grph.space.ElementRec;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MObjFactory;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GREMLIN_INST_TID;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GREMLIN_PUSHDOWN_TID;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_REWRITE_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE GRAPH BENCHMARK: one traversal, written as an mtron expression and as the raw Gremlin it stands for, run against
 * one graph space four ways. The mtron expression runs with the gremlin pushdown on (each run of graph steps compiled to
 * one {@code gremlin(...)} call) and off (unfused, step by step); the Gremlin runs through the space, as the
 * {@code gremlin} instruction runs a script (its results the space's objs), and raw, on the space's traversal source.
 * Each is evaluated from its text, warmed up, then timed run by run. Each result is a bag of objs, an element named by
 * its vid, so the four compare with each other and with an expected result. Raw to space is the cost of the objs, and
 * space to fused the cost of compiling mtron.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class GrphBenchmarkTool {

    private GrphBenchmarkTool() {
    }

    /**
     * One traversal's results, fused, unfused, through the space and raw, with each run's time in nanoseconds, and what
     * the fused side pushed down: the {@code gremlin} calls and native plans its compile holds, by name, else a dash.
     */
    public record Measurement(String mtron, String gremlin, String pushdown, Obj fused, Obj unfused, Obj space, Obj raw,
                              long[] fusedNanos, long[] unfusedNanos, long[] spaceNanos, long[] rawNanos) {
    }

    /**
     * Run a traversal four ways: the mtron expression with the pushdown on, the same expression in a frame whose
     * pushdown is off, the Gremlin through the space, and the raw Gremlin. Each side is run {@code warmups} times
     * untimed, then {@code runs} times (at least once), and returns what its last run returned. The mtron sides run
     * with every type check off, as raw Gremlin checks nothing (Marko, 2026-12-23), and the checks the machine had on
     * are back on when it ends. With {@code withUnfused} false the unfused side is not run: its result is empty and no
     * run of it is timed, for a traversal that takes too long step by step to run every time.
     */
    public static Measurement measure(final grphSpace space, final String mtron, final String gremlin,
                                      final int warmups, final int runs, final boolean withUnfused) {
        final Typer typer = Machine.current().compiler().process().typer();
        final Set<fURI> checks = Typer.CHECKS.stream().filter(typer::asserts).collect(Collectors.toSet());
        try {
            // a pushed frame shares the machine's compiler, so the frame's typer is this one
            Typer.CHECKS.forEach(flag -> typer.asserts(flag, false));
            // A LOST PUSHDOWN IS A FLAG, NOT A TIMING (2026-12-24): for every count row the fused side timed the walk, as
            // the resolver's memo masked the native plans, and nothing said so
            final Obj compiled = Machine.current().compiler().process().apply(str(mtron));
            final String pushdown = (compiled.isCall() ? compiled.asCall().insts() : List.<Inst>of()).stream()
                    .filter(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath()) || inst.tid().basePath().hasPrefix(GRPH_REWRITE_TID))
                    .map(inst -> inst.tid().name())
                    .reduce((a, b) -> a + "," + b)
                    .orElse("-");
            final Timed fused = time(() -> Machine.evaluate(mtron).stream().toList(), warmups, runs);
            final Timed unfused = withUnfused ? unfused(mtron, warmups, runs) : new Timed(List.of(), new long[0]);
            final Timed spaced = time(() -> grphInstSet.runGremlin(space, gremlin).stream().toList(), warmups, runs);
            final Timed raw = time(() -> traverse(space, gremlin), warmups, runs);
            return new Measurement(mtron, gremlin, pushdown, result(space, fused.result()), result(space, unfused.result()),
                    result(space, spaced.result()), result(space, raw.result()),
                    fused.nanos(), unfused.nanos(), spaced.nanos(), raw.nanos());
        } finally {
            Typer.CHECKS.forEach(flag -> typer.asserts(flag, checks.contains(flag)));
        }
    }

    /**
     * The measurements as a table: what the fused side pushed down, the median and 95th percentile run of each side in
     * microseconds, and each other side's median over raw Gremlin's. A side that was not run is a dash.
     */
    public static String table(final List<Measurement> measurements) {
        final int width = measurements.stream().mapToInt(m -> m.mtron().length()).max().orElse(5);
        final int pushed = measurements.stream().mapToInt(m -> m.pushdown().length()).max().orElse(8);
        final String row = "%-" + width + "s %-" + Math.max(8, pushed) + "s %10s %10s %11s %11s %10s %10s %10s %10s %9s %11s %9s%n";
        final StringBuilder table = new StringBuilder(row.formatted("mtron", "pushdown", "fused p50", "fused p95",
                "unfused p50", "unfused p95", "space p50", "space p95", "raw p50", "raw p95",
                "fused/raw", "unfused/raw", "space/raw"));
        for (final Measurement m : measurements) {
            final double raw = micros(m.rawNanos(), 0.5);
            table.append(row.formatted(m.mtron(), m.pushdown(),
                    cell(m.fusedNanos(), 0.5), cell(m.fusedNanos(), 0.95),
                    cell(m.unfusedNanos(), 0.5), cell(m.unfusedNanos(), 0.95),
                    cell(m.spaceNanos(), 0.5), cell(m.spaceNanos(), 0.95),
                    cell(m.rawNanos(), 0.5), cell(m.rawNanos(), 0.95),
                    ratio(m.fusedNanos(), raw), ratio(m.unfusedNanos(), raw), ratio(m.spaceNanos(), raw)));
        }
        return table.toString();
    }

    private static String cell(final long[] nanos, final double quantile) {
        return 0 == nanos.length ? "-" : "%.1f".formatted(micros(nanos, quantile));
    }

    private static String ratio(final long[] nanos, final double raw) {
        return 0 == nanos.length ? "-" : "%.1fx".formatted(micros(nanos, 0.5) / raw);
    }

    /**
     * A side's last result, and the time each run took.
     */
    private record Timed(List<?> result, long[] nanos) {
    }

    /**
     * The unfused side: the expression evaluated in a frame whose pushdown is off. A frame whose pushdown is still on
     * fails the measurement, as its side would be fused.
     */
    private static Timed unfused(final String mtron, final int warmups, final int runs) {
        final Machine frame = Machine.current().push(f("~::grph_benchmark::"));
        try {
            final Obj off = Machine.evaluate("*~::instset/rewrite/%1$s.inactive().to(~::instset/rewrite/%1$s)"
                    .formatted(GREMLIN_PUSHDOWN_TID.name()));
            final Obj compiled = Machine.current().compiler().process().apply(str(mtron));
            if (off.isFail() || (compiled.isCode() && compiled.asCode().insts().stream()
                    .anyMatch(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath()))))
                throw MTronException.of("the pushdown is on in the unfused frame: %s compiles to %s", mtron, compiled);
            return time(() -> Machine.evaluate(mtron).stream().toList(), warmups, runs);
        } finally {
            frame.pop();
        }
    }

    private static Timed time(final Supplier<List<?>> run, final int warmups, final int runs) {
        for (int i = 0; i < warmups; i++)
            run.get();
        final long[] nanos = new long[Math.max(1, runs)];
        for (int i = 0; i < nanos.length - 1; i++) {
            final long start = System.nanoTime();
            run.get();
            nanos[i] = System.nanoTime() - start;
        }
        final long start = System.nanoTime();
        final List<?> result = run.get();
        nanos[nanos.length - 1] = System.nanoTime() - start;
        return new Timed(result, nanos);
    }

    /**
     * Raw Gremlin: the script evaluated on the space's traversal source, as the gremlin instruction evaluates one, and
     * iterated to its end.
     */
    private static List<?> traverse(final grphSpace space, final String script) {
        final GremlinScriptEngine engine = grphInstSet.GREMLIN_ENGINE.get();
        engine.put("g", space.sjvm());
        final Object result = MTronException.wrap(() -> engine.eval(script));
        return result instanceof Traversal<?, ?> traversal ? traversal.toList() : List.of(result);
    }

    /**
     * A result as a bag of objs: an element, live or native, as its vid, an obj without the vid a read anchors on it
     * (raw Gremlin's values have none), and any other value as the obj it converts to.
     */
    private static Obj result(final grphSpace space, final List<?> members) {
        return objs(members.stream().<Obj>map(member -> switch (member) {
            case ElementRec<?> element -> uri(element.elementVID());
            case Element element -> uri(space.elementRec(element).elementVID());
            case Obj obj -> obj.vid(null);
            default -> MObjFactory.single().toObj(member);
        }));
    }

    private static double micros(final long[] nanos, final double quantile) {
        final long[] sorted = nanos.clone();
        Arrays.sort(sorted);
        return sorted[Math.min(sorted.length - 1, Math.max(0, (int) Math.ceil(quantile * sorted.length) - 1))] / 1000.0;
    }
}
