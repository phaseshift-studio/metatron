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

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.MObjFactory;
import studio.phaseshift.metatron.isa.m.web.type.AbstractObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;

public class ObjJSONSerializer extends AbstractObjSerializer<JsonElement> {

    public static final String TID_KEY = "_tid";
    public static final String VID_KEY = "_vid";
    public static final String BID_KEY = "_bid";
    public static final String VALUE_KEY = "_value";

    /* the lossless form's keys (OPAQUE) Tokens has no name for: a fURI's span and point (its uri and coefficient, an
       instruction's args and body, a type's pred and ctor are Tokens.URI, COEFF, ARGS, BODY, PRED and CTOR), and an
       instruction's lambda, whose value is its language: a Java body is Inst.f's lambda, which x-mtron-ui draws {<j>} */
    private static final String SPAN_PART = "s";
    private static final String POINT_PART = "p";
    private static final String LAMBDA_PART = "lambda";
    private static final String JAVA_LAMBDA = "java";
    /* the objs this thread is writing in the lossless form, outermost first: the cycle guard's chain */
    private static final ThreadLocal<List<Obj>> WRITING = ThreadLocal.withInitial(ArrayList::new);
    /* the largest integer a JSON number carries exactly to a JavaScript reader, 2^53 - 1 */
    private static final long JSON_EXACT_INTEGER = (1L << 53) - 1;

    public static final fURI OBJ_JSON_SERIALIZER_TID = studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_JSON_SERIALIZER_TID;
    // EACH CONFIGURATION IS ITS OWN SERIALIZER AT ITS OWN ADDRESS (Marko, 2026-12-26): built once and handed out. Built
    // per call at the lossless one's address, every edit of its configuration was a write there, and every write
    // cleared the machine's type memo (eight per rec => json cast), and a read of the address answered whichever
    // configuration wrote last. A configuration is shared at its address, as an address's obj is: an edit of it is an
    // edit there, for every caller, so a caller that wants its own takes a copy at no address (schema)
    // EACH IS NAMED obj_json_<configuration>, BESIDE obj_json (Marko, 2026-12-26): a const's last segment is a bare name
    // the whole vocabulary reads, and web (/m/web's own), simple and literal name other things
    // OBJ_JSON IS THEIR TID, A NOMINAL TYPE THAT GROUPS THEM (Marko, 2026-12-26: "There is no obj_json value. It's simply
    // a nominal type (a grouping)."): no serializer is at its address, so the lossless one, there until then, is
    // obj_json_lossless. At the type's address, a resolution of the type's name read the serializer and re-typed it
    public static final fURI OBJ_JSON_LOSSLESS_VID =
            studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_SERIALIZER_TID.extend("obj_json_lossless");
    public static final fURI OBJ_JSON_SIMPLE_VID =
            studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_SERIALIZER_TID.extend("obj_json_simple");
    public static final fURI OBJ_JSON_LITERAL_VID =
            studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_SERIALIZER_TID.extend("obj_json_literal");
    public static final fURI OBJ_JSON_WEB_VID =
            studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_SERIALIZER_TID.extend("obj_json_web");

    private static final GraphittyLogger LOG = Graphitty.log(ObjJSONSerializer.class);
    private static final ObjmtronSerializer SERIALIZER = ObjmtronSerializer.single();
    private static final Pattern HEX_PATTERN = Pattern.compile("^0x[0-9a-fA-F]+$");
    // Plain decimals accepted by mParser.m_real(). Leave exponents, spans and typed values to the parser.
    private static final Pattern DECIMAL = Pattern.compile("-?(?:0|[1-9][0-9]*)\\.[0-9]+");
    private static final Pattern WORD = Pattern.compile("[a-zA-Z]+");

    public enum Density {
        TRANSPARENT,
        OPAQUE
    }

    private static final fURI KEY_DENSITY = fURI.Singleton.f("density");
    private static final fURI KEY_WRAP_URI = fURI.Singleton.f("wrap_uri");
    private static final fURI KEY_BIAS_URI = fURI.Singleton.f("bias_towards_uri");
    private static final fURI KEY_LITERAL_STR = fURI.Singleton.f("literal_str");
    private static final fURI KEY_BIAS_OBJS = fURI.Singleton.f("bias_towards_objs");
    private static final fURI KEY_SCHEMA = fURI.Singleton.f(Tokens.SCHEMA);
    public static final String LEARN = "learn";
    private static final Uri CACHE_KEY = uri(Tokens.CACHE);

    private static final InstSet CONVERSIONS = new jsonInstSet();
    private static final ObjJSONSerializer INSTANCE = new ObjJSONSerializer();
    private static final ObjJSONSerializer SIMPLE = placed(OBJ_JSON_SIMPLE_VID, s -> {
        s.at(KEY_DENSITY, uri("TRANSPARENT"), Poly.MUTABLE);
        s.at(KEY_BIAS_URI, BOOL_TRUE, Poly.MUTABLE);
        s.at(KEY_BIAS_OBJS, BOOL_FALSE, Poly.MUTABLE);
    });
    private static final ObjJSONSerializer LITERAL = placed(OBJ_JSON_LITERAL_VID, s -> {
        s.at(KEY_DENSITY, uri("TRANSPARENT"), Poly.MUTABLE);
        s.at(KEY_BIAS_URI, BOOL_TRUE, Poly.MUTABLE);
        s.at(KEY_BIAS_OBJS, BOOL_FALSE, Poly.MUTABLE);
        s.at(KEY_LITERAL_STR, BOOL_TRUE, Poly.MUTABLE);
    });
    private static final ObjJSONSerializer WEB = placed(OBJ_JSON_WEB_VID, s -> {
        s.at(KEY_DENSITY, uri("TRANSPARENT"), Poly.MUTABLE);
        s.at(KEY_WRAP_URI, BOOL_FALSE, Poly.MUTABLE);
        s.at(KEY_BIAS_URI, BOOL_FALSE, Poly.MUTABLE);
        s.at(KEY_BIAS_OBJS, BOOL_FALSE, Poly.MUTABLE);
    });

