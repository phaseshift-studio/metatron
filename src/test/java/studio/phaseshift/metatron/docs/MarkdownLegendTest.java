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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/*
 * The markdown legend: a standalone [legend] line (optionally [legend?query])
 * opts a document into a legend-index toc, and inject() anchors the rendered
 * h2..h6 headings and prepends the contents, a nav holding a details list (a rail
 * in a wide margin, a closed Contents line below it). Pure string probes — no VM,
 * no temp files.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MarkdownLegendTest extends AbstractMetatronTest {

    private static final fURI NO_PARAMS = f("legend");

    @ParameterizedTest
    @CsvSource(value = {
            "'[legend]'%true%a standalone flag line opts in",
            "'  [legend]  '%true%indentation does not hide the flag",
            "'[legend]\n## One'%true%the flag beside a heading",
            "'[legend?align=right&right=10px]'%true%a parameterized flag opts in",
            "'see [legend] in prose'%false%the flag mid-line is not a directive",
            "'[other]\n## One'%false%another bracket word is not the flag",
            "'## One\n## Two'%false%no flag, no legend",
            "''%false%an empty body",
    }, delimiter = '%')
    public void testSpecPresence(final String markdown, final boolean present, final String desc) {
        assertEquals(present, MarkdownLegend.spec(markdown) != null, desc);
    }

    @Test
    public void testSpecStripsTheFlagLine() {
        final MarkdownLegend.Spec spec = MarkdownLegend.spec("## One\n[legend]\n## Two");
        assertNotNull(spec);
        assertEquals("## One\n## Two", spec.markdown());
        assertFalse(spec.params().hasQ(), "a bare [legend] carries no query");
    }

    @Test
    public void testSpecParsesTheQuery() {
        final MarkdownLegend.Spec spec = MarkdownLegend.spec("## One\n[legend?align=right&right=10px]\n## Two");
        assertNotNull(spec);
        assertFalse(spec.markdown().contains("[legend]"), "the flag must be stripped: " + spec.markdown());
        assertTrue(spec.params().hasQ());
        assertEquals("right", spec.params().qValue("align", String.class));
        assertEquals("10px", spec.params().qValue("right", String.class));
    }

    @Test
    public void testInjectAnchorsHeadingsAndPrependsLegend() {
        final String out = MarkdownLegend.inject("<h2>First</h2><p>x</p><h3>Second Thing</h3>", NO_PARAMS);
        assertTrue(out.startsWith("<nav class=\"legend-index legend-right\" aria-label=\"Contents\">"), out);
        assertTrue(out.contains("<details>\n<summary>Contents</summary>\n<ul>\n"), out);
        assertTrue(out.contains("<li class=\"legend-lvl-2\"><a href=\"#sec-first\">First</a></li>"), out);
        assertTrue(out.contains("</ul>\n</details>\n</nav>\n<h2 id=\"sec-first\">"), out);
        assertTrue(out.contains("<h2 id=\"sec-first\">First</h2>"), out);
        assertTrue(out.contains("<h3 id=\"sec-second-thing\">Second Thing</h3>"), out);
        assertTrue(out.contains("<a href=\"#sec-first\">First</a>"), out);
        assertTrue(out.contains("<a href=\"#sec-second-thing\">Second Thing</a>"), out);
    }

    @Test
    public void testInjectDedupesRepeatedHeadingText() {
        final String out = MarkdownLegend.inject("<h2>Dup</h2><h2>Dup</h2><h2>Dup</h2>", NO_PARAMS);
        assertTrue(out.contains("<h2 id=\"sec-dup\">Dup</h2>"), out);
        assertTrue(out.contains("<h2 id=\"sec-dup-2\">Dup</h2>"), out);
        assertTrue(out.contains("<h2 id=\"sec-dup-3\">Dup</h2>"), out);
    }

    @Test
    public void testInjectHonorsAnExistingHeadingId() {
        final String out = MarkdownLegend.inject("<h2 id=\"custom\">Keep</h2>", NO_PARAMS);
        assertTrue(out.contains("<h2 id=\"custom\">Keep</h2>"), "an authored id must survive: " + out);
        assertTrue(out.contains("<a href=\"#custom\">Keep</a>"), out);
        assertFalse(out.contains("id=\"sec-keep\""), "no generated id when one is authored: " + out);
    }

    @Test
    public void testInjectStripsInlineTagsFromTheSlug() {
        final String out = MarkdownLegend.inject("<h2>A <code>thing</code> here</h2>", NO_PARAMS);
        assertTrue(out.contains("id=\"sec-a-thing-here\""), out);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // align names the margin the rail sits in, a class rather than a declaration
            "legend?align=right&right=10px%<nav class=\"legend-index legend-right\" aria-label=\"Contents\" style=\"margin-right:10px;\">",
            "legend?align=left%<nav class=\"legend-index legend-left\" aria-label=\"Contents\">",
            // width is the rail's width, so the closed line below the rail keeps the column's
            "legend?width=260px%<nav class=\"legend-index legend-right\" aria-label=\"Contents\" style=\"--legend-width:260px;\">",
            // an edge is a margin, never a positional offset
            "legend?left=1.8em%<nav class=\"legend-index legend-right\" aria-label=\"Contents\" style=\"margin-left:1.8em;\">",
    }, delimiter = '%')
    public void testInjectHonorsLegendParams(final String flag, final String nav) {
        final String out = MarkdownLegend.inject("<h2>One</h2>", f(flag));
        assertTrue(out.startsWith(nav), out);
    }

    @Test
    public void testInjectWithoutHeadingsIsIdentity() {
        final String html = "<p>no headings</p>";
        assertEquals(html, MarkdownLegend.inject(html, NO_PARAMS));
    }
}
