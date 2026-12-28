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

package studio.phaseshift.metatron.isa.m.ai.llm.space;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.ai.llm.TokenCalculator;
import studio.phaseshift.metatron.isa.m.ai.llm.type.Agent;
import studio.phaseshift.metatron.isa.m.ai.llm.type.feature.AbstractMessageFeature;
import studio.phaseshift.metatron.isa.m.ai.llm.type.feature.SystemFeature;
import studio.phaseshift.metatron.isa.m.ai.llm.type.feature.service.MessageService;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import java.util.*;
import java.util.stream.Collectors;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ;
import static studio.phaseshift.metatron.isa.m.ai.llm.llmInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

public class SpaceChatSessionStore implements ChatMemoryStore {

    private static final GraphittyLogger LOG = Graphitty.log(SpaceChatSessionStore.class);
    private static final ObjChatMessageSerializer SERIALIZER = ObjChatMessageSerializer.instance();

    private final Agent agent;
    private final Space space;
    private final int depth;
    private final int chatId;
    private final fURI memoryRoot;

    /**
     * Messages written by this store instance, keyed by TID.
     * Used by ConceptFeature to link concepts to recently written messages.
     */
    private final Set<fURI> currentMessages = new HashSet<>();

    /**
     * The ledger scope: {@code (agent, space, depth, chatId, memoryRoot)}.
     * <p>
     * The {@code memoryRoot} is the root of the memory system this ledger
     * lives in: sessions are at {@code <memoryRoot>/session/<id>}, the
     * message ledger at {@code <memoryRoot>/message/<id>}.  It is
     * deliberately NOT derived from the agent's {@code root} (which points
     * at the agent) — each feature owns the root of its own subgraph, and
     * the caller says which root this store serves.
     * <p>
     * The agent is optional: the message-bus path (the gateway reading and
     * writing without an LLM turn) carries no agent.
     */
    public SpaceChatSessionStore(final Agent agent, final Space space, final int depth,
                                 final int chatId, final fURI memoryRoot) {
        this.agent = agent; // optional — bus paths carry no agent
        this.space = Objects.requireNonNull(space, "space must not be null");
        this.depth = depth;
        this.chatId = chatId;
        this.memoryRoot = Objects.requireNonNull(memoryRoot, "memoryRoot must not be null");
    }

    public fURI memoryRoot() {
        return this.memoryRoot;
    }

    /**
     * The session-home convention: the session of this ledger lives at
     * {@code <memoryRoot>/session/<id>}, so the memory root is the session
     * vid retracted by two components (the parent's parent — the grandparent).
     */
    public static fURI memoryRootOf(final fURI sessionVID) {
        // retract clamps gracefully: on the tble layout (sqlite:llm_session/1)
        // it is received at the space base — the ledger's home — the same convention
        // the test agents used for their root
        return sessionVID.retract(2);
    }

    public Space space() {
        return this.space;
    }

    public Rec addMessage(final Rec message) {
        final Rec message2 = Machine.write(this.memoryRoot.extend("_").addQ(INCRQ), message).asRec();
        return message2;
    }

    public Set<fURI> getCurrentMessages() {
        return this.currentMessages;
    }

    ///////////////////////////////////////////////////////////////////////////
    // ChatMemoryStore interface
    //
    // All messages are stored in a single polymorphic llm_message rec{*} under
    // the session's parent path.  The rec{*} is append-only; the sliding window
    // is a read-time view.
    //
    // URI topology (rooted at the store's memoryRoot):
    //   <memoryRoot>/session/1      → session policy (agent, user, algorithm)
    //   <memoryRoot>/message/_?incrq → unified append-only message ledger
    //
    // The memoryRoot is the memory system's root — a different concept from
    // the agent's root (which points at the agent); each feature owns the
    // root of the subgraph it structures (features as gatekeepers of their
    // subgraph), and the store is told which root it serves.

    /// ////////////////////////////////////////////////////////////////////////

