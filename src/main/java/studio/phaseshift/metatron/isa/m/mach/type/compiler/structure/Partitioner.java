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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure;

import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

import studio.phaseshift.metatron.furi.fURI;
import static studio.phaseshift.metatron.Tokens.PARTITIONER;

import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** Decompose a source into logical parts in read order. */
public interface Partitioner extends Component, Compiler.Stage<Rec> {

    @Override
    default Rec apply(final Obj source, final Report report) {
        if (report == Report.NoopReport.INSTANCE) return Compiler.Stage.super.apply(source, report);
        return report.within(() -> StructureCompiler.observe(PARTITIONER, source, report, () -> this.apply(source)));
    }

    @Override
    Rec apply(Obj source);

    final class Helper {

        private Helper() {}

        /** Resolve a single literal auto-reference in the read's own argument frame. */
        public static fURI written(final fURI read) {
            final Obj bound = read.isRelative() && !read.hasScheme() ? Memory.argStack().binding(read) : noobj();
            final Inst alias = bound.isObjCall() && 1 == bound.asCall().insts().size()
                    ? bound.asCall().insts().getFirst()
                    : null;
            return null != alias && alias.isAutoFrom() && alias.arg(0).isUri() && alias.tid().s().isOne()
                    && (null == alias.tid().p() || alias.tid().p().isOne()) ? alias.arg(0).uriValue() : read;
        }
    }
}
