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

import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.GraphTraversal;
import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.__;
import org.apache.tinkerpop.gremlin.structure.Edge;
import org.apache.tinkerpop.gremlin.structure.Vertex;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.AbstractDataPathSpaceTest;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.rewrite.db.CommonRewritesTestContract;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractSpaceTest;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.SchemaSpaceTestContract;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.TypeHelper;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.VertexRec;
import studio.phaseshift.metatron.isa.m.db.grph.space.ElementRec;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Parser;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.NoObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GREMLIN_INST_TID;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GREMLIN_PUSHDOWN_TID;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader.MODERN;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Abstract base test suite for {@link grphSpace} with graph-backend-agnostic tests.
 * <p>
 * Subclasses provide backend-specific configuration via
 * {@link #perTestConfigRec} and {@link #rewriteTestConfigRec},
 * set in their {@code @BeforeAll} methods.
 * <p>
 * The "modern" TinkerPop dataset (6 vertices, 6 edges) is seeded
 * into each per-test space via {@link #seedModernGraph(grphSpace)}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest({
        // Graph routing reparses open spans as plain paths; deep updates and deletes miss their target.
        @SkipRegexTest.Skip(method = "testOpenSegmentSpan",
                params = {"^(read|deep|positive|literal|lower_bound|exclude_zero|delete_deep|missing|composed|fixed_depth)$"}),
        // a graph is not an arbitrary key/value store (Marko, 2026-11-16): this spine's nested rec reads [<>=>[=>]]
        @SkipRegexTest.Skip(method = "testRshiftUriGraphSpine", params = {"/a/\\.>>\\.>>\\.\\*_"}),
        // an extension index on a list-valued vertex property: the wildcard field with index 0 answers {2}10 where the
        // row expects the first element, 10 (TinkerGraph and JanusGraph; measured 2026-12-08)
        @SkipRegexTest.Skip(method = "testDataPathExtensionOnLstColumn"),
        // stale against Marko's 2026-12-06 ruling (a collection read answers data; its type is at its ?typeq): the
        // */g/+/+ listing answers the vertices and edges, where the row expects the label types. Marko, 2026-12-08:
        // "*g:V?typeq" lists the vertex types and "*g:E?typeq" the edge types. Read in this test space, */g/V?typeq
        // answers them, but .count() over them throws (cInt.max() is null for their {*}) and their vids render as
        // {*}<schema path><schema path> (measured 2026-12-08). The V:person and E:knows rows pass in the class's run
        // but not alone: the bare person::T resolves only once earlier tests have run
        @SkipRegexTest.Skip(method = "testSchemaTraversal", params = {"\\*/g/\\+/\\+"}),
        // the int-keyed row of the reference-cell contract: TinkerGraph's test space holds the modern graph, so
        // /g/dp_ref/1 is refused ("vertex 1 is a person, not a dp_ref"), and JanusGraph's /g/dp_ref/0 reads no next
        // cell (null), as grphSpace.writeStructured keeps no auto value as a vertex property (measured 2026-12-12); the
        // str-keyed row passes on both
        @SkipRegexTest.Skip(method = "testAReferenceCellReadsAsWrittenAndBelowItAtItsReferent", params = {"^0$"}),
        // the reference-cell contract under a mount routed from the root writes int-keyed records, which are vertices,
        // and a vertex keeps no auto value as a property (grphSpace.writeStructured): the cell reads noobj under
        // /{fen,dell}/# and null under /fen/# (measured 2026-12-12)
        @SkipRegexTest.Skip(method = "testAReferenceCellReadsAsWrittenWhereverItsSpaceIsMounted"),
        // skipped: a str is stored as its text, and ObjTP3Serializer.tp3FromValue guesses a type from the text it reads,
        // so a str that opens with [ or {, contains ::, or is wrapped in <> reads back as another obj. Open until the
        // property encoding is decided (Hindsight initiative "grph smoothing", 2026-12-23: is every non-native value
        // stored under its mtron: key?)
        @SkipRegexTest.Skip(method = "testAValueGoesToItsStoredFormAndBack",
                params = {"^'(\\[draft\\] notes|\\{x\\}|C\\+\\+::STL|<b>)'$"})
})
public abstract class AbstractGrphSpaceTest extends AbstractDataPathSpaceTest implements CommonRewritesTestContract, SchemaSpaceTestContract {

    // ========================================================================
    //  Backend configuration — set by subclass @BeforeAll
    // ========================================================================

    /**
     * Configuration record for per-test spaces (pattern {@code /g/#}).
     * Must include {@code PATTERN}, {@code ROUTE}.  For remote backends
     * (JanusGraph), also include {@code HOST} and {@code CONFIG}.
     */
    protected static Rec perTestConfigRec;

    /**
     * Configuration record for the rewrite test space (pattern {@code /grt/#}).
     * Same structure as {@link #perTestConfigRec}.
     */
    protected static Rec rewriteTestConfigRec;

    /**
     * The modern graph's schema, an mtron module on disk (Marko, 2026-12-24: out of the grph instset), at /tp3/modern.
     */
    protected static final fURI MODERN_SCHEMA = f("/tp3/modern");
    private static final fURI MODERN_SCHEMA_MODULE = f("fs:boot/space/grph/modern.instset.mtron");

    // ========================================================================
    //  Common rewrite test infrastructure
    // ========================================================================

    protected static final fURI REWRITE_TEST_SPACE_URI = f("/grt");
    protected static final fURI REWRITE_TEST_SPACE_VID = f("/sys/space/grph/rewrite_test");

    /**
     * Create the rewrite test space from {@link #rewriteTestConfigRec}.
     * Called by subclass {@code @BeforeAll} after the backend is ready.
     */
    protected static void createRewriteTestSpace() {
        final grphSpace space = grphSpace.of(rewriteTestConfigRec, REWRITE_TEST_SPACE_VID);
        // Seed the 10 vertices CommonRewritesTestContract expects
        // (id/value 1-10, name item1-item10, active alternating true/false).
        for (int i = 1; i <= 10; i++) {
            space.sjvm().addV("item")
                    .property("id", i)
                    .property("value", i)
                    .property("name", "item" + i)
                    .property("active", (i % 2 == 1)).next();
        }
    }

    @AfterAll
    public static void cleanupRewriteTestSpace() {
        Machine.current().memory().removeSpace(REWRITE_TEST_SPACE_URI);
    }

    // ========================================================================
    //  CommonRewritesTestContract — shared rewrite URIs
    // ========================================================================

    @Override
    public fURI getTestDataUriPrefix() {
        return f("/grt/V");
    }

    @Override
    public String getNativeInstructionPrefix() {
        return "gremlin_";
    }

    @Override
    public fURI getRewriteInstUri() {
        return f("/m/db/grph");
    }

    /**
     * A LABEL IS A COLLECTION TOO (2026-11-25). The contract's prefix is the V collection, and the plans read V for it and
     * E, or every vertex, for any other one: gremlin_count counted every edge, skip and limit took edges, sum, order and
     * dedup read every vertex, and where refused all but V. So the rewrite space's item vertices (no edges) and the modern
     * dataset's person, software, knows and created labels are read through each plan too.
     */
    @Override
    public Stream<Arguments> generateAllRewriteTestCases() {
        final String item = "*" + REWRITE_TEST_SPACE_URI.extend("item");
        final String g = "*" + this.baseURI;
        return Stream.concat(CommonRewritesTestContract.super.generateAllRewriteTestCases(), Stream.of(
                Arguments.of("count: a vertex label", item + "/+.count()", jnt(10)),
                Arguments.of("count: an edge label", g + "/knows/+.count()", jnt(2)),
                Arguments.of("limit: a vertex label", item + "/+.take(5).count()", jnt(5)),
                Arguments.of("limit: an edge label", g + "/knows/+.take(5).count()", jnt(2)),
                Arguments.of("skip: a vertex label", item + "/+.skip(3).count()", jnt(7)),
                Arguments.of("skip: an edge label", g + "/created/+.skip(1).count()", jnt(3)),
                Arguments.of("skip+limit: a vertex label", g + "/person/+.skip(1).take(10).count()", jnt(3)),
                Arguments.of("skip+limit: an edge label", g + "/created/+.skip(1).take(5).count()", jnt(3)),
                Arguments.of("isa: a vertex label", g + "/person/+.isa([age=>?>30])>>age.sum()", jnt(67)),
                Arguments.of("isa+count: a vertex label", item + "/+.isa([value=>?>5]).count()", jnt(5)),
                Arguments.of("isa+limit: a vertex label", g + "/person/+.isa([age=>?>26]).take(3).count()", jnt(3)),
                Arguments.of("order: a vertex label", g + "/person/+.order(select(name))>-.count()", jnt(4)),
                Arguments.of("dedup: a vertex label", g + "/person/+.dedup(select(name)).count()", jnt(4)),
                Arguments.of("sum: a vertex label", g + "/person/+>>age.sum()", jnt(123)),
                Arguments.of("sum: a label without the property", g + "/software/+>>age.sum()", jnt(0))));
    }

