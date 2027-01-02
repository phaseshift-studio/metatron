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

package studio.phaseshift.metatron.isa.m.db.grph;

import org.apache.tinkerpop.gremlin.jsr223.DefaultGremlinScriptEngineManager;
import org.apache.tinkerpop.gremlin.jsr223.GremlinLangScriptEngineFactory;
import org.apache.tinkerpop.gremlin.jsr223.GremlinScriptEngine;
import org.apache.tinkerpop.gremlin.process.traversal.Traversal;
import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversal;
import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversalSource;
import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.__;
import org.apache.tinkerpop.gremlin.process.traversal.util.TraversalInterruptedException;
import org.apache.tinkerpop.gremlin.structure.Direction;
import org.apache.tinkerpop.gremlin.structure.Edge;
import org.apache.tinkerpop.gremlin.structure.Element;
import org.apache.tinkerpop.gremlin.structure.Vertex;
import org.apache.tinkerpop.gremlin.util.iterator.IteratorUtils;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.rewrite.db.CommonRewrites;
import studio.phaseshift.metatron.algebra.rewrite.db.DBRewriteBuilder;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.TypeHelper;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.db.grph.space.ElementRec;
import studio.phaseshift.metatron.isa.m.db.grph.space.VertexRec;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.db.grph.space.schema.GremlinRewriteUtils;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace.*;
import static studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace.SERIALIZER;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.split_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.vid_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@InstSet.JREService(vid = "/m/db/grph")
public class grphInstSet extends AbstractInstSet {

    public static final fURI GRPH_ISA_TID = DB_ISA_TID.extend("grph");
    public static final fURI GRPH_INST_TID = GRPH_ISA_TID.extend("inst");
    public static final fURI GRPH_REWRITE_TID = GRPH_INST_TID.extend("rewrite");
    public static final fURI GREMLIN_PUSHDOWN_TID = GRPH_REWRITE_TID.extend("gremlin_pushdown");
    public static final fURI EDGE_ARROWS_TID = GRPH_REWRITE_TID.extend("edge_arrows");
    //
    public static final fURI GREMLIN_INST_TID = GRPH_INST_TID.extend("gremlin");
    public static final fURI ADDE_INST_TID = GRPH_INST_TID.extend("addE");
    public static final fURI LABEL_INST_TID = GRPH_INST_TID.extend("label");
    public static final fURI VALUES_INST_TID = GRPH_INST_TID.extend("values");
    public static final fURI BOTHV_INST_TID = GRPH_INST_TID.extend("bothV");
    public static final fURI INV_INST_TID = GRPH_INST_TID.extend("inV");
    public static final fURI OUTV_INST_TID = GRPH_INST_TID.extend("outV");
    public static final fURI BOTHE_INST_TID = GRPH_INST_TID.extend("bothE");
    public static final fURI BOTH_INST_TID = GRPH_INST_TID.extend("both");
    public static final fURI INE_INST_TID = GRPH_INST_TID.extend("inE");
    public static final fURI OUTE_INST_TID = GRPH_INST_TID.extend("outE");
    public static final fURI IN_INST_TID = GRPH_INST_TID.extend("in");
    public static final fURI OUT_INST_TID = GRPH_INST_TID.extend("out");
    public static final String AUTO_ROUTE_STRING = "!route";
    public static final Uri LABEL = uri("LABEL");
    public static final Uri IN = uri(Direction.IN.name());
    public static final Uri OUT = uri(Direction.OUT.name());

    public grphInstSet() {
        super(mutableMap(uri(PATTERN), uri(GRPH_ISA_TID.extend(ALL))), INSTSET_TID, GRPH_ISA_TID);
    }

    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * Resolve the element VID: prefer Obj VID, check ElementRec fields, unwrap Objs.
     */
    private static fURI resolveVid(final Obj lhs) {
        fURI base = lhs.vid();
        if (base == null && lhs instanceof ElementRec<?> er)
            base = er.elementVID();
        // lhs could be an Objs wrapping multiple vertices — search inside for ElementRec
        if (base == null && lhs.isObjs()) {
            base = lhs.stream()
                    .filter(o -> o instanceof ElementRec<?>)
                    .map(o -> ((ElementRec<?>) o).elementVID())
                    .findFirst().orElse(null);
        }
        return base;
    }

    private record VertexEndpoint(grphSpace space, Object id) {
        static VertexEndpoint of(final Obj obj) {
            final fURI vid = resolveVid(obj);
            final fURI address = vid == null && obj.isUri() ? obj.uriValue() : vid;
            if (address != null && !address.hasPattern()
                    && Machine.current().memory().getSpaceFor(address) instanceof grphSpace space) {
                final DataPath path = DataPath.withoutDB(Space.Helper.routeFromSpace(address, space.routes()));
                if (elementLevel(path) == Level.VERTEX) {
                    final Object id = obj instanceof VertexRec v && v.space() == space
                            && path.entry().equals(v.vertex().id().toString()) ? v.vertex().id() : grphSpace.coerceId(path.entry());
                    return new VertexEndpoint(space, id);
                }
            }
            throw MTronException.of("addE requires a vertex address, got %s", obj);
        }
    }

    private static Obj addEdge(final Obj lhs, final Inst inst) {
        final VertexEndpoint tail = VertexEndpoint.of(lhs);
        final GraphTraversalSource g = tail.space().sjvm();
        final fURI edgeLabel = inst.arg(0).uriValue().big();
        final String label = edgeLabel.small().toString();
        // a label the graph routes away keeps its edges where the route puts them, and none of the graph's is read there
        final fURI routed = tail.space().labelRoute(label);
        if (null != routed)
            throw MTronException.of("addE of %s, which the graph routes to %s: write its edges there", label, routed);
        // a label the schema has no type for is refused here, before any edge, or defined by the first (auto_def)
        final boolean undeclared = tail.space().admitLabel(label, inst);
        final Map<String, Object> properties = new LinkedHashMap<>();
        if (inst.arg(2).isRec())
            inst.arg(2).asRec().jvm().forEach((key, value) -> properties.put(
                    (value.isPolyStruct() ? key.uriValue().scheme("mtron") : key.uriValue()).toString(), ObjTP3Serializer.tp3Value(value)));
        final List<GraphTraversal<?, Vertex>> heads = new ArrayList<>();
        // each head's id, typed by its label as it is in the edge's relation: a linked obj's by the label of the vertex
        // written for it, a proxy whose id its type does not describe, so only the graph's own vertices are type checked
        final List<Obj> ends = new ArrayList<>();
        final List<Obj> vertices = new ArrayList<>();
        for (final Obj obj : inst.arg(1).stream().toList()) {
            final Optional<fURI> pointer = Obj.Helper.getPointer(obj);
            if (pointer.isPresent()) {
                final fURI headType = tail.space().labelType(obj.apply(noobj()).tid()).big();
                ends.add(uri(pointer.get()).selfTID(headType));
                heads.add(__.addV(headType.toString())
                        .property(AUTO_ROUTE_STRING, SERIALIZER.write(auto_from_(pointer.get()))));
            } else {
                final VertexEndpoint head = VertexEndpoint.of(obj);
                if (head.space() != tail.space())
                    throw MTronException.of("addE requires both vertices in the same graph space");
                final Uri end = tail.space().vertexId(g.V(head.id()).tryNext()
                        .orElseThrow(() -> MTronException.of("addE target vertex missing: %s", head.id())));
                ends.add(end);
                vertices.add(end);
                heads.add(__.V(head.id()));
            }
        }
        final Uri from = tail.space().vertexId(g.V(tail.id()).next());
        // AN UNDECLARED LABEL IS DEFINED BY ITS FIRST EDGE (auto_def), from the ends that edge relates, before any edge
        // is written
        if (undeclared && !ends.isEmpty())
            tail.space().defineEdgeLabel(label, rel(from, ends.getFirst()), inst.arg(2).isRec() ? inst.arg(2).asRec() : rec0());
        // EVERY EDGE IS TYPE CHECKED BEFORE ANY IS WRITTEN (Marko, 2027-01-01: "If you type before write, then catch the
        // exception"): against its label's declared type, so a knows to a software is refused and none of the call's
        // edges is written. A label no schema declares has no type to check against
        if (null != SchemaSpace.Helper.declared(tail.space(), label))
            vertices.forEach(end -> tail.space().relation(from, end, label));
        return objs(heads.stream().map(head -> {
            final GraphTraversal<Vertex, Edge> insert = g.V(tail.id()).addE(label).to(head);
            properties.forEach(insert::property);
            return tail.space().relation(insert.next());
        }));
    }

    /**
     * The edge labels an adjacency inst carries, EVERY ONE THE CALL NAMES (Marko, 2026-11-22: mtron has varargs, so
     * the one declared slot {@code uri{*}::T} binds them all): {@code out(knows,created)} filters by both, as the
     * pushed-down {@code out('knows','created')} does ({@link #quotedArguments}). Nothing when the slot is empty OR
     * still holds the DECLARED arg type of an unbound inst — a type is not a label. Nothing, too, when a pattern is
     * among them ({@code out(+)}): it takes every label, as the pushed-down {@code out()} does, never an edge labeled
     * {@code +}.
     */
    private static String[] edgeLabels(final Inst inst) {
        final List<String> labels = new ArrayList<>();
        for (final Obj arg : inst.args().orElse(lst()).values().flatMap(Obj::stream).toList()) {
            if (arg.isType())
                continue;
            if (arg.isUri() && arg.uriValue().hasPattern())
                return new String[0];
            if (arg.isUri())
                labels.add(arg.uriValue().name());
        }
        return labels.toArray(String[]::new);
    }

    /**
     * WHETHER A STEP NAMES A LABEL ITS GRAPH ROUTES AWAY ({@link grphSpace#labelRoute}, Marko, 2026-12-30: "route =>
     * [grph => rdbms]"): such a hop reads the label's store through the space's own traversal, not through Gremlin, so it
     * keeps the address traversal and declines fusion. A label is an argument's first segment ({@code hot/a} is the hot
     * label's edge a). Where the graph is not known (a mapped run as it compiles), every graph mounted at any level of
     * the frame's memory is asked.
     */
    private static boolean routesALabel(final grphSpace space, final Inst inst) {
        final List<fURI> labels = inst.args().orElse(lst()).values().flatMap(Obj::stream)
                .filter(arg -> !arg.isType() && arg.isUri())
                .map(Obj::uriValue)
                .toList();
        return !labels.isEmpty() && graphs(space).anyMatch(graph -> labels.stream().anyMatch(label -> isRouted(graph, label)));
    }

