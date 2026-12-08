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

package studio.phaseshift.metatron.isa.m.web;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.ai.llm.llmInstSet.LLM_SKILL_TID;
import static studio.phaseshift.metatron.isa.m.ai.llm.llmInstSet.LLM_TOOL_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_MILLIS_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_TIME_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.http.handler.mcp_emulator_httpHandler.HTTP_MCP_EMULTATOR_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.http.handler.mcp_httpHandler.HTTP_MCP_HANDLER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.http.handler.mtron_httpHandler.HTTP_MTRON_HANDLER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.http.handler.web_httpHandler.WEB_HTTP_HANDLER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.http.httpClient.HTTP_CLIENT_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.http.httpServer.*;
import static studio.phaseshift.metatron.isa.m.web.space.mdns.handler.mdnsDiscovery.MDNS_DISCOVERY_TID;
import static studio.phaseshift.metatron.isa.m.web.space.stdio.handler.mcp_stdioHandler.STDIO_MCP_HANDLER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mcp_emulator_wsHandler.WS_MCP_EMULTATOR_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mcp_wsHandler.WS_MCP_HANDLER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TYPE;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.*;
import static studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder.MCP_MTRON_SERVER_TYPE;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import java.net.InetSocketAddress;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.yaml.snakeyaml.Yaml;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mSkill;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mcp.mcpClient;
import studio.phaseshift.metatron.isa.m.db.dcmnt.schema.storage.ObjBSONSerializer;
import studio.phaseshift.metatron.isa.m.type.InstSet.JREService;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MObj;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.parser.*;
import studio.phaseshift.metatron.isa.m.web.space.mdns.handler.mdnsDiscovery;
import studio.phaseshift.metatron.isa.m.web.type.*;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@JREService(vid = "/m/web")
public class webInstSet extends AbstractInstSet {

    public static final fURI WEB_ISA_TID = M_ISA_TID.extend("web");
    public static final fURI INST_TID = WEB_ISA_TID.extend("inst");
    public static final fURI MIME_TYPE_TID = WEB_ISA_TID.extend("mime");
    public static final fURI XML_TID = MIME_TYPE_TID.extend("xml");
    public static final fURI HTML_TID = MIME_TYPE_TID.extend("html");
    public static final fURI WEB_JSON_TID = MIME_TYPE_TID.extend("json");
    public static final fURI CSS_TID = MIME_TYPE_TID.extend("css");
    public static final fURI MARKDOWN_TID = MIME_TYPE_TID.extend("markdown");
    public static final fURI JAVA_TID = MIME_TYPE_TID.extend("java");
    public static final fURI YAML_TID = MIME_TYPE_TID.extend("yaml");
    public static final fURI XSV_TID = MIME_TYPE_TID.extend("xsv");
    public static final fURI CSV_TID = MIME_TYPE_TID.extend("csv");
    public static final fURI TSV_TID = MIME_TYPE_TID.extend("tsv");

    // ── Serializer types ────────────────────────────────────────────
    public static final fURI OBJ_SERIALIZER_TID = WEB_ISA_TID.extend("serializer");
    public static final fURI OBJ_MTRON_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_mtron");
    public static final fURI OBJ_SIMPLE_JSON_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_simple_json");
    public static final fURI OBJ_BSON_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_bson");
    public static final fURI OBJ_BYTE_BUFFER_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_bytebuffer");
    public static final fURI OBJ_TP3_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_tp3");
    public static final fURI OBJ_JSON_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_json");
    public static final fURI OBJ_YAML_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_yaml");
    public static final fURI OBJ_HTML_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_html");
    public static final fURI OBJ_XML_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_xml");
    public static final fURI OBJ_MARKDOWN_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_markdown");
    public static final fURI OBJ_JAVA_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_java");
    public static final fURI OBJ_RDF_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_rdf");
    public static final fURI OBJ_PLAINTEXT_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_text");
    public static final fURI OBJ_XSV_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_xsv");
    public static final fURI OBJ_ZIP_SERIALIZER_TID = OBJ_SERIALIZER_TID.extend("obj_zip");

    public static final fURI PORTAL_PAGE_TID = WEB_ISA_TID.extend("portal_page");
    public static final fURI OBJ_CARD_TID = PORTAL_PAGE_TID.extend("obj_card");

    public static Type MIME_OBJ_TYPE = TypeBuilder.build()
            .tid(URI_TID)
            .vid(MIME_TYPE_TID)
            .predicate(union_(Stream.of(MIME.MIMEType.values())
                            .map(m -> uri(m.value))
                            .toArray(Obj[]::new))
                    .tryToInst())
            .create();

    public static final Type XML_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(XML_TID)
            .predicate((lhs, inst) -> {
                try {
                    ObjXMLSerializer.parse(inst.arg(0).strValue());
                    return lhs;
                } catch (final Exception e) {
                    return noobj();
                }
            })
            .create();
    public static final Type HTML_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(HTML_TID)
            .predicate((lhs, inst) -> {
                try {
                    ObjHTMLSerializer.parse(inst.arg(0).strValue());
                    return lhs;
                } catch (final Exception e) {
                    return noobj();
                }
            })
            .create();
    public static final Type JAVA_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(JAVA_TID)
            .predicate((lhs, inst) -> {
                try {
                    ObjJavaSerializer.parse(inst.arg(0).strValue());
                    return lhs;
                } catch (final Exception e) {
                    return noobj();
                }
            })
            .create();
    public static final Type WEB_JSON_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(WEB_JSON_TID)
            .predicate((lhs, inst) -> {
                try {
                    JsonParser.parseString(inst.arg(0).strValue());
                    return lhs;
                } catch (final JsonSyntaxException e) {
                    return noobj();
                }
            })
            .create();
    public static final Type YAML_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(YAML_TID)
            .predicate((lhs, inst) -> {
                try {
                    new Yaml().load(inst.arg(0).strValue());
                    return lhs;
                } catch (final JsonSyntaxException e) {
                    return noobj();
                }
            })
            .create();
    public static final Type XSV_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(XSV_TID)
            .predicate((lhs, inst) -> {
                try {
                    ObjXSVSerializer.single().read(inst.arg(0).strValue());
                    return lhs;
                } catch (final Exception e) {
                    return noobj();
                }
            })
            .create();

    public static final Type CSV_TYPE = TypeBuilder.build()
            .tid(XSV_TID)
            .vid(CSV_TID)
            .predicate((lhs, inst) -> {
                try {
                    ObjXSVSerializer.csv().read(inst.arg(0).strValue());
                    return lhs;
                } catch (final Exception e) {
                    return noobj();
                }
            })
            .create();

    public static final Type CSS_TYPE =
            TypeBuilder.build().tid(STR_TID).vid(CSS_TID).create();
    public static final Type MARKDOWN_TYPE = TypeBuilder.build()
            .tid(STR_TID)
            .vid(MARKDOWN_TID)
            .predicate((lhs, inst) -> {
                try {
                    ObjMarkdownSerializer.parse(inst.arg(0).strValue());
                    return lhs;
                } catch (final Exception e) {
                    return noobj();
                }
            })
            .create();

