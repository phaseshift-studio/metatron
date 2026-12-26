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
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.parser.mtronParser;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.ScoringResolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.rewriter.FixPointRewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.typer.BasicTyper;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_PROCESS_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.Component.Helper.configured;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The default process compiler and its stage entries. */
public class BasicProcessCompiler extends Compiler.Branch.Base implements ProcessCompiler {

    private static final Obj RESOLVER_KEY = uri(RESOLVER);
    private static final Obj REWRITER_KEY = uri(REWRITER);
    private static final Obj TYPER_KEY = uri(TYPER);
    /** the slot the cache is kept in, which {@link Cache#instructions} reads directly */
    static final Obj CACHE_KEY = uri(CACHE);

    // A fresh lookup key keeps an overridden record reader from mutating the next read's key.
    @Override
    public <O extends Obj> O atDirect(final String key) {
        if (RESOLVER.equals(key)) return this.atDirect(RESOLVER_KEY.clone());
        if (REWRITER.equals(key)) return this.atDirect(REWRITER_KEY.clone());
        if (TYPER.equals(key)) return this.atDirect(TYPER_KEY.clone());
        if (CACHE.equals(key)) return this.atDirect(CACHE_KEY.clone());
        return super.atDirect(key);
    }

    public BasicProcessCompiler() {
        this(mutableMap(), null);
    }

    public BasicProcessCompiler(final Map<Obj, Obj> overrides, final fURI vid) {
        super(configured(defaultStages(), overrides), MACH_PROCESS_TID, vid);
    }

    @Override
    public Code apply(final Obj source) {
        final Compiler owner = this.compiler();
        return Compiler.ACTIVE.isBound() && Compiler.ACTIVE.get() == owner ? ProcessCompiler.super.apply(source)
                : ScopedValue.where(Compiler.ACTIVE, owner).call(() -> ProcessCompiler.super.apply(source));
    }

    private static Map<Obj, Obj> defaultStages() {
        return mutableMap(
                uri(PARSER), mtronParser.single(),
                uri(REWRITER), new FixPointRewriter(),
                uri(RESOLVER), new ScoringResolver(),
                uri(TYPER), new BasicTyper(),
                uri(CACHE), new Cache());
    }
}
