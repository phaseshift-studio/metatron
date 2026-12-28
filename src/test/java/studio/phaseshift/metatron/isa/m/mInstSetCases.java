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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.AbstractMetatronTest.checkEquality;
import static studio.phaseshift.metatron.AbstractMetatronTest.idem;

/** Each evaluator runs the same self-contained mtron expressions against their declared answers. */
public interface mInstSetCases {

    /** The shared rows expect literal answers. Transport exceptions must escape the evaluation. */
    static void checkCodeResult(final GraphittyLogger log, final String code, final String expected, final Obj actual) {
        if ("<ERROR>".equals(expected))
            assertTrue(actual.isFail(), () -> "should have failed: " + code + " => " + actual);
        else {
            final Obj answer = idem(expected);
            assertEquals(answer.c(), actual.c(), code);
            checkEquality(log, answer, actual, true);
        }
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

    @ParameterizedTest
    @CsvSource(value = {
            "map(_)                                                                       % noobj",
            "1.map(_)                                                                     % 1",
            "1.map(noobj)                                                                 % noobj",
            "1.map?int{?}<=int(noobj)                                                     % noobj",
            "1.map?{0}<=int(noobj)                                                        % noobj",
            "1.map?{0}<=int(noobj)                                                        % noobj",
            "1.map?{0}<=int(int{0}::100)                                                  % noobj",
            "1.map?{0}<=int(int{0}::100)                                                  % noobj",
            "{1,2,3,4}.map(_).plus(2)                                                     % {3,4,5,6}",
            "{1,2,3,4}.map(+2)                                                            % {3,4,5,6}",
            "{1,2,3,4}.map(map(+2))                                                       % {3,4,5,6}",
            "{1,2,3,4}.map(map(map(map(map(map(+2))))))                                   % {3,4,5,6}"
    }, delimiter = '%')
    default void testMap(final String code, final String expected) {
        checkExpression(code, expected);
    }

    /**
     * TAKE IS UP TO ITS COUNT, ONE OBJ AS A STREAM (Marko, 2026-11-26: {@code take?int{0,5}<=int{*}(5)} is "up to 5",
     * and {@code take(-1)} is no negative coefficient). The count is of positions, never a coefficient: a single obj
     * gave the count its coefficient, so {@code 1.take(5)} was {@code {5}1}, and {@code 1.skip(5)} ({@code {-4}1}) and
     * {@code [1,2,3]>-.take(-1).take(-1)} ({@code {-1}3}) failed take's range. Copies of one obj are the same obj from
     * either end, so a negative count takes as many of them as a positive one. A range of copies is taken bound for
     * bound, and what a stream has left after one is a range too, so the member after it is maybe taken ({@code {?}}).
     * Take and skip are {@code A{*}<=A{*}}, so the element type flows on from one to the next: the skip after a take
     * reads {@code int{*}}, where it read {@code #{*}}. A one-obj instruction after them resolves at runtime, as after
     * any stream that may be empty ({@code Inst.Helper.appliesPerObject}), so a stream of two types still maps.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '~', value = {
            "1.take(5)                                                                      % 1",
            "1.take(5).count()                                                              % 1",
            "1.skip(5)                                                                      % noobj",
            "1.take(0)                                                                      % noobj",
            "1.skip(0)                                                                      % 1",
            "{3}1.take(2)                                                                   % {2}1",
            "{3}1.skip(2)                                                                   % 1",
            "{3}1.take(7)                                                                   % {3}1",
            // a gather's argument reads the whole lhs, its count with it
            "{3}5.take(count())                                                             % {3}5",
            "{3}1.skip(3)                                                                   % noobj",
            "{3}1.skip(7)                                                                   % noobj",
            "{1,2}.take(1).take(5)                                                          % 1",
            "1.range(0,3)                                                                   % 1",
            // from the end
            "3.take(-1)                                                                     % 3",
            "3.skip(-1)                                                                     % noobj",
            "{3}1.take(-1)                                                                  % 1",
            "{3}1.skip(-1)                                                                  % {2}1",
            "{3}1.take(-7)                                                                  % {3}1",
            "[1,2,3]>-.take(-1).take(-1)                                                    % 3",
            "[1,2,3]>-.skip(-2).skip(-1)                                                    % noobj",
            "[1,2,3]>-.take(-2)                                                             % {3,2}",
            "[1,2,3]>-.skip(-1)                                                             % {2,1}",
            // a range of copies
            "{2,7}1.take(5)                                                                 % {2,5}1",
            "{2,7}1.skip(5)                                                                 % {0,2}1",
            "{2,7}1.take(1)                                                                 % 1",
            "{2,7}1.skip(1)                                                                 % {1,6}1",
            "{2,7}1.take(9)                                                                 % {2,7}1",
            "{2,7}1.skip(9)                                                                 % noobj",
            "{int{2,7}::1,2}.take(5)                                                        % {{2,5}1,{?}2}",
            "{int{2,7}::1,2}.skip(5)                                                        % {{0,2}1,{?}2}",
            // a span: a value's span curls up its copies, and a type's range of copies is no longer divided by its span
            // (fURI.c threw on {1,2}/{1,3}; fURITest.testCountWrite asserts the copies, as a type keeps its own vid)
            "{3}5{3}.take(4)                                                                % {4}5",
            "{3}5{3}.skip(4)                                                                % {5}5",
            "{1,3}int::T.take(2).count()                                                    % 2",
            "{1,3}int::T.skip(2).count()                                                    % 1",
            // a stream of two types
            "{2,'ab'}.take(2)                                                               % {2,'ab'}",
            "{2,'ab'}.skip(1)                                                               % 'ab'",
            "{2,'ab'}.take(-1)                                                              % 'ab'",
            "{2,'ab'}.take(2).count()                                                       % 2",
            "{2,'ab'}.take(2).plus(_)                                                       % {4,'abab'}",
            "{2,'ab'}.skip(1).plus(_)                                                       % 'abab'",
            // the element type flows through
            "{1,2,3}.take(2).skip(1).explain()>>format.has('skip +int[{][*][}]::T').count() % 1",
            "{1,2,3}.skip(1).take(1).explain()>>format.has('take +int[{][*][}]::T').count() % 1",
            "{1,2,3}.range(0,2).explain()>>format.has('take +int[{][*][}]::T +int[{][*][}]::T').count() % 1",
    }, delimiter = '%')
    default void testTakeIsUpToItsCount(final String code, final String expected) {
        checkExpression(code, expected);
    }

    /**
     * A WINDOW IS A SKIP AND A TAKE (Marko, 2026-11-26): {@code range(i,n)} is {@code skip(i).take(n)}, its offset skip's
     * count and its length take's. The body read n as a length, but {@code range_skip_take} rewrote literal bounds to
     * {@code skip(i).take(n - i)}, reading n as an end, so {@code range(1,4)} answered {@code {2,3,4}} while
     * {@code range(1,map(4))} answered {@code {2,3,4,5}}. A window running backwards took from the end:
     * {@code range(3,1)} was {@code skip(3).take(-2)}, all of {@code {4,5}}. A literal bound and a computed one now
     * answer the same window, and a negative length takes the last of what follows the offset, as {@code take(-n)} does.
     * A negative offset skips the last objs, as {@code skip(-n)} does, and that lays what is left out from the end
     * ({@code skip(-2)} is {@code {3,2,1}}), so the window after it is {@code {3,2}}, not {@code {1,2}}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5}.range(1,4)                       % {2,3,4,5}",
            "{1,2,3,4,5}.range(1,map(4))                  % {2,3,4,5}",
            "{1,2,3,4,5}.range(1,2)                       % {2,3}",
            "{1,2,3,4,5}.range(1,map(2))                  % {2,3}",
            "{1,2,3,4,5}.range(3,1)                       % 4",
            "{1,2,3,4,5}.range(3,map(1))                  % 4",
            "{1,2,3,4,5}.range(3)                         % 4",
            "{1,2,3,4,5}.range(4,3)                       % 5",
            "{1,2,3,4,5}.range(0,0)                       % noobj",
            "{1,2,3,4,5}.range(2,-2)                      % {5,4}",
            "{1,2,3,4,5}.range(2,map(-2))                 % {5,4}",
            "{1,2,3,4,5}.range(-2,2)                      % {3,2}",
            "{1,2,3,4,5}.range(-2,map(2))                 % {3,2}",
            "{1,2,3,4,5}.range(map(1),4)                  % {2,3,4,5}",
            "{3}5.range(1,1)                              % 5",
            "{3}5.range(1,map(1))                         % 5",
            "{1,2,3,4,5}.range(1,4).count()               % 4",
    }, delimiter = '%')
    default void testRangeIsASkipAndATake(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            //"{1,1.plus?int<=int(1),1.plus?int<=int(2),4}.prod()                   % 24",
            "{a,b,c}.prod()                                                         % a/b/c",
            "{a/b,c/d,e/f}.prod()                                                   % a/b/c/d/e/f",
            // "{a/b,c/d,e/f}.sum()                                                    % <+/+{3}>",
            "{10,5}-<{mult{3}(10),mult(1)}.sum{2}().sum()                           % 930",
            // a lst stream concatenates under its product (Marko, 2026-11-25); its sum is the word ring's
            "{[1],[2],[3]}.sum()                                                    % [{1,2,3}]",
            "{[a,b,c],[a,d,c]}.sum()                                                % [a,{b,d},c]",
            "{[1,2],[1,2]}.sum()                                                    % [{2}1,2]",
            "{[1,2],[3,4,5],[6,7,8]}.prod()                                          % [1,2,3,4,5,6,7,8]",
            "{[1,2],[3,4,5],[6,7,8]}.prod().>-                                       % {1,2,3,4,5,6,7,8}",
            "{[1,2],[3,4,5],[6,7,8]}.prod().>-.count()                               % 8",
            "{[1],[2],[3]}.prod()                                                    % [1,2,3]",
            "{[1],[2],[3]}.prod{10}()                                                % {10}[1,2,3]",
            // a stream bulks equal lsts, and a point there counts copies, as {2,{2}3}.prod() is 18: never a span
            "{[1],[2],[1]}.prod()                                                    % [1,1,2]",
            "{[a],{2}[b]}.prod()                                                     % [a,b,b]",
            "{[a,b],{2}[c,d]}.prod()                                                 % [a,b,c,d,c,d]",
            "{[a,b],{2}[c,d],{-1}[e]}.prod()                                         % <ERROR>",
            "{[1],[2],[3]}.prod()._/sum()\\_                             % [6]",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.>-                      % 10",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.merge{3,7}()            % int{3,7}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-                   % int{2}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-.sum()             % 20",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}()       % int{2}::36",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}().sum() % 72",
            "{[1],[2],[3]}.prod()._/sum()\\_                                         % [6]",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.>-                                  % 10",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.merge{3,7}()                        % int{3,7}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-                               % int{2}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-.sum()                         % 20",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}()                   % int{2}::36",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}().sum()             % 72",
            ///
            "{1=>2,2=>3,3=>4}.as(rec::T).reduce(|plus([=>]))                        % [1=>2,2=>3,3=>4]",
            // "{1,2,3,4,5}.reduce?<=int{*}(|plus(0))                                  % 15",
            // "{1,2,3,4,5}.reduce?int<=(|plus(0))                                  % 15",
            // TODO: why? "{1,2,3,4,5}.reduce?int<=int{*}(|plus(0))                 % 15",
            "{\"a\",\"b\",\"c\"}.>-' '                                                    % \"a b c\"",
            "{\"a\",\"b\",\"c\"}>-' '                                                     % \"a b c\"",
            "\"a b c\".-<' '                                                           % [\"a\", \"b\", \"c\"]",
            "\"a b c\".-<' '>-' '                                                      % \"a b c\"",
            "\"a b c\".split(' ').merge(' ')                                          % \"a b c\"",
            "{a,b,c}.>-/                                                            % a/b/c",
            "{a,b,c}>-/                                                             % a/b/c",
            "a/b/c.-</                                                              % [a,b,c]",
            "a/b/c.-</.>-/                                                          % a/b/c",
            "a/b/c.-</>-/                                                           % a/b/c",
            "a/b/c.split(/).merge(/)                                                % a/b/c",
            "a/b/c.split(/).merge(/).mult(<.>)                                      % a/b/c",
            "a/b/c.split(/).merge(/).mult(<..>)                                     % a/b",
    }, delimiter = '%')
    default void testReductions(final String code, final String expected) {
        checkExpression(code, expected);
    }
}
