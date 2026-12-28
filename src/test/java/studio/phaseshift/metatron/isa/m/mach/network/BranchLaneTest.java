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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.LISTENER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_VIRTUAL_THREAD_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A BRANCH LANE ASKS ITS PLACE FOR THE VERB IT NEEDS. A lane that only reads ({@code from(</path>)}) or only writes
 * ({@code to(</path>)}), at a span of one, is served by a client that declares that verb and runs no program, as
 * {@code http_client::T} answers from with a GET and to with a POST; any other program, a spanned read among them,
 * needs the place's {@code eval}. Every lane runs
 * on its own {@code virtual::T}, so the lanes run concurrently. The clients here are this machine's own (their far side is this JVM), so the rows need no socket.
 */
public class BranchLaneTest extends AbstractMetatronTest {

    /**
     * A TIMEOUT'S TIME IS A {@code time::T} ({@code second::n}), read in its unit by {@code mathInstSet.millis}, which
     * needs no mounted type (2026-12-19: converted through the type, an unmounted one converted nothing, and a lane
     * waited its {@code second::20} as 20 ms). {@code timeout(code, time)} and its units are {@code /m/math}'s names, so
     * the test mounts the ISA its rows parse rather than relying on whichever class in the fork happened to mount it
     * first. A home lane that runs long sleeps, which is {@code /m/sys}'s.
     */
    @BeforeAll
    public static void importMathInstSet() {
        InstSet.importInstSet(MATH_ISA_TID);
        InstSet.importInstSet(SYS_ISA_TID);
    }

    /**
     * a client at {@code host} that serves exactly the instructions in {@code inst}, indexed as a peer of this machine
     */
    private static void connect(final String host, final Rec inst) {
        Network.Helper.index(rec(
                uri(HOST), uri(host),
                uri(INST), inst,
                uri(STATUS), Network.Helper.statusOf(() -> true),
                uri(CLOSE), instLambda((lhs, i) -> noobj())));
    }

