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

import studio.phaseshift.metatron.furi.C;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Objects;
import java.util.function.LongBinaryOperator;

public class cInt implements C<Long, cInt> {
    private final Long min;
    private final Long max;
    // a COEFFICIENT VARIABLE names a bound rather than stating it (null when the bound is stated)
    private final String minName;
    private final String maxName;

    private cInt(final long min, final long max) {
        this((Long) min, (Long) max);
    }

    private cInt(final Long min, final Long max) {
        this(min, max, null, null);
    }

    private cInt(final Long min, final Long max, final String minName, final String maxName) {
        if (null != min & null != max && min > max)
            throw MTronException.of("c min is greater than c max: %s > %s", min, max);
        this.min = min;
        this.max = max;
        this.minName = minName;
        this.maxName = maxName;
    }

    public static final cInt C_ZERO = cInt.of(0L);
    public static final cInt C_ONE = cInt.of(1L);
    public static final cInt C_SOME = cInt.of(1L, null);

    public static cInt ZERO() {
        return C_ZERO;
    }

    public static cInt ONE() {
        return C_ONE;
    }

    public static cInt ANTIONE() {
        return cInt.of(-1L, -1L);
    }

    public static cInt SOME() {
        return C_SOME;
    }

    public static cInt MAYBE() {
        return cInt.of(0L, 1L);
    }

    public static cInt MAYBESOME() {
        return cInt.of(0L, null);
    }

    public static cInt ANY() {
        return cInt.of((Long) null, null);
    }

    public static cInt ANTIMAYBESOME() {
        return cInt.of(null, 0L);
    }

    public static cInt ANTIMAYBE() {
        return cInt.of(-1L, 0L);
    }

    public static cInt ANTISOME() {
        return cInt.of(null, -1L);
    }

    public static cInt of(final Long min, final Long max) {
        return new cInt(min, max);
    }

    public static cInt of(final Long exact) {
        return new cInt(exact, exact);
    }

    public static cInt of(final Integer min, final Integer max) {
        return new cInt(null == min ? null : min.longValue(), null == max ? null : max.longValue());
    }

    public static cInt of(final Integer exact) {
        return cInt.of(null == exact ? null : exact.longValue());
    }

    /**
     * A coefficient body. A bound may be NAMED rather than stated (Marko, 2026-11-09): {@code {a}} names a point, both
     * bounds alike, {@code {a,b}} a minimum and a maximum, and a stated bound may sit beside a named one ({@code {1,b}}).
     * A named bound is unbounded, so the variable admits any coefficient there, and a pattern's binder binds each name
     * to what a call states ({@code Inst.Helper.bindGenerics}): {@code inst?X{a}<=Y{a}()} is an instruction whose dom
     * and rng are one point. Arithmetic on a variable answers an unknown, without the names.
     */
    public static cInt of(final String parse) {
        if (null == parse || parse.isEmpty())
            return cInt.ONE();
        final int comma = parse.indexOf(',');
        final String low = -1 == comma ? parse : parse.substring(0, comma);
        final String high = -1 == comma ? parse : parse.substring(comma + 1);
        if (isName(low) || isName(high))
            return new cInt(isName(low) || low.isEmpty() ? null : Long.valueOf(low), isName(high) || high.isEmpty() ? null : Long.valueOf(high),
                    isName(low) ? low : null, isName(high) ? high : null);
        else if (parse.equals("*"))
            return cInt.of(0L, null);
        else if (parse.equals(",") || parse.equals("**"))
            return cInt.of(null, (Long) null);
        else if (parse.equals("?"))
            return cInt.of(0L, 1L);
        else if (parse.equals("??"))
            return cInt.of(-1L, 1L);
        else if (parse.equals("+"))
            return cInt.of(1L, null);
        else if (parse.equals("-?"))
            return cInt.of(-1L, 0L);
        else if (parse.equals("-"))
            return cInt.of(null, -1L);
        else if (parse.equals("-*"))
            return cInt.of(null, 0L);
            //else if (parse.equals("-+"))
            //    return cInt.of(-1L, 1L);
        else if (!parse.contains(","))
            return cInt.of(Long.valueOf(parse));
        else {
            final String[] split = parse.split(",");
            if (parse.charAt(0) == ',')
                return (1 == parse.length()) ? cInt.of(null, (Long) null) : cInt.of(null, Long.valueOf(split[1]));
            if (split.length == 1) return cInt.of(Long.valueOf(split[0]), null);
            return cInt.of(Long.valueOf(split[0]), Long.valueOf(split[1]));
        }

    }

