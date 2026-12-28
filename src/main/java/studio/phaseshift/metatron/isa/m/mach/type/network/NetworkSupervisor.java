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

package studio.phaseshift.metatron.isa.m.mach.type.network;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.nowDatetime;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.buildDatetimeUri;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_MILLIS_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import java.io.Closeable;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.NETWORK_SUPERVISOR_TID;

/**
 * THE NETWORK SUPERVISOR — one per network level, keeping the level's index TRUE between the {@code index} that
 * granted a member and the {@code drop} that retracts it. It knows no protocol: it asks each member whose client is
 * a {@link Network.Link} the link's three questions, and acts on the answers.
 * <ul>
 *     <li><b>connected</b> — nothing to do; a link that had been down is reported back online.</li>
 *     <li><b>hung up</b> — its owner closed it: the explicit shutdown. The member is dropped from the map. The
 *     owner's close normally retracts at once ({@link Network.Helper#retract}); the tick is the backstop.</li>
 *     <li><b>down</b> — a failure, whatever the far side did (restart, shutdown, crash, refusal). The member stays
 *     listed and is reconnected IN PLACE on a capped exponential backoff: immediately, then {@link #BACKOFF_MIN_MS}
 *     doubling to {@link #BACKOFF_MAX_MS}, at most one attempt in flight, each attempt on its own virtual thread
 *     so one unreachable host cannot hold up the level's other links. After the configured number of consecutive failures the
 *     supervisor closes the client and withdraws its endpoint.</li>
 * </ul>
 * A request does not wait for this schedule: a link that is down when a request needs it reconnects on demand (the
 * protocol's own open-wait), and the next tick simply finds it connected.
 * <p>
 * It is the Java facade over the {@code network_supervisor::T} rec: {@code status} lives in the backing map,
 * read by {@link #status()}. The supervised {@code network}, the ticking thread and the reconnect schedule are the
 * engine, not mtron data — kept as Java fields so the rec's value stays acyclic (a {@code network → supervisor →
 * network} value cycle would never terminate {@code equals}).
 * <p>
 * CONSTRUCTION IS CONNECTION, DESTRUCTION IS DISCONNECT. The constructor starts the thread and files itself in the
 * level's {@code supervisor} field; a {@code noobj} write over that field (close-before-clear) stops it.
 * <p>
 * LIFETIME IS THE LEVEL'S. A level is supervised from the first link it indexes ({@link #watch}) until it closes
 * ({@link #release}, from {@code Network.close()} — the frame's pop, or the VM's shutdown). Each tick runs AS the
 * level's machine: this thread stands nowhere of its own, and a {@code ~}-relative read or a log line made from it
 * would otherwise resolve against the root — the trap the mDNS callbacks name.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class NetworkSupervisor extends MRec implements Closeable {

    /**
     * how often a level's links are looked at — a look is local (no round trip), so a short tick costs nothing
     */
    public static final long TICK_MS = 500L;
    /**
     * the wait after a link's first failed reconnect; every further failure doubles it ...
     */
    public static final long BACKOFF_MIN_MS = 500L;
    /**
     * ... up to this cap, so a peer that comes back is found again within it
     */
    public static final long BACKOFF_MAX_MS = 10_000L;

    private static final int DEFAULT_RETRY = 5;

    private static final GraphittyLogger LOG = Graphitty.log(NetworkSupervisor.class);

    /**
     * THE SUPERVISED LEVELS. A supervisor is a running thread, not data, so it is also kept beside the object graph
     * — keyed by IDENTITY, because a network rec's equality is its contents: two levels holding the same peers are
     * equal, and must not share a supervisor. (The {@code supervisor} field is the addressable half; this map is the
     * enumeration half that {@link #retract}/{@link #closeAll} traversal.)
     */
    private static final Map<Network, NetworkSupervisor> SUPERVISORS = Collections.synchronizedMap(new IdentityHashMap<>());

    /**
     * the machine the supervised level belongs to — the thread's frame of reference. The network itself is read
     * per tick as {@code Machine.current().network()}, never stored: the thread is spawned at this machine, and a
     * stored reference could only drift from it.
     */
    private final Machine machine;
    /**
     * the reconnect schedule of each link seen down, by identity (a client's equality is its rec's)
     */
    private final Map<Network.Link, Retry> retries = Collections.synchronizedMap(new IdentityHashMap<>());
    private final VirtualThread thread;
    private volatile boolean closed = false;

    private NetworkSupervisor(final Network network, final Obj retry) {
        super(supervisorMap(retry), NETWORK_SUPERVISOR_TID, null);
        this.machine = network.machine();
        this.thread = VirtualThread.virtual(instLambda(_ -> {
            try {
                this.tick();
            } catch (final RuntimeException e) {
                LOG.warn("network supervision tick failed: %s", e);
            }
            return noobj();
        }), f("~/sys/thread/supervisor_thread"));
        // construction is connection: the constructor STARTS the tick loop — submit the virtual thread to the
        // executor, else the supervisor never ticks and a down peer is never reconnected back online.
        this.thread.jvm().put(uri(LOOP), real((double) TICK_MS, MATH_MILLIS_TID, null));
        ThreadExecutor.instance().execute(this.thread, null);
        // construction is connection: file ourselves in the level's supervisor slot, through its own access point
        network.write(f(SUPERVISOR), this);
    }

    private static Map<Obj, Obj> supervisorMap(final Obj retry) {
        final Map<Obj, Obj> jvm = new ConcurrentHashMap<>();
        jvm.put(uri(STATUS), uri(STOP));
        jvm.put(uri(LAST), rec());
        jvm.put(uri(RETRY), retry.orElse(jnt(DEFAULT_RETRY)));
        return jvm;
    }

    /**
     * The supervised level — the machine's own network.
     */
    public Network network() {
        return Machine.current().network();
    }

    /**
     * True while this supervisor is ticking (not yet released).
     */
    public boolean supervising() {
        return !this.closed && !STOP.equals(this.status());
    }

    /**
     * The state acknowledged by the ticking thread.
     */
    public String status() {
        return this.thread.state().uriValue().toString();
    }

    /**
     * How many links are currently in a reconnect backoff.
     */
    public int retryCount() {
        return this.retries.size();
    }

    /**
     * Supervise this level — idempotent, so every index of a link may ask.
     */
    public static void watch(final Network network) {
        watch(network, noobj());
    }

    /** An explicit retry limit updates this level. Indexing another link keeps the current limit. */
    public static NetworkSupervisor watch(final Network network, final Obj retry) {
        if (!retry.isNoObj() && (!retry.isInt() || retry.intValue() < 0))
            throw MTronException.of("network supervisor retry must be a nonnegative integer: %s", retry);
        return SUPERVISORS.compute(network, (level, current) -> {
            if (null == current || !current.supervising())
                return new NetworkSupervisor(level, retry);
            if (!retry.isNoObj())
                current.jvm().put(uri(RETRY), retry);
            return current;
        });
    }

    /**
     * Stop supervising this level. Called as the level closes, BEFORE its members are hung up: closing a level is
     * a retraction, not a failure to repair.
     */
    public static void release(final Network network) {
        final NetworkSupervisor supervisor = SUPERVISORS.remove(network);
        if (null != supervisor)
            supervisor.close();
    }

    /**
     * @return true while this level is supervised
     */
    public static boolean watching(final Network network) {
        return SUPERVISORS.containsKey(network);
    }

    /**
     * @return how many levels are supervised right now
     */
    public static int supervised() {
        return SUPERVISORS.size();
    }

    /**
     * THE VM'S END IS EVERY LEVEL'S END. The root's close closes the root's own level, but a frame that connected and was
     * never popped still holds its reach — and its supervisor would keep ticking into whatever boots next in this JVM
     * (the next test class, the next boot). So shutdown closes every level still supervised: each one released, then
     * every member it holds hung up.
     */
    public static void closeAll() {
        final List<Network> levels;
        synchronized (SUPERVISORS) {
            levels = new ArrayList<>(SUPERVISORS.keySet());
        }
        levels.forEach(level -> {
            try {
                level.close();
            } catch (final Exception e) {
                LOG.debug("closing a supervised level at shutdown failed: %s", e);
            } finally {
                release(level);
            }
        });
    }

    /**
     * A client its OWNER closed leaves every supervised level that holds it. Only a supervised level can hold a
     * link (indexing one is what starts the supervision), so for a link these are all the places to look.
     * <p>
     * A CLIENT THAT IS NOT A LINK WAS NEVER SUPERVISED (an mcp_client: a tool server or a metatron node), so no
     * supervised level need hold it: the level standing here, where {@link Network.Helper#index} put it, is asked too.
     * A level asked twice finds nothing the second time.
     */
    public static void retract(final Object client) {
        final List<Network> levels;
        synchronized (SUPERVISORS) {
            levels = new ArrayList<>(SUPERVISORS.keySet());
        }
        final Machine machine = Machine.current();
        if (null != machine && null != machine.network())
            levels.add(machine.network());
        levels.forEach(level -> retract(level, client));
    }

    /**
     * Retract the level's member whose client IS this one: matched by identity and retracted under the level's lock,
     * so a member that has since replaced it (a fresh connect of the same service) is never the one dropped. The close
     * that {@code drop} performs happens inside the lock, which is safe only because the client is already
     * hung up — closing it again is a no-op that does not come back into the map.
     */
    private static void retract(final Network level, final Object client) {
        synchronized (level) {
            level.peers().elements()
                    .filter(kv -> kv.first().isUri() && kv.second().isRec()
                            && client == kv.second().asRec().<Obj>atDirect(uri(CLIENT)))
                    .map(kv -> kv.first().uriValue())
                    .toList()
                    .forEach(key -> level.write(f(PEER).extend(key), noobj()));
        }
    }

    @Override
    public void close() {
        if (this.closed)
            return;
        this.closed = true;
        this.thread.stop();
        this.retries.clear();
        this.publishRetries();
    }

    @Override
    public Map<Obj, Obj> jvm() {
        final Map<Obj, Obj> fields = super.jvm();
        if (null != this.thread)
            fields.put(uri(STATUS), this.thread.state());
        return fields;
    }

    private void tick() {
        Machine.current(this.machine);
        this.recordLast(CHECK, nowDatetime());
        final Network network = Machine.current().network();
        final Set<Network.Link> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Rel member : network.peers().elements().toList()) {
            final Obj peer = member.second();
            if (!peer.isRec() || !(peer.asRec().<Obj>atDirect(uri(CLIENT)) instanceof Network.Link link))
                continue;
            seen.add(link);
            try {
                if (link.hungUp()) {
                    this.retries.remove(link);
                    retract(network, link);
                } else if (link.connected()) {
                    if (null != this.retries.remove(link))
                        LOG.info("peer %s is back online", member.first());
                } else {
                    this.reconnect(network, member.first(), peer.asRec().atDirect(uri(HOST)), link);
                }
            } catch (final RuntimeException e) {
                LOG.warn("unable to supervise peer %s: %s", member.first(), e);
            }
        }
        // a member that left the map takes its schedule with it
        synchronized (this.retries) {
            this.retries.keySet().retainAll(seen);
        }
        this.publishRetries();
    }

    private void reconnect(final Network network, final Obj service, final Obj endpoint, final Network.Link link) {
        final Retry retry = this.retries.computeIfAbsent(link, l -> {
            LOG.info("peer %s is offline: reconnecting", service);
            return new Retry(service);
        });
        if (retry.inFlight.get()) return;
        if (retry.failures >= this.atDirect(uri(RETRY)).intValue()) {
            this.expire(network, service.uriValue(), link, retry.failures);
            return;
        }
        if (!retry.due() || !retry.claim())
            return;
        // a metatron thread, listed under /sys/thread/executor while the attempt waits on the far side. Making one
        // writes it at its vid, here on the supervisor's thread: an attempt that cannot be made is a failed one, and its
        // claim is given back, else every tick after it finds the attempt in flight and the link is never reconnected
        final Machine owner = this.machine;
        try {
            docWrap(VirtualThread.virtual(instLambda(_ -> {
                Machine.current(owner);
                try {
                    if (!this.closed) {
                        if (link.reconnectLink())
                            this.retries.remove(link, retry);
                        else
                            this.failed(retry, endpoint);
                    }
                } catch (final Throwable e) {
                    LOG.debug("reconnect of %s failed: %s", service, e);
                    this.failed(retry, endpoint);
                } finally {
                    retry.release();
                }
                return noobj();
            })), "metatron-peer-reconnect-" + System.identityHashCode(link)).applyAsync();
        } catch (final RuntimeException e) {
            LOG.debug("unable to schedule the reconnect of %s: %s", service, e.getMessage());
            this.failed(retry, endpoint);
            retry.release();
        }
    }

    private void failed(final Retry retry, final Obj endpoint) {
        this.recordLast(FAILURE, rec(uri(PEER), endpoint, uri(TIME), nowDatetime()));
        retry.failed();
    }

    private void expire(final Network network, final fURI key, final Network.Link link, final long failures) {
        final fURI endpoint;
        synchronized (network) {
            final Obj peer = network.peer(key);
            if (this.closed || !peer.isRec() || link != peer.asRec().atDirect(uri(CLIENT)) || link.connected())
                return;
            endpoint = peer.asRec().at(uri(HOST)).uriValue();
            final List<fURI> retained = endpoints(network, link);
            network.prefixes().elements()
                    .filter(row -> Network.Helper.matchesEndpoint(row.second(), endpoint)
                            && retained.stream().noneMatch(other -> Network.Helper.matchesEndpoint(row.second(), other)))
                    .map(row -> row.first().uriValue()).toList().forEach(network::unregisterPrefix);
        }
        // Closing a client retracts it from every level. Do that outside the level lock.
        CommonUtil.close(link);
        retract(network, link);
        // Every level reads the root roster. A surviving connect in another level still needs its address.
        synchronized (Network.ROOT_ROSTER) {
            final List<Network> levels;
            synchronized (SUPERVISORS) {
                levels = new ArrayList<>(SUPERVISORS.keySet());
            }
            final List<fURI> retained = levels.stream().flatMap(level -> endpoints(level, link).stream()).toList();
            Network.Helper.forgetEndpoint(network, endpoint, retained);
        }
        this.retries.remove(link);
        this.recordLast(DROP, rec(uri(PEER), uri(endpoint), uri(TIME), nowDatetime(), uri(FAILURES), jnt(failures)));
        LOG.info("peer %s removed after %s failed reconnects", key, failures);
    }

    private static List<fURI> endpoints(final Network network, final Network.Link except) {
        return network.peers().values()
                .filter(peer -> peer.asRec().atDirect(uri(CLIENT)) != except)
                .map(peer -> peer.asRec().<Obj>atDirect(uri(HOST)))
                .filter(Obj::isUri).map(Obj::uriValue).toList();
    }

    private void recordLast(final String event, final Obj value) {
        this.jvm().compute(uri(LAST), (key, last) -> last.asRec().at(uri(event), value));
    }

    /** Publish one complete table, with the same flat path keys as the peer map. */
    private void publishRetries() {
        synchronized (this.retries) {
            if (this.retries.isEmpty()) {
                super.jvm().remove(uri(RETRYING));
                return;
            }
            final Map<Obj, Obj> rows = new LinkedHashMap<>();
            final long limit = this.atDirect(uri(RETRY)).intValue();
            for (final Retry retry : this.retries.values()) {
                final boolean connecting = retry.inFlight.get();
                final Map<Obj, Obj> row = new LinkedHashMap<>();
                row.put(uri(STATUS), uri(connecting ? DIALING : WAITING));
                row.put(uri(FAILURES), jnt(retry.failures));
                if (!connecting && retry.failures < limit)
                    row.put(uri(NEXT_RETRY), buildDatetimeUri(Instant.ofEpochMilli(retry.dueAt).atZone(ZoneOffset.UTC)));
                rows.put(retry.key, rec(row));
            }
            super.jvm().put(uri(RETRYING), rec(rows));
        }
    }

    /**
     * One link's reconnect schedule: the first attempt is due at once, every failure doubles the wait up to the cap,
     * and at most one attempt is in flight.
     */
    private static final class Retry {

        private final Obj key;
        private final AtomicBoolean inFlight = new AtomicBoolean(false);
        private volatile long dueAt = System.currentTimeMillis();
        private volatile long failures;
        private volatile long delayMs = BACKOFF_MIN_MS;

        Retry(final Obj key) {
            this.key = key;
        }

        boolean due() {
            return System.currentTimeMillis() >= this.dueAt;
        }

        boolean claim() {
            return this.inFlight.compareAndSet(false, true);
        }

        void release() {
            this.inFlight.set(false);
        }

        void failed() {
            this.failures++;
            this.dueAt = System.currentTimeMillis() + this.delayMs;
            this.delayMs = Math.min(BACKOFF_MAX_MS, this.delayMs * 2);
        }
    }
}
