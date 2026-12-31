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

package studio.phaseshift.metatron.isa.m.web.space.ws;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ServerHandshake;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.Closeable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;

/**
 * The ws protocol client — and a {@link Network.Link}: the network supervises it for as long as it is indexed, so a
 * connection that fails is reconnected IN PLACE (this object, its config, its handlers and its round-trip router all
 * survive the outage), and only the owner's {@link #close()} — the client closed or deleted where it is held, the
 * peer dropped, the frame popped — ends it for good and takes its peer out of the map.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class WebSocketRecClient extends WebSocketClient implements Rec, Closeable, Network.Link, Client {

    /**
     * how long a connect — the construction's, and every reconnect's — may take to open. The TCP connect is bounded by
     * it too, so an unreachable host costs this and no more.
     */
    public static final int CONNECT_TIMEOUT_MS = 5_000;

    private final WebSocketRec wsclient;
    /**
     * the client answers the far side's requests: its rec wears the mtron protocol hat ({@code protocol => mtron_ws},
     * {@link wsServer#wearsMtronHat}), so a frame it reads may be a request, and it reads every frame with full write
     * semantics ({@link #onMessage(String)})
     */
    private final boolean answersRequests;
    protected final GraphittyLogger LOG = Graphitty.log(this);
    /**
     * the OWNER closed this client: the one explicit shutdown, after which it is never reconnected
     */
    private volatile boolean hungUp = false;
    /**
     * set from a reconnect until the connection opens again: an attempt that is refused is the supervisor's to
     * reschedule, not a close or an error for the client's handlers — once per attempt, for as long as the far
     * side is down
     */
    private volatile boolean reconnecting = false;
    /**
     * the thread inside {@link #reconnectLink()}: the reconnect's own teardown closes the dead connection through
     * {@link #close()}, and that close is the reconnect's, not the owner's
     */
    private volatile Thread reconnector = null;
    private volatile Thread connector = null;
    private final Object reconnectLock = new Object();

    /** Index the socket's local overrides only when requested. Connecting a peer must not ship native bodies. */
    @Override
    public InstSet instset() {
        if (!this.wsclient.jvm().containsKey(uri(INSTSET))) Client.installInstSet(this.wsclient);
        return Client.super.instset();
    }

    public WebSocketRecClient(final WebSocketRec wsclient) {
        super(java.net.URI.create(wsclient.at(HOST).uriValue().toString()), new Draft_6455(), null, Machine.current().processor().tracer().configuredFutureTimeoutMillis());
        // The socket library reuses its TCP timeout on reconnect. Each handshake below has its own request deadline.
        this.wsclient = wsclient;
        this.wsclient.jvm().remove(uri(INSTSET));
        // decided before the connect: the first frame can arrive as soon as the connection opens
        this.answersRequests = wsServer.wearsMtronHat(wsclient);
        this.wsclient.socket = this;
        this.wsclient.selfTID(WS_CLIENT_TID);
        this.wsclient.socket.setAttachment(this.wsclient.vid());
        if (this.wsclient.at(ON_MESSAGE).isNoObj()) {
            this.wsclient.at(ON_MESSAGE, /*mtron_wsHandler.mtron_on_message(wsclient), MUTABLE);*/ print_(str("received ${_}")).tryToInst(), MUTABLE);
        }
        try {
            this.connector = Thread.currentThread();
            if (this.connectBlocking(Machine.current().processor().tracer().futureTimeoutMillis(), TimeUnit.MILLISECONDS)) {
                LOG.debug("{{y}}%s {{g}}<=> {{y}}%s{{X}} opened", this.wsclient.getThisVID(), this.wsclient.getOtherVID());
                return;
            }
        } catch (final Exception e) {
            LOG.error(MTronException.of(e));
        } finally {
            this.connector = null;
        }
        // a connect that did not take is not a ws_client yet -- and not a lost cause either: once indexed it is a
        // supervised link, reconnected until the far side answers, and the first reconnect that opens restores the type
        this.selfTID(REC_TID);
        this.wsclient.selfTID(REC_TID);
    }

    @Override
    public void close() {
        // NOTE: this override is the real close path for a client -- CommonUtil.close(client) is received here, not
        // on WebSocketObj.close(), since this class implements Rec/Closeable rather than WebSocketObj.
        // THE DIAL'S OWN TEARDOWN IS NOT A HANG-UP: connectBlocking() resets a connect that did not take through this
        // method (reset -> closeBlocking -> close), and reconnectLink() closes the dead connection the same way before it
        // connects again. Counted as the owner's, a first connect that failed was retracted by the supervisor's next tick
        // instead of reconnected. A close from anywhere else is the owner's.
        if (Thread.currentThread() == this.reconnector || Thread.currentThread() == this.connector) {
            this.closeConnectionOnly();
            return;
        }
        final boolean first = !this.hungUp;
        this.hungUp = true;
        LOG.debug("closing client ready=%s", this.getReadyState());
        this.closeConnectionOnly();
        // DESTRUCTION ON DELETION: the owner's close takes the peer out of every level that indexed it -- once,
        // since retracting disconnects, and disconnecting closes this client again
        if (first)
            Network.Helper.retract(this);
    }

    private void closeConnectionOnly() {
        try {
            super.close();
        } catch (final Exception e) {
            LOG.error(MTronException.of(e));
        }
    }

    // ======================== the link ========================

    @Override
    public boolean connected() {
        return this.isOpen();
    }

    @Override
    public boolean hungUp() {
        return this.hungUp;
    }

    /**
     * Reconnect IN PLACE: the same client, the same uri, the same handlers. Bounded by {@link #CONNECT_TIMEOUT_MS}
     * and serialized, so the supervisor and a request that needs the link now can both ask — the second finds the
     * first's connection rather than connecting a socket of its own.
     */
    @Override
    public boolean reconnectLink() {
        synchronized (this.reconnectLock) {
            if (this.hungUp)
                return false;
            if (this.isOpen())
                return true;
            this.reconnecting = true;
            this.reconnector = Thread.currentThread();
            try {
                // reconnectLink(), not reconnectBlocking(): the blocking form waits on the handshake without a bound, and
                // a host that accepts the socket but never upgrades it would hold this attempt forever
                this.reconnect();
                final long deadline = System.currentTimeMillis() + Machine.current().processor().tracer().futureTimeoutMillis();
                while (!this.isOpen() && !this.isClosed() && System.currentTimeMillis() < deadline)
                    Thread.sleep(10L);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (final Exception e) {
                LOG.debug("reconnect of %s failed: %s", this.wsclient.peerName(), e);
            } finally {
                this.reconnector = null;
            }
            if (!this.isOpen())
                return false;
            // the owner hung up while the connect was in flight: the connection is not theirs to get back
            if (this.hungUp) {
                this.closeConnectionOnly();
                return false;
            }
            // A REDIAL IS A NEW CONNECTION UNDER THE SAME CLIENT: the attachment is per connection, and a client whose
            // first connect never took was demoted to a bare rec -- it is a ws_client now
            this.setAttachment(this.wsclient.vid());
            this.wsclient.selfTID(WS_CLIENT_TID);
            LOG.debug("{{y}}%s {{g}}<=> {{y}}%s{{X}} reopened", this.wsclient.getThisVID(), this.wsclient.getOtherVID());
            return true;
        }
    }

    @Override
    public String toString() {
        return this.wsclient.toString();
    }

    @Override
    public boolean equals(final Object o) {
        return this.wsclient.equals(o);
    }

    @Override
    public int hashCode() {
        return this.wsclient.hashCode();
    }

    public WebSocketObj.IO getIO() {
        return WebSocketObj.IO.of(this.wsclient, MIME.MIMEType.APPLICATION_MTRON);
    }

    @Override
    public void onOpen(final ServerHandshake handshake) {
        // a reconnect that opens is an open like the first: the client's on_open runs again for the new connection
        this.reconnecting = false;
        this.wsclient.onOpen(this, handshake);
    }

    // A CLIENT READS A FRAME AS AN ANSWER, NOT AS A WRITE: the parse runs with Obj.Helper.SELF_VID bound, so every vid
    // in the frame addresses the obj where the far side keeps it (g:V/1, each member of a stream, a constructed value,
    // the trip's tag) and nothing is stored here. The handler runs after the read, outside the binding, and writes
    // whatever it writes (Marko, 2026-11-22).
    // A PROTOCOL CLIENT (protocol=>mtron_ws) ALSO ANSWERS THE FAR SIDE'S REQUESTS, and it evaluates a request as it reads
    // the frame, so the request's writes (a vid(), a constructor's store, a MUTABLE update, the computers and threads it
    // spawns) must take effect. It can't tell a request from a reply until the frame is evaluated, so it reads every frame with
    // full write semantics, and its reply reads store again. A reply marked in the frame itself would make this exact
    // (Marko: abc@\x, selfVID as syntax).
    // A HEADER-AWARE CLIENT ACTS ON THE SOURCE HEADER leading what it reads (Marko, 2026-12-25): the std:out the far
    // side printed is handed to the router, which prints it on the stdout of the trip that asked. Every other client
    // reads the frame as it always did, the header dropped with its comments.
    @Override
    public void onMessage(final String message) {
        final Runnable read = () -> this.received(ByteBuffer.wrap(message.getBytes(StandardCharsets.UTF_8)));
        final String printed = this.wsclient.headerAware() ? mSystem.Helper.printed(message) : "";
        if (printed.isEmpty()) read.run();
        else ScopedValue.where(WebSocketObj.PRINTED, printed).run(read);
    }

    @Override
    public void onMessage(final ByteBuffer message) {
        this.received(message);
    }

    private void received(final ByteBuffer message) {
        // A REPLY TO AN OBSERVER'S ROUND TRIP IS THE OBSERVER'S WORK (WebSocketObj.observed): this is the socket library's
        // thread, which no executor marked, so while such a trip is outstanding the frame is counted, read and handed on
        // under Analyzer.REPLY -- this thread's alone, so what the frame starts runs unmarked
        final boolean outer = Analyzer.REPLY.get();
        Analyzer.REPLY.set(outer || WebSocketObj.observed(this.wsclient));
        try {
            // THE FRAME IS COUNTED AS IT ARRIVES, before the read: a protocol client evaluates a request while it reads it
            final Analyzer analyzer = Machine.current().network().analyzer();
            Network.Helper.received(analyzer, message.remaining());
            final ScopedValue.CallableOp<Obj, RuntimeException> read = () -> {
                final var serializer = this.getIO().input().serializer();
                if (serializer instanceof ObjmtronSerializer mtron)
                    return mtron.read(StandardCharsets.UTF_8.decode(message.duplicate()).toString(),
                            input -> Network.Helper.received(analyzer, input));
                final Obj obj = serializer.inputBytes(message);
                Network.Helper.received(analyzer, obj);
                return obj;
            };
            this.wsclient.onMessage(this, this.answersRequests ? read.call() : ScopedValue.where(Obj.Helper.SELF_VID, true).call(read));
        } finally {
            Analyzer.REPLY.set(outer);
        }
    }

    public boolean state() {
        return this.wsclient.state(this);
    }

    public void send(final Obj message) {
        this.wsclient.send(message);
    }

    public Obj sendRecv(final Obj message) {
        return this.wsclient.sendRecv(message);
    }

    @Override
    public Obj eval(final Obj code) {
        return FutureObj.resolveFuture(this.sendRecv(code));
    }

    @Override
    public Obj to(final Obj obj, final fURI address) {
        return FutureObj.resolveFuture(this.sendRecv(start_(obj).to_(address.localize()).tryToInst()));
    }

    @Override
    public Obj from(final fURI address) {
        return FutureObj.resolveFuture(this.sendRecv(from_(address.localize()).tryToInst()));
    }

    @Override
    public boolean isConnected() {
        return this.connected();
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        // A REDIAL THAT NEVER OPENED CLOSED NOTHING: the owner already saw the close that took the link down
        if (this.reconnecting && CloseFrame.NEVER_CONNECTED == code) {
            LOG.debug("reconnect of %s did not open: %s", this.wsclient.peerName(), reason);
            return;
        }
        this.wsclient.onClose(this, code, reason, remote);
    }

    @Override
    public void onError(Exception ex) {
        // a refused reconnect is expected while the far side is down -- the supervisor reschedules it
        if (this.reconnecting) {
            LOG.debug("reconnect of %s errored: %s", this.wsclient.peerName(), ex.getMessage());
            return;
        }
        this.wsclient.onError(this, ex);
    }

    @Override
    public Map<Obj, Obj> jvm() {
        return this.wsclient.jvm();
    }

    @Override
    public fURI tid() {
        return this.wsclient.tid();
    }

    @Override
    public fURI vid() {
        return this.wsclient.vid();
    }

    @Override
    public Rec self(final Object jvm, fURI tid, final fURI vid) {
        return this;
    }

    @Override
    public Rec clone(final Object jvm, final fURI tid, final fURI vid) {
        return this;
    }

    @Override
    public Obj clone() {
        return this;
    }
}
