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

package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.type.impl.MType;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.INT_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.MEM_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * the type-structure cache: memoization hits, invalidation on type-path
 * writes, no spurious invalidation on unrelated writes, and the router
 * rebind clearing a stale registry.
 */
@Isolated
public class TypeGraphTest extends AbstractMetatronTest {

    private static final fURI PROBE = f("/m/tgraphProbe");

    @BeforeAll
    public static void setup() {
        InstSet.importInstSet(MATH_ISA_TID, f("math"));
        Machine.current().memory().typeGraph();
    }

    @AfterEach
    public void cleanTypeGraph() {
        try {
            Machine.write(PROBE, noobj());
        } finally {
            Machine.current().memory().typeGraph().clear();
        }
    }

    @Test
    public void testMemoHit() {
        final TypeGraph graph = Machine.current().memory().typeGraph();
        final AtomicInteger resolves = new AtomicInteger(0);
        final Supplier<Type> resolve = () -> {
            resolves.incrementAndGet();
            return MType.T(f("int"));
        };
        final TypeGraph.Key key = new TypeGraph.Key(f("int").big(), null, null, null);
        final Type first = graph.memo(key, resolve);
        final Type second = graph.memo(key, resolve);
        assertSame(first, second, "the memo must hand back the cached instance: first= " + first + " second= " + second);
        assertEquals(1, resolves.get(), "a cached resolution must not re-run the resolver: resolves=" + resolves.get());
    }

    /**
     * A PROFILED LOOKUP IS COUNTED IN ITS PROFILE: each hit and miss is received in the analyzer the run is profiled into
     * (cache/hits, cache/misses), and a lookup outside the run is counted nowhere -- another thread's while the profile
     * is set, this thread's once it is not, and a lookup that bypasses the cache -- so the graph keeps no counters of
     * its own for one profile to reset under another.
     */
    @Test
    public void testProfiledLookupsCountIntoTheProfile() throws Exception {
        final TypeGraph graph = Machine.current().memory().typeGraph();
        // resolved once, up front: a resolver that traversed the graph itself would add lookups of its own to the counts
        final Type type = MType.T(f("int"));
        final TypeGraph.Key key = new TypeGraph.Key(f("int").big(), null, null, null);
        graph.memo(key, () -> type);
        final Analyzer profile = new BasicAnalyzer();
        Analyzer.PROFILE.set(profile);
        try {
            graph.memo(key, () -> type);    // a hit
            graph.clear();
            graph.memo(key, () -> type);    // a miss, cached again
            graph.memo(key, () -> type);    // a hit
            // a concurrent evaluation's hit is that evaluation's, not this run's -- and it did happen: its answer is
            // the cached type, so a lookup that threw on the other thread cannot pass for one that counted nowhere
            final FutureTask<Type> other = new FutureTask<>(() -> graph.memo(key, () -> type));
            new Thread(other).start();
            assertSame(type, other.get(5, TimeUnit.SECONDS), "the other thread's lookup ran, and hit");
            // a key that names nothing bypasses the cache, and a bypass is no lookup
            graph.memo(new TypeGraph.Key(null, null, null, null), () -> type);
        } finally {
            Analyzer.PROFILE.remove();
        }
        graph.memo(key, () -> type);        // outside the profile again
        final Analysis analysis = profile.analysis();
        assertEquals(2L, analysis.at(uri("cache/hits")).intValue(), "the profiled hits, and only those: " + analysis);
        assertEquals(1L, analysis.at(uri("cache/misses")).intValue(), "the profiled miss: " + analysis);
    }

    @Test
    public void testInvalidationOnTypeWrite() {
        final TypeGraph graph = Machine.current().memory().typeGraph();
        final AtomicInteger resolves = new AtomicInteger(0);
        // the parsed type carries its own (registered) path -- resolve and
        // watch through that path so the write below aliases a watched entry
        final Obj type = ObjmtronSerializer.parse("int::T@tgraphProbe");
        final fURI typePath = type.vid();
        final Supplier<Type> resolve = () -> {
            resolves.incrementAndGet();
            return MType.T(typePath);
        };
        final TypeGraph.Key key = new TypeGraph.Key(typePath.big(), null, null, null);
        graph.memo(key, resolve);
        assertEquals(1, resolves.get(), "first resolution must run the resolver");
        // register the type at the watched path -- the write must invalidate
        Machine.write(typePath, type);
        graph.memo(key, resolve);
        assertEquals(2, resolves.get(), "a write to the type path must force a re-resolution: resolves=" + resolves.get());
    }

    /**
     * a resolution of {@code type}, counted, that traversals no graph itself: one that resolved by naming the type would be
     * memoized in the graph of the machine the thread stands in, which would then watch the type for the graph asked
     */
    private static Supplier<Type> counted(final Type type, final AtomicInteger resolves) {
        return () -> {
            resolves.incrementAndGet();
            return type;
        };
    }

