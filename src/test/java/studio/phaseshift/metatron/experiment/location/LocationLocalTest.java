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
import jdk.jfr.Recording;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.APPEND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;

/**
 * One local worker. Run the fixture by default, or supply -Dlocations.local=30000 and optionally
 * -Dlocations.jfr=true. For scaling, use -Dlocations.local=500,1000,2000,4000,8000,16000,32000.
 * Each size takes a prefix of the same seeded shuffle into a fresh memspace. Discard the first size as warmup.
 * The CSV in target/location-local.csv brackets each expression in target/location-local.jfr. Timings include
 * evaluation, result collection by the processor and Java iteration. The JFR run includes recording overhead.
 * A through D read, parse, split and write respectively. E drains the stored records. F through K compare
 * counting records, mapping to one before counting, two projections, a filter and the map/sum derivation.
 * Use -Dlocations.casts=true to run only A, B, the explicit json-to-rec signature (L) and the same
 * JSON reader called during Java iteration (M), then repeat B with the file type declared (N).
 * The fixture exercises all stages by default.
 */
@Isolated("Mounts a local file space and memory space")
public class LocationLocalTest extends Experiment {
    /** Compare the same resolved as() on identical lines. Set -Dlocations.memo=30000 for the full-size sample. */
    @Test
    void memo() throws IOException {
        final String size = System.getProperty("locations.memo");
        final Path path = Path.of(null == size ? "src/test/resources/experiment/location/sample.jsonld"
                : "docs/articles/data/locations.jsonld");
        final List<String> lines = new ArrayList<>(Files.readAllLines(path, UTF_8));
        lines.removeIf(String::isBlank);
        Collections.shuffle(lines, new Random(42));
        final List<Obj> input = lines.stream().limit(null == size ? lines.size() : Integer.parseInt(size))
                .map(line -> (Obj) str(line, WEB_JSON_TID, null)).toList();
        assertTrue(!input.isEmpty());
        final ObjJSONSerializer ordinary = ObjJSONSerializer.simple();
        final ObjJSONSerializer learning = ordinary.learning();
        final Inst baseline = reader(ordinary);
        final Inst bound = reader(learning);
        for (final Obj line : input.subList(0, Math.min(500, input.size()))) {
            assertEquals(baseline.apply(line), bound.apply(line));
        }
        final var cache = learning.at("cache").asRec();
        final long hits = cache.at("hits").intValue();
        final long misses = cache.at("misses").intValue();
        final long start = System.nanoTime();
        final List<Obj> expected = input.stream().map(line -> baseline.apply(line)).toList();
        final long middle = System.nanoTime();
        final List<Obj> actual = input.stream().map(line -> bound.apply(line)).toList();
        final long end = System.nanoTime();
        for (int i = 0; i < input.size(); i++) assertEquals(expected.get(i), actual.get(i), "row " + i);
        Files.writeString(Path.of("target/location-memo.csv"), "rows,ordinary_ns,learning_ns,hits,misses\n"
                + input.size() + "," + (middle - start) + "," + (end - middle) + "," + (cache.at("hits").intValue() - hits)
                + "," + (cache.at("misses").intValue() - misses) + "\n");
    }

    private static Inst reader(final ObjJSONSerializer serializer) {
        return serializer.instset().insts(AS_INST_TID).stream()
                .filter(cast -> WEB_JSON_TID.equals(cast.tid().dom().basePath())).findFirst().orElseThrow();
    }

    private final Path results = Path.of("target/location-local.csv");

