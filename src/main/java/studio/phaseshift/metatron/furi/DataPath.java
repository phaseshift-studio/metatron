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

package studio.phaseshift.metatron.furi;

import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.PLUS_INST_TID;

/**
 * Structural decomposition of an {@link fURI} into a four-component
 * hierarchy plus an optional extension for deeper navigation.
 * <p>
 * <b>Component model</b>
 * <pre>
 *   /db/collection/entry/field/extension...
 *    ─┬─  ───┬───  ──┬──  ──┬──  ────┬────
 *     │      │       │      │        └─ segments 4+ (sub-field navigation)
 *     │      │       │      └─ segment 3 (field / column / property)
 *     │      │       └─ segment 2 (entry / document / row / element)
 *     │      └─ segment 1 (collection / table / vertex-label)
 *     └─ segment 0 (database / graph name)
 * </pre>
 * <p>
 * <b>Single factory method</b> — {@link #of(fURI)} extracts all four
 * prefix components positionally from the fURI segments:
 * Segment 0 → {@code db}, segment 1 → {@code collection},
 * segment 2 → {@code entry}, segment 3 → {@code field},
 * segments 4+ → {@code extension}.
 * When the database name is not part of the URI path, the caller prepends
 * the {@value #NONE} sentinel ({@code "-"}) via {@code f("-").extend(furi)}
 * so that segment 0 marks the absent database position.  For paths that
 * include a database name, prepend the name directly
 * ({@code f("mydb").extend(furi)}).
 * <p>
 * <b>Wildcard cascade</b> — The recursive wildcard {@code #} cascades to
 * all descendant components.  If {@code collection} is {@code #} then
 * {@code entry} and {@code field} are also considered wildcard, even when
 * those segments are absent from the fURI.  The single-segment wildcard
 * {@code +} affects only its own position.
 * <p>
 * <b>Space provider usage</b> — DataPath does structural decomposition
 * only; it never performs database queries, ID parsing, or write
 * operations.  The space provider uses the decomposed fields to decide
 * <em>what</em> to do and implements <em>how</em> with its native
 * database API.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public record DataPath(String db, String collection, String entry, String field, fURI extension,
                       Map<fURI, Type> schema) {

    /** Sentinel segment value that means "no database" when placed at position 0. */
    public static final String NONE = "-";

    /** Role keys for the parallel schema map ({@link #typeOf(fURI)}). */
    public static final fURI ROLE_DB = f("db");
    public static final fURI ROLE_COLLECTION = f("collection");
    public static final fURI ROLE_ENTRY = f("entry");
    public static final fURI ROLE_FIELD = f("field");

    /**
     * Positional constructor — leaves the schema map empty.  The parallel
     * schema structure is populated later by a space's {@code resolveDataPath}
     * (which knows the metatron Type of each segment).
     */
    public DataPath(final String db, final String collection, final String entry,
                    final String field, final fURI extension) {
        this(db, collection, entry, field, extension, Map.of());
    }

    /**
     * Positional equality — the parallel schema map is an annotation, not part
     * of the address identity.  Two DataPaths with the same segments are equal
     * regardless of whether their types have been resolved.
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) return true;
        if (!(other instanceof DataPath dp)) return false;
        return Objects.equals(this.db, dp.db)
                && Objects.equals(this.collection, dp.collection)
                && Objects.equals(this.entry, dp.entry)
                && Objects.equals(this.field, dp.field)
                && Objects.equals(this.extension, dp.extension);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.db, this.collection, this.entry, this.field, this.extension);
    }

    /**
     * The metatron {@link Type} of a positional role (db / collection / entry /
     * field), or {@code null} when the schema has not been resolved for it.
     */
    public Type typeOf(final fURI role) {
        return this.schema.get(role);
    }

    /**
     * Return a copy of this DataPath with {@code role}'s schema type set.
     * Used by space {@code resolveDataPath} implementations to annotate the
     * positional decomposition with the metatron types they resolved.
     */
    public DataPath type(final fURI role, final Type type) {
        if (null == type)
            return this;
        final Map<fURI, Type> annotated = new LinkedHashMap<>(this.schema);
        annotated.put(role, type);
        return new DataPath(this.db, this.collection, this.entry, this.field, this.extension, annotated);
    }

    /**
     * Decompose an fURI into a DataPath, treating segment 0 as the
     * collection (db is always {@code null}).  This is the right choice
     * for URIs that have already been routed through
     * {@link Space.Helper#routeFromSpace} — the space prefix is stripped
     * and the first remaining segment is the collection.
     *
     * <p>Equivalent to {@code of(f("-").extend(furi))} without the
     * sentinel ceremony.
     */
    public static DataPath withoutDB(final fURI furi) {
        return of(fURI.Singleton.f("-").extend(furi));
    }

    /**
     * Decompose an fURI into a DataPath.
     * Segment 0 → {@code db}, segment 1 → {@code collection},
     * segment 2 → {@code entry}, segment 3 → {@code field},
     * segments 4+ → {@code extension}.
     * <p>
     * When segment 0 equals {@value #NONE} ({@code "-"}), the database is
     * set to {@code null} and segments 1-3 become collection, entry, field.
     * Callers whose URI path has no database segment prepend {@code f("-")}
     * to mark the absent position (e.g. {@code f("-").extend(furi)}).
     * <p>
     * Prefer {@link #withoutDB(fURI)} when the URI has already been
     * routed through the space — the first segment is the collection.
     */
    public static DataPath of(final fURI vid) {
        final String seg0 = vid.segments(0, null);
        final boolean noDb = NONE.equals(seg0);
        final fURI fprops;
        // Extension threshold stays at 4 — the sentinel sits at position 0
        // but collection/entry/field are always at positions 1/2/3.
        // Use segmentLength (non-empty segments) rather than pathLength, which
        // counts leading/trailing empty branch markers and would mis-slice a
        // 3-segment wildcard like /g/+/+/ as subList(4,3).
        if (vid.segmentLength() > 4) {
            final List<String> props = vid.segments().subList(4, vid.segmentLength());
            fprops = fURI.of(vid.s(), null, null, -1, List.of(), props, vid.p(), null, vid.qMap(), vid.templates());
        } else {
            fprops = null;
        }
        return new DataPath(
                noDb ? null : seg0,
                vid.segments(1, null),
                vid.segments(2, null),
                vid.segments(3, null),
                fprops);
    }

    /**
     * Reconstruct the space-prefix URI from the populated components,
     * stopping at the first {@code null} field.  The result identifies
     * the container to query (e.g. {@code mydb/users/abc}) but does not
     * include the extension.
     */
    public fURI spaceURI() {
        fURI path = f("");
        if (this.hasDb()) path = path.extend(this.db);
        else return path;
        if (this.hasCollection()) path = path.extend(this.collection);
        else return path;
        if (this.hasEntry()) path = path.extend(this.entry);
        else return path;
        if (this.hasField()) path = path.extend(this.field);
        return path;
    }

    /**
     * Build a fully-qualified VID from a space's base pattern
     * by stripping the pattern wildcard and extending with the path
     * components of this DataPath.  Does not include {@link #db} —
     * the space pattern already accounts for the database context.
     */
    public fURI vid(final fURI spacePattern) {
        fURI result = spacePattern.retractPattern();
        if (this.hasCollection()) result = result.extend(this.collection);
        if (this.hasEntry()) result = result.extend(this.entry);
        if (this.hasField()) result = result.extend(this.field);
        return result;
    }

    /**
     * Recursively decomposes {@link #extension()} into a new DataPath
     * using {@link #of(fURI)}.  Returns {@code null} when there is no
     * extension, allowing chained descent for paths deeper than 4 segments.
     */
    public DataPath extendedDataPath() {
        return null == this.extension ? null : DataPath.of(this.extension);
    }

    // --- has* accessors ---

    public boolean hasDb() {
        return null != this.db;
    }

    public boolean hasCollection() {
        return null != this.collection;
    }

    public boolean hasEntry() {
        return null != this.entry;
    }

    public boolean hasField() {
        return null != this.field;
    }

    public boolean hasExtension() {
        return null != this.extension;
    }

    /**
     * The full field path from {@link #field()} through {@link #extension()},
     * joined with {@code .} for use in dot-notation field access (MongoDB, etc.).
     * Returns {@code null} when there is no field.
     */
    public String fieldPathStr() {
        if (null == this.field)
            return null;
        if (null == this.extension)
            return this.field;
        return this.field + "." + String.join(".", this.extension.segments());
    }

    // --- wildcard inspection ---
    //
    // The recursive wildcard '#' cascades to all descendant components.
    // The single-segment wildcard '+' only affects its own position.
    // For example, a path /mydb/# produces:
    //   dbIsWildcard() = false, but all others = true (cascade from '#').

    /**
     * True when this component is {@code #} or {@code +}.
     * Cascade from ancestor components is NOT checked here.
     */
    public boolean dbIsWildcard() {
        return isWildcard(this.db);
    }

    public boolean collectionIsWildcard() {
        return isWildcard(this.collection) || isAllWildcard(this.db);
    }

    public boolean entryIsWildcard() {
        return isWildcard(this.entry) || isAllWildcard(this.db) || isAllWildcard(this.collection);
    }

    public boolean fieldIsWildcard() {
        return isWildcard(this.field) || isAllWildcard(this.db) || isAllWildcard(this.collection) || isAllWildcard(this.entry);
    }

    public boolean extensionIsWildcard() {
        return (null != this.extension && this.extension.hasPattern())
                || isAllWildcard(this.db) || isAllWildcard(this.collection) || isAllWildcard(this.entry) || isAllWildcard(this.field);
    }

    private static boolean isWildcard(final String segment) {
        return fURI.Singleton.ALL.name().equals(segment) || fURI.Singleton.WILD_ONE.name().equals(segment);
    }

    private static boolean isAllWildcard(final String segment) {
        return fURI.Singleton.ALL.name().equals(segment);
    }

    // --- extension navigation ---

    /**
     * Navigate into each object in {@code objects} using {@code extension}
     * as the sub-path.  Type-dispatches: {@link Space} objects are read via
     * the extension's relation ({@code read(extension/)}); {@link Poly} objects via
     * {@code at(extension)}; all others via the corresponding
     * {@code rshift*} helper.  When {@code detached} is {@code true},
     * returned objects have their VID stripped.
     */
    public static Stream<Obj> navigateWithin(final Stream<Obj> objects, final fURI extension, final boolean detached) {
        if (null == extension)
            return objects;
        return objects.flatMap(o -> {
            if (o.isSpace()) {
                // the extension's relation (x/ is x => *x): each address it names, with the obj stored there as is
                return o.<Space>as().read(extension.asBranch()).stream()
                        .map(Obj::asRel)
                        .map(rel -> detached ? rel.secondDirect().vid(null) : Space.Helper.anchor(rel.secondDirect(), rel.first().uriValue()));
            } else if (o.isPoly()) {
                return o.<Poly<?, ?>>as().at(extension).stream();
            } else if (o.isRec())
                return Rec.Helper.rshiftRec(o.asRec(), extension.toUri()).stream();
            else if (o.isLst())
                return Lst.Helper.rshiftLst(o.asLst(), extension.toUri()).stream();
            else if (o.isUri())
                return Uri.Helper.rshiftUri(o.asUri(), extension.toUri()).stream();
            else if (o.isRel())
                return Rel.Helper.rshiftRel(o.asRel(), extension.toUri()).stream();
            else return Stream.empty();
        });
    }

    /** Convenience that uses this DataPath's {@link #extension}. */
    public Stream<Obj> navigateWithin(final Stream<Obj> objects, final boolean detached) {
        return navigateWithin(objects, this.extension, detached);
    }

    // =======================================================================
    // Structural-to-URI decomposition
    // =======================================================================

    /**
     * A leaf operation decomposed from a structural Rec/Lst pattern.
     * The URI targets the exact leaf position; the value is the operation
     * to apply there (a literal for SET, an instruction for ADD/MUL/etc.).
     */
    public record StructuralLeaf(fURI uri, Obj value) {}

    /**
     * Expand a structural {@link Rec} or {@link Lst} pattern into leaf-level
     * {@code (URI, value)} pairs.  Each leaf URI extends {@code base} with
     * the structural path through Rec keys and Lst indices.
     * <p>
     * Non-{@link Poly} values and {@link Inst} leaves are emitted as-is.
     * The {@code +} prefix ({@link studio.phaseshift.metatron.isa.m.mInstSet#PLUS_INST_TID})
     * wrapping a Rec/Lst is unwrapped so its fields are decomposed into
     * individual leaf operations.
     * <p>
     * <b>Example:</b>
     * <pre>{@code
     *   expandStructural(f("mongo:users/user4"),
     *     rec("[stats=>[[events=>[[score=>plus(345)]]]]]"))
     *     → [(f("mongo:users/user4/stats/0/events/0/score"), plus(345))]
     * }</pre>
     *
     * @param base the base URI to extend
     * @param obj  the structural pattern ({@link Rec} or {@link Lst})
     * @return stream of leaf URI–value pairs
     */
    public static Stream<StructuralLeaf> expandStructural(final fURI base, final Obj obj) {
        if (obj.isInst() && obj.asInst().tid().basePath().equals(PLUS_INST_TID)
                && obj.asInst().args().count() > 0) {
            // Unwrap +[rec] / +[lst] to decompose the inner structure as per-field SETs
            final Obj inner = obj.asInst().arg(0);
            if (inner.isRec() || inner.isLst())
                return expandStructural(base, inner);
            // +345 on a scalar stays as a leaf — metatron handles the computation
            return Stream.of(new StructuralLeaf(base, obj));
        }
        if (obj.isRec()) {
            return obj.asRec().elements()
                    .flatMap(rel -> {
                        final String segment = rel.first().isUri()
                                ? rel.first().uriValue().name()
                                : rel.first().toString();
                        return expandStructural(base.extend(segment), rel.second());
                    });
        }
        if (obj.isLst()) {
            final List<Obj> elems = obj.asLst().elements().toList();
            return IntStream.range(0, elems.size())
                    .mapToObj(i -> expandStructural(base.extend(String.valueOf(i)), elems.get(i)))
                    .flatMap(s -> s);
        }
        return Stream.of(new StructuralLeaf(base, obj));
    }
}
