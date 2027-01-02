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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.impl.MRecSingle;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;
import java.util.Map;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.ACTION;
import static studio.phaseshift.metatron.Tokens.GOT;
import static studio.phaseshift.metatron.Tokens.LHS;
import static studio.phaseshift.metatron.Tokens.REASON;
import static studio.phaseshift.metatron.furi.fURI.Singleton.NOOBJ;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.MONOID_ACTION_FORM_B;
import static studio.phaseshift.metatron.isa.m.mInstSet.MULT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.REC_PREFIX_STEPS_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.REC_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.update_;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.STRCT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.IMMUTABLE;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import studio.phaseshift.metatron.algebra.AlgebraTester;

public class RecTest extends AbstractObjTest {
    @ParameterizedTest
    @CsvSource(value = {
            "{2}[a=>b] % rot(1) % {2}[b=>a]",
            "{2}[a=>[b=>c]] % deriv([a=>b]) % {2}[b=>c]",
            "{2}[a=>b] % shuffle([_=>_]) % {2}[a=>b]",
            "[a=>[b=>c]] % rot(1) % [c=>[a=>b]]",
            "[a=>b] % plus([a=>c]) % [a=>{b,c}]",
            "[a=>b] % mult([b=>c]) % [a=>[b=>c]]",
            "[a=>[b=>c]] % deriv([a=>b]) % [b=>c]",
            "[a=>b] % conv() % [b=>a]",
            "[a=>b] % neg() % [a=>{-1}b]",
            "[a=>b] % zero() % [=>]",
            "[a=>b,c=>d] % hmult([a=>b]) % [a=>b]"
    }, delimiter = '%')
    public void testAnchoredResult(final String value, final String operation, final String expected) {
        this.checkAnchoredResult(value, operation, expected);
    }


    @AfterEach
    public void clearStack() {
        Machine.current().memory().stackBaseFrame().at(f("+"), uri(NOOBJ).c(cInt::zero), MUTABLE);
    }

    @Test
    public void testRelativeReferenceUsesItsCurrentReadScope() {
        final Rec shared = rec(uri("b"), auto_from_(f("../../x")).tryToInst());
        final Rec one = rec(uri("a"), shared, uri("x"), jnt(1));
        final Rec two = rec(uri("a"), shared, uri("x"), jnt(2));
        final Uri path = uri("a/b");
        assertEquals(jnt(1), one.at(path));
        assertEquals(jnt(2), two.at(path));
        assertEquals(noobj(), shared.at("b"));
        assertEquals(jnt(1), one.at(path));
    }

    // one of the sample's ends is its own key (1=>a meets a=>1), so its products with itself hold traversals and the
    // multiplicative rows compare traversals, not [=>] with [=>] (algebra() registers rec with this sample too)
    private Obj sample() {
        return rec(uri("a"), jnt(1), uri("b"), jnt(2), uri("c"), jnt(3), jnt(1), uri("a"));
    }


    @Disabled("the dereference reads 1, expected 3 (measured 2026-12-08)")
    @Test
    public void testDereference() {
        final Rec r = ObjmtronSerializer.parse("[a=>1@x,b=>2]");
        assertEquals(Long.valueOf(1), r.at("a").jvm());
        assertEquals(Long.valueOf(2), r.at("b").jvm());
        assertEquals(Long.valueOf(3), ObjmtronSerializer.parse("@x + 2").apply().jvm());
        assertEquals(Long.valueOf(3), r.at("a").jvm());
        assertEquals(Long.valueOf(2), r.at("b").jvm());
    }