    /**
     * A configuration of the lossless serializer, edited while it is at no address (an edit there writes nothing), then
     * given its address, where the web instruction set files it among its consts.
     */
    private static ObjJSONSerializer placed(final fURI vid, final Consumer<ObjJSONSerializer> configuration) {
        final ObjJSONSerializer serializer = new ObjJSONSerializer((fURI) null);
        configuration.accept(serializer);
        serializer.address = vid;
        return (ObjJSONSerializer) serializer.selfVID(vid);
    }

    /**
     * THE ADDRESS A CONFIGURATION IS AT, WHICH NO READ RE-ANCHORS (2026-12-26): a serializer's clone is itself, so a
     * read that anchors or detaches its answer edits the shared serializer in place, which is why every serializer's
     * vid() returns its own address; read through the const access point, simple() was at no address after. A caller's
     * copy is at none.
     */
    private fURI address;

    @Override
    public fURI vid() {
        return this.address;
    }

    public static ObjJSONSerializer single() {
        return INSTANCE;
    }

    /**
     * Returns the serializer configured with "Simple" defaults (URI-biased, lossy), at {@link #OBJ_JSON_SIMPLE_VID}.
     * TRANSPARENT density means poly types (lst/objs/rec) are written as plain
     * JSON arrays/objects — no `_bid`/`_tid`/`_value` envelope.
     */
    public static ObjJSONSerializer simple() {
        return SIMPLE;
    }

    /**
     * A reader that keeps JSON strings <em>as they are written</em>.
     * <p>
     * {@link #simple()} and {@link #web()} hand an untyped string to the mtron parser, which retypes it by
     * content: {@code "11.2"} becomes a real, {@code "24.04"} a real, {@code "1.plus(2)"} an inst. That is
     * deliberate for the structures that want it, but it is lossy for a document whose fields are all strings and
     * whose strings are names — docker reports a tag as {@code "Tag":"11.2"}, and reading it as a real left the
     * image addressable only as {@code <mariadb:11.2000>}, invisibly, because a number and a string render alike
     * from the JSON face. Use this reader for such documents; the other instances keep their behaviour.
     * <p>
     * The uri bias is kept (JSON has no uri type), so a bare address is still a uri — only the mtron parse is
     * dropped. It is at {@link #OBJ_JSON_LITERAL_VID}.
     */
    public static ObjJSONSerializer literal() {
        return LITERAL;
    }

    /**
     * Whether an untyped JSON string is kept as written rather than offered to the mtron parser. Default false:
     * every existing reader keeps the behaviour its callers depend on.
     */
    private boolean literalStr() {
        return this.at(KEY_LITERAL_STR).orElse(BOOL_FALSE).boolValue();
    }

    /**
     * The serializer for plain web json (transparent, no uri wrapping, no uri bias), at {@link #OBJ_JSON_WEB_VID}.
     */
    public static ObjJSONSerializer web() {
        return WEB;
    }

    /**
     * A copy of this serializer parameterized with the tool's argument schema — a rec mapping
     * argument name (uri) to its declared type (e.g. {@code code=>code::T}).  When
     * {@link #read(JsonElement)} hits a string under a schema'd key it disambiguates
     * to the declared type instead of guessing (str/uri/code/inst), so the tools
     * above never have to "massage" a JSON string back into its mtron type. The copy is the caller's own, at no
     * address: a schema never edits a configuration the factories share, and the copy writes nothing.
     */
    public ObjJSONSerializer schema(final Rec schema) {
        final ObjJSONSerializer parameterized = this.copyForRead();
        parameterized.at(KEY_SCHEMA, schema, Poly.MUTABLE);
        return parameterized;
    }

    /** Construct an independent simple JSON reader. A supplied schema takes precedence over inferred fields. */
    public static ObjJSONSerializer of(final Rec options) {
        final Obj learn = options.at(LEARN).orElse(BOOL_TRUE);
        final Obj schema = options.at(Tokens.SCHEMA);
        if (!learn.isBool() || !schema.isNoObj() && !schema.isRec())
            throw MTronException.of("obj_json expects learn as bool and schema as rec");
        if (schema.isRec() && !schema.asRec().jvm().values().stream().allMatch(Obj::isType))
            throw MTronException.of("obj_json schema values must be types");
        final ObjJSONSerializer reader = SIMPLE.copyForRead(options.vid());
        reader.jvm().put(uri(LEARN), learn);
        if (schema.isRec()) reader.jvm().put(uri(KEY_SCHEMA), schema);
        if (learn.boolValue()) reader.jvm().put(CACHE_KEY, new JsonReadCache(reader.instset(), reader.literalStr()));
        return reader;
    }

    /** A private reader with a fresh cache. Its as() instructions close over this copy's configuration. */
    public ObjJSONSerializer learning() {
        final ObjJSONSerializer reader = this.copyForRead();
        reader.jvm().put(uri(LEARN), BOOL_TRUE);
        reader.jvm().put(CACHE_KEY, new JsonReadCache(reader.instset(), reader.literalStr()));
        return reader;
    }

    private ObjJSONSerializer copyForRead() {
        return this.copyForRead(null);
    }

    private ObjJSONSerializer copyForRead(final fURI vid) {
        final ObjJSONSerializer copy = new ObjJSONSerializer((fURI) null);
        copy.address = vid;
        copy.selfVID(vid);
        copy.jvm().putAll(this.jvm());
        copy.jvm().remove(CACHE_KEY);
        copy.jvm().remove(uri(LEARN));
        copy.jvm().put(uri(Tokens.INSTSET), jsonInstSet.bind(copy));
        return copy;
    }

    /**
     * Read a JSON string through this serializer's configuration (density, bias, and
     * any {@link #schema(Rec)}), with lenient JSON — the same entry the MIME path uses.
     */
    public Obj readString(final String json) {
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setStrictness(Strictness.LENIENT);
        return this.read(JsonParser.parseReader(reader));
    }

    private fURI schemaTid(final String key) {
        final Obj schema = this.at(KEY_SCHEMA);
        if (schema.isNoObj() || !schema.isRec()) return null;
        final Obj t = schema.asRec().at(uri(key));
        return t.isNoObj() ? null : t.tid();
    }

