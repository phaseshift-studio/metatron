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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection.Docs;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.mcpServer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.STR_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DOCQ;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webHelper.isProtocolApi;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MCP_SERVER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.PROTOCOL_TID;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
class webInstSetTest extends AbstractMetatronTest {

    private static final GraphittyLogger LOG = Graphitty.log(webInstSetTest.class);

    @BeforeAll
    public static void importAllInstSets() {
        InstSet.importInstSet(f("#"));
    }

    /**
     * Subsumption, java-side: `typeA.test(typeB)` — the same call the transport makes to ask
     * "is this target a rest::T / mcp::T API?". It resolves through the **declared** tid chain
     * (`Type.parentType()`), never through vid paths: `fURI.test` compares *names* when neither side
     * carries a wildcard (AbstractfURI.java:321-324), so being vidded under a type implies nothing.
     * <p>
     * Asserted in java rather than as an mtron expression on purpose: mtron
     * cannot yet express subsumption — inst resolution with a *type* lhs regresses. When it can, these
     * rows can carry expressions instead of vids.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/web/mcp/mcp_server  % /m/web/mcp       % true  % a server type is an mcp API",
            "/m/web/mcp/mcp_mtron   % /m/web/mcp       % true  % the metatron-native server is an mcp API",
            "/m/web/mcp/mcp_http    % /m/web/mcp       % true  % the http-bound mcp API is an mcp API",
            "/m/web/mcp/mcp_ws      % /m/web/mcp       % true  % the ws-bound mcp API is an mcp API",
            "/m/web/mcp/mcp_emulator_http % /m/web/mcp  % true  % the http emulator rides mcp_http's parent (2 hops)",
            "/m/web/mcp/mcp_emulator_ws   % /m/web/mcp  % true  % the ws emulator rides mcp_ws's parent (2 hops)",
            "/m/web/http/rest       % /m/web/http      % true  % rest refines the http vocabulary",
            "/m/web/http/web_http   % /m/web/http/rest % true  % the web handler is a rest API",
            "/m/web/ws/mtron_ws     % /m/web/mtron     % true  % the ws mtron handler is an mtron API",
            "/m/web/http/mtron_http % /m/web/mtron     % true  % the http mtron handler is an mtron API",
            "/m/uri                 % /m/web/mcp       % false % an unrelated type is not a API",
            "/m/rec                 % /m/web/protocol  % false % a bare rec is not a API: protocol::T is a union, not a label",
            "/m/web/http/rest       % /m/web/protocol  % false % a union classifies *objs*; for a type, ask the declared chain",
    }, delimiter = '%')
    void testProtocolSubsumption(final String sub, final String parent,
                                 final boolean expected, final String desc) {
        final Type subType = Machine.read(f(sub)).<Type>as();
        final Type parentType = Machine.read(f(parent)).<Type>as();
        assertEquals(expected, subType.test(parentType), desc);
    }

    /**
     * The union's payoff: it classifies <b>objs</b>. A route target that is an actual API value tests as
     * {@code protocol::T}, which a purely nominal umbrella could not decide. (For a *type* the answer comes from
     * the declared chain — see {@code webHelper.isProtocolSurface} — because a union's predicate is applied to
     * the objs on its lhs, and a {@code Type} is not a protocol value.)
     */
    @Test
    void testProtocolUnionClassifiesValues() {
        final Obj server = new mcpServer(new LinkedHashMap<>(), MCP_SERVER_TID, f("/m/web/test_protocol_probe"));
        assertEquals(true, server.test(T(PROTOCOL_TID)),
                "an mcp_server value should classify as a protocol API: " + server.test(T(PROTOCOL_TID)));
    }

