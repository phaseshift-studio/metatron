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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure;

import static studio.phaseshift.metatron.Tokens.PARTS;
import static studio.phaseshift.metatron.Tokens.WEIGHTS;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;

import java.util.List;
import java.util.Map;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

/** Assign the logical parts to places, in the order the read names them. */
public interface Assigner extends Component, Rec {

    @Override
    Rec apply(Obj source);

    /** The route governing this address, or noobj when no placement route applies. */
    Obj route(fURI address);

    /** Describe a routed read's addresses and the hash weights where known. */
    Rec placement(fURI address);

    final class Helper {

        private Helper() {}

        /** Full addresses of the parts of a routed read, in route order. */
        public static List<fURI> parts(final Rec placement) {
            return placement.atDirect(PARTS).orElse(lst()).lstValue().stream()
                    .map(Obj::uriValue).toList();
        }

        /** The same comparison used for the converse-and-join rewrite. */
        public static boolean samePlacement(final Rec left, final Rec right) {
            final Rec weights = left.atDirect(WEIGHTS).orElse(rec());
            return !weights.isEmpty() && weights.jvm().equals(right.atDirect(WEIGHTS).orElse(rec()).jvm());
        }

        /** Pair a left read with its right read at each owner, preserving the left route order. */
        public static List<Map.Entry<fURI, fURI>> colocatedParts(final Rec left, final Rec right) {
            final List<fURI> rightParts = parts(right);
            return parts(left).stream().map(own -> Map.entry(own, rightParts.stream()
                    .filter(part -> part.origin().equals(own.origin()))
                    .findFirst().orElseThrow())).toList();
        }
    }
}
