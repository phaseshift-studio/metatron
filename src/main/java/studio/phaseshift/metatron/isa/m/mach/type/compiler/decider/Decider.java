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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.decider;

import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import static studio.phaseshift.metatron.Tokens.APPLY;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The compiler branch that selects among the candidates in one report. */
public interface Decider extends Compiler.Branch {

    Obj DISTRIBUTED = uri("distributed");

    /** The distributed policy or weighted paths from a workload through its history to an execution mode. */
    default Obj policy() {
        return this.atDirect("policy");
    }

    /** Configure this decider; noobj restores selection by cost. */
    default Decider policy(final Obj value) {
        if (value.isNoObj()) this.jvm().remove(uri("policy"));
        else this.jvm().put(uri("policy"), value);
        return this;
    }

    @Override
    default Rec apply(final Obj source) {
        // Compiling a selector over its own report would record that report inside its observations.
        final Report active = Report.current();
        final Report observer = source == active ? Report.NoopReport.INSTANCE : active;
        return observer.within(() -> this.atDirect(APPLY).asInst().apply(source).asRec());
    }
}
