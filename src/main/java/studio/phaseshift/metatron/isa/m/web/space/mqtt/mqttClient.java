/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 *  You should have received a copy of the GNU Affero General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.web.space.mqtt;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.MqttGlobalPublishFilter;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.lifecycle.MqttClientConnectedContext;
import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext;
import com.hivemq.client.mqtt.lifecycle.MqttClientReconnector;
import com.hivemq.client.mqtt.lifecycle.MqttDisconnectSource;
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client;
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAck;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer.MQTT_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.InstSet.INSTSET_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MIME_OBJ_TYPE;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MQTT_TID;

/**
 * THE MQTT CLIENT — the client side of the mqtt protocol, harvested from {@code mqttSpace} (which goes away
 * once this is in place): the connection lifecycle, the reconnect-with-backoff, the publish and the subscribe. It
 * sits beside the other protocol clients ({@code ws}, {@code http}, {@code mcp}) — the Java API a peer is
 * reached through.
 * <p>
 * The client is never replaced: its listeners reconnect a lost broker, and the client restores its subscriptions on
 * the new session itself ({@link #onDisconnected}), so even a broker that restarted with no memory of this client
 * is rejoined with its topic filters intact — and the retained replay that follows resyncs whatever changed
 * meanwhile. A persistent broker session would do neither: it is lost by a broker that does not persist, and when
 * it does survive, the retained writes made during the outage are never replayed into it.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mqttClient extends MRec implements Client, AutoCloseable {
    private static final Client.Instructions<mqttClient> INSTRUCTIONS = new Client.Instructions<>(
            (client, lhs, inst) -> client.from(inst.arg(0).uriValue()),
            (client, lhs, inst) -> client.to(lhs, inst.arg(0).uriValue()),
            (client, lhs, inst) -> client.eval(lhs));

    /**
     * THE REQUEST TOPICS as the client writes them: {@code $eval} carries the mtron expression to evaluate,
     * {@code $from} the address to read — the broker's answer arrives as a PUBLISH on the topic the request went
     * out on, so the topic IS the correlation.
     */
    public static final fURI EVAL = f("$eval");
    public static final fURI FROM = f("$from");

    public static final Type MQTT_CLIENT_TYPE = TypeBuilder.build()
            .tid(MQTT_TID)
            .vid(MQTT_CLIENT_TID)
            .isaPredicate(rec(
                            uri(HOST), URI_TYPE,
                            uri(CLIENT).maybe().asUri(), URI_TYPE,
                            uri(OUT).maybe().asUri(), MIME_OBJ_TYPE,
                            uri(SERIALIZER).maybe().asUri(), T(ALL),
                            uri(INST).maybe().asUri(), REC_TYPE,
                            uri(INSTSET).maybe().asUri(), INSTSET_TYPE,
                            uri(STATUS).maybe().asUri(), BOOL_TYPE),
                    CommonUtil.mutableMap(
                            uri(HOST), "the broker the client connects to (mqtt://host:port, port 1883 when absent)",
                            uri(CLIENT).maybe(), "the client identifier the broker knows this session by (mtron-<uuid> when absent)",
                            uri(OUT).maybe(), "the mime the client's payloads are written and read as (application/x-mtron, application/json, ...)",
                            uri(SERIALIZER).maybe(), "the serializer the payloads are written and read with when out names no mime (the simple json serializer when absent)",
                            uri(INST).maybe(), "the mini-instset {instruction tid => override} the network reaches the client with; installed when absent",
                            uri(INSTSET).maybe(), "the instruction set of the operations this connection supplies",
                            uri(STATUS).maybe(), "true while the client is connected to its broker; installed when absent and derived on read"))
            .constructor(config -> {
                final mqttClient client = new mqttClient(new LinkedHashMap<>(config.asRec().jvm()), MQTT_CLIENT_TID, config.vid());
                Network.Helper.index(client);
                return client;
            })
            .desc("an mqtt client: a peer the network reaches through its broker. eval publishes the expression to $eval and from the address to $from, each answered on the topic its request went out on, and to publishes the obj, retained, at the topic its address names. its constructor connects and indexes it, and a broker lost after that is reconnected with backoff, the client's subscriptions restored")
            .example(
                    "mqtt_client::[host=><mqtt://localhost:1883>]                            [-- a peer through the broker, json payloads   --]",
                    "mqtt_client::[host=><mqtt://localhost:1883>,out=><application/x-mtron>] [-- the same broker, payloads written as mtron --]")
            .create();

    private final ObjSerializer<?> serializer;
    private final GraphittyLogger LOG = Graphitty.log(this);

    /**
     * the longest a connect, subscribe or publish may take before it fails
     */
    private static final long TIMEOUT_S = 10;
    /**
     * a lost broker is reconnected after REDIAL_MIN_MS, the wait doubling per failed attempt up to REDIAL_MAX_MS
     */
    private static final long REDIAL_MIN_MS = 1_000;
    private static final long REDIAL_MAX_MS = 10_000;
    /**
     * set by the first CONNACK: a connect that never connects fails the constructor, a connection lost after it is
     * reconnected
     */
    private final AtomicBoolean established = new AtomicBoolean(false);
    /**
     * set by {@link #close()}: the client is hung up and never reconnected
     */
    private final AtomicBoolean closed = new AtomicBoolean(false);
    /**
     * the wait before the next reconnect, which {@link #close()} cuts short
     */
    private final AtomicReference<CompletableFuture<Void>> reconnect = new AtomicReference<>(CompletableFuture.completedFuture(null));
    /**
     * The client. It is never replaced: its listeners reconnect a lost broker, and the client restores its
     * subscriptions on the new session itself (see {@link #onDisconnected}).
     */
    private final Mqtt3Client client;

    /**
     * The pending request answers, by topic: a request publishes to {@code $eval} or {@code $from} and the
     * broker answers the individual request at its unique subtopic.
     */
    private final Map<fURI, CompletableFuture<byte[]>> pending = new ConcurrentHashMap<>();

    public mqttClient(final Map<Obj, Obj> config, final fURI tid, final fURI vid) {
        super(config, tid, vid);
        this.serializer = this.at(OUT).isNoObj() ? this.at(SERIALIZER).orElse(ObjJSONSerializer.simple()) :
                MIME.MIMEType.of(this.at(OUT).uriValue().toString()).serializer();
        this.client = MqttClient.builder()
                .identifier(this.at(CLIENT).isNoObj() ? "mtron-" + CommonUtil.mintShortUUID(f(""), true) : this.at(CLIENT).uriValue().toString())
                .serverHost(this.at(HOST).uriValue().host())
                .serverPort(this.at(HOST).uriValue().portOrDefault(MqttClient.DEFAULT_SERVER_PORT))
                .useMqttVersion3()
                .addConnectedListener(this::onConnected)
                .addDisconnectedListener(this::onDisconnected)
                .build();
        try {
            final Mqtt3ConnAck connAck = this.client.toAsync()
                    .connectWith()
                    .cleanSession(false)
                    .send()
                    .get(TIMEOUT_S, TimeUnit.SECONDS);
            LOG.debug("{{g}}connected{{X}} %s to mqtt broker %s", connAck, this.at(HOST));
            this.established.set(true);
            if (!this.jvm().containsKey(uri(INST))) {
                final Rec overrides = rec();
                INSTRUCTIONS.bind(this, overrides);
                this.jvm().put(uri(INST), overrides);
            }
            Client.installInstSet(this);
            this.jvm().putIfAbsent(uri(STATUS), Network.Helper.statusOf(this::isConnected));
            // THE ANSWER CAPTURE: the broker answers a request straight down this session's socket — the request
            // topics are publish-only and a subscription to them is refused — so the answer arrives as an
            // UNSOLICITED publish: the one no subscription claims, which only a GLOBAL flow is handed
            this.client.toAsync().publishes(MqttGlobalPublishFilter.UNSOLICITED, this::answered);
        } catch (final Exception e) {
            this.hangUp();
            throw MTronException.of(e);
        }
    }

    /**
     * THE ANSWER CAPTURE: the broker's answer to a request arrives as a PUBLISH on the topic the request went out
     * on, with no subscription behind it — the request topics are publish-only, so the broker writes the answer down
     * the requesting session's socket (the topic IS the correlation) and the client only sees it through the global
     * UNSOLICITED flow. The caller decodes the reply on its own machine.
     */
    private void answered(final Mqtt3Publish publish) {
        final CompletableFuture<byte[]> pending = this.pending.get(f(publish.getTopic().toString()));
        if (null == pending)
            return;
        // the payload arrives as a READ-ONLY buffer (the client's own view of it), and the serializer wants an
        // array-backed one — getPayloadAsBytes is the copy, where getPayload().array() throws
        pending.complete(publish.getPayloadAsBytes());
    }

    private void onConnected(final MqttClientConnectedContext context) {
        if (this.closed.get())
            this.client.toAsync().disconnect(); // a connect that was received after close()
        else if (this.established.getAndSet(true))
            LOG.info("reconnected to mqtt broker %s", this.at(HOST));
    }

    /**
     * Redial a lost broker until {@link #close()}, the wait doubling from REDIAL_MIN_MS to REDIAL_MAX_MS. The
     * client keeps the subscription's callback through the outage and resubscribes when the new session starts
     * without it ({@code resubscribeIfSessionExpired}), so even a broker that restarted with no memory of this
     * client is rejoined with the client's topic filters intact.
     */
    private void onDisconnected(final MqttClientDisconnectedContext context) {
        this.pending.values().forEach(answer -> answer.completeExceptionally(context.getCause()));
        if (!this.established.get() || this.closed.get() || MqttDisconnectSource.USER == context.getSource())
            return; // the reconnector's default: do not reconnect
        final MqttClientReconnector reconnector = context.getReconnector();
        final long delay = Math.min(REDIAL_MAX_MS, REDIAL_MIN_MS << Math.min(reconnector.getAttempts(), 10));
        if (0 == reconnector.getAttempts())
            LOG.warn("mqtt broker %s lost (%s): reconnecting", this.at(HOST), context.getCause().getMessage());
        else
            LOG.debug("mqtt broker %s unreachable (%s): reconnecting in %sms", this.at(HOST), context.getCause().getMessage(), delay);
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
     * PUBLISH — what crosses the wire carries no vid ({@code Space.Helper.strip}): a subscriber parsing a vid of
     * ours would build the value as a construction, which writes itself to that vid on the subscriber's machine.
     * A publish made while the broker is being reconnected fails now instead of queueing behind the outage.
     */
    public void publish(final fURI topic, final Obj obj) {
        this.send(topic, obj.isNoObj() ? new byte[0] : this.serializer.outputBytes(Space.Helper.strip(obj)).array(), true);
    }

    /**
     * The publish itself: the payload as bytes on the wire, acknowledged per its qos. QoS 1: the
     * publish future completes on the broker's PUBACK, which rides AFTER the write the broker performs — so a
     * publish that returns is a write that was received.
     */
    private void send(final fURI topic, final byte[] payload, final boolean retained) {
        if (!this.client.getState().isConnected())
            throw MTronException.of("mqtt broker %s unreachable: client %s", this.at(HOST), this.client.getState().name().toLowerCase());
        try {
            this.client.toAsync()
                    .publishWith()
                    .topic(topic.toString())
                    .payload(payload)
                    .qos(MqttQos.AT_LEAST_ONCE)
                    .retain(retained)
                    .send()
                    .get(TIMEOUT_S, TimeUnit.SECONDS);
        } catch (final InterruptedException | ExecutionException | TimeoutException e) {
            throw MTronException.of(e);
        }
    }

    /**
     * SUBSCRIBE — register a topic filter; the callback fires for every message the broker delivers on it.
     */
    public void subscribe(final fURI filter, final Consumer<Mqtt3Publish> callback) {
        try {
            this.client.toAsync()
                    .subscribeWith()
                    .topicFilter(filter.toString())
                    .callback(callback)
                    .send()
                    .get(TIMEOUT_S, TimeUnit.SECONDS);
        } catch (final InterruptedException | ExecutionException | TimeoutException e) {
            throw MTronException.of(e);
        }
    }

    /**
     * EVAL — ship the mtron expression to the broker: the request body IS the expression (the broker evaluates
     * it as its machine), and the answer arrives as a PUBLISH on the same topic.
     */
    @Override
    public Obj eval(final Obj code) {
        return this.request(EVAL, ObjmtronSerializer.single().outputBytes(code).array());
    }

    /**
     * TO — the mqtt publish command IS the instruction: the obj is published at the topic that is its address.
     */
    @Override
    public Obj to(final Obj obj, final fURI address) {
        this.publish(address.localize(), obj);
        return obj;
    }

    /**
     * FROM — the request body IS the address: the broker reads it and the answer arrives on the same topic.
     */
    @Override
    public Obj from(final fURI address) {
        return this.request(FROM, address.localize().toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A REQUEST: publish the body to the topic, wait for the broker's answer — the PUBLISH that arrives on the
     * same subtopic — and answer it.
     */
    private Obj request(final fURI topic, final byte[] body) {
        final CompletableFuture<byte[]> answer = new CompletableFuture<>();
        final fURI id = CommonUtil.mintUUID(topic);
        this.pending.put(id, answer);
        try {
            this.send(id, body, false);
            final byte[] bytes = answer.get(Machine.current().processor().tracer().futureTimeoutMillis(), TimeUnit.MILLISECONDS);
            return bytes.length == 0 ? noobj() : ScopedValue.where(Obj.Helper.SELF_VID, true).call(() -> this.serializer.inputBytes(ByteBuffer.wrap(bytes)));
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw MTronException.of(e);
        } catch (final ExecutionException | TimeoutException e) {
            throw MTronException.of(e);
        } finally {
            this.pending.remove(id);
        }
    }

    /**
     * Whether the client's connection is live right now.
     */
    public boolean isConnected() {
        return this.client.getState().isConnected();
    }

    /**
     * Stop the client for good: cut a pending reconnect short and disconnect a live connection. The disconnect is not
     * waited on, so a hang-up never stalls the thread closing the client.
     */
    private void hangUp() {
        this.closed.set(true);
        this.reconnect.get().complete(null);
        if (this.client.getState().isConnected())
            this.client.toAsync().disconnect();
    }

    @Override
    public void close() {
        this.hangUp();
    }
}
