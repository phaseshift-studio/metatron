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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_PARTITION_REPORT_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst0;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** One referent and the category used to decompose it into its immediate parts. */
public final class PartitionReport extends Report {
    public PartitionReport(final Map<Obj, Obj> fields, final fURI vid) {
        super(fields, MACH_PARTITION_REPORT_TID, vid);
    }

    /** An inline dataset has no address. Its measured size and its children's references still apply. */
    public PartitionReport(final fURI address) {
        this(null == address ? Map.of() : Map.of(uri("ref"), auto_from_(address).tryToInst()), null);
    }

    /** Read the instruction itself so it can be handed to a plan. */
    public Obj ref() {
        return this.atDirect("ref");
    }

    public PartitionReport ref(final fURI address) {
        this.field("ref", auto_from_(address).tryToInst());
        return this;
    }

    /** Logical coordinates supplied by this physical referent, expressed in the original layout. */
    public Obj logicalRef() {
        return this.atDirect("logical_ref");
    }

    public PartitionReport logicalRef(final fURI address) {
        this.field("logical_ref", auto_from_(address).tryToInst());
        return this;
    }

    /** Wrap the data addresses assigned to one owner into the read for that owner. */
    public PartitionReport atOwner(final Obj owner) {
        final List<PartitionReport> parts = this.children();
        this.field(PLACE, owner);
        if (parts.size() == 1) {
            final PartitionReport part = parts.getFirst();
            this.field("value_type", part.atDirect("value_type"));
            if (!part.size().isEmpty()) this.size(part.size());
        }
        return this.ref(fURI.Helper.sum(parts.stream().map(child -> child.ref().asInst().arg(0).uriValue())));
    }

    public Obj category() {
        return this.atDirect("category");
    }

    public PartitionReport category(final String category) {
        this.field("category", uri(category));
        return this;
    }

    public Rec size() {
        return this.jvm().getOrDefault(uri(SIZE), rec0()).asRec();
    }

    public PartitionReport size(final Rec size) {
        this.field(SIZE, size);
        return this;
    }

    /** Take the structure of an available value directly from its record or list backing store. */
    public PartitionReport observed(final Obj value) {
        this.field(SIZE, noobj());
        this.field("value_type", noobj());
        if (!value.isNoObj()) {
            this.field("value_type", uri(value.tid()));
            if (value.isRec()) this.size(rec("key_count", jnt(value.asRec().count())));
            else if (value.isLst()) this.size(rec("item_count", jnt(value.asLst().count())));
        }
        return this;
    }

    /** A second decomposition of this referent starts with the same observations and fresh children. */
    public PartitionReport view(final String category) {
        final PartitionReport view = new PartitionReport(this.jvm(), null);
        view.jvm().remove(uri(PARTS));
        view.jvm().remove(uri("coverage"));
        return view.category(category);
    }

    /** Evidence for a complete split at this node, expressed in the identities the stage compared. */
    public Rec coverage() {
        return this.jvm().getOrDefault(uri("coverage"), rec0()).asRec();
    }

    public PartitionReport coverage(final String basis, final boolean disjoint) {
        this.field("coverage", rec("basis", uri(basis), "disjoint", bool(disjoint)));
        return this;
    }

    public Rec parts() {
        return this.jvm().getOrDefault(uri(PARTS), rec0()).asRec();
    }

    /** Exact group key, including an address with multiple segments or a pattern. */
    public Lst parts(final Obj key) {
        return this.parts().jvm().getOrDefault(key, lst0()).asLst();
    }

    /** Keep every occurrence, including the same reference in several groups. */
    public PartitionReport add(final Obj key, final PartitionReport child) {
        final Rec parts = this.jvm().computeIfAbsent(uri(PARTS), _ -> rec()).asRec();
        parts.jvm().computeIfAbsent(key, _ -> lst(new ArrayList<>())).asLst().jvm().add(child);
        return this;
    }

