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

package studio.phaseshift.metatron.isa.m.mach.type.thread;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;

import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.CURRENT_SYS;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

/*
 * mThread — the unified thread lifecycle contract.
 *
 * Both {@code AbstractThread} (and its subclasses {@code VirtualThread},
 * {@code CoreThread}) and {@code Computer} (a computing instance — the watchdog for the chip) share this
 * contract.  A thread is a callable object with a lifecycle: it can be started, paused, resumed, and
 * stopped, and its answer is its rhs. Stop, pause, resume and yield ASK: the thread changes its state when it does
 * what was asked (Marko, 2026-12-09).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface mThread extends Rec {

    public static final fURI CURRENT_SYS_THREAD = CURRENT_SYS.extend("thread");

    // ======================== Lifecycle ========================

    /**
     * Ask this thread to stop, for good: it ends at its next cycle boundary, or at once if it is parked, and its state
     * becomes STOP when it has. Any underlying Java thread is interrupted.
     */
    void stop();

    /**
     * Ask this thread to pause at its next cycle boundary: its state becomes PAUSE when it has. Refused if the thread
     * is stopped, and effective only for a thread with a next cycle (a looping thread, a computer).
     */
    void pause();

    /**
     * Ask a paused thread to run again: its state becomes RUN when it has woken. A pause asked and not yet answered is
     * withdrawn, so the thread does not park. No-op if no pause holds it.
     */
    void resume();

    /**
     * Ask this thread to pause and hand the turn to {@code partner}, which is resumed once this thread has paused.
     *
     * @param partner the thread that runs next
     */
    void yield(final mThread partner);

    // ======================== State ========================

    /**
     * @return the lifecycle state the thread itself acknowledged (RUN, PAUSE, or STOP)
     */
    Uri state();

    /**
     * @return how long the thread has run (a time::T): to now, or to its end once it has ended
     */
    Obj runtime();

    // ======================== Execution ========================

    /**
     * Start this thread on the given input and return it at once; {@link #await(long)} waits for its rhs. A computer
     * runs synchronously instead and returns what it computed.
     *
     * @param input the input object
     * @return this thread (a computer's answer, for a computer)
     */
    Obj apply(final Obj input);

    /**
     * Asynchronously call this thread with the given input.  Returns a
     * {@code FutureObj} immediately; the caller can block on
     * {@link FutureObj#get()} or {@link #await(long)} for completion.
     *
     * @param input the input object
     * @return a future that will hold the result
     */
    FutureObj<Obj> applyAsync(final Obj input);

    /**
     * Asynchronously call this thread with {@code noobj()} as input.
     * Convenience for {@code applyAsync(noobj())}.
     *
     * @return a future that will hold the result
     */
    default FutureObj<Obj> applyAsync() {
        return this.applyAsync(noobj());
    }

    // ======================== Await ========================

    /**
     * Block until this thread has stopped, then answer its rhs. Throws {@code MTronException} when {@code millis}
     * pass first, leaving the thread running.
     *
     * @param millis the most milliseconds to wait
     * @return the thread's rhs
     */
    Obj await(final long millis);

    /**
     * {@link #await(long)} for as long as the machine's tracer allows a future ({@code futureTimeoutMillis}).
     *
     * @return the thread's rhs
     */
    default Obj await() {
        return this.await(this.future().timeout());
    }

    // ======================== Source ========================

    /**
     * @return the Obj (thread) that spawned this thread, or noobj if none
     */
    Obj source();

    // ======================== Future ========================

    /**
     * @return the {@code FutureObj} backing this thread's result
     */
    FutureObj<Obj> future();
}