    static final Long LONG_ZERO = 0L;

    /**
     * Whether a bound is a name: a letter, then letters, digits or underscores.
     */
    private static boolean isName(final String bound) {
        return !bound.isEmpty() && Character.isLetter(bound.charAt(0)) && bound.chars().allMatch(c -> Character.isLetterOrDigit(c) || '_' == c);
    }

    /**
     * Whether a bound is named rather than stated ({@link #of(String)}).
     */
    public boolean isVariable() {
        return null != this.minName || null != this.maxName;
    }

    /**
     * The name of the minimum, or null when it is stated.
     */
    public String minName() {
        return this.minName;
    }

    /**
     * The name of the maximum, or null when it is stated.
     */
    public String maxName() {
        return this.maxName;
    }

    @Override
    public boolean isZero() {
        return LONG_ZERO.equals(this.max) && LONG_ZERO.equals(this.min);
    }

    @Override
    public boolean isMaybeSome() {
        return LONG_ZERO.equals(this.min) && null == this.max;
    }

    @Override
    public Long min() {
        return this.min;
    }

    @Override
    public Long max() {
        return this.max;
    }

    /**
     * The upper bound, for a reducer that weighs a member by its copies: count, sum and prod read it, as do the
     * coefficient functions (Marko, 2026-12-28). An open upper bound ({*}, {+}, {n,}) states no last copy, so the
     * stream runs to infinity, and the read refuses rather than return a value the stream never reaches. A named upper
     * bound ({@link #of(String)}) is no infinity: it is stated once a binder binds it, and refuses as unstated until
     * then.
     */
    public long bound() {
        if (null != this.maxName)
            throw MTronException.of("the bound %s is named, not stated", this.maxName);
        if (null == this.max)
            throw MTronException.of("stream runs to infinity and does not converge");
        return this.max;
    }

    @Override
    public cInt plus(final cInt rhs) {
        final Long newMin = (null == this.min || null == rhs.min) ? null : (this.min + rhs.min);
        final Long newMax = (null == this.max || null == rhs.max) ? null : (this.max + rhs.max);
        return new cInt(newMin, newMax);
    }


    /*@Override
    public cInt minus(final cInt rhs) {
        final Long newMin = (null == this.min || null == rhs.min) ? null : (this.min - rhs.min);
        final Long newMax = (null == this.max || null == rhs.max) ? null : (this.max - rhs.max);
        return null == newMin && null == newMax ? new cInt(0L, 0L) : new cInt(newMin, newMax);
    }*/


    @Override
    public cInt neg() {
        final Long min = this.max == null ? null : -this.max;
        final Long max = this.min == null ? null : -this.min;
        return new cInt(min, max);
    }

    public static cInt random(final Long cap) {
        final long first = -1L * RANDOM.nextLong(cap);
        final long second = RANDOM.nextLong(cap);
        return new cInt(first, second);
    }

