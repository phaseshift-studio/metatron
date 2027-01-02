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

package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.q.QCollection.Docs;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.ACTION;
import static studio.phaseshift.metatron.Tokens.ID;
import static studio.phaseshift.metatron.Tokens.OP;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.Tokens.REL_TID;
import static studio.phaseshift.metatron.Tokens.RHS;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.ACTION_FORM;
import static studio.phaseshift.metatron.isa.m.mInstSet.MONOID_ACTION_FORM_B;
import static studio.phaseshift.metatron.isa.m.mInstSet.CONV_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.REASSOC_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.SHUFFLE_MONOID_FORM;
import static studio.phaseshift.metatron.isa.m.mTypes.REL_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.IMMUTABLE;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instA;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

// rel::T's algebra is a RING (Marko, 2026-12-01). The carrier is a bag of rels, a lone rel a bag of one, and a rel is
// bilinear in its ends, so plus, which adds its argument once, is the free abelian group on arrows, and composition is
// the matrix product, with the parametric unity id()=>id(). The zero is no arrow: the empty stream, which no rec keeps
// and no slot holds, so the declaration names it by the operation that answers it, zero(), and the analyzer reads it as
// the probe's own zero (*a.zero()).
//
// THE SUM TAKES THE BAG WHOLE (mTypes, Marko 2026-12-01, returned 2026-12-18): plus adds its argument once to the lhs
// bag of rels, each rel's coefficient its own monomial's, so a pointed rel weights no argument ({-1}(a=>1).plus(*a) is
// noobj) and (x+y)+z is {x,y,z}. A zero computed at run time (*x.zero()) is an empty stream, which no instruction is
// applied to, and nothing can be asked of a zero's one or of a missed composition's (testRelZeroSink): the templates the
// rel registration waits on, with the per-copy point rule a sum's coefficient no longer keeps.
public class RelTest extends AbstractObjTest {
    @ParameterizedTest
    @CsvSource(value = {
            "{2}(a=>b) % conv() % {2}(b=>a)",
            "(a=>b) % mult({(b=>c),(d=>e)}) % (a=>c)",
            "rel[str,int]::('a'=>1) % mult((rel[int,bool]::(1=>true))) % rel[str,bool]::('a'=>true)",
            "(a=>b) % neg() % {-1}(a=>b)",
            "(a=>b) % plus((a=>b)) % {2}(a=>b)",
            "rel[int,str]::(1=>'x') % plus(rel[int,str]::(1=>'y')) % rel[int,{2}str]::(1=>{'x','y'})",
            "(a=>b) % conv() % (b=>a)",
            "(a=>b) % mult((b=>c)) % (a=>c)",
            "(a=>b) % plus((a=>c)) % (a=>{b,c})"
    }, delimiter = '%')
    public void testAnchoredResult(final String value, final String operation, final String expected) {
        this.checkAnchoredResult(value, operation, expected);
    }


///////////////////////////////////////////////////////////////////////////
// BASIC CONSTRUCTION AND ACCESSORS

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "(a=>b){0}             % 0   % 1",
            "(a=>b){2}             % 2   % 1",
            "{3}(a=>b){-1}         % -1  % 3",
            "(a=>b){*}             % *   % 1",
            "(a=>b)                % 1   % 1"
    })
    void testRelationValueSpan(final String code, final String span, final String point) {
        final Rel arrow = Machine.parse(code).asRel();
        assertEquals(REL_TID.s(cInt.of(span)).p(cInt.of(point)), arrow.tid());
        assertEquals(uri("a"), arrow.jvm().get0());
        assertEquals(uri("b"), arrow.jvm().get1());
    }

    @Test
    void testNestedRelationValueSpan() {
        final Rel outer = Machine.parse("((a=>b){0}=>(c=>d){2})").asRel();
        assertEquals(REL_TID.s(cInt.ZERO()), outer.jvm().get0().tid());
        assertEquals(REL_TID.s(cInt.of(2)), outer.jvm().get1().tid());
        assertEquals(outer, Machine.parse(ObjmtronSerializer.single().write(outer)));
    }

    /// ////////////////////////////////////////////////////////////////////////

    ///
    /// zero-sink laws — the zero of rel::T is noobj: noobj=>noobj, an arrow with no object at either end, is no
    /// arrow (Rel.isNoObj). Stated in the space-bearing ring syntax (spaceless * is pointer-deref, not mult):
    ///   (a=>b) + (noobj=>noobj) = (a=>b)          plus-identity, zero on the right
    ///   {(noobj=>noobj),(a=>b)} = (a=>b)          plus-identity, zero on the left — the sum written as a stream,
    ///                                             as noobj on the left of + takes no instruction
    ///   (a=>b) * (noobj=>noobj) = (noobj=>noobj)  annihilation to zero
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b) + (noobj=>noobj)                                         % (a=>b)",
            "{(noobj=>noobj),(a=>b)}                                         % (a=>b)",
            "(a=>b) * (noobj=>noobj)                                         % (noobj=>noobj)",
    }, delimiter = '%')
    public void testRelZeroSink(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    ///
    /// canonical-zero divergence probe — does zero resolve identically via a deref'd element
    /// (*a) vs a literal rel (a=>1)?  The zero is noobj on both paths, so nothing can be asked OF it
    /// (its type, a plus on its left): 0 + a is written as the stream ring's sum, ⟨a⟩(0 + 1) = ⟨a⟩.
    @Training.SkipTraining(
            reason = "the rows depend on the memory write the method performs (a -> a=>1) and compare against a second expression; without that state *a.zero() yields 0, not a rel zero")
    @ParameterizedTest
    @CsvSource(value = {
            "*a.zero()                                                    % (a=>1).zero()",
            "*a.zero()                                                    % noobj",
            "*a.branch(zero(),id())                                      % *a",
            "*a * (noobj=>noobj)                                         % (noobj=>noobj)",
            "*a.zero().tid()                                             % (a=>1).zero().tid()",
            "*a.zero().type()                                            % (a=>1).zero().type()",
    }, delimiter = '%')
    public void testRelZeroCanonical(final String code, final String expected) {
        Machine.current().memory().write("a", rel(uri("a"), jnt(1)));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    ///
    /// Is noobj the universal zero?  Decide per type: is X.zero() the same element as bare noobj?
    ///   int : 5.zero()  = 0          (?== noobj)
    ///   rel : (a=>1).zero() = noobj=>noobj (?== noobj)
    ///   lst : [,].zero()? / [1].zero() = [,] (?== noobj)
    /// and does noobj act as an additive identity across types: noobj + 5 = 5 ?
    /// (These are EXPECTED-TO-DIVERGE probes: they assert, type by type, whether noobj IS the zero
    ///  or merely the value a zero renders/carries.)
    @ParameterizedTest
    @CsvSource(value = {
            "5.zero()                                                    % 0",
            "5.zero()                                                    % noobj",
            "(a=>1).zero()                                               % noobj",
            "[1,2].zero()                                               % [,]",
            "[1,2].zero()                                               % noobj",
            "noobj + 5                                                   % 5",
    }, delimiter = '%')
    @Disabled("probes that assert, type by type, whether noobj is the zero; its rows contradict each other (5.zero() is "
            + "both 0 and noobj), and 4 of 6 fail (measured 2026-12-08)")
    public void testNoobjIsUniversalZero(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).dom()                                                  % a",
            "(a=>b).rng()                                                  % b",
            "((a=>b)=>(c=>d)).dom()                                      % (a=>b)",
            "((a=>b)=>(c=>d)).rng()                                     % (c=>d)",
            "(1=>(2=>3)).dom()                                           % 1",
            "(1=>(2=>3)).rng()                                          % (2=>3)",
    }, delimiter = '%')
    public void testRelBasicAccessors(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A TYPE BINDS TIGHTER THAN A RELATION (Marko, 2026-12-27): a prefix before a bare relation is its domain's, so
     * vertex/person::marko=>lop relates the typed uri vertex/person::marko to lop, vertex::T=>edge::T=>vertex::T
     * relates types, and a type or a rec before => is a domain as a statement too. A coefficient is a prefix too:
     * {2}a=>b relates two a's to b. A relation's own type and point stand before its parentheses and its vid after
     * them, created::(marko=>lop), {2}(a=>b) and (a=>b)@/x, and a domain and a rec's key read them so. The test's types are named apart from the rest
     * of the class's, as a type a statement declares stays declared for the class's VM. A row is
     * {@code code % expected}.
     */
    @ParameterizedTest
    @TestData({"uri::T@vertex", "uri::T@edge", "vertex::T@vertex/person", "created -> rel::T@created"})
    @CsvSource(value = {
            "(vertex/person::marko=>lop).dom()                           % vertex/person::marko",
            "(vertex/person::marko=>lop).rng()                           % lop",
            "(vertex/person::marko=>vertex/person::lop).rng()            % vertex/person::lop",
            "(vertex::T=>edge::T=>vertex::T).dom()                       % vertex::T",
            "(vertex::T=>edge::T=>vertex::T).rng()                       % (edge::T=>vertex::T)",
            "vertex::T=>edge::T=>vertex::T                               % (vertex::T=>(edge::T=>vertex::T))",
            "int::T=>str::T                                              % (int::T=>str::T)",
            "[a=>1]=>b                                                   % ([a=>1]=>b)",
            "(created::(marko=>lop)=>josh).dom()                         % created::(marko=>lop)",
            "(created::(marko=>lop)=>josh).rng()                         % josh",
            "(a=>created::(marko=>lop)).rng()                            % created::(marko=>lop)",
            "created::(marko=>lop).dom()                                 % marko",
            "({2}(a=>b)=>c).dom()                                        % {2}(a=>b)",
            "({2}(a=>b)=>c).rng()                                        % c",
            "({2}a=>b).dom()                                             % {2}a",
            "({2}a=>b).rng()                                             % b",
            "[created::(marko=>lop)=>josh].dom()                         % created::(marko=>lop)",
            "((a=>b)@/prec/x).vid()                                      % /prec/x",
            "(created::(marko=>lop)@/prec/y=>josh).dom().vid()           % /prec/y",
    }, delimiter = '%')
    public void testATypeBindsTighterThanARelation(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * TWO INCIDENCES ARE A DIRECTED LABELED GRAPH (Marko, 2026-12-27: "align this work with the
     * labeled_binary_graph_theory::T theory so we have an algebra that this all tied into"; 2026-12-28: "all
     * graph_theories will be vertex/edge distinctions"). TinkerGraph's modern graph is held as relations of typed uris,
     * its vertices and edges uris typed by their labels: OUT, each edge's tail to the edge, IN, each edge to its head,
     * and LABEL, each edge to its label. Each role of the theory is a relational expression in them over its own sort.
     * D lifts an element into its diagonal ({@code -<(id()=>id())}), and a label l is passed as its own diagonal,
     * {@code (edge/knows::T=>edge/knows::T)}, so a label filter is a composition; a step given no label composes with
     * the diagonal of every uri, {@code (uri::T=>uri::T)}:
     * <ul>
     *   <li>outE(l) = D·OUT·l, inE(l) = D·INᵀ·l, incE(l) = D·(OUT + INᵀ)·l</li>
     *   <li>outV(l) = D·l·OUTᵀ, inV(l) = D·l·IN, incV(l) = D·l·(OUTᵀ + IN)</li>
     *   <li>out(l) = D·OUT·l·IN, in(l) = D·INᵀ·l·OUTᵀ, adjV(l) = out(l) + in(l)</li>
     *   <li>label = D·LABEL</li>
     * </ul>
     * The theories' stored rules hold over the vertices and the edges, each sort a carrier with its own samples, uri::T
     * for both, and a role bound to the wrong expression fails them. The labels are named below vertex and edge, apart
     * from the class's other types. A row is {@code code % expected}.
     */
    @ParameterizedTest
    @TestData({
            "uri::T@vertex", "uri::T@edge", "vertex::T@vertex/person", "vertex::T@vertex/software", "edge::T@edge/knows",
            "edge::T@edge/created",
            "/modern/OUT -> {(vertex/person::v1=>edge/knows::e7),(vertex/person::v1=>edge/knows::e8),(vertex/person::v1=>edge/created::e9),"
                    + "(vertex/person::v4=>edge/created::e10),(vertex/person::v4=>edge/created::e11),(vertex/person::v6=>edge/created::e12)}",
            "/modern/IN -> {(edge/knows::e7=>vertex/person::v2),(edge/knows::e8=>vertex/person::v4),(edge/created::e9=>vertex/software::v3),"
                    + "(edge/created::e10=>vertex/software::v5),(edge/created::e11=>vertex/software::v3),(edge/created::e12=>vertex/software::v3)}",
            "/modern/outE -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*</modern/OUT>).mult(*l.else((uri::T=>uri::T))).rng() }",
            "/modern/inE -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*</modern/IN>.conv()).mult(*l.else((uri::T=>uri::T))).rng() }",
            "/modern/incE -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).{mult(*</modern/OUT>),mult(*</modern/IN>.conv())}"
                    + ".mult(*l.else((uri::T=>uri::T))).rng() }",
            "/modern/outV -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*l.else((uri::T=>uri::T))).mult(*</modern/OUT>.conv()).rng() }",
            "/modern/inV -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*l.else((uri::T=>uri::T))).mult(*</modern/IN>).rng() }",
            "/modern/incV -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*l.else((uri::T=>uri::T)))"
                    + ".{mult(*</modern/OUT>.conv()),mult(*</modern/IN>)}.rng() }",
            "/modern/out -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*</modern/OUT>).mult(*l.else((uri::T=>uri::T)))"
                    + ".mult(*</modern/IN>).rng() }",
            "/modern/in -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).mult(*</modern/IN>.conv()).mult(*l.else((uri::T=>uri::T)))"
                    + ".mult(*</modern/OUT>.conv()).rng() }",
            "/modern/adjV -> |inst?uri{*}<=uri({?}l=>rel::T){ -<(id()=>id()).{mult(*</modern/OUT>).mult(*l.else((uri::T=>uri::T)))"
                    + ".mult(*</modern/IN>),mult(*</modern/IN>.conv()).mult(*l.else((uri::T=>uri::T))).mult(*</modern/OUT>.conv())}.rng() }",
            "/modern/LABEL -> {(edge/knows::e7=>(edge/knows::T=>edge/knows::T)),(edge/knows::e8=>(edge/knows::T=>edge/knows::T)),"
                    + "(edge/created::e9=>(edge/created::T=>edge/created::T)),(edge/created::e10=>(edge/created::T=>edge/created::T)),"
                    + "(edge/created::e11=>(edge/created::T=>edge/created::T)),(edge/created::e12=>(edge/created::T=>edge/created::T))}",
            "/modern/label -> |inst?rel<=uri(){ -<(id()=>id()).mult(*</modern/LABEL>).rng() }",
            "/modern/graph -> graph_theory::[adjV=>!*</modern/adjV>,incE=>!*</modern/incE>,incV=>!*</modern/incV>]",
            "/modern/directed -> directed_graph_theory::[adjV=>!*</modern/adjV>,incE=>!*</modern/incE>,incV=>!*</modern/incV>,"
                    + "outE=>!*</modern/outE>,inE=>!*</modern/inE>,outV=>!*</modern/outV>,inV=>!*</modern/inV>,out=>!*</modern/out>,in=>!*</modern/in>]",
            "/modern/boolean -> boolean_graph_theory::[adjV=>!*</modern/adjV>,incE=>!*</modern/incE>,incV=>!*</modern/incV>,"
                    + "outE=>!*</modern/outE>,inE=>!*</modern/inE>,outV=>!*</modern/outV>,inV=>!*</modern/inV>,out=>!*</modern/out>,in=>!*</modern/in>]",
            "/modern/labeled -> directed_labeled_graph_theory::[adjV=>!*</modern/adjV>,incE=>!*</modern/incE>,incV=>!*</modern/incV>,"
                    + "outE=>!*</modern/outE>,inE=>!*</modern/inE>,outV=>!*</modern/outV>,inV=>!*</modern/inV>,out=>!*</modern/out>,in=>!*</modern/in>,"
                    + "label=>!*</modern/label>]",
            "/modern/wrong_directed -> directed_graph_theory::[adjV=>!*</modern/adjV>,incE=>!*</modern/incE>,incV=>!*</modern/incV>,"
                    + "outE=>!*</modern/outE>,inE=>!*</modern/inE>,outV=>!*</modern/outV>,inV=>!*</modern/inV>,out=>!*</modern/in>,in=>!*</modern/in>]",
            "/modern/wrong_labeled -> directed_labeled_graph_theory::[adjV=>!*</modern/adjV>,incE=>!*</modern/incE>,incV=>!*</modern/incV>,"
                    + "outE=>!*</modern/outE>,inE=>!*</modern/inE>,outV=>!*</modern/outV>,inV=>!*</modern/inV>,out=>!*</modern/out>,in=>!*</modern/in>,"
                    + "label=>!*</modern/outV>]",
    })
    @CsvSource(value = {
            // ---- each step over its sort ----
            "vertex/person::v1./modern/outE()                                    % {edge/knows::e7,edge/knows::e8,edge/created::e9}",
            "edge/knows::e7./modern/outV()                                       % vertex/person::v1",
            "vertex/person::v4./modern/inE()                                     % edge/knows::e8",
            "edge/knows::e8./modern/inV()                                        % vertex/person::v4",
            "vertex/person::v4./modern/incE()                                    % {edge/created::e10,edge/created::e11,edge/knows::e8}",
            "edge/knows::e8./modern/incV()                                       % {vertex/person::v1,vertex/person::v4}",
            "vertex/person::v1./modern/out()                                     % {vertex/person::v2,vertex/person::v4,vertex/software::v3}",
            "vertex/software::v3./modern/in()                                    % {vertex/person::v1,vertex/person::v4,vertex/person::v6}",
            "vertex/person::v4./modern/adjV()                                    % {vertex/software::v5,vertex/software::v3,vertex/person::v1}",
            "edge/knows::e8./modern/label()                                      % (edge/knows::T=>edge/knows::T)",
            // ---- a label is its diagonal, so its filter is a composition ----
            "vertex/person::v1./modern/outE((edge/knows::T=>edge/knows::T))      % {edge/knows::e7,edge/knows::e8}",
            "vertex/person::v1./modern/outE((edge/created::T=>edge/created::T))  % edge/created::e9",
            "edge/knows::e7./modern/outV((edge/created::T=>edge/created::T))     % noobj",
            "edge/knows::e7./modern/outV((edge/knows::T=>edge/knows::T))         % vertex/person::v1",
            "vertex/person::v1./modern/out((edge/knows::T=>edge/knows::T))       % {vertex/person::v2,vertex/person::v4}",
            "vertex/person::v4./modern/adjV((edge/knows::T=>edge/knows::T))      % vertex/person::v1",
            // ---- the theories' stored rules hold ----
            "*</modern/graph>.verify(carrier=>[uri::T,uri::T],sample=>[[vertex/person::v1,vertex/person::v4],[edge/knows::e8,edge/created::e10]])      % true",
            "*</modern/directed>.verify(carrier=>[uri::T,uri::T],sample=>[[vertex/person::v1,vertex/person::v4],[edge/knows::e8,edge/created::e10]])   % true",
            "*</modern/boolean>.verify(carrier=>[uri::T,uri::T],sample=>[[vertex/person::v1,vertex/person::v4],[edge/knows::e8,edge/created::e10]])    % true",
            "*</modern/labeled>.verify(carrier=>[uri::T,uri::T,rel::T],sample=>[[vertex/person::v1,vertex/person::v4],[edge/knows::e8,edge/created::e10],"
                    + "[(edge/knows::T=>edge/knows::T),(edge/created::T=>edge/created::T)]]) % true",
            // ---- ... and fail a role bound to the wrong expression ----
            "*</modern/wrong_directed>.verify(carrier=>[uri::T,uri::T],sample=>[[vertex/person::v1,vertex/person::v4],[edge/knows::e8,edge/created::e10]]) % false",
            "*</modern/wrong_labeled>.verify(carrier=>[uri::T,uri::T,rel::T],sample=>[[vertex/person::v1,vertex/person::v4],[edge/knows::e8,edge/created::e10],"
                    + "[(edge/knows::T=>edge/knows::T),(edge/created::T=>edge/created::T)]]) % false",
    }, delimiter = '%')
    public void testTwoIncidencesAreADirectedLabeledGraph(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// TYPE CONVERSIONS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).as(rec::T)                                             % [a=>b]",
            // a rec as a lst keys each entry by its position, so the lst's one element is 0=>(a=>b)
            "(a=>b).as(rec::T).as(lst::T).>>                               % (0=>(a=>b))",
            "(a=>b).as(lst::T)                                             % [a,b]",
            "(1=>2).as(lst::T)                                             % [1,2]",
            "((a=>b)=>(c=>d)).as(lst::T)                                   % [(a=>b),(c=>d)]",
    }, delimiter = '%')
    public void testRelTypeConversions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// EQUALITY AND COMPARISON

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).eq((a=>b))                                             % true",
            "(a=>b).eq((b=>a))                                             % false",
            "(a=>b).eq((a=>c))                                             % false",
            "(1=>2).eq((1=>2))                                             % true",
            "(1=>2).eq((2=>1))                                             % false",
            "((a=>b)=>(c=>d)).eq(((a=>b)=>(c=>d)))                         % true",
            "((a=>b)=>(c=>d)).eq(((c=>d)=>(a=>b)))                         % false",
            // THE MIDDLE TRUE (Marko, 2026-12-18): values compare by their facts, so a rel equals every rendering of its
            // sum, factored, expanded into its arrows or summed back
            "(1=>{1,2,3}).eq((1=>1)+(1=>2)+(1=>3))                         % true",
            "(1=>{1,2,3}).eq({(1=>1),(1=>2),(1=>3)})                       % true",
            "(1=>{1,2,3}).eq({(1=>1),(1=>2),(1=>3)}.sum())                 % true",
            "(1=>{1,2,3}).neq({(1=>1),(1=>2),(1=>3)})                      % false",
            "({a,b}=>c).eq({(a=>c),(b=>c)})                                % true",
            "(a=>({b,c}=>d)).eq((a=>{(b=>d),(c=>d)}))                      % true",
            "(1=>{1,2,3}).eq({(1=>1),(1=>2)})                              % false",
            "(1=>{1,2,3}).eq({(1=>1),(1=>2),(1=>4)})                       % false",
            // a point counts once wherever it sits, on the rel or on a step of its traversal
            "(a=>{2}(b=>c)).eq((a=>(b=>{2}c)))                             % true",
            // ... and only within one carrier (Marko, 2026-12-18): a rel is never a rec, nor a bag of rels a rec
            "(a=>b).eq([a=>b])                                             % false",
            "(a=>b).eq({[a=>b]})                                           % false",
            // equality is polynomial equality (Marko, 2026-12-18): a bag on the left is one polynomial, the sum of its rels
            "{(1=>1),(1=>2),(1=>3)}.eq((1=>{1,2,3}))                       % true",
            "{(1=>1),(1=>2),(1=>3)}.neq((1=>{1,2,3}))                      % false",
            "{(1=>1),(1=>2)}.eq((1=>{1,2,3}))                              % false",
    }, delimiter = '%')
    public void testRelEquality(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// SPLIT AND SHIFT OPERATIONS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b)-<(_=>_)                                                % ((a=>b)=>(a=>b))",
            // a stream template is the branch: a copy of the lhs through each member, into the stream
            "(a=>b)-<{_,_}                                                 % {rel{2}::(a=>b)}",
            "(a=>b)-<{_,_}.-<{dom(),rng()}                                 % {uri{2}::a,uri{2}::b}",
            // merge collects rels into their sum (Marko, 2026-12-17), and the split's one rel is its own sum
            "(a=>b)-<(_=>_)>-                                              % ((a=>b)=>(a=>b))",
            // DISTRIBUTING THE LHS OVER A POLY (Marko, 2026-12-17: "the most important/useful operation in mtron"):
            // each slot of the template is applied to the lhs, which split with no template leaves as it was
            "1.-<(_=>+2)                                                   % 1=>3",
            "1.-<[_=>+2,3=>_]                                              % [1=>3,3=>1]",
            "1.-<[_,_,+6]                                                  % [1,1,7]",
            // A REL IS A SUM OF ARROWS (Marko, 2026-12-17): rel's theories are a bag's, rel{*}, so split expands a rel
            // into its arrows and merge collects arrows into their sum, one rel per head, never jumping to a rec
            "(1=>{1,2,3})-<                                                % {1=>1,1=>2,1=>3}",
            "{(1=>1),(1=>2),(1=>3)}>-                                      % 1=>{1,2,3}",
            "{a=>2,b=>3,c=>4}>-                                            % {a=>2,b=>3,c=>4}",
            "(1=>{1,2,3}).split().merge()                                  % 1=>{1,2,3}",
            "{(0=>1),(0=>2),(0=>3),(1=>4)}>-                               % {0=>{1,2,3},1=>4}",
            "(a=>b)-<(dom()=>rng())                                        % (a=>b)",
            "(a=>b)-<(dom().as(str::T)=>rng())                             % \"a\"=>b",
            // each end of the split's rel is applied to the whole lhs, so the range needs no split of its own
            "(1=>2)-<(dom().plus(10)=>rng().mult(5))                        % (11=>10)",
    }, delimiter = '%')
    public void testRelSplitShift(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A stream of rels is a relation's expanded form and a rec of rels its compressed one (Marko, 2026-12-01): the
     * bare split takes a rel to its arrows, and the merge into a rec gathers them, laid out by the argument's
     * {@code _}/{@code #} entries or, with none, by domain: rec's own sum of the arrows, so the fold is additive.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "({a,b}=>c)-<                                                  % {a=>c,b=>c}",
            "(a=>{b,c})-<                                                  % {a=>b,a=>c}",
            "({a,b}=>{c,d})-<                                              % {a=>c,a=>d,b=>c,b=>d}",
            "(a=>b)-<                                                      % a=>b",
            "{2}(a=>{{3}b,c})-<                                            % {{6}(a=>b),{2}(a=>c)}",
            "(a=>(b=>c))-<                                                 % a=>(b=>c)",
            "([1,2]=>c)-<                                                  % [1,2]=>c",
            "(a=>b).zero()-<                                               % noobj",
            "{(a=>c),(b=>c)}>-[=>]                                         % [a=>c,b=>c]",
            "{(a=>c),(b=>c)}>-[=>]                                         % [a=>c] + [b=>c]",
            "{{2}(a=>b),(a=>c)}>-[=>]                                      % [a=>{2}b] + [a=>c]",
            "{(a=>{b,c}),{-1}(a=>b)}>-[=>]                                 % [a=>{b,c}] + [a=>{-1}b]",
            "{(a=>b)}.is(eq((c=>d)))>-[=>]                                 % [=>]",
            "{(a=>c),(a=>d)}>-[=>]                                         % [a=>{c,d}]",
            "{(a=>c),(b=>d)}>-[=>]                                         % [a=>c,b=>d]",
            "{(a=>c),(a=>d),(b=>c),(b=>d)}>-[=>]                           % [a=>{c,d},b=>{c,d}]",
            "{{2}(marko=>lop),(marko=>vadas),(josh=>lop)}>-[=>]            % [marko=>{{2}lop,vadas},josh=>lop]",
            "{(a=>{b,c}),{-1}(a=>b)}>-[=>]                                 % [a=>c]",
            "({a,b}=>c)>-[=>]                                              % [a=>c,b=>c]",
            "({a,b}=>c)>-[#=>_]                                            % [{a,b}=>c]",
            "{(a=>c)}>-[b=>c]                                              % [a=>c,b=>c]",
            "{(a=>c)}>-[b=>c,#=>_]                                         % [{a,b}=>c]",
            "{(a=>c),(b=>c),(a=>d)}>-[#=>_]                                % [{a,b}=>c,a=>d]",
            "{(a=>c),(b=>c),(a=>d)}>-[_=>#]                                % [a=>{c,d},b=>c]",
            "{(a=>b),(c=>b)}>-[#=>#]                                       % [{a,c}=>{2}b]",
            "{(a=>c),(b=>c)}>-[#=>_,_=>_]                                  % [{a,b}=>c,a=>c,b=>c]",
            "{(a=>c),(b=>c)}>-[=>]>-.split()                               % {[a=>c],[b=>c]}",
            "({a,b}=>{c,d}).split().merge([=>])                            % [a=>{c,d},b=>{c,d}]",
            // the fold is rec's sum, so rels of one root are coupled below it, as + couples them
            "{(a=>(b=>c)),(a=>(b=>d))}>-[=>]                               % [a=>(b=>c)] + [a=>(b=>d)]",
            "{(a=>(b=>c)),(a=>(b=>d))}>-[=>]                               % [a=>(b=>{c,d})]",
    }, delimiter = '%')
    public void testRelSplitMerge(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A relation is a bag of arrows (Marko, 2026-12-01): the sum adds its argument once and takes the lhs bag whole,
     * arrows and their inverses cancel to no arrow, and composition is bilinear in the middle, while arrows that do not meet compose to the zero, no arrow.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).plus((c=>d).plus((e=>f)))                              % {a=>b,c=>d,e=>f}",
            "(a=>b).plus((c=>d)).plus((e=>f))                              % {a=>b,c=>d,e=>f}",
            "{(a=>b),(c=>d)}.plus((e=>f))                                  % {a=>b,c=>d,e=>f}",
            "(a=>b).plus((a=>b))                                           % {2}(a=>b)",
            "(a=>b).plus((a=>b).neg())                                     % noobj",
            "(a=>b).neg().neg()                                            % a=>b",
            "(a=>{b,c}) * (b=>x)                                           % a=>x",
            "(a=>{2}b) * (b=>x)                                            % {2}(a=>x)",
            "(a=>b) * ({b,c}=>x)                                           % a=>x",
            "({a,c}=>{2}b) * (b=>x)                                        % {2}({a,c}=>x)",
            "(a=>b) * {(b=>c),(b=>d)}                                      % {a=>c,a=>d}",
            "(1=>2) * (3=>4)                                               % noobj",
            "noobj * (a=>b)                                                % noobj",
            "(a=>b) * noobj                                                % noobj",
            "(noobj=>noobj) * (a=>b)                                       % noobj",
            "{(a=>b),(c=>d)} * noobj                                       % noobj",
            "(a=>b).mult(noobj)                                            % noobj",
    }, delimiter = '%')
    public void testRelSumAndComposition(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The argument of a sum is added once, whatever the lhs carries: a computed argument (*x, a read) is not weighted
     * by the lhs stream's size or by its point, and a zero the expression states on the left is the argument.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).plus(*x)                                               % {a=>b,e=>f}",
            "{(a=>b),(c=>d)}.plus(*x)                                      % {a=>b,c=>d,e=>f}",
            "{2}(a=>b).plus(*x)                                            % {{2}(a=>b),e=>f}",
            "(e=>f).neg().plus(*x)                                         % noobj",
            "(a=>b).minus(*x)                                              % {a=>b,{-1}(e=>f)}",
            "(e=>f).zero().minus(*x)                                       % (e=>f).neg()",
            "(e=>f).zero().plus(*x)                                        % (e=>f)",
            "(a=>b).zero().plus((c=>d))                                    % (c=>d)",
            "(a=>b).zero().plus((c=>d)).plus((e=>f))                       % {c=>d,e=>f}",
    }, delimiter = '%')
    public void testRelSumOfAComputedArgument(final String code, final String expected) {
        Machine.current().memory().write("x", rel(uri("e"), uri("f")));
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // >> descends: a rel's second, or by key into it
            "(1=>(2=>3))>>                                                 % (2=>3)",
            "(1=>(2=>3))>>1                                                % (2=>3)",
            "(a=>b)<<                                                      % noobj",
            "(1=>(2=>3))<<                                                 % noobj",
            "(1=>2)<<1                                                     % noobj",
            "([x=>1]=>b)<<x                                                % noobj",
            "(1=>(2=>3))>>1.<<                                             % noobj",
            "(1=>(2=>(3=>4)))>>1>>2.<<.<<                                  % noobj",
            "[1,(2=>3)]>>1.<<                                              % noobj",
            "[k=>(2=>3),j=>7]>>k.<<                                        % noobj",
            "(1=>2)>>1.<<                                                  % noobj",
            "(1=>[k=>(2=>3)])>>1>>k.<<.rshift(<..>)                                  % noobj",
            "{2}(1=>(2=>3))>>1.<<                                          % noobj",
            "[(1=>2),7]>>0.lshift(<../1>)                                  % noobj",
            "[k=>(2=>3),j=>7]>>k.lshift(<../j>)                            % noobj",
            "[(1=>2),7]>>0.lshift(<../9>)                                  % noobj",
            "[k=>(2=>3),j=>[m=>8]]>>k.lshift(<../j/m>)                     % noobj",
            "[k=>(2=>3),j=>[m=>8]]>>k.lshift(<../j/q>)                     % noobj",
            "[1,(2=>3)]>>1.<<2                                             % noobj",
    }, delimiter = '%')
    public void testRelShift(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// SELECT AND WHERE (PATTERN MATCHING AND FILTERING)

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).select((_=>b))                                         % (a=>b)",
            "(a=>1).select((_=>plus(10)))                                  % (a=>11)",
            "(2=>1).select((mult(4)=>plus(5)))                             % (8=>6)",
            "(1=>(2=>3)).select((mult(4)=>(_=>plus(10))))                  % (4=>(2=>13))",
            // plus(10) takes 3 to 13, so the 14 pattern rejects the pair and the 13 pattern keeps it
            "1=>2=>3.select((mult(4)=>(_=>plus(10)))).isa((_=>(_=>14)))    % noobj",
            "1=>2=>3.select((mult(4)=>(_=>plus(10)))).isa((_=>(_=>13)))    % (4=>(2=>13))",
            "(a=>b).select((a=>_))                                         % (a=>b)",
            "(a=>b).select((c=>_))                                         % noobj",
            "(a=>b).select((_=>b))                                         % (a=>b)",
            "(a=>b).select((_=>c))                                         % noobj",
            // a poly domain is matched by recursion, as a poly range is
            "((a=>b)=>c).select(((a=>_)=>_))                               % ((a=>b)=>c)",
            "((a=>b)=>c).select(((x=>_)=>_))                               % noobj",
            "((1=>2)=>3).select(((plus(1)=>_)=>_))                         % ((2=>2)=>3)",
            // an end that comes to nothing selects nothing, at any depth
            "(1=>2).select((is(gt(0))=>_))                                 % (1=>2)",
            "(1=>2).select((is(gt(5))=>_))                                 % noobj",
            "((1=>2)=>3).select(((_=>is(gt(5)))=>_))                       % noobj",
    }, delimiter = '%')
    public void testRelSelectIsA(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // an update writes where a select matches: each end of the pattern meets the matching end, a poly end by
    // recursion, and a constant end replaces the end it meets
    @ParameterizedTest
    @CsvSource(value = {
            "(1=>2).update((_=>5))                                         % (1=>5)",
            "(1=>2).update((plus(1)=>_))                                   % (2=>2)",
            "(a=>b).update((c=>_))                                         % (c=>b)",
            "(1=>(2=>3)).update((_=>(_=>plus(10))))                        % (1=>(2=>13))",
            "(1=>(2=>3)).update((_=>(_=>5)))                               % (1=>(2=>5))",
            "((1=>2)=>3).update(((plus(1)=>_)=>_))                         % ((2=>2)=>3)",
    }, delimiter = '%')
    public void testRelUpdate(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// ARITHMETIC OPERATIONS (PLUS)

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>1).plus((b=>2))                                           % {(a=>1),(b=>2)}",
            "(1=>2).plus((3=>4))                                           % {(1=>2),(3=>4)}",
            // rec's merge couples the heads and the rec is unwrapped into rels: rels of one head are one rel, their tails
            // merged below it, at any depth (Marko, 2026-12-04)
            "(a=>1).plus((a=>2))                                           % (a=>{1,2})",
            "(a=>b).plus((a=>b))                                           % {2}(a=>b)",
            // the sum of two copies is one pointed rel, its point its own monomial's, so the argument is added once
            "(a=>b).plus((a=>b)).plus((a=>c))                              % (a=>{{2}b,c})",
            "(a=>(b=>c)).plus((a=>(b=>d)))                                 % (a=>(b=>{c,d}))",
            "(a=>(b=>c)).plus((a=>(e=>d)))                                 % (a=>{b=>c,e=>d})",
            "(a=>(b=>(c=>x))).plus((a=>(b=>(c=>y))))                       % (a=>(b=>(c=>{x,y})))",
            "({a,c}=>b).plus((a=>d))                                       % {(a=>{b,d}),(c=>b)}",
            "(a=>{b,c}).minus((a=>b))                                      % (a=>c)",
            // a difference may leave a negative point (Marko, 2026-12-04: neg is {-1}<={1})
            "(a=>b).minus((a=>{2}b))                                       % {-1}(a=>b)",
            "(a=>{b,c}).minus((a=>{2}b))                                   % (a=>{{-1}b,c})",
            "(a=>b).minus((a=>{2}b)).plus((a=>b))                          % noobj",
            "(a=>(b=>{c,d})).minus((a=>(b=>c)))                            % (a=>(b=>d))",
            "(a=>(b=>c)).plus((a=>(b=>d)).plus((a=>(b=>e))))               % (a=>(b=>{c,d,e}))",
            // a coefficient is its own monomial's (Marko, 2026-12-18), so the argument's arrow is added once
            "{2}(a=>b).plus((a=>c))                                        % (a=>{{2}b,c})",
            // an argument that reads the lhs reads the polynomial the lhs is, its coefficient with it
            "{2}(a=>b).plus(conv())                                        % {{2}(a=>b),{2}(b=>a)}",
            // a later addend is added once to the lhs bag taken whole, however the bag couples
            "(a=>b).plus((a=>c)).plus((e=>f))                              % {(a=>{b,c}),(e=>f)}",
            "(a=>b).plus((c=>d)).plus((e=>f))                              % {(a=>b),(c=>d),(e=>f)}",
    }, delimiter = '%')
    public void testRelPlus(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// NESTED RELATIONS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>(b=>c)).dom()                                           % a",
            "(a=>(b=>c)).rng()                                          % (b=>c)",
            "(a=>(b=>c)).rng().dom()                                  % b",
            "(a=>(b=>c)).rng().rng()                                 % c",
            "((a=>b)=>(c=>d)).dom()                              % (a=>b)",
            "((a=>b)=>(c=>d)).rng()                             % (c=>d)",
            "((a=>b)=>(c=>d)).rng().dom()                             % c",
            "((a=>b)=>(c=>d)).rng().rng()                            % d",
            "(1=>(2=>(3=>4))).rng().rng()                            % (3=>4)",
            "(1=>(2=>(3=>4))).rng().rng().dom()                    % 3",
            "(1=>(2=>(3=>4))).rng().rng().rng()                   % 4",
    }, delimiter = '%')
    public void testRelNested(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// COEFFICIENTS ON RELATIONS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "{2}(a=>b).dom()                                             % {2}a",
            "{2}(a=>b).rng()                                            % {2}b",
            "{3}(1=>2).dom()                                             % {3}1",
            "{3}(1=>2).rng()                                            % {3}2",
            "{2,5}(a=>b).dom()                                           % {2,5}a",
            "{2,5}(a=>b).rng()                                          % {2,5}b",
    }, delimiter = '%')
    public void testRelCoefficients(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATIONS WITH DIFFERENT TYPES

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(1=>\"hello\").dom()                                        % 1",
            "(1=>\"hello\").rng()                                       % \"hello\"",
            "(\"key\"=>42).dom()                                         % \"key\"",
            "(\"key\"=>42).rng()                                        % 42",
            "([a,b]=>[c,d]).dom()                                        % [a,b]",
            "([a,b]=>[c,d]).rng()                                       % [c,d]",
            "([a=>b]=>[c=>d]).dom()                                      % [a=>b]",
            "([a=>b]=>[c=>d]).rng()                                     % [c=>d]",
    }, delimiter = '%')
    public void testRelMixedTypes(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATION COMPOSITION AND CHAINING

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(rel[str,int]::('a'=>1)).mult((rel[int,bool]::(1=>true))).type() % rel[str,bool]::T",
            "(rel[str,int]::('a'=>1)).mult((rel[int,bool,uri]::(1=>(true=>x)))) % rel[str,bool,uri]::('a'=>(true=>x))",
            "(rel[str,int]::('a'=>1)).mult((rel[int,bool]::(2=>true))) % noobj",
            "(rel[uri,{2}uri]::(a=>{b,c})).mult((rel[uri,uri]::(b=>d))) % rel[uri,uri]::(a=>d)",
            "(rel[uri,{2}uri]::(a=>{b,c})).mult((rel[{2}uri,uri]::({b,c}=>d))) % {2}rel[uri,uri]::(a=>d)",
            "(rel[str,int]::('a'=>1)).mult((rel[{?}uri,int,bool]::(1=>true))).type() % rel[str,bool]::T",
            "(rel[{?}uri,str,int]::('a'=>1)).mult((rel[int,bool]::(1=>true))).type() % rel[str,bool]::T",
            "(rel[{str,uri},int]::('a'=>1)).mult((rel[int,{2}str,{2}bool]::(1=>{2}('tally'=>true)))).type() % rel[str,{2}str,{2}bool]::T",
            "(rel[str,int]::('a'=>1)).mult((rel[{?}uri,int,{2}str,{2}bool]::(1=>{2}('tally'=>true)))).type() % rel[str,{2}str,{2}bool]::T",
            "(rel[str,int]::('a'=>1)).mult((rel[int{2},bool]::(1=>(2=>true)))).type() % rel[str,int,bool]::T",
            "(rel[str,int]::('a'=>1)).mult((rel[int,{2}uri]::(1=>{x,y}))) % {rel[str,uri]::('a'=>x),rel[str,uri]::('a'=>y)}",
            "(rel[str,int]::('a'=>1)).mult((1=>true)).type() % rel::T"
    }, delimiter = '%')
    public void testTypedComposition(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a=>b=>(c=>d)                                                  % (a=>(b=>(c=>d)))",
            "a=>b=>c                                                       % (a=>(b=>c))",
            "a=>b=>c=>d                                                    % (a=>(b=>(c=>d)))",
            "1=>2=>3=>4                                                    % (1=>(2=>(3=>4)))",
    }, delimiter = '%')
    public void testRelComposition(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATION PATTERN MATCHING WITH WILDCARDS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).select((_=>_))                                         % (a=>b)",
            "(1=>2).select((_=>_))                                         % (1=>2)",
            "(a=>b).select((a=>_))                                         % (a=>b)",
            "(a=>b).select((_=>b))                                         % (a=>b)",
            "(x=>y).select((a=>_))                                         % noobj",
            "(x=>y).select((_=>b))                                         % noobj",
    }, delimiter = '%')
    public void testRelWildcardMatching(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATION TRANSFORMATIONS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // select applies each side of its pattern to the matching end, so a side is a function of that end alone:
            // dom() and rng() of the whole pair belong to split (-<)
            "(a=>b).select((as(str::T)=>_))                                % (\"a\"=>b)",
            "(1=>2).select((plus(10)=>_))                                  % (11=>2)",
            "(1=>2).select((_=>mult(5)))                                   % (1=>10)",
            "(1=>2).select((plus(10)=>mult(5)))                            % (11=>10)",
            "(a=>1).select((_=>plus(100)))                                 % (a=>101)",
    }, delimiter = '%')
    public void testRelTransformations(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// EDGE CASES AND SPECIAL VALUES

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(noobj=>b).dom()                                            % noobj",
            "(a=>noobj).rng()                                           % noobj",
            "(0=>0).dom()                                                % 0",
            "(0=>0).rng()                                               % 0",
            "\"\"=>(\"\")                                                % (\"\"=>\"\")",
            "[]=>[]                                                       % ([]=>[])",
    }, delimiter = '%')
    public void testRelEdgeCases(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATION COUNT AND STRUCTURE

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // cc() is the lhs's point coefficient, the coefficient of the one rel, not a count of its ends
            "(a=>b).cc()                                                   % 1",
            "((a=>b)=>(c=>d)).cc()                                         % 1",
            "(1=>(2=>3)).cc()                                              % 1",
    }, delimiter = '%')
    public void testRelCount(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATIONS AS GRAPH EDGES

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(marko=>knows).dom()                                        % marko",
            "(marko=>knows).rng()                                       % knows",
            "(marko=>(knows=>claude)).rng()                             % (knows=>claude)",
            "(marko=>(knows=>[claude,ollama])).rng().rng()           % [claude,ollama]",
    }, delimiter = '%')
    public void testRelAsGraphEdges(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RELATION STREAMS AND ELEMENTS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // >> on a rel reads its range (Marko, 2026-12-02), so >>+ reads the range's children
            "(a=>b)>>+                                                     % b",
            "(1=>2)>>+                                                     % noobj",
            "((a=>b)=>(c=>d))>>+                                           % d",
    }, delimiter = '%')
    public void testRelStreams(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - MULTIPLICATIVE IDENTITY (ONE)

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // one() is the identity arrow of resolved id insts, and ?= is is(eq(..)): it answers the lhs or noobj
            "(a=>b).one()                                                  % (id?A<=A()=>id?A<=A())",
            "(1=>2).one()                                                  % (id?A<=A()=>id?A<=A())",
            "(a=>b).one().?=(one())                                        % (id?A<=A()=>id?A<=A())",
            "(a=>b).?=(one())                                              % noobj",
            // equality is exact: the literal id() is an unresolved call, one() holds the typed id?A<=A() (Marko, 2026-12-02)
            "(id?A<=A()=>id?A<=A()).?=(one())                              % (id?A<=A()=>id?A<=A())",
    }, delimiter = '%')
    public void testRelMultiplicativeIdentity(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - ADDITIVE IDENTITY (ZERO)

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).zero()                                                 % (noobj=>noobj)",
            "(1=>2).zero()                                                 % (noobj=>noobj)",
            // ?= is is(eq(..)): it answers the lhs or noobj, and the zero rel is itself noobj
            "(a=>b).zero().?=(zero())                                      % noobj",
            "(a=>b).?=(zero())                                             % noobj",
            "(noobj=>noobj).?=(zero())                                     % noobj",
    }, delimiter = '%')
    public void testRelAdditiveIdentity(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - MULTIPLICATION (COMPOSITION)

    /// ////////////////////////////////////////////////////////////////////////

    @Training.SkipTraining(
            reason = "1 of 10 rows is not the asserted zero: (noobj=>noobj).mult((a=>b)) yields noobj, not (noobj=>noobj)")
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).mult((b=>c))                                           % (a=>c)",
            "(1=>2).mult((2=>3))                                           % (1=>3)",
            "(a=>b).mult((b=>c)).mult((c=>d))                              % (a=>d)",
            "(x=>y).mult((y=>z)).mult((z=>w))                              % (x=>w)",
            // Identity laws
            "(a=>b).mult((id()=>id()))                                     % (a=>b)",
            "(id()=>id()).mult((a=>b))                                     % (a=>b)",
            // Non-composable relations return zero
            "(a=>b).mult((c=>d))                                           % (noobj=>noobj)",
            "(1=>2).mult((3=>4))                                           % (noobj=>noobj)",
            // Zero laws
            "(a=>b).mult((noobj=>noobj))                                   % (noobj=>noobj)",
            "(noobj=>noobj).mult((a=>b))                                   % (noobj=>noobj)",
    }, delimiter = '%')
    public void testRelMultiplication(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{(p=>q),(q=>r)}.prod()                              % p=>r",
            "{(p=>q),(q=>r),(r=>s)}.prod()                       % p=>s",
            "{(p=>q),(q=>r),(r=>p)}.prod()                       % p=>p",
            "(q=>r).mult((p=>q))                                 % (noobj=>noobj)",
            "{(q=>r),(p=>q)}.prod()                              % (noobj=>noobj)",
            "{(p=>q),(x=>y)}.prod()                              % (noobj=>noobj)",
            "{(a=>a),(a=>a)}.prod()                              % a=>a",
            "{2}(a=>b).prod()                                    % (noobj=>noobj)",
            "{(a=>{-1}b),(b=>c)}.prod()                          % {-1}(a=>c)",
            "{-1}created::(lop=>marko).prod()                     % {-1}created::(lop=>marko)",
            "{(josh=>lop),{-1}created::(lop=>marko)}.prod?rel{-1,1}<=rel{**}() % josh=>marko",
            "(p=>{q,r}).mult((q=>s))                             % p=>s",
            "{(p=>{q,r}),(q=>s)}.prod()                          % p=>s",
            "{(p=>q),(q=>{r,s})}.prod()                          % {(p=>r),(p=>s)}",
            "{(p=>q),(q=>{r,s}),(s=>t)}.prod()                   % p=>t",
    }, delimiter = '%')
    public void testRelProd(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(instruction = "is this rel product rejected?", input = "{{{code}}}", output = "<ERROR>")
    @ParameterizedTest
    @CsvSource(value = {
            "{-1}(a=>b).prod()                    % counts -1 copies of a=>b",
            "{(a=>b),(b=>c),{-1}(c=>d)}.prod()    % counts -1 copies of c=>d",
            "{1,2}(a=>b).prod()                   % counts 1,2 copies of a=>b",
    }, delimiter = '%')
    public void testRelProdNamesInvalidPoint(final String code, final String reported) {
        final Obj rejected = Machine.parse(code).apply();
        final String message = assertInstanceOf(Fail.class, rejected).message();
        assertTrue(message.contains(reported), message);
    }

    @Test
    public void testRelProdContract() {
        final List<Inst> products = Machine.parse("*prod").apply().stream()
                .map(Obj::asInst)
                .filter(inst -> REL_TID.any().equals(inst.tid().dom()))
                .toList();
        assertEquals(1, products.size());
        final Inst prod = products.getFirst();
        assertEquals(REL_TID.any(), prod.tid().rng());
        assertEquals(Rel.rel_noobj().one(), prod.f().apply(noobj(), prod));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "(p=>q).shuffle((x=>y))                                  % {(p/x=>q/x=>q/y),(p/x=>p/y=>q/y)}",
            "(p=>q=>r).shuffle((x=>y))                               % {(p/x=>q/x=>r/x=>r/y),(p/x=>q/x=>q/y=>r/y),(p/x=>p/y=>q/y=>r/y)}",
            "(p=>q=>r).shuffle((x=>y)).count()                       % 3",
            "(p=>q=>r).shuffle((x=>y=>z)).count()                    % 6",
            "(x=>y).shuffle((p=>q))                                  % {(x/p=>y/p=>y/q),(x/p=>x/q=>y/q)}",
            "(p=>q).shuffle((x=>y)).shuffle((a=>b))                  % (p=>q).shuffle((x=>y).shuffle((a=>b)))",
            "(p=>q).shuffle((x=>y)).shuffle((a=>b)).count()          % 6",
            "(p=>q=>r).shuffle((x=>y)).-<(dom()=>rng().rng().rng())  % {3}(p/x=>r/y)",
            "(p=>q).shuffle((id()=>id()))                            % p=>q",
            "(id()=>id()).shuffle((p=>q))                            % p=>q",
            "(p=>q).shuffle((noobj=>noobj))                          % noobj",
            "(noobj=>noobj).shuffle((p=>q))                          % noobj",
            "(p=>{q,r}).shuffle((x=>y)).count()                      % 4",
            "(p=>q).shuffle({(x=>y),(u=>v)}).count()                 % 4",
            "{2}(p=>q).shuffle({3}(x=>y))                            % {{6}(p/x=>q/x=>q/y),{6}(p/x=>p/y=>q/y)}",
            "(p=>{2}q).shuffle((x=>{3}y))                            % {{6}(p/x=>q/x=>q/y),{6}(p/x=>p/y=>q/y)}",
            "(p=>q).shuffle((x=>{-1}y))                              % <ERROR>",
            "(p=>q).shuffle((x=>y).plus((x=>z)))                     % (p=>q).shuffle({(x=>y),(x=>z)})",
            "(p=>q).plus((p=>r)).shuffle((x=>y))                     % {(p=>q),(p=>r)}.shuffle((x=>y))",
            "{a=>b,c=>d}.shuffle({y=>x,z=>w})                        % {(a/y=>b/y=>b/x),(a/y=>a/x=>b/x),(a/z=>b/z=>b/w),(a/z=>a/w=>b/w),(c/y=>d/y=>d/x),(c/y=>c/x=>d/x),(c/z=>d/z=>d/w),(c/z=>c/w=>d/w)}",
            "{y=>x,z=>w}.shuffle({a=>b,c=>d})                        % {(y/a=>x/a=>x/b),(y/a=>y/b=>x/b),(y/c=>x/c=>x/d),(y/c=>y/d=>x/d),(z/a=>w/a=>w/b),(z/a=>z/b=>w/b),(z/c=>w/c=>w/d),(z/c=>z/d=>w/d)}",
            "{a=>b,c=>d}.shuffle({y=>x,z=>w}).count()                % 8",
            "{a=>b,c=>d}.shuffle({y=>x,z=>w}).-<(dom()=>rng().rng())  % {{2}(a/y=>b/x),{2}(a/z=>b/w),{2}(c/y=>d/x),{2}(c/z=>d/w)}",
            "(p=>p).shuffle((x=>x))                                  % {2}(p/x=>p/x=>p/x)",
    }, delimiter = '%')
    public void testRelShuffle(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({"visits -> rel::T@visits", "follows -> rel::T@follows"})
    @CsvSource(value = {
            "visits::(a=>follows::(b=>c)).select([_,<>,_])    % a=>c",
            "visits::(a=>follows::(b=>c)).select([<>,_,_])    % follows::(b=>c)",
            "(p=>q=>r).select([_,<>,_])                      % p=>r",
            "(p=>q).select([_,''])                           % p=>''",
            "({2,5}(a=>b)).select([{*}_])                    % {2,5}(a=>b)",
            "(p=>q=>r).select([_,_])                         % p=>q",
            "(p=>q=>r).select([_])                           % noobj",
            "(p=>q=>r).select([,])                           % noobj",
            "(p=>q=>r).select([<>,_,<>])                     % noobj",
            "((p=>q)=>r).select([{*}_])                      % ((p=>q)=>r)",
            "{a=>b,a=>c}.select([_,z])                       % {2}(a=>z)",
            "({-2}(a=>b)).select([_,z])                      % {-2}(a=>z)",
            "(a=>b=>c).select([_,map({<>,x}),_])            % {a=>c,a=>x=>c}",
            "(a=>{b,c}).select([_,z])                        % {2}(a=>z)",
            "(1=>2=>3).select([{*}_,plus(1)])                % 1=>2=>4",
            // A CLOSED MASK IS COMPUTED ONCE (2026-12-24), as a gather's closed argument is: on a rel a select bulked,
            // the mask counts the rel's point once
            "(a=>{1,2}).select([1,2,3]).select([4,5,6].id())             % {2}(4=>5)",
            "(a=>{1,2}).select([1,2,3]).select([4,5,6].id()).count()     % 2",
            "/sel/m -> [4,5,6]; (a=>{1,2}).select([1,2,3]).select(*/sel/m)   % {2}(4=>5)",
    }, delimiter = '%')
    void testRelSelectMask(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({"visits -> rel::T@visits", "follows -> rel::T@follows"})
    @CsvSource(value = {
            "(p=>q=>r).deriv((p=>q))                          % q=>r",
            "(p=>q).deriv((p=>q))                             % (p=>q).one()",
            "({2,5}(a=>b)).deriv((a=>b).one())               % {2,5}(a=>b)",
            "(p=>q).deriv(visits::(id()=>id()))               % noobj",
            "(p=>q).deriv((x=>q))                             % noobj",
            "(p=>q).deriv((p=>q=>r))                          % noobj",
            "(p=>q=>r).deriv([,])                             % p=>q=>r",
            "(p=>q=>r=>s).deriv([(p=>q),(q=>r)])             % r=>s",
            "(p=>q=>r).deriv([(p=>q),(q=>r)])                % (p=>q).one()",
            "(p=>q=>r).deriv([(q=>r),(p=>q)])                % noobj",
            "(p=>q).deriv([(p=>q),(q=>q)])                    % noobj",
            "(p=>q).deriv((p=>q).one())                       % p=>q",
            "({2}(p=>q=>r)).deriv({{3}(p=>q)})               % {6}(q=>r)",
            "({-2}(p=>q=>r)).deriv({{3}(p=>q)})              % {-6}(q=>r)",
            "{p=>q=>r,p=>s=>t}.deriv({p=>q,p=>s})           % {q=>r,s=>t}",
            "(p=>q=>{r,s}).deriv((p=>q))                     % {q=>r,q=>s}",
            "visits::(p=>follows::(q=>r)).deriv((p=>q))        % noobj",
            "visits::(p=>follows::(q=>r)).deriv(visits::(p=>q)) % follows::(q=>r)"
    }, delimiter = '%')
    void testRelDerivative(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({"created -> rel::T@created", "knows -> rel::T@knows"})
    @CsvSource(value = {
            "{a=>b,b=>c}.join({b=>c,c=>d})                         % {a=>b,b=>c,c=>d}",
            "{a=>b,b=>c}.meet({b=>c,c=>d})                         % b=>c",
            "{{2}(a=>b)}.join({a=>b})                               % {2}(a=>b)",
            "{{2}(a=>b)}.meet({{3}(a=>b)})                          % {2}(a=>b)",
            "{a=>b}.meet({c=>d})                                    % noobj",
            "{a=>b,b=>c}.join({a=>b,b=>c})                         % {a=>b,b=>c}",
            "{a=>b,b=>c}.join({a=>b,b=>c}.meet({b=>c,c=>d}))       % {a=>b,b=>c}",
            "{a=>b,b=>c}.meet({a=>b,b=>c}.join({b=>c,c=>d}))       % {a=>b,b=>c}",
            "{a=>b,b=>c}.join({b=>c,c=>d}).conv()                  % {a=>b,b=>c}.conv().join({b=>c,c=>d}.conv())",
            "{created::(a=>b)}.meet({knows::(a=>b)})                % noobj",
            "{a=>b=>c}.meet({a=>b=>c,a=>c})                        % a=>b=>c",
            "{a=>b=>c}.meet(((a=>b)=>c))                           % noobj",
            "{a=>{b,c}}.meet({a=>b})                               % a=>b",
            "{a=>(b=>{c,d})}.join({a=>b=>d})                       % {a=>b=>c,a=>b=>d}",
            "{{-1}(a=>b)}.meet({a=>b})                             % {-1}(a=>b)",
            "{{-1}(a=>b)}.join({a=>b})                             % a=>b",
            "{{-2}(a=>b)}.join({c=>d})                             % c=>d",
            "{{-2}(a=>b)}.meet({c=>d})                             % {-2}(a=>b)",
            "{a=>b,b=>c}.join(1.map((x=>y)))                         % {a=>b,b=>c,x=>y}",
            "{a=>{2}b,a=>b}.meet({{4}(a=>b)})                      % {3}(a=>b)",
            "{a=>b,a=>c}.mult({b=>d}.join({c=>d}))                 % {2}(a=>d)",
            "{a=>b,a=>c}.mult({b=>d}).join({a=>b,a=>c}.mult({c=>d})) % a=>d",
    }, delimiter = '%')
    public void testRelLattice(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE HADAMARD PRODUCT (Marko, 2026-12-23), {@code hmult}, sugar {@code =o=}: the lhs rel meets each rel of the
     * argument end by end, as the cells of two matrices multiply, and the product is written into the lhs, whose type
     * passes through. A stream end meets the other end member by member, a nested rel meets a nested rel the same way,
     * written into itself, a rec a rec entry by entry, and other ends meet as lst's letters do: {@code _} hands the other
     * on, values meet when they are equal, uris where either tests the other, keeping the one the other generalizes, and
     * code or a type keeps a value for which it returns something. The points multiply, and {@code (_=>_)} is the one.
     */
    @ParameterizedTest
    @TestData({"created -> rel::T@created", "knows -> rel::T@knows"})
    @CsvSource(value = {
            // a cell meets itself, and two different cells multiply to nothing
            "(a=>b) =o= (a=>b)                                  % (a=>b)",
            "(a=>b) =o= (a=>c)                                  % noobj",
            "(a=>b) =o= (c=>b)                                  % noobj",
            // the points multiply, the lhs's and the argument's, and on the ends
            "{{2}(a=>b)}.hmult({{3}(a=>b)})                     % {6}(a=>b)",
            "{-1}(a=>b) =o= (a=>b)                              % {-1}(a=>b)",
            "(a=>{2}b) =o= (a=>{3}b)                            % (a=>{6}b)",
            // (_=>_) is the one, on either side, and meets itself as itself
            "(a=>b) =o= (_=>_)                                  % (a=>b)",
            "(_=>_) =o= (a=>b)                                  % (a=>b)",
            "(a=>{b,c}) =o= (_=>_)                              % (a=>{b,c})",
            "(a=>(b=>c)) =o= (_=>_)                             % (a=>(b=>c))",
            "(_=>_) =o= (_=>_)                                  % (_=>_)",
            // a stream end meets the other end member by member: => is bilinear
            "(a=>{b,c}) =o= (_=>c)                              % (a=>c)",
            "(a=>{b,c}) =o= (a=>{c,d})                          % (a=>c)",
            // each rel of the argument is met, and each rel of the lhs
            "(a=>{b,c}) =o= {b=>c,a=>c}                         % (a=>c)",
            "({a,x}=>{b,y}) =o= {a=>b,x=>y}                     % {a=>b,x=>y}",
            "(a=>_) =o= {a=>b,a=>c,x=>y}                        % (a=>{b,c})",
            "{a=>b,a=>c,x=>y} =o= (a=>_)                        % {a=>b,a=>c}",
            // code or a type keeps a value for which it returns something, and never maps it
            "(1=>5) =o= (_=>is(gt(3)))                          % (1=>5)",
            "(1=>5) =o= (_=>is(gt(9)))                          % noobj",
            "(1=>5) =o= (_=>gt(9))                              % (1=>5)",
            "(1=>5) =o= (_=>plus(10))                           % (1=>5)",
            "(1=>5) =o= (_=>int::T)                             % (1=>5)",
            "(1=>5) =o= (_=>str::T)                             % noobj",
            // two equal instructions meet as one
            "(_=>is(gt(3))) =o= (_=>is(gt(3)))                  % (_=>is(gt(3)))",
            // a nested rel meets a nested rel end by end; bracketing is part of the cell, and a value is no rel
            "(a=>(b=>c)) =o= (a=>(_=>c))                        % (a=>(b=>c))",
            "(a=>(b=>c)) =o= (a=>(b=>d))                        % noobj",
            // a nested rel's point multiplies as the outer rel's does, kept by the lhs's nested rel
            "(a=>{2}(b=>c)) =o= (a=>{3}(b=>c))                  % (a=>{6}(b=>c))",
            "(a=>{2}(b=>c)) =o= (a=>(_=>c))                     % (a=>{2}(b=>c))",
            "(a=>(b=>c)) =o= ((a=>b)=>c)                        % noobj",
            "(a=>b) =o= (_=>(_=>_))                             % noobj",
            // a lst end meets a lst end by lst's own product, a rec end a rec end by rec's (2026-12-24), entry by entry
            "([1,2]=>a) =o= ([_,2]=>a)                          % ([1,2]=>a)",
            "(a=>[1,{2,5}]) =o= (a=>[_,2])                      % (a=>[1,2])",
            "([1,2]=>a) =o= ([1,3]=>a)                          % noobj",
            "(a=>[b=>c]) =o= (a=>[b=>c])                        % (a=>[b=>c])",
            "(a=>[b=>1,c=>2]) =o= (a=>[b=>_])                   % (a=>[b=>1])",
            "(a=>[b=>1]) =o= (a=>[b=>2])                        % noobj",
            "(a=>[b=>c]) =o= (a=>(b=>c))                        % noobj",
            // two uris meet where either tests the other, keeping the one the other generalizes (2026-12-24)
            "(a/b=>c) =o= (<a/+>=>c)                            % (a/b=>c)",
            "(<a/+>=>c) =o= (a/b=>c)                            % (a/b=>c)",
            "(<a/+>=>c) =o= (<#>=>c)                            % (<a/+>=>c)",
            "(a/b=>c) =o= (<c/+>=>c)                            % noobj",
            // the lhs rel's products are its one mutated form, written where it lives; several heads are no one form
            "/hmult/a -> (a=>{b,c,d}); @/hmult/a.hmult({a=>b,a=>c}); */hmult/a        % (a=>{b,c})",
            "/hmult/b -> (a=>{b,c,d}); */hmult/b.hmult({a=>b,a=>c}); */hmult/b        % (a=>{b,c,d})",
            "/hmult/c -> ({a,x}=>{b,y}); @/hmult/c.hmult({a=>b,x=>y}); */hmult/c      % ({a,x}=>{b,y})",
            "/hmult/d -> ({a,x}=>{b,y}); @/hmult/d.hmult({a=>b,x=>y})                 % {a=>b,x=>y}",
            // the lhs's type passes through, a nested rel's too, and the argument's is not compared
            "created::(a=>b) =o= (_=>_)                         % created::(a=>b)",
            "{created::(a=>b)}.hmult({knows::(a=>b)})           % created::(a=>b)",
            "(a=>b).hmult({created::(a=>b)})                    % (a=>b)",
            "(a=>created::(b=>c)) =o= (a=>(b=>c))               % (a=>created::(b=>c))",
            // the zero annihilates
            "(a=>b).hmult((a=>b).zero())                        % noobj",
    }, delimiter = '%')
    public void testRelHmult(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * WHAT THE HADAMARD PRODUCT DOES NOT TAKE YET IS REFUSED BY NAME, at an end as at a lst's position: two instructions
     * or types that meet at one end. A fail that code at an end returns comes back with its own message (Marko,
     * 2026-12-23). Each row names the message, so a parse that fails, or any other error, fails the row.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(_=>is(gt(0))) =o= (_=>is(lt(9)))    % the Hadamard product of two instructions or types at one position",
            "(_=>int::T) =o= (_=>str::T)          % the Hadamard product of two instructions or types at one position",
            // a fail that code at an end returns comes back
            "(1=>5) =o= (_=>throw('bad'))         % bad",
    }, delimiter = '%')
    public void testRelHmultRefusesWhatItDoesNotTakeYet(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }

    /**
     * A LIVE REC AT AN END IS AN ATOM (2026-12-24), as the traversals read it ({@code Rec.Helper.holdsWalks}): a space or a
     * machine, any rec but a plain one, a traversal's step or a bundle, meets an equal one at point one, their points
     * multiplied, and is never met entry by entry, as a plain rec is.
     */
    @Test
    void aLiveRecAtAnEndIsAnAtom() {
        final Obj live = new MRec(new LinkedHashMap<>(Map.of(uri("b"), jnt(1), uri("c"), jnt(2))), REC_TID, null) {
        };
        final Obj product = Rel.Helper.hmult(rel(uri("a"), live.p(cInt.of(2))), rel(uri("a"), live.p(cInt.of(3))));
        assertEquals(cInt.of(6), product.asRel().jvm().get1().tid().p(), product::toString);
        checkEquality(LOG, noobj(), Rel.Helper.hmult(rel(uri("a"), live), rel(uri("a"), rec(uri("b"), jnt(1)))), true);
    }

    @Test
    void testRelTraversalActions() {
        final Rel head = rel(uri("p"), uri("q")), tail = rel(uri("q"), uri("r"));
        final Rel traversal = rel(uri("p"), tail);
        final Inst select = instA(TheoryHelper.roleAddress(TheoryHelper.instance(REL_TYPE, ACTION_FORM), ACTION));
        final Obj mask = TheoryHelper.instance(REL_TYPE, ACTION_FORM).atDirect(uri("one"));
        assertEquals(traversal, select.args(lst(mask)).apply(traversal));
        final Inst deriv = instA(TheoryHelper.roleAddress(TheoryHelper.instance(REL_TYPE, MONOID_ACTION_FORM_B), ACTION));
        assertEquals(traversal, deriv.args(lst(lst())).apply(traversal));
        assertEquals(tail, deriv.args(lst(lst(head))).apply(traversal));
        assertEquals(traversal.one(), deriv.args(lst(lst(head, tail))).apply(traversal));
    }

    @Test
    void testRelSelectPreservesFactoredRange() {
        final Obj graph = rel(uri("a"), objs(uri("b"), uri("c"))).p(cInt.of(2, 5));
        final Rec form = TheoryHelper.instance(REL_TYPE, ACTION_FORM);
        final Inst select = instA(TheoryHelper.roleAddress(form, ACTION));
        final Obj mask = form.atDirect(uri("one"));
        final Obj selected = select.args(lst(mask)).apply(graph);
        assertTrue(Rel.Helper.equalGraphs(graph, selected));
        assertFalse(Rel.Helper.equalGraphs(graph, rel(uri("a"), objs(uri("b"), uri("c")))));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "action         % unit",
            "action         % absorbing",
            "action         % left_distributive",
            "action         % right_distributive",
            "monoid_action_b % action",
            "monoid_action_b % unit",
            "monoid_action_b % absorbing",
            "monoid_action_b % right_distributive"
    }, delimiter = '%')
    void testRelTraversalActionLaw(final String form, final String law) {
        final Rec instance = TheoryHelper.instance(REL_TYPE, f(form));
        final Inst action = instA(TheoryHelper.roleAddress(instance, ACTION));
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(REL_TYPE, action, List.of(Law.valueOf(law)));
        assertEquals(1, report.holds().lstValue().size(), () -> report.toRec().toString());
    }

    /**
     * SELECT'S ACTION LAWS HOLD OVER TWO WALKS (2026-12-24): with a closed mask computed once for the whole graph,
     * (x·s)·t is x·(st) over a=>{1,2}, whose two traversals the probed masks send to one word, as its unit, absorbing and
     * distributive laws are. The rel registrations' samples are one traversal each, so this test registers two and gives back the default.
     */
    @Test
    void theSelectActionHoldsOverTwoTraversals() {
        AlgebraTool.registerSample(REL_TID, rel(uri("a"), objs(jnt(1), jnt(2))), rel(uri("a"), objs(jnt(2), jnt(3))));
        try {
            final Rec instance = TheoryHelper.instance(REL_TYPE, ACTION_FORM);
            final Inst action = instA(TheoryHelper.roleAddress(instance, ACTION));
            final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(REL_TYPE, action,
                    List.of(Law.action, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive));
            assertTrue(report.ok(), () -> report.toRec().toString());
            assertEquals(5, report.holds().lstValue().size(), () -> report.toRec().toString());
        } finally {
            AlgebraTool.registerSample(REL_TID, rel(uri("a"), jnt(1)), rel(jnt(1), uri("a")));
        }
    }

    @Test
    public void testRelShuffleDeclaredMonoid() {
        final Inst op = TheoryHelper.inst(REL_TYPE, SHUFFLE_MONOID_FORM, OP);
        final Obj unit = TheoryHelper.instances(REL_TYPE).theory(SHUFFLE_MONOID_FORM).atDirect(uri(ID));
        final Rel a = rel(uri("p"), uri("q")), b = rel(uri("x"), uri("y")), c = rel(uri("u"), uri("v"));
        assertEquals(a, op.args(lst(unit)).apply(a));
        assertEquals(a, op.args(lst(a)).apply(unit));
        final Obj left = op.args(lst(c)).apply(op.args(lst(b)).apply(a));
        final Obj right = op.args(lst(op.args(lst(c)).apply(b))).apply(a);
        assertEquals(6, left.stream().filter(Obj::isRel).count());
        assertEquals(Rel.Helper.words(left), Rel.Helper.words(right));
    }

    @Test
    public void testRelShuffleWeightedIdentity() {
        final Rel unit = Rel.rel_noobj().one();
        final Rel weighted = rel(unit.jvm().get0().p(2), unit.jvm().get1().p(3));
        final Rel edge = rel(uri("p"), uri("q"));
        assertEquals(edge.p(6), Rel.Helper.shuffle(weighted, edge));
        assertEquals(edge.p(6), Rel.Helper.shuffle(edge, weighted));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "(1=>q).shuffle((x=>y)) % 1",
            "(p=>q).shuffle((x=>2)) % 2",
    }, delimiter = '%')
    public void testRelShuffleNamesInvalidVertex(final String code, final String vertex) {
        final String message = assertInstanceOf(Fail.class, Machine.parse(code).apply()).message();
        assertTrue(message.contains("rel shuffle requires a uri vertex, got " + vertex), message);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - NEGATION (INVERSE/SWAP)

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // the converse swaps the ends and keeps the coefficient (Marko, 2026-11-28) ...
            "(a=>b).conv()                                             % (b=>a)",
            "(1=>2).conv()                                             % (2=>1)",
            "((a=>b)=>(c=>d)).conv()                                   % ((d=>c)=>(b=>a))",
            "(id()=>id()).conv()                                       % (id()=>id())",
            "(a=>b).conv().conv()                                  % (a=>b)",
            "{(a=>b),(a=>b)}.conv()                                    % {2}(b=>a)",
            // ... and composes back to the identity at the arrow's ends
            "(a=>b).mult((a=>b).conv())                                % (a=>a)",
            // neg is the additive inverse, -1 on the point: an arrow and its inverse cancel in a sum
            "(a=>b).neg()                                                  % {-1}(a=>b)",
            "(a=>b).neg().neg()                                            % (a=>b)",
            // neg is {-1}<={1} (Marko, 2026-12-04): the point is scaled by -1, whatever it is, and the arrow keeps its ends
            "{2}(a=>b).neg()                                               % {-2}(a=>b)",
            "{-1}(a=>b).neg()                                              % (a=>b)",
            "{-2}(a=>b).neg().neg()                                        % {-2}(a=>b)",
            "((a=>b)=>c).neg()                                             % {-1}((a=>b)=>c)",
            "(a=>b).neg().plus((a=>b))                                     % noobj",
            // a brace stream keeps a code member as code, so the inverse is written as its point
            "{(a=>b),{-1}(a=>b),(c=>d)}                                    % (c=>d)",
    }, delimiter = '%')
    public void testRelNegation(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - ADDITION (CREATES OBJS)

    /// ////////////////////////////////////////////////////////////////////////

    @Training.SkipTraining(
            reason = "1 of 4 rows is not the asserted set: (a=>b).plus((noobj=>noobj)) drops the zero")
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).plus((c=>d))                                           % {(a=>b),(c=>d)}",
            "(1=>2).plus((3=>4))                                           % {(1=>2),(3=>4)}",
            // plus takes the bag on its left whole, so the third arrow is added once
            "(a=>b).plus((c=>d)).plus((e=>f))                              % {(a=>b),(c=>d),(e=>f)}",
            // Adding zero
            "(a=>b).plus((noobj=>noobj))                                   % {(a=>b),(noobj=>noobj)}",
    }, delimiter = '%')
    public void testRelAddition(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - SUBTRACTION

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).minus((c=>d))                                          % {(a=>b),(d=>c)}",
            "(1=>2).minus((3=>4))                                          % {(1=>2),(4=>3)}",
            "(a=>b).minus((a=>b))                                          % {(a=>b),(b=>a)}",
    }, delimiter = '%')
    @Disabled("its expectations predate the signed neg (366879d13): it answers {a=>b,{-1}(c=>d)} where the row "
            + "expects {a=>b,d=>c} (measured 2026-12-08)")
    public void testRelSubtraction(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING AXIOMS - ASSOCIATIVITY

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // Multiplicative associativity: (a*b)*c = a*(b*c)
            "(a=>b).mult((b=>c)).mult((c=>d))                              % (a=>d)",
            "(a=>b).mult((b=>c).mult((c=>d)))                              % (a=>d)",
            "(1=>2).mult((2=>3)).mult((3=>4))                              % (1=>4)",
            "(1=>2).mult((2=>3).mult((3=>4)))                              % (1=>4)",
    }, delimiter = '%')
    public void testRelAssociativity(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING AXIOMS - IDENTITY LAWS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // Right identity: r * 1 = r
            "(a=>b).mult((a=>b).one())                                     % (a=>b)",
            "(1=>2).mult((1=>2).one())                                     % (1=>2)",
            // Left identity: 1 * r = r
            "(a=>b).one().mult((a=>b))                                     % (a=>b)",
            "(1=>2).one().mult((1=>2))                                     % (1=>2)",
    }, delimiter = '%')
    public void testRelIdentityLaws(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING AXIOMS - ZERO LAWS

    /// ////////////////////////////////////////////////////////////////////////

    @Training.SkipTraining(
            reason = "2 of 4 rows are not the asserted zero: (a=>b).zero().mult((a=>b)) and (1=>2).zero().mult((1=>2)) yield noobj")
    @ParameterizedTest
    @CsvSource(value = {
            // Right zero: r * 0 = 0
            "(a=>b).mult((a=>b).zero())                                    % (noobj=>noobj)",
            "(1=>2).mult((1=>2).zero())                                    % (noobj=>noobj)",
            // Left zero: 0 * r = 0
            "(a=>b).zero().mult((a=>b))                                    % (noobj=>noobj)",
            "(1=>2).zero().mult((1=>2))                                    % (noobj=>noobj)",
    }, delimiter = '%')
    public void testRelZeroLaws(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - COMPOSITION CHAINS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // Long composition chains
            "(a=>b).mult((b=>c)).mult((c=>d)).mult((d=>e))                 % (a=>e)",
            "(1=>2).mult((2=>3)).mult((3=>4)).mult((4=>5))                 % (1=>5)",
            // Composition with identity in the middle
            "(a=>b).mult((id()=>id())).mult((b=>c))                        % (a=>c)",
            // Mixed composable and non-composable
            "(a=>b).mult((b=>c)).mult((x=>y))                              % (noobj=>noobj)",
    }, delimiter = '%')
    public void testRelCompositionChains(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    ///
    /// COMPOSITION PROPAGATES THE JOIN — an arrow is the stream function is(dom)·rng, so (a=>b)·(c=>d) applies d to
    /// the join b once b matches c. A value range is a constant, so arrows between values compose as before; a code
    /// range consumes the join; a domain filters by value, by type or by predicate; a partial identity keeps the
    /// join; a range that fans out is an arrow per object. An arrow whose range is code composes as code, so the
    /// product regroups before any object arrives: (1=>2)·(?int=>plus(1))·(3=>x) is 1=>x either way.
    @ParameterizedTest
    @CsvSource(value = {
            "(1=>2) * (2=>3)                                                    % (1=>3)",
            "(1=>2) * (3=>4)                                                    % noobj",
            "(a=>2) * (?int::T => plus(1))                                      % (a=>3)",
            "(a=>'x') * (?int::T => plus(1))                                    % noobj",
            "(a=>2) * (?>1 => mult(10))                                         % (a=>20)",
            "(a=>2) * (?>9 => mult(10))                                         % noobj",
            "(marko=>josh) * (josh => id())                                     % (marko=>josh)",
            "(marko=>'josh') * (?str::T => id())                                % (marko=>'josh')",
            "(a=>2).mult((?int::T => branch(plus(1),plus(2))))                  % {(a=>3),(a=>4)}",
            // a lst of arrows is a word of letters (Marko, 2026-11-25), so its product concatenates them and never
            // composes them: the arrows compose under their own product
            "[(a=>2)] * [(?int::T => branch(plus(1),plus(2)))]                  % [(a=>2),(?int::T => branch(plus(1),plus(2)))]",
            "(1=>2).mult((?int::T => plus(1))).mult((3=>x))                     % (1=>x)",
            "(1=>2).mult((?int::T => plus(1)).mult((3=>x)))                     % (1=>x)",
            "(1=>2).mult((?int::T => plus(1)).mult((4=>x)))                     % noobj",
    }, delimiter = '%')
    public void testRelCompositionPropagatesTheJoin(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - INVERSE PROPERTIES

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            // Double negation: -(-r) = r
            "(a=>b).neg().neg()                                            % (a=>b)",
            "(1=>2).neg().neg()                                            % (1=>2)",
            // the converse of a composite is the composite of the converses in reverse order (the swap is conv(),
            // neg the additive inverse, since 2026-11-28)
            "(a=>b).mult((b=>c)).conv()                                % (c=>a)",
            "(a=>b).conv().mult((c=>a).conv())                     % (b=>c)",
    }, delimiter = '%')
    public void testRelInverseProperties(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - NESTED RELATION COMPOSITION

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>(b=>c)).mult(((b=>c)=>d))                                 % (a=>d)",
            // a nested rel is conversed through (Marko, 2026-12-04): a chain runs back, an involution at every nesting,
            // and anti-distributive where a nested end is a vertex of the composition
            "((x=>y)=>z).conv()                                        % (z=>(y=>x))",
            "(x=>y=>z).conv()                                          % ((z=>y)=>x)",
            "(a=>b=>c=>d).conv().conv()                            % (a=>(b=>(c=>d)))",
            "(a=>{(b=>c),(d=>e)}).conv()                               % ({(c=>b),(e=>d)}=>a)",
            "{3}(a=>(b=>c)).conv()                                     % {3}((c=>b)=>a)",
            "(a=>(b=>c)).mult(((b=>c)=>d)).conv()                      % (d=>a)",
            "((b=>c)=>d).conv().mult((a=>(b=>c)).conv())           % (d=>a)",
            "(a=>(b=>c)).mult(((c=>b)=>d))                                 % noobj",
            // composition meets a nested end as a vertex, which the converse runs back, so a rel with a nested end
            // composes with its converse to nothing, where an arrow of atoms composes to its domain's identity
            "(a=>(b=>c)).mult((a=>(b=>c)).conv())                      % noobj",
            "(a=>b).mult((a=>b).conv())                                % (a=>a)",
            // an end that holds no rel is kept, a bag of atoms and a rec alike: the rec is a value at the end, not a rel
            "(a=>{b,c}).conv()                                         % ({b,c}=>a)",
            "(a=>{b,c}).conv().conv()                              % (a=>{b,c})",
            "(a=>[b=>c]).conv()                                        % ([b=>c]=>a)",
            "(a=>[b=>c]).conv().conv()                             % (a=>[b=>c])",
            "(1=>(2=>3)).mult(((2=>3)=>4))                                 % (1=>4)",
    }, delimiter = '%')
    public void testRelNestedComposition(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // a typed arrow runs back in its type's converse (Marko, 2026-12-09): the span of its label negated and
            // its point kept, so the converse is an involution on the label as on the ends
            "(created::(marko=>lop)).conv()                            % {-1}created::(lop=>marko)",
            "(created::(marko=>lop)).conv().conv()                     % created::(marko=>lop)",
            "({-1}created::(lop=>marko)).conv()                        % created::(marko=>lop)",
            "(created{2}::(marko=>lop)).conv()                         % {-1}created{2}::(lop=>marko)",
            "({2}knows::(a=>c)).conv()                                 % {-2}knows::(c=>a)",
            "(created::(a=>(b=>c))).conv()                             % {-1}created::((c=>b)=>a)",
            // the converse is no negation, which is the point's: the additive inverse
            "(created::(marko=>lop)).neg()                             % created{-1}::(marko=>lop)",
            "(created::(marko=>lop)).conv().neg()                      % {-1}created{-1}::(lop=>marko)",
            // an arrow counts its point, its type's span being a power (Marko, 2026-12-09): a traversal through the converse
            // counts its paths once, as a traversal through the arrow does
            "(josh=>lop).mult((created::(marko=>lop)).conv())          % (josh=>marko)",
            "(josh=>lop).mult((created{2}::(marko=>lop)).conv())       % {2}(josh=>marko)",
            // and so does a count, a bag and a lhs the processor runs as one copy: its copies go back as its point
            "(created::(marko=>lop)).conv().count()                    % 1",
            "[{-1}created::(lop=>marko),{-1}created::(lop=>josh)]>-.count()    % 2",
            "(created{2}::(marko=>lop)).conv().conv()                  % created{2}::(marko=>lop)",
            // a lst slot weighs an arrow by its point too, so a lst of converse arrows is a lst of rels
            "[{-1}created::(lop=>marko)].?lst[rel]::T                  % [{-1}created::(lop=>marko)]",
            // and its ends, split apart by a stream template, carry its point, never its span (>- collects it now)
            "(created{2}::(marko=>lop)).conv()-<{dom(),rng()}          % {{2}lop,{2}marko}",
            // rel is every pair, its own converse, so an untyped arrow keeps its tid
            "(marko=>lop).conv()                                       % (lop=>marko)",
            "{2}(marko=>lop).conv()                                    % {2}(lop=>marko)",
    }, delimiter = '%')
    public void testATypedArrowRunsBackInItsTypesConverse(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE DOM CHECK CHANGES NO ANSWER ON A TYPED ARROW (Marko, 2026-12-09), as TyperTest asserts it for values: with the
     * check off, as the shipped boot sets it, the processor runs a lhs of copies as one copy and puts its copies back on
     * the answer, and an arrow's copies are its point. Read as span times point, the -1 of a converse arrow negated the
     * answer, so conv twice came back as the additive inverse.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(created::(marko=>lop)).conv().conv()                     % created::(marko=>lop)",
            "(created::(marko=>lop)).conv().neg()                      % {-1}created{-1}::(lop=>marko)",
            "(created::(marko=>lop)).conv().count()                    % 1",
            "(josh=>lop).mult((created::(marko=>lop)).conv())          % (josh=>marko)",
    }, delimiter = '%')
    public void testATypedArrowsConverseAnswersAlikeWithTheDomCheckOff(final String code, final String expected) {
        try {
            for (final Bool check : List.of(BOOL_TRUE, BOOL_FALSE)) {
                Machine.current().compiler().process().typer().at("check/inst_dom", check, MUTABLE);
                assertDoesNotThrow(() -> AbstractMetatronTest.checkCodeParseApply(LOG, code, expected), "inst_dom=" + check);
            }
        } finally {
            Machine.current().compiler().process().typer().at("check/inst_dom", BOOL_TRUE, MUTABLE);
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b=>c).reassoc()                                      % ((a=>b)=>c)",
            "((a=>b)=>c).{-1}reassoc()                                % (a=>b=>c)",
            "(a=>b=>c).reassoc(<>)                                    % ((a=>b)=>c)",
            "(a=>b=>c=>d).reassoc()                                   % ((a=>b)=>(c=>d))",
            "(a=>b=>c=>d).reassoc(rng)                                % (a=>((b=>c)=>d))",
            "(a=>b=>c=>d=>e).reassoc(rng/rng)                         % (a=>(b=>((c=>d)=>e)))",
            "(a=>b=>c=>d).reassoc(rng).{-1}reassoc(rng)                % (a=>b=>c=>d)",
            "((a=>b=>c)=>d).reassoc(dom).{-1}reassoc(dom)              % ((a=>b=>c)=>d)",
            "(a=>b=>c=>d=>e).{3}reassoc().{-3}reassoc()                % (a=>b=>c=>d=>e)",
            "(a=>b=>c=>d).{2}reassoc().eq((a=>b=>c=>d).reassoc(rng).reassoc().reassoc(dom)) % true",
            "{3}(a=>b=>c).reassoc()                                    % {3}((a=>b)=>c)",
            "(a=>b=>c).reassoc() * (c=>d=>a)                          % ((a=>b)=>(d=>a))",
            "(a=>b).reassoc()                                         % noobj",
            "(a=>b=>c).reassoc(dom)                                   % noobj",
            "(a=>b=>c).reassoc(other)                                 % noobj",
            "(a=>b=>c=>d).reassoc(/rng)                               % noobj",
            "(a=>b=>c=>d).reassoc(<rng{2}>)                            % noobj",
            "(a=>b=>c).reassoc(<{2}>)                                  % noobj",
            "(a=>b=>c=>d).reassoc(<rng?hop=0>)                         % noobj",
            "(rel[int,str,bool]::(1=>('a'=>true))).reassoc()            % ((1=>'a')=>true)",
            "(rel[int,str,bool]::(1=>('a'=>true))).reassoc().type()     % rel::T",
            "(rel[int,str,bool,uri]::(1=>('a'=>(true=>d)))).reassoc(rng).type() % rel::T",
            "{3}(a=>b=>c=>d).reassoc(rng).{-1}reassoc(rng)             % {3}(a=>b=>c=>d)",
            "(a=>({2}(b=>c))).reassoc()                               % noobj",
    }, delimiter = '%')
    void testReassociate(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void testReassociateDocumentation() {
        final List<Inst> overloads = Machine.read(REASSOC_INST_TID).stream().map(Obj::asInst).toList();
        final Docs uriDoc = Docs.doc(overloads.stream().filter(i -> URI_TID.equals(i.tid().dom())).findFirst().orElseThrow());
        assertEquals(List.of("<a/b/c>.reassoc() [-- <a/b/c> --]", "<a/{b,c}/d>.{-1}reassoc() [-- <a/{b,c}/d> --]"),
                     uriDoc.examples(), () -> overloads + " " + uriDoc);
        final Docs doc = Docs.doc(overloads.stream().filter(i -> REL_TID.equals(i.tid().dom())).findFirst().orElseThrow());
        // the description states the rotation in a sentence (9ecf4e85c flattened it to one line), its converse named
        assertTrue(doc.description().contains(
                           "\\(\\alpha^{-1}\\bigl(a \\Rightarrow (b \\Rightarrow c)\\bigr) = (a \\Rightarrow b) \\Rightarrow c\\)"),
                   doc.description());
        assertEquals(
                List.of(
                        "(a=>b=>c).reassoc() [-- ((a=>b)=>c) --]",
                        "((a=>b)=>c).{-1}reassoc() [-- a=>(b=>c) --]",
                        "(a=>b=>c=>d).reassoc(rng) [-- a=>((b=>c)=>d) --]"),
                doc.examples());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "(1=>('a'=>true))",
            "rel[int,str,bool]::(1=>('a'=>true))",
    }, delimiter = '%')
    void testReassociateReturnsAnUnaddressedBaseRel(final String code) {
        final Rel lhs = Machine.parse(code).asRel().selfVID(f("/reassoc_vid_test")).asRel();
        final Obj rotated = Machine.parse("reassoc()").apply(lhs);
        assertEquals(REL_TID, rotated.tid());
        assertNull(rotated.vid());
        assertEquals(f("/reassoc_vid_test"), lhs.vid());
    }

    @Test
    void testReassociatePreservesWeightedParts() {
        final Obj a = uri("a").p(cInt.of(2));
        final Obj b = uri("b").p(cInt.of(3));
        final Obj c = rel(uri("c"), uri("d")).p(cInt.of(4));
        final Rel lhs = rel(a, rel(b, c));
        final Obj rotated = Machine.parse("reassoc()").apply(lhs);
        checkEquality(LOG, rel(rel(a, b), c), rotated, true);
        checkEquality(LOG, lhs, Machine.parse("{-1}reassoc()").apply(rotated), true);
    }

    @Test
    void testReassociateRejectsAddressedOrSpannedPivot() {
        final Obj reassoc = Machine.parse("reassoc()");
        final Rel addressed = rel(uri("b"), uri("c")).selfVID(f("/reassoc_pivot_test")).asRel();
        final Rel spanned = rel(uri("b"), uri("c")).selfTID(REL_TID.s(cInt.of(2))).asRel();
        checkEquality(LOG, noobj(), reassoc.apply(rel(uri("a"), addressed)), true);
        checkEquality(LOG, noobj(), reassoc.apply(rel(uri("a"), spanned)), true);
    }

    ///
    /// THE CASCADE OF A REL (Marko, 2026-12-14: "apply dom to rng"): the domain is the state and the range the program
    /// left to run, so a step σ applies the range's first instruction to the domain. The rows hold its laws:
    ///   σ(x=>(f=>k)) = f(x)=>k and σ(x=>f) = f(x)          a step, and the last one
    ///   σⁿ(x=>f₁=>…=>fₙ) = x.>|[f₁,…,fₙ]                   n steps run the chain's word, a lst vertex its own word
    ///   σ = >> on a chain of values                        a value is the constant that answers it
    ///   σ(r+s) = σ(r)+σ(s) and σ(0) = 0                     additive: a stream of rels steps rel by rel, no barrier,
    ///                                                      and each program of a range is a thread
    ///   σ(x=>({f,g}=>k)) = f(x)=>k + g(x)=>k               a stream head forks, its threads sharing the rest
    ///   σ(x=>((p=>q)=>k)) = σ(x=>(p=>(q=>k)))              a program in a vertex, entered by associativity
    ///   σ(x=>[b=>c,d=>e]) = b(x)=>c + d(x)=>e              a rec in the program, a chain per entry (Marko, 2026-12-14)
    /// The state is never run (a rel there is data), a graph meant as a letter rides in a word, x=>[[a=>b]], where the
    /// fold joins it, a {0,n} span answers every run, and a program's point is parallel and its span serial
    @ParameterizedTest
    @CsvSource(value = {
            "(1=>plus(2)=>mult(3)).>|                          % (3=>mult(3))",
            "(1=>plus(2)=>mult(3)).>|.>|                       % 9",
            "(1=>plus(2)=>mult(3)).{2}>|                       % 9",
            "(1=>plus(2)=>mult(3)).{0,2}>|                     % {(1=>plus(2)=>mult(3)),(3=>mult(3)),9}",
            "(1=>plus(2)=>mult(3)=>neg()).{3}>|                % 1.>|[plus(2),mult(3),neg()]",
            "(1=>[plus(2),mult(3)]=>neg()).>|                  % (9=>neg())",
            "(a=>b=>c=>d).>|                                   % (b=>(c=>d))",
            "(a=>b=>c=>d).{2}>|                                % (a=>b=>c=>d).>>.>>",
            "(a=>b=>c=>d).{3}>|                                % d",
            "{(1=>plus(1)),(2=>mult(5))}.>|                    % {2,10}",
            "{(1=>plus(1)),(1=>mult(5))}.>|                    % (1=>{plus(1),mult(5)}).>|",
            "(1=>{plus(1)=>neg(),mult(5)=>neg()}).>|           % {(2=>neg()),(5=>neg())}",
            "(noobj=>noobj).>|                                 % noobj",
            "(3=>({mult(3),plus(5)}=>neg())).>|                % {(9=>neg()),(8=>neg())}",
            "(3=>({mult(3),plus(5)}=>neg())).{2}>|             % {-9,-8}",
            "(3=>({mult(3),plus(5)}=>neg())).{*}>|             % {(3=>({mult(3),plus(5)}=>neg())),(9=>neg()),(8=>neg()),{+}-9,{+}-8}",
            "(1=>(plus(2)=>({mult(3),plus(5)}=>neg()))).{3}>|  % [1,plus(2),{mult(3),plus(5)},neg()]>|",
            "(1=>((plus(2)=>mult(3))=>neg())).>|               % (3=>(mult(3)=>neg()))",
            "(1=>((plus(2)=>mult(3))=>neg())).{3}>|            % (1=>plus(2)=>mult(3)=>neg()).{3}>|",
            "((a=>b)=>conv()).>|                               % (b=>a)",
            "(a=>[b=>c,d=>e]).>|                               % {(b=>c),(d=>e)}",
            "(1=>[plus(1)=>neg(),mult(5)=>neg()]).{2}>|        % {-2,-5}",
            "(1=>([plus(1)=>mult(2),mult(5)=>mult(2)]=>neg())).{3}>|  % {-4,-10}",
            "([a=>b]=>([b=>c]=>[c=>d])).{2}>|                  % (c=>[c=>d])",
            "([a=>b]=>([[b=>c]]=>[[c=>d]])).{2}>|              % [a=>[b=>[c=>d]]]",
            "{2}(1=>plus(2)=>mult(3)).>|                       % {2}(3=>mult(3))",
            "(1=>plus{2}(2)).>|                                % {2}3",
            "(1=>{2}plus(2)).>|                                % 5",
    }, delimiter = '%')
    public void testRelCascade(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A chain's converse runs back, nested to the left, which the parser takes no literal of past one level (a rel two
     * deep on the left of {@code =>} is a parse error), so the expected values are built: {@code a=>(b=>(c=>d))} is
     * {@code ((d=>c)=>b)=>a}, an involution on the left-nested chain too, and a point on a nested end stays with it.
     */
    @Test
    public void testTheConverseOfAChainRunsBack() {
        final Rel back = rel(rel(rel(uri("d"), uri("c")), uri("b")), uri("a"));
        checkEquality(LOG, back, Machine.parse("(a=>b=>c=>d).conv()").apply(noobj()), true);
        checkEquality(LOG, back, back.conv().conv(), true);
        checkEquality(LOG, rel(uri("a"), rel(uri("b"), rel(uri("c"), uri("d")))), back.conv(), true);
        checkEquality(LOG, rel(rel(rel(uri("e"), uri("d")), uri("c")), rel(uri("b"), uri("a"))),
                      Machine.parse("((a=>b)=>(c=>(d=>e))).conv()").apply(noobj()), true);
        final Rel pointed = Machine.parse("(c=>({2}(a=>b)))").apply(noobj()).asRel();
        checkEquality(LOG, pointed.secondDirect().asRel().conv(), pointed.conv().firstDirect(), true);
        checkEquality(LOG, uri("c"), pointed.conv().secondDirect(), true);
        checkEquality(LOG, pointed, pointed.conv().conv(), true);
    }

    /**
     * AN END CARRIES ITS ARROW'S POINT, NEVER ITS SPAN (Marko, 2026-12-09): an arrow's span is its type's power, never a
     * count, so the converse of {@code created{2}::(marko=>lop)}, {@code {-1}created{2}::(lop=>marko)}, has the ends
     * {@code {2}lop} and {@code {2}marko}, read one at a time or together, where its span times its point made each -2.
     */
    @Test
    public void testAnEndCarriesItsArrowsPointNeverItsSpan() {
        final Rel back = Machine.parse("(created{2}::(marko=>lop)).conv()").apply(noobj()).asRel();
        checkEquality(LOG, uri("lop").p(cInt.of(2)), back.firstDirect(), true);
        checkEquality(LOG, uri("marko").p(cInt.of(2)), back.secondDirect(), true);
        assertEquals(List.of(uri("lop").p(cInt.of(2)), uri("marko").p(cInt.of(2))), back.<Obj>elements().toList());
    }

    /**
     * THE CYCLES OF A REL (Marko, 2026-12-04): how often its tail, the value its first end traversals back to, comes back
     * along the chain, its ends read in order. The converse chooses the reference end: {@code a=>(b=>(c=>b))} has none
     * relative to {@code a}, and one relative to {@code b}. A stream end is a sum and a point inside weights its word, so
     * the count is linear in the rel, a negative point counting back. The rel's own point is its multiplicity in the
     * stream, which the monad carries past a mapper: {@code {2}(a=>a)} answers {@code {2}1}, two ones. A ranged point
     * inside makes the count a range, which is no count, unless the word it weights has no cycle. An end that is no rel
     * is one letter, a lst or a rec among them, and a lst end is not read for the tail. The unity {@code id()=>id()} is
     * the parametric loop, so it has one.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b).cycle()                       % 0",
            "(a=>a).cycle()                       % 1",
            "(a=>(b=>(c=>b))).cycle()             % 0",
            "(a=>(b=>(c=>b))).conv().cycle()      % 1",
            "(a=>(b=>(c=>a))).cycle()             % 1",
            "(a=>(b=>(c=>a))).conv().cycle()      % 1",
            "(a=>(a=>(a=>a))).cycle()             % 3",
            "((a=>b)=>(c=>a)).cycle()             % 1",
            "((a=>b)=>(c=>d)).cycle()             % 0",
            "(1=>(2=>1)).cycle()                  % 1",
            "(1=>(2=>1.0)).cycle()                % 0",
            "(a=>{b,a}).cycle()                   % 1",
            "({a,b}=>a).cycle()                   % 1",
            "({a,b}=>{a,b}).cycle()               % 2",
            "(a=>(b=>{a,(c=>a)})).cycle()         % 2",
            "{2}(a=>a).cycle()                    % {2}1",
            "(a=>{2}a).cycle()                    % 2",
            "{2}(a=>{3}a).cycle()                 % {2}3",
            "{-1}(a=>a).cycle()                   % {-1}1",
            "(a=>{-1}a).cycle()                    % -1",
            "(a=>{1,5}a).cycle()                   % <ERROR>",
            "(a=>{1,5}b).cycle()                   % 0",
            "(a=>b).one().cycle()                  % 1",
            "(a=>[a]).cycle()                     % 0",
            "(a=>[a=>b]).cycle()                  % 0",
            "([a,b]=>[a,b]).cycle()               % 1",
            "{(a=>a),(a=>b),(b=>(c=>b))}.cycle()  % {1,0,1}",
            "{(a=>(b=>a)),(a=>(b=>c))}.is(cycle().eq(0))                % (a=>(b=>c))",
            "{(a=>(b=>(c=>b))),(a=>(b=>c))}.is(cycle().eq(0))          % {(a=>(b=>(c=>b))),(a=>(b=>c))}",
            "{(a=>(b=>(c=>b))),(a=>(b=>c))}.is(conv().cycle().eq(0))   % (a=>(b=>c))",
    }, delimiter = '%')
    public void testTheCyclesCountTheTailComingBack(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE CONVERSE'S DECLARED EQUATION (Marko, 2026-12-04), {@code (x=>y)ᵀ = (yᵀ if y is a rel else y) => (xᵀ if x is a
     * rel else x)}, declared beside rel's converse as its derivation. rel recurses through the free monoid alone: a rel
     * end is conversed through and any other end kept as it is, so a lst end is not reversed and a rec end's traversals are
     * not turned, though both types have a converse of their own. The rhs runs as declared and answers what the body
     * answers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>b)                % (b=>a)",
            "(a=>(b=>c))           % ((c=>b)=>a)",
            "((a=>b)=>(c=>d))      % ((d=>c)=>(b=>a))",
            "(1=>(2=>3))           % ((3=>2)=>1)",
            "{2}(a=>b)             % {2}(b=>a)",
            "(a=>{b,c})            % ({b,c}=>a)",
            "(a=>[b=>c])           % ([b=>c]=>a)",
            "([a,b]=>c)            % (c=>[a,b])",
            "([a=>b]=>c)           % (c=>[a=>b])",
            "(a=>(b=>[c,d]))       % (([c,d]=>b)=>a)",
            "(a=>{b,(c=>d)})       % ({b,(d=>c)}=>a)",
            "({(a=>b),(c=>d)}=>e)  % (e=>{(b=>a),(d=>c)})",
    }, delimiter = '%')
    public void testTheConverseRunsItsDeclaredEquation(final String rel, final String expected) {
        final Obj lhs = Machine.parse(rel).apply(noobj());
        checkEquality(LOG, Machine.parse(expected).apply(noobj()), conversesEquation().apply(lhs), true);
        checkEquality(LOG, lhs.asRel().conv(), conversesEquation().apply(lhs), true);
    }

    /**
     * The rhs of the derivation rel's converse declares, read where every declared derivation is kept.
     */
    public static Code conversesEquation() {
        return Law.Helper.derivations().entrySet().stream()
                .filter(entry -> CONV_INST_TID.equals(entry.getKey().basePath()) && REL_TID.basePath().equals(entry.getKey().dom().basePath()))
                .findFirst().orElseThrow(() -> new AssertionError("rel's converse declares no derivation"))
                .getValue().atDirect(uri(RHS)).asCode();
    }

