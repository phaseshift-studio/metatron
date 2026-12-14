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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_DECISION_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The mtron decision record for one comparison, populated by the compilers and read by the decider. */
public class Report extends MRec {

    public Report() {
        this(Map.of(), null);
        this.reads(lst()).workload(rec()).resources(rec()).objective(rec()).candidates(rec());
    }

    public Report(final Map<Obj, Obj> fields, final fURI vid) {
        super(new LinkedHashMap<>(fields), MACH_DECISION_TID, vid);
    }

    /** Logical walks whose answers the candidates must preserve. */
    public Lst reads() {
        return this.atDirect("reads");
    }

    public Report reads(final Lst value) {
        this.jvm().put(uri("reads"), value);
        return this;
    }

    /** Facts about the run, including its cuts and combiners. */
    public Rec process() {
        return this.jvm().getOrDefault(uri("process"), rec0()).asRec();
    }

    public Report process(final Rec value) {
        this.jvm().put(uri("process"), value);
        return this;
    }

    /** Facts about the required parts, their placement and owners. */
    public Rec structure() {
        return this.jvm().getOrDefault(uri("structure"), rec0()).asRec();
    }

    public Report structure(final Rec value) {
        this.jvm().put(uri("structure"), value);
        return this;
    }

    /** Operations and their frequencies. */
    public Rec workload() {
        return this.atDirect("workload");
    }

    public Report workload(final Rec value) {
        this.jvm().put(uri("workload"), value);
        return this;
    }

    /** Resource measurements available for the workload. */
    public Rec resources() {
        return this.atDirect("resources");
    }

    public Report resources(final Rec value) {
        this.jvm().put(uri("resources"), value);
        return this;
    }

    /** Criteria used to compare admissible candidates. */
    public Rec objective() {
        return this.atDirect("objective");
    }

    public Report objective(final Rec value) {
        this.jvm().put(uri("objective"), value);
        return this;
    }

    /** Named alternatives with their code, structure, validation, analysis and cost. */
    public Rec candidates() {
        return this.atDirect("candidates");
    }

    public Report candidates(final Rec value) {
        this.jvm().put(uri("candidates"), value);
        return this;
    }

    /** Chosen candidate and reason. An empty selection clears the choice. */
    public Rec selection() {
        return this.jvm().getOrDefault(uri("selection"), rec0()).asRec();
    }

    public Report selection(final Rec value) {
        if (value.isEmpty()) this.jvm().remove(uri("selection"));
        else this.jvm().put(uri("selection"), value);
        return this;
    }
}
