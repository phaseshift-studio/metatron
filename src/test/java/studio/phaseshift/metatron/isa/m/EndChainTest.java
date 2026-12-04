/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.Parser;
import studio.phaseshift.metatron.isa.m.mach.network.DistributedSweep;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;

import java.util.List;
import java.util.stream.IntStream;

import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.END_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MAP_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;

/**
 * A ';'-separated frame — one program, {@code end()} between its statements — evaluated as the websocket handler
 * evaluates a frame ({@code Machine.evaluate(Parser.Helper.toCode(Machine.parse(frame)))}). Each row names its own
 * addresses, so no row reads another's write. Statements run in order: only the program's first start() is seeded, and
 * each end() hands its drained statement's noobj to the next start().
 */
class EndChainTest extends AbstractMetatronTest {

    private static final String LOCAL = "loop://localhost:8555";
    private static final String GINGER = "loop://ginger:8555";

    @AfterEach
    void teardown() {
        Machine.current().network().drop(f(LOCAL));
        Machine.current().network().drop(f(GINGER));
    }

    private static void dial() {
        Network.Helper.connect(Machine.current().network(), f(LOCAL));
        Network.Helper.connect(Machine.current().network(), f(GINGER));
    }

    private static Obj frame(final String frame) {
        return Machine.evaluate(Parser.Helper.toCode(Machine.parse(frame)));
    }

    /**
     * A statement after ';' is planned as the thread it is: with peers dialed, the planner once took a later
     * statement's start for a mapper feeding a partition of the first statement's chain, and the frame answered
     * nothing. Each row: the frame % what it answers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1+1;2+2                            % 4",
            "5; 1+1                             % 2",
            "5; 1.plus(1).plus(1)               % 3",
            "1;2                                % 2",
            "{1,2,3}.plus(1); {4,5}.plus(1)     % {5,6}",
            "{4,5}.plus(1)                      % {5,6}",
            "1; {4,5}.plus(1)                   % {5,6}",
            "{4,5}.plus(1); 1                   % 1",
            "{4,5}.plus(1);; 1                  % 1",
            "1+199.to(aD); 2+3                  % 5",
            "1+199.to(aB); end()                % noobj",
    }, delimiter = '%')
    void testAStatementIsPlannedAlone(final String frame, final String answer) {
        dial();
        checkEquality(LOG, Machine.evaluate(answer), frame(frame), true);
    }

    /**
     * The same frames on a lone machine, where nothing is planned: what the planner must preserve.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1+1;2+2                            % 4",
            "5; 1+1                             % 2",
            "{1,2,3}.plus(1); {4,5}.plus(1)     % {5,6}",
            "{4,5}.plus(1); 1                   % 1",
            "{4,5}.plus(1).end().start(1)       % 1",
    }, delimiter = '%')
    void testALoneMachineRunsEveryStatement(final String frame, final String answer) {
        checkEquality(LOG, Machine.evaluate(answer), frame(frame), true);
    }

    /**
     * A write lands, whichever statement makes it: a to() after a ';' was lost once the planner fed its statement
     * from the one before. The write is read in the next frame. Each row: dial the peers? % the frame % the read %
     * what it reads.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "true  % wD -> 5; 1+199.to(wD)       % *wD % 200",
            "true  % 1+199.to(wA)                % *wA % 200",
            "true  % wG -> 5; 200.to(wG)         % *wG % 200",
            "true  % 1+199.to(wB); end()         % *wB % 200",
            "true  % 1+199.to(wC); 2+3           % *wC % 200",
            "false % vD -> 5; 1+199.to(vD)       % *vD % 200",
            "false % 1+199.to(vC); 2+3           % *vC % 200",
    }, delimiter = '%')
    void testAWriteLandsInWhicheverStatement(final boolean peers, final String frame, final String read, final String value) {
        if (peers)
            dial();
        frame(frame);
        checkEquality(LOG, Machine.evaluate(value), Machine.evaluate(read), true);
    }

    /**
     * STATEMENTS RUN IN ORDER (Marko, 2026-12-04: "keep start(), but only seed the first start()"): a statement reads
     * what the one before it wrote, and a reducer counts its own statement's objs, not a later one's. Each row: dial the
     * peers? % the frame % what it answers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "false % sA -> 1; *sA.plus(1)                              % 2",
            "true  % sB -> 1; *sB.plus(1)                              % 2",
            "false % sC -> 1; sC -> 2; *sC                             % 2",
            "true  % sD -> 1; sD -> 2; *sD                             % 2",
            "false % {1,2,3}.sum().to(sE); *sE.plus(1)                 % 7",
            "true  % {1,2,3}.sum().to(sF); *sF.plus(1)                 % 7",
            "false % sG -> 0; {1,2,3}.plus(1).sum().to(sG); *sG        % 9",
            "true  % sH -> 0; {1,2,3}.plus(1).sum().to(sH); *sH        % 9",
            "false % 1; {1,2,3}.count()                                % 3",
            "true  % 1; {1,2,3}.count()                                % 3",
            "false % 1; {1,2,3}.sum()                                  % 6",
            "false % 1; 1.count()                                      % 1",
            "false % 1; 1.isa(1).count().gt(0)                         % true",
            "false % {4,5}.plus(1); {1,2,3}.count()                    % 3",
            "false % noobj; 7                                          % 7",
            "false % {1,2}.filter(gt(5)).max().map(7)                  % noobj",
            "false % {1,2}.filter(gt(5)).mean().map(7); 8              % 8",
            "false % [-- a remark --] 7; sK -> 3; *sK.plus(1)          % 4",
            "false % noobj; sL -> 3; *sL.plus(1)                       % 4",
            "false % {4,5}.plus(1); 7                                  % 7",
            "true  % {4,5}.plus(1); 7                                  % 7",
            "false % 1.inst(){ plus(1).to(sI); *sI.plus(10) }          % 12",
            "false % 1.inst(){ plus(1).to(sJ); 3; *sJ.plus(10) }       % 12",
    }, delimiter = '%')
    void testStatementsRunInOrder(final boolean peers, final String frame, final String answer) {
        if (peers)
            dial();
        checkEquality(LOG, Machine.evaluate(answer), frame(frame), true);
    }

    /**
     * A statement after end() inherits the state its start was once seeded with: a loop's, so loop() still counts in the
     * second statement of a repeat's predicate. A start born with an empty state never stops the repeat, hence the
     * timeout. Each row: the frame % what it answers.
     */
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @ParameterizedTest
    @CsvSource(value = {
            "1.repeat(code=>plus(1),until=>loop().is(eq(10)))                                   % 11",
            "1.repeat(code=>plus(1),until=>plus(0).end().start(1).loop().is(eq(10)))            % 11",
            "1.repeat(code=>plus(1),until=>plus(0).end().start(2).end().start(1).loop().is(gt(3)))  % 5",
    }, delimiter = '%')
    void testAStatementKeepsItsMonadState(final String frame, final String answer) {
        checkEquality(LOG, Machine.evaluate(answer), frame(frame), true);
    }

