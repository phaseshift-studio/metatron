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

import static studio.phaseshift.metatron.Tokens.APPLY;
import static studio.phaseshift.metatron.Tokens.PARTS;
import static studio.phaseshift.metatron.Tokens.PLACER;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ASSIGNER_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.List;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** Place the terms of a read using the routes of the spaces that serve them. */
public final class RouteAssigner extends Component.Base implements Assigner {

    public RouteAssigner(final fURI vid) {
        super(mutableMap(
                uri(APPLY), instLambda(lst(T(REC_TID)), (_, inst) -> assign(inst.arg(0))),
                uri(PLACER), instLambda(lst(T(URI_TID)), (_, inst) ->
                        lst(placed(Machine.current(), inst.arg(0).uriValue()).toList()))), MACH_ASSIGNER_TID, vid);
    }

    @Override
    public Rec apply(final Obj source) {
        return assign(source);
    }

    private static Rec assign(final Obj source) {
        final Machine machine = Machine.current();
        return rec(PARTS, lst(source.asRec().atDirect(PARTS).lstValue().stream()
                .map(Obj::uriValue)
                .flatMap(term -> placed(machine, term))
                .toList()));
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
