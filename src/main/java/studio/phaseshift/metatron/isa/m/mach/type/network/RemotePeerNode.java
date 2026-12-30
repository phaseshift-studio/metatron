/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 *  You should have received a copy of the GNU Affero General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.mach.type.network;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.mcpMetatronBuilder;
import studio.phaseshift.metatron.util.MTronException;

/**
 * A remote peer — one mtron instance in its own OS process — both the SPAWNER and the NODE. {@link #spawn} forks a JVM
 * (whose entry point is {@link #main}), declares it in the {@code ::net/roster} roster, and reaps it with the machine
 * that holds its connection ({@link #reap}, from {@code pop()} and {@code close()}). The spawned node also exits with
 * the process that forked it ({@link #PARENT_ARG}), so a parent that dies unreaped leaves no node behind.
 * <p>
 * A separate process is the point: the child has its own {@code Router}, its own spaces, its own serializer state, and
 * only a socket to the parent — which is exactly what makes an authority-routed read or write a real distributed act
 * rather than an in-JVM alias. The parent reaches it through the roster, so the same authority dispatch that serves a
 * declared peer serves a spawned one.
 * <p>
 * The process table ({@link #FORKED}) is the machine/OS boundary: a {@code java.lang.Process} is not an {@code Obj}, so
 * it lives beside the object graph rather than inside it. Everything the node does is narrated to stdout, captured per
 * node as its trace, and {@link #READY} is printed once it is serving — the parent polls for it rather than guessing a
 * sleep.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class RemotePeerNode implements PeerNode {

    /**
     * printed once the node is serving, so {@link #awaitReady} can stop polling
     */
    public static final String READY = "MACH_READY";

    /**
     * the launch argument naming the pid of the process this node lives no longer than: {@link #spawn} sets it
     */
    private static final String PARENT_ARG = "--parent=";

    /**
     * the mtron route served by a WebSocket node
     */
    public static final String MTRON_ROUTE = "/mtron";

    // A node boots in ~2-4s on an idle host. The full suite is the load that sets the budget: three surefire forks,
    // each with its own workers, boot their nodes on one host, and the 2026-12-12 full run failed at 30s with the
    // node's log stopped at 21:39:37.825 after its boot warning and no READY line (NetworkInstSetTest). 60s gives that
    // contention the time it needs; a genuinely stuck node still fails, named by the test's own 5-minute timeout.
    private static final long READY_TIMEOUT_MS = 60_000L;

    private static final GraphittyLogger LOG = Graphitty.log(RemotePeerNode.class);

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

    /**
     * where this node answers — its connect uri, route included
     */
    private final fURI authority;
    /**
     * this JVM's line to the node: eval, to, from and liveness ship through it
     */
    private final Client client;

    RemotePeerNode(final fURI authority, final Client client) {
        this.authority = authority;
        this.client = client;
    }

    /**
     * Fork (when the authority is local) and declare a peer, then hand back the address it was declared at — the connect
     * uri of its mtron endpoint. This is the process half only: the roster row is knowledge, and nothing here connects
     * the peer or builds anything that stands in it — reaching it is connecting that address.
     * <p>
     * IDEMPOTENT BY ADDRESS: asking for an authority that is already declared FINDS the peer rather than forking a twin.
     */
    public static fURI spawn(final fURI requested) {
        return spawn(requested, null, Rec.rec_noobj());
    }

    /**
     * Fork (when the authority is local) and declare a peer, then hand back the address it was declared at.
     *
     * @param boot a boot file the forked node evaluates before it mounts its store and serves — the peer's own
     *             instruction sets and spaces. A relative path resolves against this process's working directory.
     */
    public static fURI spawn(final fURI requested, final fURI boot, final Rec bootArgs) {
        return spawn(requested, null == boot ? null : Path.of(boot.pathString()).toAbsolutePath().toString(), noobj(), bootArgs);
    }

    /** Run the boot value evaluated by the spawning machine on its new peer. */
    public static fURI spawnWithBoot(final fURI requested, final Obj boot, final Rec bootArgs) {
        if (boot.isFail()) throw boot.asFail().asException();
        return spawn(requested, boot.isNoObj() ? null : "-", boot, bootArgs);
    }

    // Independent scalar spawns may run together. A batch preflights its entire plan before publishing any member.
    private static final ReentrantReadWriteLock SPAWN_LOCK = new ReentrantReadWriteLock();

    private static fURI spawn(final fURI requested, final String boot, final Obj data, final Rec bootArgs) {
        SPAWN_LOCK.readLock().lock();
        try {
            return spawn(resolve(requested), boot, data, bootArgs, false);
        } finally {
            SPAWN_LOCK.readLock().unlock();
        }
    }

    /** Fork a plan of named local peers. An occupied port is a conflict, including between preflight and fork. */
    public static Rec spawnLocal(final Rec plan, final Obj boot) {
        return spawnLocal(plan, boot, false);
    }

    public static Rec spawnLocal(final Rec plan, final Obj boot, final boolean reuse) {
        if (boot.isFail()) throw boot.asFail().asException();
        final Map<Obj, fURI> authorities = new LinkedHashMap<>();
        final Set<Integer> ports = new HashSet<>();
        for (final var entry : plan.jvm().entrySet()) {
            final fURI name = entry.getKey().uriValue();
            final fURI authority = entry.getValue().uriValue();
            if (!name.hasHost() || Network.Helper.label(name).isEmpty()
                    || !authority.isLoopbackHost() || (authority.hasPort()
                    && (authority.port() < 1 || authority.port() > 65535 || !ports.add(authority.port()))))
                throw MTronException.of("invalid local spawn binding: %s => %s", name, authority);
            authorities.put(entry.getKey(), authority);
        }

        final Set<fURI> launches = new HashSet<>();
        final Map<Obj, Obj> endpoints = new LinkedHashMap<>();
        SPAWN_LOCK.writeLock().lock();
        try {
            final Machine owner = Machine.current();
            final Network network = owner.network();
            final Rec previous = Network.Helper.markedTable(network.prefixes());
            final Set<fURI> allocated = new HashSet<>();
            authorities.replaceAll((name, requested) -> {
                if (requested.hasPort()) return resolve(requested);
                final Obj known = previous.atDirect(name);
                if (reuse && known.isUri() && known.uriValue().hasPort()) {
                    final fURI origin = known.uriValue().origin();
                    final Forked child = FORKED.get(origin);
                    if (child != null && child.owner() == network && child.process().isAlive())
                        return resolve(requested.port(origin.port()));
                }
                for (int attempt = 0; attempt < 128; attempt++) {
                    final fURI authority = resolve(requested);
                    if (ports.add(authority.port())) {
                        allocated.add(authority.origin());
                        return authority;
                    }
                }
                throw MTronException.of("no distinct free port found for %s", name);
            });
            if (!reuse) {
                for (final fURI authority : authorities.values()) {
                    if (DECLARED.contains(authority.origin()) || FORKED.containsKey(authority.origin()))
                        throw MTronException.of("spawn port %d is already declared", authority.port());
                    try (final ServerSocket socket = new ServerSocket(authority.port())) {
                        // Probe the same wildcard bind that the child will request.
                    } catch (final IOException e) {
                        throw MTronException.of(e, "spawn port %d is unavailable", authority.port());
                    }
                }
            }
            try (final var workers = Executors.newVirtualThreadPerTaskExecutor()) {
                final var completions = new ExecutorCompletionService<fURI>(workers);
                try {
                    for (final fURI authority : authorities.values()) {
                        final fURI origin = authority.origin();
                        if (reuse && (DECLARED.contains(origin) || FORKED.containsKey(origin))) continue;
                        completions.submit(() -> {
                            Machine.current(owner);
                            return spawn(authority, boot.isNoObj() ? null : "-", boot, Rec.rec_noobj(), !reuse || allocated.contains(origin));
                        });
                        launches.add(origin);
                    }
                    for (int i = 0; i < launches.size(); i++)
                        completions.take().get();
                    authorities.forEach((name, authority) -> endpoints.put(name, uri(address(authority))));
                } catch (final InterruptedException | ExecutionException | RuntimeException e) {
                    workers.shutdownNow();
                    throw e;
                }
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                throw MTronException.of(e, "interrupted while starting local peers");
            } catch (final ExecutionException e) {
                throw MTronException.of(e.getCause());
            }
            synchronized (network) {
                final Map<Obj, Obj> bindings = new LinkedHashMap<>(Network.Helper.markedTable(network.prefixes()).jvm());
                bindings.putAll(endpoints);
                final Obj written = network.write(f(PREFIX), rec(bindings));
                if (written.isFail()) throw written.asFail().asException();
                if (written.isNoObj() && !endpoints.isEmpty())
                    throw MTronException.of("network refused local spawn bindings: %s", endpoints.keySet());
            }
            return rec(endpoints);
        } catch (final RuntimeException e) {
            // All submitted workers have ended before rollback, including siblings that finished after a failure.
            launches.forEach(RemotePeerNode::cleanup);
            throw e;
        } finally {
            SPAWN_LOCK.writeLock().unlock();
        }
    }

    private static fURI spawn(final fURI authority, final String boot, final Obj data, final Rec bootArgs, final boolean requireNew) {
        final fURI key = authority.origin();
        if (!requireNew && (FORKED.containsKey(key) || DECLARED.contains(key))) return address(authority);
        final boolean here = authority.isLoopbackHost();
        try {
            final Path log = Files.createTempFile("metatron-node-" + authority.port() + "-", ".log");
            long pid = -1;
            if (here) {
                if (!requireNew && Network.Helper.listeningAt(authority, 1000)) {
                    LOG.warn("{{g}}listening{{/g}} node {{b}}%s{{/b}} already alive (no boot provided)", key);
                } else {
                    pid = startPeer(authority, log, boot, data, bootArgs);
                }
            }
            final fURI address = address(authority);
            synchronized (Network.ROOT_ROSTER) {
                Machine.write(
                        Network.ROOT_ROSTER,
                        Machine.read(Network.ROOT_ROSTER)
                                .orElse(rec0())
                                .asRec()
                                .plus(rec(
                                        uri(MACHINE),
                                        rec(
                                                uri(key.host()),
                                                rec(uri(MTRON), rec(uri(address.scheme()), uri(address)))))));
            }
            DECLARED.add(key);
            LOG.warn(
                    "{{g}}spawned{{/g}} node {{b}}%s{{/b}} [pid=%s][log=%s][boot=%s][boot/args=>%s]",
                    key, jnt(pid), uri(log.toAbsolutePath().toString()), null == boot ? noobj() : uri(boot), bootArgs);
            return address;
        } catch (final IOException | RuntimeException e) {
            cleanup(key);
            throw e instanceof RuntimeException runtime ? runtime : MTronException.of(e);
        }
    }

    private static long startPeer(final fURI authority, final Path log, final String boot, final Obj data, final Rec bootArgs)
            throws IOException {
        final String source;
        if (boot == null) source = "";
        else if (data.isNoObj()) source = Files.readString(Path.of(boot));
        else source = data.isStr() ? data.strValue() : ObjmtronSerializer.single().write(data);
        final var parsed = mParser.m_source_header().parse(source);
        if (parsed.isFailure())
            throw MTronException.of("invalid peer boot header (offset %d): %s", parsed.getPosition(), parsed.getMessage());
        final mParser.SourceHeader header = parsed.get();
        final Obj jvm = header.metadata().atDirect(uri("jvm"));
        if (!jvm.isNoObj() && !jvm.isRec()) throw MTronException.of("peer boot header requires a record for jvm");
        final Obj options = jvm.isRec() ? jvm.asRec().atDirect(uri("options")) : noobj();
        if (!options.isNoObj() && !options.isStr()) throw MTronException.of("peer boot header requires a string for jvm/options");
        Path optionsFile = null;
        try {
            if (options.isStr() && !options.strValue().isBlank()) {
                optionsFile = Files.createTempFile("metatron-node-jvm-", ".options");
                Files.writeString(optionsFile, options.strValue());
            }
            final Process process = fork(authority, log, boot == null ? null : "-", bootArgs, ProcessHandle.current().pid(), optionsFile);
            FORKED.put(authority.origin(), new Forked(process, log, Machine.current().network()));
            if (boot != null) {
                try (final var input = process.getOutputStream()) {
                    input.write(header.body().getBytes(StandardCharsets.UTF_8));
                }
            }
            awaitReady(process, log, authority);
            return process.pid();
        } finally {
            if (optionsFile != null) Files.deleteIfExists(optionsFile);
        }
    }

    /**
     * Spawn a node and connect it: the handle this JVM holds for the remote, callable without a cluster.
     */
    public static RemotePeerNode spawn(
            final fURI requested, final fURI boot, final Rec bootArgs, final Function<fURI, Client> connect) {
        final fURI authority = spawn(requested, boot, bootArgs);
        return new RemotePeerNode(authority, connect.apply(authority));
    }

    /**
     * is the node serving this authority still running?
     */
    public static boolean alive(final fURI authority) {
        final ProcessHandle process = processHandle(authority);
        return null != process && process.isAlive();
    }

    static ProcessHandle processHandle(final fURI authority) {
        final Forked forked = null == authority ? null : FORKED.get(authority.origin());
        return null == forked ? null : forked.process().toHandle();
    }

    @Override
    public Obj script(final String line) {
        return this.eval(ObjmtronSerializer.parse(line));
    }

    /**
     * End a machine's spawned reach: destroy the processes forked for the connections it holds, retract the roster
     * entries declared for them. Idempotent, and a no-op for a machine whose connections were never spawned — so it
     * is safe from both {@code pop()} and {@code close()}.
     */
    public static void reap(final Machine machine) {
        if (null == machine) return;
        final Obj network = machine.atDirect(uri(NET));
        final Machine parent = machine.parent();
        if (null != parent && network == parent.atDirect(uri(NET))) return;
        FORKED.forEach((key, child) -> {
            if (child.owner() == network) cleanup(key);
        });
        network.<Network>as().peers().jvm().values().stream()
                .filter(Obj::isRec)
                .map(connection -> connection.asRec().<Obj>atDirect(uri(ORIGIN)))
                .filter(Obj::isUri)
                .map(authority -> authority.uriValue().origin())
                .filter(key -> !FORKED.containsKey(key))
                .forEach(RemotePeerNode::cleanup);
    }

    /**
     * release everything a push for {@code key} established — safe to call whether or not any of it happened.
     */
    static void cleanup(final fURI key) {
        reapForked(key);
        if (DECLARED.remove(key)) {
            synchronized (Network.ROOT_ROSTER) {
                // the listing as filed, every written form kept: the view lists a named endpoint at its address alone
                if (Network.Helper.listed(Machine.current().network()).entrySet().stream()
                        .filter(row -> row.getKey().isUri()
                                && key.host().equals(row.getKey().uriValue().toString()))
                        .flatMap(row -> row.getValue().stream())
                        .anyMatch(listed -> address(key).toString().equals(listed.toString())))
                    Machine.write(
                            Network.ROOT_ROSTER,
                            Machine.read(Network.ROOT_ROSTER)
                                    .orElse(rec0())
                                    .asRec()
                                    .minus(rec(
                                            uri(MACHINE),
                                            rec(
                                                    uri(key.host()),
                                                    rec(
                                                            uri(MTRON),
                                                            rec(uri(address(key).scheme()), uri(address(key))))))));
            }
        }
    }

    /**
     * Where a spawned node answers: the broker origin for MQTT, or the mtron route for WebSocket.
     */
    public static fURI address(final fURI authority) {
        return MQTT.equals(authority.scheme())
                ? authority.origin()
                : authority.origin().extend(MTRON_ROUTE);
    }

    /**
     * @param parent the pid of the process the node lives no longer than ({@link #PARENT_ARG}): this one when {@link #spawn}
     *               forks, a stand-in when a test plays the parent
     */
    static Process fork(final fURI authority, final Path log, final String boot, final Rec bootArgs, final long parent, final Path optionsFile)
            throws IOException {
        final List<String> command = new ArrayList<>();
        command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
        for (final String arg : ManagementFactory.getRuntimeMXBean().getInputArguments())
            if (arg.startsWith("--add-opens")
                    || arg.startsWith("--add-modules")
                    || arg.startsWith("--enable-native-access")
                    || arg.startsWith("--sun-misc-unsafe-memory-access")) command.add(arg);
        if (optionsFile != null) command.add("-XX:VMOptionsFile=" + optionsFile.toAbsolutePath());
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add(RemotePeerNode.class.getName());
        command.add(authority.origin().toString());
        command.add(authority.localize().toString());
        command.add(PARENT_ARG + parent);
        if (null != boot)
            command.add(boot);
        if (bootArgs != null && !bootArgs.isNoObj())
            command.add("\"" + ObjmtronSerializer.single().write(bootArgs) + "\"");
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
            if (trace(log).lines().anyMatch((READY + " " + authority.port())::equals)) return;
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
        if (null == forked) return;
        final Process process = forked.process();
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly().onExit().join();
        } catch (final InterruptedException e) {
            process.destroyForcibly().onExit().join();
            Thread.currentThread().interrupt();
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

    /**
     * The peer address this request will be served at: its port when it named one, otherwise a free port.
     */
    public static fURI resolve(final fURI requested) {
        final String root = requested.localize().toString();
        if (root.isEmpty() || root.equals("/"))
            throw MTronException.of("spawn(%s) needs a namespace path: the node's store is mounted there", requested);
        final fURI scheme = null == requested.scheme() ? requested.scheme("ws") : requested;
        if (scheme.isLoopbackHost() && !WS.equals(scheme.scheme()) && !MQTT.equals(scheme.scheme()))
            throw MTronException.of("spawn(%s) requires ws or mqtt for a local node", requested);
        return scheme.hasPort() ? scheme : scheme.port(freePort());
    }

    /**
     * The connection key for an authority: {@code scheme://host:port} as a uri — the same service uri the roster is
     * keyed by, and what a frame's {@code network.peer} map is keyed by.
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

    @Override
    public fURI authority() {
        return this.authority;
    }

    @Override
    public InstSet instset() {
        return this.client.instset();
    }

    @Override
    public Obj eval(final Obj code) {
        return this.client.eval(code);
    }

    @Override
    public Obj to(final Obj obj, final fURI address) {
        return this.client.to(obj, address);
    }

    @Override
    public Obj from(final fURI address) {
        return this.client.from(address);
    }

    @Override
    public boolean isConnected() {
        return this.client.isConnected();
    }

    @Override
    public void close() {
        if (this.client instanceof AutoCloseable closeable)
            try {
                closeable.close();
            } catch (final Exception ignored) {
            }
        cleanup(this.authority.origin());
    }

    public static void main(final String[] args) throws Exception {
        // A NODE LIVES NO LONGER THAN ITS PARENT. The parent reaps its nodes when a frame pops or the machine closes,
        // but a parent that dies without reaping leaves nothing to destroy this process. The parent names itself by
        // pid.
        final boolean spawned = args.length > 2 && args[2].startsWith(PARENT_ARG);
        final long parent = spawned ? Long.parseLong(args[2].substring(PARENT_ARG.length())) : 0L;
        if (spawned)
            ProcessHandle.of(parent)
                    .map(ProcessHandle::onExit)
                    .orElse(CompletableFuture.completedFuture(null))
                    .thenRun(() -> {
                        trace("node: parent %s exited, so this node exits", parent);
                        System.exit(0);
                    });
        // A bare port is the original WebSocket node invocation.
        final fURI requested = f(args[0]);
        final fURI origin = requested.hasHost()
                ? requested
                : f().scheme(WS).host("localhost").port(Integer.parseInt(args[0]));
        final int port = origin.port();
        final String root = args[1];
        final int bootIndex = spawned ? 3 : 2;
        final String boot = args.length > bootIndex ? args[bootIndex] : null;
        if (null != boot && !"-".equals(boot) && !Files.exists(Path.of(boot)))
            throw new IllegalStateException("boot file does not exist: " + boot);
        BootLoader.BOOTING = true;
        BootLoader.TESTING = true;
        BootLoader.load(rec(uri("log"), uri("warn")));
        if (spawned) Machine.current().jvm().put(uri(PARENT), jnt(parent));
        InstSet.importInstSet(f("/m/web"));
        if (null != boot) {
            try {
                final String program = "-".equals(boot)
                        ? new String(System.in.readAllBytes(), StandardCharsets.UTF_8)
                        : Files.readString(Path.of(boot));
                Machine.Helper.evaluate(program, error -> {
                            throw MTronException.of("boot file %s: %s", boot, error);
                        })
                        .count();
            } catch (final IOException e) {
                throw MTronException.of(e);
            }
        }
        trace("node: booted (root=%s, port=%d, boot=%s)", root, port, null == boot ? "-" : boot);
        memSpace.of(rec(uri(PATTERN), uri(root + "/#")), f("/sys/space/mach/store"));
        trace("node: store mounted at %s/#", root);
        if (MQTT.equals(origin.scheme())) {
            InstSet.importInstSet(f("/m/iot"));
            mqttServer.of(rec(uri(ORIGIN), uri(origin), uri(OUT), uri(MIME.MIMEType.APPLICATION_MTRON.value)));
        } else {
            wsServer.serve(
                    f().scheme(WS).host("0.0.0.0").port(port),
                    rec(
                            uri(MTRON_ROUTE),
                            uri(mtron_wsHandler.WS_MTRON_HANDLER_TID.toString()),
                            uri("/mcp"),
                            uri(mcpMetatronBuilder.MCP_MTRON_SERVER_TID.toString())));
        }
        trace("node: serving %s", address(origin));
        System.out.println(READY + " " + port);
        System.out.flush();
        Thread.currentThread().join();
    }

    /**
     * a node trace line — stdout, which the parent captures per node
     */
    private static void trace(final String format, final Object... args) {
        System.out.printf("[node] " + format + "%n", args);
        System.out.flush();
    }

    private record Forked(Process process, Path log, Network owner) {}
}
