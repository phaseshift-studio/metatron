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

import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.io.Closeable;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A LISTENER — a protocol server holding a socket: a machine's presence at an authority.
 * <p>
 * A port binds once per physical machine, so the network level that opens a socket OWNS it, and that level's close
 * (its machine's pop) releases the port. Every machine below the owner inherits the socket and serves through it by
 * keeping its OWN routing table in the listener's machine aspect, keyed by the level's own address ({@code ::net},
 * {@code ::a::b::net}) — so a pop takes that machine's row with its level and touches nothing else. THE LISTENER IS
 * THE MEMBER: it sits at {@code ~::net/listener/<key>}, a branch of the level's tree. Its {@code route} field is the
 * ONE flat table of every sharing machine's routes ({@code <path> => target}); its {@code machine} field keeps the
 * per-level tables ({@code <level> => <path> => target}) for the code that needs to attribute a route to a machine.
 * <p>
 * The network never learns a protocol. A concrete server (ws, http) binds the socket, and per connection asks
 * {@link #route(fURI)}: the traversal over every sharer's rows, answered by the MOST SPECIFIC route, by the one order of
 * specificity ({@link fURI#compareTo}), each key read as the prefix it is (/mcp holds /mcp/#). No two machines can claim
 * one key on a socket — the second is refused when it mounts ({@link #refuseClaimed}) — and two keys that hold one pattern
 * (/mcp and /mcp/#) are told apart by the keys, the plain one first, so the traversal answers one route every time.
 * <p>
 * A LISTENER IS AN ADDRESSABLE SOURCE: its own address, {@code <origin>/#}, is its jurisdiction (the socket is the
 * server's, never a place data is stored). It carries a q-proc slot from birth and declares {@code ?analq} in it, so
 * every server is instrumented by default and its analyzer holds THIS socket's metrics — its reads, writes and
 * latencies, read by its registry key ({@code *::net/listener/http/localhost/8777?analq}) — instead of every server
 * sharing the network's analyzer through a {@code recorder} reference. {@code *<origin>/#?analq} answers the readings
 * of the socket's addresses that asked to be measured.
 * A request, a received message and a fetched frame are READS at their wire address; a sent message is a WRITE there;
 * a hang-up is a write of {@code noobj} (a delete); connections is the one gauge. {@link #analyzer()} is the analyzer
 * that q-proc holds, so {@link Analyzer.Helper}'s verbs record into this socket's own meters.
 * <p>
 * The access point is where access is RECORDED, not where a protocol is performed: a server hands its event to
 * {@link studio.phaseshift.metatron.furi.QProc.Layer} with the work as the supplier, so the access is timed where it
 * happens (one layer, as every source applies it), while {@link #read}/{@link #write} answer the address-level
 * questions a reader asks of the socket's space ({@code ?analq}, and the analysis itself).
 */
public abstract class Listener extends MRec implements Addressable, Closeable {

    /**
     * Where a connection is received: the level whose table holds the matched route, the route's key, and its target. The
     * connection is that level's machine's: the peer it makes joins that level, and its route is resolved there.
     */
    public record Route(Network level, fURI key, Obj target) {
        public Machine machine() {
            return this.level.machine();
        }
    }

    /**
     * the one gauge every server keeps beside its access meters: the sessions it holds now
     */
    protected static final fURI CONNECTIONS = f("connections");

    private final fURI origin;
    private final Network owner;
    /**
     * the levels keeping a routing table on this socket, by IDENTITY: a network level is a rec, and two levels with
     * the same contents (two fresh frames) are equal as recs while being different machines
     */
    private final Set<Network> sharers = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private final AtomicBoolean closed = new AtomicBoolean(false);

    protected Listener(final Map<Obj, Obj> jvm, final fURI tid, final Network owner) {
        super(new LinkedHashMap<>(jvm), tid, null);
        this.origin = this.at(ORIGIN).uriValue();
        this.owner = owner;
        // THE STATUS every server answers — live until the socket is released, derived on read (Network.Helper.status)
        this.jvm().put(uri(STATUS), Network.Helper.statusOf(() -> !this.closed()));
        // INSTRUMENTED FROM BIRTH: the q slot carries the ACCESS analyzer, so the socket's own metrics are read by its
        // registry key (*::net/listener/<key>?analq) without a server opting in. A data space records only when it
        // declares the q-proc; a server is the thing whose traffic there is to count, so it always does.
        this.addQ(QCollection.analQ());
    }

    /**
     * THE Q-PROCS A SERVER'S CONFIG DECLARES ARE ITS OWN (Marko, 2026-11-23): {@code ws_server::[…, q=>[analq::[…]]]}
     * puts each on this listener, one with a pattern this listener already speaks taking that one's place, so a server
     * states its analq's cap as any space does. A server that declares none keeps the analq it was built with. The
     * factories declare only on a socket they bind: a config that joins a socket another machine holds leaves that
     * listener's q-procs as they are. The list is replaced whole, never edited in place, since a live socket's threads
     * read it.
     */
    public Listener declare(final Rec config) {
        final Obj q = config.at(uri(QPROC));
        if (!q.isLst())
            return this;
        final List<Obj> qs = new ArrayList<>(this.qs().lstValue());
        q.asLst().elements().forEach(each -> {
            if (each instanceof QProc proc) {
                qs.removeIf(held -> held instanceof QProc h && h.pattern().equals(proc.pattern()));
                qs.add(proc);
            }
        });
        this.at(uri(QPROC), lst(qs), MUTABLE);
        return this;
    }

    /**
     * the service uri the socket is bound to, {@code scheme://host:port}
     */
    public fURI origin() {
        return this.origin;
    }

    /**
     * the network level that opened the socket — its close releases the port
     */
    public Network owner() {
        return this.owner;
    }

    /**
     * this listener's protocol — {@code http}, {@code ws}, {@code mqtt} — what the socket speaks (later a
     * {@code protocol::T}, once protocol typing is enforced)
     */
    public abstract fURI protocol();

    /**
     * THE JURISDICTION: the socket's own address and everything below it — {@code <origin>/#}. The socket is the
     * component, never a place data is stored, so a read at {@code <origin>} itself declines (see {@link #read}).
     */
    @Override
    public fURI pattern() {
        return this.origin.extend(ALL);
    }

    /**
     * THE ACCESS ANALYZER: the analyzer the listener's {@code ?analq} q-proc holds — this socket's own meters, never a
     * reference to a component's. Null when the q-proc has been retracted, which mutes recording.
     */
    public Analyzer analyzer() {
        return this.analq();
    }

    /**
     * READ the socket's address space: {@code ?analq} answers the readings of its addresses (the layer's pre-read), and
     * every other address below the listener is an access through it, recorded in its analyzer. A read at the
     * listener's own origin declines — the component is not data.
     */
    @Override
    public Obj read(final fURI vid) {
        if (!vid.hasQ() && vid.qLess().equals(this.origin))
            return noobj();
        QProc.Helper.checkQProcs(this, vid);
        return QProc.Layer.read(this, vid, () -> noobj());
    }

    /**
     * WRITE the socket's address space: the access is recorded in this socket's analyzer, and the listener itself
     * stores nothing (a member is constructed, not written; the wire's write is the protocol's, timed at its call
     * site by the layer the server hands it to).
     */
    @Override
    public Obj write(final fURI vid, final Obj obj) {
        QProc.Helper.checkQProcs(this, vid);
        return QProc.Layer.write(this, vid, obj, () -> noobj());
    }

    /**
     * SERVE — a level's routes on this socket (see {@link Network.Helper#listen(Network, Listener, Rec)}). The row is
     * kept under the listener's machine aspect, keyed by the level's own address; the route table is the flat union of
     * every sharing machine's rows, with each route attributed to the level whose row declares it. An empty table
     * removes the row: absent rather than empty while the level serves nothing.
     */
    public Listener serve(final Network level, final Rec routes) {
        final Obj key = uri(Network.Helper.levelKey(level));
        synchronized (this) {
            final Map<Obj, Obj> rows = new LinkedHashMap<>();
            if (this.atDirect(uri(MACHINE)).isRec())
                this.atDirect(uri(MACHINE)).asRec().elements().forEach(row -> rows.put(row.first(), row.second()));
            if (routes.isEmpty()) rows.remove(key);
            else rows.put(key, routes);
            // THE TABLE IS REPLACED WHOLE, never edited in place: a live socket's threads read it on every request
            final Map<Obj, Obj> ordered = new LinkedHashMap<>();
            rows.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(Comparator.comparing((Obj obj) -> obj.toString())))
                    .forEach(row -> ordered.put(row.getKey(), row.getValue()));
            final Map<Obj, Obj> flat = new LinkedHashMap<>();
            ordered.values().forEach(table -> {
                if (table.isRec()) table.asRec().elements().forEach(route -> flat.put(route.first(), route.second()));
            });
            final Map<Obj, Obj> orderedFlat = new LinkedHashMap<>();
            flat.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(Comparator.comparing((Obj obj) -> obj.toString())))
                    .forEach(row -> orderedFlat.put(row.getKey(), row.getValue()));
            if (ordered.isEmpty()) this.jvm().remove(uri(MACHINE));
            else this.jvm().put(uri(MACHINE), rec(ordered));
            if (orderedFlat.isEmpty()) this.jvm().remove(uri(ROUTE));
            else this.jvm().put(uri(ROUTE), rec(orderedFlat));
        }
        return this;
    }

    /**
     * a level's routing table on this socket, read from the listener's machine aspect — empty when the level keeps
     * none. A row is matched by the level's ADDRESS, compared as a value: a level key is a machine location
     * ({@code ::net}), and {@code at} would add the rows below that location to the row keyed by it, so the flat
     * comparison is the one that answers. The listener's {@code route} field is the flat union of these rows.
     */
    public Rec routes(final Network level) {
        final Obj rows = this.atDirect(uri(MACHINE));
        if (!rows.isRec()) return rec();
        final Obj key = uri(Network.Helper.levelKey(level));
        for (final Rel row : rows.asRec().elements().toList()) {
            if (row.first().equals(key) && row.second().isRec()) return row.second().asRec();
        }
        return rec();
    }

    /**
     * a level keeps a routing table on this socket (see {@link Network.Helper#listen(Network, Listener, Rec)})
     */
    public void share(final Network level) {
        this.sharers.add(level);
    }

    /**
     * a level's routing table leaves this socket
     */
    public void unshare(final Network level) {
        this.sharers.remove(level);
        this.serve(level, rec());
    }

    /**
     * the levels keeping a routing table on this socket, at this moment
     */
    public List<Network> sharers() {
        synchronized (this.sharers) {
            return List.copyOf(this.sharers);
        }
    }

    /**
     * Refuse routes another level already serves on this socket. Siblings share an inherited socket with no order
     * between them, and an outside connector stands in no machine, so a duplicate key has no rightful owner: the later
     * mount fails rather than shadowing the earlier one (which also keeps a frame from taking over its parent's routes).
     */
    public void refuseClaimed(final Network level, final Rec routes) {
        for (final Network sharer : this.sharers()) {
            if (sharer == level)
                continue;
            final Rec claimed = this.routes(sharer);
            routes.keys().filter(Obj::isUri).map(Obj::uriValue).forEach(key -> {
                if (claimed.keys().filter(Obj::isUri).map(Obj::uriValue).anyMatch(key::equals))
                    throw MTronException.of("route %s on %s is already served by %s", key, this.origin, sharer.machine().vid());
            });
        }
    }

    /**
     * The route a request is received at: the most specific key, across every sharer's table, that the request's path falls
     * under. A literal key matches by whole segments ({@code /mcp} is no prefix of {@code /mcpx}); a wildcard key
     * matches the paths it describes.
     */
    public Optional<Route> route(final fURI request) {
        final fURI path = request.qLess();
        Route best = null;
        fURI bestHeld = null;
        for (final Network level : this.sharers()) {
            for (final Rel route : this.routes(level).elements().toList()) {
                if (!route.first().isUri() || !path.hasPrefix(route.first().uriValue()))
                    continue;
                final Route candidate = new Route(level, route.first().uriValue(), route.second());
                final fURI held = held(candidate.key());
                // two keys that hold one pattern (/mcp and /mcp/#) are told apart by the keys themselves, the plain one
                // first, so the traversal answers one route whatever order the sharers are met in
                final int order = null == best ? -1 : held.compareTo(bestHeld);
                if (order < 0 || (0 == order && candidate.key().compareTo(best.key()) < 0)) {
                    best = candidate;
                    bestHeld = held;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * release the socket — the protocol's half of {@link #close()}, called once
     */
    protected abstract void unbind();

    public boolean closed() {
        return this.closed.get();
    }

    /**
     * Release the socket, and withdraw it from every level that served through it. Idempotent.
     * <p>
     * DESTRUCTION IS DISCONNECTION, in both directions: deleting a level's entry closes the socket it opened
     * ({@link Network#unlisten}), and a socket closed by hand leaves no level holding an entry for it. The withdrawal
     * comes back here through {@code unlisten}, and finds the socket already closed.
     */
    @Override
    public void close() {
        if (this.closed.compareAndSet(false, true)) {
            final List<Network> levels = this.sharers();
            this.sharers.clear();
            this.unbind();
            levels.forEach(level -> level.unlisten(this.origin));
        }
    }

    /**
     * Run a callback as the machine whose route the connection took, then stand back where the thread stood: a socket
     * thread is in no machine, and {@code Machine.current()} there answers the root.
     */
    protected static void as(final Machine machine, final Runnable body) {
        final Machine previous = Machine.CURRENT.get();
        Machine.current(machine);
        try {
            body.run();
        } finally {
            if (null == previous)
                Machine.CURRENT.remove();
            else
                Machine.CURRENT.set(previous);
        }
    }

    /**
     * A route key as the pattern it holds: a key is a prefix of the requests it answers, so /mcp holds /mcp/# and ranks
     * as that pattern in the one order of specificity (Marko, 2026-12-24: "I'd prefer one rule everywhere"), where /mcp
     * would rank before /mcp/sse as a word that ends. A key that already ends in # holds what it says.
     */
    private static fURI held(final fURI key) {
        return !key.path().isEmpty() && fURI.isAllPattern(key.path().getLast()) ? key : key.extend(ALL);
    }
}
