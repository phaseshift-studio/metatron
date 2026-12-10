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
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCT_OWNER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCTURE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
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
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner.AddressPartitioner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.validator.AddressValidator;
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

    /** Group the owner-local read URIs by their place, including home and undialed owners. */
    public Rec owners(final Obj address) {
        return Helper.owners(this, address, owner -> Network.Helper.reachesSelf(owner)
                ? fURI.Singleton.f("~") : owner);
    }

    public static final class Helper {

        private Helper() {}

        private static Map<Obj, Obj> defaultStages() {
            return mutableMap(
                    uri(PARTITIONER), new AddressPartitioner(null),
                    uri(ASSIGNER), new RouteAssigner(null),
                    uri(REFERENCER), new AddressReferencer(null),
                    uri(VALIDATOR), new AddressValidator(null));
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