    /**
     * Session-scoped ledger rels of every message kind, sorted oldest →
     * the newest by ledger id.  The shared read core of {@link SpaceChatSessionStore.Query}
     * (and, through it, {@link #busWindow} and {@link #getMessages}):
     * scope only — session, depth, and — for depth &gt; 1 — chat id —
     * with no kind filtering.
     */
    private List<Rel> sessionRels(final fURI sesVID) {
        final fURI msgBase = this.memoryRoot.extend(MESSAGE);
        return Machine.read(msgBase.extend("+/"))
                .stream()
                .map(Obj::asRel)
                .filter(pair -> pair.second().isRec())
                .filter(pair -> {
                    final Obj sessionField = pair.second().asRec().at(uri(SESSION)).orElse(noobj());
                    final fURI stored = sessionField.isUri() ? sessionField.uriValue()
                            : sessionField.isInst() ? sessionField.asInst().vid() : null;
                    return stored != null && stored.equals(sesVID);
                })
                .filter(pair -> {
                    final Obj depthField = pair.second().asRec().at(uri(DEPTH));
                    return !depthField.isNoObj()
                            && depthField.isInt()
                            && depthField.intValue().intValue() == this.depth;
                })
                .filter(pair -> {
                    // Depth >= 2: further isolate by chatId so that a previous
                    // turn's recursive sub-agent messages don't leak into the
                    // current turn's sub-agent context.  Depth 1 shares all
                    // messages at this depth for conversational continuity.
                    if (this.depth <= 1)
                        return true;
                    final Obj chatIdField = pair.second().asRec().at(uri(CHAT_ID));
                    return !chatIdField.isNoObj()
                            && chatIdField.isInt()
                            && chatIdField.intValue().intValue() == this.chatId;
                })
                .sorted(Comparator.comparing(a -> Integer.parseInt(a.first().uriValue().name())))
                .collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
    }

    /**
     * A query over the session's message stream — the gateway to the ledger
     * for metatron-world consumers (MCP servers, mtron code, features; the
     * LC4j {@link #getMessages} is one such projection).
     * <p>
     * {@code apply()} composes, in order:
     * <ol>
     *   <li>every message of the session (session/depth scope via the store),</li>
     *   <li>the kind projection — {@code exclude}d tids dropped and, when
     *       {@code include} is used, unlisted tids dropped,</li>
     *   <li>sort by ledger id (append order),</li>
     *   <li>the window bound from the newest side — first at the newest
     *       {@code stopAt} sentinel (inclusive — it summarizes everything
     *       before it, back to the previous one), then at
     *       {@code maxFromCurrent},</li>
     *   <li>pair integrity — the boundary never tears an {@code ai} message
     *       from its {@code tool_result}s and the window starts on a turn
     *       boundary.</li>
     * </ol>
     * The result: native records, vids preserved, oldest → newest.
     */
    public final class Query {

        private int max = Integer.MAX_VALUE;
        private fURI stopTid = null;
        private final Set<fURI> include = new LinkedHashSet<>();
        private final Set<fURI> exclude = new LinkedHashSet<>();

        public Query maxFromCurrent(final int n) {
            this.max = Math.max(1, n);
            return this;
        }

        /**
         * Keep only these tids in the window (empty = every kind;
         * {@code ALL} matches every kind).
         */
        public Query include(final fURI... tids) {
            Collections.addAll(this.include, tids);
            return this;
        }

        public Query exclude(final fURI... tids) {
            Collections.addAll(this.exclude, tids);
            return this;
        }

        /**
         * The window starts at the newest record of this tid — a sentinel
         * summarizing everything before it — and never crosses it (inclusive).
         */
        public Query stopAt(final fURI tid) {
            this.stopTid = tid;
            return this;
        }

