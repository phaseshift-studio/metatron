/*
 * metatron: a ring-oriented distributed virtual machine and language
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
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.web.type.AbstractObjSerializer;
import studio.phaseshift.metatron.isa.m.web.webInstSet;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.Tokens.SERIALIZER;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.LazyObjs.lazyObjs;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;

/**
 * Each nonblank line of a JSON-LD document contributes one {@code json::T}.
 * The instruction {@code as(rec::T)} parses its fields. The Java adapter for
 * already parsed JSON objects converts them to recs.
 */
public class ObjJSONLDSerializer extends AbstractObjSerializer<Stream<JsonObject>> {

    public static final fURI OBJ_JSONLD_SERIALIZER_TID = webInstSet.OBJ_JSONLD_SERIALIZER_TID;

    private static final ObjJSONLDSerializer INSTANCE = new ObjJSONLDSerializer();
    private static final String OTHER_BREAKS = "\r\u000B\f\u0085\u2028\u2029";

    public static ObjJSONLDSerializer single() {
        return INSTANCE;
    }

    public ObjJSONLDSerializer() {
        super(webInstSet.OBJ_SERIALIZER_TID, OBJ_JSONLD_SERIALIZER_TID);
        this.jvm().put(uri(INSTSET), new jsonldInstSet());
    }

    /** Bind the document conversions to a private line reader. Raw lines remain lazy JSON strings. */
    public static ObjJSONLDSerializer learning() {
        return new ObjJSONLDSerializer(ObjJSONSerializer.single().learning());
    }

    private ObjJSONLDSerializer(final ObjJSONSerializer reader) {
        super(webInstSet.OBJ_SERIALIZER_TID, null);
        this.jvm().put(uri(SERIALIZER), reader);
        this.jvm().put(uri(INSTSET), jsonldInstSet.bind(this));
        ((JsonReadCache) reader.at("cache")).share(this.instset());
    }

    @Override
    public fURI vid() {
        return this == INSTANCE ? OBJ_JSONLD_SERIALIZER_TID : super.vid();
    }

    @Override
    public Obj read(final Stream<JsonObject> jsonObjects) throws MTronException {
        if (null == jsonObjects) return noobj();
        final ObjJSONSerializer reader = this.jvm().get(uri(SERIALIZER)) instanceof ObjJSONSerializer json
                ? json : ObjJSONSerializer.single();
        final Iterator<Obj> records = jsonObjects.sequential().map(json -> readOne(reader, json)).iterator();
        // Validate the first record here. Once the stream is handed off, LazyObjs reports failures as members.
        try {
            records.hasNext();
        } catch (final RuntimeException e) {
            jsonObjects.close();
            throw e;
        }
        return lazyObjs(records, jsonObjects);
    }

    private static Obj readOne(final ObjJSONSerializer reader, final JsonObject jsonObject) {
        if (null == jsonObject) throw MTronException.of("not a valid json+ld object: null");
        final Obj obj = reader.read(jsonObject);
        if (!obj.isRec()) throw MTronException.of("not a valid json+ld object: %s", obj);
        return obj;
    }

    @Override
    public Stream<JsonObject> write(final Obj obj) throws MTronException {
        if (null == obj) return Stream.empty();
        // a single rec, an objs of recs, and noobj (no lines) all read through stream(): only a rec is valid
        return obj.stream().map(ObjJSONLDSerializer::writeOne).toList().stream();
    }

    private static JsonObject writeOne(final Obj obj) throws MTronException {
        if (!obj.isRec()) throw MTronException.of("not a valid json+ld object: %s", obj);
        final JsonElement written = ObjJSONSerializer.single().write(obj);
        if (!written.isJsonObject()) throw MTronException.of("not a valid json+ld object: %s", obj);
        return written.getAsJsonObject();
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) throws MTronException {
        return this.inputBytes(StandardCharsets.UTF_8.decode(bytes.duplicate()).toString());
    }

    @Override
    public Obj inputBytes(final String text) {
        final Iterator<String> lines = new Iterator<>() {
            private int from;
            private int lf = -1;

            @Override
            public boolean hasNext() {
                return this.from < text.length();
            }

            @Override
            public String next() {
                if (!this.hasNext()) throw new NoSuchElementException();
                if (this.lf < this.from) {
                    this.lf = text.indexOf('\n', this.from);
                    if (this.lf < 0) this.lf = text.length();
                }
                int end = this.lf;
                // Keep the other line breaks accepted by \\R, including a lone CR.
                for (int i = 0; i < OTHER_BREAKS.length(); i++) {
                    final int at = text.indexOf(OTHER_BREAKS.charAt(i), this.from, end);
                    if (at >= 0) end = at;
                }
                final String line = text.substring(this.from, end);
                this.from = end == text.length() ? end : end + 1;
                if (this.from == this.lf && this.lf < text.length()) this.from++;
                return line;
            }
        };
        final Iterator<String> records = IteratorUtil.stream(lines).filter(line -> !line.isBlank()).iterator();
        if (!records.hasNext()) return noobj();
        return lazyObjs(new LazyObjs.Cursor() {
            private String pending;

            @Override
            public boolean hasNext() {
                return this.pending != null || records.hasNext();
            }

            @Override
            public Obj next() {
                final String line = this.pending == null ? records.next() : this.pending;
                this.pending = null;
                return str(line, WEB_JSON_TID, null);
            }

            @Override
            public boolean skip() {
                if (this.pending != null || !records.hasNext()) return false;
                this.pending = records.next();
                if (!webInstSet.startsJson(this.pending)) return false;
                this.pending = null;
                return true;
            }
        });
    }

    /** The explicit conversion of a whole JSON-LD document to recs. */
    public Obj records(final String text) {
        return this.read(this.inputBytes(text).stream().map(line -> JsonParser.parseString(line.strValue()).getAsJsonObject()));
    }

    @Override
    public ByteBuffer outputBytes(final Obj obj) throws MTronException {
        return ByteBuffer.wrap(obj.stream().map(line -> line.isStr() && WEB_JSON_TID.equals(line.tid().basePath())
                ? line.strValue() : writeOne(line).toString()).collect(Collectors.joining("\n"))
                .getBytes(StandardCharsets.UTF_8));
    }
}
