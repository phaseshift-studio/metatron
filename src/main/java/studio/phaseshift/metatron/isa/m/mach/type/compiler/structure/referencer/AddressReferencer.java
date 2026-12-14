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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Referencer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ADDRESS_REFERENCER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.invoke;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * Derive the addresses used when a read or write runs at its owner.
 */
public final class AddressReferencer extends Component.Base implements Referencer {

    public AddressReferencer(final fURI vid) {
        this(rec(), vid);
    }

    public AddressReferencer(final Rec overrides, final fURI vid) {
        super(configured(mutableMap(
                      uri(APPLY), instLambda(lst(T(REC_TID)), (_, inst) -> inst.arg(0).asRec()),
                      uri(REWRITE), instLambda((lhs, inst) -> {
                          final Rec part = lhs.asRec();
                          return code(List.of(instB(START_INST_TID, lst(part.<Obj>atDirect(OBJ))),
                                              instB(TO_INST_TID, lst(part.<Obj>atDirect(TARGET)))));
                      }),
                      uri(FROM), instLambda(lst(T(URI_TID)), (_, inst) -> uri(ownerRead(inst.arg(0).uriValue()))),
                      uri(TO), instLambda(lst(T(URI_TID)), (_, inst) -> uri(ownerWrite(inst.arg(0).uriValue())))), overrides),
              MACH_ADDRESS_REFERENCER_TID, vid);
    }

    @Override
    public Rec apply(final Obj source) {
        return invoke(this, APPLY, source).asRec();
    }

    @Override
    public fURI read(final fURI address) {
        return this.reference(FROM, address);
    }

    @Override
    public fURI write(final fURI address) {
        return this.reference(TO, address);
    }

    private fURI reference(final String slot, final fURI address) {
        final fURI result = invoke(this, slot, uri(address)).uriValue();
        final Report report = Report.current();
        if (report != Report.NoopReport.INSTANCE)
            report.record(STRUCTURE, slot, uri(address), uri(result), rec(SOURCE, auto_from_(address).tryToInst(),
                                                                           LOCATION, auto_from_(result).tryToInst()));
        return result;
    }

    private static fURI ownerRead(final fURI address) {
        final fURI local = address.hasHost() ? address.localize() : address;
        return null != address.q(HOP) || Assigner.Helper.routedParts(local, Space.Helper.placement(local)).isEmpty()
                ? local : local.q(HOP, 0);
    }

    private static fURI ownerWrite(final fURI address) {
        return address.q(HOP, 0);
    }
}
