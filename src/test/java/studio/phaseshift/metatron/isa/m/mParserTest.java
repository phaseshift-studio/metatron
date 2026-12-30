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

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.petitparser.context.Token;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.rewrite.plan.Hop;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mParser.m_bool;
import static studio.phaseshift.metatron.isa.m.parser.mParser.m_bytes;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;


public class mParserTest extends AbstractMetatronTest {

    // ========================================
    // Type Parsing (simple, data-free tests)
    // ========================================

    @Test
    public void testBoolParse() {
        assertEquals(Tokens.BOOL_TID, m_bool().parse("true").<Obj>get().tid());
        assertEquals(bool(true), ObjmtronSerializer.parse("true"));
        assertEquals(bool(false), ObjmtronSerializer.parse("false"));
    }

    @Test
    public void testBytesParse() {
        final String hex = "00abcdef".repeat(4096);
        assertArrayEquals(HexFormat.of().parseHex(hex), mParser.parseValue("0x" + hex).asBytes().jvm().array());
        assertEquals(Tokens.BYTES_TID, m_bytes().parse("0xabc123").<Bytes>get().tid());
        assertArrayEquals(HexFormat.of().parseHex("abc123"), m_bytes().parse("0xabc123").<Bytes>get().jvm().array());
    }

    @Test
    public void testIntParse() {
        assertEquals(jnt(1234), ObjmtronSerializer.parse("1234 "));
        Obj t = jnt(1);
        assertEquals(t, ObjmtronSerializer.parse("1 "));
        assertEquals(objs(List.of(jnt(1), jnt(5))), t.append(jnt(5)));
        assertEquals(objs(List.of(jnt(1), jnt(4))), t.append(jnt(4)));
        assertEquals(objs(List.of(jnt(1), jnt(3), jnt(4), jnt(5))),
                     t.append(jnt(3)).append(jnt(4)).append(jnt(5)));
        assertEquals(objs(List.of(jnt(1), jnt(3), jnt(4), jnt(5))),
                     t.append(jnt(3)).append(jnt(4)).append(jnt(5)));
    }

    @Test
    public void testTParse() {
        assertEquals(uri("T"), ObjmtronSerializer.parse("T"));
        assertEquals(uri("T"), ObjmtronSerializer.parse("<T>"));
        assertEquals(uri("TEST"), ObjmtronSerializer.parse("TEST"));
        assertEquals(uri("TEST"), ObjmtronSerializer.parse("<TEST>"));
    }

    @Test
    public void testRealParse() {
        assertEquals(real(1234.23), ObjmtronSerializer.parse("1234.23"));
    }

    // ========================================
    // Bracketed type references and typed literals
    // ========================================

    /**
     * A TYPE REFERENCE IS A NAME PLUS AT MOST ONE BRACKET, AND THE '::' AFTER IT ALWAYS STARTS THE LITERAL. A bracket
     * on a type name is its TYPE-ARGUMENT list ({@code person[role]} instantiates {@code person}), so the literal
     * that follows {@code ::} keeps its own bracket and the two are never read as one nested poly.
     * <p>
     * Resolving such a reference is where this used to die. {@code T(person[role])} asked the registry, the read
     * answered nothing (the declaration is registered under its NAME, without the bracket), the fallback built the
     * name's label, and asking that label for its base type began the very same resolution again — unbounded, so the
     * stack overflowed and mParser's guard reported "infinite recursion in the parser — possible left recursion" for
     * a grammar that was never recursive. These rows assert the reading, with or without a declaration behind the name.
     */
    @Training.SkipTraining(reason = "asserts only that the source PARSES (assertFalse(parsed.isFail())); the second column is a prose description, not a value the source yields")
    @ParameterizedTest
    @CsvSource(value = {
            "person[role]::[name=>'marko',age=>29,role=>ninja::[name=>'dark_assassin',weapon=>bulldozer]] % a bracketed reference, then a typed literal",
            "person[role]::[name=>'marko',age=>29]@marko   % ...and one with a vid",
            "person[role]::T                               % the reference alone is a type",
            "person::[name=>'marko',age=>29]                % the bare reference, the control",
            "lst[int,int]::[1,2]                            % a base type still takes its arguments",
            "+[c=>3]                                        % plus on a rec is a VALUE",
            "+[a=>+2]                                       % ...and so is a nested one",
    }, delimiter = '%', quoteCharacter = '~')
    void testBracketedTypeReferenceThenTypedLiteral(final String code, final String desc) {
        final Obj parsed = mParser.parse(code);
        assertFalse(parsed.isFail(), () -> desc + ": must parse, got: " + parsed);
    }

    /**
     * The bracket belongs to the REFERENCE, not to the literal: the object is a rec typed {@code person[role]}, and
     * the literal's own bracket opens the value — the exact expression the live console reported as recursive.
     */
    @Test
    void testBracketedTypeReferenceKeepsItsArgumentsAndTheLiteralOpensTheValue() {
        final Obj parsed = mParser.parse("person[role]::[name=>'marko',age=>29,role=>ninja::[name=>'dark_assassin',weapon=>bulldozer]]");
        assertFalse(parsed.isFail(), () -> "the typed literal must parse, got: " + parsed);
        assertTrue(parsed.isRec(), () -> "the literal is the value, got: " + parsed);
        assertEquals(f("person[role]"), parsed.tid(), () -> "the reference keeps its ONE bracket: " + parsed);
        assertNull(parsed.vid(), () -> "no vid was written: " + parsed);
        assertEquals(3, parsed.recValue().size(), () -> "name, age and role are the literal's entries: " + parsed);
        final Obj role = parsed.recValue().get(uri("role"));
        assertNotNull(role, () -> "role is an entry: " + parsed);
        assertEquals(f("ninja"), role.tid(), () -> "the nested literal is typed by its own reference: " + role);
        // NOTHING ABOVE RELAXED THE POLY RULE: a poly that reads a KEYED MAP is still a category error
        final Obj keyedMap = mParser.parse("rec[a=>1]");
        assertTrue(keyedMap.isFail(), () -> "rec[a=>1] must stay a category error, got: " + keyedMap);
    }

    /**
     * WITH A DECLARATION BEHIND THE NAME, the reference resolves TO THAT DECLARATION instantiated by its bracket, not
     * to a bare label: the lookup asks for the name (a bracket is an argument list, never part of an address) and the
     * request's arguments are substituted into the declaration's parameter list.
     */
    @Training.SkipTraining(reason = "asserts the PARSE STRUCTURE of a declared reference (its vid, tid and predicate), not a value the source evaluates to")
    @ParameterizedTest
    @TestData(value = {"wanderer -> rec[leg]::T[?[name=>str::T,age=>int::T]]@wanderer"})
    @CsvSource(value = {
            "wanderer[leg]::T                          % itsvid",
            "wanderer[leg]::[name=>'musashi',age=>35]  % literal",
    }, delimiter = '%')
    void testBracketedTypeReferenceResolvesTheDeclaration(final String code, final String kind) {
        final Obj parsed = mParser.parse(code);
        assertFalse(parsed.isFail(), () -> kind + ": must parse, got: " + parsed);
        if ("itsvid".equals(kind)) {
            assertEquals(f("wanderer[leg]"), parsed.vid(), () -> "the instantiation carries the requested arguments");
            assertTrue(parsed.asType().hasPredicate(), () -> "the DECLARATION answers, not a label: " + parsed);
            assertFalse(parsed.asType().isEphemeral(), () -> "a declared name is not a label: " + parsed);
        } else
            assertEquals(f("wanderer[leg]"), parsed.tid(), () -> "the literal keeps the reference's arguments");
    }

    // ========================================
    // String Parsing (Parameterized)
    // ========================================

    @ParameterizedTest
    @CsvSource(value = {
            "'abc'                                                          % 'abc'",
            "'aBc35 4e6'                                                    % 'aBc35 4e6'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testStrParse(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A BODY IS A SOURCE: an instruction body reads its ';' statements as a frame does, so a statement after a ';' may
     * start with a value. The body stays one chain: ';' is end(), and each statement after it starts afresh, as at the top.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.inst(){ 2; {7}.plus(1) }                       % 8",
            "1.inst(){ plus(1); 7 }                           % 7",
            "1.inst(){ plus(1);    'a;b'.plus('c') }          % 'a;bc'",
            "1.inst(){ 2; [-- the seed is fresh --] 3 }       % 3",
            "1.inst(){ 2; 3.inst(){ 4; 5 } }                  % 5",
            "1.inst(){ 2; 3; 4.plus(1) }                      % 5",
            "1.inst(){ plus(1) }                              % 2",
            "1.inst(){ plus(1) 7 }                            % <ERROR>",
            "1.inst(){ 2; 3 4 }                               % <ERROR>",
            "1.inst(){ 2;; 3 }                                % 3",
            "1.inst(){ 2; 3.plus( }                           % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    void testAnInstBodyReadsStatements(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The block form a source defines its instructions with (docs/articles/data/grph_build.mtron): parsed, never run.
     * Each row: the source % whether it parses.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "|inst(){ xr -> [=>]; {0,1}.plus(1) }             % true",
            "|inst(){ 2; 3; }                                 % true",
            "|inst(){ 2;; {3}.plus(1); *xr }                  % true",
            "|inst(){ 2; 3 4 }                                % false",
            "|inst(){ 2; {0,1 }                               % false",
    }, delimiter = '%')
    void testAnInstBlockParsesItsStatements(final String code, final boolean parses) {
        checkEquality(LOG, bool(parses), bool(!mParser.parse(code).isFail()), true);
    }

    @Test
    void testAMultiLineInstBodyReadsStatements() {
        final String source = """
                1.inst() {
                  2;
                  {0,1}.plus(1).sum();
                  [-- a comment between statements --]
                  'a;b'.plus('c')
                }""";
        checkEquality(LOG, Machine.evaluate("'a;bc'"), Machine.evaluate(source), true);
    }

    // ========================================
    // String Escape Sequences (Parameterized)
    // ========================================

