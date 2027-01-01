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

import org.apache.tinkerpop.gremlin.structure.Graph;
import org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.AnalQTest;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.SpaceSweeper;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.db.tble.tbleSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Test suite for {@link studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace}
 * against an embedded TinkerGraph.
 * <p>
 * Extends {@link AbstractGrphSpaceTest} which contains all shared test logic.
 * This class provides TinkerGraph-specific lifecycle (no container needed)
 * and re-enables ID-based traversal/mutation tests that require known
 * vertex/edge IDs (1–6), which are available with TinkerGraph's
 * deterministic ID assignment but not with remote JanusGraph.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
@SkipRegexTest({
        // a graph keeps values on its vertices and edges: /g/ints and /g/rec are neither, so the typed lst and the rec
        // written there are not kept, and each update answers [] with nothing typed to fail
        @SkipRegexTest.Skip(method = "testAFailedUpdateAnswersItsFail"),
        // a graph infers no type from its elements (Marko, 2026-12-26: "In no universe is it okay to do a linear scan of the
        // database to derive types"): the contract's inferred and widened collections are the stores' that still infer,
        // and a graph keeps the rows of declared ones
        @SkipRegexTest.Skip(method = "testSchemaInference",
                params = {"^(kennel|aviary|stable|burrow|hive|apiary|roost|warren|coop)$"}),
        @SkipRegexTest.Skip(method = "testABranchTypeqReadListsEveryCollectionsType|testACollectionIsTypedWhereItsRoutesPutIt"),
        // V AND E TYPE CHECK NO WRITE FOR NOW (Marko, 2026-12-26: "For now, no. When <{person,software}>::T is supported,
        // yes"): a plain write at V that breaks its element's label type (marko without a name) was refused only by
        // grphSpace.admit, which is gone; an update there is still refused by its construction (testVertexUpdate)
        @SkipRegexTest.Skip(method = "testARefusedWriteLeavesTheVertex", params = {"^/g/V/1 -> \\[age=>30\\]$"}),
        // the space is mounted at /sys/space/test_<n>, outside ::mem/space, so memory indexes it under its whole vid and
        // no address reaches its analyzer: a row reading $space/analyzer has nothing to read (2026-12-24)
        @SkipRegexTest.Skip(method = "testAnalQ(Analysis|Readings|Requests|Declaration)", params = {"\\$space"})
})
public class TinkerGrphSpaceTest extends AbstractGrphSpaceTest implements AnalQTest, SweepTest {

    /**
     * a vertex of the modern graph: a path below it is a property
     */
    @Override
    public fURI analQBaseURI() {
        return f("/g/V/1");
    }

    public TinkerGrphSpaceTest() {
        super(f("/g"));
    }

    @Override
    public fURI sweepBase() {
        return f("/g/V");
    }

    /**
     * a vertex is a rec of properties, so a rel, a bag, a lst or a mono written at /g/V/&lt;id&gt; is refused; of the rec's
     * cells, only its # listing differs, naming # keys (open, 2026-12-02)
     */
    @Override
    public boolean conforms() {
        return false;
    }

    @BeforeAll
    public static void setupTinker() {
        setupConfigs();
        createRewriteTestSpace();
    }

    private static void setupConfigs() {
        // ── per-test space config (pattern /g/#) — no HOST/CONFIG → TinkerGraph fallback ──
        perTestConfigRec = rec(
                uri(PATTERN), uri("/g/#"),
                uri(QPROC), lst(QCollection.incrQ()),
                uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                // the hot and cold labels' edges are kept in other spaces (testDistributedEdges)
                uri(ROUTE),
                rec(
                        uri("/g/V"), uri("V"),
                        uri("/g/E"), uri("E"),
                        uri("/g/hot"), uri("/te/hot"),
                        uri("/g/cold"), uri("/te/cold")));

        // ── rewrite test space config (pattern /grt/#) ──
        rewriteTestConfigRec = rec(
                uri(PATTERN), uri("/grt/#"),
                uri(QPROC), lst(QCollection.incrQ()),
                uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                uri(ROUTE),
                rec(
                        uri("/grt/V"), uri("V"),
                        uri("/grt/E"), uri("E")));
    }

    // ========================================================================
    //  TinkerGraph-specific tests — require known vertex/edge IDs (1–6)
    // ========================================================================

