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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.HASH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ROUTE_ASSIGNER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCT_PLACEMENT_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** Place the terms of a read using the routes of the spaces that serve them. */
public final class RouteAssigner extends Component.Base implements Assigner {

    public RouteAssigner(final fURI vid) {
        super(mutableMap(
                uri(APPLY), instLambda(lst(T(REC_TID)), (_, inst) -> assign(inst.arg(0))),
                uri(PLACER), instLambda(lst(T(URI_TID)), (_, inst) ->
                        lst(placed(Machine.current(), inst.arg(0).uriValue()).toList(), MACH_STRUCT_PLACEMENT_TID, null)),
                uri(PLACEMENT), instLambda(lst(T(URI_TID)), (_, inst) -> describe(inst.arg(0).uriValue())),
                uri(SAME_PLACEMENT), instLambda(lst(T(URI_TID), T(URI_TID)), (_, inst) ->
                        bool(Assigner.Helper.samePlacement(describe(inst.arg(0).uriValue()), describe(inst.arg(1).uriValue()))))),
                MACH_ROUTE_ASSIGNER_TID, vid);
    }

    @Override
    public Rec apply(final Obj source) {
        return assign(source);
    }

    @Override
    public Obj route(final fURI address) {
        return Space.Helper.placement(address);
    }

    @Override
    public Rec placement(final fURI address) {
        return describe(address);
    }

    private static Rec describe(final fURI address) {
        final Obj route = Space.Helper.placement(address);
        final List<fURI> parts = address.hasHost() || address.hasTemplates()
                ? List.of() : Space.Helper.places(address);
        return rec(ROUTE, route, PARTS, lst(parts.stream().map(part -> (Obj) uri(part)).toList()),
                WEIGHTS, weights(route));
    }

    private static Rec weights(final Obj route) {
        final Inst call = route.isInst() ? route.asInst()
                : route.isCode() && !route.asCode().insts().isEmpty() ? route.asCode().insts().getLast() : null;
        if (null == call || !HASH_INST_TID.equals(call.tid().basePath()))
            return rec();
        final Obj places = call.arg(0);
        if (!places.isUri() && (!places.isLst() || !places.lstValue().stream().allMatch(Obj::isUri)))
            return rec();
        final Map<fURI, Long> weights = new LinkedHashMap<>();
        Space.Helper.weighted(places).forEach(place -> weights.merge(
                place.getKey().hasHost() ? place.getKey().origin() : place.getKey(), place.getValue(), Long::sum));
        final Map<Obj, Obj> record = new LinkedHashMap<>();
        weights.forEach((place, weight) -> record.put(uri(place), jnt(weight)));
        return rec(record);
    }

    private static Rec assign(final Obj source) {
        final Machine machine = Machine.current();
        return rec(PARTS, lst(source.asRec().atDirect(PARTS).lstValue().stream()
                .map(Obj::uriValue)
                .flatMap(term -> placed(machine, term))
                .toList(), MACH_STRUCT_PLACEMENT_TID, null));
    }

    private static Stream<Obj> placed(final Machine machine, final fURI term) {
        return place(machine, term)
                .map(address -> rel(uri(address.hasHost() ? address.origin() : fURI.Singleton.f("~")), uri(address)));
    }

    private static Stream<fURI> place(final Machine machine, final fURI term) {
        // Keep an explicitly placed read or a template as written. A tagged union stays one read.
        if (term.hasHost() || term.hasTemplates()
                || term.hasBranches() && term.branches().anyMatch(branch -> null != branch.firstTag()))
            return Stream.of(term);
        // Every lane may read its own copy of a replicated value through the logical name.
        if (Space.Helper.placement(term).isUri())
            return Stream.of(term);
        final List<fURI> parts = Space.Helper.places(term);
        return parts.isEmpty()
                ? Stream.of(term)
                : parts.stream().flatMap(part -> Machine.Helper.align(machine, part).branches());
    }
}
