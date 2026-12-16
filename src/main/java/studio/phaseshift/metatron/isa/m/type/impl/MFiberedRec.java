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

package studio.phaseshift.metatron.isa.m.type.impl;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.FiberedRec;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;

/**
 * A {@link FiberedRec} over an {@link MRec}: a bundle's fields, read through its fibers.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MFiberedRec extends MRec implements FiberedRec {

    private MFiberedRec() {
        super();
    }

    /**
     * {@code bundle} as a fibered rec: itself when it is one, else a wrapper over its fields — no copy, no check and no
     * write, since the fields, type and address are the bundle's own.
     */
    public static FiberedRec fiberedRec(final Rec bundle) {
        return bundle instanceof FiberedRec fibered ? fibered
                : (FiberedRec) new MFiberedRec().self(bundle.jvm(), bundle.tid(), bundle.vid());
    }

    @Override
    public List<fURI> fibers() {
        return this.type().fibers();
    }

    @Override
    public Obj lift(final Inst inst) {
        return FiberedRec.Helper.lift(this, inst);
    }
}