    /**
     * The graph a step reads, else every graph mounted at any level of the frame's memory: a level lists only its own
     * spaces (Memory#previous), so a frame pushed below a graph's mount found no graph and fused a routed label's step.
     */
    private static Stream<grphSpace> graphs(final grphSpace space) {
        if (null != space)
            return Stream.of(space);
        final List<grphSpace> graphs = new ArrayList<>();
        for (Memory memory = Machine.current().memory(); null != memory; memory = memory.previous())
            Memory.spaces(memory.spaces()).stream().filter(grphSpace.class::isInstance).map(grphSpace.class::cast)
                    .forEach(graphs::add);
        return graphs.stream().distinct();
    }

    /**
     * The live vertex recs a value holds: the rec itself, or the members of an {@link studio.phaseshift.metatron.isa.m.type.Objs}.
     */
    private static List<VertexRec> vertexRecs(final Obj lhs) {
        return lhs.stream().filter(VertexRec.class::isInstance).map(VertexRec.class::cast).toList();
    }

    /**
     * Adjacent vertices (out/in/both) on the LIVE element: one vertex→edge→vertex traversal in the graph, with
     * every endpoint keeping the {@code !route} auto-resolution {@link grphSpace#vertex(Edge, Direction)} performs.
     * A value with no live element — data that crossed the wire, or a plain rec carrying only a vid —
     * falls back to the routed address, as a label the graph routes away does.
     */
    private static Obj vertexTraversal(final Obj lhs, final Inst inst, final Direction direction) {
        final List<VertexRec> vertices = vertexRecs(lhs);
        if (vertices.isEmpty() || vertices.stream().map(VertexRec::space).distinct().anyMatch(space -> routesALabel(space, inst)))
            return routeTraversal(lhs, inst, direction, true);
        final String[] labels = edgeLabels(inst);
        return objs(switch (direction) {
            case OUT -> vertices.stream().flatMap(v -> adjacent(v, Direction.OUT, labels));
            case IN -> vertices.stream().flatMap(v -> adjacent(v, Direction.IN, labels));
            case BOTH -> Stream.concat(
                    vertices.stream().flatMap(v -> adjacent(v, Direction.OUT, labels)),
                    vertices.stream().flatMap(v -> adjacent(v, Direction.IN, labels)));
        });
    }

    /** A vertex's adjacent vertices through its edges in a direction, each the far end of one edge. */
    private static Stream<Obj> adjacent(final VertexRec vertex, final Direction direction, final String... labels) {
        return vertex.space().edges(vertex.vertex(), direction, labels)
                .map(edge -> vertex.space().vertex(edge, direction.opposite()));
    }

    /**
     * Adjacent edges (outE/inE/bothE) on the LIVE element.
     */
    private static Obj edgeTraversal(final Obj lhs, final Inst inst, final Direction direction) {
        final List<VertexRec> vertices = vertexRecs(lhs);
        if (vertices.isEmpty() || vertices.stream().map(VertexRec::space).distinct().anyMatch(space -> routesALabel(space, inst)))
            return routeTraversal(lhs, inst, direction, false);
        final String[] labels = edgeLabels(inst);
        return objs(switch (direction) {
            case OUT -> vertices.stream().flatMap(v -> v.edges(Direction.OUT, labels));
            case IN -> vertices.stream().flatMap(v -> v.edges(Direction.IN, labels));
            case BOTH -> Stream.concat(
                    vertices.stream().flatMap(v -> v.edges(Direction.OUT, labels)),
                    vertices.stream().flatMap(v -> v.edges(Direction.IN, labels)));
        });
    }

    /**
     * WHETHER AN EDGE PASSES AN ENDPOINT STEP'S LABELS (Marko, 2026-11-22): outV(L), inV(L) and bothV(L) return an
     * edge's endpoint only when the edge's own label is among L, and every edge passes when no label is given. So each
     * endpoint step is the converse of its edge step with the labels carried through, outE(L)⁻¹(e) = outV(L)(e): the
     * edge's tail if its label is in L, else nothing. An edge is a relation typed by its label
     * ({@link grphSpace#relation}), so its label is its type's name, whether it was read from the graph or crossed the
     * wire. L is every label the call names ({@link #edgeLabels}), the same labels the pushdown hands Gremlin
     * ({@link #quotedArguments}). Package-private: TinkerGrphSpaceTest reads a crossed edge's label through it.
     */
    static boolean labeled(final Obj edge, final Inst inst) {
        final String[] labels = edgeLabels(inst);
        return 0 == labels.length || List.of(labels).contains(edge.tid().name());
    }

    /**
     * The end vertex of an edge (inV/outV): an edge is a relation from its tail's id to its head's, so its head is the
     * vertex at its range's id and its tail the one at its domain's ({@link grphSpace#vertexAt}). A value that is no
     * relation reads its routed address, or its own IN or OUT.
     */
    private static Obj edgeVertex(final Obj lhs, final Direction direction) {
        if (lhs.isRel())
            return grphSpace.vertexAt(Direction.IN == direction ? lhs.asRel().jvm().get1() : lhs.asRel().jvm().get0());
        final fURI base = resolveVid(lhs);
        return null != base
                ? Machine.read(base.extend(direction.name()))
                : lhs.asRec().at(Direction.IN == direction ? IN : OUT);
    }

    /**
     * Both end vertices of an edge (bothV), its head and then its tail ({@link #edgeVertex}).
     */
    private static Obj edgeVertices(final Obj lhs) {
        return objs(Stream.concat(edgeVertex(lhs, Direction.IN).stream(), edgeVertex(lhs, Direction.OUT).stream()));
    }

    /**
     * AN ELEMENT'S PROPERTIES (Marko, 2026-12-27: "edge properties have the id/prop pattern like vertices. g:E/9/prop"):
     * an edge is its relation, a tail's id to a head's, and nothing in it links to its properties, so they are read below
     * the edge's address, at its prop ({@link grphSpace#properties}), as {@code *} reads them ({@link Space.Helper#detach});
     * a vertex's record is its properties. Either returns its steps as values, so an edge's {@code >>weight} writes
     * nothing into the graph it traverses, as a vertex's {@code >>name} does not. A relation at no address has none.
     */
    private static Obj properties(final Obj element) {
        if (element.isRel())
            return null == element.vid() ? noobj() : Space.Helper.detach(Machine.read(element.vid().extend(PROP)));
        return element.isRec() ? element : noobj();
    }

    /**
     * WHETHER AN OBJ IS AN EDGE OF A GRAPH ({@link grphTypes#PGRPH_E_TYPE}): a relation at a graph's E/&lt;id&gt;, where
     * a traversal and a step into a vertex anchor every edge ({@link grphSpace#relation}) and {@code @} reads it. A
     * relation a graph holds as a property's value, or as a flat entry, is no edge.
     */
    static boolean isEdge(final Obj obj) {
        return obj.isRel() && null != obj.vid() && Level.EDGE == elementLevel(elementPath(obj.vid()));
    }

    /**
     * AN ELEMENT'S LABEL, AS ITS GRAPH WRITES IT: an edge's is its relation's type's name, as {@link #labeled} reads it,
     * and a vertex's the label its record's type names in its graph ({@link grphSpace#label}: person for person/prop),
     * as Gremlin's label() returns it. A record no graph holds is labeled by its LABEL, else by its type.
     */
    private static Obj label(final Obj element) {
        if (element.isRel())
            return uri(element.tid().name());
        return element instanceof ElementRec<?> live ? uri(live.space().label(element.tid()))
                : element.asRec().at(LABEL).orElse(uri(element.tid()));
    }

    /**
     * AN ELEMENT'S PROPERTY VALUES, those the keys name, else all of them: a vertex's are its record's, and an edge's
     * those {@link #properties} reads at its prop, so an edge with no address has none.
     */
    private static Obj propertyValues(final Obj element, final Inst inst) {
        final Rec properties = properties(element).orElse(rec0()).asRec();
        return inst.arg(0).isNoObj() ? properties.at(uri("+")) : objs(inst.args().valueElements().map(key -> properties.at(key)));
    }

    // ── the address fallback: a value with only a vid, or a label its graph routes away, reads the routed address ──

    /**
     * The labels of an adjacency step as its routed address names them. A label of this graph is its name, as
     * {@link #edgeLabels} reads it, and a label kept whole ({@link #keptWhole}) keeps the path after it, a pattern
     * included ({@code hot/a}, {@code hot/+}): the graph reads its store's edges by it. None when a pattern is among this
     * graph's labels ({@code out(+)}): the direction's segment itself reads every label's edges.
     */
    private static List<String> routedLabels(final grphSpace space, final Inst inst) {
        final List<String> labels = new ArrayList<>();
        for (final Obj arg : inst.args().orElse(lst()).values().flatMap(Obj::stream).toList()) {
            if (arg.isType() || !arg.isUri())
                continue;
            if (keptWhole(space, arg.uriValue()))
                labels.add(arg.uriValue().toString());
            else if (arg.uriValue().hasPattern())
                return List.of();
            else
                labels.add(arg.uriValue().name());
        }
        return labels;
    }

    /** Whether a step's label argument names a label its graph routes away: its first segment ({@code hot/a}). */
    private static boolean isRouted(final grphSpace space, final fURI label) {
        return null != space && !label.segments().isEmpty() && null != space.labelRoute(label.segments().getFirst());
    }

    /**
     * Whether a step's label argument is kept whole in its routed address: a label its graph routes away, and, where
     * no mounted graph owns the vertex's address, a label with a path below it ({@code hot/a}), which the graph that owns
     * the address reads by its own routes. Read as a name, it read every edge at {@code <vertex>/OUT/a}.
     */
    private static boolean keptWhole(final grphSpace space, final fURI label) {
        return isRouted(space, label) || (null == space && label.segmentLength() > 1);
    }

    /**
     * An adjacency step read through the routed address. A vertex's edges are at its {@code OUT} and {@code IN}
     * segments, one address per label the call names ({@code <vertex>/OUT/knows}, {@link #routedLabels}) and the segment
     * itself when it names none. A vertex step reads on to each edge's other end ({@code <vertex>/OUT/knows/IN}), and
     * {@code both} reads both directions. A label the graph routes away ({@code <vertex>/OUT/hot/a}) responds with its
     * store's edges as {@code *} reads them, without their addresses ({@link Space.Helper#detach}), as a
     * {@code !route} endpoint responds with what it points to. The reads are summed, and a failed read is the response.
     */
    private static Obj routeTraversal(final Obj lhs, final Inst inst, final Direction direction, final boolean otherEnd) {
        final fURI base = resolveVid(lhs);
        if (base == null) return noobj();
        final grphSpace space = Machine.current().memory().getSpaceFor(base) instanceof grphSpace graph ? graph : null;
        final List<String> labels = routedLabels(space, inst);
        final List<Obj> reads = new ArrayList<>();
        for (final Direction way : direction == Direction.BOTH ? List.of(Direction.OUT, Direction.IN) : List.of(direction)) {
            final fURI edges = base.extend(way.name());
            final String end = way.opposite().name();
            if (labels.isEmpty())
                reads.add(Machine.read(otherEnd ? edges.extend(end) : edges));
            for (final String label : labels) {
                final Obj read = Machine.read(otherEnd ? edges.extend(label).extend(end) : edges.extend(label));
                reads.add(keptWhole(space, f(label)) ? Space.Helper.detach(read) : read);
            }
        }
        return reads.stream().filter(Obj::isFail).findFirst().orElseGet(() -> objs(reads.stream().flatMap(Obj::stream)));
    }

