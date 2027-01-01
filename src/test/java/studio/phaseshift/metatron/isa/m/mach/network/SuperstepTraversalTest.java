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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static studio.phaseshift.metatron.Tokens.CODE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.HASH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.PARTITION_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.REPEAT_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.cat.catInstSet.CAT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A SUPERSTEP RETURNS EVERY VERTEX'S COUNT, WHEREVER ITS DEAL SENDS THE VERTEX (ring-theoretic-distributed-computing,
 * "A walk over a graph" and "A tree of supersteps"). Five passes of both() from every vertex of the modern graph end at
 * each vertex as often as A^5·1 says for the graph's undirected adjacency A: 99 times at marko, lop and josh, 41 at
 * vadas, ripple and peter, 420 in all. law_bsp deals each pass's frontier over the connected peers by hash, each vertex's
 * written form scored against each peer's uri, so where a vertex is received is a fact of the peers' ports. The two
 * peers here hold the whole graph, as the article's do, and their ports are drawn until the deal leaves a vertex alone
 * in a lane.
 * <p>
 * A vertex dealt alone arrives counted from the third pass on ({3}vadas), and the cut that receives it gathers it as a
 * bag of one, from which it starts the program it was sent. Resolving that start cloned the bag, and the clone gave the
 * vertex the bag's vid, which a gathered bag lacks
 * ({@link studio.phaseshift.metatron.isa.m.type.impl.MObjs#clone(Object, fURI, fURI)}). With no address, both()
 * traversed nothing from the vertex, and no fail said so: at ports 33861 and 46393, those of the 748cf2064 render, the
 * deal sent vadas alone, and the traversal returned 364 at either budget, {76}marko, {34}vadas, {89}lop, {89}josh,
 * {38}ripple and {38}peter, marko short of vadas's traversals from the third pass on. Each row checks all six counts,
 * as a total would hide a redistribution between vertices.
 */
public class SuperstepTraversalTest extends AbstractMetatronTest {

    /**
     * the modern graph at g:, read where it is held, as the article mounts it on every machine (each peer's without the
     * typeq this machine's declares)
     */
    private static final String GRAPH = "grphspace::[pattern => g:#, q => [incrq::[=>],subq::[=>]%s], schema => [location => /tp3/modern], "
            + "config => [dataset => <org.apache.tinkerpop.gremlin.LoadGraphWith.GraphData.MODERN>, "
            + "<gremlin.graph> => <org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph>], route => [g: => <>]]@<%s>";
    /**
     * the address the graph is mounted at here, removed when the class ends
     */
    private static final fURI GRAPH_SPACE = f("::mem/space/grph/superstep");
    /**
     * the modern schema is a module read through fs:, which neither a test machine nor a forked peer mounts
     */
    private static final String FS = "fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@%s";
    /**
     * each peer's boot: the instruction sets the article's peer boot imports and the whole graph, with no peer looked
     * for on the LAN
     */
    private static final String PEER_BOOT = String.join("\n",
            "import(/m/sys);",
            "import(/m/math,math);",
            "import(/m/web,web);",
            "import(/m/db/grph,grph);",
            FS.formatted("~::mem/space/fs") + ";",
            "import(*<fs:boot/space/grph/modern.instset.mtron>);",
            GRAPH.formatted("", "~::mem/space/grph/g") + ";");
    /**
     * the names this machine calls the two peers by
     */
    private static final List<fURI> NAMES = List.of(f("//0"), f("//1"));
    /**
     * how long a lane may take, its peer's first compile included
     */
    private static final int LANE_TIMEOUT_MS = 60_000;
    private static PeerCluster cluster;
    private int previousTimeout;

    @BeforeAll
    static void startPeers() throws IOException {
        InstSet.importInstSet(MATH_ISA_TID);
        InstSet.importInstSet(CAT_ISA_TID);
        InstSet.importInstSet(GRPH_ISA_TID);
        ObjmtronSerializer.eval(FS.formatted("::mem/space/fs"));
        InstSet.importInstSet(f("fs:boot/space/grph/modern.instset.mtron"));
        ObjmtronSerializer.eval(GRAPH.formatted(",typeq::[=>]", GRAPH_SPACE));
        // the boot default: every type check on except code_resolve (Marko, 2026-11-18)
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, Typer.defaultsOn(flag)));
        final Path boot = Files.createTempDirectory("superstep").resolve("peer.boot.mtron");
        Files.writeString(boot, PEER_BOOT);
        // each peer is connected to the other, so the part a budget of two sends a peer is planned again over the other peer
        cluster = PeerCluster.build(2).wsServers(lonePorts()).bootAll(boot.toString())
                .prefixes(NAMES.toArray(fURI[]::new)).interconnect().create();
    }

    @AfterAll
    static void stopPeers() {
        if (null != cluster)
            cluster.close();
        NAMES.forEach(name -> Machine.current().network().unregisterPrefix(name));
        Machine.current().memory().removeSpace(GRAPH_SPACE);
        Machine.current().memory().removeSpace(f("::mem/space/fs"));
    }

    @BeforeEach
    void allowColdPeers() {
        this.previousTimeout = Machine.current().processor().tracer().futureTimeoutMillis();
        Machine.current().processor().tracer().futureTimeoutMillis(LANE_TIMEOUT_MS);
    }

    @AfterEach
    void restoreFutureTimeout() {
        Machine.current().processor().tracer().futureTimeoutMillis(this.previousTimeout);
    }

    /**
     * Each row: the article's traversal % the traversals that end at each vertex, A^5·1. The program deals each pass
     * over the two peers, and the deal leaves a vertex alone in a lane, or the row would test nothing.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the superstep: every pass dealt over the two peers, each lane a leaf
            "@g:V/+.repeat?<=A{*}(code=>both(),until=>loop()?>4)>>name        % {{99}'marko',{41}'vadas',{99}'lop',{99}'josh',{41}'ripple',{41}'peter'}",
            // the tree of supersteps: each lane a level of budget more, which its peer plans over the other peer
            "@g:V/+.repeat?<=A{*}&hop=2(code=>both(),until=>loop()?>4)>>name  % {{99}'marko',{41}'vadas',{99}'lop',{99}'josh',{41}'ripple',{41}'peter'}",
    }, delimiter = '%')
    void testEveryVertexKeepsItsCount(final String program, final String counts) {
        final Code planned = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(program.trim())).asCode();
        final Inst repeat = planned.insts().stream().filter(inst -> REPEAT_INST_TID.equals(inst.tid().basePath())).findFirst().orElseThrow();
        final Inst partition = repeat.arg(f(CODE), 1).asCall().insts().getFirst();
        assertEquals(PARTITION_INST_TID, partition.tid().basePath(), "law_bsp deals each pass: " + planned);
        // the deal the partition's own key makes
        final Map<String, List<String>> deal = deal(partition.args().asRec().jvm().keySet().iterator().next());
        assertNotEquals(List.of(), alone(deal), "the deal leaves a vertex alone in a lane: " + deal);
        LOG.info("%s deals %s", program.trim(), deal);
        final Obj traversals = ObjmtronSerializer.parse(program.trim()).apply();
        assertEquals(List.of(), traversals.stream().filter(Obj::isFail).toList(), "no lane fails: " + deal);
        checkEquality(LOG, idem(counts.trim()), Space.Helper.detach(traversals), true);
    }

    /**
     * TWO FREE PORTS WHOSE DEAL LEAVES A VERTEX ALONE IN A LANE, drawn until a pair does: about one pair in five deals one
     * of the six vertices apart from the other five. law_bsp plans a deal only over connected peers, so before the peers
     * start a pair is dealt by the key law_bsp builds over their locations ({@link #key}), and once they are connected
     * the row reads the planned partition's own key.
     */
    private static int[] lonePorts() throws IOException {
        for (int draw = 0; draw < 100; draw++) {
            final int[] ports = {freePort(), freePort()};
            if (ports[0] != ports[1]
                    && !alone(deal(key(List.of(f("ws://localhost:" + ports[0]), f("ws://localhost:" + ports[1]))))).isEmpty())
                return ports;
        }
        throw MTronException.of("no two free ports deal a vertex of the modern graph alone");
    }

    /**
     * the key law_bsp deals a frontier by over {@code locations}, as Bsp builds it: a hash over the peers' uris
     */
    private static Inst key(final List<fURI> locations) {
        return instB(HASH_INST_TID, lst(lst(locations.stream().map(location -> (Obj) uri(location)).toList())));
    }

    private static int freePort() throws IOException {
        try (final ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    /**
     * THE DEAL OF THE SEED'S VERTICES by a partition's key: the address of each vertex under the location the key sends
     * it to, the key applied to the vertex as the partition applies it (PartitionInst).
     */
    private static Map<String, List<String>> deal(final Obj key) {
        return ObjmtronSerializer.parse("@g:V/+").apply().stream().collect(Collectors.groupingBy(
                vertex -> key.apply(vertex).toString(), TreeMap::new,
                Collectors.mapping(vertex -> String.valueOf(vertex.vid()), Collectors.toList())));
    }

    /**
     * the vertices a location is dealt alone
     */
    private static List<String> alone(final Map<String, List<String>> deal) {
        return deal.values().stream().filter(vertices -> 1 == vertices.size()).flatMap(List::stream).toList();
    }
}
