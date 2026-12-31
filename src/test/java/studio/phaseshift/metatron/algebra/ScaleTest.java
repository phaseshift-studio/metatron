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
                    // operands of one scale meet in one unit
                    "hour::1.0.eq(minute::60.0)                               % true",
                    "millis::1500.0.plus(second::1.0)                         % millis::2500.0",
                    // a value of another scale is refused: by a cast, as an operand and in a sort
                    "hour::1.0.as(meter::T)                                   % <ERROR>",
                    "kB::1.0.as(second::T)                                    % <ERROR>",
                    "hour::1.0.eq(meter::1.0)                                 % false",
                    "hour::1.0.plus(meter::1.0)                               % <ERROR>",
                    "{hour::1.0,meter::1.0}.order()                           % <ERROR>",
                    // normalize: the largest sibling that measures the quantity at 2 or more, else the smallest
                    "hour::0.0244.normalize()                                 % second::87.84",
                    "millis::87840.0.normalize()                              % second::87.84",
                    "hour::1.5.normalize()                                    % minute::90.0",
                    "minute::90.0.normalize()                                 % minute::90.0",
                    "nanos::0.5.normalize()                                   % nanos::0.5",
                    "kB::1.5.normalize()                                      % bB::1536.0",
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
     * the first declaration on its path that does, and names the type whose algebra it carries. A read the writer edited
     * and wrote back keeps only what the edit changed, so the algebra stays the ancestor's: an order declared on the
     * ancestor later reaches the unit.
     */
    @Test
    @TestData(value = {"import(/m/math)"})
    public void aUnitReadsTheAlgebraOnItsPathBesideItsScale() {
        ObjmtronSerializer.parse("real::T@/scales/measure").apply();
        ObjmtronSerializer.parse("/scales/measure::T@/scales/unit").apply();
        final fURI measure = f("/scales/measure").addQ(DECQ);
        final fURI unit = f("/scales/unit").addQ(DECQ);
        try {
            ObjmtronSerializer.parse(
                    "/scales/measure?decq -> decs::[obj=>/scales/measure::T,theory=>[poset=>poset_theory::[order=>id()]]]").apply();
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
            // the edited read is written back: its scale changed, its algebra did not
            final Map<Obj, Obj> edited = new LinkedHashMap<>(read.jvm());
            edited.put(uri(SCALE), ObjmtronSerializer.parse("[/scales/scale=>[factor=>2.0]]").apply());
            Machine.write(unit, rec(edited, DECS_TID, null));
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/scales/unit?decq.>>scale", "[/scales/scale=>[factor=>2.0]]");
            // so the measure's new order reaches the unit, which stored no copy of the old one
            Machine.write(measure, noobj());
            ObjmtronSerializer.parse(
                    "/scales/measure?decq -> decs::[obj=>/scales/measure::T,theory=>[poset=>poset_theory::[order=>neg()]]]").apply();
            AbstractMetatronTest.checkCodeParseApply(LOG, "{/scales/unit::1.0,/scales/unit::2.0}.order()",
                                                     "[/scales/unit::2.0,/scales/unit::1.0]");
        } finally {
            Machine.write(unit, noobj());
            Machine.write(measure, noobj());
        }
    }

    /**
     * A UNIT DECLARED IN MTRON MEASURES AS JAVA'S DO: a week declared on the time scale converts, compares and normalizes
     * among the time units. A read written back declares nothing new, a factor that is not positive is refused, and a
     * clear withdraws the unit.
     */
    @Test
    @TestData(value = {"import(/m/math)"})
    public void aUnitDeclaredInMtronMeasuresAsJavasDo() {
        ObjmtronSerializer.parse("/m/math/time::T@/scales/week").apply();
        final fURI week = f("/scales/week").addQ(DECQ);
        try {
            ObjmtronSerializer.parse(
                    "/scales/week?decq -> decs::[obj=>/scales/week::T,scale=>[/m/math/time=>[factor=>604800000000000.0]]]").apply();
            AbstractMetatronTest.checkCodeParseApply(LOG, "day::14.0.as(/scales/week::T)", "/scales/week::2.0");
            AbstractMetatronTest.checkCodeParseApply(LOG, "/scales/week::1.0.eq(hour::168.0)", "true");
            AbstractMetatronTest.checkCodeParseApply(LOG, "day::21.0.normalize()", "/scales/week::3.0");
            final Obj read = Machine.read(week);
            Machine.write(week, read);
            assertEquals(read, Machine.read(week), "a read written back declares nothing new");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                    "/scales/week?decq -> decs::[obj=>/scales/week::T,scale=>[/m/math/time=>[factor=>-1.0]]]", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "day::14.0.as(/scales/week::T)", "/scales/week::2.0");
        } finally {
            Machine.write(week, noobj());
        }
        // withdrawn, the week is no sibling of a day
        AbstractMetatronTest.checkCodeParseApply(LOG, "day::21.0.normalize()", "day::21.0");
    }

    /**
     * A TIME IS MEASURED IN MILLISECONDS FROM THE DECLARATIONS ALONE ({@link mathInstSet#millis}): no type is read or
     * built, so a peer that has not imported /m/math still waits a timeout in seconds. A value in no unit, or of another
     * scale, is as it stands.
     */
    @Test
    public void aTimeIsMeasuredInMillisecondsFromTheDeclarations() {
        assertEquals(120_000.0d, mathInstSet.millis(real(120.0d, MATH_SECOND_TID, null)));
        assertEquals(1.5d, mathInstSet.millis(real(1_500_000.0d, MATH_NANOS_TID, null)));
        assertEquals(7.0d, mathInstSet.millis(real(7.0d)));
        assertEquals(3.0d, mathInstSet.millis(real(3.0d, MATH_METER_TID, null)));
    }
}
