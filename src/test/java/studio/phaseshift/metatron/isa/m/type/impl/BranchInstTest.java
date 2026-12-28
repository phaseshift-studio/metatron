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

package studio.phaseshift.metatron.isa.m.type.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.STOP;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The branch's merge ({@link BranchInst#await}): how it waits for the lanes it started.
 */
public class BranchInstTest extends AbstractMetatronTest {

    /**
     * THE MERGE HOLDS A LATE LANE'S FAILURE IN ITS PLACE AND STOPS IT, and goes on to await every lane after it: each lane
     * the merge gave up on answers its failure, is stopped, and does nothing after (its write never is received), so no lane
     * is left running.
     */
    @Test
    void testTheMergeStopsEveryLaneItGivesUpOn() throws Exception {
        final AtomicInteger wrote = new AtomicInteger();
        final List<BranchInst.Run> runs = Stream.of(1, 2).map(_ -> {
            final VirtualThread lane = VirtualThread.virtual(instLambda(_ -> {
                try {
                    Thread.sleep(10_000);
                    wrote.incrementAndGet();
                } catch (final InterruptedException e) {
                    // stopped: writes nothing
                }
                return noobj();
            }));
            lane.apply(noobj());
            return new BranchInst.Run(lane, 50L);
        }).toList();
        final List<Obj> answers = BranchInst.await(runs).stream().toList();
        assertEquals(2, answers.size(), () -> "every lane answers in its place: " + answers);
        assertTrue(answers.stream().allMatch(Obj::isFail), () -> "a lane the merge gave up on answers its failure: " + answers);
        assertTrue(runs.stream().allMatch(run -> run.thread().stopping()), "and is stopped");
        assertTrue(awaits(() -> runs.stream().allMatch(run -> uri(STOP).equals(run.thread().state())), 5_000),
                "so it ends");
        assertEquals(0, wrote.get(), "and nothing it would do after counts");
    }

    /**
     * A KEY NAMES HOME when it is {@code <~>} or {@code <//local>}, the current authority bare (ruling 22), whatever its
     * query: a machine part, data or a port names another place, as does any other host. Each row: the key % home.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "~                  % true",
            "~?hop=2            % true",
            "//local            % true",
            "//local?hop=2      % true",
            "//local::a::       % false",
            "//local/x          % false",
            "//local:8555       % false",
            "loop://local       % false",
            "//self             % false",
    }, delimiter = '%')
    void testAHomeKey(final String key, final boolean home) {
        checkEquality(LOG, bool(home), bool(BranchInst.home(f(key.trim()))), true);
    }
}
