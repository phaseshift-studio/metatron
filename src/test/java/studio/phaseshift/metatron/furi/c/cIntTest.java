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

package studio.phaseshift.metatron.furi.c;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import static org.junit.jupiter.api.Assertions.*;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class cIntTest extends AbstractCTest<Long, cInt> {

    public cIntTest() {
        super(cInt.random(100L),
                cInt.random(100L),
                cInt.random(100L),
                // positive/exact/complete
                new boolean[]{false, false, false}, // multiplicative inverses
                new boolean[]{false, true, false}, // additive inverses
                new boolean[]{true, true, false}); // distributive
    }

    @Test
    public void testPlus() {
        assertEquals(cInt.ANY(), cInt.ANY().plus(cInt.ANY()));
        assertEquals(cInt.ANY(), cInt.ANY().plus(cInt.ZERO()));
        assertEquals(cInt.ANY(), cInt.ANY().plus(cInt.ONE()));
        assertEquals(cInt.ANY(), cInt.MAYBESOME().plus(cInt.ANTIMAYBESOME()));
        assertEquals(cInt.of(2), cInt.ONE().plus(cInt.ONE()));
        assertEquals(cInt.ZERO(), cInt.ANTIONE().plus(cInt.ONE()));
        assertEquals(cInt.of(-8, 9), cInt.of(-10, 2).plus(cInt.of(2, 7)));
        assertEquals(cInt.of(-10, 9), cInt.of(-10, 2).plus(cInt.of(0, 7)));
        assertEquals(cInt.of(-20, -4), cInt.of(-10, -2).plus(cInt.of(-10, -2)));
    }

    @ParameterizedTest
    @CsvSource(value = {
            // non-negative coefficients: the bound-wise product
            "2      % 3      % 6",
            "?      % ?      % ?",
            "*      % +      % *",
            "+      % +      % +",
            "2,3    % 4,5    % 8,15",
            "3,5    % 0,2    % 0,10",
            // a zero factor annihilates, bounded or not (0·∞ = 0)
            "+      % 0      % 0",
            "*      % 0      % 0",
            "**     % 0      % 0",
            "0      % -      % 0",
            // anti and mixed coefficients: every cross product
            "-1     % 2,3    % -3,-2",
            "-1     % -      % +",
            "2,3    % -3,-2  % -9,-4",
            "-5,-3  % 2,4    % -20,-6",
            "-3,-2  % -3,-2  % 4,9",
            "-2,3   % -2,3   % -6,9",
            "2,3    % -2,5   % -6,15",
            "-3,-2  % -2,5   % -15,6",
            "-2,3   % -5,1   % -15,10",
            "0,2    % -3,-1  % -6,0",
            "??     % ??     % ??",
            "-?     % ?      % -?",
            "?      % -      % -*",
            "-      % -      % +",
            "+      % -      % -",
            "-*     % -*     % *",
            "-*     % *      % -*",
            "**     % 2      % **",
            "**     % -2     % **",
            ",10    % -10,   % **",
            "1      % ??     % ??"
    }, delimiter = '%')
    public void testMult(final String lhs, final String rhs, final String expected) {
        assertEquals(cInt.of(expected), cInt.of(lhs).mult(cInt.of(rhs)));
        assertEquals(cInt.of(expected), cInt.of(rhs).mult(cInt.of(lhs)));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "7      % 7",
            "-7     % 7",
            "0      % 0",
            "3,     % 3,",
            "-5,-2  % 2,5",
            "-2,3   % 0,3",
            "-?     % ?",
            "??     % ?",
            "-      % +",
            "-*     % *",
            ",5     % *",
            "**     % *"
    }, delimiter = '%')
    public void testAbs(final String coefficient, final String expected) {
        assertEquals(cInt.of(expected), cInt.of(coefficient).abs());
    }

    @ParameterizedTest
    @CsvSource(value = {
            // a stated upper bound is the bound, whatever the lower bound states
            "7      % 7",
            "3,9    % 9",
            "?      % 1",
            ",5     % 5",
            "-5,-2  % -2",
            "-*     % 0",
            "a,5    % 5",
            // an open upper bound runs to infinity
            "*      % stream runs to infinity and does not converge",
            "+      % stream runs to infinity and does not converge",
            "3,     % stream runs to infinity and does not converge",
            "**     % stream runs to infinity and does not converge",
            // a named upper bound is no infinity, and no number until it is bound
            "a      % the bound a is named, not stated",
            "1,b    % the bound b is named, not stated"
    }, delimiter = '%')
    public void testBound(final String coefficient, final String expected) {
        if (expected.matches("-?\\d+"))
            assertEquals(Long.parseLong(expected), cInt.of(coefficient).bound());
        else
            assertEquals(expected, assertThrows(MTronException.class, () -> cInt.of(coefficient).bound()).getMessage());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "2      % 3      % lt",
            "3      % 2      % gt",
            "2      % 2      % eq",
            "3      % 1,3    % gt",
            "1      % 1,3    % lt",
            // a batch of {1,3} is not filled by two objects
            "2      % 1,3    % none",
            "0,10   % 1      % none",
            // appliesPerObject's gt(1): {2}, {+} and {1,7} are bulk, the may-be-empty {*}, {?} and {0,500} are not
            "+      % 1      % gt",
            "1,7    % 1      % gt",
            "*      % 1      % none",
            "?      % 1      % lt",
            "0,500  % 1      % none",
            "-2     % 1      % lt",
            // an unbounded min is -∞, not 0
            "-*     % 0      % lt",
            "**     % *      % lt",
            "-      % -*     % lt"
    }, delimiter = '%')
    public void testOrder(final String lhs, final String rhs, final String relation) {
        final cInt a = cInt.of(lhs);
        final cInt b = cInt.of(rhs);
        assertEquals(relation, a.lt(b) ? "lt" : a.gt(b) ? "gt" : a.lte(b) ? "eq" : "none");
        assertEquals(a.lt(b), b.gt(a));
        assertEquals(a.lte(b), b.gte(a));
    }

    @ParameterizedTest
    @CsvSource(value = {
            // {0,10} < {1} < {1,9}: a total order (the sum of two signs tied {0,10} with both)
            "0,10   % 1      % -1",
            "1      % 1,9    % -1",
            "0,10   % 1,9    % -1",
            "**     % *      % -1",
            "-*     % 0      % -1",
            "*      % 0      % 1",
            "+      % 1,1000 % 1",
            "2      % 2      % 0"
    }, delimiter = '%')
    public void testCompareTo(final String lhs, final String rhs, final int sign) {
        assertEquals(sign, Integer.signum(cInt.of(lhs).compareTo(cInt.of(rhs))));
        assertEquals(-sign, Integer.signum(cInt.of(rhs).compareTo(cInt.of(lhs))));
    }

    @Test
    public void testTokens() {
        assertEquals(cInt.of("10"), cInt.of(10, 10));
        assertEquals(cInt.of("10,13"), cInt.of(10, 13));
        assertEquals(cInt.of("?"), cInt.of(0, 1));
        assertEquals(cInt.of("+"), cInt.of(1, null));
        assertEquals(cInt.of("*"), cInt.of(0, null));
        assertEquals(cInt.of("**"), cInt.of((Long) null, null));
        assertEquals(cInt.of("??"), cInt.of(-1, 1));
        assertEquals(cInt.of("-?"), cInt.of(-1, 0));
        assertEquals(cInt.of("-?"), cInt.ANTIMAYBE());
        assertEquals(cInt.of("-"), cInt.of(null, -1));
        assertEquals(cInt.ANTIONE(), cInt.ONE().neg());
        assertEquals(cInt.ANTIONE(), cInt.ONE().inv());
        assertEquals(cInt.of("-*"), cInt.of(null, 0));
        // "-+" can't be expressed as a range (discontinuous function) -- not zero. (-0,0)
        assertEquals(cInt.of("-12"), cInt.of(-12, -12));
        assertEquals(cInt.of("-12,-5"), cInt.of(-12, -5));
        assertEquals(cInt.of("-12,16"), cInt.of(-12, 16));
        assertThrows(MTronException.class, () -> cInt.of("-12,-16"));
        assertEquals(-0, 0);
    }

    /**
     * A COEFFICIENT VARIABLE names a bound rather than stating it (Marko, 2026-11-09): {@code {a}} names a point, both
     * bounds alike, {@code {a,b}} a minimum and a maximum, and a stated bound may sit beside a named one. A named bound is
     * unbounded, and the variable prints as it was written. Each row: the body % its min % its max % the min's name % the
     * max's name.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a      % null % null % a    % a",
            "a,b    % null % null % a    % b",
            "1,b    % 1    % null % null % b",
            "a,10   % null % 10   % a    % null",
            "a_2,b3 % null % null % a_2  % b3",
    }, delimiter = '%', nullValues = "null")
    public void testVariables(final String body, final Long min, final Long max, final String minName, final String maxName) {
        final cInt variable = cInt.of(body);
        assertTrue(variable.isVariable());
        assertEquals(min, variable.min());
        assertEquals(max, variable.max());
        assertEquals(minName, variable.minName());
        assertEquals(maxName, variable.maxName());
        assertEquals(body, variable.toString());
        assertEquals(cInt.of(body), variable);
        assertEquals(cInt.of(body).hashCode(), variable.hashCode());
    }

    /**
     * A variable's names are its identity: equal bounds under other names, or under none ({@code **}, {@code +}), are
     * another coefficient, whichever side asks.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "a   % b",
            "a   % **",
            "a,b % b,a",
            "a,b % a",
            "1,b % 1,c",
            "1,b % +",
    }, delimiter = '%')
    public void testVariablesAreTheirNames(final String lhs, final String rhs) {
        assertNotEquals(cInt.of(lhs), cInt.of(rhs));
        assertNotEquals(cInt.of(rhs), cInt.of(lhs));
    }

    @Test
    public void testInv() {
        assertEquals(cInt.of(0, 0), cInt.of(0, 0).inv());
        assertEquals(cInt.of(-10, -10), cInt.of(10, 10).inv());
        assertEquals(cInt.of(-13, -10), cInt.of(10, 13).inv());
        assertEquals(cInt.of(-1, 0), cInt.of(0, 1).inv());
        assertEquals(cInt.of(null, -1), cInt.of(1, null).inv());
        assertEquals(cInt.of(null, 0), cInt.of(0, null).inv());
        assertEquals(cInt.of((Long) null, null), cInt.of((Long) null, null).inv());
        assertEquals(cInt.of(-1, 1), cInt.of(-1, 1).inv());
        assertEquals(cInt.of(0, 1), cInt.of(-1, 0).inv());
        assertEquals(cInt.of(1, null), cInt.of(null, -1).inv());
        assertEquals(cInt.of(0, null), cInt.of(null, 0).inv());
        assertEquals(cInt.of(12), cInt.of(-12, -12).inv());
        assertEquals(cInt.of(5, 12), cInt.of(-12, -5).inv());
        assertEquals(cInt.of(-16, 12), cInt.of(-12, 16).inv());
        assertEquals(cInt.of("-?"), cInt.of("?").inv());
        assertEquals(cInt.of("?"), cInt.of("-?").inv());
        assertEquals(cInt.of("-"), cInt.of("+").inv());
        assertEquals(cInt.of("+"), cInt.of("-").inv());
        assertEquals(cInt.of("**"), cInt.of("**").inv());
        assertEquals(cInt.of("??"), cInt.of("??").inv());
        assertEquals(cInt.of("-*"), cInt.of("*").inv());
        assertEquals(cInt.of("*"), cInt.of("-*").inv());
        assertThrows(MTronException.class, () -> cInt.of("12,-16"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "50,100 % 5,10   % 10",
            "4      % 2      % 2",
            "8      % 2      % 4",
            "6      % 2      % 3",
            "6      % 3      % 2",
            "8      % 4      % 2",
            "-*     % 2      % -*",
            "*      % 100    % *",
            "*      % *      % ?",
            "*      % +      % ?",
            "+      % +      % 1",
            "**     % **     % 1",
            "**     % 2      % **",
            "??     % 1      % ??",
            "0      % 0      % 0",
            "0      % +      % 0",
            // a divisor at or below zero flips both sides
            "4,10   % -2     % -5,-2",
            "*      % -2     % -*",
            "-9,-4  % -3,-2  % 2,3",
            "-4,0   % -?     % 0,4",
            // a negative bound divides by the divisor's other bound
            "4,9    % -3,-2  % -3,-2",
            "-9,-4  % 2,3    % -3,-2",
            "-4,6   % 1,2    % -2,3",
            "-4,6   % 0,2    % -2,3",
            // -∞/∞ = -1 mirrors ∞/∞ = 1, and either gives way to the other bound when it lies past
            "-      % +      % -1",
            "-*     % *      % -?",
            "-*     % +      % -?",
            "*      % -*     % -?",
            "**     % *      % ??",
            "6,     % 3,     % 2",
            ",-6    % 1,     % -6",
            ",-6    % ,-3    % 2",
            // a zero has no inverse
            "6      % 0      % <ERROR>",
            "*      % 0      % <ERROR>",
            "6      % ?      % <ERROR>",
            "6      % -?     % <ERROR>",
            "-4,-2  % 0,2    % <ERROR>"
    }, delimiter = '%')
    public void testDiv(final String lhs, final String rhs, final String expected) {
        if ("<ERROR>".equals(expected))
            assertThrows(MTronException.class, () -> cInt.of(lhs).div(cInt.of(rhs)));
        else {
            assertEquals(cInt.of(expected), cInt.of(lhs).div(cInt.of(rhs)));
            // div undoes mult
            assertEquals(cInt.of(lhs), cInt.of(expected).mult(cInt.of(rhs)));
        }
    }

    @Test
    public void testMirror() {
        assertEquals(cInt.of("??"), cInt.of("??").mirror());
        assertEquals(cInt.of("**"), cInt.of("**").mirror());
        assertEquals(cInt.of("??"), cInt.of("?").mirror());
        assertEquals(cInt.of("??"), cInt.of("-?").mirror());
        assertEquals(cInt.of("**"), cInt.of("-*").mirror());
        assertEquals(cInt.of("**"), cInt.of("*").mirror());
        assertEquals(cInt.of(-10, 10), cInt.of(0, 10).mirror());
        assertEquals(cInt.of(-10, 10), cInt.of(-2, 10).mirror());
        assertEquals(cInt.of(-20, 20), cInt.of(-20, -10).mirror());
        assertEquals(cInt.of(-20, 20), cInt.of(10, 20).mirror());
    }


    @Test
    public void testPredicateOps() {
        assertTrue(cInt.ZERO().isZeroable());
        assertTrue(cInt.of(-1, 1).isZeroable());
        assertFalse(cInt.of(-1, 1).within(cInt.ZERO()));
        assertFalse(cInt.of(1, 2).isZeroable());
        assertTrue(cInt.ZERO().within(cInt.of(-1, 1)));
        assertTrue(cInt.of(-1, 1).contains(cInt.ZERO()));
        assertFalse(cInt.of(1, 2).contains(cInt.ZERO()));
        assertFalse(cInt.of(-2, -1).contains(cInt.ZERO()));
        assertTrue(cInt.ZERO().contains(cInt.ZERO()));
        assertTrue(cInt.MAYBE().contains(cInt.ZERO()));
        assertTrue(cInt.MAYBESOME().contains(cInt.ZERO()));
        assertTrue(cInt.ANY().contains(cInt.ANY()));
        assertTrue(cInt.of((Long) null, (Long) null).contains(cInt.ZERO()));
        assertTrue(cInt.ANY().contains(cInt.ZERO()));
        assertTrue(cInt.of(Long.MIN_VALUE, Long.MAX_VALUE).contains(cInt.ZERO()));
        assertFalse(cInt.MAYBE().within(cInt.ZERO()));
        assertTrue(cInt.ZERO().within(cInt.MAYBE()));
        assertTrue(cInt.ONE().within(cInt.ANY()));
        assertTrue(cInt.ANTIONE().within(cInt.ANY()));
        assertTrue(cInt.ONE().within(cInt.MAYBESOME()));
        assertFalse(cInt.ANTIONE().within(cInt.MAYBESOME()));
        assertTrue(cInt.ANTIONE().within(cInt.ANTIMAYBESOME()));
        assertFalse(cInt.SOME().contains(cInt.ZERO()));
        assertFalse(cInt.ZERO().contains(cInt.MAYBE()));
        assertFalse(cInt.ZERO().contains(cInt.MAYBESOME()));
        assertFalse(cInt.ZERO().contains(cInt.SOME()));
        assertTrue(cInt.ZERO().within(cInt.of(Long.MIN_VALUE, Long.MAX_VALUE)));
        assertTrue(cInt.ZERO().within(cInt.MAYBE()));
        assertTrue(cInt.of(1, 1).within(cInt.MAYBE()));
        assertTrue(cInt.of(0, 0).within(cInt.MAYBE()));
        assertFalse(cInt.of(1, 2).within(cInt.MAYBE()));
        assertFalse(cInt.of(-1, 0).within(cInt.MAYBE()));
        assertTrue(cInt.ZERO().within(cInt.MAYBESOME()));
        assertFalse(cInt.ZERO().within(cInt.SOME()));
        assertEquals(cInt.ONE(), cInt.ZERO().plus(cInt.ONE()));
        assertEquals(cInt.of(100), cInt.ZERO().plus(cInt.of(100)));
    }

    @Test
    public void testExactOps() {
        assertEquals(cInt.ZERO(), cInt.ZERO().plus(cInt.ZERO()));
        assertEquals(cInt.ONE(), cInt.ZERO().plus(cInt.ONE()));
        assertEquals(cInt.of(100), cInt.ZERO().plus(cInt.of(100)));
        assertEquals(cInt.of(100), cInt.of(44).plus(cInt.of(56)));
        assertEquals(cInt.of(2), cInt.ONE().plus(cInt.ONE()));
    }

    @Test
    public void testRangeOps() {
        assertEquals(cInt.of(22, 44), cInt.of(11, 22).plus(cInt.of(11, 22)));
        assertEquals(cInt.of(22, 81), cInt.of(21, 24).plus(cInt.of(1, 57)));
        assertEquals(cInt.of(-20, 81), cInt.of(-21, 24).plus(cInt.of(1, 57)));
        assertThrows(MTronException.class, () -> cInt.of(-24, -46));
        assertThrows(MTronException.class, () -> cInt.of(2, 0).plus(cInt.of(0, 2)));
    }

    @Test
    public void testComparators() {
        assertFalse(cInt.of(11, 22).gt(cInt.of(11, 22)));
        assertTrue(cInt.of(11, 22).gte(cInt.of(11, 22)));
        assertTrue(cInt.of(11, 22).equals(cInt.of(11, 22)));
        assertFalse(cInt.of(11, 22).lt(cInt.of(11, 22)));
        assertTrue(cInt.of(11, 22).lte(cInt.of(11, 22)));
        /// //
        assertTrue(cInt.of(22, 81).signeq(cInt.of(21, 24)));
        assertFalse(cInt.of(-81, -22).signeq(cInt.of(21, 24)));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1}true                % true                   % true",
            "{1,23}true             % bool{1,23}::true       % true",
            "{+}true                % bool{1,}::true         % true",
            "{0}false               % noobj                  % true",
            "{1}1                   % 1                      % true",
            "{1}1.0                 % 1.0                    % true",
            "{-2}1.02               % real{-2}::1.02         % true",
            "{-2,6}1.02             % real{-2,6}::1.02       % true",
            "{*}1.02                % real{*}::1.02          % true",
            "{-1}1                  % int{-1}::1             % true",
            "{-1}1                  % 1                      % false",
            "{-1,1}1                % int{??}::1             % true",
            "{-1}\"abc\"            % str{-1}::\"abc\"       % true",
            "{12}\"abc\"            % str{12}::\"abc\"       % true",
            "{12}a/b/c              % uri{12}::a/b/c         % true",
            "{12}a/b/c              % str{12}::\"a/b/c\"     % false",
            "{??}[a,b,c]            % lst{??}::[a,b,c]       % true",
            "{?}[a,b,c]             % lst{??}::[a,b,c]       % false",
            "{**}[a=>1,b=>2]        % rec{**}::[a=>1,b=>2]   % true",
            "{??}[a=>1,b=>2]        % rec{-1,1}::[a=>1,b=>2] % true",
            "{**}[a=>1,b=>2]        % rec{,}::[a=>1,b=>2]    % true",
            "{??}[a=>1,b=>2]        % rec{??}::[a=>1,b=>2]   % true",
            "{-}[a,b]               % lst{,-1}::[a,b]        % true",
            "{-?}[a,b]              % lst{-1,0}::[a,b]       % true",
            "{{2}5,{-2}5}           % noobj                  % true"
    }, delimiter = '%')
    public void testRewrites(final String code, final String expected, final boolean matches) {
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse(code).apply(), ObjmtronSerializer.parse(expected).apply(), matches);
    }


}
