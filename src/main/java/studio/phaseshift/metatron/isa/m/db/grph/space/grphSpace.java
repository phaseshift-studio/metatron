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
 import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversal;
 import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversalSource;
 import org.apache.tinkerpop.gremlin.structure.*;
 import org.apache.tinkerpop.gremlin.structure.io.binary.TypeSerializerRegistry;
 import org.apache.tinkerpop.gremlin.structure.util.GraphFactory;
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
 import java.util.stream.IntStream;
 import java.util.stream.Stream;

 import static studio.phaseshift.metatron.Tokens.*;
 import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
 import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
 import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN;
 import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
 import static studio.phaseshift.metatron.isa.m.mInstSet.REC_TYPE;
 import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
 import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.union_;
 import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
 import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
 import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
 import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
  import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
 import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

 /*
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
      * JanusGraph spells its edge ids itself ({@code e8sl-loo8-wet-mtv4}).
      */
     private final boolean longVertexIds;
     private final boolean longEdgeIds;

     public static final fURI GRPH_SPACE_TID = grphInstSet.GRPH_ISA_TID.extend(SPACE).extend("grphspace");
     public static final Type GRPH_SPACE_TYPE = TypeBuilder.build()
             .tid(SPACE_TID)
             .vid(GRPH_SPACE_TID)
             .isaPredicate(rec(
                     uri(SCHEMA).maybe().asUri(), URI_TYPE,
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
                 space.declareSchema();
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

     /**
      * V AND E ARE EVERY VERTEX AND EVERY EDGE (Marko, 2026-12-06), so the type of each is the union of the types of the
      * labels of its kind (Marko, 2026-12-24), declared at its {@code ?typeq} and named by its address ({@code g:V},
      * {@code g:E}), as an inferred label type is (SchemaSpace.Helper), so it describes and judges nothing: typeq returns
      * it expanded, at V and at each element and field below it ({@code *g:V/1?typeq} is person's and software's types, a
      * level down). It is declared only where an inferred type is, or nothing is: a declaration made at V or E stands, as
      * a declared collection is not inferred. It is declared again only when its members change, and withdrawn when no
      * label of its kind remains.
      */
     private void declareElements(final String collection) {
         this.declareElements(collection, () -> Stream.concat(
                         this.schemaElements.getOrDefault(collection, List.of()).stream(),
                         IteratorUtil.stream("V".equals(collection) ? this.sjvm.V().label().dedup() : this.sjvm.E().label().dedup())
                                 .filter(label -> !KV_STORE.equals(label))
                                 .map(label -> SchemaSpace.Helper.type(this, label))
                                 .filter(Objects::nonNull))
                 .distinct()
                 .toList());
     }

     // the label types the schema's V and E name, each the union of the labels of its kind, read when the graph mounts
     // (declareSchema): V and E hold them whatever the store holds
     private volatile Map<String, List<Type>> schemaElements = Map.of();

     /**
      * Declare V or E as the union of the types {@code labels} answers, where an inferred type is declared there or
      * nothing is (asking {@code labels} only then), and only when its members change; withdrawn when it answers none.
      */
     private void declareElements(final String collection, final Supplier<List<Type>> labels) {
         final fURI address = SchemaSpace.Helper.address(this, collection);
         final fURI typeq = address.addQ(QCollection.TYPEQ);
         final Obj stored = QCollection.held(this, typeq);
         if (!stored.stream().allMatch(term -> address.equals(Type.Helper.unit(term).vid())))
             return;
         final List<Type> types = labels.get();
         final List<Type> members = stored.stream()
                 .flatMap(term -> Type.Helper.unit(term).asType().getUnionPredicate().stream())
                 .toList();
         if (types.size() == members.size() && IntStream.range(0, types.size()).allMatch(i -> types.get(i).equals(members.get(i))
                 && Objects.equals(types.get(i).isPredicateObj(), members.get(i).isPredicateObj())))
             return;
         if (types.isEmpty())
             QProc.Layer.write(this, typeq, noobj(), NoObj::noobj);
         else
             SchemaSpace.Helper.declare(this, collection,
                     T(ALL, null, union_(new ArrayList<Obj>(types)).tryToInst(), null).selfVID(address).as());
     }

     /** The address of the vertex with this id, as the space's routes spell it ({@code /g/V/1}, {@code g:V/1}). */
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
      * THE TID AN ELEMENT CARRIES: its label's declared type, else the bare label. An inferred label's type is not the
      * element's own: >>= re-tags an element with its tid, and an inferred type there would refuse the very write that
      * widens it (see {@link SchemaSpace.Helper}).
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
      * element: 8049 edges made 8062 {@code ?typeq} reads. A read declares no type, and a type it infers is none the
      * element carries, so a label's tid holds for the read. The space is in the binding, as a read of another graph
      * may run within this one's.
      */
     private record Tids(grphSpace space, Map<String, fURI> tids) {
     }

     private static final ScopedValue<Tids> TIDS = ScopedValue.newInstance();

     /**
      * WHETHER A LABEL NAMES VERTICES, ASKED OF WHAT THE GRAPH DECLARES (Marko, 2026-12-26: the label guards from
      * ?typeq): a label whose type V's union declares names vertices, and only a label neither V's nor E's union declares
      * is asked of the graph itself ({@link #declaredKind}).
      */
     boolean isVertexLabel(final String label) {
         final Boolean declared = this.declaredKind(label, "V");
         if (null != declared) return declared;
         // the graph's answer is its data: a compile that asks it (a rewrite's guard) is never kept for its text
         Cache.touch();
         return this.sjvm.V().hasLabel(label).hasNext();
     }

     /**
      * Whether a label names edges: a label whose type E's union declares, as {@link #isVertexLabel} asks V's.
      */
     boolean isEdgeLabel(final String label) {
         final Boolean declared = this.declaredKind(label, "E");
         if (null != declared) return declared;
         Cache.touch();
         return this.sjvm.E().hasLabel(label).hasNext();
     }

     /**
      * WHETHER A LABEL'S ELEMENTS ARE OF A KIND, as the graph declares it: the type its own {@code ?typeq} declares a
      * member of V's union for vertices, of E's for edges, which the graph declares from its schema when it mounts
      * ({@link #declareSchema}). Read from the declarations alone, never through a read of the schema, which a graph that
      * holds its schema in its own pattern would answer by asking this again. Null when the label declares no type or
      * neither union holds it, so the graph is asked: a compile that reads only declarations reads no data and is kept for
      * its text (Cache), and a declaration that changes moves the memory's version, so a code kept under it is compiled
      * again.
      */
     private Boolean declaredKind(final String label, final String kind) {
         // a guard asks it on every rewrite it tries, and a walk on every element: read once while the memory holds the
         // version it was read at, as a declaration changed moves the version of the memory that holds the space
         final long version = Machine.current().memory().version();
         Kinds held = this.kinds;
         if (version != held.version()) this.kinds = held = new Kinds(version, new ConcurrentHashMap<>());
         final Kind declared = held.labels().computeIfAbsent(label, this::declaredKind);
         return Kind.NONE == declared ? null : "V".equals(kind) ? declared.vertices() : declared.edges();
     }

     /** a label's kind, read from the declarations: which of V's and E's unions hold the type its own ?typeq declares */
     private Kind declaredKind(final String label) {
         final Type type = SchemaSpace.Helper.held(this, label);
         if (null == type) return Kind.NONE;
         final boolean vertices = this.declaredElements("V").stream().anyMatch(member -> type.vid().equals(member.vid()));
         final boolean edges = this.declaredElements("E").stream().anyMatch(member -> type.vid().equals(member.vid()));
         return vertices || edges ? new Kind(vertices, edges) : Kind.NONE;
     }

     /** whether a label's elements are vertices, edges or both, as the graph declares it; NONE when it does not */
     private record Kind(boolean vertices, boolean edges) {
         private static final Kind NONE = new Kind(false, false);
     }

     /** the labels' kinds read while the memory was at a version */
     private record Kinds(long version, Map<String, Kind> labels) {
     }

     private volatile Kinds kinds = new Kinds(-1L, new ConcurrentHashMap<>());

     /**
      * The types V or E declares as its union's members, where its declared type is the inferred union
      * ({@link #declareElements}), else none: a declaration made at V or E is no kind's list of labels.
      */
     private List<Type> declaredElements(final String collection) {
         final fURI address = SchemaSpace.Helper.address(this, collection);
         final Obj stored = QCollection.held(this, address.addQ(QCollection.TYPEQ));
         return stored.stream().allMatch(term -> address.equals(Type.Helper.unit(term).vid()))
                 ? stored.stream().flatMap(term -> Type.Helper.unit(term).asType().getUnionPredicate().stream()).toList()
                 : List.of();
     }

     /**
      * Whether a collection's entries are edges: E, or a label edges carry and no vertex does. A label both carry names
      * the vertices, as a read of it does.
      */
     public boolean isEdgeCollection(final String collection) {
         return "E".equals(collection) || (!"V".equals(collection) && !this.isVertexLabel(collection) && this.isEdgeLabel(collection));
     }

     @Override
     public Stream<String> collections() {
         return Stream.concat(IteratorUtil.stream(this.sjvm.V().label().dedup()), IteratorUtil.stream(this.sjvm.E().label().dedup()))
                 .filter(label -> !KV_STORE.equals(label))
                 .distinct();
     }

     /**
      * A LABEL READS AS ITS ELEMENTS (Marko, 2026-12-23), so a read of a label is typed by its elements' declaration.
      */
     @Override
     public boolean readsRecords() {
         return true;
     }

     /**
      * A SCHEMA'S LABELS ARE DECLARED WHEN THE GRAPH MOUNTS (Marko, 2026-12-25: from() typing without access): each type
      * the schema holds, at the label it is held under, at that label's ?typeq as the label's elements ({@code {2}T{*}},
      * SchemaSpace.Helper.declare), so a read of the label, or of an element below it, is typed with no element read.
      * They are declared only through a typeq that does not verify (SchemaSpace.Helper.mount gives a space one): a typeq
      * the graph lists itself verifies unless it says otherwise, and judging each label would read every element the
      * graph holds, so its labels are left undeclared.
      */
     private void declareSchema() {
         final fURI schema = SchemaSpace.Helper.schema(this);
         if (null == schema || QCollection.verifies(this)) return;
         final Map<fURI, Type> labels = new LinkedHashMap<>();
         final Map<String, Type> kinds = new HashMap<>();
         Machine.read(schema.extend("+").asBranch()).stream()
                 .filter(Obj::isRel)
                 .map(Obj::asRel)
                 .filter(entry -> entry.second().isType())
                 .forEach(entry -> {
                     final String label = entry.first().uriValue().toString();
                     final Type type = entry.second().asType();
                     // V and E are no labels: each says which labels are of its kind (below)
                     if ("V".equals(label) || "E".equals(label)) kinds.put(label, type);
                     else {
                         SchemaSpace.Helper.declare(this, label, type);
                         labels.put(type.vid(), type);
                     }
                 });
         // ... AND V AND E AS THE SCHEMA STATES THEM (Marko, 2026-12-26: "what you are doing with V and E is good"): each
         // the union of the types of the labels of its kind, declared as the graph declares them from its store
         // (declareElements), so a compile that asks a label's kind reads declarations, and the mount reads no element
         final Map<String, List<Type>> elements = new HashMap<>();
         for (final String collection : List.of("V", "E"))
             elements.put(collection, null == kinds.get(collection) ? List.of()
                     : kinds.get(collection).getUnionPredicate().stream()
                             .map(member -> labels.get(null == member.vid() ? member.tid() : member.vid()))
                             .filter(Objects::nonNull)
                             .toList());
         this.schemaElements = Map.copyOf(elements);
         elements.forEach((collection, members) -> this.declareElements(collection, () -> members));
     }

     /**
      * The properties of every element of a label, folded: the vertices that carry it, else the edges. A poly property
      * is stored under an {@code mtron:} key ({@link ElementMap}), and is the field its name says.
      */
     @Override
     public Rec fields(final String label) {
         final Iterator<? extends Element> elements = this.isVertexLabel(label)
                 ? this.sjvm.V().hasLabel(label) : this.sjvm.E().hasLabel(label);
         return SchemaSpace.Helper.fields(IteratorUtil.stream(elements).map(element -> {
             final Map<Obj, Obj> properties = new LinkedHashMap<>();
             new ElementMap<>(element).forEach((key, value) -> {
                 properties.put(uri(key.uriValue().name()), value);
             });
             return rec(properties);
         }));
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
      * the edge directions a path below a vertex walks (VertexRec.at), so none of them names a property of it
      */
     private static final Set<String> DIRECTIONS = Set.of("OUT", "IN", "BOTH");

     /**
      * THE ID AN ENTRY NAMES, as reads and writes look an element up alike: a number is a long (Marko, 2026-12-23:
      * "mtron's int::T is backed by a Java long. so we should use long as the canonical ID type"), the id a JanusGraph
      * keys on its vertices and the one a TinkerGraph's LONG id managers convert any number to. Any other entry is
      * answered as it is: the id as a graph spells it, a JanusGraph edge's {@code e8sl-loo8-wet-mtv4}.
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
      * the graph spells those ids itself, as a JanusGraph does its edges'. Where they are longs alone the graph refuses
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
      * Whether a label names another space ({@code te:hot}): its text has a namespace prefix. A step's routed address
      * keeps such a label whole ({@code <vertex>/OUT/te:hot}), and the vertex's edges in that space are read by it.
      */
     public static boolean isExternal(final String label) {
         return label.indexOf(':') > 0;
     }

     private Iterator<IdObj> readVertexTraversal(final DataPath dp) {
         final Iterator<Vertex> vertices = dp.entryIsWildcard()
                 ? this.sjvm.V() : this.vertices(dp.entry());
         return IteratorUtil.stream(vertices).flatMap(v -> traverseVertex(v, dp)).iterator();
     }

     private Stream<IdObj> traverseVertex(final Vertex v, final DataPath dp) {
         final Direction dir = "OUT".equalsIgnoreCase(dp.field()) ? Direction.OUT : Direction.IN;
         final String firstExt = dp.extension() != null && dp.extension().segmentLength() > 0
                 ? dp.extension().segments().getFirst() : null;
         final boolean firstExtIsDirection = "IN".equalsIgnoreCase(firstExt) || "OUT".equalsIgnoreCase(firstExt);
         final boolean external = firstExt != null && isExternal(firstExt);
         final boolean hasLabel = firstExt != null && !firstExt.equals("+") && !firstExt.equals("#") && !firstExtIsDirection && !external;

         // ── external space traversal: a label with a namespace prefix → Router ──
         if (external) {
             // AN EXTERNAL EDGE FROM A VERTEX IS AN OUT-EDGE (Marko, 2026-12-23: "an external edge from a vertex would be an
             // outedge. when a rdbms links to a vertex, its a inedge"): the space keys it by the vertex, so IN reads none of
             // them. A record of another space that links to the vertex is an in-edge, which no read finds yet
             if (Direction.IN == dir)
                 return Stream.empty();
             final fURI externalBase = f(firstExt.indexOf("://") > 0 ? firstExt : "/" + firstExt.replace(':', '/'))
                     .extend(String.valueOf(dp.entry()));
             final List<String> remainder = dp.extension().segmentLength() > 1
                     ? dp.extension().segments().subList(1, dp.extension().segmentLength())
                     : List.of();
             // first remainder segment is the child key (if not a wildcard), skip in cascade
             final String childKey = remainder.isEmpty() || "+".equals(remainder.get(0)) || "#".equals(remainder.get(0))
                     ? "+" : remainder.get(0);
             final List<String> cascadeSegs = remainder.size() <= 1 || "+".equals(remainder.get(0)) || "#".equals(remainder.get(0))
                     ? List.of() : remainder.subList(1, remainder.size());
             final fURI exactPattern = externalBase.extend(childKey);
             final Obj readResult = Machine.read(exactPattern);
             final List<IdObj> readResults = readResult.isObjs()
                     ? IteratorUtil.stream(readResult.objsValue().iterator())
                     .map(o -> IdObj.of(o.vid() != null ? o.vid() : exactPattern, o)).toList()
                     : readResult.isNoObj() ? List.of()
                     : List.of(IdObj.of(exactPattern, readResult));
             return readResults.stream()
                     .flatMap(kv -> {
                         Obj result = kv.obj();
                         for (final String seg : cascadeSegs) {
                             if ("+".equals(seg)) continue;
                             if ("#".equals(seg)) break;
                             result = result.asRec().at(uri(seg));
                         }
                         return result.stream().map(o -> IdObj.of(kv.furi(), o));
                     });
         }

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
         return IteratorUtil.stream(edges).flatMap(e -> {
             Stream<Obj> stream = Stream.of(new EdgeRec(e, this));
             for (final String seg : cascade) {
                 if ("+".equals(seg)) continue;
                 stream = stream.flatMap(o -> o.asRec().at(uri(seg)).stream());
                 if ("#".equals(seg)) break;
             }
             return stream.map(o -> IdObj.of(this.elementVID(e), o));
         });
     }

     private Iterator<IdObj> readEdgeTraversal(final DataPath dp) {
         final Edge e = IteratorUtil.stream(this.edges(dp.entry())).findFirst().orElse(null);
         if (e == null) return IteratorUtil.of();
         final Vertex bare = "OUT".equalsIgnoreCase(dp.field()) ? e.outVertex() : e.inVertex();
         // Re-fetch full vertex — edge endpoints from remote traversals are ReferenceVertex refs
         final Vertex target = IteratorUtil.stream(this.sjvm.V(bare.id())).findFirst().orElse(bare);
         Stream<Obj> stream = Stream.of(new VertexRec(target, this));
         if (dp.hasExtension())
             for (final String seg : dp.extension().segments()) {
                 if ("+".equals(seg)) continue;
                 if ("#".equals(seg)) break;
                 stream = stream.flatMap(o -> o.asRec().at(uri(seg)).stream());
             }
         return stream.map(o -> IdObj.of(this.elementVID(target), o)).iterator();
     }


     @Override
     public Obj labelDeclaration(final fURI address) {
         final fURI label = this.relative(Space.Helper.routeFromSpace(address, this.routes()));
         // NO ALGEBRA HANGS OFF A GRAPH SPACE (Marko, 2026-12-24: "NOT dangle algebras off grphSpace"): the root, V and E
         // declare what the space's type does, and a graph's algebra is for the types of its elements to declare
         if (label.segmentLength() == 0 || (label.segmentLength() == 1 && ("V".equals(label.name()) || "E".equals(label.name()))))
             return QCollection.declaration(GRPH_SPACE_TYPE);
         if (label.segmentLength() != 1 || label.hasPattern() || label.isBranch()) return noobj();
         final Type type = SchemaSpace.Helper.type(this, label.name());
         if (null == type) return noobj();
         // A locally inferred type is held at this label's ?typeq. Its own declaration was checked first.
         return QCollection.declaration(null == type.vid() || type.vid().qLess().equals(address.qLess())
                 ? type.parentType() : type);
     }

     private Iterator<IdObj> readCollection(final DataPath dp) {
         if (!dp.hasCollection()) return IteratorUtil.of();

         // -- wildcard: the V / E meta-collections, not the label types --
         if (dp.collectionIsWildcard())
             return Stream.of(f("V"), f("E")).map(vid -> T(REC_TID, vid, null, null)).map(t -> IdObj.of(t.vid(), t)).iterator();

         // -- V / E meta-collections, as the store answers them to a walk (a read of V or E answers its elements,
         // grphSpace.read): the types of their labels. Answering nothing here sent a root read (*g:, *g:+) down a
         // subtree walk that failed, and answering the elements made a write's walk up from one find them held above it --
         if ("V".equals(dp.collection()) || "E".equals(dp.collection()))
             return SchemaSpace.Helper.types(this)
                     .filter(t -> "V".equals(dp.collection()) ? this.isVertexLabel(t.vid().name()) : this.isEdgeLabel(t.vid().name()))
                     .map(t -> IdObj.of(t.vid(), t)).iterator();

         // -- element-kind qualified collection: V:<label> / E:<label> --
         // e.g. /g/V:person resolves the person vertex label type; /g/E:knows the knows edge label type.
         final String collection = dp.collection();
         final int colon = collection.indexOf(':');
         if (colon > 0)
             return this.resolveCollectionSchema(collection.substring(colon + 1));

         // -- a label: its declared or inferred type --
         return this.resolveCollectionSchema(collection);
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
                         .map(e -> IdObj.of(this.elementVID(e), e instanceof Vertex v ?
                                 new VertexRec(v, this) :
                                 new EdgeRec((Edge) e, this))).iterator();
             } else {
                 // a read looks up the key a write stores at (Space.Helper.key): x?k=v reads x
                 final fURI routed = Space.Helper.routeFromSpace(Space.Helper.key(pattern), this.routes());

                 LOG.debug("reading tp3 vid: %s => %s", pattern, routed);
                 if (routed.hasScheme() && !routed.test(this.pattern())) {
                     return new IdObj(routed, Machine.current().memory().read(routed)).iterator();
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
                     return IteratorUtil.stream(iterator)
                             .map(v -> IdObj.of(this.elementVID(v), new VertexRec(v, this)))
                             .map(idobj -> {
                                 if (dp.hasField()) {
                                     return IdObj.of(idobj.furi().extend(field), idobj.obj().asRec().at(field));
                                 } else {
                                     return idobj;
                                 }
                             }).iterator();
                 } else if ("E".equals(dp.collection())) {
                     // ── OUT/IN traversal on edge — route to endpoint vertex ──
                     if (dp.hasField() && ("OUT".equalsIgnoreCase(dp.field()) || "IN".equalsIgnoreCase(dp.field()))) {
                         return readEdgeTraversal(dp);
                     }
                     final Iterator<Edge> iterator = dp.entryIsWildcard() ? this.sjvm.E() : this.edges(dp.entry());
                     return (Iterator) IteratorUtil.stream(iterator)
                             .map(e -> IdObj.of(this.elementVID(e), new EdgeRec(e, this)))
                             .map(idobj -> {
                                 if (dp.hasField()) {
                                     return IdObj.of(idobj.furi().extend(field), idobj.obj().asRec().at(field));
                                 } else {
                                     return idobj;
                                 }
                             })
                             .iterator();
                 } else {
                     // ── label-level collection (e.g. g:person, g:knows): the graph says whose label it is ──
                     if (this.isVertexLabel(dp.collection())) {
                         if (dp.hasField() && ("OUT".equalsIgnoreCase(dp.field()) || "IN".equalsIgnoreCase(dp.field()))) {
                             return readVertexTraversal(dp);
                         }
                         final Iterator<Vertex> vIter = dp.entryIsWildcard()
                                 ? this.sjvm.V().hasLabel(dp.collection())
                                 : this.vertices(dp.entry());
                         return IteratorUtil.stream(vIter)
                                 .map(v -> IdObj.of(this.elementVID(v), new VertexRec(v, this)))
                                 .map(idobj -> {
                                     if (dp.hasField()) {
                                         return IdObj.of(idobj.furi().extend(field),
                                                 idobj.obj().asRec().at(field));
                                     } else {
                                         return idobj;
                                     }
                                 }).iterator();
                     } else if (this.isEdgeLabel(dp.collection())) {
                         if (dp.hasField() && ("OUT".equalsIgnoreCase(dp.field()) || "IN".equalsIgnoreCase(dp.field()))) {
                             return readEdgeTraversal(dp);
                         }
                         final Iterator<Edge> eIter = dp.entryIsWildcard()
                                 ? this.sjvm.E().hasLabel(dp.collection())
                                 : this.edges(dp.entry());
                         return (Iterator) IteratorUtil.stream(eIter)
                                 .map(e -> IdObj.of(this.elementVID(e), new EdgeRec(e, this)))
                                 .map(idobj -> {
                                     if (dp.hasField()) {
                                         return IdObj.of(idobj.furi().extend(field),
                                                 idobj.obj().asRec().at(field));
                                     } else {
                                         return idobj;
                                     }
                                 }).iterator();
                     }
                 }
                 LOG.debug("unknown tp3 vid: %s", pattern);
                 final fURI full = Space.Helper.routeFromSpace(pattern, this.routes());
                 if (full.equals(pattern)) return readCollection(dp);
                 return IdObj.of(full, Machine.current().memory().read(full)).iterator();
             }
         };
     }

     /**
      * A LABEL'S TYPE IS INFERRED WHEN ITS {@code ?typeq}, OR ONE BELOW IT, IS FIRST READ (SchemaSpace.Helper: discovery
      * is lazy), so the read returns what the label's elements are; a branch read of the graph's ({@code *g:/?typeq}), or
      * a wildcard label's, infers every label, so the read returns each one's type. V and E are no labels but every vertex
      * and every edge, so their type is the union of the types of the labels their elements carry (Marko, 2026-12-06),
      * each declared or inferred as {@code *g:V} returns it, declared at their {@code ?typeq} before a read reaches it
      * (declareElements) and returned expanded, in the form a label's {@code ?typeq} declares ({@code {2}T{*}}).
      */
     @Override
     public Obj read(final fURI vid) {
         return ScopedValue.where(TIDS, new Tids(this, new HashMap<>())).call(() -> {
             if (vid.hasQ(QCollection.TYPEQ)) {
                 // A ?TYPEQ READ IS TYPEQ'S, THE SPACE ONLY DECLARES (Marko, 2026-12-24: "Don't roll your own typeQ
                 // implementation"): typeq returns what holds at the address, read up the address's path to its nearest
                 // declaration, so before the read the space declares what that path reaches: a collection's type below
                 // it at any depth (discovery is lazy, SchemaSpace.Helper), V's and E's as the union of their labels'
                 // types (declareElements), and on a branch read of the graph's or a wildcard collection's, every one
                 final fURI rel = this.relative(Space.Helper.routeFromSpace(vid.qLess(), this.routes()));
                 final String collection = 0 == rel.segmentLength() ? "" : rel.head(1).name();
                 if (0 == rel.segmentLength() ? vid.qLess().isBranch() : rel.head(1).hasPattern()) {
                     SchemaSpace.Helper.types(this).forEach(type -> {
                     });
                     this.declareElements("V");
                     this.declareElements("E");
                 } else if ("V".equals(collection) || "E".equals(collection))
                     this.declareElements(collection);
                 else if (0 < rel.segmentLength())
                     SchemaSpace.Helper.type(this, collection);
             } else if (!vid.hasQ() && !vid.isBranch()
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
                 graph.put(uri("E"), auto_(instLambda(ALL.maybe(), REC_TID.maybeSome(), (_, _) -> this.edges())).tryToInst());
                 return rec(graph, grphInstSet.PGRPH_TID, null);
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
                     if ("V".equals(collection) || "E".equals(collection)
                             || (!KV_STORE.equals(collection) && (this.isVertexLabel(collection) || this.isEdgeLabel(collection))))
                         return super.read(vid.extend("+"));
                     if (!KV_STORE.equals(collection) && null != SchemaSpace.Helper.declared(this, collection))
                         return noobj();
                 }
             }
             return super.read(vid);
         });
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
                         && (CommonUtil.isInt(property.entry()) || this.isEdgeCollection(property.collection()))
                         && !DIRECTIONS.contains(property.field().toUpperCase())) {
                     this.writeStructured(rel, obj);
                     return noobj();
                 }
                 this.read(pattern).stream().forEach(e -> {
                     LOG.debug("deleting element %s", e.vid());
                     if (e instanceof VertexRec vertexToDrop) {
                         this.sjvm.V(vertexToDrop.element().id()).drop().hasNext();
                     } else if (e instanceof EdgeRec edgeToDrop) {
                         this.sjvm.E(edgeToDrop.element().id()).drop().hasNext();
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
         return this.isVertexLabel(c) || this.isEdgeLabel(c);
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
         // segment threw "Index 0 out of bounds for length 0" out of every root read and every walk over one
         // (<t:> >>, the walk's held(address) at the root), so an empty routed path reads as the bare root.
         return routed.segments().isEmpty() || (!prefix.segments().isEmpty() && routed.hasPrefix(prefix))
                 ? DataPath.of(routed)
                 : DataPath.withoutDB(routed);
     }

     /**
      * THE ELEMENTS A COLLECTION NAMES, as the read lists them (2026-11-25): V's vertices, E's edges, and a label's own
      * vertices, else its edges. Every pushdown plan over a collection starts here: skip, limit and their pair took E()
      * for every collection but V, sum, order and dedup read every vertex, and where refused all but V. A collection the
      * space reads flat ({@link #readsFlat}) names no elements, and the plans decline it.
      */
     public GraphTraversal<? extends Element, ? extends Element> elements(final String collection) {
         return switch (collection) {
             case "V" -> this.sjvm.V();
             case "E" -> this.sjvm.E();
             default -> this.isVertexLabel(collection) ? this.sjvm.V().hasLabel(collection) : this.sjvm.E().hasLabel(collection);
         };
     }

     /** A collection read keeps the native element and its owning graph for subsequent traversal steps. */
     public ElementRec<?> elementRec(final Element element) {
         return element instanceof Vertex vertex ? new VertexRec(vertex, this) : new EdgeRec((Edge) element, this);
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
                 else if (val.isPoly())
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
         final boolean edge = this.isEdgeCollection(dp.collection());
         // A rec at a non-integer entry is no vertex id: park it in the flat namespace so the >> spine walk can still
         // descend into it. An edge entry is looked up as the graph spells its edge ids (isId; JanusGraph's are relation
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
         if (dp.hasField() && null == existing)
             throw MTronException.of("no vertex is at %s/%s to hold %s", dp.collection(), dp.entry(), relativePath);
         final Map<Obj, Obj> properties = new LinkedHashMap<>();
         if (dp.hasField())
             new ElementMap<>(existing).forEach((key, value) -> properties.put(uri(key.uriValue().name()), value));
         final Obj written = dp.hasField()
                 ? rec(properties).at(uri(dp.hasExtension() ? f(dp.field()).extend(dp.extension()) : f(dp.field())), obj)
                 : obj;
         if (!written.isRec())
             throw MTronException.of("a graph element requires a Rec; cannot promote %s", written.type());
         // an element keeps its label; a new vertex takes its collection's, else the rec's LABEL, else its type's name
         final String label = null != existing ? existing.label()
                 : !"V".equals(dp.collection()) ? dp.collection()
                 : written.asRec().jvm().containsKey(grphInstSet.LABEL) ? written.asRec().jvm().get(grphInstSet.LABEL).uriValue().toString()
                 : written.tid().name();
         // A REC WRITTEN AT AN ELEMENT IS ITS PROPERTIES (Marko, 2026-12-02: V/1 -> rec overwrites all properties and adds
         // the rec's): the element's properties are the rec's, a vertex's edges kept, as a write replaces what its address
         // holds. A vertex not there is created at the address's id, so it reads back where it was written; the graph's
         // own id is asked for at V/_?incrq (grphIncrQ). A graph that mints its own ids (a remote one) mints one here too,
         // as it always has. What the label's type is asked to hold is the rec
         final Map<Obj, Obj> record = new LinkedHashMap<>();
         written.asRec().jvm().forEach((key, value) -> {
             if (!key.equals(grphInstSet.LABEL) && !value.isNoObj() && !value.isNone() && !value.isAuto())
                 record.put(key, value);
         });
         SchemaSpace.Helper.admit(this, label, rec(record));
         // every property is named and converted before the element is touched, a poly under its mtron: key as
         // ElementMap keeps one, so a key no property is named by is refused with the element as it was
         final Map<String, Object> stored = new LinkedHashMap<>();
         record.forEach((key, value) -> {
             if (!key.isUri())
                 throw MTronException.of("an element property is named by a uri, not %s: %s", key, relativePath);
             stored.put((value.isPoly() ? key.uriValue().scheme("mtron") : key.uriValue()).toString(), ObjTP3Serializer.tp3Value(value));
         });
         try {
             // Promote parked flat entries before the first vertex of a new label.
             if (null == existing && !this.isVertexLabel(label))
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
