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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.WILD_ONE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.ALL_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.isa_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.union_;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.NoObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.MTronException;

/**
 * A space over a database whose collections (tables, document collections, graph labels) have types. A collection's
 * type is DECLARED (by the space's schema, or at the collection's {@code ?typeq}) or INFERRED from what the store
 * states of it ({@link #fields}). One algorithm infers them: {@link Helper}. A space supplies only what its store knows,
 * and no store reads its records for a type (Marko, 2026-12-26: "In no universe is it okay to do a linear scan of the
 * database to derive types"): a graph, a document and a vector store state nothing, so they infer nothing, and a table
 * space states its tables' columns as its catalog has them, which is its schema when it names none of its own.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface SchemaSpace extends Space {

    /**
     * THE COLLECTIONS THE STORE HOLDS, named as the store names them, read from the store: a collection created past
     * the space is one of them.
     */
    Stream<String> collections();

    /**
     * WHAT A COLLECTION'S RECORDS HOLD, AS THE STORE STATES IT, as the predicate of its inferred type: each field keyed
     * by its name, required or {@code {?}}, valued by its type; the rec's tid is the records' own type. No record is
     * read: a table's fields are its columns, a NOT NULL column required, as its catalog states them. Empty when the
     * store holds no such collection, or states nothing of it.
     */
    Rec fields(final String collection);

    /**
     * WHETHER THE SPACE'S SCHEMA IS DECLARED WHEN IT MOUNTS (Marko, 2026-12-25: from() typing without access): a schema
     * the user files is, each of its types at its collection's {@code ?typeq} ({@link Helper#mount}). A schema the store
     * states for itself, a database's catalog, is read when a collection is, as the store's discovery is lazy, and the
     * space declares what it reads; a mount reads none of it.
     */
    default boolean declaresSchemaOnMount() {
        return true;
    }


    /**
     * WHETHER A READ OF A COLLECTION'S ADDRESS ANSWERS ITS RECORDS, one by one, as a graph's label answers its elements
     * (Marko, 2026-12-23), so the type at the collection is its records' ({@code {2}T{*}} one level down) and a read of
     * it is typed with none of them read (Marko, 2026-12-25: from() typing without access). A store whose collection
     * reads as one rec of its rows, or as its uri, answers no.
     */
    default boolean readsRecords() {
        return false;
    }

    /**
     * WHETHER THE SCHEMA'S TYPE FOR A KEY DESCRIBES THE COLLECTION, declared under the collection's own address so it type
     * checks no write ({@link Helper#mount}), rather than constraining it: no key does but where a space says otherwise,
     * as a graph's V and E do (Marko, 2026-12-26: "For now, no. When <{person,software}>::T is supported, yes").
     */
    default boolean describes(final String key) {
        return false;
    }

    /**
     * WHERE THE SCHEMA NAMES THE TYPE OF A COLLECTION'S RECORDS: the schema's own key, a table's row type at the table's
     * name, but for a store whose ids resolve to a record of the label they carry, that record's type: a graph's vertex
     * reads as its properties, {@code person/prop} (Marko, 2026-12-27).
     */
    default fURI recordType(final fURI schema, final String collection) {
        return schema.extend(collection);
    }

    /**
     * The type of a collection — declared, or inferred — for a collection-level read of types, each at its collection's
     * address; a wildcard collection is read as the type of every collection. A collection's own address is read as its
     * data, its type at its {@code ?typeq}: a table's rows, a document collection's documents, a vector collection's
     * vectors, and a graph label's elements (Marko, 2026-12-23).
     */
    default Iterator<IdObj> resolveCollectionSchema(final String collectionName) {
        final boolean wildcard =
                ALL.name().equals(collectionName) || WILD_ONE.name().equals(collectionName);
        return (wildcard ? this.collections() : Stream.of(collectionName))
                .flatMap(collection -> Stream.ofNullable(Helper.type(this, collection))
                        .map(type -> IdObj.of(Helper.address(this, collection), type)))
                .iterator();
    }

    /**
     * ONE SCHEMA-INFERENCE ALGORITHM FOR EVERY DATABASE SPACE (Marko, 2026-11-16), ITS TYPES HELD IN {@code ?typeq}
     * (Marko, 2026-12-06). A store that reads no record for it ({@link SchemaSpace#fields} empty: a graph, a document and
     * a vector store) infers nothing, its types declared alone.
     * <ul>
     *   <li>A COLLECTION'S TYPE IS DECLARED AT THE COLLECTION'S OWN ADDRESS, in the space's own {@code ?typeq}: its
     *   records are the level below it, any number of them ({@code db:person?typeq} holds {@code {2}T{*}}), so
     *   {@code *db:person?typeq} reads the declaration and {@code *db:person/1?typeq} a record's type. An inferred type is
     *   named by the collection's address ({@code db:person}), no query in it (Marko, 2026-12-25: "No more ?typeq in the
     *   type uri"), which makes it a description typeq's guard judges nothing by (QCollection.typeQ); a type declared
     *   there keeps its own name, and typeq's guard judges every write by it.</li>
     *   <li>A FIELD IS REQUIRED AS THE STORE STATES IT, no record read: a table's NOT NULL column ({@link
     *   SchemaSpace#fields}); the first record written to a collection the store states nothing of has its own fields
     *   required.</li>
     *   <li>A DECLARED TYPE IS DECLARED: a type the space's schema holds for the collection, or one declared at the
     *   collection's {@code ?typeq}, is never inferred, and typeq's guard type checks every write by it, the schema's
     *   declared at its key's {@code ?typeq} when the space mounts ({@link #mount}).</li>
     *   <li>A WRITE TO AN UNDECLARED COLLECTION WIDENS ITS TYPE, so the type holds every record: a new field is
     *   {@code {?}}, a field the record leaves out becomes {@code {?}}, a value of another type widens the field to
     *   the LCD, and a value that is no record joins the type's union ({@link #admit}, by the space's writer); with
     *   {@code auto_def => false} ({@link #autoDef}) a value no type holds is a type error instead.</li>
     *   <li>DISCOVERY IS LAZY: a collection is inferred when its type is first asked for, a read of its
     *   {@code ?typeq} among them; a branch read of the space's {@code ?typeq} ({@code *db:/?typeq}), or a read of a
     *   wildcard collection's, infers every collection the store holds, so it answers each one's type, keyed by its
     *   collection.</li>
     * </ul>
     * A type named by its collection's address is the collection's inferred type, a description the space widens; any
     * other name, the schema's or a user's, is declared, which it never widens. An address is never one of the registry's
     * short names, so no type of the machine takes the name over, as it would a bare {@code incrq} or {@code person}. The
     * inferred type is reached at its collection's {@code ?typeq}, not by its name, which reads as the collection's data,
     * so no record carries it as its tid: a record copied elsewhere would be read by reading the collection.
     * <p>
     * THE SPACE'S SCHEMA IS A REC OF ITS KNOBS (Marko, 2027-01-01): {@code schema => [location => /tp3/modern,
     * auto_def => true]}, the instruction set of its types at {@code location} ({@link #schema}) and whether a write
     * defines the types it lacks ({@link #autoDef}). A field is made optional in the schema's type, never by the space.
     */
    class Helper {

        // every read and write of a schema space asks for it (inSchema)
        private static final Obj SCHEMA_KEY = uri(SCHEMA);
        private static final Obj LOCATION_KEY = uri(LOCATION);
        private static final Obj AUTO_DEF_KEY = uri(AUTO_DEF);

        /**
         * THE ADDRESS A COLLECTION'S TYPE IS DECLARED AT: the collection's own, where the space's reads put it
         * ({@link Space.Helper#routeToSpace(Space, fURI)}), so a table of a space mounted at {@code /{bodies,laplace}/#} routed
         * {@code [/ => <>]} has its type at {@code /laplace?typeq}, not at a branch below the pattern's head. The name is one
         * segment, as the store names it: read as a uri, a namespaced label ({@code modern:knows}) was a scheme and a path.
         */
        public static fURI address(final SchemaSpace space, final String collection) {
            return Space.Helper.routeToSpace(space, f().extend(collection));
        }

        /**
         * The type of every collection the store holds.
         */
        public static Stream<Type> types(final SchemaSpace space) {
            return space.collections()
                    .map(collection -> type(space, collection))
                    .filter(Objects::nonNull)
                    .distinct();
        }

        /**
         * The type of a collection: its declared type, else its inferred one (inferred now if the store holds the
         * collection and nothing has asked for its type yet); null when the space knows no such collection.
         */
        public static Type type(final SchemaSpace space, final String collection) {
            // A SCHEMA THAT DESCRIBES A COLLECTION (a table space's catalog) yields to a type of the user's own declared at
            // the collection's ?typeq, which constrains it; it describes the rest
            if (space.describes(collection)) {
                final Type own = declared(space, collection);
                if (null != own) return own;
            }
            final Type schemaType = schemaType(space, collection);
            if (null != schemaType) return schemaType;
            final Type held = held(space, collection);
            if (null != held) return held;
            infer(space, collection);
            return held(space, collection);
        }

        /**
         * The declared type of a collection: the type the space's schema ({@code schema => [location => /tp3/modern]})
         * holds for it,
         * or a type declared at the collection's {@code ?typeq} under a name other than the collection's address; null
         * when the collection's type is inferred. It infers nothing.
         */
        public static Type declared(final SchemaSpace space, final String collection) {
            // a schema that describes the collection declares nothing of it: a type of the user's own declared at its
            // ?typeq is its declaration, and a row a plan reads is the row a read with no plan reads
            final Type schemaType = space.describes(collection) ? null : schemaType(space, collection);
            if (null != schemaType) return schemaType;
            final Type held = held(space, collection);
            return null == held || isInferred(space, collection, held) ? null : held;
        }

        /**
         * WHETHER A TYPE IS A COLLECTION'S INFERRED TYPE: named by the collection's address (Marko, 2026-12-25), which the
         * space widens as values come; a schema's type or a user's is named otherwise.
         */
        private static boolean isInferred(final SchemaSpace space, final String collection, final Type type) {
            return address(space, collection).equals(type.vid());
        }

        /**
         * The schema the space declares its collections in: the location its schema rec names
         * ({@code schema => [location => /tp3/modern]}, Marko, 2027-01-01: "a schema key pointing to a rec of such
         * configs"), which {@link #mount} routes at the pattern's head; null when it names none.
         */
        public static fURI schema(final SchemaSpace space) {
            final Obj location = location(space);
            return null != location && location.isUri() ? location.uriValue() : null;
        }

        /** The {@code location} of the space's schema rec, as it holds it, null for none: read on every read and write. */
        private static Obj location(final SchemaSpace space) {
            final Obj schema = space.jvm().get(SCHEMA_KEY);
            return null != schema && schema.isRec() ? schema.asRec().jvm().get(LOCATION_KEY) : null;
        }

        /**
         * WHETHER AN ADDRESS IS THE SPACE'S SCHEMA (Marko, 2026-12-24): one at or below a key its routes send to the
         * schema ({@link #mount}), {@code g:schema/person} for {@code /tp3/modern/person}. The space reads it where the
         * route puts it, not from its own store, and refuses to write it (AbstractSpace): the schema is shared, and it
         * changes at its own address.
         */
        public static boolean inSchema(final SchemaSpace space, final fURI vid) {
            final Obj location = location(space);
            if (null == location || !location.isUri()) return false;
            for (final Map.Entry<Uri, Obj> route : space.routes().entrySet())
                if (location.equals(route.getValue()) && vid.hasPrefix(route.getKey().uriValue())) return true;
            return false;
        }

        /**
         * A VALUE IS ABOUT TO BE WRITTEN TO A COLLECTION, as the whole record, or value, the collection will hold: the
         * space's writer asks, once the write has passed the space's q-procs and before it stores the value, so a write
         * refused anywhere on the way declares nothing. A declared type is typeq's to type check, the schema's declared
         * when the space mounts ({@link #mount}); the inferred type widens to hold the value, a record widening the type's
         * record type and any other value joining its union, and a collection's first value is its type; with
         * {@code auto_def => false} ({@link #autoDef}) a value no type holds is refused.
         */
        public static void admit(final SchemaSpace space, final String collection, final Obj value) {
            // A SCHEMA THAT DESCRIBES THE COLLECTION, a database's catalog, widens nothing: the store checks what it holds,
            // and a write that alters the collection alters the catalog, so its type is not read on a write's behalf
            if (space.describes(collection))
                return;
            // ONE VALUE AT A TIME: the type is read, widened and declared back under the space's monitor, so two writers'
            // widenings are never lost to each other. A ?typeq declaration takes typeq's own monitor, not this one: one
            // arrival between the read and the declaration back is replaced, as a later declaration replaces an earlier
            synchronized (space) {
                final Type type =
                        type(space, collection); // declared, else inferred from what the store holds on a miss
                if (null == type) {
                    if (!autoDef(space))
                        throw undefined(space, collection, value);
                    publish(space, collection, value.isRec()
                            ? recordType(space, collection, fields(Stream.of(value)))
                            : value.type());
                } else if (isInferred(space, collection, type)) {
                    if (autoDef(space))
                        publish(space, collection, widen(space, collection, type, value));
                    else if (!value.test(type))
                        throw MTronException.of("collection %s is %s: %s is not one", collection, type.vid(), value);
                }
            }
        }

        // the locks a schema's definitions take, by its location (lock)
        private static final Map<fURI, Object> DEFINING = new ConcurrentHashMap<>();

        /**
         * THE LOCK A SCHEMA'S DEFINITIONS TAKE (auto_def), by its location: the spaces that name a schema share it, so a
         * definition reads what the schema holds and writes back into it one at a time, the sums it extends lost to no
         * other, as {@link #admit} widens one value at a time.
         */
        public static Object lock(final SchemaSpace space) {
            return DEFINING.computeIfAbsent(schema(space), location -> new Object());
        }

        /**
         * WHETHER A WRITE DEFINES THE TYPES THE SCHEMA LACKS (Marko, 2027-01-01: auto_def, "add new type on first write",
         * which "will subsume the widen parameterization"): a collection the schema declares no type for has one added on
         * its first write, and an inferred type widens to hold what is written; with {@code auto_def => false} such a
         * write is a type error against the schema ({@link #undefined}). True unless the space's schema rec says false.
         */
        public static boolean autoDef(final SchemaSpace space) {
            final Obj schema = space.jvm().get(SCHEMA_KEY);
            final Obj autoDef = null != schema && schema.isRec() ? schema.asRec().jvm().get(AUTO_DEF_KEY) : null;
            return null == autoDef || !autoDef.isBool() || autoDef.boolValue();
        }

        /**
         * A WRITE THE SCHEMA HAS NO TYPE FOR, with {@code auto_def => false}: a type error against the schema, the write
         * (what is written, or the instruction that writes it) refused.
         */
        public static MTronException undefined(final SchemaSpace space, final String collection, final Obj write) {
            return MTronException.of("%s is no type of the schema %s, which defines none on a write (auto_def => false): %s is refused",
                    collection, schema(space), write);
        }

        /**
         * THE FOLD a store infers a collection with: over every record, a field is required when every record holds it,
         * and its type is the LCD of the types of its values; the rec's tid is the records' own type, when they agree.
         * <p>
         * WHAT IT ANSWERS IS A TYPE DESCRIPTION — each field keyed by its name and valued by the field's TYPE — not an
         * instance of the records' type, so the records' tid names it through {@link Obj#selfTID(fURI)}, never
         * through {@code rec(...)}: constructing the description WITH that tid made the type system test it as an
         * INSTANCE, so a typed record (an {@code ai::T} ledger row, whose type carries a predicate) ran its predicate
         * against the field types and refused the very first write to the collection. A serializer strips a tid it
         * cannot reconstruct on write and applies it with {@code selfTID} on read, for the same reason.
         */
        public static Rec fields(final Stream<? extends Obj> records) {
            final Map<Obj, Set<Type>> types = new LinkedHashMap<>();
            final Map<Obj, Long> present = new HashMap<>();
            final Set<fURI> tids = new HashSet<>();
            final long[] count = {0L};
            records.forEach(record -> {
                count[0]++;
                tids.add(record.tid());
                record.<Rec>as().jvm().forEach((key, value) -> {
                    if (value.isNoObj() || value.isNone()) return;
                    types.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(value.type());
                    present.merge(key, 1L, Long::sum);
                });
            });
            final Map<Obj, Obj> fields = new LinkedHashMap<>();
            types.forEach((key, valueTypes) -> fields.put(
                    present.get(key) == count[0] ? key : key.maybe(),
                    Type.Helper.findLCD(new ArrayList<>(valueTypes))));
            return rec(fields, REC_TID, null)
                    .selfTID(1 == tids.size() ? tids.iterator().next() : REC_TID)
                    .asRec();
        }

        /**
         * The space has mounted: its own {@code ?typeq} holds its collections' types from now on (a space that declares
         * one keeps it), each type its schema holds declared there. A collection is typed when its type is first asked
         * for: connecting the schema's instruction set is its discovery (Marko, 2027-01-01), and how the set fills itself,
         * a database's catalog read table by table, is the set's own.
         * <p>
         * ITS SCHEMA IS ROUTED AT ITS PATTERN'S HEAD (Marko, 2026-12-24): {@code schema => [location => /tp3/modern]} on a
         * space at {@code g:#} adds {@code g:schema => /tp3/modern} to its routes, a key at each head of a branched pattern, so
         * {@code *g:schema/person} reads {@code /tp3/modern/person} and several spaces share one schema. A collection, or
         * a record, the store names {@code schema} at a head is the schema's from then on: under a space routed from the
         * root ({@code /fen/#} with {@code [/ => <>]}) the head {@code /fen} is a collection, and {@code /fen/schema} its
         * record named schema. The field is the space's schema: a relative schema names no place, and a route at or below
         * the key that sends it elsewhere is refused.
         */
        public static void mount(final SchemaSpace space) {
            // a schema field that is no rec names nothing: refused, where a read of it would take it as no schema
            final Obj field = space.jvm().get(SCHEMA_KEY);
            if (null != field && !field.isNoObj() && !field.isRec())
                throw MTronException.of("%s names its schema %s: a schema is a rec of its knobs, schema => [location => %s]",
                        space.vid(), field, field);
            final fURI schema = schema(space);
            if (null != schema) {
                if (schema.isRelative() && !schema.hasScheme() && !schema.hasHost())
                    throw MTronException.of("%s names the relative schema %s: a schema is named by where it is", space.vid(), schema);
                final Map<Obj, Obj> routes = new LinkedHashMap<>(space.at(ROUTE).orElse(rec0()).asRec().jvm());
                (space.pattern().hasBranches() ? space.pattern().branches() : Stream.of(space.pattern()))
                        .map(term -> Space.Helper.head(term).extend(SCHEMA))
                        .forEach(key -> {
                            routes.forEach((routed, to) -> {
                                if (routed.isUri() && routed.uriValue().hasPrefix(key)
                                        && !(routed.uriValue().equals(key) && uri(schema).equals(to)))
                                    throw MTronException.of("%s routes %s to %s, not to its schema %s", space.vid(), routed, to, schema);
                            });
                            routes.put(uri(key), uri(schema));
                        });
                space.at(uri(ROUTE), rec(routes), MUTABLE);
            }
            if (!space.hasQ(QCollection.TYPEQ_PATTERN))
                space.addQ(QCollection.typeQ());
            // ITS SCHEMA IS DECLARED WHEN IT MOUNTS (Marko, 2026-12-25: from() typing without access): each type the
            // schema holds, at the key it is held under, so the writes after it are type checked by the schema. A
            // declaration reads no data (Marko, 2026-12-26): the schema is read, never the collections it declares
            if (null != schema && space.declaresSchemaOnMount()) {
                final List<Rel> entries = Machine.read(schema.extend("+").asBranch()).stream()
                        .filter(Obj::isRel)
                        .map(Obj::asRel)
                        .filter(entry -> entry.second().isType())
                        .toList();
                if (entries.isEmpty())
                    space.logger().warn("schema %s holds no type for %s to declare", schema, space.vid());
                entries.forEach(entry -> declareSchemaType(space, entry.first().uriValue().toString(), entry.second()));
            }
        }

        /**
         * A KEY'S TYPE AS THE SCHEMA HOLDS IT, DECLARED AT THE KEY'S {@code ?typeq} ({@link #mount}): the schema's record
         * type for the key ({@link SchemaSpace#recordType}, the one held at the key when the record type is the key's
         * own), a description under the key's address where the space describes the key.
         */
        public static void declareSchemaType(final SchemaSpace space, final String key) {
            declareSchemaType(space, key, NoObj.noobj());
        }

        /**
         * A key's type as the schema holds it, declared at the key's {@code ?typeq} ({@link #declareSchemaType(SchemaSpace,
         * String)}), the type already read at the key given ({@code held}), as the mount lists them.
         */
        public static void declareSchemaType(final SchemaSpace space, final String key, final Obj held) {
            final fURI schema = schema(space);
            final fURI records = space.recordType(schema, key);
            final Obj read = records.equals(schema.extend(key)) && held.isType() ? held : Machine.read(records);
            if (!read.isType())
                throw MTronException.of("schema %s names no type at %s for %s", schema, records, key);
            final Type type = read.asType();
            declare(space, key, space.describes(key) ? type.vid(address(space, key)).asType() : type);
        }

        /**
         * A TYPE A WRITE DEFINES IN THE SCHEMA (Marko, 2027-01-01: auto_def, "add new type on first write"): written to
         * the schema's location at its key there, through the machine, as any type is declared (an instruction set's
         * table holds it, and the type graph resolves its name again).
         */
        public static void define(final SchemaSpace space, final fURI at, final Type type) {
            final Obj written = Machine.write(at, type);
            if (written.isFail())
                throw MTronException.of("the schema %s can not define %s: %s", schema(space), at, written);
        }

        /**
         * THE RECORD TYPE A FIRST WRITE STATES (auto_def, Marko, 2027-01-01): each field the record holds, typed by its
         * value and optional, {@code {?}}, as the schema's owner makes a field required in the schema's type; a rec for a
         * record of no fields. The type is named by a copy ({@code vid}), never by resolving its name: a vertex label's
         * record type is named below the label's own type, where the name reads as a field of the type held above it.
         */
        public static Type firstRecordType(final Rec record, final fURI at) {
            final Map<Obj, Obj> predicate = new LinkedHashMap<>();
            fields(Stream.of(record)).jvm().forEach((key, type) -> predicate.put(key.maybe(), type));
            return T(REC_TID, null, predicate.isEmpty() ? null : isa_(rec(predicate)).tryToInst(), null).vid(at).asType();
        }

        /**
         * A SUM OF THE SCHEMA'S TYPES WITH A TERM MORE (auto_def): the sum at {@code at} (a graph's E, its V/prop)
         * defined again as its terms and the new one, as the schema writes a sum, a branched name
         * ({@code </tp3/modern/{knows,created}>::T@/tp3/modern/E}), its held form given the longer name, not rebuilt
         * (a declaration at a name that holds another is refused as a redefinition); a sum the schema did not hold, or
         * held as a union, is the union of its terms.
         */
        public static void extend(final SchemaSpace space, final fURI at, final fURI term) {
            final Obj held = Machine.read(at);
            final boolean sum = held.isType() && (held.asType().isUnionPredicate() || held.tid().hasBranches());
            final List<fURI> terms = new ArrayList<>();
            if (sum)
                held.asType().getUnionPredicate().forEach(member -> terms.add(member.vid()));
            if (terms.contains(term))
                return;
            terms.add(term);
            final fURI named = fURI.Helper.sum(terms.stream());
            define(space, at, sum && !held.asType().isUnionPredicate() && named.hasBranches()
                    ? held.asType().clone(held.asType().jvm(), named, at).asType()
                    : T(ALL, null, union_(terms.stream().map(member -> (Obj) T(member)).toList()).tryToInst(), null).vid(at).asType());
        }

        /**
         * The type the space's schema holds for a collection, null when it names none or no type there.
         */
        private static Type schemaType(final SchemaSpace space, final String collection) {
            final fURI schema = schema(space);
            final Obj type = null == schema ? null : Machine.read(space.recordType(schema, collection));
            return null != type && type.isType() ? type.as() : null;
        }

        /**
         * The type the space's {@code ?typeq} declares for a collection's records, the level below the collection's
         * address: the term whose run holds there, one at most, as a declaration replaces the levels it names (a term
         * that holds further down, {@code db:notes/+/+?typeq -> str::T}, says nothing of the records); null when none
         * does. It is read as the space's typeq stores it (QCollection.held), so a union is one term, the type a record
         * is judged by, where a read of the {@code ?typeq} returns its members.
         */
        public static Type held(final SchemaSpace space, final String collection) {
            return TypeHelper.below(QCollection.held(space, address(space, collection)), 1)
                    .stream()
                    .filter(term ->
                            term.isType() && cInt.ONE().within(term.tid().s()))
                    .findFirst()
                    .map(term -> Type.Helper.unit(term).<Type>as())
                    .orElse(null);
        }

        /**
         * Infer a collection the store holds, unless its type is declared or already held: its records' type, from the
         * fields the store reads. A store that derives no type from its data (Marko, 2026-12-26: "In no universe is it
         * okay to do a linear scan of the database to derive types") reads none, so a collection it lists is declared
         * nothing.
         */
        private static void infer(final SchemaSpace space, final String collection) {
            if (null != schemaType(space, collection) || null != held(space, collection)) return;
            final Rec fields = space.fields(collection);
            if (!fields.isEmpty())
                publish(space, collection, recordType(space, collection, fields));
        }

        /**
         * The value widens the inferred type: a record widens the type's record type, or is its first, and any other
         * value the type does not hold joins its union.
         */
        private static Type widen(final SchemaSpace space, final String collection, final Type type, final Obj value) {
            final List<Obj> members = new ArrayList<>(type.getUnionPredicate());
            if (value.isRec()) {
                final int records = IntStream.range(0, members.size())
                        .filter(member -> TypeHelper.isRecType(members.get(member).asType()))
                        .findFirst()
                        .orElse(-1);
                final Type widened = recordType(space, collection, -1 == records
                        ? fields(Stream.of(value))
                        : widen(members.get(records).asType(), value.asRec()));
                if (-1 == records) members.add(widened);
                else members.set(records, widened);
            } else if (members.stream().noneMatch(member -> value.test(member.asType())))
                members.add(value.type());
            return TypeHelper.union(members).as();
        }

        /**
         * The record widens a record type's fields: a field it holds widens to the LCD of the field's type and its
         * value's, a field it leaves out becomes {@code {?}}, and a field the type lacks is added as {@code {?}}.
         */
        private static Rec widen(final Type type, final Rec record) {
            final Map<String, Obj> values = new LinkedHashMap<>();
            record.jvm().forEach((key, value) -> {
                if (key.isUri() && !value.isNoObj() && !value.isNone())
                    values.put(key.uriValue().name(), value);
            });
            final Map<Obj, Obj> fields = new LinkedHashMap<>();
            Objects.requireNonNullElse(type.isPredicateObj(), rec0())
                    .asRec()
                    .jvm()
                    .forEach((key, fieldType) -> {
                        if (!key.isUri()) // the open entry: publish states it again
                        return;
                        final Obj value = values.remove(key.uriValue().name());
                        fields.put(
                                null == value ? key.maybe() : key,
                                null == value || !fieldType.isType()
                                        ? fieldType
                                        : Type.Helper.findLCD(List.of(fieldType.asType(), value.type())));
                    });
            values.forEach((name, value) -> fields.put(uri(name).maybe(), value.type()));
            // a type description, not an instance of the records' type — the tid names it (see fields(Stream))
            return rec(fields, REC_TID, null)
                    .selfTID(type.tid().equals(record.tid()) ? type.tid() : REC_TID)
                    .asRec();
        }

        /**
         * A COLLECTION'S RECORD TYPE, of the fields its records hold, each required as they state it (a field is made
         * optional in the schema's type, Marko, 2027-01-01, never by the space): open, as tble's types always were, so a
         * field yet to come is admitted, and given the records' tid. A record that carries the collection's address as its
         * tid (one written so by hand) is no refinement of the type named by it, so its type is then a rec.
         */
        private static Type recordType(final SchemaSpace space, final String collection, final Rec fields) {
            final Map<Obj, Obj> predicate = new LinkedHashMap<>(fields.jvm());
            predicate.put(T(URI_TID.maybe()), ALL_TYPE);
            // a rec type given the records' tid as it is: built by T from it, a records' tid that names a registered
            // type (fox::[...]) would rebase the type onto fox's own tid
            return T(REC_TID, null, isa_(rec(predicate)).tryToInst(), null)
                    .tid(address(space, collection).equals(fields.tid()) ? REC_TID : fields.tid())
                    .as();
        }

        /**
         * DECLARE A COLLECTION'S INFERRED TYPE ({@link #declare}), named by its address (Marko, 2026-12-25), when it
         * differs from the one held: a widening replaces it, its withdrawal and its declaration one write. The name is
         * given to a copy ({@code vid}): a type a value carries may be the registry's own ({@code person::[...]}'s), which
         * a name set in place would rename for every reader. A value's type alone ({@code int::T}) is no collection's type,
         * so the collection's type is then the union of it alone.
         */
        private static void publish(final SchemaSpace space, final String collection, final Type type) {
            final Type inferred = (TypeHelper.isRecType(type) || type.isUnionPredicate()
                    ? type
                    : T(ALL, null, union_(List.<Obj>of(type)).tryToInst(), null))
                    .vid(address(space, collection))
                    .as();
            final Type held = held(space, collection);
            if (null == held || !states(held, inferred)) declare(space, collection, inferred);
        }

        /**
         * Whether two types state the same, member by member: MType.equals compares a type's name and tid alone, so a
         * type is told apart by what it states.
         */
        public static boolean states(final Type held, final Type type) {
            final List<Type> was = held.getUnionPredicate();
            final List<Type> is = type.getUnionPredicate();
            return Objects.equals(held.vid(), type.vid())
                    && was.size() == is.size()
                    && IntStream.range(0, was.size()).allMatch(member ->
                    was.get(member).tid().equals(is.get(member).tid())
                            && Objects.equals(was.get(member).isPredicateObj(), is.get(member).isPredicateObj()));
        }

        /**
         * DECLARE A COLLECTION'S TYPE at its {@code ?typeq}: its records, the level below the collection, any number of
         * them ({@code {2}T{*}}). The space's own q-procs take it (QProc.Layer), and {@link #held} reads it back: a
         * space that places its data elsewhere keeps its collections' types itself.
         */
        public static void declare(final SchemaSpace space, final String collection, final Type type) {
            final Obj declared = QProc.Layer.write(
                    space, address(space, collection).addQ(QCollection.TYPEQ), records(type), NoObj::noobj);
            if (declared.isFail())
                throw MTronException.of("collection %s can not be declared %s: %s", collection, type, declared);
        }

        /**
         * WITHDRAW A COLLECTION'S TYPE from its {@code ?typeq} ({@link #declare}), as a collection the store no longer
         * holds declares nothing: the noobj write the typeq takes as a withdrawal.
         */
        public static void withdraw(final SchemaSpace space, final String collection) {
            final Obj withdrawn = QProc.Layer.write(
                    space, address(space, collection).addQ(QCollection.TYPEQ), NoObj.noobj(), NoObj::noobj);
            if (withdrawn.isFail())
                throw MTronException.of("collection %s's type can not be withdrawn: %s", collection, withdrawn);
        }

        /**
         * A COLLECTION'S TYPE AS ITS {@code ?typeq} DECLARES IT: its records, the level below the collection, any number
         * of them ({@code {2}T{*}}).
         */
        public static Obj records(final Type type) {
            final Obj records = TypeHelper.span(type, cInt.of(2L, 2L));
            return records.tid(records.tid().p(cInt.MAYBESOME()));
        }
    }
}
