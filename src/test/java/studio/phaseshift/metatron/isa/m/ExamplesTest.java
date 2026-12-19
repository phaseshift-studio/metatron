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

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The worked examples of the /m instruction set, checked: every example that declares an expected
 * result is evaluated and compared to it, so a wrong example fails the build. An example whose
 * expected is absent documents but is not checked.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ExamplesTest extends AbstractMetatronTest {

    @Test
    public void testMInstsExamples() {
        final List<Inst> insts = new ArrayList<>();
        insts.addAll(mInsts.int_insts());
        insts.addAll(mInsts.real_insts());
        insts.addAll(mInsts.bool_insts());
        insts.addAll(mInsts.bytes_insts());
        insts.addAll(mInsts.str_insts());
        insts.addAll(mInsts.uri_insts());
        insts.addAll(mInsts.rels_insts());
        insts.addAll(mInsts.lsts_insts());
        insts.addAll(mInsts.rec_insts());
        insts.addAll(mInsts.inst_insts());
        insts.addAll(mInsts.code_insts());
        insts.addAll(mInsts.fail_insts());
        insts.addAll(mInsts.objs_insts());

        final List<String> mismatches = new ArrayList<>();
        int checked = 0;
        int documentedOnly = 0;
        for (final Inst inst : insts) {
            for (final Obj docObj : Machine.read(inst.tid().addQ("docq")).stream().toList()) {
                if (!docObj.isRec())
                    continue;
                final Obj examples = ((Rec) docObj).at("example");
                if (examples.isNoObj() || !examples.isLst())
                    continue;
                for (final Obj exampleObj : examples.asLst().elements().toList()) {
                    if (!exampleObj.isRec())
                        continue;
                    final Rec example = (Rec) exampleObj;
                    final Obj expectedObj = example.at("expected");
                    if (expectedObj.isNoObj()) {
                        documentedOnly++;
                        continue;
                    }
                    final Obj exprObj = example.at("expr");
                    if (!exprObj.isStr())
                        continue;
                    final String expr = exprObj.strValue();
                    final String expected = expectedObj.strValue();
                    checked++;
                    try {
                        final Obj actual = ObjmtronSerializer.parse(expr).apply();
                        final Obj want = ObjmtronSerializer.parse(expected).apply();
                        if (!Objects.equals(want, actual))
                            mismatches.add(String.format("%s: %s [%s != %s]", inst.tid(), expr, actual, want));
                    } catch (final Exception e) {
                        // an example that declares an expected result must evaluate to it: a parse
                        // error or a throw is a mismatch, never a silent drop
                        mismatches.add(String.format("%s: %s [threw: %s]", inst.tid(), expr,
                                                     String.valueOf(e.getMessage()).replace('\n', ' ')));
                    }
                }
            }
        }
        // the docq must actually answer, or this test checks nothing and lies
        assertTrue(checked > 0, "no mInsts example declared an expected result — is the docq readable?");
        assertEquals(List.of(), mismatches, "examples that do not evaluate to their expected result");
        LOG.debug("checked {} examples, {} documented only", checked, documentedOnly);
    }
}
