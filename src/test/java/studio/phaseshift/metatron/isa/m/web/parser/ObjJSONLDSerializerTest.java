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

package studio.phaseshift.metatron.isa.m.web.parser;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_JSONLD_SERIALIZER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSONLD_TID;

public class ObjJSONLDSerializerTest extends AbstractMetatronTest {

    private static JsonObject jsonObject(final String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static Rec marko() {
        return rec(uri("name"), str("marko"), uri("age"), jnt(29));
    }

    private static Rec alma() {
        return rec(uri("name"), str("alma"), uri("age"), jnt(30));
    }

    @Test
    void testSingleIsOneSerializerAtItsAddress() {
        assertSame(ObjJSONLDSerializer.single(), ObjJSONLDSerializer.single(), "one serializer");
        assertEquals(ObjJSONLDSerializer.OBJ_JSONLD_SERIALIZER_TID, ObjJSONLDSerializer.single().tid());
        assertEquals(ObjJSONLDSerializer.OBJ_JSONLD_SERIALIZER_TID, ObjJSONLDSerializer.single().vid());
    }

    @Test
    void testReadStreamOfJsonObjectsIsObjsOfRecs() {
        final JsonObject first = jsonObject("{\"name\":\"marko\",\"age\":29}");
        final JsonObject second = jsonObject("{\"name\":\"alma\",\"age\":30}");
        final Obj read = ObjJSONLDSerializer.single().read(Stream.of(first, second));
        assertTrue(read.isObjs(), "many lines read as an objs: " + read);
        assertEquals(List.of(ObjJSONSerializer.single().read(first), ObjJSONSerializer.single().read(second)),
                read.stream().toList(), "each line is read by ObjJSONSerializer.single()");
        assertTrue(read.stream().allMatch(Obj::isRec), "each member is a rec");
    }

    @Test
    void testReadSingleJsonObjectIsItsRec() {
        final JsonObject json = jsonObject("{\"name\":\"marko\",\"age\":29}");
        assertEquals(ObjJSONSerializer.single().read(json), ObjJSONLDSerializer.single().read(Stream.of(json)));
    }

    @Test
    void testReadEmptyStreamIsNoObj() {
        assertEquals(noobj(), ObjJSONLDSerializer.single().read(Stream.empty()));
    }

    @Test
    void testReadNullStreamIsNoObj() {
        assertEquals(noobj(), ObjJSONLDSerializer.single().read(null));
    }

    @Test
    void testReadNullJsonObjectThrows() {
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().read(Stream.of((JsonObject) null)));
        assertTrue(thrown.getMessage().contains("not a valid json+ld object"), thrown.getMessage());
    }

