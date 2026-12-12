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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_COMPILER_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.Map;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.parser.mtronParser;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.ScoringResolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.rewriter.FixPointRewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.typer.BasicTyper;
import studio.phaseshift.metatron.isa.m.type.Obj;

/**
 * BasicCompiler — the concrete {@code compiler::T}. Its four stages are rec entries accessible through
 * {@code .>>parser}, {@code .>>rewriter}, {@code .>>resolver}, and {@code .>>typer}.
 * <p>
 * The defaults are data, not Java fallbacks: {@link #defaultStages()} supplies the four default
 * entries and {@link #stages(Map)} merges a caller's entries over them, so
 * {@code compiler::[=>]} mints the default compiler WITH its stages in the rec and
 * {@code compiler::[rewriter=>fixpoint_rewriter::[max=>3]]} overrides just one of them.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BasicCompiler extends Component.Base implements Compiler {

    public BasicCompiler(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
    }

    /**
     * A compiler carrying the default stages — the constructor a subclass reaches for, so it cannot
     * accidentally be handed a bare map and then read {@code noobj} for a stage.
     */
    protected BasicCompiler(final fURI tid, final fURI vid) {
        this(defaultStages(), tid, vid);
    }

    /**
     * The default stage entries — mtron parse, fixpoint rewrite, scoring resolution, type assertions.
     * Every defaulting path goes through here, so a compiler's stages live in its rec rather than in
     * a Java-side {@code orElse}. Every stage a write can reach is the compiler's own (a write under
     * {@code ~::compiler} changes it in place), so only the stateless parser is shared.
     */
    public static Map<Obj, Obj> defaultStages() {
        return mutableMap(
                uri(PARSER), mtronParser.single(),
                uri(REWRITER), new FixPointRewriter(),
                uri(RESOLVER), new ScoringResolver(),
                uri(TYPER), new BasicTyper(),
                uri(STRUCTURE), new StructureCompiler());
    }

    /**
     * The default stages with {@code overrides} merged over them (an override wins).
     */
    public static Map<Obj, Obj> stages(final Map<Obj, Obj> overrides) {
        final Map<Obj, Obj> stages = defaultStages();
        stages.putAll(overrides);
        return stages;
    }

    /**
     * The default compiler — the four default stages as rec entries.
     */
    public static BasicCompiler defaults() {
        return new BasicCompiler(defaultStages(), MACH_COMPILER_TID, null);
    }
}
