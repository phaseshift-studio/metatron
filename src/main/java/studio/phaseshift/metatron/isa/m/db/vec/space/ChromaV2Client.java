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

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.stream.Collectors;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/**
 * ChromaDB v2 REST API client implementing {@link VectorDBClient}.
 * <p>
 * Targets ChromaDB &ge; 1.0 with the v2 API at
 * {@code /api/v2/tenants/default_tenant/databases/default_database/collections}.
 * Discovered via {@code META-INF/services}.
 */
public class ChromaV2Client implements VectorDBClient {

    private static final Gson GSON = new Gson();
    private static final Type LIST_MAP_TYPE = new TypeToken<List<Map<String, Object>>>() {}.getType();

    private HttpClient http;
    private fURI baseUrl;
    private fURI collectionsPath;
    private Rec embeddingFunction;

    //  Map<fURI, UUID> collectionNameMapping = new LinkedHashMap<>();

    public ChromaV2Client() {
        // service loader provider requirement
    }

    public ChromaV2Client(final fURI baseUrl, final Map<Uri, Obj> embeddingFunctions) {
        this();
        this.setup(baseUrl, embeddingFunctions);
    }

    @Override
    public void setup(final fURI baseURL, final Map<Uri, Obj> embeddingFunctions) {
        this.http = HttpClient.newHttpClient();
        this.baseUrl = baseURL.asBranch();
        this.collectionsPath = f("tenants/default_tenant/databases/default_database/collections");
        this.embeddingFunction = rec((Map) embeddingFunctions);
    }

    @Override
    public Obj embeddingFunction(final fURI collection) {
        final Obj result = this.embeddingFunction.at(f("#")); // TODO: we need a reverse map for the pattern match
        if (result.isNoObj())
            throw MTronException.of(
                    "no embedding function for collection %s\navailable embeddings: %s",
                    collection, this.embeddingFunction);
        return result;
    }

    // ---- Collection management ----