    /** Read an edited mtron record as a report without evaluating its entries. */
    public static PartitionReport from(final Obj value) {
        return value instanceof PartitionReport partition ? partition : new PartitionReport(value.asRec().jvm(), null);
    }

    /** A cut in a named decomposition. An owner cut returns one data read per distinct recorded owner. */
    public Lst cut(final int width, final Obj category) {
        if (category.isNoObj()) return this.cut(width);
        if (width < 1) return lst0();
        if (category.equals(this.category())) {
            if (!uri("by_owner").equals(category)) return this.cut(width);
            final List<PartitionReport> owners = this.children();
            return this.canSplit() && owners.size() == width && owners.stream().allMatch(owner ->
                    owner.ref().isAutoFrom() && owner.atDirect(PLACE).isUri())
                    && owners.stream().map(owner -> owner.atDirect(PLACE)).distinct().count() == width
                    ? lst(owners.stream().map(owner -> (Obj) owner)) : lst0();
        }
        if (uri("decomposition").equals(this.category())) {
            for (final Obj view : this.parts(category).jvm()) {
                final Lst cut = from(view).cut(width, category);
                if (!cut.isEmpty()) return cut;
            }
        }
        return lst0();
    }

    /**
     * A complete cut with exactly the requested number of addressable groups, in encounter order.
     * Alternative decompositions are tried separately. A missing cut is the empty list.
     */
    public Lst cut(final int width) {
        if (width < 1) return lst0();
        if (width == 1 && !this.ref().isNoObj()) return lst(this);
        final List<PartitionReport> children = this.children();
        if (uri("decomposition").equals(this.category())) {
            for (final PartitionReport view : children) {
                final Lst cut = view.cut(width);
                if (!cut.isEmpty()) return cut;
            }
            return lst0();
        }
        if (!this.canSplit() || children.isEmpty() || children.size() > width) return lst0();
        if (children.size() == width && children.stream().noneMatch(child -> child.ref().isNoObj()))
            return lst(children.stream().map(child -> (Obj) child));
        return lst(this.cuts(width, this.coverage().atDirect("basis")).getOrDefault(width, List.of()));
    }

    private boolean canSplit() {
        return bool(true).equals(this.coverage().atDirect("disjoint"));
    }

    private List<PartitionReport> children() {
        return this.parts().jvm().values().stream().flatMap(group -> group.lstValue().stream())
                .map(PartitionReport::from).toList();
    }

    // Keep one complete cut per attainable width. Every child contributes at least one ref.
    private Map<Integer, List<Obj>> cuts(final int limit, final Obj basis) {
        final Map<Integer, List<Obj>> choices = new LinkedHashMap<>();
        if (!this.ref().isNoObj()) choices.put(1, List.of(this));
        if (limit == 1 && !choices.isEmpty()) return choices;
        if (uri("decomposition").equals(this.category())) {
            for (final PartitionReport view : this.children()) view.cuts(limit, basis).forEach(choices::putIfAbsent);
            return choices;
        }
        if (!this.canSplit() || !basis.equals(this.coverage().atDirect("basis"))) return choices;
        final List<PartitionReport> children = this.children();
        if (children.isEmpty() || children.size() > limit) return choices;
        Map<Integer, List<Obj>> prefixes = Map.of(0, List.of());
        for (final PartitionReport child : children) {
            final Map<Integer, List<Obj>> next = new LinkedHashMap<>();
            final Map<Integer, List<Obj>> suffixes = child.cuts(limit - children.size() + 1, basis);
            prefixes.forEach((used, prefix) -> suffixes.forEach((width, suffix) -> {
                final int total = used + width;
                if (total <= limit && !next.containsKey(total)) {
                    final List<Obj> cut = new ArrayList<>(prefix);
                    cut.addAll(suffix);
                    next.put(total, cut);
                }
            }));
            if (next.isEmpty()) return choices;
            prefixes = next;
        }
        prefixes.forEach(choices::putIfAbsent);
        return choices;
    }
}
