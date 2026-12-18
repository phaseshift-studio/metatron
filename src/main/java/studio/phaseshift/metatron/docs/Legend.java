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

import studio.phaseshift.metatron.furi.fURI;

import java.util.List;
import java.util.Map;

/** The responsive contents shared by Markdown articles and AsciiDoc pages. */
final class Legend {

    private Legend() {
    }

    record Heading(String anchor, String text, int level) {
    }

    static String render(final List<Heading> headings, final fURI params) {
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
