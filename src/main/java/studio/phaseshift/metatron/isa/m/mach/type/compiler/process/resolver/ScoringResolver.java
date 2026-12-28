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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver;

import static studio.phaseshift.metatron.Tokens.BINDER;
import static studio.phaseshift.metatron.Tokens.SELECTOR;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SCORING_RESOLVER_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.Map;

import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Resolver;
import studio.phaseshift.metatron.isa.m.type.Obj;

/*
 * ScoringResolver — the concrete {@code scoring_resolver::T}: the resolution stage of
 * {@code compiler::T}, and the default composition of its two collaborators. It owns the traversal —
 * threading each inst's range into the next inst's domain
 * ({@link Resolver.Helper#resolveCode}) — and delegates the per-inst work to a {@link Selector}
 * (fetch and order the candidates) and a {@link Binder} (make the chosen candidate concrete, or
 * reject it).
 *
 * Both are rec entries, so a compiler composes its own resolution by wiring either one:
 * {@code resolver::[selector => firstfind_selector::T, binder => generic_binder::T]}. The defaults
 * are {@code specificity_selector::T} and {@code generic_binder::T}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ScoringResolver extends Component.Base implements Resolver {

    private static final ScoringResolver INSTANCE = new ScoringResolver(mutableMap(), MACH_SCORING_RESOLVER_TID, null);

    public static ScoringResolver single() {
        return INSTANCE;
    }

    public ScoringResolver() {
        this(mutableMap(), MACH_SCORING_RESOLVER_TID, null);
    }

    public ScoringResolver(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
        if (this.at(SELECTOR).isNoObj()) this.at(SELECTOR, SpecificitySelector.single(), MUTABLE);
        // THE BINDER IS THE COMPILER'S OWN, not the shared singleton (Marko, 2026-11-25): the binder
        // publishes the map it deduced into its own rec, and a machine must not read another's. BasicCompiler
        // already mints its rewriter, resolver and typer per compiler ("only the stateless parser is shared");
        // the binder was the one stage that leaked.
        if (this.at(BINDER).isNoObj()) this.at(BINDER, new GenericBinder(), MUTABLE);
    }
}
