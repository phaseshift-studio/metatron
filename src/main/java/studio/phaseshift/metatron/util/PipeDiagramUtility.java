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

package studio.phaseshift.metatron.util;

import org.jline.utils.WCWidth;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/** Draw a directed adjacency record without consulting the machine or following its addresses. */
public final class PipeDiagramUtility {
    private PipeDiagramUtility() {}

    public static String draw(final Rec graph) {
        return draw(graph, Obj::stream);
    }

    /** Draw rows whose values encode their neighbors in a domain-specific representation. */
    public static String draw(final Rec graph, final Function<Obj, Stream<Obj>> neighborsOf) {
        final Map<Obj, Set<Obj>> outgoing = new LinkedHashMap<>();
        final Map<Obj, Set<Obj>> incoming = new LinkedHashMap<>();
        graph.jvm().forEach((source, targets) -> {
            final Set<Obj> neighbors = outgoing.computeIfAbsent(source, key -> new LinkedHashSet<>());
            neighborsOf.apply(targets).forEach(target -> {
                final Obj vertex = target.p(1);
                neighbors.add(vertex);
                outgoing.computeIfAbsent(vertex, key -> new LinkedHashSet<>());
                incoming.computeIfAbsent(vertex, key -> new LinkedHashSet<>()).add(source);
            });
        });
        final Set<Obj> remaining = new LinkedHashSet<>(outgoing.keySet());
        final List<String> components = new ArrayList<>();
        while (!remaining.isEmpty()) {
            final List<Obj> component = new ArrayList<>();
            final Deque<Obj> queue = new ArrayDeque<>();
            queue.add(remaining.iterator().next());
            while (!queue.isEmpty()) {
                final Obj vertex = queue.remove();
                if (!remaining.remove(vertex)) continue;
                component.add(vertex);
                queue.addAll(outgoing.get(vertex));
                queue.addAll(incoming.getOrDefault(vertex, Set.of()));
            }
            final List<Obj> roots = component.stream().filter(v -> !incoming.containsKey(v)).toList();
            final boolean tree = roots.size() == 1 && component.stream().allMatch(v -> incoming.getOrDefault(v, Set.of()).size() <= 1);
            if (tree)
                components.add(tree(roots.getFirst(), outgoing));
            else if (component.stream().allMatch(v -> outgoing.get(v).size() == 1 && incoming.getOrDefault(v, Set.of()).size() == 1))
                components.add(ring(component.getFirst(), outgoing));
            else
                components.add(arcs(component, outgoing));
        }
        final String drawing = String.join("\n\n", components);
        // As in explain(), keep the multiline string delimiters outside the diagram.
        return drawing.contains("\n") ? "\n" + drawing + "\n" : drawing;
    }

    private static String label(final Obj value) {
        return (value.isUri() ? value.uriValue().toString() : value.toString())
                .replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t").replace("\u001b", "\\e");
    }

    private record Branch(Obj vertex, String indent, String joint) {}

    private static String tree(final Obj root, final Map<Obj, Set<Obj>> outgoing) {
        final List<String> lines = new ArrayList<>();
        final Deque<Branch> stack = new ArrayDeque<>();
        stack.push(new Branch(root, "", ""));
        while (!stack.isEmpty()) {
            final Branch branch = stack.pop();
            lines.add(branch.indent + branch.joint + label(branch.vertex));
            final String indent = branch.indent + switch (branch.joint) {
                case "" -> "";
                case "├─► " -> "│   ";
                default -> "    ";
            };
            final List<Obj> children = List.copyOf(outgoing.get(branch.vertex));
            for (int i = children.size() - 1; i >= 0; i--)
                stack.push(new Branch(children.get(i), indent, i == children.size() - 1 ? "└─► " : "├─► "));
        }
        return String.join("\n", lines);
    }

    /** Follow the successors once, closing the last edge underneath the row of vertices. */
    private static String ring(final Obj first, final Map<Obj, Set<Obj>> outgoing) {
        final StringBuilder path = new StringBuilder("┌");
        Obj vertex = first;
        do {
            path.append("─► ").append(label(vertex)).append(' ');
            vertex = outgoing.get(vertex).iterator().next();
        } while (!vertex.equals(first));
        path.append("─┐");
        final int width = path.codePoints().map(c -> Math.max(0, WCWidth.wcwidth(c))).sum();
        return path + "\n└" + "─".repeat(width - 2) + "┘";
    }

    /** Each edge has its own horizontal track. Separate columns enter and leave each vertex. */
    private static String arcs(final List<Obj> vertices, final Map<Obj, Set<Obj>> outgoing) {
        final Map<Obj, Integer> ports = new LinkedHashMap<>();
        final StringBuilder labels = new StringBuilder();
        int width = 0;
        for (final Obj vertex : vertices) {
            if (!labels.isEmpty()) {
                labels.append("  ");
                width += 2;
            }
            ports.put(vertex, width);
            final String name = label(vertex);
            labels.append('[').append(name).append(']');
            width += 2 + name.codePoints().map(c -> Math.max(0, WCWidth.wcwidth(c))).sum();
        }
        final char[] vertical = new char[width];
        Arrays.fill(vertical, ' ');
        final StringBuilder result = new StringBuilder();
        for (final Obj source : vertices) {
            final int from = ports.get(source) + 1;
            for (final Obj target : outgoing.get(source)) {
                final int to = ports.get(target);
                final int left = Math.min(from, to);
                final int right = Math.max(from, to);
                final char[] row = vertical.clone();
                row[left] = vertical[left] == '│' ? '├' : '┌';
                row[right] = vertical[right] == '│' ? '┤' : '┐';
                for (int x = left + 1; x < right; x++)
                    row[x] = vertical[x] == '│' ? '╪' : '─';
                result.append(new String(row).stripTrailing()).append('\n');
                vertical[from] = '│';
                vertical[to] = '│';
            }
        }
        for (final int entry : ports.values())
            if (vertical[entry] == '│') vertical[entry] = '▼';
        result.append(new String(vertical).stripTrailing()).append('\n');
        return result.append(labels).toString();
    }
}
