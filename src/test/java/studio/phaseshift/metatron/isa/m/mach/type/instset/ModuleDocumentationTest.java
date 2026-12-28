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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

/** Authored module Markdown becomes a self-contained HTML reference. */
@Isolated("Mounts an instruction set module fixture and sets the TikZ renderer override")
class ModuleDocumentationTest extends AbstractMetatronTest {

    @TempDir
    Path directory;

    @Test
    void distinguishesOverloadsAndRendersTheirArgumentDescriptions() throws IOException {
        Files.writeString(this.directory.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,prefix=>s,desc=>'sample'] | ==]
                /m/instset::[pattern=>s:#,inst=>[
                  s:inst/step?int<=int(){plus(1)},
                  s:inst/step?int<=int(n=>int::T){plus(*n)}
                ]]@s:;
                docs::[desc=>'Advance.',dom=>'Initial value.',rng=>'Final value.',
                       args=>[n=>'Step size.'],example=>['2.s:step(3)']]@<s:inst/step?int<=int&args=[/m/int]&docq>;
                decs::[form=>mapper]@<s:inst/step?int<=int&args=[/m/int]&decq>
                """);
        Machine.evaluate("fsspace::[pattern=>fixture:#,q=>[mimeq::[=>]],route=>[fixture:=><" + this.directory
                + ">]]@~::mem/space/fixture");
        final var result = Machine.evaluate("mdoc::[module=><fixture:sample.instset.mtron>,output=><fixture:doc/>].run()");
        assertTrue(result.isRec(), result::toString);
        final String page = Files.readString(this.directory.resolve("doc/sample.doc.html"));
        for (final String text : java.util.List.of("Advance.", "Initial value.", "Final value.", "Step size.", "2.s:step(3)", "mapper"))
            assertTrue(page.contains(text), () -> "missing " + text + " in " + page);
        assertEquals(page.indexOf("Advance."), page.lastIndexOf("Advance."), "one overload has documentation");
    }

    @Test
    void rendersAuthoredMarkdownWithSiteChromeAndInlineTikz() throws IOException {
        final Path packageDirectory = Files.createDirectories(this.directory.resolve("mtrx"));
        Files.copy(Path.of("lib/phaseshift/mtrx/mtrx.instset.mtron"),
                packageDirectory.resolve("mtrx.instset.mtron"));
        Files.copy(Path.of("lib/phaseshift/mtrx/mtrx.svg"), packageDirectory.resolve("mtrx.svg"));
        Machine.evaluate("fsspace::[pattern=>fixture:#,q=>[mimeq::[=>]],route=>[fixture:=><" + this.directory
                + ">]]@~::mem/space/fixture");
        final Path tests = Files.createDirectory(packageDirectory.resolve("test"));
        Files.writeString(tests.resolve("example.test.mtron"), "[example=>[run=>[start(1)],expect=>1]]");
        Files.writeString(Files.createDirectory(tests.resolve("more")).resolve("extra.test.mtron"), "");
        final Path docs = Files.createDirectories(packageDirectory.resolve("doc"));
        final String authored = """
                # mtrx guide

                A scalar $x$.

                $$
                x^2
                $$

                ```mtron
                1 + 1
                ```

                ```mtron_pre
                21@factor
                ```

                ```mtron_pre
                *factor.mult(2)
                [name=>'Old oak'].as(json::T)
                ```

                ```tikzd
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```
                """;
        Files.writeString(docs.resolve("mtrx.doc.md"), authored);
        final Path renderer = this.directory.resolve("fake-render-tikz.py");
        Files.writeString(renderer, """
                import pathlib, sys
                for arg in sys.argv[2:]:
                    p = pathlib.Path(arg)
                    p.with_suffix(".svg").write_text(
                        '<?xml version="1.0" encoding="UTF-8"?>\\n'
                        '<svg xmlns="http://www.w3.org/2000/svg"><text>figure</text></svg>')
                """);
        Machine.evaluate("7@factor");
        final String previous = System.setProperty("mtron.tikz.renderer", renderer.toString());
        try {
            checkCodeParseApply(this.LOG,
                    "mdoc::[module=><fixture:mtrx/mtrx.instset.mtron>,output=><fixture:mtrx/doc/>].run()",
                    "[markdown=><fixture:mtrx/doc/mtrx.doc.md>,html=><fixture:mtrx/doc/mtrx.doc.html>]");
        } finally {
            if (previous == null) System.clearProperty("mtron.tikz.renderer");
            else System.setProperty("mtron.tikz.renderer", previous);
        }
        checkCodeParseApply(this.LOG, "*factor", "7");
        assertEquals(authored, Files.readString(docs.resolve("mtrx.doc.md")),
                "the authored Markdown is the source and is not overwritten");
        final String html = Files.readString(docs.resolve("mtrx.doc.html"));
        assertTrue(html.contains("mtron&gt; *factor.mult(2)"), () -> html);
        assertTrue(html.contains("==&gt;42"), () -> html);
        assertTrue(html.contains("1 + 1") && !html.contains("mtron&gt; 1 + 1"), () -> html);
        assertTrue(html.contains("&quot;Old oak&quot;"), () -> html);
        assertFalse(html.lines().anyMatch(line -> !line.isEmpty() && line.isBlank()), () -> html);
        assertFalse(html.contains("mtron_pre"), () -> html);
        assertTrue(html.contains("<h1>mtrx guide</h1>"), () -> html);
        assertTrue(html.contains("src=\"data:image/svg+xml;base64,"), () -> html);
        assertTrue(html.contains("href=\"http://metatron.phaseshift.studio\""));
        assertTrue(html.contains("/images/metatron-character-mini.png\" alt=\"\">metatron</a>"));
        assertTrue(html.indexOf("<h1>mtrx guide</h1>") < html.indexOf("<details class=\"module-reference\""));
        assertTrue(html.indexOf("</details>", html.indexOf("<details class=\"module-reference\"")) < html.indexOf("A scalar"));
        final String header = html.substring(html.indexOf("<header"), html.indexOf("</header>"));
        assertTrue(header.contains("<summary>module resources</summary>"));
        assertFalse(html.contains("Test sources"));
        for (final String href : java.util.List.of("../mtrx.instset.mtron", "../mtrx.svg", "mtrx.doc.md", "mtrx.doc.html",
                "../test/example.test.mtron", "../test/more/extra.test.mtron"))
            assertTrue(header.contains("href=\"" + href + "\""), () -> "missing " + href + " in " + header);
        assertTrue(html.contains("type: <b>2</b>") && html.contains("inst: <b>3</b>"));
        assertTrue(html.contains("const: <b>0</b>"));
        assertTrue(html.contains("data-name=\"mult\" data-dom=\"/phaseshift/mtrx/mtrx\" data-rng=\"/phaseshift/mtrx/mtrx\""), () -> html);
        for (final String text : java.util.List.of("data-by=\"name\"", "data-by=\"dom\"", "data-by=\"rng\"",
                "instruction set reference", "drstynx", "sparse integer matrices",
                "mtrx:", "Types", "Instructions", "Sugars", "Rewrites", "iden_matrix_removal",
                "test/example.test.mtron"))
            assertTrue(html.contains(text), () -> "missing " + text + " in " + html);
        assertTrue(html.contains("<figure class=\"tikz-figure\"><svg xmlns="), () -> html);
        assertTrue(html.contains("https://metatron.phaseshift.studio/css/metatron.css"), () -> html);
        assertTrue(html.contains("https://metatron.phaseshift.studio/highlight/highlight.min.js"), () -> html);
        assertTrue(html.contains("https://metatron.phaseshift.studio/highlight/languages/mtron.min.js"), () -> html);
        assertTrue(html.contains("\\(x\\)"), () -> html);
        assertTrue(html.contains("\\[") && html.contains("x^2") && html.contains("\\]"), () -> html);
        assertTrue(html.contains("mathjax@4/tex-mml-chtml.js"), () -> html);
        assertTrue(html.contains("hljs.highlightAll()"), () -> html);
        assertEquals(Set.of("mtrx.doc.md", "mtrx.doc.html"),
                Files.list(docs).map(path -> path.getFileName().toString())
                        .collect(java.util.stream.Collectors.toSet()),
                "the module's doc directory holds only the authored Markdown and generated HTML");
    }

    @Test
    void embedsOnlyTheSuppliedModulesReport() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample'] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        Files.writeString(Files.createDirectory(sample.resolve("test")).resolve("sample.test.mtron"),
                "[one=>[run=>[start(1)],expect=>1]]");
        Machine.evaluate("fsspace::[pattern=>samplefile:#,q=>[mimeq::[=>]],route=>[samplefile:=><" + this.directory
                + ">]]@~::mem/space/samplefile");
        final String address = "<samplefile:sample/sample.instset.mtron>";
        final String run = "mtest::[module=>" + address + "].run()";
        final var report = Machine.evaluate(run);
        assertTrue(report.isRec(), report::toString);
        final var format = Machine.evaluate(run + ">>format");
        assertEquals(report.asRec().atDirect(uri("format")), format);
        final String config = "mdoc::[module=>" + address + ",output=><samplefile:out/>,report=>";
        assertTrue(report.asRec().atDirect(uri("success")).boolValue(), format::strValue);
        final var published = Machine.evaluate(run + ".-<[module=>" + address
                + ",output=><samplefile:out/>,report=>_].as(mdoc::T).run()");
        assertTrue(published.isRec(), published::toString);
        final Path html = this.directory.resolve("out/sample.doc.html");
        final String page = Files.readString(html);
        assertTrue(page.contains("href=\"../sample/test/sample.test.mtron\""), page);
        assertTrue(page.contains("<h2>Verification</h2>"), page);
        assertTrue(page.contains("│ Tests          │      1 │      1 │      0 │"), page);
        checkCodeParseApply(LOG, config + "[module=><other.instset.mtron>,format=>'wrong']].run()", "<ERROR>");
        assertEquals(page, Files.readString(html));
    }
}