    /// ── THE GREMLIN STEPS: mtron instruction ⇄ Gremlin step ────────────────────────────────────────────────

    /** THE GREMLIN STEPS' ADDRESS: where mtron reads {@link #GREMLIN_STEPS}. */
    public static final fURI GREMLIN_STEPS_VID = GRPH_ISA_TID.extend("gremlin_steps");

    /**
     * THE TABLE: every mtron instruction that has a server-side Gremlin form, keyed by its tid and bound to that step's
     * written form. {@code %s} is the instruction's argument list, already quoted ({@code out(knows)} ⇒
     * {@code out('knows')}); a step with no arguments ignores it ({@code count()}). The rewrite reads these forms to
     * compile a traversal, and a step is the instruction it resolves to, never its name: a user's own {@code out}, or
     * any instruction named like a Gremlin step, is no row of the table (Marko, 2026-12-23).
     * <p>
     * It is published at {@link #GREMLIN_STEPS_VID}, so {@code *</m/db/grph/gremlin_steps>} shows mtron the vocabulary
     * the compiler uses.
     */
    public static final Rec GREMLIN_STEPS = rec(
            uri(OUT_INST_TID), str("out(%s)"),
            uri(IN_INST_TID), str("in(%s)"),
            uri(BOTH_INST_TID), str("both(%s)"),
            uri(OUTE_INST_TID), str("outE(%s)"),
            uri(INE_INST_TID), str("inE(%s)"),
            uri(BOTHE_INST_TID), str("bothE(%s)"),
            // an endpoint step filters its edge by label first: outV(L) is the edge's tail if its label is in L
            // (Marko, 2026-11-22), and with no label the filter is dropped (gremlinSuffix)
            uri(INV_INST_TID), str("hasLabel(%s).inV()"),
            uri(OUTV_INST_TID), str("hasLabel(%s).outV()"),
            uri(BOTHV_INST_TID), str("hasLabel(%s).bothV()"),
            // A KEYED READ HAS NO ROW: it is Gremlin's only where the schema types it (keyedRead), as a property
            // whose value is a poly is stored at mtron:k, which Gremlin's values('k') does not see (Marko, 2026-12-29:
            // "No need to 'values('k')' down to Gremlin"), and the element's own >> reads it (ElementMap reads mtron:k)
            uri(COUNT_INST_TID), str("count()"));

    /** A keyed read's Gremlin form, where the schema types it ({@link #keyedRead}). */
    private static final String VALUES = "values(%s)";

    /** The steps that hand on edges, whose labels name the edges a keyed read after them reads. */
    private static final Set<fURI> EDGE_STEPS = Set.of(OUTE_INST_TID, INE_INST_TID, BOTHE_INST_TID);

    /**
     * AN EDGE STEP HANDS ON THE TYPES ITS LABELS NAME (Marko, 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)"): its range
     * is computed from its arguments as it binds (Inst.Helper.computedType), all of them as written ({@code *args}),
     * each the type declared where its vertex's type is (Inst.Helper.namedType: knows at a /tp3/modern/person/prop is
     * /tp3/modern/knows), so outE(knows) hands on knows{*}, outE(knows,created) their sum, and outE(), a label the
     * vertex's schema does not declare, or one another schema declares, #{*}. The labels are read by position, not by
     * a name on their type: uri::T@a names a type a, which an argument check then reads as the argument's type. A fused
     * run's edges are typed alike ({@link #edgeRange}).
     */
    static final fURI LABELED_EDGES = f("${*args}").maybeSome();

    /**
     * The types a graph keeps as they are, as Gremlin's values() returns them: a base int, real, str or bool
     * ({@link ObjTP3Serializer#tp3Value}); it keeps a refinement and a uri as mtron text, and a poly under its mtron:
     * key.
     */
    private static final Set<fURI> NATIVE_TIDS = Set.of(INT_TID, REAL_TID, STR_TID, BOOL_TID);

    /**
     * The Gremlin steps a fused run may BEGIN with: the lhs must be a graph element, not data.
     */
    private static final Set<fURI> ADJACENCY_STEPS = Set.of(OUT_INST_TID, IN_INST_TID, BOTH_INST_TID,
            OUTE_INST_TID, INE_INST_TID, BOTHE_INST_TID, INV_INST_TID, OUTV_INST_TID, BOTHV_INST_TID);

    /**
     * What a value is as a traversal traversals it.
     */
    private enum Level {
        VERTEX, EDGE, VALUE
    }

    /**
     * A Gremlin step's typing — Gremlin's knowledge, not the mapping's: what it consumes and what it hands on.
     */
    private record StepLevel(Set<Level> in, Level out) {
    }

    private static final Map<String, StepLevel> GREMLIN_LEVELS = Map.ofEntries(
            Map.entry("out", new StepLevel(Set.of(Level.VERTEX), Level.VERTEX)),
            Map.entry("in", new StepLevel(Set.of(Level.VERTEX), Level.VERTEX)),
            Map.entry("both", new StepLevel(Set.of(Level.VERTEX), Level.VERTEX)),
            Map.entry("outE", new StepLevel(Set.of(Level.VERTEX), Level.EDGE)),
            Map.entry("inE", new StepLevel(Set.of(Level.VERTEX), Level.EDGE)),
            Map.entry("bothE", new StepLevel(Set.of(Level.VERTEX), Level.EDGE)),
            Map.entry("inV", new StepLevel(Set.of(Level.EDGE), Level.VERTEX)),
            Map.entry("outV", new StepLevel(Set.of(Level.EDGE), Level.VERTEX)),
            Map.entry("bothV", new StepLevel(Set.of(Level.EDGE), Level.VERTEX)),
            Map.entry("values", new StepLevel(Set.of(Level.VERTEX, Level.EDGE), Level.VALUE)),
            Map.entry("constant", new StepLevel(Set.of(Level.VERTEX, Level.EDGE), Level.VALUE)),
            Map.entry("count", new StepLevel(Set.of(Level.VERTEX, Level.EDGE, Level.VALUE), Level.VALUE)));

    private static Level elementLevel(final DataPath path) {
        if (path == null || !path.hasCollection() || !path.hasEntry() || path.hasField() || path.hasExtension()) return null;
        if ("V".equalsIgnoreCase(path.collection())) return Level.VERTEX;
        return "E".equalsIgnoreCase(path.collection()) ? Level.EDGE : null;
    }

    private static String lastStep(final String template) {
        final int start = template.lastIndexOf(").");
        return template.substring(start < 0 ? 0 : start + 2, template.lastIndexOf('('));
    }

    /**
     * Gremlin steps that aggregate the WHOLE traversal ({@code count}). With a folded seed the run's lhs is ONE
     * element, so such a step can be pushed down with the traversal; with a mapped lhs (a wildcard read hands the run
     * MANY elements) it must stay in mtron, or the count would be taken per element instead of over the union.
     */
    private static final Set<String> BARRIER_STEPS = Set.of("count");

    /**
     * A step a run can carry into Gremlin: the table has a step for it, and its span is one Gremlin says. A span is a
     * run of steps, not a count ({@code {0,2}out()} is {@code _ + out() + out().out()}), and one Gremlin step says
     * neither: the fold rendered it once and multiplied its answers by the span. So a span Gremlin cannot say BREAKS
     * THE RUN (Marko, 2026-11-13): what comes before it is pushed down, and the processor runs the span. An exact span
     * is laid out as its run before the run is found ({@link #fuseGremlinRuns}), and a ranged or open one is Gremlin's
     * {@code repeat()} ({@link #gremlinSuffix}) when Gremlin traversals each of its runs as the processor does: the step
     * hands on the one level it takes (out/in/both, so no run leaves the step's domain, the zero-step run included,
     * where outE's second run would traversal an edge and count takes every level), and it has no point (the k-step run
     * counts the point k times, and the call carries one coefficient). A negative span traversals the step's converse, and
     * stays for the processor.
     */
    private static boolean isPushable(final Inst inst, final StepLevel step) {
        final cInt span = inst.tid().s();
        return span.isOne() || (!span.isExact() && span.min() != null && span.min() >= 0
                && inst.tid().p().isOne() && Set.of(step.out()).equals(step.in()));
    }

    /**
     * The table's row for a step, by the instruction the step names (its tid, which the parser writes in full:
     * {@code out(knows)} is {@code /m/db/grph/inst/out}).
     */
    private static Obj gremlinStep(final Inst inst) {
        return GREMLIN_STEPS.at(uri(inst.tid().basePath()));
    }

    /**
     * THE TYPE A RUN'S KEYED READ HANDS ON, WHERE GREMLIN'S values() READS IT AS THE ELEMENT'S >> WOULD (Marko,
     * 2026-12-29: "we know that weight => real::T"), else null: one plain key ({@code >>weight}, no path, pattern or
     * computed key), read once at vertices or edges, each of whose labels (the ones the run's edge step names, else
     * every label of the kind) declares it a type the graph keeps as it is ({@link #NATIVE_TIDS}), each value read
     * back as the element reads it ({@link #runGremlin}). The call hands on that type, or any type where the labels
     * declare different ones. A key a label leaves undeclared, or declares a poly or a refinement, ends the run, and
     * the element's own >> reads it.
     */
    private static fURI keyedRead(final grphSpace space, final Inst inst, final Level level,
                                  final List<String> labels) {
        final List<Obj> args = inst.args().orElse(lst()).values().toList();
        if ((Level.VERTEX != level && Level.EDGE != level) || !inst.tid().s().isOne() || 1 != args.size()
                || !args.getFirst().isUri() || !isPlainName(args.getFirst().uriValue()))
            return null;
        final List<Obj> declared = declaredTypes(space, Level.EDGE == level, labels, args.getFirst().uriValue());
        if (declared.isEmpty() || !declared.stream().allMatch(type -> NATIVE_TIDS.contains(typeName(type))))
            return null;
        final Set<fURI> names = declared.stream().map(grphInstSet::typeName).collect(Collectors.toSet());
        return (1 == names.size() ? names.iterator().next() : ALL).maybeSome();
    }

