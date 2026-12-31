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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.Tokens.SCALE;
import static studio.phaseshift.metatron.Tokens.THEORY;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DECQ;
import static studio.phaseshift.metatron.furi.q.QCollection.DECS_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_HOUR_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_METER_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_NANOS_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_SECOND_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * SCALES (Marko, 2026-12-30): a unit declares its step on a scale in its {@code ?decq}
 * ({@code scale=>[<scale>=>[factor=>f,offset=>o]]}), and a cast, a construction and a retag measure a value of another
 * unit on that scale in its own. A value of another scale is refused, normalize reads the quantity and never its unit,
 * and a unit declared in mtron measures as Java's do.
 */
public class ScaleTest extends AbstractMetatronTest {

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"import(/m/math)"}, oneTime = true)
    @CsvSource(
            value = {
                    // a unit measures a value of another unit on its scale in its own, and labels a value in no unit
                    "hour::1.5.as(minute::T)                                  % minute::90.0",
                    "foot::1.0.as(meter::T)                                   % meter::0.3048",
                    "kB::1.5.as(bB::T)                                        % bB::1536.0",
                    "5.0.as(second::T)                                        % second::5.0",
                    // operands of one scale meet in one unit, a bare real is labeled, and two units of an interval
                    // scale do not mix in arithmetic
                    "hour::1.0.eq(minute::60.0)                               % true",
                    "millis::1500.0.plus(second::1.0)                         % millis::2500.0",
                    "hour::24.0.plus(2.0)                                     % hour::26.0",
                    "celsius::20.0.eq(kelvin::293.15)                         % true",
                    "celsius::20.0.plus(kelvin::10.0)                         % <ERROR>",
                    // a value of another scale is refused: by a cast, as an operand and in a sort
                    "hour::1.0.as(meter::T)                                   % <ERROR>",
                    "kB::1.0.as(second::T)                                    % <ERROR>",
                    "hour::1.0.eq(meter::1.0)                                 % false",
                    "hour::1.0.plus(meter::1.0)                               % <ERROR>",
                    "{hour::1.0,meter::1.0}.order()                           % <ERROR>",
                    // and so is a value in no unit that another type names, on either side: a currency is no hour,
                    // and no time in no unit is one
                    "hour::1.0.plus(usd::5.0)                                 % <ERROR>",
                    "usd::5.0.eq(hour::5.0)                                   % false",
                    "/m/math/time::5.0.gt(hour::1.0)                          % false",
                    "hour::1.0.lt(/m/math/time::5.0)                          % false",
                    // normalize: the largest sibling that measures the quantity at 2 or more, else the smallest
                    "hour::0.0244.normalize()                                 % second::87.84",
                    "millis::87840.0.normalize()                              % second::87.84",
                    "hour::1.5.normalize()                                    % minute::90.0",
                    "minute::90.0.normalize()                                 % minute::90.0",
                    "nanos::0.5.normalize()                                   % nanos::0.5",
                    "kB::1.5.normalize()                                      % bB::1536.0",
                    "{2}hour::1.5.normalize()                                 % {2}minute::90.0",
                    // a sibling refines what the unit refines: an inch normalizes among the imperial units
                    "inch::30.0.normalize()                                   % foot::2.5",
                    // a zero, a value in no unit and a temperature are as they are
                    "mm::0.0.normalize()                                      % mm::0.0",
                    "5.0.normalize()                                          % 5.0",
                    "celsius::25.0.normalize()                                % celsius::25.0",
                    // a unit's declaration states its scale beside the algebra it inherits
                    "*/m/math/time/millis?decq.>>scale                        % [/m/math/time=>[factor=>1000000.0]]",
                    "*/m/math/temperature/celsius?decq.>>scale                % [/m/math/temperature=>[factor=>9.0,offset=>273.15]]",
                    "*/m/math/time/millis?decq.>>theory.eq(*/m/real?decq.>>theory) % true",
                    "*/m/math/time?decq.eq(*/m/real?decq)                     % true",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testUnitsMeasureOnTheirScale(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A UNIT READS THE ALGEBRA ON ITS PATH BESIDE ITS SCALE: its {@code ?decq} merges each facet it does not declare from
     * the first declaration on its path that does, and names the type whose algebra it carries. A read written back
     * stores nothing, and a read the writer edited keeps only what the edit changed, so after either the algebra is
     * still the ancestor's: an order declared on the ancestor later reaches the unit.
     */
    @Test
    @TestData(value = {"import(/m/math)"})
    public void aUnitReadsTheAlgebraOnItsPathBesideItsScale() {
        ObjmtronSerializer.parse("real::T@/scales/measure").apply();
        ObjmtronSerializer.parse("/scales/measure::T@/scales/unit").apply();
        final fURI measure = f("/scales/measure").addQ(DECQ);
        final fURI unit = f("/scales/unit").addQ(DECQ);
        try {
            this.order(measure, "id()");
            ObjmtronSerializer.parse(
                    "/scales/unit?decq -> decs::[obj=>/scales/unit::T,scale=>[/scales/scale=>[factor=>1.0]]]").apply();
            final Rec read = Machine.read(unit).asRec();
            final Obj inherited = Machine.read(measure).asRec().atDirect(uri(THEORY));
            final Obj theory = read.atDirect(uri(THEORY));
            final Obj named = read.atDirect(uri(OBJ));
            assertEquals(inherited, theory, "the unit reads the measure's algebra beside its own scale, got " + read);
            assertEquals(f("/scales/measure"), named.asType().vid().basePath(),
                         "named by the type whose algebra it carries, got " + read);
            AbstractMetatronTest.checkCodeParseApply(LOG, "{/scales/unit::2.0,/scales/unit::1.0}.order()",
                                                     "[/scales/unit::1.0,/scales/unit::2.0]");
            // the read written back as it is stores nothing, so the measure's next order reaches the unit
            Machine.write(unit, read);
            this.order(measure, "neg()");
            AbstractMetatronTest.checkCodeParseApply(LOG, "{/scales/unit::1.0,/scales/unit::2.0}.order()",
                                                     "[/scales/unit::2.0,/scales/unit::1.0]");
            // the read edited and written back keeps its new scale, and its algebra is still the measure's
            final Map<Obj, Obj> edited = new LinkedHashMap<>(Machine.read(unit).asRec().jvm());
            edited.put(uri(SCALE), ObjmtronSerializer.parse("[/scales/scale=>[factor=>2.0]]").apply());
            Machine.write(unit, rec(edited, DECS_TID, null));
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/scales/unit?decq.>>scale", "[/scales/scale=>[factor=>2.0]]");
            this.order(measure, "id()");
            AbstractMetatronTest.checkCodeParseApply(LOG, "{/scales/unit::2.0,/scales/unit::1.0}.order()",
                                                     "[/scales/unit::1.0,/scales/unit::2.0]");
        } finally {
            Machine.write(unit, noobj());
            Machine.write(measure, noobj());
        }
    }

    /**
     * the measure declares a poset whose order is {@code order}, in place of the one it declared
     */
    private void order(final fURI measure, final String order) {
        Machine.write(measure, noobj());
        ObjmtronSerializer.parse("/scales/measure?decq -> decs::[obj=>/scales/measure::T,theory=>[poset=>poset_theory::[order=>"
                                         + order + "]]]").apply();
    }

    /**
     * A UNIT DECLARED IN MTRON MEASURES AS JAVA'S DO: a week declared on the time scale converts, compares and normalizes
     * among the time units. A factor that is not positive is refused, a unit of ints is refused (a unit measures reals,
     * and an int would be labeled where it must be measured), and a clear withdraws the unit. How two operands meet is
     * decided once per pair of types and decided again when a unit is declared or withdrawn.
     */
    @Test
    @TestData(value = {"import(/m/math)"})
    public void aUnitDeclaredInMtronMeasuresAsJavasDo() {
        ObjmtronSerializer.parse("/m/math/time::T@/scales/week").apply();
        ObjmtronSerializer.parse("int::T@/scales/cents").apply();
        final fURI week = f("/scales/week").addQ(DECQ);
        // a time in no unit is no hour: the two never meet
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/week::1.0.eq(hour::168.0)", "false");
        try {
            ObjmtronSerializer.parse(
                    "/scales/week?decq -> decs::[obj=>/scales/week::T,scale=>[/m/math/time=>[factor=>604800000000000.0]]]").apply();
            AbstractMetatronTest.checkCodeParseApply(LOG, "day::14.0.as(/scales/week::T)", "/scales/week::2.0");
            AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/week::1.0.eq(hour::168.0)", "true");
            AbstractMetatronTest.checkCodeParseApply(LOG, "day::21.0.normalize()", "/scales/week::3.0");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                    "/scales/week?decq -> decs::[obj=>/scales/week::T,scale=>[/m/math/time=>[factor=>-1.0]]]", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "day::14.0.as(/scales/week::T)", "/scales/week::2.0");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                    "/scales/cents?decq -> decs::[obj=>/scales/cents::T,scale=>[/scales/money=>[factor=>1.0]]]", "<ERROR>");
        } finally {
            Machine.write(week, noobj());
        }
        // withdrawn, the week is no sibling of a day, and the operands decided while it was a unit meet no more
        AbstractMetatronTest.checkCodeParseApply(LOG, "day::21.0.normalize()", "day::21.0");
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/week::1.0.eq(hour::168.0)", "false");
    }

    /**
     * A REFINEMENT MEASURES IN THE UNIT IT REFINES, named absolutely or relatively, and a type redefined measures in the
     * unit its new definition refines, not in the one it was read to measure in before: an operand of it meets an hour
     * once it refines one. Two refinements of one unit meet where one value is the other's member.
     */
    @Test
    @TestData(value = {"import(/m/math)"})
    public void aRefinementMeasuresInTheUnitItRefines() {
        ObjmtronSerializer.parse("/m/math/time/hour::T[?>0.0]@/scales/shift").apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, "minute::90.0.as(/scales/shift::T)", "/scales/shift::1.5");
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/shift::0.025.normalize()", "second::90.0");
        AbstractMetatronTest.checkCodeParseApply(LOG, "minute::-90.0.as(/scales/shift::T)", "<ERROR>");
        ObjmtronSerializer.parse("/m/math/time/hour::T@lap").apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, "minute::90.0.as(lap::T)", "lap::1.5");
        ObjmtronSerializer.parse("real::T@/scales/span").apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, "5.0.as(/scales/span::T)", "/scales/span::5.0");
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/span::5.0.eq(hour::5.0)", "false");
        ObjmtronSerializer.parse("/scales/span -> noobj").apply();
        ObjmtronSerializer.parse("/m/math/time/hour::T@/scales/span").apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, "minute::90.0.as(/scales/span::T)", "/scales/span::1.5");
        // the meeting decided while the span measured in no unit is decided again for the type redefined
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/span::5.0.eq(hour::5.0)", "true");
        // two refinements of one unit meet as two types of one carrier do: where one value is the other's member
        ObjmtronSerializer.parse("/m/math/time/hour::T[?<0.0]@/scales/debt").apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/shift::1.0.gt(/scales/span::0.5)", "true");
        AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/shift::1.0.gt(/scales/debt::-1.0)", "false");
    }

    /**
     * A UNIT ON TWO SCALES converts by the scale it shares with the other unit: a beat is half a second on the time
     * scale and a quarter of a bar on a music scale.
     */
    @Test
    @TestData(value = {"import(/m/math)"})
    public void aUnitOnTwoScalesConvertsByTheScaleItShares() {
        ObjmtronSerializer.parse("/m/math/time::T@/scales/beat").apply();
        ObjmtronSerializer.parse("real::T@/scales/bar").apply();
        final fURI beat = f("/scales/beat").addQ(DECQ);
        final fURI bar = f("/scales/bar").addQ(DECQ);
        try {
            ObjmtronSerializer.parse("/scales/beat?decq -> decs::[obj=>/scales/beat::T,scale=>[/m/math/time=>[factor=>500000000.0],/scales/music=>[factor=>1.0]]]").apply();
            ObjmtronSerializer.parse("/scales/bar?decq -> decs::[obj=>/scales/bar::T,scale=>[/scales/music=>[factor=>4.0]]]").apply();
            AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/beat::4.0.as(second::T)", "second::2.0");
            AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/bar::1.0.as(/scales/beat::T)", "/scales/beat::4.0");
            AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/bar::1.0.as(second::T)", "<ERROR>");
        } finally {
            Machine.write(beat, noobj());
            Machine.write(bar, noobj());
        }
    }

    /**
     * A TIME IS MEASURED IN MILLISECONDS FROM THE DECLARATIONS ALONE ({@link mathInstSet#millis}): no type is read or
     * built, so a peer that has not imported /m/math still waits a timeout in seconds. A value in no unit, or of another
     * scale, is as it stands, and so are a not-a-number and an infinity, which no decimal holds.
     */
    @Test
    public void aTimeIsMeasuredInMillisecondsFromTheDeclarations() {
        assertEquals(120_000.0d, mathInstSet.millis(real(120.0d, MATH_SECOND_TID, null)));
        assertEquals(1.5d, mathInstSet.millis(real(1_500_000.0d, MATH_NANOS_TID, null)));
        assertEquals(7.0d, mathInstSet.millis(real(7.0d)));
        assertEquals(3.0d, mathInstSet.millis(real(3.0d, MATH_METER_TID, null)));
        assertEquals(Double.POSITIVE_INFINITY, mathInstSet.millis(real(Double.POSITIVE_INFINITY, MATH_SECOND_TID, null)));
        assertEquals(Double.NaN, mathInstSet.millis(real(Double.NaN, MATH_SECOND_TID, null)));
        final Obj forever = real(Double.POSITIVE_INFINITY, MATH_HOUR_TID, null);
        assertEquals(forever, Scale.normalize(forever), "an infinity has no more readable unit");
    }
}