    /**
     * The inverse of the interval product: the X with {@code X·rhs = this}, where there is one. A negative x times a
     * non-negative {@code [c,d]} runs from x·d to x·c, so a negative bound divides by the divisor's other bound:
     * {@code {4,9}/{-3,-2} = {-3,-2}}. A divisor spanning zero still divides bound by bound.
     */
    @Override
    public cInt div(final cInt rhs) {
        // x·rhs = this exactly when x·(-rhs) = -this, so a divisor at or below zero flips both sides
        final boolean flip = null != rhs.max && rhs.max <= 0L && !rhs.isZero();
        final cInt lhs = flip ? this.neg() : this;
        final cInt divisor = flip ? rhs.neg() : rhs;
        final boolean nonNegative = null != divisor.min && divisor.min >= 0L;
        final boolean minByMax = nonNegative && (null == lhs.min || lhs.min < 0L);
        final Long minRHS = minByMax ? divisor.max : divisor.min;
        final Long maxRHS = nonNegative && null != lhs.max && lhs.max < 0L ? divisor.min : divisor.max;
        if ((!LONG_ZERO.equals(lhs.min) && LONG_ZERO.equals(minRHS))
                || (!LONG_ZERO.equals(lhs.max) && LONG_ZERO.equals(maxRHS)))
            throw MTronException.of("unable to divide {%s} by {%s}: a zero has no inverse", this, rhs);
        // zero over anything is zero (0/0 = 0), and an unbounded bound on either side stays unbounded
        final Long newMin = LONG_ZERO.equals(lhs.min) ? LONG_ZERO :
                null == lhs.min || null == minRHS ? null : lhs.min / minRHS;
        final Long newMax = LONG_ZERO.equals(lhs.max) ? LONG_ZERO :
                null == lhs.max || null == maxRHS ? null : lhs.max / maxRHS;
        // ∞ over ∞ admits any bound past ±1: ±1 by convention (∞/∞ = 1, -∞/∞ = -1), or the other bound if it lies past
        return new cInt(
                null == lhs.min && null == minRHS ?
                        Long.valueOf(minByMax ? Math.min(-1L, null == newMax ? -1L : newMax) : 1L) : newMin,
                null == lhs.max && null == maxRHS ? Long.valueOf(Math.max(1L, null == newMin ? 1L : newMin)) : newMax);
    }

    /**
     * The interval product: every product of a multiplicity in this and one in {@code rhs}, min to max (independent
     * coefficients pair every way, as a quantum tensor product does): {@code {2,3}·{-3,-2} = {-9,-4}}.
     */
    @Override
    public cInt mult(final cInt rhs) {
        if (this.isOne()) return rhs;
        else if (rhs.isOne()) return this;
        // MIN_VALUE/MAX_VALUE are the infinities of an unbounded bound (as in within()): zero wins, ∞ takes the sign
        final LongBinaryOperator product = (x, y) -> 0L == x || 0L == y ? 0L :
                Long.MIN_VALUE == x || Long.MAX_VALUE == x || Long.MIN_VALUE == y || Long.MAX_VALUE == y ?
                        ((x < 0L) == (y < 0L) ? Long.MAX_VALUE : Long.MIN_VALUE) : x * y;
        final long a = null == this.min ? Long.MIN_VALUE : this.min;
        final long b = null == this.max ? Long.MAX_VALUE : this.max;
        final long c = null == rhs.min ? Long.MIN_VALUE : rhs.min;
        final long d = null == rhs.max ? Long.MAX_VALUE : rhs.max;
        final long ac = product.applyAsLong(a, c);
        final long ad = product.applyAsLong(a, d);
        final long bc = product.applyAsLong(b, c);
        final long bd = product.applyAsLong(b, d);
        final long low = Math.min(Math.min(ac, ad), Math.min(bc, bd));
        final long high = Math.max(Math.max(ac, ad), Math.max(bc, bd));
        return new cInt(Long.MIN_VALUE == low ? null : low, Long.MAX_VALUE == high ? null : high);
    }

    @Override
    public cInt clone(final Long min, final Long max) {
        return new cInt(min, max);
    }

    @Override
    public boolean isNeg() {
        return (this.min == null || this.min < 0L) && (this.max != null && this.max < 0L);
    }

    @Override
    public boolean within(final cInt rhs) {
        // no array allocation: compute the bounds check inline
        final long thisMin = this.min == null ? Long.MIN_VALUE : this.min;
        final long thisMax = this.max == null ? Long.MAX_VALUE : this.max;
        final long rhsMin = rhs.min == null ? Long.MIN_VALUE : rhs.min;
        final long rhsMax = rhs.max == null ? Long.MAX_VALUE : rhs.max;
        return thisMin >= rhsMin && thisMax <= rhsMax;
    }

