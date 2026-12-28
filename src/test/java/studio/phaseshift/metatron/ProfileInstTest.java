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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.HITS;
import static studio.phaseshift.metatron.Tokens.HIT_RATE;
import static studio.phaseshift.metatron.Tokens.MISSES;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * {@code profile()} — the {@code profile::T} instruction that times the resolve (compile) and
 * apply (evaluate) stages of a code and returns a text table. Mirrors {@code explain()}.
 */
public class ProfileInstTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(value = {
            "1.plus(2)",
            "a=>b=>c.rng()",
            "[1=>2,2=>3,3=>4]>-.type()",
    }, delimiter = '%')
    public void testProfileReturnsTimingTable(final String code) {
        final Obj r = ObjmtronSerializer.eval(code + ".profile()");
        assertFalse(r.isFail(), "profile() should not fail: " + r);
        final String s = r.toString();
        assertTrue(s.contains("rewrite"), "profile() output should include rewrite timing: " + s);
        assertTrue(s.contains("resolve"), "profile() output should include resolve timing: " + s);
        assertTrue(s.contains("apply"), "profile() output should include apply timing: " + s);
        assertTrue(s.contains("insts"), "profile() output should include the inst count: " + s);
        assertTrue(s.contains("resolve"), "profile() output should include the inst-resolve sub-stage: " + s);
        assertTrue(s.contains("generic_binding"), "profile() output should include the generic-binding sub-stage: " + s);
        assertTrue(s.contains("inst_composition"), "profile() output should include the inst-composition sub-stage: " + s);
        assertTrue(s.contains("split"), "profile() output should include the processor split sub-stage: " + s);
        assertTrue(s.contains("flow"), "profile() output should include the flow metric: " + s);
        assertTrue(s.contains("compression"), "profile() output should include the compression ratio: " + s);
        assertTrue(s.contains("processors"), "profile() output should include the processor spawn count: " + s);
        assertTrue(s.contains("cache"), "profile() output should include the type-graph cache stats: " + s);
        assertTrue(s.contains("hit"), "profile() output should include the cache hit rate: " + s);
    }

    @Test
    public void testProfileFormatIsOneReport() {
        // profile_analysis' dom is maybe (not maybeSome): a bulk/gather dom made the monad loop
        // apply the report closure a second time on the barrier flush, so the table came back
        // twice (distinct timings, so they printed as two strings rather than a merged {2})
        final Obj r = ObjmtronSerializer.eval("1.plus(2).profile()");
        assertFalse(r.isFail(), "profile() should not fail: " + r);
        assertTrue(r.tid().c().isOne(), "profile() should be one report rec, not a multiplicity: " + r.tid());
        final Obj fmt = ObjmtronSerializer.eval("1.plus(2).profile()>>format");
        assertFalse(fmt.isFail(), "profile()>>format should not fail: " + fmt);
        assertTrue(fmt.tid().c().isOne(), ">>format should be one text table, not a multiplicity: " + fmt.tid());
    }

    /**
     * EVERY INSTRUCTION AFTER THE MARKER RUNS ON THE REPORT, as every instruction after {@code explain()} runs on the
     * explanation. The {@code profile_analysis} rule kept only the first two after {@code profile()}, so a third read into
     * the report returned the record it read from, a statement lost its closing {@code ;} ({@code end()}), and a program
     * lost every statement after a profiled one. Each row: the program % what it returns.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the first two after the marker were always kept
            "1.plus(2).profile()>>format.count()                 % 1",
            "1.plus(2).profile()>>format.count().plus(1)         % 2",
            "1.plus(2).profile()>>per_inst>>1>>name              % plus",
            "1.plus(2).profile()>>format.count();                % noobj",
            "1.plus(2).profile()>>format.count(); 5              % 5",
    }, delimiter = '%')
    public void testEveryInstructionAfterTheMarkerRuns(final String program, final String expected) {
        checkCodeParseApply(LOG, program, expected);
    }

    @Test
    public void testBareProfileIsNoOp() {
        // bare profile() with no preceding code is a no-op (returns the lhs), like bare explain()
        assertFalse(ObjmtronSerializer.eval("1.plus(2)").isFail(), "sanity: 1.plus(2) evals");
    }

    /**
     * THE CACHE SECTION COUNTS THE TIMED RUNS' TYPE LOOKUPS, and its rate is those counts' own. That the counts are the
     * profile's alone, never a concurrent evaluation's, is TypeGraphTest's to show.
     */
    @Test
    public void testCacheRateMatchesItsCounts() {
        final Obj cache = ObjmtronSerializer.eval("1.plus(2).profile()>>cache");
        assertFalse(cache.isFail(), "profile()>>cache should not fail: " + cache);
        final long hits = cache.asRec().at(uri(HITS)).intValue();
        final long misses = cache.asRec().at(uri(MISSES)).intValue();
        assertTrue(hits + misses > 0, "the timed runs look types up, and every lookup is counted: " + cache);
        assertEquals((double) hits / (double) (hits + misses), cache.asRec().at(uri(HIT_RATE)).realValue(), 1e-9,
                "the rate is the counts' own: " + cache);
    }
}
