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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.GraphQueryReport;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.rshift_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;

/**
 * Four WebSocket peers over an edge list, output_1k.mtron (a bag of a thousand int arrows; output.mtron holds the full
 * fixture, 108818). Set metatron.graph.edges to read fewer of its arrows.
 */
public class DistributedRelationLayoutTest extends AbstractMetatronTest {
    private static final int PEERS = 4;
    private static final int PAGE_SIZE = Integer.getInteger("metatron.graph.pageSize", 1024);
    private static final int EDGE_LIMIT = Integer.getInteger("metatron.graph.edges", 2048);
    private static final int PEER_TIMEOUT_MS = 180_000;
    private int previousTimeout;
    private static final Path INPUT = Path.of("src/test/resources/output_1k.mtron");
    @TempDir
    static Path directory;
    private static int pages;
    private static PeerCluster peers;

    @BeforeAll
    static void connect() throws IOException {
        if (EDGE_LIMIT <= 0 || PAGE_SIZE <= 0) throw new IllegalArgumentException("graph edge limit and page size must be positive");
        // Each reader gets disjoint input rows. The split is independent of both endpoints and every layout.
        try (var source = rows(INPUT)) {
            final var rows = source.limit(EDGE_LIMIT).iterator();
            while (rows.hasNext()) {
                final List<String> page = new ArrayList<>();
                while (rows.hasNext() && page.size() < PAGE_SIZE) page.add(rows.next());
                final int half = (page.size() + 1) / 2;
                writeStream("left", page.subList(0, half));
                writeStream("right", page.subList(half, page.size()));
                pages++;
            }
        }
        final Path boot = directory.resolve("readers.boot.mtron");
        Files.writeString(boot, "@<~::proc/tracer> >>= [timeout=>[future=>millis::" + PEER_TIMEOUT_MS + ".0]];\n"
                + "fsspace::[pattern=>graph:#,route=>[graph:=><" + directory + ">]]@~::mem/space/graph_input;");
        peers = PeerCluster.build(PEERS).wsServers().bootAll(boot.toString())
                .prefixes(f("//0"), f("//1"), f("//2"), f("//3")).create();
    }

    private static void writeStream(final String side, final List<String> rows) throws IOException {
        // Preserve the literal arrows and their order. Braces and commas delimit a native mtron stream.
        Files.writeString(directory.resolve(side + pages + ".mtron"),
                rows.isEmpty() ? "{,}" : "{(" + String.join("),(", rows) + ")}");
    }

    /**
     * the arrows of an edge list, a bag of int arrows written on one line ({0=>1,0=>2,…}), one row an arrow
     */
    private static Stream<String> rows(final Path file) throws IOException {
        final String bag = Files.readString(file).strip();
        return Arrays.stream(bag.substring(1, bag.length() - 1).split(",")).map(String::strip).filter(row -> !row.isEmpty());
    }

    @BeforeEach
    void allowGraphRequests() {
        final var tracer = Machine.current().processor().tracer();
        previousTimeout = tracer.futureTimeoutMillis();
        tracer.futureTimeoutMillis(PEER_TIMEOUT_MS);
    }

    @AfterEach
    void restoreFutureTimeout() {
        Machine.current().processor().tracer().futureTimeoutMillis(previousTimeout);
    }

    @AfterAll
    static void disconnect() {
        if (peers != null) peers.close();
    }

    private record Edge(long dom, long rng) {
        static Edge parse(final String row) {
            final String[] ends = row.split("=>", -1);
            if (ends.length != 2) throw new IllegalArgumentException("expected an integer relation: " + row);
            return new Edge(Long.parseLong(ends[0]), Long.parseLong(ends[1]));
        }

        static Edge from(final Obj pair) {
            return new Edge(pair.lstValue().get(0).intValue(), pair.lstValue().get(1).intValue());
        }

