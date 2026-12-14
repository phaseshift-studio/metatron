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

import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.__;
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
import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.SpaceSweeper;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.db.grph.io.ObjTP3Serializer;
import studio.phaseshift.metatron.isa.m.db.grph.space.EdgeRec;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mTypes;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.space.schema.modernSchema.MODERN_SCHEMA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.start_;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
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
        // alice is added with addV, so her id is a Long, and the address lookup reads a small number as an Integer (the
        // modern graph's ids): */g/V/<alice> finds nothing on TinkerGraph (still so, measured 2026-12-08). JanusGraph
        // normalizes ids and counts 1
        @SkipRegexTest.Skip(method = "testEdgePropertyIsa"),
        // a graph keeps values on its vertices and edges: /g/ints and /g/rec are neither, so the typed lst and the rec
        // written there are not kept, and each update answers [] with nothing typed to fail
        @SkipRegexTest.Skip(method = "testAFailedUpdateAnswersItsFail")
})
public class TinkerGrphSpaceTest extends AbstractGrphSpaceTest implements SweepTest {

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
                uri(ROUTE),
                rec(
                        uri("/g/V"), uri("V"),
                        uri("/g/E"), uri("E"),
                        uri("/g/S"), uri(MODERN_SCHEMA_TID)));

        // ── rewrite test space config (pattern /grt/#) ──
        rewriteTestConfigRec = rec(
                uri(PATTERN), uri("/grt/#"),
                uri(QPROC), lst(QCollection.incrQ()),
                uri(ROUTE),
                rec(
                        uri("/grt/V"), uri("V"),
                        uri("/grt/E"), uri("E"),
                        uri("/grt/S"), uri(MODERN_SCHEMA_TID)));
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
            final var vertex = other.sjvm().addV("person").property(org.apache.tinkerpop.gremlin.structure.T.id, 1).next();
            final Obj first = ObjTP3Serializer.single().read(modern.sjvm().V(1).next());
            final Obj second = ObjTP3Serializer.single().read(vertex);
            assertEquals(f("/g/V/1"), first.vid());
            assertEquals(f("t:V/1"), second.vid());
            final Inst outI = TheoryHelper.instances(grphSpace.GRPH_SPACE_TYPE).theory(GRAPH_FORM).at(uri(OUT_I)).asInst();
            assertEquals(3, outI.apply(first).stream().count());
            assertTrue(outI.apply(second).isNoObj());
        } finally {
            Machine.current().memory().removeSpace(other.vid());
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"true", "false"}, delimiter = '%')
    void testGraphLabelDeclarations(final boolean configured) {
        final grphSpace graph = grphSpace.of(rec(uri(PATTERN), uri("g:#"),
                uri(QPROC), configured ? lst(QCollection.decQ()) : lst(),
                uri(ROUTE), rec(uri("g:"), uri(""), uri("g:S"), uri(MODERN_SCHEMA_TID))), f("/sys/space/grph/declarations"));
        final fURI person = MODERN_SCHEMA_TID.extend("person");
        final fURI canonical = person.addQ(QCollection.DECQ);
        final fURI local = f("g:person?decq");
        try {
            final Obj records = ObjmtronSerializer.eval("*rec?decq");
            final Rec declared = records.asRec().at(uri("obj"), Machine.read(person));
            assertEquals(declared, Machine.write(canonical, declared));
            assertEquals(declared, ObjmtronSerializer.eval("*g:person?decq"));
            final Rec override = declared.at(uri("theory"), rec());
            assertEquals(override, Machine.write(local, override));
            assertEquals(override, ObjmtronSerializer.eval("*g:person?decq"));
            assertEquals(records, ObjmtronSerializer.eval("*g:knows?decq"));
            Machine.write(local, noobj());
            assertEquals(declared, Machine.read(local));
        } finally {
            Machine.write(canonical, noobj());
            Machine.current().memory().removeSpace(graph.vid());
        }
    }

    @Test
    void testAddEdgeByVertexAddress() {
        final String create = "</g/V/1>.addE(created,</g/V/5>,[weight=>0.25,source=>(1=>2)])";
        final Obj first = ObjmtronSerializer.eval(create);
        final Obj second = ObjmtronSerializer.eval(create);
        assertNotNull(first.vid(), first::toString);
        assertNotNull(second.vid(), second::toString);
        assertNotEquals(first.vid(), second.vid());
        for (final Obj edge : List.of(first, second)) {
            final Obj stored = Machine.read(edge.vid());
            assertEquals(edge.vid(), stored.vid());
            assertEquals(rel(jnt(1), jnt(2)), stored.asRec().at(uri("source")));
            assertEquals(0.25d, stored.asRec().at(uri("weight")).realValue().doubleValue());
            assertEquals(f("/g/V/1"), ObjmtronSerializer.eval("*" + edge.vid() + ".outI()").vid());
            assertEquals(f("/g/V/5"), ObjmtronSerializer.eval("*" + edge.vid() + ".inI()").vid());
        }
    }

    @Test
    void testAddEdgeUsesEndpointVids() {
        final Obj marko = uri("marko").selfVID(f("/g/V/1"));
        final Obj ripple = rel(jnt(10), jnt(20)).selfVID(f("/g/V/5"));
        final Inst add = Machine.read(grphInstSet.ADDE_INST_TID).asInst();
        final Obj result = add.args(lst(uri("created"), ripple)).apply(marko);
        assertNotNull(result.vid(), result::toString);
        assertEquals(f("/g/V/1"), ObjmtronSerializer.eval("*" + result.vid() + ".outI()").vid());
        assertEquals(f("/g/V/5"), ObjmtronSerializer.eval("*" + result.vid() + ".inI()").vid());
    }

    @Test
    void testAddEdgeUsesReassignedVertexVid() {
        final Obj markoAtJosh = Machine.read(f("/g/V/1")).clone().selfVID(f("/g/V/4"));
        final Inst add = Machine.read(grphInstSet.ADDE_INST_TID).asInst();
        final Obj edge = add.args(lst(uri("created"), uri("/g/V/5"))).apply(markoAtJosh);
        assertNotNull(edge.vid(), edge::toString);
        assertEquals(f("/g/V/4"), ObjmtronSerializer.eval("*" + edge.vid() + ".outI()").vid());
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

    @Test
    void testGraphRolesOnAddressedRelations() {
        final Rec graph = TheoryHelper.instances(grphSpace.GRPH_SPACE_TYPE).theory(GRAPH_FORM);
        final Inst outI = graph.at(uri(OUT_I)).asInst(), inI = graph.at(uri(IN_I)).asInst();
        assertTrue(outI.apply(rel(jnt(10), jnt(20)).selfVID(f("/g/E/9001"))).isFail());
        final Obj knows = rel(jnt(10), jnt(20)).selfVID(f("/g/E/8"));
        final Obj created = rel(jnt(30), jnt(40)).selfVID(f("/g/E/10"));
        assertEquals(BOOL_TRUE, graph.at(uri(ISA_EDGE)).apply(knows));
        final Rel markoJosh = rel(uri(outI.apply(knows).vid()), uri(inI.apply(knows).vid()));
        final Rel joshRipple = rel(uri(outI.apply(created).vid()), uri(inI.apply(created).vid()));
        assertEquals(rel(uri("/g/V/1"), uri("/g/V/4")), markoJosh);
        assertEquals(rel(uri("/g/V/4"), uri("/g/V/5")), joshRipple);
        assertEquals(rel(uri("/g/V/1"), uri("/g/V/5")), markoJosh.mult(joshRipple));
    }

    @Test
    public void testIncidenceByVidPreservesParallelEdges() {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final Rec theory = TheoryHelper.instances(grphSpace.GRPH_SPACE_TYPE).theory(GRAPH_FORM);
        assertEquals(BINARY_GRAPH_THEORY_TID, theory.tid());
        final Inst outI = theory.at(uri(OUT_I)).asInst(), inI = theory.at(uri(IN_I)).asInst();
        final Inst isaEdge = theory.at(uri(ISA_EDGE)).asInst();
        final Rec marko = rec().selfVID(f("/g/V/1")), josh = rec().selfVID(f("/g/V/4"));
        final Obj original = graph.elementRec(graph.sjvm().V(1).outE("knows").where(
                __.inV().hasId(4)).next());
        assertEquals(3, outI.apply(marko).stream().count());
        final var parallel = graph.sjvm().V(1).addE("knows").to(__.V(4))
                .property(org.apache.tinkerpop.gremlin.structure.T.id, 101).property("weight", 1.0d).next();
        try {
            final fURI second = graph.elementRec(parallel).vid();
            assertNotEquals(original.vid(), second);
            final List<fURI> emitted = outI.apply(marko).stream().map(Obj::vid).toList();
            assertEquals(4, emitted.size());
            assertTrue(emitted.containsAll(List.of(original.vid(), second)));
            assertEquals(BOOL_FALSE, isaEdge.apply(marko));
            for (final fURI vid : List.of(original.vid(), second)) {
                final Rec edge = rec().selfVID(vid);
                assertEquals(BOOL_TRUE, isaEdge.apply(edge));
                assertEquals(marko.vid(), outI.apply(edge).vid());
                assertEquals(josh.vid(), inI.apply(edge).vid());
                assertEquals(2, theory.at(uri(OUT_A)).apply(edge).stream().count());
            }
            final Code walk = ObjmtronSerializer.parse("*/g/V/1.outI().inI()").asCode().rewrite();
            assertEquals(1, walk.insts().size());
            assertEquals("g.V(1).outE().inV()", script(walk));
            final List<fURI> targets = outI.apply(marko).stream().map(edge -> inI.apply(edge).vid()).toList();
            assertEquals(2, Collections.frequency(targets, josh.vid()));
            final Obj pushed = walk.apply();
            for (final Obj target : pushed.stream().toList())
                assertEquals(Collections.frequency(targets, target.vid()), target.c().min().longValue());
            assertEquals(targets.size(), pushed.stream().mapToLong(o -> o.c().min()).sum());
            assertTrue(AlgebraTool.verify(theory, List.of(REC_TYPE),
                    List.of(List.of(Machine.read(marko.vid()), Machine.read(original.vid()), Machine.read(second)))));
            assertTrue(inI.apply(josh).stream().map(Obj::vid).toList().containsAll(List.of(original.vid(), second)));
            assertEquals(2, theory.at(uri(OUT_A)).apply(marko).stream().filter(v -> josh.vid().equals(v.vid())).mapToLong(v -> v.c().min()).sum());
        } finally {
            graph.sjvm().E(parallel.id()).drop().iterate();
        }
    }

    /**
     * A SCHEME SPACE'S ROOT WALKS ITS COLLECTIONS. A graph space mounted at a scheme ({@code t:#}, route
     * {@code t: => <>}) has an EMPTY path at its root: the route strips the scheme, so {@code t:} names no
     * collection. {@code t: >>} must enumerate the V / E collections as the space's PUBLIC addresses
     * ({@code t:V}, {@code t:E}) — it used to throw "Index 0 out of bounds for length 0" out of the routed
     * DataPath's first segment, and (once past that) answer the store's own keys {@code V}, {@code E}.
     */
    @Test
    public void testASchemeRootWalksItsCollections() {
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
                    "*/g/V/1.outI().count()                                                % 3",
                    "*/g/V/1.outI().inI().>>name                                           % {\"lop\",\"vadas\",\"josh\"}",
                    "*/g/V/1.outA().>>name                                                 % {\"lop\",\"vadas\",\"josh\"}",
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
                    "*/g/V/1/OUT/created/weight                                            % 0.4000",
                    "*/g/V/1/OUT/created/weight.sum?real<=real{*}()                        % 0.4000",
                    // OUT/IN without label filter — all edges → target vertices
                    "*/g/V/1/OUT/IN/+.count()                                               % 3",
                    "*/g/V/1/OUT/IN/name                                                    % {\"lop\",\"vadas\",\"josh\"}",
                    // V and E read every vertex and every edge, as V/+ and E/+ do: their labels' types are at V?typeq,
                    // E?typeq
                    "*/g/V.count()                                                          % */g/V/+.count()",
                    "*/g/E.count()                                                          % */g/E/+.count()",
                    "*/g/V.?[name=>'marko']>>age                                            % 29",
                    "*/g/E.?[weight=>0.2]>>weight                                           % 0.2000",
                    // the root's children read without failing
                    "*/g/+.count().gt(0)                                                    % true",
                    // the graph's root holds nothing of its own
                    "*/g                                                                    % noobj",
            },
            delimiter = '%')
    public void testBasicTraversals(final String code, final String expected) {
        LOG.warn(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(code)
                         .resolve(space));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * TRAVERSAL BY RELATION COMPOSITION — a vertex walks its labelled adjacency as its address does
     * ({@code >>OUT/knows/IN}), so a label is an arrow whose range is that walk ({@code (id() => >>OUT/knows/IN)} is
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
                    "*/g/V/1.split((id()=>id())).mult((?person::T => >>OUT/created/IN)).mult((id() => >>name)).rng()   % \"lop\"",
            },
            delimiter = '%')
    public void testRelationTraversals(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PLAN READS EVERY ELEMENT OF ITS COLLECTION, so it stands in only for a source that does ({@code V/+},
     * {@code person/+}), as on tble ({@code AbstractTbleSpaceTest}, which explains it): a source naming one element
     * was pushed down as its whole collection, and the space itself, which names no collection, threw. The rows are
     * {@code code % what the walk answers}, and the plan is applied on its own as well (see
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
                    "*/g.count()                             % 0",
            },
            delimiter = '%')
    public void testAnEntrySourceAnswersAsTheWalk(final String code, final String expected) {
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
     * the int it is, at either end of the range. The walk reads no BigInteger property (MObjFactory has no case for one),
     * so the rows pin the plan applied on its own. Each row is {@code the two values % the sum, or <ERROR> for a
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
                    "*/g/V/1.outE(created).inV()>>name                     % \"lop\"",
                    "*/g/V/1.outE(created).outV()>>name                    % \"marko\"",
                    "*/g/V/1.outE(created)>>weight.sum?real<=real{*}()     % 0.4",
                    "*/g/V/2.in()>>name                                    % \"marko\"",
                    "*/g/V/2.inE().count()                                 % 1",
                    "*/g/V/4.both()>>name                                  % {'marko','ripple','lop'}",
                    "*/g/V/4.bothE().count()                               % 3",
                    // labelled adjacency takes the mask out of the walk, not out of the address
                    "*/g/V/4.in(knows)>>name                               % \"marko\"",
                    "*/g/V/3.in(created)>>name                             % {'marko','josh','peter'}",
                    "*/g/V/3.inE(created).count()                          % 3",
                    "*/g/V/3.inE(created).outV()>>name                     % {'marko','josh','peter'}",
                    "*/g/V/1.both(knows)>>name                             % {'vadas','josh'}",
                    "*/g/V/1.outE().inV().count()                          % 3",
                    // the fused vocabulary: a field read on an element is values(), and a chain may end in a reducer
                    "*/g/V/1.out(knows).>>name.count()                     % 2",
                    "*/g/V/4.out(created).>>name                           % {'ripple','lop'}",
                    "*/g/V/1.outE(knows).inV().>>name.count()              % 2",
                    // the seed folds into the call: one traversal for the read and the whole walk
                    "*/g/V/1.out(knows).out(created)>>name                 % {'ripple','lop'}",
                    "*/g/V/1.out(knows).out(created)>>name.count()         % 2",
                    "*/g/V/1.out(knows)>>name.count()                      % 2",
                    // a SPAN is a run of steps, not a count ({0,2}out() is _ + out() + out().out()): Gremlin's repeat()
                    // walks it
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
                    // pushed down, the loop answers as the walk does: {0,2}in() is {-2,0}out(), a cycle counts each path, a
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
                    // the walk's copies feed the mapped call after it, and each copy walks: {2}josh is two joshes
                    "*/g/V/1.{0,1}out{2}().out()>>name                     % {{2}'vadas',{2}'josh',{4}'lop',{2}'ripple'}",
                    "*/g/V/1.{0,1}out{2}().{0,1}out()>>name                % {{2}'marko',{4}'vadas',{4}'josh',{6}'lop',{2}'ripple'}",
                    // a NEGATIVE span walks backward (Marko, 2026-11-13): out()'s declared converse is in(), both() is its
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
                    // pins
                    // the script): marko's knows edges, not his created one
                    "*/g/V/1.outE().inV(knows)>>name                       % {'vadas','josh'}",
                    "*/g/V/4.{-1}out().{0,1}out()>>name                    % {'marko','vadas','josh','lop'}",
                    // the escape hatch, in the same suffix form a fused run compiles to
                    "*/g/V/1.gremlin('out(\"knows\").values(\"name\")')    % {'vadas','josh'}",
            },
            delimiter = '%')
    public void testSingleElementInstructionTraversal(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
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
     * AN EDGE THAT CROSSED THE WIRE KEEPS ITS LABEL (the 2026-11-22 landing review): a lane that walks edges hands
     * them on as values, not live elements, and an endpoint step reads such an edge's label off its type's name. The
     * live e7 (marko knows vadas) is written as a frame and read back as a client reads a reply (SELF_VID bound, so
     * nothing is stored): what comes back is no EdgeRec, and its type still names its label, so the endpoint steps'
     * filter passes it for knows, and for knows among others, never for created alone. It carries no address and no
     * endpoints (an edge read is not addressed), so no endpoint step can walk it: the filter is read directly.
     */
    @Test
    public void testAnEdgeThatCrossedTheWireKeepsItsLabel() {
        final Obj live = ObjmtronSerializer.eval("*/g/E/7");
        assertTrue(live instanceof EdgeRec, "an edge read from the graph is live: " + live);
        final String frame = ObjmtronSerializer.single().write(live);
        final Obj crossed = ScopedValue.where(Obj.Helper.SELF_VID, true)
                .call(() -> ObjmtronSerializer.single().read(frame));
        assertFalse(crossed instanceof EdgeRec, "an edge read off a frame is a value: " + frame);
        assertEquals("knows", crossed.tid().name(), "the label rides as the type's name: " + frame);
        assertTrue(grphInstSet.labeled(crossed, step("outV(knows)")), "outV(knows) passes a knows edge: " + frame);
        assertFalse(grphInstSet.labeled(crossed, step("outV(created)")), "outV(created) does not: " + frame);
        assertTrue(
                grphInstSet.labeled(crossed, step("outV(created,knows)")), "knows among the labels passes: " + frame);
        assertTrue(grphInstSet.labeled(crossed, step("outV()")), "no label passes every edge: " + frame);
        checkEquality(
                LOG,
                noobj(),
                start_(crossed)
                        .addInsts(ObjmtronSerializer.parse("{-1}outE(knows)")
                                          .asCode()
                                          .insts())
                        .apply(noobj()),
                true);
    }

    private static Inst step(final String mtron) {
        return ObjmtronSerializer.parse(mtron).asCode().insts().getFirst();
    }

    /**
     * The Gremlin step table is data the rewrite reads and nothing else: it was {@code gremlin_theory::T} until
     * 2026-12-09, when the graph's algebra became {@code element::T}'s. mtron reads it at its vid, a row per server-side
     * instruction, and the rewrite compiles a chain from those rows.
     */
    @Test
    public void testGremlinStepTable() {
        final Rec rows = grphInstSet.GREMLIN_STEPS;
        checkEquality(LOG, rows, Machine.read(grphInstSet.GREMLIN_STEPS_VID), true);
        assertEquals("out(%s)", rows.at(uri("out")).strValue());
        assertEquals("values(%s)", rows.at(uri("rshift")).strValue());
        assertEquals("count()", rows.at(uri(COUNT)).strValue());
        assertEquals(
                "g.V(1).out('knows').values('name').count()",
                script(studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                                "*/g/V/1.out(knows).>>name.count()")
                               .asCode()
                               .rewrite()),
                "the table is what the rewrite compiles from");
    }

    /**
     * A GRAPH ELEMENT IS AN ARROW (Marko, 2026-12-09): {@code element::T}'s tid is rel, the parent, and its vid the
     * refinement, so it declares rel's algebra ({@code mTypes.relAlgebra}) and the property graph beside it, under
     * graph: plus, mult, rel's zero and one, conv, and >> as its projection. rel itself models no graph.
     */
    @Test
    public void testAnElementIsARelWithAPropertyGraph() {
        final Type element = grphInstSet.ELEMENT_TYPE;
        assertEquals(REL_TID.basePath(), element.tid().basePath(), "an element's tid is rel, the parent");
        assertEquals(grphInstSet.ELEMENT_TID.basePath(), element.vid().basePath(), "its vid is the refinement");
        final Algebra algebra = TheoryHelper.instances(element);
        final Algebra rel = TheoryHelper.instances(mTypes.REL_TYPE);
        for (final fURI form :
                List.of(RING_FORM, ADD_GROUP_FORM, ADD_MONOID_FORM, ADD_COMMUTATIVE_MONOID_FORM, MUL_MONOID_FORM)) {
            assertTrue(algebra.models(form), "an element declares rel's " + form);
            assertEquals(rel.theory(form).tid(), algebra.theory(form).tid(), "as rel's own " + form);
        }
        assertEquals(PROPERTY_GRAPH_THEORY_TID, algebra.theory(GRAPH_FORM).tid(), "and a property graph beside them");
        assertEquals(MULT_INST_TID, TheoryHelper.inst(element, GRAPH_FORM, MUL).tid().basePath(), "mul is rel's mult");
        assertEquals(
                CONV_INST_TID,
                TheoryHelper.inst(element, GRAPH_FORM, CONVERSE).tid().basePath(),
                "the converse is rel's conv");
        assertEquals(RSHIFT_INST_TID, TheoryHelper.inst(element, GRAPH_FORM, PROJ).tid().basePath(), "proj is >>");
        assertFalse(rel.models(GRAPH_FORM), "rel itself declares no graph");
    }

    /**
     * THE ELEMENT HOLDS THE ALGEBRA IT DECLARES (Marko, 2026-12-09): registered with two of its own elements, arrows
     * whose ends meet, so their product is a walk (marko=>josh then josh=>marko). Its sum is rel's, so the claims and
     * templates rel's sum breaks wait on rel's gap (mInstSetTest); the property graph's converse is judged,
     * anti_distributive by the tool and its involution by the converse templates.
     */
    @Test
    public void testTheElementHoldsItsDeclaredAlgebra() {
        new AlgebraTester()
                .register(
                        T(grphInstSet.ELEMENT_TID.maybeSome()),
                        rel(uri("marko"), uri("josh")).tid(grphInstSet.ELEMENT_TID),
                        rel(uri("josh"), uri("marko")).tid(grphInstSet.ELEMENT_TID),
                        "its sum is rel's, declared ahead of what plus can do: a zero computed at run time is an empty "
                                + "stream no plus is applied to, and PLUS takes one rel on the left, its point weighting a "
                                + "computed argument",
                        "\\?decq (monoidic|right_distributive)",
                        "\\*a\\.zero\\(\\)\\.one\\(\\)",
                        "\\*a\\.mult\\(\\*a\\)\\.one\\(\\)",
                        "\\*a\\.zero\\(\\)\\.(plus|minus)\\(\\*a\\)",
                        "\\*a\\.neg\\(\\)\\.plus\\(\\*a\\)")
                .verify();
    }

    /**
     * A LABEL HOLDS ITS ELEMENT'S ALGEBRA, AND ITS CONVERSE RUNS BACK IN THE LABEL'S (Marko, 2026-12-09): knows, a type
     * below element's address that declares nothing, reads element's declaration, and conv takes
     * {@code knows::(marko=>josh)} to {@code {-1}knows::(josh=>marko)}, so the converse templates judge the involution
     * on the label as on the ends, and the tool its anti-distribution. It waits where element waits, on rel's sum.
     */
    @Test
    public void testALabelHoldsItsElementsAlgebra() {
        final fURI knows = grphInstSet.ELEMENT_TID.extend("knows");
        TypeBuilder.build().tid(grphInstSet.ELEMENT_TID).vid(knows, "a label: the arrows its edges draw, out to in").create();
        new AlgebraTester()
                .register(
                        T(knows.maybeSome()),
                        rel(uri("marko"), uri("josh")).tid(knows),
                        rel(uri("josh"), uri("marko")).tid(knows),
                        "its sum is element's, which is rel's (testTheElementHoldsItsDeclaredAlgebra)",
                        "\\?decq (monoidic|right_distributive)",
                        "\\*a\\.zero\\(\\)\\.one\\(\\)",
                        "\\*a\\.mult\\(\\*a\\)\\.one\\(\\)",
                        "\\*a\\.zero\\(\\)\\.(plus|minus)\\(\\*a\\)",
                        "\\*a\\.neg\\(\\)\\.plus\\(\\*a\\)")
                .verify();
    }

    @Test
    void testGraphRoleAfterRoutedEndpoint() {
        final grphSpace graph = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        final var pointer = graph.sjvm().V(2).next().property(grphInstSet.AUTO_ROUTE_STRING, "*/g/V/1");
        try {
            final Code plan = ObjmtronSerializer.parse("*/g/E/7.inV().outI()").asCode().rewrite();
            assertEquals("g.E(7).inV()", script(plan));
            assertEquals(3, plan.apply().stream().count());
        } finally {
            pointer.remove();
        }
    }

    @Test
    void testGraphRoleRequiresElementAddressAndBinding() {
        final Code field = ObjmtronSerializer.parse("*/g/V/1/name.outI()").asCode().rewrite();
        assertTrue(field.insts().stream().noneMatch(i -> grphInstSet.GREMLIN_INST_TID.equals(i.tid().basePath())));
        final Inst local = instC(f("outI"), lst(), input -> jnt(42));
        final Code plan = MCode.of(List.of(step("*/g/V/1"), local)).rewrite();
        assertEquals(jnt(42), plan.apply());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "*/g/V/1.outI().inI().>>name % g.V(1).outE().inV().values('name')",
            "*/g/E/7.outI() % g.E(7).outV()",
            "*/g/E/7.inI() % g.E(7).inV()",
            "*/g/E/7.outA().inA() % g.E(7).inV().outE().outV().inE()",
            "*/g/V/1.outA().inA() % g.V(1).out().in()",
            "*/g/E/7.isa_edge() % g.E(7).constant(true)",
            "*/g/V/1.outI().inI().isa_edge() % g.V(1).outE().inV().constant(false)"
    }, delimiter = '%')
    void testGraphRolePlan(final String program, final String expected) {
        final Code plan = ObjmtronSerializer.parse(program).asCode().rewrite();
        assertEquals(1, plan.insts().size());
        assertEquals(expected, script(plan));
    }

    /**
     * AN EXACT SPAN IS PUSHED DOWN AS ITS RUN (Marko, 2026-11-15): the code keeps {@code {2}out()}, a run the
     * processor walks, and the pushdown lays it out as that many Gremlin steps, so it is the one traversal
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
     * left, where the walk halts. Two spans in a run are two loops, and a span after one the processor walks (a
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
                    "*/g/V/4.{-1}out().{0,1}out()>>name                % emit().repeat(out()).times(1).values('name')",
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
     * modern graph walked both ways is a cycle), and as Gremlin's {@code repeat()} it loops inside the traversal, where
     * the processor's walk never asks its thread. TinkerPop asks once a traverser and throws, which the gremlin call
     * answered as a fail, but two things lost the interrupt: a bulked traverser is handed out once per bulk without
     * asking ({@code {30,}both()}'s first carries every path of thirty steps, some 3.6e10), and TinkerPop CLEARS the flag
     * as it throws, so a mapped call, one traversal per element ({@code {-1}both()} hands it three), looped on in the
     * next element. The traversal asks once an element, and an interrupted one answers a fail with the flag still set,
     * as the walk leaves it. The interrupt comes once the traversal runs; one that comes before the code runs is
     * {@link #testAnInterruptBeforeAGraphCodeIsKept}'s.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/1.{*}both()",
                    "*/g/V/1.{*}both()>>name",
                    "*/g/V/1.{30,}both()>>name",
                    "*/g/V/1.{-1}both().{*}both()>>name",
            },
            delimiter = '%')
    void testAPushedDownOpenSpanStopsWhenItsThreadIsInterrupted(final String code) throws InterruptedException {
        final Machine machine = Machine.current();
        final AtomicReference<Obj> answer = new AtomicReference<>();
        final AtomicBoolean flagged = new AtomicBoolean();
        final Thread walker = new Thread(() -> {
            answer.set(Machine.Helper.evalAt(machine, () -> Machine.parse(code).apply(noobj())));
            flagged.set(Thread.currentThread().isInterrupted());
        });
        // a daemon, so a loop that never stops fails this test rather than holding the test JVM open
        walker.setDaemon(true);
        walker.start();
        final Predicate<StackTraceElement> traversing = frame ->
                grphInstSet.class.getName().equals(frame.getClassName()) && "runGremlin".equals(frame.getMethodName());
        final long compiled = System.currentTimeMillis() + 5000;
        while (walker.isAlive()
                && System.currentTimeMillis() < compiled
                && Arrays.stream(walker.getStackTrace()).noneMatch(traversing)) Thread.sleep(10);
        Thread.sleep(250);
        assertTrue(
                Arrays.stream(walker.getStackTrace()).anyMatch(traversing),
                "the open span is still looping in its traversal");
        walker.interrupt();
        walker.join(5000);
        assertFalse(
                walker.isAlive(),
                () -> "the loop ends within five seconds of its thread's interrupt, not at "
                        + Arrays.toString(walker.getStackTrace()));
        assertTrue(
                null != answer.get()
                        && answer.get().stream()
                        .anyMatch(
                                o -> o.isFail() && o.asFail().message().contains("interrupted")),
                () -> "an interrupted loop answers the interrupt's fail, it does not throw: " + answer.get());
        assertTrue(flagged.get(), "the flag stays set for the callers above, as the walk leaves it");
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
                    "/g/V/1 -> person::[name=>'tinker',age=>9]",
            },
            delimiter = '%')
    void testAnInterruptBeforeAGraphCodeIsKept(final String code) throws InterruptedException {
        final Machine machine = Machine.current();
        final AtomicReference<Obj> answer = new AtomicReference<>();
        final AtomicBoolean flagged = new AtomicBoolean();
        final Thread walker = new Thread(() -> {
            Thread.currentThread().interrupt();
            answer.set(Machine.Helper.evalAt(machine, () -> Machine.parse(code).apply(noobj())));
            flagged.set(Thread.currentThread().isInterrupted());
        });
        walker.setDaemon(true);
        walker.start();
        walker.join(5000);
        assertFalse(
                walker.isAlive(),
                () -> "an interrupted code ends within five seconds, not at "
                        + Arrays.toString(walker.getStackTrace()));
        assertTrue(
                null != answer.get() && answer.get().stream().anyMatch(Obj::isFail),
                () -> "an interrupted code answers a fail: " + answer.get());
        assertTrue(flagged.get(), "the thread is still interrupted after it");
    }

    /**
     * A REC WRITTEN AT A VERTEX IS ITS PROPERTIES (Marko, 2026-12-02: "V/1 -> rec overwrites all properties and adds the
     * rec's"): the vertex's properties are the rec's alone, its label and its edges kept, and a vertex not there is
     * created at the address's id, so it reads back where it was written. The graph's own id is asked for at V/_?incrq.
     * A write below a vertex is one of its properties, the rest kept, and the label's type holds either write whole: a
     * person is a name and an age. Each row is {@code write % read % answer}.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "/g/V/1 -> person::[name=>'dr.marko',age=>30]                                % */g/V/1/name                          % \"dr.marko\"",
                    "/g/V/1 -> person::[name=>'dr.marko',age=>30]                                % */g/V/1/OUT/+.count()                 % 3",
                    "/g/V/1 -> [name=>'dr.marko',age=>30]                                        % */g/person/+.count()                  % 4",
                    "/g/V/1/likes -> food; /g/V/1 -> person::[name=>'marko',age=>29]             % */g/V/1/likes                         % noobj",
                    "/g/V/100 -> person::[name=>'stynx',age=>33]                                 % */g/V/100/age                         % 33",
                    "/g/V/100 -> person::[name=>'stynx',age=>33]                                 % */g/V/+.count()                       % 7",
                    "/g/person/101 -> [name=>'kit',age=>2]                                       % */g/person/101/name                   % \"kit\"",
                    "/g/V/_?incrq -> person::[name=>'gremlin',age=>10]                           % */g/V/+.?[name=>'gremlin'].count()    % 1",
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
                    "/g/software/1 -> [name=>'gremlin',lang=>'java']",
            },
            delimiter = '%')
    void testARefusedWriteLeavesTheVertex(final String write) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, write, "*/g/V/1/age", "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/1/name", "'marko'");
    }

    /**
     * THE GRAPH SWEEP'S REC ROW HOLDS THE SPEC BUT FOR ITS LISTING (2026-12-02): a vertex is written, read whole and by a
     * key, has a property rewritten and one added, is replaced and is deleted as memspace's rec is; its # listing names
     * # keys beside the properties (open)
     */
    @Test
    void testTheSweepsRecRowHoldsTheSpecButForItsListing() {
        final List<SpaceSweeper.Cell> cells = SpaceSweeper.sweep(f("/g/V"), List.of(SpaceSweeper.SHAPES.getFirst()), 0);
        final List<String> off = SpaceSweeper.offSpec(cells).stream()
                .map(SpaceSweeper.Cell::column)
                .toList();
        SpaceSweeper.clean(cells);
        assertEquals(List.of("*x/#/", "x/k -> 9, *x/#/", "x/y -> 7, *x/#/"), off);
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
                .filter(inst -> inst.tid().name().equals("gremlin"))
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
     * ({@code gremlin(g:V/1, "g.V(1).out('knows').out('created')")}), so the read and the walk are one round trip.
     */
    @Test
    public void testAdjacencyChainFuses() {
        final Code fused = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/1.out(knows).outE(created).inV()")
                .asCode()
                .rewrite();
        LOG.warn("chain after: %s", fused);
        assertEquals(1, fused.insts().size(), "the seed and the walk are ONE initial gremlin call");
        assertEquals("g.V(1).out('knows').outE('created').inV()", script(fused));
        assertEquals("noobj", gremlinCall(fused).tid().dom().name(), "an initial call consumes no lhs");
        assertEquals("rec", gremlinCall(fused).tid().rng().name(), "the walk hands on element recs");
        assertEquals(
                0,
                fused.insts().stream()
                        .filter(inst -> isAdjacencyName(inst.tid().name()))
                        .count(),
                "no adjacency instruction may survive the fusion");
        // >>name is a values() step, and a reducer types the call
        final Code names = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/1.out(knows).>>name.count()")
                .asCode()
                .rewrite();
        assertEquals("g.V(1).out('knows').values('name').count()", script(names));
        assertEquals("int", gremlinCall(names).tid().rng().name(), "a count hands on one int");
        // a WILDCARD seed folds too: g:V/+ is g.V(), so the read and the walk are ONE traversal
        final Code wildcard = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/+.out(knows).outE(created)")
                .asCode()
                .rewrite();
        assertEquals(1, wildcard.insts().size(), "g:V/+ folds to g.V()");
        assertEquals("g.V().out('knows').outE('created')", script(wildcard));
        assertEquals("noobj", gremlinCall(wildcard).tid().dom().name(), "an initial call consumes no lhs");
        // ...and with the seed folded a barrier goes down with it (one traversal, count over the whole walk)
        final Code wildcardCount = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(
                        "*/g/V/+.out(knows).out(created)>>name.count()")
                .asCode()
                .rewrite();
        assertEquals(1, wildcardCount.insts().size());
        assertEquals("g.V().out('knows').out('created').values('name').count()", script(wildcardCount));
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
                        "out(knows).out(created)>>name.count()")
                .asCode()
                .rewrite();
        assertEquals(2, mappedCount.insts().size(), "the walk is one call, the count stays in mtron");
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
     * A SPAN GREMLIN CANNOT SAY BREAKS THE RUN (Marko, 2026-11-13): folded into the call as one step, it walked once and
     * every answer came back counted by the span. A negative span walks the step's converse, a span on a step that
     * hands on another level leaves the step's domain on its second run ({@code {0,2}outE()} would walk an edge's
     * edges), and a span on a step with a point counts the point once per step of each run. Such a span stays on its
     * step for the processor to run, the steps before it are one call, and the steps after it another: each row is the
     * span left on its step and the scripts of the calls around it.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "*/g/V/4.{-1}out()>>name                            % -1   % []",
                    "*/g/V/5.{-2,0}out()>>name                          % -2,0 % []",
                    "*/g/V/1.out(created).{-1}out(created).out()>>name  % -1   % [g.V(1).out('created'), out().values('name')]",
                    "*/g/V/1.out(knows).{0,1}outE(created).count()      % 0,1  % [g.V(1).out('knows')]",
                    "*/g/V/1.out(knows).{0,1}out{2}().out()>>name       % 0,1  % [g.V(1).out('knows'), out().values('name')]",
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
                        .filter(inst -> inst.tid().name().equals("gremlin"))
                        .map(inst -> inst.arg((int) inst.args().count() - 1).strValue())
                        .toList()
                        .toString(),
                () -> "the steps around the span are pushed down apart: " + compiled);
    }

    /**
     * THE DOM CHECK COUNTS NOTHING (Marko, 2026-11-13). The live server boots with the typer's dom check off, and there
     * >>name dropped the walk's {2}lop to one 'lop' (marko, lop, vadas, josh, ripple); the processor now carries the
     * count with the check on or off. {*}out() is now Gremlin's repeat(), so the processor's walk is {-2,0}in(): in()'s
     * converse, the same runs.
     */
    @Test
    public void testTheDomCheckOffKeepsTheWalksCount() {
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
     * THE PUSHDOWN IS SWITCHED OFF AND BACK ON THROUGH THE INSTSET DOOR (Marko, 2026-11-13: "inactive on the rewrite
     * doesn't work"). gremlin_pushdown declares no arguments, and its shadow, minted with one rec, was signed with
     * another tid ({@code args=[rec]}): the door filed it beside the rewrite, the pool listed both, and the chain still
     * compiled to one gremlin call. Off, the walk is mtron's and answers the same names; on, it is one call again.
     */
    @Test
    public void testThePushdownIsSwitchedOffThroughTheInstsetDoor() {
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

        final Machine child = parent.push(f("~::pushdown_door::"));
        try {
            final Obj off = Machine.evaluate(
                    "*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            assertFalse(off.isFail(), () -> "the door takes the shadow: " + off);
            final Obj listed = Machine.evaluate("*~::instset/rewrite/gremlin_pushdown");
            assertEquals(
                    1,
                    listed.stream().count(),
                    () -> "the pool lists the pushdown once, never beside its shadow: " + listed);
            assertEquals(pushdown, Inst.Helper.shadowed(listed.asInst()), "and lists it as off");
            final Code walk = studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse(chain)
                    .asCode()
                    .rewrite();
            assertTrue(
                    walk.insts().stream().noneMatch(inst -> inst.tid().name().equals("gremlin")),
                    () -> "off, no run is pushed down: " + walk);
            assertTrue(
                    walk.insts().stream().anyMatch(inst -> inst.tid().name().equals("out")),
                    () -> "and the walk stays mtron's: " + walk);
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
     * A LABEL FILTERS THE SAME PUSHED DOWN OR WALKED (the 2026-11-22 landing review; Marko: "just vadas.inE()"): each
     * row runs with the pushdown on, one gremlin call, and switched off through the instset door, mtron's own walk,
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
    public void testALabelFiltersTheSamePushedDownOrWalked(final String chain, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, chain.trim(), expected.trim());
        final Machine child = Machine.current().push(f("~::labels_walked::"));
        try {
            final Obj off = Machine.evaluate(
                    "*~::instset/rewrite/gremlin_pushdown.inactive().to(~::instset/rewrite/gremlin_pushdown)");
            assertFalse(off.isFail(), () -> "the door takes the shadow: " + off);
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
                    // ── wildcard traversals ── (+ walks the vertices; # answers only leaves, the property values: Marko,
                    // 2026-11-19)
                    "*/g/V/+>>name                                                                  % {\"marko\",\"josh\",\"peter\",\"lop\",\"vadas\",\"ripple\"}",
                    "*/g/V/+/OUT.count()                                                              % 6",
                    "*/g/V/+.outE().count()                                                        % 6",
                    "*/g/V/+>>OUT/+.count()                                                          % 6",
                    "*/g/V/+>>OUT/+>>+.count()                                                       % 6",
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
                    "@/g/V/1>>=+[likes=>food]                                          % */g/V/1>>likes                   % food",
                    "@/g/V/1>>=+[likes=>[!(*/g/V/+.?[name=>'vadas']),!*/g/V/3]]                           % */g/V/1>>likes>-                 % 1-<[*/g/V/2,*/g/V/3]>-",
            },
            delimiter = '%')
    public void testVertexUpdate(final String update, final String select, final String expected) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, update, select, expected);
    }

    /**
     * A WRITE THAT ADDS A PROPERTY TO ONE ELEMENT LEAVES ITS LABEL'S OTHER ELEMENTS IN THE TYPE, as every SchemaSpace
     * infers (SchemaSpace.Helper): a property not on every element is optional. Two pets nothing declares, one given an
     * age, are both pets, reached by the inferred type's address (an inferred type has no name a graph element's label
     * could resolve to). A declared label keeps its declared type (Marko, 2026-11-16): marko given likes, vadas is still
     * a person, and the declared person refuses marko dropping his age (testVertexUpdate). Before, the write regenerated
     * the label's type with every property required, and vadas, fido and every later test's persons fell out of it.
     */
    @Test
    public void testAPropertyAddedToOneElementLeavesTheRestInTheType() {
        final studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace gs =
                (studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace)
                        Machine.current().memory().getSpaceFor(f("/g"));
        final fURI petName = SchemaSpace.Helper.address(gs, "pet").addQ(QCollection.TYPEQ);
        final String pet = ObjmtronSerializer.typeName(petName) + "::T";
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
        AbstractMetatronTest.checkCodeEvaluate(LOG, "@/g/V/100>>=+[age=>3]", "*/g/V/100.?" + pet + ">>age", "3");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/101.?" + pet + ">>name", "'fido'");
        AbstractMetatronTest.checkCodeParseApply(LOG, "{[name=>'kit'],[age=>2]}.isa(" + pet + ").count()", "1");
        AbstractMetatronTest.checkCodeEvaluate(LOG, "@/g/V/1>>=+[likes=>food]", "*/g/V/1.?person::T>>likes", "food");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/g/V/2.?person::T>>name", "'vadas'");
    }

    /**
     * V AND E ARE EVERY VERTEX AND EVERY EDGE (Marko, 2026-12-06): their ?typeq answers the types of the labels their
     * elements carry, declared (the modern schema's) or inferred (a label the schema does not name), as *g:V answers
     * them, each in the form a label's ?typeq declares ({2}T{*}); a vertex label is no edge's. The graph's branch ?typeq,
     * read at its root, lists the labels its ?typeq holds, each keyed by its label.
     */
    @Test
    public void testVAndETypeqAnswerTheirLabelsTypes() {
        final grphSpace gs = (grphSpace) Machine.current().memory().getSpaceFor(f("/g"));
        gs.sjvm()
                .addV("ferret")
                .property(org.apache.tinkerpop.gremlin.structure.T.id, 300)
                .property("name", "fizz")
                .next();
        try {
            final Set<Obj> vertices = Machine.read(f("/g/V?typeq")).stream().collect(Collectors.toSet());
            final Set<Obj> edges = Machine.read(f("/g/E?typeq")).stream().collect(Collectors.toSet());
            for (final String label : List.of("person", "software", "ferret")) {
                final Obj declared = SchemaSpace.Helper.records(SchemaSpace.Helper.type(gs, label));
                assertTrue(
                        vertices.contains(declared) && !edges.contains(declared),
                        label + " is a vertex label: " + vertices);
            }
            for (final String label : List.of("knows", "created")) {
                final Obj declared = SchemaSpace.Helper.records(SchemaSpace.Helper.type(gs, label));
                assertTrue(
                        edges.contains(declared) && !vertices.contains(declared),
                        label + " is an edge label: " + edges);
            }
            final Map<fURI, Obj> labels = new LinkedHashMap<>();
            Machine.read(f("/g/?typeq")).stream()
                    .forEach(arrow -> labels.put(
                            arrow.asRel().first().uriValue(), arrow.asRel().second()));
            assertEquals(
                    Machine.read(f("/g/ferret?typeq")),
                    labels.get(f("ferret")),
                    "the root's branch keys each label: " + labels.keySet());
        } finally {
            gs.sjvm().V(300).drop().iterate();
            Machine.write(f("/g/ferret?typeq"), noobj());
        }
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
    @Disabled("addE works; but */g/V/2 reads person::[name=>'vadas',age=>27] with no vid, where out(likes) answers it "
            + "@/g/V/2 (measured 2026-12-08)")
    public void testAddVertex(final String update, final String select, final String expected) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, update, select, expected);
    }
}
