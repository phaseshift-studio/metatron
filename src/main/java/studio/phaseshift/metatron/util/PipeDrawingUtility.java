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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Lst;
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
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** Draw directed adjacency records, factored uris and topology flows without following their addresses. */
public final class PipeDrawingUtility {
    private PipeDrawingUtility() {}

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
        return framed(drawing);
    }

    private static String framed(final String drawing) {
        return drawing.contains("\n") ? "\n" + drawing + "\n" : drawing;
    }

    /** Draw [west,south,east,north] lists in a common extent. Each edge contributes two directions
     * per step, so coincident edges and intersections give the same result in either input order. */
    public static String drawBoxes(final Stream<Obj> input) {
        final List<double[]> boxes = input.map(box -> {
            final List<Obj> coordinates = box.lstValue();
            if (coordinates.size() != 4 || coordinates.stream().anyMatch(c -> !c.isReal() || !Double.isFinite(c.realValue())))
                throw MTronException.of("expected four finite real coordinates [west,south,east,north]");
            final double[] bounds = coordinates.stream().mapToDouble(c -> c.realValue() + 0.0).toArray();
            if (bounds[0] > bounds[2] || bounds[1] > bounds[3])
                throw MTronException.of("expected west <= east and south <= north");
            return bounds;
        }).toList();
        if (boxes.isEmpty()) return "";
        final Map<Double, Integer> x = axis(boxes, 0, 34, 2);
        final Map<Double, Integer> y = axis(boxes, 1, 12, 1);
        final int[][] grid = new int[y.size() == 1 ? 1 : 13][x.size() == 1 ? 1 : 35];
        for (final double[] box : boxes) {
            final int left = x.get(box[0]), right = x.get(box[2]);
            final int top = grid.length - 1 - y.get(box[3]), bottom = grid.length - 1 - y.get(box[1]);
            if (left == right && top == bottom) grid[top][left] |= 16;
            for (int col = left; col < right; col++) {
                grid[top][col] |= 2;
                grid[top][col + 1] |= 8;
                grid[bottom][col] |= 2;
                grid[bottom][col + 1] |= 8;
            }
            for (int row = top; row < bottom; row++) {
                grid[row][left] |= 4;
                grid[row + 1][left] |= 1;
                grid[row][right] |= 4;
                grid[row + 1][right] |= 1;
            }
        }
        // North, east, south, west occupy bits 0 through 3. A line takes precedence over an isolated point.
        final StringBuilder drawing = new StringBuilder();
        for (final int[] row : grid) {
            final StringBuilder line = new StringBuilder();
            for (final int cell : row) line.append(cell == 16 ? '·' : " ╵╶└╷│┌├╴┘─┴┐┤┬┼".charAt(cell & 15));
            if (!drawing.isEmpty()) drawing.append('\n');
            drawing.append(line.toString().stripTrailing());
        }
        return framed(drawing.toString());
    }

    /** Reserve a gap between distinct edges where space permits, then scale the remaining distance
     * proportionally. This keeps small nested boxes visible even when their extents differ by orders of magnitude. */
    private static Map<Double, Integer> axis(final List<double[]> boxes, final int offset, final int extent, final int gap) {
        final double[] edges = boxes.stream().flatMapToDouble(b -> DoubleStream.of(b[offset], b[offset + 2]))
                .distinct().sorted().toArray();
        final Map<Double, Integer> positions = new LinkedHashMap<>();
        final int last = edges.length - 1;
        final int spacing = last == 0 ? 0 : Math.min(gap, extent / last);
        // Halve before subtracting only when finite endpoints would overflow.
        final double scale = Double.isFinite(edges[last] - edges[0]) ? 1 : 0.5;
        final double span = edges[last] * scale - edges[0] * scale;
        for (int i = 0; i <= last; i++) {
            final double fraction = span == 0 ? 0 : (edges[i] * scale - edges[0] * scale) / span;
            positions.put(edges[i], i * spacing + (int) Math.round(fraction * (extent - last * spacing)));
        }
        return positions;
    }

    /** Read a path across the diagram by choosing one lane at each fork. */
    public static String draw(final fURI value) {
        final String text = value.valueString();
        if (!value.hasBranches()) return escape(text);
        final Block drawing = fURI.Helper.foldBranches(text, part -> new Block(List.of(escape(part)), 0),
                lanes -> stack(lanes, true), PipeDrawingUtility::sequence);
        return framed(drawing.rows().stream().map(String::stripTrailing).collect(Collectors.joining("\n")));
    }

    /** Keep a vertex on one line in both pipe diagrams and adjacency matrices. */
    public static String label(final Obj value) {
        return escape(value.isUri() ? value.uriValue().toString() : value.toString());
    }

    private static String escape(final String text) {
        return text.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t").replace("\u001b", "\\e");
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
        final int width = columns(path.toString());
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
            width += 2 + columns(name);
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

    /**
     * A LANE'S PLACE, BY THE NAME THE NETWORK CALLS IT (Marko, 2026-11-20): the key's origin resolved against the
     * network's prefixes, so a peer named ginger reads //ginger, and a peer the network names nothing keeps its
     * authority. The key is the address the machine that planned the fan wrote: one with no host is that machine,
     * {@code home}, and a loopback one is on that machine's {@code host} (null for this one), so a peer's localhost is
     * never read as this machine's.
     */
    private static String place(final fURI key, final String home, final String host, final Network names) {
        final fURI written = key.resolve().qLess();
        if (!written.hasHost())
            return home;
        final fURI place = null != host && written.isLoopbackHost() ? written.host(host) : written;
        return Network.Helper.placeName(names, place);
    }

    /**
     * Draw an {@code explain()>>ext/topology/flow} list of runs, fans and loops. The supplied network names
     * the outer lanes. Nested flows carry their own prefixes. The result includes a leading and trailing newline.
     */
    public static String drawFlow(final Lst flow, final Network names) {
        return block(flow, "//" + LOCAL, null, names).rows().stream()
                .map(String::stripTrailing)
                .collect(Collectors.joining("\n", "\n", "\n"));
    }

    private record Block(List<String> rows, int main) {
    }

    /**
     * A flow as one block: each run and fan drawn around its own main row, laid side by side. A run after a fan starts
     * where the fan's lanes merge, at {@code home}: //local for the explaining machine, a lane's own place inside it,
     * whose loopback addresses are on {@code host}. A run is never empty, so an empty segment is a fan of no lanes (a
     * branch keyed by nothing).
     */
    private static Block block(final Lst flow, final String home, final String host, final Network names) {
        final List<Block> blocks = new ArrayList<>();
        boolean merged = false;
        boolean looped = false;
        for (final Obj segment : flow.<Obj>elements().toList()) {
            if (segment.isRec() && segment.asRec().at(uri(LOOP)).isLst()) {
                blocks.add(loop(segment.asRec().at(uri(LOOP)).asLst(), home, host, names));
                merged = false;
                looped = true;
                continue;
            }
            final List<Obj> parts = segment.asLst().<Obj>elements().toList();
            if (parts.isEmpty() || parts.getFirst().isRec()) {
                blocks.add(fan(parts, home, host, names));
                merged = true;
                looped = false;
            } else {
                blocks.add(new Block(List.of((merged ? "─►" + home + "─" : looped ? "─" : "")
                                                     + parts.stream().map(Obj::strValue).collect(Collectors.joining("─"))), 0));
                merged = false;
                looped = false;
            }
        }
        return sequence(blocks);
    }

    private static int columns(final String text) {
        return text.codePoints().map(c -> Math.max(0, WCWidth.wcwidth(c))).sum();
    }

    private static Block sequence(final List<Block> blocks) {
        final int above = blocks.stream().mapToInt(Block::main).max().orElse(0);
        final int under = blocks.stream().mapToInt(block -> block.rows().size() - 1 - block.main()).max().orElse(0);
        final List<StringBuilder> rows = IntStream.rangeClosed(0, above + under)
                .mapToObj(r -> new StringBuilder()).toList();
        for (final Block block : blocks) {
            final int width = block.rows().stream().mapToInt(PipeDrawingUtility::columns).max().orElse(0);
            for (int r = 0; r < rows.size(); r++) {
                final int row = r - (above - block.main());
                final String text = 0 <= row && row < block.rows().size() ? block.rows().get(row) : "";
                rows.get(r).append(text).repeat(" ", width - columns(text));
            }
        }
        return new Block(rows.stream().map(StringBuilder::toString).toList(), above);
    }

    /**
     * A FAN: its lanes stacked, each joining the fork and the join on its own main row. A plain lane is its stages, the
     * columns padded to the widest coefficient among the plain lanes; a lane that re-planned at its peer is the peer's
     * own drawing, its merge at the lane's place, and a lane its machine could not explain carries the message under
     * its stages. Every lane runs out to the join, and the fan carries a │ between its outer lanes. An odd fan puts its
     * middle lane on the main line; an even one puts a joint row between its halves, and the main line enters the fork
     * through two dashes, {11}──┤.
     */
    private static Block fan(final List<Obj> lanes, final String home, final String host, final Network names) {
        if (lanes.isEmpty())
            return new Block(List.of("──"), 0);
        // Keep the address for interpreting loopback hosts. A prefix belongs to the parent that supplied the row.
        final List<Obj> addresses = lanes.stream().map(lane -> (Obj) lane.asRec().at(uri(PLACE))).toList();
        final List<String> places = lanes.stream().map(lane -> {
            final Obj prefix = lane.asRec().at(uri(PREFIX));
            if (prefix.isUri()) return prefix.uriValue().toString();
            final Obj address = lane.asRec().at(uri(PLACE));
            return address.isUri() ? place(address.uriValue(), home, host, names) : address.strValue();
        }).toList();
        final List<Obj> theirs = lanes.stream().map(lane -> (Obj) lane.asRec().at(uri(TOPOLOGY))).toList();
        final List<List<String>> stages = lanes.stream()
                .map(lane -> lane.asRec().at(uri(STAGE)).asLst().<Obj>elements().map(Obj::strValue).toList()).toList();
        final int placeWidth = places.stream().mapToInt(String::length).max().orElse(0);
        final int[] widths = new int[stages.stream().mapToInt(List::size).max().orElse(0)];
        for (int l = 0; l < lanes.size(); l++)
            for (int j = 0; !theirs.get(l).isRec() && j < stages.get(l).size(); j++)
                widths[j] = Math.max(widths[j], stages.get(l).get(j).length());
        final List<Block> blocks = new ArrayList<>();
        for (int l = 0; l < lanes.size(); l++) {
            final String entry = "─►" + places.get(l) + "─".repeat(placeWidth - places.get(l).length()) + "─";
            final String indent = " ".repeat(entry.length());
            if (theirs.get(l).isRec()) {
                // the lane's machine planned its subtree, so a loopback address in it is on that machine's host
                final fURI at = addresses.get(l).isUri() ? addresses.get(l).uriValue().resolve().qLess() : null;
                final String inner = null == at || !at.hasHost() || at.isLoopbackHost() ? host : at.host();
                final Block child = block(theirs.get(l).asRec().at(uri(FLOW)).asLst(), places.get(l), inner, null);
                blocks.add(new Block(IntStream.range(0, child.rows().size())
                                             .mapToObj(r -> (r == child.main() ? entry : indent) + child.rows().get(r)).toList(),
                                     child.main()));
            } else {
                final StringBuilder body = new StringBuilder(entry);
                for (int j = 0; j < stages.get(l).size(); j++) {
                    final String stage = stages.get(l).get(j);
                    body.append(0 == j ? "" : "─").append(stage).repeat("─", widths[j] - stage.length());
                }
                // a lane its machine could not explain carries the message under its stages
                blocks.add(new Block(Stream.concat(Stream.of(body.toString()), theirs.get(l).isStr()
                        ? theirs.get(l).strValue().lines().map(line -> indent + line) : Stream.empty()).toList(), 0));
            }
        }
        return stack(blocks, false);
    }

    /** URI alternatives have rounded corners and rails on both sides. Flow lanes supply their own arrows. */
    private static Block stack(final List<Block> blocks, final boolean uri) {
        final int width = blocks.stream().flatMap(block -> block.rows().stream())
                .mapToInt(PipeDrawingUtility::columns).max().orElse(0) + (uri ? 6 : 1);
        // an even fan's joint row sits between its halves, where the main line meets the fork
        final int half = blocks.size() / 2;
        final int joint = 0 == blocks.size() % 2
                ? blocks.subList(0, half).stream().mapToInt(block -> block.rows().size()).sum()
                : -1;
        final List<String> rows = new ArrayList<>();
        final List<Integer> mains = new ArrayList<>();
        for (int l = 0; l < blocks.size(); l++) {
            if (-1 != joint && half == l)
                rows.add(" ".repeat(width));
            final Block lane = blocks.get(l);
            for (int r = 0; r < lane.rows().size(); r++) {
                final String row = lane.rows().get(r);
                final boolean onRail = r == lane.main();
                // A nested fork can already supply the rails at either end of the lane.
                final String label;
                if (!uri || row.isEmpty()) label = row;
                else if (!onRail) label = "   " + row;
                else {
                    final boolean nested = lane.rows().size() > 1;
                    final String left = nested && row.startsWith(" ──") ? "────" : "── ";
                    final String right = nested && row.endsWith("── ") ? "────" : " ──";
                    label = left + (nested ? row.strip() : row) + right;
                }
                rows.add(label + (onRail ? "─" : " ").repeat(width - columns(label)));
            }
            mains.add(rows.size() - lane.rows().size() + lane.main());
        }
        final int main = -1 == joint ? mains.get(half) : joint;
        final int first = mains.getFirst();
        final int last = mains.getLast();
        final List<String> drawn = new ArrayList<>(rows.size());
        for (int r = 0; r < rows.size(); r++) {
            final boolean lane = mains.contains(r);
            final char left = side(r, first, last, main, lane, uri ? "╭├┼╰┤" : "┌├┼└┤");
            final char right = side(r, first, last, main, lane, uri ? "╮┤┼╯├" : "┐┤┼┘├");
            if (uri)
                drawn.add((main == r ? " ──" : "   ") + left + rows.get(r) + right + (main == r ? "── " : "   "));
            else drawn.add((main == r ? "──" : "  ") + left + rows.get(r) + right);
        }
        return new Block(drawn, main);
    }

    /**
     * A LOOP (Marko, 2026-11-22): its body drawn as any flow, between two gutters. The main line enters the body
     * through a ┬ and leaves it through another, where it also goes on to whatever follows the repeat. From the right ┬
     * the back edge runs down (│), back under the body along the bottom rail, and up the left gutter into the entry,
     * the ▲ just under it marking which way it runs: the frontier a pass leaves is the next pass's.
     */
    private static Block loop(final Lst inner, final String home, final String host, final Network names) {
        final Block drawn = block(inner, home, host, names);
        // a body that starts with a run joins the entry through a dash, as a fan's own ── does
        final boolean run = !drawn.rows().get(drawn.main()).startsWith("─");
        final List<String> lines = new ArrayList<>(IntStream.range(0, drawn.rows().size())
                                                           .mapToObj(r -> (run ? r == drawn.main() ? "─" : " " : "") + drawn.rows().get(r)).toList());
        // a one-row body (a fan of one lane, a run) gets a row under its main line, where the ▲ stands
        if (lines.size() - 1 == drawn.main())
            lines.add("");
        final Block body = new Block(lines, drawn.main());
        final int width = body.rows().stream().mapToInt(PipeDrawingUtility::columns).max().orElse(0);
        final List<String> rows = new ArrayList<>();
        for (int r = 0; r < body.rows().size(); r++) {
            final String row = body.rows().get(r);
            final String padded = row + (r == body.main() ? "─" : " ").repeat(width - columns(row));
            final String left = r < body.main() ? "  " : r == body.main() ? "─┬" : r == body.main() + 1 ? " ▲" : " │";
            final String right = r < body.main() ? "  " : r == body.main() ? "─┬" : " │";
            rows.add(left + padded + right);
        }
        rows.add(" └" + "─".repeat(width + 1) + "┘");
        return new Block(rows, body.main());
    }

    /**
     * One side of a fan at a row, from its five glyphs (top, lane, main lane, bottom, joint): a lane's own row joins
     * it, the joint row of an even fan meets the main line, the rows between the outer lanes carry a │, and a fan of
     * one lane is a straight line.
     */
    private static char side(final int row, final int first, final int last, final int main, final boolean lane,
                             final String glyphs) {
        if (first == last)
            return lane ? '─' : ' ';
        if (lane)
            return row == first ? glyphs.charAt(0)
                    : row == last ? glyphs.charAt(3)
                    : row == main ? glyphs.charAt(2)
                    : glyphs.charAt(1);
        if (row == main)
            return glyphs.charAt(4);
        return first < row && row < last ? '│' : ' ';
    }
}
