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

package studio.phaseshift.metatron.experiment.location;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static java.nio.file.StandardOpenOption.APPEND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One JVM, one child machine and learning reader per partition. Run with
 * -Dlocations.parsers=1,2,4,8 for the full locations file. The default uses the six-row fixture.
 * The default move runs the same code at every local machine in a sum. Set -Dlocations.virtual=true
 * to branch explicitly into virtual threads and await their answers. Both paths sum the counts in mtron.
 * The wall clock includes dispatch, file reads, conversion and count. Partition planning,
 * machine setup, a warmup of up to 500 rows per reader and teardown are outside the clock.
 */
@Isolated("Mounts file spaces and imports private JSON readers")
public class LocationScalingTest extends Experiment {
    private record Partition(Machine machine, int start, int end, int rows, long firstPlaceId) {
    }

    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    public void parsePartitions() throws IOException {
        run("import(/m/math);");
        final String sizes = System.getProperty("locations.parsers");
        final Path source = Path.of(null == sizes ? "src/test/resources/experiment/location/sample.jsonld"
                : "docs/articles/data/locations.jsonld");
        final byte[] data = Files.readAllBytes(source);
        final List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        for (int i = 0; i < data.length; i++)
            if (data[i] == '\n') offsets.add(i + 1);
        assertEquals(data.length, offsets.getLast(), "expected LF-terminated records");
        final int rows = offsets.size() - 1;
        assertEquals(null == sizes ? 6 : 90078, rows);
        final Path results = Path.of("target/location-scaling.csv");
        Files.writeString(results, "mode,parsers,partition,start,end,rows,wall_ms,cpu_ms,hits\n");
        final List<Boolean> modes = null == sizes ? List.of(false, true) : List.of(Boolean.getBoolean("locations.virtual"));
        for (final boolean virtual : modes)
            for (final String size : (null == sizes ? "1,2" : sizes).split(","))
                measure(source, data, offsets, Integer.parseInt(size), results, virtual);
    }

    private static void measure(final Path source, final byte[] data, final List<Integer> offsets, final int size, final Path results, final boolean virtual) throws IOException {
        final int rows = offsets.size() - 1;
        assertTrue(size > 0 && size <= rows, "locations.parsers must be between 1 and " + rows + ", got " + size);
        final Machine parent = Machine.current();
        final long[] warmHits = new long[size];
        final var system = ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class);
        final List<Partition> partitions = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        try {
            for (int i = 0; i < size; i++) {
                final int lo = (int) ((long) i * rows / size);
                final int hi = (int) ((long) (i + 1) * rows / size);
                final String first = new String(data, offsets.get(lo), offsets.get(lo + 1) - offsets.get(lo), StandardCharsets.UTF_8);
                final long firstPlaceId = JsonParser.parseString(first).getAsJsonObject().get("place_id").getAsLong();
                final String name = "worker" + i;
                names.add(name);
                run("push(~::" + name + "::);");
                final Machine child = Machine.current();
                assertNotSame(parent, child, "push must enter the named local machine");
                partitions.add(new Partition(child, offsets.get(lo), offsets.get(hi), hi - lo, firstPlaceId));
                run("fsspace::[pattern=>fs:#,q=>[mimeq::[=>],partq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;");
                run("obj_json::[=>]@reader;");
                run("import(*reader/instset);");
                assertEquals(Math.min(rows, 500), number("from?json{*}<=(<fs:" + source + ">).take(500).as(rec::T).count()"));
                run("~/sys/input -> <fs:" + source + "?mimeq=application/ld+json&partq=" + offsets.get(lo) + "-" + offsets.get(hi) + ">;");
                warmHits[i] = number("*reader/cache>>hits");
                Machine.current(parent);
            }
            final String machines = size == 1 ? names.getFirst() : "{" + String.join(",", names) + "}";
            final String body = ".from?json{*}<=(*~/sys/input).as(rec::T).count().to(~/sys/rows)";
            final String code = virtual
                    ? "1.branch(" + String.join(",", names.stream().map(name -> "virtual::[code=>move(<~::" + name + "::>)" + body + "]").toList())
                            + ").await(second::180.0)"
                    : "1.timeout(move(<~::" + machines + "::>)" + body + ",second::180.0)";
            final long cpuStart = system.getProcessCpuTime();
            final long start = System.nanoTime();
            assertEquals(rows, number(code + ".sum()"));
            final double wall = (System.nanoTime() - start) / 1e6;
            final double cpu = (system.getProcessCpuTime() - cpuStart) / 1e6;
            for (int i = 0; i < size; i++) {
                final Partition part = partitions.get(i);
                Machine.current(part.machine());
                assertEquals(part.rows(), number("*~/sys/rows"));
                final long hits = number("*reader/cache>>hits") - warmHits[i];
                assertTrue(hits > 0, "the partition used its learning reader");
                assertEquals(part.firstPlaceId(), number("from?json{*}<=(*~/sys/input).take(1).as?rec<=json(rec::T)>>place_id"),
                        "first place in partition " + i);
                Files.writeString(results, (virtual ? "virtual" : "move") + "," + size + "," + i + "," + part.start() + "," + part.end() + "," + part.rows()
                        + "," + wall + "," + cpu + "," + hits + "\n", APPEND);
            }
        } finally {
            for (final Partition part : partitions) {
                Machine.current(part.machine());
                part.machine().pop();
            }
            Machine.current(parent);
        }
    }
}
