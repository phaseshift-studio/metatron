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

package studio.phaseshift.metatron.isa.m;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.TestReport;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.q.DocQTest;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.Tuple;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.MONAD_OUT;
import static studio.phaseshift.metatron.Tokens.PER_INST;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

@TestReport
public class mInstSetTest extends AbstractInstSetTest {

    // /m is required and loaded automatically in AbstractInstSetTest
    // so providing null here ensures /m isn't double loaded
    public mInstSetTest() {
        super(() -> null);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "mtest_test::[sample=>[run=>[start(1)],expect=>1]]>>sample>>expect % 1",
            "mtest_test::[sample=>[run=>[start(1)],expect=>{-1}1]].count() % 1",
            "mtest_test::[sample=>[run=>{-1}1,expect=>1]] % <ERROR>",
            "mtest_test::[1=>[run=>[start(1)],expect=>1]] % <ERROR>"
    })
    void checksTestSuiteType(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "0x010203.deriv(0x0102) % 0x03",
            "0x010203.deriv(0x02) % noobj",
            "[a,b,c].deriv([a,b]) % [c]",
            "[a,b] ∂ [a,b] % [,]",
            "[a,b].deriv([x]) % [noobj]",
            "[a,b].deriv([,]) % [a,b]",
            "[{a,b},c].deriv([{a,b}]) % [{2}c]",
            "\"hello\".deriv(\"he\") % \"llo\"",
            "\"hello\".deriv(\"x\") % noobj"
    })
    void derivative(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void checksModuleType() {
        final var instset = rec(Map.of(uri("pattern"), uri("/module_type_fixture/#")), f("/m/instset"), null);
        final Obj test = Machine.parse("mtest_test::[sample=>[run=>[start(1)],expect=>1]]");
        final Obj markdown = str("# Sample", f("/m/web/mime/markdown"), null);
        final Obj html = str("<html><body><h1>Sample</h1></body></html>", f("/m/web/mime/html"), null);
        final var type = T(f("/m/module"));
        final Obj module = rec(uri("instset"), instset, uri("doc"), objs(markdown, html), uri("test"), test);
        assertTrue(module.test(type), () -> "expected a module: " + module);
        assertFalse(rec(uri("instset"), instset, uri("doc"), objs(markdown, str("plain text")), uri("test"), test)
                            .test(type), "the documentation must include HTML");
        assertFalse(rec(uri("instset"), instset, uri("doc"), objs(markdown, markdown), uri("test"), test)
                            .test(type), "two Markdown documents do not supply the two formats");
    }

    @Test
    public void testDocs() {
        assertTrue(new mInstSet().qs().elements().anyMatch(q -> q.<QProc>as().pattern().equals(f("docq"))));
        DocQTest.testWritingDocs(new mInstSet());
        DocQTest.analyzeDocs(new mInstSet());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "a=>b=>c.rng()                                                                  % b=>c",
            "a=>b=>c.dom()                                                                  % a",
            // a rel merges into its own sum, itself (Marko, 2026-12-17: "we don't want to jump carrier sets")
            "a=>b=>c>-                                                                      % a=>(b=>c)",
            "a=>b=>c>-.>-                                                                   % a=>(b=>c)",
            "a=>b=>c.count()                                                                % 1",
            "1=>2=>c.>>                                                                     % 2=>c",
            /// ////////////////////////////////////////////////////////////////////////////////////////
            "(a=>(b=>c)).rng()                                                                     % b=>c",
            "(a=>(b=>c)).dom()                                                                     % a",
            "(a=>(b=>c))>-                                                                      % a=>(b=>c)",
            // its ends come apart by a stream template
            "(a=>(b=>c))-<{dom(),rng()}                                                         % {a,b=>c}",
            "(a=>(b=>c)).count()                                                                % 1",
            "(1=>(2=>c)).>>                                                                     % 2=>c"
    }, delimiter = '%')
    public void testRelCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            // each obj of the lhs is one sorted run, and its members merge whole, recs as recs
            "{[[a=>1],[a=>3]],[[a=>2],[a=>4]]}.kmerge(>>a)             % [[a=>1],[a=>2],[a=>3],[a=>4]]",
            "{[[a=>3]],[[a=>1],[a=>2]],[[a=>0],[a=>4]]}.kmerge(>>a)    % [[a=>0],[a=>1],[a=>2],[a=>3],[a=>4]]",
            // ...so a lone lst is one run, merged as it stands
            "[[a=>1],[a=>2],[a=>3]].kmerge(>>a)                        % [[a=>1],[a=>2],[a=>3]]",
            "{[1,3,332],[0,1,4,5,3333]}.kmerge(_)                      % [0,{2}1,3,4,5,332,3333]",
    }, delimiter = '%')
    public void testKmerge(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ORDER AND ITS COMBINER BULK EQUALS ALIKE (Marko, 2026-11-18: equal objs sort to one index as a point). Each
     * distinct value takes one index with its whole point coefficient, whether its equals came bulked ({@code {0,0}} is parsed as
     * {@code {2}0}) or arrived apart ({@code {1,2}.mult(0)} hands on two 0s), so a bag's sort and the merge of its
     * parts' sorts answer the same lst: {@code law_shard} recombines {@code order} through {@code kmerge}. Both bulk as
     * a stream does (Marko, 2026-11-20: there is no nested stream), {@code order} before it sorts, so equals that a
     * projection's ties sort apart still share one index.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // a bag's sort: the equals a bulked literal holds, and the equals the sort meets, take one index each
            "{0,0}.order()                                % [{2}0]",
            "{1,2}.mult(0).order()                        % [{2}0]",
            "{1,2,3,4,5,6}.mod(3).order()                 % [{2}0,{2}1,{2}2]",
            "{1,2,3,4,5,6}.mod(3).order(neg())            % [{2}2,{2}1,{2}0]",
            "{1,2,3,4,5,6}.mod(3).order().count()         % 1",
            // ties under a projection: mod(2) puts 3 level with the 1s, and the bulk ahead of the sort still joins them
            "{1,3,5}.mod(4).order(mod(2))                 % [{2}1,3]",
            // the merge of its parts' sorts: the same lsts
            "{[0],[0]}.kmerge()                           % [{2}0]",
            "{[0,1,2],[0,1,2]}.kmerge()                   % [{2}0,{2}1,{2}2]",
            "{[2,1,0],[2,1,0]}.kmerge(neg())              % [{2}2,{2}1,{2}0]",
            // no runs merge to the merge's identity, as order of nothing is the empty lst
            "kmerge()                                     % [,]",
            "order()                                      % [,]",
            // ...and the merge: whichever run a tie draws from first, every 1 shares one index
            "{[1,3],[1,3],[1]}.kmerge(mod(2))             % [{3}1,{2}3]",
    }, delimiter = '%')
    public void testOrderAndKmergeBulkEqualsAlike(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A DECLARED ORDER COMPARES AND SORTS (Marko, 2026-12-02): int, real, str and bool declare a poset whose order
     * projection is {@code id()}, so they order as themselves, and bool, with no comparisons of its own, takes the ones
     * every type with a declared order gets. uri declares one too (Marko, 2026-12-24), its order of specificity: over the
     * scheme, the host, the machine and the path, a pattern before the patterns that hold it and two names letter by
     * letter; kmerge, inf and law_poset's bounds read it as the comparisons do. A type that declares no order (rec) cannot
     * be compared, whether compared, sorted or bounded, directly or through a projection, and two carriers share no order.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "true.gt(false)                                 % true",
            "false.lt(true)                                 % true",
            "{true,false}.order()                           % [false,true]",
            "5.gt(2.plus(1))                                % true",
            "{3,1,2}.is(gt(1)).order()                      % [2,3]",
            "1.5.lt(2.5)                                    % true",
            "'b'.gte('a')                                   % true",
            "{'b','c','a'}.order()                          % ['a','b','c']",
            "<b>.gt(<a>)                                    % true",
            "{<b>,<a>}.order()                              % [a,b]",
            "{<b>,<a>}.sup()                                % b",
            "{</a/#>,</a/b>,</a/+>}.order()                 % [/a/b,/a/+,/a/#]",
            "{[a=><b>],[a=><a>]}.order(>>a)                 % [[a=>a],[a=>b]]",
            "</a/+>.lt(</a/#>)                              % true",
            "</a/#>.lte(</a/#>)                             % true",
            "</a/b>.gte(</a/+>)                             % false",
            "{</a/#>,</a/b>,</a/+>}.inf()                   % /a/b",
            "{[</a/b>,</a/#>],[</a/+>]}.kmerge()            % [/a/b,/a/+,/a/#]",
            "{</a/b>,</a/+>,</a/#>}.is(gt(</a/b>)).is(gt(</a/+>))   % /a/#",
            "{[a=>2],[a=>1]}.order()                        % <ERROR>",
            "[a=>1].gt([a=>2])                              % <ERROR>",
            "{[a=>2],[a=>1]}.sup()                          % <ERROR>",
            "{[b=>[a=>2]],[b=>[a=>1]]}.order(>>b)           % <ERROR>",
            "{1,'a'}.order()                                % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testADeclaredOrderComparesAndSorts(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @Test
    public void testBareStartQProcParses() {
        final var parsed = ObjmtronSerializer.parse("start?no_shard({'z','a','x','d','j'})");
        assertFalse(parsed.isFail(), "expected bare start to parse, but got: " + parsed);
    }

    @Test
    public void testFullSlaveSerializationParses() {
        final String msg = "block(block(start?no_shard=true({'z','a','x','d','j'}).order?lst<=str{*}(id()).vid(f0279456)))";
        final var parsed = ObjmtronSerializer.parse(msg);
        assertFalse(parsed.isFail(), "expected full slave serialization to parse, but got: " + parsed);
    }

    @Test
    public void testStartSeedObjsSurvivesSerialization() {
        final var parsed = ObjmtronSerializer.parse("start?no_shard=true({'z','a','x','d','j'})");
        final String serialized = ObjmtronSerializer.single().write(parsed);
        assertTrue(serialized.contains("{'z','a','x','d','j'}"), "seed should survive serialization, got: " + serialized);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "start({1,2,3})                                                                  % {1,2,3}",
            "start({1})                                                                      % 1",
            "start(1)                                                                        % 1",
            "start(1,2,3)                                                                    % {1,2,3}",
            "start(1,{4}2,3,3,3)                                                             % {1,{4}2,{3}3}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testStart(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "'123'.select('\\d')                                                             % ['1','2','3']",
            "'abcd'.select('[a-z]{2}')                                                       % ['ab','cd']",
            "'ab3cd'.select('([a-z]+)(\\d?)([a-z]?)')                                        % [['ab3c','ab','3','c'],['d','d','','']]",
            "'ab3cd'.select('(?<a>[a-z]+)(?<b>\\d?)(?<c>[a-z]?)')                            % [['ab3c','ab','3','c'],['d','d','','']]",
            "'ab3cd'.select('\\d*')                                                          % ['','','3','','','']",
            "'ab3cd'.select('\\d+')                                                          % ['3']",
            "'ab3cd'.select('\\d{2}')                                                        % [,]",
            "'241G'.select('(\\d+)([KMGT])')                                                  % [['241G','241','G']]",
            "'241G 502G'.select('(\\d+)([KMGT])')                                             % [['241G','241','G'],['502G','502','G']]",
            "'foo:bar'.select('(\\w+):(\\w+)')                                                % [['foo:bar','foo','bar']]",
            "'a1b2c3'.select('([a-z])(\\d)')                                                  % [['a1','a','1'],['b2','b','2'],['c3','c','3']]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testStrCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}.take(0)                                                              % {,}",
            "{1,2,3,4}.take(1)                                                              % {1}",
            "{1,2,3,4}.take(2)                                                              % {1,2}",
            "{1,2,3,4}.take(3)                                                              % {1,2,3}",
            "{1,2,3,4}.take(4)                                                              % {1,2,3,4}",
            "{1,2,3,4}.take(5)                                                              % {1,2,3,4}",
            "{int{4}::1,2,3,4}.take(5)                                                      % {int{4}::1,2}",
            /// /////////////////////////////////////////////////////////////////////////////////////////////
            "{1,2,3,4}.skip(0)                                                              % {1,2,3,4}",
            "{1,2,3,4}.skip(1)                                                              % {2,3,4}",
            "{1,2,3,4}.skip(2)                                                              % {3,4}",
            "{1,2,3,4}.skip(3)                                                              % {4}",
            "{1,2,3,4}.skip(4)                                                              % {,}",
            "{1,2,3,4}.skip(5)                                                              % {,}",
            "{int{4}::1,2,3,4}.skip(5)                                                      % {3,4}",
            "{int{4}::1,2,3,4,5}.skip(5)                                                    % {3,4,5}",
            /// ////////////////////////////////////////////////////////////////////////////////////////////
            "{1,2,3,4,5}.skip(2).take(2)                                                    % {3,4}",
            "{int{2}::1,2,3,4,5}.skip(2).take(2)                                            % {2,3}",
            "{int{3}::1,2,3,4,5}.skip(2).take(2).count()                                    % 2",
            /// ////////////////////////////////////////////////////////////////////////////////////////////
            "{1,2,3,4}.filter(gt(2)).count()                                                % 2",
            "{1,2,3,4}.filter(gt(2)).take(1)                                                % {3}",
            "{1,2,3,4}.filter(gt(2)).take(2)                                                % {3,4}",
            /// ////////////////////////////////////////////////////////////////////////////////////////////
            "{1,1}.inst?int<=int{2}(){ sum() }                                              % 2",
            "{1,1,1,1}.inst?int<=int{2}(){ sum() }                                          % int{2}::2",
            "{1,1,2,3}.inst?int<=int{2}(){ sum() }                                          % {2,5}",
            "{1,1,2,2,3,5}.inst?int<=int{2}(){ sum() }                                      % {2,4,8}",
            "{1,1,2,2,3,5,7}.inst?int<=int{2}(){ sum() }.catch('X')                          % {2,4,8,\"X\"}",
            // a short page is out of an exact dom (Marko, 2026-12-11), and a range takes it: int{1,2} is up to two
            "{1,2,3,4,5}.inst?int<=int{1,2}(){ sum() }                                       % {3,7,5}",
            "{1,2,3,4,5,6,7,8}.inst?int<=int{4}(){ sum() }.catch('X')                        % {10,26}",
            "{1,2,3,4,5,6,7,8}.inst?int<=int{1}(){ sum() }.catch('X')                        % {1,2,3,4,5,6,7,8}",
            "{1,2,3,4,5,6,7,8}.inst?int<=int{*}(){ sum() }.catch('X')                        % 36",
            "{1,2,3,4,5,6,7,8}.inst?int<=int{+}(){ sum() }.catch('X')                        % 36",
            "{1,2,3,4,5,6,7,8}.inst?int<=int{10}(){ sum() }.catch('X')                       % 36",
            // "{1,2,3,4,5,6,7,8}.inst?int<=int{-10}(){ sum() }.catch('X')                       % \"X\",
            //"{1,2,3,4,5,6,7,8}.inst?int{-*}<=int{3}(){ sum().take(-3) }.catch('X')                       % 36",
            //"{1,2,3,4,5,6,7,8}.inst?int<=int{1000}(){ sum() }.catch('X')                      % \"X\"",  // TODO: this is a bug
            "{1,1,2,2,3,3,4,4}.inst?int<=int{2}(){ sum() }.catch(10)                        % {2,4,6,8}",
            // A BOUNDED DOM IS A LAZY BARRIER: after a mapper each obj is its own monad, and its page gathers them, a
            // page at a time, the last one short where a range takes it and refused where the dom is exact
            "{1,2,3,4,5,6}.plus(1).sum?<=int{1,2}()                                         % {5,9,13}",
            "{1,2,3,4,5}.plus(1).sum?<=int{1,2}()                                           % {5,9,6}",
            "{1,2,3,4,5}.plus(1).sum?<=int{2}().catch('X')                                  % {5,9,\"X\"}",
            "{1,2,3,4,5,6,7,8}.plus(1).inst?int<=int{4}(){ sum() }                          % {14,30}",
            // each instruction pages apart, and a page drains before the gather after it, after the gather before it. A
            // pager answers what its definition does, an int a page, so a pager right after it keeps its stated {2}
            "{1,2,3,4,5,6,7,8}.plus(1).sum?<=int{2}().sum?<=int{2}()                        % {14,30}",
            "{1,2,3,4,5,6,7,8}.plus(1).sum?<=int{2}().plus(1).sum?<=int{2}()                % {16,32}",
            "{1,2,3,4,5,6}.plus(1).sum?<=int{1,2}().sum()                                   % 27",
            "{1,2,3}.sum().plus(1).sum?<=int{1,2}()                                         % 7",
            "{(a=>1),(a=>2),(b=>3),(b=>4)}.as(rel::T).sum?<=rel{2}().count()                % 2",
            // A WINDOWED IDENTITY BULKS A WINDOW AT A TIME (Marko, 2026-12-17: id?<=int{1,3}): a stated window selects
            // the bag id, which hands each window on as its page gathered it, equal members bulked
            "{1,1,1,2,2,3}.plus(1).id?<=int{1,3}()                                          % {{3}2,{2}3,4}",
            "{1,2,3,4,5,6,7}.mod(2).id?<=int{1,3}()                                         % {{4}1,{3}0}",
    }, delimiter = '%')
    public void testSkipLimitCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN EXACT PAGE REFUSES A SHORT LAST PAGE: a dom of {@code int{3}} pages the left-hand side three at a time, so five
     * objects leave a short page of two, which the domain does not take. A ranged dom, {@code int{1,3}}, admits the
     * short page, an exact dom on a multiple pages as stated, and a short page with no full page before it is the
     * whole left-hand side and runs.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.inst?lst<=int{2}(){ >-[,] }      % {[1,2],[3,4],[5,6]}",
            "{1,2,3,4,5,6}.inst?lst<=int{3}(){ >-[,] }      % {[1,2,3],[4,5,6]}",
            "{1,2,3,4,5}.inst?lst<=int{1,3}(){ >-[,] }      % {[1,2,3],[4,5]}",
            "{1,2}.inst?lst<=int{3}(){ >-[,] }              % {[1,2]}",
            "{1,2,3,4,5}.inst?lst<=int{3}(){ >-[,] }        % <ERROR>",
            "{1,2,3,4,5,6}.inst?lst<=int{4}(){ >-[,] }      % <ERROR>",
    }, delimiter = '%')
    public void testAnExactPageRefusesAShortLastPage(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * WHAT RUNS AFTER A WINDOW MEETS IT BULKED (Marko, 2026-12-17: id?<=int{1,3}): the six objs of
     * {@code {1,2,3,4,5,6}.mod(2)} pass one window of six as {@code {{3}1,{3}0}}, so neg runs twice, where with no window
     * it runs six times. A profile counts an instruction's runs as its monads out.
     */
    @Test
    public void testAWindowedIdentityBulksWhatRunsAfterIt() {
        assertEquals(2L, runs("{1,2,3,4,5,6}.mod(2).id?<=int{1,6}().neg()", 3));
        assertEquals(6L, runs("{1,2,3,4,5,6}.mod(2).neg()", 2));
    }

    private static long runs(final String code, final int inst) {
        final Obj report = ObjmtronSerializer.eval(code + ".profile()");
        return report.asRec().at(uri(PER_INST)).lstValue().get(inst).asRec().at(uri(MONAD_OUT)).intValue();
    }

    /**
     * TAKE IS UP TO ITS COUNT, ONE OBJ AS A STREAM (Marko, 2026-11-26: {@code take?int{0,5}<=int{*}(5)} is "up to 5",
     * and {@code take(-1)} is no negative coefficient). The count is of positions, never a coefficient: a single obj
     * gave the count its coefficient, so {@code 1.take(5)} was {@code {5}1}, and {@code 1.skip(5)} ({@code {-4}1}) and
     * {@code [1,2,3]>-.take(-1).take(-1)} ({@code {-1}3}) failed take's range. Copies of one obj are the same obj from
     * either end, so a negative count takes as many of them as a positive one. A range of copies is taken bound for
     * bound, and what a stream has left after one is a range too, so the member after it is maybe taken ({@code {?}}).
     * Take and skip are {@code A{*}<=A{*}}, so the element type flows on from one to the next: the skip after a take
     * reads {@code int{*}}, where it read {@code #{*}}. A one-obj instruction after them resolves at runtime, as after
     * any stream that may be empty ({@code Inst.Helper.appliesPerObject}), so a stream of two types still maps.
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '~', value = {
            "1.take(5)                                                                      % 1",
            "1.take(5).count()                                                              % 1",
            "1.skip(5)                                                                      % noobj",
            "1.take(0)                                                                      % noobj",
            "1.skip(0)                                                                      % 1",
            "{3}1.take(2)                                                                   % {2}1",
            "{3}1.skip(2)                                                                   % 1",
            "{3}1.take(7)                                                                   % {3}1",
            // a gather's argument reads the whole lhs, its count with it
            "{3}5.take(count())                                                             % {3}5",
            "{3}1.skip(3)                                                                   % noobj",
            "{3}1.skip(7)                                                                   % noobj",
            "{1,2}.take(1).take(5)                                                          % 1",
            "1.range(0,3)                                                                   % 1",
            // from the end
            "3.take(-1)                                                                     % 3",
            "3.skip(-1)                                                                     % noobj",
            "{3}1.take(-1)                                                                  % 1",
            "{3}1.skip(-1)                                                                  % {2}1",
            "{3}1.take(-7)                                                                  % {3}1",
            "[1,2,3]>-.take(-1).take(-1)                                                    % 3",
            "[1,2,3]>-.skip(-2).skip(-1)                                                    % noobj",
            "[1,2,3]>-.take(-2)                                                             % {3,2}",
            "[1,2,3]>-.skip(-1)                                                             % {2,1}",
            // a range of copies
            "{2,7}1.take(5)                                                                 % {2,5}1",
            "{2,7}1.skip(5)                                                                 % {0,2}1",
            "{2,7}1.take(1)                                                                 % 1",
            "{2,7}1.skip(1)                                                                 % {1,6}1",
            "{2,7}1.take(9)                                                                 % {2,7}1",
            "{2,7}1.skip(9)                                                                 % noobj",
            "{int{2,7}::1,2}.take(5)                                                        % {{2,5}1,{?}2}",
            "{int{2,7}::1,2}.skip(5)                                                        % {{0,2}1,{?}2}",
            // a span: a value's span curls up its copies, and a type's range of copies is no longer divided by its span
            // (fURI.c threw on {1,2}/{1,3}; fURITest.testCountWrite asserts the copies, as a type keeps its own vid)
            "{3}5{3}.take(4)                                                                % {4}5",
            "{3}5{3}.skip(4)                                                                % {5}5",
            "{1,3}int::T.take(2).count()                                                    % 2",
            "{1,3}int::T.skip(2).count()                                                    % 1",
            // a stream of two types
            "{2,'ab'}.take(2)                                                               % {2,'ab'}",
            "{2,'ab'}.skip(1)                                                               % 'ab'",
            "{2,'ab'}.take(-1)                                                              % 'ab'",
            "{2,'ab'}.take(2).count()                                                       % 2",
            "{2,'ab'}.take(2).plus(_)                                                       % {4,'abab'}",
            "{2,'ab'}.skip(1).plus(_)                                                       % 'abab'",
            // the element type flows through
            "{1,2,3}.take(2).skip(1).explain()>>format.has('skip +int[{][*][}]::T').count() % 1",
            "{1,2,3}.skip(1).take(1).explain()>>format.has('take +int[{][*][}]::T').count() % 1",
            "{1,2,3}.range(0,2).explain()>>format.has('take +int[{][*][}]::T +int[{][*][}]::T').count() % 1",
    }, delimiter = '%')
    public void testTakeIsUpToItsCount(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A WINDOW IS A SKIP AND A TAKE (Marko, 2026-11-26): {@code range(i,n)} is {@code skip(i).take(n)}, its offset skip's
     * count and its length take's. The body read n as a length, but {@code range_skip_take} rewrote literal bounds to
     * {@code skip(i).take(n - i)}, reading n as an end, so {@code range(1,4)} answered {@code {2,3,4}} while
     * {@code range(1,map(4))} answered {@code {2,3,4,5}}. A window running backwards took from the end:
     * {@code range(3,1)} was {@code skip(3).take(-2)}, all of {@code {4,5}}. A literal bound and a computed one now
     * answer the same window, and a negative length takes the last of what follows the offset, as {@code take(-n)} does.
     * A negative offset skips the last objs, as {@code skip(-n)} does, and that lays what is left out from the end
     * ({@code skip(-2)} is {@code {3,2,1}}), so the window after it is {@code {3,2}}, not {@code {1,2}}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5}.range(1,4)                       % {2,3,4,5}",
            "{1,2,3,4,5}.range(1,map(4))                  % {2,3,4,5}",
            "{1,2,3,4,5}.range(1,2)                       % {2,3}",
            "{1,2,3,4,5}.range(1,map(2))                  % {2,3}",
            "{1,2,3,4,5}.range(3,1)                       % 4",
            "{1,2,3,4,5}.range(3,map(1))                  % 4",
            "{1,2,3,4,5}.range(3)                         % 4",
            "{1,2,3,4,5}.range(4,3)                       % 5",
            "{1,2,3,4,5}.range(0,0)                       % noobj",
            "{1,2,3,4,5}.range(2,-2)                      % {5,4}",
            "{1,2,3,4,5}.range(2,map(-2))                 % {5,4}",
            "{1,2,3,4,5}.range(-2,2)                      % {3,2}",
            "{1,2,3,4,5}.range(-2,map(2))                 % {3,2}",
            "{1,2,3,4,5}.range(map(1),4)                  % {2,3,4,5}",
            "{3}5.range(1,1)                              % 5",
            "{3}5.range(1,map(1))                         % 5",
            "{1,2,3,4,5}.range(1,4).count()               % 4",
    }, delimiter = '%')
    public void testRangeIsASkipAndATake(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @TestData({"tagkeys/field:A -> [temp=>17]"})
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "*<tagkeys/field%3AA/temp>          | 17",
            "*<tagkeys/+:S/temp>                | <field%3AA>=>[S=>temp=>17]",
            "5.inst(k=>*tagkeys){ *<k/field%3AA/temp> } | 17",
            "5.inst(k=>*tagkeys){ *<k/+:S/temp> } | <field%3AA>=>[S=>temp=>17]",
            "5.inst(k=>[alias=>!*tagkeys]){ *<k/alias/+:S/temp> } | <field%3AA>=>[S=>temp=>17]",
            "5.inst?rel{*}<=int(k=>[10,20]){ *<k/+:E/> } | {0=>[E=>[0=>10]],1=>[E=>[1=>20]]}",
            "5.inst(k=>[m=>[town=>[name=>'Taos']]]){ *<k/+/town/name/> } | m/town/name=>'Taos'",
            "5.inst(k=>[m=>[town=>[name=>'Taos']]]){ *<k/+:M/town/name:T/> } | m=>[M=>town=>[T=>[m/town/name=>'Taos']]]",
            "19.to(<tagkeys/field%3AA/temp>).map(*<tagkeys/field%3AA/temp>) | 19",
    })
    void testRelativeLiteralTag(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @TestData(value = {"1@take/a", "2@take/b", "3@take/c",
            "stations -> [mesa=>[temp=>18],taos=>[temp=>23]]",
            "people -> [marko=>[name=>'Marko',town=>[name=>'Santa Fe']],sandy=>[name=>'Sandy',town=>[name=>'Taos']],paris=>[name=>'Paris',town=>[name=>'Paris']]]",
            "observations -> [rows=>{[temp=>17],[temp=>22]}]",
            "ranges -> [start=>{1,2},end=>{2,3}]",
            "reports -> [rows=>{{2}[time=>11,depth=>1],[time=>12,depth=>2]}]",
            "mail -> [messages=>[m1=>[time=>11,depth=>1],m2=>[depth=>1,time=>12],m3=>[time=>13],m4=>[time=>11,depth=>1]]]"})
    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            "from(take/+).count()                                                         % 3",
            "from(take/+).filter(gt(1)).count()                                           % 2",
            "from(take/+).filter(gt(1)).take(1).count()                                   % 1",
            "*<people/{+/town,+}/name>                        % {'Santa Fe','Marko','Taos','Sandy',{2}'Paris'}",
            "*<people/{+/town:A,+:B}/name>                    % {marko=>[A=>town=>name=>'Santa Fe',B=>name=>'Marko'],sandy=>[A=>town=>name=>'Taos',B=>name=>'Sandy'],paris=>[A=>town=>name=>'Paris',B=>name=>'Paris']}",
            "*<{people/+/town:A/name,people/+:B/name}>          % {marko=>[A=>town=>name=>'Santa Fe',B=>name=>'Marko'],sandy=>[A=>town=>name=>'Taos',B=>name=>'Sandy'],paris=>[A=>town=>name=>'Paris',B=>name=>'Paris']}",
            "*<people/+/{town/name:T,name:P}>                 % {marko=>[T=>town=>name=>'Santa Fe',P=>name=>'Marko'],sandy=>[T=>town=>name=>'Taos',P=>name=>'Sandy'],paris=>[T=>town=>name=>'Paris',P=>name=>'Paris']}",
            "*<stations/mesa/temp:T>.plus(*<stations/mesa/temp:T>) % mesa=>[T=>[temp=>{2}18]]",
            "*<stations/mesa/temp:T>.mult(([T=>temp=>18]=>sampled)) % mesa=>sampled",
            "*<stations/mesa/temp:T>.rng().mult([18=>warm])   % [T=>[temp=>[18=>warm]]]",
            "*<stations/mesa/temp:T>.isa(rel::T).count()       % 1",
            "from(<stations/+/temp:T>)                       % {mesa=>[T=>temp=>18],taos=>[T=>temp=>23]}",
            "*<stations/+:S/temp:T>                           % {mesa=>[S=>[T=>temp=>18]],taos=>[S=>[T=>temp=>23]]}",
            "*<stations/+:B>                                  % {mesa=>[B=>[temp=>18]],taos=>[B=>[temp=>23]]}",
            "*<stations/+:B/>                                 % {mesa=>[B=>[mesa=>[temp=>18]]],taos=>[B=>[taos=>[temp=>23]]]}",
            "*<stations/+/temp:T/>                            % {mesa=>[T=>[mesa/temp=>18]],taos=>[T=>[taos/temp=>23]]}",
            "*<stations/+:B/temp:T/>                          % {mesa=>[B=>[T=>[mesa/temp=>18]]],taos=>[B=>[T=>[taos/temp=>23]]]}",
            // an unlabeled listing below a label lies in the label's rec, so the arrow it captures is a rec of one key too
            "*<stations/+:S/temp/>                            % {mesa=>[S=>[mesa/temp=>18]],taos=>[S=>[taos/temp=>23]]}",
            "*<stations/mesa:B/>                              % stations=>[B=>mesa=>[temp=>18]]",
            "*<stations/{mesa:B/,mesa/temp:T}>                 % stations=>[B=>mesa=>[temp=>18],T=>mesa=>temp=>18]",
            "*<stations/{+:B/,+/temp:T}>                      % {mesa=>[B=>[mesa=>[temp=>18]],T=>temp=>18],taos=>[B=>[taos=>[temp=>23]],T=>temp=>23]}",
            "*<stations/{mesa/temp:M,taos/temp:T}>            % stations=>[M=>mesa=>temp=>18,T=>taos=>temp=>23]",
            "*<stations/{+:S,+/temp:T}>                     % {mesa=>[S=>[temp=>18],T=>temp=>18],taos=>[S=>[temp=>23],T=>temp=>23]}",
            "*<stations/{+/temp:T,+:S/temp:U}>              % {mesa=>[T=>temp=>18,S=>[U=>temp=>18]],taos=>[T=>temp=>23,S=>[U=>temp=>23]]}",
            "*<stations/+:S/temp>                            % {mesa=>[S=>temp=>18],taos=>[S=>temp=>23]}",
            "from(<stations/+:S/temp>).count()               % 2",
            "*<ranges/{start:A,end:A}>                         % ranges=>[A=>[start=>2,end=>2]]",
            "*<ranges/{start:A,end:B}>                         % ranges=>[A=>start=>{1,2},B=>end=>{2,3}]",
            "*<reports/rows/{time:A,depth:B}>                 % rows=>[A=>time=>{{2}11,12},B=>depth=>{{2}1,2}]",
            "*mail/messages/+/{time:A,depth:B}                % {m1=>[A=>time=>11,B=>depth=>1],m2=>[A=>time=>12,B=>depth=>1],m4=>[A=>time=>11,B=>depth=>1]}",
            "*<mail/messages/+/{time:A,depth:B}>              % {m1=>[A=>time=>11,B=>depth=>1],m2=>[A=>time=>12,B=>depth=>1],m4=>[A=>time=>11,B=>depth=>1]}",
            "*<{mail/messages/+:M,mail/messages/+:M/time:A}> % {m1=>[M=>[time=>11,depth=>1,A=>time=>11]],m2=>[M=>[time=>12,depth=>1,A=>time=>12]],m3=>[M=>[time=>13,A=>time=>13]],m4=>[M=>[time=>11,depth=>1,A=>time=>11]]}",
            "*<mail/messages/{m1,m3}/{time:A,depth:B}>         % messages=>[A=>m1=>time=>11,B=>m1=>depth=>1]",
            "*<mail/messages/{m1,m2}/{time:A,depth:B}>        % messages=>[A=>[m1=>time=>11,m2=>time=>12],B=>[m1=>depth=>1,m2=>depth=>1]]",
            "*<mail/messages/+/{time:A,depth:A}>              % noobj",
            "*<stations/{mesa,taos}/temp:T>                   % stations=>[T=>[mesa=>temp=>18,taos=>temp=>23]]",
            "*<observations/rows:S/temp>                     % observations=>[S=>rows=>temp=>{17,22}]",
            // a repeated tag keeps each arm's traversals to the values both arms reach, each at its own point
            "x -> [a=>{{2}5,6},b=>{5,{3}6,7}]; *<x/{a:A,b:A}>  % x=>[A=>[a=>{{2}5,6},b=>{5,{3}6}]]",
    }, delimiter = '%')
    public void testGatherAfterRead(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // a generic one-obj inst (side, filter, vid: dom A{1}) right after a bulk seed (int{6}) binds A to the seed's
    // element type. Left unbound, its rng fell back to # and the reducer after it could not resolve, so it ran per
    // obj: {1,2,3,4,5,6}.side(plus(1)).sum() answered {1,2,3,4,5,6}.
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.side(plus(1)).sum()                                              % 21",
            "{1,2,3,4,5,6}.plus(1).side(plus(1)).sum()                                      % 27",
            "{1,2,3,4,5,6}.side(plus(1)).count()                                            % 6",
            "{1,2,3,4,5,6}.side(plus(1)).side(plus(1)).sum()                                % 21",
            "{1,2,3,4,5,6}.side(plus(1)).side(plus(1)).count()                              % 6",
            "{1,2,3,4,5,6}.side(plus(1)).sum().plus(1)                                      % 22",
            "{1,2,3,4,5,6}.side(plus(1)).plus(1)                                            % {2,3,4,5,6,7}",
            "{1,2,3,4,5,6}.side(plus(10)).filter(gt(3)).sum()                               % 15",
            "{1,2,3}.side(_).sum()                                                          % 6",
            "{3}2.side(plus(1)).sum()                                                       % 6",
            "{int{2}::1,2,3}.side(plus(1)).sum()                                            % 7",
            "{1.0,2.0}.side(plus(1.0)).sum()                                                % 3.0",
            "{\"a\",\"b\"}.side(plus(\"c\")).sum()                                          % \"ab\"",
            "{1,2,3,4}.filter(gt(2)).sum()                                                  % 7",
            "{1,2,3,4}.filter(gt(2)).side(plus(1)).sum()                                    % 7",
            // ... and so does a generic one-or-none inst (is, map: dom A{?}), which the processor takes one obj at a time
            // too (2026-12-02): {1,2,3,4}.is(gt(0)).sum() answered {1,2,3,4}, and over nothing, noobj for the seed
            "{1,2,3,4}.is(gt(0)).sum()                                                      % 10",
            "{1,2,3,4}.is(gt(2)).sum()                                                      % 7",
            "{1,2,3,4}.is(gt(9)).sum()                                                      % 0",
            "{1.0,2.0}.is(gt(5.0)).sum()                                                    % 0.0",
            "{1,2,3,4}.map(5).sum()                                                         % 20",
            "{1,2,3,4}.is(gt(2)).side(plus(1)).count()                                      % 2",
            "{1,2,3}.vid(abc).sum()                                                         % 6",
            // a noobj argument is no true, and a noobj lhs is no obj to keep: is answers noobj either way
            "3.is(false)                                                                    % noobj",
            "{1,2,3}.is(false).count()                                                      % 0",
            "is(true)                                                                       % noobj",
            "{1,2,3}.is(gt(5)).is(true)                                                     % noobj",
    }, delimiter = '%')
    public void testGatherAfterSeed(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{4}1.plus?int{5}<=int{5}(2)                                                    % <ERROR>",
            // "{1,4}1.plus?int{3}<=int{3}(2)                                                    % <ERROR>",
            // "{2,4}1.plus?int{3}<=int{3}(2)                                                  % <ERROR>",
    }, delimiter = '%')
    public void testUnsolvableMonads(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "map(_)                                                                       % noobj",
            "1.map(_)                                                                     % 1",
            "1.map(noobj)                                                                 % noobj",
            "1.map?int{?}<=int(noobj)                                                     % noobj",
            "1.map?{0}<=int(noobj)                                                        % noobj",
            "1.map?{0}<=int(noobj)                                                        % noobj",
            "1.map?{0}<=int(int{0}::100)                                                  % noobj",
            "1.map?{0}<=int(int{0}::100)                                                  % noobj",
            "{1,2,3,4}.map(_).plus(2)                                                     % {3,4,5,6}",
            "{1,2,3,4}.map(+2)                                                            % {3,4,5,6}",
            "{1,2,3,4}.map(map(+2))                                                       % {3,4,5,6}",
            "{1,2,3,4}.map(map(map(map(map(map(+2))))))                                   % {3,4,5,6}"
    }, delimiter = '%')
    public void testMap(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A keyed branch call routes by its keys. A location names a local machine ({@code <~>} this one, {@code <::>} the
     * root, which is this test's own; {@code <.>} is no place, reserved for switching dimensions), and a host would
     * ship. A bare key ({@code local}) is a path relative to this machine, and one that names no machine is refused.
     * EVERY KEY IS HANDED THE WHOLE LHS (Marko, 2026-11-28: a branch is the + of its members), so a {@code ?split} on
     * the branch or on a key, the deal it once stated, fails, a copy as much as a part. A DEAL IS A PARTITION BY HASH:
     * each member goes down the lane of the label it hashes to ({@code east} or {@code west}, labels run here), a
     * weight drawing more members to its label ({@code {3}<east>} draws 2, 3 and 4), and a hash places each member
     * alike whatever the partition's grain, where a positional deal under a {@code {1}} dom handed every member to the
     * first key. A query on the branch itself is every key's default, and a key's own overrides it. A SEEDED lane — a
     * program that starts from its own {@code start(...)} — takes none of the lhs, and a branch of seeded lanes alone
     * is the initial form, {@code branch?<={0}(…)} (Marko, 2026-11-05).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.branch(<~> => plus(2))                                                                        % 3",
            // . is reserved for switching dimensions (ruling 18): no place a lane runs at
            "1.branch(<.> => plus(2))                                                                        % <ERROR>",
            "1.branch(<~> => plus(2), <::> => plus(3))                                                       % {3,4}",
            "1.branch(local => plus(2))                                                                      % <ERROR>",
            "1.branch(<~> => 23)                                                                             % 23",
            "1.branch(<~> => plus(2), <~> => plus(3))                                                        % {3,4}",
            "1.branch(+2, +4)                                                                                % {3,5}",
            "1.branch(+2, +4, +8, +16, +32)                                                                  % {3,5,9,17,33}",
            "1.map{2}(2).neg()                                                                               % {2}-2",
            "1.branch(map{2}(2).neg(), map(4).neg())                                                         % {{2}-2,-4}",
            "{1,2,3,4}.branch?<=int{*}(<~> => plus(100), <::> => plus(200)).sum()                            % 1220",
            "{1,2,3,4}.branch(<~> => plus(100), <::> => plus(200))                                           % {101,102,103,104,201,202,203,204}",
            "{1,2,3,4}.branch?dom=int{*}&split=part(<~> => count(), <::> => count())                         % <ERROR>",
            "{1,2,3,4}.branch?split=copy(<~> => plus(100), <::> => plus(200))                                % <ERROR>",
            "{1,2,3,4}.branch?<=int{*}(</.?split=part> => count(), <~> => count())                           % <ERROR>",
            "{1,2,3,4}.branch?<=int{*}(</.?split=part> => count(), <~?split=part> => count())                % <ERROR>",
            "{1,2,3,4,5,6,7,8}.branch?<=int{*}(<~> => count(), </.?split={3}part> => count())                % <ERROR>",
            "{1,2}.branch?<=int{*}(</.?split=block> => count())                                              % <ERROR>",
            "{1,2,3,4,5,6,7,8}.partition(hash([<east>,<west>]) => {<east> => count(), <west> => count()})            % {2}4",
            "{1,2,3,4,5,6,7,8}.partition(hash([{3}<east>,<west>]) => {<east> => count(), <west> => count()})         % {7,1}",
            "{1,2,3,4,5,6,7,8}.partition(hash([<east>,<west>]) => {<east> => plus(100), <west> => plus(200)}).sum()  % 1236",
            "1.partition(hash([<east>,<west>]) => {<east> => count(), <west> => count()})                            % 1",
            "{1,2,3,4,5,6,7,8}.partition?<=int{?}(hash([<east>,<west>]) => {<east> => plus(100), <west> => plus(200)}) % {201,202,203,204,105,106,107,108}",
            "branch?<={0}(<~> => start({1,2}).plus(10), <::> => start({3,4}).plus(20))                       % {11,12,23,24}",
            "branch?<={0}(<~> => start({1,2}).plus(10), <::> => start({3,4}).plus(20)).sum()                 % 70",
            "{5,6}.branch(<~> => start({1,2}).plus(10), <::> => plus(20))                                    % {{2}11,{2}12,25,26}",
    }, delimiter = '%')
    public void testBranchRoutes(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE GRAIN OF AN ORDERED BRANCH: its dom coefficient says how much of the lhs one call holds. Under the default,
     * {@code {?}}, a call holds one obj and every member applies to it. Under a batching grain ({@code {n}} a page,
     * {@code {*}} the whole lhs) a call holds a bag, and every member runs over it as a keyed lane does,
     * {@code start(bag).member}: a map meets one obj at a time, a fold meets the whole bag, and the objs keep their own
     * multiplicity. So the grain changes how often a fold folds, never what a map makes, and a span runs the same terms
     * under either grain: {@code 0.{4}branch(plus(1),id())} is the binomial row 1 4 6 4 1, the span-and-point
     * article's live proof, which a {@code {*}} grain once rendered as {@code fail{42}} (2026-11-13). A CALL THAT STATES
     * NO GRAIN TAKES THE MEET OF ITS MEMBERS' DOMAINS (Marko, 2026-12-27), each member's the domain of its head: the
     * whole lhs when every head gathers, so a branch of folds folds the stream once; one obj at a time when any head
     * takes one; refused when no point coefficient lies in every member's domain. A stated grain still wins.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{3,2}.branch(id())                               % {3,2}",
            "{3,2}.branch?<=int{*}(id())                      % {3,2}",
            "{3,2}.branch?<=int{*}(plus(1))                   % {4,3}",
            "{3,2}.branch?<=int{*}(plus(1),id())              % {4,{2}3,2}",
            "{3}5.branch(plus(1))                             % {3}6",
            "{3}5.branch?<=int{*}(plus(1))                    % {3}6",
            "{1,2,3}.branch(sum(),count())                    % {6,3}",
            "{1,2,3}.branch?<=int{*}(sum(),count())           % {6,3}",
            "{1,2,3}.branch?<=int{?}(sum(),count())           % {{4}1,2,3}",
            "{1,2,3,4,5}.{sum(),count()}                      % {15,5}",
            "{1,2,3,4,5}.{sum(),count(),sup(),inf()}          % {15,{2}5,1}",
            "{1,2,3}.{sum(),plus(1)}                          % {1,{2}2,{2}3,4}",
            "{1,2,3}.branch?<=int{*}(sum(),plus(1))           % {6,2,3,4}",
            "{1,2,3}.branch(plus(1).count(),plus(2).count())  % {6}1",
            "{1,2}.branch(count().plus(1),count().plus(2))    % {3,4}",
            "{1,2,3,4}.branch(sum(),inst?int<=int{2}(){ sum() })                            % {{2}3,{2}7}",
            // typed folds alone gather, and a typed map keeps one obj at a time beside a generic fold
            "{1,2,3}.{sum(),sum().plus(1)}                    % {6,7}",
            "{1,2,3}.branch(plus(1),count())                  % {2,3,4,{3}1}",
            // a value runs as the map that emits it, and id takes one obj at a time
            "{1,2,3}.branch(10,count())                       % {{3}10,{3}1}",
            "{1,2,3}.branch(id(),sum())                       % {{2}1,{2}2,{2}3}",
            // a contract that takes each obj whole takes one obj at a time
            "{[a=>1],[b=>2]}.branch(plus([c=>3]),count())     % {[a=>1,c=>3],[b=>2,c=>3],{2}1}",
            // a span runs a gathering branch over the whole stream each run, and so does a repeat of it, which takes
            // its code's grain: the bsp form, as the stated repeat?<=int{*} is
            "{1,2,3}.{3}{sum(),count()}                       % {11,2}",
            "{1,2,3}.repeat?<=int{*}(code=>branch(sum(),count()),until=>loop()?>2)  % {11,2}",
            "{1,2,3}.repeat(code=>branch(sum(),count()),until=>loop()?>2)          % {11,2}",
            // a template applies its slots, so slots that gather fold the stream once, and a slot that takes one obj
            // keeps the template one obj at a time
            "{1,2,3,4,5}.-<[sum(),count(),sup(),inf()]        % [15,5,5,1]",
            "{1,2}.-<[_,sum()]                                % {[1,1],[2,2]}",
            "{1,2,3,4}.branch?<=int{2}(count())               % {1,2,3,4}.branch?<=int{2}(<~> => count())",
            "noobj.branch?<=int{*}(count())                   % noobj.branch?<=int{*}(<~> => count())",
            "2.{2}branch(plus(1),id())                        % {4,{2}3,2}",
            "0.{4}branch(plus(1),id())                        % {4,{4}3,{6}2,{4}1,0}",
            "5.{2}branch(plus(1),mult(2))                     % {7,12,11,20}",
            "0.{4}branch?<=int{*}(plus(1),id())               % {4,{4}3,{6}2,{4}1,0}",
            "0.{0,2}branch?<=int{*}(plus(1),id())             % {{3}0,{3}1,2}",
    }, delimiter = '%')
    public void testBranchGrain(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A BRANCH WHOSE MEMBERS NO POINT COEFFICIENT SERVES IS REFUSED BY NAME (Marko, 2026-12-27): pages of two beside
     * pages of three have an empty meet, refused where the call resolves, outside the selector's catch, so the caller
     * sees it with the type checks off as well.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.branch(inst?int<=int{2}(){ sum() },inst?int<=int{3}(){ sum() })  % no point coefficient satisfies the requirements of all branches",
    }, delimiter = '%')
    public void testBranchGrainRefusesByName(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }

    /**
     * A host-bearing key names a PLACE: the program ships through the peer's eval override. The loop client's far
     * side is this machine, so the row proves the route ran without needing a socket.
     */
    @Test
    public void testBranchRoutesToAConnectedPlace() {
        final Network network = Machine.current().network();
        Network.Helper.connect(network, f("loop://self"));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://self> => plus(2))", "3");
        } finally {
            // reach is per level and a peer left behind would make every later test in this VM look distributed
            network.drop(f("loop://self"));
        }
    }

    /**
     * The branch contract is OPEN-KEYED: its args are a rec whose key is a TYPE ({@code uri::T}), so the caller
     * supplies the places and their programs. The tid keeps an args component — it is not the zero-argument
     * claim — and the parameter names stay on the argument poly.
     */
    @Test
    public void testBranchDeclaresOpenRouteArgs() {
        final Inst branch = Machine.read(mInstSet.BRANCH_INST_TID).stream()
                .filter(Obj::isObjInst)
                .map(Obj::asInst)
                .filter(i -> mInstSet.BRANCH_INST_TID.equals(i.tid().basePath()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("branch is not registered"));
        assertTrue(branch.args().isRec(), "branch declares rec::T args");
        assertTrue(branch.args().asRec().elements().findFirst().orElseThrow().first().isType(),
                   "the rec key is a TYPE (uri::T), not a name");
        assertTrue(branch.tid().hasArgs(), "the args component is kept");
        assertFalse(branch.tid().args().isEmpty(), "an open route arg is not the zero-argument claim");
    }

    /**
     * What a print answers, and what it printed: the evaluation's stdout is bound to a capture here, as a host that
     * runs an evaluation binds one (a ws session's frame, an mcp tool call), so the text is received with the test and not
     * on the process's terminal. {@code \n} in the printed column is a line break; an empty one printed nothing.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "print(_)                                                                       % noobj         % noobj",
            "1.print(_)                                                                     % 1             % 1",
            "1.print(+2)                                                                    % 1             % 3",
            "{1,2,3,4}.print(_).plus(2)                                                     % {3,4,5,6}     % 1234",
            "{1,2,3,4}.print(+2)                                                            % {1,2,3,4}     % 3456",
            // print hands on what it takes (A => A): a fold after it still folds the whole stream, not each obj alone
            "{1,2,3,4}.print(_).sum()                                                       % 10            % 1234",
            // the stream is stepped an instruction at a time: every print, then every println
            "{1,2,3,4}.print(_).println(_).count()                                          % 4             % 12341\\n2\\n3\\n4\\n",
            "1.5.print(_).plus(1.0)                                                         % 2.5           % 1.5",
            "1.plus(0).plus::(2)                                                            % 3             %",
            // println ends its line as it prints it: on noobj too, where the newline was printed once per lhs member
            "println(\"x\")                                                                 % noobj         % x\\n",
            "2.println(_,\"!\")                                                             % 2             % 2!\\n",
            // a print's markup is rendered for the terminal, and a capture keeps the text without the color codes
            "print(\"{{g}}go{{X}}\")                                                        % noobj         % go",
            // "1.plus::(2)                                                                    % 3"
    }, delimiter = '%')
    public void testPrint(final String code, final String expected, final String printed) {
        final mSystem.Capture capture = new mSystem.Capture();
        capture.run(() -> AbstractMetatronTest.checkCodeParseApply(LOG, code, expected));
        assertEquals(null == printed ? "" : printed.replace("\\n", "\n"), capture.text(), code);
    }

    @Test
    public void testNestedEvaluationPerformance() {
        long previousEvalTime = 0;
        long previousParseTime = 0;
        long parseThreshold = 400;
        long evalThreshold = 50;
        int maxSteps = 10;
        for (int steps = 1; steps < maxSteps; steps++) {
            StringBuilder sb = new StringBuilder("start(1).");
            sb.append("map(".repeat(steps));
            sb.append("+2");
            sb.append(")".repeat(steps));
            LOG.warn("testing level %s nest with %s", steps, Graphitty.string(sb.toString()));
            final Tuple.Quartet<Obj, Long, Obj, Long> parseResult = AbstractMetatronTest.checkParsePerformance(LOG, () -> mParser.m_code().parse(sb.toString()).get(), NoObj::noobj);
            LOG.warn("\tcompilation: %s", parseResult.get0());
            final long evalAbsoluteValue = Math.abs(previousEvalTime - parseResult.get3());
            final long parseAbsoluteValue = Math.abs(previousParseTime - parseResult.get1());
            assertInstanceOf(Call.class, parseResult.get0());
            LOG.warn("\t| prev pars: {{y}}%-15d{{X}} - current pars: {{y}}%-15d{{X}} | = %s %-10d",
                     previousParseTime,
                     parseResult.get1(),
                     parseAbsoluteValue > parseThreshold ? "{{r}}" : "{{g}}",
                     parseAbsoluteValue);
            previousParseTime = parseResult.get1();
            assertEquals(jnt(3), parseResult.get2());
            //assertTrue(previousClock < result.get1());

            LOG.warn("\t| prev eval: {{y}}%-15d{{X}} - current eval: {{y}}%-15d{{X}} | = %s %-10d",
                     previousEvalTime,
                     parseResult.get3(),
                     evalAbsoluteValue > evalThreshold ? "{{r}}" : "{{g}}",
                     evalAbsoluteValue);
            previousEvalTime = parseResult.get3();
            assertTrue(parseAbsoluteValue <= parseThreshold, "parse threshold exceeded");
            //assertTrue(evalAbsoluteValue <= evalThreshold, "eval threshold exceeded");
        }
    }


    @ParameterizedTest
    @CsvSource(value = {
            "1.-<[_,_]>-                                                            % {2}1",
            "1.-<[_,_]>-                                                            % int{2}::1",
            "1.-<[_,_]>-                                                            % int{2,2}::1",
            "1.plus{-1}?int{??}<=int(1)                                             % int{-1}::2",
            "1.plus(_)                                                              % 2",
            "1.plus(2)                                                              % 3",
            "1.plus(1.plus(1))                                                      % 3",
            "{1,2,3}._                                                              % {1,2,3}",
            "{1,2,3}.plus(2)                                                        % {3,4,5}",
            "{int{10}::1}.plus(_)                                                   % int{10}::2",
            "int{10}::2.plus(_)                                                     % int{10}::4",
            "{1,2,3}>-._.plus(_)                                                    % {2,4,6}",
            "{1,2,3}>-.plus(_)                                                      % {2,4,6}",
            "{1,2,3}._.plus(_)                                                      % {2,4,6}",
            "{1,2,3}.plus(2.plus(3))                                                % {6,7,8}",
            "{1,2,3}.plus(1.plus(3.plus(1)))                                        % {6,7,8}",
            "{1,2,3}.plus(_)                                                        % {2,4,6}",
            "{1,2,3}.plus(id())                                                     % {2,4,6}",
            "{1,2,3}.plus(mult(1))                                                  % {2,4,6}",
            "{1,2,3}.plus(plus(1))                                                  % {3,5,7}",
            "{1,2,3}.plus(plus(map(1)))                                             % {3,5,7}",
            "{1,2,3}.plus(plus(_))                                                  % {3,6,9}",
            "{1,2,3}.plus(plus(mult(1)))                                            % {3,6,9}",
            // MERGE ///
            "{1,2,3}>-                                                              % {1,2,3}",
            "{1=>2,2=>3,3=>4}>-[,].as(rec::T)                                       % [0=>(1=>2),1=>(2=>3),2=>(3=>4)]",
            "{1,1,2,2,2,3}>-                                                        % {1,1,2,2,2,3}",
            "{1,2,3}>-[,]                                                           % [1,2,3]",
            "[1=>2,2=>3,3=>4].plus([=>])                                            % [1=>2,2=>3,3=>4]",
            "{(1=>2),(2=>3),(3=>4)}>-[=>]                                           % [1=>2,2=>3,3=>4]",
            "{1,2,3}>-noobj                                                         % {1,2,3}",
            "{1,2,3}>-[noobj]                                                       % [1,2,3,noobj]",
            "[1=>2,2=>3,3=>4]>-                                                     % [1=>2,2=>3,3=>4]",
            "[1=>2,2=>3,3=>4]-<                                                     % {[1=>2],[2=>3],[3=>4]}",
            "[1=>2,2=>3,3=>4].type()                                                % rec::T",
            "[1=>2,2=>3,3=>4]>-.type?#<=#{*}()                                      % rec::T",
            "[(1=>2),(2=>3),(3=>4)].type()                                          % lst::T",
            "[(1=>2),(2=>3),(3=>4)]>-.type()                                        % {rel::T,rel::T,rel::T}",
            "{(1=>2),(2=>3),(3=>4)}>-[noobj=>noobj]                                 % [1=>2,2=>3,3=>4]",
            "{(z=>c),(2=>3),(a=>f)}>-[noobj=>noobj]                                 % [z=>c,2=>3,a=>f]",
            "{1,2}>-[3,4]                                                           % [1,2,3,4]",
            "{1,2,3,4}>-{,}                                                         % {1,2,3,4}",
            "{1,2,2,2,3,3,4}>-{,}                                                   % {1,2,2,2,3,3,4}",
            "{3,4}>-{1,2}                                                           % {1,2,3,4}",
            "{2,3,4}>-{1,2,2}                                                       % {1,2,2,2,3,4}",
            "{1,2,3}>-{1}                                                           % {1,1,2,3}",
            "{1,2,3}>-1                                                             % {1,1,2,3}",
            "{(a=>1),(b=>2)}>-[=>]                                                  % [a=>1,b=>2]",
            "(a=>1)>-[b=>2]                                                         % [a=>1,b=>2]",
            "(b=>2)>-[a=>1]                                                         % [b=>2,a=>1]",
            // SPLIT //
            "{1,2,4}-<|[?=1=>+10,?=2=>+20,?=3=>+30,?=4=>+40].>>                      % {11,22,44}",
            "{1,2,3}.map(noobj)                                                     % noobj",
            "{1,2,3}-<?lst<=int{*}([,])                                             % [,]",
            "{1,2,3}-<?lst{*}<=int([_])                                             % {[1],[2],[3]}",
            "{1,2,3}-<?lst<=int{*}([_])                                             % [{1,2,3}]",
            "{1,2,3}-<?rec<=int{3}([=>])                                            % [=>]",
            "{1,2,3}-<?rec<=int{*}([=>])                                            % [=>]",
            "{1,2,3}.>-[,].map(noobj)                                               % noobj",
            "{1,2,3}.>-[,]-<[>>0]                                                   % [1]",
            "{1,2,3}.-<[noobj=>noobj]                                               % {3}[=>]",
            "{1,2,3}.map?int<=real(1)                                               % <ERROR>",
            "{1,2,3}.inst?int<=int{3}(){1}                                          % 1",
            "{1,2,3}.inst{3}?int<=int{3}(){1}                                       % int{3}::1",
            "{int{2}::1,int{2}::2,int{2}::3}.inst{3}?int<=int{3}(){1}               % int{6}::1",
            "{1,2,3}.map?int<=int(1)                                                % int{3}::1",
            "{1,2,3}-<1                                                             % int{3}::1",
            "{1,2,3}-<{1,2}                                                         % {int{3}::1,int{3}::2}",
            "{1,2,3}-<{1,1,1,2}                                                     % {int{9}::1,int{3}::2}",
            // "{1,2,3}-<?rec<=int{*}[>-.is(gt(1))=>_,>-.is(gt(2))=>_].sum?rec<=rec{*}()     % [is(gt(1))=>{2,3},is(gt(2))=>3]",
            "{1,2,3}-<{is(gt(1)), is(gt(2))}                                        % {2,3,3}",
            "{1,2,3}.split({is(gt(1)), is(gt(2))})                                  % {int{2}::3,2}",
            "{1,2,3}.split({is(gt(1)), is(gt(2)), 3})                               % {2,int{5}::3}",
            "{1,2,3}-<?lst{0,3}<=int([is(gt(1)), is(gt(2))])                        % {[noobj,noobj],[2,noobj],[3,3]}",
            "{1,2,3}-<?lst{0,3}<=int([is(gt(1)), is(gt(2))])>-                      % {2,3,3}",
            "{1,2,3}-<?lst{0,3}<=int([is(gt(1)), is(gt(2))])>-.>-[,]                % [2,int{2}::3]",
            "{1,2,3}.>-{3,3,2}                                                      % {3,3,2,3,2,1}",
            "{1,2,3}.>-{3,3,2}                                                      % {int{1}::1,int{2}::2,int{3}::3}",
            "{1,2,3}>-.-<?lst<=int{*}[_]                                            % [{1,2,3}]",
            "{1,2,3}>-.-<?lst<=int{*}[_]._/>-\\_                                    % [1,2,3]",
            "{1,2,3}>-.-<?lst<=int{*}[_,_,_]                                        % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.-<?lst<=int{*}lst::[_,_,_]                                   % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.-<?lst<=int{*}[_,_,_]_/sum()\\_                              % [18]",
            "{1,2,3}>-.-<?lst<=int{*}[_,_,_]_/sum()\\_>-                            % 18",
            "{1,2,3}>-.-<?lst<=int{*}[_,_,_]_/sum()\\_>-{,}                         % 18",
            "{1,2,3}>-.id().-<?lst<=int{*}[_,_,_]                                   % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.id().-<?lst<=int{*}lst::[_,_,_]                              % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.id().-<?lst<=int{*}[_,_,_]._/sum()\\_                         % [18]",
            "{1,2,3}>-.id().-<?lst<=int{*}[_,_,_]._/sum()\\_>-                       % 18",
            "{1,2,3}>-.id().-<?lst<=int{*}[_,_,_]._/sum()\\_>-{,}                    % 18",
            //
            "{1,2,3}>-[,]-<[>-,>-,>-]                                    % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-[,]-<lst::[>-,>-,>-]                               % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.>-[,].-<[>-,>-,>-]                                               % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.>-[,].-<[_,_,_]                                               % [[1,2,3],[1,2,3],[1,2,3]]",
            "{1,2,3}>-.>-[,].-<lst::[>-,>-,>-]                                          % [{1,2,3},{1,2,3},{1,2,3}]",
            "{1,2,3}>-.>-[,].-<[>-,>-,>-]_/>-.sum()\\_                                     % [18]",
            "{1,2,3}>-.>-[,].-<[>-,>-,>-]_/>-.sum()\\_>-                                   % 18",
            "{1,2,3}>-.>-[,].-<[>-,>-,>-]_/>-.sum()\\_>-{,}                                % 18",
            "{1,2,3}>-.id?A<=A().-<[_,_,_]                                          % {[1,1,1],[2,2,2],[3,3,3]}",
            "[a=>1,b=>2,c=>3]-<.-<|[dom()=>rng().is(gt(0))]                               % {a=>1,b=>2,c=>3}",
            "[a=>1,b=>2,c=>3]-<.-<|[dom()=>rng().is(gt(2))]                               % c=>3",
            "{1,2,3}.-<?lst<=int([_,_,_])                                           % {[1,1,1],[2,2,2],[3,3,3]}",
            // MULT //
            "{1,2,3}.mult(10)                                                       % {int{1}::10,int{1}::20,int{1}::30}",
            "{int{2}::1,int{3}::2,int{4}::3}.mult(10)                               % {int{2}::10,int{3}::20,int{4}::30}",
            "int{50}::10.mult(10)                                                   % int{50}::100",
            // COUNT/SUM/PROD //
            "{2}3.prod()                                                            % 9",
            "{1,2,3}.sum().prod()                                                   % 6",
            "{1,2,3}.prod().sum()                                                   % 6",
            "{1,2,3}.sum?int<=int{3}().sum?int<=int()                               % 6",
            "{1,2,3}._.sum()._.sum()._.sum()                                        % 6",
            "{1,2,3,4}.id{5}().count()                                              % 20",
            "{1,2,3,4}.id{3}().count()                                              % 12",
            "{1,2,3,4}.is(gt(5)).count()                                            % 0",
            "{1,2,3,4}.count()                                                      % 4",
            "{1,2,3,4}.count{2}().sum()                                             % 8",
            "{1,2,3,4}.sum{2}()                                                     % int{2}::10",
            "{1,2,3,4}.sum{2}().count()                                             % 2",
            "{1,2,3,4,5,6}.sum?int<=int{2}().count()                                % 3",
            // a pager answers one page at a time, so the cut after it gathers every page's answer: it states no dom
            "{1,2,3,4,5,6}.sum?int<=int{2}().move(<::>).count()                        % 3",
            // a rec or rel sum pages as an int sum does (Marko, 2026-12-17): eight rels in pages of two fold to five,
            // as c=>5 and a=>567 share a page and keep their two heads
            "{[a=>2],[a=>4],[b=>4],[c=>5]}.sum?<=rec{2}()                           % {[a=>{2,4}],[b=>4,c=>5]}",
            "{(a=>2),(a=>4),(b=>4),(b=>5),(c=>5),(a=>567),(a=>3),(a=>7)}.sum?<=rel{2}().count()   % 5",
            "{1,2,3,4}.sum?int<=int{+}()                                            % 10",
            "{1,2,3,4}.count?int<=int()                                             % int{4}::1",
            //  "{1,2,3,4}.count?int<=int{2}()                                          % int{2}::2",
            "{1,2,3,4}.count?int<=int{4}()                                          % int::4",
            "{1,2,3,4}.count?int<=int{3,10}()                                       % int::4",
            "{1,2,3,4}.sum?int<=int{1,7}()                                          % 10",
            "{1,2,3,4}.sum{2}?int<=int{1,7}()                                       % int{2}::10",
            "{1,2,3,4}.sum{2}?int<=int{1,7}().sum()                                 % int::20",
            "{1,2,3,4}.sum{2}?int<=int{1,7}().sum()-<[_,_]>-.sum?int<=int{2}()      % int::40",
            "{1,2,3,4}.sum{2}?int<=int{1,7}().sum()-<[_,_].>-                       % int{2}::20",
            "{1,2,3,4}.sum{2}?int<=int{1,7}().sum()-<[_,_].select([_,_])>-          % int{2}::20",
            "{1,2,3,4}.sum{2}?int<=int{1,7}().sum().id{2}()                         % int{2}::20",
            "{1,2,3,4,5,6}.sum?int<=int()                                           % {1,2,3,4,5,6}",
            "{1,2,3,4,5,6}-<[_]>-.sum()                                             % 21",
            "{1,2,3,4,5,6}-<[_]>-.sum{2}()                                          % int{2}::21",
            "{1,int{2}::2,3,4,5,6}-<[_]>-.sum{2}()                                  % int{2}::23",
            "{int{2}::1,int{2}::2,int{2}::3}.sum?int<=int{2}()                      % {2,4,6}",
            "{int{2}::1,int{2}::2,int{2}::3}.sum?int<=int{1,2}()                    % {2,4,6}",
            // two objects are one batch of a {1,3} dom, not three taken and an anti-object left over
            "{2,2}.sum?int<=int{1,3}()                                              % 4",
            "{2,2}.prod?int<=int{1,3}()                                             % 4",
            // after a mapper the page gathers the monads it is handed (the lazy barrier): 3,3,3 and 4,4,5, where each
            // bulked monad once paged alone ({9,8,5})
            "{1,1,1,2,2,3}.plus(2).sum?int<=int{1,3}()                              % {9,13}",
            "{1,2,3,4}.>-[,]-<[>-.count(),>-.count()]                        % [4,4]",
            "{1,2,3,4}.>-[,]-<[>-.count(),>-.count()]>-                      % int{2}::4",
            "{1,2,3,4}.is(gt(2)).count()                                            % 2",
            "int{50}::10.mult(10).count()                                           % int{1}::50",
            "int{50}::10.mult(10).sum()                                             % 5000",
            "int{50}::10-<{mult(10),mult(1)}                                        % {int{50}::100,int{50}::10}",
            "{50}10-<{mult(10),mult(1)}                                             % {{50}100,{50}10}",
            "int{50}::10-<{mult(10),mult(1)}.count()                                % 100",
            "int{50}::10-<{mult(10),mult(1)}.sum()                                  % 5500",
            "{int{50}::10}-<{mult(10),mult(1)}                                      % {int{50}::100,int{50}::10}",
            "{int{50}::10}-<{mult(10),mult(1)}.count()                              % 100",
            "{int{50}::10}-<{mult(10),mult(1)}.sum()                                % 5500",
            "{int{50}::10,int{10}::5}-<{mult(10),mult(1)}                           % {int{50}::100,int{10}::50,int{50}::10,int{10}::5}",
            "{int{50}::10,int{10}::5}-<{mult(10),mult(1)}.count()                   % 120",
            "{int{50}::10,int{10}::5}-<{mult(10),mult(1)}.sum()                     % 6050",
            "{int{50}::10,int{10}::5}-<{mult(10),mult(1)}.sum{2}().sum()            % 12100",
            "{[1,2],[3,4,5],[6,7,8]}>-[,]                                           % [[1,2],[3,4,5],[6,7,8]]",
            "{[1,2],[3,4,5],[6,7,8]}>-[,]==[>-,>-,>-]                               % [{1,2},{3,4,5},{6,7,8}]",
            "{[1,2],[3,4,5],[6,7,8]}>-[,]==[>-,>-,>-]>-                             % {{1,2},{3,4,5},{6,7,8}}",
            "{[1,2],[3,4,5],[6,7,8]}>-[,]==[>-,>-,>-]>-                             % {1,2,3,4,5,6,7,8}",
            "{[1,2],[3,4,5],[6,7,8]}>-[,]==[>-,>-,>-]>-.count()                     % 8",
            "{1,2}-<|[?>1 => +100, _=> +2]>>                                        % {3,102}",
            "{1,2}.-<|[?>1 => +100, _=> +2].rng()                                   % {3,102}",
            "*/m/inst/#.count()-<[is(gt(0))=>true,is(eq(0))=>false]>>               % true",
    }, delimiter = '%')
    public void testSplitMergeCode(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            //"{1,1.plus?int<=int(1),1.plus?int<=int(2),4}.prod()                   % 24",
            "{1,{2}3}.prod()                                                        % 9",
            "{2,{2}3}.prod()                                                        % 18",
            "{{3}2,{2}3}.prod()                                                     % 72",
            "{1,2,3,4}.prod()                                                       % 24",
            "1.prod()                                                               % 1",
            "int{5}::3.prod()                                                       % 243",
            "{a,b,c}.prod()                                                         % a/b/c",
            "{a/b,c/d,e/f}.prod()                                                   % a/b/c/d/e/f",
            // "{a/b,c/d,e/f}.sum()                                                    % <+/+{3}>",
            "{10,5}-<{mult{3}(10),mult(1)}.sum{2}().sum()                           % 930",
            // a lst stream concatenates under its product (Marko, 2026-11-25); its sum is the word ring's
            "{[1],[2],[3]}.sum()                                                    % [{1,2,3}]",
            "{[a,b,c],[a,d,c]}.sum()                                                % [a,{b,d},c]",
            "{[1,2],[1,2]}.sum()                                                    % [{2}1,2]",
            "{[1,2],[3,4,5],[6,7,8]}.prod()                                          % [1,2,3,4,5,6,7,8]",
            "{[1,2],[3,4,5],[6,7,8]}.prod().>-                                       % {1,2,3,4,5,6,7,8}",
            "{[1,2],[3,4,5],[6,7,8]}.prod().>-.count()                               % 8",
            "{[1],[2],[3]}.prod()                                                    % [1,2,3]",
            "{[1],[2],[3]}.prod{10}()                                                % lst[int,int,int]{10}::[1,2,3]",
            // a stream bulks equal lsts, and a point there counts copies, as {2,{2}3}.prod() is 18: never a span
            "{[1],[2],[1]}.prod()                                                    % [1,1,2]",
            "{[a],{2}[b]}.prod()                                                     % [a,b,b]",
            "{[a,b],{2}[c,d]}.prod()                                                 % [a,b,c,d,c,d]",
            "{[a,b],{2}[c,d],{-1}[e]}.prod()                                         % <ERROR>",
            "{[1],[2],[3]}.prod()._/sum()\\_                             % [6]",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.>-                      % 10",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.merge{3,7}()            % int{3,7}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-                   % int{2}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-.sum()             % 20",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}()       % int{2}::36",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}().sum() % 72",
            "{[1],[2],[3]}.prod()._/sum()\\_                                         % [6]",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.>-                                  % 10",
            "{[1],[2,3],[1,3]}.prod()._/sum()\\_.merge{3,7}()                        % int{3,7}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-                               % int{2}::10",
            "{[1],[2,3],[1,3]}.prod()._/sum{2}()\\_.>-.sum()                         % 20",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}()                   % int{2}::36",
            "{[1,2],[3,4,5],[6,7,8]}.prod()._/sum()\\_.>-.sum{2}().sum()             % 72",
            ///
            "{1=>2,2=>3,3=>4}.as(rec::T).reduce(|plus([=>]))                        % [1=>2,2=>3,3=>4]",
            "{1,2,3,4,5}.reduce(|plus(0))                                           % 15",
            "{1,2,3,4,5}.reduce?#<=#{*}(|plus(0))                                   % 15",
            "{1,2,3,4,5}.as(int::T).reduce(|plus(0))                                % 15",
            "{int::1,int::2,int::3,int::4,int::5}.reduce(|plus(0))                  % 15",
            "{int::1,2,3,4,5}.reduce(|plus(0))                                      % 15",
            // "{1,2,3,4,5}.reduce?<=int{*}(|plus(0))                                  % 15",
            // "{1,2,3,4,5}.reduce?int<=(|plus(0))                                  % 15",
            // TODO: why? "{1,2,3,4,5}.reduce?int<=int{*}(|plus(0))                 % 15",
            "{,}.reduce(|plus(0))                                                   % 0",
            "reduce(|mult(0))                                                       % 0",
            "{1,2,3,4,5}.reduce(|mult(2))                                           % 240",
            "{1,2,3,4,5}.reduce(|mult(1))                                           % 120",
            "{1,2,3,4,5}.reduce(|inst(2){ mult(*<0>) })                             % 240",
            "{1,2,3,4,5}.reduce(|inst(1){ mult(*<0>) })                             % 120",
            "{1,2,3,4,5}.reduce(|inst(0){ plus(*<0>) })                             % 15",
            "{1,2,3,4,5}.reduce(|inst(2){ mult(*0) })                               % 240",
            "{1,2,3,4,5}.reduce(|inst(1){ mult(*0) })                               % 120",
            "{1,2,3,4,5}.reduce(|inst(0){ plus(*0) })                               % 15",
            "{\"a\",\"b\",\"c\"}.>-' '                                                    % \"a b c\"",
            "{\"a\",\"b\",\"c\"}>-' '                                                     % \"a b c\"",
            "\"a b c\".-<' '                                                           % [\"a\", \"b\", \"c\"]",
            "\"a b c\".-<' '>-' '                                                      % \"a b c\"",
            "\"a b c\".split(' ').merge(' ')                                          % \"a b c\"",
            "{a,b,c}.>-/                                                            % a/b/c",
            "{a,b,c}>-/                                                             % a/b/c",
            "a/b/c.-</                                                              % [a,b,c]",
            "a/b/c.-</.>-/                                                          % a/b/c",
            "a/b/c.-</>-/                                                           % a/b/c",
            "a/b/c.split(/).merge(/)                                                % a/b/c",
            "a/b/c.split(/).merge(/).mult(<.>)                                      % a/b/c",
            "a/b/c.split(/).merge(/).mult(<..>)                                     % a/b",
    }, delimiter = '%')
    public void testReductions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "2.plus?dom=int(1)                                                      % 3", // old classic bug
            "math('1+2')                                                            % 3.0",
            "10.to(a).math('a^2')                                                   % 100.0",
            "10.to(a).plus(10).to(b).math('a+b')                                    % 30.0",
            "10.to(a).plus(10).to(b).math('(a+b)^2')                                % 900.0",
            "1-<[plus(1).to(a),plus(2).to(b)]>-.math('a*b')                         % real{2}::6.0",
            "1-<[to(a).math('a+a'),to(c).math('c+5')]                               % [2.0,6.0]",
            "1-<[to(a).math('a+a'),to(c).math('c+5')]>-.sum?real<=real{*}()         % 8.0",
    }, delimiter = '%')
    public void testMath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"[a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]]@xyz"})
    @CsvSource(value = {
            // TODO: Poly.updateLst();
            "@xyz>>=[a=>+2,b=>none,c=>none]                                       % [a=>3]",
            //"@xyz>>=[a=>+2,isa(=b | =c)=>none]                                % [a=>3]",
            "@xyz>>=[a=>+2]                                                       % [a=>3,b=>2,c=>[d=>3,e=>[4,5,6,7]]]",
            "@xyz>>=+[a=>+2]                                                      % [a=>{1,plus(2)},b=>2,c=>[d=>3,e=>[4,5,6,7]]]",
            "@xyz>>=[c=>[e=>[0=>+1,_=>_]]]                                        % [a=>1,b=>2,c=>[d=>3,e=>[5,5,6,7]]]",
            "@xyz>>=[c=>[e=>1]]                                                   % [a=>1,b=>2,c=>[d=>3,e=>1]]",
            "@xyz>>=[a=>-<[_,+1,+2],c=>[e=>|1,d=>none]]                           % [a=>[1,2,3],b=>2,c=>[e=>1]]",
            "@xyz>>=[a=>-<[_,+1,+2],c=>+[e=>|1]]                                  % [a=>[1,2,3],b=>2,c=>[d=>3,e=>{[4,5,6,7],block(1)}]]",
            "@xyz>>=[a=>-<[_,+1,+2],c=>[e=>|1,d=>_]]                              % [a=>[1,2,3],b=>2,c=>[d=>3,e=>1]]",
            "@xyz>>=[a=>-<[_,+1,+2]>-.sum(),c=>[e=>1]]                            % [a=>6,b=>2,c=>[d=>3,e=>1]]",
            "@xyz>>=[a=>-<[_,+1,+2]>-.sum(),c=>[e=>1,d=>+1]]                      % [a=>6,b=>2,c=>[e=>1,d=>4]]",
            "@xyz/c>>=[d=>+10]                                                    % [d=>13,e=>[4,5,6,7]]",
            "@xyz/c/d>>=10.from(xyz)                                              % [a=>1,b=>2,c=>[d=>10,e=>[4,5,6,7]]]",
            "@xyz/c/d>>=_.from(xyz)                                               % [a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]]",
            "@xyz/c/d>>= +10                                                      % 13",
            "@xyz/c/d>>=(+10).from(xyz)                                           % [a=>1,b=>2,c=>[d=>13,e=>[4,5,6,7]]]",
            "@xyz/c/d>>= -<[_]                                                    % [3]",
            "@xyz/c/d>>= -<[_].from(xyz)                                          % [a=>1,b=>2,c=>[d=>[3],e=>[4,5,6,7]]]",
            "@xyz/c/d>>= -<[+20]                                                  % [23]",
            "@xyz/c/d>>= -<[+20].from(xyz)                                        % [a=>1,b=>2,c=>[d=>[23],e=>[4,5,6,7]]]",
            "[1,2]@a >>= [_,+4]                                                   % [1,6]",
            "[1,[2,[3]]]@a >>= [_,[+4,[+5]]]                                      % [1,[6,[8]]]",
            "[1,[2,[3]]] >>= [_,[+4,[+5]]]                                        % [1,[6,[8]]]",
            "[1,2] >>=(-<[>-]>-.>-[,])                                            % [1,2]",
            "[1,2] >>= [a,_,c]                                                    % [a,2]",
            // the word ring (Marko, 2026-11-25): * appends, + branches the two timelines
            "[1,2] >>= mult([a,_,c])                                              % [1,2,a,_,c]",
            "[1,2] >>= mult(-<[a,_,c])                                            % [1,2,a,[1,2],c]",
            "[1,2] >>= mult([a,c])                                                % [1,2,a,c]",
            "[1,2] >>= +[a,c]                                                     % [{[1,2],[a,c]}]",
            "[a=>1,b=>2] >>= [_=>_]                                               % [a=>1,b=>2]",
            "[a=>1,b=>2] >>= [=>]                                                 % [a=>1,b=>2]",
            "[a=>1,b=>2] >>= [_=>none]                                            % [=>]",
            "[a=>1,b=>2] >>= [b=>none]                                            % [a=>1]",
            "[a=>1,b=>2] >>= (+ [c=>3])                                           % [a=>1,b=>2,c=>3]",
            "[a=>1,b=>[c=>[d=>2,e=>3]]] >>= [b=>[c=>[e=>none]]]                   % [a=>1,b=>[c=>[d=>2]]]",
            "[a=>1,b=>[c=>[1,2,3]]]     >>= [b=>[c=>none]]                        % [a=>1,b=>[c=>[1,2,3]]]",
            "[a=>1,b=>[c=>[1,2,3]]]     >>= [b=>none]                             % [a=>1]",
            "[a=>1,b=>[c=>[1,2,3]]]     >>= [a=>+2,b=>[c=>none]]                  % [a=>3,b=>[c=>[1,2,3]]]",
            "[a=>1,b=>[c=>[1,2,3]]]     >>= [b=>[c=>[_,_,_]]]                     % [a=>1,b=>[c=>[1,2,3]]]",
            "[a=>1,b=>[c=>[1,2,3]]]     >>= [b=>[c=>[_,none,_]]]                  % [a=>1,b=>[c=>[1,3]]]",
            "[1,[2,[!*xyz]]] >>= [_,[+4,[_]]]                                     % [1,[6,[[a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]]]]]",
            "[1,[2,[!*xyz]]] >>= [_,[+4,[-<[_,_]]]]                               % [1,[6,[[[a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]],[a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]]]]]]",
            "[1,[2,[!*xyz]]] >>= [_,[+4,[-<[_,_]>-]]]                             % [1,[6,[{2}[a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]]]]]",
            "[1,[2,[!*xyz]]] >>= [_,[+4,[-<[_,==[a=>+10]]]]]                      % [1,[6,[[[a=>1,b=>2,c=>[d=>3,e=>[4,5,6,7]]],[a=>11]]]]]",
            // a rule that computes to a fail fails the update (Marko, 2026-12-23: "on a failed write, back out")
            "[a=>x,b=>2] >>= [a=>+34]                                             % <ERROR>",
            "[a=>x,b=>2] >>= [b=>+34,a=>+34]                                      % <ERROR>",
            "[a=>1,b=>[c=>x]] >>= [b=>[c=>+34]]                                   % <ERROR>",
            "[1,x] >>= [_,+34]                                                    % <ERROR>",
            "(x=>2) >>= (plus(34)=>_)                                             % <ERROR>",
            "[1,x] >>= [1=>+34]                                                   % <ERROR>",
            "[a=>x] >>= [a=>+34,_=>17]                                            % <ERROR>",
            "[a=>{1,x}] >>= [a=>+34]                                              % <ERROR>"

    }, delimiter = '%')
    public void testUpdate(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A FAILED UPDATE WRITES NOTHING (Marko, 2026-12-23: "on a failed write, back out"): a rule that computes to a fail
     * fails the whole update, so the stored rec keeps every value it had, the ones the other rules would have changed
     * too. A row is {@code update % read % expected}.
     */
    @ParameterizedTest
    @TestData(value = {"[a=>1,b=>x,c=>[d=>y]]@xyz"})
    @CsvSource(value = {
            "@xyz>>=[b=>+34]          % *xyz % [a=>1,b=>x,c=>[d=>y]]",
            "@xyz>>=[a=>+2,b=>+34]    % *xyz % [a=>1,b=>x,c=>[d=>y]]",
            "@xyz>>=[c=>[d=>+34]]     % *xyz % [a=>1,b=>x,c=>[d=>y]]",
    }, delimiter = '%')
    public void testAFailedUpdateWritesNothing(final String update, final String read, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, update, "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(LOG, read, expected);
    }


    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "x -> noobj",
            "x -> {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}"
    })
    @CsvSource(value = {
            "1-<[_,_]                                                                 % [1,1]",
            "1-<|[is(gt(0))=>plus(6),_=>plus(100)].rng()                              % 7",
            "1-<|[is(gt(1))=>plus(6),_=>plus(100)].rng()                              % 101",
            "1-<[is(gt(0))=>plus(6),_=>plus(100)].rng()                               % {7,101}",
            "{1,2,3}-<|[is(gt(1))=>1.plus(5),_=>9.plus(89.plus(3))].rng()             % {101,6,6}",
            "{1,2,3}-<|[is(gt(1))=>plus(6),_=>plus(100)].rng()                        % {101,8,9}",
            "{1,2,3}-<[is(gt(1))=>plus(6),_=>plus(100)].rng()                         % {101,8,102,9,103}",
            "{1,2,3}-<[is(gt(1))=>plus(6),_=>plus(100)].rng().sum()                   % {101,8,102,9,103}.sum()",
            "{1,2,3}-<[is(gt(1))=>plus(6),_=>plus(100)].rng().sum().type()            % 1.type()",
            "{1,2,3}.split?rec<=int([_=>_,+2=>-<[_=>+10]])                            % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.split?<=int([_=>_,+2=>-<[_=>+10]])                               % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}-<?<=int([_=>_,+2=>-<[_=>+10]])                                   % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.-<?<=int[_=>_,+2=>-<[_=>+10]]                                    % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.split?rec<=int([_=>_,+2=>-<[_=>+10]])                            % *x",
            "{1,2,3}.split?<=int([_=>_,+2=>-<[_=>+10]])                               % *x",
            "{1,2,3}.-<?<=int([_=>_,+2=>-<[_=>+10]])                                  % *x",
            "{1,2,3}.-<?<=int[_=>_,+2=>-<[_=>+10]]                                    % *x",
            "{1,2,3}.split?rec<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(eq(*x))  % *x",
            "{1,2,3}.split?<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(eq(*x))     % *x",
            "{1,2,3}.-<?<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(eq(*x))        % {[1=>1,3=>[1=>11]],[2=>2,4=>[2=>12]],[3=>3,5=>[3=>13]]}",
            "{1,2,3}.-<?<=int([_=>_,+2=>-<[_=>+10]]).is?rec{*}<=rec{*}(neq(*x))       % noobj",
    }, delimiter = '%')
    public void testBranches(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // AN ARGUMENT IS REACHED BY SIGIL, NOT BY NAME — positionally with *<0>, or by the argument's own
            // sigil with *a. The argument here is an INST (plus(2)) applied to the lhs, so both give 1+2=3:
            //     "1.inst(+2){ *<0> }"                % 3
            //     "1.inst(a=>plus(2)){ *a }"          % 3
            // A bare word is not an argument reference at all: an unbound word is a URI. So `plus(a)` is
            // `plus(uri a)` — `a.plus(a)`, a multiplicity `{2}a` when the lhs is a uri, and "unable to
            // determine inst function" when the lhs is an int, because it tries to apply the uri as an
            // instruction. Neither outcome is about the stack, so neither belongs in a test here.
            // The constraint for the arg-frame traversal: a plain-name lookup must NEVER match an argument entry.
            // The 8 mInstSet cases below enforce that from the other side — they broke exactly when a plain
            // name began matching an entry in an argument frame.
            "1.inst(+2){ *<0> }                                                       % 3",
            "1.inst(a=>plus(2)){ *a }                                                 % 3",
            "1.inst(a=>plus(2)){ plus(*a) }                                           % 4",
            "10.(a=>plus(2)){ plus(*a) }                                              % 22",
            "10.inst?int<=str(a=>plus(2)){ plus(*a) }                                 % <ERROR>",
            "{1,3,8}.inst?int<=int(a=>plus(2)){ plus(*a) }                            % {4,8,18}",
            // AN ARGUMENT NAMED BY ITS OWN VID IS READ BY NAME (Marko, 2026-11-08: names in any instruction): a call that
            // names every argument keys its frame, so (plus(2)@a) reads as (a=>plus(2)) does
            "1.inst(plus(2)@a){ *a }                                                  % 3",
            "1.inst(plus(2)@a){ plus(*a) }                                            % 4",
            "{1,3,8}.inst?int<=int(plus(2)@a){ plus(*a) }                             % {4,8,18}",
            "{1,3,8}.xyz?int<=int(a=>plus(2)){ plus(*a) }                             % {4,8,18}", // TODO: should inline named inst definitions be allowed?
            "{1,2,3}.(){ *lhs }                                                       % {1,2,3}",
            "{1,2,3}.xyz?int<=int(x=>int::T){ *x + *lhs }                             % {2,4,6}",
            // A BODY READS ITS CALL THROUGH TWO FRAMES (Marko, 2026-12-03): *lhs and *args above, the args as computed
            // below, so a lst of args stays a lst and a user's own lhs is shadowed, not bulked with the lhs
            "5.inst(10{5}){ *args }                                                   % [10,10,10,10,10]",
            "5.inst(10,20){ *args/1 }                                                 % 20",
            "5.inst({2}int::T){ *0 + *1 }                                             % 10",
            "5.inst(x=>3){ *args }                                                    % [x=>3]",
            "5.inst(x=>3){ *args/x }                                                  % 3",
            "5.inst(x=>3){ *lhs + *x }                                                % 8",
            "5.inst(lhs=>3){ *lhs }                                                   % 5",
            "5.inst(lhs=>3){ *args/lhs }                                              % 3",
            "5.inst(args=>3){ *args/args }                                            % 3",
            // a key may be an instruction: it computes against the lhs, and the frame is keyed by what it answers
            "5.inst(as(uri::T)=>+5){ *5 }                                             % 10",
            "5.inst(?>0=>+5){ *args }                                                 % [5=>10]",
            "-5.inst(?>0=>+5){ *args }                                                % [=>]",
            // an inner body's frames shadow the outer's and are gone after it, and a java inst's thunk reads the body
            "5.inst(x=>3){ inst(x=>100){ *x + *lhs } }                                % 105",
            "5.inst(x=>3){ inst(x=>100){ *x }.plus(*x) }                              % 103",
            "5.inst(7){ {1,2}.map(plus(*0)).sum() }                                   % 17",
            //  "{1,2,3}.zzz?int<=int{*}(){ *lhs.sum() }                                  % 6"
    }, delimiter = '%')
    public void testLambda(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // A SIGNATURE SIDE MAY BE A COEFFICIENT ALONE (Marko, 2026-12-03): the unstated type, #, in that amount, and
            // alone with no <= it is the dom. {0} stays the zero type
            "[inst?<={*}(){ _ }]==[tid()]                       % [</m/inst?dom=#{*}&args>]",
            "[inst?{2,3}(){ _ }]==[tid()]                       % [</m/inst?dom=#{2,3}&args>]",
            "[inst?<={*}(){ _ }]==[tid()]                       % [inst?<=#{*}(){ _ }]==[tid()]",
            "[inst?{*}(){ _ }]==[tid()]                         % [inst?<=#{*}(){ _ }]==[tid()]",
            "[inst?{2,3}(){ _ }]==[tid()]                       % [inst?<=#{2,3}(){ _ }]==[tid()]",
            "[inst?{5}(){ _ }]==[tid()]                         % [inst?<=#{5}(){ _ }]==[tid()]",
            "[inst?{*}<={*}(){ _ }]==[tid()]                    % [inst?#{*}<=#{*}(){ _ }]==[tid()]",
            "[inst?int{*}<={*}(){ _ }]==[tid()]                 % [inst?int{*}<=#{*}(){ _ }]==[tid()]",
            "[inst?{0}(){ _ }]==[tid()]                         % [inst?<={0}(){ _ }]==[tid()]",
            "[inst?{0}<=str(){ _ }]==[tid()]                    % [</m/inst?rng=noobj{0}&dom=/m/str&args>]",
            // a name before the coefficient is an instruction's: abc?{2}(…) is abc with the dom #{2}
            "[abc?{2}(int::T)]==[tid()]                         % [<abc?dom=#{2}&args=[/m/int]>]",
            // a coefficient dom is a barrier: the body meets the whole stream, where an unstated dom meets each member
            "{1,2,3}.inst?<={*}(){ count() }                    % 3",
            "{1,2,3}.inst?{*}(){ count() }                      % 3",
            "{1,2,3}.inst?int<={*}(){ count() }                 % 3",
            "{1,2,3}.inst?{1,5}(){ count() }                    % 3",
            "{1,2,3}.inst(){ count() }                          % {3}1",
            // the isa sugar after a value keeps its span: ?{2}int::T is no signature
            "1?{2}int::T                                        % 1",
    }, delimiter = '%')
    public void testSignatureCoefficients(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // A SIGNATURE WRITTEN IN MTRON IS A CONTRACT (Marko, 2026-12-03): a bare type refuses what it does not admit,
            // where ?T filters to nothing. A slot is filled by the call's arg, else by the lhs
            "10.inst(bbb=>int::T){ *bbb + 2 }                                       % 12",
            "\"a\".inst(bbb=>int::T){ *bbb }                                         % <ERROR>",
            "\"a\".inst({?}bbb=>int::T){ *lhs }                                      % \"a\"",
            "5.inst(int::T){ *0 }                                                   % 5",
            "\"a\".inst(int::T){ *0 }                                               % <ERROR>",
            // stored, a named slot takes the call's arg through its type, and an empty one the lhs
            "inst(bbb=>int::T){ *bbb + 2 }@bob; 10.bob(5)                           % 7",
            "inst(bbb=>int::T){ *bbb + 2 }@bob; 10.bob(\"a\")                        % <ERROR>",
            "inst(bbb=>int::T){ *bbb + 2 }@bob; 10.bob()                            % 12",
            "inst(bbb=>int::T){ *bbb }@bob; \"a\".bob()                              % <ERROR>",
            "inst(bbb=>?int::T){ *args }@bob; 10.bob(\"a\")                          % [=>]",
            // stored, positional slots are laid against the call: one arg a slot, a range within its bounds
            "inst(int::T,str::T){ *args }@bob; 5.bob(1,\"a\")                       % [1,\"a\"]",
            "inst(int::T,str::T){ *args }@bob; 5.bob(\"a\",1)                       % <ERROR>",
            "inst(int::T,str::T){ *args }@bob; 5.bob(1,\"a\",3)                     % <ERROR>",
            "inst({0,2}int::T){ *args }@bob; 5.bob(1,2)                             % [1,2]",
            "inst({0,2}int::T){ *args }@bob; 5.bob(1)                               % [1]",
            "inst({0,2}int::T){ *args }@bob; 5.bob()                                % [,]",
            "inst({0,2}int::T){ *args }@bob; 5.bob(1,2,3)                           % <ERROR>",
            "inst({0,2}int::T){ *args }@bob; 5.bob(\"a\")                           % <ERROR>",
            "inst({*}int::T){ *args }@bob; 5.bob(1,2,3)                             % [1,2,3]",
            // a slot takes between its span's bounds, each first its minimum, so a range never takes what a later slot needs
            "inst({2}int::T){ *0 + *1 }@bob; 5.bob(1,2)                             % 3",
            "inst({0,2}int::T,{1,2}int::T){ *args }@bob; 5.bob(1,2)                 % [1,2]",
            "inst({0,2}int::T,str::T){ *args }@bob; 5.bob(\"a\")                    % [\"a\"]",
            "inst({0,2}int::T,str::T){ *args }@bob; 5.bob(1,2,\"a\")                % [1,2,\"a\"]",
            "inst({0,2}int::T,str::T){ *args }@bob; 5.bob(1,2,3,\"a\")              % <ERROR>",
            // an empty slot is the lhs, an empty optional slot nothing ({0,1}.move(//0).harvest() calls with none)
            "inst(int::T){ *0 }@bob; 5.bob()                                        % 5",
            "inst(uri{?}::T){ *0.count() }@bob; 5.bob()                             % 0",
            // an open-keyed declaration names the structure of the caller's keys, never a key set
            "inst(uri::T=>int::T){ *args }@bob; 5.bob(a=>1,b=>2)                    % [a=>1,b=>2]",
            // a coefficient after a group is no body: (3){2} is no instruction, and a group takes no coefficient
            "(3){2}                                                                 % <ERROR>",
            // the sugar (args){body} is inst(args){body}, and stores as it does
            "(a=>int::T){ +*a }@blah3; 1.blah3(2)                                   % 3",
            "(a=>int::T){ +*a }@blah3; 1.blah3(\"x\")                               % <ERROR>",
    }, delimiter = '%')
    public void testSignatureContract(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"int::T[is(gt(0))]@nat", "int::T[?>0]@nat2"})
    @CsvSource(value = {
            "nat::2                                           % nat::2",
            "nat::-1                                          % <ERROR>",
            "nat2::2                                          % nat2::2",
            "nat2::-1                                         % <ERROR>",
    }, delimiter = '%')
    public void testTypeCreation(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            "1.repeat(code=>plus(1),until=>loop().is(eq(10)))                                                                                   % 11",
            "1.repeat(code=>plus(1),until=>loop().is(eq(1)))                                                                                    % 2",
            "1.repeat(code=>plus(1),until=>loop().is(gt(3)))                                                                                    % 5",
            "1.repeat(code=>plus(1),until=>loop().is(lt(3)))                                                                                    % 1",
            "10.repeat(code=>plus(1),until=>loop().is(eq(5)))                                                                                   % 15",
            "0.repeat(code=>plus(1),until=>loop().is(eq(5)))                                                                                    % 5",
            "1.repeat(code=>mult(2),until=>loop().is(eq(4)))                                                                                    % 16",
            "1.repeat(code=>plus(1),until=>is(gt(10)))                                                                                          % 11",
            "1.repeat(code=>plus(1),until=>is(gt(4)))                                                                                           % 5",
            "1.repeat(code=>plus(1),until=>is(gte(4)))                                                                                          % 4",
            "1.repeat(code=>plus(1),until=>is(eq(5)))                                                                                           % 5",
            "1.repeat(code=>plus(1),until=>_.gt(4))                                                                                             % 5",
            "5.repeat(code=>plus(1),until=>is(gt(4)))                                                                                           % 5",
            "5.repeat(code=>minus(1),until=>is(eq(0)))                                                                                          % 0",
            "1.plus(10).repeat(code=>minus(1),until=>is(lt(0)))                                                                                 % -1",
            "1.repeat(code=>plus(2),until=>is(gt(10)))                                                                                          % 11",
            "1.repeat(code=>plus(1).plus(1),until=>is(gt(10)))                                                                                  % 11",
            "{10,20}.repeat(code=>plus(1),until=>is(gt(12)))                                                                                    % {20,13}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>true)                                                                         % {1,2,3,4,5,6}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>is(eq(3)))                                                                    % {3,6}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>loop().is(eq(3)))                                                             % {4,6}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(5)),emit=>false)                                                                        % 6",
            "1.repeat(code=>plus(1),until=>loop().is(eq(10)),emit=>is(eq(5)))                                                                   % {5,11}",
            "1.repeat(code=>plus(1),until=>loop().is(eq(3))).repeat(code=>mult(2),until=>loop().is(eq(2)))                                      % 16",
            "1.repeat(code=>_.repeat(code=>plus(1),until=>loop().is(eq(3))),until=>loop().is(eq(2)))                                            % 7",
            "1.repeat(code=>_.repeat(code=>plus(1),until=>loop().is(eq(2))),until=>loop().is(eq(4)))                                            % 9",
            "1.repeat(code=>_.repeat(code=>mult(2),until=>loop().is(eq(3))),until=>loop().is(eq(2)))                                            % 64",
            "1.repeat(code=>_.repeat(code=>_.repeat(code=>plus(1),until=>loop().is(eq(2))),until=>loop().is(eq(2))),until=>loop().is(eq(2)))    % 9",
            // a repeat past a barrier: the reducer's monad hands repeat a fresh state to count its loops in
            "{1,2,3}.sum().repeat(code=>plus(1),until=>loop().is(eq(2)))                                                                        % 8",
    }, delimiter = '%')
    public void testRepeat(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // the traversed path is [inst, obj, inst, obj, ...] — one pair per instruction, seeded by start
            "1.path()>>.count()                                                      % 2",
            "1.plus(2).path()>>.count()                                              % 4",
            "1.plus(2).plus(5).path()>>.count()                                      % 6",
            "1.plus(2).plus(5).plus(1).path()>>.count()                              % 8",
            //"1.repeat(code=>plus(1),until=>loop()?>10).path()>>.count()              % 22"
    }, delimiter = '%')
    public void testPath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "fail::['bad']['really bad']['oh no'].catch('okay now')                   % \"okay now\"",
            "fail::['bad']['really bad']['oh no'].plus('okay now').catch(_)           % fail::['bad']['really bad']['oh no'].catch(_)",
            "1.plus(1).throw('bad').plus(2).plus(3).catch(_)                        % fail::['bad'].catch(_)",
            "1.plus(1).throw('bad').plus(2).catch(34).plus(3)                       % 37",
            "1.plus('a').catch(cause().cause().cause())                               % noobj",
            "1.plus('a').catch(cause().cause().cause().cause())                       % noobj",
            "1.plus('a').catch(throw('bad')).catch(_)                               % fail::['bad'].catch(_)",
            "1.plus(mult(throw('bad'))).mult(23).catch(34).plus(2)                  % 36",
            "1.plus(1).throw('bad').catch(_).path()                                 % 1.plus(1).throw('bad').catch(_).path()",

    }, delimiter = '%')
    public void testFailureCatch(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN UNCAUGHT FAIL STOPS AT end() (Marko, 2026-12-21: end() catches it and returns it uncaught): a statement's
     * uncaught fails come back with the answer, and only {0} traversals into the next statement, which still runs. A caught
     * fail is the user's, so end() maps it to {0} like any other obj. One fail traversed into the next start() and failed
     * there ("monad obj coefficient is greater than inst dom coefficient"), and two vanished in end()'s gather.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.throw('bad');5                                                       % {fail::['bad'],5}",
            "{1,2}.map(throw('bad'));5                                              % {fail{2}::['bad'],5}",
            "1.throw('bad');2.throw('worse');3                                      % {fail::['bad'],fail::['worse'],3}",
            "1.throw('bad');                                                        % fail::['bad']",
            "1.throw('bad').catch(_);5                                              % 5",
            "1.plus(1);5                                                            % 5",
    }, delimiter = '%')
    public void testAnUncaughtFailStopsAtEnd(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * An uncaught fail passes an inst it cannot resolve against as it passes one that it can: out comes the upstream
     * fail, cause chain intact, not "unable to locate inst-f fail::T" in its place. The {@code ?dom=#{*}} hint, which a
     * sharded plan puts on its recombining {@code sum}, makes the sum a gather, applied once to the stream it collected,
     * and nothing resolves against a stream of fails. A bare {@code sum}, or a {@code plus}, finds an inst for each fail,
     * and the fail propagates in {@code applyFunction}. Either way the inst's coefficient is received at the fail. A caught
     * fail is a value, so a miss on it still fails.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "fail::['shard offline'].sum?dom=#{*}().catch(_)                        % fail::['shard offline'].catch(_)",
            "fail::['shard offline']['no route'].sum?dom=#{*}().catch(cause())      % fail::['no route'].catch(_)",
            "fail::['shard offline'].sum{2}?dom=#{*}().catch(34)                    % {2}34",
            "fail::['shard offline'].sum().catch(_)                                 % fail::['shard offline'].catch(_)",
            "fail::['shard offline'].plus{2}('x').catch(34)                         % {2}34",
            "fail::['shard offline'].catch(_).sum?dom=#{*}()                        % <ERROR>",
    }, delimiter = '%')
    public void testFailurePassesAnUnresolvableInst(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(reason = "each row is two separate programs (stateCode, then mutationCode) plus a Java-side Machine.read(vid) — no single expression carries both the mutation and the read")
    @ParameterizedTest
    @CsvSource(value = {
            "a -> [b=>[c=>d]]              % a/b/c -> 34                     % a            % [b=>[c=>34]]",
            "a -> [b=>[c=>d]]              % a/b/c -> [f=>g]                 % a            % [b=>[c=>[f=>g]]]",
            "a -> [b=>[c=>d]]              % a/b/c -> [f=>g]                 % a/b          % [c=>[f=>g]]",
            "a -> [b=>[c=>d]]              % a/b/c -> [f=>g]                 % a/b/c        % [f=>g]",
            "a -> [b=>[c=>d]]              % a/b/c -> [f=>g]                 % a/b/c/f      % g",
            "a -> [b=>[c=>d]]              % <a/b/..> -> 22                  % a            % 22",
            "a -> [b=>[c=>{1,2,3}]]        % <a/b/c> -> {4,5,6}              % a/b/c        % {1,2,3,4,5,6}",
            "a -> [b=>[c=>{1,2,3}]]        % <a/b/c> -> {4,5,6}              % a            % [b=>[c=>{1,2,3,4,5,6}]]",
            "a -> [b=>[c=>[1,2,3]]]        % @<a/b/c>>>=mult([4,5,6])        % a            % [b=>[c=>[1,2,3,4,5,6]]]",
            "a -> [b=>[c=>[1,2,3]]]        % *<a/b/c>>>=mult([4,5,6])        % a            % [b=>[c=>[1,2,3]]]",
            "a -> [b=>[c=>[1,2,3]]]        % @<a/b/c>>>=(>-{4,5,6})          % a            % [b=>[c=>{1,2,3,4,5,6}]]",
            "a -> [b=>[c=>[1,2,3]]]        % @<a/b/c>>>=(mult([4,5,6])>-)    % a            % [b=>[c=>{1,2,3,4,5,6}]]",
            // "a -> [b=>[c=>[1,2,3]]]        % @<a/b/c>>>=mult([4])>>=mult([5])>>=mult([6])   % a            % [b=>[c=>[1,2,3,4,5,6]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b>>>=+[c=>[2=>3]]           % a            % [b=>[c=>[1=>2,2=>3]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b>>>=[c=>+[2=>3]]           % a            % [b=>[c=>[1=>2,2=>3]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b/c>>>=-<[1=>rng()+2]       % a            % [b=>[c=>[1=>4]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b/c>>>=[1=>+2]              % a            % [b=>[c=>[1=>4]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b/c>>>=[1=>+2,3=>4]         % a            % [b=>[c=>[1=>4,3=>4]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b/c>+[3=>4]>>=[1=>+2]       % a            % [b=>[c=>[1=>4,3=>4]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b/c>>>=[1=>+2,_=>17]         % a           % [b=>[c=>[1=>{4,17}]]]",
            "a -> [b=>[c=>[1=>2]]]         % @<a/b/c>>>=[_=>+2]              % a            % [b=>[c=>[1=>4]]]",
            "a -> [b=>[c=>[1=>2]]]         % @a >>= noobj                    % a            % noobj",
            "a -> noobj                    % a -> noobj                      % a            % noobj",
            "a -> {1,2,3,4}                % a -> {5,6,7}                    % a            % {5,6,7}",
            "a -> [1,2,3,4]                % @a>>={5,6,7}                    % a            % {5,6,7}",
            "a -> [1,2,3,4]                % @a>>=[5,6,7]                    % a            % [5,6,7]",
            "a -> [1,2,3,4]                % @a>>=[5,6,7,_]                  % a            % [5,6,7,4]",
            "a -> [1,2,3,4]                % @a>>=[?<2=>+2,_=>+10]           % a            % [3,4,13,14]",
            "a -> [1,2,3,4]                % @a>>=[5,6,7,none]               % a            % [5,6,7]",
            "a -> [1,2,3,4]                % *a>>=[5,6,7]                    % a            % [1,2,3,4]",
            "a -> [1,2,3,4]                % *a>>=[5,6,7,none]               % a            % [1,2,3,4]",
            "a -> [1,2,3,4]                % @a>>=mult([5,6,7])              % a            % [1,2,3,4,5,6,7]",
            //"a -> [1,2,3,4]                % @a/1>>=7                        % a            % [1,3,4]@a",
            "a -> [1,2,3,4]                % @a>>=[_,7,_,_]                  % a            % [1,7,3,4]",
            "a -> [1,2,3,4]                % @a>>=[1=>7,_=>_]                % a            % [1,7,3,4]",
            "a -> [1,2,3,4]                % @a>>=[_=>none]                  % a            % [,]",
            "a -> noobj                    % a -> noobj                      % a            % noobj",
            "a -> [1]                      % @a>>=mult([2,3,4])              % a            % [1,2,3,4]",
            "a -> noobj                    % a -> noobj                      % a            % noobj",
            "a -> [1,2,3]                  % a -> 4                          % a            % 4",
            "a -> noobj                    % a -> noobj                      % a            % noobj",
            // a trailing '/' reads the arrows below a head, each keyed by its path below it (Marko, 2026-12-05,
            // replacing 2026-11-10's z/ is z=>*z): *z/ reads as *z/+/ does, z's children, and a pattern's matches are
            // keyed below its literal head, so a machine variable (z) and a space path (/zz) key alike, and a mono has
            // nothing below it (*z/0/ is noobj)
            "z -> [1,2,3]                  % z -> [1,2,3]                    % z/+          % {1,2,3}",
            "z -> [1,2,3]                  % z -> [1,2,3]                    % z/+/         % {<0>=>1,<1>=>2,<2>=>3}",
            "z -> [a=>1,b=>2]              % z -> [a=>1,b=>2]                % z/+/         % {a=>1,b=>2}",
            "z -> [[a=>1],[b=>2]]          % z -> [[a=>1],[b=>2]]            % z/+/+/       % {<0/a>=>1,<1/b>=>2}",
            "z -> [[1,2],[3,4]]            % z -> [[1,2],[3,4]]              % z/1/+/       % {<0>=>3,<1>=>4}",
            "z -> [a=>[b=>1]]              % z -> [a=>[b=>1]]                % z/a/         % {b=>1}",
            "z -> [1,2,3]                  % z -> [1,2,3]                    % z/0/         % noobj",
            "z -> [1,2,3]                  % z -> [1,2,3]                    % z/           % {<0>=>1,<1>=>2,<2>=>3}",
            "z -> [[1,2],[3,4]]            % z -> [[1,2],[3,4]]              % z/1/         % {<0>=>3,<1>=>4}",
            "z -> [[a=>1,b=>2],[a=>3]]     % z -> [[a=>1,b=>2],[a=>3]]       % z/+/a/       % {<0/a>=>1,<1/a>=>3}",
            "z -> [1=>a,2=>b]              % z -> [1=>a,2=>b]                % z/+/         % {<1>=>a,<2>=>b}",
            "z -> 7                        % z -> 7                          % z/           % noobj",
            "z -> 7                        % z -> 7                          % z/+/         % noobj",
            "z -> [1,2,3]                  % z -> [1,2,3]                    % z/5/         % noobj",
            "z -> [1,2,3]                  % z -> [1,2,3]                    % z/+/+/       % noobj",
            "z -> noobj                    % z -> noobj                      % z/           % noobj",
            // Marko's rows (2026-12-05): x/a/ reads x/a's children, and a pattern's matches are keyed below x
            "x -> noobj                    % x/a/b -> 1; x/a/c -> 2          % x/a/         % {b=>1,c=>2}",
            "x -> noobj                    % x/a/b -> 1; x/a/c -> 2          % x/a/+/       % {b=>1,c=>2}",
            "x -> noobj                    % x/a/b -> 1; x/a/c -> 2          % x/+/         % {a=>[b=>1,c=>2]}",
            "x -> noobj                    % x/a/b -> 1; x/a/c -> 2          % x/+/+/       % {<a/b>=>1,<a/c>=>2}",
            "/zz -> [1,2,3]                % /zz -> [1,2,3]                  % /zz/+/       % {<0>=>1,<1>=>2,<2>=>3}",
            "/zz -> [1,2,3]                % /zz -> [1,2,3]                  % /zz/         % {<0>=>1,<1>=>2,<2>=>3}",
            "/zz -> [a=>1]                 % /zz -> [a=>1]                   % /zz/         % {a=>1}",
            "/zz -> [1,2,3]                % /zz -> [1,2,3]                  % /zz/0/       % noobj",
            "/zz -> [[1,2],[3,4]]          % /zz -> [[1,2],[3,4]]            % /zz/1/       % {<0>=>3,<1>=>4}",
            "/zz -> [1,2,3]                % /zz -> [1,2,3]                  % /zz/5/       % noobj",
            // an address that holds nothing itself reads the entries written below it
            "/zdir -> noobj                % /zdir/ -> [a=>1,b=>2]           % /zdir/       % {a=>1,b=>2}",
            // ... so a branch read is what a branch write takes: /zr/ -> */zr/ writes /zr as it is
            "/zr -> [a=>[b=>1],c=>2]       % /zr/ -> */zr/                   % /zr          % [a=>[b=>1],c=>2]",
            "/zr -> [a=>[b=>1],c=>2]       % /zr/a/ -> */zr/a/               % /zr          % [a=>[b=>1],c=>2]",
            // A KEYED VALUE WRITTEN AT A BRANCH IS LAID OUT BELOW IT, A MERGE: the keys it names are written, the rest
            // kept, a rec held at a key merged likewise, and a rel's or a bag's relations laid out by tail, so two writers'
            // relations at one key are both kept; a lst is written whole, and a write at the node replaces
            "/zm1 -> [a=>1,b=>2]           % /zm1/ -> [b=>3,c=>4]            % /zm1         % [a=>1,b=>3,c=>4]",
            "/zm2 -> noobj                 % /zm2/ -> [a=>[x=>1]]; /zm2/ -> [a=>[y=>2]]                % /zm2     % [a=>[x=>1,y=>2]]",
            "/zm3 -> noobj                 % /zm3/ -> [lop=>(josh=>marko)]; /zm3/ -> [lop=>(marko=>ripple)] % /zm3/lop % [josh=>marko,marko=>ripple]",
            "/zm4 -> noobj                 % /zm4/ -> [lop=>{(josh=>marko),(peter=>marko)}]               % /zm4/lop % [josh=>marko,peter=>marko]",
            "/zm5 -> noobj                 % /zm5/ -> [a=>[1,2],b=>3]; /zm5/ -> [a=>[9]]               % /zm5     % [a=>[9],b=>3]",
            "/zm6 -> noobj                 % /zm6/ -> [a=>1,b=>2]; /zm6 -> [c=>3]                      % /zm6     % [c=>3]",
            // no part of a lst is named, so an entry a name places below it is a term, and a read above it keeps both
            "/zm7 -> noobj                 % /zm7/x -> [1,2,3]; /zm7/x/y -> 7                         % /zm7     % [x=>{[1,2,3],[y=>7]}]",
            "/zm8 -> noobj                 % /zm8/x -> [1,2,3]; /zm8/x/y -> 7; /zm8/x/z -> 8          % /zm8     % [x=>{[1,2,3],[y=>7,z=>8]}]",
            "/zm9 -> noobj                 % /zm9/x -> [1,2,3]; /zm9/x/y/w -> 7; /zm9/x/0 -> 9        % /zm9     % [x=>{[9,2,3],[y=>[w=>7]]}]",
            // a value below a key is laid out in turn only as plain data: a value of a named type keeps its type whole,
            // and a wildcard key is a segment of a layout, never an address to write at
            "zm10 -> rec::T@zm10; /zm10 -> noobj % /zm10/ -> [a=>zm10::[name=>marko]]                % /zm10/a  % zm10::[name=>marko]",
            "/zm11 -> noobj                % /zm11/ -> [web=>[http/#=>9]]                            % /zm11/web % [http/#=>9]",
            // a rec written at a key of a held rec is that key's value
            "/zm12 -> [a=>1,b=>2]          % /zm12/a -> [c=>3]                                       % /zm12    % [a=>[c=>3],b=>2]",
    }, delimiter = '%')
    public void testPolySpace(final String stateCode, final String mutationCode, final String vid, final String expected) {
        super.checkSpaceMutation(LOG, stateCode, mutationCode, Map.of(f(vid), expected));

    }


    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1,b=>2,c=>3].group([_=>_])                                               % [[a=>1,b=>2,c=>3]=>[a=>1,b=>2,c=>3]]",
            "{1,2,3}.group([_=>+10])                                                      % [1=>11,2=>12,3=>13]",
            "{1,2,3}.group([_=>8])                                                        % [1=>8,2=>8,3=>8]",
            "{1,2,3}.group([noobj=>_])                                                    % [=>]",
            "{1,2,3}.group([_=>noobj])                                                    % [=>]",
            //"{[a,b],[c,d],[a,b]}.group([>-.prod()=>>-.count()])                           % [a/b=>4,c/d=>2]",
            "{[a,b],[c,d],[a,b]}.group([>-.prod?uri<=uri{*}()=>>-.count()])               % [a/b=>4,c/d=>2]", // should be uri{2}
            // a key is an identity: a bulked member is counted by its group, never carried on the key
            "{1,1,2}.group([_=>count()])                                                  % [1=>2,2=>1]",
            "{ginger,ginger,fred}.group([_=>count()])                                     % [ginger=>2,fred=>1]",
            "{[a,b],[c,d],[a,b]}.group([_=>count()])                                      % [[a,b]=>2,[c,d]=>1]",
            "{4,4,7}.group([mod(3)=>sum()])                                               % [1=>15]",
            "[a=>1,b=>c,c=>3]==[is(eq(a))=>plus(1)]                                       % [a=>2]",
            // dummy without ending comma so it's easier to add more test cases
            "1.plus(1)                                                              % 2"
    }, delimiter = '%')
    public void testGroup(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // the ?docq examples of the universal type #::T (mInstSet), verbatim: isa answers the lhs or noobj
            "abc.isa(#::T)                                                                                                             % abc",
            "12.3.isa(#::T)                                                                                                            % 12.3",
            "{2}'c string'.isa(#{+}::T)                                                                                                % {2}'c string'",
            "abc.isa(#{2}::T)                                                                                                          % noobj",
            "[a=>1,b=>2,c=>3].select([a=>_])                                                                                           % [a=>1]",
            "{[a/b=>1],[b/c=>2],[c/d=>3]}.select([a/b=>_])                                                                             % [a/b=>1]",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>is(gte(2))])                                                                            % {[a=>2],[a=>3]}",
            "{[a=>[b=>1]],[a=>[b=>2]],[a=>[b=>3]]}.select([a/b=>plus(10)])                                                             % {[a/b=>11],[a/b=>12],[a/b=>13]}",
            "{[a=>[b=>1]],[a=>[b=>2]],[a=>[b=>3]]}.select([a/b=>?>=2])                                                                 % {[a/b=>2],[a/b=>3]}",
            "{[a=>[b=>1]],[a=>[b=>2]],[a=>[b=>3]]}.select([a=>[b=>is(gte(2))]])                                                        % {[a=>[b=>2]],[a=>[b=>3]]}",
            "{[a=>[b=>1]],[a=>[b=>2]],[a=>[b=>3]]}.isa([a=>[b=>is(gte(2))]])                                                           % {[a=>[b=>2]],[a=>[b=>3]]}",
            "{[a=>[b=>1]],[a=>[b=>2]],[a=>[b=>3]]}.isa([a/b=>?>=2])                                                                    % {[a=>[b=>2]],[a=>[b=>3]]}",
            "{[a=>[b=>1]],[a=>[b=>2]],[a=>[b=>3]]}.isa([a=>[b=>?>=2]])                                                                 % {[a=>[b=>2]],[a=>[b=>3]]}",
            "{[a=>1],[a=>2],[a=>3]}.select?rec{?}<=rec{1}([a=>+10])                                                                    % {[a=>11],[a=>12],[a=>13]}",
            "{[a=>1],[a=>2],[a=>3]}.select?rec{?}<=rec{1}([a=>?>=2.+10])                                                               % {[a=>12],[a=>13]}",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>+10])                                                                                   % {[a=>11],[a=>12],[a=>13]}",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>?>=2.+10])                                                                              % {[a=>12],[a=>13]}",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>?>=2.+10])                                                                              % {[a=>12],[a=>13]}",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>?>=2.+10]).isa(>-.count().?>0)                                                          % {[a=>12],[a=>13]}",
            "{[a=>1],[a=>2],[a=>3]}.select?rec{?}<=rec{1}([a=>?>=2.+10]).isa(>-.count().?>0)                                           % {[a=>12],[a=>13]}",
            "{[a=>1],[b=>2],[c=>3]}.select?rec{?}<=rec{1}([_=>_])                                                                      % {[a=>1],[b=>2],[c=>3]}",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>?>=2.+10]).isa(>-.count().?>0)                                                          % {[a=>12],[a=>13]}",
            "{[a=>1],[b=>2],[c=>3]}.select([_=>_])                                                                                     % {[a=>1],[b=>2],[c=>3]}",
            "{[a=>1],[b=>2],[c=>3]}.isa([_=>_])                                                                                        % {[a=>1],[b=>2],[c=>3]}",
            "{[a=>1],[b=>2],[c=>3]}.select([_=>_]).isa([_=>_])                                                                         % {[a=>1],[b=>2],[c=>3]}",
            "{[a=>1],[b=>2],[c=>3]}.isa([_=>is(gt(1))])                                                                                % {[b=>2],[c=>3]}",
            "{[a=>1],[b=>2],[c=>3]}.select([_=>_]).isa([_=>is(gt(1))])                                                                 % {[b=>2],[c=>3]}",
            "{[a=>1],[a=>2],[a=>3]}.select([a=>+10]).isa([a=>?>11]).isa(>-.count().?>0)                                                % {[a=>12],[a=>13]}",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([isa(uri::T)=>_])                                                               % {[a=>1],[c=>3]}",
            "{[a=>1],[2=>2],[c=>3]}.isa([isa(uri::T)=>_])                                                                              % {[a=>1],[c=>3]}",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([?(uri::T)=>_])                                                                 % {[a=>1],[c=>3]}",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([isa(uri::T[?c])=>_])                                                           % [c=>3]",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([?(uri::T[?c])=>_])                                                             % [c=>3]",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([isa(uri::T)=>is(gt(1))])                                                       % [c=>3]",
            // isa() is a filter, not an assertion: nothing tests as noobj (nor as a missing arg), so the stream empties
            "{[a=>1],[2=>2],[c=>3]}.isa(noobj)                                                                                         % noobj",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa(noobj)                                                                          % noobj",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa()                                                                               % noobj",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([noobj=>is(gt(1))])                                                             % {[a=>1],[2=>2],[c=>3]}",
            "{[a=>1],[2=>2],[c=>3]}.select([_=>_]).isa([=>])                                                                           % {[a=>1],[2=>2],[c=>3]}",
            "[a=>1,b=>2,c=>3].select([z=>_])                                                                                           % noobj",
            "[a=>1,b=>2,c=>3].select([?(uri::T)=>_])                                                                                   % [a=>1,b=>2,c=>3]",
            "[a=>1,b=>2,c=>3].select([isa(uri::T)=>_])                                                                                 % [a=>1,b=>2,c=>3]",
            "[a=>1,b=>2,c=>3].select([?(uri::T)=>-<[_,_]])                                                                             % [a=>[1,1],b=>[2,2],c=>[3,3]]",
            "[a=>1,b=>2,c=>3].select([isa(uri::T)=>-<[_,_]])                                                                           % [a=>[1,1],b=>[2,2],c=>[3,3]]",
            "[a=>1,b=>2,c=>3].select([isa(uri::T)=>-<[_,_]>-])                                                                         % [a=>{1,1},b=>{2,2},c=>{3,3}]",
            "[a=>1,b=>2,c=>3].select([isa(uri::T)=>-<[_,_]>-.sum()])                                                                   % [a=>2,b=>4,c=>6]",
            "[a=>1,b=>2,c=>3].select([isa(uri::T)=>-<[_,_]>-.sum()]).isa([a=>is(gt(2))])                                               % noobj",
            "[a=>1,b=>2,c=>3].select([isa(uri::T)=>-<[_,_]>-.sum()]).isa([a=>is(gt(1))])                                               % [a=>2,b=>4,c=>6]",
            /// /////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////
            //  "[a=>1,b=>2,c=>3].select::([isa(uri::T)=>-<[_,_]>-.sum()]).isa::([a=>is(gt(2))])                                             % noobj",
            //  "[a=>1,b=>2,c=>3].select::([isa(uri::T)=>-<[_,_]>-.sum()]).isa::([a=>is(gt(1))])                                             % [a=>2,b=>4,c=>6]",
            "[a=>1,b=>2,c=>3]==[?(uri::T)=>-<[_,_]>-.sum()]?[a=>?>1]                                                                  % [a=>2,b=>4,c=>6]",
            /// /////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////
            "[1,2,3].select([_,noobj,_])                                                                                               % [1,noobj,3]",
            "[1,2,3].select([_,plus(5),_])                                                                                             % [1,7,3]",
            "[1,2,3].select([_,plus(5),_]).isa([_,is(gt(5)),_])                                                                        % [1,7,3]",
            "[1,2,3].select([_,plus(5),_]).isa([_,is(gt(15)),_])                                                                       % noobj",
            "[1,[2=>5],3].select([_,select([_=>plus(2)]),_])                                                                           % [1,[2=>7],3]",
            "[1,[2=>5],3].select([_,[_=>plus(2)],_])                                                                                   % [1,[2=>7],3]", // TODO: should select()/isa() be recurssive
            "[1,[2=>5],3].select([_,select([_=>plus(2)]),_]).isa([_,[_=>is(gt(6))],_])                                                 % [1,[2=>7],3]",
            "[1,[2=>5],3].select([_,select([_=>plus(2)]),_]).isa([_,[_=>is(gt(6))],is(gt(1))])                                         % [1,[2=>7],3]",
            "[1,[2=>5],3].select([_,select([_=>plus(2)]),_]).isa([_,[_=>is(gt(6))],is(gt(3))])                                         % noobj",
            "[1,[2=>5],3].select([_,select([_=>plus(2)]),_]).isa([_,[_=>is(gt(10))],_])                                                % noobj",
            "[1,[2=>5],3].select([-<[_,_],select([_=>plus(2)]),plus(7)]).isa([isa(lst::T[]),[_=>is(gt(6))],is(gt(3))])                 % [[1,1],[2=>7],10]",
            "[1,[2=>5],3].select([-<[_,_]>-.sum(),select([_=>plus(2)]),plus(7)]).isa([isa(lst::T[]),[_=>is(gt(6))],is(gt(3))])         % noobj",
            "[1,[2=>5],3].select([-<[_,_]>-.sum()-<[_],select([_=>plus(2)]),plus(7)]).isa([isa(lst::T),[_=>is(gt(6))],is(gt(3))])      % [[2],[2=>7],10]",
            // "[1,[2=>5],3].select([-<[_,_]>-.sum()-<[_]>-,select[_=>plus(2)],plus(7)]).isa([isa(int::T[]),[_=>is(gt(6))],is(gt(3))]) % [2,[2=>7],10]",
            "[a=>1,b=>2,c=>3].select([_=>is(gt(1))])                                                                                   % [b=>2,c=>3]",
            "[a=>[b=>[c=>[1,[x=>[y=>z]],3]]]].select([a/b=>[c=>[+1,[x=>[y=>?uri::T]],+133]]])                                          % [a/b=>[c=>[2,[x=>[y=>z]],136]]]",
            "[a=>[b=>[c=>[1,[x=>[y=>z]],3]]]].select([a/b=>[c=>[+1,[x=>[y=>?int::T]],+133]]])                                          % [a/b=>[c=>[2,noobj,136]]]",
            "[a=>[b=>[c=>[1,[x=>[y=>z]],3]]]].select([a/b=>[c=>[?>0.map(100),[x=>[y=>?int::T]],+133]]])                                % [a/b=>[c=>[100,noobj,136]]]"

    }, delimiter = '%')
    public void testIsASelect(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    // known-fail: the row "*a.>>{a,b/c}.sum() % 3" below — under the test
    // boot (code_resolve disabled, dynamic resolution) `.sum()` on a read
    // result resolves to the rec sum (dom REC.maybeSome wins; a read can
    // inherit its source's tid), so asRec() on an int element fails
    // ("unable to convert int::T to rec::T"); the console (strict
    // resolution) returns 3 correctly. a sibling row was worked around the
    // same way (.as(int::T).sum?int<=int{*}()). this is a
    // dynamic-resolution/read-tid dispatch issue, not a fail-text one.
    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "a -> [a=>1,b=>[c=>2,d=>[e,f,[g,h]]]]",
            "b -> [a=>1,b=>[c=>2,d=>!*a]]"
    })
    @CsvSource(value = {
            // >> ON A URI IS URI'S OWN CONTRACT OF RSHIFT (Marko, 2026-12-27): in a stream beside a rec, the uri steps to
            // its child and the rec selects its field
            "{<a/b>,[c=>3]}.>>c                                  % {a/b/c,3}",
            "*b                                                  % [a=>1,b=>[c=>2,d=>!*a]]",
            "*b/b                                                % [c=>2,d=>!*a]",
            "*b>>b                                               % [c=>2,d=>!*a]",
            "*b/b/d                                              % *a",
            "*b>>b>>d                                            % *a",
            "*b>>b>>d>>                                          % *a>>",
            "*a>>b/d/0                                           % e",
            "*a.>>.>>.>>.>>                                      % {g,h}",
            "*a.>>{a,b/c}                                        % {1,2}",
            "*a.>>{a,b/c}.sum()                                  % 3",
            "*a.-<{>>a,>>b/c}                                    % {1,2}",
            //  "*a.-<{>>a,>>b/c}.as(int::T).sum?int<=int{*}().sum()            % 3",
            "*b.>>b>>d>>b/c                                      % 2",
            "*b.>>b>>d>>b>>c                                     % 2",
            "*b.>>b>>d>>b>>c.<<.rshift(<..>)                     % noobj",
            "*b.>>b>>d>>b>>c.<<.rshift(<..>).rshift(<..>).rshift(<..>) % noobj",
            "*b.>>b>>d                                           % *a",
            "*a.>>b>>d>>2                                        % [g,h]",
            "*a.>>b>>d>>2>>1                                     % h",
            "*a.>>b>>d>><2/1>                                    % h",
            "*a.>><b/d/2/1>                                      % h",
            // uri << is pure uri arithmetic now — h (a uri leaf) retracts to the empty root.
            "*a.>><b/d/2/1>.<<                                   % <>",
            "*a.>>b>>d>>2.<<.<<.rshift(<..>)                     % noobj",
            "*a.>>b>>d>>2>>{0,1}                                 % {g,h}",
            "*a.>>b>>d>>{1,2}                                    % {f,[g,h]}",
            "*a.>>b>>d.-<[>>1,>>2]                               % [f,[g,h]]",
            "*a.>>b>>d.-<{>>1,>>2}                               % {f,[g,h]}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testLShiftRShift(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @ParameterizedTest
    @CsvSource(value = {
            /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////////////
            // mono — no children, no parent: << and >> are noobj
            "12<<                                                                                                      % noobj",
            "12>>                                                                                                      % noobj",
            "'abc'<<                                                                                                   % noobj",
            "'abc'>>                                                                                                   % noobj",
            "[[1]]>>0.<<                                                                                              % noobj",
            "[[1]]>>0.<< <../0>                                                                                       % noobj",
            "[a=>[b=>1]]>>a>><..>                                                                                    % noobj",
            "true<<4                                                                                                   % noobj",
            "false>>4                                                                                                  % noobj",
            /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////////////
            // rec — forward by key and backward by value. The empty selector and # enumerate the range or domain.
            "[a=>1,b=>2,c=>[d=>3,e=>[f=>4]]]>>                    % {1,2,[d=>3,e=>[f=>4]]}",
            "[a=>1,b=>2,c=>[d=>3,e=>[f=>4]]]>>#                   % {1,2,[d=>3,e=>[f=>4]]}",
            "[a=>1,b=>2,c=>[d=>3,e=>[f=>4]]]<<                    % {a,b,c}",
            "[a=>1,b=>2,c=>[d=>3,e=>[f=>4]]]<<#                   % {a,b,c}",
            "[a=>1,b=>2]<<1                                       % a",
            "[a=>1,b=>2]<<3                                       % noobj",
            "[a=>1,b=>2]<<{1,2}                                   % {a,b}",
            "[a=>{1,2},b=>2]<<2                                   % {a,b}",
            "[a=>{1,2},b=>2]<<{1,2}                               % {{2}a,b}",
            // a key carries its row's point coefficient: it is as many as the monomials it heads (Marko, 2026-12-18)
            "[a=>{1,2},b=>2]<<#                                   % {{2}a,b}",
            "[a=>{1,2,3,4}]<<                                     % {4}a",
            "[a=>{2}1]<<                                          % {2}a",
            "{3}[a=>1]<<                                          % {3}a",
            "[{2}b=>c]<<                                          % {2}b",
            "[a=>{1,2},b=>2].dom()                                % {{2}a,b}",
            "[a=>{1,2},b=>2].rng()                                % {1,{2}2}",
            "[a=>{2}1,b=>1]<<1                                    % {{2}a,b}",
            "[a=>1,b=>2]<<{1,1}                                   % {2}a",
            "[1=>a,2=>b]>>{1,1}                                   % {2}a",
            "[{2}1=>a,1=>b]>>{1,1}                                % a",
            "[outer=>[a=>1,b=>2]]>>outer.<<                       % {a,b}",
            // a uri selects the values it bimatches, never an address: a home is the name of one place, and a pattern
            // selects the homes below it (Marko, 2026-12-15)
            "[plus=></m/inst/plus>]<</m/inst/plus                 % plus",
            "[inst=></m/inst>,plus=></m/inst/plus>,count=></m/inst/count>]<</m/inst      % inst",
            "[inst=></m/inst>,plus=></m/inst/plus>,count=></m/inst/count>]<</m/inst/+    % {plus,count}",
            "[inst=></m/inst>,plus=></m/inst/plus>,count=></m/inst/count>]<</m/inst/#    % {inst,plus,count}",
            "[plus=></m/inst/plus>]<</m                           % noobj",
            "[plus=>{</m/inst/plus>,</m/x/plus>},x=></m/x/plus>]<</m/x/plus  % {plus,x}",
            "[plus=></m/inst/plus>]<<{2}</m/inst/plus>            % {2}plus",
            "*<::mem/redirect>.<</m/inst/plus                     % plus",
            "*<::mem/redirect>.<</m/inst                          % inst",
            "*<::mem/redirect>.<</m/inst/uri:c                    % uri:c",
            // a bare + or # reads every value, and a trailing / the relation of the read, by address as >> reads the
            // converse; a selector's dot segments fold first
            "[a=>1,b=>2]<<+                                       % {a,b}",
            "[a=>1]<<{2}#                                         % {2}a",
            "[a=>b].lshift(<b/>)                                  % (b=>a)",
            "[a=>b].lshift(<./b>)                                 % a",
            // a relative path traversals back reversed, as uri's own converse reverses it, and a selector meets the end as
            // it is written, a pattern by what it matches
            "[a=>b/c]<<b/c                                        % a",
            "[a=>b/c,d=>c/b]<<b/c                                 % a",
            "[a=>b/c,d=>c/b]<<c/b                                 % d",
            "[a=>b/c]<<b/+                                        % a",
            "[a=>b/c,d=>x/y]<<b/#                                 % a",
            "[a=>b/c]<<b                                          % noobj",
            "[a=>(x=>b/c)]<<b/c                                   % [x=>a]",
            "[a=><x/./y>].lshift(<x/./y>)                         % a",
            "[a=><x/./y>]<<x/y                                    % a",
            // the domain lists a key as written, while the converse traversals it back reversed
            "[a/b=>c]<<                                           % a/b",
            "[a/b=>c]<<c                                          % b/a",
            "[a=>b/c,d=>1]<<1                                     % d",
            "[,]<<                                               % noobj",
            "[,]>>#                                              % noobj",
            /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////////////
            // uri — pure uri arithmetic: << retracts (the parent); no obj parent links
            "a/b/c <<                                                                                                  % a/b",
            "a/b/c << 2                                                                                                % a",
            "a/b/c << 3                                                                                                % <>",
            "a/b/c/d << c/d                                                                                            % a/b",
    }, delimiter = '%', quoteCharacter = '~')
    public void testShift(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    // oneTime: the two seeds are only READ by the rows; re-declaring them before every row re-typed `reck` in
    // place mid-method (a redefinition is received by re-typing the registered type object), which is what made the
    // `[a,b].as(reck::T)` row resolve against a half-replaced type.
    @TestData(value = {"rec::T[?[=>]]@reck", "lst::T[?[,]]@lyst"}, oneTime = true)
    @CsvSource(value = {
            "true.as(bool::T)                                                                                            % true",
            "false.as(bool::T)                                                                                           % false",
            "true.as(bytes::T)                                                                                           % 0x01",
            "false.as(bytes::T)                                                                                          % 0x00",
            //"true.as(bytes::T).as(bool::T).as(bytes::T).as(bool::T)                                                      % true",
            //"false.as(bytes::T).as(bool::T).as(bytes::T).as(bool::T)                                                     % false",
            //"true.as(bytes::T).as(bool::T).as(bytes::T)                                                                  % 0x01",
            //"false.as(bytes::T).as(bool::T).as(bytes::T)                                                                 % 0x00",
            "true.as(int::T)                                                                                             % 1",
            "false.as(int::T)                                                                                            % 0",
            /// ////////////////////////////////////
            "1.as(bytes::T)                                                                                              % 1.as(bytes::T) [-- 0x0000000000000001 --]",
            "1.as(int::T)                                                                                                % 1",
            "1.as(str::T)                                                                                                % \"1\"",
            "1.as(real::T)                                                                                               % 1.0",
            "2.as(real::T)                                                                                               % 2.0",
            /// /////////////////////////////////////
            "1.0.as(real::T)                                                                                            % 1.0",
            "1.0.as(int::T)                                                                                             % 1",
            "1.0.as(int::T).as(real::T)                                                                                 % 1.0",
            "1.0.as(int::T).as(real::T).as(str::T)                                                                      % \"1.0\"",
            "1.0.as(int::T).as(real::T).as(str::T).as(real::T).as(int::T)                                               % 1",
            "1.0.as(int::T).as(real::T).as(str::T).as(real::T).as(int::T).as(real::T)                                   % 1.0",
            //"1.0.as(int::T).as(real::T).as(str::T).as(real::T).as(real::T).as(int::T).as(real::T)                       % 1.0",
            //"1.0=int::T=>=real::T=>=str::T=>=real::T=>=real::T=>=int::T=>=real::T=>                                     % 1.0",
            //"1.0=int::T=>_=real::T=>_=str::T=>_=real::T=>_=real::T=>_=int::T=>_=real::T=>                               % 1.0",
            "1.0.as(int::T).as(real::T).as(str::T)                                                                      % \"1.0\"",
            "1.23.as(int::T)                                                                                            % 1",
            "2.23.as(int::T)                                                                                            % 2",
            "2.23.as(str::T)                                                                                            % \"2.23\"",
            "2.23.as(str::T).as(real::T)                                                                                % 2.23",
            /// /////////////////////////////////////
            "\"abc\".as(str::T)                                                                                          % str::\"abc\"",
            "\"abc\".as(bytes::T)                                                                                        % 0x616263",
            "\"/a/b/c\".as(uri::T)                                                                                       % /a/b/c",
            "\"1\".as(int::T)                                                                                            % 1",
            /// /////////////////////////////////////
            "/a/b/c.as(uri::T)                                                                                           % /a/b/c",
            "/a/b/c.as(str::T)                                                                                           % \"/a/b/c\"",
            "/a/b/c.as(str::T).as(uri::T)                                                                                % /a/b/c",
            "/a/b/c.as(str::T).as(uri::T).as(str::T)                                                                     % \"/a/b/c\"",
            /// /////////////////////////////////////
            "a=>1.as(rel::T)                                                                                            % a=>1",
            "a=>1.as(rec::T)                                                                                            % [a=>1]",
            "a=>1.as(lst::T)                                                                                            % [a,1]",
            //"[a=>1].as(rel::T)                                                                                          % a=>1",
            /// /////////////////////////////////////
            "[a=>1,b=>2].as(rec::T)                                                                                      % [a=>1,b=>2]",
            "[a=>1,b=>2].as(reck::T)                                                                                     % reck::[a=>1,b=>2]",
            "[a=>1,b=>2].as(lst::T)                                                                                      % [(0=>(a=>1)),(1=>(b=>2))]",
            ///  /////////////////////////////////////
            "[a,b].as(lst::T)                                                                                            % [a,b]",
            // [,] is the empty lst, so lyst admits every lst (as [=>] lets reck admit every rec): only a non-lst is refused
            "[a,b].as(lyst::T)                                                                                           % lyst::[a,b]",
            "5.as(lyst::T)                                                                                               % <ERROR>",
            "[a,b].as(rec::T)                                                                                            % [0=>a,1=>b]",
            "[a,b].as(reck::T)                                                                                           % reck::[0=>a,1=>b]",
            "[a,b].as(rec::T).as(lst::T)                                                                                 % [(0=>(0=>a)),(1=>(1=>b))]",
            // A STREAM OF SEVERAL TYPES CASTS MEMBER BY MEMBER (2026-12-26): a sum names no one member, so the cast waits
            // for its members and each takes its own converter (one term's overload failed every member of the other)
            "{1,'a',2,'b'}.as(str::T)                                                                                    % {'1','a','2','b'}",
            "{'12',3}.as(int::T)                                                                                         % {12,3}",
            "{1,'a',2}.as(str::T).count()                                                                                % 3",
            // the cast left to the members answers its target, which types the reducer after it: typed by the sum,
            // int's sum took the strs the cast answered
            "{1,'a',2}.as(str::T).sum()                                                                                  % \"1a2\"",
            "{'12',3}.as(int::T).sum()                                                                                   % 15",
            // ONE CAST PER SIGNATURE (2026-12-26): as?rec<=str folds in the body that shared its signature, so a str value
            // makes no rec of a rec type that constructs none, as before, and a type still reifies
            "\"x\".as(rec::T)                                                                                              % <ERROR>",
            "str::T.as(rec::T)                                                                                           % [tid=>/m/str,vid=>/m/str]",
            "uri::T.as(rec::T)                                                                                           % [tid=>/m/uri,vid=>/m/uri]",
    }, delimiter = '%')
    public void testAs(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A VALUE A REC TYPE CANNOT CONSTRUCT IS REFUSED BY NAME (2026-12-26): a rec type with no constructor makes no rec of a
     * str or an int, which an {@code <ERROR>} row would pass for any failure, a missing constructor's included.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "\"x\".as(rec::T)          % a str value has no rec mapping",
            "5.as(rec::T)              % an int value has no rec mapping",
    }, delimiter = '%')
    public void testAsRefusesByName(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
    }

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "a -> [x=>!*b]",
            "b -> [x=>!*c]",
            "c -> 6"
    })
    @CsvSource(value = {
            "*a                                           % [x=>!*b]",
            "*a.>>x                                       % [x=>!*c]",
            "*a.>>x/x                                     % 6",
            "*a.>>x>>x.plus(4)                            % 10",
    }, delimiter = '%')
    public void testAuto(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{1,1,1,1,1}.dedup()                       % 1",
            "int{3}::1.dedup()                         % 1",
            "{a,b,c}.dedup()                           % {a,b,c}",
            "{a,a,a,b,c,c}.dedup()                     % {a,b,c}",
            "{1,<1>,'1'}.dedup()                       % {1,<1>,'1'}",
            // an objs whose members share no path at all: the fold of its members' tids factors into a branch, so
            // the count has to ride on that union (MObjs.tid) or the objs can not satisfy the type it derives from
            "{[a,b],1,<c>}.dedup()                     % {[a,b],1,<c>}",
            //"{1,2,3}.dedup(map?int<=int(0))            % 0",
            "{[a=>1,b=>2],[a=>1,b=>3]}.dedup()         % {[a=>1,b=>2],[a=>1,b=>3]}",
            //"{[a=>1,b=>2],[a=>1,b=>3]}.dedup(>>a)      % {[a=>1,b=>2]}",
            // dedup takes no argument, and one given is run on the whole stream when the call runs: of rshift's
            // contracts only the generic admits strs, and it is bound (Inst.resolve's fallback)
            "{'a','b'}.dedup(>>active).count()          % 2",
    }, delimiter = '%')
    public void testDedup(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A ONE-OBJ INSTRUCTION AFTER A STREAM OF UNKNOWN COUNT runs one obj at a time, as it does after a counted bulk:
     * {@code barrier()} and {@code dedup()} emit {@code A{*}}, and what follows them must mean what it means without
     * them ({@code barrier()} passes the objs through as is).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{1,2,3}.barrier().plus(1)                 % {2,3,4}",
            "{1,2,2,3}.dedup().plus(1)                 % {2,3,4}",
            "{[1,2],[3,4]}.>-                          % {1,2,3,4}",
            "{[1,2],[3,4]}.barrier(id?{*}()).>-        % {1,2,3,4}",
    })
    public void testOneObjInstructionAfterAStream(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }


    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "a -> [x=>!*b]",
            "b -> [x=>!*c]",
            "c -> 6"
    })
    @CsvSource(value = {
            "*a                                           % [x=>!*b]",
            "*a.>>x                                       % [x=>!*c]",
            "*a>>x                                        % [x=>!*c]",
            "*a.>>x/x                                     % 6",
            "*a>>x/x                                      % 6",
            "*a>>x>>x                                     % 6",
            "*a.>>x.>>x                                   % 6",
            "*a>>x>>x.plus(4)                             % 10",
    }, delimiter = '%')
    public void testAutoFrom(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "20.map(30)                                   % 30",
            "20.swap(30)                                  % 20",
            "|(plus(30)).map(20)                          % 20",
            "|(plus(30)).swap(20)                         % 50",
            "a.swap(|mult(x))                             % x/a",
            "{a,b,c}.swap(|mult(x))                       % {x/a,x/b,x/c}",
            "{a,b,c}.swap(|swap(mult(x)))                 % {a/x,b/x,c/x}",
            //"{a,b,c}.swap(|swap(swap(mult(x))))         % {x/a,x/b,x/c}",
            "[plus(2)]>-.swap(8)                                                       % 10",
            "[plus(2).plus(2)]==[as(inst::T)]>-.swap(8)                                % 12",
            "[plus(2).plus(2)]==[as(lst::T)]==[as(code::T)]==[as(inst::T)]>-.swap(1)   % 5",
            // ^ IS swap OF THE BLOCKED NEXT INST: x.^f(y) is y.f(x), the opposite product (Marko, 2026-12-03). The expected
            // side of a row is evaluated, so most rows state the transposition itself
            "\"a\".^plus(\"b\")                             % \"b\".plus(\"a\")",
            "\"a\".^plus(\"b\")                             % \"ba\"",
            "a.^mult(x)                                   % x.mult(a)",
            "a/b.^mult(c)                                 % c/a/b",
            "{a,b,c}.^mult(x)                             % {x/a,x/b,x/c}",
            "1.^plus(2).mult(3)                           % 9",
            "a.^^mult(x)                                  % a.mult(x)",
            // an inst with no arg has nothing to trade places with, so its opposite is itself
            "1.^_                                         % 1",
            "{1,2}.^_                                     % {1,2}",
            "a.^_.^mult(x)                                % x/a",
            // as an arg, ^ runs against the lhs like any arg: the arg of 1.plus(^plus(2)) is 2.plus(1)
            "1.plus(^plus(2))                             % 1.plus(2.plus(1))",
            "a.mult(^mult(x))                             % a/x/a",
            // under ^, an inst arg is still evaluated against the lhs, and the operands f would have seen trade places
            "a.^mult(^mult(b))                            % a.^mult(b).mult(a)",
            "a.^mult(^mult(b))                            % b/a/a",
            "a.^mult(mult(b))                             % a.mult(b).mult(a)",
            "[a].^mult({[b],[c],[d]})                     % {[b],[c],[d]}.mult([a])",
            // a named arg trades its value and keeps its name: 10.^inst(x=>3){…} is 3.inst(x=>10){…}
            "10.^inst(x=>3){ minus(*x) }                  % 3.inst(x=>10){ minus(*x) }",
            "10.^inst(x=>3){ minus(*x) }                  % -7",
            "10.^inst(x=>int::T){ *x + 5 }                % 15",
            // only the first named arg trades: y=>str::T still binds the lhs, which is no str, a type error
            "10.^inst(x=>int::T,y=>str::T){ *x.as(str::T) + *y.as(str::T) }   % <ERROR>",
            "10.^inst(x=>3,y=>'a'){ *x.as(str::T) + *y.as(str::T) }           % 3.inst(x=>10,y=>'a'){ *x.as(str::T) + *y.as(str::T) }",
            // the swapped-in lhs is emitted as each inst's dom asks: per member, or whole for a stream dom
            "1.^plus({10,20})                             % {10,20}.plus(1)",
            "{1,2}.^plus({10,20})                         % {11,21,12,22}",
            "1.^minus({10,20})                            % {9,19}",
            "1.^plus({10,20}).count()                     % 2",
            "1.swap(|(plus({10,20}).count()))             % 2",
            // the lhs takes the first arg's place, and the args and insts after it stay
            "1.^range({5,6,7,8},2)                        % {5,6,7,8}.range(1,2)",
            "a.swap(|(mult(x).mult(y)))                   % x/a/y",
            // a first arg that computes nothing leaves the swap nothing to run on, as noobj.plus(1) is nothing, and a
            // named arg's type that rejects the swapped-in lhs binds nothing
            "1.^plus(*/absent/value)                      % noobj",
            "\"a\".^inst(x=>int::T){ *x + 5 }               % noobj",
    }, delimiter = '%')
    public void testSwap(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "[plus(2).plus(2)]==[tid()]                                       % [/m/code]",
            "[|(plus(2).plus(2))]==[tid()]                                    % [/m/inst/block?args=[/m/code]]",
            "[plus(2)]==[tid()]                                               % [/m/inst/plus?args=[/m/int]]",
            "[plus(2).plus(2)]==[as(lst::T)]                                  % [[plus(2),plus(2)]]",
            "[plus(2).plus(2)]==[as(lst::T)]==[as(code::T)]                   % [plus(2).plus(2)]",
            // an instruction's span is laid along code, so the cast lays its run out as the steps it compresses: the
            // point once, a negative span as converse steps, and a range, a sum of runs, as one slot (Marko, 2026-12-03)
            "[mult(3).{2}plus(1)]==[as(lst::T)]                               % [[mult(3),plus(1),plus(1)]]",
            "[{2}plus(1).mult(3)]==[as(lst::T)]                               % [[plus(1),plus(1),mult(3)]]",
            "[mult(3).{2}plus{5}(1)]==[as(lst::T)]                            % [[mult(3),plus{5}(1),plus(1)]]",
            "[mult(3).{-2}plus(1)]==[as(lst::T)]                              % [[mult(3),{-1}plus(1),{-1}plus(1)]]",
            "[mult(3).{0,2}plus(1)]==[as(lst::T)]                             % [[mult(3),{0,2}plus(1)]]",
            "[plus(2)]==[as(lst::T)]                                          % [[plus(2)]]",
            // a pointed inst flowing as data is copies: the cast meets one, and the point rides on its answer, once.
            // Inside a code the point is the step's own, and stays on it
            "[plus{3}(2)]==[as(lst::T)]                                       % [{3}[plus(2)]]",
            "[mult{2}(3).{2}plus(1)]==[as(lst::T)]                            % [[mult{2}(3),plus(1),plus(1)]]",
            // a span lays up to the typer's unfold bound for a lst (past it the slot answers a caught fail)
            "[mult(3).{99}plus(1)]==[as(lst::T)].merge().merge().count()      % 100",
            "[mult(3).{2}plus(1)]==[as(inst::T)]>-.swap(1)                    % 5",
            "[mult(3).{2}plus(1)]==[as(lst::T)]==[as(code::T)]==[as(inst::T)]>-.swap(1)  % 5",
            "[mult(3).{-2}plus(1)]==[as(lst::T)]==[as(code::T)]==[as(inst::T)]>-.swap(1) % 1",
            "[plus(2).plus(2)]==[as(inst::T)]                                 % [/m/inst?rng=#&dom=#(){/m/inst/plus(2)./m/inst/plus(2)}]",
            "[plus(2).plus(2)]==[as(inst::T)]==[swap(4)]                      % [8]",
            "[*</usr/data/${*workload/xyz}/+>.count()]==[as(lst::T)]          % [[*</usr/data/${*workload/xyz}/+>,count()]]",
            "[db=>4,code=>|(*workload/db.plus(2))](workload=>_){ !*workload/code.apply() }         % 6",
    }, delimiter = '%')
    public void testCodeAsData(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // a one-inst pattern changes every inst it matches
            "[plus(1).mult(2).plus(3)]==[update([plus(int::T)=>mult(5)])]                              % [mult(5).mult(2).mult(5)]",
            // a run of insts matches as a whole
            "[plus(1).plus(2).mult(3)]==[update([plus(int::T).plus(int::T)=>plus(3)])]                 % [plus(3).mult(3)]",
            // nested pattern matching
            "[plus(1).mult(plus(mult(3)))]==[update([plus(?>0).mult(#(mult(_)))=>plus(+5)])]           % [plus(plus(5))]",
            "[plus(1).mult(plus(mult(3)))]==[update([plus(?>10).mult(#(mult(_)))=>plus(+5)])]          % [plus(1).mult(plus(mult(3)))]",
            // left to right and never overlapping, and the change is not matched again
            "[plus(1).plus(1).plus(1)]==[update([plus(int::T).plus(int::T)=>plus(2)])]                 % [plus(2).plus(1)]",
            // the name is a uri pattern
            "[plus(1).mult(2).plus(3)]==[update([</m/inst/{plus,mult}>(int::T)=>id()])]                % [id().id().id()]",
            // the arg is the type it must be: a bag is no int, and int{*} takes a bag
            "[start({1,2}).plus(1)]==[update([start(int::T)=>start(0)])]                               % [start({1,2}).plus(1)]",
            "[start({1,2}).plus(1)]==[update([start(int{*}::T)=>start(0)])]                            % [start(0).plus(1)]",
            // a value is itself
            "[plus(1).plus(2)]==[update([plus(2)=>mult(2)])]                                           % [plus(1).mult(2)]",
            // the rules run in order, each over what the last one left
            "[plus(1).mult(2)]==[update([plus(int::T)=>mult(3),mult(int::T)=>plus(4)])]                % [plus(4).plus(4)]",
            // a rec changes the matched run by its own rules: only a mult that follows a plus
            "[mult(1).plus(2).mult(3)]==[update([plus(int::T).mult(int::T)=>[mult(int::T)=>mult(7)]])] % [mult(1).plus(2).mult(7)]",
            // a key that is no code pattern is refused
            "[plus(1).mult(2)]==[update(['plus'=>mult(3)])]>-                                          % <ERROR>",
    }, delimiter = '%')
    public void testCodeUpdate(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            ">|[1,+2,+3]                                  % 6",
            "[1,+2,+3].>|                                 % 6",
            "1.>|[+2,+3]                                  % 6",
            "10.>|[+3,+2,+3]                              % 18",
            "1.>|[+2,10,+3]                               % 13",
            "1.>|[plus(2).plus(2)]                        % 5",
            "1>-[+2,+3]                                   % [1,plus(2),plus(3)]",
            "1>-[+2,+3]>|                                 % 6",
            "1>-[plus(2),plus(2)]>|                       % 5",
            // the empty list folds to the unit, fold([,]) = 1 (ring-theoretic-distributed-structures.md, Claim 22), which
            // passes its obj on: the obj before the fold, the list itself when the fold is its postfix, and nothing alone
            "5.>|[,]                                      % 5",
            "{1,2}.>|[,]                                  % {1,2}",
            "[,]>|                                        % [,]",
            ">|[,]                                        % noobj",
    }, delimiter = '%')
    public void testCascade(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(instruction = "what does the mtron expression {{{code}}} evaluate to?", input = "{{{code}}}", output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            "1.and(gt(2),lt(5))                           % false",
            //"1.gt(2) & lt(5)                            % false",
            // and takes two to eight bools, so a lone predicate resolves no and
            "{1,2,3,4,5}.and(gt(2))                       % <ERROR>",
            "{1,2,3,4,5}.and(gt(2),lt(5))                 % {false,false,true,true,false}",
            "{1,2,3,4,5}.and(gt(2),eq(3),lt(5))           % {false,false,true,false,false}",
            "1.is(and(gt(2),lt(5)))                       % noobj",
            "3.is(true)                                   % 3",
            "3.is(gt(2))                                  % 3",
            "{1,2,3,4,5,5}.is(gt(2))                      % {3,4,5,5}",
            "3.is(and(gt(2),lt(5)))                       % 3",
            "{1,2,3,4,5}.is(and(gt(2),lt(5)))             % {3,4}",
            "{1,2,3,4,5}.is(and(gt(2),eq(3),lt(5)))       % 3",
    }, delimiter = '%')
    public void testAndOr(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN OBJ IS A FUNCTION: a non-inst obj in a chain has no inst to run, so it is applied by map — {@code x..a} is
     * {@code x.map(a)} — and a chain of them applies left to right, a constant ending at the last one (Marko,
     * 2026-11-29). The double dot is also what keeps a value after a dot from reading as a decimal.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1..2                            % 2",
            "1..2..3                         % 3",
            "1..2..3..4                      % 4",
            "1..7..8..9..10                  % 10",
            "..7..8..9                       % 9",
            "1..7.plus(1)                    % 8",
            "1.map(7).map(8).map(9).map(10)  % 10",
    }, delimiter = '%')
    public void testObjAsFunction(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A FILTER IS ITS OWN CONVERSE (Theorem 14), so a negative span of a filter is the filter with its point kept,
     * and a filter that rejects still drops. The declaration may be GENERIC (is, filter are declared with A): the
     * claim is published at the bare operation, while the resolved contract is typed, so the backward traversal falls
     * back to the base path to find it.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.{-1}is(gt(3))                  % 5",
            "5.{-2}is(gt(3))                  % 5",
            "1.{-2}isa(int::T)                % 1",
            "1.{-3}isa(int::T)                % 1",
            "1.{-2}isa{3}(int::T)             % {3}1",
            "1.{-1}isa(int{2}::T)             % noobj",
            "1.{-2}filter(gt(0))              % 1",
    }, delimiter = '%')
    public void testFilterConverse(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "what does the expression {{{code}}} rewrite to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @Training(
            instruction = "what does the expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expectedResult}}}")
    @Training(
            instruction = "what does the rewritten expression {{{expected}}} evaluate to?",
            input = "{{{expected}}}",
            output = "{{{expectedResult}}}")
    @ParameterizedTest
    @CsvSource(value = {
            // id_removal_rewrite tests
            "1._._._                    % start(1)            % 1",
            "1._._._._                  % start(1)            % 1",
            "1._._._._._                % start(1)            % 1",
            "1._._._._._._              % start(1)            % 1",
            "1._._._._._._._            % start(1)            % 1",
            "1._._._._._._._._          % start(1)            % 1",
            "1._._._._._._._.+2         % start(1).plus(2)    % 3",
            "1._._._._._._._.+2._       % start(1).plus(2)    % 3",
            "1._._._._._._._.+(_)._     % start(1).plus(_)    % 2",

            // else_after_count_rewrite tests
            "{1,2,3}.count().else(0)                % {1,2,3}.count()              % 3",
            "{1,2,3}.count().else(999)              % {1,2,3}.count()              % 3",

            // split_collapse_rewrite tests (ring-theoretic branch collapsing)
            "{1}-<[plus(3),plus(3)]>-               % {1}.plus{2}(3)                % int{2}::4",
            "{1}-<[plus(2),plus(2),plus(2)]>-       % {1}.plus{3}(2)                % int{3}::3",
            "{5}-<[mult(2),mult(2)]>-               % {5}.mult{2}(2)                % int{2}::10",

            // split_merge_left_factor_rewrite tests (distributive property - left factoring)
            // Pattern: a-<[b.c.d, b.c.e]>- → a.b.c-<[d, e]>-
            "1-<[plus(2).mult(3), plus(2).mult(4)]>-                    % 1.plus(2).-<[mult(3),mult(4)]>-              % {9,12}",
            "5-<[plus(1).plus(1), plus(1).plus(2)]>-                    % 5.plus(1)-<[plus(1),plus(2)]>-               % {7,8}",
            "10-<[mult(2).plus(5), mult(2).plus(10)]>-                  % 10.mult(2).-<[plus(5),plus(10)]>-            % {25,30}",
            "{1,2}-<[plus(10).mult(2), plus(10).mult(3)]>-              % {1,2}.plus(10)-<[mult(2),mult(3)]>-          % {22,33,24,36}",
            "3-<[plus(1).plus(1).mult(2), plus(1).plus(1).mult(3)]>-    % 3.plus(1).plus(1)-<[mult(2),mult(3)]>-       % {10,15}",

            // split_merge_right_factor_rewrite tests (distributive property - right factoring)
            // Pattern: a-<[b.d, c.d]>- → a-<[b, c]>-.d
            // Note: The following test expects split_merge_collapse to work, which is currently not applying
            //"1-<[_.plus(2),plus(2)._,_.plus(2)._]>-._.sum()                       % 1.plus{3}(2).sum()                 % 9",
            "1-<[plus(2).mult(5), plus(3).mult(5)]>-                    % 1.-<[plus(2),plus(3)]>-.mult(5)              % {15,20}",
            "10-<[mult(2).plus(100), mult(3).plus(100)]>-               % 10.-<[mult(2),mult(3)]>-.plus(100)           % {120,130}",
            "5-<[plus(1).mult(2), plus(2).mult(2)]>-                    % 5.-<[plus(1),plus(2)]>-.mult(2)              % {12,14}",
            "{1,2}-<[plus(5).mult(10), plus(6).mult(10)]>-              % {1,2}-<[plus(5),plus(6)]>-.mult(10)          % {60,{2}70,80}",
            "2-<[mult(3).mult(2).plus(1), mult(4).mult(2).plus(1)]>-    % 2.-<[mult(3),mult(4)]>-.mult(2).plus(1)      % {13,17}",

            // Combined left and right factoring (both common prefix and suffix)
            // Note: With .repeat(), both rewrites apply iteratively - left factor extracts plus(1), then right factor extracts plus(10)
            "1-<[plus(1).mult(2).plus(10), plus(1).mult(3).plus(10)]>-  % start(1).plus(1).-<[mult(2),mult(3)]>-.plus(10)    % {14,16}",
    }, delimiter = '%')
    public void testRewrites(final String code, final String expected, final String expectedResult) throws Exception {
        AbstractMetatronTest.checkCodeRewrite(LOG, code, expected, expectedResult, false);
    }

    @Training(
            instruction = "what does the mtron expression {{{code}}} evaluate to?",
            input = "{{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @CsvSource(value = {
            "map(1.plus(2).explain()).type().vid()               % /m/report/explain_report % the refinement is the explanation vid",
            "1.plus(2).explain()>>desc>>rng                      % int          % expression-level head (whole rng)",
            "1.plus(2).explain()>>desc>>dom                      % noobj{0}     % expression-level start (whole dom)",
            "1.plus(2).explain()>>desc>>insts                    % 2            % inst count in desc metadata",
            "1.plus(2).explain()>>per_inst>>1>>op                % plus         % per-inst stage recs",
            "1.plus(2).explain()>>per_inst>>1>>form              % mapper       % per-inst form classification",
            "1.plus(2).explain()>>per_inst>>1>>args              % [2]          % the arg as its own obj, not a string",
            "1.plus(2).explain()>>per_inst>>0>>args              % [1]          % start's literal, its own obj",
            "1.plus(2).explain()>>per_inst>>1>>c_rng             % 1            % per-inst range coefficient",
            "5.cc(3).explain()>>per_inst>>1>>op                  % cc           % a range unbounded below (cc's A.any()) is reported, not refused",
            "5.cc(3).explain()>>per_inst>>1>>c_rng               % noobj        % ... and has no least count, so its c_rng is omitted",
            // a branch reports its own rule: c_dom is its grain ({?} → {1}), c_rng the sum of its branches' rngs
            "1.branch(+1,+2).explain()>>per_inst>>1>>c_dom        % 1            % a branch's c_dom is its grain, one obj",
            "1.branch(+1,+2).explain()>>per_inst>>1>>c_rng        % 2            % ... and its c_rng the sum of its branches' rngs",
            "1.branch(+1,+2).explain()>>format.has('#[{]2[}]::T').count() % 1  % the rng type names the summed count over unresolved branches (#)",
            "1.branch(plus(1).mult(2),plus(2).mult(3)).explain()>>format.has('int[{]2[}]::T').count() % 1 % members held compiled type it (int)",
            // c_out is the running product of each stage's RUN coefficient, seeded at one
            "1.plus(2).explain()>>per_inst>>0>>c_out             % 1            % the running output starts at one",
            "1.branch(+1,+2).explain()>>per_inst>>1>>c_out       % 2            % ... and is the product of the run coefficients so far (1 × 2)",
            "1.branch(+1,+2).branch(+1,+2).explain()>>per_inst>>2>>c_out % 4    % 1 × 2 × 2, the branch compounding",
            "1.branch(+1,+2).plus(10).sum().explain()>>per_inst>>3>>c_out % 1    % a reducer's {*} dom collapses the output to its rng",
            "{1,2,3}.plus?int{2}<=int{3}(1).explain()>>per_inst>>1>>c_out % 2   % a page ({3} dom) groups the stream and scales ({2} rng): 3/3 × 2",
            // A RUN IS NOT ONE EVALUATION: a span compounds a step that answers more than one obj, and a span range
            // sums its independent runs (Definition 3)
            "1.{2}branch(id(),id()).explain()>>per_inst>>1>>c_out % 4           % the branch's lanes compound over the run: 2^2",
            "1.{3}branch(id(),id()).explain()>>per_inst>>1>>c_out % 8           % ... and 2^3",
            "1.{2,3}branch(id(),id()).explain()>>per_inst>>1>>c_out % 12        % a span range sums its runs: 4 + 8",
            "1.{2,3}plus(1).explain()>>per_inst>>1>>c_out       % 2             % a mapper's run answers one obj, and a range keeps two runs",
            "1.{0,1}plus(1).explain()>>per_inst>>1>>c_out       % 2             % the zero run and the one run",
            "5.{-1,1}plus(1).explain()>>per_inst>>1>>c_out      % 3             % a span across zero traversals three runs",
            "1.{2}branch(id(),id()).explain()>>per_inst>>1>>c_rng % 2           % c_rng stays the lane sum of ONE evaluation",
            "1.plus(2).explain()>>format.count()                 % 1            % one report table (a bulk analysis dom applied it twice)",
            "1.plus(2).explain()>>format.type()                  % str::T       % the table is a plain str, not a str{2} multiplicity",
            // a span is one instruction (Marko, 2026-11-15), and the table writes it {span}inst{point}, as the language does
            "0.{10}plus(4).explain()>>desc>>insts                % 2            % a span is one instruction, its run traversed when it applies",
            "0.{10}plus(4).explain()>>format.has('[{]10[}]plus').count() % 1    % the span is written before the op",
            "0.{10}plus(4).explain()>>format.has('plus[{]10').count()    % 0    % ... never after it, where a point is written",
            "1.{2}plus{3}(1).explain()>>format.has('[{]2[}]plus[{]3[}]').count() % 1 % span and point each in its place, never their product",
            // THE REWRITE CHAIN IS WIRED — desc.rewrite used to be hardcoded noobj, so there was no way to reach the
            // pre-analysis stage at all. Each row here fails on that older code. The COMPILED-vs-SUBMITTED staging
            // itself cannot be exhibited in this suite: the only rules mounted here are /m's, and explain_analysis is
            // registered AFTER them (id_removal runs first, so the snapshot it takes has already lost id()) — the
            // chain only survives a stage boundary when a LATER-mounted ISA's rule does the collapsing, which is
            // catInstSetTest.testExplainReportsTheCompiledChain's job.
            "6.id().explain()>>desc>>rewrite>>desc>>insts        % 1            % desc.rewrite leads to the pre-analysis stage's explanation rec",
            "6.id().explain()>>desc>>rewrite>>desc>>rewrite      % noobj        % ... and that rec terminates the chain",
            // EXPLAIN EXTENSIONS (Marko, 2026-11-20): each is a rewrite that writes its rec at ext/<name>. The topology
            // extension draws a chain that fans out, and a chain that runs in one place has none to draw
            "1.plus(2).explain()>>ext/topology                   % noobj        % a chain that fans out nowhere has no topology",
            "1.plus(2).explain()>>ext/topology/format            % noobj        % ... so it has no drawing to read",
            "1.plus(2).explain()>>format.has('//local').count()  % 0            % ... and its table has nothing appended",
            // the rows read the flow the drawing is derived from: a head branch's seed (>>0), where lanes that start from
            // parts of it sum to it and lanes that start from one seed hold it once, and each lane's stages, where a span
            // from 0 keeps the lhs as its zero step (three, and their sum, four)
            "branch?<={0}(<~> => start({1,2,3}).plus(10), <::> => start({4}).plus(20)).explain()>>ext/topology/flow>>0              % ['{4}']                   % parts of a seed sum to it",
            "branch?<={0}(<~> => start({1,2}).plus(10), <::> => start({1,2}).plus(20)).explain()>>ext/topology/flow>>0              % ['{2}']                   % one seed copied is held once",
            "branch?<={0}(<~> => start({1,2,3}).{0,1}sum(), <::> => start({4}).plus(1)).explain()>>ext/topology/flow>>1>-.>>stage   % {['{3}','{4}'],['{1}','{1}']} % the zero step is the lhs",
            // negative steps traversal the declared converse, one pointed step per exponent, else one limbo per obj
            "branch?<={0}(<~> => start(5).{-2,0}plus(1), <::> => start(1)).explain()>>ext/topology/flow>>1>-.>>stage                % {['{1}','{3}'],['{1}']}   % int plus declares its converse: three",
            "branch?<={0}(<~> => start('marko').{-2,0}plus('a'), <::> => start(1)).explain()>>ext/topology/flow>>1>-.>>stage        % {['{1}','{2}'],['{1}']}   % str plus declares none: a limbo and the lhs",
            "branch?<={0}(<~> => start(5).{-1,1}plus{3}(1), <::> => start(1)).explain()>>ext/topology/flow>>1>-.>>stage             % {['{1}','{9}'],['{1}']}   % every step is pointed: nine",
    }, delimiter = '%')
    public void testExplain(final String code, final String expected, final String desc) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training.SkipTraining(reason = "multi-line structural assertion")
    @Test
    public void testExplainRecStructure() {
        final Obj r = ObjmtronSerializer.eval("1.plus(2).explain()");
        assertFalse(r.isFail(), "explain() should not fail: " + r);
        assertTrue(r.toString().contains("desc"), "explain rec should carry desc metadata: " + r);
        assertTrue(r.toString().contains("per_inst"), "explain rec should carry per-inst stages: " + r);
        assertTrue(r.toString().contains("plus"), "per-inst stages should list plus: " + r);
        assertTrue(r.toString().contains("mapper"), "per-inst stages should carry the form classification: " + r);
        assertTrue(r.toString().contains("format"), "explain rec should carry the lazy format: " + r);
    }

    @Training.SkipTraining(reason = "multi-line structural assertion")
    @Test
    public void testExplainIsOneReport() {
        // explain_analysis' dom is maybe (not maybeSome): a bulk/gather dom made the monad loop
        // apply the report closure a second time on the barrier flush, so explain() came back as
        // two identical recs and >>format as a {2} str (the table rendered twice)
        final Obj r = ObjmtronSerializer.eval("1.plus(2).explain()");
        assertFalse(r.isFail(), "explain() should not fail: " + r);
        assertTrue(r.tid().c().isOne(), "explain() should be one report rec, not a multiplicity: " + r.tid());
        final Obj fmt = ObjmtronSerializer.eval("1.plus(2).explain()>>format");
        assertTrue(fmt.tid().c().isOne(), ">>format should be one text table, not a multiplicity: " + fmt.tid());
    }

    @Training.SkipTraining(reason = "multi-line structural assertion")
    @Test
    public void testExplainFormatRendersTextTable() {
        // the lazy `>>format` is materialized with a NOOBJ lhs in the interactive console; the
        // harness chain applies it with the rec as lhs, which the noobj dom rejects — so pull
        // the lazy inst out of the rec and apply it the console way
        final Obj r = ObjmtronSerializer.eval("1.plus(2).explain()");
        assertFalse(r.isFail(), "explain() should not fail: " + r);
        final Obj fmt = r.asRec().atDirect("format");
        final Obj t = fmt.isCall() ? fmt.asCall().apply(NoObj.noobj()) : fmt;
        assertTrue(t.toString().contains("plus"), "the format should render the insts of the text table: " + t);
    }

    @Training.SkipTraining(reason = "asserts the evaluated result's type vid after the console's compile-then-processor traversal; the CSV column is a type vid, not the value the expression yields")
    @ParameterizedTest
    @CsvSource(value = {
            "1.plus(2).explain()       % /m/report/explain_report",
            "1.plus(2).explain()>>format % /m/str",
            "1.plus(2).profile()       % /m/report/profile_report",
            "1.plus(2).profile()>>format % /m/str",
            "1.plus(2).explain()>>ext/equation % /m/report",
            "branch?<={0}(<~> => start(1), <::> => start(2)).explain()>>ext/topology % /m/report",
            "map(1.plus(2).explain())  % /m/report/explain_report",
    }, delimiter = '%')
    public void testAnalysisSurvivesTheProcessorTraversal(final String code, final String expectedVID) {
        // the console's path: compile, then run the compiled chain on the processor
        final Code compiled = Machine.current().compiler().process().apply(ObjmtronSerializer.parse(code)).asCode();
        // the processor traversals a chain by position vid, so an un-numbered inst is a traversal it cannot make
        for (final Inst inst : compiled.insts())
            assertNotNull(inst.vid(), "a compiled inst must carry its position vid: " + inst.tid() + " in " + code);
        final Obj result = Machine.current().processor().apply(compiled).apply(noobj());
        assertFalse(result.isFail(), code + " must not fail: " + result);
        assertEquals(expectedVID, result.type().vid().toString(), code + " => " + result);
        if (expectedVID.startsWith("/m/report/")) {
            assertEquals(mInstSet.REPORT_TID, result.type().tid().basePath());
            assertTrue(result.asRec().at("format").isStr());
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "parse(application/json::'{\"a\":12}')          % [a=>12]",
            "application/json::'{\"b\":[1,2,3]}'.parse(_)   % [b=>[1,2,3]]",
            "application/mtron::'[c=>[4,5]]'.parse(_)       % [c=>[4,5]]",
            "text/plain::'[d=>1]'.parse(_)                  % \"[d=>1]\"",
    }, delimiter = '%')
    public void testParse(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }
}
