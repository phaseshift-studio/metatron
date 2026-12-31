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

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

import java.util.*;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.isa_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.union_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The schema of one reader. Only the field names and types survive a read. */
final class JsonReadCache extends MRec {
    private static final int LIMIT = 4096;
    private static final fURI ADDRESS = fURI.Singleton.f(SCHEMA);
    private final Field root = new Field(null);
    private final List<InstSet> providers = new ArrayList<>();
    private int fields;
    private long hits;
    private long misses;
    private boolean changed;
    final boolean literal;

    JsonReadCache(final InstSet provider, final boolean literal) {
        super(new LinkedHashMap<>(), REC_TID, null);
        this.literal = literal;
        this.providers.add(provider);
    }

    void share(final InstSet provider) {
        this.providers.add(provider);
    }

    /** One path in the record predicate. Keep the type itself for lookup, including positional list entries. */
    final class Field {
        private final Map<Object, Field> children = new LinkedHashMap<>();
        private final Set<fURI> types = new LinkedHashSet<>();
        private int length = -1;
        private boolean variable;
        final fURI name;
        private final List<Function<JsonPrimitive, Obj>> conversions = new ArrayList<>();

        private Field(final Object key) {
            this.name = key instanceof String text ? fURI.Singleton.f(text) : null;
        }

        Field child(final Object key) {
            final Field known = this.children.get(key);
            if (null != known || fields >= LIMIT || key instanceof String s && s.length() > 512) return known;
            final Field child = new Field(key);
            this.children.put(key, child);
            fields++;
            return child;
        }

        void observe(final Obj value) {
            if (value.isNoObj()) return;
            if (value.isLst() && !this.variable) {
                final int size = value.lstValue().size();
                if (this.length < 0) this.length = size;
                else if (this.length != size) {
                    this.variable = true;
                    changed = true;
                }
            }
            if (this.types.size() < 16 && this.types.add(value.tid().basePath())) changed = true;
        }

        Obj convert(final JsonElement json) {
            if (!json.isJsonPrimitive()) return null;
            final JsonPrimitive value = json.getAsJsonPrimitive();
            for (final var conversion : this.conversions) {
                final Obj result = conversion.apply(value);
                if (null != result) {
                    hits++;
                    return result;
                }
            }
            misses++;
            return null;
        }

        private Type declare() {
            final List<Obj> members = new ArrayList<>();
            for (final fURI tid : this.types) {
                if (REC_TID.equals(tid)) {
                    final Map<Obj, Obj> entries = new LinkedHashMap<>();
                    for (final Field child : this.children.values())
                        if (null != child.name) entries.put(uri(child.name).maybe(), child.declare());
                    members.add(T(REC_TID).predicate(isa_(rec(entries)).tryToInst()));
                } else if (LST_TID.equals(tid)) {
                    final List<Obj> entries = new ArrayList<>();
                    this.children.forEach((key, field) -> {
                        if (key instanceof Integer) entries.add(field.declare());
                    });
                    members.add(this.variable || entries.size() != this.length ? T(LST_TID)
                            : T(LST_TID).predicate(isa_(lst(entries)).tryToInst()));
                } else members.add(T(tid));
            }
            final Type learned = members.isEmpty() ? T(ALL) : members.size() == 1 ? members.getFirst().asType()
                    : T(ALL, null, union_(members).tryToInst(), null);
            this.conversions.clear();
            for (final Type member : learned.getUnionPredicate()) {
                final var conversion = ObjJSONSerializer.conversion(member.tid());
                if (null != conversion) this.conversions.add(conversion);
            }
            return learned;
        }
    }

    Field root() {
        return this.root;
    }

    /** Publish only on a change. Both the document and line reader expose the same record type. */
    void publish() {
        if (!this.changed || !this.root.types.contains(REC_TID)) return;
        final Type schema = this.root.declare().vid(ADDRESS).as();
        for (final InstSet provider : this.providers) {
            provider.write(ADDRESS, schema);
            provider.jvm().put(uri(TYPE), lst(schema));
        }
        this.changed = false;
    }

    @Override
    public synchronized Map<Obj, Obj> jvm() {
        if (null == this.root) return super.jvm();
        return rec(HITS, jnt(this.hits), MISSES, jnt(this.misses), SIZE, jnt(this.fields)).jvm();
    }
}
