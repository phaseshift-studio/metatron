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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.PipeDrawingUtility;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.TYPE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace.PROP;
import static studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty.viewLength;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** Draw only the declarations supplied by the caller. A reference to a named type ends at its box. */
final class SchemaDrawing {
    private SchemaDrawing() {}

    private record Row(String text, fURI target) {}
    private record Box(fURI id, String title, List<Row> rows) {}

    private final List<Box> boxes = new ArrayList<>();
    private final Map<fURI, Box> endpoints = new LinkedHashMap<>();
    private final Map<fURI, Type> properties = new LinkedHashMap<>();
    private final Map<fURI, Set<fURI>> parents = new LinkedHashMap<>();
    private static final Row DIVIDER = new Row("", null);
    private fURI root;

    static String draw(final Obj value) {
        final SchemaDrawing drawing = new SchemaDrawing();
        if (value.isRec()) {
            drawing.root = value.vid();
            final Obj types = value.asRec().jvm().get(uri(TYPE));
            if (types == null) return "";
            return drawing.layout(types.lstValue().stream().filter(Obj::isType).map(Obj::asType).toList());
        }
        return drawing.layout(List.of(value.asType()));
    }

    static String draw(final Stream<Obj> types) {
        return new SchemaDrawing().layout(types.map(type -> {
            if (!type.isType()) throw MTronException.of("expected a stream of type declarations");
            return type.asType();
        }).toList());
    }

    private String label(final fURI id) {
        final fURI name = this.root != null && id.hasPrefix(this.root) && !id.equals(this.root)
                ? id.removePrefix(this.root) : id;
        final String text = PipeDrawingUtility.label(uri(name));
        return text.startsWith("/m/") && !text.substring(3).contains("/") ? text.substring(3) : text;
    }

    private static boolean record(final Type type) {
        return type.isIsaPredicate() && type.isPredicateObj().isRec();
    }

    private String typeName(final fURI id) {
        return this.label(id) + "::T";
    }

    private String title(final String name, final Type type) {
        final Set<fURI> refinements = this.parents.getOrDefault(type.vidOrTid(), Set.of());
        if (!refinements.isEmpty())
            return name + " < " + refinements.stream().map(this::typeName).collect(Collectors.joining(", "));
        if (!type.isUnion() && !type.isPathed() && !type.vidOrTid().equals(type.tid()))
            return name + " < " + this.typeName(type.tid());
        return name;
    }

    private void fields(final List<Row> rows, final Type type, final String indent) {
        if (!record(type)) return;
        final Map<Obj, Obj> fields = type.isPredicateObj().asRec().jvm();
        final int width = fields.keySet().stream().map(PipeDrawingUtility::label).mapToInt(name -> viewLength(name)).max().orElse(0);
        fields.forEach((key, field) -> {
            final String name = PipeDrawingUtility.label(key);
            final String value = field.isType() ? this.typeName(field.vidOrTid()) : PipeDrawingUtility.label(field);
            rows.add(new Row(indent + name + " ".repeat(width - viewLength(name)) + " => " + value,
                    field.isType() ? field.vidOrTid() : null));
        });
    }

    private void properties(final List<Row> rows, final fURI id, final String indent) {
        final Type prop = this.properties.get(id);
        if (prop == null) return;
        rows.add(new Row(indent + this.title("/" + PROP + "::T", prop), null));
        this.fields(rows, prop, indent + "  ");
    }

    private static List<fURI> members(final Type type) {
        return type.isUnionPredicate() ? type.getUnionPredicate().stream().map(Obj::vidOrTid).toList()
                : type.tid().branches().toList();
    }

