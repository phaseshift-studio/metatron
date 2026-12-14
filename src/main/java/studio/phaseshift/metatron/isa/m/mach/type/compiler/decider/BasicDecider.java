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

import java.util.Map;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_DECIDER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The default decider compares request counts for one full scan. */
public class BasicDecider extends Compiler.Branch.Base implements Decider {

    public BasicDecider() {
        this(mutableMap(), null);
    }

    public BasicDecider(final Map<Obj, Obj> overrides, final fURI vid) {
        super(configured(mutableMap(uri(APPLY), instLambda((lhs, inst) -> select(lhs.asRec()))), overrides), MACH_DECIDER_TID, vid);
    }

    private static Report select(final Rec source) {
        final Report result = new Report(source.jvm(), null);
        result.selection(rec());
        if (!result.objective().equals(rec(MIN, uri("requests"))) || !result.workload().equals(rec("scan", jnt(1))))
            return result;
        Obj choice = noobj();
        Rec winner = rec();
        long minimum = Long.MAX_VALUE;
        for (final var entry : result.candidates().jvm().entrySet()) {
            final Rec candidate = entry.getValue().asRec();
            final Obj requests = candidate.at("cost/per_operation/scan/requests");
            final Obj mismatches = candidate.at("validation/mismatches");
            final Obj errors = candidate.at("validation/errors");
            if (!requests.isInt() || requests.intValue() < 0 || !mismatches.isRec() || !mismatches.asRec().isEmpty()
                    || !errors.isNoObj() && !errors.asRec().isEmpty())
                continue;
            if (choice.isNoObj() || requests.intValue() < minimum) {
                choice = entry.getKey();
                winner = candidate;
                minimum = requests.intValue();
            }
        }
        if (!choice.isNoObj()) {
            final Rec selection = rec("choice", choice, REASON, str("fewest subtree reads per scan among layouts preserving the required walks"));
            final Obj references = winner.atDirect(REFERENCES);
            final Obj partition = winner.atDirect("partition");
            if (!partition.isNoObj()) selection.jvm().put(uri("partition"), partition);
            if (!references.isNoObj()) selection.jvm().put(uri(REFERENCES), references);
            result.selection(selection);
        }
        return result;
    }
}