    @ParameterizedTest
    @CsvSource(value = {
            // Escaped dot — both chars preserved
            "'\\.'                                                          % '\\.'",
            // Escaped backslash — both chars preserved
            "'\\\\'                                                         % '\\\\'",
            // Escaped single quote inside single-quoted string
            "'\\''                                                          % '\\''",
            // Escaped double quote inside single-quoted string
            "'\\\"'                                                         % '\\\"'",
            // Multiple escapes: escaped backslash + escaped dot
            "'\\\\\\.'                                                      % '\\\\\\.'",
            // Escape in the middle of normal text
            "'hello\\.world'                                                % 'hello\\.world'",
            // Backslash-n — literal, not a newline
            "'\\n'                                                          % '\\n'",
            // Backslash-t — literal, not a tab
            "'\\t'                                                          % '\\t'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testStrEscapeSequences(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    // ========================================
    // String Escape Edge Cases (Parameterized)
    // ========================================

    @ParameterizedTest
    @CsvSource(value = {
            // Consecutive escape sequences
            "'\\.\\!'                                                       % '\\.\\!'",
            // Only escape sequences, no normal characters
            "'\\.\\@\\#'                                                    % '\\.\\@\\#'",
            // Leading and trailing escape sequences
            "'\\.abc\\$'                                                    % '\\.abc\\$'",
            // Escaped backslash at start
            "'\\\\abc'                                                      % '\\\\abc'",
            // Mixed path-like escapes
            "'path\\\\to\\\\file'                                           % 'path\\\\to\\\\file'",
            // Escaped single quotes in text
            "'it\\'s working'                                               % 'it\\'s working'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testStrEscapeEdgeCases(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    // ========================================
    // String Escape Round-Trip (loop-based)
    // ========================================

    @Test
    public void testStrEscapeRoundTrip() {
        final String[] inputs = {
                "'\\.'",
                "'\\\\'",
                "'\\''",
                "'\\\\\\.'",
                "'hello\\.world'",
                "'\\n'",
                "'a\\bb\\cc\\dd'"
        };
        for (final String input : inputs) {
            final Obj firstParse = ObjmtronSerializer.parse(input);
            final String serialized = ObjmtronSerializer.single().write(firstParse);
            final Obj secondParse = ObjmtronSerializer.parse(serialized);
            assertEquals((Object) firstParse.jvm(), secondParse.jvm(),
                         "Round-trip failed for input: " + input + " → serialized: " + serialized);
        }
    }

    // ========================================
    // Comments (Parameterized)
    // ========================================

    @ParameterizedTest
    @CsvSource(value = {
            // ; sugar path through operator chain
            "1+2;map(4)                                                     % start(1).plus(2).end().map(4)",
    }, delimiter = '%', quoteCharacter = '~')
    public void testCommentParse(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    // Comment tests that don't fit in CSV (brackets, multi-line)
    @Training.SkipTraining(reason = "the rows are quoted with the CSV '~' quote character, which the extractor does not strip, so the rendered source keeps its ~ wrappers and does not parse; the method also asserts comment-grammar parse forms rather than values")
    @ParameterizedTest
    @CsvSource(value = {
            // ; sugar path through operator chain
            "[-- a comment --]                                                     % noobj",
            "[== a comment ==]                                                     % noobj",
            "[== a comment ==]1+2                                                  % 1.plus(2)",
            "1+[== a comment ==]2                                                  % 1.plus(2)",
            "1[== a comment ==]+[--more--]2                                        % 1.plus(2)",
            "~[-- a comment --]\n\n~                                               % noobj",
            "~[-- a comment \n\n --]\n1+2\n~                                       % <ERROR>",
            "~[== a comment \n\n ==]\n1+2\n~                                       % 1.plus(2)",
            "~[== [-- a comment --] \n\n ==]\n1+2\n~                               % 1.plus(2)",
            "~[== [-- a; comment; --] \n\n ==]\n;map(2)\n~                         % map(2)",
            "~[== [-- a; comment; --]\r\n\r\n \n\n ==]\n;map(2)\n~                 % map(2)",
            "~[----]~                                                              % noobj",
            "~[====]~                                                              % noobj",
            // [-- closed by EOL (no --]), not by --]
            "~[-- just to eol\n1+2~                                                % 1.plus(2)",
            // [-- with --] appearing twice — non-greedy stops at first
            "~[-- a -- b --]c--]~                                                  % <ERROR>",
            // [== containing bare [-- that closes at EOL mid-block
            "~[== line1 [-- inline\nline3 ==]\n1+2~                                % 1.plus(2)",
            // Stray --] / ==] without opener — should parse as expression? error?
            "~--]~                                                                 % <ERROR>",
            "~==]~                                                                 % <ERROR>",

    }, delimiter = '%', quoteCharacter = '~')
    public void testCommentParseEdgeCases(final String lhs, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, lhs, expected);
    }

    // ========================================
    // Comments Inside String Literals
    // ========================================

    @Test
    public void testStripCommentsIsQuoteAware() {
        // Comments outside string literals are still stripped...
        assertEquals("x => 1", mParser.stripComments("x => 1[-- drop --]"));
        assertEquals("x => 1", mParser.stripComments("x => 1[== drop ==]"));
        // ...but comment markers inside string literals survive.
        assertEquals("\"a [-- keep --] b\"", mParser.stripComments("\"a [-- keep --] b\""));
        assertEquals("'a [== keep ==] b'", mParser.stripComments("'a [== keep ==] b'"));
        assertEquals("\"\"\"a [-- keep --] b\"\"\"", mParser.stripComments("\"\"\"a [-- keep --] b\"\"\""));
        // The scratch project tree annotation the parser previously corrupted.
        assertEquals("\"\"\"SKILL.md [-- current file --]\"\"\"",
                     mParser.stripComments("\"\"\"SKILL.md [-- current file --]\"\"\""));
    }

    @Test
    public void testStringWithCommentMarkersSurvivesParse() {
        final Obj str = mParser.parse("\"\"\"SKILL.md [-- current file --]\"\"\"");
        assertTrue(str.isStr());
        assertEquals("SKILL.md [-- current file --]", str.jvm());
    }

    // ========================================
    // Semicolon Behavior (Parameterized)
    // ========================================

    /**
     * Each row: a source % what it evaluates to as one program % the statements {@link mParser#endParser()} reads from
     * its text, each at its line. A ';' ends a statement only outside a comment, a str, a bracketed uri and any
     * parentheses, brackets or braces, and an operator is read from the left, as the grammar reads its sugar, so its
     * '<' opens no uri. ({@code \n} in a row is a line break.)
     */
    @ParameterizedTest
    @CsvSource(value = {
            // ';' is sugar for an end() INST, so it appears in the parsed program
            "1+2;map(4)                    % start(1).plus(2).end().map(4) % [1:1+2, 1:map(4)]",
            // ... and inside a string it is just text
            "'\\.'                         % '\\.'                         % [1:'\\.']",
            "'a;b'                         % 'a;b'                         % [1:'a;b']",
            "\"a;b\";2                     % 2                             % [1:\"a;b\", 1:2]",
            "\"\"\"a;b\"\"\";2             % 2                             % [1:\"\"\"a;b\"\"\", 1:2]",
            "\"\"\"a\"b;c\"\"\";2          % 2                             % [1:\"\"\"a\"b;c\"\"\", 1:2]",
            "\"a\\\";b\";2                 % 2                             % [1:\"a\\\";b\", 1:2]",
            // ... an empty str opens nothing (the drstynx boot's body => "" once hid the statement after it)
            "[body=>\"\"];2                % 2                             % [1:[body=>\"\"], 1:2]",
            // ... and a str that never closes keeps every ';' after it: a fourth quote after a """ str opens one
            "'a;b                          % <ERROR>                       % [1:'a;b]",
            "\"\"\"a\"\"\"\";2             % <ERROR>                       % [1:\"\"\"a\"\"\"\";2]",
            "'''a;b''';2                   % <ERROR>                       % [1:'''a;b''', 1:2]",
            // ... inside a bracketed uri it is the uri's, and so is an apostrophe
            "<a;b>;2                       % 2                             % [1:<a;b>, 1:2]",
            "<it's>;2                      % 2                             % [1:<it's>, 1:2]",
            // ... inside a body it ends the body's statement, and inside a comment it is the comment's
            "1.inst(){2;3};4               % 4                             % [1:1.inst(){2;3}, 1:4]",
            "1;[-- x] y;z --]2;3           % 3                             % [1:1, 1:2, 1:3]",
            "1;\\n[== c;d ==]\\n2          % 2                             % [1:1, 3:2]",
            // ... and an open bracket holds every ';' after it
            "1;[a=>1;2;3                   % <ERROR>                       % [1:1, 1:[a=>1;2;3]",
            // an operator's '<' opens no uri, though a '>' follows it on its line
            "5?<6;[a=>1]>>a                % 1                             % [1:5?<6, 1:[a=>1]>>a]",
            "5-<[a=>_];[a=>1]>>a           % 1                             % [1:5-<[a=>_], 1:[a=>1]>>a]",
            "</a/b><<1;[a=>1]>>a           % 1                             % [1:</a/b><<1, 1:[a=>1]>>a]",
            "|inst?int<=int(){1;2};[a=>1]>>a % 1                           % [1:|inst?int<=int(){1;2}, 1:[a=>1]>>a]",
            "[1,2]>=<plus(1);[a=>1]>>a     % 1                             % [1:[1,2]>=<plus(1), 1:[a=>1]>>a]",
            // ... and a '<' right after an operator opens one, as the grammar reads the operator first
            "5?>=<a;b>;2                   % 2                             % [1:5?>=<a;b>, 1:2]",
            "5??<a;b>;2                    % 2                             % [1:5??<a;b>, 1:2]",
            "{1,2}>-<a;b>;2                % 2                             % [1:{1,2}>-<a;b>, 1:2]",
            "5-<<a;b>;2                    % 2                             % [1:5-<<a;b>, 1:2]",
            "[a=>1]>>=<a;b>;2              % 2                             % [1:[a=>1]>>=<a;b>, 1:2]",
            // the brace before a ';' is its statement's value: {1,2} is a stream, never the span of the end() the ';'
            // stands for, which once read it as the coefficient {1,2} and lost the write
            "sb_a -> {1,2}; *sb_a          % {1,2}                         % [1:sb_a -> {1,2}, 1:*sb_a]",
            "sb_b -> {1,2}; sb_b/b -> 3; *sb_b/b % 3                       % [1:sb_b -> {1,2}, 1:sb_b/b -> 3, 1:*sb_b/b]",
            // ... a one-number brace was a coefficient body too, and a brace that is none never was taken
            "sb_c -> {2}; *sb_c            % 2                             % [1:sb_c -> {2}, 1:*sb_c]",
            "sb_d -> {1,2,3}; *sb_d        % {1,2,3}                       % [1:sb_d -> {1,2,3}, 1:*sb_d]",
            // ... and a brace after a value is the value's span, a range one too (Marko, 2026-12-28)
            "sb_e -> 3{1,2}; *sb_e         % 3{1,2}                        % [1:sb_e -> 3{1,2}, 1:*sb_e]",
            // an empty statement is none
            "1;;2                          % 2                             % [1:1, 1:2]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testSemicolonBehavior(final String code, final String expected, final String statements) {
        final String source = code.replace("\\n", "\n");
        checkCodeParseApply(LOG, source, expected);
        assertEquals(statements, mParser.endParser().parse(source).<List<Token>>get().stream()
                .map(statement -> statement.getLine() + ":" + statement.getInput()).toList().toString());
    }

    /**
     * Surface forms that must parse to exactly the same Obj — the rewrites the grammar performs for
     * the author. A bare value in a chain becomes a map of it; a statement boundary is start/end
     * around the chains; a comment is invisible; a literal keeps its dot.
     */
    @Training.SkipTraining(reason = "asserts that two sources PARSE to the same Obj (a rewrite equivalence), not that the left one evaluates to the right one — evaluating the left source is exactly where the rows diverge")
    @ParameterizedTest
    @CsvSource(value = {
            "1.plus(2).445                   % 1.plus(2).map(445)",
            "1.plus(2).9                     % 1.plus(2).map(9)",
            "1.plus(2).5.plus(3)             % 1.plus(2).map(5).plus(3)",
            "a.x(); y()                      % a.x().end().y()",
            "a.x(); 42                       % a.x().end().start(42)",
            "1.plus(2).plus(5); 244.plus(30) % start(1).plus(2).plus(5).end().start(244).plus(30)",
            "1;                              % start(1).end()",
            ";1                              % end().start(1)",
            // a ';' takes no span: the brace before it is the value its statement ends with, as before a written end()
            "x -> {1,2} ; *x                 % x -> {1,2}.end().*x",
            "[-- a note --] 1 + 2            % 1 + 2",
            "1 [-- a note --] + 2            % 1 + 2",
            "1 + 2 [== a note ==]            % 1 + 2",
            "plus(1, [-- a note --] 2)       % plus(1,2)",
            "1.plus(2).{plus(4),plus(10)}.mult(2) % 1.plus(2).branch(plus(4),plus(10)).mult(2)",
            "1.plus(2).{plus(4),plus(10),plus(20)} % 1.plus(2).branch(plus(4),plus(10),plus(20))",
            "1.plus(2).{plus(4)}             % 1.plus(2).branch(plus(4))",
            "1.plus(2).{7,3}                 % 1.plus(2).branch(7,3)",
            // one dot is enough before a brace (Marko, 2026-11-10): 1.{a,b} is 1..{a,b}, a span on an instruction after a
            // value keeps its dot, and a span on a brace is a span on the branch, a run of the branch
            "1.{plus(4),plus(10)}            % 1..{plus(4),plus(10)}",
            "1.{plus(4),plus(10)}            % 1.branch(plus(4),plus(10))",
            "1.{7,3}                         % 1.branch(7,3)",
            // a span stays on its instruction (Marko, 2026-11-15): an exact span is the closed range of one length, and
            // a zero span is id() (Marko, 2026-11-16), f to the zero, alone, at the head, in a branch, its point kept
            // (Marko, 2026-11-17: {0}f{c} is c·f⁰)
            "1.{2}plus(1)                    % 1.{2,2}plus(1)",
            "1.{0}plus(1).plus(2)            % 1.id().plus(2)",
            "1.{0}plus{3}(1)                 % 1.id{3}()",
            "1.{0}plus{0}(1)                 % 1.id{0}()",
            "{0}plus(1)                      % id()",
            "{0}plus(9).plus(1)              % id().plus(1)",
            "1.branch({0}plus(1),plus(2))    % 1.branch(id(),plus(2))",
            // AN INSTRUCTION'S SPAN IS LAID ALONG CODE (Marko, 2026-12-03), on a lst and an argument list too: a zero
            // span is id() wherever it is written, its point kept, where it once laid no slot (Marko, 2026-11-20)
            "[{0}plus(1),plus(2)]            % [id(),plus(2)]",
            "[1,{0}plus(1),2]                % [1,id(),2]",
            "[{0}id()]                       % [id()]",
            "[{0}plus{3}(1)]                 % [id{3}()]",
            "1.map({0}plus(1))               % 1.map(id())",
            "[{2}plus(1)]                    % [{2,2}plus(1)]",
            "1.{2}{plus(34),plus(34),plus(34)} % 1.{2}branch(plus(34),plus(34),plus(34))",
            "1..{2}{plus(34),plus(34),plus(34)} % 1.{2}branch(plus(34),plus(34),plus(34))",
            "1.plus(1).{2}{plus(1),mult(2)}  % 1.plus(1).{2}branch(plus(1),mult(2))",
            "1.{?}{plus(1),mult(2)}          % 1.{?}branch(plus(1),mult(2))",
            // a deref's leading coefficient is its span, as a named instruction's is (Marko, 2026-11-10: read left to
            // right, greedy until a syntax error), never the point of a bare uri *a
            "*a                              % from(a)",
            "*<a>                            % from(a)",
            "2 * 3                           % 2.mult(3)",
            "1.?int::T                       % 1.isa(int::T)",
            "{2}*a                           % {2}from(a)",
            "{2}*a                           % {2,2}from(a)",
            "{3}*/x/y                        % {3}from(/x/y)",
            "1.{2}*a                         % 1.{2}from(a)",
            "1.{2}*a.plus(1)                 % 1.{2}from(a).plus(1)",
            "{2}!*a                          % {2}auto_from(a)",
            "{0}*a                           % {0}from(a)",
            // a prefix sugar's leading coefficient is its span, as a named instruction's is (Marko, 2026-11-19): {0,3}>>a
            // is {0,3}rshift(a); the dot writes the branch the sugar follows ({0,3}.>>a is branch.rshift)
            "{0,3}>>a                         % {0,3}rshift(a)",
            "{0,3}>>                          % {0,3}rshift()",
            "1.{0,3}>>a                       % 1.{0,3}rshift(a)",
            "1.{0,3}>>a.plus(1)               % 1.{0,3}rshift(a).plus(1)",
            "{0,3}.>>a                        % {0,3}.rshift(a)",
            "{0,3}<<a                         % {0,3}lshift(a)",
            // ... but a brace between a value and the instruction after it is the value's span, read left to right, a
            // range as an exact one (Marko, 2026-12-28: 3{1,2} is the int 3 with the span {1,2}): the instruction's own
            // span takes a dot, 1.{2,3}plus(1)
            "1{2}plus(1)                      % 1{2}.plus(1)",
            "1{2,3}plus(1)                    % 1{2,3}.plus(1)",
            "1 {2,3}plus(1)                   % 1{2,3}.plus(1)",
            "5{0,3}>>a                        % 5{0,3}.>>a",
            "2{?}?>1                          % 2{?}.?>1",
            // ... while a negative brace is no span of a value (it takes none), so it stays the instruction's
            "3{-1}plus(1)                     % 3.{-1}plus(1)",
            // A PREFIX SUGAR'S PARENS GROUP ITS WHOLE ARGUMENT (Marko, 2026-12-12): a value head and the chain
            // after it are one argument, as an instruction call reads it; bare, the sugar still takes the one obj
            // and the chain after it is the caller's — a/b/d/c.<<c/d.conv() is lshift(c/d).conv()
            "a/b/d/c.<<(c/d.conv()).conv()    % a/b/d/c.lshift(c/d.conv()).conv()",
            "a/b/d/c.<<(c/d.conv())           % a/b/d/c.lshift(c/d.conv())",
            "a/b/d/c.<<c/d.conv()             % a/b/d/c.lshift(c/d).conv()",
            "x.<<((c/d).conv())               % x.lshift((c/d).conv())",
            "x.>>(c.plus(1))                  % x.rshift(c.plus(1))",
            "x.<<(plus(1).plus(2))            % x.lshift(plus(1).plus(2))",
            "{2}->a                           % {2}ref(a)",
            "{2}@a                            % {2}at(a)",
            // a value is {point}value{span} (Marko, 2026-11-10): a span of one is no span (testValueSpans has the rest)
            "2{1}                            % 2",
            // an argument list lays a value's span (testAnArgumentListLaysAValuesSpan has the rest; a branch's terms are
            // a sum, no axis, and keep it)
            "1.xxx(2{2})                     % 1.xxx(2,2)",
            "1.xxx(mult(2{2}),3{2})          % 1.xxx(mult(2,2),3,3)",
    }, delimiter = '%')
    void testParsesToTheSameObjAs(final String code, final String equivalent) {
        checkEquality(LOG, mParser.parse(code), mParser.parse(equivalent), true);
    }

    /**
     * A value is {point}value{span} (Marko, 2026-11-10), and its span stays on the value's tid, curled up, until a space
     * gives it an axis (Marko, 2026-11-11): {3}5{3} is one int with span 3 and point 3 that counts 9, not the lst of its
     * copies. The tid is checked, not the value alone: an evaluation that folded the span into the point would still
     * count 9, so only the span itself tells a kept span from a folded one, read, evaluated, and stored and read back.
     * A ranged span is a range coefficient on the span (Marko, 2026-12-28), kept the same way. Each row: the value % its
     * base type % its span % its point % its count, each coefficient as a brace's body.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "2{3}            % /m/int   % 3   % 1 % 3",
            "{2}2{3}         % /m/int   % 3   % 2 % 6",
            "{3}5{3}         % /m/int   % 3   % 3 % 9",
            "{3}5            % /m/int   % 1   % 3 % 3",
            "2{1}            % /m/int   % 1   % 1 % 1",
            "2.5{2}          % /m/real  % 2   % 1 % 2",
            "true{2}         % /m/bool  % 2   % 1 % 2",
            "\"abc\"{2}      % /m/str   % 2   % 1 % 2",
            "0x0102{2}       % /m/bytes % 2   % 1 % 2",
            "2{2,3}          % /m/int   % 2,3 % 1 % 2,3",
            "{3}5{2,3}       % /m/int   % 2,3 % 3 % 6,9",
            "2{?}            % /m/int   % ?   % 1 % ?",
            "2{*}            % /m/int   % *   % 1 % *",
            "2.5{1,2}        % /m/real  % 1,2 % 1 % 1,2",
    }, delimiter = '%')
    void testValueSpans(final String code, final String type, final String span, final String point, final String count) {
        final Obj value = mParser.m_obj().parse(code).<Obj>get();
        assertEquals(f(type), value.tid().s(cInt.ONE()).p(cInt.ONE()), code + ": a spanned value keeps its base type");
        assertEquals(cInt.of(span), value.tid().s(), code + ": the span is on the value's tid");
        assertEquals(cInt.of(point), value.tid().p(), code + ": the point is on the value's tid");
        assertEquals(cInt.of(count), value.c(), code + ": the value counts its span times its point");
        assertEquals(value.tid(), ObjmtronSerializer.eval(code).tid(), code + ": evaluating it keeps its span and point");
        // stored through the one access point every write takes (Machine.write), read back through the one every read takes
        Machine.write(f("value_span"), value);
        assertEquals(value.tid(), Machine.read(f("value_span")).tid(), code + ": a space stores it as written and gives it back as written");
    }

    /**
     * AN ARGUMENT LIST IS A LST (Marko, 2026-11-17: {@code 1.xxx(2{2})} is {@code 1.xxx(2,2)}; 2026-11-18: types too),
     * so the parser lays a token's span along it as along a lst literal, while an instruction's span is its own, laid
     * along code (Marko, 2026-12-03: {@code 1.xxx({2}plus(1))} keeps one argument): an index for each step of the span,
     * each holding the obj without its span, and none at all for a zero span. A point is a point coefficient at its one index and
     * stays there, and a range cannot lay, so it stays a run (a declared var-arg). A sugar's arguments are the call's,
     * so they lay too ({@code 1?{2}int::T} is {@code 1.isa(int::T,int::T)}). Three instructions keep the span: the
     * arguments of {@code start} are the stream it starts and those of {@code branch} the terms of its sum, and a stream
     * has no axis to lay it along, and the argument of {@code ref} (the {@code ->} sugar) is the value it writes, stored
     * as written. The first argument's tid is checked, since a laid span and a kept one are told apart only there, as
     * in {@link #testValueSpans}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.xxx(2{2})                     % 2 % 2",
            "1.xxx('a'{2},3)                 % 3 % \"a\"",
            "1.xxx(2{0},3)                   % 1 % 3",
            "1.xxx({2}2{3})                  % 3 % {2}2",
            "1.xxx({2}2)                     % 1 % {2}2",
            "1.{2}plus(3{2})                 % 2 % 3",
            "1.xxx(int{2}::T,{2}int::T)      % 3 % int{2}::T",
            "1.xxx({2}int::T)                % 2 % int::T",
            "1.xxx({0}int::T,3)              % 1 % 3",
            "1.xxx({2}plus(1))               % 1 % {2}plus(1)",
            "1.xxx({*}int::T)                % 1 % {*}int::T",
            "1.xxx(2{1,2})                   % 1 % 2{1,2}",
            "1?{2}int::T                     % 2 % int::T",
            "1.branch(2{2})                  % 1 % 2{2}",
            "1.branch({2}plus(1),3)          % 2 % {2}plus(1)",
            "start(2{3})                     % 1 % 2{3}",
            "x -> 2{3}                       % 1 % 2{3}",
            "x -> {2}int::T                  % 1 % {2}int::T",
            "x?typeq -> {3}int::T            % 1 % {3}int::T",
    }, delimiter = '%')
    void testAnArgumentListLaysAValuesSpan(final String code, final int arity, final String first) {
        final Inst inst = mParser.parse(code).asCall().insts().getLast();
        final Obj expected = mParser.m_obj().parse(first).<Obj>get();
        assertEquals(arity, inst.args().lstValue().size(), code + ": an index for each step of a value's span");
        assertEquals(expected.tid(), inst.arg(0).tid(), code + ": the first index holds the value, its span laid and its point kept");
        checkEquality(LOG, expected, inst.arg(0), true);
    }

    /**
     * What an expression is worth. apply() is one program; eval() runs the statements of a source
     * in turn, which is the only difference between the last two columns.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1                                        % 1",
            "1.plus(2)                                % 3",
            "1.plus(2).plus(3).plus(4)                % 10",
            "100.minus(1)                             % 99",
            "1.plus(2).445                            % 445",
            "1.plus(2).445.plus(4)                    % 449",
            "1.plus(2).9                              % 9",
            "1.plus(2).5.plus(3)                      % 8",
            "1.plus(2).plus(5); 244.plus(30)          % 274",
            "1.plus(2).plus(5).to(x); 244.plus(*x)    % 252",
            "1.plus(2).{plus(4),plus(10)}             % {7,13}",
            "1.plus(2).{plus(4),plus(10),plus(20)}    % {7,13,23}",
            "1.plus(2).{plus(4)}                      % 7",
            "1.plus(2).{7,3}                          % {7,3}",
            "{1,2,3,4}.map(+2)                        % {3,4,5,6}",
            "1.445                                    % 1.445",
            "1.5                                      % 1.5",
            // a value's span stays on it, curled up (Marko, 2026-11-11): it counts its span times its point, and a
            // zero span is no copy at all. A ranged span is a range coefficient on the span (Marko, 2026-12-28), curled
            // too, while a negative one does not parse: a value takes no negative span as a final value
            "2{3}.count()                             % 3",
            "{3}5{3}.count()                          % 9",
            "{3}5{3}.sum()                            % 45",
            // ... and a map keeps it, the typer's dom check on (this VM) as off (boot.mtron): the step runs on one copy and
            // the answer takes back the value's span and point; an inst's point multiplies the point, never the span
            "{3}5{3}.plus(1)                          % {3}6{3}",
            "{3}5{3}.plus(1).plus(1)                  % {3}7{3}",
            "5{3}.plus(1)                             % 6{3}",
            "{3}5.plus(1)                             % {3}6",
            "{3}5{3}.plus{2}(1)                       % {6}6{3}",
            "{3}5{3}.neg()                            % {3}-5{3}",
            "{3}5{3}.plus(1).count()                  % 9",
            "{3}5{3}.plus(1).sum()                    % 54",
            "2{0}                                     % noobj",
            "2{-1}                                    % <ERROR>",
            "2{1,}                                    % 2{+}",
            "2{??}                                    % <ERROR>",
            "2{,3}                                    % <ERROR>",
            "2{2,3}.plus(1)                           % 3{2,3}",
            // ... but a quoted uri's span is its power (Marko, 2026-11-24), so it reads a range, the sum of its powers
            // (Marko, 2026-12-15), the zeroth the unit <>, while an open range has no finite sum and is refused, but on
            // the hole, whose every power but the unit is the hole
            "<left>{3}                                % left/left/left",
            "<left>{3,5}                              % <left/left/left{,/left,/left/left}>",
            "<left>{3,5}.-<                           % {left/left/left,left/left/left/left,left/left/left/left/left}",
            "<{left,right}>{2}.-<                     % {left/left,left/right,right/left,right/right}",
            "<{left,right}>{1,2}.-<.count()           % 6",
            "<left>{0,1}                              % <{,left}>",
            "<a/b>{-1,1}                              % <{,a/b,b/a}>",
            "<left>{+}                                % <ERROR>",
            "<left>{3,}                               % <ERROR>",
            "<left>{5,3}                              % <ERROR>",
            // a span is a run, computed when it applies (Marko, 2026-11-10): 1.{2,3}plus(1) runs as its unrolls,
            // plus(1).plus(1) and plus(1).plus(1).plus(1), which merge at noobj; the zero-step run is the lhs, each kept
            // run takes the point once (Marko, 2026-11-17), and a monad's multiplicity counts once, never once a step
            "1.{2,3}plus(1)                           % {3,4}",
            "1.branch(plus(1).plus(1),plus(1).plus(1).plus(1)) % {3,4}",
            "1.{?}plus(1)                             % {1,2}",
            "1.{?}neg()                               % {1,-1}",
            "1.{0,2}neg()                             % {{2}1,-1}",
            "1.{2,3}plus{3}(1)                        % {{3}3,{3}4}",
            "1.{0,2}plus(1).mult(10)                  % {10,20,30}",
            "1.{2,3}plus(1).count()                   % 2",
            "{1,1}.{2,3}plus(1)                       % {{2}3,{2}4}",
            "{2}1.{2,3}plus{3}(1)                     % {{6}3,{6}4}",
            // A POINT IS PARALLEL, A SPAN SERIAL (Marko, 2026-11-17): {n}a{c} is c lanes of the n-step run, c·aⁿ, the
            // point taken once by each kept run, the zero run and the backward runs too, as a branch, a map and a
            // trailing id carry it. Only a run of a sum compounds, every step of it a branch
            "5.{2}plus{3}(1)                          % {3}7",
            "5.branch({2}plus(1),{2}plus(1),{2}plus(1)) % {3}7",
            "5.branch(plus(1).plus(1),plus(1).plus(1),plus(1).plus(1)) % {3}7",
            "5.map{3}(plus(1).plus(1))                % {3}7",
            "5.plus(1).plus(1).id{3}()                % {3}7",
            "5.{3}id{2}()                             % {2}5",
            "5.{3}plus{2}(0)                          % {2}5",
            "5.branch({3}id(),{3}id())                % {2}5",
            "5.{0}plus{3}(1)                          % {3}5",
            "5.{0}id{0}()                             % noobj",
            "5.{2}plus{0}(1)                          % noobj",
            "5.{0,1}plus{3}(1)                        % {{3}5,{3}6}",
            "5.{-1,1}plus{3}(1)                       % {{3}4,{3}5,{3}6}",
            "5.{-1}plus{3}(1)                         % {3}4",
            "5.{-2}plus{3}(1)                         % {3}3",
            "5.{2}plus{-1}(1)                         % {-1}7",
            "{3}5{3}.{2}plus{2}(1)                    % {6}7{3}",
            "1.{2}branch(plus(0),plus(0))             % {4}1",
            "1.plus{2}(0).plus{2}(0)                  % {4}1",
            "1.{3}branch(plus(0),plus(0))             % {8}1",
            // a reducer counts a point as that many objs, and a span on a reducer runs it over the whole stream
            "0.{0,6}plus{2}(1).sum()                  % 42",
            "0.{0,6}plus{2}(1).count()                % 14",
            "{1,2,3}.{0,1}sum()                       % {1,2,3,6}",
            // every run starts from the lhs as it came: the zero-step run is that bag, never the bag the runs grew
            "{1,2,3}.{0,2}sum()                       % {1,2,3,{2}6}",
            "{1,2}.{0,2}plus(1)                       % {1,{2}2,{2}3,4}",
            "{1,2,3}.{2,3}count()                     % {2}1",
            // ... from one step too: one copy over {1,2} has no quotient, so the read that resolves the call threw, the
            // reducer was left to run time, and it ran one obj at a time ({1,2,3}.{1,2}count() was {6}1)
            "{1,2,3}.{1,2}count()                     % {3,1}",
            "{1,2,3}.{1,3}count()                     % {3,{2}1}",
            "{1,2,3}.{1,2}sum()                       % {2}6",
            "{1,2,3}.{1,3}sum()                       % {3}6",
            "{1,2,3}.{1,2}sum().plus(1)               % {2}7",
            "{1,2,3}.{1,2}count().count()             % 2",
            "{1,2,3}.{1,2}count{2}()                  % {{2}3,{2}1}",
            "{1,2,3}.is(gt(5)).{1,2}count()           % {0,1}",
            // ... and a step that takes one obj at a time answers as it did
            "{1,2,3}.{1,2}plus(1)                     % {2,{2}3,{2}4,5}",
            "{1,2,3}.{1,2}is(gt(1))                   % {{2}2,{2}3}",
            "1.{1,2}plus(1)                           % {2,3}",
            // AN EXACT SPAN IS THE SAME WALK WITH ONE RUN KEPT (Marko, 2026-11-15): the code keeps {2}count(), a run of a
            // reducer still gathers the whole stream, and the resolver types the run, never span x point copies
            "{1,2,3}.{2}count()                       % 1",
            "{1,2,3}.{3}sum()                         % 6",
            "0.{10}plus(4)                            % 40",
            "0.{10}plus(4).count()                    % 1",
            "0.{10}plus(4).plus(1)                    % 41",
            "{1,2}.{2}plus(10).count()                % 2",
            // a run that leaves the step's domain halts (Marko, 2026-11-15): 5>>a takes no step, so the traversal ends at 5
            "[a=>[a=>5]].{0,5}rshift(a)               % {[a=>[a=>5]],[a=>5],5}",
            // a scatter/gather sugar carries a span like its named instruction (Marko, 2026-11-19): {0,3}>>a is
            // {0,3}rshift(a), the run of the scatter
            "[a=>[a=>5]].{0,3}>>a                     % {[a=>[a=>5]],[a=>5],5}",
            "[a=>[a=>5]].{+}>>a                       % {[a=>5],5}",
            // ... and a run of another type resolves the call again, as each copy of an unrolled run did: as(str) casts
            // to the uri str names, and 1.as(str).as(str) is <1> (its second cast an as?uri<=uri the first never was)
            "1.{2}as(str)                             % <1>",
            "1.{2}branch(as(str))                     % <1>",
            "1.{2}{as(str),as(str)}                   % {4}<1>",
            "[[1,2],[3]].{2}merge().plus(1)           % {2,3,4}",
            "[[1,2],[3]].{0,2}merge().count()         % 6",
            // a fail ends a closed traversal too, reporting once
            "1.{2,3}plus('x')                         % <ERROR>",
            // (a + a + a)^2 = 9a^2, the point inside the span; the brace with one dot
            "1.{2}{plus(34),plus(34),plus(34)}        % {9}69",
            "1.{plus(34),plus(34),plus(34)}           % {3}35",
            // a spanned one-term sum is a run of the branch, never a point on its member: (a + a)^k = 2^k a^k
            "1.{2,3}{plus(1),plus(1)}                 % {{4}3,{8}4}",
            "1.{?}{plus(1),mult(2)}                   % {1,{2}2}",
            // an open span loops until noobj (Marko, 2026-11-13): {*} is _ + a + aa + ..., {+} is a + aa + ..., each run
            // one step past the last, so a tree halts where it runs out ([b=>5]>>a is noobj)
            "[a=>[a=>[b=>5]]].{*}rshift(a)            % {[a=>[a=>[b=>5]]],[a=>[b=>5]],[b=>5]}",
            "[a=>[a=>[b=>5]]].{+}rshift(a)            % {[a=>[b=>5]],[b=>5]}",
            "[a=>[a=>[b=>5]]].{2,}rshift(a)           % [b=>5]",
            "[a=>[a=>[b=>5]]].{0,}rshift(a).count()   % 3",
            "[a=>[a=>[b=>5]]].{5,}rshift(a)           % noobj",
            // a fail is no link to follow: stepped again it answers itself, so it ends the traversal rather than looping
            "1.{*}plus('x')                           % <ERROR>",
            // a negative span runs BACKWARD (Marko, 2026-11-13): -k steps are k steps of the declared converse, the
            // relation reversed (plus(2) backward is minus(2)), and the backward runs append beside the forward ones
            "4.{-1}plus(2)                            % 2",
            "5.{-2,0}plus(1)                          % {3,4,5}",
            "5.{-1,1}plus(1)                          % {4,5,6}",
            "1.{-3,-1}minus(1)                        % {2,3,4}",
            "5.{-1}neg()                              % -5",
            "8.0.{-1}mult(2.0)                        % 4.0",
            // an instruction that declares no converse leaves its backward runs as code on the lhs, in limbo
            "start('marko').{-2,0}plus('a').count()   % 2",
            "6.{-1}mult(2).count()                    % 1",
            // a zero span is id() (Marko, 2026-11-16), even at the head of a code, where it read as noobj and
            // annihilated the chain after it. Its point stays (Marko, 2026-11-17), so a zero point annihilates whatever
            // the span
            "5.map({0}plus(9).plus(1))                % 6",
            "5.map({0}plus{0}(9).plus(1))             % noobj",
            "5.{0}plus{3}(9).plus(1)                  % {3}6",
            "5.map(plus{0}(9).plus(1))                % noobj",
            "5.branch({0}plus(1),plus(2))             % {5,7}",
            // the map's range is any number of objs (Marko, 2026-11-17: map?B{*}<=A{?}), so the point of the run it maps
            // comes out of it
            "5.map(plus{3}(1))                        % {3}6",
            "5.map(plus{3}(1)).count()                % 3",
            "5.map({0}plus{3}(9).plus(1))             % {3}6",
            // an argument list lays a value's span (Marko, 2026-11-17), and start and branch keep it: their arguments
            // are a stream, the one it starts and the terms of a sum, and a stream has no axis
            "5.plus(6{2})                             % 11",
            "5.branch(6{2})                           % 6{2}",
            "5.branch(6{3},7)                         % {6{3},7}",
            "5.branch(6{0},7)                         % 7",
            "start(2{3}).count()                      % 3",
            // outside a bracket a leading branch is a stream, never a uri (testABracketEntryThatLeadsWithABranchIsASlot)
            "{left,right}.count()                     % 2",
    }, delimiter = '%')
    void testApply(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A BRACKET ENTRY NAMES A SLOT (Marko, 2026-12-15), never a type or a value, so an entry that leads with a brace that
     * is no coefficient is a branch of slots, read as its quoted form is, in a type literal and in a value's type, a
     * branch of three members or of paths too, and a type or value written with one reads back. Each row: the bare
     * form % its quoted form.
     */
    @ParameterizedTest
    @TestData(value = {
            "tree -> noobj",
            "tree -> rec[{left,right}{+}]::T@tree",
    })
    @CsvSource(value = {
            "rec[{left,right}{+}]::T                          % rec[<{left,right}{+}>]::T",
            "rec[{left,right}]::T                             % rec[<{left,right}>]::T",
            "rec[{left,right}{1,3}]::T                        % rec[<{left,right}{1,3}>]::T",
            "rec[a,{left,right}{+}]::T                        % rec[a,<{left,right}{+}>]::T",
            "rec[{left,right}/val]::T                         % rec[<{left,right}/val>]::T",
            "rec[{left,right,up}]::T                          % rec[<{left,right,up}>]::T",
            "rec[{a/b,c}]::T                                  % rec[<{a/b,c}>]::T",
            "tree[{left,right}{+}]::[val=>1,left=>[val=>2]]   % tree[<{left,right}{+}>]::[val=>1,left=>[val=>2]]",
    }, delimiter = '%')
    void testABracketEntryThatLeadsWithABranchIsASlot(final String code, final String quoted) {
        final Obj bare = ObjmtronSerializer.parse(code);
        checkEquality(LOG, ObjmtronSerializer.parse(quoted), bare, true);
        checkEquality(LOG, bare, ObjmtronSerializer.parse(ObjmtronSerializer.single().write(bare)), true);
    }

    /**
     * A SPAN OVER A PAGER WALKS EVERY PAGE (2026-12-11): a step whose dom takes a page of n objs ({@code int{2}}) runs
     * once a page, the pages the processor splits off its bag, and each page traversals the span. The page that empties the
     * bag is the bag itself, and it counted {0} ({@code MObjs.take}), so the step's dom refused it and the traversal dropped
     * the last page: {@code {1,2}.{0,2}inst?lst<=int{2}(){ sum()>-[x] }}, one page, answered 1 and 2 alone. The shipped
     * boot turns the dom check off, so each row runs with it on and off.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.{0,2}inst?lst<=int{2}(){ sum()>-[x] }      % {1,2,[3,x],3,4,[7,x],5,6,[11,x]}",
            "{1,2,3,4,5,6}.{1,2}inst?lst<=int{2}(){ sum()>-[x] }      % {[3,x],[7,x],[11,x]}",
            "{1,2}.{0,2}inst?lst<=int{2}(){ sum()>-[x] }              % {1,2,[3,x]}",
            "{1,2,3,4,5,6}.{0,1}inst?int<=int{2}(){ sum() }           % {1,2,{2}3,4,7,5,6,11}",
            // a builtin's other overload took the page its dom refused, so its last page traversed
            "{1,2,3,4,5,6}.{0,1}sum?int<=int{2}()                     % {1,2,{2}3,4,7,5,6,11}",
            // A SHORT PAGE IS OUT OF AN EXACT DOM (Marko, 2026-12-11): int{2} admits two objs, never one, so the run
            // halts at the lone 7 and only the zero-step run keeps it; a range, int{1,2}, takes the short page
            "{1,2,3,4,5,6,7}.{0,2}inst?lst<=int{2}(){ sum()>-[x] }    % {1,2,[3,x],3,4,[7,x],5,6,[11,x],7}",
            "{1,2,3,4,5}.{0,1}inst?int<=int{1,2}(){ sum() }           % {1,2,{2}3,4,7,{2}5}",
    }, delimiter = '%')
    void testASpanOverAPagerTraversalsEveryPage(final String code, final String expected) {
        try {
            for (final Bool check : List.of(BOOL_TRUE, BOOL_FALSE)) {
                Machine.current().compiler().process().typer().at("check/inst_dom", check, MUTABLE);
                assertDoesNotThrow(() -> checkCodeParseApply(LOG, code, expected), "inst_dom=" + check);
            }
        } finally {
            Machine.current().compiler().process().typer().at("check/inst_dom", BOOL_TRUE, MUTABLE);
        }
    }

    /**
     * AN OPEN SPAN STOPS WHEN NOTHING CHANGES (Marko, 2026-12-14): an obj a step answers unchanged is at its fixpoint,
     * so an open span halts there, where it looped before; a step that takes the run whole halts when the run comes back
     * unchanged. The fixpoint repeats without end, so its copies from the run it settles in on are one or more, {+}
     * (Marko, 2026-12-28): the zero-step run stays the lhs, a⁰ = 1, and only the endless tail is {+}, so a reducer
     * converges ({*}count() reaches 1, {*}sum() the sum). A bounded span keeps every run, and a fixpoint reached before
     * the first kept run is {+} from that run. A mono's cascade is the mono (idempotent and pure), so {*}>| runs a word
     * or a chain to its results and returns the trace, its last obj {+}. An obj that settles leaves the traversal while
     * the others step on, so each obj's tail is {+} from its own run.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.{*}is(gt(0))                                % {+}5",
            "5.{0,3}is(gt(0))                              % {4}5",
            "5.{2,}is(gt(0))                               % {+}5",
            "{1,2}.{*}is(gt(0))                            % {{+}1,{+}2}",
            "{1,2,3}.{*}sum()                              % {1,2,3,{+}6}",
            "{1,2,3}.{*}count()                            % {{2,}1,2,{2}3}",
            "5.{*}id()                                     % {+}5",
            // ... and on one 1, sum and count return 1 at every run, so every span adds a copy ({0,n} is {n+1}1) and the
            // open span is the same for both (Marko, 2026-12-28: "the same infinity"): the zero-step run is already at
            // the fixpoint, as for id(), so the tail is {+} from run 0
            "1.{*}sum()                                    % {+}1",
            "1.{*}count()                                  % {+}1",
            // ... and on any other one obj the lhs passes through the zero-step run and count is 1 from the first run on
            // ({0,n} is {5,{n}1}), so the input's own copy stays apart from the tail
            "5.{*}count()                                  % {5,{+}1}",
            // ... while sum of one obj is that obj at every run ({0,n} is {n+1}5), as id() is
            "5.{*}sum()                                    % {+}5",
            // ... a bulked fixpoint repeats each of its copies ({3}·{+} is {3,}), and a span curled on a mono value takes
            // the tail on its point
            "{3}5.{*}is(gt(0))                             % {3,}5",
            "5{2}.{*}id()                                  % {+}5{2}",
            // ... and a traversal that leaves the step's domain halts as before: [b=>5] has no field a
            "[a=>[a=>[b=>5]]].{*}>>(a)                     % {[a=>[a=>[b=>5]]],[a=>[b=>5]],[b=>5]}",
            "5.>|                                          % 5",
            "'a'.>|                                        % 'a'",
            "true.>|                                       % true",
            "5.{*}>|                                       % {+}5",
            "[1,plus(2),plus(3)].{*}>|                     % {[1,plus(2),plus(3)],{+}6}",
            "(1=>plus(2)=>mult(3)).{*}>|                   % {(1=>plus(2)=>mult(3)),(3=>mult(3)),{+}9}",
            "(1=>plus(2)=>mult(3)).{3,}>|                  % {+}9",
            "{5,(1=>plus(2))}.{*}>|                        % {{+}5,(1=>plus(2)),{+}3}",
            "(1=>plus(2)).{0,3}>|                          % {(1=>plus(2)),3,3,3}",
    }, delimiter = '%', quoteCharacter = '~')
    void testAnOpenSpanStopsWhenNothingChanges(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A REDUCER AFTER THE TAIL DOES NOT CONVERGE (Marko, 2026-12-28): hold the stream fixed and grow the span, and a
     * converged value repeats, {+}; a count or sum taken after that grows with every copy, so it refuses (cInt#bound).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3}.{*}count().count()                    % stream runs to infinity and does not converge",
            "{1,2,3}.{*}sum().sum()                        % stream runs to infinity and does not converge",
            "{1,2,3}.{*}sum().count()                      % stream runs to infinity and does not converge",
            "5.{*}is(gt(0)).count()                        % stream runs to infinity and does not converge",
    }, delimiter = '%', quoteCharacter = '~')
    void testAReducerAfterAnOpenSpanDoesNotConverge(final String code, final String refusal) {
        checkCodeRefusal(LOG, code, refusal);
    }

    /**
     * ... UNLESS ITS MEMBER CHANGES NOTHING (Marko, 2026-12-29): a zero's tail adds nothing to a sum and a one's
     * multiplies nothing into a product, so the reducer converges.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "0.{*}sum().sum()                              % 0",
            "1.{*}prod().prod()                            % 1",
    }, delimiter = '%', quoteCharacter = '~')
    void testAReducerAfterAnOpenSpanConvergesOnWhatChangesNothing(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN OPEN SPAN HANDS ITS RUNS ON AS IT MAKES THEM (Marko, 2026-12-29): take() fires once (Law.once), so it takes a
     * prefix of the span's stream and the traversal is cut off there, though the span never settles. The time bounds a
     * traversal that never stops.
     */
    @Timeout(20)
    @ParameterizedTest
    @CsvSource(value = {
            "0.{*}plus(1).skip(5).take(5)                  % {5,6,7,8,9}",
            "0.{*}plus(1).range(5,5)                       % {5,6,7,8,9}",
            "0.{*}plus(1).skip(3).range(2,5).take(2)       % {5,6}",
            "0.{*}plus(1).skip(100).take(0)                % noobj",
            "0.{*}plus(1).take(3).skip(5)                  % noobj",
            "0.{*}plus(1).take(5)                          % {0,1,2,3,4}",
            "0.{*}plus(1).take(1)                          % 0",
            "0.{2,}plus(1).take(3)                         % {2,3,4}",
            "1.{*}plus(2).take(3)                          % {1,3,5}",
            // each obj of the lhs is its own traversal, read in the processor's order: four is all take() states
            "{0,10}.{*}plus(1).take(4).count()             % 4",
            "0.{*}plus(1).take(5).sum()                    % 10",
            "0.{*}plus(1).take(0)                          % noobj",
            // ... a point on the span, each run taken with its copies
            "0.{*}plus{2}(1).take(3)                       % {{2}0,1}",
            // ... the converse's backward runs first (a backward run in limbo, below)
            "0.{-1,}plus(1).take(3)                        % {-1,0,1}",
            // ... a span that stops before the take has all it asked for, and one that settles is read in the same
            // order, its runs and then its tail
            "[a=>[a=>[b=>5]]].{*}>>(a).take(5)             % {[a=>[a=>[b=>5]]],[a=>[b=>5]],[b=>5]}",
            "{1,2,3}.{*}sum().take(4)                      % {1,2,3,6}",
            "5.{*}is(gt(0)).take(3)                        % {1,3}5",
            // ... an asked span whose step evaluates a take of its own
            "0.{*}plus(5.{*}is(gt(0)).plus(1).take(1)).take(3) % {0,6,12}",
            // ... and a span no take(n) reads is spent at once, as before: its tail is one obj a step after it takes
            // whole, and a take from the back reads it whole
            "5.{*}is(gt(0)).plus(1)                        % {+}6",
            "{1,2}.{*}is(gt(0)).plus(1)                    % {{+}2,{+}3}",
            "5.{*}is(gt(0)).take(-1)                       % 5",
            // ... as is a span with no least run, which the processor applies as it always did
            "0.{,3}plus(1).take(2)                         % {-2,2}1",
    }, delimiter = '%', quoteCharacter = '~')
    void testAnOpenSpanHandsItsRunsOnAsItMakesThem(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ... but not a span before a start(), which fires once but gathers nothing: it is spent as before, and its {+}5 is
     * more than start's dom of none, as main refuses it.
     */
    @Test
    void testASpanBeforeAStartIsSpentAsBefore() throws InterruptedException {
        final Machine machine = Machine.current();
        final java.util.concurrent.atomic.AtomicReference<String> answer = new java.util.concurrent.atomic.AtomicReference<>();
        final Thread reader = new Thread(() -> {
            try {
                answer.set(String.valueOf(Machine.Helper.evalAt(machine,
                        () -> Obj.Helper.construct(Machine.parse("5.{*}is(gt(0)).start(9)")).apply(noobj()))));
            } catch (final RuntimeException refusal) {
                answer.set(refusal.getMessage());
            }
        });
        // a daemon, so a span paged without end fails this test rather than holding the test JVM open
        reader.setDaemon(true);
        reader.start();
        reader.join(20000);
        assertFalse(reader.isAlive(), "a span before a start() is spent, never paged without end");
        assertTrue(String.valueOf(answer.get()).contains("monad obj coefficient is greater than inst dom coefficient"),
                answer::get);
    }

    /**
     * ... nor a span whose step is not pure: a take closes the stream it reads, so the runs after its prefix, and their
     * effects, would never happen. An mtron body declares no pure, so 0.{*}sp_inc().take(3) is spent whole, as before,
     * and runs on past the take until its interrupt, as the swarm's cut leaves what is not pure running.
     */
    @Test
    void testAnOpenSpanWhoseStepIsNotPureIsSpentWhole() throws InterruptedException {
        final Machine machine = Machine.current();
        final java.util.concurrent.atomic.AtomicReference<Obj> answer = new java.util.concurrent.atomic.AtomicReference<>();
        final Thread reader = new Thread(() -> answer.set(Machine.Helper.evalAt(machine, () -> Obj.Helper.construct(
                Machine.parse("sp_inc -> |inst?int<=int(){ plus(1) }; 0.{*}sp_inc().take(3)")).apply(noobj()))));
        // a daemon, so a traversal that never stops fails this test rather than holding the test JVM open
        reader.setDaemon(true);
        reader.start();
        reader.join(2000);
        assertTrue(reader.isAlive(), () -> "an impure span runs on past its take: " + answer.get());
        reader.interrupt();
        reader.join(5000);
        assertFalse(reader.isAlive(), "the traversal ends within five seconds of its thread's interrupt");
    }

    /**
     * AN ASKED SPAN IS INTERRUPTIBLE TOO: its runs are made as its take reads them, and the traversal still asks once a
     * run whether its thread was interrupted, then hands on a fail, which the take reads. A take of a billion reads on
     * until the interrupt.
     */
    @Test
    void testAnOpenSpanATakeReadsStopsWhenItsThreadIsInterrupted() throws InterruptedException {
        final Machine machine = Machine.current();
        final java.util.concurrent.atomic.AtomicReference<Obj> answer = new java.util.concurrent.atomic.AtomicReference<>();
        final Thread reader = new Thread(() -> answer.set(Machine.Helper.evalAt(machine,
                () -> Obj.Helper.construct(Machine.parse("0.{*}plus(1).take(1000000000)")).apply(noobj()))));
        // a daemon, so a traversal that never stops fails this test rather than holding the test JVM open
        reader.setDaemon(true);
        reader.start();
        reader.join(250);
        assertTrue(reader.isAlive(), "the take is still reading the span before the interrupt");
        reader.interrupt();
        reader.join(5000);
        assertFalse(reader.isAlive(), "the traversal ends within five seconds of its thread's interrupt");
        assertTrue(answer.get().stream().anyMatch(Obj::isFail), () -> "the take reads the interrupt's fail: " + answer.get());
    }

    /**
     * ... and an open span's backward runs come first: those in limbo, the code a step with no converse leaves, are handed
     * on before the forward runs, so a take(2) of {@code 'marko'.{-1,}plus('a')} reads the limbo and then 'marko'. A
     * limbo returns itself to every step, so this reads the take whole, as {@link #testABackwardRunWithNoConverseStaysInLimbo} does.
     */
    @Timeout(20)
    @Test
    void testATakeReadsAnOpenSpansLimboFirst() {
        final List<Obj> taken = Obj.Helper.construct(Machine.parse("start('marko').{-1,}plus('a').take(2)"))
                .apply(noobj()).stream().toList();
        assertEquals(1L, taken.stream().filter(Obj::isCode).count(), () -> "the limbo first: " + taken);
        assertEquals(List.of("marko"), taken.stream().filter(o -> !o.isCode()).map(Obj::strValue).toList());
    }

    /**
     * LIMBO (Marko, 2026-11-13): a negative span whose instruction declares no converse has no backward run to
     * compute (str's plus appends, and nothing declares what it is backward), so that part of the span stays as code
     * on its lhs, start('marko').{-2,-1}plus('a'), beside the forward runs.
     */
    @Test
    void testABackwardRunWithNoConverseStaysInLimbo() {
        final List<Obj> answers = ObjmtronSerializer.parse("'marko'.{-2,0}plus('a')").apply(noobj()).stream().toList();
        assertTrue(answers.stream().anyMatch(answer -> answer.isStr() && "marko".equals(answer.strValue())),
                   () -> "the zero-step run is the lhs: " + answers);
        final Code limbo = answers.stream().filter(Obj::isCode).findFirst()
                .orElseThrow(() -> new AssertionError("no limbo in " + answers)).asCode();
        assertEquals("marko", limbo.insts().getFirst().arg(0).strValue(), "the limbo starts at its lhs");
        assertEquals("plus", limbo.insts().get(1).tid().name());
        assertEquals(cInt.of(-2L, -1L), limbo.insts().get(1).tid().s(), "and keeps the backward part of the span");
        // run, a limbo answers itself, so it is HELD: a stream that iterated it as a program would never end
        assertEquals(List.of(limbo), limbo.stream().toList(), "iterated, the limbo is itself, not run");
    }

    /**
     * AN OPEN WALK IS INTERRUPTIBLE (2026-11-16): {@code 1.neg()} is -1 and {@code -1.neg()} is 1, a cycle of two, so
     * {@code {*}neg()} never leaves the step's domain and never settles (an open span stops at a fixpoint, Marko
     * 2026-12-14, so {@code {*}plus(0)} no longer traversals on), and traversals on, as the expression says, inside one monad's
     * apply, where the swarm's STOP check never comes round. The traversal asks once a run whether its thread was interrupted
     * (a machine's stop() interrupts it, as a console ctrl-c does) and answers a fail. The runs bulk into {n}1 and
     * {m}-1, so the traversal spins in constant memory until then.
     */
    @Test
    void testAnOpenTraversalStopsWhenItsThreadIsInterrupted() throws InterruptedException {
        final Machine machine = Machine.current();
        final Inst span = ObjmtronSerializer.parse("{*}neg()").asInst();
        final java.util.concurrent.atomic.AtomicReference<Obj> answer = new java.util.concurrent.atomic.AtomicReference<>();
        final Thread traverser = new Thread(() -> answer.set(Machine.Helper.evalAt(machine, () -> span.apply(jnt(1)))));
        // a daemon, so a traversal that never stops fails this test rather than holding the test JVM open
        traverser.setDaemon(true);
        traverser.start();
        traverser.join(250);
        assertTrue(traverser.isAlive(), "the open traversal is still traversing before the interrupt");
        traverser.interrupt();
        traverser.join(5000);
        assertFalse(traverser.isAlive(), "the traversal ends within five seconds of its thread's interrupt");
        assertTrue(answer.get().isFail(), () -> "an interrupted traversal answers a fail: " + answer.get());
    }

    /**
     * ';' SHARES NOTHING (Marko, 2026-11-13): end() answers noobj{0}, and every statement after it starts over with a
     * start() of its own, so a statement reads only what it names, as one program (apply) and statement by statement
     * (eval) alike. A statement led by an instruction used to take end()'s noobj{0} and never run in one program
     * (y -> {3}5; *y was noobj), and eval handed each statement the answer before it ({9}5, and 3 for a count).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "sn_a -> {3}5; *sn_a                      % {3}5",
            "sn_c -> 5{3}; *sn_c                      % 5{3}",
            "sn_b -> 5; *sn_b.plus(1)                 % 6",
            "1.plus(1); 2.plus(2); 3.plus(3)          % 6",
            "{3}5; count()                            % 0",
            "{1,2,3}; sum()                           % 0",
            "5; plus(1)                               % noobj",
            "1.plus(1).end().plus(2)                  % noobj",
    }, delimiter = '%')
    void testStatementsShareNothing(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        assertEquals(ObjmtronSerializer.parse(expected).apply(), ObjmtronSerializer.eval(code), code + ": statement by statement");
    }

    /**
     * THE PATH INSTRUCTIONS ARE CALLS (docs/design/smooth-crumple-relations.md): grph's sugars {@code ~T~} and
     * {@code ~T~>} are gone (Marko, 2026-12-23), so a traversal is written as the calls {@code smooth(T)} and
     * {@code crumple(T)}, whose instructions are not built: those rows only parse.
     * <ul>
     *   <li>{@code ~*} links uris, one that starts with {@code ~} too.</li>
     *   <li>An edge type is the instruction's argument, bare, predicated or typed.</li>
     *   <li>{@code ~}, {@code ~::proc/fail} and {@code a~b} are each one uri.</li>
     * </ul>
     */
    @Test
    void testPathSugars() {
        // a built instruction set registers its sugars, and grph's ~T~ (gone 2026-12-23) closed on the ~ of ~*
        new studio.phaseshift.metatron.isa.m.db.grph.grphInstSet();
        final Obj linked = ObjmtronSerializer.parse("a/b ~* b/c ~* c/d");
        assertEquals(List.of("start", "link", "link"), linked.asCall().insts().stream()
                .map(inst -> inst.tid().name()).toList());
        // a uri that starts with ~ links: the ~ of ~* is the link's, never a wrap's closing ~
        checkEquality(LOG, ObjmtronSerializer.parse("~::a::b::.link(~::b::c::)"),
                      ObjmtronSerializer.parse("~::a::b:: ~* ~::b::c::"), true);
        final Obj traversal = ObjmtronSerializer.parse("x.smooth(knows).crumple(created).>>name");
        final List<Inst> insts = traversal.asCall().insts();
        final List<String> ops = insts.stream().map(i -> i.tid().segments().getLast()).toList();
        final int at = ops.indexOf("smooth");
        assertTrue(at >= 0, () -> "smooth(knows) is smooth: " + traversal);
        assertEquals(List.of("smooth", "crumple", "rshift"), ops.subList(at, at + 3),
                     () -> "the traversal's run: " + traversal);
        assertEquals(uri("knows"), insts.get(at).arg(0), () -> "the edge type is smooth's argument: " + traversal);
        assertEquals(uri("created"), insts.get(at + 1).arg(0),
                     () -> "the edge type is crumple's argument: " + traversal);
        // an edge type with a predicate, and a typed one
        final Obj heavy = ObjmtronSerializer.parse("x.crumple(knows::[weight=>?>0.4])");
        final Inst crumple = heavy.asCall().insts().stream().filter(i -> i.tid().segments().getLast().equals("crumple"))
                .findFirst().orElseThrow(() -> new AssertionError("crumple(knows::[...]) is crumple: " + heavy));
        assertTrue(crumple.arg(0).toString().contains("knows") && crumple.arg(0).toString().contains("weight"),
                   () -> "the predicated edge type is the argument: " + heavy);
        assertFalse(mParser.parse("x.smooth(knows::T)").isFail(), "a typed edge type in smooth(T)");
        // a typed middle in within's wrap: the code's type prefix no longer swallows the wrap's head (_/knows)
        assertFalse(mParser.parse("[1,2]._/knows::[weight=>?>0.4]\\_").isFail(), "a typed middle in within's wrap");
        final Inst queried = mParser.parse("crumple?hop=0(knows)").asInst();
        assertEquals(insts.get(at + 1).tid().basePath(), queried.tid().basePath());
        assertEquals("0", queried.tid().q(Tokens.HOP));
        assertEquals(uri("knows"), queried.arg(0));
        // the uris a '~' already belongs to
        assertEquals(uri("~::proc/fail"), ObjmtronSerializer.parse("~::proc/fail"));
        assertEquals(uri("a~b"), ObjmtronSerializer.parse("a~b"));
        assertEquals(uri("~"), ObjmtronSerializer.parse("~"));
        assertFalse(mParser.parse("*~.vid()").isFail(), "~ alone is the frame");
    }

    /**
     * A ~ IN A BARE URI: a ~ past the uri's first character is the uri's, at its end too, and a type is never named
     * with a ~ (Marko, 2026-12-23), so *~:: dereferences a frame address where a rel's or a code's type could lead.
     * Each row: the source % its named form.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "a~             % <a~>",
            "~::backup~     % <~::backup~>",
            "*~.vid()       % from(~).vid()",
            "*~::a/b => c   % from(~::a/b) => c",
            "x => *~::+/y   % x => from(~::+/y)",
    })
    void testATildeInABareUri(final String source, final String named) {
        checkEquality(LOG, mParser.parse(named), mParser.parse(source), true);
    }

    // ========================================
    // eval() Statement Splitting
    // ========================================

    @Test
    public void testEvalDoesNotSplitQuotedSemicolons() {
        // eval() splits the whole source on ; — quoted ; must stay inside its span.
        // A lone " inside a triple-quoted span used to defeat the old boolean-toggle
        // splitter (early close exposed the inner ; as a statement separator).
        assertEquals(jnt(42), Machine.evaluate("s -> \"\"\"a\"b;c\"\"\"; 42"));
        assertEquals(jnt(42), Machine.evaluate("s -> \"a;b\"; 42"));
    }

    // ========================================
    // Comment Mid-Expression (Parameterized)
    // ========================================

    @Test
    public void testCommentMidExpression() {
        // Comment-only inputs
        assertTrue(ObjmtronSerializer.parse("[-- just a comment --]").isNoObj());
        assertTrue(ObjmtronSerializer.parse("[== just a block ==]").isNoObj());
        assertTrue(ObjmtronSerializer.parse("[-- just a comment --]").isNoObj());
        assertTrue(ObjmtronSerializer.parse("[== just a block ==]").isNoObj());

        // Leading comments via parse
        assertEquals(42L, (Object) ObjmtronSerializer.parse("[== header ==]42").jvm());

        // Mid-expression comments: parser limitation — m_comment() in obj_parser
        // greedily matches as a standalone expression, stopping before the value.
        assertDoesNotThrow(() -> ObjmtronSerializer.parse("1+[-- comment --]2"));
        assertDoesNotThrow(() -> ObjmtronSerializer.parse("1.[-- comment --]plus(2)"));
        assertDoesNotThrow(() -> ObjmtronSerializer.parse("[1,[-- c --]2,3]"));
        assertDoesNotThrow(() -> ObjmtronSerializer.parse("[a=>1,[-- c --]b=>2]"));
        assertDoesNotThrow(() -> ObjmtronSerializer.parse("1+[== block ==]2"));
    }

    // ========================================
    // multi-statement source
    // ========================================

    @Test
    public void testParseMulti() {
        // Single expression — same structure as parse()
        assertEquals(jnt(42).jvm(), ObjmtronSerializer.parse("42").jvm());

        // Two bare values
        final Obj multi1 = ObjmtronSerializer.parse("42; true");
        assertTrue(multi1.isCode());
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(multi1.asCode()).size());

        // Three expressions
        assertEquals(3, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("1; 2; 3").asCode()).size());

        // Single string — no splitting inside quotes
        final Obj strResult = ObjmtronSerializer.parse("'hello;world'");
        assertTrue(strResult.isStr());
        assertEquals("hello;world", strResult.jvm());

        // ; with whitespace variations
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("1 ; 2").asCode()).size());
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("1;2").asCode()).size());

        // Multiple consecutive ;
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("1;;;2").asCode()).size());

        // Mixed expression types
        assertEquals(3, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("42; true; 'hello'").asCode()).size());

        // Instruction + bare value
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("map(1); 42").asCode()).size());

        // Empty input
        assertTrue(ObjmtronSerializer.parse("").isNoObj());
        assertTrue(ObjmtronSerializer.parse("   ").isNoObj());
    }

    @Test
    public void testParseMultiComments() {
        // Block comment between expressions
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("1;[== block ==]2").asCode()).size());

        // Block comment with ; inside — not treated as separator
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse(
                        "1;[== this ; is not ; a separator ==]2").asCode()).size());

        // Line comment between ; and expression
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse("1;[-- between --]2").asCode()).size());

        // Comments around ; separator
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                ObjmtronSerializer.parse(
                        "1;[-- before --];[-- after --]2").asCode()).size());

        // Leading/trailing comments
        assertEquals(42L, (Object) ObjmtronSerializer.parse("[== header ==]42").jvm());
        assertEquals(42L, (Object) ObjmtronSerializer.parse("42[-- trailing --]").jvm());
    }

    // ========================================
    // splitCodeAtEnd() Structural Tests
    // ========================================

    @Test
    public void testSplitCodeAtEnd() {
        // Single instruction, no end()
        assertEquals(1, ObjmtronSerializer.splitCodeAtEnd(
                MCode.of(List.of(instB(START_INST_TID, lst(jnt(1)))))).size());

        // Two segments separated by end()
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                MCode.of(List.of(
                        instB(START_INST_TID, lst(jnt(1))),
                        instB(END_INST_TID, lst()),
                        instB(f("map"), lst(jnt(4)))))).size());

        // Only end() — returns empty
        assertEquals(0, ObjmtronSerializer.splitCodeAtEnd(
                MCode.of(List.of(instB(END_INST_TID, lst())))).size());

        // Trailing end() — discarded
        assertEquals(1, ObjmtronSerializer.splitCodeAtEnd(
                MCode.of(List.of(
                        instB(START_INST_TID, lst(jnt(1))),
                        instB(END_INST_TID, lst())))).size());

        // Consecutive end() — empty segment skipped
        assertEquals(2, ObjmtronSerializer.splitCodeAtEnd(
                MCode.of(List.of(
                        instB(START_INST_TID, lst(jnt(1))),
                        instB(END_INST_TID, lst()),
                        instB(END_INST_TID, lst()),
                        instB(f("map"), lst(jnt(2)))))).size());
    }

    // ========================================
    // URI / Rel / Inst / Sugar (unchanged)
    // ========================================

    @Test
    public void testUriParse() {
        assertEquals(
                f("http://metatron.com?a=2&b=3"),
                uri("http://metatron.com?a=2&b=3").uriValue());
        assertEquals(
                uri("http://metatron.com?a=2&b=3").uriValue(),
                ObjmtronSerializer.parse("<http://metatron.com?a=2&b=3>").uriValue());
        assertEquals(
                f("http://metatron.com?a=2&b=3"),
                ObjmtronSerializer.parse("<http://metatron.com?a=2&b=3>").uriValue());
        for (fURI x : List.of(
                ObjmtronSerializer.parse("<http://metatron.com?a=2&b=3>").uriValue(),
                f("http://metatron.com?a=2&b=3"),
                uri("http://metatron.com?a=2&b=3").uriValue())) {
            assertEquals("http", x.scheme());
            assertEquals("metatron.com", x.host());
            assertEquals(-1, x.port());
            assertEquals(List.of(), x.path());
            assertEquals(cInt.ONE(), x.c());
            assertEquals(List.of(), x.poly());
            assertEquals(Map.of("a", "2", "b", "3"), x.qMap());
        }
        assertEquals(uri("http://metatron.com?a&b").uriValue(), ObjmtronSerializer.parse("<http://metatron.com?a&b>").uriValue());
        assertEquals(uri("http://metatron.com?a&b"), ObjmtronSerializer.parse("<http://metatron.com?a&b>"));
        assertEquals(uri("http://metatron.com?a=a/b/c&b=a"), ObjmtronSerializer.parse("<http://metatron.com?a=a/b/c&b=a>"));
        assertTrue(ObjmtronSerializer.parse("/metatron.com?a&b").isFail(),
                   "a quri missing its ?key=value is a fail");
        assertEquals(uri("metatron/com?a&b"), ObjmtronSerializer.parse("metatron/com?a&b"));
    }

    @Test
    public void testRelParse() {
        assertEquals(rel(uri("a"), uri("b")).jvm(), ObjmtronSerializer.parse("a => b").jvm());
        assertEquals(rel(jnt(1), uri("b")).jvm(), ObjmtronSerializer.parse("1 => b").jvm());
        assertEquals(rel(jnt(1), real(4.3)).jvm(), ObjmtronSerializer.parse("1 => 4.3").jvm());
    }

    @Test
    public void testInstParse() {
        assertEquals(instB(PLUS_INST_TID, lst(jnt(1), jnt(2))), ObjmtronSerializer.parse("plus(1,2)"));
        assertEquals(instB(PLUS_INST_TID, lst()), ObjmtronSerializer.parse("plus()"));
        assertTrue(ObjmtronSerializer.parse("plus()").asInst().jvm().get0().isEmpty());
        assertEquals(0, ObjmtronSerializer.parse("plus()").asInst().jvm().get0().count());
    }

    /**
     * A ZERO COEFFICIENT LEADS A Q VALUE AS ANY OTHER DOES (Marko, 2026-11-19: {x}y is read before {0}, the noobj
     * shorthand). {@code ?hop={0}3} is the value 3 with a zero coefficient, read as {@code {2}2} is: height 3 and arity
     * {@code {0}}, and the instruction it sits on keeps its arguments. With {0} tried first, the value ended at the
     * {0} and the 3 parsed as an instruction, on the seed ({@code start(start?hop={0}).3(…)}) and on a fold
     * ({@code map(sum?hop={0}).3()}). A {0} with nothing after it is the noobj shorthand still, and the value ends
     * there. Each row: the source % the q value its hop states % the height % the arity.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?hop={0}3({1,2,3,4}).plus(1).sum()  % {0}3 % 3 % 0",
            "start({1,2,3,4}).plus(1).sum?hop={0}3()  % {0}3 % 3 % 0",
            "start({1,2,3,4}).plus(1).sum?hop={2}2()  % {2}2 % 2 % 2",
            "start?hop={0}({1,2,3,4}).plus(1).sum()   % {0}  % 0 % **",
    }, delimiter = '%')
    public void testAZeroCoefficientLeadsAQValue(final String source, final String stated, final int height, final String arity) {
        final List<Inst> insts = ObjmtronSerializer.parse(source).asCode().insts();
        assertEquals(List.of("start", "plus", "sum"), insts.stream().map(inst -> inst.tid().name()).toList(),
                     "the hop's value takes nothing from the chain: " + insts);
        final fURI tid = insts.stream().map(Inst::tid).filter(each -> each.hasQ(Tokens.HOP)).findFirst().orElseThrow();
        assertEquals(stated, tid.q(Tokens.HOP), "the q value: " + tid);
        final Hop hop = Hop.of(tid.qValue(Tokens.HOP, Lst.class));
        assertEquals(height, hop.height(), "the height of " + stated);
        assertEquals(arity, hop.arity().toString(), "the arity of " + stated);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "hop=0             % //1/data/new/+/name",
            "hop=0             % <//1/data/new/+/{name,temp}>",
            "tag=local&hop=0   % //1/data/new/+/name",
            "hop=0&tag=local   % //1/data/new/+/name",
    })
    void testQueriedDereference(final String query, final String address) {
        final String call = "?" + query + "(" + address + ")";
        final Inst named = mParser.parse("from" + call).asInst();
        final Inst sugar = mParser.parse("*" + call).asInst();
        assertEquals(named.tid(), sugar.tid());
        assertEquals("0", sugar.tid().q(Tokens.HOP));
        assertEquals(mParser.parse(address), sugar.arg(0));
        checkEquality(LOG, named, sugar, true);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 8, 64})
    void testSugarQueryParameterList(final int count) {
        final StringJoiner suffix = new StringJoiner("&", "?", "()");
        for (int i = 1; i <= count; i++)
            suffix.add("k" + i + "=v" + i);
        final Inst sugar = mParser.parse("_" + suffix).asInst();
        final Inst named = mParser.parse("id" + suffix).asInst();
        assertEquals(named.tid(), sugar.tid(), suffix.toString());
        assertEquals(named.args(), sugar.args());
        for (int i = 1; i <= count; i++)
            assertEquals("v" + i, sugar.tid().q("k" + i), "query parameter k" + i);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '§', value = {
            "%==?hop=0(a)              § group?hop=0(a)",
            "==?hop=0(a)               § select?hop=0(a)",
            "?~?hop=0(3)               § is(sorta?hop=0(3))",
            "?>=?hop=0(3)              § is(gte?hop=0(3))",
            "?>?hop=0(3)               § is(gt?hop=0(3))",
            "?<=?hop=0(3)              § is(lte?hop=0(3))",
            "?<?hop=0(3)               § is(lt?hop=0(3))",
            "?!=?hop=0(3)              § is(neq?hop=0(3))",
            "!@?hop=0(a)               § auto_at?hop=0(a)",
            "@?hop=0(a)                § at?hop=0(a)",
            "!*?hop=0(a)               § auto_from?hop=0(a)",
            "1.+?hop=0(2)              § 1.plus?hop=0(2)",
            "2 * ?hop=0(3)             § 2.mult?hop=0(3)",
            "_?hop=0()                 § id?hop=0()",
            ">>?hop=0()                § rshift?hop=0()",
            "?? ?hop=0(int::T)         § sorta?hop=0(int::T)",
            "???hop=0(int::T)           § sorta?hop=0(int::T)",
            "??(int::T)                 § sorta(int::T)",
            "1.?eq(1)                   § 1.isa(eq(1))",
            "1.+?eq(1)                  § 1.plus(isa(eq(1)))",
            "1.+?(int::T)               § 1.plus(isa(int::T))",
            "*?flag(a)                  § from?flag(a)",
            "{2}>>?hop=0(name)          § {2}rshift?hop=0(name)",
            "? ?hop=0(int::T)          § isa?hop=0(int::T)",
            "?=?tag=a&hop=0(3)         § is(eq?tag=a&hop=0(3))",
            "^?hop=0(plus(1))          § swap(block?hop=0(plus(1)))",
            "_/?hop=0(3)\\_            § within?hop=0(3)",
            "|?hop=0(3)                § block?hop=0(3)",
            ">|?hop=0(3)               § cascade?hop=0(3)",
            ">|?hop=0()                § cascade?hop=0()",
            ">-?hop=0(3)               § merge?hop=0(3)",
            ">-?hop=0()                § merge?hop=0()",
            "-<|?hop=0(3)              § choose?hop=0(3)",
            "-<?hop=0(3)               § split?hop=0(3)",
            "-<?hop=0()                § split?hop=0()",
            "->?hop=0(3)               § ref?hop=0(3)",
            ">>=?hop=0(3)              § update?hop=0(3)",
            ">>?hop=0(3)               § rshift?hop=0(3)",
            "<<?hop=0(3)               § lshift?hop=0(3)",
            "<<?hop=0()                § lshift?hop=0()",
            "-?hop=0(3)                § minus?hop=0(3)",
            ";?hop=0()                 § end?hop=0()",
            "!?hop=0(3)                § auto?hop=0(3)",
            "true &?hop=0(false)       § and?hop=0(true,false)",
            "true |?hop=0(false)       § or?hop=0(true,false)",
    })
    void testSugarInstructionQuery(final String sugar, final String named) {
        final Obj expected = mParser.parse(named);
        assertFalse(expected.isFail(), named);
        checkEquality(LOG, expected, mParser.parse(sugar), true);
    }

    @Test
    public void testSugar() {
        assertEquals(lst(jnt(1), lst(jnt(1), lst(jnt(1)))), ObjmtronSerializer.parse("1-<[_,-<[_,-<[_]]]").apply());
    }

    // ========================================
    // Parse Error Messages
    // ========================================

    /**
     * Every diagnostic has the same structure and names the source position it belongs to: header with
     * line:col, the source as written, a caret, an explanation, and no combinator dump. The expected
     * fragment is the one part that may change as labels improve; the structure may not.
     */
    @Training.SkipTraining(reason = "asserts the parser DIAGNOSTIC of deliberately malformed input (fault source, position, column and caret); the second column is a prose description of the expected message")
    @ParameterizedTest
    @CsvSource(value = {
            "lst[1,2,3                        % unclosed bracket",
            "plus(1,2                         % unclosed paren",
            "<http://example.com              % unclosed angle",
            "1]                               % stray list closer",
            "1)                               % stray paren closer",
            "1+                               % dangling binary operator",
            "12ab                             % two adjacent terms",
            "[1 2]                            % poly entry",
            "a.b                              % dot is not a name separator",
            ".5                               % no leading-dot reals",
            "~'abc~                           % unclosed single quote",
            "~\"abc~                           % unclosed double quote",
            "~\"\"\"abc~                           % unclosed triple quote",
            "plus(1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20 % long expression, trimmed snippet",
    }, delimiter = '%', quoteCharacter = '~')
    void testDiagnostics(final String code, final String desc) {
        final Obj parsed = mParser.parse(code);
        assertTrue(parsed.isFail(), () -> desc + ": must fail: " + parsed);
        final mParser.ParseFault fault = mParser.faultOf(parsed);
        assertNotNull(fault, () -> desc + ": the fail must carry the fault");
        assertSame(parsed.asFail().jvm(), fault, () -> desc + ": the fault is the fail own cause");
        assertEquals(code, fault.source(), () -> desc + ": the source as sent");

        final String message = fault.getMessage();
        assertTrue(message.contains("error at"), () -> desc + ": header missing: " + message);
        assertTrue(message.contains("line ") && message.contains("col "),
                   () -> desc + ": position missing: " + message);
        assertTrue(message.contains("^"), () -> desc + ": caret missing: " + message);
        assertFalse(message.contains("Parser"), () -> desc + ": combinator names leaked: " + message);
        assertTrue(message.length() < code.length() + 200,
                   () -> desc + ": snippet must be trimmed, got " + message.length() + " chars: " + message);

        assertTrue(fault.position() >= 0 && fault.position() <= code.length(),
                   () -> desc + ": position inside the source");
        final int lineStart = code.lastIndexOf('\n', fault.position() - 1) + 1;
        assertEquals(fault.position() - lineStart + 1, fault.column(),
                     () -> desc + ": column must be the source column of the position");
    }

    /**
     * AN UNCLOSED QUOTE NAMES ITS QUOTE. The explanation is the diagnostic's last line. Each row: the source % the
     * explanation.
     */
    @Training.SkipTraining(reason = "asserts the parser DIAGNOSTIC of deliberately malformed input; the second column is the expected explanation, not an evaluation")
    @ParameterizedTest
    @CsvSource(value = {
            "~'abc~        % ~unclosed single-quote — missing closing '''~",
            "~\"abc~       % ~unclosed double-quote — missing closing '\"'~",
            "~\"\"\"abc~   % ~unclosed triple-quote — missing closing '\"\"\"'~",
    }, delimiter = '%', quoteCharacter = '~')
    void testAnUnclosedQuoteNamesItsQuote(final String code, final String explanation) {
        final Obj parsed = mParser.parse(code);
        assertTrue(parsed.isFail(), () -> code + " must fail to parse: " + parsed);
        final String message = mParser.faultOf(parsed).getMessage();
        assertEquals(explanation, message.substring(message.lastIndexOf('\n') + 1).trim(), () -> "the diagnostic: " + message);
    }

    /**
     * A FAILURE WHERE NO QUOTE OPENED NAMES NO QUOTE. A string rule labels only what follows its opening delimiter, so
     * a source that fails where a string could have started, but did not, is not explained as an unclosed string (the
     * triple quote, tried first, used to claim every such failure). The rows are a stray closer; a {@code <…>} uri
     * quote nested in a query value, which a query value cannot hold, since the query is part of the instruction's uri;
     * a negative brace after an int before a {@code ;}, which the int does not read (a value takes no negative span)
     * and the {@code ;} does not take, so the statement stops at the brace and the next one is refused; and a value's
     * span body cInt refuses or cannot read, refused where its body stands: a range whose least value exceeds its
     * greatest in cInt's words, and a bound past a long as the grammar's coefficient body (it escaped the parser as a
     * NumberFormatException). Each row: the source % the column % the explanation.
     */
    @Training.SkipTraining(reason = "asserts the parser DIAGNOSTIC of deliberately malformed input; the last two columns are the expected column and explanation, not an evaluation")
    @ParameterizedTest
    @CsvSource(value = {
            "]                                                  % 1  % unexpected ']'",
            "0.plus{5}(1).sum?place=[<ws://localhost:1111>]()   % 23 % unexpected '='",
            "x -> 3{-1}; *x                                     % 7  % expected an obj",
            "2{5,3}                                             % 3  % error at line 1, col 3: c min is greater than c max: 5 > 3",
            "2{99999999999999999999}                            % 3  % error at line 1, col 3: a coefficient body — {int,int}, {,int}, {int,}, {int}, or a sugar encoding such as {*}, {**}, {?}, {??}, {+}",
    }, delimiter = '%', quoteCharacter = '~')
    void testAFailureWhereNoQuoteOpenedNamesNoQuote(final String code, final int column, final String explanation) {
        final Obj parsed = mParser.parse(code);
        assertTrue(parsed.isFail(), () -> code + " must fail to parse: " + parsed);
        final mParser.ParseFault fault = mParser.faultOf(parsed);
        final String message = fault.getMessage();
        assertEquals(column, fault.column(), () -> "the column of: " + message);
        assertEquals(explanation, message.substring(message.lastIndexOf('\n') + 1).trim(), () -> "the diagnostic: " + message);
    }

    @Test
    public void testPickOutOfRangeUsesDesignedText() {
        // pick() is the inst-chain token accessor — an out-of-range ask is a
        // malformed parse structure, not an IndexOutOfBounds to be shown
        final MTronException ex = assertThrows(MTronException.class, () -> mParser.pick(List.of(1, 2, 3), 5),
                                               "an out-of-range pick must fail");
        assertTrue(ex.getMessage().contains("token list end — asked for token 5 of 3"),
                   "the designed text should name the ask and the list, got: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("IndexOutOfBounds"),
                    "a raw java exception name must not leak, got: " + ex.getMessage());
        assertTrue(java.util.Objects.equals(mParser.pick(List.of(1, 2, 3), 1), 2),
                   "an in-range pick must still return the token");
    }

    /**
     * A keyed branch call keeps the caller's keys: the arguments are a rec (not a list of rels), so each key
     * names a place and its value is the program. An ordered call is the same instruction — the local branch.
     */
    @Test
    public void testBranchRelations() {
        final Inst keyed = mParser.parse("start(1).plus(2).branch(a => 23, b => plus(100))")
                .asCall().tryToInst().insts().getLast();
        assertEquals(BRANCH_INST_TID, keyed.tid().basePath());
        assertTrue(keyed.args().isRec(), "keyed branch args are a rec");
        assertEquals(2, keyed.args().count());
        final var routes = keyed.args().asRec().recValue();
        assertEquals(jnt(23), routes.get(uri("a")), "a value member rides as the value; keys=" + routes.keySet());
        assertTrue(routes.get(uri("b")).isCall(), "a call rides as a program; keys=" + routes.keySet());
        final Inst ordered = mParser.parse("start(1).plus(2).branch(plus(4), plus(10))")
                .asCall().tryToInst().insts().getLast();
        assertEquals(BRANCH_INST_TID, ordered.tid().basePath());
        assertTrue(ordered.args().isLst(), "an ordered call is the positional branch");
        assertEquals(2, ordered.args().count());
    }

    /**
     * THE EMPTY URI WITH A QUERY READS BACK (Marko, 2026-12-03): <?hop=0> is a uri the serializer writes, the empty
     * address with a query (a placed write shipped to a peer printed it), so it parses, and what it prints parses to it.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "<?hop=0>             % hop % 0",
            "<?a=1&b=2>           % b   % 2",
            "<{2}?hop=0>          % hop % 0",
    }, delimiter = '%')
    public void testTheEmptyUriWithAQueryReadsBack(final String text, final String key, final String value) {
        final Obj parsed = ObjmtronSerializer.parse(text.trim());
        AbstractMetatronTest.checkEquality(LOG, jnt(0), jnt(parsed.uriValue().segmentLength()), true);
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse(value.trim()), ObjmtronSerializer.parse(parsed.uriValue().q(key.trim())), true);
        AbstractMetatronTest.checkEquality(LOG, parsed, ObjmtronSerializer.parse(parsed.toString()), true);
    }

    /**
     * A TYPE ALONE IS NO DOMAIN (Marko, 2026-12-19): abc?x{*}() could read x{*} as the domain or x as a query key, so it
     * is refused, and the domain is written after <=. A coefficient alone is still the domain, as no key is one, and a
     * plain word is still the query key it is. Each row: a written form % whether it parses.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "abc?x{*}()          % false",
            "abc?#{*}()          % false",
            "abc?x{*}&hop=0()    % false",
            "abc?<=x{*}()        % true",
            "abc?{*}()           % true",
            "abc?block()         % true",
    }, delimiter = '%')
    public void testATypeAloneIsNoDomain(final String code, final boolean parses) {
        final Obj parsed = mParser.parse(code.trim());
        checkEquality(LOG, bool(parses), bool(!parsed.isFail()), true);
        // the refusal is what refuses, naming the written form to write: a parse failing on anything else does not pass
        if (!parses)
            assertTrue(parsed.asFail().message().contains("could be the domain or a query key: write the domain ?<="),
                       parsed.asFail().message());
    }
}
