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

package studio.phaseshift.metatron.isa.m.db.vec.space;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.vec.vecInstSet.VEC_EMBEDDING_TYPE;
import static studio.phaseshift.metatron.isa.m.db.vec.vecInstSet.VEC_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractSpace;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

/**
 * A ChromaDB-backed {@link Space} that stores type-preserving
 * {@link ObjmtronSerializer}-serialized documents with auto-generated
 * vector embeddings via ChromaDB v2 API (&ge; 1.0).
 *
 * <h3>URI Pattern</h3>
 * <pre>
 *   vctr:/collection/entry/field/extension...
 * </pre>
 *
 * <h3>Storage model</h3>
 * <p>Every value written to the space is serialized via
 * {@link ObjmtronSerializer} and stored as the ChromaDB document text,
 * the document named by its path below the collection: {@code vctr:test/s/a}
 * is the document {@code s/a} of the collection {@code test}.
 * The embedding is generated from the serialized form so type information
 * (e.g. {@code jnt::345}) is preserved in the vector representation.
 * On read, documents are deserialized back to the original typed Obj.</p>
 *
 * <h3>Embeddings</h3>
 * <p>A document's vector embedding is read at its {@code ?embedq}
 * ({@code *vctr:test/a?embedq}), a {@link Lst} of {@code real} values.</p>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class vecSpace extends AbstractSpace<VectorDBClient> implements SchemaSpace {
    // ---- Type system -----------------------------------------------------------

    public static final fURI VEC_SPACE_TID = VEC_ISA_TID.extend(SPACE).extend("vecspace");

    public static final Type VCTR_SPACE_TYPE = TypeBuilder.build()
            .tid(SPACE_TID)
            .vid(VEC_SPACE_TID)
            .isaPredicate(rec(
                    uri(HOST), URI_TYPE,
                    uri(DRIVER), URI_TYPE,
                    // the location of the types its collections are, read at <its pattern's head>/schema
                    uri(SCHEMA).maybe(), URI_TYPE,
                    // a space whose embedq names its model needs no embedding function
                    uri(CONFIG).maybe(),
                            rec(uri(EMBED), rec(URI_TYPE, ALL_TYPE)).maybe()))
            .constructor(instC(INST_CTOR_TID.dom(ALL.maybe()).rng(VEC_SPACE_TID), lst(REC_TYPE), (lhs, inst) -> {
                final VectorDBClient client = VectorDBClient.Helper.loadService(
                        inst.arg(0).asRec().at(DRIVER).uriValue());
                client.setup(lhs.asRec().at(HOST).uriValue(), mutableMap((Map) inst.arg(0)
                        .asRec()
                        .at(CONFIG)
                        .orElse(rec0())
                        .at(EMBED)
                        .orElse(rec0())
                        .recValue()));
                return vecSpace.of(client, inst.arg(0).recValue(), inst.arg(0).vid());
            }))
            .create();

    // =========================================================================
    //  Factory
    // =========================================================================

    public static vecSpace of(final VectorDBClient client, final Map<Obj, Obj> config, final fURI vid) {
        return Space.Helper.construct(() -> new vecSpace(client, new LinkedHashMap<>(config), vid));
    }

    // =========================================================================
    //  Constructor
    // =========================================================================

    protected vecSpace(final VectorDBClient client, final Map<Obj, Obj> config, final fURI vid) {
        super(client, config, VEC_SPACE_TID, vid);
        final Lst qprocs = this.at(uri(QPROC)).orElse(lst()).asLst();
        if (!qprocs.isEmpty()) {
            final List<QProc> snapshot =
                    new ArrayList<>(qprocs.<QProc>elements().toList());
            this.at(uri(QPROC), lst(), MUTABLE);
            for (final QProc q : snapshot) this.addQ(q);
        }

        LOG.info("connected {{b}}%s{{X}}", this.at(HOST));
        SchemaSpace.Helper.mount(this);
    }

    // =========================================================================
    //  Schema
    // =========================================================================

    /**
     * the id a collection gives the document at an address: the address's path below its collection, relative and
     * bare ({@code test/s/a} is {@code s/a}) but for what names the obj there (Space.Helper.key: a type's bracket, an
     * instruction's signature). The writer, the reader and ?embedq name a document by it alone
     */
    public static String documentId(final fURI aligned) {
        return Space.Helper.key(aligned)
                .asNode()
                .pretract(1)
                .asRelative()
                .scheme(null)
                .host(null)
                .toString();
    }

    @Override
    public java.util.stream.Stream<String> collections() {
        return MTronException.wrap(() -> this.sjvm().listCollections()).stream()
                .map(VectorDBClient.CollectionData::name)
                .filter(Objects::nonNull);
    }

    /**
     * WHAT A VECTOR COLLECTION'S RECORDS HOLD (Marko, 2026-12-08: its documents, not the id, text and embedding the
     * store keeps each as), folded as dcmntSpace folds its own: a record is a document directly below its collection
     * ({@code vctr:pile/volta}), and only a rec has fields, so a document that is none ({@code 345}) adds no field and
     * makes none optional. A collection the store does not hold has none.
     */
    @Override
    public Rec fields(final String collection) {
        return SchemaSpace.Helper.fields(this.documents(collection).stream()
                .filter(document -> 1 == document.id().segmentLength())
                .map(VectorDBClient.EntityData::obj)
                .filter(Obj::isRec));
    }

    /**
     * THE TYPES OF THE DOCUMENTS A COLLECTION HOLDS THAT ARE NO RECORD ({@code vctr:pile/volta -> 345}), each once:
     * the collection's type is their union with its records' type
     */
    @Override
    public java.util.stream.Stream<Type> values(final String collection) {
        return this.documents(collection).stream()
                .filter(document -> 1 == document.id().segmentLength())
                .map(VectorDBClient.EntityData::obj)
                .filter(document -> !document.isRec())
                .map(Obj::type)
                .distinct();
    }

    /**
     * WHAT A WRITE ASKS A COLLECTION TO HOLD, ADMITTED BEFORE TYPEQ JUDGES THE WRITE (SchemaSpace.admit): the document,
     * never the obj and embed it is written in, when it lies directly below its collection; a record widens the
     * collection's type and any other document joins its union. A pattern's matches are admitted one by one, and a
     * delete, a type, a document deeper down or one whose carried embedding the write refuses (directWriter) asks the
     * collection to hold nothing.
     */
    @Override
    public void admit(final fURI vid, final Obj obj) {
        final fURI pattern = Space.Helper.key(vid, obj);
        final DataPath dp = DataPath.withoutDB(Space.Helper.routeFromSpace(pattern, this.routes()));
        if (pattern.qLessExceptDomRng().hasPattern() || obj.isNoObj() || obj.isType()
                || !dp.hasCollection() || !dp.hasEntry() || dp.hasField())
            return;
        final boolean carried = obj.isRec() && obj.test(VEC_EMBEDDING_TYPE);
        if (!carried || isEmbedding(obj.asRec().at(EMBED)))
            SchemaSpace.Helper.admit(this, dp.collection(), carried ? obj.asRec().at(OBJ) : obj);
    }

    /** Whether an obj is an embedding: a lst of reals, one at least. */
    private static boolean isEmbedding(final Obj embedded) {
        return embedded.isLst() && !embedded.lstValue().isEmpty() && embedded.lstValue().stream().allMatch(Obj::isReal);
    }

    /**
     * A COLLECTION'S TYPE IS AT ITS ?typeq (SchemaSpace.Helper, Marko 2026-12-06), and a ?typeq read first infers what
     * it reads, as dcmntSpace's does: a read at or below a collection infers that collection, and a branch read of the
     * space's ?typeq or a wildcard collection's infers every collection the store holds, so each answers its type. A
     * plain read answers data, never a type.
     */
    @Override
    public Obj read(final fURI vid) {
        if (vid.hasQ(QCollection.TYPEQ)) {
            final DataPath dp = DataPath.withoutDB(Space.Helper.routeFromSpace(vid.qLess(), this.routes()));
            if (dp.hasCollection() ? dp.collectionIsWildcard() : vid.qLess().isBranch())
                SchemaSpace.Helper.types(this).forEach(type -> {});
            else if (dp.hasCollection()) SchemaSpace.Helper.type(this, dp.collection());
        }
        return super.read(vid);
    }

    /**
     * the documents a collection holds, none when the store holds no such collection
     */
    private List<VectorDBClient.EntityData> documents(final String collection) {
        try {
            return this.documents(this.sjvm().getCollection(collection));
        } catch (final Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("does not exist")) return List.of();
            throw MTronException.of(e);
        }
    }

    /**
     * the documents of a collection the store answered, read by the id it answered it with
     */
    private List<VectorDBClient.EntityData> documents(final VectorDBClient.CollectionData collection) {
        return MTronException.wrap(() -> this.sjvm().getAll(collection.id())).entities();
    }

    /**
     * a collection's documents at the addresses the space reads them at: the read's root, the collection, the id, whose
     * bracket names the document (documentId), where the read's own names what it matches
     */
    private Stream<IdObj> stored(
            final fURI aligned, final String collection, final List<VectorDBClient.EntityData> documents) {
        return documents.stream()
                .map(document -> IdObj.of(
                        Space.Helper.routeToSpace(
                                Space.Helper.root(aligned.qLess().polyLess())
                                        .extend(collection)
                                        .extend(document.id())
                                        .poly(document.id().poly()),
                                this.routes()),
                        document.obj()));
    }

    // =========================================================================
    //  Collection helpers
    // =========================================================================

    private fURI resolveCollectionId(final String name, final boolean create) {
        try {
            final VectorDBClient.CollectionData coll = this.sjvm().getCollection(name);
            return coll.id();
        } catch (final Exception e) {
            if (create) {
                LOG.warn("collection %s not found, creating: %s", name, e.getMessage());
                try {
                    return this.sjvm().createCollection(name).id();
                } catch (final Exception ex) {
                    throw MTronException.of(ex);
                }
            }
            throw MTronException.of(e);
        }
    }

    // =========================================================================
    //  QProc override
    // =========================================================================

    @Override
    public Space addQ(final QProc qProc) {
        final QProc toAdd;
        if (qProc.pattern().equals(studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN))
            toAdd = new vecIncrQ(this);
        else if (qProc.pattern().equals(studio.phaseshift.metatron.furi.q.QCollection.EMBEDQ_PATTERN))
            toAdd = new vecEmbedQ(this, qProc.atDirect(uri(MODEL)));
        else toAdd = qProc;
        final Obj key = uri(QPROC);
        if (this.at(key).isNoObj()) this.at(key, lst(), MUTABLE);
        this.at(key).asLst().add(toAdd, MUTABLE);
        return this;
    }

    // =========================================================================
    //  I/O — directReader
    // =========================================================================

    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        return (pattern) -> {
            try {
                final fURI aligned = Space.Helper.routeFromSpace(pattern, this.routes());
                final DataPath dp = DataPath.withoutDB(aligned);
                if (!dp.hasCollection()) return IteratorUtil.of();
                // ONLY WHAT IS STORED (as AbstractMemorySpace reads): a collection names a document by its path below
                // the collection, so a pattern answers every document whose address it matches (a wildcard collection,
                // every collection's), and an address the document stored at it. Space.Helper derives the rest: a
                // poly's insides, an interior address, + and #. So a collection reads as data, the documents below it,
                // never as its type, which is at its ?typeq (read)
                final fURI node = pattern.qLessExceptDomRng().asNode();
                if (node.hasPattern()) {
                    final List<IdObj> stored = (dp.collectionIsWildcard()
                                    ? MTronException.wrap(() -> this.sjvm().listCollections()).stream()
                                            .filter(collection -> null != collection.name())
                                            .flatMap(collection ->
                                                    this.stored(aligned, collection.name(), this.documents(collection)))
                                    : this.stored(aligned, dp.collection(), this.documents(dp.collection())))
                            .toList();
                    final Stream<IdObj> matched =
                            stored.stream().filter(id -> id.furi().test(node));
                    // a level listed with + also answers its interior nodes, as noobj (as AbstractMemorySpace lists): a
                    // document below a child of the level lays that child out, so the uri walk lists a level from +
                    // alone
                    final fURI level = node.retract(1);
                    if (!"+".equals(node.name()) || level.hasPattern()) return matched.iterator();
                    return Stream.concat(
                                    matched,
                                    stored.stream()
                                            .filter(id -> id.furi().segmentLength() > level.segmentLength() + 1
                                                    && Space.Helper.runsThrough(level, id.furi()))
                                            .map(id -> id.furi().head(level.segmentLength() + 1))
                                            .distinct()
                                            .map(child -> IdObj.of(child, noobj())))
                            .iterator();
                }
                if (!dp.hasEntry()) return IteratorUtil.of();
                final fURI collId = resolveCollectionId(dp.collection(), false);
                final VectorDBClient.GetResult result = this.sjvm().get(collId, List.of(documentId(aligned)));
                LOG.debug("retrieving: %s => %s", collId, result);
                return IteratorUtil.asIterator(result.entities().stream().map(e -> IdObj.of(pattern, e.obj())));
            } catch (final Exception e) {
                if (e.getMessage() != null && e.getMessage().contains("does not exist")) return IteratorUtil.of();
                throw MTronException.of(e);
            }
        };
    }

    // =========================================================================
    //  I/O — directWriter
    // =========================================================================

    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        return (pattern, obj) -> {
            LOG.debug("writing to %s: %s", pattern, obj);
            final fURI aligned = Space.Helper.routeFromSpace(pattern, this.routes());
            final DataPath dp = DataPath.withoutDB(aligned);
            // a collection's type, a wildcard collection's too, is declared at its ?typeq (SchemaSpace.Helper), not at
            // its path
            if (obj.isType() && dp.hasCollection() && !dp.hasEntry())
                throw MTronException.of(
                        "%s is a collection: its type is declared at %s", pattern, pattern.addQ(QCollection.TYPEQ));
            // a pattern writes every document it matches (as dcmntSpace writes), and a noobj deletes each. A stored
            // address that is itself a pattern (a document the old naming called + or #) is not written through: it
            // matches the pattern, and writing it would write the pattern again, without end
            if (pattern.qLessExceptDomRng().hasPattern()) {
                IteratorUtil.stream(this.directReader().apply(pattern))
                        .filter(kv -> !kv.obj().isNoObj() && !kv.furi().hasPattern())
                        .toList()
                        .forEach(kv -> this.write(kv.furi(), obj));
                return noobj();
            }
            try {
                LOG.debug("furi aligned: %s", aligned);
                if (!dp.hasCollection()) throw MTronException.of("vecspace write requires a collection: %s", aligned);
                final String id = documentId(aligned);

                // ── DELETE ──
                // a collection the store does not hold holds no document to delete, as the reader returns nothing there
                if (obj.isNoObj()) {
                    if (dp.hasEntry() && this.sjvm().listCollections().stream().map(VectorDBClient.CollectionData::name)
                            .anyMatch(dp.collection()::equals)) {
                        LOG.debug("deleting %s", dp);
                        this.sjvm().delete(resolveCollectionId(dp.collection(), false), List.of(id));
                    }
                    return noobj();
                }

                // ── WRITE ──
                if (!dp.hasEntry())
                    throw MTronException.of("vecspace write requires a document below the collection: %s", aligned);
                // a document written with its embedding is a rec, [obj=>..,embed=>..], so only a rec is asked whether
                // it is one: an inst passed the test and was read as a rec ("unable to convert minst to rec::T")
                final boolean isAlreadyEmbedded = obj.isRec() && obj.test(VEC_EMBEDDING_TYPE);
                final Obj rawObj = isAlreadyEmbedded ? obj.asRec().at(OBJ) : obj;
                // a document that carries no embedding is embedded by the model the space's embedq names, and by the
                // config's embedding function when the embedq names none
                final Optional<vecEmbedQ> named = isAlreadyEmbedded
                        ? Optional.empty()
                        : this.at(uri(QPROC))
                                .orElse(lst())
                                .asLst()
                                .<QProc>elements()
                                .filter(q -> q instanceof vecEmbedQ
                                        && !q.atDirect(uri(MODEL)).isNoObj())
                                .map(vecEmbedQ.class::cast)
                                .findFirst();
                final Obj embedded = isAlreadyEmbedded
                        ? obj.asRec().at(EMBED)
                        : named.map(q -> q.embed(obj))
                                .orElseGet(() -> this.sjvm()
                                        .embeddingFunction(f(dp.collection()))
                                        .apply(obj));
                final Rec metadata = isAlreadyEmbedded ? obj.asRec().at(META).orElse(rec0()) : rec0();
                // a failed embedding is its own failure (a model that could not be built, say), and an embedding that
                // is no lst of reals, an empty one included, is no embedding: neither is cast first (the client casts
                // each element to a real), where it would surface as a class cast naming neither. a refusal names the
                // embedding's source: the address a carried lst was written to (VEC_EMBEDDING_TYPE asks for a lst under
                // embed, so a carried non-lst is a document like any other), the model the embedq names, or the
                // config's function
                if (embedded.isFail()) throw embedded.asFail().asException();
                if (!isEmbedding(embedded))
                    throw isAlreadyEmbedded
                            ? MTronException.of(
                                    "the embedding written to %s is %s, not an embedding", pattern, embedded)
                            : named.isPresent()
                                    ? MTronException.of(
                                            "the model of collection %s answered %s, not an embedding",
                                            dp.collection(), embedded)
                                    : MTronException.of(
                                            "the embedding function of collection %s answered %s, not an embedding",
                                            dp.collection(), embedded);
                // the document was admitted to its collection's type before typeq judged the write (admit), and before
                // the write creates the collection: an empty collection infers a type with no fields, which would take
                // every field of a record as optional
                final fURI collId = resolveCollectionId(dp.collection(), true);
                final VectorDBClient.EntityData entity =
                        new VectorDBClient.EntityData(f(id), rawObj, metadata, embedded.asLst());
                this.sjvm().upsert(collId, f(dp.collection()), entity);
                LOG.debug("wrote: %s => %s", collId, entity);
                return obj;
                // return pattern.hasPattern() ? obj : obj.selfVID(pattern);

            } catch (final Exception e) {
                throw MTronException.of(e);
            }
        };
    }

    // =========================================================================
    //  Similarity query
    // =========================================================================

    /**
     * Query a collection for nearest neighbors of the given embedding vectors.
     * Delegates to the underlying {@link VectorDBClient#query}.
     *
     * @param collectionName  the collection to query
     * @param queryEmbeddings the query vectors
     * @param nResults        max results per query vector
     * @return one GetResult per query vector
     */
    public List<VectorDBClient.GetResult> query(
            final String collectionName, final List<Lst> queryEmbeddings, final int nResults) throws Exception {
        final fURI collId = resolveCollectionId(collectionName, false);
        return this.sjvm().query(collId, queryEmbeddings, nResults);
    }
}
