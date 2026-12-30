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

package studio.phaseshift.metatron.algebra.rewrite.plan;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.tool.ProfileTool;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;

/**
 * THE EQUATION KEEPS AN INSTRUCTION'S COEFFICIENTS (span-and-point-coefficient-algebra): a run of mult is the power of
 * its argument, {@code {n}mult(g)} is {@code ·gⁿ}, a span range {@code {m,n}} the sum {@code ·g^[m,n]}, {@code {?}} the
 * range {@code [0,1]} and {@code {+}} the plus {@code ·g⁺}; a point stands before the factor it counts, {@code c·gⁿ},
 * grouped from a number; and any other step with a coefficient is written as mtron writes it, {@code {n}a{c}(…)}. The
 * unity writes nothing, and {@code {0}} is the unity's run, {@code id()}, gone before the equation is read. Each row: the expression % its equation.
 */
public class EquationTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "7.mult(5).explain()>>equation                 % '7·5'",
            "7.{3}mult(5).explain()>>equation              % '7·5³'",
            "7.{12}mult(5).explain()>>equation             % '7·5¹²'",
            "7.{0}mult(5).explain()>>equation              % '7'",
            "7.{0,10}mult(5).explain()>>equation           % '7·5^[0,10]'",
            "7.{2,3}mult(5).explain()>>equation            % '7·5^[2,3]'",
            "7.{?}mult(5).explain()>>equation              % '7·5^[0,1]'",
            "7.mult{3}(5).explain()>>equation              % '7·3(5)'",
            "7.{2}mult{3}(5).explain()>>equation           % '7·3(5)²'",
            "7.{0,2}mult{3}(5).explain()>>equation         % '7·3(5)^[0,2]'",
            "7.mult{0,2}(5).explain()>>equation            % '7·[0,2](5)'",
            "7.mult{3}(5).{2}mult(4).explain()>>equation   % '(7·3(5))·4²'",
            "7.{2}mult(5).plus(1).explain()>>equation      % '7·5²+1'",
            "7.{2}plus(1).explain()>>equation              % '7.{2}plus(1)'",
            "7.{1,3}plus(1).explain()>>equation            % '7.{1,3}plus(1)'",
            "7.plus{3}(1).explain()>>equation              % '7.plus{3}(1)'",
            "7.{2}plus{3}(1).sum().explain()>>equation     % 'Σ(7.{2}plus{3}(1))'",
    })
    void the_equation_keeps_span_and_point(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "7.merge()          % 7.merge()",
            "7.merge(noobj)     % 7.merge()",
            "7.merge(2)         % 7.merge(2)",
            "7.get(noobj,2)     % 7.get(noobj,2)",
    })
    void the_equation_writes_positional_arguments(final String expression, final String expected) {
        assertEquals(expected, Equation.of(code(expression)));
    }

    /**
     * A keyed argument is its key and its term, so a call in it is written as the equation writes any call, and a type
     * is named. Each row: the expression % its equation.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "{1,2,3}.repeat(code=>plus(1),until=>loop()?>3)    % {1,2,3}.repeat(code=>+1,until=>loop().is(gt(3)))",
            "5.as(rec::T[?[name=>str::T]]@eq_person)          % 5.as(eq_person::T)",
            "5.as(int::T)                                     % 5.as(int::T)",
    })
    void the_equation_writes_a_keyed_argument_and_names_a_type(final String expression, final String expected) {
        assertEquals(expected, Equation.of(code(expression)));
    }

    /**
     * A read counts as its uri counts (Processor.Helper.read), and its equation says so: a term by its point, the whole
     * by the uri's copies. Each row: the expression % its equation.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "*<a/b>.explain()>>equation                    % 'b'",
            // A segment span visits b twice along one path. A segment point counts the read of that path.
            "*<a/b{2}>.explain()>>equation                 % 'b'",
            "*<a/{2}b>.explain()>>equation                 % '2b'",
            "*({2}<a/b>).explain()>>equation               % '2b'",
            "*<a/{{2}b,c}>.explain()>>equation             % '2b+c'",
            "*({3}<a/{{2}b,c}>).explain()>>equation        % '6b+3c'",
            // the copies fold into the address's points as the parser lays the read (Space.Helper.folded)
            "*({3}<a/b{2}>).explain()>>equation            % '3b'",
            "*({3}<a/{2}b>).explain()>>equation            % '6b'",
            // a negative point is a difference
            "*<a/{b,{-1}c}>.explain()>>equation            % 'b−c'",
            // a ranged point is no count, so the equation writes none
            "*<a/{{?}b,c}>.explain()>>equation             % 'b+c'",
    })
    void the_equation_counts_a_read(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PROGRAM'S EQUATION, ITS STEPS STATED AS LANE STEPS AND ITS PROFILE TABLE READ ITS ARGUMENTS AS WRITTEN
     * (2026-12-29). A pointer argument, an {@code !} over a lambda that counts its runs, a keyed {@code !*} to an address
     * where the same kind of auto is stored, and an {@code !} one level down in a bound instruction (where profile()
     * asks whether it is resolved), is evaluated only when the program runs, as projecting the same arguments
     * evaluates each. A branch's members are still read through its lanes (BranchInst), which run them too.
     */
    @Test
    void the_equation_a_stated_step_and_a_profile_evaluate_no_pointer_argument() {
        final AtomicInteger runs = new AtomicInteger();
        final Inst counter = instLambda((lhs, inst) -> {
            runs.incrementAndGet();
            return jnt(runs.get());
        });
        // a relative name, the machine's own: an auto written under /m is stored with its instructions
        Machine.write(f("inspection_counter"), auto_(counter).tryToInst());
        try {
            final Inst direct = block_(auto_(counter).tryToInst()).tryToInst().asInst();
            final Inst keyed = ObjmtronSerializer.parse("block(x=>!*inspection_counter)").asCall().tryToInst().asInst();
            final Inst bound = instLambda(lst(auto_(counter).tryToInst()), (lhs, inst) -> lhs);
            final Inst deep = block_(bound).tryToInst().asInst();
            final Code program = code(List.of(start_(jnt(1)).tryToInst().asInst(), direct, keyed, deep));
            runs.set(0);
            Equation.of(program);
            Shard.stated(direct, direct);
            Shard.stated(keyed, null);
            Shard.stated(deep, null);
            new ProfileTool(program, 40);
            assertEquals(0, runs.get(), "the equation, a stated step or the profile evaluated a pointer argument");
            assertEquals(1, direct.args().elements().toList().size(), "the direct pointer is the one argument");
            keyed.arg(0);
            assertEquals(1, bound.args().elements().toList().size(), "the bound instruction's pointer is its one argument");
            assertEquals(3, runs.get(), "projecting the arguments evaluates each pointer");
        } finally {
            Machine.write(f("inspection_counter"), noobj());
        }
    }
}
