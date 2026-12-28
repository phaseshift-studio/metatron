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
import java.util.Map;
import java.util.function.Supplier;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_DECISION_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst0;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The mtron decision record for one comparison, populated by the compilers and read by the decider. */
public class Report extends MRec {

    private static final ScopedValue<Report> CURRENT = ScopedValue.newInstance();

    /** The enclosing planning operation's report, including for calls between compiler branches. */
    public static Report current() {
        return CURRENT.orElse(NoopReport.INSTANCE);
    }

    /** Reuse the current binding, or restore it when the nested operation returns or throws. */
    public <T> T within(final Supplier<T> operation) {
        return this == current() ? operation.get() : ScopedValue.where(CURRENT, this).call(operation::get);
    }

    /** Shared by stage calls outside a planning operation. Its report setters discard their inputs. */
    public static final class NoopReport extends Report {
        public static final NoopReport INSTANCE = new NoopReport();

        private NoopReport() {
            super(Map.of(), REC_TID, null);
        }

        @Override
        Report field(final String name, final Obj value) {
            return this;
        }

        @Override
        public void record(final String branch, final String stage, final Obj subject, final Obj value, final Rec data) {
            // An unobserved stage has no facts to retain.
        }

        @Override
        public Map<Obj, Obj> jvm() {
            return Map.of();
        }
    }

    /** Record a derived fact under its stage and subject, retaining other stages' contributions. */
    public void record(final String branch, final String stage, final Obj subject, final Obj value) {
        this.record(branch, stage, subject, value, rec0());
    }

    /** Keep the latest result by subject and each visit in completion order, including repeated subjects. */
    public void record(final String branch, final String stage, final Obj subject, final Obj value, final Rec data) {
        final Rec observation = rec("branch", uri(branch), STAGE, uri(stage), SOURCE, subject, RESULT, value, DATA, data);
        this.jvm().computeIfAbsent(uri("observations"), _ -> lst(new ArrayList<>())).asLst().jvm().add(observation);
        final Rec stages = this.jvm().getOrDefault(uri(branch), rec0()).asRec().clone().asRec();
        final Rec subjects = stages.jvm().getOrDefault(uri(stage), rec0()).asRec().clone().asRec();
        subjects.jvm().put(subject, value);
        stages.jvm().put(uri(stage), subjects);
        this.field(branch, stages);
    }

    Report field(final String name, final Obj value) {
        if (value.isNoObj()) this.jvm().remove(uri(name));
        else this.jvm().put(uri(name), value);
        return this;
    }

    public Report() {
        this(rec("reads", lst(), "workload", rec(), "resources", rec(), "objective", rec(), "candidates", rec()).jvm(), null);
    }

    public Report(final Map<Obj, Obj> fields, final fURI vid) {
        this(fields, MACH_DECISION_TID, vid);
    }

    Report(final Map<Obj, Obj> fields, final fURI tid, final fURI vid) {
        super(new LinkedHashMap<>(fields), tid, vid);
        if (fields.containsKey(uri("observations"))) this.observations(fields.get(uri("observations")).asLst());
    }

    @Override
    public Report clone() {
        final Report copy = (Report) super.clone();
        if (this.jvm().containsKey(uri("observations"))) copy.observations(this.observations());
        return copy;
    }

    /** Stage results and their measurements, in the order they became available. */
    public Lst observations() {
        return this.jvm().getOrDefault(uri("observations"), lst0()).asLst();
    }

    public Report observations(final Lst value) {
        return this.field("observations", lst(new ArrayList<>(value.jvm())));
    }

    /** Logical traversals whose answers the candidates must preserve. */
    public Lst reads() {
        return this.jvm().getOrDefault(uri("reads"), lst0()).asLst();
    }

    public Report reads(final Lst value) {
        return this.field("reads", value);
    }

    /** Facts about the run, including its cuts and combiners. */
    public Rec process() {
        return this.jvm().getOrDefault(uri("process"), rec0()).asRec();
    }

    public Report process(final Rec value) {
        return this.field("process", value);
    }

