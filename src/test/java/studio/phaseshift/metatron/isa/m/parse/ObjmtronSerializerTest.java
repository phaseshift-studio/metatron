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

package studio.phaseshift.metatron.isa.m.parse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractSerializerTest;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.HOP;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.ID_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.PLUS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class ObjmtronSerializerTest extends AbstractSerializerTest<String> {
    public ObjmtronSerializerTest() {
        super(ObjmtronSerializer.single(), null, null);
    }

    @Test
    void testDeclarationKeepsItsExplicitRange() {
        final Obj declaration = ObjmtronSerializer.parse("inst?#{*}<=rec(row=>rec::T){ *row.rng() }");
        final String wire = ObjmtronSerializer.single().write(declaration);
        final Obj restored = ObjmtronSerializer.parse(wire);
        assertEquals(declaration.tid().rng(), restored.tid().rng(), wire);
    }

    /**
     * AN ADDRESSED URI SURVIVES THE WIRE. The inherited corpus is TEXT IN, TEXT OUT, so it can only contain written forms
     * the parser already accepts — and a bare uri carrying a vid was not one of them: {@code @} was a legal bare-uri
     * character, so {@code /wire/noobj@<a3f91c2b>} read back as ONE uri whose value ended in {@code @}, the address
     * swallowed into the value. That is a wire-wide hole (any uri read from an address and re-sent lost its vid) that
     * only a JAVA-BUILT case can express, which is why this row could not live in {@link #testSerializeDeserializeObj}'s
     * corpus and why the round trip's absent-answer mark depended on it.
     */
    @Test
    void testAnAddressedUriKeepsItsAddress() {
        final Obj addressed = uri(f("/mtron/test")).selfVID(f("a3f91c2b"));
        final String text = ObjmtronSerializer.single().write(addressed);
        LOG.debug("an addressed uri on the wire: %s", text);
        checkEquality(LOG, addressed, ObjmtronSerializer.single().read(text), true);
        idem(addressed);
        // a vid holding a character the bare reader refuses is written bracketed, and the vid's brackets read it as a
        // value's do (Marko, 2026-12-25): an answer addressed by its title, placed (a vid's query is read only inside
        // its own brackets)
        final Obj titled = uri(f("/mtron/test")).selfVID(f("/wiki/Robertson–Seymour_(theorem)?hop=0"));
        assertEquals("/mtron/test@</wiki/Robertson–Seymour_(theorem)?hop=0>", ObjmtronSerializer.single().write(titled));
        checkEquality(LOG, titled, ObjmtronSerializer.single().read(ObjmtronSerializer.single().write(titled)), true);
        idem(titled);
    }

    /**
     * AN ADDRESSED RELATION KEEPS ITS ADDRESS: its vid stands after its parentheses, {@code (a=>b)@/mtron/rel}, as a
     * typed relation's type stands before them (Marko, 2026-12-27: a type binds tighter than a relation). Written
     * bare, {@code a=>b@/mtron/rel} read back with the vid on the range. Built in Java, as a literal with a vid is
     * constructed where it is read.
     */
    @Test
    void testAnAddressedRelationKeepsItsAddress() {
        final Obj addressed = rel(uri("a"), uri("b")).selfVID(f("/mtron/rel"));
        assertEquals("(a=>b)@/mtron/rel", ObjmtronSerializer.single().write(addressed));
        checkEquality(LOG, addressed, ObjmtronSerializer.single().read(ObjmtronSerializer.single().write(addressed)), true);
        idem(addressed);
    }

    /**
     * THE TWO POSITIONS ARE ONE WRITTEN FORM: a value that carries an {@code @} is written wrapped, and the vid postfix
     * goes OUTSIDE the brackets — {@code <user@mail>@abc}. The wrapped form closes at {@code >}, so the postfix can
     * never be read as part of the value: no {@code @} fighting, and user-info comes back without the bare-uri
     * charset having to allow it.
     * <p>
     * THE VALUE HERE HAS NO DOT ON PURPOSE. A dotted value would be bracketed for the dot's sake alone, and this
     * test would then pass even if the {@code @} rule were deleted; {@code user@mail} can only be bracketed because
     * of its {@code @}, which is what makes the assertion a guard rather than a description.
     */
    @Test
    void testAUserInfoUriCarriesAVidOutsideItsBrackets() {
        final Obj addressed = uri(f("user@mail")).selfVID(f("abc"));
        final String text = ObjmtronSerializer.single().write(addressed);
        LOG.debug("an addressed user-info uri on the wire: %s", text);
        assertEquals("<user@mail>@abc", text, "the value is wrapped and the vid sits outside the brackets");
        final Obj read = ObjmtronSerializer.single().read(text);
        assertEquals(f("abc"), read.vid(), "the vid comes back outside the brackets");
        checkEquality(LOG, addressed, read, true);
        idem(addressed);
    }

    /**
     * A URI THAT CARRIES A QUERY IS WRITTEN BRACKETED (Marko, 2026-12-01: "humans will see the < >, but not have to type
     * them"). A bare query reads on to the next delimiter, so a vid after it was read into its last value:
     * {@code /a?b=1@t} read back as the one uri {@code </a?b=1@t>}. And a vid reads no query bare, so a reply tagged with
     * a placed address, {@code @/V/0x4b845e73?hop=0}, read back as the vid {@code /V/0x4b845e73} and an is sugar that
     * failed at its {@code =}; bracketed, a vid reads its query. A counted arrow crosses the wire with its trip's tag on
     * its last element, where the wire keeps a rel's (machInstSet.Helper.tagged). A uri that brackets for another reason
     * as well (a dot) is bracketed once, a vid with no query stays bare, and a type's name brackets as a value does. Each
     * row: what a human types % the wire.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '`', value = {
            "/a?b=1                                   % </a?b=1>",
            "[x=>/a?b=1]                              % [x=></a?b=1>]",
            "</a?b=1>@t                               % </a?b=1>@t",
            "[x=></a?b=1>@t]                          % [x=></a?b=1>@t]",
            "5@</V/0x4b845e73?hop=0>                  % 5@</V/0x4b845e73?hop=0>",
            "[marko=>josh]@</t/0x4b845e73?hop=0>      % [marko=>josh]@</t/0x4b845e73?hop=0>",
            "/a/b@</t/0x4b845e73?trip=3&hop=0>        % /a/b@</t/0x4b845e73?trip=3&hop=0>",
            "{2}(marko=>josh@</t/0x4b845e73?hop=0>)   % {2}(marko=>josh@</t/0x4b845e73?hop=0>)",
            "5@</a.b?hop=0>                           % 5@</a.b?hop=0>",
            "5@/V/0x4b845e73                          % 5@/V/0x4b845e73",
            "int?b=1::T                               % <int?b=1>::T",
    })
    void testAUriThatCarriesAQueryIsWrittenBracketed(final String typed, final String wire) {
        final Obj value = ObjmtronSerializer.single().read(typed);
        assertFalse(value.isFail() || value.isNoObj(), () -> "the row read as " + value + ": " + typed);
        assertEquals(wire, ObjmtronSerializer.single().write(value));
        idem(value);
    }

    /**
     * A LOCATION CROSSES THE WIRE AS IT READS (docs/design/furi-location-data.md): a machine part is written in the normal
     * form, bare when it leads with its anchor ({@code ::}, {@code ~::}, {@code //host::}), so a location, a variable and
     * a vid naming a machine read back as written. One led by a transport, a span, a point, a branch and data holding a
     * {@code ::} (a file name, {@code Data::Dumper}) are bracketed, and a name before {@code ::} is still a type. A vid
     * the writer wrote and the parser misread would silently retype its obj, so every row round-trips strictly
     * ({@link #idem}). Each row: what a human types % the wire.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '`', value = {
            "::a::b::                   % ::a::b::",
            "::a::proc/fail        % ::a::proc/fail",
            "::                         % ::",
            "~::c::/x                   % ~::c::/x",
            ":::c                       % :::c",
            "::a:::c/d                  % ::a:::c/d",
            "//0::a::/x                 % //0::a::/x",
            "//0:::c                    % //0:::c",
            // a relative uri writes a namespace prefix in its first segment (Marko, 2026-12-21: "//1:::fs:asfas")
            "<:::fs:abc>                % :::fs:abc",
            "<//0:::g:V/1>              % //0:::g:V/1",
            "<//1::a::b:::fs:x>         % //1::a::b:::fs:x",
            "<ws://h:8555:::x>          % <ws://h:8555:::x>",
            "//0::                      % //0",
            "<ws://h:8555::a::>         % <ws://h:8555::a::>",
            "</pod/Data::Dumper>        % </pod/Data::Dumper>",
            "<::a::/x::b>               % <::a::/x::b>",
            "//a::b::c::/x/y//z         % //a::b::c::/x/y//z",
            "//0//1::b::/x              % <//0//1::b::/x>",
            "<//a::b::/c/d//.//e>       % <//a//e::b::/c/d>",
            "<{2}::a::>                 % <{2}::a::>",
            "::a{2}                     % <::a{2}>",
            "::a::{b,c}::               % <::a::{b,c}::>",
            "nat::29@::a::b::/age       % nat::29@::a::b::/age",
            "int{4}::T@::a::            % int{4}::T@::a::",
            "x@//0::c::/y               % x@//0::c::/y",
            "5@:::c                     % 5@:::c",
            "[a=>::a::b::,b=>~::c::]    % [a=>::a::b::,b=>~::c::]",
            "nat::29                    % nat::29",
            // a located TYPE NAME is bracketed before its ::T: after a location's data ::T is data (ruling 6), and after
            // a part's label a machine's label (ruling 11), so a space's schema type crosses as <…>::T
            "<::mem/space/x/instset/person>::T % <::mem/space/x/instset/person>::T",
            "<::a::proc>::T             % <::a::proc>::T",
    })
    void testALocationCrossesTheWireAsItReads(final String typed, final String wire) {
        final Obj value = ObjmtronSerializer.single().read(typed.trim());
        assertFalse(value.isFail() || value.isNoObj(), () -> "the row read as " + value + ": " + typed);
        assertEquals(wire.trim(), ObjmtronSerializer.single().write(value));
        idem(value);
    }

    /**
     * A URI THAT REALLY CARRIES AN {@code @} IS WRITTEN WRAPPED — the other half of the same rule: {@code @} is not a
     * bare-uri character (it is the vid separator), so the writer has to wrap such a value, and the wrapped form still
     * parses. User-info in an authority is the case that will need this for real. So is a value holding any character
     * the bare reader refuses (Marko, 2026-12-25): the brackets read every character but a control and the uri's own
     * delimiters, so the writer wraps it and the text is asserted whole.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/mtron/test                       % /mtron/test",
            // no dot in either value: the brackets can only come from the '@' (a dotted value is bracketed for the
            // dot's sake, which would hide a deleted '@' rule)
            "user@mail                         % <user@mail>",
            "ws://user@host:8555/mtron         % <ws://user@host:8555/mtron>",
            "user@domain.com                   % <user@domain.com>",
            "ws://user@domain.com:8555/mtron   % <ws://user@domain.com:8555/mtron>",
            // the uri of a hole, the uri ring's zero: bare, noobj is the stream's zero, noobj{0}
            "noobj                             % <noobj>",
            // A <true> IS A URI, A true A BOOL (Marko, 2026-12-25): the bare reader takes a literal's keyword before any
            // uri, at the head of a longer word too, so true and false read back as bools and trueform, falsehood and
            // noobjx did not parse
            "true                              % <true>",
            "false                             % <false>",
            "trueform                          % <trueform>",
            "falsehood                         % <falsehood>",
            "noobjx                            % <noobjx>",
            // a wiki-graph peer's answer holding an en dash failed to parse at home, bare and bracketed, while a(b), a;b,
            // a|b, a^b and a,b read back bare as a call, a statement, an or, a swap and two uris. A letter stays bare;
            // one outside the BMP is wrapped, as the reader tests each UTF-16 unit; and inside the brackets a - before
            // the closing > is data
            "Robertson–Seymour_theorem         % <Robertson–Seymour_theorem>",
            "Graph_(discrete_mathematics)      % <Graph_(discrete_mathematics)>",
            "a;b                               % <a;b>",
            "a|b                               % <a|b>",
            "a^b                               % <a^b>",
            "a,b                               % <a,b>",
            "a𝔸b                               % <a𝔸b>",
            "Dénes_Kőnig                       % Dénes_Kőnig",
            "a.b-                              % <a.b->",
            // a uri led by a sugar's character is wrapped (Marko, 2026-12-25): bare, -ism read back as minus(ism) and -5
            // as the int, *a as a read, !a as a and _id as no obj at all; the brackets read each, a leading - too
            "-ism                              % <-ism>",
            "-5                                % <-5>",
            "*a                                % <*a>",
            "!a                                % <!a>",
            "_id                               % <_id>",
    }, delimiter = '%')
    void testAUriIsWrittenWithAnUnambiguousWrittenForm(final String value, final String expected) {
        final Obj written = ObjmtronSerializer.parse(expected).apply();
        checkEquality(LOG, uri(f(value)), written, true);
        assertEquals(expected, ObjmtronSerializer.single().write(uri(f(value))));
        checkEquality(LOG, uri(f(value)), ObjmtronSerializer.single().read(ObjmtronSerializer.single().write(uri(f(value)))), true);
        idem(uri(f(value)));
    }

    /**
     * STRINGS ON THE WIRE: every quoting structure a str can be written in has to survive {@code write()}→{@code read()}.
     * <p>
     * A str is carried by QUOTING, not by escaping, so the whole risk is a value that can write its own closing
     * delimiter: {@code """} in the content must not end the render early, and a quote at the very end must not leave
     * it unbalanced. The corpus is the mtron LITERAL itself — empty, one character, blank space at either end, an
     * apostrophe, a double quote, both at once, and the wire's own triple-quote delimiter inside the value — because
     * a row the reader cannot express would be testing the corpus, not the wire.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "''",                                     // empty
            "'a'",                                    // one character
            "' '",                                    // one blank
            "'  x  '",                                // blank space at both ends
            "'a b c'",                                // spaces inside
            "\"\"\"abc\"\"\"",                        // triple quoted
            "\"it's\"",                               // an apostrophe, double quoted
            "'say \"hi\"'",                           // double quotes, single quoted
            "\"\"\"it's a \"quoted\" word\"\"\"",     // both quote kinds at once
            "'\"\"\"'",                               // the value IS the triple-quote delimiter
            "'a\"\"\"b'",                             // the delimiter inside the value
            "'ends in a quote\"'",                    // one quote at the very end
            "'\\\\'",                                 // a backslash
            "'\\n'",                                  // backslash-n: two characters, as a regex or a path carries
            "'it\\'s'",                               // the delimiter escaped, as only the fallback form needs
            "\"say \\\"hi\\\"\"",                     // a double quote escaped
            "'a\\\\b'",                               // an escaped escape character
            "'\\\\s'",                                // an unknown escape is NOT decoded: it stays backslash-s
            "'trailing\\\\'",                         // a backslash at the very end
            "'{}[](),%#><@!?'",                       // punctuation that doubles as syntax everywhere else
    })
    void testAStringKeepsEveryQuotingStructureAcrossTheWire(final String literal) {
        final Obj parsed = ObjmtronSerializer.parse(literal).apply();
        assertTrue(parsed.isStr(), () -> "not a str literal: " + literal);
        final String wire = ObjmtronSerializer.single().write(parsed);
        LOG.debug("testing {{b}}%s{{/b}} serialized to {{b}}%s{{/b}}", literal, wire);
        assertEquals(parsed, ObjmtronSerializer.single().read(wire),
                () -> "wire form '" + wire + "' did not read back as the value it wrote");
        idem(parsed);
    }

    /**
     * THE CASE NO LITERAL CAN EXPRESS: a value carrying an apostrophe, a double quote, AND the triple-quote delimiter
     * — {@code it's """ here}. No single-, double- or triple-quoted literal writes it (that is why it cannot be a CSV
     * row: the corpus is literals, and this is the value Python's <code>'''</code>/<code>"""</code> problem leaves to
     * escaping). The writer must still render a value the reader gets back unchanged; if it cannot, this is the row
     * that says so.
     */
    @Test
    void testAStringWithBothQuoteKindsAndTheWireDelimiter() {
        final Obj value = str("it's \"\"\" here");
        final String wire = ObjmtronSerializer.single().write(value);
        LOG.debug("a mixed-quote string on the wire: %s", wire);
        assertEquals(value, ObjmtronSerializer.single().read(wire),
                () -> "wire form '" + wire + "' did not read back as the value it wrote");
        idem(value);
    }

    /**
     * A SPANNED INSTRUCTION KEEPS ITS SPAN ACROSS THE WIRE. The span is the instruction's LEADING coefficient
     * ({@code {m,n}op}) and the parser reads it back into the tid's span; {@code basePath()} carries no coefficient, so
     * the writer dropped it — a branch lane's narrowed share printed (and could be re-read) as the whole run. The round
     * trip is the assertion: the text must carry the span AND read back as the code it wrote.
     */
    @Test
    void testASpannedInstructionKeepsItsSpanAcrossTheWire() {
        final Obj code = ObjmtronSerializer.parse("start(0).{0,4}plus(1).sum()").asCode();
        final String wire = ObjmtronSerializer.single().write(code);
        LOG.debug("a spanned chain on the wire: %s", wire);
        assertTrue(wire.contains("{0,4}"), () -> "the span is written: " + wire);
        // READ IS THE WIRE'S OWN READER: a code expression is applied, so the round trip is the parser's code (the
        // text is a program, and reading it as a value would run it).
        checkEquality(LOG, code, ObjmtronSerializer.parse(wire).asCode(), true);
        idem(code);
    }

    /// /////////////////////////////////////////////////////////////////////////////////////
    /// STRICTNESS: NO COEFFICIENT IS LOST OR CORRUPTED ON THE WIRE
    ///
    /// An obj carries two coefficients (span-and-point-coefficient-algebra.md): a POINT, its point coefficient ({c}x on a value,
    /// op{c} on an instruction), and a SPAN, its extent (x{n} on a value, {n}op on an instruction). The writer is
    /// rewritten often, and each time it can drop one without a single test failing: the 11-12 fix restored an
    /// instruction's span, the point stayed dropped, and law_shard's lanes, which reach their peers as text, ran
    /// unpointed for five days. Every row below, as every row this class writes, runs through idem(): every writer read
    /// back by every reader, the read obj EQUAL and node for node the same (nodes(): whole tid, span, point and vid),
    /// and the text a fixpoint. A coefficient lost anywhere in the tree fails at the node it was lost at, even if
    /// equality were ever loosened.
    /// /////////////////////////////////////////////////////////////////////////////////////

    /**
     * AN INSTRUCTION KEEPS EVERY COEFFICIENT ACROSS THE WIRE: a point alone and twice in a chain (the chain the peers
     * answered {@code {3}69} for {@code {9}69}), negative and ranged, on an instruction with no arguments, beside a query
     * and under a span; a span exact, negative, ranged and open; and either inside a branch, a rec value, a lst and a
     * nested code, which is where a lane is held. The written fragment, where a row states one, must appear in the text
     * as written: a point trails the name and precedes the query, the one place the parser reads it back. A ranged
     * coefficient states none, as its written form is the coefficient's own to choose; the round trip still asserts it.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start(1).plus{3}(34)                         % plus{3}(34)",
            "start(1).plus{3}(34).plus{3}(34)             % plus{3}(34)",
            "start(1).plus{-1}(34)                        % plus{-1}(34)",
            "start(1).plus{?}(2)                          %",
            "start(5).id{3}()                             % id{3}()",
            "start(1).plus{3}?hop=0(34)                   % plus{3}?hop=0(34)",
            "start(1).{2}plus(34)                         % {2}",
            "start(5).{-2}plus(1)                         % {-2}",
            "start(0).{0,4}plus(1)                        % {0,4}",
            "start(0).{*}plus(1)                          %",
            "start(1).{2}plus{3}(34)                      % plus{3}(34)",
            "start(1).{2,3}plus{3}(1)                     % plus{3}(1)",
            "start(5).{-1}plus{3}(1)                      % plus{3}(1)",
            "start(5).branch(plus{2}(34),mult{3}(2))      % mult{3}(2)",
            "start([a=>plus{2}(34)])                      % plus{2}(34)",
            "start([plus{2}(34),mult{3}(2)])              % mult{3}(2)",
            "start([a=>start(1).plus(34).plus{3}(34)])    % plus{3}(34)",
            // A SUGAR CARRIES NO COEFFICIENT: *a stays *a, while a spanned or pointed deref is written canonically
            "start(1).*a                                  % *a",
            "start(1).{2}*a                               % from(a)",
            "start(1).from{3}(a)                          % from{3}(a)",
            "start(1).{2}!*a                              %",
            "start(1).auto_from{3}(a)                     %",
            "start(1).{2}!@a                              %",
            "start(1).auto_at{3}(a)                       %",
            "start(1).{2}!a                               %",
            "start(1).{2}from?int{+}<=(a)                 %",
    }, delimiter = '%')
    void testAnInstructionKeepsEveryCoefficientAcrossTheWire(final String source, final String written) {
        final Obj parsed = ObjmtronSerializer.parse(source);
        // A PROGRAM IS A CALL: a one-instruction program (start([a=>...])) parses to the instruction itself, not a code
        assertTrue(parsed.isCall() && !parsed.isNoObj(), () -> "the row parsed as " + parsed + ", not a program: " + source);
        final Code code = parsed.asCode();
        final String wire = ObjmtronSerializer.single().write(code);
        LOG.debug("testing {{b}}%s{{/b}} on the wire as {{b}}%s{{/b}}", source, wire);
        if (null != written)
            assertTrue(wire.contains(written.trim()), () -> "the coefficient is written as " + written.trim() + ": " + wire);
        idem(code);
    }

    /**
     * A PROGRAM IS WRITTEN AS IT READS BACK. A REL ARGUMENT IS WRITTEN WRAPPED (Marko, 2026-11-27): the parser reads a bare
     * a=>b in an argument as a keyed one, so a positional rel is written (a=>b), and the program reads back as written. A
     * cut ships its lhs as start(lhs), so a rel lhs written bare reached a peer as a keyed call, and the lane ran on a
     * uri. A keyed call stays bare. A SUGAR'S QUERIED URI IS WRITTEN BRACKETED (Marko, 2026-11-30): a sugar ends at its
     * uri, and a bare query value reads on to the next delimiter, which a chain's dot is not, so a lane's placed read
     * written bare read back at its peer as the one address /r/g?hop=0./m/inst/sum(), and the peer placed it again.
     * Each sugar that ends at a uri keeps its sugar and brackets the query, wherever it is written; an address with no
     * query stays bare. Since 2026-12-01 every queried uri is written bracketed, an argument and a rec value too
     * (testAUriThatCarriesAQueryIsWrittenBracketed), and reads back bare or bracketed alike.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start((a=>b))                                % start((a=>b))",
            "start((a=>b=>c))                             % start((a=>(b=>c)))",
            "start((a=>b)).mult((b=>c))                   % mult((b=>c))",
            "start(1).plus(2).start((a=>b))               % start((a=>b))",
            "start(4).partition(mod(2) => {?0 => plus(1)}) % partition(/m/inst/mod(2)=>",
            "*</r/g?hop=0>.sum()                          % *</r/g?hop=0>.",
            "*</r/g?hop=0>.mult(*</r/g?hop=0>).sum()      % mult(*</r/g?hop=0>)",
            "*</r/g?hop=0&incrq>.count()                  % *</r/g?",
            "!*</a?x=1>.plus(1)                           % !*</a?x=1>.",
            "!@</a?x=1>.plus(1)                           % !@</a?x=1>.",
            "!</a?x=1>.plus(1)                            % !</a?x=1>.",
            "*</r/g?hop=0>                                % *</r/g?hop=0>",
            "*/r/g.sum()                                  % */r/g.",
            "start([op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,id=>1]) % op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,",
            // A POINTER ARGUMENT IS WRITTEN AS A POINTER (Marko, 2026-12-29: |(|!*a) is block(!*a)), as one in a rec is:
            // the writer reads no pointer, runs no code that starts with one and runs no initial instruction
            "|(|!*a)                                      % /m/inst/block(/m/inst/block(!*a))",
            "start(1).block(!*a)                          % block(!*a)",
            "start(1).plus(!*a)                           % plus(!*a)",
            "start(1).block(!@a)                          % block(!@a)",
            "start(1).block(!a)                           % block(!a)",
            "start(1).plus(!*a.plus(1))                   % plus(!*a./m/inst/plus(1))",
            "start({!*a,!*b})                             % start({!*a,!*b})",
            "start(1).block(start?int<={0}(5))            % block(/m/inst/start?",
            "start(</r/g?hop=0>).count()                  % start(</r/g?hop=0>).",
            "start([a=></r/g?hop=0>,b=>1])                % a=></r/g?hop=0>,",
            "start(/r/g?hop=0).count()                    % start(</r/g?hop=0>).",
            // a bare location is an argument like any uri (docs/design/furi-location-data.md)
            "start(1).move(::a::b::).plus(1)              % (::a::b::).",
            "start(1).move(//0::a::).plus(1)              % (//0::a::).",
            "start(1).move(~::c::).plus(1)                % (~::c::).",
            "*::a::b::/x.count()                          % *::a::b::/x.",
            "*::a::proc/fail.count()                 % *::a::proc/fail.",
            // a bracket never opens on = (Marko, 2026-12-25): <= is the typing arrow, and a bracket's characters would
            // read on from it to the next >, an argument's => or a >> after the arguments
            "inst?<=uri(x=>uri::T){x}                     % ?<=/m/uri(x=>uri::T){x}",
            "start(1).plus?<=int(2)>>a                    % plus?<=/m/int(2)",
    }, delimiter = '%')
    void testAProgramIsWrittenAsItReadsBack(final String source, final String written) {
        final Obj parsed = ObjmtronSerializer.parse(source);
        assertTrue(parsed.isCall() && !parsed.isNoObj(), () -> "the row parsed as " + parsed + ", not a program: " + source);
        final Code code = parsed.asCode();
        final String wire = ObjmtronSerializer.single().write(code);
        assertTrue(wire.contains(written.trim()), () -> "written as " + written.trim() + ": " + wire);
        idem(code);
    }

    /**
     * A VALUE KEEPS EVERY COEFFICIENT ACROSS THE WIRE, through the wire's own writer and reader: a point positive,
     * negative and ranged, a span curled on the value, both at once, on a str and on a uri, and a location's point after
     * its last host, a route's too; a point at a lst slot and a
     * span laid along one, a point in a rec value and on a whole lst; and a type's point, and the slot point coefficient and slot run
     * of a lst type.
     */
    @ParameterizedTest
    // THE DELIMITER IS NOT THE COMMA: a lst row ([{2}3,4]) split on ',' reached the method as the unclosed [{2}3, a parse
    // fail, and a fail round-trips as itself, so the row was green and tested nothing
    @CsvSource(delimiter = '%', quoteCharacter = '`', value = {
            "{3}5",
            "{-1}5",
            "{?}3",
            "5{3}",
            "{2}5{3}",
            "{-1}5{4}",
            // a span range on a value (Marko, 2026-12-28), as the writer writes it
            "2{2,3}",
            "2{?}",
            "2{+}",
            "{2}5{2,3}",
            "{3}'a'",
            "{2}a/b",
            // a location's point, written after its last host
            "<//a{2}>",
            "<//a//b{2}>",
            "<ws://h//b{2}>",
            "[{2}3,4]",
            "[3{2}]",
            "[a=>{3}5]",
            "{2}[1,2]",
            "int{3}::T",
            "lst[{2}int]::T",
            "lst[int{2}]::T",
            // A TYPE'S PREDICATE STACK SURVIVES THE WIRE, in the written form Marko writes and in the written form the writer
            // emits for it. Both rows are percent::T's description — percent is a VID on this int type, and the
            // strict-typer check that died on 2026-11-25 read exactly this stack (its FILTER behavior is stated in
            // mathInstSetTest, in the same two written forms). A writer that dropped the bracket would answer a bare
            // int::T, a DIFFERENT type, so idem's type comparison fails rather than passing on a name that parses.
            "int::T[is(and(gte(0),lte(100)))]",
            "int::T[?is(and(gte(0),lte(100)))]",
    })
    void testAValueKeepsEveryCoefficientAcrossTheWire(final String literal) {
        // THE OBJ IS WHAT READING THE ROW GIVES, as ObjmtronSerializerPurityTest reads its rows (1f14fff4a): applying
        // the parse runs a type as a filter on nothing, so the three type rows were noobj and idem compared noobj with
        // noobj. A row that names something must not evaluate to nothing, or to a fail.
        final Obj value = ObjmtronSerializer.single().read(literal);
        assertFalse(value.isFail() || (value.isNoObj() && !ObjmtronSerializer.parse(literal).isNoObj()),
                () -> "the row read as " + value + ", so its round trip tests nothing: " + literal);
        final String wire = ObjmtronSerializer.single().write(value);
        LOG.debug("testing {{b}}%s{{/b}} on the wire as {{b}}%s{{/b}}", literal, wire);
        idem(value);
    }

    /**
     * A BULKED FAIL KEEPS ITS COUNT ACROSS THE WIRE (Marko, 2026-12-21): the writer writes three fails of one message as
     * {@code fail{3}::[…]}, and the reader took that for a type it could not build ("is not a fail{3}::T"), so the fails
     * a peer answered in bulk reached the caller as a parse error. Read, written and read again, each written form of the
     * name is the same fail, its count kept.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '`', value = {
            "fail{3}::['boom']                       % 3",
            "/m/fail{3}::['boom']['root cause']      % 3",
            "fail{3}::['boom']@<a3f91c2b>            % 3",
            "fail{0}::['boom']                       % 0",
    })
    void testABulkedFailKeepsItsCountAcrossTheWire(final String literal, final long count) {
        final Obj fail = ObjmtronSerializer.parse(literal);
        assertEquals(cInt.of(count), fail.c(), () -> literal + " read as " + fail);
        // a fail counted zero is the zero, as every {0} is
        if (0L == count)
            checkEquality(LOG, noobj(), fail, true);
        else
            idem(fail);
    }

    /**
     * A TYPED ARROW'S LEADING COEFFICIENT IS ITS TYPE'S SPAN (Marko, 2026-12-09): {span}type{point}, as a type obj and an
     * instruction read theirs, so {@code {-1}created::(lop=>marko)} is an arrow of created's converse and
     * {@code created{-1}::(lop=>marko)} the arrow's point, its additive inverse. The writer prints a typed value's tid
     * that way, and a reader that took the leading coefficient for the point read the converse back as the negation.
     * A round trip of the literal alone could not show it, as that misreading is a fixpoint too: the reading is
     * asserted, then the round trip.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{-1}created::(lop=>marko)       % -1 % 1",
            "created{-1}::(lop=>marko)       % 1  % -1",
            "{-1}created{3}::(lop=>marko)    % -1 % 3",
            "{2}knows::(a=>c)                % 2  % 1",
            "{-1}created::(a=>(b=>c))        % -1 % 1",
            "{-1}(lop=>marko)                % 1  % -1",
            "(lop=>marko)                    % 1  % 1",
    })
    void testATypedArrowsLeadingCoefficientIsItsTypesSpan(final String literal, final long span, final long point) {
        final Obj arrow = ObjmtronSerializer.single().read(literal);
        assertTrue(arrow.isRel(), () -> "the row read as " + arrow + ", no arrow: " + literal);
        assertEquals(cInt.of(span), arrow.tid().s(), () -> "the span " + literal + " reads as");
        assertEquals(cInt.of(point), arrow.tid().p(), () -> "the point " + literal + " reads as");
        idem(arrow);
    }

    /**
     * A URI'S OWN POINT IS WRITTEN INSIDE ITS BRACKETS (Marko, 2026-11-24: "< > is important here so you can delineate
     * the locus of the coefficient"). In the notation a value is {point}value{span}, so a bare trailing {n} is the place
     * of a span (Marko reads {@code a/b/c{2}} as {@code a/b/c/a/b/c}), and the writer never puts a point there. The
     * point a uri's path carries, a sum's point coefficient among them ({@code /a + /a}), is written as the fURI writes it, inside
     * {@code < >}, and the obj's coefficient stays before the brackets. The parser still reads a bare uri's trailing
     * brace as its point, so the bare written form reads back as the same obj and a round trip alone could not tell the two
     * apart: the whole text is asserted.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '`', value = {
            // a sum's point coefficient is the path's own point: <a/b/c> + <a/b/c> was written a/b/{2}c
            "a/b/c + a/b/c             % <a/b/{2}c>",
            "/a + /a + /a              % </{3}a>",
            "<a/b/{2}c>                % <a/b/{2}c>",
            "<a/{-1}b>                 % <a/{-1}b>",
            "<a/{2,3}b>                % <a/{2,3}b>",
            // past the data a // is data, so the brace after it is the path's point, kept across the wire
            "</a//{2}>                 % </a//{2}>",
            // the obj's coefficient before the brackets, the path's point inside them
            "{3}<a/{2}b>               % {3}<a/{2}b>",
            // the brackets travel with the uri into a lst slot and a rec value
            "[<a/{2}b>,a/b]            % [<a/{2}b>,a/b]",
            "[k=><a/{2}b>]             % [k=><a/{2}b>]",
            // what needs no brackets stays bare: a plain path, and one counted by the obj's own point
            "a/b/c                     % a/b/c",
            "{2}a/b                    % {2}a/b",
            // a uri holds no span: one it takes is its power, written as a path (<a.b>{3} and ab{3} before, the
            // first reading back as the power and the second as a point)
            "'a.b'{3}.as(uri::T)       % <a.b/a.b/a.b>",
            "'ab'{3}.as(uri::T)        % ab/ab/ab",
            "<a/b>{2}                  % a/b/a/b",
            // a span range is the sum of its powers, whose written forms the writer brackets: a factored sum, a point on
            // each power, the obj's point before the brackets, and the unit as an empty member
            "<a>{1,2}                  % <a{,/a}>",
            "<a/{2}b>{1,2}             % <a/b{{2},{4}/a/b}>",
            "{2}<a>{1,2}               % {2}<a{,/a}>",
            "<rev>{0,2}                % <{,rev,rev/rev}>",
            "<http://m.com/a>{0,1}     % <{,http://m.com/a}>",
    })
    void testAUrisOwnPointIsWrittenInsideItsBrackets(final String source, final String written) {
        final Obj value = ObjmtronSerializer.single().read(source);
        assertFalse(value.isFail() || value.isNoObj(), () -> "the row read as " + value + ", so it tests nothing: " + source);
        final String wire = ObjmtronSerializer.single().write(value);
        LOG.debug("testing {{b}}%s{{/b}} on the wire as {{b}}%s{{/b}}", source, wire);
        assertEquals(written.trim(), wire);
        idem(value);
    }

    /**
     * A LANE KEEPS ITS POINTS ACROSS THE WIRE, built in Java as law_shard builds a layout, never parsed: a keyed branch
     * whose rec holds one code per location, each lane given its budget and carrying a narrowed share
     * ({@code plus{2}}) and the run's other point ({@code plus{3}}). A peer reads exactly this text, so a point the
     * writer drops is a point the peer never runs.
     */
    @Test
    void testALaneKeepsItsPointsAcrossTheWire() {
        final Code lane = code(List.of(
                instB(START_INST_TID.q(HOP, "0"), lst(jnt(1))),
                instB(PLUS_INST_TID.p(cInt.of(2L)), lst(jnt(34))),
                instB(PLUS_INST_TID.p(cInt.of(3L)), lst(jnt(34)))));
        final Map<Obj, Obj> routes = new LinkedHashMap<>();
        routes.put(uri(f("http://localhost:8777")), lane);
        routes.put(uri(f("ws://192.168.1.72:8555")), lane);
        final Code layout = code(List.of(instB(BRANCH_INST_TID, rec(routes))));
        final String wire = ObjmtronSerializer.single().write(layout);
        LOG.debug("a pointed layout on the wire: %s", wire);
        assertTrue(wire.contains("plus{2}(34)") && wire.contains("plus{3}(34)"), () -> "every lane's points are written: " + wire);
        idem(layout);
    }

    /**
     * AN EMPTY CODE IS THE UNIT, id() (Marko, 2026-11-24): f⁰, the composition of no instruction, written as the unit
     * with the code's coefficient as its point, as {@code FixPointRewriter.descend} writes a member that cancels to
     * nothing. Its instructions joined to nothing, so it was written as nothing at all: a ws client wraps each shipped
     * program as {@code reply(program, tag)}, and a peer handed an empty one read {@code reply(,<0x91cc5da9>)}, a parse
     * error. No literal writes an empty code, so a row is what it must read back as: each id() in a slot of the row is
     * swapped for an empty code of the id()'s point, built in Java as a cut's tail and an empty lane are, and what holds
     * it must be written as text that reads back as the row's own obj, which round-trips strictly ({@link #idem}).
     */
    @ParameterizedTest
    @CsvSource(value = {
            // alone, where "" read back as noobj, the zero, for the unit
            "id()",
            "id{3}()",
            // the trip the peer could not read, as it arrived
            "/m/mach/inst/reply(id(),<0x91cc5da9>)",
            "/m/mach/inst/reply(id{-1}(),<0x91cc5da9>)",
            // a cut's tail, alone and in a chain
            "cut(<//worker>,id())",
            "start(5).cut(<//worker>,id{2}())",
            // a branch member, the tail of a cut that a member is, a keyed lane's program, and a lst's entry
            "start(1).branch(id(),plus(1))",
            "start(1).branch(cut(<//worker>,id()),plus(1))",
            "start(5).branch(<//worker>=>id())",
            "start([id(),1])",
    }, delimiter = '%')
    void testAnEmptyCodeIsWrittenAsTheUnit(final String row) {
        final Obj expected = ObjmtronSerializer.parse(row);
        assertFalse(expected.isFail(), () -> "the row is not mtron: " + row);
        final AtomicInteger slots = new AtomicInteger();
        final Obj holder = emptied(expected, true, slots);
        // a row whose id() the parser did not keep in a slot holds no empty code, so its round trip would test nothing
        assertTrue(0 < slots.get(), () -> "the row has no id() in a slot to swap for an empty code: " + row);
        final String wire = ObjmtronSerializer.single().write(holder);
        LOG.debug("testing {{b}}%s{{/b}} with an empty code on the wire as {{b}}%s{{/b}}", row, wire);
        checkEquality(LOG, expected, ObjmtronSerializer.parse(wire), true);
        idem(expected);
    }

    /**
     * A PROGRAM HOLDING AN EMPTY CODE ANSWERS ALIKE ONCE WRITTEN AND READ BACK: built in Java, its empty code passes its
     * obj on, and read back, the id() written in its place does the same. A cut whose tail is empty answers its lhs, and a
     * branch member that is empty passes its obj on beside the others. Written as noobj, the read program annihilated what
     * the built one passed on. A pointed empty code is id{c}(), c copies of the unit: written so, and applied it puts its
     * point on the answer as id{c}() does (Code.apply), so a pointed branch member answers alike built and read back; it
     * passed its obj on once built while its written id{3}() answered {3}5. The cut row stays at point 1: a cut runs its
     * tail's instructions and drops the tail code's own coefficient, so built, a pointed empty tail still passes 5 on
     * where its written id{3}() answers {3}5.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start(5).cut(<~>,id())             % 5",
            "start(5).branch(id(),plus(1))      % {5,6}",
            "start(5).branch(id{3}(),plus(1))   % {{3}5,6}",
            "start(5).branch(id{-1}(),plus(1))  % {{-1}5,6}",
    }, delimiter = '%')
    void testAProgramHoldingAnEmptyCodeAnswersAlikeOnceWritten(final String row, final String answer) {
        final AtomicInteger slots = new AtomicInteger();
        final Obj built = emptied(ObjmtronSerializer.parse(row), true, slots);
        assertTrue(0 < slots.get(), () -> "the row has no id() in a slot to swap for an empty code: " + row);
        final Obj expected = ObjmtronSerializer.parse(answer).apply();
        checkEquality(LOG, expected, built.apply(), true);
        checkEquality(LOG, expected, ObjmtronSerializer.parse(ObjmtronSerializer.single().write(built)).apply(), true);
    }

    /**
     * The obj with every id() that sits in a slot -- the obj itself, an instruction's argument, a lst's entry, a rec's
     * value -- swapped for an empty code of the id()'s point, each swap counted. An instruction of a chain is no slot.
     */
    private static Obj emptied(final Obj obj, final boolean slot, final AtomicInteger slots) {
        if (slot && obj.isObjInst() && ID_INST_TID.equals(obj.tid().basePath()) && obj.asInst().args().isEmpty()) {
            slots.incrementAndGet();
            return code(List.of()).c(obj.c());
        }
        if (obj.isCode())
            return code(new ArrayList<>(obj.asCode().insts().stream().map(inst -> emptied(inst, false, slots).asInst()).toList()));
        if (obj.isObjInst())
            return obj.asInst().args().isPolyStruct() ? obj.asInst().args((Poly<?, ?>) emptied(obj.asInst().args(), false, slots)) : obj;
        if (obj.isLst())
            return lst(obj.asLst().<Obj>elements().map(entry -> emptied(entry, true, slots)));
        if (obj.isRec()) {
            final Map<Obj, Obj> fields = new LinkedHashMap<>();
            obj.asRec().<Rel>elements().forEach(field -> fields.put(field.first(), emptied(field.second(), true, slots)));
            return rec(fields);
        }
        return obj;
    }

    /**
     * IDEMPOTENT ON THE WIRE — {@code fURITest.idem}, for objs, run on every row this class writes, the inherited corpus
     * included. Every writer of mtron text ({@code write()}, and {@code toString()}, which the string-keyed paths take)
     * is read back by every reader of its kind (the grammar, and for a type or a value also the wire's own
     * {@code read()}; a call is a program, read back by the grammar and never run). Each read must be the obj, equal
     * and node for node the same ({@link #nodes}), and each writer must write the read obj exactly as it wrote the obj.
     * So by induction any chain of writers and readers, of any length and in any order, is the identity, on the obj
     * and on its text.
     */
    @Override
    protected void idem(final Obj obj) {
        final List<String> expected = nodes(obj);
        final List<Function<Obj, String>> writers = List.of(ObjmtronSerializer.single()::write, Obj::toString);
        // THE READERS BY KIND, each read back in the obj's own kind. A call is a program: the grammar reads it back and
        // nothing runs it, a code as a code (a one-instruction program parses to the bare instruction) and a bare
        // instruction as itself. A type is read as itself, by the grammar and by the wire's read(); applying its parse
        // would run it as a filter on nothing and answer noobj. Any other value is the applied parse and the wire's read().
        final List<Function<String, Obj>> readers;
        if (obj.isCode())
            readers = List.of(text -> ObjmtronSerializer.parse(text).asCode());
        else if (obj.isCall())
            readers = List.of(ObjmtronSerializer::parse);
        else if (obj.isType())
            readers = List.of(ObjmtronSerializer::parse, ObjmtronSerializer.single()::read);
        else
            readers = List.of(text -> ObjmtronSerializer.parse(text).apply(), ObjmtronSerializer.single()::read);
        for (final Function<Obj, String> writer : writers) {
            final String text = writer.apply(obj);
            for (final Function<String, Obj> reader : readers) {
                final Obj back = reader.apply(text);
                checkEquality(LOG, obj, back, true);
                assertEquals(expected, nodes(back), () -> "every node keeps its tid, span, point and vid: " + text);
                for (final Function<Obj, String> rewriter : writers)
                    assertEquals(rewriter.apply(obj), rewriter.apply(back), () -> "the text is a fixpoint: " + text);
            }
        }
    }
}