    // ── Serializer type definitions ──────────────────────────────────
    public static Type OBJ_SERIALIZER_TYPE;
    public static Type OBJ_MTRON_SERIALIZER_TYPE;
    public static Type OBJ_SIMPLE_JSON_SERIALIZER_TYPE;
    public static Type OBJ_BSON_SERIALIZER_TYPE;
    public static Type OBJ_YAML_SERIALIZER_TYPE;
    public static Type OBJ_BYTE_BUFFER_SERIALIZER_TYPE;
    public static Type OBJ_XSV_SERIALIZER_TYPE;
    public static Type OBJ_ZIP_SERIALIZER_TYPE;
    public static final fURI MCP_SERVER_TID = WEB_ISA_TID.extend("mcp").extend("mcp_server");
    public static final fURI MCP_CLIENT_TID = WEB_ISA_TID.extend("mcp").extend("mcp_client");
    public static Type MCP_CLIENT_TYPE;
    public static Type MCP_SERVER_TYPE;

    // ── protocol surfaces ────────────────────────────────────────────────────
    // The lattice: protocol::T is the umbrella; http::T / ws::T are the verb vocabularies
    // ("these methods exist"), rest::T refines http::T with their meaning, and mcp / mtron /
    // stream are vocabularies of their own. A surface refines a protocol either by being vidded
    // under it (path) or by declaring it as its tid parent (Obj.testNominally).
    public static final fURI PROTOCOL_TID = WEB_ISA_TID.extend("protocol");
    public static final fURI HTTP_TID = WEB_ISA_TID.extend("http");
    public static final fURI WS_TID = WEB_ISA_TID.extend("ws");
    public static final fURI MCP_TID = WEB_ISA_TID.extend("mcp");
    public static final fURI REST_TID = WEB_ISA_TID.extend("http").extend("rest");
    public static final fURI MTRON_TID = WEB_ISA_TID.extend("mtron");
    public static final fURI STREAM_TID = WEB_ISA_TID.extend("stream");
    public static final fURI SSE_TID = WEB_ISA_TID.extend("sse");
    public static final fURI DISCOVERY_TID = WEB_ISA_TID.extend("discovery");
    public static final fURI MDNS_TID = WEB_ISA_TID.extend("mdns");
    public static final fURI ROUTE_TID = WEB_ISA_TID.extend("route");
    public static Type PROTOCOL_TYPE;
    public static Type HTTP_TYPE;
    public static Type WS_TYPE;
    public static Type MCP_TYPE;
    public static Type REST_TYPE;
    public static Type MTRON_TYPE;
    public static Type STREAM_TYPE;
    public static Type SSE_TYPE;
    public static Type DISCOVERY_TYPE;
    public static Type MDNS_TYPE;
    public static Type MDNS_DISCOVERY_TYPE;
    public static Type ROUTE_TYPE;

    public webInstSet() {
        super(mutableMap(uri(PATTERN), uri(WEB_ISA_TID.extend(ALL))), INSTSET_TID, WEB_ISA_TID);
    }

