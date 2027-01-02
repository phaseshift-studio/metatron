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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.reflect.StoreRec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * THE NAME INDEX AS AN OBJ — a <b>projection</b> of the machine's small uris, exposed at {@code <instset>/redirect}, a
 * {@code rec::T}: each small uri to the big uris it may denote, {@code uri{*}}, the one it resolves to first (Marko,
 * 2027-01-01:
 * "should it be key => uri{*}::T ...... and then the sort order is determined else where?", the precedence). Its
 * values are uris, letters, so its converse lists them: {@code *<::instset/redirect>.<</m/inst/plus} is {@code plus}.
 * <p>
 * It is <b>not</b> the table the resolver reads. The truth is {@link RedirectTable}'s relation in RAW {@code fURI} keys,
 * because {@code big()} is asked from inside {@code MObj}'s constructor ({@code tid.big()}): a table keyed by
 * {@code Obj} builds an {@code MUri} to look itself up, that constructor asks {@code big()} again, and the lookup
 * overflows the stack in the structure of a recursion. So the hot path never reaches this rec.
 * <p>
 * What reaches it is a language read ({@code *<::instset/redirect>}), which is cold by definition. The {@code Obj}-keyed
 * rows are built <b>then</b> — {@link #project()}, once per table version — and handed to the {@link StoreRec} store,
 * which is what makes {@code at(uri("count"))} a plain map get afterwards. Building it here, on a dereference, is also
 * what keeps a rec out of the machine's own bindings: the index carries <b>no vid</b>, so nothing it constructs can be
 * saved back into the address it names.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
final class NameIndexRec extends StoreRec {

    /**
     * THE TRUTH this rec projects: {@code name => the paths it denotes}, raw keys, as the level resolves them. Read only
     * when a dereference needs the {@code Obj}-keyed rows; never on the resolver's path.
     */
    private final Supplier<Map<fURI, List<fURI>>> rows;

    /**
     * THE TABLE'S VERSION, so the projection is rebuilt exactly when what it projects has changed — never on a read
     * that would see the same rows, and never stale after a registration.
     */
    private final LongSupplier version;

    /**
     * the version the rows in the store were built from; {@code -1} before the first projection
     */
    private volatile long projected = -1L;

    NameIndexRec(final Supplier<Map<fURI, List<fURI>>> rows, final LongSupplier version) {
        super(mutableMap(), REC_TID, null);
        this.rows = rows;
        this.version = version;
    }

    /**
     * A SMALL URI'S ROW: its big uris, the one it resolves to first, one big uri a uri.
     */
    static Obj row(final List<fURI> bigs) {
        return objs(bigs.stream().map(big -> (Obj) uri(big.toString())).toList());
    }

    // ======================== the cold build ========================

    /**
     * BUILD THE ROWS THE TABLE HANDED US. Called on the way into any read, and a no-op unless the table moved since the
     * last build: the fast path is a volatile comparison, the slow path copies the relation into {@code Obj} keys and
     * swaps the store.
     */
    private void project() {
        // the superclass constructor reads through jvm() before our fields are assigned: nothing to project yet
        if (null == this.rows)
            return;
        if (this.projected == this.version.getAsLong())
            return;
        synchronized (this) {
            final long current = this.version.getAsLong();
            if (this.projected == current)
                return;
            final Map<Obj, Obj> projection = new LinkedHashMap<>();
            this.rows.get().forEach((small, bigs) -> {
                if (!bigs.isEmpty())
                    projection.put(uri(small.toString()), row(bigs));
            });
            this.jvm(projection);
            this.projected = current;
        }
    }

    // ======================== every read projects first ========================

    @Override
    public <O extends Obj> O at(final Obj key) {
        this.project();
        return super.at(key);
    }

    @Override
    public <O extends Obj> O atDirect(final Obj key) {
        this.project();
        return super.atDirect(key);
    }

    /**
     * the store accessor, projected first: {@code table.jvm().keySet()} is how a caller enumerates the names
     */
    @Override
    public Map<Obj, Obj> jvm() {
        this.project();
        return super.jvm();
    }
}
