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
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.BasicProcessCompiler;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.Map;

import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The machine's compiler ({@code compiler::T}). A compiler IS its process compiler: the four process
 * stages and the structure branch are its own rec entries, so a write under {@code ~::compiler/<stage>}
 * replaces a stage in place instead of leaving it behind in a Java field.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BasicCompiler extends BasicProcessCompiler implements Compiler {

    public BasicCompiler() {
        this(mutableMap(), null);
    }

    public BasicCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(overrides, vid);
    }

    /**
     * The default compiler — the five default stages as rec entries.
     */
    public static BasicCompiler defaults() {
        return new BasicCompiler(mutableMap(), null);
    }
}
