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

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.phaseshift.metatron.AbstractMetatronTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** AsciiDocRunner compiles {@code [tikzd]} blocks to page-local SVG sidecars. */
public class AsciiDocRunnerTest extends AbstractMetatronTest {

    @Test
    public void testLegendUsesArticleContentsAndLinksToDiscreteHeadings(@TempDir final Path tmp)
            throws IOException, InterruptedException {
        final Path source = tmp.resolve("guide.adoc");
        Files.writeString(source, """
                [discrete]
                == Guide

                [discrete]
                [[custom-id]]
                === First & Second

                [discrete]
                ==== A detail

                [discrete]
                === Last

                [discrete]
                === Last

                [discrete]
                [[sec-last]]
                === Authored

                ++++
                <!--
                [discrete]
                === Hidden section
                -->
                ++++
                """);
        final Path website = tmp.resolve("website");
        final DocsRunnerProcess.Result result = DocsRunnerProcess.run(AsciiDocRunner.class, null,
                source.toString(), "-o", tmp.resolve("out").toString(), "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        final Document page = Jsoup.parse(Files.readString(website.resolve("guide.html")));
        final String nav = "main > h2#sec-guide + nav.legend-index.legend-right";
        assertEquals("Contents", page.select(nav + " > details:not([open]) > summary").text());
        assertEquals(List.of("First & Second", "Last", "Last", "Authored"), page.select(nav + " li.legend-lvl-2 > a").eachText());
        assertEquals(List.of("A detail"), page.select(nav + " li.legend-lvl-3 > a").eachText());
        assertEquals(List.of("#custom-id", "#sec-a-detail", "#sec-last-2", "#sec-last-3", "#sec-last"),
                page.select(nav + " li a").eachAttr("href"));
        for (final var link : page.select(nav + " li a")) {
            assertEquals(link.text(), page.select(link.attr("href")).text());
        }
    }

    @Test
    public void testTitleAloneKeepsItsAnchorWithoutAnEmptyLegend() {
        assertEquals("[discrete]\n[[sec-guide]]\n== Guide",
                Legend.injectAsciiDoc("[discrete]\n== Guide"));
    }

    @Test
    public void testBookPagesResolveImagesAndTikzFigures(@TempDir final Path tmp)
            throws IOException, InterruptedException {
        final Path input = Files.createDirectories(tmp.resolve("adoc"));
        final Path output = tmp.resolve("out");
        final Path website = tmp.resolve("website");
        final String block = """
                [tikzd]
                ----
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ----
                """;
        Files.writeString(input.resolve("index.adoc"), ":title: Home\n\n" + block);
        final Path published = tmp.resolve("published-tractatus.json");
        Files.writeString(published, """
                [{"slug":"draft","desc":"not ready","enabled":false},
                 {"slug":"chapter","title":"a & b","desc":"one < two"}]
                """);
        Files.writeString(input.resolve("tractatus.adoc"), ":title: Tractatus\n\n++++\n<ol>\n<!-- TRACTATUS-CHAPTERS -->\n</ol>\n++++\n\n" + block);
        Files.writeString(input.resolve("chapter.adoc"), """
                [discrete]
                == Chapter

                image::story/figure.webp[Figure,link={imagesdir}/story/figure.webp]
                """);
        final Path renderer = DocsRunnerProcess.fakeRenderer(tmp);
        final Path prefix = Path.of("docs/python/prefix.adoc").toAbsolutePath();
        final DocsRunnerProcess.Result result = DocsRunnerProcess.run(AsciiDocRunner.class, renderer,
                input.toString(), "--published-tractatus", published.toString(), "-o", output.toString(), "-p", prefix.toString(),
                "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        final Document chapter = Jsoup.parse(Files.readString(website.resolve("tractatus/chapter.html")));
        final String figure = "../images/story/figure.webp";
        assertEquals(List.of(figure), chapter.select("main a.image").eachAttr("href"));
        assertEquals(List.of(figure), chapter.select("main a.image > img").eachAttr("src"));
        final String home = Files.readString(website.resolve("index.html"));
        assertTrue(home.contains("<figure class=\"tikz-figure\"><img src=\"images/index/fig-01.svg\" "
                + "alt=\"figure 1\"></figure>"), () -> home);
        final String tractatus = Files.readString(website.resolve("tractatus/index.html"));
        final Document contents = Jsoup.parse(tractatus);
        assertEquals(List.of("draft", "a & b"), contents.select("main ol .chapter-key").eachText());
        assertEquals(List.of("chapter.html"), contents.select("main ol a").eachAttr("href"));
        assertEquals("one < two", contents.select("main ol a span").first().text());
        assertTrue(tractatus.contains("<figure class=\"tikz-figure\"><img "
                + "src=\"../images/tractatus/index/fig-01.svg\" alt=\"figure 1\"></figure>"), () -> tractatus);
        assertTrue(Files.exists(website.resolve("images/index/fig-01.tex")));
        assertTrue(Files.exists(website.resolve("images/index/fig-01.svg")));
        assertTrue(Files.exists(website.resolve("images/tractatus/index/fig-01.tex")));
        assertTrue(Files.exists(website.resolve("images/tractatus/index/fig-01.svg")));
        assertTrue(Files.readString(output.resolve("index.adoc")).contains("images/index/fig-01.svg"));
        assertTrue(Files.readString(output.resolve("tractatus.adoc")).contains("../images/tractatus/index/fig-01.svg"));
    }

    @Test
    public void testSingleFileRendersTheBookPageAtTheBookPath(@TempDir final Path tmp)
            throws IOException, InterruptedException {
        final Path input = Files.createDirectories(tmp.resolve("adoc"));
        final Path output = tmp.resolve("out");
        final Path website = tmp.resolve("website");
        Files.writeString(input.resolve("index.adoc"), ":title: Home\n\n[discrete]\n== Home\n");
        final Path published = tmp.resolve("published-tractatus.json");
        Files.writeString(published, """
                [{"slug":"chapter","desc":"a section body"}]
                """);
        Files.writeString(input.resolve("tractatus.adoc"), ":title: Tractatus\n\n++++\n<ol>\n<!-- TRACTATUS-CHAPTERS -->\n</ol>\n++++\n");
        Files.writeString(input.resolve("chapter.adoc"), "[discrete]\n== Chapter\n\nA section body.\n");
        Files.writeString(input.resolve("fragment.adoc"), "A fragment, not a page of its own.\n");
        final Path prefix = Path.of("docs/python/prefix.adoc").toAbsolutePath();
        final Path noRenderer = DocsRunnerProcess.fakeRenderer(tmp);

        // a listed chapter: the page lands under tractatus/ with the section chrome the book gives it
        DocsRunnerProcess.Result result = DocsRunnerProcess.run(AsciiDocRunner.class, noRenderer,
                input.resolve("chapter.adoc").toString(), "-o", output.toString(), "-p", prefix.toString(),
                "--published-tractatus", published.toString(), "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        final Path chapterPage = website.resolve("tractatus/chapter.html");
        assertTrue(Files.exists(chapterPage), result::output);
        assertFalse(Files.exists(website.resolve("chapter.html")), "the section page must not land at the website root");
        final String chapter = Files.readString(chapterPage);
        assertTrue(chapter.contains("../css/tractatus.css"), () -> chapter);
        assertTrue(chapter.contains("Chapter"), () -> chapter);

        // index: a chrome page at the website root, as the book renders it
        result = DocsRunnerProcess.run(AsciiDocRunner.class, noRenderer,
                input.resolve("index.adoc").toString(), "-o", output.toString(), "-p", prefix.toString(),
                "--published-tractatus", published.toString(), "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        assertTrue(Files.exists(website.resolve("index.html")), result::output);

        // the tractatus arrival: tractatus/index.html, never a root tractatus.html
        result = DocsRunnerProcess.run(AsciiDocRunner.class, noRenderer,
                input.resolve("tractatus.adoc").toString(), "-o", output.toString(), "-p", prefix.toString(),
                "--published-tractatus", published.toString(), "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        assertEquals(List.of("chapter.html"), Jsoup.parse(Files.readString(website.resolve("tractatus/index.html")))
                .select("main ol a").eachAttr("href"));
        assertFalse(Files.exists(website.resolve("tractatus.html")), "the arrival page belongs under tractatus/");

        // a file the book renders no page for keeps the standalone page at the website root
        result = DocsRunnerProcess.run(AsciiDocRunner.class, noRenderer,
                input.resolve("fragment.adoc").toString(), "-o", output.toString(), "-p", prefix.toString(),
                "--published-tractatus", published.toString(), "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        assertTrue(Files.exists(website.resolve("fragment.html")), result::output);
        assertFalse(Files.exists(website.resolve("tractatus/fragment.html")), result::output);
        assertTrue(result.output().contains("not a book page"), result::output);
    }
}