    /**
     * THE TYPE GRAPHS OF A MACHINE'S LEVELS ARE ONE CACHE (Marko, 2026-12-26: "please fix the type graph cache"): each
     * level keeps its own graph, and a write at an address takes back what any graph resolved there, whichever level
     * writes. A pushed machine's own write to an address once told no graph (MemoryUnion.write), a parent's write told
     * its own graph alone, and a child's told nothing above it.
     */
    @Test
    public void testAWriteAtAnyLevelTakesBackWhatEveryLevelResolved() {
        final Machine root = Machine.current();
        final Obj type = ObjmtronSerializer.parse("int::T@/tgraph/chain");
        final fURI address = type.vid();
        final TypeGraph.Key key = new TypeGraph.Key(address.big(), null, null, null);
        final Machine parent = root.push(f("~::chained::"));
        final Machine child = parent.push(f("~::child::"));
        try {
            final AtomicInteger theirs = new AtomicInteger(0);
            final AtomicInteger mine = new AtomicInteger(0);
            final AtomicInteger above = new AtomicInteger(0);
            child.memory().typeGraph().memo(key, counted(type.asType(), mine));
            parent.memory().typeGraph().memo(key, counted(type.asType(), above));
            // a pushed machine's own write takes back what it resolved, and what its parent did
            Machine.current(child);
            Machine.write(address, type);
            child.memory().typeGraph().memo(key, counted(type.asType(), mine));
            parent.memory().typeGraph().memo(key, counted(type.asType(), above));
            assertEquals(2, mine.get(), "the child's write takes back its own resolution");
            assertEquals(2, above.get(), "the child's write takes back its parent's");
            // a parent's write takes back what its child resolved, though the parent resolved nothing there since
            Machine.current(parent);
            Machine.write(address, type);
            child.memory().typeGraph().memo(key, counted(type.asType(), mine));
            assertEquals(3, mine.get(), "the parent's write takes back its child's resolution");
            // and a sibling's write takes it back too, through the parent both are pushed over
            final Machine sibling = parent.push(f("~::sibling::"));
            try {
                child.memory().typeGraph().memo(key, counted(type.asType(), mine));
                assertEquals(3, mine.get(), "nothing written since: the child's entry holds");
                Machine.current(sibling);
                Machine.write(address, type);
                child.memory().typeGraph().memo(key, counted(type.asType(), mine));
                assertEquals(4, mine.get(), "a sibling's write takes back the child's resolution");
                sibling.memory().typeGraph().memo(key, counted(type.asType(), theirs));
                assertEquals(1, theirs.get(), "the sibling resolves it once");
            } finally {
                Machine.current(sibling);
                sibling.pop();
                Machine.current(parent);
            }
        } finally {
            Machine.current(root);
            Machine.write(address, noobj());
            Machine.current(child);
            child.pop();
            Machine.current(parent);
            parent.pop();
            Machine.current(root);
        }
    }

    /**
     * A TYPE RESOLVED WHILE ITS ADDRESS IS WRITTEN IS TAKEN BACK ONCE THE WRITE IS RECEIVED (review, 2026-12-26): a
     * resolution made before the data is received, here by a q-proc's guard as by another thread, reads what the write
     * replaces and is cached under the generation it read, so the graph is told after the write is received. Told
     * before it, the graph moved first, and the type the write replaced stayed cached for good.
     */
    @Test
    public void testATypeResolvedWhileItsAddressIsWrittenIsTakenBackOnceTheWriteIsReceived() {
        final memSpace space = memSpace.of(
                new MRec(mutableMap(uri(PATTERN), uri(f("/tgraph/landed/#"))), MEM_SPACE_TID, f("::mem/space/tgraph_landed")),
                f("::mem/space/tgraph_landed"));
        final Obj type = ObjmtronSerializer.parse("int::T@/tgraph/landed/pos");
        final fURI address = type.vid();
        try {
            final TypeGraph graph = Machine.current().memory().typeGraph();
            final TypeGraph.Key key = new TypeGraph.Key(address.big(), null, null, null);
            final AtomicInteger resolves = new AtomicInteger(0);
            space.addQ(QProc.Helper.build(f("/test/landing"), f("landing"))
                    .qlessWrite((vid, obj) -> {
                        graph.memo(key, counted(type.asType(), resolves));
                        return noobj();
                    })
                    .create());
            Machine.write(address, type);
            // the guard resolves the type before the write is received ...
            checkEquality(LOG, jnt(1), jnt(resolves.get()), true);
            // ... and the write, once received, takes back what was resolved while it ran
            graph.memo(key, counted(type.asType(), resolves));
            checkEquality(LOG, jnt(2), jnt(resolves.get()), true);
        } finally {
            Machine.write(address, noobj());
            space.close();
        }
    }

