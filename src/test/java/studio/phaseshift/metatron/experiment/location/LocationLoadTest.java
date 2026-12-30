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

import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.type.InstSet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;

/** Partitioning with the Range Algebra. A coordinator and three local peers share the checkout. */
@Isolated("Harvests three peers and mounts /data on all four machines")
public class LocationLoadTest extends Experiment {

    static boolean[] modes() {
        return Boolean.getBoolean("locations.full") ? new boolean[]{Boolean.getBoolean("locations.owned")} : new boolean[]{false, true};
    }

    @ParameterizedTest
    @MethodSource("modes")
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    public void bulkLoad(final boolean owned) throws IOException {
        final boolean full = Boolean.getBoolean("locations.full");
        final Path source = Path.of(full ? "docs/articles/data/locations.jsonld" : "src/test/resources/experiment/location/sample.jsonld");
        if (!Files.isRegularFile(source))
            throw new IOException("missing " + source + ", see docs/articles/data/locations-jsonld-README.txt");
        cluster();
        physicalAccess();
        final long start = System.nanoTime();
        try (final LocationBatches batches = new LocationBatches(source, owned)) {
            final long staged = System.nanoTime();
            for (final String program : batches.programs()) run(program);
            final long loaded = System.nanoTime();
            long total = 0;
            long gb = 0;
            final StringBuilder report = new StringBuilder("location,rows,gb,source,bytes,batches,owned,prepare_ms,load_ms,readback_ms\n");
            for (int i = 1; i <= 3; i++) {
                final String local = "move(//" + i + ")..*<//local/data/g/+";
                final long rows = number(local + "?d=p>.count()");
                final long british = number(local + "/address/country_code?d=p>.is(eq(gb)).count()");
                report.append("//").append(i).append(',').append(rows).append(',').append(british).append(",,,,,,,\n");
                total += rows;
                gb += british;
            }
            assertEquals(0, number("*</data/g/+?d=p>.count()"));
            assertEquals(full ? 90078 : 6, total);
            assertEquals(full ? 10193 : 2, gb);
            if (full) {
                assertEquals(112226120, number("*/data/g/0/place_id"));
                assertEquals(84737345, number("*/data/g/3761597/place_id"));
                assertEquals(147633688, number("*/data/g/133467/place_id"));
                assertEquals(147633688, number("*/data/g/28520550/place_id"));
            } else {
                assertEquals(1, number("*/data/g/0/place_id"));
                assertEquals(2, number("*/data/g/66/place_id"));
                assertEquals(3, number("*/data/g/128/place_id"));
                assertEquals(4, number("*/data/g/175/place_id"));
                assertEquals(2, number("*/data/g/222/place_id"));
                assertEquals(6, number("*/data/g/284/place_id"));
            }
            report.append("total,").append(total).append(',').append(gb).append(',')
                    .append(source).append(',').append(Files.size(source)).append(',').append(batches.programs().size())
                    .append(',').append(owned).append(',').append((staged - start) / 1000000)
                    .append(',').append((loaded - staged) / 1000000).append(',').append((System.nanoTime() - loaded) / 1000000).append('\n');
            final String mode = owned ? "owned" : "routed";
            Files.writeString(Path.of("target/location-" + (full ? "full-" : "sample-") + mode + ".csv"), report);
            System.out.print(report);
        }
    }

    private static void cluster() {
        InstSet.importInstSet(MATH_ISA_TID);
        run("fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;");
        run("import(/m/strct,strct);");
        run("import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr);");
        run("[//1,//2,//3].harvest(*clstr:topo/clique,*clstr:)");
        run("move(<//{1,2,3}>).import(/m/math,math);");
        run("move(<//{local,1,2,3}>)..@::proc/tracer/timeout >>= [future=>second::360.0]");
        run("move(<//{local,1,2,3}>)..memspace::[pattern=>/data/#,route=>[/data/g=>hash(<//{1,2,3}/data/g>)]]@::mem/space/data.apply()");
        run("move(<//{local,1,2,3}>)..fsspace::[pattern=>fs:#,q=>[partq::[=>],mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;");
    }

    private static void physicalAccess() {
        run("//1/data/g/a -> 34");
        assertEquals(0, number("*//1/data/g/+.count()"));
        assertEquals(1, number("*<//1/data/g/+?d=p>.count()"));
        run("/data/g/a -> 35");
        assertEquals(35, number("move(//1)..*/data/g/a"));
        assertEquals(34, number("move(//1)..*</data/g/a?d=p>"));
        run("36.move(//1).to(</data/g/a?d=p>)");
        assertEquals(36, number("*//1/data/g/a"));
        assertEquals(35, number("*/data/g/a"));
        run("//1/data/g/a -> noobj");
        run("/data/g/a -> noobj");
    }
}
