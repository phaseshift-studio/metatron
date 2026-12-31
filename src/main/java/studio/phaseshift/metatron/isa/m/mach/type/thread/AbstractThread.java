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

import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.algebra.Scale;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.type.NotDetachable;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.io.Closeable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_MILLIS_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.millis;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractThread extends MRec implements mThread, Closeable, NotDetachable {

    protected Thread thread;
    /**
     * THE TASK HAS ENDED, and the Java thread that ran it is no longer this thread's: a core thread's is a pooled one,
     * which takes up other work, so a stop that comes later must interrupt nothing. Guarded by this thread's monitor.
     */
    private boolean ended = false;
    /**
     * A NAMED THREAD was made with its vid (main, console_statusline, supervisor_thread, a virtual::T made at an
     * address), where any other minted a fresh ~/sys/thread/<id>: fixed when the thread is made, so a minted thread
     * later written elsewhere stays minted. The executor's history never drops a named thread, so the named ones it
     * keeps grow with the consoles and supervised levels that name them.
     */
    private final boolean named;
    protected final FutureObj<Obj> future = new FutureObj<>();

    private Machine receivedPerspective;
    /**
     * WHAT THE THREAD IS DOING, as the thread itself says (Marko, 2026-12-09): run once it is started, pause once it has
     * parked at a cycle boundary, run again once it wakes, and stop once its task has ended (and before it ever starts).
     * stop(), pause(), resume() and yield() only ask; the thread changes its state when it does what was asked. No rec
     * field holds it, so no write steers the thread.
     */
    private volatile Uri state = uri(STOP);
    /**
     * A STOP WAS ASKED, for good: the thread ends at its next cycle boundary, or at once if it is parked. Owner loops
     * read it on every pass, as a pass may swallow the stop's interrupt.
     */
    private volatile boolean stopping = false;
    /**
     * A PAUSE IS ASKED, until a resume: the thread parks at its next cycle boundary, and stays parked while it holds.
     */
    private volatile boolean pausing = false;
    /**
     * WHOM A YIELD HANDS THE TURN TO: resumed once this thread has parked, not before. Guarded by this thread's monitor.
     */
    private mThread partner = null;
    /**
     * WHEN THE TASK ENDED (epoch millis), 0 while it has not: runtime() stops counting there.
     */
    private volatile long endMillis = 0L;
    /**
     * WHAT THE THREAD RUNS ON, the obj it was applied to: no rec field, so a rec that carries one starts nothing.
     */
    protected Obj lhs = noobj();

    /**
     * WHERE THIS THREAD ENDED. A frame of reference is per-thread, so work handed to a worker thread moves ITS
     * perspective and the caller's is untouched -- correct in general, and invisible to a session (a console, a
     * client) that persists between statements. The worker therefore PUBLISHES the machine it ended in, and a
     * caller that represents a continuing session adopts it.
     */
    public Machine receivedPerspective() {
        return this.receivedPerspective;
    }

    public void receivedPerspective(final Machine machine) {
        this.receivedPerspective = machine;
    }

    /**
     * Complete this thread's future with {@code result}, recording where the worker was received FIRST. The arrival is
     * captured on the worker thread before the future is done, so a caller blocked in {@link FutureObj#get()} that
     * then reads {@link #receivedPerspective()} observes the arrival and never null — there is no race window. This
     * is the single completion point: a future this thread hands back is only ever done through here.
     */
    protected final void complete(final Obj result) {
        this.receivedPerspective = Machine.current();
        this.future.setObj(result);
    }

    // ======================== Execution ========================

    /**
     * Non-blocking apply — submits to {@code ThreadExecutor} and returns
     * this thread immediately.  Use {@link #await(long)} to block for its rhs.
     *
     * <p>Subclasses with truly synchronous execution (e.g.
     * {@code SwarmProcessor}) override this to run inline and return the
     * result directly.</p>
     */
    @Override
    public Obj apply(final Obj other) {
        this.applyAsync(other);
        return this;
    }

    /**
     * Asynchronous apply — submits to {@code ThreadExecutor} and returns
     * the future immediately.
     */
    @Override
    public FutureObj<Obj> applyAsync(final Obj other) {
        synchronized (this) {
            if (null != this.thread && this.thread.getState() != Thread.State.NEW) {
                this.logger().warn("thread currently running, ignoring %s", other);
                return this.future;
            }
            this.lhs = other;
            ThreadExecutor.instance().execute(this);
        }
        return this.future;
    }

    public AbstractThread(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, null == vid ? CommonUtil.mintShortUUID(CURRENT_SYS_THREAD, true) : vid);
        this.named = null != vid;
        this.thread = null;
        if (!jvm.containsKey(uri(SOURCE))) {
            final AbstractThread parent = BootLoader.CURRENT_THREAD.get();
            if (null != parent && null != parent.vid())
                jvm.put(uri(SOURCE), auto_from_(parent.vid()).tryToInst());
        }
    }

    protected AbstractThread() {
        // no-arg for clone (bypasses objCheckAndSave)
        this.named = false;
    }

    /**
     * whether the executor's history keeps this thread for good: it was made with its vid
     */
    public boolean named() {
        return this.named;
    }

    /**
     * whether this thread minted its vid, ~/sys/thread/<id>: its record there is its own, so the executor deletes it,
     * and its doc, once the thread leaves the history
     */
    public final boolean minted() {
        return !this.named;
    }

    // ======================== The rec ========================

    /**
     * A THREAD'S REC IS WRITTEN WHOLE (2026-12-25): its carrier writes {@code rhs} as a cycle ends while another thread
     * reads the rec (a stop's range check tests the thread against thread::T, field by field), and a map edited under its
     * reader tore: a key the type requires went missing mid-resize, and the stop answered a range mismatch. A write
     * replaces the map under the thread's monitor, so a reader holds a map no one edits; a noobj removes the key.
     */
    public final void field(final Obj key, final Obj value) {
        synchronized (this) {
            final Map<Obj, Obj> fields = new LinkedHashMap<>(super.jvm());
            if (value.isNoObj()) fields.remove(key);
            else fields.put(key, value);
            this.jvm = fields;
        }
    }

    @Override
    public Map<Obj, Obj> jvm() {
        synchronized (this) {
            return super.jvm();
        }
    }

    // ======================== Cloning ========================

    /**
     * Threads are not cloneable — the 3-arg clone returns {@code this}.
     * Subclasses that need a real clone (e.g. {@code SwarmProcessor})
     * override this.
     */
    @Override
    public AbstractThread clone(final Object jvm, final fURI tid, final fURI vid) {
        return this;
    }

    /**
     * Set by {@code ThreadExecutor} before the task begins executing.
     */
    public void setJavaThread(final Thread thread) {
        this.thread = thread;
    }

    /**
     * The Java thread this thread's task runs on: null until it starts, and null again once it has ended. A core
     * thread's is set by the pooled thread that takes it up, and that thread marks the end, so only it is sure to see
     * either at once -- which is what "am I this thread?" asks.
     */
    public Thread javaThread() {
        return this.ended ? null : this.thread;
    }

    /**
     * @return the URI vid of the Obj that spawned this thread, or empty uri if unset
     */
    public Obj source() {
        return this.jvm().getOrDefault(uri(SOURCE), noobj());
    }

    /**
     * @return the vid of the obj that spawned this thread, or empty if unset: the thread it was started on, unless its
     * rec named another (an analyzer's publication names its analyzer)
     */
    public Optional<fURI> sourceVid() {
        return Obj.Helper.getAutoPointer(this.source());
    }

    /**
     * @return what the thread is doing, as it says: run, pause or stop. Never the Java thread's scheduler state: a
     * stopped thread's worker still files it in the executor's history, and a worker BLOCKED there for a moment read
     * run for a thread whose rhs was in
     */
    public Uri state() {
        return this.state;
    }

    /**
     * @return whether a stop was asked: a loop that works for this thread's owner reads it on every pass
     */
    public boolean stopping() {
        return this.stopping;
    }

    /**
     * @return whether a pause is asked: a computer reads it between monad steps
     */
    protected boolean pausing() {
        return this.pausing;
    }

    /**
     * @return whether this thread has a next cycle to pause before: a looping thread has (a computer has its next monad
     * step, so it overrides this)
     */
    protected boolean pausable() {
        return this.jvm().containsKey(uri(LOOP)) && this.at(LOOP).realValue() >= 0.0d;
    }

    /**
     * @return the FutureObj for this thread's result
     */
    public FutureObj<Obj> future() {
        return this.future;
    }

    // ======================== Task (shared do-while loop) ========================

    /**
     * The Runnable executed by ThreadExecutor: the one lifecycle every thread runs, a computer's too. Making it starts
     * the thread, so its state is run from here (the executor makes it as it submits the thread). Each cycle applies
     * {@link #cycle(Obj)} to the thread's lhs and writes the answer at {@code rhs}; with a {@code loop}, the cycles
     * repeat that far apart. Between cycles the thread does what was asked: a stop ends it, a pause parks it
     * ({@link #park()}). Its end, however it comes, is acknowledged last: its state becomes stop.
     */
    public final Runnable createTask() {
        this.state = uri(RUN);
        return () -> {
            try {
                if (this.jvm().containsKey(uri(LOOP)) && this.at(LOOP).realValue() < 0.0d)
                    this.field(uri(LOOP), noobj());
                while (true) {
                    final Obj rhs = this.cycle();
                    this.field(uri(RHS), rhs);
                    this.complete(rhs);
                    if (!this.jvm().containsKey(uri(LOOP)))
                        break;
                    this.rest((long) millis(this.at(LOOP)));
                    if (this.stopping || this.thread.isInterrupted() || !this.park())
                        break;
                }
                // A STOPPED LOOP SAYS SO. A thread that does not loop has made its one pass by now, so its stop is its
                // end, not an interruption: a timeout's alarm stood down, a reader whose session hung up, a render loop
                // shut down -- each would warn for ending as it was asked to
                if (this.jvm().containsKey(uri(LOOP)) && (this.stopping || this.thread.isInterrupted())) {
                    if (!this.thread.isInterrupted())
                        this.thread.interrupt();
                    this.logger().warn("thread {{y}}interrupted{{X}} at %s",
                            LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
                }
            } catch (final Exception e) {
                if (null != this.thread && (null == e.getMessage() || !e.getMessage().contains("nterrupt"))) {
                    this.field(uri(RHS), fail(e));
                    this.logger().error("thread execution failed: %s", e.getMessage());
                    // THE FUTURE IS COMPLETED WITH THE FAIL: a waiter must not outlive the thread it waits on.
                    // An uncompleted future turns a raised error into silence -- get() waits out its timeout and
                    // the fail::T never reaches the caller's catch.
                    if (null != this.future && !this.future.isDone()) {
                        this.receivedPerspective = Machine.current();
                        this.future.setObj(fail(e));
                    }
                }
            } finally {
                // a thread that ends without ever completing its future (interrupted, or stopped mid-loop)
                // cancels it, so a waiter raises rather than blocking on a result that is never coming
                if (null != this.future && !this.future.isDone())
                    this.future.cancel(false);
                // THE END IS ACKNOWLEDGED LAST: whoever waits for the stop finds the rhs final and the future settled
                synchronized (AbstractThread.this) {
                    this.endMillis = System.currentTimeMillis();
                    this.ended = true;
                    this.state = uri(STOP);
                    AbstractThread.this.notifyAll();
                }
            }
        };
    }

    /**
     * THE REST BETWEEN CYCLES, the loop's delay: it ends early when a pause, a yield or a stop is asked, so the thread
     * answers at once, and on the stop's interrupt, as the stop it is (no failure, and the rhs stays the last cycle's).
     */
    private void rest(final long millis) {
        synchronized (this) {
            final long deadline = System.currentTimeMillis() + millis;
            try {
                long wait = millis;
                while (!this.stopping && !this.pausing && 0L < wait) {
                    this.wait(wait);
                    wait = deadline - System.currentTimeMillis();
                }
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * ONE CYCLE of this thread's work: its code applied to its lhs. A computer's cycle is a run of its code.
     */
    protected Obj cycle() {
        return this.jvm().getOrDefault(uri(CODE), noobj()).apply(this.lhs);
    }

    /**
     * THE THREAD PAUSES HERE, at a boundary of its work, when a pause is asked: its state becomes pause, the partner a
     * yield named is resumed (the turn passes once this thread has paused, not before), and it waits for a resume or a
     * stop. Waking, its state is what it was before. A computer parks between monad steps.
     *
     * @return whether the thread works on: false once a stop is asked, or its carrier is interrupted
     */
    protected final boolean park() {
        final Uri before;
        final mThread turn;
        synchronized (this) {
            if (this.stopping || !this.pausing)
                return !this.stopping;
            before = this.state;
            this.state = uri(PAUSE);
            turn = this.partner;
            this.partner = null;
            this.notifyAll();
        }
        if (null != turn)
            turn.resume();
        synchronized (this) {
            try {
                while (this.pausing && !this.stopping)
                    this.wait();
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                this.state = before;
                this.notifyAll();
            }
            return !this.stopping && !Thread.currentThread().isInterrupted();
        }
    }

    // ======================== Await ========================

    /**
     * Waits until this thread has stopped, its task ended, then answers its rhs; a thread never started has stopped
     * already. Throws when {@code millis} pass first, which leaves the thread running, and when the waiter is
     * interrupted, which interrupts the thread's carrier too.
     */
    public Obj await(final long millis) {
        synchronized (this) {
            final long deadline = System.currentTimeMillis() + millis;
            while (!uri(STOP).equals(this.state)) {
                final long wait = deadline - System.currentTimeMillis();
                if (0L >= wait)
                    throw MTronException.of("await timed out after %d ms for thread %s", millis, this.vid());
                try {
                    this.wait(wait);
                } catch (final InterruptedException e) {
                    if (null != this.thread)
                        this.thread.interrupt();
                    throw MTronException.of("interrupted while awaiting thread %s", this.vid());
                }
            }
            // A THREAD THAT ENDED WITHOUT ANSWERING (interrupted, or stopped mid-cycle) canceled its future: the waiter
            // raises, as it would have on the future, rather than take a stale rhs for the answer
            if (this.future.isCancelled())
                throw MTronException.of("thread %s stopped before it answered", this.vid());
            return this.jvm().getOrDefault(uri(RHS), noobj());
        }
    }

    /**
     * @return how long this thread has run: from its start (its rec's time) to now, or to its end once it has ended,
     * and zero before it starts
     */
    public Obj runtime() {
        if (!this.jvm().containsKey(uri(TIME)))
            return real(0.0d, MATH_MILLIS_TID, null);
        final long end = 0L == this.endMillis ? System.currentTimeMillis() : this.endMillis;
        return Scale.normalize(
                real((double) end - mathInstSet.datetimeToMillis(this.at(TIME)), MATH_MILLIS_TID, null));
    }

    // ======================== Lifecycle ========================

    @Override
    public void close() {
        boolean running = this.state().equals(uri(RUN));
        this.stop();
        if (!running)
            this.logger().debug("closing at %s", mathInstSet.nowDatetime());
    }

    /**
     * Asks this thread to stop, for good: it ends at its next cycle boundary, or at once if it is parked, and its state
     * becomes stop when it has. Its carrier is interrupted, so a wait in its work ends too.
     */
    public void stop() {
        synchronized (this) {
            this.stopping = true;
            if (!this.ended && null != this.thread && !this.thread.isInterrupted())
                this.thread.interrupt();
            this.notifyAll();
        }
    }

    /**
     * Asks this thread to pause: it parks at its next cycle boundary, and its state becomes pause when it has. Refused
     * with a warning once it is stopped or asked to stop, or when it has no next cycle to pause before.
     */
    public void pause() {
        synchronized (this) {
            if (this.stopping || this.ended) {
                this.logger().warn("cannot pause a stopped thread");
                return;
            }
            if (!this.pausable()) {
                this.logger().warn("only looping threads can be paused");
                return;
            }
            this.pausing = true;
            this.notifyAll();
        }
    }

    /**
     * Asks a paused thread to run again: it wakes, and its state becomes run when it has. A no-op on a thread no pause
     * holds; refused with a warning once it is stopped or asked to stop.
     */
    public void resume() {
        synchronized (this) {
            if (this.stopping || this.ended) {
                this.logger().warn("cannot resume a stopped thread");
                return;
            }
            this.pausing = false;
            this.partner = null;
            this.notifyAll();
        }
    }

    /**
     * Asks this thread to pause and hand the turn to {@code partner}: the partner is resumed once this thread has
     * parked, not before (at once, when it is parked already). Refused as a pause is.
     */
    public void yield(final mThread partner) {
        final boolean parked;
        synchronized (this) {
            if (this.stopping || this.ended) {
                this.logger().warn("cannot yield from a stopped thread");
                return;
            }
            if (!this.pausable()) {
                this.logger().warn("only looping threads can yield");
                return;
            }
            this.pausing = true;
            parked = uri(PAUSE).equals(this.state);
            if (!parked)
                this.partner = partner;
            this.notifyAll();
        }
        if (parked)
            partner.resume();
    }
}
