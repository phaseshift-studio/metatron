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

package studio.phaseshift.metatron.isa;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.Iterator;
import java.util.function.Function;

import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

/**
 * A TYPE STORED IN SPACE HOLDS BELOW ITS ADDRESS AS ITS SPAN SAYS (Marko, 2026-12-04). Space.Helper reads what a poly
 * stored at an address holds below it; these read what a spanned type does. They live here until Space.Helper, which
 * is being reworked, can take them.
 */
public final class TypeHelper {

    private TypeHelper() {
        // static only
    }

    /**
     * THE OBJ WITH ITS SPAN WRITTEN IN PLACE: on its tid, and on a base type's vid too, since a base type is named by
     * its tid, coefficients and all ({@code {2}int::T} has the vid {@code {2}/m/int}), as Type.Helper.unit writes it; a
     * lst lays each index of a run with the span removed here (Lst.Helper.laid). A named type's vid is its name alone
     * ({@code {2}nat::T} has the vid {@code nat}: MType puts a requested span on the tid), so a span never reaches it. A
     * span of one is no span.
     *
     * @param obj  the obj, a type or a value
     * @param span its new span, none when null
     * @return the obj with that span
     */
    public static Obj span(final Obj obj, final cInt span) {
        final cInt written = null == span || span.isOne() ? null : span;
        final Obj spanned = obj.tid(obj.tid().s(written));
        return obj.isType() && null != obj.vid() && obj.vid().s().equals(obj.tid().s()) ? spanned.vid(obj.vid().s(written)) : spanned;
    }

    /**
     * WHAT A DECLARATION SAYS {@code depth} LEVELS BELOW ITS ADDRESS. Its span is a run of levels from its address down,
     * the address the first, and it holds where a run ends: a ranged span at the end of every run it ranges over, an exact
     * span at the end of its one run, as {@code 0.{0,10}plus(1)} answers 0 through 10 and {@code 0.{10}plus(1)} answers
     * 10 alone. So {@code {1,3}int::T} at x holds at x, x/+ and x/+/+ (the span sweeps the space), and {@code {3}int::T}
     * at x/+/+ alone, x free. The runs that reach below the address go on from there one level shorter for each level
     * down, {@code {lo,hi}} at depth d being {@code {max(lo-d,1),hi-d}} ({@code {1,2}int::T} at x/a, {@code int::T} at
     * x/a/b), and the declaration says nothing (noobj) where none reaches. At its own address it is as declared. A
     * negative span, a run up the tree, is not read yet.
     *
     * @param declared the declaration, a type or a value
     * @param depth    how many levels below its address
     * @return the declaration as it holds there, noobj where it says nothing
     */
    public static Obj below(final Obj declared, final int depth) {
        if (0 == depth)
            return declared;
        final cInt runs = declared.tid().s();
        if (null != runs.max() && runs.max() - depth < 1L)
            return noobj();
        return span(declared, cInt.of(null == runs.min() ? 1L : Math.max(1L, runs.min() - depth),
                null == runs.max() ? null : runs.max() - depth));
    }

    /**
     * WHAT HOLDS AT AN ADDRESS: the nearest type stored at it or above it, read {@link #below} it. The store is read
     * raw, its entries alone (a directReader, as Space.Helper.storedAt reads one), from the address up. The nearest
     * entry SHADOWS every one above it, whether or not its span reaches the address (Marko, 2026-12-04: "with shadowing
     * x/a/b is free. we are using spans to compress data"): a span is the declarations its runs would lay, compressed,
     * and one stored nearer the address replaces that part of the tree. Here Space.Helper.held differs: it reads on
     * past an entry that holds nothing at the address.
     *
     * @param address      the address
     * @param directReader the store's own entries
     * @return what the nearest entry says at the address, noobj when there is none or it says nothing there
     */
    public static Obj held(final fURI address, final Function<fURI, Iterator<Space.IdObj>> directReader) {
        for (fURI at = address; at.segmentLength() > 0; at = at.retract(1)) {
            final Iterator<Space.IdObj> stored = directReader.apply(at);
            while (stored.hasNext()) {
                final Space.IdObj entry = stored.next();
                // a wildcard step of the address matches entries, and only the one at it is stored at it
                if (!at.hasPattern() || entry.furi().equals(at))
                    return below(entry.obj(), address.segmentLength() - at.segmentLength());
            }
        }
        return noobj();
    }
}