    /**
     * THE HAND-OFF IS end()'S ALONE (Marko, 2026-12-04: crucial, and it fails silently): a barrier that answers noobj
     * walks into the next instruction only when the barrier is end(), so the statement after a ';' starts once the one
     * before it drains. Any other gather that answers noobj stops there, as before. Both chains are built here, never
     * parsed, so no start() stands between the gather and the map: start({1,2}).<gather>().map(7). The stand-in
     * gather is typed int{?}, so the map after it keeps a dom that admits nothing (a gather typed int narrows it to
     * int, and no walk can reach it). Each row: the gather % what the chain answers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "/m/inst/end                % 7",
            "/m/inst/drained_to_nothing % noobj",
    }, delimiter = '%')
    void testOnlyEndHandsItsNoobjOn(final String gather, final String answer) {
        final fURI drained = f("/m/inst/drained_to_nothing");
        Machine.write(drained, InstBuilder.build().tid(drained, "a gather that answers nothing")
                .dom(INT_TID.any(), "the ints it gathers").rng(INT_TID.c(cInt.of("?")), "nothing")
                .body((lhs, inst) -> noobj())
                .create());
        try {
            checkEquality(LOG, Machine.evaluate(answer), Machine.evaluate(code(List.of(
                    instB(START_INST_TID, lst(objs(jnt(1), jnt(2)))).asInst(),
                    instB(f(gather), lst()).asInst(),
                    instB(MAP_INST_TID, lst(jnt(7))).asInst()))), true);
        } finally {
            Machine.write(drained, noobj());
        }
    }

    /**
     * EVERY ';' CAPS ITS STATEMENT (Marko, 2026-12-04: "; is to prevent having a distributed computation's data all
     * flood back to a single source (the master)"): a shipped statement's lanes carry its end(), so they answer nothing,
     * and home keeps an end() after the layout, so the next statement runs once. Each row: the frame % what it answers.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4}.plus(1); 1                 % 1",
            "{1,2,3,4}.plus(1).to(cA); 7          % 7",
            "1; {1,2,3,4}.plus(1); 2              % 2",
            "{1,2,3,4}.plus(1); {5,6}.plus(1); 3  % 3",
    }, delimiter = '%')
    void testASemicolonCapsItsStatement(final String frame, final String answer) {
        dial();
        final List<Inst> master = Machine.current().compiler().rewriter()
                .apply(Parser.Helper.toCode(Machine.parse(frame))).asCode().insts();
        final List<Integer> layouts = IntStream.range(0, master.size())
                .filter(i -> BranchInst.isLayout(master.get(i)))
                .boxed()
                .toList();
        checkEquality(LOG, bool(true), bool(!layouts.isEmpty()), true);
        layouts.forEach(i -> {
            checkEquality(LOG, bool(true), bool(DistributedSweep.layout(code(master.subList(i, master.size()))).lanes().stream()
                    .allMatch(lane -> END_INST_TID.equals(lane.code().insts().getLast().tid().basePath()))), true);
            checkEquality(LOG, bool(true), bool(END_INST_TID.equals(master.get(i + 1).tid().basePath())), true);
        });
        checkEquality(LOG, Machine.evaluate(answer), frame(frame), true);
    }
}
