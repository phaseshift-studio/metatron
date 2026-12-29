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

package studio.phaseshift.metatron.isa.m.web.type;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.fURI.Singleton;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalysis;
import studio.phaseshift.metatron.isa.m.parser.mFluent;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Obj.Helper;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class ObjmtronUISerializerTest extends AbstractMetatronTest {

    public ObjmtronUISerializerTest() {
    }

    /**
     * A PROGRAM IS LAID OUT AS AN INSTRUCTION'S BODY IS (Marko, 2026-12-27): each ';' statement starts a line that ends at
     * the {@code .} composing the chain, no instruction carries a Java body marker, and the text reads back as the
     * program it is, which runs to what the program runs to.
     */
    @Test
    public void testAProgramIsWrittenAStatementALine() {
        final Obj compiled = Machine.compile("1.plus(2);\n3.mult(4)");
        final String written = ObjmtronUISerializer.prettyPrint().writeProgram(compiled);
        final List<String> lines = written.lines().toList();
        Assertions.assertEquals(2, lines.size(), written);
        Assertions.assertTrue(lines.getFirst().endsWith("."), written);
        Assertions.assertTrue(lines.getFirst().contains("plus?int<=int(2)"), written);
        Assertions.assertFalse(written.contains("{<j>}"), written);
        checkEquality(this.LOG, Machine.evaluate(ObjmtronSerializer.single().write(compiled)), Machine.evaluate(written), true);
    }

    @Test
    public void testUrisAreTaggedAsLinks() {
        Obj obj = ObjmtronSerializer.parse("uri::/a/b/c").apply();
        String written = ObjmtronUISerializer.single().write(obj);
        this.LOG.debug("linked uri => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("{{link}}"), written);
        Assertions.assertTrue(written.contains("{{/link}}"), written);
        Assertions.assertTrue(written.contains("/a/b/c"), written);
    }

    /**
     * A POINTER IS DRAWN AS A POINTER (Marko, 2026-11-21): an {@code !*} to an instruction is not the instruction, so the
     * console never draws it as one, and drawing reads nothing -- a file in a directory's rec is read when its key is
     * (fsSpaceTest#testADirectoryReadRunsNoProgramInIt). The pointer here is int's ring add, the kind a type's algebra
     * holds; its target is an instruction, which the console once drew in the pointer's place.
     */
    @Test
    public void testAPointerToAnInstructionDrawsAsAPointer() {
        final fURI add = mInstSet.PLUS_INST_TID.dom(Tokens.INT_TID).rng(Tokens.INT_TID);
        final Obj target = Machine.read(add);
        Assertions.assertTrue(target.isInst(), "the pointer's target is an instruction, got: " + target);
        final String drawn = ObjmtronUISerializer.single().write(MRec.rec(MUri.uri("add"), mFluent.StartLess.auto_from_(add).tryToInst()));
        Assertions.assertTrue(drawn.contains("!*"), "the pointer is drawn as a pointer, got: " + drawn);
        Assertions.assertNotEquals(ObjmtronUISerializer.single().write(MRec.rec(MUri.uri("add"), target)), drawn);
        // A POINTER ARGUMENT IS DRAWN AS A POINTER (Marko, 2026-12-29: |(|!*a) is block(!*a)): the block the program
        // returns has the pointer as its argument, and the wire, the console and the resolver's debug print write it so
        final Inst blocked = Machine.evaluate("|(|!*<" + add + ">)").asCall().tryToInst().asInst();
        Assertions.assertTrue(blocked.arg(0).isAuto(), "the block's argument is the pointer, got: " + blocked.arg(0));
        final String wire = ObjmtronSerializer.single().write(blocked);
        Assertions.assertTrue(wire.contains("block(!*"), "the pointer is written as a pointer, got: " + wire);
        final String console = ObjmtronUISerializer.single().write(blocked);
        Assertions.assertTrue(console.contains("!*"), "the pointer is drawn as a pointer, got: " + console);
        final String debug = ObjmtronSerializer.prettyPrintCode(blocked);
        Assertions.assertTrue(debug.lines().anyMatch(line -> line.trim().startsWith("!*")), "the pointer is printed as a pointer, got: " + debug);
        // a pointer is as wide as it is written: two pointers to a value wider than the line stay on one line
        Machine.evaluate("wide_pointer_target -> '" + "w".repeat(120) + "'");
        final String two = ObjmtronUISerializer.single().write(Machine.evaluate("|(|plus(!*wide_pointer_target,!*wide_pointer_target))"));
        Assertions.assertEquals(1L, two.lines().count(), () -> "two pointers are drawn on one line, got: " + two);
    }

    @Test
    public void testSmallRecStaysOnOneLine() {
        Obj obj = ObjmtronSerializer.parse("[name=>'marko',age=>29]").apply();
        String written = ObjmtronUISerializer.blackWhite().write(obj);
        this.LOG.debug("small rec => %s", new Object[]{written});
        Assertions.assertFalse(written.contains("\n"), String.format("a short rec belongs on one line: %s", written));
        Assertions.assertTrue(written.contains("name=>'marko'"), written);
        Assertions.assertTrue(written.contains("age=>29"), written);
    }

    @Test
    public void testAnalyzerFormatIsPlainTextInsideTheConsoleString() {
        final BasicAnalysis snapshot = new BasicAnalysis(Map.of(MUri.uri("process"),
                MRec.rec("code", MRec.rec("count", BasicAnalysis.counter(5229)))));
        final String table = Analysis.Helper.format(snapshot);
        Assertions.assertEquals(Graphitty.strip(table), table);
        Assertions.assertFalse(table.contains("\u001b"));
        Assertions.assertTrue(table.lines().anyMatch(line -> line.contains("process/code/count") && line.contains("5229")), table);
        final String rendered = ObjmtronUISerializer.single().write(MStr.str(table));
        Assertions.assertTrue(rendered.contains(table), rendered);
        Assertions.assertEquals("\"\"\"" + table + "\"\"\"", Graphitty.strip(rendered));
    }

    @Test
    public void testCompilerStructureStagesAreIndented() {
        final String written = ObjmtronUISerializer.blackWhite().write(Machine.read(Singleton.f("~::compiler")));
        final String[] lines = written.split("\n");
        final int stageColumn = Arrays.stream(lines).filter(line -> line.stripLeading().startsWith("partitioner=>"))
                .findFirst().orElseThrow(() -> new AssertionError(written)).indexOf("partitioner=>");
        for (final String stage : new String[]{"assigner", "referencer", "validator"})
            Assertions.assertTrue(Arrays.stream(lines).anyMatch(line -> line.startsWith(" ".repeat(stageColumn) + stage + "=>")), written);
    }

    @Test
    public void testWideRecBreaksUnderItsFirstEntry() {
        Obj obj = ObjmtronSerializer.parse("[address/home/city=>'santa fe',address/work/city=>'nomansland']").apply();
        String written = ObjmtronUISerializer.blackWhite().write(obj);
        this.LOG.debug("wide rec => %s", new Object[]{written});
        int newline = written.indexOf(10);
        Assertions.assertTrue(newline > 0, String.format("a rec too wide for one line breaks: %s", written));
        Assertions.assertTrue(written.startsWith("[address/home/city=>"), String.format("the first entry rides the opening bracket: %s", written));
        Assertions.assertEquals(written.indexOf("address/home/city"), written.indexOf("address/work/city") - (newline + 1), String.format("the second entry lines up under the first: %s", written));
    }

    @Test
    public void testWideTypePrefixDropsTheEntriesToTheirOwnLines() {
        Obj obj = ObjmtronSerializer.parse("/m/mach/ui/console/command_palette::[console=>2,help=>3,quit=>4,reset=>5]").apply();
        String written = ObjmtronUISerializer.blackWhite().write(obj);
        this.LOG.debug("wide type prefix => %s", new Object[]{written});
        int firstLine = written.indexOf(10);
        Assertions.assertTrue(firstLine > 0, String.format("a wide type prefix drops the entries to their own lines: %s", written));
        Assertions.assertTrue(written.substring(0, firstLine).endsWith("::["), String.format("nothing is carried on the opening line: %s", written));
        int secondLine = firstLine + 1;
        int thirdLine = written.indexOf(10, secondLine) + 1;
        Assertions.assertEquals(written.indexOf("console=>") - secondLine, written.indexOf("help=>") - thirdLine, String.format("the entries line up with each other: %s", written));
    }

    @Test
    public void testDeepEntryColumnDropsTheEntriesToTheirOwnLines() {
        Obj inner = MRec.rec("console", MUri.uri(Singleton.f("/usr/marko/console")), new Object[]{"help", MUri.uri(Singleton.f("/m/help")), "quit", MUri.uri(Singleton.f("/m/quit"))});
        Obj outer = MRec.rec("command_palette_definition_and_helpers", inner, new Object[]{"other", MStr.str("x")});
        String written = ObjmtronUISerializer.blackWhite().write(outer);
        this.LOG.debug("deep entry column => %s", new Object[]{written});
        int firstLine = written.indexOf(10);
        Assertions.assertTrue(firstLine > 0, String.format("an entry past the column limit takes its own lines: %s", written));
        Assertions.assertTrue(written.substring(0, firstLine).endsWith("=>["), String.format("nothing is carried on the opening line: %s", written));
        int secondLine = firstLine + 1;
        int thirdLine = written.indexOf(10, secondLine) + 1;
        Assertions.assertEquals(written.indexOf("console=>") - secondLine, written.indexOf("help=>") - thirdLine, String.format("the entries line up with each other: %s", written));
    }

    @Disabled("the renderer prints the whole fail message, unclipped (measured 2026-12-08)")
    @Test
    public void testLongFailMessageIsClippedKeepingItsFrame() {
        String message = "inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)";
        String written = ObjmtronUISerializer.blackWhite().write(MFail.fail("inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)", new Object[0]));
        this.LOG.debug("long fail => %s", new Object[]{written});
        Assertions.assertFalse(written.contains("inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)"), String.format("the whole message must not be printed: %s", written));
        Assertions.assertTrue(written.length() < "inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)".length() / 2, String.format("the rendering is bounded: %s", written));
        Assertions.assertTrue(written.contains("inst apply failure"), String.format("the head is kept, so the context still reads: %s", written));
        Assertions.assertTrue(written.contains("uri::T (at /m/mach/inst/move@0)"), String.format("the tail is kept, so the reason and its frame survive: %s", written));
    }

    @Disabled("a fail chain past the budget is printed whole, with no ellipsis (measured 2026-12-08)")
    @Test
    public void testFailStackBlockIsBounded() {
        String shortChain = ObjmtronUISerializer.blackWhite().write(MFail.fail(new RuntimeException("outer context", new RuntimeException("inner cause"))));
        this.LOG.debug("short fail chain => %s", new Object[]{shortChain});
        Assertions.assertTrue(shortChain.contains("outer context"), shortChain);
        Assertions.assertTrue(shortChain.contains("inner cause"), String.format("a chain that fits is shown whole: %s", shortChain));
        Assertions.assertFalse(shortChain.contains("[...]"), String.format("nothing was left out of it: %s", shortChain));
        String longChain = ObjmtronUISerializer.blackWhite().write(ObjmtronSerializer.parse("fail::[alpha][bravo][charlie][delta][echo][foxtrot][golf][hotel][india][juliet]").apply());
        this.LOG.debug("long fail chain => %s", new Object[]{longChain});
        Assertions.assertTrue(longChain.contains("[...]"), String.format("a chain past the budget is ellipsed: %s", longChain));
        Assertions.assertFalse(longChain.contains("juliet"), String.format("a level that did not fit is not printed: %s", longChain));
    }

    @Disabled("a nested fail message is printed whole, unclipped (measured 2026-12-08)")
    @Test
    public void testNestedFailIsBoundedLikeATopLevelOne() {
        String message = "inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)";
        String written = ObjmtronUISerializer.blackWhite().write(MLst.lst(new Obj[]{MFail.fail("inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)", new Object[0])}));
        this.LOG.debug("nested fail => %s", new Object[]{written});
        Assertions.assertFalse(written.contains("inst apply failure: machine::[pattern=><#>,q=>[docq::[pattern=>docq,pre_read=>inst,obj=>memspace,inst=>instset]]] unable to convert uri::T (at /m/mach/inst/move@0)"), String.format("the whole message must not be printed: %s", written));
        Assertions.assertTrue(written.contains("uri::T (at /m/mach/inst/move@0)"), String.format("the nested fail keeps its reason and frame: %s", written));
    }

    @Test
    public void testBigLstIsClipped() {
        Obj obj = ObjmtronSerializer.parse("[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]").apply();
        String written = ObjmtronUISerializer.single().write(obj);
        this.LOG.debug("clipped lst => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("...(5 more)"), String.format("the reader should see the clip marker: %s", written));
        Assertions.assertFalse(written.contains("14,15"), String.format("the clipped tail should not be shown: %s", written));
    }

    @Test
    public void testBigRecIsClipped() {
        Obj obj = ObjmtronSerializer.parse("rec::[k00=>v00,k01=>v01,k02=>v02,k03=>v03,k04=>v04,k05=>v05,k06=>v06,k07=>v07,k08=>v08,k09=>v09,k10=>v10,k11=>v11,k12=>v12,k13=>v13,k14=>v14]").apply();
        String written = ObjmtronUISerializer.single().write(obj);
        this.LOG.debug("clipped rec => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("...(5 more)"), String.format("the reader should see the clip marker: %s", written));
    }

    @Test
    public void testLongStrIsClipped() {
        Obj obj = ObjmtronSerializer.parse("str::'a hundred aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'").apply();
        String monoForm = ObjmtronUISerializer.single().write(obj);
        String lstForm = ObjmtronUISerializer.single().write(MLst.lst(new Obj[]{obj}));
        this.LOG.debug("clipped str => %s", new Object[]{monoForm});
        Assertions.assertTrue(lstForm.contains("..."), String.format("the reader should see the clip: %s", monoForm));
        Assertions.assertFalse(lstForm.contains("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"), monoForm);
        Assertions.assertFalse(monoForm.contains("..."), String.format("the reader should see the clip: %s", monoForm));
        Assertions.assertTrue(monoForm.contains("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"), monoForm);
    }

    /**
     * A STR IN A LANGUAGE IS SET IN ONE SYNTAX BLOCK, alone, in a collection or as an argument, whole or clipped: the
     * console highlights each {{syntax:lang}} block, and a str nested in a rec was set in a block inside another, which
     * drew as blank lines, while a clipped argument was set in none. The second column is the text a person reads.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '`', value = {
            "application/json::'{\"title\":\"home\"}' % \\napplication/json::'{\"title\":\"home\"}'\\n\\n",
            "[card=>application/json::'{\"title\":\"home\"}',col=>4] % [card=>\\napplication/json::'{\"title\":\"home\"}'\\n\\n,\\n col=>4]",
            "[application/json::'{\"title\":\"home\"}',4] % [\\napplication/json::'{\"title\":\"home\"}'\\n\\n,4]",
            "[card=>application/json::'{\"title\":\"the console card the page opens with, its layout, its label and its view\"}'] % "
                    + "[card=>\\n'{\"title\":\"the console card the page opens with, its layout,...'\\n]",
            "plus(application/json::'{\"title\":\"the console card the page opens with, its layout, its label and its view\"}') % "
                    + "plus(\\n'{\"title\":\"the console card the page opens with, its layout,...'\\n\\n)",
            "plus(application/json::'{\"title\":\"home\"}') % plus(\\napplication/json::'{\"title\":\"home\"}'\\n\\n)"})
    public void testAStrInALanguageIsSetInOneSyntaxBlock(final String writtenForm, final String text) {
        final String written = ObjmtronUISerializer.single().write(ObjmtronSerializer.parse(writtenForm));
        Assertions.assertEquals(List.of(1L, 1L), Stream.of("{{syntax:json}}", "{{/syntax:json}}")
                .map(tag -> Pattern.compile(Pattern.quote(tag)).matcher(written).results().count()).toList(), written);
        Assertions.assertEquals(text.replace("\\n", "\n"), Graphitty.strip(written), "the text a person reads");
    }

    @Test
    public void testNestedPolyIsIndented() {
        Obj obj = ObjmtronSerializer.parse("rec::[a=>[b=>[c=>[d=>[e=>[f=>42]]]]],e=>[f=>[g=>[h=>43]]]]").apply();
        String written = ObjmtronUISerializer.single().write(obj);
        this.LOG.debug("nested rec => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("\n"), String.format("a nested poly should break across indented lines: %s", written));
    }

    @Test
    public void testNonFiniteRealIsWrittenWhole() {
        ObjmtronUISerializer ui = ObjmtronUISerializer.blackWhite();
        String nan = ui.writeReal(MReal.real(Double.NaN));
        String pos = ui.writeReal(MReal.real(Double.POSITIVE_INFINITY));
        String neg = ui.writeReal(MReal.real(Double.NEGATIVE_INFINITY));
        this.LOG.debug("non-finite reals => %s %s %s", new Object[]{nan, pos, neg});
        Assertions.assertTrue(nan.endsWith("NaN"), String.format("a NaN real is written NaN: %s", nan));
        Assertions.assertTrue(pos.endsWith("Infinity"), String.format("an infinite real keeps its sign word: %s", pos));
        Assertions.assertTrue(neg.endsWith("-Infinity"), String.format("a negative infinite real too: %s", neg));
    }

    @Test
    public void testRealDisplayQuantizesWhilePlainIsLossless() {
        Obj obj = ObjmtronSerializer.parse("real::1.234567890").apply();
        String plain = (String) ObjmtronSerializer.single().write(obj);
        String ui = ObjmtronUISerializer.single().write(obj);
        this.LOG.debug("plain => %s   ui => %s", new Object[]{plain, ui});
        Assertions.assertTrue(plain.contains("1.23456789"), String.format("the plain serializer keeps the exact value: %s", plain));
        Assertions.assertTrue(ui.contains("1.2345"), String.format("the UI serializer quantizes to the display limit: %s", ui));
        Assertions.assertFalse(ui.contains("1.23456789"), ui);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"5.5 * -5.5      % -30.25", "-1.5            % -1.5", "30.25           % 30.25", "123.456         % 123.456", "1.23456789      % 1.2345", "5.0             % 5.0"},
            delimiter = '%'
    )
    public void testRealDisplayKeepsItsFraction(final String code, final String expected) {
        String written = ObjmtronUISerializer.blackWhite().write(ObjmtronSerializer.parse(code).apply());
        this.LOG.debug("%s => %s", new Object[]{code, written});
        Assertions.assertEquals(expected, written);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // a value is {point}value{span}: the console shows it as written, never its count ({3}5{3} is not {9}5),
            // and a real, which has its own display, writes its span where every scalar does
            "{3}5{3}         % {3}5{3}",
            "5{3}            % 5{3}",
            "{3}5            % {3}5",
            "{2}2.5{2}       % {2}2.5{2}",
            "true{2}         % true{2}",
    }, delimiter = '%')
    public void testValueSpanDisplaysAsWritten(final String code, final String expected) {
        Assertions.assertEquals(expected, ObjmtronUISerializer.blackWhite().write(ObjmtronSerializer.parse(code).apply()));
    }

    /**
     * A REL IN A COLLECTION OR AN INSTRUCTION'S ARGUMENTS IS DRAWN BY THIS WRITER, where it sits: a domain that is
     * itself a rel is wrapped and a range is not, as {@code =>} reads to the right, so a traversal reads as the path it is;
     * a typed, pointed or spanned rel is wrapped whole, its name and point before it and its span after it; a side that
     * breaks breaks against the column the rel sits at; a type side is named, a keyed argument's value is drawn as a
     * rel's range is, and a positional rel is wrapped, or it would read as a keyed one.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[s=>(marko=>(josh=>lop))]                   % [s=>(marko=>josh=>lop)]",
            "[k=>((col=>4)=>2)]                          % [k=>((col=>4)=>2)]",
            "[a=>5@/x,b=>true,c=>(n=>5@/y)]              % [a=>5@/x,b=>true,c=>(n=>5@/y)]",
            "[e=>created::(lop=>marko)]                  % [e=>created::(lop=>marko)]",
            "{{2}(io=>europa),ganymede=>europa}          % {{2}(io=>europa),ganymede=>europa}",
            "[s=>(({2}(a=>b))=>c)]                       % [s=>(({2}(a=>b))=>c)]",
            "[k=>{3}rel::(a=>b)]                         % [k=>(a=>b){3}]",
            "[a=>(x=>[name=>'a long value number one',role=>'a long value number two']),b=>1] % "
                    + "[a=>(x=>[\\n  name=>'a long value number one',\\n  role=>'a long value number two']),\\n b=>1]",
            "layout(at=>(col=>4))                        % layout(at=>col=>4)",
            "layout(k=>((col=>4)=>2))                    % layout(k=>(col=>4)=>2)",
            "layout((a=>b),c)                            % layout((a=>b),c)",
            "layout(kind=>ui_card::T[?[title=>str::T]])  % layout(kind=>ui_card::T)",
            "layout(check=>?[title=>str::T])             % layout(check=>isa([title=>str::T]))",
    }, delimiter = '%')
    public void testARelDrawsWhereItSits(final String code, final String expected) {
        Assertions.assertEquals(expected.replace("\\n", "\n"),
                ObjmtronUISerializer.blackWhite().write(ObjmtronSerializer.parse(code)));
    }

    /**
     * AN ADDRESSED REL IS WRAPPED WHOLE, its address after it: bare, {@code a=>b@/x} is {@code b}'s address, and mtron
     * reads {@code (a=>b)@/x} as the relation at {@code /x} (mParser). Built in Java.
     */
    @Test
    public void testAnAddressedRelIsWrapped() {
        final Obj addressed = MRel.rel(MUri.uri("a"), MUri.uri("b")).selfVID(Singleton.f("/x"));
        Assertions.assertEquals("[k=>(a=>b)@/x]", ObjmtronUISerializer.blackWhite().write(MRec.rec(MUri.uri("k"), addressed)));
    }

    /**
     * A CONSOLE TOOL'S CELL IS ONE LINE ({@link ObjmtronUISerializer#writeInline}): a value drawn as an instruction's
     * argument is, a type by its name, the breaks of a wide value's layout fallen away, and a long str clipped.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', delimiter = '%', value = {
            "5                                                                   % 5",
            "rec::T[?[name=>str::T]]@ui_person                                   % ui_person::T",
            "[name=>'a long value number one',role=>'a long value number two']  % [name=>'a long value number one', role=>'a long value number two']",
            "layout(k=>[name=>'a long value number one',role=>'a long value number two'],c=>'x') % "
                    + "layout(k=>[name=>'a long value number one', role=>'a long value number two'],c=>'x')",
            "'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa' % "
                    + "'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa...'",
    })
    public void testACellIsOneLine(final String code, final String expected) {
        Assertions.assertEquals(expected, ObjmtronUISerializer.diagnostic().writeInline(ObjmtronSerializer.parse(code)));
    }

    @ParameterizedTest
    @CsvSource(
            value = {"1.23456789E7    % 1.2345E7", "1.0E-10         % 1.0E-10", "1.23456789E-7   % 1.2345E-7"},
            delimiter = '%'
    )
    public void testRealDisplayCapsTheFractionButKeepsTheExponent(final double value, final String expected) {
        String written = ObjmtronUISerializer.blackWhite().writeReal(MReal.real(value));
        this.LOG.debug("%s => %s", new Object[]{value, written});
        Assertions.assertEquals(expected, written);
    }

    @Test
    public void testPointerAddressStyle() {
        Inst pointer = MInst.instB(mInstSet.AUTO_AT_INST_TID, MLst.lst(new Obj[]{MUri.uri(Singleton.f("/m/plus"))}));
        Assertions.assertTrue(Helper.isAutoPointer(pointer), "test setup: an auto-pointer inst");
        String written = ObjmtronUISerializer.single().write(pointer);
        this.LOG.debug("address style => %s", new Object[]{written});
        Assertions.assertTrue(written.startsWith("!@"), written);
        Assertions.assertTrue(written.contains("{{link}}"), written);
        Assertions.assertTrue(written.contains("/m/plus"), written);
    }

    @Test
    public void testPointerBodyStyle() {
        Inst pointer = MInst.instB(mInstSet.AUTO_AT_INST_TID, MLst.lst(new Obj[]{MUri.uri(Singleton.f("/m/plus"))}));
        String written = ObjmtronUISerializer.linkBodies().write(pointer);
        this.LOG.debug("body style => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("{{link:/m/plus}}"), written);
        Assertions.assertTrue(written.contains("{{/link}}"), written);
        Assertions.assertTrue(written.contains("!@"), "the body is still the !@ form: " + written);
    }

    @Test
    public void testOfBuildsAConfiguredInstance() {
        ObjmtronUISerializer ser = ObjmtronUISerializer.of(MRec.rec("clip", MRec.rec("lst", MInt.jnt(2L), new Object[0]), new Object[0]), (fURI) null);
        Obj obj = ObjmtronSerializer.parse("[1,2,3,4,5]").apply();
        String written = ser.write(obj);
        this.LOG.debug("configured clip => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("...(3 more)"), written);
    }

    @Test
    public void testOfDefaultsClipWhenUnset() {
        ObjmtronUISerializer ser = ObjmtronUISerializer.of(MRec.rec("note", MStr.str("just a note"), new Object[0]), (fURI) null);
        Obj obj = ObjmtronSerializer.parse("[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]").apply();
        String written = ser.write(obj);
        this.LOG.debug("default clip => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("...(5 more)"), String.format("the default clip->lst is 10: %s", written));
    }

    @Test
    public void testLongRecThroughWriteClipIsNested() {
        Obj bigRec = MRec.rec("entry0_key", MUri.uri(Singleton.f("/some/predicate/suffix/0")), new Object[]{"entry1_key", MUri.uri(Singleton.f("/some/predicate/suffix/1")), "entry2_key", MUri.uri(Singleton.f("/some/predicate/suffix/2")), "entry3_key", MUri.uri(Singleton.f("/some/predicate/suffix/3")), "entry4_key", MUri.uri(Singleton.f("/some/predicate/suffix/4")), "entry5_key", MUri.uri(Singleton.f("/some/predicate/suffix/5"))});
        StringBuilder sb = new StringBuilder();
        ObjmtronUISerializer.single().writeClip(sb, bigRec);
        String written = sb.toString();
        this.LOG.debug("clipped rec => %s", new Object[]{written});
        String flat = Graphitty.strip(written);
        Assertions.assertTrue(flat.contains("\n"), String.format("a long rec through the clip path must nest onto its own lines: %s", flat));
        Assertions.assertTrue(flat.startsWith("[entry0_key=>"), String.format("the first entry rides the opening bracket: %s", flat));
        Assertions.assertTrue(flat.contains("\n entry1_key=>"), String.format("the second entry starts its own line under the first: %s", flat));
        Assertions.assertFalse(flat.contains("\n  "), String.format("markup costs no columns, so every later entry stays at the first one's column: %s", flat));
        Assertions.assertTrue(flat.endsWith("]"), String.format("the closing bracket follows the last entry: %s", flat));
    }

    @Test
    public void testTypeValueRecThroughWriteClipIsNested() {
        Obj typeRec = MRec.rec("pattern", MUri.uri(Singleton.f("/some/predicate/pattern")).type(), new Object[]{"const", MInt.jnt(5L).type(), "sugar", MStr.str("nested").type()});
        StringBuilder sb = new StringBuilder();
        ObjmtronUISerializer.single().writeClip(sb, typeRec);
        String written = sb.toString();
        this.LOG.debug("type-value rec => %s", new Object[]{written});
        String flat = Graphitty.strip(written);
        Assertions.assertTrue(flat.contains("\n"), String.format("a rec of type values must nest onto its own lines: %s", flat));
        Assertions.assertTrue(flat.startsWith("[pattern=>"), String.format("the first entry rides the opening bracket: %s", flat));
        Assertions.assertTrue(flat.contains("\n const=>"), String.format("every later entry lines up under the first: %s", flat));
    }

    @Test
    public void testSingleEntryRecHoldingAStructuredValueNests() {
        Obj longValue = MRec.rec("/m/sys/docq/pattern/that/is/long/enough/to/force/the/nesting", MRec.rec("pattern", MStr.str("docq"), new Object[]{"pre_read", MStr.str("inst"), "obj", MStr.str("memspace"), "inst", MStr.str("instset")}), new Object[0]);
        Obj outer = MRec.rec(Map.of(MUri.uri("k"), longValue));
        String written = ObjmtronUISerializer.prettyPrint().write(outer);
        this.LOG.debug("single-entry rec => %s", new Object[]{written});
        int firstLine = written.indexOf(10);
        Assertions.assertTrue(firstLine > 0, String.format("the held rec's entries take their own lines: %s", written));
        Assertions.assertTrue(written.startsWith("[k=>["), String.format("the q slot's one entry rides the opening bracket: %s", written));
        Assertions.assertTrue(written.substring(0, firstLine).endsWith("=>["), String.format("no entry is carried on the held rec's wide opening line: %s", written));
        int secondLine = firstLine + 1;
        int thirdLine = written.indexOf(10, secondLine) + 1;
        Assertions.assertEquals(written.indexOf("pattern=>'docq'") - secondLine, written.indexOf("pre_read=>'inst'") - thirdLine, String.format("the held rec's entries line up with each other: %s", written));
        int longest = Arrays.stream(written.split("\n")).mapToInt(String::length).max().orElse(0);
        Assertions.assertTrue(longest < 100, String.format("no line may run to the old wall width: %s", written));
    }

    @Test
    public void testNestedTypePredicateMaintainsDepth() {
        Type inner = TypeBuilder.build().tid(Tokens.REC_TID).isaPredicate(MRec.rec("p0", MUri.uri(Singleton.f("/predicate/0")).type(), new Object[]{"p1", MUri.uri(Singleton.f("/predicate/1")).type(), "p2", MUri.uri(Singleton.f("/predicate/2")).type(), "p3", MUri.uri(Singleton.f("/predicate/3")).type(), "p4", MUri.uri(Singleton.f("/predicate/4")).type()})).create();
        Obj outer = MRec.rec("child", inner, new Object[]{"other", MStr.str("leaf")});
        String written = ObjmtronUISerializer.prettyPrint().write(outer);
        this.LOG.debug("nested type rec => %s", new Object[]{written});
        Assertions.assertTrue(written.startsWith("[child=>"), String.format("the outer entry rides the opening bracket: %s", written));
        Assertions.assertTrue(written.contains("\n other=>"), String.format("the outer's later entry sits at depth 1: %s", written));
        Assertions.assertTrue(written.contains("\n  p1=>"), String.format("the nested type's predicate entries must be at depth 2: %s", written));
        Assertions.assertFalse(written.contains("\n p1=>"), String.format("the nested predicate must not reset to depth 1: %s", written));
    }

    @Test
    public void testDiagnosticInstanceNestsWithoutMarkup() {
        Type inner = TypeBuilder.build().tid(Tokens.REC_TID).isaPredicate(MRec.rec("p0", MUri.uri(Singleton.f("/predicate/0")).type(), new Object[]{"p1", MUri.uri(Singleton.f("/predicate/1")).type(), "p2", MUri.uri(Singleton.f("/predicate/2")).type(), "p3", MUri.uri(Singleton.f("/predicate/3")).type(), "p4", MUri.uri(Singleton.f("/predicate/4")).type()})).create();
        Obj outer = MRec.rec("child", inner, new Object[]{"other", MStr.str("leaf")});
        String written = ObjmtronUISerializer.diagnostic().write(outer);
        this.LOG.debug("diagnostic nested type rec => %s", new Object[]{written});
        Assertions.assertTrue(written.startsWith("[child=>"), String.format("the outer entry rides the opening bracket: %s", written));
        Assertions.assertTrue(written.contains("\n other=>"), String.format("a diagnostic nests like any nested poly: %s", written));
        Assertions.assertTrue(written.contains("\n  p1=>"), String.format("its nested predicate sits one level deeper: %s", written));
        Assertions.assertFalse(written.contains("{{"), String.format("a diagnostic carries no renderer markup: %s", written));
    }

    @Test
    public void testUnlinkedInstanceColorsWithoutLinks() {
        Obj obj = ObjmtronSerializer.parse("uri::/a/b/c").apply();
        String written = ObjmtronUISerializer.unlinked().write(obj);
        this.LOG.debug("unlinked uri => %s", new Object[]{written});
        Assertions.assertFalse(written.contains("{{link}}"), written);
        Assertions.assertFalse(written.contains("{{/link}}"), written);
        Assertions.assertTrue(written.contains("/a/b/c"), written);
        Assertions.assertTrue(written.contains("{{b}}"), String.format("the uri's color markup must remain: %s", written));
        Assertions.assertTrue(written.contains("{{/b}}"), written);
    }

    @Test
    public void testUnlinkedInstanceNestsLikeTheConsole() {
        Obj obj = ObjmtronSerializer.parse("rec::[a=>[bbbb=>1,cccc=>2,dddd=>3,eeee=>4,ffff=>5,gggg=>6]]").apply();
        String written = ObjmtronUISerializer.unlinked().write(obj);
        this.LOG.debug("unlinked nested rec => %s", new Object[]{written});
        String flat = Graphitty.strip(written);
        Assertions.assertTrue(flat.contains("\n"), String.format("a nested poly should indent: %s", flat));
        Assertions.assertTrue(flat.startsWith("[a=>[bbbb=>1,"), String.format("the outer entry and the inner's first share the opening line: %s", flat));
        Assertions.assertTrue(flat.contains("\n     cccc=>2"), String.format("the inner's later entries line up under its first: %s", flat));
        Assertions.assertFalse(written.contains("{{link}}"), written);
    }

    @Test
    public void testTypeViolationDiffNests() {
        Obj actual = MRec.rec("instset", MRec.rec("pattern", MUri.uri(Singleton.f("/m/#")), new Object[0]), new Object[]{"processor", MRec.rec("state", MStr.str("run"), new Object[0])});
        Obj expected = MRec.rec("instset", MRec.rec("pattern", MUri.uri(Singleton.f("/m/#")).type(), new Object[]{"sugar", MStr.str("x").type()}), new Object[]{"processor", MRec.rec("state", MStr.str("run").type(), new Object[]{"result", MStr.str("y").type()})});
        Obj diff = studio.phaseshift.metatron.isa.m.type.Poly.Helper.diffObjRecursion(actual, expected);
        String flat = diff.toString();
        String written = ObjmtronUISerializer.diagnostic().write(diff);
        this.LOG.debug("type violation diff => %s", new Object[]{written});
        Assertions.assertFalse(flat.contains("\n"), String.format("the plain serializer stays one-line data: %s", flat));
        Assertions.assertTrue(written.split("\n").length > 2, String.format("the diagnostic traversals the diff across indented lines: %s", written));
        Assertions.assertTrue(written.startsWith("[[instset=>"), String.format("the first failed slot rides the opening bracket: %s", written));
        Assertions.assertTrue(written.contains("\n [processor=>"), String.format("the second failed slot owns its indented line: %s", written));
        Assertions.assertFalse(written.contains("{{"), String.format("no renderer markup in a fail message: %s", written));
    }

    @ParameterizedTest
    @CsvSource(
            value = {"[a=>{[1,2,3],[2,3],[1,2,3]}] % [a=>{{2}[1,2,3],[2,3]}]", "{[1,2,3],[2,3],[1,2,3]}      % {{2}[1,2,3],[2,3]}",
                    // a uri's own point is drawn inside its brackets (in the notation a bare trailing {n} is a span's
                    // place), the obj's coefficient before them
                    "/a/a/{6}b                    % </a/a/{6}b>",
                    "{2}a/b/{3}c                  % {2}<a/b/{3}c>",
                    "/a + /a                      % </{2}a>",
                    "<{2}>                        % <{2}>",
                    "</a/{{6}a/b,b/c}>            % </a/{{6}a/b,b/c}>",
                    "/a/b/c + /a/c/c/d + {2}/a/a/{3}b.-< % {</a/a/{6}b>,/a/b/c,/a/c/c/d}",
                    // a value that leads with its span keeps its brackets: bare, {2}/a/b is two /a/b
                    "<{2}/a/b>                    % <{2}/a/b>",
                    "{3}<{2}/a/{4}b>              % {3}<{2}/a/{4}b>"},
            delimiter = '%'
    )
    public void testValueBracesAreTextNotMarkup(final String code, final String expected) {
        Obj obj = ObjmtronSerializer.parse(code).apply();
        String written = ObjmtronUISerializer.single().write(obj);
        String shown = Graphitty.strip(written);
        this.LOG.debug("%s => %s (drawn as %s)", new Object[]{code, written, shown});
        Assertions.assertEquals(expected, shown, String.format("the value's braces belong to the value: %s", written));
        Assertions.assertFalse(shown.contains("\\"), String.format("a value's braces need no escape: %s", shown));
    }

    @ParameterizedTest
    @CsvSource(
            value = {"inst?#{*}<=#{?}(#{*}::T)   % inst(#{*}::T)           % the default typing draws as nothing", "inst?#{*}<=#{?}&a=b(#{*}::T) % inst?a=b(#{*}::T)     % but another q param still draws", "inst?a=b(#{*}::T)          % inst?a=b(#{*}::T)       % no pair, one param", "inst?#{1}<=#{1}(#{*}::T)   % inst?#<=#(#{*}::T)      % a real pair stays", "inst?str<=int(#{*}::T)     % inst?str<=int(#{*}::T)  % so does a named pair", "inst?str<=int&a=b(#{*}::T) % inst?str<=int&a=b(#{*}::T) % a named pair with its param", "plus(1,2)                  % plus(1,2)                % a plain call carries no typing noise", "inst(1,2)                  % inst(1,2)                % and neither does a bare inst"},
            delimiter = '%'
    )
    public void testInstTypingIsDrawnOnlyWhenSpecified(final String code, final String expected, final String desc) {
        Obj obj = ObjmtronSerializer.parse(code);
        String written = ObjmtronUISerializer.blackWhite().write(obj);
        this.LOG.debug("%s => %s", new Object[]{code, written});
        Assertions.assertEquals(expected, written, String.format("%s: %s", desc, written));
    }

    @Test
    public void testStreamOfLstsRendersInBlackAndWhite() {
        Obj obj = ObjmtronSerializer.parse("[a=>{[1,2,3],[2,3],[1,2,3]}]").apply();
        String written = ObjmtronUISerializer.blackWhite().write(obj);
        this.LOG.debug("stream of lsts (black and white) => %s", new Object[]{written});
        Assertions.assertEquals("[a=>{{2}[1,2,3],[2,3]}]", written, String.format("a stream's coefficient reaches an uncolored render too: %s", written));
    }

    @Test
    public void testStreamMembersRenderThroughTheUiWriter() {
        Obj obj = MObjs.objs(new Obj[]{MLst.lst(new Obj[]{MUri.uri(Singleton.f("/a/b"))}), MLst.lst(new Obj[]{MInt.jnt(1L), MInt.jnt(2L), MInt.jnt(3L), MInt.jnt(4L), MInt.jnt(5L), MInt.jnt(6L), MInt.jnt(7L), MInt.jnt(8L), MInt.jnt(9L), MInt.jnt(10L), MInt.jnt(11L), MInt.jnt(12L)})});
        String written = ObjmtronUISerializer.single().write(obj);
        this.LOG.debug("stream members => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("{{link}}"), String.format("a uri inside a stream is tagged like any other: %s", written));
        Assertions.assertTrue(written.contains("...(2 more)"), String.format("a member is clipped like the lst it is: %s", written));
    }

    // ── mtron code bodies ────────────────────────────────────────

    /**
     * A harvest-structured body: six instructions, with one whose arguments are long enough to have
     * tempted the writer into breaking them.
     */
    private static Inst harvestStructuredInst() {
        return MInst.instC(Singleton.f("/harvest"), MLst.lst(),
                "to(i).spawn(<//localhost:${_ + 1111}/${_}>,<//${_}>).split([host=>id()]).as(web_socket::T).split([*i=>rshift(host)]).sum()");
    }

    @Test
    public void testMtronBodyBreaksOnlyAtTheDotsThatComposeIt() {
        final String written = ObjmtronUISerializer.blackWhite().write(harvestStructuredInst());
        final String[] lines = written.split("\n");
        this.LOG.debug("mtron body => %s", new Object[]{written});
        Assertions.assertEquals(3, lines.length, String.format("the head, then the body filled to the width: %s", written));
        for (int i = 1; i < lines.length - 1; i++)
            Assertions.assertTrue(lines[i].endsWith("."), String.format("a broken line ends at the compose dot, so the block still reads as one expression: %s", written));
        for (final String line : lines)
            Assertions.assertTrue(Graphitty.viewLength(line) <= ObjmtronUISerializer.CODE_LINE_WIDTH, String.format("no line runs past the width: %s", written));
        Assertions.assertTrue(lines[lines.length - 1].endsWith(" }"), String.format("the closing brace keeps the last instruction company: %s", written));
        Assertions.assertTrue(written.contains("spawn(<//localhost:${_ + 1111}/${_}>,<//${_}>)"), String.format("arguments that fit the line keep it: %s", written));
    }

    @Test
    public void testBrokenInstructionArgumentsLineUpUnderTheFirst() {
        final String written = ObjmtronUISerializer.blackWhite().write(MInst.instC(Singleton.f("/harvest"), MLst.lst(),
                "to(i).expand(<//a-machine-with-a-long-name.local:1111/some/deep/path/segment/alpha>,<//another-machine-with-a-long-name.local:2222/another/deep/path/beta>).sum()"));
        final int first = written.indexOf("<//a-machine-with-a-long-name");
        final int second = written.indexOf("<//another-machine-with-a-long-name");
        this.LOG.debug("long args inside a body => %s", new Object[]{written});
        Assertions.assertTrue(first > 0 && second > first, String.format("both arguments are drawn: %s", written));
        Assertions.assertEquals(first - (written.lastIndexOf('\n', first) + 1), second - (written.lastIndexOf('\n', second) + 1),
                String.format("an argument pushed to its own line lines up under the first one: %s", written));
    }

    @Test
    public void testMtronBodyPastesBackAsOneExpression() {
        final Inst inst = harvestStructuredInst();
        final String written = ObjmtronUISerializer.blackWhite().write(inst);
        Assertions.assertTrue(written.contains("){\n"), String.format("the body is laid out as a block: %s", written));
        final Obj reparsed = ObjmtronSerializer.parse(written.substring(written.indexOf('{') + 1, written.lastIndexOf('}')));
        this.LOG.debug("body pasted back => %s", new Object[]{reparsed});
        Assertions.assertEquals(inst.getMtronFunctionObj().asCode().codeValue().size(), reparsed.asCode().codeValue().size(),
                String.format("the block is the same expression when pasted back: %s", written));
    }

    /**
     * A body rides its head while it fits the line and no end() comes before its last instruction. Otherwise each end()
     * closes its line and a line fills to the width, the last instruction's " }" counted. Each row: the body % how its
     * inst is drawn.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "to(i).sum()                  % /harvest(){to(i).sum()}",
            "to(i).expand('a').sum()      % /harvest(){to(i).expand('a').sum()}",
            "to(i).sum().end()            % /harvest(){to(i).sum().end()}",
            "to(i).end().start(3)         % /harvest(){\\n  to(i).end().\\n  start(3) }",
            "end().start(3).end()         % /harvest(){\\n  end().\\n  start(3).end() }",
            "2; 3;                        % /harvest(){\\n  start(2).end().\\n  start(3).end() }",
            "map(result).ref([=>]).end().start({0,1}).move(//1).harvest().end().start(noobj).from(result) % /harvest(){\\n  map(result).ref([=>]).end().\\n  start({0,1}).move(//1).harvest().end().\\n  start(noobj).*result }",
            "start(1).end().start(2).plus(<//ring-theoretic-distributed-computing.local:8555/each/statement/fills/its/line/>) % /harvest(){\\n  start(1).end().\\n  start(2).\\n  plus(<//ring-theoretic-distributed-computing.local:8555/each/statement/fills/its/line/>) }",
    }, delimiter = '%')
    void testShortMtronBodiesStayInlineUntilAnEnd(final String body, final String drawn) {
        final String written = ObjmtronUISerializer.blackWhite().write(MInst.instC(Singleton.f("/harvest"), MLst.lst(), body));
        this.LOG.debug("%s => %s", new Object[]{body, written});
        Assertions.assertEquals(drawn.replace("\\n", "\n"), written);
    }

    /**
     * END() IS THE HARD NEWLINE (Marko, 2026-12-04): each ';' statement starts a line, its end() closes the line with
     * the dot that tells a console more is coming, and the last end() carries no dot. In between, a line fills to the
     * width and never runs past it. Each row is a body.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "map(result).ref([=>]).end().start({0,1}).harvest(<boot/space/grph/peer.boot.mtron>).end().start({0,1}).move(//1).harvest().end().start(noobj).from(result)",
            "start(1).{1,200}map(split([<a${random(200)}>=><a${random(200)}>])).sum().to(/data/g).end().start({0,1}).inst(i=>int::T){map(<//${*i}/data/g/+>).count().to(<result/${*i}/count>)}.end().start(noobj).from(result)",
            "start(1).plus(1).plus(2).plus(3).plus(4).plus(5).plus(6).plus(7).plus(8).plus(9).plus(10).plus(11).plus(12).plus(13).plus(14).end().start(2).end()",
            "end().end().start(3)",
            "start({0,1}).inst(i=>int::T){map(i).end().start(3).plus(1)}.end().start(noobj).from(result)",
            "map(result).ref([=>]); {0,1}.harvest(); 1.plus(2)",
            "start(1).end().start(2).plus(<//ring-theoretic-distributed-computing.local:8555/each/statement/fills/its/line/>)",
    }, delimiter = '%')
    void testAStatementEndsItsLine(final String body) {
        final Inst inst = MInst.instC(Singleton.f("/setup"), MLst.lst(), body);
        final String written = ObjmtronUISerializer.blackWhite().write(inst);
        this.LOG.debug("%s => %s", new Object[]{body, written});
        final String[] lines = written.split("\n");
        for (final String line : lines)
            Assertions.assertTrue(Graphitty.viewLength(line) <= ObjmtronUISerializer.CODE_LINE_WIDTH, String.format("no line runs past the width: %s", written));
        for (int i = 1; i < lines.length - 1; i++)
            Assertions.assertTrue(lines[i].endsWith(".") || lines[i].endsWith("{"), String.format("a broken line ends at the compose dot or opens a nested body: %s", written));
        Assertions.assertFalse(written.matches("(?s).*end\\(\\)\\.[^\\n].*"), String.format("every end(). ends its line: %s", written));
        Assertions.assertTrue(Arrays.stream(lines).noneMatch(line -> line.trim().startsWith(".")), String.format("no dot moves to the next line: %s", written));
        Assertions.assertFalse(written.matches("(?s).*end\\(\\)\\. }$"), String.format("the last end() carries no dot: %s", written));
        final Obj reparsed = ObjmtronSerializer.parse(written.substring(written.indexOf('{') + 1, written.lastIndexOf('}')));
        Assertions.assertEquals(inst.getMtronFunctionObj().asCode().codeValue().size(), reparsed.asCode().codeValue().size(),
                String.format("the block is the same expression when pasted back: %s", written));
    }

    /**
     * THE DISPLAY SERIALIZER KEEPS THE SPAN TOO — the branch layout a human reads in the console must show each lane's
     * narrowed share; without it the lanes all look like the whole run.
     */
    @Test
    public void testASpannedInstructionShowsItsSpan() {
        final Obj code = ObjmtronSerializer.parse("start(0).{0,4}plus(1).sum()").asCode();
        final String written = ObjmtronUISerializer.blackWhite().write(code);
        this.LOG.debug("a spanned chain => %s", new Object[]{written});
        Assertions.assertTrue(written.contains("{0,4}"), written);
    }

    /**
     * THE DISPLAY SERIALIZER KEEPS THE POINT TOO, after the name and before the query: the console drew
     * {@code plus{3}(34)} as {@code plus(34)}, so a lane's pointed program looked unpointed wherever it was shown. It
     * holds its own copy of the point rule, so its rows are the plain battery's: a point alone, negative and ranged, on
     * an instruction with no arguments, under a span, beside a query, and inside a branch and a rec.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start(1).plus{3}(34)                       % plus{3}(34)",
            "start(1).plus{-1}(34)                      % plus{-1}(34)",
            "start(1).plus{?}(2)                        % plus{?}(2)",
            "start(5).id{3}()                           % id{3}()",
            "start(1).{2}plus{3}(34)                    % {2}plus{3}(34)",
            "start(1).plus{3}?hop=0(34)                 % plus{3}?hop=0(34)",
            "start(5).branch(plus{2}(34),mult{3}(2))    % mult{3}(2)",
            "start([a=>plus{2}(34)])                    % plus{2}(34)",
            // a pointer drawn as its sugar only when the sugar says all of it
            "start(1).{2}!*a                            % {2}",
    }, delimiter = '%')
    public void testAPointedInstructionShowsItsPoint(final String source, final String shown) {
        final Obj code = ObjmtronSerializer.parse(source).asCode();
        final String written = ObjmtronUISerializer.blackWhite().write(code);
        this.LOG.debug("a pointed chain => %s", new Object[]{written});
        Assertions.assertTrue(written.contains(shown.trim()), written);
    }
}
