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

import java.util.Map;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Decider;

import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;

import static studio.phaseshift.metatron.Tokens.DECIDER;
import static studio.phaseshift.metatron.Tokens.PROCESS;
import static studio.phaseshift.metatron.Tokens.STRUCTURE;

/** The machine's process and structure compilers. */
public interface Compiler extends Component {

    /** The compiler whose process pipeline is invoking a rewrite. */
    ScopedValue<Compiler> ACTIVE = ScopedValue.newInstance();

    static Compiler current() {
        return ACTIVE.isBound() ? ACTIVE.get() : Machine.current().compiler();
    }

    default ProcessCompiler process() {
        return this.atDirect(PROCESS).as();
    }

    default StructureCompiler structure() {
        return this.atDirect(STRUCTURE).as();
    }

    default Decider decider() {
        return this.atDirect(DECIDER).as();
    }

    @Override
    default Code apply(final Obj source) {
        return ScopedValue.where(ACTIVE, this).call(() -> this.process().apply(source, Report.current()));
    }

    /** Run the configured compiler schedule with a caller-owned report. */
    default Code apply(final Obj source, final Report report) {
        return report.within(() -> this.apply(source));
    }

    /** A reusable stage. Binding a report also makes it available to its mtron slots and nested calls. */
    interface Stage<T extends Obj> {
        T apply(Obj source);

        default T apply(final Obj source, final Report report) {
            return report == Report.current() ? this.apply(source) : report.within(() -> this.apply(source));
        }
    }

    /** A branch records into its owning compiler's analyzer. */
    interface Branch extends Component {
        Branch bind(Compiler compiler);

        abstract class Base extends Component.Base implements Branch {
            private Compiler compiler;

            protected Base(final Map<Obj, Obj> stages, final fURI tid, final fURI vid) {
                super(stages, tid, vid);
            }

            @Override
            public Branch bind(final Compiler owner) {
                if (this.compiler == owner) return this;
                // A compiler copy may share its stage records. Keep the original branch bound to its owner.
                final Compiler.Branch.Base branch = null == this.compiler ? this : this.clone().as();
                branch.compiler = owner;
                return branch;
            }

            /** Resolve sibling branches on the owner, or on the current machine for a standalone branch. */
            protected Compiler compiler() {
                return null == this.compiler ? Machine.current().compiler() : this.compiler;
            }

            @Override
            public Analyzer analyzer() {
                return null == this.compiler ? super.analyzer() : this.compiler.analyzer();
            }

            @Override
            public Analyzer.Aggregator analyzer(final Analyzer analyzer) {
                if (null == this.compiler) return super.analyzer(analyzer);
                this.compiler.analyzer(analyzer);
                return this;
            }
        }
    }
}
