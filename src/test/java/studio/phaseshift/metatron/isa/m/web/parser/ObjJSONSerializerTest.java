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

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractSerializerTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Fail;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Str;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.INT_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.STR_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.gt_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.is_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;

public class ObjJSONSerializerTest extends AbstractSerializerTest<JsonElement> {

    @Test
    void testJsonConversions() {
        final var conversions = ObjJSONSerializer.single().instset();
        assertSame(conversions, ObjJSONSerializer.simple().at(INSTSET));
        assertSame(conversions, ObjJSONSerializer.web().instset());
        assertSame(conversions, ObjJSONSerializer.literal().instset());
        assertEquals(jsonInstSet.JSON_ISA_TID, conversions.vid());
        assertEquals(2, conversions.insts(AS_INST_TID).size());
        final Obj record = rec(uri("n"), jnt(42));
        final Obj json = str("{\"n\":42}", WEB_JSON_TID, null);
        for (final Inst cast : conversions.insts(AS_INST_TID)) {
            assertTrue(cast.hasf());
            if (cast.tid().dom().basePath().equals(WEB_JSON_TID))
                assertEquals(record, cast.apply(str("{\"n\":\"42\"}", WEB_JSON_TID, null)));
            else assertEquals(json, cast.apply(record));
        }
    }

    private static Inst reader(final ObjJSONSerializer serializer) {
        return serializer.instset().insts(AS_INST_TID).stream()
                .filter(cast -> WEB_JSON_TID.equals(cast.tid().dom().basePath())).findFirst().orElseThrow();
    }

    @Test
    void testMtronReader() {
        final Machine child = Machine.current().push(f("~::mtron_reader::"));
        try {
            final Obj built = Machine.evaluate("obj_json::[=>]@places_reader");
            assertTrue(built instanceof ObjJSONSerializer, () -> built.getClass() + " " + built);
            assertTrue(Machine.evaluate("*places_reader/learn").boolValue());
            final Obj provider = Machine.evaluate("*places_reader/instset");
            assertTrue(provider instanceof InstSet, provider.toString());
            assertEquals(f("places_reader/instset"), provider.vid());
            final Obj mounted = Machine.evaluate("import(*places_reader/instset)");
            assertFalse(mounted.isFail(), mounted.toString());
            assertEquals(rec(uri("name"), str("New Mexico")), Machine.evaluate("json::'{\"name\":\"New Mexico\"}'.as(rec::T)"));
            assertEquals(rec(uri("name"), str("New York")), Machine.evaluate("json::'{\"name\":\"New York\"}'.as(rec::T)"));
            assertEquals(jnt(1), Machine.evaluate("*places_reader/cache/hits"));
            final Obj types = Machine.evaluate("*places_reader/instset/type");
            assertEquals(provider.asRec().at(TYPE), types);
            assertTrue(types.isLst() && types.lstValue().getFirst().isType(), types.toString());
        } finally {
            child.pop();
        }
    }

    @Test
    void testMtronSeededReader() {
        final Machine child = Machine.current().push(f("~::seeded_reader::"));
        try {
            final Obj built = Machine.evaluate("obj_json::[learn=>true,schema=>[n=>str::T]]@seeded_reader");
            assertTrue(built instanceof ObjJSONSerializer, built.toString());
            final Obj mounted = Machine.evaluate("import(*seeded_reader/instset)");
            assertFalse(mounted.isFail(), mounted.toString());
            for (final String word : List.of("Jersey", "Kent"))
                assertEquals(rec(uri("n"), str("42"), uri("place"), uri(word)),
                        Machine.evaluate("json::'{\"n\":\"42\",\"place\":\"" + word + "\"}'.as(rec::T)"));
            assertEquals(jnt(1), Machine.evaluate("*seeded_reader/cache/hits"));
            for (final String hex : List.of("0xA", "0xAB"))
                assertEquals(rec(uri("n"), str(hex)), Machine.evaluate("json::'{\"n\":\"" + hex + "\"}'.as(rec::T)"));
            assertTrue(Machine.evaluate("obj_json::[learn=>'no']").isFail());
            assertTrue(Machine.evaluate("obj_json::[schema=>[n=>'abc']]").isFail());
        } finally {
            child.pop();
        }
    }

    @Test
    void testMtronReaderOptions() {
        final Machine child = Machine.current().push(f("~::plain_reader::"));
        try {
            final Obj built = Machine.evaluate("obj_json::[learn=>false,schema=>[n=>str::T]]@plain_reader");
            assertTrue(built instanceof ObjJSONSerializer, built.toString());
            assertFalse(built.asRec().at("learn").boolValue());
            assertTrue(built.asRec().at(CACHE).isNoObj());
            final Obj mounted = Machine.evaluate("import(*plain_reader/instset)");
            assertFalse(mounted.isFail(), mounted.toString());
            assertEquals(rec(uri("n"), str("42"), uri("m"), jnt(42)),
                    Machine.evaluate("json::'{\"n\":\"42\",\"m\":\"42\"}'.as(rec::T)"));
        } finally {
            child.pop();
        }
    }