    /**
     * THE TYPES A KEY HAS ON THE ELEMENTS A RUN REACHES, AS THE GRAPH'S SCHEMA DECLARES THEM: the prop type of each
     * label ({@code knows/prop::[weight=>real]}), the ones named, else every label of the kind, the terms of the
     * schema's E or of its V/prop ({@link grphSpace#recordType}, {@link grphSpace#propType}), declares the key
     * ({@link TypeHelper#slot}). None where the graph names no schema, or where a label's prop type leaves the key
     * undeclared.
     */
    private static List<Obj> declaredTypes(final grphSpace space, final boolean edges, final List<String> labels,
                                           final fURI key) {
        final fURI schema = SchemaSpace.Helper.schema(space);
        if (null == schema)
            return List.of();
        final List<fURI> props = new ArrayList<>();
        if (null != labels)
            labels.forEach(label -> props.add(space.propType(label)));
        else
            for (final Type term : T(space.recordType(schema, edges ? "E" : "V")).getUnionPredicate()) {
                if (null == term.vid())
                    return List.of();
                props.add(edges ? space.propType(term.vid().name()) : term.vid());
            }
        final List<Obj> declared = new ArrayList<>(props.size());
        for (final fURI prop : props) {
            final Obj type = TypeHelper.slot(T(prop), key);
            if (!type.isType())
                return List.of();
            declared.add(type);
        }
        return declared;
    }

    /**
     * THE TYPE A RUN'S EDGES HAVE, AS ITS GRAPH'S SCHEMA DECLARES THEIR LABELS (review, 2026-12-30): the sum of the
     * types the labels its last edge step names, each read where the schema's vertices are typed, as the step's own
     * range reads them unfused ({@link #LABELED_EDGES}, Inst.Helper.namedType), else rel: no label named, one no type
     * is declared for there, or no schema (a mapped run's graph is unknown here).
     */
    private static fURI edgeRange(final grphSpace space, final List<String> labels) {
        final fURI schema = null == space || null == labels ? null : SchemaSpace.Helper.schema(space);
        if (null == schema)
            return REL_TID.maybeSome();
        final fURI vertices = space.recordType(schema, "V");
        final List<fURI> types = labels.stream().map(label -> Inst.Helper.namedType(f(label), vertices)).toList();
        return types.contains(null) ? REL_TID.maybeSome() : fURI.Helper.sum(types.stream().distinct()).maybeSome();
    }

    /** A declared type's name: its vid ({@code real::T} is /m/real, a refinement its own), else its tid. */
    private static fURI typeName(final Obj type) {
        return (type.asType().hasVID() ? type.asType().vid() : type.tid()).basePath();
    }

    /**
     * The labels an edge step names, else null for every label of the kind: none named, a pattern ({@code outE(+)}), or
     * a label that is no plain name.
     */
    private static List<String> stepLabels(final Inst inst) {
        final List<String> labels = new ArrayList<>();
        for (final Obj label : inst.args().orElse(lst()).values().flatMap(Obj::stream).toList()) {
            if (!label.isUri() || !isPlainName(label.uriValue()))
                return null;
            labels.add(label.uriValue().name());
        }
        return labels.isEmpty() ? null : labels;
    }

    /** A key or a label that is one plain name: {@code weight}, never {@code a/b}, {@code +} or {@code g:knows}. */
    private static boolean isPlainName(final fURI name) {
        return !name.hasPattern() && name.toString().equals(name.name());
    }

    /**
     * Fuse each maximal run of table instructions into ONE {@code gremlin(...)} call, so
     * {@code g:V/1.out(knows).out(created)} runs as the single traversal
     * {@code gremlin("g.V(1).out('knows').out('created')")} instead of a space read plus a traversal.
     * <p>
     * A concrete ELEMENT seed ({@code from(g:V/1)}) is folded in with the run: the call then STARTS the chain
     * ({@link Tokens#NOOBJ_TID} dom, an initial instruction), and the address rides as its first argument so the
     * space is resolved at apply time. A run without a foldable seed applies to the element lhs it arrives with —
     * and stops before a {@link #BARRIER_STEPS barrier}, which mtron then evaluates over the union. A label the graph
     * routes away ({@link #routesALabel}) is left alone: the space reads its store, not Gremlin.
     */
    private static Code fuseGremlinRuns(final Code code) {
        // A STEP IS THE INSTRUCTION IT NAMES, BY ITS TID, NEVER ITS NAME (Marko, 2026-12-23): an instruction of another
        // path that is merely called out (my/out()) is no row of the table, and stays out of Gremlin.
        // AN EXACT SPAN ON A GREMLIN STEP IS THAT MANY GREMLIN STEPS ({2}out() is out().out()): the code keeps the span,
        // a run Inst.Helper.runs traversals, and one Gremlin step says no run, so the run is laid out where it is pushed down.
        // A ranged or open span stays on its step, written as Gremlin's repeat() (gremlinSuffix), and a negative span
        // stays for the processor (isPushable)
        final List<Inst> written = code.insts();
        final List<Inst> sliced = slices(written);
        boolean changed = sliced != written;
        final List<Inst> insts = sliced.stream()
                .flatMap(inst -> inst.tid().s().isExact() && null != inst.tid().s().min() && 1L < inst.tid().s().min()
                        && !gremlinStep(inst).isNoObj()
                        ? Collections.nCopies(inst.tid().s().min().intValue(), inst.tid(inst.tid().s(null))).stream()
                        : Stream.of(inst))
                .toList();
        final List<Inst> fused = new ArrayList<>(insts.size());
        for (int i = 0; i < insts.size(); i++) {
            final fURI seed = i + 1 < insts.size() ? seedAddress(insts.get(i)) : null;
            final int start = null == seed ? i : i + 1;
            Level level = seed == null ? null : elementLevel(elementPath(seed));
            // the graph a seeded run reads, whose schema types its keyed reads (a mapped run's graph is its lhs's,
            // unknown here), and the labels the run's last edge step names
            final grphSpace space = null != seed
                    && Machine.current().memory().getSpaceFor(seed) instanceof grphSpace graph ? graph : null;
            List<String> labels = null;
            final List<String> steps = new ArrayList<>();
            fURI range = null;
            int end = start;
            for (; end < insts.size(); end++) {
                final Inst inst = insts.get(end);
                // A KEYED READ THE SCHEMA TYPES IS GREMLIN'S (Marko, 2026-12-29: "Once we know its an edge >>weight, we
                // give it to Gremlin"): values('k') reads it as the element's >> would, and the call hands on its type
                if (RSHIFT_INST_TID.equals(inst.tid().basePath())) {
                    final fURI typed = end == start || null == space ? null : keyedRead(space, inst, level, labels);
                    if (null == typed) break;
                    steps.add(gremlinSuffix(inst, VALUES));
                    level = Level.VALUE;
                    range = typed;
                    continue;
                }
                final Obj row = gremlinStep(inst);
                // AN ARGUMENT COMPUTED AS THE STEP RUNS IS NO GREMLIN LITERAL: quotedArguments writes literal labels and
                // keys only, so a fused outE(*l) traversed every edge, its label left out
                if (row.isNoObj() || routesALabel(space, inst) || inst.args().orElse(lst()).values().anyMatch(Obj::isCall))
                    break;
                if (end == start && !ADJACENCY_STEPS.contains(inst.tid().basePath())) break;
                final String template = row.strValue();
                final String last = lastStep(template);
                final StepLevel step = GREMLIN_LEVELS.get(last);
                if (seed == null && BARRIER_STEPS.contains(last)) break;
                // A RUN WITH NO SEED STARTS AT A VERTEX: an edge in a stream is its relation, which names no edge once a read
                // detaches it (Space.Helper.detach), so an endpoint step starts no run and reads the relation's end itself
                if (seed == null && end == start && !step.in().contains(Level.VERTEX)) break;
                if ((level != null && !step.in().contains(level)) || !isPushable(inst, step)) break;
                steps.add(gremlinSuffix(inst, template));
                level = step.out();
                labels = EDGE_STEPS.contains(inst.tid().basePath()) ? stepLabels(inst) : null;
                range = level == Level.EDGE ? edgeRange(space, labels) : level == Level.VERTEX ? REC_TID.maybeSome()
                        : COUNT.equals(last) ? INT_TID : "constant".equals(last) ? BOOL_TID.maybeSome() : ALL.maybeSome();
            }
            if (steps.size() < (seed == null ? 2 : 1)) {
                fused.add(insts.get(i));
                continue;
            }
            fused.add(fusedGremlin(insts.subList(start, end), seed, String.join(".", steps), range));
            changed = true;
            i = end - 1;
        }
        return changed ? code(fused) : code;
    }

    /**
     * EDGES MULTIPLY AS THEIR ARROWS (Marko, 2026-12-24): the product, the sum and the converse of reads of edges are
     * those of their slices, each edge the arrow from its tail's address to its head's, so {@code *g:knows * *g:created}
     * is the knows slice times the created slice ({@code {g:V/1=>g:V/5, g:V/1=>g:V/3}} in the modern graph). A read of
     * edges (E, an edge label, or one edge) is split into its arrows when {@code conv()} takes it, or a product or a sum
     * takes it with a read of edges as its argument, and once a chain's stream is arrows, a read of edges that a later
     * product or sum takes as its argument is split too ({@code *g:knows.conv() * *g:knows}, {@code *g:E * *g:E * *g:E}).
     * A product or a sum of edges with anything else ({@code *g:knows * 2}, {@code *g:knows * *g:person}) is left as it
     * is written: rel's algebra, as an edge is its relation.
     */
    private static Code edgeArrows(final Code code) {
        final List<Inst> insts = code.insts();
        final List<Inst> rewritten = new ArrayList<>(insts.size() + 2);
        boolean changed = false;
        boolean arrows = false;
        for (int i = 0; i < insts.size(); i++) {
            final Inst inst = insts.get(i);
            if (arrows && takesEdges(inst)) {
                rewritten.add(inst.args(lst(arrowsOf(inst.arg(0)))));
                changed = true;
                continue;
            }
            rewritten.add(inst);
            if (i + 1 < insts.size() && startsArrows(inst, insts.get(i + 1))) {
                rewritten.add(arrowSplit());
                changed = true;
                arrows = true;
            } else
                arrows = isArrowSplit(inst) || isSlice(inst) || (arrows && isArithmetic(inst));
        }
        return changed ? code(rewritten) : code;
    }

