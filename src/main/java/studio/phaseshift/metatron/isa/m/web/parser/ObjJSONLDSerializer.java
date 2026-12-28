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
import com.google.gson.JsonSyntaxException;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.AbstractObjSerializer;
import studio.phaseshift.metatron.isa.m.web.webInstSet;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

/**
 * The JSON-LD serializer: one {@link JsonObject} per line, each line a rec read and written through
 * {@link ObjJSONSerializer#single()}. A stream of lines reads as an objs of the recs they carry (one line reads
 * as its rec, no line as noobj, as {@link #objs(Stream)} collapses them), and an objs of recs — or a single rec —
 * writes back as a stream of lines. Anything that is not a rec is not a valid JSONLD object.
 */
public class ObjJSONLDSerializer extends AbstractObjSerializer<Stream<JsonObject>> {

    public static final fURI OBJ_JSONLD_SERIALIZER_TID = webInstSet.OBJ_SERIALIZER_TID.extend("obj_jsonld");

    private static final ObjJSONLDSerializer INSTANCE = new ObjJSONLDSerializer();

    public static ObjJSONLDSerializer single() {
        return INSTANCE;
    }

    public ObjJSONLDSerializer() {
        super(OBJ_JSONLD_SERIALIZER_TID, OBJ_JSONLD_SERIALIZER_TID);
    }

    @Override
    public fURI vid() {
        return OBJ_JSONLD_SERIALIZER_TID;
    }

    @Override
    public Obj read(final Stream<JsonObject> jsonObjects) throws MTronException {
        if (null == jsonObjects) return noobj();
        return objs(jsonObjects.map(jsonObject -> {
            if (null == jsonObject) throw MTronException.of("not a valid JSONLD object: null");
            final Obj obj = ObjJSONSerializer.single().read(jsonObject);
            if (!obj.isRec()) throw MTronException.of("not a valid JSONLD object: %s", obj);
            return obj;
        }));
    }

    @Override
    public Stream<JsonObject> write(final Obj obj) throws MTronException {
        if (null == obj) return Stream.empty();
        // a single rec, an objs of recs, and noobj (no lines) all read through stream(): only a rec is valid
        return obj.stream().map(ObjJSONLDSerializer::writeOne).toList().stream();
    }

    private static JsonObject writeOne(final Obj obj) throws MTronException {
        if (!obj.isRec()) throw MTronException.of("not a valid JSONLD object: %s", obj);
        final JsonElement written = ObjJSONSerializer.single().write(obj);
        if (!written.isJsonObject()) throw MTronException.of("not a valid JSONLD object: %s", obj);
        return written.getAsJsonObject();
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) throws MTronException {
        final String text = StandardCharsets.UTF_8.decode(bytes.duplicate()).toString();
        return this.read(Arrays.stream(text.split("\\R"))
                .filter(line -> !line.isBlank())
                .map(line -> {
                    final JsonElement element;
                    try {
                        element = JsonParser.parseString(line);
                    } catch (final JsonSyntaxException e) {
                        throw MTronException.of(e);
                    }
                    if (!element.isJsonObject()) throw MTronException.of("not a valid JSONLD object: %s", line);
                    return element.getAsJsonObject();
                }));
    }

    @Override
    public ByteBuffer outputBytes(final Obj obj) throws MTronException {
        return ByteBuffer.wrap(this.write(obj).map(JsonObject::toString).collect(Collectors.joining("\n"))
                .getBytes(StandardCharsets.UTF_8));
    }
}
