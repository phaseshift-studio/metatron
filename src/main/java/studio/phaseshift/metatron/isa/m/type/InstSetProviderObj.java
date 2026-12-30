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

import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.isa.m.type.InstSet.instset_noobj;

/** The instruction set a client or serializer makes available to a computation. */
public interface InstSetProviderObj {

    default InstSet instset() {
        return this instanceof final Rec rec ? rec.at(INSTSET).orElse(instset_noobj()) : instset_noobj();
    }
}
