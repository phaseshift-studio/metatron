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

package studio.phaseshift.metatron.isa.m.iot.space.mqtt;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.lifecycle.MqttClientConnectedContext;
import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext;
import com.hivemq.client.mqtt.lifecycle.MqttClientReconnector;
import com.hivemq.client.mqtt.lifecycle.MqttDisconnectSource;
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client;
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAck;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.ui.console.StatusLine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MObjFactory;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.iotInstSet.IOT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class mqttSpace extends AbstractSpace<Mqtt3Client> {

    public static fURI MQTT_SPACE_TID = IOT_ISA_TID.extend("space").extend("mqttspace");

    private static final String NATIVE_CONNACK = "native/connack";
    /**
     * the longest a connect, subscribe or publish may take before it fails
     */
    private static final long TIMEOUT_S = 10;
    /**
     * a lost broker is reconnected after REDIAL_MIN_MS, the wait doubling per failed attempt up to REDIAL_MAX_MS
     */
    private static final long REDIAL_MIN_MS = 1_000;
    private static final long REDIAL_MAX_MS = 10_000;
    public static final Type MQTT_SPACE_TYPE =
            TypeBuilder.build()
                    .tid(SPACE_TID)
                    .vid(MQTT_SPACE_TID)
                    .isaPredicate(rec(uri(HOST), URI_TYPE))
                    .constructor(arg -> mqttSpace.of(arg.asRec().apply().asRec(), arg.vid()))
                    .create();

    protected final fURI broker;
    protected final memSpace cache;
    /**
     * set by the first CONNACK: a connect that never connects fails the constructor, a connection lost after it is reconnected
     */
    private final AtomicBoolean established = new AtomicBoolean(false);
    /**
     * set by close(): the client is hung up and never reconnected
     */
    private final AtomicBoolean closed = new AtomicBoolean(false);
    /**
     * the wait before the next reconnect, which close() cuts short
     */
    private final AtomicReference<CompletableFuture<Void>> reconnect = new AtomicReference<>(CompletableFuture.completedFuture(null));

    /**
     * THE SPACE'S OWN PUBLISHES THE BROKER HAS NOT FORWARDED BACK YET, per topic, in publish order. MQTT 3 has no noLocal
     * (Marko, 2026-12-21: "we had to move to mqtt3"), so the broker forwards every publish to the client that sent it
     * too, and one client's publishes to a topic come back in the order they were sent: the callback drops a message
     * equal to the oldest one pending for its topic, as the space's own write, cached and announced in write() already.
     */
    private final Map<String, Deque<byte[]>> pending = new ConcurrentHashMap<>();

    /**
     * The space's one client. It is never replaced: its listeners reconnect a lost broker, and the client restores the
     * space's subscription on the new session itself (see {@link #onDisconnected}).
     */
    private Mqtt3Client createClient(final Map<Obj, Obj> config) {
        return MqttClient.builder()
                .identifier(config.getOrDefault(uri(CLIENT), uri("mtron-" + CommonUtil.mintShortUUID(f(""), true))).uriValue().toString())
                .serverHost(this.broker.host())
                .serverPort(this.broker.portOrDefault(MqttClient.DEFAULT_SERVER_PORT))
                .useMqttVersion3()
                .addConnectedListener(this::onConnected)
                .addDisconnectedListener(this::onDisconnected)
                .build();
    }

    private void onConnected(final MqttClientConnectedContext context) {
        if (this.closed.get())
            this.sjvm.toAsync().disconnect(); // a connect that was received after close()
        else if (this.established.getAndSet(true))
            LOG.info("{{g}}reconnected{{X}} to mqtt broker %s", this.broker);
    }

    /**
     * Redial a lost broker until close(), the wait doubling from REDIAL_MIN_MS to REDIAL_MAX_MS. The client keeps the
     * subscription's callback through the outage and resubscribes when the new session starts without it
     * (resubscribeIfSessionExpired), so even a broker that restarted with no memory of this client is rejoined with the
     * space's topic filter intact — and the retained replay that follows resyncs the cache with what changed meanwhile.
     * A persistent broker session would do neither: it is lost by a broker that does not persist, and when it does
     * survive, the retained (qos 0) writes made during the outage are never replayed into it.
     */
    private void onDisconnected(final MqttClientDisconnectedContext context) {
        // a publish whose echo was lost with the connection is never forwarded back: the retained replay at the
        // resubscribe resyncs the cache instead
        this.pending.clear();
        if (!this.established.get() || this.closed.get() || MqttDisconnectSource.USER == context.getSource())
            return; // the reconnector's default: do not reconnect
        final MqttClientReconnector reconnector = context.getReconnector();
        final long delay = Math.min(REDIAL_MAX_MS, REDIAL_MIN_MS << Math.min(reconnector.getAttempts(), 10));
        if (0 == reconnector.getAttempts())
            LOG.warn("mqtt broker %s lost (%s): reconnecting", this.broker, context.getCause().getMessage());
        else
            LOG.debug("mqtt broker %s unreachable (%s): reconnecting in %sms", this.broker, context.getCause().getMessage(), delay);
        final CompletableFuture<Void> wait = new CompletableFuture<Void>().completeOnTimeout(null, delay, TimeUnit.MILLISECONDS);
        this.reconnect.set(wait);
        if (this.closed.get()) // close() ran after the check above and may have missed this wait
            wait.complete(null);
        reconnector.resubscribeIfSessionExpired(true)
                .reconnectWhen(wait, (ignored, error) -> {
                    if (this.closed.get())
                        reconnector.reconnect(false);
                });
    }

    /**
     * Stop the client for good: cut a pending reconnect short and disconnect a live connection. The disconnect is not
     * waited on, so a hang-up never stalls the thread closing the space.
     */
    private void hangUp() {
        this.closed.set(true);
        this.reconnect.get().complete(null);
        if (null != this.sjvm && this.sjvm.getState().isConnected())
            this.sjvm.toAsync().disconnect();
    }

    @Override
    public Space addQ(final QProc q) {
        if (q.tid().basePath().equals(QCollection.SUBQ_TID) && !(q instanceof mqttSpaceSubQ)) {
            this.at(uri(QPROC)).asLst().add(new mqttSpaceSubQ(this), MUTABLE);
            return this;
        }
        return super.addQ(q);
    }

    protected mqttSpace(final Map<Obj, Obj> config, final fURI tid, final fURI vid) {
        super(null, config, null == tid ? MQTT_SPACE_TID : tid, vid);
        LOG.info("{{y}}mtron{{g}}<=>{{y}}mqtt{{X}} route established: %s {{g}}<=> ({{b}}%s {{g}}<=>{{X}} %s{{g}}){{X}}", this.pattern().toUri(), config.getOrDefault(uri(ROUTE), rec()), uri(this.redirect(this.pattern(), false)));
        // An internal mirror, reached only through this field — it must NOT self-register into the
        // machine's space index. Registered, it carries the same pattern as the space itself, so
        // Memory.findSpace can resolve /t/... addresses to this empty cache instead of the space:
        // the mqttSpace.write() override is then bypassed and any qproc write fails checkQProcs
        // ("no subq query processor attached to memspace [/t/#]").
        this.cache = memSpace.unregistered(this.pattern(), null);
        if (this.at(SERIALIZER).isNoObj())
            this.at(uri(SERIALIZER), ObjJSONSerializer.simple(), MUTABLE);
        LOG.info("%s serializer loaded: %s", this.tid(), this.at(SERIALIZER));
        this.broker = this.at(uri(HOST)).orThrow(new IllegalArgumentException("config must have a host key")).uriValue();
        // assigned before the connect: a connect that is received after a failed constructor is hung up through it (onConnected)
        this.sjvm = this.createClient(config);
        try {
            final Mqtt3ConnAck connAck = this.sjvm.toAsync()
                    .connectWith()
                    .cleanSession(false)
                    .send()
                    .get(TIMEOUT_S, TimeUnit.SECONDS);
            final Rec conn = MObjFactory.of().toObj(connAck).asRec();
            LOG.debug("{{g}}connected{{X}} %s", conn);
            this.at(uri(NATIVE_CONNACK), conn, MUTABLE);
            // THE SPACE DROPS ITS OWN PUBLISHES THE BROKER FORWARDS BACK (pending): the space's own write is cached and
            // fires the q-procs in write(), and the callback takes other clients' publishes. Taken back, a write was read
            // through the serializer, which evaluates what it reads: a call's text evaluated to noobj, which deleted the
            // call from the cache, and a ?subq subscription fired twice for one write. MQTT 3 has no noLocal to ask the
            // broker for this. The retained replay at a resubscribe (resubscribeIfSessionExpired) is taken as it comes:
            // the pending publishes are cleared at the disconnect
            this.sjvm.toAsync()
                    .subscribeWith()
                    .topicFilter(this.redirect(this.pattern, true).toString())
                    .callback(p -> {
                        if (this.closed.get())
                            return; // a connect that was received after close(), its hang-up in flight
                        final Deque<byte[]> mine = this.pending.get(p.getTopic().toString());
                        if (null != mine && null != mine.peekFirst() && Arrays.equals(mine.peekFirst(), p.getPayloadAsBytes())) {
                            mine.pollFirst();
                            return; // the space's own publish, forwarded back
                        }
                        final fURI topic = this.redirect(f(p.getTopic().toString()), false);
                        try {
                            LOG.debug("received %s => %s", p.getTopic(), topic);
                            StatusLine.message(str("%s => %s".formatted(topic, new String(p.getPayloadAsBytes()))));
                            final Obj obj;
                            if (p.getPayload().isPresent()) {
                                final String json = StandardCharsets.UTF_8.decode(p.getPayload().get()).toString();
                                obj = this.at(SERIALIZER).<ObjSerializer<?>>as().inputBytes(ByteBuffer.wrap(json.getBytes(StandardCharsets.UTF_8)));
                            } else {
                                obj = noobj();
                            }
                            this.cache.write(topic, obj);
                            // Fire SubQ and other QProc callbacks for what the broker forwards: another client's
                            // publish, or a retained message at a (re)subscribe (the space's own live writes fire
                            // them in write()).
                            // Use routeToSpace to convert the MQTT topic back to the internal
                            // URI format (e.g. z2m/office/knob → z2m:office/knob) so it matches
                            // the subscription TARGET stored by preWrite.
                            QProc.Helper.processQlessWrite(this.qs(), topic, obj);
                        } catch (final Exception e) {
                            LOG.error("unable to process %s: %s", topic, e);
                        }
                    })
                    .send()
                    .whenComplete((a, b) -> {
                        if (null != b)
                            LOG.error(b);
                        else
                            LOG.info("synchronized with mqtt topic: %s", uri(this.redirect(this.pattern, false)));
                    })
                    .get(TIMEOUT_S, TimeUnit.SECONDS);
        } catch (final Exception e) {
            this.hangUp();
            throw MTronException.of(e);
        }
    }

    public static mqttSpace of(final Rec config, final fURI vid) {
        // the constructor connects the broker after the space has mounted: a broker that is down must not leave it there
        return Space.Helper.construct(() -> new mqttSpace(config.jvm(), MQTT_SPACE_TID, vid));
    }

    @Override
    public Obj read(final fURI pattern) {
        if (!Cache.reads()) return noobj();
        Cache.touch();
        return QProc.Helper.processPreRead(this.qs(), pattern).orElseGet(() -> {
            final Obj result = this.cache.read(pattern.one());
            return QProc.Helper.processPostRead(this.qs(), pattern, result);
        });
    }

    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        // The reference-graph traversal (>>) and wildcard reads go through directReader, not
        // read(); without this override they hit the empty Space default and yield nothing.
        return this.cache.directReader();
    }

    @Override
    public Obj write(final fURI pattern, final Obj obj) {
        if (Space.Helper.hasOpenSpan(pattern)) return super.write(pattern, obj);
        // a space refuses a query it does not speak, a write's ?docq too, as AbstractSpace.write does
        QProc.Helper.checkQProcs(this, pattern, true);
        final Obj ret = QProc.Helper.processPreWrite(this.qs(), pattern, obj).orElse(null);
        if (null != ret)
            return ret;
        // A TOPIC IS A KEY (Space.Helper.key): x?k=v is published and cached at x. ?sub is this writer's own (a write
        // that publishes nothing, send), so it is kept beside the key
        final fURI key = Space.Helper.key(pattern, obj, Tokens.SUB);
        if (key.hasPattern()) {
            // a pattern write is received where the cache's own write would (stored entries, else the slots of a stored poly),
            // never on what a read answers: # reads only leaves, and a delete of x/# must remove the containers too
            IteratorUtil.stream(this.cache.targets(key)).map(IdObj::furi).toList().forEach(u -> this.write(u, obj));
        } else {
            // a value written at a signature first deletes the instruction the signature names
            // (Space.Helper.replacesSignature)
            if (Space.Helper.replacesSignature(pattern, obj))
                this.send(Space.Helper.key(pattern, noobj(), Tokens.SUB), noobj());
            this.send(key, obj);
        }
       /* final Obj result = Space.Helper.resolveWrite(this, vid.basePath(), obj, (key, value) -> {
            this.send(vid.qLess(), value.c(cInt.ONE()));
            return value;
        }, this.cache.directReader());*/
        // Fire SubQ callbacks for the space's own write: the constructor-level MQTT callback
        // drops the space's own publishes the broker forwards back (pending), so it fires them
        // for other clients' publishes (and the retained replay at a resubscribe).  They are fired at the key, the space's own address, where preWrite
        // stores a subscription's TARGET and where the callback fires them (routeToSpace).
        // Fired at the MQTT topic, they missed a routed space's subscription (z2m:office/knob,
        // published at z2m/office/knob), which fired for the echo alone.  A pattern write fires
        // them in the write of each entry it is received at, and not again at the pattern.
        return QProc.Helper.processPostWrite(this.qs(), pattern, obj)
                .orElse(key.hasPattern() ? obj : QProc.Helper.processQlessWrite(this.qs(), key, obj.c(cInt.ONE())).orElse(obj));
    }

    private void send(final fURI pattern, final Obj obj) {
        try {
            // WHAT CROSSES THE WIRE CARRIES NO VID (Space.Helper.strip): with a serializer that writes vids (mtron's), a
            // subscriber parsing a vid of ours would build the value as a construction, which writes itself to that vid on
            // the subscriber's machine. The default JSON serializer writes none, so there the strip changes no byte
            final byte[] payload = obj.isNoObj() ? new byte[0] : this.at(SERIALIZER).<ObjSerializer<?>>as().outputBytes(Space.Helper.strip(obj)).array();
            if (pattern.hasQ(Tokens.SUB))
                return;
            // the client reconnects a lost broker by itself (onDisconnected), and a publish made meanwhile would queue
            // behind that reconnect with the writer waiting out the outage — so the write fails now instead
            if (!this.sjvm.getState().isConnected())
                throw MTronException.of("mqtt broker %s unreachable: client %s", this.broker, this.sjvm.getState().name().toLowerCase());
            final String topic = this.redirect(pattern, true).toString();
            final Deque<byte[]> mine = this.pending.computeIfAbsent(topic, ignored -> new ConcurrentLinkedDeque<>());
            mine.add(payload);
            try {
                this.sjvm
                        .toAsync()
                        .publishWith()
                        .topic(topic)
                        .payload(payload)
                        .retain(true)
                        .send()
                        .get(TIMEOUT_S, TimeUnit.SECONDS);
            } catch (final InterruptedException | ExecutionException | TimeoutException e) {
                mine.removeLastOccurrence(payload);
                throw e;
            }
            // The space's own write is cached here: the callback drops it when the broker forwards it back (pending).
            this.cache.write(pattern, obj);
        } catch (final InterruptedException | ExecutionException | TimeoutException e) {
            throw MTronException.of(e);
        }
    }

    @Override
    public void close() {
        try {
            // first, so no message is received in the cache as it closes
            this.hangUp();
            if (null != this.cache)
                this.cache.close();
            this.at(uri(NATIVE_CONNACK), noobj());
        } catch (final Exception e) {
            throw MTronException.of(e);
        } finally {
            super.close();
        }

    }
}
