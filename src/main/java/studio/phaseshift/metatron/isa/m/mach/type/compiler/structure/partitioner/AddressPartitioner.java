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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner;

import static studio.phaseshift.metatron.Tokens.APPLY;
import static studio.phaseshift.metatron.Tokens.PARTS;
import static studio.phaseshift.metatron.Tokens.PROJECTION;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ADDRESS_PARTITIONER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCT_PARTITION_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.configured;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.invoke;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.List;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Partitioner;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

/** Partition a literal read into its aligned URI terms. */
public final class AddressPartitioner extends Component.Base implements Partitioner {

    public AddressPartitioner(final fURI vid) {
        this(rec(), vid);
    }

    public AddressPartitioner(final Rec overrides, final fURI vid) {
        super(configured(mutableMap(
                uri(APPLY), instLambda(lst(T(URI_TID)), (_, inst) -> partition(inst.arg(0))),
                uri(PROJECTION), instLambda((lhs, inst) -> {
                    if (!lhs.hasVID() || lhs.vid().name().isEmpty())
                        throw MTronException.of("projection requires a value with a vid");
                    return uri(lhs.vid().name());
                })), overrides), MACH_ADDRESS_PARTITIONER_TID, vid);
    }

    @Override
    public Rec apply(final Obj source) {
        return invoke(this, APPLY, source).asRec();
    }

    private static Rec partition(final Obj source) {
        final Machine machine = Machine.current();
        final fURI address = Machine.Helper.align(machine, Partitioner.Helper.written(source.uriValue()));
        // A projected row has a common parent. Route its fields only after that parent has been matched.
        final List<Obj> parts = address.hasBranches() && address.branches().anyMatch(term -> null != term.firstTag())
                ? List.of(uri(address))
                : address.branches().flatMap(term -> Machine.Helper.align(machine, term).branches())
                        .map(term -> (Obj) uri(term)).toList();
        return rec(PARTS, lst(parts, MACH_STRUCT_PARTITION_TID, null));
    }
}