        public List<Rec> apply() {
            final boolean allKinds = this.include.isEmpty() || this.include.contains(fURI.Singleton.ALL);
            final List<Rel> projected = new ArrayList<>();
            for (final Rel r : SpaceChatSessionStore.this.sessionRels(this.sessionVID)) {
                final fURI tid = r.second().tid();
                if (!allKinds && !this.include.contains(tid))
                    continue;
                if (this.exclude.contains(tid))
                    continue;
                projected.add(r);
            }
            if (projected.isEmpty())
                return new ArrayList<>();
            int start = Math.max(0, projected.size() - this.max);
            boolean sentinelStopsHere = false;
            if (null != this.stopTid)
                for (int i = projected.size() - 1; i >= 0; i--)
                    if (projected.get(i).second().tid().equals(this.stopTid)) {
                        if (i >= start) {
                            start = i;
                            sentinelStopsHere = true;
                        }
                        break; // a sentinel is the end of this window — it summarizes what came before it
                    }
            // a sentinel-stopped window is a clean boundary — the summarizer
            // writes it at a turn boundary, so the pair pull-in rules (which
            // would reach behind the sentinel) do not apply
            if (!sentinelStopsHere)
                start = adjustSkipToPreservePairs(projected, start);
            final List<Rec> window = new ArrayList<>();
            // each message ANCHORED at its ledger address, the ledger extended by the relation's first (a branch read
            // keys each message below its head): a stored message keeps no vid (Space.Helper.strip), and its readers
            // address it by one (a repair, a receipt's location)
            final fURI ledger = SpaceChatSessionStore.this.memoryRoot.extend(MESSAGE);
            for (int i = start; i < projected.size(); i++)
                window.add(Space.Helper.anchorRead(projected.get(i).second(), ledger.extend(projected.get(i).first().uriValue())).asRec());
            return window;
        }

        private final fURI sessionVID;

        Query(final fURI sessionVID) {
            this.sessionVID = sessionVID;
        }
    }

    public Query query(final fURI sessionVID) {
        return new Query(sessionVID);
    }

    /**
     * The message-bus view of the session — full fidelity (every kind,
     * vids), bounded from the newest side, and stopping at the newest
     * compaction sentinel (the bus contract, held here so bus consumers —
     * MCP and friends — never name the sentinel themselves).
     */
    public List<Rec> busWindow(final fURI sessionVID, final int max) {
        return this.query(sessionVID).maxFromCurrent(max).stopAt(COMPACTION_MESSAGE_TID).apply();
    }

    @Override
    public List<ChatMessage> getMessages(final Object sessionVID) {
        if (!(sessionVID instanceof fURI sesVID))
            return new ArrayList<>();
        // The model's chat view as a query: bounded, sentinel-stopped, no
        // metatron-only kinds; the most recent system record is pinned first.
        // The compaction sentinel bounds the window (stopAt) but is not
        // projected — its resume summary is reported via the system-message
        // channel (CompactionFeature), not as a message here.
        final List<Rec> window = this.query(sesVID)
                .maxFromCurrent(this.getMaxMessages())
                .stopAt(COMPACTION_MESSAGE_TID)
                .exclude(THINKING_MESSAGE_TID)
                .apply();

        Rec system = null;
        for (final Rec message : window)
            if (message.tid().equals(SYSTEM_MESSAGE_TID))
                system = message; // newest — the window is oldest → newest

        final List<ChatMessage> chat = new ArrayList<>();
        if (null != system)
            chat.add(this.toChatMessage(system));
        for (final Rec message : window) {
            if (!message.tid().equals(USER_MESSAGE_TID) && !message.tid().equals(AI_MESSAGE_TID)
                    && !message.tid().equals(TOOL_RESULT_MESSAGE_TID))
                continue;
            // A mid-chat remark from THIS turn is the model narrating to itself and
            // the user's own words coming back — the user has already read the
            // former and written the latter, so feeding them back every round costs
            // window budget for nothing.  From an earlier turn they are simply the
            // conversation, and the whole point of writing them down.
            if (this.isMidChat(message) && this.chatId == message.at(uri(CHAT_ID)).intValue().intValue())
                continue;
            final ChatMessage converted = this.toChatMessage(message);
            if (null == converted)
                continue;
            if (!message.tid().equals(AI_MESSAGE_TID) || !message.has(TOOL_REQUESTS))
                this.currentMessages.add(message.vid());
            chat.add(converted);
        }
        // the pre-call seed: while the stream was processed above, every
        // window message contributed its estimate to its kind — plus the
        // prompt the agent is running now (still outside the ledger window)
        // and the live system text (transformed onto the system channel, so
        // it is not in the window itself).  Fed through MessageService so the
        // feature's to-slot readout updates before the first call reports.
        this.seedEstimates(chat);
        return chat;
    }

