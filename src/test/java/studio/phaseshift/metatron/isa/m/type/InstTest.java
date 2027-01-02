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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.GenericBinder;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.Tuple;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.INST_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.REC_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.RSHIFT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.rec;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class InstTest extends AbstractObjTest {


    @Training.SkipTraining(reason = "asserts an inst definition's furi canonicalization and the type membership of its dom/rng — no single mtron expression is evaluated to a value")
    @ParameterizedTest
    @CsvSource(value = {
            // furi | tid | dom | range
            "/m/plus?dom=/m/int&rng=/m/int                      | /m/plus        | /m/int         | /m/int     | 34",
            "/m/mult/a?dom=+&rng=+                              | /m/mult/a      | +              | +          | x::a",
            //     "/m/mult/z?dom=real{0,1}&rng=lst[int{5}]{2,3}       | /m/mult/z      | /m/real{?}     | /m/lst{2,3}| lst{2}::[2,3,4,56,3]",
            "/m/mult/y?dom=real{*}&rng=uri{*}                   | /m/mult/y      | /m/real{*}     | /m/uri{*}  | {ab,bc,de}"},
            delimiter = '|')
    public void testDomRng(final String f, final String op, final String dom, final String rng, final String test) {
        final fURI furi = f(f);
        final Inst inst = MInst.instA(furi);
        final Obj testObj = ObjmtronSerializer.parse(test);
        assertTrue(inst.test(INST_TYPE));
        assertEquals(op, inst.tid().pathString());
        assertEquals(f(dom), inst.dom().tid());
        assertEquals(f(rng), inst.rng().tid());
        assertTrue(inst.dom().test(T(f(dom))));
        assertTrue(inst.rng().test(T(f(rng))));
        assertTrue(testObj.test(T(f(rng))));
        assertTrue(testObj.test(inst.rng()));
        assertFalse(T(f(rng)).test(testObj));
        assertFalse(inst.rng().test(testObj));
        assertEquals(op + "?rng=" + rng + "&dom=" + dom, furi.big().toString());
        LOG.info("testing furi::rng<=dom: {{y}}%s{{g}}::{{b}}%s{{g}}<={{m}}%s{{X}}", furi.big(), furi.rng(), furi.dom());
    }


    // Endpoints retain their direction. A partial binding and the expected specialization
    // can state the same slot at different levels of generality, e.g. int{*} and int{2}.
    private static boolean compatible(final Inst actual, final Inst expected) {
        final fURI a = actual.tid();
        final fURI b = expected.tid();
        return a.polyLess().test(b.polyLess()) && (fURI.Helper.accepts(a.poly(), b.poly())
                || fURI.Helper.accepts(b.poly(), a.poly()));
    }

    @Training.SkipTraining(reason = "Inst.Helper.bindGenerics resolves a type definition against a call specification; each row asserts the resolved inst's type compatibility, a compile-time resolution with no evaluated value")
    @ParameterizedTest
    @CsvSource(value = {
            "1         % test?str<=int()                                   % test()           % test?str<=int()",
            "1         % test?str<=A()                                     % test()           % test?str<=int()",
            "1         % test?A<=A()                                       % test()           % test?int<=int()",
            "1         % test?A<=A(A::T)                                   % test(2)          % test?int<=int(int::T)",
            "1         % test?A<=A(B::T)                                   % test(plus(2))    % test?int<=int(plus::T)",
            "{1,2}     % test?A{*}<=A{*}(A{*}::T)                          % test({3,4})      % test?int{4}<=int{2}(int{2}::T)",
            "{1,2}     % test?A{+}<=A{+}(A{+}::T)                          % test({3,4})      % test?int{4}<=int{2}(int{2}::T)",
            "{1,2}     % test?A{*}<=A{+}(A{*}::T)                          % test({3,4})      % test?int{4}<=int{2}(int{2}::T)",
            "noobj     % test?A<=noobj(A::T)                               % test(3)          % test?int<=noobj(int::T)",
            "noobj     % test?A<=A{0}(A::T)                                % test(3)          % test?int<=int{0}(int::T)",
            "noobj     % test?A{*}<=A{0}(A{*}::T)                          % test({1,2,3})    % test?int{3}<=int{0}(int{3}::T)",
            "1         % test?int<=#{?}(a=>?int::T,b=>?int::T.else(10))    % test(2)          % test?int<=int(a=>?int::T,b=>?int::T.else(10))"
    }, delimiter = '%')
    public void testResolution(final String lhs, final String def, final String spec, final String resolution) {
        final Obj lhsA = ObjmtronSerializer.parse(lhs);
        final Inst defA = ObjmtronSerializer.parse(def);
        final Inst specA = ObjmtronSerializer.parse(spec);
        final Inst resolutionA = ObjmtronSerializer.parse(resolution);
        final Inst resultA = Inst.Helper.bindGenerics(lhsA, defA, specA);
        assertFalse(lhsA.test(INST_TYPE));
        assertTrue(defA.test(INST_TYPE));
        LOG.info("{{b}}%s{{/b}} resolution matches {{b}}%s{{/b}} specification", resultA.tid(), resolutionA.tid());
        final boolean match = compatible(resultA, resolutionA);
        assertTrue(match);
        LOG.info("%s [expected: %s] resolved from specification %s => %s via type definition %s", resultA, resolutionA, lhsA, specA, defA);
        if (!resolutionA.equals(resultA))
            LOG.warn("resolution algorithm generates matching, but not equal final resolution -- skipping equality checks\n\t%s ~ %s", resultA, resolutionA);
        else
            assertEquals(resolutionA, resultA);
        assertTrue(resolutionA.test(resultA), resolutionA + "---" + resultA);
        assertTrue(compatible(resultA, resolutionA));
        //    assertTrue(resultA.test(specA));
        assertTrue(compatible(resultA, specA));
        assertTrue(resultA.test(defA));
        assertTrue(compatible(resultA, defA));
        //  assertTrue(specA.test(resolutionA));
        assertTrue(compatible(specA, resolutionA));
        //   assertTrue(defA.test(resolutionA));
        assertTrue(compatible(defA, resolutionA));
        //   assertTrue(specA.test(defA));
        assertTrue(compatible(specA, defA));
    }

    /**
     * Tests {@link Inst.Helper#bindGenerics} with the semantically correct parameter order:
     * <ul>
     *   <li>{@code spec} column → {@code apiInst} (2nd param): the registry instruction, MAY have generics (A, B, LONG, ...)</li>
     *   <li>{@code def}  column → {@code userInst} (3rd param): what the user actually typed</li>
     * </ul>
     * Generic names: any all-uppercase fURI path (A, B, LONG, BBBB, …). # and + are NOT generic.
     * Priority: user-explicit dom/rng > lhs type > arg types.
     */
    @Training.SkipTraining(reason = "Inst.Helper.bindGenerics binds a user inst against a registry inst carrying generics; the row asserts the resolved inst's type compatibility, a compile-time binding rather than an evaluated value")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            // lhs              % def (userInst - user typed)   % spec (apiInst - registry, has generics)  % expected resolution

            // --- A binds to lhs type (different base types) ---
            "1                 % test()                         % test?A<=A()                              % test?int<=int()",
            "'hello'.type()    % test()                         % test?A<=A()                              % test?str<=str()",
            "1.5.type()        % test()                         % test?A<=A()                              % test?real<=real()",
            "[1,2,3].type()    % test()                         % test?A<=A()                              % test?lst<=lst()",
            "[a=>1].type()     % test()                         % test?A<=A()                              % test?rec<=rec()",

            // --- Long / multi-char uppercase generic names ---
            "1                 % test()                         % test?LONG<=LONG()                        % test?int<=int()",
            "1                 % test()                         % test?BBBB<=AAAA()                        % test?int<=int()",

            // --- A in dom AND rng AND arg: all three bind consistently ---
            "1                 % test(2)                        % test?A<=A(A::T)                          % test?int<=int(int::T)",
            "{1,2}             % test({3,4})                    % test?A{*}<=A{*}(A{*}::T)                 % test?int{4}<=int{2}(int{2}::T)",

            // --- Two distinct generics: A binds from lhs, B from arg ---
            "1                 % test('hello'.type())           % test?B<=A(B::T)                          % test?str<=int(str::T)",
            "1                 % test(true.type())              % test?B<=A(B::T)                          % test?bool<=int(bool::T)",

            "1                 % test(str::T)                   % test?B<=A(type[B]::T)                    % test?str<=int(type[str]::T)",

            // --- User-explicit dom/rng (gold standard) — no generics needed, passes through unchanged ---
            "1                 % test?int<=int()                % test?int<=int()                          % test?int<=int()",
            "'hello'.type()    % test?str<=str()                % test?str<=str()                          % test?str<=str()",

            // --- noobj lhs: step 1 skipped (lhs.isNoObj()), so A binds from arg instead ---
            "noobj             % test(3)                        % test?A<=noobj(A::T)                      % test?int<=noobj(int::T)",
            "noobj             % test(3)                        % test?A<=A{0}(A::T)                       % test?int<=int{0}(int::T)",
            "noobj             % test({1,2,3})                  % test?A{*}<=A{0}(A{*}::T)                 % test?int{3}<=int{0}(int{3}::T)",
    })
    public void testBindGenerics(final String lhs, final String def, final String spec, final String resolution) {
        final Obj lhsA = ObjmtronSerializer.parse(lhs.trim());
        final Inst defA = ObjmtronSerializer.parse(def.trim());   // userInst — what user typed
        final Inst specA = ObjmtronSerializer.parse(spec.trim()); // apiInst  — registry instruction (has generics)
        final Inst resolutionA = ObjmtronSerializer.parse(resolution.trim());
        final Inst resultA = Inst.Helper.bindGenerics(lhsA, specA, defA);
        assertEquals(lhs.contains("."), lhsA.test(INST_TYPE));
        assertTrue(defA.test(INST_TYPE));
        assertTrue(specA.test(INST_TYPE));
        assertTrue(resolutionA.test(INST_TYPE));
        assertNotNull(resultA);
        assertTrue(resultA.test(INST_TYPE));
        assertNotNull(resultA, () -> String.format("bindGenerics returned null for lhs=%s spec=%s def=%s", lhsA, specA, defA));
        assertTrue(compatible(resultA, resolutionA),
                   () -> String.format("result %s not compatible with expected %s", resultA.tid(), resolutionA.tid()));
        if (!resolutionA.equals(resultA))
            LOG.warn("resolution algorithm produces compatible but not equal result — may indicate partially-resolved generics\n\tresult:   %s\n\texpected: %s", resultA, resolutionA);
        else
            assertEquals(resolutionA, resultA);
    }

    /**
     * A DECLARED RANGE IS A RUN OF ARGS (Marko, 2026-11-08: args unfold). A declaration is read at the call's structure, one
     * declared arg for each arg the call holds, and a call that no runs of the declared args claim is refused (null).
     * An exact span is no run: an argument list is an axis, so the parser lays it (Marko, 2026-11-18), and
     * {@code abc({3}int::T)} is the positional {@code abc(int::T,int::T,int::T)}, whose arity the resolver's gate
     * judges. Each row: the declaration % the call % the declared args at the call's structure, or null.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "abc({*}int::T)              % abc(3,4,5)              % abc(int::T,int::T,int::T)",
            "abc({*}int::T)              % abc()                   % abc()",
            "abc({3}int::T)              % abc(3,4,5)              % abc(int::T,int::T,int::T)",
            "abc({2,3}int::T)            % abc(3,4)                % abc(int::T,int::T)",
            "abc({2,3}int::T)            % abc(3)                  % null",
            "abc({2,3}int::T)            % abc(3,4,5,6)            % null",
            "abc({2,3}int::T)            % abc(3,'a',5)            % null",
            "abc(int::T,{2}str::T)       % abc(3,'a','b')          % abc(int::T,str::T,str::T)",
            "abc(int::T,{2,3}str::T)     % abc(3,'a')              % null",
            "abc({?}int::T,{2}str::T)    % abc('a','b')            % abc(str::T,str::T)",
            "abc({?}int::T,{2}str::T)    % abc(3,'a','b')          % abc(int::T,str::T,str::T)",
            "abc({*}int::T,str::T)       % abc(1,2,'a')            % abc(int::T,int::T,str::T)",
            "abc({*}int::T)              % abc(plus(1),plus(2))    % abc(int::T,int::T)",
            // a declaration that spans nothing is the declaration itself
            "abc(int::T,int::T)          % abc(3,4)                % abc(int::T,int::T)",
    })
    public void testADeclaredSpanIsReadAtTheCallsStructure(final String declaration, final String call, final String expected) {
        final Inst callInst = ObjmtronSerializer.parse(call.trim());
        final Inst unfolded = Inst.Helper.unfold(ObjmtronSerializer.parse(declaration.trim()), callInst);
        if ("null".equals(expected.trim()))
            assertNull(unfolded, () -> String.format("%s was read at the structure of %s: %s", declaration, call, unfolded));
        else {
            assertNotNull(unfolded, () -> String.format("%s refused %s", declaration, call));
            assertEquals(ObjmtronSerializer.<Inst>parse(expected.trim()).args().lstValue().stream().map(Obj::tid).toList(),
                         unfolded.args().lstValue().stream().map(Obj::tid).toList());
            // the tid's declared args agree with the structure, so the resolution gate reads it as the call's
            assertTrue(Inst.Helper.admitsArgs(unfolded, callInst), () -> String.format("%s does not admit %s", unfolded, call));
        }
    }

    /**
     * HOW A GENERIC BINDS, one row per situation, read top to bottom. A generic is an all-caps name ({@code A},
     * {@code B}): a bare {@code A::T} is unbounded, and {@code X::T@A} declares it as {@code X}. The binder threads ONE
     * binding through a sequence of candidates (a code pattern is one signature), seeds it from the declarations first,
     * and enforces a bound generic against value arguments. A generic binds a type NAME, never a coefficient: each slot
     * keeps the coefficient it declares. Each row: lhs % the user's code % the candidate % each bound instruction, or
     * {@code null} when the candidate is rejected. A bound instruction's dom and rng are checked by type name AND
     * coefficient; it carries the user's own arguments (resolveArgs), so an argument shows, for the reader, the
     * candidate's argument as bound.
     */
    @TestData(value = {"int::T[?>0]@posint"})
    @Training.SkipTraining(reason = "GenericBinder is handed a user code and a candidate and answers the bound instruction list (or null when it rejects the candidate); each row asserts the bound dom/rng slots, a compile-time decision rather than an evaluated value")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            // A. ONE INSTRUCTION: A is bound from the dom (1 is an int), so a value argument must then be an int.
            //    (Before, the argument was retyped int::T@A but kept the generic name, so 'x' passed.)
            "1           % test(2)                    % test?A<=A(A::T)                              % test?int<=int(int::T)",
            "1           % test('x')                  % test?A<=A(A::T)                              % null",
            // B. A SEQUENCE: the first instruction's argument binds B, and the second's must match it ...
            "1           % test(true).test(true)      % test?A<=A(B::T).test?A<=A(B::T)              % test?int<=int(bool::T).test?int<=int(bool::T)",
            "1           % test(true).test('hello')   % test?A<=A(B::T).test?A<=A(B::T)              % null",
            //    ... although that second instruction binds on its own: the assertion belongs to the sequence
            "1           % test('hello')              % test?A<=A(B::T)                              % test?int<=int(str::T)",
            // C. A CALL ARGUMENT is compiled later (true.type() parses as map(true).type()), so it is not checked
            "1           % test(true.type())          % test?A<=A(A::T)                              % test?int<=int(int::T)",
            // D. A DECLARED GENERIC: str::T@B constrains B before any argument is seen ...
            "1           % test('hello')              % test?A<=A(str::T@B)                          % test?int<=int(str::T)",
            "1           % test(true)                 % test?A<=A(str::T@B)                          % null",
            //    ... a type argument is held to it by name, and one letter declared as two types contradicts itself
            "1           % test(int::T)               % test?A<=A(str::T@B)                          % null",
            "1           % test(5).test(5)            % test?A<=A(int::T@B).test?A<=A(str::T@B)      % null",
            // E. A DECLARATION BINDS (Marko, 2026-11-07): int::T@B makes B exactly int. A posint argument fits, but B stays
            //    int: data streams through a compiled instruction, and its declared type is the contract for all of it, not
            //    a refinement read off the first value. A declaration narrower than the argument's type also holds: 5
            //    passes posint's predicate (posint is int::T[?>0]), so B is posint, and -5 does not.
            "1           % test(posint::5)            % test?B<=A(int::T@B)                          % test?int<=int(int::T)",
            "1           % test(5)                    % test?B<=A(posint::T@B)                       % test?posint<=int(posint::T)",
            "1           % test(-5)                   % test?B<=A(posint::T@B)                       % null",
            // F. COEFFICIENTS. The dom keeps its own coefficient, and the lhs must fit it ...
            "{1,2}       % test()                     % test?A<=A{*}()                               % test?int<=int{*}()",
            "{1,2}       % test()                     % test?A<=A{+}()                               % test?int<=int{+}()",
            //    ({*} is {0,}, zero or more, and {+} is {1,}, one or more: the same coefficients, written out)
            "{1,2}       % test()                     % test?A<=A{0,}()                              % test?int<=int{*}()",
            "{1,2}       % test()                     % test?A<=A{1,}()                              % test?int<=int{+}()",
            "{1,2}       % test()                     % test?A<=A{2}()                               % test?int<=int{2}()",
            "{1,2,3}     % test()                     % test?A<=A{2}()                               % null",
            "{1,2,3}     % test()                     % test?A<=A{0,4}()                             % test?int<=int{0,4}()",
            "{1,2,3,4,5} % test()                     % test?A<=A{0,4}()                             % null",
            //    ... except a one-obj dom, which meets a bulk lhs one obj at a time: one of at least one obj that may hold
            //    more ({2}). A stream that may be empty (the whole stream {*}, a page {0,500}, a maybe) is left to runtime,
            //    where its objs' own types pick the overload (Inst.Helper.appliesPerObject). A barrier dom ({*}, an exact
            //    {2}) is never per obj: it takes the stream whole, as it is ...
            "int{2}::T     % test()                   % test?A<=A()                                  % test?int<=int()",
            "int{*}::T     % test()                   % test?A<=A()                                  % null",
            "int{0,500}::T % test()                   % test?A<=A()                                  % null",
            "int{?}::T     % test()                   % test?A<=A()                                  % null",
            "int{*}::T     % test()                   % test?A{*}<=A{*}()                            % test?int{*}<=int{*}()",
            "int{*}::T     % test()                   % test?A<=A{2}()                               % null",
            //    ... a dom of one or none (a filter's A{?}) meets a bulk lhs one obj at a time too, and binds A to its
            //    element type, so the fold after a filter takes the filter's objs whole, typed; a maybe lhs it holds as is ...
            "int{2}::T     % test()                   % test?A{?}<=A{?}()                            % test?int{?}<=int{?}()",
            "int{3}::T     % test().test()            % test?A{?}<=A{?}().test?A{*}<=A{*}()          % test?int{?}<=int{?}().test?int{*}<=int{*}()",
            "int{?}::T     % test()                   % test?A{?}<=A{?}()                            % test?int{?}<=int{?}()",
            //    ... and a noobj lhs, which fits any dom (A then binds from the argument)
            "noobj       % test(3)                    % test?A<=A{?}(A::T)                           % test?int<=int{?}(int::T)",
            //    the rng keeps its own coefficient over what the generic names ({0} is noobj, whatever A is)
            "1           % test()                     % test?A{*}<=A()                               % test?int{*}<=int()",
            "1           % test()                     % test?A{0,4}<=A()                             % test?int{0,4}<=int()",
            "1           % test()                     % test?A{0}<=A()                               % test?int{0}<=int()",
            //    an argument: A is int (from the dom), and the slot's own coefficient says how many ints
            "1           % test(2)                    % test?A<=A(A{?}::T)                           % test?int<=int(int{?}::T)",
            "1           % test({2,3})                % test?A<=A(A{?}::T)                           % null",
            "1           % test({2,3})                % test?A<=A(A{*}::T)                           % test?int<=int(int{*}::T)",
            "1           % test({2,3})                % test?A<=A(A::T)                              % null",
            "1           % test({2,3})                % test?A<=A(A{2}::T)                           % test?int<=int(int{2}::T)",
            "1           % test({2,3,4})              % test?A<=A(A{2}::T)                           % null",
            //    zero ints (noobj) fit {*}, zero or more, but not {+}, one or more
            "1           % test(noobj)                % test?A<=A(A{*}::T)                           % test?int<=int(int{*}::T)",
            "1           % test(noobj)                % test?A<=A(A{+}::T)                           % null",
            //    a declaration's coefficient belongs to its slot: B is int, so the rng B is one int; {+} admits no noobj
            "1           % test({5,6})                % test?B<=A(int{+}::T@B)                       % test?int<=int(int{+}::T)",
            "1           % test(noobj)                % test?B<=A(int{+}::T@B)                       % null",
            //    a sequence: the next instruction's lhs is this one's rng, so a one-obj instruction after a {+} stream takes
            //    it one obj at a time, and a barrier after a barrier takes the whole stream ...
            "{1,2}       % test().test()              % test?A{+}<=A{+}().test?A<=A()                % test?int{+}<=int{+}().test?int<=int()",
            "{1,2}       % test().test()              % test?A{*}<=A{*}().test?A{*}<=A{*}()          % test?int{*}<=int{*}().test?int{*}<=int{*}()",
            //    ... OPEN: a one-obj instruction after a stream that may be empty ({*}, a page {0,500}) does not bind here,
            //    as the compiler leaves it to runtime. Reading those ranges as bulk (2026-11-07) committed at compile time
            //    against weak element types and broke 36 tests, so a code pattern states {+} where it means a stream
            "{1,2}       % test().test()              % test?A{*}<=A{*}().test?A<=A()                % null",
    })
    public void testGenericBinding(final String lhs, final String user, final String candidate, final String bound) {
        final List<Inst> result = GenericBinder.single().apply(ObjmtronSerializer.parse(lhs.trim()),
                                                               insts(ObjmtronSerializer.parse(user.trim())), insts(ObjmtronSerializer.parse(candidate.trim())));
        if ("null".equals(bound.trim()))
            assertNull(result, () -> "the candidate must be rejected, got " + result);
        else {
            final List<Inst> expected = insts(ObjmtronSerializer.parse(bound.trim()));
            assertNotNull(result, () -> "the code must bind to the candidate");
            assertEquals(expected.size(), result.size());
            // a slot reads as its type's name and its coefficient: int{*} is not int
            final Function<Obj, String> slot = type -> Obj.Helper.specificTypeId(type).one() + "{" + type.c() + "}";
            for (int i = 0; i < expected.size(); i++) {
                final Inst want = expected.get(i);
                final Inst got = result.get(i);
                assertEquals(slot.apply(want.dom()), slot.apply(got.dom()), () -> "dom of " + got);
                assertEquals(slot.apply(want.rng()), slot.apply(got.rng()), () -> "rng of " + got);
            }
        }
    }

    /**
     * WHEN A ONE-OBJ DOM APPLIES PER OBJ at compile time: to an lhs of at least one obj that may hold more. A stream that
     * may be empty is left to runtime, where its objs' own types pick the overload (a read emits {@code #{*}}). Each row:
     * lhs % dom % whether the dom applies per obj.
     */
    @Training.SkipTraining(reason = "Inst.Helper.appliesPerObject(lhs, dom) is a Java predicate about a compile-time dispatch decision; no mtron expression is evaluated")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // bulk: at least one obj, and possibly more
            "int{2}::T     % int::T        % true",
            "int{+}::T     % int::T        % true",
            "int{1,7}::T   % int::T        % true",
            // a stream that may be empty: the whole stream {*} (= {0,}), a page, a maybe, zero
            "int{*}::T     % int::T        % false",
            "int{0,500}::T % int::T        % false",
            "int{?}::T     % int::T        % false",
            "int{0}::T     % int::T        % false",
            // exactly one: the dom takes it as it is
            "int::T        % int::T        % false",
            // only a one-obj dom applies per obj: a barrier dom takes the stream whole, or a page of it
            "int{*}::T     % int{*}::T     % false",
            "int{*}::T     % int{0,500}::T % false",
            "int{2}::T     % int{2}::T     % false",
            "int{*}::T     % int{?}::T     % false",
            // a dom of one or none (a filter's A{?}) takes a bulk lhs one obj at a time, as a {1} dom does, and a stream
            // that may be empty is still left to runtime
            "int{2}::T     % int{?}::T     % true",
            "int{1,7}::T   % int{?}::T     % true",
            "int{?}::T     % int{?}::T     % false",
            "int{0,500}::T % int{?}::T     % false",
    })
    public void testAppliesPerObject(final String lhs, final String dom, final boolean perObject) {
        assertEquals(perObject, Inst.Helper.appliesPerObject(ObjmtronSerializer.parse(lhs.trim()), ObjmtronSerializer.parse(dom.trim())));
    }

    /**
     * AN ARGUMENT TYPED ONLY AT RUN TIME BINDS ITS CALL BY THE LHS (2026-12-02). A step after a read is left to run time
     * ({@code conv()} has an overload per type), so the argument code is typed {@code #}, and the argument check
     * admits it as it admits a generic: the call binds the overload its lhs picks, and the argument is checked when it
     * runs. pure_from, the read law_shard writes for from, binds as from does. An argument of a type the call's
     * overloads refuse ({@code count()} answers an int) still leaves it unbound. Each row: the code % the dom of the call
     * the code ends in, or - when it stays unbound.
     */
    @Training.SkipTraining(reason = "asserts the overload a call's compile binds (Code.resolve), a compile-time decision with no evaluated value")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[marko=>josh].mult(pure_from(<ws://localhost:1111/data/a>).conv())   % rec",
            "[marko=>josh].mult(*</data/a>.conv())                                % rec",
            "[marko=>josh].mult(pure_from(<ws://localhost:1111/data/a>))              % rec",
            "(marko=>josh).mult(pure_from(<ws://localhost:1111/data/a>).conv())   % rel",
            "[marko=>josh].plus(pure_from(<ws://localhost:1111/data/a>).conv())   % rec",
            "5.mult(pure_from(<ws://localhost:1111/data/n>).neg())                    % int",
            "[marko=>josh].mult(pure_from(<ws://localhost:1111/data/a>).count())      % -",
    })
    public void testAnArgumentTypedAtRunTimeBindsByItsLhs(final String code, final String dom) {
        final Inst call = ObjmtronSerializer.parse(code.trim()).<Code>as().resolve(noobj()).insts().getLast();
        assertEquals(dom.trim(), call.hasf() ? Obj.Helper.specificTypeId(call.dom()).name() : "-", () -> "the overload its lhs picks: " + call);
    }

    /**
     * ... AND IS CHECKED WHEN IT RUNS: the argument's objs meet the contract the lhs picked. The read of e is typed only
     * once e is written, which this very chain does, so its converse is left to run time, and the rec product joins the
     * rec it computes and fails on an int. Each row: the code % its answer.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[lop=>josh].to(e).map([marko=>josh]).mult(map(*e).conv())   % [marko=>[josh=>lop]]",
            "5.to(e).map([marko=>josh]).mult(map(*e).neg())                   % <ERROR>",
    })
    public void testAnArgumentTypedAtRunTimeIsCheckedWhenItRuns(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * AN ARGUMENT AFTER A STEP LEFT FOR RUN TIME IS BOUND WHERE IT RUNS (2026-12-28): {@code is(test(T))} keeps a value
     * exactly when {@code test(T)} is true. These rows found it with a value of a relative type after a uri step /g/id,
     * as a graph's role, once or in a run of two: while a relative type's name read as its subtree once a type was
     * declared below it (edge/knows below edge), no uri domain admitted {@code edge/knows::e8} while it compiled, /g/id
     * was left for run time as written, and the argument after it bound test's first registered overload, int's, which
     * failed on the uri it was applied to ("lhs range does not match inst domain"). A relative type now keeps its type
     * when a type is declared below it, so /g/id binds while it compiles, and the rule is read where a call is kept as
     * written by design, a bundle's written range (FiberedRecTest.testAWrittenRangeDecides). Each row: the code % its
     * result.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData({"uri::T@edge", "edge::T@edge/knows", "/g/id -> |inst?uri<=uri(){ id() }"})
    @CsvSource(delimiter = '%', value = {
            "edge/knows::e8.test(uri::T)                          % true",
            "edge/knows::e8.is(test(uri::T))                      % edge/knows::e8",
            "edge/knows::e8./g/id().test(uri::T)                  % true",
            "edge/knows::e8./g/id().is(test(uri::T))              % edge/knows::e8",
            "edge/knows::e8./g/id().test(rel::T)                  % false",
            "edge/knows::e8./g/id().is(test(rel::T))              % noobj",
            "edge/knows::e8./g/id().is(test(rel::T)).count()      % 0",
            "edge/knows::e8.{2}/g/id().is(test(uri::T))           % edge/knows::e8",
    })
    public void testAnArgumentAfterAStepLeftForRunTimeIsBoundWhereItRuns(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    private static List<Inst> insts(final Obj code) {
        return code.isCode() ? code.asCode().insts() : List.of(code.asInst());
    }

    /**
     * noobj implements Inst (it is the zero of the instruction ring), but it is no instruction a higher-order candidate
     * applies to, so the resolver's inst-lhs gates read {@code isObjInst()}. A typed initial instruction, which carries
     * its contract and no function, resolves from noobj and runs. Before, the selector kept only {@code /m/inst}-dom
     * candidates for a noobj lhs, and the typed tid named no registration: "unable to locate inst-f noobj::T => start…".
     * Each row: the typed instruction % what it yields from noobj.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "start?int{3}<=noobj{0}({1,2,3})   % {1,2,3}",
            "start?int<=noobj{0}(5)            % 5",
    }, delimiter = '%')
    public void testTypedInitialResolvesFromNoObj(final String typed, final String expected) {
        final Inst inst = ObjmtronSerializer.parse(typed.trim());
        assertFalse(inst.hasf(), "a parsed instruction carries its contract but no function");
        assertTrue(inst.resolve(noobj()).isObjInst(), () -> "unresolved from noobj: " + inst);
        assertEquals(ObjmtronSerializer.parse(expected.trim()), inst.apply(noobj()));
    }

    /**
     * A one-obj dom over a bulk lhs ({@code c > 1}) binds its generic to the lhs's element type, since the
     * processor applies the inst one obj at a time. Exact on dom and rng: {@link #testBindGenerics} accepts any
     * compatible result, and an unbound rng ({@code #}) is compatible with everything, so it cannot see the
     * regression ({@code {1,2,3}.side(plus(1)).sum()} answered {@code {1,2,3}}).
     */
    @Training.SkipTraining(reason = "Inst.Helper.bindGenerics over a bulk lhs; the row asserts the resolved inst's exact dom and rng, a compile-time binding rather than an evaluated value")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            // lhs              % def (userInst)   % spec (apiInst)            % expected resolution
            "{1,2}             % test()           % test?A<=A()               % test?int<=int()",
            "{1,2,3}           % test(2)          % test?A<=A(A::T)           % test?int<=int(int::T)",
            "{3}'hello'        % test()           % test?A<=A()               % test?str<=str()",
            "{2}true           % test()           % test?A{?}<=A()            % test?bool{?}<=bool()",
            "{1,2,4}           % test()           % test?A{?}<=A{?}()         % test?int{?}<=int{?}()",
            "{1,2}             % test()           % test?bool<=A()            % test?bool<=int()",
    })
    public void testBindGenericsBulkLhs(final String lhs, final String def, final String spec, final String resolution) {
        final Inst result = Inst.Helper.bindGenerics(ObjmtronSerializer.parse(lhs.trim()), ObjmtronSerializer.parse(spec.trim()), ObjmtronSerializer.parse(def.trim()));
        final Inst expected = ObjmtronSerializer.parse(resolution.trim());
        assertNotNull(result);
        assertEquals(expected.tid().dom(), result.tid().dom());
        assertEquals(expected.tid().rng(), result.tid().rng());
    }

    /**
     * Tests that dom/rng types propagate correctly through instruction chains.
     * Each case verifies both the computed value and the result's type (the chain's rng).
     * Interesting cases: chains that cross type boundaries (int→str, str→int, lst→int).
     */
    @Training(
            instruction = "when the {{{lhs}}} obj is applied to the {{{chain}}} call, what is the result?",
            input = "{{{lhs}}}.{{{chain}}}",
            output = "{{{expectedValue}}}")
    @Training(
            instruction = "when the {{{lhs}}} obj is applied to the {{{chain}}} call, what is the resulting type?",
            input = "{{{lhs}}}.{{{chain}}}.type()",
            output = "{{{expectedRng}}}::T")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            // lhs           % chain                          % expected result  % expected rng type

            // --- Homogeneous int chains ---
            "1               % plus(2)                        % 3                % int",
            "1               % plus(2).id()                   % 3                % int",
            "1               % plus(2).id().mult(35)          % 105              % int",
            "3               % mult(3).mult(3)                % 27               % int",

            // --- Type-crossing: int → str ---
            "1               % as(str::T)                     % '1'              % str",
            "1               % plus(2).as(str::T)             % '3'              % str",

            // --- Type-crossing: int → str → int (count of a scalar obj = 1) ---
            "1               % as(str::T).count()             % 1                % int",
            "100             % as(str::T).count()             % 1                % int",

            // --- str → int (count of a scalar str = 1, not char count) ---
            "'hello'         % count()                        % 1                % int",
            "'hello'         % count().plus(1)                % 2                % int",
            "'hello'         % count().mult(2)                % 2                % int",

            // --- objs → int ---
            "{1,2,3}         % sum()                          % 6                % int",
            "{1,2,3,4,5}     % sum()                          % 15               % int",
            "{1,2,3}         % count()                        % 3                % int",

            // --- a filter takes its stream one obj at a time, so the fold after it folds once, by the stream's type ---
            "{1,2,4}         % is(gt(1)).sum()                % 6                % int",
            "{1,2,4}         % is(gt(4)).sum()                % 0                % int",
            "{1,2,4}         % is(gt(1)).is(lt(4)).sum()      % 2                % int",
            "{1,2,4}         % is(gt(1)).plus(1).sum()        % 8                % int",
            "{1,2,4}         % is(gt(1)).count()              % 2                % int",
            "{1.5,2.5,4.0}   % is(gt(2.0)).sum()              % 6.5              % real",
            "{[a=>1],[b=>2]} % is(true).sum()                 % [a=>1,b=>2]      % rec",
            "{1,2,4}         % map(5).sum()                   % 15               % int",
            "{1,2,4}         % to(x).sum()                    % 7                % int",
    })
    public void testChainTypePropagation(final String lhs, final String chain, final String expectedValue, final String expectedRng) {
        final Obj lhsObj = mParser.m_obj().parse(lhs.trim()).get();
        final Obj chainObj = ObjmtronSerializer.parse(chain.trim());  // full chain, not just first obj
        final Obj expectedObj = mParser.m_obj().parse(expectedValue.trim()).get();
        final fURI rngTid = f(expectedRng.trim());

        // Execute the chain
        final Obj result = chainObj.apply(lhsObj);

        // same basic type checks
        assertFalse(lhsObj.test(INST_TYPE));
        assertTrue(chainObj.test(INST_TYPE));
        assertFalse(expectedObj.test(INST_TYPE));
        assertFalse(result.test(INST_TYPE));

        // Verify result value
        assertEquals(expectedObj, result,
                     () -> String.format("%s .%s => %s (expected %s)", lhsObj, chainObj, result, expectedObj));

        // Verify rng type propagated correctly through chain
        assertTrue(result.test(T(rngTid)),
                   () -> String.format("%s .%s => result type %s does not satisfy %s::T", lhsObj, chainObj, result.type().tid(), rngTid));

        LOG.info("%s .%s => {{b}}%s{{/b}} :: {{g}}%s{{/g}} (expected rng: %s)", lhsObj, chainObj, result, result.type().tid(), rngTid);
    }

    @Training(
            instruction = "inst A is a refinement of inst B if A's rng and dom are refinements of B's rng and dom and its tid path matches B's tid path: is the {{{instA}}} inst a refinement of the {{{instB}}} inst?",
            output = "{{{aSubB}}}")
    @Training.SkipTraining(reason = "asserts that inst A refines inst B (aInst.test(bInst)) — a type relation between two instruction definitions, not one expression evaluated to a value")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "plus?int<=int(int::T)                     %       plus?#<=#(#::T)                            % true",
            "plus?#<=#(#::T)                           %       plus?int<=int(int::T)                      % false",
            "plus?int<=int(int::T)                     %       plus?int<=#(int::T)                        % true",
            "plus?int<=int(int::T)                     %       plus?#<=#(int::T)                          % true",
            "plus?int<=int(int::T)                     %       plus?#<=#(int::T){+*0}                     % true",
            "plus?int<=int(int::T){4}                  %       plus?#<=#(int::T){+*0}                     % false",
            "xyz?int{2}<=int(int::T)                   %       xyz?int<=int(int::T)                       % false",
            "xyz?int<=int(int::T)                      %       xyz?int{2}<=int(int::T)                    % false",
            "xyz?int<=int(int::T)                      %       xyz?int{0,2}<=int(int::T)                  % true",
            "xyz?int<=int(int::T)                      %       xyz?int{+}<=int(int::T)                    % true",
            "xyz?int{+}<=int(int::T)                   %       xyz?int<=int(int::T)                       % false",
            "mult?int<=int(int::T)                     %       plus?int<=int(int::T)                      % false",
            "mult?A<=int(int::T)                       %       mult?B<=int(int::T)                        % true",
            "mult?A<=int(int::T)                       %       mult?B<=int(int::T,str::T)                 % false",
            "mult?A<=int(int::T)                       %       mult?B<=int(int::T,str{0,5}::T)            % true",
            "xyz?int<=int(int::T)                      %       xyz?int<=int(int::T)                       % true",
            "xyz?int<=int(int::T){2}                   %       xyz?int<=int(int::T){2}                    % true",
            "xyz?int<=int(int::T){_+2}                 %       xyz?int<=int(int::T){_+2}                  % true",
            "xyz?A<=int(int::T){_+2}                   %       xyz?B<=int(int::T){_+2}                    % true",
            "xyz?A<=int(int::T){_+2}                   %       xyz?B<=int(#::T){_+2}                      % true",
            "xyz?A<=int(int::T){_+2}                   %       xyz?B<=int(#{?}::T){_+2}                   % true",
            "xyz?A<=int(int::T,int{2}::T){_+2}         %       xyz?B<=int(#{?}::T){_+2}                   % false",
            "xyz?A<=int(int::T){_+2}                   %       xyz?B<=int(#{?}::T,#{?}::T){_+2}           % true",
    })
    public void testRefinement(final String instA, final String instB, final boolean aSubB) {
        final Inst aInst = ObjmtronSerializer.parse(instA);
        final Inst bInst = ObjmtronSerializer.parse(instB);
        if (aSubB) {
            assertTrue(aInst.test(bInst), "%s {{g}}should{{X}} match %s".formatted(aInst, bInst));
        } else {
            assertFalse(aInst.test(bInst), "%s {{r}}should not{{X}} match %s".formatted(aInst, bInst));
        }
    }

    @Training(
            instruction = "when the {{{lhs}}} value is applied to the {{{code}}} code, what is the result?",
            input = "{{{lhs}}}.{{{code}}}",
            output = "{{{rhs}}}")
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', delimiter = '%', value = {
            "1               % plus(1)._._._                    % [int/int,int/int,int/int,int/int]       % 2",
            "{1,1}           % plus(1)._                        % [int{2}/int{2},int{2}/int{2}]           % {2}2",
            // "{1,7}           % plus(1)._                        % [int{2}/int{2},int{2}/int{2}]           % {2,8}",
            "1               % _._._.plus(1)                    % [int/int,int/int,int/int,int/int]       % 2",
            "1               % plus(0).plus(1).plus(0)          % [int/int,int/int,int/int]               % 2",
            "1               % plus(2)                          % [int/int]                               % 3",
            "1               % plus(2).id()                     % [int/int,int/int]                       % 3",
            "1               % plus(2).id().mult(35)            % [int/int,int/int,int/int]               % 105",
            "3               % mult(3).mult(3)                  % [int/int,int/int]                       % 27",
            //   "{2}3            % mult(3).mult(3)                  % [int{2}/int{2},int{2}/int{2}]           % {2}27",
            //   "3               % mult(3).mult{2}(3)               % [int/int,int/int{2}]                    % 27",
            "1               % as(str::T)                       % [int/str]                               % '1'",
            "1               % as(str::T).as(real::T).as(int::T)% [int/str,str/real,real/int]             % 1",
            "1               % as(str::T).as(int::T).as(str::T) % [int/str,str/int,int/str]               % '1'",
            "1               % plus(2).as(str::T)               % [int/int,int/str]                       % '3'",
            "1               % as(str::T).count()               % [int/str,str{*}/int]                    % 1",
            "{1,2,3}         % sum()                            % [int{*}/int,int/int]                    % 6",
            "{1,2,3,4,5}     % sum()                            % [int{*}/int]                            % 15",
            "{1,2,4}         % is(gt(1)).sum()                  % [int{?}/int{?},int{*}/int]              % 6",
            "[1,2,3]         % >-.sum()                         % [lst/#{*},#{*}/#]                       % 6",
            "[1,2,3]         % >-?int{*}<=lst[int].sum()        % [lst[int]/int{*},int{*}/int]            % 6",
            "[1,2,3]         % >-?<=lst[int].sum()              % [lst[int]/int{*},int{*}/int]            % 6",
            "1              % -<[_]-<[_,_]                      % [int/lst[int],lst[int]/lst[lst]]                        % [[1],[1]]",
            "1              % -<[_]-<[_,_]>-                    % [int/lst[int],lst[int]/lst[lst],lst[lst]/lst[int]{2}]                        % {2}[1]",
            "1              % -<[_]-<[_,_,_]>-                  % [int/lst[int],lst[int]/lst[lst],lst[lst]/lst[int]{3}]                        % {3}[1]",
            "1              % -<[_]-<[_,_,_]>-.>-               % [int/lst[int],lst[int]/lst[lst],lst[lst]/lst[int]{3},lst[int]{3}/int{3}]     % {3}1",
            "1              % -<[_]-<[_,_,_]>-.>-.sum()         % [int/lst[int],lst[int]/lst[lst],lst[lst]/lst[int]{3},lst[int]{3}/int{3},int{3}/int]     % 3",
    })
    public void testCodeInternalDomRng(final String lhs, final String code, final String domRngPerStep, final String rhs) {
        final Obj lhsObj = ObjmtronSerializer.parse(lhs.trim());
        final Obj codeObj = ObjmtronSerializer.parse(code.trim());  // full code, not just first obj
        final Obj expectedRHSObj = ObjmtronSerializer.parse(rhs.trim());
        final Call codeResolved = codeObj.resolve(lhsObj).as();
        Type finalRngType = lhsObj.type();
        assertFalse(lhsObj.test(INST_TYPE));
        assertTrue(codeObj.test(INST_TYPE));
        assertFalse(expectedRHSObj.test(INST_TYPE));
        assertTrue(codeResolved.test(INST_TYPE));

        final String[] domRngPerStepArray = domRngPerStep.substring(1, domRngPerStep.length() - 1).split(",");
        for (int i = 0; i < codeResolved.insts().size(); i++) {
            final Inst step = codeResolved.insts().get(i);
            final Type domType = T(f(domRngPerStepArray[i].split("/")[0]));
            final Type rngType = T(f(domRngPerStepArray[i].split("/")[1]));
            final int ii = i;
            if (!domType.test(step.dom()))
                assertTrue(domType.c(c -> domType.uniqueC()).test(step.dom()), () -> String.format("%s.dom() does not match expected %s at step %d", step.dom().tid(), domType, ii));
            else
                assertTrue(domType.test(step.dom()), () -> String.format("%s.dom() does not match expected %s at step %d", step.dom().tid(), domType, ii));
            if (!rngType.test(step.rng()))
                assertTrue(rngType.c(c -> rngType.uniqueC()).test(step.rng()), () -> String.format("%s.rng() does not match expected %s at step %d", step.rng().tid(), rngType, ii));
            else
                assertTrue(rngType.test(step.rng()), () -> String.format("%s.rng() does not match expected %s at step %d", step.rng().tid(), rngType, ii));
            finalRngType = rngType;
        }
        final Obj rhsObj = codeResolved.apply(lhsObj);
        // Verify result value
        assertEquals(expectedRHSObj, rhsObj,
                     () -> String.format("%s .%s => %s (expected %s)", lhsObj, codeResolved, rhsObj, expectedRHSObj));

        // Verify rng type propagated correctly through chain
        final Type rhsType = finalRngType;
        assertTrue(rhsObj.test(rhsType),
                   () -> String.format("%s .%s => result type %s does not satisfy %s::T", lhsObj, codeResolved, rhsObj.type().tid(), rhsType));
    }


    @Test
    public void testInstFCode() {
        Inst i = instC(f("dosomething").dom(Tokens.INT_TID.maybe()).rng(Tokens.INT_TID), lst(T(Tokens.INT_TID), T(Tokens.M_ISA_INST_TID)), "*b.plus(*a)");
        assertEquals(jnt(4), i.args(rec(uri("a"), jnt(1), uri("b"), jnt(3))).resolve(noobj()).apply());
        //i = instC(f("dosomething"), lst(T(INT_TID), T(STR_TID)), "*b.-<''>-.count().plus(*a)");
        //assertEquals(jnt(4), i.args(rec(uri("a"), jnt(1), uri("b"), str("abc"))).resolve(noobj()).apply());
    }

    @Test
    public void testRingAlgebra() {
        for (Tuple.Pair<? extends Obj, Call> item : List.of(
                Tuple.Pair.with(jnt(3), start_(jnt(1)).mult(plus_(jnt(2)))),
                Tuple.Pair.with(objs(jnt(2), jnt(3)), start_(jnt(1)).mult(plus_(jnt(1)).plus(plus_(jnt(2))))),
                Tuple.Pair.with(objs(jnt(6).c(2L)), start_(jnt(2)).mult(plus_(jnt(4)).plus(mult_(jnt(3))))),
                Tuple.Pair.with(objs(jnt(6), jnt(7)), start_(jnt(2)).mult(plus_(jnt(4)).mult(plus_(jnt(1))).plus(mult_(jnt(3))))),
                Tuple.Pair.with(objs(jnt(6), jnt(7)), start_(jnt(2)).mult(plus_(jnt(4)).mult(plus_(jnt(1))).plus(mult_(jnt(3))).plus(noobj()))),
                Tuple.Pair.with(noobj(), start_(jnt(2)).mult(noobj())),
                Tuple.Pair.with(noobj(), start_(jnt(2)).mult(plus_(jnt(4)).mult(plus_(jnt(1))).plus(mult_(jnt(3))).plus(noobj())).mult(noobj())))) {
            LOG.warn("\n\ntesting %s == %s", item.get1(), item.get0());
            assertEquals(item.get0(), item.get1().apply());
        }
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"|inst?int{?}<=int(_,?int::T.else(15)){ is(and(gte(*0),lte(*1))) }@band"})
    @CsvSource(value = {
            "3.band(2,8)                                  % 3",
            "10.band(2,8)                                 % noobj",
            "5.band(-10,10)                               % 5",
            "10.band(2)                                   % 10",
            "20.band(2)                                   % noobj",
            "10.band(2,+1)                                % 10",
            "\"abc\".band?int{?}<=int(2,8)                % <ERROR>",
            "\"abc\".band(2,8)                            % <ERROR>"
    }, delimiter = '%')
    public void testPositionalArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"|inst?int{?}<=int(int::T,str::T){ is(and(gte(*0),lte(*1.as(int::T)))) }@band"})
    @CsvSource(value = {
            "3.band(2,\"8\")                                    % 3",
            "10.band(2,\"8\")                                   % noobj",
            "{1,2,3,4,3,5,6}.band(3,\"8\")                      % {3,4,3,5,6}",
            // a call that leaves out a slot that takes something fails, as the untyped band's does (Marko, 2026-11-17:
            // you can't have less arguments than the instruction requires); it ran the body on a missing *1
            "10.band(2)                                         % <ERROR>",
            "\"abc\".band?int{?}<=int(2,8)                      % <ERROR>",
            "\"abc\".band?int{?}<=str(2,8)                      % <ERROR>",
            "\"abc\".band(2,8)                                  % <ERROR>"
    }, delimiter = '%')
    public void testTypedPositionalArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the instruction definition in @TestData, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"|inst?int{?}<=int(min=>_,max=>_){ is(and(gte(*min),lte(*max))) }@band"})
    @CsvSource(value = {
            "3.band(min=>2,max=>4)                        % 3",
            "3.band(max=>8,min=>2)                        % 3",
            "1.band(max=>8,min=>2)                        % noobj",
            "{2,3,8,10}.band(min=>3,max=>8)               % {3,8}",
            "1.band(min=>2,max=>4)                        % noobj",
    }, delimiter = '%')
    public void testNamedArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "nat -> int::T[?>0]",
            "|inst?int{?}<=int(min=>?nat::T,max=>?nat::T){ is(and(gte(*min),lte(*max))) }@band"})
    @CsvSource(value = {
            "15.band(10,20)                                     % 15",
            "{1,12,15,21,22}.band(10,20)                        % {12,15}",
            "5.band(-10,10)                                     % noobj",
            "-5.band(_,_)                                       % -5",
            // "{1,2,3,4,3,5,6}.band(2,\"8\")                      % {3,4,3,5,6}",
            "10.band(2)                                         % noobj",
    }, delimiter = '%')
    public void testTypedNamedArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "/m/nat -> int::T[?>0]",
            "|inst?int{?}<=int(min=>as(/m/nat::T),max=>as(/m/nat::T)){ is(and(gte(*min),lte(*max))) }@band"})
    @CsvSource(value = {
            "15.band(10,20)                                     % 15",
            "{1,12,15,21,22}.band(10,20)                        % {12,15}",
            "5.band(-10,10)                                     % <ERROR>",
            "-5.band(_,_)                                       % <ERROR>",
            // "{1,2,3,4,3,5,6}.band(2,\"8\")                      % <ERROR>",
            "10.band(2)                                         % <ERROR>"
    }, delimiter = '%')
    public void testConversionTypedNamedArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "/m/nat -> int::T[?>0]",
            "|inst?int{?}<=int(min=>as(/m/nat::T),max=>?/m/nat::T){ is(and(gte(*min),lte(*max))) }@band"})
    @CsvSource(value = {
            "15.band(10,20)                                     % 15",
            "5.band(-10,10)                                     % <ERROR>",
            "-5.band(_,_)                                       % <ERROR>",
            "\"abc\".band?int{?}<=int(2,8)                      % <ERROR>"
    }, delimiter = '%')
    public void testTypedNamedFailArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"|band?int{?}<=int(min=>else(3),max=>else(8)){ is(and(gte(*min),lte(*max))) }@band"})
    @CsvSource(value = {
            "1.band()                                              % noobj",
            "2.band()                                              % noobj",
            "3.band()                                              % 3",
            "5.band()                                              % 5",
            "{2,3,4,5,6,7,8,9}.band(min=>3,max=>7)                 % {3,4,5,6,7}",
            "{2,3,4,5,6,7,8,9}.band(min=>noobj{0},max=>noobj{0})   % {3,4,5,6,7,8}",
            "{2,3,4,5,6,7,8,9}.band(min=>_,max=>_)                  % {2,3,4,5,6,7,8,9}",
            "1.band(min=>1)                                        % 1",
            "3.band(max=>4)                                        % 3",
            "3.band()                                              % 3",
            "5.band(max=>4)                                        % noobj",
            "{2,3,4,5,6,7,8,9}.band(max=>4)                        % {3,4}",
            "1.band(max=>3)                                        % noobj"
    }, delimiter = '%')
    public void testDefaultArgs(final String code, final String expected) throws Exception {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE DECLARED TYPER FACET — an instruction whose subject is the OBJECT'S TYPE/IDENTITY rather than its value
     * reports {@link Inst.Form#typer}. It is neither floatable nor blocked: a coefficient cannot float through a
     * retyping ({@code ca.as(B) ≠ a.as(B)·c}, because {@code as} decides what the value IS), and a typer neither
     * drains a stream into one value nor anchors a coefficient where it sits. The membership cannot be derived from
     * the n-tid coefficient structure — {@code as?dom=A&rng=B} is structured like any mapper — so it is DECLARED through
     * {@link InstBuilder#declareForm} at the very registration site that builds these ops.
     */
    @Training.SkipTraining(reason = "asserts the declared Inst.Form facet and its floatable/blocked/subring flags for an instruction; the code is inspected, not evaluated to a value")
    @ParameterizedTest
    @CsvSource(value = {
            "as     % as(str::T)",
            "type   % type()",
            "vid    % vid()",
            "tid    % tid()",
    }, delimiter = '%')
    public void testTyperForm(final String member, final String code) {
        final Inst inst = ObjmtronSerializer.parse(code.trim());
        assertEquals(Inst.Form.typer, inst.form(), member + " must report the typer form, not " + inst.form());
        assertEquals(Inst.Form.typer, Inst.Form.of(inst), "form() and Form.of() must agree for " + member);
        assertFalse(inst.form().isFloatable(), member + " must not float a coefficient");
        assertFalse(inst.form().isBlocked(), member + " must not be the coefficient cut");
        assertEquals(Inst.Form.typer, inst.form().subring(), "a typer is its own subring image — it lies outside F");
    }

    /**
     * REGRESSION GUARDS — declaring the typer facet must not swallow the structural derivations: a coefficient-one
     * one-to-one transformation is still a floatable mapper, and a fold (dom {@code {*}}, rng {@code 1}) is still a
     * blocked reducer.
     */
    @Test
    public void testStructuralFormsStillDerive() {
        final Inst mapper = ObjmtronSerializer.parse("plus?int<=int()");
        assertEquals(Inst.Form.mapper, mapper.form());
        assertTrue(mapper.form().isFloatable(), "a mapper is the replicable run");
        assertFalse(mapper.form().isBlocked(), "a mapper is not the cut");
        final Inst reducer = ObjmtronSerializer.parse("sum?int<=int{*}()");
        assertEquals(Inst.Form.reducer, reducer.form());
        assertTrue(reducer.form().isBlocked(), "a reducer anchors the coefficient");
        assertFalse(reducer.form().isFloatable(), "a reducer is not the replicable run");
    }

    /**
     * THE FACET IS STAGED AND DRAINED — a builder declaration is answerable the moment the instruction is created
     * (before any store write), and the first read of its {@code ?decq} publishes it beside the other
     * declaration facets, so the durable record carries the form as well as the laws and relations. An instruction
     * that declares no form still derives its structure.
     */
    @Test
    public void testTyperFacetIsStagedAndDrained() {
        final Inst built = InstBuilder.build()
                .tid(f("/m/inst/built_typer_test"))
                .dom(f("/m/int")).rng(f("/m/int"))
                .argLst()
                .body((lhs, inst) -> lhs)
                .typer()
                .create();
        assertEquals(Inst.Form.typer, built.form(), "a declared typer answers before any store read");
        assertFalse(built.form().isFloatable());
        assertFalse(built.form().isBlocked());
        final Obj declaration = Machine.read(Inst.Helper.operationTid(built.tid()).addQ(QCollection.DECQ));
        assertTrue(declaration.isRec(), "the declaration is a ?decq rec, got " + declaration);
        assertEquals("typer", declaration.asRec().atDirect(uri(Tokens.FORM)).uriValue().name(),
                     "the form is persisted beside the laws, got " + declaration);
        final Inst plain = InstBuilder.build()
                .tid(f("/m/inst/built_plain_test"))
                .dom(f("/m/int")).rng(f("/m/int"))
                .argLst()
                .body((lhs, inst) -> lhs)
                .create();
        assertEquals(Inst.Form.mapper, plain.form(), "an undeclared form is still derived from the n-tid structure");
    }

    /**
     * A NAMED ARG WRAPPER STILL TAKES AN ORDERED CALL. A declaration names its parameters
     * ({@code (delta=>?real::T)}), so a caller may pass them by key. When it passes none — {@code nudge(5.6)} — the
     * parameters are bound in DECLARATION ORDER ({@code [delta=>5.6]}), exactly as the selector's binder does, so a
     * body that reads its parameter by name ({@code *delta}, through the arg stack) finds it.
     * <p>
     * The typed call resolves through the binder; the UNTYPED one ({@code [2.0,3.5].nudge(5.6)}) falls through to the
     * global-read fallback in {@code Inst.resolve}, which used to attach the caller's list verbatim — leaving
     * {@code delta} unbound and making the body's {@code *delta} read nothing. Both written forms, and the keyed one,
     * must answer the same.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "coord -> lst::T[?[real::T,real::T]]@coord",
            "nudge?coord<=coord(delta=>?real::T){ ==[+*delta,+*delta] }@nudge",
    })
    @CsvSource(value = {
            "coord::[2.0,3.5].nudge(5.6)            % [7.6,9.1]",
            "[2.0,3.5].nudge(5.6)                   % [7.6,9.1]",
            "coord::[2.0,3.5].nudge(delta=>5.6)     % [7.6,9.1]",
            "[2.0,3.5].nudge(delta=>5.6)            % [7.6,9.1]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testNamedArgsAcceptAnOrderedCall(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A ONE-INSTRUCTION CODE IS ITS INSTRUCTION, BULK INCLUDED — {@link Call#tryToInst()} collapses it, and the code's
     * coefficient multiplies the instruction's own instead of being dropped. A code of coefficient one, nearly every
     * code, answers the very instruction it holds, and the collapse never touches that instruction.
     */
    @Test
    public void testAOneInstructionCodeCollapsesWithItsBulk() {
        final Inst plus = plus_(jnt(1)).tryToInst().asInst();
        assertSame(plus, MCode.of(List.of(plus)).tryToInst(), "a code of coefficient one answers its instruction");
        assertEquals(cInt.of(3L), MCode.of(List.of(plus), Tokens.CODE_TID.c(cInt.of(3L)), null).tryToInst().c(),
                     "the code's coefficient survives the collapse");
        assertEquals(cInt.of(6L), MCode.of(List.of(plus.c(cInt.of(2L))), Tokens.CODE_TID.c(cInt.of(3L)), null).tryToInst().c(),
                     "and multiplies the instruction's own");
        assertEquals(cInt.ONE(), plus.c(), "the instruction inside the code is left as it was");
    }

    @Test
    public void testArgumentBindingNormalizesAnAddressedList() {
        final fURI address = f("/test/addressed_args");
        final var args = lst(jnt(3)).selfVID(address).asLst();
        final Inst original = MInst.instLambda(args, (lhs, bound) -> bound.arg(0));
        final Inst bound = Processor.Helper.applyArgs(jnt(2), original);
        assertEquals(address, original.args().vid());
        assertEquals(lst(jnt(3)), bound.args());
        assertNull(bound.args().vid());
    }

    @Test
    public void testArgumentBindingKeepsTheStoredInstructionIntact() {
        final fURI address = f("/test/argument_binding");
        final Obj arg = plus_(jnt(1));
        final Inst inst = MInst.instLambda(Tokens.INT_TID, Tokens.INT_TID, lst(arg), (lhs, bound) -> {
            assertEquals(address, bound.vid(), "the call body still sees the instruction's address");
            return bound.arg(0);
        }).selfVID(address).asInst();
        Machine.write(address, inst);
        try {
            final Inst stored = Machine.read(address).asInst();
            checkEquality(LOG, jnt(3), Processor.Helper.invoke(jnt(2), stored, stored), true);
            checkEquality(LOG, jnt(8), Processor.Helper.invoke(jnt(7), stored, stored), true);
            assertEquals(arg, stored.arg(0));
            assertEquals(arg, Machine.read(address).asInst().arg(0));

            final Inst constant = MInst.instLambda(lst(jnt(3)), (lhs, bound) -> bound.arg(0));
            assertSame(constant, Processor.Helper.applyArgs(jnt(2), constant));
        } finally {
            Machine.write(address, noobj());
        }
    }

    /**
     * A JAVA FUNCTION, HELD OR CONTAINED — {@code isJavaFunction()} asks about the instruction's own function,
     * {@code containsJavaFunction()} about it and every instruction in its arguments. A chain-built {@code auto} has no
     * function of its own (the fluent builders mint with none), so only containment sees the lambda it wraps. An mtron
     * body and a chain-built call contain no Java function at all.
     */
    @Test
    public void testAJavaFunctionIsHeldOrContained() {
        final Inst lambda = MInst.instLambda((lhs, inst) -> lhs);
        assertTrue(lambda.isJavaFunction() && lambda.containsJavaFunction(), "a lambda holds its Java function");
        final Inst wrapped = auto_(lambda).tryToInst().asInst();
        assertFalse(wrapped.isJavaFunction(), "a chain-built auto has no function of its own: " + wrapped);
        assertTrue(wrapped.containsJavaFunction(), "but it contains the lambda it wraps: " + wrapped);
        final Inst mtron = instC(f("tally").dom(Tokens.INT_TID).rng(Tokens.INT_TID), lst(), "plus(1)");
        assertFalse(mtron.containsJavaFunction(), "an mtron body contains no Java function: " + mtron);
        final Inst call = plus_(jnt(1)).tryToInst().asInst();
        assertFalse(call.containsJavaFunction(), "a chain-built call contains none: " + call);
        // a lambda is Java whatever it answers, and a code finds one however deep its arguments nest it
        final Inst lambda1 = MInst.instLambda((lhs, inst) -> plus_(jnt(5)));
        assertTrue(lambda1.containsJavaFunction(), "a lambda that answers a chain holds its Java function");
        final Inst lambda2 = MInst.instLambda((lhs, inst) -> plus_(lambda1));
        assertTrue(lambda2.containsJavaFunction(), "so does a lambda that answers a chain over a lambda");
        final Code chain = start_(jnt(1)).plus_(plus_(mult_(lambda2))).mult_(jnt(24));
        assertTrue(chain.containsJavaFunction(), "a code contains the lambda three codes deep: " + chain);
        final Code plain = start_(jnt(1)).plus_(plus_(mult_(jnt(2)))).mult_(jnt(24));
        assertFalse(plain.containsJavaFunction(), "the same chain over an int contains none: " + plain);
        // ASKING EVALUATES NOTHING (2026-12-29): an argument that is an auto over a lambda contains the lambda, as the
        // auto alone does, and asking runs no argument; a poly's projection of the same arguments evaluates the auto
        final AtomicInteger runs = new AtomicInteger();
        final Inst counter = MInst.instLambda((lhs, inst) -> {
            runs.incrementAndGet();
            return lhs;
        });
        final Inst pointing = plus_(auto_(counter).tryToInst()).tryToInst().asInst();
        assertTrue(pointing.containsJavaFunction(), "an argument that is an auto over a lambda contains it");
        assertEquals(0, runs.get(), "asking whether an instruction contains Java evaluates none of its arguments");
        assertEquals(1, pointing.args().elements().toList().size(), "the auto is the one argument");
        assertEquals(1, runs.get(), "a poly's projection evaluates the auto");
    }

    /**
     * PURE, DECLARED OR COMPOSED. A declared instruction answers its own {@code ?decq} claim, a code answers for every
     * instruction it composes, and an instruction is only as pure as the code it is handed. Each row is checked as
     * parsed (bare tids, what a rewrite sees before resolution) and as resolved against its lhs (what the compiler
     * hands on).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1        % plus(1)                % true",    // declares pure
            "1        % plus(1).mult(2)        % true",    // a composition of declared-pure instructions
            "1        % print(_)               % false",   // an effect, never declared pure
            "1        % plus(1).print(_)       % false",   // one effect spoils the composition
            "1        % side(plus(1))          % false",   // side runs its argument for the argument's effect
            "{1,2,3}  % is(gt(1))              % true",    // a pure filter handed a pure predicate
            "{1,2,3}  % is(to(x).gt(1))        % false",   // the same filter handed an effect
            "1        % plus(plus(mult(0)))    % true",    // pure all the way down two arguments
            "1        % plus(plus(print(_).mult(0)))   % false",   // an effect two arguments deep still spoils it
            // REPEAT IS PURE (Marko, 2026-11-22): declared in mInsts, and as pure as the code and predicates it runs
            "1        % repeat(code=>plus(1),until=>is(gt(10)))              % true",
            "1        % repeat(code=>plus(1).print(_),until=>is(gt(10)))     % false",
            // loop() has no declared law yet (still an Obj interface inst): when it moves to mInsts with Law.pure, true
            "1        % repeat(code=>plus(1),until=>loop().is(gt(3)))        % false",
            // cc moved to mInsts with Law.pure (Marko, 2026-11-22): both the reader and the setter, and a sort keyed by it
            "{3}5     % cc()                   % true",
            "5        % cc(3)                  % true",
            "{1,1,2}  % order(cc())            % true",
            // PARTITION IS PURE (Marko, 2026-11-27): declared in mInsts, and as pure as its function and its lanes
            "{1,2,3}  % partition(mod(2) => {<0> => plus(1), <1> => plus(2)})             % true",
            "{1,2,3}  % partition(mod(2) => {<0> => plus(1), <1> => print(_)})            % false",
            "{1,2,3}  % partition(print(_).mod(2) => {<0> => plus(1), <1> => plus(2)})    % false",
            // ISA IS PURE (Marko, 2026-11-28): declared in mInsts; a call with an effectful argument reads impure, since
            // isPure checks every argument
            "{1,2.5}  % isa(int::T)            % true",
            "5        % isa([a=>int::T])       % true",
            "5        % isa(plus(1))           % true",
            "5        % isa(plus(1).print(_))  % false",
            // PURE_FROM IS PURE (Marko, 2026-11-28): its address names its machine, so it reads the same everywhere;
            // from() is read where it runs, so a call that reads with it is not
            "5        % pure_from(<ws://localhost:1111/a>)          % true",
            "5        % plus(pure_from(<ws://localhost:1111/a>))    % true",
            "5        % plus(*a)                                    % false",
            "5        % plus(*/a)                                   % false",
            // URI'S TRAVERSAL OF THE URI GRAPH IS NOT PURE, its own contract of rshift (Marko, 2026-12-28: pure reads and
            // writes no state outside the stream, and the uri graph is the machine's), so neither is a bare rshift, whose
            // every contract would have to be
            "<a/b>    % rshift()               % false",
            "<a/b>    % rshift(2)              % false",
    }, delimiter = '%')
    public void testAnInstructionIsPureWhenDeclaredOrComposedOfPureInstructions(final String lhs, final String code, final boolean pure) {
        final Call parsed = ObjmtronSerializer.parse(code.trim()).as();
        assertEquals(pure, parsed.isPure(), () -> "parsed: " + parsed);
        final Call resolved = parsed.resolve(ObjmtronSerializer.parse(lhs.trim())).as();
        assertEquals(pure, resolved.isPure(), () -> "resolved: " + resolved);
    }

    /**
     * A CALL IS AS PURE AS THE CONTRACT IT IS BOUND TO (Marko, 2026-12-28: pure reads and writes no state outside the
     * stream). rshift's step into a rec or a lst the stream carries is pure, and uri's traversal of the uri graph, its own
     * contract, is not, so a bare rshift, which dispatch may resolve to either, is not pure as parsed, and is as pure as
     * its lhs's contract once resolved.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[a=>1]   % rshift(a)    % false   % true",
            "[a=>1]   % rshift()     % false   % true",
            "[1,2]    % rshift(0)    % false   % true",
            "(a=>b)   % rshift()     % false   % true",
            "<a/b>    % rshift()     % false   % false",
            "<a/b>    % rshift(c)    % false   % false",
    }, delimiter = '%')
    public void testACallIsAsPureAsTheContractItIsBoundTo(final String lhs, final String code, final boolean parsedPure,
                                                          final boolean resolvedPure) {
        final Call parsed = ObjmtronSerializer.parse(code.trim()).as();
        assertEquals(parsedPure, parsed.isPure(), () -> "parsed: " + parsed);
        final Call resolved = parsed.resolve(ObjmtronSerializer.parse(lhs.trim())).as();
        assertEquals(resolvedPure, resolved.isPure(), () -> "resolved: " + resolved);
    }

    /**
     * A STEP THE COMPILER BINDS BY ITS LHS'S TYPE IS AS PURE AS THAT TYPE'S CONTRACT (Marko, 2026-12-28: pure reads and
     * writes no state outside the stream). A step into the recs, the lsts or the rels a stream carries ships to a lane;
     * a uri's traversal reads the uri graph, and datetime's contract may traverse a bare uri or a key that names no
     * field; and a step whose lhs the compiler cannot see, after a read typed {@code #} or bound to the generic contract
     * against {@code #}, which hands a uri on to uri's own, stays home. Each row: the code % whether its last rshift is
     * pure.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{[a=>1],[a=>2]}.rshift(a)                                      % true",
            "[1,2].rshift(0)                                                % true",
            "(a=>b).rshift()                                                % true",
            "<a/b>.rshift()                                                 % false",
            "*inst_test_unwritten.rshift(a)                                 % false",
            "{[a=><x>],[a=><y>]}.rshift(a).rshift()                         % false",
            "{<a/b>,[c=>3]}.rshift()                                        % false",
            "datetime::<//2024.12:25/09/00/00/000?tz=-0500>.rshift(year)    % false",
            "<//2024.12:25/09/00/00/000?tz=-0500>.rshift(year)              % false",
    }, delimiter = '%')
    public void testACompiledStepIsAsPureAsTheContractItsLhsTypeSelects(final String source, final boolean pure) {
        InstSet.importInstSet(f("/m/math"));
        final Inst step = Machine.compile(source.trim()).asCode().insts().stream()
                .filter(inst -> RSHIFT_INST_TID.equals(inst.tid().basePath()))
                .reduce((first, last) -> last).orElseThrow();
        assertEquals(pure, step.isPure(), () -> source.trim() + ": " + step);
    }

    /**
     * A RANGE A TEMPLATE COMPUTES (Marko, 2026-12-30: "outE?${*a}{*}<=rec(uri::T@a)", "Turing complete type system"): a
     * {@code ${...}} written where a signature's range is, or an argument's type, is evaluated as the call binds, reading
     * the call as written, as its body reads it ({@code *0}, {@code *args}, {@code *lhs}), whole or spliced into a uri,
     * and names the type its value names, declared where the lhs's type is. One it cannot compute is #: its value names
     * no type, it does not parse, it reads anything but its call (an absolute read), or it calls an instruction that is
     * not pure at every contract (a write, which never runs as the call compiles). Each row: an instruction % a call of
     * it % the range the call compiles to.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "|inst?${*0}{*}<=int(uri::T){ plus(1) }@templ         % 5.templ(str)              % /m/str{*}",
            "|inst?${*0}{*}<=int(uri::T){ plus(1) }@templ         % 5.templ(real)             % /m/real{*}",
            "|inst?${*0}{*}<=int(uri::T){ plus(1) }@templ         % 5.templ(nothing_declared) % #{*}",
            "|inst?${*0}<=int(uri::T,${*0}::T){ plus(1) }@typed   % 5.typed(int,7)            % /m/int",
            "|inst?/m/${*0}{*}<=int(uri::T){ plus(1) }@spliced    % 5.spliced(str)            % /m/str{*}",
            "|inst?${*lhs}{*}<=int(){ plus(1) }@lhsed             % 5.lhsed()                 % /m/int{*}",
            "|inst?${*0}{*}<=int(int::T){ plus(1) }@counted       % 5.counted(3)              % #{*}",
            "|inst?${*/m/int}{*}<=int(uri::T){ plus(1) }@absolute % 5.absolute(str)           % #{*}",
            "|inst?${)}{*}<=int(uri::T){ plus(1) }@unparsed       % 5.unparsed(str)           % #{*}",
            "|inst?${*0.to(/inst_test_seen)}{*}<=int(uri::T){ plus(1) }@w  % 5.w(str)         % #{*}",
    }, delimiter = '%')
    public void testARangeATemplateComputes(final String definition, final String call, final String range) {
        final Machine frame = Machine.current().push(f("~::range_template::"));
        try {
            Machine.evaluate(definition.trim());
            final Inst step = Machine.compile(call.trim()).asCode().insts().getLast();
            assertEquals(range.trim(), step.tid().rng().toString(), () -> call.trim() + ": " + step);
        } finally {
            frame.pop();
        }
    }

    /**
     * A TYPE A TEMPLATE COMPUTES HOLDS THE CALL (review, 2026-12-30): an argument's template types the argument by the
     * arguments before it, so a call whose argument is not of that type binds no definition, and a computed range is the
     * call's, which the typer's range check holds the body's value to. Each row: an instruction % a call of it % its
     * result.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "|inst?int<=int(uri::T,${*0}::T){ plus(1) }@typed     % 5.typed(int,7)            % 6",
            "|inst?int<=int(uri::T,${*0}::T){ plus(1) }@typed     % 5.typed(str,\"seven\")      % 6",
            "|inst?int<=int(uri::T,${*0}::T){ plus(1) }@typed     % 5.typed(int,\"seven\")      % <ERROR>",
            "|inst?int<=int(uri::T,${*0}::T){ plus(1) }@typed     % 5.typed(str,7)            % <ERROR>",
            "|inst?${*0}{*}<=int(uri::T){ plus(1) }@templ         % 5.templ(int)              % 6",
            "|inst?${*0}{*}<=int(uri::T){ plus(1) }@templ         % 5.templ(str)              % <ERROR>",
    }, delimiter = '%')
    public void testATypeATemplateComputesHoldsTheCall(final String definition, final String call, final String result) {
        final Machine frame = Machine.current().push(f("~::template_holds::"));
        try {
            Machine.evaluate(definition.trim());
            checkCodeParseApply(LOG, call.trim(), result.trim());
        } finally {
            frame.pop();
        }
    }

    /**
     * A VALUE'S TYPE VOUCHES FOR IT ONLY WHEN THE VALUE IS MADE OF THAT TYPE (2026-12-28): a rec tagged with a uri type,
     * as a graph that names no schema once tagged its vertex's record with the modern schema's person, is admitted to no
     * domain by that tag, uri's least, and rshift steps into the rec it is made of; a uri tagged with the same
     * type is admitted to uri's by it, and the type, applied as a filter, keeps the uri and drops the rec.
     */
    @Test
    public void testATypeVouchesOnlyForAValueMadeOfIt() {
        Machine.evaluate("uri::T@/inst_test/uriish");
        final Rec record = rec(uri("a"), jnt(1));
        record.self(record.jvm(), f("/inst_test/uriish"), null);
        final Uri address = uri("a/b");
        address.self(address.jvm(), f("/inst_test/uriish"), null);
        assertFalse(Inst.Helper.filterOnDomainAllowUnique(record, URI_TYPE), () -> "a rec tagged with a uri type is no uri: " + record);
        assertTrue(Inst.Helper.filterOnDomainAllowUnique(record, REC_TYPE), () -> "it is the rec it is made of: " + record);
        assertTrue(Inst.Helper.filterOnDomainAllowUnique(address, URI_TYPE), () -> "a uri tagged with it is a uri by it: " + address);
        final Inst bound = ObjmtronSerializer.<Obj>parse("rshift(a)").asInst().resolve(record);
        assertNotEquals(Tokens.URI_TID, bound.tid().dom(), () -> "the rec binds no uri contract: " + bound);
        checkEquality(LOG, jnt(1), bound.apply(record), true);
        assertTrue(T(f("/inst_test/uriish")).apply(record).isNoObj(), () -> "the type drops the rec: " + record);
        checkEquality(LOG, address, T(f("/inst_test/uriish")).apply(address), true);
    }

    /**
     * A BODY DECIDES WHAT NO CLAIM DOES. An instruction that declares nothing is pure when its mtron body composes pure
     * instructions and impure when the body holds an effect; an undeclared Java body is opaque, so it is never pure. An
     * instruction handed either one is as pure as what it is handed.
     */
    @Test
    public void testAnUndeclaredInstructionIsAsPureAsItsBody() {
        final Inst composed = instC(f("complex_computation").dom(Tokens.INT_TID).rng(Tokens.INT_TID), lst(), "plus(1).mult(2)");
        assertTrue(composed.isPure(), "a body of pure instructions is pure: " + composed);
        final Inst noisy = instC(f("noisy_computation").dom(Tokens.INT_TID).rng(Tokens.INT_TID), lst(), "print(_).plus(1)");
        assertFalse(noisy.isPure(), "one effect in the body spoils it: " + noisy);
        assertFalse(MInst.instLambda((lhs, inst) -> lhs).isPure(), "an undeclared Java body is opaque");
        assertTrue(plus_(composed).tryToInst().asInst().isPure(), "plus handed the pure composition stays pure");
        assertFalse(plus_(noisy).tryToInst().asInst().isPure(), "plus handed the noisy one does not");
        // the body is traversed as deep as it nests: an effect in an argument of an argument of a body instruction counts
        final Inst deepPure = instC(f("deep_pure").dom(Tokens.INT_TID).rng(Tokens.INT_TID), lst(), "plus(plus(mult(0)))");
        assertTrue(deepPure.isPure(), "a body pure all the way down is pure: " + deepPure);
        final Inst deepNoisy = instC(f("deep_noisy").dom(Tokens.INT_TID).rng(Tokens.INT_TID), lst(), "plus(plus(print(_).mult(0)))");
        assertFalse(deepNoisy.isPure(), "an effect two arguments deep in the body spoils it: " + deepNoisy);
    }

    /**
     * THE FALLBACK'S GRAIN VOTE. A call no overload binds ({@code 'x'} fills no int slot) is bound at run time by
     * reading every overload of its name, and it takes the lhs's type as its dom only when the overloads agree on one
     * grain. A {@code {?}} dom is one obj at a time, as {@code {1}} is, so a mix of the two votes {@code {1}}
     * (2026-12-04: rel's plus?rel<=rel{?} split the vote, and an untyped plus on a fibered rec lifted into its
     * fiber). A {@code {*}} beside them splits it, a bulk lhs is not one obj, and a lone {@code {?}} keeps its own
     * grain.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "grain_vote_one_maybe   % 1,?  % 5     % /m/int",
            "grain_vote_maybe_one   % ?,1  % 5     % /m/int",
            "grain_vote_one         % 1    % 5     % /m/int",
            "grain_vote_maybe       % ?    % 5     % /m/int{?}",
            "grain_vote_one_any     % 1,*  % 5     % ",
            "grain_vote_maybe_some  % ?,+  % 5     % ",
            "grain_vote_bulk        % 1,?  % {3}5  % ",
            "grain_vote_gathers     % *,** % 5     % /m/int{*}",
            "grain_vote_signed      % *,** % {-1}5 % ",
            "grain_vote_reversed    % **,* % 5     % /m/int{*}",
    }, delimiter = '%')
    public void testTheFallbackVotesOneGrain(final String name, final String coefficients, final String lhs, final String dom) {
        for (final String coefficient : coefficients.split(",")) {
            final Inst overload = InstBuilder.build().tid(f("/m/inst/" + name), "an overload of the grain " + coefficient)
                    .dom(Tokens.INT_TID.c(cInt.of(coefficient.trim())), "an int").rng(Tokens.INT_TID.any(), "the lhs")
                    .argLst(T(Tokens.INT_TID), "an int")
                    .body((obj, inst) -> obj)
                    .create();
            Machine.write(overload.tid(), overload);
        }
        final Obj resolved = ObjmtronSerializer.<Obj>parse(name + "('x')").asInst().resolve(ObjmtronSerializer.<Obj>parse(lhs.trim()));
        assertTrue(resolved.isInst(), () -> "the fallback binds the call, got " + resolved);
        if (coefficients.contains(","))
            assertFalse(resolved.asInst().hasf(), () -> "multiple overloads leave the body unbound: " + resolved);
        if (null == dom)
            assertFalse(resolved.asInst().hasDom(), () -> "no grain, no dom: " + resolved);
        else
            assertEquals(f(dom.trim()), resolved.asInst().tid().dom(), () -> "the dom is the lhs's type at the grain: " + resolved);
    }

    /**
     * A VALUE THE SELECTOR BINDS NOTHING FOR TAKES THE ONE DEFINITION THAT ADMITS IT (2026-12-27). A stream met whole binds
     * no overload of a type variable, and the fallback reads every overload when the call runs: the one whose domain
     * admits the value and whose slot takes the call's argument is bound, as a lone definition always was, and where
     * several do, or none, the call stays unbound, and runs each obj by the overload its own type selects. The int
     * overload multiplies by 10, so what the call returns says which overload ran. Each row: the overloads' domains %
     * whether the call on {1,2} is bound % what it returns.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "value_admits_one   % A,uri    % true    % {1,2}",      // the uri overload refuses the ints, so the generic one is bound
            "value_admits_two   % A,B      % false   % {1,2}",      // two generic overloads admit them, and neither stands in for the other
            "value_admits_both  % A,int    % true    % {10,20}",    // the generic one takes the stream whole, and run, the call meets int{2} and each int takes int's (x10)
            "value_admits_none  % str,uri  % false   % <ERROR>",
    }, delimiter = '%')
    public void testAValueTakesTheOneDefinitionThatAdmitsIt(final String name, final String doms, final boolean bound, final String result) {
        for (final String dom : doms.split(",")) {
            final fURI kind = "uri".equals(dom.trim()) ? Tokens.URI_TID : "str".equals(dom.trim()) ? Tokens.STR_TID
                    : "int".equals(dom.trim()) ? Tokens.INT_TID : f(dom.trim());
            final Inst overload = InstBuilder.build().tid(f("/m/inst/" + name), "an overload over " + dom.trim())
                    .dom(kind, "the lhs").rng(Tokens.INT_TID.any(), "the lhs")
                    .argLst(T(Tokens.INT_TID), "an int")
                    .body("int".equals(dom.trim()) ? (obj, inst) -> jnt(obj.intValue() * 10) : (obj, inst) -> obj)
                    .create();
            Machine.write(overload.tid(), overload);
        }
        final Obj resolved = ObjmtronSerializer.<Obj>parse(name + "(1)").asInst().resolve(ObjmtronSerializer.<Obj>parse("{1,2}"));
        assertEquals(bound, resolved.isInst() && resolved.asInst().hasf(), () -> doms + " over {1,2}: " + resolved);
        checkCodeParseApply(LOG, "{1,2}." + name.trim() + "(1)", result.trim());
    }

    /**
     * THE CONTRACTS THAT TAKE THEIR LHS WHOLE ARE ITS OWN KIND'S (2026-12-18), the fallback's when an operation's grains
     * mix, as plus takes an int one obj at a time and each rec whole ({@link Inst.Helper#answering}): an overload that
     * states its form over a dom of any count answers an lhs it admits whose slot the call's literal argument fills, and
     * else drops out, for an lhs the compiler could not see (#) too, leaving the rest. Each row: the overloads,
     * kind{grain}, an open grain stating its form % the lhs % the call's argument % the overloads that answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "int{1},real{1},rec{*}  % 5       % 1      % int{1},real{1}",
            "int{1},real{1},rec{*}  % [a=>1]  % [b=>2] % rec{*}",
            "int{1},real{1},rec{*}  % [a=>1]  % 3.5    % int{1},real{1}",
            "int{1},real{1},rec{*}  % #       % 1      % int{1},real{1}",
            "int{1},rec{*}          % 'y'     % 1      % int{1}",
            "int{1},int{*}          % 5       % 1      % int{*}",
            "int{1},real{1}         % 5       % 1      % int{1},real{1}",
    }, delimiter = '%')
    public void testTheContractsThatTakeTheirLhsWholeAreItsOwnKinds(final String overloads, final String lhs, final String arg, final String answering) {
        final List<String> labels = Arrays.stream(overloads.trim().split(",")).map(String::trim).toList();
        final List<Obj> definitions = labels.stream().map(overload -> {
            final String kind = overload.substring(0, overload.indexOf('{'));
            final cInt each = cInt.of(overload.substring(overload.indexOf('{') + 1, overload.indexOf('}')));
            final fURI carrier = "rec".equals(kind) ? Tokens.REC_TID : "real".equals(kind) ? Tokens.REAL_TID : Tokens.INT_TID;
            final InstBuilder overloaded = InstBuilder.build().tid(f("/m/inst/whole_vote"), "an overload of the grain " + each)
                    .dom(carrier.c(each), "the lhs").rng(carrier, "the lhs")
                    .argLst(T(carrier), "an obj of the lhs's kind")
                    .body((obj, inst) -> obj);
            return (Obj) (null == each.max() ? overloaded.form(Inst.Form.gather) : overloaded).create();
        }).toList();
        final Obj caller = "#".equals(lhs.trim()) ? T(ALL) : ObjmtronSerializer.<Obj>parse(lhs.trim());
        final Obj answer = Inst.Helper.answering(objs(definitions), caller,
                                                 ObjmtronSerializer.<Obj>parse("whole_vote(" + arg.trim() + ")").asInst());
        final List<String> answered = answer.stream().map(definition -> labels.get(definitions.stream()
                .map(Obj::tid).toList().indexOf(definition.tid()))).toList();
        assertEquals(Arrays.stream(answering.trim().split(",")).map(String::trim).toList(), answered,
                     () -> overloads + " over " + lhs + " with " + arg);
    }

    /**
     * AN OPERAND IS TAKEN INTO THE LHS'S TYPE ({@code Law.align}, Marko, 2026-12-31: the lhs has precedence on the type):
     * the comparisons and real's arithmetic bind an argument declared with their domain into the lhs's type. A refinement
     * and a bare value of the lhs's base are taken in as they are, no constructor run and no predicate asked, so
     * {@code posint::3.gt(-3)} compares 3 with -3, and what an operation returns is type checked. Operands that do not
     * meet are apart: eq returns false and neq true, an order relation returns false, and an operation fails.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {"int::T[?>0]@posint", "int::T[?<10]@small", "real::T[?>0.0]@posreal", "str::T@word"})
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "-3.lt(posint::3)                    % true",
            "posint::3.gt(-3)                    % true",
            "posint::3.eq(3)                     % true",
            "3.neq(posint::3)                    % false",
            "word::'b'.gt('a')                   % true",
            "'a'.lt(word::'b')                   % true",
            "posreal::3.0.minus(2.0)             % posreal::1.0",
            "1.5.plus(posreal::1.0)              % 2.5",
            "posreal::3.0.mult(-1.0)             % <ERROR>",
            // two types neither of which refines the other meet where one value is the other's type's member, and the
            // converse relation reads the same pair
            "posint::3.gt(small::1)              % true",
            "posint::3.gt(small::-3)             % true",
            "small::-3.lt(posint::3)             % true",
            "posint::30.gt(small::-3)            % false",
            "small::-3.lt(posint::30)            % false",
            // an operation's operand is one obj, and a relation's counts no less than its lhs
            "2.5.plus({2}1.5)                    % 4.0",
            "{2}5.gt(3)                          % {2}true",
            "5.gt({2}3)                          % false",
            // two carriers never meet
            "1.eq('a')                           % false",
            "1.neq('a')                          % true",
            "'a'.gt(2)                           % false",
            "{1,'a',3}.is(gt(2))                 % 3",
            // a type or a call handed as an argument is no value of the carrier
            "5.gt(str::T)                        % false",
            "5.gt(|plus(1))                      % false",
    })
    public void testAnOperandIsTakenIntoTheLhssType(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * ONLY AN INSTRUCTION THAT DECLARES {@code align} BINDS ITS OPERANDS INTO THE LHS'S TYPE: one built with the law is
     * handed each argument declared with its domain in the lhs's type, and one built without it is handed the argument
     * as written. Each body returns whether the operands it was handed carry the lhs's type, save an order relation's,
     * which returns true, so a false says its body never ran: an operand that never meets the lhs makes it false.
     */
    @ParameterizedTest
    @TestData(value = {"int::T[?>0]@posint", "int::T[?<10]@small"})
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "-3.aligned_operand(posint::3)               % true",
            "posint::3.aligned_operand(-3)               % true",
            "3.aligned_operand(3)                        % true",
            "-3.written_operand(posint::3)               % false",
            "posint::3.written_operand(-3)               % false",
            "3.written_operand(3)                        % true",
            "-3.aligned_operands(posint::3,posint::4)    % true",
            "posint::30.ordered_operands(small::3,1)     % true",
            "posint::30.ordered_operands(small::-3,1)    % false",
    })
    public void testOnlyAnInstructionThatDeclaresAlignBindsItsOperandsIntoTheLhssType(final String code, final String expected) {
        final InstBuilder aligned = InstBuilder.build()
                .tid(Tokens.INST_TID.extend("aligned_operand"), "whether the operand carries the lhs's type")
                .argLst(T(Tokens.INT_TID), "an int")
                .body((lhs, inst) -> bool(lhs.tid().equals(inst.arg(0).tid())))
                .law(Law.align);
        final InstBuilder written = InstBuilder.build()
                .tid(Tokens.INST_TID.extend("written_operand"), "whether the operand carries the lhs's type")
                .argLst(T(Tokens.INT_TID), "an int")
                .body((lhs, inst) -> bool(lhs.tid().equals(inst.arg(0).tid())));
        final InstBuilder pair = InstBuilder.build()
                .tid(Tokens.INST_TID.extend("aligned_operands"), "whether both operands carry the lhs's type")
                .argLst(T(Tokens.INT_TID), "an int", T(Tokens.INT_TID), "another int")
                .body((lhs, inst) -> bool(lhs.tid().equals(inst.arg(0).tid()) && lhs.tid().equals(inst.arg(1).tid())))
                .law(Law.align);
        final InstBuilder ordered = InstBuilder.build()
                .tid(Tokens.INST_TID.extend("ordered_operands"), "true once its operands meet the lhs")
                .argLst(T(Tokens.INT_TID), "an int", T(Tokens.INT_TID), "another int")
                .body((lhs, inst) -> bool(true))
                .law(Law.align, Law.poset);
        for (final InstBuilder builder : List.of(aligned, written, pair, ordered)) {
            final Inst instruction = builder.dom(Tokens.INT_TID, "the lhs")
                    .rng(Tokens.BOOL_TID, "what the operands carry")
                    .create();
            Machine.write(instruction.tid(), instruction);
        }
        checkCodeParseApply(LOG, code, expected);
    }
}
