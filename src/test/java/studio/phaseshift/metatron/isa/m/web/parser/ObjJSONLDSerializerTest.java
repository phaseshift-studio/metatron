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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.InstSetProviderObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.Tokens.ZINDEX;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_JSONLD_SERIALIZER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_SERIALIZER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSONLD_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSONLD_TYPE;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;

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
    void testLearningDocument() {
        final ObjJSONLDSerializer reader = ObjJSONLDSerializer.learning();
        final Rec cache = reader.at("serializer").asRec().at("cache").asRec();
        final String text = "{\"name\":\"New Mexico\"}\n{\"name\":\"New Mexico\"}";
        assertEquals(2, reader.inputBytes(text).stream().count());
        assertEquals(jnt(0), cache.at("misses"));
        final var read = reader.instset().insts(AS_INST_TID).stream()
                .filter(cast -> WEB_JSONLD_TID.equals(cast.tid().dom().basePath())).findFirst().orElseThrow();
        final Obj rows = read.apply(str(text, WEB_JSONLD_TID, null));
        assertEquals(ObjJSONLDSerializer.single().records(text).stream().toList(), rows.stream().toList());
        assertEquals(jnt(1), cache.at("hits"));
        assertEquals(1, reader.instset().rewrites().size());
    }

    @Test
    void testCursorInstructions() {
        final InstSetProviderObj provider = ObjJSONLDSerializer.single();
        final InstSet isa = provider.instset();
        assertSame(isa, ObjJSONLDSerializer.single().at(INSTSET));
        assertEquals(1, isa.rewrites().size());
        assertEquals("1000", isa.rewrites().iterator().next().tid().q(ZINDEX));
        final Obj document = str("{\"id\":1}\n{\"id\":2}\n{\"id\":3}", WEB_JSONLD_TID, null);
        final Obj first = str("{\"id\":1}", WEB_JSON_TID, null);
        final Obj last = str("{\"id\":3}", WEB_JSON_TID, null);
        assertEquals(jnt(3), isa.insts(COUNT_INST_TID).getFirst().apply(document));
        assertEquals(first, isa.insts(TAKE_INST_TID).getFirst().args(lst(jnt(1))).apply(document));
        assertEquals(List.of(last), isa.insts(SKIP_INST_TID).getFirst().args(lst(jnt(2))).apply(document).stream().toList());
        assertEquals(last, isa.insts(TAKE_INST_TID).getFirst().args(lst(jnt(-1))).apply(document));
        assertEquals(first, isa.insts(SKIP_INST_TID).getFirst().args(lst(jnt(-2))).apply(document));
        assertEquals(str("{\"id\":2}", WEB_JSON_TID, null), isa.insts(RANGE_INST_TID).getFirst().args(lst(jnt(1))).apply(document));
        assertEquals(last, isa.insts(RANGE_INST_TID).getFirst().args(lst(jnt(2), jnt(3))).apply(document));
        assertEquals(noobj(), isa.insts(SKIP_INST_TID).getFirst().args(lst(jnt(5))).apply(document));
        assertEquals(jnt(0), isa.insts(COUNT_INST_TID).getFirst().apply(str("", WEB_JSONLD_TID, null)));
        assertEquals(2, isa.insts(AS_INST_TID).size());
    }

    @Test
    void testSingleIsOneSerializerAtItsAddress() {
        assertSame(ObjJSONLDSerializer.single(), ObjJSONLDSerializer.single(), "one serializer");
        assertEquals(OBJ_SERIALIZER_TID, ObjJSONLDSerializer.single().tid());
        assertEquals(ObjJSONLDSerializer.OBJ_JSONLD_SERIALIZER_TID, ObjJSONLDSerializer.single().vid());
    }

    @Test
    void testReadStreamOfJsonObjectsIsObjsOfRecs() {
        final JsonObject first = jsonObject("{\"name\":\"marko\",\"age\":29}");
        final JsonObject second = jsonObject("{\"name\":\"alma\",\"age\":30}");
        final Obj read = ObjJSONLDSerializer.single().read(Stream.of(first, second));
        final List<Obj> records = assertInstanceOf(LazyObjs.class, read).stream().toList();
        assertEquals(List.of(ObjJSONSerializer.single().read(first), ObjJSONSerializer.single().read(second)),
                records, "each line is read by ObjJSONSerializer.single()");
        assertTrue(records.stream().allMatch(Obj::isRec), "each member is a rec");
    }

    @Test
    void testReadClosesWithoutParsingRemainingRecords() {
        final AtomicInteger consumed = new AtomicInteger();
        final AtomicBoolean closed = new AtomicBoolean();
        final Stream<JsonObject> source = Stream.generate(() -> {
            consumed.incrementAndGet();
            return jsonObject("{\"id\":1}");
        }).limit(1000).onClose(() -> closed.set(true));
        try (final LazyObjs records = assertInstanceOf(LazyObjs.class, ObjJSONLDSerializer.single().read(source))) {
            assertEquals(2, consumed.get());
            assertEquals(jnt(1), records.take().asRec().at("id"));
            assertFalse(closed.get());
        }
        assertTrue(closed.get());
        assertEquals(2, consumed.get());
    }

    @Test
    void testReadClosesOnExhaustion() {
        final AtomicBoolean closed = new AtomicBoolean();
        final JsonObject json = jsonObject("{\"id\":1}");
        final Obj records = ObjJSONLDSerializer.single().read(Stream.of(json, json, json).onClose(() -> closed.set(true)));
        assertEquals(3, records.stream().count());
        assertTrue(closed.get());
    }

    @Test
    void testInputBytesKeepsDuplicatesAndDefersParsing() {
        final String text = "  {\"id\":1} \r\n\n  {\"id\":1} \r{\n{\"id\":3}";
        final Obj read = ObjJSONLDSerializer.single().inputBytes(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)));
        final List<Obj> lines = assertInstanceOf(LazyObjs.class, read).stream().toList();
        assertEquals(4, lines.size());
        assertEquals(str("  {\"id\":1} ", WEB_JSON_TID, null), lines.getFirst());
        assertEquals(lines.getFirst(), lines.get(1));
        assertEquals(WEB_JSON_TID, lines.get(2).tid());
        assertEquals("{", lines.get(2).strValue());
        assertEquals(str("{\"id\":3}", WEB_JSON_TID, null), lines.getLast());
    }

    @Test
    void testJsonChecksOnlyTheFirstCharacterAfterWhitespace() {
        for (final String text : List.of(" \t\r\n{", "[", "\"", "-1", "0", "9", "true", "false", "null"))
            assertEquals(text, str(text, WEB_JSON_TID, null).strValue());
        for (final String text : List.of("", " \t\r\n", "}", "+1", ".5", "undefined"))
            assertThrows(MTronException.class, () -> str(text, WEB_JSON_TID, null));
    }

    @Test
    void testSkipCountsSourceLinesBeforeParsing() {
        final String envelope = ObjJSONSerializer.single().write(marko().c(4L)).toString();
        final LazyObjs lines = assertInstanceOf(LazyObjs.class, ObjJSONLDSerializer.single().inputBytes(envelope + "\n\n{\n{}"));
        assertEquals(2, lines.skip(2));
        assertEquals(str("{}", WEB_JSON_TID, null), lines.take());
    }

    @Test
    void testReadNumericStringsAsMtronValues() {
        final Obj record = ObjmtronSerializer.parse("'{\"id\":\"42\",\"lat\":\"-36.730237029134294\"}'.as(json::T).as(rec::T)").apply();
        assertEquals(jnt(42), record.asRec().at("id"));
        assertEquals(ObjmtronSerializer.<Obj>parse("-36.730237029134294"), record.asRec().at("lat"));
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
        assertEquals(List.of(str("{\"name\":\"marko\",\"age\":29}", WEB_JSON_TID, null),
                        str("{\"name\":\"alma\",\"age\":30}", WEB_JSON_TID, null)),
                read.stream().toList(), "blank lines are skipped");
    }

    @Test
    void testOutputBytesJoinsLinesAndReadsBack() {
        final Obj recs = objs(marko(), alma());
        final String text = new String(ObjJSONLDSerializer.single().outputBytes(recs).array(), StandardCharsets.UTF_8);
        assertEquals(ObjJSONSerializer.single().write(marko()) + "\n" + ObjJSONSerializer.single().write(alma()), text);
        final Obj lines = ObjJSONLDSerializer.single().inputBytes(text);
        assertEquals(text, StandardCharsets.UTF_8.decode(ObjJSONLDSerializer.single().outputBytes(lines)).toString());
        assertEquals(List.of(marko(), alma()), ObjJSONLDSerializer.single().records(text).stream().toList());
    }

    @Test
    void testWebInstSetAddressIsTheSerializersOwn() {
        assertEquals(OBJ_JSONLD_SERIALIZER_TID, ObjJSONLDSerializer.single().vid(),
                "the registered serializer sits at its obj_jsonld address");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "'{}' % true",
            "'{}\\n' % true",
            "'{}\\n{}' % true",
            "'{}\\r\\n{}' % true",
            "'{unparsed}\\n{' % true",
            "'' % true",
            "'{' % false",
            "'[]' % false",
            "' {}' % false",
            "'{\\n{}' % false",
            "'{}\\n[]' % false",
            "'{}\\n\\n' % false"
    })
    void testJsonLdBoundary(final String text, final boolean accepted) {
        assertEquals(accepted, !WEB_JSONLD_TYPE.apply(str(text.translateEscapes())).isNoObj());
    }

    @Test
    void testAsJsonLdToRecs() {
        final Obj recs = ObjmtronSerializer.parse("'{\"a\":1}\n{\"b\":2}'.as(jsonld::T).as(rec{*}::T)").apply();
        assertEquals(List.of(ObjJSONSerializer.single().read(jsonObject("{\"a\":1}")),
                        ObjJSONSerializer.single().read(jsonObject("{\"b\":2}"))),
                recs.stream().toList(), "each line reads as a rec through the serializer conversion");
        // A single record can end at EOF.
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
                "the rec reads back through the serializer conversion");
    }

    @Test
    void testMimeDispatchesJsonLdToJsonLdSerializer() {
        assertTrue(MIME.MIMEType.APPLICATION_LD_JSON.isJsonLd());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isJsonLd());
        assertSame(ObjJSONLDSerializer.single(), MIME.MIMEType.APPLICATION_LD_JSON.serializer());
    }
}
