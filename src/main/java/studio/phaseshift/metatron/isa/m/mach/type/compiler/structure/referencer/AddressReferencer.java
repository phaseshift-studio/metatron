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
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Referencer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.ArrayList;
import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ADDRESS_REFERENCER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.invoke;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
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

    private static final ScopedValue<Referencer> RECEIVER = ScopedValue.newInstance();

    public AddressReferencer(final fURI vid) {
        this(rec(), vid);
    }

    public AddressReferencer(final Rec overrides, final fURI vid) {
        super(configured(mutableMap(
                      uri(APPLY), instLambda(lst(T(REC_TID)), (_, inst) -> arrange(inst.arg(0).asRec())),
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
        return ScopedValue.where(RECEIVER, this).call(() -> invoke(this, APPLY, source).asRec());
    }

    /** Keep a named projection together for evaluation. Describe its literal arms without reading their values. */
    private static Rec arrange(final Rec placement) {
        final Obj parts = placement.atDirect(PARTS);
        if (!Assigner.Helper.isPlacement(parts)) return placement;
        final Referencer referencer = RECEIVER.isBound() ? RECEIVER.get() : Compiler.current().structure().referencer();
        final List<Obj> references = new ArrayList<>();
        final Obj sources = placement.atDirect(SOURCE);
        final List<Obj> placed = parts.lstValue();
        for (int i = 0; i < placed.size(); i++) {
            final Obj part = placed.get(i);
            final fURI owner = part.asRel().firstDirect().uriValue();
            final fURI address = part.asRel().secondDirect().uriValue();
            final Obj term = sources.isRec() ? sources.asRec().jvm().get(jnt(i)) : null;
            final fURI logical = term == null ? address : term.uriValue();
            if (!logical.hasBranches() && logical.firstTag() == null) continue;
            for (final fURI arm : address.branches().toList()) {
                if (arm.hasPattern() || arm.hasTemplates()) continue;
                final fURI source = logicalArm(logical, address, arm);
                if (source == null || source.firstTag() == null || source.hasPattern() || source.hasTemplates()) continue;
                final fURI path = Space.Helper.readArmPath(arm);
                // only a route a planner may run places the arm here (Assigner.Helper.pure): any other is run by the read
                final List<fURI> targets = owner.hasHost() || path.hasHost() || !Assigner.Helper.pure(Space.Helper.placement(path))
                        ? List.of() : Space.Helper.places(path);
                for (final fURI target : targets.isEmpty() ? List.of(path) : targets) {
                    final fURI at = Machine.Helper.align(Machine.current(), target);
                    references.add(rec(SOURCE, uri(source), PLACE, uri(at.hasHost() ? at.origin() : owner),
                                       FROM, auto_from_(referencer.read(at)).tryToInst()));
                }
            }
        }
        if (references.isEmpty()) return placement;
        final Rec arrangement = placement.clone().asRec();
        arrangement.jvm().put(uri(REFERENCES), lst(references));
        return arrangement;
    }

    private static fURI logicalArm(final fURI logical, final fURI placed, final fURI arm) {
        if (logical.equals(placed)) return arm;
        if (!logical.hasBranches()) return logical;
        // A grouped projection can move as a whole. Recover its arm by path, never by branch order.
        final List<fURI> matches = logical.branches().filter(candidate ->
                Space.Helper.readArmPath(candidate).localize().equals(Space.Helper.readArmPath(arm).localize())).limit(2).toList();
        return matches.size() == 1 ? matches.getFirst() : null;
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
