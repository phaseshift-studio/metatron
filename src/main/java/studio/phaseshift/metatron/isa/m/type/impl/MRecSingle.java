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

package studio.phaseshift.metatron.isa.m.type.impl;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.FiberedRec;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.AbstractMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import static studio.phaseshift.metatron.Tokens.REC_TID;

/**
 * A REC OF ONE ENTRY (Marko, 2026-12-19: "the performance characteristics of a rel::T, but is a rec::T"). The rec
 * algebra keeps the traversals it builds in its own carrier, each step through the middle a rec of one key:
 * {@code [a=>[b=>c]]}, never the rel chain {@code [a=>(b=>c)]}. This rec holds that one key and value in two fields,
 * as a rel holds its ends, and is a rec in every other respect: it equals, hashes and reads as the rec of the same
 * entry, a bundle type's fibers too (as {@link MRec} reads them). {@link #single} builds none with a noobj side, as a
 * rec keeps no noobj entry; a type diff draws a missing entry as one, built directly ({@code Poly.Helper},
 * {@code Rec.Helper.diff}). Its two-field map is never written in place, so its clones share it, and a write that
 * changes its entries gives it an ordinary map, as {@link Rec#at(Obj, Obj, BiFunction)} copies the entries before it
 * writes, which a clone then copies as {@link MRec} copies its own.
 */
public final class MRecSingle extends MObj implements Rec {

    public MRecSingle(final Obj key, final Obj value) {
        super(new Single(key, value), REC_TID, null);
    }

    /**
     * the rec of one entry: a noobj side writes nothing, as a rec's does ({@link Rec.Helper#cleanMap}), so
     * {@code [a=>b=>noobj]} is {@code [a=>[=>]]}, as {@code [a=>[b=>noobj]]} is
     */
    public static Rec single(final Obj key, final Obj value) {
        return key.isNoObj() || value.isNoObj() ? MRec.rec0() : new MRecSingle(key, value);
    }

    /**
     * the one key
     */
    public Obj key() {
        return this.jvm instanceof Single single ? single.key : this.jvm().keySet().iterator().next();
    }

    /**
     * the one value, as stored
     */
    public Obj value() {
        return this.jvm instanceof Single single ? single.value : this.jvm().values().iterator().next();
    }

    @Override
    public Map<Obj, Obj> jvm() {
        return (Map<Obj, Obj>) this.jvm;
    }

    @Override
    public Rec clone() {
        final MRecSingle clone = (MRecSingle) super.clone();
        if (!(this.jvm instanceof Single))
            clone.jvm = new LinkedHashMap<>(this.jvm());
        return clone;
    }

    @Override
    public Rec clone(final Object jvm, final fURI tid, final fURI vid) {
        return super.clone(null == jvm ? this.jvm : clean(jvm), tid, vid);
    }

    @Override
    public Rec self(final Object jvm, final fURI tid, final fURI vid) {
        return super.self(null == jvm ? this.jvm : clean(jvm), tid, vid);
    }

    /**
     * A BUNDLE'S KEYS ARE ITS FIBERS' TOO, as {@link MRec} reads and writes them: a plain rec, its count aside, never is
     */
    @Override
    public <O extends Obj> O at(final Obj key) {
        return this.bundled() ? FiberedRec.Helper.read(this, key, true) : Rec.super.at(key);
    }

    @Override
    public <O extends Obj> O atDirect(final Obj key) {
        return this.bundled() ? FiberedRec.Helper.read(this, key, false) : Rec.super.atDirect(key);
    }

    @Override
    public Rec at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        return this.bundled() ? FiberedRec.Helper.write(this, key, value, operation) : Rec.super.at(key, value, operation);
    }

    private boolean bundled() {
        return !REC_TID.equals(this.tid().basePath()) && Machine.loaded() && FiberedRec.Helper.isBundle(this.tid());
    }

    /**
     * a map as a rec stores it: one entry holds no noobj, as it is built, and any other map is cleaned as MRec cleans it
     */
    private static Map<Obj, Obj> clean(final Object jvm) {
        return jvm instanceof Single single ? single : Rec.Helper.cleanMap((Map<Obj, Obj>) jvm);
    }

    /**
     * ONE ENTRY READ AS A MAP: it equals and hashes as every map of that entry does, and it is never written in place
     */
    private static final class Single extends AbstractMap<Obj, Obj> {
        private final Obj key;
        private final Obj value;

        private Single(final Obj key, final Obj value) {
            this.key = key;
            this.value = value;
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public boolean isEmpty() {
            return false;
        }

        @Override
        public boolean containsKey(final Object key) {
            return this.key.equals(key);
        }

        @Override
        public Obj get(final Object key) {
            return this.key.equals(key) ? this.value : null;
        }

        @Override
        public void forEach(final BiConsumer<? super Obj, ? super Obj> action) {
            action.accept(this.key, this.value);
        }

        @Override
        public Set<Entry<Obj, Obj>> entrySet() {
            return Set.of(new SimpleImmutableEntry<>(this.key, this.value));
        }
    }
}
