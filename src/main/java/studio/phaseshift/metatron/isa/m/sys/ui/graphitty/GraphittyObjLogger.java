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

package studio.phaseshift.metatron.isa.m.sys.ui.graphitty;

import static studio.phaseshift.metatron.furi.fURI.Singleton.NOOBJ;

import org.slf4j.event.Level;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.sys.LogObj;
import studio.phaseshift.metatron.isa.m.type.Obj;

public class GraphittyObjLogger extends GraphittyLogger {

    private static volatile fURI LOG_VID = NOOBJ;

    public GraphittyObjLogger(final Obj source) {
        super(source);
    }

    public static void setLogger(final fURI logvid) {
        LOG_VID = logvid;
    }

    @Override
    protected fURI sinkAddress() {
        return LOG_VID;
    }

    @Override
    protected boolean accepts(final Level level, final Obj sink) {
        if (sink == null) return super.accepts(level, null);
        return sink.isNoObj()
                || LogObj.check(sink, level, ((Obj) this.source).vidOrTid().basePath());
    }

    @Override
    public GraphittyObjLogger info(final Object f, final Object... args) {
        this.logLevel(Level.INFO, f, args);
        return this;
    }

    @Override
    public GraphittyObjLogger debug(final Object f, final Object... args) {
        this.logLevel(Level.DEBUG, f, args);
        return this;
    }

    @Override
    public GraphittyObjLogger trace(final Object f, final Object... args) {
        this.logLevel(Level.TRACE, f, args);
        return this;
    }

    @Override
    public GraphittyObjLogger warn(final Object f, final Object... args) {
        this.logLevel(Level.WARN, f, args);
        return this;
    }

    @Override
    public GraphittyObjLogger error(final Object f, final Object... args) {
        this.logLevel(Level.ERROR, f, args);
        return this;
    }
}
