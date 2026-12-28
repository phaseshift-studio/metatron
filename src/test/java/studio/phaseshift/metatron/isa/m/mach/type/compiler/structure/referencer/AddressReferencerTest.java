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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;

import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class AddressReferencerTest extends AbstractMetatronTest {

    @ParameterizedTest
    @ValueSource(strings = {"/data/taos/temp", "/data/+/temp:T"})
    void testOrdinaryAndWildcardReadsKeepTheirPlacement(final String path) {
        final Rec placement = rec("parts", lst(rel(uri("~"), uri(path))));
        checkEquality(LOG, new AddressReferencer(null).apply(placement), placement, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"//east/archive/taos/temp:T", "//east/archive/taos/temp"})
    void testRemappedArmKeepsItsLogicalSource(final String target) {
        final var placer = instLambda(lst(T(URI_TID)), (_, inst) -> lst(rel(uri("//east"), uri(target))));
        final var assigner = new RouteAssigner(rec("placer", placer), null);
        final var traversal = uri("/logical/taos/temp:T");
        final Rec arrangement = new AddressReferencer(null).apply(assigner.apply(rec("parts", lst(traversal))));
        final Rec arm = arrangement.atDirect("references").lstValue().getFirst().asRec();
        checkEquality(LOG, arm.atDirect("source"), traversal, true);
        checkEquality(LOG, arm.atDirect("place"), uri("//east"), true);
        checkEquality(LOG, arm.atDirect("from"), auto_from_(uri("/archive/taos/temp")).tryToInst(), true);
    }

    @Test
    void testNamedArmUsesConfiguredOwnerLocalReference() {
        final var from = instLambda(lst(T(URI_TID)), (_, inst) -> uri(inst.arg(0).uriValue().localize().extend("local")));
        final var referencer = new AddressReferencer(rec("from", from), null);
        final Rec placement = rec("parts", lst(rel(uri("//east"), uri("//east/data/taos/temp:T"))));
        final Rec arranged = referencer.apply(placement);
        checkEquality(LOG, arranged.atDirect("parts"), placement.atDirect("parts"), true);
        checkEquality(LOG, placement.atDirect("references"), noobj(), true);
        final Rec arm = arranged.atDirect("references").lstValue().getFirst().asRec();
        checkEquality(LOG, arm.atDirect("source"), uri("//east/data/taos/temp:T"), true);
        checkEquality(LOG, arm.atDirect("place"), uri("//east"), true);
        checkEquality(LOG, arm.atDirect("from"), auto_from_(uri("/data/taos/temp/local")).tryToInst(), true);
    }
}
