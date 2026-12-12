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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_DECISION_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCT_OWNER_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.rshift_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.split_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCTURE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.PlaceResolver;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlaceSet;
import studio.phaseshift.metatron.algebra.rewrite.PlaceResolver.ResolvedPlace;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner.AddressPartitioner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.validator.AddressValidator;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.util.MTronException;

/** The compiler's independently inspectable stages for arranging a read. */
public final class StructureCompiler extends Component.Base {

    public StructureCompiler() {
        this(rec(), null);
    }

    public StructureCompiler(final Rec overrides, final fURI vid) {
        super(Helper.configured(Helper.defaultStages(), overrides), MACH_STRUCTURE_TID, vid);
    }

    public Assigner assigner() {
        return this.atDirect(ASSIGNER).as();
    }

    public Referencer referencer() {
        return this.atDirect(REFERENCER).as();
    }

    @Override
    public Rec apply(final Obj source) {
        final Partitioner partitioner = this.atDirect(PARTITIONER).as();
        final Validator validator = this.atDirect(VALIDATOR).as();
        final Rec arrangement = this.referencer().apply(this.assigner().apply(partitioner.apply(source)));
        if (!validator.apply(arrangement).boolValue())
            throw MTronException.of("invalid read arrangement: %s", arrangement);
        return arrangement;
    }

