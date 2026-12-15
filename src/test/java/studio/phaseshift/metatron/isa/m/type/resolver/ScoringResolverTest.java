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

package studio.phaseshift.metatron.isa.m.type.resolver;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Binder;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Selector;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.SpecificitySelector;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

/**
 * Test suite for ScoringResolver — the compiler's {@code scoring_resolver::T}, which
 * owns both the whole-code threading stage and the per-instruction scoring strategy installed
 * as the test selector.
 * <p>
 * The ScoringResolver scores candidate instructions by specificity and selects
 * the highest-scoring match. This should resolve the "as() resolution miss" problem
 * where generic instructions were being selected over more specific ones.
 * <p>
 * Run with: mvn test -Dtest=ScoringResolverTest
 */
@DisplayName("ScoringResolver Tests")
public class ScoringResolverTest extends AbstractResolverTest {

    public ScoringResolverTest() {
        super(SpecificitySelector::new);
    }

    // ========================================================================
    // SCORING-SPECIFIC TESTS
    // These tests verify that the scoring resolver correctly prefers
    // more specific instructions over generic ones.
    // ========================================================================

    /**
     * Tests that specific type conversions are resolved correctly without
     * explicit domain/range specification. This was the primary motivation
     * for the ScoringResolver - previously these required explicit
     * specifications like as?bytes<=file(bytes::T).
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "1.as(str::T)                                                           % \"1\"",
                    "1.as(real::T)                                                          % 1.0",
                    "1.5.as(int::T)                                                         % 1",
                    "1.5.as(str::T)                                                         % \"1.5\"",
                    "'42'.as(int::T)                                                        % 42",
                    "'3.14'.as(real::T)                                                     % 3.14",
                    "'true'.as(bool::T)                                                     % true",
                    "true.as(str::T)                                                        % \"true\"",
                    "true.as(int::T)                                                        % 1",
                    "false.as(int::T)                                                       % 0",
            },
            delimiter = '%',
            quoteCharacter = '~')
    @DisplayName("as() specificity: should resolve without explicit dom/rng")
    public void testAsSpecificity(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Tests byte array conversions which require specific resolver behavior.
     * The scoring resolver should prefer bytes.as(str) over A.as(type).
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "0x48656c6c6f.as(str::T)                                                % \"Hello\"",
                    "0x776f726c64.as(str::T)                                                % \"world\"",
                    "\"abc\".as(bytes::T)                                                    % 0x616263",
            },
            delimiter = '%')
    @DisplayName("bytes/str conversion: should use specific converters")
    public void testBytesStrConversion(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Tests that chained as() conversions work correctly.
     * Each step should resolve to the most specific converter.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "map('café'.as(bytes::T).as(str::T))                                     % 'café'",
                    "42.as(real::T).as(str::T)                                              % \"42.0\"",
                    "'10'.as(int::T).as(real::T)                                            % 10.0",
                    "true.as(int::T).as(str::T)                                             % \"1\"",
                    "1.0.as(int::T).as(real::T)                                             % 1.0",
                    "1.0.as(int::T).as(real::T).as(str::T)                                  % \"1.0\"",
            },
            delimiter = '%',
            quoteCharacter = '~')
    @DisplayName("chained as(): each step should use specific converter")
    public void testChainedAsConversions(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Tests that operations on different numeric types resolve correctly.
     * int.plus(int) should use int-specific impl, real.plus(real) should use real-specific.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "10.plus(5).plus(15)                                                    % 30",
                    "100.minus(25).minus(60)                                                % 15",
                    "10.0.plus(5.0).plus(15.0)                                              % 30.0",
                    "100.0.minus(25.0).minus(60.0)                                          % 15.0",
            },
            delimiter = '%')
    @DisplayName("numeric operations: should use type-specific implementations")
    public void testNumericSpecificity(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Tests count() on different types - each type should use its specific implementation.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "[1,2,3,4,5]>-.count()                                                    % 5",
                    "[,]>-.count()                                                            % 0",
                    "[a=>1,b=>2,c=>3]>-.count()                                               % 3",
                    "[x=>1]>-.count()                                                         % 1",
            },
            delimiter = '%')
    @DisplayName("count(): should use type-specific implementations")
    public void testCountSpecificity(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A STEP THE COMPILER COULD NOT BIND TYPES NOTHING AFTER IT (Marko, 2026-12-09): a value named by a type no set
     * declares gives its first step nothing to bind at compile time, so that step resolves at run time, on the value,
     * and its output is unknown, #. Every domain admits #, so a base domain's overloads tied, the first registered was
     * bound, and run time never chose again: {@code (created::(marko=>lop)).conv().conv()} ran uri's conv. A base
     * domain's overload picked after an unbound step is now left to run time and its objects. A reducer still binds at
     * compile time, where it gathers its stream (a deferred count answered each arrow apart), and a step whose domain is
     * # or generic binds as before, the unbound mark carried past it while its output stays #. The converse is an
     * involution, so the conv rows answer alike whether conv marks the label or not; the row through {@code id()} first
     * is a control, resolved before as after, and the two rows before it fail against a resolver without the rule. The first
     * step resolves at run time, on its value, which FirstFindSelector, the other selector, cannot do for a value named by
     * an undeclared type, with or without this rule, so the rows are this selector's.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "(created::(marko=>lop)).conv().conv()                                    % created::(marko=>lop)",
                    "(created::(marko=>lop)).conv().conv().conv().conv()                      % created::(marko=>lop)",
                    "(created::(marko=>lop)).conv().id().conv()                               % created::(marko=>lop)",
                    "[created::(marko=>lop),created::(josh=>lop)]>-.conv().count()            % 2",
                    "(created::(marko=>lop)).id().neg()                                       % created{-1}::(marko=>lop)",
            },
            delimiter = '%')
    public void testAStepAfterAnUnboundOneResolvesAtRunTime(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * RUNTIME RESOLUTION GOES THROUGH THE MACHINE (Marko, 2026-11-10): a call resolved against a value asks the selector
     * the machine's resolver holds at that moment, {@code ~::compiler/process/resolver/selector}, never a process-wide default.
     * A selector written there is asked, and once another is written in its place it is asked no more. Each call is
     * parsed fresh, so each must be resolved.
     */
    @Test
    public void testRuntimeResolutionAsksTheMachinesSelector() {
        final AtomicInteger asked = new AtomicInteger();
        final Selector recording = new SpecificitySelector() {
            @Override
            public Inst apply(final Obj lhs, final Inst userInst, final Binder binder) {
                asked.incrementAndGet();
                return super.apply(lhs, userInst, binder);
            }
        };
        final Selector installed = Machine.current().compiler().process().resolver().selector();
        Machine.write(f("~::compiler/process/resolver/selector"), recording);
        final Obj first = mParser.m_obj().parse("plus(2)").get();
        assertEquals(jnt(3), first.apply(jnt(1)), "the call resolves at run time");
        final int seen = asked.get();
        assertTrue(0 < seen, "through the selector the machine's resolver holds");
        Machine.write(f("~::compiler/process/resolver/selector"), installed);
        final Obj second = mParser.m_obj().parse("plus(2)").get();
        assertEquals(jnt(5), second.apply(jnt(3)), "a fresh call resolves again");
        assertEquals(seen, asked.get(), "and a selector the machine no longer holds is asked no more");
    }
}
