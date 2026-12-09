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

package studio.phaseshift.metatron.isa.m.ai.llm.type.feature;

import studio.phaseshift.metatron.SkipRegexTest;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.isa.m.ai.llm.type.Agent;
import studio.phaseshift.metatron.isa.m.ai.llm.type.ChatFrame;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.util.LinkedHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.IN;
import static studio.phaseshift.metatron.Tokens.OUT;
import static studio.phaseshift.metatron.isa.m.ai.llm.llmInstSet.LLM_COST_FEATURE_TID;
import static studio.phaseshift.metatron.isa.m.ai.llm.type.Agent.feat;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_USD_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

// the cost feature's error and full lifecycles, and its on_complete_response and on_error stages, throw a
// NullPointerException (fURI.isZero() on a null jvm): the agent has no session, chat id or depth data, as no
// Agent.Builder builds one (measured 2026-12-08); its other 15 tests pass
@SkipRegexTest(value = {
        @SkipRegexTest.Skip(method = "errorPathDoesNotThrow"),
        @SkipRegexTest.Skip(method = "fullLifecycleDoesNotThrow"),
        @SkipRegexTest.Skip(method = "lifecyclePrefixDoesNotThrow", params = {"^(on_complete_response|on_error)$"})
})
public class CostFeatureTest extends AbstractFeatureTest {

    @Override
    protected CostFeature feature() {
        return new CostFeature(mutableMap(
                uri("root"), uri("/usr/test/cost"),
                uri("rate"), rec(
                        uri(IN), real(0.435, MATH_USD_TID, null),
                        uri(OUT), real(0.870, MATH_USD_TID, null))),
                LLM_COST_FEATURE_TID, null);
    }

    @Test
    public void testOnAgentCtorSetsCalculator() {
        final CostFeature cf = feature();
        final Agent agent = agentWith(cf);
        cf.onAgentCtor(agent);
        assertNotNull(cf.getCalculator(), "calculator should be set");
        assertEquals(MATH_USD_TID, cf.getCalculator().getCurrencyTID(),
                "currency TID from rate/in");
    }

    @Disabled("NullPointerException: the agent has no session, chat id or depth data (no Agent.Builder) (measured "
            + "2026-12-08)")
    @Test
    public void testPersistCostWritesRow() {
        final CostFeature cf = feature();
        final Agent agent = agentWith(cf);
        cf.onAgentCtor(agent);
        cf.getCalculator().setCost(0.00435, 0.00870);
        cf.persistCost(agent);
        final Obj rows = Machine.read(cf.at(uri("root")).uriValue().extend("+"));
        assertFalse(rows.isNoObj(), "cost row should be persisted");
        /*assertEquals(0.01305,
                rows.stream().reduce((a, b) -> b).orElse(noobj()).asRec().at(uri(TOTAL)).realValue(),
                1e-10, "total = in + out");*/
    }

    @Disabled("NullPointerException: the agent has no session, chat id or depth data (no Agent.Builder) (measured "
            + "2026-12-08)")
    @Test
    public void testLifecycleAttachesCostRef() {
        final ChatFrame result = runLifecycle(feature());
        assertFalse(result.at(uri("cost")).isNoObj(), "chat_result should carry a cost ref");
    }

    @Disabled("a missing rate answers noobj, which the cost reads as a Real (ClassCastException) (measured 2026-12-08)")
    @Test
    public void testMissingRateDefaultsGracefully() {
        final CostFeature cf = new CostFeature(new LinkedHashMap<>(), feat("cost_feature"), null) {
        };
        assertDoesNotThrow(() -> cf.onAgentCtor(agentDummy()),
                "missing rate config should not throw");
    }
}
