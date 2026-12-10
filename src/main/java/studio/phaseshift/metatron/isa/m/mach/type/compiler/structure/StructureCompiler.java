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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCTURE_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.Map;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner.AddressPartitioner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.validator.AddressValidator;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

/** The compiler's independently inspectable stages for arranging a read. */
public final class StructureCompiler extends Component.Base {

    public StructureCompiler() {
        this(Map.of(), null);
    }

    public StructureCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(mutableMap(
                uri(PARTITIONER), new AddressPartitioner(null),
                uri(ASSIGNER), new RouteAssigner(null),
                uri(REFERENCER), new AddressReferencer(null),
                uri(VALIDATOR), new AddressValidator(null)), MACH_STRUCTURE_TID, vid);
        this.jvm().putAll(overrides);
    }

    public Assigner assigner() {
        return this.atDirect(ASSIGNER).as();
    }

    public Referencer referencer() {
        return this.atDirect(REFERENCER).as();
    }

    @Override
    public Rec apply(final Obj source) {
        final Partitioner partitioner = this.atDirect(PARTITIONER).as();
        final Validator validator = this.atDirect(VALIDATOR).as();
        final Rec arrangement = this.referencer().apply(this.assigner().apply(partitioner.apply(source)));
        if (!validator.apply(arrangement).boolValue())
            throw MTronException.of("invalid read arrangement: %s", arrangement);
        return arrangement;
    }
}
