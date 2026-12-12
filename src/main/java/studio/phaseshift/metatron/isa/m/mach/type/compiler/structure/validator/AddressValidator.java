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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.validator;

import static studio.phaseshift.metatron.Tokens.APPLY;
import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.Tokens.PARTS;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ADDRESS_VALIDATOR_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.configured;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.invoke;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.LinkedHashMap;
import java.util.Map;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Validator;
import studio.phaseshift.metatron.isa.m.type.Bool;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** Validate placed read addresses and compare the logical walks through two views. */
public final class AddressValidator extends Component.Base implements Validator {

    public AddressValidator(final fURI vid) {
        this(rec(), vid);
    }

    public AddressValidator(final Rec overrides, final fURI vid) {
        super(configured(mutableMap(
                uri(APPLY), instLambda(lst(T(REC_TID)), (_, inst) -> validate(inst.arg(0))),
                uri("sample"), instLambda(lst(T(LST_TID), T(REC_TID), T(REC_TID)),
                        (_, inst) -> compare(inst.arg(0).asLst(), inst.arg(1).asRec(), inst.arg(2).asRec()))), overrides),
                MACH_ADDRESS_VALIDATOR_TID, vid);
    }

    @Override
    public Bool apply(final Obj source) {
        return invoke(this, APPLY, source).asBool();
    }

    @Override
    public Rec sample(final Lst walks, final Rec reference, final Rec view) {
        return this.atDirect("sample").asInst().args(lst(walks, reference, view)).apply(noobj()).asRec();
    }

    private static Rec compare(final Lst walks, final Rec reference, final Rec view) {
        final Map<Obj, Obj> mismatches = new LinkedHashMap<>();
        for (final Obj walk : walks.lstValue()) {
            final Obj expected = answer(reference, walk);
            final Obj actual = answer(view, walk);
            if (!expected.equals(actual))
                mismatches.put(walk, rec("expected", expected, "actual", actual));
        }
        return rec("walks", walks, "mismatches", rec(mismatches));
    }

    private static Obj answer(final Rec view, final Obj walk) {
        final fURI path = walk.uriValue();
        final Obj answer = path.hasBranches() || path.firstTag() != null
                ? Space.Helper.readPaths(path, term -> view.at(uri(term))) : view.at(walk);
        return Space.Helper.strip(answer);
    }

    private static Bool validate(final Obj source) {
        return bool(Assigner.Helper.isPlacement(source.asRec().atDirect(PARTS)));
    }
}
