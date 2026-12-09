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

import com.mongodb.client.ChangeStreamIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Aggregates;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.changestream.ChangeStreamDocument;
import com.mongodb.client.model.changestream.FullDocument;
import com.mongodb.client.model.changestream.OperationType;
import org.bson.BsonDocument;
import org.bson.BsonDocumentReader;
import org.bson.Document;
import org.bson.codecs.DecoderContext;
import org.bson.codecs.DocumentCodec;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.BaseQ;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.io.Closeable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static studio.phaseshift.metatron.Tokens.SUBQ;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet.DCMNT_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * dcmntSpaceSubQ - Subscription query for MongoDB/DocumentDB change streams
 *
 * <p>Provides real-time document change notifications using MongoDB's Change Streams feature.
 * Users can subscribe to document changes via:
 *
 * <pre>{@code
 * // Subscribe to all changes in a collection
 * mongo:users/+?subq -> |print("User changed: ${_}")
 *
 * // Subscribe to a specific document
 * mongo:users/507f1f77bcf86cd799439011?subq -> |print("Document changed: ${_}")
 *
 * // Unsubscribe
 * mongo:users/+?subq => ~
 * }</pre>
 *
 * <p>The subscription callback receives:
 * <ul>
 *   <li>For insert/update/replace: the document as a read of its address answers it (no {@code _id} field, the
 *   vid's name its {@code _id}, a value stored at the entry unwrapped); a document whose {@code _id} is null is
 *   not published</li>
 *   <li>For delete: noobj (triggers callback with noobj)</li>
 * </ul>
 *
 * <p><b>Note:</b> MongoDB Change Streams require a replica set or sharded cluster.
 * Standalone MongoDB instances do not support change streams.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class dcmntSpaceSubQ extends BaseQ implements Closeable {

    protected final dcmntSpace space;
    protected final QProc subq = QCollection.subQ();

    // Track active change stream watchers: fURI pattern -> (cursor, running flag, watcher thread)
    private final Map<fURI, WatcherHandle> activeWatchers = new ConcurrentHashMap<>();

    /**
     * A WATCH ENDS BY ITS THREAD'S STOP, never by canceling the thread's future: the watcher's lifecycle completes that
     * future when the watch returns, and a canceled one refused it as a failure on every unsubscribe
     */
    private record WatcherHandle(MongoCursor<ChangeStreamDocument<Document>> cursor, AtomicBoolean running,
                                 AbstractThread watcher) {
        void stop() {
            running.set(false);
            try {
                cursor.close();
            } catch (final Exception e) {
                // Ignore close errors
            }
            watcher.stop();
        }
    }

    public dcmntSpaceSubQ(final dcmntSpace space) {
        super(mutableMap(), SUBQ_PATTERN, DCMNT_SPACE_TID.extend(SUBQ));
        this.space = space;
        this.onWrite = new OnWrite();
        this.onRead = this.subq.onRead().get();
        this.jvm().put(uri(ON_WRITE), this.onWrite);
        this.jvm().put(uri(ON_READ), this.onRead);
        LOG.info("custom dcmntspace subq qproc initialized: %s", this);
    }

    public class OnWrite extends BaseOnWrite {

        public OnWrite() {
            super(noobj(), noobj(), noobj());
        }

        @Override
        public Optional<Obj> qlessWrite(final fURI vid, final Obj obj) {
            // Delegate to subq's qlessWrite to trigger subscription callbacks
            return subq.onWrite().flatMap(w -> w.qlessWrite(vid, obj));
        }

        @Override
        public Optional<Obj> preWrite(final fURI vid, final Obj obj) {
            LOG.trace("evaluating {{y}}prewrite{{/y}}: %s => %s", obj, vid);

            if (!vid.hasQ(SUBQ))
                return Optional.empty();
            // THE SUBSCRIPTION ANSWERS THE WRITE (2026-11-26), as the generic subq's preWrite answers it for every other
            // space: its answer was dropped, so the write went on to the store, which wrote a subscriber into a
            // document it named ("unsupported Inst type in BSON serializer") and read an unsubscribe's noobj as the
            // document's delete
            final fURI basePath = vid.basePath();
            final Optional<Obj> answer = subq.onWrite().flatMap(w -> w.preWrite(vid, obj));
            if (obj.isNoObj()) {
                // Unsubscribe: stop the change stream watcher
                final WatcherHandle handle = activeWatchers.remove(basePath);
                if (handle != null) {
                    handle.stop();
                    LOG.info("unsubscribed from change stream: {{y}}%s{{X}}", basePath);
                }
                return answer;
            }
            // Subscribe: start a change stream watcher. The routed path is taken apart as the space's own reads take it
            // (its first segment the collection): DataPath.of read feed:arenas/+ as database arenas and collection +,
            // so the watcher watched a collection named + and no subscriber heard a change
            final DataPath dp = space.dataPath(space.redirect(basePath, true));
            if (!dp.hasCollection()) {
                LOG.warn("must subscribe to a collection: %s", basePath);
                return answer;
            }
            // Don't create duplicate watchers for the same pattern
            if (activeWatchers.containsKey(basePath)) {
                LOG.debug("watcher already exists for: %s", basePath);
                return answer;
            }
            try {
                startChangeStreamWatcher(basePath, dp.collection(), dp.entry());
                LOG.info("subscribed to change stream: {{y}}%s{{X}} (collection: %s, docId: %s)",
                        basePath, dp.collection(), dp.entry());
            } catch (final Exception e) {
                LOG.error("failed to start change stream for %s: %s", basePath, e.getMessage());
            }
            return answer;
        }
    }

    /**
     * Start a background thread that watches a MongoDB change stream and dispatches events.
     */
    private void startChangeStreamWatcher(final fURI basePath, final String collectionName, final String documentId) {
        final MongoCollection<Document> collection = space.getDatabase().getCollection(collectionName);

        // Build the change stream pipeline
        final ChangeStreamIterable<Document> changeStream;

        if (documentId == null || documentId.equals("+") || documentId.equals("#")) {
            // Watch entire collection
            changeStream = collection.watch().fullDocument(FullDocument.UPDATE_LOOKUP);
        } else {
            // Watch specific document by _id
            final Object docIdFilter = parseObjectId(documentId);
            final List<Bson> pipeline = Arrays.asList(
                    Aggregates.match(Filters.eq("documentKey._id", docIdFilter))
            );
            changeStream = collection.watch(pipeline).fullDocument(FullDocument.UPDATE_LOOKUP);
        }

        final MongoCursor<ChangeStreamDocument<Document>> cursor = changeStream.iterator();
        final AtomicBoolean running = new AtomicBoolean(true);

        final studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread watcher =
                new studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread(
                        studio.phaseshift.metatron.util.CommonUtil.mutableMap(
                                uri("code"), studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt(0)),
                        studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_VIRTUAL_THREAD_TID,
                        studio.phaseshift.metatron.util.CommonUtil.mintShortUUID(
                                studio.phaseshift.metatron.furi.fURI.Singleton.f("~/thread"), true)) {
                    // THE WATCH IS THE THREAD'S ONE CYCLE, so the thread's lifecycle wraps it: its state is run while it
                    // watches and stop once it has stopped watching
                    @Override
                    protected Obj cycle() {
                        LOG.debug("change stream watcher started for: %s", basePath);
                        try {
                            while (running.get() && cursor.hasNext()) {
                                final ChangeStreamDocument<Document> change = cursor.next();
                                processChangeEvent(basePath, collectionName, change);
                            }
                        } catch (final Exception e) {
                            if (running.get()) {
                                LOG.error("change stream error for %s: %s", basePath, e.getMessage());
                            }
                        } finally {
                            running.set(false);
                            try {
                                cursor.close();
                            } catch (final Exception ignored) {
                            }
                            activeWatchers.remove(basePath);
                            LOG.debug("change stream watcher stopped for: %s", basePath);
                        }
                        return noobj();
                    }
                };
        watcher.applyAsync();
        activeWatchers.put(basePath, new WatcherHandle(cursor, running, watcher));
    }

    /**
     * Process a change stream event and dispatch to subscriptions.
     */
    private void processChangeEvent(final fURI subscriptionPath, final String collectionName,
                                    final ChangeStreamDocument<Document> change) {
        final OperationType opType = change.getOperationType();
        LOG.trace("change event: %s on %s", opType, collectionName);

        // Get the document ID
        final BsonDocument docKey = change.getDocumentKey();
        if (docKey == null) {
            LOG.debug("change event without document key, skipping");
            return;
        }

        // the vid a read gives the document, its name the _id as dcmntSpace.idToString writes it: the BSON value's own
        // toString() published another client's _id 7 at feed:arenas/BsonInt32{value=7}, which a read lists at
        // feed:arenas/7. A document whose _id is null is no entry the walk lists, so its change is not published
        final Document key = new DocumentCodec().decode(new BsonDocumentReader(docKey), DecoderContext.builder().build());
        if (null == key.get(dcmntSpace.ID_FIELD)) {
            LOG.debug("change event without _id in document key, skipping");
            return;
        }
        final fURI docVID = this.space.pattern().retractPattern().extend(collectionName).extend(dcmntSpace.idToString(key));

        // Determine the obj to send to subscribers
        final Obj obj;
        if (opType == OperationType.DELETE) {
            obj = noobj();
        } else {
            // For insert, update, replace - get the full document
            final Document fullDoc = change.getFullDocument();
            if (fullDoc != null) {
                // published as a read of docVID answers it (dcmntSpace.processDocument): readRec of the raw
                // document kept its _id as a field, read a stored value as its wrapper rec, and failed on a
                // document holding a reference, which the driver decodes as a DBRef
                obj = this.space.processDocument(fullDoc).selfVID(docVID);
            } else {
                // Fallback if full document not available
                LOG.debug("full document not available for change event on %s", docVID);
                obj = noobj();
            }
        }

        // Dispatch to subscriptions via qlessWrite
        LOG.debug("dispatching change event to %s: %s => %s", subscriptionPath, docVID, opType);
        this.onWrite.qlessWrite(docVID, obj);
    }

    /**
     * Strip the space's route prefix from a fURI to get the relative path.
     */
    private fURI stripPatternPrefix(final fURI furi) {
        if (!space.routes().isEmpty()) {
            final studio.phaseshift.metatron.isa.m.type.Uri routeTarget = (studio.phaseshift.metatron.isa.m.type.Uri) space.routes().values().iterator().next();
            final fURI prefix = routeTarget.asUri().uriValue().asNode();
            if (!prefix.path().isEmpty() && prefix.path().stream().anyMatch(s -> !s.isEmpty())) {
                return furi.removePrefix(prefix);
            }
        }
        final fURI patternBase = space.pattern().asNode();
        return furi.removePrefix(patternBase);
    }

    /**
     * Parse a string as an ObjectId, handling both hex strings and other formats.
     */
    private Object parseObjectId(final String id) {
        if (id == null) {
            return null;
        }
        if (id.matches("[0-9a-fA-F]{24}")) {
            return new ObjectId(id);
        }
        return id;
    }

    /**
     * Close all active change stream watchers.
     * Called when the space is closed.
     */
    public void close() {
        LOG.info("closing all change stream watchers (%d active)", activeWatchers.size());
        activeWatchers.values().forEach(WatcherHandle::stop);
        activeWatchers.clear();
    }
}
