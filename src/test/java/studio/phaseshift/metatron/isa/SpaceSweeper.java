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

package studio.phaseshift.metatron.isa;

import studio.phaseshift.metatron.AbstractMetatronTest.Outcome;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

/**
 * THE SPACE SWEEPER (Marko, 2026-12-02): a parameter sweep of writes and reads over a space, laid out as a table, so
 * what a space does with each shape of value is seen at a glance by pointing the sweeper at an address the space
 * covers. A row is a shape of value (a rec, a rel, bags of rels, a bag of a rel and a rec, a rel holding a rec, a
 * keyless bag, a lst, a mono), and a column an act on a fresh address x below the base: the value written, and read
 * back whole, by a key and as the listing of x and below; a key rewritten and a new key y written below x, each read
 * back whole and listed; the value replaced, then read by the key; the value deleted, then listed; a new key y written
 * below x and x deleted, then x read. Each act is compiled and run as a user's program is. A cell is the first act
 * that failed or hung, else the last act's answer, so a fail or a hang is a cell and never ends the sweep. Every x and
 * everything below it are deleted by {@link #clean} once the cells are read, so an answer that is a live view of what
 * is stored (a graph's vertex rec) is read before what it views is gone.
 * <p>
 * The base must not lie inside a poly stored at or above it: a write below a poly is the poly's own addressing, never
 * the space's, so a store that outlives a test is swept in a namespace no other test writes.
 */
public final class SpaceSweeper {

    /**
     * a shape of value: its name, its mtron spelling, and the key a read and a write below it address
     */
    public record Shape(String name, String value, String key) {
    }

    public static final List<Shape> SHAPES = List.of(
            new Shape("rec", "[a=>1,b=>2]", "a"),
            new Shape("rel", "(a=>1)", "a"),
            new Shape("bag of rels", "{a=>1,b=>2}", "a"),
            new Shape("bag, a key twice", "{a=>1,a=>2,b=>3}", "a"),
            new Shape("bag, int tails", "{0=>a,1=>b}", "0"),
            new Shape("bag of a rel and a rec", "{a=>1,[b=>2]}", "b"),
            new Shape("rel holding a rec", "(a=>[z=>1])", "a/z"),
            new Shape("keyless bag", "{1,3,3}", "0"),
            new Shape("lst", "[1,2,3]", "0"),
            new Shape("mono", "5", "a"));

    /**
     * a column: its header, and the acts on a fresh address, in order
     */
    private record Column(String header, List<BiFunction<fURI, Shape, String>> acts) {
    }

    private static final BiFunction<fURI, Shape, String> WRITE = (x, shape) -> "<" + x + "> -> " + shape.value();

    private static final List<Column> COLUMNS = List.of(
            new Column("x -> v", List.of(WRITE)),
            new Column("*x", List.of(WRITE, (x, shape) -> "*<" + x + ">")),
            new Column("*x/k", List.of(WRITE, (x, shape) -> "*<" + x.extend(shape.key()) + ">")),
            new Column("*x/#/", List.of(WRITE, (x, shape) -> "*<" + x.extend("#").asBranch() + ">")),
            new Column("x/k -> 9, *x", List.of(WRITE, (x, shape) -> "<" + x.extend(shape.key()) + "> -> 9", (x, shape) -> "*<" + x + ">")),
            new Column("x/k -> 9, *x/#/", List.of(WRITE, (x, shape) -> "<" + x.extend(shape.key()) + "> -> 9", (x, shape) -> "*<" + x.extend("#").asBranch() + ">")),
            new Column("x/y -> 7, *x", List.of(WRITE, (x, shape) -> "<" + x.extend("y") + "> -> 7", (x, shape) -> "*<" + x + ">")),
            new Column("x/y -> 7, *x/#/", List.of(WRITE, (x, shape) -> "<" + x.extend("y") + "> -> 7", (x, shape) -> "*<" + x.extend("#").asBranch() + ">")),
            new Column("x -> [z=>0], *x/k", List.of(WRITE, (x, shape) -> "<" + x + "> -> [z=>0]", (x, shape) -> "*<" + x.extend(shape.key()) + ">")),
            new Column("x -> noobj, *x/#/", List.of(WRITE, (x, shape) -> "<" + x + "> -> noobj", (x, shape) -> "*<" + x.extend("#").asBranch() + ">")),
            new Column("x/y -> 7, x -> noobj, *x", List.of(WRITE, (x, shape) -> "<" + x.extend("y") + "> -> 7", (x, shape) -> "<" + x + "> -> noobj", (x, shape) -> "*<" + x + ">")));

