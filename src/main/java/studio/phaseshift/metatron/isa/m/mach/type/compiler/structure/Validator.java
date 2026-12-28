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

import static studio.phaseshift.metatron.Tokens.VALIDATOR;

import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Bool;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** Check the structural contract of a read arrangement. */
public interface Validator extends Component, Compiler.Stage<Bool> {

    @Override
    default Bool apply(final Obj source, final Report report) {
        if (report == Report.NoopReport.INSTANCE) return Compiler.Stage.super.apply(source, report);
        return report.within(() -> StructureCompiler.observe(VALIDATOR, source, report, () -> this.apply(source)));
    }

    @Override
    Bool apply(Obj source);

    /** Compare the full answers at each logical traversal, preserving keys, order and multiplicity. */
    Rec sample(Lst traversals, Rec reference, Rec view);
}
