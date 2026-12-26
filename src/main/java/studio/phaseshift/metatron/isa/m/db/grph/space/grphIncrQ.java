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
import org.apache.tinkerpop.gremlin.structure.Element;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.BaseQ;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.db.grph.grphInstSet;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;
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
 * of the element it created attached by {@link QCollection#stamped}.
 */
public class grphIncrQ extends BaseQ {

    /**
     * The fields of an edge's rec that name its endpoints, each by its vertex's id. The rec's other fields are the edge's
     * properties.
     */
    private static final Uri OUT_V = uri("outV");
    private static final Uri IN_V = uri("inV");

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
                                        : studio.phaseshift.metatron.isa.m.type.impl.MRec.rec(
                                        mutableMap(uri("val"), obj));

                                // an edge for E or an edge label (the schema's E, else one the graph holds edges under); any other is a vertex label
                                final boolean isV = "V".equals(collection);
                                final boolean isE = "E".equals(collection);
                                final boolean isEdge = isE || (!isV && !space.isVertexLabel(collection) && space.isEdgeLabel(collection));
                                final String label = isV || isE ? extractLabel(rec) : collection;
                                final GraphTraversal<?, ? extends Element> insert;
                                if (isEdge) {
                                    final Obj outV = rec.at(OUT_V);
                                    final Obj inV = rec.at(IN_V);
                                    if (outV.isNoObj() || inV.isNoObj()) {
                                        space.logger().warn(
                                                "edge write via incrQ requires outV and inV fields");
                                        return obj;
                                    }
                                    // the endpoints are looked up as every grph read looks an id up
                                    insert = space.sjvm().addE(label)
                                            .from(space.sjvm().V(grphSpace.coerceId(outV.toString())).next())
                                            .to(space.sjvm().V(grphSpace.coerceId(inV.toString())).next());
                                } else
                                    insert = space.sjvm().addV(label);
                                // the element's properties: the rec's fields but its label and an edge's endpoints
                                final Map<Obj, Obj> record = new LinkedHashMap<>();
                                rec.jvm().forEach((key, value) -> {
                                    if (!key.equals(grphInstSet.LABEL) && !(isEdge && (key.equals(OUT_V) || key.equals(IN_V)))
                                            && !value.isNoObj() && !value.isNone() && !value.isAuto())
                                        record.put(key, value);
                                });
                                // a vertex's record is admitted to its label's type, as writeStructured admits one; an edge's
                                // is not, as addE's is not
                                if (!isEdge)
                                    SchemaSpace.Helper.admit(space, label, studio.phaseshift.metatron.isa.m.type.impl.MRec.rec(record));
                                record.forEach((key, value) -> insert.property(
                                        key.isUri() ? key.uriValue().name() : key.toString(), ObjTP3Serializer.tp3Value(value)));
                                final Element element = insert.next();
                                space.logger().debug("created %s with auto-id {{b}}%s{{X}} label {{b}}%s{{X}}",
                                        isEdge ? "edge" : "vertex", element.id(), label);
                                // Optional auto-commit
                                space.at(grphSpace.AUTO_TX).ifPresent(x -> {
                                    if (x.boolValue())
                                        space.sjvm().tx().commit();
                                });
                                // the element's id is attached by selfVID once the element holds it (QCollection.stamped): to a
                                // rec given this address (person::[...]@<g:V/_?incrq>), which is then the element's, else to a
                                // copy of the value written
                                return QCollection.stamped(vid, obj, space.elementVID(element));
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
     * Extract the element label from a Rec — either from the explicit
     * {@code label} field or from the object's type TID.
     */
    private static String extractLabel(final Rec rec) {
        if (rec.jvm().containsKey(grphInstSet.LABEL))
            return rec.jvm().get(grphInstSet.LABEL).uriValue().toString();
        return rec.tid().name();
    }
}
