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
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.Map;

import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class AlgebraTemplatesTest extends AbstractMetatronTest {

    @Test
    void monoidRulesKeepBothUnitsAndAssociativity() {
        final Map<Obj, Obj> rules = AlgebraTemplates.monoidRules();
        checkEquality(LOG, jnt(2), jnt(rules.get(uri("unit")).lstValue().size()), true);
        checkEquality(LOG, jnt(1), jnt(rules.get(uri("monoidic")).lstValue().size()), true);
        rules.clear();
        checkEquality(LOG, jnt(2), jnt(AlgebraTemplates.monoidRules().size()), true);
    }

    @Test
    void rightActionNeedsOnlyCompositionAndIdentity() {
        final Rec action = AlgebraTemplates.rightMonoidActionRules();
        checkEquality(LOG, jnt(2), jnt(action.jvm().size()), true);
        checkEquality(LOG, jnt(1), jnt(action.atDirect(uri("action")).lstValue().size()), true);
        checkEquality(LOG, jnt(1), jnt(action.atDirect(uri("unit")).lstValue().size()), true);
    }
}
