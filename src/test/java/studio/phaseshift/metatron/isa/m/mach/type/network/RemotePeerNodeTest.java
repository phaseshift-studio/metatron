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

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.WS;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.struct.structInstSet.STRUCT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

/**
 * A FORKED NODE LIVES NO LONGER THAN ITS PARENT. {@link RemotePeerNode} reaps its nodes when a frame pops or the machine
 * closes, but a parent that died without reaping (a hard kill, a crash, a rebuild's restart) left its nodes serving
 * their ports and announcing themselves, and the next spawn at those ports collided. A node watches the pid its parent
 * names when spawning it and exits with it. A stand-in process plays the parent here, since the test VM cannot
 * die mid-test.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Isolated("Starts WebSocket peers and changes network routes")
public class RemotePeerNodeTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"false % false", "true % false", "false % true"})
    public void testLocalSpawnBootsTogether(final boolean refuseFirst, final boolean virtualSpread) throws Exception {
        final fURI first = f("ws://localhost").port(generatePort()).extend("first");
        final fURI second = f("ws://localhost").port(generatePort()).extend("second");
        final CountDownLatch booting = new CountDownLatch(2);
        final AtomicBoolean timedOut = new AtomicBoolean();
        final HttpServer gate = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (final var handlers = Executors.newVirtualThreadPerTaskExecutor(); final ServerSocket conflict = new ServerSocket()) {
            gate.setExecutor(handlers);
            gate.createContext("/boot", exchange -> {
                try (exchange) {
                    synchronized (conflict) {
                        if (refuseFirst && !conflict.isBound())
                            conflict.bind(new InetSocketAddress(first.port()));
                    }
                    booting.countDown();
                    try {
                        if (!booting.await(20, TimeUnit.SECONDS))
                            timedOut.set(true);
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    exchange.getResponseHeaders().set("Content-Type", "text/plain");
                    exchange.sendResponseHeaders(200, 1);
                    exchange.getResponseBody().write('1');
                }
            });
            gate.start();
            final Machine frame = Machine.current().push(f("~::parallel_spawn::"));
            try {
                final String boot = "http_client::[host=><http://#>]; *<http://127.0.0.1:" + gate.getAddress().getPort() + "/boot>";
                String firstName = "one";
                String secondName = "two";
                String call = "[//one=><" + first + ">,//two=><" + second + ">].spawn([boot=>'" + boot + "'])";
                if (virtualSpread) {
                    Machine.evaluate("@<~::proc/tracer> >>= [timeout=>[future=>millis::60000.0]]");
                    Machine.evaluate("fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/clstr>]]@~::mem/space/modules");
                    checkCodeParseApply(LOG, "import(<modules:clstr.instset.mtron>,clstr).count()", "1");
                    firstName = Integer.toString(first.port() - 1111);
                    secondName = Integer.toString(second.port() - 1111);
                    call = "[//local=>{" + firstName + "," + secondName + "}].clstr:spread(inst(n=>int::T){ "
                            + "-<[code=>|spawn(<//localhost:${_ + 1111}/${_}>,<//${_}>,'" + boot + "')].as(virtual::T).apply(*n)"
                            + " }).clstr:spread().rng().-<[<//${dom()}>=>rng().await()].sum?rec<=rec{*}()";
                }
                final var result = Machine.evaluate(call);
                assertEquals(0L, booting.getCount(), () -> "both children must reach the boot gate: " + result);
                assertFalse(timedOut.get(), "neither boot can finish until both children have arrived");
                if (refuseFirst) {
                    assertTrue(result.isFail(), result::toString);
                    assertFalse(RemotePeerNode.alive(first));
                    assertFalse(RemotePeerNode.alive(second));
                    assertTrue(Machine.read(f("~::net/prefix/one")).isNoObj());
                    assertTrue(Machine.read(f("~::net/prefix/two")).isNoObj());
                } else {
                    checkEquality(LOG, result, Machine.parse("[//" + firstName + "=><" + RemotePeerNode.address(first)
                            + ">,//" + secondName + "=><" + RemotePeerNode.address(second) + ">]"), true);
                    assertEquals(RemotePeerNode.address(first), Machine.read(f("~::net/prefix/" + firstName)).uriValue());
                    assertEquals(RemotePeerNode.address(second), Machine.read(f("~::net/prefix/" + secondName)).uriValue());
                }
            } finally {
                frame.pop();
            }
            assertFalse(RemotePeerNode.alive(first), "the spawning frame owns the first node");
            assertFalse(RemotePeerNode.alive(second), "the spawning frame owns the second node");
        } finally {
            gate.stop(0);
            RemotePeerNode.cleanup(first.origin());
            RemotePeerNode.cleanup(second.origin());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void testSpawnCancelsSuspendedChildren(final boolean interruptCaller) throws Exception {
        final fURI first = f("ws://localhost").port(generatePort()).extend("first");
        final fURI second = f("ws://localhost").port(generatePort()).extend("second");
        final Machine owner = Machine.current().push(f("~::interrupt_spawn::"));
        final Rec plan = Machine.evaluate("[//one=><" + first + ">,//two=><" + second + ">]").asRec();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final AtomicBoolean interrupted = new AtomicBoolean();
        // Suspend both JVMs before main so the parent can interrupt startup before either reports ready.
        final String boot = "[== | [jvm=>[options=>\"-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0\"]] | ==]\n1";
        final Thread caller = Thread.ofVirtual().start(() -> {
            Machine.current(owner);
            try {
                RemotePeerNode.spawnLocal(plan, str(boot));
            } catch (final RuntimeException e) {
                failure.set(e);
                interrupted.set(Thread.currentThread().isInterrupted());
            }
        });
        try {
            final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            ProcessHandle firstChild;
            ProcessHandle secondChild;
            do {
                firstChild = RemotePeerNode.processHandle(first);
                secondChild = RemotePeerNode.processHandle(second);
                if (firstChild != null && secondChild != null) break;
                Thread.sleep(20);
            } while (caller.isAlive() && System.nanoTime() < deadline);
            assertNotNull(firstChild, "first child JVM should be starting");
            assertNotNull(secondChild, "second child JVM should be starting");
            if (interruptCaller) caller.interrupt();
            else assertTrue(secondChild.destroyForcibly());
            assertTrue(caller.join(java.time.Duration.ofSeconds(15)), "failure must cancel even the first suspended peer");
            assertInstanceOf(MTronException.class, failure.get());
            assertEquals(interruptCaller, interrupted.get(), "the caller retains its interrupt status");
            assertFalse(firstChild.isAlive(), "rollback waits for the first JVM to exit");
            assertFalse(secondChild.isAlive(), "rollback waits for the second JVM to exit");
            assertTrue(Machine.read(f("~::net/prefix/one")).isNoObj());
            assertTrue(Machine.read(f("~::net/prefix/two")).isNoObj());
        } finally {
            caller.interrupt();
            caller.join();
            owner.pop();
        }
    }

    @Test
    public void testNamespaceInLogDoesNotSignalReadiness(@TempDir Path directory) throws Exception {
        final fURI authority = f("ws://localhost:5123/MACH_READY");
        final Path log = Files.writeString(directory.resolve("peer.log"), "starting /MACH_READY 5123\nMACH_READY 5124\n");
        final Process node = new ProcessBuilder("sleep", "2").start();
        try {
            assertTrue(node.isAlive());
            final MTronException failure = assertThrows(MTronException.class, () -> RemotePeerNode.awaitReady(node, log, authority));
            assertTrue(failure.getMessage().contains("exited before it was ready"), failure::getMessage);
        } finally {
            node.destroyForcibly();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void testPeerBootSetsHeap(boolean fileBoot, @TempDir Path directory) throws Exception {
        final Path gcLog = directory.resolve("gc.log");
        final String source = "[== | [jvm=>[options=>\"-Xms32m -Xmx5g -XX:+UseG1GC -Xlog:gc+init=info:file="
                + gcLog + "\"]] | ==]\n1";
        final fURI authority = f("ws://localhost").port(generatePort()).extend("/worker");
        try {
            if (fileBoot) {
                final Path boot = Files.writeString(directory.resolve("peer.boot.mtron"), source);
                RemotePeerNode.spawn(authority, f(boot.toString()), Rec.rec_noobj());
            } else {
                RemotePeerNode.spawnWithBoot(authority, str(source), Rec.rec_noobj());
            }
            assertTrue(Files.readString(gcLog).contains("Heap Max Capacity: 5G"), Files.readString(gcLog));
        } finally {
            RemotePeerNode.cleanup(authority.origin());
        }
    }

    /**
     * The parent dies after the node is serving: the node exits through the watch (its line in the log, exit 0), and
     * its port with it.
     */
    @Test
    public void testANodeExitsWithItsParent(@TempDir final Path directory) throws Exception {
        checkCodeParseApply(LOG, "*::parent", "noobj");
        final Process parent = new ProcessBuilder("sleep", "300").start();
        final fURI authority = f("").scheme(WS).host("localhost").port(generatePort()).extend(f("/reaped"));
        final Path log = Files.createTempFile("metatron-node-reap-", ".log");
        final Path boot = Files.writeString(directory.resolve("parent.boot.mtron"),
                "*::parent.print('machine parent=',_); *::/parent.count().print('data parents=',_); "
                        + "*::parent?docq.println(_)");
        final Process node = RemotePeerNode.fork(authority, log, boot.toString(), Rec.rec_noobj(), parent.pid(), null);
        try {
            RemotePeerNode.awaitReady(node, log, authority);
            final String output = Files.readString(log);
            assertTrue(output.contains("machine parent=" + parent.pid()), output);
            assertTrue(output.contains("data parents=0"), output);
            assertTrue(output.contains("the process id of the JVM that spawned this peer"), output);
            parent.destroy();
            assertTrue(node.waitFor(30, TimeUnit.SECONDS), "the node outlived its parent:\n" + Files.readString(log));
            assertEquals(0, node.exitValue(), "the watch exits cleanly:\n" + Files.readString(log));
            assertTrue(Files.readString(log).contains("node: parent " + parent.pid() + " exited"),
                    "the watch is what ended the node:\n" + Files.readString(log));
        } finally {
            node.destroyForcibly();
            parent.destroyForcibly();
            Files.deleteIfExists(log);
        }
    }

    /**
     * The parent is gone before the node starts: the node exits at once, before it serves (no READY in its log, so
     * nothing ever held its port), and never mistakes the process it was handed to for a parent.
     */
    @Test
    public void testANodeWhoseParentIsGoneExitsAtOnce() throws Exception {
        final Process parent = new ProcessBuilder("true").start();
        parent.waitFor();
        final fURI authority = f("").scheme(WS).host("localhost").port(generatePort()).extend(f("/orphaned"));
        final Path log = Files.createTempFile("metatron-node-orphan-", ".log");
        final Process node = RemotePeerNode.fork(authority, log, null, Rec.rec_noobj(), parent.pid(), null);
        try {
            assertTrue(node.waitFor(30, TimeUnit.SECONDS),
                    "a node whose parent was gone kept running:\n" + Files.readString(log));
            assertEquals(0, node.exitValue(), "the watch exits cleanly:\n" + Files.readString(log));
            assertTrue(Files.readString(log).contains("node: parent " + parent.pid() + " exited"),
                    "the watch is what ended the node:\n" + Files.readString(log));
            assertFalse(Files.readString(log).contains(RemotePeerNode.READY),
                    "the node served before it exited:\n" + Files.readString(log));
        } finally {
            node.destroyForcibly();
            Files.deleteIfExists(log);
        }
    }

    /**
     * A NAME A SPAWN DECLARES KEEPS THE NODE'S DIAL ADDRESS, route included: a prefix row written as the origin alone
     * would make {@code move(<//worker>)} connect {@code ws://worker.invalid:8555} and reach no {@code /mtron} endpoint.
     */
    @Test
    public void testASpawnedNameKeepsTheConnectRoute() {
        try {
            final var answer = Machine.evaluate("spawn(<ws://worker.invalid:8555/worker>,<//worker>)");
            assertEquals(f("ws://worker.invalid:8555/mtron"), answer.uriValue(),
                         "the spawn answers its connect address");
            assertEquals(f("ws://worker.invalid:8555/mtron"),
                         Machine.read(f("::net/prefix/worker")).uriValue(),
                         "the prefix row keeps the route the node answers on");
        } finally {
            Machine.current().network().unregisterPrefix(f("//worker"));
            RemotePeerNode.cleanup(f("ws://worker.invalid:8555"));
        }
    }

    @Test
    void spawnsConsecutivePortsForSparseNames() throws IOException {
        InstSet.importInstSet(WEB_ISA_TID);
        final Machine frame = Machine.current().push(f("~::port_run_test::"));
        try {
            Machine.evaluate("fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/clstr>]]@~::mem/space/modules");
            checkCodeParseApply(LOG, "import(<modules:clstr.instset.mtron>,clstr).count()", "1");
            assertFalse(frame.instset().insts().stream().anyMatch(inst ->
                    "/phaseshift/clstr/inst/clique".equals(inst.tid().pathString())));
            final String plan = ".dedup?int{*}<=int{*}().order().as(rec::T).split().-<[<//${rng()}> => <//localhost:${dom().plus(";
            final String spawn = ")}/${rng()}>].sum?rec<=rec{*}()./m/mach/inst/spawn(";
            final String connect = ".side(split().rng().-<[host=>_].as(ws_client::T).barrier())";
            int root;
            while (true) {
                try (final ServerSocket second = new ServerSocket(0)) {
                    root = second.getLocalPort() - 1;
                    try (final ServerSocket first = new ServerSocket(root)) {
                        assertEquals(root, first.getLocalPort());
                    } catch (final BindException busy) {
                        continue;
                    }
                    final var answer = Machine.evaluate("{35,32}" + plan + root + spawn + "[=>])" + connect);
                    assertTrue(answer.isFail() && answer.toString().contains("port " + (root + 1) + " is unavailable"), answer::toString);
                    assertFalse(RemotePeerNode.alive(f("ws://localhost:" + root)));
                    checkCodeParseApply(LOG, "*~::net/prefix", "[=>]");
                    break;
                }
            }
            checkCodeParseApply(LOG, "{32,35}" + plan + 65535 + spawn + "[=>])", "<ERROR>");
            final var roster = Network.Helper.listed(frame.network());
            // Both boots claim the next port after preflight. Either child can lose that race.
            final String claimNext = "ws_server::[origin=><ws://0.0.0.0:" + (root + 1) + ">,route=>[/hold=>mtron_ws]];";
            final var failedFork = Machine.evaluate("{32,35}" + plan + root + spawn + "[boot=>\"" + claimNext + "\"])");
            assertTrue(failedFork.isFail(), failedFork::toString);
            final String failure = failedFork.toString();
            assertTrue(failure.contains("node ws://localhost:" + root + " ") || failure.contains("node ws://localhost:" + (root + 1) + " "),
                    failedFork::toString);
            assertFalse(RemotePeerNode.alive(f("ws://localhost:" + root)));
            assertFalse(RemotePeerNode.alive(f("ws://localhost:" + (root + 1))));
            assertEquals(roster, Network.Helper.listed(frame.network()));
            checkCodeParseApply(LOG, "*~::net/prefix", "[=>]");

            // Popping the owner must release a batch even when nobody connected its returned listener.
            final Machine child = Machine.current().push(f("~::unconnected::"));
            try {
                checkCodeParseApply(LOG, "[//worker=><//localhost:" + root + "/MACH_READY>]./m/mach/inst/spawn([=>])",
                        "[//worker=><ws://localhost:" + root + "/mtron>]");
                assertTrue(RemotePeerNode.alive(f("ws://localhost:" + root)));
            } finally {
                child.pop();
            }
            assertFalse(RemotePeerNode.alive(f("ws://localhost:" + root)));
            checkCodeParseApply(LOG, "{35,32,35}" + plan + root + spawn + "[boot=>\"memspace::[pattern=>/probe/#]@~::mem/space/probe;\"])" + connect,
                    "[//32=><ws://localhost:" + root + "/mtron>,//35=><ws://localhost:" + (root + 1) + "/mtron>]");
            checkCodeParseApply(LOG, "{32,35}" + plan + root + spawn + "[=>])", "<ERROR>");
            checkCodeParseApply(LOG, "1.cut(//32,plus(1))", "2");
            checkCodeParseApply(LOG, "3.cut(//35,to(/probe/value))", "3");
            checkCodeParseApply(LOG, "*<//35/probe/value>", "3");
            checkCodeParseApply(LOG, "{51,53}.-<[<//${_}> => <//localhost:${_ + 1111}/${_}>].sum?rec<=rec{*}().spawn([reuse=>true])" + connect, "[//51=><ws://localhost:1162/mtron>,//53=><ws://localhost:1164/mtron>]");

        } finally {
            frame.pop();
        }
    }

    @Test
    void harvestsAnOrderedPeerTopology() {
        InstSet.importInstSet(WEB_ISA_TID);
        final Machine frame = Machine.current().push(f("~::ordered_harvest::"));
        try {
            Machine.evaluate("fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/clstr>]]@~::mem/space/modules");
            checkCodeParseApply(LOG, "import(<modules:clstr.instset.mtron>,clstr).count()", "1");
            checkCodeParseApply(LOG, "*clstr:topo/line.isa(inst::T).count()", "1");
            checkCodeParseApply(LOG, "@~::net/prefix >>= +[//outside=>//local]", "[//outside=>//local]");
            final var listeners = Machine.evaluate("[//80000,//70000].clstr:harvest(*clstr:topo/line,*clstr:)");
            assertTrue(listeners.isRec() && !listeners.isFail(), listeners::toString);
            assertEquals(2L, listeners.asRec().jvm().values().stream().distinct().count(), listeners::toString);
            checkCodeParseApply(LOG, "*<//{70000,80000}::instset/prefix/clstr>", "{2}/phaseshift/clstr");
            checkCodeParseApply(LOG, "*<//70000::net/prefix>.rshift(//70000)", "//local");
            checkCodeParseApply(LOG, "*<//70000::net/prefix>.rshift(//outside).count()", "0");
            checkCodeParseApply(LOG, "1.cut(//70000,*::net/peer.>>.count())", "0");
            checkCodeParseApply(LOG, "1.cut(//80000,cut(//70000,plus(1)))", "2");
            assertEquals(listeners, Machine.evaluate("[//70000,//80000].clstr:harvest(*clstr:topo/clique,*clstr:)"));
            checkCodeParseApply(LOG, "1.cut(//70000,cut(//80000,plus(1)))", "2");
            assertEquals(listeners, Machine.evaluate("[//70000,//80000].clstr:harvest()"));
            // the empty graph connects no child to another, yet each child gets clstr and its prefix bindings
            final var apart = Machine.evaluate("[//60000,//50000].clstr:harvest(*clstr:topo/empty,*clstr:)");
            assertTrue(apart.isRec() && !apart.isFail(), apart::toString);
            checkCodeParseApply(LOG, "*<//{50000,60000}::instset/prefix/clstr>", "{2}/phaseshift/clstr");
            checkCodeParseApply(LOG, "*<//50000::net/prefix>.rshift(//50000)", "//local");
            checkCodeParseApply(LOG, "*<//50000::net/prefix>.rshift(//60000).count()", "1");
            checkCodeParseApply(LOG, "1.cut(//50000,*::net/peer.>>.count())", "0");
            checkCodeParseApply(LOG, "1.cut(//60000,*::net/peer.>>.count())", "0");
            checkCodeParseApply(LOG, "{//70000,//80000}.clstr:harvest()", "<ERROR>");
            checkCodeParseApply(LOG, "[,].clstr:harvest()", "<ERROR>");
            checkCodeParseApply(LOG, "[//70000,7].clstr:harvest()", "<ERROR>");
        } finally {
            frame.pop();
        }
    }

    @Test
    void importsAnInstructionSetObjectOnAPeer() {
        InstSet.importInstSet(WEB_ISA_TID);
        final Machine frame = Machine.current().push(f("~::wire_import_test::"));
        try {
            Machine.evaluate("@<~::proc/tracer> >>= [timeout=>[future=>millis::20000.0]]");
            Machine.evaluate("fsspace::[pattern=>netfile:#,q=>[mimeq::[=>]],route=>[netfile:=><lib/phaseshift/clstr>]]@~::mem/space/netfile");
            checkCodeParseApply(LOG, "import(<netfile:clstr.instset.mtron>,clstr).count()", "1");
            try (final PeerCluster peers = PeerCluster.build(1).wsServers().prefixes(f("//1")).create()) {
                checkEquality(LOG, peers.script(1, "*<~::instset/prefix/clstr>"), Machine.parse("noobj"), true);
                checkCodeParseApply(LOG, "*clstr:.move(//1).import(_,clstr)", "noobj");
                checkEquality(LOG, peers.script(1, "*<~::instset/prefix/clstr>"), uri("/phaseshift/clstr"), true);
                checkEquality(LOG, peers.script(1, "*clstr:inst/spread.count()"), Machine.parse("1"), true);
            }
        } finally {
            frame.pop();
        }
    }

    @Test
    void spreadsSpawnThroughTwoGenerations(@TempDir final Path directory) throws IOException, InterruptedException {
        final String module = "fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/clstr>]]@~::mem/space/modules;\n"
                + "import(<modules:clstr.instset.mtron>,clstr);\n";
        final int port;
        try (final java.net.ServerSocket free = new java.net.ServerSocket(0)) {
            port = free.getLocalPort();
        }
        final String origin = "http://localhost:" + port;
        final String client = "http_client::[host=><http://#>];\n";
        final String boot = "[== | [jvm=>[options=>\"-Xms16m -Xmx128m\"]] | ==]\n" + Files.readString(Path.of("boot/peer.boot.mtron")).replace("http://localhost:8777", origin)
                + "\nmemspace::[pattern=>/probe/#]@~::mem/space/probe; 73.to(/probe/booted);\n";
        Files.writeString(directory.resolve("peer.boot.mtron"), boot);
        final Machine frame = Machine.current().push(f("~::spread_test::"));
        try {
            InstSet.importInstSet(WEB_ISA_TID);
            Machine.evaluate(module + client);
            Machine.evaluate("fsspace::[pattern=>profiles:#,q=>[mimeq::[=>]],route=>[profiles:=><" + directory + ">]]@~::mem/space/profiles");
            Machine.evaluate("http_server::[origin=><" + origin + ">,route=>[/peer/boot=><profiles:peer.boot.mtron>,/lib/phaseshift/clstr=>modules:]]");
            Machine.evaluate("@<~::proc/tracer> >>= [timeout=>[future=>millis::120000.0]]");
            final String readBoot = "*<" + origin + "/peer/boot?mimeq=text/plain>";
            final var request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + "/peer/boot?mimeq=text/plain")).build();
            final var response = java.net.http.HttpClient.newHttpClient().send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals(boot, response.body());
            assertEquals(boot, Machine.evaluate(readBoot).strValue());
            checkCodeParseApply(LOG, "*<~::mem/space/probe>", "noobj");
            checkCodeParseApply(LOG, "<//{0,1}//{0,1}>.clstr:spread(|inst(){ spawn(<//localhost/${host()}>,_," + readBoot + ").-<[host=>_].as(ws_client::T).barrier().>>host }).count()", "4");
            checkCodeParseApply(LOG, "*<//{0,1}//{0,1}/probe/booted>", "{4}73");
        } finally {
            frame.pop();
        }
    }

    @Test
    void testSharedMachineStack(@TempDir final Path directory) throws IOException {
        Files.writeString(directory.resolve("peer"), "memspace::[pattern=>/abc]@::mem/space/cluster_test;\n");
        final Machine frame = Machine.current().push(f("~::network_test::"));
        try {
            InstSet.importInstSet(STRUCT_ISA_TID);
            InstSet.importInstSet(f("/m/math"));
            final int futureTimeout = frame.processor().tracer().futureTimeoutMillis();
            Machine.evaluate("@<~::proc/tracer> >>= [timeout=>[future=>millis::" + futureTimeout + ".0]]");
            final var update = Machine.evaluate("@<~::proc/tracer/timeout/future> + second::10.0");
            assertEquals(futureTimeout + 10_000, frame.processor().tracer().futureTimeoutMillis(), update::toString);

            Machine.evaluate("fsspace::[pattern=>netfile:#,q=>[mimeq::[=>]],route=>[netfile:=><lib/phaseshift/clstr>]]@~::mem/space/netfile");
            checkCodeParseApply(LOG, "import(<netfile:clstr.instset.mtron>,clstr).count()", "1");
            checkCodeParseApply(LOG, "*clstr:topology", "noobj");

            final String prefixes = "{//32,//35,//36}";
            final String listeners =
                    "[//32=><ws://localhost:1143/mtron>,//35=><ws://localhost:1146/mtron>,//36=><ws://localhost:1147/mtron>]";
            Machine.evaluate("fsspace::[pattern=>profiles:#,q=>[mimeq::[=>]],route=>[profiles:=><" + directory + ">]]@~::mem/space/profiles");
            checkCodeParseApply(LOG, "{32,35,36}.-<[<//${_}> => <//localhost:${_ + 1111}/${_}>].sum?rec<=rec{*}().spawn(-<[boot=>*<profiles:peer?mimeq=text/plain>,reuse=>true]).side(split().rng().-<[host=>_].as(ws_client::T).barrier())", listeners);
            checkCodeParseApply(LOG, "*<~::net/prefix>", listeners);
            final Network network = frame.network();
            final var localTopology = Machine.parse("[<" + frame.vid() + ">=>" + prefixes + "]");
            assertEquals(localTopology, Machine.Helper.evalAt(frame.parent(), network::topology));
            final var component = Machine.evaluate("*<~::net>").asRec();
            final var method = component.atDirect(uri("topology"));
            assertTrue(method.isAuto() && method.asInst().arg(0).asInst().isJavaFunction(),
                    () -> "Expected an auto lambda in network::T, got " + method);
            final String rendered = ObjmtronUISerializer.blackWhite().write(component);
            assertTrue(rendered.contains("topology=>!λ"), () -> "Expected the rendered topology lambda, got " + rendered);
            assertEquals(localTopology, Machine.evaluate("*<~::net/topology>"));
            assertEquals(localTopology, Machine.Helper.evalAt(frame.parent(),
                    () -> Machine.evaluate("*<" + frame.vid() + "net/topology>")));
            checkCodeParseApply(LOG, "1./m/mach/inst/topology(" + prefixes + ",<::>)", "[//32=>[,],//35=>[,],//36=>[,]]");
            Machine.evaluate("<//{32,35,36}>.clstr:spread(|clstr:prefix())");
            checkCodeParseApply(LOG, "[//32,//35,//36].clstr:topo/clique().clstr:spread(inst(dst=>uri::T){ *::net/prefix.rshift(*dst).-<[host=>_].as(ws_client::T).barrier().>>host }).clstr:spread().dom().dedup().count()", "3");
            final String row32 = listeners.replace("<ws://localhost:1143/mtron>", "//local");
            final String row35 = listeners.replace("<ws://localhost:1146/mtron>", "//local");
            final String row36 = listeners.replace("<ws://localhost:1147/mtron>", "//local");
            final String rows = "{" + String.join(",", row32, row35, row36) + "}";
            checkCodeParseApply(LOG, "*<//32::net/prefix>", row32);
            checkCodeParseApply(LOG, "*<//35::net/prefix>", row35);
            checkCodeParseApply(LOG, "*<//{32,35,36}::net/prefix>", rows);
            checkCodeParseApply(LOG, "*<//+::net/prefix>", rows);

            checkCodeParseApply(LOG, "clstr:inst/cluster({//32,//35},<::a::blue>)", "<ERROR>");
            checkCodeParseApply(LOG, "clstr:inst/cluster({//32,//35},<blue>)", "<ERROR>");
            checkCodeParseApply(LOG, "clstr:inst/cluster(" + prefixes + ",<::a::b::>)", listeners);
            checkCodeParseApply(LOG, "32.to(<//32::a::b::/abc>)", "32");
            checkCodeParseApply(LOG, "35.to(<//35::a::b::/abc>)", "35");
            checkCodeParseApply(LOG, "clstr:inst/cluster(" + prefixes + ",<::a::b::>)", listeners);
            checkCodeParseApply(LOG, "*<//32::a::b::/abc>", "32");
            checkCodeParseApply(LOG, "*<//35::a::b::/abc>", "35");
            checkCodeParseApply(LOG, "0.move(<//32::a::b::>).*<//35::a::b::/abc>", "35");
            checkCodeParseApply(LOG, "0.move(<//35::a::b::>).*<//32::a::b::/abc>", "32");
            checkCodeParseApply(LOG, "*<//+::a::b::/abc>", "{32,35}");

            final String topology = "1./m/mach/inst/topology(" + prefixes + ",<::a::b::>)";
            checkCodeParseApply(LOG, topology, "[//32=>{//35,//36},//35=>{//32,//36},//36=>{//32,//35}]");
            checkCodeParseApply(LOG, "1./m/mach/inst/topology(" + prefixes + ",<::>)", "[//32=>{//35,//36},//35=>{//32,//36},//36=>{//32,//35}]");
            checkCodeParseApply(LOG, "1./m/mach/inst/topology({//32},<::missing::>)", "<ERROR>");

            checkCodeParseApply(LOG, "*<//35::a::b::net/topology>", "[//35=>{//32,//36},//32=>{//35,//36},//36=>{//32,//35}]");
            final String peerDiagram = Machine.evaluate("1.cut(<//35::a::b::>,*~::net/topology.rshift(format))").strValue();
            assertTrue(peerDiagram.contains("[//35]") && peerDiagram.contains("[//32]") && peerDiagram.contains("[//36]"), peerDiagram);
            Machine.evaluate("<//35::a::b::net/peer/ws/localhost/1147/mtron> -> noobj");
            checkCodeParseApply(LOG, "*<//35::a::b::net/topology>", "[//35=>//32,//32=>{//35,//36}]");
            checkCodeParseApply(LOG, topology, "[//32=>{//35,//36},//35=>//32,//36=>{//32,//35}]");

            frame.network().registerPrefix(f("//alias"), f("ws://127.0.0.1:1143/mtron"));
            checkCodeParseApply(LOG, "1./m/mach/inst/topology({//alias,//35},<::a::b::>)", "[//alias=>//35,//35=>//alias]");

            final String shadow = "[//32=><ws://localhost:1147/mtron>]";
            checkCodeParseApply(LOG, shadow + ".cut(<//35::a::b::>,/m/mach/inst/clique(false))", shadow);
            checkCodeParseApply(LOG, topology, "[//32=>{//35,//36},//35=>[,],//36=>{//32,//35}]");
        } finally {
            frame.pop();
        }
    }

    @Test
    void testTopologyWithAnOfflinePeer() throws InterruptedException {
        InstSet.importInstSet(WEB_ISA_TID);
        final Machine owner = Machine.current().push(f("~::offline_topology_test::"));
        final Network network = owner.network();
        try (final PeerCluster cluster = PeerCluster.build(1).wsServers().prefixes(f("//worker")).create()) {
            final fURI service = cluster.node(1).authority().origin();
            final String source = "<" + owner.vid() + ">";
            assertEquals(Machine.parse("[" + source + "=>//worker]"), network.topology());
            final String topology = "1./m/mach/inst/topology({//worker},<::>)";
            checkCodeParseApply(LOG, topology, "[//worker=>[,]]");

            cluster.close(1);
            awaitOffline(network, service);
            assertEquals(Machine.parse("[" + source + "=>[,]]"), network.topology());
            final var result = Machine.evaluate(topology);
            assertTrue(result.isFail() && result.asFail().message().contains("could not read topology of //worker")
                    && result.asFail().message().contains("peer is unavailable"),
                    () -> "Expected a failure naming the unavailable //worker source, got " + result);
        } finally {
            owner.pop();
        }
    }

    private static void awaitOffline(final Network network, final fURI service) throws InterruptedException {
        final long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            final var indexed = network.peerOf(service);
            if (indexed.isRec() && !Network.Helper.online(indexed))
                return;
            Thread.sleep(50);
        }
        fail("Expected the peer at " + service + " to stay indexed while offline");
    }
}