    @Test
    void testReadNonRecJsonObjectThrows() {
        final JsonObject json = jsonObject("{\"_bid\":\"/m/int\",\"_tid\":{\"uri\":\"/m/int\"},\"_value\":5}");
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().read(Stream.of(json)));
        assertTrue(thrown.getMessage().contains("not a valid json+ld object"), thrown.getMessage());
    }

    @Test
    void testWriteSingleRecIsOneJsonObject() {
        final Rec rec = marko();
        final List<JsonObject> written = ObjJSONLDSerializer.single().write(rec).toList();
        assertEquals(1, written.size());
        assertEquals(ObjJSONSerializer.single().write(rec).toString(), written.getFirst().toString(),
                "the rec is written by ObjJSONSerializer.single()");
    }

    @Test
    void testWriteObjsOfRecsKeepsOrder() {
        final Obj recs = objs(marko(), alma());
        final List<JsonObject> written = ObjJSONLDSerializer.single().write(recs).toList();
        assertEquals(List.of(ObjJSONSerializer.single().write(marko()).toString(),
                ObjJSONSerializer.single().write(alma()).toString()),
                written.stream().map(JsonObject::toString).toList());
    }

    @Test
    void testWriteNoObjIsNoLines() {
        assertEquals(List.of(), ObjJSONLDSerializer.single().write(noobj()).toList());
    }

    @Test
    void testWriteNullIsNoLines() {
        assertEquals(List.of(), ObjJSONLDSerializer.single().write(null).toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "1",
            "'x'",
            "true",
            "2.5",
            "<a/b>",
            "[1,2]",
    })
    void testWriteNonRecThrows(final String mtron) {
        final Obj obj = ObjmtronSerializer.parse(mtron).apply();
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().write(obj));
        assertTrue(thrown.getMessage().contains("not a valid json+ld object"), thrown.getMessage());
    }

    @Test
    void testWriteLstOfRecsThrows() {
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().write(lst(marko(), alma())));
        assertTrue(thrown.getMessage().contains("not a valid json+ld object"), thrown.getMessage());
    }

    @Test
    void testWriteObjsHoldingANonRecThrows() {
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().write(objs(marko(), jnt(1))));
        assertTrue(thrown.getMessage().contains("not a valid json+ld object"), thrown.getMessage());
    }

    @Test
    void testInputBytesReadsNewlineDelimitedJsonObjects() {
        final String text = "{\"name\":\"marko\",\"age\":29}\n\n{\"name\":\"alma\",\"age\":30}\n";
        final Obj read = ObjJSONLDSerializer.single().inputBytes(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)));
        assertEquals(List.of(ObjJSONSerializer.single().read(jsonObject("{\"name\":\"marko\",\"age\":29}")),
                        ObjJSONSerializer.single().read(jsonObject("{\"name\":\"alma\",\"age\":30}"))),
                read.stream().toList(), "blank lines are skipped");
    }

    @Test
    void testInputBytesMalformedLineThrowsMTronException() {
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().inputBytes(ByteBuffer.wrap("{\n".getBytes(StandardCharsets.UTF_8))));
        assertTrue(thrown.getCause() instanceof JsonSyntaxException, String.valueOf(thrown.getCause()));
    }

    @Test
    void testInputBytesNonObjectLineThrows() {
        final MTronException thrown = assertThrows(MTronException.class,
                () -> ObjJSONLDSerializer.single().inputBytes(ByteBuffer.wrap("[1,2]\n".getBytes(StandardCharsets.UTF_8))));
        assertTrue(thrown.getMessage().contains("not a valid json+ld object"), thrown.getMessage());
    }

    @Test
    void testOutputBytesJoinsLinesAndReadsBack() {
        final Obj recs = objs(marko(), alma());
        final String text = new String(ObjJSONLDSerializer.single().outputBytes(recs).array(), StandardCharsets.UTF_8);
        assertEquals(ObjJSONSerializer.single().write(marko()) + "\n" + ObjJSONSerializer.single().write(alma()), text);
        assertEquals(List.of(marko(), alma()),
                ObjJSONLDSerializer.single().inputBytes(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8))).stream().toList(),
                "the lines read back as the recs");
    }

    @Test
    void testWebInstSetAddressIsTheSerializersOwn() {
        assertEquals(OBJ_JSONLD_SERIALIZER_TID, ObjJSONLDSerializer.single().vid(),
                "the registered serializer sits at its obj_jsonld address");
    }

    @Test
    void testAsJsonLdToRecs() {
        final Obj recs = ObjmtronSerializer.parse("'{\"a\":1}\n{\"b\":2}'.as(jsonld::T).as(rec{*}::T)").apply();
        assertEquals(List.of(ObjJSONSerializer.single().read(jsonObject("{\"a\":1}")),
                        ObjJSONSerializer.single().read(jsonObject("{\"b\":2}"))),
                recs.stream().toList(), "each line reads as a rec through the webInstSet as");
        // a single line: the jsonld::T predicate takes the whole text, not a first line
        final Obj single = ObjmtronSerializer.parse("'{\"a\":1}'.as(jsonld::T).as(rec{*}::T)").apply();
        assertEquals(ObjJSONSerializer.single().read(jsonObject("{\"a\":1}")), single);
    }

    @Test
    void testAsRecsToJsonLd() {
        final Obj written = ObjmtronSerializer.parse("[name=>'metatron',port=>8555].as(jsonld::T)").apply();
        assertTrue(written.isStr(), "must produce a str");
        assertEquals(WEB_JSONLD_TID, written.tid(), "must be tagged as jsonld::T");
        final Obj back = ObjmtronSerializer.parse("'" + written.strValue() + "'.as(jsonld::T).as(rec{*}::T)").apply();
        assertEquals(ObjmtronSerializer.parse("[name=>'metatron',port=>8555]").apply(), back,
                "the rec reads back through the webInstSet as");
    }

    @Test
    void testMimeDispatchesJsonLdToJsonLdSerializer() {
        assertTrue(MIME.MIMEType.APPLICATION_LD_JSON.isJsonLd());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isJsonLd());
        assertSame(ObjJSONLDSerializer.single(), MIME.MIMEType.APPLICATION_LD_JSON.serializer());
    }
}
