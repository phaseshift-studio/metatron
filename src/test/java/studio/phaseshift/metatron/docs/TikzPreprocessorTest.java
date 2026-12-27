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

import org.asciidoctor.Asciidoctor;
import org.asciidoctor.Options;
import org.asciidoctor.SafeMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.phaseshift.metatron.AbstractMetatronTest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * TikZ documentation blocks: a markdown ```tikzd fence (or an AsciiDoc [tikzd]
 * block) isolates its source to a .tex sidecar, renders it to .svg, and leaves an
 * image reference in its place. Module documentation instead embeds the SVG.
 */
public class TikzPreprocessorTest extends AbstractMetatronTest {

    private static final TikzPreprocessor.Renderer FAKE = texFiles -> {
        for (final Path tex : texFiles) Files.writeString(svgFor(tex), fakeSvg(tex), StandardCharsets.UTF_8);
    };

    private static Path svgFor(final Path tex) {
        final String name = tex.getFileName().toString();
        return tex.resolveSibling(name.substring(0, name.length() - ".tex".length()) + ".svg");
    }

    private static String fakeSvg(final Path tex) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<svg xmlns=\"http://www.w3.org/2000/svg\"><text>" + tex.getFileName() + "</text></svg>";
    }

    @Test
    public void testMarkdownFenceBecomesAnImageLink(@TempDir final Path tmp) throws IOException {
        final Path output = tmp.resolve("articles").resolve("guide.md");
        final String source = """
                # guide

                ```tikzd
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```

                after
                """;
        final TikzPreprocessor.Result result = TikzPreprocessor.processMarkdown(source, output, FAKE);
        assertEquals("# guide\n\n![figure 1](images/guide/fig-01.svg)\n\nafter\n", result.text());
        final Path tex = tmp.resolve("articles/images/guide/fig-01.tex");
        assertEquals(List.of(tex), result.sources());
        assertEquals(List.of(svgFor(tex)), result.figures());
        assertTrue(Files.readString(tex).contains("\\begin{tikzcd}"), "the fence is isolated verbatim");
        assertTrue(Files.exists(svgFor(tex)), "the SVG is rendered beside its sidecar");
    }

    @Test
    public void testFenceAttributesPreserveFigureNameAndAlt(@TempDir final Path tmp) throws IOException {
        final Path output = tmp.resolve("guide.md");
        final String source = """
                ```tikcd fig=fig-07 alt="a caption with spaces"
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```
                """;
        final TikzPreprocessor.Result result = TikzPreprocessor.processMarkdown(source, output, FAKE);
        assertEquals("![a caption with spaces](images/guide/fig-07.svg)\n", result.text());
        assertEquals(List.of(tmp.resolve("images/guide/fig-07.tex")), result.sources());
        assertEquals(List.of(tmp.resolve("images/guide/fig-07.svg")), result.figures());
        assertTrue(Files.readString(result.sources().getFirst()).contains("\\begin{tikzcd}"));
        assertTrue(Files.exists(result.figures().getFirst()));
    }

    @Test
    public void testFenceWidthEmitsHtmlImage(@TempDir final Path tmp) throws IOException {
        final Path output = tmp.resolve("guide.md");
        final String source = """
                ```tikzd fig=fig-00 alt="A caption with [brackets]" width="100%"
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```
                """;
        final TikzPreprocessor.Result result = TikzPreprocessor.processMarkdown(source, output, FAKE);
        assertEquals("<img src=\"images/guide/fig-00.svg\" alt=\"A caption with [brackets]\" width=\"100%\">\n",
                result.text());
    }

    @Test
    public void testMultipleBlocksAreNumberedInOrder(@TempDir final Path tmp) throws IOException {
        final Path output = tmp.resolve("guide.md");
        final String source = """
                ```tikzcd
                one
                ```

                ```tikzd
                two
                ```
                """;
        final TikzPreprocessor.Result result = TikzPreprocessor.processMarkdown(source, output, FAKE);
        assertEquals("![figure 1](images/guide/fig-01.svg)\n\n![figure 2](images/guide/fig-02.svg)\n",
                result.text());
        assertEquals(2, result.sources().size());
        assertEquals(List.of(Path.of("fig-01.tex"), Path.of("fig-02.tex")),
                result.sources().stream().map(path -> path.getFileName()).toList());
        assertEquals(2, result.figures().size());
    }

    @Test
    public void testAdocBlockBecomesAPassthroughFigure(@TempDir final Path tmp) throws IOException {
        final Path root = tmp.resolve("website");
        final Path html = root.resolve("tractatus").resolve("guide.html");
        final String source = """
                :title: guide

                [tikzd]
                ----
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ----
                """;
        final TikzPreprocessor.Result result = TikzPreprocessor.processAdoc(source, html, root, FAKE);
        assertTrue(result.text().contains("++++\n<figure class=\"tikz-figure\">"
                        + "<img src=\"../images/tractatus/guide/fig-01.svg\" alt=\"figure 1\"></figure>\n++++"),
                () -> result.text());
        assertEquals(root.resolve("images/tractatus/guide/fig-01.tex"), result.sources().getFirst());
        assertEquals(root.resolve("images/tractatus/guide/fig-01.svg"), result.figures().getFirst());
        assertTrue(Files.exists(root.resolve("images/tractatus/guide/fig-01.svg")));
        try (final Asciidoctor asciidoctor = Asciidoctor.Factory.create()) {
            final String rendered = asciidoctor.convert(result.text(), Options.builder()
                    .safe(SafeMode.UNSAFE).standalone(false).toFile(false).build());
            assertTrue(rendered.contains("<figure class=\"tikz-figure\">"
                            + "<img src=\"../images/tractatus/guide/fig-01.svg\" alt=\"figure 1\"></figure>"),
                    () -> rendered);
        }
    }

    @Test
    public void testInlineMarkdownReturnsMarkersAndSvgFragments(@TempDir final Path tmp) throws IOException {
        final String source = """
                before

                ```tikzd
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```

                after
                """;
        final TikzPreprocessor.Inline result =
                TikzPreprocessor.processMarkdownInline(source, tmp.resolve("work"), FAKE);
        assertEquals("before\n\n<!-- mtron-tikz:1 -->\n\nafter\n", result.text());
        final String figure = result.figures().get("<!-- mtron-tikz:1 -->");
        assertTrue(figure.startsWith("<figure class=\"tikz-figure\"><svg xmlns="), figure);
        assertTrue(figure.endsWith("</svg></figure>"), figure);
        assertFalse(figure.contains("<?xml"), "the XML declaration is not legal inside HTML");
    }

    @Test
    public void testInlineFiguresKeepTheirOwnGlyphsAndClipPaths(@TempDir final Path tmp) throws IOException {
        final String block = "```tikcd\nA\n```\n";
        final String svg = """
                <svg><path id="glyph-0-0"/><clipPath id='clip0'/>
                <use xlink:href="#glyph-0-0" clip-path="url(#clip0)"/>
                <use href='#glyph-0-0' fill="#abc"/><use href="other.svg#glyph-0-0"/></svg>
                """;
        final TikzPreprocessor.Inline result = TikzPreprocessor.processMarkdownInline(block + block, tmp, files -> {
            for (final Path file : files) Files.writeString(svgFor(file), svg);
        });
        for (final int position : List.of(1, 2)) {
            final String figure = result.figures().get("<!-- mtron-tikz:" + position + " -->");
            final String prefix = "mtron-tikz-" + position + "-";
            assertTrue(figure.contains("id=\"" + prefix + "glyph-0-0\""), figure);
            assertTrue(figure.contains("xlink:href=\"#" + prefix + "glyph-0-0\""), figure);
            assertTrue(figure.contains("href='#" + prefix + "glyph-0-0'"), figure);
            assertTrue(figure.contains("id='" + prefix + "clip0'"), figure);
            assertTrue(figure.contains("url(#" + prefix + "clip0)"), figure);
            assertTrue(figure.contains("fill=\"#abc\""), figure);
            assertTrue(figure.contains("href=\"other.svg#glyph-0-0\""), figure);
        }
    }

    @Test
    public void testNestedAdocPagesDoNotShareFigureDirectories(@TempDir final Path tmp) throws IOException {
        final Path root = tmp.resolve("website");
        final String source = """
                [tikzd]
                ----
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ----
                """;
        final TikzPreprocessor.Result home =
                TikzPreprocessor.processAdoc(source, root.resolve("index.html"), root, FAKE);
        final TikzPreprocessor.Result section =
                TikzPreprocessor.processAdoc(source, root.resolve("tractatus/index.html"), root, FAKE);
        assertTrue(home.text().contains("images/index/fig-01.svg"), () -> home.text());
        assertTrue(section.text().contains("../images/tractatus/index/fig-01.svg"), () -> section.text());
        assertEquals(root.resolve("images/index/fig-01.tex"), home.sources().getFirst());
        assertEquals(root.resolve("images/tractatus/index/fig-01.tex"), section.sources().getFirst());
        assertTrue(Files.exists(home.figures().getFirst()));
        assertTrue(Files.exists(section.figures().getFirst()));
    }

    @Test
    public void testDocumentWithoutTikzBlocksIsUnchanged(@TempDir final Path tmp) throws IOException {
        final List<Path> rendered = new ArrayList<>();
        final String source = "# no figures\n\n```mtron\n1 + 1\n```\n";
        final TikzPreprocessor.Result result = TikzPreprocessor.processMarkdown(source, tmp.resolve("plain.md"),
                texFiles -> rendered.addAll(texFiles));
        assertEquals(source, result.text());
        assertTrue(result.sources().isEmpty());
        assertTrue(result.figures().isEmpty());
        assertTrue(rendered.isEmpty(), "no sidecar is extracted without a block");
    }
}