    /**
     * Measure what this exact view will carry and hand it to the message
     * service: each message of the window keyed under the calculator's own
     * kind names, the agent's current prompt under user, and the agent's
     * live system text under system.  The agent is optional on this store —
     * bus paths carry none — and without one there is no calculator to feed,
     * so a bus-formed view seeds nothing.
     */
    private void seedEstimates(final List<ChatMessage> chat) {
        if (null == this.agent)
            return;
        final var estimator = AbstractMessageFeature.DefaultTokenCountEstimator.singleton();
        final Map<String, Long> seeded = new LinkedHashMap<>();
        for (final ChatMessage message : chat) {
            if (null == message)
                continue;
            seeded.merge(TokenCalculator.kindOf(message), (long) estimator.estimateTokenCountInMessage(message), Long::sum);
        }
        final String prompt = this.agent.userMessage();
        if (null != prompt && !prompt.isEmpty())
            seeded.merge(USER, (long) estimator.estimateTokenCountInText(prompt), Long::sum);
        this.agent.feature(SystemFeature.class)
                .map(SystemFeature::systemMessage)
                .filter(text -> !text.isEmpty())
                .ifPresent(text -> seeded.merge(SYSTEM, (long) estimator.estimateTokenCountInText(text), Long::sum));
        if (seeded.isEmpty())
            return;
        this.agent.service(MessageService.class)
                .ifPresent(service -> service.updateTokenCounts(this.agent, seeded));
    }

    /**
     * Whether a message belongs to a mid-iteration exchange rather than a real
     * turn — the {@code sub} subtype refines the base tid without replacing it, so
     * LC4j's memory is unaffected and only this window rule cares.
     */
    private boolean isMidChat(final Rec message) {
        final Obj subtype = message.at(uri(SUB));
        if (!subtype.isUri())
            return false;
        final fURI sub = subtype.uriValue();
        return sub.equals(USER_MIDCHAT_TID) || sub.equals(AI_MIDCHAT_TID);
    }

    /**
     * Tag the message with the in-memory {@code _w} marker (the updateMessages dedup key,
     * riding LC4j attributes) and convert a ledger record to its ChatMessage.
     */
    private ChatMessage toChatMessage(final Rec message) {
        try {
            message.recValue().put(uri(WRITTEN_KEY), BOOL_TRUE);
            return SERIALIZER.write(message.vid(null));
        } catch (final Exception e) {
            LOG.warn("error converting stored message to ChatMessage (ignoring): %s", e);
            return null;
        }
    }

    /**
     * AiMessages produced during the LangChain4j tool loop (intermediate
     * responses with {@code tool_calls}) never reach
     * {@code TokenStream.onCompleteResponse()} — only the final text
     * response does.  ToolResults ARE staged by
     * {@code ToolFeature.onToolExecuted()}, so without this store path
     * the AiMessage is missing and its ToolResults appear orphaned on
     * the next chat.
     * <p>
     * An ai message carrying {@code tool_requests} does NOT simply get
     * written here: LangChain4j adds that message to the memory
     * <em>before</em> it runs the tools, so at this point in the loop its
     * results usually do not exist yet.  Such a message is handed to the
     * pairing gate ({@link ToolPairGate#offer}), which parks it until every
     * request has a result and then writes the ai message and its results as
     * one group — the ledger never holds a request without its result (see
     * {@link ToolPairGate#close} for the interrupted-turn close).  This method
     * is re-entered by LangChain4j once per result appended to the memory,
     * which is what writes the group as soon as its last result arrives.
     * The bus writes through the same gate (see
     * {@code mcpMessageServer.addMessage}), so a ledger looks the same
     * whichever writer filled it.
     * <p>
     * Static: dedup must survive across store instances.  LC4j creates a
     * new store per chat, but calls {@code updateMessages()} with the
     * full message list including historical AiMessages from prior chats.
     * Without a static set, every AiMessage is re-written on every chat.
     */
    public static final String WRITTEN_KEY = "_w";   // in-memory marker, rides LC4j attributes