    /** A declaration at x/prop describes x when both are present. Keep a lone property record independent. */
    private String layout(final List<Type> types) {
        final Set<fURI> names = new HashSet<>();
        for (final Type type : types)
            if (type.vid() != null) names.add(type.vid());
        for (final Type type : types)
            if (type.vid() != null && PROP.equals(type.vid().name()) && names.contains(type.vid().retract(1)) && record(type))
                this.properties.put(type.vid().retract(1), type);

        // A union can move onto its members only when each has a place to display the refinement.
        // Keep incomplete and nested unions visible when drawing a projection of an instruction set.
        final Set<fURI> unions = new HashSet<>();
        for (final Type type : types)
            if (type.isUnion()) unions.add(type.vidOrTid());
        final Set<fURI> folded = new HashSet<>();
        for (final Type type : types) {
            if (!type.isUnion() || type.vid() == null || type.vid().equals(type.tid())) continue;
            final List<fURI> members = members(type);
            if (members.isEmpty() || !names.containsAll(members) || members.stream().anyMatch(unions::contains)) continue;
            folded.add(type.vid());
            for (final fURI member : members)
                this.parents.computeIfAbsent(member, key -> new LinkedHashSet<>()).add(type.vid());
        }

        final List<Type> relations = new ArrayList<>();
        for (final Type type : types) {
            final fURI id = type.vidOrTid();
            if (folded.contains(id)) continue;
            if (type.vid() != null && this.properties.get(type.vid().retract(1)) == type) continue;
            if (type.isPathed() && type.tid().poly().size() == 2) {
                relations.add(type);
                continue;
            }
            final List<Row> rows = new ArrayList<>();
            this.fields(rows, type, "");
            this.properties(rows, id, "");
            final String title = this.title(this.typeName(id), type);
            if (type.isUnion())
                rows.add(new Row(members(type).stream().map(this::typeName).collect(Collectors.joining(" | ")), null));
            final Box box = new Box(id, title, rows);
            this.boxes.add(box);
            this.endpoints.putIfAbsent(id, box);
        }
        final Set<fURI> sources = new HashSet<>();
        for (final Type relation : relations) {
            // Keep the endpoints as written. Resolving their types could read another space.
            final List<String> path = relation.tid().poly();
            final fURI from = f(path.getFirst());
            final fURI to = f(path.getLast());
            final Box source = this.endpoint(from);
            this.endpoint(to);
            if (sources.add(from) && !source.rows().isEmpty()) source.rows().add(DIVIDER);
            final String name = relation.vid() == null || relation.vid().equals(relation.tid()) ? "rel::T" : this.typeName(relation.vid());
            source.rows().add(new Row(this.title(name, relation), to));
            this.properties(source.rows(), relation.vid(), "  ");
        }
        return this.render();
    }

    private Box endpoint(final fURI id) {
        return this.endpoints.computeIfAbsent(id, name -> {
            final Box box = new Box(name, this.typeName(name), new ArrayList<>());
            this.boxes.add(box);
            return box;
        });
    }

    /** Give each connector a column until it reaches its destination. Disjoint connectors reuse a column. */
    private String render() {
        if (this.boxes.isEmpty()) return "";
        final Map<fURI, Integer> headers = new LinkedHashMap<>();
        int width = 0;
        int height = 0;
        for (final Box box : this.boxes) {
            headers.putIfAbsent(box.id(), height + 1);
            width = Math.max(width, viewLength(box.title()));
            for (final Row row : box.rows()) width = Math.max(width, viewLength(row.text()));
            height += box.rows().isEmpty() ? 3 : 4 + box.rows().size();
        }
        final List<String> lines = new ArrayList<>();
        final Map<Integer, Integer> edges = new LinkedHashMap<>();
        final String rule = "─".repeat(width + 2);
        for (final Box box : this.boxes) {
            lines.add("┌" + rule + "┐");
            lines.add(line(box.title(), width, false));
            if (!box.rows().isEmpty()) lines.add("├" + rule + "┤");
            for (final Row row : box.rows()) {
                if (row == DIVIDER) {
                    lines.add("├" + rule + "┤");
                    continue;
                }
                final Integer target = headers.get(row.target());
                if (target != null) edges.put(lines.size(), target);
                lines.add(line(row.text(), width, target != null));
            }
            lines.add("└" + rule + "┘");
        }
        final StringBuilder[] pipes = new StringBuilder[height];
        for (int i = 0; i < height; i++) pipes[i] = new StringBuilder();
        edges.forEach((start, end) -> {
            final int top = Math.min(start, end);
            final int bottom = Math.max(start, end);
            int column = 3;
            for (int i = top; i <= bottom; i++) column = Math.max(column, pipes[i].length() + 1);
            for (int i = top; i <= bottom; i++) {
                final StringBuilder row = pipes[i];
                if (i == top || i == bottom) {
                    for (int j = 0; j < row.length(); j++)
                        row.setCharAt(j, switch (row.charAt(j)) {
                            case '│' -> '╪';
                            case '╮' -> '┬';
                            case '╯' -> '┴';
                            case ' ' -> '─';
                            default -> row.charAt(j);
                        });
                    row.append("─".repeat(column - row.length())).append(i == top ? '╮' : '╯');
                    if (i == end) row.setCharAt(0, '◄');
                } else row.append(" ".repeat(column - row.length())).append('│');
            }
        });
        final StringBuilder result = new StringBuilder("\n");
        for (int i = 0; i < height; i++) result.append(lines.get(i)).append(pipes[i]).append('\n');
        return result.toString();
    }

    private static String line(final String text, final int width, final boolean outgoing) {
        return "│ " + text + " ".repeat(width + 1 - viewLength(text)) + (outgoing ? "├" : "│");
    }
}
