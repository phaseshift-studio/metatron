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

package studio.phaseshift.metatron.isa.m.web.type;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractObjSerializer<T> extends AbstractSerializer<Obj, T> implements ObjSerializer<T> {

    protected AbstractObjSerializer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
    }

    protected AbstractObjSerializer(final fURI tid, final fURI vid) {
        super(new LinkedHashMap<>(), tid, vid);
    }

    @Override
    public ByteBuffer outputBytes(final Obj obj) throws MTronException {
        final T t = this.write(obj);
        return ByteBuffer.wrap(t.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public ObjSerializer<T> clone() {
        return this;
    }

    /**
     * a serializer at an address is drawn as the pointer to it, one at none (a copy a caller parameterized) as itself
     */
    public String toString() {
        return null == this.vid() ? super.toString() : "!*" + this.vid();
    }

    /**
     * A SERIALIZER IS ITS CLASS AND ITS CONFIGURATION (2026-12-26): the json serializer's configurations write differently,
     * each at its own address, and as one class's they were one const of the web instruction set, so only the lossless
     * one was listed, read through the const access point and unregistered. Two serializers of one class configured alike are
     * one, whatever their vid and tid, which the obj hash reads and they need not share.
     */
    public boolean equals(final Object other) {
        return other instanceof final AbstractObjSerializer<?> serializer && this.getClass().equals(serializer.getClass())
                && Objects.equals(this.jvm(), serializer.jvm());
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.getClass(), this.jvm());
    }
}