    private ObjJSONSerializer() {
        this(OBJ_JSON_LOSSLESS_VID);
    }

    /**
     * The lossless configuration at {@code vid}. At no address (null) it writes nothing as it is configured.
     */
    private ObjJSONSerializer(final fURI vid) {
        super(OBJ_JSON_SERIALIZER_TID, vid);
        this.address = vid;
        this.jvm().put(uri(Tokens.INSTSET), CONVERSIONS);
        this.at(KEY_DENSITY, uri("OPAQUE"), Poly.MUTABLE);
        this.at(KEY_WRAP_URI, BOOL_TRUE, Poly.MUTABLE);
        this.at(KEY_BIAS_URI, BOOL_TRUE, Poly.MUTABLE);
        this.at(KEY_BIAS_OBJS, BOOL_FALSE, Poly.MUTABLE);
    }

    private Density getDensity() {
        String d = this.at(KEY_DENSITY).orElse(uri("OPAQUE")).uriValue().toString();
        return "TRANSPARENT".equalsIgnoreCase(d) ? Density.TRANSPARENT : Density.OPAQUE;
    }

    private boolean isWrapURI() {
        return this.at(KEY_WRAP_URI).orElse(BOOL_TRUE).boolValue();
    }

    private boolean biasTowardsUri() {
        return this.at(KEY_BIAS_URI).orElse(BOOL_TRUE).boolValue();
    }

    private boolean biasTowardsObjs() {
        return this.at(KEY_BIAS_OBJS).orElse(BOOL_FALSE).boolValue();
    }

    @Override
    public Obj read(final JsonElement json) {
        final JsonReadCache cache = this.jvm().get(CACHE_KEY) instanceof JsonReadCache c ? c : null;
        if (null == cache) return this.read(json, null, null, null);
        synchronized (cache) {
            final Obj value = this.read(json, null, cache, cache.root());
            cache.publish();
            return value;
        }
    }

    private Obj read(final JsonElement json, final fURI expectedTid, final JsonReadCache cache,
                     final JsonReadCache.Field field) {
        if (null != field && null == expectedTid && !cache.literal) {
            final Obj converted = field.convert(json);
            if (null != converted) return converted;
        }
        final Obj value = this.decodeValue(json, expectedTid, cache, field);
        if (null != field) field.observe(value);
        return value;
    }

    /** Select a conversion when a field type is declared. A mismatch returns control to the ordinary reader. */
    static Function<JsonPrimitive, Obj> conversion(final fURI tid) {
        if (Tokens.INT_TID.equals(tid)) return value -> {
            if (value.isNumber() && !value.getAsString().contains(".")) return jnt(value.getAsLong());
            if (!value.isString()) return null;
            final String text = value.getAsString();
            if (text.isEmpty() || text.length() > 18 || text.charAt(0) == '0') return null;
            for (int i = 0; i < text.length(); i++)
                if (text.charAt(i) < '0' || text.charAt(i) > '9') return null;
            return jnt(Long.parseLong(text));
        };
        if (Tokens.REAL_TID.equals(tid)) return value -> {
            if (value.isNumber()) return value.getAsString().contains(".") ? real(value.getAsDouble()) : null;
            return value.isString() && DECIMAL.matcher(value.getAsString()).matches() ? real(value.getAsDouble()) : null;
        };
        if (Tokens.BOOL_TID.equals(tid)) return value -> value.isBoolean() ? bool(value.getAsBoolean()) : null;
        if (Tokens.URI_TID.equals(tid)) return value -> {
            if (!value.isString()) return null;
            final String text = value.getAsString();
            return WORD.matcher(text).matches() && !"true".equals(text) && !"false".equals(text)
                    && !"noobj".equals(text) ? uri(text) : null;
        };
        if (Tokens.STR_TID.equals(tid)) return value -> {
            if (!value.isString()) return null;
            final String text = value.getAsString();
            final int space = text.indexOf(' ');
            if (space < 1 || space + 1 == text.length() || !Character.isLetter(text.charAt(0))) return null;
            // A dot may be followed by whitespace and a call. Leave mtron syntax to the parser.
            for (int i = 1; i < text.length(); i++) {
                final char c = text.charAt(i);
                if (c != ' ' && c != ',' && c != '-' && c != '.' && c != '/' && c != ':' &&
                        !Character.isLetterOrDigit(c) && Character.getType(c) != Character.OTHER_SYMBOL) return null;
            }
            if (text.charAt(space - 1) == '.' || text.contains("::") || text.startsWith("http:")
                    || text.startsWith("https:") || text.endsWith(" ")) return null;
            final char next = text.charAt(space + 1);
            return Character.isLetterOrDigit(next) || Character.getType(next) == Character.OTHER_SYMBOL ? str(text) : null;
        };
        return null;
    }

