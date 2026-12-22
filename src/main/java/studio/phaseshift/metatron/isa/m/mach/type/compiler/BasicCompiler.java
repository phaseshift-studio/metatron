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

package studio.phaseshift.metatron.isa.m.mach.type.compiler;

import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ANALYZER_TID;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.BasicProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.BasicStructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.LinkedHashMap;
import java.util.List;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.BasicDecider;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_COMPILER_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The machine's compiler with independently configurable process, structure and decider branches. */
public class BasicCompiler extends Component.Base implements Compiler {

    private static final Obj PROCESS_KEY = uri(PROCESS);

    // A fresh lookup key keeps an overridden record reader from mutating the next read's key.
    @Override
    public <O extends Obj> O atDirect(final String key) {
        if (PROCESS.equals(key)) return this.atDirect(PROCESS_KEY.clone());
        return super.atDirect(key);
    }

    public BasicCompiler() {
        this(mutableMap(), null);
    }

    public BasicCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(branches(overrides), MACH_COMPILER_TID, vid);
        this.bindBranches();
    }

    private static Map<Obj, Obj> branches(final Map<Obj, Obj> overrides) {
        final Map<Obj, Obj> branches = new LinkedHashMap<>(overrides);
        // Load compiler records written before the process stages moved under process.
        final Map<Obj, Obj> stages = new LinkedHashMap<>();
        for (final String stage : List.of(PARSER, REWRITER, RESOLVER, TYPER)) {
            final Obj key = uri(stage);
            if (branches.containsKey(key)) stages.put(key, branches.remove(key));
        }
        branches.computeIfAbsent(uri(PROCESS), _ -> new BasicProcessCompiler(stages, null));
        branches.computeIfAbsent(uri(STRUCTURE), _ -> new BasicStructureCompiler());
        branches.computeIfAbsent(uri(DECIDER), _ -> new BasicDecider());
        final Obj settings = branches.get(Analyzer.KEY);
        branches.put(Analyzer.KEY, new BasicAnalyzer(settings instanceof Analyzer analyzer
                ? new LinkedHashMap<>(analyzer.jvm()) : mutableMap(), MACH_ANALYZER_TID, null));
        return branches;
    }

    @Override
    public void machine(final Machine machine) {
        super.machine(machine);
        bindAnalyzer(machine, this.analyzer());
    }

    @Override
    public Analyzer.Aggregator analyzer(final Analyzer analyzer) {
        super.analyzer(analyzer);
        bindAnalyzer(this.machine(), analyzer);
        return this;
    }

    private static void bindAnalyzer(final Machine machine, final Analyzer analyzer) {
        if (analyzer instanceof BasicAnalyzer basic && null != machine && null != machine.vid())
            basic.publishAt(Machine.Helper.part(machine.vid().resolve(), COMPILER).extend(ANALYZER));
    }

    private void bindBranches() {
        for (final String name : List.of(PROCESS, STRUCTURE, DECIDER)) {
            final Obj key = uri(name);
            if (this.jvm().get(key) instanceof Compiler.Branch branch)
                this.jvm().put(key, branch.bind(this));
        }
    }

    @Override
    public BasicCompiler clone() {
        final BasicCompiler copy = (BasicCompiler) super.clone();
        copy.bindBranches();
        return copy;
    }

    @Override
    public Rec self(final Object value, final fURI tid, final fURI vid) {
        super.self(value, tid, vid);
        this.bindBranches();
        return this;
    }

    public static BasicCompiler defaults() {
        return new BasicCompiler();
    }
}
