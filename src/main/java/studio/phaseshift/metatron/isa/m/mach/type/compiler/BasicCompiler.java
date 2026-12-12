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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.BasicProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.BasicStructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_COMPILER_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The machine's compiler with independently configurable process and structure branches. */
public class BasicCompiler extends Component.Base implements Compiler {

    public BasicCompiler() {
        this(mutableMap(), null);
    }

    public BasicCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(branches(overrides), MACH_COMPILER_TID, vid);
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
        return branches;
    }

    public static BasicCompiler defaults() {
        return new BasicCompiler();
    }
}
