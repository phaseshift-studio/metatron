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
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.mTypes.REAL_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class RealTest extends AbstractObjTest {

    @ParameterizedTest
    @CsvSource(value = {
            "-2.0.as(real::T)                         % -2.0",
            "-2.0.as(int::T)                          % -2",
            "-102.1.as(int::T)                        % -102",
            "2.0.as(int::T)                           % 2",
            "2.1.as(int::T)                           % 2",
            "2.9.as(int::T)                           % 2",
            "3.9.as(int::T)                           % 3",
            "\"metatron\".as(real::T)                 % <ERROR>",
            "\"12.3\".as(real::T)                     % 12.3",
            "false.as(real::T)                        % 0.0",
            "true.as(real::T)                         % 1.0",
            "{10}-2.0.as(real::T)                     % {10}-2.0",
            "{15}2.as(real::T)                        % {15}2.0",
            //"{5}6.as?real{+}<=int{+}(real{10}::T)     % {50}6.0",
            "{2}false.as(real::T)                     % {2}0.0",

    }, delimiter = '%')
    public void testAs(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "2.0.pow(4.0)                              % 16.0",
            "2.0.pow(4.0).plus(1.0)                    % 17.0",
            "2.0.pow(4.0).plus(1.0).mult(2.0)          % 34.0",
            "10.5.plus(5.5)                            % 16.0",
            "10.0.mult(2.5)                            % 25.0",
            "10.0.minus(3.5)                           % 6.5",
            "0.0.plus(0.0)                             % 0.0",
            "1.0.mult(0.0)                             % 0.0",
            "-5.5.plus(10.5)                           % 5.0",
            "-2.5.mult(-2.0)                           % 5.0",
            // an int joins real arithmetic by its cast, never by coercion (Marko, 2026-11-23)
            "2.5.plus(1.as(real::T))                   % 3.5",
            // THE STREAM HAS THE COEFFICIENT (Marko, 2026-12-26): an operand is one real pulled from {2}1.5, and the
            // lhs's coefficient rides on the answer
            "2.5.plus({2}1.5)                          % 4.0",
            "{2}1.5.plus(2.5)                          % {2}4.0",
            "2.5.mult({3}2.0)                          % 5.0",
            // a stream of several types meets a mapper member by member (2026-12-26): int's neg bound for both failed 2.5
            "{1,2.5}.neg()                             % {-1,-2.5}",
    }, delimiter = '%')
    public void testMath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // NO COERCION ACROSS CARRIERS (Marko, 2026-11-23): an operand of another carrier is refused by name, as an
    // accessor refuses it ('a'.plus(1)); before 2026-12-26 each of these threw a null pointer
    @ParameterizedTest
    @CsvSource(value = {
            "2.5.plus(1)                               % 1 [int::T] unable to convert real::T",
            "2.5+1                                     % 1 [int::T] unable to convert real::T",
            "2.5.minus(1)                              % 1 [int::T] unable to convert real::T",
            "2.5.mult(2)                               % 2 [int::T] unable to convert real::T",
            "2.5.div(2)                                % 2 [int::T] unable to convert real::T",
            "2.5.plus('a')                             % a [str::T] unable to convert real::T",
    }, delimiter = '%')
    public void testMathRefusesByName(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }

    /**
     * A named upper bound is no infinity (cInt#bound), so a mean never counts a member that names its copies as endless,
     * and the unstated copies refuse. mtron writes no name on a value, so the member is built as Java and JSON build it.
     */
    @ParameterizedTest
    @CsvSource(value = {"n", "1,n"}, delimiter = '%')
    public void testMeanRefusesANamedBound(final String coefficient) {
        final Obj mean = Machine.parse("mean()").apply(objs(jnt(1), jnt(5).p(cInt.of(coefficient))));
        assertTrue(mean.isFail() && mean.asFail().message().contains("the bound n is named, not stated"), mean::toString);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1.0,2.0,3.0}.mean()                                             % 2.0",
            "{1.0,0.0}.mean()                                                 % 0.5",
            // A BULKED MEMBER COUNTS AS ITS COPIES (Marko, 2026-11-22): {1,1,4} is {{2}1,4}, mean 2.0, never 2.5
            "{1.0,1.0,4.0}.mean()                                             % 2.0",
            "{1,1,4}.mean()                                                   % 2.0",
            "{2,2,2,6}.mean()                                                 % 3.0",
            // sup and inf: a member's point coefficient does not weigh in, and the empty stream answers noobj, the bottom
            "{1.5,0.5,2.5}.sup()                                              % 2.5",
            "{1.5,0.5,2.5}.inf()                                              % 0.5",
            "{{3}0.5,2.5}.sup()                                               % 2.5",
            "{{3}0.5,2.5}.inf()                                               % 0.5",
            "{}.sup()                                                         % noobj",
            // the argument is the comparator, as order's: a projection keys the members, so a mixed stream answers too
            "{[a=>3],[a=>1],[a=>2]}.sup(_>>a)                                 % [a=>3]",
            "{[a=>3],[a=>1],[a=>2]}.inf(_>>a)                                 % [a=>1]",
            "{10,2.5,'1'}.sup(as(str::T))                                     % 2.5",
            "{1,'a',2.5}.inf(as(str::T))                                      % 1",
            // a tie falls to the members' written form, never to whichever came first: a bag has no first
            "{[a=>1,b=>1],[a=>1,b=>2]}.sup(_>>a)                              % [a=>1,b=>2]",
            "{[a=>1,b=>2],[a=>1,b=>1]}.sup(_>>a)                              % [a=>1,b=>2]",
            "{1.1,2.2,3.3}.mean().?>2.1.lt(2.3)                               % true", // java double too wiggly
            "{1.1,2.2,3.3}.mean().and(gt(2.1),lt(2.3))                        % true", // java double too wiggly
            "{1.1,2.2,3.3}.mean().and(gt(22.1),lt(42.3))                      % false", // java double too wiggly
            "{1.1,2.2,3.3}.mean().map(and(gt(22.1),lt(42.3)))                 % false", // java double too wiggly
            "{1.1,2.2,3.3}.mean().map(and(gt(2.1),lt(2.3)))                   % true", // java double too wiggly
            //"{1.1,2.2,3.3}.mean().map(gt(2.1) & lt(2.3))                      % true", // java double too wiggly
            //"{1.1,2.2,3.3}.mean().map(gt(442.1) & lt(233.3))                  % false", // java double too wiggly
            "{1.1,2.2,3.3}.mean().and(gt(32.1),lt(52.3))                      % false", // java double too wiggly
            //"{1.1,2.2,3.3}.mean().is(gt(32.1) & lt(52.3))                     % noobj",
            "1.1.mean()                                                       % 1.1",
            // an endless member outweighs the rest, and endless members weigh alike (Marko, 2026-12-29)
            "{1,2,35,{*}10}.mean()                                            % 10.0",
            "{1,{+}2}.mean()                                                  % 2.0",
            "{{+}2,{*}10}.mean()                                              % 6.0",
            "{1,{+}2,{*}10}.mean()                                            % 6.0",
            "{1.5,{+}0.5}.mean()                                              % 0.5",
            "{}.mean()                                                        % noobj",
            "[1.0,2.0,3.0]>-.mean()                                           % 2.0",
            "[1.0,2.0,3.0]-<[>-.mean(),>-.sum?real<=(),>-.prod?real<=()]      % [2.0,6.0,6.0]"
    }, delimiter = '%')
    public void testMean(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @Training(
            instruction = "ordering a real{*}::T stream yields a lst[real{*}]::T: when the {{{input}}} stream is applied to the {{{code}}} instruction, what is the result?",
            input = "{{{input}}}.{{{code}}}",
            output = "{{{expected}}}")
    @CsvSource(value = {
            "{1.1,2.2,3.3,4.4}                   %order()       %[1.1,2.2,3.3,4.4]",
            "{2.2,3.3,4.4,1.1}                   %order()       %[1.1,2.2,3.3,4.4]",
            "{4.4,2.2,3.3,1.1}                   %order()       %[1.1,2.2,3.3,4.4]",
            "{2.2,4.4,1.1,3.3}                   %order()       %[1.1,2.2,3.3,4.4]",
            "{3.3,1.1,2.2,4.4}                   %order()       %[1.1,2.2,3.3,4.4]",
            "{1.1,1.1,2.2,2.2,3.3,4.4}           %order()       %[real{2}::1.1,real{2}::2.2,3.3,4.4]",
            "{1.1,2.2,3.3,4.4,4.4,4.4,4.4}       %order()       %[1.1,2.2,3.3,real{4}::4.4]",
            "{2.2,1.1,2.2,3.3,2.2,3.3,4.4,2.2}   %order()       %[1.1,real{4}::2.2,real{2}::3.3,4.4]",
            "1.1                                 %order()       %[1.1]",
            "1.1                                 %order()       %[real{1}::1.1]",
            "real{5}::1.1                        %order()       %[real{5}::1.1]",
            "{-1.5,0.0,1.5}                      %order()       %[-1.5,0.0,1.5]",
            "{-5.5,-2.2,-10.1}                   %order()       %[-10.1,-5.5,-2.2]",
            ////////////////////////////////////////////////////////////////////////
            "{1.1,2.2,3.3,4.4}                   %order(* -1.0)       %[4.4,3.3,2.2,1.1]",
            "{2.2,3.3,4.4,1.1}                   %order(* -1.0)       %[4.4,3.3,2.2,1.1]",
            "{4.4,2.2,3.3,1.1}                   %order(* -1.0)       %[4.4,3.3,2.2,1.1]",
            "{2.2,4.4,1.1,3.3}                   %order(* -1.0)       %[4.4,3.3,2.2,1.1]",
            "{3.3,1.1,2.2,4.4}                   %order(* -1.0)       %[4.4,3.3,2.2,1.1]",
            "{1.1,1.1,2.2,2.2,3.3,4.4}           %order(* -1.0)       %[4.4,3.3,{2}2.2,{2}1.1]",
            "{1.1,2.2,3.3,4.4,4.4,4.4,4.4}       %order(* -1.0)       %[{4}4.4,3.3,2.2,1.1]",
            "{2.2,1.1,2.2,3.3,2.2,3.3,4.4,2.2}   %order(* -1.0)       %[4.4,{2}3.3,{4}2.2,1.1]",
            "1.1                                 %order(* -1.0)       %[1.1]",
            "1.1                                 %order(* -1.0)       %[real{1}::1.1]",
            "real{5}::1.1                        %order(* -1.0)       %[real{5}::1.1]",
            "{-1.5,0.0,1.5}                      %order(* -1.0)       %[1.5,0.0,-1.5]",
            "{-5.5,-2.2,-10.1}                   %order(* -1.0)       %[-2.2,-5.5,-10.1]",
    }, delimiter = '%')
    public void testOrder(final String input, final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, input, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "5.5.gt(3.3)                         % true",
            "5.5.gt(5.5)                         % false",
            "5.5.gt(7.7)                         % false",
            "5.5.lt(3.3)                         % false",
            "5.5.lt(5.5)                         % false",
            "5.5.lt(7.7)                         % true",
            "5.5.eq(5.5)                         % true",
            "5.5.eq(3.3)                         % false",
            "0.0.eq(0.0)                         % true",
            "-5.5.lt(0.0)                        % true",
            "-5.5.gt(-10.1)                      % true",
    }, delimiter = '%')
    public void testComparison(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1.1,2.2,3.3}.sum()                 % 6.6",
            "{10.5,20.5,30.0}.sum()              % 61.0",
            "{-5.5,5.5}.sum()                    % 0.0",
            "{1.5}.sum()                         % 1.5",
    }, delimiter = '%')
    public void testSum(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{2}3.2.prod()                        % 10.24",
            "{1.1,2.2,3.3}.prod()                 % 7.986",
            "{10.5,20.5,30.0}.prod()              % 6457.5",
            "{-5.5,5.5}.prod()                    % -30.25",
            "{1.5}.prod()                         % 1.5",
    }, delimiter = '%')
    public void testProd(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Real.plus, Real.minus and Real.mult weigh each operand by its copies (cInt#bound): an operand whose upper bound is
     * open runs to infinity and refuses. The instructions hand them one copy at a time, so a Java caller is what reaches
     * them with more.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "plus   % {3}2.5   % 1.0       % 8.5",
            "minus  % {3}2.5   % 1.0       % 6.5",
            "mult   % {2}2.5   % {2}1.0    % 10.0",
            "plus   % 2.5      % {+}1.0    % stream runs to infinity and does not converge",
            "minus  % {*}2.5   % 1.0       % stream runs to infinity and does not converge",
            "mult   % 2.5      % {2,}1.0   % stream runs to infinity and does not converge",
    }, delimiter = '%')
    public void testArithmeticWeighsEachOperandByItsCopies(final String op, final String lhs, final String rhs, final String expected) {
        final Real a = ObjmtronSerializer.parse(lhs).apply().asReal();
        final Real b = ObjmtronSerializer.parse(rhs).apply().asReal();
        if (expected.matches("-?[\\d.]+"))
            assertEquals(Double.parseDouble(expected), arithmetic(op, a, b).realValue(), 0.00001d);
        else
            assertEquals(expected, assertThrows(MTronException.class, () -> arithmetic(op, a, b)).getMessage());
    }

    private static Real arithmetic(final String op, final Real lhs, final Real rhs) {
        return switch (op) {
            case "plus" -> lhs.plus(rhs);
            case "minus" -> lhs.minus(rhs);
            default -> lhs.mult(rhs);
        };
    }

    /**
     * real's declared algebra, over two of its reals
     */
    @Override
    protected AlgebraTester algebra() {
        return new AlgebraTester().register(REAL_TYPE, real(23.5), real(12.5));
    }
}
