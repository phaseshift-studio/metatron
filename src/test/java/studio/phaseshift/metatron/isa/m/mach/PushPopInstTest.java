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

package studio.phaseshift.metatron.isa.m.mach;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.struct.structInstSet.STRUCT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * {@code push_pop(code)}: {@code push()}, the code, {@code pop()}, as one instruction that owns the frame it mints. The
 * code is compiled and run in a fresh child of the calling machine, its results are returned to the caller, and the
 * caller stands where it stood unless the code pops the caller's own machine: the child popped is the one
 * pushed, whatever the code did with the thread.
 */
public class PushPopInstTest extends AbstractMetatronTest {

    @BeforeAll
    public static void importStructAndClstr() {
        InstSet.importInstSet(STRUCT_ISA_TID);
        InstSet.importInstSet(WEB_ISA_TID);
        Machine.evaluate("fsspace::[pattern=>modules:#,q=>[mimeq::[=>]],route=>[modules:=><lib/phaseshift/clstr>]]@::mem/space/modules");
        Machine.evaluate("import(<modules:clstr.instset.mtron>,clstr)");
    }

    /**
     * THE RESULTS ARE THE CODE'S: none, one or several objs, each with its type and coefficient, read from the child
     * before it is popped.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "41.push_pop(plus(1))                                % 42",
            "41.push_pop(plus(1)).plus(1)                        % 43",
            // with nothing flowing in, the code runs from its own seed
            "push_pop(start(41).plus(1))                         % 42",
            "41.push_pop(is(gt(100)))                            % noobj",
            "41.push_pop(-<[plus(1),plus(2),plus(3)].>-)         % {42,43,44}",
            "41.push_pop(-<[plus(1),plus(1),plus(2)].>-)         % {42,42,43}",
            "41.push_pop(plus{2}(1))                             % {2}42",
            "{3}41.push_pop(plus(1))                             % {3}42",
            // each obj of a stream is handed to a child of its own
            "{41,42,43}.push_pop(plus(1))                        % {42,43,44}",
            "41.push_pop(as(real::T))                            % 41.0",
            "41.push_pop(push_pop(plus(1)).plus(1))              % 43",
            // an obj that is not a call is returned as it is, the zero included
            "41.push_pop({2}7)                                   % {2}7",
            "41.push_pop(noobj)                                  % noobj",
    }, delimiter = '%')
    void testTheResultsAreTheCodes(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE RING OF A PEER LIST, built by clstr:topo/ring in a machine of its own: the adjacency record keeps its /m/struct
     * type across the pop, and it is the record push() and pop() written out give.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[//1,//2,//3,//67].push_pop(clstr:topo/ring())                       % /m/struct/adj_rec::[//1=>//2,//2=>//3,//3=>//67,//67=>//1]",
            "[//1,//2,//3,//67].push_pop(clstr:topo/ring()).type()                % /m/struct/adj_rec::T",
            "[//1,//2,//3,//67].push(::pp_temp::).clstr:topo/ring().pop()         % /m/struct/adj_rec::[//1=>//2,//2=>//3,//3=>//67,//67=>//1]",
    }, delimiter = '%')
    void testTheRingKeepsItsTypeAcrossThePop(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE CALLER STANDS WHERE IT STOOD. A script's lines share the thread's machine, so a call that left the thread
     * anywhere but the caller shows at the next line, and a child left routed shows in the caller's route table: the
     * code moves the thread to the root, pops its child itself, fails, or pushes a machine of its own and stays in it
     * (that one is the code's, and goes with the child it was pushed from).
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] push(~::pp_caller::)",
            "41.push_pop(plus(1)) % 42",
            "*~.vid() % <::pp_caller::>",
            "*<~::route>.dom().count() % 0",
            "41.push_pop(move(<::>).plus(1)) % 42",
            "*~.vid() % <::pp_caller::>",
            "*<~::route>.dom().count() % 0",
            "41.push_pop(pop()) % 41",
            "*~.vid() % <::pp_caller::>",
            "*<~::route>.dom().count() % 0",
            "41.push_pop(move(<::>).pop()) % <ERROR>",
            "*~.vid() % <::pp_caller::>",
            "*<~::route>.dom().count() % 0",
            "41.push_pop(push().plus(1)) % 42",
            "*~.vid() % <::pp_caller::>",
            "*<~::route>.dom().count() % 0",
            "41.push_pop(plus(1)) % 42",
            "[STATE] pop()",
            "*~.vid() % <::>",
    })
    void testTheCallerStandsWhereItStood() {
    }

    /**
     * A CODE THAT POPS ITS CALLER'S MACHINE leaves the thread in the machine that pop returns to, a machine that
     * stands, and the child is popped all the same: the thread neither stands in the popped
     * machine nor fails its next push.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] push(~::pp_doomed::)",
            "41.push_pop(move(<~::..>).pop()) % 41",
            "*~.vid() % <::>",
            "[STATE] push(~::pp_after::)",
            "*~.vid() % <::pp_after::>",
            "[STATE] pop()",
            "*~.vid() % <::>",
    })
    void testACodeThatPopsItsCallerLeavesTheThreadInTheMachineThatPopReturnsTo() {
    }

    /**
     * THE CHILD COMPILES THE CODE: the caller's compile leaves push_pop's code as it was parsed, where a code it
     * resolved would carry the contract the caller bound it to.
     */
    @Test
    void testTheCallerLeavesTheCodeAsParsed() {
        final Obj parsed = Machine.parse("41.push_pop(plus(1))");
        final Code compiled = Machine.current().compiler().apply(parsed);
        checkEquality(LOG, pushPopOf(parsed.asCall().insts()).arg(0), pushPopOf(compiled.insts()).arg(0), true);
    }

