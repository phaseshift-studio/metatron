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

package studio.phaseshift.metatron.isa.m.mach.type.processor;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.ReplicaHistory;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The lifecycle and accounting shared by a processor's computing instances. */
public abstract class AbstractComputer extends VirtualThread implements Computer, Analyzer.Aggregator {
    private static final AtomicLong PROCESSOR_COUNTER = new AtomicLong();
    private static final fURI FLOW_PROCESSORS_PROBE = f(FLOW).extend(PROCESSORS);
    private final Analyzer profile = Analyzer.PROFILE.get();
    protected final AtomicInteger runs;

    protected AbstractComputer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid, final AtomicInteger runs) {
        // set before super: the write that files this computer, made there, is trimmed by its processor's history,
        // which asks whether the computer is running (a re-coded copy filed as its run starts is)
        this.runs = runs;
        // A COMPUTER RUNS ITS CODE ONCE (Marko, 2026-12-09: loop refused for now): a second cycle would run over the
        // halted objects of the first
        if (jvm.containsKey(uri(LOOP)))
            throw MTronException.of("a computer runs its code once: loop is refused");
        // ~::proc/comp/<n>: the computer is written into the processor of the machine it is minted in, which
        // indexes it by <n> (~ resolves to that machine's vid on write) -- its evaluation's fails are filed beneath it
        super(jvm, tid, null == vid ? f("~::proc/comp").extend(String.valueOf(PROCESSOR_COUNTER.incrementAndGet())) : vid);
        // A PROFILED EVALUATION'S STATISTICS ARE ITS COMPUTER'S: the first computer minted under a profile claims it and
        // holds it at ~::proc/comp/<n>/analyzer, past the run (the computers nested in the run record into it)
        Analyzer.Helper.claim(this, this.profile);
        Analyzer.Helper.incr(this.profile, FLOW_PROCESSORS_PROBE, 1L);
        // A run can refile its compiled code under the same vid. Only a new vid is a mint.
        if (null == vid)
            Analyzer.Helper.incr(processorAnalyzer(), Processor.computerCountProbe(tid), 1L);
    }

    protected AbstractComputer() {
        this.runs = new AtomicInteger();
        super();
        Analyzer.Helper.incr(this.profile, FLOW_PROCESSORS_PROBE, 1L);
    }

    public Code code() {
        return this.jvm().getOrDefault(uri(CODE), noobj()).asCode();
    }

    @Override
    public Rec cache() {
        return this.jvm().getOrDefault(uri(CACHE), rec()).asRec();
    }

    @Override
    protected boolean pausable() {
        return true;
    }

    // ======================== Execution ========================

    /**
     * Synchronous apply — runs the code on the calling thread
     * and returns the answer directly.  This is the standard
     * execution path for {@code Code.apply()} and {@code Space.resolveApply()}.
     */
    @Override
    public Obj apply(final Obj other) {
        synchronized (this) {
            if (null != this.thread && this.thread.getState() != Thread.State.NEW) {
                this.logger().warn("machine currently running, ignoring %s", other);
                return this;
            }
            this.lhs = other;
        }
        // A RUN'S ANSWER IS THE COMPUTER'S RHS, however it ran: a synchronous run publishes it as the cycle of an
        // asynchronous one does
        final Obj rhs = this.runCode();
        this.jvm().put(uri(RHS), rhs);
        return rhs;
    }

    /**
     * Account for one evaluation on either the calling thread or an asynchronous worker.
     */
    private Obj runCode() {
        // THE RUN IS COUNTED BY THE MACHINE'S PROCESSOR as it starts and timed to its end, into ~::proc/analyzer,
        // which outlives this computer (read off the slot, so a machine with no processor of its own -- mach0 -- or one
        // switched off counts nothing, and a processor template is never applied to count)...
        final Analyzer statistics = processorAnalyzer();
        Analyzer.Helper.incr(statistics, Processor.EVAL_PROBE, 1L);
        final long t0 = Analyzer.Helper.start(statistics);
        // ... and PROFILED INTO the analyzer this computer was minted under, on whichever thread runs it; the thread's
        // own is put back after, so a computer minted outside a profile is never measured into one
        final Analyzer outer = Analyzer.PROFILE.get();
        if (this.profile != outer)
            Analyzer.PROFILE.set(this.profile);
        this.runs.incrementAndGet();
        try {
            final String probe = ReplicaHistory.probe(this.code().tid());
            final Analyzer history = probe == null ? null : ReplicaHistory.analyzer();
            final long start = Analyzer.Helper.start(history);
            final Obj result = Processor.Helper.withPreparedArguments(() -> Tracer.Helper.withFailHalt(() -> this.run(statistics)));
            if (history != null && result.isInt())
                Analyzer.Helper.stop(history, f(probe), start);
            return result;
        } finally {
            this.runs.decrementAndGet();
            if (this.profile != outer)
                Analyzer.PROFILE.set(outer);
            Analyzer.Helper.stop(statistics, Processor.TIME_PROBE, t0);
        }
    }

    /**
     * whether a run of this computer is in progress, on any thread
     */
    boolean isRunning() {
        return this.runs.get() > 0;
    }

    /**
     * A COMPUTER IS NEVER NAMED: its vid is its number in its processor (~::proc/comp/<n>), and the processor's
     * history keeps or drops it, so the executor lists it under stop like any thread whose vid was minted.
     */
    @Override
    public boolean named() {
        return false;
    }

    private static Analyzer processorAnalyzer() {
        return Machine.loaded() && Machine.current().atDirect(uri(PROC)) instanceof Processor processor
                ? processor.analyzer() : null;
    }

    protected abstract Obj run(Analyzer statistics);

    /**
     * A COMPUTER'S CYCLE IS A RUN OF ITS CODE, answered with its result. A run that raises answers its fail,
     * which the lifecycle writes as the rhs without logging it as a thread's failure; an interrupt still ends the task.
     */
    @Override
    protected Obj cycle() {
        try {
            return this.runCode();
        } catch (final RuntimeException e) {
            if (null == e.getMessage() || e.getMessage().contains("nterrupt"))
                throw e;
            return fail(e);
        }
    }

}