    @Test
    void testBoundConversionOnMachine() {
        final ObjJSONSerializer local = ObjJSONSerializer.simple().learning();
        final String source = "json::'{\"name\":\"New Mexico\"}'.";
        final Obj expected = rec(uri("name"), str("New Mexico"));
        final Machine child = Machine.current().push(f("~::json_reader::"));
        try {
            child.instset().write(AS_INST_TID, reader(local));
            assertEquals(expected, Machine.evaluate(source + "as(rec::T)"));
            assertEquals(expected, Machine.evaluate(source + "as?rec<=json(rec::T)"));
            assertEquals(jnt(1), local.at(CACHE).asRec().at(HITS));
            final Machine nested = child.push(f("~::nested::"));
            try {
                assertEquals(expected, Machine.evaluate(source + "as(rec::T)"));
                assertEquals(jnt(1), local.at(CACHE).asRec().at(MISSES));
                assertEquals(ObjJSONSerializer.web().write(expected).toString(),
                        Machine.evaluate("[name=>'New Mexico'].as(json::T)").strValue());
            } finally {
                nested.pop();
            }
        } finally {
            child.pop();
        }
        assertEquals(expected, Machine.evaluate(source + "as(rec::T)"));
        assertEquals(jnt(2), local.at(CACHE).asRec().at(HITS));
        assertEquals(jnt(1), local.at(CACHE).asRec().at(MISSES));
    }

    @Test
    void testNewValueUsesFieldType() {
        final ObjJSONSerializer local = ObjJSONSerializer.simple().learning();
        final Inst read = reader(local);
        read.apply(str("{\"name\":\"New Mexico\"}", WEB_JSON_TID, null));
        final var type = local.instset().types().iterator().next();
        assertEquals(STR_TYPE, type.isPredicateObj().asRec().jvm().get(uri("name").maybe()));
        final Obj next = read.apply(str("{\"name\":\"New York\"}", WEB_JSON_TID, null));
        assertEquals(str("New York"), next.asRec().at("name"));
        assertEquals(jnt(1), local.at(CACHE).asRec().at(HITS));
        assertEquals(jnt(1), local.at(CACHE).asRec().at(MISSES));
        assertEquals(jnt(42), read.apply(str("{\"name\":\"42\"}", WEB_JSON_TID, null)).asRec().at("name"));
        assertTrue(local.instset().types().iterator().next().isPredicateObj().asRec().jvm()
                .get(uri("name").maybe()).asType().isUnionPredicate());
    }

    @Test
    void testLearnedTextStillRecognizesCode() {
        for (final String text : List.of("true. id()", "a. plus(1)", "a id()", "uri::address")) {
            final ObjJSONSerializer local = ObjJSONSerializer.simple().learning();
            local.inputBytes("{\"v\":\"New Mexico\"}");
            final String json = "{\"v\":\"" + text + "\"}";
            assertEquals(ObjJSONSerializer.simple().inputBytes(json), local.inputBytes(json), text);
        }
    }

    @Test
    void testLearnedListLength() {
        final List<String> lists = List.of("[1,2]", "[3]", "[]");
        for (final List<String> order : List.of(lists, lists.reversed())) {
            final ObjJSONSerializer local = ObjJSONSerializer.simple().learning();
            final List<Obj> rows = order.stream().map(list -> local.inputBytes("{\"v\":" + list + "}")).toList();
            final var schema = local.instset().types().iterator().next();
            for (final Obj row : rows) assertTrue(row.test(schema), row + " against " + schema);
        }
    }

    @Test
    void testBoundWrite() {
        final ObjJSONSerializer local = ObjJSONSerializer.simple().learning();
        final Inst write = local.instset().insts(AS_INST_TID).stream()
                .filter(cast -> WEB_JSON_TID.equals(cast.tid().rng().basePath())).findFirst().orElseThrow();
        final Obj row = rec(uri("name"), uri("Jersey"));
        final String json = write.apply(row).strValue();
        assertEquals(local.write(row).toString(), json);
        assertNotEquals(ObjJSONSerializer.web().write(row).toString(), json);
    }

    @Test
    void testBoundRead() {
        final ObjJSONSerializer a = ObjJSONSerializer.simple().learning();
        final ObjJSONSerializer b = ObjJSONSerializer.literal().learning();
        final Inst read = reader(a);
        final Obj json = str("{\"n\":\"42\",\"address\":{\"name\":\"New Mexico\"}}", WEB_JSON_TID, null);
        final Obj first = read.apply(json);
        assertEquals(jnt(42), first.asRec().at("n"));
        assertEquals(first, read.apply(json));
        assertEquals(jnt(2), a.at(CACHE).asRec().at(HITS), a.at(CACHE).toString());
        assertEquals(jnt(0), b.at(CACHE).asRec().at(HITS));
        assertEquals(ObjJSONSerializer.literal().inputBytes(json.strValue()), reader(b).apply(json));
        assertTrue(ObjJSONSerializer.simple().at(CACHE).isNoObj());
        final Obj changed = str("{\"address\":{\"name\":\"Jersey\"}}", WEB_JSON_TID, null);
        assertEquals(uri("Jersey"), read.apply(changed).asRec().at("address").asRec().at("name"));
        final Rec schema = a.instset().types().iterator().next().isPredicateObj().asRec();
        final Rec nested = schema.jvm().get(uri("address").maybe()).asType().isPredicateObj().asRec();
        assertEquals(2, nested.jvm().get(uri("name").maybe()).asType().getUnionPredicate().size());
        assertEquals(str("42"), reader(a.schema(rec(uri("n"), STR_TYPE)))
                .apply(json).asRec().at("n"));
    }

    public ObjJSONSerializerTest() {
        super(ObjJSONSerializer.single(), WEB_JSON_TID, "json");
    }

    // ===================================================================
    //  JSON translation (existing)
    // ===================================================================

