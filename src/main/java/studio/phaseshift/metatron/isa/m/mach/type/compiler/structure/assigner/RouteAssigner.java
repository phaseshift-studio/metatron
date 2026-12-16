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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ROUTE_ASSIGNER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCT_PLACEMENT_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler.Helper.invoke;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * Place the terms of a read using the routes of the spaces that serve them.
 */
public final class RouteAssigner extends Component.Base implements Assigner {

    private static final ScopedValue<Assigner> RECEIVER = ScopedValue.newInstance();

    public RouteAssigner(final fURI vid) {
        this(rec(), vid);
    }

    public RouteAssigner(final Rec overrides, final fURI vid) {
        super(configured(mutableMap(
                      uri(APPLY), instLambda(lst(T(REC_TID)), (_, inst) -> assign(inst.arg(0))),
                      uri(ROUTER), instLambda((lhs, inst) -> {
                          if (!lhs.isUri() || !lhs.hasVID())
                              throw MTronException.of("router requires a key anchored at its logical write address");
                          return uri(writeTarget(lhs.vid()));
                      }),
                      uri(PLACER), instLambda(lst(T(URI_TID)), (_, inst) ->
                              lst(placed(Machine.current(), inst.arg(0).uriValue()).toList(), MACH_STRUCT_PLACEMENT_TID, null)),
                      uri(PLACEMENT), instLambda(lst(T(URI_TID)), (_, inst) -> describe(inst.arg(0).uriValue())),
                      uri(SAME_PLACEMENT), instLambda(lst(T(URI_TID), T(URI_TID)), (_, inst) ->
                              bool(Assigner.Helper.samePlacement(describe(inst.arg(0).uriValue()), describe(inst.arg(1).uriValue()))))), overrides),
              MACH_ROUTE_ASSIGNER_TID, vid);
    }

    @Override
    public Rec apply(final Obj source) {
        return ScopedValue.where(RECEIVER, this).call(() -> invoke(this, APPLY, source).asRec());
    }

    @Override
    public Obj route(final fURI address) {
        final Obj result = Space.Helper.placement(address);
        final Report report = Report.current();
        if (report != Report.NoopReport.INSTANCE)
            report.record(STRUCTURE, ROUTE, uri(address), result, rec(LOCATION, auto_from_(address).tryToInst()));
        return result;
    }

    @Override
    public Rec placement(final fURI address) {
        final Rec result = invoke(this, PLACEMENT, uri(address)).asRec();
        final Report report = Report.current();
        if (report != Report.NoopReport.INSTANCE) {
            final PartitionReport partition = new PartitionReport(address).category(PLACEMENT);
            final Obj parts = result.atDirect(PARTS);
            if (parts.isLst()) {
                partition.size(rec("part_count", jnt(parts.lstValue().size())));
                for (final Obj part : parts.lstValue()) {
                    if (part.isUri()) partition.add(part, new PartitionReport(part.uriValue()));
                }
            }
            report.record(STRUCTURE, PLACEMENT, uri(address), result, rec(LOCATION, partition.ref(), "partition", partition));
        }
        return result;
    }

    private static Rec describe(final fURI address) {
        final Obj route = Space.Helper.placement(address);
        final List<fURI> parts = address.hasHost() || address.hasTemplates()
                ? List.of() : Assigner.Helper.routedParts(address, route);
        return rec(ROUTE, route, PARTS, lst(parts.stream().map(part -> (Obj) uri(part)).toList()),
                   WEIGHTS, weights(route));
    }

    private static Rec weights(final Obj route) {
        final Obj places = Assigner.Helper.hashPlaces(route);
        if (places.isNoObj())
            return rec();
        final Map<Obj, Obj> weights = new LinkedHashMap<>();
        for (final Map.Entry<fURI, Long> place : Space.Helper.weighted(places)) {
            final fURI target = place.getKey();
            final Long weight = place.getValue();
            // Distinct targets at one owner can map to different paths and need a finer comparison.
            if (weight < 1L || weights.putIfAbsent(uri(target.hasHost() ? target.origin() : target), jnt(weight)) != null)
                return rec();
        }
        return rec(weights);
    }

    private static fURI writeTarget(final fURI logical) {
        final Obj route = Space.Helper.placement(logical);
        // A known hash yields its placed target. An opaque route is evaluated by the write.
        if (!route.isUri() && Assigner.Helper.hashPlaces(route).isNoObj())
            return logical;
        final List<fURI> targets = Space.Helper.places(logical, true);
        return targets.isEmpty() ? logical : fURI.Helper.sum(targets.stream());
    }

    private static Rec assign(final Obj source) {
        final Assigner assigner = RECEIVER.isBound() ? RECEIVER.get() : Compiler.current().structure().assigner();
        final Report report = Report.current();
        final boolean recording = report != Report.NoopReport.INSTANCE;
        final Rec byOwner = recording ? rec() : rec0();
        final Map<Obj, PartitionReport> owners = recording ? new LinkedHashMap<>() : Map.of();
        final List<Obj> parts = new ArrayList<>();
        final Rec sources = rec();
        for (final Obj term : source.asRec().atDirect(PARTS).lstValue()) {
            for (final Obj part : invoke(assigner, PLACER, term).lstValue()) {
                // Preserve the logical source of a renamed part, including repeated physical targets.
                if (part.isRel() && !term.equals(part.asRel().secondDirect()))
                    sources.jvm().put(jnt(parts.size()), term);
                parts.add(part);
                if (recording) {
                    final Obj owner = part.asRel().firstDirect();
                    final Obj address = part.asRel().secondDirect();
                    final PartitionReport group = owners.computeIfAbsent(owner, _ -> new PartitionReport(null).category("read_terms"));
                    final PartitionReport child = new PartitionReport(address.uriValue());
                    group.add(term, child);
                    Report.Decomposition.add(byOwner, owner, auto_from_(owner.uriValue()).tryToInst(), term, child.ref());
                }
            }
        }
        final Rec placement = rec(PARTS, lst(parts, MACH_STRUCT_PLACEMENT_TID, null));
        if (!sources.isEmpty()) placement.jvm().put(uri(SOURCE), sources);
        if (recording) {
            final Obj read = StructureCompiler.Helper.logicalRead(source);
            final PartitionReport partition = new PartitionReport(read.isUri() ? read.uriValue() : read.vid()).category("by_owner");
            final Set<Obj> assigned = new HashSet<>();
            final boolean disjoint = owners.values().stream().flatMap(group -> group.parts().jvm().keySet().stream()).allMatch(assigned::add);
            partition.coverage("read_terms", disjoint);
            owners.forEach((owner, group) -> partition.add(owner, group.atOwner(owner)));
            report.record(STRUCTURE, PLACER, source, placement, rec("partition", partition, "decompositions", rec("by_owner", byOwner)));
        }
        return placement;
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
        final Obj route = Space.Helper.placement(term);
        if (route.isUri())
            return Stream.of(term);
        final List<fURI> parts = Assigner.Helper.routedParts(term, route);
        return parts.isEmpty()
                ? Stream.of(term)
                : parts.stream().flatMap(part -> Machine.Helper.align(machine, part).branches());
    }
}
