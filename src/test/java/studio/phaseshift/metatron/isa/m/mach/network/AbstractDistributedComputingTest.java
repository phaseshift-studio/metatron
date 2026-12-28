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
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.rewrite.plan.Hop;
import studio.phaseshift.metatron.algebra.rewrite.plan.Placement;
import studio.phaseshift.metatron.algebra.rewrite.plan.TopologyTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.CompilerSweepTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.math.cat.catInstSet.CAT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * THE PATTERN MENU AS AN EXECUTABLE TABLE — one test method per row of the menu in
 * {@code docs/skills/mtron/references/distributed-computing-mtron.md}, so the reference and the
 * behaviour cannot drift: a row that regresses turns exactly one method red.
 *
 * <p>Every method has the same three-column structure, and the three columns are the three claims a
 * distributed pattern makes:
 *
 * <ol>
 *   <li><b>code</b> — the <em>pre-write motif</em>, the mtron a user writes before any rewrite fires;</li>
 *   <li><b>expectedRewriteForm</b> — the <em>rewrite motif</em>, the layout the plan is expected to emit.
 *       Stated as the master's op sequence ({@code branch().sum()}) rather than
 *       the full chain, because the branch's keys name the forked peers' ports, which no row
 *       could name, and a seed is dealt by hash over those places (Marko, 2026-11-28), so how many lanes a
 *       seed opens and which members each holds is a fact of the run, not of the row: {@code checkCodeRewrite} is called with
 *       {@code checkTIDs=true}, which compares the op sequence and the inst count, not the args. The
 *       shipped <em>lane</em> codes are asserted structurally by the sibling suites
 *       ({@link DistributedRewriteTransportTest}, {@link TreeShardTransportTest},
 *       {@link ParallelFanOutTest}), which read them through {@link Reduction} and
 *       {@link DistributedSweep#layout};</li>
 *   <li><b>expectedResult</b> — the value, which must be identical whether the chain ran sharded or whole
 *       (that equality <em>is</em> Thm 19 for the row's law). A W row's paged fold is the exception: its pages are
 *       the deal's, by Marko's ruling, not by a law ({@link #test_W_a_paged_fold_floats}).</li>
 * </ol>
 *
 * <p>{@code checkCodeRewrite} evaluates three programs and demands one answer: the original, the expected
 * rewrite form, and the actual compilation. So a row proves the layout <em>and</em> that distributing did not
 * change the answer.
 *
 * <h2>the menu (A–X)</h2>
 *
 * <p>{@code ✅} = the lowering is written; an empty box = the law is sound but the lowering is unwritten (the
 * row is present below as a {@code @Disabled} stub naming what it still needs). The law column is the reason
 * the row is sound — distribution is a theorem, not a feature.
 *
 * <table border="1">
 *   <caption>the distributed-computing pattern menu</caption>
 *   <tr><th>row</th><th>pattern</th><th>law</th><th>pre-write motif</th><th></th></tr>
 *   <tr><td>A</td><td>homomorphism shard</td><td>h(a ⊎ b) = h(a) ⊕ h(b)</td><td>{@code {1,2,3,4}.plus(1).count()}</td><td>✅</td></tr>
 *   <tr><td>B</td><td>data-local shard</td><td>from(p) = Σ_a from_a(p)</td><td>{@code *<//{east,west}/n/data>.count()}</td><td>✅</td></tr>
 *   <tr><td>C</td><td>authority push-down</td><td>from · count ↦ native_count</td><td>{@code *<//east/n/data>.count()}</td><td>✅</td></tr>
 *   <tr><td>D</td><td>parallel fan-out</td><td>⟨x⟩(a+b) = ⟨x⟩a + ⟨x⟩b</td><td>any shard (the transport, not a fold)</td><td>✅</td></tr>
 *   <tr><td>E</td><td>tree reduction</td><td>(a+b+c+d)·r = ((a·r+b·r)·C + (c·r+d·r)·C)·C</td><td>{@code {1,…,8}.plus(1).sum?hop=2()}</td><td>✅</td></tr>
 *   <tr><td>F</td><td>ordered fold</td><td>a·(b·c) = (a·b)·c</td><td>an lst-partitioned fold (streams never shard)</td><td></td></tr>
 *   <tr><td>G</td><td>keyed reduce</td><td>combiner(group([k⇒h])) = sum·select([_⇒combiner(h)])</td><td>{@code {1,2,3,4,5,6}.group([mod(3)=>sum()])}</td><td>✅</td></tr>
 *   <tr><td>H</td><td>redundant / hedged shards</td><td>x ⊕ x = x</td><td>a partition shipped to r peers</td><td>✅ ({@code ?split=copy})</td></tr>
 *   <tr><td>I</td><td>span/route interpreter</td><td>plan ↦ layout (infrastructure)</td><td>{@code [c]==[as(cat:path::T)]==[>>law_shard>>result]}</td><td></td></tr>
 *   <tr><td>J</td><td>algebraic aggregates</td><td>mean ↦ ℓ·mean, aℓ = {|a|}mean(a)</td><td>{@code {1,1,1,5}.mean()}</td><td>✅</td></tr>
 *   <tr><td>K</td><td>limit / top-k push-down</td><td>take(k)·⊕ = take(k)·⊕·take(k)</td><td>{@code {...}.order(s)==[_]{k}}</td><td>✅</td></tr>
 *   <tr><td>L</td><td>mergeable sketches</td><td>ĥ(a ⊎ b) = ĥ(a) ⊕ ĥ(b)</td><td>{@code {...}.hll()}</td><td></td></tr>
 *   <tr><td>M</td><td>matrix multiplication</td><td>A·(B+C) = A·B + A·C</td><td>{@code mtrx::[…]}</td><td></td></tr>
 *   <tr><td>N</td><td>iterative / BSP</td><td>x* = x ∨ f(x) ∨ f²(x) ∨ ⋯</td><td>{@code x.repeat?<=A{*}(code=>f)} (law_bsp)</td><td>✅</td></tr>
 *   <tr><td>O</td><td>broadcast constants</td><td>ca·1b = 1a·1b·c1 (Thm 6)</td><td>{@code {...}.plus(B).sum()}</td><td>✅</td></tr>
 *   <tr><td>P</td><td>computed seeds</td><td>[0,n) = ⊎_i index_i</td><td>Monte Carlo — a count + an RNG seed per peer</td><td></td></tr>
 *   <tr><td>Q</td><td>monad migration</td><td>authority(m) — ship the monad, not the value</td><td>a remote read mid-chain</td><td></td></tr>
 *   <tr><td>R</td><td>durable results</td><td>id : partial ↦ address</td><td>{@code to(</usr/job/round/shard>)}</td><td></td></tr>
 *   <tr><td>S</td><td>master participates</td><td>⊕_i a_i·r over {master} ∪ peers</td><td>{@code {1,…,8}.plus(1).sum()}</td><td>✅</td></tr>
 *   <tr><td>T</td><td>reference frame migration</td><td>move(a) … move(b) … (machine groupoid)</td><td>{@code {1,2,3}.plus(5).move(//host::a::).plus(2).sum()}</td><td>✅</td></tr>
 *   <tr><td>U</td><td>profile collation</td><td>p̂(a ⊎ b) = p̂(a) ⊕ p̂(b), ⊕ = keyed union, the figures add or fold</td><td>{@code {1,2,3,4,5}.plus(10).sum().profile()>>format}</td><td>✅</td></tr>
 *   <tr><td>V</td><td>generative run</td><td>a^[m,n] = Σ_k a^k (the unrolls are independent terms)</td><td>{@code start(0).{0,1000}plus(1).sum()}</td><td>✅</td></tr>
 *   <tr><td>W</td><td>embarrassingly parallel</td><td>(a+b)·f = a·f + b·f, f floatable, no cut</td><td>{@code {1,…,8}.plus(1)}</td><td>✅</td></tr>
 *   <tr><td>X</td><td>partition by key (the shuffle)</td><td>partition(p => {k⇒c}) = branch(k⇒filter(p.eq(k))·c)</td><td>{@code {1,…,6}.partition(<//${mod(2).plus(1)}> => {//1 => sum(), //2 => sum()})}</td><td>✅</td></tr>
 * </table>
 *
 * <h2>why this suite needs a real cluster</h2>
 *
 * <p>{@code law_shard}'s guard reads {@code network().peers()} — the <em>connected</em> set, which is reach and
 * therefore never inherited. A test that only pushes a frame, or only writes a roster row, leaves that map
 * empty and the plan declines to the identity; the rewrite then equals the original and a layout assertion
 * would be asserting nothing. So each peer here is a real forked JVM ({@link PeerCluster}) and is connected
 * through its own client, which self-registers into {@code ::net/peer} — the exact trigger the guard reads.
 *
 * <h2>one suite, one protocol per subclass</h2>
 *
 * <p>A peer is a node because its client declares from, to and eval (Marko, 2026-11-22: "any peer::T can have custom
 * implementation of common instructions ... from/to/eval being what is needed for universal computing as a metatron
 * node"), and no row reads anything else: every row below asks the connected set and the answers its lanes return. So the
 * rows live here and each subclass's {@code @BeforeAll} only names how the peers are reached ({@link Protocol}):
 * {@link DistributedComputingWSTest} connects each peer's {@code /mtron} with a {@code ws_client}, and
 * {@link DistributedComputingMcpTest} connects its {@code /mcp} (mcp_mtron, on the same socket) with an
 * {@code mcp_client}. Both endpoints sit on one socket, so a peer's origin is the same either way.
 *
 * <p>The cluster is a small DIAL GRAPH, not a star, because a tree follows it (row E): this machine connects peers 1 and 2,
 * and they connect each other and peer 3, which connects no one. A place handed a lane with budget left re-plans it over the
 * peers IT connected to, so peers 1 and 2 are interior nodes wherever a budget of two or more reaches them, and peer 3 is a leaf
 * whatever it is handed. No peer mounts the category: law_shard is /m's, so a bare peer re-plans what it is handed,
 * and the tree rows prove it. A row that states no budget plans one level (the star), so every lane it ships is a
 * leaf.
 *
 * <p>Type checking is on for this suite, the boot default (every check but code_resolve). A planned branch states what
 * its lanes answer, the contract of the cut or of the run's last instruction once per lane, in generics and never
 * {@code #{*}} (Marko, 2026-11-20), so the master re-derives the fold's type past the branch and the combiner after it
 * binds its own dom.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractDistributedComputingTest extends AbstractMetatronTest {

    /**
     * HOW THE PEERS ARE REACHED — the one thing a subclass decides. Where peer {@code i} is connected, the client rec that
     * makes a peer connect it (data, so building it connects nothing: a peer sent it constructs and connects its own), and the
     * client this machine constructs to connect it.
     */
    protected interface Protocol {

        fURI endpoint(int oneBased);

        Obj clientRec(int oneBased);

        AutoCloseable connect(int oneBased);
    }

    protected static PeerCluster cluster;
    /**
     * the names peers 1 and 2 are called by in this machine's prefix table, while an addressed row runs ({@link #named})
     */
    private static final List<fURI> NAMES = List.of(f("//east"), f("//west"));
    /**
     * the names peers 1 and 2 are called by while a partition row runs: their numbers, so a key template computes a
     * place ({@code <//${_}>} keys 1 to peer 1)
     */
    private static final List<fURI> NUMBERS = List.of(f("//1"), f("//2"));
    private static Protocol protocol;
    private static final List<AutoCloseable> clients = new ArrayList<>();


    /**
     * the placement of every data set the matrix rows read, here and at each peer (the test peer boot)
     */
    private static final String PLACED_BY = "hash(<//{1,2}>)";

    /**
     * Fork the cluster, lay the connect graph over {@code over}, and connect peers 1 and 2 from here: the whole of a
     * subclass's {@code @BeforeAll}.
     */
    protected static void startPeers(final Protocol over, final PeerCluster.Builder builder) throws Exception {
        protocol = over;
        // this machine's own data, a home term of an addressed read (B), written by the source compiler before the
        // category's compiler, which takes no source, replaces it
        Machine.evaluate("{7,8}.to?<=int{*}(/n/data)");
        // the boot default: every type check on except code_resolve (Marko, 2026-11-18)
        // law_shard is /m's (Marko, 2026-11-24), but the rows' path::T ([as(cat:path::T)]) is catInstSet's, which
        // the standard test boot does not mount (BootLoader.load mounts only /m, /sys, /m/mach). Import its parent
        // (/m/math) first, then it.
        InstSet.importInstSet(MATH_ISA_TID);
        InstSet.importInstSet(CAT_ISA_TID);
        // Machine.current().compiler(CatTheoryCompiler.single());
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, Typer.defaultsOn(flag)));
        // no peer mounts the category: law_shard is /m's, so a lane with budget left is re-planned wherever it is received. Each
        // peer holds data of its own at /n/data, {i,10i,100i}, which the addressed rows (B, C) read where it lives, and
        // {i,10i} at /n/kv/i, which a co-located partition's lanes read where their keys live
        cluster = builder.bootAll("src/test/resources/boot/space/grph/peer.boot.mtron").create();
        // Peers 1 and 2 each connect the other and peer 3. Peer 3 is a leaf at every hop budget.
        for (int source = 1; source <= 2; source++)
            for (int target = 1; target <= 3; target++)
                if (source != target)
                    checkEquality(STATIC_LOG, jnt(1), cluster.node(source).eval(start_(protocol.clientRec(target)).count_()), true);
        for (int i = 1; i <= 3; i++) {
            cluster.node(i).script("{" + i + "," + (10 * i) + "," + (100 * i) + "}.to?<=int{*}(/n/data)");
            cluster.node(i).script("{" + i + "," + (10 * i) + "}.to?<=int{*}(/n/kv/" + i + ")");
            // the checkout at fs:, as a server mounts it, so a tail that is received here reads a .mtron bag file (T). The
            // line is parsed on this machine (RemotePeerNode.script), which mounts it here too: stopPeers removes it
            cluster.node(i).script("fsspace::[pattern=>fs:#,route=>[fs:=><.>]]@::mem/space/fs");
        }
        // THE ROOT: this machine connects peers 1 and 2, the two lanes every row is written for; peer 3 it reaches only
        // through them
        for (int i = 1; i <= 2; i++)
            clients.add(protocol.connect(i));
        STATIC_LOG.warn("clients: %s", clients);
        // EACH PLACE NAMES EVERY PLACE as this machine names it (//1, //2): itself, so a placed read of a whole keeps
        // the share its route places there (Space.Helper.share), though every peer holds all of the graph, and the
        // other, so a write a place routes reaches the place its route names (the shuffle between places)
        final String places = "[" + NUMBERS.get(0) + " => <" + protocol.endpoint(1) + ">, " + NUMBERS.get(1) + " => <" + protocol.endpoint(2) + ">]";
        for (int i = 1; i <= 2; i++)
            cluster.node(i).script("::net/prefix -> " + places);
        // THE MATRIX ROWS' DATA (M): this machine mounts the spaces the peers boot with, each placed by PLACED_BY, and
        // routes them as the peers do (it holds none of the data itself). The graph traversal rings article's g is written
        // here once, each row going whole to the place its key's name hashes to: josh's to peer 1, marko's and peter's
        // to peer 2, so marko's traversals through josh cross places. de is its edges as a stream held here; dg, nd and n1
        // are aliases of the routed graph, of this machine's data and of an addressed read, and dv a name bound to a
        // value; ; leaves the traversals through josh at josh's place, peer 1's /n/w2; and /n/g holds the article's blocks
        // written by hand, marko's row at peer 1 and josh's and peter's at peer 2. The graph instruction set is mounted
        // here for the steps a graph row writes (out(), outE()), as the peers mount it
        InstSet.importInstSet(GRPH_ISA_TID);
        memSpace.of(new MRec(mutableMap(uri(PATTERN), uri(f("/d/#")), uri(ROUTE), rec(uri(f("/d/+")), Machine.parse("hash(<//{1,2}/d/+>)"))),
                             MEM_SPACE_TID, f("::mem/space/d")), f("::mem/space/d"));
        memSpace.of(new MRec(mutableMap(uri(PATTERN), uri(f("g:#")), uri(ROUTE), rec(uri(f("g:+")), Machine.parse(PLACED_BY))),
                             MEM_SPACE_TID, f("::mem/space/g")), f("::mem/space/g"));
        memSpace.of(new MRec(mutableMap(uri(PATTERN), uri(f("/i/#")), uri(ROUTE), rec(uri(f("/i/+")), Machine.parse("hash(<//{1,2}/i/+>)"))),
                             MEM_SPACE_TID, f("::mem/space/i")), f("::mem/space/i"));
        memSpace.of(new MRec(mutableMap(uri(PATTERN), uri(f("/q/#")), uri(ROUTE), rec(uri(f("/q/+")), Machine.parse("hash([{100}<//1/q/+>,<//2/q/+>])"))),
                             MEM_SPACE_TID, f("::mem/space/q")), f("::mem/space/q"));
        named(NUMBERS, () -> Stream.of(
                        "[marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop].to(</d/g>)",
                        // h holds marko's row alone, so its part at peer 1 is empty
                        "[marko=>{josh=>lop}].to(</d/h>)",
                        "{[marko=>lop],[marko=>vadas],[marko=>josh],[josh=>lop],[josh=>ripple],[peter=>lop]}.to?rec{*}<=rec{*}(de)",
                        "dg -> |!*/d/g",
                        "nd -> |!*/n/data",
                        "n1 -> |!*//1/n/data",
                        "dv -> 5",
                        "*/d/g.sum() * */d/g.to(/n/w2);",
                        "1.branch(//1 => start([marko=>{lop,josh,vadas}]).to(/n/g))",
                        "1.branch(//2 => start([josh=>{lop,ripple},peter=>lop]).to(/n/g))",
                        // THE POWERS OF A CYCLIC GRAPH (M): g and ripple => marko, placed by row as g is, and cl the same
                        // graph as a value held here; each step multiplies the places' rows of the last power by c, capped
                        // with ;, so every place writes its own rows of the next power and nothing comes home
                        "[marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop,ripple=>marko].to(</d/c>)",
                        "cl -> [marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop,ripple=>marko]",
                        // c again at /q, dealt by a hash that weighs //1 a hundred times //2: the same places as /i's, at
                        // other weights, so a vertex's row and its inbox entry part ways
                        "[marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop,ripple=>marko].to(</q/c>)",
                        "*/d/c * */d/c.to(/d/c2);",
                        "*/d/c2 * */d/c.to(/d/c3);",
                        "*/d/c3 * */d/c.to(/d/c4);",
                        // THE SHUFFLE BETWEEN PLACES, IN THE CONVERSE: c's traversals reversed, keyed by their ends, written
                        // below their ends' inboxes; then each step is the plain product of the rows' converse with the
                        // inbox, capped with ;, which the planner runs where the rows are: each place joins the converse
                        // of its own rows with its own part of the inbox and writes the longer traversals below their new
                        // ends and the vertices that sent them, a merge, place to place
                        "*/d/c.conv().to(</i/w1/>)",
                        "*/d/c.conv() * */i/w1.to(</i/w2/>);",
                        "*/d/c.conv() * */i/w2.to(</i/w3/>);")
                .forEach(source -> {
                    // The next power reads both peers' writes from this one. Give cold peers time to finish and
                    // stop at the failed seed, including a failure returned alongside another lane's answer.
                    final long deadlineMillis = System.currentTimeMillis() + 30_000L;
                    final Obj result = ScopedValue.where(Tracer.Helper.DEADLINE, deadlineMillis)
                            .call(() -> Machine.evaluate(Machine.parse(source).asCode()));
                    assertEquals(List.of(), result.stream().filter(Obj::isFail).toList(), source);
                }));
    }

    @AfterAll
    static void stopPeers() {
        Machine.write(f("/n/data"), noobj());
        Stream.of("::mem/space/d", "::mem/space/g", "::mem/space/i", "::mem/space/q", "::mem/space/fs").forEach(space -> Machine.current().memory().removeSpace(f(space)));
        for (final AutoCloseable client : clients)
            try {
                client.close();
            } catch (final Exception ignored) {
                // a peer already down just means the client has nothing left to hang up
            }
        clients.clear();
        if (null != cluster)
            cluster.close();
    }


    /**
     * THE TREE AS ITS PLACES PLAN IT, traversed off the topology {@code explain()} answers. A fan is a segment of lanes
     * (Topology reads it so: its first part is a rec), each lane a place at this depth, and a lane its place re-plans
     * carries that place's own flow, so the whole tree comes back without running. Counts each level's places into
     * {@code levels}, and answers the leaves: the lanes no place re-plans.
     */
    private static long planned(final Obj flow, final int depth, final List<Long> levels) {
        long leaves = 0L;
        for (final Obj segment : flow.asLst().<Obj>elements().toList()) {
            final List<Obj> parts = segment.asLst().<Obj>elements().toList();
            if (parts.isEmpty() || !parts.getFirst().isRec())
                continue;
            for (final Obj lane : parts) {
                if (levels.size() == depth)
                    levels.add(0L);
                levels.set(depth, levels.get(depth) + 1L);
                final Obj theirs = lane.asRec().at(uri(TOPOLOGY)).orElse(rec0()).at(uri(FLOW));
                leaves += theirs.isNoObj() ? 1L : planned(theirs, depth + 1, levels);
            }
        }
        return leaves;
    }

    // ================================================================================================
    // A — homomorphism shard. The combiner is COMPUTED, never declared: sum/prod are self-combining,
    // count recombines through sum (count ≡ map(1)·sum), and a fold that is not commutative (str sum)
    // correctly does NOT shard. mean recombines through itself after a lift (J).
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            // the canonical row: the seed bulk factors, the floatable run replicates, the fold recombines at home
            "{1,2,3,4,5,6}.plus(1).sum()       % branch().sum() % 27",
            // count is DERIVED -- its combiner is sum, so the master's last op is sum, not count
            "{1,2,3,4}.plus(1).count()         % branch().sum() % 4",
            // prod is self-combining: the master re-applies prod
            "{1,2,3,4}.plus(1).prod()          % branch().prod() % 120",
            // sup and inf are a join and a meet, self-combining too: each lane folds its share and home folds the partials
            "{3,1,4,1,5,9,2,6}.sup()           % branch().sup()               % 9",
            "{3,1,4,1,5,9,2,6}.plus(1).inf()   % branch().inf() % 2",
            // a projection blind to the point coefficient ships with the fold; one that reads the point coefficient keeps it home, past the run that ships
            "{3,1,4,1,5,9,2,6}.sup(neg())      % branch().sup()               % 1",
            "{11,21,31,12}.mod(10).sup(cc())   % branch().sup()               % 1",
            // a filter handed an effect does not float, so it stays home and only the fold ships over its bag, which a
            // partition deals by hash
            "{1,2,3,4,5,6}.is(print(_).gt(2)).sum()  % start().is().partition().sum() % 18",
    }, delimiter = '%')
    void test_A_homomorphism_shard(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    /**
     * THE NAMES A ROW WRITES PEERS 1 AND 2 BY, bound around the row and unbound after it: an addressed row's owners
     * ({@link #NAMES}, {@code //east} and {@code //west}, every name {@code //+} sums) or a partition row's places
     * ({@link #NUMBERS}), and a row whose literal is dealt: a literal is hashed over the places' names, the same on
     * every run, where over their authorities a port changed with each peer started, and a row expecting a member in
     * each lane failed on and off (Shard). No other row binds them: a name is how a profile and a topology name a
     * place, and the rows that assert those names expect this machine to name its peers nothing.
     */
    private static void named(final List<fURI> names, final Runnable row) {
        for (int i = 1; i <= 2; i++)
            Machine.current().network().registerPrefix(names.get(i - 1), protocol.endpoint(i));
        try {
            row.run();
        } finally {
            names.forEach(name -> Machine.current().network().unregisterPrefix(name));
        }
    }

    // ================================================================================================
    // ROUTES — a route reads where it is received (docs/design/furi-location-data.md §4, rulings 6 and 7). Each hop is named by
    // the host before it: this machine names peers 1 and 2 //east and //west, while each peer names them //1 and //2,
    // so //east//2 is peer 2 as peer 1 names it, a name this machine does not know. A crossroads folds where the uri is
    // read, and the row answers what the place its normal form names holds. Peer i holds {i,10i,100i} at /n/data.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // a hop is named by the host before it: //2 is a name at the peers, never here
            "*//east//2/n/data.sum()                                % 222",
            "*//east//1/n/data.sum()                                % 111",
            "*//east//2//1/n/data.sum()                             % 111",
            "*//2/n/data.sum()                                      % <ERROR>",
            // the crossroads: a no-op on the dimension the uri is on, a jump on one it passed, the rest riding along
            "*<//east//.//2/n/data>.sum()                           % 222",
            "*<//east/n/data//.//2>.sum()                           % 222",
            "*<//east//2/n/data//.//..>.sum()                       % 111",
            "*<//east/n/data//.//..//west>.sum()                    % 222",
            "*<//east//2/n/data//.//..//..//west>.sum()             % 222",
            "*<//east/n/kv/1//./n/data>.sum()                       % 111",
            "*<//east//2/n/kv/2::./n/data>.sum()                    % 222",
            // a sum of routes, and a sum of hops past a route's first host
            "*<{//east//2/n/data,//west/n/data}>.sum()              % 444",
            "*//east//{1,2}/n/data.sum()                            % 333",
            // a write through a route, or through a crossroads, is received where a read of its place finds it
            "5.to(<//east//2/n/routed>).map(*//west/n/routed)       % 5",
            "6.to(<//east/n/crossed//.//2>).map(*//west/n/crossed)  % 6",
    })
    void test_routes_read_where_they_are_written(final String code, final String expected) {
        named(NAMES, () -> checkCodeParseApply(LOG, code, expected));
    }

    // ================================================================================================
    // B — data-local shard: from(p) = Σ_a from_a(p). An address that names machines -- a sum of names
    // (//{1,2}), every name (//+), a root branch of terms -- is read where each part lives: one lane per owner
    // reads its own part, the run and the fold ship with it, and home recombines the partials through the
    // computed combiner. C is B with one owner. Peer i holds {i,10i,100i} at /n/data, and this machine {7,8}.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            "*//{east,west}/n/data.count()      % branch(from(</n/data>).count(),from(</n/data>).count()).sum()     % 6",
            "*//+/n/data.count()                % branch(from(</n/data>).count(),from(</n/data>).count()).sum()     % 6",
            "*//{east,west}/n/data.order()      % branch(from(</n/data>).order(),from(</n/data>).order()).kmerge()  % [1,2,10,20,100,200]",
            // a term with no host is this machine's own, a lane at distance zero
            "*<{/n/data,//east/n/data}>.count() % branch(from(</n/data>).count(),from(</n/data>).count()).sum()     % 5",
            // a layout the program writes is kept as written, and the plan starts again around it (Marko, 2026-12-19):
            // the read before it is still dealt, and so is an addressed read after it, which takes the merge as its input
            "*//{east,west}/n/data.count().branch(//east => _, //west => _).sum() % branch(from(</n/data>).count(),from(</n/data>).count()).sum().branch().sum() % 12",
            "1.branch(//east => _).from(<//{east,west}/n/data>).count()           % start().branch().branch(from(</n/data>).count(),from(</n/data>).count()).sum() % 6",
    }, delimiter = '%')
    void test_B_data_local_shard(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NAMES, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * C -- authority push-down: from·count ↦ native_count. B with one owner: the chain the address reads runs where
     * the data lives, and one partial comes home.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*//east/n/data.count()             % branch(from(</n/data>).count()).sum()      % 3",
            "*//west/n/data.order()             % branch(from(</n/data>).order()).kmerge()   % [2,20,200]",
    }, delimiter = '%')
    void test_C_authority_push_down(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NAMES, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * AN ADDRESSED READ TAKES AN INPUT AND IGNORES IT, planned or not: a code it heads may be a branch member applied to
     * one. Its planned branch refused the input as an initial form does, so {@code 1.branch(*<//east/p>.count())}
     * failed where the plain read answered.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.branch(*//east/n/data.count())                               % 3",
            "1.branch(*//east/n/data.count(),*//west/n/data.count()).sum()  % 6",
    }, delimiter = '%')
    void test_C_an_addressed_read_takes_an_input(final String code, final String expected) {
        named(NAMES, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * WHAT AN ADDRESSED READ KEEPS HOME, and the answer it gives there all the same.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // a budget of zero plans nothing, and the sum is read term by term
            "*//{east,west}/n/data.count?hop=0()                % from(<//{east,west}/n/data>).count()             % 6",
            // an effect between the read and the fold keeps the read home: the fold ships over the bag it hands on, which
            // a partition deals by hash
            "*//{east,west}/n/data.is(print(_).gt(5)).count()   % from(<//{east,west}/n/data>).is().partition().sum() % 4",
            // a read is untyped here, and mean's lift is declared at int and real: no lift, no lanes
            "*//{east,west}/n/data.mean()                       % from(<//{east,west}/n/data>).mean()              % 55.5",
    }, delimiter = '%')
    void test_B_what_an_addressed_read_keeps_home(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NAMES, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * AN OWNER NO PEER ANSWERS FAILS THE READ: its part lives at no other place, so no lane is dropped and no part is
     * dealt elsewhere, and the read refuses by the address it named.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*//{east,nobody}/n/data.count()   % <ERROR>",
            "*//nobody/n/data.count()          % <ERROR>",
    }, delimiter = '%')
    void test_B_an_owner_no_peer_answers_fails(final String code, final String expected) {
        named(NAMES, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * B BY KEY — CO-LOCATION: a partition routes each key to the place that holds its data, and the lane reads the key
     * there, so the code moves to the data as an addressed read's does, the key naming its owner where an address names
     * it (X, below, is the partition itself). Peer i holds {i,10i} at /n/kv/i, and these rows name peers 1 and 2 by
     * number ({@link #NUMBERS}), so {@code <//${_}>} keys i to peer i.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // key i is routed to peer i, where its data is read ...
            "{1,2}.partition(<//${_}> => {//1 => *</n/kv/${_}>.sum(), //2 => *</n/kv/${_}>.sum()})                     % {11,22}",
            // ... bucketed, each place reading every key it was sent, the partials folded at home ...
            "{1,2}.partition?<=int{*}(<//${_}> => {//1 => *</n/kv/${_}>.sum(), //2 => *</n/kv/${_}>.sum()}).sum()      % 33",
            // ... and a key routed to a place that does not hold it reads nothing there
            "{1,2}.partition(<//${mod(2).plus(1)}> => {//1 => *</n/kv/${_}>.sum(), //2 => *</n/kv/${_}>.sum()})        % {0,0}",
    }, delimiter = '%')
    void test_B_a_partition_co_locates_each_key_with_its_data(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * C BY KEY: B with one owner. Every key lives at peer 1, so the one lane's fold runs where the data lives, and a
     * bulked key keeps its count across the cut.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1}.partition(<//${_}> => {//1 => *</n/kv/${_}>.count()})                % 2",
            // a barrier by default, the place counts every read ...
            "{{3}1}.partition(<//${_}> => {//1 => *</n/kv/${_}>.count()})             % 6",
            // ... and one obj at a time, a lazy barrier, each of the three copies counts its own read
            "{{3}1}.partition?<=int{?}(<//${_}> => {//1 => *</n/kv/${_}>.count()})    % {3}2",
    }, delimiter = '%')
    void test_C_a_partition_of_one_place_folds_where_its_keys_live(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    // ================================================================================================
    // D — parallel fan-out. Not a fold: it is the transport every shard rides. Every keyed lane of the
    // branch is a virtual::T, submitted before any is awaited, so the master pays max RTT rather than Σ RTT,
    // and the branch awaits each lane through its rhs. The observable is therefore the SAME emitted structure
    // as A: the concurrency is the branch's own, not a second layout.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.plus(1).sum()                 % branch().sum()                                                                    % 27",
            "{1,2,3,4,5,6}.is(gt(2)).sum()               % branch().sum()                     % 18",
            "{1,2,3,4,5,6}.is(gt(2)).sum().mult(2)       % branch().sum().mult(2)             % 36",
            "{1,2,3,4,5,6}.is(gt(2)).is(lt(6)).sum()     % branch(start().is(gt(2)).is(lt(6)).sum(),start().is(gt(2)).is(lt(6)).sum()).sum() % 12",
            // a step into a field is pure, so it floats: each lane runs it on its part, and home folds what they return
            "{[a=>1],[a=>2],[a=>3],[a=>4]}.rshift(a).sum()  % branch(start().rshift(),start().rshift()).sum()  % 10",
    }, delimiter = '%')
    void test_D_parallel_fan_out(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    // ================================================================================================
    // E — tree reduction. ?hop is a TREE structure: the height (how many times a rule may re-plan what it
    // produced) and, as a leading coefficient, the arity (children per node). The form is RESTATED at
    // each level ({2}3 ⇒ {2}2 ⇒ {2}1 ⇒ 0) on the lane's HEAD, never its fold. THE DIAL GRAPH IS THE TREE: a
    // place handed a lane with budget left re-plans it over the peers IT connected, so a peer that mounts no
    // category or connects no one is a leaf whatever budget it carries. Peers 1 and 2 connect each other and peer 3
    // (startPeers), so they are the interior nodes and peer 3 a leaf. The master's op sequence is the same at
    // every height, so a row reads the tree where it shows: the budget every lane of the root states, and the
    // tree as its places plan it, which explain()'s topology carries whole (each place explains a lane it
    // re-plans), without running: a profile() nests the same tree, but it runs every level six times. Each row:
    // the chain % the master's op sequence % the budget each root lane states (none when nothing ships) % the
    // value, sharded or whole % the planned tree: its depth, its leaves, the places per level (none when nothing
    // ships).
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            // height 1 is the star, today's default stated: every lane is a leaf
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=1()                    % branch().sum()                % 0     % 44  % [depth=>1,leaf=>2,level=>[2]]",
            // height 2: peers 1 and 2 each re-plan their four over the two they connected, so four leaves of two
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=2()                    % branch().sum()                % 1     % 44  % [depth=>2,leaf=>4,level=>[2,4]]",
            // a stated arity rides the restated form; two children is every node's out-degree here, so the tree is the same
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop={2}2()                 % branch().sum()                % {2}1  % 44  % [depth=>2,leaf=>4,level=>[2,4]]",
            // an arity of one is the chain: the root ships all eight to one peer, which ships them to one of its own
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=[2,1]()                % branch().sum()                % [1,1] % 44  % [depth=>2,leaf=>1,level=>[1,1]]",
            // height 3: a lane that is received at peer 1 or 2 re-plans once more, and one that is received at peer 3 is a leaf of two.
            // Each connection between peers 1 and 2 carries an interior lane and then the leaf the other's lane waits for,
            // which a peer answers only because it evaluates each program on a thread of its own (wsServer)
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=3()                    % branch().sum()                % 2     % 44  % [depth=>3,leaf=>6,level=>[2,4,4]]",
            // the members bound the depth too: a lane of one member has nothing to deal, so a fourth level never forms
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=4()                    % branch().sum()                % 3     % 44  % [depth=>3,leaf=>6,level=>[2,4,4]]",
            // a budget on the head governs the run, and the earliest statement wins over a later one, either way round
            "start?hop=2({1,2,3,4,5,6,7,8}).plus(1).sum()             % branch().sum()                % 1     % 44  % [depth=>2,leaf=>4,level=>[2,4]]",
            "start?hop=2({1,2,3,4,5,6,7,8}).plus(1).sum?hop=1()       % branch().sum()                % 1     % 44  % [depth=>2,leaf=>4,level=>[2,4]]",
            "start?hop=1({1,2,3,4,5,6,7,8}).plus(1).sum?hop=2()       % branch().sum()                % 0     % 44  % [depth=>1,leaf=>2,level=>[2]]",
            // the deprecated written form plans the same tree and the lanes state the singular key; at one position ?hop wins
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hops=2()                   % branch().sum()                % 1     % 44  % [depth=>2,leaf=>4,level=>[2,4]]",
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=1&hops=2()             % branch().sum()                % 0     % 44  % [depth=>1,leaf=>2,level=>[2]]",
            // every combiner recombines at every interior node: count's through sum, order's through kmerge
            "{1,2,3,4,5,6,7,8}.plus(1).count?hop=2()                  % branch().sum()                % 1     % 8   % [depth=>2,leaf=>4,level=>[2,4]]",
            "{8,7,6,5,4,3,2,1}.plus(1).order?hop=2()                  % branch().kmerge()             % 1     % [2,3,4,5,6,7,8,9] % [depth=>2,leaf=>4,level=>[2,4]]",
            // the run's own index set recurses: each interior node splits its share of the unrolls again, by work
            "start(0).{0,7}plus(1).sum?hop=2()                        % branch().sum()                % 1     % 28  % [depth=>2,leaf=>4,level=>[2,4]]",
            // a run after a cut keeps the budget the run before it resolved: both branches' lanes state it. explain() asks
            // only a lane that starts from its own part, so the second fan, dealt the fold's answer when it runs, plans as
            // two leaves beside the first fan's subtrees
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=2().{0,3}plus(1).sum() % branch().sum().branch().sum() % 1     % 182 % [depth=>2,leaf=>6,level=>[4,4]]",
            // height 0 is the point, and so is an arity of zero at any height, in either written form: nothing ships
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=0()                    % start().plus().sum()          %       % 44  %",
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop={0}2()                 % start().plus().sum()          %       % 44  %",
            "{1,2,3,4,5,6,7,8}.plus(1).sum?hop=[2,0]()                % start().plus().sum()          %       % 44  %",
    }, delimiter = '%')
    void test_E_tree_reduction(final String code, final String expectedRewriteForm, final String budget,
                               final String expectedResult, final String expectedTree) {
        // COLUMNS 2 AND 4 -- THE LAYOUT AND THE VALUE: the master's op sequence, and one answer sharded or whole (Thm 19)
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
        // COLUMN 3 -- THE FORM IS RESTATED, NEVER THE NUMBER: every lane of every branch the root emits states the budget
        // on its head, and no other instruction states one under either written form
        final List<Inst> master = Machine.parse(code).asCode().rewrite().asCode().insts();
        final List<DistributedSweep.Lane> lanes = IntStream.range(0, master.size())
                .filter(i -> BranchInst.isLayout(master.get(i)))
                .mapToObj(i -> DistributedSweep.layout(code(master.subList(i, master.size()))).lanes())
                .flatMap(List::stream)
                .toList();
        checkEquality(LOG, bool(null == budget), bool(lanes.isEmpty()), true);
        lanes.forEach(lane -> {
            checkEquality(LOG, str(budget), str(String.valueOf(lane.budget())), true);
            checkEquality(LOG, bool(false), bool(lane.code().insts().stream().skip(1)
                                                         .anyMatch(inst -> inst.tid().hasQ(HOP) || inst.tid().hasQ(Placement.HOP_ALIAS))), true);
        });
        // COLUMN 5 -- THE TREE AS ITS PLACES PLAN IT: the budget unrolled over the connect graph, each place explaining the
        // lanes it re-plans
        if (null != expectedTree) {
            final List<Long> levels = new ArrayList<>();
            final long leaves = planned(Machine.evaluate(Machine.parse(code + ".explain()>>ext/topology/flow").asCode()), 0, levels);
            final Rec stated = ObjmtronSerializer.parse(expectedTree).asRec();
            // A DEALT SEED'S TREE IS THE RUN'S (Marko, 2026-11-28: a seed is dealt by hash over the places each node
            // connected, whose ports the cluster picks when it forks), so where a part splits is no constant of the row: the
            // stated tree is then the fullest one the connect graph plans, and the planned tree is bounded by it, no deeper
            // than the budget's height and no level wider than the stated level or twice the one above it (every node
            // here connects two). A tree of copies (the run axis, one seed on every lane) is planned exactly as stated.
            if (lanes.stream().anyMatch(lane -> 1 < lane.part().size())) {
                final List<Obj> wide = stated.at(uri(LEVEL)).asLst().lstValue();
                assertTrue(levels.size() <= Hop.of(ObjmtronSerializer.parse(budget)).height() + 1, "no deeper than the budget: " + levels);
                for (int k = 0; k < levels.size(); k++)
                    assertTrue(levels.get(k) <= (k < wide.size() ? wide.get(k).intValue() : 2L * levels.get(k - 1)),
                               "level " + k + " is no wider than the connect graph plans: " + levels + " within " + expectedTree);
            } else
                checkEquality(LOG, stated, rec(uri(DEPTH), jnt(levels.size()), uri(LEAF), jnt(leaves),
                                               uri(LEVEL), lst(levels.stream().map(count -> (Obj) jnt(count)).toList())), true);
        }
    }

    /**
     * F -- ordered fold: a·(b·c) = (a·b)·c, associativity alone. Needs {@code ?split=block}: an ORDERED seed.
     * Everything {@code law_shard} sees is a bag (a stream has no order), so lowering it today would reorder
     * the answer.
     */
    @Test
    void test_F_ordered_fold() {
        LOG.warn("menu row F (ordered fold) currently not implemented");
    }


    // ================================================================================================
    // G — keyed reduce. group([k⇒h]) is a homomorphism into the recs of h's monoid, keyed by k: the
    // partials merge by key (the rec sum is the deep merge; colliding partials append into a bag), then
    // each key folds through h's own combiner -- the POINTWISE combiner, which no single edge names.
    // The master therefore ends with one MORE op than A: the per-key select.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.group([mod(3)=>sum()])  % branch().sum().select() % [0=>9,1=>5,2=>7]",
    }, delimiter = '%')
    void test_G_keyed_reduce(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    // ================================================================================================
    // H — redundant / hedged shards. ?split=copy ships the WHOLE seed to every lane and folds (x ⊕ x = x),
    // which is sound only behind idempotence: the emitter gates on the cut's COMBINER declaring
    // `idempotent`, and answers the unchanged chain (never a fan-out that quietly answers twice the sum)
    // when it does not. The legality suite owns the gate itself; this row owns the positive case.
    // ================================================================================================

    /**
     * H, REDUNDANT SHARDS (2026-11-22): sup and inf are a join and a meet, commutative monoid folds that are idempotent, so a copy
     * ships the whole seed to every lane and the replies fold to the answer of one. Every lane answers the same
     * extremum, the branch's merge adds the copies' point coefficients ({k}9), and the extremum of copies is itself. A sum would
     * answer k times its total; SplitLegalityTest#testCopyOnSumDeclines asserts that it declines instead. Hedging a fold that
     * is not idempotent (the first reply wins, the rest are dropped) is not written yet.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{3,1,4,1,5,9,2,6}.sup?split=copy()          % branch(start().sup(),start().sup()).sup()                     % 9",
            "{3,1,4,1,5,9,2,6}.plus(1).inf?split=copy()  % branch(start().plus().inf(),start().plus().inf()).inf()       % 2",
            "{{3}5,1,4}.sup?split=copy()                 % branch(start({{3}5,1,4}).sup(),start({{3}5,1,4}).sup()).sup() % 5",
            // sup answers one obj at most, so what follows it stays home rather than shipping its one answer out again
            "{1,2,3,4,5,6}.is(gt(2)).sup().mult(2)       % branch(start().is().sup(),start().is().sup()).sup().mult()    % 12",
            // a span on the cut runs it again over its own answer, which no lane can run on a part; a span on a group value
            // is written over when the spec is keyed, and home's group drops it too, applying the value once: both stay home
            "{1,2,3,4}.{2}count()                        % start().count()                                               % 1",
            "{1,3,2,5,4,6}.group([mod(2)=>{2}count()])   % start().group()                                               % [1=>3,0=>3]",
            // a span range on a cut after a V run: each lane would run {0,2}sum() on its part and home again over theirs
            "5.{0,3}plus(1).{0,2}sum()                   % start().plus().sum()                                          % {5,6,7,8,26,26}",
    }, delimiter = '%')
    void test_H_redundant_shards(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * W, A PAGED FOLD FLOATS (Marko, 2026-12-17): a fold whose call states a bounded domain answers one partial per page,
     * so it contracts nothing to one. Each lane pages its own share as written, and home adds only the branch's merge,
     * {@code a·r{n} + b·r{n}}, never {@code r{n}} again over the partials, whatever laws the op declares. That is Marko's
     * ruling on what a paged answer is, not a law, as a reducer is not right distributive: which members share a page is
     * the deal's, so a row's answer is the distributed one, the rows binding the places' names, where the whole chain
     * answers otherwise ({@code {1,2,3,4,5,6}.sum?<=int{1,2}()} is {3,7,11} on one machine). A pager answers what its
     * definition does, an int a page, so a fold after it is typed and is the cut. A placed set is one value, so a pager over a place's part pages the part whole, and home joins the parts into the set,
     * as it reads at home. Each row: the expression % its plan % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // each place pages its share of the deal: 1+4, 2+3 and 5+6, pages of at most two, 21 in all
            "{1,2,3,4,5,6}.sum?<=int{1,2}()                    % branch(start().sum(),start().sum())                                  % {{2}5,11}",
            // an exact page refuses a short one (Marko, 2026-12-11), and a lane's share need not be a multiple of the page:
            // the lane dealt {2,3} has a page of two where home, paging all six by three, has none. So it should work
            // (Marko, 2026-12-17): a fold that takes any deal states a range, sum?<=int{1,3}
            "{1,2,3,4,5,6}.sum?<=int{3}()                      % branch(start().sum(),start().sum())                                  % <ERROR>",
            // any pure fold pages so: a count and a mean of each page, and a str sum, which no combiner recombines
            "{1,2,3,4,5,6}.count?<=int{1,2}()                  % branch(start().count(),start().count())                              % {3}2",
            "{1,2,3,4,5,6}.mean?<=int{1,2}()                   % branch(start().mean(),start().mean())                                % {{2}2.5,5.5}",
            "{'a','b','c','d','e','f'}.sum?<=str{1,2}()        % branch(start().sum(),start().sum())                                  % {'ab','ce','f','d'}",
            // a pager that stays home, before a step that does not float, hands on its pages, a bag the count after it
            // deals: three pages, counted at the places
            "{1,2,3,4,5,6}.sum?<=int{1,2}().as(int::T).count() % start().sum().as().partition().sum()                              % 3",
            // one obj and a span range after a pager: the pager floats, so the run starts at the seed and the lanes split
            // the unrolls, each paging the one obj it holds
            "5.sum?<=int{1,2}().{0,3}plus(1)                   % branch()                                                             % {5,6,7,8}",
            // a placed set is one value: each place pages its own part of c's square whole, josh's rows at one place and
            // marko's at the other, and home joins the parts into the one rec, as home reads it
            "*/d/c * */d/c.sum?<=rec{1,2}()                    % branch(from(</d/c?hop=0>).mult().sum(),from(</d/c?hop=0>).mult().sum()).sum() % [marko=>[josh=>{lop,ripple}],josh=>[ripple=>marko],ripple=>[marko=>{lop,vadas,josh}]]",
            // a read is untyped here, so a pager straight on it stays home, paging the one rec the read folds
            "*/d/g.sum?<=rec{1,2}()                            % from().sum()                                                         % [marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop]",
            // a page gathers the monads a mapper hands it, one obj each (the lazy barrier): the lane dealt {2,3} pages 3+4,
            // the lane dealt {1,4,5,6} pages 2+5 and 6+7
            "{1,2,3,4,5,6}.plus(1).sum?<=int{1,2}()            % branch(start().plus().sum(),start().plus().sum())                    % {{2}7,13}",
            // whatever the pages, twice their total is twice 21. A pager answers what its definition does, an int a page,
            // so the fold after it is typed and is the cut: each lane sums its own pages, and home sums the partials
            "{1,2,3,4,5,6}.sum?<=int{1,2}().mult(2).sum()      % branch(start().sum().mult().sum(),start().sum().mult().sum()).sum()  % 42",
            "{[a=>2],[a=>4],[b=>4],[c=>5]}.sum?<=rec{1,2}()    % branch(start().sum(),start().sum())                                  % {[b=>4],[a=>{2,4}],[c=>5]}",
            "{(a=>2),(a=>4),(b=>4),(c=>5)}.sum?<=rel{1,2}()    % branch(start().sum(),start().sum())                                  % {a=>{2,4},b=>4,c=>5}",
            "{[a=>2],[a=>4],[b=>4],[c=>5]}.sum()               % branch(start().sum(),start().sum()).sum()                            % [a=>{2,4},b=>4,c=>5]",
            // an unbounded rel sum recombines as rec sum does: each lane sums its share, and home sums the lanes' heads
            "{(a=>2),(a=>4),(b=>4),(c=>5)}.sum()               % branch(start().sum(),start().sum()).sum()                            % {a=>{2,4},b=>4,c=>5}",
    }, delimiter = '%')
    void test_W_a_paged_fold_floats(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * J -- algebraic aggregates: a fold a fixed-size summary of each part computes (Gray et al.), the mean the example.
     * The summary rides the stream ring's coefficient: {@code mean ↦ ℓ·mean}, where the lift {@code ℓ} answers a part's
     * mean weighted by its count, {@code {n}m} ({@code split?<=int{*}([mean(),count()]).cc(_>>1)>>0}). Every lane runs
     * {@code ℓ} in the mean's place, the branch's merge adds the weights of equal summaries, and home runs the weighted
     * mean, the equation's own last fold (Law.Helper#lifted), so Σnᵢmᵢ/Σnᵢ is the mean of the whole. Each form names
     * the instructions in every lane, so a row asserts the rewrite, not only its answer: a lane is its share, the floatable
     * run, then the lift's split, cc and projection.
     * <ul>
     *   <li>A bulked member weighs its copies: {@code {1,1,1,5}} deals {@code {3}1} to one lane whole, the lanes answer
     *       {@code {3}1.0} and {@code 5.0}, and their weighted mean is 2.0 (their plain mean, 3.0, is the answer refused).</li>
     *   <li>A typer does not float: {@code as(real::T)} stays home, the branch deals the bag it hands on (so no lane
     *       starts with a share), and the lift is real's, {@code split?<=real{*}}.</li>
     *   <li>A filter may empty a lane: its books weigh zero, {@code {0}0.0} is noobj, and nothing of it reaches home.</li>
     *   <li>Home runs the equation's fold, never the cut as written ({@code mean?<=int{*}()} would refuse the lanes'
     *       reals); what follows the mean runs home after it; and a point on the mean rides home's mean.</li>
     *   <li>A lane with budget left ({@code ?hop=2}) is planned again where it is received. The lift is a split and a
     *       projection, no cut, so the lane ships only its floatable run a level down and lifts what comes back.
     *       {@code checkCodeRewrite} rewrites each lane it recurses into, so the form shows that level too.</li>
     * </ul>
     * A keyed mean, {@code group([k=>mean()])}, lifts per key: see {@link #test_G_J_a_keyed_mean_ships_per_key_books}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6,7,8}.mean()                 % branch().mean()                                           % 4.5",
            "{1,2,3,4,5,6}.plus(1).mean()             % branch().mean()                                           % 4.5",
            "{1.5,2.5,3.5,4.5}.mean()                 % branch().mean()                                           % 3.0",
            "{1,1,1,5}.mean()                         % branch().mean()                                           % 2.0",
            "{1,1,1,5}.plus(2).mean()                 % branch().mean()                                           % 4.0",
            "{1,1,1,5}.as(real::T).plus(2.0).mean()   % start().as().partition().mean()                           % 4.0",
            "{1,2,3,4,5,6}.mult(2).plus(1).mean()     % branch().mean()                                           % 8.0",
            "{0.5,1.5,2.5,3.5}.mult(2.0).mean()       % branch().mean()                                           % 4.0",
            "{1,2,3,4,5,6,7,8}.is(gt(2)).mean()       % branch().mean()                                           % 5.5",
            // only 4 passes, so the lane dealt {1,3} answers books of weight zero, and home's mean meets one book
            "{1,2,3,4}.is(gt(3)).mean()               % branch().mean()                                           % 4.0",
            "{1,2,3,4,5,6,7,8}.plus(1).mean().mult(2.0)  % branch().mean().mult()                                 % 11.0",
            "{1,1,2,2,3,3}.plus(1).mean{2}()          % branch().mean()                                           % {2}3.0",
            // a lane with budget left re-plans its share: it ships the floatable run a level down and lifts what comes back
            "{1,2,3,4,5,6,7,8}.plus(1).mean?hop=2()   % branch().mean()                                           % 5.5",
            // home runs the fold as its equation states it, over the lanes' reals, never the cut as written (int{*})
            "{1,2,3,4,5,6,7,8}.mean?<=int{*}()        % branch(start().split().cc().rshift(),start().split().cc().rshift()).mean() % 4.5",
    }, delimiter = '%')
    void test_J_algebraic_aggregates(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * K, BY POINT COEFFICIENT (Marko 2026-11-22, order(cc())): a sort keyed by point coefficient ships no lane. A shard parts each value's point coefficient
     * across its lanes, so a lane would sort by partial point coefficients and {@code kmerge(cc())} would merge the runs by whole
     * ones: sharded, {@code {11,13,21,23,31,33,12,32,22,42}.mod(10).order(cc())} answered {@code [{4}2,{3}3,{3}1]},
     * out of order. The key is not blind to the point coefficient (Law.Helper#coefficientBlind), so order has no combiner and is no cut: the
     * floatable run before it still ships (W), the branch's merge adds the point coefficients of equal members, and home sorts by
     * whole point coefficients. The point coefficients here, 4, 2 and 1, never tie, so each answer has one order. Exact top-k by point coefficient across
     * places (a threshold algorithm, or a keyed point coefficient merge) is future work.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{11,21,31,41,12,22,13}.mod(10).order(cc())                  % branch().order()            % [3,{2}2,{4}1]",
            "{11,21,31,41,12,22,13}.mod(10).order(cc())==[_]{1}          % branch().order().select()   % [3]",
            "{11,21,31,41,12,22,13}.mod(10).order(cc().neg())==[_]{1}    % branch().order().select()   % [{4}1]",
            // a self-combining fold re-applies its key at home, so kmerge(cc()) is no cut either: sharded, the lanes
            // merged {[{2}9],[1,{2}9]} and {[{3}2]} by partial point coefficients and answered [1,{3}2,{4}9]
            "{[{2}9],[{3}2],[1,{2}9]}.kmerge(cc())                       % start().kmerge()            % [1,{4}9,{3}2]",
            // a typer key cannot read the point coefficient (its domain is one copy), so the sort still ships; '10' sorts before '8' as strs.
            // The seed is dealt by hash, so the row names the fan and not its lanes (a place with no member opens none)
            "{7,8,9,10}.plus(1).order(as(str::T))                        % branch().kmerge()           % [10,11,8,9]",
    }, delimiter = '%')
    void test_K_a_sort_by_point_coefficient_sorts_at_home(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    /**
     * G AND J COMPOSED: a keyed mean ships each key's books (Law.Helper#pointwiseLift). group's pointwise combiner needs
     * every value's combiner, and mean has none, so the group lifts per key. Every lane runs {@code group([k=>ℓ])},
     * answering each key's {@code {n}m}, and home merges the lanes' recs (the deep merge bags colliding books, their
     * weights intact) and takes each key's weighted mean, {@code sum()==[_=>mean()]}. A nested keyed mean lifts at every
     * level. A key that reads the point coefficient ({@code group([cc()=>count()])}) is no cut, since a lane would key a value by part of
     * its point coefficient: the run before it ships, and group runs at home, which bulks before it keys, so every point coefficient is whole. The
     * merged rec keeps its keys in lane order, so each row's data meets home's first-seen order.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.group([mod(2)=>mean()])                       % branch().sum().select([_=>mean()])        % [1=>3.0,0=>4.0]",
            "{1,1,1,2,3,3}.group([mod(2)=>mean()])                       % branch().sum().select()                   % [1=>1.8,0=>2.0]",
            "{1,2,3,4,5,6}.plus(1).group([mod(2)=>mean()])               % branch().sum().select()                   % [0=>4.0,1=>5.0]",
            "{1,2,3,4,5,6}.group([mod(2)=>group([mod(3)=>mean()])])      % branch().sum().select()                   % [1=>[1=>1.0,0=>3.0,2=>5.0],0=>[2=>2.0,1=>4.0,0=>6.0]]",
            "{1,2,3,4}.mod(2).group([cc()=>count()])                     % branch().group()                          % [2=>4]",
            // each key's books come from both lanes ({1,2,4} and {3,5,6}), so only a weighted merge answers 3.0 and 4.0
            // (an unweighted one would answer 2.5 and 4.5); nested, {3}17.0 and {2}10.0 merge to 14.2, not 13.5
            "{1,3,2,5,4,6}.group([mod(2)=>mean()])                       % branch().sum().select()                    % [1=>3.0,0=>4.0]",
            "{1,7,19,13,31}.group([mod(2)=>group([mod(3)=>mean()])])     % branch().sum().select()                    % [1=>[1=>14.2]]",
            // a key that reads the point coefficient keeps even a keyed mean home: in the lanes {1,2,3,5}.mod(2) would key {2}1 by 2
            "{1,2,3,5}.mod(2).group([cc()=>mean()])                      % branch(start().mod(),start().mod()).group()  % [3=>1.0,1=>0.0]",
            // a point on a value multiplies each key's answer, which no lane or per-key combiner carries, so it stays home
            "{1,2,3,4}.group([mod(2)=>mean{2}()])                        % start().group()                              % [1=>{2}2.0,0=>{2}3.0]",
            "{1,2,3,4}.group([mod(2)=>count{2}()])                       % start().group()                              % [1=>{2}2,0=>{2}2]",
    }, delimiter = '%')
    void test_G_J_a_keyed_mean_ships_per_key_books(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    // ================================================================================================
    // K — limit / top-k push-down: take(k)·⊕ = take(k)·⊕·take(k). Keeping the first k positions commutes with
    // the sorted merge, as the first k of a merge draw only on the first k of each run: kmerge is CAUSAL. On a
    // lst, take k is the power of one identity slot, ==[_]{k}: the lst's span lays k slots (Marko, 2026-12-03: a
    // span written on the instruction, [{k}id()], is its own power, one slot), and a select keeps only the positions its
    // pattern covers. So top-k is order(s)==[_]{k}, with no new instruction,
    // and the lowering is one step of the emitter: a cut whose combiner is causal absorbs that select, so each lane
    // is start(part).order(s)==[_]{k} and the master kmerge(s)==[_]{k}, and a lane ships at most k members. The
    // gate is the select's structure: a run of identity slots is a projection, while a select that maps is not, so it
    // stays home.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            // the canonical row: each lane sorts its part and keeps its first two; the master merges and keeps two
            "{2,1,4,3}.order()==[_]{2}                  % branch().kmerge().select()                                 % [1,2]",
            // a selector rides into both folds: descending runs merge descending, so the top two are the largest
            "{5,3,9,1,7}.order(neg())==[_]{2}           % branch().kmerge(neg()).select()                            % [9,7]",
            // the floatable run before the cut ships with it, and the select still follows the fold
            "{1,2,3,4,5,6}.plus(10).order()==[_]{3}     % branch().kmerge().select()                                 % [11,12,13]",
            // a computed bag: the effect runs home, the branch deals what it hands on, and each lane is order.select
            "{4,2,3,1}.print(_).order()==[_]{2}         % start().print().partition().kmerge().select()              % [1,2]",
            // k = 1 is the minimum
            "{5,3,9,1,7}.order()==[_]{1}                % branch().kmerge().select()                                 % [1]",
            // k past the end keeps what there is: no lane pads its run, and the master answers the whole merge
            "{2,1}.order()==[_]{5}                      % branch().kmerge().select()                                 % [1,2]",
            // a point coefficient at a position: the literal bulks {2}1 and {2}3, and a position keeps its whole point coefficient, so k counts values
            "{3,1,3,1,2}.order()==[_]{2}                % branch().kmerge().select()                                 % [{2}1,2]",
            // equals made at run time straddle the lanes: each lane keeps its own 0 and 1, and kmerge adds their point coefficient
            "{1,2,3,4,5,6}.mod(3).order()==[_]{2}       % branch().kmerge().select()                                 % [{2}0,{2}1]",
            // ...and held home the answer is the same (Thm 19): order bulks the equals it meets, as kmerge does
            "{1,2,3,4,5,6}.mod(3).order?hop=0()==[_]{2} % start().mod().order().select()                             % [{2}0,{2}1]",
            // two top-ks in one job (Marko, 2026-11-20): every cut plans its own run, and >- unrolls the lst the first
            // master answers into its integers, which the second cut's partition deals by hash: both sorts ship
            "{1,2,3,4,5}.order(neg())==[_]{4}==[mult(-1)]{4}>-.order(neg())==[_]{2} % branch().kmerge(neg()).select().select().merge().partition().kmerge(neg()).select() % [-2,-3]",
            // ...and a map after the unroll floats, so it ships with the second sort
            "{1,2,3,4,5}.order(neg())==[_]{4}>-.mult(-1).order(neg())==[_]{2} % branch().kmerge(neg()).select().merge().partition().kmerge(neg()).select() % [-2,-3]",
            // one member: nothing to deal, so nothing ships and the select runs where it stands
            "7.order()==[_]{2}                          % start().order().select()                                             % [7]",
            // ...and so is the lst a fold answers: without >- the second sort meets one obj, the lst, and stays home
            "{1,2,3,4,5}.order(neg())==[_]{4}==[mult(-1)]{4}.order(neg())==[_]{2} % branch().kmerge(neg()).select().select().order(neg()).select() % [[-5,-4,-3,-2]]",
            // a select that MAPS is no projection: pushed into the lanes it would add 1 twice, so it stays home
            "{2,1,4,3}.order()==[plus(1)]{2}                 % branch().kmerge().select()                                           % [2,3]",
            // k = 0 keeps nothing: the lst's zero power lays no slot, so the pattern is empty, and it stays home
            "{2,1,4,3}.order()==[_]{0}                  % branch().kmerge().select()                                           % [,]",
            // ...and an empty bag ships as any bag does: no lane is dealt a member, and kmerge of no runs is the empty lst,
            // what the same sort answers held home (order of nothing is [,]). A place hash deals no member opens no lane,
            // so the row names the fan and not its lanes
            "{2,1,4,3}.order()==[_]{0}>-.order()==[_]{1} % branch().kmerge().select().merge().partition().kmerge().select()    % [,]",
            "{1,2}.is(gt(5)).order()>-.order()==[_]{1}   % branch().kmerge().merge().partition().kmerge().select()             % [,]",
            // a rec's top k: its split is a rec per key, dealt by hash, and each lane keeps the first two of its sorted
            // recs. The merge takes each lane's lst as one run, so its members stay recs
            "[a=>3,b=>1,c=>2].-<.order(rng().neg())==[_]{2} % start().split().partition().kmerge().select()                    % [[a=>3],[c=>2]]",
    }, delimiter = '%')
    void test_K_limit_topk_push_down(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    // ================================================================================================
    // THE TOPOLOGY VIEW (Marko, 2026-11-20): explain()>>ext/topology holds a sharded chain's point coefficients alone,
    // as data at flow: the seed, each lane's share and what its instructions leave (its stage), the merge at home and
    // what the master's instructions leave. A coefficient is the product of the contracts' coefficients read left to
    // right. The drawing at format is derived from the flow, so these rows read the flow, segment by segment: >>0 the
    // seed, >>1 the fan, its lanes unrolled by >-, and >>2 the merge at home. How the drawing lays a flow out (a stage
    // column padded to its widest coefficient, a fan's corners) is Topology's, and no test counts it (Marko,
    // 2026-12-17): test_topology_drawing reads what it names. A lane's place is a forked peer's address, so these rows
    // read the coefficients, not the places.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            // fifteen dealt to two lanes by hash, each summed to one; the two merge at home and sum to one. How many members
            // each lane holds is the hash's over the forked peers' ports, a fact of the run, so no row reads a lane's share,
            // only that it is a count the plan seeded, where a partition's lane would be dealt a bound ({0,15})
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.sum().explain()>>ext/topology/flow>>0                              % ['{15}']",
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.sum().explain()>>ext/topology/flow>>1>-.count()                    % 2",
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.sum().explain()>>ext/topology/flow>>1>-.>>stage>>0.has('^[{][0-9]+[}]').count() % 2",
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.sum().explain()>>ext/topology/flow>>1>-.>>stage>>1                 % {2}'{1}'",
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.sum().explain()>>ext/topology/flow>>2                              % ['{2}','{1}']",
            // a map keeps its lane's count and the fold leaves one: start, plus and sum in each lane (the count is the hash's,
            // and the run-axis rows below assert a map keeping an exact one)
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.plus(1).sum().explain()>>ext/topology/flow>>1>-.>>stage>-.count() % 6",
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}.plus(1).sum().explain()>>ext/topology/flow>>1>-.>>stage>>2        % {2}'{1}'",
            // a span range is a sum of terms, one per exponent: each lane holds the one seed and turns it into its share of
            // the sixteen unrolls by their work, the first lane eleven and the second five, where Marko's three-peer run
            // (11-20) drew the seed as {3} and every stage as {1}
            "0.{0,15}plus(1).mult(10).sum().explain()>>ext/topology/flow>>0               % ['{1}']",
            "0.{0,15}plus(1).mult(10).sum().explain()>>ext/topology/flow>>1>>0>>stage     % ['{1}','{11}','{11}','{1}']",
            "0.{0,15}plus(1).mult(10).sum().explain()>>ext/topology/flow>>1>>1>>stage     % ['{1}','{5}','{5}','{1}']",
            "0.{0,15}plus(1).mult(10).sum().explain()>>ext/topology/flow>>2               % ['{2}','{1}']",
            // the branch states what its lanes answer, a lst per lane and never #{*}, so the kmerge after it binds its own
            // dom (lst[{*}A{*}]{*}) and answers one lst
            "{2,1,4,3}.order().explain()>>per_inst>>1>>c_rng                                                                % 1",
            "{16,15,14,13,12,11,10,9,8,7,6,5,4,3,2,1}.order().explain()>>ext/topology/flow>>2                              % ['{2}','{1}']",
            // ...and after an absorbed top-k: the select keeps a prefix of the cut's lst, so the branch states the cut's type
            "{2,1,4,3}.order()==[_]{2}.explain()>>per_inst>>1>>c_rng                                                         % 1",
            // a run with no cut states what its last instruction answers: lanes that end in gt(3) answer bools
            "{1,2,3,4,5,6,7,8}.plus(1).gt(3).explain()>>format.has('branch .*bool[{][*][}]::T').count()                   % 1",
            // two top-ks in one job lay out two fans, and each lane of the second is dealt what the merge left, a bag of
            // unknown size
            "{1,2,3,4,5}.order(neg())==[_]{4}==[mult(-1)]{4}>-.order(neg())==[_]{2}.explain()>>ext/topology/flow>>3>-.>>stage>>0 % {2}'{*}'",
    }, delimiter = '%')
    void test_topology_explain_extension(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE DRAWING IS THE FLOW'S (Topology): read as its tokens ({@link TopologyTest#tokens}), it names each lane's place
     * and stages, the seed and the merge at home, and the explanation's own table carries it after its instructions. A
     * partition's lanes are its routes in the order they are written, each dealt at most all of what flows in (a bound,
     * which explain reads without running anything), and the places are named by number ({@link #NUMBERS}), so the
     * drawing is the same on every run. Each row: the chain % the drawing's tokens, read row by row.
     */
    @Training.SkipTraining(reason = "a Java-side reading of the drawing's tokens, not an mtron expression's value")
    @ParameterizedTest
    @CsvSource(value = {
            // //1's lane, the seed and the merge at home on the main row, then //2's lane
            "{1,2,3,4}.partition?<=int{*}(<//${mod(2).plus(1)}> => {//1 => sum(), //2 => sum()}) % //1 {0,4} {1} {4} //local {2} //2 {0,4} {1}",
    }, delimiter = '%')
    void test_topology_drawing(final String code, final String expected) {
        named(NUMBERS, () -> {
            final Rec explanation = Machine.evaluate(Machine.parse(code + ".explain()").asCode()).asRec();
            final String drawing = explanation.at(uri(f(EXT).extend(TOPOLOGY).extend(FORMAT))).strValue();
            checkEquality(LOG, str(expected), str(TopologyTest.tokens(drawing)), true);
            checkEquality(LOG, bool(true), bool(explanation.at(uri(FORMAT)).strValue().contains(drawing)), true);
        });
    }

    // ================================================================================================
    // O — broadcast constants. A constant rides as an ARGUMENT of the floatable run (Thm 6: the
    // coefficient floats through non-reduce chains), so it changes nothing about the fan-out: the layout
    // is A's. It is "free today -- it needs no plumbing", which is exactly why it is worth a row: the
    // absence of a special case IS the claim.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.plus(10).sum()                                    % branch(start().plus().sum(),start().plus().sum()).sum()                          % 81",
            "{1,2,3,4,5,6}.print(_).plus(10).sum()                           % start().print().partition().sum()                                                % 81",
            "0.{1,6}plus(1).plus(10).sum()                                   % branch(start().plus().plus().sum(),start().plus().plus().sum()).sum()            % 81",
            "0.{1,6}plus(1).plus(10).sum().{1,6}plus(2).prod()               % branch().sum().branch().prod()                                                   % 462307158495",
            "0.{1,6}plus(1).plus(10).sum().print(_).{1,6}plus(2).prod()      % branch().sum().print().partition().prod()                                        % 462307158495"
    }, delimiter = '%')
    void test_O_broadcast_constants(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    // ================================================================================================
    // S — master participates. ?place=[local,peer] puts a lane at distance zero: the master folds its OWN
    // slice and ships the rest, instead of only recombining. The emitted structure is A's; what differs is
    // that one of the branch's keys is <~> -- the home lane. The ANSWER must be unchanged, which is the
    // row's real assertion: taking a share must not double-count.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6,7,8}.plus(1).sum?place=[local,peer]()   % branch().sum() % 44",
    }, delimiter = '%')
    void test_S_master_participates(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    // ================================================================================================
    // T — reference frame migration. The odd one out: NOT a fold. move() relocates the frame of reference
    // (the machine the code runs in), it is law-free, and it is realized by extractNomadic in the compiler,
    // not by a plan -- the chain is cut at the first move, push or pop and the tail is shipped as a
    // PROGRAM (the quine rule), so the receiver re-plans it and the one dumb step propagates fractally.
    // Its emitted structure is therefore a cut, not a branch, which is why it gets its own
    // assertion rather than a row in the same table.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3}.plus(5).move(//host::a::).plus(2).sum()   % start().plus().cut() % 27",
    }, delimiter = '%')
    @Disabled("the move boundary is stated by MoveBoundariesTest/MoveRemoteTest; the faithful row here needs a per-peer //host alias that a forked cluster can name")
    void test_T_reference_frame_migration(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    /**
     * T, A MOVE'S TAIL SHIPS TYPED (Marko, 2026-12-02: "type the post-parse code::T instructions, just don't rewrite
     * them"). A move to a peer ships cut(<~::arrival::>, tail), and with nothing to hand on no start ships before it, so the
     * peer has no objs to type the tail by. Each tail instruction states the types this machine resolved, so a fold over
     * a stream emptied before the move folds its own seed at the peer, 0.0 for reals, where untyped it folded the int 0.
     * Recs a step computed reach the peer as that many recs, each as itself, never joined into one, and an emptied rec
     * stream folds the rec seed [=>], over ws and mcp. A uri a shipped rec holds reads its .mtron bag file at the peer
     * as the uri shipped alone does. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{1.5,2.5}.move(<//1>).sum()                          % 4.0",
            "{1.5,2.5}.is(gt(5.0)).move(<//1>).sum()              % 0.0",
            "{1.5,2.5}.is(gt(2.0)).move(<//2>).plus(1.0).sum()    % 3.5",
            "{1,2}.is(gt(5)).move(<//1>).sum()                    % 0",
            "{[a=>1],[b=>2],[c=>3]}.move(<//1>).count()           % 3",
            "{[a=>1],[b=>2],[c=>3]}.is(true).move(<//1>).count()  % 3",
            // ... a rec's sum takes one rec at a time, each as itself, and a rel's its bag whole (Marko, 2026-12-18)
            "{[a=>1],[b=>2],[c=>3]}.plus([z=>9]).move(<//1>).count() % 3",
            "{[a=>1],[b=>2],[c=>3]}.plus([z=>9]).move(<//1>)      % {[a=>1,z=>9],[b=>2,z=>9],[c=>3,z=>9]}",
            "{(a=>1),(b=>2),(c=>3)}.plus((z=>9)).move(<//1>)      % {a=>1,b=>2,c=>3,z=>9}",
            "{[a=>1],[b=>2],[c=>3]}.is(false).move(<//1>).sum()   % [=>]",
            "<fs:src/test/resources/output_100.mtron>.move(<//1>).*_.count()                % 100",
            "[1=><fs:src/test/resources/output_100.mtron>]-<.move(<//1>).rng().*_.count()   % 100",
    })
    void test_T_a_moves_tail_ships_typed(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    // ================================================================================================
    // W — embarrassingly parallel. No cut: the run floats to the end of the chain, so right distributivity
    // alone, (a+b)·f = a·f + b·f, is the whole law -- the map, filter and flatmap rings are right
    // distributive. Each place runs the run on its share, and the branch's own merge (its +) is the only
    // recombination: A's layout without a combiner, and the answer is every member of the stream (eight in,
    // eight out for a mapper). An instruction that does not float ends the run; the rest of the chain runs
    // at home over the branch's bag. Floating is Inst.isPure: an instruction handed an effect keeps the run home.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            // the canonical row: one mapper, eight ints in, eight ints out -- the lanes' streams are the answer
            "{1,2,3,4,5,6,7,8}.plus(1)                    % branch()                  % {2,3,4,5,6,7,8,9}",
            // a run of mappers ships whole: every lane runs the full run on its share
            "{1,2,3,4,5,6,7,8}.plus(1).mult(2)            % branch()    % {4,6,8,10,12,14,16,18}",
            // a filter floats too: each lane keeps its own survivors
            "{1,2,3,4,5,6,7,8}.is(gt(4))                  % branch()            % {5,6,7,8}",
            // a flatmapper floats too (merge declares pure): each lane unrolls its own lsts
            "{[1,2],[3,4],[5,6],[7,8]}.merge().plus(1)    % branch()  % {2,3,4,5,6,7,8,9}",
            // an effect ends the run: the run ships, and print sees the merged stream at home
            "{1,2,3,4,5,6,7,8}.plus(1).print(_)           % branch().print()          % {2,3,4,5,6,7,8,9}",
            // the index set: one obj and a span range, split by work as V's is, and no fold after the branch
            "start(0).{0,7}plus(1)                        % branch()                  % {0,1,2,3,4,5,6,7}",
            // one obj and no index set: nothing to deal, so nothing ships
            "5.plus(1)                                    % start().plus()                                         % 6",
            // a pure filter handed an effect is not pure: the run stays home, and the print runs here, once per member
            "{1,2,3,4,5,6,7,8}.is(print(_).gt(4))         % start().is()                                           % {5,6,7,8}",
            // FLOATABLE.IMPURE.FLOATABLE: the effect brings the members home, and the run after it goes out again, dealt
            "{1,2,3,4,5,6,7,8}.plus(1).print(_).mult(2)   % branch().print().partition()   % {4,6,8,10,12,14,16,18}",
            "{1,2,3,4,5,6,7,8}.plus(1).is(print(_).gt(4)).mult(2)   % branch().is().partition()   % {10,12,14,16,18}",
            // IMPURE.FLOATABLE: an effect at the head runs home, and the floatable run after it is still found and dealt
            "{1,2,3,4,5,6,7,8}.print(_).plus(1)           % start().print().partition()                            % {2,3,4,5,6,7,8,9}",
            "{1,2,3,4,5,6,7,8}.print(_).plus(1).mult(2)   % start().print().partition()                            % {4,6,8,10,12,14,16,18}",
            // FLOATABLE** — an effect nested deep in an argument (plus's arg's arg) keeps the run home; its pure twin ships
            "{1,2,3,4,5,6,7,8}.plus(plus(print(_).mult(0)))   % start().plus()                                     % {2,4,6,8,10,12,14,16}",
            "{1,2,3,4,5,6,7,8}.plus(plus(mult(0)))        % branch(start().plus(),start().plus())                  % {2,4,6,8,10,12,14,16}",
    }, delimiter = '%')
    void test_W_embarrassingly_parallel(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    // For these names, hash sends 1 through 8 to the same peer. The lane program and the result still
    // hold when only one branch opens. The corresponding J and W rows use //1 and //2 to exercise two lanes.
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{1,2,3,4,5,6,7,8}.mean?<=int{*}()          % branch(start().split().cc().rshift()).mean() % 4.5",
            "{1,2,3,4,5,6,7,8}.plus(plus(mult(0)))      % branch(start().plus())                      % {2,4,6,8,10,12,14,16}"
    })
    void test_a_literal_dealt_to_one_peer_opens_one_lane(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(List.of(f("//p80"), f("//p81")), () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * W, FLOATABLE** THROUGH A BODY: an instruction whose mtron body holds an effect deep inside it (its plus's plus's
     * print) is not pure, so its run stays home. Defined on THIS machine, where the peers are connected: a {@code @TestData}
     * frame connects nothing, and a cut from it is refused for that reason rather than for the body's.
     * <p>
     * A user instruction cannot ship yet even when its body is pure: its peers would have to run it (context distribution),
     * so this row holds only the negative case. {@code InstTest#testAnUndeclaredInstructionIsAsPureAsItsBody} asserts the
     * body traversal both ways.
     */
    @Test
    void test_W_an_instruction_whose_body_holds_an_effect_stays_home() {
        ObjmtronSerializer.parse("noisy_computation?int<=int(){plus(plus(print(_).mult(0)))}@noisy_computation").apply();
        try {
            checkCodeRewrite(LOG, "{1,2,3,4,5,6,7,8}.noisy_computation()", "start().noisy_computation()",
                             "{2,4,6,8,10,12,14,16}", true);
        } finally {
            Machine.write("noisy_computation", noobj());
        }
    }

    // ================================================================================================
    // X — partition by key (the shuffle): partition(p => {k⇒c}) = branch(k⇒filter(p.eq(k))·c), with p evaluated once
    // per obj (Marko, 2026-11-27). A hosted key is a place, and its lane is the cut its program runs in there, so each
    // place is sent its share alone (data distribution), where a branch sends every lane the whole bag; B and C route
    // keys to the places that hold their data (co-location). The rows name peers 1 and 2 by number (NUMBERS), so a key
    // template computes a place. Peer i's /n/data sums to 111i and this machine's to 15, so a lane's answer names
    // where it ran and what it was sent.
    // ================================================================================================

    @ParameterizedTest
    @CsvSource(value = {
            // the evens to peer 1 (2+4+6 and its 111), the odds to peer 2 (1+3+5 and its 222), each share sent once
            "{1,2,3,4,5,6}.partition?<=int{*}(<//${mod(2).plus(1)}> => {//1 => sum().plus(*/n/data.sum()), //2 => sum().plus(*/n/data.sum())})  % {123,231}",
            // a barrier by default: 2 and 4 sent to peer 1 together, 1 and 3 to peer 2 ...
            "{1,2,3,4}.partition(<//${mod(2).plus(1)}> => {//1 => plus(*/n/data.sum()), //2 => plus(*/n/data.sum())})                 % {113,115,223,225}",
            // ... and one obj at a time, a lazy barrier, each sent alone
            "{1,2,3,4}.partition?<=int{?}(<//${mod(2).plus(1)}> => {//1 => plus(*/n/data.sum()), //2 => plus(*/n/data.sum())})       % {223,113,225,115}",
            // _ takes the odds, keyed //2, and a traversal runs its code at the last place it passes: the key's ...
            "{1,2,3,4}.partition(<//${mod(2).plus(1)}> => {//1 => plus(*/n/data.sum()), _ => plus(*/n/data.sum())})                   % {113,115,223,225}",
            // ... unless the route brings it home, where the odds read this machine's {7,8}
            "{1,2,3,4}.partition(<//${mod(2).plus(1)}> => {//1 => plus(*/n/data.sum()), _ => <~> => plus(*/n/data.sum())})            % {113,115,16,18}",
            // a route with no place of its own runs at the place its key template writes
            "{1,2,3,4}.partition(<//${mod(2).plus(1)}> => {_ => plus(*/n/data.sum())})                                            % {113,115,223,225}",
            // TAG => PLACE => CODE: a route names its place after its key (Marko, 2026-11-27) ...
            "{1,2,3,4}.partition(mod(2) => {?0 => //1 => plus(*/n/data.sum()), ?1 => //2 => plus(*/n/data.sum())})                    % {113,115,223,225}",
            // ... and a rec of routes holds them as traversals of recs ([?0 => //1 => code] is [?0 => [//1 => code]]), the same routes
            "{1,2,3,4}.partition(mod(2) => [?0 => //1 => plus(*/n/data.sum()), ?1 => //2 => plus(*/n/data.sum())])                    % {113,115,223,225}",
            // ... and a guard does too, the first route that admits an obj taking it
            "{1,2,3,4}.partition(is(mod(2).eq(0)) => //1 => plus(*/n/data.sum()), _ => //2 => plus(*/n/data.sum()))            % {113,115,223,225}",
            // the lanes' answers fold at home
            "{1,2,3,4,5,6}.partition?<=int{*}(<//${mod(2).plus(1)}> => {//1 => count(), //2 => count()}).sum()                         % 6",
            // a place no name reaches fails the call (3 keys //3), as the same call keyed by a reached one answers
            "{1,3}.partition(<//${_}> => {//1 => count(), //3 => count()})                                                             % <ERROR>",
            "{1,2}.partition(<//${_}> => {//1 => count(), //2 => count()})                                                             % {1,1}",
            // A REL SHIPS AS ITSELF: a cut writes its lhs start((a=>b)), wrapped, so the peer reads a rel, not a keyed
            // call, and an edge composes there (the shuffle step of a distributed matrix product)
            "{a=>b}.partition(_ => //1 => id())                                                                                         % a=>b",
            "{a=>b}.partition(_ => //1 => mult({b=>c, b=>d}))                                                                           % {a=>c,a=>d}",
            // ... and two places answer bags of rels at once: no one trip is outstanding, so each reply is matched by the
            // tag its rels carry, which is received at each rel's last element (Marko's live trace, 2026-11-27)
            "{a=>b, x=>y}.partition(rshift() => {b => //1 => mult({b=>c, b=>d}), y => //2 => mult({y=>z, y=>w})})                    % {a=>c,a=>d,x=>z,x=>w}",
            // ... and one place answers two bags of rels at once, so its socket holds two trips and no fallback can tell
            // them apart: each reply is matched by the tag on its rels' last elements (Marko's live trace, 2026-11-28)
            "{a=>b, x=>y}.partition(rshift() => {b => //1 => mult({b=>c, b=>d}), y => //1 => mult({y=>z, y=>w})})                    % {a=>c,a=>d,x=>z,x=>w}",
            // THE TOPOLOGY: each place is dealt a share of the four, at most all of them, and the partials merge at home
            "{1,2,3,4}.partition?<=int{*}(<//${mod(2).plus(1)}> => {//1 => sum(), //2 => sum()}).explain()>>ext/topology/flow % [['{4}'],[[place=><//1>,stage=>['{0,4}','{1}']],[place=><//2>,stage=>['{0,4}','{1}']]],['{2}']]",
    }, delimiter = '%')
    void test_X_partition_by_key(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M, A LANE CARRIES A READ ONLY AS ITS ADDRESS (Marko, 2026-11-28): from() is read where it runs, so a run whose
     * argument reads this machine's data stays home and answers with this machine's data. An argument read by address
     * floats as pure_from of its aligned address, reads the same at every place (peer 1 reads its own address here, as
     * its access point answers it), and folds to what the run answers at home. Peer 1's /n/data sums to 111, this machine's to
     * 15. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}.plus(*//1/n/data.sum()).sum()                                                     % 454",
            "{1,2,3,4}.plus(*//1/n/data.sum()).sum().explain()>>format.has('pure_from').count()           % 1",
            // a floated read keeps its count, by the address's point or the uri value's copies (Processor.Helper.read)
            "{1,2,3,4}.plus(*<//1/n/{2}data>.sum()).sum()                                                % 898",
            "{1,2,3,4}.plus(*<//1/n/{2}data>.sum()).sum().explain()>>format.has('pure_from').count()      % 1",
            // THE COUNT IS THE READING OBJ'S (Marko, 2026-12-11), wherever the read runs: a peer's override, and the
            // lanes an addressed seed is read in (peer 1's /n/data sums to 111 and peer 2's to 222)
            "*({2}<//1/n/data>).sum()                                                                    % 222",
            "*<//1/n/{2}data>.sum()                                                                      % 222",
            "*({2}<//{1,2}/n/data>).sum()                                                                % 666",
            "*<//{1,2}/n/{2}data>.sum()                                                                  % 666",
            // A postfix span reads /n/data/data. Neither peer has a value there.
            "*<//{1,2}/n/data{2}>.sum()                                                                  % 0",
            // ... copies and a point together, one place counted in a sum, and the anchored read
            "*({2}<//1/n/{3}data>).sum()                                                                 % 666",
            "*<//{{2}1,2}/n/data>.sum()                                                                  % 444",
            "@({2}<//1/n/data>).count()                                                                  % 6",
            "{1,2,3,4}.plus(*({2}<//1/n/data>).sum()).sum()                                              % 898",
            // ... and copies the address cannot take (a ranged point) keep the read at home, where they are counted
            "{1,2,3,4}.plus(*({2}<//1/n/{?}data>).sum()).sum()                                           % 898",
            "{1,2,3,4}.plus(*({2}<//1/n/data>).sum()).sum().explain()>>format.has('pure_from').count()    % 1",
            "{1,2,3,4}.plus(*/n/data.sum()).sum()                                                        % 70",
            "{1,2,3,4}.plus(*/n/data.sum()).sum().explain()>>format.has('pure_from').count()              % 0",
    }, delimiter = '%')
    void test_M_an_addressed_read_floats(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M(1), ROWS STAY WHERE THEY ARE (Marko, 2026-11-28): the graph traversal rings article's g sharded by its rows,
     * marko's on peer 1 and josh's and peter's on peer 2 (each block written at its place by startPeers, to /n/g), and
     * the plain product of the addressed union, with no branch or partition written. Each place multiplies the block it
     * holds by the whole, read by address (pure_from, its own block through its own access point), and the squares of the blocks
     * fold to g * g as this machine computes it. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*//{1,2}/n/g * *//{1,2}/n/g.sum?rec<=rec{*}()                                            % [marko=>[josh=>{lop,ripple}]]",
            "*//{1,2}/n/g * *//{1,2}/n/g.sum?rec<=rec{*}().explain()>>format.has('pure_from').count() % 1",
    }, delimiter = '%')
    void test_M_rows_stay_where_they_are(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * X, THE LIVE DEMO'S SUPERSTEP, here (Marko's live server, 2026-11-28): k's square, with each place holding the
     * out-edges of its heads, marko's on peer 1 and josh's and peter's on peer 2, each written whole by the barrier.
     * Every edge of k goes to the place holding its tail's out-edges and is composed there, and the sinks' lane
     * (is(false)) is dealt to the peers too, so a socket holds several trips at once and each bag of rels has to find
     * its own. A reply that tagged the bag rather than its members lost the tag on the wire, and the composed bag's trip
     * timed out. The answer is k * k as this machine computes it.
     */
    @Test
    void test_X_the_superstep_of_a_matrix_product_answers_the_square() {
        named(NUMBERS, () -> {
            checkCodeParseApply(LOG, "1.branch(//1 => start({marko=>lop, marko=>josh, marko=>vadas}).to?rel{*}<=rel{*}(/n/ae))",
                                "{marko=>lop,marko=>josh,marko=>vadas}");
            checkCodeParseApply(LOG, "1.branch(//2 => start({josh=>lop, josh=>ripple, peter=>lop}).to?rel{*}<=rel{*}(/n/be))",
                                "{josh=>lop,josh=>ripple,peter=>lop}");
            final String k = "{marko=>lop, marko=>vadas, marko=>josh, josh=>ripple, josh=>lop, peter=>lop}";
            checkCodeParseApply(LOG, k + " * " + k, "{marko=>lop,marko=>ripple}");
            checkCodeParseApply(LOG, k + ".partition(rshift() => {josh => //2 => mult(*/n/be), peter => //2 => mult(*/n/be), "
                    + "marko => //1 => mult(*/n/ae), _ => is(false)})", "{marko=>lop,marko=>ripple}");
        });
    }

    /**
     * M, A COUNTED ARROW CROSSES THE WIRE WITH ITS COUNT (2026-12-01): a place whose traversals meet twice answers a counted
     * arrow, the rel algebra forgetting the join, and the arrow comes home tagged with its trip on its last end
     * (machInstSet.Helper.tagged). first() and second() hand an end out scaled by the arrow's count, so an arrow tagged
     * and untagged through them came home as {2}({4}marko=>{4}ripple). Place 1's rows of k·k·k^T, who else made what
     * marko's friend made, reach josh twice, through lop and through ripple. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "1.branch(//1 => start({marko=>josh,marko=>lop}).mult({josh=>ripple,lop=>ripple}))    % {2}(marko=>ripple)",
            "1.branch(//1 => start({{2}(a=>b),{-1}(c=>d),(e=>f)}))                               % {{2}(a=>b),{-1}(c=>d),(e=>f)}",
            "1.branch(//1 => start({marko=>lop,marko=>josh,marko=>vadas}).mult({marko=>lop,marko=>josh,marko=>vadas,josh=>lop,josh=>ripple,peter=>lop}).mult({lop=>marko,josh=>marko,vadas=>marko,lop=>josh,ripple=>josh,lop=>peter}))  % {marko=>marko,{2}(marko=>josh),marko=>peter}",
    })
    void test_M_a_counted_arrow_crosses_the_wire_with_its_count(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * X IS A LAYOUT ALREADY: its lanes are routed by their keys, so the planner leaves it as written, and the fold after
     * it stays home.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.partition?<=int{*}(<//${mod(2).plus(1)}> => {//1 => count(), //2 => count()}).sum() % start().partition().sum() % 6",
    }, delimiter = '%')
    void test_X_a_partition_is_a_layout(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * A READ KEYS BY WHAT IT READS (Marko, 2026-11-27: a key is applied once, as written, never applied again): a place
     * stored at /n/pf sends this machine's {7,8} there whole, 15 plus peer 1's 111. A stored template would key each obj
     * by the template itself, unexpanded.
     */
    @Test
    void test_X_partition_by_a_stored_key() {
        named(NUMBERS, () -> {
            try {
                Machine.write(f("/n/pf"), Machine.parse("//1"));
                checkCodeParseApply(LOG, "*/n/data.partition?<=int{*}(*/n/pf => {//1 => sum().plus(*/n/data.sum()), //2 => sum().plus(*/n/data.sum())})",
                                    "126");
            } finally {
                Machine.write(f("/n/pf"), noobj());
            }
        });
    }

    // ================================================================================================
    // THE UNWRITTEN ROWS (F, I, L, M, P, Q, R). Each is SOUND -- the law holds -- and each
    // needs a premise the emitter does not hold yet, which is why the interpreter DECLINES it to the identity
    // rather than approximating a layout. These stubs WARN rather than fail: "not implemented" is a logged
    // target, not a silent absence, and a red suite is reserved for behaviour that regressed. When a row's
    // lowering is received, replace its body with that row's parameterized test in the three-column structure above.

    /**
     * I -- span/route interpreter (infrastructure): plan ↦ layout. {@code PlanInterpreter} lowering
     * {@code plan.routes()} plus a real span {@code [(lo, hi, role)]}.
     */
    @Test
    void test_I_span_route_interpreter() {
        LOG.warn("menu row I (span/route interpreter) currently not implemented");
    }

    /**
     * L -- mergeable sketches: ĥ(a ⊎ b) = ĥ(a) ⊕ ĥ(b). Plugs into A / E / H with no new lowering, once the
     * sketch declares its monoid theory.
     */
    @Test
    void test_L_mergeable_sketches() {
        LOG.warn("menu row L (mergeable sketches) currently not implemented");
    }

    /**
     * M -- matrix multiplication: A·(B+C) = A·B + A·C. A decomposition into O (addressed union, rows) + A
     * (matrix sum, inner k) + G (blocks, 2-D) rather than one new rule.
     */
    @Test
    void test_M_matrix_multiplication() {
        LOG.warn("menu row M (matrix multiplication) currently not implemented");
    }

    /**
     * N -- iterative / BSP: x* = x ∨ f(x) ∨ f²(x) ∨ ⋯, a superstep repeated (Marko, 2026-11-22). A whole-frontier repeat
     * ({@code repeat?<=A{*}}) gathers its frontier once per pass, and law_bsp deals each pass over the connected peers: its
     * code becomes {@code partition?<=A{*}(hash([<peer 1>,<peer 2>]) => {<peer 1?hop=0> => f, <peer 2?hop=0> => f})}, so
     * the loop stays home and every pass deals the frontier over peers 1 and 2 by hash and merges their answers before
     * the next pass (lock step). A bulked member goes whole to one lane, as an obj's point coefficient is not its identity. A fold in the code ({@code sum()}) answers a partial per lane, so law_bsp
     * leaves it home, and the superstep still meets the whole frontier: 1+2+3.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3}.repeat?<=int{*}(code=>plus(1),until=>loop()?>3)     % start().repeat(partition(),loop().is())               % {5,6,7}",
            "{1,2,3}.repeat?<=int{*}(code=>mult(2),until=>loop()?>2)     % start().repeat(partition(),loop().is())               % {8,16,24}",
            "{1,2,3}.repeat?<=int{*}(code=>sum(),until=>loop()?>0)       % start().repeat(sum(),loop().is())                     % 6",
    }, delimiter = '%')
    void test_N_iterative_bsp(final String code, final String expectedRewriteForm, final String expectedResult) {
        checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true);
    }

    /**
     * A BULKED MEMBER KEEPS ITS COUNT ON A REMOTE LANE: {@code {1,1,2}} is {@code {{2}1,2}}, so one lane of plus(1) answers
     * {@code {{2}2,3}}. The peer the lane is received at has connected peers of its own, so it re-plans the lane and deals
     * {@code {2}1} to one leaf, which answers {@code {2}2} alone, addressed by the trip's tag. The client's router took
     * that reply through a {@code #{?}} lambda, and while inst_dom is checked the processor compressed the coefficient
     * away before the router filled its waiter, so the answer came home as {@code {2,3}} (traced 2026-11-22: the peer
     * sent {@code {2}2@<0x…>}, the root's waiter held {@code 2@<0x…>}). The router now takes any multiplicity, as
     * mtron_on_message does (WebSocketObj#router).
     */
    @Test
    void test_N_a_bulked_member_keeps_its_count_on_a_remote_lane() {
        final String peer = Machine.current().network().peers().elements()
                .map(rel -> rel.second().asRec().at(uri(HOST)).uriValue().toString()).findFirst().orElseThrow();
        checkCodeParseApply(LOG, "{1,1,2}.branch?<=int{*}(<" + peer + "> => plus(1))", "{{2}2,3}");
    }

    /**
     * COEFFICIENTS ARE CONSERVED (Marko, 2026-11-22: "coefficients are powerful and yet another thing that can go
     * wrong"): every distribution answers what the same program answers at home, coefficients included. Each seed
     * repeats members, so the frontier bulks and a lane carries counted members across the wire, a lone one too
     * ({@code {1,1,2,2,3}} deals {@code {2}2} to a lane by itself): a lost count shows as a different bag, a lost member
     * as a smaller one. The program runs as written, which must distribute (a row that runs at home tests nothing), and
     * its home twin states ?hop=0 where the program's budget is read. The tree rows re-plan at peers 1 and 2, which connect
     * each other and peer 3. Each row: the program % its home twin.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,1,2,2,3}.plus(1)                                             % start?hop=0({1,1,2,2,3}).plus(1)",
            "{1,1,2,2,3}.plus(1).sum()                                       % start?hop=0({1,1,2,2,3}).plus(1).sum()",
            "{1,1,1,2}.count()                                               % start?hop=0({1,1,1,2}).count()",
            "{1,1,2,2,3}.group([mod(2)=>count()])                            % start?hop=0({1,1,2,2,3}).group([mod(2)=>count()])",
            "start?hop=2({1,1,2,2,3,3}).plus(1)                              % start?hop=0({1,1,2,2,3,3}).plus(1)",
            "{1,1,2,2,3,3}.plus(1).sum?hop=2()                               % start?hop=0({1,1,2,2,3,3}).plus(1).sum()",
            "{1,1,1,5}.mean()                                                % start?hop=0({1,1,1,5}).mean()",
            "{1,1,1,2,3,3}.group([mod(2)=>mean()])                           % start?hop=0({1,1,1,2,3,3}).group([mod(2)=>mean()])",
            "{1,1,2,2,3,3}.mod(2).group([cc()=>count()])                     % start?hop=0({1,1,2,2,3,3}).mod(2).group([cc()=>count()])",
            "{1,1,2,2,3}.sup()                                               % start?hop=0({1,1,2,2,3}).sup()",
            "{5,5,1,3}.plus(1).inf?split=copy()                              % start?hop=0({5,5,1,3}).plus(1).inf()",
            // a gather that drops copies keeps the group home: a lane holding {2}1 of {4}1 would skip all of it
            "{1,3,5,7}.mod(2).group([skip(2)=>count()])                      % start?hop=0({1,3,5,7}).mod(2).group([skip(2)=>count()])",
            "{1,1,2,2,3,3}.plus(1).mean?hop=2()                              % start?hop=0({1,1,2,2,3,3}).plus(1).mean()",
            "{1,1,2}.repeat?<=int{*}(code=>plus(1),until=>loop()?>3)         % {1,1,2}.repeat?<=int{*}&hop=0(code=>plus(1),until=>loop()?>3)",
            "{1,1,2}.repeat?<=int{*}&hop=2(code=>plus(1),until=>loop()?>3)   % {1,1,2}.repeat?<=int{*}&hop=0(code=>plus(1),until=>loop()?>3)",
            // a counted member dealt alone keeps its address at the peer it is received at: the lane's cut gathers it as a bag
            // of one, and resolving the start of its tail cloned the bag onto the member with the bag's absent vid, so a
            // vertex a superstep dealt alone was no vertex there (SuperstepTraversalTest)
            "start({3}[a=>1]@h:V/5).repeat?<=rec{*}(code=>is(true),until=>loop()?>0) % start({3}[a=>1]@h:V/5).repeat?<=rec{*}&hop=0(code=>is(true),until=>loop()?>0)",
            // a step into a field is pure, so it floats into the lane, anchored at its member's address there
            "start({3}[a=>[b=>1]]@h:V/5).repeat?<=rec{*}(code=>rshift(a),until=>loop()?>0)  % start({3}[a=>[b=>1]]@h:V/5).repeat?<=rec{*}&hop=0(code=>rshift(a),until=>loop()?>0)",
    }, delimiter = '%')
    void test_conservation_a_bulked_seed_answers_as_at_home(final String program, final String home) {
        conserved(program, home);
    }

    /**
     * A URI'S >> READS THE MACHINE IT RUNS IN, so it is not pure and stays home (Marko, 2026-12-28: pure reads and writes
     * no state outside the stream): the uris below /rs/a and /rs/b are home's, the count after the traversal is dealt over
     * the peers, and its lanes count the traversal's uris, never the peers' own uri graphs, which hold none. A step whose
     * carrier the planner cannot see, the uris a rec's field holds (#) or a stream of a uri and a rec (a sum), floats only
     * where every contract of its op is pure, so the traversal stays home there too (review, 2026-12-28). The data is
     * written on this machine, where the peers are connected: a {@code @TestData} frame connects none. Each row: the
     * program % its home twin % what both return.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{</rs/a>,</rs/b>}.rshift().count()                       % start?hop=0({</rs/a>,</rs/b>}).rshift().count()                       % 3",
            "{[k=></rs/a>],[k=></rs/b>]}.rshift(k).rshift().count()   % start?hop=0({[k=></rs/a>],[k=></rs/b>]}).rshift(k).rshift().count()   % 3",
            "{</rs/a>,[k=>1]}.rshift().count()                        % start?hop=0({</rs/a>,[k=>1]}).rshift().count()                        % 3",
    })
    void test_conservation_a_uri_traversal_reads_at_home(final String program, final String home, final String result) {
        ObjmtronSerializer.parse("/rs/a/x -> 1").apply();
        ObjmtronSerializer.parse("/rs/a/y -> 2").apply();
        ObjmtronSerializer.parse("/rs/b/z -> 3").apply();
        conserved(program, home);
        checkCodeParseApply(LOG, program, result);
    }

    /**
     * A REFERENCE A REC STORES IS READ WHERE THE STEP THAT REACHES IT RUNS (Marko, 2026-12-28: "refs don't resolve before
     * shipping"): a step into a rec the stream carries is pure, so it runs in the lanes, and the {@code !*} reference it
     * reaches reads the lane's peer, which holds nothing at /rs/ref, where home holds 5.
     */
    @Test
    void test_a_stored_reference_is_read_where_the_step_runs() {
        ObjmtronSerializer.parse("/rs/ref -> 5").apply();
        final String seed = "{[i=>1,r=>!*/rs/ref],[i=>2,r=>!*/rs/ref],[i=>3,r=>!*/rs/ref],[i=>4,r=>!*/rs/ref]}";
        final String program = seed + ".rshift(r).count()";
        final Code planned = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(program)).asCode();
        assertTrue(distributes(planned.insts()), "the step into the recs must ship, or the row tests nothing: " + planned);
        checkCodeParseApply(LOG, "start?hop=0(" + seed + ").rshift(r).count()", "4");
        checkCodeParseApply(LOG, program, "0");
    }

    /**
     * A POINT ON THE CUT IS CONSERVED (the arrival review, 2026-11-22): {@code r{c}} answers {@code {c}} copies of
     * {@code r}'s answer, so no lane carries the point and home's combiner does. A self-combining fold re-applies the
     * cut as written; a derived combiner ({@code count ↦ sum}) and a lifted one ({@code mean}) take the point onto
     * their own last instruction. Sharded, {@code count{2}()} answered 4 and {@code mean{2}()} 2.5, where home
     * answers {@code {2}4} and {@code {2}2.5}. Each row: the program % its home twin.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}.sum{2}()      % start?hop=0({1,2,3,4}).sum{2}()",
            "{1,2,3,4}.count{2}()    % start?hop=0({1,2,3,4}).count{2}()",
            "{1,2,3,4}.mean{2}()     % start?hop=0({1,2,3,4}).mean{2}()",
            // the pointwise chain carries the point on its select; the K absorb on kmerge, the select after it
            "{1,2,3,4}.group{2}([mod(2)=>sum()])             % start?hop=0({1,2,3,4}).group{2}([mod(2)=>sum()])",
            "{4,1,3,2}.order{2}(neg())==[_]{1}               % start?hop=0({4,1,3,2}).order{2}(neg())==[_]{1}",
            // a home lane runs in this JVM, where nothing drops the point but the lane's own unpointed cut
            "start?place=[local,peer]({1,2,3,4,5,6}).plus(1).sum{2}()   % start?hop=0({1,2,3,4,5,6}).plus(1).sum{2}()",
    }, delimiter = '%')
    void test_conservation_a_point_on_the_cut_answers_as_at_home(final String program, final String home) {
        conserved(program, home);
    }

    /**
     * THE COMPILER SWEEP, PLACED (Marko, 2026-12-02): each {@link CompilerSweepTest} case over several members of a kind
     * a lane recombines (int, real, rec) answers what its home twin answers, which states ?hop=0 on its start, in two
     * forms: as written, which law_shard deals to the peers, and moved to peer 1 between the step and the fold, which
     * ships the fold typed. A fail answers a fail and a hang a hang, and a case that answers otherwise names each form
     * that did, with what it answered. A case that answers at home must distribute as written, or it compares home with
     * home. A step that reads a JVM's path is left out: /usr/… is each JVM's own, so a lane reads its peer's.
     */
    static Stream<CompilerSweepTest.Case> placedSweep() {
        return CompilerSweepTest.cases().filter(sweep -> !sweep.one() && !sweep.step().contains("*<")
                && Set.of("int", "real", "rec").contains(sweep.kind().type()));
    }

    @ParameterizedTest
    @MethodSource("placedSweep")
    void test_conservation_every_form_of_a_sweep_case_answers_as_at_home(final CompilerSweepTest.Case sweep) {
        named(NUMBERS, () -> {
            final String fold = sweep.fold() + "()";
            final Outcome home = Outcome.of(sweep.chain("start?hop=0(" + sweep.values() + ")", "", fold));
            final List<String> otherwise = new ArrayList<>();
            if (null == home.failure()) {
                final Code planned = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(sweep.toString())).asCode();
                if (!distributes(planned.insts()))
                    otherwise.add("as written, it does not distribute: " + planned);
            }
            for (final String form : List.of(sweep.toString(), sweep.chain(sweep.values(), ".move(<" + NUMBERS.getFirst() + ">)", fold))) {
                final Outcome outcome = Outcome.of(form);
                if (!outcome.same(home))
                    otherwise.add(form + " ==> " + outcome);
            }
            checkEquality(LOG, str(""), str(otherwise.isEmpty() ? "" : "at home ==> " + home + "\n  " + String.join("\n  ", otherwise)), true);
        });
    }

    /**
     * The program distributes, and answers what its home twin does.
     */
    private void conserved(final String program, final String home) {
        final Code planned = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(program.trim())).asCode();
        assertTrue(distributes(planned.insts()), "the program must distribute, or the row tests nothing: " + planned);
        checkEquality(LOG, Machine.evaluate(Machine.parse(home.trim()).asCode()),
                      Machine.evaluate(Machine.parse(program.trim()).asCode()), true);
    }

    /**
     * Whether a chain fans out: a branch or a partition, or one inside a repeat's code (law_bsp's superstep) or an
     * argument.
     */
    private static boolean distributes(final List<Inst> insts) {
        return insts.stream().anyMatch(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()) || PARTITION_INST_TID.equals(inst.tid().basePath())
                || (REPEAT_INST_TID.equals(inst.tid().basePath()) && inst.arg(f(CODE), 1).isCall()
                && distributes(inst.arg(f(CODE), 1).asCall().insts()))
                || inst.args().elements().anyMatch(arg -> arg.isCall() && distributes(arg.asCall().insts())));
    }

    /**
     * P -- computed seeds: [0, n) = ⊎_i index_i. Needs {@code ?split=index}: ship a count and an RNG seed per
     * peer and NO data at all (O(1) message per peer).
     */
    @Test
    void test_P_computed_seeds() {
        LOG.warn("menu row P (computed seeds) currently not implemented");
    }

    /**
     * Q -- monad migration: authority(m) — ship the monad, not the value. C per step, so the continuation
     * ships instead of the value.
     */
    @Test
    void test_Q_monad_migration() {
        LOG.warn("menu row Q (monad migration) currently not implemented");
    }

    /**
     * R -- durable results: id : partial ↦ address. Needs the {@code space} structure plus a
     * {@code shard_result::[authority, round, status, value]} rec written at an addressed result space.
     */
    @Test
    void test_R_durable_results() {
        LOG.warn("menu row R (durable results) currently not implemented");
    }

    /**
     * U -- profile collation: p̂(a ⊎ b) = p̂(a) ⊕ p̂(b). A report is a commutative monoid (its places index by machine,
     * its figures add or fold), so a profile distributes for the same reason A does: each lane ends in
     * {@code profile()} and answers its own report, and the master answers ONE profile_report::T, its own run timed around
     * the branch (so its apply holds the gather wait no lane can report), with each lane's report under {@code place},
     * keyed by the place it was dealt to, named as the topology names it ({@code //localhost:<port>} here, where this
     * machine names its peers nothing).
     * <p>
     * THE REWRITE FORM IS ONE INSTRUCTION: the plan ends the master's run in a bare {@code profile_collate()}, and the
     * {@code profile_analysis} rule captures the run before it and mints the collator over it. What the collator
     * captured must END IN THE BRANCH: were the analysis to run before {@code law_shard}, it would capture the
     * undistributed chain (start, plus, sum) and describe a computation that never happened, in a report well formed
     * either way. Only the rewriter orders the two rules (the capture rule's ?zindex runs it last), and this assertion is what notices.
     * <p>
     * THE RESULT IS THE NEST'S SHAPE, folded bottom-up as each node collates: the depth, the leaves (how many, and the
     * objs their runs carried, a coefficient sum, so the bulked {@code {2}3} counts twice) and the places per level.
     * Every axis a run factors collates: the seed's members, a computed bag the branch deals, and the run axis's
     * unrolls (V), where a lane's objs are the terms it unrolled. The format, the user's {@code >>format}, opens with
     * the master's header, leads with the summary over the root's places, and names every place.
     * <p>
     * THE TREE IS E's (and {@link TreeShardTransportTest}'s). These rows state no budget, so every lane the root ships is
     * a leaf: the plan states {@code ?hop=0} on each lane's place, no budget left, so the peer it is received at runs the lane
     * as the leaf the plan made it instead of re-planning it over its own places. A route key that names a place keeps
     * its qualifiers as its lane's place ({@code PartitionInst}), which is what carries that budget to the receiving
     * peer. A computed seed's lanes are dealt by the partition when it runs, so each is seeded with its share; each is a
     * leaf either way. This machine listens on nothing, so it has no local place ({@code ?place=[local,peer]} ships both
     * lanes to the peers) and none of its own lanes can be an interior node.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the star: two peers, a part each. Sixteen members, as a hash deals by content over the forked peers' ports:
            // it opens both lanes but in one placement of 2^15
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16}.plus(10).sum().profile() % /m/inst/profile_collate() % [depth=>1,leaf=>[count=>2,c_sum=>16],level=>[2]]",
            // a computed seed: a filter handed an effect stays home (A's row), so the master's run is start.is.partition,
            // and the partition deals the survivors by hash when it runs -- each peer profiles its share as the leaf the
            // plan made it (no budget, ?hop=0), and the sixteen survivors are conserved
            "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18}.is(print(_).gt(2)).sum().profile() % /m/inst/profile_collate() % [depth=>1,leaf=>[count=>2,c_sum=>16],level=>[2]]",
            // the run axis (V): one seed copied to both lanes, the unrolls {0,3} split by work, so a leaf's objs are the
            // terms it unrolled (3 and 1), not the one seed its start answers
            "start(0).{0,3}plus(1).sum().profile()             % /m/inst/profile_collate() % [depth=>1,leaf=>[count=>2,c_sum=>4],level=>[2]]",
    }, delimiter = '%')
    void test_U_profile_collation(final String code, final String expectedRewriteForm, final String expectedResult) {
        // COLUMN 2 -- THE REWRITE FORM: the collator alone, over the master's run, which ends in the branch
        final Code compiled = Machine.parse(code).asCode().rewrite().asCode();
        checkEquality(LOG, lst(Machine.parse(expectedRewriteForm).asCode().insts().stream().map(inst -> (Obj) uri(inst.tid().basePath())).toList()),
                      lst(compiled.insts().stream().map(inst -> (Obj) uri(inst.tid().basePath())).toList()), true);
        final Inst layout = compiled.insts().getFirst().arg(0).asCode().insts().getLast();
        checkEquality(LOG, bool(true), bool(BranchInst.isLayout(layout)), true);
        // COLUMN 3 -- THE NEST: one profile_report::T at the root, the master's own run ending in its branch
        final Rec report = Machine.evaluate(Machine.parse(code).asCode()).asRec();
        checkEquality(LOG, uri(PROFILE_REPORT_TID), uri(report.tid().basePath()), true);
        checkEquality(LOG, uri(layout.tid().basePath().name()), report.at(uri(PER_INST)).elements().reduce((a, b) -> b).orElseThrow().asRec().at(uri(NAME)), true);
        // THE FIGURES: the leaves are the master's two lanes -- the plan states no budget, so no place below it re-plans
        // a lane -- and the objs they carried are the sixteen survivors, conserved by the collation
        checkEquality(LOG, ObjmtronSerializer.parse(expectedResult.trim()), rec(
                uri(DEPTH), report.at(uri(DEPTH)),
                uri(LEAF), rec(uri(COUNT), report.at(uri(f(LEAF).extend(COUNT))), uri(C_SUM), report.at(uri(f(LEAF).extend(C_SUM)))),
                uri(LEVEL), lst(report.at(uri(LEVEL)).elements().map(level -> (Obj) level.asRec().at(uri(COUNT))).toList())), true);
        // EVERY PLACE AT EVERY LEVEL: a profile_report::T keyed by the machine that made it, naming its machine, its insts and
        // its stages; the critical path starts at one of the root's places
        final List<Rec> nest = new ArrayList<>(List.of(report));
        final List<Obj> named = new ArrayList<>();
        for (int i = 0; i < nest.size(); i++) {
            final Obj places = nest.get(i).at(uri(PLACE));
            if (!places.isNoObj())
                places.asRec().<Rel>elements().forEach(place -> {
                    // A PLACE IS NAMED AS THE TOPOLOGY NAMES ITS LANE (Marko, 2026-11-22): //name or //host:port, never
                    // the path-encoded machine (booger//633589)
                    checkEquality(LOG, bool(true), bool(place.first().uriValue().toString().startsWith("//")), true);
                    named.add(place.first());
                    checkEquality(LOG, bool(true), bool(place.second().asRec().at(uri(INSTS)).isInt()), true);
                    checkEquality(LOG, bool(true), bool(place.second().asRec().at(uri(f(STAGE).extend(APPLY).extend(MIN))).isReal()), true);
                    nest.add(place.second().asRec());
                });
        }
        checkEquality(LOG, bool(true), bool(report.at(uri(PLACE)).asRec().<Rel>elements()
                                                    .anyMatch(place -> place.first().equals(report.at(uri(PATH)).elements().findFirst().orElseThrow()))), true);
        // the root's places are the two peers it deals to, by the names this machine calls them (it names them nothing)
        checkEquality(LOG, bool(true), bool(report.at(uri(PLACE)).asRec().<Rel>elements().map(place -> place.first().toString())
                                                    .allMatch(key -> key.equals("//localhost:" + cluster.node(1).authority().port()) || key.equals("//localhost:" + cluster.node(2).authority().port()))), true);
        // THE FORMAT, as a user asks for it: every place's machine, and the summary over the root's places
        final Obj format = Machine.evaluate(Machine.parse(code + ">>format").asCode());
        LOG.debug("profile of %s: %s", code, format);
        checkEquality(LOG, bool(true), bool(format.isStr()), true);
        named.forEach(key -> checkEquality(LOG, bool(true), bool(format.strValue().contains(key.toString())), true));
        for (final String line : List.of("master", "gathered in", "straggler", "imbalance", "efficiency", "tree", "critical"))
            checkEquality(LOG, bool(true), bool(format.strValue().contains(line)), true);
    }

    /**
     * AN ABSENT SELECTOR IS ADMITTED, SO THE ARGLESS {@code order()} SHARDS AS {@code order(_)} DOES. The {@code ?decq}
     * claim for {@code order} declares the derivation {@code order(B{?}) ↦ split([id]).kmerge(B{?})}: a call passing no
     * selector binds {@code B} to noobj, which {@code B{0,1}} admits (Marko 2026-11-08: a default is coefficient
     * admission, not an arity-keyed claim), so {@code Law.Helper.combiner} reads {@code kmerge()} off the derivation and
     * the vertex gets its {@code law_shard} out-edge. A passed selector is carried into the merge: the {@code neg()} row's
     * runs are descending, and a {@code kmerge} merging them in natural order would interleave them. Declaring
     * {@code order} self-combining would still be UNSOUND: the master would sort the sorted lsts instead of merging their
     * runs.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5}.plus(10).order(_)                               % branch().kmerge()                        % [11,12,13,14,15]",
            "{1,2,3,4,5}.plus(10).order()                                % branch().kmerge()                        % [11,12,13,14,15]",
            "{1,2,3,4,5}.plus(10).order(neg())                           % branch(start().plus(10).order(neg()),start().plus(10).order(neg())).kmerge(neg())         % [15,14,13,12,11]",
            //"{1,2,3,4,5}.plus(10).order(neg()).select({5}plus(1)).sum()  % branch().kmerge().select().sum()         % [15,14,13,12,11]",
            "{1,2,3,4,5}.plus(10).order(neg()).merge().plus(1).sum()     % branch(start().plus(10).order(),start().plus(10).order()).kmerge().merge().partition().sum()                                                  % 70",
            // a lane's sorted lst is one run, whatever its members are: kmerge merges the runs, so the recs a lane sorted
            // come home recs. Reading each run's members as runs, it opened every rec into its entries, [a=>3,c=>2,b=>1]
            "{[a=>3],[b=>1],[c=>2]}.order(rng().neg())                   % branch().kmerge()                        % [[a=>3],[c=>2],[b=>1]]",
            // the wiki-graph crawler's in-degree top-k (2026-12-25): a keyed count of the placed graph, its rec split into
            // a rec per key and sorted by count. Each lane keeps its first rec, and the merge keeps the first of theirs
            "*/d/g/+.group([_=>count()]).-<.order(rng().neg())==[_]{1}   % branch().sum().select().split().partition().kmerge().select()   % [[lop=>3]]",
    }, delimiter = '%')
    void test_order_recombines_with_or_without_a_selector(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * A COPY AT EVERY PLACE (Marko, 2026-12-02): this machine and peers 1 and 2 mount the same memspace, its /r/a routed
     * to {@code <//{1,2}/r/a>}, a route to places, and its /r/g placed by {@code hash(<//{1,2}>)}. Written once here,
     * the whole of /r/a is stored at each place, read there beside the network. A read here is served by one copy, never
     * the sum of the copies, while the sum of the places, written by the user, reads both. A LANE READS ITS OWN PLACE'S
     * COPY: the copies are made to differ, peer 1's josh=>peter and peer 2's josh=>vadas. Every row of /r/g points at josh, so each row of the product ends where its place's copy says,
     * where the one copy a plan bound at home would end every row at peer 1's.
     */
    @Test
    void test_X_a_copy_at_every_place_is_read_once() {
        final String route = "hash(<//{1,2}/r/g>)";
        final List<String> keys = List.of("marko", "josh", "peter", "vadas", "lop", "ripple");
        named(NUMBERS, () -> {
            final Rec space = new MRec(mutableMap(uri(PATTERN), uri(f("/r/#")), uri(ROUTE),
                                                  rec(uri(f("/r/g")), Machine.parse(route), uri(f("/r/a")), Machine.parse("<//{1,2}/r/a>"))),
                                       MEM_SPACE_TID, f("::mem/space/r"));
            memSpace.of(space, f("::mem/space/r"));
            try {
                for (int i = 1; i <= 2; i++)
                    checkEquality(LOG, jnt(1), cluster.node(i).eval(start_(space).count_()), true);
                checkCodeParseApply(LOG, "[josh=>peter].to(</r/a>).count()", "1");
                for (int i = 1; i <= 2; i++)
                    checkEquality(LOG, Machine.parse("[josh=>peter]"),
                                  cluster.node(i).eval(from_(f("/r/a?hop=0"))), true);
                checkCodeParseApply(LOG, "*/r/a", "[josh=>peter]");
                checkCodeParseApply(LOG, "*/r/a/josh", "peter");
                checkCodeParseApply(LOG, "*//{1,2}/r/a.count()", "2");
                cluster.node(2).eval(start_(uri(f("/r/a/josh?hop=0"))).ref_(uri(f("vadas"))));
                checkCodeParseApply(LOG, keys.stream().map(key -> key + "=>josh").collect(java.util.stream.Collectors.joining(",", "[", "]"))
                        + ".to(</r/g>).count()", "1");
                checkEquality(LOG, Machine.parse(keys.stream()
                                                         .map(key -> key + "=>josh=>" + (NUMBERS.getFirst().equals(Machine.evaluate(Machine.parse(
                                                                 "</r/g/" + key + ">.hash(" + route + ")").asCode()).uriValue().origin()) ? "peter" : "vadas"))
                                                         .collect(java.util.stream.Collectors.joining(",", "[", "]"))),
                              Machine.evaluate(Machine.parse("*/r/g * */r/a.sum()").asCode()), true);
            } finally {
                Machine.current().memory().removeSpace(f("::mem/space/r"));
            }
        });
    }

    /**
     * A PLACED ACCESS KEEPS ITS MARK ON THE WIRE (Marko, 2026-11-28): this machine and peers 1 and 2 mount the same
     * memspace, its /r/g placed by hash(<//{1,2}>). A key written here is sent to the place the hash gives it marked
     * placed (?hop=0), and that place stores it as its part rather than routing it again; a keyless read here gathers
     * the parts, each served from its place's own store. A place-qualified read is that place's part wherever the place
     * is, the network marking an access a function route places before it ships it (a write too), so *<//{1,2}/r/g> is the sum of
     * the parts and *</r/g> answers it too. A peer sent an access without the mark routes it again; the peers name no //1 or
     * //2, so here a lost mark is a refusal, never a loop. A ROUTE RUNS ON THE ACCESS (Marko, 2026-12-17), so the route
     * written hash(<//{1,2}>) * /r/g, the places times the set's path, keeps the same parts: the set, run on its every
     * entry, is at every place, where its text once named only /r/g, this machine's, and the whole was written here.
     */
    @ParameterizedTest
    @ValueSource(strings = {"hash(<//{1,2}/r/g>)", "hash(<//{1,2}>) * /r/g"})
    void test_X_a_routed_space_keeps_each_part_at_its_place(final String route) {
        final List<String> keys = List.of("marko", "josh", "peter", "vadas", "lop", "ripple");
        named(NUMBERS, () -> {
            // ONE SPACE AT EVERY PLACE: constructed here in Java (this machine's compiler takes no source), and sent to each
            // peer as a value, constructed there
            final Rec space = new MRec(mutableMap(uri(PATTERN), uri(f("/r/#")), uri(ROUTE), rec(uri(f("/r/g")), Machine.parse(route))),
                                       MEM_SPACE_TID, f("::mem/space/r"));
            memSpace.of(space, f("::mem/space/r"));
            try {
                for (int i = 1; i <= 2; i++)
                    checkEquality(LOG, jnt(1), cluster.node(i).eval(start_(space).count_()), true);
                checkCodeParseApply(LOG, "[marko=>1,josh=>2,peter=>3,vadas=>4,lop=>5,ripple=>6].to(</r/g>).count()", "1");
                final Set<fURI> held = new HashSet<>();
                for (int k = 0; k < keys.size(); k++) {
                    final fURI place = Machine.evaluate(Machine.parse("</r/g/" + keys.get(k) + ">.hash(" + route + ")").asCode()).uriValue().origin();
                    final int at = NUMBERS.indexOf(place) + 1;
                    held.add(place);
                    // the part sits in the place's own store, read there beside the network, and nowhere else
                    checkEquality(LOG, jnt(k + 1), cluster.node(at).eval(from_(f("/r/g/" + keys.get(k) + "?hop=0"))), true);
                    checkEquality(LOG, noobj(), cluster.node(3 - at).eval(from_(f("/r/g/" + keys.get(k) + "?hop=0"))), true);
                    checkCodeParseApply(LOG, "*<" + place + "/r/g/" + keys.get(k) + "?hop=0>", String.valueOf(k + 1));
                    checkCodeParseApply(LOG, "*/r/g/" + keys.get(k), String.valueOf(k + 1));
                    // a place-qualified read is that place's part, the network marking what it ships: the owner answers,
                    // the other place holds nothing of it
                    checkCodeParseApply(LOG, "*" + place + "/r/g/" + keys.get(k), String.valueOf(k + 1));
                    checkCodeParseApply(LOG, "*" + NUMBERS.get(2 - at) + "/r/g/" + keys.get(k), "noobj");
                }
                assertEquals(Set.copyOf(NUMBERS), held, "the keys reach both places");
                // a place-qualified write is that place's part too: stored at its place, and read back through the route
                final fURI marko = Machine.evaluate(Machine.parse("</r/g/marko>.hash(" + route + ")").asCode()).uriValue().origin();
                checkCodeParseApply(LOG, "7.to(<" + marko + "/r/g/marko>)", "7");
                checkCodeParseApply(LOG, "*/r/g/marko", "7");
                final Obj whole = Machine.evaluate(Machine.parse("*/r/g").asCode());
                checkEquality(LOG, Machine.evaluate(Machine.parse("*//{1,2}/r/g.sum()").asCode()), whole, true);
                assertEquals(keys.size(), whole.stream().mapToLong(part -> part.asRec().elements().count()).sum());
            } finally {
                Machine.current().memory().removeSpace(f("::mem/space/r"));
            }
        });
    }

    /**
     * A BAG IS WRITTEN WHOLE AT ITS PLACE (Marko, 2026-11-30): to() is applied to one obj at a time, so a value of several
     * shipped as to() left its place only its last member, and a -> of it was refused. Shipped by the barrier call a bag
     * is written by (Network.Helper.to), a peer stores it whole, as a local write does: by ->, by to?uri{*}<=uri{*}, and
     * through a routed space, where the graph traversal rings article's g, its rows bags of names, sits at the places
     * hash() gives its keys and folds back whole.
     */
    @Test
    void test_X_a_bag_is_written_whole_at_its_place() {
        final String route = "hash(<//{1,2}/r/g>)";
        named(NUMBERS, () -> {
            checkCodeParseApply(LOG, "//1/n/bag -> {lop,vadas,josh}", "{lop,vadas,josh}");
            checkCodeParseApply(LOG, "*//1/n/bag", "{lop,vadas,josh}");
            checkCodeParseApply(LOG, "{lop,ripple}.to?uri{*}<=uri{*}(<//2/n/bag>)", "{lop,ripple}");
            checkCodeParseApply(LOG, "*//2/n/bag", "{lop,ripple}");
            final Rec space = new MRec(mutableMap(uri(PATTERN), uri(f("/r/#")), uri(ROUTE), rec(uri(f("/r/g")), Machine.parse(route))),
                                       MEM_SPACE_TID, f("::mem/space/r"));
            memSpace.of(space, f("::mem/space/r"));
            try {
                for (int i = 1; i <= 2; i++)
                    checkEquality(LOG, jnt(1), cluster.node(i).eval(start_(space).count_()), true);
                checkCodeParseApply(LOG, "[marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop].to(</r/g>).count()", "1");
                checkCodeParseApply(LOG, "*/r/g/marko", "{lop,vadas,josh}");
                checkCodeParseApply(LOG, "*/r/g/josh", "{lop,ripple}");
                checkCodeParseApply(LOG, "*/r/g/peter", "lop");
                checkCodeParseApply(LOG, "*/r/g.sum?rec<=rec{*}()", "[marko=>{lop,vadas,josh},josh=>{lop,ripple},peter=>lop]");
            } finally {
                Machine.current().memory().removeSpace(f("::mem/space/r"));
            }
        });
    }

    /**
     * M(1) ON A ROUTED GRAPH, ROWS STAY WHERE THEY ARE (Marko, 2026-11-30): this machine and peers 1 and 2 mount the
     * same memspace (the test peer boot), its /d/g placed by hash(<//{1,2}>), and the graph traversal rings article's g
     * is written here once (startPeers), each row going whole to the place its key's name hashes to: josh's to peer 1,
     * marko's and peter's to peer 2, so marko's traversals through josh cross places. The plain product of the routed graph,
     * with no branch or partition written, runs at the places: its seed is the graph's parts, each owner reading its own
     * part (marked placed, or an owner would gather every part and count each traversal once per owner), and its right factor
     * is the whole graph read by address, pure_from of the aligned parts, peer 2 reading peer 1's part. The product is
     * one rec per part, and sum() adds them to g * g. A block times a block runs where the left one lives and reads the
     * right one by address, and a keyed read is its one part, read at the place its key hashes to. An alias, a name bound
     * to an auto reference (dg -> |!*</d/g>), plans as the read it names. A placed argument is joined where its parts
     * live (law_parts): the whole graph, one rec, is copied to each place, which joins it with the rows it owns
     * (A(Δ_p A)); a stream of edges is routed, each to the place holding its end vertex's row ((AΔ_p)(Δ_p A)); and capped
     * with ;, the traversals stay at the place that answered them. explain()>>equation is the expression as written = the
     * plan that runs. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "*//1/d/g                                                                            % [josh=>{lop,ripple}]",
            "*//2/d/g                                                                            % [marko=>{lop,vadas,josh},peter=>lop]",
            "*/d/g * */d/g.sum()                                                                 % [marko=>[josh=>{lop,ripple}]]",
            "*/d/g * */d/g.sum().explain()>>format.has('pure_from').count()                      % 1",
            "*/d/g * */d/g.sum().explain()>>format.has('</d/g[?]hop=0>').count()                 % 1",
            // a lane's steps state the types this machine typed them with, its run step's as its fold's
            "*/d/g * */d/g.sum().explain()>>format.has('mult[?]rec<=rec').count()                % 1",
            // the places named by address read their parts too: each traversal once, where an unplaced lane read counted
            // marko's traversals at both places, {2}(josh=>lop)
            "*//{1,2}/d/g * *//{1,2}/d/g.sum()                                                   % [marko=>[josh=>{lop,ripple}]]",
            "*//2/d/g * *//1/d/g                                                                 % [marko=>[josh=>{lop,ripple}]]",
            // peer 1's row, josh's, ends at software, so its rows of the square are the rec sum's zero (folded by the
            // typed sum, whose seed is [=>]: an mcp peer answers a bare empty rec as noobj)
            "*//1/d/g * */d/g.sum?rec<=rec{*}()                                                  % [=>]",
            "*/d/g/marko.count()                                                                 % 3",
            "*/d/g/marko.count().explain()>>format.has('</d/g/marko[?]hop=0>').count()           % 1",
            // a key branch is two keys, each read at its own place (hashed whole it named one place, and that lane read
            // only the key it held), and a templated key is placed when it is read
            "*</d/g/{marko,josh}>.count()                                                        % 5",
            "*</d/g/{marko,josh}>.count().explain()>>format.has('</d/g/josh[?]hop=0>').count()   % 1",
            "{marko,josh}.map(*</d/g/${_}>).count()                                              % 5",
            // AN ALIAS READS WHAT IT NAMES: the alias's square is the routed graph's, placed; an alias of this machine's
            // data stays home and one of an addressed read floats, as the reads they name do; a name bound to a value is
            // no alias
            "*dg * *dg.sum()                                                                     % [marko=>[josh=>{lop,ripple}]]",
            "*dg * *dg.sum().explain()>>format.has('pure_from').count()                          % 1",
            "*dg * *dg.sum().explain()>>format.has('</d/g[?]hop=0>').count()                     % 1",
            "{1,2,3,4}.plus(*nd.sum()).sum()                                                     % 70",
            "{1,2,3,4}.plus(*nd.sum()).sum().explain()>>format.has('pure_from').count()          % 0",
            "{1,2,3,4}.plus(*n1.sum()).sum()                                                     % 454",
            "{1,2,3,4}.plus(*n1.sum()).sum().explain()>>format.has('pure_from').count()          % 1",
            "{1,2}.plus(*dv).sum()                                                               % 13",
            // A PLACED ARGUMENT IS JOINED WHERE ITS PARTS LIVE (law_parts)
            "*/d/g.sum() * */d/g.sum()                                                           % [marko=>[josh=>{lop,ripple}]]",
            // a placed set's product is one rec, its places' traversals joined at home, and a step that does not distribute over
            // that join reads the set at home, folded (Marko, 2026-12-02: "*g * *g shouldn't require sum()")
            "*/d/g * */d/g                                                                       % [marko=>[josh=>{lop,ripple}]]",
            "*/d/g.sum() * */d/g                                                                 % [marko=>[josh=>{lop,ripple}]]",
            "*/d/g * */d/g.explain()>>format.has('sum +rec[{][*][}]::T +rec::T').count()           % 1",
            "*/d/g.count()                                                                       % 1",
            "*/d/g.sum() * */d/g.sum().explain()>>format.has('mult[(][*]</d/g[?]hop=0>').count() % 1",
            "*de * */d/g.sum()                                                                   % [marko=>[josh=>{lop,ripple}]]",
            "*de * */d/g.sum().explain()>>format.has('partition').count()                        % 1",
            "*//1/n/w2                                                                           % [marko=>[josh=>{lop,ripple}]]",
            // THE EQUATION A PLAN REALIZES: a placed part Δₚg, the whole read by address g, rendered by >>format; a block
            // product is one lane, its place's term, each part indexed by the name the network calls its place (marko's
            // row at //2, josh's at //1), never by the lane's position; a lone lane's fold sums what it answers; and the
            // plan lays out a lane, so >>format renders the equation though the plan is x as written
            "*/d/g * */d/g.sum().explain()>>equation                                             % 'Σ(g·g) = Σₚ Σ((Δₚg)·g)'",
            "*/d/g * */d/g.sum().explain()>>desc>>rewrite>>equation                              % 'Σ(g·g)'",
            "*de * */d/g.sum().explain()>>equation                                               % 'Σ(de·g) = Σₚ (de·Δₚ)·(Δₚg)'",
            "*/d/g.sum() * */d/g.sum().explain()>>equation.has('^Σ[(]Σ[(]g[)]·g[)] = ').count()  % 1",
            "*/d/g * */d/g.sum().explain()>>format.has('Σ[(]g·g[)] = Σₚ').count()                % 1",
            "*//2/d/g * *//1/d/g.explain()>>equation                                             % '(Δ₂g)·(Δ₁g)'",
            "*//2/d/g * *//1/d/g.sum().explain()>>equation                                       % 'Σ((Δ₂g)·(Δ₁g))'",
            "*//2/d/g * *//1/d/g.explain()>>format.has('[(]Δ₂g[)]·[(]Δ₁g[)]').count()            % 1",
            // a step's span is in the equation: a run of mult is its argument's power, a range the sum g^[0,10]
            "*/d/g.{0,10}mult(*/d/g).merge().split().count().explain()>>equation                % '(((g·g^[0,10]).merge()).split()).count() = Σₚ ((((g·g^[0,10]).merge()).split())ₚ).count()'",
            // THE CONVERSE OF A ROUTED READ INSIDE AN ARGUMENT (2026-12-02): the whole graph is read by address as
            // pure_from of its parts, and a converse after it is typed only when it runs, so mult binds by its lhs
            "*/d/g.mult(*/d/g.conv()).sum()                                                  % *de.sum().mult(*de.sum().conv())",
            "*/d/g.mult(*/d/g.conv()).sum().explain()>>format.has('pure_from').count()       % 1",
            // the shuffle's step: each lane reads its own rows and its own part of the inbox, both marked placed
            "*/d/c.conv() * */i/w1.explain()>>format.has('[*]</d/c[?]hop=0>[.]conv').count()        % 1",
            "*/d/c.conv() * */i/w1.explain()>>format.has('mult[(][*]</i/w1[?]hop=0>').count()       % 1",
            // rows another hash deals (/q weighs //1 a hundred times //2) are not joined where they are: a vertex's row
            // and its inbox entry part ways, so the product is planned as a copy and answers what home computes
            "*/q/c.conv() * */i/w1                                                           % *cl.conv().mult(*cl.conv())",
            // a lane reads in its read's place, so it carries the read's copies (Marko, 2026-12-11)
            // twice the record is the record plus itself: the count is received at its arrows
            "*({2}</d/g>) * */d/g.sum()                                   % *de.sum().mult(*de.sum()).plus(*de.sum().mult(*de.sum()))",
            "*({2}</q/c>).conv() * */i/w1                                 % *cl.conv().mult(*cl.conv()).plus(*cl.conv().mult(*cl.conv()))",
            // ... on either read of a colocated join's lanes (Parts) and of a placed join's
            "*({2}</d/c>).conv() * */i/w1                                 % *cl.conv().mult(*cl.conv()).plus(*cl.conv().mult(*cl.conv()))",
            "*/d/c.conv() * *({2}</i/w1>)                                 % *cl.conv().mult(*cl.conv()).plus(*cl.conv().mult(*cl.conv()))",
            "*de * *({2}</d/g>).sum()                                     % [marko=>[josh=>{{2}lop,{2}ripple}]]",
            "*/q/c.conv() * *({2}</i/w1>)                                 % *cl.conv().mult(*cl.conv()).plus(*cl.conv().mult(*cl.conv()))",
            // ... and a peer's read of a placed address, its call rebuilt placed (Network.Helper.AtPeer)
            "*({2}<//1/d/g>)                                              % {2}[josh=>{lop,ripple}]",
            // A COUNTED READ IS PLACED AS ITS ADDRESS IS (Space.Helper.placement): its parts carry the count to the
            // places the uncounted read reaches, a keyed read shipped to its owner and a join kept in each place's lanes
            "*({2}</d/g/marko>).count()                                   % 6",
            "*({2}</d/g/marko>).count().explain()>>equation               % '2marko.count() = Σ((Δ₂2marko).count())'",
            "*</d/g/{{2}marko,josh}>.count()                              % 8",
            "*</d/g/{{2}marko,josh}>.count().explain()>>equation          % '(2marko+josh).count() = (Δ₂2marko).count() + (Δ₁josh).count()'",
            "*({2}</d/g>) * */d/g.sum().explain()>>equation               % 'Σ(2g·g) = Σₚ Σ((Δₚ2g)·g)'",
    })
    void test_M_rows_stay_on_a_routed_graph(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M, A PART WITH NO ROWS FOLDS ITS SEED (Marko, 2026-12-02): /d/h holds marko's row alone (startPeers), so its part at
     * //1 is empty. A lane ships its steps as written and typed as this machine typed them ("type the post-parse code::T
     * instructions, just don't rewrite them"), so //1 folds its part with the rec sum home recombines with, and an empty
     * part answers that sum's seed, the empty rec. Untyped, the empty lane resolved its sum from nothing, the int
     * overload by registration order, and home's rec sum refused its 0 ("unable to convert int::T to rec::T"); so did a
     * sum the user typed, as a lane dropped the caller's own ?<= with the signature it was resolved to. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*//1/d/h                                                               % noobj",
            "*//2/d/h                                                               % [marko=>josh=>lop]",
            "*/d/h.sum()                                                            % [marko=>josh=>lop]",
            "*/d/h.sum?rec<=rec{*}()                                                % [marko=>josh=>lop]",
            "*/d/h.conv().sum()                                                 % [lop=>[josh=>marko]]",
            "*/d/h.sum().explain()>>format.has('sum[?]rec<=rec').count()            % 1",
            "*/d/h.conv().sum().explain()>>format.has('conv[?]rec').count() % 1",
    })
    void test_M_a_part_with_no_rows_folds_its_seed(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M, THE POWERS STAY WHERE THEIR ROWS ARE (Marko, 2026-12-01): (Δ_p A^(t)) A = Δ_p A^(t+1), so a place's rows of every
     * power are where its rows of A are. c is g with ripple => marko, so its traversals go on, and each step is a plain product
     * of placed data capped with ; (startPeers): every place multiplies its rows of the last power by c, read by address,
     * and writes its rows of the next where they are, the write in the lanes, and home only starts the step. Each power
     * the places hold sums to the power as this machine computes it from cl, the same graph as a value, and a place's
     * rows of A^(3) are its rows of A times A twice. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/d/c2.sum()                          % *cl * *cl.sum()",
            "*/d/c3.sum()                          % *cl * *cl * *cl.sum()",
            "*/d/c4.sum()                          % *cl * *cl * *cl * *cl.sum()",
            "*//1/d/c3.sum()                       % *//1/d/c * *cl * *cl.sum()",
    })
    void test_M_powers_stay_where_their_rows_are(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M, THE SHUFFLE BETWEEN PLACES IS ROWS STAY IN THE CONVERSE (Marko, 2026-12-01): (WA){-1} = A{-1} W{-1} =
     * Σ_p (Δ_p A){-1} (Δ_p W{-1}). Reversed, a traversal is keyed by its end, so a write placed by row sends it to its end's
     * owner, and each place joins the converse of its own rows with the reversed traversals it holds (startPeers): josh's row
     * is at //1, so marko's traversal through josh to ripple is made at //1 and written at ripple's place, //2. Reversed back,
     * the traversals the places hold are c's powers as this machine computes them from cl. Each row: the expression % its
     * answer.
     * <p>
     * The planner runs each step as the plain product (Parts), and a traversal is written below the vertex that sent it as well
     * as its end, /i/&lt;step&gt;/&lt;end&gt;/&lt;sender&gt;, so ripple's traversal from josh is //2's /i/w2/ripple/josh.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*//1/i/w1/josh                        % marko",
            "*//2/i/w2/ripple/josh                 % marko",
    })
    void test_M_the_shuffle_between_places_is_rows_stay_in_the_converse(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M, THE SHUFFLE SUMS WHAT ARRIVES: reversed back, the traversals the places hold are c's powers, every traversal once. lop is
     * the one end both places reach (josh => lop at //1, marko => lop at //2), so both send it traversals, each below its own
     * sender in lop's inbox, /i/w2/lop/josh and /i/w2/lop/marko: no two places write one address, as a sender is extended
     * only at its own place, and the inbox read is every sender's traversals. (WA){-1} is a sum, and so is the inbox. Each row
     * reads an inbox as the planner reads a placed set, its places' parts folded, and reverses it back.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/i/w2.conv()                     % *cl * *cl.sum()",
            "*/i/w3.conv()                     % *cl * *cl * *cl.sum()",
    })
    void test_M_the_shuffle_sums_what_arrives(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M, A STEP CAPPED WITH ; WRITES IN THE LANES (Marko, 2026-12-01): a product of placed data capped with ; ships its
     * whole chain, the write and the cap included, so each place writes its rows of the next power where they are and
     * answers nothing: no traversal comes home. Uncapped, the write is an effect, which stays home and brings the traversals there.
     * Each row: the expression % its plan % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/d/c * */d/c.to(/d/cx);     % branch()           % noobj",
            // the shuffle's step: the converse of the rows placed as the inbox is joined where the rows are, each lane
            // reading its own rows and its own part of the inbox and ending in end(), so nothing is read or answered home
            "*/d/c.conv() * */i/w1.to(</i/w9/>);   % branch()   % noobj",
            // one rec times a placed set, capped: the lanes carry the write and its end(), so nothing follows the branch
            "*cl.sum() * */d/c.to(/d/cy);              % from().sum().branch()   % noobj",
            // THE RETURN HOME WINS (Marko, 2026-12-28): a capped run that starts before explain() stops there, so
            // explain() runs at home over the plan that deals plus(1) to the lanes (test_M_a_capped_explain_reports_the_lanes),
            // the cap after it. Carried into the lanes, explain() failed at every peer ("unable to locate inst-f
            // explain_report::T => /m/inst/explain/ext/topology") and the cap returned the fail
            "{1,2,3,4}.plus(1).explain();               % /m/inst/explain_analysis()./m/inst/explain/ext/topology()./m/inst/explain/equation().end()   % noobj",
            // ... and no run starts past the return home, capped or not: a cut after explain() (count()) shipped the
            // steps that read its report, a cutless capped run (print) the rest of the statement, and the report's
            // format, a Java body, does not travel. Both stay home, as written, past explain_analysis and its extensions
            "{1,2,3,4,5,6,7,8}.plus(1).gt(3).explain()>>format.has('branch').count();  % /m/inst/explain_analysis()./m/inst/explain/ext/topology()./m/inst/explain/equation().rshift().has().count().end()  % noobj",
            "{1,2,3,4}.explain()>>format.print();       % /m/inst/explain_analysis()./m/inst/explain/ext/topology()./m/inst/explain/equation().rshift().print().end()  % noobj",
    })
    void test_M_a_capped_step_writes_in_the_lanes(final String code, final String expectedRewriteForm, final String expectedResult) {
        named(NUMBERS, () -> checkCodeRewrite(LOG, code, expectedRewriteForm, expectedResult, true));
    }

    /**
     * THE RETURN HOME WINS FOR profile() TOO (Marko, 2026-12-28): the capped run stops at profile(), so the cap runs at
     * home after the analysis that nests the lanes' reports, each lane profiling its own plus(1). Carried whole into the
     * lanes, the cap was the lanes' and the plan ended in the branch.
     */
    @Test
    void test_M_a_capped_profile_stops_at_the_return_home() {
        named(NUMBERS, () -> {
            final String code = "{1,2,3,4}.plus(1).profile();";
            final Code planned = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code)).asCode();
            assertTrue(distributes(planned.insts()), () -> "the lanes run plus(1): " + planned);
            assertEquals(END_INST_TID, planned.insts().getLast().tid().basePath(), () -> "the cap runs at home: " + planned);
            checkCodeParseApply(LOG, code, "noobj");
        });
    }

    /**
     * ... AND explain() REPORTS THE LANES IT STOPS BEFORE: explain() runs nothing it explains, and its analysis holds the
     * plan before it by closure (mInstSet's explain_analysis), so the plan's top level is the analysis alone. The
     * report's rewrite stage is that plan, which reads branch where law_shard dealt plus(1) to the lanes and plus where
     * it did not.
     */
    @Test
    void test_M_a_capped_explain_reports_the_lanes() {
        named(NUMBERS, () -> {
            final Code planned = Machine.current().compiler().process().rewriter()
                    .apply(ObjmtronSerializer.parse("{1,2,3,4}.plus(1).explain();")).asCode();
            final List<Obj> stage = planned.insts().getFirst().apply(noobj()).asRec().at(uri(DESC)).asRec().at(uri(REWRITE))
                    .asRec().at(uri(PER_INST)).lstValue();
            assertTrue(stage.stream().anyMatch(step -> BRANCH_INST_TID.name().equals(step.asRec().at(uri(OP)).uriValue().toString())),
                       () -> "the lanes run plus(1): " + stage);
        });
    }

    /**
     * M ON A GRAPH PLACED BY VERTEX (Marko, 2026-12-01): the modern graph at g:, every element placed by its id at every
     * place (g:+ => hash(<//{1,2}>), the test peer boot), as a graph store keeps a vertex's out-edges with the vertex. So
     * a place's rows of the adjacency matrix are the out-edges of the vertices it is hashed, Δ_p A, read where they are.
     * g:V/1 and g:person/1 name one vertex at one location, its address written whole there as the location's relative
     * name (//1:::g:V/1, ruling 23, which //1 reads as its spaces bind g:), and a step read with its vertex runs there.
     * Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*g:V/1.count()                % 1",
            "*g:person/1.count()           % 1",
            "*g:V/1.out().count()          % 3",
            // every peer holds all of the graph, and each names itself, so a placed read of the whole keeps the share
            // its route places there: every vertex once, every edge once, and a traversal the place folds into one traversal
            // starts from its share, so every out-edge is traversed once, with its vertex
            "*g:V/+.count()                % 6",
            "*g:E/+.count()                % 6",
            "*g:V/+.outE().count()         % 6",
    })
    void test_M_a_graph_placed_by_vertex(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * M ON A GRAPH PLACED BY VERTEX, A WALK'S NEXT STEP RUNS WHERE ITS VERTEX LIVES: marko's traversals through josh.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*g:V/+.out().out().count()    % 2",
    })
    @Disabled("a vertex that traveled is a detached rec (person::[...]@g:V/1), which out() refuses as no graph element")
    void test_M_a_graph_placed_by_vertex_traversals_where_its_vertices_live(final String code, final String expected) {
        named(NUMBERS, () -> checkCodeParseApply(LOG, code, expected));
    }

    /**
     * V, A VID CROSSES THE WIRE IN ITS NETWORK FORM (open 7 of the location/data rulings, Marko 2026-12-10): an obj a
     * peer anchors comes home named by the peer's {@code ::net/host} over the transport it crossed, its data path kept,
     * where its own location would name this machine's data; a {@code *} read through a peer comes home with no vid, a
     * clone of its remote sibling; and a mutation through an {@code @} read writes back to its place across the network.
     * Every peer runs on this machine's host, so the peer's host name is this machine's.
     */
    @Test
    void test_V_a_vid_crosses_the_wire_in_its_network_form() {
        named(NUMBERS, () -> {
            checkCodeParseApply(LOG, "//1/n/wire/rec -> [a=>1,b=>2]", "[a=>1,b=>2]");
            final fURI vid = Machine.evaluate("move(<//1>).at(</n/wire/rec>).back()").vid();
            final String host = Machine.current().network().read(f(HOST)).uriValue().toString();
            // named at the listener the answer left peer 1 by, its scheme and port, or by the bare host where no
            // listener is known to carry it (an mcp tool's answer)
            final fURI named = null != vid && vid.hasPort()
                    ? protocol.endpoint(1).origin().host(host)
                    : fURI.Singleton.empty().host(host);
            checkEquality(LOG, uri(named), null == vid ? noobj() : uri(vid.path(List.of())), true);
            checkEquality(LOG, str("/n/wire/rec"), str(null == vid ? "" : vid.pathString()), true);
            checkCodeParseApply(LOG, "*//1/n/wire/rec.vid()", "noobj");
            checkCodeParseApply(LOG, "@//1/n/wire/rec>>b + 2; *//1/n/wire/rec", "[a=>1,b=>4]");
        });
    }

    /**
     * V, A MUTATION THROUGH THE NETWORK NAME WRITES BACK: the anchored answer comes home named by the peer's
     * {@code ::net/host} at its listener's port, while this machine connected the peer as {@code localhost}. The name is a
     * written form of this box at that port ({@link Network.Helper#sameService}), so the write reaches the peer it came from.
     * An answer named with no port (an mcp tool's, which cannot tell the listener that carries it) names no process, and
     * a mutation through it leaves the peer as it was.
     */
    @Test
    void test_V_a_mutation_through_the_network_name_writes_back() {
        named(NUMBERS, () -> {
            checkCodeParseApply(LOG, "//1/n/wire/back -> [a=>1,b=>2]", "[a=>1,b=>2]");
            final fURI vid = Machine.evaluate("move(<//1>).at(</n/wire/back>).back()").vid();
            checkCodeParseApply(
                    LOG,
                    "move(<//1>).at(</n/wire/back>).back()>>a + 2; *//1/n/wire/back",
                    null != vid && vid.hasPort() ? "[a=>3,b=>2]" : "[a=>1,b=>2]");
        });
    }
}