    @Override
    public boolean contains(final cInt rhs) {
        // no array allocation: compute the bounds check inline
        final long thisMin = this.min == null ? Long.MIN_VALUE : this.min;
        final long thisMax = this.max == null ? Long.MAX_VALUE : this.max;
        final long rhsMin = rhs.min == null ? Long.MIN_VALUE : rhs.min;
        final long rhsMax = rhs.max == null ? Long.MAX_VALUE : rhs.max;
        return thisMin <= rhsMin && thisMax >= rhsMax;
    }

    /**
     * The magnitudes the range holds: {@code {-}} is {@code {+}}, {@code {-*}} is {@code {*}}, {@code {??}} is {@code {?}}.
     */
    @Override
    public cInt abs() {
        if (null != this.min && this.min >= 0L)
            return this;
        if (null != this.max && this.max <= 0L)
            return this.neg();
        return cInt.of(0L, null == this.min || null == this.max ? null : Math.max(-this.min, this.max));
    }

    @Override
    public cInt any() {
        return cInt.of(null, (Long) null);
    }

    @Override
    public cInt maybeSome() {
        return cInt.of(0L, null);
    }

    @Override
    public cInt some() {
        return cInt.of(1L, null);
    }

    @Override
    public cInt antiMaybeSome() {
        return cInt.of(null, 0L);
    }

    @Override
    public cInt antiSome() {
        return cInt.of(null, -1L);
    }

    @Override
    public cInt anyMaybe() {
        return cInt.of(-1L, 1L);
    }

    @Override
    public cInt antiMaybe() {
        return cInt.of(-1L, 0L);
    }

    @Override
    public cInt zero() {
        return cInt.of(0L, 0L);
    }

    @Override
    public cInt maybe() {
        return cInt.of(0L, 1L);
    }

    @Override
    public cInt one() {
        return cInt.of(1L, 1L);
    }

    @Override
    public String toString() {
        if (this.isVariable())
            return null != this.minName && this.minName.equals(this.maxName) ? this.minName :
                    (null != this.minName ? this.minName : null == this.min ? "" : "" + this.min) + "," +
                            (null != this.maxName ? this.maxName : null == this.max ? "" : "" + this.max);
        if (this.isAny()) // "anyMaybeSome"
            return "**";
        else if (this.isMaybe())
            return "?";
        else if (this.isSome())
            return "+";
        else if (this.isMaybeSome())
            return "*";
        else if (this.isExact())
            return "" + this.min;
        else if (this.isAnyMaybe())
            return "??";
        else if (this.isAntiMaybe())
            return "-?";
        else if (this.isAntiSome())
            return "-";
        else if (this.isAntiMaybeSome())
            return "-*";
        else
            return (null == this.min ? "" : this.min) + "," + (null == this.max ? "" : this.max);
    }

    @Override
    public int hashCode() {
        // identical to Objects.hash(min, max) without the Object[] allocation; a variable's names count too
        final int bounds = 31 * (31 + (null == this.min ? 0 : this.min.hashCode())) + (null == this.max ? 0 : this.max.hashCode());
        return this.isVariable() ? 31 * bounds + Objects.hash(this.minName, this.maxName) : bounds;
    }

    @Override
    public boolean equals(final Object other) {
        return other instanceof cInt && Objects.equals(this.min, ((cInt) other).min) && Objects.equals(this.max, ((cInt) other).max)
                && Objects.equals(this.minName, ((cInt) other).minName) && Objects.equals(this.maxName, ((cInt) other).maxName);
    }

    /**
     * The total order, for sorting: min first, then max (an unbounded min is -∞, an unbounded max +∞). The order a
     * caller asks about ({@code lt}/{@code gt}/{@code lte}/{@code gte}) is the each-bound order of {@link C}.
     */
    @Override
    public int compareTo(final cInt rhs) {
        final int byMin = Long.compare(null == this.min ? Long.MIN_VALUE : this.min,
                null == rhs.min ? Long.MIN_VALUE : rhs.min);
        return 0 != byMin ? byMin :
                Long.compare(null == this.max ? Long.MAX_VALUE : this.max, null == rhs.max ? Long.MAX_VALUE : rhs.max);
    }
}
