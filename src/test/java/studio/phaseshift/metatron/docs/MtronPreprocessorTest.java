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

package studio.phaseshift.metatron.docs;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;
import studio.phaseshift.metatron.util.MTronException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MtronPreprocessorTest extends AbstractMetatronTest {

    /**
     * A trailing [-- ... --] is the demo's caption: the listing keeps it, the
     * typed line does not (a recording must not type its own documentation).
     */
    @Test
    public void testAnnotationBecomesCaptionNotKeystrokes() {
        final MtronPreprocessor.Result result =
                new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false)
                        .compile("```mtron_pre cast=demo\n1 + 1  [-- sums two --]\n```");
        assertEquals(1, result.blocks().size());
        assertEquals("demo", result.blocks().get(0).attributes().get("cast"));
        final MtronPreprocessor.Statement statement = result.blocks().get(0).statements().get(0);
        assertEquals("1 + 1", statement.input());
        assertEquals("sums two", statement.caption());
        assertTrue(statement.listing().contains("[-- sums two --]"));
        assertTrue(result.text().contains("<!-- cast: demo -->"));
    }

    @Test
    public void testThumbnailUsesOnlyTheMarkedAnswer() {
        final MtronPreprocessor.Result result = new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false)
                .compile("""
                        ```mtron_pre
                        1
                        [THUMBNAIL] [NO_PROMPT] 2. /
                          plus(3)
                        6
                        ```
                        """);
        assertTrue(result.text().contains("<div hidden data-thumbnail=\"==&gt;5\"></div>"), result::text);
        assertEquals(1, result.blocks().getFirst().statements().stream().filter(MtronPreprocessor.Statement::thumbnail).count());
        assertTrue(result.text().contains("==>5"));
        assertFalse(result.text().contains("[THUMBNAIL]"));
    }

    @Test
    public void testThumbnailKeepsIndentationAndEscapesMarkup() {
        final String source = "```mtron_pre\n[THUMBNAIL] \"\"\"<tag> /\n    shifted\"\"\"\n```";
        final String html = HTMLMarkdownSerializer.toHTML(new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false).process(source));
        // The terminal indents the continuation by the input prompt, then the answer by the result prompt.
        final String indent = " ".repeat("mtron> ".length() + 4 + Graphitty.RESULT_PROMPT_WIDTH);
        assertTrue(html.contains("&lt;tag&gt;&#10;" + indent + "shifted"), html);
        assertFalse(html.contains("<tag>"), html);
    }

    @Test
    public void testMaxOutputDirective() {
        MtronPreprocessor preprocessor = new MtronPreprocessor(MtronPreprocessor.ADOC_HEADER, true);
        final String output = preprocessor.process("""
                [mtron]
                ----
                [MAXOUTPUT 5] \"\"\"abc1 /
                abc2 /
                abc3 /
                abc4 /
                abc5 /
                abc6 /
                abc7\"\"\"
                ----
                """);

        for (int i = 1; i < 8; i++) {
            assertTrue(output.contains("abc" + i));
        }
        assertTrue(output.contains("..."));
        int resultStart = output.indexOf("==>");
        assertTrue(resultStart > 0);
        for (int i = 1; i < 6; i++) {
            assertTrue(output.substring(resultStart).contains("abc" + i));
        }
        for (int i = 6; i < 8; i++) {
            assertFalse(output.substring(resultStart).contains("abc" + i));
        }
    }

    /// Run one adoc [mtron] block body through MtronPreprocessor.
    private static String process(final String... bodyLines) {
        return new MtronPreprocessor(MtronPreprocessor.ADOC_HEADER, true)
                .process("[mtron]\n----\n" + String.join("\n", bodyLines) + "\n----");
    }

    /// [ERROR] (and friends) are statement-scoped: [NO_OUTPUT] on the first line of a
    /// multi-line statement must suppress the results of that statement only.
    @Test
    public void testNoOutputDirectiveMultiLineStatement() {
        final String output = process(
                "[NO_OUTPUT] \"\"\"whisper one/",
                "whisper two\"\"\"",
                "\"loud value\"");
        assertTrue(output.contains("whisper one"));    // input echoes in full
        assertTrue(output.contains("whisper two"));
        assertFalse(output.contains("==>\"\"\"whisper"));   // results suppressed
        assertTrue(output.contains("..."));           // [NO_OUTPUT] placeholder
        assertTrue(output.contains("loud value"));    // next statement unaffected
        assertTrue(output.contains("==>'loud value'"));
    }

    /// [NO_PROMPT] suppresses the "mtron> " prefix for the whole multi-line statement.
    @Test
    public void testNoPromptDirectiveMultiLineStatement() {
        final String output = process(
                "[NO_PROMPT] \"\"\"quiet one/",
                "quiet two\"\"\"",
                "\"prompted value\"");
        assertTrue(output.contains("quiet one"));
        assertTrue(output.contains("quiet two"));
        assertFalse(output.contains("mtron> \"\"\"quiet"));   // no prompt prefix
        assertTrue(output.contains("mtron> \"prompted value\""));  // prefix returns next statement
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "true  % [NO_PROMPT] [MAXOUTPUT 1] % ''            % true",
            "false % [NO_PROMPT]               % [MAXOUTPUT 1] % true",
            "true  % [MAXOUTPUT 1]             % [NO_PROMPT]   % true",
            "false % [MAXOUTPUT 1]             % [MAXOUTPUT 1] % false",
            "true  % [MAXOUTPUT 1]             % ''            % false",
    })
    void testDirectiveListingIndent(final boolean adoc, final String firstDirective, final String continuationDirective,
                                    final boolean noPrompt) {
        final String body = firstDirective + " [1, /\n  "
                + (continuationDirective.isEmpty() ? "" : continuationDirective + " ") + "2]";
        final String source = adoc ? "[mtron]\n----\n" + body + "\n----" : "```mtron_pre\n" + body + "\n```";
        final String listing = (noPrompt ? "[1,\n  2]" : "mtron> [1,\n         2]") + "\n==>[1,2]\n";
        final MtronPreprocessor preprocessor = new MtronPreprocessor(
                adoc ? MtronPreprocessor.ADOC_HEADER : MtronPreprocessor.MARKDOWN_HEADER, adoc);
        assertEquals(adoc ? "[source,mtron]\n----\n" + listing + "----" : "```mtron\n" + listing + "```",
                preprocessor.process(source));
    }

    /// A statement keeps every % it holds, a format specifier or a bare percent sign: the listing shows the statement
    /// as written, and the result is what that statement evaluates to.
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "~'%s'~             % ~'%s'~",
            "~'100%'~           % ~'100%'~",
            "~{'50','%'}.sum()~ % ~'50%'~",
    })
    void testStatementKeepsPercent(final String statement, final String result) {
        assertEquals("[source,mtron]\n----\nmtron> " + statement + "\n==>" + result + "\n----", process(statement));
    }

    /// A statement runs once, as the console runs a line: an answer that is itself applicable, a type or an instruction,
    /// is shown as it is, never applied again (applied on noobj, it showed nothing). A bare instruction is a program, so
    /// it runs, and on noobj it answers nothing.
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/m/int                        % ==>int::T",
            "|plus(1)                       % ==>plus(1)",
            "*/m/theory/monoid_theory.tid() % ==>/m/theory/magma_theory",
            "plus(1)                        % ''"
    })
    void testStatementRunsOnce(final String statement, final String result) {
        assertEquals("[source,mtron]\n----\nmtron> " + statement + "\n" + (result.isEmpty() ? "" : result + "\n") + "----",
                     process(statement));
    }

    /// A listing clips where the console clips: ten entries of a lst, then the count of the rest, and a str at sixty
    /// characters.
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "[1,2,3,4,5,6,7,8,9]                                     % [1,2,3,4,5,6,7,8,9]",
            "[1,2,3,4,5,6,7,8,9,10,11]                               % [1,2,3,4,5,6,7,8,9,10,...(1 more)]",
            "'abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyz'  % 'abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyz'"
    })
    void testListingClipsWhereTheConsoleClips(final String statement, final String result) {
        assertEquals("[source,mtron]\n----\nmtron> " + statement + "\n==>" + result + "\n----", process(statement));
    }

    /// [HIDDEN] hides the entire multi-line statement (input and output).
    @Test
    public void testHiddenDirectiveMultiLineStatement() {
        final String output = process(
                "[HIDDEN] \"\"\"ghost one/",
                "ghost two\"\"\"",
                "\"visible value\"");
        assertFalse(output.contains("ghost"));
        assertTrue(output.contains("visible value"));
    }

    @Test
    public void testExpectedFailuresFollowTheirResults() {
        final String body = """
                [HEADER] examples
                1 + /
                  2
                [ERROR] lst[{int,real}{2}]::[3]
                [ERROR] lst[{int,real{2}}]::[4.5,3]
                [ERROR] 1
                [ERROR] [NO_OUTPUT] 1 + a
                [ERROR] [HIDDEN] 1 + a
                """;
        final MtronPreprocessor.Result result = new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false)
                .compile("```mtron_pre cast=failures\n" + body + "```");
        final String transcript = result.text().split("```mtron\n")[1];
        final int second = transcript.substring(0, transcript.lastIndexOf("==>fail::")).split("\n").length + 1;
        final String roles = "expected-failure-6 expected-failure-" + second;
        assertTrue(HTMLMarkdownSerializer.toHTML(result.text()).contains("class=\"" + roles + "\""), result::text);
        assertTrue(result.blocks().getFirst().statements().get(1).output().getFirst().startsWith("==>fail::"));
        assertFalse(transcript.contains("expected-failure-"));
        final String adoc = process(body.stripTrailing());
        assertTrue(adoc.startsWith("[source,mtron,role=\"" + roles + "\"]"), adoc);
    }

    @Test
    public void testExpectedFailureInSeparateOutput() {
        final String html = new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false)
                .process("```mtron_tutorial\n[ERROR] 1 + a\n```");
        assertTrue(html.contains("<pre class=\"expected-failure-1\"><code class=\"language-mtron\">fail::"), html);
        assertTrue(process("[TABLE]", "[ERROR] 1 + a").contains("[source,mtron,role=\"expected-failure-1\"]"));
    }

    /// A failing statement without [ERROR] must log the "docs are buggy" warning.
    @Test
    public void testFailingStatementWithoutErrorDirectiveLogs() {
        final String output = processWithErrorCapture("1 + a");
        assertFalse(output.contains("expected-failure-"), output);
        assertTrue(hasDocsBuggyWarning(), "failing statement without [ERROR] must log the docs-buggy warning");
        LOG.warn(Graphitty.sillyPrint("THE ABOVE ERROR IS EXPECTED -- TESTING DOC PROCESSOR LOGGING", true, true));
    }

    /// A literal its type refuses is the statement's fail, as a refused construction is the fail of the instruction
    /// that took the literal: the listing shows the fail, and without [ERROR] the "docs are buggy" warning is logged.
    @Test
    public void testARefusedLiteralIsTheStatementsFail() {
        final String output = processWithErrorCapture("int::T[?>0]@doc_pos", "[a=>doc_pos::-1]");
        assertTrue(output.contains("==>fail::"), output);
        assertTrue(output.contains("while constructing: doc_pos::-1"), output);
        assertTrue(hasDocsBuggyWarning(), "a refused literal without [ERROR] must log the docs-buggy warning");
        LOG.warn(Graphitty.sillyPrint("THE ABOVE ERROR IS EXPECTED -- TESTING DOC PROCESSOR LOGGING", true, true));
    }

    /// [ERROR] on the first line of a multi-line statement suppresses that warning
    /// while the fail result is still rendered and later statements still run.
    @Test
    public void testErrorDirectiveMultiLineStatement() {
        final String output = processWithErrorCapture(
                "[ERROR] 1 +/",
                "a",
                "\"still here\"");
        assertFalse(hasDocsBuggyWarning(), "[ERROR] must suppress the docs-buggy warning");
        assertTrue(output.contains("still here"));   // processing continues past the failure
    }

    /// [MAXOUTPUT] is per statement: a second statement without the directive must
    /// not inherit the earlier statement's clip.
    @Test
    public void testMaxOutputResetsPerStatement() {
        final String output = process(
                "[MAXOUTPUT 2] \"\"\"clip one/",
                "clip two/",
                "clip three\"\"\"",
                "\"\"\"full one/",
                "full two/",
                "full three\"\"\"");
        assertTrue(output.contains("clip one"));     // clipped statement input in full
        assertTrue(output.contains("clip two"));
        assertTrue(output.contains("clip three"));
        assertTrue(output.contains("full one"));     // following statement NOT clipped
        assertTrue(output.contains("full two"));
        assertTrue(output.contains("full three"));
        assertTrue(output.contains("..."));          // exactly one clip marker
        assertFalse(output.substring(output.indexOf("...") + 3).contains("..."));
    }

    /// [NO_HEADER] drops the listing-block wrapper entirely.
    @Test
    public void testNoHeaderDirective() {
        final String output = process("[NO_HEADER] \"unwrapped\"");
        assertTrue(output.contains("\"unwrapped\""));
        assertFalse(output.contains("[source,mtron]"));
        assertFalse(output.contains("----"));
    }

    /// [HEADER] prepends a header line to the evaluated listing block.
    @Test
    public void testHeaderDirective() {
        final String output = process("[HEADER] my listing header", "\"hello\"");
        assertTrue(output.contains("my listing header"));
        assertTrue(output.indexOf("my listing header") < output.indexOf("==>"));
    }

    /// [TABLE] renders an adoc table: a row per shown statement, the annotation's motif (adoc inline markup, a
    /// superscript link here) and description around the code and its results. A hidden statement runs and makes no
    /// row, and a | in the code stays in its cell.
    @Test
    public void testTableDirective() {
        assertEquals("""
                [cols="~,~a,~a,~",options="header",separator=¦]
                |===
                ¦motif ¦code ¦output ¦description

                ¦read^link:articles/x.html[1]^
                ¦
                [source,mtron,role="nowrap"]
                ----
                *x + 1
                ----
                ¦
                [source,mtron]
                ----
                6
                ----
                ¦read and add one

                ¦a bar
                ¦
                [source,mtron,role="nowrap"]
                ----
                'a|b'
                ----
                ¦
                [source,mtron]
                ----
                'a|b'
                ----
                ¦
                |===""", process(
                "[TABLE]",
                "[HIDDEN] 5.to(x)",
                "*x + 1  [-- read^link:articles/x.html[1]^ | read and add one --]",
                "'a|b'  [-- a bar --]"));
    }

    /// [TABLE] in markdown renders an html table, each row one physical line: the code and its results escaped, the
    /// results' line breaks as &#10;, and the motif's html as written.
    @Test
    public void testTableDirectiveMarkdown() {
        assertEquals("""
                <table>
                <thead><tr><th>motif</th><th>code</th><th>output</th><th>description</th></tr></thead>
                <tbody>
                <tr><td>ring<sup>1</sup></td><td><pre class="nowrap"><code class="language-mtron">1.+2.{+3,+4}.+5</code></pre></td>\
                <td><pre><code class="language-mtron">11&#10;12</code></pre></td><td>two results</td></tr>
                <tr><td>less</td><td><pre class="nowrap"><code class="language-mtron">&#39;a&lt;b&#39;</code></pre></td>\
                <td><pre><code class="language-mtron">&#39;a&lt;b&#39;</code></pre></td><td></td></tr>
                </tbody>
                </table>""", new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false).process("""
                ```mtron_pre
                [TABLE]
                1.+2.{+3,+4}.+5  [-- ring<sup>1</sup> | two results --]
                'a<b'  [-- less --]
                ```
                """));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "mtron_tutorial % '' % tutorial",
            "mtron_pre % [TABLE layout=paired] % paired",
            "mtron_pre % [TABLE, layout=stacked] % stacked"
    })
    public void testExamples(final String fence, final String directive, final String layout) {
        final String html = new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false).process(
                "```" + fence + "\n" + directive + "\n[HIDDEN] 777\n1.{+1,+2} [-- Add | Two results --]\n"
                        + "'a<b'\n```\n*next*");
        assertTrue(html.contains("class=\"mtron-examples " + layout + "\""));
        assertTrue(html.contains("<strong>Add</strong> Two results"));
        assertTrue(html.contains("2&#10;3</code>"));
        assertTrue(html.contains("a&lt;b"));
        assertFalse(html.contains("777"));
        assertEquals(2, html.split("<span>Input</span>").length - 1);
        assertEquals(2, html.split("<span>Output</span>").length - 1);
        assertTrue(html.endsWith("</figure>\n</div>\n\n*next*"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "mtron_pre % [TABLE layout=unknown]",
            "mtron_tutorial % [TABLE]",
            "adoc % [TABLE layout=paired]"
    })
    public void testInvalidLayout(final String fence, final String directive) {
        process("0@layout_probe");
        final String before = process("*layout_probe");
        assertTrue(before.contains("==>0"));
        assertThrows(MTronException.class, () -> {
            if ("adoc".equals(fence)) process("1@layout_probe", directive);
            else new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false)
                    .process("```" + fence + "\n1@layout_probe\n" + directive + "\n```");
        });
        assertEquals(before, process("*layout_probe"));
    }

    /// A [TABLE] row's code keeps a multi-line statement's line breaks and indent, and an annotation with no | is
    /// the motif alone.
    @Test
    public void testTableDirectiveMultiLineStatement() {
        assertEquals("""
                [cols="~,~a,~a,~",options="header",separator=¦]
                |===
                ¦motif ¦code ¦output ¦description

                ¦a list
                ¦
                [source,mtron,role="nowrap"]
                ----
                [1,
                  2]
                ----
                ¦
                [source,mtron]
                ----
                [1,2]
                ----
                ¦
                |===""", process("[TABLE]", "[1, /", "  2]  [-- a list --]"));
    }

    // ── [ERROR] log capture ───────────────────────────────────────────

    private ListAppender<ILoggingEvent> appender;

    private String processWithErrorCapture(final String... bodyLines) {
        this.appender = new ListAppender<>();
        this.appender.start();
        // MtronPreprocessor.LOG is Graphitty.log(MtronPreprocessor.class): its
        // source is the Class object, so GraphittyLogger.logger() resolves to the
        // shared "java.lang.Class" logback logger.  Capture on the ROOT logger
        // instead and filter the captured events by message content.
        final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        root.addAppender(this.appender);
        try {
            return process(bodyLines);
        } finally {
            root.detachAppender(this.appender);
        }
    }

    private boolean hasDocsBuggyWarning() {
        for (final ILoggingEvent event : this.appender.list) {
            if (event.getFormattedMessage().contains("no [ERROR] modifier")) return true;
        }
        return false;
    }
}
