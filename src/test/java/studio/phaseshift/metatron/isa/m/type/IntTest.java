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

package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.isa.m.mTypes.INT_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

public class IntTest extends AbstractObjTest {

    @ParameterizedTest
    @CsvSource(value = {
            "2 % plus(3) % 5",
            "{3}2 % plus(3) % {3}5"
    }, delimiter = '%')
    public void testAnchoredResult(final String value, final String operation, final String expected) {
        this.checkAnchoredResult(value, operation, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "1.as(str::T)                                                                   % \"1\"",
            "2.as(str::T)                                                                   % \"2\"",
            "1.as(real::T)                                                                  % 1.0",
            "2.as(real::T)                                                                  % 2.0",
            "{3}2.as(int::T)                                                                % {3}2",
            "{2}2.as(real::T)                                                               % {2}2.0",
            "{54,200}2.as(str::T)                                                           % {54,200}\"2\"",
            "{54,200}2.as(uri::T)                                                           % {54,200}<2>",
    }, delimiter = '%')
    public void testAsInst(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "does the mtron expression {{{lhs}}} match {{{rhs}}}?",
            input = "{{{lhs}}}.isa({{{rhs}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // a                                 % b                            % matches
            "1                                   % 1                            % true",
            "1                                   % int::T[]                     % true",
            "1                                   % str::T[]                     % false",
            "1                                   % int{0,4}::T[]                % true",
            "int{5}::1                           % int{0,4}::T[]                % false",
            "int{5}::1                           % int{*}::T[]                  % true",
            "int{0}::1                           % noobj{0}::T[]                % true",
            "int{**}::1                          % int{**}::T[]                 % true",
            "int{-1}::1                          % int{**}::T[]                 % true",
            "int{-1}::1                          % int{0,1}::T[]                % false",
            "int{-1}::1                          % int{-1,1}::T[]               % true"
    }, delimiter = '%')
    public void testMatches(final String lhs, final String rhs, final boolean matches) {
        AbstractMetatronTest.checkMatches(LOG, lhs, rhs, matches);
    }

    @Training(
            instruction = "what does the mtron expression {{{lhs}}}.{{{code}}} evaluate to?",
            input = "{{{lhs}}}.{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // a                                 % b                            % matches
            "1                                   % plus(2)                      % 3",
            "1                                   % plus(mult(10))               % 11",
            "1                                   % gt(0)                        % true",
            "1                                   % is(gt(0))                    % 1",
            "1                                   % isa(int::T[]).count().gt(0)  % true",
            "1                                   % isa(int::T[])                % 1",
            //  "1                                   % ~(str::T[])                  % false",
            "1                                   % ?str::T[]                    % noobj",
            "int{-1}::1                          % isa(int{**}::T[])            % int{-1}::1",
            "int{-1}::1                          % ?int{,}::T[]                 % int{-1}::1"
    }, delimiter = '%')
    public void testCode(final String lhs, final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, lhs, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "2.pow(4)                          % 16",
            "2.pow(4).plus(1)                  % 17",
            "2.pow(4).plus(1).mult(2)          % 34",
            "10.plus(5)                        % 15",
            "10.mult(5)                        % 50",
            "10.minus(3)                       % 7",
            "0.plus(0)                         % 0",
            "1.mult(0)                         % 0",
            "0.mult(100)                       % 0",
            "-5.plus(10)                       % 5",
            "-5.mult(-2)                       % 10",
    }, delimiter = '%')
    public void testMath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "bool::1                                                      % <ERROR>",
            "real::1                                                      % <ERROR>",
            "str::1                                                       % <ERROR>",
            "uri::1                                                       % <ERROR>",
            "lst::1                                                       % <ERROR>",
            "rec::1                                                       % <ERROR>",
            "inst::1                                                      % <ERROR>",
            // "code::1                                                    % <ERROR>",
            "3.plus(mult(2))                                              % 9",
            "{2,3}>-.plus(mult(2))                                        % {6,9}",
            "{2,3}.plus(mult(2))                                          % {6,9}",
            //"{2,3}.is?int{*}<=int{*}(in?bool{+}<=int{*}(int{2}::T[]))   % {2,3}",
            "{1,2,3}.plus(1).plus(2)                                      % {4,5,6}",
            "{1,2,3}.plus(1).plus(2).mult(2)                              % {8,10,12}",
            "{1,2,3}.plus(1).plus(2).mult(2).isa(int::T)                  % {8,10,12}",
            "{1,2,3}.plus(1).plus(2).mult(2).?str::T                      % noobj",
            "{1,2,3}.plus(1).plus(2).mult(2).?~str::T                     % noobj",
            "{int{-1}::1,int::1}                                          % noobj",
            // "start?int{-1,1}<=int{0}(int{-1}::1)>-{int::1}             % noobj"
    }, delimiter = '%')
    public void testBasic(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(reason = "asserts the (retrieved, remaining) PAIR of a Java-side take(count), whose count may be a range; the mtron take() and skip() each answer one side, so no single expression yields the expected column")
    @ParameterizedTest
    @CsvSource(value = {
            // UP TO THE COUNT (Marko, 2026-11-26): the head keeps at most |count| copies, the tail the rest, and a count
            // with no most keeps all. A count's sign is never a coefficient's: taking 11 of 10 copies was {11} and {-1},
            // and taking -5 of them {-5} and {15}. A copy keeps its sign, so anti-copies are taken the same way
            "int{10}::1         %int{5}       %int{5}::1          %int{5}::1",
            "int{10}::1         %int{3}       %int{3}::1          %int{7}::1",
            "int{4,10}::1       %int{3}       %int{3}::1          %int{1,7}::1",
            "int{10}::1         %int{10}      %int{10}::1         %int{0}::1",
            "int{10}::1         %int{10}      %int{10}::1         %noobj",
            "int{10}::1         %int{11}      %int{10}::1         %noobj",
            "int{0}::1          %int{0}       %int{0}::1          %int{0}::1",
            "int{0}::1          %int{10}      %noobj              %noobj",
            "int{0}::1          %int{-10}     %noobj              %noobj",
            "int{10}::1         %int{0}       %int{0}::1          %int{10}::1",
            "int{10}::1         %int{-5}      %int{5}::1          %int{5}::1",
            "int{-10}::1        %int{-5}      %int{-5}::1         %int{-5}::1",
            "int{10,}::1        %int{10,}     %int{10,}::1        %int{0}::1",
            "int{10,}::1        %int{1,}      %int{10,}::1        %noobj",
            "noobj,             %int{10}      %noobj              %noobj",
            "int{,10}::1        %int{,10}     %int{,10}::1        %noobj",
            "int{,10}::1        %int{1}       %int{-1,1}::1       %int{,9}::1",
            "int{1,10}::1       %int{1}       %int::1             %int{0,9}::1",
            "int{-10,-1}::1     %int{1}       %int{-1}::1         %int{-9,0}::1",
            "int{-10,-1}::1     %int{-1}      %int{-1}::1         %int{-9,0}::1",
            "int{-10,-10}::1    %int{10}      %int{-10}::1        %noobj",
            "int{-10,-8}::1     %int{-5}      %int{-5}::1         %int{-5,-3}::1",
            "int{-10,8}::1      %int{-5}      %int{-5,5}::1       %int{-5,3}::1",
            "int{-10}::1        %int{-10}     %int{-10}::1        %noobj",
    }, delimiter = '%')
    public void testTake(final String current, final String remove, final String retrieved, final String remaining) {
        super.testTake(current, remove, retrieved, remaining);
    }

    @Training(
            instruction = "what does the mtron expression {{{input}}}.{{{code}}} evaluate to?",
            input = "{{{input}}}.{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}         %order()       %[1,2,3,4]",
            "{2,3,4,1}         %order()       %[1,2,3,4]",
            "{4,2,3,1}         %order()       %[1,2,3,4]",
            "{2,4,1,3}         %order()       %[1,2,3,4]",
            "{3,1,2,4}         %order()       %[1,2,3,4]",
            "{1,1,2,2,3,4}     %order()       %[int{2}::1,int{2}::2,3,4]",
            "{1,2,3,4,4,4,4}   %order()       %[1,2,3,int{4}::4]",
            "{2,1,2,3,2,3,4,2} %order()       %[1,int{4}::2,int{2}::3,4]",
            "1                 %order()       %[1]",
            "int{5}::1         %order()       %[int{5}::1]",
            "{-1,0,1}          %order()       %[-1,0,1]",
            "{-1,0,1}          %order(+2)     %[-1,0,1]",
            "{-5,-2,-10}       %order()       %[-10,-5,-2]",
            "{-5,-2,-10}       %order(* -1)   %[-2,-5,-10]",
    }, delimiter = '%')
    public void testOrder(final String input, final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, input, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "5.gt(3)                           % true",
            "5.gt(5)                           % false",
            "5.gt(7)                           % false",
            "5.lt(3)                           % false",
            "5.lt(5)                           % false",
            "5.lt(7)                           % true",
            "5.eq(5)                           % true",
            "5.eq(3)                           % false",
            "5.gte(5)                          % true",
            "5.gte(3)                          % true",
            "5.gte(7)                          % false",
            "5.lte(5)                          % true",
            "5.lte(7)                          % true",
            "5.lte(3)                          % false",
            "0.eq(0)                           % true",
            "-5.lt(0)                          % true",
            "-5.gt(-10)                        % true",
    }, delimiter = '%')
    public void testComparison(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3}.sum()                     % 6",
            "{10,20,30}.sum()                  % 60",
            "{-5,5}.sum()                      % 0",
            "{1}.sum()                         % 1",
            "{}.sum?int<=int{*}(0)             % 0",
    }, delimiter = '%')
    public void testSum(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Int.plus and Int.mult weigh each operand by its copies (cInt#bound), as the int sum folds with plus: an operand
     * whose upper bound is open runs to infinity and refuses. The instructions hand them one copy at a time, so a Java
     * caller is what reaches them with more.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "plus   % {3}2   % 1      % 7",
            "mult   % {2}2   % {3}1   % 12",
            "plus   % 2      % {+}1   % stream runs to infinity and does not converge",
            "mult   % {*}2   % 1      % stream runs to infinity and does not converge",
    }, delimiter = '%')
    public void testArithmeticWeighsEachOperandByItsCopies(final String op, final String lhs, final String rhs, final String expected) {
        final Int a = ObjmtronSerializer.parse(lhs).apply().asInt();
        final Int b = ObjmtronSerializer.parse(rhs).apply().asInt();
        if (expected.matches("-?\\d+"))
            assertEquals(Long.parseLong(expected), arithmetic(op, a, b).intValue());
        else
            assertEquals(expected, assertThrows(MTronException.class, () -> arithmetic(op, a, b)).getMessage());
    }

    private static Int arithmetic(final String op, final Int lhs, final Int rhs) {
        return "plus".equals(op) ? lhs.plus(rhs) : lhs.mult(rhs);
    }

    /**
     * int's declared algebra, over two of its ints
     */
    @Override
    protected AlgebraTester algebra() {
        return new AlgebraTester().register(INT_TYPE, jnt(23), jnt(12));
    }
}
