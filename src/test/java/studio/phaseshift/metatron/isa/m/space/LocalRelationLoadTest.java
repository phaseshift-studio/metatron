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

package studio.phaseshift.metatron.isa.m.space;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.GraphQueryReport;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.space.fsSpace;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.rshift_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;

/**
 * One local memspace, one page per address and two scans over the stored graph.
 */
public class LocalRelationLoadTest extends AbstractMetatronTest {
    private static final Path INPUT = Path.of("src/test/resources/output.mtron");
    private static final int PAGE_SIZE = Integer.getInteger("metatron.graph.pageSize", 1024);
    private static final int EDGE_LIMIT = Integer.getInteger("metatron.graph.edges", 1000);
    private static final String ROOT = "/local_graph";
    private static final String INPUT_MOUNT = "~::mem/space/local_graph_input";
    private static final String STORE_MOUNT = "~::mem/space/local_graph_store";
    @TempDir
    static Path directory;
    private static List<String> rows;
    private static int pages;

    @BeforeAll
    static void prepareInput() throws IOException {
        if (EDGE_LIMIT <= 0 || PAGE_SIZE <= 0)
            throw new IllegalArgumentException("graph edge limit and page size must be positive");
        try (var lines = Files.lines(INPUT)) {
            rows = lines.limit(EDGE_LIMIT).toList();
        }
        pages = Math.ceilDiv(rows.size(), PAGE_SIZE);
        for (int page = 0; page < pages; page++) {
            final int first = page * PAGE_SIZE;
            final var slice = rows.subList(first, Math.min(first + PAGE_SIZE, rows.size()));
            Files.writeString(directory.resolve("p" + page + ".mtron"), "{(" + String.join("),(", slice) + ")}");
        }
    }

    @ParameterizedTest
    @CsvSource({"java", "mtron"})
    @Disabled
    void testLoadAndQuery(final String implementation) {
        try {
            Machine.evaluate("fsspace::[pattern=>graphinput:#,route=>[graphinput:=><" + directory + ">]]@" + INPUT_MOUNT);
            Machine.evaluate("memspace::[pattern=><" + ROOT + "/#>]@" + STORE_MOUNT);
            assertInstanceOf(fsSpace.class, Machine.read(INPUT_MOUNT));
            final memSpace store = assertInstanceOf(memSpace.class, Machine.read(STORE_MOUNT));
            checkEquality(LOG, noobj(), store.read(f(ROOT + "/+")), true);
            final boolean java = implementation.equals("java");
            final var queries = new GraphQueryReport();
            final long start = System.nanoTime();
            for (int page = 0; page < pages; page++) {
                final String input = "graphinput:p" + page + ".mtron";
                final String address = ROOT + "/p" + page;
                if (java) {
                    final Obj relations = Machine.read(input);
                    final var pairs = relations.stream().map(value -> {
                        final var arrow = value.asRel();
                        return (Obj) lst(arrow.first(), arrow.second());
                    }).toList();
                    Machine.write(address, lst(pairs));
                } else {
                    final Obj written = Machine.evaluate("from(<" + input + ">).-<[dom(),rng()].merge?hop=0([,]).to(<" + address + ">).count()");
                    if (written.isFail()) throw written.asFail().asException();
                }
            }
            final long loaded = System.nanoTime();
            final var outgoing = neighbors(queries, java, 0, 0);
            final var incoming = neighbors(queries, java, 1, 515);
            final long queryNanos = System.nanoTime() - loaded - queries.explainNanos();
            validate(store, outgoing, incoming);
            System.out.printf(Locale.ROOT, "LOCAL_GRAPH edges=%d pages=%d impl=%s load_ns=%d query_ns=%d total_ns=%d%n",
                              rows.size(), pages, implementation, loaded - start, queryNanos, loaded - start + queryNanos);
            queries.print(implementation + " local");
        } finally {
            Machine.write(STORE_MOUNT, noobj());
            Machine.write(INPUT_MOUNT, noobj());
        }
    }

    private static List<Long> neighbors(final GraphQueryReport queries, final boolean java, final int end, final long vertex) {
        final String label = (end == 0 ? "outgoing vertex=" : "incoming vertex=") + vertex;
        final Obj answer = java
                ? queries.evaluate(label, Machine::evaluate, from_(f(ROOT + "/+")).merge_().is_(rshift_(jnt(end)).eq_(jnt(vertex))).rshift_(jnt(1 - end)).merge_(lst()))
                : queries.evaluate(label, "from(<" + ROOT + "/+>)>-.is(rshift(" + end + ").eq(" + vertex + ")).rshift(" + (1 - end) + ").merge?hop=0([,])");
        return answer.lstValue().stream().map(Obj::intValue).toList();
    }

    private static void validate(final memSpace store, final List<Long> outgoing, final List<Long> incoming) {
        final List<String> stored = new ArrayList<>();
        for (int page = 0; page < pages; page++) {
            for (final Obj pair : store.read(f(ROOT + "/p" + page)).lstValue())
                stored.add(pair.lstValue().get(0).intValue() + "=>" + pair.lstValue().get(1).intValue());
        }
        assertEquals(rows.stream().sorted().toList(), stored.stream().sorted().toList(), "stored edge multiset");
        final List<Long> expectedOut = new ArrayList<>();
        final List<Long> expectedIn = new ArrayList<>();
        for (final String row : rows) {
            final String[] ends = row.split("=>", 2);
            final long dom = Long.parseLong(ends[0]);
            final long rng = Long.parseLong(ends[1]);
            if (dom == 0) expectedOut.add(rng);
            if (rng == 515) expectedIn.add(dom);
        }
        assertEquals(expectedOut.stream().sorted().toList(), outgoing.stream().sorted().toList(), "outgoing neighbors of 0");
        assertEquals(expectedIn.stream().sorted().toList(), incoming.stream().sorted().toList(), "incoming neighbors of 515");
    }
}