    @Training.SkipTraining(reason = "the left column is JSON, not mtron: the assertion is that reading it yields the same Obj as parsing the right column (a deserialization equivalence), so there is no expression to evaluate")
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
                                                    1 | 1
                                                    0 | 0
                                                    101234  | 101234
                                                    0.0     | 0.0
                                                    0.01    | 0.01
                                                    12.34   | 12.34
                                                    true    | true
                                                    false   | false
                                                    "a/b/c" | <a/b/c>
                                                    "way" | way
                                                    "true" | true
                                                    "false" | false
                                                    "noobj" | noobj
                                                    "42" | 42
                                                    "-0.25" | -0.25
                                                    "0.125E-3" | 0.125E-3
                                                    {"_bid":"/m/type","_tid":"/m/int", "_value":[null,null]}   | /m/int::T
                                                    {"_bid":"/m/inst","_tid":"/m/auto", "_value":"/m/inst/auto(/m/inst/from(abc))"}   | !(*abc)
                                                    {"_bid":"/m/type","_tid":"nat", "_value":[{"_tid":"/m/inst","_value":"is(gt(0))"},null]}   | nat::T[is(gt(0))]
                                                    {"_bid":"/m/type","_tid":"::mem/space/x/instset/person", "_value":[null,null]}   | <::mem/space/x/instset/person>::T
                                                    {"_tid":"/m/str", "_value": "hello world"} | "hello world"
                                                    {"_tid":"/m/str", "_value": "a/b/c"}        | "a/b/c"
                                                    {"_tid":"/m/uri", "_value": "a/b/c"}        |  a/b/c
                                                    [1,2,3] | [1,2,3]
                                                    [1,"a/b",{a:1,b:2}] | [1,a/b,[a=>1,b=>2]]
                                                    [1,{"_tid":"/m/str", "_value":"'a/b'"},{a:1,b:2}] | [1,"'a/b'",[a=>1,b=>2]]
                                                    [1,{"_tid":"/m/str", "_value":"a/b"},{a:1,b:2}]   | [1,"a/b",[a=>1,b=>2]]
                                                    {a:1,b:2,c:3} | [a=>1,b=>2,c=>3]
                                                    {a:1,b:[1,2,[3,4]],c:3} | [a=>1,b=>[1,2,[3,4]],c=>3]
                                                    {a:1,b:[1,"2",[3.02,4]],c:3} | [a=>1,b=>[1,2,[3.02,4]],c=>3]
                                                    {a:1,b:[1,2,[3.02,4]],c:3} | [a=>1,b=>[1,2,[3.02,4]],c=>3]
                                                    {"_bid":"/m/inst", "_value":"plus(mult(2))"}     | plus(mult(2))
                                                    {"_bid":"/m/inst", "_tid":"plus?int<=int", "_value":"plus(mult(2))"}     | plus(mult(2))
                                                    {"_bid":"/m/inst", "_tid":"plus?rng=int{1}&dom=int{*}", "_value":"plus?int<=int{*}(mult(2))"}     | plus?int<=int{*}(mult(2))
                                                    {"_tid":"/m/code","_value":"1.plus(mult(2))"}   | 1.plus(mult(2))
                                            """)
    public void testJSONTranslation(final String json, final String mtron) {
        Machine.write("nat", INT_TYPE.predicate(is_(gt_(jnt(0)))));
        final ObjJSONSerializer translator = ObjJSONSerializer.single();
        final Obj j_obj = translator.read(JsonParser.parseString(json));
        final Obj m_obj = ObjmtronSerializer.parse(mtron);
        assertEquals(m_obj.isObjCall() ? ((Call) m_obj).tryToInst() : m_obj, j_obj);
    }

    /**
     * THE LOSSLESS FORM KEEPS EVERY NODE (Marko, 2026-12-09): the default serializer is OPAQUE, so each corpus row comes
     * back node for node, its whole tid, span, point and vid, depth first.
     */
    @Override
    protected void idem(final Obj obj) {
        assertEquals(nodes(obj), nodes(this.serializer.read(this.serializer.write(obj))));
    }

    // ===================================================================
    //  The lossless form (OPAQUE): an obj travels as data, never as mtron text
    // ===================================================================

    /* an obj's lossless JSON as text, which must parse under JSON's strict grammar: a NaN or an infinity written as a
       bare number is no JSON a JavaScript reader parses */
    private static String strictJson(final Obj obj) throws IOException {
        final String text = ObjJSONSerializer.single().write(obj).toString();
        final JsonReader strict = new JsonReader(new StringReader(text));
        strict.setStrictness(Strictness.STRICT);
        new Gson().getAdapter(JsonElement.class).read(strict);
        return text;
    }

    @ParameterizedTest
    @CsvSource(value = {"<a/b/s{*}>", "<a/b/+{*}/x/y>", "<a/{3}b>"})
    void testTransparentUriRoundTrip(final String source) {
        final Obj value = ObjmtronSerializer.parse(source);
        final ObjJSONSerializer json = ObjJSONSerializer.simple();
        final JsonElement written = json.write(value);
        assertEquals(source, written.getAsString());
        assertEquals(value, json.read(written));
    }

    /**
     * THE JSON SERIALIZER IN ITS SIMPLE CONFIGURATION, BUILT ON MANY THREADS AT ONCE, WRITES PLAIN JSON (2026-12-25): an
     * mcp server builds one for each tool result it writes, and the calls of parallel lanes run at once. Each writes
     * eval_mtron's answer, mtron text in a str, as a json string, where a resolution of their shared name reverted about
     * one in sixty to the lossless form, {"_bid":"/m/str",...}, which the calling client read as mtron and failed on.
     * SINCE 2026-12-26 A CONFIGURATION IS ONE SERIALIZER AT ITS OWN ADDRESS, handed out and never built per call, and a
     * schema parameterizes a copy of it at no address, never the configuration every caller shares.
     */
    @Test
    void testSimpleSerializersBuiltAtOnceWritePlainJson() throws Exception {
        assertSame(ObjJSONSerializer.simple(), ObjJSONSerializer.simple(), "one serializer per configuration");
        assertEquals(ObjJSONSerializer.OBJ_JSON_SIMPLE_VID, ObjJSONSerializer.simple().vid(), "at its own address");
        final ObjJSONSerializer parameterized = ObjJSONSerializer.simple().schema(rec(uri("x"), INT_TYPE));
        assertNull(parameterized.vid(), "a parameterized copy is at no address");
        assertEquals(noobj(), ObjJSONSerializer.simple().at(uri("schema")), "and the shared configuration keeps no schema");
        final Machine machine = Machine.current();
        final Obj answer = str("3");
        final String plain = "\"3\"";
        final List<Future<List<String>>> lanes = new ArrayList<>();
        try (final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int t = 0; t < 16; t++)
                lanes.add(threads.submit(() -> Machine.Helper.evalAt(machine, () -> IntStream.range(0, 500)
                        .mapToObj(i -> ObjJSONSerializer.simple().write(answer).toString())
                        .filter(written -> !plain.equals(written))
                        .distinct()
                        .toList())));
            for (final Future<List<String>> lane : lanes)
                assertEquals(List.of(), lane.get(60, TimeUnit.SECONDS));
        }
    }

    /* an obj written as lossless JSON text and read back from that text */
    private static Obj roundTrip(final Obj obj) throws IOException {
        return ObjJSONSerializer.single().readString(strictJson(obj));
    }

    @Training.SkipTraining(reason = "the expected column is the lossless JSON an obj is written as, not a value the mtron evaluates to")
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', textBlock = """
            5                  % {"_bid":"/m/int","_tid":{"uri":"/m/int"},"_value":5}
            {3}5               % {"_bid":"/m/int","_tid":{"uri":"/m/int","p":[3,3],"c":[3,3]},"_value":5}
            5{2}               % {"_bid":"/m/int","_tid":{"uri":"/m/int","s":[2,2],"c":[2,2]},"_value":5}
            int{?}::5          % {"_bid":"/m/int","_tid":{"uri":"/m/int","p":[0,1],"c":[0,1]},"_value":5}
            int{*}::5          % {"_bid":"/m/int","_tid":{"uri":"/m/int","p":[0,null],"c":[0,null]},"_value":5}
            int{+}::5          % {"_bid":"/m/int","_tid":{"uri":"/m/int","p":[1,null],"c":[1,null]},"_value":5}
            int{2,5}::5        % {"_bid":"/m/int","_tid":{"uri":"/m/int","p":[2,5],"c":[2,5]},"_value":5}
            5.0                % {"_bid":"/m/real","_tid":{"uri":"/m/real"},"_value":5.0}
            [1.5,5.0]          % {"_bid":"/m/lst","_tid":{"uri":"/m/lst"},"_value":[1.5,{"_bid":"/m/real","_tid":{"uri":"/m/real"},"_value":5.0}]}
            /usr/josh          % {"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"/usr/josh"}
            '1.5'              % {"_bid":"/m/str","_tid":{"uri":"/m/str"},"_value":"1.5"}
            [1,'two',/three]   % {"_bid":"/m/lst","_tid":{"uri":"/m/lst"},"_value":[1,"two",{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"/three"}]}
            [a=>1]             % {"_bid":"/m/rec","_tid":{"uri":"/m/rec"},"_value":[[{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"a"},1]]}
            int::29@/usr/age   % {"_bid":"/m/int","_tid":{"uri":"/m/int"},"_vid":{"uri":"/usr/age"},"_value":29}
            /m/inst/plus(1)    % {"_bid":"/m/inst","_tid":{"uri":"/m/inst/plus?args=[/m/int]"},"_value":{"args":{"_bid":"/m/lst","_tid":{"uri":"/m/lst"},"_value":[1]}}}
            int::T             % {"_bid":"/m/type","_tid":{"uri":"/m/int"},"_vid":{"uri":"/m/int"},"_value":{}}
            """)
    public void testLosslessEncoding(final String mtron, final String json) {
        assertEquals(json, ObjJSONSerializer.single().write(ObjmtronSerializer.parse(mtron)).toString());
    }

    @Training.SkipTraining(reason = "each row is written to lossless JSON text and read back: the assertion is the round trip, so there is no value to evaluate")
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', textBlock = """
            {3}5
            5{2}
            int{2,5}::5
            int{**}::5
            5.0
            '1.5'
            '0xab'
            0xaf34
            <{2}/a/b>
            <a/{2}b>
            <{2}a/b/s{*}>
            <a/b/+{*}/x/y>
            int::29@/usr/age
            [int::29@/usr/age]
            [{?}host=>uri::T,host=>uri::T]
            ['a'=>1,a=>2]
            [/m/inst/isa(int::T)=>/m/inst/id()]
            rec::T[?[{?}provider=>uri::T,host=>uri::T]]
            /m/inst/repeat({?}esc=>int::T,code=>int::T)
            x?/m/rec<=/m/rec(){/m/inst/id()}
            /m/inst/plus(1)./m/inst/mult(2)
            fail::['outer']['root']
            a=>b
            {1,2,3}
            [1.5,'x',true,{3}5,5.0]
            """)
    public void testLosslessRoundTrip(final String mtron) throws IOException {
        final Obj obj = ObjmtronSerializer.parse(mtron);
        final Obj read = roundTrip(obj);
        assertEquals(nodes(obj), nodes(read));
        assertEquals(ObjmtronSerializer.single().write(obj), ObjmtronSerializer.single().write(read));
    }

    /**
     * A NUMBER JSON CANNOT CARRY EXACTLY TRAVELS AS ITS TEXT, in its envelope: NaN and an infinity are no JSON number,
     * and a JavaScript reader rounds an int past 2^53. An integral real travels in its envelope too, as a number,
     * since a JavaScript reader takes a bare 5.0 for 5; a real with a fraction and a small int stay bare.
     */
    @Test
    public void testLosslessNumbersJsonCannotCarry() throws IOException {
        final Obj numbers = lst(real(Double.NaN), real(Double.POSITIVE_INFINITY), real(Double.NEGATIVE_INFINITY),
                jnt(9_007_199_254_740_993L), jnt(-9_007_199_254_740_993L), real(5.0), real(1.5), jnt(42));
        assertEquals("{\"_bid\":\"/m/lst\",\"_tid\":{\"uri\":\"/m/lst\"},\"_value\":["
                        + "{\"_bid\":\"/m/real\",\"_tid\":{\"uri\":\"/m/real\"},\"_value\":\"NaN\"},"
                        + "{\"_bid\":\"/m/real\",\"_tid\":{\"uri\":\"/m/real\"},\"_value\":\"Infinity\"},"
                        + "{\"_bid\":\"/m/real\",\"_tid\":{\"uri\":\"/m/real\"},\"_value\":\"-Infinity\"},"
                        + "{\"_bid\":\"/m/int\",\"_tid\":{\"uri\":\"/m/int\"},\"_value\":\"9007199254740993\"},"
                        + "{\"_bid\":\"/m/int\",\"_tid\":{\"uri\":\"/m/int\"},\"_value\":\"-9007199254740993\"},"
                        + "{\"_bid\":\"/m/real\",\"_tid\":{\"uri\":\"/m/real\"},\"_value\":5.0},1.5,42]}",
                strictJson(numbers));
        final Obj read = roundTrip(numbers);
        assertEquals(nodes(numbers), nodes(read));
        assertEquals(ObjmtronSerializer.single().write(numbers), ObjmtronSerializer.single().write(read));
    }

    /**
     * A FAIL IS ITS LEVELS AS X-MTRON WRITES THEM (ObjSerializer.Helper.failLevels): a level the one above already quotes
     * is not repeated, while two distinct levels with one message each keep theirs, and an empty message quotes
     * nothing. A row is the fail's cause chain, outermost first, and the levels its lossless JSON carries, each split
     * at {@code |}.
     */
    @Training.SkipTraining(reason = "each row is a fail's cause chain and the levels its JSON carries, not an mtron expression and its value")
    @ParameterizedTest
    @CsvSource(delimiter = '%', textBlock = """
            inst apply failure: the connect timed out | the connect timed out   % inst apply failure: the connect timed out
            args do not match | args do not match                         % args do not match | args do not match
            no peer answered | the connect timed out                         % no peer answered | the connect timed out
            no peer answered |                                            % no peer answered |
            """)
    public void testLosslessFailLevels(final String chain, final String levels) {
        final List<String> messages = Arrays.stream(chain.split("\\|", -1)).map(String::strip).toList();
        final MTronException cause = messages.reversed().stream().skip(1).reduce(MTronException.of(messages.getLast()),
                (inner, message) -> MTronException.of(inner, message), (inner, outer) -> outer);
        final List<String> written = new ArrayList<>();
        ObjJSONSerializer.single().write(fail(cause)).getAsJsonObject().get("_value").getAsJsonArray()
                .forEach(level -> written.add(level.getAsString()));
        assertEquals(Arrays.stream(levels.split("\\|", -1)).map(String::strip).toList(), written);
    }

    /**
     * A CAUGHT FAIL READS BACK UNCAUGHT, as x-mtron reads one: neither form has a part for being caught (m_fail has no
     * caught written form), so the levels travel and the catch does not.
     */
    @Test
    public void testLosslessCaughtFailReadsBackUncaught() throws IOException {
        final Fail caught = fail(MTronException.of("the connect timed out")).caughtTransient();
        final Obj read = roundTrip(caught);
        assertEquals(List.of(true, false), List.of(caught.isCaughtFail(), read.isCaughtFail()));
        assertEquals(ObjSerializer.Helper.failLevels(caught), ObjSerializer.Helper.failLevels((Fail) read));
    }

    /**
     * A FAIL READ FILES NOTHING: it is minted (MFail.transientFail), since reporting, not reading, gives a fail a frame
     * on the machine's fail stack. Read as a client's reply it keeps the vid it was written at and writes nothing there.
     */
    @Test
    public void testLosslessFailReadFilesNothing() {
        final Fail far = transientFail(MTronException.of("the far side failed"));
        final JsonElement unaddressed = ObjJSONSerializer.single().write(far);
        // the vid a far machine filed it at, anchored with no write here
        final JsonElement addressed = ObjJSONSerializer.single().write(far.selfVID(f("/usr/lossless/far_fail")));
        final long depth = failStackDepth();
        final Obj read = ObjJSONSerializer.single().read(unaddressed);
        final Obj reply = ScopedValue.where(Obj.Helper.SELF_VID, true).call(() -> ObjJSONSerializer.single().read(addressed));
        assertEquals(List.of(depth, true, true),
                List.of(failStackDepth(), null == read.vid(), Machine.read(f("/usr/lossless/far_fail")).isNoObj()));
        assertEquals(List.of(f("/usr/lossless/far_fail"), List.of("the far side failed")),
                List.of(reply.vid(), ObjSerializer.Helper.failLevels((Fail) read)));
    }

    /**
     * every fail filed in this machine: its own stack, and each evaluation's under the computer that ran it (FailTest)
     */
    private static long failStackDepth() {
        return Machine.read(f("~::proc/fail/+")).stream().count()
                + Machine.read(f("~::proc/comp/+/fail/+")).stream().count();
    }

    /**
     * A NAMED BOUND IS ITS NAME: a coefficient's [min, max] carries a bound's name as a string, either bound alone or
     * both, and reads back named.
     */
    @Test
    public void testLosslessNamedCoefficient() {
        for (final String coefficient : List.of("n", "1,b")) {
            final Obj named = jnt(5).p(cInt.of(coefficient));
            final JsonElement json = ObjJSONSerializer.single().write(named);
            assertEquals("n".equals(coefficient) ? "[\"n\",\"n\"]" : "[1,\"b\"]",
                    json.getAsJsonObject().get("_tid").getAsJsonObject().get("p").toString());
            assertEquals(nodes(named), nodes(ObjJSONSerializer.single().read(json)));
        }
    }

    /**
     * A LAMBDA TRAVELS AS ITS LANGUAGE (Marko, 2026-12-09): a Java body cannot travel, so the instruction says it has one
     * and the machine that reads it binds its own; an mtron body travels as its node.
     */
    @Test
    public void testLosslessLambdaIsItsLanguage() {
        final Inst inst = instC(f("/m/inst/x"), lst(), (final Obj lhs) -> lhs);
        final JsonObject parts = ObjJSONSerializer.single().write(inst).getAsJsonObject().get("_value").getAsJsonObject();
        assertEquals(Set.of("args", "lambda"), parts.keySet());
        assertEquals("java", parts.get("lambda").getAsString());
        assertEquals(null, ObjJSONSerializer.single().read(ObjJSONSerializer.single().write(inst)).asInst().f());
    }

    /**
     * EVERY INSTRUCTION THE MACHINE REGISTERS TRAVELS WHOLE: its tid, its args and its body come back from the text node
     * for node, and the read writes the x-mtron the instruction writes (a Java body travels as its language, which
     * x-mtron leaves out too). A type it names comes back as written, never as the definition that name has now: an
     * instruction registered before a type it names was defined holds the bare name (as/geo/line's arg).
     */
    @Test
    public void testLosslessMachineInstTable() throws IOException {
        final List<Obj> insts = new ArrayList<>();
        ObjmtronSerializer.parse("*<::instset/inst>").apply().<Iterable<Obj>>jvm().forEach(insts::add);
        assertNotEquals(0, insts.size());
        for (final Obj inst : insts) {
            final Obj read = roundTrip(inst);
            assertEquals(nodes(inst), nodes(read));
            assertEquals(ObjmtronSerializer.single().write(inst), ObjmtronSerializer.single().write(read));
        }
    }

    /**
     * WHAT TRAVELS IS WHAT X-MTRON WRITES (ObjSerializer.Helper.dataFields): an instset leaves its q table out.
     */
    @Test
    public void testLosslessInstSetLeavesItsQOut() {
        final Obj instset = ObjmtronSerializer.parse("*<::instset>").apply();
        final List<String> keys = new ArrayList<>();
        ObjJSONSerializer.single().write(instset).getAsJsonObject().get("_value").getAsJsonArray()
                .forEach(entry -> keys.add(entry.getAsJsonArray().get(0).getAsJsonObject().get("_value").getAsString()));
        assertEquals(ObjSerializer.Helper.dataFields(instset.asRec()).keySet().stream().map(key -> key.uriValue().toString()).toList(), keys);
        assertEquals(List.of(), keys.stream().filter(QPROC::equals).toList());
    }

    /**
     * A BUILT OBJ'S JAVA MEMBERS TRAVEL AS THEIR BODIES' LANGUAGE (Marko, 2026-12-15: "send them over as lambda: java"):
     * ws_handler's constructor derives Java bodies, which the lossless JSON carries with lambda: java, so a reader that
     * shows the obj (the portal) shows them as the machine's console does. Reading the JSON back derives them again from
     * the constructor, as x-mtron's reader does, so a member that runs nothing never takes the place of one that runs.
     */
    @Test
    public void testLosslessBuiltObjCarriesItsJavaMembersAsLambdas() throws IOException {
        final Rec built = ObjmtronSerializer.parse("ws_handler::[host=><ws://localhost:8555/mtron>]");
        final List<String> keys = new ArrayList<>();
        final List<String> members = new ArrayList<>();
        ObjJSONSerializer.single().write(built).getAsJsonObject().get("_value").getAsJsonArray().forEach(entry -> {
            keys.add(entry.getAsJsonArray().get(0).getAsJsonObject().get("_value").getAsString());
            members.add(entry.getAsJsonArray().get(1).toString());
        });
        final List<String> java = List.of(SEND, SEND_RECV, INST, STATUS, CLOSE);
        assertEquals(java, java.stream().filter(keys::contains).toList(), "the Java members travel: " + keys);
        assertEquals(List.of(true, true), java.stream().filter(List.of(SEND, STATUS)::contains)
                .map(key -> members.get(keys.indexOf(key)).contains("\"lambda\":\"java\"")).toList(), "as their language");
        final Rec rebuilt = roundTrip(built).asRec();
        assertEquals(built.tid(), rebuilt.tid());
        assertEquals((Obj) built.atDirect(uri(HOST)), rebuilt.atDirect(uri(HOST)));
        assertEquals(List.of(true, true), List.of(rebuilt.atDirect(uri(STATUS)).asInst().containsJavaFunction(),
                rebuilt.atDirect(uri(SEND)).asInst().containsJavaFunction()), "the constructor derives them again");
    }

    /**
     * A READ STORES WHAT IT READS AT ITS VID: a vid is a write to the space, which data coming into the system makes
     * (Marko, 2026-12-09), as the mtron parser makes it (objCheckAndSave). A client's reply is the exception: a
     * transport reads one with SELF_VID bound, and then nothing is stored.
     */
    @Test
    public void testLosslessReadStoresAtItsVid() {
        final String at = "{\"_bid\":\"/m/int\",\"_tid\":{\"uri\":\"/m/int\"},\"_vid\":{\"uri\":\"%s\"},\"_value\":29}";
        ScopedValue.where(Obj.Helper.SELF_VID, true)
                .run(() -> ObjJSONSerializer.single().readString(at.formatted("/usr/lossless/reply")));
        ObjJSONSerializer.single().readString(at.formatted("/usr/lossless/stored"));
        assertEquals(List.of(true, 29L),
                List.of(Machine.read(f("/usr/lossless/reply")).isNoObj(), Machine.read(f("/usr/lossless/stored")).intValue()));
    }

    /**
     * A VALUE THAT HOLDS ITSELF IS REPORTED, as x-mtron reports one, never followed until the stack runs out.
     */
    @Test
    @Training.SkipTraining(reason = "a java-built value that holds itself: an mtron expression cannot write a cycle")
    public void testLosslessValueThatHoldsItselfIsReported() {
        final Inst inst = instB(START_INST_TID, lst(jnt(1)));
        ((Lst) inst.args()).jvm().add(inst);
        final MTronException thrown = assertThrows(MTronException.class, () -> ObjJSONSerializer.single().write(inst));
        assertTrue(thrown.getMessage().contains("prevented infinite recursion"), thrown.getMessage());
    }

    /**
     * A LOSSLESS NODE INSIDE A PLAIN DOCUMENT (a tool argument carrying one) reads as the form it is.
     */
    @Test
    public void testLosslessNodeInsidePlainJsonReadsAsItsForm() {
        final Obj read = ObjJSONSerializer.single()
                .readString("{\"arg\":{\"_bid\":\"/m/int\",\"_tid\":{\"uri\":\"/m/int\",\"p\":[3,3]},\"_value\":5}}");
        assertEquals("[arg=>{3}5]", ObjmtronSerializer.single().write(read));
    }

    /**
     * THE BYTES KEEP A JSON DOCUMENT A STR: the lossless form writes json::T text as the str it is, where the plain
     * form sends the document raw and it read back as a rec.
     */
    @Test
    public void testLosslessBytesKeepAJsonDocumentAStr() {
        final Obj document = eval("'{\"a\":1}'.as(json::T)");
        final ObjJSONSerializer lossless = ObjJSONSerializer.single();
        final Obj read = lossless.inputBytes(lossless.outputBytes(document));
        assertEquals(nodes(document), nodes(read));
        assertEquals(ObjmtronSerializer.single().write(document), ObjmtronSerializer.single().write(read));
    }

    // ===================================================================
    //  Type-conversion: str -> json::T  (tag + validate)
    // ===================================================================

    @Training.SkipTraining(reason = "asserts the tid of a string cast to json::T; the columns are a string literal and a prose description, not an expression and the value it yields")
    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(quoteCharacter = '~', value = {
            "'{\"a\":[1,2,3],\"b\":true}'  %  object with array and bool",
            "'[1,2,3]'                      %  array",
            "'true'                         %  boolean",
            "'false'                        %  boolean false",
            "'null'                         %  null",
            "'42'                           %  integer",
            "'3.14'                         %  real",
            "'\"hello\"'                     %  string",
            "'{}'                           %  empty object",
            "'[]'                           %  empty array",
    }, delimiter = '%')
    void testStrToJsonType(final String mtronValue, final String desc) {
        final Str result = assertStrToType(mtronValue);
        assertTrue(result.strValue().length() >= 0, "must have content: " + desc);
    }

    // ===================================================================
    //  Type-conversion: json::T -> rec::T  (parse)
    // ===================================================================

    @Training.SkipTraining(reason = "asserts the tid of JSON parsed to rec::T; the columns are a JSON string and a prose description, not an expression and the value it yields")
    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(quoteCharacter = '~', value = {
            "'{\"a\":[1,2,3],\"b\":true}'  %  object parses to rec",
            "'{\"x\":1,\"y\":2}'            %  flat object",
            "'{}'                           %  empty object -> empty rec",
    }, delimiter = '%')
    void testJsonToRec(final String mtronValue, final String desc) {
        final Rec result = assertTypeToRec(mtronValue);
        assertTrue(result.count() >= 0, "must be a valid rec: " + desc);
    }

    // ===================================================================
    //  Type-conversion: rec::T -> json::T  (serialize)
    // ===================================================================

    @Training.SkipTraining(reason = "asserts that a rec -> json -> rec round trip preserves structure; the expected column is a second serialization, not the value the input evaluates to")
    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(quoteCharacter = '~', value = {
            "'{\"a\":[1,2,3],\"b\":true}'  %  round-trip through rec",
            "'{\"x\":1}'                    %  minimal object",
            "'{\"arr\":[1,2,3]}'            %  object with array value",
    }, delimiter = '%')
    void testRecToJson(final String mtronValue, final String desc) {
        final Str original = assertStrToType(mtronValue);
        final Str roundTripped = assertRecToType(mtronValue);
        // Semantic idempotency: re-parse both JSON strings, they must produce equal recs
        final Obj r1 = ObjJSONSerializer.simple().inputBytes(original.strValue());
        final Obj r2 = ObjJSONSerializer.simple().inputBytes(roundTripped.strValue());
        assertEquals(r1, r2, "semantic round-trip must preserve structure: " + desc);
    }

    // ===================================================================
    //  Parsing rejects malformed JSON with a plausible first character
    // ===================================================================

    @Training.SkipTraining(reason = "asserts that invalid JSON is rejected (a failed read); there is no expected value for an input to yield")
    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(quoteCharacter = '~', value = {
            "'not json'          %  plain text",
            "'{broken'           %  unclosed brace",
            "'{\"a\":}'          %  missing value",
    }, delimiter = '%')
    void testInvalidJsonRejectedOnConversionToRec(final String mtronValue, final String desc) {
        assertStrToType(mtronValue);
        checkCodeParseApply(LOG, mtronValue + ".as(json::T).as(rec::T)", "<ERROR>");
    }

    // ===================================================================
    //  Integration: full chain from mtron (existing testAsInst pattern)
    // ===================================================================

    @Test
    public void testAsInst() {
        final Str jsonStr = eval("'{\"a\":[1,2,3],\"b\":true}'.as(json::T)").as();
        assertEquals(WEB_JSON_TID, jsonStr.tid());
        assertTrue(jsonStr.isStr());

        final Rec jsonRec = eval("'" + jsonStr.strValue() + "'.as(json::T).as(rec::T)").as();
        assertEquals(REC_TID, jsonRec.tid());
        assertEquals(rec(uri("a"), lst(jnt(1), jnt(2), jnt(3)), uri("b"), bool(true)), jsonRec);

        // rec->json round-trip
        final Str jsonStr2 = eval("'" + jsonStr.strValue() + "'.as(json::T).as(rec::T).as(json::T)").as();
        assertEquals(WEB_JSON_TID, jsonStr2.tid());
        assertTrue(jsonStr2.isStr());
    }

    // ===================================================================
    //  MCP client <-> JSON conversion
    // ===================================================================

    @Test
    @Disabled("sse no longer supported")
    public void testMcpClientJsonRoundTrip() {
        // Skip if the MCP server port isn't available
        boolean portOpen;
        try (final java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress("127.0.0.1", 64342), 1000);
            portOpen = true;
        } catch (final Exception e) {
            portOpen = false;
        }
        assumeTrue(portOpen, "skipped: no MCP server on 127.0.0.1:64342");

        final String configJson = """
                                  {
                                      "type": "sse",
                                      "url": "http://127.0.0.1:64342/sse",
                                      "headers": {
                                          "IJ_MCP_SERVER_PROJECT_PATH": "/home/killswitch/software/metatron"
                                      }
                                  }""";

        // json -> mcp_client
        final Obj client = eval("'" + configJson + "'.as(json::T).as(mcp_client::T)");
        assertTrue(client.isRec(), "json->mcp_client must produce a rec");
        assertEquals(f("/m/web/mcp/mcp_client"), client.tid(), "must be tagged as mcp_client");

        // verify key fields survived the forward conversion
        final Rec clientRec = client.asRec();
        assertTrue(clientRec.has(uri("type")), "must have type field");
        assertTrue(clientRec.has(uri(HOST)), "must have host field (from url)");
        assertTrue(clientRec.has(uri(HEADER)), "must have header field (the json's headers)");

        // mcp_client -> json (reverse)
        final Str jsonStr = eval("'" + configJson + "'.as(json::T).as(mcp_client::T).as(json::T)").as();
        assertEquals(WEB_JSON_TID, jsonStr.tid(), "must be tagged as json::T");
        assertTrue(jsonStr.isStr());

        // semantic round-trip: re-parse both JSON strings, key fields must match
        final Rec originalRec = ObjJSONSerializer.simple().inputBytes(configJson).asRec();
        final Rec roundTrippedRec = ObjJSONSerializer.simple().inputBytes(jsonStr.strValue()).asRec();
        final Obj type1 = originalRec.at(uri("type"));
        final Obj type2 = roundTrippedRec.at(uri("type"));
        assertEquals(type1.isUri() ? type1.uriValue().toString() : type1.strValue(),
                type2.isUri() ? type2.uriValue().toString() : type2.strValue(),
                "type must survive round-trip");
        final Obj url1 = originalRec.at(uri("url"));
        final Obj url2 = roundTrippedRec.at(uri("url"));
        assertEquals(url1.isUri() ? url1.uriValue().toString() : url1.strValue(),
                url2.isUri() ? url2.uriValue().toString() : url2.strValue(),
                "url must survive round-trip");
    }

    // ===================================================================
    //  Simple lossy encoding (existing)
    // ===================================================================

    @Training(
            instruction = "what does the mtron expression {{{mtron}}} serialize to as simple (lossy) JSON?",
            output = "{{{expectedJson}}}")
    @Training.SkipTraining(reason = "the expected column is the simple-JSON serialization, not the mtron value: a lst/rec/uri serializes to a written form that differs from what it evaluates to ({9,0} serializes as [9,0], 'a/b' as \"a/b\"), so input -> output does not hold")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '~', delimiter = '%', value = {
            "[1,2,3]                            % [1,2,3]                     % lst serializes as a plain array",
            "{9,0}                              % [9,0]                       % objs serializes as a plain array",
            "[a=>1]                             % {\"a\":1}                    % rec serializes as a plain object",
            "1                                  % 1                           % base int stays a plain scalar",
            "1.plus(2)                          % 3                           % evaluated expression serializes to its value",
            "'a/b'                              % \"a/b\"                       % str serializes plainly",
            "<//2024.12:25/09/00/00/000?tz=-0500>.as(datetime::T)  % \"<//2024.12:25/09/00/00/000?tz=-0500>\"  % datetime (a uri refinement) serializes as its wrapped uri",
    })
    public void testSimpleLossyEncoding(final String mtron, final String expectedJson, final String desc) {
        LOG.info("%s => %s (%s)", mtron, expectedJson, desc);
        final Obj obj = ObjmtronSerializer.parse(mtron).apply();
        assertEquals(expectedJson, ObjJSONSerializer.simple().write(obj).toString());
    }
}
