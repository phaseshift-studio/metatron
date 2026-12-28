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

import java.util.LinkedHashMap;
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

/** Selects a scan layout or an executable sum or dot plan according to the configured policy. */
public class BasicDecider extends Compiler.Branch.Base implements Decider {

    private static final ScopedValue<Decider> RECEIVER = ScopedValue.newInstance();

    public BasicDecider() {
        this(mutableMap(), null);
    }

    public BasicDecider(final Map<Obj, Obj> overrides, final fURI vid) {
        super(configured(mutableMap(uri(APPLY), instLambda((lhs, inst) -> select(lhs.asRec()))), overrides), MACH_DECIDER_TID, vid);
    }

    @Override
    public Rec apply(final Obj source) {
        return ScopedValue.where(Compiler.ACTIVE, this.compiler()).where(RECEIVER, this)
                .call(() -> Decider.super.apply(source));
    }

    private static Report select(final Rec source) {
        final Report result = new Report(source.jvm(), null);
        result.selection(rec());
        final boolean sum = result.objective().equals(rec(MIN, uri("latency_ns"))) && result.workload().equals(rec("sum", jnt(1)));
        final boolean dot = result.workload().equals(rec("dot", jnt(1))) && result.objective().equals(rec(MIN, uri("transferred_items")));
        if (sum || dot) {
            // Invoking a decider value directly uses its policy, even when it is not installed on the machine.
            final Decider decider = RECEIVER.isBound() ? RECEIVER.get() : Compiler.current().decider();
            final Obj policy = decider.policy();
            if (sum && uri("complete_copies").equals(result.candidates().atDirect("local/partition/coverage/basis")))
                ReplicaHistory.score(result, policy);
            if (DISTRIBUTED.equals(policy)) return selectDistributed(result);
            return sum ? selectSum(result) : selectDot(result);
        }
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
            final Rec selection = rec("choice", choice, REASON, str("fewest subtree reads per scan among layouts preserving the required traversals"));
            final Obj references = winner.atDirect(REFERENCES);
            final Obj partition = winner.atDirect("partition");
            if (!partition.isNoObj()) selection.jvm().put(uri("partition"), partition);
            if (!references.isNoObj()) selection.jvm().put(uri(REFERENCES), references);
            result.selection(selection);
        }
        return result;
    }

    private static Report selectDistributed(final Report report) {
        Obj choice = uri("local");
        String reason = "no admissible owner plan";
        for (final var entry : report.candidates().jvm().entrySet()) {
            final Obj mode = entry.getValue().asRec().atDirect("mode");
            if (uri("single_owner").equals(mode) || uri("multiple_owners").equals(mode)) {
                choice = entry.getKey();
                reason = "distributed policy selected an admissible owner plan";
                break;
            }
        }
        final Obj candidate = report.candidates().jvm().get(choice);
        if (candidate == null) return report;
        final Rec selected = rec(new LinkedHashMap<>(candidate.asRec().jvm()));
        selected.jvm().put(uri("choice"), choice);
        selected.jvm().put(uri(REASON), str(reason));
        return report.selection(selected);
    }

    private static Report selectDot(final Report report) {
        long least = Long.MAX_VALUE;
        for (final var entry : report.candidates().jvm().entrySet()) {
            final Rec candidate = entry.getValue().asRec();
            final Obj cost = candidate.atDirect("cost/transferred_items");
            if (!cost.isInt() || cost.intValue() < 0 || cost.intValue() >= least) continue;
            least = cost.intValue();
            final Rec selected = rec(new LinkedHashMap<>(candidate.jvm()));
            selected.jvm().put(uri("choice"), entry.getKey());
            selected.jvm().put(uri(REASON), str("fewest transferred items for the packed row and column"));
            report.selection(selected);
        }
        return report;
    }

    private static Report selectSum(final Report result) {
        final Obj local = result.candidates().atDirect("local");
        if (!local.isRec()) return result;
        final Rec candidates = result.candidates();
        Obj choice = uri("local");
        Rec winner = candidates.atDirect("local");
        final Obj baseline = winner.at("cost/latency_ns");
        final boolean measured = baseline.isInt() && baseline.intValue() >= 0;
        long best = measured ? baseline.intValue() : 0;
        long remote = 0;
        if (measured) {
            for (final var entry : candidates.jvm().entrySet()) {
                final Rec candidate = entry.getValue().asRec();
                final Obj time = candidate.at("cost/latency_ns");
                final Obj lanes = candidate.atDirect("remote_lanes");
                if (!time.isInt() || time.intValue() < 0 || !lanes.isInt() || lanes.intValue() < 0) continue;
                if (time.intValue() < best || time.intValue() == best && lanes.intValue() < remote) {
                    choice = entry.getKey();
                    winner = candidate;
                    best = time.intValue();
                    remote = lanes.intValue();
                }
            }
        }
        final Rec selection = rec(new LinkedHashMap<>(winner.jvm()));
        selection.jvm().put(uri("choice"), choice);
        selection.jvm().put(uri(REASON), str(measured ? "lowest estimated latency, then fewest remote lanes" : "local read has no latency estimate"));
        return result.selection(selection);
    }
}
