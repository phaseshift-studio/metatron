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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.List;

/** Square Cartesian cells occupy two terminal columns. Row zero in the drawing is the greatest y. */
final class PointPlot {
    private static final String MARKS = "·∘○◉●";
    private static final int EXTENT = 15;

    private PointPlot() {}

    private record Point(BigDecimal x, BigDecimal y, long weight) {}

    static String draw(final Obj input) {
        final List<Point> points = input.stream().map(value -> {
            final var weight = value.tid().p();
            if (!weight.isExact() || weight.bound() < 0)
                throw MTronException.of("pnt_str expects exact nonnegative point coefficients");
            if (!value.isLst() || value.lstValue().size() != 2)
                throw MTronException.of("pnt_str expects [x,y] pairs");
            return new Point(coordinate(value.lstValue().getFirst()), coordinate(value.lstValue().getLast()), weight.bound());
        }).filter(point -> point.weight() > 0).toList();
        if (points.isEmpty()) return "";

        BigDecimal left = points.getFirst().x(), right = left;
        BigDecimal bottom = points.getFirst().y(), top = bottom;
        for (final Point point : points) {
            left = left.min(point.x());
            right = right.max(point.x());
            bottom = bottom.min(point.y());
            top = top.max(point.y());
        }
        final BigDecimal span = right.subtract(left).max(top.subtract(bottom));
        // Keep the same scale on both axes, and whole steps on small integer lattices.
        final int extent = span.signum() > 0 && span.compareTo(BigDecimal.valueOf(EXTENT)) <= 0 && span.stripTrailingZeros().scale() <= 0
                ? span.intValue() * (EXTENT / span.intValue()) : EXTENT;
        final BigInteger[][] grid = new BigInteger[extent + 1][extent + 1];
        BigInteger peak = BigInteger.ZERO;
        int last = 0;
        for (final Point point : points) {
            final int x = position(point.x().subtract(left), span, extent);
            final int y = position(point.y().subtract(bottom), span, extent);
            final BigInteger weight = BigInteger.valueOf(point.weight());
            grid[y][x] = grid[y][x] == null ? weight : grid[y][x].add(weight);
            peak = peak.max(grid[y][x]);
            last = Math.max(last, y);
        }
        final StringBuilder drawing = new StringBuilder("\n");
        for (int y = last; y >= 0; y--) {
            final StringBuilder row = new StringBuilder();
            for (final BigInteger weight : grid[y]) {
                final double ratio = weight == null ? 0 : weight.doubleValue() / peak.doubleValue();
                row.append(weight == null ? ' ' : MARKS.charAt((int) Math.round((MARKS.length() - 1) * ratio))).append(' ');
            }
            drawing.append(row.toString().stripTrailing()).append('\n');
        }
        return drawing.toString();
    }

    private static BigDecimal coordinate(final Obj value) {
        if (value.isInt()) return BigDecimal.valueOf(value.intValue());
        if (value.isReal() && Double.isFinite(value.realValue())) return BigDecimal.valueOf(value.realValue());
        throw MTronException.of("pnt_str expects finite numeric coordinates");
    }

    private static int position(final BigDecimal offset, final BigDecimal span, final int extent) {
        return span.signum() == 0 ? 0 : offset.multiply(BigDecimal.valueOf(extent)).divide(span, 0, RoundingMode.HALF_UP).intValue();
    }
}