    /** a read of edges that {@code conv()} takes, or a product or a sum takes with a read of edges as its argument */
    private static boolean startsArrows(final Inst inst, final Inst next) {
        return (CONV_INST_TID.equals(next.tid().basePath()) || takesEdges(next)) && edgeRead(inst).isPresent();
    }

    /** a product or a sum whose argument is a read of edges */
    private static boolean takesEdges(final Inst inst) {
        final fURI op = inst.tid().basePath();
        if (!MULT_INST_TID.equals(op) && !PLUS_INST_TID.equals(op))
            return false;
        final List<Inst> argument = argumentInsts(inst);
        return 1 == argument.size() && edgeRead(argument.getFirst()).isPresent();
    }

    private static boolean isArithmetic(final Inst inst) {
        final fURI op = inst.tid().basePath();
        return CONV_INST_TID.equals(op) || MULT_INST_TID.equals(op) || PLUS_INST_TID.equals(op);
    }

    /** the instructions of an instruction's one positional argument: the argument instruction, or its code's */
    private static List<Inst> argumentInsts(final Inst inst) {
        if (!inst.args().isLst() || 1 != inst.args().lstValue().size())
            return List.of();
        final Obj argument = inst.arg(0);
        return argument.isObjInst() ? List.of(argument.asInst()) : argument.isCode() ? argument.asCode().insts() : List.of();
    }

    /** a read of edges as an argument, split into its arrows: a code keeps its tid */
    private static Code arrowsOf(final Obj argument) {
        return argument.isObjInst()
                ? code(List.of(argument.asInst(), arrowSplit()))
                : argument.asCode().jvm(List.of(argument.asCode().insts().getFirst(), arrowSplit()));
    }

    /**
     * The address a read of edges names, as its space reads it: E or an edge label, whole ({@code g:knows},
     * {@code g:E/+}), or one edge ({@code g:E/8}); else empty. A label is an edge label where the schema's E names it
     * ({@link grphSpace#isEdgeCollection}): a label the schema names no kind of names no read of edges, so a graph that
     * names no schema has its label reads unrewritten.
     */
    private static Optional<DataPath> edgeRead(final Inst inst) {
        if (!FROM_INST_TID.equals(inst.tid().basePath()) || !inst.arg(0).isUri())
            return Optional.empty();
        final fURI address = inst.arg(0).uriValue();
        if (address.hasQ() || address.hasBranches() || !(Machine.current().memory().getSpaceFor(address) instanceof grphSpace space))
            return Optional.empty();
        // the space's own reading of the address: /g/knows keeps the space's prefix (no route strips it), so it is the
        // collection knows of the db g, where withoutDB took g for the collection
        final DataPath path = space.dataPath(Space.Helper.routeFromSpace(address, space.routes()));
        if (!path.hasCollection() || path.hasField() || path.hasExtension())
            return Optional.empty();
        final boolean whole = !path.hasEntry() || "+".equals(path.entry());
        if (!whole && !("E".equals(path.collection()) && space.isId(path.entry(), Edge.class)))
            return Optional.empty();
        return space.isEdgeCollection(path.collection()) ? Optional.of(path) : Optional.empty();
    }

    /** {@code -<(outV().vid() => inV().vid())}: an edge's arrow, its tail's address to its head's. */
    private static Inst arrowSplit() {
        return split_(rel(code(List.of(instB(OUTV_INST_TID, lst()), vid_().insts().getFirst())),
                code(List.of(instB(INV_INST_TID, lst()), vid_().insts().getFirst())))).insts().getFirst();
    }

    /**
     * The split {@link #arrowSplit} writes, as a user may write it: once, its one argument the rel of the two ends. Its
     * structure is matched, not tested as a type ({@link Inst#test}), which reads neither an instruction's point nor its
     * span, and the slice computes the split exactly.
     */
    private static boolean isArrowSplit(final Inst inst) {
        if (!SPLIT_INST_TID.equals(inst.tid().basePath()) || !isOnce(inst) || !inst.args().isLst()
                || 1 != inst.args().lstValue().size() || !inst.arg(0).isRel())
            return false;
        final Rel arrow = inst.arg(0).asRel();
        return endpointVid(arrow.first(), OUTV_INST_TID) && endpointVid(arrow.second(), INV_INST_TID);
    }

    /** an end of the arrow: the endpoint step with no label, then its vid, each once and with no argument */
    private static boolean endpointVid(final Obj end, final fURI endpoint) {
        final List<Inst> steps = end.isCall() ? end.asCall().insts() : List.of();
        return 2 == steps.size() && endpoint.equals(steps.get(0).tid().basePath())
                && VID_INST_TID.equals(steps.get(1).tid().basePath())
                && steps.stream().allMatch(step -> isOnce(step) && step.args().isLst() && step.args().lstValue().isEmpty());
    }

    private static boolean isOnce(final Inst inst) {
        return inst.tid().p().isOne() && inst.tid().s().isOne();
    }

    /** a slice ({@link #slice(fURI, DataPath)}), whose stream is arrows */
    private static boolean isSlice(final Inst inst) {
        return GREMLIN_INST_TID.equals(inst.tid().basePath()) && REL_TID.equals(inst.tid().rng().basePath());
    }

    /**
     * Each read of edges split into its arrows, a product's or a sum's argument too, as one slice: the instructions
     * themselves when there is none. A read with a point or a span stays as it is written, as the slice has none.
     */
    private static List<Inst> slices(final List<Inst> insts) {
        final List<Inst> sliced = new ArrayList<>(insts.size());
        boolean changed = false;
        for (int i = 0; i < insts.size(); i++) {
            final Inst inst = insts.get(i);
            final Optional<Inst> slice = i + 1 < insts.size() ? slice(inst, insts.get(i + 1)) : Optional.empty();
            if (slice.isPresent()) {
                sliced.add(slice.get());
                changed = true;
                i++;
                continue;
            }
            final fURI op = inst.tid().basePath();
            final List<Inst> argument = MULT_INST_TID.equals(op) || PLUS_INST_TID.equals(op) ? argumentInsts(inst) : List.of();
            final Optional<Inst> argumentSlice = 2 == argument.size() ? slice(argument.get(0), argument.get(1)) : Optional.empty();
            changed |= argumentSlice.isPresent();
            sliced.add(argumentSlice.map(one -> inst.args(lst(inst.arg(0).asCode().jvm(List.of(one))))).orElse(inst));
        }
        return changed ? sliced : insts;
    }

    private static Optional<Inst> slice(final Inst read, final Inst split) {
        if (!isArrowSplit(split) || !isOnce(read) || !read.arg(0).c().isOne())
            return Optional.empty();
        return edgeRead(read).filter(_ -> read.arg(0).uriValue().p().isOne())
                .map(path -> slice(read.arg(0).uriValue(), path));
    }

    /**
     * THE SLICE IN ONE TRAVERSAL: a read of edges split into its arrows (edgeArrows writes it, and a user may) is one
     * Gremlin projection of each edge's tail and head, so no edge is made an element first. An end is its vertex's
     * address, and a vertex that is a pointer ({@code !route}) is what it points at, as outV() and inV() read it
     * ({@link grphSpace#dereference}), so the projection takes each end's route with its id.
     */
    private static Inst slice(final fURI address, final DataPath path) {
        final String edges = path.hasEntry() && !"+".equals(path.entry())
                ? "g.E(" + grphSpace.gremlinId(path.entry()) + ")" : "g.E()";
        final String route = grphSpace.gremlinString(AUTO_ROUTE_STRING);
        final String script = ("E".equals(path.collection()) ? edges : edges + ".hasLabel(" + grphSpace.gremlinString(path.collection()) + ")")
                + ".project('tail','head','tailRoute','headRoute').by(outV().id()).by(inV().id())"
                + ".by(outV().values(" + route + ").fold()).by(inV().values(" + route + ").fold())";
        // a read's dom, as from's is: the slice starts a chain, and as a product's argument it is applied to the lhs
        return instC(GREMLIN_INST_TID.dom(ALL.maybe()).rng(REL_TID.maybeSome()), lst(uri(address), str(script)),
                (_, inst) -> Machine.current().memory().getSpaceFor(inst.arg(0).uriValue()) instanceof grphSpace space
                        ? runGremlin(space, inst.arg(1).strValue(), row -> arrow(space, (Map<?, ?>) row))
                        : fail(MTronException.of("a slice is read from a graph, not %s", inst.arg(0))));
    }

    /** a projection's row: the arrow from its tail's end to its head's */
    private static Obj arrow(final grphSpace space, final Map<?, ?> row) {
        return rel(end(space, row.get("tail"), (List<?>) row.get("tailRoute")),
                end(space, row.get("head"), (List<?>) row.get("headRoute")));
    }

    /** an arrow's end, as vid() reads it: its vertex's address, or that of what the vertex's route reads */
    private static Obj end(final grphSpace space, final Object id, final List<?> route) {
        final Obj routed = route.isEmpty() ? noobj() : grphSpace.routed(space, route.getFirst().toString());
        return routed.isNoObj() ? uri(space.vertexVID(id))
                : objs(routed.stream().map(target -> null == target.vid() ? noobj() : uri(target.vid())));
    }

    /**
     * {@code {V|E}/<id>} — the element part of a routed graph address, written through the space's own routes (an
     * address is {@code /g/V/1} for a path route and {@code g:V/1} for a scheme route; both are the same element).
     */
    private static DataPath elementPath(final fURI address) {
        return Machine.current().memory().getSpaceFor(address) instanceof grphSpace space
                ? DataPath.withoutDB(Space.Helper.routeFromSpace(address, space.routes()))
                : null;
    }

    /**
     * The element address a run's seed read names, when it is received in a graph space; else null. A CONCRETE address
     * ({@code V/1}) folds one element, and an element-kind WILDCARD ({@code V/+}) folds them all: {@code g:V/+}
     * compiles to {@code g.V()}, so the read and the traversal are one traversal.
     */
    private static fURI seedAddress(final Inst inst) {
        if (!FROM_INST_TID.equals(inst.tid().basePath())) return null;      // @<uri> names the address, it does not read it
        final Obj arg = inst.arg(0);
        if (!arg.isUri()) return null;
        final fURI address = arg.uriValue();
        final DataPath path = elementPath(address);
        final Level level = elementLevel(path);
        // an entry the graph takes as no id (V/marko where its vertex ids are longs) names no element to seed a traversal from
        return null == level || (!path.entryIsWildcard() && !Machine.current().memory().<grphSpace>getSpaceFor(address)
                .isId(path.entry(), Level.EDGE == level ? Edge.class : Vertex.class)) ? null : address;
    }