    private Obj decodeValue(final JsonElement json, final fURI expectedTid, final JsonReadCache cache,
                            final JsonReadCache.Field field) {
        if (json.isJsonNull()) return noobj();
        // a lossless node inside a plain document (a tool argument carrying one) reads as the form it is
        if (lossless(json)) return this.decode(json);

        fURI tid = null, vid = null, bid = null;
        fURI rawTid = null;
        if (json.isJsonObject()) {
            JsonObject jo = json.getAsJsonObject();
            if (jo.has(TID_KEY)) {
                rawTid = f(jo.get(TID_KEY).getAsString());
                tid = Machine.current().memory().redirect(rawTid, true);
            }
            if (jo.has(VID_KEY)) vid = f(jo.get(VID_KEY).getAsString());
            if (jo.has(BID_KEY)) bid = Machine.current().memory().redirect(f(jo.get(BID_KEY).getAsString()), true);
        }
        // schema-declared type (tool arg) supplies the tid when the wire carries no envelope
        if (tid == null && expectedTid != null) tid = expectedTid;

        JsonElement value = json;
        if (json.isJsonObject() && json.getAsJsonObject().has(VALUE_KEY)) {
            value = json.getAsJsonObject().get(VALUE_KEY);
        } else if (json.isJsonObject() && (tid != null || vid != null || bid != null)) {
            value = json;
        }

        Obj obj = null;
        if (value.isJsonPrimitive()) {
            final JsonPrimitive jp = (JsonPrimitive) value;
            if (jp.isBoolean()) obj = bool(jp.getAsBoolean(), tid, null);
            else if (jp.isNumber()) {
                if (jp.getAsString().contains(".")) obj = real(jp.getAsDouble(), tid, null);
                else obj = jnt(jp.getAsLong(), tid, null);
            } else if (jp.isString()) {
                final String jpstr = jp.getAsString();
                if (tid != null && T(tid).isRefinementOf(STR_TYPE)) {
                    obj = str(jpstr, tid, null);
                } else if (HEX_PATTERN.matcher(jpstr).matches()) {
                    obj = bytes(ByteBuffer.wrap(HexFormat.of().parseHex(jpstr.substring(2))), tid, null);
                } else if (tid != null && T(tid).isRefinementOf(URI_TYPE)) {
                    obj = uri(fURI.Singleton.valueOf(jpstr), tid, null);
                } else if (tid != null && T(tid).isRefinementOf(CODE_TYPE)) {
                    obj = ObjmtronSerializer.parse(jpstr);
                } else if ((bid != null && T(bid).isRefinementOf(INST_TYPE)) || (tid != null && T(tid).isRefinementOf(INST_TYPE))) {
                    obj = ObjmtronSerializer.parse(jpstr);
                } else if (tid != null && T(tid).isRootType()) {
                    // #::T (any type) — the value could be anything, so hand the string straight
                    // to the mtron parser (no str/uri/code shortcut); a plain str only when it
                    // isn't parseable mtron. The parser reports that as a fail::T VALUE, not a
                    // throw, so the test is on the result.
                    obj = ObjmtronSerializer.parse(jpstr);
                    if (obj.stream().anyMatch(Obj::isFail))
                        obj = str(jpstr, tid, null);
                } else {
                    try {
                        if (Str.Helper.isQuoted(jpstr)) {
                            return str(Str.Helper.stripQuotes(jpstr));
                        } else if ((jpstr.startsWith("<") && jpstr.endsWith(">")) || jpstr.startsWith("http:") || jpstr.startsWith("https:") || jpstr.startsWith("uri::")) {
                            final String text = jpstr.startsWith("uri::") ? jpstr.substring(5) : jpstr;
                            obj = uri(fURI.Singleton.valueOf(text), tid, null);
                        } else if (literalStr()) {
                            // literal(): an untyped string is a string. Only an address is recognised, because
                            // JSON has no uri type — nothing else in JSON looks like <x> or declares a scheme.
                            if (biasTowardsUri() && !jpstr.contains(" ") && -1 == jpstr.indexOf('\n')) {
                                try {
                                    obj = uri(jpstr);
                                } catch (final Exception e) {
                                    // not every bare token is an address ("8080:80" reads as a scheme and fails)
                                    obj = str(jpstr);
                                }
                            } else
                                obj = str(jpstr);
                        } else {
                            if (tid == null && bid == null && vid == null) {
                                if (DECIMAL.matcher(jpstr).matches()) return real(Double.parseDouble(jpstr));
                                if (WORD.matcher(jpstr).matches() && !"true".equals(jpstr) && !"false".equals(jpstr) && !"noobj".equals(jpstr))
                                    return uri(jpstr);
                            }
                            // the parser reports unparseable source as a fail::T value, not a throw
                            obj = ObjmtronSerializer.parse(jpstr);
                            if (obj.stream().anyMatch(Obj::isFail)) {
                                // uri-bias only when the schema declared nothing — a declared
                                // structural type (lst/rec/etc.) means the string is a mismatch
                                // the tool should handle, not a uri to be mangled by uri-parse
                                if (tid == null && biasTowardsUri() && !jpstr.contains(" ") && -1 == jpstr.indexOf('\n'))
                                    obj = uri(jpstr);
                                else
                                    obj = str(jpstr);
                            }
                        }
                    } catch (Exception e) {
                        obj = str(jpstr);
                    }
                }
            }
        } else if (value.isJsonArray()) {
            final JsonArray ja = (JsonArray) value;
            if (bid != null && T(bid).isRefinementOf(REC_TYPE) &&
                    !ja.isEmpty() && ja.asList().stream().allMatch(e -> e.isJsonArray() && e.getAsJsonArray().size() == 2)) {
                obj = ja.asList().stream().map(e -> rel(this.read(e.getAsJsonArray().get(0), null, null, null),
                        this.read(e.getAsJsonArray().get(1), null, null, null))).collect(new CommonUtil.RecCollector(bid, vid));
            } else if (ja.size() == 2 && bid != null && Tokens.TYPE_TID.equals(bid.basePath())) {
                final fURI typeName = null != rawTid ? rawTid : tid;
                final Obj parsed = ObjmtronSerializer.parse(ObjmtronSerializer.typeName(typeName) + "::T");
                obj = parsed.isObjCall() ? ((Call) parsed).tryToInst() : parsed;
            } else {
                List<Obj> list = new ArrayList<>();
                for (final JsonElement j : ja) list.add(this.read(j, null, cache, null == field ? null : field.child(list.size())));
                final boolean isLst = (bid != null && Tokens.LST_TID.equals(bid.basePath()))
                        || (bid == null && tid != null && Tokens.LST_TID.equals(tid.basePath()));
                if (isLst) {
                    obj = lst(list, tid, null);
                } else if (tid != null || bid != null) {
                    obj = objs(list);
                } else {
                    obj = lst(list, tid, null);
                }
            }
        } else if (value.isJsonObject()) {
            final JsonObject jo = (JsonObject) value;
            Map<Obj, Obj> map = new LinkedHashMap<>();
            for (var entry : jo.entrySet()) {
                final JsonReadCache.Field child = null == field ? null : field.child(entry.getKey());
                final Uri key = uri(null == child ? f(entry.getKey()) : child.name);
                map.put(key, this.read(entry.getValue(), this.schemaTid(entry.getKey()), cache, child));
            }
            obj = rec(map, tid == null ? Tokens.REC_TID : tid, null);
        }

        if (obj == null) return noobj();
        return null == vid ? obj : obj.self(obj.jvm(), obj.tid(), vid);
    }