    /**
     * Every MIME type a document can be <em>typed as</em> must accept a str, because that is what a document
     * read produces: {@code fsSpace.objToFile}/{@code readFileAsObj} does
     * {@code str(bytes, mimeType.toTid(), null)} ({@code fsSpace.java:164-166}), and the read throws if the
     * document's type does not accept a str.
     * <p>
     * This is the contract test for a bug that cost a live site: {@code css::T} was declared
     * {@code tid(REC_TID)} while every sibling text MIME refines {@code str::T} — so serving any {@code .css}
     * file raised <em>"[string] is not a rec::T@/m/web/mime/css"</em> and answered 500, while {@code index.html}
     * (which links a stylesheet) kept working. A rec-typed MIME is a real possibility ({@code xsv::T} parses to
     * one), which is why the assertion is anchored on the content of the mapping rather than on a list.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "TEXT_HTML         % true  % html documents are text",
            "TEXT_CSS          % true  % css documents are text — the bug this test exists for",
            "TEXT_MARKDOWN     % true  % markdown documents are text",
            "TEXT_JAVA         % true  % java source is text",
            "APPLICATION_JSON  % true  % a json document is text, verified by its predicate",
            "APPLICATION_XML   % true  % an xml document is text",
            "APPLICATION_YAML  % true  % a yaml document is text",
            "APPLICATION_MTRON % false % null tid: the structural parse gate, never applied to raw bytes",
    }, delimiter = '%')
    void testTextMimeTypesAcceptAStr(final String mimeName, final boolean expected, final String desc) {
        final MIME.MIMEType mime = MIME.MIMEType.valueOf(mimeName);
        final fURI tid = mime.toTid();
        final boolean accepts = null != tid && Machine.read(tid).<Type>as().test(T(STR_TID));
        LOG.info("%s.toTid() = %s -> accepts a str: %s", mimeName, tid, accepts);
        assertEquals(expected, accepts, desc);
    }

    /**
     * The APIs the web reference names, read at their vids and asked the question the reference documents:
     * for a <em>type</em>, is a protocol in its declared chain? This is the reading that verifies both that each
     * vid exists and that {@code webHelper.isProtocolSurface} answers as described (a union alone cannot: calling
     * {@code test(protocol::T)} on a type is false for every API, which is why the chain is the answer).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/web/protocol    % true  % the umbrella itself",
            "/m/web/http        % true  % the http vocabulary is a API",
            "/m/web/ws          % true  % so is the websocket vocabulary",
            "/m/web/mcp         % true  % and mcp",
            "/m/web/mtron       % true  % and the mtron-eval API",
            "/m/web/http/rest   % true  % a rest API (two hops: rest -> http -> protocol)",
            "/m/web/mcp/mcp_server % true % an mcp server type is a protocol API",
            "/m/rec             % false % an ordinary type is not",
    }, delimiter = '%')
    void testProtocolApiTypes(final String vid, final boolean expected, final String desc) {
        final Type type = Machine.read(f(vid)).<Type>as();
        LOG.info("%s => %s, isProtocolSurface=%s", vid, type, isProtocolApi(type));
        assertEquals(expected, isProtocolApi(type), desc + ": " + vid);
    }

    /**
     * The mount table's type is addressable at the vid the reference gives it (a doc reference is only useful if
     * the obj is there).
     */
    @Test
    void testRouteTypeIsRegistered() {
        final Obj routeType = Machine.read(f("/m/web/route"));
        LOG.info("/m/web/route => %s", routeType);
        assertEquals(false, routeType.isNoObj(), "the route table type should be registered at /m/web/route");
        assertEquals(true, routeType.isType(), "and it should be a type: " + routeType);
    }