    @Override
    public void updateMessages(final Object sessionVID, final List<ChatMessage> messages) {
        if (!(sessionVID instanceof fURI sesVID) || messages == null || messages.isEmpty())
            return;
        final fURI writePath = this.ledgerWritePath();
        for (final ChatMessage msg : messages) {
            try {
                final Rec msgRec = SERIALIZER.read(msg).asRec();
                if (!msgRec.tid().equals(AI_MESSAGE_TID))
                    continue;
                // Already persisted — _w was attached by getMessages(),
                // rode through LangChain4j's ChatMessage.attributes()
                if (!msgRec.at(uri(WRITTEN_KEY)).isNoObj())
                    continue;
                msgRec.recValue().put(uri(TIME), mathInstSet.nowDatetime());
                msgRec.recValue().put(uri(SESSION), uri(sesVID));
                msgRec.recValue().put(uri(DEPTH), jnt(this.depth));
                msgRec.recValue().put(uri(CHAT_ID), jnt(this.chatId));
                if (msg instanceof AiMessage aiMessage && aiMessage.hasToolExecutionRequests()) {
                    if (null == this.agent || !this.agent.hasFeature(LLM_TOOL_FEATURE_TID)) {
                        // no tool channel to pair with — the requests can never
                        // be answered, so record the assistant turn without
                        // them rather than an ai message nothing can follow
                        LOG.warn("no tool channel for %d tool requests — dropping them from the ai message",
                                aiMessage.toolExecutionRequests().size());
                        msgRec.recValue().remove(uri(TOOL_REQUESTS));
                        Machine.write(writePath, msgRec);
                        continue;
                    }
                    // the pairing gate: written only once every request has its
                    // result, results immediately after, in request order
                    if (ToolPairGate.Status.PARKED == ToolPairGate
                            .offer(this, msgRec, toolResultsInMemory(aiMessage, messages, sesVID)).status())
                        LOG.debug("ai message parked until its tool results arrive: %s",
                                aiMessage.toolExecutionRequests().stream()
                                        .map(request -> request.name() + "(" + request.id() + ")").toList());
                    continue;
                }
                Machine.write(writePath, msgRec);
            } catch (final Exception e) {
                LOG.warn("error writing ai_message (non-blocking): %s", e.getMessage());
            }
        }
    }

    /**
     * The tool results the memory list already holds, keyed by tool call id —
     * the authoritative "langchain4j has the result" signal, and the only
     * source for a result that never travelled through {@code mToolExecutor}
     * (a hallucinated tool name, a schema error, a user interrupt): those get
     * their result message synthesized by LangChain4j itself.  The rec is
     * enveloped like every other ledger entry — an un-enveloped result would
     * fall out of {@link #sessionRels} on the way back in.
     */
    private Map<String, Rec> toolResultsInMemory(final AiMessage aiMessage,
                                                 final List<ChatMessage> messages, final fURI sesVID) {
        final Set<String> wanted = aiMessage.toolExecutionRequests().stream()
                .map(ToolExecutionRequest::id)
                .collect(Collectors.toSet());
        final Map<String, Rec> results = new LinkedHashMap<>();
        for (final ChatMessage msg : messages) {
            if (!(msg instanceof ToolExecutionResultMessage result) || !wanted.contains(result.id()))
                continue;
            results.computeIfAbsent(result.id(), id -> {
                final Rec resultRec = SERIALIZER.read(result).asRec();
                resultRec.recValue().put(uri(TIME), mathInstSet.nowDatetime());
                resultRec.recValue().put(uri(SESSION), uri(sesVID));
                resultRec.recValue().put(uri(DEPTH), jnt(this.depth));
                resultRec.recValue().put(uri(CHAT_ID), jnt(this.chatId));
                return resultRec;
            });
        }
        return results;
    }