    @Test
    public void testAReadOrWriteLaneNeedsNoEval() {
        // reads and writes, as http_client::T does, and runs no program: no eval
        connect("loop://shelf", rec(
                uri(FROM_INST_TID), Network.Helper.override(FROM_INST_TID, (lhs, inst) -> Space.Helper.detach(Machine.read(inst.arg(0).uriValue().localize()))),
                uri(TO_INST_TID), Network.Helper.override(TO_INST_TID, (lhs, inst) -> Machine.write(inst.arg(0).uriValue().localize(), lhs))));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "7.branch(<loop://shelf> => to(</branch/shelf>))", "7");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://shelf> => from(</branch/shelf>))", "7");
            // the cut reads once at the place's access point, and the read's copies come back on its answer
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://shelf> => from({2}</branch/shelf>))", "{2}7");
            // THE ACCESS POINT IS THE CUT'S (a keyed lane is a move): a move reaches the place the same way, branch or not
            AbstractMetatronTest.checkCodeParseApply(LOG, "8.move(<loop://shelf>).to(</branch/shelf>)", "8");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.move(<loop://shelf>).from(</branch/shelf>)", "8");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.move(<loop://shelf>).from{2}(</branch/shelf>)", "{2}8");
            // one read is one obj's: over several, each obj is a read of its own, a run the place cannot take
            AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2}.move(<loop://shelf>).from(</branch/shelf>)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2}.branch?<=int{*}(<loop://shelf> => to(</branch/shelf>))", "<ERROR>");
            // one obj of any count is one write, its count back on the answer, as an instruction of one obj puts it
            AbstractMetatronTest.checkCodeParseApply(LOG, "5.move{3}(<loop://shelf>).to(</branch/shelf>)", "{3}5");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.move(<loop://shelf>).from(</branch/shelf>)", "5");
            // the lhs is written as it stands (Marko, 2026-12-11: "don't mult. just return what it has")
            AbstractMetatronTest.checkCodeParseApply(LOG, "{2}10.move?{*}(<loop://shelf>).to?{*}(</branch/shelf>)", "{2}10");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.move(<loop://shelf>).from(</branch/shelf>)", "{2}10");
            // nothing writes nothing: the place's value goes, as a write of nothing does at home
            AbstractMetatronTest.checkCodeParseApply(LOG, "move(<loop://shelf>).to(</branch/shelf>)", "noobj");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.move(<loop://shelf>).from(</branch/shelf>)", "noobj");
            // THE ACCESS POINT IS THE PEER'S OWN: another authority is no address at this place, and a machine in the peer runs
            // the program it is shipped, which this place cannot; neither touches the shelf
            AbstractMetatronTest.checkCodeParseApply(LOG, "6.move(<loop://shelf>).to(<loop://elsewhere/branch/shelf>)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "6.move(<loop://shelf::branch_none::>).to(</branch/shelf>)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.move(<loop://shelf>).from(</branch/shelf>)", "noobj");
            AbstractMetatronTest.checkCodeParseApply(LOG, "8.move(<loop://shelf>).to(</branch/shelf>)", "8");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://shelf> => from(</branch/shelf>))", "8");
            AbstractMetatronTest.checkCodeParseApply(LOG, "7.move(<loop://shelf>).to(</branch/shelf>)", "7");
            // A LANE'S POINT IS COPIES OF ITS ANSWER: the access point reads or writes once, and the point goes on the answer
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://shelf> => from{3}(</branch/shelf>))", "{3}7");
            AbstractMetatronTest.checkCodeParseApply(LOG, "7.branch(<loop://shelf> => to{2}(</branch/shelf>))", "{2}7");
            // a span is a run, no single access point, and this place runs no program: a span of two, as a range
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://shelf> => {2}from(</branch/shelf>))", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://shelf> => {0,1}from(</branch/shelf>))", "<ERROR>");
            // a program is more than a read or a write, and this place cannot run one
            AbstractMetatronTest.checkCodeParseApply(LOG, "5.branch(<loop://shelf> => plus(1))", "<ERROR>");
        } finally {
            Machine.current().network().drop(f("loop://shelf"));
            Machine.write(f("/branch/shelf"), noobj());
        }
    }

    /**
     * A SPANNED READ RUNS AT ITS PLACE, AS IT RUNS AT HOME: a span is a run, no single access point, so the lane ships to the
     * place's eval and answers what the same run answers here, over a value held with a count of its own.
     */
    @Test
    public void testASpannedReadRunsAtItsPlaceAsAtHome() {
        final BiFunction<Obj, Inst, Obj> run = (lhs, inst) -> Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        connect("loop://left", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        try {
            Machine.write(f("/branch/shelf"), ObjmtronSerializer.parse("{3}7").apply());
            for (final String read : List.of("{2}from(</branch/shelf>)", "{1,2}from(</branch/shelf>)")) {
                final Obj home = ObjmtronSerializer.parse("0." + read).apply();
                assertFalse(home.isNoObj() || home.isFail(), () -> "the run reads something at home: " + read);
                AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://left> => " + read + ")",
                        ObjmtronSerializer.single().write(home));
            }
        } finally {
            Machine.current().network().drop(f("loop://left"));
            Machine.write(f("/branch/shelf"), noobj());
        }
    }

    @Test
    public void testALaneKeepsItsAddress() {
        // the lane's address is homed at the place whole: its path and its query reach the client as written
        connect("loop://echo", rec(uri(FROM_INST_TID), Network.Helper.override(FROM_INST_TID, (lhs, inst) -> uri(inst.arg(0).uriValue().localize()))));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "0.branch(<loop://echo> => from(</branch/x?depth=3>))", "</branch/x?depth=3>");
        } finally {
            Machine.current().network().drop(f("loop://echo"));
        }
    }

    @Test
    public void testRemoteLanesRunConcurrently() {
        // each lane's eval waits for the other to arrive: one after another, the first would wait out its timeout
        final CountDownLatch meeting = new CountDownLatch(2);
        final BiFunction<Obj, Inst, Obj> meet = (lhs, inst) -> {
            meeting.countDown();
            return MTronException.wrap(() -> meeting.await(5, TimeUnit.SECONDS))
                    ? Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()))
                    : str("the lanes ran one after another");
        };
        connect("loop://left", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, meet)));
        connect("loop://right", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, meet)));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://left> => plus(1), <loop://right> => plus(2)).sum()", "5");
        } finally {
            Machine.current().network().drop(f("loop://left"));
            Machine.current().network().drop(f("loop://right"));
        }
    }

    /**
     * A MEMBER HEADED BY A MOVE IS A LANE (Marko, 2026-11-24): it runs on its own thread from the machine the branch
     * stands in, as a keyed lane does, so two of them meet at their places, and a home member beside them runs too.
     */
    @Test
    public void testMovedMembersRunConcurrently() {
        final CountDownLatch meeting = new CountDownLatch(2);
        final BiFunction<Obj, Inst, Obj> meet = (lhs, inst) -> {
            meeting.countDown();
            return MTronException.wrap(() -> meeting.await(5, TimeUnit.SECONDS))
                    ? Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()))
                    : str("the lanes ran one after another");
        };
        connect("loop://left", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, meet)));
        connect("loop://right", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, meet)));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(move(<loop://left>).plus(1),move(<loop://right>).plus(2),plus(3)).sum()", "9");
        } finally {
            Machine.current().network().drop(f("loop://left"));
            Machine.current().network().drop(f("loop://right"));
        }
    }

    /**
     * EACH LANE OF A BRANCH TAKES THE WHOLE LHS, AND EACH LANE OF A PARTITION ITS SHARE, and each place counts what
     * reached it (two loop places, whose eval runs what they are shipped). A BRANCH IS THE + OF ITS MEMBERS (Marko,
     * 2026-11-28), keyed or not, a designator key a lane at each place it names when the branch runs ({@code <peer>}
     * is each connected peer). A DEAL IS A PARTITION BY HASH, the placement function: each obj goes down the lane of the
     * place it hashes to, a hosted key's lane runs at its place, a label ({@code <local>}) runs here, and a weight is a
     * place's share ({@code {2}<loop://right>} draws 8 and 10 from left: 7, 8, 10 and 12 hash to left over the two
     * places weighing one, 9 and 11 to right). A POINT IS COPIES, NEVER A SHARE ("cut{2}() will duplicate data"), and a
     * lone lane taking one obj at a time counts each obj. {@code ?split} IS RETIRED: a branch, or a key of one, that
     * states a deal is refused, and so is a key that states a {@code ?timeout}, a timeout being
     * {@code timeout(code, time)}'s. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{7,8,9,10,11,12}.branch?<=int{*}(<loop://left> => count(),<loop://right> => count())                                              % {2}6",
            "{7,8,9,10,11,12}.branch?<=int{*}(<peer> => count())                                                                               % {2}6",
            "{7,8,9,10,11,12}.partition(hash([<loop://left>,<loop://right>]) => {<loop://left> => count(), <loop://right> => count()})         % {4,2}",
            "{7,8,9,10,11,12}.partition(hash([<loop://left>,{2}<loop://right>]) => {<loop://left> => count(), <loop://right> => count()})      % {2,4}",
            "{7,8,9,10,11,12}.partition(hash([<loop://left>,<local>]) => {<loop://left> => count(), <local> => sum()})                          % {4,20}",
            "{7,8,9,10,11,12}.partition(hash([<loop://left>,<loop://right>]) => {<loop://left> => count(), <loop://right> => count{2}()})      % {4,{2}2}",
            "{7,8,9,10,11,12}.partition(hash([<loop://left>,<loop://right>]) => {<loop://left?timeout=20> => sum(), <loop://right> => count()}) % <ERROR>",
            "{1,2,3,4}.partition?<=int{?}(hash([<local>]) => {<local> => count()})                                                             % {4}1",
            "{7,8,9,10,11,12}.branch?<=int{*}(<loop://left?split=part> => count(),<loop://right?split={2}part> => count())                     % <ERROR>",
            "{7,8,9,10,11,12}.branch?<=int{*}&split=part(<peer> => count())                                                                     % <ERROR>",
            "{7,8,9,10,11,12}.branch?<=int{*}&split=[{2}//left](move(<loop://left>).count(),count())                                            % <ERROR>",
    }, delimiter = '%')
    public void testEachLaneTakesItsShare(final String mtron, final String answer) {
        final BiFunction<Obj, Inst, Obj> run = (lhs, inst) -> Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        connect("loop://left", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        connect("loop://right", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, mtron.trim(), answer.trim());
        } finally {
            Machine.current().network().drop(f("loop://left"));
            Machine.current().network().drop(f("loop://right"));
        }
    }

    /**
     * AN AUTHORITY NAMES THE ONE SERVICE IT WRITES, exactly its origin: two ports of one host are two places, each its
     * own lane, each counting what hashed to it, and a weight of three on the portless one draws 7 and 9 to it.
     */
    @Test
    public void testAnAuthorityNamesItsOneService() {
        final BiFunction<Obj, Inst, Obj> run = (lhs, inst) -> Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        connect("loop://left", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        connect("loop://left:9000", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "{7,8,9,10,11,12}.partition(hash([<loop://left>,<loop://left:9000>]) => "
                    + "{<loop://left> => count(), <loop://left:9000> => count()})", "{2,4}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "{7,8,9,10,11,12}.partition(hash([{3}<loop://left>,<loop://left:9000>]) => "
                    + "{<loop://left> => count(), <loop://left:9000> => count()})", "{4,2}");
        } finally {
            Machine.current().network().drop(f("loop://left"));
            Machine.current().network().drop(f("loop://left:9000"));
        }
    }

    /**
     * WHAT A BRANCH COMPILES TO, its instructions by name, rewritten only and never run. A branch its lanes refuse (a
     * {@code ?split} or a {@code ?timeout}, retired) compiles as it stands, refused where it runs, and no rule drops its
     * pass for it: a lone refused key is not inlined while the lone branch after it is, and the move after a refused
     * keyed branch is still cut. A lone member that changes machines is never inlined, a move anywhere in it, an
     * argument's code included: the branch's merge returns home, where an inlined move would leave the caller wherever
     * it moved. A designator, which names its places when the branch runs, is never inlined, nor does it drop the pass
     * when it names none. Each row: the chain % its compiled instructions % its answer, if it runs.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3}.branch?<=int{*}&split=part(count(),count())                           % start().branch()        %",
            "5.branch(<~?split=part> => plus(1)).branch(plus(2))                           % start().branch().plus() %",
            "5.branch(</a?split=part> => plus(1),</b> => plus(2)).move(<::c::>).plus(1)       % start().branch().cut()  %",
            "1.branch(<~> => move(<~::branch_away::>).plus(1))                                 % start().branch()        %",
            "5.branch(map(move(<~::branch_away::>).plus(1)))                                   % start().branch()        %",
            "5.branch(repeat(code=>move(<~::branch_away::>).plus(1),until=>loop()?>0))         % start().branch()        %",
            "5.branch(push(<~::branch_kid::>).plus(1))                                         % start().branch()        %",
            "5.branch(pop().plus(1))                                                      % start().branch()        %",
            "5.branch(<~?timeout=5> => plus(1)).branch(plus(2))                            % start().branch().plus() %",
            "{1,2}.branch?<=int{*}(<peer> => count()).branch(plus(2))                      % start().branch().plus() %",
            "1.branch(plus(2))                                                             % start().plus()          % 3",
    }, delimiter = '%')
    public void testWhatABranchCompilesTo(final String chain, final String compiled, final String answer) {
        AbstractMetatronTest.checkCodeRewrite(LOG, chain.trim(), compiled.trim(), null == answer ? null : answer.trim(), true);
    }

    /**
     * A DESIGNATOR NAMES ITS PLACES WHEN THE BRANCH RUNS: on a machine that answers on a socket and has connected no peer,
     * {@code <#>} names this machine alone, one home lane, and the branch compiles as it is written all the same, never
     * inlined as the one lane it names when it compiles.
     */
    @Test
    public void testADesignatorIsNeverInlined() {
        final fURI socket = f("ws://0.0.0.0:28557");
        Network.Helper.listen(Machine.current().network(), new Listener(CommonUtil.mutableMap(uri(ORIGIN), uri(socket)), LISTENER_TID, Machine.current().network()) {
            @Override
            protected void unbind() {
            }

            @Override
            public fURI protocol() {
                return f("test");
            }
        }, rec0());
        try {
            AbstractMetatronTest.checkCodeRewrite(LOG, "5.branch(<#> => plus(1))", "start().branch()", "6", true);
        } finally {
            Machine.current().network().unlisten(socket);
        }
    }

    /**
     * A DESIGNATOR NAMING NO PLACE IS NO LANE: with no peer connected, {@code <peer>} names nothing, so the branch runs
     * nothing and answers nothing, where a connected peer is a lane (the {@code <peer>} rows above).
     */
    @Test
    public void testADesignatorNamingNothingIsNoLane() {
        AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2}.branch?<=int{*}(<peer> => count())", "noobj");
    }

    @Test
    public void testEveryLaneIsAVirtualThread() {
        // the place's eval sees the lane it runs on: a virtual::T (introspectable at ~/sys/thread like any thread),
        // handed the program to ship as code, never as the value it computes here
        final AtomicReference<Obj> lane = new AtomicReference<>(noobj());
        final AtomicReference<Obj> shipped = new AtomicReference<>(noobj());
        connect("loop://probe", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, (lhs, inst) -> {
            lane.set(BootLoader.CURRENT_THREAD.get());
            shipped.set(lhs);
            return Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        })));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://probe> => plus(1))", "2");
            AbstractMetatronTest.checkEquality(LOG, uri(MACH_VIRTUAL_THREAD_TID), uri(lane.get().tid().basePath()), true);
            AbstractMetatronTest.checkEquality(LOG, bool(true), bool(shipped.get().isCode()), true);
            // A KEYED LANE IS A MOVE, ALREADY CUT: the place is shipped what a move to it ships, the lhs and the cut to
            // where in it the program runs (its root, as the key names no machine past the place's API)
            AbstractMetatronTest.checkEquality(LOG, Machine.parse("start(1).cut(<::>,plus(1))"), shipped.get(), true);
            // ... and the program is the cut's tail whole: a lane's own explain() runs where the lane runs, where in a
            // chain the stretch after a move ends before it, the return home
            Machine.Helper.evalAt(Machine.current(), () -> Machine.parse("1.branch(<loop://probe> => plus(1).explain())").apply(noobj()));
            AbstractMetatronTest.checkEquality(LOG, Machine.parse("start(1).cut(<::>,plus(1).explain())"), shipped.get(), true);
            // A LANE'S BUDGET RIDES ON ITS CUT'S TARGET (Marko, 2026-11-24), shipped on the cut the place runs, which
            // hands it to the head of the tail it compiles
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(move(<loop://probe?hop=0>).plus(1))", "2");
            AbstractMetatronTest.checkEquality(LOG, Machine.parse("start(1).cut(<::?hop=0>,plus(1))"), shipped.get(), true);
        } finally {
            Machine.current().network().drop(f("loop://probe"));
        }
    }

    @Test
    public void testATimeoutTimesItsLanes() {
        // the place answers after a little over a second: a timeout of one second gives up, a timeout of two answers
        connect("loop://slow", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, (lhs, inst) -> {
            CommonUtil.sleepThread(1200);
            return Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        })));
        try {
            // A TIMEOUT AROUND A BRANCH TIMES EVERY LANE (Marko, 2026-12-19: timeout() is the one timeout), a moved one
            // and a home one, and a timeout inside a lane keeps the earlier deadline of the two
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(<loop://slow> => plus(1)),second::1.0)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(<loop://slow> => plus(1)),second::20.0)", "2");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(<loop://slow> => timeout(plus(1),second::2.0)),second::1.0)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(move(<loop://slow>).plus(1),second::1.0)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(move(<loop://slow>).plus(1),second::2.0)", "2");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(move(<loop://slow>).plus(1)),second::1.0)", "<ERROR>");
            // A TIMEOUT IN A HOME LANE TIMES IT: it answers in time or fails
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => timeout(sleep(second::3.0),second::1.0))", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => timeout(sleep(second::3.0),second::5.0))", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(sleep(second::3.0)),second::1.0)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(sleep(second::3.0)),second::5.0)", "1");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(sleep(second::3.0),move(<loop://slow>).plus(1)),second::2.0)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(sleep(second::3.0),move(<loop://slow>).plus(1)),second::5.0)", "{1,2}");
            // ?timeout IS RETIRED: on a branch, a key or a move it is refused by name, never silently dropped
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://slow?timeout=20> => plus(1))", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch?timeout=20(<loop://slow> => plus(1))", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.move?timeout=20(<loop://slow>).plus(1)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~?timeout=5> => sleep(second::3.0))", "<ERROR>");
        } finally {
            Machine.current().network().drop(f("loop://slow"));
        }
    }

    /**
     * A WAIT LONGER THAN THE MACHINE'S FUTURE TIMEOUT (five seconds) IS A TIMEOUT'S (Marko, 2026-12-19): a timeout around
     * the branch gives every lane its time, and a timeout written in a lane, wherever in the lane it stands, gives that
     * lane its own: the merge waits as long as it may run, and the lane's thread runs under its deadline, so a place
     * that answers in six seconds answers a lane that waits ten, shipped or home, keyed or moved, and a home lane that
     * moves after its head, beside a lane at the place.
     */
    @Test
    public void testALongWaitIsATimeouts() {
        connect("loop://slower", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, (lhs, inst) -> {
            CommonUtil.sleepThread(6000);
            return Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        })));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://slower> => plus(1))", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(<loop://slower> => plus(1)),second::10.0)", "2");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://slower> => timeout(plus(1),second::10.0))", "2");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(timeout(move(<loop://slower>).plus(1),second::10.0),plus(2))", "{2,3}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(branch(<~> => sleep(second::6.0)),second::10.0)", "1");
            // a home key whose program starts with a move to another place is kept home by a cut that stays, and one whose
            // head names home stays bare: either way every timeout in the lane is in sight of its wait, wherever it stands
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => timeout(move(<loop://slower>).plus(1),second::10.0),<loop://slower> => timeout(plus(2),second::10.0))", "{2,3}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => move(<~>).timeout(move(<loop://slower>).plus(1),second::10.0),<loop://slower> => timeout(plus(2),second::10.0))", "{2,3}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => move(<::>).timeout(move(<loop://slower>).plus(1),second::10.0),<loop://slower> => timeout(plus(2),second::10.0))", "{2,3}");
            // a branch in the lane is timed by the timeouts in its own lanes, or by one around it
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => branch(<loop://slower> => timeout(plus(2),second::10.0)),<loop://slower> => timeout(plus(1),second::10.0))", "{3,2}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => timeout(branch(move(<loop://slower>).plus(2)),second::10.0),<loop://slower> => timeout(plus(1),second::10.0))", "{3,2}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => timeout(sleep(second::6.0),second::10.0),<loop://slower> => timeout(plus(1),second::10.0))", "{1,2}");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<~> => plus(1).timeout(move(<loop://slower>).plus(1),second::10.0),<loop://slower> => timeout(plus(2),second::10.0))", "{2}3");
        } finally {
            Machine.current().network().drop(f("loop://slower"));
        }
    }

    /**
     * A CODE THAT OUTLIVES ITS TIMEOUT IS STOPPED: the caller is told it failed and stays where it stood, as only a code
     * that answers in time persists its move, and the code is interrupted before it writes.
     */
    @Test
    public void testATimedOutRunIsStopped() {
        final Machine root = Machine.current();
        final Machine late = root.push(f("~::branch_late::"));
        Machine.current(root);
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(move(<~::branch_late::>).sleep(second::2.0).to(<~/branch/late>),second::1.0)", "<ERROR>");
            AbstractMetatronTest.checkEquality(LOG, uri(root.vid()), uri(Machine.current().vid()), true);
            CommonUtil.sleepThread(4000);
            Machine.Helper.evalAt(late, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/late>", "noobj");
                return noobj();
            });
            // the same run given the time it needs writes, so the write above was stopped, not missed
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(move(<~::branch_late::>).sleep(second::2.0).to(<~/branch/late>),second::5.0)", "1");
            Machine.Helper.evalAt(late, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/late>", "1");
                return noobj();
            });
        } finally {
            Machine.Helper.evalAt(late, () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    /**
     * A SUM'S LANES ARE TIMED AS A BRANCH'S ARE (2026-12-10): a cut whose place writes a sum runs a lane at each of its
     * terms, each lane waited on as long as a timeout around the cut has left, or as long as any timeout in the lane may
     * run and a second more, never the machine's five seconds alone, so a timeout later in the lane is in sight of its
     * wait.
     */
    @Test
    public void testASumsLanesAreTimedAsABranchsAre() {
        final Machine root = Machine.current();
        final List<Machine> pushed = List.of("~::sum_a::", "~::sum_b::", "~::sum_c::").stream()
                .map(location -> {
                    final Machine machine = root.push(f(location));
                    Machine.current(root);
                    return machine;
                })
                .toList();
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(move(<~::{sum_a,sum_b}::>).sleep(second::3.0),second::1.0)", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.timeout(move(<~::{sum_a,sum_b}::>).sleep(second::6.0),second::7.0)", "{2}1");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.move(<~::{sum_a,sum_b}::>).timeout(move(<::sum_c::>).sleep(second::6.0),second::10.0)", "{2}1");
            // ?timeout is retired: a move that states one is refused before any lane starts
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.move?timeout=7(<~::{sum_a,sum_b}::>).plus(1)", "<ERROR>");
        } finally {
            pushed.forEach(machine -> Machine.Helper.evalAt(machine, () -> Machine.current().pop()));
            Machine.current(root);
        }
    }

    /**
     * A LANE THE LAYOUT GAVE UP ON IS STOPPED: a lane with no timeout is waited the machine's five seconds, and one that
     * runs longer fails the layout and is stopped before its write, where the same lane in time writes. A partition's
     * lane runs on a thread of its own even here ({@code _} routes every obj down its one lane), and a timeout in the
     * lane times it (Marko, 2026-12-19: timeout() is the one timeout).
     */
    @Test
    public void testALaneTheBranchGaveUpOnIsStopped() {
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "3.partition(_ => sleep(second::7.0).to(</branch/given_up>))", "<ERROR>");
            CommonUtil.sleepThread(5000);
            AbstractMetatronTest.checkCodeParseApply(LOG, "*</branch/given_up>", "noobj");
            AbstractMetatronTest.checkCodeParseApply(LOG, "3.partition(_ => timeout(sleep(second::7.0).to(</branch/given_up>),second::10.0))", "3");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*</branch/given_up>", "3");
        } finally {
            Machine.write(f("/branch/given_up"), noobj());
        }
    }

    /**
     * A TARGET COMPUTED WHEN THE MOVE RUNS NAMES NO PLACE YET: a member headed by such a move is a home lane, handed the
     * whole lhs as every lane is, and its point is copies of what it moves.
     */
    @Test
    public void testAComputedTargetIsAHomeLane() {
        try {
            Machine.write(f("/branch/to"), uri(f("~")));
            AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2,3,4}.branch?<=int{*}(move{2}(*<~/branch/to>).count(),count())", "{8,4}");
        } finally {
            Machine.write(f("/branch/to"), noobj());
        }
    }

    /**
     * A DEAL'S LANES ARE NEVER SUMMED OR FACTORED: a partition's routes each take their own share, so two equal routes
     * are two shares, never one lane with their summed point, and a head they share stays in each, as run ahead of the
     * deal it would change what each lane is dealt (a member is hashed as it arrives, so a map run first would move it
     * to another lane). A branch's equal members are
     * like terms, as each is handed the whole lhs. Over east and west, 5 and 6 hash east and 1 to 4 west. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1,2,3,4,5,6}.partition(hash([<east>,<west>]) => {<east> => count(), <west> => count()})                     % {2,4}",
            "{1,2,3,4,5,6}.partition(hash([<east>,<west>]) => {<east> => plus(1).sum(), <west> => plus(1).count()})      % {13,4}",
            "{1,2,3,4,5,6}.partition(hash([<east>,<west>]) => {<east> => count{2}(), <west> => sum()})                    % {{2}2,10}",
            "{1,2,3}.branch?<=int{*}(count(),count())                                                                   % {2}3",
    }, delimiter = '%')
    public void testADealsLanesAreNeverSummed(final String mtron, final String answer) {
        AbstractMetatronTest.checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    @Test
    public void testAPathLaneRunsAtItsMachine() {
        // a path names a local machine: its lane is compiled and run there, so the lane's ~ is that machine's own. This
        // machine (<~>), a pushed machine and the root (</.>) are three lanes, each handed the whole lhs; a ?split on
        // them is refused (a deal is a partition's, whose labels run here); a path naming no machine is refused, and so
        // is a bare key, a path relative to this machine
        final Machine root = Machine.current();
        final Machine machine = root.push(f("~::branch_m::"));
        try {
            Machine.Helper.evalAt(root, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "7.branch(<::branch_m::> => to(<~/branch/lane>))", "7");
                AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2,3,4,5,6}.branch?dom=int{*}(<~> => count(), "
                        + "<::branch_m::> => count(), <::> => count())", "{3}6");
                AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2,3,4,5,6}.branch?dom=int{*}&split=part(<~> => count(), "
                        + "<::branch_m::> => count(), <::> => count())", "<ERROR>");
                AbstractMetatronTest.checkCodeParseApply(LOG, "{1,2,3,4,5,6}.branch?dom=int{*}(<~?split=part> => count(), "
                        + "<::branch_m::?split={2}part> => count())", "<ERROR>");
                AbstractMetatronTest.checkCodeParseApply(LOG, "7.branch(<::branch_none::> => plus(1))", "<ERROR>");
                AbstractMetatronTest.checkCodeParseApply(LOG, "7.branch(a => plus(1))", "<ERROR>");
                return noobj();
            });
            Machine.Helper.evalAt(machine, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/lane>", "7");
                // <~> is this machine wherever it stands: from the pushed machine its lane writes the machine's own ~;
                // <..> is the parent, so that lane writes the root's
                AbstractMetatronTest.checkCodeParseApply(LOG, "8.branch(<~> => to(<~/branch/here>))", "8");
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/here>", "8");
                AbstractMetatronTest.checkCodeParseApply(LOG, "9.branch(<~::..> => to(<~/branch/up>))", "9");
                return noobj();
            });
            Machine.Helper.evalAt(root, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*</branch/up>", "9");
                return noobj();
            });
        } finally {
            machine.pop();
            Machine.write(f("/branch/up"), noobj());
        }
    }

    /**
     * A HOST KEY'S MACHINE IS WHERE ITS LANE RUNS, past the API its peer was connected at: a keyed lane is a move, so
     * {@code <loop://left::branch_far::>} ships {@code move(<::branch_far::>)} ahead of the program and the place runs it
     * in that machine, whose {@code ~} the lane writes, as {@code move(<loop://left::branch_far::>)} does. A peer connected
     * at {@code loop://surf/mtron} answers there, its route an endpoint, never one of its machines, so a key or a move
     * naming the connect is received where the place's eval runs it, and {@code <loop://surf::branch_far::/mtron>} is its
     * {@code ::branch_far::}. A place's path is data, never a machine (phase 3 (b)). The places here are this server
     * (the loop client's eval runs what it is shipped at the root), so the lanes are received in the pushed {@code ::branch_far::}
     * or at the root.
     */
    @Test
    public void testAHostKeysMachineIsWhereItsLaneRuns() {
        final BiFunction<Obj, Inst, Obj> run = (lhs, inst) -> Network.Helper.boundary(Machine.root(), () -> lhs.apply(noobj()));
        connect("loop://left", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        connect("loop://surf/mtron", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID, run)));
        final Machine root = Machine.current();
        final Machine far = root.push(f("~::branch_far::"));
        Machine.current(root);
        // a peer whose eval stands in a machine of its own, as a ws peer stands in the machine that owns its route
        connect("loop://deep", rec(uri(EVAL_INST_TID), Network.Helper.override(EVAL_INST_TID,
                (lhs, inst) -> Network.Helper.boundary(far, () -> lhs.apply(noobj())))));
        try {
            AbstractMetatronTest.checkCodeParseApply(LOG, "9.branch(<loop://left::branch_far::> => to(<~/branch/far>))", "9");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/far>", "noobj");
            Machine.Helper.evalAt(far, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/far>", "9");
                return noobj();
            });
            AbstractMetatronTest.checkCodeParseApply(LOG, "6.move(<loop://left::branch_far::>).to(<~/branch/far>)", "6");
            Machine.Helper.evalAt(far, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/far>", "6");
                return noobj();
            });
            // A PEER IS ITS ROOT: a target that names no machine in the peer is received at its root, whatever machine the
            // peer's eval stands in (this one's stands in /branch_far), as a move to it is received
            AbstractMetatronTest.checkCodeParseApply(LOG, "7.move(<loop://deep>).to(<~/branch/deep>)", "7");
            AbstractMetatronTest.checkCodeParseApply(LOG, "8.branch(<loop://deep> => plus(0).to(<~/branch/deeper>))", "8");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/deep>", "7");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/deeper>", "8");
            Machine.Helper.evalAt(far, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/deep>", "noobj");
                return noobj();
            });
            // the connect's own address is the peer, not a machine in it named for its route
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.move(<loop://surf/mtron>).plus(1)", "2");
            AbstractMetatronTest.checkCodeParseApply(LOG, "1.branch(<loop://surf/mtron> => plus(1))", "2");
            AbstractMetatronTest.checkCodeParseApply(LOG, "5.branch(<loop://surf::branch_far::/mtron> => to(<~/branch/far>))", "5");
            Machine.Helper.evalAt(far, () -> {
                AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/far>", "5");
                return noobj();
            });
            AbstractMetatronTest.checkCodeParseApply(LOG, "*<~/branch/far>", "noobj");
        } finally {
            Machine.current().network().drop(f("loop://left"));
            Machine.current().network().drop(f("loop://surf/mtron"));
            Machine.current().network().drop(f("loop://deep"));
            Machine.Helper.evalAt(far, () -> Machine.current().pop());
            Machine.current(root);
            Machine.write(f("/branch/far"), noobj());
            Machine.write(f("/branch/deep"), noobj());
            Machine.write(f("/branch/deeper"), noobj());
        }
    }

    /**
     * THE MERGE IS A RETURN HOME (Marko, 2026-11-24): a member that moves runs from the machine the branch stands in,
     * and its cut persists only until the member is done, so the next member and whatever follows the branch read this
     * machine's {@code ~}, where {@code where} is 1, never the {@code 2} of {@code /branch_away} the member moved to. A
     * keyed lane runs on a thread of its own, which the caller never shares. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.branch(move(<~::branch_away::>).plus(1),*<~/branch/where>)                  % {6,1}",
            "5.branch(move(<~::branch_away::>).plus(1),plus(2)).map(*<~/branch/where>)     % {2}1",
            "5.branch(move(<~::branch_away::>).map(*<~/branch/where>),*<~/branch/where>)   % {2,1}",
            "5.branch?<=int{*}(move(<~::branch_away::>).plus(1),*<~/branch/where>)         % {6,1}",
            "5.branch(<~::branch_away::> => *<~/branch/where>,<~> => *<~/branch/where>)    % {2,1}",
            "5.branch(<~> => move(<~::branch_away::>).plus(1)).map(*<~/branch/where>)       % 1",
            "5.branch(map(move(<~::branch_away::>).plus(1))).map(*<~/branch/where>)        % 1",
            "5.branch(<~> => timeout(move(<~::branch_away::>).plus(1),second::5.0)).map(*<~/branch/where>) % 1",
    }, delimiter = '%')
    public void testTheMergeIsAReturnHome(final String mtron, final String answer) {
        final Machine root = Machine.current();
        final Machine away = root.push(f("~::branch_away::"));
        Machine.current(root);
        try {
            Machine.write(f("/branch/where"), jnt(1));
            Machine.Helper.evalAt(away, () -> Machine.write(f("~/branch/where"), jnt(2)));
            AbstractMetatronTest.checkCodeParseApply(LOG, mtron.trim(), answer.trim());
        } finally {
            Machine.Helper.evalAt(away, () -> Machine.current().pop());
            Machine.current(root);
            Machine.write(f("/branch/where"), noobj());
        }
    }
}