    @Override
    public JsonElement write(final Obj obj) {
        if (null == obj || obj.isNoObj()) return JsonNull.INSTANCE;
        // THE LOSSLESS FORM NAMES ITS ROOT: an envelope even where bare JSON would do, so a reader tells the form from a
        // plain JSON document (lossless)
        if (this.getDensity() == Density.OPAQUE) return this.envelope(obj);

        JsonElement element;
        // a CAUGHT fail is a fail too (isFail() answers false for it), and it is the form a transport sends: json carries
        // only its message, lossy as json is, but it must carry something or the reply is never sent at all
        if (obj.isFail() || obj.isCaughtFail()) {
            final Throwable failure = obj.failValue();
            element = new JsonPrimitive(null == failure.getMessage() ? failure.toString() : failure.getMessage());
        } else if (obj.isBytes()) element = new JsonPrimitive(obj.<Bytes>as().toHexString());
        else if (obj.isBool()) element = new JsonPrimitive(obj.boolValue());
        else if (obj.isInt()) element = new JsonPrimitive(obj.intValue());
        else if (obj.isReal()) element = new JsonPrimitive(obj.realValue());
        else if (obj.isUri()) {
            final String text = obj.uriValue().valueString();
            element = new JsonPrimitive(isWrapURI() ? "<" + text + ">" : text);
        } else if (obj.isStr()) element = new JsonPrimitive(obj.strValue());
        else if (obj.isObjCall()) element = new JsonPrimitive(SERIALIZER.write(obj.<Call>as().tryToInst()));
        else if (obj.isRel()) {
            JsonArray arr = new JsonArray();
            arr.add(write(obj.<Rel>as().first()));
            arr.add(write(obj.<Rel>as().second()));
            element = arr;
        } else if (obj.isType()) {
            JsonArray arr = new JsonArray();
            arr.add(write(obj.<Type>as().predicate()));
            arr.add(write(obj.<Type>as().constructor()));
            element = arr;
        } else if (obj.isLst() || obj.isObjs()) {
            JsonArray arr = new JsonArray();
            obj.<Iterable<Obj>>jvm().forEach(o -> arr.add(write(o)));
            element = arr;
        } else if (obj.isRec()) {
            JsonObject jo = new JsonObject();
            obj.recValue().forEach((k, v) -> jo.add(k.toCleanString(), write(v)));
            element = jo;
        } else throw MTronException.of("unsupported type: %s", obj.tid());
        return element;
    }

    // ── THE LOSSLESS FORM (OPAQUE) ────────────────────────────────────────────────────────────────────────────────
    // AN OBJ TRAVELS AS DATA, NEVER AS MTRON TEXT (Marko, 2026-12-09): one that bare JSON would lose anything of is an
    // envelope, its _bid the base type that says how its _value reads, its _tid and _vid fURIs as their parts. Bare
    // JSON is a plain int, real, bool or str that JSON carries exactly, and noobj is null. A JSON number reaches a
    // JavaScript reader as a double, so a bare int is one within 2^53 and a bare real one with a fraction (5.0 reads as
    // 5): an integral real travels in its envelope, and a number JSON cannot carry (NaN, an infinity, an int past
    // 2^53) travels there as its text. A client that only shows an obj reads its text as application/x-mtron-ui.

    /* THE LOSSLESS FORM NAMES ITS ROOT (write): an envelope whose tid is a fURI's parts, which a plain JSON document's
       never is */
    private static boolean lossless(final JsonElement json) {
        if (!json.isJsonObject()) return false;
        final JsonObject envelope = json.getAsJsonObject();
        return envelope.has(BID_KEY) && envelope.has(TID_KEY) && envelope.get(TID_KEY).isJsonObject();
    }

    /* an obj in the lossless form: bare where JSON keeps it whole, else its envelope */
    private JsonElement node(final Obj obj) {
        if (null == obj || obj.isNoObj()) return JsonNull.INSTANCE;
        if (null == obj.vid() && null != obj.tid() && obj.tid().equals(base(obj))) {
            if (obj.isBool()) return new JsonPrimitive(obj.boolValue());
            if (obj.isStr()) return new JsonPrimitive(obj.strValue());
            if (obj.isInt() && exact(obj.intValue())) return new JsonPrimitive(obj.intValue());
            if (obj.isReal() && Double.isFinite(obj.realValue()) && obj.realValue() != Math.rint(obj.realValue()))
                return new JsonPrimitive(obj.realValue());
        }
        return this.envelope(obj);
    }

    /* A MEMBER WRITTEN AS ITS BODY'S LANGUAGE: an instruction whose body, or the body of one inside it, is a lambda, or a
       rec of nothing else (ObjSerializer.Helper.isJava, read off the json) */
    private static boolean lambdaWritten(final JsonElement json) {
        if (!enveloped(json)) return false;
        final JsonObject envelope = json.getAsJsonObject();
        if (Tokens.REC_TID.toString().equals(envelope.get(BID_KEY).getAsString())) {
            final JsonArray entries = envelope.get(VALUE_KEY).getAsJsonArray();
            if (entries.isEmpty()) return false;
            for (final JsonElement entry : entries)
                if (!lambdaWritten(entry.getAsJsonArray().get(1))) return false;
            return true;
        }
        return Tokens.INST_TID.toString().equals(envelope.get(BID_KEY).getAsString()) && holdsLambda(json);
    }

    /* whether a node is, or holds, an instruction whose body is a lambda */
    private static boolean holdsLambda(final JsonElement json) {
        if (null == json || json.isJsonNull() || json.isJsonPrimitive()) return false;
        if (json.isJsonArray()) {
            for (final JsonElement item : json.getAsJsonArray())
                if (holdsLambda(item)) return true;
            return false;
        }
        if (!enveloped(json)) return false;
        final JsonElement value = json.getAsJsonObject().get(VALUE_KEY);
        if (null != value && value.isJsonObject() && value.getAsJsonObject().has(LAMBDA_PART)) return true;
        return value != null && (value.isJsonObject() ? value.getAsJsonObject().entrySet().stream()
                .anyMatch(part -> holdsLambda(part.getValue())) : holdsLambda(value));
    }

