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

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.fURI;

import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;

public interface Bool extends Mono {

    Bool BOOL_TRUE = bool(true);
    Bool BOOL_FALSE = bool(false);

    // Bool with coefficient {0}: noobj typed as a Bool, for a method that answers a Bool or nothing.
    Bool BOOL_NOOBJ = bool(null, Tokens.BOOL_TID.zero(), null);

    static Bool bool_noobj() {
        return BOOL_NOOBJ;
    }

    @Override
    Bool clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Boolean jvm();

    default Bool jvm(final Boolean jvm) {
        return this.clone(jvm, this.tid(), this.vid());
    }

    default Bool tid(final fURI tid) {
        return this.clone(this.jvm(), tid, this.vid());
    }

    default Bool vid(final fURI vid) {
        return this.clone(this.jvm(), this.tid(), vid);
    }

    Bool self(final Boolean jvm, final fURI tid, final fURI vid);

    default Bool zero() {
        return BOOL_FALSE;
    }

    default Bool one() {
        return BOOL_TRUE;
    }

}
