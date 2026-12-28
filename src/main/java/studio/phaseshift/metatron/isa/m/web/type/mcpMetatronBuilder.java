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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mSkill;
import studio.phaseshift.metatron.isa.m.ai.llm.type.mTool;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Parser;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Executor;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRecClient;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DOCQ;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.MUTABLE;
import static studio.phaseshift.metatron.isa.m.mInstSet.rec;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_at_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.*;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class mcpMetatronBuilder {

    private static final GraphittyLogger LOG = Graphitty.log(mcpMetatronBuilder.class);

    private static final int LARGE_RESOURCE_THRESHOLD =
            262_144; // 256 KB — above this, expose a reference, not inline content

    private mcpMetatronBuilder() {
        // do nothing
    }

    /**
     * The single transport-agnostic MCP server type exposing the metatron-native
     * tools ({@code eval_mtron}, {@code list_space}, {@code machine_info}, …).
     * Both {@code http_server} and {@code ws_server} wrap this {@link mcpServer} in
     * their respective transport handler ({@code mcp_httpHandler} /
     * {@code mcp_wsHandler}).
     */
    public static final fURI MCP_MTRON_SERVER_TID = WEB_ISA_TID.extend("mcp").extend("mcp_mtron");
    /**
     * the tool a client of this server declares a metatron node's primitives through (mcpClient): eval_mtron is its
     * eval, and carries its from and to as programs. One written form for both sides, so a rename here cannot silently leave
     * a client without them.
     */
    public static final fURI EVAL_MTRON_TID = MCP_MTRON_SERVER_TID.extend("eval_mtron");
    /**
     * eval_mtron's second argument, {@code mime=>application/x-mtron}: the mime type its answer is rendered in
     */
    public static final String MIME_ARG = "mime";

    public static final Type MCP_MTRON_SERVER_TYPE = mcpMetatronBuilder.server();

    public static Type server() {
        return TypeBuilder.build()
                .tid(MCP_SERVER_TID)
                .vid(MCP_MTRON_SERVER_TID)
                .isaPredicate(rec(
                        uri(TOOL).maybe().asUri(), rec(URI_TYPE, INST_TYPE).maybe(),
                        uri(RESOURCE).maybe().asUri(), T(ALL),
                        uri(PROMPT).maybe().asUri(), T(ALL)))
                .constructor(instC(
                        INST_CTOR_TID.dom(ALL.maybe()).rng(MCP_MTRON_SERVER_TID), lst(T(REC_TID)), (lhs, inst) -> {
                            final Rec config = inst.arg(0).asRec();
                            return new mcpServer(build(config.jvm(), config.vid()), MCP_SERVER_TID, config.vid());
                        }))
                .create();
    }

    /**
     * The unique instruction tid for a metatron-native tool.  Tools live under
     * the {@code /m/inst} instruction namespace (disambiguated by name) so that
     * {@code mTool} can map tid → name → docs without collision, and so the
     * docq QProc mounted on the instruction space resolves them.
     */
    private static fURI toolTid(final String name) {
        return MCP_MTRON_SERVER_TID.extend(name);
    }

    /**
     * How long console_submit waits for a job's answer before it hands back the job's machine instead, in millis
     * (Marko, 2026-12-02: most jobs answer within it, and an answer saves the agent a status round trip).
     */
    private static final long SUBMIT_WAIT = 5000L;

    /**
     * The VM's executor — the console named by an explicit {@code console} arg, read at its vid, else the live
     * console of this process, else the machine's own at {@code ~/sys/executor} — when it allows an agent {@code tool}
     * (see {@code :collab}). Every console tool starts here, so a refusal reads the same from each.
     *
     * @throws MTronException when there is no executor to share, or it does not allow the tool
     */
    private static Executor executor(final Obj console, final String tool) {
        final fURI vid = console.isNoObj()
                ? (null == Console.LOCAL_INSTANCE ? null : Console.LOCAL_INSTANCE.vid())
                : console.uriValue();
        // THE CONSOLE'S, ELSE THE VM'S: a console files the VM's executor under its own address, and a VM with no
        // console still serves one, so a headless boot's tools reach the same funnel as a console's.
        final Obj fromConsole = null == vid ? noobj() : Machine.read(vid.extend(EXECUTOR));
        final Executor exec = fromConsole instanceof Executor named ? named
                : Machine.Helper.executor() instanceof Executor machine ? machine : null;
        if (null == exec)
            throw MTronException.of("no executor to share at %s", null == vid ? "this process" : vid);
        if (!exec.allows(tool))
            throw MTronException.of(
                    "the console does not allow %s — turn it on with :collab %s",
                    tool, SUBMIT.equals(tool) ? "on" : "+" + tool);
        return exec;
    }

    /**
     * The longest a window waits for the stream to move, in millis: an MCP call is not a subscription.
     */
    private static final long MAX_WAIT = 30_000L;

    /**
     * A WINDOW on one of the executor's access points (the stream's {@code history}, or the {@code chat}): from {@code seq} on,
     * the first {@code max} entries (the cursor a reader pages forward by, waiting up to {@code timeout} millis for an
     * entry to be posted), else the newest {@code max}; only {@code user}'s when one is named.
     * <p>
     * {@code next} is the seq to read on from, so a reader that hands it back neither skips nor repeats an entry — a
     * filter on seq, never a position, because the history keeps only the newest and the ledgers share one count. A
     * window that is not full has read every entry posted before it was read, so {@code next} moves past them all,
     * the other ledger's and other users' included: a long poll woken by an entry it does not show never wakes on it
     * again.
     */
    private static Rec window(
            final Executor exec, final String stream, final Obj seq, final Obj max, final Obj user, final Obj timeout)
            throws InterruptedException {
        final long take = Math.max(0L, max.orElse(jnt(20)).intValue());
        // every entry below the seq the wait answers is on a ledger before the access point below is read
        final long posted = seq.isNoObj()
                ? exec.await(-1L, 0L)
                : exec.await(seq.intValue(), Math.clamp(timeout.orElse(jnt(0)).intValue(), 0L, MAX_WAIT));
        final List<Obj> entries = exec.at(uri(stream)).asLst().lstValue().stream()
                .filter(entry -> seq.isNoObj() || entry.asRec().at(uri(SEQ)).intValue() >= seq.intValue())
                .filter(entry -> user.isNoObj() || user.equals(entry.asRec().at(uri(USER))))
                .toList();
        final List<Obj> window = seq.isNoObj()
                ? entries.subList((int) Math.max(0L, entries.size() - take), entries.size())
                : entries.subList(0, (int) Math.min(take, entries.size()));
        final long after =
                window.isEmpty() ? 0L : window.getLast().asRec().at(uri(SEQ)).intValue() + 1;
        return rec(
                uri(stream),
                lst(window.toArray(Obj[]::new)),
                uri(NEXT),
                jnt(window.size() < take || 0L == take ? Math.max(after, posted) : after));
    }

    /**
     * Render a tool's answer through the caller's {@code mime} — a JSON mime answers the value
     * itself, anything else renders through its own serializer as a str. The shared-console tools
     * default to {@code application/x-mtron-ui}, the console's own markup.
     * <p>
     * THE DEFAULT RENDER IS CLIPPED (Marko, 2026-12-03). MIME's mtron-ui serializer is the
     * pretty-print instance, which is {@code noClip} — so a job that answered a fat obj (a whole
     * transcript, a big doc) came back as the whole obj and burned the reader's budget. The
     * diagnostic instance is the same structure minus color/pager, with the console's own clip limits
     * (rec/lst capped, nested str/bytes/fail capped), so a fat answer is a bounded string.
     */
    private static Obj mimeRender(final Obj result, final Obj mimeArg) {
        final MIME.MIMEType mime = MIME.MIMEType.of(
                mimeArg.orElse(uri(MIME.MIMEType.APPLICATION_MTRON_UI.value))
                        .uriValue()
                        .toString(),
                MIME.MIMEType.APPLICATION_MTRON_UI);
        final Obj leaving = Network.Helper.networkNormalize(result, MCP_TRANSPORT);
        if (mime.isJson()) return leaving;
        final ObjSerializer<?> serializer = mime.isMtronUI() ? ObjmtronUISerializer.diagnostic() : mime.serializer();
        return str(new String(serializer.outputBytes(leaving).array(), StandardCharsets.UTF_8));
    }

    /**
     * WHAT A FINISHED JOB PRINTED (its answer's std:out on the shared console's stream) printed again on this tool call's
     * stdout, so the call's answer leads with it as any tool's answer leads with what it printed (mcpServer).
     */
    private static void printedBy(final Rec received) {
        final Obj printed = received.at(uri(STD_OUT));
        if (printed.isStr()) mSystem.out().print(printed.strValue());
    }

    /**
     * WHAT A TOOL ANSWERS LEAVES THIS HOST, so it names its place by the network (Network.Helper#networkNormalize). A
     * tool renders before it knows the listener that carries it, a socket's route or a process's stdio, so its place is
     * named by the bare host name, as a machine with no listener for the transport names it.
     */
    private static final fURI MCP_TRANSPORT = f("mcp:");

    // ========================================
    // Shared metatron-native tool definitions
    // ========================================

    /**
     * Build the metatron-native MCP tool definitions and merge them into the
     * supplied jvm map.  Caller-supplied entries always win — this method
     * never overwrites existing keys.
     * <p>
     * Shared by the transport-agnostic {@code mcp_mtron} server (wrapped by
     * {@code mcp_httpHandler} / {@code mcp_wsHandler} at the space level).
     *
     * @param base the caller-supplied jvm map (may contain tools/resources/prompts)
     * @param vid  the type VID for tool TID namespacing
     * @return a new map with metatron-native tools merged in
     */
    public static Map<Obj, Obj> build(final Map<Obj, Obj> base, final fURI vid) {
        final Map<Obj, Obj> jvm = new LinkedHashMap<>(base);

        // ── tools ────────────────────────────────────────────────────────────
        if (!jvm.containsKey(uri(TOOL))) {
            final Rec tools = rec(mutableMap());
            tools.at(
                    uri(mTool.toolName(toolTid("write_memory"))),
                    docWrap(
                            instC(
                                    toolTid("write_memory").dom(ALL.maybe()).rng(ALL.maybeSome()),
                                    rec(
                                            uri("current_memory"),
                                            ALL_TYPE,
                                            uri("previous_memory").maybe().asUri(),
                                            URI_TYPE),
                                    (lhs, inst) -> {
                                        final Obj previousMemory = Machine.read(inst.arg(f("previous_memory"), 1)
                                                                                        .uriValue());
                                        final fURI memoryBasePath =
                                                previousMemory.vid().retract(1).basePath();
                                        final Obj currentMemory = inst.arg(f("current_memory"), 0)
                                                .vid(CommonUtil.mintShortUUID(memoryBasePath, true));
                                        // THE LINKS ARE REFERENCES: a stored obj keeps no vid (Space.Helper.strip), so
                                        // a member's own vid
                                        // links nothing once the chain is stored, and each end is an !@ at its memory's
                                        // vid
                                        return rel(
                                                auto_at_(previousMemory.vid()).tryToInst(),
                                                auto_at_(currentMemory.vid()).tryToInst(),
                                                REL_TID,
                                                CommonUtil.mintShortUUID(memoryBasePath, true));
                                    }),
                            "noobj lhs",
                            "an memory chain relation (!@<previous> => !@<current>)@<vid> w/ id for future lookup",
                            Map.of(
                                    uri("current_memory"),
                                    "the memory to remember -- e.g. a str::T, a markdown::T, etc.",
                                    uri("previous_memory"),
                                    "a previous memory vid to chain current memory to"),
                            "(experimental) returns a memory relation of the form (!@<previous> => !@<current>)@<vid>, each end a reference that answers its memory anchored at its vid"),
                    MUTABLE);
            tools.at(
                    uri(mTool.toolName(toolTid("read_memory"))),
                    docWrap(
                            instC(
                                    toolTid("read_memory").dom(ALL.maybe()).rng(ALL.maybeSome()),
                                    rec(uri("memory_vid").maybe().asUri(), URI_TYPE),
                                    (lhs, inst) -> {
                                        final Obj memId = inst.arg(f("memory_vid"), 0);
                                        if (!memId.isNoObj()) return Machine.read(memId.uriValue());
                                        else return noobj();
                                    }),
                            "noobj lhs",
                            "the memory fragment by vid which can then be traversed with >>",
                            Map.of(uri("memory_vid"), "the vid of the memory to read"),
                            "(experimental) returns the result of reading the provided memory"),
                    MUTABLE);
            // eval_mtron — the foundational tool: evaluate metatron expressions. Its tid is its address, as every
            // tool's
            // is: named by its bare tool name, no space covered it, docWrap filed its docs nowhere, and every client
            // listed it with "<no description>"
            tools.at(
                    uri(mTool.toolName(EVAL_MTRON_TID)),
                    docWrap(
                            instC(
                                    EVAL_MTRON_TID
                                            .dom(ALL.maybe())
                                            .rng(ALL.maybeSome())
                                            .addQ(BLOCK),
                                    rec(
                                            uri(CODE),
                                            STR_TYPE,
                                            uri(MIME_ARG).maybe().asUri(),
                                            MIME_OBJ_TYPE),
                                    (lhs, inst) -> {
                                        // THE PROGRAM IS MTRON TEXT, evaluated as mtron_wsHandler evaluates a frame
                                        // (Machine.evaluate of the text, so a text compiled before is the code it
                                        // compiled to; a program handed an lhs starts with it, so it is read, then
                                        // compiled with it): JSON only carries the str, it never reads the program.
                                        // The tool BLOCKS, so no argument is applied before it runs: applied in its
                                        // args rec, a parsed code came back a join of the recs it answered (and folded
                                        // noobj where a seed was due), and a str expanded its own ${_} templates
                                        // against nothing
                                        try {
                                            final String source = inst.arg(CODE, 0).strValue();
                                            final Obj result = lhs.isNoObj()
                                                    ? Machine.evaluate(source)
                                                    : Machine.evaluate(lhs, Parser.Helper.toCode(Machine.parse(source)));
                                            // API evaluation failures as a fail (so callers can
                                            // report an MCP error) rather than flattening them to text
                                            if (result.isFail()) return result;
                                            final Obj leaving = Network.Helper.networkNormalize(result, MCP_TRANSPORT);
                                            // the mime argument picks the rendering: a JSON mime answers the value
                                            // itself, which the
                                            // mcp layer writes as JSON, and any other renders through its own
                                            // serializer as a str
                                            // (application/x-mtron, the default, as mtron)
                                            final MIME.MIMEType mime = MIME.MIMEType.of(
                                                    inst.arg(MIME_ARG, 1)
                                                            .orElse(uri(MIME.MIMEType.APPLICATION_MTRON.value))
                                                            .uriValue()
                                                            .toString(),
                                                    MIME.MIMEType.APPLICATION_MTRON);
                                            return !mime.isJson()
                                                    ? str(new String(
                                                    mime.serializer()
                                                            .outputBytes(leaving)
                                                            .array(),
                                                    StandardCharsets.UTF_8))
                                                    : leaving;
                                        } catch (final Exception e) {
                                            return fail(e);
                                        }
                                    }),
                            "noobj lhs",
                            "the result of the code evaluation",
                            Map.of(
                                    uri(CODE),
                                    "mtron code to evaluate",
                                    uri(MIME_ARG).maybe(),
                                    "result mime type (default application/x-mtron); common: application/x-mtron, application/json, application/x-mtron-ui, text/plain"),
                            "returns the result of evaluating the provided mtron expression"),
                    MUTABLE);
            // list_space — return an index of currently accessible spaces
            tools.at(
                    uri(mTool.toolName(toolTid("list_space"))),
                    docWrap(
                            instC(toolTid("list_space").dom(ALL.maybe()).rng(ALL.maybe()), lst(), (lhs, inst) -> {
                                final Map<Obj, Obj> spaces = new LinkedHashMap<>();
                                Memory.spaces(Machine.current().memory().spaces())
                                        .forEach(space -> spaces.put(
                                                null == space.vid() ? uri(space.pattern()) : uri(space.vid()),
                                                uri(space.pattern())));
                                return rec(spaces);
                            }),
                            "noobj lhs",
                            "a rec index of currently accessible spaces",
                            Map.of(),
                            "returns a rec identifying all active metatron spaces"),
                    MUTABLE);

            // machine_info — THE ORIENTATION TOOL: what VM am I in, and what does it call things?
            tools.at(
                    uri(mTool.toolName(toolTid("machine_info"))),
                    docWrap(
                            instC(toolTid("machine_info").dom(ALL.maybe()).rng(ALL.maybe()), lst(), (lhs, inst) -> {
                                if (!Machine.loaded()) return str("no machine loaded");
                                final Machine machine = Machine.current();
                                // COUNTS AND NAMES, NEVER THE TABLES. 500+ redirect rows in a tool result would burn an
                                // agent's whole budget; the actionable facts are the written forms it may write and the
                                // short
                                // names that are AMBIGUOUS, because those are the ones that bite.
                                final Obj isaPrefix = Machine.read(f("::instset/prefix"));
                                final Obj redirect = Machine.read(f("::mem/redirect"));
                                return rec(
                                        uri(MACHINE), rec(uri(VID), uri(machine.vid()), uri(TID), uri(machine.tid())),
                                        uri("spaces"),
                                        jnt(Memory.spaces(
                                                        machine.memory().spaces())
                                                    .size()),
                                        // the written forms the vocabulary answers to (math:cos, web:…), and their homes
                                        uri(PREFIX), isaPrefix.isRec() ? isaPrefix : rec(),
                                        // the peers this machine can NAME instead of connect (//ginger/a) — the WRITTEN FORM,
                                        // so a
                                        // reader copies a name it may write rather than the key the table stores
                                        uri(PEER), machine.network().prefixes(),
                                        // the name index: how big, and which names denote more than one home
                                        uri(REDIRECT),
                                        rec(
                                                uri("rows"),
                                                jnt(
                                                        redirect.isRec()
                                                                ? redirect.asRec()
                                                                .jvm()
                                                                .size()
                                                                : 0),
                                                uri("ambiguous"),
                                                lst(
                                                        redirect.isRec()
                                                                ? redirect
                                                                .asRec()
                                                                .jvm()
                                                                .entrySet()
                                                                .stream()
                                                                .filter(e ->
                                                                                e.getValue().stream()
                                                                                        .count()
                                                                                        > 1)
                                                                .map(e -> str(e.getKey()
                                                                                      .uriValue()
                                                                                      .name()))
                                                                .toList()
                                                                .toArray(Obj[]::new)
                                                                : new Obj[0])),
                                        // what the components have measured -- the network's wire and peers, and
                                        // the processor's evaluations (eval, time, fail); a switched-off one, nothing
                                        uri(ANALYSIS),
                                        rec(
                                                uri(NET),
                                                Analyzer.Helper.analysis(machine.network()
                                                                                 .analyzer()),
                                                uri(PROC),
                                                Analyzer.Helper.analysis(machine.processor()
                                                                                 .analyzer())));
                            }),
                            "noobj lhs",
                            "the machine's vid and tid, its spaces, and the three naming tables it answers to",
                            Map.of(
                                    uri(MACHINE),
                                    "the frame you are standing in: vid and tid",
                                    uri("spaces"),
                                    "how many spaces are mounted",
                                    uri(PREFIX),
                                    "the instruction sets' short names: <name> => the vid it denotes",
                                    uri(PEER),
                                    "the network's names for peers: <label> => the origin, usable as //label/path",
                                    uri(REDIRECT),
                                    "the name index: row count, and the short names that denote more than one home",
                                    uri(ANALYSIS),
                                    "what the components have measured: <component> => analysis::T (~::<component>/analyzer/analysis)"),
                            "returns what the running machine is, what it is called, and what it calls things"),
                    MUTABLE);

            // find_inst — gets lst of loaded /m instructions and documentation
            tools.at(
                    uri(mTool.toolName(toolTid("find_inst"))),
                    docWrap(
                            instC(
                                    toolTid("find_inst").dom(ALL.maybe()).rng(ALL.maybe()),
                                    rec(uri(PATTERN), URI_TYPE, uri(DOM).maybe(), URI_TYPE, uri(RNG).maybe(), URI_TYPE),
                                    (lhs, inst) -> {
                                        fURI pattern = inst.arg(f(PATTERN), 0).uriValue();
                                        if (inst.args().has(DOM))
                                            pattern = pattern.dom(
                                                    inst.arg(f(DOM), 1).uriValue());
                                        if (inst.args().has(RNG))
                                            pattern = pattern.rng(
                                                    inst.arg(f(RNG), 2).uriValue());
                                        return lst(Machine.current().memory().read(pattern.addQ(DOCQ)).stream()
                                                           .map(Obj::asRec)
                                                           .filter(o -> o.at(OBJ).isInst())
                                                           .map(o -> o));
                                    }),
                            "maybe an obj",
                            "lst of inst matching arg specification",
                            Map.of(
                                    uri(PATTERN),
                                    "the inst tid to match",
                                    uri(DOM),
                                    "the dom of inst to match (can be added to pattern arg)",
                                    uri(RNG),
                                    "the rng of inst to match (can be added to pattern arg"),
                            "returns a lst of all instruction pattern matches w/ documentation",
                            "find_inst(plus,int,int)",
                            "find_inst(plus?int<=int)"),
                    MUTABLE);

            // ── shared console: the agent and the console submit to the same executor ──
            // every tool is gated by the executor's allow rec (:collab +tool / -tool), and none draws on the console:
            // the
            // executor publishes what happened and the console's subscriber shows it where :collab out says

            // console_submit — run a job on the shared console's executor, as a line typed at its prompt is run. A job
            // that answers within SUBMIT_WAIT answers here; a slower one hands back its machine, the ticket to poll and
            // halt.
            tools.at(
                    uri(mTool.toolName(toolTid("console_submit"))),
                    docWrap(
                            instC(
                                    toolTid("console_submit").dom(ALL.maybe()).rng(ALL.maybeSome()).addQ(BLOCK),
                                    rec(
                                            uri(CODE),
                                            STR_TYPE,
                                            uri(USER).maybe(),
                                            URI_TYPE,
                                            uri(CONSOLE).maybe(),
                                            URI_TYPE,
                                            uri(MIME_ARG).maybe().asUri(),
                                            MIME_OBJ_TYPE),
                                    (lhs, inst) -> {
                                        try {
                                            final Executor exec = executor(inst.arg(CONSOLE, 2), SUBMIT);
                                            // the code string is handed on as text, as the console hands a line: a
                                            // code::T arg would be auto-applied on read, handing the executor the
                                            // answer instead of the program
                                            final String code = inst.arg(CODE, 0).strValue();
                                            if (code.isBlank()) return fail("no mtron code");
                                            final Obj answer = exec.submit(
                                                    code,
                                                    inst.arg(USER, 1)
                                                            .orElse(uri(AGENT))
                                                            .asUri());
                                            if (!(answer instanceof Computer job))
                                                return answer.isFail()
                                                        ? answer
                                                        : mimeRender(
                                                        rec(uri(STATE), uri(STOP), uri(RESULT), answer),
                                                        inst.arg(MIME_ARG, 3));
                                            // MOST JOBS ANSWER QUICKLY (Marko, 2026-12-02): waiting SUBMIT_WAIT for the
                                            // answer to be received saves the
                                            // agent a status round trip, and a job still running then hands back its
                                            // machine. Received, not
                                            // merely computed: a history read next holds the answer, and the agent's
                                            // next line comes after it
                                            final Rec received = exec.answered(job.vid(), SUBMIT_WAIT);
                                            if (received.isEmpty()) {
                                                // WHAT THE JOB HAS PRINTED SO FAR leads the handle, as a finished job's
                                                // std:out leads its answer (the tool call's capture, mcpServer)
                                                mSystem.out().print(exec.printed(job.vid()));
                                                return mimeRender(
                                                        rec(uri(MACHINE), uri(job.vid()), uri(STATE), uri(RUN)),
                                                        inst.arg(MIME_ARG, 3));
                                            }
                                            printedBy(received);
                                            final Obj value = received.at(uri(OBJ));
                                            // A FAILED JOB'S FAIL ARRIVES CAUGHT, inert on the ledger: to the agent it
                                            // is still this
                                            // call's failure, answered as a fresh, unfiled fail of the same cause
                                            return value.isCaughtFail()
                                                    ? transientFail(value.jvm())
                                                    : mimeRender(
                                                    rec(
                                                            uri(MACHINE),
                                                            uri(job.vid()),
                                                            uri(STATE),
                                                            uri(STOP),
                                                            uri(RESULT),
                                                            value),
                                                    inst.arg(MIME_ARG, 3));
                                        } catch (final Exception e) {
                                            return fail(e);
                                        }
                                    }),
                            "noobj lhs",
                            "the job's answer, or its machine handle while it still runs",
                            Map.of(
                                    uri(CODE),
                                    "mtron code to run on the shared console",
                                    uri(USER).maybe(),
                                    "who is submitting (default agent)",
                                    uri(CONSOLE).maybe(),
                                    "the console to share (default the live console)",
                                    uri(MIME_ARG).maybe(),
                                    "result mime type (default application/x-mtron-ui)"),
                            "run a job on the shared console: its answer when it finishes within 5 s, else its machine handle"),
                    MUTABLE);

            // console_job_status — a job's state while it runs; once it halted, its answer, as console_submit gives
            // one.
            tools.at(
                    uri(mTool.toolName(toolTid("console_job_status"))),
                    docWrap(
                            instC(
                                    toolTid("console_job_status")
                                            .dom(ALL.maybe())
                                            .rng(ALL.maybeSome()),
                                    rec(
                                            uri(MACHINE),
                                            URI_TYPE,
                                            uri(CONSOLE).maybe(),
                                            URI_TYPE,
                                            uri(MIME_ARG).maybe().asUri(),
                                            MIME_OBJ_TYPE),
                                    (lhs, inst) -> {
                                        try {
                                            final Executor exec = executor(inst.arg(CONSOLE, 1), STATUS);
                                            final fURI machine =
                                                    inst.arg(MACHINE, 0).uriValue();
                                            // THE LIVE JOB READ FIRST: the executor lets a job go in the same act its
                                            // answer is received, so a job
                                            // held here and not yet answered still runs, and one let go has answered
                                            final Obj job = exec.running(machine);
                                            final Rec received = exec.answered(machine, 0);
                                            if (!received.isEmpty()) {
                                                printedBy(received);
                                                final Obj answer = received.at(uri(OBJ));
                                                return answer.isCaughtFail()
                                                        ? transientFail(answer.jvm())
                                                        : mimeRender(
                                                        rec(
                                                                uri(MACHINE),
                                                                uri(machine),
                                                                uri(STATE),
                                                                uri(STOP),
                                                                uri(RESULT),
                                                                answer),
                                                        inst.arg(MIME_ARG, 2));
                                            }
                                            if (job instanceof Computer running) {
                                                mSystem.out().print(exec.printed(machine));
                                                return mimeRender(
                                                        rec(
                                                                uri(MACHINE),
                                                                uri(machine),
                                                                uri(STATE),
                                                                uri(RUN),
                                                                uri(TIME),
                                                                running.at(uri(TIME))),
                                                        inst.arg(MIME_ARG, 2));
                                            }
                                            return fail(
                                                    "no job at %s on this console (or its answer is older than the history keeps)",
                                                    machine);
                                        } catch (final Exception e) {
                                            return fail(e);
                                        }
                                    }),
                            "noobj lhs",
                            "the job's state and start time while it runs, else its answer",
                            Map.of(
                                    uri(MACHINE),
                                    "the machine vid returned by console_submit",
                                    uri(CONSOLE).maybe(),
                                    "the console the job runs on (default the live console)",
                                    uri(MIME_ARG).maybe(),
                                    "result mime type (default application/x-mtron-ui)"),
                            "check a submitted job: whether it still runs, and its answer once it halted"),
                    MUTABLE);

            // console_halt — stop a job still running on the shared console; its answer then is received as any job's does.
            // Refused unless the console allows it (:collab +halt): an agent that can halt can stop the person's own
            // job.
            tools.at(
                    uri(mTool.toolName(toolTid("console_halt"))),
                    docWrap(
                            instC(
                                    toolTid("console_halt").dom(ALL.maybe()).rng(ALL.maybeSome()),
                                    rec(
                                            uri(MACHINE),
                                            URI_TYPE,
                                            uri(CONSOLE).maybe(),
                                            URI_TYPE,
                                            uri(MIME_ARG).maybe().asUri(),
                                            MIME_OBJ_TYPE),
                                    (lhs, inst) -> {
                                        try {
                                            final Executor exec = executor(inst.arg(CONSOLE, 1), HALT);
                                            final fURI machine =
                                                    inst.arg(MACHINE, 0).uriValue();
                                            // THE LIVE JOB, never its address: the processor files a re-coded copy
                                            // there once the run
                                            // starts, and stopping the copy stops nothing
                                            if (!(exec.running(machine) instanceof Computer job))
                                                return fail("no running job at %s on this console", machine);
                                            // A STOP ASKS: the job ends at its next monad step, and only then says
                                            // stop; the halt waits for that answer (at most the machine's future
                                            // timeout) and reports the state the job gives
                                            job.stop();
                                            try {
                                                job.await();
                                            } catch (final MTronException e) {
                                                // still stopping, or stopped before it answered: its state says which
                                            }
                                            return mimeRender(
                                                    rec(uri(MACHINE), uri(machine), uri(STATE), job.state()),
                                                    inst.arg(MIME_ARG, 2));
                                        } catch (final Exception e) {
                                            return fail(e);
                                        }
                                    }),
                            "noobj lhs",
                            "the machine vid and the state its job answers once asked to stop: stop, or run while it is still stopping",
                            Map.of(
                                    uri(MACHINE),
                                    "the machine vid returned by console_submit",
                                    uri(CONSOLE).maybe(),
                                    "the console the job runs on (default the live console)",
                                    uri(MIME_ARG).maybe(),
                                    "result mime type (default application/x-mtron-ui)"),
                            "halt a submitted job that is still running (only when the console allows it: :collab +halt)"),
                    MUTABLE);

            // console_history — a window on the shared console's stream: its submits and answers, whoever made them.
            tools.at(
                    uri(mTool.toolName(toolTid("console_history"))),
                    docWrap(
                            instC(
                                    toolTid("console_history").dom(ALL.maybe()).rng(ALL.maybeSome()),
                                    rec(
                                            uri(SEQ).maybe().asUri(),
                                            INT_TYPE,
                                            uri(MAX).maybe().asUri(),
                                            INT_TYPE,
                                            uri(USER).maybe().asUri(),
                                            URI_TYPE,
                                            uri(TIMEOUT).maybe().asUri(),
                                            INT_TYPE,
                                            uri(CONSOLE).maybe().asUri(),
                                            URI_TYPE,
                                            uri(MIME_ARG).maybe().asUri(),
                                            MIME_OBJ_TYPE),
                                    (lhs, inst) -> {
                                        try {
                                            final Executor exec = executor(inst.arg(CONSOLE, 4), HISTORY);
                                            return mimeRender(
                                                    window(
                                                            exec,
                                                            HISTORY,
                                                            inst.arg(SEQ, 0),
                                                            inst.arg(MAX, 1),
                                                            inst.arg(USER, 2),
                                                            inst.arg(TIMEOUT, 3)),
                                                    inst.arg(MIME_ARG, 5));
                                        } catch (final Exception e) {
                                            return fail(e);
                                        }
                                    }),
                            "noobj lhs",
                            "the window of the stream asked for, and the seq to read on from (next)",
                            Map.of(
                                    uri(SEQ).maybe(),
                                    "read from this seq on (a previous call's next); without it, the newest entries",
                                    uri(MAX).maybe(),
                                    "how many entries at most (default 20)",
                                    uri(USER).maybe(),
                                    "only the entries of this user (e.g. /usr/marko, agent)",
                                    uri(TIMEOUT).maybe(),
                                    "with seq: how long to wait for an entry at or past it, in millis (at most 30000)",
                                    uri(CONSOLE).maybe(),
                                    "the console to read (default the live console)",
                                    uri(MIME_ARG).maybe(),
                                    "result mime type (default application/x-mtron-ui)"),
                            "a window on the shared console's stream: its submits and answers, in the order they happened"),
                    MUTABLE);

            // console_chat — the discussion beside the work: say something (text), and read what was said.
            tools.at(
                    uri(mTool.toolName(toolTid("console_chat"))),
                    docWrap(
                            instC(
                                    toolTid("console_chat").dom(ALL.maybe()).rng(ALL.maybeSome()),
                                    rec(
                                            uri(TEXT).maybe().asUri(),
                                            STR_TYPE,
                                            uri(SEQ).maybe().asUri(),
                                            INT_TYPE,
                                            uri(MAX).maybe().asUri(),
                                            INT_TYPE,
                                            uri(TIMEOUT).maybe().asUri(),
                                            INT_TYPE,
                                            uri(USER).maybe().asUri(),
                                            URI_TYPE,
                                            uri(CONSOLE).maybe().asUri(),
                                            URI_TYPE,
                                            uri(MIME_ARG).maybe().asUri(),
                                            MIME_OBJ_TYPE),
                                    (lhs, inst) -> {
                                        try {
                                            final Executor exec = executor(inst.arg(CONSOLE, 5), CHAT);
                                            final Obj text = inst.arg(TEXT, 0);
                                            if (!text.isNoObj())
                                                exec.chat(
                                                        inst.arg(USER, 4)
                                                                .orElse(uri(AGENT))
                                                                .asUri(),
                                                        text);
                                            return mimeRender(
                                                    window(
                                                            exec,
                                                            CHAT,
                                                            inst.arg(SEQ, 1),
                                                            inst.arg(MAX, 2),
                                                            noobj(),
                                                            inst.arg(TIMEOUT, 3)),
                                                    inst.arg(MIME_ARG, 6));
                                        } catch (final Exception e) {
                                            return fail(e);
                                        }
                                    }),
                            "noobj lhs",
                            "the window of the chat asked for, and the seq to read on from (next)",
                            Map.of(
                                    uri(TEXT).maybe(),
                                    "what to say (omit to only read)",
                                    uri(SEQ).maybe(),
                                    "read from this seq on (a previous call's next); without it, the newest lines",
                                    uri(MAX).maybe(),
                                    "how many lines at most (default 20)",
                                    uri(TIMEOUT).maybe(),
                                    "with seq: how long to wait for a line at or past it, in millis (at most 30000)",
                                    uri(USER).maybe(),
                                    "who is saying it (default agent)",
                                    uri(CONSOLE).maybe(),
                                    "the console to talk on (default the live console)",
                                    uri(MIME_ARG).maybe(),
                                    "result mime type (default application/x-mtron-ui)"),
                            "talk on the shared console beside its work (a person types :collab> to answer): say text, read the chat"),
                    MUTABLE);

            // spawn_wsclient — create a websocket client
            tools.at(
                    uri(mTool.toolName(toolTid("spawn_wsclient"))),
                    docWrap(
                            instC(
                                    toolTid("spawn_wsclient").dom(ALL.maybe()).rng(WS_CLIENT_TID),
                                    rec(uri(HOST), URI_TYPE, uri(ON_MESSAGE), INST_TYPE),
                                    (lhs, inst) -> new WebSocketRecClient(new WebSocketRec(
                                            new LinkedHashMap<>(inst.args().jvm()),
                                            vid.extend("wsclient"),
                                            CommonUtil.mintShortUUID(vid, true)))),
                            "noobj lhs",
                            "the created websocket client",
                            Map.of(
                                    uri(HOST),
                                    "the full ws:// uri of the websocket server to connect to",
                                    uri(ON_MESSAGE),
                                    "the function to evaluate on every received message"),
                            "create a websocket client with provided on_message behavior"),
                    MUTABLE);

            // spawn_wshandler — create a websocket handler
            tools.at(
                    uri(mTool.toolName(toolTid("spawn_wshandler"))),
                    docWrap(
                            instC(
                                    toolTid("spawn_wshandler").dom(ALL.maybe()).rng(WS_HANDLER_TID),
                                    rec(uri(HOST), URI_TYPE, uri(ON_MESSAGE), INST_TYPE),
                                    (lhs, inst) -> {
                                        final WebSocketRec server = new WebSocketRec(
                                                new LinkedHashMap<>(inst.args().jvm()),
                                                vid.extend("wsserver"),
                                                CommonUtil.mintShortUUID(vid, true));
                                        Machine.write(server);
                                        return server;
                                    }),
                            "noobj lhs",
                            "the created websocket handler",
                            Map.of(
                                    uri(HOST),
                                    "the full ws:// uri of the websocket handler to expose",
                                    uri(ON_MESSAGE),
                                    "the function to evaluate on every received message"),
                            "create a websocket handler with provided on_message behavior"),
                    MUTABLE);

            jvm.put(uri(TOOL), tools);
        }

        // ── resources ──────────────────────────────────────────────────────────
        if (!jvm.containsKey(uri(RESOURCE))) {
            final Rec resources = rec(mutableMap());
            final Path skillDir = Path.of(".metatron/skills/mtron");
            mSkill.of(skillDir.toFile()).toSkill().resources().stream()
                    .filter(sr -> sr.relativePath().endsWith("md")) // for now, only allow markdown files
                    .forEach(sr -> {
                        try {
                            final Map<String, List<String>> frontMatter = mSkill.parseFrontMatter(sr.content());
                            final List<String> descriptionList =
                                    frontMatter.getOrDefault("description", List.of("no description"));
                            final Rec resource = rec(
                                    uri(URI), uri(sr.relativePath()),
                                    uri(NAME),
                                    str(frontMatter
                                                .getOrDefault(
                                                        NAME,
                                                        List.of(Path.of(sr.relativePath())
                                                                        .getFileName()
                                                                        .toString()))
                                                .getFirst()),
                                    uri(DESC),
                                    str(
                                            descriptionList.isEmpty()
                                                    ? "no description"
                                                    : descriptionList.getFirst()));
                            if (sr.content().length() > LARGE_RESOURCE_THRESHOLD) {
                                // large resource — expose a reference to the file, not its inline content
                                resource.at(
                                        uri(REFERENCE),
                                        str(skillDir.resolve(sr.relativePath())
                                                    .toAbsolutePath()
                                                    .toString()),
                                        MUTABLE);
                            } else {
                                resource.at(uri(TEXT), str(sr.content()), MUTABLE);
                            }
                            resources.jvm().put(uri(sr.relativePath()), resource);
                        } catch (final Exception e) {
                            LOG.warn("unable to build resource %s: %s", sr.relativePath(), e);
                        }
                    });
            jvm.put(uri(RESOURCE), resources);
        }
        return jvm;
    }
}
