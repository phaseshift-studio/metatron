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
import studio.phaseshift.metatron.furi.fURI;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * The contents rail shared by Markdown articles and AsciiDoc pages.
 * Markdown opts in with a standalone {@code [legend]} or {@code [legend?query]}.
 * AsciiDoc uses its discrete headings and places the legend after the page title.
 * Both render a native Contents disclosure that the site opens in a wide margin.
 */
final class Legend {

    private Legend() {
    }

    /** A standalone {@code [legend]} line — optionally {@code [legend?query]} — is the opt-in flag. */
    private static final Pattern FLAG = Pattern.compile("(?m)^[ \\t]*\\[legend([^\\]]*)][ \\t]*\\R?");

    /** A rendered heading after {@code MarkdownRunner}'s heading shift: {@code h2}–{@code h6}. */
    private static final Pattern HEADING = Pattern.compile("<h([2-6])([^>]*)>(.*?)</h\\1>", Pattern.DOTALL);

    /** Consume verbatim blocks whole so heading examples and commented-out sections never enter the legend. */
    private static final Pattern ADOC_BLOCK = Pattern.compile(
            "(?m)^(?<fence>\\+{4,}|-{4,}|\\.{4,}|/{4,})\\h*\\R(?s:.*?)(?:^\\k<fence>\\h*$|\\z)"
                    + "|^\\[discrete]\\R(?:\\[\\[(?<id>[^\\]]+)\\]\\]\\R)?(?<level>={1,6})\\h+(?<title>.+)");

    /** An existing {@code id="…"} inside a heading's attribute tail. */
    private static final Pattern ID = Pattern.compile("\\sid\\s*=\\s*\"([^\"]+)\"");

    /**
     * A parsed {@code [legend]} directive: the body with its flag line(s) removed,
     * and the directive parsed as {@code legend?…} — its query keys are the knobs
     * {@link #inject(String, fURI)} turns into the box's inline style.
     */
    record Spec(String markdown, fURI params) {
    }

    /**
     * Parse the flag out of a markdown body; null when no {@code [legend]} line is
     * present. The params fURI is {@code legend} with any authored query attached,
     * so {@code params.hasQ()} is true exactly when the flag carried parameters.
     */
    static Spec spec(final String markdown) {
        final Matcher m = FLAG.matcher(markdown);
        if (!m.find()) return null;
        final String query = m.group(1);
        return new Spec(m.replaceAll(""), f("legend" + query));
    }

    /**
     * Inject the legend into a rendered body fragment: every {@code h2}–{@code h6}
     * that lacks an {@code id} gains one (deduplicated), and a
     * {@code legend-index} nav linking them is prepended, its list inside a
     * {@code details} whose summary reads "Contents". The nav carries the side
     * class and inline style derived from {@code params}.
     */
    static String inject(final String html, final fURI params) {
        final List<Heading> headings = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        final Matcher matcher = HEADING.matcher(html);
        final StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            final String level = matcher.group(1);
            final String attrs = matcher.group(2);
            final String inner = matcher.group(3);
            final String plain = inner.replaceAll("<[^>]+>", "").strip();
            final String existing = existingId(attrs);
            final String anchor = existing != null ? existing : uniqueAnchor(plain, used);
            if (existing != null) {
                used.add(anchor);
                matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(0)));
            } else {
                matcher.appendReplacement(out, Matcher.quoteReplacement(
                        "<h" + level + " id=\"" + anchor + "\"" + attrs + ">" + inner + "</h" + level + ">"));
            }
            headings.add(new Heading(anchor, inner, Integer.parseInt(level)));
        }
        matcher.appendTail(out);

        return render(headings, params) + out;
    }

    /**
     * A {@code sec-*} anchor unique within the document: the slug of {@code text},
     * with {@code -2}, {@code -3}, … appended when the slug is already taken.
     */
    private static String uniqueAnchor(final String text, final Set<String> used) {
        final String base = DocsUtil.generateAnchorId(text);
        String anchor = base;
        for (int n = 2; !used.add(anchor); n++) {
            anchor = base + "-" + n;
        }
        return anchor;
    }

    private static String existingId(final String attrs) {
        final Matcher m = ID.matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    /** Add discrete heading anchors and insert the shared legend as an AsciiDoc passthrough block. */
    static String injectAsciiDoc(final String adocText) {
        if (adocText.contains("legend-index")) {
            return adocText;
        }

        final List<Heading> headings = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        final Matcher matcher = ADOC_BLOCK.matcher(adocText);
        // Reserve authored anchors even when their headings occur after a generated one.
        matcher.results().map(match -> match.group("id")).filter(Objects::nonNull).forEach(used::add);
        matcher.reset();
        final StringBuilder result = new StringBuilder();
        int afterTitle = -1;
        while (matcher.find()) {
            if (matcher.group("fence") != null) continue;
            final String level = matcher.group("level");
            final String text = matcher.group("title").strip();
            final String anchor = matcher.group("id") != null ? matcher.group("id") : uniqueAnchor(text, used);
            matcher.appendReplacement(result, Matcher.quoteReplacement("[discrete]\n[[" + anchor + "]]\n" + level + " " + text));
            if (afterTitle < 0 && level.equals("==")) {
                afterTitle = result.length();
            } else {
                // The title is h2 in AsciiDoc, so its h3 sections are top-level entries in the legend.
                headings.add(new Heading(anchor, Entities.escape(text), Math.max(2, level.length() - 1)));
            }
        }
        matcher.appendTail(result);
        if (afterTitle >= 0 && !headings.isEmpty()) {
            result.insert(afterTitle, "\n\n++++\n" + render(headings, null) + "++++\n");
        }
        return result.toString();
    }

    private record Heading(String anchor, String text, int level) {
    }

    private static String render(final List<Heading> headings, final fURI params) {
        if (headings.isEmpty()) return "";
        final String side = null != params && params.hasQ("align") && "left".equals(
                params.qValue("align", String.class)) ? "left" : "right";
        final String style = style(params);
        final StringBuilder legend = new StringBuilder("<nav class=\"legend-index legend-").append(side)
                .append("\" aria-label=\"Contents\"");
        if (!style.isEmpty()) legend.append(" style=\"").append(style).append('"');
        legend.append(">\n<details>\n<summary>Contents</summary>\n<ul>\n");
        for (final Heading h : headings) {
            legend.append("<li class=\"legend-lvl-").append(h.level)
                    .append("\"><a href=\"#").append(h.anchor).append("\">")
                    .append(h.text).append("</a></li>\n");
        }
        legend.append("</ul>\n</details>\n</nav>\n");
        return legend.toString();
    }

    /**
     * The nav's inline style from a flag's query. {@code align} is the side class,
     * not a declaration; {@code width} is the rail's width, {@code --legend-width},
     * so the closed line below the rail keeps the column's width; the four edges
     * name margins, and every other key is a raw CSS declaration.
     */
    private static String style(final fURI params) {
        if (params == null || !params.hasQ()) return "";
        final StringBuilder style = new StringBuilder();
        for (final Map.Entry<String, String> kv : params.qMap().entrySet()) {
            if ("align".equals(kv.getKey())) continue;
            style.append(property(kv.getKey())).append(':').append(kv.getValue()).append(';');
        }
        return style.toString();
    }

    /**
     * The CSS property a flag key names: {@code width} is the rail's width
     * variable, and the four edges are margins (spacing), never the positional
     * offsets {@code right} etc. would be.
     */
    private static String property(final String key) {
        return switch (key) {
            case "width" -> "--legend-width";
            case "top", "right", "bottom", "left" -> "margin-" + key;
            default -> key;
        };
    }
}
