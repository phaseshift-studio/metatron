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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner.AddressPartitioner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.validator.AddressValidator;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCTURE_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The default structure compiler and its stage entries. */
public class BasicStructureCompiler extends Compiler.Branch.Base implements StructureCompiler {

    public BasicStructureCompiler() {
        this(mutableMap(), null);
    }

    public BasicStructureCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(configured(defaultStages(), overrides), MACH_STRUCTURE_TID, vid);
    }

    private static Map<Obj, Obj> defaultStages() {
        return mutableMap(
                uri(PARTITIONER), new AddressPartitioner(null),
                uri(ASSIGNER), new RouteAssigner(null),
                uri(REFERENCER), new AddressReferencer(null),
                uri(VALIDATOR), new AddressValidator(null));
    }

    @Override
    public Code lower(final Obj value, final Obj destination) {
        final Rec partitioner = this.atDirect(PARTITIONER).asRec();
        final Obj projected = partitioner.atDirect(PROJECTION).asInst().apply(value);
        final fURI key = projected.isInt() ? fURI.Singleton.f(Long.toString(projected.intValue()))
                : projected.isUri() ? projected.uriValue() : fURI.Singleton.empty();
        if (!key.isRelative() || key.hasScheme() || key.hasMachine() || key.hasBranches() || key.hasPattern()
                || key.hasTemplates() || !key.qMap().isEmpty() || key.segmentLength() != 1 || ".".equals(key.name()) || "..".equals(key.name()))
            throw MTronException.of("projection must yield a single key: %s", projected);
        if (destination.isNoObj() && !value.hasVID())
            throw MTronException.of("lower requires a destination root for a value without a vid");
        final fURI logical = destination.isNoObj()
                ? value.vid().retract(1).extend(key)
                : destination.uriValue().extend(key);
        final Obj logicalKey = uri(key).selfVID(logical);
        final Obj routed = this.assigner().atDirect(ROUTER).asInst().apply(logicalKey);
        if (!routed.isUri() || routed.isNoObj())
            throw MTronException.of("router must yield a target uri: %s", routed);
        final fURI target = routed.uriValue();
        final fURI address = target.segmentLength() == 0 && (target.hasHost() || target.hasMachine())
                ? Space.Helper.atPlace(target, logical) : target;
        final Obj payload = value.vid(null);
        final Rec part = rec(KEY, uri(key), SOURCE, value.hasVID() ? uri(value.vid()) : noobj(),
                             TARGET, uri(address), OBJ, payload);
        final Obj rewritten = this.referencer().atDirect(REWRITE).asInst().apply(part);
        if (!rewritten.isObjCall())
            throw MTronException.of("rewrite must yield write code: %s", rewritten);
        final Code write = code(rewritten.asCall());
        final Analyzer analyzer = this.activeAnalyzer();
        final Report report = Report.current();
        final boolean recording = report != Report.NoopReport.INSTANCE;
        if (null != analyzer || recording) {
            if (null != analyzer) analyzer.incr(StructureCompiler.Helper.LOWER_KEYS, 1);
            final PartitionReport input = recording ? new PartitionReport(value.vid()).observed(value).category("writes") : null;
            final List<Obj> writes = recording ? new ArrayList<>() : List.of();
            final List<Inst> steps = write.insts();
            for (int i = 1; i < steps.size(); i++) {
                final Inst start = steps.get(i - 1);
                final Inst to = steps.get(i);
                if (START_INST_TID.equals(start.tid().basePath()) && TO_INST_TID.equals(to.tid().basePath())
                        && start.args().count() == 1 && !start.arg(0).isObjCall()) {
                    final int bytes = ObjmtronSerializer.single().outputBytes(start.arg(0)).remaining();
                    if (null != analyzer) analyzer.incr(StructureCompiler.Helper.PAYLOAD_BYTES, bytes);
                    if (recording) {
                        final Rec measurement = rec("inst_index", jnt(i), "payload_bytes", jnt(bytes));
                        if (to.args().isLst() && to.args().count() == 1 && to.arg(0).isUri()) {
                            final PartitionReport targetReport = new PartitionReport(to.arg(0).uriValue()).observed(start.arg(0));
                            final Rec size = targetReport.size().clone().asRec();
                            size.jvm().put(uri("payload_bytes"), jnt(bytes));
                            targetReport.size(size);
                            targetReport.jvm().put(uri(STAGE), uri(LOWER));
                            input.add(to.arg(0), targetReport);
                            measurement.jvm().put(uri(TARGET), targetReport.ref());
                            measurement.jvm().put(uri("partition"), targetReport);
                        }
                        writes.add(measurement);
                    }
                }
            }
            if (recording) {
                final Rec references = rec(TARGET, auto_from_(address).tryToInst(), LOCATION, auto_from_(logical).tryToInst());
                if (value.hasVID()) references.jvm().put(uri(SOURCE), input.ref());
                report.record(STRUCTURE, LOWER, uri(logical), write,
                              rec("key_count", jnt(1), "part", part, "partition", input, REFERENCES, references, "writes", lst(writes)));
            }
        }
        return write;
    }

    @Override
    public Rec decide(final Rec reference, final Lst reads, final Rec layouts) {
        final Report report = Report.current();
        if (report == Report.NoopReport.INSTANCE)
            return new Report().within(() -> this.decide(reference, reads, layouts));
        if (reads.lstValue().isEmpty() || !reads.lstValue().stream().allMatch(read ->
                                                                                      read.isUri() && read.uriValue().isRelative() && !read.uriValue().hasScheme() && !read.uriValue().hasMachine()))
            throw MTronException.of("expected relative logical reads: %s", reads);
        report.reads(reads).workload(rec("scan", jnt(1))).objective(rec(MIN, uri(REQUESTS)));
        final Validator validator = this.validator();
        final Map<Obj, Obj> candidates = new LinkedHashMap<>();
        final Analyzer analyzer = this.activeAnalyzer();
        for (final var layout : layouts.recValue().entrySet()) {
            if (!layout.getKey().isUri() || !layout.getValue().isRec())
                throw MTronException.of("expected a named layout: %s", layout);
            final Report scanReport = new Report(report.jvm(), null).observations(lst());
            final Rec candidate = scanReport.within(() -> scan(validator, reference, reads, layout.getValue().asRec()));
            if (!scanReport.observations().jvm().isEmpty())
                candidate.jvm().put(uri("observations"), scanReport.observations());
            candidates.put(layout.getKey(), candidate);
            if (null != analyzer) {
                final long fetched = candidate.at("analysis/requests").intValue();
                analyzer.incr(fURI.Singleton.f("structure/decide/candidates"), 1);
                analyzer.incr(fURI.Singleton.f("structure/decide/requests"), fetched);
                analyzer.incr(fURI.Singleton.f("structure/validation/mismatches"), candidate.at("validation/mismatches").recValue().size());
            }
        }
        report.candidates(rec(candidates));
        return this.compiler().decider().apply(report);
    }

    @Override
    public Rec owners(final Obj address) {
        return StructureCompiler.Helper.owners(this, address, owner -> Network.Helper.reachesSelf(owner)
                ? fURI.Singleton.f("~") : owner);
    }

    private static final fURI REQUESTS = fURI.Singleton.f("requests");

    private static Rec scan(final Validator validator, final Rec reference, final Lst reads, final Rec layout) {
        final BasicAnalyzer analyzer = new BasicAnalyzer();
        analyzer.incr(REQUESTS, 0);
        final Map<Obj, Obj> slotByAddress = new LinkedHashMap<>();
        final PartitionReport root = new PartitionReport(reference.vid()).observed(reference).category("decomposition");
        final PartitionReport keys = root.view("by_key");
        final PartitionReport locations = root.view("by_location");
        final Map<Obj, PartitionReport> subtrees = new LinkedHashMap<>();
        final Rec byKey = rec();
        final Rec byLocation = rec();
        final Map<Obj, Obj> references = new LinkedHashMap<>();
        final Map<Obj, Obj> fetch = new LinkedHashMap<>();
        final Map<Obj, Obj> parts = new LinkedHashMap<>();
        final Map<Obj, Obj> errors = new LinkedHashMap<>();
        final Map<Obj, Obj> projection = new LinkedHashMap<>();
        layout.recValue().forEach((key, address) -> {
            if (!key.isUri() || key.uriValue().segmentLength() != 1 || !address.isUri())
                throw MTronException.of("expected a logical key and subtree address: %s => %s", key, address);
            final Obj slot = slotByAddress.computeIfAbsent(address, _ -> {
                final Code read = from_(address);
                fetch.put(key, read.tryToInst());
                analyzer.incr(REQUESTS, 1);
                final Obj value = Machine.evaluate(read);
                final PartitionReport subtree = new PartitionReport(address.uriValue());
                if (!value.isUncaughtFail()) subtree.observed(value);
                subtrees.put(address, subtree);
                locations.add(address, subtree.view("by_key").coverage("logical_keys", true));
                if (value.isUncaughtFail())
                    errors.put(address, str(value.asFail().message()));
                else
                    parts.put(key, value);
                return key;
            });
            final PartitionReport subtree = subtrees.get(address);
            final PartitionReport group = locations.parts(address).jvm().getFirst().as();
            final PartitionReport member = new PartitionReport(subtree.jvm(), null);
            member.jvm().put(uri(KEY), key);
            group.add(key, member);
            keys.add(key, member);
            final Obj pointer = subtree.ref();
            references.put(key, pointer);
            Report.Decomposition.add(byKey, key, noobj(), key, pointer);
            Report.Decomposition.add(byLocation, address, pointer, key, pointer);
            projection.put(key, rshift_(slot).tryToInst());
        });
        final boolean complete = reference.jvm().keySet().equals(layout.jvm().keySet());
        if (complete) {
            keys.coverage("logical_keys", true);
            locations.coverage("logical_keys", true);
        }
        root.add(uri("by_location"), locations).add(uri("by_key"), keys);
        if (!subtrees.isEmpty() && subtrees.keySet().stream().map(Obj::uriValue).allMatch(address ->
                address.hasHost() && !address.hasScheme() && !address.hasBranches() && !address.hasTemplates() && !address.hasPattern())) {
            final PartitionReport owners = root.view("by_owner");
            final Map<Obj, PartitionReport> groups = new LinkedHashMap<>();
            subtrees.keySet().forEach(address -> {
                final Obj owner = uri(address.uriValue().origin());
                final PartitionReport group = groups.computeIfAbsent(owner, _ ->
                        new PartitionReport(null).category("by_location").coverage("logical_keys", true));
                group.add(address, locations.parts(address).jvm().getFirst().as());
            });
            groups.forEach((owner, group) -> owners.add(owner, group.atOwner(owner)));
            if (complete) owners.coverage("logical_keys", true);
            root.add(uri("by_owner"), owners);
        }
        final Rec project = rec(projection);
        final Code plan = start_(rec()).split_(rec(fetch)).split_(project);
        final Rec validation = errors.isEmpty()
                ? validator.sample(reads, reference, Machine.evaluate(rec(parts), split_(project)).asRec())
                : rec("walks", lst(), "mismatches", rec(), "errors", rec(errors));
        analyzer.incr(fURI.Singleton.f("key_count"), layout.jvm().size());
        final Analysis analysis = analyzer.analysis();
        final Rec perOperation = errors.isEmpty() && validation.atDirect("mismatches").recValue().isEmpty()
                ? rec("scan", rec("requests", jnt(analysis.at(REQUESTS).intValue()))) : rec();
        return rec(STRUCTURE, layout, "partition", root, REFERENCES, rec(references), "decompositions", rec("by_key", byKey, "by_location", byLocation),
                   CODE, plan, ANALYSIS, analysis, "validation", validation,
                   COST, rec("setup", rec(), "per_operation", perOperation));
    }
}
