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

package studio.phaseshift.metatron.isa.m.web.type;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.*;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mSkill;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mTool;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.handler.mcp_wsHandler;
import studio.phaseshift.metatron.isa.m.web.webInstSet;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_SUB_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MCP_SERVER_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * Transport-agnostic MCP (Model Context Protocol) JSON-RPC protocol handler.
 * <p>
 * This class handles the complete MCP JSON-RPC dispatch (tools, resources, prompts,
 * initialize, ping, notifications) and is designed to be wrapped by transport layers
 * such as {@link mcp_wsHandler} (WebSocket) or {@code mcp_httpHandler} (HTTP).
 * <p>
 * Transport wrappers compose this class and call {@link #handleMessage(Obj)} on
 * each incoming JSON-RPC message, then deliver the returned response via their
 * own transport mechanism.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mcpServer extends MRec {

    protected final GraphittyLogger LOG = Graphitty.log(this);
    private static final String DESCRIPTION = "description";

    /**
     * The MCP protocol version this server advertises in {@code initialize}.
     */
    public static final String PROTOCOL_VERSION = "2025-03-26";

    public mcpServer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        // the constructor's job is to restructure what it is given into the form the ::T declares — and it must
        // happen in the super() argument, because MObj's constructor type-checks the obj it is handed: a
        // `tool => [!*eval, …]` list that reached the predicate unreshaped would throw before this constructor
        // had a chance to key it.
        super(Helper.restructure(jvm), tid, vid);
        // THE STATUS — a transport-agnostic server holds no socket of its own (its transports do), so it is live when
        // its own dispatch answers: each read asks it a json-rpc ping, in process, and an error reply is not live
        this.jvm().putIfAbsent(uri(STATUS), studio.phaseshift.metatron.isa.m.mach.type.Network.Helper.statusOf(() -> {
            final Obj pong = this.handleMessage(rec(
                    uri(JSONRPC), str("2.0"),
                    uri(ID), jnt(0),
                    uri("method"), str("ping")));
            return pong.isRec() && pong.asRec().at(uri(ERROR)).isNoObj();
        }));
    }

    /**
     * Reduce a {@link mSkill} to an MCP server: the skill's tools become the
     * server's {@code tool} rec (keyed by derived tool name) and its resources
     * become the server's {@code resource} rec (keyed by uri).  Prompts are
     * absent (skills don't carry prompts).
     *
     * @param skill the skill to expose as an MCP server
     * @return an {@code mcp_server::T} wrapping the skill's tools/resources
     */
    public static mcpServer of(final mSkill skill) {
        final Map<Obj, Obj> jvm = mutableMap();
        if (skill.has(TOOL)) {
            final Rec tools = rec(mutableMap());
            skill.at(TOOL).asLst().elements().forEach(inst -> {
                tools.at(uri(mTool.toolName(inst.asInst().tid())), inst, Rec.MUTABLE);
            });
            jvm.put(uri(TOOL), tools);
        }
        if (skill.has(RESOURCE)) {
            final Rec resources = rec(mutableMap());
            skill.at(RESOURCE).asLst().elements().forEach(r -> {
                resources.jvm().put(r.asRec().at(uri(URI)), r);
            });
            jvm.put(uri(RESOURCE), resources);
        }
        return new mcpServer(jvm, MCP_SERVER_TID, null);
    }

    /**
     * Handle a JSON-RPC message and return the response.
     * Transport layers call this method, then deliver the returned result.
     * <p>
     * A message without an {@code id} is a notification; it is dispatched for its side effect and answered
     * with {@code noobj} whatever its method is, because JSON-RPC forbids replying to a notification.
     *
     * @param message the incoming parsed JSON-RPC message (as a Rec)
     * @return the JSON-RPC response to send (noobj for notifications/errors)
     */
    public Obj handleMessage(final Obj message) {
        try {
            // If the input is not a Rec (e.g. a plain string), pass it through
            if (!message.isRec()) {
                return message;
            }
            final Rec json = message.asRec();
            final String method = json.at(uri("method")).isNoObj() ? "" : json.at(uri("method")).toCleanString();
            final Obj id = json.at(uri(ID));
            final Rec params = json.at(uri("params")).isNoObj() ? rec() : json.at(uri("params")).asRec();

            LOG.debug("mcp request: method=%s, id=%s, params=%s", method, id, params);

            final Obj response = switch (method) {
                case "tools/list" -> handleToolsList(id, params);
                case "tools/call" -> handleToolsCall(id, params);
                case "resources/list" -> handleResourcesList(id, params);
                case "resources/read" -> handleResourcesRead(id, params);
                case "resources/templates/list" -> handleResourcesTemplatesList(id, params);
                case "prompts/list" -> handlePromptsList(id, params);
                case "prompts/get" -> handlePromptsGet(id, params);
                case "initialize" -> handleInitialize(id, params);
                case "server/discover" -> handleServerDiscover(id, params);
                case "subscriptions/listen" -> handleSubscriptionsListen(id, params);
                case "ping" -> handlePing(id, params);
                // ONE arm for every notification, not a list of the ones implemented today: the protocol keeps
                // adding them beside the handlers (progress, message, roots/list_changed, …), and falling
                // through to the unknown-method arm answered a notification with a method-not-found error
                case String notification when notification.startsWith("notifications/") -> this.handleNotifications(id, notification);
                default -> handleUnknownMethod(id, method);
            };
            // a message with no id is a notification, and json-rpc forbids answering one — not even to name an
            // unknown method back at a sender that is not expecting (and cannot correlate) a response
            return id.isNoObj() ? noobj() : response;
        } catch (final Throwable e) {
            // Throwable (not Exception) — an Error such as a
            // StackOverflowError from a pathological regex in a tool
            // call must become a named fail payload, not escape to
            // the worker thread and drop the session
            LOG.error("error processing mcp message: %s -- %s", message, e.getMessage() == null ? e.getClass().getName() : e.getMessage());
            for (var ste : e.getStackTrace()) {
                LOG.error("  at %s.%s(%s:%d)", ste.getClassName(), ste.getMethodName(), ste.getFileName(), ste.getLineNumber());
            }
            return fail(e);
        }
    }

    /**
     * Transport entry point that parses a raw JSON-RPC body with schema awareness.
     * <p>
     * A single schema-blind pass ({@code MIME.APPLICATION_JSON.fromBytes}) mangles
     * string arguments — a {@code code::T} argument gets mtron-parsed or
     * quote-stripped before the tool ever sees it.  This does a two-phase parse: a
     * blind pass to resolve the tool, then a schema-aware pass (via a
     * {@link ObjJSONSerializer} parameterized with the tool's typed args) that
     * disambiguates each {@code arguments} value to its declared inst type — so the
     * tool never has to massage a JSON string back into its own type.
     *
     * @param rawJson the raw JSON-RPC body
     * @return the JSON-RPC response (noobj for notifications)
     */
    public Obj handleMessage(final String rawJson) {
        return this.handleMessage(ObjJSONSerializer.parse(rawJson), rawJson);
    }

    /**
     * Schema-aware dispatch given an already-blind-parsed message plus the raw JSON.
     * Reusing the caller's blind parse avoids re-parsing the body a second time
     * (the HTTP handler already parsed it for session detection).
     */
    public Obj handleMessage(final Obj blind, final String rawJson) {
        if (!blind.isRec()) return this.handleMessage(blind);
        final Rec json = blind.asRec();
        final String method = json.at(uri("method")).isNoObj() ? "" : json.at(uri("method")).toCleanString();
        if (!"tools/call".equals(method)) return this.handleMessage(blind);
        final Obj params = json.at(uri("params"));
        if (params.isNoObj() || !params.isRec()) return this.handleMessage(blind);
        final String toolName = params.asRec().at(uri(NAME)).isNoObj() ? "" : params.asRec().at(uri(NAME)).toCleanString();
        final Obj toolEntry = this.at(TOOL).orElse(rec0()).at(uri(toolName));
        if (toolEntry.isNoObj() || !toolEntry.isObjInst())
            return this.handleMessage(blind);
        final Inst toolInst = toolEntry.asInst();
        // a tool that declares a lhs (a non-trivial domain, e.g. eval's code lhs) schema-parses it beside its args, so
        // a string arrives as its declared type (code::T) rather than a guessed string
        final boolean hasLhs = !toolInst.tid().dom().isZero() && !toolInst.tid().dom().equals(ALL.maybe());
        final boolean hasArgs = toolInst.args().isRec();
        if (!hasLhs && !hasArgs)
            return this.handleMessage(blind);
        try {
            final java.util.LinkedHashMap<Obj, Obj> schemaJvm = new java.util.LinkedHashMap<>();
            if (hasArgs)
                schemaJvm.putAll(toolInst.args().asRec().jvm());
            if (hasLhs)
                schemaJvm.put(uri(LHS), toolInst.dom());
            final Obj schemaAware = ObjJSONSerializer.single()
                    .schema(rec(schemaJvm))
                    .readString(rawJson);
            return this.handleMessage(schemaAware);
        } catch (final Exception e) {
            // a schema'd argument failed to parse (e.g. malformed code::T) —
            // API it as a JSON-RPC error rather than a transport-level 400
            return mcpError(json.at(uri(ID)), jnt(-32603), str("invalid arguments: " + e.getMessage()));
        }
    }

    // ========================================
    // MCP Protocol Handlers (overridable by subclasses)
    // ========================================

    /**
     * Handle a {@code tools/list} request.
     * Returns the list of tools registered in this server's {@code tool} rec.
     */
    protected Obj handleToolsList(final Obj id, final Rec params) {
        return mcpResponse(id, rec(
                uri("tools"), lst(this.at(TOOL).orElse(rec0()).elements()
                        .map(kv -> {
                            try {
                                final Obj toolEntry = kv.second();
                                if (!toolEntry.isObjInst())
                                    return rec(uri(NAME), str(kv.first().uriValue().toString()),
                                            uri(DESCRIPTION), str(ObjmtronSerializer.single().write(toolEntry)),
                                            uri("inputSchema"), rec(uri(TYPE), str(OBJECT), uri("properties"), rec()));
                                final ToolSpecification spec = mTool.mtronInstToolSpecification(mTool.mtronInstToDocs(toolEntry.asInst())).get0();
                                // advertised by KEY, not by spec.name(): the key is what tools/call resolves, and a
                                // keyed entry's key is the name its author published
                                return (Obj) rec(uri(NAME), str(kv.first().uriValue().toString()),
                                        uri(DESCRIPTION), str(null == spec.description() ? "<no description>" : spec.description()),
                                        uri("inputSchema"), jsonSchemaToRec(spec.parameters()));
                            } catch (final Exception e) {
                                return null;
                            }
                        })
                        .filter(Objects::nonNull)
                        .toList())));
    }

    /**
     * Handle a {@code tools/call} request.
     * Looks up the named tool and applies it with the supplied arguments.
     */
    protected Obj handleToolsCall(final Obj id, final Rec params) {
        // A TOOL CALL'S STDOUT IS ITS CALLER'S (Marko, 2026-12-25): what the tool prints (eval_mtron's program, a shared
        // console job's answer) is kept, through its threads and its result's writing, and the result leads with it as
        // the std:out of a source header, [== | [std:out=>'3'] | ==] — text the model reads, and a header-aware
        // mcp_client acts on. Taken by every answer, a failure's too, so the capture closes with the call
        final mSystem.Capture printed = new mSystem.Capture();
        try {
            final String toolName = params.at(uri(NAME)).isNoObj() ? "" : params.at(uri(NAME)).toCleanString();
            final Rec arguments = params.at(uri("arguments")).isNoObj() ? rec() : params.at(uri("arguments")).asRec();
            final Obj toolEntry = this.at(TOOL).orElse(rec0()).at(uri(toolName));
            if (toolEntry.isNoObj()) {
                return mcpError(id, jnt(-32601), str("tool not found: " + toolName));
            } else {
                final Inst toolInst = toolEntry.asInst();
                final Obj toolResult = printed.call(() -> mTool.applyArguments(toolInst, arguments));
                if (toolResult.isFail()) {
                    return mcpError(id, jnt(-32603), str(mSystem.Helper.header(printed.take()) + toolResult.asFail().message()));
                }
                // Result is serialized to plain (TRANSPARENT) JSON — no OPAQUE
                // _tid/_bid envelope, so stock MCP clients can consume it.
                // NOTE: TRANSPARENT flattens objs/rel/type to a JSON array, which
                // the client currently reads back as lst::T (not objs/rel/type).
                // Recovering those faithfully needs the client to know the tool's
                // rng (an outputSchema in tools/list) — deferred.
                final String json = printed.call(() -> ObjJSONSerializer.simple().write(toolResult).toString());
                return mcpResponse(id, rec(uri(CONTENT), lst(rec(
                        uri(TYPE), str(TEXT),
                        uri(TEXT), str(mSystem.Helper.header(printed.take()) + json)))));
            }
        } catch (final Exception e) {
            return mcpError(id, jnt(-32603), str(mSystem.Helper.header(printed.take()) + "error: %s".formatted(e)));
        } finally {
            printed.close();
        }
    }

    /**
     * Handle a {@code resources/list} request.
     * Returns the list of resources registered in this server's {@code resource} rec.
     */
    protected Obj handleResourcesList(final Obj id, final Rec params) {
        return mcpResponse(id, rec(uri("resources"), lst(this.at(RESOURCE)
                .orElse(rec0())
                .jvm()
                .values()
                .stream()
                .map(r -> {
                    final Map<Obj, Obj> m = r.asRec().jvm();
                    // A resource rec need not carry the keys this listing reads: `m.get` returns null for an
                    // absent one. Passing that null into the response left the item without a name field at all
                    // (which the MCP schema check rejects, dropping the entry), and guarding it by calling
                    // isNoObj() on the null then threw inside the stream and emptied the entire list. So nothing
                    // is assumed present, and a rec with no uri is not a resource. When there is no name, the uri
                    // names it — the convention the tools and prompts listings already use.
                    final Obj uriObj = m.get(uri(URI));
                    if (null == uriObj || uriObj.isNoObj())
                        return (Obj) null;
                    final Obj name = m.get(uri(NAME));
                    final Obj description = m.get(uri(DESC));
                    final String uriText = uriObj.uriValue().toString();
                    final Rec item = rec(
                            uri(URI), str(uriText),
                            uri(NAME), null == name || name.isNoObj() ? str(uriText) : str(name.toCleanString()),
                            uri(DESCRIPTION), null == description || description.isNoObj() ? noobj() : str(description.toCleanString()));
                    if (m.containsKey(uri(REFERENCE)))
                        item.at(uri(REFERENCE), m.get(uri(REFERENCE)), MUTABLE);
                    return (Obj) item;
                })
                .toList())));
    }

    /**
     * Handle a {@code resources/read} request.
     * Resolves the named resource and returns its contents.
     */
    protected Obj handleResourcesRead(final Obj id, final Rec params) {
        final String resourceUri = params.at(uri(URI)).isNoObj() ? "" : params.at(uri(URI)).toCleanString();
        final Obj entry = this.at(RESOURCE).orElse(rec0()).jvm().get(uri(resourceUri));
        if (null == entry || entry.isNoObj()) {
            return mcpError(id, jnt(-32602), str("resource not found: " + resourceUri));
        }
        final Map<Obj, Obj> m = entry.asRec().jvm();
        // large resource: emit the reference path AS the text, not a non-standard field
        final Obj content = m.containsKey(uri(REFERENCE)) ? m.get(uri(REFERENCE)) : m.get(uri(TEXT));
        return mcpResponse(id, rec(uri("contents"), lst(rec(
                uri(URI), str(resourceUri),
                uri(TEXT), content,
                uri("mimeType"), str(MIME.MIMEType.fromExtension(resourceUri, MIME.MIMEType.TEXT_PLAIN).value)))));
    }

    /**
     * Handle a {@code resources/templates/list} request.
     * Resolves the named resource and returns its contents.
     */
    protected Obj handleResourcesTemplatesList(final Obj id, final Rec params) {
        return mcpResponse(id, rec(uri("resourceTemplates"), lst()));
    }

    /**
     * Handle a {@code prompts/list} request.
     * Returns the list of prompts registered in this server's {@code prompt} rec.
     */
    protected Obj handlePromptsList(final Obj id, final Rec params) {
        return mcpResponse(id, rec(
                uri("prompts"), lst(this.at(PROMPT).orElse(rec0()).elements()
                        .map(kv -> (Obj) rec(
                                uri(NAME), str(kv.first().uriValue().toString()),
                                uri(DESCRIPTION), str(ObjmtronSerializer.single().write(kv.second()))))
                        .toList())));
    }

    /**
     * Handle a {@code prompts/get} request.
     * Resolves the named prompt and returns its rendered messages.
     */
    protected Obj handlePromptsGet(final Obj id, final Rec params) {
        final String promptName = params.at(uri(NAME)).isNoObj() ? "" : params.at(uri(NAME)).toCleanString();
        final Obj promptEntry = this.at(PROMPT).orElse(rec0()).at(uri(promptName));
        if (promptEntry.isNoObj()) {
            return mcpError(id, jnt(-32602), str("prompt not found: " + promptName));
        } else {
            final Obj resolved = promptEntry.resolve(noobj());
            return mcpResponse(id, rec(uri("messages"), lst(rec(
                    uri("role"), str("user"),
                    uri(CONTENT), rec(
                            uri(TYPE), str("text"),
                            uri(TEXT), str(resolved.toCleanString()))))));
        }
    }

    /**
     * Handle an {@code initialize} request.
     * Returns server capabilities and info based on the presence of tools/resources/prompts.
     */
    protected Obj handleInitialize(final Obj id, final Rec params) {
        final boolean hasTools = !this.at(TOOL).isNoObj();
        final boolean hasResources = !this.at(RESOURCE).isNoObj();
        final boolean hasPrompts = !this.at(PROMPT).isNoObj();
        final Rec caps = rec();
        if (hasTools) caps.at(uri("tools"), rec(), Rec.MUTABLE);
        if (hasResources) caps.at(uri("resources"), rec(), Rec.MUTABLE);
        if (hasPrompts) caps.at(uri("prompts"), rec(), Rec.MUTABLE);
        return mcpResponse(id, rec(
                uri("protocolVersion"), str(PROTOCOL_VERSION),
                uri("capabilities"), caps,
                uri("serverInfo"), rec(
                        uri(NAME), str("metatron-mcp"),
                        uri("version"), str("0.1.0"))));
    }

    /**
     * Handle a {@code server/discover} request (2026-07-28 spec "Discovery").
     * Lets a client query supported protocol versions, capabilities, and identity
     * before any other request.  We only advertise the version we actually speak.
     */
    protected Obj handleServerDiscover(final Obj id, final Rec params) {
        final boolean hasTools = !this.at(TOOL).isNoObj();
        final boolean hasResources = !this.at(RESOURCE).isNoObj();
        final boolean hasPrompts = !this.at(PROMPT).isNoObj();
        final Rec caps = rec();
        if (hasTools) caps.at(uri("tools"), rec(), Rec.MUTABLE);
        if (hasResources) caps.at(uri("resources"), rec(), Rec.MUTABLE);
        if (hasPrompts) caps.at(uri("prompts"), rec(), Rec.MUTABLE);
        return mcpResponse(id, rec(
                uri("resultType"), str("complete"),
                uri("supportedVersions"), lst(str(PROTOCOL_VERSION)),
                uri("capabilities"), caps,
                uri("serverInfo"), rec(
                        uri(NAME), str("metatron-mcp"),
                        uri("version"), str("0.1.0"))));
    }

    /**
     * Handle a {@code subscriptions/listen} request (2026-07-28 spec "Subscriptions").
     * <p>
     * Registers a metatron {@code ?subq} pub/sub subscription for each URI in
     * {@code params.notifications.resourceSubscriptions}, then acknowledges the
     * subset it agreed to honor. When a subscribed resource mutates, the sub's code
     * fires and captures a {@code notifications/resources/updated} rec into a
     * per-server outbox ({@code <server>subscriptions/<id>?incrq}).
     * <p>
     * NOTE: {@code subscriptions/listen} is a long-lived (SSE) stream in the spec —
     * the acknowledgment and pushed notifications normally travel out-of-band on
     * that stream. This server is request/response, so delivery is deferred: we
     * register the subscription and return the acknowledgment as the JSON-RPC
     * response, while fired notifications accumulate in the outbox for a future
     * transport to drain.
     */
    protected Obj handleSubscriptionsListen(final Obj id, final Rec params) {
        final Obj notifications = params.at(uri("notifications"));
        final Rec acked = rec();
        if (!notifications.isNoObj() && notifications.isRec()) {
            final Rec notif = notifications.asRec();
            final Obj resourceSubs = notif.at(uri("resourceSubscriptions"));
            if (!resourceSubs.isNoObj() && resourceSubs.isLst()) {
                final List<Obj> ackedUris = new ArrayList<>();
                for (final Obj u : resourceSubs.asLst().lstValue()) {
                    final fURI target = f(u.toCleanString());
                    if (this.subscribeResource(id, target))
                        ackedUris.add(uri(target));
                }
                acked.at(uri("resourceSubscriptions"), lst(ackedUris), MUTABLE);
            }
            // echo the list-changed booleans the server agrees to honor (we accept them
            // but do not yet emit list_changed notifications — see the deferral note).
            for (final String flag : List.of("toolsListChanged", "promptsListChanged", "resourcesListChanged")) {
                final Obj v = notif.at(uri(flag));
                if (!v.isNoObj()) acked.at(uri(flag), v, MUTABLE);
            }
        }
        return mcpResponse(id, rec(uri("notifications"), acked));
    }

    /**
     * Register a {@code ?subq} subscription for {@code target}. The sub's code fires
     * with {@code lhs = pub::T = lst([changed_uri, new_obj])} whenever {@code target}
     * mutates, and captures a {@code notifications/resources/updated} rec to the
     * server's subscription outbox. Returns false (and skips registration) when the
     * target is not backed by any registered space.
     */
    private boolean subscribeResource(final Obj id, final fURI target) {
        if (!Machine.current().memory().hasSpaceFor(target)) {
            LOG.warn("no space for resource subscription target %s — skipping", target);
            return false;
        }
        final fURI outbox = this.subscriptionOutbox(id);
        Machine.current().memory().write(target.addQ(SUBQ), rec(mutableMap(
                uri(TARGET), uri(target),
                uri(CODE), instC(f("mcp_resource_updated").dom(LST_TID).rng(NOOBJ_TID), lst(), (lhs, inst) -> {
                    final Obj changed = lhs.asLst().at(0);
                    final Obj value = lhs.asLst().at(1);
                    Machine.current().memory().write(outbox, rec(mutableMap(
                            uri(METHOD), uri("notifications/resources/updated"),
                            uri("params"), rec(uri(URI), changed, uri(VALUE), value),
                            uri("subscriptionId"), id)));
                    return noobj();
                })), SUBQ_SUB_TID, null));
        return true;
    }

    /**
     * The location where fired subscription notifications are captured, keyed by the
     * {@code subscriptions/listen} request id so concurrent subscriptions don't collide.
     * Falls back to a fixed region when the server has no vid (bare test servers).
     */
    private fURI subscriptionOutbox(final Obj id) {
        return this.outbox().extend(id.toCleanString()).addQ(INCRQ);
    }

    /**
     * Where this server's fired subscription notifications are captured — the region a transport drains to push them:
     * {@code <vid>/subscriptions}, or a fixed region when the server has no vid (bare test servers, and the servers a
     * transport handler builds for itself).
     */
    public fURI outbox() {
        return null == this.vid()
                ? f("/m/web/mcp/subscriptions")
                : this.vid().extend("subscriptions");
    }

    /**
     * Handle a {@code ping} request.
     * Returns an empty success response.
     */
    protected Obj handlePing(final Obj id, final Rec params) {
        return mcpResponse(id, rec());
    }

    /**
     * Handle a client's notification — {@code notifications/initialized}, {@code notifications/cancelled},
     * {@code notifications/progress}, {@code notifications/roots/list_changed}, and any notification a later
     * revision adds. A notification carries no id and is never answered, so there is nothing to return.
     * <p>
     * {@code notifications/roots/list_changed} says the client's filesystem roots moved. The 2025-03-26
     * revision follows it with a {@code roots/list} request back to the client; this server never asks for
     * roots (it has no filesystem boundary of its own), and the 2026-07-28 revision removes roots and this
     * notification outright — so accepting it, which is what keeping it out of the unknown-method arm means,
     * is the whole contract.
     */
    protected Obj handleNotifications(final Obj id, final String method) {
        return noobj();
    }

    /**
     * Handle an unknown or unrecognized JSON-RPC method.
     * Returns a method-not-found error (code -32601).
     */
    protected Obj handleUnknownMethod(final Obj id, final String method) {
        if (method.isBlank())
            return noobj();
        LOG.error("unknown mcp method: %s", method);
        return mcpError(id, jnt(-32601), str("method not found: " + method));
    }

// ========================================
// JSON-RPC Helpers
// ========================================

    protected static Obj mcpResponse(final Obj id, final Rec result) {
        final Rec response = rec(
                uri(JSONRPC), str("2.0"),
                uri(RESULT), result);
        if (!id.isNoObj()) {
            response.at(uri(ID), id, Rec.MUTABLE);
        }
        return response;
    }

    protected static Obj mcpError(final Obj id, final Obj code, final Obj message) {
        final Rec response = rec(
                uri(JSONRPC), str("2.0"),
                uri("error"), rec(
                        uri(CODE), code,
                        uri(MESSAGE), message));
        if (!id.isNoObj()) {
            response.at(uri(ID), id, Rec.MUTABLE);
        }
        return response;
    }

// ========================================
// JSON Schema helper
// ========================================

    /**
     * Serialize a LangChain4j {@link JsonSchemaElement} to the MCP wire format
     * (a mtron rec with {@code type}/{@code properties}/{@code required}).
     */
    protected static Rec jsonSchemaToRec(final JsonSchemaElement element) {
        if (null == element)
            return rec(uri(TYPE), str(OBJECT), uri("properties"), rec());
        final Rec base;
        if (element instanceof JsonObjectSchema obj) {
            final Rec properties = rec();
            obj.properties().forEach((name, sub) -> properties.at(uri(name), jsonSchemaToRec(sub), Rec.MUTABLE));
            base = rec(uri(TYPE), str(OBJECT),
                    uri("properties"), properties,
                    uri(REQUIRED), lst(obj.required().stream().map(s -> (Obj) str(s)).toList()));
        } else if (element instanceof JsonArraySchema arr) {
            base = rec(uri(TYPE), str("array"), uri("items"), jsonSchemaToRec(arr.items()));
        } else if (element instanceof JsonBooleanSchema) {
            base = rec(uri(TYPE), str("boolean"));
        } else if (element instanceof JsonIntegerSchema) {
            base = rec(uri(TYPE), str("integer"));
        } else if (element instanceof JsonNumberSchema) {
            base = rec(uri(TYPE), str("number"));
        } else if (element instanceof JsonStringSchema) {
            base = rec(uri(TYPE), str("string"));
        } else if (element instanceof JsonEnumSchema en) {
            base = rec(uri(TYPE), str("string"), uri("enum"), lst(en.enumValues().stream().map(s -> (Obj) str(s)).toList()));
        } else if (element instanceof JsonReferenceSchema ref) {
            base = rec(uri("$ref"), str(ref.reference()));
        } else if (element instanceof JsonAnyOfSchema anyOf) {
            base = rec(uri("anyOf"), lst(anyOf.anyOf().stream().map(e -> (Obj) jsonSchemaToRec(e)).toList()));
        } else {
            base = rec(uri(TYPE), str("string"));
        }
        final String description = element.description();
        if (null != description && !description.isBlank())
            base.at(uri(DESCRIPTION), str(description), Rec.MUTABLE);
        return base;
    }

// ========================================
// Public API for transport wrappers
// ========================================

    /**
     * Returns the serialization IO config for MCP (JSON in/out).
     */
    public WebSocketRec.IO getIO() {
        return new WebSocketRec.IO(
                MIME.MIMEType.of(MIME.MIMEType.APPLICATION_JSON.value),
                MIME.MIMEType.of(MIME.MIMEType.APPLICATION_JSON.value));
    }

// ========================================
// Helper — the shared ladder every transport and every constructor uses
// ========================================

    /**
     * The ladders that used to live, slightly differently, in each transport and each server type.
     *
     * @author Marko A. Rodriguez (http://markorodriguez.com)
     */
    public static final class Helper {

        private static final GraphittyLogger LOG = Graphitty.log(Helper.class);

        private Helper() {
            // do nothing
        }

        /**
         * Reshape a server config into the form {@code mcp_server::T} declares, so a constructor can hand the
         * result to {@code super(...)} and pass the predicate check.
         * <p>
         * Only {@code tool} needs reshaping: a server's tools may be written as a <em>collection</em> —
         * {@code tool => [!*eval, !*read_memory]} — because that is how a {@code tool_feature} names its tools,
         * and an author should not have to type a tool's name twice. The key is always derived from the
         * instruction ({@link mTool#toolName}) rather than taken from the author, because {@code tools/list}
         * advertises the derived name and {@code tools/call} looks it up by rec key: a hand-written key that
         * disagreed would list a tool that can never be called.
         */
        public static Map<Obj, Obj> restructure(final Map<Obj, Obj> jvm) {
            final Obj tool = null == jvm ? null : jvm.get(uri(TOOL));
            if (null == tool || tool.isNoObj())
                return jvm;
            final Map<Obj, Obj> restructured = mutableMap();
            restructured.putAll(jvm);
            restructured.put(uri(TOOL), tools(tool));
            return restructured;
        }

        /**
         * Normalize a {@code tool} field — a list of instruction references, a bare instruction, or an
         * already-keyed rec — into the name-keyed rec {@link #handleToolsCall} reads.  Idempotent, and total:
         * an entry it cannot name is left alone under whatever key it already had rather than failing the
         * server, so no server that worked before stops working.
         */
        public static Rec tools(final Obj collection) {
            final Rec tools = rec();
            if (collection.isNoObj())
                return tools;
            if (collection.isLst())
                collection.asLst().lstValue().forEach(entry -> keyed(tools, null, entry, true));
            else if (collection.isRec() && !collection.asRec().has(uri(INST)))
                collection.asRec().jvm().forEach((key, value) -> keyed(tools, key, value, false));
            else
                keyed(tools, null, collection, true);
            return tools;
        }

        /**
         * Put one entry under the name a client will see.
         * <p>
         * Two kinds of entry, two kinds of name, and the difference is deliberate:
         * <ul>
         *   <li><b>an authored key is the name.</b> A keyed collection is written by hand, and its keys are
         *   what that server publishes — the emulator's {@code adduser} / {@code deluser} / {@code tools_call}
         *   are the names its own {@code tools_call} resolves emulated tools by, and the name a client calls.
         *   Re-deriving those would rename a live contract.</li>
         *   <li><b>a collection entry is named by its instruction.</b> {@code tool => [!*eval]} says "this
         *   instruction, as a tool", and the only stable name for that is the instruction's flattened tid
         *   ({@code m_inst_eval}) — the same name it has on every other server it is mounted on.</li>
         * </ul>
         * Either way the name it is received under is the name {@code tools/list} advertises, so a client that
         * follows the listing can always call what it saw.
         */
        private static void keyed(final Rec tools, final Obj key, final Obj value, final boolean derived) {
            if (null == value || value.isNoObj())
                return;
            // `!*eval` is a deferred pointer (auto_from), and a boot file names its tools that way — it means
            // "whatever `eval` resolves to right now". Dereferencing here is what turns the pointer into the
            // instruction (and lets its tid name the tool); left unresolved it would key as `m_inst_auto_from`.
            final Obj dereferenced = value.dereference();
            final Obj named = null != dereferenced && !dereferenced.isNoObj() ? dereferenced : value;
            if (!derived && null != key && !key.isNoObj()) {
                tools.jvm().put(key, named);
                return;
            }
            final Obj entry = named.isObjInst()
                    ? named
                    : named.isRec() && named.asRec().has(uri(OBJ)) ? named.asRec().atDirect(uri(OBJ)) : named;
            if (entry.isObjInst())
                tools.jvm().put(uri(mTool.toolName(entry.asInst().tid())), named);
            else if (null != key && !key.isNoObj())
                tools.jvm().put(key, named);
            else
                LOG.warn("mcp tool entry has no name and is not an instruction — ignoring: %s", value);
        }

        /**
         * Resolve a route value to an mcp server: a uri that reads back to one, an {@code mcp_server} type
         * materialized through its constructor, or a server already.  The ladder ws, http and stdio all
         * resolve their {@code server}/route values with, so a "server" cannot mean three different things.
         */
        public static Obj resolve(final Obj target) {
            // a boot file writes `server => !*<~::mem/space/mcp/basic_server>` — dereference the pointer before
            // deciding which of the three structures this is
            final Obj dereferenced = null == target ? null : target.dereference();
            final Obj pointer = null != dereferenced && !dereferenced.isNoObj() ? dereferenced : target;
            final Obj read = null != pointer && pointer.isUri() ? Machine.current().memory().read(pointer.uriValue()) : pointer;
            if (null == read || read.isNoObj())
                return noobj();
            if (read.isType() && read.asType().hasConstructor()
                    && Obj.Helper.specificType(read).test(webInstSet.MCP_SERVER_TYPE)) {
                final Obj server = read.asType().constructor().apply(rec()).as();
                if (!server.isFail())
                    return server;
            }
            return read;
        }

        /**
         * A JSON-RPC error, for a carrier that must answer one outside the protocol handlers (a line that
         * never parsed, say, where there is no id to echo).
         */
        public static Obj error(final Obj id, final int code, final String message) {
            return mcpError(id, jnt(code), str(message));
        }
    }

}
