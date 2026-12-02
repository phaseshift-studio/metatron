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

package studio.phaseshift.metatron;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The harness checks itself: an {@code <ERROR>} row of {@link #checkCodeParseApply(
 *GraphittyLogger, String, String)} passes only when the code
 * fails — by a throw, or by a {@code fail::T} in its result stream. A value, a stream of values, or noobj must fail
 * the row. That branch once only logged, so every {@code <ERROR>} row through it passed whatever the code did.
 */
public class CheckCodeParseApplyTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(value = {
            // a fail::T in the result stream is the failure an <ERROR> row expects
            "3.as(lst::T)              % true",
            // so is source the parser cannot finish: it hands back a fail::T rather than a code
            "1-<[_,_                   % true",
            // a value is not a failure ...
            "1.plus(2)                 % false",
            // ... nor is a stream of values ...
            "{1,2,3}.plus(10)          % false",
            // ... nor is nothing at all
            "noobj                     % false",
    }, delimiter = '%')
    public void testAnErrorRowAssertsAFailure(final String code, final boolean fails) {
        if (fails)
            checkCodeParseApply(LOG, code, "<ERROR>");
        else
            assertThrows(AssertionError.class, () -> checkCodeParseApply(LOG, code, "<ERROR>"));
    }

    /**
     * A value row fails on a wrong expectation, whatever kind of obj the code answers. A 2-arg checkCodeEvaluate
     * once compared the expectation with itself ({@code Obj.apply} answers the obj itself for a rec, lst, rel, int,
     * real or bool), so its rows passed whatever the code did; each kind it waved through is here, right and then
     * wrong.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).converse()          % (b=>a)               % true",
            "(a=>b).converse()          % (a=>b)               % false",
            "(a=>b).as(rec::T)          % [a=>b]               % true",
            "(a=>b).as(rec::T)          % [a=>c]               % false",
            "(a=>b).as(lst::T)          % [a,b]                % true",
            "(a=>b).as(lst::T)          % [b,a]                % false",
            "1.plus(2)                  % 3                    % true",
            "1.plus(2)                  % 4                    % false",
            "5.0.plus(3.0)              % 8.0                  % true",
            "5.0.plus(3.0)              % 8.5                  % false",
            "1.gt(2)                    % false                % true",
            "1.gt(2)                    % true                 % false",
            "\"abc\".plus(\"def\")      % \"abcdef\"           % true",
            "\"abc\".plus(\"def\")      % \"defabc\"           % false",
            // a stream, whose expectation is compared through its polynomial tid
            "{1,2,3}.plus(10)           % {11,12,13}           % true",
            "{1,2,3}.plus(10)           % {11,12,14}           % false",
            "{1,2,3}.plus(10)           % {11,12}              % false",
            // nothing, and a fail where a value is due
            "1.is(gt(2))                % noobj                % true",
            "1.is(gt(0))                % noobj                % false",
            "3.as(lst::T)               % [3]                  % false",
    }, delimiter = '%')
    public void testAValueRowFailsAWrongExpectation(final String code, final String expected, final boolean holds) {
        if (holds)
            checkCodeParseApply(LOG, code, expected);
        else
            assertThrows(AssertionError.class, () -> checkCodeParseApply(LOG, code, expected));
    }
}
