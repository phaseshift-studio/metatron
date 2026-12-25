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

package studio.phaseshift.metatron.isa.m.db.dcmnt.space;

import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.UpdateOptions;
import org.bson.*;
import org.bson.types.ObjectId;
import org.javatuples.Pair;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractDataPathSpace;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.db.dcmnt.schema.storage.ObjBSONSerializer;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MObjFactory;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet.COLLECTION_TID;
import static studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet.DCMNT_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * dcmntSpace - A document database connector for Metatron supporting MongoDB-compatible databases
 *
 * <p>Provides access to MongoDB-compatible document databases through Metatron's unified type system.
 * Compatible with:
 * <ul>
 *   <li>MongoDB (Community or Enterprise)</li>
 *   <li>DocumentDB (MIT licensed, PostgreSQL-based, open source)</li>
 *   <li>Amazon DocumentDB (MongoDB-compatible)</li>
 *   <li>Azure Cosmos DB for MongoDB</li>
 *   <li>Any database implementing the MongoDB wire protocol</li>
 * </ul>
 *
 * <p>Features:
 * <ul>
 *   <li>CRUD operations on documents</li>
 *   <li>Automatic collection discovery</li>
 *   <li>Lazy reference resolution (DBRef and manual references)</li>
 *   <li>Schema inference and type generation</li>
 *   <li>Cross-database references via fURIs</li>
 * </ul>
 *
 * <h2>Configuration</h2>
 * <pre>{@code
 * dcmntSpace space = dcmntSpace.of(
 *     rec(
 *         uri(PATTERN), uri("mongo:#"),
 *         uri(HOST), uri("mongodb://localhost:27017/mydb"),
 *         uri(ROUTE), rec(uri("mongo:"), uri("/mongo/"))
 *     ).jvm(),
 *     f("~::mem/space/mongo")
 * );
 * // A collection's type is at its ?typeq (mongo:users?typeq): declared, or inferred from its documents
 * // when it is first read (SchemaSpace.Helper).
 * }</pre>
 *
 * <h2>Document Access</h2>
 * <pre>{@code
 * // Read a document by ID
 * Obj user = space.read(f("mongo:users/507f1f77bcf86cd799439011"));
 * // Returns: [name=>'John', email=>'john@example.com'] (the _id is in the read's address, not the document)
 *
 * // Access with lazy reference resolution
 * Obj order = space.read(f("mongo:orders/123"));
 * // Returns: [customerId=>!*mongo:customers/456, items=>[...]]
 *
 * // Traverse reference
 * Obj customer = order.asRec().at(uri("customerId"));
 * // Resolves to: [name=>'Acme Corp', ...]
 * }</pre>
 *
 * <h2>Schema Access</h2>
 * <pre>{@code
 * // Access schema information
 * Obj schema = space.read(f("mongo:schema/mydb"));
 * // Returns: [pattern=>mongo:schema/mydb/#, collections=>[...], references=>[...]]
 * }</pre>
 *
 * <h2>Type Mapping</h2>
 * <ul>
 *   <li>ObjectId → uri (enables cross-database references)</li>
 *   <li>Document → rec (nested records)</li>
 *   <li>Array → lst</li>
 *   <li>String → str, Number → int/real, Boolean → bool</li>
 *   <li>DBRef → auto_from (lazy reference resolution)</li>
 * </ul>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class dcmntSpace extends AbstractDataPathSpace<MongoClient> implements SchemaSpace {
    private static final String NATIVE_CONNACK = "native/connack";
    /**
     * WHAT {@link #mql} ANSWERS ARE VALUES, AS {@code *} ANSWERS THEM (Marko, 2026-12-05: a query is "not a @ or * query
     * of the database ... like values *", kept a switch so it is "easy to switch it back"): each document a query matches
     * is detached ({@link Space.Helper#detach}), so a walk into one answers a value, a derivation of one writes nothing
     * back, and the document's {@code _id}, the name of its vid, is not answered. False answers each document at its
     * address, as {@code @} does, and a walk into one is anchored there (dcmntSpaceTest's mql rows then answer anchored
     * values: 'main_stage'@mongo:arenas/1/name).
     */
    public static final boolean MQL_DETACHES = true;
    public static final String ID_FIELD = "_id";
    /**
     * Pre-compiled 24-char hex ObjectId pattern, shared across serializer and rewrite helpers.
     */
    public static final Pattern OBJECT_ID_REGEX = Pattern.compile("[0-9a-fA-F]{24}");
    /**
     * Internal field used to wrap non-Rec values (Lst, primitives) in a BSON document.
     */
    public static final String MTRON_VALUE_FIELD = "__mtron_v";
    /**
     * The stored fields no read of a document answers: {@link #processDocument} strips the {@code _id} and unwraps a
     * value stored under {@code __mtron_v}, and the serializer's readRec takes the nominal tid from {@code __mtron_tid}.
     * A native plan that filtered or summed one of them off the documents answered what the walk cannot see, so
     * dcmntInstSet's plans decline them there. A path that names one reads it as stored (the projected field read).
     */
    public static final Set<String> HIDDEN_FIELDS = Set.of(ID_FIELD, MTRON_VALUE_FIELD, ObjBSONSerializer.MTRON_TID_FIELD);
    /**
     * Reserved collection name for the flat key-value address space, mirroring
     * tbleSpace's {@code kv_store} table.  URIs whose first segment is this name
     * are stored as {@code {_id: <full relative path>, __mtron_v: <any Obj>}}
     * rather than decomposed into collection/document/field.  Excluded from
     * schema discovery so it never becomes a schema type.
     */
    public static final String KV_STORE = "kv_store";

    protected MongoDatabase database;
    protected String databaseName;
    protected Supplier<ObjBSONSerializer> serializer;
    protected dcmntSpaceSubQ dcmntSpaceSubQ;
    protected dcmntIncrQ dcmntIncrQ;

    public static dcmntSpace of(final Map<Obj, Obj> config, final fURI vid) {
        final MongoClient client = MongoClients.create(config.get(uri(HOST)).uriValue().toString());
        try {
            // schema discovery runs after the space has mounted: a store it cannot read must not leave it there
            return Space.Helper.construct(() -> new dcmntSpace(client, config, DCMNT_SPACE_TID, vid));
        } catch (final RuntimeException e) {
            client.close();
            throw e;
        }
    }

    protected dcmntSpace(final MongoClient sjvm, final Map<Obj, Obj> config, final fURI tid, final fURI vid) {
        super(sjvm, config, tid, vid);
        // Extract database name from connection string
        // Format: mongodb://host:port/database or mongodb://host:port/database?options
        final fURI connectionfURI = config.get(uri(HOST)).uriValue();
        this.databaseName = connectionfURI.segments(0, null);
        this.database = this.sjvm().getDatabase(this.databaseName);
        // Lazily resolve and configure the serializer on first use.
        // Uses a memoizing Supplier so the reference path builder is set once after the space
        // is fully constructed (when Router is ready to resolve !* auto-from instructions).
        // Each dcmntSpace needs its own serializer instance (can't mutate the shared SINGLE).
        this.serializer = new Supplier<>() {
            private ObjBSONSerializer instance;

            @Override
            public ObjBSONSerializer get() {
                if (instance == null) {
                    instance = dcmntSpace.this.jvm().containsKey(uri(SERIALIZER))
                            ? dcmntSpace.this.at(uri(SERIALIZER)).<ObjBSONSerializer>as()
                            : new ObjBSONSerializer();
                    instance.setLocalScheme(dcmntSpace.this.pattern().scheme());
                    instance.setReferencePathBuilder(refInfo -> {
                        final String collection = refInfo.collection();
                        if (collection.indexOf(':') >= 0) {
                            // Cross-space DBRef: $ref: "grph:V" → grph:V/1
                            return f(collection).extend(refInfo.id());
                        } else {
                            // Intra-space DBRef: $ref: "users" → mongo:users/507f..., the document named as a read
                            // names it, through the space's routes (Space.Helper.routeToSpace)
                            return Space.Helper.routeToSpace(dcmntSpace.this, f(collection).extend(refInfo.id()));
                        }
                    });
                }
                return instance;
            }
        };
        final Rec conn = MObjFactory.of().toObj(this.sjvm()).asRec();
        LOG.debug("{{g}}connected{{X}} %s", conn);
        this.at(uri(NATIVE_CONNACK), conn, MUTABLE);
        // Ensure root type constraint is set if not already provided in config.
        // Open world assumption: rec::T is the floor — undeclared collections are allowed.
        // Uses jvm().putIfAbsent() (raw map access) to avoid triggering !* auto instructions
        // that at() would cause; preserves any user-provided root in the config.
        this.jvm().putIfAbsent(uri(ROOT), mInstSet.REC_TYPE);
        LOG.info("using document database {{b}}%s{{X}}", this.databaseName);

        // Initialize subscription query for change streams
        final int subQIndex = this.at(uri(QPROC)).orElse(lst()).indexedStream().filter(q -> ((QProc) q.second()).pattern().equals(SUBQ_PATTERN)).map(q -> q.first().intValue().intValue()).findFirst().orElse(-1);
        if (-1 != subQIndex) {
            this.at(uri(QPROC)).lstValue().remove(subQIndex);
            this.at(uri(QPROC)).lstValue().add(subQIndex, this.dcmntSpaceSubQ = new dcmntSpaceSubQ(this));
        }
        LOG.info("initialized {{g}}change stream subscription{{X}} support: %s", this.dcmntSpaceSubQ);

        SchemaSpace.Helper.mount(this);
    }

    @Override
    public Space addQ(final QProc qProc) {
        // Intercept subQ → dcmntSpaceSubQ, incrQ → dcmntIncrQ
        final QProc toAdd;
        if (qProc.pattern().equals(SUBQ_PATTERN))
            toAdd = this.dcmntSpaceSubQ = new dcmntSpaceSubQ(this);
        else if (qProc.pattern().equals(INCRQ_PATTERN))
            toAdd = this.dcmntIncrQ = new dcmntIncrQ(this);
        else
            toAdd = qProc;
        final Obj key = uri(QPROC);
        if (this.at(key).isNoObj())
            this.at(key, lst(), MUTABLE);
        this.at(key).asLst().add(toAdd, MUTABLE);
        return this;
    }

    public MongoDatabase getDatabase() {
        return this.database;
    }

    public ObjBSONSerializer getSerializer() {
        return this.serializer.get();
    }

    public String getDatabaseName() {
        return this.databaseName;
    }

    // =======================================================================
    // Collection stream resolution
    // =======================================================================

    // =======================================================================
    // DataPath resolution
    // =======================================================================

    /**
     * Resolve a space-relative fURI into a {@link DataPath}: the database, then collection/document/field.
     */
    private DataPath resolveDataPath(final fURI relativePath) {
        return DataPath.of(f(this.database.getName()).extend(relativePath.asNode()));
    }

    @Override
    public Stream<String> collections() {
        return IteratorUtil.stream(this.database.listCollectionNames().iterator()).filter(name -> !KV_STORE.equals(name));
    }

    /**
     * The documents of a collection, folded: each as the rec a read answers (its {@code _id} stripped, its tid the one
     * it was written with).
     */
    @Override
    public Rec fields(final String collection) {
        return SchemaSpace.Helper.fields(IteratorUtil.stream(this.database.getCollection(collection).find().iterator())
                .map(this::processDocument)
                .filter(Obj::isRec));
    }

    /**
     * THE TYPES OF THE VALUES A COLLECTION HOLDS BESIDE ITS DOCUMENTS: a value that is no rec waits in the flat namespace
     * until a document makes its prefix a collection and moves it in (migrateFlatToStructured), wrapped
     */
    @Override
    public Stream<Type> values(final String collection) {
        return IteratorUtil.stream(this.database.getCollection(collection).find().iterator())
                .map(this::processDocument)
                .filter(document -> !document.isRec() && !document.isNoObj())
                .map(Obj::type)
                .distinct();
    }

    /**
     * WHAT A WRITE ASKS A COLLECTION TO HOLD, ADMITTED BEFORE TYPEQ JUDGES THE WRITE (SchemaSpace.admit): the document a
     * rec write replaces, or the document a field write leaves. A pattern's matches are admitted one by one, and a type,
     * a flat write or a write that names no collection asks no collection to hold anything.
     */
    @Override
    public void admit(final fURI vid, final Obj obj) {
        final fURI pattern = Space.Helper.key(vid, obj);
        if (pattern.hasPattern() || obj.isType())
            return;
        final fURI relativePath = Space.Helper.routeFromSpace(pattern, this.routes());
        if (this.isFlatWrite(relativePath, obj))
            return;
        final DataPath dp = this.resolveDataPath(relativePath);
        if (null == dp.collection())
            return;
        if (obj.isRec() && !dp.hasField())
            SchemaSpace.Helper.admit(this, dp.collection(), obj);
        else if (dp.hasField() && dp.hasEntry() && !dp.entryIsWildcard()) {
            final Document current = this.database.getCollection(dp.collection())
                    .find(Filters.eq(ID_FIELD, parseObjectId(dp.entry()))).first();
            final Obj document = null == current ? rec() : this.processDocument(current);
            if (document.isRec())
                SchemaSpace.Helper.admit(this, dp.collection(),
                        document.asRec().at(uri(f(dp.fieldPathStr().replace('.', '/'))), obj, IMMUTABLE));
        }
    }

    // =======================================================================

    /**
     * Expand a collection name (possibly wildcard {@code #} or {@code +}) into
     * a stream of {@link MongoCollection} handles.
     */
    private Stream<MongoCollection<Document>> resolveCollectionStream(final String collectionName) {
        if (collectionName.equals("#") || collectionName.equals("+")) {
            return IteratorUtil.stream(this.database.listCollectionNames().iterator())
                    .map(this.database::getCollection);
        }
        return Stream.of(this.database.getCollection(collectionName));
    }

    // =======================================================================
    // directWriter / directReader
    // =======================================================================

    /**
     * A COLLECTION'S TYPE IS INFERRED WHEN ITS {@code ?typeq} IS FIRST READ (SchemaSpace.Helper: discovery is lazy),
     * so the read answers what the documents the collection holds are; a branch read of the space's
     * ({@code *mongo:/?typeq}), or a wildcard collection's, infers every collection the database holds, so the read
     * answers each one's type.
     */
    @Override
    public Obj read(final fURI vid) {
        if (vid.hasQ(QCollection.TYPEQ)) {
            final DataPath dp = this.resolveDataPath(Space.Helper.routeFromSpace(vid.qLess(), this.routes()));
            if (null == dp.collection() ? vid.qLess().isBranch() : dp.collectionIsWildcard())
                SchemaSpace.Helper.types(this).forEach(type -> {
                });
            else if (null != dp.collection())
                SchemaSpace.Helper.type(this, dp.collection());
        }
        return super.read(vid);
    }

    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        return (pattern, obj) -> {
            if (pattern.hasPattern()) {
                // Objs (coefficient collection): zip elements to matched keys by position
                // so that bulk >>= on a wildcard URI writes each merged element to its
                // corresponding key rather than writing the entire collection to every key
                // a level's interior node (noobj: a deeper key passes through it, nothing is stored there) is no key
                final List<IdObj> keys = IteratorUtil.stream(this.directReader().apply(pattern))
                        .filter(kv -> !kv.obj().isNoObj())
                        .toList();
                if (obj.isObjs()) {
                    final List<Obj> elems = obj.asObjs().elements().toList();
                    for (int i = 0; i < keys.size() && i < elems.size(); i++)
                        this.write(keys.get(i).furi(), elems.get(i));
                } else
                    keys.forEach(kv -> this.write(kv.furi(), obj));
                return noobj();
            }

            // Route from the space's external address pattern to the internal relative path
            final fURI relativePath = Space.Helper.routeFromSpace(pattern, this.routes());

            // a collection's type is declared at its ?typeq (SchemaSpace.Helper), never by a write to its path
            if (obj.isType() && 1 == relativePath.segments().size() && !this.isReservedFlatName(relativePath.name()))
                throw MTronException.of("%s is a collection: its type is declared at %s", pattern, pattern.addQ(QCollection.TYPEQ));

            // Flat key-value address space (mirrors tbleSpace's kv_store table):
            //   - reserved kv_store first segment → always flat (any value), or
            //   - unknown collection + non-Rec value → flat (deduced).
            if (this.isFlatWrite(relativePath, obj)) {
                this.writeFlat(relativePath, obj);
                return obj;
            }

            // Document path (known collection, or a Rec creating a new collection).
            final DataPath dp = this.resolveDataPath(relativePath);

            if (dp.collection() == null)
                return noobj();

            // A Rec writing to a previously-unknown collection creates a document
            // collection.  Promote any flat kv entries parked under that prefix
            // first so they aren't hidden by the new collection; the triggering
            // write below then wins any same-address collision.
            if (obj.isRec() && !this.isStructuredCollection(relativePath))
                this.migrateFlatToStructured(dp.collection());

            // what the collection is asked to hold was admitted to its type before typeq judged the write (admit)
            resolveCollectionStream(dp.collection()).findFirst().ifPresent(collection -> {
                LOG.debug("WRITING: %s %s", dp.collection(), dp.entry());
                if (!dp.hasField()) {
                    writeDocument(collection, dp.entry(), obj);
                } else {
                    writeField(collection, dp.entry(), dp.fieldPathStr(), obj);
                }
            });
            return obj;
        };
    }

    /**
     * Write (or delete) an entire document in the given collection.
     */
    private void writeDocument(final MongoCollection<Document> collection, final String documentId, final Obj obj) {
        if (obj.isNoObj()) {
            LOG.trace("deleting document %s", documentId);
            collection.deleteOne(Filters.eq(ID_FIELD, parseObjectId(documentId)));
        } else if (obj.isRec()) {
            final Rec newRec = obj.asRec();
            // Decompose Rec writes into per-field $set/$unset to avoid full-doc replaceOne.
            // Reads the current document, diffs field-by-field, and issues targeted operations.
            writeRecDecomposed(collection, documentId, newRec);
        } else {
            final BsonDocument bsonDoc = new BsonDocument();
            bsonDoc.put(ID_FIELD, toBsonId(documentId));
            bsonDoc.put(MTRON_VALUE_FIELD, this.getSerializer().write(obj));
            LOG.trace("upserting wrapped non-rec value for %s", documentId);
            collection.withDocumentClass(BsonDocument.class)
                    .replaceOne(Filters.eq(ID_FIELD, parseObjectId(documentId)), bsonDoc,
                            new ReplaceOptions().upsert(true));
        }
    }

    /**
     * Decompose a document-level Rec write into targeted per-field {@code $set} and
     * {@code $unset} operations.  Reads the current document, diffs against the new
     * Rec at the top level, and emits only the changed fields to MongoDB.
     * <p>
     * For nested sub-documents and arrays the entire subtree is written via a single
     * {@code $set} on the top-level key — deep leaf-level decomposition is left for
     * future optimization.
     */
    private void writeRecDecomposed(final MongoCollection<Document> collection,
                                    final String documentId,
                                    final Rec newRec) {
        final Object parsedId = parseObjectId(documentId);
        final Document current = collection.find(Filters.eq(ID_FIELD, parsedId)).first();
        final Document newDoc = new Document(this.getSerializer().writeRec(newRec).asDocument());
        newDoc.put(ID_FIELD, parsedId);

        if (current == null) {
            LOG.trace("inserting new document %s", documentId);
            collection.insertOne(newDoc);
            return;
        }

        final Document setDoc = new Document();
        final Document unsetDoc = new Document();

        for (final String field : newDoc.keySet()) {
            if (ID_FIELD.equals(field)) continue;
            final Object newVal = newDoc.get(field);
            final Object oldVal = current.get(field);
            if (!Objects.equals(newVal, oldVal))
                setDoc.put(field, newVal);
        }
        for (final String field : current.keySet()) {
            if (ID_FIELD.equals(field)) continue;
            if (!newDoc.containsKey(field))
                unsetDoc.put(field, "");
        }

        LOG.debug("decomposed write on %s/%s: %d set(s), %d unset(s)",
                collection.getNamespace().getCollectionName(), documentId,
                setDoc.size(), unsetDoc.size());

        if (!setDoc.isEmpty())
            collection.updateOne(Filters.eq(ID_FIELD, parsedId), new Document("$set", setDoc));
        if (!unsetDoc.isEmpty())
            collection.updateOne(Filters.eq(ID_FIELD, parsedId), new Document("$unset", unsetDoc));
    }

    /**
     * Write (or unset) a single field within a document.
     */
    private void writeField(final MongoCollection<Document> collection, final String documentId,
                            final String fieldPathStr, final Obj obj) {
        if (obj.isNoObj()) {
            LOG.trace("unsetting field %s in document %s", fieldPathStr, documentId);
            collection.updateOne(
                    Filters.eq(ID_FIELD, parseObjectId(documentId)),
                    new Document("$unset", new Document(fieldPathStr, "")));
        } else {
            LOG.trace("updating field %s in document %s", fieldPathStr, documentId);
            collection.updateOne(
                    Filters.eq(ID_FIELD, parseObjectId(documentId)),
                    new Document("$set", new Document(fieldPathStr, this.getSerializer().write(obj))),
                    new UpdateOptions().upsert(true));
        }
    }

    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        return (pattern) -> {
            // a read looks up the key a write stores at (Space.Helper.key): x?k=v reads x
            final fURI alignedPattern = Space.Helper.routeFromSpace(Space.Helper.key(pattern), this.routes());

            // Flat key-value address space (mirrors tbleSpace's kv_store table):
            // reserved kv_store first segment, or an unknown collection, reads the
            // entire relative path as a single key.
            if (this.isFlatRead(alignedPattern))
                return this.flat(alignedPattern, pattern);

            final DataPath dp = this.resolveDataPath(alignedPattern);

            // A bare branch (`…/field/`, no wildcard) is resolveRead's to answer: it reads the
            // node's children, as `…/field/+/` does, keyed below the node. So the pattern
            // itself reads as empty here. The `!hasPattern()` is essential: the >> walk
            // issues branch-shaped patterns (`…/+/`) that must still reach field-level
            // access to unroll their descendants.
            if (alignedPattern.isBranch() && !alignedPattern.hasPattern())
                return IteratorUtil.of();

            // --- Field-level access (3+ segments): collection/doc/field[/deeper] ---
            if (dp.hasField()) {
                final fURI nodePattern = pattern.asNode();
                if (!dp.collectionIsWildcard() && !dp.entryIsWildcard()) {
                    // Specific collection + specific document
                    // Fast path: concrete field path → push down to MongoDB projection
                    if (!dp.fieldIsWildcard() && !dp.extensionIsWildcard()) {
                        final IdObj result = readProjectedField(dp, nodePattern);
                        if (result != null)
                            return List.of(result).iterator();
                    }
                    // Slow path: wildcard in field/extension → fetch full document, traverse in Metatron
                    final Document doc = this.database.getCollection(dp.collection())
                            .find(Filters.eq(ID_FIELD, parseObjectId(dp.entry()))).first();
                    if (doc != null) {
                        final fURI docVID = Space.Helper.routeToSpace(this, f(dp.collection()).extend(dp.entry()));
                        // a document the pattern names is decoded when first touched (Space.IdObj#lazy); one it
                        // reaches into is decoded now, as its unroll reads it
                        final List<IdObj> results = new ArrayList<>();
                        if (docVID.test(nodePattern))
                            results.add(IdObj.lazy(docVID, () -> processDocument(doc)));
                        else {
                            final Obj docObj = processDocument(doc);
                            if (docObj.isPoly())
                                results.addAll(Space.Helper.unrollPoly(docVID, docObj.as(), nodePattern));
                        }
                        return results.iterator();
                    }
                } else if (!dp.collectionIsWildcard()) {
                    // Specific collection, wildcard document
                    return IteratorUtil.stream(this.database.getCollection(dp.collection()).find()).flatMap(x -> {
                        final String idStr = idToString(x);
                        final fURI docVID = Space.Helper.routeToSpace(this, f(dp.collection()).extend(idStr));
                        final List<IdObj> results = new ArrayList<>();
                        if (docVID.test(nodePattern))
                            results.add(IdObj.lazy(docVID, () -> processDocument(x)));
                        else {
                            final Obj docObj = processDocument(x);
                            if (docObj.isPoly())
                                results.addAll(Space.Helper.unrollPoly(docVID, docObj.as(), nodePattern));
                        }
                        return results.stream();
                    }).iterator();
                } else {
                    // Wildcard collection, wildcard document
                    return IteratorUtil.stream(this.database.listCollectionNames().iterator())
                            .map(this.database::getCollection)
                            .flatMap(collection -> IteratorUtil.stream(collection.find()).map(x -> Pair.with(collection, x)))
                            .flatMap(pair -> {
                                final String idStr = idToString(pair.getValue1());
                                final fURI docVID = Space.Helper.routeToSpace(this,
                                        f(pair.getValue0().getNamespace().getCollectionName()).extend(idStr));
                                final List<IdObj> results = new ArrayList<>();
                                if (docVID.test(nodePattern))
                                    results.add(IdObj.lazy(docVID, () -> processDocument(pair.getValue1())));
                                else {
                                    final Obj docObj = processDocument(pair.getValue1());
                                    if (docObj.isPoly())
                                        results.addAll(Space.Helper.unrollPoly(docVID, docObj.as(), nodePattern));
                                }
                                return results.stream();
                            }).iterator();
                }
                return IteratorUtil.of();
            }

            // --- Collection / document level ---
            if (!dp.hasCollection())
                return IteratorUtil.of();

            if (!dp.hasEntry()) {
                // a collection reads as itself, a collection uri: its type is at its ?typeq (SchemaSpace.Helper)
                if (dp.collectionIsWildcard()) {
                    return resolveCollectionStream(dp.collection()).map(collection -> {
                        final fURI collectionVID = Space.Helper.routeToSpace(
                                f(collection.getNamespace().getCollectionName()), this.routes());
                        LOG.debug("collection lookup: %s", collectionVID);
                        return IdObj.of(collectionVID, uri(collectionVID, COLLECTION_TID, null)
                                .selfVID(collectionVID));
                    }).iterator();
                } else {
                    final fURI collectionVID = Space.Helper.routeToSpace(
                            f(dp.collection()), this.routes());
                    return IteratorUtil.of(IdObj.of(collectionVID, uri(collectionVID, COLLECTION_TID, null)
                            .selfVID(collectionVID)));
                }
            }

            final List<IdObj> allResults = new ArrayList<>();
            resolveCollectionStream(dp.collection()).forEach(collection -> {
                final String collName = collection.getNamespace().getCollectionName();
                LOG.debug("READING: %s %s", collName, dp.entry());
                if (dp.entryIsWildcard()) {
                    // Wildcard document: return all documents in the collection
                    LOG.debug("reading all documents from collection %s", collName);
                    IteratorUtil.stream(collection.find()).forEach(doc -> {
                        final Object doc_id = doc.get(ID_FIELD);
                        if (doc_id == null) {
                            LOG.warn("skipping document with null _id in collection %s", collName);
                            return;
                        }
                        final String idStr = doc_id instanceof ObjectId
                                ? ((ObjectId) doc_id).toHexString()
                                : doc_id.toString();
                        final fURI docVID = Space.Helper.routeToSpace(this, f(collName).extend(idStr));
                        final IdObj idObj = IdObj.lazy(docVID, () -> processDocument(doc));
                        allResults.add(idObj);
                        // a document is opened to unroll its fields only for a pattern that reaches below it
                        if (pattern.hasPattern() && Space.Helper.reachesBelow(docVID, pattern.asNode()) && idObj.obj().isPoly()) {
                            allResults.addAll(Space.Helper.unrollPoly(
                                    idObj.furi(), idObj.obj().as(), pattern.asNode()));
                        }
                    });
                } else {
                    LOG.debug("reading document %s from collection %s", dp.entry(), collName);
                    final Document doc = collection.find(
                            Filters.eq(ID_FIELD, parseObjectId(dp.entry()))).first();
                    if (doc != null) {
                        final fURI docVID = Space.Helper.routeToSpace(this, f(dp.collection()).extend(dp.entry()));
                        allResults.add(IdObj.lazy(docVID, () -> processDocument(doc)));
                    }
                }
            });
            return allResults.iterator();
        };
    }

    // =======================================================================
    // Lifecycle
    // =======================================================================

    @Override
    public void close() {
        try {
            // Close all change stream watchers first
            if (this.dcmntSpaceSubQ != null) {
                try {
                    this.dcmntSpaceSubQ.close();
                } catch (final Exception e) {
                    LOG.error("failed to close change stream watchers", e);
                }
            }
            if (this.sjvm() != null) {
                this.sjvm().close();
                LOG.info("closed document store connection at {{b}}%s{{X}}", this.databaseName);
            }
        } finally {
            super.close();
        }
    }

    // =======================================================================
    // Query support
    // =======================================================================

    /**
     * The documents a MongoDB query matches, each read as the plans read it ({@link #documents}): through
     * processDocument, its {@code _id} the name of its vid, never a field (Marko, 2026-11-26), and typed to its
     * collection when it fits, which a read of its address does not do. The query read the raw document, so it
     * answered the {@code _id} as a field, a stored value as the rec that wraps it, and failed on a document holding a
     * reference ("Can't find a codec ... DBRef"). The documents are answered as values ({@link #MQL_DETACHES}).
     */
    public Obj mql(final String collection, final Rec query) {
        try {
            final Obj documents = this.documents(collection, this.database.getCollection(collection).find(this.getSerializer().writeRec(query)));
            return MQL_DETACHES ? Space.Helper.detach(documents) : documents;
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /**
     * THE DOCUMENTS A FIND ANSWERS, EACH READ AS THE WALK READS IT (2026-11-26), for the mql instruction and
     * dcmntInstSet's native plans alike: through {@link #processDocument}, so its {@code _id} is stripped, a value stored
     * at an entry is unwrapped and a reference is read as one. The plans read the raw document: their documents kept the
     * {@code _id} the walk strips, a stored value read as the document that wraps it, and a document holding a reference
     * failed, as the driver decodes one as a {@code DBRef} that {@code toBsonDocument} has no codec for. A document whose
     * {@code _id} is null is skipped, as the walk skips it; the plans threw on it.
     * <p>
     * Each document gets the vid the walk gives it (space pattern, then collection, then id), so its {@code _id} is the
     * vid's name: the scheme-less {@code DataPath.spaceURI()} made one like {@code users/user1}, which routes to the root
     * memSpace rather than back to this space. And each is stamped with its collection's type, since a bare
     * {@code rec::T} is no refinement of it, read with {@link SchemaSpace.Helper#type} as the SQL plans read theirs: the
     * declared type, else the inferred one, inferred now on a miss. A scan of the types inferred so far found only what
     * a read had inferred before, so a first query's documents went untyped (2026-11-25). Only a document the type
     * accepts is stamped: a value stored at an entry is no document, a projection holds part of one, and a document
     * another client wrote need not fit the type, and stamping a non-instance would make the plans fail their
     * result-type check.
     */
    public Obj documents(final String collection, final FindIterable<Document> found) {
        final Type collectionType = SchemaSpace.Helper.type(this, collection);
        return objs(IteratorUtil.stream(found.iterator())
                .filter(doc -> null != doc.get(ID_FIELD))
                .map(doc -> {
                    final Obj document = this.processDocument(doc).selfVID(
                            Space.Helper.routeToSpace(this, f(collection).extend(idToString(doc))));
                    return null == collectionType || !document.test(collectionType)
                            ? document : document.selfTID(collectionType.vid());
                }));
    }

    // =======================================================================
    // Static helpers
    // =======================================================================

    /**
     * Recursively convert {@code com.mongodb.DBRef} objects to embedded {@code {$ref, $id}}
     * Documents. The driver's default registry (MongoClientSettings, through
     * DocumentToDBRefTransformer) decodes the DBRef pattern into the legacy DBRef class,
     * which {@code toBsonDocument()}'s own registry has no codec for, so it throws: against
     * any server, not only the in-memory one the tests run.
     */
    public static Object normalizeDBRefs(final Object value) {
        if (value instanceof com.mongodb.DBRef dbref) {
            return new Document()
                    .append("$ref", dbref.getCollectionName())
                    .append("$id", dbref.getId());
        }
        if (value instanceof Document doc) {
            final Document out = new Document();
            for (final String key : doc.keySet()) {
                out.put(key, normalizeDBRefs(doc.get(key)));
            }
            return out;
        }
        if (value instanceof List<?> list) {
            return list.stream().map(dcmntSpace::normalizeDBRefs).toList();
        }
        return value;
    }

    /**
     * Process a raw MongoDB document into a Metatron Obj.
     * <p>
     * Strips the {@code _id} field (already encoded in the URI path) then delegates to
     * {@link ObjBSONSerializer#readRec} which transparently handles the hidden
     * {@code __mtron_tid} field — restoring the nominal TID (e.g. {@code chicken::T})
     * that was written alongside the document fields for round-trip fidelity.
     * <p>
     * The walk reads a document through it, and so do dcmntInstSet's native plans, which
     * decline to filter or sum the documents by a field it hides ({@link #HIDDEN_FIELDS}).
     */
    public Obj processDocument(final Document doc) {
        final Document normalized = (Document) normalizeDBRefs(doc);
        final BsonDocument bsonDoc = normalized.toBsonDocument();
        if (bsonDoc.containsKey(MTRON_VALUE_FIELD)) {
            // Non-Rec value was wrapped in a special field — unwrap and return directly
            // (VID is tracked via IdObj.furi(); do NOT attach it to the value itself)
            return this.getSerializer().read(bsonDoc.get(MTRON_VALUE_FIELD));
        }
        // Regular document record — strip _id (already encoded in the URI)
        bsonDoc.remove(ID_FIELD);
        return this.getSerializer().readRec(bsonDoc);
    }

    /**
     * Fast-path field read: uses MongoDB projection to fetch only the target field,
     * avoiding full-document deserialization and Metatron-level Rec traversal.
     *
     * @return an {@link IdObj} with vid = {@code nodePattern} and obj = the leaf field value,
     * or {@code null} if the document or field does not exist
     */
    private IdObj readProjectedField(final DataPath dp, final fURI nodePattern) {
        // Project only the top-level field; walk the full path locally (handles array indices)
        final Document doc = this.database.getCollection(dp.collection())
                .find(Filters.eq(ID_FIELD, parseObjectId(dp.entry())))
                .projection(new Document(dp.field(), 1))
                .first();
        if (doc == null)
            return null;

        // Walk the projected document to the leaf value, crossing array boundaries
        Object current = doc;
        for (final String segment : dp.fieldPathStr().split("\\.")) {
            if (current instanceof Document d) {
                current = d.get(segment);
            } else if (current instanceof List<?> l) {
                try {
                    final int idx = Integer.parseInt(segment);
                    current = idx >= 0 && idx < l.size() ? l.get(idx) : null;
                } catch (final NumberFormatException e) {
                    return null;
                }
            } else {
                return null;
            }
            if (current == null) return null;
        }

        // Recover DBRefs stored in the projected field (auto_from refs write as
        // native Mongo DBRefs): without normalizeDBRefs the raw DBRef falls through
        // toBsonValue's cases to BsonNull and the reference reads back as noobj.
        final BsonValue bson = toBsonValue(normalizeDBRefs(current));
        final Obj fieldValue = this.getSerializer().read(bson);
        return IdObj.of(nodePattern, fieldValue);
    }

    /**
     * Convert a Java value from a BSON {@link Document} to a {@link BsonValue} for the serializer.
     */
    private static BsonValue toBsonValue(final Object value) {
        if (value == null) return BsonNull.VALUE;
        if (value instanceof String s) return new BsonString(s);
        if (value instanceof Integer i) return new BsonInt32(i);
        if (value instanceof Long l) return new BsonInt64(l);
        if (value instanceof Double d) return new BsonDouble(d);
        if (value instanceof Float f) return new BsonDouble(f.doubleValue());
        // another client's decimal (mtron writes doubles), which fell through to BsonNull: the projected field read noobj,
        // and Space.Helper.held answered it only by reading the document above it again
        if (value instanceof org.bson.types.Decimal128 d) return new BsonDecimal128(d);
        if (value instanceof Boolean b) return new BsonBoolean(b);
        if (value instanceof Document d) return d.toBsonDocument();
        if (value instanceof List<?> l) {
            final BsonArray arr = new BsonArray();
            for (final Object item : l) arr.add(toBsonValue(item));
            return arr;
        }
        if (value instanceof BsonValue b) return b;
        if (value instanceof ObjectId o) return new BsonObjectId(o);
        if (value instanceof org.bson.types.Binary bin) return new BsonBinary(bin.getType(), bin.getData());
        if (value instanceof java.util.Date dt) return new BsonDateTime(dt.getTime());
        return BsonNull.VALUE;
    }

    // =======================================================================
    // ID conversion helpers
    // =======================================================================

    /**
     * Convert a document-ID string to the appropriate BsonValue for use in BsonDocument writes.
     */
    private static BsonValue toBsonId(final String id) {
        if (id != null && OBJECT_ID_REGEX.matcher(id).matches())
            return new BsonObjectId(new ObjectId(id));
        return new BsonString(id != null ? id : "");
    }

    /**
     * Parse a string as an ObjectId when it matches the 24-char hex pattern,
     * otherwise return the string as-is.
     */
    private static Object parseObjectId(final String id) {
        if (id == null)
            return null;
        if (OBJECT_ID_REGEX.matcher(id).matches())
            return new ObjectId(id);
        return id;
    }

    /**
     * Safely extract a document's {@code _id} value as a string,
     * supporting both ObjectId and plain String IDs.
     */
    public static String idToString(final Document doc) {
        final Object id = doc.get(ID_FIELD);
        return id instanceof ObjectId ? ((ObjectId) id).toHexString() : id != null ? id.toString() : "";
    }

    // =======================================================================
    // Flat key-value address space (kv_store)
    // =======================================================================

    /**
     * The reserved flat-namespace name.
     */
    @Override
    protected boolean isReservedFlatName(final String firstSegment) {
        return KV_STORE.equalsIgnoreCase(firstSegment);
    }

    /**
     * Whether a space-relative path names a document collection: one the database holds, or one declared.
     * Unknown collections fall back to the flat kv namespace.
     */
    @Override
    protected boolean isStructuredCollection(final fURI relativePath) {
        final DataPath dp = this.resolveDataPath(relativePath);
        return null != dp.collection() && (dp.collectionIsWildcard()
                || this.collections().anyMatch(dp.collection()::equals)
                || null != SchemaSpace.Helper.declared(this, dp.collection()));
    }

    @Override
    protected void writeFlat(final fURI relativePath, final Obj obj) {
        final MongoCollection<Document> kv = this.database.getCollection(KV_STORE);
        final String id = relativePath.toString();
        if (obj.isNoObj()) {
            LOG.trace("deleting kv entry %s", id);
            kv.deleteOne(Filters.eq(ID_FIELD, id));
            return;
        }
        final BsonDocument bsonDoc = new BsonDocument();
        bsonDoc.put(ID_FIELD, new BsonString(id));
        bsonDoc.put(MTRON_VALUE_FIELD, this.getSerializer().write(obj));
        kv.withDocumentClass(BsonDocument.class)
                .replaceOne(Filters.eq(ID_FIELD, id), bsonDoc, new ReplaceOptions().upsert(true));
    }

    @Override
    protected Iterator<IdObj> readFlat(final fURI relativePath, final fURI pattern) {
        final fURI nodePattern = pattern.asNode();
        final MongoCollection<Document> kv = this.database.getCollection(KV_STORE);
        if (relativePath.hasPattern()) {
            return IteratorUtil.stream(kv.find()).flatMap(doc -> {
                final String id = idToString(doc);
                final fURI vid = Space.Helper.routeToSpace(f(id), this.routes());
                final Obj val = processDocument(doc);
                final List<IdObj> out = new ArrayList<>();
                if (vid.test(nodePattern))
                    out.add(IdObj.of(vid, val));
                else if (val.isPoly())
                    out.addAll(Space.Helper.unrollPoly(vid, val.as(), nodePattern));
                return out.stream();
            }).iterator();
        }
        final Document doc = kv.find(Filters.eq(ID_FIELD, relativePath.toString())).first();
        if (doc == null)
            return IteratorUtil.of();
        return IteratorUtil.of(IdObj.of(nodePattern, processDocument(doc)));
    }

    @Override
    protected void writeStructured(final fURI relativePath, final Obj obj) {
        final DataPath dp = this.resolveDataPath(relativePath);
        if (dp.collection() == null)
            return;
        final MongoCollection<Document> collection = this.database.getCollection(dp.collection());
        if (dp.hasField())
            writeField(collection, dp.entry(), dp.fieldPathStr(), obj);
        else
            writeDocument(collection, dp.entry(), obj);
    }

    @Override
    protected Stream<FlatEntry> scanFlat(final String collectionPrefix) {
        final MongoCollection<Document> kv = this.database.getCollection(KV_STORE);
        final Pattern prefix = Pattern.compile("^" + Pattern.quote(collectionPrefix) + "/");
        return IteratorUtil.stream(kv.find(Filters.regex(ID_FIELD, prefix)))
                .map(entry -> new FlatEntry(idToString(entry), processDocument(entry)));
    }

    @Override
    protected void removeFlat(final String fullKey) {
        this.database.getCollection(KV_STORE).deleteOne(Filters.eq(ID_FIELD, fullKey));
    }
}