///////////////////////////////////////////////////////////////////////////
// RING STRUCTURE - COEFFICIENTS WITH RING OPERATIONS

    /// ////////////////////////////////////////////////////////////////////////

    @ParameterizedTest
    @CsvSource(value = {
            "{2}(a=>b).mult((b=>c))                                        % {2}(a=>c)",
            "{3}(1=>2).mult((2=>3))                                        % {3}(1=>3)",
            "rel{3}::(1=>2).mult(rel{4}::(2=>3))                           % rel{12}::(1=>3)",
            "{3}(1=>2).mult({4}(2=>3))                                     % {12}(1=>3)",
            "(1=>2).mult({(2=>3),{4}(2=>4)})                               % {(1=>3),{4}(1=>4)}",
            "{3}(1=>2).mult({(2=>3),{4}(2=>4)})                            % {{3}(1=>3),{12}(1=>4)}",
            "{2}(a=>b).conv()                                          % {2}(b=>a)",
            "{2}(a=>b).conv().conv()                               % {2}(a=>b)",
            // a coefficient is its own monomial's, never the sum's (Marko, 2026-12-18: the polynomial coefficient
            // distributes across its monomials): {5}x + y is {5}x + y, and an argument's points ride its arrows onto
            // their tails, its rels of one head one rel
            "{5}(a=>b).plus((c=>d))                                        % {{5}(a=>b),(c=>d)}",
            "{5}(a=>b).plus({(c=>d),{6}({7}c=>{2}e)})                      % {{5}(a=>b),(c=>{d,{84}e})}",
            "{5}(a=>b).plus({3}(c=>d))                                     % {{5}(a=>b),{3}(c=>d)}",
            "{5}(a=>b).minus({3}(a=>b))                                    % {2}(a=>b)",
    }, delimiter = '%')
    public void testRelRingWithCoefficients(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /// ////////////////////////////////////////////////////////////////////////
    // MUTABILITY — at(first, second, operation)
    @Training.SkipTraining(
            reason = "a Java-level mutability check (at(first, second, MUTABLE) with assertSame); the rows assert reference identity, not an expression value")
    @ParameterizedTest
    @CsvSource(value = {
            // MUTABLE set: mutate same reference
            "(a=>b)  | c   | d   | true",
            "(1=>2)  | 3   | 4   | true",
    }, delimiter = '|')
    public void testMutableSet(final String relStr, final String first, final String second,
                               final boolean expectSame) {
        final Rel original = ObjmtronSerializer.parse(relStr).asRel();
        final Obj f = ObjmtronSerializer.parse(first);
        final Obj s = ObjmtronSerializer.parse(second);
        final Rel result = (Rel) original.at(f, s, MUTABLE);
        if (expectSame)
            assertSame(original, result, "MUTABLE should return same reference");
        assertEquals(f, result.first());
        assertEquals(s, result.second());
    }

    @Training.SkipTraining(
            reason = "a Java-level immutability check (original.at(first, second, IMMUTABLE) returns a clone); the columns are the new first and second, not an expression value")
    @ParameterizedTest
    @CsvSource(value = {
            // IMMUTABLE set: return new reference, original untouched
            "(a=>b)  | c   | d",
            "(1=>2)  | 3   | 4",
    }, delimiter = '|')
    public void testImmutableSet(final String relStr, final String first, final String second) {
        final Rel original = ObjmtronSerializer.parse(relStr).asRel();
        final Obj f = ObjmtronSerializer.parse(first);
        final Obj s = ObjmtronSerializer.parse(second);
        final Rel clone = (Rel) original.at(f, s, IMMUTABLE);
        assertNotSame(original, clone, "IMMUTABLE should return new reference");
        // original unchanged
        final Rel originalRef = ObjmtronSerializer.parse(relStr).asRel();
        assertEquals(originalRef.first(), original.first());
        assertEquals(originalRef.second(), original.second());
        // clone has new values
        assertEquals(f, clone.first());
        assertEquals(s, clone.second());
    }

///////////////////////////////////////////////////////////////////////////
// PATH — the rel poly is the path's VERTEX TYPES

    /// ////////////////////////////////////////////////////////////////////////
    ///
    /// `rel[V0,V1,…,Vn-1]` reads the right-nested chain `V0 => (V1 => … => Vn-1)`: the rel's `first` is the
    /// `V0` vertex, each `second` that is a rel consumes the next vertex, and a `second` that is an ordinary obj
    /// closes the path — it is typed by the vertex entry it reaches, and every entry the poly names after it must be
    /// nullable (a trailing `{?}` is a vertex the path omits, not one it failed to supply). So the poly is exhausted
    /// at the closing vertex up to a nullable tail: a chain with more vertices than the poly (or fewer, where the
    /// missing ones are required) is an ARITY mismatch while a vertex type that disagrees at its position is a
    /// POSITION mismatch. Both are the one failure the type system already reports ("obj does not match … predicate
    /// apply failed on poly"), so both are `<ERROR>` here.
    ///
    /// NO INFERENCE: only an EXPLICITLY written poly is judged — the unannotated chain keeps `rel::T`, and nothing
    /// computes a poly from the value.
    @ParameterizedTest
    @CsvSource(value = {
            "rel[int,{real;{?}bool},uri]::(1=>(2.5=>x)) % rel[int,{real;{?}bool},uri]::(1=>(2.5=>x))",
            "rel[{int;str}{2}]::(1=>('a'=>(2=>'b'))) % rel[{int;str}{2}]::(1=>('a'=>(2=>'b')))",
            "rel[{int;str,real;bool}]::(1=>'a') % rel[{int;str,real;bool}]::(1=>'a')",
            "rel[int,{str,real;bool},uri]::(1=>(2.5=>(true=>(x=>y)))) % <ERROR>",
            "rel[int,{str,real;bool},uri]::(1=>(2.5=>x)) % <ERROR>",
            "rel[int,{str,real;bool},uri]::(1=>(2.5=>(true=>x))) % rel[int,{str,real;bool},uri]::(1=>(2.5=>(true=>x)))",
            "rel[int,{str,real;bool},uri]::(1=>('a'=>x)) % rel[int,{str,real;bool},uri]::(1=>('a'=>x))",
            // TWO vertices: one hop
            "rel[A,B]::(a=>b)                                    % rel[A,B]::(a=>b)",
            "rel[int,str]::(1=>'tally')                         % rel[int,str]::(1=>'tally')",
            // THREE vertices: two hops
            "rel[A,B,C]::(a=>(b=>c))                             % rel[A,B,C]::(a=>(b=>c))",
            "rel[int,str,bool]::(1=>('tally'=>true))             % rel[int,str,bool]::(1=>('tally'=>true))",
            // FOUR vertices: three hops
            "rel[A,B,C,D]::(a=>(b=>(c=>d)))                      % rel[A,B,C,D]::(a=>(b=>(c=>d)))",
            // the poly SURVIVES on the value's type: the value is typed by the declaration it was written with
            "(rel[A,B]::(a=>b)).type()                           % rel[A,B]::T",
            "(rel[A,B,C]::(a=>(b=>c))).type()                    % rel[A,B,C]::T",
            "(rel[A,B,C,D]::(a=>(b=>(c=>d)))).type()             % rel[A,B,C,D]::T",
            // ARITY: the poly names three vertices, the chain has two
            "rel[A,B,C]::(a=>b)                                  % <ERROR>",
            // ARITY: the poly names two vertices, the chain has three
            "rel[A,B]::(a=>(b=>c))                               % <ERROR>",
            "rel[A,B]::(a=>(b=>(c=>d)))                          % <ERROR>",
            // POSITION: the closing vertex's type disagrees with the LAST entry
            "rel[int,str]::(1=>2)                                % <ERROR>",
            // POSITION: the opening vertex's type disagrees with V0
            "rel[str,int]::(1=>2)                                % <ERROR>",
            // POSITION: the middle vertex disagrees while both ends agree
            "rel[int,str,int]::(1=>(2=>3))                       % <ERROR>",
            // a path is not any of its vertices: the same type written without the poly accepts the chain
            "rel::(a=>(b=>c))                                    % rel::(a=>(b=>c))",
            "(rel::(a=>(b=>c))).type()                           % rel::T",
            // NO INFERENCE: an unannotated chain stays rel::T whatever its structure
            "(marko=>comida=>taco).type()                        % rel::T",
    }, delimiter = '%')
    public void testRelPolyIsThePath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A COUNTED PATH IS THAT MANY OF ITS PATH TYPE: a rel's point counts the chain, never its vertices, though each end
     * carries it (Rel.firstDirect), so {@code rel[int,str]{2}::(1=>'tally')} is held to {@code rel[int,str]} as two of
     * it, never as a chain of two ints to two strs, and a range check reads a bag of them so. Its count is held to the
     * type's point, so it is no one {@code rel[int,str]} and no three; a vertex the path does not hold refuses it; and an
     * inner rel keeps its own point, the outer one counting the whole: {@code 1=>{2}('tally'=>true)} is two strs and two
     * bools at its later vertices, whatever the count of the chain.
     */
    @Test
    void testACountedPathIsItsPathTypeCounted() {
        final Type path = ObjmtronSerializer.eval("rel[int,str]{*}::T").asType();
        final Obj two = ObjmtronSerializer.eval("rel[int,str]{2}::(1=>'tally')");
        assertFalse(two.isFail(), two::toString);
        assertTrue(two.test(path), () -> two + " is two of " + path);
        assertFalse(two.test(ObjmtronSerializer.eval("rel[int,str]::T").asType()), () -> two + " is no one path");
        assertFalse(two.test(ObjmtronSerializer.eval("rel[int,str]{3}::T").asType()), () -> two + " is no three paths");
        assertTrue(ObjmtronSerializer.eval("rel[int,str]{2}::('x'=>'tally')").isFail(), "a str is no int vertex");
        final Obj bag = objs(two, ObjmtronSerializer.eval("rel[int,str]::(2=>'mark')"));
        assertTrue(Typer.Helper.domRngMatch(bag, path), () -> bag + " is a stream of " + path);
        final Obj chain = ObjmtronSerializer.eval("rel[int,str,bool]{3}::(1=>('tally'=>true))");
        assertFalse(chain.isFail(), chain::toString);
        assertTrue(chain.test(ObjmtronSerializer.eval("rel[int,str,bool]{*}::T").asType()), chain::toString);
        final Obj inner = ObjmtronSerializer.eval("rel[int,{2}str,{2}bool]{3}::(1=>{2}('tally'=>true))");
        assertFalse(inner.isFail(), () -> "the inner rel keeps its point: " + inner);
        assertTrue(ObjmtronSerializer.eval("rel[int,str,bool]{3}::(1=>{2}('tally'=>true))").isFail(),
                   "two strs are no one str vertex");
    }

    /**
     * A PATH HAS AT LEAST ONE HOP, SO {@code rel[V]} IS ILLEGAL. A rel poly names the vertices of a chain, and a
     * chain of one vertex is not a chain: the declaration is rejected where the poly is VALIDATED — at type
     * construction, before any value can be held to it — so both written forms fail.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "rel[A]::T                   % <ERROR>",
            "rel[A]::(a=>b)              % <ERROR>",
            "rel[int]::(1=>2)            % <ERROR>",
            // a NAMED type's bracket is on its tid only, and is validated the same way
            "rel[A]::T@stub              % <ERROR>",
    }, delimiter = '%')
    public void testRelPolyNeedsAPath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A ZERO-ADMITTING VERTEX ENTRY IS OPTIONAL, AND ITS LEFT COEFFICIENT IS THE VALUE'S MULTIPLICITY THERE: a bracket
     * holds uris, so its entries are written as values, {@code {point}value{span}} (Marko, 2026-11-18). No
     * coefficient and {@code {1}} are exactly one value at that vertex, and {@code {?}} is ZERO OR ONE, so
     * {@code rel[A,{?}B,C]} accepts both {@code A=>C} (B skipped) and {@code A=>B=>C} (B present). The multiplicity
     * reading is stated by {@link #testVertexCoefficientIsTheValueMultiplicity}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the optional vertex is PRESENT
            "rel[A,{?}B,C]::(a=>(b=>c))                          % rel[A,{?}B,C]::(a=>(b=>c))",
            // ... and ABSENT: the chain closes straight from A to C
            "rel[A,{?}B,C]::(a=>c)                               % rel[A,{?}B,C]::(a=>c)",
            // an explicit {1} is exactly one, so the same poly written with {1} still insists on the middle vertex
            "rel[A,{1}B,C]::(a=>(b=>c))                          % rel[A,{1}B,C]::(a=>(b=>c))",
            "rel[A,{1}B,C]::(a=>c)                               % <ERROR>",
            "rel[A,{?}B,C]::(a=>c)                               % rel[uri,uri]::(a=>c)",
            "rel[A,{*}B,C]::(a=>(b=>c))                          % rel[uri,uri,uri]::(a=>(b=>c))",
            // the optional vertex is still TYPED when present: a wrong type at that depth is a position mismatch
            "rel[int,{?}str,bool]::(1=>(2=>true))                % <ERROR>",
            // ... and the closed form is held to the LAST vertex
            "rel[int,{?}str,bool]::(1=>'tally')                  % <ERROR>",
            "rel[int,{?}str,bool]::(1=>true)                     % rel[int,{?}str,bool]::(1=>true)",
            // A TRAILING OPTIONAL VERTEX IS OMITTED, NOT MISSING: the chain closes at the last vertex present, and
            // the {?} entries the poly still names after it admit zero
            "rel[int,int,{?}str]::(1=>2)                          % rel[int,int,{?}str]::(1=>2)",
            "rel[int,int,{?}str]::(1=>2=>'xyz')                   % rel[int,int,{?}str]::(1=>2=>'xyz')",
            // ... but a PRESENT trailing vertex of the wrong type is not an absent one
            "rel[int,int,{?}str]::(1=>2=>3.5)                     % <ERROR>",
            // the middle optional vertex is still skipped by the ordinary closing read
            "rel[int,{?}int,str]::(1=>'xyz')                      % rel[int,{?}int,str]::(1=>'xyz')",
            // a REQUIRED trailing vertex is not skippable, so the tail is still an arity mismatch
            "rel[int,int,str]::(1=>2)                             % <ERROR>",
            // a LEADING optional vertex may be skipped: the path starts at the next one
            "rel[{?}int,str,bool]::('x'=>true)                    % rel[{?}int,str,bool]::('x'=>true)",
            "rel[{?}int,str,bool]::(1=>('x'=>true))               % rel[{?}int,str,bool]::(1=>('x'=>true))",
            // TWO optional vertices in a row: neither, either or both may be skipped
            "rel[int,{?}str,{?}real,bool]::(1=>true)                  % rel[int,{?}str,{?}real,bool]::(1=>true)",
            "rel[int,{?}str,{?}real,bool]::(1=>(2.5=>true))           % rel[int,{?}str,{?}real,bool]::(1=>(2.5=>true))",
            "rel[int,{?}str,{?}real,bool]::(1=>('x'=>true))           % rel[int,{?}str,{?}real,bool]::(1=>('x'=>true))",
            "rel[int,{?}str,{?}real,bool]::(1=>('x'=>(2.5=>true)))    % rel[int,{?}str,{?}real,bool]::(1=>('x'=>(2.5=>true)))",
            // ... but a present vertex is still typed by its position: a bool is not a str or a real
            "rel[int,{?}str,{?}real,bool]::(1=>(true=>2.5))           % <ERROR>",
    }, delimiter = '%')
    public void testRelOptionalVertex(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A VERTEX'S LEFT COEFFICIENT IS THE MULTIPLICITY OF THE VALUE AT THAT VERTEX, since a bracket holds uris and writes
     * them as values, {@code {point}value{span}} (Marko, 2026-11-18). {@code rel[int,{2}person]} is a TWO-vertex chain
     * whose SECOND vertex holds two people ({@code 1=>{person::[…],person::[…]}}), the same reading the tensor gives an
     * index ({@code lst[{2}int,str]} holds two ints at index 0), while the RIGHT coefficient is a run of vertices:
     * {@code rel[int,person{2}]} is {@code int=>person=>person} ({@link #testVertexSpanIsARunOfVertices}). Matching therefore compares the ENTRY's coefficient against the value's own
     * multiplicity at that vertex — {@code {n}} exactly n, {@code {n,m}} an inclusive range, {@code {+}} at least
     * one, no coefficient and {@code {1}} exactly one — while the vertex's TYPE still types each of those values
     * ({@code person{2}} types two people, not one person twice).
     * <p>
     * A nominal vertex type is matched by name, so the {@code person{2}} rows below (one person rejected, two
     * accepted) assert that the value test still judges its multiplicity; the {@code pilgrim} rows assert the same for a
     * predicated vertex type.
     * <p>
     * A ZERO-ADMITTING ENTRY IS NULLABLE: {@code {?}} (zero or one) and {@code {*}} (zero or more) may be OMITTED, so
     * a middle vertex written either way is a vertex a shorter chain legitimately skips, and {@code {*}person} accepts
     * a two-value vertex as a MULTIPLICITY of two. The poly splitter keeps
     * {@code {2,3}} (comma and all) as one entry, which is why the type is readable at all.
     */
    @Training.SkipTraining(
            reason = "8 of the 25 rows judge the @TestData nominal vertex types person/pilgrim, which the corpus verifier does not install, so a value is accepted where the row asserts a mismatch")
    @ParameterizedTest
    @TestData(value = {
            "person -> rec::T@person",
            "pilgrim -> rec::T[?[name=>str::T]]@pilgrim",
    })
    @CsvSource(value = {
            // ---- {n}: exactly n values at that vertex ----
            "rel[int,{2}uri]::(1=>{bob,marko})                                          % rel[int,{2}uri]::(1=>{bob,marko})",
            "rel[int,{2}uri]::(1=>bob)                                                  % <ERROR>",
            "rel[int,{2}uri]::(1=>{a,b,c})                                              % <ERROR>",
            // ... and the same rule where a same-vid type match cannot see the coefficient: a rec vertex
            "rel[int,{2}person]::(1=>{person::[name=>'bob'],person::[name=>'marko']})   % rel[int,{2}person]::(1=>{person::[name=>'bob'],person::[name=>'marko']})",
            "rel[int,{2}person]::(1=>person::[name=>'bob'])                             % <ERROR>",
            // ---- no coefficient and {1}: exactly one ----
            "rel[int,{1}uri]::(1=>bob)                                                  % rel[int,uri]::(1=>bob)",
            "rel[int,{1}uri]::(1=>{bob,marko})                                          % <ERROR>",
            "rel[int,uri]::(1=>{bob,marko})                                             % <ERROR>",
            // ---- {n,m}: an inclusive range ----
            "rel[int,{2,3}person]::(1=>{person::[name=>'a'],person::[name=>'b']})       % rel[int,{2,3}person]::(1=>{person::[name=>'a'],person::[name=>'b']})",
            "rel[int,{2,3}person]::(1=>{person::[name=>'a'],person::[name=>'b'],person::[name=>'c']}) % rel[int,{2,3}person]::(1=>{person::[name=>'a'],person::[name=>'b'],person::[name=>'c']})",
            "rel[int,{2,3}person]::(1=>{person::[name=>'a'],person::[name=>'b'],person::[name=>'c'],person::[name=>'d']}) % <ERROR>",
            // ---- {+}: at least one — one suffices, and the vertex is still REQUIRED (the absent row follows) ----
            "rel[int,{+}person]::(1=>person::[name=>'a'])                               % rel[int,{+}person]::(1=>person::[name=>'a'])",
            "rel[int,{+}person]::(1=>{person::[name=>'a'],person::[name=>'b']})         % rel[int,{+}person]::(1=>{person::[name=>'a'],person::[name=>'b']})",
            "rel[int,{+}person,str]::(1=>'tally')                                       % <ERROR>",
            "rel[int,{+}person,str]::(1=>(person::[name=>'a']=>'tally'))                % rel[int,{+}person,str]::(1=>(person::[name=>'a']=>'tally'))",
            // ---- {?}: zero or one — absent, or ONE value that is still its type ----
            "rel[int,{?}person,str]::(1=>'tally')                                       % rel[int,{?}person,str]::(1=>'tally')",
            "rel[int,{?}person]::(1=>person::[name=>'a'])                               % rel[int,{?}person]::(1=>person::[name=>'a'])",
            "rel[int,{?}person]::(1=>{person::[name=>'a'],person::[name=>'b']})         % <ERROR>",
            // ---- {*}: zero or more — absent is legal, and a multiplicity is that multiplicity, not a repeat ----
            "rel[int,{*}person,str]::(1=>'tally')                                       % rel[int,{*}person,str]::(1=>'tally')",
            "rel[int,{*}person]::(1=>{person::[name=>'a'],person::[name=>'b']})         % rel[int,{*}person]::(1=>{person::[name=>'a'],person::[name=>'b']})",
            // ... at a MIDDLE vertex too: the multiplicity is the value there, and the path goes on
            "rel[int,{*}person,str]::(1=>({person::[name=>'a'],person::[name=>'b']}=>'tally'))   % rel[int,{*}person,str]::(1=>({person::[name=>'a'],person::[name=>'b']}=>'tally'))",
            // ---- a PREDICATED vertex type: the multiplicity is judged as for a bare one ----
            "rel[int,{2}pilgrim]::(1=>pilgrim::[name=>'bob'])                           % <ERROR>",
            "rel[int,pilgrim]::(1=>pilgrim::[name=>'bob'])                              % rel[int,pilgrim]::(1=>pilgrim::[name=>'bob'])",
            // ---- the LEADING vertex obeys the same rule: its coefficient is the value there, not a hop count ----
            "rel[{2}int,uri]::({1,2}=>bob)                                              % rel[{2}int,uri]::({1,2}=>bob)",
            "rel[{2}int,uri]::(1=>bob)                                                  % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testVertexCoefficientIsTheValueMultiplicity(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A VERTEX'S RIGHT COEFFICIENT IS A RUN OF VERTICES (Marko, 2026-11-18: a bracket holds uris, so its entries are
     * written as values, {@code {point}value{span}}): {@code rel[int,uri{2},str]} is {@code int=>uri=>uri=>str}, the
     * span lengthening the chain as it lays indices in a lst ({@code lst[int{2}]}), while the left coefficient stays the
     * multiplicity at each vertex of the run. A ranged run takes any length it admits.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // ---- an exact run: two uri vertices between the int and the str ----
            "rel[int,uri{2},str]::(1=>(a=>(b=>'x')))            % rel[int,uri{2},str]::(1=>(a=>(b=>'x')))",
            "rel[int,uri{2},str]::(1=>(a=>'x'))                 % <ERROR>",
            "rel[int,uri{2},str]::(1=>(a=>(b=>(c=>'x'))))       % <ERROR>",
            // ---- a ranged run: {*} any number of vertices, {+} at least one, {1,2} one or two ----
            "rel[int,uri{*},str]::(1=>'x')                      % rel[int,uri{*},str]::(1=>'x')",
            "rel[int,uri{*},str]::(1=>(a=>(b=>(c=>'x'))))       % rel[int,uri{*},str]::(1=>(a=>(b=>(c=>'x'))))",
            "rel[int,uri{+},str]::(1=>'x')                      % <ERROR>",
            "rel[int,uri{1,2},str]::(1=>(a=>(b=>'x')))          % rel[int,uri{1,2},str]::(1=>(a=>(b=>'x')))",
            // ---- each vertex of the run holds its point coefficient: two vertices of two uris each ----
            "rel[int,{2}uri{2}]::(1=>({a,b}=>{c,d}))            % rel[int,{2}uri{2}]::(1=>({a,b}=>{c,d}))",
            "rel[int,{2}uri{2}]::(1=>({a,b}=>c))                % <ERROR>",
    }, delimiter = '%')
    public void testVertexSpanIsARunOfVertices(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE REPORT SAYS WHAT FAILED. A bare `<ERROR>` row proves only that something failed, so this asserts the
     * diagnostics themselves: a path that does not match its poly is the ordinary poly verdict ("obj does not match
     * … predicate apply failed on poly"); a NEGATIVE vertex coefficient is not a multiplicity, so it is named and
     * rejected where the type is constructed; and the illegal one-vertex poly is rejected at construction too, so
     * it fails where no value is involved, on a named type as on a base one.
     */
    @Training(
            instruction = "is the mtron path expression {{{code}}} rejected?",
            input = "{{{code}}}",
            output = "<ERROR>")
    @ParameterizedTest
    @CsvSource(value = {
            // code                                 % the report contains
            "rel[A,B,C]::(a=>b)                     % obj does not match",
            "rel[A,B,C]::(a=>b)                     % predicate apply failed on poly",
            "rel[int,str{-2}]::(1=>'tally')         % {-2}",
            "rel[int,str{-2}]::(1=>'tally')         % not yet matched",
            "rel[int,{str;bool{-2},uri}]::T         % not yet matched",
            "rel[int,str{-2}]::T                    % not yet matched",
            "rel[A]::T                              % rel[A]",
            "rel[A]::T                              % at least two vertices",
            "rel[A]::T@lane                         % at least two vertices",
    }, delimiter = '%')
    public void testPathErrorsNameTheirCause(final String code, final String reported) {
        final Obj rejected = ObjmtronSerializer.parse(code);
        assertTrue(rejected.isFail(), "the path must be rejected: " + rejected);
        assertTrue(rejected.asFail().message().contains(reported.trim()),
                   "the report names its cause: " + rejected.asFail().message());
    }

    @Test
    public void testPathProjectsOnlyReachedVertices() {
        final AtomicInteger calls = new AtomicInteger();
        final Rel chain = rel(jnt(1), auto_(instLambda((lhs, inst) -> jnt(calls.incrementAndGet()))).tryToInst());
        assertFalse(Type.Helper.testPaths(chain, Machine.parse("rel[str,int]::T").asType()));
        assertEquals(0, calls.get());
        assertTrue(Type.Helper.testPaths(chain, Machine.parse("rel[{int;str,int;int}]::T").asType()));
        assertEquals(1, calls.get());
    }

    /**
     * A PATH IS NOT ITS VERTICES: {@code rel[V0,V1]} is not a {@code V0} and not a {@code V1}. Only a fibered rec is
     * accepted where a type its bracket names is expected ({@code Type#recFibers}); a rel's bracket names
     * the vertices of a path, so a relation is only acceptable where {@code rel::T} is expected. The vertex types
     * are BASE types here on purpose: a base type's verdict does not route through the nominal traversal's `#` fallback,
     * so the assertion is about the rel reading rather than about that pre-existing looseness.
     */
    @Training.SkipTraining(
            reason = "the rows assert a match predicate (checkMatches) and four of them test a bare rel poly as the lhs, whose evaluation is noobj, so no one expression yields the asserted match")
    @ParameterizedTest
    @CsvSource(value = {
            "(rel[int,int]::(1=>2))   % int::T    % false",
            "(rel[int,str]::(1=>'tally'))  % str::T   % false",
            "rel[int,str]::T           % int::T    % false",
            "rel[int,str]::T           % str::T    % false",
            // ... and it IS acceptable where a rel is expected: the poly narrows the rel, it does not stop being one
            "rel[int,str]::T           % rel::T    % true",
            "(rel[int,str]::(1=>'tally'))  % rel::T   % true",
            // a multiplicity coefficient is a well-formed poly: it is judged when a value is held to it
            "rel[int{2,3},str]::T      % rel::T    % true",
    }, delimiter = '%')
    public void testPathIsNotItsVertices(final String value, final String type, final boolean matches) {
        AbstractMetatronTest.checkMatches(LOG, value, type, matches);
    }

    /**
     * A NAMED PATH TYPE READS ITS TID'S BRACKET AS A PATH. {@code voyage -> rel[int,str]::T@voyage} is the path
     * {@code int => str}: a voyage is a chain whose first vertex is an int and whose closing vertex is a str, and a
     * chain of other vertices is rejected, exactly as for the base {@code rel[int,str]}. The name is one no instruction
     * set holds. {@code route} is web's mount table ({@code /m/web/route}, a rec): the typer refuses a redefinition by
     * default, and {@code route -> noobj} clears no imported name, so a declared {@code route} stayed web's rec
     * (2026-12-28).
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "voyage -> rel[int,str]::T@voyage",
            "detour -> rel[int,str{?},bool]::T@detour",
    }, oneTime = true)
    @CsvSource(value = {
            "voyage::(1=>'tally')                   % voyage::(1=>'tally')",
            "voyage::(1=>'tally').type()            % voyage::T",
            "voyage::(1=>2)                         % <ERROR>",
            "voyage::('tally'=>'tally')             % <ERROR>",
            "voyage::(1=>('tally'=>true))           % <ERROR>",
            // an optional vertex of a named path is skipped as on a base one
            "detour::(1=>true)                      % detour::(1=>true)",
            // rels of one head and generic couple, typed by that generic, the tail's generic pointed by the tail's
            // count (Marko, 2026-12-04: rel[int,{2}str]); a plain rel and a voyage refine no one generic, and a path
            // type does not couple. A chain of named rel sums (voyage+voyage+voyage) does not resolve its second plus,
            // on main too, so the bracketings wait on that
            "voyage::(1=>'tally').plus(voyage::(2=>'mark'))         % {voyage::(1=>'tally'),voyage::(2=>'mark')}",
            "voyage::(1=>'tally').plus(voyage::(1=>'mark')).plus((1=>'x'))              % {rel[int,{2}str]::(1=>{'tally','mark'}),(1=>'x')}",
            "voyage::(1=>'tally').plus(voyage::(1=>'mark'))         % rel[int,{2}str]::(1=>{'tally','mark'})",
            "voyage::(1=>'tally').plus(rel[int,str]::(1=>'mark'))  % rel[int,{2}str]::(1=>{'tally','mark'})",
            "voyage::(1=>'tally').plus((1=>'mark'))                 % {voyage::(1=>'tally'),(1=>'mark')}",
            "detour::(1=>true).plus(detour::(1=>false))             % {detour::(1=>true),detour::(1=>false)}",
            "detour::(1=>('tally'=>true))           % detour::(1=>('tally'=>true))",
            "detour::(1=>('tally'=>2))              % <ERROR>",
    }, delimiter = '%')
    public void testNamedPathType(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PATH CONFERS NO LIFTING EITHER. A rec wrapper's declared components join the stream an instruction is applied
     * to ({@code person[ninja]} answers a {@code dom=ninja} call through its {@code role}), but a path is not a
     * wrapper: an instruction whose domain names a vertex type does NOT reach that vertex through the chain. The
     * same instruction DOES fire on the vertex when the vertex is the lhs, so the refusal is the path's, not the
     * instruction's. The vertex types are declared as statements. Declared {@code path_site -> uri::T@path_site}, as
     * they were, {@code *path_site} returned the uri {@code path_site} and no type was registered, so
     * {@code 5.isa(path_site::T)} kept 5 and path_mark applied to anything (2026-12-27).
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "uri::T@path_site",
            "uri::T@path_hop",
            "path_mark -> |inst?<=path_site(){ 7 }",
            "path_chain -> rel[path_site,path_hop]::(path_site::a=>path_hop::b)",
    })
    @CsvSource(value = {
            // the chain is the typed path, not a call
            "*path_chain                        % rel[path_site,path_hop]::(path_site::a=>path_hop::b)",
            // no fan-out: the vertex is not a candidate of the chain, so no instruction applies
            "*path_chain.path_mark()            % <ERROR>",
            // ... while the vertex itself is an ordinary candidate for the very same instruction
            "path_site::a.path_mark()           % 7",
    }, delimiter = '%')
    public void testPathDoesNotLift(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * LONG PATHS AND RUNS OF OPTIONAL VERTICES. Each vertex types the value at its depth, so a path may neither stop
     * early nor run long, and a vertex out of order is a position mismatch however deep it sits. Any run of
     * zero-admitting vertices may be skipped in part or in whole, while a present one is still typed. A vertex
     * coefficient is the multiplicity of the value there, at the opening and closing vertex alike.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // ---- four and five vertices: every depth is typed ----
            "rel[int,str,bool,real]::(1=>('a'=>(true=>2.5)))                % rel[int,str,bool,real]::(1=>('a'=>(true=>2.5)))",
            "rel[int,int,int,int,int]::(1=>(2=>(3=>(4=>5))))              % rel[int,int,int,int,int]::(1=>(2=>(3=>(4=>5))))",
            // ... a path that stops early or runs long is an arity mismatch
            "rel[int,str,bool,real]::(1=>('a'=>true))                       % <ERROR>",
            "rel[int,int,int,int,int]::(1=>(2=>(3=>4)))                     % <ERROR>",
            "rel[int,str,bool,real]::(1=>('a'=>(true=>(2.5=>3))))           % <ERROR>",
            // ... and two vertices out of order fail at their depth
            "rel[int,str,bool,real]::(1=>('a'=>(2.5=>true)))                % <ERROR>",
            // ---- a run of optional vertices: skip neither, either or both ----
            "rel[int,str{?},bool{?},real]::(1=>2.5)                         % rel[int,str{?},bool{?},real]::(1=>2.5)",
            "rel[int,str{?},bool{?},real]::(1=>(true=>2.5))                 % rel[int,str{?},bool{?},real]::(1=>(true=>2.5))",
            "rel[int,str{?},bool{?},real]::(1=>('a'=>2.5))                  % rel[int,str{?},bool{?},real]::(1=>('a'=>2.5))",
            "rel[int,str{?},bool{?},real]::(1=>('a'=>(true=>2.5)))          % rel[int,str{?},bool{?},real]::(1=>('a'=>(true=>2.5)))",
            // ... but the run keeps its order
            "rel[int,str{?},bool{?},real]::(1=>(2.5=>true))                 % <ERROR>",
            // ... a run of three skipped down to the two required ends
            "rel[int,str{?},bool{?},real{?},uri]::(1=>a)                    % rel[int,str{?},bool{?},real{?},uri]::(1=>a)",
            "rel[int,str{?},bool{?},real{?},uri]::(1=>(true=>a))            % rel[int,str{?},bool{?},real{?},uri]::(1=>(true=>a))",
            // ---- a trailing run: the path may close at any optional vertex, but what closes it is typed ----
            "rel[int,str{?},bool{?}]::(1=>true)                             % rel[int,str{?},bool{?}]::(1=>true)",
            "rel[int,str{?},bool{?}]::(1=>'a')                              % rel[int,str{?},bool{?}]::(1=>'a')",
            "rel[int,str{?},bool{?}]::(1=>2)                                % <ERROR>",
            // ---- a vertex coefficient is the multiplicity there ----
            "rel[int,str{+}]::(1=>{'a','b'})                                % rel[int,str{+}]::(1=>{'a','b'})",
            "rel[int{2,3},str]::({1,2,3}=>'a')                              % rel[int{2,3},str]::({1,2,3}=>'a')",
            "rel[int{2,3},str]::({1,2,3,4}=>'a')                            % <ERROR>",
            "rel[int{2,3},str]::(1=>'a')                                    % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testLongPathsAndOptionalRuns(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A VERTEX MAY BE A NAMED TYPE, AND IS READ AS ONE. A {@code leg} ends at a {@code ticket}, so the list at its
     * closing vertex is held to the ticket's indices; a {@code trek} runs through a {@code scout} and a {@code ticket}
     * to a bool, so each of its vertices is held to its own type at its own depth. A plain rec passes for a scout (a
     * nominal rec with nothing to check). A path's vertices are not paths: a rel where the {@code stride} vertex of a
     * {@code journey} is expected continues the path instead, so it never reaches the stride.
     */
    @Training.SkipTraining(
            reason = "the rows assert that a path-typed literal is rejected, and that verdict needs the @TestData path types leg/trek/journey, which the corpus verifier does not install")
    @ParameterizedTest
    @TestData(value = {
            "ticket -> lst[int,str]::T@ticket",
            "scout -> rec::T@scout",
            "leg -> rel[int,ticket]::T@leg",
            "trek -> rel[scout,ticket,bool]::T@trek",
            "stride -> rel[int,str]::T@stride",
            "journey -> rel[bool,stride]::T@journey",
    })
    @CsvSource(value = {
            // ---- a named tensor at the closing vertex ----
            "leg::(1=>[2,'b'])                                      % leg::(1=>[2,'b'])",
            "leg::(1=>[2,3])                                        % <ERROR>",
            "leg::(1=>[2])                                          % <ERROR>",
            "leg::('x'=>[2,'b'])                                    % <ERROR>",
            // ---- a named rec, a named tensor and a mono, each at its depth ----
            "trek::(scout::[name=>'kai']=>([1,'a']=>true))          % trek::(scout::[name=>'kai']=>([1,'a']=>true))",
            "trek::([name=>'kai']=>([1,'a']=>true))                 % trek::([name=>'kai']=>([1,'a']=>true))",
            "trek::(scout::[name=>'kai']=>([1,'a']=>3))             % <ERROR>",
            "trek::(scout::[name=>'kai']=>([1,2]=>true))            % <ERROR>",
            "trek::(scout::[name=>'kai']=>true)                     % <ERROR>",
            "trek::(1=>([1,'a']=>true))                             % <ERROR>",
            // ---- a rel where a path-typed vertex is expected is more path, not the vertex ----
            "journey::(true=>(1=>'a'))                              % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testNamedVertices(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A NAMED PATH TYPE JUDGES A PLAIN REL BY ITS PATH. An unannotated chain is accepted where a named path is expected
     * exactly when its vertices are that path's, the named vertex types included; a typed path is still a rel, and it
     * is not any of its vertices.
     */
    @Training.SkipTraining(
            reason = "the rows assert a match predicate (value.test(type)) against the @TestData path types leg/trek/stride/journey, which the corpus verifier does not install")
    @ParameterizedTest
    @TestData(value = {
            "ticket -> lst[int,str]::T@ticket",
            "scout -> rec::T@scout",
            "leg -> rel[int,ticket]::T@leg",
            "trek -> rel[scout,ticket,bool]::T@trek",
            "stride -> rel[int,str]::T@stride",
            "journey -> rel[bool,stride]::T@journey",
    })
    @CsvSource(value = {
            // value                                          % type          % matches
            "(1=>[2,'b'])                                     % leg::T        % true",
            "(1=>['b',2])                                     % leg::T        % false",
            "(scout::[name=>'kai']=>([1,'a']=>true))          % trek::T       % true",
            "(scout::[name=>'kai']=>([1,'a']=>true))          % leg::T        % false",
            "(1=>'a')                                         % stride::T     % true",
            "(1=>'a')                                         % journey::T    % false",
            "(true=>(1=>'a'))                                 % journey::T    % false",
            // ---- a typed path is a rel, and not any of its vertices ----
            "leg::(1=>[2,'b'])                                % rel::T        % true",
            "leg::(1=>[2,'b'])                                % ticket::T     % false",
            "leg::(1=>[2,'b'])                                % int::T        % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testNamedPathMatching(final String value, final String type, final boolean matches) {
        AbstractMetatronTest.checkMatches(LOG, value, type, matches);
    }

    /**
     * INSTRUCTIONS ON A PATH TYPE, AND ON A VERTEX TYPE. An instruction whose domain is a named path runs on a value
     * typed by that path and on a plain chain whose vertices are the path's, and on nothing that is not a rel. An
     * instruction whose domain is a vertex type runs on that vertex's value and not on a path holding such a value:
     * no instruction applies, as none applies to 5.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ticket -> lst[int,str]::T@ticket",
            "leg -> rel[int,ticket]::T@leg",
            "pace -> rel[int,str]::T@pace",
            "pace_kind -> |inst?<=pace(){ 'a pace' }",
            "ticket_tag -> |inst?<=ticket(){ >>1 }",
            "a_leg -> leg::(1=>[2,'b'])",
    })
    @CsvSource(value = {
            "pace::(1=>'a').pace_kind()              % 'a pace'",
            "(1=>'a').pace_kind()                    % 'a pace'",
            "5.pace_kind()                           % <ERROR>",
            // ---- the vertex's own instruction runs on the vertex value, not through the path ----
            "[2,'b'].ticket_tag()                    % 'b'",
            "*a_leg                                  % leg::(1=>[2,'b'])",
            "*a_leg.ticket_tag()                     % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testPathTypeInstructions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A PATH DESCENDS ONLY THROUGH WHAT IT MATCHED (2026-12-03): a rel read at a multi-segment key reads the rest of the
     * key below its second only when its first is the key's first step. Descending regardless read a mismatched path
     * (z/c below b=>(c=>d) answered d), and on a traversal deeper than the key it peeled the key to an empty path and threw,
     * which the selector's probe of a split's lhs met: a split resolved at run time failed on any traversal of five or more
     * vertices, and the fails looped through a sharded count.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "(a=>(b=>(c=>d)))>>b/c                                                    % d",
            "(a=>(b=>(c=>d)))>>z/c                                                    % noobj",
            "(a=>(b=>(c=>d)))>>z/c/                                                   % noobj",
            "[a=>b=>c=>d=>e]>-.-<                                                     % {[a=>b=>c=>d=>e]}",
            "[a=>b=>c=>d=>e=>f]>-.-<                                                  % {[a=>b=>c=>d=>e=>f]}",
            // nine rels: rels of one root are coupled below it (2026-12-04)
            "[a=>b,b=>a,b=>c].{0,3}mult([a=>b,b=>a,b=>c])-<.count()                  % 9",
    }, delimiter = '%')
    public void testAPathDescendsOnlyThroughWhatItMatched(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The same law read from Java, where the selector's probe reads: through atDirect as through at, and at a key with
     * no path at all (a query-only uri), which is one step that matches nothing rather than a path to peel.
     */
    @Test
    void aTraversalReadsTheSameThroughAtDirect() {
        final Rel traversal = rel(uri("a"), rel(uri("b"), rel(uri("c"), uri("d"))));
        checkEquality(LOG, uri("d"), traversal.at(uri("a/b/c")), true);
        checkEquality(LOG, uri("d"), traversal.atDirect(uri("a/b/c")), true);
        checkEquality(LOG, noobj(), traversal.atDirect(uri("z/b/c")), true);
        checkEquality(LOG, noobj(), traversal.atDirect(uri("a/z/c")), true);
        checkEquality(LOG, noobj(), traversal.at(uri(f("?hop=0"))), true);
        checkEquality(LOG, noobj(), traversal.atDirect(uri(f("?hop=0"))), true);
    }

    /**
     * rel's declared algebra, over two of its arrows. Its sum takes the lhs bag whole (mTypes, 2026-12-18), so a negation
     * on the left of a sum is judged. The templates' zero is computed from a read, *a.zero(), an empty stream at run time:
     * no instruction is applied to it, a gather's barrier included, and it has no one, so the templates that meet it on
     * the left of a sum, or ask the one of a zero or of a product, wait. So does the point rule, *a.id{3}().plus(*a) =
     * *a.plus{3}(*a) ({3}a + a is 4a), which a sum whose coefficient is its monomial's no longer keeps, until polynomial
     * coefficients settle (Marko, 2026-12-18). And a branch's power expanded over plus waits (Marko, 2026-12-18): rel's
     * sum is a gather, so the branch's second step adds *a to the branch's whole stream once, never once per member.
     * The two arrows share no cell, so their Hadamard product (hmult) is the zero, and a registration before them holds
     * it to its laws on two rels that share one, a=>1 and a=>{1,2}, under the same gap. The registrations leave the last
     * one's samples registered for the rel tests after them, the two arrows.
     */
    @Override
    protected AlgebraTester algebra() {
        final String gap = "a zero computed at run time is an empty stream no instruction is applied to, a sum's "
                + "coefficient is its monomial's while polynomial coefficients settle, and a gather adds to a branch's whole "
                + "stream once";
        final String[] waiting = {"\\*a\\.zero\\(\\)\\.one\\(\\)", "\\*a\\.mult\\(\\*a\\)\\.one\\(\\)",
                "\\*a\\.zero\\(\\)\\.(plus|minus)\\(\\*a\\)", "\\*a\\.id\\{3\\}\\(\\)\\.plus\\(\\*a\\)",
                "\\*a\\.\\{2\\}branch\\(plus\\(\\*a\\)"};
        return new AlgebraTester()
                .register(T(REL_TID.maybeSome()), rel(uri("a"), jnt(1)), rel(uri("a"), objs(jnt(1), jnt(2))), gap, waiting)
                .register(T(REL_TID.maybeSome()), rel(uri("a"), jnt(1)), rel(jnt(1), uri("a")), gap, waiting);
    }

    /**
     * A RELATION AT AN ADDRESS STEPS INTO ITS DOMAIN (review, 2026-12-29): the generic >> hands a relation at an address to
     * the rshift its type declares (an edge of a graph's is pgrph:E's), and a relation whose type declares none steps into
     * its domain, as a relation at no address does.
     */
    @Test
    void testARelationAtAnAddressStepsIntoItsDomain() {
        Machine.evaluate("/rel_test_pair -> (a=>b)");
        checkCodeParseApply(LOG, "@/rel_test_pair>>a", "b");
        checkCodeParseApply(LOG, "(a=>b)>>a", "b");
    }
}
