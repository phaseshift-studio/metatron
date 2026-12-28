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

package studio.phaseshift.metatron;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.TRACER;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_TRACER_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_SECOND_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.ui.console.CommandPalette;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

/**
 * THE TRACER IS THE PROCESSOR'S, IN THE TYPER'S FORM (Marko, 2026-11-10): its state is its rec at
 * {@code ~::proc/tracer/stack}, as the typer's is at {@code ~::compiler/process/typer/check}. There are two written forms of one
 * nested write, java and mtron; every trace point is off by default; and a pushed machine's processor carries a copy
 * of its parent's tracer, so the child traces as its parent did at the push and a later change stays on its side.
 */
public class TracerTest extends AbstractMetatronTest {

    @Test
    public void theTracerStateIsTheProcessorsStage() {
        // a machine of the test's own: the methods of a class share its root
        final Machine machine = Machine.current().push(f("~::tracing::"));
        try {
            assertTrue(Machine.read(MACH_TRACER_TID).isType(), "tracer::T lives at /m/mach/component/processor/tracer");
            assertFalse(Tracer.Helper.javaStack(), "java_stack is off by default");
            assertFalse(Tracer.Helper.mtronStack(), "and so is mtron_stack");

            // the java written form: one nested write into the tracer's state
            machine.processor().tracer().traces(Tracer.JAVA_STACK, true);
            assertTrue(Tracer.Helper.javaStack(), "the java write turns a trace point on");

            // the mtron written form: the same act through the space
            ObjmtronSerializer.parse("@~::proc/tracer/stack >>= [java_stack => false]")
                    .apply();
            assertFalse(Tracer.Helper.javaStack(), "the mtron write turns it off");

            Tracer.Helper.set(Tracer.MTRON_STACK, true);
            assertTrue(
                    Machine.read(f("~::proc/tracer/stack/mtron_stack")).boolValue(),
                    "the helper writes what the address reads");

            final Machine child = machine.push(f("~::kid::"));
            try {
                assertTrue(
                        Tracer.Helper.mtronStack(),
                        "a pushed machine's processor carries a copy of its parent's tracer");
                Tracer.Helper.set(Tracer.MTRON_STACK, false);
                assertFalse(Tracer.Helper.mtronStack(), "the child's write is the child's");
            } finally {
                child.pop();
            }
            assertTrue(Tracer.Helper.mtronStack(), "and never reaches the parent");
        } finally {
            machine.pop();
        }
    }

