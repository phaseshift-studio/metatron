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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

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
            super(Map.of(), null);
        }

        @Override
        Report field(final String name, final Obj value) {
            return this;
        }

        @Override
        public void record(final String branch, final String stage, final Obj subject, final Obj value) {
            // An unobserved stage has no facts to retain.
        }

        @Override
        public Map<Obj, Obj> jvm() {
            return Map.of();
        }
    }

    /** Record a derived fact under its stage and subject, retaining other stages' contributions. */
    public void record(final String branch, final String stage, final Obj subject, final Obj value) {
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
        this(Map.of(), null);
        this.reads(lst()).workload(rec()).resources(rec()).objective(rec()).candidates(rec());
    }

    public Report(final Map<Obj, Obj> fields, final fURI vid) {
        super(new LinkedHashMap<>(fields), MACH_DECISION_TID, vid);
    }

    /** Logical walks whose answers the candidates must preserve. */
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
