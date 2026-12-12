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

package studio.phaseshift.metatron.isa.m.mach.type;

import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;

/**
 * Compiler — a machine's lowering axis, in two:
 * <ul>
 *   <li>{@link #process()} — the {@link ProcessCompiler}: the schedule {@code parse → rewrite → resolve →
 *       type} over four atomic, overridable stages ({@code parser::T}, {@code rewriter::T},
 *       {@code resolver::T}, {@code typer::T});</li>
 *   <li>{@link ProcessCompiler#structure()} — the {@link StructureCompiler}: the stages that describe and
 *       place reads ({@code partitioner::T}, {@code assigner::T}, {@code referencer::T},
 *       {@code validator::T}).</li>
 * </ul>
 * BOTH ARE THE COMPILER'S OWN REC ENTRIES — the process stages directly ({@code ~::compiler/parser},
 * {@code ~::compiler/typer}, …) so a write under {@code ~::compiler/<stage>} replaces one in place, and
 * the structure branch as {@code ~::compiler/structure}. Nothing defaults in Java: a compiler is its rec.
 * <p>
 * <b>Java first, inst-ify later.</b> The stage components are mtron recs now; the composition
 * {@code typer(resolver(rewriter(parse(source))))} is expressible in mtron once the stage insts
 * exist.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Compiler extends Component, ProcessCompiler {

    /**
     * @return this compiler's process axis — the rec itself, since a compiler's process stages ARE its
     * own entries
     */
    default ProcessCompiler process() {
        return this;
    }
}
