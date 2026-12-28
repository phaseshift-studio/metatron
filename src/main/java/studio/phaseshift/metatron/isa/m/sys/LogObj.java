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

import static studio.phaseshift.metatron.Tokens.MACH_ISA_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyObjLogger;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

public class LogObj extends MRec {

    public static final fURI LOG_TID = MACH_ISA_TID.extend("log");

    private static final Map<String, Level> THRESHOLDS = Map.of(
            Tokens.TRACE,
            Level.TRACE,
            Tokens.DEBUG,
            Level.DEBUG,
            Tokens.INFO,
            Level.INFO,
            Tokens.WARN,
            Level.WARN,
            Tokens.ERROR,
            Level.ERROR);

    public LogObj(final Obj log) {
        super(new LinkedHashMap<>(log.recValue()), LOG_TID, null);
    }

    protected LogObj(final Rec levels, final fURI vid) {
        super(mutableMap(uri(Tokens.LEVEL), levels), LOG_TID, vid);
    }

    public static LogObj from(final Rec log) {
        return new LogObj(log);
    }

    public static LogObj of(final Rec levels, final fURI vid) {
        GraphittyObjLogger.setLogger(vid);
        return new LogObj(levels, vid);
    }

    /**
     * A sink rec bound to {@code vid} <em>without</em> re-pointing the (JVM-global) logger — for a caller whose
     * stored address and whose read address are not the same written form. A per-machine sink is exactly that: it is
     * STORED absolutely ({@code <vid>/sys/log}), because a stored vid beginning with {@code ~} is self-referential
     * (its entries inherit it, and expanding it re-reads against whatever machine is current), while {@link
     * GraphittyObjLogger} holds the {@code ~}-relative form so every frame reads its own.
     */
    public static LogObj sink(final Rec levels, final fURI vid) {
        return new LogObj(levels, vid);
    }

    public static Level getSLF4J() {
        final ch.qos.logback.classic.Logger root =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        return org.slf4j.event.Level.valueOf(root.getLevel().toString());
    }

    public static Uri setSLF4J(final String level) {
        final ch.qos.logback.classic.Logger root =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        if (null == level || level.isEmpty())
            return uri(
                    root.getLevel().toString(),
                    f(root.getClass().getCanonicalName().replace(".", "/")));
        root.setLevel(ch.qos.logback.classic.Level.valueOf(level));
        return uri(level);
    }

    public boolean check(final Level level, final fURI sender) {
        return check(this, level, sender);
    }

    public static boolean check(final Obj sink, final Level level, final fURI sender) {
        if (!(sink instanceof Rec rec) || !(rec.jvm().get(uri(Tokens.LEVEL)) instanceof Rec levels)) return false;
        boolean admitted = false;
        for (final var rule : levels.jvm().entrySet()) {
            if (!(rule.getKey() instanceof Uri key) || !(rule.getValue() instanceof Lst patterns)) continue;
            final String name = key.uriValue().toString().toLowerCase(Locale.ROOT);
            final boolean off = "off".equals(name);
            final Level threshold = THRESHOLDS.get(name);
            if (!off && (admitted || threshold == null || level.toInt() < threshold.toInt())) continue;
            if (patterns.elements().anyMatch(pattern -> pattern.isUri() && sender.test(pattern.uriValue()))) {
                if (off) return false;
                admitted = true;
            }
        }
        return admitted;
    }
}
