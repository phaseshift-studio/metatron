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

import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.AbstractMetatronTest.checkEquality;
import static studio.phaseshift.metatron.AbstractMetatronTest.idem;

/** Each evaluator runs the same mtron expressions against their declared answers. */
public interface mInstSetCases {

    /** Resolve expected calls locally, independently of the protocol under test. */
    static Obj expectedResult(final String expected) {
        final Obj parsed = idem(expected);
        return parsed.isCall() ? parsed.apply() : parsed;
    }

    /** Transport exceptions must escape the evaluation. */
    static void checkCodeResult(final GraphittyLogger log, final String code, final String expected, final Obj actual) {
        if ("<ERROR>".equals(expected))
            assertTrue(actual.isFail(), () -> "should have failed: " + code + " => " + actual);
        else
            checkCodeResult(log, code, expectedResult(expected), actual);
    }

    static void checkCodeResult(final GraphittyLogger log, final String code, final Obj answer, final Obj actual) {
        assertEquals(answer.c(), actual.c(), code);
        checkEquality(log, answer, actual, true);
        if (answer.isCaughtFail())
            assertEquals(ObjSerializer.Helper.failLevels(answer.asFail()), ObjSerializer.Helper.failLevels(actual.asFail()), code);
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

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "x -> noobj",
            "x -> {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}"
    })
    @CsvSource(value = {
            "1-<[_,_]                                                                 % [1,1]",
            "1-<|[is(gt(0))=>plus(6),_=>plus(100)].rng()                              % 7",
            "1-<|[is(gt(1))=>plus(6),_=>plus(100)].rng()                              % 101",
            "1-<[is(gt(0))=>plus(6),_=>plus(100)].rng()                               % {7,101}",
            "{1,2,3}-<|[is(gt(1))=>1.plus(5),_=>9.plus(89.plus(3))].rng()             % {101,6,6}",
            "{1,2,3}-<|[is(gt(1))=>plus(6),_=>plus(100)].rng()                        % {101,8,9}",
            "{1,2,3}-<[is(gt(1))=>plus(6),_=>plus(100)].rng()                         % {101,8,102,9,103}",
            "{1,2,3}-<[is(gt(1))=>plus(6),_=>plus(100)].rng().sum()                   % {101,8,102,9,103}.sum()",
            "{1,2,3}-<[is(gt(1))=>plus(6),_=>plus(100)].rng().sum().type()            % 1.type()",
            "{1,2,3}.split?rec<=int([_=>_,+2=>-<[_=>+10]])                            % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.split?<=int([_=>_,+2=>-<[_=>+10]])                               % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}-<?<=int([_=>_,+2=>-<[_=>+10]])                                   % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.-<?<=int[_=>_,+2=>-<[_=>+10]]                                    % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.split?rec<=int([_=>_,+2=>-<[_=>+10]])                            % *x",
            "{1,2,3}.split?<=int([_=>_,+2=>-<[_=>+10]])                               % *x",
            "{1,2,3}.-<?<=int([_=>_,+2=>-<[_=>+10]])                                  % *x",
            "{1,2,3}.-<?<=int[_=>_,+2=>-<[_=>+10]]                                    % *x",
            "{1,2,3}.split?rec<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(eq(*x))  % *x",
            "{1,2,3}.split?<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(eq(*x))     % *x",
            "{1,2,3}.-<?<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(eq(*x))        % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.-<?<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(neq(*x))       % noobj",
    }, delimiter = '%')
    default void testBranches(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // AN ARGUMENT IS REACHED BY SIGIL, NOT BY NAME — positionally with *<0>, or by the argument's own
            // sigil with *a. The argument here is an INST (plus(2)) applied to the lhs, so both give 1+2=3:
            //     "1.inst(+2){ *<0> }"                % 3
            //     "1.inst(a=>plus(2)){ *a }"          % 3
            // A bare word is not an argument reference at all: an unbound word is a URI. So `plus(a)` is
            // `plus(uri a)` — `a.plus(a)`, a multiplicity `{2}a` when the lhs is a uri, and "unable to
            // determine inst function" when the lhs is an int, because it tries to apply the uri as an
            // instruction. Neither outcome is about the stack, so neither belongs in a test here.
            // The constraint for the arg-frame traversal: a plain-name lookup must NEVER match an argument entry.
            // The 8 mInstSet cases below enforce that from the other side — they broke exactly when a plain
            // name began matching an entry in an argument frame.
            "1.inst(+2){ *<0> }                                                       % 3",
            "1.inst(a=>plus(2)){ *a }                                                 % 3",
            "1.inst(a=>plus(2)){ plus(*a) }                                           % 4",
            "10.(a=>plus(2)){ plus(*a) }                                              % 22",
            "10.inst?int<=str(a=>plus(2)){ plus(*a) }                                 % <ERROR>",
            "{1,3,8}.inst?int<=int(a=>plus(2)){ plus(*a) }                            % {4,8,18}",
            // AN ARGUMENT NAMED BY ITS OWN VID IS READ BY NAME (Marko, 2026-11-08: names in any instruction): a call that
            // names every argument keys its frame, so (plus(2)@a) reads as (a=>plus(2)) does
            "1.inst(plus(2)@a){ *a }                                                  % 3",
            "1.inst(plus(2)@a){ plus(*a) }                                            % 4",
            "{1,3,8}.inst?int<=int(plus(2)@a){ plus(*a) }                             % {4,8,18}",
            "{1,3,8}.xyz?int<=int(a=>plus(2)){ plus(*a) }                             % {4,8,18}", // TODO: should inline named inst definitions be allowed?
            "{1,2,3}.(){ *lhs }                                                       % {1,2,3}",
            "{1,2,3}.xyz?int<=int(x=>int::T){ *x + *lhs }                             % {2,4,6}",
            // A BODY READS ITS CALL THROUGH TWO FRAMES (Marko, 2026-12-03): *lhs and *args above, the args as computed
            // below, so a lst of args stays a lst and a user's own lhs is shadowed, not bulked with the lhs
            "5.inst(10{5}){ *args }                                                   % [10,10,10,10,10]",
            "5.inst(10,20){ *args/1 }                                                 % 20",
            "5.inst({2}int::T){ *0 + *1 }                                             % 10",
            "5.inst(x=>3){ *args }                                                    % [x=>3]",
            "5.inst(x=>3){ *args/x }                                                  % 3",
            "5.inst(x=>3){ *lhs + *x }                                                % 8",
            "5.inst(lhs=>3){ *lhs }                                                   % 5",
            "5.inst(lhs=>3){ *args/lhs }                                              % 3",
            "5.inst(args=>3){ *args/args }                                            % 3",
            // a key may be an instruction: it computes against the lhs, and the frame is keyed by what it answers
            "5.inst(as(uri::T)=>+5){ *5 }                                             % 10",
            "5.inst(?>0=>+5){ *args }                                                 % [5=>10]",
            "-5.inst(?>0=>+5){ *args }                                                % [=>]",
            // an inner body's frames shadow the outer's and are gone after it, and a java inst's thunk reads the body
            "5.inst(x=>3){ inst(x=>100){ *x + *lhs } }                                % 105",
            "5.inst(x=>3){ inst(x=>100){ *x }.plus(*x) }                              % 103",
            "5.inst(7){ {1,2}.map(plus(*0)).sum() }                                   % 17",
            //  "{1,2,3}.zzz?int<=int{*}(){ *lhs.sum() }                                  % 6"
    }, delimiter = '%')
    default void testLambda(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @Timeout(30)
    @ParameterizedTest
    @CsvSource(value = {
            "1.repeat(code=>plus(1),until=>loop().is(eq(10)))                                                                                   % 11",
            "1.repeat(code=>plus(1),until=>loop().is(eq(1)))                                                                                    % 2",
            "1.repeat(code=>plus(1),until=>loop().is(gt(3)))                                                                                    % 5",
            "1.repeat(code=>plus(1),until=>loop().is(lt(3)))                                                                                    % 1",
            "10.repeat(code=>plus(1),until=>loop().is(eq(5)))                                                                                   % 15",
            "0.repeat(code=>plus(1),until=>loop().is(eq(5)))                                                                                    % 5",
            "1.repeat(code=>mult(2),until=>loop().is(eq(4)))                                                                                    % 16",
            // Positional arguments start with esc. Here plus(1) escapes immediately, before the code runs.
            "1.repeat(plus(1),is(gt(10)))                                          % 1",
            "1.repeat(false,plus(1),is(gt(10)))                                    % 11",
            "1.repeat(code=>plus(1),until=>is(gt(10)))                                                                                          % 11",
            "1.repeat(code=>plus(1),until=>is(gt(4)))                                                                                           % 5",
            "1.repeat(code=>plus(1),until=>is(gte(4)))                                                                                          % 4",
            "1.repeat(code=>plus(1),until=>is(eq(5)))                                                                                           % 5",
            "1.repeat(code=>plus(1),until=>_.gt(4))                                                                                             % 5",
            "5.repeat(code=>plus(1),until=>is(gt(4)))                                                                                           % 5",
            "5.repeat(code=>minus(1),until=>is(eq(0)))                                                                                          % 0",
            "1.plus(10).repeat(code=>minus(1),until=>is(lt(0)))                                                                                 % -1",
            "1.repeat(code=>plus(2),until=>is(gt(10)))                                                                                          % 11",
            "1.repeat(code=>plus(1).plus(1),until=>is(gt(10)))                                                                                  % 11",
            "{10,20}.repeat(code=>plus(1),until=>is(gt(12)))                                                                                    % {20,13}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>true)                                                                         % {1,2,3,4,5,6}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>is(eq(3)))                                                                    % {3,6}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>loop().is(eq(3)))                                                             % {4,6}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>false)                                                                        % 6",
            "1.repeat(code=>plus(1),until=>loop().is(eq(10)),emit=>is(eq(5)))                                                                   % {5,11}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(3))).repeat(code=>mult(2),until=>loop().is(eq(2)))                                      % 16",
            "1.repeat(code=>_.repeat(code=>plus(1),until=>loop().is(eq(3))),until=>loop().is(eq(2)))                                            % 7",
            "1.repeat(code=>_.repeat(code=>plus(1),until=>loop().is(eq(2))),until=>loop().is(eq(4)))                                            % 9",
            "1.repeat(code=>_.repeat(code=>mult(2),until=>loop().is(eq(3))),until=>loop().is(eq(2)))                                            % 64",
            "1.repeat(code=>_.repeat(code=>_.repeat(code=>plus(1),until=>loop().is(eq(2))),until=>loop().is(eq(2))),until=>loop().is(eq(2)))    % 9",
            // a repeat past a barrier: the reducer's monad hands repeat a fresh state to count its loops in
            "{1,2,3}.sum().repeat(code=>plus(1),until=>loop().is(eq(2)))                                                                        % 8",
    }, delimiter = '%')
    default void testRepeat(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "fail::['bad']['really bad']['oh no'].catch('okay now')                   % \"okay now\"",
            "fail::['bad']['really bad']['oh no'].plus('okay now').catch(_)           % fail::['bad']['really bad']['oh no'].catch(_)",
            "1.plus(1).throw('bad').plus(2).plus(3).catch(_)                        % fail::['bad'].catch(_)",
            "1.plus(1).throw('bad').plus(2).catch(34).plus(3)                       % 37",
            "1.plus('a').catch(cause().cause().cause())                               % noobj",
            "1.plus('a').catch(cause().cause().cause().cause())                       % noobj",
            "1.plus('a').catch(throw('bad')).catch(_)                               % fail::['bad'].catch(_)",
            "1.plus(mult(throw('bad'))).mult(23).catch(34).plus(2)                  % 36",
            // The wire can render a caught fail and an uncaught fail alike. At end() only the uncaught one survives.
            "1.throw('bad');5                                                       % {fail::['bad'],5}",
            "1.throw('bad').catch(_);5                                              % 5",
            // A protocol contributes its own callers after the path frame.
            "1.plus(1).throw('bad').catch(_).path().has('apply_inst: /m/inst/path[?]rng=/m/str&dom=/m/fail').count() % 1",
    }, delimiter = '%')
    default void testFailureCatch(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1,1,1,1,1}.dedup()                       % 1",
            "int{3}::1.dedup()                         % 1",
            "{a,b,c}.dedup()                           % {a,b,c}",
            "{a,a,a,b,c,c}.dedup()                     % {a,b,c}",
            "{1,<1>,'1'}.dedup()                       % {1,<1>,'1'}",
            // an objs whose members share no path at all: the fold of its members' tids factors into a branch, so
            // the count has to ride on that union (MObjs.tid) or the objs can not satisfy the type it derives from
            "{[a,b],1,<c>}.dedup()                     % {[a,b],1,<c>}",
            //"{1,2,3}.dedup(map?int<=int(0))            % 0",
            "{[a=>1,b=>2],[a=>1,b=>3]}.dedup()         % {[a=>1,b=>2],[a=>1,b=>3]}",
            //"{[a=>1,b=>2],[a=>1,b=>3]}.dedup(>>a)      % {[a=>1,b=>2]}",
            // dedup takes no argument, and one given is run on the whole stream when the call runs: of rshift's
            // contracts only the generic admits strs, and it is bound (Inst.resolve's fallback)
            "{'a','b'}.dedup(>>active).count()          % 2",
    }, delimiter = '%')
    default void testDedup(final String code, final String expected) {
        checkExpression(code, expected);
    }

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            "1.and(gt(2),lt(5))                           % false",
            "1.or(gt(2),lt(5))                            % true",
            "3.or(lt(2),gt(5))                            % false",
            //"1.gt(2) & lt(5)                            % false",
            // and takes two to eight bools, so a lone predicate resolves no and
            "{1,2,3,4,5}.and(gt(2))                       % <ERROR>",
            "{1,2,3,4,5}.and(gt(2),lt(5))                 % {false,false,true,true,false}",
            "{1,2,3,4,5}.and(gt(2),eq(3),lt(5))           % {false,false,true,false,false}",
            "1.is(and(gt(2),lt(5)))                       % noobj",
            "3.is(true)                                   % 3",
            "3.is(gt(2))                                  % 3",
            "{1,2,3,4,5,5}.is(gt(2))                      % {3,4,5,5}",
            "3.is(and(gt(2),lt(5)))                       % 3",
            "{1,2,3,4,5}.is(and(gt(2),lt(5)))             % {3,4}",
            "{1,2,3,4,5}.is(and(gt(2),eq(3),lt(5)))       % 3",
    }, delimiter = '%')
    default void testAndOr(final String code, final String expected) {
        checkExpression(code, expected);
    }
}
