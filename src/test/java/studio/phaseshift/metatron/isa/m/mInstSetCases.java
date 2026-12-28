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

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.AbstractMetatronTest.checkEquality;
import static studio.phaseshift.metatron.AbstractMetatronTest.idem;

/** Each evaluator runs the same self-contained mtron expressions against their declared answers. */
public interface mInstSetCases {

    /** The shared rows expect literal answers. Transport exceptions must escape the evaluation. */
    static void checkCodeResult(final GraphittyLogger log, final String code, final String expected, final Obj actual) {
        if ("<ERROR>".equals(expected))
            assertTrue(actual.isFail(), () -> "should have failed: " + code + " => " + actual);
        else
            checkEquality(log, idem(expected), actual, true);
    }

    void checkExpression(String code, String expected);

    @ParameterizedTest
    @CsvSource(value = {
            "1.plus(_)                                                              % 2",
            "1.plus(2)                                                              % 3",
            "1.plus(1.plus(1))                                                      % 3",
    }, delimiter = '%')
    default void testPlus(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{4}1.plus?int{5}<=int{5}(2)                                                    % <ERROR>",
            // "{1,4}1.plus?int{3}<=int{3}(2)                                                    % <ERROR>",
            // "{2,4}1.plus?int{3}<=int{3}(2)                                                  % <ERROR>",
    }, delimiter = '%')
    default void testUnsolvableMonads(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "true.gt(false)                                 % true",
            "false.lt(true)                                 % true",
            "5.gt(2.plus(1))                                % true",
            "1.5.lt(2.5)                                    % true",
            "'b'.gte('a')                                   % true",
            "<b>.gt(<a>)                                    % true",
            "{[a=>2],[a=>1]}.order()                        % <ERROR>",
            "[a=>1].gt([a=>2])                              % <ERROR>",
            "{[a=>2],[a=>1]}.sup()                          % <ERROR>",
            "{[b=>[a=>2]],[b=>[a=>1]]}.order(>>b)           % <ERROR>",
            "{1,'a'}.order()                                % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    default void testComparisons(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1,{2}3}.prod()                                                        % 9",
            "{2,{2}3}.prod()                                                        % 18",
            "{{3}2,{2}3}.prod()                                                     % 72",
            "{1,2,3,4}.prod()                                                       % 24",
            "1.prod()                                                               % 1",
            "int{5}::3.prod()                                                       % 243",
    }, delimiter = '%', quoteCharacter = '~')
    default void testProducts(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5}.reduce(|plus(0))                                           % 15",
            "{1,2,3,4,5}.reduce?#<=#{*}(|plus(0))                                   % 15",
            "{1,2,3,4,5}.as(int::T).reduce(|plus(0))                                % 15",
            "{int::1,int::2,int::3,int::4,int::5}.reduce(|plus(0))                  % 15",
            "{int::1,2,3,4,5}.reduce(|plus(0))                                      % 15",
            "{,}.reduce(|plus(0))                                                   % 0",
            "reduce(|mult(0))                                                       % 0",
            "{1,2,3,4,5}.reduce(|mult(2))                                           % 240",
            "{1,2,3,4,5}.reduce(|mult(1))                                           % 120",
            "{1,2,3,4,5}.reduce(|inst(2){ mult(*<0>) })                             % 240",
            "{1,2,3,4,5}.reduce(|inst(1){ mult(*<0>) })                             % 120",
            "{1,2,3,4,5}.reduce(|inst(0){ plus(*<0>) })                             % 15",
            "{1,2,3,4,5}.reduce(|inst(2){ mult(*0) })                               % 240",
            "{1,2,3,4,5}.reduce(|inst(1){ mult(*0) })                               % 120",
            "{1,2,3,4,5}.reduce(|inst(0){ plus(*0) })                               % 15",
    }, delimiter = '%', quoteCharacter = '~')
    default void testReduce(final String code, final String expected) {
        checkExpression(code, expected);
    }
}
