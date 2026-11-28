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
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * SPAWNING A PEER: when an authority is still on this physical machine, the mtron instance that answers it is a real
 * OS process — forked here, declared in the {@code /network/roster} roster, and reaped with the machine that holds its
 * connection ({@link #reap}, from {@code pop()} and {@code close()}). A node also exits with the process that forked
 * it ({@link MachNode#PARENT}), so a parent that dies unreaped (a hard kill, a crash, a restart) leaves no node behind.
 * <p>
 * THE MECHANISM HAS NO INSTRUCTION YET. It was the process half of a frame that stood in the peer and shipped every
 * code application made in it; that frame is gone (code reaches a peer by being shipped there in a {@code law_shard}
 * plan), and {@code push(<authority>)} is refused until spawning has an expression of its own.
 * <p>
 * This is the production form of the test harness's {@code PeerCluster}/{@code PeerNode} pair. The invariants it
 * keeps are the ones that make an authority-routed read a real distributed act:
 * <ul>
 *   <li>the child is a separate JVM with its own {@code Router}, so nothing is shared but the socket;</li>
 *   <li>the parent waits for the child's {@link MachNode#READY} marker rather than guessing a sleep, and reports
 *       the child's own trace when it dies early or never arrives;</li>
 *   <li>the roster entry is what makes the authority known (its address; dialing it is what reaches it) —
 *       membership is declared, never emergent, so a push that failed to start its node leaves no address that
 *       quietly resolves locally.</li>
 * </ul>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class PeerSpawn {

    // A node boots in ~2-4s. 30s is generous headroom, and the difference matters: a starved container (no free
    // processes to fork) must FAIL LOUDLY AND FAST rather than look like a suite hung for three minutes per test.
    private static final long READY_TIMEOUT_MS = 30_000L;

    private static final GraphittyLogger LOG = Graphitty.log(PeerSpawn.class);

    /**
     * The process table: a spawned authority's key ({@code scheme://host:port}) to the OS process serving it.
     * A {@code java.lang.Process} is not an {@code Obj}, so it cannot live in the machine's own rec — the table
     * is the machine/OS boundary, kept beside the object graph rather than inside it.
     */
    private static final Map<fURI, Forked> FORKED = new ConcurrentHashMap<>();

    /**
     * the origins THIS class declared (each filed in the roster under its host), so a pop only retracts what a push
     * introduced.
     */
    private static final Set<fURI> DECLARED = ConcurrentHashMap.newKeySet();

    private PeerSpawn() {
        // static only
    }

    /**
     * Fork (when the authority is local) and declare a peer, then hand back the address it was declared at — the dial
     * uri of its mtron endpoint. This is the process half only: the roster row is knowledge, and nothing here dials
     * the peer or builds anything that stands in it — reaching it is dialing that address.
     * <p>
     * IDEMPOTENT BY ADDRESS: asking for an authority that is already declared FINDS the peer rather than forking a
     * twin.
     */
    public static fURI spawn(final fURI requested) {
        return spawn(requested, null);
    }

    /**
     * Fork (when the authority is local) and declare a peer, then hand back the address it was declared at — the dial
     * uri of its mtron endpoint. This is the process half only: the roster row is knowledge, and nothing here dials
     * the peer or builds anything that stands in it — reaching it is dialing that address.
     * <p>
     * IDEMPOTENT BY ADDRESS: asking for an authority that is already declared FINDS the peer rather than forking a
     * twin.
     *
     * @param boot a boot file the forked node evaluates before it mounts its store and serves — the peer's own
     *             instruction sets and spaces, so a category, an fsspace or a processor can be there from the start.
     *             A relative path resolves against this process's working directory. Ignored for a remote authority
     *             (nothing is forked) and for an address that is already declared (one node per address)
     */
    public static fURI spawn(final fURI requested, final fURI boot) {
        final fURI authority = resolve(requested);
        final fURI key = authority.origin();
        // A PEER IS DECLARED ONCE. Hand back the address it already has.
        if (FORKED.containsKey(key) || DECLARED.contains(key))
            return address(authority);
        final boolean here = authority.isLoopbackHost();
        try {
            final Path log = Files.createTempFile("metatron-node-" + authority.port() + "-", ".log");
            long pid = -1;
            if (here) {
                if (Network.Helper.listeningAt(authority, 1000)) {
                    LOG.warn("{{g}}listening{{/g}} node {{b}}%s{{/b}} already alive (no boot provided)", key);
                } else {
                    final Process process = fork(authority, log, boot, ProcessHandle.current().pid());
                    pid = process.pid();
                    FORKED.put(key, new Forked(process, log));
                    awaitReady(process, log, authority);
                }
            }
            final fURI address = address(authority);
            declare(key, address);
            LOG.warn("{{g}}spawned{{/g}} node {{b}}%s{{/b}} [pid=%d][log=%s][boot=%s]", key, pid, log.toAbsolutePath(), boot);
            return address;
        } catch (final IOException | RuntimeException e) {
            // a half-spawned peer must leave nothing behind: no orphan process, and no roster entry claiming an
            // address nothing serves
            cleanup(key);
            throw e instanceof RuntimeException runtime ? runtime : MTronException.of(e);
        }
    }

    /**
     * is the node serving this authority still running?
     */
    public static boolean alive(final fURI authority) {
        if (null == authority)
            return false;
        final Forked forked = FORKED.get(authority.origin());
        return null != forked && forked.process().isAlive();
    }

    /**
     * End a machine's spawned reach: destroy the processes forked for the connections it holds, retract the roster
     * entries declared for them. Idempotent, and a no-op for a machine whose connections were never spawned — so it
     * is safe from both {@code pop()} and {@code close()}.
     */
    public static void reap(final Machine machine) {
        if (null == machine)
            return;
        // A machine whose network SLOT is its parent's shares the parent's reach — reaping those would destroy a
        // connection the child never made. A pushed machine gets its own NetworkUnion level (Machine.push), so this
        // covers the machines that do not: one read back from memory carrying a plain rec, or a frame built before
        // the union is installed. Compare the SLOTS, not the resolved components: a slot the machine owns is its own
        // even when the rec in it is plain.
        final Obj network = machine.atDirect(uri(NETWORK));
        final Obj parent = machine.parent();
        if (parent instanceof Machine parentMachine && network == parentMachine.atDirect(uri(NETWORK)))
            return;
        // WHAT NAMES A PEER IS THE CONNECTION THE MACHINE HOLDS: network.peer is <service-uri> => peer::T, and each
        // entry's `authority` is what keys the process table. NOT the machine's vid: that is a local path, so it
        // carries no authority — an earlier version tested the VID for one, returned early, and left every forked
        // node running.
        network.<Network>as().peers().jvm().values().stream()
                .filter(Obj::isRec)
                .map(connection -> connection.asRec().<Obj>atDirect(uri(ORIGIN)))
                .filter(Obj::isUri)
                .forEach(authority -> cleanup(authority.uriValue().origin()));
    }

    /**
     * release everything a push for {@code key} established — safe to call whether or not any of it happened.
     */
    private static void cleanup(final fURI key) {
        reapForked(key);
        if (DECLARED.remove(key))
            undeclare(key);
    }

    /**
     * Where a spawned node answers: the dial uri of its {@code mtron_ws} endpoint. This is the value the roster
     * stores — an address, knowledge only: a {@code ws_client} dialed at it is what reaches the node.
     */
    public static fURI address(final fURI authority) {
        return f(authority.origin() + MachNode.MTRON_ROUTE);
    }

    // ========================================================================
    // the roster
    // ========================================================================

    private static void declare(final fURI key, final fURI address) {
        // ADDED AS THE RING ADDS IT, and taken back the same way (undeclare): the roster keeps a count beside every
        // other filer. The key is the peer's HOST, as every roster row's is (machine => <host> => …): peers spawned on
        // one machine are one row, their addresses summed under the transport that carries them. A spawned node is an
        // mtron node carried by its address's own scheme ([mtron => [ws => …]]; a remote authority's wss or http
        // alike, a forked one is ws, which resolve() holds it to), so the scheme-keyed view lists it and undeclare's
        // test of that view holds for every scheme. Under the roster's own
        // address, the monitor every roster writer holds (mdnsDiscovery too), so neither drops the other's row between
        // its read and its write.
        synchronized (Network.ROOT_ROSTER) {
            Machine.write(Network.ROOT_ROSTER, Machine.read(Network.ROOT_ROSTER).orElse(rec0()).asRec()
                    .plus(rec(uri(MACHINE), rec(uri(key.host()), rec(uri(MTRON), rec(uri(address.scheme()), uri(address)))))));
        }
        DECLARED.add(key);
    }

    private static void undeclare(final fURI key) {
        synchronized (Network.ROOT_ROSTER) {
            // TAKE BACK ONLY WHAT IS STILL LISTED: a table wiped since holds no count of it, and a take-back there would
            // leave a sign that the next declaration of the origin cancels. The host's row may list other peers too, so
            // the test is this peer's address under it
            if (Machine.current().network().machines().jvm().entrySet().stream()
                    .filter(row -> row.getKey().isUri() && key.host().equals(row.getKey().uriValue().toString()))
                    .flatMap(row -> row.getValue().stream())
                    .anyMatch(listed -> listed.isUri() && address(key).toString().equals(listed.uriValue().toString())))
                Machine.write(Network.ROOT_ROSTER, Machine.read(Network.ROOT_ROSTER).orElse(rec0()).asRec()
                        .minus(rec(uri(MACHINE), rec(uri(key.host()), rec(uri(MTRON), rec(uri(address(key).scheme()), uri(address(key))))))));
        }
    }

    // ========================================================================
    // the process
    // ========================================================================

    /**
     * @param parent the pid of the process the node lives no longer than ({@link MachNode#PARENT}): this one when
     *               {@link #spawn} forks, a stand-in when a test plays the parent
     */
    static Process fork(final fURI authority, final Path log, final fURI boot, final long parent) throws IOException {
        final List<String> command = new ArrayList<>();
        command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
        // inherit only the VM flags the child cannot boot without — the parent's full arg list can carry agents
        for (final String arg : ManagementFactory.getRuntimeMXBean().getInputArguments())
            if (arg.startsWith("--add-opens") || arg.startsWith("--add-modules")
                    || arg.startsWith("--enable-native-access") || arg.startsWith("--sun-misc-unsafe-memory-access"))
                command.add(arg);
        command.add("-D" + MachNode.PARENT + "=" + parent);
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add(MachNode.class.getName());
        command.add(String.valueOf(authority.port()));
        // the node's namespace is the LOCALIZED path — what the parent sends over the wire, not the parent's spelling
        command.add(authority.localize().toString());
        // THE BOOT FILE IS THE PEER'S OWN: the child evaluates it before it mounts its store, so the sets, spaces and
        // processors it declares are the peer's from the start. Absent, the node boots bare (the default).
        if (null != boot)
            command.add(Path.of(boot.pathString()).toAbsolutePath().toString());
        LOG.warn("{{y}}forking{{/y}} node {{b}}%s{{/b}}", authority.origin());
        return new ProcessBuilder(command)
                .directory(new File(System.getProperty("user.dir")))
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
    }

    static void awaitReady(final Process process, final Path log, final fURI authority) {
        final long deadline = System.currentTimeMillis() + READY_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive())
                throw MTronException.of("node %s exited before it was ready:\n%s", authority.origin(), trace(log));
            if (trace(log).contains(MachNode.READY))
                return;
            try {
                Thread.sleep(100L);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                throw MTronException.of("interrupted while waiting for node %s", authority.origin());
            }
        }
        throw MTronException.of("node %s did not become ready in time:\n%s", authority.origin(), trace(log));
    }

    private static void reapForked(final fURI key) {
        final Forked forked = FORKED.remove(key);
        if (null == forked)
            return;
        final Process process = forked.process();
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS))
                process.destroyForcibly();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        LOG.warn("{{y}}reaped{{/y}} node %s [pid=%d]", key, process.pid());
    }

    private static String trace(final Path log) {
        try {
            return Files.exists(log) ? Files.readString(log) : "";
        } catch (final Exception e) {
            return "<unreadable trace: %s>".formatted(e.getMessage());
        }
    }

    // ========================================================================
    // addressing
    // ========================================================================

    /**
     * The authority this push will serve: its port when it named one, otherwise a free port — reflected in the
     * handle's vid, which is the only way the caller learns where the node landed. A path is required, because the
     * node's store is mounted there; a path-less authority would have to claim everything on the node, including
     * the {@code /sys} it boots into.
     */
    /**
     * The peer address this request will be served at: its port when it named one, otherwise a free port. Called
     * BEFORE a frame's address is derived, because that address encodes the port.
     */
    public static fURI resolve(final fURI requested) {
        // localize(), NOT basePath(): basePath() keeps the scheme and authority, so it would name the node's store
        // `ws://host:port/worker/#` instead of `/worker/#`, and the node would answer nothing the parent sends.
        final String root = requested.localize().toString();
        if (root.isEmpty() || root.equals("/"))
            throw MTronException.of("spawn(%s) needs a namespace path: the node's store is mounted there", requested);
        final fURI scheme = null == requested.scheme() ? requested.scheme("ws") : requested;
        // A FORKED NODE SERVES ws AND NOTHING ELSE (MachNode): a loopback authority asked for over another scheme would
        // be declared, and listed, at an address nothing answers
        if (scheme.isLoopbackHost() && !WS.equals(scheme.scheme()))
            throw MTronException.of("spawn(%s) forks a node that serves ws only, so a local authority is ws://", requested);
        return scheme.hasPort() ? scheme : scheme.port(freePort());
    }

    /**
     * The <b>connection key</b> for an authority: {@code scheme://host:port} as a uri — the same service uri the
     * roster is keyed by, and what a frame's {@code network.peer} map is keyed by. Derived rather than spelled so
     * the two homes cannot drift.
     */
    public static Obj service(final fURI authority) {
        return uri(authority.origin());
    }

    private static int freePort() {
        try (final ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (final IOException e) {
            throw MTronException.of(e);
        }
    }

    private record Forked(Process process, Path log) {
    }
}