        int owner(final int domWeight, final int rngWeight) {
            return Math.floorMod(domWeight * dom + rngWeight * rng, PEERS);
        }

        long end(final int index) {
            return index == 0 ? dom : rng;
        }
    }

    private record Lookup(int end, long vertex, int owners) {
        String label() {
            return (end == 0 ? "outgoing vertex=" : "incoming vertex=") + vertex;
        }

        boolean matches(final Edge edge) {
            return edge.end(end) == vertex;
        }
    }

    // mtron owner expression, Java endpoint weights, then the vertex and expected owner count for each direction.
    @Timeout(value = 2, unit = TimeUnit.HOURS)
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "dom().mod(4) % 1 % 0 % 0 % 1 % 25 % 3",
            "rng().mod(4) % 0 % 1 % 0 % 4 % 25 % 1"
    })
    void testLayouts(final String layout, final int domWeight, final int rngWeight,
                     final long dom, final int domOwners, final long rng, final int rngOwners) throws IOException {
        final var lookups = List.of(new Lookup(0, dom, domOwners), new Lookup(1, rng, rngOwners));
        final String run = "/n/run-" + UUID.randomUUID();
        final var javaQueries = new GraphQueryReport();
        final String java = run + "/java";
        final var mtronQueries = new GraphQueryReport();
        final String mtron = run + "/mtron";
        try {
            final var result = javaWorkflow(java, domWeight, rngWeight, lookups, javaQueries);
            validate(java, result, domWeight, rngWeight, lookups);
            javaQueries.print("java layout=" + layout);
            lookups.forEach(lookup -> System.out.println("GRAPH_RESULT java layout=" + layout + " " + lookup.label() + " " + result.get(lookup)));
        } finally {
            clear(java);
        }
        try {
            final var result = mtronWorkflow(mtron, layout, lookups, mtronQueries);
            validate(mtron, result, domWeight, rngWeight, lookups);
            mtronQueries.print("mtron layout=" + layout);
            lookups.forEach(lookup -> System.out.println("GRAPH_RESULT mtron layout=" + layout + " " + lookup.label() + " " + result.get(lookup)));
        } finally {
            clear(mtron);
        }
    }

    private void clear(final String root) {
        for (final var peer : peers.nodes()) checkEquality(LOG, noobj(), peer.script("<" + root + "/#> -> noobj"), true);
    }

    private static Map<Lookup, List<Long>> javaWorkflow(final String root, final int domWeight, final int rngWeight, final List<Lookup> lookups, final GraphQueryReport queries) {
        final Map<Lookup, List<Long>> neighbors = new HashMap<>();
        lookups.forEach(lookup -> neighbors.put(lookup, new ArrayList<>()));
        for (int page = 0; page < pages; page++) {
            final var leftFile = f("graph:left" + page + ".mtron");
            final var rightFile = f("graph:right" + page + ".mtron");
            final var left = CompletableFuture.supplyAsync(() -> peers.node(1).eval(from_(leftFile)));
            final var right = CompletableFuture.supplyAsync(() -> peers.node(2).eval(from_(rightFile)));
            final List<List<Obj>> groups = new ArrayList<>();
            for (int i = 0; i < PEERS; i++) groups.add(new ArrayList<>());
            for (final Obj input : List.of(left.join(), right.join())) {
                input.stream().forEach(value -> {
                    final var arrow = value.asRel();
                    final long dom = arrow.first().intValue();
                    final long rng = arrow.second().intValue();
                    final int owner = new Edge(dom, rng).owner(domWeight, rngWeight);
                    groups.get(owner).add(lst(jnt(dom), jnt(rng)));
                });
            }
            final var address = f(root + "/p" + page);
            for (int i = 0; i < PEERS; i++) {
                final var peer = peers.node(i + 1);
                peer.to(lst(groups.get(i)), address);
                for (final Lookup lookup : lookups) {
                    final Obj answer = queries.evaluate(lookup.label() + " peer=//" + i + " page=" + page, peer::eval,
                            from_(address).merge_().is_(rshift_(jnt(lookup.end)).eq_(jnt(lookup.vertex)))
                            .rshift_(jnt(1 - lookup.end)).merge_(lst()));
                    answer.lstValue().forEach(value -> neighbors.get(lookup).add(value.intValue()));
                }
            }
        }
        return neighbors;
    }

    private static Map<Lookup, List<Long>> mtronWorkflow(final String root, final String layout, final List<Lookup> lookups, final GraphQueryReport queries) {
        // Submit a page at a time. The reader fan-out, partition, writes and owner-local lookups all run in mtron.
        for (int page = 0; page < pages; page++) {
            final Obj written = Machine.evaluate("""
                    branch?<={0}(
                      //0 => from(<graph:left%1$d.mtron>), //1 => from(<graph:right%1$d.mtron>)
                    ).partition?hop=0(%2$s => {
                      ?0 => -<[dom(),rng()].merge?hop=0([,]).to(<//0%3$s/p%1$d>),
                      ?1 => -<[dom(),rng()].merge?hop=0([,]).to(<//1%3$s/p%1$d>),
                      ?2 => -<[dom(),rng()].merge?hop=0([,]).to(<//2%3$s/p%1$d>),
                      ?3 => -<[dom(),rng()].merge?hop=0([,]).to(<//3%3$s/p%1$d>)
                    }).count()
                    """.formatted(page, layout, root));
            if (written.isFail()) throw written.asFail().asException();
        }
        final Map<Lookup, List<Long>> neighbors = new HashMap<>();
        for (final Lookup lookup : lookups) {
            final String query = "from(<%s/+>)>-.is(rshift(%d).eq(%d)).rshift(%d)".formatted(root, lookup.end, lookup.vertex, 1 - lookup.end);
            final Obj answer = queries.evaluate(lookup.label(),
                    "branch?<={0}(//0 => %1$s, //1 => %1$s, //2 => %1$s, //3 => %1$s).merge?hop=0([,])".formatted(query));
            neighbors.put(lookup, answer.lstValue().stream().map(Obj::intValue).toList());
        }
        return neighbors;
    }

    /**
     * AN EDGE LIST LOADED INTO A ROUTED SET (Marko, 2026-12-17): every place mounts the set, home mounts it routed by
     * hash(<//{0,1,2,3}/data/g>), and home reads the file as a stream (a .mtron bag, LazyObjs). A fold of it is written at
     * the set's branch, split by its keys and written one group a place: sum() writes the whole set once. Each source's
     * arrows must stand at the one place the hash names for it, all of them, and the time each load takes is reported
     * (GRAPH_LOAD). Each row: the file % the fold.
     */
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "output_100.mtron % sum()",
            "output_1k.mtron  % sum()",
    })
    void testAnEdgeListLoadsIntoARoutedSet(final String file, final String fold) throws IOException {
        final Map<Long, Set<Long>> expected = new HashMap<>();
        try (var arrows = rows(Path.of("src/test/resources", file))) {
            arrows.map(Edge::parse).forEach(edge -> expected.computeIfAbsent(edge.dom(), source -> new HashSet<>()).add(edge.rng()));
        }
        final long edges = expected.values().stream().mapToLong(Set::size).sum();
        for (final var peer : peers.nodes()) peer.script("memspace::[pattern=>/data/#]@::mem/space/data");
        Machine.evaluate("memspace::[pattern=>/data/#,route=>[/data/g=>hash(<//{0,1,2,3}/data/g>)]]@::mem/space/data");
        Machine.evaluate("fsspace::[pattern=>res:#,route=>[res:=><" + Path.of("src/test/resources").toAbsolutePath() + ">]]@::mem/space/res");
        try {
            final long start = System.nanoTime();
            final Obj written = Machine.evaluate("*<res:" + file + ">." + fold + ".to(/data/g/).count()");
            final long millis = (System.nanoTime() - start) / 1_000_000;
            assertFalse(written.isFail(), written::toString);
            // each place's part, by source: a source stands at one place, the one the hash names
            final Map<Long, Set<Long>> stored = new HashMap<>();
            final Map<Long, Integer> placed = new HashMap<>();
            final List<String> misplaced = new ArrayList<>();
            for (int i = 0; i < PEERS; i++) {
                final Obj part = peers.node(i + 1).from(f("/data/g"));
                final Stream<Obj> arrows = part.isRec() ? part.asRec().elements().map(Obj.class::cast) : part.stream();
                final int place = i;
                arrows.forEach(arrow -> {
                    final long source = Long.parseLong(arrow.asRel().first().uriValue().name());
                    final Integer before = placed.put(source, place);
                    if (null != before && before != place) misplaced.add(source + " at //" + before + " and //" + place);
                    arrow.asRel().second().stream().forEach(target -> stored.computeIfAbsent(source, key -> new HashSet<>()).add(target.intValue()));
                });
            }
            for (final long source : expected.keySet()) {
                final String hashed = Machine.evaluate("</data/g/" + source + ">.hash(<//{0,1,2,3}/data/g>)").uriValue().origin().toString();
                if (!hashed.equals("//" + placed.get(source))) misplaced.add(source + " at //" + placed.get(source) + ", hashed to " + hashed);
            }
            final long kept = stored.values().stream().mapToLong(Set::size).sum();
            final List<String> lost = expected.entrySet().stream()
                    .filter(source -> !source.getValue().equals(stored.getOrDefault(source.getKey(), Set.of())))
                    .map(source -> source.getKey() + ": " + stored.getOrDefault(source.getKey(), Set.of()).size() + " of " + source.getValue().size())
                    .toList();
            System.out.printf("GRAPH_LOAD file=%s fold=%s edges=%d sources=%d kept=%d millis=%d edges/s=%d%n",
                    file, fold, edges, expected.size(), kept, millis, 0 == millis ? edges : edges * 1000 / millis);
            assertTrue(misplaced.isEmpty(), () -> file + " " + fold + ": misplaced sources " + misplaced);
            assertEquals(expected.keySet(), stored.keySet(), () -> file + " " + fold + ": sources");
            assertTrue(lost.isEmpty(), () -> file + " " + fold + ": " + kept + " of " + edges + " arrows kept, sources short " + lost);
        } finally {
            for (final var peer : peers.nodes()) peer.script("::mem/space/data -> noobj");
            Machine.current().memory().removeSpace(f("::mem/space/data"));
            Machine.current().memory().removeSpace(f("::mem/space/res"));
        }
    }

    /**
     * A PARTITIONED LOAD KEEPS EVERY ARROW BY MERGING (Marko, 2026-12-21: the partq cut lost vertex 536's arrows). partq
     * cuts the file at entry boundaries, so one source's arrows can lie in two parts, and each part's sum, written at the
     * set's branch, writes that source once a part. A write keeps the last part's arrows; ?merge keeps every part's at
     * the source's owner.
     */
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    @Test
    void testAPartitionedLoadMergesTheSourcesItsCutsSplit() throws IOException {
        final Map<Long, Set<Long>> expected = new HashMap<>();
        try (var arrows = rows(INPUT)) {
            arrows.map(Edge::parse).forEach(edge -> expected.computeIfAbsent(edge.dom(), source -> new HashSet<>()).add(edge.rng()));
        }
        Machine.evaluate("fsspace::[pattern=>res:#,q=>[partq::[=>],mimeq::[=>]],route=>[res:=><"
                + Path.of("src/test/resources").toAbsolutePath() + ">]]@::mem/space/res");
        try {
            final String load = "*<res:" + INPUT.getFileName() + "?partq=4>.-<.map(rng().apply().sum()).to(/data/g/%s).count()";
            final Map<Long, Set<Long>> written = loadAndKeep(String.format(load, ""));
            assertNotEquals(expected, written, "a write keeps the last part of a source the cuts split");
            assertEquals(expected, loadAndKeep(String.format(load, "?merge")), "?merge keeps every part of every source");
        } finally {
            Machine.current().memory().removeSpace(f("::mem/space/res"));
        }
    }

    /** Runs a load into /data/g, mounted fresh and routed by hash, and answers the arrows the places keep, by source. */
    private static Map<Long, Set<Long>> loadAndKeep(final String load) {
        for (final var peer : peers.nodes()) peer.script("memspace::[pattern=>/data/#]@::mem/space/data");
        Machine.evaluate("memspace::[pattern=>/data/#,route=>[/data/g=>hash(<//{0,1,2,3}/data/g>)]]@::mem/space/data");
        try {
            final Obj answer = Machine.evaluate(load);
            assertFalse(answer.isFail(), answer::toString);
            final Map<Long, Set<Long>> kept = new HashMap<>();
            for (int i = 0; i < PEERS; i++) {
                final Obj part = peers.node(i + 1).from(f("/data/g"));
                final Stream<Obj> arrows = part.isRec() ? part.asRec().elements().map(Obj.class::cast) : part.stream();
                arrows.forEach(arrow -> arrow.asRel().second().stream().forEach(target -> kept.computeIfAbsent(
                        Long.parseLong(arrow.asRel().first().uriValue().name()), key -> new HashSet<>()).add(target.intValue())));
            }
            return kept;
        } finally {
            for (final var peer : peers.nodes()) peer.script("::mem/space/data -> noobj");
            Machine.current().memory().removeSpace(f("::mem/space/data"));
        }
    }

    private static void validate(final String root, final Map<Lookup, List<Long>> results, final int domWeight, final int rngWeight,
                                 final List<Lookup> lookups) throws IOException {
        assertEquals(Set.copyOf(lookups), results.keySet(), "requested lookup directions");
        final List<Edge> source;
        try (var lines = rows(INPUT)) {
            source = lines.limit(EDGE_LIMIT).map(Edge::parse).toList();
        }
        final Map<Edge, Integer> remaining = new HashMap<>();
        source.forEach(edge -> remaining.merge(edge, 1, Integer::sum));
        final Map<Lookup, Set<Integer>> owners = new HashMap<>();
        lookups.forEach(lookup -> owners.put(lookup, new HashSet<>()));
        for (int i = 0; i < PEERS; i++) {
            for (int page = 0; page < pages; page++) {
                for (final Obj pair : peers.node(i + 1).from(f(root + "/p" + page)).lstValue()) {
                    final Edge edge = Edge.from(pair);
                    assertEquals(edge.owner(domWeight, rngWeight), i, edge::toString);
                    remaining.merge(edge, -1, Integer::sum);
                    for (final Lookup lookup : lookups) {
                        if (lookup.matches(edge)) owners.get(lookup).add(i);
                    }
                }
            }
        }
        remaining.values().removeIf(count -> count == 0);
        assertEquals(0, remaining.size(), () -> root + ": first missing or extra edge and multiplicity: " + remaining.entrySet().iterator().next());
        for (final Lookup lookup : lookups) {
            final var matches = source.stream().filter(lookup::matches).toList();
            final var expectedOwners = matches.stream().map(edge -> edge.owner(domWeight, rngWeight)).distinct().sorted().toList();
            assertEquals(expectedOwners, owners.get(lookup).stream().sorted().toList(), lookup::toString);
            if (EDGE_LIMIT >= 2048) assertEquals(lookup.owners, expectedOwners.size(), "locality for this CSV workload");
            assertEquals(matches.stream().map(edge -> edge.end(1 - lookup.end)).sorted().toList(), results.get(lookup).stream().sorted().toList(), lookup::toString);
        }
    }
}
