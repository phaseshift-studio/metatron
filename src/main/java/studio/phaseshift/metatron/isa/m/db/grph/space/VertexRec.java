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

import org.apache.tinkerpop.gremlin.structure.Direction;
import org.apache.tinkerpop.gremlin.structure.Vertex;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Uri;

import java.util.stream.Stream;

import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

/**
 * A Rec backed by a live TinkerPop {@link Vertex}: the vertex's properties, and the vertex kept for a traversal below it
 * ({@link grphSpace#traverse}).
 */
public class VertexRec extends ElementRec<Vertex> {

    public VertexRec(final Vertex vertex, final grphSpace space) {
        super(vertex, space, space.elementTypeVid(vertex.label()), space.elementVID(vertex));
    }

    public Vertex vertex() {
        return this.element();
    }

    /** The vertex's edges in a direction, those of the labels named, else all, each as its relation. */
    public Stream<Obj> edges(final Direction direction, final String... labels) {
        return this.space.edges(this.vertex(), direction, labels).map(this.space::relation);
    }

    /**
     * A KEY AT OUT, IN OR BOTH IS A TRAVERSAL BELOW THE VERTEX, through the vertex ({@link grphSpace#traverse}): its
     * edges, the segment after the direction naming their label ({@code v/OUT/knows/IN}) unless it is a wildcard or a
     * direction, and a label the graph routes away read in its store ({@link grphSpace#labelRoute}). Any other key is
     * the record's.
     */
    @Override
    public Obj at(final Obj key) {
        if (!(key instanceof Uri u) || u.uriValue().segments().isEmpty()
                || null == grphSpace.direction(u.uriValue().segments().getFirst()))
            return super.at(key);
        return objs(this.space.traverse(this.vertex(), u.uriValue().segments()));
    }
}