    private static Inst pushPopOf(final List<Inst> insts) {
        return insts.stream().filter(inst -> machInstSet.PUSH_POP_INST_TID.equals(inst.tid().basePath())).findFirst().orElseThrow();
    }

    /**
     * EACH CALL MINTS A CHILD OF ITS OWN, one label below the caller, as does each obj of a stream: the code reads where
     * it runs, and the caller routes no child once the calls return.
     */
    @Test
    void testEachCallRunsInAFreshChildOfTheCaller() {
        final Machine caller = Machine.current().push(f("~::pp_fresh::"));
        try {
            final Obj first = Machine.evaluate("push_pop(*~.vid())");
            final Obj second = Machine.evaluate("push_pop(*~.vid())");
            checkEquality(LOG, uri(caller.vid()), uri(Machine.Helper.up(first.uriValue())), true);
            checkEquality(LOG, uri(caller.vid()), uri(Machine.Helper.up(second.uriValue())), true);
            checkEquality(LOG, first, second, false);
            checkEquality(LOG, jnt(2), jnt(Machine.evaluate("{41,42}.push_pop(*~.vid())").stream().distinct().count()), true);
            checkEquality(LOG, uri(caller.vid()), Machine.evaluate("*~.vid()"), true);
            checkEquality(LOG, noobj(), Machine.evaluate("*<~::route>.dom()"), true);
        } finally {
            Machine.current(caller).pop();
        }
    }

    /**
     * A FAILING CODE FAILS THE CALL WITH ITS OWN FAIL, here the root refusing the pop of a code that moved there. The
     * child is popped all the same, and the caller stands where it stood and still evaluates code.
     */
    @Test
    void testAFailingCodeFailsTheCallWithItsOwnFail() {
        final Machine caller = Machine.current().push(f("~::pp_fail::"));
        try {
            final Obj answer = Machine.evaluate("41.push_pop(move(<::>).pop())");
            final String failure = answer.stream().filter(Obj::isFail).map(obj -> obj.asFail().message()).findFirst()
                    .orElse("no fail in " + answer);
            assertTrue(failure.contains("the root machine can not be closed via pop"), failure);
            checkEquality(LOG, uri(caller.vid()), Machine.evaluate("*~.vid()"), true);
            checkEquality(LOG, noobj(), Machine.evaluate("*<~::route>.dom()"), true);
            checkEquality(LOG, jnt(42), Machine.evaluate("41.push_pop(plus(1))"), true);
        } finally {
            Machine.current(caller).pop();
        }
    }

    /**
     * NESTED CALLS POP THEIR OWN CHILDREN: the inner call returns to the outer child, where the outer code goes on, and
     * the outer call returns to its caller, also when the inner code moves the thread to the root.
     */
    @Test
    void testNestedCallsEachPopTheirOwnChild() {
        final Machine caller = Machine.current().push(f("~::pp_nest::"));
        try {
            final Rec nested = Machine.evaluate("push_pop(push_pop(*~.vid()).-<[inner=>_,outer=>*~.vid()])").asRec();
            final Obj outer = nested.at(uri("outer"));
            checkEquality(LOG, uri(caller.vid()), uri(Machine.Helper.up(outer.uriValue())), true);
            checkEquality(LOG, outer, uri(Machine.Helper.up(nested.<Obj>at(uri("inner")).uriValue())), true);
            final Rec moved = Machine.evaluate("push_pop(push_pop(move(<::>).*~.vid()).-<[inner=>_,outer=>*~.vid()])").asRec();
            checkEquality(LOG, uri(Machine.root().vid()), moved.at(uri("inner")), true);
            checkEquality(LOG, uri(caller.vid()), uri(Machine.Helper.up(moved.<Obj>at(uri("outer")).uriValue())), true);
            checkEquality(LOG, uri(caller.vid()), Machine.evaluate("*~.vid()"), true);
            checkEquality(LOG, noobj(), Machine.evaluate("*<~::route>.dom()"), true);
        } finally {
            Machine.current(caller).pop();
        }
    }
}