    private static boolean enveloped(final JsonElement json) {
        return null != json && json.isJsonObject() && json.getAsJsonObject().has(BID_KEY);
    }

    private static boolean exact(final long integer) {
        return integer >= -JSON_EXACT_INTEGER && integer <= JSON_EXACT_INTEGER;
    }

    /* A VALUE THAT HOLDS ITSELF HAS NO LOSSLESS JSON, as it has no mtron text: the cycle is reported, never followed
       until the stack runs out (ObjmtronSerializer.beginWrite) */
    private JsonElement envelope(final Obj obj) {
        final List<Obj> writing = WRITING.get();
        for (final Obj above : writing)
            if (above == obj) throw MTronException.of("prevented infinite recursion on %s", obj.tid());
        writing.add(obj);
        try {
            final JsonObject envelope = new JsonObject();
            envelope.addProperty(BID_KEY, base(obj).toString());
            envelope.add(TID_KEY, furi(obj.tid()));
            if (null != obj.vid()) envelope.add(VID_KEY, furi(obj.vid()));
            envelope.add(VALUE_KEY, this.value(obj));
            return envelope;
        } finally {
            writing.remove(writing.size() - 1);
        }
    }

    /* the base type an obj is: how its envelope's _value reads */
    private static fURI base(final Obj obj) {
        if (obj.isFail() || obj.isCaughtFail()) return Tokens.FAIL_TID;
        if (obj.isObjInst()) return Tokens.INST_TID;
        if (obj.isCode()) return Tokens.CODE_TID;
        if (obj.isType()) return Tokens.TYPE_TID;
        if (obj.isRel()) return Tokens.REL_TID;
        if (obj.isObjs()) return Tokens.OBJS_TID;
        if (obj.isLst()) return Tokens.LST_TID;
        if (obj.isRec()) return Tokens.REC_TID;
        if (obj.isUri()) return Tokens.URI_TID;
        if (obj.isStr()) return Tokens.STR_TID;
        if (obj.isInt()) return Tokens.INT_TID;
        if (obj.isReal()) return Tokens.REAL_TID;
        if (obj.isBool()) return Tokens.BOOL_TID;
        if (obj.isBytes()) return Tokens.BYTES_TID;
        throw MTronException.of("unsupported type: %s", obj.tid());
    }

    private JsonElement value(final Obj obj) {
        if (obj.isFail() || obj.isCaughtFail()) {
            // a caught fail writes as its fail: caught-ness has no part here, as it has no x-mtron written form (m_fail)
            final JsonArray levels = new JsonArray();
            ObjSerializer.Helper.failLevels((Fail) obj).forEach(levels::add);
            return levels;
        }
        if (obj.isObjInst()) {
            final Inst inst = obj.asInst();
            final JsonObject parts = new JsonObject();
            parts.add(Tokens.ARGS, this.node(inst.args()));
            // A BODY IS MTRON CODE OR A LAMBDA (Inst.f.isLambda, Marko 2026-12-09): code travels as its node, a lambda
            // as its language alone, for it cannot travel; the machine that reads the instruction binds its own body
            if (null != inst.f()) {
                if (inst.f().isLambda()) parts.addProperty(LAMBDA_PART, JAVA_LAMBDA);
                else parts.add(Tokens.BODY, this.node((Obj) inst.f().func()));
            }
            return parts;
        }
        if (obj.isCode()) {
            // A CODE STAYS THE CODE IT IS, even of one instruction: x-mtron writes a code by its instructions, so one of
            // one reads back as that instruction (Call.tryToInst), but data keeps the node (an arg {/m/code[else(...)]})
            final JsonArray insts = new JsonArray();
            obj.asCode().insts().forEach(inst -> insts.add(this.node(inst)));
            return insts;
        }
        if (obj.isType()) {
            // a type without a predicate or a constructor leaves that part out, which reads back as none
            final JsonObject parts = new JsonObject();
            final Call predicate = obj.<Type>as().predicate();
            final Call constructor = obj.<Type>as().constructor();
            if (null != predicate && !predicate.isNoObj()) parts.add(Tokens.PRED, this.node(predicate));
            if (null != constructor && !constructor.isNoObj()) parts.add(Tokens.CTOR, this.node(constructor));
            if (!obj.asType().insts().isEmpty()) {
                final JsonArray insts = new JsonArray();
                obj.asType().insts().forEach(inst -> insts.add(this.node(inst)));
                parts.add(Tokens.INST, insts);
            }
            return parts;
        }
        if (obj.isRel()) {
            // THE ENDS AS STORED, as x-mtron writes them: first()/second() carry the rel's point onto them, which the
            // _tid already keeps, so read through them a pointed rel's point was written twice ({2}(io=>europa) read
            // back as {2}({2}io=>{2}europa))
            final JsonArray pair = new JsonArray();
            pair.add(this.node(obj.<Rel>as().jvm().get0()));
            pair.add(this.node(obj.<Rel>as().jvm().get1()));
            return pair;
        }
        if (obj.isObjs() || obj.isLst()) {
            final JsonArray items = new JsonArray();
            obj.<Iterable<Obj>>jvm().forEach(item -> items.add(this.node(item)));
            return items;
        }
        if (obj.isRec()) {
            // A REC IS ITS ENTRIES AS PAIRS, so a key stays the obj it is ({?}host, an instruction, a str): a JSON
            // object's keys are text. A built obj's Java members are among them, each its body's language alone
            final JsonArray entries = new JsonArray();
            ObjSerializer.Helper.losslessFields(obj.asRec()).forEach((key, val) -> {
                final JsonArray entry = new JsonArray();
                entry.add(this.node(key));
                entry.add(this.node(val));
                entries.add(entry);
            });
            return entries;
        }
        if (obj.isUri()) return new JsonPrimitive(obj.uriValue().storedValueString());
        if (obj.isStr()) return new JsonPrimitive(obj.strValue());
        if (obj.isInt()) return exact(obj.intValue()) ? new JsonPrimitive(obj.intValue()) : new JsonPrimitive(Long.toString(obj.intValue()));
        if (obj.isReal())
            return Double.isFinite(obj.realValue()) ? new JsonPrimitive(obj.realValue()) : new JsonPrimitive(Double.toString(obj.realValue()));
        if (obj.isBool()) return new JsonPrimitive(obj.boolValue());
        return new JsonPrimitive(obj.<Bytes>as().toHexString());
    }

