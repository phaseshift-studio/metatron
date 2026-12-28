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

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * HASH, THE PLACEMENT FUNCTION (Marko, 2026-11-28): rendezvous hashing over a sum of places, law_shard's default
 * partition function and a space route's placement. A write placed by it and a read that looks for it agree only if it
 * answers one place per obj, always among its places, the same on every call and on every machine, whatever the obj's
 * point coefficient, spread evenly, and moved only where a place is added or removed; a pattern, every key below its prefix, answers
 * every place (Marko, 2026-12-17). The stated places were computed by an
 * independent murmur3_x64_128 (seed 0, checked against the published test vector) under the weighted rendezvous score
 * w / -ln(u), every weight one, so they assert the algorithm, not only this implementation's answers.
 */
public class HashInstTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(value = {
            // one place holds everything
            "</data/g/marko>.hash(<//0>)                                  % <//0>",
            "5.hash(<//0>)                                                % <//0>",
            // the article's graph over two and three places: peter is the third place's, and the first's without it
            "</data/g/marko>.hash(<//{0,1,2}>)                            % <//2>",
            "</data/g/josh>.hash(<//{0,1,2}>)                             % <//0>",
            "</data/g/peter>.hash(<//{0,1,2}>)                            % <//0>",
            "</data/g/peter>.hash(<//{0,1}>)                              % <//0>",
            "</data/g/lop>.hash(<//{0,1}>)                                % <//0>",
            "</k/3>.hash(<//{0,1,2}>)                                     % <//1>",
            "</k/3>.hash(<//{0,1}>)                                       % <//1>",
            "</k/8>.hash(<//{0,1,2}>)                                     % <//1>",
            // a term is a new prefix at its place, scored by its place alone (Marko, 2026-12-02): its path moves nothing,
            // so every data set places a key where <//{0,1,2}> does, and the answer is the term the key is written under
            "</data/g/marko>.hash(<//{0,1,2}/data/+>)                     % <//2/data/+>",
            "</data/g2/marko>.hash(<//{0,1,2}/r/g>)                       % <//2/r/g>",
            "</data/g/peter>.hash(<//{0,1}/data/+>)                       % <//0/data/+>",
            // an obj's point coefficient is not its identity: {3}x is placed where x is, and keeps its point coefficient
            "{3}</k/3>.hash(<//{0,1,2}>)                                  % {3}<//1>",
            // a lst weighs each place by its count (Marko, 2026-11-28, the bias ?split carried): //0 takes two shares,
            // unit weights place as the sum places, and no place at all is refused
            "</data/g/peter>.hash([{2}<//0>,<//1>])                       % <//0>",
            "</data/g/josh>.hash([{2}<//0>,<//1>])                        % <//0>",
            "</k/3>.hash([<//0>,<//1>]).eq(</k/3>.hash(<//{0,1}>))         % true",
            "</k/3>.hash([,])                                             % <ERROR>",
            // the same obj answers the same place on every call, whatever its type
            "\"marko\".hash(<//{0,1,2}>).eq(\"marko\".hash(<//{0,1,2}>))   % true",
            "[a=>1].hash(<//{0,1,2}>).eq([a=>1].hash(<//{0,1,2}>))         % true",
            // a pattern names every key below its prefix (Marko, 2026-12-17), so it is at every place, their sum: a route
            // run on a data set's every entry answers its parts. A name places, so a pattern above the name moves nothing
            "</data/g/+>.hash(<//{0,1}>)                                  % <//{0,1}>",
            "</data/g/#>.hash(<//{0,1,2}/data/g>)                         % <//{0,1,2}/data/g>",
            "</data/g/+>.hash([{2}<//0>,<//1>])                           % <//{0,1}>",
            "</data/g/+>.hash(<//0>)                                      % <//0>",
            "</data/g/+>.hash(<//{0,1}>).mult(</data/g>)                  % <//{0,1}/data/g>",
            "</data/+/marko>.hash(<//{0,1,2}>)                            % <//2>",
    }, delimiter = '%')
    void testAnObjIsPlacedByItsHash(final String code, final String expected) {
        checkCodeParseApply(LOG, code.trim(), expected.trim());
    }

    /**
     * SPREAD EVENLY, AND MOVED ONLY BY THE PLACE THAT CHANGED: three hundred keys over three places is received as an
     * independent murmur3 places them, and adding the third place to two moves exactly the keys it wins, each to it.
     */
    @Test
    void testAddingAPlaceMovesOnlyTheKeysItWins() {
        final Map<String, Integer> three = new TreeMap<>();
        final Map<String, Integer> two = new TreeMap<>();
        int moved = 0;
        for (int k = 1; k <= 300; k++) {
            final String atThree = place("</k/" + k + ">.hash(<//{0,1,2}>)");
            final String atTwo = place("</k/" + k + ">.hash(<//{0,1}>)");
            three.merge(atThree, 1, Integer::sum);
            two.merge(atTwo, 1, Integer::sum);
            if (!atThree.equals(atTwo)) {
                assertEquals("//2", atThree, "key " + k + " moved between places that were there before: " + atTwo + " -> " + atThree);
                moved++;
            }
        }
        assertEquals(Map.of("//0", 99, "//1", 88, "//2", 113), three);
        assertEquals(Map.of("//0", 148, "//1", 152), two);
        assertEquals(113, moved, "the keys the new place wins, and no others");
    }

    /**
     * A WEIGHT IS A SHARE: three hundred keys over //0 weighing two and //1 weighing one is received two to one, as an
     * independent murmur3 places them under the same weighted score.
     */
    @Test
    void testAWeightIsAPlacesShare() {
        final Map<String, Integer> weighted = new TreeMap<>();
        for (int k = 1; k <= 300; k++)
            weighted.merge(place("</k/" + k + ">.hash([{2}<//0>,<//1>])"), 1, Integer::sum);
        assertEquals(Map.of("//0", 201, "//1", 99), weighted);
    }

    private static String place(final String code) {
        return Machine.evaluate(code).uriValue().toString();
    }
}
