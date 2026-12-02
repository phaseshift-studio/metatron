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

package studio.phaseshift.metatron.isa.m.sys.ui.console;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The console-free executor: code pushed on, answers pushed out.
 * A value unit answers as itself, a code unit answers as the started machine,
 * and a redirected unit goes on to its target — the console's join, detach and
 * display are not reachable from here.
 */
public class ExecutorTest extends AbstractMetatronTest {

    /**
     * Push one single-unit line, run its unit, and answer the answer
     * — reading a started machine's result when the answer is one.
     */
    private Obj answerOf(final String line) {
        final Executor executor = new Executor();
        executor.push(ObjmtronSerializer.parse(line));
        while (executor.ready())
            executor.step();
        final Obj answer = executor.results.pop().asRec().at(uri(OBJ));
        if (answer instanceof Computer mach)
            return get(mach.future());
        return answer;
    }

    /**
     * Join a started machine's future on the test thread.
     */
    private static Obj get(final FutureObj<Obj> future) {
        try {
            return future.get();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw MTronException.of("interrupted awaiting %s", future);
        } catch (final ExecutionException e) {
            throw MTronException.of(e);
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "7            % 7",             // a bare value shows as itself, not consumed
            "7.mult(6)    % 42",            // a code unit runs on a started machine
            "lst(1, 2, 3) % lst(1, 2, 3)"   // a bare instruction runs as its one segment
    }, delimiter = '%')
    void aPushedUnitAnswers(final String line, final String expected) {
        final Obj actual = this.answerOf(line);
        final Obj expectedObj = ObjmtronSerializer.parse(expected).apply(noobj());
        checkEquality(this.LOG, actual, expectedObj, true);
    }

    @Test
    void aRedirectedUnitGoesOnToItsTarget() {
        final Executor executor = new Executor();
        executor.input = instLambda((lhs, inst) -> str("redirected"));
        executor.push(ObjmtronSerializer.parse("7.mult(6)"));
        executor.step();
        final Obj answer = executor.results.pop().asRec().at(uri(OBJ));
        checkEquality(this.LOG, answer, str("redirected"), true);
        assertFalse(executor.ready(), "the unit was consumed by its target, not left queued for a machine");
    }

    @Test
    void answersComeOutInTheOrderUnitsWentIn() {
        final Executor executor = new Executor();
        executor.push(ObjmtronSerializer.parse("7.mult(6)"));
        executor.push(ObjmtronSerializer.parse("2.plus(3)"));
        assertTrue(executor.queue.count() >= 2, "each pushed line stands on the queue");
        executor.step();
        executor.step();
        final Obj first = executor.results.pop().asRec().at(uri(OBJ));
        final Obj second = executor.results.pop().asRec().at(uri(OBJ));
        checkEquality(this.LOG, get(((Computer) first).future()), jnt(42), true);
        checkEquality(this.LOG, get(((Computer) second).future()), jnt(5), true);
    }

    @Test
    void aDetachTurnDropsTheLineRemainder() {
        final Executor executor = new Executor();
        executor.push(ObjmtronSerializer.parse("7.mult(6)"));
        executor.push(ObjmtronSerializer.parse("2.plus(3)"));
        executor.step();
        executor.clear();
        assertFalse(executor.ready(), "the remainder of a detached line does not run");
    }
}
