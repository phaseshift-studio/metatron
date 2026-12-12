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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.parser.mtronParser;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.ScoringResolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.rewriter.FixPointRewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.typer.BasicTyper;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.BasicStructureCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_COMPILER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The process axis of {@code compiler::T} — its stages as rec entries, each defaulting to the component
 * metatron ships, so the rec is the whole wiring and nothing defaults in Java.
 */
public class BasicProcessCompiler extends Component.Base implements ProcessCompiler {

    public BasicProcessCompiler() {
        this(mutableMap(), null);
    }

    /**
     * The default stages with {@code overrides} merged over them (an override wins) — the constructor a
     * subclass reaches for, so it cannot accidentally be handed a bare map and then read {@code noobj}
     * for a stage.
     */
    public BasicProcessCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(stages(overrides), MACH_COMPILER_TID, vid);
    }

    @Override
    public Parser parser() {
        return this.atDirect(PARSER).as();
    }

    @Override
    public Rewriter rewriter() {
        return this.atDirect(REWRITER).as();
    }

    @Override
    public Resolver resolver() {
        return this.atDirect(RESOLVER).as();
    }

    @Override
    public Typer typer() {
        return this.atDirect(TYPER).as();
    }

    @Override
    public StructureCompiler structure() {
        return this.atDirect(STRUCTURE).as();
    }

    /**
     * The default stage entries — mtron parse, fixpoint rewrite, scoring resolution, type assertions, and
     * the structure branch. Every stage a write can reach is the compiler's own (a write under
     * {@code ~::compiler} changes it in place), so only the stateless parser is shared.
     */
    public static Map<Obj, Obj> defaultStages() {
        return mutableMap(
                uri(PARSER), mtronParser.single(),
                uri(REWRITER), new FixPointRewriter(),
                uri(RESOLVER), new ScoringResolver(),
                uri(TYPER), new BasicTyper(),
                uri(STRUCTURE), new BasicStructureCompiler());
    }

    /**
     * The default stages with {@code overrides} merged over them (an override wins).
     */
    public static Map<Obj, Obj> stages(final Map<Obj, Obj> overrides) {
        return configured(defaultStages(), overrides);
    }
}