    @Test
    public void testNoSpuriousInvalidationOnUnrelatedWrite() {
        final TypeGraph graph = Machine.current().memory().typeGraph();
        final AtomicInteger resolves = new AtomicInteger(0);
        final Supplier<Type> resolve = () -> {
            resolves.incrementAndGet();
            return MType.T(f("int"));
        };
        final TypeGraph.Key key = new TypeGraph.Key(f("int").big(), null, null, null);
        graph.memo(key, resolve);
        // an unrelated data write must not disturb the memo
        Machine.write(f("/m/tgraphUnrelated"), jnt(42));
        graph.memo(key, resolve);
        assertEquals(1, resolves.get(), "an unrelated write must not invalidate the memo: resolves=" + resolves.get());
        // AN INSTRUCTION BUILT RESOLVES NO TYPE AT ITS TID (2026-12-26), so a write at its operation's address is as
        // unrelated as any other: read as a type's name, the tid was watched, and the write cleared the graph
        instB(f("/m/tgraphInst"), lst(jnt(1)));
        Machine.write(f("/m/tgraphInst"), jnt(42));
        graph.memo(key, resolve);
        assertEquals(1, resolves.get(), "an instruction built watches no path of its own: resolves=" + resolves.get());
        // NO JSON CONFIGURATION IS BUILT PER CALL (2026-12-26): each edit of one built at the lossless serializer's address
        // was a write there that moved the graph's generation, eight per cast; a cast, a simple write and a schema's
        // copy now move it not at all. Warmed once first: a first resolution may register a type it reads, the one
        // spurious move TypeGraph.memo allows
        final Runnable json = () -> {
            Machine.evaluate("[a=>1].as(json::T)");
            ObjJSONSerializer.simple().write(str("x"));
            ObjJSONSerializer.single().schema(rec(uri("x"), INT_TYPE)).readString("{\"x\":1}");
        };
        json.run();
        final long generation = graph.generation();
        json.run();
        assertEquals(generation, graph.generation(), "no serializer is built per call");
    }

    @Test
    public void testConcurrentResolveDuringWrites() throws InterruptedException {
        final TypeGraph graph = Machine.current().memory().typeGraph();
        final AtomicInteger resolves = new AtomicInteger(0);
        final Supplier<Type> resolve = () -> {
            resolves.incrementAndGet();
            return MType.T(PROBE);
        };
        final TypeGraph.Key key = new TypeGraph.Key(PROBE.big(), null, null, null);
        final int workers = 4;
        final CountDownLatch ready = new CountDownLatch(workers);
        final CountDownLatch go = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(workers);
        final AtomicReference<Throwable> first = new AtomicReference<>();
        for (int i = 0; i < workers; i++) {
            // Distinct keys exercise insertions while other workers resolve the probe.
            final fURI hammer = f("/m/tgraphHammer" + i);
            new Thread(() -> {
                try {
                    ready.countDown();
                    go.await();
                    for (int j = 0; j < 25; j++) {
                        graph.memo(key, resolve);
                        if (j % 4 == 0)
                            Machine.write(hammer, jnt(j));
                    }
                } catch (final Throwable e) {
                    first.compareAndSet(null, e);
                } finally {
                    done.countDown();
                }
            }).start();
        }
        ready.await();
        go.countDown();
        done.await();
        if (null != first.get())
            fail("concurrent resolve/write must not throw", first.get());
        // quiesced: the memo must have settled into hits for the same key
        final Type finalState = graph.memo(key, resolve);
        final int settlesAt = resolves.get();
        graph.memo(key, resolve);
        assertEquals(settlesAt, resolves.get(), "after the storm the memo must be stable and hit: delta=" + (resolves.get() - settlesAt));
        assertNotNull(finalState);
    }

    @Test
    public void testRouterRebindClearsStaleRegistry() {
        final TypeGraph graph = Machine.current().memory().typeGraph();
        final AtomicInteger resolves = new AtomicInteger(0);
        final Supplier<Type> resolve = () -> {
            resolves.incrementAndGet();
            return MType.T(f("real"));
        };
        final TypeGraph.Key key = new TypeGraph.Key(f("real").big(), null, null, null);
        graph.memo(key, resolve);
        assertEquals(1, resolves.get(), "first resolution must run the resolver");
        final Machine saved = Machine.current();
        try {
            // a different router instance stands in for a re-boot / reload:
            // the stale registry must be dropped and the re-resolution forced
            BootLoader.ROOT_MACHINE = Machine.mach0();
            graph.memo(key, resolve);
            assertEquals(2, resolves.get(), "a new router instance must clear the memo: resolves=" + resolves.get());
        } finally {
            BootLoader.ROOT_MACHINE = saved;
        }
        assertNotNull(BootLoader.ROOT_MACHINE);
    }
}
