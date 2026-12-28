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

package studio.phaseshift.metatron.isa.m.strct;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty.viewLength;

/** Tabulate the coefficient of every ordered vertex pair. */
public final class AdjacencyMatrix {
    private AdjacencyMatrix() {}

    public static String draw(final Rec graph) {
        final Map<Obj, Map<Obj, cInt>> edges = new HashMap<>();
        final Map<Obj, String> labels = new LinkedHashMap<>();
        graph.jvm().forEach((key, neighbors) -> {
            final Obj source = key.c(1L);
            labels.computeIfAbsent(source, PipeDiagramUtility::label);
            final Map<Obj, cInt> row = edges.computeIfAbsent(source, ignored -> new HashMap<>());
            neighbors.stream().forEach(neighbor -> {
                final Obj destination = neighbor.c(1L);
                labels.computeIfAbsent(destination, PipeDiagramUtility::label);
                row.merge(destination, key.c().mult(neighbor.c()), cInt::plus);
            });
        });
        if (labels.isEmpty()) return "";
        final List<Obj> vertices = labels.keySet().stream().sorted(Comparator.comparing(labels::get)).toList();
        final int labelWidth = labels.values().stream().mapToInt(name -> viewLength(name)).max().orElse(0);
        final Map<Obj, Integer> widths = new HashMap<>();
        labels.forEach((vertex, name) -> widths.put(vertex, Math.max(1, viewLength(name))));
        edges.values().forEach(row -> row.forEach((vertex, weight) ->
                widths.merge(vertex, weight.toString().length(), Math::max)));
        final StringBuilder matrix = new StringBuilder("\n").append(" ".repeat(labelWidth));
        for (final Obj destination : vertices)
            appendCell(matrix, labels.get(destination), widths.get(destination));
        for (final Obj source : vertices) {
            matrix.append('\n');
            final String name = labels.get(source);
            matrix.append(name).append(" ".repeat(labelWidth - viewLength(name)));
            final Map<Obj, cInt> row = edges.getOrDefault(source, Map.of());
            for (final Obj destination : vertices) {
                final cInt weight = row.get(destination);
                appendCell(matrix, null == weight || weight.isZero() ? "·" : weight.toString(), widths.get(destination));
            }
        }
        return matrix.append('\n').toString();
    }

    private static void appendCell(final StringBuilder matrix, final String text, final int width) {
        matrix.append(" ".repeat(2 + width - viewLength(text))).append(text);
    }
}