    @Override
    public void setup() {
        this.jvm()
                .putAll(mutableMap(
                        uri(CONST),
                                lst(
                                        docWrap(
                                                rec(
                                                        mutableMap(uri("remote_console"), webHelper.remoteConsole()),
                                                        REC_TID,
                                                        WEB_ISA_TID.extend("helper")),
                                                "a collection of web related utilities"),
                                        docWrap(
                                                ObjXMLSerializer.single(),
                                                "the xml serializer — parses an xml document into a rec and writes a rec back as xml: \\(\\mathrm{xml} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{xml}\\)"),
                                        docWrap(
                                                ObjHTMLSerializer.single(),
                                                "the html serializer — parses an html document into a rec and writes a rec back as html: \\(\\mathrm{html} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{html}\\)"),
                                        docWrap(
                                                ObjJSONSerializer.single(),
                                                "the json serializer — parses a json document into a rec and writes a rec back as json: \\(\\mathrm{json} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{json}\\)"),
                                        docWrap(
                                                ObjMarkdownSerializer.single(),
                                                "the markdown serializer — parses a markdown document into a rec and writes a rec back as markdown: \\(\\mathrm{markdown} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{markdown}\\)"),
                                        docWrap(
                                                ObjPlainTextSerializer.single(),
                                                "the plain text serializer — reads text as an untyped str and writes an obj back as plain text: \\(\\mathrm{text} \\leadsto \\mathrm{str}\\)"),
                                        docWrap(
                                                ObjmtronSerializer.single(),
                                                "the mtron string serializer — parses metatron source text into objs and writes objs back as metatron source: \\(\\mathrm{mtron} \\leadsto \\mathrm{obj} \\leadsto \\mathrm{mtron}\\)"),
                                        docWrap(
                                                ObjByteBufferSerializer.singleton(),
                                                "the byte buffer serializer — parses raw bytes into objs and writes objs back as raw bytes: \\(\\mathrm{bytes} \\leadsto \\mathrm{obj} \\leadsto \\mathrm{bytes}\\)"),
                                        docWrap(
                                                ObjJSONSerializer.simple(),
                                                "the json serializer in its simple configuration — transparent output (plain json arrays and objects), uri-biased and lossy: \\(\\mathrm{json} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{json}\\)"),
                                        docWrap(
                                                ObjBSONSerializer.single(),
                                                "the bson serializer — parses a bson document into a rec and writes a rec back as bson: \\(\\mathrm{bson} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{bson}\\)"),
                                        docWrap(
                                                ObjXSVSerializer.single(),
                                                "the xsv serializer — parses a {comma,tab,etc.}-separated values document into a rec and writes a rec back as xsv: \\(\\mathrm{xsv} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{xsv}\\)"),
                                        docWrap(
                                                ObjYAMLSerializer.single(),
                                                "the yaml serializer — parses a yaml document into a rec and writes a rec back as yaml: \\(\\mathrm{yaml} \\leadsto \\mathrm{rec} \\leadsto \\mathrm{yaml}\\)"),
                                        docWrap(
                                                ObjZipSerializer.single(),
                                                "the zip serializer — writes an obj as mtron source inside a zip archive and reads it back, and zips a file or directory an obj names rather than an obj of the file: \\(\\mathrm{zip} \\leadsto \\mathrm{obj} \\leadsto \\mathrm{zip}\\)")),
                        uri(TYPE),
                                lst(
                                        docWrap(
                                                MIME_OBJ_TYPE,
                                                "indicates the media type of the data as specified by RFC-9110"),
                                        docWrap(XML_TYPE, "a markup str with a root element"),
                                        docWrap(
                                                HTML_TYPE,
                                                "a markup str with an explicit html root element",
                                                "*<http://metatron.phaseshift.studio> [-- yields an html::T --]"),
                                        docWrap(WEB_JSON_TYPE, "a json document"),
                                        docWrap(YAML_TYPE, "a yaml document"),
                                        docWrap(
                                                XSV_TYPE,
                                                "an xsv verified str encoding of a {comma,tab,etc.}-separated values document"),
                                        docWrap(
                                                CSV_TYPE,
                                                "a csv verified str encoding of a comma-separated values document"),
                                        docWrap(CSS_TYPE, "a str encoding of a css document"),
                                        docWrap(MARKDOWN_TYPE, "a str encoding of a markdown document"),
                                        docWrap(JAVA_TYPE, "a str encoding of a java source file"),
                                        OBJ_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(
                                                        OBJ_SERIALIZER_TID,
                                                        "a serializer for converting objs to/from external formats")
                                                .create(),
                                        OBJ_MTRON_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(OBJ_MTRON_SERIALIZER_TID)
                                                .isaPredicate(rec(
                                                        uri(CLIP),
                                                                rec(
                                                                        uri(REC_TID)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(7)),
                                                                        uri(LST_TID)
                                                                                        .maybe(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(10)),
                                                                        uri(STR_TID)
                                                                                        .maybe(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(60)),
                                                                        uri(URI_TID)
                                                                                        .maybe(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(Integer.MAX_VALUE)),
                                                                        uri(REAL_TID)
                                                                                        .maybe(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(4)),
                                                                        uri(BYTES_TID)
                                                                                        .maybe(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(60)),
                                                                        uri(FAIL_TID)
                                                                                        .maybe(),
                                                                                isa_(INT_TYPE)
                                                                                        .orElse(jnt(60))),
                                                        uri("pointer").maybe(),
                                                                isa_(STR_TYPE).orElse(str("address")),
                                                        uri("pager").maybe(),
                                                                isa_(BOOL_TYPE).orElse(BOOL_TRUE)))
                                                .constructor(instC(
                                                        INST_CTOR_TID.rng(OBJ_MTRON_SERIALIZER_TID),
                                                        lst(T(OBJ_MTRON_SERIALIZER_TID)),
                                                        (lhs, inst) -> ObjmtronUISerializer.of(
                                                                inst.arg(0).asRec(),
                                                                inst.arg(0).vid())))
                                                .refinement(
                                                        "mtron string serializer",
                                                        "the UI serializer: the mtron string format rendered for a reader — clipped, indented, uris tagged as links",
                                                        mutableMap(
                                                                uri(f(CLIP).extend(REC_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of relations",
                                                                uri(f(CLIP).extend(LST_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of elements",
                                                                uri(f(CLIP).extend(STR_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of characters",
                                                                uri(f(CLIP).extend(URI_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of characters for a URI",
                                                                uri(f(CLIP).extend(REAL_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of significant decimal places",
                                                                uri(f(CLIP).extend(BYTES_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of bytes to display",
                                                                uri(f(CLIP).extend(FAIL_TID))
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the max number of characters for a fail message",
                                                                // uri(f(CLIP).extend(INST_TID)).maybe().asUri(), "the
                                                                // max number of instructions to display",
                                                                // uri(f(CLIP).extend(CODE_TID)).maybe().asUri(), "the
                                                                // max number of code statements to display",
                                                                uri("pointer").maybe(),
                                                                        "how auto-pointer instructions are drawn: address (the console REPL style) or body (wrapped in one link)",
                                                                uri("pager").maybe(),
                                                                        "whether a render longer than the terminal opens the pager"))
                                                .desc("a serializer for converting objs to/from mtron string format")
                                                .example("obj_mtron::[clip=>[m=>[rec=>10]]]")
                                                .create(),
                                        OBJ_SIMPLE_JSON_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(OBJ_SIMPLE_JSON_SERIALIZER_TID)
                                                .isaPredicate(rec(
                                                        uri("wrap_uri").maybe().asUri(),
                                                                isa_(BOOL_TYPE).orElse(BOOL_TRUE),
                                                        uri("bias_towards_uri").maybe(),
                                                                isa_(BOOL_TYPE).orElse(BOOL_TRUE),
                                                        uri("bias_towards_objs").maybe(),
                                                                isa_(BOOL_TYPE).orElse(BOOL_FALSE)))
                                                .constructor(instC(
                                                        INST_CTOR_TID.rng(OBJ_SIMPLE_JSON_SERIALIZER_TID),
                                                        lst(T(OBJ_SIMPLE_JSON_SERIALIZER_TID)),
                                                        (lhs, inst) -> MObj.of(
                                                                inst.arg(0)
                                                                        .asRec()
                                                                        .jvm(),
                                                                OBJ_JSON_SERIALIZER_TID,
                                                                inst.arg(0).vid(),
                                                                ObjJSONSerializer.class)))
                                                .refinement(
                                                        "simple json serializer",
                                                        "a serializer for converting objs to/from a simple json format",
                                                        mutableMap(
                                                                uri("wrap_uri")
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "whether to wrap uris in angle brackets",
                                                                uri("bias_towards_uri")
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "whether to bias ambiguous values towards URI",
                                                                uri("bias_towards_objs")
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "whether to parse arrays as objs instead of lst"))
                                                .desc("obj_simple_json::[wrap_uri=>true]")
                                                .create(),
                                        OBJ_BSON_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(
                                                        OBJ_BSON_SERIALIZER_TID,
                                                        "a serializer for converting objs to/from bson format")
                                                .create(),
                                        OBJ_YAML_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(
                                                        OBJ_YAML_SERIALIZER_TID,
                                                        "a serializer for converting objs to/from yaml format")
                                                .constructor(instC(
                                                        INST_CTOR_TID.rng(OBJ_YAML_SERIALIZER_TID),
                                                        lst(T(OBJ_YAML_SERIALIZER_TID)),
                                                        (lhs, inst) -> ObjYAMLSerializer.of(
                                                                inst.arg(0).jvm())))
                                                .create(),
                                        OBJ_BYTE_BUFFER_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(OBJ_BYTE_BUFFER_SERIALIZER_TID, "byte buffer serializer")
                                                .isaPredicate(rec(
                                                        uri("pretty").maybe().asUri(),
                                                        BOOL_TYPE,
                                                        uri("indent").maybe(),
                                                        jnt(2)))
                                                .constructor(instC(
                                                        INST_CTOR_TID.rng(OBJ_BYTE_BUFFER_SERIALIZER_TID),
                                                        lst(T(OBJ_BYTE_BUFFER_SERIALIZER_TID)),
                                                        (lhs, inst) -> ObjByteBufferSerializer.of(
                                                                inst.arg(0).asRec(),
                                                                inst.arg(0).vid())))
                                                .example(
                                                        "a serializer for converting objs to/from raw byte buffers",
                                                        "obj_bytebuffer::[=>]")
                                                .create(),
                                        OBJ_XSV_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(OBJ_XSV_SERIALIZER_TID)
                                                .isaPredicate(rec(
                                                        uri("delimiter").maybe().asUri(),
                                                                isa_(STR_TYPE).orElse(str(",")),
                                                        uri("header").maybe().asUri(),
                                                                isa_(BOOL_TYPE).orElse(BOOL_FALSE)))
                                                .constructor(instC(
                                                        INST_CTOR_TID.rng(OBJ_XSV_SERIALIZER_TID),
                                                        lst(T(OBJ_XSV_SERIALIZER_TID)),
                                                        (lhs, inst) -> ObjXSVSerializer.of(
                                                                inst.arg(0).asRec(),
                                                                inst.arg(0).vid())))
                                                .refinement(
                                                        "xsv serializer",
                                                        "a serializer for converting objs to/from {comma,tab,etc.}-separated values",
                                                        mutableMap(
                                                                uri("delimiter")
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the column delimiter token (e.g. ',' or '\\t')",
                                                                uri("header")
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "whether the first row is a header row parsed into rec::T keys"))
                                                .desc("obj_xsv::[delimiter => ',', header => true]")
                                                .create(),
                                        OBJ_ZIP_SERIALIZER_TYPE = TypeBuilder.build()
                                                .tid(OBJ_SERIALIZER_TID)
                                                .vid(
                                                        OBJ_ZIP_SERIALIZER_TID,
                                                        "a serializer for moving an obj, or the files and directories it names, as a zip archive")
                                                .create(),
                                        TypeBuilder.build()
                                                .tid(REC_TID)
                                                .vid(OBJ_CARD_TID)
                                                // A CARD IS A LEAF OR A GROUP (Marko, 2026-11-25): a leaf names the
                                                // object's
                                                // type (tid) and draws it; a GROUP names its CHILD CARDS (card) under a
                                                // label.
                                                // tid was required, so a grouped page (the default page groups 'core'
                                                // and
                                                // 'server') failed this predicate — invisible while the typer's
                                                // type_pred check
                                                // is off, fatal once it is on, where the whole portal_page fails to
                                                // parse and
                                                // the page renders no cards. both shapes are accepted; a card carries
                                                // one of them.
                                                .isaPredicate(rec(
                                                        uri(TID).maybe().asUri(),
                                                        URI_TYPE,
                                                        uri(CARD).maybe(),
                                                        T(LST_TID.poly(OBJ_CARD_TID.maybeSome())),
                                                        uri(VID).maybe(),
                                                        URI_TYPE,
                                                        uri(LABEL).maybe(),
                                                        STR_TYPE,
                                                        uri(VIEW).maybe(),
                                                        union_(uri(MTRON), uri(JSON), uri(PANEL)),
                                                        uri(SPAN).maybe(),
                                                        rec(
                                                                uri(COL).maybe().asUri(),
                                                                        is_(gte_(jnt(1)))
                                                                                .is_(lte_(jnt(4)))
                                                                                .tryToInst(),
                                                                uri(ROW).maybe(),
                                                                        is_(gte_(jnt(1)))
                                                                                .tryToInst())))
                                                .create(),
                                        TypeBuilder.build()
                                                .tid(REC_TID)
                                                .vid(PORTAL_PAGE_TID)
                                                .isaPredicate(rec(
                                                        uri(TITLE),
                                                        STR_TYPE,
                                                        uri(LAYOUT),
                                                        T(LST_TID.poly(OBJ_CARD_TID.maybeSome()))))
                                                .create(),
                                        docWrap(
                                                HTTP_SERVER_TYPE,
                                                """
                                        an http server as this machine's presence: it serves this machine's routes through an http(s)://host:port socket.
                                        a socket a machine above already holds is joined (this machine adds its own routes); otherwise it is bound here, and this machine's pop releases it.
                                        a request takes the most specific route of every machine sharing the socket (a wildcard key matches the paths it describes): that machine serves it.
                                        the server is furi aware: a route onto a space serves the nested addresses of its navigable objs (recs, lsts).
                                        an https:// host serves tls with the certificate in its keystore (a pkcs12 path or bytes), opened with its pass; neither is kept in the listener entry.
                                        """,
                                                "http_server::[host=><http://0.0.0.0:8777>,route=>[/=><metatronfs:docs/website>,/mcp=>mcp_mtron]]           [-- serve the site and mcp on 8777 --]",
                                                "http_server::[host=><https://0.0.0.0:8443>,keystore=><conf/server.p12>,pass=>'changeit',route=>[/=><metatronfs:docs/website>]] [-- the site over tls --]"),
                                        /////////////////////////////////////////////////////////////////////////////////////////////////////
                                        /*docWrap(CLIENT_TYPE = TypeBuilder.build().tid(REC_TID).vid(CLIENT_TID).create(),
                                                "a generic web client which can be refined with useful behaviors"),
                                        docWrap(SERVER_TYPE = TypeBuilder.build().tid(REC_TID).vid(SERVER_TID).create(),
                                                "a generic web server which can be refined with useful behaviors"),*/
                                        docWrap(
                                                WS_WEBSOCKET_TYPE,
                                                "a generic websocket obj which can be refined with useful behaviors"),
                                        docWrap(
                                                WS_HANDLER_TYPE,
                                                "a websocket server which should be refined to implement protocol specs"),
                                        docWrap(
                                                WS_CLIENT_TYPE,
                                                "an websocket client which should be refined to implement protocol specs"),
                                        docWrap(
                                                WS_SERVER_TYPE,
                                                """
                                        a websocket server as this machine's presence: it serves this machine's routes through a ws://host:port socket.
                                        a socket a machine above already holds is joined (this machine adds its own routes); otherwise it is bound here, and this machine's pop releases it.
                                        a connection takes the most specific route of every machine sharing the socket: that machine evaluates the session and holds its peer.
                                        """,
                                                "ws_server::[host=><ws://0.0.0.0:8555>,route=>[/mtron=>mtron_ws,/mcp=>mcp_mtron]] [-- serve mtron and mcp on 8555 --]"),
                                        docWrap(
                                                WS_MCP_HANDLER_TYPE,
                                                "an abstract mcp websocket handler providing necessary json-rpc infrastructure for mcp servers to leverage"),
                                        docWrap(
                                                WS_MCP_EMULTATOR_TYPE,
                                                "a websocket mcp emulator server that provides an agent a stateful environment of mcp server access"),
                                        docWrap(
                                                WS_MTRON_HANDLER_TYPE,
                                                "a simple websocket handler accepting mtron expressions and return mtron results",
                                                "mtron_ws::[=>]"),
                                        /// //////////////////////////////
                                        docWrap(
                                                HTTP_SOCKET_TYPE,
                                                "a generic http obj which can be refined with useful behaviors"),
                                        docWrap(
                                                HTTP_HANDLER_TYPE,
                                                "a http server which should be refined to implement protocol specs"),
                                        docWrap(
                                                HTTP_CLIENT_TYPE,
                                                """
                                        an http client: a peer the network reads through with an http GET (from) and writes through with an http POST (to); it serves no eval.
                                        a read never dials: an http(s) address answers only through a client someone constructed, and a wildcard host is the web gateway.
                                        a document is reified by its content type (html::T, json::T, ... < str::T), and is a str until it is parsed: .as(rec::T) gives it a structure to walk.
                                        """,
                                                "http_client::[host=><http://#>]                         [-- the whole web, as one peer: the gateway   --]",
                                                "http_client::[host=><https://#>]                        [-- the whole web over tls                    --]",
                                                "*<http://phaseshift.studio>                             [-- a html::T < str::T, read through the gateway --]",
                                                "*<http://phaseshift.studio>.as(rec::T)>>html/head/title [-- parse the document, then walk it to the title --]"),
                                        docWrap(
                                                HTTP_MCP_EMULTATOR_TYPE,
                                                "an http mcp emulator server that provides an agent a stateful environment of mcp server access"),
                                        docWrap(
                                                HTTP_MTRON_HANDLER_TYPE,
                                                "a simple http handler accepting mtron expressions and return mtron results",
                                                "mtron_http::[=>]"),
                                        docWrap(
                                                HTTP_MCP_HANDLER_TYPE,
                                                "an abstract mcp http handler providing necessary json-rpc infrastructure for mcp servers to leverage"),
                                        docWrap(
                                                STDIO_MCP_HANDLER_TYPE,
                                                """
                                        an mcp stdio carrier — the transport-agnostic mcp server served over the process's own stdin/stdout.
                                        fd 1 is the wire, so the VM's ordinary output (logs, banners, renders) is moved to stderr.
                                        the session ends at EOF on stdin, which is how a client shuts the server down.
                                        """,
                                                "mcp_stdio::[server => !*<~::mem/space/mcp/basic_server>]@/sys/io/mcp/stdio"),
                                        docWrap(
                                                WEB_HTTP_HANDLER_TYPE,
                                                "a http handler serving web content from a router-backed space"),
                                        /// //////////////////////////////
                                        docWrap(
                                                MCP_MTRON_SERVER_TYPE,
                                                "a transport-agnostic mcp server exposing metatron-native tools (eval_mtron, list_space, machine_info, find_inst)"),
                                        MCP_SERVER_TYPE = TypeBuilder.build()
                                                .tid(MCP_TID)
                                                .vid(MCP_SERVER_TID)
                                                .isaPredicate(rec(
                                                        uri(TOOL).maybe().asUri(),
                                                                rec(URI_TYPE, INST_TYPE)
                                                                        .maybe(),
                                                        uri(RESOURCE).maybe().asUri(), T(ALL),
                                                        // `status` is installed by the constructor (a json-rpc ping of
                                                        // its own
                                                        // dispatch) but NOT declared here: a refinement of
                                                        // mcp_server::T
                                                        // (mcp_message, …) is matched by predicate EQUALITY, and a key
                                                        // added
                                                        // here un-matches every one of them, which unwires the route
                                                        // lanes
                                                        uri(PROMPT).maybe().asUri(), T(ALL)))
                                                .constructor(instC(
                                                        INST_CTOR_TID
                                                                .dom(ALL.maybe())
                                                                .rng(MCP_SERVER_TID),
                                                        lst(T(REC_TID)),
                                                        (lhs, inst) -> new mcpServer(
                                                                new LinkedHashMap<>(inst.arg(0)
                                                                        .asRec()
                                                                        .jvm()),
                                                                MCP_SERVER_TID,
                                                                inst.arg(0).vid())))
                                                .refinement(
                                                        "an mcp server specification",
                                                        "a transport-agnostic mcp server",
                                                        Map.of(
                                                                uri(TOOL).maybe(),
                                                                        "a collection of inst::T, tool::T, or skill::T objs",
                                                                uri(RESOURCE).maybe(),
                                                                        "a collection of obj references (various obj types handled accordingly)",
                                                                uri(PROMPT).maybe(),
                                                                        "a collection of prompts (various obj types handled accordingly"))
                                                .desc("transport-agnostic mcp json-rpc protocol handler")
                                                .create(),
                                        ROUTE_TYPE = TypeBuilder.build()
                                                .tid(REC_TID)
                                                .vid(
                                                        ROUTE_TID,
                                                        "a mount table — mount pattern to route value (a uri, a type reference, or an inst?protocol<=uri instruction)")
                                                .example(
                                                        "[/dr/+ => *dr.as(mcp::T), /docs/# => <mfs:docs/website/#>]@/m/web/route",
                                                        "webHelper.routeProblems(rec) reports entries that cannot be mounted")
                                                .create(),
                                        HTTP_TYPE = TypeBuilder.build()
                                                .tid(PROTOCOL_TID)
                                                .vid(
                                                        HTTP_TID,
                                                        "the http verb vocabulary — it says only that these methods exist")
                                                .example("an http surface handles its own on_get / on_put / ...")
                                                .create(),
                                        WS_TYPE = TypeBuilder.build()
                                                .tid(PROTOCOL_TID)
                                                .vid(
                                                        WS_TID,
                                                        "the websocket frame vocabulary — on_open / on_message / on_close exist")
                                                .create(),
                                        MCP_TYPE = TypeBuilder.build()
                                                .tid(PROTOCOL_TID)
                                                .vid(
                                                        MCP_TID,
                                                        "the mcp surface — a json-rpc protocol over tool / resource / prompt")
                                                .example(
                                                        "mcp_server::T, mcp_client::T, mcp_http::T, mcp_ws::T are all mcp::T by path")
                                                .create(),
                                        REST_TYPE = TypeBuilder.build()
                                                .tid(HTTP_TID)
                                                .vid(
                                                        REST_TID,
                                                        "the rest semantics — what the http methods mean over an addressable resource")
                                                .example(
                                                        "get reads, put replaces, patch updates, delete unlinks, post creates",
                                                        "web_http::T is a rest::T surface")
                                                .create(),
                                        MTRON_TYPE = TypeBuilder.build()
                                                .tid(PROTOCOL_TID)
                                                .vid(
                                                        MTRON_TID,
                                                        "the mtron surface — one message is one expression, evaluated")
                                                .example("mtron_ws::T and mtron_http::T are mtron::T")
                                                .create(),
                                        STREAM_TYPE = TypeBuilder.build()
                                                .tid(PROTOCOL_TID)
                                                .vid(STREAM_TID, "a raw byte / server-sent-event stream surface")
                                                .create(),
                                        SSE_TYPE = TypeBuilder.build()
                                                .tid(STREAM_TID)
                                                .vid(
                                                        SSE_TID,
                                                        "the server-sent-events surface — a chunked text/event-stream response over an http handler")
                                                .example(
                                                        "sse::T refines stream::T; an mcp http GET opens an sse stream to push server notifications")
                                                .create(),
                                        DISCOVERY_TYPE = TypeBuilder.build()
                                                .tid(PROTOCOL_TID)
                                                .vid(
                                                        DISCOVERY_TID,
                                                        "the discovery surface — a protocol whose product is a peer list rather than an answer to one address")
                                                .example(
                                                        "where the message surfaces answer \"what is at this address\", a discovery surface answers \"who is out there\"")
                                                .create(),
                                        MDNS_TYPE = TypeBuilder.build()
                                                .tid(DISCOVERY_TID)
                                                .vid(
                                                        MDNS_TID,
                                                        "the multicast-dns discovery surface — service registration and browsing on 224.0.0.251:5353, interoperable with Bonjour and avahi")
                                                .example(
                                                        "mdns::T refines discovery::T; its peers are found by a DNS-SD browse and advertised as _metatron._tcp.local")
                                                .create(),
                                        MDNS_DISCOVERY_TYPE = TypeBuilder.build()
                                                .tid(MDNS_TID)
                                                .vid(
                                                        MDNS_DISCOVERY_TID,
                                                        "the mdns discovery handler — announces the mtron endpoints this machine answers on (a listener's origin extended by each route whose handler speaks mtron: an mtron::T carried by the socket's scheme, or mcp_mtron carried by mcp) and writes every machine it knows, this one included, into the one roster/machine table as <host> => [<protocol> => [<transport> => uri{+}]]. a source is live once it exists: construction starts the responders and close() stops them, so there is no start or scan to drive. a passive background object that publishes only its liveness — many discovery protocols run at once and collaborate on the one index")
                                                // STATUS IS OPTIONAL HERE AND REQUIRED BY discovery::T, deliberately:
                                                // the
                                                // constructor installs it, so a predicate that demanded it would reject
                                                // every
                                                // rec a user could actually write. What satisfies the obligation is the
                                                // CONSTRUCTED value, never the input to construction — which is also
                                                // why this
                                                // type is nominal: its content is its constructor, not its shape.
                                                .isaPredicate(
                                                        rec(uri(STATUS).maybe().asUri(), BOOL_TYPE),
                                                        Map.of(
                                                                uri(STATUS),
                                                                "true while this handler is live and finding machines — the one field discovery::T requires. OPTIONAL here and required there, deliberately: the constructor installs it, so demanding it of the rec a user writes would reject every one of them. derived on read, never stored, so an interface that went away reads false rather than stale true"))
                                                .constructor(mdns -> new mdnsDiscovery(
                                                        new LinkedHashMap<>(
                                                                mdns.asRec().jvm()),
                                                        mdns.asRec().vid()))
                                                .example(
                                                        "mdns_discovery::[=>]",
                                                        "~::net/roster/discover/+.?[status=>false] [-- the discovery protocols that are down --]")
                                                .create(),
                                        // declared *after* its members so their Type objects exist when the union is
                                        // built
                                        PROTOCOL_TYPE = TypeBuilder.build()
                                                .tid(REC_TID)
                                                .vid(
                                                        PROTOCOL_TID,
                                                        "the protocol-surface umbrella — the union of the protocol types, so it *classifies* rather than labels")
                                                .isaPredicate(union_(
                                                                HTTP_TYPE,
                                                                WS_TYPE,
                                                                MCP_TYPE,
                                                                REST_TYPE,
                                                                MTRON_TYPE,
                                                                STREAM_TYPE,
                                                                DISCOVERY_TYPE)
                                                        .tryToInst())
                                                .example(
                                                        "a value is protocol::T iff it is an http::T, ws::T, rest::T, mcp::T, mtron::T, stream::T or discovery::T",
                                                        "without the union, protocol::T would be purely nominal and could not decide an arbitrary rec")
                                                .create(),
                                        MCP_CLIENT_TYPE = TypeBuilder.build()
                                                .tid(REC_TID)
                                                .vid(MCP_CLIENT_TID)
                                                .isaPredicate(rec(
                                                        uri(HOST).maybe().asUri(), URI_TYPE,
                                                        uri(TRANSPORT).maybe(), URI_TYPE,
                                                        uri(COMMAND).maybe(), LST_TYPE,
                                                        uri(ENV).maybe(), rec(URI_TYPE, ALL_TYPE),
                                                        uri(TOOL).maybe(), rec(URI_TYPE, T(LLM_TOOL_TID)),
                                                        uri(STATUS).maybe(), BOOL_TYPE))
                                                .constructor(instC(
                                                        INST_CTOR_TID
                                                                .dom(ALL.maybe())
                                                                .rng(MCP_CLIENT_TID),
                                                        lst(REC_TYPE),
                                                        (x, inst) -> {
                                                            final mcpClient client = new mcpClient(
                                                                    inst.arg(0)
                                                                            .asRec()
                                                                            .jvm(),
                                                                    MCP_CLIENT_TID,
                                                                    inst.arg(0).vid());
                                                            studio.phaseshift.metatron.isa.m.mach.type.Network.Helper
                                                                    .index(client);
                                                            return client;
                                                        }))
                                                .refinement(
                                                        "an mcp client type specification",
                                                        "a connection to an existing mcp server",
                                                        Map.of(
                                                                uri(HOST).maybe(),
                                                                        "the mcp server endpoint (optional for stdio)",
                                                                uri(TRANSPORT).maybe(),
                                                                        "specify the transport if host schema resolution isn't sufficient",
                                                                uri(COMMAND).maybe(),
                                                                        "only necessary for stdio mcp servers, where the client is the server",
                                                                uri(ENV).maybe(),
                                                                        "environment variables for the stdio server process",
                                                                uri(TOOL).maybe(),
                                                                        "the tools/functions available for use on the mcp server",
                                                                uri(STATUS).maybe(),
                                                                        "the current status of the mcp client/server connection"))
                                                .desc(
                                                        "a client implementing the model content protocol used by llms for the acquisition of tools and access to external software systems")
                                                .example(
                                                        "mcp_client::[host => <http://127.0.0.1:29170/index-mcp/streamable-http>]@/usr/ai/mcp/intellij [-- connection populates tool and status      --]")
                                                .example(
                                                        "mcp_client::[host => <ws://localhost:8999>]@/usr/ai/mcp/mtron                                 [-- mtron router server exposes an mcp server --]")
                                                .create()),
                        uri(INST),
                                lst(
                                        docWrap(
                                                instC(
                                                        WEB_ISA_TID
                                                                .extend("inst/ping")
                                                                .dom(ALL.maybe())
                                                                .rng(MATH_TIME_TID),
                                                        lst(URI_TYPE),
                                                        (lhs, inst) -> {
                                                            final fURI host = inst.arg(0)
                                                                            .uriValue()
                                                                            .hasScheme()
                                                                    ? inst.arg(0)
                                                                            .uriValue()
                                                                    : f("http://"
                                                                            + inst.arg(0)
                                                                                    .uriValue());
                                                            long start = System.currentTimeMillis();
                                                            try (final SocketChannel sc = SocketChannel.open()) {
                                                                sc.connect(new InetSocketAddress(
                                                                        host.host(), host.port()));
                                                                long latency = System.currentTimeMillis() - start;
                                                                LOG.info(
                                                                        "%s available with latency %d ms",
                                                                        sc.getRemoteAddress(), latency);
                                                                return real(
                                                                        Long.valueOf(latency)
                                                                                .doubleValue(),
                                                                        MATH_MILLIS_TID,
                                                                        null);
                                                            } catch (final Exception e) {
                                                                LOG.error(
                                                                        "%s unavailable",
                                                                        inst.arg(0)
                                                                                .uriValue());
                                                                return real(-1.0d, MATH_MILLIS_TID, null);
                                                            }
                                                        }),
                                                "maybe an obj",
                                                "the mean ping time",
                                                Map.of(jnt(0), "the host machine and port to ping"),
                                                "ping a machine via tcp",
                                                "<http://metatron.phaseshift.studio>.ping(_)",
                                                "ping(localhost:8777)",
                                                "virtual::[code=>ping(localhost:8777)-<{@x+*0,@y+1},loop=>second::2.0]"),
                                        docWrap(
                                                instC(
                                                        WEB_ISA_TID
                                                                .extend("inst/format")
                                                                .dom(MARKDOWN_TID)
                                                                .rng(STR_TID),
                                                        lst(),
                                                        (lhs, inst) -> str(ObjMarkdownSerializer.format(
                                                                ObjMarkdownSerializer.single()
                                                                        .write(lhs)
                                                                        .getChars()
                                                                        .toString()))),
                                                "render a markdown::T document into a formatted str for the terminal",
                                                "*<mfs:.>/README.md.format(_)   [-- the document as formatted str --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(MARKDOWN_TID)
                                                                .rng(LLM_SKILL_TID),
                                                        lst(STR_TYPE),
                                                        (lhs, inst) -> mSkill.of(lhs.asStr())),
                                                "parse a markdown skill document into an llm_skill::T",
                                                "*<mfs:.>/.metatron/skills/mtron/SKILL.md.as(llm_skill::T)   [-- an llm_skill::T with the skill's tools and resources --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(WEB_JSON_TID)
                                                                .rng(REC_TID),
                                                        lst(REC_TYPE),
                                                        (lhs, inst) -> ObjJSONSerializer.simple()
                                                                .inputBytes(lhs.strValue())),
                                                "parse a json document into a rec",
                                                "*<http://localhost:8555/api/status>.as(rec::T)   [-- a json response parsed into rec::T --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(YAML_TID)
                                                                .rng(REC_TID),
                                                        lst(REC_TYPE),
                                                        (lhs, inst) -> ObjYAMLSerializer.single()
                                                                .inputBytes(lhs.strValue())),
                                                "parse a yaml document into a rec",
                                                "*<mfs:conf/settings.yaml>.as(rec::T)   [-- a yaml document parsed into rec::T --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(REC_TID).rng(WEB_JSON_TID),
                                                        lst(WEB_JSON_TYPE),
                                                        (lhs, inst) -> str(
                                                                new String(
                                                                        ObjJSONSerializer.web()
                                                                                .outputBytes(lhs)
                                                                                .array(),
                                                                        StandardCharsets.UTF_8),
                                                                WEB_JSON_TID,
                                                                null)),
                                                "serialize a rec as a json document",
                                                "[name=>'metatron',port=>8555].as(web_json::T)   [-- the rec as a json document --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(XML_TID).rng(REC_TID),
                                                        lst(REC_TYPE),
                                                        (lhs, inst) -> ObjXMLSerializer.parse(lhs.strValue())),
                                                "parse an xml document into a rec",
                                                "*<mfs:conf/settings.xml>.as(rec::T)   [-- an xml document parsed into rec::T --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(REC_TID).rng(XML_TID),
                                                        lst(XML_TYPE),
                                                        (lhs, inst) -> str(
                                                                new String(
                                                                        ObjXMLSerializer.single()
                                                                                .outputBytes(lhs)
                                                                                .array(),
                                                                        StandardCharsets.UTF_8),
                                                                XML_TID,
                                                                null)),
                                                "serialize a rec as an xml document",
                                                "[tag=>config,port=>'8555'].as(xml::T)   [-- the rec as an xml document --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(HTML_TID)
                                                                .rng(REC_TID),
                                                        lst(REC_TYPE),
                                                        (lhs, inst) -> ObjHTMLSerializer.parse(lhs.strValue())),
                                                """
                                html::[html=>
                                       [head=>
                                        [title=>"metatron"]],
                                        body=>
                                         [out=>[
                                          [tag=>a,href=>...],
                                          [tag...]]]]"""),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(REC_TID).rng(HTML_TID),
                                                        lst(HTML_TYPE),
                                                        (lhs, inst) -> str(
                                                                ObjHTMLSerializer.single()
                                                                        .write(lhs)
                                                                        .outerHtml(),
                                                                HTML_TID,
                                                                null)),
                                                "serialize a rec as an html document",
                                                "[html=>[head=>[title=>'metatron']]].as(html::T)   [-- the rec as an html document --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(MARKDOWN_TID)
                                                                .rng(REC_TID),
                                                        lst(REC_TYPE),
                                                        (lhs, inst) -> ObjMarkdownSerializer.parse(lhs.strValue())),
                                                "parse a markdown document into a rec",
                                                "*<mfs:.>/README.md.as(rec::T)   [-- the markdown document parsed into rec::T structure --]"),
                                        // md ⇄ html via HTMLMarkdownSerializer — the generalized markdown⇄html
                                        // converter (flexmark + tables/strikethrough/tasklists/autolink/jekyll-fm),
                                        // the same engine the docs site-html pass uses. html::T → markdown::T
                                        // (its read() direction) was added together with that swap. A dereferenced
                                        // .md file already comes back as a markdown::T str (fsSpace MIME-read), so
                                        // the instructions run on the raw document text.
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(MARKDOWN_TID)
                                                                .rng(HTML_TID),
                                                        lst(HTML_TYPE),
                                                        (lhs, inst) -> str(
                                                                "<html><body>"
                                                                        + HTMLMarkdownSerializer.toHTML(lhs.strValue())
                                                                        + "</body></html>",
                                                                HTML_TID,
                                                                null)),
                                                "convert a markdown document to html — the same engine the docs site-html pass uses",
                                                "*<mfs:docs/website/skills/mtron/README.md>.as(html::T)   [-- the document as an html::T --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(HTML_TID)
                                                                .rng(MARKDOWN_TID),
                                                        lst(MARKDOWN_TYPE),
                                                        (lhs, inst) -> str(
                                                                HTMLMarkdownSerializer.toMarkdown(lhs.strValue()),
                                                                MARKDOWN_TID,
                                                                null)),
                                                "convert an html document back to markdown",
                                                "*<http://metatron.phaseshift.studio>.as(markdown::T)   [-- the page's html as markdown --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(REC_TID).rng(MARKDOWN_TID),
                                                        lst(MARKDOWN_TYPE),
                                                        (lhs, inst) -> str(
                                                                ObjMarkdownSerializer.single()
                                                                        .write(lhs)
                                                                        .getChars()
                                                                        .toString(),
                                                                MARKDOWN_TID,
                                                                null)),
                                                "serialize a rec as a markdown document",
                                                "[title=>'metatron',body=>'greeting'].as(markdown::T)   [-- the rec as a markdown::T document --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(JAVA_TID)
                                                                .rng(REC_TID),
                                                        lst(REC_TYPE),
                                                        (lhs, inst) -> ObjJavaSerializer.single()
                                                                .inputBytes(lhs.strValue()
                                                                        .getBytes())),
                                                "parse a java source file into a rec",
                                                "*<mfs:.>/Tokens.java.as(rec::T)   [-- the java source parsed into a rec --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(REC_TID).rng(JAVA_TID),
                                                        lst(JAVA_TYPE),
                                                        (lhs, inst) -> str(
                                                                new String(ObjJavaSerializer.single()
                                                                        .outputBytes(lhs)
                                                                        .array()),
                                                                JAVA_TID,
                                                                null)),
                                                "serialize a rec as java source",
                                                "[name=>'port',value=>8555].as(java::T)   [-- the rec as java source text --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(STR_TID).rng(JAVA_TID),
                                                        lst(JAVA_TYPE),
                                                        (lhs, inst) -> str(lhs.strValue(), JAVA_TID, null)),
                                                "tag a plain str as java source, without validation",
                                                "'int x = 3;'.as(java::T)   [-- int x = 3; tagged as java::T --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(STR_TID).rng(XSV_TID),
                                                        lst(XSV_TYPE),
                                                        (lhs, inst) -> str(
                                                                ObjXSVSerializer.single()
                                                                        .write(ObjXSVSerializer.single()
                                                                                .read(lhs.strValue())),
                                                                XSV_TID,
                                                                null)),
                                                "normalize a plain str as an xsv document",
                                                "'city,population; santa fe,45000'.as(xsv::T)   [-- the text as a canonical xsv::T --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID.dom(STR_TID).rng(CSV_TID),
                                                        lst(CSV_TYPE),
                                                        (lhs, inst) -> str(
                                                                ObjXSVSerializer.csv()
                                                                        .write(ObjXSVSerializer.csv()
                                                                                .read(lhs.strValue())),
                                                                CSV_TID,
                                                                null)),
                                                "normalize a plain str as a csv document",
                                                "'city,population; santa fe,45000'.as(csv::T)   [-- the text as a canonical csv::T --]"),

                                        // cs (coarse schema) — cs_java::T is a rec::T refinement: the parse IS the
                                        // cast.  as?cs_java<=java(cs_java::T) parses a dereferenced java::T str into
                                        // the coarse rec; the rec↔cs_java paths re-tag (rec::T <-> cs_java::T).
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(MCP_CLIENT_TID)
                                                                .rng(WEB_JSON_TID),
                                                        lst(WEB_JSON_TYPE),
                                                        (lhs, inst) -> {
                                                            final mcpClient client = (mcpClient) lhs;
                                                            final Map<Obj, Obj> configMap = new LinkedHashMap<>();
                                                            // type
                                                            if (client.jvm().containsKey(uri(TYPE)))
                                                                configMap.put(
                                                                        uri("type"),
                                                                        client.jvm()
                                                                                .get(uri("type")));
                                                            // url (use host value if url key is absent)
                                                            if (client.jvm().containsKey(uri(URL)))
                                                                configMap.put(
                                                                        uri(URL),
                                                                        client.jvm()
                                                                                .get(uri(URL)));
                                                            else if (client.jvm()
                                                                    .containsKey(uri(HOST)))
                                                                configMap.put(
                                                                        uri(URL),
                                                                        client.jvm()
                                                                                .get(uri(HOST)));
                                                            // headers
                                                            if (client.jvm().containsKey(uri(HEADERS)))
                                                                configMap.put(
                                                                        uri(HEADERS),
                                                                        client.jvm()
                                                                                .get(uri(HEADERS)));
                                                            final Rec configRec = rec(configMap, REC_TID, null);
                                                            final byte[] jsonBytes = ObjJSONSerializer.simple()
                                                                    .outputBytes(configRec)
                                                                    .array();
                                                            return str(
                                                                    new String(jsonBytes, StandardCharsets.UTF_8),
                                                                    WEB_JSON_TID,
                                                                    null);
                                                        }),
                                                "export an mcp client's connection settings (type, url, headers) as a json document",
                                                "*/usr/ai/mcp/mtron.as(web_json::T)   [-- the client's settings as a json document --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(WEB_JSON_TID)
                                                                .rng(MCP_CLIENT_TID.some()),
                                                        lst(MCP_CLIENT_TYPE),
                                                        (lhs, inst) -> {
                                                            final Rec parse = ObjJSONSerializer.simple()
                                                                    .inputBytes(lhs.strValue())
                                                                    .asRec();
                                                            List<Rec> servers = new ArrayList<>();
                                                            if (parse.has(MCP_SERVERS)) {
                                                                parse.at(MCP_SERVERS)
                                                                        .asRec()
                                                                        .values()
                                                                        .forEach(v -> servers.add(v.asRec()));
                                                            } else {
                                                                servers.add(parse);
                                                            }
                                                            return objs(servers.stream()
                                                                    .map(next -> {
                                                                        // ── command (str or list) + args (list) →
                                                                        // command list ──
                                                                        final List<Obj> merged = new ArrayList<>();
                                                                        if (next.has(COMMAND)) {
                                                                            final Obj cmd = next.at(COMMAND);
                                                                            if (cmd.isStr() || cmd.isUri())
                                                                                merged.add(cmd);
                                                                            else if (cmd.isLst())
                                                                                merged.addAll(cmd.lstValue());
                                                                            next.jvm()
                                                                                    .remove(uri(COMMAND));
                                                                        }
                                                                        if (next.has(ARGS)) {
                                                                            next.at(ARGS)
                                                                                    .elements()
                                                                                    .forEach(merged::add);
                                                                            next.jvm()
                                                                                    .remove(uri(ARGS));
                                                                        }
                                                                        if (!merged.isEmpty())
                                                                            next.at(COMMAND, lst(merged), MUTABLE);
                                                                        // ── env → headers merge (for stdio)
                                                                        // ─────────────
                                                                        if (next.has(ENV) && !next.has(HEADERS)) {
                                                                            next.jvm()
                                                                                    .put(
                                                                                            uri(HEADERS),
                                                                                            next.jvm()
                                                                                                    .remove(uri(ENV)));
                                                                        } else if (next.has(ENV) && next.has(HEADERS)) {
                                                                            next.at(HEADERS)
                                                                                    .asRec()
                                                                                    .jvm()
                                                                                    .putAll(next.jvm()
                                                                                            .remove(uri(ENV))
                                                                                            .asRec()
                                                                                            .jvm());
                                                                        }
                                                                        if (next.has(URL)) {
                                                                            next.jvm()
                                                                                    .put(uri(HOST), next.at(URL));
                                                                        }
                                                                        final mcpClient client = new mcpClient(
                                                                                next.asRec()
                                                                                        .jvm(),
                                                                                MCP_CLIENT_TID,
                                                                                lhs.vid());
                                                                        studio.phaseshift.metatron.isa.m.mach.type
                                                                                .Network.Helper.index(client);
                                                                        return client;
                                                                    }));
                                                        }),
                                                "import a json document as mcp client(s), merging command/args and env/headers",
                                                "*<mfs:conf/mcp.json>.as(mcp_client::T)   [-- an mcp client imported from the json document --]"),
                                        docWrap(
                                                instC(
                                                        AS_INST_TID
                                                                .dom(LLM_SKILL_TID)
                                                                .rng(MCP_SERVER_TID),
                                                        lst(MCP_SERVER_TYPE),
                                                        (lhs, inst) -> mcpServer.of(lhs.<mSkill>as())),
                                                "a skill",
                                                "an mcp server",
                                                mutableMap(jnt(0), "the server type"),
                                                "maps a skill to an mcp server exposing its tools and resources",
                                                "skill.as(mcp_server::T)"))));
        //  instC(AS_INST_TID.dom(ALL).rng(STR_TID), lst(JSON_STRING_TYPE), (lhs, inst) ->
        // str(ObjJSONSerializer.simple().write(lhs).toString())))))
        docWrap(
                this,
                "the world of the web widens metatron",
                "/usr/idea -> *<http://metatron.phaseshift.studio/html/head/title>");
        super.setup();
    }
}
