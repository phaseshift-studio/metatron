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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

/**
 * A LITERAL IS CONSTRUCTED BY THE INSTRUCTION THAT TAKES IT (Marko, 2026-12-26). A program read builds a value literal
 * with a type other than a base type, or a {@code @vid}, as written, its tid marked {@code ?proto}: its type's
 * constructor has not run, its predicate has not judged it and nothing is written at its vid. The instruction that
 * takes it as an argument constructs it right before it applies, and replaces it with what construction returns, so
 * the literal is constructed once, however many objs the instruction is applied to. The mark is no part of the tid:
 * equality, hashing and matching never see it, and it is never written. A type literal is constructed as it is read.
 */
public class ProtoTest extends AbstractMetatronTest {

    /**
     * AN INSTRUCTION CONSTRUCTS ITS LITERAL ONCE: tally's constructor counts its runs at /proto/count, so a row's count
     * is how many times its literal was constructed. A stream of three constructs it once, and so does a block
     * ({@code |}), which returns its argument unapplied, and so does a literal inside an argument, at any depth of rec,
     * lst, rel or bag ({@code [a=>[b=>tally::5]]}), which is no literal marked itself. An instruction no obj flows to is
     * never applied ({@code 1.is(false).plus(…)}), and a code a block returns ({@code |plus(tally::5)}) has not run:
     * neither constructs anything. A span in a lst lays its copies as it is read ({@code [tally::5{3}]}), and each copy
     * is a literal of its own, constructed by itself. Each row: the program % the constructions it made.
     */
    @ParameterizedTest
    @TestData(value = {"/proto/count -> 0", "int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally"})
    @CsvSource(value = {
            "tally::5; */proto/count                                % 1",
            "{1,2,3}..tally::5; */proto/count                       % 1",
            "{1,2,3}.plus(tally::5); */proto/count                  % 1",
            "{1,2,3}.plus(tally::5).plus(tally::6); */proto/count   % 2",
            "{1,2,3}.end()..tally::5; */proto/count                 % 1",
            "1.is(false).plus(tally::5); */proto/count              % 0",
            "1 | tally::5; */proto/count                            % 1",
            "[a=>tally::5]; */proto/count                           % 1",
            "{1,2,3}..[a=>[b=>tally::5]]; */proto/count             % 1",
            "|plus(tally::5); */proto/count                         % 0",
            "[tally::5{3}]; */proto/count                           % 3",
    }, delimiter = '%')
    void testAnInstructionConstructsItsLiteralOnce(final String code, final String constructions) {
        checkCodeParseApply(LOG, code, constructions);
    }

    /**
     * READING A PROGRAM CONSTRUCTS NOTHING: a value literal's type's constructor does not run and nothing is written at
     * its vid until something applies it, and a literal applied by itself, as a statement that is the literal alone
     * is, constructs on its own apply. A type literal is constructed as it is read: as a statement it declares
     * ({@code int::T[?>0]@proto_nat} registers proto_nat). A value read constructs as it reads.
     */
    @Test
    void testReadingAProgramConstructsNothing() {
        Machine.evaluate("/proto/count -> 0");
        Machine.evaluate("int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally");
        final Obj typed = Machine.parse("tally::5");
        final Obj anchored = Machine.parse("[a=>1]@/proto/read");
        Machine.parse("int::T[?>0]@proto_nat");
        checkCodeParseApply(LOG, "*/proto/count", "0");
        checkCodeParseApply(LOG, "*/proto/read", "noobj");
        checkCodeParseApply(LOG, "proto_nat::-1", "<ERROR>");
        typed.apply();
        anchored.apply();
        checkCodeParseApply(LOG, "*/proto/count", "1");
        checkCodeParseApply(LOG, "*/proto/read", "[a=>1]");
        ObjmtronSerializer.parse("[a=>5@/proto/value]");
        checkCodeParseApply(LOG, "*/proto/value", "5");
    }

