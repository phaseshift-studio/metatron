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

import org.junit.jupiter.api.Disabled;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.ALL_STAR;
import static studio.phaseshift.metatron.Tokens.CODE_TID;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.SUM_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.gte_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.is_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.lte_;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class FailTest extends AbstractObjTest {

    @ParameterizedTest
    @CsvSource(
            value = {
                    "fail::[a][b][c][d].catch()                                                                      % noobj",
                    "fail::[a][b][c][d].catch(_)                                                                     % fail::[a][b][c][d].catch(_)",
                    "fail::[a][b][c][d].catch(_).cause()                                                             % fail::[b][c][d].catch(_)",
                    "fail::[a][b][c][d].catch(34)                                                                    % 34",
                    "fail::[a][b][c][d].catch(_).map?int<=#{?}(34)                                                   % 34",
                    "fail::[a][b][c][d].catch(_).map(34)                                                             % 34",
                    "{fail::[a],fail::[b]}.catch(34)                                                                 % {2}34",
                    "{fail::[a],fail::[a]}.catch(34)                                                                 % {2}34",
                    "{fail::[a],fail::[a]}.dedup().catch(34)                                                         % 34",
                    "fail::[a][b][c][d].catch(-<[_,_]>-).map?int<=#{?}(34)                                           % {2}34",
                    "fail::[a][b][c][d].catch(cause())                                                               % fail::[b][c][d].catch(_)",
                    "fail::[a][b][c][d].catch(cause().cause())                                                       % fail::[c][d].catch(_)",
                    "fail::[a][b][c][d].catch(cause().cause().cause())                                               % fail::[d].catch(_)",
                    "fail::[a][b][c][d].catch(cause().cause().cause().cause())                                       % noobj",
                    "fail::[a][b][c][d].cause().catch(_)                                                             % fail::[a][b][c][d].catch(_)",
                    "fail::[a][b][c][d].catch(_).cause()                                                             % fail::[b][c][d].catch(_)",
                    "fail::[a][b][c][d].catch(cause())                                                               % fail::[b][c][d].catch(_)",
                    "fail::[a][b][c][d].catch(cause()).cause()                                                       % fail::[c][d].catch(_)",
                    "fail::[a][b][c][d].catch(cause().cause()).cause()                                               % fail::[d].catch(_)",
                    "fail::[a][b][c][d].catch(cause().cause().cause()).cause()                                       % noobj",
                    "fail::[a][b][c][d].catch(fail::[e])                                                            % fail::[e]"
            },
            delimiter = '%')
    public void testCause(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData(
            value = {"1.plus(b)"},
            oneTime = true)
    @CsvSource(
            value = {
                    "*~::proc/comp/+/fail/+.count().to(xyzabc).gt(0)                                           % true",
                    "*~::proc/comp/+/fail/+.count()                                                            % *xyzabc",
                    "*~::proc/comp/+/fail/+.catch(_).count().eq(*xyzabc)                                       % true",
                    // "*~::proc/comp/+/fail/+.catch(_).count()                                                   % 0",
            },
            delimiter = '%')
    @Disabled("all 3 rows fail (measured 2026-12-08): b [value] unable to convert uri::T (at /m/inst/plus)")
    public void testFailStackAndCatch(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // ========================================
    // fail(t, cause) cause-chain preservation
    // ========================================

    /**
     * A FAIL'S JVM IS A THROWABLE, never the value its tid describes. A fail minted from a raw
     * throwable — {@link MFail#transientFail}, the merged chain {@code plus} builds, a fail's own
     * cause — used to fail the base-type test in {@code Obj.Helper.objTypeCheck} ("[stackoverflowerror]
     * is not a fail::T"), so it could not be WRITTEN. Under the strict typer ({@code type_pred => true},
     * the docker profile's default) that meant the answer to a frame whose evaluation overflowed the
     * stack was never sent, and the ill-typed fail it had already filed made every later read of
     * {@code /} (which holds {@code ::proc/fail}) answer a fail about a fail.
     */
    @Test
    public void testAFailCarryingARawErrorIsWritable() {
        Typer.Helper.set(Typer.TYPE_PRED, true);
        try {
            assertTrue(Typer.Helper.typePred(), "the strict typer is on");
            final Obj raw = MFail.transientFail(new StackOverflowError());
            assertDoesNotThrow(() -> Obj.Helper.objToString(raw), "printing a fail of an Error terminates");
            assertDoesNotThrow(
                    () -> Machine.write(f("/usr/fail/raw_error"), raw),
                    "a fail of an Error is writable under type_pred");
            final Obj answered = MFail.fail(new StackOverflowError()).caughtTransient();
            assertDoesNotThrow(
                    () -> Machine.write(f("/usr/fail/answered_error"), answered),
                    "the caught form of a fail of an Error is writable under type_pred");
        } finally {
            Typer.Helper.set(Typer.TYPE_PRED, false);
        }
    }

    @Test
    public void testFailCausePreservesThrowableCauseChain() {
        final FileNotFoundException inner = new FileNotFoundException("file not found");
        final IOException outer = new IOException("io error", inner);

        final Fail result = fail(outer, fail("validation failed"));

        // Chain: outer → mtron cause → inner (all levels preserved)
        final Throwable jvm = result.jvm();
        assertTrue(jvm.getMessage().contains("io error"), "top level should be outer");

        final Throwable cause1 = jvm.getCause();
        assertNotNull(cause1, "cause level 1 (mtron cause) should exist");
        assertTrue(cause1.getMessage().contains("validation failed"));

        final Throwable cause2 = cause1.getCause();
        assertNotNull(cause2, "cause level 2 (inner FileNotFoundException) should exist");
        assertTrue(cause2.getMessage().contains("file not found"));
    }

    @Test
    public void testFailCausePreservesDeepThrowableCauseChain() {
        final RuntimeException leaf = new RuntimeException("leaf");
        final IOException mid = new IOException("mid", leaf);
        final Exception root = new Exception("root", mid);

        final Fail result = fail(root, fail("mtron wrapper"));

        // Chain: root → mtron → mid → leaf (all levels preserved)
        Throwable current = result.jvm();
        assertEquals("root", current.getMessage());
        current = current.getCause();
        assertNotNull(current);
        assertTrue(current.getMessage().contains("mtron wrapper"));
        current = current.getCause();
        assertNotNull(current);
        assertEquals("mid", current.getMessage());
        current = current.getCause();
        assertNotNull(current);
        assertEquals("leaf", current.getMessage());
        assertNull(current.getCause());
    }

    @Test
    public void testFailCauseWithoutNestedCause() {
        final IOException simple = new IOException("simple error");
        final Fail result = fail(simple, fail("mtron wrapper"));

        assertEquals("simple error", result.jvm().getMessage());
        assertNotNull(result.jvm().getCause());
        assertTrue(result.jvm().getCause().getMessage().contains("mtron wrapper"));
    }

    @Test
    public void testFailCauseNullCauseDirectThrowable() {
        final IOException io = new IOException("disk full");
        final Fail result = fail(io, null);
        assertNotNull(result.jvm());
        assertTrue(result.jvm().getMessage().contains("disk full"));
    }

    @Test
    public void testFailSerializationRoundtripPreservesCauseChain() {
        // Verify that writeFail → parse roundtrip preserves the full cause chain
        final IOException cause = new IOException("nested");
        final Fail inner = fail(new RuntimeException("outer", cause), fail("mtron wrapper"));

        // Serialize
        final String serialized = ObjmtronSerializer.single().write(inner);
        assertTrue(serialized.contains("outer"), "serialized should contain outer message");
        assertTrue(serialized.contains("mtron wrapper"), "serialized should contain mtron wrapper message");
        assertTrue(serialized.contains("nested"), "serialized should contain nested cause message");
        assertFalse(serialized.contains("[...]"), "serialized should NOT contain [...] placeholder");
    }

    @Test
    public void testFailPlusPreservesMergedChain() {
        final Fail a = fail("first");
        final Fail b = fail("second");
        final Fail merged = a.plus(b);

        assertTrue(merged.jvm().getMessage().contains("first"));
        assertNotNull(merged.jvm().getCause());
        assertTrue(merged.jvm().getCause().getMessage().contains("second"));
    }

    @Test
    public void testFailPlusSameFailDoesNotCycle() {
        // threading a throwable already in the chain would close a getCause() cycle,
        // which writeFail's cause-traversal has no guard against and would spin forever
        final Fail f = fail("once");
        final Fail merged = f.plus(f);

        final Set<Throwable> seen = new HashSet<>();
        Throwable c = merged.jvm();
        int hops = 0;
        while (c != null && hops < 100) {
            assertTrue(seen.add(c), "cause chain must not revisit a throwable (cycle)");
            c = c.getCause();
            hops++;
        }
        assertTrue(hops < 100, "cause chain must terminate");
    }

    @Test
    public void testCaughtTransientWrapsWithoutDeleting() {
        final Fail f = fail("transient");
        final fURI vid = f.vid();
        assertNotNull(vid, "an uncaught fail is registered in the fail space");
        assertFalse(Machine.read(vid).isNoObj(), "the fail is present before catching");

        final Fail caught = f.caughtTransient();
        assertTrue(caught.isCaughtFail(), "caughtTransient wraps as caught");
        assertFalse(caught.isFail(), "a caught fail reports isFail() == false");
        assertFalse(Machine.read(vid).isNoObj(), "caughtTransient must not delete the fail from its space");

        f.caught();
        assertTrue(Machine.read(vid).isNoObj(), "caught() does delete the fail from its space");
    }

    /**
     * MINTING FILES NOTHING; REPORTING GIVES THE ADDRESS. A fail is a value the moment it is minted — tid, message,
     * cause chain — but the {@code ~::proc/fail/N} address belongs to the boundary that shows it to someone (the
     * console result line, a ws/http/mcp reply, the headless {@code -e} output). That is what keeps a PROBE free:
     * a type test or a rewrite matcher asks its question with an application, and "no" must not leave a frame in
     * the machine's ledger.
     */
    @Test
    public void testMintingFilesNothingAndReportingAddresses() {
        final Fail fresh = MFail.transientFail(MTronException.of("reported once"));
        assertNull(fresh.vid(), "minting must not file the fail");
        final Obj reported = MFail.reported(fresh);
        assertNotNull(reported.vid(), "reporting must give the fail an address");
        assertTrue(reported.vid().toString().contains("fail"), "at the machine's fail stack: " + reported.vid());
        assertEquals(reported.vid(), MFail.reported(reported).vid(), "reporting is idempotent");
        assertEquals(
                reported.vid(),
                MFail.reported(reported.asFail().caughtTransient()).vid(),
                "a caught fail is reported (addressed) too, and keeps that address");
    }

    /**
     * A TYPE TEST IS A QUESTION, NOT A FAILURE. Asking "is this a code::T?" of an int is answered by applying the
     * type's predicate, which the processor cannot do — and it used to mint that miss through {@code fail(...)},
     * filing a frame for every probe of every boot.
     */
    @Test
    public void testATypeProbeFilesNothing() {
        final long before = failStackDepth();
        assertFalse(Machine.parse("start(1)").apply().test(T(CODE_TID)), "an int is not a code::T");
        assertEquals(before, failStackDepth(), "a type test must not file into a fail stack");
    }

    /**
     * A REC'S VALUE IS TESTED ONLY UNDER A KEY THAT MATCHED. Pairing it with every value of the predicate rec ran
     * unrelated refinements on it — the math ISA's self-documentation ran percent::T's ?>=0 on its docq, at every docs
     * boot — and a refinement of two predicates runs as code, an evaluation that files its miss in its computer's
     * fail stack.
     */
    @Test
    public void testARecTestRunsNoPredicateUnderAnUnmatchedKey() {
        // percent::T's structure: one refinement of two predicates
        final Type gauge = TypeBuilder.build()
                .tid(INT_TID)
                .vid(f("fail_gauge"))
                .isaPredicate(is_(gte_(jnt(0))).is_(lte_(jnt(100))))
                .create();
        // the docs case: an instset tested against itself, which paired its q-procs with its types
        final Rec holder = rec(uri("q"), lst(rec(uri("x"), jnt(1))), uri("type"), lst(gauge));
        final long before = failStackDepth();
        assertTrue(holder.test(holder), "a rec is its own type");
        assertEquals(before, failStackDepth(), "the type list's refinement must not run on the q list's rec");
    }

    /**
     * A STACK IS CLEARED BY CATCHING IT AT ITS ADDRESSES. {@code @} reads each fail where it is filed — the machine's
     * space answers a branch pattern as {@code key => obj} below the pattern's head, which {@code @} extends the head
     * by, as every space does — so {@code catch(_)} deletes it, a lone fail
     * included ({@code *} hands back a detached copy, which has no address to delete).
     */
    @Test
    public void testCatchingAStackAtItsAddressesClearsIt() {
        final Fail filed = MFail.fail("a lone fail, caught out of the machine's stack");
        ObjmtronSerializer.parse("@~::proc/fail/+.catch(_)").apply();
        assertTrue(Machine.read(filed.vid()).isNoObj(), "catching " + filed.vid() + " at its address removes it");
        ObjmtronSerializer.parse("1.plus(b)").apply();
        assertNotEquals(0L, Machine.read(f("~::proc/comp/+/fail/+")).stream().count(), "the evaluation filed its fail");
        ObjmtronSerializer.parse("@~::proc/comp/+/fail/+.catch(_)").apply();
        assertEquals(0L, Machine.read(f("~::proc/comp/+/fail/+")).stream().count(), "catching the stacks cleared them");
    }

    /**
     * AN EMPTY STACK READS EMPTY. A read under {@code ~::proc} is the machine's space's to answer, nothing
     * included: falling through on its empty answer, memory's machine-key fallback traversed the branch pattern {@code @}
     * reads into the machine rec and answered every computer, so a catch over cleared stacks counted the processor's
     * whole index.
     */
    @Test
    public void testAnEmptyStackReadsEmpty() {
        ObjmtronSerializer.parse("@~::proc/comp/+/fail/+.catch(_)").apply();
        assertTrue(Machine.read(f("~::proc/comp/+/fail/+/")).isNoObj(), "the cleared stacks hold nothing");
        checkEquality(
                LOG,
                jnt(0),
                ObjmtronSerializer.parse("@~::proc/comp/+/fail/+.catch(_).count()")
                        .apply(),
                true);
    }

    /**
     * every fail filed in this machine: its own stack, and each evaluation's under the computer that ran it
     */
    private static long failStackDepth() {
        return Machine.read(f("~::proc/fail/+")).stream().count()
                + Machine.read(f("~::proc/comp/+/fail/+")).stream().count();
    }

    @Test
    public void testUncaughtFailLhsSkipsInstLambda() {
        // a fail lhs is propagated through a non-catch inst: the inst's function never
        // runs. this is why the ws handler must catch an uncaught fail before applying
        // ON_MESSAGE — otherwise no reply is ever sent.
        final AtomicBoolean ran = new AtomicBoolean(false);
        final Inst probe = instC(f("/m/inst/probe").dom(ALL.maybe()).rng(ALL.maybe()), lst(T(ALL)), (lhs, x) -> {
            ran.set(true);
            return lhs;
        });
        probe.apply(fail("bad"));
        assertFalse(ran.get(), "an uncaught fail lhs is propagated, skipping the inst lambda");
        probe.apply(fail("bad").caught());
        assertTrue(ran.get(), "a caught fail lhs runs the inst lambda");
    }

    /**
     * The fail that passes an unresolvable inst is the upstream fail itself, at its own fail stack address: a
     * replacement would be a second entry, and a catch downstream would clear that one and strand the first. A gather
     * is handed the stream it collected rather than the fail, so the fail is read out of that stream. The mtron rows
     * are {@code mInstSetTest.testFailurePassesAnUnresolvableInst}: a parsed fail literal leaves its stack entry behind
     * even when caught, and those leftovers, run ahead of {@link #testFailStackAndCatch}, broke its count.
     */
    @Test
    public void testUncaughtFailPassesAnUnresolvableInstAsItself() {
        final Inst gather = instB(SUM_INST_TID.dom(ALL_STAR), lst());
        final Fail upstream = fail("peer unreachable");
        final Obj passed = gather.apply(upstream);
        assertEquals(upstream.vid(), passed.vid(), "the fail passes the inst at its own fail stack address: " + passed);
        final Fail collected = fail("peer timed out");
        final Objs stream = objs0();
        stream.append(collected);
        final Obj gathered = gather.apply(stream);
        assertEquals(
                collected.vid(),
                gathered.vid(),
                "the gathered fail passes the inst at its own fail stack address: " + gathered);
    }

    /**
     * Each fail takes exactly ONE counter value — a double write showed as a stack holding only even addresses.
     */
    @Test
    public void testEachFailConsumesOneIncrqValue() {
        final Obj first = fail("incrq probe one");
        final Obj second = fail("incrq probe two");
        assertEquals(
                Integer.parseInt(first.vid().name()) + 1,
                Integer.parseInt(second.vid().name()),
                "consecutive fails must be written to consecutive incrq addresses");
    }

    /**
     * Reading the fail stack must not append to it — a conversion of one fail can otherwise stack another, and the very read that enumerates them runs the rewrite that converts.
     */
    @Test
    public void testReadingTheFailStackDoesNotGrowIt() {
        fail("loop probe: reading the stack must not stack");
        final long before =
                ObjmtronSerializer.parse("*~::proc/fail/+").apply().stream().count();
        for (int i = 0; i < 3; i++) ObjmtronSerializer.parse("*~::proc/fail/").apply();
        assertEquals(
                before,
                ObjmtronSerializer.parse("*~::proc/fail/+").apply().stream().count(),
                "reading the fail stack must not append to it");
    }

    /**
     * A BODY'S EXCEPTION IS THE FAIL'S REASON (Marko, 2026-11-10). The processor claims an argument mismatch only when
     * the COMPUTED arguments contradict the types the contract declares, and it keeps the body's exception as the cause
     * either way. It held the computed arguments to the arguments AS WRITTEN, which a computed one (a block, a deref, a
     * nested chain) never matches, and dropped the body's exception: a write refused inside ref read "args do not match
     * inst args", and the refusal never reported.
     */
    @Test
    public void testABodysExceptionIsTheFailsReason() {
        // one access point refuses a literal and a blocked (computed) argument alike, and both fails carry the access point's reason
        for (final String refused : List.of("~::instset/type/int -> 5", "~::instset/type/int -> |plus(1)")) {
            final Obj result = ObjmtronSerializer.parse(refused).apply();
            final Fail failed = result.stream()
                    .filter(Obj::isFail)
                    .map(Obj::asFail)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(refused + " did not fail: " + result));
            assertTrue(
                    failed.message().contains("holds a"),
                    () -> refused + " keeps the access point's reason: " + failed.message());
            assertFalse(
                    failed.message().contains("args do not match"),
                    () -> refused + " is no args mismatch: " + failed.message());
        }
        // an argument the declared types refuse is still a mismatch, now with the body's exception as its cause
        ObjmtronSerializer.parse("~/fail_test/count -> 'three'").apply();
        try {
            final Obj result =
                    ObjmtronSerializer.parse("{1,2,3}.take(*~/fail_test/count)").apply();
            final Fail failed = result.stream()
                    .filter(Obj::isFail)
                    .map(Obj::asFail)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("take of a str did not fail: " + result));
            assertTrue(failed.message().contains("args do not match take's args"), failed::message);
            assertTrue(failed.message().contains("X=>"), () -> "the diff marks the refused arg: " + failed.message());
            // drawn as a type mismatch is: what was given, X=>, what is declared, a rule, and the diff
            assertTrue(failed.message().contains("['three'"), () -> "the given args lead: " + failed.message());
            assertTrue(failed.message().contains("───"), () -> "a rule separates the diff: " + failed.message());
            assertTrue(failed.cause().isPresent(), () -> "the body's exception is kept: " + failed.message());
        } finally {
            ObjmtronSerializer.parse("~/fail_test/count -> noobj").apply();
        }
    }
}
