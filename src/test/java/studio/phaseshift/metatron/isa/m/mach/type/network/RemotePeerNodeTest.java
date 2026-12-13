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

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Rec;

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

    /**
     * The parent dies after the node is serving: the node exits through the watch (its line in the log, exit 0), and
     * its port with it.
     */
    @Test
    public void testANodeExitsWithItsParent() throws Exception {
        final Process parent = new ProcessBuilder("sleep", "300").start();
        final fURI authority = f("").scheme(WS).host("localhost").port(generatePort()).extend(f("/reaped"));
        final Path log = Files.createTempFile("metatron-node-reap-", ".log");
        final Process node = RemotePeerNode.fork(authority, log, null, Rec.rec_noobj(), parent.pid());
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
        final Process node = RemotePeerNode.fork(authority, log, null, Rec.rec_noobj(), parent.pid());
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