    /**
     * THE TABLE IS THE SPEC (Marko, 2026-12-02), memspace's answers, {@code $x} a cell's fresh address. What lies below
     * an address is a part of the value kept there, or beside it. A KEYED value (a rec, a lst by index, a rel, a bag of
     * keyed members) has its keys as the addresses below it, so a write below it replaces the parts its key names, every
     * arrow of a key held twice, and a new key adds a part. A KEYLESS value (a mono, {1,3,3}), and a lst under a name no
     * index spells, is the address's own, and a write below it lies beside it: the value reads on, the listing shows
     * both, and a delete of the address leaves what lies beside it. A write at the address replaces it, and a delete
     * leaves nothing of a keyed value.
     */
    public static final Map<String, List<String>> SPEC = Map.of(
            "rec", List.of("[a=>1,b=>2]", "[a=>1,b=>2]", "1", "{<$x/a>=>1,<$x/b>=>2}",
                    "[a=>9,b=>2]", "{<$x/a>=>9,<$x/b>=>2}", "[a=>1,b=>2,y=>7]", "{<$x/a>=>1,<$x/b>=>2,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "rel", List.of("(a=>1)", "(a=>1)", "1", "<$x/a>=>1",
                    "(a=>9)", "<$x/a>=>9", "{a=>1,y=>7}", "{<$x/a>=>1,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "bag of rels", List.of("{a=>1,b=>2}", "{a=>1,b=>2}", "1", "{<$x/a>=>1,<$x/b>=>2}",
                    "{a=>9,b=>2}", "{<$x/a>=>9,<$x/b>=>2}", "{a=>1,b=>2,y=>7}", "{<$x/a>=>1,<$x/b>=>2,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "bag, a key twice", List.of("{a=>1,a=>2,b=>3}", "{a=>1,a=>2,b=>3}", "{1,2}", "{<$x/a>=>1,<$x/a>=>2,<$x/b>=>3}",
                    "{a=>9,b=>3}", "{<$x/a>=>9,<$x/b>=>3}", "{a=>1,a=>2,b=>3,y=>7}", "{<$x/a>=>1,<$x/a>=>2,<$x/b>=>3,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "bag, int tails", List.of("{0=>a,1=>b}", "{0=>a,1=>b}", "a", "{<$x/0>=>a,<$x/1>=>b}",
                    "{0=>9,1=>b}", "{<$x/0>=>9,<$x/1>=>b}", "{0=>a,1=>b,y=>7}", "{<$x/0>=>a,<$x/1>=>b,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "bag of a rel and a rec", List.of("{a=>1,[b=>2]}", "{a=>1,[b=>2]}", "2", "{<$x/a>=>1,<$x/b>=>2}",
                    "{a=>1,[b=>9]}", "{<$x/a>=>1,<$x/b>=>9}", "{a=>1,[b=>2],y=>7}", "{<$x/a>=>1,<$x/b>=>2,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "rel holding a rec", List.of("(a=>[z=>1])", "(a=>[z=>1])", "1", "<$x/a/z>=>1",
                    "(a=>[z=>9])", "<$x/a/z>=>9", "{a=>[z=>1],y=>7}", "{<$x/a/z>=>1,<$x/y>=>7}", "noobj", "noobj", "noobj"),
            "keyless bag", List.of("{1,3,3}", "{1,3,3}", "noobj", "{<$x>=>1,<$x>=>{2}3}",
                    "{1,3,3}", "{<$x>=>1,<$x>=>{2}3,<$x/0>=>9}", "{1,3,3}", "{<$x>=>1,<$x>=>{2}3,<$x/y>=>7}", "noobj", "noobj", "[y=>7]"),
            "lst", List.of("[1,2,3]", "[1,2,3]", "1", "{<$x/0>=>1,<$x/1>=>2,<$x/2>=>3}",
                    "[9,2,3]", "{<$x/0>=>9,<$x/1>=>2,<$x/2>=>3}", "[1,2,3]", "{<$x/0>=>1,<$x/1>=>2,<$x/2>=>3,<$x/y>=>7}", "noobj", "noobj", "[y=>7]"),
            "mono", List.of("5", "5", "noobj", "<$x>=>5",
                    "5", "{<$x>=>5,<$x/a>=>9}", "5", "{<$x>=>5,<$x/y>=>7}", "noobj", "noobj", "[y=>7]"));

