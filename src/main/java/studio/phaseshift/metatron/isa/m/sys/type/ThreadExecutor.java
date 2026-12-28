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

package studio.phaseshift.metatron.isa.m.sys.type;

import org.jspecify.annotations.NonNull;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.CoreThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.type.impl.FIFOLst;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * ThreadExecutor — single funnel for all metatron threading, one for the whole server.
 *
 * Exposes threads as mtron-queryable Rec fields rather than hidden Java maps:
 *
 *   /sys/thread/executor        ThreadExecutor rec
 *   /sys/thread/executor/run    Lst of the running threads
 *   /sys/thread/executor/stop   Lst of the ended threads: the newest HISTORY, and every named one
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ThreadExecutor extends AbstractExecutorService implements Rec {

    private volatile static ThreadExecutor EXECUTOR;

    /**
     * how many ended threads, of those not named, {@code stop} keeps listed (Marko, 2026-11-25)
     */
    public static final int HISTORY = 100;

    private fURI vid;
    private final ExecutorService service;
    private boolean running = true;
    private final FIFOLst stopped = new FIFOLst(HISTORY);

    /**
     * The jvm map — every entry is mtron-accessible via the Rec interface.
     * {@code run} and {@code stop} are thread-safe Lsts of currently-executing
     * and ended threads, respectively; {@code stop} is a bounded history.
     */
    public final Map<Obj, Obj> map;

    private static final Supplier<ThreadExecutor> THREAD_POOL_SUPPLIER = () -> {
        return new ThreadExecutor(Executors.newCachedThreadPool(r -> new Thread(r, "metatron-" + Thread.currentThread().getId())), f("/sys/thread/executor"));
    };

    public ThreadExecutor(final ExecutorService service, final fURI vid) {
        this.service = service;
        this.vid = vid;
        this.map = new ConcurrentHashMap<>();
        this.map.put(uri(RUN), lst(new CopyOnWriteArrayList<>()));
        this.map.put(uri(STOP), this.stopped);
    }

    // ======================== Rec interface ========================

    public static ThreadExecutor instance() {
        if (null == EXECUTOR || EXECUTOR.isShutdown())
            EXECUTOR = THREAD_POOL_SUPPLIER.get();
        return EXECUTOR;
    }

    public Rec summary() {
        return rec(uri(RUN), jnt(this.at(RUN).asPoly().count()), uri(STOP), jnt(this.at(STOP).asPoly().count()));
    }

    @Override
    public fURI vid() {
        return this.vid;
    }

    @Override
    public fURI tid() {
        return machInstSet.THREAD_EXECUTOR_TID;
    }

    @Override
    public Rec clone(final Object jvm, final fURI tid, final fURI vid) {
        return this;
    }

    @Override
    public Map<Obj, Obj> jvm() {
        return this.map;
    }

    @Override
    public Rec self(final Object jvm, final fURI tid, final fURI vid) {
        return this;
    }

    @Override
    public String toString() {
        return Obj.Helper.objToString(this);
    }

    // ======================== ExecutorService delegation ========================

    @Override
    public void shutdown() {
        this.running = false;
        this.service.shutdown();
    }

    @Override
    public @NonNull List<Runnable> shutdownNow() {
        this.running = false;
        return this.service.shutdownNow();
    }

    @Override
    public boolean isShutdown() {
        return !this.running;
    }

    @Override
    public boolean isTerminated() {
        return !this.running;
    }

    @Override
    public boolean awaitTermination(long timeout, @NonNull TimeUnit unit) throws InterruptedException {
        return false;
    }

    /**
     * Intercepts {@code Runnable} submissions (e.g. from 3rd-party libraries) and
     * wraps them in a one-shot {@link CoreThread} so they gain full metatron
     * visibility: a VID, lifecycle tracking, and exposure through
     * {@code &#42;/sys/thread/executor/run} / {@code &#42;/sys/thread/executor/stop}.
     */
    @Override
    public void execute(@NonNull Runnable command) {
        final String name = (command instanceof Thread) ? ((Thread) command).getName() : "metatron-thread";
        final CoreThread wrapper = CoreThread.core(instLambda((lhs, inst) -> {
            command.run();
            return noobj();
        }));
        docWrap(wrapper, name);
        this.execute(wrapper);
    }

    // ======================== Metatron-aware thread execution ========================

    /**
     * Execute a metatron {@code AbstractThread} through this executor: its start time is recorded, it is added to the
     * {@code run} list, and making its task starts it (its state is run from then on, see
     * {@link AbstractThread#createTask()}); on completion it moves to {@code stop}, which keeps the newest
     * {@link #HISTORY} ended threads and every named one.
     * Both lists are exposed via the Rec jvm for mtron URI queries.
     */
    public void execute(final AbstractThread thread) {
        this.execute(thread, Tracer.Helper.DEADLINE.isBound() ? Tracer.Helper.DEADLINE.get() : null);
    }

    /** Execute with the given request deadline, or without one for a machine-owned background thread. */
    public void execute(final AbstractThread thread, final Long deadline) {
        final Lst run = this.at(uri(RUN)).asLst();
        thread.field(uri(TIME), mathInstSet.nowDatetime());
        final Inst pointer = auto_from_(thread.vid()).tryToInst().as();
        run.lstValue().add(pointer);
        final Runnable task = thread.createTask();
        final Runnable wrapped = () -> {
            final AbstractThread previous = BootLoader.CURRENT_THREAD.get();
            BootLoader.CURRENT_THREAD.set(thread);
            try {
                task.run();
            } finally {
                BootLoader.CURRENT_THREAD.set(previous);
                run.lstValue().remove(pointer);
                // THE HISTORY IS BOUNDED (Marko, 2026-11-25): stop keeps the newest HISTORY ended threads and every named
                // one. A dropped thread that minted its vid is deleted there, and so is its doc, which holds the thread
                // (docWrap): the record alone frees nothing. A computer's record is its processor's, kept or dropped there
                for (final Obj dropped : this.stopped.offer(pointer, thread.named()))
                    Obj.Helper.getAutoPointer(dropped).ifPresent(address -> {
                        try {
                            if (Machine.read(address) instanceof AbstractThread ended && ended.minted()) {
                                final Obj deleted = Machine.write(address, noobj());
                                if (deleted.isFail())
                                    this.logger().debug("unable to delete the record of %s: %s", address, deleted);
                                QCollection.docDrop(address);
                            }
                        } catch (final Exception e) {
                            this.logger().debug("unable to delete the record of %s: %s", address, e.getMessage());
                        }
                    });
            }
        };

        // A FRAME OF REFERENCE IS PER-THREAD, so handing work to a worker loses it unless the boundary carries it
        // IN. Captured HERE, on the caller's thread, because that is where "where I stand" lives. The OUT half is
        // the worker's own job: createTask() records its arrival via AbstractThread.complete() before it completes
        // the future, so the session that adopts the arrival never races its publication. WHETHER THE WORK IS AN
        // OBSERVATION'S is carried the same way (Analyzer.OBSERVING): a delivery's threads are marked as it was.
        final Machine perspective = Machine.current();
        final boolean observing = Analyzer.OBSERVING.get();
        // ... AND SO IS A TIMEOUT'S DEADLINE (Tracer.Helper.DEADLINE): a lane the timeout's code starts waits on its
        // futures as long as the timeout may run
        // ... AND SO IS THE STDOUT ITS EVALUATION WAS BOUND TO (mSystem.out()): a print in a lane is received with whoever
        // submitted the job, not on the process's terminal
        final Runnable within = mSystem.Helper.carry(
                null == deadline ? wrapped : () -> ScopedValue.where(Tracer.Helper.DEADLINE, deadline).run(wrapped));
        if (thread instanceof VirtualThread) {
            final Thread javaThread = Thread.ofVirtual()
                    .name(null != thread.vid() ? thread.vid().toString() : "metatron-virtual")
                    .unstarted(() -> {
                        Machine.current(perspective);
                        Analyzer.OBSERVING.set(observing);
                        within.run();
                    });
            thread.setJavaThread(javaThread);
            javaThread.start();
        } else {
            this.service.execute(() -> {
                thread.setJavaThread(Thread.currentThread());
                Machine.current(perspective);
                Analyzer.OBSERVING.set(observing);
                within.run();
            });
        }
    }

    @Override
    public Obj clone() {
        return this;
    }
}
