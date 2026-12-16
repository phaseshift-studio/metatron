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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner;

import java.util.List;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class RouteAssignerTest extends AbstractMetatronTest {

    @Test
    void testConfiguredPlacerPreservesTermOrderAndMultiplicity() {
        final var placer = instLambda(lst(T(URI_TID)), (_, inst) ->
                lst(rel(uri("//elsewhere"), inst.arg(0))));
        final Rec placed = new RouteAssigner(rec("placer", placer), null)
                .apply(rec("parts", lst(uri("/b"), uri("/a"), uri("/b"))));
        final List<Obj> expected = List.of(rel(uri("//elsewhere"), uri("/b")), rel(uri("//elsewhere"), uri("/a")),
                                           rel(uri("//elsewhere"), uri("/b")));
        assertEquals(expected, placed.atDirect("parts").lstValue());
    }
}