    /**
     * The single {@code gremlin(...)} call a run becomes. A folded seed makes it INITIAL — dom {@code noobj}, the
     * address as the first argument, and the complete script — so the read and the whole traversal are one round trip.
     * Without a seed it maps the element lhs it is applied to. The rng follows the run's last step, and the run's
     * points ride on the call, so {@code outE{2}(k).inV()} keeps its coefficient. A step's {@code c()} is its span
     * times its point, and the script already traversals the span ({@code repeat()}): the call counts the points alone.
     */
    private static Inst fusedGremlin(final List<Inst> run, final fURI seed, final String suffix, final fURI range) {
        final cInt coefficient = run.stream().map(inst -> inst.tid().p()).reduce(cInt.ONE(), cInt::mult);
        final cInt coefficiented = coefficient.isOne() ? null : coefficient;
        // a mapped call takes ONE element, as its first step does: the swarm feeds it each obj, and the processor
        // carries a bulked element's count onto its traversal ({2}josh traversals as two joshes). A rec{*} dom made it a barrier
        // whose body traversed {2}josh once
        if (null == seed)
            return instC(GREMLIN_INST_TID.dom(REC_TID).rng(range).c(coefficiented),
                    lst(str(suffix)),
                    (lhs, inst) -> gremlin(lhs, inst.arg(0).strValue()));
        final DataPath address = elementPath(seed);
        return instC(GREMLIN_INST_TID.dom(NOOBJ_TID).rng(range).c(coefficiented),
                lst(uri(seed), str(elementSeed(address) + "." + suffix)),
                (_, inst) -> Machine.current().memory().getSpaceFor(inst.arg(0).uriValue()) instanceof grphSpace space
                        ? runGremlin(space, shared(inst.arg(0).uriValue(), inst.arg(1).strValue()))
                        : fail(MTronException.of("a fused gremlin traversal needs a graph address, not %s", address)));
    }

    /**
     * A PLACED SEED WALKS ITS PLACE'S SHARE (Marko, 2026-12-01): a wildcard seed read where its route placed it
     * ({@code ?hop}) starts from the elements its place holds ({@link studio.phaseshift.metatron.isa.Space.Helper#share},
     * read through the space), not every element its store holds, as a peer that loads the whole graph holds more than
     * its share: {@code g.V().outE()} at //1 is {@code g.V(1,4).outE()}, and an empty share traversals nothing
     * ({@code g.V().limit(0)}), never {@code g.V()}'s every vertex. The share is collected before the traversal, a routing
     * barrier, and the traversal answers what each element's own traversal would: the share commutes with a step that stays at its
     * element's place (Δ_p(V)·outE = Δ_p(V·outE), an edge living with its out-vertex).
     */
    private static String shared(final fURI seed, final String script) {
        final String all = elementSeed(elementPath(seed));
        if (!seed.hasQ(HOP) || !all.endsWith("()") || !script.startsWith(all))
            return script;
        final List<String> ids = Machine.read(seed).stream().filter(Obj::hasVID)
                .map(element -> elementPath(element.vid()).entry()).toList();
        return (ids.isEmpty() ? all + ".limit(0)"
                : all.substring(0, all.length() - 1) + ids.stream().map(grphSpace::gremlinId).collect(Collectors.joining(",")) + ")")
                + script.substring(all.length());
    }

    /**
     * The run as a Gremlin traversal suffix — the artifact {@code explain()} shows and {@code gremlin()} accepts.
     * <p>
     * A RANGED OR OPEN SPAN IS GREMLIN'S {@code repeat()}, the traversal {@link Inst.Helper#runs} takes: each loop is one
     * step past the last, and the runs from the span's min on are emitted, the zero-step run by an {@code emit()}
     * before the loop, the runs from one on by an {@code emit()} after it, and those from m on by
     * {@code emit(loops().is(gte(m)))}. A max ends the loop after that many steps ({@code times(n)} hands on the last
     * run), and an open span loops until no traverser is left, where the traversal halts: {@code {0,2}out()} is
     * {@code emit().repeat(out()).times(2)}, and {@code {2,}out()} is {@code repeat(out()).emit(loops().is(gte(2)))}.
     */
    private static String gremlinSuffix(final Inst inst, final String template) {
        final String step = (template.contains("%s") ? template.formatted(quotedArguments(inst)) : template)
                .replace("hasLabel().", "");
        final cInt span = inst.tid().s();
        return span.isOne() ? step : (0L == span.min() ? "emit()." : "") + "repeat(" + step + ")"
                + (1L == span.min() ? ".emit()" : 1L < span.min() ? ".emit(loops().is(gte(" + span.min() + ")))" : "")
                + (null == span.max() ? "" : ".times(" + span.max() + ")");
    }

    /**
     * An instruction's arguments as a Gremlin argument list: {@code knows,created} ⇒ {@code 'knows','created'}. A
     * pattern ({@code +}, {@code #}) takes every label or key, as the traversal reads it, so the list is then empty:
     * {@code outE(+)} is Gremlin's {@code outE()}, never {@code outE('+')}, which no edge is labeled.
     */
    private static String quotedArguments(final Inst inst) {
        final List<String> arguments = new ArrayList<>();
        for (final Obj arg : inst.args().lstValue()) {
            if (arg.isUri() && arg.uriValue().hasPattern())
                return "";
            if (arg.isUri() || arg.isStr())
                arguments.add("'" + (arg.isUri() ? arg.uriValue().name() : arg.strValue()) + "'");
        }
        return String.join(",", arguments);
    }

    /// ── GREMLIN EXECUTION ──────────────────────────────────────────────────────────────────────────────────

    /**
     * One script engine per thread: a factory+manager per evaluation is pure setup cost. The benchmark's script and
     * traversal sides evaluate their Gremlin on it too ({@link GrphBenchmarkTool}).
     */
    static final ThreadLocal<GremlinScriptEngine> GREMLIN_ENGINE =
            ThreadLocal.withInitial(() -> {
                final GremlinLangScriptEngineFactory factory = new GremlinLangScriptEngineFactory();
                factory.setCustomizerManager(new DefaultGremlinScriptEngineManager());
                return factory.getScriptEngine();
            });

    /**
     * Run a Gremlin expression. A script beginning with {@code g} is COMPLETE and executes on the graph space it
     * is applied to; anything else is a TRAVERSAL SUFFIX traversed from the lhs vertex or edge ({@link #suffixTraversal}).
     * <p>
     * The lhs may be ONE element or MANY: a wildcard read hands the suffix an {@link studio.phaseshift.metatron.isa.m.type.Objs},
     * and {@link Obj#stream()} traverses both structures the same way, one traversal per element. Elements come back as
     * this space's vertices' records and edges' relations (and a {@code !route} vertex resolves to what it points at).
     */
    private static Obj gremlin(final Obj lhs, final String expression0) {
        final String expression = expression0.trim();
        if (expression.startsWith("g.") || expression.startsWith("g[")) {
            if (!(lhs instanceof grphSpace space))
                return fail(MTronException.of("a complete gremlin script is applied to a graph space, not %s", lhs));
            return runGremlin(space, expression);
        }
        final List<Obj> traversals = new ArrayList<>();
        lhs.stream().forEach(element -> traversals.add(suffixTraversal(element, expression)));
        for (final Obj traversal : traversals)
            if (traversal.isFail())
                return traversal;     // a member that is not a graph element is the failure, not an objs of it
        return objs(traversals.stream());
    }

    /**
     * ONE element's suffix traversal: a vertex from its live element, else from the address its record carries, and an
     * edge, its relation, from the edge's address ({@code g.E(<id>)}), where the relation is anchored (Marko, 2026-12-27:
     * an edge is its relation). A relation {@code *} read is a value at no address, and names no edge to run from.
     */
    private static Obj suffixTraversal(final Obj element, final String expression) {
        final String traversal = expression.startsWith(".") ? expression : "." + expression;
        if (element instanceof ElementRec<?> live)
            return runGremlin(live.space(), elementSeed(live.element() instanceof Edge, String.valueOf(live.element().id())) + traversal);
        if ((element.isRec() || element.isRel()) && null != element.vid()
                && Machine.current().memory().getSpaceFor(element.vid()) instanceof grphSpace space) {
            // an edge's relation, or a record that crossed the wire: the address names the space and the element
            final DataPath dp = elementPath(element.vid());
            if (null != dp && dp.hasCollection() && dp.hasEntry())
                return runGremlin(space, elementSeed(dp) + traversal);
        }
        return fail(MTronException.of("a gremlin suffix needs a graph element, not %s", element));
    }

    /**
     * One script, one space: each element the traversal returns is this space's rec, and a {@code !route} vertex is
     * what it points at, as inV() and outV() read it. A VALUE IS READ AS ITS ELEMENT READS IT (review, 2026-12-30):
     * as ElementMap reads a property ({@link ObjTP3Serializer#tp3FromValue}), so values('k') returns what the element's
     * >>k does, a uri the graph keeps as {@code <...>} a uri, and a keyed read folds with the pushdown on as it reads
     * with it off. The benchmark's space side runs scripts here too ({@link GrphBenchmarkTool}).
     */
    static Obj runGremlin(final grphSpace space, final String script) {
        return runGremlin(space, script, row -> row instanceof Vertex vertex
                ? grphSpace.dereference(space, vertex)
                : row instanceof Edge edge ? space.relation(edge) : ObjTP3Serializer.tp3FromValue(row));
    }

    /**
     * One script, one space, the one place a script is evaluated: each row of the traversal is the obj {@code rows}
     * maps it to, and a script that is no traversal is the obj its value is.
     * <p>
     * AN INTERRUPT ENDS THE TRAVERSAL AS A FAIL, AND STAYS SET (2026-11-16), as the processor's run of a span returns one:
     * an open span on a cycle ({@code {*}both()}) is a {@code repeat()} that never runs dry. TinkerPop asks once a traverser and
     * clears the flag as it throws, so the flag is set again for the callers above (a mapped call is one traversal per
     * element, and the next one would loop on). A bulked traverser hands out its object once per bulk without asking, so
     * each row asks.
     */
    private static Obj runGremlin(final grphSpace space, final String script, final Function<Object, Obj> rows) {
        try {
            final GremlinScriptEngine engine = GREMLIN_ENGINE.get();
            engine.put("g", space.sjvm());
            final Object result = engine.eval(script);
            if (result instanceof Traversal<?, ?> traversal)
                return objs(IteratorUtils.stream(traversal.asAdmin()).map(row -> {
                    if (Thread.currentThread().isInterrupted())
                        throw new TraversalInterruptedException();
                    return rows.apply(row);
                }));
            return ObjTP3Serializer.tp3FromValue(result);
        } catch (final TraversalInterruptedException e) {
            Thread.currentThread().interrupt();
            return fail("gremlin traversal interrupted: %s", script);
        } catch (final Exception e) {
            return fail(e);
        }
    }

