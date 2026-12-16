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

package studio.phaseshift.metatron;

import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;

/** Captures the compiler's formatted plan on the machine that will execute each graph lookup. */
public final class GraphQueryReport {
    private static final String EXPLAIN = "explain()>>format";
    private record Entry(String label, String plan, Obj result) { }
    private final List<Entry> entries = new ArrayList<>();
    private long explainNanos;

    public Obj evaluate(final String label, final String expression) {
        return evaluate(label, () -> Machine.evaluate(expression + "." + EXPLAIN), () -> Machine.evaluate(expression));
    }

    public Obj evaluate(final String label, final Function<Code, Obj> evaluator, final Code query) {
        return evaluate(label, () -> {
            final var insts = new ArrayList<>(query.insts());
            insts.addAll(code(EXPLAIN).insts());
            return evaluator.apply(code(insts));
        }, () -> evaluator.apply(query));
    }

    private Obj evaluate(final String label, final Supplier<Obj> explain, final Supplier<Obj> query) {
        final long start = System.nanoTime();
        final Obj formatted = explain.get();
        if (formatted.isFail()) throw formatted.asFail().asException();
        final String plan = formatted.strValue();
        if (plan.isBlank()) throw new AssertionError("empty query plan for " + label);
        explainNanos += System.nanoTime() - start;
        final Obj result = query.get();
        if (result.isFail()) throw result.asFail().asException();
        entries.add(new Entry(label, plan, result));
        return result;
    }

    public long explainNanos() {
        return explainNanos;
    }

    public void print(final String workflow) {
        for (final Entry entry : entries)
            System.out.printf("GRAPH_QUERY %s %s%n%s%nresult=%s%n", workflow, entry.label, entry.plan, entry.result);
    }
}