    /** Facts about the required parts, their placement and owners. */
    public Rec structure() {
        return this.jvm().getOrDefault(uri("structure"), rec0()).asRec();
    }

    public Report structure(final Rec value) {
        return this.field("structure", value);
    }

    /** The named ways a supplied layout groups the logical keys of this comparison. */
    public Rec decompositions(final Obj candidate) {
        final Obj layout = this.candidates().jvm().get(candidate);
        return null == layout ? rec0() : layout.asRec().jvm().getOrDefault(uri("decompositions"), rec0()).asRec();
    }

    /** Group membership for one reference set. All stored references are unevaluated auto from instructions. */
    public static final class Decomposition {
        private Decomposition() {}

        /** Record an occurrence of a logical member. One member can occur in several groups or at several locations. */
        public static void add(final Rec groups, final Obj group, final Obj groupReference,
                               final Obj member, final Obj reference) {
            final Rec part = groups.jvm().computeIfAbsent(group, _ -> {
                final Rec value = rec("members", rec());
                if (!groupReference.isNoObj()) value.jvm().put(uri(REFERENCE), groupReference);
                return value;
            }).asRec();
            final Rec members = part.jvm().get(uri("members")).asRec();
            members.jvm().computeIfAbsent(member, _ -> lst(new ArrayList<>())).asLst().jvm().add(reference);
        }

        /**
         * Intersect the logical member identities recorded for two groups of the same reference set.
         * Each common member carries both lists of references, including repeated occurrences.
         * A member that denotes a pattern remains the pattern; its concrete matches require separate evidence.
         */
        public static Rec sharedMembers(final Rec left, final Rec right) {
            final Rec shared = rec();
            final Rec leftMembers = left.jvm().getOrDefault(uri("members"), left.jvm().getOrDefault(uri(PARTS), rec0())).asRec();
            final Rec rightMembers = right.jvm().getOrDefault(uri("members"), right.jvm().getOrDefault(uri(PARTS), rec0())).asRec();
            leftMembers.jvm().forEach((key, refs) -> {
                final Obj other = rightMembers.jvm().get(key);
                if (null != other) shared.jvm().put(key, rec("left", refs, "right", other));
            });
            return shared;
        }
    }

    /** Operations and their frequencies. */
    public Rec workload() {
        return this.jvm().getOrDefault(uri("workload"), rec0()).asRec();
    }

    public Report workload(final Rec value) {
        return this.field("workload", value);
    }

    /** Resource measurements available for the workload. */
    public Rec resources() {
        return this.jvm().getOrDefault(uri("resources"), rec0()).asRec();
    }

    public Report resources(final Rec value) {
        return this.field("resources", value);
    }

    /**
     * Elapsed time estimates for one logical read. Local holds read_ns and sum_ns. Each entry in
     * owners is keyed by its resolved authority and adds dispatch_ns and return_ns for a remote
     * lane. combine_ns is the estimated cost of folding the partial sums at home.
     */
    public Rec sumEstimates(final Obj read) {
        final Obj estimates = this.resources().jvm().get(read);
        return estimates != null && estimates.isRec() ? estimates.asRec() : rec0();
    }

    public Report sumEstimates(final Obj read, final Rec estimates) {
        final Rec resources = rec(new LinkedHashMap<>(this.resources().jvm()));
        resources.jvm().put(read, estimates);
        return this.resources(resources);
    }

    /** Criteria used to compare admissible candidates. */
    public Rec objective() {
        return this.jvm().getOrDefault(uri("objective"), rec0()).asRec();
    }

    public Report objective(final Rec value) {
        return this.field("objective", value);
    }

    /** Named alternatives with their code, structure, validation, analysis and cost. */
    public Rec candidates() {
        return this.jvm().getOrDefault(uri("candidates"), rec0()).asRec();
    }

    public Report candidates(final Rec value) {
        return this.field("candidates", value);
    }

    /** Chosen candidate and reason. An empty selection clears the choice. */
    public Rec selection() {
        return this.jvm().getOrDefault(uri("selection"), rec0()).asRec();
    }

    public Report selection(final Rec value) {
        return this.field("selection", value.isEmpty() ? noobj() : value);
    }
}
