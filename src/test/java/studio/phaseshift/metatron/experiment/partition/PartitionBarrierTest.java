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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class PartitionBarrierTest extends Experiment {

    /** One route counts each page. An incomplete last page must survive, and an exact multiple emits no empty page. */
    @ParameterizedTest
    @CsvSource(value = {"999%1000", "1000%1000", "1001%1000", "1999%1000", "2000%1000", "2001%1000", "31%10", "31%1"}, delimiter = '%')
    void pages(final int count, final int size) {
        final String source = "1.{0," + (count - 1) + "}plus(1).partition?<=#{0," + size + "}(_ => count())";
        final List<Long> pages = new ArrayList<>();
        for (final Obj answer : Machine.evaluate(source).stream().toList()) {
            for (long i = 0; i < answer.c().min(); i++) pages.add(answer.intValue());
        }
        final List<Long> expected = new ArrayList<>();
        for (int left = count; left > 0; left -= size) expected.add((long) Math.min(left, size));
        assertEquals(expected.stream().sorted().toList(), pages.stream().sorted().toList(), source);
    }
}
