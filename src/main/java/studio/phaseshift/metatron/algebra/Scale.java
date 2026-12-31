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

package studio.phaseshift.metatron.algebra;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.util.MTronException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * SCALES (Marko, 2026-12-30): the units of a quantity, each a step from the scale's base unit. A UNIT is a type that
 * declares, in its {@code ?decq}, the scales it measures on and its step on each: its {@code factor}, the base units one
 * of it holds, and its {@code offset}, how far its zero lies above the scale's zero, in its own steps. A millisecond
 * holds a million nanoseconds ({@code scale=>[/m/math/time=>[factor=>1000000.0]]}), and a degree celsius holds nine
 * ninths of a kelvin, its zero 273.15 degrees above absolute zero
 * ({@code scale=>[/m/math/temperature=>[factor=>9.0,offset=>273.15]]}). A value goes to the base by
 * {@code base = (value + offset) * factor} and comes back by {@code value = base / factor - offset}: a ratio scale (time,
 * length, data size) relates its units by factors alone, an interval scale (temperature) by factors and offsets. Two
 * units convert when they share a scale, and a value is refused by a unit of a scale it does not measure on.
 * <p>
 * The arithmetic is decimal, from each number's shortest decimal form, so a base that makes every factor whole (lengths in
 * micrometers, temperatures in ninths of a kelvin) converts exactly whatever a person writes in decimals:
 * {@code celsius::100.0} is {@code fahrenheit::212.0}, and {@code foot::1.0} is {@code meter::0.3048}.
 * <p>
 * The units are declarations, read where they are written: Java declares its units as it builds their types
 * ({@code TypeBuilder.scale}), for the JVM's life, and a {@code ?decq} write declares or withdraws one for the boot's
 * life ({@link #evict}). A type that refines a unit measures in that unit, as it reads that unit's declaration.
 */
public final class Scale {

    private Scale() {
    }

    /**
     * A unit's STEP on a scale: {@code base = (value + offset) * factor}.
     */
    public record Step(BigDecimal factor, BigDecimal offset) {

        /**
         * whether the step relates by its factor alone, as the units of a ratio scale do
         */
        public boolean ratio() {
            return 0 == this.offset.signum();
        }

        /**
         * {@code value} in this step's unit, measured in {@code target}'s: to the base and back, multiplied before it is
         * divided, so a whole factor loses nothing
         */
        public double to(final double value, final Step target) {
            if (this.equals(target))
                return value;
            if (!Double.isFinite(value))
                return (value + this.offset.doubleValue()) * this.factor.doubleValue() / target.factor.doubleValue()
                        - target.offset.doubleValue();
            return BigDecimal.valueOf(value)
                    .add(this.offset)
                    .multiply(this.factor)
                    .divide(target.factor, MathContext.DECIMAL128)
                    .subtract(target.offset)
                    .doubleValue();
        }
    }

    /**
     * A UNIT: the type that measures ({@code vid}), the type it refines ({@code parent}), whose units are its siblings,
     * and its step on each scale it measures on.
     */
    public record Unit(fURI vid, fURI parent, Map<fURI, Step> steps) {
    }

    /**
     * the units Java declared as it built their types, by vid, for the JVM's life
     */
    private static final Map<fURI, Unit> BUILT = new ConcurrentHashMap<>();

    /**
     * the units a {@code ?decq} write declared, by vid, for the boot's life: one declared again over a built unit is
     * read in its place
     */
    private static final Map<fURI, Unit> DECLARED = new ConcurrentHashMap<>();

    /**
     * the unit a type measures in that declares none, by vid: the unit it refines, or none ({@link #unit(Type)})
     */
    private static final Map<fURI, Optional<Unit>> MEASURES = new ConcurrentHashMap<>();

    /**
     * the count of declarations received, so a walk one overlapped does not memoize
     */
    private static final AtomicLong DECLARATIONS = new AtomicLong();

    // ============================ the declarations ============================

    /**
     * the scales a declaration states, {@code [<scale>=>[factor=>f,offset=>o]]}, as steps; null when it states them
     * otherwise: a scale is named by a uri, a factor is a positive number and an offset is a number
     */
    private static Map<fURI, Step> steps(final Obj scales) {
        if (!scales.isRec() || scales.asRec().jvm().isEmpty())
            return null;
        final Map<fURI, Step> steps = new LinkedHashMap<>();
        for (final Map.Entry<Obj, Obj> scale : scales.asRec().jvm().entrySet()) {
            if (!scale.getKey().isUri() || !scale.getValue().isRec())
                return null;
            final BigDecimal factor = number(scale.getValue().asRec().atDirect(uri(FACTOR)));
            final Obj offset = scale.getValue().asRec().atDirect(uri(OFFSET));
            final BigDecimal zero = offset.isNoObj() ? BigDecimal.ZERO : number(offset);
            if (null == factor || null == zero || factor.signum() <= 0)
                return null;
            steps.put(scale.getKey().uriValue(), new Step(factor, zero));
        }
        return steps;
    }

    /**
     * a finite int or real as a decimal, else null
     */
    private static BigDecimal number(final Obj number) {
        if (number.isInt())
            return BigDecimal.valueOf(number.intValue());
        if (!number.isReal() || !Double.isFinite(number.realValue()))
            return null;
        return BigDecimal.valueOf(number.realValue());
    }

    /**
     * THE {@code scale} FACET a declaration states for {@code steps}, each a scale's factor and offset:
     * {@code [<scale>=>[factor=>f]]}, with the offset where the unit's zero is not the scale's.
     */
    public static Rec facet(final Map<fURI, double[]> steps) {
        final Map<Obj, Obj> scales = new LinkedHashMap<>();
        steps.forEach((scale, step) -> {
            final Map<Obj, Obj> fields = new LinkedHashMap<>();
            fields.put(uri(FACTOR), real(step[0]));
            if (0.0d != step[1])
                fields.put(uri(OFFSET), real(step[1]));
            scales.put(uri(scale), rec(fields));
        });
        return rec(scales);
    }

    /**
     * A DECLARATION'S SCALES ARE ITS FACTORS (the {@code ?decq} admitting hook): a declaration that states a scale
     * states it as {@code [<scale>=>[factor=>f,offset=>o]]}, every factor positive and every number finite, or is
     * refused.
     */
    public static Obj validate(final Rec declaration) {
        final Obj scales = declaration.atDirect(uri(SCALE));
        return scales.isNoObj() || null != steps(scales) ? noobj() :
                fail(MTronException.of("a scale is [<scale>=>[factor=>real,offset=>real]], its factor positive: %s",
                                       scales));
    }

    /**
     * {@code type} measures on {@code scales} (its {@code scale} facet): declared as Java builds the type, for the
     * JVM's life.
     */
    public static void declare(final Type type, final Rec scales) {
        final Map<fURI, Step> steps = steps(scales);
        if (null == steps)
            throw MTronException.of("a scale is [<scale>=>[factor=>real,offset=>real]], its factor positive: %s", scales);
        final fURI vid = type.vid().basePath();
        final Unit unit = new Unit(vid, type.tid().basePath(), steps);
        if (!unit.equals(BUILT.put(vid, unit)))
            declared();
    }

    /**
     * A {@code ?decq} DECLARATION WRITTEN TO {@code address} ({@code QCollection.EVICT}): a declaration that states a
     * scale declares its type a unit, and any other, or a clear, withdraws the unit it declared. The type it refines is
     * the declaration's obj's, or the one at the address.
     */
    public static void evict(final fURI address, final Obj declaration) {
        final fURI vid = address.basePath();
        final Map<fURI, Step> steps = declaration.isRec() ? steps(declaration.asRec().atDirect(uri(SCALE))) : null;
        final Unit previous;
        final Unit unit;
        if (null == steps) {
            unit = null;
            previous = DECLARED.remove(vid);
        } else {
            final Obj named = declaration.asRec().atDirect(uri(OBJ));
            final Obj type = named.isType() && vid.equals(named.asType().vidOrTid().basePath()) ?
                    named : Machine.loaded() ? Machine.read(vid) : noobj();
            unit = new Unit(vid, type.isType() ? type.asType().tid().basePath() : null, steps);
            previous = DECLARED.put(vid, unit);
        }
        // most declarations state no scale (an instruction's claims), and a mount publishes its units again: only a unit
        // declared, changed or withdrawn changes what a type measures in
        if (!Objects.equals(previous, unit))
            declared();
    }

    /**
     * A BOOT IS A FRESH WORLD ({@code BootLoader.resetMemos}): the units its declarations wrote are forgotten, and the
     * units Java built remain.
     */
    public static void reset() {
        DECLARED.clear();
        declared();
    }

    private static void declared() {
        DECLARATIONS.incrementAndGet();
        MEASURES.clear();
    }

    // ============================ the units ============================

    private static Unit registered(final fURI vid) {
        final Unit declared = DECLARED.get(vid);
        return null != declared ? declared : BUILT.get(vid);
    }

    /**
     * THE UNIT A TYPE MEASURES IN: the one it declares, or, for a type that declares none, the one it refines, else
     * null. A base type measures in none.
     */
    public static Unit unit(final Type type) {
        if (null == type)
            return null;
        final fURI vid = type.vidOrTid().basePath();
        final Unit unit = registered(vid);
        if (null != unit || BASE_TYPES.contains(vid))
            return unit;
        final Optional<Unit> measured = MEASURES.get(vid);
        if (null != measured)
            return measured.orElse(null);
        final long declarations = DECLARATIONS.get();
        Unit found = null;
        final Set<fURI> seen = new HashSet<>();
        for (Type at = type.parentType(); null == found && at.hasVID() && !at.isBaseType()
                && seen.add(at.vid().basePath()); at = at.parentType())
            found = registered(at.vid().basePath());
        // a relative vid names a machine's own type, so only an absolute one is memoized, and a walk a declaration
        // overlapped is not, or it could restore what that declaration cleared
        if (vid.isAbsolute() && declarations == DECLARATIONS.get()) {
            final Optional<Unit> memo = Optional.ofNullable(found);
            MEASURES.put(vid, memo);
            if (declarations != DECLARATIONS.get())
                MEASURES.remove(vid, memo);
        }
        return found;
    }

    /**
     * the unit a value labeled {@code tid} measures in ({@link #unit(Type)}), else null
     */
    public static Unit unit(final fURI tid) {
        if (null == tid)
            return null;
        final fURI vid = tid.basePath();
        final Unit unit = registered(vid);
        if (null != unit || BASE_TYPES.contains(vid) || !Machine.loaded())
            return unit;
        final Optional<Unit> measured = MEASURES.get(vid);
        if (null != measured)
            return measured.orElse(null);
        final Obj type = Machine.read(vid);
        return type.isType() ? unit(type.asType()) : null;
    }

    // ============================ measuring ============================

    /**
     * A VALUE IN THE TARGET'S UNIT (a cast, a construction and a retag measure here first, {@code Obj.Helper.construct}):
     * {@code value} as it is, for the target to name, when the target measures in no unit, or the value in none (a
     * literal states its unit) or in the target's; the value measured in the target's unit when the two share a scale,
     * still labeled by its own, for the target's constructor and name; and a fail when they share none.
     */
    public static Obj convert(final Obj value, final Type target) {
        final Unit to = unit(target);
        if (null == to || !value.isReal())
            return value;
        final Unit from = unit(value.tid());
        if (null == from || from.vid().equals(to.vid()))
            return value;
        for (final Map.Entry<fURI, Step> scale : to.steps().entrySet()) {
            final Step step = from.steps().get(scale.getKey());
            if (null != step)
                return value.clone().self(step.to(value.realValue(), scale.getValue()), value.tid(), value.vid());
        }
        return fail(MTronException.of("%s is no %s: %s and %s share no scale", value, target, from.steps().keySet(),
                                      to.steps().keySet()));
    }

    /**
     * {@code value} measured in {@code unit}, from the declarations alone: no type is built and nothing is written, so a
     * peer that has not imported the unit's instruction set still measures it. A value in no unit, or in a unit of
     * another scale, is as it stands.
     */
    public static double measure(final Obj value, final fURI unit) {
        final double measured = value.realValue();
        final Unit from = unit(value.tid());
        final Unit to = registered(unit.basePath());
        if (null == from || null == to)
            return measured;
        for (final Map.Entry<fURI, Step> scale : to.steps().entrySet()) {
            final Step step = from.steps().get(scale.getKey());
            if (null != step)
                return step.to(measured, scale.getValue());
        }
        return measured;
    }

    /**
     * A VALUE IN ITS MOST READABLE UNIT (Marko, 2026-12-30): the largest of its unit's siblings, the units on its scale
     * that refine the type its unit refines, that measures it at 2 or more, else the smallest. So a quantity
     * normalizes to one value whatever unit it is written in: {@code hour::0.0244} and {@code millis::87840.0} are both
     * {@code second::87.84}, and {@code hour::1.5} is {@code minute::90.0}. The value is new and written nowhere. A value
     * in no unit, a zero, and a value on an interval scale (a temperature) are as they are.
     */
    public static Obj normalize(final Obj value) {
        if (!value.isReal() || !Double.isFinite(value.realValue()) || 0.0d == value.realValue())
            return value;
        final Unit from = unit(value.tid());
        if (null == from)
            return value;
        final Map.Entry<fURI, Step> scale = from.steps().entrySet().iterator().next();
        if (!scale.getValue().ratio())
            return value;
        final Map<fURI, Unit> units = new HashMap<>(BUILT);
        units.putAll(DECLARED);
        Unit largest = null;
        Unit smallest = null;
        for (final Unit sibling : units.values()) {
            final Step step = sibling.steps().get(scale.getKey());
            if (null == step || !step.ratio() || !Objects.equals(sibling.parent(), from.parent()))
                continue;
            if (null == smallest || step.factor().compareTo(smallest.steps().get(scale.getKey()).factor()) < 0)
                smallest = sibling;
            if ((null == largest || step.factor().compareTo(largest.steps().get(scale.getKey()).factor()) > 0)
                    && Math.abs(scale.getValue().to(value.realValue(), step)) >= 2.0d)
                largest = sibling;
        }
        final Unit to = null == largest ? smallest : largest;
        if (null == to || to.vid().equals(from.vid()))
            return value;
        return real(scale.getValue().to(value.realValue(), to.steps().get(scale.getKey())), to.vid(), null);
    }
}
