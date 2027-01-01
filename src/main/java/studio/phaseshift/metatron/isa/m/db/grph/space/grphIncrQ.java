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

import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversal;
import org.apache.tinkerpop.gremlin.structure.Edge;
import org.apache.tinkerpop.gremlin.structure.Element;
import org.apache.tinkerpop.gremlin.structure.Vertex;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.BaseQ;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.db.grph.grphInstSet;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.LinkedHashMap;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.M_ISA_INST_TID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

/**
 * grphSpace-specific {@code incrQ}.
 * <p>
 * Extends {@link BaseQ} with a reference to the space so the preWrite
 * interceptor can create a vertex or edge without an explicit element ID,
 * letting JanusGraph (or the underlying TinkerPop graph) auto-assign it.
 * Follows the same pattern as {@code tbleIncrQ} and {@code dcmntIncrQ}, and answers with the obj it wrote, the address
 * of the element it created attached by {@link QCollection#anchored}.
 */
public class grphIncrQ extends BaseQ {

    public grphIncrQ(final grphSpace space) {
        super(buildJvm(space), INCRQ_PATTERN, INCRQ_TID);
    }

    private static Map<Obj, Obj> buildJvm(final grphSpace space) {
        return mutableMap(
                uri(PATTERN), uri(INCRQ_PATTERN),
                uri(PRE_WRITE), instC(
                        M_ISA_INST_TID
                                .dom(ALL.maybe())
                                .rng(ALL.maybeSome()),
                        lst(mInstSet.URI_TYPE,
                                T(ALL)),
                        (lhs, inst) -> {
                            final fURI vid = inst.arg(0).uriValue();
                            final Obj obj = inst.arg(1);
                            final fURI cleaned = vid.removeQ(INCRQ_PATTERN);
                            try {
                                final fURI aligned = Space.Helper
                                        .routeFromSpace(cleaned, space.routes());
                                final DataPath dp = DataPath.withoutDB(aligned);
                                final String collection = dp.collection(); // "V" or "E"
                                final Rec rec = obj.isRec() ? obj.asRec()
                                        : MRec.rec(
                                        mutableMap(uri("val"), obj));

                                // an edge for E or a label the schema's E names (its instruction set says, never the graph); any
                                // other is a vertex
                                final boolean isV = "V".equals(collection);
                                final boolean isE = "E".equals(collection);
                                final boolean isEdge = isE || (!isV && !space.isVertexLabel(collection) && space.isEdgeLabel(collection));
                                final String label = !isV && !isE ? collection : obj.isRel() ? space.label(obj.tid()) : extractLabel(space, rec);
                                // a label the schema has no type for is refused before the graph is touched, or defined
                                // (auto_def): a vertex's before it is made, an edge's by its relation once it is
                                final boolean undeclared = space.admitLabel(label, obj);
                                // a vertex's properties: the rec's fields but its label
                                final Map<Obj, Obj> record = new LinkedHashMap<>();
                                if (!isEdge) rec.jvm().forEach((key, value) -> {
                                    if (!key.equals(grphInstSet.LABEL) && !value.isNoObj() && !value.isNone() && !value.isAuto())
                                        record.put(key, value);
                                });
                                if (undeclared && !isEdge)
                                    space.defineVertexLabel(label, MRec.rec(record));
                                final GraphTraversal<?, ? extends Element> insert;
                                if (isEdge) {
                                    // AN EDGE IS WRITTEN AS ITS RELATION, AS ANY TYPED VALUE IS (Marko, 2026-12-27: "its the same
                                    // type behavior. nothing special"): likes::(g:V/1=>g:V/2)@g:E/_?incrq, or g:E/_?incrq ->
                                    // likes::(..), its tail's id to its head's, labeled by its type at E, an undeclared one a
                                    // nominal type until it is declared, and by the collection at a label; its properties are
                                    // written at its prop
                                    if (!obj.isRel())
                                        throw MTronException.of("an edge is written as its relation, label::(tail=>head), not %s", obj);
                                    insert = space.sjvm().addE(label)
                                            .from(endpoint(space, obj.asRel().jvm().get0()))
                                            .to(endpoint(space, obj.asRel().jvm().get1()));
                                } else
                                    insert = space.sjvm().addV(label);
                                record.forEach((key, value) -> insert.property(
                                        key.isUri() ? key.uriValue().name() : key.toString(), ObjTP3Serializer.tp3Value(value)));
                                final Element element = insert.next();
                                if (undeclared && isEdge) {
                                    // the first edge types the label; a definition that fails takes its edge back
                                    try {
                                        space.defineEdgeLabel(label, space.relation((Edge) element), MRec.rec(record));
                                    } catch (final RuntimeException e) {
                                        space.sjvm().E(element.id()).drop().toList();
                                        throw e;
                                    }
                                }
                                space.logger().debug("created %s with auto-id {{b}}%s{{X}} label {{b}}%s{{X}}",
                                        isEdge ? "edge" : "vertex", element.id(), label);
                                // Optional auto-commit
                                space.at(grphSpace.AUTO_TX).ifPresent(x -> {
                                    if (x.boolValue())
                                        space.sjvm().tx().commit();
                                });
                                // the element's id is attached by selfVID once the element holds it
                                // (QCollection.anchored): to a rec given this address (person::[...]@<g:V/_?incrq>),
                                // which is then the element's, else to a copy of the value written
                                return QCollection.anchored(vid, obj, space.elementVID(element));
                            } catch (final Exception e) {
                                throw MTronException.of(e);
                            }
                        }),
                uri(POST_WRITE), noobj(),
                uri(PRE_READ), noobj(),
                uri(POST_READ), noobj(),
                uri(QLESS_WRITE), noobj()
        );
    }

    /**
     * The vertex an end of an edge's relation names: the id of its address ({@code person::g:V/1}), or the id itself,
     * looked up as every grph read looks an id up. An end that names no vertex refuses the write.
     */
    private static Vertex endpoint(final grphSpace space, final Obj end) {
        final String id = end.isUri()
                ? DataPath.withoutDB(Space.Helper.routeFromSpace(end.uriValue(), space.routes())).entry()
                : end.toString();
        return space.sjvm().V(grphSpace.coerceId(id)).next();
    }

    /**
     * Extract the element label from a Rec — either from the explicit
     * {@code label} field or from the label its type names ({@link grphSpace#label(fURI)}).
     */
    private static String extractLabel(final grphSpace space, final Rec rec) {
        if (rec.jvm().containsKey(grphInstSet.LABEL))
            return rec.jvm().get(grphInstSet.LABEL).uriValue().toString();
        return space.label(rec.tid());
    }
}