    /** Lower one value to write code. An optional destination supplies the root to which its key is appended. */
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
        final Rec part = rec(KEY, uri(key), SOURCE, value.hasVID() ? uri(value.vid()) : noobj(),
                TARGET, uri(address), OBJ, value.vid(null));
        final Obj rewritten = this.referencer().atDirect(REWRITE).asInst().apply(part);
        if (!rewritten.isObjCall())
            throw MTronException.of("rewrite must yield write code: %s", rewritten);
        return code(rewritten.asCall());
    }

    /** Group the owner-local read URIs by their place, including home and undialed owners. */
    public Rec owners(final Obj address) {
        return Helper.owners(this, address, owner -> Network.Helper.reachesSelf(owner)
                ? fURI.Singleton.f("~") : owner);
    }

    private static final fURI REQUESTS = fURI.Singleton.f("requests");

    /** Compare supplied layouts for one full scan. A layout maps each logical key to its stored subtree address. */
    public Rec decide(final Rec reference, final Lst reads, final Rec layouts) {
        if (reads.lstValue().isEmpty() || !reads.lstValue().stream().allMatch(read ->
                read.isUri() && read.uriValue().isRelative() && !read.uriValue().hasScheme() && !read.uriValue().hasMachine()))
            throw MTronException.of("expected relative logical reads: %s", reads);
        final Validator validator = this.atDirect(VALIDATOR).as();
        final Map<Obj, Obj> candidates = new LinkedHashMap<>();
        Obj choice = noobj();
        long minimum = Long.MAX_VALUE;
        for (final var layout : layouts.recValue().entrySet()) {
            if (!layout.getKey().isUri() || !layout.getValue().isRec())
                throw MTronException.of("expected a named layout: %s", layout);
            final Rec candidate = scan(validator, reference, reads, layout.getValue().asRec());
            candidates.put(layout.getKey(), candidate);
            final Obj requests = candidate.at("cost/per_operation/scan/requests");
            if (!requests.isNoObj() && requests.intValue() < minimum) {
                choice = layout.getKey();
                minimum = requests.intValue();
            }
        }
        final Rec decision = rec("reads", reads, "workload", rec("scan", jnt(1)), "resources", rec(),
                "objective", rec(MIN, uri(REQUESTS)), "candidates", rec(candidates));
        if (!choice.isNoObj())
            decision.jvm().put(uri("selection"), rec("choice", choice, REASON,
                    str("fewest subtree reads per scan among layouts preserving the required walks")));
        return decision.tid(MACH_DECISION_TID).asRec();
    }

    private static Rec scan(final Validator validator, final Rec reference, final Lst reads, final Rec layout) {
        final BasicAnalyzer analyzer = new BasicAnalyzer();
        analyzer.incr(REQUESTS, 0);
        final Map<Obj, Obj> slotByAddress = new LinkedHashMap<>();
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
                if (value.isUncaughtFail())
                    errors.put(address, str(value.asFail().message()));
                else
                    parts.put(key, value);
                return key;
            });
            projection.put(key, rshift_(slot).tryToInst());
        });
        final Rec project = rec(projection);
        final Code plan = start_(rec()).split_(rec(fetch)).split_(project);
        final Rec validation = errors.isEmpty()
                ? validator.sample(reads, reference, Machine.evaluate(rec(parts), split_(project)).asRec())
                : rec("walks", lst(), "mismatches", rec(), "errors", rec(errors));
        final Analysis analysis = analyzer.analysis();
        final Rec perOperation = errors.isEmpty() && validation.atDirect("mismatches").recValue().isEmpty()
                ? rec("scan", rec("requests", jnt(analysis.at(REQUESTS).intValue()))) : rec();
        return rec(STRUCTURE, layout, CODE, plan, ANALYSIS, analysis, "validation", validation,
                COST, rec("setup", rec(), "per_operation", perOperation));
    }

    public static final class Helper {

        private Helper() {}

        /** Mint independent stage records for one structure compilation. */
        public static StructureCompiler create(final Rec hooks) {
            return new StructureCompiler(rec(
                    PARTITIONER, new AddressPartitioner(hook(hooks, PROJECTION), null),
                    ASSIGNER, new RouteAssigner(hook(hooks, ROUTER), null),
                    REFERENCER, new AddressReferencer(hook(hooks, REWRITE), null)), null);
        }

        private static Rec hook(final Rec hooks, final String name) {
            final Obj value = hooks.atDirect(name);
            if (value.isNoObj())
                return rec();
            if (!value.isObjInst())
                throw MTronException.of("%s must be an instruction: %s", name, value);
            return rec(name, value);
        }

        private static Map<Obj, Obj> defaultStages() {
            return mutableMap(
                    uri(PARTITIONER), new AddressPartitioner(null),
                    uri(ASSIGNER), new RouteAssigner(null),
                    uri(REFERENCER), new AddressReferencer(null),
                    uri(VALIDATOR), new AddressValidator(null),
                    uri("create"), instLambda(lst(T(REC_TID.maybe())), (_, inst) -> create(inst.arg(0).asRec())));
        }

        /** Merge a component's supplied slots over its defaults before the component is installed. */
        public static Map<Obj, Obj> configured(final Map<Obj, Obj> defaults, final Rec overrides) {
            defaults.putAll(overrides.jvm());
            return defaults;
        }

        /** Invoke the instruction the component exposes at this slot, with the same explicit argument as mtron. */
        public static Obj invoke(final Rec stage, final String slot, final Obj arg) {
            return stage.atDirect(slot).asInst().args(lst(arg)).apply(noobj());
        }

        /**
         * Canonicalize each owner before summing its read URIs, preserving encounter order.
         * If the caller cannot resolve a required owner, decline the entire read.
         */
        public static Rec owners(final StructureCompiler structure, final Obj address,
                                 final UnaryOperator<fURI> resolveOwner) {
            return groupOwners(ownerParts(structure, address, resolveOwner, LST_TID));
        }

        /** Resolve every owner against the execution snapshot before making lanes. */
        public static Lst executableOwners(final StructureCompiler structure, final Obj address,
                                           final Env env, final Set<fURI> required) {
            final List<fURI> dialed = PlaceResolver.resolve(PlaceSet.peer(), env, required).stream()
                    .map(ResolvedPlace::authority).toList();
            final Lst owners = ownerParts(structure, address,
                    owner -> BranchInst.home(owner) || Network.Helper.reachesSelf(owner, env.authorities())
                            ? fURI.Singleton.f("~")
                            : dialed.stream().filter(origin -> Network.Helper.sameService(origin, owner)).findFirst().orElse(null),
                    MACH_STRUCT_OWNER_TID);
            return owners.lstValue().stream().allMatch(part -> BranchInst.home(part.asRel().first().uriValue()))
                    ? lst(List.of(), MACH_STRUCT_OWNER_TID, null) : owners;
        }

        private static Lst ownerParts(final StructureCompiler structure, final Obj address,
                                      final UnaryOperator<fURI> resolveOwner, final fURI tid) {
            final List<Obj> reads = new ArrayList<>();
            final Referencer referencer = structure.referencer();
            for (final Obj part : structure.apply(address).atDirect(PARTS).lstValue()) {
                final Rel placed = part.asRel();
                final fURI owner = resolveOwner.apply(placed.first().uriValue());
                if (null == owner)
                    return lst(List.of(), tid, null);
                reads.add(rel(uri(owner), uri(referencer.read(placed.secondDirect().uriValue()))));
            }
            return lst(reads, tid, null);
        }

        static Rec groupOwners(final Lst ownerParts) {
            final Map<fURI, fURI> reads = new LinkedHashMap<>();
            for (final Obj part : ownerParts.lstValue()) {
                final Rel owned = part.asRel();
                reads.merge(owned.first().uriValue(), owned.secondDirect().uriValue(), fURI::plus);
            }
            final Map<Obj, Obj> owners = new LinkedHashMap<>();
            reads.forEach((owner, read) -> owners.put(uri(owner), uri(read)));
            return rec(owners);
        }
    }
}