    /**
     * {@code g.V(<id>)} / {@code g.E(<id>)} — one element's seed (a numeric id is a literal, else quoted).
     */
    private static String elementSeed(final boolean edge, final String id) {
        return edge ? "g.E(" + grphSpace.gremlinId(id) + ")" : "g.V(" + grphSpace.gremlinId(id) + ")";
    }

    /**
     * {@code g.V()} / {@code g.V(<id>)} — the seed an element ADDRESS names. A wildcard entry ({@code V/+}) is ALL
     * of them, so {@code g:V/+.out(knows)} compiles to the single traversal {@code g.V().out('knows')}.
     */
    private static String elementSeed(final DataPath address) {
        final boolean edge = "E".equalsIgnoreCase(address.collection());
        final String entry = address.entry();
        return "+".equals(entry) || "#".equals(entry)
                ? (edge ? "g.E()" : "g.V()")
                : elementSeed(edge, entry);
    }

    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////

    @Override
    public void setup() {
        // a property graph's algebra, staged every set up as the /m algebras are (mInstSet.setup): its roles are this
        // boot's instructions
        grphTypes.declareAlgebras();
        // pgrph:E names a graph's edges in every machine that imports grph (Marko, 2026-12-28), as an import's prefix names
        // its instruction set
        Machine.current().instset().registerPrefix(f(grphTypes.PGRPH_TID.name()), grphTypes.PGRPH_TID);
        PendingWrites.write(GREMLIN_STEPS_VID, GREMLIN_STEPS);
        // A PLAN READS ELEMENTS (2026-11-25), so it declines a source the space reads flat: kv_store, and a collection no
        // element carries. After two flat writes, */g/kv_scratch/+.count() traversals 2 and its label count answered 0
        final BiPredicate<grphSpace, List<Inst>> elementGuard = (space, matches) -> !matches.getFirst().arg(0).isUri()
                || !space.readsFlat(space.redirect(matches.getFirst().arg(0).uriValue(), true));
        // A SUM AGGREGATES ONE PROPERTY (2026-11-26), the one its source names (DBRewriteBuilder.fieldPath, property). A
        // property holds no path below it, so +>>age/x and +/age>>x are left to the traversal, which sums nothing to 0, where
        // values(age) summed the ages
        final BiPredicate<grphSpace, List<Inst>> propertyGuard = (space, matches) -> {
            if (!elementGuard.test(space, matches)) return false;
            final DataPath dp = DBRewriteBuilder.fieldPath(space, matches);
            return null != dp && null != property(space, dp);
        };
        // AN EDGE IS ITS RELATION (Marko, 2026-12-27), which no record pattern matches and no field orders, so a where, an
        // order and a dedup over an edge collection are the traversal's: has(weight) returned the edges it filters out
        final BiPredicate<grphSpace, List<Inst>> recordGuard = (space, matches) -> elementGuard.test(space, matches)
                && !readsEdges(space, matches);
        this.jvm().putAll(mutableMap(
                uri(CONSTQ), lst(ObjTP3Serializer.single()),
                uri(TYPE), lst(docWrap(GRPH_SPACE_TYPE, "a space for graph traversal"),
                        grphTypes.PGRPH_TYPE, grphTypes.PGRPH_E_TYPE),
                uri(INST), lst(docWrap(instC(GREMLIN_INST_TID.dom(ALL).rng(ALL.maybeSome()), lst(STR_TYPE),
                                        (lhs, inst) -> gremlin(lhs, inst.arg(0).strValue())),
                                "a graph space, a vertex or an edge", "the gremlin result", Map.of(),
                                "executes a gremlin expression: a full script (\"g.V().count()\") on a graph space, or a traversal suffix (\"out('knows').values('name')\") traversed from the lhs vertex or edge, g.V(<id>) or g.E(<id>) — the form a fused run compiles to"),
                        docWrap(instC(LABEL_INST_TID.dom(ALL).rng(URI_TID), lst(), (lhs, inst) -> label(lhs)),
                                "a vertex or an edge", "its label", Map.of(),
                                "returns the label of the lhs vertex or edge: an edge's, its relation's type's name, and a vertex's, the label its record's type names"),
                        docWrap(instC(VALUES_INST_TID.dom(ALL).rng(ALL.maybeSome()), lst(T(URI_TID.maybeSome())), grphInstSet::propertyValues),
                                "a vertex or an edge", "the property values", mutableMap(jnt(0), "zero or more property keys"),
                                "returns the values of the lhs vertex's or edge's arg-keyed properties, all of them when no key is named: an edge's, below it at its prop, as its >> reads them"),
                        InstBuilder.build()
                                .tid(INV_INST_TID)
                                .dom(ALL, "an edge: its relation, or the record a label its graph routes away reads")
                                .rng(REC_TID.maybe(), "the incoming vertex, or nothing when the edge's label is not among the arg labels")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels: the endpoint only of an edge whose label is among them")
                                .desc("returns the lhs edge head vertex, if the edge's label is among the arg labels")
                                .body((lhs, inst) -> labeled(lhs, inst) ? edgeVertex(lhs, Direction.IN) : noobj())
                                .converse(INE_INST_TID.dom(REC_TID).rng(LABELED_EDGES).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(OUTV_INST_TID)
                                .dom(ALL, "an edge: its relation, or the record a label its graph routes away reads")
                                .rng(REC_TID.maybe(), "the outgoing vertex, or nothing when the edge's label is not among the arg labels")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels: the endpoint only of an edge whose label is among them")
                                .desc("returns the lhs edge tail vertex, if the edge's label is among the arg labels")
                                .body((lhs, inst) -> labeled(lhs, inst) ? edgeVertex(lhs, Direction.OUT) : noobj())
                                .converse(OUTE_INST_TID.dom(REC_TID).rng(LABELED_EDGES).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(BOTHV_INST_TID)
                                .dom(ALL, "an edge: its relation, or the record a label its graph routes away reads")
                                // rec{*}, as out/in/both state theirs: a declared rec{2} failed the range check on the first
                                // answer (a stream of two distinct recs), order-dependently (2026-11-22)
                                .rng(REC_TID.maybeSome(), "both vertices: the edge's head and tail")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels: the endpoint only of an edge whose label is among them")
                                .desc("returns the lhs edge's head and tail vertices, if the edge's label is among the arg labels")
                                .body((lhs, inst) -> labeled(lhs, inst) ? edgeVertices(lhs) : noobj())
                                .converse(BOTHE_INST_TID.dom(REC_TID).rng(LABELED_EDGES).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(OUT_INST_TID)
                                .dom(REC_TID, "a vertex")
                                .rng(REC_TID.maybeSome(), "out adjacent vertices")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels")
                                .desc("returns the lhs vertex arg-adjacent outgoing vertices")
                                .body((lhs, inst) -> vertexTraversal(lhs, inst, Direction.OUT))
                                .converse(IN_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome()).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(IN_INST_TID)
                                .dom(REC_TID, "a vertex")
                                .rng(REC_TID.maybeSome(), "in adjacent vertices")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels")
                                .desc("returns the lhs vertex arg-adjacent incoming vertices")
                                .body((lhs, inst) -> vertexTraversal(lhs, inst, Direction.IN))
                                .converse(OUT_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome()).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(BOTH_INST_TID)
                                .dom(REC_TID, "a vertex")
                                .rng(REC_TID.maybeSome(), "both adjacent vertices")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels")
                                .desc("returns the lhs vertex arg-adjacent incoming and outgoing vertices")
                                .body((lhs, inst) -> vertexTraversal(lhs, inst, Direction.BOTH))
                                .converse(BOTH_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome()).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(OUTE_INST_TID)
                                .dom(REC_TID, "a vertex")
                                .rng(LABELED_EDGES, "out adjacent edges, of the types their labels name")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels")
                                .desc("returns the lhs vertex arg-adjacent outgoing edges")
                                .body((lhs, inst) -> edgeTraversal(lhs, inst, Direction.OUT))
                                .converse(OUTV_INST_TID.dom(ALL).rng(REC_TID.maybe()).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(INE_INST_TID)
                                .dom(REC_TID, "a vertex")
                                .rng(LABELED_EDGES, "in adjacent edges, of the types their labels name")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels")
                                .desc("returns the lhs vertex arg-adjacent incoming edges")
                                .body((lhs, inst) -> edgeTraversal(lhs, inst, Direction.IN))
                                .converse(INV_INST_TID.dom(ALL).rng(REC_TID.maybe()).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        InstBuilder.build()
                                .tid(BOTHE_INST_TID)
                                .dom(REC_TID, "a vertex")
                                .rng(LABELED_EDGES, "both adjacent edges, of the types their labels name")
                                .argLst(T(URI_TID.maybeSome()), "zero or more edge labels")
                                .desc("returns the lhs vertex arg-adjacent incoming and outgoing edges")
                                .body((lhs, inst) -> edgeTraversal(lhs, inst, Direction.BOTH))
                                .converse(BOTHV_INST_TID.dom(ALL).rng(REC_TID.maybeSome()).args(URI_TID.maybeSome()))
                                .law(Law.pure)
                                .create(),
                        // >> ON AN EDGE READS ITS PROPERTIES (Marko, 2026-12-28: "If >> works. I would get rid of prop(), but keep
                        // V/+/prop and E/+/prop as the references for properties", and then: "its the <type>/prop that is the
                        // type. which means its g:V/<id> that is the address"): an edge is its relation, whose generic >> reads
                        // its domain, and its properties are below its address, at its prop, read as values, as a vertex's
                        // >>name reads its record, whose address, g:V/<id>, is its properties' reference. It is pure (Marko,
                        // 2026-12-29: "the pure edge >>"): a step into a value the stream carries, its properties behind its
                        // address, reads them where it runs, as a step into a rec field does
                        InstBuilder.build()
                                .tid(RSHIFT_INST_TID, "the properties of the lhs edge")
                                .dom(grphTypes.PGRPH_E_TID, "an edge of a graph: its relation, at the graph's E/<id>")
                                .rng(ALL.maybeSome(), "the property values the arg selects")
                                .argLst(T(C.maybeSome()), "the property key, or the path to descend by")
                                .desc("descends into the lhs edge's properties, at its prop (sugar'd >>): @g:E/7>>weight is the weight of the edge at g:E/7, and outE(knows)>>weight the weights of the knows edges")
                                .body((lhs, inst) -> Rec.Helper.rshiftRec(properties(lhs).orElse(rec0()).asRec(), inst.arg(0)))
                                .law(Law.pure)
                                .create(),
                        docWrap(instC(ADDE_INST_TID.dom(ALL).rng(REL_TID.maybeSome()),
                                        lst(URI_TYPE, T(ALL.some()), T(REC_TID.maybe())), grphInstSet::addEdge),
                                "a vertex address or an object carrying its vid", "the new edges",
                                Map.of(), "adds a labeled edge from the lhs vertex to each target vertex, with optional properties; every edge is type checked against its label's declared type before any is written")),
                uri(REWRITE), lst(
                        docWrap(CommonRewrites.countRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_count"),
                                (space, dp) -> space.elements(dp.collection()).count().next(),
                                elementGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's count()-reducer for vrtx, edge and label collections"),
                        docWrap(CommonRewrites.sumColumnRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_sum"),
                                // nothing to sum is the sum's seed, as sql_sum_column's SUM over no row answers
                                (grphSpace space, DataPath dp) -> space.elements(dp.collection()).values(property(space, dp)).sum().tryNext().orElse(0L),
                                propertyGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's sum()-reducer over an element property"),
                        docWrap(CommonRewrites.skipRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_skip"),
                                (space, dp, skip) -> objs(IteratorUtil.stream(space.elements(dp.collection()).skip(skip))
                                        .map(space::element)),
                                elementGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's skip()-barrier for vrtx, edge and label collections"),
                        docWrap(CommonRewrites.offsetLimitRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_skip"),
                                GRPH_REWRITE_TID.extend("gremlin_skip_limit"),
                                (space, dp, skip, limit) -> objs(IteratorUtil.stream(space.elements(dp.collection()).skip(skip).limit(limit))
                                        .map(space::element))
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "fuses skip+limit into a single gremlin skip().limit()"),
                        docWrap(CommonRewrites.orderRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_order"),
                                // ONE SORTED LST, as order() answers and sql_order does: the >- after it splits the lst into
                                // its elements. A stream of vertices let >- split each vertex into its properties instead
                                (space, dp, columns) -> {
                                    final Iterator<? extends Element> ordered = null == columns || columns.isEmpty()
                                            ? space.elements(dp.collection()).order()
                                            : space.elements(dp.collection()).order().by(columns.get(0));
                                    return lst(IteratorUtil.stream(ordered)
                                            .map(e -> space.element(e))
                                            .toList());
                                },
                                recordGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's order()-by for vrtx, edge and label collections"),
                        docWrap(CommonRewrites.dedupRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_dedup"),
                                (space, dp, columns) -> {
                                    final Iterator<? extends Element> deduped = null == columns || columns.isEmpty()
                                            ? space.elements(dp.collection()).dedup()
                                            : space.elements(dp.collection()).dedup().by(columns.get(0));
                                    return objs(IteratorUtil.stream(deduped)
                                            .map(space::element));
                                },
                                recordGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's dedup()-by for vrtx, edge and label collections"),
                        docWrap(CommonRewrites.limitRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_limit"),
                                (space, dp, limit) -> objs(IteratorUtil.stream(space.elements(dp.collection()).limit(limit))
                                        .map(space::element)),
                                elementGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's limit()-barrier for vrtx, edge and label collections"),

                        // Optimize: from(<collection>/+).isa([field=>value]) → has(field, predicate) over the collection's elements
                        docWrap(CommonRewrites.whereRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_where").dom(GRPH_SPACE_TID).rng(REC_TID.maybeSome()),
                                (space, dp, filterClause) -> objs(IteratorUtil.stream(whereTraversal(space, dp, filterClause))
                                        .map(space::element)),
                                GremlinRewriteUtils.PREDICATE_JOINER,
                                GremlinRewriteUtils.CONDITION_FORMATTER,
                                recordGuard
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's has()-filtering for vrtx, edge and label collections"),

                        // THE SHARED FUSIONS, as tble's and dcmnt's: each matches the native where by its address, never a
                        // name that merely contains it (gremlin_where_limit.count() is not a filtered count), mints a source
                        // op ({0}, not #{*}, which the processor ran as a barrier and counted twice), and queries when it
                        // runs, never while it rewrites
                        docWrap(CommonRewrites.whereCountRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_where"),
                                GRPH_REWRITE_TID.extend("gremlin_where_count"),
                                (space, dp, filterClause) -> whereTraversal(space, dp, filterClause).count().next()
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's has().count() filtering-reduction for vrtx, edge and label collections"),
                        docWrap(CommonRewrites.whereLimitRewrite(
                                grphSpace.class,
                                GRPH_REWRITE_TID.extend("gremlin_where"),
                                GRPH_REWRITE_TID.extend("gremlin_where_limit"),
                                (space, dp, filterClause, limit) -> objs(IteratorUtil.stream(whereTraversal(space, dp, filterClause).limit(limit))
                                        .map(space::element))
                        ), "pre-rewrite code", "post-rewrite code", Map.of(), "leverages gremlin's has().limit() filtering-barrier for vrtx, edge and label collections"),
                        // EDGES MULTIPLY AS THEIR ARROWS: listed before the pushdown, which compiles each read of edges
                        // and the split this writes after it into one slice
                        docWrap(InstSet.Helper.rewriter(EDGE_ARROWS_TID, grphInstSet::edgeArrows),
                                "pre-rewrite code", "post-rewrite code", Map.of(),
                                "multiplies, sums and transposes reads of edges as their arrows, each edge its tail's address to its head's"),
                        // ONE SERVER-SIDE TRAVERSAL PER RUN: a maximal chain of instructions that has a Gremlin step
                        // in GREMLIN_STEPS becomes a single gremlin(...) call (this subsumes the old outE+inV→out /
                        // inE+outV→in pair rules, and keeps the pair's label AND the run's coefficient).
                        docWrap(InstSet.Helper.rewriter(GREMLIN_PUSHDOWN_TID, grphInstSet::fuseGremlinRuns),
                                "pre-rewrite code", "post-rewrite code", Map.of(),
                                "compiles a maximal run of Gremlin-backed instructions into one gremlin(...) call"))));
        docWrap(this, "from vertex to vertex, the edge of the metatron is traversed");
        super.setup();
    }

    /**
     * THE PROPERTY A PATH BELOW A COLLECTION'S ELEMENTS NAMES, as Gremlin's values() reads it, else null: a vertex's at its
     * field ({@code person/+/age}), and an edge's below its prop ({@code knows/+/prop/weight}), where a traversal below
     * the edge reaches it ({@link grphSpace#traverse}).
     */
    private static String property(final grphSpace space, final DataPath dp) {
        if (!space.isEdgeCollection(dp.collection()))
            return dp.hasExtension() ? null : dp.field();
        return PROP.equals(dp.field()) && dp.hasExtension() && 1 == dp.extension().segmentLength() ? dp.extension().name() : null;
    }

    /** Whether a plan's source reads a collection of edges, as the schema states it ({@link grphSpace#isEdgeCollection}). */
    private static boolean readsEdges(final grphSpace space, final List<Inst> matches) {
        if (!matches.getFirst().arg(0).isUri()) return false;
        final DataPath dp = space.dataPath(space.redirect(matches.getFirst().arg(0).uriValue(), true));
        return dp.hasCollection() && space.isEdgeCollection(dp.collection());
    }

    /**
     * THE TRAVERSAL A PUSHED-DOWN WHERE STARTS FROM: {@code has(field, predicate)} over the collection's elements, for the
     * clause the where rewrite formatted. The where op, its count and its limit read it, so each refuses an unreadable
     * clause alike.
     */
    private static GraphTraversal<? extends Element, ? extends Element> whereTraversal(final grphSpace space, final DataPath dp, final String filterClause) {
        final org.apache.tinkerpop.gremlin.process.traversal.P<?> pred = parseGremlinPredicate(filterClause);
        final String field = extractPredicateField(filterClause);
        if (pred == null || field == null)
            throw MTronException.of("unable to parse where-predicate: %s", filterClause);
        return space.elements(dp.collection()).has(field, pred);
    }

    /**
     * Parse a SQL-like WHERE clause into a Gremlin P predicate.
     * Handles: "field > value", "field = value", "field < value",
     * "field >= value", "field <= value", "field <> value".
     */
    private static org.apache.tinkerpop.gremlin.process.traversal.P<?> parseGremlinPredicate(final String whereClause) {
        if (whereClause == null || whereClause.isBlank()) return null;
        final String[] ops = {">=", "<=", "<>", ">", "<", "="};
        for (final String op : ops) {
            final int idx = whereClause.indexOf(op);
            if (idx > 0) {
                final String valueStr = whereClause.substring(idx + op.length()).trim();
                final Object value = parsePredicateValue(valueStr);
                return switch (op) {
                    case "=" -> org.apache.tinkerpop.gremlin.process.traversal.P.eq(value);
                    case ">" -> org.apache.tinkerpop.gremlin.process.traversal.P.gt((Comparable) value);
                    case "<" -> org.apache.tinkerpop.gremlin.process.traversal.P.lt((Comparable) value);
                    case ">=" -> org.apache.tinkerpop.gremlin.process.traversal.P.gte((Comparable) value);
                    case "<=" -> org.apache.tinkerpop.gremlin.process.traversal.P.lte((Comparable) value);
                    case "<>" -> org.apache.tinkerpop.gremlin.process.traversal.P.neq(value);
                    default -> null;
                };
            }
        }
        return null;
    }

    /**
     * Extract the field name from a SQL WHERE condition like "value > 5"
     */
    private static String extractPredicateField(final String whereClause) {
        if (whereClause == null || whereClause.isBlank()) return null;
        final String[] ops = {">=", "<=", "<>", ">", "<", "=", " IS NOT NULL"};
        for (final String op : ops) {
            final int idx = whereClause.indexOf(op);
            if (idx > 0) return whereClause.substring(0, idx).trim();
        }
        return null;
    }

    /**
     * Parse a value string: handle quoted strings, booleans, numbers
     */
    private static Object parsePredicateValue(final String valueStr) {
        if (valueStr.startsWith("'") && valueStr.endsWith("'"))
            return valueStr.substring(1, valueStr.length() - 1).replace("''", "'");
        if ("TRUE".equalsIgnoreCase(valueStr)) return true;
        if ("FALSE".equalsIgnoreCase(valueStr)) return false;
        try {
            return Integer.parseInt(valueStr);
        } catch (NumberFormatException ignored) {
        }
        try {
            return Double.parseDouble(valueStr);
        } catch (NumberFormatException ignored) {
        }
        return valueStr;
    }
}
