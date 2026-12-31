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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/** Compare dispatch to nine locations with dispatch to three peers that each select three child machines. */
@Isolated("Harvests three peers and installs a reader in each child machine")
public class LocationDispatchTest extends Experiment {
    private static final String EXPANDED = "move(<//{1,2,3}::{m1,m2,m3}::>)";
    private static final String FACTORED = "move(<//{1,2,3}>).move(<~::{m1,m2,m3}::>)";
    private static final int[] ROWS = {9697, 10222, 10050, 10324, 10751, 10427, 9346, 9932, 9329};

    private static String child(final int i) {
        return "move(<//" + (i / 3 + 1) + "::m" + (i % 3 + 1) + "::>)..";
    }

    private static long wire(final String key) {
        return Machine.read(f("::net/analyzer/analysis/wire").extend(key)).intValue();
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    public void dispatch() throws IOException {
        final boolean full = Boolean.getBoolean("locations.full");
        final Path source = Path.of(full ? "docs/articles/data/locations.jsonld" : "src/test/resources/experiment/location/nine.jsonld");
        cluster();
        for (int i = 1; i <= 3; i++)
            run("1.move(<//{1,2,3}>).push(~::m" + i + "::).plus(1)");
        for (int i = 0; i < ROWS.length; i++) {
            final String p = child(i);
            run(p + "fsspace::[pattern=>fs:#,q=>[partq::[=>],mimeq::[=>]],route=>[fs:=><.>]]@~::mem/space/fs;");
            run(p + "obj_json::[=>]@reader;");
            run(p + "import(*reader/instset);");
            run(p + "<fs:" + source + "?mimeq=application/ld+json&partq=3/" + (i / 3 + 1) + "/3/" + (i % 3 + 1) + ">.to(~/sys/input)");
            if (!full) assertEquals(i + 1, number(p + "from?json{*}<=(*~/sys/input).take(1).as?rec<=json(rec::T)>>place_id"));
        }
        final StringBuilder report = new StringBuilder("plan,limit,rows,wall_ms,sent,recv,monads_recv,bytes_sent,bytes_recv\n");
        if (full) {
            measure(FACTORED, 500, 4500, report);
            measure(EXPANDED, 500, 4500, report);
        }
        for (int round = 0; round < (full ? 4 : 1); round++) {
            final boolean first = round % 2 == 0;
            measure(first ? FACTORED : EXPANDED, 12000, full ? 90078 : 9, report);
            measure(first ? EXPANDED : FACTORED, 12000, full ? 90078 : 9, report);
        }
        Files.writeString(Path.of("target/location-dispatch.csv"), report);
    }

    private static void measure(final String plan, final int limit, final int expected, final StringBuilder report) {
        final String code = "1.timeout(" + plan + ".from?json{*}<=(*~/sys/input).take(" + limit
                + ").as?rec<=json(rec::T).count().to(~/sys/rows),second::180.0).sum()";
        final long[] hits = new long[ROWS.length];
        for (int i = 0; i < ROWS.length; i++)
            hits[i] = number(child(i) + "*reader/cache>>hits");
        final long sent = wire("message/sent");
        final long recv = wire("message/recv");
        final long monads = wire("monad/recv");
        final long out = wire("byte/sent");
        final long in = wire("byte/recv");
        final long start = System.nanoTime();
        final long count = number(code);
        final long elapsed = System.nanoTime() - start;
        final long requests = wire("message/sent") - sent;
        final long replies = wire("message/recv") - recv;
        final long results = wire("monad/recv") - monads;
        final boolean factored = FACTORED.equals(plan);
        assertEquals(expected, count);
        assertEquals(factored ? 3 : 9, requests);
        assertEquals(requests, replies);
        assertEquals(9, results);
        report.append(factored ? "factored" : "expanded").append(',').append(limit).append(',').append(count)
                .append(',').append(elapsed / 1e6).append(',').append(requests).append(',').append(replies).append(',').append(results)
                .append(',').append(wire("byte/sent") - out).append(',').append(wire("byte/recv") - in).append('\n');
        for (int i = 0; i < ROWS.length; i++) {
            assertEquals(expected == 9 ? 1 : Math.min(limit, ROWS[i]), number(child(i) + "*~/sys/rows"), child(i));
            assertTrue(number(child(i) + "*reader/cache>>hits") > hits[i], child(i) + " must use its JSON reader");
        }
    }
}
