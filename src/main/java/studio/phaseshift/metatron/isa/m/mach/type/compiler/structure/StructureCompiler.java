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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.function.Supplier;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import studio.phaseshift.metatron.algebra.rewrite.LocationResolver.ResolvedLocation;
import studio.phaseshift.metatron.algebra.rewrite.LocationResolver;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlaceSet;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The compiler's structure axis — a schedule over four atomic, overridable stages, each a machine
 * component ({@code partitioner::T}, {@code assigner::T}, {@code referencer::T},
 * {@code validator::T}):
 * <ul>
 *   <li>{@link #partitioner()} — decomposes the logical read into its parts;</li>
 *   <li>{@link #assigner()} — places those parts on the routes that serve them;</li>
 *   <li>{@link #referencer()} — derives the reference for each placed part, and lowers a value to
 *       write code;</li>
 *   <li>{@link #validator()} — checks the arrangement before anyone reads through it.</li>
 * </ul>
 * {@link #apply} is the default schedule over that vocabulary —
 * {@code partition → assign → refer → validate}.
 * <p>
 * The stages are the rec entries themselves, never Java-side fallbacks: a write under
 * {@code ~::compiler/structure/<stage>} replaces one in place and mtron reads it back.
 */
public interface StructureCompiler extends Compiler.Branch, Compiler.Stage<Rec> {

    // ======================== schedule ========================

    /**
     * Arrange one logical read — {@code partition → assign → refer → validate}. Override to re-order,
     * repeat, or interleave the stages; a compiler is the composition, the stages are the vocabulary.
     */
    @Override
    default Rec apply(final Obj source) {
        final Report report = Report.current();
        return report == Report.NoopReport.INSTANCE ? this.arrange(source, report)
                : ScopedValue.where(Helper.READ, source).call(() -> this.arrange(source, report));
    }

    private Rec arrange(final Obj source, final Report report) {
        final Rec partition = this.partitioner().apply(source, report);
        final Rec placement = this.assigner().apply(partition, report);
        final Rec arrangement = this.referencer().apply(placement, report);
        if (!this.validator().apply(arrangement, report).boolValue())
            throw MTronException.of("invalid read arrangement: %s", arrangement);
        final Analyzer analyzer = this.activeAnalyzer();
        if (null != analyzer) {
            final int parts = partition.atDirect(PARTS).lstValue().size();
            analyzer.incr(Helper.PARTITION_KEYS, parts);
            analyzer.set(Helper.PARTITION_PARTS, arrangement.atDirect(PARTS).lstValue().size());
            final long owners = arrangement.atDirect(PARTS).lstValue().stream()
                    .map(part -> part.asRel().first().uriValue())
                    .map(owner -> BranchInst.home(owner) || Network.Helper.reachesSelf(owner) ? fURI.Singleton.f("~") : owner)
                    .distinct().count();
            analyzer.set(fURI.Singleton.f("structure/placement/owners"), owners);
        }
        return arrangement;
    }

    /** The read's terms and placed parts retain their order, including multiple terms at one owner. */
    static <T extends Obj> T observe(final String stage, final Obj source, final Report report, final Supplier<T> operation) {
        final T result = operation.get();
        final Rec data = rec(IN, source);
        final Obj parts = result.isRec() ? result.asRec().atDirect(PARTS) : noobj();
        if (parts.isLst()) {
            final List<Obj> terms = parts.lstValue();
            data.jvm().put(uri("part_count"), jnt(terms.size()));
            if (PARTITIONER.equals(stage) && terms.stream().allMatch(Obj::isUri)) {
                final PartitionReport partition = new PartitionReport(source.isUri() ? source.uriValue() : source.vid())
                        .category("read_terms").size(rec("part_count", jnt(terms.size())));
                final List<Obj> references = new ArrayList<>(terms.size());
                for (final Obj term : terms) {
                    final PartitionReport child = new PartitionReport(term.uriValue());
                    partition.add(term, child);
                    references.add(child.ref());
                }
                data.jvm().put(uri("partition"), partition);
                data.jvm().put(uri(REFERENCES), lst(references));
            } else if (terms.stream().allMatch(term -> term.isRel() && term.asRel().firstDirect().isUri()
                    && term.asRel().secondDirect().isUri())) {
                final Set<Obj> owners = new LinkedHashSet<>();
                final List<Obj> references = new ArrayList<>(terms.size());
                for (final Obj term : terms) {
                    final Rel placed = term.asRel();
                    final Obj owner = placed.firstDirect();
                    owners.add(owner);
                    references.add(rec(OWNER, auto_from_(owner.uriValue()).tryToInst(),
                                       LOCATION, auto_from_(placed.secondDirect().uriValue()).tryToInst()));
                }
                data.jvm().put(uri(REFERENCES), lst(references));
                data.jvm().put(uri("owner_count"), jnt(owners.size()));
            }
        }
        report.record(STRUCTURE, stage, Helper.logicalRead(source), result, data);
        return result;
    }

    // ======================== stage components ========================

    /**
     * @return the partition stage component ({@code partitioner::T}) — address_partitioner::T by default
     */
    default Partitioner partitioner() {
        return this.atDirect(PARTITIONER).as();
    }

    /**
     * @return the assign stage component ({@code assigner::T}) — route_assigner::T by default
     */
    default Assigner assigner() {
        return this.atDirect(ASSIGNER).as();
    }

    /**
     * @return the reference stage component ({@code referencer::T}) — address_referencer::T by default
     */
    default Referencer referencer() {
        return this.atDirect(REFERENCER).as();
    }

    /**
     * @return the validate stage component ({@code validator::T}) — address_validator::T by default
     */
    default Validator validator() {
        return this.atDirect(VALIDATOR).as();
    }

    // ======================== structure operations ========================

    /**
     * Lower one value to write code. An optional destination supplies the root to which its key is
     * appended.
     */
    Code lower(Obj value, Obj destination);

    /**
     * Compare supplied layouts for one full scan. A layout maps each logical key to its stored subtree
     * address.
     */
    Rec decide(Rec reference, Lst reads, Rec layouts);

    /**
     * Group the owner-local read URIs by their place, including home and unconnected owners.
     */
    Rec owners(Obj address);

    /**
     * THE SHARED ALGORITHM behind the structure axis: the reads a stage hands on, and the placement
     * questions asked about them. A user declares stages; these are questions ABOUT the compiler, so
     * they live beside the contract rather than on each implementation.
     */
    final class Helper {

        private static final ScopedValue<Obj> READ = ScopedValue.newInstance();

        /** The outer read being arranged, or the direct stage input. */
        public static Obj logicalRead(final Obj source) {
            return READ.orElse(source);
        }

        static final fURI PARTITION_KEYS = fURI.Singleton.f("structure/partition/keys");
        static final fURI PARTITION_PARTS = fURI.Singleton.f("structure/partition/parts");
        static final fURI PAYLOAD_BYTES = fURI.Singleton.f("structure/lower/payload_bytes");
        static final fURI LOWER_KEYS = fURI.Singleton.f("structure/lower/keys");

        private Helper() {
            // static only
        }

        /**
         * Invoke the instruction the component exposes at this slot, with the same explicit argument as mtron.
         */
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

        /**
         * Resolve every owner against the execution snapshot before making lanes.
         */
        public static Lst executableOwners(final StructureCompiler structure, final Obj address,
                                           final Env env, final Set<fURI> required) {
            final Lst owners = ownerParts(structure, address, executableOwner(env, required), MACH_STRUCT_OWNER_TID);
            return owners.lstValue().stream().allMatch(part -> BranchInst.home(part.asRel().first().uriValue()))
                    ? lst(List.of(), MACH_STRUCT_OWNER_TID, null) : owners;
        }

        /** Resolve a placed term to home or to a reachable authority serving the lane's instructions. */
        public static UnaryOperator<fURI> executableOwner(final Env env, final Set<fURI> required) {
            final List<fURI> connected = LocationResolver.resolve(PlaceSet.peer(), env, required).stream()
                    .map(ResolvedLocation::authority).toList();
            return owner -> BranchInst.home(owner) || Network.Helper.reachesSelf(owner, env.authorities())
                    ? fURI.Singleton.f("~")
                    : connected.stream().filter(origin -> Network.Helper.sameService(origin, owner)).findFirst().orElse(null);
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
