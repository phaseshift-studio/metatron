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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.Tokens.M_ISA_TID;
import static studio.phaseshift.metatron.Tokens.PROTO;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * A LITERAL IS CONSTRUCTED BY THE INSTRUCTION THAT TAKES IT (Marko, 2026-12-26). A program read builds a value literal
 * with a type other than a base type, or a {@code @vid}, as written, its tid marked {@code ?proto}: its type's
 * constructor has not run, its predicate has not judged it and nothing is written at its vid. The instruction that
 * takes it, as an argument or inside one, constructs it right before it applies, and keeps what construction returns,
 * so the literal is constructed once, however many objs the instruction is applied to. The mark is no part of the tid:
 * equality, hashing and matching never see it, and it is never written. A type literal is constructed as it is read.
 */
public class ProtoTest extends AbstractMetatronTest {

    /**
     * AN INSTRUCTION CONSTRUCTS ITS LITERAL ONCE: tally's constructor counts its runs at /proto/count, so a row's count
     * is how many times its literal was constructed. A stream of three constructs it once, and so does a block
     * ({@code |}), which returns its argument unapplied, and so does a literal inside an argument, at any depth of rec
     * (a value or a key), lst or rel, which is no literal marked itself. An instruction no obj flows to is never applied
     * ({@code 1.is(false).plus(…)}), and a code a block returns ({@code |plus(tally::5)}) has not run: neither constructs
     * anything. A span in a lst lays its copies as it is read ({@code [tally::5{3}]}), and each copy is a literal of its
     * own, constructed by itself, while a power repeats one literal ({@code [[tally::5]{3}]}), constructed once. A code
     * that map applies is compiled for each obj ({@code Code.apply}), and each compile's instruction constructs a literal
     * whose type has a constructor, so tally in {@code map(plus(1).mult(tally::5))} constructs once per obj. Each row:
     * the program % the constructions it made.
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
            "[tally::5=>1]; */proto/count                           % 1",
            "(a=>tally::5); */proto/count                           % 1",
            "|plus(tally::5); */proto/count                         % 0",
            "[tally::5{3}]; */proto/count                           % 3",
            "[[tally::5]{3}]; */proto/count                         % 1",
            "{1,2,3}.map(plus(1).mult(tally::5)); */proto/count     % 3",
    }, delimiter = '%')
    void testAnInstructionConstructsItsLiteralOnce(final String code, final String constructions) {
        checkCodeParseApply(LOG, code, constructions);
    }

    /**
     * READING A PROGRAM CONSTRUCTS NOTHING: a value literal's type's constructor does not run and nothing is written at
     * its vid until something applies it, and a literal applied by itself, as a statement that is the literal alone
     * is, constructs on its own apply, a str's and a uri's as an int's. A power of a rec read with a vid is marked as
     * the rec it powers is, and constructs to what a value read writes. A type literal is constructed as it is read:
     * as a statement it declares ({@code int::T[?>0]@proto_nat} registers proto_nat). A value read constructs as it
     * reads.
     */
    @Test
    void testReadingAProgramConstructsNothing() {
        Machine.evaluate("/proto/count -> 0");
        Machine.evaluate("int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally");
        final Obj typed = Machine.parse("tally::5");
        final Obj anchored = Machine.parse("[a=>1]@/proto/read");
        final Obj written = Machine.parse("'s'@/proto/str");
        final Obj addressed = Machine.parse("<a/b>@/proto/uri");
        final Obj powered = Machine.parse("[a=>a]{2}@/proto/pow");
        Machine.parse("int::T[?>0]@proto_nat");
        checkCodeParseApply(LOG, "*/proto/count", "0");
        checkCodeParseApply(LOG, "*/proto/read", "noobj");
        checkCodeParseApply(LOG, "*/proto/str", "noobj");
        checkCodeParseApply(LOG, "*/proto/uri", "noobj");
        checkCodeParseApply(LOG, "*/proto/pow", "noobj");
        checkCodeParseApply(LOG, "proto_nat::-1", "<ERROR>");
        typed.apply();
        anchored.apply();
        written.apply();
        addressed.apply();
        powered.apply();
        checkCodeParseApply(LOG, "*/proto/count", "1");
        checkCodeParseApply(LOG, "*/proto/read", "[a=>1]");
        checkCodeParseApply(LOG, "*/proto/str", "'s'");
        checkCodeParseApply(LOG, "*/proto/uri", "<a/b>");
        checkCodeParseApply(LOG, "*/proto/pow", "[a=>[a=>a]]");
        ObjmtronSerializer.parse("[a=>a]{2}@/proto/pow_value");
        checkCodeParseApply(LOG, "*/proto/pow_value", "[a=>[a=>a]]");
        ObjmtronSerializer.parse("[a=>5@/proto/value]");
        checkCodeParseApply(LOG, "*/proto/value", "5");
    }

    /**
     * COMPILING A PROGRAM RUNS NONE OF IT ({@link Machine#compile}): it is parsed, rewritten, resolved and typed, and
     * nothing is written at a vid and no constructor runs until the compiled code runs, whose instructions construct
     * the literals they take.
     */
    @Test
    void testCompilingAProgramRunsNoneOfIt() {
        Machine.evaluate("/proto/count -> 0");
        Machine.evaluate("int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally");
        final Obj compiled = Machine.compile("5@/proto/compiled; 1.plus(tally::5)");
        checkEquality(LOG, bool(true), bool(compiled.isCode()), true);
        checkCodeParseApply(LOG, "*/proto/count", "0");
        checkCodeParseApply(LOG, "*/proto/compiled", "noobj");
        checkEquality(LOG, jnt(6), Machine.evaluate(compiled.asCode()), true);
        checkCodeParseApply(LOG, "*/proto/count", "1");
        checkCodeParseApply(LOG, "*/proto/compiled", "5");
    }

    /**
     * THE MARK IS NO PART OF THE TID: a literal not yet constructed equals the obj it constructs to, and hashes alike,
     * so constructing it changes no table it is in. A bag of marked literals is not marked itself.
     */
    @Test
    void testALiteralEqualsTheObjItConstructsTo() {
        final Obj read = Machine.parse("[a=>1]@/proto/equal");
        final Obj constructed = Machine.parse("[a=>1]@/proto/equal").apply();
        checkEquality(LOG, bool(true), bool(read.tid().isProto()), true);
        checkEquality(LOG, bool(false), bool(constructed.tid().isProto()), true);
        checkEquality(LOG, read, constructed, true);
        checkEquality(LOG, jnt(read.hashCode()), jnt(constructed.hashCode()), true);
        checkEquality(LOG, bool(false), bool(Machine.parse("{proto_t::5,proto_t::6}").tid().isProto()), true);
    }

    /**
     * THE MARK IS NO PART OF THE URI: a marked uri equals, hashes as, matches and is written as the uri without it, a
     * pattern's mark included.
     */
    @Test
    void testTheMarkIsNoPartOfTheUri() {
        final fURI marked = f("nat").q(PROTO, "1,1");
        checkEquality(LOG, bool(true), bool(marked.isProto()), true);
        assertEquals(f("nat"), marked);
        assertEquals(f("nat").hashCode(), marked.hashCode());
        assertTrue(f("nat").test(marked));
        assertTrue(marked.test(f("nat")));
        checkEquality(LOG, str("nat"), str(marked.toString()), true);
    }

    /**
     * A LITERAL NOT YET CONSTRUCTED IS WRITTEN AS IT WAS WRITTEN, at the root, nested and in a bag: the text reads back
     * as the same literal, and writing that writes the same text, with no mark. Nothing is constructed, so the memspace
     * is not mounted. Each row: the literal.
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
        checkEquality(LOG, str(written), str(ObjmtronSerializer.single().write(back)), true);
        assertFalse(written.contains("?" + PROTO), () -> written + " writes no mark");
    }

    /**
     * A REFUSED CONSTRUCTION IS LOCATED WHERE THE LITERAL WAS READ: its line and column, the type's refusal and the
     * literal, a literal inside an argument's too. In a program it is the fail of the instruction that took the
     * literal, which a catch() after it takes, for each obj it is applied to: a refusal records nothing
     * ({@link MInst#constructed()}), so no later apply takes the literal unconstructed.
     */
    @Test
    void testARefusedConstructionIsLocatedWhereTheLiteralWasRead() {
        Machine.evaluate("int::T[?>0]@proto_pos");
        checkCodeRefusal(LOG, "1.plus(\n    proto_pos::-1)", "error at line 2, col 5: ");
        checkCodeRefusal(LOG, "1.plus(\n    proto_pos::-1)", "while constructing: proto_pos::-1");
        checkCodeRefusal(LOG, "1.plus([a=>proto_pos::-1])", "error at line 1, col 12: ");
        checkCodeParseApply(LOG, "proto_pos::-1.catch(0)", "0");
        checkCodeParseApply(LOG, "{1,2,3}.plus(proto_pos::-1).catch(0)", "{0,0,0}");
    }

    /**
     * A STATEMENT APPLIED BY ITSELF CONSTRUCTS ITS LITERALS, at any depth, as an instruction constructs its arguments:
     * the boot runner applies each statement of a file with no instruction around it. A refusal there is located at
     * the line and column of the file, not of the statement.
     */
    @Test
    void testABootStatementConstructsItsLiterals() {
        Machine.evaluate("int::T[?>0]@proto_boot");
        final List<Machine.Helper.FileParseError> errors = new ArrayList<>();
        Machine.Helper.evaluate("[a=>5@/proto/boot];\n  proto_boot::-1", errors::add).toList();
        checkCodeParseApply(LOG, "*/proto/boot", "5");
        checkEquality(LOG, jnt(1), jnt(errors.size()), true);
        final String refusal = String.valueOf(errors.getFirst().parseException().getMessage());
        assertTrue(refusal.contains("error at line 2, col 3: "), refusal);
    }

    /**
     * A CODE WITH A LITERAL NOT YET CONSTRUCTED IS NEVER KEPT by the compile cache: its run constructs the
     * literal, so a kept code would hand the next run what the last one constructed, and {@code 5@x} would write x
     * once. Evaluated again, the text writes again.
     */
    @Test
    void testACodeHoldingALiteralIsCompiledAgain() {
        Machine.evaluate("5@/proto/cached");
        checkCodeParseApply(LOG, "*/proto/cached", "5");
        Machine.evaluate("/proto/cached -> 0");
        Machine.evaluate("5@/proto/cached");
        checkCodeParseApply(LOG, "*/proto/cached", "5");
    }

    /**
     * THREADS THAT APPLY ONE INSTRUCTION AT ONCE CONSTRUCT ITS LITERAL ONCE: the instruction replaces its arguments
     * under its lock, and every thread after the first finds what the first constructed. The constructor counts its
     * runs and lingers, so a thread that did not wait would construct its own.
     */
    @Test
    void testThreadsApplyingOneInstructionConstructItsLiteralOnce() throws Exception {
        final AtomicInteger constructions = new AtomicInteger();
        TypeBuilder.build().tid(INT_TID).vid(f("/proto/slow")).constructor(obj -> {
            constructions.incrementAndGet();
            linger(200);
            return obj;
        }).create();
        final Inst plus = inst(Machine.parse("plus(/proto/slow::5)"));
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
                checkEquality(LOG, jnt(t + 5), sums.get(t).get(60, TimeUnit.SECONDS), true);
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
        checkEquality(LOG, jnt(1), jnt(constructions.get()), true);
    }

    /**
     * AN INSTRUCTION GIVEN OTHER ARGUMENTS SEARCHES THEM AGAIN: once its arguments are found constructed, an instruction
     * records it ({@link MInst#constructed()}), and its later applies do not search them again. A copy of it with other
     * arguments ({@link Inst#args(Poly)}) has not had them searched, so it constructs the literal it was given.
     * tally's constructor counts its runs at /proto/count.
     */
    @Test
    void testAnInstructionGivenOtherArgumentsSearchesThemAgain() {
        Machine.evaluate("/proto/count -> 0");
        Machine.evaluate("int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally");
        final Inst plus = inst(Machine.parse("plus(tally::5)"));
        checkEquality(LOG, jnt(6), plus.apply(jnt(1)), true);
        checkEquality(LOG, bool(true), bool(plus instanceof MInst minst && minst.constructed()), true);
        checkEquality(LOG, jnt(7), plus.apply(jnt(2)), true);
        checkCodeParseApply(LOG, "*/proto/count", "1");
        final Inst given = plus.args(inst(Machine.parse("plus(tally::6)")).args());
        checkEquality(LOG, bool(false), bool(given instanceof MInst minst && minst.constructed()), true);
        checkEquality(LOG, jnt(7), given.apply(jnt(1)), true);
        checkCodeParseApply(LOG, "*/proto/count", "2");
    }

    /**
     * A LITERAL CONSTRUCTED IN PLACE IS UNMARKED ONLY ONCE IT IS JUDGED AND WRITTEN: while its predicate judges it, a
     * search still finds it marked, so no thread takes it unjudged. The predicate judges until the test has searched.
     */
    @Test
    void testALiteralIsUnmarkedOnlyOnceItIsJudged() throws Exception {
        final CountDownLatch judging = new CountDownLatch(1);
        final CountDownLatch searched = new CountDownLatch(1);
        final AtomicBoolean judged = new AtomicBoolean();
        TypeBuilder.build().tid(INT_TID).vid(f("/proto/judged")).predicate((obj, inst) -> {
            judging.countDown();
            await(searched);
            judged.set(true);
            return obj;
        }).create();
        final Obj literal = Machine.parse("/proto/judged::5");
        final Machine machine = Machine.current();
        final ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            final Future<Obj> constructed =
                    pool.submit(() -> Machine.Helper.evalAt(machine, () -> Obj.Helper.construct(literal)));
            assertTrue(judging.await(60, TimeUnit.SECONDS));
            checkEquality(LOG, bool(false), bool(Obj.Helper.isConstructed(literal)), true);
            searched.countDown();
            checkEquality(LOG, literal, constructed.get(60, TimeUnit.SECONDS), true);
            checkEquality(LOG, bool(true), bool(judged.get()), true);
            checkEquality(LOG, bool(true), bool(Obj.Helper.isConstructed(literal)), true);
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
    }

    /**
     * A CALL A FIBERED REC LIFTS ONTO ITS FIBERS CONSTRUCTS ITS LITERAL ONCE: the compiled call is its lift, which
     * constructs the call's literals before any fiber takes the call, so a bundle of two fibers constructs tally once.
     */
    @Test
    void testALiftedCallConstructsItsLiteralOnce() {
        Machine.evaluate("/proto/count -> 0");
        Machine.evaluate("int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@tally");
        Machine.evaluate("rec[a,b]::T[?[a=>int::T,b=>int::T]]@proto_pair");
        final Obj lifted = Machine.evaluate("proto_pair[a,b]::[a=>1,b=>2].plus(tally::5)");
        checkEquality(LOG, bool(false), bool(lifted.stream().anyMatch(Obj::isFail)), true);
        checkCodeParseApply(LOG, "*/proto/count", "1");
    }

    /**
     * A LITERAL JUDGED IN PLACE IS WHAT JUDGING MADE IT: judging binds a generic lst to the types of its elements, so
     * {@code lst[A,A]::[1,2]@x} is a {@code lst[int,int]}, the literal as the obj written at x, as a value read makes
     * it.
     */
    @Test
    void testALiteralJudgedInPlaceIsWhatJudgingMadeIt() {
        final boolean typePred = Typer.Helper.typePred();
        Typer.Helper.set(Typer.TYPE_PRED, true);
        try {
            final String bound = ObjmtronSerializer.parse("lst[A,A]::[1,2]").tid().toString();
            final Obj literal = Obj.Helper.construct(Machine.parse("lst[A,A]::[1,2]@/proto/bound"));
            checkEquality(LOG, str(bound), str(literal.tid().toString()), true);
            checkEquality(LOG, str(bound), str(Machine.evaluate("*/proto/bound").tid().toString()), true);
        } finally {
            Typer.Helper.set(Typer.TYPE_PRED, typePred);
        }
    }

    /**
     * CONSTRUCTION RUNS A TYPE'S CONSTRUCTOR WHERE THE READER RAN IT: an int, a bool or a rec runs it, once, as the
     * reader built those through their type, and a str, a real, a uri, a lst or a rel runs none, as the reader built
     * them directly. Each row: the kind % a value of it % the constructions its program read makes, applied.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "int  % 5      % 1",
            "bool % true   % 1",
            "rec  % [a=>1] % 1",
            "str  % 's'    % 0",
            "real % 1.5    % 0",
            "uri  % <a/b>  % 0",
            "lst  % [1,2]  % 0",
            "rel  % (a=>1) % 0",
    }, delimiter = '%', quoteCharacter = '~')
    void testAKindRunsItsTypesConstructorAsTheReaderDid(final String kind, final String value,
                                                        final int constructions) {
        final AtomicInteger runs = counted(kind);
        Machine.parse("/proto/kind_" + kind + "::" + value).apply();
        checkEquality(LOG, jnt(constructions), jnt(runs.get()), true);
    }

    /**
     * A VALUE READ RUNS NO CONSTRUCTOR THE READER NEVER RAN: a str, a real, a uri, a lst or a rel read as a value runs
     * none, as its program read, constructed, runs none. Each row: the kind % a value of it.
     */
    @ParameterizedTest
    @CsvSource(value = {"str % 's'", "real % 1.5", "uri % <a/b>", "lst % [1,2]", "rel % (a=>1)"}, delimiter = '%',
            quoteCharacter = '~')
    void testAValueReadRunsNoConstructorTheReaderNeverRan(final String kind, final String value) {
        final AtomicInteger runs = counted(kind);
        ObjmtronSerializer.parse("/proto/kind_" + kind + "::" + value);
        checkEquality(LOG, jnt(0), jnt(runs.get()), true);
    }

    /**
     * A TYPE IS NO LITERAL NOT YET CONSTRUCTED: the type read off a marked literal is unmarked, and so is the type a
     * later read of that name finds where the first read left it ({@code MType.T}).
     */
    @Test
    void testATypeReadOffALiteralIsUnmarked() {
        checkEquality(LOG, bool(false), bool(Machine.parse("proto_typed::5").type().tid().isProto()), true);
        checkEquality(LOG, bool(false), bool(Machine.parse("proto_typed::6").apply().type().tid().isProto()), true);
    }

    /**
     * A LITERAL A MOVE SHIPS IS CONSTRUCTED ON THE MACHINE THAT RUNS IT, and only there (Marko, 2026-12-25):
     * {@code 1.plus(2).move(//0)..memspace::[…]@x} mounted a space at home, where it was read, and another on //0. Here
     * the frame ::proto_a:: is the machine the move goes to. Both machines declare where_t, and each construction counts
     * at /proto/count, so one at home would count; the frame's writes the name of the machine that runs it at
     * /proto/where.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] /proto/count -> 0",
            "[STATE] int::T[][print(/proto/count -> (*/proto/count.plus(1)))]@where_t",
            "[STATE] push(~::proto_a::)",
            "[STATE] int::T[][print(/proto/where -> (*~.vid())).print(/proto/count -> (*/proto/count.plus(1)))]@where_t",
            "[STATE] move(<::>)",
            "5.move(<~::proto_a::>).map(where_t::1).count() % 1",
            "*/proto/where                                  % <::proto_a::>",
            "*/proto/count                                  % 1",
    })
    void testALiteralAMoveShipsIsConstructedOnTheMachineThatRunsIt() {
    }

    /**
     * A type of the kind at /proto/kind_&lt;kind&gt; whose constructor counts its runs.
     */
    private static AtomicInteger counted(final String kind) {
        final AtomicInteger runs = new AtomicInteger();
        TypeBuilder.build().tid(M_ISA_TID.extend(kind)).vid(f("/proto/kind_" + kind)).constructor(obj -> {
            runs.incrementAndGet();
            return obj;
        }).create();
        return runs;
    }

    private static void await(final CountDownLatch latch) {
        try {
            latch.await(60, TimeUnit.SECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Inst inst(final Obj read) {
        return read.isInst() ? read.asInst() : read.asCode().codeValue().getFirst();
    }

    private static void linger(final long millis) {
        try {
            Thread.sleep(millis);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
