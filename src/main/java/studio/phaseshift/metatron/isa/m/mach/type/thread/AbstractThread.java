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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MILLIS_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractThread extends MRec implements mThread, Closeable, NotDetachable {

    protected static Uri threadState(final Thread thread) {
        if (null == thread)
            return uri(STOP);
        final Thread.State state = thread.getState();
        if (state.equals(Thread.State.NEW) ||
                state.equals(Thread.State.RUNNABLE) ||
                state.equals(Thread.State.TERMINATED))
            return uri(STOP);
        if (state.equals(Thread.State.BLOCKED) ||
                state.equals(Thread.State.WAITING) ||
                state.equals(Thread.State.TIMED_WAITING))
            return uri(RUN);
        throw MTronException.of("unknown thread state: %s", state.name());
    }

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

    private Machine landedPerspective;

    /**
     * WHERE THIS THREAD ENDED. A frame of reference is per-thread, so work handed to a worker thread moves ITS
     * perspective and the caller's is untouched -- correct in general, and invisible to a session (a console, a
     * client) that persists between statements. The worker therefore PUBLISHES the machine it ended in, and a
     * caller that represents a continuing session adopts it.
     */
    public Machine landedPerspective() {
        return this.landedPerspective;
    }

    public void landedPerspective(final Machine machine) {
        this.landedPerspective = machine;
    }

    /**
     * Complete this thread's future with {@code result}, recording where the worker landed FIRST. The landing is
     * captured on the worker thread before the future is done, so a caller blocked in {@link FutureObj#get()} that
     * then reads {@link #landedPerspective()} observes the landing and never null — there is no race window. This
     * is the single completion point: a future this thread hands back is only ever done through here.
     */
    protected final void complete(final Obj result) {
        this.landedPerspective = Machine.current();
        this.future.setObj(result);
    }

    // ======================== Execution ========================

    /**
     * Non-blocking apply — submits to {@code ThreadExecutor} and returns
     * this thread immediately.  Use {@link #result()} or
     * {@link #applyAsync(Obj)}.{@code get()} to block for the result.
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
            this.jvm().put(uri(LHS), other);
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
        // the RESULT hand-off: a lazy auto (not the raw future) so the thread rec stays serializable and type-checkable
        // — reading it dereferences (`>>rhs`) and blocks on the future exactly once, at the gather. Its range is the
        // code's, any multiplicity: a thread that computes a stream answers the stream, not a range fail. The wait is
        // the thread's own timeout, a time::T read direct so it never fires (a bare number is millis, as loop's is)
        jvm.put(uri(RHS), auto_(instLambda("await", ALL.maybe(), ALL.maybeSome(), (_, _) -> this.future.get(
                this.jvm().containsKey(uri(TIMEOUT))
                        ? this.atDirect(uri(TIMEOUT)).as(MILLIS_TYPE).realValue().longValue()
                        : Machine.current().processor().tracer().futureTimeoutMillis()))).tryToInst());
        if (jvm.containsKey(uri(LHS)))
            this.applyAsync(this.at(uri(LHS)));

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

    /*@Override
    public AbstractThread clone() {
        return super.clone();
    }*/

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

    public Uri state() {
        return threadState(this.thread);
    }

    /**
     * @return the FutureObj for this thread's result
     */
    public FutureObj<Obj> future() {
        return this.future;
    }

    // ======================== Task (shared do-while loop) ========================

    /**
     * The Runnable executed by ThreadExecutor.  Evaluates {@code CODE} against
     * {@code LHS}, respecting the optional {@code LOOP} interval.  Subclasses
     * do not need to override this — the loop semantics are identical for
     * virtual and core threads.
     */
    public Runnable createTask() {
        return () -> {
            try {
                if (this.jvm().containsKey(uri(LOOP)) && this.at(LOOP).realValue() < 0.0d)
                    this.jvm().remove(uri(LOOP));
                do {
                    final Obj result = this.jvm().getOrDefault(uri(CODE), noobj()).apply(this.at(LHS));
                    this.jvm().put(uri(RESULT), result);
                    this.complete(result);
                    // A STOPPED LOOP BREAKS HERE, and says so. A thread that does not loop has made its one pass by
                    // now, so its stop is its end, not an interruption: a timeout's alarm stood down, a reader whose
                    // session hung up, a render loop shut down -- each would warn for ending as it was asked to
                    if (this.jvm().containsKey(uri(LOOP)) && (this.thread.isInterrupted() || this.at(STATE).equals(uri(STOP)))) {
                        if (!this.thread.isInterrupted())
                            this.thread.interrupt();
                        this.logger().warn("thread {{y}}interrupted{{X}} at %s",
                                LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
                        break;
                    }
                    if (this.at(STATE).equals(uri(PAUSE))) {
                        // THE YIELD IS READ, never written: at(key, value, MUTABLE) WRITES its value at the key and answers
                        // this thread, so at(YIELD, noobj(), MUTABLE) erased the partner and handed the pausing thread to
                        // the resolver, and no pause ever resumed its partner (Marko, 2026-12-02). An !* pointer fires here,
                        // so the partner arrives as the thread itself
                        final Obj yieldTo = this.at(YIELD);
                        if (!yieldTo.isNoObj()) {
                            try {
                                final AbstractThread partner = resolveYield(yieldTo);
                                if (null != partner)
                                    partner.resume();
                            } catch (final Exception e) {
                                this.logger().warn("unable to resume yield target: %s", e.getMessage());
                            }
                        }
                        synchronized (AbstractThread.this) {
                            while (this.at(STATE).equals(uri(PAUSE))) {
                                try {
                                    AbstractThread.this.wait();
                                } catch (final InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    break;
                                }
                            }
                        }
                    }
                    if (this.jvm().containsKey(uri(LOOP))) {
                        CommonUtil.sleepThread(this.at(LOOP).as(MILLIS_TYPE).realValue().intValue());
                    }
                } while (this.jvm().containsKey(uri(LOOP)));
            } catch (final Exception e) {
                if (null != this.thread && (null == e.getMessage() || !e.getMessage().contains("nterrupt"))) {
                    this.jvm().put(uri(RESULT), fail(e));
                    this.logger().error("thread execution failed: %s", e.getMessage());
                    // THE FUTURE IS COMPLETED WITH THE FAIL: a waiter must not outlive the thread it waits on.
                    // An uncompleted future turns a raised error into silence -- get() waits out its timeout and
                    // the fail::T never reaches the caller's catch.
                    if (null != this.future && !this.future.isDone()) {
                        this.landedPerspective = Machine.current();
                        this.future.setObj(fail(e));
                    }
                }
            } finally {
                this.stop();
                // a thread that ends without ever completing its future (interrupted, or stopped mid-loop)
                // cancels it, so a waiter raises rather than blocking on a result that is never coming
                if (null != this.future && !this.future.isDone())
                    this.future.cancel(false);
                synchronized (AbstractThread.this) {
                    this.ended = true;
                    AbstractThread.this.notifyAll();
                }
            }
        };
    }

    // ======================== Result access ========================

    public Obj result() {
        return this.at(RESULT);
    }

    public Obj result(final long timeout, final TimeUnit unit) {
        synchronized (this) {
            final long endTime = System.currentTimeMillis() + unit.toMillis(timeout);
            while (System.currentTimeMillis() < endTime) {
                if (this.jvm().getOrDefault(uri(STATE), noobj()).equals(uri(STOP))) {
                    return this.jvm().getOrDefault(uri(RESULT), noobj());
                }
                try {
                    final long waitTime = Math.min(10, endTime - System.currentTimeMillis());
                    if (waitTime > 0) {
                        this.wait(waitTime);
                    }
                } catch (final InterruptedException e) {
                    if (null != this.thread)
                        this.thread.interrupt();
                    throw MTronException.of("interrupted while waiting for result");
                }
            }
        }
        throw MTronException.of("result wait timeout for thread %s", this.vid());
    }

    // ======================== Lifecycle ========================

    @Override
    public void close() {
        boolean running = this.state().equals(uri(RUN));
        this.stop();
        if (!running)
            this.logger().debug("closing at %s", mathInstSet.nowDatetime());
    }

    public void stop() {
        synchronized (this) {
            this.jvm().put(uri(STATE), uri(STOP));
            if (!this.ended && null != this.thread && !this.thread.isInterrupted())
                this.thread.interrupt();
            this.notifyAll();
        }
    }

    /**
     * Pauses this thread after the current cycle completes.
     * No-op if state is already PAUSE or STOP.
     * Only effective for looping threads.
     */
    public void pause() {
        synchronized (this) {
            if (this.at(STATE).equals(uri(STOP))) {
                this.logger().warn("cannot pause a stopped thread");
                return;
            }
            if (!this.jvm().containsKey(uri(LOOP)) || this.at(LOOP).realValue() < 0.0d) {
                this.logger().warn("only looping threads can be paused");
                return;
            }
            this.jvm().put(uri(STATE), uri(PAUSE));
            this.notifyAll();
        }
    }

    /**
     * Resumes a paused thread.  No-op if state is RUN, warn if STOP.
     */
    public void resume() {
        synchronized (this) {
            if (this.at(STATE).equals(uri(RUN)))
                return;
            if (this.at(STATE).equals(uri(STOP))) {
                this.logger().warn("cannot resume a stopped thread");
                return;
            }
            this.jvm().put(uri(STATE), uri(RUN));
            this.notifyAll();
        }
    }

    /**
     * Resolves a yield pointer (auto-from or plain URI) to the target AbstractThread, or the partner itself, which an
     * auto-from pointer ({@code !*<…>}) is by the time at() answers it.
     */
    private static AbstractThread resolveYield(final Obj yieldObj) {
        if (yieldObj instanceof AbstractThread partner)
            return partner;
        if (yieldObj.isUri()) {
            final Obj resolved = Machine.read(yieldObj.uriValue().qLess());
            if (resolved instanceof AbstractThread t)
                return t;
        } else if (yieldObj.isInst()) {
            // auto-from pointer — apply it to resolve
            final Obj resolved = yieldObj.asInst().apply(noobj());
            if (resolved instanceof AbstractThread t)
                return t;
        }
        return null;
    }
}