    @Test
    public void testIncidenceUsesOwningGraph() {
        final grphSpace modern = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final grphSpace other = grphSpace.of(rec(uri(PATTERN), uri("t:#"), uri(ROUTE), rec(uri("t:"), uri(""))),
                f("/sys/space/grph/other"));
        try {
            final var vertex = other.sjvm().addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 1)
                    .property("name", "marko").property("age", 29).next();
            final Obj first = ObjTP3Serializer.single().read(modern.sjvm().V(1).next());
            final Obj second = ObjTP3Serializer.single().read(vertex);
            assertEquals(f("/g/V/1"), first.vid());
            assertEquals(f("t:V/1"), second.vid());
            checkEquality(LOG, jnt(3), ObjmtronSerializer.eval("*/g/V/1.outE().count()"), true);
            checkEquality(LOG, jnt(0), ObjmtronSerializer.eval("*t:V/1.outE().count()"), true);
        } finally {
            Machine.current().memory().removeSpace(other.vid());
        }
    }

    /**
     * A GRAPH THAT NAMES NO SCHEMA DECLARES NO TYPE (Marko, 2026-12-26: "The user creates a schema"): a write through it
     * adds its element, which reads back with its label, and declares neither its label's type nor V's or E's.
     */
    @Test
    public void testAGraphThatNamesNoSchemaDeclaresNoType() {
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("tl:#"), uri(ROUTE), rec(uri("tl:"), uri(""))),
                f("/sys/space/grph/unschemed"));
        try {
            Machine.write(f("tl:marmot/1"), rec(uri("name"), str("fizz")));
            Machine.write(f("tl:marmot/2"), rec(uri("name"), str("kit")));
            checkCodeParseApply(LOG, "*tl:marmot>>name", "{'fizz','kit'}");
            for (final String key : List.of("marmot", "V", "E"))
                checkEquality(LOG, noobj(),
                        QCollection.held(graph, SchemaSpace.Helper.address(graph, key).addQ(QCollection.TYPEQ)), true);
        } finally {
            Machine.current().memory().removeSpace(graph.vid());
            graph.close();
        }
    }

    /**
     * A LABEL ROUTED AWAY BELOW A ROOT ROUTE (Marko, 2026-12-30: "route => [grph => rdbms]"), as grph.adoc reads its
     * distributed edges. Its graph is mounted at {@code g:#} with {@code g: => <>} and routes its hot label's address
     * {@code g:hot} to {@code /te/hot}, so {@code *g:V/1.outE(hot)} reads {@code g:V/1/OUT/hot}, which the space's own
     * traversal reads in the hot store below the vertex's id, and a traversal below a vertex's record goes there too
     * ({@code >>OUT/hot/a/item}). The edges are the vertex's out-edges, so IN reads none, and a label the graph keeps
     * reads the graph's. The routed label's address is read and written in the hot store: a read returns each value
     * once ({@code *g:hot/1/+} was each value {2}), an open span below it too, and an edge written there is one more of
     * the vertex's. A label that only begins as hot does is the graph's, a route to no mounted space reads nothing, and
     * a frame pushed below the graph's mount still reads the hot edges in their store (a compile there asks every
     * level's graphs whether a label is routed away). The writes are the page's.
     */
    @Test
    public void testAnExternalLabelBelowARootRoute() {
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("g:#"), uri(ROUTE), rec(uri("g:"), uri(""),
                uri("g:hot"), uri("/te/hot"), uri("g:warm"), uri("/te/warm"))), f("/sys/space/grph/rooted"));
        final memSpace hot = memSpace.of(f("/te/hot/#"), f("/sys/space/dist/rooted_hot_" + System.nanoTime()));
        try {
            GraphLoader.get(GraphLoader.MODERN).accept(graph);
            ObjmtronSerializer.parse("/te/hot/1/a -> [item=>'laptop',total=>1200.0,owner=>!*g:V/2]").apply();
            ObjmtronSerializer.parse("/te/hot/1/b -> [item=>'mouse',total=>25.0]").apply();
            for (final String row : new String[]{
                    "*g:V/1/OUT/hot/+.count()             % 2",
                    "*g:V/1/OUT/hot/a/item                % 'laptop'",
                    "*g:V/1>>OUT/hot/a/item               % 'laptop'",
                    "*g:V/1>>OUT/hot/#.count()            % 2",
                    "*g:V/1>>IN/hot.count()               % 0",
                    "*g:V/1.outE(hot).count()             % 2",
                    "*g:V/1.outE(hot/a)>>item             % 'laptop'",
                    "*g:V/1.outE(hot/a)>>owner>>name      % 'vadas'",
                    "*g:hot/1/a/item                      % 'laptop'",
                    "*g:hot/1/+.count()                   % 2",
                    "*g:hot/+{*}/item.count()             % 2",
                    "*g:hot/1/+{*}/total.sum()            % 1225.0",
                    "*g:V/1.inE(hot).count()              % 0",
                    "*g:V/1.outE(knows).count()           % 2",
                    "*g:V/1.outE(hotter).count()          % 0",
                    "*g:V/1.outE(warm).count()            % 0",
                    "*g:warm/1/+.count()                  % 0",
                    "g:warm/1/a -> [item=>'lamp']         % [item=>'lamp']",
                    "*g:V/1/OUT/warm/a/item               % 'lamp'",
                    "g:hot/1/c -> [item=>'pen']           % [item=>'pen']",
                    "*/te/hot/1/c/item                    % 'pen'",
                    "*g:V/1.outE(hot).count()             % 3",
            }) {
                final String[] parts = row.split("%");
                AbstractMetatronTest.checkCodeParseApply(LOG, parts[0].trim(), parts[1].trim());
            }
            // a frame pushed below the graph's mount lists only its own spaces: its compile asks every level's graphs
            final Machine frame = Machine.current().push(f("~::routed::"));
            try {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*g:V/+.?[name=>'marko'].outE(hot).count()", "3");
            } finally {
                frame.pop();
            }
        } finally {
            ObjmtronSerializer.parse("/te/warm/1/a -> noobj").apply();
            Machine.current().memory().removeSpace(graph.vid());
            Machine.current().memory().removeSpace(f(hot.vid().toString()));
        }
    }

    /**
     * A LABEL ROUTED TO A TABLE (Marko, 2026-12-30: "route => [grph => rdbms]"), an edge table the graph keeps in a
     * relational database ("We can create an edge table, as that doesn't mutate the sql databases' native encoding"):
     * the graph routes {@code g:consulted} to the table {@code acme:consulted}, so a vertex's consulted edges are the row
     * keyed by its id, and the row's {@code !*} cell, the table's foreign key, carries the traversal on into the
     * customers table and from there back into the graph. The label's address is the table's: a row written there is a
     * vertex's consulted edges, and the label's rows are listed once each. No edge of the graph is read for the label,
     * so addE of it is refused.
     */
    @Test
    public void testALabelRoutedToATableTraversesItsForeignKeys() {
        new java.io.File("target/test-label-route.db").delete();
        final tbleSpace acme = tbleSpace.of(rec(uri(PATTERN), uri("acme:#"), uri(HOST), uri("sqlite:target/test-label-route.db"),
                uri(DRIVER), uri("org.sqlite.JDBC"), uri(ROUTE), rec(uri("acme:"), uri(""))).jvm(), f("/sys/space/tble/routed_acme"));
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("g:#"),
                uri(ROUTE), rec(uri("g:"), uri(""), uri("g:consulted"), uri("acme:consulted"))), f("/sys/space/grph/consulting"));
        try {
            GraphLoader.get(GraphLoader.MODERN).accept(graph);
            ObjmtronSerializer.parse("acme:customers/357 -> [name=>'Odds & Ends Antiques',contact_first=>'dr.',"
                    + "contact_last=>'stynx',city=>'santa fe',state=>NM,appraiser=>!*g:V/6]").apply();
            ObjmtronSerializer.parse("acme:consulted/4 -> [customer=>!*acme:customers/357,since=>2024,rate=>120.0]").apply();
            for (final String row : new String[]{
                    "*g:V/4/OUT/consulted/customer/name                        % 'Odds & Ends Antiques'",
                    "*g:V/4/OUT/consulted/rate                                 % 120.0",
                    "*g:V/1/OUT/knows/IN/OUT/consulted/customer/contact_last   % 'stynx'",
                    "*g:V/1.out(knows).outE(consulted/customer)>>contact_last  % 'stynx'",
                    "*g:V/4/OUT/consulted/customer/appraiser/name              % 'peter'",
                    "*g:V/4.inE(consulted).count()                             % 0",
                    "g:consulted/2 -> [customer=>!*acme:customers/357,rate=>95.0] % [customer=>!*acme:customers/357,rate=>95.0]",
                    "*acme:consulted/2/rate                                    % 95.0",
                    "*g:V/1/OUT/knows/IN/OUT/consulted/rate.sum()              % 215.0",
                    "*g:consulted/+.count()                                    % 2",
            }) {
                final String[] parts = row.split("%");
                AbstractMetatronTest.checkCodeParseApply(LOG, parts[0].trim(), parts[1].trim());
            }
            AbstractMetatronTest.checkCodeRefusal(LOG, "<g:V/4>.addE(consulted,<g:V/2>)", "acme:consulted");
        } finally {
            Machine.current().memory().removeSpace(graph.vid());
            Machine.current().memory().removeSpace(acme.vid());
            acme.close();
        }
    }

    /** the types {@code collection}'s ?typeq declares it the union of, by vid */
    private static List<fURI> declaredMembers(final grphSpace graph, final String collection) {
        return QCollection.held(graph, SchemaSpace.Helper.address(graph, collection)).stream()
                .flatMap(term -> Type.Helper.unit(term).asType().getUnionPredicate().stream())
                .map(Type::vid)
                .toList();
    }

    /**
     * AN EMPTY GRAPH KEEPS ITS SCHEMA'S KINDS (Marko, 2026-12-26): V and E hold the labels the schema states as theirs,
     * whatever the store holds, a ?typeq read of V declaring nothing, and a compile that asks a label's kind reads the
     * schema and is kept for its text. A label the schema states and the store holds is one member.
     */
    @Test
    void testAnEmptyGraphKeepsItsSchemasKinds() {
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("k:#"),
                uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                uri(ROUTE), rec(uri("k:"), uri(""))), f("/sys/space/grph/kinds"));
        try {
            Machine.read(f("k:V").addQ(QCollection.TYPEQ));
            assertEquals(List.of(MODERN_SCHEMA.extend("person/prop"), MODERN_SCHEMA.extend("software/prop")), declaredMembers(graph, "V"),
                         "V holds the schema's vertex labels' records with no vertex stored");
            final ProcessCompiler process = Machine.current().compiler().process();
            for (final String count : List.of("*k:person/+.count()", "*k:knows/+.count()")) {
                process.apply(str(count));
                assertSame(process.apply(str(count)), process.apply(str(count)),
                           count + " asks the schema, so it is compiled once");
            }
            // a schema's label is a collection of elements from the mount on: a write at an element of it is the element
            ObjmtronSerializer.parse("k:person/1 -> [name=>'kit',age=>3]").apply();
            checkCodeParseApply(LOG, "*k:person/+.count()", "1");
            Machine.read(f("k:V").addQ(QCollection.TYPEQ));
            assertEquals(List.of(MODERN_SCHEMA.extend("person/prop"), MODERN_SCHEMA.extend("software/prop")), declaredMembers(graph, "V"),
                         "V lists person's records once, as the schema states them and as the store holds them");
            // a traversal reads V, the collection, as the types its records are, the terms of the schema's V/prop
            final List<fURI> listed = new ArrayList<>();
            graph.directReader().apply(f("k:V")).forEachRemaining(idobj -> listed.add(idobj.obj().vid()));
            assertEquals(List.of(MODERN_SCHEMA.extend("person/prop"), MODERN_SCHEMA.extend("software/prop")), listed,
                         "a traversal reads V as its records' types");
        } finally {
            Machine.current().memory().removeSpace(graph.vid());
            graph.close();
        }
    }

    /**
     * A LABEL THE SCHEMA NAMES NO KIND OF IS READ AS BOTH KINDS, whatever type it is declared (review, 2026-12-26): a
     * vertex label and an edge label declared with one type each count their own elements, as labels share types and a
     * type names no label's kind, and a pushdown plan counts both kinds of it in one traversal.
     */
    @Test
    void testALabelTheSchemaNamesNoKindOfIsReadAsBothKinds() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        gs.sjvm().addV("weasel").as("w").addE("envies").from("w").to("w").iterate();
        try {
            ObjmtronSerializer.parse("/g/weasel?typeq -> {2}rec{*}::T").apply();
            ObjmtronSerializer.parse("/g/envies?typeq -> {2}rec{*}::T").apply();
            checkCodeParseApply(LOG, "*/g/envies.count()", "1");
            checkCodeParseApply(LOG, "*/g/weasel.count()", "1");
        } finally {
            gs.sjvm().V().hasLabel("weasel").drop().iterate();
            ObjmtronSerializer.parse("/g/weasel?typeq -> noobj").apply();
            ObjmtronSerializer.parse("/g/envies?typeq -> noobj").apply();
        }
    }

    /**
     * A LABEL IS THE SCHEMA'S TO NAME (Marko, 2026-12-26: a label's kind is type information, the schema's): a type is a
     * vertex's record type, and names the label above it, only where it is a term of the schema's V/prop, so in a graph
     * that names no schema a vertex written as a rec whose type ends in prop is labeled by that type's own name.
     */
    @Test
    void testAGraphThatNamesNoSchemaReadsNoLabelIntoAType() {
        assertFalse(ObjmtronSerializer.parse("rec::T@/nolabel/item/prop").apply().isFail());
        final grphSpace bare = grphSpace.of(rec(uri(PATTERN), uri("nl:#"), uri(ROUTE), rec(uri("nl:"), uri(""))),
                f("/sys/space/grph/nolabel"));
        try {
            assertFalse(ObjmtronSerializer.parse("nl:V/7 -> /nolabel/item/prop::[n=>1]").apply().isFail());
            checkCodeParseApply(LOG, "*nl:V/7.gremlin('label()')", "\"prop\"");
        } finally {
            Machine.current().memory().removeSpace(bare.vid());
            bare.close();
        }
    }

    /**
     * A SCHEMA THAT STATES V STATES ITS RECORDS AT V/prop (Marko, 2026-12-27: "person::g:V/1 /
     * person/prop::[name=>'marko',age=>29]"): a vertex reads as its properties, so V's records are the schema's V/prop. A
     * schema that states V and no V/prop, as one written before a vertex read as its properties did (V the union of its
     * labels' rec types), names no type for V's records, and a graph that names it is refused when it mounts.
     */
    @Test
    void testASchemaThatStatesVStatesItsRecordsAtVProp() {
        final memSpace legacy = memSpace.of(f("/tp3/legacy/#"), f("/sys/space/tp3/legacy"));
        try {
            Machine.write(f("/tp3/legacy/person"), ObjmtronSerializer.parse("rec::T[?[name=>str::T]]@/tp3/legacy/person"));
            Machine.write(f("/tp3/legacy/V"), ObjmtronSerializer.parse("#::T[union(/tp3/legacy/person::T)]@/tp3/legacy/V"));
            final MTronException refused = assertThrows(MTronException.class, () -> grphSpace.of(rec(uri(PATTERN), uri("lg:#"),
                    uri(SCHEMA), rec(uri(LOCATION), uri("/tp3/legacy")),
                    uri(ROUTE), rec(uri("lg:"), uri(""))), f("/sys/space/grph/legacy")));
            assertTrue(refused.getMessage().contains("/tp3/legacy/V/prop"), refused::getMessage);
        } finally {
            Machine.current().memory().removeSpace(f(legacy.vid().toString()));
        }
    }

    /**
     * A WRITE OF A LABEL A SCHEMA OF THE GRAPH'S OWN HAS NO TYPE FOR (Marko, 2027-01-01: "auto_def would be add new type
     * on first write. if false, than an exception occurs"). With {@code schema => [location => /tp3/adef, auto_def =>
     * true]} an edge's first write defines its label, a relation from its tail's label type to its head's, a term of the
     * schema's E (held a branched sum, given the longer name), its properties a term of E/prop (held a union, one term
     * more); a vertex's first write its label, a refinement of V whose records are typed by the write's fields, each
     * optional, or a rec for none, a term of V/prop; E's description at its ?typeq is declared again. A label that names
     * a sum of the schema (V) defines nothing. With {@code auto_def => false} each write, by addE, at a label and by
     * ?incrq, is a type error against the schema, the graph and the schema as they were, and a label the schema declares
     * is written as ever.
     */
    @ParameterizedTest
    @CsvSource(value = {"true", "false"}, delimiter = '%')
    void testAWriteOfALabelASchemaOfItsOwnLacks(final boolean autoDef) {
        final memSpace adef = memSpace.of(f("/tp3/adef/#"), f("/sys/space/tp3/adef"));
        try {
            for (final String declaration : List.of(
                    "uri::T@/tp3/adef/V",
                    "/tp3/adef/V::T@/tp3/adef/person",
                    "rec::T[?[name=>str::T,age=>int::T]]@/tp3/adef/person/prop",
                    "/tp3/adef/V::T@/tp3/adef/software",
                    "rec::T[?[name=>str::T,lang=>str::T]]@/tp3/adef/software/prop",
                    "</tp3/adef/{person,software}/prop>::T@/tp3/adef/V/prop",
                    "rel[/tp3/adef/person,/tp3/adef/person]::T@/tp3/adef/knows",
                    "rel[/tp3/adef/person,/tp3/adef/software]::T@/tp3/adef/created",
                    "</tp3/adef/{knows,created}>::T@/tp3/adef/E",
                    "rec::T[?[weight=>real::T]]@/tp3/adef/knows/prop",
                    "#::T[union(/tp3/adef/knows/prop::T)]@/tp3/adef/E/prop")) {
                final Obj type = ObjmtronSerializer.parse(declaration);
                Machine.write(type.vid(), type);
            }
            final Rec loaded = rec(uri(grphSpace.DATASET), uri(GraphLoader.MODERN), uri(Graph.GRAPH), uri(TinkerGraph.class.getName()));
            final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("ad:#"), uri(CONFIG), loaded,
                    uri(QPROC), lst(QCollection.incrQ()),
                    uri(SCHEMA), rec(uri(LOCATION), uri("/tp3/adef"), uri(AUTO_DEF), bool(autoDef)),
                    uri(ROUTE), rec(uri("ad:"), uri(""))), f("/sys/space/grph/adef"));
            try {
                final long edges = graph.sjvm().E().count().next();
                final long vertices = graph.sjvm().V().count().next();
                if (autoDef) {
                    checkCodeParseApply(LOG, "@<ad:V/1>.addE(consulted,<ad:V/2>).count()", "1");
                    assertEquals("/m/rel[/tp3/adef/person,/tp3/adef/person]",
                            Machine.read(f("/tp3/adef/consulted")).tid().toString(), "consulted is a relation from a person to a person");
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/consulted"), f("/tp3/adef/E")), "consulted is one of E's");
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/knows"), f("/tp3/adef/E")), "E keeps its terms");
                    assertTrue(QCollection.held(graph, SchemaSpace.Helper.address(graph, "E").addQ(QCollection.TYPEQ)).asType()
                                    .getUnionPredicate().stream().anyMatch(term -> f("/tp3/adef/consulted").equals(term.vid())),
                            "E's description is declared again with consulted");
                    checkCodeParseApply(LOG, "@<ad:V/1>.addE(mentors,<ad:V/2>,[since=>2020]).count()", "1");
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/mentors/prop"), f("/tp3/adef/E/prop")), "mentors' properties are E/prop's");
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/knows/prop"), f("/tp3/adef/E/prop")), "E/prop keeps its terms");
                    assertEquals(edges + 2, graph.sjvm().E().count().next().longValue());
                    checkCodeParseApply(LOG, "ad:critter/9 -> [name=>'bo']", "[name=>'bo']");
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/critter/prop"), f("/tp3/adef/V/prop")), "critter's records are V's");
                    // a field the first vertex held is typed and optional
                    checkCodeParseApply(LOG, "{[legs=>4],[name=>'kit'],[name=>3]}.isa(/tp3/adef/critter/prop::T).count()", "2");
                    checkCodeParseApply(LOG, "*<ad:critter/9/name>", "'bo'");
                    checkEquality(LOG, ObjmtronSerializer.parse("[LABEL=>blob]"),
                            ObjmtronSerializer.parse("ad:V/_?incrq -> [LABEL=>blob]").apply().vid(null), true);
                    assertEquals(REC_TID, Machine.read(f("/tp3/adef/blob/prop")).tid(), "a vertex of no fields types blob's records as a rec");
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/blob/prop"), f("/tp3/adef/V/prop")), "blob's records are V's");
                    checkEquality(LOG, ObjmtronSerializer.parse("[LABEL=>V,name=>'x']"),
                            ObjmtronSerializer.parse("ad:V/_?incrq -> [LABEL=>V,name=>'x']").apply().vid(null), true);
                    assertTrue(InstSet.Helper.isMember(f("/tp3/adef/person/prop"), f("/tp3/adef/V/prop")), "a vertex labeled V defines nothing");
                    checkCodeParseApply(LOG, "*<ad:V/1>.outE(consulted).count()", "1");
                } else {
                    for (final String write : List.of(
                            "@<ad:V/1>.addE(consulted,<ad:V/2>)",
                            "ad:critter/9 -> [name=>'bo']",
                            "ad:V/_?incrq -> [LABEL=>critter,name=>'bo']",
                            "ad:E/_?incrq -> consulted::(ad:V/1=>ad:V/2)"))
                        checkCodeRefusal(LOG, write, "is no type of the schema /tp3/adef");
                    checkCodeParseApply(LOG, "*<ad:critter/9>", "noobj");
                    assertFalse(Machine.read(f("/tp3/adef/consulted")).isType(), "the schema is as it was");
                    assertFalse(Machine.read(f("/tp3/adef/critter")).isType(), "the schema is as it was");
                    assertEquals(edges, graph.sjvm().E().count().next().longValue(), "the graph's edges are as they were");
                    assertEquals(vertices, graph.sjvm().V().count().next().longValue(), "the graph's vertices are as they were");
                    checkCodeParseApply(LOG, "@<ad:V/1>.addE(knows,<ad:V/2>).count()", "1");
                }
            } finally {
                Machine.current().memory().removeSpace(graph.vid());
                graph.close();
            }
        } finally {
            Machine.current().memory().removeSpace(f(adef.vid().toString()));
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"true", "false"}, delimiter = '%')
    void testGraphLabelDeclarations(final boolean configured) {
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("g:#"),
                uri(QPROC), configured ? lst(QCollection.decQ()) : lst(),
                uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                uri(ROUTE), rec(uri("g:"), uri(""))), f("/sys/space/grph/declarations"));
        try {
            checkGraphLabelDeclarations(f("g:"));
            // THE SCHEMA FIELD IS THE GRAPH'S SCHEMA (Marko, 2026-12-24): a route at or below h:schema that sends it
            // elsewhere is refused, and so is a relative schema, which names no place
            assertTrue(assertThrows(MTronException.class, () -> grphSpace.of(rec(uri(PATTERN), uri("h:#"),
                    uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                    uri(ROUTE), rec(uri("h:"), uri(""), uri("h:schema"), uri("/elsewhere"))), f("/sys/space/grph/elsewhere")))
                    .getMessage().contains("h:schema"));
            assertTrue(assertThrows(MTronException.class, () -> grphSpace.of(rec(uri(PATTERN), uri("h:#"),
                    uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                    uri(ROUTE), rec(uri("h:"), uri(""), uri("h:schema/+"), uri("/elsewhere/+"))), f("/sys/space/grph/elsewhere")))
                    .getMessage().contains("h:schema/+"));
            assertTrue(assertThrows(MTronException.class, () -> grphSpace.of(rec(uri(PATTERN), uri("h:#"),
                    uri(SCHEMA), rec(uri(LOCATION), uri("modern")),
                    uri(ROUTE), rec(uri("h:"), uri(""))), f("/sys/space/grph/elsewhere")))
                    .getMessage().contains("relative"));
            // a schema inside the graph's own pattern is read there once: /kl/schema/person is /kl/types/person, which
            // is no schema read again (it recursed when the read matched the schema, not the route's key)
            final grphSpace kl = grphSpace.of(rec(uri(PATTERN), uri("/kl/#"), uri(SCHEMA), rec(uri(LOCATION), uri("/kl/types"))),
                    f("/sys/space/grph/kl"));
            try {
                assertTrue(Machine.read(f("/kl/schema/person")).isNoObj());
            } finally {
                Machine.current().memory().removeSpace(kl.vid());
                kl.close();
            }
            // A SCHEMA'S LABELS ARE DECLARED WHEN THE GRAPH MOUNTS, AND NO ELEMENT IS READ (Marko, 2026-12-25: "imagine
            // a billion edge janusgraph"; 2026-12-26: a declaration reads no data): a graph whose data breaks its schema
            // mounts with each label declared as the schema holds it, at the key it is held under, and so does a graph
            // that lists a typeq of its own
            final Rec loaded = rec(uri(grphSpace.DATASET), uri(GraphLoader.MODERN), uri(Graph.GRAPH), uri(TinkerGraph.class.getName()));
            if (configured) {
                final AtomicInteger reads = new AtomicInteger();
                final QProc observer = QProc.Helper.build(f("/test/mount_read"), f("mount_read"))
                        .qlessRead((vid, obj) -> {
                            reads.incrementAndGet();
                            return noobj();
                        })
                        .create();
                final grphSpace listed = grphSpace.of(rec(uri(PATTERN), uri("v:#"), uri(CONFIG), loaded,
                        uri(QPROC), lst(QCollection.typeQ(), observer),
                        uri(SCHEMA), rec(uri(LOCATION), uri(MODERN_SCHEMA)),
                        uri(ROUTE), rec(uri("v:"), uri(""))), f("/sys/space/grph/listed"));
                try {
                    checkEquality(LOG, jnt(0), jnt(reads.get()), true);
                    checkEquality(LOG, SchemaSpace.Helper.records(Machine.read(MODERN_SCHEMA.extend("person/prop")).asType()),
                            QCollection.held(listed, SchemaSpace.Helper.address(listed, "person")), true);
                } finally {
                    Machine.current().memory().removeSpace(listed.vid());
                    listed.close();
                }
            } else {
                // modern's persons have str names, which this person breaks, and human holds the same type under a key
                // other than its name
                final memSpace strict = memSpace.of(f("/tp3/strict/#"), f("/sys/space/tp3/strict"));
                try {
                    final Obj person = ObjmtronSerializer.parse("rec::T[?[name=>int::T]]@/tp3/strict/person");
                    Machine.write(f("/tp3/strict/person"), person);
                    Machine.write(f("/tp3/strict/human"), person);
                    final grphSpace broken = grphSpace.of(rec(uri(PATTERN), uri("s:#"), uri(CONFIG), loaded,
                            uri(SCHEMA), rec(uri(LOCATION), uri("/tp3/strict")),
                            uri(ROUTE), rec(uri("s:"), uri(""))), f("/sys/space/grph/strict"));
                    try {
                        for (final String label : List.of("person", "human"))
                            checkEquality(LOG, SchemaSpace.Helper.records(person.asType()),
                                    QCollection.held(broken, SchemaSpace.Helper.address(broken, label)), true);
                    } finally {
                        Machine.current().memory().removeSpace(broken.vid());
                        broken.close();
                    }
                } finally {
                    Machine.current().memory().removeSpace(f(strict.vid().toString()));
                }
            }
        } finally {
            Machine.current().memory().removeSpace(graph.vid());
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "</g/E/7>.addE(created,</g/V/5>)",
            "</g/V/1>.addE(created,</g/V/5/name>)",
            "</g/V/1>.addE(created,{</g/V/5>,</g/V/99999>})",
            "</g/V/1>.addE(created,</grt/V/5>)"
    }, delimiter = '%')
    void testAddEdgeRejectsInvalidEndpoints(final String program) {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final long before = graph.sjvm().E().count().next();
        assertTrue(ObjmtronSerializer.eval(program).isFail());
        assertEquals(before, graph.sjvm().E().count().next().longValue());
    }

    /**
     * A SCHEME SPACE'S ROOT WALKS ITS COLLECTIONS. A graph space mounted at a scheme ({@code t:#}, route
     * {@code t: => <>}) has an EMPTY path at its root: the route strips the scheme, so {@code t:} names no
     * collection. {@code t: >>} must enumerate the V / E collections as the space's PUBLIC addresses
     * ({@code t:V}, {@code t:E}) — it used to throw "Index 0 out of bounds for length 0" out of the routed
     * DataPath's first segment, and (once past that) answer the store's own keys {@code V}, {@code E}.
     */
    @Test
    public void testASchemeRootTraversalsItsCollections() {
        final Rec schemeConfig = rec(
                uri(PATTERN), uri("t:#"),
                uri(QPROC), lst(QCollection.incrQ()),
                uri(ROUTE), rec(uri("t:"), uri("")));
        final grphSpace space = grphSpace.of(schemeConfig, f("/sys/space/grph/scheme_root"));
        try {
            final Object id =
                    space.sjvm().addV("person").property("name", "ada").next().id();
            AbstractMetatronTest.checkCodeEvaluate(LOG, "<t:> >>", "<t:> >>", "{t:V,t:E}");
            AbstractMetatronTest.checkCodeEvaluate(LOG, "<t:V> >>", "<t:V> >>", "t:V/" + id);
            // a graph that names no schema states no V or E, and its root's traversal still reaches its elements
            AbstractMetatronTest.checkCodeParseApply(LOG, "*t:+.count().gt(0)", "true");
        } finally {
            Machine.current().memory().removeSpace(f("/sys/space/grph/scheme_root"));
        }
    }

    /**
     * URI-path traversals using known TinkerGraph vertex IDs.
     * These work because TinkerGraph uses deterministic numeric IDs.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.outE().count()                                                % 3",
                    "*/g/V/1.outE().inV().>>name                                           % {\"lop\",\"vadas\",\"josh\"}",
                    "*/g/V/1.out().>>name                                                 % {\"lop\",\"vadas\",\"josh\"}",
                    // vertex → OUT edges
                    "*/g/V/1/OUT/+.count()                                                % 3",
                    "*/g/V/+.?[name=>'marko'].outE(knows).count()                                            % 2",
                    "*/g/V/1/OUT/created.count()                                          % 1",
                    // vertex → IN edges
                    "*/g/V/2/IN.count()                                                   % 1",
                    "*/g/V/4/IN.count()                                                   % 1",
                    // OUT → IN cascade (vertex → edge → target vertex)
                    "*/g/V/+.?[name=>'marko'].out(created)>>name                                           % \"lop\"",
                    "*/g/V/1/OUT/created/IN/lang                                           % \"java\"",
                    "*/g/V/1/OUT/knows/IN/+.count()                                        % 2",
                    "*/g/V/1/OUT/knows/IN/name                                             % {\"josh\",\"vadas\"}",
                    // edge property access
                    "*/g/V/1/OUT/created/prop/weight                                       % 0.4000",
                    "*/g/V/1/OUT/created/prop/weight.sum?real<=real{*}()                   % 0.4000",
                    // OUT/IN without label filter — all edges → target vertices
                    "*/g/V/1/OUT/IN/+.count()                                               % 3",
                    "*/g/V/1/OUT/IN/name                                                    % {\"lop\",\"vadas\",\"josh\"}",
                    // V and E read every vertex and every edge, as V/+ and E/+ do: their labels' types are at V?typeq,
                    // E?typeq
                    "*/g/V.count()                                                          % */g/V/+.count()",
                    "*/g/E.count()                                                          % */g/E/+.count()",
                    "*/g/V.?[name=>'marko']>>age                                            % 29",
                    "*/g/E/+/prop.?[weight=>0.2]>>weight                                    % 0.2000",
                    // the root's children read without failing
                    "*/g/+.count().gt(0)                                                    % true",
            },
            delimiter = '%')
    public void testBasicTraversals(final String code, final String expected) {
        LOG.warn(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                         .resolve(space));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * TRAVERSAL BY RELATION COMPOSITION — a vertex traversals its labelled adjacency as its address does
     * ({@code >>OUT/knows/IN}), so a label is an arrow whose range is that traversal ({@code (id() => >>OUT/knows/IN)} is
     * out(knows)), a start vertex is its own arrow ({@code v.split((id()=>id()))} is v=>v, g.V(v)), and a traversal is
     * the product: the join propagates through each step while the start stays on the left. A filter is a partial
     * identity, its domain the test and id() its range.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.>>OUT/knows/IN/name                                                                       % {\"vadas\",\"josh\"}",
                    "*/g/V/1.>>OUT/knows.count()                                                                       % 2",
                    "*/g/V/2.>>IN/knows/OUT/name                                                                       % \"marko\"",
                    "*/g/V/1.>>OUT/created/IN/name                                                                     % \"lop\"",
                    "*/g/V/1.split((id()=>id())).mult((id() => >>OUT/knows/IN)).count()                                % 2",
                    "*/g/V/1.split((id()=>id())).mult((id() => >>OUT/knows/IN)).mult((id() => >>name)).rng()          % {\"vadas\",\"josh\"}",
                    "*/g/V/1.split((id()=>id())).mult((id() => >>OUT/knows/IN)).mult((id() => >>name)).dom().>>name   % {2}\"marko\"",
                    "*/g/V/1.split((id()=>id())).mult((id() => >>OUT/knows/IN)).mult(([age=>?>30] => id())).rng().>>name % \"josh\"",
                    "*/g/V/2.split((id()=>id())).mult((id() => >>IN/knows/OUT)).mult((id() => >>name)).rng()          % \"marko\"",
                    "*/g/V/1.split((id()=>id())).mult((?person/prop::T => >>OUT/created/IN)).mult((id() => >>name)).rng()   % \"lop\"",
            },
            delimiter = '%')
    public void testRelationTraversals(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PLAN READS EVERY ELEMENT OF ITS COLLECTION, so it stands in only for a source that does ({@code V/+},
     * {@code person/+}), as on tble ({@code AbstractTbleSpaceTest}, which explains it): a source naming one element
     * was pushed down as its whole collection, and the space itself, which names no collection, threw. The rows are
     * {@code code % what the traversal answers}, and the plan is applied on its own as well (see
     * {@code CommonRewritesTestContract.runRewriteTest}).
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.count()                         % 1",
                    "*/g/V/2.take(5).count()                 % 1",
                    "*/g/V/2.skip(0).count()                 % 1",
                    "*/g/V/1>>age.sum()                      % 29",
                    "*/g/V/1.isa([age=>?>0]).count()         % 1",
                    "*/g/V/1.order(select(name))>-.count()   % 1",
                    "*/g/V/4.dedup(select(name)).count()     % 1",
                    "*/g/person/1.count()                    % 1",
                    "*/g/E/7.count()                         % 1",
                    // the root is one obj, the graph (Marko, 2026-12-24)
                    "*/g.count()                             % 1",
            },
            delimiter = '%')
    public void testAnEntrySourceAnswersAsTheTraversal(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        final Obj want = Machine.parse(expected);
        checkEquality(
                LOG,
                want.isCall() ? want.apply() : want,
                MCode.of(plan.asCode().insts()).apply(),
                true);
    }

    /**
     * AN INTEGRAL SUM PAST A LONG IS REFUSED, NEVER CUT (2026-11-26): TinkerPop adds BigInteger properties to a
     * BigInteger, and CommonRewrites.sumOf answered its longValue(), its low 64 bits, a wrong int. A sum a long holds is
     * the int it is, at either end of the range. The traversal reads no BigInteger property (MObjFactory has no case for one),
     * so the rows assert the plan applied on its own. Each row is {@code the two values % the sum, or <ERROR> for a
     * refusal}.
     */
    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {
                    "1                      % 2    % 3",
                    "9223372036854775806    % 1    % 9223372036854775807",
                    "9223372036854775807    % 1    % <ERROR>",
                    "-9223372036854775808   % 0    % -9223372036854775808",
                    "-9223372036854775808   % -1   % <ERROR>",
            })
    public void testABigIntegerSumIsAnIntOrRefused(final String first, final String second, final String expected) {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        graph.sjvm().addV("big").property("n", new BigInteger(first.trim())).iterate();
        graph.sjvm().addV("big").property("n", new BigInteger(second.trim())).iterate();
        try {
            final Obj plan =
                    Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse("*/g/big/+>>n.sum()"));
            assertEquals(
                    "gremlin_sum",
                    plan.asCode().insts().getFirst().tid().name(),
                    "the op the plan reads with: " + plan);
            final Obj answer = MCode.of(plan.asCode().insts()).apply();
            if ("<ERROR>".equals(expected.trim()))
                assertTrue(
                        answer.isFail() && answer.toString().contains("past an int's range"),
                        "a sum past a long must be refused, not answer " + answer + ": " + plan);
            else checkEquality(LOG, jnt(Long.parseLong(expected.trim())), answer, true);
        } finally {
            graph.sjvm().V().hasLabel("big").drop().iterate();
        }
    }

    /**
     * Instruction-call traversals off a SINGLE address ({@code /g/V/1.out()}).
     * <p>
     * A single element is the case where metatron detaches the vid ({@code vid(null)}) and
     * {@link studio.phaseshift.metatron.isa.m.db.grph.space.ElementRec#clone()}s the rec before applying the
     * inst, so {@code resolveVid} has to recover the address from the rec itself
     * ({@code elementVID} then {@code element}). A clone that keeps only a plain map copy loses the live
     * TinkerPop element, and every one of out/outE/in/inE/both/bothE/inV/outV then fails with
     * {@code unable to convert linkedhashmap to elementmap}.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.out()>>name                                   % {'vadas','josh','lop'}",
                    "*/g/V/1.out(knows)>>name                              % {'vadas','josh'}",
                    "*/g/V/1.out().count()                                 % 3",
                    "*/g/V/1.outE(knows)>>weight                           % {1.0,0.5}",
                    "*/g/V/1.outE(knows).inV()>>name                       % {'vadas','josh'}",
                    // a label computed as the step runs is the step's, never left out of a pushed-down run
                    "*/g/V/1.outE(*/g/E/7.label()).inV()>>name             % {'vadas','josh'}",
                    // ... and the steps before it are still Gremlin's: the run ends at the computed label, which the processor
                    // runs with its label computed (fused whole, out('knows').outE() counted josh's two created edges)
                    "*/g/V/1.out(knows).outE(*/g/E/7.label()).count()      % 0",
                    "*/g/V/1.outE(created).inV()>>name                     % \"lop\"",
                    "*/g/V/1.outE(created).outV()>>name                    % \"marko\"",
                    "*/g/V/1.outE(created)>>weight.sum?real<=real{*}()        % 0.4",
                    "*/g/V/2.in()>>name                                    % \"marko\"",
                    "*/g/V/2.inE().count()                                 % 1",
                    "*/g/V/4.both()>>name                                  % {'marko','ripple','lop'}",
                    "*/g/V/4.bothE().count()                               % 3",
                    // labelled adjacency takes the mask out of the traversal, not out of the address
                    "*/g/V/4.in(knows)>>name                               % \"marko\"",
                    "*/g/V/3.in(created)>>name                             % {'marko','josh','peter'}",
                    "*/g/V/3.inE(created).count()                          % 3",
                    "*/g/V/3.inE(created).outV()>>name                     % {'marko','josh','peter'}",
                    "*/g/V/1.both(knows)>>name                             % {'vadas','josh'}",
                    "*/g/V/1.outE().inV().count()                          % 3",
                    // a keyed read the schema types is a values() step (name, a str on every vertex label), and a chain
                    // may end in a reducer
                    "*/g/V/1.out(knows).>>name.count()                     % 2",
                    "*/g/V/4.out(created).>>name                           % {'ripple','lop'}",
                    "*/g/V/1.outE(knows).inV().>>name.count()              % 2",
                    // the seed folds into the call: one traversal for the read and the whole traversal
                    "*/g/V/1.out(knows).out(created)>>name                 % {'ripple','lop'}",
                    "*/g/V/1.out(knows).out(created)>>name.count()         % 2",
                    "*/g/V/1.out(knows)>>name.count()                      % 2",
                    // a SPAN is a run of steps, not a count ({0,2}out() is _ + out() + out().out()): Gremlin's repeat()
                    // traversals it
                    "*/g/V/1.{0,2}out()>>name                              % {'marko','vadas','josh','lop','ripple','lop'}",
                    "*/g/V/1.{1,2}out()>>name                              % {'vadas','josh','lop','ripple','lop'}",
                    "*/g/V/1.{0,1}out()>>name                              % {'marko','vadas','josh','lop'}",
                    "*/g/V/1.{2}out()>>name                                % {'ripple','lop'}",
                    "*/g/V/1.{0}out()>>name                                % \"marko\"",
                    "*/g/V/1.out(knows).{0,1}out(created).out()>>name      % {'ripple','lop'}",
                    "*/g/V/1.{0,1}out(knows).out(created)>>name            % {'lop','ripple','lop'}",
                    "*/g/V/+.{0,2}out()>>name                              % {'marko','peter',{2}'vadas',{2}'josh',{5}'lop',{3}'ripple'}",
                    // THE BSP WALK (Marko, 2026-11-22): five passes of both() from every vertex, per monad and over the
                    // whole
                    // frontier (repeat?<=A{*}: each pass a superstep over all of it). Both answer A^5 applied to all-ones
                    "*/g/V/+.repeat(code=>both(),until=>loop()?>4)>>name                % {{99}'marko',{99}'lop',{99}'josh',{41}'vadas',{41}'ripple',{41}'peter'}",
                    "*/g/V/+.repeat?<=A{*}(code=>both(),until=>loop()?>4)>>name         % {{99}'marko',{99}'lop',{99}'josh',{41}'vadas',{41}'ripple',{41}'peter'}",
                    // an OPEN span loops until noobj (Marko, 2026-11-13): out() over the modern graph halts where the edges
                    // run out
                    "*/g/V/1.{*}out()>>name                                % {'marko','vadas','josh','lop','ripple','lop'}",
                    "*/g/V/1.{+}out()>>name                                % {'vadas','josh','lop','ripple','lop'}",
                    "*/g/V/1.{2,}out()>>name                               % {'ripple','lop'}",
                    "*/g/V/6.{*}out()>>name                                % {'peter','lop'}",
                    "*/g/V/+.{*}out().count()                              % 14",
                    // pushed down, the loop answers as the traversal does: {0,2}in() is {-2,0}out(), a cycle counts each path, a
                    // min past the graph's depth emits nothing, and two spans are two loops
                    "*/g/V/5.{0,2}in()>>name                               % {'ripple','josh','marko'}",
                    "*/g/V/1.{0,2}both(knows)>>name                        % {{3}'marko','vadas','josh'}",
                    "*/g/V/1.{2,3}both(knows)>>name                        % {{2}'marko',{2}'vadas',{2}'josh'}",
                    "*/g/V/1.{*}out(knows)>>name                           % {'marko','vadas','josh'}",
                    "*/g/V/1.{3,4}out()>>name                              % noobj",
                    "*/g/V/1.{3,}out()>>name                               % noobj",
                    "*/g/V/1.{0,1}out().{1,2}in()>>name                    % {{4}'marko','josh','peter'}",
                    "*/g/V/+.?[name=>'marko'].{0,2}out()>>name             % {'marko','vadas','josh','lop','ripple','lop'}",
                    // a span Gremlin cannot say is the processor's: a step that hands on another level, or one with a point
                    "*/g/V/1.{0,1}outE(knows).count()                      % 3",
                    "*/g/V/1.out(knows).{0,1}outE(created).count()         % 4",
                    // each kept run takes the point once, the zero run too (Marko, 2026-11-17): {0,1}out{2}() is 2·(1 +
                    // out)
                    "*/g/V/1.{0,1}out{2}()>>name                           % {{2}'marko',{2}'vadas',{2}'josh',{2}'lop'}",
                    // the traversal's copies feed the mapped call after it, and each copy traversals: {2}josh is two joshes
                    "*/g/V/1.{0,1}out{2}().out()>>name                     % {{2}'vadas',{2}'josh',{4}'lop',{2}'ripple'}",
                    "*/g/V/1.{0,1}out{2}().{0,1}out()>>name                % {{2}'marko',{4}'vadas',{4}'josh',{6}'lop',{2}'ripple'}",
                    // a NEGATIVE span traversals backward (Marko, 2026-11-13): out()'s declared converse is in(), both() is its
                    // own
                    "*/g/V/4.{-1}out()>>name                               % \"marko\"",
                    "*/g/V/5.{-2,0}out()>>name                             % {'ripple','josh','marko'}",
                    "*/g/V/4.{-1,1}out()>>name                             % {'marko','josh','ripple','lop'}",
                    "*/g/V/1.{-1}in()>>name                                % {'vadas','josh','lop'}",
                    "*/g/V/1.{-1}both()>>name                              % {'vadas','josh','lop'}",
                    // THE EDGE STEPS' CONVERSES (Marko, 2026-11-22): outE inverts to outV, inE to inV, bothE to bothV, and
                    // back
                    "*/g/E/7.{-1}outE()>>name                              % \"marko\"",
                    "*/g/E/7.{-1}inE()>>name                               % \"vadas\"",
                    "*/g/E/7.bothV()>>name                                 % {'marko','vadas'}",
                    "*/g/E/7.{-1}bothE()>>name                             % {'marko','vadas'}",
                    // josh has edges both ways (in: e8; out: e10, e11), so a wrong converse would answer other edges
                    "*/g/V/4.{-1}outV()>>weight                            % {1.0,0.4}",
                    "*/g/V/4.{-1}inV()>>weight                             % 1.0",
                    "*/g/V/4.{-1}bothV()>>weight                           % {{2}1.0,0.4}",
                    // THE LABEL CARRIES THROUGH (Marko, 2026-11-22): outE(L) inverts to outV(L), the edge's tail only if
                    // its
                    // label is in L: e7 is a knows edge, so nothing reaches it by outE(created); e9 is marko created lop
                    "*/g/E/7.{-1}outE(created)                             % noobj",
                    "*/g/E/9.{-1}outE(created)>>name                       % \"marko\"",
                    "*/g/E/7.{-1}inE(knows)>>name                          % \"vadas\"",
                    "*/g/E/7.{-1}inE(created)                              % noobj",
                    "*/g/E/7.{-1}bothE(knows)>>name                        % {'marko','vadas'}",
                    "*/g/E/7.{-1}bothE(created)                            % noobj",
                    // VARARGS (Marko, 2026-11-22): the one uri{*} slot binds every label the call names, and each one
                    // filters
                    "*/g/E/9.{-1}outE(knows,created)>>name                 % \"marko\"",
                    "*/g/E/7.{-1}bothE(created,knows)>>name                % {'marko','vadas'}",
                    "*/g/V/4.{-1}outV(knows,created)>>weight               % {1.0,0.4}",
                    "*/g/V/4.{-1}outV(knows)                               % noobj",
                    "*/g/V/1.out(knows,created)>>name                      % {'vadas','josh','lop'}",
                    "*/g/E/7.outV(knows)>>name                             % \"marko\"",
                    "*/g/E/7.outV(created)                                 % noobj",
                    "*/g/E/7.bothV(created)                                % noobj",
                    // a labeled endpoint ends a fused run as Gremlin's hasLabel(...).inV() (testAnExactSpanFusesAsItsRun
                    // asserts
                    // the script): marko's knows edges, not his created one
                    "*/g/V/1.outE().inV(knows)>>name                       % {'vadas','josh'}",
                    "*/g/V/4.{-1}out().{0,1}out()>>name                    % {'marko','vadas','josh','lop'}",
                    // the escape hatch, in the same suffix form a fused run compiles to
                    "*/g/V/1.gremlin('out(\"knows\").values(\"name\")')    % {'vadas','josh'}",
                    // LABEL, VALUES AND GREMLIN TAKE A VERTEX OR AN EDGE: an edge is its relation (Marko, 2026-12-27), so
                    // its label is its type's name, its values are its properties at its prop, as its >> reads them, and
                    // its gremlin suffix runs from g.E(<its id>), the edge its address names
                    "*/g/V/1.outE().label()                                % {{2}knows,created}",
                    "*/g/V/1.outE(created).values(weight)                  % 0.4",
                    "*/g/V/1.outE(knows).values()                          % {1.0,0.5}",
                    "*/g/V/1.outE(knows).gremlin('label()')                % {2}'knows'",
                    "*/g/V/1.outE(knows).gremlin('inV().values(\"name\")') % {'vadas','josh'}",
                    "@/g/E/7.gremlin('values(\"weight\")')                 % 0.5",
                    // ... and a vertex as before, its label the one its record's type names, as Gremlin's label() returns it
                    "*/g/V/1.label()                                       % person",
                    "*/g/V/3.label()                                       % software",
                    "*/g/V/1.values(name)                                  % \"marko\"",
                    "*/g/V/1.values()                                      % {'marko',29}",
                    "*/g/V/1.gremlin('label()')                            % \"person\"",
                    // AN EDGE READ WITH * IS A VALUE (Marko, 2026-12-05: * strips the address), so it has no prop below it
                    // and no properties, where @ keeps the address that names them, and its >> reads them there (pgrph:E,
                    // Marko 2026-12-28); the edge's prop is their reference
                    "*/g/E/7>>weight                                       % noobj",
                    "@/g/E/7>>weight                                       % 0.5",
                    "@/g/E/7>>+                                            % 0.5",
                    "*/g/E/7/prop                                          % knows/prop::[weight=>0.5]",
                    "*/g/E/7/prop>>weight                                  % 0.5",
                    "*/g/E/7.values(weight)                                % noobj",
                    // pgrph:E NAMES AN EDGE OF A GRAPH (Marko, 2026-12-28), a relation at the graph's E/<id>: the edge @ reads
                    // is one, and the relation * reads, with no address, is none
                    "@/g/E/7.isa(pgrph:E::T).count()                       % 1",
                    "*/g/E/7.isa(pgrph:E::T).count()                       % 0",
            },
            delimiter = '%')
    public void testSingleElementInstructionTraversal(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A RELATION THE GRAPH HOLDS THAT IS NO EDGE STEPS INTO ITS DOMAIN (review, 2026-12-29): an edge's >> reads its
     * properties (pgrph:E), and an edge is a relation at the graph's E/&lt;id&gt;, so a relation held as a flat entry or as
     * a vertex property's value steps into its domain, as any relation does. Each row: the address a relation is written
     * at % the read % its result; the write is undone after.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/kv_scratch/pair % @/g/kv_scratch/pair>>a % b",
            "/g/V/1/pair        % @/g/V/1/pair>>a        % b",
    })
    public void testARelationTheGraphHoldsThatIsNoEdgeStepsIntoItsDomain(final String address, final String code, final String expected) {
        ObjmtronSerializer.parse(address + " -> (a=>b)").apply();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
        } finally {
            ObjmtronSerializer.parse(address + " -> noobj").apply();
        }
    }

    /**
     * A KEYED READ AFTER A TRAVERSAL THE SCHEMA LEAVES UNTYPED IS METATRON'S (Marko, 2026-12-29: "No need to 'values('k')'
     * down to Gremlin"): the graph keeps a property whose value is a poly under its mtron: key, which Gremlin's
     * values('k') does not see, so where a label declares no type for the key (/tp3/modern declares no address and no
     * meta), the pushed-down run ends before >>k and the element's own >> reads the key off each element the traversal
     * hands on, a vertex's and an edge's (pgrph:E) alike. Each row: the address a poly is written at % the poly % the
     * read % its result; the write is undone after.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "/g/V/2/address    % [city=>'santa fe'] % */g/V/1.out(knows)>>address              % [city=>'santa fe']",
                    "/g/V/2/address    % [city=>'santa fe'] % */g/V/1.out(knows)>>address>>city        % \"santa fe\"",
                    "/g/V/2/address    % [city=>'santa fe'] % */g/V/1.out(knows)>>address.count()      % 1",
                    "/g/V/2/address    % [city=>'santa fe'] % */g/V/+.out(knows)>>address              % [city=>'santa fe']",
                    "/g/E/7/prop/meta  % [by=>'marko']      % */g/V/1.outE(knows)>>meta                % [by=>'marko']",
                    "/g/E/7/prop/meta  % [by=>'marko']      % */g/V/1.outE(knows)>>meta>>by            % \"marko\"",
                    "/g/E/7/prop/meta  % [by=>'marko']      % */g/V/2.inE(knows)>>meta                 % [by=>'marko']",
            },
            delimiter = '%')
    public void testAKeyedReadAfterATraversalIsMetatrons(final String address, final String poly, final String code,
                                                          final String expected) {
        ObjmtronSerializer.parse(address + " -> " + poly).apply();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
        } finally {
            ObjmtronSerializer.parse(address + " -> noobj").apply();
        }
    }

    /**
     * A KEYED READ THE SCHEMA TYPES IS GREMLIN'S (Marko, 2026-12-29: "Once we know its an edge >>weight, we give it to
     * Gremlin --- outE().values("weight")", "we know that weight => real::T"): where every label a seeded run reaches
     * declares the key a type the graph keeps as it is, the run reads it with values('k'), and the call hands on that
     * type. The labels are the ones an edge step names, else every label of the kind, and a key one of them leaves
     * undeclared ends the run (/tp3/modern declares no age for software, and no meta at all). A run that ends at edges
     * hands on the types their labels declare (review, 2026-12-30), as its edge step does unfused, and rel where it names
     * none. Each row: the chain % its script % the name of the call's range % its result.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.outE(knows)>>weight            % g.V(1).outE('knows').values('weight')           % real % {1.0,0.5}",
                    "*/g/V/1.outE()>>weight                 % g.V(1).outE().values('weight')                  % real % {0.5,1.0,0.4}",
                    "*/g/V/+.outE(created)>>weight.count()  % g.V().outE('created').values('weight').count()  % int  % 4",
                    "*/g/V/1.out(knows)>>name               % g.V(1).out('knows').values('name')              % str  % {'vadas','josh'}",
                    "*/g/V/1.outE(knows).inV()>>name        % g.V(1).outE('knows').inV().values('name')       % str  % {'vadas','josh'}",
                    "*/g/V/1.out(knows)>>age                % g.V(1).out('knows')                             % rec  % {27,32}",
                    "*/g/V/1.outE(knows)>>meta              % g.V(1).outE('knows')                            % knows  % noobj",
                    "*/g/V/1.outE(knows,created)>>meta      % g.V(1).outE('knows','created')                  % {created,knows}  % noobj",
                    "*/g/V/1.outE()>>meta                   % g.V(1).outE()                                   % rel  % noobj",
                    "*/g/V/1.outE(person)>>meta             % g.V(1).outE('person')                           % person  % noobj",
            },
            delimiter = '%')
    void testAKeyedReadTheSchemaTypesIsGremlins(final String code, final String script, final String range,
                                                final String expected) {
        final Code compiled = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                .asCode()
                .rewrite();
        assertEquals(script, script(compiled), () -> "the run's script: " + compiled);
        assertEquals(range, gremlinCall(compiled).tid().rng().name(), () -> "the call's range: " + compiled);
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A KEYED READ IN A GRAPH THAT NAMES NO SCHEMA IS METATRON'S (review, 2026-12-30): no label declares the key a type,
     * so a seeded run ends before >>k, and the element's own >> reads it, an edge's (pgrph:E) as a vertex's. Each row:
     * the chain % its script % its result.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*tk:V/1.outE(knows)>>weight  % g.V(1).outE('knows')  % 0.5",
                    "*tk:V/1.out(knows)>>name     % g.V(1).out('knows')   % \"vadas\"",
            },
            delimiter = '%')
    void testAKeyedReadInAGraphThatNamesNoSchemaIsMetatrons(final String code, final String script,
                                                            final String expected) {
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("tk:#"), uri(ROUTE), rec(uri("tk:"), uri(""))),
                f("/sys/space/grph/keyed"));
        try {
            graph.sjvm().addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 1).property("name", "marko")
                    .as("m").addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 2)
                    .property("name", "vadas").as("v").addE("knows").from("m").to("v")
                    .property(org.apache.tinkerpop.gremlin.structure.T.id, 7).property("weight", 0.5).iterate();
            final Code compiled = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                    .asCode()
                    .rewrite();
            assertEquals(script, script(compiled), () -> "the run's script: " + compiled);
            AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
        } finally {
            Machine.current().memory().removeSpace(graph.vid());
            graph.close();
        }
    }

    /**
     * A VALUE GREMLIN RETURNS IS READ AS ITS ELEMENT READS IT (review, 2026-12-30): the graph keeps a base value as it
     * is and a uri as its text in {@code <...>} (ObjTP3Serializer.tp3Value), and a gremlin call reads each value that is
     * no element as the element's >> does, so values('k') and >>k return one value, and a keyed read the schema types
     * returns the same with the pushdown on as off. Each row: the text vadas's home property holds % the read % its
     * result.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "<santa_fe> % */g/V/2>>home                          % santa_fe",
                    "<santa_fe> % */g/V/2.gremlin('values(\"home\")')    % santa_fe",
                    "santa fe   % */g/V/2.gremlin('values(\"home\")')    % \"santa fe\"",
            },
            delimiter = '%')
    void testAValueGremlinReturnsIsReadAsItsElementReadsIt(final String text, final String code,
                                                           final String expected) {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        gs.sjvm().V(2).property("home", text).iterate();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
        } finally {
            gs.sjvm().V(2).properties("home").drop().iterate();
        }
    }

    /**
     * AN EDGE STEP HANDS ON THE TYPES ITS LABELS NAME (Marko, 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)"): outE, inE and
     * bothE compute their range from their labels as they bind ({@code ${*args}{*}}), each label the type declared
     * nearest the vertex's type, its schema's, so the compiler knows outE(knows) hands on knows edges, two labels their
     * sum, and no label, one the schema does not declare, or a type of another instruction set (str), #. A label that
     * names a vertex type (person) types the step by it, as a fused run is typed (edgeRange), and the step hands on no
     * edge. The pushdown is off, so each step is the processor's, and its edges pass the range it states. Each row: the
     * chain % the edge step's range % how many edges it hands on.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.outE(knows)           % /tp3/modern/knows{*}            % 2",
                    "*/g/V/1.outE(knows,created)   % /tp3/modern/{created,knows}{*}  % 3",
                    "*/g/V/1.outE(created,knows)   % /tp3/modern/{created,knows}{*}  % 3",
                    "*/g/V/1.outE()                % #{*}                            % 3",
                    "*/g/V/1.outE(likes)           % #{*}                            % 0",
                    "*/g/V/1.outE(str)             % #{*}                            % 0",
                    "*/g/V/1.outE(person)          % /tp3/modern/person{*}           % 0",
                    "*/g/V/2.inE(knows)            % /tp3/modern/knows{*}            % 1",
                    "*/g/V/4.bothE(knows,created)  % /tp3/modern/{created,knows}{*}  % 3",
            },
            delimiter = '%')
    void testAnEdgeStepHandsOnTheTypesItsLabelsName(final String code, final String range, final String count) {
        final Machine child = Machine.current().push(f("~::edge_ranges::"));
        try {
            Machine.evaluate("*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            final Inst step = Machine.compile(code.trim()).asCode().insts().getLast();
            assertEquals(range.trim(), step.tid().rng().toString(), () -> code.trim() + ": " + step);
            AbstractMetatronTest.checkCodeParseApply(LOG, code.trim() + ".count()", count.trim());
        } finally {
            child.pop();
        }
    }

    /**
     * AN EDGE STEP READS ITS LABELS WHERE ITS VERTEX IS TYPED (review, 2026-12-30): a label names the type declared in
     * the namespace nearest the vertex's type that encloses it, so where another instruction set declares a knows at a
     * shorter path (/other/knows, the one the machine's own name for knows prefers), modern's vertex's knows is still
     * /tp3/modern/knows, and where a sibling schema (/tp3/kin) declares no knows, its vertex's knows is no modern knows,
     * though both share /tp3: kin's own follows is its type. A vertex of a graph that names no schema is typed by
     * nothing as it compiles, so its edge step is bound where it runs (its range as compiled is #), where its record,
     * tagged with the uri type modern declares for person, is read as the rec it is made of, so its knows edges are no
     * modern knows edges either. Each edge passes the range its step states. The pushdown is off, so each step is the
     * processor's. Each row: the chain % the edge step's range as compiled % how many edges it hands on.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.outE(knows)    % /tp3/modern/knows{*}  % 2",
                    "*tk:V/1.outE(knows)    % #                     % 1",
                    "*kn:V/1.outE(knows)    % #{*}                  % 1",
                    "*kn:V/1.outE(follows)  % /tp3/kin/follows{*}   % 1",
            },
            delimiter = '%')
    void testAnEdgeStepReadsItsLabelsWhereItsVertexIsTyped(final String code, final String range, final String count) {
        final Machine child = Machine.current().push(f("~::edge_homes::"));
        final List<grphSpace> graphs = new ArrayList<>();
        try {
            Machine.evaluate("*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            Machine.evaluate("/m/instset::[pattern=>/other/#,type=>[rel::T@/other/knows]]@/other");
            Machine.evaluate("/m/instset::[pattern=>/tp3/kin/#,type=>[uri::T@/tp3/kin/V,/tp3/kin/V::T@/tp3/kin/song,"
                    + "/tp3/kin/V::T@/tp3/kin/artist,rec::T[?[name=>str::T]]@/tp3/kin/song/prop,"
                    + "rec::T[?[name=>str::T]]@/tp3/kin/artist/prop,</tp3/kin/{song,artist}/prop>::T@/tp3/kin/V/prop,"
                    + "rel[/tp3/kin/song,/tp3/kin/song]::T@/tp3/kin/follows,rec::T@/tp3/kin/follows/prop,"
                    + "</tp3/kin/{follows}>::T@/tp3/kin/E,</tp3/kin/{follows}/prop>::T@/tp3/kin/E/prop]]@/tp3/kin");
            graphs.add(grphSpace.of(rec(uri(PATTERN), uri("tk:#"), uri(ROUTE), rec(uri("tk:"), uri(""))),
                    f("/sys/space/grph/homes")));
            graphs.add(grphSpace.of(rec(uri(PATTERN), uri("kn:#"), uri(SCHEMA), rec(uri(LOCATION), uri("/tp3/kin")),
                    uri(ROUTE), rec(uri("kn:"), uri(""))), f("/sys/space/grph/kin")));
            graphs.getFirst().sjvm().addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 1).as("m")
                    .addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 2).as("v")
                    .addE("knows").from("m").to("v").property(org.apache.tinkerpop.gremlin.structure.T.id, 7).iterate();
            graphs.getLast().sjvm().addV("song").property(org.apache.tinkerpop.gremlin.structure.T.id, 1)
                    .property("name", "dark star").as("a")
                    .addV("song").property(org.apache.tinkerpop.gremlin.structure.T.id, 2).property("name", "st stephen")
                    .as("b").addE("follows").from("a").to("b").property(org.apache.tinkerpop.gremlin.structure.T.id, 7)
                    .addE("knows").from("a").to("b").property(org.apache.tinkerpop.gremlin.structure.T.id, 8).iterate();
            final Inst step = Machine.compile(code.trim()).asCode().insts().getLast();
            assertEquals(range.trim(), step.tid().rng().toString(), () -> code.trim() + ": " + step);
            AbstractMetatronTest.checkCodeParseApply(LOG, code.trim() + ".count()", count.trim());
        } finally {
            for (final grphSpace graph : graphs) {
                Machine.current().memory().removeSpace(graph.vid());
                graph.close();
            }
            child.pop();
        }
    }

    /**
     * A LOOP IS INCIDENT TWICE (review, 2026-12-28), as graph_theory counts it and Gremlin returns it: a knows loop at a
     * vertex of its own is two of the vertex's incident edges, bothE() returning it twice, and its tail and its head are
     * the one vertex, so bothV() and both() return that vertex twice.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/100.bothE().count()                             % 2",
                    "*/g/E/101.bothV()>>name                               % {2}'narcissus'",
                    "*/g/V/100.both()>>name                                % {2}'narcissus'",
            },
            delimiter = '%')
    public void testALoopIsIncidentTwice(final String code, final String expected) {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        gs.sjvm().addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 100).property("name", "narcissus")
                .property("age", 30).as("n").addE("knows").from("n").to("n")
                .property(org.apache.tinkerpop.gremlin.structure.T.id, 101).property("weight", 1.0).iterate();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
        } finally {
            gs.sjvm().V(100).drop().iterate();
        }
    }

    /**
     * A BACKWARD RUN IS TYPED BY ITS CONVERSE (748cf2064): the resolver types {@code {-1}step} by what the step's declared
     * converse returns on the lhs, a span that holds the zero run by the meet of that and the lhs, and a span past zero by
     * its forward runs as well, so the step after it is resolved against what the run returns: {@code {-1}outV()} from a
     * vertex is its out-edges, outE's range ({@code #}), where it was typed as the vertex, {@code {-1}outV(knows)} its
     * knows edges, the range its converse computes from the labels (2026-12-30), which the step after it reads as knows's
     * relation, rel[person,person], {@code {-1}outV(knows,created)} their sum, and {@code {-1}plus(2)} on an int is an
     * int, minus's range. The count after the run takes the stream it is handed, so its domain names the type. Each row:
     * the lhs's type % the run % the type the step after it is resolved against.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "/m/int                  % {-1}plus(2)    % /m/int",
                    "/m/int                  % {-1,1}plus(2)  % /m/int",
                    "/tp3/modern/person/prop % {-1}outV()     % #",
                    "/tp3/modern/person/prop % {-1}outV(knows)          % /m/rel",
                    "/tp3/modern/person/prop % {-1}outV(knows,created)  % /tp3/modern/{created,knows}",
                    "/tp3/modern/person/prop % {-1}inV(knows)           % /m/rel",
                    "/tp3/modern/person/prop % {-1}bothV(knows)         % /m/rel",
                    "/tp3/modern/person/prop % {-1}out()      % /m/rec",
                    "/tp3/modern/person/prop % {-1,0}outE()   % /m/rec",
                    "/tp3/modern/person/prop % {-1,1}outE()   % #",
            },
            delimiter = '%')
    void testABackwardRunIsTypedByItsConverse(final String lhs, final String run, final String type) {
        final Code compiled = Machine.current().compiler().process().resolver()
                .apply(T(f(lhs.trim())), ObjmtronSerializer.parse(run.trim() + ".count()").asCode());
        checkEquality(LOG, uri(f(type.trim())), uri(compiled.insts().getLast().tid().dom().basePath()), true);
    }

    /**
     * AN EDGE STEP'S COMPUTED RANGE TOUCHES NOTHING A COMPILE IS KEPT APART FROM (review, 2026-12-30): its template reads
     * the call as written (its lhs and its labels), the compile's own text, and calls nothing that reads or writes
     * outside its stream, so resolving the step computes its range and marks no touch (Cache.TOUCHED), and a compile
     * that resolves it is kept as any other is. Each row: the lhs's type % the chain % its edge step's range.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "/tp3/modern/person/prop % outE(knows).count()           % /tp3/modern/knows{*}",
                    "/tp3/modern/person/prop % bothE(knows,created).count()  % /tp3/modern/{created,knows}{*}",
            },
            delimiter = '%')
    void testAnEdgeStepsComputedRangeTouchesNothing(final String lhs, final String chain, final String range) {
        final AtomicBoolean touched = new AtomicBoolean();
        final Code compiled = ScopedValue.where(Cache.TOUCHED, touched).call(() -> Machine.current().compiler().process()
                .resolver().apply(T(f(lhs.trim())), ObjmtronSerializer.parse(chain.trim()).asCode()));
        assertEquals(range.trim(), compiled.insts().getFirst().tid().rng().toString(), () -> chain.trim() + ": " + compiled);
        assertFalse(touched.get(), () -> chain.trim() + " touched state outside its text as it resolved: " + compiled);
    }

    /**
     * THE TRAVERSAL STEPS ARE PURE (Marko, 2026-11-22): each reads the graph's adjacency and writes nothing, so a planner
     * may move it to the data, and law_bsp deals a superstep of them over the peers. Undeclared, purity fails closed.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {"out()", "in()", "both()", "outE()", "inE()", "bothE()", "inV()", "outV()", "bothV()"})
    public void testTheTraversalStepsArePure(final String step) {
        org.junit.jupiter.api.Assertions.assertTrue(
                studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(step)
                        .asCall()
                        .isPure(),
                step + " is declared pure");
    }

    /**
     * AN EDGE THAT CROSSED THE WIRE KEEPS ITS LABEL (the 2026-11-22 arrival review): a lane that traverses edges hands
     * them on as values, and an endpoint step reads an edge's label off its type's name. An edge is a value, its relation
     * (Marko, 2026-12-27: "knows type's the edge"): e7 (marko knows vadas) is written as a frame and read back as a client
     * reads a reply (SELF_VID bound, so nothing is stored), and what comes back is the relation written, its type still
     * naming its label, so the endpoint steps' filter passes it for knows, and for knows among others, never for created
     * alone. Its ends are its vertices' ids, so an endpoint step traverses it after the wire as before it.
     */
    @Test
    public void testAnEdgeThatCrossedTheWireKeepsItsLabel() {
        final Obj live = ObjmtronSerializer.eval("*/g/E/7");
        assertTrue(live.isRel(), "an edge read from the graph is its relation: " + live);
        final String frame = ObjmtronSerializer.single().write(live);
        final Obj crossed = ScopedValue.where(Obj.Helper.SELF_VID, true)
                .call(() -> ObjmtronSerializer.single().read(frame));
        assertEquals(live, crossed, "an edge read off a frame is the relation written: " + frame);
        assertEquals("knows", crossed.tid().name(), "the label rides as the type's name: " + frame);
        assertTrue(grphInstSet.labeled(crossed, step("outV(knows)")), "outV(knows) passes a knows edge: " + frame);
        assertFalse(grphInstSet.labeled(crossed, step("outV(created)")), "outV(created) does not: " + frame);
        assertTrue(
                grphInstSet.labeled(crossed, step("outV(created,knows)")), "knows among the labels passes: " + frame);
        assertTrue(grphInstSet.labeled(crossed, step("outV()")), "no label passes every edge: " + frame);
        assertEquals(f("/g/V/1"), start_(crossed)
                .addInsts(ObjmtronSerializer.parse("{-1}outE(knows)").asCode().insts())
                .apply(noobj())
                .vid(), "outV(knows) traverses a crossed knows edge to marko: " + frame);
    }

    private static Inst step(final String mtron) {
        return ObjmtronSerializer.parse(mtron).asCode().insts().getFirst();
    }

    /**
     * mtron reads the Gremlin step table at its vid, a row per server-side
     * instruction, and the rewrite compiles a chain from those rows.
     */
    @Test
    public void testGremlinStepTable() {
        final Rec rows = grphInstSet.GREMLIN_STEPS;
        checkEquality(LOG, rows, Machine.read(grphInstSet.GREMLIN_STEPS_VID), true);
        // the table is keyed by the instructions themselves, never their names
        assertEquals("out(%s)", rows.at(uri(grphInstSet.OUT_INST_TID)).strValue());
        assertEquals("count()", rows.at(uri(COUNT_INST_TID)).strValue());
        checkEquality(LOG, noobj(), rows.at(uri("out")), true);
        // A KEYED READ HAS NO ROW (Marko, 2026-12-29): it is Gremlin's only where the schema types it, and /tp3/modern
        // declares name a str on every vertex label (grphInstSet.keyedRead)
        checkEquality(LOG, noobj(), rows.at(uri(RSHIFT_INST_TID)), true);
        assertEquals(
                "g.V(1).out('knows').values('name').count()",
                script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                                "*/g/V/1.out(knows).>>name.count()")
                               .asCode()
                               .rewrite()),
                "the table is what the rewrite compiles from");
    }

    /**
     * AN EXACT SPAN IS PUSHED DOWN AS ITS RUN (Marko, 2026-11-15): the code keeps {@code {2}out()}, a run the
     * processor traversals, and the pushdown lays it out as that many Gremlin steps, so it is the one traversal
     * {@code out().out()} is.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.{2}out()>>name             % g.V(1).out().out().values('name')",
                    "*/g/V/1.out().out()>>name          % g.V(1).out().out().values('name')",
                    "*/g/V/1.out(knows).{2}out()>>name  % g.V(1).out('knows').out().out().values('name')",
            },
            delimiter = '%')
    void testAnExactSpanFusesAsItsRun(final String code, final String expected) {
        assertEquals(
                expected,
                script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                               .asCode()
                               .rewrite()));
    }

    /**
     * A RANGED OR OPEN SPAN IS PUSHED DOWN AS GREMLIN'S {@code repeat()}: {@code {m,n}out()} loops out() n times and
     * emits the runs from m on, the zero-step run before the first loop, and an open span loops until no traverser is
     * left, where the traversal halts. Two spans in a run are two loops, and a span after one the processor traversals (a
     * negative span) is a mapped call.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.{0,2}out()>>name                          % g.V(1).emit().repeat(out()).times(2).values('name')",
                    "*/g/V/1.{?}out()>>name                            % g.V(1).emit().repeat(out()).times(1).values('name')",
                    "*/g/V/1.{1,2}out()>>name                          % g.V(1).repeat(out()).emit().times(2).values('name')",
                    "*/g/V/1.{2,3}both(knows)>>name                    % g.V(1).repeat(both('knows')).emit(loops().is(gte(2))).times(3).values('name')",
                    "*/g/V/1.{*}out()>>name                            % g.V(1).emit().repeat(out()).values('name')",
                    "*/g/V/1.{+}out()>>name                            % g.V(1).repeat(out()).emit().values('name')",
                    "*/g/V/1.{2,}out()>>name                           % g.V(1).repeat(out()).emit(loops().is(gte(2))).values('name')",
                    "*/g/V/+.{*}out().count()                          % g.V().emit().repeat(out()).count()",
                    "*/g/V/1.out(knows).{0,1}out(created).out()>>name  % g.V(1).out('knows').emit().repeat(out('created')).times(1).out().values('name')",
                    "*/g/V/1.{0,1}out().{1,2}in()>>name                % g.V(1).emit().repeat(out()).times(1).repeat(in()).emit().times(2).values('name')",
                    "*/g/V/4.{-1}out().{0,1}out().out()>>name          % emit().repeat(out()).times(1).out()",
                    "*/g/V/1.outE().inV(knows)>>name                   % g.V(1).outE().hasLabel('knows').inV().values('name')",
                    "*/g/V/1.out(knows,created)>>name                  % g.V(1).out('knows','created').values('name')",
            },
            delimiter = '%')
    void testARangedSpanFusesAsARepeat(final String code, final String expected) {
        assertEquals(
                expected,
                script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                               .asCode()
                               .rewrite()));
    }

    /**
     * A PUSHED-DOWN OPEN SPAN IS INTERRUPTIBLE (2026-11-16): {@code {*}both()} from marko never runs out of vertices (the
     * modern graph traversed both ways is a cycle), and as Gremlin's {@code repeat()} it loops inside the traversal, where
     * the processor's traversal never asks its thread. TinkerPop asks once a traverser and throws, which the gremlin call
     * answered as a fail, but two things lost the interrupt: a bulked traverser is handed out once per bulk without
     * asking ({@code {30,}both()}'s first carries every path of thirty steps, some 3.6e10), and TinkerPop CLEARS the flag
     * as it throws, so a mapped call, one traversal per element ({@code {-1}both()} hands it three), looped on in the
     * next element. The traversal asks once an element, and an interrupted one answers a fail with the flag still set,
     * as the traversal leaves it. The interrupt comes once the traversal runs; one that comes before the code runs is
     * {@link #testAnInterruptBeforeAGraphCodeIsKept}'s.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.{*}both()",
                    "*/g/V/1.{*}both()>>name",
                    "*/g/V/1.{30,}both()>>name",
                    // a mapped run is two steps or more, and >>name ends it (Marko, 2026-12-29), so both() keeps the
                    // loop a mapped call
                    "*/g/V/1.{-1}both().{*}both().both()>>name",
            },
            delimiter = '%')
    void testAPushedDownOpenSpanStopsWhenItsThreadIsInterrupted(final String code) throws InterruptedException {
        final Machine machine = Machine.current();
        final AtomicReference<Obj> answer = new AtomicReference<>();
        final AtomicBoolean flagged = new AtomicBoolean();
        final Thread traverser = new Thread(() -> {
            answer.set(Machine.Helper.evalAt(machine, () -> Machine.parse(code).apply(noobj())));
            flagged.set(Thread.currentThread().isInterrupted());
        });
        // a daemon, so a loop that never stops fails this test rather than holding the test JVM open
        traverser.setDaemon(true);
        traverser.start();
        final Predicate<StackTraceElement> traversing = frame ->
                grphInstSet.class.getName().equals(frame.getClassName()) && "runGremlin".equals(frame.getMethodName());
        final long compiled = System.currentTimeMillis() + 5000;
        while (traverser.isAlive()
                && System.currentTimeMillis() < compiled
                && Arrays.stream(traverser.getStackTrace()).noneMatch(traversing)) Thread.sleep(10);
        Thread.sleep(250);
        assertTrue(
                Arrays.stream(traverser.getStackTrace()).anyMatch(traversing),
                "the open span is still looping in its traversal");
        traverser.interrupt();
        traverser.join(5000);
        assertFalse(
                traverser.isAlive(),
                () -> "the loop ends within five seconds of its thread's interrupt, not at "
                        + Arrays.toString(traverser.getStackTrace()));
        assertTrue(
                null != answer.get()
                        && answer.get().stream()
                        .anyMatch(
                                o -> o.isFail() && o.asFail().message().contains("interrupted")),
                () -> "an interrupted loop answers the interrupt's fail, it does not throw: " + answer.get());
        assertTrue(flagged.get(), "the flag stays set for the callers above, as the traversal leaves it");
    }

    /**
     * AN INTERRUPT GIVEN BEFORE A GRAPH CODE RUNS IS KEPT (2026-11-16). Resolving {@code *}/g/V/1 reads the vertex to
     * type the read, so the first graph read comes as the code compiles. TinkerPop clears the flag as it throws, and
     * resolution answered the exception with a fallback: the read then answered marko, and the pushed-down open span
     * looped until a second interrupt. Each row runs on a thread interrupted before it starts, and ends within five
     * seconds with a fail and the thread still interrupted.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1",
                    "*/g/V/1.{*}both()",
                    "*/g/V/1.{*}both()>>name",
                    "/g/V/1 -> person/prop::[name=>'tinker',age=>9]",
            },
            delimiter = '%')
    void testAnInterruptBeforeAGraphCodeIsKept(final String code) throws InterruptedException {
        final Machine machine = Machine.current();
        final AtomicReference<Obj> answer = new AtomicReference<>();
        final AtomicBoolean flagged = new AtomicBoolean();
        final Thread traverser = new Thread(() -> {
            Thread.currentThread().interrupt();
            answer.set(Machine.Helper.evalAt(machine, () -> Machine.parse(code).apply(noobj())));
            flagged.set(Thread.currentThread().isInterrupted());
        });
        traverser.setDaemon(true);
        traverser.start();
        traverser.join(5000);
        assertFalse(
                traverser.isAlive(),
                () -> "an interrupted code ends within five seconds, not at "
                        + Arrays.toString(traverser.getStackTrace()));
        assertTrue(
                null != answer.get() && answer.get().stream().anyMatch(Obj::isFail),
                () -> "an interrupted code answers a fail: " + answer.get());
        assertTrue(flagged.get(), "the thread is still interrupted after it");
    }

    /**
     * A REC WRITTEN AT A VERTEX IS ITS PROPERTIES (Marko, 2026-12-02: "V/1 -> rec overwrites all properties and adds the
     * rec's"): the vertex's properties are the rec's alone, its label and its edges kept, and a vertex not there is
     * created at the address's id, so it reads back where it was written. The graph's own id is asked for at V/_?incrq.
     * A rec given a vid is written there as -> writes it: that is how a vertex is created (Marko, 2026-12-23: "you give a
     * rec a vid"), at an id of your own on a TinkerGraph, which takes it (a JanusGraph is given V/_?incrq).
     * An id is a long (Marko, 2026-12-23), one past an int's range too, and a Gremlin script names it in its digits.
     * A write below a vertex is one of its properties, the rest kept, and the label's type holds either write whole: a
     * person is a name and an age. Each row is {@code write % read % answer}.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "/g/V/1 -> person/prop::[name=>'dr.marko',age=>30]                                % */g/V/1/name                          % \"dr.marko\"",
                    "/g/V/1 -> person/prop::[name=>'dr.marko',age=>30]                                % */g/V/1/OUT/+.count()                 % 3",
                    "/g/V/1 -> [name=>'dr.marko',age=>30]                                        % */g/person/+.count()                  % 4",
                    "/g/V/1/likes -> food; /g/V/1 -> person/prop::[name=>'marko',age=>29]             % */g/V/1/likes                         % noobj",
                    "/g/V/100 -> person/prop::[name=>'stynx',age=>33]                                 % */g/V/100/age                         % 33",
                    "/g/V/100 -> person/prop::[name=>'stynx',age=>33]                                 % */g/V/+.count()                       % 7",
                    "/g/V/2147483648 -> person/prop::[name=>'max',age=>1]                             % */g/person/2147483648/name            % \"max\"",
                    "/g/V/2147483648 -> person/prop::[name=>'max',age=>1]                             % */g/V/2147483648.gremlin('values(\"name\")') % \"max\"",
                    "/g/person/101 -> [name=>'kit',age=>2]                                       % */g/person/101/name                   % \"kit\"",
                    "person/prop::[name=>'ada',age=>36]@/g/V/50                                       % */g/V/50/name                         % \"ada\"",
                    "person/prop::[name=>'ada',age=>36]@/g/V/50                                       % */g/person/50>>age                    % 36",
                    "person/prop::[name=>'ada',age=>36]@/g/V/50                                       % */g/V/+.?[name=>'ada'].count()        % 1",
                    "person/prop::[name=>'ada',age=>36]@/g/V/50                                       % */g/V/50.gremlin('values(\"name\")')   % \"ada\"",
                    "person/prop::[name=>'ada',age=>36]@/g/V/50                                       % */g/V/50.gremlin('label()')            % \"person\"",
                    "[name=>'ada',age=>36]@/g/person/51                                          % */g/V/51>>name                        % \"ada\"",
                    "person/prop::[name=>'dr.marko',age=>30]@/g/V/1                                   % */g/V/1/name                          % \"dr.marko\"",
                    "person/prop::[name=>'dr.marko',age=>30]@/g/V/1                                   % */g/V/1/OUT/+.count()                 % 3",
                    "/g/V/_?incrq -> person/prop::[name=>'gremlin',age=>10]                           % */g/V/+.?[name=>'gremlin'].count()    % 1",
                    "/g/V/1/age -> 30                                                            % */g/V/1/age                           % 30",
                    "/g/V/1/age -> 30                                                            % */g/V/1/name                          % \"marko\"",
                    "/g/V/1/likes -> food; /g/V/1/likes -> noobj                                 % */g/V/1/likes                         % noobj",
                    "/g/V/1/address -> [city=>'santa fe']                                        % */g/V/1/address/city                  % \"santa fe\"",
                    "/g/V/1/address -> [city=>'santa fe']                                        % */g/V/1/city                          % noobj",
                    "/g/V/1/address/city -> 'santa fe'                                           % */g/V/1/address/city                  % \"santa fe\"",
                    "/g/V/1/age -> [years=>30]                                                   % */g/V/1/age                           % <ERROR>",
                    "/g/V/999/address -> [city=>'santa fe']                                      % */g/V/999                             % <ERROR>",
                    "/g/V/1/OUT/knows -> [weight=>0.5]                                           % */g/V/1/OUT/+.count()                 % <ERROR>",
                    "/g/V/1/BOTH -> [weight=>0.5]                                                % */g/V/1/OUT/+.count()                 % <ERROR>",
            },
            delimiter = '%')
    void testARecWrittenAtAVertexIsItsProperties(final String write, final String read, final String answer) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, write, read, answer);
    }

    /**
     * A REFUSED WRITE LEAVES THE VERTEX AS IT WAS: the rec is held to the label's type, its keys named and its values
     * converted, before the vertex is touched, so a person with no name, a key that is no uri and an address whose label
     * is not the vertex's (/g/software/1 for marko, a person) are refused, and marko keeps his name.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "/g/V/1 -> [age=>30]",
                    "/g/V/1 -> [1=>'one',name=>'dr.marko',age=>30]",
                    "@/g/V/1>>=[age=>'old']",
                    "/g/software/1 -> [name=>'gremlin',lang=>'java']",
            },
            delimiter = '%')
    void testARefusedWriteLeavesTheVertex(final String write) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, write, "*/g/V/1/age", "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/1/name", "'marko'");
    }

    /**
     * THE GRAPH SWEEP'S REC ROW HOLDS THE SPEC (2026-12-02): a vertex is written, read whole and by a key, has a property
     * rewritten and one added, is replaced and is deleted as memspace's rec is, and its # listing lists its properties,
     * each at its own address. It named # keys beside them until a wildcard field listed the element's properties
     * (Marko, 2026-12-27: <1/+> beside <1/name>), so *x/#/ and the two rows that list after a write were off the spec.
     */
    @Test
    void testTheSweepsRecRowHoldsTheSpec() {
        final List<SpaceSweeper.Cell> cells = SpaceSweeper.sweep(f("/g/V"), List.of(SpaceSweeper.SHAPES.getFirst()), 0);
        final List<String> off = SpaceSweeper.offSpec(cells).stream()
                .map(SpaceSweeper.Cell::column)
                .toList();
        SpaceSweeper.clean(cells);
        assertEquals(List.of(), off);
    }

    /**
     * The adjacency step names a fused run may carry — used to prove none survives the fusion.
     */
    private static boolean isAdjacencyName(final String name) {
        return switch (name) {
            case "out", "in", "both", "outE", "inE", "bothE", "inV", "outV", "bothV" -> true;
            default -> false;
        };
    }

    /**
     * The fused call a chain compiled to.
     */
    private static Inst gremlinCall(final Code code) {
        return code.insts().stream()
                .filter(inst -> grphInstSet.GREMLIN_INST_TID.equals(inst.tid().basePath()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no gremlin call in " + code));
    }

    /**
     * The script a fused call runs (the last argument; a folded seed rides as the first).
     */
    private static String script(final Code code) {
        final Inst call = gremlinCall(code);
        return call.arg((int) call.args().count() - 1).strValue();
    }

    /**
     * A run of table-backed instructions compiles to ONE {@code gremlin(...)} call, and a concrete element seed
     * folds into it: {@code g:V/1.out(knows).out(created)} is a single INITIAL call
     * ({@code gremlin(g:V/1, "g.V(1).out('knows').out('created')")}), so the read and the traversal are one round trip.
     */
    @Test
    public void testAdjacencyChainFuses() {
        final Code fused = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/1.out(knows).outE(created).inV()")
                .asCode()
                .rewrite();
        LOG.warn("chain after: %s", fused);
        assertEquals(1, fused.insts().size(), "the seed and the traversal are ONE initial gremlin call");
        assertEquals("g.V(1).out('knows').outE('created').inV()", script(fused));
        assertEquals("noobj", gremlinCall(fused).tid().dom().name(), "an initial call consumes no lhs");
        assertEquals("rec", gremlinCall(fused).tid().rng().name(), "the traversal hands on element recs");
        assertEquals(
                0,
                fused.insts().stream()
                        .filter(inst -> isAdjacencyName(inst.tid().name()))
                        .count(),
                "no adjacency instruction may survive the fusion");
        // >>name is a values() step where the schema types it, a str on every vertex label, and a reducer types the call
        final Code names = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/1.out(knows).>>name.count()")
                .asCode()
                .rewrite();
        assertEquals("g.V(1).out('knows').values('name').count()", script(names));
        assertEquals("int", gremlinCall(names).tid().rng().name(), "a count hands on one int");
        // ...and a key a label leaves undeclared ends the run (Marko, 2026-12-29: "No need to 'values('k')' down to
        // Gremlin"): software declares no age, so the call hands on the elements, mtron reads the key off each, and the
        // count after it is mtron's
        final Code ages = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/1.out(knows).>>age.count()")
                .asCode()
                .rewrite();
        assertEquals("g.V(1).out('knows')", script(ages));
        assertEquals("rec", gremlinCall(ages).tid().rng().name(), "the call hands on element recs");
        assertEquals(3, ages.insts().size(), () -> "the call, the keyed read and the count: " + ages);
        // a WILDCARD seed folds too: g:V/+ is g.V(), so the read and the traversal are ONE traversal
        final Code wildcard = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/+.out(knows).outE(created)")
                .asCode()
                .rewrite();
        assertEquals(1, wildcard.insts().size(), "g:V/+ folds to g.V()");
        assertEquals("g.V().out('knows').outE('created')", script(wildcard));
        assertEquals("noobj", gremlinCall(wildcard).tid().dom().name(), "an initial call consumes no lhs");
        // ...and with the seed folded a barrier goes down with it (one traversal, count over the whole traversal)
        final Code wildcardCount = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/+.out(knows).out(created).count()")
                .asCode()
                .rewrite();
        assertEquals(1, wildcardCount.insts().size());
        assertEquals("g.V().out('knows').out('created').count()", script(wildcardCount));
        // a run with NO seed (a chain applied to a variable) maps the elements it is handed
        final Code mapped = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "out(knows).outE(created)")
                .asCode()
                .rewrite();
        assertEquals(1, mapped.insts().size(), "the chain is one mapped call");
        assertEquals("out('knows').outE('created')", script(mapped));
        assertEquals("rec", gremlinCall(mapped).tid().dom().name(), "a mapped call consumes element recs");
        // ...and a mapped run leaves a barrier to mtron: count over the union, not per element
        final Code mappedCount = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "out(knows).out(created).count()")
                .asCode()
                .rewrite();
        assertEquals(2, mappedCount.insts().size(), "the traversal is one call, the count stays in mtron");
        assertEquals(
                1,
                mappedCount.insts().stream()
                        .filter(inst -> inst.tid().name().equals("count"))
                        .count(),
                "the barrier survives as a mtron instruction");
        // with a concrete seed even ONE hop is a single round trip
        final Code hop = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse("*/g/V/1.outE(knows)")
                .asCode()
                .rewrite();
        assertEquals(1, hop.insts().size());
        assertEquals("g.V(1).outE('knows')", script(hop));
        // ...and a wildcard single hop folds too
        final Code wildcardHop = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/+.outE(knows)")
                .asCode()
                .rewrite();
        assertEquals(1, wildcardHop.insts().size());
        assertEquals("g.V().outE('knows')", script(wildcardHop));
    }

    /**
     * A SPAN GREMLIN CANNOT SAY BREAKS THE RUN (Marko, 2026-11-13): folded into the call as one step, it traversed once and
     * every answer came back counted by the span. A negative span traversals the step's converse, a span on a step that
     * hands on another level leaves the step's domain on its second run ({@code {0,2}outE()} would traversal an edge's
     * edges), and a span on a step with a point counts the point once per step of each run. Such a span stays on its
     * step for the processor to run, the steps before it are one call, and the steps after it another when they are two
     * or more, as a mapped run is (a lone step after it is the processor's, as is the keyed read that ends a run): each
     * row is the span left on its step and the scripts of the calls around it.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/4.{-1}out()>>name                                  % -1   % []",
                    "*/g/V/5.{-2,0}out()>>name                                % -2,0 % []",
                    "*/g/V/1.out(created).{-1}out(created).outE().inV()>>name % -1   % [g.V(1).out('created'), outE().inV()]",
                    "*/g/V/1.out(knows).{0,1}outE(created).count()            % 0,1  % [g.V(1).out('knows')]",
                    "*/g/V/1.out(knows).{0,1}out{2}().out()>>name             % 0,1  % [g.V(1).out('knows')]",
            },
            delimiter = '%')
    void testASpanBreaksTheRun(final String code, final String span, final String scripts) {
        final Code compiled = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                .asCode()
                .rewrite();
        assertTrue(
                compiled.insts().stream()
                        .anyMatch(inst -> cInt.of(span).equals(inst.tid().s())),
                () -> "the span stays on its step: " + compiled);
        assertEquals(
                scripts,
                compiled.insts().stream()
                        .filter(inst -> grphInstSet.GREMLIN_INST_TID.equals(inst.tid().basePath()))
                        .map(inst -> inst.arg((int) inst.args().count() - 1).strValue())
                        .toList()
                        .toString(),
                () -> "the steps around the span are pushed down apart: " + compiled);
    }

    /**
     * THE DOM CHECK COUNTS NOTHING (Marko, 2026-11-13). The live server boots with the typer's dom check off, and there
     * >>name dropped the traversal's {2}lop to one 'lop' (marko, lop, vadas, josh, ripple); the processor now carries the
     * count with the check on or off. {*}out() is now Gremlin's repeat(), so the processor's traversal is {-2,0}in(): in()'s
     * converse, the same runs.
     */
    @Test
    public void testTheDomCheckOffKeepsTheTraversalsCount() {
        try {
            Machine.current().compiler().process().typer().at("check/inst_dom", BOOL_FALSE, Poly.MUTABLE);
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "*/g/V/1.{*}out()>>name", "{'marko','vadas','josh','lop','ripple','lop'}");
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "*/g/V/1.{-2,0}in()>>name", "{'marko','vadas','josh','lop','ripple','lop'}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/3.branch(id(),id())>>name", "{2}'lop'");
        } finally {
            Machine.current().compiler().process().typer().at("check/inst_dom", BOOL_TRUE, Poly.MUTABLE);
        }
    }

    /**
     * A STEP IS THE INSTRUCTION IT NAMES, BY ITS TID, NEVER ITS NAME (Marko, 2026-12-23). An instruction at another path
     * that is only called out ({@code my/out}) is no graph step: its chain is never pushed down and returns as written.
     * Matched by name, {@code 5.my/out().my/out()} compiled to one gremlin call, which failed on 5 ("a gremlin suffix
     * needs a graph element"). A read by another path is no seed either: {@code my/from(</g/V/1>)} is never folded as
     * {@code g.V(1)}. A vertex's {@code out} names grph's, and is one gremlin call still.
     */
    @Test
    public void testAStepIsTheInstructionItNames() {
        final Machine frame = Machine.current().push(f("~::own_out::"));
        try {
            Machine.evaluate("my/out -> |inst?<=int(){ plus(1) }");
            final Code own = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse("5.my/out().my/out()")
                    .asCode()
                    .rewrite();
            assertTrue(
                    own.insts().stream().noneMatch(inst -> grphInstSet.GREMLIN_INST_TID.equals(inst.tid().basePath())),
                    () -> "my/out is no gremlin step: " + own);
            AbstractMetatronTest.checkCodeParseApply(LOG, "5.my/out().my/out()", "7");
            final Code read = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse("my/from(</g/V/1>).out()")
                    .asCode()
                    .rewrite();
            assertTrue(
                    read.insts().stream().noneMatch(inst -> grphInstSet.GREMLIN_INST_TID.equals(inst.tid().basePath())),
                    () -> "my/from is no seed: " + read);
            assertEquals(
                    "g.V(1).out().values('name')",
                    script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse("*/g/V/1.out()>>name")
                                   .asCode()
                                   .rewrite()),
                    "a vertex's out is grph's, and one gremlin call");
        } finally {
            Machine.evaluate("my/out -> noobj");
            frame.pop();
        }
    }

    /**
     * THE PUSHDOWN IS SWITCHED OFF AND BACK ON THROUGH THE INSTSET ACCESS POINT (Marko, 2026-11-13: "inactive on the rewrite
     * doesn't work"). gremlin_pushdown declares no arguments, and its shadow, minted with one rec, was signed with
     * another tid ({@code args=[rec]}): the access point filed it beside the rewrite, the pool listed both, and the chain still
     * compiled to one gremlin call. Off, the traversal is mtron's and answers the same names; on, it is one call again.
     */
    @Test
    public void testThePushdownIsSwitchedOffThroughTheInstsetAccessPoint() {
        final Machine parent = Machine.current();
        final Inst pushdown = parent.instset().rewrites().stream()
                .filter(rewrite -> "gremlin_pushdown".equals(rewrite.tid().name()))
                .findFirst()
                .orElseThrow();
        final String chain = "*/g/V/1.out()>>name";
        assertEquals(
                "g.V(1).out().values('name')",
                script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(chain)
                               .asCode()
                               .rewrite()),
                "on, the chain is one gremlin call");

        final Machine child = parent.push(f("~::pushdown_switch::"));
        try {
            final Obj off = Machine.evaluate(
                    "*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            assertFalse(off.isFail(), () -> "the access point takes the shadow: " + off);
            final Obj listed = Machine.evaluate("*~::instset/rewrite/gremlin_pushdown");
            assertEquals(
                    1,
                    listed.stream().count(),
                    () -> "the pool lists the pushdown once, never beside its shadow: " + listed);
            assertEquals(pushdown, Inst.Helper.shadowed(listed.asInst()), "and lists it as off");
            final Code traversal = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(chain)
                    .asCode()
                    .rewrite();
            assertTrue(
                    traversal.insts().stream().noneMatch(inst -> inst.tid().name().equals("gremlin")),
                    () -> "off, no run is pushed down: " + traversal);
            assertTrue(
                    traversal.insts().stream().anyMatch(inst -> inst.tid().name().equals("out")),
                    () -> "and the traversal stays mtron's: " + traversal);
            AbstractMetatronTest.checkCodeParseApply(LOG, chain, "{'vadas','josh','lop'}");
            assertTrue(parent.instset().rewrites().contains(pushdown), "the enclosing machine keeps its pushdown");

            Machine.evaluate("*~::instset/rewrite/gremlin_pushdown.active().to(~::instset/rewrite/gremlin_pushdown)");
            assertEquals(
                    pushdown,
                    Machine.evaluate("*~::instset/rewrite/gremlin_pushdown"),
                    "writing back the inherited rewrite removes the override");
            assertEquals(
                    "g.V(1).out().values('name')",
                    script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(chain)
                                   .asCode()
                                   .rewrite()),
                    "on again, the chain is one gremlin call");

            Machine.evaluate("*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            Machine.evaluate("~::instset/rewrite/gremlin_pushdown -> noobj");
            assertEquals(pushdown, Machine.evaluate("*~::instset/rewrite/gremlin_pushdown"), "and so does noobj");
        } finally {
            child.pop();
        }
    }

    /**
     * A LABEL FILTERS THE SAME PUSHED DOWN OR WALKED (the 2026-11-22 arrival review; Marko: "just vadas.inE()"): each
     * row runs with the pushdown on, one gremlin call, and switched off through the instset access point, mtron's own traversal,
     * and answers the same. A label is a uri, every label a call names binds the one uri{*} slot (varargs), and an
     * edge passes when its label is among them. Each row: the chain % its answer.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/2.inE()>>weight                       % 0.5",
                    "*/g/V/2.inE(knows)>>weight                  % 0.5",
                    "*/g/V/2.inE(created)                        % noobj",
                    "*/g/V/2.inE(created,knows)>>weight          % 0.5",
                    "*/g/V/1.outE(created)>>weight               % 0.4",
                    "*/g/V/1.out(knows,created)>>name            % {'vadas','josh','lop'}",
                    "*/g/V/1.outE().inV(knows)>>name             % {'vadas','josh'}",
                    "*/g/V/1.outE().inV(knows,created)>>name     % {'vadas','josh','lop'}",
                    "*/g/V/3.inE().outV(knows)                   % noobj",
                    "*/g/V/4.bothE().bothV(knows)>>name          % {'marko','josh'}",
            },
            delimiter = '%')
    public void testALabelFiltersTheSamePushedDownOrTraversed(final String chain, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, chain.trim(), expected.trim());
        final Machine child = Machine.current().push(f("~::labels_walked::"));
        try {
            final Obj off = Machine.evaluate(
                    "*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            assertFalse(off.isFail(), () -> "the access point takes the shadow: " + off);
            AbstractMetatronTest.checkCodeParseApply(LOG, chain.trim(), expected.trim());
        } finally {
            child.pop();
        }
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                    // ── wildcard counts (no ID needed) ──
                    "*/g/V/+.count()                                                                % 6",
                    "*/g/E/+.count()                                                                % 6",
                    // ── wildcard traversals ── (+ traversals the vertices; # answers only leaves, the property values: Marko,
                    // 2026-11-19)
                    "*/g/V/+>>name                                                                  % {\"marko\",\"josh\",\"peter\",\"lop\",\"vadas\",\"ripple\"}",
                    "*/g/V/+/OUT.count()                                                              % 6",
                    "*/g/V/+.outE().count()                                                        % 6",
                    "*/g/V/+>>OUT/+.count()                                                          % 6",
                    "*/g/V/+>>OUT/+>>+.count()                                                       % 6",
                    // A + BELOW AN ELEMENT LISTS ITS PROPERTIES, each at its own address (Marko, 2026-12-27): marko's name and
                    // age, every vertex's two, and e7's prop and its relation's one pair (the relation maps its tail to its
                    // head), never one more entry keyed by the pattern itself (<1/+>)
                    "*</g/V/1/+/>.count()                                                           % 2",
                    "*</g/V/+/+/>.count()                                                           % 12",
                    "*</g/E/7/+/>.count()                                                           % 2",
                    // each entry is keyed by its address below the pattern's head, and a read there returns its value
                    "*</g/V/1/+/>.dom()                                                             % {name,age}",
                    "*</g/V/+/+/>.dom()                                                             % {<1/name>,<1/age>,<2/name>,<2/age>,<3/name>,<3/lang>,<4/name>,<4/age>,<5/name>,<5/lang>,<6/name>,<6/age>}",
                    "@</g/V/1/+>.vid()                                                              % {/g/V/1/name,/g/V/1/age}",
                    "*/g/V/1/age                                                                    % 29",
                    // e7's entries: its prop, and its relation's pair keyed by the address of its tail (/g/V/1, below
                    // the edge as g/V/1) and holding its head
                    "*</g/E/7/+/>.dom()                                                             % {prop,g}",
                    "@</g/E/7/+>.vid()                                                              % {/g/E/7/prop,/g/E/7/g}",
                    "*/g/E/7/prop                                                                   % knows/prop::[weight=>0.5]",
                    "*/g/E/7/g                                                                      % [V=>[<1>=>person::/g/V/2]]",
                    "*/g/E/7/g/V/1                                                                  % person::/g/V/2",
                    "/g.-<[mult(V/+).*(_).count(),mult(E/+).*(_).count()]                           % [6,6]",
            },
            delimiter = '%')
    public void testIdTraversals(final String code, final String expected) {
        LOG.debug(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                          .resolve(this.space));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                    "@/g/V/1>>=[name=>'bill']                                  % */g/V/1/name                      % \"bill\"",
                    // property set → read back
                    "@/g/V/1>>=[age=>99]                                       % */g/V/1/age                        % 99",
                    "@/g/V/1>>=[age=>29]                                       % */g/V/1/age                        % 29",
                    // property delete → read back noobj
                    "@/g/V/1>>=[age=>none]                                     % */g/V/1/age                        % <ERROR>",
                    "@/g/V/1>>=[age=>29]                                       % */g/V/1/age                        % 29",
                    "@/g/V/1>>=[age=>+10]                                      % */g/V/1/age                        % 39",
                    "@/g/V/1>>=[age=>*/g/V/1/name.select('.').>>.count()]           % */g/V/1/age                        % 5",
                    "@/g/V/1>>=[name=>\"dr.marko\"]                            % */g/V/1/name                       % \"dr.marko\"",
            },
            delimiter = '%')
    public void testGraphMutations(final String mutation, final String readCode, final String expected) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, mutation, readCode, expected);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                    "@/g/V/1>>=[age=>23]                                               % */g/V/1>>age                     % 23",
                    "@/g/V/1>>=[age=>+10]                                              % */g/V/1>>age                     % 39",
                    "*/g/V/1                                                           % */g/V/1>>age                     % 29",
                    "@/g/V/1>>=[age=>none]                                             % */g/V/1>>age                     % <ERROR>",
                    "@/g/V/1>>=[age=>-<[_]>-]                                          % */g/V/1>>age                     % 29",
                    "@/g/V/1>>=[age=>-<[_,_]>-.sum()]                                  % */g/V/1>>age                     % 58",
                    "@/g/V/1>>=[age=>_]                                                % */g/V/1>>age                     % 29",
                    "@/g/V/1>>=[name=>-<[_,*/g/V/1/age.as(str::T)]>-.sum?str<=str{*}()]   % */g/V/1>>name                    % \"marko29\"",
                    "@/g/V/1>>=[age=>*/g/V/1/name]                                         % */g/V/1>>age                     % <ERROR>",
                    "@/g/V/1>>=[age=>'hello']                                          % */g/V/1>>age                     % <ERROR>",
                    // a branch write merges: person's age is kept, so the schema's person still holds marko
                    "/g/V/1/ -> [name=>'marko']                                        % */g/V/1>>age                     % 29",
                    "@/g/V/1>>=+[likes=>food]                                          % */g/V/1>>likes                   % food",
                    "@/g/V/1>>=+[likes=>[!(*/g/V/+.?[name=>'vadas']),!*/g/V/3]]                           % */g/V/1>>likes>-                 % 1-<[*/g/V/2,*/g/V/3]>-",
            },
            delimiter = '%')
    public void testVertexUpdate(final String update, final String select, final String expected) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, update, select, expected);
    }

    /**
     * A WRITE THAT ADDS A PROPERTY TO ONE ELEMENT CHANGES NO TYPE (Marko, 2026-12-26: no type is derived from a graph's
     * elements): two pets nothing declares, one given an age, are read and written, and pet has no type; a declared
     * label keeps its declared type (Marko, 2026-11-16): marko given likes, vadas is still a person, and the declared
     * person refuses marko dropping his age (testVertexUpdate).
     */
    @Test
    public void testAPropertyAddedToOneElementChangesNoType() {
        final studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace gs =
                (studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace)
                        Machine.current().memory().getSpaceFor(f("/g"));
        gs.sjvm()
                .addV("pet")
                .property(org.apache.tinkerpop.gremlin.structure.T.id, 100)
                .property("name", "rex")
                .next();
        gs.sjvm()
                .addV("pet")
                .property(org.apache.tinkerpop.gremlin.structure.T.id, 101)
                .property("name", "fido")
                .next();
        AbstractMetatronTest.checkCodeEvaluate(LOG, "@/g/V/100>>=+[age=>3]", "*/g/V/100>>age", "3");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/101>>name", "'fido'");
        checkEquality(LOG, noobj(), QCollection.held(gs, SchemaSpace.Helper.address(gs, "pet").addQ(QCollection.TYPEQ)), true);
        AbstractMetatronTest.checkCodeEvaluate(LOG, "@/g/V/1>>=+[likes=>food]", "*/g/V/1.?person/prop::T>>likes", "food");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/2.?person/prop::T>>name", "'vadas'");
    }

    /**
     * A TYPE WRITTEN TO A LABEL'S PATH DECLARES THE LABEL, at the label's ?typeq (SchemaSpace.Helper.declare; a graph
     * keeps the idiom until its label reads move to ?typeq): the declaration holds the label's elements, the level below
     * it, any number of them, under the type's own name, and refuses an element the type does not hold.
     */
    @Test
    public void testATypeAtALabelsPathDeclaresItAtItsTypeq() {
        ObjmtronSerializer.parse("rec::T[?[name=>str::T,legs=>int::T]]@critter").apply();
        try {
            assertFalse(Machine.write(f("/g/critter"), ObjmtronSerializer.parse("critter::T"))
                                .isFail());
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/critter?typeq", "{2}critter{*}::T");
            AbstractMetatronTest.checkCodeParseApply(LOG, "/g/critter/200 -> [name=>'spot']", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "/g/critter/201 -> [name=>'charlotte',legs=>8]", "[name=>'charlotte',legs=>8]");
        } finally {
            Machine.write(f("/g/critter/201"), noobj());
            Machine.write(f("/g/critter").addQ(QCollection.TYPEQ), noobj());
        }
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.addE(likes,*/g/V/2)                                       % */g/V/1.out(likes)                     % */g/V/2",
            },
            delimiter = '%')
    @Disabled("addE works; but */g/V/2 reads vadas's record with no vid, where out(likes) returns it @/g/V/2 "
            + "(measured 2026-12-08)")
    public void testAddVertex(final String update, final String select, final String expected) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, update, select, expected);
    }
}
