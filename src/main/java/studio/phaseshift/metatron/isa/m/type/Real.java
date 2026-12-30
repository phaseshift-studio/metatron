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

package studio.phaseshift.metatron.isa.m.type;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.impl.MReal;

import static studio.phaseshift.metatron.Tokens.REAL_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;

public interface Real extends Mono {

    Real ZERO = real(0.0d);
    Real ONE = real(1.0d);

    // Real with coefficient {0}: noobj typed as a Real, for a method that answers a Real or nothing.
    Real REAL_NOOBJ = new MReal(null, REAL_TID.zero(), null);

    static Real real_noobj() {
        return REAL_NOOBJ;
    }

    public static Real real0() {
        return real(0.0, REAL_TID.zero(), null);
    }

    @Override
    Real clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Double jvm();

    default Real jvm(final Double jvm) {
        return this.clone(jvm, this.tid(), this.vid());
    }

    default Real tid(final fURI tid) {
        return this.clone(this.jvm(), tid, this.vid());
    }

    default Real vid(final fURI vid) {
        return this.clone(this.jvm(), this.tid(), vid);
    }

    Real self(final Double jvm, final fURI tid, final fURI vid);

    @Override
    default Real c(final cInt c) {
        return (Real) Mono.super.c(c);
    }


    default Real zero() {
        return ZERO;
    }

    default Real one() {
        return ONE;
    }

    default Real inv() {
        return this.jvm(1.0d / this.realValue());
    }

    default Real div(final Real rhs) {
        return this.jvm(this.realValue() / rhs.realValue());
    }

    default Real plus(final Real rhs) {
        return this.jvm((this.realValue() * this.c().bound()) + (rhs.realValue() * rhs.c().bound())).c(cInt.ONE());
    }

    default Real minus(final Real rhs) {
        return this.jvm((this.realValue() * this.c().bound()) - (rhs.realValue() * rhs.c().bound())).c(cInt.ONE());
    }

    default Real mult(final Real rhs) {
        return this.jvm((this.realValue() * this.c().bound()) * (rhs.realValue() * rhs.c().bound())).c(cInt.ONE());
    }

    default Real neg() {
        return this.jvm(-1.0d * this.realValue());
    }
}
