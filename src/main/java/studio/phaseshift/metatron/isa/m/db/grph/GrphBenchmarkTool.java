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
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Parser;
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
 * THE GRAPH BENCHMARK: one traversal, written as an mtron expression and as the Gremlin it stands for, run against one
 * graph space five ways, and the expression's compile timed alone. The mtron expression runs with the gremlin pushdown
 * on (each run of graph steps compiled to one {@code gremlin(...)} call) and off (unfused, step by step). The Gremlin
 * runs through the space, as the {@code gremlin} instruction runs a script (its results the space's objs); as a script,
 * parsed and iterated on the space's traversal source; and as a traversal, built once on that source and a clone of it
 * iterated each run, so no run parses a script, as Java code that calls {@code graph.traversal()} runs it. On an
 * embedded graph the traversal runs in this JVM, and on a remote graph it is bytecode sent to the graph's Gremlin
 * Server. Each side is evaluated from its text, warmed up, then timed run by run. Each result is a bag of objs, an
 * element named by its vid, so the five compare with each other and with an expected result. Traversal to script is the
 * cost of parsing Gremlin, script to space the cost of the objs, and space to fused the cost of mtron. The compile side
 * times a parse and a compile of the expression's code, which the compile cache, keeping a text's code, never answers;
 * it answers the fused side's every run after its first where the compile read no data (ProcessCompiler.Cache).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class GrphBenchmarkTool {

    private GrphBenchmarkTool() {
    }

    /**
     * One traversal's results, fused, unfused, through the space, as a script and as a traversal, with each run's time
     * in nanoseconds, the time each compile of the expression took, and what the fused side pushed down: the
     * {@code gremlin} calls and native plans its compile holds, by name, else a dash.
     */
    public record Measurement(String mtron, String gremlin, String pushdown, Obj fused, Obj unfused, Obj space, Obj script,
                              Obj traversal, long[] compileNanos, long[] fusedNanos, long[] unfusedNanos,
                              long[] spaceNanos, long[] scriptNanos, long[] traversalNanos) {
    }

    /**
     * How often a side runs: {@code warmups} times untimed, then {@code runs} times timed, at least once. An unfused
     * side run {@link #NONE} is not run.
     */
    public record Runs(int warmups, int runs) {
        public static final Runs NONE = new Runs(0, 0);
    }

    /**
     * Run a traversal five ways: the mtron expression with the pushdown on, the same expression in a frame whose
     * pushdown is off, the Gremlin through the space, as a script and as a traversal; and compile the expression alone.
     * Each side runs as {@code runs} says and returns what its last run returned, and the unfused side runs as
     * {@code unfusedRuns} says: step by step, a traversal can take far longer than its pushdown, as over a network each
     * step is its own round trip. An unfused side run {@link Runs#NONE} has an empty result and no timed run. The mtron sides
     * run with the type checks in {@code checks} on and every other off, and the checks the machine had on are back on
     * when it ends: none, as Gremlin checks nothing (Marko, 2026-12-23), or the machine's own, to time an expression as
     * the machine runs it.
     */
    public static Measurement measure(final grphSpace space, final String mtron, final String gremlin,
                                      final Set<fURI> checks, final Runs runs, final Runs unfusedRuns) {
        final Typer typer = Machine.current().compiler().process().typer();
        final Set<fURI> enabled = Typer.CHECKS.stream().filter(typer::asserts).collect(Collectors.toSet());
        try {
            // a pushed frame shares the machine's compiler, so the frame's typer is this one
            Typer.CHECKS.forEach(flag -> typer.asserts(flag, checks.contains(flag)));
            // A LOST PUSHDOWN IS A FLAG, NOT A TIMING (2026-12-24): for every count row the fused side timed the walk, as
            // the resolver's memo masked the native plans, and nothing said so
            final Obj compiled = Machine.current().compiler().process().apply(str(mtron));
            final String pushdown = (compiled.isCall() ? compiled.asCall().insts() : List.<Inst>of()).stream()
                    .filter(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath()) || inst.tid().basePath().hasPrefix(GRPH_REWRITE_TID))
                    .map(inst -> inst.tid().name())
                    .reduce((a, b) -> a + "," + b)
                    .orElse("-");
            // ... the compile itself, its parse included: of the code the text parses to, as the compile cache keeps a
            // text's code (ProcessCompiler.Cache), which the fused side is answered with when it runs again
            final Timed compile = time(() -> List.of(
                    Machine.current().compiler().process().apply(Parser.Helper.toCode(Machine.parse(mtron)))), runs);
            final Timed fused = time(() -> Machine.evaluate(mtron).stream().toList(), runs);
            final Timed unfused = Runs.NONE.equals(unfusedRuns) ? new Timed(List.of(), new long[0]) : unfused(mtron, unfusedRuns);
            final Timed spaced = time(() -> grphInstSet.runGremlin(space, gremlin).stream().toList(), runs);
            final Timed script = time(() -> script(space, gremlin), runs);
            final Traversal.Admin<?, ?> built = traversal(space, gremlin);
            final Timed traversal = time(() -> built.clone().toList(), runs);
            return new Measurement(mtron, gremlin, pushdown, result(space, fused.result()), result(space, unfused.result()),
                    result(space, spaced.result()), result(space, script.result()), result(space, traversal.result()),
                    compile.nanos(), fused.nanos(), unfused.nanos(), spaced.nanos(), script.nanos(), traversal.nanos());
        } finally {
            Typer.CHECKS.forEach(flag -> typer.asserts(flag, enabled.contains(flag)));
        }
    }

    /**
     * The measurements as a table: what the fused side pushed down, the median and 95th percentile run of each side in
     * microseconds, and the fused, unfused, space and script sides' medians over the traversal side's. A side that was
     * not run is a dash.
     */
    public static String table(final List<Measurement> measurements) {
        final int width = measurements.stream().mapToInt(m -> m.mtron().length()).max().orElse(5);
        final int pushed = measurements.stream().mapToInt(m -> m.pushdown().length()).max().orElse(8);
        final String row = "%-" + width + "s %-" + Math.max(8, pushed) + "s"
                + " %11s %11s %10s %10s %11s %11s %10s %10s %10s %10s %13s %13s %10s %12s %10s %11s%n";
        final StringBuilder table = new StringBuilder(row.formatted("mtron", "pushdown",
                "compile p50", "compile p95", "fused p50", "fused p95", "unfused p50", "unfused p95",
                "space p50", "space p95", "script p50", "script p95", "traversal p50", "traversal p95",
                "fused/trav", "unfused/trav", "space/trav", "script/trav"));
        for (final Measurement m : measurements) {
            final double traversal = micros(m.traversalNanos(), 0.5);
            table.append(row.formatted(m.mtron(), m.pushdown(),
                    cell(m.compileNanos(), 0.5), cell(m.compileNanos(), 0.95),
                    cell(m.fusedNanos(), 0.5), cell(m.fusedNanos(), 0.95),
                    cell(m.unfusedNanos(), 0.5), cell(m.unfusedNanos(), 0.95),
                    cell(m.spaceNanos(), 0.5), cell(m.spaceNanos(), 0.95),
                    cell(m.scriptNanos(), 0.5), cell(m.scriptNanos(), 0.95),
                    cell(m.traversalNanos(), 0.5), cell(m.traversalNanos(), 0.95),
                    ratio(m.fusedNanos(), traversal), ratio(m.unfusedNanos(), traversal),
                    ratio(m.spaceNanos(), traversal), ratio(m.scriptNanos(), traversal)));
        }
        return table.toString();
    }

    private static String cell(final long[] nanos, final double quantile) {
        return 0 == nanos.length ? "-" : "%.1f".formatted(micros(nanos, quantile));
    }

    private static String ratio(final long[] nanos, final double traversal) {
        return 0 == nanos.length ? "-" : "%.1fx".formatted(micros(nanos, 0.5) / traversal);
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
    private static Timed unfused(final String mtron, final Runs runs) {
        final Machine frame = Machine.current().push(f("~::grph_benchmark::"));
        try {
            final Obj off = Machine.evaluate("*~::instset/rewrite/%1$s.inactive().to(~::instset/rewrite/%1$s)"
                    .formatted(GREMLIN_PUSHDOWN_TID.name()));
            final Obj compiled = Machine.current().compiler().process().apply(str(mtron));
            if (off.isFail() || (compiled.isCode() && compiled.asCode().insts().stream()
                    .anyMatch(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath()))))
                throw MTronException.of("the pushdown is on in the unfused frame: %s compiles to %s", mtron, compiled);
            return time(() -> Machine.evaluate(mtron).stream().toList(), runs);
        } finally {
            frame.pop();
        }
    }

    private static Timed time(final Supplier<List<?>> run, final Runs runs) {
        for (int i = 0; i < runs.warmups(); i++)
            run.get();
        final long[] nanos = new long[Math.max(1, runs.runs())];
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
     * The Gremlin as a script: evaluated on the space's traversal source, as the gremlin instruction evaluates one, and
     * iterated to its end.
     */
    private static List<?> script(final grphSpace space, final String script) {
        final Object result = evaluate(space, script);
        return result instanceof Traversal<?, ?> traversal ? traversal.toList() : List.of(result);
    }

    /**
     * The Gremlin as a traversal: the script evaluated once on the space's traversal source, and never iterated, so each
     * run iterates a clone of it, its steps and its bytecode, and parses nothing.
     */
    private static Traversal.Admin<?, ?> traversal(final grphSpace space, final String script) {
        if (evaluate(space, script) instanceof Traversal<?, ?> traversal)
            return traversal.asAdmin();
        throw MTronException.of("the gremlin is no traversal: %s", script);
    }

    private static Object evaluate(final grphSpace space, final String script) {
        final GremlinScriptEngine engine = grphInstSet.GREMLIN_ENGINE.get();
        engine.put("g", space.sjvm());
        return MTronException.wrap(() -> engine.eval(script));
    }

    /**
     * A result as a bag of objs: an element, live or native, as its vid, an obj without the vid a read anchors on it
     * (a script's and a traversal's values have none), and any other value as the obj it converts to.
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