    /**
     * THE CONSOLE CYCLES THE TRACER THROUGH ITS FOUR STATES (Marko, 2026-11-10): mtron, java, java/mtron, and
     * nothing, as alt+t cycles the typer's check points.
     */
    @Test
    public void theConsoleCyclesTheTracersFourStates() {
        final Machine machine = Machine.current().push(f("~::cycling::"));
        try {
            final List<Set<fURI>> states = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                CommandPalette.cycleTracer();
                states.add(Tracer.Helper.enabled());
            }
            assertEquals(
                    List.of(
                            Set.of(Tracer.MTRON_STACK),
                            Set.of(Tracer.JAVA_STACK),
                            Set.of(Tracer.MTRON_STACK, Tracer.JAVA_STACK),
                            Set.of()),
                    states,
                    "mtron, java, java/mtron, nothing");
        } finally {
            machine.pop();
        }
    }

    /**
     * A TIMED CUT'S DEADLINE GOVERNS THE FUTURES IN ITS RUN (Marko, 2026-12-11: "have the cut pass its deadline down to
     * transport"): inside it, a future may be waited on for the time the cut has left, longer than the setting as well as
     * shorter, and a thread the run starts keeps the deadline (ThreadExecutor). Outside it, the setting answers.
     */
    @Test
    public void aTimedCutsDeadlineGovernsTheFuturesInItsRun() {
        final Tracer tracer = Machine.current().processor().tracer();
        final int setting = tracer.futureTimeoutMillis();
        final long deadline = System.currentTimeMillis() + 60_000L;
        final int inside = ScopedValue.where(Tracer.Helper.DEADLINE, deadline).call(tracer::futureTimeoutMillis);
        checkEquality(LOG, bool(true), bool(50_000 < inside && inside <= 60_000), true);
        final VirtualThread lane = VirtualThread.virtual(instLambda((lhs, inst) ->
                jnt(Machine.current().processor().tracer().futureTimeoutMillis())));
        ScopedValue.where(Tracer.Helper.DEADLINE, deadline).run(() -> lane.apply(noobj()));
        final long seen = lane.await(10_000L).intValue();
        checkEquality(LOG, bool(true), bool(50_000 < seen && seen <= 60_000), true);
        checkEquality(LOG, jnt(setting), jnt(tracer.futureTimeoutMillis()), true);
    }

    /**
     * THE FUTURE TIMEOUT IS READ IN THE UNIT IT NAMES, AND READING IT WRITES NOTHING (Marko, 2026-12-19: a harvested
     * peer's {@code second::120.0} waited 120 ms). This VM mounts no /m/math, as a harvested peer mounts none, where a
     * time converted through its type is relabeled, never converted, and the relabeled clone was saved over the
     * setting: {@code second::2.0} is 2000 ms, and the setting still names seconds once it has been read.
     */
    @Test
    public void aFutureTimeoutIsReadInTheUnitItNames() {
        final Tracer tracer = Machine.current().processor().tracer();
        final int setting = tracer.futureTimeoutMillis();
        final fURI slot = f(TRACER).extend(Tracer.Helper.TIMEOUT_FUTURE);
        Machine.current().processor().at(slot, real(2.0, MATH_SECOND_TID, null), Poly.MUTABLE);
        try {
            checkEquality(LOG, jnt(2000), jnt(tracer.futureTimeoutMillis()), true);
            checkEquality(LOG, uri(MATH_SECOND_TID), uri(Machine.current().processor().at(slot).tid().basePath()), true);
        } finally {
            tracer.futureTimeoutMillis(setting);
        }
    }

    @Test
    public void eachComputerRunSnapshotsItsMachinesHaltLimit() {
        final Machine machine = Machine.current().push(f("~::cachelimit::"));
        try {
            final fURI setting = f(TRACER).extend(Tracer.Helper.FAIL_HALT);
            final var code = MCode.of(List.of(instLambda(input -> {
                final long before = Tracer.Helper.failHalt();
                machine.processor().at(setting, jnt(before + 1), Poly.MUTABLE);
                return jnt(Tracer.Helper.failHalt());
            })));
            machine.processor().at(setting, jnt(4), Poly.MUTABLE);
            checkEquality(LOG, jnt(4), machine.processor().apply(code).apply(jnt(1)), true);
            checkEquality(LOG, jnt(5), machine.processor().apply(code).apply(jnt(1)), true);
        } finally {
            machine.pop();
        }
    }

    /**
     * A RUN HALTS ONCE ITS FAIL COUNT PASSES THE TRACER'S fail/halt (Marko, 2026-12-21: "halt is a processor concept"),
     * 10 by default. The halted run answers the fails it counted, each once however many steps it traversed, closed by the
     * fail that names the count and the setting; a count equal to the setting does not halt. It answered "machine
     * failed / infinite fail-loop detected" alone, and its fails were dropped.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "2 % {1,2,3,4,5}.map(throw('bad')).count()   % {fail{3}::['bad'],fail::['fail count forcing machine halt: 3 > 2']}",
            "2 % {1,2,3}.map(throw('bad'));              % {fail{3}::['bad'],fail::['fail count forcing machine halt: 3 > 2']}",
            "2 % {1,2}.map(throw('bad'));                % fail{2}::['bad']",
            "2 % 1.map(throw('bad')).plus(1).plus(1);    % {fail::['bad'],fail::['fail count forcing machine halt: 3 > 2']}",
    }, delimiter = '%')
    public void aRunHaltsOnceItsFailCountPassesFailHalt(final long halt, final String code, final String expected) {
        final Machine machine = Machine.current().push(f("~::halting::"));
        try {
            checkEquality(LOG, jnt(10), jnt(Tracer.Helper.failHalt()), true);
            machine.processor().at(f(TRACER).extend(Tracer.Helper.FAIL_HALT), jnt(halt), Poly.MUTABLE);
            checkEquality(LOG, jnt(halt), jnt(Tracer.Helper.failHalt()), true);
            checkEquality(LOG, ObjmtronSerializer.parse(expected), Machine.evaluate(code), true);
        } finally {
            machine.pop();
        }
    }
}
