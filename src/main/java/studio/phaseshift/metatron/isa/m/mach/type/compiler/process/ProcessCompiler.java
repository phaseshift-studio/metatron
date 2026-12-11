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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.process;

import studio.phaseshift.metatron.isa.m.mach.type.Component;

import static studio.phaseshift.metatron.Tokens.*;

public interface ProcessCompiler extends Component {

    /**
     * @return the parse stage component ({@code parser::T}) — {@code mtron_parser::T}, the only
     * parser metatron ships. This is the language seam of the compiler: a parser that emits
     * code::T is another language on metatron. All subsequent stages process code::T.
     */
    default Parser parser() {
        return this.at(PARSER).orThrow("compiler has no resolver: %s", this);
    }

    /**
     * @return the rewriter stage component ({@code rewriter::T}) — fixpoint_rewriter::T by default
     */
    default Rewriter rewriter() {
        return this.at(REWRITER).orThrow("compiler has no rewriter: %s", this);
    }

    /**
     * @return the resolver stage component ({@code resolver::T}) — scoring_resolver::T by default
     */
    default Resolver resolver() {
        return this.at(RESOLVER).orThrow("compiler has no resolver: %s", this);
    }

    /**
     * @return the typer stage component ({@code typer::T}) — the rec entry, which CARRIES THE STATE
     * ({@code ::compiler/typer/check}), falling back to a defaulting typer for a compiler that names none
     */
    default Typer typer() {
        return this.at(TYPER).orThrow("compiler has no typer: %s", this);
    }
}
