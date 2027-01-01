/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.strct;

import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Map;
import java.util.TreeMap;

/** Each distinct integer labels one column. A gap in the integer domain costs no space. */
final class Histogram {
    private static final String BLOCKS = " ▁▂▃▄▅▆▇█";
    private static final int HEIGHT = 8;

    private Histogram() {}

    static String draw(final Obj input) {
        final Map<Long, Long> bins = new TreeMap<>();
        input.stream().forEachOrdered(value -> {
            final var point = value.tid().p();
            if (!value.isInt() || !point.isExact() || point.bound() < 0)
                throw MTronException.of("histo_str expects integers with exact nonnegative point coefficients");
            if (!point.isZero()) bins.merge(value.intValue(), point.bound(), Math::addExact);
        });
        if (bins.isEmpty()) return "";
        final long peak = bins.values().stream().mapToLong(Long::longValue).max().orElseThrow();
        final int width = bins.keySet().stream().mapToInt(key -> key.toString().length()).max().orElseThrow();
        final int step = Math.max(3, width + 1);
        final String axis = Long.toString(peak);
        final String pad = " ".repeat(axis.length());
        final String gap = " ".repeat(step - 1);
        // Round to eighths of a cell. Even a singleton beside a large peak leaves a visible mark.
        final int[] heights = bins.values().stream().mapToInt(count ->
                Math.max(1, (int) Math.round(HEIGHT * 8.0 * count / peak))).toArray();
        final StringBuilder chart = new StringBuilder("\n");
        for (int row = HEIGHT - 1; row >= 0; row--) {
            final StringBuilder line = new StringBuilder(row == HEIGHT - 1 ? axis : pad).append('│');
            for (final int height : heights)
                line.append(gap).append(BLOCKS.charAt(Math.clamp(height - row * 8, 0, 8)));
            chart.append(line.toString().stripTrailing()).append('\n');
        }
        chart.append(pad).append('└').append("─".repeat(step * heights.length)).append('\n').append(pad).append(' ');
        for (final Long key : bins.keySet())
            chart.append(" ".repeat(step - key.toString().length())).append(key);
        return chart.append('\n').toString();
    }
}
