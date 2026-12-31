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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.experiment.location.LocationBatches.Plan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partitioning with the Range Algebra. A coordinator and three local peers share the checkout. */
@Isolated("Harvests three peers and mounts /data on all four machines")
public class LocationLoadTest extends Experiment {

    /**
     * Select one full run with -Dlocations.full=true and -Dlocations.plan=rel, page, sum, owned, owned_typed or routed.
     * Set -Dlocations.batch=90078 for one round with the entire locations file.
     */
    static Plan[] modes() {
        if (!Boolean.getBoolean("locations.full")) return Plan.values();
        final String defaultPlan = Boolean.getBoolean("locations.owned") ? "owned" : "routed";
        return new Plan[]{Plan.valueOf(System.getProperty("locations.plan", defaultPlan).toUpperCase(Locale.ROOT))};
    }

    @ParameterizedTest
    @MethodSource("modes")
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    public void bulkLoad(final Plan plan) throws IOException {
        final boolean full = Boolean.getBoolean("locations.full");
        final Path source = Path.of(full ? "docs/articles/data/locations.jsonld" : "src/test/resources/experiment/location/sample.jsonld");
        if (!Files.isRegularFile(source))
            throw new IOException("missing " + source + ", see docs/articles/data/locations-jsonld-README.txt");
        cluster();
        physicalAccess();
        final long start = System.nanoTime();
        try (final LocationBatches batches = new LocationBatches(source, plan)) {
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
                if (full) {
                    assertEquals(new long[]{29867, 30213, 29998}[i - 1], rows, local);
                    assertEquals(new long[]{3394, 3483, 3316}[i - 1], british, local);
                }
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
                    .append(',').append(plan.owned()).append(',').append((staged - start) / 1000000)
                    .append(',').append((loaded - staged) / 1000000).append(',').append((System.nanoTime() - loaded) / 1000000).append('\n');
            final String mode = plan.name().toLowerCase(Locale.ROOT);
            Files.writeString(Path.of("target/location-" + (full ? "full-" : "sample-") + mode + ".csv"), report);
            System.out.print(report);
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"1%2%3%3", "1%1%5%2", "90078%0%0%1", "90078%0%0%2"}, delimiter = '%')
    void batchSizes(final int a, final int b, final int c, final int size) {
        final int rounds = Math.ceilDiv(a + b + c, size);
        final int[] totals = new int[rounds];
        int preceding = 0;
        for (final int rows : new int[]{a, b, c}) {
            int start = 0;
            for (int round = 0; round < rounds; round++) {
                final int end = LocationBatches.boundary(round + 1, rounds, preceding, rows);
                assertTrue(end >= start, "worker slice moved backward");
                totals[round] += end - start;
                start = end;
            }
            assertEquals(rows, start);
            preceding += rows;
        }
        for (final int total : totals)
            assertTrue(total > 0 && total <= size, "invalid round size " + total);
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
