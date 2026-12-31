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
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.PipeDrawingUtility;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.ADJ_REC_TID;
import static studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty.viewLength;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** Tabulate the coefficient of every ordered vertex pair, and read such a table back. */
final class AdjacencyMatrix {
    /** The cell of a vertex pair with no edge. */
    private static final String NO_EDGE = "·";
    /** A label or a cell: a run of non-space characters, with the spaces of a quoted str kept. */
    private static final Pattern TOKEN = Pattern.compile("(?:\"\"\"(?:(?!\"\"\").)*\"\"\"|'[^']*'|\"[^\"]*\"|\\S)+");

    private AdjacencyMatrix() {}

    static String draw(final Rec graph) {
        final Map<Obj, Map<Obj, cInt>> edges = new HashMap<>();
        final Map<Obj, String> labels = new LinkedHashMap<>();
        graph.jvm().forEach((key, neighbors) -> {
            final Obj source = key.c(1L);
            labels.computeIfAbsent(source, AdjacencyMatrix::label);
            final Map<Obj, cInt> row = edges.computeIfAbsent(source, ignored -> new HashMap<>());
            neighbors.stream().forEach(neighbor -> {
                final Obj destination = neighbor.c(1L);
                labels.computeIfAbsent(destination, AdjacencyMatrix::label);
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
                appendCell(matrix, null == weight || weight.isZero() ? NO_EDGE : weight.toString(), widths.get(destination));
            }
        }
        return matrix.append('\n').toString();
    }

    /**
     * A vertex's label: a uri is written as the mtron reader reads it back, in brackets where its bare text reads as
     * other mtron ({@code <//ginger.local>}), and any other obj as the pipe diagram labels it.
     */
    private static String label(final Obj vertex) {
        return vertex.isUri()
                ? ObjmtronSerializer.single().write(uri(vertex.uriValue()))
                : PipeDrawingUtility.label(vertex);
    }

    /**
     * The inverse of {@link #draw}: the outgoing neighbors of each vertex of a matrix. A cell that is not · is an edge
     * from its row's vertex to its column's, at the coefficient the cell states. Each label is read as the obj it
     * denotes, a row with no edge adds no source, and a repeated row or column adds its edges. A ragged row, a row
     * label that is not a column label, a label that does not parse and a cell that is neither · nor a coefficient are
     * refused. A label loses what the drawing drops: a vertex's type, and the line breaks of a str.
     */
    static Rec read(final String matrix) {
        final List<List<String>> lines = matrix.lines()
                .filter(line -> !line.isBlank())
                .map(line -> TOKEN.matcher(line).results().map(MatchResult::group).toList())
                .toList();
        final Map<Obj, Obj> rows = new LinkedHashMap<>();
        if (!lines.isEmpty()) {
            final List<String> labels = lines.getFirst();
            final List<Obj> vertices = labels.stream().map(AdjacencyMatrix::vertex).toList();
            for (final List<String> row : lines.subList(1, lines.size())) {
                if (row.size() != labels.size() + 1)
                    throw MTronException.of("matrix row %s is ragged: its cells %s do not match the columns %s",
                            row.getFirst(), row.subList(1, row.size()), labels);
                final int source = labels.indexOf(row.getFirst());
                if (-1 == source)
                    throw MTronException.of("matrix row label %s is not a column label of %s", row.getFirst(), labels);
                rows.merge(vertices.get(source), objs(IntStream.range(0, labels.size())
                        .filter(column -> !NO_EDGE.equals(row.get(column + 1)))
                        .mapToObj(column -> vertices.get(column).c(weight(row.get(column + 1))))
                        .filter(edge -> !edge.isNoObj())), Obj::append);
            }
        }
        return rec(rows, ADJ_REC_TID, null);
    }

    /** The obj a label denotes, read by the mtron reader. */
    private static Obj vertex(final String label) {
        final Obj vertex = ObjmtronSerializer.parse(label);
        if (vertex.isFail())
            throw MTronException.of("matrix label %s does not parse: %s", label, vertex);
        return vertex;
    }

    /**
     * The coefficient a cell states, written as the matrix writes it. A named bound is refused: a pattern binds one, and
     * a matrix of data has none.
     */
    private static cInt weight(final String cell) {
        try {
            final cInt weight = cInt.of(cell);
            if (!weight.isVariable() && weight.toString().equals(cell))
                return weight;
        } catch (final NumberFormatException | MTronException e) {
            // a cell that is not a coefficient is refused below
        }
        throw MTronException.of("matrix cell %s is neither %s nor a coefficient", cell, NO_EDGE);
    }

    private static void appendCell(final StringBuilder matrix, final String text, final int width) {
        matrix.append(" ".repeat(2 + width - viewLength(text))).append(text);
    }
}