    /* A FURI AS ITS PARTS: the coefficients it carries in place, each [min, max] and left out at one, and the rest as
       its text (Marko, 2026-12-09: {3}5's tid is {uri:/m/int, p:[3,3], c:[3,3]}) */
    private static JsonObject furi(final fURI furi) {
        final JsonObject parts = new JsonObject();
        parts.addProperty(Tokens.URI, furi.s((cInt) null).p((cInt) null).toString());
        if (!furi.s().isOne()) parts.add(SPAN_PART, coefficient(furi.s()));
        if (!furi.p().isOne()) parts.add(POINT_PART, coefficient(furi.p()));
        if (!furi.c().isOne()) parts.add(Tokens.COEFF, coefficient(furi.c()));
        return parts;
    }

    private static fURI furi(final JsonElement parts) {
        final JsonObject furi = parts.getAsJsonObject();
        final fURI path = f(furi.get(Tokens.URI).getAsString());
        final fURI spanned = furi.has(SPAN_PART) ? path.s(coefficient(furi.get(SPAN_PART))) : path;
        return furi.has(POINT_PART) ? spanned.p(coefficient(furi.get(POINT_PART))) : spanned;
    }

    /* A COEFFICIENT IS [min, max] (Marko, 2026-12-09): a bound is a number, null where it is unbounded ({*} is [0,null],
       {?} is [0,1], {+} is [1,null]), or the name it carries */
    private static JsonArray coefficient(final cInt coefficient) {
        final JsonArray bounds = new JsonArray();
        bounds.add(bound(coefficient.min(), coefficient.minName()));
        bounds.add(bound(coefficient.max(), coefficient.maxName()));
        return bounds;
    }

    private static JsonElement bound(final Long value, final String name) {
        if (null != name) return new JsonPrimitive(name);
        return null == value ? JsonNull.INSTANCE : new JsonPrimitive(value);
    }

    private static cInt coefficient(final JsonElement bounds) {
        final JsonElement min = bounds.getAsJsonArray().get(0);
        final JsonElement max = bounds.getAsJsonArray().get(1);
        // a named bound reads through the coefficient's own written form (min,max), the one way cInt carries a name
        if (named(min) || named(max)) return cInt.of(boundText(min) + "," + boundText(max));
        return cInt.of(min.isJsonNull() ? null : min.getAsLong(), max.isJsonNull() ? null : max.getAsLong());
    }

    private static boolean named(final JsonElement bound) {
        return bound.isJsonPrimitive() && bound.getAsJsonPrimitive().isString();
    }

    private static String boundText(final JsonElement bound) {
        return bound.isJsonNull() ? "" : bound.getAsString();
    }

