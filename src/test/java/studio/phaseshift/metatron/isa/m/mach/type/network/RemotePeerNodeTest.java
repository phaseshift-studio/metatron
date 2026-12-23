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

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.WS;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * A FORKED NODE LIVES NO LONGER THAN ITS PARENT. {@link RemotePeerNode} reaps its nodes when a frame pops or the machine
 * closes, but a parent that died without reaping (a hard kill, a crash, a rebuild's restart) left its nodes serving
 * their ports and announcing themselves, and the next spawn at those ports collided. A node watches the pid its parent
 * names ({@link RemotePeerNode#PARENT}) and exits with it. A stand-in process plays the parent here, since the test VM cannot
 * die mid-test.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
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
    public void testANodeExitsWithItsParent() throws Exception {
        final Process parent = new ProcessBuilder("sleep", "300").start();
        final fURI authority = f("").scheme(WS).host("localhost").port(generatePort()).extend(f("/reaped"));
        final Path log = Files.createTempFile("metatron-node-reap-", ".log");
        final Process node = RemotePeerNode.fork(authority, log, null, Rec.rec_noobj(), parent.pid(), null);
        try {
            RemotePeerNode.awaitReady(node, log, authority);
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
     * would make {@code move(<//worker>)} dial {@code ws://worker.invalid:8555} and reach no {@code /mtron} endpoint.
     */
    @Test
    public void testASpawnedNameKeepsTheDialRoute() {
        try {
            final var answer = Machine.evaluate("spawn(<ws://worker.invalid:8555/worker>,<//worker>)");
            assertEquals(f("ws://worker.invalid:8555/mtron"), answer.uriValue(),
                         "the spawn answers its dial address");
            assertEquals(f("ws://worker.invalid:8555/mtron"),
                         Machine.read(f("::net/prefix/worker")).uriValue(),
                         "the prefix row keeps the route the node answers on");
        } finally {
            Machine.current().network().unregisterPrefix(f("//worker"));
            RemotePeerNode.cleanup(f("ws://worker.invalid:8555"));
        }
    }
}
