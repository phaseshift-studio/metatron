/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.algebra.rewrite.plan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.ReplicaHistory;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/** Execution alternatives for a literal addressed read followed by sum(). */
public final class SumExecution {
    private SumExecution() {
    }

    public static boolean matches(final Code program) {
        if (program.insts().size() != 2) return false;
        final Inst from = program.insts().getFirst();
        final Inst sum = program.insts().getLast();
        return FROM_INST_TID.equals(from.tid().basePath()) && SUM_INST_TID.equals(sum.tid().basePath())
                && sum.args().isEmpty() && from.args().count() == 1 && from.arg(0).isUri()
                && from.arg(0).c().isOne() && !from.arg(0).uriValue().hasTemplates()
                && program.insts().stream().allMatch(i -> i.tid().p().isOne() && i.tid().s().isOne()
                        && !i.tid().hasQ(HOP) && !i.tid().hasQ(Placement.HOP_ALIAS)
                        && !i.tid().hasQ(PLACE) && !i.tid().hasQ(SPLIT));
    }

    public static Code apply(final Code program) {
        final Obj read = program.insts().getFirst().arg(0);
        final Report parent = Report.current();
        final Report request = new Report().reads(lst(List.of(read), MACH_STRUCT_PARTITION_TID, null))
                .workload(rec("sum", jnt(1))).objective(rec(MIN, uri("latency_ns"))).resources(parent.resources());
        final Rec estimates = request.sumEstimates(read);
        final PartitionReport root = new PartitionReport(read.uriValue());
        final Rec home = rec(PLACE, uri("~"), "ref", root.ref(), CODE, program);
        final Rec local = candidate("local", program, lst(home), 0, duration(estimates.atDirect("local"), "read_ns", "sum_ns"));
        local.jvm().put(uri("partition"), root);
        request.candidates().jvm().put(uri("local"), local);
        final Machine machine = Machine.current();
        if (!Shard.lone(machine.network().peers(), program))
            alternatives(machine, request, estimates, root, program);
        if (parent != Report.NoopReport.INSTANCE)
            request.process(parent.process()).structure(parent.structure()).observations(parent.observations());
        final Rec decision = Compiler.current().decider().apply(request);
        final Obj answer = decision.atDirect("selection");
        final Obj choice = answer.isRec() ? answer.asRec().atDirect("choice") : noobj();
        final boolean accepted = request.candidates().jvm().containsKey(choice);
        final Rec chosen = accepted ? request.candidates().jvm().get(choice).asRec() : local;
        if (parent != Report.NoopReport.INSTANCE) {
            // Prices belong to this decision. The executable and references remain the ones we admitted.
            if (decision instanceof Report scored && scored.candidates() != request.candidates()) {
                request.candidates().jvm().forEach((key, candidate) -> {
                    final Obj supplied = scored.candidates().jvm().get(key);
                    if (supplied == null || !supplied.isRec()) return;
                    final Rec quote = supplied.asRec();
                    if (!uri(ReplicaHistory.probe(read, key)).equals(quote.atDirect(ReplicaHistory.PROBE))) return;
                    for (final String field : List.of(COST, "evidence", ReplicaHistory.PROBE))
                        candidate.asRec().jvm().put(uri(field), quote.atDirect(field));
                });
            }
            final Rec selection = rec(new LinkedHashMap<>(chosen.jvm()));
            selection.jvm().put(uri("choice"), accepted ? choice : uri("local"));
            final Obj reason = accepted ? answer.asRec().atDirect(REASON) : noobj();
            selection.jvm().put(uri(REASON), reason.isStr() ? reason : str(accepted
                    ? "selected by the configured decider" : "no admissible choice returned by the decider"));
            parent.reads(request.reads()).workload(request.workload()).objective(request.objective())
                    .candidates(request.candidates()).selection(selection);
            // A visit records its answer. Recording the entire input report here nests the previous visits.
            parent.record(PROCESS, "decision", read, selection);
        }
        return chosen.atDirect(CODE).asCode();
    }

