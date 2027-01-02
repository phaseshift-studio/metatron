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

package studio.phaseshift.metatron.isa.m.space;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import studio.phaseshift.metatron.isa.m.type.impl.MObjs;
import java.util.function.BiFunction;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.SPACE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * An unmounted snapshot of the addresses selected by a pattern. Writes through this cache update the backing space
 * and the affected entries. Read the backing space directly when changes made elsewhere must be visible.
 * <p>
 * Use a snapshot when a component repeatedly reads a fixed set of addresses over one run. Use direct lookup when
 * callers know the concrete keys. The constructor expands the selection once, and a subsequent access containing
 * {@code +} or {@code #} throws. For an occasional read, use the backing space. For one scalar setting that stays
 * fixed throughout a loop, read it once into a local variable.
 * <p>
 * For example, in a warmed JVM on one builder, reading {@code tracer/fail/halt} through the processor record took
 * about 12.9 microseconds per read. Reading the same key from an existing direct cache took about 24 nanoseconds.
 * Constructing the one-key cache and reading it once took about 0.80 milliseconds. At those rates construction
 * paid for itself after roughly 63 reads compared with traversing the record each time. The probe timed 100,000 reads
 * and 200 constructions per round. Broader selections and different backing spaces have different setup costs.
 */
public final class SpaceCache extends AbstractSpace<Map<fURI, Obj>> {
    private final Machine owner;
    private final boolean directLookup;
    private volatile Map<fURI, Obj> entries;

    public SpaceCache(final fURI pattern) {
        this(pattern, false);
    }

    /** In direct lookup mode the snapshot pattern is expanded once and accesses require concrete keys. */
    public SpaceCache(final fURI pattern, final boolean directLookup) {
        super(Map.of(), mutableMap(uri(PATTERN), uri(pattern)), SPACE_TID, null, false);
        this.owner = Machine.current();
        this.directLookup = directLookup;
        this.entries = Collections.unmodifiableMap(this.capture(pattern));
    }

    private Map<fURI, Obj> capture(final fURI selection) {
        final Map<fURI, Obj> found = new LinkedHashMap<>();
        if (selection.hasPattern() || selection.isBranch()) {
            final fURI head = Space.Helper.head(selection);
            Machine.read(Machine.Helper.locate(this.owner.vid(), selection.asBranch())).stream().forEach(row -> {
                if (row.isFail()) throw MTronException.of("reading %s: %s", selection, row);
                final fURI key = head.extend(row.asRel().firstDirect().uriValue());
                final Obj value = row.asRel().secondDirect();
                if (selection.hasPattern("#") && value.isPolyStruct()) {
                    Space.Helper.readHeld(selection.asBranch(), key, value).stream().forEach(leaf ->
                            found.merge(head.extend(leaf.asRel().firstDirect().uriValue()), Obj.Helper.deepClone(leaf.asRel().secondDirect()), MObjs::objs));
                } else found.merge(key, Obj.Helper.deepClone(value), MObjs::objs);
            });
        } else {
            final Obj value = Machine.read(selection);
            if (!value.isNoObj()) found.put(selection, Obj.Helper.deepClone(value));
        }
        return found;
    }

    @Override
    public Map<fURI, Obj> sjvm() {
        return this.entries;
    }

    private void check(final fURI address) {
        if (this.directLookup && address.hasPattern())
            throw MTronException.of("direct lookup requires a concrete address: %s", address);
    }

    @Override
    public Obj read(final fURI address) {
        if (!this.directLookup) return super.read(address);
        final Obj hit = this.entries.get(address);
        if (hit != null) return Space.Helper.anchorPlain(hit.isPolyStruct() ? Obj.Helper.deepClone(hit) : hit, address);
        this.check(address);
        return noobj();
    }

    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        return address -> {
            this.check(address);
            final Map<fURI, Obj> snapshot = this.entries;
            if (address.hasPattern()) {
                final Stream<IdObj> matches = snapshot.entrySet().stream().filter(kv -> kv.getKey().test(address))
                        .map(kv -> IdObj.of(kv.getKey(), Obj.Helper.deepClone(kv.getValue())));
                if (!"+".equals(address.name())) return matches.iterator();
                final int depth = address.segmentLength();
                final Stream<IdObj> interior = snapshot.keySet().stream().filter(key -> key.segmentLength() > depth)
                        .map(key -> key.head(depth)).distinct().filter(key -> key.test(address) && !snapshot.containsKey(key))
                        .map(key -> IdObj.of(key, noobj()));
                return Stream.concat(matches, interior).iterator();
            }
            final Obj hit = snapshot.get(address);
            return hit == null ? Collections.emptyIterator() : IdObj.of(address, Obj.Helper.deepClone(hit)).iterator();
        };
    }

    @Override
    public Obj write(final fURI address, final Obj obj) {
        return this.writeThrough(address, obj);
    }

    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        // A cache entry names a logical address, including a slot inside a stored poly.
        return this::writeThrough;
    }

    private synchronized Obj writeThrough(final fURI address, final Obj obj) {
        this.check(address);
        if (address.hasPattern()) {
            for (final fURI key : this.entries.keySet()) {
                if (!key.test(address)) continue;
                final Obj result = this.writeThrough(key, obj);
                if (result.isFail()) return result;
            }
            return obj;
        }
        if (!this.entries.containsKey(address) && !address.test(this.pattern))
            throw MTronException.of("%s is outside cache pattern %s", address, this.pattern);
        return Machine.Helper.evalAt(this.owner, () -> {
            final Obj result = Machine.write(address, obj);
            if (result.isFail()) return result;
            final Map<fURI, Obj> next = new LinkedHashMap<>(this.entries);
            // A scalar replacement affects just its own slot unless it lies inside a captured poly.
            final boolean nested = next.keySet().stream().anyMatch(key -> !key.equals(address) && address.hasPrefix(key));
            final Map<fURI, Obj> current = obj.isPolyStruct() || nested || address.hasQ()
                    ? this.capture(this.pattern) : this.capture(address);
            next.keySet().removeIf(key -> key.hasPrefix(address) || address.hasPrefix(key));
            current.forEach((key, value) -> {
                if (key.hasPrefix(address) || address.hasPrefix(key)) next.put(key, value);
            });
            this.entries = Collections.unmodifiableMap(next);
            return result;
        });
    }

    @Override
    public void close() {
        this.entries = Map.of();
    }
}
