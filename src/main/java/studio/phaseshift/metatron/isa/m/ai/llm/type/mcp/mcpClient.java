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

package studio.phaseshift.metatron.isa.m.ai.llm.type.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.exception.ToolExecutionException;
import dev.langchain4j.mcp.client.*;
import dev.langchain4j.mcp.client.transport.McpTransport;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.mcp.client.transport.stdio.StdioMcpTransport;
import dev.langchain4j.mcp.client.transport.websocket.WebSocketMcpTransport;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolExecutionResult;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mTool;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Str;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.parser.ObjPlainTextSerializer;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder;
import studio.phaseshift.metatron.isa.m.web.type.mcpServer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.util.*;

import static org.slf4j.event.Level.WARN;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.ai.llm.llmInstSet.LLM_TOOL_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mcpClient extends MRec implements AutoCloseable, Client {

    protected static final GraphittyLogger LOG = Graphitty.log(mcpClient.class);

    protected final McpClient client;
    /**
     * the eval_mtron tool's name, or null when the server declares none — the client then serves no eval, to or from
     */
    private final String evalName;
    /**
     * whether the owner closed this client — the retraction runs once
     */
    private volatile boolean closed = false;

    public mcpClient(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
        // THE CLIENT IS A SPACE: `pattern` is its claim -- the remote address space this client is a
        // local cache/view of -- and the host is DERIVED from it by retracting the pattern segments
        // (ws://localhost:8555/mcp/# -> ws://localhost:8555/mcp). `url`/`host` remain as the explicit
        // written forms for a client constructed without a claim.
        final Obj pattern = this.at(uri(PATTERN));
        this.client = DefaultMcpClient.builder()
                .clientName(METATRON)
                .clientVersion(METATRON_VERSION)
                .protocolVersion(jvm.getOrDefault(uri("version"), (Obj) str(mcpServer.PROTOCOL_VERSION)).toCleanString())
                //.roots(List.of(new McpRoot("metatron", "http://localhost:8999")))
                .logHandler(message -> as().logger().log(message.level().name(), "mcp log: %s", message))
                .transport(createTransport(
                        this.at(TRANSPORT).orElse(this.at(TYPE)),
                        this.at(uri(HEADER)).orElse(rec()).jvm(),
                        this.at(uri(ENV)).orElse(rec()).jvm(),
                        pattern.isUri() ? uri(pattern.uriValue().retractPattern()) : this.at(URL).orElse(this.at(uri(HOST)).orElse(uri(""))),
                        this.at(COMMAND).orElse(lst()).jvm()))
                .autoHealthCheck(false)
                .cacheToolList(true)
                .build();
        // THE STATUS — the mcp server's own health check, asked each time the field is read
        this.jvm().put(uri(STATUS), Network.Helper.statusOf(() -> {
            try {
                this.client.checkHealth();
                return true;
            } catch (final Exception e) {
                return false;
            }
        }));
        final Rec tools = rec();
        // THE MINI-INSTRUCTION SET — one override per tool, keyed by the tool's instruction tid. This is the
        // capability: this client overrides each tool's instruction with the tool-call body, so Network.overrideOf
        // can dispatch a tool call to exactly this peer. The `tools` rec (below) is the legacy API; `inst` is
        // the capability the peer index reads.
        final Rec overrides = rec();
        this.client.listTools().forEach(t -> {
            try {
                final Rec evaluationArgs = Optional.ofNullable(t.parameters())
                        .map(JsonObjectSchema::properties)
                        .map(p -> p.entrySet().stream()
                                .map(kv -> rel(uri(kv.getKey()), str(Optional.ofNullable(kv.getValue().description()).orElse("<no description>"))))
                                .collect(new CommonUtil.RecCollector())).orElse(rec());
                //////////////////////////////////////////////////////////////////////////////////////
                final Inst toolInst = instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()),
                                            evaluationArgs, (lhs2, inst2) -> {
                            final ToolExecutionResult result =
                                    this.executeTool(ToolExecutionRequest.builder()
                                                                    .name(t.name())
                                                                    .arguments(inst2.args().isEmpty() ?
                                                                                       null :
                                                                                       inst2.args().isRec() ?
                                                                                               new String(ObjJSONSerializer.simple()
                                                                                                                  .outputBytes(inst2.args())
                                                                                                                  .array()) :
                                                                                               new String(ObjJSONSerializer.simple()
                                                                                                                  .outputBytes(Inst.Helper.rectifyLstArgs(inst2.args().asLst(), evaluationArgs))
                                                                                                                  .array()))
                                                                    .build());
                            final String text = this.answered(result.resultText());
                            if (result.isError())
                                return fail(text);
                            else {
                                try {
                                    final JsonElement element = JsonParser.parseString(text);
                                    return ObjJSONSerializer.simple().read(element);
                                } catch (final Exception e1) {
                                    return ObjPlainTextSerializer.single().read(text);
                                }
                            }
                        });
                final Map<Obj, Obj> toolJvm = new LinkedHashMap<>();
                toolJvm.put(uri(INST), toolInst);
                toolJvm.put(uri(NAME), uri(t.name()));
                toolJvm.put(uri(DESC), str(Optional.ofNullable(t.description()).orElse("<no description>")));
                toolJvm.put(uri(ARG), evaluationArgs);
                tools.at(f(t.name()), rec(toolJvm, LLM_TOOL_TID, null), MUTABLE);
                // the tool's instruction tid is namespaced under the tool type: /m/ai/llm/tool/<name>. Written flat via
                // jvm().put — at() would resolve the absolute path key into nested segments (the malformed nested map).
                overrides.jvm().put(uri(LLM_TOOL_TID.extend(t.name())), toolInst);
            } catch (final Exception e) {
                throw MTronException.of(e, "error build server: " + t.name());
            }
        });
        if (!tools.isEmpty())
            this.jvm().put(uri(TOOL), tools);
        // RESOURCES — the server's resource catalog, listed onto the client beside its tools so a
        // portal card can show what the server exposes. A server that does not advertise resources
        // answers an error (or nothing); the client then keeps no resource rec.
        final Rec resources = rec();
        try {
            this.client.listResources().forEach(r -> {
                if (null == r.uri() || r.uri().isBlank())
                    return;
                final Obj address = uri(r.uri());
                final Map<Obj, Obj> resourceJvm = new LinkedHashMap<>();
                resourceJvm.put(uri(URI), address);
                if (null != r.name() && !r.name().isBlank())
                    resourceJvm.put(uri(NAME), str(r.name()));
                if (null != r.description() && !r.description().isBlank())
                    resourceJvm.put(uri(DESC), str(r.description()));
                if (null != r.mimeType() && !r.mimeType().isBlank())
                    resourceJvm.put(uri(MIME_TYPE), str(r.mimeType()));
                resources.jvm().put(address, rec(resourceJvm));
            });
        } catch (final Exception e) {
            LOG.debug("server exposes no resources: %s", e.getMessage());
        }
        if (!resources.isEmpty())
            this.jvm().put(uri(RESOURCE), resources);
        // MCP's resources/read, answerable by the resource's uri: a resource's content is read when
        // wanted, never when the catalog is listed.
        final Rec methods = rec();
        methods.jvm().put(uri("read"), instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()),
                                             rec(uri(URI), str("the resource's uri")), (lhs, inst) -> {
                    final Obj address = inst.arg(URI, 0);
                    return address.isUri() ? this.readResource(address.uriValue().toString())
                            : fail("resources/read takes the resource's uri");
                }));
        this.jvm().put(uri("resources"), methods);
        // THE IMPLEMENTER'S DECLARATION: which of this server's tools ARE the primitive instructions. `inst_map` is
        // { instruction_tid => tool_name }, filled by the specific client — never inferred from a name suffix. After
        // tool discovery, each entry also registers the named tool's body under the primitive tid, so the server's
        // eval tool becomes the peer's `eval`, its fetch tool the peer's `from`, etc. The override is the PRIMITIVE
        // with the tool's f(): the primitive's own signature, so eval(code) reaches the tool as the eval it stands in
        // for (its arguments are bound to the tool's parameters in order).
        final Obj instMap = this.at(uri("inst_map"));
        if (instMap.isRec())
            instMap.asRec().elements().forEach(kv -> {
                final Obj tool = tools.at(f(kv.second().strValue()));
                if (tool.isRec() && kv.first().isUri()) {
                    final Obj body = tool.asRec().at(uri(INST));
                    if (body.isObjInst()) {
                        final Obj override = Network.Helper.override(kv.first().uriValue(), body.asInst().f());
                        if (override.isObjInst())
                            overrides.jvm().put(kv.first(), override);
                    }
                }
            });
        // THE PRIMITIVES OF A METATRON NODE (Marko, 2026-11-22: "any peer::T can have custom implementation of common
        // instructions ... from/to/eval being what is needed for universal computing as a metatron node"). A metatron
        // server (mcp_mtron) answers all three through eval_mtron, so this client declares them on the native
        // signatures exactly as a ws peer declares its own (WebSocketRec), each a program the server evaluates:
        //   code.eval(<uri>) sends its lhs code -- the program is the lhs, and a tool call carries only its args;
        //   from(<uri>) sends the localized read, from(</path>);
        //   obj.to(<uri>) sends the localized write, start(obj).to(</path>).
        // All three go through eval_mtron and read its answer as mtron (Marko, 2026-11-22: "Keep eval_mtron" for to,
        // "Yes, use eval_mtron" for from): write_memory takes no target address, and read_memory answers through the
        // mcp layer's JSON, which turns a str into a uri and drops a type. A server without eval_mtron declares none of
        // them, and an inst_map entry for the same instruction wins.
        final String evalName = mTool.toolName(mcpMetatronBuilder.EVAL_MTRON_TID);
        this.evalName = tools.at(f(evalName)).orElse(rec0()).at(uri(INST)).isObjInst() ? evalName : null;
        if (null != this.evalName) {
            final Obj eval = Network.Helper.override(EVAL_INST_TID,
                                                     (lhs, inst) -> this.evalMtron(evalName, lhs));
            final Obj from = Network.Helper.override(FROM_INST_TID,
                                                     (lhs, inst) -> this.evalMtron(evalName,
                                                                                   from_(inst.arg(0).uriValue().localize().toUri()).tryToInst()));
            final Obj to = Network.Helper.override(TO_INST_TID,
                                                   (lhs, inst) -> this.evalMtron(evalName,
                                                                                 Network.Helper.written(lhs, inst.arg(0).uriValue().localize())));
            if (eval.isObjInst())
                overrides.jvm().putIfAbsent(uri(EVAL_INST_TID), eval);
            if (from.isObjInst())
                overrides.jvm().putIfAbsent(uri(FROM_INST_TID), from);
            if (to.isObjInst())
                overrides.jvm().putIfAbsent(uri(TO_INST_TID), to);
        }
        if (!overrides.isEmpty())
            this.jvm().put(uri(INST), overrides);
        Client.installInstSet(this);
        // indexing is a BACKGROUND behavior upon successful construction: the connected client writes itself into
        // the network's index, as a space's constructor indexes into Memory. It runs AFTER the mini-instset is
        // declared, so the peer indexes the client's instruction overrides rather than an empty capability set.
        // Network.Helper.index(this);
    }

    @Override
    public mcpClient clone() {
        return this;
    }

    public McpClient client() {
        return this.client;
    }

    @Override
    public boolean equals(final Object other) {
        return other instanceof mcpClient && ((mcpClient) other).client.listTools().equals(this.client.listTools());
    }

    @Override
    public int hashCode() {
        return this.client.listTools().hashCode();
    }

    /**
     * THE TEXT OF A TOOL'S ANSWER, the source header leading it taken off: what the tool printed on the server
     * ({@code [== | [std:out=>'3'] | ==]}, mcpServer) is printed here, on the caller's stdout, by a client that is
     * header aware ({@code header_aware=>true}), and dropped by any other. Taken off either way: json has no comment.
     */
    private String answered(final String text) {
        return mSystem.Helper.headerAware(this) ? mSystem.Helper.replay(text) : mSystem.Helper.body(text);
    }

    /**
     * A tool call on the server. A FAILING TOOL'S ERROR CARRIES THE HEADER TOO (mcpServer leads its message with what
     * the tool printed before it failed), and the client throws it: its message is answered as a result's text is, and
     * thrown on with the header taken off.
     */
    private ToolExecutionResult executeTool(final ToolExecutionRequest request) {
        try {
            return this.client.executeTool(request);
        } catch (final ToolExecutionException e) {
            throw new ToolExecutionException(this.answered(String.valueOf(e.getMessage())), e, e.errorCode());
        }
    }

    /**
     * eval_mtron with {@code code} as its program and {@code mime=>application/x-mtron}, exchanged as a ws peer exchanges
     * a frame: the code travels as its mtron text, the server evaluates what it is sent, and the answer is read as an
     * ANSWER, not a write, with {@link Obj.Helper#SELF_VID} bound, as {@code WebSocketRecClient} reads its replies.
     * <p>
     * THE ANSWER HAS TWO LAYERS: eval_mtron renders its result in the requested mime as a str, and the mcp layer writes
     * every tool result as transparent JSON (mcpServer), so the str arrives as a JSON string. The JSON string is unwrapped
     * and the rendering inside it read as mtron. Read as the tool's own JSON would read it, a rec, a stream or a
     * coefficient comes back as text.
     */
    private Obj evalMtron(final String tool, final Obj code) {
        final ToolExecutionResult result = this.executeTool(ToolExecutionRequest.builder()
                                                                           .name(tool)
                                                                           .arguments(new String(ObjJSONSerializer.simple().outputBytes(rec(
                                                                                   uri(CODE), str(ObjmtronSerializer.single().write(code)),
                                                                                   uri(mcpMetatronBuilder.MIME_ARG), uri(MIME.MIMEType.APPLICATION_MTRON.value))).array()))
                                                                           .build());
        final String text = this.answered(result.resultText());
        if (result.isError())
            return fail(text);
        final JsonElement answer = JsonParser.parseString(text);
        final String rendering = answer.isJsonPrimitive() && answer.getAsJsonPrimitive().isString()
                ? answer.getAsString()
                : text;
        return ScopedValue.where(Obj.Helper.SELF_VID, true).call(() -> ObjmtronSerializer.single().read(rendering));
    }

    /**
     * The resource's record with its content, read from the server by its uri (MCP
     * {@code resources/read}). A text content is its text; a blob is its base64 text.
     */
    private Obj readResource(final String uriText) {
        try {
            final McpReadResourceResult result = this.client.readResource(uriText);
            final Rec entry = this.at(uri(RESOURCE)).orElse(rec()).at(uri(uriText)).orElse(rec()).asRec();
            return resourceRecord(entry, uriText, result.contents());
        } catch (final Exception e) {
            return fail(e);
        }
    }

    /**
     * The resource's record: its catalog entry (metadata) with the content read from the server, a
     * text content as its text and a blob as its base64 text.
     */
    static Obj resourceRecord(final Rec entry, final String uriText, final List<McpResourceContents> contents) {
        final Map<Obj, Obj> content = new LinkedHashMap<>(entry.jvm());
        content.remove(uri(INST));
        if (null != contents && !contents.isEmpty()) {
            final var item = contents.getFirst();
            if (item instanceof McpTextResourceContents text)
                content.put(uri(TEXT), str(text.text()));
            else if (item instanceof McpBlobResourceContents blob)
                content.put(uri(TEXT), str(blob.blob()));
        }
        content.put(uri(URI), uri(uriText));
        return rec(content);
    }

    @Override
    public Obj eval(final Obj code) {
        if (null == this.evalName)
            throw MTronException.of("mcp client declares no eval: its server has no eval_mtron");
        return this.evalMtron(this.evalName, code);
    }

    @Override
    public Obj to(final Obj obj, final fURI address) {
        if (null == this.evalName)
            throw MTronException.of("mcp client declares no eval: its server has no eval_mtron");
        return this.evalMtron(this.evalName, start_(obj).to_(address.localize().toUri()).tryToInst());
    }

    @Override
    public Obj from(final fURI address) {
        if (null == this.evalName)
            throw MTronException.of("mcp client declares no eval: its server has no eval_mtron");
        return this.evalMtron(this.evalName, from_(address.localize().toUri()).tryToInst());
    }

    @Override
    public boolean isConnected() {
        try {
            this.client.checkHealth();
            return true;
        } catch (final Exception e) {
            return false;
        }
    }

    /**
     * Close the underlying MCP transport. The client opens its connection eagerly (on
     * construction, via {@code listTools()}), so a caller that never closes it leaks a live
     * connection and a server-side session — tests over real transports must close the client.
     * <p>
     * DESTRUCTION ON DELETION, as a ws client's: the owner's close takes the peer out of every level that indexed it,
     * once (retracting disconnects, and disconnecting closes this client again). A closed client left indexed would keep
     * answering from, to and eval for its origin over a closed transport.
     */
    @Override
    public void close() {
        final boolean first = !this.closed;
        this.closed = true;
        try {
            this.client.close();
        } catch (final Exception e) {
            LOG.warn("error closing mcp client: %s", e.getMessage() == null ? e.getClass().getName() : e.getMessage());
        }
        if (first)
            Network.Helper.retract(this);
    }

    protected static McpTransport createTransport(final Obj transport, final Map<Obj, Obj> headers, final Map<Obj, Obj> env, final Obj host, final List<Obj> command) {
        final Map<String, String> stringHeaders = Str.Helper.cleanStrings(headers);

        if (null != transport && !transport.isNoObj() && f(STREAMABLE_HTTP).equals(transport.uriValue())) {
            final StreamableHttpMcpTransport.Builder builder = StreamableHttpMcpTransport.builder()
                    .logRequests(true)
                    .logResponses(true)
                    .logger(LOG.logger(WARN))
                    .customHeaders(stringHeaders)
                    .url(host.uriValue().toString())
                    .executor(ThreadExecutor.instance());
            return headers.getOrDefault(str("Via"), str("2")).equals(str("1.1")) ? builder.setHttpVersion1_1().build() : builder.build();
        } else if (!command.isEmpty()) {  // STDIO
            // A STDIO SERVER RUNS WITH ITS env (the mcp.json key) over its header: env wins a name both give
            final Map<String, String> environment = new LinkedHashMap<>(stringHeaders);
            environment.putAll(Str.Helper.cleanStrings(env));
            return new StdioMcpTransport.Builder()
                    .command(command.stream().map(Str.Helper::cleanString).toList())
                    //.logEvents(false)
                    .logger(LOG.logger(WARN))
                    .executorService(ThreadExecutor.instance())
                    .environment(environment)
                    .build();
        } else if (host.isUri() && host.uriValue().hasScheme()) {
            if (host.uriValue().scheme().equals(WS) || host.uriValue().scheme().equals(WSS)) {
                return WebSocketMcpTransport.builder() // WEBSOCKET
                        .logRequests(true)
                        .logResponses(true)
                        .logger(LOG.logger(WARN))
                        .url(host.uriValue().toString())
                        .executor(ThreadExecutor.instance())
                        .build();
            } else if (host.uriValue().scheme().equals(HTTP) || host.uriValue().scheme().equals(HTTPS)) {
                final StreamableHttpMcpTransport.Builder builder = StreamableHttpMcpTransport.builder()
                        .logRequests(true)
                        .logResponses(true)
                        .logger(LOG.logger(WARN))
                        .customHeaders(stringHeaders)
                        .url(host.uriValue().toString())
                        .executor(ThreadExecutor.instance());
                return headers.getOrDefault(str("Via"), str("2")).equals(str("1.1")) ? builder.setHttpVersion1_1().build() : builder.build();
            }
        }
        throw MTronException.of("unsupported transport for host:%s transport:%s headers:%s command:%s", host, transport, headers, command);
    }

}