    @Override
    public List<CollectionData> listCollections() throws Exception {
        final HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl.extend(collectionsPath).toString()))
                .GET()
                .build();
        final HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw new RuntimeException("listCollections: " + resp.body());
        final List<Map<String, Object>> raw = GSON.fromJson(resp.body(), LIST_MAP_TYPE);
        return raw.stream()
                .map(m -> new CollectionData(
                        m.get("name") != null ? m.get("name").toString() : null,
                        m.get("id") != null ? f(m.get("id").toString()) : null))
                .toList();
    }

    @Override
    public CollectionData createCollection(final String name) throws Exception {
        final String body = GSON.toJson(mutableMap("name", name));
        final HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl.extend(collectionsPath).toString()))
                .header("Content-Type", MIME.MIMEType.APPLICATION_JSON.value)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        final HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw new Exception(resp.body());
        final Map<String, Object> m = GSON.fromJson(resp.body(), Map.class);
        return new CollectionData(
                m.get("name") != null ? m.get("name").toString() : name,
                m.get("id") != null ? f(m.get("id").toString()) : null);
    }

    @Override
    public CollectionData getCollection(final String name) throws Exception {
        final HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl.extend(collectionsPath).extend(name).toString()))
                .GET()
                .build();
        final HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw new Exception(resp.body());
        final Map<String, Object> m = GSON.fromJson(resp.body(), Map.class);
        return new CollectionData(
                m.get("name") != null ? m.get("name").toString() : name,
                m.get("id") != null ? f(m.get("id").toString()) : null);
    }

    @Override
    public void deleteCollection(final String name) throws Exception {
        final HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(
                        this.baseUrl.extend(this.collectionsPath).extend(name).toString()))
                .DELETE()
                .build();
        final HttpResponse<String> resp = this.http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw MTronException.of("deleteCollection: %s", resp.body());
    }

    // ---- Document operations ----

    private fURI collPath(final fURI collectionId) {
        return collectionsPath.extend(collectionId);
    }

    private Map<String, Object> createBody(final EntityData[] entities, final fURI collectionVID) {
        final List<List<Object>> aggregate = new ArrayList<>();
        aggregate.add(new ArrayList<>()); // ids
        aggregate.add(new ArrayList<>()); // docs
        aggregate.add(new ArrayList<>()); // metadata
        aggregate.add(new ArrayList<>()); // embeddings
        Arrays.stream(entities).forEach(entity -> {
            // an entity's own embedding is the one stored: the collection's embedding function embeds only an entity
            // that carries none
            final Obj embedding = null != entity.embedding()
                    ? entity.embedding()
                    : this.embeddingFunction(collectionVID).apply(entity.obj());
            aggregate.get(0).add(entity.id().toString());
            aggregate.get(1).add(ObjmtronSerializer.single().write(entity.obj()));
            aggregate
                    .get(2)
                    .add(entity.metadata()
                            .elements()
                            .collect(Collectors.toMap(
                                    r -> Str.Helper.cleanString(r.first()), r -> Str.Helper.cleanString(r.second()))));
            aggregate
                    .get(3)
                    .add(embedding.lstValue().stream()
                            .map(r -> r.asReal().realValue())
                            .toList());
        });
        final Map<String, Object> body = Map.of(
                "ids", aggregate.get(0),
                "documents", aggregate.get(1),
                "metadatas", aggregate.get(2),
                "embeddings", aggregate.get(3));
        return body;
    }

    @Override
    public void upsert(final fURI collectionId, final fURI collectionVID, final EntityData... entities)
            throws Exception {
        post(collPath(collectionId).extend("upsert").toString(), createBody(entities, collectionVID));
    }

    @Override
    public VectorDBClient.GetResult get(final fURI collectionId, final List<String> ids) throws Exception {
        final Map<String, Object> body = Map.of("ids", ids, "include", List.of("embeddings", "documents", "metadatas"));
        final String json = post(collPath(collectionId).extend("get").toString(), body);
        return GSON.fromJson(json, VectorDBClient.GetResult.class);
    }

    @Override
    public VectorDBClient.GetResult getAll(final fURI collectionId) throws Exception {
        final Map<String, Object> body = Map.of("include", List.of("embeddings", "documents", "metadatas"));
        final String json = post(collPath(collectionId).extend("get").toString(), body);
        return GSON.fromJson(json, VectorDBClient.GetResult.class);
    }

    @Override
    public List<VectorDBClient.GetResult> query(
            final fURI collectionId, final List<Lst> queryEmbeddings, final int nResults) throws Exception {
        final List<List<Float>> embs = queryEmbeddings.stream()
                .map(v -> v.lstValue().stream()
                        .map(r -> r.asReal().realValue().floatValue())
                        .toList())
                .toList();
        final Map<String, Object> body = Map.of(
                "query_embeddings", embs,
                "n_results", nResults,
                "include", List.of("embeddings", "documents", "metadatas", "distances"));
        final String json = post(collPath(collectionId).extend("query").toString(), body);

        // ChromaDB nests every result field as [[...per query vector...]].
        // Split into one flat GetResult per input query vector.
        @SuppressWarnings("unchecked")
        final Map<String, Object> raw = GSON.fromJson(json, Map.class);
        final int count = embs.size();
        final List<VectorDBClient.GetResult> results = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            final String flatJson = GSON.toJson(Map.of(
                    "ids", sliceAt(raw, "ids", i),
                    "documents", sliceAt(raw, "documents", i),
                    "metadatas", sliceAt(raw, "metadatas", i),
                    "embeddings", sliceAt(raw, "embeddings", i),
                    "distances", sliceAt(raw, "distances", i)));
            results.add(GSON.fromJson(flatJson, VectorDBClient.GetResult.class));
        }
        return results;
    }

    /**
     * ChromaDB query responses nest each field as {@code [[...per query vector]]}.
     * Extracts the inner list at index {@code i} for the given key, or an empty
     * list when the key is absent.
     */
    @SuppressWarnings("unchecked")
    private static Object sliceAt(final Map<String, Object> map, final String key, final int i) {
        final Object val = map.get(key);
        if (val instanceof List<?> outer && i < outer.size() && outer.get(i) instanceof List<?> inner) return inner;
        return val != null ? val : List.of();
    }

    @Override
    public void delete(final fURI collectionId, final List<String> ids) throws Exception {
        post(collPath(collectionId).extend("delete").toString(), Map.of("ids", ids));
    }

    @Override
    public int count(final fURI collectionId) throws Exception {
        final HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(this.baseUrl
                        .extend(collPath(collectionId))
                        .extend("count")
                        .toString()))
                .GET()
                .build();
        final HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw MTronException.of("count: %s", resp.body());
        return Integer.parseInt(resp.body().trim());
    }

    // ---- Internal ----

    private String post(final String path, final Object body) throws Exception {
        final String json = GSON.toJson(body);
        final HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl.extend(path).toString()))
                .header("Content-Type", MIME.MIMEType.APPLICATION_JSON.value)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        final HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) throw new Exception(path + ": " + resp.body());
        return resp.body();
    }
}
