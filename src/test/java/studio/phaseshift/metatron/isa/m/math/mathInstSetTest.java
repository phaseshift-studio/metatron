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

package studio.phaseshift.metatron.isa.m.math;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.M_ISA_INST_TID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Selector;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mathInstSetTest extends AbstractInstSetTest {

    public mathInstSetTest() {
        super(mathInstSet::new);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/m/inst/skip?decq.>>theory/right_monoid_action.verify(carrier=>[int{*}::T,nat::T],sample=>[[{1,2,3,4},{1,2}],[0,1,2,5]]) % true",
            "right_monoid_action_theory::[action=>!*/m/inst/take,monoid=>add_monoid].verify(carrier=>[int{*}::T,nat::T],sample=>[[{1,2,3,4}],[0,1,2]]) % false"
    })
    void rightMonoidAction(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @Timeout(30)
    @CsvSource(
            delimiter = '%',
            value = {
                    "1.timeout(plus(1),second::1.0)                                    % 2",
                    "1.timeout(plus(1).mult(3),millis::1000.0)                         % 6",
                    "{1,2,3}.timeout(plus(1),second::1.0)                              % {2,3,4}",
                    "1.timeout({0,3}plus(1),second::1.0)                               % {1,2,3,4}",
                    "1.timeout({*}neg(),millis::100.0)                               % <ERROR>",
                    "1.timeout({*}neg(),millis::100.0).catch(5)                      % 5",
                    "1.timeout({*}neg(),millis::100.0).catch(5).plus(1)              % 6",
                    "1.timeout(timeout({*}neg(),millis::100.0).catch(7),second::5.0) % 7",
            })
    public void testATimeoutAnswersInTimeOrFails(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The alarm's interrupt must not outlive the timeout: the thread that evaluated it, a pooled one most often, goes on
     * to evaluate the next program uninterrupted. An endless traversal ends after its time, and soon after.
     */
    @Test
    @Timeout(30)
    public void testATimeoutEndsOnTimeAndLeavesNoInterruptBehind() {
        final long start = System.nanoTime();
        final Obj cut = Machine.parse("1.timeout({*}neg(),millis::200.0)").apply(noobj());
        final long elapsed = (System.nanoTime() - start) / 1_000_000L;
        assertTrue(cut.isFail(), () -> "an endless traversal under a timeout answers a fail: " + cut);
        assertTrue(
                elapsed >= 200L && elapsed < 5_000L,
                () -> "it ends after its 200 ms, and soon after: " + elapsed + " ms");
        assertFalse(Thread.currentThread().isInterrupted(), "the alarm's interrupt must not outlive the timeout");
        checkCodeParseApply(LOG, "1.plus(1)", "2");
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // addition / subtraction / multiplication / division
                    "cmplx::[1.0,2.0] + cmplx::[-1.0,3.0]                  % cmplx::[0.0,5.0]",
                    // the complex sum folds from the complex zero: the sum of none is cmplx::[0.0,0.0], never the empty lst
                    "{cmplx::[1.0,2.0],cmplx::[3.0,4.0]}.sum()             % cmplx::[4.0,6.0]",
                    "{1,2}.?>5.sum?<=cmplx{*}()                            % cmplx::[0.0,0.0]",
                    // and only a complex input reaches it: a refined domain outranks the int sum on evidence, never for an
                    // input
                    // that says nothing (an inst body's last window {2,3}, a bag the type system reads as noobj)
                    "{1,1,2,3}.inst?int<=int{2}(){ sum() }                 % {2,5}",
                    "{1,2,3,4,5,6,7,8}.inst?int<=int{10}(){ sum() }        % 36",
                    // a complex window resolved when it runs is evidence by its members, and a bag is in the refinement
                    // only when
                    // every member is: [1.0,2.0] is a complex number, [3,4,5] is not, so that window takes lst's sum, the
                    // word
                    // ring's (Marko, 2026-11-25), which branches the two lsts rather than adding their numbers
                    "{cmplx::[1.0,2.0],cmplx::[3.0,4.0],cmplx::[5.0,6.0],cmplx::[7.0,8.0]}.inst?cmplx<=cmplx{2}(){ sum() } % {cmplx::[4.0,6.0],cmplx::[12.0,14.0]}",
                    "{[1.0,2.0],[3,4,5]}.inst?lst<=lst{2}(){ sum() }       % [{[1.0,2.0],[3,4,5]}]",
                    "cmplx::[1.0,2.0] - cmplx::[3.0,4.0]                   % cmplx::[-2.0,-2.0]",
                    "cmplx::[1.0,2.0] * cmplx::[3.0,4.0]                   % cmplx::[-5.0,10.0]",
                    "cmplx::[1.0,2.0].div(cmplx::[1.0,1.0])                % cmplx::[1.5,0.5]",
                    // unary
                    "cmplx::[1.0,2.0].neg()                                % cmplx::[-1.0,-2.0]",
                    "cmplx::[1.0,1.0].inv()                                % cmplx::[0.5,-0.5]",
                    "cmplx::[1.0,2.0].conjugate()                          % cmplx::[1.0,-2.0]",
                    "cmplx::[3.0,4.0].abs()                                % 5.0",
                    "cmplx::[1.0,1.0].arg()                                % 0.7853981633974483",
                    // zero / one
                    "cmplx::[1.0,2.0].zero()                               % cmplx::[0.0,0.0]",
                    "cmplx::[1.0,2.0].one()                                % cmplx::[1.0,0.0]",
                    // theory_unit_removal — plus(zero) / mult(one) collapse to the operand
                    "cmplx::[1.0,2.0] + cmplx::[0.0,0.0]                   % cmplx::[1.0,2.0]",
                    "cmplx::[1.0,2.0] * cmplx::[1.0,0.0]                   % cmplx::[1.0,2.0]",
                    "cmplx::[1.0,2.0].plus(cmplx::[0.0,0.0])               % cmplx::[1.0,2.0]",
                    "cmplx::[1.0,2.0].mult(cmplx::[1.0,0.0])               % cmplx::[1.0,2.0]",
                    // law_involution — neg is an involution, so neg().neg() collapses to identity
                    "cmplx::[1.0,2.0].neg().neg()                          % cmplx::[1.0,2.0]",
                    "cmplx::[1.0,2.0].neg().neg().plus(cmplx::[3.0,4.0])   % cmplx::[4.0,6.0]",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testComplex(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(
            reason =
                    "the row asserts a nominal unit conversion that the expression does not perform: mm::10.0.as(cm::T) fails with 'is not a cm::T [nominal]', so the cited expression never yields the expected value")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // int to byte units
                    "1024.0.as(kB::T)                                                                    % kB::1024.0",

                    // bB conversions (identity and upward)
                    "bB::1024.0.as(bB::T)                                                                % bB::1024.0",
                    "bB::1024.0.as(kB::T)                                                                % kB::1.0",
                    "bB::1048576.0.as(mB::T)                                                             % mB::1.0",
                    "bB::1073741824.0.as(gB::T)                                                          % gB::1.0",

                    // kB conversions (downward, identity, and upward)
                    "kB::1.0.as(bB::T)                                                                   % bB::1024.0",
                    "kB::1024.0.as(kB::T)                                                                % kB::1024.0",
                    "kB::1024.0.as(mB::T)                                                                % mB::1.0",
                    "kB::1048576.0.as(gB::T)                                                             % gB::1.0",
                    "kB::1073741824.0.as(tB::T)                                                          % tB::1.0",

                    // mB conversions (downward, identity, and upward)
                    "mB::1.0.as(bB::T)                                                                   % bB::1024.0.mult(1024.0)",
                    "mB::1.0.as(kB::T)                                                                   % kB::1024.0",
                    "mB::1.0.as(mB::T)                                                                   % mB::1.0",
                    "mB::1024.0.as(gB::T)                                                                % gB::1.0",
                    "mB::1048576.0.as(tB::T)                                                             % tB::1.0",
                    "mB::1073741824.0.as(pB::T)                                                          % pB::1.0",

                    // gB conversions (downward, identity, and upward)
                    "gB::1.0.as(bB::T)                                                                   % bB::1024.0.mult(1024.0).mult(1024.0)",
                    "gB::1.0.as(kB::T)                                                                   % kB::1024.0.mult(1024.0)",
                    "gB::1.0.as(mB::T)                                                                   % mB::1024.0",
                    "gB::1.0.as(gB::T)                                                                   % gB::1.0",
                    "gB::1024.0.as(tB::T)                                                                % tB::1.0",
                    "gB::1048576.0.as(pB::T)                                                             % pB::1.0",

                    // tB conversions (downward, identity, and upward)
                    "tB::1.0.as(bB::T)                                                                   % bB::1024.0.mult(1024.0).mult(1024.0).mult(1024.0)",
                    "tB::1.0.as(kB::T)                                                                   % kB::1024.0.mult(1024.0).mult(1024.0)",
                    "tB::1.0.as(mB::T)                                                                   % mB::1024.0.mult(1024.0)",
                    "tB::1.0.as(gB::T)                                                                   % gB::1024.0",
                    "tB::1.0.as(tB::T)                                                                   % tB::1.0",
                    "tB::1024.0.as(pB::T)                                                                % pB::1.0",

                    // pB conversions (downward and identity)
                    "pB::1.0.as(bB::T)                                                                   % bB::1024.0.mult(1024.0).mult(1024.0).mult(1024.0).mult(1024.0)",
                    "pB::1.0.as(kB::T)                                                                   % kB::1024.0.mult(1024.0).mult(1024.0).mult(1024.0)",
                    "pB::1.0.as(mB::T)                                                                   % mB::1024.0.mult(1024.0).mult(1024.0)",
                    "pB::1.0.as(gB::T)                                                                   % gB::1024.0.mult(1024.0)",
                    "pB::1.0.as(tB::T)                                                                   % tB::1024.0",
                    "pB::1.0.as(pB::T)                                                                   % pB::1.0",

                    // Multi-step conversions (skip levels)
                    "bB::1099511627776.0.as(tB::T)                                                       % tB::1.0",
                    "bB::1125899906842624.0.as(pB::T)                                                    % pB::1.0",
                    "kB::1099511627776.0.as(pB::T)                                                       % pB::1.0",

                    // Larger values
                    "kB::2048.0.as(mB::T)                                                                % mB::2.0",
                    "mB::2048.0.as(gB::T)                                                                % gB::2.0",
                    "gB::2048.0.as(tB::T)                                                                % tB::2.0",
                    "tB::2048.0.as(pB::T)                                                                % pB::2.0",
                    "pB::2.0.as(tB::T)                                                                   % tB::2048.0",
                    "tB::2.0.as(gB::T)                                                                   % gB::2048.0",
                    "gB::2.0.as(mB::T)                                                                   % mB::2048.0",
                    "mB::2.0.as(kB::T)                                                                   % kB::2048.0",
                    "kB::2.0.as(bB::T)                                                                   % bB::2048.0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testConversions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Test
    public void testNominalTyping() {
        assertTrue(real(43.0, MATH_NANOS_TID, null).testNominally(NANOS_TYPE));
        assertTrue(real(43.0, MATH_NANOS_TID, null).testNominally(TIME_TYPE));
        assertTrue(real(43.0, MATH_MICROS_TID, null).testNominally(MICROS_TYPE));
        assertTrue(real(43.0, MATH_MICROS_TID, null).testNominally(TIME_TYPE));
        assertTrue(real(43.0, MATH_MILLIS_TID, null).testNominally(MILLIS_TYPE));
        assertTrue(real(43.0, MATH_MILLIS_TID, null).testNominally(TIME_TYPE));
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{match}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // eq() - Equality tests with exact conversions (smaller to larger unit)
                    "kB::1024.0.eq(mB::1.0)                                                               % true",
                    "mB::1024.0.eq(gB::1.0)                                                               % true",
                    "gB::1024.0.eq(tB::1.0)                                                               % true",
                    "tB::1024.0.eq(pB::1.0)                                                               % true",
                    "bB::1024.0.eq(kB::1.0)                                                               % true",

                    // eq() - Long-range equality tests
                    "bB::1048576.0.eq(mB::1.0)                                                            % true",
                    "bB::1073741824.0.eq(gB::1.0)                                                         % true",
                    "kB::1048576.0.eq(gB::1.0)                                                            % true",
                    "mB::1048576.0.eq(tB::1.0)                                                            % true",

                    // neq() - Not equal tests
                    "kB::1024.0.neq(mB::1.0)                                                              % false",
                    "mB::1024.0.neq(gB::1.0)                                                              % false",

                    // lt() and gt() - Basic comparison tests
                    "kB::1024.0.lt(mB::1.0)                                                               % false",
                    "kB::1024.0.gt(mB::1.0)                                                               % false",

                    // lte() and gte() - Less/greater than or equal tests
                    "kB::1024.0.lte(mB::1.0)                                                              % true",
                    "kB::1024.0.gte(mB::1.0)                                                              % true",

                    // NOTE: Comparison operations with non-exact conversions fail due to implementation bugs
                    // TODO: Byte unit types need to support real values for accurate bidirectional conversions
                    // TODO: Fix comparison logic to handle non-exact unit conversions correctly
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testConversionRelations(final String code, final boolean match) {
        assertEquals(match, ObjmtronSerializer.parse(code).apply().boolValue());
    }

    @Training.SkipTraining(
            reason =
                    "the parsed code (not applied) is tested against a type: `result.test(expectedType)` answers a structural match, which is not the value the expression evaluates to")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // Byte unit as() conversions - verifies resolver picks correct as?X<=Y instruction
                    "bB::1024.0.as(kB::T)         | *kB   | true",
                    "kB::1024.0.as(mB::T)         | *mB   | true",
                    "mB::1024.0.as(gB::T)         | *gB   | true",
                    "gB::1024.0.as(tB::T)         | *tB   | true",
                    "tB::1024.0.as(pB::T)         | *pB   | true",
                    // Downward conversions
                    "kB::1.0.as(bB::T)            | *bB   | true",
                    "mB::1.0.as(kB::T)            | *kB   | true",
                    "gB::1.0.as(mB::T)            | *mB   | true",
                    "tB::1.0.as(gB::T)            | *gB   | true",
                    "pB::1.0.as(tB::T)            | *tB   | true",
            },
            delimiter = '|')
    public void testAs(String code, String expectedType, boolean shouldMatch) {
        final Obj result = ObjmtronSerializer.parse(code).apply();
        final Obj expected = ObjmtronSerializer.parse(expectedType).apply();
        LOG.debug("result [%s] expected [%s] [should match: %b]", result, expected, shouldMatch);
        assertEquals(shouldMatch, result.test(expected));
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // below threshold — stays put
                    "bB::1500.0.normalize()    % bB::1500.0",
                    "kB::1000.0.normalize()    % kB::1000.0",

                    // cascade upward until stable
                    "bB::1048576.0.normalize() % kB::1024.0",
                    "kB::2048.0.normalize()    % mB::2.0",
                    "gB::4096.0.normalize()    % tB::4.0",
                    "tB::2048.0.normalize()    % pB::2.0",

                    // a time steps up by each unit's size, never through the unit's type, which a VM without /m/math
                    // lacks (a harvested peer read millis::5000.0 as day::5000.0)
                    "millis::1500.0.normalize()       % millis::1500.0",
                    "millis::5000.0.normalize()       % second::5.0",
                    "millis::7200000.0.normalize()    % hour::2.0",
                    "nanos::3000000000.0.normalize()  % second::3.0",
                    "hour::72.0.normalize()           % day::3.0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testNormalize(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A REFINEMENT'S PREDICATE IS A FILTER, INCLUSIVE AT BOTH ENDS: {@code ?int::T[is(and(gte(0),lte(100)))]} is
     * percent::T's description (percent is a VID on that int type), asked as a hidden type: a value that satisfies it
     * answers ITSELF, and one that does not answers NOTHING — an empty answer is the miss, not a fail (100 and 0 are
     * inside; -10 and 101 are not). The same type's TEXT round-trips in {@code ObjmtronSerializerTest}; this is the
     * behavior the text stands for. Marko's console session, 2026-11-25, is the oracle on all five rows.
     */
    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    "12.?int::T[is(and(gte(0),lte(100)))]    % 12",
                    "0.?int::T[is(and(gte(0),lte(100)))]     % 0",
                    "100.?int::T[is(and(gte(0),lte(100)))]   % 100",
                    "-10.?int::T[is(and(gte(0),lte(100)))]   % noobj",
                    "101.?int::T[is(and(gte(0),lte(100)))]   % noobj",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testARefinementsPredicateFiltersAndAdmitsItsBounds(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(
            reason =
                    "the row asserts a nominal unit conversion that the expression does not perform: mm::10.0.as(cm::T) fails with 'is not a cm::T [nominal]', so the cited expression never yields the expected value")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // raw real to time unit (no conversion — re-tagging only)
                    "30000.0.as(minute::T)                                                              % minute::30000.0",
                    "7.0.as(nanos::T)                                                                   % nanos::7.0",

                    // nanos conversions (identity and upward)
                    "nanos::500.0.as(nanos::T)                                                          % nanos::500.0",
                    "nanos::1000.0.as(micros::T)                                                        % micros::1.0",
                    "nanos::1000000.0.as(millis::T)                                                     % millis::1.0",
                    "nanos::1000000000.0.as(second::T)                                                  % second::1.0",
                    "nanos::60000000000.0.as(minute::T)                                                 % minute::1.0",
                    "nanos::3600000000000.0.as(hour::T)                                                 % hour::1.0",

                    // micros conversions (identity and upward)
                    "micros::500.0.as(micros::T)                                                        % micros::500.0",
                    "micros::1000.0.as(millis::T)                                                       % millis::1.0",
                    "micros::1000000.0.as(second::T)                                                    % second::1.0",
                    "micros::60000000.0.as(minute::T)                                                   % minute::1.0",
                    "micros::3600000000.0.as(hour::T)                                                   % hour::1.0",

                    // millis conversions (identity and upward)
                    "millis::1000.0.as(millis::T)                                                        % millis::1000.0",
                    "millis::1000.0.as(second::T)                                                        % second::1.0",
                    "millis::60000.0.as(minute::T)                                                       % minute::1.0",
                    "millis::3600000.0.as(hour::T)                                                       % hour::1.0",

                    // second conversions (downward, identity, and upward)
                    "second::1.0.as(nanos::T)                                                            % nanos::1000000000.0",
                    "second::1.0.as(micros::T)                                                           % micros::1000000.0",
                    "second::1.0.as(millis::T)                                                           % millis::1000.0",
                    "second::60.0.as(second::T)                                                          % second::60.0",
                    "second::60.0.as(minute::T)                                                          % minute::1.0",
                    "second::3600.0.as(hour::T)                                                          % hour::1.0",

                    // minute conversions (downward, identity, and upward)
                    "minute::1.0.as(nanos::T)                                                            % nanos::60000000000.0",
                    "minute::1.0.as(micros::T)                                                           % micros::60000000.0",
                    "minute::1.0.as(millis::T)                                                           % millis::1000.0.mult(60.0)",
                    "minute::1.0.as(second::T)                                                           % second::60.0",
                    "minute::1.0.as(minute::T)                                                           % minute::1.0",
                    "minute::60.0.as(hour::T)                                                            % hour::1.0",

                    // hour conversions (downward and identity)
                    "hour::1.0.as(nanos::T)                                                              % nanos::3600000000000.0",
                    "hour::1.0.as(micros::T)                                                             % micros::3600000000.0",
                    "hour::1.0.as(millis::T)                                                             % millis::1000.0.mult(60.0).mult(60.0)",
                    "hour::1.0.as(second::T)                                                             % second::60.0.mult(60.0)",
                    "hour::1.0.as(minute::T)                                                             % minute::60.0",
                    "hour::1.0.as(hour::T)                                                               % hour::1.0",

                    // day conversions (downward, identity, and upward)
                    "day::1.0.as(nanos::T)                                                               % nanos::86400000000000.0",
                    "day::1.0.as(micros::T)                                                              % micros::86400000000.0",
                    "day::1.0.as(millis::T)                                                             % millis::1000.0.mult(60.0).mult(60.0).mult(24.0)",
                    "day::1.0.as(second::T)                                                             % second::60.0.mult(60.0).mult(24.0)",
                    "day::1.0.as(minute::T)                                                             % minute::60.0.mult(24.0)",
                    "day::1.0.as(hour::T)                                                               % hour::24.0",
                    "day::1.0.as(day::T)                                                                % day::1.0",

                    // smaller units → day
                    "nanos::86400000000000.0.as(day::T)                                                 % day::1.0",
                    "micros::86400000000.0.as(day::T)                                                   % day::1.0",
                    "millis::86400000.0.as(day::T)                                                      % day::1.0",
                    "second::86400.0.as(day::T)                                                         % day::1.0",
                    "minute::1440.0.as(day::T)                                                          % day::1.0",
                    "hour::24.0.as(day::T)                                                              % day::1.0",

                    // Multi-step and fractional day conversions
                    "millis::172800000.0.as(day::T)                                                     % day::2.0",
                    "hour::36.0.as(day::T)                                                              % day::1.5",
                    "day::1.5.as(hour::T)                                                               % hour::36.0",
                    "day::2.5.as(minute::T)                                                             % minute::3600.0",
                    "day::0.5.as(second::T)                                                             % second::43200.0",

                    // time units require real values — int-backed time is a type violation
                    "day::2.as(millis::T)                                                              % <ERROR>",
                    "hour::2.as(minute::T)                                                             % <ERROR>",
                    "nanos::2.as(millis::T)                                                            % <ERROR>",
                    "micros::2.as(millis::T)                                                           % <ERROR>",

                    // Multi-step conversions (skip levels)
                    "nanos::3600000000000.0.as(hour::T)                                                  % hour::1.0",
                    "micros::3600000000.0.as(hour::T)                                                    % hour::1.0",
                    "millis::3600000.0.as(hour::T)                                                       % hour::1.0",
                    "second::3600.0.as(hour::T)                                                          % hour::1.0",

                    // Larger / fractional values
                    "nanos::5400000000000.0.as(hour::T)                                                  % hour::1.5",
                    "micros::5400000000.0.as(hour::T)                                                    % hour::1.5",
                    "micros::1500000.0.as(second::T)                                                      % second::1.5",
                    "second::1.5.as(micros::T)                                                            % micros::1500000.0",
                    "hour::0.5.as(nanos::T)                                                              % nanos::1800000000000.0",
                    "millis::1800000.0.as(minute::T)                                                     % minute::30.0",
                    "millis::7200000.0.as(hour::T)                                                       % hour::2.0",
                    "second::90.0.as(minute::T)                                                          % minute::1.5",
                    "second::5400.0.as(hour::T)                                                          % hour::1.5",
                    "minute::90.0.as(hour::T)                                                            % hour::1.5",
                    "hour::2.5.as(minute::T)                                                             % minute::150.0",
                    "hour::0.5.as(second::T)                                                             % second::1800.0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testTimeConversions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(
            reason =
                    "the row asserts a nominal unit conversion that the expression does not perform: mm::10.0.as(cm::T) fails with 'is not a cm::T [nominal]', so the cited expression never yields the expected value")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // eq() - Equality tests with exact conversions
                    "nanos::1000.0.eq(micros::1.0)                                                       % true",
                    "nanos::1000000.0.eq(millis::1.0)                                                    % true",
                    "nanos::1000000000.0.eq(second::1.0)                                                 % true",
                    "nanos::60000000000.0.eq(minute::1.0)                                                % true",
                    "nanos::86400000000000.0.eq(day::1.0)                                                % true",
                    "micros::1000.0.eq(millis::1.0)                                                      % true",
                    "micros::1000000.0.eq(second::1.0)                                                   % true",
                    "micros::60000000.0.eq(minute::1.0)                                                  % true",
                    "micros::86400000000.0.eq(day::1.0)                                                  % true",
                    "millis::1000.0.eq(second::1.0)                                                       % true",
                    "second::60.0.eq(minute::1.0)                                                         % true",
                    "minute::60.0.eq(hour::1.0)                                                           % true",
                    "millis::60000.0.eq(minute::1.0)                                                      % true",
                    "millis::3600000.0.eq(hour::1.0)                                                      % true",
                    "second::3600.0.eq(hour::1.0)                                                         % true",

                    // neq() - Not equal tests
                    "nanos::1000000.0.neq(millis::1.0)                                                    % false",
                    "micros::1000.0.neq(millis::1.0)                                                      % false",
                    "millis::1000.0.neq(second::1.0)                                                      % false",
                    "second::60.0.neq(minute::1.0)                                                        % false",

                    // lt() and gt() - Basic comparison tests
                    "micros::500.0.lt(millis::1.0)                                                        % true",
                    "millis::1.0.gt(micros::500.0)                                                        % true",
                    "nanos::500000.0.lt(millis::1.0)                                                      % true",
                    "millis::1.0.gt(nanos::500000.0)                                                      % true",
                    "millis::500.0.lt(second::1.0)                                                        % true",
                    "second::1.0.gt(millis::500.0)                                                        % true",
                    "millis::1000.0.lt(second::1.0)                                                       % false",
                    "millis::1000.0.gt(second::1.0)                                                       % false",

                    // lte() and gte() - Less/greater than or equal tests
                    "micros::1000.0.lte(millis::1.0)                                                      % true",
                    "micros::1000.0.gte(millis::1.0)                                                      % true",
                    "nanos::1000000.0.lte(millis::1.0)                                                    % true",
                    "nanos::1000000.0.gte(millis::1.0)                                                    % true",
                    "millis::1000.0.lte(second::1.0)                                                      % true",
                    "millis::1000.0.gte(second::1.0)                                                      % true",
                    "minute::60.0.lte(hour::1.0)                                                          % true",
                    "minute::60.0.gte(hour::1.0)                                                          % true",

                    // day conversions
                    "day::1.0.eq(hour::24.0)                                                             % true",
                    "hour::24.0.eq(day::1.0)                                                             % true",
                    "day::2.0.eq(hour::48.0)                                                             % true",
                    "day::1.0.eq(millis::86400000.0)                                                     % true",
                    "day::1.0.neq(hour::23.0)                                                            % true",
                    "hour::12.0.lt(day::1.0)                                                             % true",
                    "day::1.0.gt(hour::12.0)                                                             % true",
                    "day::1.0.lte(hour::24.0)                                                            % true",
                    "day::1.0.gte(hour::24.0)                                                            % true",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testTimeConversionRelations(final String code, final boolean match) {
        assertEquals(match, ObjmtronSerializer.parse(code).apply().boolValue());
    }

    @ParameterizedTest
    @Training.SkipTraining(reason = "too complicated -- requires reasoning on the compiler's behavior")
    @CsvSource(
            value = {
                    // Time unit as() conversions - verifies resolver picks correct as?X<=Y instruction
                    "nanos::1000.0.as(micros::T)    | *micros   | true",
                    "nanos::1000000.0.as(millis::T)  | *millis   | true",
                    "nanos::1000000000.0.as(second::T) | *second | true",
                    "nanos::86400000000000.0.as(day::T) | *day   | true",
                    "micros::1000.0.as(millis::T)   | *millis   | true",
                    "micros::1000000.0.as(second::T) | *second  | true",
                    "micros::86400000000.0.as(day::T) | *day    | true",
                    "millis::1000.0.as(second::T)   | *second   | true",
                    "second::60.0.as(minute::T)     | *minute   | true",
                    "minute::60.0.as(hour::T)       | *hour     | true",
                    // Downward conversions
                    "micros::1.0.as(nanos::T)        | *nanos    | true",
                    "millis::1.0.as(nanos::T)        | *nanos    | true",
                    "millis::1.0.as(micros::T)       | *micros   | true",
                    "second::1.0.as(nanos::T)        | *nanos    | true",
                    "second::1.0.as(micros::T)       | *micros   | true",
                    "second::1.0.as(millis::T)       | *millis   | true",
                    "minute::1.0.as(second::T)       | *second   | true",
                    "hour::1.0.as(minute::T)         | *minute   | true",
                    // day conversions
                    "day::1.0.as(nanos::T)           | *nanos    | true",
                    "day::1.0.as(micros::T)          | *micros   | true",
                    "day::1.0.as(hour::T)            | *hour     | true",
                    "day::1.0.as(minute::T)          | *minute   | true",
                    "day::1.0.as(day::T)             | *day      | true",
                    "hour::24.0.as(day::T)           | *day      | true",
                    "minute::1440.0.as(day::T)       | *day      | true",
                    "second::86400.0.as(day::T)      | *day      | true",
                    "millis::86400000.0.as(day::T)   | *day      | true",
            },
            delimiter = '|')
    public void testTimeAs(String code, String expectedType, boolean shouldMatch) {
        final Obj result = ObjmtronSerializer.parse(code).apply();
        final Obj expected = ObjmtronSerializer.parse(expectedType).apply();
        LOG.debug("result [%s] expected [%s] [should match: %b]", result, expected, shouldMatch);
        assertEquals(shouldMatch, result.test(expected));
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                    // time + time = time — same unit
                    "hour::1.0.plus(hour::2.0)                                                          % hour::3.0",
                    "day::1.0.plus(day::2.0)                                                            % day::3.0",
                    "minute::30.0.plus(minute::30.0)                                                    % minute::60.0",
                    "second::30.0.plus(second::30.0)                                                    % second::60.0",

                    // time + time = time — cross unit, result carries the lhs unit
                    "hour::24.0.plus(day::2.0)                                                          % hour::72.0",
                    "day::1.0.plus(hour::12.0)                                                          % day::1.5",
                    "day::2.0.plus(hour::12.0)                                                          % day::2.5",
                    "minute::30.0.plus(second::30.0)                                                    % minute::30.5",
                    "second::30.0.plus(millis::500.0)                                                   % second::30.5",
                    "millis::1000.0.plus(second::1.0)                                                   % millis::2000.0",
                    "hour::12.0.plus(minute::720.0)                                                     % hour::24.0",

                    // bare real rhs is treated as the lhs unit
                    "hour::24.0.plus(2.0)                                                               % hour::26.0",
                    "day::1.0.plus(0.5)                                                                 % day::1.5",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testTimeAddition(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // below threshold — stays put
                    "nanos::1999.0.normalize()   % nanos::1999.0",
                    "micros::1999.0.normalize()  % micros::1999.0",
                    "millis::1500.0.normalize()  % millis::1500.0",

                    // cascade upward until stable
                    "nanos::2000.0.normalize()   % micros::2.0",
                    "micros::2000.0.normalize()  % millis::2.0",
                    "millis::9000.0.normalize()  % second::9.0",
                    "minute::150.0.normalize()   % hour::2.5",
                    "hour::72.0.normalize()      % day::3.0",

                    // cascade through more than one unit
                    "nanos::9000000000.0.normalize()  % second::9.0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testTimeNormalize(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(
            reason =
                    "the row asserts a nominal unit conversion that the expression does not perform: mm::10.0.as(cm::T) fails with 'is not a cm::T [nominal]', so the cited expression never yields the expected value")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // bare real to metric unit (no conversion — re-tagging only)
                    "5.0.as(meter::T)                                                                    % meter::5.0",

                    // mm conversions (identity and upward)
                    "mm::10.0.as(mm::T)                                                                  % mm::10.0",
                    "mm::10.0.as(cm::T)                                                                  % cm::1.0",
                    "mm::100.0.as(dm::T)                                                                 % dm::1.0",
                    "mm::1000.0.as(meter::T)                                                             % meter::1.0",
                    "mm::1000000.0.as(km::T)                                                             % km::1.0",

                    // cm conversions (downward, identity, and upward)
                    "cm::1.0.as(mm::T)                                                                   % mm::10.0",
                    "cm::10.0.as(cm::T)                                                                  % cm::10.0",
                    "cm::10.0.as(dm::T)                                                                  % dm::1.0",
                    "cm::100.0.as(meter::T)                                                              % meter::1.0",
                    "cm::100000.0.as(km::T)                                                              % km::1.0",

                    // dm conversions (downward, identity, and upward)
                    "dm::1.0.as(mm::T)                                                                   % mm::100.0",
                    "dm::1.0.as(cm::T)                                                                   % cm::10.0",
                    "dm::10.0.as(dm::T)                                                                  % dm::10.0",
                    "dm::10.0.as(meter::T)                                                               % meter::1.0",
                    "dm::10000.0.as(km::T)                                                               % km::1.0",

                    // meter conversions (downward, identity, and upward)
                    "meter::1.0.as(mm::T)                                                                % mm::1000.0",
                    "meter::1.0.as(cm::T)                                                                % cm::100.0",
                    "meter::1.0.as(dm::T)                                                                % dm::10.0",
                    "meter::1000.0.as(meter::T)                                                          % meter::1000.0",
                    "meter::1000.0.as(km::T)                                                             % km::1.0",

                    // km conversions (downward and identity)
                    "km::1.0.as(mm::T)                                                                   % mm::1000000.0",
                    "km::1.0.as(cm::T)                                                                   % cm::100000.0",
                    "km::1.0.as(dm::T)                                                                   % dm::10000.0",
                    "km::1.0.as(meter::T)                                                                % meter::1000.0",
                    "km::1.0.as(km::T)                                                                   % km::1.0",

                    // multi-step conversions (skip levels)
                    "mm::1500000.0.as(km::T)                                                             % km::1.5",
                    "mm::127.0.as(dm::T)                                                                 % dm::1.27",
                    "km::0.5.as(cm::T)                                                                   % cm::50000.0",

                    // inch conversions (identity and upward)
                    "inch::12.0.as(inch::T)                                                              % inch::12.0",
                    "inch::12.0.as(foot::T)                                                              % foot::1.0",
                    "inch::36.0.as(yard::T)                                                              % yard::1.0",
                    "inch::63360.0.as(mile::T)                                                           % mile::1.0",

                    // foot conversions (downward, identity, and upward)
                    "foot::1.0.as(inch::T)                                                               % inch::12.0",
                    "foot::12.0.as(foot::T)                                                              % foot::12.0",
                    "foot::3.0.as(yard::T)                                                               % yard::1.0",
                    "foot::5280.0.as(mile::T)                                                            % mile::1.0",

                    // yard conversions (downward, identity, and upward)
                    "yard::1.0.as(inch::T)                                                               % inch::36.0",
                    "yard::1.0.as(foot::T)                                                               % foot::3.0",
                    "yard::2.0.as(yard::T)                                                               % yard::2.0",
                    "yard::1760.0.as(mile::T)                                                            % mile::1.0",

                    // mile conversions (downward and identity)
                    "mile::1.0.as(inch::T)                                                               % inch::63360.0",
                    "mile::1.0.as(foot::T)                                                               % foot::5280.0",
                    "mile::1.0.as(yard::T)                                                               % yard::1760.0",
                    "mile::1.0.as(mile::T)                                                               % mile::1.0",

                    // multi-step conversions (skip levels)
                    "inch::18.0.as(foot::T)                                                              % foot::1.5",
                    "foot::6.0.as(yard::T)                                                               % yard::2.0",
                    "yard::2200.0.as(mile::T)                                                            % mile::1.25",
                    "mile::1.5.as(inch::T)                                                               % inch::95040.0",

                    // cross-system metric → imperial (on the length scale, an inch is 25400 micrometers)
                    "meter::1.0.as(inch::T)                                                              % inch::39.37007874015748",
                    "meter::1.0.as(foot::T)                                                              % foot::3.2808398950131235",
                    "meter::1.5.as(foot::T)                                                              % foot::4.921259842519685",
                    "mm::127.0.as(inch::T)                                                               % inch::5.0",
                    "cm::1.0.as(inch::T)                                                                 % inch::0.3937007874015748",
                    "dm::1.0.as(inch::T)                                                                 % inch::3.937007874015748",
                    "km::1.0.as(mile::T)                                                                 % mile::0.621371192237334",
                    "km::1.0.as(foot::T)                                                                 % foot::3280.839895013123",

                    // cross-system imperial → metric
                    "inch::1.0.as(mm::T)                                                                 % mm::25.4",
                    "inch::1.0.as(cm::T)                                                                 % cm::2.54",
                    "inch::1.0.as(dm::T)                                                                 % dm::0.254",
                    "inch::1.0.as(meter::T)                                                              % meter::0.0254",
                    "yard::1.0.as(meter::T)                                                              % meter::0.9144",
                    "mile::1.0.as(mm::T)                                                                 % mm::1609344.0",
                    "mile::1.0.as(meter::T)                                                              % meter::1609.344",
                    "mile::1.0.as(km::T)                                                                 % km::1.609344",

                    // equality measures the lhs in the rhs's unit, within a system and across one
                    "foot::1.0.eq(inch::12.0)                                                            % true",
                    "yard::1.0.eq(foot::3.0)                                                             % true",
                    "mile::1.0.eq(yard::1760.0)                                                          % true",
                    "mile::1.0.eq(foot::5280.0)                                                          % true",
                    "meter::1.0.eq(mm::1000.0)                                                           % true",
                    "km::1.0.eq(meter::1000.0)                                                           % true",
                    "foot::12.0.eq(yard::1.0)                                                            % false",
                    "mm::5.0.eq(cm::1.0)                                                                 % false",
                    "foot::1.0.eq(meter::0.3048)                                                         % true",
                    "inch::1.0.eq(cm::2.54)                                                              % true",
                    "mile::1.0.eq(km::1.609344)                                                          % true",

                    // nominal typing of metric and imperial units
                    "mm::5.0.isa(metric::T).count().gt(0)                                                % true",
                    "km::1.0.isa(metric::T).count().gt(0)                                                % true",
                    "inch::5.0.isa(imperial::T).count().gt(0)                                            % true",
                    "mile::1.0.isa(imperial::T).count().gt(0)                                            % true",
                    "mm::5.0.isa(imperial::T).count().gt(0)                                              % false",
                    "meter::5.0.isa(imperial::T).count().gt(0)                                           % false",

                    // metric and imperial are both lengths
                    "mm::5.0.isa(length::T).count().gt(0)                                                % true",
                    "mile::1.0.isa(length::T).count().gt(0)                                              % true",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testDistanceConversions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // below threshold — stays put
                    "mm::19.0.normalize()                       % mm::19.0",
                    "cm::15.0.normalize()                       % cm::15.0",
                    "dm::15.0.normalize()                       % dm::15.0",
                    "meter::1999.0.normalize()                  % meter::1999.0",

                    // cascade upward until stable
                    "mm::150.0.normalize()                      % cm::15.0",
                    "cm::25.0.normalize()                       % dm::2.5",
                    "dm::25.0.normalize()                       % meter::2.5",
                    "meter::2500.0.normalize()                  % km::2.5",

                    // under 2 of the largest unit — one unit down, as normalize reads the quantity, not its unit
                    "km::1.5.normalize()                        % meter::1500.0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testMetricNormalize(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // below threshold — stays put
                    "inch::23.0.normalize()                     % inch::23.0",
                    "foot::5.0.normalize()                      % foot::5.0",
                    "yard::3519.0.normalize()                   % yard::3519.0",

                    // cascade upward until stable
                    "inch::48.0.normalize()                     % foot::4.0",
                    "foot::15.0.normalize()                     % yard::5.0",
                    "yard::7200.0.normalize()                   % mile::4.090909090909091",

                    // under 2 of the largest unit — one unit down, as normalize reads the quantity, not its unit
                    "mile::1.5.normalize()                      % yard::2640.0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testImperialNormalize(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * TEMPERATURE IS AN INTERVAL SCALE (Marko, 2026-12-30): kelvin, celsius and fahrenheit differ in their zeros as well
     * as their sizes, so a temperature converts by both, exactly in decimals, and none is below absolute zero. Normalize
     * leaves a temperature as it is, no unit of it being more readable than another, and plus and minus do not mix two
     * of its units (Marko, 2026-12-31): only differences add, and 20 degrees celsius plus 10 kelvin has no one sum.
     */
    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    "celsius::100.0.as(fahrenheit::T)                       % fahrenheit::212.0",
                    "fahrenheit::212.0.as(celsius::T)                       % celsius::100.0",
                    "fahrenheit::98.6.as(celsius::T)                        % celsius::37.0",
                    "celsius::-40.0.as(fahrenheit::T)                       % fahrenheit::-40.0",
                    "celsius::0.0.as(kelvin::T)                             % kelvin::273.15",
                    "kelvin::0.0.as(celsius::T)                             % celsius::-273.15",
                    "kelvin::0.0.as(fahrenheit::T)                          % fahrenheit::-459.67",
                    "kelvin::300.0.as(fahrenheit::T)                        % fahrenheit::80.33",
                    "celsius::37.0.eq(fahrenheit::98.6)                     % true",
                    "celsius::-100.0.lt(kelvin::200.0)                      % true",
                    "{kelvin::200.0,celsius::-100.0,fahrenheit::-100.0}.order() % [celsius::-100.0,fahrenheit::-100.0,kelvin::200.0]",
                    // nothing is colder than absolute zero
                    "kelvin::-1.0                                           % <ERROR>",
                    "celsius::-273.16                                       % <ERROR>",
                    "fahrenheit::-460.0                                     % <ERROR>",
                    "-1.0.as(kelvin::T)                                     % <ERROR>",
                    // a temperature is no time, and normalizes to itself
                    "celsius::25.0.as(second::T)                            % <ERROR>",
                    "celsius::25.0.normalize()                              % celsius::25.0",
                    // arithmetic in one unit, or with a bare real, is real arithmetic; two units of the scale do not
                    // mix (Marko, 2026-12-31), and a value of another scale is refused
                    "celsius::20.0 + celsius::10.0                          % celsius::30.0",
                    "celsius::30.0 - celsius::10.0                          % celsius::20.0",
                    "celsius::20.0 + 10.0                                   % celsius::30.0",
                    "celsius::20.0 + kelvin::10.0                           % <ERROR>",
                    "kelvin::300.0 - fahrenheit::10.0                       % <ERROR>",
                    "celsius::-270.0 - 10.0                                 % <ERROR>",
                    "celsius::20.0 + hour::1.0                              % <ERROR>",
                    "celsius::20.0 + usd::5.0                               % <ERROR>",
                    // a temperature is no length
                    "kelvin::300.0.isa(kelvin::T).count().gt(0)             % true",
                    "celsius::10.0.isa(temperature::T).count().gt(0)        % true",
                    "meter::300.0.isa(temperature::T).count().gt(0)         % false",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testTemperature(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(
            reason =
                    "asserts the Java helper mathInstSet.humanReadableDatetime on the parsed uri, not an mtron expression, and the expected column is a bare string, not an mtron str")
    @ParameterizedTest()
    @CsvSource(
            value = {
                    // Winter date, negative offset
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>   % Wednesday, December 25, 2024 09:00:00 AM -05:00",
                    // Summer date, UTC
                    "datetime::<//2026.08:9/10/14/24/508?tz=+0000>     % Sunday, August 9, 2026 10:14:24 AM +00:00",
                    // Midnight, New Year's Day
                    "datetime::<//2026.01:1/00/00/00/000?tz=+0000>     % Thursday, January 1, 2026 12:00:00 AM +00:00",
                    // Noon, west coast US
                    "datetime::<//2026.07:4/12/00/00/000?tz=-0800>     % Saturday, July 4, 2026 12:00:00 PM -08:00",
                    // 11:59 PM, positive half-hour offset (India)
                    "datetime::<//2026.12:31/23/59/59/999?tz=+0530>    % Thursday, December 31, 2026 11:59:59 PM +05:30",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testDateTime(final String datetime, final String expected) {
        final Obj parse = ObjmtronSerializer.parse(datetime).apply();
        assertEquals(expected, mathInstSet.humanReadableDatetime(parse.asUri()));
        assertTrue(parse.testNominally(DATETIME_TYPE));
        assertFalse(uri("a/b/c").testNominally(DATETIME_TYPE));
        assertTrue(parse.testNominally(URI_TYPE));
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // datetime::T type checking
                    "datetime_now().isa(datetime::T).count().gt(0)                          % true",
                    "<http://example.com>.isa(datetime::T).count().gt(0)                    % false",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.isa(datetime::T).count().gt(0)    % true",
                    // Structural projections (host/path/q → uri, port → int)
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>host                            % <2024.12>",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>port                            % 25",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>path>>1                         % <09>",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>path>>4                         % <000>",
                    // Datetime vocabulary >> (named projections, only on typed datetimes)
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>year                 % 2024",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>month                % 12",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>day                  % 25",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>hour                 % 9",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>minute               % 0",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>second               % 0",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>millis               % 0",
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>tz                   % '-0500'",
                    // Poly projection and dt_now
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>{year,month,day}     % {2024,12,25}",
                    // through a step bound on a guess (rshift's generic hands the value on): a typed datetime takes its own
                    // contract, and a bare uri that only looks like one is traversed, as the uri literal is
                    "[d=>datetime::<//2024.12:25/09/00/00/000?tz=-0500>]>>d.>>year        % 2024",
                    "[d=><//2024.12:25/09/00/00/000?tz=-0500>]>>d.>>year                  % noobj",
                    // Select (==) mutation — host takes uri, not str
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)==[port=>_]>>port                 % 25",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)==[host=><2025.01>]>>host         % <2025.01>",
                    // q mutation via .as(rec::T) and >>=
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>=[q=>[tz=>'+0000']]>>q>>tz    % '+0000'",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>=[q=>[tz=>'+0000']]>>q/tz     % '+0000'",
                    // a path rule is the nested rule it writes: q/tz updates the tz in q
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>=[q/tz=>'+0000']>>q>>tz       % '+0000'",
                    // Record → URI → datetime round-trip (fixed Rec→URI q field handling)
                    "[host=><2024.12>,port=>25,path=>[<>,<09>,<00>,<00>,<000>],c=>[min=>1,max=>1],q=>[tz=>'-0500']].as(uri::T).as(datetime::T).as(str::T)    % 'Wednesday, December 25, 2024 09:00:00 AM -05:00'",
                    "[host=><2024.12>,port=>25,path=>[<>,<09>,<00>,<00>,<000>],c=>[min=>1,max=>1],q=>[tz=>'-0500']].as(datetime::T).as(uri::T)    % <//2024.12:25/09/00/00/000?tz=-0500>",
                    // isa filter
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)?[port=>25].as(uri::T)           % <//2024.12:25/09/00/00/000?tz=-0500>",
                    "<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)?[port=>26].as(uri::T)           % noobj",
                    // Predicate rejects invalid datetimes
                    "<//99.99:99/99/99/99/999?tz=X>.isa(datetime::T).count().gt(0)          % false",
                    "<//2024.13:25/09/00/00/000?tz=-0500>.isa(datetime::T).count().gt(0)    % false",
                    "<//2024.12:25/25/00/00/000?tz=-0500>.isa(datetime::T).count().gt(0)    % false",
                    "<//2024.12:25/09/60/00/000?tz=-0500>.isa(datetime::T).count().gt(0)    % false",
                    "<//2024.12:25/09/00/00>?datetime::T                           % noobj",
                    "<//99.99:99/99/99/99/999?tz=X>?datetime::T                    % noobj",
                    "<//2024.13:25/09/00/00/000?tz=-0500>?datetime::T              % noobj",
                    "<//2024.12:25/25/00/00/000?tz=-0500>?datetime::T              % noobj",
                    "<//2024.12:25/09/60/00/000?tz=-0500>?datetime::T              % noobj",
                    // str → datetime parsing (ISO-8601 and Docker timestamp formats)
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T).isa(datetime::T).count().gt(0) % true",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>year                        % 2026",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>month                       % 8",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>day                         % 1",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>hour                        % 23",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>minute                      % 37",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>second                      % 33",
                    "'2026-08-01T23:37:33-06:00'.as(datetime::T)>>tz                          % '-0600'",
                    // Docker timestamp format (space instead of T, space before tz, tz name)
                    "'2026-08-01 23:37:33 -0600 MDT'.as(datetime::T)>>year                    % 2026",
                    "'2026-08-01 23:37:33 -0600 MDT'.as(datetime::T)>>tz                      % '-0600'",
                    // UTC / Zulu
                    "'2024-12-25T09:00:00Z'.as(datetime::T)>>day                              % 25",
                    "'2024-12-25T09:00:00Z'.as(datetime::T)>>tz                               % '+0000'",
                    // Date only (defaults to midnight UTC)
                    "'2024-12-25'.as(datetime::T)>>month                                       % 12",
                    "'2024-12-25'.as(datetime::T).isa(datetime::T).count().gt(0)               % true",
                    // Invalid strings rejected
                    "'not-a-date'.as(datetime::T)                                              % <ERROR>",
                    // the ?docq examples of the datetime instructions in mathInstSet, verbatim
                    "<//2026.08:9/14/30/52/123?tz=+0000>.as(datetime::T)                       % datetime::<//2026.08:9/14/30/52/123?tz=+0000>",
                    "datetime::<//2026.08:9/14/30/52/123?tz=+0000>.as(int::T)                  % 1786285852123",
                    "datetime::<//2026.08:7/19/48/02/251?tz=+0000>.as(str::T)                  % 'Friday, August 7, 2026 07:48:02 PM +00:00'",
                    "'2026-08-07T19:48:02Z'.as(datetime::T)                                    % datetime::<//2026.08:7/19/48/02/000?tz=+0000>",
                    "datetime::<//2026.08:9/14/30/00/000?tz=+0000> + second::30.0              % datetime::<//2026.08:9/14/30/30/000?tz=+0000>",
                    "datetime::<//2026.08:9/14/30/30/000?tz=+0000> - second::30.0              % datetime::<//2026.08:9/14/30/00/000?tz=+0000>",
                    "datetime::<//2026.08:9/14/31/00/000?tz=+0000> - datetime::<//2026.08:9/14/30/00/000?tz=+0000> % second::60.0",
                    // the datetime casts take a datetime: a plain uri is no epoch, however it is written
                    "<//2026.08:9/14/30/52/123?tz=+0000>.as(int::T)                            % <ERROR>",
                    // an offset moves the instant: 09:00 at -0500 is 14:00 UTC
                    "datetime::<//2024.12:25/09/00/00/000?tz=-0500>.as(int::T)                 % 1735135200000",
                    // the examples' former yyyy.MM.dd written form is no datetime: the day belongs in the port
                    "<//2026.08.07/19/48/02/251?tz=+0000>?datetime::T                          % noobj",
                    // datetime_now() lays an absolute path, so its own text reparses as a datetime (the relative
                    // path rendered //yyyy.MM:ddHH/mm/..., which reparses with the hour glued onto the day)
                    "datetime_now().as(uri::T).as(str::T).as(uri::T).isa(datetime::T).count().gt(0) % true",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testDateTimeCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A DATETIME IS ORDERED BY ITS INSTANT (Marko, 2026-12-02): its ?decq declares a poset whose order projection is
     * {@code as(int::T)}, the epoch millis, and every comparison reads it. As uri text the 10th sorts before the 9th
     * (the day is the unpadded port), and fURI's compareTo, the order a uri's jvm offers, is a routing test that never
     * reads the day or the zone. The instants, all December 2026: the 9th 10:00Z; the 10th 10:00Z; 23:00 on the 9th at
     * -0700, which is 06:00 on the 10th UTC; the 10th 05:00Z; and one instant written in two zones, 17:00 on the 9th at
     * -0700 and the 10th 00:00Z. The order ties those two written forms, and a sort breaks the tie by written form, the same
     * whichever comes first. A datetime and an int share no order, though both project to an int.
     */
    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(
            value = {
                    // the 10th follows the 9th
                    "datetime::<//2026.12:10/10/00/00/000?tz=+0000>.gt(datetime::<//2026.12:9/10/00/00/000?tz=+0000>)    % true",
                    "datetime::<//2026.12:9/10/00/00/000?tz=+0000>.gt(datetime::<//2026.12:10/10/00/00/000?tz=+0000>)    % false",
                    "datetime::<//2026.12:9/10/00/00/000?tz=+0000>.lt(datetime::<//2026.12:10/10/00/00/000?tz=+0000>)    % true",
                    "datetime::<//2026.12:10/10/00/00/000?tz=+0000>.lte(datetime::<//2026.12:9/10/00/00/000?tz=+0000>)   % false",
                    "{datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/10/00/00/000?tz=+0000>}.order()   % [datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>]",
                    // across zones: 23:00 on the 9th at -0700 is past 05:00 on the 10th UTC, and before 10:00
                    "datetime::<//2026.12:9/23/00/00/000?tz=-0700>.gt(datetime::<//2026.12:10/05/00/00/000?tz=+0000>)    % true",
                    "datetime::<//2026.12:9/23/00/00/000?tz=-0700>.lt(datetime::<//2026.12:10/10/00/00/000?tz=+0000>)    % true",
                    "{datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}.order()   % [datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>]",
                    // one instant in two zones: each is at least the other, neither is past the other, and they stay two
                    // uris
                    "datetime::<//2026.12:9/17/00/00/000?tz=-0700>.gte(datetime::<//2026.12:10/00/00/00/000?tz=+0000>)   % true",
                    "datetime::<//2026.12:9/17/00/00/000?tz=-0700>.lte(datetime::<//2026.12:10/00/00/00/000?tz=+0000>)   % true",
                    "datetime::<//2026.12:9/17/00/00/000?tz=-0700>.gt(datetime::<//2026.12:10/00/00/00/000?tz=+0000>)    % false",
                    "datetime::<//2026.12:9/17/00/00/000?tz=-0700>.lt(datetime::<//2026.12:10/00/00/00/000?tz=+0000>)    % false",
                    "datetime::<//2026.12:9/17/00/00/000?tz=-0700>.eq(datetime::<//2026.12:10/00/00/00/000?tz=+0000>)    % false",
                    // sup and inf read the same order, and so does kmerge, the sharded sort's combiner: it merges sorted
                    // runs by it
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}.sup()   % datetime::<//2026.12:10/10/00/00/000?tz=+0000>",
                    "{datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}.inf()   % datetime::<//2026.12:9/10/00/00/000?tz=+0000>",
                    "{[datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>],[datetime::<//2026.12:10/05/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>]}.kmerge()   % [datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/05/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>]",
                    // a filter compares by it
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}.is(gt(datetime::<//2026.12:10/05/00/00/000?tz=+0000>)).order()   % [datetime::<//2026.12:9/23/00/00/000?tz=-0700>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>]",
                    // the two written forms of one instant tie, and the tie goes by written form whichever comes first, in the
                    // sort,
                    // in the merge of the sorted runs a sharded sort hands home, and in its bounds
                    "{datetime::<//2026.12:9/17/00/00/000?tz=-0700>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>}.order()   % [datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:9/17/00/00/000?tz=-0700>]",
                    "{datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:9/17/00/00/000?tz=-0700>}.order()   % [datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:9/17/00/00/000?tz=-0700>]",
                    "{[datetime::<//2026.12:9/17/00/00/000?tz=-0700>],[datetime::<//2026.12:10/00/00/00/000?tz=+0000>]}.kmerge()   % [datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:9/17/00/00/000?tz=-0700>]",
                    "{[datetime::<//2026.12:10/00/00/00/000?tz=+0000>],[datetime::<//2026.12:9/17/00/00/000?tz=-0700>]}.kmerge()   % [datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:9/17/00/00/000?tz=-0700>]",
                    "{datetime::<//2026.12:9/17/00/00/000?tz=-0700>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>}.sup()     % datetime::<//2026.12:9/17/00/00/000?tz=-0700>",
                    "{datetime::<//2026.12:9/17/00/00/000?tz=-0700>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>}.inf()     % datetime::<//2026.12:10/00/00/00/000?tz=+0000>",
                    // what a projection answers is ordered by its own type's order: these recs sort by the instants they
                    // log
                    "{[logged=>datetime::<//2026.12:10/10/00/00/000?tz=+0000>],[logged=>datetime::<//2026.12:9/23/00/00/000?tz=-0700>]}.order(>>logged)   % [[logged=>datetime::<//2026.12:9/23/00/00/000?tz=-0700>],[logged=>datetime::<//2026.12:10/10/00/00/000?tz=+0000>]]",
                    // a datetime and an int share no order, though a datetime's projection answers an int
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,5}.order()                   % <ERROR>",
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,5}.sup()                     % <ERROR>",
                    // a datetime orders by its instant and a uri by its specificity (2026-12-24): a refinement's own order
                    // stays its own, so a datetime and a uri share none, whichever end hands the pair in
                    "datetime::<//2026.12:9/11/00/00/000?tz=+0000>.gt(<//2026.12:10/10/00/00/000?tz=+0000>)   % <ERROR>",
                    "<//2026.12:10/10/00/00/000?tz=+0000>.lt(datetime::<//2026.12:9/11/00/00/000?tz=+0000>)   % <ERROR>",
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,</a/b>}.order()              % <ERROR>",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testDateTimeOrder(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * TWO DATETIME FILTERS KEEP THE STRICTER BOUND (law_poset): datetime's comparisons are the generic ones, declared
     * poset and pure, so two filters on one comparison fold to one, the comparison evaluated to tell which bound is
     * stricter, either way round. A member lies between the bounds (the 10th 00:00Z), so a fold that kept the other
     * bound would keep that member too, and the rewritten chain is stated beside the value.
     */
    @Training.SkipTraining(reason = "asserts the chain the rewriter leaves, a comparison of codes, beside the value")
    @ParameterizedTest
    @CsvSource(
            value = {
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}.is(gt(datetime::<//2026.12:9/10/00/00/000?tz=+0000>)).is(gt(datetime::<//2026.12:10/05/00/00/000?tz=+0000>))   % start({datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}).is(gt(datetime::<//2026.12:10/05/00/00/000?tz=+0000>))   % {datetime::<//2026.12:9/23/00/00/000?tz=-0700>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>}",
                    "{datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}.is(gt(datetime::<//2026.12:10/05/00/00/000?tz=+0000>)).is(gt(datetime::<//2026.12:9/10/00/00/000?tz=+0000>))   % start({datetime::<//2026.12:9/10/00/00/000?tz=+0000>,datetime::<//2026.12:10/00/00/00/000?tz=+0000>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>,datetime::<//2026.12:9/23/00/00/000?tz=-0700>}).is(gt(datetime::<//2026.12:10/05/00/00/000?tz=+0000>))   % {datetime::<//2026.12:9/23/00/00/000?tz=-0700>,datetime::<//2026.12:10/10/00/00/000?tz=+0000>}",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testTwoDatetimeFiltersKeepTheStricterBound(
            final String chain, final String rewritten, final String value) {
        final Code normal = ObjmtronSerializer.<Code>parse(chain).rewrite();
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse(rewritten), normal.tryToInst(), true);
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse(value), normal.apply(noobj()), true);
    }

    /**
     * THE CARRIERS' OWN COMPARISONS STILL WIN DISPATCH: every type that declares an order is compared by one generic
     * comparison of each kind ({@code gt?bool<=A(A)}, …), and int, real and str keep their own, which the selector must
     * keep choosing for their values. A value cannot tell the two apart (int's declared order is {@code id()}, so both
     * answer alike), so each row reads the instruction dispatch resolves and compares its body with the one each
     * overload registered. The datetime row is the control: no carrier comparison takes it, so the generic one does.
     */
    @Training.SkipTraining(
            reason =
                    "asserts which registered overload a call resolves to, a Java question no mtron expression answers")
    @ParameterizedTest
    @CsvSource(
            value = {
                    "5                                              % gt  % 3                                              % /m/int",
                    "1.5                                            % lte % 2.5                                            % /m/real",
                    "'b'                                            % gte % 'a'                                            % /m/str",
                    "datetime::<//2026.12:10/10/00/00/000?tz=+0000> % lt  % datetime::<//2026.12:9/10/00/00/000?tz=+0000> % A",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testAComparisonDispatchesToItsCarriersOwnOverload(
            final String lhs, final String op, final String rhs, final String dom) {
        final Obj value = ObjmtronSerializer.parse(lhs).apply();
        final fURI operation = M_ISA_INST_TID.extend(op);
        final Inst picked = Selector.Helper.resolve(
                value, instB(operation, lst(ObjmtronSerializer.parse(rhs).apply())));
        final Inst declared = Machine.current().instset().insts().stream()
                .filter(inst -> operation.equals(inst.tid().basePath())
                        && dom.equals(inst.tid().dom().toString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + op + " is registered over " + dom));
        assertSame(
                declared.f(),
                picked.f(),
                () -> lhs + "." + op + "(" + rhs + ") ran " + picked + ", not the overload over " + dom + ": "
                        + declared);
    }

    /**
     * THE MATH TYPES HOLD THE ALGEBRAS THEY DECLARE (Marko, 2026-12-02): nat's rig and monoids, cmplx's field and the
     * instances it writes out, and datetime's order, each registered with two of its elements, values of the type
     * itself (a refinement's tid is its own address). cmplx's elements are dyadic, so its field's equations hold
     * exactly in binary floating point: a lst of reals is compared structurally, without the tolerance a real gets.
     * time and second declare nothing, so they are held to real's declaration, the first on their path.
     */
    @Test
    public void testTheTypesHoldTheirDeclaredAlgebras() {
        new AlgebraTester()
                .register(NAT_TYPE, jnt(23).tid(NAT_TID), jnt(12).tid(NAT_TID))
                .register(
                        CMPLX_TYPE,
                        lst(real(1.0), real(1.0)).tid(CMPLX_TID),
                        lst(real(2.0), real(-1.0)).tid(CMPLX_TID))
                .register(
                        DATETIME_TYPE,
                        ObjmtronSerializer.parse("datetime::<//2026.12:9/10/00/00/000?tz=+0000>")
                                .apply(),
                        ObjmtronSerializer.parse("datetime::<//2026.12:10/10/00/00/000?tz=+0000>")
                                .apply())
                .register(TIME_TYPE, real(23.5).tid(MATH_TIME_TID), real(12.5).tid(MATH_TIME_TID))
                .register(
                        SECOND_TYPE, real(23.5).tid(MATH_SECOND_TID), real(12.5).tid(MATH_SECOND_TID))
                .verify();
    }

    /**
     * A TYPE THAT DECLARES NOTHING HAS THE ALGEBRA ON ITS PATH (Marko, 2026-12-02): time refines real and declares
     * nothing, so it reads real's declaration, and second refines time and declares its scale alone (Marko,
     * 2026-12-30), so it reads real's theory beside it. Both sort by real's order. nat declares its own, its order among
     * it, and two units meet in one (Marko, 2026-12-13): three seconds sort before a minute.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/m/math/time?decq.eq(*/m/real?decq)                  % true",
                    "*/m/math/time/second?decq.eq(*/m/real?decq)           % false",
                    "*/m/math/time/second?decq.>>theory.eq(*/m/real?decq.>>theory) % true",
                    "*/m/math/nat?decq.eq(*/m/int?decq)                    % false",
                    "{nat::3,nat::1,nat::2}.order()                        % [nat::1,nat::2,nat::3]",
                    "{second::3.0,second::1.0,second::2.0}.order()         % [second::1.0,second::2.0,second::3.0]",
                    "{minute::3.0,minute::1.0}.order()                     % [minute::1.0,minute::3.0]",
                    "{second::3.0,minute::1.0}.order()                     % [second::3.0,minute::1.0]",
            },
            delimiter = '%')
    public void testAUnitHasTheAlgebraOnItsPath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE AUDIT OF THE MATH TYPES (Marko, 2026-12-02: a tool for users and for creating types): second reads real's
     * declaration through time with no predicate between, so real's laws hold for it as they are, and it sorts; nat and
     * cmplx declare their own, nat with an order among it and cmplx with none.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "~::compiler/process/typer/audit(second::T)>>structural     % false",
                    "~::compiler/process/typer/audit(second::T)>>order          % true",
                    "~::compiler/process/typer/audit(nat::T)>>structural        % false",
                    "~::compiler/process/typer/audit(nat::T)>>order             % true",
                    "~::compiler/process/typer/audit(cmplx::T)>>order           % false",
            },
            delimiter = '%')
    public void testTheAuditOfTheMathTypes(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * TWO UNITS MEET IN ONE TIME (Marko, 2026-12-13: an hour and a minute normalize to one time and order): each pair
     * is compared once one side is taken into the other's type, so a sort keeps the values as written and orders them
     * as durations. The bounds read the same order, a tie goes by written form, and a refinement meets its carrier:
     * nat::3 is the int 3.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "{hour::26.0,minute::90.0}.order()                % [minute::90.0,hour::26.0]",
                    "{hour::1.0,minute::30.0,second::5400.0}.order()  % [minute::30.0,hour::1.0,second::5400.0]",
                    "{minute::60.0,hour::1.0}.order()                 % [hour::1.0,minute::60.0]",
                    "{hour::26.0,minute::90.0}.sup()                  % hour::26.0",
                    "{hour::26.0,minute::90.0}.inf()                  % minute::90.0",
                    "{nat::3,-2}.order()                              % [-2,nat::3]",
                    "{nat::3,3}.order()                               % [3,nat::3]",
            },
            delimiter = '%')
    public void testTwoUnitsMeetInOneTime(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PAIR MEETS IN THE TYPE WHOSE PATH SORTS FIRST, the other value taken in as it is ({@code Inst.Helper.align}):
     * nat::130 is no /farm/age (an age is under 120), yet it is read as one, since no predicate is asked of a value
     * taken into a type on its path. Two carriers still share no order.
     */
    @Test
    public void testAValueIsTakenIntoTheMeetingTypeAsItIs() {
        ObjmtronSerializer.parse("/m/math/nat::T[?<120]@/farm/age").apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, "{nat::130,/farm/age::100}.order()", "[/farm/age::100,nat::130]");
        AbstractMetatronTest.checkCodeParseApply(LOG, "{datetime::<//2026.12:2/8/00/00/000?tz=+0000>,'punky'}.order()", "<ERROR>");
    }

    /**
     * ONE COPY AT NO ADDRESS: the comparator reads a unit copy that holds no vid. A member's point coefficient is no part of its
     * order, so three seconds of point coefficient two are still before a minute, and the minute at /abc/laid is still 90
     * minutes once the comparator has measured it in hours.
     */
    @Test
    public void testAComparisonReadsAUnitCopyAtNoAddress() {
        ObjmtronSerializer.parse("/abc/laid -> minute::90.0").apply();
        final Obj laid = ObjmtronSerializer.parse("minute::90.0").apply().selfVID(f("/abc/laid"));
        final Obj seconds = ObjmtronSerializer.parse("second::3.0").apply().c(2L);
        final Obj hour = ObjmtronSerializer.parse("hour::26.0").apply();
        assertEquals(-1, Integer.signum(CommonUtil.ObjComparator.single().compare(seconds, laid)),
                     "three seconds of point coefficient two are before 90 minutes");
        assertEquals(1, Integer.signum(CommonUtil.ObjComparator.single().compare(hour, laid)),
                     "26 hours are after 90 minutes");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/abc/laid", "minute::90.0");
    }

    /**
     * THE SUM OF NO COMPLEX NUMBERS IS THE COMPLEX ZERO, a cmplx value as the declared zero is, never the bare lst of two
     * reals: the rows compare a lst by its members alone, so the seed's tid is stated here, against the bare lst.
     */
    @Test
    public void testTheEmptyComplexSumIsTheComplexZero() {
        final Obj sum = ObjmtronSerializer.parse("{1,2}.?>5.sum?<=cmplx{*}()").apply();
        AbstractMetatronTest.checkEquality(LOG, lst(real(0.0), real(0.0)).tid(CMPLX_TID), sum, true);
        AbstractMetatronTest.checkEquality(LOG, lst(real(0.0), real(0.0)), sum, false);
    }

    @Test
    public void testConstants() {
        Machine.current()
                .memory()
                .addSpace(memSpace.of(
                        rec(uri(PATTERN), uri("/abc/#"), uri(Tokens.QPROC), lst(QCollection.constQ())), f("abc")));
        assertEquals(jnt(34), ObjmtronSerializer.parse("/abc/xyz -> 34").apply());
        assertEquals(jnt(34), ObjmtronSerializer.parse("*/abc/xyz").apply());
        assertEquals(jnt(99), ObjmtronSerializer.parse("/abc/xyz -> 99").apply());
        assertEquals(jnt(99), ObjmtronSerializer.parse("*/abc/xyz").apply());
        assertFalse(ObjmtronSerializer.parse("*/abc/xyz?constq").apply().boolValue());
        assertEquals(
                noobj(), ObjmtronSerializer.parse("/abc/xyz?constq -> noobj").apply());
        assertEquals(
                jnt(989), ObjmtronSerializer.parse("/abc/xyz?constq -> 989").apply());
        assertTrue(ObjmtronSerializer.parse("*/abc/xyz?constq").apply().boolValue());
        // assertEquals(jnt(989), mParser.eval("*/abc/xyz"));
        assertTrue(ObjmtronSerializer.parse("/abc/xyz -> 100").apply().isFail());
        assertEquals(jnt(88), ObjmtronSerializer.parse("/abc/xyz?constq -> 88").apply());
        // assertEquals(jnt(88), mParser.eval("*/abc/xyz"));
    }
}
