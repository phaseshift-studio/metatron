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

 import org.apache.commons.configuration2.BaseConfiguration;
 import org.apache.commons.configuration2.Configuration;
 import org.apache.tinkerpop.gremlin.driver.Cluster;
 import org.apache.tinkerpop.gremlin.driver.remote.DriverRemoteConnection;
 import org.apache.tinkerpop.gremlin.process.traversal.AnonymousTraversalSource;
 import org.apache.tinkerpop.gremlin.process.traversal.Traversal;
 import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversal;
 import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversalSource;
 import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.__;
 import org.apache.tinkerpop.gremlin.structure.*;
 import org.apache.tinkerpop.gremlin.structure.io.binary.TypeSerializerRegistry;
 import org.apache.tinkerpop.gremlin.structure.util.GraphFactory;
 import org.apache.tinkerpop.gremlin.structure.util.detached.DetachedVertex;
 import org.apache.tinkerpop.gremlin.structure.util.reference.ReferenceVertex;
 import org.apache.tinkerpop.gremlin.tinkergraph.structure.AbstractTinkerGraph;
 import org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph;
 import org.apache.tinkerpop.gremlin.util.ser.GraphBinaryMessageSerializerV1;
 import org.janusgraph.graphdb.tinkerpop.JanusGraphIoRegistry;
 import studio.phaseshift.metatron.furi.DataPath;
 import studio.phaseshift.metatron.furi.QProc;
 import studio.phaseshift.metatron.furi.fURI;
 import studio.phaseshift.metatron.furi.q.QCollection;
 import studio.phaseshift.metatron.isa.AbstractDataPathSpace;
 import studio.phaseshift.metatron.isa.SchemaSpace;
 import studio.phaseshift.metatron.isa.Space;
 import studio.phaseshift.metatron.isa.m.db.grph.grphInstSet;
 import studio.phaseshift.metatron.isa.m.db.grph.grphTypes;
 import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
 import studio.phaseshift.metatron.isa.m.type.*;
 import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
 import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
 import studio.phaseshift.metatron.isa.m.mach.type.Machine;
 import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
 import studio.phaseshift.metatron.util.CommonUtil;
 import studio.phaseshift.metatron.util.IteratorUtil;
 import studio.phaseshift.metatron.util.MTronException;
 import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

 import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
 import java.util.function.BiFunction;
 import java.util.function.Function;
 import java.util.function.Supplier;
 import java.util.stream.Stream;

 import static studio.phaseshift.metatron.Tokens.*;
 import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
 import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
 import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN;
 import static studio.phaseshift.metatron.isa.m.mInstSet.REC_TYPE;
 import static studio.phaseshift.metatron.isa.m.mInstSet.SCHEMA_CONFIG;
 import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
 import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
 import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
 import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
 import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
 import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
 import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
  import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
 import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
 import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

 /*
  * A GRAPH STORES AND QUERIES ITS ELEMENTS, AND DERIVES NO TYPE (Marko, 2026-12-26: "In no universe is it okay to do a
  * linear scan of the database to derive types. The user creates a schema"). Its labels' types, and its V's and E's, are
  * the ones its schema states, declared at mount; a label's kind is the schema's to say (InstSet.Helper.isMember); and
  * a write is type checked by the type checker alone. SchemaSpace's contract still describes the stores that infer (a store's
  * collections read from it, a write admitted by the space, an undeclared collection widened, lazy discovery), which a
  * graph no longer does: collections() lists nothing, fields() is empty, and nothing here calls SchemaSpace.Helper's
  * inference or admit, until the other stores stop too and the contract follows.
  *
  * @author Marko A. Rodriguez (http://markorodriguez.com)
  */
 public class grphSpace extends AbstractDataPathSpace<GraphTraversalSource> implements SchemaSpace, QCollection.SchemaDeclarations {

     public static final ObjSerializer<String> SERIALIZER = ObjmtronSerializer.single();

     protected static final String AUTO_TX = "auto_tx";
     /**
      * Config key for loading one of TinkerPop's toy datasets, named by its {@link GraphLoader} key
      * ({@code <org.apache.tinkerpop.gremlin.LoadGraphWith.GraphData.MODERN>}).
      */
     public static final String DATASET = "dataset";

     /**
      * Reserved vertex label for the flat key-value namespace, mirroring
      * tbleSpace/dcmntSpace's {@code kv_store}.  URIs whose first segment is this
      * label are stored as {@code kv_store}-labeled vertices with a {@code key}
      * (full relative path) and a serialized {@code value} property.
      */
     public static final String KV_STORE = "kv_store";
     // Property names on the flat kv_store vertex. Namespaced to avoid JanusGraph's
     // protected namespace ("key"/"value") and to keep the serialized-string value
     // from colliding with a graph vertex's own "value" field (type-enforced globally).
     public static final String KV_KEY = "mtron_key";
     public static final String KV_VALUE = "mtron_value";

     /**
      * Tracked for proper cleanup of the remote JanusGraph connection.
      */
     private transient DriverRemoteConnection remoteConnection;

     /**
      * Whether the underlying graph supports user-supplied IDs.
      * Embedded graphs ({@code gremlin.graph}) support them; remote backends don't.
      */
     private final boolean supportsUserSuppliedIds;

     public boolean supportsUserSuppliedIds() {
         return this.supportsUserSuppliedIds;
     }

     /**
      * Whether the graph keys its vertices, and its edges, on longs alone, refusing any other id: a TinkerGraph's LONG id
      * managers (grphSpace opens it with them unless its config names others), and the remote JanusGraph's vertices. A
      * JanusGraph writes its edge ids itself ({@code e8sl-loo8-wet-mtv4}).
      */
     private final boolean longVertexIds;
     private final boolean longEdgeIds;

     public static final fURI GRPH_SPACE_TID = grphInstSet.GRPH_ISA_TID.extend(SPACE).extend("grphspace");
     public static final Type GRPH_SPACE_TYPE = TypeBuilder.build()
             .tid(SPACE_TID)
             .vid(GRPH_SPACE_TID)
             .isaPredicate(rec(
                     uri(SCHEMA).maybe().asUri(), SCHEMA_CONFIG,
                     uri(CONFIG).maybe(), REC_TYPE))
             .constructor(
                     instC(INST_CTOR_TID.dom(ALL.maybe()).rng(GRPH_SPACE_TID),
                             lst(REC_TYPE),
                             (lhs, inst) -> {
                                 if (inst.arg(0).isFail())
                                     throw inst.arg(0).asFail().asException();
                                 return grphSpace.of(inst.arg(0).asRec(), inst.arg(0).vid());
                             })).create();

     /**
      * A config naming a {@code gremlin.graph} opens that graph embedded, a config or a host without one connects to a
      * remote graph, and neither is the config naming a TinkerGraph: it opens an empty one.
      */
     public static grphSpace of(final Rec grph, final fURI vid) {
         final Rec given = grph.at(CONFIG).orElse(rec());
         final Rec config = given.isEmpty() && grph.at(HOST).isNoObj()
                 ? rec(uri(Graph.GRAPH), uri(TinkerGraph.class.getName()))
                 : given;
         final GraphTraversalSource graphTraversalSource;
         final DriverRemoteConnection driverRemoteConnection;
         if (!config.at(uri(Graph.GRAPH)).isNoObj()) {
             graphTraversalSource = GraphFactory.open(toApacheConfiguration(config)).traversal();
             driverRemoteConnection = null;
         } else {
             TypeSerializerRegistry typeSerializerRegistry = TypeSerializerRegistry.build()
                     .addRegistry(JanusGraphIoRegistry.instance())
                     .create();
             Cluster cluster = Cluster.build()
                     .addContactPoints(grph.at(HOST).elements().map(e -> e.uriValue().host()).toList().toArray(new String[1]))
                     .port(grph.at(HOST).uriValue().port() == -1 ? 8182 : grph.at(HOST).uriValue().port())
                     .serializer(new GraphBinaryMessageSerializerV1(typeSerializerRegistry)).create();
             driverRemoteConnection = DriverRemoteConnection.using(cluster);
             graphTraversalSource = AnonymousTraversalSource.traversal().with(driverRemoteConnection);
         }
         final boolean supportsUserIds = driverRemoteConnection == null;
         try {
             // schema discovery and the dataset load run after the space has mounted: a failure must not leave it there
             return Space.Helper.construct(() -> {
                 final grphSpace space = new grphSpace(graphTraversalSource, grph.jvm(), vid, supportsUserIds);
                 space.remoteConnection = driverRemoteConnection;
                 SchemaSpace.Helper.mount(space);
                 return space;
             });
         } catch (final RuntimeException e) {
             try {
                 CommonUtil.close(graphTraversalSource);
                 CommonUtil.close(driverRemoteConnection);
             } catch (final RuntimeException closing) {
                 e.addSuppressed(closing);
             }
             throw e;
         }
     }

     /**
      * The config as the Apache Commons Configuration {@link GraphFactory#open} reads: each key with its value as a
      * string, a lst's values as a list of strings. A TinkerGraph keys its elements on longs, as a JanusGraph does
      * (Marko, 2026-12-23: "mtron's int::T is backed by a Java long. so we should use long as the canonical ID type"):
      * its LONG id managers convert the id a lookup names to the long it keys on, where its default ANY keys an element
      * on its id's own class, so an Integer lookup missed a vertex the graph had given a Long id. A config naming its
      * own id managers keeps them.
      */
     private static Configuration toApacheConfiguration(final Rec config) {
         final BaseConfiguration apacheConfig = new BaseConfiguration();
         config.logger().info("processing configuration: %s", config);
         config.elements().forEach(rel -> apacheConfig.setProperty(Str.Helper.cleanString(rel.first()),
                 rel.second().isLst()
                         ? rel.second().elements().map(Str.Helper::cleanString).toList()
                         : Str.Helper.cleanString(rel.second())));
         if (TinkerGraph.class.getName().equals(apacheConfig.getString(Graph.GRAPH)))
             Stream.of(AbstractTinkerGraph.GREMLIN_TINKERGRAPH_VERTEX_ID_MANAGER,
                             AbstractTinkerGraph.GREMLIN_TINKERGRAPH_EDGE_ID_MANAGER,
                             AbstractTinkerGraph.GREMLIN_TINKERGRAPH_VERTEX_PROPERTY_ID_MANAGER)
                     .filter(key -> !apacheConfig.containsKey(key))
                     .forEach(key -> apacheConfig.setProperty(key, AbstractTinkerGraph.DefaultIdManager.LONG.name()));
         return apacheConfig;
     }

     /** Find the mounted space that owns a native TinkerPop element. */
     public static grphSpace from(final Element element) {
         for (final Obj mounted : Machine.current().memory().spaces().jvm().values()) {
             if (mounted instanceof grphSpace space && space.sjvm().getGraph() == element.graph())
                 return space;
         }
         throw MTronException.of("no mounted graph space owns element %s", element.id());
     }

     protected fURI elementVID(final Element element) {
         return element instanceof Vertex ?
                 this.vertexVID(element.id()) :
                 Space.Helper.routeToSpace(f("E/" + element.id().toString()), this.routes());
     }

     /** The address of the vertex with this id, as the space's routes write it ({@code /g/V/1}, {@code g:V/1}). */
     public fURI vertexVID(final Object id) {
         return Space.Helper.routeToSpace(f("V").extend(String.valueOf(id)), this.routes());
     }

     /** The graph's vertices, as V reads them: what a pgrph's V reads when it is accessed. */
     public Obj vertices() {
         return this.read(Space.Helper.routeToSpace(f("V"), this.routes()));
     }

     /** The graph's edges, as E reads them: what a pgrph's E reads when it is accessed. */
     public Obj edges() {
         return this.read(Space.Helper.routeToSpace(f("E"), this.routes()));
     }

     /**
      * THE TID AN ELEMENT CARRIES: its label's declared type, else the bare label (a graph infers no type from its
      * elements, Marko 2026-12-26).
      */
     protected fURI elementTypeVid(final String label) {
         if (TIDS.isBound()) {
             final Tids read = TIDS.get();
             if (this == read.space()) {
                 final fURI known = read.tids().get(label);
                 if (null != known)
                     return known;
                 final fURI tid = this.declaredTid(label);
                 read.tids().put(label, tid);
                 return tid;
             }
         }
         return this.declaredTid(label);
     }

     private fURI declaredTid(final String label) {
         final Type declared = SchemaSpace.Helper.declared(this, label);
         return null == declared ? f(label) : declared.vid();
     }

     /**
      * A LABEL'S TID IS READ ONCE A READ (2026-12-24): a read of this space binds its labels' tids ({@link #read}), so the
      * declared type of each is read once (a q-proc read of its {@code ?typeq}, a read of the schema route), not once an
      * element: 8049 edges made 8062 {@code ?typeq} reads. A read declares no type, so a label's tid holds for the read.
      * The space is in the binding, as a read of another graph may run within this one's. A label's route
      * ({@link #labelRoute}) is read once a read too, as a traversal asks it once a vertex, its null held as a label the
      * graph keeps.
      */
     private record Tids(grphSpace space, Map<String, fURI> tids, Map<String, fURI> routes) {
     }

     private static final ScopedValue<Tids> TIDS = ScopedValue.newInstance();

     /**
      * WHETHER A LABEL NAMES VERTICES, AS THE SCHEMA STATES IT: its prop type is one of the terms of the schema's V/prop,
      * the sum of the vertex labels' prop types, which the schema's instruction set checks (InstSet.Helper.isMember),
      * never the graph (Marko, 2026-12-26: a label's kind is type information, and "you do not scan a database to find
      * type information"). A label the schema does not name has no kind: a read queries vertices and edges for it, and a
      * write finds its element by id.
      */
     boolean isVertexLabel(final String label) {
         return this.isOfKind(label, "V");
     }

     /** Whether a label names edges, as the schema states it: its type is one of its E's ({@link #isVertexLabel}). */
     boolean isEdgeLabel(final String label) {
         return this.isOfKind(label, "E");
     }

     private boolean isOfKind(final String label, final String kind) {
         final fURI schema = SchemaSpace.Helper.schema(this);
         return null != schema && InstSet.Helper.isMember(this.recordType(schema, label, kind), this.recordType(schema, kind, kind));
     }

     // the labels this graph found its schema declaring: the schema takes a type back only by hand, so a label is asked
     // of it until it is declared, and not again (isUndeclared)
     private final Set<String> declaredLabels = ConcurrentHashMap.newKeySet();

     /**
      * WHETHER A LABEL IS ONE THE SCHEMA HAS NO TYPE FOR: the graph names a schema, the label can name a type there, and it
      * has no declared type (SchemaSpace.Helper.declared: none the schema holds for it, a vertex label's or an edge
      * label's, and none of the user's own at its {@code ?typeq}). A write of one defines it, or is refused
      * ({@link #admitLabel}). A label that names no type of its own stays untyped: one the schema describes (V and E, its
      * sums), one that names a base type (rec, for a record written at V with no label of its own, as {@link #label} names
      * it by its type), and one that is no single plain segment (a path, a pattern, a query, a scheme).
      */
     private boolean isUndeclared(final String label) {
         if (null == SchemaSpace.Helper.schema(this) || this.declaredLabels.contains(label) || !this.namesAType(label))
             return false;
         if (null == SchemaSpace.Helper.declared(this, label))
             return true;
         this.declaredLabels.add(label);
         return false;
     }

     /** Whether a label can name a type of the schema: one plain segment, no sum of the schema's, no base type's name. */
     private boolean namesAType(final String label) {
         return !label.isEmpty() && !this.describes(label)
                 && label.chars().noneMatch(c -> '/' == c || '?' == c || '+' == c || '#' == c || ':' == c || '{' == c)
                 && BASE_TYPES.stream().noneMatch(base -> base.name().equals(label));
     }

     /**
      * A WRITE OF A LABEL THE SCHEMA HAS NO TYPE FOR (Marko, 2027-01-01: "auto_def would be add new type on first write.
      * if false, than an exception occurs"): refused, a type error against the schema, where the schema defines none
      * on a write ({@code auto_def => false}); with auto_def the write defines it ({@link #defineEdgeLabel},
      * {@link #defineVertexLabel}). Whether the label is undeclared, for its definition; {@code write} is what is
      * refused, the value written or the instruction writing it.
      */
     public boolean admitLabel(final String label, final Obj write) {
         if (!this.isUndeclared(label))
             return false;
         if (!SchemaSpace.Helper.autoDef(this))
             throw SchemaSpace.Helper.undefined(this, label, write);
         return true;
     }

     /**
      * AN EDGE LABEL DEFINED BY ITS FIRST EDGE (auto_def): a relation from its tail's label type to its head's, as the
      * edge's relation types them ({@link #relation}), at the label's key in the schema and a term of its E, the sum of
      * the edge labels' types; its properties, where the edge has any, typed at the label's prop as the first edge states
      * them (SchemaSpace.Helper.firstRecordType), a term of the schema's E/prop where it holds one. Under the schema's
      * lock, the label asked again (another writer may have defined it), its sums extended first and its relation type
      * last, so a definition cut short is taken up again by the label's next write; each declared at its ?typeq.
      */
     public void defineEdgeLabel(final String label, final Rel relation, final Rec properties) {
         synchronized (SchemaSpace.Helper.lock(this)) {
             if (!this.isUndeclared(label))
                 return;
             final fURI schema = SchemaSpace.Helper.schema(this);
             final fURI at = schema.extend(label);
             final fURI tail = relation.first().tid();
             final fURI head = relation.second().tid();
             SchemaSpace.Helper.extend(this, this.recordType(schema, "E", "E"), at);
             if (!properties.isEmpty()) {
                 SchemaSpace.Helper.define(this, at.extend(PROP), SchemaSpace.Helper.firstRecordType(properties, at.extend(PROP)));
                 if (Machine.read(schema.extend("E").extend(PROP)).isType())
                     SchemaSpace.Helper.extend(this, schema.extend("E").extend(PROP), at.extend(PROP));
             }
             SchemaSpace.Helper.define(this, at, T(REL_TID.poly(List.of(tail.toString(), head.toString())), at, null, null));
             SchemaSpace.Helper.declareSchemaType(this, label);
             SchemaSpace.Helper.declareSchemaType(this, "E");
             this.declaredLabels.add(label);
             this.logger().info("updated %s schema with new relation type: %s::(%s::T=>%s::T)", schema, label, tail.name(), head.name());
         }
     }

     /**
      * A VERTEX LABEL DEFINED BY ITS FIRST VERTEX (auto_def): a refinement of V at the label's key in the schema, its
      * records typed at the label's prop as the first vertex states them (SchemaSpace.Helper.firstRecordType: each
      * field optional), a term of V/prop, the sum of the vertex labels' prop types. Under the schema's lock, the label
      * asked again, V/prop extended first and the records' type last, which makes the label a declared vertex label, so
      * a definition cut short is taken up again; each declared at its ?typeq.
      */
     public void defineVertexLabel(final String label, final Rec record) {
         synchronized (SchemaSpace.Helper.lock(this)) {
             if (!this.isUndeclared(label))
                 return;
             final fURI schema = SchemaSpace.Helper.schema(this);
             final fURI at = schema.extend(label);
             SchemaSpace.Helper.extend(this, this.recordType(schema, "V", "V"), at.extend(PROP));
             SchemaSpace.Helper.define(this, at, T(schema.extend("V"), at, null, null));
             SchemaSpace.Helper.define(this, at.extend(PROP), SchemaSpace.Helper.firstRecordType(record, at.extend(PROP)));
             SchemaSpace.Helper.declareSchemaType(this, label);
             SchemaSpace.Helper.declareSchemaType(this, "V");
             this.declaredLabels.add(label);
             this.logger().info("updated %s schema with new vertex type: %s::T", schema, label);
         }
     }

     /**
      * A LABEL'S PROPERTIES ARE TYPED BELOW IT (Marko, 2026-12-27: "person::g:V/1 / person/prop::[name=>'marko',age=>29]"):
      * a vertex label types the vertex's id, and the record the id resolves to is typed by the label's prop type, so the
      * records of V and of a vertex label are the schema's V/prop and person/prop. An edge label types the edge itself.
      */
     public static final String PROP = "prop";

     /**
      * THE LABEL A TYPE NAMES, AS THE SCHEMA STATES IT: a vertex's record is typed by its label's prop type, a term of the
      * schema's V/prop ({@code /tp3/modern/person/prop}), so its label's type is the one above it; any other type is its
      * label's own, in a graph that names no schema too, where a type that ends in prop is not read as one.
      */
     public fURI labelType(final fURI tid) {
         final fURI schema = SchemaSpace.Helper.schema(this);
         return null != schema && InstSet.Helper.isMember(tid, this.recordType(schema, "V")) ? tid.retract(1) : tid;
     }

     /** The label a type names, as the graph writes it: {@code person} for {@code /tp3/modern/person/prop}. */
     public String label(final fURI tid) {
         return this.labelType(tid).name();
     }

     /**
      * AN EDGE IS A RELATION (Marko, 2026-12-27: "knows type's the edge: rel[person,person]::T@knows"): its tail's id to
      * its head's, each typed by its vertex's label ({@link #vertexId}), the relation typed by the edge's label and
      * addressed by the edge's id, so {@code *g:E/9} reads {@code knows::(person::g:V/1=>person::g:V/2)@g:E/9}. The edge
      * stays in the graph, behind what a read of it puts in a stream (Marko, 2026-12-27: "making EdgeRec not an object we
      * provide in the stream, but an object in the background that generates Obj's we put into the stream"): its relation,
      * its properties ({@link #properties}) and what a traversal below it reaches ({@link #traverse}). The relation is
      * anchored at its address with its type in place, as a construction at the address would write it there. A READ
      * TRUSTS THE GRAPH (Marko, 2027-01-01: "I would assume the backend is correct ... we are in the business of making
      * sure what we write to the database is correct up to instset"): what addE writes is type checked
      * ({@link #relation(Obj, Obj, String)}), and what a read returns is not.
      */
     public Rel relation(final Edge edge) {
         final Rel relation = rel(this.vertexId(edge.outVertex()), this.vertexId(edge.inVertex()));
         return relation.self(relation.jvm(), this.elementTypeVid(edge.label()), this.elementVID(edge));
     }

     /**
      * THE RELATION AN EDGE OF A LABEL WILL BE, from its tail to its head, typed by the label's type, which type checks it
      * (Marko, 2027-01-01: "you can't use self() as that avoids type check. you need to obj.tid(knows)"): what addE types
      * before it writes an edge, so a knows to a software is refused before it is written to the graph.
      */
     public Rel relation(final Obj tail, final Obj head, final String label) {
         return rel(tail, head).tid(this.elementTypeVid(label)).asRel();
     }

     /**
      * A VERTEX'S ID, TYPED BY ITS LABEL (Marko, 2026-12-27: "person::g:V/1"): its address as the space's routes write
      * it, typed by its label's type, the one above the prop type its record carries ({@link #labelType}).
      */
     public Uri vertexId(final Vertex vertex) {
         final Uri id = uri(this.vertexVID(vertex.id()));
         return id.self(id.jvm(), labelType(this.elementTypeVid(vertex.label())), null);
     }

     /**
      * AN EDGE'S PROPERTIES ARE BELOW IT, AT ITS PROP (Marko, 2026-12-27: "edge properties have the id/prop pattern like
      * vertices. g:E/9/prop"): a rec of the edge's properties as the graph has them now, typed by its label's prop type
      * where the schema declares one ({@code knows/prop}), else a rec, at the edge's address extended by prop.
      */
     public Rec properties(final Edge edge) {
         final Rec properties = rec(new LinkedHashMap<>(new ElementMap<>(edge)));
         return properties.self(properties.jvm(), this.propType(edge.label()), this.elementVID(edge).extend(PROP));
     }

     /** An edge label's prop type, as the schema declares it below the label's type, else rec; read once a read. */
     public fURI propType(final String label) {
         final String key = label + "/" + PROP;
         if (TIDS.isBound() && this == TIDS.get().space() && TIDS.get().tids().containsKey(key))
             return TIDS.get().tids().get(key);
         final fURI schema = SchemaSpace.Helper.schema(this);
         final Obj declared = null == schema ? noobj() : Machine.read(schema.extend(label).extend(PROP));
         final fURI tid = declared.isType() ? declared.vid() : REC_TID;
         if (TIDS.isBound() && this == TIDS.get().space())
             TIDS.get().tids().put(key, tid);
         return tid;
     }

     /** The direction a segment names, OUT, IN or BOTH whatever its case; null for any other segment. */
     public static Direction direction(final String segment) {
         return "OUT".equalsIgnoreCase(segment) ? Direction.OUT
                 : "IN".equalsIgnoreCase(segment) ? Direction.IN
                 : "BOTH".equalsIgnoreCase(segment) ? Direction.BOTH : null;
     }

     /** A vertex's edges in a direction, those of the labels named, else all: a remote vertex's are read by its id. */
     public Stream<Edge> edges(final Vertex vertex, final Direction direction, final String... labels) {
         final GraphTraversal<Vertex, Vertex> start = this.sjvm.V(vertex.id());
         return IteratorUtil.stream(switch (direction) {
             case OUT -> start.outE(labels);
             case IN -> start.inE(labels);
             case BOTH -> start.bothE(labels);
         });
     }

     /**
      * An edge's end as the graph has it: an edge read from a remote graph names its ends by bare references, whose
      * properties are empty, so each is read again by its id.
      */
     private Vertex end(final Edge edge, final Direction direction) {
         final Vertex bare = Direction.IN == direction ? edge.inVertex() : edge.outVertex();
         return bare instanceof ReferenceVertex || bare instanceof DetachedVertex
                 ? IteratorUtil.stream(this.sjvm.V(bare.id())).findFirst().orElse(bare) : bare;
     }

     /** An edge's ends in a direction, IN then OUT for BOTH. */
     private Stream<Vertex> ends(final Edge edge, final Direction direction) {
         return Direction.BOTH == direction ? Stream.of(this.end(edge, Direction.IN), this.end(edge, Direction.OUT))
                 : Stream.of(this.end(edge, direction));
     }

     /** An edge's end as a step to it reaches it: the vertex, or what it points at ({@link #dereference}). */
     public Obj vertex(final Edge edge, final Direction direction) {
         return dereference(this, this.end(edge, direction));
     }

     /**
      * THE VERTEX AT AN END OF AN EDGE'S RELATION, as a step from the edge reaches it (inV, outV): the vertex the id names,
      * read again from its graph, or what it points at ({@link #dereference}), so the step needs no edge, the relation's
      * address included. An end at no vertex of a graph is read where it is.
      */
     public static Obj vertexAt(final Obj id) {
         if (!id.isUri())
             return noobj();
         final fURI address = id.uriValue();
         if (!address.hasPattern() && Machine.current().memory().getSpaceFor(address) instanceof grphSpace space) {
             final DataPath path = DataPath.withoutDB(Space.Helper.routeFromSpace(address, space.routes()));
             if ("V".equals(path.collection()) && path.hasEntry() && !path.hasField())
                 return objs(IteratorUtil.stream(space.vertices(path.entry())).map(vertex -> dereference(space, vertex)));
         }
         return Machine.read(address);
     }

     /**
      * A TRAVERSAL BELOW AN ELEMENT GOES THROUGH THE ELEMENT, never through what a read put in a stream. Below an edge, prop is
      * its properties ({@link #properties}) and OUT, IN and BOTH are its ends, a vertex that is a pointer what it points
      * at ({@link #dereference}); below a vertex, OUT, IN and BOTH are its edges, a label after the direction naming
      * theirs ({@code v/OUT/knows/IN}), and any other segment one of its properties. A traversal that leaves the graph, at a
      * property or a pointer's target, goes on through what it reached. A {@code +} is skipped, a {@code #} ends the
      * traversal, and the traversal returns where it ends: an edge's relation, a vertex's record, or what it reached.
      */
     public Stream<Obj> traverse(final Element element, final List<String> segments) {
         int at = 0;
         while (at < segments.size() && "+".equals(segments.get(at)))
             at++;
         if (at == segments.size() || "#".equals(segments.get(at)))
             return Stream.of(element instanceof Edge edge ? this.relation(edge) : new VertexRec((Vertex) element, this));
         final String segment = segments.get(at);
         final List<String> rest = segments.subList(at + 1, segments.size());
         final Direction direction = direction(segment);
         if (element instanceof Edge edge) {
             if (PROP.equals(segment))
                 return cascade(this.properties(edge), rest);
             return null == direction ? Stream.empty() : this.ends(edge, direction).flatMap(vertex -> {
                 final Obj routed = routedOf(this, vertex);
                 return routed.isNoObj() ? this.traverse(vertex, rest) : cascade(routed, rest);
             });
         }
         final Vertex vertex = (Vertex) element;
         if (null == direction)
             return cascade(new VertexRec(vertex, this), segments.subList(at, segments.size()));
         final String label = rest.isEmpty() ? null : rest.getFirst();
         final fURI store = this.labelRoute(label);
         if (null != store)
             return this.routedEdges(store, vertex, direction, rest.subList(1, rest.size())).map(IdObj::obj);
         final boolean labeled = null != label && !"+".equals(label) && !"#".equals(label) && null == direction(label);
         return this.edges(vertex, direction, labeled ? new String[]{label} : new String[0])
                 .flatMap(edge -> this.traverse(edge, labeled ? rest.subList(1, rest.size()) : rest));
     }

     /**
      * A VERTEX'S EDGES OF A LABEL ITS GRAPH ROUTES AWAY ({@link #labelRoute}), each at its address in the store: what the
      * store keeps below the vertex's id ({@code /te/hot/1/a}, the cells of the row {@code acme:consulted/4}), at the key
      * the first segment below the label names, every key where it names none ({@code +}, {@code #}), and what the
      * segments after it reach below each ({@link #cascade}), a foreign key into another table, a pointer back into the
      * graph. An external edge from a vertex is an out-edge (Marko, 2026-12-23: "an external edge from a vertex would be
      * an outedge. when a rdbms links to a vertex, its a inedge"): the store keys it by the vertex, so IN reads none.
      */
     private Stream<IdObj> routedEdges(final fURI store, final Vertex vertex, final Direction direction, final List<String> below) {
         if (Direction.IN == direction)
             return Stream.empty();
         final String first = below.isEmpty() ? "#" : below.getFirst();
         final boolean every = "+".equals(first) || "#".equals(first);
         final List<String> rest = "#".equals(first) ? List.of() : below.subList(1, below.size());
         final fURI read = store.extend(String.valueOf(vertex.id())).extend(every ? "+" : first);
         return Machine.read(read).stream()
                 .flatMap(edge -> cascade(edge, rest).map(reached -> IdObj.of(null == edge.vid() ? read : edge.vid(), reached)));
     }

     /** A traversal past the graph: each segment read below what the last reached, a {@code +} skipped, a {@code #} its end. */
     private static Stream<Obj> cascade(final Obj obj, final List<String> segments) {
         Stream<Obj> stream = Stream.of(obj);
         for (final String segment : segments) {
             if ("+".equals(segment)) continue;
             if ("#".equals(segment)) break;
             stream = stream.flatMap(reached -> reached.isPolyStruct() ? reached.<Poly<?, ?>>as().at(uri(segment)).stream() : Stream.empty());
         }
         return stream;
     }

     /**
      * A vertex carrying {@code !route} is a POINTER to an object in another space: what it points at, else the vertex's
      * record. Shared with the fused traversal, whose vertex terminals arrive without the endpoint re-fetch a mid-chain
      * hop gets.
      */
     public static Obj dereference(final grphSpace space, final Vertex vertex) {
         final Obj routed = routedOf(space, vertex);
         return routed.isNoObj() ? new VertexRec(vertex, space) : routed;
     }

     /** What a vertex's {@code !route} reads ({@link #routed}), noobj when it carries none. */
     private static Obj routedOf(final grphSpace space, final Vertex vertex) {
         final VertexProperty<?> route = vertex.property(grphInstSet.AUTO_ROUTE_STRING);
         return route.isPresent() ? routed(space, route.value().toString()) : noobj();
     }

     /**
      * What a pointer vertex's {@code !route} reads: its mtron evaluated, or noobj when it does not parse or fails, which
      * is reported, never thrown, so the vertex stands for itself.
      */
     public static Obj routed(final grphSpace space, final String route) {
         space.logger().debug("auto resolution of %s", route);
         final Obj parsed = ObjmtronSerializer.parse(route);
         if (parsed.stream().anyMatch(Obj::isFail)) {
             // an unparseable route is reported, not routed: a fallback, never a throw
             space.logger().warn("an auto routing parse error occured: %s", parsed);
             return noobj();
         }
         try {
             return parsed.apply();
         } catch (final Exception e) {
             space.logger().warn("an auto routing error occured: %s", e);
             return noobj();
         }
     }

     @Override
     public fURI recordType(final fURI schema, final String collection) {
         return this.recordType(schema, collection, "V".equals(collection) || this.isVertexLabel(collection) ? "V" : "E");
     }

     private fURI recordType(final fURI schema, final String collection, final String kind) {
         return "V".equals(kind) ? schema.extend(collection).extend(PROP) : schema.extend(collection);
     }

     /**
      * Whether a collection's entries are edges: E, or a label the schema's E states and its V does not
      * ({@link #isVertexLabel}). A label of both kinds names the vertices, as a read of it does.
      */
     public boolean isEdgeCollection(final String collection) {
         return "E".equals(collection) || (!"V".equals(collection) && !this.isVertexLabel(collection) && this.isEdgeLabel(collection));
     }

     /**
      * NO COLLECTION IS LISTED BY READING THE GRAPH'S ELEMENTS: a graph infers no type from them (Marko, 2026-12-26: "you do
      * not scan a database to find type information"), and a label's type is the one its schema or its ?typeq declares.
      * Whether elements carry a label is a query of the data ({@link #carries}).
      */
     @Override
     public Stream<String> collections() {
         return Stream.empty();
     }

     /**
      * A LABEL READS AS ITS ELEMENTS (Marko, 2026-12-23), so a read of a label is typed by its elements' declaration.
      */
     @Override
     public boolean readsRecords() {
         return true;
     }

     /**
      * V AND E DESCRIBE THE VERTICES AND THE EDGES (Marko, 2026-12-26: "For now, no. When <{person,software}>::T is
      * supported, yes"): the mount declares them under their addresses, copies of the schema's own, so they type check
      * no write, as a type named by its collection's address does. Which labels' types each is the union of is the
      * schema's to say (Marko, 2026-12-26: "In no way should union type reasoning be in grphSpace").
      */
     @Override
     public boolean describes(final String key) {
         return "V".equals(key) || "E".equals(key);
     }

     /**
      * A GRAPH INFERS NO TYPE FROM ITS ELEMENTS (Marko, 2026-12-26: "In no universe is it okay to do a linear scan of the
      * database to derive types. The user creates a schema"): a label's type is the one its schema or its ?typeq declares,
      * or the one the label's first write defines in the schema ({@link #admitLabel}, Marko, 2027-01-01: auto_def).
      */
     @Override
     public Rec fields(final String label) {
         return rec0();
     }

     protected grphSpace(final GraphTraversalSource graph, final Map<Obj, Obj> config, final fURI vid,
                         final boolean supportsUserSuppliedIds) {
         super(graph, config, GRPH_SPACE_TID, vid);
         this.supportsUserSuppliedIds = supportsUserSuppliedIds;
         this.longVertexIds = !supportsUserSuppliedIds || longIds(graph, AbstractTinkerGraph.GREMLIN_TINKERGRAPH_VERTEX_ID_MANAGER);
         this.longEdgeIds = longIds(graph, AbstractTinkerGraph.GREMLIN_TINKERGRAPH_EDGE_ID_MANAGER);
         if (!this.at(f(CONFIG).extend(DATASET)).isNoObj()) {
             GraphLoader.get(this.at(f(CONFIG).extend(DATASET)).uriValue()).accept(this);
         }

         // Snapshot + re-add QProcs through addQ() so the incrQ interceptor
         // can replace the default in-memory counter with grphIncrQ.
         // Avoids mutating the config's QProc list in place (immutable danger).
         final Lst qprocs = this.at(uri(QPROC)).orElse(lst()).asLst();
         if (!qprocs.isEmpty()) {
             final List<QProc> snapshot = new ArrayList<>(qprocs.<QProc>elements().toList());
             this.at(uri(QPROC), lst(), MUTABLE);
             for (final QProc q : snapshot)
                 this.addQ(q);
         }
         if (qprocs.<QProc>elements().noneMatch(q -> QCollection.DECQ_PATTERN.equals(q.pattern())))
             this.addQ(QCollection.decQ());
         LOG.debug("initialized {{g}}auto-increment{{X}} support");
     }

     // =========================================================================
     //  I/O — directReader / directWriter
     // =========================================================================

     /**
      * the edge directions a path below a vertex traversals (VertexRec.at), so none of them names a property of it
      */
     private static final Set<String> DIRECTIONS = Set.of("OUT", "IN", "BOTH");

     /**
      * THE ID AN ENTRY NAMES, as reads and writes look an element up alike: a number is a long (Marko, 2026-12-23:
      * "mtron's int::T is backed by a Java long. so we should use long as the canonical ID type"), the id a JanusGraph
      * keys on its vertices and the one a TinkerGraph's LONG id managers convert any number to. Any other entry is
      * answered as it is: the id as a graph writes it, a JanusGraph edge's {@code e8sl-loo8-wet-mtv4}.
      */
     public static Object coerceId(final Object entry) {
         if (entry instanceof Number number)
             return number.longValue();
         return CommonUtil.isInt(entry.toString()) ? Long.valueOf(entry.toString()) : entry;
     }

     /** Whether a TinkerGraph's id manager named by {@code key} is LONG. */
     private static boolean longIds(final GraphTraversalSource graph, final String key) {
         return graph.getGraph() instanceof AbstractTinkerGraph tinker
                 && AbstractTinkerGraph.DefaultIdManager.LONG.name().equals(tinker.configuration().getString(key));
     }

     /**
      * WHETHER AN ENTRY IS A VERTEX'S, OR AN EDGE'S, ID HERE: a number is (an id is a long), and any other entry only where
      * the graph writes those ids itself, as a JanusGraph does its edges'. Where they are longs alone the graph refuses
      * it, so {@code V/marko} names no vertex and its read answers nothing.
      */
     public boolean isId(final String entry, final Class<? extends Element> kind) {
         return !(Edge.class.equals(kind) ? this.longEdgeIds : this.longVertexIds) || coerceId(entry) instanceof Long;
     }

     private Iterator<Vertex> vertices(final String entry) {
         return this.isId(entry, Vertex.class) ? this.sjvm.V(coerceId(entry)) : IteratorUtil.of();
     }

     private Iterator<Edge> edges(final String entry) {
         return this.isId(entry, Edge.class) ? this.sjvm.E(coerceId(entry)) : IteratorUtil.of();
     }

     /**
      * An element address entry as a Gremlin script names its id: a number as its digits, which Gremlin reads as an int,
      * or as a long past an int's range, and either backend looks up as the long it keys on; any other entry quoted.
      */
     public static String gremlinId(final String entry) {
         return coerceId(entry) instanceof Long id ? id.toString() : gremlinString(entry);
     }

     public static String gremlinString(final String entry) {
         return "'" + entry.replace("\\", "\\\\").replace("'", "\\'") + "'";
     }

     /**
      * WHERE THE GRAPH KEEPS A LABEL'S EDGES WHEN IT ROUTES THEM AWAY (Marko, 2026-12-30: "route => [grph => rdbms]"):
      * the label's address in the graph ({@code g:hot}) as the graph's own routes send it, where the route leaves the
      * graph ({@code g:hot => /te/hot}, {@code g:consulted => acme:consulted}). A vertex's edges of that label are kept
      * there below the vertex's id ({@code /te/hot/1/a}, the row {@code acme:consulted/1}), each an out-edge (Marko,
      * 2026-12-23: "an external edge from a vertex would be an outedge"), and a traversal goes on through what it
      * reaches there, a foreign key into another table, a pointer back into the graph. Null for a label the graph keeps,
      * for a segment that names no label (a direction, a pattern), and for the schema, which its schema route reads
      * (SchemaSpace.Helper.inSchema). It replaced a label's namespace prefix ({@code te:hot}), which is a namespace's, as
      * in every other uri. A route is a prefix route (Space.Helper.routeFromSpace) to a scheme or an absolute path: a
      * call or a copy route ({@code hash(...)}) places what it covers and routes no label away, and a relative target
      * ({@code ~/}, a machine-relative path) is a name in the graph's own store. Read once a read ({@link Tids}).
      */
     public fURI labelRoute(final String label) {
         if (null == label || label.isEmpty())
             return null;
         // a label is read by its name: a namespace prefix names its type (modern:knows), as Gremlin reads the name alone
         final List<String> segments = f(label).segments();
         final String name = segments.isEmpty() ? label : segments.getFirst();
         if ("+".equals(name) || "#".equals(name) || null != direction(name))
             return null;
         if (TIDS.isBound() && this == TIDS.get().space()) {
             final Map<String, fURI> routes = TIDS.get().routes();
             if (!routes.containsKey(name))
                 routes.put(name, this.routeOf(name));
             return routes.get(name);
         }
         return this.routeOf(name);
     }

     /** The store a label's address is routed to out of the graph, else null ({@link #labelRoute}). */
     private fURI routeOf(final String name) {
         final fURI address = SchemaSpace.Helper.address(this, name);
         if (SchemaSpace.Helper.inSchema(this, address))
             return null;
         final fURI routed = Space.Helper.routeFromSpace(address, this.routes());
         return (routed.hasScheme() || routed.isAbsolute()) && !routed.test(this.pattern()) ? routed : null;
     }

     /**
      * Where a route of the graph puts an address at or below a label it routes away ({@code g:hot/1/a} is
      * {@code /te/hot/1/a}), else null: a route key that is a label's address (SchemaSpace.Helper.address) and routes it
      * away, wherever the label sits below the graph's pattern. Only a label's: the graph's own routes send its root and
      * its collections to the store's names ({@code g: => <>} reads the root at {@code /}). An open span is null here:
      * AbstractSpace expands it first, a write into its arms, each written here, and a read into its arms, each read
      * through the direct reader, which lists the store's own entries below a label routed away ({@link #routedDirect}).
      */
     private fURI routedAway(final fURI vid) {
         if (Space.Helper.hasOpenSpan(vid))
             return null;
         for (final Uri key : this.routes().keySet()) {
             final fURI label = key.uriValue();
             if (label.segmentLength() > 0 && vid.hasPrefix(label)
                     && SchemaSpace.Helper.address(this, label.name()).equals(label) && null != this.labelRoute(label.name()))
                 return Space.Helper.routeFromSpace(vid, this.routes());
         }
         return null;
     }

     private Iterator<IdObj> readVertexTraversal(final DataPath dp) {
         // below a label's wildcard, the label's vertices, never every vertex
         final Iterator<Vertex> vertices = !dp.entryIsWildcard() ? this.vertices(dp.entry())
                 : "V".equals(dp.collection()) ? this.sjvm.V() : this.sjvm.V().hasLabel(dp.collection());
         return IteratorUtil.stream(vertices).flatMap(v -> traverseVertex(v, dp)).iterator();
     }

     private Stream<IdObj> traverseVertex(final Vertex v, final DataPath dp) {
         final Direction dir = "OUT".equalsIgnoreCase(dp.field()) ? Direction.OUT : Direction.IN;
         final String firstExt = dp.extension() != null && dp.extension().segmentLength() > 0
                 ? dp.extension().segments().getFirst() : null;
         final boolean firstExtIsDirection = "IN".equalsIgnoreCase(firstExt) || "OUT".equalsIgnoreCase(firstExt);
         final fURI store = firstExtIsDirection ? null : this.labelRoute(firstExt);
         final boolean hasLabel = firstExt != null && !firstExt.equals("+") && !firstExt.equals("#") && !firstExtIsDirection
                 && null == store;

         // ── a label the graph routes away: its edges are read in its store, below the vertex's id ──
         if (null != store)
             return this.routedEdges(store, v, dir, dp.extension().segments().subList(1, dp.extension().segmentLength()));

         // ── remote traversal ── (Vertex.edges() returns empty on DetachedVertex)
         final Iterator<Edge> edges;
         if (hasLabel) {
             edges = dir == Direction.OUT
                     ? this.sjvm.V(v.id()).outE(firstExt)
                     : this.sjvm.V(v.id()).inE(firstExt);
         } else {
             edges = dir == Direction.OUT
                     ? this.sjvm.V(v.id()).outE()
                     : this.sjvm.V(v.id()).inE();
         }
         final List<String> cascade = dp.extension() != null
                 ? dp.extension().segments().subList(hasLabel ? 1 : 0, dp.extension().segmentLength())
                 : List.of();
         return IteratorUtil.stream(edges).flatMap(e -> this.traverse(e, cascade).map(o -> IdObj.of(this.elementVID(e), o)));
     }

     /**
      * WHAT A ROUTE OUT OF THE GRAPH LISTS AT AN ADDRESS ({@code g:hot/1/+} is {@code /te/hot/1/+}): the entries the store
      * keeps there, its direct reader's, each at its address routed back into the graph, as a space's direct reader returns
      * only what is stored (Space.Helper.resolveRead). The whole value read at the routed address held every value below
      * it, which a listing met again as the slots of the node held above them, so an open span below a routed label read
      * each value twice. A route to no mounted space lists nothing.
      */
     private Iterator<IdObj> routedDirect(final fURI routed) {
         final Space store = Machine.current().memory().getSpaceFor(routed);
         return null == store || this == store ? IteratorUtil.of()
                 : IteratorUtil.stream(store.directReader().apply(routed))
                         .map(id -> IdObj.of(Space.Helper.routeToSpace(id.furi(), this.routes()), id.obj()))
                         .iterator();
     }

     /**
      * An edge's end at its OUT or IN, the vertex the edge's address names, and the traversal below it. A pointer vertex
      * ({@code !route}) is what it points at, as a step through the edge reads it ({@link #traverse}):
      * {@code g:V/1/out/knows/+/in} reads each edge's end at {@code g:E/<id>/in}, which returned the pointer vertex where
      * {@code g:V/1/OUT/knows/IN} returned its obj.
      */
     private Iterator<IdObj> readEdgeTraversal(final DataPath dp) {
         final Edge e = IteratorUtil.stream(this.edges(dp.entry())).findFirst().orElse(null);
         if (e == null) return IteratorUtil.of();
         final Vertex target = this.end(e, direction(dp.field()));
         final List<String> below = dp.hasExtension() ? dp.extension().segments() : List.of();
         final Obj routed = routedOf(this, target);
         return (routed.isNoObj() ? this.traverse(target, below) : cascade(routed, below))
                 .map(o -> IdObj.of(this.elementVID(target), o)).iterator();
     }


     @Override
     public Obj labelDeclaration(final fURI address) {
         final fURI label = this.relative(Space.Helper.routeFromSpace(address, this.routes()));
         // NO ALGEBRA HANGS OFF A GRAPH SPACE (Marko, 2026-12-24: "NOT dangle algebras off grphSpace"): the root, V and E
         // declare what the space's type does, and a graph's algebra is for the types of its elements to declare
         if (label.segmentLength() == 0 || (label.segmentLength() == 1 && ("V".equals(label.name()) || "E".equals(label.name()))))
             return QCollection.declaration(GRPH_SPACE_TYPE);
         if (label.segmentLength() != 1 || label.hasPattern() || label.isBranch()) return noobj();
         // a label's declaration is what the schema or its ?typeq states, never a type inferred from its elements
         final Type type = SchemaSpace.Helper.declared(this, label.name());
         return null == type ? noobj() : QCollection.declaration(type);
     }

     /**
      * A LABEL'S ELEMENTS OF ONE KIND, as its address names them: each that carries the label, or the one at the entry's
      * id, and the field below each where the address names one; an OUT or IN below an element is its adjacency. A label
      * the schema names no kind of is read as both kinds, so an element at an id is the label's only where it carries it.
      */
     private Iterator<IdObj> readLabel(final DataPath dp, final fURI field, final boolean vertices, final boolean carrying) {
         final String label = dp.collection();
         if (dp.hasField() && ("OUT".equalsIgnoreCase(dp.field()) || "IN".equalsIgnoreCase(dp.field()))) {
             if (carrying && !dp.entryIsWildcard() && (vertices
                     ? IteratorUtil.stream(this.vertices(dp.entry())).noneMatch(vertex -> label.equals(vertex.label()))
                     : IteratorUtil.stream(this.edges(dp.entry())).noneMatch(edge -> label.equals(edge.label()))))
                 return IteratorUtil.of();
             return vertices ? this.readVertexTraversal(dp) : this.readEdgeTraversal(dp);
         }
         final Stream<Element> elements = vertices
                 ? IteratorUtil.stream(dp.entryIsWildcard() ? this.sjvm.V().hasLabel(label) : this.vertices(dp.entry())).map(Element.class::cast)
                 : IteratorUtil.stream(dp.entryIsWildcard() ? this.sjvm.E().hasLabel(label) : this.edges(dp.entry())).map(Element.class::cast);
         return elements
                 .filter(element -> !carrying || label.equals(element.label()))
                 .flatMap(element -> this.below(element, dp, field))
                 .iterator();
     }

     /**
      * AN ELEMENT AT ITS ADDRESS, AND WHAT IS BELOW IT AT A FIELD, at the element's address extended by the field: a vertex
      * reads as its record and an edge as its relation. A wildcard field ({@code V/1/+}) lists what is below the element,
      * each at its own address, as a table's and a document store's readers list a row's fields (Space.Helper.unrollPoly):
      * a vertex's properties, an edge's prop. Any other field is what a traversal below the element reaches there
      * ({@link #traverse}): a vertex's property, an edge's prop and its keys. Read as a property, g:V/1/+ returned one entry
      * keyed by the pattern itself, {@code <1/+>} holding every value (Marko, 2026-12-27).
      */
     private Stream<IdObj> below(final Element element, final DataPath dp, final fURI field) {
         final fURI address = this.elementVID(element);
         final Obj read = element instanceof Edge edge ? this.relation(edge) : new VertexRec((Vertex) element, this);
         if (null == field)
             return Stream.of(IdObj.of(address, read));
         final fURI at = address.extend(field);
         if (dp.fieldIsWildcard())
             return Space.Helper.unrollPoly(address, element instanceof Edge edge ? rec(uri(PROP), this.properties(edge)) : read.as(), at)
                     .stream();
         return element instanceof Edge edge ? this.traverse(edge, field.segments()).map(reached -> IdObj.of(at, reached))
                 : Stream.of(IdObj.of(at, read.asRec().at(field)));
     }

     private Iterator<IdObj> readCollection(final DataPath dp) {
         if (!dp.hasCollection()) return IteratorUtil.of();

         // -- wildcard: the V / E meta-collections, not the label types --
         if (dp.collectionIsWildcard())
             return Stream.of(f("V"), f("E")).map(vid -> T(REC_TID, vid, null, null)).map(t -> IdObj.of(t.vid(), t)).iterator();

         // -- V / E meta-collections, as the store answers them to a traversal (a read of V or E answers its elements,
         // grphSpace.read): the types of their labels, the types the schema's V or E is the union of (Type.getUnionPredicate).
         // Answering nothing here sent a root read (*g:, *g:+) down a subtree traversal that failed, and answering the elements
         // made a write's traversal up from one find them held above it --
         if ("V".equals(dp.collection()) || "E".equals(dp.collection())) {
             final fURI schema = SchemaSpace.Helper.schema(this);
             final Type stated = null == schema ? null : T(this.recordType(schema, dp.collection()));
             return null == stated || stated.isEphemeral() ? IteratorUtil.of()
                     : stated.getUnionPredicate().stream().map(t -> IdObj.of(t.vid(), (Obj) t)).iterator();
         }

         // -- element-kind qualified collection: V:<label> / E:<label> --
         // e.g. /g/V:person resolves the person vertex label type; /g/E:knows the knows edge label type.
         final String collection = dp.collection();
         final int colon = collection.indexOf(':');
         // -- a label: its declared type, at the label's address --
         final String label = colon > 0 ? collection.substring(colon + 1) : collection;
         return Stream.ofNullable(SchemaSpace.Helper.declared(this, label))
                 .map(type -> IdObj.of(SchemaSpace.Helper.address(this, label), (Obj) type))
                 .iterator();
     }

     @Override
     public Space addQ(final QProc qProc) {
         // Intercept incrQ: replace the default in-memory counter with
         // grphIncrQ that lets JanusGraph auto-assign element IDs.
         final QProc toAdd = qProc.pattern().equals(INCRQ_PATTERN)
                 ? new grphIncrQ(this) : qProc;
         final Obj key = uri(QPROC);
         if (this.at(key).isNoObj())
             this.at(key, lst(), MUTABLE);
         this.at(key).asLst().add(toAdd, MUTABLE);
         return this;
     }

     // =========================================================================
     //  I/O — directReader / directWriter (delegated by *Stream)
     // =========================================================================

     @Override
     public Function<fURI, Iterator<IdObj>> directReader() {
         return (pattern) -> {
             LOG.debug("looking for tp3 vid: %s", pattern);
             if (pattern.equals(ALL)) {
                 return Stream.concat(
                                 IteratorUtil.stream(this.sjvm().V()),
                                 IteratorUtil.stream(this.sjvm().E()))
                         .flatMap(e -> this.below(e, null, null)).iterator();
             } else {
                 // a read looks up the key a write stores at (Space.Helper.key): x?k=v reads x
                 final fURI routed = Space.Helper.routeFromSpace(Space.Helper.key(pattern), this.routes());

                 LOG.debug("reading tp3 vid: %s => %s", pattern, routed);
                 if (routed.hasScheme() && !routed.test(this.pattern())) {
                     return this.routedDirect(routed);
                 }
                 if (this.readsFlat(routed))
                     return this.readFlat(this.relative(routed), pattern);
                 final DataPath dp = this.dataPath(routed);
                 // the field a read reaches into, with its extension when it has one: extend(null) threw, so */g/V/1/name failed
                 final fURI field = !dp.hasField() ? null : dp.hasExtension() ? f(dp.field()).extend(dp.extension()) : f(dp.field());
                 if (!dp.hasCollection()) return IteratorUtil.of();
                 if (!dp.hasEntry()) return readCollection(dp);
                 // /g/+/+ → every label type under the configured schema route
                 // (person, software, knows, created), unlike /g/+ which returns
                 // just the V/E meta-collections.
                 if (dp.collectionIsWildcard() && dp.entryIsWildcard()) {
                     final fURI schemaBase = SchemaSpace.Helper.schema(this);
                     if (schemaBase != null) {
                         final Space schemaSpace = Machine.current().memory().getSpaceFor(schemaBase);
                         if (schemaSpace instanceof InstSet isa)
                             return isa.types().stream()
                                     // only the schema's own label types, not the
                                     // schema type itself or instset/space infra types
                                     .filter(t -> t.vid() != null && t.vid().hasPrefix(schemaBase) && !t.vid().equals(schemaBase))
                                     .map(t -> IdObj.of(t.vid(), t)).iterator();
                     }
                     return IteratorUtil.of();
                 }
                 if ("V".equals(dp.collection())) {
                     // ── OUT/IN traversal — route through graph, not Rec ──
                     if (dp.hasField() && ("OUT".equalsIgnoreCase(dp.field()) || "IN".equalsIgnoreCase(dp.field()))) {
                         return readVertexTraversal(dp);
                     }
                     final Iterator<Vertex> iterator = dp.entryIsWildcard() ? this.sjvm.V() : this.vertices(dp.entry());
                     return IteratorUtil.stream(iterator).flatMap(v -> this.below(v, dp, field)).iterator();
                 } else if ("E".equals(dp.collection())) {
                     // ── OUT/IN traversal on edge — route to endpoint vertex ──
                     if (dp.hasField() && ("OUT".equalsIgnoreCase(dp.field()) || "IN".equalsIgnoreCase(dp.field()))) {
                         return readEdgeTraversal(dp);
                     }
                     final Iterator<Edge> iterator = dp.entryIsWildcard() ? this.sjvm.E() : this.edges(dp.entry());
                     return IteratorUtil.stream(iterator).flatMap(e -> this.below(e, dp, field)).iterator();
                 } else {
                     // ── label-level collection (e.g. g:person, g:knows): the schema says whose label it is, and a label it
                     // names no kind of, whose data the elements carry (isStructuredCollection), is read as both kinds ──
                     if (this.isVertexLabel(dp.collection()))
                         return this.readLabel(dp, field, true, false);
                     if (this.isEdgeLabel(dp.collection()))
                         return this.readLabel(dp, field, false, false);
                     if (this.carries(dp.collection()))
                         return Stream.concat(IteratorUtil.stream(this.readLabel(dp, field, true, true)),
                                 IteratorUtil.stream(this.readLabel(dp, field, false, true))).iterator();
                 }
                 LOG.debug("unknown tp3 vid: %s", pattern);
                 final fURI full = Space.Helper.routeFromSpace(pattern, this.routes());
                 if (full.equals(pattern)) return readCollection(dp);
                 return this.routedDirect(full);
             }
         };
     }

     /**
      * A READ OF THE GRAPH: its elements, its root as the graph, and a {@code ?typeq} read as typeq answers it, what is
      * declared (the schema's types, declared when the graph mounts, and whatever a user declares). No type is inferred
      * from the elements (Marko, 2026-12-26: "you do not scan a database to find type information").
      */
     @Override
     public Obj read(final fURI vid) {
         // AN ADDRESS THE GRAPH ROUTES AWAY IS READ WHERE ITS ROUTE PUTS IT, as a schema space's schema is (AbstractSpace.read):
         // the store returns it whole. The graph's listing of it met each value twice, as the store keeps it and as a slot of
         // the node the store holds above it (Space.Helper.children), so *g:hot/1/+ returned each value {2}
         final fURI away = this.routedAway(vid);
         if (null != away)
             return Machine.read(away);
         return ScopedValue.where(TIDS, new Tids(this, new HashMap<>(), new HashMap<>())).call(() -> {
             // a pattern is never the root: an open span below a routed label (g:hot/+{*}/item) is no address a route
             // strips, as its remainder (+{*}/item) parses as none
             if (!vid.hasQ() && !vid.isBranch() && !vid.hasPattern()
                     && 0 == this.relative(Space.Helper.routeFromSpace(vid, this.routes())).segmentLength()) {
                 // THE GRAPH'S ROOT IS THE GRAPH (Marko, 2026-12-24: "make *g yield [V=>rec::T, E=>rec::T]"), a pgrph: its
                 // vertices at V and its edges at E, each an auto instruction that reads them when it is accessed (Marko,
                 // 2026-12-24: "they shouldn't contain the data, they should maintain a !vertices() auto-instruction that
                 // when accessed generate the stream of vertices"), so reading the root reads no element. It read as
                 // nothing before (2026-12-06), and the store still keeps nothing there: a write reads the store on its path
                 // up, never this. The root is the address the store's empty path is read at (2026-12-12): under /fen/#
                 // routed [/ => <>], /fen is the collection fen, which the pattern's head took for the root
                 final Map<Obj, Obj> graph = new LinkedHashMap<>();
                 graph.put(uri("V"), auto_(instLambda(ALL.maybe(), REC_TID.maybeSome(), (_, _) -> this.vertices())).tryToInst());
                 graph.put(uri("E"), auto_(instLambda(ALL.maybe(), REL_TID.maybeSome(), (_, _) -> this.edges())).tryToInst());
                 return rec(graph, grphTypes.PGRPH_TID, null);
             } else if (!vid.hasQ() && !vid.isBranch() && !vid.hasPattern()) {
                 // A COLLECTION IS THE STREAM OF ITS ELEMENTS: V and E read every vertex and every edge, as V/+ and E/+ do
                 // (Marko, 2026-12-06: "have it return all vertices or edges"), and a label reads its own, the subset of V or E
                 // it names, as <label>/+ does (Marko, 2026-12-23: "g:V g:person g:software g:E g:knows g:created, all streams
                 // of the respective elements"), a label the schema declares that has no elements yet an empty stream. The
                 // store keeps nothing at any of them, and their types are at their ?typeq. The collection is the store's
                 // name for it, past the space's routes
                 final fURI rel = this.relative(Space.Helper.routeFromSpace(vid, this.routes()));
                 if (1 == rel.segmentLength()) {
                     final String collection = rel.name();
                     if ("V".equals(collection) || "E".equals(collection) || (!KV_STORE.equals(collection)
                             && (this.isVertexLabel(collection) || this.isEdgeLabel(collection) || this.carries(collection))))
                         return super.read(vid.extend("+"));
                     if (!KV_STORE.equals(collection) && null != SchemaSpace.Helper.declared(this, collection))
                         return noobj();
                 }
             }
             return super.read(vid);
         });
     }

     /**
      * ... and an address the graph routes away is written there: a label's edges routed to a table are its rows, so
      * {@code g:consulted/4} writes the row {@code acme:consulted/4} that {@code g:V/4/OUT/consulted} reads.
      */
     @Override
     public Obj write(final fURI vid, final Obj obj) {
         final fURI away = this.routedAway(vid);
         return null == away ? super.write(vid, obj) : Machine.write(away, obj);
     }

     @Override
     public BiFunction<fURI, Obj, Obj> directWriter() {
         return (pattern, obj) -> {
             // A WILDCARD IS NO KEY (Marko, 2026-12-21: "wildcards shouldn't store"): a pattern write is written to the
             // stored entries it matches, and to none when none does, as a table's and a document store's is -- an
             // interior node a listing reports (noobj, nothing stored there) is no entry to write
             if (pattern.hasPattern()) {
                 IteratorUtil.stream(this.directReader().apply(pattern))
                         .filter(kv -> !kv.obj().isNoObj())
                         .toList()
                         .forEach(kv -> this.write(kv.furi(), obj));
                 return obj;
             }
             // DELETING A VERTEX, EDGE, OR FLAT ENTRY
             if (obj.isNoObj()) {
                 final fURI rel = this.relative(Space.Helper.routeFromSpace(pattern, this.routes()));
                 if (this.isFlatRead(rel)) {
                     this.writeFlat(rel, noobj());
                     return noobj();
                 }
                 // a property below an element is deleted as it is written: the element is rewritten without it (an edge's
                 // entry is its id whatever its form, as writeStructured looks it up)
                 final DataPath property = DataPath.withoutDB(rel);
                 if (property.hasField() && null != property.entry()
                         && (CommonUtil.isInt(property.entry()) || this.isEdgeCollection(property.collection()) || this.edgeAt(property))
                         && !DIRECTIONS.contains(property.field().toUpperCase())) {
                     this.writeStructured(rel, obj);
                     return noobj();
                 }
                 this.read(pattern).stream().forEach(e -> {
                     LOG.debug("deleting element %s", e.vid());
                     if (e instanceof VertexRec vertexToDrop) {
                         this.sjvm.V(vertexToDrop.element().id()).drop().hasNext();
                     } else if (e.isRel() && null != e.vid()) {
                         // an edge is read as its relation, at the edge's address
                         final DataPath edge = DataPath.withoutDB(this.relative(Space.Helper.routeFromSpace(e.vid(), this.routes())));
                         if (null != edge.entry())
                             IteratorUtil.stream(this.edges(edge.entry())).forEach(found -> this.sjvm.E(found.id()).drop().hasNext());
                     }
                 });
                 return noobj();
             }
             final fURI routed = Space.Helper.routeFromSpace(pattern, this.routes());
             LOG.debug("writing tp3 vid: %s => %s", pattern, routed);
             final fURI rel = this.relative(routed);
             // a type written to a label's path declares the label, at the label's ?typeq (SchemaSpace.Helper)
             if (obj.isType() && 1 == rel.segments().size()) {
                 SchemaSpace.Helper.declare(this, rel.name(), obj.as());
                 return obj;
             }
             // Flat key-value namespace (reserved kv_store label, or deduced).
             if (this.isFlatWrite(rel, obj)) {
                 this.writeFlat(rel, obj);
                 return obj;
             }
             this.writeStructured(rel, obj);
             return obj;
         };
     }

     @Override
     public void close() {
         try {
             this.sjvm().close();
         } catch (final Exception e) {
             LOG.error("error closing GraphTraversalSource", e);
         }
         try {
             if (this.remoteConnection != null) {
                 this.remoteConnection.close();
             }
         } catch (final Exception e) {
             LOG.error("error closing DriverRemoteConnection", e);
         }
         super.close();
     }

     // =======================================================================
     //  AbstractDataPathSpace hooks — flat kv_store namespace + structured write
     // =======================================================================

     @Override
     protected boolean isReservedFlatName(final String firstSegment) {
         return KV_STORE.equalsIgnoreCase(firstSegment);
     }

     @Override
     protected boolean isStructuredCollection(final fURI relativePath) {
         final List<String> segs = relativePath.segments();
         if (segs == null || segs.isEmpty())
             return false;
         final String c = segs.getFirst();
         if ("V".equalsIgnoreCase(c) || "E".equalsIgnoreCase(c))
             return true;
         if ("+".equals(c) || "#".equals(c))
             return true; // wildcard collection → schema resolution (readCollection)
         // element-kind qualified collection: V:<label> / E:<label> → schema type read
         final int colon = c.indexOf(':');
         if (colon > 0) {
             final String kind = c.substring(0, colon);
             return "V".equalsIgnoreCase(kind) || "E".equalsIgnoreCase(kind);
         }
         return this.isVertexLabel(c) || this.isEdgeLabel(c) || this.carries(c);
     }

     /**
      * Whether the edge at an address's entry carries its collection's label: which element an id names, a query of the
      * data, as a label the schema names no kind of is found by its element's id.
      */
     private boolean edgeAt(final DataPath dp) {
         return null != dp.entry() && IteratorUtil.stream(this.edges(dp.entry())).anyMatch(edge -> dp.collection().equals(edge.label()));
     }

     /**
      * WHETHER ANY ELEMENT CARRIES A LABEL: where a name the schema does not name keeps its data, among the elements or in
      * the flat namespace. A query of the data, which is the space's, never a type, which is the schema's (Marko,
      * 2026-12-26: "iterating a database is not 'wrong' .. its wrong when its done for the sake of type
      * checking/reasoning"): its answer is the graph's data, so a compile that asks it is never kept for its text (Cache).
      */
     private boolean carries(final String label) {
         if (!Cache.reads()) return false;
         Cache.touch();
         return this.sjvm.V().hasLabel(label).hasNext() || this.sjvm.E().hasLabel(label).hasNext();
     }

     /**
      * A VALUE AT A PATH NO LABEL NAMES IS A FLAT ENTRY, one segment deep as well ({@code /g/a/x{0} -> 1} writes
      * /g/a, as a span of zero is the empty path): a graph keeps its values on its elements, and a one-segment path
      * holds no element (writeStructured stores nothing there), so a value written there is kept in the flat
      * namespace, where it is read
      */
     @Override
     protected boolean isFlatWrite(final fURI relativePath, final Obj obj) {
         return super.isFlatWrite(relativePath, obj)
                 || (1 == relativePath.segments().size() && !obj.isRec() && !this.isStructuredCollection(relativePath));
     }

     /**
      * Normalize a routed path to the space-relative form.  {@code routeFromSpace}
      * strips the route key for mapped collections ({@code /g/V} → {@code V/1})
      * but leaves unmapped paths absolute ({@code /g/kv_store/x}); strip the
      * {@code /g/} prefix here so the flat namespace sees a consistent relative key.
      */
     private fURI relative(final fURI routed) {
         final fURI prefix = this.pattern().retractPattern();
         if (!routed.hasPrefix(prefix)) return routed;
         // Keep the leading '/' so a ':' in the first remaining segment (e.g.
         // V:person) is NOT re-parsed as a scheme separator.  removePrefix's
         // string form drops it, turning "V:person" into scheme "V" + "person".
         return f(routed.toString().substring(prefix.toString().length()));
     }

     /**
      * Whether a read of a routed path is the flat key-value namespace's: the reserved kv_store label, or a collection
      * no element carries. Only a path under this space's prefix can be; an absolute cross-space path (the g:schema route to
      * the schema) is read where it points. A pushdown plan reads elements, so it declines such a source.
      */
     public boolean readsFlat(final fURI routed) {
         return (!routed.isAbsolute() || routed.hasPrefix(this.pattern().retractPattern())) && this.isFlatRead(this.relative(routed));
     }

     /**
      * A routed path that kept this space's prefix ({@code /g/person/+}, which no route strips) reads as db/collection;
      * any other ({@code V/1}, or {@code fen/1} under {@code /fen/#} routed {@code [/ => <>]}) has its collection
      * first. The prefix is asked as an address (2026-12-12): a first segment compared with the pattern's as text read
      * that single root's {@code fen/1} as the db fen.
      */
     @Override
     public DataPath dataPath(final fURI routed) {
         final fURI prefix = this.pattern().retractPattern();
         // A ROUTE CAN STRIP AN ADDRESS TO THE SPACE'S OWN ROOT: a scheme space mounted `t:#` with the route
         // `t: => <>` leaves `t:` as the EMPTY path, which names no collection. Indexing that absent first
         // segment threw "Index 0 out of bounds for length 0" out of every root read and every traversal over one
         // (<t:> >>, the traversal's held(address) at the root), so an empty routed path reads as the bare root.
         return routed.segments().isEmpty() || (!prefix.segments().isEmpty() && routed.hasPrefix(prefix))
                 ? DataPath.of(routed)
                 : DataPath.withoutDB(routed);
     }

     /**
      * THE ELEMENTS A COLLECTION NAMES, as the read lists them (2026-11-25): V's vertices, E's edges, and a label's own
      * vertices or edges, as the schema names its kind, or both where it names none. Every pushdown plan over a
      * collection starts here: skip, limit and their pair took E() for every collection but V, sum, order and dedup read
      * every vertex, and where refused all but V. A collection the space reads flat ({@link #readsFlat}) names no
      * elements, and the plans decline it.
      */
     public GraphTraversal<? extends Element, ? extends Element> elements(final String collection) {
         return switch (collection) {
             case "V" -> this.sjvm.V();
             case "E" -> this.sjvm.E();
             // a label the schema names no kind of is its vertices and its edges, one traversal of both
             default -> this.isVertexLabel(collection) ? this.sjvm.V().hasLabel(collection)
                     : this.isEdgeLabel(collection) ? this.sjvm.E().hasLabel(collection)
                     : this.sjvm.union((Traversal<?, Element>) (Traversal) __.V().hasLabel(collection),
                     (Traversal<?, Element>) (Traversal) __.E().hasLabel(collection));
         };
     }

     /** What a read of an element puts in a stream: a vertex's record, which keeps the vertex, or an edge's relation. */
     public Obj element(final Element element) {
         return element instanceof Vertex vertex ? new VertexRec(vertex, this) : this.relation((Edge) element);
     }

     @Override
     protected void writeFlat(final fURI relativePath, final Obj obj) {
         final String key = relativePath.toString();
         if (obj.isNoObj()) {
             this.sjvm.V().hasLabel(KV_STORE).has(KV_KEY, key).drop().toList();
             return;
         }
         final Vertex existing = IteratorUtil.stream(
                 this.sjvm.V().hasLabel(KV_STORE).has(KV_KEY, key)).findFirst().orElse(null);
         if (existing != null) {
             this.sjvm.V(existing.id()).property(KV_VALUE, SERIALIZER.write(obj)).toList();
         } else {
             this.sjvm.addV(KV_STORE).property(KV_KEY, key).property(KV_VALUE, SERIALIZER.write(obj)).next();
         }
     }

     @Override
     protected Iterator<IdObj> readFlat(final fURI relativePath, final fURI pattern) {
         final fURI nodePattern = pattern.asNode();
         if (relativePath.hasPattern()) {
             return IteratorUtil.stream(this.sjvm.V().hasLabel(KV_STORE)).flatMap(v -> {
                 final String key = v.value(KV_KEY).toString();
                 final fURI vid = Space.Helper.routeToSpace(this, f(key));
                 final Obj val = SERIALIZER.read(v.value(KV_VALUE).toString());
                 final List<IdObj> out = new ArrayList<>();
                 if (vid.test(nodePattern))
                     out.add(IdObj.of(vid, val));
                 else if (val.isPolyStruct())
                     out.addAll(Space.Helper.unrollPoly(vid, val.as(), nodePattern));
                 return out.stream();
             }).iterator();
         }
         final Vertex v = IteratorUtil.stream(
                 this.sjvm.V().hasLabel(KV_STORE).has(KV_KEY, relativePath.toString())).findFirst().orElse(null);
         if (v == null)
             return IteratorUtil.of();
         return IteratorUtil.of(IdObj.of(nodePattern, SERIALIZER.read(v.value(KV_VALUE).toString())));
     }

     @Override
     protected void writeStructured(final fURI relativePath, final Obj obj) {
         final DataPath dp = DataPath.withoutDB(relativePath);
         if (dp.collection() == null || dp.entry() == null)
             return;
         // an edge where the schema's E names the label, or, of a label the schema names no kind of, where the edge at the
         // entry's id carries it: a write finds its element by its id
         final boolean edge = this.isEdgeCollection(dp.collection())
                 || (!"V".equals(dp.collection()) && !this.isVertexLabel(dp.collection()) && this.edgeAt(dp));
         // A rec at a non-integer entry is no vertex id: park it in the flat namespace so the >> spine traversal can still
         // descend into it. An edge entry is looked up as the graph writes its edge ids (isId; JanusGraph's are relation
         // ids, no numbers), and an entry that is no edge id names no edge
         if (!edge && !CommonUtil.isInt(dp.entry())) {
             this.writeFlat(relativePath, obj);
             return;
         }
         final Object id = coerceId(dp.entry());
         final Iterator<? extends Element> found = edge ? this.edges(dp.entry()) : this.vertices(dp.entry());
         final Element existing = IteratorUtil.stream(found).findFirst().orElse(null);
         // AN EDGE IS ADDED WITH addE, AND WRITTEN WHERE IT IS (Marko, 2026-12-23: an element is written through its
         // space): its properties are written as a vertex's are, and a write at an edge the graph does not have adds none
         if (edge && null == existing)
             return;
         // AN ADDRESS NAMES AN ELEMENT BY ITS LABEL TOO (2026-12-02): /g/software/1 is no address of marko, a person, so a
         // write there is refused, never laid over him
         if (null != existing && !"V".equals(dp.collection()) && !"E".equals(dp.collection()) && !existing.label().equals(dp.collection()))
             throw MTronException.of("element %s is a %s, not a %s: %s is not its address", dp.entry(), existing.label(), dp.collection(), relativePath);
         // A WRITE BELOW AN ELEMENT IS ONE OF ITS PROPERTIES (Marko, 2026-12-02: a keyed value's parts lie below it): the
         // element's properties, that one set and the rest kept, are written as the element. An edge is added with addE,
         // and an edge's ends are traversed, never written
         if (dp.hasField() && DIRECTIONS.contains(dp.field().toUpperCase()))
             throw MTronException.of("an edge is added with addE, not written at %s", relativePath);
         // AN EDGE'S PROPERTIES ARE AT ITS PROP (Marko, 2026-12-27: "edge properties have the id/prop pattern like vertices.
         // g:E/9/prop"): the edge itself is its relation, which a write does not replace
         if (edge && (!dp.hasField() || !PROP.equals(dp.field())))
             throw MTronException.of("an edge's properties are written at its prop, not at %s", relativePath);
         if (dp.hasField() && null == existing)
             throw MTronException.of("no vertex is at %s/%s to hold %s", dp.collection(), dp.entry(), relativePath);
         final fURI below = edge ? dp.extension() : !dp.hasField() ? null
                 : dp.hasExtension() ? f(dp.field()).extend(dp.extension()) : f(dp.field());
         final Map<Obj, Obj> properties = new LinkedHashMap<>();
         if (null != below)
             new ElementMap<>(existing).forEach((key, value) -> properties.put(uri(key.uriValue().name()), value));
         final Obj written = null != below ? rec(properties).at(uri(below), obj) : obj;
         if (!written.isRec())
             throw MTronException.of("a graph element requires a Rec; cannot promote %s", written.type());
         // an element keeps its label; a new vertex takes its collection's, else the rec's LABEL, else the label its type
         // names (person for person/prop)
         final String label = null != existing ? existing.label()
                 : !"V".equals(dp.collection()) ? dp.collection()
                 : written.asRec().jvm().containsKey(grphInstSet.LABEL) ? written.asRec().jvm().get(grphInstSet.LABEL).uriValue().toString()
                 : this.label(written.tid());
         // A REC WRITTEN AT AN ELEMENT IS ITS PROPERTIES (Marko, 2026-12-02: V/1 -> rec overwrites all properties and adds
         // the rec's): the element's properties are the rec's, a vertex's edges kept, as a write replaces what its address
         // holds. A vertex not there is created at the address's id, so it reads back where it was written; the graph's
         // own id is asked for at V/_?incrq (grphIncrQ). A graph that mints its own ids (a remote one) mints one here too,
         // as it always has
         final Map<Obj, Obj> record = new LinkedHashMap<>();
         written.asRec().jvm().forEach((key, value) -> {
             if (!key.equals(grphInstSet.LABEL) && !value.isNoObj() && !value.isNone() && !value.isAuto())
                 record.put(key, value);
         });
         // every property is named and converted before the element is touched, a poly under its mtron: key as
         // ElementMap keeps one, so a key no property is named by is refused with the element as it was
         final Map<String, Object> stored = new LinkedHashMap<>();
         record.forEach((key, value) -> {
             if (!key.isUri())
                 throw MTronException.of("an element property is named by a uri, not %s: %s", key, relativePath);
             stored.put((value.isPolyStruct() ? key.uriValue().scheme("mtron") : key.uriValue()).toString(), ObjTP3Serializer.tp3Value(value));
         });
         // a new vertex of a label the schema has no type for is refused before the graph is touched, or defines it
         // (auto_def) before the graph is touched: a definition that fails leaves the graph as it was
         final boolean undeclared = null == existing && this.admitLabel(label, written);
         try {
             // Promote parked flat entries before the first vertex of a new label: a schema's label keeps its entries apart,
             // and any other is new while no vertex carries it, a query of the data, asked before the label is defined
             final boolean parked = null == existing && !this.isVertexLabel(label) && !this.sjvm.V().hasLabel(label).hasNext();
             if (undeclared)
                 this.defineVertexLabel(label, rec(record));
             if (parked)
                 this.migrateFlatToStructured(label);
             final Element element = null != existing ? existing
                     : this.supportsUserSuppliedIds ? this.sjvm.addV(label).property(org.apache.tinkerpop.gremlin.structure.T.id, id).next()
                     : this.sjvm.addV(label).next();
             final Supplier<GraphTraversal<?, ? extends Element>> traversal = () -> edge ? this.sjvm.E(element.id()) : this.sjvm.V(element.id());
             // the rec's properties are set before the ones it lacks are dropped, so a refusal on the way never empties it.
             // toList(), not iterate(): a 3.8 client's iterate() sends a discard() step, which a 3.7 server (JanusGraph
             // 1.1) cannot locate
             stored.forEach((key, value) -> traversal.get().property(key, value).next());
             if (null != existing)
                 existing.keys().stream().filter(key -> !stored.containsKey(key)).toList()
                         .forEach(key -> traversal.get().properties(key).drop().toList());
             this.at(AUTO_TX).ifPresent(x -> {
                 if (x.boolValue())
                     this.sjvm.tx().commit();
             });
         } catch (final Exception e) {
             throw MTronException.of(e);
         }
     }

     @Override
     protected Stream<FlatEntry> scanFlat(final String collectionPrefix) {
         final String prefix = collectionPrefix + "/";
         return IteratorUtil.stream(this.sjvm.V().hasLabel(KV_STORE)
                         .has(KV_KEY, org.apache.tinkerpop.gremlin.process.traversal.TextP.startingWith(prefix)))
                 .map(v -> new FlatEntry(v.value(KV_KEY).toString(),
                         SERIALIZER.read(v.value(KV_VALUE).toString())));
     }

     @Override
     protected void removeFlat(final String fullKey) {
         this.sjvm.V().hasLabel(KV_STORE).has(KV_KEY, fullKey).drop().toList();
     }
 }
