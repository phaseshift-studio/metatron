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

package studio.phaseshift.metatron.isa.m.math.cat;

import studio.phaseshift.metatron.isa.m.mach.type.compiler.BasicCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.BasicProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Parser;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;

import static studio.phaseshift.metatron.Tokens.PROCESS;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The category suites' compiler: it resolves before it rewrites, so a rule reads resolved instructions. A compiler
 * carries its typer's checks ({@code Typer.Helper.set} writes them into it), so a suite that isolates itself takes an
 * instance of its own; {@link #single()} is the one the distributed suites share on the root, whose loop peers
 * evaluate a shipped lane there. It reads a program's text with its parser stage, as every compiler does: a frame
 * arrives at {@code Machine.evaluate(String)} as text.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class CatTheoryCompiler extends BasicCompiler {

    private static final CatTheoryCompiler INSTANCE = new CatTheoryCompiler();

    public CatTheoryCompiler() {
        super(mutableMap(uri(PROCESS), new BasicProcessCompiler() {
            @Override
            public Code apply(final Obj source) {
                final Code resolved = this.resolver().apply(Parser.Helper.toCode(this.parser().apply(source)));
                final Code rewritten = this.rewriter().apply(resolved);
                return this.typer().apply(this.resolver().apply(rewritten));
            }
        }), null);
    }

    public static CatTheoryCompiler single() {
        return INSTANCE;
    }
}
