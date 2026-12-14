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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.phaseshift.metatron.AbstractMetatronTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** AsciiDocRunner compiles {@code [tikzd]} blocks to page-local SVG sidecars. */
public class AsciiDocRunnerTest extends AbstractMetatronTest {

    @Test
    public void testBookPagesCompileTikzBlocksToDistinctFigures(@TempDir final Path tmp)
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
        Files.writeString(input.resolve("tractatus.adoc"), ":title: Tractatus\n\n" + block);
        final Path renderer = DocsRunnerProcess.fakeRenderer(tmp);
        final Path prefix = Path.of("docs/python/prefix.adoc").toAbsolutePath();
        final DocsRunnerProcess.Result result = DocsRunnerProcess.run(AsciiDocRunner.class, renderer,
                input.toString(), "-o", output.toString(), "-p", prefix.toString(),
                "--html", website.toString());
        assertEquals(0, result.exitCode(), result::output);
        final String home = Files.readString(website.resolve("index.html"));
        assertTrue(home.contains("<figure class=\"tikz-figure\"><img src=\"images/index/fig-01.svg\" "
                + "alt=\"figure 1\"></figure>"), () -> home);
        final String tractatus = Files.readString(website.resolve("tractatus/index.html"));
        assertTrue(tractatus.contains("<figure class=\"tikz-figure\"><img "
                + "src=\"../images/tractatus/index/fig-01.svg\" alt=\"figure 1\"></figure>"), () -> tractatus);
        assertTrue(Files.exists(website.resolve("images/index/fig-01.tex")));
        assertTrue(Files.exists(website.resolve("images/index/fig-01.svg")));
        assertTrue(Files.exists(website.resolve("images/tractatus/index/fig-01.tex")));
        assertTrue(Files.exists(website.resolve("images/tractatus/index/fig-01.svg")));
        assertTrue(Files.readString(output.resolve("index.adoc")).contains("images/index/fig-01.svg"));
        assertTrue(Files.readString(output.resolve("tractatus.adoc")).contains("../images/tractatus/index/fig-01.svg"));
    }
}
