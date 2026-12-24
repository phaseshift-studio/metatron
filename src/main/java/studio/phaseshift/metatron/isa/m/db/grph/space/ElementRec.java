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
import org.apache.tinkerpop.gremlin.structure.Vertex;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Fail;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.BiFunction;

import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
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

    /**
     * AN ELEMENT IS WRITTEN THROUGH ITS SPACE (Marko, 2026-12-23): a property is written at its own address with
     * {@link Machine#write}, whatever the operation, so a route that sends the property elsewhere (a relational table,
     * say) is followed, and a write a q-proc refuses throws its fail. The element is then read again from its graph and
     * returned, so it shows what the graph now has, a remote graph's copy of it too. A property a route sends elsewhere
     * is not one of the element's own: it is read at its address. An element with no vid (detached: a value an
     * instruction has) is a plain rec, so at() returns a changed copy of it whatever the operation, and the graph is
     * unchanged.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Rec at(final Obj key, final Obj value, final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
        if (null == this.vid())
            return rec(new LinkedHashMap<>(this.recValue()), this.tid(), null).at(key, value, operation);
        if (!key.isUri())
            throw MTronException.of("an element property is named by a uri, not %s", key);
        final Obj written = Machine.write(this.vid().extend(key.uriValue()), value);
        if (written.isFail())
            throw MTronException.of(written.<Fail>as().jvm());
        final T element = this.element();
        final Iterator<? extends Element> found = element instanceof Vertex
                ? this.space.sjvm().V(element.id()) : this.space.sjvm().E(element.id());
        this.jvm = new ElementMap<>(found.hasNext() ? (T) found.next() : element);
        return this;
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
     * AN ELEMENT REC IS ITS ELEMENT (Marko, 2026-12-23: "The * from() will always strip the vid from the obj. And while it
     * then may appear the element has become fully detached, it has not, the ElementRec holds a point to the Element and
     * thus, the rec remains bound to the graph"): two element recs are equal when they are bound to the same element of
     * the same space (TinkerPop's element equality: the same id, both vertices or both edges) and their vids and tids are
     * equal, whatever their properties. Two edges with equal properties are two edges in a bag, and the same element read
     * twice is one. Against any other obj an element rec compares as the rec it reads as, so a rec written as a value
     * (an expectation) equals the element with its properties from either side, and the hash stays the rec's.
     */
    @Override
    public boolean equals(final Object other) {
        return other instanceof ElementRec<?> rec
                ? this == rec || (this.space == rec.space && this.element().equals(rec.element())
                                  && Objects.equals(this.vid(), rec.vid()) && Objects.equals(this.tid(), rec.tid()))
                : super.equals(other);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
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
