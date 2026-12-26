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

package studio.phaseshift.metatron.isa;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

/**
 * The types the compiler reads from what is declared, as TypeHelper computes them.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class TypeHelperTest extends AbstractMetatronTest {

    /**
     * WHAT A FILTER BY A TYPE PASSES IS OF THAT TYPE (Marko, 2026-12-26: "isa(T) forces isa's rng to be T{?}"): the meet
     * of what comes in and the type, so a type within the filter's keeps its own, a union meets it member by member, a
     * union every member of which is within what comes in keeps its name, and anything else is the filter's type.
     */
    @ParameterizedTest
    @TestData(value = {
            "pet -> rec::T[?[name=>str::T]]@pet",
            "car -> rec::T[?[make=>str::T]]@car",
            "animal -> #::T[union(pet::T,car::T)]@animal"})
    @CsvSource(delimiter = '%', value = {
            // what comes in % the type the filter tests % the type of what passes
            "rec::T    % pet::T    % pet::T",     // a rec filtered by pet is a pet
            "pet::T    % pet::T    % pet::T",
            "pet::T    % rec::T    % pet::T",     // a pet filtered by rec stays a pet
            "pet::T    % animal::T % pet::T",     // ... and by a union it is a member of
            "animal::T % pet::T    % pet::T",     // a union filtered by one of its members is that member
            "rec::T    % animal::T % animal::T",  // a rec filtered by a union of recs is that union, by its name
            "int::T    % pet::T    % pet::T",     // apart: whatever passes is a pet
            "#::T      % pet::T    % pet::T"})    // nothing known: a pet
    void testAFilterByATypePassesTheMeetOfWhatComesInAndTheType(final String in, final String type, final String passes) {
        checkEquality(LOG, Machine.evaluate(passes),
                TypeHelper.meet(Machine.evaluate(in), Machine.evaluate(type).asType()), true);
    }
}