    /**
     * THE MARK IS NO PART OF THE TID: a literal not yet constructed equals the obj it constructs to, and hashes alike,
     * so constructing it changes no table that holds it.
     */
    @Test
    void testALiteralEqualsTheObjItConstructsTo() {
        final Obj read = Machine.parse("[a=>1]@/proto/equal");
        final Obj constructed = read.apply();
        assertFalse(constructed.tid().isProto(), () -> constructed + " is constructed");
        checkEquality(LOG, read, Machine.parse("[a=>1]@/proto/equal"), true);
        checkEquality(LOG, read, constructed, true);
        assertEquals(read.hashCode(), constructed.hashCode());
    }

    /**
     * A LITERAL NOT YET CONSTRUCTED IS WRITTEN AS IT WAS WRITTEN, at the root, nested and in a bag: the text reads back
     * as the same literal, and writing that writes the same text. Nothing is constructed, so the memspace is not
     * mounted. Each row: the literal.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "proto_t::5",
            "[a=>1]@/proto/written",
            "proto_t::[a=>proto_t::5]",
            "[a=>{proto_t::5,proto_t::6}]",
            "{proto_t::5,proto_t::6}",
            "memspace::[pattern=>/proto/mem/#]@/proto/mem",
    }, delimiter = '%')
    void testALiteralIsWrittenAsItWasWritten(final String literal) {
        final Obj read = Machine.parse(literal);
        final String written = ObjmtronSerializer.single().write(read);
        final Obj back = Machine.parse(written);
        checkEquality(LOG, read, back, true);
        assertEquals(written, ObjmtronSerializer.single().write(back), () -> "the text is a fixpoint: " + written);
        assertFalse(written.contains("proto="), () -> written + " writes no mark");
    }

    /**
     * A REFUSED CONSTRUCTION IS LOCATED WHERE THE LITERAL WAS READ: its line and column, the type's refusal and the
     * literal. In a program it is the fail of the instruction that took the literal, which a catch() after it takes.
     */
    @Test
    void testARefusedConstructionIsLocatedWhereTheLiteralWasRead() {
        Machine.evaluate("int::T[?>0]@proto_pos");
        checkCodeRefusal(LOG, "1.plus(\n    proto_pos::-1)", "error at line 2, col 5: ");
        checkCodeRefusal(LOG, "1.plus(\n    proto_pos::-1)", "while constructing: proto_pos::-1");
        checkCodeParseApply(LOG, "proto_pos::-1.catch(0)", "0");
    }

    /**
     * THREADS THAT APPLY ONE INSTRUCTION AT ONCE CONSTRUCT ITS LITERAL ONCE: the instruction replaces its arguments
     * under its lock, and every thread after the first finds what the first constructed.
     */
    @Test
    void testThreadsApplyingOneInstructionConstructItsLiteralOnce() throws Exception {
        Machine.evaluate("/proto/count -> 0");
        Machine.evaluate("int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally");
        final Obj read = Machine.parse("plus(tally::5)");
        final Inst plus = read.isInst() ? read.asInst() : read.asCode().codeValue().getFirst();
        final Machine machine = Machine.current();
        final int threads = 8;
        final CountDownLatch go = new CountDownLatch(1);
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            final List<Future<Obj>> sums = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final long lhs = t;
                sums.add(pool.submit(() -> {
                    go.await();
                    return Machine.Helper.evalAt(machine, () -> plus.apply(jnt(lhs)));
                }));
            }
            go.countDown();
            for (int t = 0; t < threads; t++)
                assertEquals(jnt(t + 5), sums.get(t).get(60, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
        checkCodeParseApply(LOG, "*/proto/count", "1");
    }

    /**
     * A LITERAL A MOVE SHIPS IS CONSTRUCTED ON THE MACHINE THAT RUNS IT (Marko, 2026-12-25):
     * {@code 1.plus(2).move(//0)..memspace::[…]@x} mounted a space at home, where it was read, and another on //0. Here
     * the frame ::proto_a:: is the machine the move goes to, and only it declares where_t, whose constructor writes the
     * name of the machine that runs it at /proto/where.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] push(~::proto_a::)",
            "[STATE] int::T[][print(/proto/where -> (*~.vid()))]@where_t",
            "[STATE] move(<::>)",
            "5.move(<~::proto_a::>).map(where_t::1).count() % 1",
            "*/proto/where                                  % <::proto_a::>",
    })
    void testALiteralAMoveShipsIsConstructedOnTheMachineThatRunsIt() {
    }
}
