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
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.MTronException;

/**
 * A space over a database whose collections (tables, document collections, graph labels) have types. A collection's
 * type is DECLARED (by the space's schema, or at the collection's {@code ?typeq}) or INFERRED from the records the
 * store holds. One algorithm infers them all: {@link Helper}. A space supplies only what its store knows.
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
     * WHAT A COLLECTION'S RECORDS HOLD, as the predicate of its inferred type: each field keyed by its name, required
     * when every record holds it and {@code {?}} otherwise, valued by the LCD of the types of its values; the rec's tid
     * is the records' own type. Empty when the store holds no such collection. A store folds its records with
     * {@link Helper#fields(Stream)}.
     */
    Rec fields(final String collection);

    /**
     * THE TYPES OF THE VALUES A COLLECTION HOLDS BESIDE ITS RECORDS (a document store's wrapped values), each once: the
     * collection's type is their union with its records' type (Marko, 2026-12-24). None for a store whose collections
     * hold records alone.
     */
    default Stream<Type> values(final String collection) {
        return Stream.empty();
    }

    /**
     * A WRITE'S RECORD IS ADMITTED BEFORE TYPEQ JUDGES THE WRITE (Marko, 2026-12-24: a widening is "likes -> noobj;
     * likes -> [....larger of the previous...]"): what a write asks a collection to hold, a value written at an entry or
     * the record a field write leaves, is admitted to the collection's type ({@link Helper#admit}) before typeq's guard
     * sees the write (AbstractSpace.write): the space's own type widens to hold it, and a declared type refuses what it
     * does not hold. A write that asks no collection to hold anything admits nothing.
     */
    void admit(final fURI vid, final Obj obj);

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
     * (Marko, 2026-12-06).
     * <ul>
     *   <li>A COLLECTION'S TYPE IS DECLARED AT THE COLLECTION'S OWN ADDRESS, in the space's own {@code ?typeq}: its
     *   records are the level below it, any number of them ({@code db:person?typeq} holds {@code {2}T{*}}), so
     *   {@code *db:person?typeq} reads the declaration and {@code *db:person/1?typeq} a record's type. The space's own type
     *   of a collection is named by the collection's address ({@code db:person}), no query in it (Marko, 2026-12-25: "No
     *   more ?typeq in the type uri"), which makes it a description typeq's guard judges nothing by
     *   (QCollection.typeQ); a declared type keeps its own name and typeq's guard judges every write by it.</li>
     *   <li>A FIELD IS REQUIRED WHEN EVERY RECORD HOLDS IT, counted over every record, not a sample (a SQL NULL is an
     *   absent field); a field's type is the LCD of its values' types ({@code Type.Helper.findLCD}).</li>
     *   <li>A DECLARED TYPE IS DECLARED: a type the space's schema holds for the collection, or one declared at the
     *   collection's {@code ?typeq}, is never inferred, and a write that breaks it is refused.</li>
     *   <li>A WRITE TO AN UNDECLARED COLLECTION WIDENS ITS TYPE, so the type holds every record: a new field is
     *   {@code {?}}, a field the record leaves out becomes {@code {?}}, a value of another type widens the field to
     *   the LCD, and a value that is no record joins the type's union ({@link #admit}), before typeq's guard sees the
     *   write (AbstractSpace.write).</li>
     *   <li>DISCOVERY IS LAZY: a collection is inferred when its type is first asked for, a read of its
     *   {@code ?typeq} among them; a branch read of the space's {@code ?typeq} ({@code *db:/?typeq}), or a read of a
     *   wildcard collection's, infers every collection the store holds, so it answers each one's type, keyed by its
     *   collection.</li>
     * </ul>
     * A type named by its collection's address is the space's own, a description it widens; any other name, the schema's
     * or a user's, is declared, which it never widens and typeq's guard judges every write by. An address is never one of
     * the registry's short names, so no type of the machine takes the name over, as it would a bare {@code incrq} or
     * {@code person}. The space's type is reached at its collection's {@code ?typeq}, not by its name, which reads as the
     * collection's data.
     * <p>
     * The space's {@code infer} rec switches the defaults: {@code infer=>[required=>false]} makes every field
     * {@code {?}}, {@code widen=>false} refuses a write an inferred type does not hold, and {@code discover=>eager}
     * infers every collection when the space mounts.
     */
    class Helper {

        // every read and write of a schema space asks for it (inSchema)
        private static final Obj SCHEMA_KEY = uri(SCHEMA);

        /**
         * THE ADDRESS A COLLECTION'S TYPE IS DECLARED AT: the collection's own, where the space's reads put it
         * ({@link Space.Helper#routeToSpace(Space, fURI)}), so a table of a space mounted at {@code /{bodies,laplace}/#} routed
         * {@code [/ => <>]} has its type at {@code /laplace?typeq}, not at a branch below the pattern's head.
         */
        public static fURI address(final SchemaSpace space, final String collection) {
            return Space.Helper.routeToSpace(space, f(collection));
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
            final Type schemaType = schemaType(space, collection);
            if (null != schemaType) return schemaType;
            final Type held = held(space, collection);
            if (null != held) return held;
            infer(space, collection);
            return held(space, collection);
        }

        /**
         * The declared type of a collection: the type the space's schema ({@code schema => /tp3/modern}) holds for it,
         * or a type declared at the collection's {@code ?typeq} under a name other than the collection's address; null
         * when the collection's type is the space's own.
         */
        public static Type declared(final SchemaSpace space, final String collection) {
            final Type schemaType = schemaType(space, collection);
            if (null != schemaType) return schemaType;
            final Type held = held(space, collection);
            return null == held || isOwn(space, collection, held) ? null : held;
        }

        /**
         * WHETHER A TYPE IS THE SPACE'S OWN OF A COLLECTION: named by the collection's address (Marko, 2026-12-25), which
         * the space widens as values come; a schema's type or a user's is named otherwise.
         */
        private static boolean isOwn(final SchemaSpace space, final String collection, final Type type) {
            return address(space, collection).equals(type.vid());
        }

        /**
         * The schema the space declares its collections in: the location its {@code schema} field names
         * ({@code schema => /tp3/modern}), which {@link #mount} routes at the pattern's head; null when it names none.
         */
        public static fURI schema(final SchemaSpace space) {
            final Obj schema = space.jvm().get(SCHEMA_KEY);
            return null != schema && schema.isUri() ? schema.uriValue() : null;
        }

        /**
         * WHETHER AN ADDRESS IS THE SPACE'S SCHEMA (Marko, 2026-12-24): one at or below a key its routes send to the
         * schema ({@link #mount}), {@code g:schema/person} for {@code /tp3/modern/person}. The space reads it where the
         * route puts it, not from its own store, and refuses to write it (AbstractSpace): the schema is shared, and it
         * changes at its own address.
         */
        public static boolean inSchema(final SchemaSpace space, final fURI vid) {
            final Obj schema = space.jvm().get(SCHEMA_KEY);
            if (null == schema || !schema.isUri()) return false;
            for (final Map.Entry<Uri, Obj> route : space.routes().entrySet())
                if (schema.equals(route.getValue()) && vid.hasPrefix(route.getKey().uriValue())) return true;
            return false;
        }

        /**
         * A VALUE IS ABOUT TO BE WRITTEN TO A COLLECTION, as the whole record, or value, the collection will hold. A
         * declared type refuses a value it does not hold; the space's own type widens to hold it (or, with
         * {@code widen=>false}, refuses it), a record widening the type's record type and any other value joining its
         * union; a collection's first value is its type, with what its level already holds ({@link #first}).
         */
        public static void admit(final SchemaSpace space, final String collection, final Obj value) {
            // ONE VALUE AT A TIME: the type is read, widened and declared back in one step, so neither a second writer's
            // widening nor a declaration landing in between is lost
            synchronized (space) {
                final Type type =
                        type(space, collection); // declared, else inferred from what the store holds on a miss
                if (null == type)
                    publish(space, collection, first(space, collection, value));
                else if (!isOwn(space, collection, type)) {
                    if (!value.test(type))
                        throw MTronException.of(
                                "collection %s is declared %s: %s is not one", collection, type.vid(), value);
                } else if (setting(space, WIDEN).isBool()
                        && !setting(space, WIDEN).boolValue()) {
                    if (!value.test(type))
                        throw MTronException.of("collection %s is %s: %s is not one", collection, type.vid(), value);
                } else publish(space, collection, widen(space, collection, type, value));
            }
        }

        /**
         * THE FOLD a store infers a collection with: over every record, a field is required when every record holds it,
         * and its type is the LCD of the types of its values; the rec's tid is the records' own type, when they agree.
         * <p>
         * WHAT IT ANSWERS IS A TYPE DESCRIPTION — each field keyed by its name and valued by the field's TYPE — not an
         * instance of the records' type, so the records' tid is stamped with {@link Obj#selfTID(fURI)} rather than
         * given to {@code rec(...)}: constructing the description WITH that tid made the type system test it as an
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
         * one keeps it), and with {@code infer=>[discover=>eager]} every collection the store holds is inferred now.
         * <p>
         * ITS SCHEMA IS ROUTED AT ITS PATTERN'S HEAD (Marko, 2026-12-24): {@code schema => /tp3/modern} on a space at
         * {@code g:#} adds {@code g:schema => /tp3/modern} to its routes, a key at each head of a branched pattern, so
         * {@code *g:schema/person} reads {@code /tp3/modern/person} and several spaces share one schema. A collection, or
         * a record, the store names {@code schema} at a head is the schema's from then on: under a space routed from the
         * root ({@code /fen/#} with {@code [/ => <>]}) the head {@code /fen} is a collection, and {@code /fen/schema} its
         * record named schema. The field is the space's schema: a relative schema names no place, and a route at or below
         * the key that sends it elsewhere is refused.
         */
        public static void mount(final SchemaSpace space) {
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
            if (!space.hasQ(QCollection.TYPEQ_PATTERN)) space.addQ(QCollection.typeQ());
            if (setting(space, DISCOVER).isUri()
                    && EAGER.equals(setting(space, DISCOVER).uriValue().toString()))
                types(space).forEach(type -> {});
        }

        /**
         * The type the space's schema holds for a collection, null when it names none or no type there.
         */
        private static Type schemaType(final SchemaSpace space, final String collection) {
            final fURI schema = schema(space);
            final Obj type = null == schema ? null : Machine.read(schema.extend(collection));
            return null != type && type.isType() ? type.as() : null;
        }

        /**
         * The type the space's {@code ?typeq} declares for a collection's records, the level below the collection's
         * address: the term whose run holds there, one at most, as a declaration replaces the levels it names (a term
         * that holds further down, {@code db:notes/+/+?typeq -> str::T}, says nothing of the records); null when none
         * does. It is read as the space's typeq stores it (QCollection.held), so a union is one term, the type a record
         * is judged by, where a read of the {@code ?typeq} returns its members.
         */
        private static Type held(final SchemaSpace space, final String collection) {
            return TypeHelper.below(QCollection.held(space, address(space, collection)), 1)
                    .stream()
                    .filter(term ->
                            term.isType() && cInt.ONE().within(term.tid().s()))
                    .findFirst()
                    .map(term -> Type.Helper.unit(term).<Type>as())
                    .orElse(null);
        }

        /**
         * Infer a collection the store holds, unless its type is declared or already held: its records' type, as the
         * union with the types of the values it holds beside them ({@link SchemaSpace#values}).
         */
        private static void infer(final SchemaSpace space, final String collection) {
            if (null != schemaType(space, collection) || null != held(space, collection)) return;
            final Rec fields = space.fields(collection);
            final List<Obj> values = space.values(collection).<Obj>map(type -> type).toList();
            if (!fields.isEmpty() || !values.isEmpty() || space.collections().anyMatch(collection::equals))
                publish(space, collection, own(space, collection, fields, !fields.isEmpty() || values.isEmpty(), values));
        }

        /**
         * A COLLECTION'S FIRST TYPE: of the value written and of what the collection's level holds beside it, as typeq
         * reads the level. A value parked in the flat namespace under the collection's prefix, which the write that makes
         * the collection moves in (AbstractDataPathSpace.migrateFlatToStructured), is the collection's too.
         */
        private static Type first(final SchemaSpace space, final String collection, final Obj value) {
            final List<Obj> held = Stream.concat(
                            Machine.read(address(space, collection).extend("+").asBranch()).stream()
                                    .filter(Obj::isRel)
                                    .map(entry -> entry.asRel().second()),
                            Stream.of(value))
                    .filter(each -> !each.isNoObj())
                    .toList();
            final List<Obj> records = held.stream().filter(Obj::isRec).toList();
            return own(space, collection, fields(records.stream()), !records.isEmpty(),
                    held.stream().filter(each -> !each.isRec()).<Obj>map(Obj::type).distinct().toList());
        }

        /**
         * THE SPACE'S OWN TYPE OF WHAT A COLLECTION HOLDS: its records' type, of their fields, in union with the types of
         * the values it holds beside them.
         */
        private static Type own(final SchemaSpace space, final String collection, final Rec fields,
                                final boolean records, final List<Obj> values) {
            return TypeHelper.union(Stream.concat(
                            records ? Stream.<Obj>of(recordType(space, collection, fields)) : Stream.<Obj>empty(),
                            values.stream())
                    .toList()).as();
        }

        /**
         * The value widens the space's own type: a record widens the type's record type, or is its first, and any other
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
         * A COLLECTION'S RECORD TYPE, of the fields its records hold: open, as tble's types always were, so a field yet
         * to come is admitted, and given the records' tid. A record the space reads back carries its own type's name, the
         * collection's address, which the type does not refine, so its type is then a rec.
         */
        private static Type recordType(final SchemaSpace space, final String collection, final Rec fields) {
            final boolean required = !(setting(space, REQUIRED).isBool()
                    && !setting(space, REQUIRED).boolValue());
            final Map<Obj, Obj> predicate = new LinkedHashMap<>();
            fields.jvm().forEach((key, type) -> predicate.put(required ? key : key.maybe(), type));
            predicate.put(T(URI_TID.maybe()), ALL_TYPE);
            // a rec type given the records' tid as it is: built by T from it, a records' tid that names a registered
            // type (fox::[...]) would rebase the type onto fox's own tid
            return T(REC_TID, null, isa_(rec(predicate)).tryToInst(), null)
                    .tid(address(space, collection).equals(fields.tid()) ? REC_TID : fields.tid())
                    .as();
        }

        /**
         * DECLARE THE SPACE'S OWN TYPE OF A COLLECTION ({@link #declare}), named by its address (Marko, 2026-12-25),
         * when it differs from the one held: a widening replaces it, its withdrawal and its declaration one write. The
         * name is given to a type of its own: a value's type alone ({@code int::T}) is the registry's, so the collection's
         * type is then the union of it alone.
         */
        private static void publish(final SchemaSpace space, final String collection, final Type type) {
            final Type own = (TypeHelper.isRecType(type) || type.isUnionPredicate()
                    ? type
                    : T(ALL, null, union_(List.<Obj>of(type)).tryToInst(), null))
                    .selfVID(address(space, collection))
                    .as();
            final Type held = held(space, collection);
            if (null == held || !states(held, own)) declare(space, collection, own);
        }

        /**
         * Whether two types state the same, member by member: MType.equals compares a type's name and tid alone, so a
         * type is told apart by what it states.
         */
        private static boolean states(final Type held, final Type type) {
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
         * A COLLECTION'S TYPE AS ITS {@code ?typeq} DECLARES IT: its records, the level below the collection, any number
         * of them ({@code {2}T{*}}).
         */
        public static Obj records(final Type type) {
            final Obj records = TypeHelper.span(type, cInt.of(2L, 2L));
            return records.tid(records.tid().p(cInt.MAYBESOME()));
        }

        private static Obj setting(final SchemaSpace space, final String key) {
            return space.at(uri(INFER)).orElse(rec0()).at(uri(key));
        }
    }
}
