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

package studio.phaseshift.metatron.isa.m.db.vec;

import org.junit.jupiter.params.ParameterizedTest;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.MTronException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class vecInstSetTest extends AbstractInstSetTest {

    public vecInstSetTest() {
        super(vecInstSet::new);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "9.0.sqrt()                                   % 3.0",
            "vec::[1,2,3,4].dot(vec::[5,6,7,8])           % 70",
            // dummy without ending comma so it's easier to add more test cases
            "1.plus(1)                                                              % 2"
    }, delimiter = '%')
    public void testCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/ar/0?hop=0 % 2  % 3",
            "/ar/0?hop=0 % -1 % 3",
            "/ar/+?hop=0 % 3  % 3",
            "/ar/0?hop=1 % 3  % 3"
    })
    void testInvalidPackedOperand(final String address, final int leftLength, final int rightLength) {
        final PartitionReport left = new PartitionReport(f(address)).logicalRef(f("/A/0/+"));
        if (leftLength >= 0) left.size(rec("item_count", jnt(leftLength)));
        final PartitionReport right = new PartitionReport(f("/bc/0?hop=0")).logicalRef(f("/B/+/0"))
                .size(rec("item_count", jnt(rightLength)));
        assertThrows(MTronException.class, () -> MatrixProduct.decide(left, right, Machine.current().compiler().decider()));
    }

    // TODO: Add testAs() when vec-specific as() instructions are added
    // @ParameterizedTest
    // @CsvSource(value = {
    //         "vec_expression.as(X::T) | *X | true",
    // }, delimiter = '|')
    // public void testAs(String code, String expectedType, boolean shouldMatch) {
    //     Obj result = mParser.eval(code);
    //     Obj expected = mParser.eval(expectedType);
    //     LOG.debug("result [%s] expected [%s] [should match: %b]", result, expected, shouldMatch);
    //     assertEquals(shouldMatch, result.test(expected));
    // }
}
