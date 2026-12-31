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
import studio.phaseshift.metatron.isa.m.type.TypeGraph;
import studio.phaseshift.metatron.util.MTronException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
 * units convert when they share a scale, and a value of a scale the target does not measure on is refused.
 * <p>
 * The arithmetic is decimal, from each number's shortest decimal form, and a conversion is rounded once, from a 34-digit
 * quotient. With a base that makes every factor whole (lengths in micrometers, temperatures in ninths of a kelvin), a
 * quotient that terminates is exact: {@code celsius::100.0} is {@code fahrenheit::212.0}, and {@code foot::1.0} is
 * {@code meter::0.3048}.
 * <p>
 * The units are declarations, read where they are written. A {@code ?decq} write declares or withdraws a unit for the
 * boot's life ({@link #evict}), at an absolute address, as a frame answers a relative name with its binding. Java
 * declares its units as it builds their types ({@code TypeBuilder.scale}), and they are kept for the JVM's life, the one
 * table of units, as {@code PendingWrites} keeps what the builders staged: a value is measured where no type is read, so
 * a peer that has not imported the units' instruction set still waits a timeout in seconds ({@code mathInstSet.millis}).
 * A type that refines a unit measures in that unit, as it reads that unit's declaration. A unit measures reals.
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
         * whether this step's unit and {@code other}'s count from one zero, where only a factor relates them
         */
        public boolean sharesZero(final Step other) {
            return 0 == this.offset.multiply(this.factor).compareTo(other.offset.multiply(other.factor));
        }

        /**
         * {@code value} in this step's unit, measured in {@code target}'s: to the base and back, multiplied before it is
         * divided, so the one rounding is the quotient's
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
     * the unit a type that declares none measures in, the unit it refines or none, and the generation of the type graph
     * it was read at: a type redefined since measures again ({@link #unit(Type)})
     */
    private record Measure(Unit unit, long generation) {
    }

    /**
     * the most types a traversal to the unit a type refines passes, as a path that returns to a type it passed never
     * ends
     */
    private static final int MAX_HOPS = 64;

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
     * what each absolute type that declares no unit measures in, by vid ({@link #unit(Type)})
     */
    private static final Map<fURI, Measure> MEASURES = new ConcurrentHashMap<>();

    /**
     * the count of declarations received, so a traversal one overlapped does not memoize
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
     * THE {@code scale} FACET a declaration states for {@code steps}: {@code [<scale>=>[factor=>f]]}, with the offset
     * where the unit's zero is not the scale's.
     */
    public static Rec facet(final Map<fURI, Step> steps) {
        final Map<Obj, Obj> scales = new LinkedHashMap<>();
        steps.forEach((scale, step) -> {
            final Map<Obj, Obj> fields = new LinkedHashMap<>();
            fields.put(uri(FACTOR), real(step.factor().doubleValue()));
            if (!step.ratio())
                fields.put(uri(OFFSET), real(step.offset().doubleValue()));
            scales.put(uri(scale), rec(fields));
        });
        return rec(scales);
    }

    /**
     * A DECLARATION'S SCALES ARE ITS FACTORS (the {@code ?decq} admitting hook): a declaration that states a scale is
     * about a type of reals, and states it as {@code [<scale>=>[factor=>f,offset=>o]]}, every factor positive and every
     * number finite, or is refused. An int counts, and a unit of ints would be labeled where it must be measured.
     */
    public static Obj validate(final Rec declaration) {
        final Obj scales = declaration.atDirect(uri(SCALE));
        if (scales.isNoObj())
            return noobj();
        final Obj named = declaration.atDirect(uri(OBJ));
        if (!named.isType() || !REAL_TID.basePath().equals(named.asType().baseTypeID().basePath()))
            return fail(MTronException.of("a unit measures reals, and %s is no type of reals", named));
        return null != steps(scales) ? noobj() :
                fail(MTronException.of("a scale is [<scale>=>[factor=>real,offset=>real]], its factor positive: %s",
                                       scales));
    }

    /**
     * {@code type} measures on the scales {@code steps} names: declared as Java builds the type, for the JVM's life.
     */
    public static void declare(final Type type, final Map<fURI, Step> steps) {
        final fURI vid = type.vid().basePath();
        final Unit unit = new Unit(vid, type.tid().basePath(), Collections.unmodifiableMap(new LinkedHashMap<>(steps)));
        if (!unit.equals(BUILT.put(vid, unit)))
            declared();
    }

    /**
     * A {@code ?decq} DECLARATION WRITTEN TO {@code address} ({@code QCollection.EVICT}): a declaration that states a
     * scale declares its type a unit, and any other, or a clear, withdraws the unit it declared. The type it refines is
     * the declaration's obj's, or the one at the address. A relative address declares nothing: its unit would be every
     * machine's.
     */
    public static void evict(final fURI address, final Obj declaration) {
        final fURI vid = address.basePath();
        if (!vid.isAbsolute())
            return;
        final Map<fURI, Step> steps = declaration.isRec() ? steps(declaration.asRec().atDirect(uri(SCALE))) : null;
        final Unit unit = null == steps ? null : new Unit(vid, parent(vid, declaration.asRec().atDirect(uri(OBJ))), steps);
        final Unit previous = null == unit ? DECLARED.remove(vid) : DECLARED.put(vid, unit);
        // most declarations state no scale (an instruction's claims), and a mount publishes its units again: only a unit
        // declared, changed or withdrawn changes what a type measures in
        if (!Objects.equals(previous, unit))
            declared();
    }

    /**
     * the type a unit at {@code vid} refines, read from the type its declaration names, else from the one at its address
     */
    private static fURI parent(final fURI vid, final Obj named) {
        final Obj type = named.isType() && vid.equals(named.asType().vidOrTid().basePath()) ?
                named : Machine.loaded() ? Machine.read(vid) : noobj();
        return type.isType() ? type.asType().tid().basePath() : null;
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

    /**
     * the count of unit declarations received: what a unit measures in may have changed since it last moved
     */
    public static long declarations() {
        return DECLARATIONS.get();
    }

    /**
     * whether two units measure on one scale, so a value of one converts into the other
     */
    public static boolean shareScale(final Unit one, final Unit other) {
        for (final fURI scale : one.steps().keySet())
            if (other.steps().containsKey(scale))
                return true;
        return false;
    }

    // ============================ the units ============================

    private static Unit registered(final fURI vid) {
        final Unit declared = DECLARED.get(vid);
        return null != declared ? declared : BUILT.get(vid);
    }

    /**
     * the generation of the current machine's type graph, which a type's write moves
     */
    private static long generation() {
        return Machine.loaded() ? Machine.current().memory().typeGraph().generation() : 0L;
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
        final long generation = generation();
        final Measure measured = MEASURES.get(vid);
        if (null != measured && generation == measured.generation())
            return measured.unit();
        final long declarations = DECLARATIONS.get();
        final Unit found = refined(type.parentType(), 0);
        // a relative vid names a machine's own type, so only an absolute one is memoized, and a traversal a declaration
        // overlapped is not, or it could restore what that declaration cleared; nor is one while the type graph records
        // no generation (TypeGraph.memoizes)
        if (vid.isAbsolute() && TypeGraph.memoizes() && declarations == DECLARATIONS.get()) {
            final Measure memo = new Measure(found, generation);
            MEASURES.put(vid, memo);
            if (declarations != DECLARATIONS.get())
                MEASURES.remove(vid, memo);
        }
        return found;
    }

    /**
     * the unit the first type from {@code at} up its path declares, else null: the traversal ends at a base type, at the
     * root, and after {@link #MAX_HOPS} types
     */
    private static Unit refined(final Type at, final int hops) {
        if (hops >= MAX_HOPS || !at.hasVID() || at.isBaseType())
            return null;
        final Unit unit = registered(at.vid().basePath());
        return null != unit ? unit : refined(at.parentType(), hops + 1);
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
        final Measure measured = MEASURES.get(vid);
        if (null != measured && generation() == measured.generation())
            return measured.unit();
        final Obj type = Machine.read(vid);
        return type.isType() ? unit(type.asType()) : null;
    }

    // ============================ measuring ============================

    /**
     * A VALUE IN THE TARGET'S UNIT (a cast, a construction and a retag measure here first, {@code Obj.Helper.construct}):
     * {@code value} as it is, for the target to name, when it is no real, the target measures in no unit, or the value
     * is in none (a literal states its unit) or in the target's; the value measured in the target's unit when the two
     * share a scale, still labeled by its own, for the target's constructor and name; and a fail when they share none.
     */
    public static Obj convert(final Obj value, final Type target) {
        if (!value.isReal())
            return value;
        final Unit to = unit(target);
        if (null == to)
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
     * NO MIXED UNITS ON AN INTERVAL SCALE (Marko, 2026-12-31): whether {@code operand}, an operand of arithmetic on a
     * value of {@code lhs}, is in a unit of {@code lhs}'s scale that counts from another zero. Only differences add on an
     * interval scale, and a value carries no mark of being one, so 20 degrees celsius plus 10 kelvin has no one sum,
     * where 20 plus 10 degrees celsius, or plus a bare 10.0, is real arithmetic. Two units with one zero relate by a
     * factor alone and mix, as every pair of a ratio scale does.
     */
    public static boolean mixesUnits(final Obj operand, final Type lhs) {
        if (!operand.isReal())
            return false;
        final Unit to = unit(lhs);
        if (null == to)
            return false;
        final Unit from = unit(operand.tid());
        if (null == from || from.vid().equals(to.vid()))
            return false;
        for (final Map.Entry<fURI, Step> scale : to.steps().entrySet()) {
            final Step step = from.steps().get(scale.getKey());
            if (null != step)
                return !step.sharesZero(scale.getValue());
        }
        return false;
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
     * A VALUE IN ITS MOST READABLE UNIT (Marko, 2026-12-30): the largest of its unit's siblings, the units of its scale
     * that refine the type its unit refines, that measures it at 2 or more, else the smallest. So a quantity
     * normalizes to one value whatever unit it is written in: {@code hour::0.0244} and {@code millis::87840.0} are both
     * {@code second::87.84}, and {@code hour::1.5} is {@code minute::90.0}. The value is new, keeps its count and is
     * written nowhere. A value in no unit, a zero, an infinity and a value on an interval scale (a temperature) are as
     * they are.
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
        final List<Unit> siblings = siblings(from, scale.getKey());
        final Unit to = siblings.stream()
                .filter(sibling -> Math.abs(scale.getValue().to(value.realValue(), sibling.steps().get(scale.getKey())))
                        >= 2.0d)
                .reduce((smaller, larger) -> larger)
                .orElse(siblings.getFirst());
        if (to.vid().equals(from.vid()))
            return value;
        // the count is the value's, its span and its point, as its base type keeps them (Obj.baseTypeID)
        return value.clone().self(scale.getValue().to(value.realValue(), to.steps().get(scale.getKey())),
                                  to.vid().s(value.tid().s()).p(value.tid().p()), null);
    }

    /**
     * the units of {@code scale}, related by their factors alone, that refine what {@code unit} refines (it among them),
     * from the smallest
     */
    private static List<Unit> siblings(final Unit unit, final fURI scale) {
        final Map<fURI, Unit> units = new HashMap<>(BUILT);
        units.putAll(DECLARED);
        return units.values().stream()
                .filter(sibling -> Objects.equals(sibling.parent(), unit.parent()))
                .filter(sibling -> sibling.steps().containsKey(scale) && sibling.steps().get(scale).ratio())
                .sorted(Comparator.comparing(sibling -> sibling.steps().get(scale).factor()))
                .toList();
    }
}
