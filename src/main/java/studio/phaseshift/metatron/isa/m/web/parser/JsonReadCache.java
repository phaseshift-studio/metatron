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

package studio.phaseshift.metatron.isa.m.web.parser;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Observations of one JSON reader. The rec exposes field types and counts, never the source strings.
 * A field's observed types describe earlier values. Only an exact repeat of a failed, data-independent
 * parse can skip the parser. A new value always takes the ordinary path.
 */
final class JsonReadCache extends MRec {
    private static final int LIMIT = 4096;
    private static final int MAX_LENGTH = 512;
    private final LinkedHashSet<String> failures = new LinkedHashSet<>();
    private final Field root = new Field(null);
    private int fields;
    private long hits;
    private long misses;
    private Predicate<Cache.Version> version;
    private long sugarVersion;

    JsonReadCache() {
        super(new LinkedHashMap<>(), REC_TID, null);
    }

    /** One path through nested records or list positions. Bound the whole tree, including dynamic keys. */
    final class Field {
        private final Map<Object, Field> children = new LinkedHashMap<>();
        private final Set<fURI> types = new LinkedHashSet<>();

        final fURI name;

        private Field(final Object key) {
            this.name = key instanceof String text ? fURI.Singleton.f(text) : null;
        }

        Field child(final Object key) {
            synchronized (JsonReadCache.this) {
                final Field known = this.children.get(key);
                if (null != known || fields >= LIMIT || key instanceof String s && s.length() > MAX_LENGTH) return known;
                final Field child = new Field(key);
                this.children.put(key, child);
                fields++;
                return child;
            }
        }

        void observe(final Obj value) {
            synchronized (JsonReadCache.this) {
                if (this.types.size() < 16) this.types.add(value.tid().basePath());
            }
        }

        private Rec snapshot() {
            final Map<Obj, Obj> children = new LinkedHashMap<>();
            this.children.forEach((key, field) -> children.put(key instanceof Integer index ? jnt(index) : uri(field.name),
                    field.snapshot()));
            return rec(TYPE, lst(this.types.stream().map(tid -> (Obj) T(tid))), FIELD, rec(children));
        }
    }

    Field root() {
        return this.root;
    }

    /** A null result signals the reader to apply its normal string or URI fallback. */
    Obj parse(final String text) {
        if (!Machine.loaded() || text.length() > MAX_LENGTH || Cache.TOUCHED.isBound()) return ObjmtronSerializer.parse(text);
        final long sugar = mParser.sugarVersion();
        final Cache.Version current = Cache.Version.of(Compiler.current().process());
        synchronized (this) {
            if (this.sugarVersion != sugar || null == this.version || !this.version.test(current)) {
                this.sugarVersion = sugar;
                this.failures.clear();
                this.version = current.weakMatch();
            }
            if (this.failures.contains(text)) {
                this.hits++;
                return null;
            }
            this.misses++;
        }
        final AtomicBoolean touched = new AtomicBoolean();
        final Obj parsed = ScopedValue.where(Cache.TOUCHED, touched).call(() -> ObjmtronSerializer.parse(text));
        if (!touched.get() && null != mParser.faultOf(parsed)) {
            synchronized (this) {
                if (this.sugarVersion == sugar && this.version.test(current)) {
                    if (this.failures.size() == LIMIT) this.failures.removeFirst();
                    this.failures.add(text);
                }
            }
        }
        return parsed;
    }

    @Override
    public synchronized Map<Obj, Obj> jvm() {
        if (null == this.root) return super.jvm();
        return rec(HITS, jnt(this.hits), MISSES, jnt(this.misses), SIZE, jnt(this.failures.size()),
                SCHEMA, this.root.snapshot().at(FIELD)).jvm();
    }
}