    private SpaceSweeper() {
    }

    /**
     * a cell of the sweep: its shape, its column's header, the fresh address its acts were made at, and its outcome
     */
    public record Cell(Shape shape, String column, fURI x, Outcome outcome) {
        @Override
        public String toString() {
            return this.shape.name() + " / " + this.column + ": " + this.outcome;
        }
    }

    /**
     * the columns' headers, in the order every row's cells are made
     */
    public static List<String> columns() {
        return COLUMNS.stream().map(Column::header).toList();
    }

    /**
     * the sweep of each shape below {@code base}, an address the space under test covers, a row's cells in column order,
     * sleeping {@code sleepBetweenReads} milliseconds after each act: a broker publishes a write asynchronously, so a
     * read made at once can miss it
     */
    public static List<Cell> sweep(final fURI base, final List<Shape> shapes, final int sleepBetweenReads) {
        final List<Cell> cells = new ArrayList<>();
        for (final Shape shape : shapes)
            for (final Column column : COLUMNS) {
                // a fresh address is a number, which a graph takes as a vertex id, past the ids the test graph holds
                final fURI x = base.extend(String.valueOf(1000 + cells.size()));
                final List<Outcome> acts = column.acts().stream()
                        .map(act -> {
                            final Outcome outcome = Outcome.of(() -> Machine.evaluate(act.apply(x, shape)));
                            if (sleepBetweenReads > 0)
                                CommonUtil.sleepThread(sleepBetweenReads);
                            return outcome;
                        })
                        .toList();
                cells.add(new Cell(shape, column.header(), x, acts.stream()
                        .filter(outcome -> null != outcome.failure())
                        .findFirst()
                        .orElse(acts.getLast())));
            }
        return cells;
    }

    /**
     * the cells whose outcome is not the spec's
     */
    public static List<Cell> offSpec(final List<Cell> cells) {
        final List<String> columns = columns();
        return cells.stream()
                .filter(cell -> !Outcome.of(() -> Machine.evaluate(SPEC.get(cell.shape().name()).get(columns.indexOf(cell.column()))
                        .replace("$x", cell.x().toString()))).same(cell.outcome()))
                .toList();
    }

    /**
     * every cell's x and everything below it deleted, the deletes' outcomes answered, so a hang among them is seen
     */
    public static List<Outcome> clean(final List<Cell> cells) {
        return cells.stream()
                .flatMap(cell -> Stream.of("<" + cell.x().extend("#") + "> -> noobj", "<" + cell.x() + "> -> noobj"))
                .map(code -> Outcome.of(() -> Machine.evaluate(code)))
                .toList();
    }

    /**
     * the cells as a markdown table, a row per shape
     */
    public static String table(final List<Cell> cells) {
        final StringBuilder table = new StringBuilder("| shape | v |");
        COLUMNS.forEach(column -> table.append(' ').append(column.header()).append(" |"));
        table.append("\n|---|---|").append("---|".repeat(COLUMNS.size()));
        cells.stream().map(Cell::shape).distinct().forEach(shape -> {
            table.append("\n| ").append(shape.name()).append(" | `").append(shape.value()).append("` |");
            // a cell on one line, a table's separator escaped
            cells.stream().filter(cell -> cell.shape() == shape).forEach(cell -> table.append(" `")
                    .append(String.valueOf(cell.outcome()).replaceAll("\\s+", " ").replace("|", "\\|")).append("` |"));
        });
        return table.append('\n').toString();
    }
}
