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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

import java.util.function.BiFunction;

import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A Rec backed by a live TinkerPop {@link Element} (Vertex or Edge): its map is an {@link ElementMap}, a view of the
 * element's properties, and the element is kept for traversal. The routed vid is set at construction, and
 * {@link #elementVID()} recovers it from the element once metatron detaches it.
 */
public class ElementRec<T extends Element> extends MRec {

    protected final grphSpace space;

    public ElementRec(final T element, final grphSpace space,
                      final fURI tid, final fURI vid) {
        // Bypass MObj(Map,tid,vid) constructor — its objCheckAndSave(this)
        // writes to the space, which creates another VertexRec, ad infinitum.
        this.space = space;
        this.jvm = new ElementMap<>(element);
        this.tid = tid;
        this.vid = vid;
    }

    @Override
    public ElementRec<T> at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        if (value.isPoly()) {
            this.jvm().put(key, value);
            return this;
        } else
            return (ElementRec<T>) super.at(key, value, operation);
    }

    @Override
    public <OBJ extends Obj> OBJ at(final Obj key) {
        final Obj temp = super.at(key);
        if (temp.isNoObj()) {
            return (OBJ) this.jvm().get(uri(key.uriValue().scheme("mtron")));
        }
        return (OBJ) temp;
    }

    public T element() {
        return ((ElementMap<T>) this.jvm()).element;
    }

    public grphSpace space() {
        return this.space;
    }

    public fURI elementVID() {
        return null != this.vid ? this.vid : this.space.elementVID(this.element());
    }


    /**
     * MRec.clone() replaces the map with a plain {@link java.util.LinkedHashMap} copy, but an
     * element rec is only meaningful through its live {@link ElementMap}: {@link #elementVID()}
     * (the fallback used once metatron detaches the vid) and every traversal need the Element.
     * So a clone keeps the live view.
     */
    @Override
    @SuppressWarnings("unchecked")
    public ElementRec<T> clone() {
        final ElementRec<T> clone = (ElementRec<T>) super.clone();
        clone.jvm = this.jvm;
        return clone;
    }
}