    private static void alternatives(final Machine machine, final Report request, final Rec estimates,
                                     final PartitionReport root, final Code program) {
        final Obj read = program.insts().getFirst().arg(0);
        final StructureCompiler structure = Compiler.current().structure();
        final Rec arrangement = structure.apply(read);
        final fURI address = read.uriValue();
        final List<Obj> placed = arrangement.atDirect(PARTS).lstValue();
        final Obj route = structure.assigner().route(address);
        final Obj stored = Space.Helper.placement(address);
        final boolean replicas = stored.isUri();
        if (replicas || route.isUri()) {
            // Only the storage route can attest that *every* target holds this entire logical read.
            if (address.hasBranches() || !replicas || !stored.equals(route) || placed.size() != 1
                    || !BranchInst.home(placed.getFirst().asRel().firstDirect().uriValue())
                    || !read.equals(placed.getFirst().asRel().secondDirect())) return;
        }
        final List<fURI> addresses = replicas ? Space.Helper.places(address, true).stream()
                .map(target -> Machine.Helper.align(machine, target)).toList()
                : placed.stream().map(part -> part.asRel().secondDirect().uriValue()).toList();
        final UnaryOperator<fURI> resolve = StructureCompiler.Helper.executableOwner(Env.snapshot(), Placement.Structure.TREE.inst());
        final Map<Obj, PartitionReport> owners = new LinkedHashMap<>();
        root.category(replicas ? "replicas" : "by_owner");
        for (int index = 0; index < addresses.size(); index++) {
            final fURI target = addresses.get(index);
            final fURI origin = replicas ? (target.hasHost() ? target.origin() : f("~"))
                    : placed.get(index).asRel().firstDirect().uriValue();
            final fURI place = resolve.apply(origin);
            if (place == null) {
                if (!replicas) return;
                continue;
            }
            final Obj owner = uri(place);
            final PartitionReport part = new PartitionReport(target);
            if (replicas) {
                part.jvm().put(uri(PLACE), owner);
                root.add(owner, part);
                if (!BranchInst.home(place)) offer(request, estimates, program, List.of(part), structure);
            } else owners.computeIfAbsent(owner, _ -> new PartitionReport(null)).add(uri(target), part);
        }
        if (replicas) {
            root.coverage("complete_copies", false);
            return;
        }
        if (owners.isEmpty()) return;
        root.coverage("placed_terms", true);
        owners.forEach((owner, group) -> root.add(owner, group.atOwner(owner)));
        final List<PartitionReport> cut = root.cut(owners.size(), uri("by_owner")).lstValue().stream().map(PartitionReport::from).toList();
        if (cut.stream().anyMatch(group -> !BranchInst.home(group.atDirect(PLACE).uriValue())))
            offer(request, estimates, program, cut, structure);
    }

    private static void offer(final Report request, final Rec estimates, final Code program,
                              final List<PartitionReport> parts, final StructureCompiler structure) {
        final Inst sum = program.insts().getLast();
        final boolean multiple = parts.size() > 1;
        final List<Inst> contracts = Rewriter.Helper.contracts(program);
        if (contracts.size() != 2) return;
        final Inst fold = Shard.stated(sum, contracts.getLast());
        if (multiple) {
            final Inst from = program.insts().getFirst();
            final Type carrier = from.tid().hasRng() && !from.rng().typeId().one().isGeneric()
                    && !from.rng().typeId().basePath().equals(fURI.Singleton.ALL.basePath())
                    ? from.rng() : Rewriter.Helper.carriers(program).getLast();
            final Inst keyed = Law.Helper.keyed(sum, carrier);
            if (keyed == null || Law.Helper.combiner(keyed) != keyed) return;
        }
        final List<Obj> routes = new ArrayList<>();
        final List<Obj> lanes = new ArrayList<>();
        final Obj owners = estimates.atDirect("owners");
        long slowest = 0;
        int remote = 0;
        for (final PartitionReport part : parts) {
            final Obj place = part.atDirect(PLACE);
            final boolean home = BranchInst.home(place.uriValue());
            final fURI target = part.ref().asInst().arg(0).uriValue();
            final List<Inst> body = new ArrayList<>(List.of(instB(program.insts().getFirst().tid().removeQ(ARGS),
                    lst(uri(fURI.Helper.sum(target.branches().map(structure.referencer()::read))))), fold));
            Shard.stampHop(body, home ? jnt(0) : null);
            final Code lane = code(body);
            routes.add(home ? lane : instB(CUT_INST_TID, lst(uri(place.uriValue().q(HOP, 0)), lane)));
            final Rec description = rec(PLACE, place, "ref", part.ref(), CODE, lane);
            lanes.add(description);
            final Obj estimate = owners.isRec() ? owners.asRec().jvm().getOrDefault(place, noobj()) : noobj();
            if (estimate.isRec()) description.jvm().put(uri(COST), estimate);
            final long elapsed = home ? duration(estimate, "read_ns", "sum_ns")
                    : duration(estimate, "dispatch_ns", "read_ns", "sum_ns", "return_ns");
            slowest = slowest < 0 || elapsed < 0 ? -1 : Math.max(slowest, elapsed);
            if (!home) remote++;
        }
        final List<Inst> compiled = new ArrayList<>();
        compiled.add(multiple ? instB(BRANCH_INST_TID.dom(InstSet.A.maybe()), lst(routes)) : routes.getFirst().asInst());
        if (multiple) compiled.add(fold);
        final String mode = multiple ? "multiple_owners" : "single_owner";
        final Rec candidate = candidate(mode, code(compiled), lst(lanes), remote,
                multiple ? add(slowest, duration(estimates, "combine_ns")) : slowest);
        if (multiple) candidate.jvm().put(uri("combiner"), code(List.of(fold)));
        request.candidates().jvm().put(multiple ? uri(mode) : parts.getFirst().atDirect(PLACE), candidate);
    }

    private static Rec candidate(final String mode, final Code code, final Lst lanes, final int remote, final long ns) {
        return rec("mode", uri(mode), CODE, code, "lanes", lanes, "remote_lanes", jnt(remote),
                   COST, ns < 0 ? rec() : rec("latency_ns", jnt(ns)));
    }

    private static long duration(final Obj record, final String... fields) {
        if (!record.isRec()) return -1;
        long total = 0;
        for (final String field : fields) {
            final Obj n = record.asRec().atDirect(field);
            if (!n.isInt()) return -1;
            total = add(total, n.intValue());
        }
        return total;
    }

    private static long add(final long a, final long b) {
        return a < 0 || b < 0 || Long.MAX_VALUE - a < b ? -1 : a + b;
    }
}
