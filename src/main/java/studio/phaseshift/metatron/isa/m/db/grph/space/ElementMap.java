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

package studio.phaseshift.metatron.isa.m.db.grph.space;

import org.apache.tinkerpop.gremlin.structure.Element;
import org.apache.tinkerpop.gremlin.structure.Property;
import org.jspecify.annotations.NonNull;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.AbstractMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ElementMap<T extends Element> extends AbstractMap<Obj, Obj> {

    protected final T element;

    public ElementMap(final T element) {
        this.element = element;
    }

    @Override
    public @NonNull Set<Entry<Obj, Obj>> entrySet() {
        final Map<Obj, Obj> properties = new LinkedHashMap<>();
        this.element.<Object>properties().forEachRemaining(property -> {
            final Uri key = uri(property.key());
            if ("mtron".equals(key.uriValue().scheme()))
                properties.putIfAbsent(uri(key.uriValue().scheme(null)), ObjmtronSerializer.single().read(property.value().toString()));
            else
                properties.put(key, ObjTP3Serializer.tp3FromValue(property.value()));
        });
        return properties.entrySet();
    }

    /**
     * The value at a key as the element has it: an {@code mtron:} key's serialized poly, else the native value, else the
     * poly kept under the key's {@code mtron:} form, as {@link #entrySet()} lists a poly by its bare key (an absent one is
     * noobj). So the map is the one its entries say it is, and a rec with the same entries equals it from either side.
     */
    @Override
    public Obj get(final Object key) {
        final fURI keyf = ((Uri) key).uriValue();
        if (Objects.equals("mtron", keyf.scheme()))
            return ObjmtronSerializer.single().read(this.element.property(keyf.toString()).orElse((Object) "noobj").toString());
        final Property<Object> property = this.element.property(keyf.toString());
        return property.isPresent() ? ObjTP3Serializer.tp3FromValue(property.value()) : this.get(uri(keyf.scheme("mtron")));
    }
}