    /**
     * The ledger's append path — {@code <memoryRoot>/message/_?incrq}.  The
     * store owns the ledger layout, so the writers of ledger entries the store
     * does not write itself (the pairing gate's tool groups) ask for it here
     * rather than re-deriving the convention.
     */
    public fURI ledgerWritePath() {
        return this.memoryRoot.extend(MESSAGE).extend("_").addQ(INCRQ);
    }

    @Override
    public void deleteMessages(final Object sessionVID) {
        if (!(sessionVID instanceof fURI sesVID))
            return;

        final fURI msgBase = this.memoryRoot.extend(MESSAGE);
        for (int id = 1; ; id++) {
            try {
                final Obj msgObj = Machine.read(msgBase.extend(String.valueOf(id)));
                if (msgObj.isNoObj()) break;
                if (!msgObj.isRec()) continue;
                final Rec msgRec = msgObj.asRec();
                final Obj sessionField = msgRec.at(uri(SESSION));
                if (sessionField.isNoObj() || !sessionField.isUri() || !sessionField.uriValue().equals(sesVID))
                    continue;
                Machine.write(msgBase.extend(String.valueOf(id)), noobj());
            } catch (final Exception e) {
                break; // no more entries
            }
        }
        LOG.debug("deleted messages for session %s", sesVID);
    }

///////////////////////////////////////////////////////////////////////////
// Window management
///////////////////////////////////////////////////////////////////////////

    /**
     * Returns the store-level window size as a multiple of the LangChain4j
     * {@link dev.langchain4j.memory.chat.MessageWindowChatMemory} window.
     * <p>
     * The store window must be larger than the LC4j window so that pair-aware
     * expansion ({@link #adjustSkipToPreservePairs}) is not immediately
     * undone by {@code MessageWindowChatMemory} trimming back to the
     * configured limit.  With a 3× factor, the store returns enough history
     * that LC4j's internal trim is a safe no-op for normal conversation
     * patterns, while the pair-aware skip still guards the boundary against
     * orphaned {@code ToolExecutionResultMessage}s.
     */
    private static final int STORE_WINDOW_FACTOR = 3;

    private int getMaxMessages() {
        if (null == this.agent)
            return 150; // no agent — the bus path never sizes from session policy
        try {
            final MessageService message = this.agent.service(MessageService.class).orElse(null);
            if (null != message)
                return Math.max(50, message.max() * STORE_WINDOW_FACTOR);
        } catch (final Exception e) {
            LOG.debug("could not read max messages from session config: %s", e.getMessage());
        }
        return 150; // sensible default (50 × 3) when session config is unavailable
    }

///////////////////////////////////////////////////////////////////////////
// Pair-aware skip
///////////////////////////////////////////////////////////////////////////

    /**
     * Adjust the skip index so the window (a) never starts on an orphaned
     * {@code ToolExecutionResultMessage}, and (b) always starts with a
     * {@code UserMessage} (or at the very beginning).  The chat API
     * requires every non-system message group to begin with a user message.
     *
     * @param messages all session messages, sorted oldest→newest by ID
     * @param skip     the initial skip index (may be 0)
     * @return adjusted skip index, {@code <= skip}
     */
    public static int adjustSkipToPreservePairs(final List<Rel> messages, int skip) {
        if (skip <= 0 || skip >= messages.size())
            return skip;

        // ── Rule 1: don't orphan a ToolResult from its AiMessage at
        //     the window boundary ─────────────────────────────────────
        skip = pullInPairedAiMessage(messages, skip);

        // ── Rule 2: window must start with a user message ─────────────
        skip = pullInPrecedingUserMessage(messages, skip);

        // ── Rule 3: scan the entire window for any ToolResult whose
        //     AiMessage was skipped — expand until no orphans remain ──
        skip = pullInAllOrphanedToolResults(messages, skip);

        return skip;
    }

