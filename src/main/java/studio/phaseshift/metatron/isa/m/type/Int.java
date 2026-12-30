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
import studio.phaseshift.metatron.isa.m.type.impl.MInt;

import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

/**
 *
 */
public interface Int extends Mono {

    Int ZERO = jnt(0L);
    Int ONE = jnt(1L);

    // Int with coefficient {0}: noobj typed as an Int, for a method that answers an Int or nothing.
    // the coefficient says absent, so the payload is never read: null
    Int INT_NOOBJ = new MInt(null, INT_TID.zero(), null);

    static Int int_noobj() {
        return INT_NOOBJ;
    }

    public static Int int0() {
        return jnt(0, INT_TID.zero(), null);
    }

    @Override
    Int clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Long jvm();

    default Int jvm(final Long jvm) {
        return this.clone(jvm, this.tid(), this.vid());
    }

    default Int tid(final fURI tid) {
        return this.clone(this.jvm(), tid, this.vid());
    }

    default Int vid(final fURI vid) {
        return this.clone(this.jvm(), this.tid(), vid);
    }

    @Override
    default Int c(cInt c) {
        return (Int) Mono.super.c(c);
    }


    default Int zero() {
        return ZERO;
    }


    default Int one() {
        return ONE;
    }


    default Int plus(final Int rhs) {
        return this.jvm((this.intValue() * this.c().bound()) + (rhs.intValue() * rhs.c().bound())).c(cInt.ONE());
    }

    default Int mult(final Int rhs) {
        return this.jvm((this.intValue() * this.c().bound()) * (rhs.intValue() * rhs.c().bound())).c(cInt.ONE());
    }

    default Int neg() {
        return this.jvm(-1 * this.intValue());
    }

    Int self(final Long jvm, final fURI tid, final fURI vid);
}
