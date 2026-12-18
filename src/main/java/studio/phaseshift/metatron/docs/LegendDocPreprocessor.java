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

import org.jsoup.nodes.Entities;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scans an adoc file for {@code [discrete]} section headings, auto-generates
 * {@code [[sec-*]]} anchors for headings that lack them, and injects a
 * responsive contents after the first {@code ==} heading.
 *
 * <p>Runs BEFORE {@link MtronPreprocessor} so it operates on raw adoc.</p>
 *
 * <h3>Heading detection</h3>
 * Matches lines of the form:
 * <pre>
 * [discrete]
 * [[optional-anchor]]
 * === Section Title
 * </pre>
 * The first {@code ==} heading is treated as the document title and excluded
 * from the legend.
 *
 * <h3>Anchor generation</h3>
 * If a heading already carries a {@code [[anchor]]} it is reused.
 * Otherwise an ID is derived from the heading text:
 * lowercased, non-alphanumerics stripped, spaces → hyphens, prefixed with
 * {@code sec-}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class LegendDocPreprocessor {

    /**
     * Matches a discrete heading with an optional inline anchor.
     * Group 1 = existing anchor id (nullable),
     * Group 2 = heading level (=+),
     * Group 3 = heading text.
     */
    private static final Pattern HEADING = Pattern.compile(
            "\\[discrete]\\R(?:\\[\\[([^\\]]+)\\]\\]\\R)?(={1,6})[ \\t]+(.+)");

    /** Detects an existing legend block (AsciiDoc or HTML) — skip if present. */
    private static final Pattern EXISTING_LEGEND = Pattern.compile(
            "legend-index");

    /**
     * Process an adoc string: add anchors, inject legend.
     *
     * @param adocText raw adoc source
     * @return adoc with legend index and anchors
     */
    public String process(final String adocText) {
        // ── 0. Skip if a legend block already exists ──────────────────
        if (EXISTING_LEGEND.matcher(adocText).find()) {
            return adocText;
        }

        final List<Legend.Heading> headings = new ArrayList<>();
        final Matcher matcher = HEADING.matcher(adocText);
        final StringBuilder result = new StringBuilder();
        int afterTitle = -1;
        while (matcher.find()) {
            final String level = matcher.group(2);
            final String text = matcher.group(3).strip();
            final String anchor = matcher.group(1) != null ? matcher.group(1) : DocsUtil.generateAnchorId(text);
            matcher.appendReplacement(result, Matcher.quoteReplacement("[discrete]\n[[" + anchor + "]]\n" + level + " " + text));
            if (afterTitle < 0 && level.equals("==")) {
                afterTitle = result.length();
            } else {
                // The title is h2 in AsciiDoc, so its h3 sections are top-level entries in the legend.
                headings.add(new Legend.Heading(anchor, Entities.escape(text), Math.max(2, level.length() - 1)));
            }
        }
        matcher.appendTail(result);
        if (afterTitle >= 0 && !headings.isEmpty()) {
            result.insert(afterTitle, "\n\n++++\n" + Legend.render(headings, null) + "++++\n");
        }
        return result.toString();
    }
}