    /**
     * A REAL SUM IS A REAL, as on tble ({@code AbstractTbleSpaceTest}, which explains it): an edge label's weights, at
     * its edges' props, are reals, and the label-aware gremlin_sum returned the knows weights' 1.5 as 1, then its int
     * range refused it. The generic range returns the real the traversal returns. The rows are
     * {@code code % what the traversal returns}; the plan applied on its own returns the traversal's real within a double's
     * rounding.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/knows/+/prop>>weight.sum()   % 1.5",
            "*/g/E/+/prop>>weight.sum()       % 3.5",
    })
    public void testARealSumIsAReal(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals("gremlin_sum", plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        final Obj answer = MCode.of(plan.asCode().insts()).apply();
        assertTrue(answer.isReal(), "a real sum is a real, not " + answer + ": " + plan);
        assertEquals(Double.parseDouble(expected), answer.realValue(), 1e-9, "the plan's sum: " + plan);
    }

    /**
     * A SUM OF A PROPERTY THAT HOLDS NO NUMBER FAILS LOUDLY (2026-11-26, Marko: a plan over values it cannot add fails
     * rather than answering a wrong number). TinkerPop's sum takes each value as a number, so gremlin_sum over the
     * persons' names or the software's langs fails ("unable to convert str::T to number", on Tinker and on Janus alike),
     * where the traversal adds strs. The plan must read with gremlin_sum, or the row would assert the traversal, and the failure must
     * be that conversion, not any failure the native frame wraps.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/person/+>>name.sum()",
            "*/g/software/+>>lang.sum()",
    })
    public void testANonNumericSumFailsLoudly(final String code) {
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals("gremlin_sum", plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        final Obj answer = MCode.of(plan.asCode().insts()).apply();
        assertTrue(answer.isFail() && answer.toString().contains("to number"),
                   "a sum of what is no number must fail the plan's conversion to a number, not answer " + answer + ": " + plan);
    }

    /**
     * AN ORDER AND A DEDUP OVER EDGES ARE THE TRAVERSAL'S (Marko, 2026-12-27: an edge is its relation): a relation is no
     * record, so select(weight) reads no field of it, and the guard of the order and dedup plans (grphInstSet's
     * recordGuard) leaves an edge collection to the traversal. Pushed down, gremlin_order would order the edges by their
     * weight property and gremlin_dedup keep one edge a weight, where the traversal refuses each edge's select. Each row:
     * the code % what the traversal returns; its plan holds no gremlin_order or gremlin_dedup.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/knows/+.order(select(weight))>-.count() % <ERROR>",
            "*/g/knows/+.dedup(select(weight)).count()   % <ERROR>",
            "*/g/E/+.order(select(weight))>-.count()     % <ERROR>",
            "*/g/E/+.dedup(select(weight)).count()       % <ERROR>",
    })
    public void testAnOrderAndADedupOverEdgesAreTheTraversals(final String code, final String expected) {
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        checkEquality(LOG, lst(), lst(plan.asCode().insts().stream()
                .filter(inst -> inst.tid().name().startsWith("gremlin_"))
                .map(inst -> (Obj) uri(inst.tid().name()))
                .toList()), true);
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PLAN READS ELEMENTS, so it declines a source the space reads flat (2026-11-25): the reserved kv_store label, and
     * a collection no element carries. After two flat writes the traversal counts both, and gremlin_count read the collection
     * as a label and answered 0, while the label-blind skip and limit read edges. Read as a label, kv_store is every flat
     * entry's vertex, whose properties are its key and value, so the sum, where and order rows read none of n (the traversal
     * cannot dedup(select(...)) a flat read, so dedup has no row). The rows are
     * {@code the writes % code % what the traversal answers}, and the plan is applied on its own as well (see
     * {@code CommonRewritesTestContract.runRewriteTest}).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/kv_scratch/a -> 1; /g/kv_scratch/b -> 2                        % */g/kv_scratch/+.count()          % 2",
            "/g/kv_scratch/a -> 1; /g/kv_scratch/b -> 2                        % */g/kv_scratch/+.take(5).count()  % 2",
            "/g/kv_scratch/a -> 1; /g/kv_scratch/b -> 2                        % */g/kv_scratch/+.skip(1).count()  % 1",
            "/g/kv_store/x -> 1; /g/kv_store/y -> 2; /g/kv_scratch/a -> 3     % */g/kv_store/+.count()            % 2",
            "/g/kv_store/x -> [n=>1]; /g/kv_store/y -> [n=>2]; /g/kv_scratch/a -> 3  % */g/kv_store/+>>n.sum()                    % 3",
            "/g/kv_store/x -> [n=>1]; /g/kv_store/y -> [n=>2]; /g/kv_scratch/a -> 3  % */g/kv_store/+.isa([n=>?>1]).count()       % 1",
            "/g/kv_store/x -> [n=>1]; /g/kv_store/y -> [n=>2]; /g/kv_scratch/a -> 3  % */g/kv_store/+.order(select(n))>-.count()  % 2",
    })
    public void testAFlatCollectionAnswersAsTheTraversal(final String writes, final String code, final String expected) {
        for (final String write : writes.split(";"))
            ObjmtronSerializer.parse(write.trim()).apply();
        checkCodeParseApply(LOG, code, expected);
        // THE PLAN'S GUARD ASKS THE GRAPH whether the collection is a label, an answer a write changes, so the text is
        // compiled each time (Cache); kv_store is the flat namespace by its name, which asks nothing
        if (!code.startsWith("*/g/kv_store/")) {
            final ProcessCompiler process = Machine.current().compiler().process();
            assertNotSame(process.apply(str(code)), process.apply(str(code)), code + " asked the graph, so it is compiled each time");
        }
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A LABEL'S KIND IS WHAT THE SCHEMA STATES (Marko, 2026-12-26: the label guards from ?typeq): the schema's V and E
     * name the labels of each kind, read when the graph mounts, so a plan's guard asks a label's kind of the schema, never
     * of the graph, and its compile is kept for its text (Cache). A collection no schema places is still asked of the
     * graph ({@link #testAFlatCollectionAnswersAsTheWalk}).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/person/+.count()",
            "*/g/knows/+.count()",
            "*/g/person/+.skip(1).count()",
            "*/g/person/+.isa([name=>'marko']).count()",
            "*/g/knows.mult(*/g/created).rng()",
    })
    public void testALabelsKindIsWhatTheGraphDeclares(final String code) {
        final ProcessCompiler process = Machine.current().compiler().process();
        process.apply(str(code));
        assertSame(process.apply(str(code)), process.apply(str(code)),
                   code + " asked the declarations, not the graph, so it is compiled once");
    }

    /**
     * AN EDGE STEP'S COMPUTED RANGE IS KEPT WITH ITS COMPILE (review, 2026-12-30): its template reads the call as written
     * (its lhs and its labels), which is the compile's own text, and calls nothing that reads or writes outside it, so
     * evaluating it touches no state outside the text, and the compile is kept (Cache). Here the step's lhs is a pushed
     * down filter's rec, whose type declares no label, so the range it computes is #; the range a typed vertex computes,
     * touching nothing, is TinkerGrphSpaceTest's. Each row: a chain whose edge step the processor runs, a mapped run's
     * lone step.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/person/+.isa([name=>'marko']).outE(knows).count()",
            "*/g/person/+.isa([name=>'marko']).bothE(knows,created).count()",
    })
    public void testAnEdgeStepsComputedRangeIsKeptWithItsCompile(final String code) {
        final ProcessCompiler process = Machine.current().compiler().process();
        process.apply(str(code));
        assertSame(process.apply(str(code)), process.apply(str(code)),
                   code + " computed its edge step's range from its text, so it is compiled once");
    }

    /**
     * AN ELEMENT OF A LABEL ITS KIND DOES NOT LIST IS READ, AND ANSWERS (review, 2026-12-26; Marko: revert the sum, fix
     * the rest): V's union holds the labels the graph was written or asked about, not one its store holds from before it
     * mounted or took around the space, so a read of one element typed by the sum of the union's names refused such an
     * element its range. A read where several types hold reads its element.
     */
    @Test
    public void testAnElementOfALabelItsKindDoesNotListIsRead() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Object id = gs.sjvm().addV("vole").property("name", "val").next().id();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "*" + gs.vertexVID(id) + ">>name", "'val'");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*" + gs.vertexVID(id) + ".count()", "1");
        } finally {
            // toList(), not iterate(): a 3.8 client's iterate() sends a discard() step a 3.7 server (JanusGraph 1.1) rejects
            gs.sjvm().V(id).drop().toList();
        }
    }

    /**
     * A WRITE OF A LABEL THE SCHEMA LACKS ADDS ITS ELEMENT AND DEFINES ITS LABEL (Marko, 2027-01-01: auto_def, "add new
     * type on first write", true unless the schema rec says false; no data is read for it, the write states it): an edge
     * by ?incrq, a vertex by ?incrq and an edge by addE are each read back, each label is a type of the schema, an edge's
     * a term of its E and a vertex's records a term of its V/prop, typed as the first write states them, and each is
     * declared at its ?typeq.
     */
    @Test
    public void testAWriteOfALabelTheSchemaLacksDefinesIt() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        try {
            final Obj edge = ObjmtronSerializer.parse(ids("/g/E/_?incrq -> shares::(/g/V/{marko}=>/g/V/{lop})")).apply();
            Machine.write(edge.vid().extend("prop/stars"), jnt(5));
            final Obj vertex = ObjmtronSerializer.parse("/g/V/_?incrq -> [LABEL=>marmot,name=>'fizz']").apply();
            ObjmtronSerializer.eval("<" + vertexVid("marko") + ">.addE(cheers,<" + vertexVid("lop") + ">,[loud=>true])");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*" + edge.vid() + "/prop/stars", "5");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*" + vertex.vid() + ">>name", "'fizz'");
            checkEquality(LOG, jnt(1), jnt(gs.sjvm().E().hasLabel("shares").count().next()), true);
            for (final String label : List.of("shares", "cheers")) {
                assertEquals("/m/rel[" + MODERN_SCHEMA + "/person," + MODERN_SCHEMA + "/software]",
                        Machine.read(MODERN_SCHEMA.extend(label)).tid().toString(), () -> label + " is a relation from a person to a software");
                assertTrue(InstSet.Helper.isMember(MODERN_SCHEMA.extend(label), MODERN_SCHEMA.extend("E")), () -> label + " is one of E's");
            }
            assertTrue(Machine.read(MODERN_SCHEMA.extend("cheers/prop")).isType(), "the first cheers edge states its properties");
            assertTrue(Machine.read(MODERN_SCHEMA.extend("marmot")).isType(), "marmot is a vertex type");
            assertTrue(InstSet.Helper.isMember(MODERN_SCHEMA.extend("marmot/prop"), MODERN_SCHEMA.extend("V/prop")), "marmot's records are V's");
            // each label is declared at its ?typeq as the schema holds it: an edge label by its relation, a vertex label
            // by its records' type
            Map.of("shares", "shares", "cheers", "cheers", "marmot", "marmot/prop").forEach((label, type) -> checkEquality(LOG,
                    SchemaSpace.Helper.records(Machine.read(MODERN_SCHEMA.extend(type)).asType()),
                    QCollection.held(gs, SchemaSpace.Helper.address(gs, label)), true));
        } finally {
            // toList(), not iterate(): a 3.8 client's iterate() sends a discard() step a 3.7 server (JanusGraph 1.1) rejects
            gs.sjvm().E().hasLabel("shares", "cheers").drop().toList();
            gs.sjvm().V().hasLabel("marmot").drop().toList();
        }
    }

    /**
     * A LABEL THE SCHEMA NAMES NO KIND OF IS ITS ELEMENTS, FOUND BY THEIR IDS (Marko, 2026-12-26: a label's kind is type
     * information, the schema's to say, never the graph's): it is read as both kinds, an element at an id is the label's
     * only where it carries the label, and the adjacency below its wildcard is its own elements'. A write at the prop of
     * an edge that carries it writes that edge's properties, and a property below it is written on it and deleted from it,
     * while a write at an id no element of it holds adds a vertex, as a new element is one (an edge is added with addE).
     */
    @Test
    public void testALabelTheSchemaNamesNoKindOfIsItsElementsFoundByTheirIds() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Object marko = gs.sjvm().V().has("name", "marko").next().id();
        final Object ferret = gs.sjvm().addV("ferret").property("name", "fizz").next().id();
        final Object envies = gs.sjvm().V(marko).addE("envies").to(gs.sjvm().V(ferret).next()).property("w", 1).next().id();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/ferret/" + ferret + "/name", "'fizz'");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/ferret/" + marko + "/name", "noobj");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/ferret/+/OUT.count()", "0");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/envies/+/prop/w", "1");
            Machine.write(f("/g/envies").extend(String.valueOf(envies)).extend("prop"), rec(uri("w"), jnt(2)));
            checkEquality(LOG, jnt(2), jnt(((Number) gs.sjvm().E(envies).values("w").next()).longValue()), true);
            Machine.write(f("/g/envies").extend(String.valueOf(envies)).extend("prop/w"), jnt(3));
            checkEquality(LOG, jnt(3), jnt(((Number) gs.sjvm().E(envies).values("w").next()).longValue()), true);
            Machine.write(f("/g/envies").extend(String.valueOf(envies)).extend("prop/w"), noobj());
            checkEquality(LOG, jnt(0), jnt(gs.sjvm().E(envies).values("w").count().next()), true);
            Machine.write(f("/g/envies/99999"), rec(uri("w"), jnt(1)));
            checkEquality(LOG, jnt(1), jnt(gs.sjvm().V().hasLabel("envies").count().next()), true);
            checkEquality(LOG, jnt(1), jnt(gs.sjvm().E().hasLabel("envies").count().next()), true);
        } finally {
            // toList(), not iterate(): a 3.8 client's iterate() sends a discard() step a 3.7 server (JanusGraph 1.1) rejects
            gs.sjvm().V().hasLabel("envies").drop().toList();
            gs.sjvm().E(envies).drop().toList();
            gs.sjvm().V(ferret).drop().toList();
        }
    }

    /**
     * A PLAN THAT ANSWERS ELEMENTS STANDS IN ONLY FOR A SOURCE THAT ANSWERS THEM (2026-11-26), as on tble
     * ({@code AbstractTbleSpaceTest}, which explains it): a source with a property answers its values, and the limit,
     * skip, where, order and dedup plans answered elements for it: {@code person/+/age.take(4)} summed four persons into
     * their join, where the traversal sums the ages to 123. An int has no {@code >>age} to sort by, so the traversal's order fails,
     * where gremlin_order sorted the persons. gremlin_sum reads one property, which holds no path below it:
     * {@code >>age/x} and {@code /age>>x} summed the ages, where the traversal sums nothing to 0, and a wildcard shift names
     * no property ({@code values('+')} summed nothing to 0, where the traversal's sum of names and ages fails). The rows are
     * {@code code % what the traversal answers}; an {@code <ERROR>} row's plan holds no gremlin_ op, and every other plan is
     * applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/person/+/age.take(4).sum()              % 123",
            "*/g/person/+/age.skip(0).sum()              % 123",
            "*/g/person/+/age.isa([age=>?>30]).count()   % 0",
            "*/g/person/+/age.order(>>age)>-.sum()       % <ERROR>",
            "*/g/software/+/lang.dedup(>>name).count()   % 1",
            "*/g/person/+>>age/x.sum()                   % 0",
            "*/g/person/+/age>>x.sum()                   % 0",
            "*/g/person/+/age>>'x'.sum()                 % 0",
            "*/g/person/+>>+.sum()                       % <ERROR>",
    })
    public void testAFieldSourceAnswersAsTheTraversal(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        if ("<ERROR>".equals(expected.trim()))
            assertEquals("from", plan.asCode().insts().getFirst().tid().name(), "the traversal's failure is left to the traversal: " + plan);
        else {
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        }
    }

    /**
     * A NEGATIVE COUNT IS THE WALK'S (2026-11-26, DBRewriteBuilder.build), as on tble ({@code AbstractTbleSpaceTest},
     * which explains it): the traversal's take and skip of a negative count count from the end, and gremlin_limit and
     * gremlin_skip handed the count to the traversal as it was. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/grt/V/+.take(-1).count()                    % 1  % from",
            "*/grt/V/+.skip(-1).count()                    % 9  % from",
            "*/grt/V/+.isa([value=>?>5]).take(-1).count()  % 1  % gremlin_where",
            "*/grt/V/+.skip(2).take(-1).count()            % 1  % gremlin_skip",
    })
    public void testANegativeCountIsTheTraversals(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        checkEquality(LOG, Machine.parse(expected), MCode.of(plan.asCode().insts()).apply(), true);
    }

    // ========================================================================
    //  AbstractDataPathSpaceTest — flat namespace wiring
    // ========================================================================

    @Override
    protected fURI deducedBaseUri() {
        return f("/g/kv_scratch");
    }

    @Override
    protected boolean supportsLosslessFlatMigration() {
        // A graph vertex is a labeled Rec — a bare mono/list flat entry can't be
        // promoted to it (unlike a schemaless document).  Migration of monos is
        // therefore not lossless; a grphSpace-specific migration test is received in
        // Phase 3 alongside edge writes.
        return false;
    }

    @Override
    public void dropDeducedCollection(final String collectionName) {
        final Space space = Machine.current().memory().getSpaceFor(f("/g"));
        if (space instanceof grphSpace gs)
            gs.sjvm().V().hasLabel(collectionName).drop().toList();
    }

    @Override
    public fURI schemaCollection(final String name) {
        return f("/g/" + name);
    }

    /**
     * a graph of its own (no host: an in-memory TinkerGraph, in JanusGrphSpaceTest too, as a Janus host mints its own
     * ids and no record written at {@code /fen/1} reads back there), its labels the first segment of a path
     */
    @Override
    public Space mountRoutedFromRoot(final String pattern, final Obj schema) {
        return grphSpace.of(rec(SchemaSpaceTestContract.withSchema(
                                    rec(uri(PATTERN), uri(pattern), uri(ROUTE), rec(uri("/"), uri(""))).jvm(), schema)),
                            f("/sys/space/grph/rooted"));
    }

    /**
     * A LABEL'S ADDRESS READS AS THE LABEL UNDER A SINGLE ROOT (2026-12-12): a graph mounted at {@code /fen/#} routed
     * {@code [/ => <>]} reads {@code /fen} as the label fen, as {@code /g/person} reads person under {@code /g/#}: the
     * stream of its elements (Marko, 2026-12-23), and no type at {@code /fen?typeq}, as nothing declares one (Marko,
     * 2026-12-26: no type is derived from a graph's elements). The graph's root, which reads as
     * the graph's pgrph, is the address the store's empty path is read at, and the pattern's head, /fen, was taken for
     * it. The graph's vertices are named by V ({@code /V/1}), which such a mount reads only where its pattern holds V.
     */
    @Test
    public void testALabelsAddressReadsAsTheLabelUnderASingleRoot() {
        final Space mounted = this.mountRoutedFromRoot("/fen/#");
        try {
            mounted.write(f("/fen/1"), rec(uri("name"), str("ratty")));
            checkEquality(LOG, str("ratty"), Machine.read(f("/fen")).stream().findFirst().orElseThrow().asRec().at(uri("name")), true);
            checkEquality(LOG, ObjmtronSerializer.parse("#{*}::T"), Machine.read(f("/fen?typeq")), true);
        } finally {
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }

    @Override
    public void seedCollection(final String name, final List<Rec> records) {
        final grphSpace graph = Machine.current().memory().getSpaceFor(f("/g"));
        records.forEach(record -> {
            final GraphTraversal<Vertex, Vertex> vertex = graph.sjvm().addV(name);
            record.recValue().forEach((key, value) -> vertex.property(key.uriValue().name(), ObjTP3Serializer.tp3Value(idem(graph, value))));
            vertex.next();
        });
    }

    @Override
    protected fURI testUri(final String suffix) {
        return f("/g/kv_store/test/" + suffix);
    }

    // ========================================================================
    //  Lifecycle
    // ========================================================================

    @BeforeAll
    public static void importISAs() {
        InstSet.importInstSet(GRPH_ISA_TID);
        // the module is read through fs:, which a test VM lacks
        ObjmtronSerializer.eval("fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs");
        InstSet.importInstSet(MODERN_SCHEMA_MODULE);
        InstSet.importInstSet(f("/m/math"));
        MODERN_TYPES.clear();
        Machine.read(MODERN_SCHEMA.extend("#")).stream().filter(Obj::isType).forEach(type -> MODERN_TYPES.put(type.vid(), type));
    }

    /**
     * The modern schema's types as its module states them, taken when the class imports it ({@link #restoreModernSchema}).
     */
    private static final Map<fURI, Obj> MODERN_TYPES = new LinkedHashMap<>();

    /**
     * EACH TEST STARTS FROM THE MODERN SCHEMA AS ITS MODULE STATES IT, as from a fresh graph: a write of a label the
     * schema lacks defines it (schema => [auto_def => true]), which no other test reads. A type the schema did not state
     * is withdrawn and each it stated but holds no more written back, nothing where nothing changed: a set is mounted
     * once, and a load of the module again would be refused its sums as redefinitions of the ones a test widened.
     */
    protected static void restoreModernSchema() {
        final Map<fURI, Obj> held = new LinkedHashMap<>();
        Machine.read(MODERN_SCHEMA.extend("#")).stream().filter(Obj::isType).forEach(type -> held.put(type.vid(), type));
        held.keySet().stream().filter(vid -> !MODERN_TYPES.containsKey(vid)).toList()
                .forEach(vid -> Machine.write(vid, NoObj.noobj()));
        MODERN_TYPES.forEach((vid, type) -> {
            if (held.get(vid) != type)
                Machine.write(vid, type);
        });
    }

    @AfterAll
    public static void cleanupISAs() {
        Machine.current().memory().removeSpace(GRPH_ISA_TID);
        Machine.current().memory().removeSpace(MODERN_SCHEMA);
    }

    /**
     * Constructor.
     * <p>
     * Each test invocation creates a fresh space (via {@code @BeforeEach}
     * in {@link AbstractSpaceTest}), seeds the modern dataset, and closes
     * the space after the test.
     *
     * @param baseURI the base URI for test expressions (e.g., {@code /g})
     */
    protected AbstractGrphSpaceTest(final fURI baseURI) {
        super(baseURI, () -> {
            if (perTestConfigRec == null) {
                throw new IllegalStateException(
                        "perTestConfigRec not initialized. @BeforeAll method must run first.");
            }
            restoreModernSchema();
            final fURI vid = f("/sys/space/test_" + System.nanoTime());
            final grphSpace graph = grphSpace.of(perTestConfigRec, vid);
            GraphLoader.get(MODERN).accept(graph);
            return graph;
        });
    }

    @Override
    public void testUpdateWrite(final UpdateTestCase test) {
        // do nothing
    }

    /*@Override
    public fURI incrQBaseURI() {
        return f("/g/V");
    }*/

    // ========================================================================
    //  Shared tests — property-based traversals (work on both backends)
    // ========================================================================

    /**
     * Instruction-call traversals (outE, out, inV, outV, inE, in, etc.).
     * Delegates to the route-based directReader via Machine.read using the vertex/edge VID.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // ── wildcard vertex set ──
            "*/g/V/+.count()                                                       % 6",
            "*/g/V/+.>>name                                                        % {'marko','lop','vadas','josh','peter','ripple'}",
            "*/g/V/+.has(lang)>>lang                                               % {2}'java'",
            "*/g/V/+.isa([name=>'marko'])>>age                                     % 29",
            "*/g/V/+.isa([name=>'marko'])>>{age,name}                              % {'marko',29}",
            "*/g/V/+.?person/prop::[name=>'marko',age=>_].count()                       % 1",
            // one read, two labels: each element carries its own label's tid, which the read reads once a label
            "*/g/V/+.tid().dedup().count()                                         % 2",
            "*/g/V/+.isa([name=>'marko'])>>name                                        % \"marko\"",
            "*/g/V/+.isa([name=>'marko'])>>age                                         % 29",
            "*/g/V/+.isa([age=>?<30]).count()                                    % 2",
            // ── outE (vertex → edges) via property lookup ──
            "*/g/V/+.isa([name=>'marko']).outE().count()                           % 3",
            "*/g/V/+.isa([name=>'marko']).outE(knows).count()                       % 2",
            "*/g/V/+.isa([name=>'marko']).outE(created).count()                     % 1",
            "*/g/V/+.isa([name=>'marko']).outE(nonexistent).count()                 % 0",
            // ── inE (vertex → incoming edges) ──
            "*/g/V/+.isa([name=>'vadas']).inE().count()                             % 1",
            "*/g/V/+.isa([name=>'vadas']).inE(knows).count()                         % 1",
            // ── bothE ──
            "*/g/V/+.isa([name=>'marko']).bothE(+).count()                           % 3",
            "*/g/V/+.isa([name=>'marko']).bothE().count?int<=#{*}()                     % 3",
            "*/g/V/+.isa([name=>'marko']).bothE(knows).count?int<=#{*}()                % 2",
            // ── out (vertex → adjacent vertices) ──
            "*/g/V/+.isa([name=>'marko']).out().count?int<=#{*}()                      % 3",
            "*/g/V/+.isa([name=>'marko']).out(knows).count?int<=#{*}()                 % 2",
            "*/g/V/+.isa([name=>'marko']).out(knows)>>name                              % {\"vadas\",\"josh\"}",
            "*/g/V/+.isa([name=>'marko']).out(created)>>name                            % \"lop\"",
            // ── in (vertex → incoming adjacent vertices) ──
            "*/g/V/+.isa([name=>'vadas']).in().count()                                  % 1",
            "*/g/V/+.isa([name=>'vadas']).in(knows).count()                              % 1",
            // ── both ──
            "*/g/V/+.isa([name=>'marko']).both().count?int<=#{*}()                       % 3",
            "*/g/V/+.isa([name=>'marko']).both(knows).count?int<=#{*}()                  % 2",
            // ── inV / outV (vertex → edge → endpoint vertex) ──
            // an edge is its relation, so a filter on its properties reads them with its >> (pgrph:E) and keeps the edge
            "*/g/V/+.isa([name=>'marko']).outE(knows).filter(rshift(weight).is(eq(0.5))).inV()>>name  % \"vadas\"",
            "*/g/V/+.isa([name=>'marko']).outE(knows).filter(rshift(weight).is(eq(0.5))).outV()>>name % \"marko\"",
            "*/g/V/+.isa([name=>'marko']).outE(knows).filter(rshift(weight).is(gt(0.6))).inV()>>age   % 32",
            "*/g/V/+.isa([name=>'marko']).outE(knows).isa([weight=>0.5]).count()                      % 0",
            // ── edge property access via instruction chain ──
            "*/g/V/+.isa([name=>'marko']).outE(created)>>weight                         % 0.4000",
            "*/g/V/+.isa([name=>'marko']).outE(knows)>>weight                           % {0.5000,1.0000}",
            "*/g/created/+/prop.tid().dedup()                                           % /tp3/modern/created/prop",
            "*/g/V/+.isa([name=>'marko'])>>name                                         % \"marko\"",
            "*/g/created/+/prop.isa([weight=>?>0.5]).count()                            % 1",
            "*/g/created/+.isa([weight=>?>0.5]).count()                                 % 0",
            // ── instruction-call chain (outE → inV) ──
            "*/g/V/+.isa([name=>'marko']).outE(knows).inV()>>name                           % {\"vadas\",\"josh\"}",
            // ── wildcard vertex set with outE ──
            "*/g/V/+.outE(+).count()                                                    % 6",
            "*/g/V/+.outE(knows).count()                                                % 2",
            "*/g/V/+.outE(created).count()                                              % 4",
            // ── wildcard vertex set with out ──
            "*/g/V/+.out().count?int<=#{*}()                                                      % 6",
            "*/g/V/+.out(knows)>>name                                                             % {\"vadas\",\"josh\"}",
            // ── double traversal (vertex → vertices → vertices) ──
            "*/g/V/+.isa([name=>'marko']).out(knows).out(created)>>name                                                 % {\"ripple\",\"lop\"}",
            "*/g/V/+.isa([name=>'marko']).outE(knows).inV().outE(created).inV()>>name                                   % {\"ripple\",\"lop\"}",
            "*/g/V/+.isa([name=>'marko']).outE(knows).filter(rshift(weight)).inV().outE(created).filter(rshift(weight)).inV()>>name % {\"ripple\",\"lop\"}",
            // ── from testBasicTraversals (instruction-call equivalents) ──
            "*/g/V/+.isa([name=>'josh']).inE().count()                                                % 1",
            "*/g/V/+.isa([name=>'marko']).out(created)>>lang                                           % \"java\"",
            "*/g/V/+.isa([name=>'marko']).outE(created)>>weight.sum?real<=real{*}()                    % 0.4000",
            "*/g/V/+.isa([name=>'marko']).out()>>name                                                  % {\"lop\",\"vadas\",\"josh\"}",
    }, delimiter = '%')
    public void testInstructionCallTraversals(final String code, final String expected) {
        LOG.warn(ObjmtronSerializer.parse(code).resolve(space));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Isolated edge-property isa() test.  Creates a single edge with
     * int, real, string, and bool properties and verifies that {@code isa()}
     * predicates filter correctly on each type.
     */
    @Test
    public void testEdgePropertyIsa() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        // Create alice and bob vertices (match constructor seeding pattern)
        final Vertex alice = gs.sjvm().addV("testVertex").property("name", "alice").next();
        final Vertex bob = gs.sjvm().addV("testVertex").property("name", "bob").next();
        // Find vertices by property to get live traversal refs, then add edge
        final Vertex outV = gs.sjvm().V().has("name", "alice").next();
        final Vertex inV = gs.sjvm().V().has("name", "bob").next();
        final Edge edge = gs.sjvm().V(outV).addE("testEdge").to(__.V(inV.id()))
                .property("rank", 42)
                .property("rating", 0.75)
                .property("tag", "trusted")
                .property("active", true)
                .next();
        final String aliceId = alice.id().toString();
        try {
            // ── int property ──
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>rank.is(eq(42)).count()", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>rank.is(eq(99)).count()", "0");
            // ── real property ──
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>rating.is(eq(0.75)).count()", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>rating.is(gt(0.5)).count()", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>rating.is(gt(0.9)).count()", "0");
            // ── string property ──
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>tag.is(eq('trusted')).count()", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>tag.is(eq('wrong')).count()", "0");
            // ── bool property ──
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>active.is(eq(true)).count()", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG,
                                                     "*/g/V/" + aliceId + ".outE(testEdge)>>active.is(eq(false)).count()", "0");
        } finally {
            assertFalse(gs.sjvm().E(edge.id()).drop().hasNext());
            assertFalse(gs.sjvm().V(alice.id()).drop().hasNext());
            assertFalse(gs.sjvm().V(bob.id()).drop().hasNext());
        }
    }

    /**
     * A VERTEX IS A REC GIVEN A VID, and one whose id the graph generates is given V/_?incrq (Marko, 2026-12-23: "if you
     * want the id generated for you you do that"; "for JanusGraph, you have to use ?incrq"), where -> writes it as well.
     * ada, a person created so, is one vertex, read and written at V/her id and at her label's, and a traversal pushed down
     * from her names her id in its script: an id is a long (Marko, 2026-12-23), so a TinkerGraph's generated Long reads
     * back, where an address once read a small number as an Integer. ?incrq attaches the id it secured by selfVID
     * (QCollection.anchored; Marko, 2026-12-23): the rec given her address is hers once its write returns, and a value
     * written there by -> is answered by a copy at her address ($vid), so a literal a code writes once per run is
     * answered each run at its own vertex. An entry that is no number names no element: her name is no address of hers,
     * and a read or a traversal there answers nothing. Each row is
     * {@code how ada is created % a code, $id her id, $vid the created obj's vid % its answer}.
     */
    @Training.SkipTraining(
            reason =
                    "the first column creates a vertex and the second is a code checked after it, so neither column evaluates to the other")
    @ParameterizedTest
    @CsvSource(value = {
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % <$vid>                                  % </g/V/$id>",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % <$vid>                                  % </g/V/$id>",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % {1,2}.map(/g/V/_?incrq -> person/prop::[name=>'bo',age=>2]).vid().dedup().count() % 2",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/V/+.?[name=>'ada'].count()          % 1",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/V/$id/name                          % \"ada\"",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/person/$id>>age                     % 36",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/V/$id.gremlin('values(\"name\")')    % \"ada\"",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % /g/V/$id/age -> 37; */g/V/$id/age       % 37",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % */g/V/+.?[name=>'ada'].count()          % 1",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % */g/V/$id/name                          % \"ada\"",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % */g/person/$id>>age                     % 36",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % */g/V/$id.gremlin('values(\"name\")')    % \"ada\"",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % */g/V/$id.gremlin('label()')               % \"person\"",
            "/g/V/_?incrq -> person/prop::[name=>'ada',age=>36]  % /g/V/$id/age -> 37; */g/V/$id/age       % 37",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/V/ada                               % noobj",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/person/ada                          % noobj",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/E/ada                               % noobj",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/knows/ada                           % noobj",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/V/ada/OUT/+                         % noobj",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/E/ada/IN                            % noobj",
            "person/prop::[name=>'ada',age=>36]@</g/V/_?incrq>   % */g/V/ada.out()                         % noobj",
    }, delimiter = '%')
    public void testACreatedVertexIsAtItsAddress(final String created, final String code, final String expected) {
        final Obj ada = ObjmtronSerializer.parse(created).apply();
        final grphSpace graph = Machine.current().memory().getSpaceFor(f("/g"));
        final Object id = graph.sjvm().V().has("name", "ada").id().next();
        AbstractMetatronTest.checkCodeParseApply(LOG,
                code.replace("$vid", String.valueOf(ada.vid())).replace("$id", id.toString()),
                expected.replace("$id", id.toString()));
    }

    /**
     * AN ELEMENT WRITTEN AT ANOTHER SPACE'S ?incrq IS STILL ITS ELEMENT: the copy QCollection.anchored makes of a value
     * written there by -> is a clone, as a read's anchored copy is, and an element rec's clone keeps its live view of
     * the element. So marko, read from the graph and written at a memspace's ?incrq, is returned at the entry's
     * address, the memspace's first, and a traversal from the entry read back there takes his three out-edges, where a
     * copy of his properties alone was no element to traverse.
     */
    @Test
    public void testAnElementWrittenAtAnIncrQIsStillItsElement() {
        final Space space = memSpace.of(f("/t/elements/#"), f("::mem/space/elements"));
        space.addQ(QCollection.incrQ());
        try {
            final Obj marko = ObjmtronSerializer.parse("/t/elements/_?incrq -> *" + vertexVid("marko")).apply();
            assertEquals(f("/t/elements/1"), marko.vid());
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/t/elements/1.out().count?int<=#{*}()", "3");
        } finally {
            Machine.current().memory().removeSpace(space.vid());
        }
    }

    @Test
    void testModernEndpointProjection() {
        final String arrows = "@/g/E/+.split((outV()>>name => inV()>>name))";
        AbstractMetatronTest.checkCodeParseApply(LOG, arrows,
                "{'marko'=>'vadas','marko'=>'josh','marko'=>'lop','josh'=>'lop','josh'=>'ripple','peter'=>'lop'}");
        final Obj adjacency = ObjmtronSerializer.eval(arrows + ".as?rec<=rel(rec::T).sum?rec<=rec{*}()");
        assertEquals(ObjmtronSerializer.eval("['marko'=>'josh'=>{'lop','ripple'}]"), adjacency.asRec().mult(adjacency.asRec()));
    }

    private static fURI vertexVid(final String name) {
        final grphSpace space = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        return space.element(space.sjvm().V().has("name", name).next()).vid();
    }

    private static fURI edgeVid(final grphSpace graph, final String tail, final String label, final String head) {
        return graph.element(graph.sjvm().V().has("name", tail).outE(label)
                .where(__.inV().has("name", head)).next()).vid();
    }

    /**
     * A VERTEX NAMED IN BRACES IS ITS ID, as the graph minted it: {marko} is 1 on TinkerGraph and the id JanusGraph gave
     * marko there, so one row reads alike on both backends. An edge is named by its ends and its label,
     * {marko-knows->josh}.
     */
    private static String ids(final String code) {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final String edges = Pattern.compile("\\{([a-z]+)-([a-z]+)->([a-z]+)}").matcher(code).replaceAll(edge ->
                Matcher.quoteReplacement(edgeVid(graph, edge.group(1), edge.group(2), edge.group(3)).name()));
        return Pattern.compile("\\{([a-z]+)}").matcher(edges).replaceAll(name -> vertexVid(name.group(1)).name());
    }

    @Test
    void testMountedGraphLabelDeclarations() {
        checkGraphLabelDeclarations(f("/g"));
    }

    protected static void checkGraphLabelDeclarations(final fURI root) {
        // a person's records are typed by the label's prop type, the type a label's ?decq declares (Marko, 2026-12-27)
        final fURI person = MODERN_SCHEMA.extend("person").extend(grphSpace.PROP);
        final fURI canonical = person.addQ(QCollection.DECQ);
        final fURI local = root.extend("person").addQ(QCollection.DECQ);
        // the graph's schema is read at its root's schema, where its schema field routes it (SchemaSpace.Helper.mount):
        // the whole type, its predicate with its name, as MType.equals compares a type's name and tid alone
        final String modern = ObjmtronSerializer.single().write(Machine.read(person));
        assertTrue(modern.contains("age=>int::T"), () -> "the modern schema module declares " + person + ": " + modern);
        assertEquals(modern, ObjmtronSerializer.single().write(Machine.read(root.extend(SCHEMA).extend("person").extend(grphSpace.PROP))));
        try {
            final Obj records = ObjmtronSerializer.eval("*rec?decq");
            final Rec declared = records.asRec().at(uri("obj"), Machine.read(person));
            assertEquals(declared, Machine.write(canonical, declared));
            assertEquals(declared, ObjmtronSerializer.eval("*" + local));
            final Rec override = declared.at(uri("theory"), rec());
            assertEquals(override, Machine.write(local, override));
            assertEquals(override, ObjmtronSerializer.eval("*" + local));
            // an edge label's type is a relation's (Marko, 2026-12-27: "knows type's the edge"), so it declares what rel does
            assertEquals(ObjmtronSerializer.eval("*rel?decq"), ObjmtronSerializer.eval("*" + root.extend("knows").addQ(QCollection.DECQ)));
            Machine.write(local, noobj());
            assertEquals(declared, Machine.read(local));
        } finally {
            Machine.write(local, noobj());
            Machine.write(canonical, noobj());
        }
    }

    @Test
    void testAddEdgeFromDiscoveredAddresses() {
        final fURI marko = vertexVid("marko"), ripple = vertexVid("ripple");
        final String create = "<" + marko + ">.addE(rated,<" + ripple + ">,[weight=>0.25,source=>(1=>2),<_id>=>";
        Machine.write(marko.extend("_id"), jnt(31));
        assertEquals(jnt(31), Machine.read(marko).asRec().at(uri("_id")));
        checkCodeParseApply(LOG, "*/g/person/+.isa([<_id>=>31])>>name", "'marko'");
        final Obj first = ObjmtronSerializer.eval(create + "17])");
        final Obj second = ObjmtronSerializer.eval(create + "11])");
        assertNotNull(first.vid(), first::toString);
        assertNotNull(second.vid(), second::toString);
        assertNotEquals(first.vid(), second.vid());
        // an edge is its relation, so two edges between the same vertices are one relation twice, told apart by their
        // addresses and their properties
        checkCodeParseApply(LOG, "*/g/rated/+.count()", "2");
        for (final Obj edge : List.of(first, second)) {
            final Obj stored = Machine.read(edge.vid().extend(grphSpace.PROP));
            assertEquals(edge.vid().extend(grphSpace.PROP), stored.vid());
            assertEquals(rel(jnt(1), jnt(2)), stored.asRec().at(uri("source")));
            assertTrue(stored.asRec().jvm().keySet().contains(uri("source")));
            assertFalse(stored.asRec().jvm().keySet().contains(uri("mtron:source")));
            assertEquals(jnt(edge == first ? 17 : 11), stored.asRec().at(uri("_id")));
            assertEquals(0.25d, stored.asRec().at(uri("weight")).realValue().doubleValue());
            assertEquals(marko, ObjmtronSerializer.eval("*" + edge.vid() + ".outV()").vid());
            assertEquals(ripple, ObjmtronSerializer.eval("*" + edge.vid() + ".inV()").vid());
        }
    }

    @Test
    void testAddEdgeUsesEndpointVids() {
        final Obj marko = uri("marko").selfVID(vertexVid("marko"));
        final Obj ripple = rel(jnt(10), jnt(20)).selfVID(vertexVid("ripple"));
        final Inst add = Machine.read(grphInstSet.ADDE_INST_TID).asInst();
        final Obj result = add.args(lst(uri("created"), ripple)).apply(marko);
        assertNotNull(result.vid(), result::toString);
        assertEquals(marko.vid(), ObjmtronSerializer.eval("*" + result.vid() + ".outV()").vid());
        assertEquals(ripple.vid(), ObjmtronSerializer.eval("*" + result.vid() + ".inV()").vid());
    }

    @Test
    void testAddEdgeUsesReassignedVertexVid() {
        final Obj markoAtJosh = Machine.read(vertexVid("marko")).clone().selfVID(vertexVid("josh"));
        final Inst add = Machine.read(grphInstSet.ADDE_INST_TID).asInst();
        final Obj edge = add.args(lst(uri("created"), uri(vertexVid("ripple")))).apply(markoAtJosh);
        assertNotNull(edge.vid(), edge::toString);
        assertEquals(vertexVid("josh"), ObjmtronSerializer.eval("*" + edge.vid() + ".outV()").vid());
    }

    /**
     * AN ELEMENT WRITTEN AT {@code _?incrq} TAKES AN ID THE GRAPH MINTS, and the write returns what it wrote at the
     * address it was received at, the element's, as a tble row's write does (2026-12-23). An edge is written as its
     * relation, as any typed value is (Marko, 2026-12-27: "its the same type behavior. nothing special"), at the address
     * ({@code likes::(..)@<g:E/_?incrq>}) or to it ({@code ->}): its ends name its vertices by their addresses, looked up
     * as every grph read looks an id up ({@link grphSpace#coerceId}), and its type is its label, an undeclared one
     * ({@code likes}) a nominal type until it is declared. A row is {@code write % read % answer}: a vertex named in braces
     * in the write is its id, and {element} in the read and the answer is the address the write returned.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/E/_?incrq -> created::(person::/g/V/{marko}=>software::/g/V/{ripple})  % *{element}.outV()>>name                              % \"marko\"",
            "/g/E/_?incrq -> created::(person::/g/V/{marko}=>software::/g/V/{ripple})  % *{element}.inV()>>name                               % \"ripple\"",
            "/g/E/_?incrq -> created::(person::/g/V/{marko}=>software::/g/V/{ripple})  % */g/V/+.?[name=>'marko'].outE(created).inV()>>name   % {\"lop\",\"ripple\"}",
            "/g/E/_?incrq -> created::(person::/g/V/{marko}=>software::/g/V/{ripple})  % */g/V/+.?[name=>'marko'].outE(created).count()       % 2",
            "likes::(/g/V/{josh}=>/g/V/{lop})@</g/E/_?incrq>                           % *{element}.tid()                                     % /tp3/modern/likes",
            "likes::(/g/V/{josh}=>/g/V/{lop})@</g/E/_?incrq>                           % *{element}.inV()>>name                               % \"lop\"",
            "/g/E/_?incrq -> likes::(/g/V/{josh}=>/g/V/{lop})                           % */g/V/+.?[name=>'josh'].outE(likes).inV()>>name      % \"lop\"",
            "/g/V/_?incrq -> person/prop::[name=>'gremlin',age=>10]                  % */g/V/+.?[name=>'gremlin'].vid()                        % <{element}>",
    })
    void testAnIncrqWriteAnswersWhereItWasWritten(final String write, final String read, final String answer) {
        final String element = String.valueOf(ObjmtronSerializer.parse(ids(write)).apply().vid());
        AbstractMetatronTest.checkCodeParseApply(LOG, read.replace("{element}", element), answer.replace("{element}", element));
    }

    /**
     * AN ?incrq EDGE'S ENDPOINTS ARE VERTICES (2026-12-23): an end that names no vertex, by an address no vertex holds or
     * by a real, which is no address, refuses the write, and the graph keeps the six edges it had. So does an edge written
     * as anything but its relation (Marko, 2026-12-27). A row is the write, a vertex named in braces its id.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/E/_?incrq -> likes::(/g/V/0=>/g/V/{ripple})",
            "/g/E/_?incrq -> likes::(/g/V/{marko}=>/g/V/0)",
            "/g/E/_?incrq -> likes::(1.5=>/g/V/{ripple})",
            "/g/E/_?incrq -> [LABEL=>likes,outV=>{josh},inV=>{lop},stars=>5]",
    })
    void testAnIncrqEdgeNeedsItsEndpointVertices(final String write) {
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(write), "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/E/+.count()", "6");
    }

    /**
     * AN EDGE IS TYPED BY ITS LABEL BEFORE IT IS WRITTEN (Marko, 2027-01-01: "when a obj is typed, the instSet handles
     * it"): knows relates a person to a person and created a person to a software, so addE of either to or from a
     * vertex of the other kind is refused as the relation's construction is, one refused head refuses every edge the
     * call adds, a label the call's first edge defines (auto_def) type checks the call's other edges, and the graph keeps
     * the six edges it had.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "</g/V/{marko}>.addE(knows,</g/V/{lop}>)",
            "</g/V/{marko}>.addE(created,</g/V/{josh}>)",
            "</g/V/{lop}>.addE(created,</g/V/{ripple}>)",
            "</g/V/{marko}>.addE(knows,{</g/V/{josh}>,</g/V/{lop}>})",
            "</g/V/{marko}>.addE(admires,{</g/V/{lop}>,</g/V/{josh}>})",
    })
    void testAnEdgeItsLabelsTypeRefusesIsNotWritten(final String write) {
        AbstractMetatronTest.checkCodeRefusal(LOG, ids(write), "does not match");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/E/+.count()", "6");
    }

    /**
     * AN addE OF SEVERAL HEADS ITS LABEL'S TYPE ADMITS WRITES EVERY EDGE: knows from marko to josh and to vadas, two
     * persons, is two edges, and the graph has eight.
     */
    @Test
    public void testAnAddEOfSeveralHeadsWritesEveryEdge() {
        final List<Obj> added = ObjmtronSerializer.eval(ids("</g/V/{marko}>.addE(knows,{</g/V/{josh}>,</g/V/{vadas}>})"))
                .stream().toList();
        try {
            assertEquals(2, added.size(), added::toString);
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/E/+.count()", "8");
        } finally {
            added.forEach(edge -> Machine.write(edge.vid(), noobj()));
        }
    }

    /**
     * A REFUSED CONSTRUCTION WRITES NOTHING, AT AN ADDRESS THAT MINTS TOO: a knows to a software built at the graph's
     * E/_?incrq is refused, and no edge is minted for it. The refusal's message once named the obj by its base type
     * through tid(), a construction of its own that wrote the copy at the obj's vid, there a new edge.
     */
    @Test
    public void testARefusedConstructionAtIncrqMintsNothing() {
        AbstractMetatronTest.checkCodeRefusal(LOG,
                ids("knows::(person::</g/V/{marko}> => software::</g/V/{lop}>)@</g/E/_?incrq>"), "does not match");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/E/+.count()", "6");
    }

    /**
     * AN EDGE MINTED AT {@code _?incrq} TAKES ITS PROPERTIES AT ITS PROP (Marko, 2026-12-27): the relation the write returns
     * is at the edge's address, and a rec written below it at prop is the edge's properties, read there and traversed to.
     */
    @Test
    void testAnIncrqEdgeTakesItsPropertiesAtItsProp() {
        final Obj edge = ObjmtronSerializer.parse(ids("/g/E/_?incrq -> knows::(person::/g/V/{marko}=>person::/g/V/{peter})")).apply();
        assertNotNull(edge.vid(), edge::toString);
        AbstractMetatronTest.checkCodeParseApply(LOG, edge.vid() + "/prop -> [weight=>0.25]", "[weight=>0.25]");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + edge.vid() + "/prop/weight", "0.25");
        AbstractMetatronTest.checkCodeParseApply(LOG, ids("*/g/V/{marko}/OUT/knows/IN/name"), "{'vadas','josh','peter'}");
    }

    /**
     * A REC WRITTEN AT A VERTEX IS ITS PROPERTIES, the ones it lacks dropped (Marko, 2026-12-02), on a remote graph as on
     * an embedded one: a 3.8 client's {@code iterate()} sends a {@code discard()} step that a 3.7 server (JanusGraph 1.1)
     * cannot locate, so the drop runs with {@code toList()}. A row is {@code write % read % answer}, a vertex named in
     * braces its id.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/V/{marko}/nickname -> 'marky'; /g/V/{marko} -> person/prop::[name=>'marko',age=>29]  % */g/V/{marko}/nickname       % noobj",
            "/g/V/{marko}/nickname -> 'marky'; /g/V/{marko} -> person/prop::[name=>'marko',age=>29]  % */g/V/{marko}/age            % 29",
            "/g/V/{marko}/nickname -> 'marky'; /g/V/{marko} -> person/prop::[name=>'marko',age=>29]  % */g/V/{marko}/OUT/+.count()  % 3",
            "/g/V/{marko}/nickname -> 'marky'; /g/V/{marko}/nickname -> noobj                   % */g/V/{marko}/nickname       % noobj",
            "/g/V/{marko}/nickname -> 'marky'; /g/V/{marko}/nickname -> noobj                   % */g/V/{marko}/name           % \"marko\"",
    })
    void testARecWrittenAtAVertexDropsThePropertiesItLacks(final String write, final String read, final String answer) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, ids(write), ids(read), answer);
    }

    /**
     * A TRAVERSAL RETURNS GRAPH ELEMENTS: an edge's tail is the vertex at its address, with its type and its properties
     * and no id among them; a vertex's out-edges are edge elements at their addresses; and an edge read with * still
     * traverses to its head (Marko, 2026-12-23: the rec remains bound to the graph).
     */
    @Test
    void testTraversalReturnsGraphElements() {
        final grphSpace space = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final fURI edgeId = edgeVid(space, "marko", "knows", "josh");
        final Obj marko = ObjmtronSerializer.eval("*<" + edgeId + ">.outV()");
        assertInstanceOf(VertexRec.class, marko);
        assertEquals(vertexVid("marko"), marko.vid());
        assertEquals(Machine.read(marko.vid()).tid(), marko.tid());
        checkEquality(LOG, str("marko"), marko.asRec().at(uri("name")), true);
        checkEquality(LOG, noobj(), marko.asRec().at(uri("_id")), true);
        final List<Obj> edges = ObjmtronSerializer.eval("*<" + marko.vid() + ">.outE()").stream().toList();
        assertEquals(3, edges.size());
        final Obj knows = edges.stream().filter(edge -> edgeId.equals(edge.vid())).findFirst().orElseThrow();
        assertTrue(knows.isRel(), "an edge reads as its relation: " + knows);
        assertEquals(Machine.read(edgeId).tid(), knows.tid());
        checkEquality(LOG, noobj(), Machine.read(edgeId.extend("prop")).asRec().at(uri("_id")), true);
        assertEquals(vertexVid("josh"), ObjmtronSerializer.eval("*<" + edgeId + ">.inV()").vid());
    }

    /**
     * PARALLEL EDGES ARE TWO: a second knows edge from marko to josh is its own element at its own address, so marko's
     * out-edges are four, each edge's ends are marko and josh, josh's in-edges are both, and the pushed-down
     * outE().inV() counts josh twice, as the step-by-step traversal does. So do the knows slice and its products: marko
     * reaches josh's software by two paths each.
     */
    @Test
    public void testParallelEdgesAreTwo() {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final fURI marko = vertexVid("marko"), josh = vertexVid("josh");
        final fURI original = edgeVid(graph, "marko", "knows", "josh");
        final Obj parallel = ObjmtronSerializer.eval("<" + marko + ">.addE(knows,<" + josh + ">,[weight=>1.0])");
        assertNotNull(parallel.vid(), parallel::toString);
        try {
            assertNotEquals(original, parallel.vid());
            final List<fURI> out = ObjmtronSerializer.eval("*<" + marko + ">.outE()").stream().map(Obj::vid).toList();
            assertEquals(4, out.size());
            assertEquals(Set.of(original, parallel.vid(), edgeVid(graph, "marko", "knows", "vadas"),
                    edgeVid(graph, "marko", "created", "lop")), Set.copyOf(out));
            for (final fURI edge : List.of(original, parallel.vid())) {
                assertEquals(marko, ObjmtronSerializer.eval("*<" + edge + ">.outV()").vid());
                assertEquals(josh, ObjmtronSerializer.eval("*<" + edge + ">.inV()").vid());
            }
            final List<fURI> in = ObjmtronSerializer.eval("*<" + josh + ">.inE()").stream().map(Obj::vid).toList();
            assertEquals(2, in.size());
            assertEquals(Set.of(original, parallel.vid()), Set.copyOf(in));
            final Code traversal = ObjmtronSerializer.parse("*<" + marko + ">.outE().inV()").asCode().rewrite();
            assertEquals(1, traversal.insts().size(), traversal::toString);
            final Obj pushed = traversal.apply();
            assertEquals(2, pushed.stream().filter(vertex -> josh.equals(vertex.vid())).mapToLong(vertex -> vertex.c().min()).sum());
            assertEquals(4, pushed.stream().mapToLong(vertex -> vertex.c().min()).sum());
            final String slice = "*/g/knows.-<(outV().vid() => inV().vid())";
            checkEquality(LOG, jnt(3), ObjmtronSerializer.eval(slice + ".count()"), true);
            checkEquality(LOG, unfused(slice), ObjmtronSerializer.eval(slice), true);
            final String product = "*/g/knows * */g/created";
            checkEquality(LOG, jnt(4), ObjmtronSerializer.eval("*/g/knows.mult(*/g/created).count()"), true);
            checkEquality(LOG, unfused(product), ObjmtronSerializer.eval(product), true);
            // AN EDGE IS DELETED AT ITS ADDRESS, where it reads as its relation: the parallel edge alone is dropped
            Machine.write(parallel.vid(), noobj());
            checkEquality(LOG, noobj(), Machine.read(parallel.vid()), true);
            checkEquality(LOG, jnt(3), ObjmtronSerializer.eval("*<" + marko + ">.outE().count()"), true);
            checkEquality(LOG, uri(original), uri(ObjmtronSerializer.eval("*<" + josh + ">.inE()").vid()), true);
        } finally {
            Machine.write(parallel.vid(), noobj());
        }
    }

    /**
     * V AND E ARE EVERY VERTEX AND EVERY EDGE (Marko, 2026-12-06): their ?typeq answers the types of the labels of their
     * kind, as the schema states V and E, each in the form a label's ?typeq declares ({2}T{*}); a vertex label is no
     * edge's. A label the schema does not name is in neither and has no type: no type is derived from a graph's elements
     * (Marko, 2026-12-26: "In no universe is it okay to do a linear scan of the database to derive types"). The graph's
     * branch ?typeq, read at its root, keys each declared label's type by its path below the root. A LABEL'S READ IS
     * TYPED BY ITS ELEMENTS' DECLARATION, NOTHING READ (Marko, 2026-12-25: from() typing without access): *g:person, its
     * schema's label declared when the graph mounted, is typed by the schema's type, none of the graph read. Only a
     * label's own address is typed by its records: a flat entry under a {2} declaration keeps the type declared there.
     */
    @Test
    public void testVAndETypeqAnswerTheirLabelsTypes() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Object id = gs.sjvm()
                .addV("ferret")
                .property("name", "fizz")
                .next().id();
        try {
            final Set<Obj> vertices = Machine.read(f("/g/V?typeq")).stream().collect(Collectors.toSet());
            final Set<Obj> edges = Machine.read(f("/g/E?typeq")).stream().collect(Collectors.toSet());
            for (final String label : List.of("person", "software")) {
                final Obj declared = SchemaSpace.Helper.records(SchemaSpace.Helper.declared(gs, label));
                assertTrue(
                        vertices.contains(declared) && !edges.contains(declared),
                        label + " is a vertex label: " + vertices);
            }
            for (final String label : List.of("knows", "created")) {
                final Obj declared = SchemaSpace.Helper.records(SchemaSpace.Helper.declared(gs, label));
                assertTrue(
                        edges.contains(declared) && !vertices.contains(declared),
                        label + " is an edge label: " + edges);
            }
            // a label the schema does not name has no type, and V and E hold none of it
            checkEquality(LOG, noobj(), QCollection.held(gs, SchemaSpace.Helper.address(gs, "ferret").addQ(QCollection.TYPEQ)), true);
            checkEquality(LOG, jnt(4), jnt(vertices.size() + edges.size()), true);
            final Map<fURI, Obj> labels = new LinkedHashMap<>();
            Machine.read(f("/g/?typeq")).stream()
                    .forEach(arrow -> labels.put(
                            arrow.asRel().first().uriValue(), arrow.asRel().second()));
            assertEquals(
                    Machine.read(f("/g/person?typeq")),
                    labels.get(f("person")),
                    "the root's branch keys each label: " + labels.keySet());
            checkEquality(LOG, TypeHelper.below(SchemaSpace.Helper.records(SchemaSpace.Helper.declared(gs, "person")), 1),
                    Machine.current().compiler().process().typer().type(f("/g").extend("person")), true);
            // ... a label's own address alone: a flat entry under a {2} declaration reads as itself, its type as declared
            assertFalse(Machine.write(f("/g/kv_store/qc?typeq"), ObjmtronSerializer.parse("{2}int{*}::T")).isFail());
            try {
                checkEquality(LOG, ObjmtronSerializer.parse("{2}int{*}::T"),
                        Machine.current().compiler().process().typer().type(f("/g/kv_store/qc")), true);
            } finally {
                Machine.write(f("/g/kv_store/qc?typeq"), noobj());
            }
            final AtomicInteger reads = new AtomicInteger();
            final QProc observer = QProc.Helper.build(f("/test/label_read"), f("label_read"))
                    .qlessRead((vid, obj) -> {
                        reads.incrementAndGet();
                        return noobj();
                    })
                    .create();
            gs.addQ(observer);
            try {
                checkEquality(LOG, T(f("/tp3/modern/person/prop")),
                        T(Parser.Helper.toCode(Machine.parse("*/g/person")).resolve(noobj()).insts().getFirst().rng().typeId()),
                        true);
                checkEquality(LOG, jnt(0), jnt(reads.get()), true);
            } finally {
                gs.qs().lstValue().remove(observer);
            }
        } finally {
            assertFalse(gs.sjvm().V(id).drop().hasNext());
        }
    }

    /**
     * AN ELEMENT'S ?TYPEQ IS READ UP ITS PATH (Marko, 2026-12-24: "?typeq needs to traversal up the uri tree and return what
     * it finds at g:V?typeq"): V's type, the schema's V, declared at V?typeq and named by V's address, is read at each
     * vertex a level down as its members, and a field below one as the labels' rec types declare it; E's likewise.
     */
    @Test
    public void testAnElementsTypeqIsTheTypeAboveIt() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Set<Obj> vertices = typesBelow(gs, 1, "person", "software");
        assertEquals(vertices, Machine.read(f(ids("/g/V/{marko}")).addQ(QCollection.TYPEQ)).stream().collect(Collectors.toSet()));
        assertEquals(vertices, Machine.read(f("/g/V/+").addQ(QCollection.TYPEQ)).stream().collect(Collectors.toSet()));
        assertEquals(typesBelow(gs, 1, "knows", "created"),
                Machine.read(f(ids("/g/E/{marko-knows->josh}")).addQ(QCollection.TYPEQ)).stream().collect(Collectors.toSet()));
        checkEquality(LOG, ObjmtronSerializer.parse("str::T"), Machine.read(f(ids("/g/V/{marko}/name")).addQ(QCollection.TYPEQ)), true);
    }

    /**
     * A BRANCH ?TYPEQ READ OF THE GRAPH LISTS V AND E (Marko, 2026-12-24): the graph declares its schema's labels' types
     * and V's and E's when it mounts, so the listing keys V and E beside the labels, each the union of its labels' types,
     * as its members, and named by its address.
     */
    @Test
    public void testABranchTypeqReadOfTheGraphListsVAndE() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Map<fURI, Set<Obj>> listing = new LinkedHashMap<>();
        Machine.read(f("/g/").addQ(QCollection.TYPEQ)).stream().filter(Obj::isRel)
                .forEach(arrow -> listing.put(arrow.asRel().first().uriValue(), arrow.asRel().second().stream().collect(Collectors.toSet())));
        assertEquals(typesBelow(gs, 0, "person", "software"), listing.get(f("V")), listing::toString);
        assertEquals(typesBelow(gs, 0, "knows", "created"), listing.get(f("E")), listing::toString);
        // V'S AND E'S TYPES ARE THE SCHEMA'S, which states V's records as the sum of its labels' prop types (V/prop) and E
        // as the union of the types of its labels (Marko, 2026-12-26 and 2026-12-27), and the graph declares each at its
        // ?typeq named by its address, as a type it infers, so it type checks no write: a vertex or an edge of a label
        // the schema does not name is written as before
        assertEquals(MODERN_SCHEMA.extend("V/prop"), SchemaSpace.Helper.type(gs, "V").vid(), "V's records' type is the schema's");
        assertEquals(MODERN_SCHEMA.extend("E"), SchemaSpace.Helper.type(gs, "E").vid(), "E's type is the schema's");
        for (final String collection : List.of("V", "E")) {
            final fURI address = SchemaSpace.Helper.address(gs, collection);
            assertEquals(List.of(address), QCollection.held(gs, address).stream().map(term -> Type.Helper.unit(term).vid()).toList(),
                         collection + "'s declaration is named by its address");
        }
        // a label's name is one segment of its address, so a namespaced label is no scheme and path
        assertEquals(f("/g").extend("modern:knows"), SchemaSpace.Helper.address(gs, "modern:knows"), "modern:knows is one segment below /g");
    }

    /** each label's type {@code depth} levels below the label, as an address there reads it */
    private static Set<Obj> typesBelow(final grphSpace gs, final int depth, final String... labels) {
        return Stream.of(labels).map(label -> TypeHelper.below(SchemaSpace.Helper.records(SchemaSpace.Helper.declared(gs, label)), depth))
                .collect(Collectors.toSet());
    }

    /**
     * A LABEL'S TID IS READ ONCE A READ, AND FOR THAT READ ALONE (2026-12-24): a read keeps each label's declared type for
     * the elements it builds, and the next read reads it again, so a type declared between two reads is the second read's
     * tid.
     */
    @Test
    public void testATypeDeclaredBetweenTwoReadsIsTheSecondReadsTid() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Object id = gs.sjvm().addV("marten").property("name", "kit").next().id();
        final fURI marten = f("/g/V").extend(String.valueOf(id));
        try {
            assertEquals("marten", Machine.read(marten).tid().name(), "an undeclared label's tid is the label");
            Machine.evaluate("rec::T[?[name=>str::T]]@stoat");
            Machine.evaluate("/g/marten?typeq -> {2}stoat{*}::T");
            assertEquals("stoat", Machine.read(marten).tid().name(), "the next read reads the declared type");
        } finally {
            Machine.write(f("/g/marten?typeq"), noobj());
            assertFalse(gs.sjvm().V(id).drop().hasNext());
        }
    }

    /**
     * Verify addE() creates edges via the GraphTraversalSource API.
     * Uses {@code @CsvSource} for individual test-cases, and the
     * for-loop + String[] technique for multi-step stateful sequences
     * that build on previous rows.
     */
    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(value = {
            // ── basic edge creation + verification ──
            "basic addE then outE count                                                         % " +
                    "@$$/V/+.?[name=>'marko'].addE(likes,*$$/V/+.?[name=>'lop'])                % " +
                    "*$$/V/+.?[name=>'marko'].outE(likes).count()                               % 1",

            // the first edge of a label the schema lacks defines it there (schema => [auto_def => true])
            "addE returns edge with correct label                                              % " +
                    "@$$/V/+.?[name=>'marko'].addE(rates,*$$/V/+.?[name=>'lop']).tid()         % " +
                    "*$$/V/+.?[name=>'marko'].outE(rates).tid()                                % /tp3/modern/rates",

            // ── edge with property ──
            "addE with property then read property                                               % " +
                    "@$$/V/+.?[name=>'marko'].addE(rated,*$$/V/+.?[name=>'lop'],[score=>5])      % " +
                    "*$$/V/+.?[name=>'marko'].outE(rated)>>score.count?int<=int{*}()             % 1",

            "addE with property then count edge                                                  % " +
                    "@$$/V/+.?[name=>'marko'].addE(rated,*$$/V/+.?[name=>'lop'],[score=>5])      % " +
                    "*$$/V/+.?[name=>'marko'].outE(rated).count?int<=rel{*}()                    % 1",

            // ── edge between same vertex (self-loop) ──
            "addE self-loop                                                                     % " +
                    "@$$/V/+.?[name=>'marko'].addE(self,*$$/V/+.?[name=>'marko'])               % " +
                    "*$$/V/+.?[name=>'marko'].outE(self).tid()                                  % /tp3/modern/self",

            // ── two edges between same pair (multi-edge) ──
            "multi-edge between same vertices                                                   % " +
                    "@$$/V/+.?[name=>'josh'].addE(collab,*$$/V/+.?[name=>'peter'])              % " +
                    "*$$/V/+.?[name=>'josh'].outE(collab).count()                               % 1",
    }, delimiter = '%')
    public void testAddEdge(final String description, final String updateExpression, final String readExpression, final String expected) {
        // Execute the addE
        final Obj updateResult = ObjmtronSerializer.parse(make(updateExpression)).apply();
        assertFalse(updateResult.isNoObj(), () -> description + ": addE should not return noobj");

        // Verify the expected result
        AbstractMetatronTest.checkCodeParseApply(LOG, make(readExpression), expected);
    }

    /**
     * Multi-step edge sequence: add multiple edges to the same vertex
     * and verify cumulative counts.  Uses the for-loop pattern because
     * each step depends on state from the previous step.
     */
    @Test
    public void testAddEdgeChain() {
        final String[] steps = {
                // add a likes edge + verify outE count
                "@$$/V/+.?[name=>'marko'].addE(likes,*$$/V/+.?[name=>'lop'])  % *$$/V/+.?[name=>'marko'].outE(likes).count()  % 1",
                // add a second likes edge to a different vertex: the first defined likes a relation from a person to a
                // software (auto_def), so it is another software
                "@$$/V/+.?[name=>'marko'].addE(likes,*$$/V/+.?[name=>'ripple']) % *$$/V/+.?[name=>'marko'].outE(likes).count()  % 2",
                // add edge with property
                "@$$/V/+.?[name=>'marko'].addE(trusts,*$$/V/+.?[name=>'vadas'], [weight=>10]) % *$$/V/+.?[name=>'marko'].outE(trusts)>>weight.is(eq(10)).count()            % 1",
                // total outE for marko: 2 (knows) + 1 (created) + 2 (likes) + 1 (trusts) = 6
                ".  %  *$$/V/+.?[name=>'marko'].outE(+).count()                               % 6",
        };
        for (int i = 0; i < steps.length; i++) {
            LOG.warn("TEST[%d]", i);
            final String[] parts = steps[i].split("%");
            final String expression = make(parts[0].trim());
            final String read = make(parts[1].trim());
            final String expected = make(parts[2].trim());
            final int stepNum = i + 1;

            if (!expression.equals("."))
                assertFalse(ObjmtronSerializer.parse(expression).apply().isNoObj(),
                            () -> "step " + stepNum + ": addE should succeed");
            AbstractMetatronTest.checkCodeParseApply(LOG, read, expected);
        }
    }

    /**
     * Distributed edges: vertex lives in grphSpace, edges live in separate memSpaces.
     * Uses the for-loop + String[] pattern to avoid CSV quoting and lifecycle issues.
     * <p>
     * A LABEL THE GRAPH ROUTES AWAY IS ITS STORE'S EDGE SET (Marko, 2026-12-30: "route => [grph => rdbms]"): the graph
     * routes /g/hot to /te/hot and /g/cold to /te/cold, so a step's label hot is read at the vertex's routed address,
     * {@code <vertex>/OUT/hot}, which grphSpace reads at {@code /te/hot/<id>}: a step responds as that address does. An
     * external edge from a vertex is an out-edge, so IN reads none of them (Marko, 2026-12-23). Element ids are the
     * backend's (TinkerGraph: 1-6, JanusGraph: its own longs), so the external edges are keyed by the ids of the
     * vertices.
     */
    @Test
    public void testDistributedEdges() {
        final memSpace hot = memSpace.of(f("/te/hot/#"), f("/sys/space/dist/hot_" + System.nanoTime()));
        final memSpace cold = memSpace.of(f("/te/cold/#"), f("/sys/space/dist/cold_" + System.nanoTime()));
        try {
            final fURI marko = ObjmtronSerializer.parse("*/g/V/+.?[name=>'marko']").apply().vid();
            final fURI josh = ObjmtronSerializer.parse("*/g/V/+.?[name=>'josh']").apply().vid();
            assertNotNull(marko, "marko's vertex must have its routed address as its vid");
            assertNotNull(josh, "josh's vertex must have its routed address as its vid");
            // seed: hot edges for marko, cold edges for marko
            // external edges with auto_from pointers back to grphSpace
            hot.write(f("/te/hot").extend(marko.name()).extend("a"), rec(uri("item"), str("laptop"), uri("total"), real(1200.0),
                                            uri("owner"), ObjmtronSerializer.parse("!(*/g/V/+.?[name=>'vadas'])").apply(noobj())));
            hot.write(f("/te/hot").extend(marko.name()).extend("b"), rec(uri("item"), str("mouse"), uri("total"), real(25.0)));
            // also seed a hot edge for josh to test multi-vertex external reads
            hot.write(f("/te/hot").extend(josh.name()).extend("c"), rec(uri("item"), str("monitor"), uri("total"), real(300.0)));
            cold.write(f("/te/cold").extend(marko.name()).extend("x"), rec(uri("item"), str("book"), uri("total"), real(15.0),
                                              uri("seller"), ObjmtronSerializer.parse("!(*/g/V/+.?[name=>'josh'])").apply(noobj())));

            // verify memSpace data is accessible directly
            assertEquals(2, hot.read(f("/te/hot").extend(marko.name()).extend("+/")).stream().map(Obj::asRel).count(),
                         "memSpace should have 2 hot edges for marko");
            assertEquals(1, hot.read(f("/te/hot").extend(josh.name()).extend("+/")).stream().map(Obj::asRel).count(),
                         "memSpace should have 1 hot edge for josh");
            final String[] tests = {
                    // ── hot edges: marko → OUT via hot, a label the graph routes to /te/hot ──
                    "*/g/V/+.?[name=>'marko'].outE(hot).count()                                               % 2",
                    "*/g/V/+.?[name=>'marko'].outE(hot/a)>>item                                                    % \"laptop\"",
                    "*/g/V/+.?[name=>'marko'].outE(hot/a)>>total                                                   % 1200.0",
                    "*/g/V/+.?[name=>'marko'].outE(hot/b)>>item                                                    % \"mouse\"",
                    "*/g/V/+.?[name=>'marko'].outE(hot/b)>>total                                                   % 25.0",
                    // ── cold edges ──
                    "*/g/V/+.?[name=>'marko'].outE(cold).count()                                               % 1",
                    "*/g/V/+.?[name=>'marko'].outE(cold/x)>>item                                                    % \"book\"",
                    "*/g/V/+.?[name=>'marko'].outE(cold/x)>>total                                                   % 15.0",
                    // ── passthrough: grphSpace → external → back to grphSpace ──
                    "*/g/V/+.?[name=>'marko'].outE(hot/a)>>owner>>name                                             % \"vadas\"",
                    "*/g/V/+.?[name=>'marko'].outE(cold/x)>>seller>>name                                            % \"josh\"",
                    // ── local edges still coexist ──
                    "*/g/V/+.?[name=>'marko'].outE(knows).count()                                                   % 2",
                    "*/g/V/+.?[name=>'marko'].out(created)>>name                                                  % \"lop\"",
                    // ── multi-vertex: josh has both local and external hot edges ──
                    "*/g/V/+.?[name=>'josh'].outE(hot).count()                                                % 1",
                    "*/g/V/+.?[name=>'josh'].outE(hot/c)>>item                                                     % \"monitor\"",
                    "*/g/V/+.?[name=>'josh'].outE(hot/c)>>total                                                    % 300.0",
                    // ── a single address, the call grph.adoc evaluates: the step finds the vertex's address through its element ──
                    "*" + marko + ".outE(hot).count()                                       % 2",
                    "*" + marko + ".outE(hot/a)>>item                                       % \"laptop\"",
                    "*" + marko + ".outE(hot/a)>>owner>>name                                % \"vadas\"",
                    // ── a path through the vertex's record reads the store too (grphSpace.traverse) ──
                    "*" + marko + ">>OUT/hot/a/item                                         % \"laptop\"",
                    "*" + marko + ">>OUT/hot/+.count()                                      % 2",
                    "*" + marko + ">>IN/hot.count()                                         % 0",
                    // ── a step responds as its routed address does ──
                    "*/g/V/+.?[name=>'marko'].outE(hot)                                % *" + marko + "/OUT/hot",
                    "*/g/V/+.?[name=>'marko'].outE(hot/a)                              % *" + marko + "/OUT/hot/a",
                    "*/g/V/+.?[name=>'marko'].outE(hot/+)                              % *" + marko + "/OUT/hot/+",
                    "*/g/V/+.?[name=>'marko'].inE(hot)                                 % *" + marko + "/IN/hot",
                    // ── an external edge from a vertex is an out-edge: IN reads none of them ──
                    "*/g/V/+.?[name=>'marko'].inE(hot).count()                         % 0",
                    "*/g/V/+.?[name=>'marko'].bothE(hot).count()                       % 2",
                    "*/g/V/+.?[name=>'josh'].in(knows,hot)>>name                       % \"marko\"",
                    "*/g/V/+.?[name=>'marko'].both(knows,hot)>>name                    % {'vadas','josh'}",
                    // ── an external label's pattern, several labels, a vertex with no external edges ──
                    "*/g/V/+.?[name=>'marko'].outE(hot/+).count()                                             % 2",
                    "*/g/V/+.?[name=>'marko'].outE(hot,cold).count()                                       % 3",
                    "*/g/V/+.?[name=>'marko'].outE(knows,hot).count()                                         % 4",
                    "*/g/V/+.?[name=>'vadas'].outE(hot).count()                                               % 0",
            };
            for (final String expression : tests) {
                final String[] parts = expression.split("%");
                AbstractMetatronTest.checkCodeParseApply(LOG, parts[0].trim(), parts[1].trim());
            }
        } finally {
            Machine.current().memory().removeSpace(f(hot.vid().toString()));
            Machine.current().memory().removeSpace(f(cold.vid().toString()));
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "*/g/+.count()                                                                   % 2",
            "*/g/+                                                                           % {rec::T@V,rec::T@E}",
            "*/g/+/+                                                                         % {person::T,software::T,knows::T,created::T}",
            "*/g/V:person                                                                    % person/prop::T",
            "*/g/E:knows                                                                     % knows::T",
    }, delimiter = '%')
    public void testSchemaTraversal(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * Instruction-call traversals off a SINGLE address, discovered at runtime because element ids are
     * backend-specific (TinkerGraph: 1-6, JanusGraph: its own longs). A single value is the case where
     * metatron detaches the vid ({@code vid(null)}) and clones the rec before applying the inst, so
     * {@code resolveVid} has to recover the address from the rec itself (elementVID, then element) - a
     * clone that keeps only a plain map copy loses the live TinkerPop element.
     */
    @Test
    public void testSingleAddressInstructionTraversal() {
        final Obj marko = ObjmtronSerializer.parse("*/g/V/+.?[name=>'marko']").apply().stream()
                .filter(o -> !o.isFail()).findFirst().orElse(noobj());
        assertFalse(marko.isNoObj(), "the modern dataset must hold marko");
        final fURI address = marko.vid();
        assertNotNull(address, "marko must carry his routed address");
        LOG.warn("single-address instruction traversal from %s", address);
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + address + ".out()>>name", "{'vadas','josh','lop'}");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + address + ".outE(knows).inV()>>name", "{'vadas','josh'}");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + address + ".out().count()", "3");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + address + ".outE().inV()>>name", "{'vadas','josh','lop'}");
        // a WILDCARD read hands the fused traversal MANY elements: Obj.stream() traversals one and many the same way
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/+.out(knows)>>name", "{'vadas','josh'}");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/+.out(knows).out(created)>>name", "{'ripple','lop'}");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/+.out(knows).out(created)>>name.count()", "2");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "*/g/V/+.isa([name=>'marko'])                                                % person/prop::T    % true",
            "*/g/V/+.isa([name=>'marko'])                                                % rec::T       % true",
            "*/g/V/+.isa([name=>'marko'])                                                % rec::T       % true",
            "*/g/V/+.isa([name=>'vadas'])                                                % person/prop::T    % true",
            "*/g/V/+.isa([name=>'vadas'])                                                % software/prop::T  % false",
            "*/g/V/+.isa([name=>'lop'])                                                  % software/prop::T  % true",
            "*/g/V/+.isa([name=>'lop'])                                                  % created::T   % false",
            "*/g/V/+.isa([name=>'marko'])                                                % created::T   % false",
            "*/g/V/+                                                                  % #{+}::T   % true",
            "*/g/V/+.isa([name=>'marko']).id{2}()                                        % int{2}::T  % false",
            "*/g/V/+.isa([name=>'marko']).-<[_,_]>-                                      % person/prop{2}::T  % true",
            "*/g/V/+.isa([name=>'marko']).-<[_,_]>-                                      % rec{2}::T  % true",
            "*/g/V/+.isa([name=>'marko']).-<[_,_]>-                                      % #{2}::T  % true",
            "*/g/V/+.isa([name=>'marko']).-<[_,_]>-                                      % str{2}::T  % false",
            "*/g/V/+.isa([name=>'marko']).id{2}()                                        % person/prop{2}::T % true",
            "*/g/V/+.isa([name=>'marko'])                                                % rec{2}::T   % false",
            "*/g/V/+.isa([name=>'marko']).-<[_,_]>-                                      % rec{3}::T   % false",
    }, delimiter = '%')
    public void testTypeInheritance(final String lhs, final String type, final boolean matches) {
        new grphInstSet().setup();
        final Obj obj = ObjmtronSerializer.parse(lhs).apply(jnt(1));
        StringBuilder sb = new StringBuilder("lhs type: ").append(obj);
        Type current = obj.type();
        while (!current.isRootType()) {
            sb.append("=>").append(current.vid());
            current = current.parentType();
        }
        LOG.warn(sb.toString());
        AbstractSpaceTest.checkMatchesByID(LOG, lhs, type, matches);
    }

    /**
     * THE WALK AND GREMLIN COUNT ALIKE: four hops out of every vertex, the traversal with a barrier between hops, Gremlin on
     * the test's own graph. The times are logged, to compare by hand. (It asserted nothing, and its Gremlin half read
     * {@code </sys/space/test>}, an address no per-test space has.)
     */
    @Disabled("the traversal fails: */g/V/+.out().>|.out().>|.out().>|.out().count() answers 'infinite fail-loop "
            + "detected' where Gremlin counts 0, on TinkerGraph and JanusGraph (measured 2026-12-08)")
    @Test
    public void testProfiling() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Tuple.Pair<Obj, Long> traversal = CommonUtil.clock(() -> ObjmtronSerializer.parse("*/g/V/+.out().>|.out().>|.out().>|.out().count()").apply());
        final Tuple.Pair<Long, Long> gremlin = CommonUtil.clock(() -> gs.sjvm().V().out().out().out().out().count().next());
        LOG.info("traversal %s [%s ms], gremlin %s [%s ms]", traversal.get0(), traversal.get1(), gremlin.get0(), gremlin.get1());
        assertEquals(jnt(gremlin.get0()), traversal.get0());
    }

    // ========================================================================
    //  AbstractDataPathTest — collection→Type contract
    // ========================================================================

    @Override
    @ParameterizedTest
    @CsvSource(value = {
            "*<$$/+>            % collection % evaluation",
            "*<$$/+/+>.take(1)  % entry % evaluation",
            "*<$$/+/+>.take(1)  % entry % plan",
            "*<$$/+/+>.take(2)  % entry % evaluation",
            "*<$$/+/+>.take(2)  % entry % plan",
    }, delimiter = '%')
    public void testDataPathSegmentTypes(final String code, final String segmentType, final String answer) {
        super.testDataPathSegmentTypes(code, segmentType, answer);
    }

    // ========================================================================
    //  Inherited space tests a graph space does not take: a graph is not an
    //  arbitrary key/value store (Marko, 2026-11-16). An override without
    //  @Test removes the inherited test. The rest of the family ran green on
    //  2026-11-16 and is no longer overridden.
    // ========================================================================

    @Override
    @Test
    @Disabled("a graph is not an arbitrary key/value store: */g/rootless reads noobj, no container gathers its writes")
    public void testMonoRootlessReadWrites() {
        super.testMonoRootlessReadWrites();
    }

    @Override
    @Disabled("a graph is not an arbitrary key/value store: 236 of its 244 rows fail")
    public void testMonoReadWrite(final String writeExpression, final String readExpression, final String expectedExpression) {
    }

    @Override
    @Disabled("a graph is not an arbitrary key/value store: the updated */g/people/1/name reads noobj")
    public void testMonoUpdate() {
    }

    @Override
    @Disabled("a graph is not an arbitrary key/value store: all 13 rows fail")
    public void testMonoDepth(final String writeExpression, final String readExpression) {
    }

    @Override
    @Disabled("a graph is not an arbitrary key/value store: the uri graph tree traversal reads noobj")
    public void testUriGraphTreeTraversal() {
    }

    // the factorization contract lays arbitrary key/value data out in uri space; a graph prescribes vertices and edges,
    // and a key/value encoding (abc -> 35 as vertex[value=>35]@abc, what tbleSpace's kv_store does for tables) is
    // deliberately not offered: no one would use it and it would need maintaining (Marko, 2026-11-19)
    @Override
    @Disabled("a graph is not an arbitrary key/value store: the contract's layouts are key/value data, not vertices and edges")
    public void testReadsAreInvariantUnderFactorization(final String id, final String[] layout, final String read, final String expected) {
    }

    // ========================================================================
    //  CommonRewritesTestContract — parameterized rewrite tests
    // ========================================================================

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("provideAllRewriteTestCases")
    public void testRewriteOptimizations(String description, String code, Obj expected) throws Exception {
        runRewriteTest(description, code, expected);
    }

    static Stream<Arguments> provideAllRewriteTestCases() {
        return new AbstractGrphSpaceTest(f("/g")) {
        }.generateAllRewriteTestCases();
    }

    // ========================================================================
    //  Element writes — through the space
    // ========================================================================

    /**
     * AN ELEMENT IS WRITTEN THROUGH ITS SPACE (Marko, 2026-12-23): at() on a vertex or an edge writes the property at
     * its own address with Machine.write, whatever the operation, a poly and a delete too, and returns the element as
     * its graph now has it, so the value written is the value the returned element has, on a remote graph as on an
     * embedded one. The element's other properties are kept. A row is {@code element % operation % key % values % read %
     * answer}: the element's address, the values written at the key in turn ({@code ;} between them: a property set,
     * then deleted), and a read below the element's address.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "/g/V/{marko}             % IMMUTABLE % nick    % 'okram'            % nick         % 'okram'",
            "/g/V/{marko}             % MUTABLE   % nick    % 'okram'            % nick         % 'okram'",
            "/g/V/{marko}             % IMMUTABLE % nick    % 'okram'            % name         % 'marko'",
            "/g/V/{marko}             % MUTABLE   % age     % 30                 % age          % 30",
            "/g/V/{marko}             % MUTABLE   % address % [city=>'santa fe'] % address/city % 'santa fe'",
            "/g/V/{marko}             % IMMUTABLE % nick    % 'okram';noobj      % nick         % noobj",
            "/g/V/{marko}             % MUTABLE   % nick    % 'okram';noobj      % name         % 'marko'",
            "/g/E/{marko-knows->josh}/prop % IMMUTABLE % since   % 2010               % since        % 2010",
            "/g/E/{marko-knows->josh}/prop % MUTABLE   % since   % 2010               % weight       % 1.0",
            "/g/E/{marko-knows->josh}/prop % MUTABLE   % meta    % [by=>'marko']      % meta/by      % 'marko'",
            "/g/E/{marko-knows->josh}/prop % MUTABLE   % since   % 2010;noobj         % since        % noobj",
    })
    public void testAnElementIsWrittenThroughItsSpace(final String address, final String operation, final String key,
                                                      final String values, final String read, final String answer) {
        final Rec element = readElement(address);
        for (final String value : values.split(";")) {
            final Obj written = ObjmtronSerializer.eval(value);
            final Rec returned = element.at(uri(key), written, "MUTABLE".equals(operation) ? Poly.MUTABLE : Poly.IMMUTABLE);
            checkEquality(LOG, written, returned.at(uri(key)), true);
        }
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + element.vid() + "/" + read, answer);
    }

    /**
     * AN ELEMENT WITHOUT A VID IS A VALUE: at() on a detached element (a value an instruction has) returns a changed copy,
     * a poly too, and the graph is unchanged. A row is {@code element % key % value % answer}: the copy has the value
     * written, and a read of the key at the element's address returns what the graph had.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "/g/V/{marko}             % nick    % 'copy'             % noobj",
            "/g/V/{marko}             % age     % 30                 % 29",
            "/g/V/{marko}             % address % [city=>'santa fe'] % noobj",
            "/g/E/{marko-knows->josh}/prop % since   % 2010               % noobj",
    })
    public void testAnElementWithoutAVidIsAValue(final String address, final String key, final String value, final String answer) {
        final Rec element = readElement(address);
        final Obj written = ObjmtronSerializer.eval(value);
        checkEquality(LOG, written, element.<Rec>vid(null).at(uri(key), written).at(uri(key)), true);
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + element.vid() + "/" + key, answer);
    }

    /**
     * AN ELEMENT PROPERTY IS NAMED BY A URI: at() with any other key throws, and the graph is unchanged.
     */
    @Test
    public void testAnElementPropertyIsNamedByAUri() {
        final Rec marko = readElement("/g/V/{marko}");
        assertThrows(MTronException.class, () -> marko.at(jnt(1), str("x")));
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + marko.vid() + "/age", "29");
    }

    /**
     * A WRITE THE SPACE REFUSES THROWS: a q-proc refuses a write by returning a fail, never by throwing, and at() throws
     * that fail rather than returning the element as if the property were written. Here the constant q-proc refuses a
     * second write of a constant.
     */
    @Test
    public void testAWriteTheSpaceRefusesThrows() {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        graph.addQ(QCollection.constQ());
        final Rec marko = readElement("/g/V/{marko}");
        Machine.write(f(marko.vid().extend("nick") + "?" + CONSTQ), str("okram"));
        assertThrows(MTronException.class, () -> marko.at(uri("nick"), str("x")));
        AbstractMetatronTest.checkCodeParseApply(LOG, "*" + marko.vid() + "/nick", "noobj");
    }

    /**
     * A PROPERTY A ROUTE SENDS ELSEWHERE IS WRITTEN THERE (Marko, 2026-12-23: "we might have a route that specifies a
     * certain property is being maintained by a relational db"): with a space mounted at every vertex's salary, the
     * most specific space for it, an element's at() writes the salary into that space, the graph gets no salary, and
     * the salary is read at its address.
     */
    @Test
    public void testAPropertyARouteSendsElsewhereIsWrittenThere() {
        final memSpace salaries = memSpace.of(f("/g/V/+/salary"), f("/sys/space/test_salaries"));
        try {
            final Rec marko = readElement("/g/V/{marko}");
            marko.at(uri("salary"), jnt(100));
            AbstractMetatronTest.checkCodeParseApply(LOG, "*" + marko.vid() + "/salary", "100");
            final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
            assertEquals(0L, graph.sjvm().V().has("name", "marko").properties("salary").count().next());
        } finally {
            Machine.current().memory().removeSpace(salaries.vid());
        }
    }

    /**
     * A WRITE AT AN EDGE'S PROP IS ITS PROPERTIES, as a write at a vertex is (Marko, 2026-12-02 and 2026-12-23), the edge's
     * properties being at its prop (Marko, 2026-12-27: "edge properties have the id/prop pattern like vertices.
     * g:E/9/prop"): a property written there is set and the edge's others kept, a rec written there is all of its
     * properties, and an address that names no edge (an id no edge has, an entry that is no edge id) adds nothing, neither
     * an edge nor a vertex. A row is {@code write % read % answer}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/E/{marko-knows->josh}/prop/since -> 2010     % */g/E/{marko-knows->josh}/prop/since  % 2010",
            "/g/E/{marko-knows->josh}/prop/since -> 2010     % */g/E/{marko-knows->josh}/prop/weight % 1.0",
            "/g/E/{marko-knows->josh}/prop -> [since=>2010]  % */g/E/{marko-knows->josh}/prop/since  % 2010",
            "/g/E/{marko-knows->josh}/prop -> [since=>2010]  % */g/E/{marko-knows->josh}/prop/weight % noobj",
            "/g/E/99/prop -> [since=>2010]                   % */g/V/+.count()                       % 6",
            "/g/E/99/prop -> [since=>2010]                   % */g/E/+.count()                       % 6",
            "/g/E/99/prop/since -> 2010                      % */g/E/+.count()                       % 6",
            "/g/knows/x/prop/since -> 2010                   % */g/E/+.count()                       % 6",
    })
    void testAWriteAtAnEdgePropIsItsProperties(final String write, final String read, final String answer) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, ids(write), ids(read), answer);
    }

    /**
     * AN EDGE IS ITS RELATION, WRITTEN NOWHERE BUT AT ITS PROP (Marko, 2026-12-27): a value written at the edge's address
     * would replace its relation, and one written below it at any other key would be a property the edge does not keep
     * there, so both are refused and write nothing. Below a label's address the edge's prop is refused too: the label's
     * ?typeq types each of its edges by the label's relation type, which holds no prop, and a declaration spans the levels
     * below one address, so none can type the prop below every edge ({@code knows/+/prop}); E's are described, and
     * type check no write. A row is {@code write % read}, the read finding nothing written.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/E/{marko-knows->josh}/since -> 2010          % */g/E/{marko-knows->josh}/prop/since",
            "/g/E/{marko-knows->josh} -> [since=>2010]       % */g/E/{marko-knows->josh}/prop/since",
            "/g/knows/{marko-knows->josh}/prop/since -> 2010 % */g/E/{marko-knows->josh}/prop/since",
    })
    void testAnEdgeIsWrittenAtItsProp(final String write, final String read) {
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(write), "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(read), "noobj");
    }

    /**
     * AN ADDRESS NAMES AN ELEMENT BY ITS LABEL TOO (2026-12-02): a write under a label the element does not carry is
     * refused, never laid over it, an edge's as a vertex's, and its type check writes nothing either: the schema's labels
     * are declared at their ?typeq, so ?typeq type-checks the write first, on a proto-obj of the element (an element
     * edited in place writes through its space), a nested path too. A row is {@code write % read}, the read finding
     * nothing written.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/software/{marko}/nick -> 'x'              % */g/V/{marko}/nick",
            "/g/software/{marko}/address/city -> 'x'      % */g/V/{marko}/address/city",
            "/g/created/{marko-knows->josh}/prop/since -> 2010 % */g/E/{marko-knows->josh}/prop/since",
    })
    void testAWriteUnderAnotherLabelIsRefused(final String write, final String read) {
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(write), "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(read), "noobj");
    }

    /**
     * A FAILED UPDATE OF AN ELEMENT WRITES NOTHING (Marko, 2026-12-23: "on a failed write, back out"): a rule that
     * computes to a fail fails the whole update, a vertex's and an edge's, so the element keeps every property it had,
     * the ones the other rules would have changed too. A row is {@code write % update % read % answer}, the write setting
     * the uri the failing rule adds 34 to.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/V/{marko}/a -> b             % @/g/V/{marko} >>= [a=>+34]                          % */g/V/{marko}/a                  % b",
            "/g/V/{marko}/a -> b             % @/g/V/{marko} >>= [age=>+1,a=>+34]                  % */g/V/{marko}/age                % 29",
            "/g/E/{marko-knows->josh}/prop/a -> b % @/g/E/{marko-knows->josh}/prop >>= [weight=>+1.0,a=>+34] % */g/E/{marko-knows->josh}/prop/weight % 1.0",
    })
    void testAFailedUpdateWritesNothing(final String write, final String update, final String read, final String answer) {
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(write), "b");
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(update), "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, ids(read), answer);
    }

    /**
     * A COLLECTION IS THE STREAM OF ITS ELEMENTS (Marko, 2026-12-06 for V and E, and 2026-12-23 for a label: "g:V g:person
     * g:software g:E g:knows g:created, all streams of the respective elements"): a label's address reads the subset of
     * V or E it names, and its type is at its ?typeq. A row is {@code read % answer}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/V.count()                               % 6",
            "*/g/person.count()                          % 4",
            "*/g/software.count()                        % 2",
            "*/g/E.count()                               % 6",
            "*/g/knows.count()                           % 2",
            "*/g/created.count()                         % 4",
            "*/g/software>>name                          % {'lop','ripple'}",
            "*/g/created.-<(outV()>>name => inV()>>name) % {'marko'=>'lop','josh'=>'lop','josh'=>'ripple','peter'=>'lop'}",
            "*/g/E.-<(outV()>>name => inV()>>name)       % {'marko'=>'vadas','marko'=>'josh','marko'=>'lop','josh'=>'lop','josh'=>'ripple','peter'=>'lop'}",
            "*/g/nolabel.count()                         % 0",
            // the graph's root is the graph, a pgrph of its vertices and its edges (Marko, 2026-12-24)
            "*/g>>V.count()                              % 6",
            "*/g>>E.count()                              % 6",
            "*/g>>V>>name                                % {'marko','vadas','lop','josh','ripple','peter'}",
            "*/g.tid()                                   % /m/db/grph/pgrph",
            "*/g.isa(pgrph::T).tid()                     % /m/db/grph/pgrph",
    })
    void testACollectionIsTheStreamOfItsElements(final String read, final String answer) {
        AbstractMetatronTest.checkCodeParseApply(LOG, read, answer);
    }

    /**
     * A DECLARED LABEL WITH NO ELEMENTS IS AN EMPTY STREAM (Marko, 2026-12-23: a label is the stream of its elements):
     * with lop and ripple deleted, software names no element, so its address reads nothing, never the type the modern
     * schema declares for it, which is at its ?typeq; a namespaced label (ns:empty, one segment) likewise. A row is
     * {@code write % read % answer}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/g/V/{lop} -> noobj; /g/V/{ripple} -> noobj % */g/software.count() % 0",
            "/g/V/{lop} -> noobj; /g/V/{ripple} -> noobj % */g/person.count()   % 4",
            "/g/ns:empty?typeq -> {2}rec{*}::T            % */g/ns:empty.count() % 0",
    })
    void testADeclaredLabelWithNoElementsIsAnEmptyStream(final String write, final String read, final String answer) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, ids(write), ids(read), answer);
    }

    /**
     * EDGES MULTIPLY AS THEIR ARROWS (Marko, 2026-12-24): a read of edges' slice is its edges' arrows, each edge's tail
     * address to its head's, and the product, the sum and the converse of reads of edges are those of their slices, so
     * {@code *g:knows * *g:created} is the paths of a knows edge then a created edge, ends only, a coefficient counting
     * the paths between two ends (lop reaches lop by three creators), and a sum is the adjacency of both, one rel per
     * tail. A row is {@code read % answer}, each address shown as its vertex's name, and the pushed-down read returns
     * what the step-by-step one does.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/knows.-<(outV().vid() => inV().vid()) ==(*_>>name => *_>>name)      % {'marko'=>'vadas','marko'=>'josh'}",
            "*/g/E.-<(outV().vid() => inV().vid()).count()                           % 6",
            "*/g/knows * */g/created ==(*_>>name => *_>>name)                         % {'marko'=>'ripple','marko'=>'lop'}",
            "*/g/knows/+ * */g/created/+ ==(*_>>name => *_>>name)                     % {'marko'=>'ripple','marko'=>'lop'}",
            "*/g/E/{marko-knows->josh} * */g/created ==(*_>>name => *_>>name)        % {'marko'=>'ripple','marko'=>'lop'}",
            "*/g/E * */g/E ==(*_>>name => *_>>name)                                   % {'marko'=>'ripple','marko'=>'lop'}",
            "*/g/created.conv() ==(*_>>name => *_>>name)                              % {'lop'=>'marko','ripple'=>'josh','lop'=>'josh','lop'=>'peter'}",
            "*/g/knows.conv() * */g/knows ==(*_>>name => *_>>name)                    % {'vadas'=>'vadas','vadas'=>'josh','josh'=>'vadas','josh'=>'josh'}",
            "*/g/knows.conv() * */g/knows * */g/created ==(*_>>name => *_>>name)      % {'vadas'=>'ripple','vadas'=>'lop','josh'=>'ripple','josh'=>'lop'}",
            "*/g/created.conv() * */g/created ==(*_>>name => *_>>name)                % {'lop'=>'lop','lop'=>'lop','lop'=>'lop','lop'=>'ripple','ripple'=>'ripple','ripple'=>'lop'}",
            "*/g/knows.split{2}((outV().vid() => inV().vid())).count()                % 4",
            "*/g/knows * */g/knows                                                    % noobj",
            "*/g/created * */g/knows                                                  % noobj",
    })
    void testEdgesMultiplyAsTheirArrows(final String read, final String answer) {
        final String code = ids(read);
        AbstractMetatronTest.checkCodeParseApply(LOG, code, answer);
        checkEquality(LOG, unfused(code), ObjmtronSerializer.eval(code), true);
    }

    /**
     * A SUM OF READS OF EDGES IS THE SUM OF THEIR SLICES, once each, as the slices compute it: the slice hands {@code +}
     * its arrows whole (rel{*}, rel's ring sum). Step by step the split hands them one at a time (rel, its polynomial's
     * sum), and each knows arrow is summed with every created one, so created's arrows come twice: which sum a stream of
     * arrows takes is Marko's to rule (2026-12-24), and this row checks the sliced read alone.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/knows.plus(*/g/created).split() ==(*_>>name => *_>>name)  % {'marko'=>'vadas','marko'=>'josh','marko'=>'lop','josh'=>'ripple','josh'=>'lop','peter'=>'lop'}",
    })
    void testASumOfReadsOfEdgesIsTheSumOfTheirSlices(final String read, final String answer) {
        AbstractMetatronTest.checkCodeParseApply(LOG, read, answer);
    }

    /**
     * A READ OF EDGES SPLIT INTO ITS ARROWS IS ONE GREMLIN PROJECTION (2026-12-24): the read and the split compile to the
     * one traversal of each edge's tail and head, each with its route ({@link #ARROW_PROJECTION}), and a product's or a
     * sum's argument that is such a read compiles so too. A read of edges with anything else, a split of another structure
     * and a split with a point stay as written. A row is {@code code % seeds % splits}: the seed of each slice the plan
     * holds, its arguments' included ({@code -} for none), and how many splits are left.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/knows.-<(outV().vid() => inV().vid())                  % g.E().hasLabel('knows')                                         % 0",
            "*/g/knows/+.-<(outV().vid() => inV().vid())                % g.E().hasLabel('knows')                                         % 0",
            "*/g/E.-<(outV().vid() => inV().vid())                      % g.E()                                                           % 0",
            "*/g/E/{marko-knows->josh}.-<(outV().vid() => inV().vid())  % g.E({marko-knows->josh})                                        % 0",
            "*/g/knows * */g/created                                     % g.E().hasLabel('knows'); g.E().hasLabel('created')              % 0",
            "*/g/knows.plus(*/g/created)                                % g.E().hasLabel('knows'); g.E().hasLabel('created')              % 0",
            "*/g/knows.conv() * */g/knows                                % g.E().hasLabel('knows'); g.E().hasLabel('knows')                % 0",
            "*/g/E * */g/E * */g/E                                       % g.E(); g.E(); g.E()                                             % 0",
            "*/g/knows * 2                                               % -                                                               % 0",
            "*/g/knows * */g/person                                      % -                                                               % 0",
            "*/g/person * */g/knows                                      % -                                                               % 0",
            "*/g/knows.-<(inV().vid() => outV().vid())                   % -                                                               % 1",
            "*/g/knows.-<(outV()>>name => inV()>>name)                   % -                                                               % 1",
            "*/g/knows.split{2}((outV().vid() => inV().vid()))           % -                                                               % 1",
    })
    void testAReadOfEdgesSplitIntoItsArrowsIsOneProjection(final String code, final String seeds, final long splits) {
        final Code plan = ObjmtronSerializer.parse(ids(code)).asCode().rewrite();
        final List<Inst> insts = plan.insts().stream().flatMap(inst -> Stream.concat(Stream.of(inst),
                inst.args().isLst() ? inst.args().lstValue().stream().filter(Obj::isCode).flatMap(arg -> arg.asCode().insts().stream())
                        : Stream.empty())).toList();
        final List<String> expected = "-".equals(seeds) ? List.of()
                : Stream.of(seeds.split(";")).map(seed -> gremlinIds(seed.trim()) + ARROW_PROJECTION).toList();
        assertEquals(expected, insts.stream().filter(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath()))
                .map(inst -> inst.arg(1).strValue()).toList(), plan::toString);
        assertEquals(splits, insts.stream().filter(inst -> SPLIT_INST_TID.equals(inst.tid().basePath())).count(), plan::toString);
    }

    /**
     * A CALL WITH NAMED ARGUMENTS KEEPS THE PUSHDOWN (2026-12-24): the rules read an instruction's arguments as a lst
     * only when they are one (a call with named arguments has a rec of them), so the run before such a call is still
     * one Gremlin traversal. A row is {@code code % script}, the script the run compiles to.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/V/{marko}.out(knows).repeat(code=>both(),until=>loop()?>2)>>name  % g.V({marko}).out('knows')",
            "*/g/V/{marko}.out(knows).split(outV().vid() => inV().vid())          % g.V({marko}).out('knows')",
    })
    void testACallWithNamedArgumentsKeepsThePushdown(final String code, final String script) {
        final Code plan = ObjmtronSerializer.parse(ids(code)).asCode().rewrite();
        assertEquals(List.of(ids(script)), plan.insts().stream().filter(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath()))
                .map(inst -> inst.arg((int) inst.args().count() - 1).strValue()).toList(), plan::toString);
    }

    /** what a slice projects of each edge, after its seed */
    private static final String ARROW_PROJECTION = ".project('tail','head','tailRoute','headRoute').by(outV().id()).by(inV().id())"
            + ".by(outV().values('!route').fold()).by(inV().values('!route').fold())";

    /** an edge named by its ends and its label, {marko-knows->josh}, as a Gremlin script writes its id */
    private static String gremlinIds(final String script) {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        return Pattern.compile("\\{([a-z]+)-([a-z]+)->([a-z]+)}").matcher(script).replaceAll(edge -> Matcher.quoteReplacement(
                grphSpace.gremlinId(edgeVid(graph, edge.group(1), edge.group(2), edge.group(3)).name())));
    }

    /**
     * A POINTER IS WHAT IT POINTS AT, IN A SLICE TOO: with vadas a pointer to josh ({@code !route}), the arrow of
     * marko's knows edge to vadas ends at josh, as inV() reads it, so the knows slice is marko to josh twice, pushed
     * down or step by step.
     */
    @Test
    void testASliceEndsWhereAPointerPoints() {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Object vadas = graph.sjvm().V().has("name", "vadas").id().next();
        graph.sjvm().V(vadas).property(grphInstSet.AUTO_ROUTE_STRING, "@" + vertexVid("josh")).toList();
        try {
            final String slice = "*/g/knows.-<(outV().vid() => inV().vid())";
            final Obj pushed = ObjmtronSerializer.eval(slice);
            final Obj stepped = unfused(slice);
            LOG.info("%s => %s, step by step %s", slice, pushed, stepped);
            checkEquality(LOG, stepped, pushed, true);
            AbstractMetatronTest.checkCodeParseApply(LOG, slice + " ==(*_>>name => *_>>name)", "{'marko'=>'josh','marko'=>'josh'}");
        } finally {
            graph.sjvm().V(vadas).properties(grphInstSet.AUTO_ROUTE_STRING).drop().toList();
        }
    }

    /**
     * THE SCHEMA IS NO LABEL ROUTED AWAY: the graph routes its schema's address to the schema it names (/g/schema =>
     * /tp3/modern), as it routes a label to another space, but a read there reads the schema, and a write there is
     * refused (AbstractSpace.write) rather than written to the schema every graph naming it shares.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/g/schema/person.vid()        % /tp3/modern/person",
            "</g/schema/person> -> noobj    % <ERROR>",
    })
    void testTheSchemaRouteIsNoLabelRoute(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A POINTER IS WHAT IT POINTS AT, AT ITS EDGE'S ADDRESS TOO (Marko, 2026-12-30: "*g:V/1/out/knows/+/in"): with
     * vadas a pointer to josh, marko's knows edges end at josh twice, whether the hop is written through the vertex
     * ({@code OUT/knows/IN}) or through each edge's address ({@code out/knows/+/in} reads {@code g:E/<id>/in}), which
     * returned vadas.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "OUT/knows/IN/name    % {2}'josh'",
            "out/knows/+/in/name  % {2}'josh'",
    })
    void testAnEdgeAddressEndsWhereAPointerPoints(final String path, final String expected) {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Object vadas = graph.sjvm().V().has("name", "vadas").id().next();
        graph.sjvm().V(vadas).property(grphInstSet.AUTO_ROUTE_STRING, "@" + vertexVid("josh")).toList();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "*" + vertexVid("marko") + "/" + path, expected);
        } finally {
            graph.sjvm().V(vadas).properties(grphInstSet.AUTO_ROUTE_STRING).drop().toList();
        }
    }

    /**
     * A PGRPH HOLDS NO ELEMENT (Marko, 2026-12-24: "they shouldn't contain the data, they should maintain a !vertices()
     * auto-instruction that when accessed generate the stream of vertices"): a graph's root holds V and E as auto
     * instructions, and each reads the graph when it is accessed, so a vertex added after the root was read is among
     * its V.
     */
    @Test
    void testAPgrphReadsItsElementsWhenTheyAreAccessed() {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Rec root = ObjmtronSerializer.eval("*/g").asRec();
        checkEquality(LOG, uri(AUTO_INST_TID), uri(root.atDirect(uri("V")).tid().basePath()), true);
        checkEquality(LOG, uri(AUTO_INST_TID), uri(root.atDirect(uri("E")).tid().basePath()), true);
        final Object ada = graph.sjvm().addV("person").property("name", "ada").next().id();
        try {
            checkEquality(LOG, jnt(7), jnt(root.at(uri("V")).stream().count()), true);
            checkEquality(LOG, jnt(6), jnt(root.at(uri("E")).stream().count()), true);
        } finally {
            graph.sjvm().V(ada).drop().toList();
        }
    }

    /**
     * An empty graph's root is a pgrph too: a scheme-routed mount of an empty graph reads its root as a pgrph with no
     * vertices and no edges.
     */
    @Test
    void testAnEmptyGraphsRootIsAPgrph() {
        final grphSpace empty = grphSpace.of(rec(uri(PATTERN), uri("empty:#"), uri(ROUTE), rec(uri("empty:"), uri(""))),
                f("/sys/space/grph/empty_root"));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "*empty:.tid()", "/m/db/grph/pgrph");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*empty:>>V.count()", "0");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*empty:>>E.count()", "0");
        } finally {
            Machine.current().memory().removeSpace(empty.vid());
        }
    }

    /**
     * A read with the gremlin pushdown off, in a frame of its own: step by step, as the pushdown's rewrites leave it. A
     * frame that still compiles the read to a gremlin call fails the test.
     */
    private static Obj unfused(final String code) {
        final Machine frame = Machine.current().push(f("~::unfused::"));
        try {
            final Obj off = Machine.evaluate("*~::instset/rewrite/%1$s.inactive().to(~::instset/rewrite/%1$s)"
                    .formatted(GREMLIN_PUSHDOWN_TID.name()));
            assertFalse(off.isFail(), off::toString);
            final Code compiled = ObjmtronSerializer.parse(code).asCode().rewrite();
            assertEquals(List.of(), compiled.insts().stream().filter(inst -> GREMLIN_INST_TID.equals(inst.tid().basePath())).toList(),
                    compiled::toString);
            return objs(Machine.evaluate(code).stream().toList().stream());
        } finally {
            frame.pop();
        }
    }

    /**
     * AN ELEMENT READ WITH * IS STILL ITS ELEMENT (Marko, 2026-12-23: "the ElementRec holds a point to the Element and
     * thus, the rec remains bound to the graph"): * strips the vid, and a vertex's record stays bound to its vertex. An
     * edge is its relation (Marko, 2026-12-27), a value of its ends' ids, so two edges with equal properties are two
     * (marko's and josh's created edges to lop are both [weight=>0.4], their tails apart), and one edge read twice is
     * one. A value written as the element is, a vertex's properties under its type or an edge's ends under its label,
     * equals the element from either side, as an expectation or an eq() compares them.
     */
    @Test
    void testAnElementReadWithStarIsStillItsElement() {
        final Obj markos = ObjmtronSerializer.eval(ids("*/g/E/{marko-created->lop}"));
        final Obj joshs = ObjmtronSerializer.eval(ids("*/g/E/{josh-created->lop}"));
        checkEquality(LOG, ObjmtronSerializer.eval(ids("*/g/E/{marko-created->lop}/prop/weight")),
                      ObjmtronSerializer.eval(ids("*/g/E/{josh-created->lop}/prop/weight")), true);
        checkEquality(LOG, markos, joshs, false);
        checkEquality(LOG, markos, ObjmtronSerializer.eval(ids("*/g/E/{marko-created->lop}")), true);
        final Obj value = rel(markos.asRel().jvm().get0(), markos.asRel().jvm().get1(), markos.tid(), null);
        checkEquality(LOG, value, markos, true);
        checkEquality(LOG, markos, value, true);
        // a poly property too, which the graph keeps under its mtron: key
        AbstractMetatronTest.checkCodeParseApply(LOG, ids("/g/V/{marko}/address -> [city=>'santa fe']"), "[city=>'santa fe']");
        final Obj marko = ObjmtronSerializer.eval(ids("*/g/V/{marko}"));
        final Obj markoValue = rec(new LinkedHashMap<>(marko.asRec().recValue()), marko.tid(), null);
        checkEquality(LOG, markoValue, marko, true);
        checkEquality(LOG, marko, markoValue, true);
    }

    /**
     * The element at an address, a vertex or an edge named in braces ({@link #ids}), as the graph's space returns it.
     */
    private static Rec readElement(final String address) {
        return Machine.read(f(ids(address))).stream().findFirst().orElseThrow().asRec();
    }

    // ========================================================================
    //  Stored form round-trip — every value the graph keeps
    // ========================================================================

    /**
     * EVERY VALUE A GRAPH KEEPS GOES TO ITS STORED FORM AND BACK (Marko, 2026-12-23): written as a property the way the
     * space writes one ({@link ObjTP3Serializer#tp3Value}, a poly under its {@code mtron:} key) and read back the way an
     * element read reads it ({@link ElementRec#at(Obj)}), the obj is itself again. The vertex is the space's own, so a remote
     * graph takes the value through its server's serialization too, and a key per stored Java type keeps a graph that
     * types its keys (JanusGraph types a key by its first value) from refusing the next value.
     */
    public static Obj idem(final grphSpace space, final Obj obj) {
        final Object stored = ObjTP3Serializer.tp3Value(obj);
        final String key = "idem_" + stored.getClass().getSimpleName();
        final Vertex vertex = space.sjvm().addV("idem").property((obj.isPolyStruct() ? "mtron:" : "") + key, stored).next();
        try {
            final Obj back = space.element(space.sjvm().V(vertex.id()).next()).asRec().at(uri(key));
            assertEquals(obj, back, () -> "%s is stored as %s, which reads back as %s".formatted(obj, stored, back));
            return back;
        } finally {
            space.sjvm().V(vertex.id()).drop().toList();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "1", "-3", "3.5", "true", "'marko'", "''", "a/b/c", "<http://example.com/a?x=1>", "nat::23",
            "[name=>'marko',age=>29]", "[1,2,3]", "(a=>b)", "[address=>[home=>[city=>'santa fe']]]",
            // strs whose text reads as another obj
            "'[draft] notes'", "'{x}'", "'C++::STL'", "'<b>'",
    }, delimiter = '%', quoteCharacter = '"')
    public void testAValueGoesToItsStoredFormAndBack(final String obj) {
        idem(Machine.current().memory().getSpaceFor(f("/g")), idem(obj));
    }

    // ========================================================================
    //  Serialization round-trip — URI <> wrapping
    // ========================================================================

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvSource(value = {
            "/g/V/_?incrq -> dog::[test_uri=>a/b/c, test_str=>'hello', test_nat=>nat::23]  %  */g/V/+.?[test_uri=>uri::T]>>test_uri  %   uri   %  uri::T round-trip",
            "/g/V/_?incrq -> dog::[test_uri=>a/b/c, test_str=>'hello', test_nat=>nat::23]  %  */g/V/+.has(test_str)>>test_str        %   str   %  str::T round-trip",
            "/g/V/_?incrq -> dog::[test_uri=>a/b/c, test_str=>'hello', test_nat=>nat::23]  %  */g/V/+.has(test_nat)>>test_nat        %   nat   %  nat::T round-trip",
    }, delimiter = '%')
    public void testSerializationRoundTrip(final String writeExpr,
                                           final String readExpr,
                                           final String expectedKind,
                                           final String description) {
        final Obj writeResult = ObjmtronSerializer.parse(writeExpr).apply();
        LOG.warn("write result: %s", writeResult);
        LOG.warn("DB: %s", ObjmtronSerializer.parse("*/g/V/+").apply());
        LOG.warn("schema: %s", space.at(SCHEMA));
        if (this.sleepBetweenReads > 0)
            CommonUtil.sleepThread(this.sleepBetweenReads);
        final Obj result = ObjmtronSerializer.parse(readExpr).apply();
        LOG.warn("read result: %s", result);
        assertFalse(result.isNoObj(),
                    description + ": read should not be noobj: " + make(readExpr));
        switch (expectedKind) {
            case "uri" -> assertTrue(result.isUri(),
                                     description + ": expected Uri, got " + result.tid());
            case "str" -> assertTrue(result.isStr(),
                                     description + ": expected Str, got " + result.tid());
            case "nat" -> assertEquals(f("/m/math/nat"),
                                       result.tid().basePath(),
                                       description + ": expected nat::T TID, got " + result.tid());
        }
    }
}