    @Test
    @Timeout(value = 60, unit = TimeUnit.MINUTES)
    void local() throws IOException {
        final String sizes = System.getProperty("locations.local");
        final Path source = Path.of(null == sizes ? "src/test/resources/experiment/location/sample.jsonld"
                : "docs/articles/data/locations.jsonld");
        final List<String> lines = new ArrayList<>();
        long offset = 0;
        for (final String line : Files.readAllLines(source, UTF_8)) {
            if (!line.isBlank()) lines.add("{\"" + offset + "\":" + line + "}");
            offset += line.getBytes(UTF_8).length + 1;
        }
        assertEquals(Files.size(source), offset, "expected LF-terminated JSON records");
        Collections.shuffle(lines, new Random(42));
        InstSet.importInstSet(MATH_ISA_TID);
        run("fsspace::[pattern=>fs:#,q=>[mimeq::[=>],typeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;");
        Files.writeString(this.results, "rows,stage,start,stop,ms,result\n");
        try (final Recording flight = Boolean.getBoolean("locations.jfr") ? new Recording() : null) {
            if (null != flight) {
                flight.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5));
                flight.enable("jdk.ObjectAllocationSample").withStackTrace();
                flight.enable("jdk.GarbageCollection");
                flight.enable("jdk.GCPhasePause");
                flight.enable("jdk.CPULoad").withPeriod(Duration.ofMillis(500));
                flight.enable("jdk.JavaMonitorEnter").withThreshold(Duration.ofMillis(1));
                flight.enable("jdk.ThreadPark").withThreshold(Duration.ofMillis(10));
                flight.start();
            }
            for (final String size : (null == sizes ? "6" : sizes).split(",")) {
                final int rows = Integer.parseInt(size);
                if (rows < 1 || rows > lines.size()) fail("invalid sample size " + rows);
                this.measure(lines.subList(0, rows));
            }
            if (null != flight) {
                flight.stop();
                flight.dump(Path.of("target/location-local.jfr"));
            }
        }
    }

    private void measure(final List<String> lines) throws IOException {
        final int rows = lines.size();
        final long countries = lines.stream().filter(line -> line.contains("\"country_code\":")).count();
        final long gb = lines.stream().filter(line -> line.contains("\"country_code\":\"gb\"")).count();
        final Path file = Files.createTempFile(Path.of("target"), "local-", ".jsonld");
        try {
            run("memspace::[pattern=>/data/#]@::mem/space/data.apply();");
            Files.write(file, lines, UTF_8);
            final String read = "*<fs:" + file + ">";
            final String parse = read + ".as(rec::T)";
            final String split = parse + ".-<";
            final String root = "/data/g" + rows + "/";
            final var sample = JsonParser.parseString(lines.getFirst()).getAsJsonObject().entrySet().iterator().next();
            final String lookup = "*<" + root + sample.getKey() + "/place_id>";
            assertTrue(Machine.evaluate(lookup).isNoObj(), "the sample starts empty");
            final String all = "*<" + root + "+>";
            final String country = "*<" + root + "+/address/country_code>";
            this.stage(rows, "A", read, rows, false);
            final Obj decoded = this.stage(rows, "B", parse, rows, false);
            final boolean casts = Boolean.getBoolean("locations.casts");
            if (casts || null == System.getProperty("locations.local")) {
                assertEquals(decoded, this.stage(rows, "L", read + ".as?rec<=json(rec::T)", rows, false));
                assertEquals(decoded, this.stage(rows, "M", read, rows, false));
                final String declaration = "<fs:" + file + "?typeq>";
                run(declaration + " -> json{*}::T");
                try {
                    assertEquals(Machine.evaluate("json{*}::T"), Machine.evaluate("*" + declaration));
                    final String plan = Machine.evaluate(parse + ".explain()>>format").strValue();
                    assertTrue(plan.lines().anyMatch(line -> line.stripLeading().startsWith("as ")
                            && line.contains("json::T") && line.contains("rec::T") && line.contains("<j>")), plan);
                    assertEquals(decoded, this.stage(rows, "N", parse, rows, false));
                } finally {
                    run(declaration + " -> noobj");
                }
                if (casts) return;
            }
            this.stage(rows, "C", split, rows, false);
            this.stage(rows, "D", split + ".to(<" + root + ">)", rows, false);
            this.stage(rows, "E", all, rows, false);
            this.stage(rows, "F", all + ".count()", rows, true);
            this.stage(rows, "G", all + ".map(1).count()", rows, true);
            this.stage(rows, "H", "*<" + root + "+/place_id>.count()", rows, true);
            this.stage(rows, "I", country + ".count()", countries, true);
            this.stage(rows, "J", country + ".is(eq(gb)).count()", gb, true);
            this.stage(rows, "K", all + ".map(1).sum()", rows, true);
            assertEquals(sample.getValue().getAsJsonObject().get("place_id").getAsLong(), number(lookup));
        } finally {
            Machine.write(f("::mem/space/data"), noobj());
            Files.deleteIfExists(file);
        }
    }

    private Obj stage(final int rows, final String name, final String program, final long expected,
                      final boolean scalar) throws IOException {
        final Instant start = Instant.now();
        final long begin = System.nanoTime();
        final Obj output = Machine.evaluate(program);
        Obj first = null;
        long result = 0L;
        if (scalar) {
            if (!output.isInt()) fail(program + " returned " + output);
            result = output.intValue();
        } else {
            try (final var stream = output.stream()) {
                final var iterator = stream.iterator();
                while (iterator.hasNext()) {
                    final Obj raw = iterator.next();
                    final Obj item = "M".equals(name) && !raw.isFail()
                            ? ObjJSONSerializer.simple().inputBytes(raw.strValue()) : raw;
                    if (item.isFail()) fail(program + " returned " + item);
                    if (null == first) first = item;
                    result += item.c().min();
                }
            }
        }
        final long elapsed = System.nanoTime() - begin;
        Files.writeString(this.results, rows + "," + name + "," + start + "," + Instant.now() + ","
                + elapsed / 1000000.0 + "," + result + "\n", APPEND);
        assertEquals(expected, result, program);
        if ("A".equals(name)) assertEquals(WEB_JSON_TID, first.tid().basePath(), program);
        if (List.of("B", "C", "L", "M").contains(name)) assertTrue(first.isRec(), program);
        return scalar ? output : first;
    }
}
