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

package studio.phaseshift.metatron.experiment.partition;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.WireTrace;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

@Isolated("Measures the coordinator's WebSocket traffic across three peers")
public class PartitionTransportTest extends Experiment {

    private record Wire(long sent, long received, long bytes, long monads, long replies, long exchanges) {
        static Wire read() {
            return new Wire(counter("message/sent"), counter("message/recv"), counter("byte/sent"),
                    counter("monad/sent"), counter("monad/recv"), WireTrace.snapshot(0).exchanged());
        }

        private static long counter(final String key) {
            return Machine.read(f("::net/analyzer/analysis/wire/" + key)).orElse(jnt(0)).intValue();
        }
    }

    private static long measure(final String name, final String program, final int expected) {
        final Wire before = Wire.read();
        final long start = System.nanoTime();
        final var result = Machine.evaluate(program).stream().toList();
        final long elapsed = System.nanoTime() - start;
        final Wire after = Wire.read();
        System.out.printf("MEASURE,\"%s\",%d,%d,%d,%d,%d%n", name, expected, after.sent - before.sent,
                after.received - before.received, after.exchanges - before.exchanges, elapsed / 1000000);
        long members = 0;
        long lanes = 0;
        for (final Obj obj : result) {
            assertFalse(obj.isFail(), obj::toString);
            if (expected > 0) {
                final long copies = obj.c().min();
                members += copies * obj.intValue();
                lanes += copies;
            }
        }
        if (expected > 0) {
            System.out.printf("LANES,%s,%d,%d%n", name, lanes, members);
            assertEquals(expected, members, name);
            assertEquals(lanes, after.exchanges - before.exchanges, name);
            assertEquals(lanes, after.sent - before.sent, name);
            assertEquals(lanes, after.received - before.received, name);
            assertTrue(after.bytes > before.bytes, name);
            assertEquals(expected, after.monads - before.monads, name);
            assertEquals(lanes, after.replies - before.replies, name);
        }
        return lanes;
    }

    @Test
    void partition() {
        cluster();
        final String values = IntStream.range(0, 31).mapToObj(Integer::toString).collect(Collectors.joining(",", "{", "}"));
        final String routes = "(<//${mod(3).plus(1)}> => _ => count())";
        assertEquals(3, measure("default", values + ".partition" + routes, 31));
        assertEquals(3, measure("all", values + ".partition?<=#{*}" + routes, 31));
        assertEquals(10, measure("ten", values + ".partition?<=#{0,10}" + routes, 31));
        assertEquals(31, measure("one", values + ".partition?<=#{1}" + routes, 31));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-<.to", "-<.as(rel::T).to?<=#{*}", "-<.as(rel::T).to?<=#{0,10}",
            "-<.sum?<=#{0,10}().to", "-<.sum().to?<=#{*}", "to"})
    void write(final String tail) {
        cluster();
        final String record = IntStream.range(0, 30).mapToObj(i -> "k" + i + "=>" + i)
                .collect(Collectors.joining(",", "[", "]"));
        measure(tail, record + "." + tail + "(/data/g/);", 0);
        assertEquals(30, number("*/data/g/+.count()"), tail);
        long physical = 0;
        for (int peer = 1; peer <= 3; peer++)
            physical += number("*<//" + peer + "/data/g/+?d=p>.count()");
        assertEquals(30, physical, tail);
        for (int i = 0; i < 30; i++) assertEquals(i, number("*/data/g/k" + i), tail);
    }
}
