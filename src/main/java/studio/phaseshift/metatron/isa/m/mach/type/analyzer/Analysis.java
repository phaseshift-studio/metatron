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

package studio.phaseshift.metatron.isa.m.mach.type.analyzer;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.widget.TableWidget;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.LOCAL;
import static studio.phaseshift.metatron.Tokens.MACH_ISA_TID;

/**
 * analysis::T — what a component has measured: a {@code Rec} whose paths are probes and whose leaves are meters, a
 * probe nesting as deep as its path ({@code per_inst/0/time} is {@code per_inst => [0 => [time => timer]]}).
 * <p>
 * A meter's tid IS its kind — {@code counter} (a monotonic int), {@code gauge} (a point-in-time real), or
 * {@code timer} (a {@code rec[count, total, min, max]} distribution of nanoseconds). Derived metrics — rates, ratios,
 * means, percentages — are computed on read, never stored, so the stored core is the two mergeable kinds (counter +
 * timer) and {@link Helper#merge} is the monoid that folds one analysis into another: a machine's components, a
 * cluster's machines. An analysis is a VALUE — the {@link Analyzer} that measures it builds a fresh one each time it
 * is read, so a reader can never disturb the meters.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Analysis extends Rec {

    fURI ANALYSIS_TID = MACH_ISA_TID.extend("analysis");
    // a meter's tid is its kind
    fURI COUNTER_TID = ANALYSIS_TID.extend("counter");
    fURI GAUGE_TID = ANALYSIS_TID.extend("gauge");
    fURI TIMER_TID = ANALYSIS_TID.extend("timer");

    final class Helper {
        private Helper() {
        }

        /**
         * Render the typed meter leaves of a single snapshot, a row a probe: a counter shows its count, a gauge its
         * value and a timer its count and its total, least and greatest nanoseconds.
         */
        public static String format(final Analysis snapshot) {
            try (final TableWidget table = new TableWidget(List.of("probe", "meter", "value", "count", "total ns", "min ns", "max ns"))) {
                leaves(snapshot).forEach((path, meter) -> {
                    final fURI kind = meter.tid().basePath();
                    if (TIMER_TID.equals(kind)) {
                        final Rec timer = meter.asRec();
                        table.addRow(List.of(path, kind.name(), "", timer.at("count").intValue(), timer.at("total").intValue(),
                                             timer.at("min").intValue(), timer.at("max").intValue()));
                    } else
                        table.addRow(List.of(path, kind.name(), reading(meter), "", "", "", ""));
                });
                return Graphitty.strip(table.format());
            }
        }

        /**
         * Render a snapshot collated with the analyses of its peers ({@code [<name> => analysis::T, …]}): a row a probe,
         * a column for its own reading ({@code //local}), one for each peer under the name it is held at and one for
         * the total, the merge of them all, a counter showing its count, a gauge its value and a timer its total
         * nanoseconds. A peer's value that is no rec holds no analysis and is left out; with none left, the snapshot
         * renders alone, as {@link #format(Analysis)} renders it.
         */
        public static String format(final Analysis snapshot, final Rec peers) {
            final Map<String, Rec> analyses = new LinkedHashMap<>();
            peers.jvm().forEach((name, analysis) -> {
                if (analysis.isRec())
                    analyses.put(name.isUri() ? name.uriValue().toString() : name.toString(), analysis.asRec());
            });
            if (analyses.isEmpty())
                return format(snapshot);
            final Analysis total = analyses.values().stream().reduce(snapshot, BasicAnalysis::merge, BasicAnalysis::merge);
            final List<String> header = new ArrayList<>(List.of("probe", "meter", "//" + LOCAL));
            header.addAll(analyses.keySet());
            header.add("total");
            final List<Map<String, Obj>> columns = new ArrayList<>(List.of(leaves(snapshot)));
            analyses.values().forEach(analysis -> columns.add(leaves(analysis)));
            columns.add(leaves(total));
            // a row a probe, in the order the columns first name them
            final Map<String, fURI> probes = new LinkedHashMap<>();
            columns.forEach(column -> column.forEach((path, meter) -> probes.putIfAbsent(path, meter.tid().basePath())));
            try (final TableWidget table = new TableWidget(header)) {
                probes.forEach((path, kind) -> {
                    final List<Object> row = new ArrayList<>(List.of(path, kind.name()));
                    columns.forEach(column -> row.add(null == column.get(path) ? "" : reading(column.get(path))));
                    table.addRow(row);
                });
                return Graphitty.strip(table.format());
            }
        }

        /** the meters of an analysis by their probe paths, in the order a traversal of it meets them */
        private static Map<String, Obj> leaves(final Rec analysis) {
            final Map<String, Obj> leaves = new LinkedHashMap<>();
            leaves(leaves, "", analysis);
            return leaves;
        }

        private static void leaves(final Map<String, Obj> leaves, final String prefix, final Rec group) {
            group.jvm().forEach((key, reading) -> {
                final String name = key.isUri() ? key.uriValue().toString() : key.toString();
                final String path = prefix.isEmpty() ? name : prefix + "/" + name;
                final fURI kind = reading.tid().basePath();
                if (COUNTER_TID.equals(kind) || GAUGE_TID.equals(kind) || TIMER_TID.equals(kind))
                    leaves.put(path, reading);
                else if (reading.isRec())
                    leaves(leaves, path, reading.asRec());
            });
        }

        /** a meter's one reading: a counter's count, a gauge's value, a timer's total nanoseconds */
        private static Object reading(final Obj meter) {
            final fURI kind = meter.tid().basePath();
            if (COUNTER_TID.equals(kind))
                return meter.intValue();
            if (GAUGE_TID.equals(kind))
                return meter.realValue();
            return meter.asRec().at("total").intValue();
        }

        /**
         * the monoid — merge two analyses pointwise: union the paths, combine the meters per kind (counter → sum,
         * timer → count/total/min/max, gauge → last-write).
         */
        public static Analysis merge(final Analysis a, final Analysis b) {
            return BasicAnalysis.merge(a, b);
        }
    }
}
