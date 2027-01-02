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

import java.util.stream.Stream;

import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

/**
 * A call inspected as a poly. An instruction exposes its arguments and a code exposes its instructions.
 * Structural reads keep pointers as written. Applying the call remains a separate operation.
 */
public interface PolyProcess<P extends PolyProcess<P, J>, J> extends Poly<P, J>, Call {

    @Override
    default NoObj zero() {
        return noobj();
    }

    @Override
    default <O extends Obj> O at(final Obj key) {
        return this.atDirect(key);
    }

    @Override
    default Stream<Obj> keys() {
        return this.indexedStream().map(Rel::firstDirect);
    }

    @Override
    default Stream<Obj> values() {
        return this.indexedStream().map(Rel::secondDirect);
    }

    @Override
    default <O extends Obj> Stream<O> valueElements() {
        return (Stream<O>) this.values();
    }

    @Override
    default <O extends Obj> Stream<O> elements() {
        return this.valueElements();
    }
}
