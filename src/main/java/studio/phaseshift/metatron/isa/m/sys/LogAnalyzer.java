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

package studio.phaseshift.metatron.isa.m.sys;

import static studio.phaseshift.metatron.Tokens.LEVEL;
import static studio.phaseshift.metatron.Tokens.SOURCE;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.event.Level;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** The counters read at a machine's log sink, grouped by severity and by the complete sender URI. */
public final class LogAnalyzer extends BasicAnalyzer {
    public void count(final Level level, final fURI sender) {
        this.incr(sender.q(LEVEL, level.name().toLowerCase(Locale.ROOT)), 1L);
    }

    @Override
    public Analysis analysis() {
        // Read each (sender, level) counter once. Even while writers are active the two totals agree.
        final Map<String, Long> events = new TreeMap<>();
        final Map<String, Long> sources = new TreeMap<>();
        this.forEachCounter((probe, count) -> {
            events.merge(probe.qValue(LEVEL, String.class), count, Long::sum);
            sources.merge(probe.qLess().toString(), count, Long::sum);
        });
        return new BasicAnalysis(mutableMap(uri("events"), counters(events), uri(SOURCE), counters(sources)));
    }

    private static Rec counters(final Map<String, Long> counts) {
        final Map<Obj, Obj> readings = new LinkedHashMap<>();
        counts.forEach((name, count) -> readings.put(uri(name), BasicAnalysis.counter(count)));
        return rec(readings);
    }
}