    private Obj decode(final JsonElement json) {
        if (null == json || json.isJsonNull()) return noobj();
        if (json.isJsonPrimitive()) {
            final JsonPrimitive bare = json.getAsJsonPrimitive();
            if (bare.isBoolean()) return bool(bare.getAsBoolean());
            if (bare.isNumber()) {
                final String number = bare.getAsString();
                return number.contains(".") || number.contains("e") || number.contains("E")
                        ? real(bare.getAsDouble())
                        : jnt(bare.getAsLong());
            }
            return str(bare.getAsString());
        }
        if (!json.isJsonObject())
            throw MTronException.of("a lossless node is an envelope or a bare int, real, bool or str, never %s", json);
        final JsonObject envelope = json.getAsJsonObject();
        final fURI bid = f(envelope.get(BID_KEY).getAsString());
        final fURI tid = furi(envelope.get(TID_KEY));
        final fURI vid = envelope.has(VID_KEY) ? furi(envelope.get(VID_KEY)) : null;
        final JsonElement value = envelope.get(VALUE_KEY);
        if (Tokens.FAIL_TID.equals(bid)) {
            final List<String> levels = new ArrayList<>();
            value.getAsJsonArray().forEach(level -> levels.add(level.getAsString()));
            // the cause chain built inside-out, as the mtron parser builds it (mParser.m_fail); a caught fail reads back
            // uncaught, as x-mtron reads one
            final MTronException chain = levels.reversed().stream().skip(1).reduce(MTronException.of(levels.getLast()),
                    (cause, level) -> MTronException.of(cause, level), (inner, outer) -> outer);
            // MINTED, NOT FILED (MFail.transientFail): fail() writes a frame on this machine's fail stack, and reporting,
            // not reading, gives a fail an address there. One written at a vid takes it by a clone (MFail's constructor
            // is protected), the one write a read makes
            final Fail fail = transientFail(chain);
            return null == vid ? fail : fail.vid(vid);
        }
        // EVERY OTHER OBJ IS BUILT AT ITS VID. A vid is a write to the obj's space (objCheckAndSave), made by data
        // coming into the system and by nothing mid-processing (Marko, 2026-12-09): a read builds the obj at its vid,
        // as the mtron parser does (mParser: rec(map, tid, vid)), so it is written once, with no clone. A client's
        // reply writes nothing: a transport reads one with SELF_VID bound
        if (Tokens.INST_TID.equals(bid)) {
            final JsonObject parts = value.getAsJsonObject();
            final Poly args = (Poly) this.decode(parts.get(Tokens.ARGS));
            // THE TID IS THE ONE IT WAS WRITTEN WITH: instB and instC key it again (MInst.keyed), which writes a bare
            // args into the tid of an instruction that declared none (ctor?dom=#{?} read back as ctor?dom=#{?}&args).
            // An mtron body is its obj, as the parser binds one (mParser: Inst.f.of)
            final Inst.f body = parts.has(Tokens.BODY) ? Inst.f.of(this.decode(parts.get(Tokens.BODY))) : null;
            return new MInst(Tuple.Triplet.with(args, body, noobj()), tid, vid);
        } else if (Tokens.CODE_TID.equals(bid)) {
            final List<Inst> insts = new ArrayList<>();
            value.getAsJsonArray().forEach(inst -> insts.add(this.decode(inst).asInst()));
            return new MCode(insts, tid, vid);
        } else if (Tokens.TYPE_TID.equals(bid)) {
            final JsonObject parts = value.getAsJsonObject();
            final Obj predicate = this.decode(parts.get(Tokens.PRED));
            final Obj constructor = this.decode(parts.get(Tokens.CTOR));
            // A TYPE IS WHAT ITS DATA SAYS. Written with neither a predicate nor a constructor it is a name, built with
            // the tid and vid it was written with: a count in its tid and not its vid (bool{?}::T@/m/bool), in both
            // (str{?}::T@/m/str{?}), or a name an instruction holds from before the name was defined (as/geo/line's
            // arg). Resolving it would read the definition the name has here, its tid that definition's base
            // (/phaseshift/geo/geometry), which the name never said.
            if (predicate.isNoObj() && constructor.isNoObj() && !parts.has(Tokens.INST) && null != vid)
                return MObjFactory.of().toObj(Tuple.Pair.with((Call) null, (Call) null), tid, vid, Type.class);
            // written with either it is a definition, resolved as the parser resolves one, its tid and vid then the
            // ones it was written with
            final List<Inst> insts = parts.has(Tokens.INST) ? this.decodeAll(parts.getAsJsonArray(Tokens.INST))
                    .stream().map(Obj::asInst).toList() : List.of();
            final Type type = T(Tuple.Triplet.with(predicate.isNoObj() ? null : (Call) predicate,
                            constructor.isNoObj() ? null : (Call) constructor, insts),
                    tid.s((cInt) null).p((cInt) null), vid);
            // A CLONE, NEVER self() NOR selfTID/selfVID, which write to the obj they are asked of: T answers the type
            // graph's memoized type, which they would rewrite for every reader of that name (has's #, #{?}, #{?} read
            // back as three #{?})
            return type.clone(type.jvm(), tid, null == vid ? type.vid() : vid);
        } else if (Tokens.REL_TID.equals(bid)) {
            final JsonArray pair = value.getAsJsonArray();
            return rel(this.decode(pair.get(0)), this.decode(pair.get(1)), tid, vid);
        } else if (Tokens.OBJS_TID.equals(bid)) return objs(this.decodeAll(value.getAsJsonArray()), tid, vid);
        else if (Tokens.LST_TID.equals(bid)) return lst(this.decodeAll(value.getAsJsonArray()), tid, vid);
        else if (Tokens.REC_TID.equals(bid)) {
            // A BUILT OBJ'S JAVA MEMBERS ARE ITS CONSTRUCTOR'S: written as their bodies' language alone, which no reader
            // can bind, they are derived again here (as they are from x-mtron, which leaves them out), never kept as
            // members that run nothing in place of the ones the constructor derives. The type is looked up only for a
            // rec that holds such a member
            final Map<Obj, Obj> entries = new LinkedHashMap<>();
            for (final JsonElement entry : value.getAsJsonArray()) {
                final JsonArray pair = entry.getAsJsonArray();
                if (!lambdaWritten(pair.get(1)) || !ObjSerializer.Helper.constructed(tid))
                    entries.put(this.decode(pair.get(0)), this.decode(pair.get(1)));
            }
            return rec(entries, tid, vid);
        } else if (Tokens.URI_TID.equals(bid)) return uri(fURI.Singleton.storedValueOf(value.getAsString()), tid, vid);
        else if (Tokens.STR_TID.equals(bid)) return str(value.getAsString(), tid, vid);
        else if (Tokens.INT_TID.equals(bid))
            return jnt(value.getAsJsonPrimitive().isString() ? Long.parseLong(value.getAsString()) : value.getAsLong(), tid, vid);
        else if (Tokens.REAL_TID.equals(bid))
            return real(value.getAsJsonPrimitive().isString() ? Double.parseDouble(value.getAsString()) : value.getAsDouble(), tid, vid);
        else if (Tokens.BOOL_TID.equals(bid)) return bool(value.getAsBoolean(), tid, vid);
        else if (Tokens.BYTES_TID.equals(bid))
            return bytes(ByteBuffer.wrap(HexFormat.of().parseHex(value.getAsString().substring(2))), tid, vid);
        throw MTronException.of("unsupported base type: %s", bid);
    }

    private List<Obj> decodeAll(final JsonArray items) {
        final List<Obj> objs = new ArrayList<>();
        items.forEach(item -> objs.add(this.decode(item)));
        return objs;
    }

    public static Obj parse(final String json) {
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setStrictness(Strictness.LENIENT);
        return single().read(JsonParser.parseReader(reader));
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) throws MTronException {
        JsonParser parser = new JsonParser();
        final JsonElement element = parser.parse(new String(bytes.array(), StandardCharsets.UTF_8));
        return this.read(element);
    }

    /**
     * The wire bytes for an obj. A {@code str} typed {@code json} <em>is</em> a document — a MIME document type
     * is a predicate on text, and {@code x.as(json::T)} yields exactly such a str — so its text goes out as
     * written instead of as a JSON string of it. Everything else is the JSON text of the written element:
     * {@code toString()} quotes a plain str ({@code "a/b"}) and, for a rec or lst, <em>is</em> the document.
     * {@link JsonElement#getAsString()} answers neither question — it throws on a JsonObject/JsonArray (which is
     * what a rec writes to) and would drop the quotes from a plain str.
     */
    @Override
    public ByteBuffer outputBytes(final Obj obj) throws MTronException {
        // the lossless form writes a json document as the str it is: sent raw, it read back as a rec, its tid lost
        final String json = this.getDensity() != Density.OPAQUE
                && obj.isStr() && WEB_JSON_TID.equals(Obj.Helper.specificTypeId(obj).basePath())
                ? obj.strValue()
                : this.write(obj).toString();
        return ByteBuffer.wrap(json.getBytes(StandardCharsets.UTF_8));
    }
}
