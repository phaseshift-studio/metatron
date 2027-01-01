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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;

class strctInstSetTest extends AbstractInstSetTest {

    strctInstSetTest() {
        super(strctInstSet::new);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "int::T % ┌────────┐|│ int::T │|└────────┘",
            "uri::T % ┌────────┐|│ uri::T │|└────────┘",
            "rec::T[?[name=>str::T,age=>int::T]] % ┌────────────────┐|│ rec::T         │|├────────────────┤|│ name => str::T │|│ age  => int::T │|└────────────────┘",
            "rel[int,str]::T % ┌────────┐|│ int::T │|├────────┤|│ rel::T ├───╮|└────────┘   │|┌────────┐   │|│ str::T │◄──╯|└────────┘",
            "{int::T,str::T}.as?<=/m/type{*}(/m/strct/pipe_str::T) % ┌────────┐|│ int::T │|└────────┘|┌────────┐|│ str::T │|└────────┘",
            "/m/instset::[type=>[int::T,str::T]] % ┌────────┐|│ int::T │|└────────┘|┌────────┐|│ str::T │|└────────┘"
    })
    void drawsSchema(final String input, final String expected) {
        final Obj result = Machine.evaluate(input.contains(".as?") ? input : input + ".as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, result.tid(), result::toString);
        assertEquals("\n" + expected.replace('|', '\n') + "\n", result.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "rec::T[?[active=>true]] % active => true % │",
            "*/m/strct % tree_rec % ◄",
            "*/m/strct % tree_rec % ├",
            "/m/instset::[type=>[rec::T[?[a=>int::T]],rec::T[?[b=>str::T]]]] % a => int::T % │",
            "/m/instset::[type=>[rec::T[?[a=>int::T]],rec::T[?[b=>str::T]]]] % b => str::T % │"
    })
    void drawsEachDeclaration(final String input, final String name, final String joint) {
        final Obj drawing = Machine.evaluate(input + ".as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, drawing.tid(), drawing::toString);
        final String text = drawing.strValue();
        assertEquals(1, text.lines().filter(line -> line.contains(name) && line.contains(joint)).count(), text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"12", "[a=>1]", "{int::T,1}"})
    void refusesNonDeclarations(final String input) {
        checkCodeRefusal(LOG, input + ".as?<=#{*}(/m/strct/pipe_str::T)", "expected a");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<{east,west}>::T@region % east::T | west::T",
            "</tp3/modern/{knows,created}>::T@/tp3/modern/E % /tp3/modern/knows::T | /tp3/modern/created::T"
    })
    void preservesUnionMembersWhenDrawingTheUnionAlone(final String input, final String expected) {
        final String drawing = ObjStrctSerializer.of(strctInstSet.PIPE_STR_TID).write(ObjmtronSerializer.parse(input));
        assertEquals(1, drawing.lines().filter(line -> line.contains(expected)).count(), drawing);
    }

    @Test
    void drawsModernSchema() {
        ObjmtronSerializer.eval("fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs");
        InstSet.importInstSet(f("fs:boot/space/grph/modern.instset.mtron"));
        final Obj result = Machine.evaluate("*/tp3/modern.as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, result.tid(), result::toString);
        assertEquals("""

                ┌────────────────────────┐
                │ V::T < uri::T          │
                └────────────────────────┘
                ┌────────────────────────┐
                │ person::T < V::T       │◄──╮
                ├────────────────────────┤   │
                │ /prop::T < V/prop::T   │   │
                │   name => str::T       │   │
                │   age  => int::T       │   │
                ├────────────────────────┤   │
                │ knows::T < E::T        ├───╯
                │   /prop::T < E/prop::T │
                │     weight => real::T  │
                │ created::T < E::T      ├───╮
                │   /prop::T < E/prop::T │   │
                │     weight => real::T  │   │
                └────────────────────────┘   │
                ┌────────────────────────┐   │
                │ software::T < V::T     │◄──╯
                ├────────────────────────┤
                │ /prop::T < V/prop::T   │
                │   name => str::T       │
                │   lang => str::T       │
                └────────────────────────┘
                """, result.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "29.as(str::T) % 29",
            "'marko'.plus(29.as(str::T)) % marko29",
            "'path='.plus(a/b.as(str::T)) % path=a/b"
    })
    void plainStringCast(final String code, final String expected) {
        Machine.evaluate("import(/m/strct,strct)");
        assertEquals(expected, Machine.evaluate(code).strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[0,0].is(false) % <empty>",
            "[0,0] % ●",
            "{[0,0],[1,0],[100,0]} % ●                             ○",
            "{[100,0],[1,0],[0,0]} % ●                             ○",
            "{[0,0],[0,0],[1,0]} % ●                             ○",
            "{{2}[0,0],[1,0]} % ●                             ○",
            "{[-1.5,2],[0.5,2.0],{2}[-1.5,2.0]} % ●                           ∘",
            "{[9007199254740992,0],[9007199254740993,0]} % ●                             ●"
    })
    void drawsWeightedPoints(final String input, final String expected) {
        final Obj drawing = Machine.evaluate(input + ".as?<=lst{*}(/m/strct/pnt_str::T)");
        assertEquals(strctInstSet.PNT_STR_TID, drawing.tid(), drawing::toString);
        assertEquals(expected.equals("<empty>") ? "" : "\n" + expected + "\n", drawing.strValue());
    }

    // The sum exceeds the VM's signed-long stream cardinality. Exercise the renderer directly.
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{{5000000000000000000}[0,0],{5000000000000000000}[1,0],[100,0]} % ●                             ·",
            "{{5000000000000000000}[0,0],{5000000000000000000}[1,0],{5000000000000000000}[100,0]} % ●                             ○"
    })
    void sumsLargeWeightsInOneCell(final String input, final String expected) {
        final Obj points = ObjmtronSerializer.parse(input);
        assertEquals("\n" + expected + "\n", ObjStrctSerializer.of(strctInstSet.PNT_STR_TID).write(points));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[0,0].{2}{id(),==[+1,_],==[_,+1]} % 3 % 3",
            "[0,0].{4}{==[* 2,* 2],==[mult(2).plus(1),* 2],==[* 2,mult(2).plus(1)]} % 81 % 0"
    })
    void plotsPaths(final String input, final long heavy, final long light) {
        final Obj drawing = Machine.evaluate(input + ".as?<=lst{*}(/m/strct/pnt_str::T)");
        assertEquals(strctInstSet.PNT_STR_TID, drawing.tid(), drawing::toString);
        assertEquals(heavy, drawing.strValue().chars().filter(c -> c == '●').count(), drawing::toString);
        assertEquals(light, drawing.strValue().chars().filter(c -> c == '○').count(), drawing::toString);
        assertEquals(light == 0 ? "●" : "○", drawing.strValue().strip().lines().findFirst().orElseThrow());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"[1]", "[0,1,2]", "[1,a]", "{-1}[1,2]", "{1,3}[1,2]"})
    void refusesInvalidPoints(final String input) {
        final ObjStrctSerializer serializer = ObjStrctSerializer.of(strctInstSet.PNT_STR_TID);
        final Obj value = ObjmtronSerializer.parse(input);
        assertThrows(MTronException.class, () -> serializer.write(value));
    }

    @Test
    void emptyHistogramHasNoBars() {
        final Obj empty = Machine.evaluate("1.is(false).as?<=int{*}(/m/strct/histo_str::T)");
        assertEquals(strctInstSet.HISTO_STR_TID, empty.tid(), empty::toString);
        assertEquals("", empty.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"{-1}5", "{1,3}5"})
    void refusesInvalidFrequencies(final String input) {
        final ObjStrctSerializer serializer = ObjStrctSerializer.of(strctInstSet.HISTO_STR_TID);
        final Obj value = ObjmtronSerializer.parse(input);
        assertEquals("histo_str expects integers with exact nonnegative point coefficients",
                assertThrows(MTronException.class, () -> serializer.write(value)).getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{2,1,2,2,2,1}.as(/m/strct/histo_str::T) % 4│     █ % │  █  █ % 1  2",
            "{{4}2,{2}1}.as(/m/strct/histo_str::T) % 4│     █ % │  █  █ % 1  2",
            "{-5,2000000}.as(/m/strct/histo_str::T) % 1│       █       █ % │       █       █ % -5 2000000",
            "{9}7.as(/m/strct/histo_str::T) % 9│  █ % │  █ % 7",
            "0.{10}{id(),plus(1)}.as?<=int{*}(/m/strct/histo_str::T) % 252│                 █ % │  ▁  ▃  █  █  █  █  █  █  █  ▃  ▁ % 0  1  2  3  4  5  6  7  8  9 10"
    })
    void drawsHistogram(final String input, final String top, final String bottom, final String labels) {
        final Obj output = Machine.evaluate(input);
        assertEquals(strctInstSet.HISTO_STR_TID, output.tid(), output::toString);
        final List<String> rows = output.strValue().strip().lines().toList();
        assertEquals(top, rows.getFirst(), output::toString);
        assertEquals(bottom, rows.get(7).strip(), output::toString);
        assertEquals(labels, rows.getLast().strip(), output::toString);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[0.0,0.0,10.0,5.0] % ┌ % 1",
            "{[0.0,0.0,10.0,5.0],[2.0,1.0,8.0,4.0]} % ┌ % 2",
            "{[-1.0,-1.0,1.0,1.0],[0.0,0.0,2.0,2.0]} % ┼ % 2",
            "{[-1.0,0.0,0.0,1.0],[0.0,0.0,1.0,1.0]} % ┬ % 1",
            "[1.0,2.0,1.0,2.0] % · % 1"
    })
    void drawsBoxes(final String input, final char glyph, final long count) {
        final Obj drawing = Machine.evaluate(input + ".as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, drawing.tid(), drawing::toString);
        assertEquals(count, drawing.strValue().chars().filter(c -> c == glyph).count(), drawing::toString);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[1.0,2.0,3.0] % expected four finite real coordinates",
            "[1.0,2.0,3.0,a] % expected four finite real coordinates",
            "[2.0,0.0,1.0,1.0] % expected west <= east and south <= north"
    })
    void refusesMalformedBoxes(final String input, final String reason) {
        checkCodeRefusal(LOG, input + ".as(/m/strct/pipe_str::T)", reason);
    }

    @Test
    void placesTheSmallBoxInTheNorthwest() {
        final Obj drawing = Machine.evaluate("{[0.0,0.0,10.0,10.0],[1.0,6.0,3.0,9.0]}.as(/m/strct/pipe_str::T)");
        final List<String> rows = drawing.strValue().strip().lines().toList();
        assertEquals(13, rows.size());
        assertEquals("┌──────┐", rows.get(2).substring(5, 13));
        assertEquals("└──────┘", rows.get(6).substring(5, 13));
    }

    @Test
    void drawsAnEmptyStream() {
        final Obj empty = Machine.evaluate("[0.0,0.0,1.0,1.0].is(false).as?/m/strct/pipe_str<=lst{*}(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, empty.tid(), empty::toString);
        assertEquals("", empty.strValue());
    }

    @Test
    void drawsStoredBoxesOnOneGrid() {
        Machine.evaluate("fsspace::[pattern=>repo:#,route=>[repo:=><.>]]@::mem/space/repo");
        Machine.evaluate("import(*<repo:lib/phaseshift/geo/geo.instset.mtron>,geo)");
        final String boxes = "{[68.8539,36.7259,68.8605,36.7311],[68.8408,36.7155,68.8735,36.7416],"
                + "[68.7754,36.6633,68.9389,36.7938],[68.4485,36.4022,69.2659,37.0549]}";
        Machine.evaluate(boxes + ".as(geo:bbox2d::T).to?<=#{*}(boxes)");
        final Obj drawing = Machine.evaluate("*boxes.as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, drawing.tid(), drawing::toString);
        assertEquals(4L, drawing.strValue().chars().filter(c -> c == '┌').count(), drawing::toString);
        assertEquals(Machine.evaluate(boxes + ".as(/m/strct/pipe_str::T)"), drawing);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[,] % <empty>",
            "[[,],[,]] % |│ │|│ │|",
            "[[3{4}],[3{4}]] % |│ 3 3 3 3 │|│ 3 3 3 3 │|",
            "[[1,-20],[300,4]] % |│   1 -20 │|│ 300   4 │|",
            "[[a,true],[abc,5]] % |│   a true │|│ abc    5 │|"
    })
    void drawsListRows(final String input, final String expected) {
        final Obj matrix = Machine.evaluate(input + ".as?<=lst(/m/strct/mtrx_str::T)");
        assertEquals(strctInstSet.MTRX_STR_TID, matrix.tid(), matrix::toString);
        assertEquals(expected.equals("<empty>") ? "" : expected.replace('|', '\n'), matrix.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"[[[3{4}]{2}]{3}] % 1 % 3 % 8", "[[[3{4}]]{2}]{3} % 3 % 2 % 4"})
    void mapsOneMatrixPerLayer(final String tensor, final int depth, final int height, final int width) {
        final Obj layers = Machine.evaluate(tensor + " >=< as(/m/strct/mtrx_str::T)");
        assertEquals(depth, layers.lstValue().size(), layers::toString);
        for (final Obj layer : layers.lstValue()) {
            assertEquals(strctInstSet.MTRX_STR_TID, layer.tid());
            assertEquals("\n" + ("│" + " 3".repeat(width) + " │\n").repeat(height), layer.strValue());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"[1,2]", "[[1],[2,3]]", "[[1],2]"})
    void refusesMalformedRows(final String input) {
        assertThrows(MTronException.class, () -> ObjStrctSerializer.of(strctInstSet.MTRX_STR_TID).write(Machine.evaluate(input)));
    }

    /**
     * A MATRIX READS BACK INTO THE RECORD IT WAS DRAWN FROM: the two are equal, and the sources come back in the
     * matrix's label order, as the third column writes them ({c,a,b} reads back {a,b,c}). A rec bulks its neighbors,
     * so {b,b,b} is {3}b before it is drawn.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[=>] % <empty> % [=>]",
            "[a=>{2}b] % |   a  b|a  ·  2|b  ·  ·| % [a=>{2}b]",
            "[a=>a] % |   a|a  1| % [a=>a]",
            "[b=>a,a=>b] % |   a  b|a  ·  1|b  1  ·| % [a=>b,b=>a]",
            "[a=>{b,b,b}] % |   a  b|a  ·  3|b  ·  ·| % [a=>{3}b]",
            "[c=>{a,b},a=>{b,c},b=>{a,c}] % |   a  b  c|a  ·  1  1|b  1  ·  1|c  1  1  ·| % [a=>{b,c},b=>{a,c},c=>{a,b}]",
            "[//3=>//1,//1=>//2,//2=>//3] % |     //1  //2  //3|//1    ·    1    ·|//2    ·    ·    1|//3    1    ·    ·| % [//1=>//2,//2=>//3,//3=>//1]",
            "[//local=>{//1,//2}] % |         //1  //2  //local|//1        ·    ·        ·|//2        ·    ·        ·|//local    1    1        ·| % [//local=>{//1,//2}]",
            "['new york'=>'los angeles'] % |               'los angeles'  'new york'|'los angeles'              ·           ·|'new york'                 1           ·| % ['new york'=>'los angeles']",
            "[1=>{2,3}] % |   1  2  3|1  ·  1  1|2  ·  ·  ·|3  ·  ·  ·| % [1=>{2,3}]",
            "[a=>{-1}b,b=>{2,3}c,c=>{*}a] % |   a   b    c|a  ·  -1    ·|b  ·   ·  2,3|c  *   ·    ·| % [a=>{-1}b,b=>{2,3}c,c=>{*}a]",
            // a uri the bare reader reads as other mtron is labeled in brackets
            "[<//ginger.local>=>//1] % |                  //1  <//ginger.local>|//1                 ·                 ·|<//ginger.local>    1                 ·| % [<//ginger.local>=>//1]",
            "[\"\"\"it's \"a b\" c\"\"\"=>a] % |                    \"\"\"it's \"a b\" c\"\"\"  a|\"\"\"it's \"a b\" c\"\"\"                   ·  1|a                                    ·  ·| % [\"\"\"it's \"a b\" c\"\"\"=>a]"
    })
    void rendersMatrixAndReadsItBack(final String graph, final String expected, final String written) {
        final Obj matrix = Machine.evaluate(graph + ".as(/m/strct/adj_rec::T).as(/m/strct/mtrx_str::T)");
        assertEquals(strctInstSet.MTRX_STR_TID, matrix.tid());
        assertEquals(expected.equals("<empty>") ? "" : expected.replace('|', '\n'), matrix.strValue());
        final Obj back = Machine.evaluate(graph + ".as(/m/strct/adj_rec::T).as(/m/strct/mtrx_str::T).as(/m/strct/adj_rec::T)");
        assertEquals(strctInstSet.ADJ_REC_TID, back.tid());
        assertEquals(Machine.evaluate(graph + ".as(/m/strct/adj_rec::T)"), back);
        assertEquals(List.copyOf(ObjmtronSerializer.<Obj>parse(written).recValue().entrySet()),
                     List.copyOf(back.recValue().entrySet()));
    }

    /**
     * A MATRIX WRITTEN BY HAND READS AS ONE DRAWN: spaces separate its labels and cells, a vertex with no outgoing edge
     * needs no row, a zero cell is no edge, a repeated row or column adds its edges, and each label is read as the obj it
     * denotes.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "|  a b|a · 1|b 1 ·|               % [a=>b,b=>a]",
            "|  a b|a · 2|                     % [a=>{2}b]",
            "|  a b|a 0 1|b · ·|               % [a=>b]",
            "|  a b|a · 1|a · 1|               % [a=>{2}b]",
            "|  a a|a 1 1|                     % [a=>{2}a]",
            "|  1 [,]|1 · 1|                   % [1=>[,]]",
            "|  \"it's\" 'a  b'|\"it's\" · 1|    % [\"it's\"=>'a  b']"
    })
    void readsMatrix(final String matrix, final String expected) {
        checkCodeParseApply(LOG, "/m/strct/mtrx_str::\"\"\"" + matrix.replace('|', '\n') + "\"\"\".as(/m/strct/adj_rec::T)",
                            "/m/strct/adj_rec::" + expected);
    }

    /**
     * A MALFORMED MATRIX IS REFUSED BY NAME, and a pipe drawing does not read back: only a mtrx_str is an adj_rec's
     * string.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "mtrx_str % |  a b|a · 1 1| % matrix row a is ragged: its cells [·, 1, 1] do not match the columns [a, b]",
            "mtrx_str % |  a b|a ·|     % matrix row a is ragged: its cells [·] do not match the columns [a, b]",
            "mtrx_str % |  a b|c · 1|   % matrix row label c is not a column label of [a, b]",
            "mtrx_str % |  a b|a · x|   % matrix cell x is neither · nor a coefficient",
            "mtrx_str % |  a b|a · 1.5| % matrix cell 1.5 is neither · nor a coefficient",
            "mtrx_str % |  a b|a · 1,2,3| % matrix cell 1,2,3 is neither · nor a coefficient",
            "mtrx_str % |  a b|a · 5,2| % matrix cell 5,2 is neither · nor a coefficient",
            "mtrx_str % |  a b(|a · 1|  % matrix label b( does not parse",
            "pipe_str % |a|└─► b|       % unable to convert rec::T"
    })
    void refusesMalformedMatrix(final String type, final String matrix, final String refusal) {
        checkCodeRefusal(LOG, "/m/strct/" + type + "::\"\"\"" + matrix.replace('|', '\n') + "\"\"\".as(/m/strct/adj_rec::T)",
                         refusal);
    }

    /**
     * ONE SERIALIZER PER STR TYPE: the matrix configuration reads its own bytes back, the pipe configuration writes but
     * does not read, and a type with no strct str form has no configuration. A matrix read back keeps its count, and an
     * anchored one keeps its vid without a write over the matrix stored there.
     */
    @Test
    void readsBackOnlyAMatrix() {
        final Obj graph = Machine.evaluate("[a=>{2}b,b=>{a,c}].as(/m/strct/adj_rec::T)");
        final ObjStrctSerializer matrix = ObjStrctSerializer.of(strctInstSet.MTRX_STR_TID);
        final ObjStrctSerializer pipes = ObjStrctSerializer.of(strctInstSet.PIPE_STR_TID);
        Machine.evaluate("[a=>b].as(/m/strct/adj_rec::T).as(/m/strct/mtrx_str::T).to(/strct/matrix)");
        final Obj anchored = Machine.evaluate("@/strct/matrix.as(/m/strct/adj_rec::T)");
        assertAll(
                () -> assertEquals(graph, matrix.inputBytes(matrix.outputBytes(graph))),
                () -> assertNotEquals(matrix, pipes),
                () -> assertEquals("a /m/strct/pipe_str does not read back, only a /m/strct/mtrx_str does",
                                   assertThrows(MTronException.class, () -> pipes.read(pipes.write(graph))).getMessage()),
                () -> assertEquals("no strct serializer writes /m/strct/adj_rec",
                                   assertThrows(MTronException.class, () -> ObjStrctSerializer.of(strctInstSet.ADJ_REC_TID)).getMessage()),
                () -> assertEquals(Machine.evaluate("{2}/m/strct/adj_rec::[a=>b]"),
                                   Machine.evaluate("{2}/m/strct/mtrx_str::\"\"\"\n  a b\na · 1\n\"\"\".as(/m/strct/adj_rec::T)")),
                () -> assertEquals(strctInstSet.ADJ_REC_TID, anchored.tid()),
                () -> assertEquals(Machine.evaluate("[a=>b]").recValue(), anchored.recValue()),
                () -> assertEquals(Machine.evaluate("@/strct/matrix").vid(), anchored.vid()),
                () -> assertEquals(strctInstSet.MTRX_STR_TID, Machine.evaluate("*/strct/matrix").tid()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[=>] % <empty>",
            "[a=>b,b=>c] % a|└─► b|    └─► c",
            "[a=>b,c=>d] % a|└─► b||c|└─► d",
            "[a=>[,]] % a|└─► [,]",
            "[a=>{b,[,]}] % a|├─► b|└─► [,]",
            "[a=>a] % ┌─► a ─┐|└──────┘",
            "[a=>b,b=>a] % ┌─► a ─► b ─┐|└───────────┘",
            "[//1=>//2,//3=>//1,//2=>//3] % ┌─► //1 ─► //2 ─► //3 ─┐|└──────────────────────┘",
            "[a=>b,c=>b] % ·┌───┐| │   ├─────┐| │   ▼     │|[a]  [b]  [c]",
            "[//1=>{//2,//3},//2=>{//4,//5,//6}] % //1|├─► //2|│   ├─► //4|│   ├─► //5|│   └─► //6|└─► //3"
    })
    void rendersAdjacency(final String graph, final String expected) {
        final Obj diagram = Machine.evaluate(graph + ".as(/m/strct/adj_rec::T).as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, diagram.tid());
        final String drawing = expected.equals("<empty>") ? "" : expected.replace('·', ' ').replace('|', '\n');
        assertEquals(drawing.contains("\n") ? "\n" + drawing + "\n" : drawing, diagram.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "</a/b/+/d> % /a/b/+/d",
            "</a/{b/{c,d},e}/z> % ···············╭── c ──╮|" +
                    "      ╭── b/ ──┤       ├──────╮|" +
                    "      │        ╰── d ──╯      │|" +
                    "/a/ ──┤                       ├── /z|" +
                    "      ╰── e ──────────────────╯",
            "</a/{,b}/d> % ······╭───────╮|/a/ ──┤       ├── /d|      ╰── b ──╯",
            "</a/{中,x}/d> % ······╭── 中 ──╮|/a/ ──┤        ├── /d|      ╰── x ───╯",
            "<//{1,2,3}/a/{b,c}/+/d> % ·····╭── 1 ──╮         ╭── b ──╮|// ──┼── 2 ──┼── /a/ ──┤       ├── /+/d|     ╰── 3 ──╯         ╰── c ──╯",
            "<//{1,2}/x> % ·····╭── 1 ──╮|// ──┤       ├── /x|     ╰── 2 ──╯",
            "<::a::{b,c}::/x> % ········╭── b ──╮|::a:: ──┤       ├── ::/x|        ╰── c ──╯",
            "</a/{cd,{2}ef}/+> % ······╭── cd ─────╮|/a/ ──┤           ├── /+|      ╰── {2}ef ──╯",
            "</a/{b,c}/d?x=1> % ······╭── b ──╮|/a/ ──┤       ├── /d?x=1|      ╰── c ──╯"
    })
    void drawsFactoredUri(final String expression, final String expected) {
        final Obj diagram = Machine.evaluate(expression + ".as(/m/strct/pipe_str::T)");
        assertEquals(strctInstSet.PIPE_STR_TID, diagram.tid());
        final String drawing = expected.replace('·', ' ').replace('|', '\n');
        assertEquals(drawing.contains("\n") ? "\n" + drawing + "\n" : drawing, diagram.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/m/strct/adj_rec::[a=>[b=>[d=>[=>]],c=>[=>]]].as(rec::T) % [a=>{b,c},b=>d]",
            "[a=>[b=>[=>]]].as(/m/strct/adj_rec::T).as(rec::T) % [a=>b]",
            "[//local=>[//1=>[//4=>[=>]],//2=>[=>]]].as(/m/strct/adj_rec::T).as(rec::T) % [//local=>{//1,//2},//1=>//4]",
            "[a=>{b,c},b=>d].as(/m/strct/tree_rec::T).as(/m/strct/adj_rec::T).as(rec::T) % [a=>{b,c},b=>d]",
            "/m/strct/adj_rec::[1=>{2,3}].as(rec::T) % [1=>{2,3}]",
            "/m/strct/adj_rec::[a=>[=>]].as(rec::T) % [=>]",
            "/m/strct/tree_rec::[a=>{b,c},b=>d].as(rec::T) % [a=>[b=>[d=>[=>]],c=>[=>]]]",
            "/m/strct/tree_rec::[=>].as(rec::T) % [=>]",
            "/m/strct/binary_rec::[=>].as(rec::T) % [=>]",
            "/m/strct/tree_rec::[a=>[b=>1]] % <ERROR>",
            "/m/strct/adj_rec::[a=>[b=>1]] % <ERROR>",
            "/m/strct/tree_rec::[a=>b,b=>a] % <ERROR>",
            "/m/strct/tree_rec::[a=>b,c=>b] % <ERROR>",
            "/m/strct/tree_rec::[a=>b,c=>d] % <ERROR>",
            "/m/strct/tree_rec::[a=>b,c=>d,d=>c] % <ERROR>",
            "/m/strct/binary_rec::[a=>{north,south}].as(rec::T) % [a=>[north=>[=>],south=>[=>]]]",
            "/m/strct/binary_rec::[r=>[s=>[a=>[=>],b=>[=>],c=>[=>]]]] % <ERROR>"
    })
    void constructsRecords(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "tree_rec   % [a=>[child=>[d=>[=>]]]]                     % [d=>[=>]]",
            "binary_rec % [a=>[child=>[d=>[=>]]]]                     % [d=>[=>]]",
            "tree_rec   % [a=>[child=>[d=>[=>]]],b=>[child=>[e=>[=>]]]] % {[d=>[=>]],[e=>[=>]]}",
            "binary_rec % [a=>[child=>[d=>[=>]]],b=>[child=>[e=>[=>]]]] % {[d=>[=>]],[e=>[=>]]}"
    })
    void readsChildThroughPlainKeys(final String type, final String tree, final String expected) {
        checkCodeParseApply(LOG, "/m/strct/" + type + "::" + tree + ">>child", expected);
    }

    @ParameterizedTest
    @CsvSource({"tree_rec", "binary_rec"})
    void readsBothAuthorityFibers(final String type) {
        final String siblings = "[//1=>[child=>[//4=>[=>]]],//2=>[child=>[//5=>[=>]]]]";
        checkCodeParseApply(LOG, "/m/strct/" + type + "[<//+>]::" + siblings + ">>child",
                            "{[//4=>[=>]],[//5=>[=>]]}");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[+]    % [d=>[=>]]",
            "[<//+>] % [e=>[=>]]",
            "[#]    % {[d=>[=>]],[e=>[=>]]}"
    })
    void projectsSelectedChildKeys(final String selector, final String expected) {
        final String tree = "[a=>[child=>[d=>[=>]]],//b=>[child=>[e=>[=>]]]]";
        checkCodeParseApply(LOG, "/m/strct/tree_rec" + selector + "::" + tree + ">>child", expected);
    }
}