    /**
     * Every document type the web reference names, read at its own vid so the claim is checkable: a document is a
     * str whoever produced it. The MIME enum maps only seven of these (there is no member for csv or xsv), so this
     * asks the type system rather than the enum.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/web/mime/html     % an html document",
            "/m/web/mime/markdown % a markdown document",
            "/m/web/mime/java     % java source",
            "/m/web/mime/yaml     % a yaml document",
            "/m/web/mime/xsv      % an xsv document (no MIME enum member of its own)",
            "/m/web/mime/csv      % a csv document (nor this one)",
            "/m/web/mime/json     % a json document",
            "/m/web/mime/xml      % an xml document",
            "/m/web/mime/css      % a css document",
    }, delimiter = '%')
    void testDocumentTypesAreStr(final String vid, final String desc) {
        final Type docType = Machine.read(f(vid)).<Type>as();
        LOG.info("%s => %s", vid, docType);
        assertEquals(true, docType.test(T(STR_TID)), desc + " must accept a str: " + vid);
    }

    /**
     * The same failure, one layer down, as the operation the transport actually performs — typing document bytes
     * with the MIME's type. Asserted directly so the fix is provable without a file system or a server.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "TEXT_CSS    % body{color:red}      % a css document types as its str type",
            "TEXT_HTML   % <html><body/></html> % an html document types as html::T",
            "TEXT_JAVA   % class A {}            % java source types as java::T",
    }, delimiter = '%')
    void testDocumentBytesTypeAsTheirMime(final String mimeName, final String content, final String desc) {
        final Obj typed = str(content, MIME.MIMEType.valueOf(mimeName).toTid(), null);
        LOG.info("%s typed as %s [%s]", mimeName, typed.tid(), desc);
        assertEquals(false, typed.isFail(), desc + ": " + typed);
    }

    /**
     * What a reader asks {@code ?docq} for is documented there. The serializer singletons in the instset's CONST list:
     * a serializer's vid is its address, and {@code xml}/{@code html}/{@code markdown}/{@code text} carry no type of
     * their own, so {@code docWrap(const)} is the only documentation they have. Each JSON configuration is documented
     * at its own address (2026-12-26): {@code obj_json_lossless}, {@code obj_json_simple}, {@code obj_json_literal} and
     * {@code obj_json_web}, and {@code obj_json}, their tid, is the type that constructs private readers and groups them, with no serializer at
     * its address (the lossless one was there, and the simple one shared it until then). Not rows here: {@code bson}/{@code xsv} resolve to
     * their serializer types at the same vid, while {@code mtron} and {@code bytebuffer} are registered from this
     * instset and vidded under {@code /m/web/serializer}, so which doc-space their {@code docWrap} is received in depends on
     * import order.
     * <p>
     * AND THE FIELDS OF THE PROTOCOL CLIENTS: each key a client's spec may carry is documented in the doc's {@code args}
     * slot, so a reader learns what a client takes (an agent once found no {@code header} there and took an http
     * client for one that sends none). Each row is a vid, the slot ({@code desc} or a field's key) and a phrase of it.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/web/serializer/obj_xml       % desc       % xml serializer",
            "/m/web/serializer/obj_html      % desc       % html serializer",
            "/m/web/serializer/obj_json      % desc       % the json serializers, each at its own",
            "/m/web/serializer/obj_json      % learn      % learn field types",
            "/m/web/serializer/obj_json      % schema     % explicit field types",
            "/m/web/serializer/obj_json_lossless % desc   % lossless json serializer",
            "/m/web/serializer/obj_json_simple  % desc    % in its simple configuration",
            "/m/web/serializer/obj_json_literal % desc    % in its literal configuration",
            "/m/web/serializer/obj_json_web     % desc    % for plain web json",
            "/m/web/serializer/obj_markdown  % desc       % markdown serializer",
            "/m/web/serializer/obj_text      % desc       % plain text serializer",
            "/m/web/http/http_client         % instset    % the instruction set of the operations this connection supplies",
            "/m/web/ws/ws_client             % instset    % the instruction set of the operations this connection supplies",
            "/m/web/mcp/mcp_client           % instset    % the instruction set of the operations this connection supplies",
            "/m/iot/mqtt/mqtt_client         % instset    % the instruction set of the operations this connection supplies",
            "/m/web/http/http_client         % desc       % an http client: a peer the network reads through",
            "/m/web/ws/ws_client             % desc       % a websocket client: a peer the network reaches",
            "/m/iot/mqtt/mqtt_client         % desc       % an mqtt client: a peer the network reaches through its broker",
            "/m/web/http/http_client         % host       % the authority the client serves",
            "/m/web/http/http_client         % header     % the http headers the client sends with every request",
            "/m/web/ws/ws_client             % pattern    % the remote address space it reaches",
            "/m/web/ws/ws_client             % protocol   % mtron_ws installs the mtron handler",
            "/m/web/ws/ws_client             % on_message % applied to every frame the client reads",
            "/m/web/ws/ws_client             % header_aware % acts on the source header leading an answer it reads",
            "/m/web/mcp/mcp_client           % header_aware % acts on the source header leading a tool's answer",
            "/m/web/mcp/mcp_client           % header     % the http headers sent with every request",
            "/m/web/mcp/mcp_client           % inst_map   % instruction tid => tool name",
            "/m/iot/mqtt/mqtt_client         % host       % the broker the client connects to",
            "/m/iot/mqtt/mqtt_client         % out        % payloads are written and read as",
    }, delimiter = '%')
    void testDocumentation(final String vid, final String slot, final String expected) {
        final Docs doc = new Docs(Machine.read(f(vid).addQ(DOCQ)).asRec());
        final Obj documented = "desc".equals(slot) ? str(doc.description()) : doc.args().asRec().<Obj>at(uri(slot));
        LOG.info("%s %s => %s", vid, slot, documented);
        assertTrue(documented.isStr() && documented.strValue().contains(expected), vid + " should document " + slot + ": " + doc);
    }

    /**
     * A CLIENT'S SPEC HAS ITS TYPE'S SHAPE: a client type's predicate is the rec a user writes, so it takes the written forms
     * a client is built from and refuses a required field left out or a field of another kind. Each row asks the
     * predicate itself (the vid % the spec % whether the predicate takes it), so no row connects.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "/m/web/http/http_client % [host=><http://localhost>,instset=>42] % false",
            "/m/web/ws/ws_client     % [host=><ws://localhost>,instset=>42] % false",
            "/m/web/mcp/mcp_client   % [host=><ws://localhost/mcp>,instset=>42] % false",
            "/m/iot/mqtt/mqtt_client % [host=><mqtt://localhost>,instset=>42] % false",
            "/m/web/http/http_client % [host=><http://#>]                                                         % true",
            "/m/web/http/http_client % [host=><https://api.github.com>,header=>['Accept'=>'application/json']]    % true",
            "/m/web/http/http_client % [header=>['Accept'=>'application/json']]                                   % false",
            "/m/web/http/http_client % [host=><http://#>,header=>'Bearer x']                                      % false",
            "/m/iot/mqtt/mqtt_client % [host=><mqtt://localhost:1883>,out=><application/x-mtron>]                 % true",
            "/m/iot/mqtt/mqtt_client % [host=><mqtt://localhost:1883>,out=><text/nope>]                           % false",
            "/m/iot/mqtt/mqtt_client % [out=><application/json>]                                                  % false",
            "/m/web/mcp/mcp_client   % [command=>['bin/metatron','--mcp'],env=>[TOKEN=>'x'],version=>'2025-03-26'] % true",
            "/m/web/mcp/mcp_client   % [url=><http://localhost:8777/mcp>,header=>['Authorization'=>'Bearer x']]   % true",
            "/m/web/mcp/mcp_client   % [command=>['bin/metatron','--mcp'],version=>1]                             % false",
            "/m/web/ws/ws_client     % [pattern=><ws://localhost:8555/mtron>]                                     % true",
            "/m/web/ws/ws_client     % [host=><ws://localhost:8555/mtron>,protocol=>mtron_ws,header_aware=>true] % true",
            "/m/web/ws/ws_client     % [host=><ws://localhost:8555/mtron>,in=><application/json>]                % true",
            "/m/web/ws/ws_client     % [pattern=>'ws://localhost:8555/mtron']                                     % false",
            "/m/web/ws/ws_client     % [host=><ws://localhost:8555/mtron>,header_aware=>'yes']                   % false",
            "/m/web/ws/ws_client     % [host=><ws://localhost:8555/mtron>,in=><text/nope>]                       % false",
    })
    void testAClientSpecHasItsTypesStructure(final String vid, final String spec, final boolean takes) {
        final Obj predicate = Machine.read(f(vid)).<Type>as().predicate().asInst().arg(0);
        checkEquality(LOG, bool(ObjmtronSerializer.parse(spec).apply().test(predicate)), bool(takes), true);
    }

    /**
     * THE SHIPPED PORTAL PAGE CARDS THE SERVERS EVERY PORTAL BOOT RUNS: boot/space/web/default.mtron is the general page
     * (a boot with more, drstynx's, writes its own), so its server group holds the http and ws servers, each at the
     * protocol table its constructor mounts it under.
     */
    @Test
    void testTheShippedPortalPageCardsEveryServer() throws IOException {
        final Rec page = ObjmtronSerializer.parse(Files.readString(Path.of("boot/space/web/default.mtron"))).asRec();
        final Rec server = page.<Obj>at(uri("layout")).asLst().lstValue().stream()
                .map(Obj::asRec)
                .filter(card -> "server".equals(card.<Obj>at(uri("label")).strValue()))
                .findFirst().orElseThrow();
        assertEquals(List.of("/m/web/http/http_server@~::net/listener/http", "/m/web/ws/ws_server@~::net/listener/ws"),
                server.<Obj>at(uri("card")).asLst().lstValue().stream()
                        .map(Obj::asRec)
                        .map(card -> card.<Obj>at(uri("tid")).uriValue() + "@" + card.<Obj>at(uri("vid")).uriValue())
                        .toList());
    }
}