    @Training(
            instruction = "when the {{{rec}}} rec is rshifted by the {{{key}}} key, what is the result?",
            input = "{{{rec}}}>>{{{key}}}",
            output = "{{{value}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // rec                                 % key                  % value
            "[/m/web/portal_page/hello=>[js=>42]]   % m                    % [web=>[portal_page=>[hello=>[js=>42]]]]",
            "[/m/web/portal_page/hello=>[js=>42]]   % m/web/portal_page     % [hello=>[js=>42]]",
            "[a=>b]                                % c                    % noobj",
            "[a=>b]                                % </>                  % noobj",
            "[a=>b]                                % a                    % b",
            "[a=>b]                                % a                    % /m/uri::b",
            "[a=>b]                                % a/                   % a=>b",
            "[a=>{b,c}]                            % a/                   % a=>{b,c}",
            "[a=>noobj]                            % a/                   % noobj", // (a=>noobj) TODO:
            "[a=>noobj]                            % a                    % noobj",
            "[=>]                                  % a                    % noobj",
            "[1=>[2=>3]]                           % 1                    % [2=>3]",
            "[1=>[2=>3]]                           % 2                    % noobj",
            "[a=>[b=>c],a/b/c=>[e=>f]]             % a/b/c                % [e=>f]",
            "[a=>[b=>c],a/b/c=>[e=>f]]             % a/b                  % {c,[c=>[e=>f]]}",
            // "[a=>[b=>c],a/b=>c]               % a/b                  % {c,c}",
            // "[a=>[b=>c],a/b/c=>[e=>f]]             % a/b/c/               % [a/b/c=>[e=>f]].>-{,}",
            "[a=>[b=>c,d=>[e=>f]]]                 % a                    % [b=>c,d=>[e=>f]]",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/                   % a=>[b=>c,d=>[e=>f]]",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/b                  % c",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/d                  % [e=>f]",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/d/e                % f",
            // "[a=>[b=>c,d=>[e=>f]]]                 % a/d/e/               % /m/rel::a/d/e=>f",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/#                  % {c,[e=>f]}",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/+                  % {c,[e=>f]}",
            "[a=>[b=>c,d=>[e=>f]]]                 % a/+/e                % f",
            "[a=>[b=>c,d=>[e=>{1,2,3,4}]]]         % a/+/e                % {1,2,3,4}"
    }, delimiter = '%')
    public void testKeyValue(final String rec, final String key, final String value) {
        Rec r = ObjmtronSerializer.parse(rec);
        Obj k = ObjmtronSerializer.parse(key);
        Obj v = ObjmtronSerializer.parse(value);
        Obj actual = r.at(k);
        LOG.debug("testing %s at %s is %s [expected:%s]", k, r, actual, v);
        assertTrue(r.isRec());
        assertEquals(v, actual);
    }

    @Training(
            instruction = "does the {{{recA}}} rec match the {{{recB}}} rec?",
            input = "{{{recA}}}.isa({{{recB}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // rec                                 % key                                        % value
            "[=>]                                  % [a=>b]                                     % false",
            "[a=>b]                                % [=>]                                       % true",
            "[a=>b]                                % [a=>b]                                     % true",
            "[a=>b,c=>d]                           % [a=>b]                                     % true",
            "[a=>b,c=>d]                           % [a=>b,c=>e]                                % false",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>2]]                           % true",
            "[a=>b,c=>[d=>[a=>b]]]                 % [a=>b,c=>[d=>get(a).is(eq(b))]]            % true",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>is(gt(0))]]                   % true",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>is(gt(3))]]                   % false",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>isa(int::T[is(gt(0))])]]      %   true",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>is(gt(10))]]                  % false",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>isa(int::T[is(gt(10))])]]     % false",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>int::T[is(gt(10))]]]          % false",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>int::T[is(gt(1))]]]           % true",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>isa(int::T)]]                 % true",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>[d=>isa(str::T)]]                 % false",
            "[a=>b,c=>[d=>2]]                      % [a=>b,c=>rec::T]                           % true",
            "[a=>b,c=>[d=>2]]                      % [a=>uri::T,c=>rec::T]                      % true",
            "[a=>b,c=>[d=>2]]                      % [a=>uri::T[is(eq(b))],c=>rec::T]           % true",
            "[a=>b,c=>[d=>2]]                      % [a=>str::T,c=>rec::T]                      % false",
            "[a=>b,c=>[d=>2]]                      % rec::T                                     % true",
            "[a=>b,c=>[d=>2]]                      % str::T                                     % false",
            "[a=>b,c=>[d=>2]]                      % rec::T[is(rng().count().eq(2))]            % true",
            "[a=>b,c=>[d=>2]]                      % rec::T[is(rng().count().eq(3))]            % false",
            "noobj                                 % ?str::T                                    % false",
            "noobj                                 % str{?}::T                                  % true",
            "[a=>2]                                % [a=>int::T,b=>?str::T]                     % false",
            "[a=>2]                                % [a=>int::T,uri{?}::b=>str::T]              % true",
            "[=>]                                  % [a=>int::T,uri{?}::b=>str::T]              % false",
            "[=>]                                  % [uri{?}::a=>int::T,uri{?}::b=>str::T]      % true",
            "[a=>'bad']                            % [uri{?}::a=>int::T,uri{?}::b=>str::T]      % false",
            "[a=>2,b=>0]                           % [uri{?}::a=>int::T,uri{?}::b=>str::T]      % false",
            // THE TAIL (Marko, 2026-12-12): {*}uri::T, span {*} and point {1}, lays a run along the keys, and an entry no
            // other key claims must fill one of its slots; a point lays nothing, so uri{*}::T is one slot
            "[name=>'marko',a=>1,b=>2]             % [name=>str::T,{*}uri::T=>int::T]           % true",
            "[name=>'marko',a=>1,b=>'x']           % [name=>str::T,{*}uri::T=>int::T]           % false",
            "[name=>'marko']                       % [name=>str::T,{*}uri::T=>int::T]           % true",
            "[a=>1]                                % [name=>str::T,{*}uri::T=>int::T]           % false",
            "[name=>2,a=>1]                        % [name=>str::T,{*}uri::T=>int::T]           % false",
            "[name=>2]                             % [uri{?}::name=>str::T,{*}uri::T=>int::T]   % false",
            "[a=>1]                                % [uri{?}::name=>str::T,{*}uri::T=>int::T]   % true",
            "[a=>1,b=>2]                           % [{*}uri::T=>int::T]                        % true",
            "[a=>1,b=>'x']                         % [{*}uri::T=>int::T]                        % false",
            "[=>]                                  % [{*}uri::T=>int::T]                        % true",
            "[=>]                                  % [{+}uri::T=>int::T]                        % false",
            "[a=>1]                                % [{+}uri::T=>int::T]                        % true",
            "[a=>1,b=>'x']                         % [uri{*}::T=>int::T]                        % true",
            "[x=>[radius=>3],y=>[radius=>4]]       % [{*}uri::T=>[radius=>int::T]]              % true",
            "[x=>[radius=>3],y=>[radius=>'big']]   % [{*}uri::T=>[radius=>int::T]]              % false",
            "[a=>1,b=>'x']                         % [{*}uri::T=>int::T,{*}#::T=>str::T]        % true",
            "[a=>true]                             % [{*}uri::T=>int::T,{*}#::T=>str::T]        % false",
            // a typed key is a span of one (Marko, 2026-12-12): at least one entry, open to the rest of the rec unless a
            // tail closes it, and its slot takes an entry no tail would fill before one a tail would
            "[a=>'x',445=>[22,3]]                  % [uri::T=>str::T]                           % true",
            "[a=>'x',b=>3]                         % [uri::T=>str::T,{*}uri::T=>#::T]           % true",
            "[a=>'x',445=>[22,3]]                  % [uri::T=>str::T,{*}uri::T=>#::T]           % false",
            "[a=>'x',b=>2]                         % [uri::T=>str::T,{*}uri::T=>int::T]         % true",
            "[a=>'x',b=>'y']                       % [uri::T=>str::T,{*}uri::T=>int::T]         % false",
            "[a=>1,b=>'x']                         % [uri::T=>#::T,{*}uri::T=>int::T]           % true",
            "[a=>1,b=>'x',c=>'y']                  % [uri::T=>#::T,{*}uri::T=>int::T]           % false",
            // THE KEYS ARE INDEPENDENT CHECKS (Marko, 2026-12-13), as a refinement's levels are: one entry may fill
            // several keys, and only a tail closes the pattern
            "[a=>1]                                % [{+}uri::T=>int::T,{+}#::T=>int::T]                     % true",
            "[name=>'io',radius=>1821]             % [name=>str::T,uri::T=>str::T,{*}uri::T=>int::T]         % true",
            "[a=>'x']                              % [uri::T=>str::T,#::T=>str::T,{*}uri::T=>int::T]         % true",
            // a key matching many addresses (#) names none: its slots take as many entries as its span
            "[a=>1,b=>true]                        % [#=>int::T,{*}uri::T=>str::T]                           % false",
            "[a=>1,b=>'x']                         % [#=>int::T,{*}uri::T=>str::T]                           % true",
            // the typed keys' slots are matched, so no order of the keys decides
            "[a=>'x',b=>true]                      % [uri::T=>#::T,{?}uri::T=>str::T,{*}uri::T=>int::T]      % true",
            "[a=>'x',b=>true]                      % [{?}uri::T=>str::T,uri::T=>#::T,{*}uri::T=>int::T]      % true",
            "[a=>1,b=>'x']                         % [uri::T=>#::T,{+}uri::T=>int::T,{*}uri::T=>str::T]      % true",
            // a key that is itself a run fills the run whole: a signature against a signature
            "[{*}uri::T=>int::T]                   % [{*}uri::T=>int::T]                                     % true",
            "[{+}uri::T=>int::T]                   % [{+}uri::T=>int::T]                                     % true",
            // a nested rec judges as its paths do, as a space reads them both: a * (b + c) is a b + a c
            "[a=>[b=>1]]                           % [a/b=>int::T,{*}uri::T=>int::T]                         % true",
            "[a/b=>1]                              % [a/b=>int::T,{*}uri::T=>int::T]                         % true",
            "[a=>[b=>1,c=>2]]                      % [a/b=>int::T,{*}uri::T=>int::T]                         % true",
            "[a=>[b=>1,c=>'x']]                    % [a/b=>int::T,{*}uri::T=>int::T]                         % false",
            "[a/b=>1,a/c=>'x']                     % [a/b=>int::T,{*}uri::T=>int::T]                         % false",
            "[a/b=>1]                              % [a=>[b=>int::T],{*}uri::T=>str::T]                      % true",
            "[a=>[b=>1]]                           % [a=>[b=>int::T],{*}uri::T=>str::T]                      % true",
            // a run of two is two keys; a range takes any count it admits; a tail may ask for two
            "[a=>'x',b=>'y']                       % [{2}uri::T=>str::T]                                     % true",
            "[a=>'x']                              % [{2}uri::T=>str::T]                                     % false",
            "[a=>'x',b=>'y',c=>1]                  % [{2}uri::T=>str::T,{*}uri::T=>int::T]                   % true",
            "[a=>'x',b=>'y',c=>'z']                % [{2}uri::T=>str::T,{*}uri::T=>int::T]                   % false",
            "[a=>'x',b=>'y',c=>1]                  % [{0,2}uri::T=>str::T,{*}uri::T=>int::T]                 % true",
            "[a=>1,b=>2]                           % [{2,}uri::T=>int::T]                                    % true",
            "[a=>1]                                % [{2,}uri::T=>int::T]                                    % false",

    }, delimiter = '%')
    public void testMatches(final String recA, final String recB, final boolean matches) {
        AbstractMetatronTest.checkMatches(LOG, recA, recB, matches);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].as(lst::T)                                                % [(0=>a=>1),(1=>b=>2),(2=>c=>3)]",
            "[a=>1,b=>2,c=>3].as(lst::T).>-.isa(rel::T).count()                         % 3",
            "[a=>1,b=>2,c=>3].as(lst::T).>-.>>.isa(rel::T).count()                      % 3",
            "[a=>1,b=>2,c=>3].as(lst::T).>-.>>.rng().isa(int::T).count()                % 3",
            "[a=>1,b=>2,c=>3].as(lst::T).>-.>>.rng().sum()                              % 6",
            // EXPAND, DON'T DRAIN (Marko, 2026-12-18): a rec's fields are worked one at a time by its own expand, each a
            // rec of one arrow, read as a rel is read; as(rel::T) converts one entry, explicitly, and is never needed
            "[a=>1,b=>2,c=>3].split().isa(rec::T).count()                              % 3",
            "[a=>1,b=>2,c=>3].split().rng().sum()                                      % 6",
            "[a=>1,b=>2,c=>3].split().is(dom().eq(b)).rng()                            % 2",
            "[a=>b].as(rel::T)                                                         % (a=>b)",
            "[a=>{b,c}].as(rel::T)                                                     % (a=>{b,c})",
            "[a=>1,b=>2].as(rel::T)                                                    % <ERROR>",
            "[=>].as(rel::T)                                                           % <ERROR>",
            "[a=>1,b=>2,c=>3].as(rec::T)                                                % [a=>1,b=>2,c=>3]",
            "[a=>1,b=>2,c=>3].as(rec::T).as(lst::T)                                     % [(0=>(a=>1)),(1=>(b=>2)),(2=>(c=>3))]",
            "[a=>1,b=>2,c=>3].as(lst::T).as(rec::T)                                     % [0=>(0=>(a=>1)),1=>(1=>(b=>2)),2=>(2=>(c=>3))]",
            "[=>].as(lst::T)                                                            % [,]",
            "[=>].as(rec::T)                                                            % [=>]",
    }, delimiter = '%')
    public void testAs(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3]>>d                                                        % noobj",
            "[a=>1,b=>2,c=>3]>></>                                                      % noobj",
            // The root has no segments, so a # key no longer catches it (it used to answer #=>b)
            "[#=>b]>></>                                                                % noobj",
            "[a=>1,b=>2,c=>3]>>{15}a                                                    % {15}1",
            "{2}[a=>{3}1,b=>2,c=>3]>>{5}a                                               % {30}1",
            "{1,2}[a=>{2,3}1,b=>2,c=>3]>>{4,5}a                                         % {8,30}1",
            "{1,2}[a=>{2,3}1,b=>2,c=>3]>>{{4,5}a,a,a}                                   % {12,42}1",
            // the interval product: a value of {-2,3}, keys 4..5 + 1 + 1 and a rec of {1,2} span -2·7·2 to 3·7·2
            "{1,2}[a=>{-2,3}1,b=>2,c=>3]>>?#{**}<=rec({{4,5}a,a,a})                     % {-28,42}1",
            "[a=>{-3,-2}1,b=>2]>>?#{**}<=rec({2,3}a)                                    % {-9,-4}1",
            "[a=>{-}1,b=>2]>>{-}a                                                       % {+}1",
            "[a=>{-}1,b=>2]>>?#{**}<=rec({?}a)                                          % {-*}1",
            // "{-1,2}[a=>{-2,3}1,b=>2,c=>3]>>?#{**}<=rec{**}({{4,5}a,a,a})               % {12,42}1",
            // "{-1,2}[a=>{-2,3}1,b=>2,c=>3]>>?#{**}<=rec{**}({{4,5}a,a,{-1}a})           % {8,30}1",
            "[a=>1,b=>2,c=>3]>>a                                                        % 1",
            "[a=>1,b=>2,c=>3]>>{a,b}                                                    % {1,2}",
            "[a=>1,b=>2,c=>3]>>{a,b,c}                                                  % {1,2,3}",
            "[a=>1,b=>2,c=>3]>>{a,b,c,d}                                                % {1,2,3}",
            "[a=>1,b=>2,c=>3]>>{a,b,c,a}                                                % {int{2}::1,2,3}",
            "[a=>1,b=>2,c=>3]>>a/                                                       % a=>1",
            "[a=>1,b=>2,c=>3]>>b/                                                       % b=>2",
            "[a=>1,b=>2,c=>3]>>{a/,b/}                                                  % {a=>1,b=>2}",
            "[a=>1,b=>2,c=>3]>>{a/,b/,c/}                                               % {a=>1,b=>2,c=>3}",
            "[a=>1,b=>2,c=>3]>>{a/,b/,c/,d/}                                            % {a=>1,b=>2,c=>3}",
            "[a=>1,b=>2,c=>3]>>{a/,b/,c,d}                                              % {a=>1,b=>2,3}",
            "[a=>1,b=>2,c=>3]>>{a,b/,c}                                                 % {1,b=>2,3}",
            "[a=>1,b=>2,c=>3]>>{a,{23}b/,c}                                             % {1,{23}(b=>2),3}",
            "[a=>1,b=>2,c=>3]>>{a,{23}b/,c}>>                                           % {23}2",
            "{2}[a=>1,b=>2,c=>3]>>{a,{23}b/,c}>>                                        % {46}2",
            "{2}[a=>1,b=>2,c=>3]>>{a,{23}b/,c}                                          % {{2}1,{46}(b=>2),{2}3}",
            "{2}[a=>1,b=>2,c=>3]>>{a,{23}b/,c}                                          % {2}[{1,{23}(b=>2),3}]>-",
            "{2}[a=>1,b=>2,c=>3]>>{a,b,c}.<<                                            % noobj",
            "{2}[a=>1,b=>2,c=>{4}3]>>c                                                  % {8}3",
            // "{2}[a=>1,b=>2,c=>3]>>{a,{23}b/,c}.<<                                       % {25}[a=>1,b=>2,c=>3]", // TODO: review: is this the semantics we want?
            // AN INTERIOR ADDRESS READS AS ITS SUBTREE (Marko, 2026-11-24), as a space reads one: flat, path-keyed and
            // nested recs are one term, so a path key's prefix answers what the nested rec holds there
            "[a/b=>35]>>a                                                               % [b=>35]",
            "[a=>[b=>35]]>>a                                                            % [b=>35]",
            "[a/b=>35,a/c=>7,d=>1]>>a                                                   % [b=>35,c=>7]",
            "[a/b/c=>1]>>(a/b)                                                          % [c=>1]",
            "[a/b/c=>1]>>a                                                              % [b=>[c=>1]]",
            "[a/b/c=>1,a/d=>2]>>a                                                       % [b=>[c=>1],d=>2]",
            "[a/b=>35]>>(a/b)                                                           % 35",
            "[a/b=>35]>>x                                                               % noobj",
            "[a/b=>35]>>(a/+)                                                           % 35",
            "[a=>[b/c=>1]]>>(a/b)                                                       % [c=>1]",
            "[a/b=>[c=>1]]>>(a/b/c)                                                      % 1",
            "[a=>[b=>[c=>1]]]>>(a/b/c)                                                   % 1",
            "[b/#=>x]>>b                                                                 % x",
            // a read is linear: an address reads every key it meets, named, run through or under it, and the reads add
            "[a=>[x=>1],a/b=>[c=>2]]>>(a/b/c)                                            % 2",
            "[a=>[x=>1],a/b=>[c=>2]]>>(a/b)                                              % [c=>2]",
            "[a=>[x=>1],a/b=>[c=>2]]>>a                                                  % [x=>1,b=>[c=>2]]",
            "[a=>[x=>1],a/b=>2]>>a                                                       % [x=>1,b=>2]",
            "[a=>[x=>1],a/b=>[c=>2]]>>(a/b/c/)                                           % a/b/c=>2",
            // a trailing '/' names the relation of the whole read, and a bulked read spreads into its own traversals only
            "[a=>[x=>1],a/b=>2]>>(a/)                                                    % a=>[x=>1,b=>2]",
            "[a=>[b=>[x=>1]],a/b=>[c=>2]]>>(a/b/)                                        % a/b=>[x=>1,c=>2]",
            "[a=>{2}[b=>1],a/c=>3]>>a                                                    % [b=>{2}1,c=>3]",
            // below a key, the rest reads the key's value in the merge's normal form (Marko, 2026-11-25, "keep the sum";
            // Poly.Helper.readsBelow): a bag's recs fused into one, a bulked rec's copies spread into its traversals. Before
            // this rule these rows answered otherwise:
            "[a=>{[b=>[x=>1]],[b=>[y=>2]]}]>>(a/b)                                       % [x=>1,y=>2]",
            "[a=>{[b=>[x=>1]],[b=>[y=>2]]},a/b=>[z=>3]]>>(a/b)                           % [x=>1,y=>2,z=>3]",
            "[a=>{2}[b=>1]]>>(a/b)                                                       % {2}1",
            "[a=>{[b=>[x=>1]],[b=>[x=>1]]}]>>(a/b)                                       % [x=>{2}1]",
            "[a=>{2}[b=>[x=>1]],a/b/z=>3]>>(a/b)                                         % [x=>{2}1,z=>3]",
            "[a=>{2}[b=>1]]>><+/b>                                                       % {2}1",
            "[a=>{[b=>[x=>1]],[b=>[y=>2]]}]>><+/b>                                       % [x=>1,y=>2]",
            "[a=>{[b=>[x=>[p=>1]]],[b=>[x=>[q=>2]]]}]>>(a/+/x)                           % [p=>1,q=>2]",
            "[a=>{[b/#=>1],[b/c=>2]}]>>(a/b/c)                                           % 2",
            "[a=>{[b=>{[x=>1],[y=>2]}],[b=>[z=>3]]}]>>(a/b)                              % [x=>1,y=>2,z=>3]",
            "[a=>{[x=>1],[y=>2]},a/z=>3]>>a                                              % [x=>1,y=>2,z=>3]",
            "[a=>{[b=>[x=>1]],[b=>[y=>2]]}]>>(a/+)                                       % [x=>1,y=>2]",
            // a pattern past the first segment gathers its reads: two keys that match two addresses stay apart
            "[a=>[b=>[c=>[x=>1]]],a/b=>[d=>[y=>2]]]>>(a/b/+)                             % {[x=>1],[y=>2]}",
            // terms that cancel answer the address: the patterns answer only an address no key answers
            "[a=>{-1}[b=>1],a/b=>1]>>(a/b)                                               % noobj",
            // ... and these assert what it keeps: the term's other layouts, a lone key's literal, a wildcard's reads at
            // different addresses kept apart, a bulked lst's + read counting its copies once, and a reference below a
            // key fired from its holder
            "[a/b/x=>1,a/b/y=>2]>>(a/b)                                                  % [x=>1,y=>2]",
            "[a=>{[x=>1],[y=>2]}]>>a                                                     % {[x=>1],[y=>2]}",
            "[a=>[b=>{[x=>1],[y=>2]}]]>>(a/b)                                            % {[x=>1],[y=>2]}",
            "[a=>[b=>[=>],c=>1]]>>(a/b)                                                  % [=>]",
            "[a/b=>{[x=>1],[y=>2]}]>>(a/b)                                               % {[x=>1],[y=>2]}",
            // the terms fold onto an untyped rec, so no typed term types the sum's top, whichever key holds it
            "[a=>[k=>[rank=>2]],a/k=>scout::[name=>'kai']]>>(a/k)                        % [rank=>2,name=>'kai']",
            "[a=>[k=>scout::[name=>'kai']],a/k=>[rank=>2]]>>(a/k)                        % [name=>'kai',rank=>2]",
            "[a=>{[b=>[x=>1]],[b=>[y=>2]]}]>>(a/b/y)                                     % 2",
            "[a=>{[b=>[x=>1],k=>1],[b=>[x=>1],k=>2]},a/b=>[z=>3]]>>(a/b)                 % [x=>{2}1,z=>3]",
            "[a=>{[b=>[x=>1]],[c=>[y=>2]]}]>>(a/+)                                       % {[x=>1],[y=>2]}",
            "[a=>{2}[1,2,3]]>>(a/+)                                                      % {{2}1,{2}2,{2}3}",
            "[a=>{2}[b=>1]]>>a>>b                                                        % {2}1",
            "[y=>[c=>7],a=>{[b=>!*<../../y>],[q=>1]},a/b/d=>2]>>(a/b)                    % [c=>7,d=>2]",
            "[a=>{[[b=>1]],[q=>2]}]>>(a/0).rshift(<..>).<<                                         % noobj",
            "[x=>[b=>[c=>1]],a=>!*<../x>,a/b/c=>2]>>(a/b)                                % [c=>{1,2}]",
            "[x=>[b=>[c=>1]],a=>!*<../x>,a/b/c=>2]>>(a/b/c)                              % {1,2}",
            // OPEN, the costs of reading the normal form, each as the merge holds it: a reference inside a bulked poly
            // reads its target after the spread, where the literal's step traversal is {2}2; a reference in one poly of a bag
            // reads the bag's fused rec, the other polys' keys included, where the step traversal reads its own poly; and a
            // step traversal maps over a bag one obj at a time, where the path read adds the terms
            "[a=>{2}[b=>2,c=>!*<../b>]]>>(a/c)                                           % {4}2",
            "[a=>{2}[b=>2,c=>!*<../b>]].plus([z=>1])>>(a/c)                              % {4}2",
            "[a=>{2}[b=>2,c=>!*<../b>]]>>a>>c                                            % {2}2",
            "[a=>{[b=>2,c=>!*<../b>],[b=>3]}]>>(a/c)                                     % {2,3}",
            "[a=>{[b=>2,c=>!*<../b>],[b=>3]}]>>a>>c                                      % 2",
            "[a=>{[b=>[x=>1]],[b=>[y=>2]]}]>>a>>b                                        % {[x=>1],[y=>2]}",
            // OPEN, as before: an index read into a bulked lst counts no copies (Lst.at), where its + read counts them
            "[a=>{2}[1,2,3]]>>(a/0)                                                      % 1",
            // OPEN, a regression against main (which answers [x=>1,y=>2] here, as (a/b/c) and the space read do): a
            // pattern read through two keys that reach one matched address gathers rather than adds. It is received open
            // (Marko, 2026-11-25): the fix sums the reads at each matched address and gathers across addresses
            "[a=>[b=>[c=>[x=>1]]],a/b=>[c=>[y=>2]]]>>(a/b/+)                             % {[x=>1],[y=>2]}",
            // a value at an interior address with an entry below it: every read keeps every term (Marko, 2026-11-25)
            "[n/m/r=>1,n/m/r/s=>2]>>(n/m)                                                % [r=>{1,[s=>2]}]",
            "[n/m/r=>1,n/m/r/s=>2]>>(n/m/r)                                              % {1,[s=>2]}",
            "[n=>[m=>[r=>1]],n/m/r/s=>2]>>(n/m/r)                                        % {1,[s=>2]}",
            "[n=>[m=>[r=>1]],n/m/r/s=>2]>>(n/m)                                          % [r=>{1,[s=>2]}]",
            "[n=>[m=>[r=>{1,[s=>2]}]]]>>(n/m/r/s)                                        % 2",
            "[a/b/c=>1,a=>[b=>[c=>2]]]>>(a/b/c)                                          % {1,2}",
            "[a=>[b=>[c=>9]],a/b=>[c=>2]]>>(a/b/c)                                       % {9,2}",
            "[a=>5,a/b=>6]>>a                                                            % {5,[b=>6]}",
            // the other layouts of the first rec's term answer alike
            "[a=>[x=>1,b=>[c=>2]]]>>a                                                    % [x=>1,b=>[c=>2]]",
            "[a/x=>1,a/b/c=>2]>>a                                                        % [x=>1,b=>[c=>2]]",
            // a key that names the address overrides a pattern key, which answers only when no key meets the address
            "[a/b=>1,a/+=>2]>>(a/b)                                                      % 1",
            "[a/+=>2]>>(a/b)                                                             % 2",
            "{2}[a/b=>35]>>a                                                            % {2}[b=>35]",
            "{2}[a=>[b=>35]]>>a                                                         % {2}[b=>35]",
            // an address with a location reads hop by hop: //a is an authority with no data, and ://a is the data :, <>
            // and a, another key
            "[//a=>1] >> //a                                                            % 1",
            "[//a=>1] >> <//a>                                                          % 1",
            "[://a=>[val=>1]] >> <://a>                                                 % [val=>1]",
            "[//a=>1,://a=>2] >> //a                                                    % 1",
            "[//a=>1,://a=>2] >> <://a>                                                 % 2",
            "[//a=>1] >> <://a>                                                         % noobj",
            "[//a=>1] >> //b                                                            % noobj",
            "[//a=>1,//b=>2] >> {//a,//b}                                               % {1,2}",
            "{2}[//a=>{3}1] >> {5}//a                                                   % {30}1",
            "[::m::=>1] >> ::m::                                                        % 1",
            // ... a route nested by hop, keyed whole, or keyed by its data is one term, as a path is
            "[//a=>[//b=>[c=>[d=>[e=>6]]]]] >> <//a//b/c/d/e>                           % 6",
            "[//a//b=>[c=>[d=>[e=>6]]]] >> <//a//b/c/d/e>                               % 6",
            "[//a=>[//b=>[c/d/e=>6]]] >> <//a//b/c/d/e>                                 % 6",
            "[//a//b/c/d/e=>6] >> <//a//b/c/d/e>                                        % 6",
            "[//a=>[x=>1]] >> //a/x                                                     % 1",
            "[//a/b=>35] >> //a                                                         % [b=>35]",
            "[//a=>[b=>35]] >> //a                                                      % [b=>35]",
            "[//a=>5,//a/b=>6] >> //a                                                   % {5,[b=>6]}",
            "[//a//b/c=>1] >> //a                                                       % [//b=>[c=>1]]",
            "[//a=>[//b=>[c=>1]]] >> <//a//b/c/>                                        % //a//b/c=>1",
            // ... a pattern is positional, //+ one hop and + one segment, and a key whose hop is a pattern responds
            // only where no hop the address names does
            "[//a//b/c=>1,//b//d/e=>2,//x/z=>3] >> <//+//+/+>                           % {1,2}",
            "[//a//b/c=>1,//b//d/e=>2,//x/z=>3] >> <//+/+>                              % 3",
            "[//a=>1,b=>2] >> <+>                                                       % 2",
            "[//+=>1] >> //a                                                            % 1",
            "[//+/x=>1] >> //a/x                                                        % 1",
            "[//+/x=>1,//a/x=>2] >> //a/x                                               % 2",
            // ... and a key at a location meets only an address at that location: local reads nothing at or below
            // //local, //b/x nothing below //a/x, and a scheme or a machine part is a location of its own. A hop is a
            // host, never a segment or an index: //1 is not 1
            "[local=>a,//local=>[local=>9]] >> local                                    % a",
            "[local=>a,//local/local/x=>b] >> local                                     % a",
            "[//h/a/b=>1] >> a                                                          % noobj",
            "[//a/x/y=>1] >> //b/x                                                      % noobj",
            "[//a/x/y=>1] >> //a/x                                                      % [y=>1]",
            "[ws://h:1/x/y=>1] >> //h:1/x                                               % noobj",
            "[//h::m::/x/y=>1] >> //h/x                                                 % noobj",
            "[1=>a,//1=>b] >> //1                                                       % b",
            "[1=>a,//1=>b] >> 1                                                         % a",
            "[//1=>[x,y]] >> <//1/1>                                                    % y",
            "[//1=>[x=>1]] >> <//1:::x>                                                 % 1",
            // ... even through a host pattern, and a + step, one segment of data, matches no key with a location
            "[//#=>1] >> a                                                              % noobj",
            "[//+/x=>1] >> </x>                                                         % noobj",
            "[//a=>1,b=>2] >> <+/>                                                      % b=>2",
            // ... where # matches every key, /# every key of data and //# every key with a location, whatever follows
            // its host, each read as written (Marko, 2026-12-22)
            "[x=>[//a=>1,b=>2]] >> <x/#>                                                % {1,2}",
            "[a=>1,b/c=>2,//d=>3,//e/f=>4,//g//h/i=>5] >> #                             % {1,2,3,4,5}",
            "[a=>1,b/c=>2,//d=>3,//e/f=>4,//g//h/i=>5] >> </#>                          % {1,2}",
            "[a=>1,b/c=>2,//d=>3,//e/f=>4,//g//h/i=>5] >> <//#>                         % {3,4,5}",
            "[a=>1,//b=>2] >> <#/>                                                      % {a=>1,//b=>2}",
            "[a=>1,//b=>2] >> </#/>                                                     % a=>1",
            // ... a key whose rest past the hop is a pattern responds only where nothing else does, as below a path
            "[//b/#=>x] >> //b                                                          % x",
            "[//a=>5,//a/+=>6] >> //a                                                   % 5",
            // ... the hop the address names responds first, and a host without a port only where no such hop does
            "[//h=>1,//h:1=>2] >> //h:1                                                 % 2",
            "[//h=>1] >> //h:1                                                          % 1",
            // ... and a reference below a key with a location reads the rec under its hop, as the nested form does
            "[//a/b=>!*<../c>,//a/c=>5] >> //a/b                                        % 5",
    }, delimiter = '%')
    public void testAt(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // Step traversal vs path traversal vs hybrid — all equivalent
            "[a=>[b=>[c=>[d=>e]]]]>>a>>b>>c>>d                                        % e",
            "[a=>[b=>[c=>[d=>e]]]]>>a/b/c/d                                           % e",
            "[a=>[b=>[c=>[d=>e]]]]>>a/b>>c>>d                                         % e",
            "[a=>[b=>[c=>[d=>e]]]]>>a>>b/c/d                                          % e",
            "[a=>[b=>[c=>[d=>e]]]]>>a/b/c>>d                                          % e",
            // Deep nesting
            "[a=>[b=>[c=>[d=>[e=>[f=>\"found!\"]]]]]]>>a/b/c/d/e/f                      % \"found!\"",
            "[a=>[b=>[c=>[d=>[e=>[f=>\"found!\"]]]]]]>>a>>b>>c>>d>>e>>f                 % \"found!\"",
            "[a=>[b=>[c=>[d=>[e=>[f=>\"found!\"]]]]]]>>a/b/c>>d/e>>f                    % \"found!\"",
            // Missing mid-path
            "[a=>[b=>[c=>d]]]>>a/b/x                                                    % noobj",
            "[a=>[b=>[c=>d]]]>>a/x/c                                                    % noobj",
            // Leaf is not a poly — can't traversal further
            "[a=>[b=>42]]>>a/b/c                                                        % noobj",
            // Mixed poly types — traversal through lst in the middle
            "[a=>[b=>[1,2,[3,4,[5,6,7]]]]]>>a/b/2/2/0                                  % 5",
            "[a=>[b=>[1,2,[3,4,[5,6,7]]]]]>>a/b>>2>>2>>0                               % 5",
            // Inter-nesting: path segments traverse into nested poly values
            "[x=>[y=>[z=>value]]]>>x/y/z                                                 % value",
            "[x=>[y=>[z=>value]]]>>x>>y>>z                                               % value",
            // Sibling branches — same depth, different leaves
            "[left=>[a=>[b=>1]],right=>[a=>[b=>2]]]>>left/a/b                           % 1",
            "[left=>[a=>[b=>1]],right=>[a=>[b=>2]]]>>right/a/b                          % 2",
            // Path traversals through a value that is itself a rec from a key lookup
            "[outer=>[inner=>[a=>[b=>42]]]]>>outer/inner/a/b                            % 42",
            "[outer=>[inner=>[a=>[b=>42]]]]>>outer>>inner>>a>>b                         % 42",
    }, delimiter = '%')
    public void testPathTraversing(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>[knows=>[b=>[knows=>c]]]]>><a/+/b/knows>                                            % c",
            "(a=>(knows=>(b=>(knows=>c))))>><a/+/b/knows>                                            % c",
            "[a=>[knows=>[b=>[knows=>c]]]]>><a/+/b>                                                  % [knows=>c]",
            "(a=>(knows=>(b=>(knows=>c))))>><a/+/b>                                                  % knows=>c",
            "[a=>[knows=>[b=>[knows=>c]]]]>><a/+>                                                    % [b=>[knows=>c]]",
            "(a=>(knows=>(b=>(knows=>c))))>><a/+>                                                    % b=>knows=>c",
            "[a=>[knows=>[b=>[knows=>c]]]]>><a>                                                      % [knows=>[b=>[knows=>c]]]",
            "(a=>(knows=>(b=>(knows=>c))))>><a>                                                      % knows=>b=>knows=>c",


    }, delimiter = '%')
    public void testRecRelBehaviors(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[noobj=>noobj]                                                                          % [=>]",
            "[7=>noobj]                                                                              % [=>]",
            "[noobj=>7]                                                                              % [=>]",
            "[a=>1,a=>1,b=>2,a=>1,b=>2]                                                              % [a=>int{3}::1,b=>int{2}::2]",
            "[a=>1,a=>1,b=>2,a=>1,b=>2,b=>3]                                                         % [a=>int{3}::1,b=>{int{2}::2,3}]",
            "[a=>1,a=>1,b=>[1=>2],a=>1,b=>[1=>2],b=>[2=>3]]                                          % [a=>int{3}::1,b=>{rec{2}::[1=>2],[2=>3]}]",
            "[a=>1,a=>1,b=>[1=>2],a=>1,b=>[1=>2],b=>[2=>3]]                                          % [a=>int{3}::1,b=>{rec{2}::[1=>2],[2=>3]}]",
            "[a=>1,a=>1,b=>[1=>2],a=>1,b=>[1=>2],b=>[2=>3],b=>[1=>'a']]                              % [a=>int{3}::1,b=>{rec{2}::[1=>2],[2=>3],[1=>'a']}]",
            "[a=>int{3}::1,b=>[1=>2],b=>[1=>2],b=>[2=>3],b=>[1=>'a']]                                % [a=>int{3}::1,b=>{rec{2}::[1=>2],[2=>3],[1=>'a']}]",
            //"[a=>int{3}::1,b=>[1=>[2=>'a']],b=>[1=>[2=>'b']],b=>[1=>[2=>'c']],b=>[1=>[7=>7]]]        % [a=>int{3}::1,b=>[1=>[2=>{'a','b','c'},7=>7]]]",
            //"[a=>int{3}::1,b=>[1=>[2=>'b']],b=>[1=>[2=>'c']],b=>[1=>[7=>7]],b=>[1=>[7=>int{-1}::7]]] % [a=>int{3}::1,b=>[1=>[2=>{'b','c'}]]]",
            "[a=>is(gt(0)),a=>is(gt(2)),b=>3]                                                        % [a=>branch(is(gt(0)),is(gt(2))),b=>3]",
            "2-<[a=>is(gt(0)),a=>is(gt(2)),b=>3]                                                     % [a=>2,b=>3]",
            "[a=>2,b=>5]==[a=>is(gt(0)),a=>is(gt(2)),b=>3]                                           % [a=>2,b=>3]",
            "2-<[a=>is(gt(0)),b=>3]                                                                  % [a=>2,b=>3]",
            "2-<[a=>is{2}(gt(0)),b=>3]                                                               % [a=>int{2}::2,b=>3]",
            "[a=>is{2}(gt(0)),a=>noobj]                                                              % [a=>is{2}(gt(0))]",
            "[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj]                                              % [a=>is{5}(gt(0))]",
            "2-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj]                                           % [a=>int{5}::2]",
            "2-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj].rng()                                     % int{5}::2",
            "{2,0}.-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj].rng()                                % int{5}::2",
            "{2,5}.-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj].rng()                                % {int{5}::5, int{5}::2}",
            "{2,5,0,0}-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj].rng()                             % {int{5}::5, int{5}::2}",
            //  "{2,5}.barrier([a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj]))                          % [a=>{int{5}::5, int{5}::2}]",
            // "{2,5,5,5,0}-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj])                             % [a=>{int{15}::5, int{5}::2}]",
            //  "{2,2,5,-1}-<[a=>is{3}(gt(0)),a=>is{2}(gt(0)),a=>noobj])                             % [a=>{int{5}::5, int{10}::2}]",
            "2-<[a=>is(gt(0)),a=>is(gt(0)),b=>3]                                                     % [a=>int{2}::2,b=>3]",
            "2-<[a=>is(gt(0)),a=>is{-1}(gt(0)),b=>3]                                                 % [b=>3]",
            "2-<[a=>is(gt(0)),a=>is(gt(1)),b=>3]                                                     % [a=>int{2}::2,b=>3]",
            "[1,2,3]-<[>-.is(gt(2)) => >-.is(gt(1)), >-.is(gt(1)) => >-._]                           % [3=>{2,3},{2,3}=>{1,2,3}]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>_]                                                     % [a=>3,b=>2]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>plus(10)]                                         % [a=>3,b=>12]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>plus(10)]==[a=>_,b=>sum()]                        % [a=>3,b=>12]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>plus(10)]==[a=>_,b=>(-<{count(),sum()})]          % [a=>3,b=>{1,12}]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>plus(10)]==[a=>_,b=>-<[count(),sum()]]            % [a=>3,b=>[1,12]]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>plus(10)]==[a=>_,b=>-<[count(),sum()]>-]          % [a=>3,b=>{1,12}]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>plus(10)]==[a=>_,b=>-<[count(),sum()]>-.count()]  % [a=>3,b=>2]",
            //"[a=>1,b=>2,c=>3]==[a=>plus(2),map(b)=>plus(10)]==[a=>_,b=>(-<[count(),sum()]>-.sum().sum())]    % [a=>3,b=>39]",
            "[a=>1,b=>2,c=>3]==[a=>plus(2),b=>+10]==[a=>_,b=>-<[count(),sum()]>-.sum?int<=int{*}().sum()]     % [a=>3,b=>13]",
            // a select reads each key of the lhs back, a key with a location as any other, and local and //local each
            // keep their own value
            "[//local=>{b,d}]==[_=>_]                                                                % [//local=>{b,d}]",
            "[local=>a,//local=>b]==[_=>_]                                                           % [local=>a,//local=>b]",
            // ... and a row's code takes //local's value as it takes local's (>- collects a uri stream into one uri, the
            // sum of its members)
            "[//local=>{b,d}]==[_=> >-.-<[|plus(1)=>_]]                                              % [//local=>[plus(1)=><{b,d}>]]",
            "[local=>{b,d}]==[_=> >-.-<[|plus(1)=>_]]                                                % [local=>[plus(1)=><{b,d}>]]",
            "[local=>a,//local=>[local=>9]]==[_=>_]                                                  % [local=>a,//local=>[local=>9]]",
            "[local=>a,//local/local/x=>b]==[_=>_]                                                   % [local=>a,//local/local/x=>b]",
            "[local=>a,//local=>b] == {//local,local}                                                % {b,a}",
            "[1,2,3]-<[>-.?>2=>>-.?>1>-?<=int{*}[,],>-.?>1=>_/id()\\_]                          % [3=>[2,3],{2,3}=>[1,2,3]]",
    }, delimiter = '%')
    public void testCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE WALK JOIN (Marko, 2026-11-24): rec::T's product joins each traversal of the lhs to each traversal of the argument where
     * the first ends at an object the second's key meets, KEEPING the middle in the rec's own carrier, so a traversal is
     * nested recs of one key each (Marko, 2026-12-19: "nested rec::T throughout"), never a rel. A range is a value and
     * is never run, code included; only a key acts. A rec range is a traversal through each of its keys. The
     * identity arrow {@code [_=>_]} is the unity, term by term, and the empty rec is the zero. The ring laws themselves
     * are verified by the {@code AlgebraTester} this test registers rec with (algebra()). Each row: the product % its traversals.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // the join keeps the middle, and builds nothing where an end meets no key
            "[a=>b] * [b=>c]                                            % [a=>[b=>c]]",
            "[a=>b] * [x=>c]                                            % [=>]",
            // an end with a location meets the key equal to it, as any end does
            "[//0=>//1] * [//1=>//2]                                    % [//0=>[//1=>//2]]",
            "[//0=>//1] * [//2=>//3]                                    % [=>]",
            "[a=>b,c=>d] * [b=>e,d=>f]                                  % [a=>[b=>e],c=>[d=>f]]",
            "[b=>c] * [a=>b]                                            % [=>]",
            // a traversal extends at its end, its innermost range, so both bracketings build the same traversal
            "[a=>b].mult([b=>c]).mult([c=>d])                           % [a=>[b=>[c=>d]]]",
            "[a=>b].mult([b=>c].mult([c=>d]))                           % [a=>[b=>[c=>d]]]",
            "[a=>(b=>c)] * [c=>d]                                       % [a=>[b=>[c=>d]]]",
            // a key reached by two traversals keeps both, where the contracted product would count them, and a range of
            // several objects joins each; traversals through one vertex are one rec below it, the trie the merge keeps
            "[a=>b,a=>d] * [b=>c,d=>c]                                  % [a=>[b=>c,d=>c]]",
            // ... and a sum of keys is a sum of arrows, (b+c)=>d = b=>d + c=>d, so a traversal meets it through its term, and a
            // sum in the middle on both sides keeps both traversals: the bundle a=>{b,c}=>d (Marko, 2026-12-18)
            "[a=>b] * [{b,c}=>d]                                        % [a=>[b=>d]]",
            "[a=>{b,c}] * [{b,c}=>d]                                    % [a=>[b=>d,c=>d]]",
            "[a=>b] * [x=>c,{b,c}=>d]                                   % [a=>[b=>d]]",
            // partial keys: only the terms that meet a key join, on either side (Marko, 2026-12-18)
            "[a=>{b,c}] * [b=>d]                                        % [a=>[b=>d]]",
            "[a=>b] * [b=>{c,d}]                                        % [a=>[b=>{c,d}]]",
            "[marko=>{vadas,josh}] * [vadas=>lop,josh=>{ripple,lop}]    % [marko=>[vadas=>lop,josh=>{ripple,lop}]]",
            // a code key acts by existence: it meets an end it answers, once however many objects it answers, and the
            // traversal keeps the end, not the key
            "[a=>5] * [?>1=>x]                                          % [a=>[5=>x]]",
            "[a=>0] * [?>1=>x]                                          % [=>]",
            "[a=>5] * [plus(1)=>x]                                      % [a=>[5=>x]]",
            "[a=>'x'] * [plus(1)=>y]                                    % [=>]",
            "[a=>5] * [-<[plus(1),plus(2)]=>x]                          % [a=>[5=>x]]",
            // a uri key meets the ends its pattern matches
            "[a=>b/c] * [b/+=>x]                                        % [a=>[b/c=>x]]",
            // a traversal reads the argument at its end by address, so flat, path-keyed and nested arguments join alike
            "[x=>a] * [a/b=>1]                                          % [x=>[a=>[b=>1]]]",
            "[x=>a] * [a=>[b=>1]]                                       % [x=>[a=>[b=>1]]]",
            "[x=>a/b] * [a=>[b=>1]]                                     % [x=>[a/b=>1]]",
            "[x=>a/b] * [a/b=>1]                                        % [x=>[a/b=>1]]",
            "[x=>a] * [a/b=>1,a/c=>2]                                   % [x=>[a=>[b=>1,c=>2]]]",
            "[x=>b] * [a/b=>35]                                         % [=>]",
            // an absolute path names one place, so it meets only a key it bimatches, on either side, and no address
            // runs through it or under it (Marko, 2026-12-15)
            "[y=></m/inst/plus>] * [</m/inst/plus>=>x]                  % [y=>[</m/inst/plus>=>x]]",
            "[y=></m/inst/plus>] * [</m/inst/+>=>x]                     % [y=>[</m/inst/plus>=>x]]",
            "[y=></m/inst>] * [</m/inst/plus>=>x]                       % [=>]",
            "[y=></m/inst/plus>] * [</m/inst>=>[plus=>x]]               % [=>]",
            "[y=></m/inst/plus>] * [m=>[inst=>[plus=>x]]]               % [=>]",
            "[y=>m] * [</m/inst>=>x]                                    % [=>]",
            "[y=>m/inst] * [</m/inst/plus>=>x]                          % [=>]",
            "[y=><uri:c>] * [</m/inst/uri:c>=>x]                        % [=>]",
            // an end that is no plain path meets an absolute key where the two bimatch, its dot segments folded (a
            // query is no part of a match), while the empty path, no address, reads nothing
            "[y=></m/./x>] * [</m/x>=>z]                                % [y=>[</m/./x>=>z]]",
            "[y=></m/x?a=1>] * [</m/x>=>z]                              % [y=>[</m/x?a=1>=>z]]",
            "[y=><>] * [<#>=>x]                                         % [=>]",
            // each term of the argument is read alone, so terms that overlap each join (the product stays bilinear)
            "[x=>a] * [a/b=>1,a=>[c=>2]]                                % [x=>[a=>[b=>1,c=>2]]]",
            "[x=>b/c] * [b/c=>1,b/+=>2]                                 % [x=>[b/c=>{1,2}]]",
            // a key the address runs through is descended, and a pattern key matches as a pattern
            "[x=>a/b/c] * [a/b=>[c=>1]]                                 % [x=>[a/b/c=>1]]",
            "[y=>b] * [b/#=>x]                                          % [y=>[b=>x]]",
            "[y=>b] * [b/+=>x]                                          % [=>]",
            "[x=>b] * [a=>[b=>35]]                                      % [=>]",
            // a type key is a predicate, and acts as a code key does
            "[a=>5] * [int::T=>x]                                       % [a=>[5=>x]]",
            "[a=>'x'] * [int::T=>x]                                     % [=>]",
            // a range is a value, code included, so it is never run; a code end meets the identity key and no value key
            "[a=>5] * [_=>plus(1)]                                      % [a=>[5=>plus(1)]]",
            "[a=>'x',b=>2] * [_=>plus(1)]                               % [a=>['x'=>plus(1)],b=>[2=>plus(1)]]",
            "[a=>5] * [_=>{3}plus(1)]                                   % [a=>[5=>{3}plus(1)]]",
            "[a=>plus(1)] * [_=>x]                                      % [a=>[plus(1)=>x]]",
            "[a=>plus(1)] * [6=>x]                                      % [=>]",
            "[a=>plus(1)] * [count()=>x]                                % [a=>[plus(1)=>x]]",
            "[a=>plus(1)] * [neg()=>x]                                  % [=>]",
            "[a=>5].mult([_=>plus(1)]).mult([6=>x])                     % [=>]",
            "[a=>5].mult([_=>plus(1)].mult([6=>x]))                     % [=>]",
            "[a=>5].mult([_=>plus(1)]).mult([_=>x])                     % [a=>[5=>[plus(1)=>x]]]",
            "[a=>5].mult([_=>plus(1)].mult([_=>x]))                     % [a=>[5=>[plus(1)=>x]]]",
            // a rec range is a traversal through each of its keys, on either side of the join
            "[a=>[b=>1]] * [1=>x]                                       % [a=>[b=>[1=>x]]]",
            "[a=>[b=>1],a=>[c=>2]] * [1=>x]                             % [a=>[b=>[1=>x]]]",
            "[a=>[b=>5]] * [?>1=>x]                                     % [a=>[b=>[5=>x]]]",
            "[a=>b] * [b=>[c=>1,d=>2]]                                  % [a=>[b=>[c=>1,d=>2]]]",
            "[a=>b].mult([b=>[c=>1]]).plus([a=>b].mult([b=>[d=>2]]))    % [a=>[b=>[c=>1,d=>2]]]",
            // points multiply onto the traversal's outermost range: the argument's coefficient is its copies', and the
            // lhs's is the stream's, so it stays on the product
            "[a=>{2}b] * [b=>{3}c]                                      % [a=>[b=>{6}c]]",
            "[a=>[b=>{2}1]] * [1=>{3}x]                                 % [a=>[b=>[1=>{6}x]]]",
            "[a=>1] * {2}[1=>c]                                         % [a=>[1=>{2}c]]",
            "[a=>b] * {2}[b=>c]                                         % [a=>[b=>{2}c]]",
            "{2}[a=>b] * [b=>c]                                         % {2}[a=>[b=>c]]",
            "[a=>{2}b].mult([b=>{3}c]).plus([a=>{2}b].mult([b=>{3}c]).neg())  % [=>]",
            // a counted key is a sum of one term, its point carried onto the range as each term's is, so a point counts
            // wherever it is written, as rel's composition counts it, (a=>b)·({2}b=>c)·(c=>d) = {2}(a=>d) (Marko,
            // 2026-12-18: [a=>b]·[{2}b=>c]·[c=>d] answered [a=>b=>c=>d])
            "[a=>b] * [{2}b=>c]                                         % [a=>[b=>{2}c]]",
            "[a=>b].mult([{2}b=>c]).mult([c=>d])                        % [a=>[b=>[c=>{2}d]]]",
            "[a=>{2}b].mult([b=>c]).mult([c=>d])                        % [a=>[b=>[c=>{2}d]]]",
            "[a=>b].mult([b=>c]).mult([{2}c=>d])                        % [a=>[b=>[c=>{2}d]]]",
            "{2}[a=>b].mult({2}[b=>c]).mult([c=>d])                     % {2}[a=>[b=>[c=>{2}d]]]",
            // and a polynomial's coefficient is each monomial's, {c}[x=>y,w=>z] = [{c}x=>y,{c}w=>z] (Marko, 2026-12-18)
            "[a=>{4}(b=>(c=>d))].eq({2}[a=>{2}(b=>(c=>d))])             % true",
            "[a=>{2}b,c=>{2}d].eq({2}[a=>b,c=>d])                       % true",
            "[a=>{2}b,c=>d].eq({2}[a=>b,c=>d])                          % false",
            // a normal form is a structure to compare, no value to check, so a type that asks eq of its own instances checks
            // each once: checked, eq's normal form asked eq again until the stack ran out (mtrx:mtrx, 2026-12-18)
            "sq -> rec::T[branch(is(eq([=>])),?[uri::T=>int::T])]@sq;sq::[a=>1]>>a       % 1",
            // a bulked rec's coefficient is its monomials' (Marko, 2026-12-18), so the product of a sum is the sum of
            // the summands' products
            "[a=>b].mult({2}[b=>c].plus([b=>d]))                        % [a=>[b=>{{2}c,d}]]",
            "[a=>{2}(b=>c)] + [a=>(b=>d)]                               % [a=>(b=>{{2}c,d})]",
            // a span is the object's, never the traversal's (Marko, 2026-11-24, the free algebra). A uri's is its power, one
            // object: b⁵ is not b, so only an equal key or a matching pattern meets it. An int's stays on it, so 5{3} is
            // not 5. A point is the traversal's multiplicity
            "[a=><b>{5}] * [b=>3]                                       % [=>]",
            "[a=><b>{5}] * [b/b/b/b/b=>3]                               % [a=>[b/b/b/b/b=>3]]",
            "[a=><b>{5}] * [b/#=>3]                                     % [a=>[b/b/b/b/b=>3]]",
            "[a=>5{3}] * [5=>x]                                         % [=>]",
            "[a=>5{3}] * [5{3}=>x]                                      % [a=>[5{3}=>x]]",
            "[a=>{3}5] * [5=>x]                                         % [a=>[5=>{3}x]]",
            // the identity arrow is the unity, term by term and on either side; a span is the object's, so {2}_ is
            // the identity still; the empty rec is the zero
            "[a=>b] * [_=>_]                                            % [a=>b]",
            "[_=>_] * [a=>b]                                            % [a=>b]",
            "[a=>b].mult([a=>b].one())                                  % [a=>b]",
            "[a=>b].one()                                               % [_=>_]",
            // the zero and the unity are elements of rec::T, and a sum of no rec is the zero
            "[a=>b].zero().isa(rec::T)                                  % [=>]",
            "[a=>b].one().isa(rec::T)                                   % [_=>_]",
            "[a=>b] - [a=>b]                                            % [=>]",
            "[a=>b].neg().neg()                                         % [a=>b]",
            // the converse, the span -1 as an instruction, so a rec a read returns has one too (Marko, 2026-11-28)
            "[a=>{b,c}].conv()                                      % [b=>a,c=>a]",
            "[a=>{b,c}].conv().conv()                           % [a=>{b,c}]",
            "[a=>{b,c},b=>c].conv()                                 % [b=>a,c=>{a,b}]",
            "[plus=></m/inst/plus>].conv()                          % [</m/inst/plus>=>plus]",
            "[//a=>b].conv()                                         % [b=>//a]",
            "[a=>//b].conv()                                         % [//b=>a]",
            "[//6=>7].conv()                                         % [7=>//6]",
            "[7=>//6].conv()                                         % [//6=>7]",
            "[e=>[//f=>g]].conv()                                    % [g=>[//f=>e]]",
            "[e=>[f=>g]].conv()                                      % [g=>[f=>e]]",
            "[//6=>//7,//7=>//8].conv()                              % [//7=>//6,//8=>//7]",
            "[//6=>{//7,//7}].conv()                                 % [//7=>{2}//6]",
            "[//6=>{//7,//7}].conv().conv()                          % [//6=>{2}//7]",
            "[a=><//h:8777>].conv()                                  % [<//h:8777>=>a]",
            "[a=>b/c].conv()                                        % <ERROR>",
            "[a=>[b=>1]] * [_=>_]                                       % [a=>[b=>1]]",
            "[a=>b] * [_=>_,_=>c]                                       % [a=>{b,[b=>c]}]",
            "[_=>_,_=>c] * [b=>d]                                       % [b=>d]",
            "[a=>b] * [_=>{2}_]                                         % [a=>b]",
            "[a=>b] * [=>]                                              % [=>]",
            "[=>] * [a=>b]                                              % [=>]",
            // A BAG OF BLOCKS IS THEIR SUM (Marko, 2026-11-28): a matrix sharded by rows reads as the bag of its row
            // blocks, so the join distributes over the bag as over the blocks' merge, A·{B0,B1} = A·(B0 + B1), and the
            // row blocks of A·A sum to the product of the whole (the graph traversal rings article's g)
            "[a=>b].mult({[b=>c],[b=>d]})                               % [a=>[b=>{c,d}]]",
            "[a=>b].mult({[b=>c],[d=>e]})                               % [a=>[b=>c]]",
            "[a=>b].mult({[b=>c]})                                      % [a=>[b=>c]]",
            "{[a=>b],[c=>d]}.mult({[b=>x],[d=>y]})                      % {[a=>[b=>x]],[c=>[d=>y]]}",
            "{[marko=>{lop,josh,vadas}],[josh=>{lop,ripple},peter=>lop]}.mult({[marko=>{lop,josh,vadas}],[josh=>{lop,ripple},peter=>lop]}).sum?rec<=rec{*}()  % [marko=>[josh=>{lop,ripple}]]",
    })
    public void testTheTraversalJoin(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[a=>[b=>c]].rot(1)                               % [c=>[a=>b]]",
            "[a=>[b=>c]].rot(-1)                              % [b=>[c=>a]]",
            "[a=>[b=>{c,d}],1=>2].rot(4)                      % [c=>[a=>b],d=>[a=>b],1=>2]",
            "[a=>[b=>{2}c]].rot(1)                            % [c=>[a=>{2}b]]",
            "[{a,b}=>c].rot(1)                                % [c=>{a,b}]",
            "[//1=>//2,//2=>//3].rot(1)                       % [//1=>//2,//2=>//3].conv()",
            "[a=>[b=>c]].rot(1).conv()                        % [a=>[b=>c]].conv().rot(-1)",
            "[a=>plus(1)].rot(1).rot(-1)                      % [a=>plus(1)]",
            "[a=>int::T].rot(1)                               % [int::T=>a]",
            "[a=>b].rot({2}1)                                 % <ERROR>",
            "[_=>_].rot(-1)                                   % [_=>_]",
            "[=>].rot(1)                                      % [=>]",
            "[a=>b].shuffle([x=>y])                           % [a=>[b=>[x=>y],x=>[b=>y,y=>b]],x=>[a=>[b=>y,y=>b],y=>[a=>b]]]",
            "[a=>b].shuffle([a=>b]).neq([a=>b])               % true",
            "[a=>a].shuffle([a=>a])                           % [a=>[a=>[a=>{6}a]]]",
            "[a=>{2}a].shuffle([a=>{-3}a])                    % [a=>[a=>[a=>{-36}a]]]",
            "[a=>b].shuffle([=>])                             % [=>]",
            "[_=>_].shuffle([a=>b])                           % [a=>b]",
            "[a=>b].shuffle([_=>_])                           % [a=>b]",
            "[_=>_,a=>a].shuffle([a=>a])                      % [a=>{a,[a=>[a=>{6}a]]}]",
            "[a=>b].shuffle([x=>y]).conv()                    % [b=>a].shuffle([y=>x])",
            "[a=>throw('ran')].rot(1).rot(1)                   % [a=>throw('ran')]",
            "[a=>throw('ran')].shuffle([x=>y]).rot(4)          % [x=>y].shuffle([a=>throw('ran')])",
            "[a=>a].shuffle({3}[a=>a])                        % [a=>[a=>[a=>{18}a]]]",
            "[a=>a].shuffle([a=>a]).plus([a=>a].shuffle([a=>{-1}a])) % [=>]",
            "[a=>{2}plus(1)].rot(1).rot(-1)                   % [a=>{2}plus(1)]",
            "[a=>{2}plus(1)].shuffle([_=>_])                  % [a=>{2}plus(1)]",
            "[_=>_].shuffle({[b=>b],[c=>c]})                  % [b=>b,c=>c]",
            "[a=>a].shuffle({[b=>b],[c=>c]})                  % [a=>a].shuffle([b=>b,c=>c])",
            "[{_,b}=>_].shuffle([a=>a])                       % [_=>_,b=>_].shuffle([a=>a])",
            "[a=>a].shuffle([b=>b]).shuffle([c=>c])           % [a=>a].shuffle([b=>b].shuffle([c=>c]))",
            "[a=>{2}b].rot(-3).rot(3)                         % [a=>{2}b]",
            "[a=>plus(1)].shuffle([_=>_])                     % [a=>plus(1)]",
            "[//1=>//2].shuffle([1=>2])                       % [1=>2].shuffle([//1=>//2])",
            "*rec?decq.>>theory/monoid_action_a.verify(carrier=>[rec::T,int::T],sample=>[[[a=>[b=>c]],[1=>2]],[0,1,-2]]) % true",
            "*rec?decq.>>theory/shuffle_ring.verify(carrier=>[rec::T],sample=>[[[a=>b],[x=>y]]]) % true",
            "*rec?decq.>>theory/shuffle_commutative_monoid.verify(carrier=>[rec::T],sample=>[[[a=>b],[x=>y]]]) % true",
    })
    public void testRotationAndShuffle(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource({"[[a=>b]=>c].rot(1)", "[(a=>b)=>c].rot(1)"})
    public void testRotationRefusesToExtendAPath(final String code) {
        checkCodeRefusal(LOG, code, "rotation would expand a rec or rel key into a path");
    }

    @Test
    public void testRotationAndShuffleKeepStoredInstructions() {
        final Obj code = ObjmtronSerializer.parse("{2}throw('ran')");
        final Rec input = rec(uri("a"), code);
        checkEquality(LOG, rec(code, uri("a")), Machine.parse("rot(1)").apply(input), true);
        final Rec shuffled = Machine.parse("shuffle([x=>y])").apply(input).asRec();
        checkEquality(LOG, uri("y"), shuffled.atDirect(uri("a")).asRec().atDirect(code).asRec().atDirect(uri("x")), true);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[a=>[b=>c]].deriv([a=>b])                           % [b=>c]",
            "[a=>[b=>{c,d},e=>f]].deriv([a=>b])                  % [b=>{c,d}]",
            "[a=>[b=>[c=>d]]].deriv([a=>[b=>c]])                 % [c=>d]",
            "[a=>b].deriv([a=>b])                                % [_=>_]",
            "[a=>b].deriv([x=>b])                                % [=>]",
            "[a=>b].deriv([a=>[b=>c]])                           % [=>]",
            "[a=>b].deriv([=>])                                  % [=>]",
            "[=>].deriv([a=>b])                                  % [=>]",
            "[_=>_].deriv([_=>_])                                % [_=>_]",
            "[a=>b].deriv([_=>_])                                % [a=>b]",
            "[a=>{b,[b=>c]}].deriv([a=>b])                       % [_=>_,b=>c]",
            "[a=>[b=>c],x=>[b=>d]].deriv([a=>b,x=>b])            % [b=>{c,d}]",
            "[a=>[b=>c],x=>[b=>c]].deriv({[a=>b],[x=>b]})        % [b=>{2}c]",
            "[a=>[b=>{2}c]].deriv([a=>{-3}b])                    % [b=>{-6}c]",
            "[a=>[b=>c],x=>[b=>c]].deriv([a=>b,x=>{-1}b])        % [=>]",
            "[//1=>[//2=>//3]].deriv([//1=>//2])                 % [//2=>//3]",
            "[a=>[b=>c]].deriv([a=><+>])                         % [=>]",
            "[a=>[b=>c]].deriv([a=>throw('ran')])                % [=>]",
            "[a=>[b=>throw('ran')]].deriv([a=>b])                % [b=>throw('ran')]",
            "[a=>[b=>[c=>d]]].deriv([[a=>b],[b=>c]])             % [c=>d]",
            "[a=>[b=>c]].deriv([[a=>b],[b=>c]])                  % [_=>_]",
            "[a=>[b=>c]].deriv([[b=>c],[a=>b]])                  % [=>]",
            "[a=>b].deriv([[a=>b],[b=>c]])                       % [=>]",
            "[a=>(b=>c)].deriv([,])>>a                           % (b=>c)",
            "[a=>[=>]].deriv([,])>>a                             % [=>]",
            "[a=>b].deriv({3}[,])                                % [a=>{3}b]",
            "[a=>[b=>[c=>d]]].deriv([[a=>b]].mult([[b=>c]]))    % [c=>d]",
            "[[a=>b]=>[c=>d]].deriv([[a=>b]=>c])                % [c=>d]",
            "[[a=>b]=>[c=>d]].deriv([a=>c])                      % [=>]",
            "[c=>{[a=>b],[x=>y]}].deriv({[c=>a],[c=>x]})         % [a=>b,x=>y]",
            "[c=>a].mult([a=>b]).deriv([c=>a])                   % [a=>b]",
            "[a=>[b=>c]].deriv([a=>int::T])                      % [=>]",
            "[a=>[1=>c]].deriv([a=>int::T])                      % [=>]",
            "[c=>[a=>b]].deriv([c=>a])                           % [a=>b]",
            "[a=>[b=>c]].deriv([,])                              % [a=>[b=>c]]",
            "[a=>[b=>[c=>d]]].deriv([[a=>{2}b],[b=>{3}c]])       % [c=>{6}d]",
            "*rec?decq.>>theory/monoid_action_b.verify(carrier=>[rec::T,lst::T],sample=>[[[a=>[b=>[c=>d]]],[a=>[b=>c]]],[[[a=>b]],[[b=>c]]]]) % true",
    })
    public void testRecDerivative(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    public void testRecDerivativeAction() {
        final fURI address = TheoryHelper.roleAddress(TheoryHelper.instance(REC_TYPE, MONOID_ACTION_FORM_B), ACTION);
        assertEquals(List.of(REC_PREFIX_STEPS_TID), address.args());
        final AlgebraTool.Report report = AlgebraTool.analyzeTypeInst(REC_TYPE, instB(address, lst()), List.of(Law.action));
        assertEquals(1, report.holds().lstValue().size(), () -> report.toRec().toString());
        final Rec verdict = report.holds().lstValue().getFirst().asRec();
        assertTrue(verdict.atDirect(uri(LHS)).strValue().contains(".deriv("), () -> verdict.toString());
    }

    @Test
    public void testTopologyConverse() {
        final Machine child = Machine.current().push();
        try {
            InstSet.importInstSet(STRCT_ISA_TID);
            InstSet.importInstSet(WEB_ISA_TID);
            Machine.evaluate("fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/clstr>]]@~::mem/space/modules");
            Machine.evaluate("import(<modules:clstr.instset.mtron>,clstr)");
            Machine.evaluate("[//1,//2,//3,//4].clstr:topo/tree() +([//4,//5,//6].clstr:topo/clique()) +([//6,//7,//8,//9].clstr:topo/line()).to(x)");
            checkCodeParseApply(LOG, "*x.conv()", "adj_rec::[//2=>//1,//3=>//1,//4=>{//2,//5,//6},//5=>{//4,//6},//6=>{//4,//5},//7=>//6,//8=>//7,//9=>//8]");
            checkCodeParseApply(LOG, "*x.-<.as(rel::T).count()", "12");
            checkEquality(LOG, Machine.evaluate("*x.-<.as(rel::T).conv().sum()"), Machine.evaluate("*x.conv().-<.as(rel::T).sum()"), true);
            checkEquality(LOG, Machine.evaluate("*x.-<.as(rel::T)"), Machine.evaluate("*x.conv().conv().-<.as(rel::T)"), true);
        } finally {
            Machine.current(child).pop();
        }
    }

    /**
     * ONE CARRIER OVER THE REC'S OPERATIONS (Marko, 2026-12-19: "enforce the same carrier set over operations. Thus,
     * nested rec::T throughout"): a traversal the product or the converse builds is recs of one key per step, so it reads by
     * address, merges and compares as the nested rec literal it equals. Each row: the code % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[a=>[b=>c]] * [c => a]                                     % [a=>[b=>[c=>a]]]",
            "[a=>[b=>c]].mult([c=>a]).eq([a=>[b=>[c=>a]]])              % true",
            "[a=>[b=>c]].mult([c=>a])>>a                                % [b=>[c=>a]]",
            "[a=>[b=>c]].mult([c=>a])>>(a/b)                            % [c=>a]",
            "[a=>[b=>c]].mult([c=>a])>>(a/b/c)                          % a",
            // a product's traversals fuse with a literal's in the merge, the trie both are
            "[a=>[b=>c]].mult([c=>d]).plus([a=>[b=>[c=>e]]])            % [a=>[b=>[c=>{d,e}]]]",
            "[a=>[b=>c]].mult([c=>d]).plus([a=>[b=>[c=>d]]])            % [a=>[b=>[c=>{2}d]]]",
            // the merge factors on the left only: a sum of keys is written by hand or by a layout (>-[#=>_]), never by +
            "[a=>[b=>d]] + [a=>[c=>d]]                                  % [a=>[b=>d,c=>d]]",
            // the span -1 at parse, the converse at run time: the round trip is the rec it started from
            "[a=>[b=>c]]{-1}.conv().eq([a=>[b=>c]])                     % true",
            "[a=>[b=>c],d=>e].meet([a=>[b=>c],f=>g]).eq([a=>[b=>c]])    % true",
    })
    public void testTheTraversalsStayRecs(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A REC OF ONE ENTRY IS THE REC OF THAT ENTRY ({@link MRecSingle}): it equals and hashes as the rec built from the
     * same key and value, both ways, and as the literal the parser builds. Each row: the key % the value.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {"a % b", "1 % [x=>2]", "a % {2}b", "'x' % 2", "a % [b=>[c=>d]]"})
    public void testARecOfOneEntryIsTheRecOfThatEntry(final String key, final String value) {
        final Obj k = ObjmtronSerializer.parse(key);
        final Obj v = ObjmtronSerializer.parse(value);
        final Rec single = MRecSingle.single(k, v);
        AbstractMetatronTest.checkEquality(LOG, rec(k, v), single, true);
        AbstractMetatronTest.checkEquality(LOG, single, rec(k, v), true);
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("[" + key + "=>" + value + "]"), single, true);
        assertEquals(rec(k, v).hashCode(), single.hashCode());
    }

    /**
     * A CHAIN IN A REC IS A WALK OF RECS (Marko, 2026-12-19): inside [ ] an arrow is a rec's, so a bare chain is recs of
     * one key each, and so is a bare arrow in the bag that closes a value; parentheses make a rel, and outside a rec a
     * chain is the rel it always was. A count, a type and a point keep their places. Each row: the code % what it is.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "[a=>b=>c=>d]                          % [a=>[b=>[c=>d]]]",
            "[a=>b=>c=>d]>>a                       % [b=>[c=>d]]",
            "[a=>(b=>c)]>>a                        % (b=>c)",
            "[a=>(b=>c=>d)]>>a                     % b=>(c=>d)",
            "a=>b=>c=>d                            % (a=>(b=>(c=>d)))",
            "(a=>b=>c=>d)                          % a=>(b=>(c=>d))",
            "[marko=>{josh=>lop}]                  % [marko=>[josh=>lop]]",
            "[a=>{b=>c,d=>e}]>>a                   % {[b=>c],[d=>e]}",
            "[a=>{(b=>c),d}]>>a                    % {(b=>c),d}",
            "[a=>{b,d}=>c]                         % [a=>[{b,d}=>c]]",
            "[a=>(b=>c)=>d]                        % [a=>[(b=>c)=>d]]",
            "[a=>{2}b]>>a                          % {2}b",
            "[a=>{2}(b=>c)]>>a                     % {2}(b=>c)",
            "[a=>'x'=>1]>>a                        % ['x'=>1]",
            // the traversal join's answer written as it prints, and its rec reads as the literal does
            "[a=>[b=>c]] * [c=>a]                  % [a=>b=>c=>a]",
    })
    public void testAChainInARecIsATraversalOfRecs(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A REL IN A REC IS WRITTEN IN PARENS, SO A REC READS BACK AS ITSELF (Marko, 2026-12-19): the writer writes a rel
     * value, or a rel in a value's bag, in parentheses and a rec value in brackets. Each row: a rec as written.
     */
    @ParameterizedTest
    @CsvSource(value = {"[a=>(b=>c)]", "[a=>[b=>c]]", "[a=>b=>c=>d]", "[a=>{(b=>c),d}]", "[a=>{b=>c,d}]",
            "[k=>((col=>4)=>2)]", "[a=>(b=>c)=>d]", "[a=>{2}(b=>c)]", "[(a=>b)=>c]"}, delimiter = '%')
    public void testARecReadsBackAsItself(final String written) {
        final Obj read = ObjmtronSerializer.parse(written);
        AbstractMetatronTest.checkEquality(LOG, read, ObjmtronSerializer.parse(ObjmtronSerializer.single().write(read)), true);
    }

    ///
    /// THE CASCADE OF A REC (Marko, 2026-12-14): a rec is the sum of its entries, so each entry steps as the rel's >|
    /// steps it, its key the state and its value the program left to run, and the steps add. A rec in the program is a
    /// chain per entry the state enters, so [a=>[b=>c,d=>e]]>| is [ab=>c,ad=>e] (ab is b for a symbol), and each step
    /// peels a level of nesting. The threads still running gather back into a rec keyed by their states, threads that
    /// reach one state one entry with a branched program, and the answers of finished threads come beside it
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>[b=>c]].>|                                  % [b=>c]",
            "[b=>c].>|                                       % c",
            "[1=>[plus(2)=>neg()]].>|                        % [3=>neg()]",
            "[1=>[plus(2)=>neg()]].{2}>|                     % -3",
            "[a=>[b=>c,d=>e]].>|                             % [b=>c,d=>e]",
            "[1=>[plus(1)=>neg(),mult(5)=>neg()]].>|         % [2=>neg(),5=>neg()]",
            "[1=>[plus(1)=>neg(),mult(5)=>neg()]].{2}>|      % {-2,-5}",
            "[1=>[plus(1)=>neg(),mult(2)=>mult(3)]].>|       % [2=>{neg(),mult(3)}]",
            "[1=>[plus(1)=>neg(),mult(2)=>mult(3)]].{2}>|    % {-2,6}",
            "[1=>[plus(1)=>neg(),mult(2)=>neg()]].{2}>|      % {2}-2",
            "[a=>[b=>[c=>d]]].{2}>|                          % [c=>d]",
            "[a=>[b=>[c=>d]]].{*}>|                          % {[a=>[b=>[c=>d]]],[b=>[c=>d]],[c=>d],{+}d}",
            "[1=>[plus(2)=>neg()]].{*}>|                     % {[1=>[plus(2)=>neg()]],[3=>neg()],{+}-3}",
            "[a=>b,c=>d,e=>f].>|                             % {b,d,f}",
            "[1=>plus(1),2=>mult(5)].>|                      % {2,10}",
            "[1=>plus(1),2=>mult(5)].>|                      % [1=>plus(1),2=>mult(5)]>-.>|",
            "[a=>b,c=>[d=>e]].>|                             % {b,[d=>e]}",
            "[=>].>|                                         % [=>]",
    }, delimiter = '%')
    public void testRecCascade(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A REC'S SPAN IS ITS POWER under the traversal join (Marko, 2026-11-24: record spans, Claim 18 of
     * ring-theoretic-distributed-structures.md): r{n} joins n copies of r, r{0} is the unity, a negative span is a power
     * of the converse, which reverses each traversal, and a range is the sum of its powers, an open side running until a
     * power holds no traversal. Each row: the literal % its power.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[a=>b]{1}                                                  % [a=>b]",
            "[a=>b]{0}                                                  % [_=>_]",
            "[=>]{0}                                                    % [_=>_]",
            "[a=>b,b=>c]{2}                                             % [a=>[b=>c]]",
            "[a=>b,b=>c]{3}                                             % [=>]",
            "[a=>b,b=>a]{2}                                             % [a=>[b=>a],b=>[a=>b]]",
            "[a=>b,b=>a]{4}                                             % [a=>[b=>[a=>[b=>a]]],b=>[a=>[b=>[a=>b]]]]",
            // the converse reverses each traversal and keeps its multiplicity; the unity is its own
            "[a=>b]{-1}                                                 % [b=>a]",
            "[a=>b,b=>c]{-1}                                            % [b=>a,c=>b]",
            "[a=>(b=>c)]{-1}                                            % [c=>[b=>a]]",
            "[a=>[b=>c]]{-1}                                            % [c=>[b=>a]]",
            "[a=>{2}b]{-1}                                              % [b=>{2}a]",
            "[a=>b,b=>c]{-2}                                            % [c=>[b=>a]]",
            "[_=>_]{-1}                                                 % [_=>_]",
            // a range is the sum of its powers, and an open side runs until a power holds no traversal
            "[a=>b,b=>c]{1,2}                                           % [a=>{b,[b=>c]},b=>c]",
            "[a=>b,b=>c]{+}                                             % [a=>{b,[b=>c]},b=>c]",
            "[a=>b,b=>c]{*}                                             % [_=>_,a=>{b,[b=>c]},b=>c]",
            "[a=>b]{?}                                                  % [_=>_,a=>b]",
            "[=>]{+}                                                    % [=>]",
            // a negative side is the converse's powers: {-} its closure, and a range across zero sums both sides
            "[a=>b,b=>c]{-}                                             % [b=>a,c=>{b,[b=>a]}]",
            "[a=>b,b=>c]{-1,1}                                          % [_=>_,a=>b,b=>{c,a},c=>b]",
            "[a=>b]{2,1}                                                % <ERROR>",
            // a point before the brackets counts copies of the whole power
            "{2}[a=>b]{-1}                                              % {2}[b=>a]",
            // a key that acts, or a traversal that ends at code, has no converse a rec can list
            "[?>1=>x]{-1}                                               % <ERROR>",
            "[a=>plus(1)]{-1}                                           % <ERROR>",
            "[int::T=>x]{-1}                                            % <ERROR>",
            "[_=>c]{-1}                                                 % <ERROR>",
            // nor does a traversal through a pattern or a path, which a join meets beyond itself
            "[b/+=>a]{-1}                                               % <ERROR>",
            "[<+>=>a]{-1}                                               % <ERROR>",
            "[a=><#>]{-1}                                               % <ERROR>",
            "[a/b=>c]{-1}                                               % <ERROR>",
            "[x=>b/c]{-1}                                               % <ERROR>",
            "[a=>[b/c=>d]]{-1}                                          % <ERROR>",
            // an absolute path names one place, which the join meets only where the two bimatch, equality between two of
            // them, so it is one letter however many segments it has (Marko, 2026-12-15), while an absolute pattern,
            // branch, scheme or authority is none
            "[/a=>b]{-1}                                                % [b=>/a]",
            "[plus=></m/inst/plus>]{-1}                                 % [</m/inst/plus>=>plus]",
            "[plus=>{</m/inst/plus>,</m/x/plus>},x=></m/x/plus>]{-1}    % [</m/inst/plus>=>plus,</m/x/plus>=>{plus,x}]",
            "[a=>(</m/x>=>b)]{-1}                                       % [b=>[</m/x>=>a]]",
            "[</m/x/y>=>[b=>c]]{-1}                                     % [c=>[b=></m/x/y>]]",
            "[a=></m/x>,</m/x>=>b]{-2}                                  % [b=>[</m/x>=>a]]",
            "[a=></m/+>]{-1}                                            % <ERROR>",
            "[a=></m/x/>]{-1}                                           % <ERROR>",
            "[a=><http://h/m/x>]{-1}                                    % <ERROR>",
            // an absolute path is a letter only when it is written as its path alone: the empty path, a host, a query
            // and a dot segment are none, so a written form the join meets beyond itself has no converse
            "[a=><>]{-1}                                                % <ERROR>",
            "[a=><//h/m/x>]{-1}                                         % <ERROR>",
            "[a=></m/x?a=1>]{-1}                                        % <ERROR>",
            "[a=></m/./x>]{-1}                                          % <ERROR>",
            // one relative segment is one letter whatever its scheme: uri:c is the name of /m/inst/uri:c
            "[<uri:c>=></m/inst/uri:c>]{-1}                             % [</m/inst/uri:c>=><uri:c>]",
            "[a=><test:a/b>]{-1}                                        % <ERROR>",
            // nor through a poly: a lst key tests the ends it meets as a pattern, and an end does not test a key
            "[x=>[b/c]] * [[b/+]=>a]                                    % [x=>[[b/c]=>a]]",
            "[a=>[b/+]] * [[b/c]=>x]                                    % [=>]",
            "[[b/+]=>a]{-1}                                             % <ERROR>",
            "[x=>[b/c]]{-1}                                             % <ERROR>",
            // a power is the product's, so code held as a value joins as the code it is, as in r * r, while a key that
            // is code would run as the literal is parsed, so a span over one is refused, the identity aside
            "[a=>*x,b=>c]{2}                                            % [=>]",
            "[a=>b,b=>plus(1)]{2}                                       % [a=>[b=>plus(1)]]",
            "[a=>[b=>*x]]{2}                                            % [=>]",
            "[*x=>b]{2}                                                 % <ERROR>",
            "[a=>5,?>1=>x]{2}                                           % <ERROR>",
            "[_=>x]{2}                                                  % [_=>[x=>x]]",
            // and so is one over any key that would run as the join tests an end: a refined type runs its predicate,
            // and a poly tests with its entries, while a plain base type runs none
            "[a=>5,int::T[?>1]=>x]{2}                                   % <ERROR>",
            "[a=>[5],[?>1]=>x]{2}                                       % <ERROR>",
            "[a=>[1],[1]=>x]{2}                                         % <ERROR>",
            "[a=>5,int::T=>x]{2}                                        % [a=>[5=>x]]",
    })
    public void testRecordSpans(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A WALK THROUGH NO LETTER IS REFUSED BY NAME: an {@code <ERROR>} row passes on any failure, a parse error too, so
     * each written form here must meet the converse's own refusal. An absolute path is a letter only when it is written as
     * its path alone (Marko, 2026-12-15): the empty path, a host, a query and a dot segment are none, nor is a pattern,
     * a branch, a scheme before a path of two segments, or a relative path of two segments.
     */
    @ParameterizedTest
    @CsvSource(value = {"<>", "<//+>", "<//#>", "<//h?x=1>", "<http://h>", "<//h/m/x>",
            "</m/x?a=1>", "</m/./x>", "</m/+>", "</m/x/>", "<http://h/m/x>", "<test:a/b>", "<a/b>"})
    public void testTheConverseRefusesATraversalThroughNoLetter(final String writtenForm) {
        final Obj path = ObjmtronSerializer.parse(writtenForm);
        final MTronException refusal = assertThrows(MTronException.class, () -> Rec.Helper.conv(rec(uri("a"), path)));
        assertTrue(refusal.getMessage().startsWith("a traversal through a path or a pattern has no converse a rec can list"),
                refusal::getMessage);
    }

    /**
     * THE CYCLES OF A REC (Marko, 2026-12-04): each traversal's tail is its key, counted where the traversal comes back to it, and
     * the traversals' counts summed by their multiplicities. Two traversals that close a cycle together have none of their own,
     * while their join does: {@code [a=>b,b=>a]} has none and its square {@code [a=>[b=>a],b=>[a=>b]]} two.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>b].cycle()                       % 0",
            "[a=>a].cycle()                       % 1",
            "[a=>b=>a].cycle()                    % 1",
            "[a=>b,b=>a].cycle()                  % 0",
            "[a=>b,b=>a].mult([a=>b,b=>a]).cycle()  % 2",
            "[a=>b=>a].mult([a=>b=>a]).cycle()    % 2",
            "[a=>{b,a}].cycle()                   % 1",
            "[a=>[b=>a]].cycle()                  % 1",
            "[a=>[b=>a,c=>d]].cycle()             % 1",
            "{2}[a=>b=>a].cycle()                 % {2}1",
            "[a=>{2}(b=>a)].cycle()               % 2",
            "[a=>b=>a].conv().cycle()             % 1",
            "[a=>b=>c].conv().cycle()             % 0",
            "[a=>b=>b].cycle()                    % 0",
            "[a=>b=>b].conv().cycle()             % 1",
            "[a=>{1,5}a].cycle()                  % <ERROR>",
            "[a=>{1,5}b].cycle()                  % 0",
            "[_=>_].cycle()                       % 1",
            "[=>].cycle()                         % 0",
    }, delimiter = '%')
    public void testTheCyclesCountTheTailComingBack(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A graph read back from space counts its cycles as the literal does: the letters a read returns compare equal to
     * the traversal's key, so a step filtered on its converse's cycles keeps its traversals.
     */
    @Test
    public void testTheCyclesOfAGraphReadFromSpace() {
        Machine.write(f("/cyc/g"), ObjmtronSerializer.parse("[a=>b=>a,b=>c=>d,c=>{c,d}]"));
        try {
            checkEquality(LOG, jnt(2L), jnt(Machine.read(f("/cyc/g")).asRec().cycles()), true);
            checkEquality(LOG, jnt(2L), Machine.parse("*/cyc/g.cycle()").apply(noobj()), true);
        } finally {
            Machine.write(f("/cyc/g"), noobj());
        }
    }

    /**
     * The Java count is the whole point coefficient, a poly's own point counted in: what the instruction answers as a coefficient on
     * its one count ({@code {2}[a=>b=>a].cycle()} is {@code {2}1}), {@code cycles()} answers as the sum.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{2}[a=>b=>a]        % 2",
            "{-1}[a=>b=>a]       % -1",
            "{2}[a=>{3}(b=>a)]   % 6",
            "{2}(a=>{3}a)        % 6",
            "{-1}(a=>a)          % -1",
            "{2}[a,b,a]          % 2",
            "{3}[a,{2}a]         % 6",
    }, delimiter = '%')
    public void testTheJavaCyclesCountAPolysOwnPoint(final String poly, final long expected) {
        final Obj parsed = ObjmtronSerializer.parse(poly);
        checkEquality(LOG, jnt(expected), jnt(((Poly<?, ?>) parsed).cycles()), true);
    }

    /**
     * A REC'S SPANS KEEP THEIR LAWS: the converse is an involution and reverses a join, (r·s)^-1 = s^-1·r^-1, powers add,
     * r{2}·r = r{3}, and a range is the sum of its powers, r{1,2} = r + r·r.
     */
    @Test
    public void testRecordSpansKeepTheirLaws() {
        final Rec r = rec(uri("a"), uri("b"), uri("b"), uri("c"));
        final Rec s = rec(uri("c"), uri("d"), uri("b"), uri("e"));
        // a cycle with a branch, so every power holds traversals and the laws compare products that hold them
        final Rec t = rec(uri("a"), objs(uri("b"), uri("c")), uri("b"), uri("c"), uri("c"), uri("a"));
        final cInt converse = cInt.of(-1L);
        AbstractMetatronTest.checkEquality(LOG, r, Rec.Helper.power(Rec.Helper.power(r, converse), converse), true);
        AbstractMetatronTest.checkEquality(LOG, t, Rec.Helper.power(Rec.Helper.power(t, converse), converse), true);
        // a nested rec's converse is its traversals reversed, each a rec of one key per step, so the converse is an
        // involution on nested recs too (Marko, 2026-12-19: "nested rec::T throughout")
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("[a=>[b=>c]]"),
                Rec.Helper.power(Rec.Helper.power(ObjmtronSerializer.parse("[a=>[b=>c]]").asRec(), converse), converse), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(r.mult(s), converse),
                Rec.Helper.power(s, converse).mult(Rec.Helper.power(r, converse)), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(t.mult(r), converse),
                Rec.Helper.power(r, converse).mult(Rec.Helper.power(t, converse)), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(t, cInt.of(3L)), Rec.Helper.power(t, cInt.of(2L)).mult(t), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(t, cInt.of(3L)), t.mult(Rec.Helper.power(t, cInt.of(2L))), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(t, cInt.of(-2L)), Rec.Helper.power(Rec.Helper.power(t, cInt.of(2L)), converse), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(r, cInt.of(1L, 2L)), r.plus(r.mult(r)), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(t, cInt.of(0L, 2L)), t.one().plus(t).plus(t.mult(t)), true);
        assertFalse(Rec.Helper.power(t, cInt.of(3L)).isEmpty(), "a cycle's third power should hold traversals");
        // an absolute path is one letter, so the laws hold where one path is a prefix of another (Marko, 2026-12-15)
        final Rec u = rec(uri("y"), uri("/m/inst"), uri("z"), uri("/m/inst/plus"));
        final Rec v = rec(uri("/m/inst"), uri("y"), uri("/m/inst/plus"), objs(uri("z"), uri("/m/inst")));
        AbstractMetatronTest.checkEquality(LOG, u, Rec.Helper.power(Rec.Helper.power(u, converse), converse), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(u.mult(v), converse),
                Rec.Helper.power(v, converse).mult(Rec.Helper.power(u, converse)), true);
        AbstractMetatronTest.checkEquality(LOG, Rec.Helper.power(v, cInt.of(-2L)), Rec.Helper.power(Rec.Helper.power(v, cInt.of(2L)), converse), true);
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("[y=>[</m/inst>=>y],z=>[</m/inst/plus>=>{z,</m/inst>}]]"), u.mult(v), true);
    }

    /**
     * THE NAME TABLE'S CONVERSE (Marko, 2026-12-15): every big uri in {@code *<::instset/redirect>} is an absolute path, one
     * letter, and every name one segment, {@code uri:c} with its scheme among them, so the table's converse lists them
     * (the lookups through it are mInstSetTest#testShift's rows). Many big uris are prefixes of others ({@code /m/inst} of
     * {@code /m/inst/plus}), and the table joined to its converse is still its own converse, since the join meets a
     * big uri only where the two bimatch, which between two big uris is equality.
     */
    @Test
    public void testTheNameTableConverse() {
        final Rec table = Machine.parse("*<::instset/redirect>").apply(noobj()).asRec();
        final Rec names = table.mult(Rec.Helper.conv(table));
        checkEquality(LOG, ObjmtronSerializer.parse("[</m/inst/uri:c>=><uri:c>]"), names.<Obj>at(uri("uri:c")), true);
        checkEquality(LOG, names, Rec.Helper.conv(names), true);
    }

    /**
     * THE RING IS JUDGED ON WALKS: rec's partner {@code [1=>a,2=>c]} meets the sample's ends, so each multiplicative law
     * the battery holds compared products that hold traversals, never {@code [=>]} with {@code [=>]}. A partner that met
     * nothing, or an algebra that no longer bound the traversal join (mul_monoid's op, read by its equations), fails here.
     * Each row: the law % both sides it compared.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "monoidic             % [a=>[1=>[a=>1]],b=>[2=>[c=>3]]]",
            "left_distributive    % [a=>[1=>{2}a],b=>[2=>c],1=>[a=>1]]",
            "right_distributive   % [a=>[1=>a],1=>[a=>{2}1],2=>[c=>3]]",
            "unit                 % [a=>1,b=>2,c=>3,1=>a]",
    })
    public void testTheRingIsJudgedOnTraversals(final String law, final String traversals) {
        AlgebraTool.registerSample(REC_TYPE.tid(), this.sample(), rec(jnt(1), uri("a"), jnt(2), uri("c")));
        final Machine machine = Machine.current().push(f("~::rec_ring_walks_" + law + "::"));
        try {
            final List<Obj> held = AlgebraTool.analyzeType(REC_TYPE, List.of(Law.valueOf(law))).holds().<Obj>elements()
                    .filter(result -> result.asRec().at(uri(LHS)).strValue().contains(".mult("))
                    .toList();
            assertEquals(1, held.size(), () -> law + " is held once on the traversal join: " + held);
            held.getFirst().asRec().<Lst>at(uri(GOT)).<Obj>elements()
                    .forEach(side -> AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse(traversals), side, true));
        } finally {
            machine.pop();
        }
    }

    /**
     * THE WALK JOIN DOES NOT COMMUTE, and the analysis says so where it is asked. A type-level analysis holds an
     * operation to {@code commutative} only when its instruction declares the law (Marko, 2026-11-25): the merge
     * does and is held to it, the join, mul_monoid's op, does not and answers it uncheckable; an analysis of the join
     * alone judges the law and fails it on the sample and its partner.
     */
    @Test
    public void testTheTraversalJoinIsJudgedNotCommuting() {
        AlgebraTool.registerSample(REC_TYPE.tid(), this.sample(), rec(jnt(1), uri("a"), jnt(2), uri("c")));
        final Machine machine = Machine.current().push(f("~::rec_ring_commute::"));
        try {
            final AlgebraTool.Report join = AlgebraTool.analyzeTypeInst(REC_TYPE, instB(MULT_INST_TID, lst()), List.of(Law.commutative));
            assertEquals(1L, join.failed().<Obj>elements().count(), () -> "the join is judged and does not commute: " + join.toRec());
            final AlgebraTool.Report type = AlgebraTool.analyzeType(REC_TYPE, List.of(Law.commutative));
            assertTrue(type.ok(), () -> "the type-level claim is the merge's: " + type.toRec());
            assertEquals(1L, type.uncheckable().<Obj>elements()
                    .filter(result -> result.asRec().at(uri(REASON)).equals(str("the instruction declares no commutative law")))
                    .count(), () -> "the join answers the type-level claim uncheckable: " + type.toRec());
        } finally {
            machine.pop();
        }
    }

    /**
     * THE MERGE KEEPS ITS BRACKETING WITH EMPTY SUB-RECS (Marko, 2026-11-25: maintaining associativity is key). An
     * empty sub-rec holds no traversal, so the merge stores none, whether copies cancelled it or it arrived empty, and
     * both bracketings of a sum through one answer alike. Merged in Java, so the unit law's rewrite of x + [=>] to x
     * does not hide the merge.
     */
    @Test
    public void testTheMergeKeepsItsBracketingWithEmptySubRecs() {
        final Rec empty = rec(uri("a"), rec());
        final Rec one = rec(uri("a"), rec(uri("b"), jnt(1)));
        AbstractMetatronTest.checkEquality(LOG, rec(), empty.plus(one).plus(one.neg()), true);
        AbstractMetatronTest.checkEquality(LOG, rec(), empty.plus(one.plus(one.neg())), true);
        AbstractMetatronTest.checkEquality(LOG, rec(), empty.plus(empty).plus(empty.neg()), true);
        AbstractMetatronTest.checkEquality(LOG, rec(), empty.plus(empty.plus(empty.neg())), true);
        AbstractMetatronTest.checkEquality(LOG, one, empty.plus(one), true);
        // a key's recs are one rec, so a rec arriving at a bag that holds a rec merges with it either way round
        final Rec atom = rec(uri("a"), jnt(1));
        final Rec other = rec(uri("a"), rec(uri("c"), jnt(2)));
        AbstractMetatronTest.checkEquality(LOG, atom.plus(one).plus(other), atom.plus(one.plus(other)), true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), objs(jnt(1), rec(uri("b"), jnt(1), uri("c"), jnt(2)))),
                atom.plus(one.plus(other)), true);
        // the ring's carrier is the merge's normal form: a literal outside it answers its normal form under the unity
        AbstractMetatronTest.checkEquality(LOG, rec(), empty.mult(empty.one()), true);
        // a bulked sub-rec is its copies' traversals, so the normal form is one and the merge keeps its bracketing
        final Rec bulked = rec(uri("a"), rec(uri("b"), jnt(1)).c(cInt.of(2L)).asRec());
        final Rec cancels = rec(uri("a"), rec(uri("c"), jnt(1)));
        AbstractMetatronTest.checkEquality(LOG, bulked.plus(cancels).plus(cancels.neg()), bulked.plus(cancels.plus(cancels.neg())), true);
        // terms of the argument that overlap each join, so the product distributes over the merge
        final Rec x = rec(uri("x"), uri("a"));
        final Rec y = rec(uri("a/b"), jnt(1));
        final Rec z = rec(uri("a"), rec(uri("c"), jnt(2)));
        AbstractMetatronTest.checkEquality(LOG, x.mult(y).plus(x.mult(z)), x.mult(y.plus(z)), true);
        final Rec ends = rec(uri("x"), uri("b/c"));
        final Rec exact = rec(uri("b/c"), jnt(1));
        final Rec pattern = rec(uri("b/+"), jnt(2));
        AbstractMetatronTest.checkEquality(LOG, ends.mult(exact).plus(ends.mult(pattern)), ends.mult(exact.plus(pattern)), true);
    }

    /**
     * A READ ANSWERS ALIKE IN EVERY LAYOUT, atDirect as at(): a flat path key, a nested rec and a path through both read
     * the same, and a single segment names its own key, never the leaf of a deeper one (the join reads by atDirect).
     */
    @Test
    public void testAtDirectReadsEveryLayoutAlike() {
        final Rec flat = rec(uri("a/b"), jnt(35));
        final Rec nested = rec(uri("a"), rec(uri("b"), jnt(35)));
        AbstractMetatronTest.checkEquality(LOG, noobj(), flat.atDirect(uri("b")), true);
        AbstractMetatronTest.checkEquality(LOG, noobj(), nested.atDirect(uri("b")), true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("b"), jnt(35)), flat.atDirect(uri("a")), true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("b"), jnt(35)), nested.atDirect(uri("a")), true);
        AbstractMetatronTest.checkEquality(LOG, jnt(35), flat.atDirect(uri("a/b")), true);
        AbstractMetatronTest.checkEquality(LOG, jnt(35), nested.atDirect(uri("a/b")), true);
        // atDirect stays raw down a nested path, as on a flat key
        final Obj ptr = auto_from_(f("local:src/a_main")).tryToInst();
        assertTrue(Obj.Helper.getAutoPointer(rec(uri("a"), rec(uri("b"), rec(uri("c"), ptr))).atDirect(uri("a/b/c"))).isPresent(),
                "atDirect(a/b/c) on a nested rec should return the raw !@ inst");
        assertTrue(Obj.Helper.getAutoPointer(rec(uri("a/b/c"), ptr).atDirect(uri("a/b/c"))).isPresent(),
                "atDirect(a/b/c) on a flat rec should return the raw !@ inst");
        assertTrue(Obj.Helper.getAutoPointer(rec(uri("a"), rec(uri("x"), jnt(1)), uri("a/b"), rec(uri("c"), ptr)).atDirect(uri("a/b/c"))).isPresent(),
                "atDirect(a/b/c) through a path key beside a first-segment key should return the raw !@ inst");
        AbstractMetatronTest.checkEquality(LOG, rec(), ObjmtronSerializer.parse("[a=>[=>]]").asRec().atDirect(uri("a")), true);
    }

    @Test
    public void testFieldLookupNormalizesTheSelector() {
        final Rec row = rec(uri("field"), jnt(7));
        assertEquals(jnt(7), row.atDirect(uri("field")));
        assertEquals(jnt(7), row.atDirect(uri("field").selfVID(f("/test/field_key"))));
        assertEquals(jnt(7).c(2L), row.atDirect(uri("field").c(2L)));
        assertEquals(rel(uri("field"), jnt(7)), row.atDirect(uri("field/")));
    }

    /**
     * COPY ON WRITE through the deep merge: a bulked rec's values are read through their rels, the rec's coefficient
     * multiplied in — and a bag read that way is a new bag, so the rec it came from keeps its own.
     */
    @Test
    public void testMergeLeavesSourceBagsAlone() {
        final Rec source = rec(uri("a"), objs(jnt(1), jnt(2)));
        final Rec merged = rec().plus(source.c(cInt.of(2)).asRec());
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("[a=>{1,2}]"), source, true);
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("[a=>{int{2}::1,int{2}::2}]"), merged, true);
    }

    /**
     * A parsed fold evaluated twice answers the same both times: evaluating it never edits the literals it was parsed
     * with — here the bag inside a bulked rec, which the deep merge multiplies as it reads.
     */
    @Test
    public void testFoldIsRepeatable() {
        final Obj code = ObjmtronSerializer.parse("{[a=>{1,2}],[a=>{1,2}]}.sum()");
        final Obj first = code.apply();
        final Obj second = code.apply();
        AbstractMetatronTest.checkEquality(LOG, ObjmtronSerializer.parse("[a=>{int{2}::1,int{2}::2}]"), first, true);
        AbstractMetatronTest.checkEquality(LOG, first, second, true);
    }

    @Test
    public void testRecJavaAPI() {
        Rec r = rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3)));
        Graphitty.log(this).trace(r);
        assertEquals(jnt(1), r.at("a"));
        assertEquals(2, r.count());
        assertEquals(1, r.<Rec>at("b").count());
        assertEquals(jnt(3), r.<Rec>at("b").at("c"));
        /// //
        r = r.at("b/c", str("fhat"));
        Graphitty.log(this).trace(r);
        assertEquals(jnt(1), r.at("a"));
        assertEquals(2, r.count());
        assertEquals(1, r.<Rec>at("b").count());
        assertEquals(str("fhat"), r.<Rec>at("b").at("c"));
        /// ///
        r = r.at("d", real(1.0));
        assertEquals(1.0, r.at("d").realValue(), 0.001);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].reverse()                                                      % [c=>3,b=>2,a=>1]",
            "[x=>12,y=>bac,z=>25].reverse()                                                  % [z=>25,y=>bac,x=>12]",
            "[first=>abc,second=>def,third=>ghi].reverse()                                   % [third=>ghi,second=>def,first=>abc]",
            "[a=>'abc',b=>'def',c=>'ghi'].reverse()==[_=>reverse()]                          % [c=>'ihg',b=>'fed',a=>'cba']",
            "[a=>x,b=>[c=>1,d=>2],e=>[f=>3,g=>4]].reverse()                                   % [e=>[f=>3,g=>4],b=>[c=>1,d=>2],a=>x]",
            // a str and a rec still reverse, while a uri's reverse() is retired for its span -1 (Marko, 2026-11-25)
            "[a=>'x',b=>[c=>1,d=>2],e=>[f=>3,g=>4]].reverse()==[_=>reverse()]                 % [e=>[g=>4,f=>3],b=>[d=>2,c=>1],a=>'x']",
            "[a=>'x',b=>[c=>1,d=>2],e=>'y'].reverse()==[_=>reverse()]                        % [e=>'y',b=>[d=>2,c=>1],a=>'x']",
            "[a=>x/y].reverse()==[_=>pow(-1)]                                                % [a=>y/x]",
            "[=>].reverse()                                                                  % [=>]",
            "[a=>1].reverse()                                                                % [a=>1]",
            //   "[a=>1,b=>2].reverse().reverse()                                                 % [a=>1,b=>2]",
    }, delimiter = '%')
    public void testReverse(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Test
    public void testMutableImmutable() {
        Rec r1 = rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3)));
        Rec r2 = r1.at(uri("b"), jnt(22), IMMUTABLE);
        Rec r3 = r1.at(uri("b")).<Rec>as().at(uri("d"), jnt(33), IMMUTABLE);
        Rec r4 = r1.at(uri("b"), r1.at(uri("b")).<Rec>as().at(uri("d"), jnt(33)), IMMUTABLE);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3))), r1, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), jnt(1), uri("b"), jnt(22)), r2, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("c"), jnt(3), uri("d"), jnt(33)), r3, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3), uri("d"), jnt(33))), r4, true);
        /// //
        Rec rr1 = rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3)));
        Rec s1 = rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3)));
        AbstractMetatronTest.checkEquality(LOG, r1, s1, true);
        Rec s2 = r1.at(uri("b"), jnt(22), MUTABLE);
        AbstractMetatronTest.checkEquality(LOG, r2, s2, true);
        Rec s3 = s1.at(uri("b")).<Rec>as().at(uri("d"), jnt(33), MUTABLE);
        AbstractMetatronTest.checkEquality(LOG, r3, s3, true);
        Rec s4 = rr1.clone().<Rec>as().at(uri("b"), rr1.at(uri("b")).clone().<Rec>as().at(uri("d"), jnt(33), IMMUTABLE), MUTABLE);
        AbstractMetatronTest.checkEquality(LOG, r4, s4, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3))), rr1, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), jnt(1), uri("b"), jnt(22)), s2, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("c"), jnt(3), uri("d"), jnt(33)), s3, true);
        AbstractMetatronTest.checkEquality(LOG, rec(uri("a"), jnt(1), uri("b"), rec(uri("c"), jnt(3), uri("d"), jnt(33))), s4, true);
    }

    @Training.SkipTraining(reason = "too complicated to express easily")
    @ParameterizedTest
    @CsvSource(value = {
            // MUTABLE set: mutate original in-place
            "[a=>1,b=>2,c=>3]   % a   % 99  % 3   % 99  % true",     // existing key
            "[a=>1,b=>2]        % c   % 42  % 3   % 42  % true",     // new key
            "[x=>10]            % x   % -1  % 1   % -1  % true",     // overwrite
            // a key with a location is written hop by hop, as it is read
            "[a=>1]             % //a        % 7   % 2   % 7   % true",
            "[a=>1]             % //a/b      % 7   % 2   % 7   % true",
            "[a=>1]             % //a//b/c   % 7   % 2   % 7   % true",
            "[//a=>[x=>1]]      % //a/y      % 7   % 1   % 7   % true",     // into the rec at //a
    }, delimiter = '%')
    public void testMutableSet(final String recStr, final String key, final int value,
                               final int expectedCount, final int expectedVal,
                               final boolean expectSame) {
        final Rec original = ObjmtronSerializer.parse(recStr);
        final Rec result = original.at(uri(key), jnt(value), MUTABLE);
        if (expectSame)
            assertSame(original, result, "MUTABLE should return same reference");
        assertEquals(expectedCount, original.count());
        assertEquals(jnt(expectedVal), original.at(uri(key)), "MUTABLE should mutate original");
    }

    @Training.SkipTraining(reason = "too complicated to express easily")
    @ParameterizedTest
    @CsvSource(value = {
            // IMMUTABLE delete: return new rec, original untouched
            "[a=>10,b=>20,c=>30]  % b   % 3   % 2",     // delete middle
            "[x=>42]              % x   % 1   % 0",     // delete only
    }, delimiter = '%')
    public void testImmutableDelete(final String recStr, final String key,
                                    final int expectedOrigCount, final int expectedCloneCount) {
        final Rec original = ObjmtronSerializer.parse(recStr);
        final Rec clone = original.at(uri(key), noobj(), IMMUTABLE);
        assertNotSame(original, clone, "IMMUTABLE delete should return new reference");
        assertEquals(expectedOrigCount, original.count());
        assertEquals(expectedCloneCount, clone.count());
        assertTrue(original.has(uri(key)), "original should still have key");
        assertTrue(clone.at(uri(key)).isNoObj(), "clone should not have deleted key");
        assertNotEquals(original.at(key), (Obj) clone.at(key), "original and clone have different keys");
        assertNotEquals(original, clone, "original and clone have different keys");
    }

    @Training.SkipTraining(reason = "mutates through Rec.at(key, noobj(), MUTABLE) and asserts the resulting count; the CSV is not an expression->value pair")
    @ParameterizedTest
    @Training(instruction = "when {{{key}}} is removed from {{{recStr}}}, what is the result?", output = "{{{expectedCount}}}")
    @CsvSource(value = {
            // MUTABLE delete: remove from original in-place
            "[a=>10,b=>20,c=>30]  % b   % 2",     // delete middle
            "[a=>10,b=>20,c=>30]  % a   % 2",     // delete first
            "[x=>42]              % x   % 0",     // delete only → empty
            "[//a=>10,a=>20]      % //a % 1",     // a key with a location
    }, delimiter = '%')
    public void testMutableDelete(final String recStr, final String key,
                                  final int expectedCount) {
        final Rec original = ObjmtronSerializer.parse(recStr);
        final Rec result = original.at(uri(key), noobj(), MUTABLE);
        assertSame(original, result, "MUTABLE delete should return same reference");
        assertEquals(expectedCount, original.count());
        assertTrue(original.at(uri(key)).isNoObj(), "MUTABLE delete should remove key");
    }

    /**
     * A KEY WITH A LOCATION IS WRITTEN HOP BY HOP, as it is read: each row is a rec, the key written, the value written
     * there and the rec that results. A host's root is the host, and a write drops an address's query, as it does at
     * a key with no location.
     */
    @Training.SkipTraining(reason = "writes through the Java Rec.at(key, value, op); no mtron instruction writes a key into a rec")
    @ParameterizedTest
    @CsvSource(value = {
            // rec              % key          % value  % written
            "[a=>1]             % //a          % 7      % [a=>1,//a=>7]",
            "[a=>1]             % //a/b        % 7      % [a=>1,//a=>[b=>7]]",
            "[a=>1]             % //a//b/c     % 7      % [a=>1,//a=>[//b=>[c=>7]]]",
            "[//a=>[x=>1]]      % //a/y        % 7      % [//a=>[x=>1,y=>7]]",
            "[//a=>1]           % //a?x=1      % 7      % [//a=>7]",
            "[//1=>[y=>1]]      % //1:::x      % 7      % [//1=>[y=>1,x=>7]]",
            "[//a=>1,a=>2]      % //a          % noobj  % [a=>2]",
    }, delimiter = '%')
    public void testLocatedWrites(final String rec, final String key, final String value, final String written) {
        final Rec original = ObjmtronSerializer.parse(rec);
        assertEquals(ObjmtronSerializer.parse(written), original.at(uri(key), ObjmtronSerializer.parse(value), IMMUTABLE),
                     rec + " written at " + key);
    }

    @Training.SkipTraining(reason = "asserts only that the filter expression yields a non-noobj result; the ? sugar cannot be grouped so that the boolean column becomes the evaluated value")
    @ParameterizedTest
    @Training(instruction = "does the mtron expression {{{code}}} yield a result?", output = "{{{matches}}}")
    @CsvSource(value = {
            "[a=>1,b=>2].isa([a=>?>0])                              % true",
            "[a=>1,b=>2].isa([a=>?>1])                              % false",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>1])                       % true",
            "[a=>1,b=>2].isa([a=>?>0]).isa([b=>?>2])                % false",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>2])                       % false",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>0])                       % true",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>0,c=>?>0])                % false",
            "[=>].isa([a=>?>0])                                     % false",
            /// ///////////////////////////////////////////////////////
            "[a=>1,b=>2].isa([a=>?>0])                            % true",
            "[a=>1,b=>2].isa([a=>?>1])                            % false",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>1])                     % true",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>2])                     % false",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>0])                     % true",
            "[a=>1,b=>2].isa([a=>?>0,b=>?>0,c=>?>0])              % false",
            "[a=>[b=>1,c=>2]].isa([a=>isa(rec::T)])               % true",
            "[a=>[b=>1,c=>2]].isa([a=>isa(lst::T)])               % false",
            ////////////////////////////////////////////////////////////
            "[a=>1,b=>2]?[a=>?>0]                                 % true",
            "[a=>1,b=>2]?[a=>?>1]                                 % false",
            "[a=>1,b=>2]?[a=>?>0,b=>?>1]                          % true",
            "[a=>1,b=>2]?[a=>?>0]?[b=>?>2]                        % false",
            "[a=>1,b=>2]?[a=>?>0,b=>?>2]                          % false",
            "[a=>1,b=>2]?[a=>?>0,b=>?>0]                          % true",
            "[a=>1,b=>2]?[a=>?>0,b=>?>0,c=>?>0]                   % false",
            "[=>]?[a=>?>0]                                        % false",
            /// ///////////////////////////////////////////////////////
            "[a=>1,b=>2]?[a=>?>0]                            % true",
            "[a=>1,b=>2]?[a=>?>1]                            % false",
            "[a=>1,b=>2]?[a=>?>0,b=>?>1]                     % true",
            "[a=>1,b=>2]?[a=>?>0,b=>?>2]                     % false",
            "[a=>1,b=>2]?[a=>?>0,b=>?>0]                     % true",
            "[a=>1,b=>2]?[a=>?>0,b=>?>0,c=>?>0]              % false",
            "[a=>[b=>1,c=>2]]?[a=>rec::T]                    % true",
            "[a=>[b=>1,c=>2]]?[a=>lst::T]                    % false",
            // filter: keeps matching
            "[a=>1,b=>2]?[a=>1]                              % true",
            // filter: non-matching → noobj
            "[a=>1]?[a=>2]                                   % false",
            // filter with instruction
            "[a=>1]?[a=>?1]                                  % true",
            "[a=>2]?[a=>?1]                                  % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testIsA(final String code, final boolean matches) {
        final Obj codeObj = ObjmtronSerializer.parse(code);
        LOG.debug("testing has %s [expected:%s]", codeObj, matches);
        if (matches)
            assertFalse(codeObj.apply().isNoObj());
        else
            assertTrue(codeObj.apply().isNoObj());
    }

    @Training.SkipTraining(reason = "asserts that Poly.Helper.diffObjRecursion's debug string contains \"X=>\", not a value the CSV expression evaluates to")
    @ParameterizedTest
    @Training(instruction = "does {{{a}}} match {{{b}}}?", output = "{{{matches}}}")
    @Training(instruction = "what is the result of {{{a}}}.is({{{b}}})?", output = "{{{matches}}}")
    @CsvSource(value = {
            "a                                                  % a                       % true",
            "1                                                  % 1.0                     % false",
            "[1,2,3]                                            % [1,2,3]                 % true",
            "[a=>1]                                             % [a=>1,b=>[c=>2,d=>5]]   % false",
            "[a=>1,b=>[c=>2,d=>5]]                              % [a=>1,b=>[c=>2,d=>5]]   % true",
            "[a=>1,b=>[c=>2,e=>3]]                              % [a=>1,b=>[c=>3,d=>5]]   % false",
            "[a=>1,b=>[2,3]]                                    % [a=>1,b=>[2,3,4]]       % false"
    }, delimiter = '%')
    public void testDiffRecRecursion(final String a, final String b, final boolean matches) {
        final Obj aobj = mParser.m_obj().parse(a).get();
        final Obj bobj = mParser.m_obj().parse(b).get();
        LOG.warn("testing match difference:\n%s", Poly.Helper.diffObjRecursion(aobj, bobj));
        if (matches)
            assertFalse(Poly.Helper.diffObjRecursion(aobj, bobj).toString().contains("X=>"));
        else
            assertTrue(Poly.Helper.diffObjRecursion(aobj, bobj).toString().contains("X=>"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            // A REC IS A POLYNOMIAL OF ARROWS (Marko, 2026-12-17: "single_polynomial -< a 'sum' of monomials >-
            // single_polynomial", in its own carrier): split expands a rec into its monomials, a rec of one arrow each,
            // and merge collects recs back into one, each key's values gathered. merge used to unroll a rec into rels
            "[a=>1,b=>2,c=>3].split()                                                    % {[a=>1],[b=>2],[c=>3]}",
            "[a=>1,b=>2].split()                                                         % {[a=>1],[b=>2]}",
            "[=>].split()                                                                % {,}",
            "[a=>[b=>1,c=>2]].split()                                                    % {[a=>[b=>1,c=>2]]}",
            "[a=>{1,2},b=>3]-<                                                           % {[a=>1],[a=>2],[b=>3]}",
            "[a=>1,b=>2].merge()                                                         % [a=>1,b=>2]",
            "{[a=>1],[a=>2],[b=>3]}>-                                                    % [a=>{1,2},b=>3]",
            "[a=>{1,2},b=>3].split().merge()                                             % [a=>{1,2},b=>3]",
            // read back, the rec is an lhs the compiler cannot see, and merge collects it all the same
            "pq -> [a=>{1,2},b=>3];*pq.split().merge()                                    % [a=>{1,2},b=>3]",
            // a rec's coefficient sits on each of its entries (Rec.elements), so the round trip keeps it there
            "{2}[a=>b].split().merge()                                                   % [a=>{2}b]",
            "{2}[a=>{b,c}].split().merge()                                               % [a=>{{2}b,{2}c}]",
            "{[a=>b],[a=>b],[c=>d]}>-                                                    % [a=>{2}b,c=>d]",
            "{2}[a=>b].split().merge().eq({2}[a=>b])                                     % true",
            // a control structure's answers collect into the function's one table
            "{-1,2,4}.-<[?>0 => 23, ?<=0 => 4]>-                                         % [-1=>4,2=>23,4=>23]",
    }, delimiter = '%')
    public void testMerge(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].dom()                                                      % {a,b,c}",
            "[a=>1,b=>2].dom()                                                           % {a,b}",
            "[=>].dom()                                                                  % {,}",
            "[x=>10,y=>20,z=>30].dom()                                                   % {x,y,z}",
    }, delimiter = '%')
    public void testDom(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].rng()                                                      % {1,2,3}",
            "[a=>1,b=>2].rng()                                                           % {1,2}",
            "[=>].rng()                                                                  % {,}",
            "[x=>10,y=>20,z=>30].rng()                                                   % {10,20,30}",
            "[a=>[b=>1],c=>[d=>2]].rng()                                                 % {[b=>1],[d=>2]}",
    }, delimiter = '%')
    public void testRng(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2].plus([c=>3])                                                    % [a=>1,b=>2,c=>3]",
            "[a=>1,b=>2].plus([b=>3,c=>4])                                               % [a=>1,b=>{2,3},c=>4]",
            "[a=>1].plus([a=>2])                                                         % [a=>{1,2}]",
            "[=>].plus([a=>1])                                                           % [a=>1]",
            "[a=>1].plus([=>])                                                           % [a=>1]",
            "[=>].plus([=>])                                                             % [=>]",
    }, delimiter = '%')
    public void testPlus(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3]-<.count()                                                    % 3",
            "[a=>1,b=>2]-<.count()                                                         % 2",
            "[a=>1].count()                                                                % 1",
            "[=>]-<.count()                                                                % 0",
            "[a=>[b=>1,c=>2],d=>3]-<.count()                                               % 2",
    }, delimiter = '%')
    public void testCount(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(reason = "the rows after the self-contained selects dereference *x and *y, seeded by @TestData and not built by the row; one template must render every row")
    @ParameterizedTest
    @Training(instruction = "given {{{@TestData}}}, what is the result of the mtron expression {{{code}}}?", output = "{{{expected}}}")
    @TestData(value = {
            "x -> [address/home/city=>\"santa fe\",address/work/city=>\"nomansland\"]",
            "y -> [address/home/city=>\"santa fe\",address/work/city=>\"santa fe\"]"})
    //  "y -> [address/home/city=>\"santa fe\",address/work/city=>>>(address/home/city)]"})
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].select([a=>_,b=>_])                                          % [a=>1,b=>2]",
            "[a=>1,b=>2,c=>3].select([a=>_])                                               % [a=>1]",
            "[a=>1,b=>2,c=>3].select([d=>_])                                               % noobj",
            "[a=>1,b=>2,c=>3].select([a=>_,d=>_])                                          % [a=>1]",
            "*x==address/home/city                                                         % \"santa fe\"",
            "*x==address/work/city                                                         % \"nomansland\"",
            "*x==<address/+/city>                                                          % {\"nomansland\",\"santa fe\"}",
            "*x==<address/+/city/>                                                         % {address/home/city=>\"santa fe\",address/work/city=>\"nomansland\"}",
            "*x==<address/+/#/>                                                            % {address/home/city=>\"santa fe\",address/work/city=>\"nomansland\"}",
            "*x==#/                                                                        % {address/home/city=>\"santa fe\",address/work/city=>\"nomansland\"}",
            "*x==[address/+/city=>_]                                                  % [address/+/city=>{\"nomansland\",\"santa fe\"}]",
            "*x==[address/+/+=>_]                                                     % [address/+/+=>{\"nomansland\",\"santa fe\"}]",
            "*x==[address/#=>_]                                                       % [address/#=>{\"nomansland\",\"santa fe\"}]",
            "*x==[#=>_]                                                               % [#=>{\"nomansland\",\"santa fe\"}]",
            "*x==[address/+/city/=>_]                                                 % [address/+/city/=>{(address/work/city=>\"nomansland\"),(address/home/city=>\"santa fe\")}]",
            "*x==[<address/work/city/../../home/city>=>_].rng()                       % \"santa fe\"",
            "*x==[<address/work/home/../../work/city>=>_]>>                           % \"nomansland\"",
            "*x==[<address/work/city/../../+/city>=>_]>>                              % {\"nomansland\",\"santa fe\"}",
            "*x==[<address/work/city/../../+/city/../../../#>=>_]>>                   % {\"nomansland\",\"santa fe\"}",
            "*y==address/work/city                                                         % \"santa fe\""
    }, delimiter = '%')
    public void testSelect(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(reason = "every row reads *x, whose fan-out world is seeded by @TestData, so no row is a self-contained expression->value pair")
    @ParameterizedTest
    @Training(instruction = "given {{{@TestData}}}, what is the result of the mtron expression {{{code}}}?", output = "{{{expected}}}")
    @TestData(value = {
            "x -> [a => [b => {!*y,!*z}]]",
            "y -> [c => [d => [1,2,3]]]",
            "z -> [c => [d => [4,5,[e,f,g]]]]"})
    @CsvSource(value = {
            // Inter-poly path traversal with objs fan-out at b
            "*x/a/b/c/d/0                                                                   % {1,4}",
            "*x/a/b/c/d/2                                                                   % {3,[e,f,g]}",
            "*x/a/b/c/d                                                                     % {[1,2,3],[4,5,[e,f,g]]}",
            // a key's recs are one rec (Marko, 2026-11-25, "keep the sum"), so the two recs read at c add into one,
            // while the step traversal maps over the fan-out one obj at a time
            "*x/a/b/c                                                                       % [d=>{[1,2,3],[4,5,[e,f,g]]}]",
            "*x>>a>>b>>c                                                                    % {[d=>[1,2,3]],[d=>[4,5,[e,f,g]]]}",
            // Step-traversal equivalent
            "*x==a==b==c==d==0                                                              % {1,4}",
            "*x==a/b/c/d==0                                                                 % {1,4}",
            "*x==a/b/c/d/0                                                                  % {1,4}",
            "*x==a/b==c/d==0                                                                % {1,4}",
            "*x>>a>>b>>c>>d>>2                                                              % {3,[e,f,g]}",
            "*x>>a>>b>>c>>d>>2>>0                                                           % e",
    }, delimiter = '%')
    public void testInterPolyTraversal(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData(value = {"zeta -> 7"})
    @CsvSource(value = {
            // a ..-led !* is relative to the reference: the first .. leaves its own key, so it reads the poly holding it
            "[b=>2,c=>!*<../b>]>>c                              % 2",
            "[a=>[b=>2,c=>!*<../b>]]>>a>>c                      % 2",
            "[a=>[b=>2,c=>!*<../b>]]>>a/c                       % 2",
            "[a=>[b=>2,c=>!*<../b>]]>>a>>c.plus(4)              % 6",
            "[a=>[b=>[d=>5],c=>!*<../b/d>]]>>a>>c               % 5",
            "[a=>1,b=>!*<../a>,c=>!*<../b>]>>c                    % 1",
            "{2}[b=>2,c=>!*<../b>]>>b                           % {2}2",
            "{2}[b=>2,c=>!*<../b>]>>c                           % {2}2",
            "[b=>2,c=>!*<../nope>]>>c                           % noobj",
            // ! is eager, so a code headed by an auto fires on access: the dereference, then the rest of the code
            "[a=>[b=>2,c=>!*<../b>.plus(4)]]>>a>>c              % 6",
            "[a=>[b=>2,c=>!*<../b> + 4]]>>a>>c                  % 6",
            "[b=>2,c=>!(>>b).plus(4)]>>c                        % 6",
            // a bare .. is the holder, so a poly can refer to itself: each read fires one reference
            "[b=>2,me=>!*<..>]>>me>>b                           % 2",
            "[b=>2,me=>!*<..>]>>me>>me>>me>>b                   % 2",
            // a holder's auto code reaches its siblings too: an auto applies to the poly holding it
            "[b=>2,c=>!(>>b.plus(4))]>>c                      % 6",
            "[a=>[b=>2,c=>!(>>b.plus(4))]]>>a>>c              % 6",
            // a relative uri without .. names a machine variable
            "[zeta=>2,c=>!*zeta]>>c                           % 7",
    }, delimiter = '%')
    public void testIntraPolyReference(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].sum()                                                      % [a=>1,b=>2,c=>3]",
            "{[a=>1],[b=>2]}.sum()                                                       % [a=>1,b=>2]",
            "{[a=>1],[a=>2]}.sum()                                                       % [a=>{1,2}]",
            "{[a=>1],[a=>2],[a=>3,b=>4]}.sum()                                           % [a=>{1,2,3},b=>4]",
            "{[a=>1,b=>2],[c=>3,d=>4]}.sum()                                             % [a=>1,b=>2,c=>3,d=>4]",
            // a bulked rec is the copies it stands for: its coefficient is read into every value it holds
            "[a=>2]-<[_,_]>-.sum()                                                       % [a=>{2}2]",
            "[a=>2]-<[_,_,_]>-.sum()                                                     % [a=>{3}2]",
            "[a=>1,b=>2]-<[_,_]>-.sum()                                                  % [a=>{2}1,b=>{2}2]",
            "{[a=>1],[a=>1],[a=>2]}.sum()                                                % [a=>{1,1,2}]",
            "{[a=>{2}1],[a=>{2}1]}.sum()                                                 % [a=>{4}1]",
            "[a=>2]-<[_,_]>-.sum()==[_=>sum()]                                           % [a=>4]",
            // ... all the way down, so a bulked fold is the deep merge of its copies
            "[a=>[b=>2]]-<[_,_]>-.sum()                                                  % [a=>[b=>{2}2]]",
            "[a=>[b=>2]]-<[_,_]>-.sum()                                                  % [a=>[b=>2]]+[a=>[b=>2]]",
            "{[a=>[b=>1]],[a=>[b=>1]],[a=>[c=>2]]}.sum()                                 % [a=>[b=>{2}1,c=>2]]",
            "[a=>[b=>[c=>1]],d=>3]-<[_,_]>-.sum()                                        % [a=>[b=>[c=>{2}1]],d=>{2}3]",
            "[a=>[b=>[c=>1]],d=>3]-<[_,_,_]>-.sum()                                      % [a=>[b=>[c=>1]],d=>3]+[a=>[b=>[c=>1]],d=>3]+[a=>[b=>[c=>1]],d=>3]",
            // a lst is an atom of the merge: colliding lsts bag whole, and a bulked lst is its copies in the bag
            "{[a=>[1,2,3]],[a=>[2,3]],[a=>[1,2,3]]}.sum()                                % [a=>{[1,2,3],[2,3],[1,2,3]}]",
            "[a=>[1,2]]-<[_,_]>-.sum()                                                   % [a=>{2}[1,2]]",
            "[a=>[1,2]]-<[_,_]>-.sum()                                                   % [a=>[1,2]]+[a=>[1,2]]",
            "[a=>[b=>[1,2]]]-<[_,_]>-.sum()                                              % [a=>[b=>{2}[1,2]]]",
    }, delimiter = '%')
    public void testSum(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "does {{{record}}} match {{{type}}}?",
            input = "{{{record}}}.isa({{{type}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3]                            % rec::T                       % true",
            //"[a=>1]                                      % rec[uri=>int]::T             % true",
            //"[a=>1,b=>2,c=>3]                            % rec[uri=>int]::T             % true",
            //"[=>]                                        % rec[#{?}=>#{?}]::T           % true",
            //"[a=>1]                                      % rec[#{?}=>#{?}]::T           % true",
            //"[a=>1]                                      % rec[uri=>#]::T               % true"
    }, delimiter = '%')
    public void testPoly(final String record, final String type, final boolean matches) {
        final Type t = ObjmtronSerializer.parse(type);
        LOG.debug("%s", t);
        AbstractMetatronTest.checkMatches(LOG, record, type, matches);
    }

    /**
     * A FIBERED REC VALUE IS ACCEPTED WHERE ITS BASE OR THE OBJECT AT ONE OF ITS FIBERS IS. A value typed
     * {@code person[role]} holding a ninja at {@code role} is acceptable wherever {@code ninja::T} or
     * {@code person::T} is expected, and nowhere else ({@code guru::T} rejects it). An absent fiber is no object, so
     * it is not accepted where an optional type ({@code ninja{?}::T}) is expected. The type-level counterpart is
     * {@code TypeTest.testFiberedRecIsAcceptedWhereAFiberIs}, and a bracket on an instance of a declaration that
     * names no fiber ({@code drifter}) is an error.
     */
    @Training.SkipTraining(reason = "the person/drifter/ninja declarations are seeded by @TestData, and the ERROR row expects the value's bracket itself to fail")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[role]::T[?[name=>?str::T,age=>?int::T,role=>?rec::T]]@person",
            "drifter -> rec::T[?[name=>?str::T,age=>?int::T]]@drifter",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
    })
    @CsvSource(value = {
            // value                                                                     % type          % matches
            "person[role]::[name=>'marko',age=>29,role=>ninja::[name=>'dark_assassin']]  % ninja::T      % true",
            "person[role]::[name=>'marko',age=>29,role=>ninja::[name=>'dark_assassin']]  % person::T     % true",
            "person[role]::[name=>'marko',age=>29,role=>ninja::[name=>'dark_assassin']]  % guru::T       % false",
            // ---- an absent fiber is no object: it does not answer an optional type ----
            "person[role]::[name=>'marko',age=>29]                                       % ninja{?}::T   % false",
            // ---- a bracket entry types a fiber, and drifter names none ----
            "drifter[ninja]::[name=>'marko',age=>29]                                      % ninja::T      % <ERROR>",
    }, delimiter = '%')
    public void testFiberedRecValueIsAcceptedWhereAFiberIs(final String value, final String type, final String matches) {
        if (matches.trim().equals("<ERROR>"))
            checkCodeParseApply(LOG, value, matches);
        else
            checkMatches(LOG, value, type, Boolean.parseBoolean(matches.trim()));
    }

    /**
     * A PREDICATED TYPE IS ASKED OF THE OBJECT AT THE FIBER. {@code person[role]} gives its {@code role} fiber a
     * ninja, so a value is acceptable where {@code ninja::T[?[name=>str::T]]} is expected when {@code wrapper>>role}
     * passes that predicate. The wrapper below declares only {@code role} and carries no {@code name} of its own:
     * <pre>
     * person[role]::[role=>ninja::[name=>'dark_assassin']]   1   the ninja at `role` has the name
     * person[role]::[role=>[name=>7]]                        0   the fiber value's name is an int, not a str
     * person[role]::[role=>[age=>29]]                        0   the fiber value has no name at all
     * </pre>
     * A predicate-free type ({@code spectre -> rec::T@spectre}) asks nothing of the structure, so any rec at the fiber
     * answers it.
     */
    @Training.SkipTraining(reason = "type acceptance is asserted against the person/ninja/baker/spectre declarations seeded by @TestData, which the row input does not construct")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[role]::T[?[role=>rec::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T[?[name=>str::T]]@ninja",
            "baker -> noobj",
            "baker -> rec::T[?[name=>int::T]]@baker",
            "spectre -> rec::T@spectre",
    })
    @CsvSource(value = {
            // value                                                         % type        % matches
            // ---- the object at the fiber passes the predicate; the wrapper carries none of its structure ----
            "person[role]::[role=>ninja::[name=>'dark_assassin']]            % ninja::T    % true",
            // ---- ...and the wrapper is a person ----
            "person[role]::[role=>ninja::[name=>'dark_assassin']]            % person::T   % true",
            // ---- a wrapper that also carries the field is still the same answer ----
            "person[role]::[name=>'marko',role=>ninja::[name=>'dark_assassin']] % ninja::T % true",
            // ---- the object at the fiber has an int name: it is not a ninja ----
            "person[role]::[role=>[name=>7]]                                 % ninja::T    % false",
            // ---- the object at the fiber has no name: it is not a ninja ----
            "person[role]::[role=>[age=>29]]                                 % ninja::T    % false",
            // ---- the object at the fiber has a str name, and a baker's name is an int ----
            "person[role]::[role=>[name=>'dark_assassin']]                   % baker::T    % false",
            // ---- a type no fiber holds is not accepted ----
            "person[role]::[role=>ninja::[name=>'dark_assassin']]            % guru::T     % false",
            // ---- a predicate-free type asks nothing of the structure ----
            "person[role]::[role=>[name=>7]]                               % spectre::T  % true",
    }, delimiter = '%', quoteCharacter = '~')
    public void testPredicatedTypeIsAskedOfTheFiberValue(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * THE REC POLY NAMES ITS DECLARED FIELDS. {@code rec[k1,k2]} declares the keys {@code k1} and {@code k2}, so a
     * literal carrying only {@code k1} fails its type while one carrying both passes. A missing key still READS
     * as {@code noobj} — the last row is that read, not a type test — which is exactly why a declared field cannot
     * be silent. Absence is legal only where the field's coefficient admits zero ({@code rec[{?}k,j]}).
     */
    @Training(
            instruction = "does {{{code}}} carry the fields its rec poly declares?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // a declared field at coefficient one is required: k2 is declared and absent
            "rec[k1,k2]::[k1=>a]                                     % <ERROR>",
            // ... carried, the literal is accepted
            "rec[k1,k2]::[k1=>a,k2=>b]                               % rec[k1,k2]::[k1=>a,k2=>b]",
            // the failure is per field: the middle of three is the absent one
            "rec[k1,k2,k3]::[k1=>a,k3=>c]                            % <ERROR>",
            // a field whose own coefficient admits zero ({?}) may be absent
            "rec[{?}k1,k2,k3]::[k2=>b,k3=>c]                         % rec[{?}k1,k2,k3]::[k2=>b,k3=>c]",
            // an absent key still READS as noobj: the read is untouched, only the type test judges absence
            "[k1=>a]>>k2                                             % noobj",
            // ... and that holds for an accepted literal reading a key its declaration never named
            "rec[k1,k2]::[k1=>a,k2=>b]>>k3                           % noobj",
            // a field may be an authority, a key with no data segment, present and read as any other field
            "rec[//1,//2]::[//1=>1,//2=>2]                           % rec[//1,//2]::[//1=>1,//2=>2]",
            "rec[//1,//2]::[//1=>1]                                  % <ERROR>",
            "rec[//1,//2]::[//1=>1,//2=>2] >> //2                    % 2",
            // ... and a field that is a pattern of hosts is present wherever a key matches it
            "rec[//+]::[//1=>1,//2=>2]                               % rec[//+]::[//1=>1,//2=>2]",
            "rec[//+]::[//1=>1,//2=>2] >> //+                        % {1,2}",
            "rec[//+]::[a=>1]                                        % <ERROR>",
    }, delimiter = '%')
    public void testRecPolyDeclaredFields(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @Training(instruction = "does {{{record}}} match {{{type}}}?", output = "{{{matches}}}")
    @CsvSource(value = {
            "[a=>1]                                      % rec[#=>#]::T                 % true",
            "[a=>1]                                      % rec[int=>int]::T             % false",
            "[a=>1]                                      % rec[#=>int]::T               % true",
    }, delimiter = '%')
    @Disabled("rec[#=>#] / rec[int=>int] / rec[#=>int] are keyed polys — a category error since the poly ruling (poly types parameter positions: lst indices, rec fields, rel vertices, object instantiation). Re-express against a fibered declaration whose predicate types each field.")
    public void testKeyedPolyTypeMatching(final String record, final String type, final boolean matches) {
        final Type t = ObjmtronSerializer.parse(type);
        LOG.debug("%s", t);
        AbstractMetatronTest.checkMatches(LOG, record, type, matches);
    }

    @Training.SkipTraining(reason = "the later rows dereference !*xyz, seeded by @TestData, so the self-contained original>>=update rows cannot be isolated under one template")
    @ParameterizedTest
    @TestData(value = {"xyz -> [x=>[y=>1,z=>2]]@xyz"})
    @Training(instruction = "given {{{@TestData}}}, what is the result of {{{original}}}>>={{{update}}}?", output = "{{{expected}}}")
    @CsvSource(value = {
            "[a=>1,b=>2]                            % [a=>3]                %  [a=>3,b=>2]",
            "[a=>1,b=>2]                            % [a=>+3]               %  [a=>4,b=>2]",
            "[a=>1,b=>2]                            % [a=>+7,b=>+1]         %  [a=>8,b=>3]",
            "[a=>1,b=>[c=>3]]                       % [a=>+2,b=>[c=>+10]]   %  [a=>3,b=>[c=>13]]",
            "[a=>1,b=>[c=>3]]                       % [b=>_]                %  [a=>1,b=>[c=>3]]",
            "[a=>1,b=>[c=>3]]                       % [b=>3]                %  [a=>1,b=>3]",
            "[a=>1,b=>[c=>3]]                       % [b=>[c=>[d=>e]]]      %  [a=>1,b=>[c=>[d=>e]]]",
            "[a=>!*xyz]                             % [a=>_]                %  [a=>[x=>[y=>1,z=>2]]]",
            "[a=>1,b=>[c=>!*xyz]]                   % [b=>_]                %  [a=>1,b=>[c=>!*xyz]]",
            "[a=>1,b=>[c=>!*xyz]]                   % [b=>[c=>2]]           %  [a=>1,b=>[c=>2]]",
            // TODO: equality issue    "[a=>1,b=>[c=>!*xyz]]                   % [a=>1,b=>[c=>^*]]     %  [a=>1,b=>[c=>!*xyz]]",
            // "[a=>1,b=>[c=>!*xyz]]                   % [b=>[c=>[!*xyz]]]     %  [a=>1,[b=>[c=>[!*xyz]]]]",
            "[a=>1,b=>[c=>2]]                       % [b=>[c=>[!*xyz]]]     %  [a=>1,b=>[c=>[!*xyz]]]",
            "[a=>1,b=>[c=>2]]                       % [b=>[c=>!*xyz]]       %  [a=>1,b=>[c=>[x=>[y=>1,z=>2]]]]",
            "[a=>1,b=>[c=>[1,2,3]]]                 % [b=>[c=>[2,_,_]]]     %  [a=>1,b=>[c=>[2,2,3]]]",
            "[a=>1,b=>[c=>[1,2,3]]]                 % [b=>[c=>[2,+23,+2]]]  %  [a=>1,b=>[c=>[2,25,5]]]",
            "[a=>1,b=>[c=>[1,!*xyz,3]]]             % [b=>[c=>[2,_,+2]]]     %  [a=>1,b=>[c=>[2,[x=>[y=>1,z=>2]],5]]]",
            "[a=>1,b=>[c=>[1,!*xyz,3]]]             % [b=>[c=>[2,7,+2]]]     %  [a=>1,b=>[c=>[2,7,5]]]",
            "[a=>1,b=>[c=>[1,_,3]]]                 % [b=>[c=>[2,!*xyz,+2]]] %  [a=>1,b=>[c=>[2,[x=>[y=>1,z=>2]],5]]]",
            // "[a=>1,b=>[c=>3]]                       % [b=>noobj]            %  [a=>1]"
    }, delimiter = '%')
    public void testUpdate(final String original, final String update, final String expected) {
        final Rec originalRec = ObjmtronSerializer.parse(original);
        final Rec updateRec = ObjmtronSerializer.parse(update);
        final Rec expectedRec = ObjmtronSerializer.parse(expected);
        final Rec actualRec = update_(updateRec).apply(originalRec).as();
        AbstractMetatronTest.checkEquality(LOG, expectedRec, actualRec, true);
    }

    // =========================================================================
    //  Algebraic Operator Matrix — in-memory rec operations (no spaces)
    // =========================================================================

    // ── + (PLUS) ── structural merge, never computes ──

    @ParameterizedTest
    @CsvSource(value = {
            // overlap: same-key same-type → Objs
            "[a=>1] + [a=>2]                                   % [a=>{1,2}]",
            "[a=>1] + [a=>1]                                   % [a=>{1,1}]",
            // overlap: same-key diff-type → Objs (instruction computed)
            "[a=>1] + [a=>+3]                                  % [a=>{1,plus(3)}]",
            "[a=>1] + [a=>_]                                   % [a=>{1,id()}]",
            "[a=>1]>>=[a=>+3]                                  % [a=>4]",
            "[a=>1]>>=[a=>_]                                   % [a=>1]",
            "[a=>1]>>=+[a=>+3]                                 % [a=>{1,plus(3)}]",
            "[a=>1]>>=+[a=>_]                                  % [a=>{1,id()}]",
            // overlap: Objs + Objs → flat merge
            "[a=>{1,2}] + [a=>{3,4}]                           % [a=>{1,2,3,4}]",
            "[a=>{1}] + [a=>{2,3}]                             % [a=>{1,2,3}]",
            // no overlap → field-add
            "[a=>1] + [b=>2]                                   % [a=>1,b=>2]",
            "[a=>1,b=>2] + [c=>3,d=>4]                         % [a=>1,b=>2,c=>3,d=>4]",
            // mix overlap + new fields
            "[a=>1,b=>2] + [b=>3,c=>4]                         % [a=>1,b=>{2,3},c=>4]",
            "[a=>1,b=>2] + [a=>3,c=>4]                         % [a=>{1,3},b=>2,c=>4]",
            // empty recs
            "[=>] + [a=>1]                                     % [a=>1]",
            "[a=>1] + [=>]                                     % [a=>1]",
            "[=>] + [=>]                                       % [=>]",
            // nested recs — deep structural merge (recursion into sub-recs)
            "[a=>[b=>1]] + [a=>[c=>2]]                         % [a=>[b=>1,c=>2]]",
            "[a=>[b=>1,c=>2]] + [a=>[b=>3]]                    % [a=>[b=>{1,3},c=>2]]",
            // an empty sub-rec holds no traversal, so the merge stores none, at any depth and from a bag, whether copies
            // cancelled it or it arrived empty (Marko: maintaining associativity is key); a literal keeps it until
            // its first merge
            "[a=>[b=>1]] - [a=>[b=>1]]                         % [=>]",
            "[a=>[b=>1]].plus([a=>[b=>1]].neg())               % [=>]",
            "[a=>[b=>1,c=>2]] - [a=>[b=>1]]                    % [a=>[c=>2]]",
            "[a=>[b=>[c=>1]],d=>2] - [a=>[b=>[c=>1]]]          % [d=>2]",
            "[a=>[=>]] + [b=>1]                                % [b=>1]",
            "[a=>[b=>[=>]]] + [c=>1]                           % [c=>1]",
            "[a=>[b=>[=>],d=>2]] + [c=>1]                      % [a=>[d=>2],c=>1]",
            "[a=>{1,[=>]}] + [c=>2]                            % [a=>1,c=>2]",
            // ... but the unit law rewrites x + [=>] to x before any merge runs, so the literal keeps it there, and
            // x * [_=>_] to x before any join runs (mul_monoid), while Rec.mult answers the normal form, [=>]
            "[a=>[=>]] + [=>]                                  % [a=>[=>]]",
            "[a=>[=>]] * [_=>_]                                % [a=>[=>]]",
            "[a=>[=>]]                                         % [a=>[=>]]",
            "[a=>[=>]].plus([a=>[b=>1]]).plus([a=>[b=>1]].neg())   % [=>]",
            "[a=>[=>]].plus([a=>[=>]]).plus([a=>[=>]].neg())       % [=>]",
            // a key's recs are one rec: a rec arriving at a bag merges with the rec the bag holds
            "[a=>1].plus([a=>[b=>1]]).plus([a=>[c=>2]])            % [a=>{1,[b=>1,c=>2]}]",
            "[a=>[b=>1],a=>[c=>2]] + [d=>1]                        % [a=>[b=>1,c=>2],d=>1]",
            // a key's rels of one root are one rel: => is bilinear, so their tails merge below the root, at any depth,
            // however bracketed, and tails that cancel leave nothing (Marko, 2026-12-04)
            "[a=>(b=>c)] + [a=>(b=>d)]                             % [a=>(b=>{c,d})]",
            "[a=>(b=>(c=>x))] + [a=>(b=>(c=>y))]                   % [a=>(b=>(c=>{x,y}))]",
            "[a=>(b=>c)] + ([a=>(b=>d)] + [a=>(b=>e)])             % [a=>(b=>{c,d,e})]",
            "[a=>(b=>c)].plus([a=>(b=>d)]).plus([a=>(b=>e)])       % [a=>(b=>{c,d,e})]",
            // a lone traversal keeps its point on its outermost range; coupled, the point moves onto its tip
            "[a=>(b=>c)] + [a=>(b=>c)]                             % [a=>{2}(b=>c)]",
            "[a=>{2}(b=>c)] + [d=>1]                               % [a=>{2}(b=>c),d=>1]",
            "[a=>{2}(b=>c)] - [a=>(b=>c)] - [a=>(b=>c)]            % [=>]",
            "[a=>{2}(b=>c)] + [a=>(b=>d)] - [a=>(b=>c)]            % [a=>(b=>{c,d})]",
            "[a=>{2}(b=>c)] + [a=>(b=>d)] - [a=>(b=>d)]            % [a=>{2}(b=>c)]",
            "[a=>{(b=>c),{2}(e=>f)}] + [a=>(b=>d)]                 % [a=>{(b=>{c,d}),{2}(e=>f)}]",
            "[a=>(b=>{c,d})] - [a=>(b=>{2}c)]                      % [a=>(b=>{{-1}c,d})]",
            // a bag is signed: a point the difference leaves negative stays, and adding it back is the group law
            // (Marko, 2026-12-04: neg is {-1}<={1}, a bag of any sign #{**})
            "[a=>1] - [a=>{2}1]                                    % [a=>{-1}1]",
            "[a=>{1,2}] - [a=>{3}1]                                % [a=>{{-2}1,2}]",
            "[a=>{{-2}1,2}] + [a=>{2}1]                            % [a=>2]",
            "[a=>1] - [a=>{2}1] + [a=>{2}1]                        % [a=>1]",
            "[a=>{1,2}] - [a=>{3}1] - [a=>2] + [a=>{3}1]           % [a=>1]",
            "[a=>(b=>c)] - [a=>(b=>{2}c)]                          % [a=>{-1}(b=>c)]",
            "[a=>{2}(b=>c)] + [a=>(b=>d)]                          % [a=>(b=>{{2}c,d})]",
            "[a=>(b=>{c,d})] - [a=>(b=>c)]                         % [a=>(b=>d)]",
            "[a=>(b=>c)] - [a=>(b=>c)]                             % [=>]",
            "[a=>(b=>c)] + [a=>(b=>d)] - [a=>(b=>{c,d})]           % [=>]",
            "[a=>(b=>c)] + [a=>(e=>d)]                             % [a=>{(b=>c),(e=>d)}]",
            "[a=>({b,e}=>c)] + [a=>(b=>d)]                         % [a=>{(b=>{c,d}),(e=>c)}]",
            "[a=>(b=>c)] + [a=>1] + [a=>(b=>d)]                    % [a=>{1,(b=>{c,d})}]",
            "[a=>(b=>[x=>1])] + [a=>(b=>[x=>2])]                   % [a=>(b=>[x=>{1,2}])]",
            // multi-key
            "[a=>1] + [b=>2] + [c=>3]                          % [a=>1,b=>2,c=>3]",
            // wildcard key _ (doesn't match any literal key → added as new field)
            "[a=>1,b=>2,c=>3] + [_=>+2]                        % [a=>1,b=>2,c=>3,id()=>plus(2)]",
            // ── deep nesting ──
            "[a=>[b=>1]] + [a=>[b=>2]]                         % [a=>[b=>{1,2}]]",
            "[a=>[b=>[c=>1,d=>2]]] + [a=>[b=>[e=>3]]]           % [a=>[b=>[c=>1,d=>2,e=>3]]]",
            "[a=>[b=>[c=>1]]] + [a=>[b=>[c=>2]]]                % [a=>[b=>[c=>{1,2}]]]",
            "[a=>[b=>1,c=>2]] + [a=>[b=>3,d=>4]]               % [a=>[b=>{1,3},c=>2,d=>4]]",
            "[a=>[b=>1]] + [a=>[b=>+2]]                         % [a=>[b=>{1,plus(2)}]]",
            // ── coefficients ── a rec is one rec, its coefficient its monomials', {c}[x=>y,w=>z] = [x=>{c}y,w=>{c}z]
            // (Marko, 2026-12-18), so a counted rec adds the argument once, and two equal records are one counted rec;
            // the sum takes one rec at a time, so a stream of records adds it to each. A coefficient the merge
            // multiplies is read into what it holds; a value nothing multiplies is kept as it is, from either side
            "[a=>1]-<[_,_]>-.plus([b=>2])                       % [a=>{2}1,b=>2]",
            "{2}[a=>b].plus([b=>c]).plus([c=>d])                % [a=>{2}b,b=>c,c=>d]",
            "{[a=>b],[a=>b]}.plus([b=>c])                       % [a=>{2}b,b=>c]",
            "{[a=>1],[b=>2]}.plus([c=>3])                       % {[a=>1,c=>3],[b=>2,c=>3]}",
            "[a=>b].plus([a=>b])                                % [a=>{2}b]",
            "{2}[a=>b].plus([c=>d])                             % [a=>{2}b,c=>d]",
            "{3}[a=>1].minus([a=>1])                            % [a=>{2}1]",
            "[a=>{2}1] + [a=>1]                                 % [a=>{3}1]",
            "[a=>1] + [a=>{2}1]                                 % [a=>{3}1]",
            "[a=>{2}[b=>1]] + [a=>[b=>2]]                       % [a=>[b=>{1,1,2}]]",
            "[a=>[b=>2]] + [a=>{2}[b=>1]]                       % [a=>[b=>{2,1,1}]]",
            "[a=>{2}[b=>1]] + [c=>3]                            % [a=>[b=>{2}1],c=>3]",
            "[c=>3] + [a=>{2}[b=>1]]                            % [c=>3,a=>[b=>{2}1]]",
            // a lst is an atom of the merge: colliding lsts make a bag of lsts, each kept whole -- concatenating them
            // is a select's * ([a=>[1,2,3]]==[a=>_ * [2,3]]), said by the expression, while a select's + is the lst's sum
            "[a=>[1,2,3]] + [a=>[2,3]] + [a=>[1,2,3]]           % [a=>{[1,2,3],[2,3],[1,2,3]}]",
            "[a=>[1,2,3]] + [a=>[2,3]]                          % [a=>{[1,2,3],[2,3]}]",
            "[a=>[b=>[1]]] + [a=>[b=>[2],c=>[3]]]               % [a=>[b=>{[1],[2]},c=>[3]]]",
            "[a=>[1,2,3]]==[a=>_ * [2,3]]                       % [a=>[1,2,3,2,3]]",
            "[a=>[1,2,3]]==[a=>+[2,3]]                          % [a=>[{[,],1},2,3]]",
    }, delimiter = '%')
    public void testRecPlus(final String expression, final String expected) {
        final Obj result = ObjmtronSerializer.parse(expression).apply();
        final Obj expectedObj = ObjmtronSerializer.parse(expected);
        assertEquals(expectedObj, result, expression);
    }

    // ── == (SELECT) ── matches keys in BOTH LHS and RHS, replaces values,
    // drops LHS-only keys, drops RHS-only keys, returns noobj when nothing matches.
    // RHS values that are instructions compute against the LHS value.

    @ParameterizedTest
    @CsvSource(value = {
            // literal match → value replaced with RHS value
            "[a=>1] == [a=>1]                                  % [a=>1]",
            "[a=>1] == [a=>2]                                  % [a=>2]",
            "[a=>1,b=>2] == [a=>1]                             % [a=>1]",
            // instruction on matching field → computes
            "[a=>1] == [a=>+3]                                 % [a=>4]",
            "[a=>1] == [a=>+1]                                 % [a=>2]",
            // wildcard key _ matches all → instruction on every field
            "[a=>1] == [_=>+2]                                 % [a=>3]",
            "[a=>1,b=>2,c=>3] == [_=>+1]                       % [a=>2,b=>3,c=>4]",
            "[a=>1,b=>2,c=>3] == [_=>+2]                       % [a=>3,b=>4,c=>5]",
            // no matching keys → noobj
            "[a=>1] == [b=>2]                                  % noobj",
            "[a=>1,b=>2] == [c=>3]                             % noobj",
            "[=>] == [a=>1]                                    % noobj",
            "[a=>1] == [=>]                                    % noobj",
            // partial match (LHS-only keys dropped)
            "[a=>1,b=>2,c=>3] == [a=>+1,c=>+10]                % [a=>2,c=>13]",
            // nested SELECT: LHS-only keys dropped at each level
            "[a=>[b=>1,c=>2]] == [a=>[b=>+1]]                  % [a=>[b=>2]]",
            "[a=>[b=>1,c=>[d=>2]]] == [a=>[c=>[d=>+3]]]         % [a=>[c=>[d=>5]]]",
            // string compute
            "[a=>'hello'] == [a=>+' world']                    % [a=>'hello world']",
            // ── deep nesting ──
            "[a=>[b=>[c=>1,d=>2]]] == [a=>[b=>[c=>+1]]]         % [a=>[b=>[c=>2]]]",
            "[a=>[b=>[c=>1,d=>2]]] == [a=>[b=>[c=>+1,d=>+10]]]   % [a=>[b=>[c=>2,d=>12]]]",
            "[a=>[b=>[c=>1]]] == [a=>[b=>[c=>_]]]                % [a=>[b=>[c=>1]]]",
            // wildcard at depth
            "[a=>[b=>1,c=>2]] == [a=>[_=>+1]]                   % [a=>[b=>2,c=>3]]",
    }, delimiter = '%')
    public void testRecSelect(final String expression, final String expected) {
        final Obj result = ObjmtronSerializer.parse(expression).apply();
        final Obj expectedObj = ObjmtronSerializer.parse(expected);
        assertEquals(expectedObj, result, expression);
    }

    // ── >>= (UPDATE) ── SELECT semantics, same as == for in-memory ──

    @ParameterizedTest(name = "[{index}] >>= : {0}  =>  {1}")
    @CsvSource(value = {
            // same as SELECT for matching fields
            "[a=>1] >>= [a=>+3]                                % [a=>4]",
            "[a=>1,b=>2] >>= [a=>+1]                           % [a=>2,b=>2]",
            "[a=>1,b=>2,c=>3] >>= [b=>+10]                     % [a=>1,b=>12,c=>3]",
            // RHS-only field dropped (SELECT semantics)
            "[a=>1] >>= [b=>2]                                 % [a=>1,b=>2]",
            "[a=>1,b=>2] >>= [c=>3]                            % [a=>1,b=>2,c=>3]",
            // + prefix on RHS → merge bypasses SELECT
            "[a=>1] >>= +[b=>2]                                % [a=>1,b=>2]",
            "[a=>0] >>= +[a=>1]                                % [a=>{0,1}]",
            "[a=>0,c=>3] >>= +[a=>1,b=>2]                      % [a=>{0,1},b=>2,c=>3]",
            // field delete via none
            "[a=>1,b=>2] >>= [a=>none]                         % [b=>2]",
            "[a=>1,b=>2] >>= [a=>none,b=>none]                 % [=>]",
            // no matching keys → no-op
            "[a=>1] >>= [b=>+1]                                % [a=>1]",
            "[a=>1] >>= [=>]                                   % [a=>1]",
            // nested update
            "[a=>[b=>0]] >>= [a=>[b=>+1]]                      % [a=>[b=>1]]",
            "[a=>[b=>0,c=>2]] >>= [a=>[b=>+1]]                 % [a=>[b=>1,c=>2]]",
            // nested + on sub-rec → merge at inner level
            "[a=>[c=>2]] >>= [a=>+[b=>65]]                      % [a=>[b=>65,c=>2]]",
            // + on sub-rec with overlapping key that's an instruction
            "[a=>[b=>0,c=>2]] >>= [a=>+[b=>+1]]                % [a=>[b=>{0,plus(1)},c=>2]]",
            "[a=>[b=>3,c=>2]] >>= [a=>[b=>+1]]                 % [a=>[b=>4,c=>2]]",
            // string compute
            "[a=>'hello'] >>= [a=>+' world']                   % [a=>'hello world']",
            "[a=>'hello'] >>= +[a=>' world']                   % [a=>{'hello',' world'}]",
            "[a=>'hello'] >>= +[a=>' world'] >>= [a=>sum()]    % [a=>'hello world']",
            // ── deep nesting ──
            "[a=>[b=>[c=>1,d=>2]]] >>= [a=>[b=>[c=>+1]]]         % [a=>[b=>[c=>2,d=>2]]]",
            "[a=>[b=>[c=>1,d=>2]]] >>= [a=>[b=>[c=>+1,d=>+10]]]  % [a=>[b=>[c=>2,d=>12]]]",
            "[a=>[b=>[c=>1,d=>2]]] >>= [a=>[b=>[e=>3]]]          % [a=>[b=>[c=>1,d=>2,e=>3]]]",
            "[a=>[b=>[c=>1]]] >>= [a=>+[b=>[e=>3]]]              % [a=>[b=>[c=>1,e=>3]]]",
            "[a=>[b=>[c=>1]]] >>= [a=>[b=>+[e=>3]]]              % [a=>[b=>[c=>1,e=>3]]]",
            // ── keys with a location, updated where they are read, hop by hop ──
            "[//a=>1,b=>2] >>= [//a=>+3]                         % [//a=>4,b=>2]",
            "[local=>1,//local=>2] >>= [_=>+10]                  % [local=>11,//local=>12]",
            "[//a=>1,b=>2] >>= [//a=>none]                       % [b=>2]",
            "[//a=>[b=>1]] >>= [//a/b=>+1]                       % [//a=>[b=>2]]",
            "[//a=>[//b=>[c=>1]]] >>= [//a//b/c=>+1]             % [//a=>[//b=>[c=>2]]]",
    }, delimiter = '%')
    public void testUpdateOperator(final String expression, final String expected) {
        final Obj result = ObjmtronSerializer.parse(expression).apply();
        final Obj expectedObj = ObjmtronSerializer.parse(expected);
        assertEquals(expectedObj, result, expression);
    }

    /**
     * A STORED REC'S SUM KEEPS ITS VID (2026-12-18): rec's sum takes one rec whole and keeps its vid, so an edit of a
     * stored rec writes back to its place.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "x -> [a=>1];@x >>= +[y=>1];*x            % [a=>1,y=>1]",
    })
    void anEditOfAStoredRecWritesBack(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // ── >- (MERGE) ── coalesces Objs into a poly, returns Objs if not coalescable

    @ParameterizedTest
    @CsvSource(value = {
            // merge coalesces objs — the result is an Objs, not an Lst — and recs into one rec (Marko, 2026-12-17)
            "{1,2} >-                                         % {1,2}",
            "{[a=>1],[b=>2]} >-                                % [a=>1,b=>2]",
            // empty
            "noobj >-                                          % noobj",
    }, delimiter = '%')
    public void testRecMerge(final String expression, final String expected) {
        final Obj result = ObjmtronSerializer.parse(expression).apply();
        final Obj expectedObj = ObjmtronSerializer.parse(expected);
        assertEquals(expectedObj, result, expression);
    }

    // ── -< (SPLIT) ──

    @ParameterizedTest
    @CsvSource(value = {
            // split applies branches independently
            "[a=>1,b=>2]-<[>>a,>>b]                            % [1,2]",
            "[a=>1,b=>2]-<{>>a,>>b}                            % {1,2}",
            "[a=>1,b=>2]-<[>>a.+1,>>b.+1]                      % [2,3]",
            "[a=>1,b=>2]-<{>>a.+1,>>b.+1}                      % {2,3}",
            // split nested branches
            "[a=>1,b=>[c=>3]]-<[>>a +1,>>b/c.+2]               % [2,5]",
            "[a=>1,b=>[c=>3]]-<[>>a +1,>>b>>c.+2]              % [2,5]",
            "[a=>1,b=>[c=>3]]-<[>>a +1,>>.>>.+2]              % [2,5]",
            "[a=>1,b=>[c=>3]]-<{>>a +1,>>b/c +2}               % {2,5}",
            // single branch
            "[a=>1]-<[>>a +1]                                   % [2]",
            "[a=>1]-<?lst[int]<=rec([>>a.+1])                   % [2]",
            "[a=>1]-<?lst[int{+}]<=rec([>>a.+1])                % [2]",
            "[a=>1]-<?lst[int{*}]<=rec([>>a.+1])                % [2]",
            "[a=>1]-<?lst[{0}int]<=rec([>>a.+1])                % <ERROR>",
            // "[a=>1]-<?int{*}<=rec({>>a.+1})                     % 2",
    }, delimiter = '%')
    public void testSplit(final String expression, final String expected) {
        final Obj result = ObjmtronSerializer.parse(expression).apply();
        final Obj expectedObj = ObjmtronSerializer.parse(expected);
        if (expected.equals("<ERROR>")) {
            assertTrue(result.isFail());
        } else
            assertEquals(expectedObj, result, expression);
    }

    // ── Combo operators ──

    @ParameterizedTest
    @CsvSource(value = {
            // =?= filter then >>= update
            "[a=>1,b=>2].?[a=>1] >>= [a=>+10]               % [a=>11,b=>2]",
            "[a=>1,b=>2].?[a=>2] >>= [a=>+10]               % noobj",
            // split then merge
            "[a=>1,b=>2] -<[>>a +1,>>b +1] >-               % {2,3}",
            // =?= then -<
            "[a=>1,b=>2].?[a=>1] -<[>>a,>>b]                % [1,2]",
    }, delimiter = '%')
    public void testCombos(final String expression, final String expected) {
        final Obj result = ObjmtronSerializer.parse(expression).apply();
        final Obj expectedObj = ObjmtronSerializer.parse(expected);
        assertEquals(expectedObj, result, expression);
    }

    // ── Space-backed mutation probes ──────────────────────────────────────────
    // Each row writes its own state (anchored via `@`), mutates via `>>=`, then
    // reads the whole rec back and compares. Deeper nesting + mixed data types.

    @Training.SkipTraining(reason = "asserts the stored state after a space mutation (checkSpaceMutation); the CSV is a state/update/fetch/expected tuple, not an expression->value pair")
    @ParameterizedTest
    @Training(instruction = "when {{{state}}} has been defined and then {{{update}}} is called, what is the result of the {{{fetch}}} dereference?", output = "{{{expected}}}")
    @CsvSource(value = {
            // state                     % update           % fetch % expected
            "[l=>[1,2,3]]@x             % @x/l >>= [9,8]   % *x    % [l=>[9,8]]@x",
            "[l=>['a','b','c']]@x        % @x/l >>= ['x','y'] % *x  % [l=>['x','y']]@x",
            "[l=>[1,2,3]]@x             % @x/l >>= mult([4,5])   % *x    % [l=>[1,2,3,4,5]]@x",
            "[l=>['a','b']]@x            % @x/l >>= mult(['c','d']) % *x % [l=>['a','b','c','d']]@x",
            "[l=>[1,2,3]]@x             % @x/l >>= [,]      % *x    % [l=>[,]]@x",
            "[l=>[1,'a',2.5]]@x          % @x/l >>= [true,false] % *x % [l=>[true,false]]@x",
    }, delimiter = '%')
    void control_lstInRec(final String state, final String update, final String fetch, final String expected) {
        final Obj stored = Machine.read(f(fetch));
        LOG.info("stored %s => %s", fetch, stored);
        AbstractMetatronTest.checkSpaceMutation(LOG, state, update, Map.ofEntries(entry(f("x"), expected)));
    }

    @Training.SkipTraining(reason = "asserts the stored state after a space mutation (checkSpaceMutation); the CSV is a state/update/fetch/expected tuple, not an expression->value pair")
    @ParameterizedTest
    @Training(instruction = "when {{{state}}} has been defined and then {{{update}}} is called, what is the result of the {{{fetch}}} dereference?", output = "{{{expected}}}")
    @CsvSource(value = {
            // state                       % update                 % fetch % expected
            "[l=>[1,[1,2,3],3]]@x          % @x/l/1 >>= mult([11,22,33]) % *x    % [l=>[1,[1,2,3,11,22,33],3]]@x",
            "[l=>['a',['b','c'],'d']]@x     % @x/l/1 >>= mult(['e','f'])  % *x    % [l=>['a',['b','c','e','f'],'d']]@x",
            "[l=>[1,[2,[3,4],5],6]]@x       % @x/l/1/1 >>= mult([7,8])    % *x    % [l=>[1,[2,[3,4,7,8],5],6]]@x",
            "[l=>[1,[r=>[2,3]],4]]@x        % @x/l/1/r >>= mult([5])      % *x    % [l=>[1,[r=>[2,3,5]],4]]@x",
    }, delimiter = '%')
    void nested_lstInLstInRec_append(final String state, final String update, final String fetch, final String expected) {
        final Obj stored = Machine.read(f(fetch));
        LOG.info("stored %s => %s", fetch, stored);
        AbstractMetatronTest.checkSpaceMutation(LOG, state, update, Map.ofEntries(entry(f("x"), expected)));
    }

    @Training.SkipTraining(reason = "asserts the stored state after a space mutation (checkSpaceMutation); the CSV is a state/update/fetch/expected tuple, not an expression->value pair")
    @ParameterizedTest
    @Training(instruction = "when {{{state}}} has been defined and then {{{update}}} is called, what is the result of the {{{fetch}}} dereference?", output = "{{{expected}}}")
    @CsvSource(value = {
            // state                       % update                % fetch % expected
            "[m=>[[1,2,3]]]@y              % @y/m/0/1 >>= +9       % *y    % [m=>[[1,11,3]]]@y",
            "[m=>[[[1,2,3]]]]@y            % @y/m/0/0/1 >>= +10    % *y    % [m=>[[[1,12,3]]]]@y",
            "[m=>[[1,2,3]]]@y              % @y/m/0/1 >>= 99       % *y    % [m=>[[1,99,3]]]@y",
            "[m=>[['a','b','c']]]@y        % @y/m/0/1 >>= 'z'      % *y    % [m=>[['a','z','c']]]@y",
            "[m=>[[r=>[a=>1,b=>2]]]]@y     % @y/m/0/r/b >>= +5     % *y    % [m=>[[r=>[a=>1,b=>7]]]]@y",
    }, delimiter = '%')
    void nested_lstInLstInLstInRec_append(final String state, final String update, final String fetch, final String expected) {
        final Obj stored = Machine.read(f(fetch));
        LOG.info("stored %s => %s", fetch, stored);
        AbstractMetatronTest.checkSpaceMutation(LOG, state, update, Map.ofEntries(entry(f("y"), expected)));
    }

    @Training.SkipTraining(reason = "asserts the stored state after a space mutation (checkSpaceMutation); the CSV is a state/update/fetch/expected tuple, not an expression->value pair")
    @ParameterizedTest
    @Training(instruction = "when {{{state}}} has been defined and then {{{update}}} is called, what is the result of the {{{fetch}}} dereference?", output = "{{{expected}}}")
    @CsvSource(value = {
            // state                       % update                    % fetch % expected
            "[m=>[[1,2,3]]]@z              % @z/m >>= [0=>[9,8]]       % *z    % [m=>[[9,8]]]@z",
            "[m=>[[1,2,3],[4,5,6]]]@z       % @z/m >>= [1=>[9,8]]       % *z    % [m=>[[1,2,3],[9,8]]]@z",
            "[m=>[[1,2,3],[4,5,6]]]@z       % @z/m >>= [0=>[7],1=>[8,9]] % *z  % [m=>[[7],[8,9]]]@z",
            "[m=>[[1,2,3]]]@z              % @z/m >>= [0=>99]           % *z    % [m=>[99]]@z",
            "[m=>[['a','b'],['c','d']]]@z   % @z/m >>= [1=>['x','y']]    % *z    % [m=>[['a','b'],['x','y']]]@z",
    }, delimiter = '%')
    void nested_innerReplaceByKey(final String state, final String update, final String fetch, final String expected) {
        final Obj stored = Machine.read(f(fetch));
        LOG.info("stored %s => %s", fetch, stored);
        AbstractMetatronTest.checkSpaceMutation(LOG, state, update, Map.ofEntries(entry(f("z"), expected)));
    }

    @Training.SkipTraining(reason = "applies the @r state before evaluating update; the update expression dereferences @r, so state and update cannot be one self-contained input")
    @ParameterizedTest
    @Training(instruction = "when {{{state}}} has been defined, what is the result of {{{update}}}?", output = "{{{expected}}}")
    @CsvSource(value = {
            // state                       % update                  % expected
            "[l=>[1,[1,2,3],3]]@r          % @r/l/1 >>= mult([11,22,33])  % [1,2,3,11,22,33]",
            "[l=>[1,[2,[3,4],5],6]]@r       % @r/l/1/1 >>= mult([7,8])     % [3,4,7,8]",
            "[l=>['a',['b','c'],'d']]@r     % @r/l/1 >>= mult(['e'])       % ['b','c','e']",
            "[l=>[1,[1,2,3],3]]@r          % @r/l/1 >>= [99]           % [99]",
    }, delimiter = '%')
    void nested_updateResultValue(final String state, final String update, final String expected) {
        // isolate: the update RESULT (vs. what gets stored)
        ObjmtronSerializer.parse(state).apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, update, expected);
    }

    /**
     * atDirect on a rec keyed by full (multi-segment) uris reads it as every layout reads it (Marko, 2026-11-24, choosing
     * this over the node-name lookup tree_widget's xref once added): a child is addressed by its full path, and the raw
     * stored value comes back unfired (a !@ auto pointer stays a pointer). A single segment names its own key, never a
     * deeper key's leaf, so {@code Echo} answers nothing here as it does on the nested form, and an interior address answers
     * its subtree with the pointer still raw.
     */
    @Test
    public void testAtDirectReadsADeepKeyedRecByItsPath() {
        final Obj ptr = auto_from_(f("local:src/a_main")).tryToInst();
        final Rec r = rec(uri("usr/marko/Echo"), ptr);
        assertTrue(Obj.Helper.getAutoPointer(r.atDirect(uri("usr/marko/Echo"))).isPresent(),
                "atDirect(full path key) should return the raw !@ inst, got: " + r.atDirect(uri("usr/marko/Echo")));
        AbstractMetatronTest.checkEquality(LOG, noobj(), r.atDirect(uri("Echo")), true);
        final Obj subtree = r.atDirect(uri("usr/marko"));
        assertTrue(Obj.Helper.getAutoPointer(subtree.asRec().atDirect(uri("Echo"))).isPresent(),
                "atDirect(interior address) should answer the subtree with the raw !@ inst, got: " + subtree);
    }

    /**
     * at()/atDirect() crossing the rec -> lst boundary and back: a rec whose value is a
     * lst whose element is a rec (the metatron tree layout, e.g. members lists inside
     * class recs).  Uri paths with multiple segments may API results wrapped in an
     * objs (a poly may address several matches), so assert over the stream.
     */
    @Test
    public void testAtCrossesRecLstBoundary() {
        final Rec r = rec(uri("m"), lst(rec(uri("x"), jnt(41)), jnt(7)));
        // rec -> lst -> rec leaf
        assertTrue(r.at(uri("m/0/x")).stream().anyMatch(o -> o.equals(jnt(41))),
                "at(m/0/x) should reach the rec leaf inside the lst, got: " + r.at(uri("m/0/x")));
        assertTrue(r.atDirect(uri("m/0/x")).stream().anyMatch(o -> o.equals(jnt(41))),
                "atDirect(m/0/x) should reach the raw leaf inside the lst, got: " + r.atDirect(uri("m/0/x")));
        // rec -> lst plain element
        assertTrue(r.at(uri("m/1")).stream().anyMatch(o -> o.equals(jnt(7))),
                "at(m/1) should reach the plain lst element, got: " + r.at(uri("m/1")));
        assertTrue(r.atDirect(uri("m/1")).stream().anyMatch(o -> o.equals(jnt(7))),
                "atDirect(m/1) should reach the raw lst element, got: " + r.atDirect(uri("m/1")));
        // rec -> lst -> lst deeper
        final Rec deep = rec(uri("m"), lst(lst(jnt(9), jnt(8)), jnt(7)));
        assertTrue(deep.at(uri("m/0/1")).stream().anyMatch(o -> o.equals(jnt(8))),
                "at(m/0/1) should reach the nested lst element, got: " + deep.at(uri("m/0/1")));
    }

    /**
     * DELEGATION — a FIBERED rec type defines fields the wrapper exposes, called 'fibers'.
     * {@code rec[role]::T[?[…,role=>rec::T]]@person} names {@code role} (the declaration's tid poly is the FIELD
     * NAMES) and {@code person[role]} names its type (the instance's vid poly is the COMPONENT TYPES). An
     * instruction on {@code person[role]::[role=>ninja::[…]]} is about one of two things ({@link FiberedRec}):
     * <ul>
     *   <li>the BUNDLE ITSELF — a typer, a generic domain, the rec form, or its own name ({@code ponder?dom=person})
     *       — and runs on the wrapper alone. Its reads are FLAT (Marko, 2026-12-15): a key asked of the bundle is
     *       asked of its fibers too, so {@code *marko>>name} is {@code {'marko','dark_assassin'}}, and
     *       {@code *marko>>weapon} (a key only the ninja carries) is the ninja's {@code 'bulldozer'};</li>
     *   <li>a FIBER — a domain naming its type ({@code fight?dom=ninja}), or a base form only a fiber has — and is
     *       LIFTED: it runs on the ninja, and the answer is the wrapper with that fiber moved. The wrapper is accepted
     *       where a {@code ninja} is expected, but that is type acceptance, not dispatch identity; the ninja is the
     *       object the definition was written for, so a body reading {@code >>weapon} sees the ninja's.</li>
     * </ul>
     * A call that changes the ninja's type ({@code fight} answers a str) is a PROJECTION: it answers the str, not the
     * wrapper (Marko, 2026-11-09).
     * <p>
     * A {@code typer} ({@code as}, {@code type}, {@code vid}, {@code tid}) is OPAQUE: it decides what the value IS,
     * so it cannot be distributed over the old basis and applies to the wrapper alone — one result, poly erased.
     * <p>
     * One level only, and only for a wrapper: a fiber's own fibers are not reached
     * ({@link #testDelegationIsOneLevelDeep}), and a {@code rec[k1,k2]} FIELD declaration is not a wrapper
     * ({@link #testFieldDeclarationIsNotAWrapper}).
     */
    @Training.SkipTraining(reason = "asserts delegation over the @TestData world (*marko and the person/ninja/weaponed/fight/love/ponder declarations), which the row input does not construct")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[role]::T[?[role=>rec::T,name=>?str::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
            "weaponed -> rec::T[?[weapon=>str::T]]@weaponed",
            "marko -> person[role]::[role=>ninja::[name=>'dark_assassin',weapon=>'bulldozer'],name=>'marko']@marko",
            "fight -> |inst?<=ninja(){ \"${>>name} is your name and ${>>weapon} is your weapon\" }",
            "inst?<=ninja(){ \"${>>weapon} fun\" }@love",
            "ponder -> |inst?<=person(){ 'a person ponders' }",
    })
    @CsvSource(value = {
            // the human's case: the call's domain is ninja, so it reaches the ninja COMPONENT -- the body's
            // >>weapon reads the ninja's weapon, not the wrapper's absent one
            "*marko.fight()            % 'dark_assassin is your name and bulldozer is your weapon'",
            // ... and the same call written with its type explicitly reaches the same candidate
            "*marko.fight?<=ninja()    % 'dark_assassin is your name and bulldozer is your weapon'",
            // a domain that names no component type answers on the wrapper, unchanged
            "*marko.ponder()           % 'a person ponders'",
            // untyped (and any obj, and the rec form): a read is flat, the wrapper's name and its ninja's
            "*marko>>name                         % {'marko','dark_assassin'}",
            "*marko>>?<=#(name)                   % {'marko','dark_assassin'}",
            "*marko>>?<=rec(name)                 % {'marko','dark_assassin'}",
            "*marko>>role.type()                  % ninja::T",
            "*marko.?weaponed::T                   % *marko", // the bundle speaks first: the wrapper answers, not its ninja
            "*marko>>role.?weaponed::T.type()     % ninja::T", // a ninja is weaponed
            "*marko>>?<=weaponed(name)            % {'dark_assassin'}", // a ninja is weaponed TODO: should work
            "*marko>>?<=ninja(name)               % 'dark_assassin'",
            // no fiber is zero ninjas: the call is about no fiber, a miss (as plus?<=str is on ex), not a fail
            "*marko>>?<=ninja{0}(name)            % noobj",
            "*marko>>?<=person(name)              % {'marko','dark_assassin'}",
            "*marko>>?<=lst(name)                 % noobj ",  // TODO: should this <ERROR>
            // only the ninja carries a weapon, and the wrapper answers it as its own
            "*marko>>weapon                       % 'bulldozer'",
            "*marko>>?<=ninja(weapon)             % 'bulldozer'",
            "*marko>>?<=person(weapon)            % 'bulldozer'",
            "*marko>>?<=person[role](weapon)     % 'bulldozer'",
            "*marko>>?<=#(weapon)                 % 'bulldozer'",
            "*marko.>>?<=#(weapon)                % 'bulldozer'",
            //
            "*marko.love()             % 'bulldozer fun'",
            // a typer is opaque: one result, the instantiation erased
            "*marko.as(person::T)      % person::[role=>ninja::[name=>'dark_assassin',weapon=>'bulldozer'],name=>'marko']",
            "*marko.type()             % rec[role]::T[?[role=>rec::T,name=>?str::T]]@person[role]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testWrapperDelegation(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ONE LEVEL DEEP, A CALL AND A READ ALIKE (Marko, 2026-12-15: "we are asking for the fibers of x, not the fibers of
     * x's fibers"). A call reaches the wrapper or the fibers its DECLARATION names, and a read asks the wrapper and its
     * fibers' own fields — nothing below. A fiber that is itself a wrapper is applied to as the object it is and read
     * at its own level, so the inner wrapper's ninja ({@code 'deep'}) is no candidate of the outer one and its name is
     * not the outer one's. {@code >>role} is the middle person and the middle's own role, the ninja: each answers
     * {@code 'deep'}.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            // a type can't be overwritten: other methods of this class define person and ninja (ninja structurally)
            "person -> noobj",
            "person -> rec[role]::T[?[role=>rec::T,name=>?str::T,age=>int::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
            "nested -> person[role]::[role=>person[role]::[role=>ninja::[name=>'deep'],name=>'middle',age=>32],name=>'outer',age=>29]@nested",
    })
    @CsvSource(value = {
            "*nested>>name                         % {'outer','middle'}",
            "*nested>>age                          % {29,32}",
            "*nested>>?<=ninja(name)               % noobj",
            "*nested>>role>>?<=ninja(name)         % {2}'deep'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testDelegationIsOneLevelDeep(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A FIELD DECLARATION IS NOT A WRAPPER. {@code rec[k1,k2]} names the keys a literal carries — its bracket is a
     * field list, not an instantiation — so it exposes no fibers and {@code k1}'s rec is not a candidate. The
     * narrowing matters: fanning out here would apply the instruction to {@code [a=>1]} under a domain of
     * {@code rec[k1,k2]}, which the component does not satisfy, and the read would fail instead of answering.
     */
    @Test
    public void testFieldDeclarationIsNotAWrapper() {
        AbstractMetatronTest.checkCodeParseApply(LOG, "rec[k1,k2]::[k1=>[a=>1],k2=>2]>>k1", "[a=>1]");
    }

    /**
     * THE SUM IS A MULTIPLICITY, AND A FAIL IS NOT THE IDENTITY. The wrapper exposes two components of the same
     * type, so a call whose domain is that type reaches both; an int is not a ninja, so the call is a projection and
     * its answers are summed ({@code {11,3}}). When one of them genuinely
     * errors — the sidekick's {@code power} is a str where the instruction's range demands an int — the fail
     * PROPAGATES: the other candidate's {@code 11} must not be returned in its place, or a broken delegation would
     * read as a successful one.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[role,sidekick]::T[?[role=>rec::T,sidekick=>rec::T,name=>?str::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
            "twin -> person[role,sidekick]::[role=>ninja::[name=>'kunoichi',power=>11],sidekick=>ninja::[name=>'apprentice',power=>3],name=>'marko']@twin",
            "lame -> person[role,sidekick]::[role=>ninja::[name=>'kunoichi',power=>11],sidekick=>ninja::[name=>'apprentice',power=>'feeble'],name=>'marko']@lame",
            "rank -> |inst?rng=int&dom=ninja(){ >>power }",
    })
    @CsvSource(value = {
            "*twin.rank()    % {11,3}",
            "*lame.rank()    % <ERROR>",
    }, delimiter = '%')
    public void testDelegationSumsCandidatesAndPropagatesFail(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A WRAPPER MAY EXPOSE TWO COMPONENTS. {@code duo_person} declares {@code rec[role,position]} — two fibers — and
     * an instance names a type for each ({@code duo_person[role,position]}), so an instruction is about the
     * wrapper itself, its {@code role} (a {@code duo_ninja}) or its {@code position} (a {@code duo_position}). This
     * test asserts the DECLARATION and the VALUE:
     * <pre>
     * *marko                         round-trips, both components carried
     * *marko.type()                  the instantiation keeps both type arguments
     * *marko>>role, >>position       each component reads out as the type the instantiation named for it
     * </pre>
     * A fiber at coefficient one is REQUIRED: the same literal with {@code position} omitted is not a
     * {@code duo_person[role,position]} and fails at parse time. Absence would be legal only for
     * {@code rec[role,{?}position]} (or a {@code position} the declaration types as optional).
     */
    @Training.SkipTraining(reason = "reads *marko and the duo_* declarations seeded by @TestData, so the row input is not self-contained")
    @ParameterizedTest
    @TestData(value = {
            "duo_position -> rec::T@duo_position",
            "duo_person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person",
            "duo_ninja -> rec::T@duo_ninja",
            "marko -> duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]]@marko",
    })
    @CsvSource(value = {
            // the value round-trips: the same rec under the same instantiated type
            "*marko               % duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]]",
            // ... and its type round-trips its DECLARATION and both type arguments
            "*marko.type()        % rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person[role,position]",
            // each component is carried intact, under the type the instantiation named for its fiber
            "*marko>>role         % duo_ninja::[name=>'dark_assassin']",
            "*marko>>position     % duo_position::[title=>'sniper',rank=>5]",
            // a fiber at coefficient one is required: position is declared and absent
            "duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin']] % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTwoComponentWrapperConstruction(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * EITHER FIBER ANSWERS. A {@code duo_person[role,position]} value holds a ninja at {@code role} and a
     * position at {@code position}, and the object at a fiber answers for it, so it is acceptable where
     * {@code duo_ninja::T}, where {@code duo_position::T} and where its own {@code duo_person::T} is expected — and
     * nowhere else ({@code duo_baker::T}, an unrelated declared type, rejects it).
     */
    @Training.SkipTraining(reason = "judged against the duo_* declarations seeded by @TestData, so the value and type columns are not self-contained")
    @ParameterizedTest
    @TestData(value = {
            "duo_position -> rec::T@duo_position",
            "duo_person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person",
            "duo_ninja -> rec::T@duo_ninja",
            "duo_baker -> rec::T@duo_baker",
    })
    @CsvSource(value = {
            // value                                                    % type           % matches
            "duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]] % duo_ninja::T     % true",
            "duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]] % duo_position::T  % true",
            "duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]] % duo_person::T    % true",
            "duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]] % duo_baker::T     % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTwoFiberWrapperIsAcceptedWhereEitherFiberIs(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * AN UNTYPED READ IS FLAT; A TYPED READ REACHES THE FIBER ITS TYPE NAMES. A key asked of the wrapper is asked of
     * its components too (Marko, 2026-12-15), while naming a component's type reaches that component alone:
     * <pre>
     * *marko>>name                      [-- {'marko','dark_assassin'} --]   the wrapper's and the role's
     * *marko>>title                     [-- 'sniper'                  --]   only the position carries a title
     * *marko>>?<=duo_position(title)    [-- 'sniper'         --]   the position component
     * *marko>>?<=duo_ninja(name)        [-- 'dark_assassin'  --]   the role component
     * </pre>
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "duo_position -> rec::T@duo_position",
            "duo_person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person",
            "duo_ninja -> rec::T@duo_ninja",
            "marko -> duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]]@marko",
    })
    @CsvSource(value = {
            "*marko>>age                        % 29",
            "*marko>>name                       % {'marko','dark_assassin'}",
            "*marko>>title                      % 'sniper'",
            "*marko>>?<=duo_position(title)     % 'sniper'",
            "*marko>>?<=duo_position(rank)      % 5",
            "*marko>>?<=duo_ninja(name)         % 'dark_assassin'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTwoComponentReadReachesTheFiberItsTypeNames(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A NAMED DOMAIN REACHES THE COMPONENT THAT IS THAT TYPE. There is no selection step: each fiber resolves the
     * call and is invoked on its own, and the type system says which one the domain is about (see
     * {@link FiberedRec.Helper#applicable}). {@code duo_aim} is declared {@code dom=duo_position}, so its body's
     * {@code >>title} reads the position component's title, 'sniper' — the wrapper is not a position by identity,
     * it is only accepted where one is expected.
     * <p>
     * The same structure declared {@code dom=duo_ninja} does NOT fire on the position component: it reaches the {@code
     * role} component, whose own {@code >>title} is absent — hence the fail, not 'sniper'. {@code duo_shadow}
     * is the positive control for that half: a {@code dom=duo_ninja} body reading {@code >>name} answers with the
     * role component's name, 'dark_assassin'.
     */
    @Training.SkipTraining(reason = "reads *marko and the duo_aim/duo_strike/duo_shadow instructions seeded by @TestData, so the row input is not self-contained")
    @ParameterizedTest
    @TestData(value = {
            "duo_position -> rec::T@duo_position",
            "duo_person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person",
            "duo_ninja -> rec::T@duo_ninja",
            "marko -> duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]]@marko",
            "duo_aim -> |inst?<=duo_position(){ >>title }",
            "duo_strike -> |inst?<=duo_ninja(){ >>title }",
            "duo_shadow -> |inst?<=duo_ninja(){ >>name }",
    })
    @CsvSource(value = {
            // dom=position reaches the position component, and its body sees the position's title
            "*marko.duo_aim()                   % 'sniper'",
            // ... the same call written with its type explicitly reaches the same candidate
            "*marko.duo_aim?<=duo_position()    % 'sniper'",
            // dom=ninja reaches the ROLE component; its own >>title is absent, so the body fails rather than
            // answering the position component's 'sniper'
            "*marko.duo_strike()                % <ERROR>",
            // ... and the positive control: the same domain reads the role component's own name
            "*marko.duo_shadow()                % 'dark_assassin'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTwoComponentTypedSelection(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN INSTRUCTION BOTH COMPONENTS DECLARE ANSWERS BOTH, PER CANDIDATE. {@code ninja} and {@code position} each
     * define {@code describe} ({@code describe?dom=duo_ninja} and {@code describe?dom=duo_position}), so an untyped
     * {@code *marko.describe()} answers BOTH components (multiplicity two), and
     * {@code *marko.describe?<=duo_position()} answers one:
     * <pre>
     * *marko>>role.describe()            [-- 'a shadow'                     --]
     * *marko>>position.describe()        [-- 'sniper report'               --]
     * *marko.describe()                  [-- {'a shadow','sniper report'}  --]
     * *marko.describe?<=duo_position()   [-- 'sniper report'               --]
     * </pre>
     * This used to fail with {@code unable to determine inst function}: the selector's identity gate dropped both
     * overloads for the wrapper, and the single-candidate fallback then handed the processor an unresolved inst
     * whose failure propagated before any component was tried. Per-candidate resolution fixes it — the wrapper's
     * unresolved inst is not applicable and contributes the identity, while each component resolves its own
     * overload. {@link #testTwoComponentTypedSelection} is the same rule with only one overload in play.
     * <p>
     * A bare {@code describe -> ...} write would not declare a second overload at all (the address is the same, so
     * the second write REPLACES the first); the query-bearing address used here is what keeps both.
     */
    @Training.SkipTraining(reason = "reads *marko and the two describe overloads seeded by @TestData, so the row input is not self-contained")
    @ParameterizedTest
    @TestData(value = {
            "duo_position -> rec::T@duo_position",
            "duo_person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person",
            "duo_ninja -> rec::T@duo_ninja",
            "marko -> duo_person[role,position]::[name=>'marko',age=>29,role=>duo_ninja::[name=>'dark_assassin'],position=>duo_position::[title=>'sniper',rank=>5]]@marko",
            "describe?dom=duo_ninja -> |inst?<=duo_ninja(){ 'a shadow' }",
            "describe?dom=duo_position -> |inst?<=duo_position(){ 'sniper report' }",
    })
    @CsvSource(value = {
            // each component answers its own overload when the call is addressed to it
            "*marko>>role.describe()                  % 'a shadow'",
            "*marko>>position.describe()              % 'sniper report'",
            // on the WRAPPER each call reaches the component(s) that declare a body -- the named domain reaches
            // exactly the component it names
            "*marko.describe()                        % {'a shadow','sniper report'}",
            "*marko.describe?<=duo_position()         % 'sniper report'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTwoComponentSharedInstructionName(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ONE LEVEL DEEP, WITH TWO PARTS. A call reaches the wrapper or the components its DECLARATION names — nothing
     * else. Here the {@code role} fiber itself holds a wrapper, so it is applied to AS THE OBJECT IT IS, and its own
     * components are no candidates of the outer wrapper. A read is one level too: the outer wrapper's name and its
     * role's own, never the role's role's:
     * <pre>
     * *nested>>name                     [-- {'outer','middle'} --]
     * *nested>>?<=duo_position(title)   [-- 'outer_title'  --]   not 'inner_title'
     * *nested>>?<=duo_position(rank)    [-- 5              --]   not {5,7}
     * *nested>>?<=duo_ninja(name)       [-- noobj          --]   'deep' is two fibers down
     * </pre>
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "duo_position -> rec::T@duo_position",
            "duo_person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>rec::T,position=>rec::T]]@duo_person",
            "duo_ninja -> rec::T@duo_ninja",
            "nested -> duo_person[role,position]::[name=>'outer',age=>29,role=>duo_person[role,position]::[name=>'middle',age=>32,role=>duo_ninja::[name=>'deep'],position=>duo_position::[title=>'inner_title',rank=>7]],position=>duo_position::[title=>'outer_title',rank=>5]]@nested",
    })
    @CsvSource(value = {
            "*nested>>name                        % {'outer','middle'}",
            "*nested>>?<=duo_position(title)      % 'outer_title'",
            "*nested>>?<=duo_position(rank)       % 5",
            "*nested>>?<=duo_ninja(name)          % noobj",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTwoComponentDelegationIsOneLevelDeep(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * DISPATCH IS "GO TO THE FIELD, GET THE VALUE, APPLY THE INSTRUCTION" — the instantiation's poly is NOT the
     * boundary. {@code loaf} is a {@code person[role]}, so its poly names {@code baker}, but its {@code role} field
     * actually holds a {@code ninja}. A call whose domain is {@code ninja} resolves against that FIELD'S VALUE and
     * runs on it; nothing about the declared instantiation enters the decision, although {@code ninja} is not one
     * of {@code person[role]}'s entries: per-candidate resolution plus the identity question is the whole rule.
     * <p>
     * A single-valued expectation is also a multiplicity claim: {@code *loaf.fight()} answering ONE string says the
     * wrapper did not take the call (it would have contributed a second answer), while {@code ponder?dom=person}
     * shows the wrapper still answers its own type.
     */
    @Training.SkipTraining(reason = "reads *loaf, whose person/ninja/baker/fight/ponder world is seeded by @TestData rather than built by the row")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[role]::T[?[role=>rec::T,name=>?str::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
            "baker -> noobj",
            "baker -> rec::T@baker",
            "loaf -> person[role]::[role=>ninja::[name=>'dark_assassin',weapon=>'bulldozer'],name=>'loaf']@loaf",
            "fight -> |inst?<=ninja(){ \"${>>name} is your name and ${>>weapon} is your weapon\" }",
            "ponder -> |inst?<=person(){ 'a person ponders' }",
    })
    @CsvSource(value = {
            // the ROLE holds a ninja: resolution runs on the field's value and the instruction fires there
            "*loaf.fight()            % 'dark_assassin is your name and bulldozer is your weapon'",
            "*loaf.fight?<=ninja()    % 'dark_assassin is your name and bulldozer is your weapon'",
            // ... and the wrapper answers the domain that names ITS type
            "*loaf.ponder()           % 'a person ponders'",
            // a read is flat: the wrapper's name and its ninja's
            "*loaf>>name              % {'loaf','dark_assassin'}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testDelegationReachesTheFieldValueNotTheInstantiation(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * RECURSIVE FIBRATION: a fiber may hold a fibered rec. A {@code dojo[head]} holds a {@code master} at its
     * {@code head}, and that {@code master[style]} holds a {@code kata} at its {@code style}, so the dojo is accepted
     * where a master is expected (the object at its fiber) and where a kata is expected (the object at its fiber's
     * fiber). Only fibers answer: {@code name} is a field, not a fiber, so the dojo is not a str.
     */
    @Training.SkipTraining(reason = "the rows are judged against the kata/master/dojo/rival declarations seeded by @TestData, not a value a single expression produces")
    @ParameterizedTest
    @TestData(value = {
            "kata -> rec::T@kata",
            "master -> rec[style]::T[?[name=>str::T,style=>rec::T]]@master",
            "dojo -> rec[head]::T[?[name=>str::T,head=>rec::T]]@dojo",
            "rival -> rec::T@rival",
    })
    @CsvSource(value = {
            // value                                                                                          % type       % matches
            "dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]  % dojo::T    % true",
            "dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]  % master::T  % true",
            "dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]  % kata::T    % true",
            "dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]  % rival::T   % false",
            "dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]  % rec::T     % true",
            "dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]  % str::T     % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testRecursiveFibration(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * INSTRUCTIONS ON THE OUTER AND INNER TYPES OF A RECURSIVE FIBRATION. Dispatch is one level deep: the dojo's
     * candidates are itself and the master at its {@code head}, so a dojo instruction runs on the dojo and a master
     * instruction on the master, while a kata instruction finds no candidate that is a kata (the kata is two fibers
     * down) and answers {@code noobj}. Reached through {@code >>head}, the master is a wrapper in its own right, and its
     * kata answers. A read is one level: the dojo answers its own name and the master's, and the kata's moves only
     * through {@code >>head}, where the master is the bundle.
     */
    @Training.SkipTraining(reason = "reads *kodokan and the visit/bow/drill instructions declared by @TestData, so the row input is not self-contained")
    @ParameterizedTest
    @TestData(value = {
            "kata -> rec::T@kata",
            "master -> rec[style]::T[?[name=>str::T,style=>rec::T]]@master",
            "dojo -> rec[head]::T[?[name=>str::T,head=>rec::T]]@dojo",
            "kodokan -> dojo[head]::[name=>'kodokan',head=>master[style]::[name=>'kano',style=>kata::[moves=>7]]]@kodokan",
            "visit -> |inst?<=dojo(){ 'a dojo visit' }",
            "bow -> |inst?<=master(){ >>name }",
            "drill -> |inst?<=kata(){ >>moves }",
    })
    @CsvSource(value = {
            // ---- the outer type's instruction runs on the wrapper ----
            "*kodokan.visit()                 % 'a dojo visit'",
            // ---- the fiber's type: dispatch reaches the master at head ----
            "*kodokan.bow()                   % 'kano'",
            // ---- one level deep: the kata two fibers down is no candidate of the dojo ----
            "*kodokan.drill()                 % noobj",
            // ---- ...but it is a candidate of the master that holds it ----
            "*kodokan>>head.drill()         % 7",
            "*kodokan>>head.bow()           % 'kano'",
            // ---- a read is one level: the dojo's name and the master's; the kata's moves are the master's alone ----
            "*kodokan>>name                   % {'kodokan','kano'}",
            "*kodokan>>head>>moves          % 7",
            "*kodokan>>head>>?<=kata(moves) % 7",
            "*kodokan>>moves                  % noobj",
    }, delimiter = '%', quoteCharacter = '~')
    public void testRecursiveFibrationInstructions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A REC BRACKET'S FIELDS MUST BE THERE. Every field a bracket names is present unless its entry admits zero; extra
     * fields are free. A named bracket at a field ({@code assert}'s {@code at} is a {@code coord}) is read in turn, so a
     * value missing a field one level down fails the outer type as well.
     */
    @Training(
            instruction = "given the definitions in the test data, does {{{value}}} match {{{type}}}?",
            input = "{{{@TestData}}}; {{{value}}}.isa({{{type}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @TestData(value = {
            "coord -> rec[x,y]::T@coord",
            "pin -> rec[aa,bb]::T[?[aa=>coord::T]]@pin",
    })
    @CsvSource(value = {
            // value                        % type                % matches
            "[a=>1,b=>2]                    % rec[a,b]::T         % true",
            "[a=>1]                         % rec[a,b]::T         % false",
            "[a=>1,b=>2,c=>3]               % rec[a,b]::T         % true",
            "[a=>1]                         % rec[a,{?}b]::T      % true",
            "[c=>1]                         % rec[{?}a,{?}b]::T   % true",
            // a point is the point coefficient at the field: {?} holds at most one
            "[a=>{1,2}]                     % rec[{?}a]::T        % false",
            "[a=>{1,2}]                     % rec[{*}a]::T        % true",
            "[x=>1,y=>2]                    % coord::T            % true",
            "[x=>1]                         % coord::T            % false",
            "[aa=>[x=>1,y=>2],bb=>3]        % pin::T              % true",
            "[aa=>[x=>1],bb=>3]             % pin::T              % false",
            "[aa=>[x=>1,y=>2]]              % pin::T              % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testFibrationFields(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * AN ANONYMOUS REC BRACKET NAMES FIBERS TOO ({@code Type#isFibered}): the value at one of its fields answers for
     * the rec, so {@code rec[k1,k2]::[k1=>scout::[…],k2=>2]} is accepted where a scout or an int is expected. A plain
     * rec names no fibers, so its fields never answer for it.
     */
    @Training(
            instruction = "given the definitions in the test data, does {{{value}}} match {{{type}}}?",
            input = "{{{@TestData}}}; {{{value}}}.isa({{{type}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @TestData(value = {"scout -> rec::T@scout"})
    @CsvSource(value = {
            // value                                          % type       % matches
            "rec[k1,k2]::[k1=>scout::[name=>'kai'],k2=>2]     % scout::T   % true",
            "rec[k1,k2]::[k1=>scout::[name=>'kai'],k2=>2]     % int::T     % true",
            "rec[k1,k2]::[k1=>scout::[name=>'kai'],k2=>2]     % str::T     % false",
            "[k1=>scout::[name=>'kai'],k2=>2]                 % int::T     % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAnonymousFibration(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * A FIBER MAY HOLD A MULTIPLICITY. A {@code troupe}'s {@code crew} holds any number of recs, so a troupe holding two
     * scouts is accepted where two scouts are expected and not where one is; a troupe holding one scout is one scout.
     */
    @Training(
            instruction = "given the definitions in the test data, does {{{value}}} match {{{type}}}?",
            input = "{{{@TestData}}}; {{{value}}}.isa({{{type}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @TestData(value = {
            "scout -> rec::T@scout",
            "troupe -> rec[crew]::T[?[crew=>rec{*}::T]]@troupe",
    })
    @CsvSource(value = {
            // value                                                              % type          % matches
            "troupe[crew]::[crew=>{scout::[name=>'a'],scout::[name=>'b']}]       % scout{2}::T   % true",
            "troupe[crew]::[crew=>{scout::[name=>'a'],scout::[name=>'b']}]       % scout{*}::T   % true",
            "troupe[crew]::[crew=>{scout::[name=>'a'],scout::[name=>'b']}]       % scout::T      % false",
            "troupe[crew]::[crew=>scout::[name=>'a']]                            % scout::T      % true",
    }, delimiter = '%', quoteCharacter = '~')
    public void testFiberMultiplicity(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * A FIBER MAY HOLD A MONO. {@code rec[o]::T[?[o=>int::T]]@ex} is a rec whose fiber {@code o} holds an int, so an
     * {@code ex} is both a rec and an int: it is accepted where an int is expected, and an int instruction reaches the
     * int at {@code o} (the wrapper itself is a rec, not an int) and lifts: the answer is the {@code ex} with
     * {@code o} moved, written without a bracket too, since a value written so fibers every slot its declaration
     * names. A domain no candidate has answers {@code noobj}.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"rec[o]::T[?[o=>int::T]]@ex"})
    @CsvSource(value = {
            "ex::[o=>12].plus?<=int(45)           % ex::[o=>57]",
            "ex::[o=>12].plus(45)                 % ex::[o=>57]",
            "ex::[o=>12]>>o                       % 12",
            "ex::[o=>12].plus?<=str('x')          % noobj",
    }, delimiter = '%', quoteCharacter = '~')
    public void testMonoFiberInstructions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * The same {@code ex} judged as a value: a rec, an {@code ex}, and an int through its fiber, but not a str.
     */
    @Training(
            instruction = "given the definitions in the test data, does {{{value}}} match {{{type}}}?",
            input = "{{{@TestData}}}; {{{value}}}.isa({{{type}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @TestData(value = {"rec[o]::T[?[o=>int::T]]@ex1"})
    @CsvSource(value = {
            // value          % type      % matches
            "ex1::[o=>12]      % int::T    % true",
            "ex1::[o=>12]      % ex1::T     % true",
            "ex1::[o=>12]      % rec::T    % true",
            "ex1::[o=>12]      % str::T    % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testMonoFiberAcceptance(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * A FIELD STUDY OF DEPTH AND OF WHAT A FIBER MAY HOLD. The world is a range: {@code animal} is one int fiber
     * ({@code age}), {@code herd} nests an animal ({@code lead}) beside an int ({@code size}), and {@code ridge}
     * nests a herd beside a str ({@code name}) and a lst ({@code tags}) — so {@code delta} is three fiber levels deep
     * and carries a rec, a str and a lst fiber at once:
     * <pre>
     * ridge[herd,name,tags]::[herd=>herd[lead,size]::[lead=>animal[age]::[age=>3],size=>4],name=>'granite',tags=>['alpha','beta']]
     *    \_ herd             \_ animal       \_ age          \_ size            \_ name             \_ tags
     * </pre>
     * ONE LEVEL PER CALL AND PER READ. A fiber's VALUE is a candidate; a fiber's own fibers are not, so a typed call
     * reaches one level ({@code graze} answers on the herd, not on the ridge, where age sits two fibers down). A key
     * asked of a wrapper is asked of its fibers' own fields, so {@code >>age} answers on the animal and on the herd
     * (its lead's), and is {@code noobj} on the ridge.
     * <p>
     * NON-REC FIBERS are exposed like any other: an int fiber answers a typed call ({@code birthday?dom=int}) and a
     * {@code +} whose domain reached it, and both LIFT — {@code animal + 3} answers the animal with its age moved, a
     * VALUE, not a write ({@code *stallion} itself is untouched); a str fiber reads (and a str instruction reaches it
     * when the navigation is explicit), and a lst fiber reads as the lst it holds.
     */
    @Training.SkipTraining(reason = "reads *stallion, *mustang and *delta, whose fibered world is seeded by @TestData rather than built by the row")
    @ParameterizedTest
    @TestData(value = {
            "animal -> rec[age]::T[?[age=>int::T]]@animal",
            "herd -> rec[lead,size]::T[?[lead=>rec::T,size=>int::T]]@herd",
            "ridge -> rec[herd,name,tags]::T[?[herd=>rec::T,name=>str::T,tags=>lst::T]]@ridge",
            "stallion -> animal[age]::[age=>7]@stallion",
            "mustang -> herd[lead,size]::[lead=>animal[age]::[age=>9],size=>5]@mustang",
            "delta -> ridge[herd,name,tags]::[herd=>herd[lead,size]::[lead=>animal[age]::[age=>3],size=>4],name=>'granite',tags=>['alpha','beta']]@delta",
            "birthday -> |inst?<=int(){ plus(1) }",
            "graze -> |inst?<=animal(){ >>age }",
    })
    @CsvSource(value = {
            // ---- one fiber, an int: the instantiation is kept and the fiber answers as itself ----
            "*stallion                        % animal[age]::[age=>7]",
            "*stallion.type()                 % rec[age]::T[?[age=>int::T]]@animal[age]",
            "*stallion>>age                   % 7",
            "*stallion.birthday()             % animal[age]::[age=>8]",    // ?<=int reaches the int fiber, and lifts
            "*stallion + 3                    % animal[age]::[age=>10]",   // ... and so does a plus that found it
            // ---- two deep: a rec fiber beside an int ----
            "*mustang>>lead                     % animal[age]::[age=>9]",
            "*mustang>>age                       % 9",     // a read is flat: the lead's age is the herd's
            "*mustang>>?<=animal(age)            % 9",     // ... naming the lead's type reaches it
            "*mustang>>lead>>age                 % 9",
            "*mustang.birthday()                 % herd[lead,size]::[lead=>animal[age]::[age=>9],size=>6]", // size is the int the domain reaches
            "*mustang.graze()                    % 9", // ?<=animal reaches the lead fiber
            // ---- three deep: rec, str and lst fibers on one wrapper ----
            "*delta>>name                     % 'granite'",
            "*delta>>tags                     % ['alpha','beta']",
            "*delta>>herd>>age                  % 3",
            "*delta>>herd>>lead>>age            % 3",
            "*delta>>herd.birthday()            % herd[lead,size]::[lead=>animal[age]::[age=>3],size=>5]",
            "*delta>>?<=herd(size)              % 4",
            "*delta>>herd.graze()               % 3",
            "*delta>>herd>>lead.graze()         % 3",
            // ---- the boundary: at the ridge, age is two fibers down and no call or read reaches it ----
            "*delta>>age                     % noobj",
            "*delta.graze()                  % noobj",
            "*delta + 3                      % noobj",
    }, delimiter = '%', quoteCharacter = '~')
    public void testNestedFiberedRecsAcrossAThreeLevelWorld(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A FIBER MAY BE A PATH. The declaration {@code rec[geo/0]} exposes not a field but the value AT that path — the
     * first element of the lst at {@code geo} — and the instance types it ({@code human[geo/0]}), so the component is
     * a real:
     * <pre>
     * human[geo/0]::[name=>'marko',age=>29,geo=>point::[2.0,3.5]]
     *          \_ the fiber is geo/0 = 2.0, typed real
     * *marko + 3.5    =>  human[geo/0]::[…,geo=>point::[5.5,3.5]]    the plus reaches that ONE real and lifts
     * </pre>
     * The lifted result is written back AT the path, so the wrapper survives and a second {@code +} lifts again. The
     * path stays in the type ({@code rec[geo/0]::T[...]@human[geo/0]}) and reads by path still work ({@code >>geo/0},
     * {@code >>geo/1}), but only {@code geo/0} is exposed: the second element is a plain lst element, so an untyped
     * {@code +} does not also move it.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "lst::T[?[real::T,real::T]]@point",
            "rec[geo/0]::T[?[name=>str::T,age=>int::T,geo=>point::T]]@human",
            "human[geo/0]::[name=>'marko',age=>29,geo=>point::[2.0,3.5]]@marko",
    })
    @CsvSource(value = {
            "*marko                                    % human[geo/0]::[name=>'marko',age=>29,geo=>point::[2.0,3.5]]",
            "*marko.type()                             % rec[geo/0]::T[?[name=>str::T,age=>int::T,geo=>lst::T[?[real::T,real::T]]@point]]@human[geo/0]",
            "*marko + 3.5                              % human[geo/0]::[name=>'marko',age=>29,geo=>point::[5.5,3.5]]",   // the path fiber (geo/0) is the ONE real a plus reaches
            "*marko + 3.5 + 1.0                        % human[geo/0]::[name=>'marko',age=>29,geo=>point::[6.5,3.5]]",
            "*marko.plus(3.5)>>geo/0                   % 5.5",
            "*marko>>geo                               % point::[2.0,3.5]",
            "*marko>>geo/0                             % 2.0",
            "*marko>>geo/1                             % 3.5",   // a path read is not a fiber: geo/1 is not exposed
    }, delimiter = '%', quoteCharacter = '~')
    public void testPathFiberAnswersThroughTheWrapper(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A FIBER OF COEFFICIENT N IS A STREAM, and a typed reduction over it must be reduced on the FIBER — not on the
     * wrapper. {@code rec[geo/+]} exposes every element of the lst at {@code geo} (two reals here, {@code hiker[geo/+]}
     * types them), so a sum whose domain names reals reaches those reals and sums them ({@code 5.5}), whether the
     * caller writes the exact coefficient ({@code ?<=real{2}}) or the open one ({@code ?<=real{*}}).
     * <p>
     * The open written form is the interesting one: the resolver may bind the call's contract before the delegation runs,
     * and a reducer's input arrives from a BARRIER that gathers the upstream value into a stream. A one-member stream
     * is its member (that is what {@code objs()} guarantees everywhere else), so the delegation must still see the
     * wrapper and hand the reduction to the fiber the domain names.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "trail -> lst::T[?[real::T,real::T]]@trail",
            "hiker -> rec[geo/+]::T[?[name=>str::T,age=>int::T,geo=>trail::T]]@hiker",
            "rambler -> hiker[geo/+]::[name=>'marko',age=>29,geo=>trail::[2.0,3.5]]@rambler",
    })
    @CsvSource(value = {
            "*rambler                                  % hiker[geo/+]::[name=>'marko',age=>29,geo=>trail::[2.0,3.5]]",
            "*rambler.type()                           % rec[geo/+]::T[?[name=>str::T,age=>int::T,geo=>lst::T[?[real::T,real::T]]@trail]]@hiker[geo/+]",
            "*rambler>>geo/+                           % {2.0,3.5}",   // the fiber is a multiplicity, not one value
            "*rambler.sum?<=real{2}()                  % 5.5",        // the exact coefficient
            "*rambler.sum?<=real{*}()                  % 5.5",        // ... and the open one: still the fiber's stream
            "*rambler>>geo/+.sum?<=real{*}()           % 5.5",        // the same reduction, navigated explicitly
    }, delimiter = '%', quoteCharacter = '~')
    public void testMultiplicityFiberAnswersATypedReduction(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A SUB-REFINEMENT TAKES ITS PARENT'S OVERLOAD. A student is a person ({@code student -> person::T@student}), so a
     * call with an overload on person and one on rec resolves to the person one, the most specific domain the student is
     * in, when the call compiles (its lhs is the student type) as when it runs. A refined domain earns its specificity on
     * evidence the input is in it, and for a type the refinement chain is that evidence (2026-11-22: requiring the
     * domain's own name gave the student the rec overload at compile time and the person one at run time).
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec::T@person",
            "student -> person::T@student",
            "greet?dom=person -> |inst?<=person(){ 'a person' }",
            "greet?dom=rec -> |inst?<=rec(){ 'a rec' }",
    })
    @CsvSource(value = {
            "student::[name=>'ada'].greet()     % 'a person'",
            "person::[name=>'ada'].greet()      % 'a person'",
            "[name=>'ada'].greet()              % 'a rec'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testASubRefinementTakesItsParentsOverload(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    private static final String POINT_GAP = "a sum's coefficient is its monomials' while polynomial coefficients settle";

    private static final String POINT_RULE = "\\*a\\.id\\{3\\}\\(\\)\\.plus\\(\\*a\\)";

    /**
     * rec's declared algebra, over two of its recs: one of the sample's ends is its own key (1=>a meets a=>1), so its
     * products with itself hold traversals, and the partner meets it, so the traversal join is tested on traversals, not on [=>] = [=>]
     */
    @Override
    protected AlgebraTester algebra() {
        // a sum in a value, a sum in a key, and the arrows that meet one term of either and each other, so the ring's laws
        // traversal the join through sums and to its final form a=>b=>d (Marko, 2026-12-18: [a=>{b,c}]·[{b,c}=>d] answered [=>]).
        // Each waits on the per-copy point rule, *a.id{3}().plus(*a) = *a.plus{3}(*a), which a sum whose coefficient is
        // its monomials' no longer keeps ({3}a + a is 4a), until polynomial coefficients settle (Marko, 2026-12-18)
        return new AlgebraTester()
                .register(REC_TYPE, rec(uri("a"), jnt(1), uri("b"), jnt(2), uri("c"), jnt(3), jnt(1), uri("a")),
                          rec(jnt(1), uri("a"), jnt(2), uri("c")), POINT_GAP, POINT_RULE)
                .register(REC_TYPE, ObjmtronSerializer.<Obj>parse("[a=>{b,c}]"), ObjmtronSerializer.<Obj>parse("[b=>d]"),
                          ObjmtronSerializer.<Obj>parse("[a=>b]"), POINT_GAP, POINT_RULE)
                // a sum in a key is a rendering the merge never builds: [{b,c}=>d] expands and factors back to
                // [b=>d,c=>d], the same polynomial, equal as the middle true reads it (Poly.Helper.normalForm)
                .register(REC_TYPE, ObjmtronSerializer.<Obj>parse("[{b,c}=>d]"), ObjmtronSerializer.<Obj>parse("[a=>{b,c}]"),
                          POINT_GAP, POINT_RULE);
    }

    /**
     * THE MIDDLE TRUE (Marko, 2026-12-18): values compare by their facts, so a rec equals every rendering of its sum of
     * arrows: a sum in a key, the keys apart, its monomials as a bag, the round trip of its expansion. Whatever must stay
     * associated shares a reference, so keyed records keep their pairing.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[{b,c}=>d].eq([b=>d,c=>d])                                                % true",
            "[a=>{b,c}].eq([a=>b,a=>c])                                                % true",
            "[a=>{b,c}].eq({[a=>b],[a=>c]})                                            % true",
            "[{b,c}=>d].split().merge().eq([{b,c}=>d])                                 % true",
            "[{b,c}=>d].neq([b=>d,c=>d])                                               % false",
            "[{b,c}=>d].eq([b=>d])                                                     % false",
            // ... at every level: the traversal join's free form and its factored postfix are one polynomial, b·d + c·d = (b+c)·d
            "[a=>{(b=>d),(c=>d)}].eq([a=>({b,c}=>d)])                                  % true",
            "[a=>{b,c}].mult([{b,c}=>d]).eq([a=>[{b,c}=>d]])                           % true",
            "[a=>[b=>d,c=>d]].eq([a=>[{b,c}=>d]])                                       % true",
            // left factoring is the merge's own (a key's recs are one rec) and a sum of keys is a sum of arrows, so the
            // three renderings of a·b·d + a·c·d are one polynomial (Marko, 2026-12-19)
            "[a=>[b=>d],a=>[c=>d]].eq([a=>[b=>d,c=>d]])                                % true",
            "[a=>[b=>d],a=>[c=>d]].eq([a=>[{b,c}=>d]])                                 % true",
            // factoring on both sides has no one normal form: abd + acd + ecd is a(b+c)d + ecd or abd + (a+e)cd, and
            // neither factors further without undoing the other, so eq expands every sum of keys and factors on the
            // left alone, as a rec's map does (one entry per key)
            "[a=>[{b,c}=>d],e=>[c=>d]].eq([a=>[b=>d],{a,e}=>[c=>d]])                   % true",
            "[a=>({b,c}=>d)].eq([a=>({b,c}=>e)])                                       % false",
            "[a=>b].eq([a=>c])                                                         % false",
            "{[t1=>[from=>a,to=>b]],[t2=>[from=>c,to=>d]]}.sum().eq({[t1=>[from=>a,to=>d]],[t2=>[from=>c,to=>b]]}.sum()) % false",
            // a point counts once wherever it sits: on the rec, on an arrow, on a step of a traversal, on a key
            "[a=>{2}(b=>c)].eq([a=>(b=>{2}c)])                                         % true",
            "[a=>b].mult([{2}b=>c]).eq([a=>[b=>{2}c]])                                 % true",
            "[a=>{2}(b=>c)].eq([a=>(b=>{4}c)])                                         % false",
            // ... and only within one carrier (Marko, 2026-12-18): a rec is never a rel
            "[a=>b].eq((a=>b))                                                         % false",
            // a rec holds its whole sum, so eq compares one rec at a time, barriering nothing; a stream of recs compares
            // as one polynomial once merged (Marko, 2026-12-18: "avoid stream wide as much as possible")
            "{[a=>b],[a=>c]}.eq([a=>{b,c}])                                            % {2}false",
            "{[a=>b],[a=>c]}>-.eq([a=>{b,c}])                                          % true",
            "{[a=>b],[a=>c]}>-.neq([a=>b])                                             % true",
    }, delimiter = '%')
    public void testARecComparesByItsFacts(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE LATTICE OF WALKS (Marko, 2026-12-03): a rec is a bag of traversals, so meet keeps the traversals both recs hold at the
     * lesser point coefficient and join the traversals either holds at the greater, whatever layout writes a traversal; the empty rec is the
     * bottom. The last rows are one step of the simple-traversal recurrence: the 3-traversals whose prefix and suffix are both
     * simple are the meet of the left and right products, so a traversal that repeats a vertex inside (a=>b=>c=>b,
     * c=>b=>c=>a) is gone and only the closed ones, head = tail, are left to drop.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>{{2}b,c}].meet([a=>{b,d}])                                           % [a=>b]",
            "[a=>{{2}b,c}].join([a=>{b,d}])                                           % [a=>{{2}b,c,d}]",
            "[a=>{2}b].meet([a=>{3}b])                                                % [a=>{2}b]",
            "[a=>{2}b].join([a=>{3}b])                                                % [a=>{3}b]",
            "[a=>1].meet([a=>5])                                                      % [=>]",
            "[a=>1].join([a=>1])                                                      % [a=>1]",
            "[a=>1].plus([a=>1])                                                      % [a=>{2}1]",
            "[a=>b].meet([=>])                                                        % [=>]",
            "[a=>b].join([=>])                                                        % [a=>b]",
            "[a=>[b=>c]].meet([a=>(b=>c)])                                            % [a=>[b=>c]]",
            "[a=>(b=>c)].meet([a=>(b=>d)])                                            % [=>]",
            "[a/b=>c,a/d=>e].meet([a/b=>c])                                           % [a/b=>c]",
            "[a=>{2}b].meet([a=>{2}b].join([a=>c]))                                   % [a=>{2}b]",
            "[a=>{2}b].join([a=>{2}b].meet([a=>c]))                                   % [a=>{2}b]",
            "[a=>[b=>c]].meet([a=>[b=>c]])                                            % [a=>[b=>c]]",
            "[a=>[b=>c]].join([=>])                                                   % [a=>[b=>c]]",
            "[=>].join([a=>[b=>c]])                                                   % [a=>[b=>c]]",
            "[a=>[b=>c],d=>e].meet([a=>[b=>c]])                                       % [a=>[b=>c]]",
            "[a=>[b=>c],d=>e].meet([a=>[b=>c],f=>g])                                  % [a=>[b=>c]]",
            "{2}[a=>b].meet({2}[a=>b])                                                % {2}[a=>b]",
            "[a=>b].join({2}[a=>b])                                                   % [a=>{2}b]",
            "{2}[a=>b].meet([a=>{3}b,c=>d])                                           % {2}[a=>b]",
            "{3}[a=>b,c=>d].meet([a=>{2}b,c=>{5}d])                                   % {3}[a=>b,c=>d]",
            "[a=>{1,5}b].meet([a=>{2,3}b])                                            % [a=>{1,3}b]",
            "[a=>{1,5}b].join([a=>{2,3}b])                                            % [a=>{2,5}b]",
            "[a=>b,c=>d].meet({[a=>b],[c=>e]})                                        % [a=>b]",
            "[a=>(b=>c),b=>c].meet([b=>c,a=>(b=>c)])                                  % [a=>(b=>c),b=>c]",
            "[a=>(b=>c),b=>(c=>a),c=>(a=>b)].mult([a=>b,b=>c,c=>a,c=>b]).meet([a=>b,b=>c,c=>a,c=>b].mult([a=>(b=>c),b=>(c=>a),c=>(a=>b)])) % [a=>[b=>[c=>a]],b=>[c=>[a=>b]],c=>[a=>[b=>c]]]",
            "[a=>(b=>c),b=>(c=>a),c=>(a=>b)].mult([a=>b,b=>c,c=>a,c=>b])                                                                 % [a=>[b=>[c=>{a,b}]],b=>[c=>[a=>b]],c=>[a=>[b=>c]]]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheLatticeOfTraversals(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE HADAMARD PRODUCT (Marko, 2026-12-24), {@code hmult}, sugar {@code =o=}: each entry of the lhs rec meets each
     * entry of the argument as two arrows do, key with key and value with value, and the products sum into one rec
     * written into the lhs, whose type and vid pass through. A nested rec meets a nested rec entry by entry, a stream
     * meets the other member by member, two uris meet where either tests the other, keeping the one the other
     * generalizes, and code or a type keeps a value for which it returns something. The points multiply, a path key is
     * one key, [=>] is the zero and [_=>_] the one.
     */
    @ParameterizedTest
    @TestData({"card -> rec::T@card", "aged -> rec::T[?[name=>str::T,age=>int::T]]@aged"})
    @CsvSource(value = {
            // an entry meets itself, and two different entries multiply to the zero
            "[a=>1] =o= [a=>1]                                  % [a=>1]",
            "[a=>1] =o= [a=>2]                                  % [=>]",
            "[a=>1] =o= [b=>1]                                  % [=>]",
            "[a=>1,b=>2] =o= [a=>1]                             % [a=>1]",
            "[a=>1,b=>2] =o= [a=>1,b=>2]                        % [a=>1,b=>2]",
            // the points multiply, on the values and the argument's own
            "[a=>{2}1] =o= [a=>{3}1]                            % [a=>{6}1]",
            "[a=>1].hmult({{3}[a=>1]})                          % [a=>{3}1]",
            "{{2}[a=>1]}.hmult({[a=>1]})                        % {2}[a=>1]",
            // a counted nested rec keeps its point, the other's spread onto its values: either order is one polynomial
            "[a=>{2}[b=>1]] =o= [a=>{3}[b=>1]]                  % [a=>[b=>{6}1]]",
            "[a=>{3}[b=>1]] =o= [a=>{2}[b=>1]]                  % [a=>[b=>{6}1]]",
            // [_=>_] is the one, on either side
            "[a=>1,b=>{2,3}] =o= [_=>_]                         % [a=>1,b=>{2,3}]",
            "[_=>_] =o= [a=>1,b=>{2,3}]                         % [a=>1,b=>{2,3}]",
            "[_=>_] =o= [_=>_]                                  % [_=>_]",
            // a stream meets the other member by member, a stream of recs as their sum: the product is bilinear
            "[a=>{1,2}] =o= [a=>_]                              % [a=>{1,2}]",
            "[a=>{1,2}] =o= [a=>{2,3}]                          % [a=>2]",
            "[a=>{1,2},b=>3] =o= [_=>2]                         % [a=>2]",
            "[{a,b}=>1] =o= [a=>_]                              % [a=>1]",
            "[a=>1,b=>2].hmult({[a=>_],[b=>_]})                 % [a=>1,b=>2]",
            // a nested rec meets a nested rec entry by entry, and its empty product is no entry
            "[a=>[b=>1,c=>2]] =o= [a=>[b=>_]]                   % [a=>[b=>1]]",
            "[a=>[b=>1]] =o= [a=>[b=>2]]                        % [=>]",
            "[a=>[b=>1]] =o= [a=>_]                             % [a=>[b=>1]]",
            // a path key is one key, as the lattice reads it
            "[a/b=>1] =o= [a=>[b=>1]]                           % [=>]",
            "[a/b=>1] =o= [a/b=>1]                              % [a/b=>1]",
            // two uris meet where either tests the other, keeping the one the other generalizes
            "[a=>1] =o= [#=>1]                                  % [a=>1]",
            "[#=>1] =o= [a=>1]                                  % [a=>1]",
            "[a/b=>1] =o= [<a/+>=>1]                            % [a/b=>1]",
            "[<a/+>=>1] =o= [a/b=>1]                            % [a/b=>1]",
            "[<a/+>=>1] =o= [<a/#>=>1]                          % [<a/+>=>1]",
            "[<a/#>=>1] =o= [<a/+>=>1]                          % [<a/+>=>1]",
            "[a/b=>1] =o= [<c/+>=>1]                            % [=>]",
            // code or a type keeps a value for which it returns something, and never maps it
            "[a=>5] =o= [a=>is(gt(3))]                          % [a=>5]",
            "[a=>5] =o= [a=>is(gt(9))]                          % [=>]",
            "[a=>5] =o= [a=>plus(1)]                            % [a=>5]",
            "[a=>5] =o= [a=>int::T]                             % [a=>5]",
            "[5=>a] =o= [int::T=>_]                             % [5=>a]",
            // a rel meets a rel end by end, and a lst a lst by lst's product
            "[a=>(b=>c)] =o= [a=>(_=>c)]                        % [a=>(b=>c)]",
            "[a=>[1,2]] =o= [a=>[_,2]]                          % [a=>[1,2]]",
            "[a=>[1,2]] =o= [a=>[1,3]]                          % [=>]",
            // the lhs's type passes through, and the argument's is not compared
            "card::[name=>'ada'] =o= [_=>_]                     % card::[name=>'ada']",
            "[name=>'ada'] =o= card::[name=>'ada']              % [name=>'ada']",
            // the lhs's type checks the product, which it may no longer admit
            "aged::[name=>'ada',age=>3] =o= [_=>_]              % aged::[name=>'ada',age=>3]",
            "aged::[name=>'ada',age=>3] =o= [name=>_]           % <ERROR>",
            // the product is the lhs rec's one mutated form, written where it lives, and a read is no place
            "/hmult/r -> [a=>1,b=>2]; @/hmult/r.hmult([a=>_]); */hmult/r       % [a=>1]",
            "/hmult/s -> [a=>1,b=>2]; */hmult/s.hmult([a=>_]); */hmult/s       % [a=>1,b=>2]",
            // the zero annihilates
            "[a=>1] =o= [=>]                                    % [=>]",
            "[=>] =o= [a=>1]                                    % [=>]",
    }, delimiter = '%')
    public void testRecHmult(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * WHAT THE HADAMARD PRODUCT DOES NOT TAKE YET IS REFUSED BY NAME, as at a lst's position: two instructions or types
     * that meet at one key or value, and a run of keys. A fail that code returns comes back with its own message (Marko,
     * 2026-12-23).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>is(gt(0))] =o= [a=>is(lt(9))]          % the Hadamard product of two instructions or types at one position",
            "[{2}uri::T=>int::T] =o= [a=>1]              % the Hadamard product of a run of keys",
            "[a=>5] =o= [a=>throw('bad')]                % bad",
    }, delimiter = '%')
    public void testRecHmultRefusesWhatItDoesNotTakeYet(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }
}