    /**
     * Scan the window for any {@code ToolExecutionResultMessage} whose
     * paired {@code AiMessage} is before the skip boundary.  If found,
     * expand the skip to include it and re-scan until no orphans remain.
     */
    private static int pullInAllOrphanedToolResults(final List<Rel> messages, int skip) {
        boolean changed;
        do {
            changed = false;
            for (int i = skip; i < messages.size(); i++) {
                final Rec msg = messages.get(i).second().as();
                if (!msg.tid().equals(TOOL_RESULT_MESSAGE_TID))
                    continue;
                final String toolCallId = msg.at(uri(CONTENTS)).orElse(str("")).strValue();
                if (toolCallId.isBlank())
                    continue;
                // Find the paired AiMessage
                for (int j = i - 1; j >= 0; j--) {
                    final Rec candidate = messages.get(j).second().as();
                    if (!candidate.tid().equals(AI_MESSAGE_TID))
                        continue;
                    final Obj toolReqs = candidate.at(uri(TOOL_REQUESTS));
                    if (toolReqs.isNoObj() || !toolReqs.isLst())
                        continue;
                    final boolean found = toolReqs.asLst().elements()
                            .filter(Obj::isRec)
                            .anyMatch(tr -> toolCallId.equals(
                                    tr.asRec().at(uri(CONTENTS)).orElse(str("")).strValue()));
                    if (found && j < skip) {
                        skip = j;
                        changed = true;
                        break; // re-scan from the new skip position
                    }
                    if (found) break; // AiMessage is already in window
                }
            }
        } while (changed);
        return skip;
    }

    /**
     * If the window starts on a {@code ToolExecutionResultMessage}, traversal
     * backward to find its paired {@code AiMessage} and move the skip
     * boundary to include it.
     */
    static int pullInPairedAiMessage(final List<Rel> messages, final int skip) {
        if (skip <= 0 || skip >= messages.size())
            return skip;

        final Rel first = messages.get(skip);
        if (!first.values().findFirst().get().tid().equals(TOOL_RESULT_MESSAGE_TID))
            return skip;

        final String toolCallId = first.values().findFirst().get().asRec().at(uri(CONTENTS)).orElse(str("")).strValue();
        if (toolCallId.isBlank())
            return skip;

        for (int i = skip - 1; i >= 0; i--) {
            final Rec candidate = messages.get(i).second().as();
            if (!candidate.tid().equals(AI_MESSAGE_TID))
                continue;
            final Obj toolReqs = candidate.at(uri(TOOL_REQUESTS));
            if (toolReqs.isNoObj() || !toolReqs.isLst())
                continue;
            final boolean found = toolReqs.asLst().elements()
                    .filter(Obj::isRec)
                    .anyMatch(tr -> toolCallId.equals(
                            tr.asRec().at(uri(CONTENTS)).orElse(str("")).strValue()));
            if (found)
                return i; // expand window to include the paired AiMessage
        }

        return skip;
    }

    /**
     * If the window starts on an {@code AiMessage} (rather than a
     * {@code UserMessage} or {@code SystemMessage}), traversal backward to
     * include the preceding user message.  The chat API requires every
     * turn to begin with a user message.
     */
    static int pullInPrecedingUserMessage(final List<Rel> messages, final int skip) {
        if (skip <= 0 || skip >= messages.size())
            return skip;

        final fURI firstTid = messages.get(skip).second().tid();
        // System message is fine — MessageWindowChatMemory always keeps it first
        if (firstTid.equals(SYSTEM_MESSAGE_TID) || firstTid.equals(USER_MESSAGE_TID))
            return skip;

        // Window starts with AiMessage or ToolResult — find preceding user message
        for (int i = skip - 1; i >= 0; i--) {
            final fURI tid = messages.get(i).second().tid();
            if (tid.equals(USER_MESSAGE_TID))
                return i;
            // Stop at system message — it's already the absolute start
            if (tid.equals(SYSTEM_MESSAGE_TID))
                return i;
        }

        return 0; // no user message found — return everything
    }
}
