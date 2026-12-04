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
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.ListMonad;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.mThread;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.MObjs;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SWARM_COMPUTER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.processor.monad.BasicStatefulMonad.statefulMonad;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * BasicSwarmComputer — a monadic execution engine that IS a VirtualThread.
 *
 * A BasicSwarmComputer processes code through a monadic step-loop with barrier
 * synchronization and halted-object collection.  It extends {@code VirtualThread}
 * so execution runs on a cheap virtual thread; lifecycle control (stop, pause,
 * resume) is inherited from {@code AbstractThread}.
 *
 * Machine state lives in the jvm map:
 *   {@code /code}     — the Code being executed
 *   {@code /start}    — the input object (set by apply())
 *   {@code /result}   — the final result (set when processing completes)
 *   {@code /on_halted} - callback for when a monad halts
 *   {@code /cache/run}      — the active monad queue (ListMonad)
 *   {@code /cache/barrier}  — the barrier monad queue (LinkedList)
 *   {@code /cache/halted}   — collected halted objects
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BasicSwarmComputer extends VirtualThread implements Computer, Analyzer.Aggregator {

    public static final int MAX_FAILS = 10;


    protected final GraphittyLogger LOG = Graphitty.log(this);
    private static final Supplier<Obj> RUNNING_SUPPLIER = ListMonad::of;
    private static final AtomicLong PROCESSOR_COUNTER = new AtomicLong(0);
    /**
     * the computer's probes in a profiled run: each computer minted, and each monad split
     */
    private static final fURI FLOW_PROCESSORS_PROBE = f(FLOW).extend(PROCESSORS);
    private static final fURI APPLY_SPLIT_PROBE = f(APPLY).extend(SPLIT);

    private final AtomicInteger infiniteFailCounter = new AtomicInteger(0);
    /**
     * THE PROFILE THIS COMPUTER WAS MINTED UNDER ({@link Analyzer#PROFILE} on the minting thread), or null. A computer
     * carries it to whichever thread runs it, so an async lane of a profiled run is measured with the run.
     */
    private final Analyzer profile = Analyzer.PROFILE.get();
    /**
     * THE RUNS IN PROGRESS: a computer runs on whichever thread applies it, so its state says nothing of a synchronous
     * run, and its processor's bounded history (FIFORec) keeps a computer while any of its runs is in progress. Shared
     * with the re-coded copy resolve() files at this computer's address as a run starts, which the index then holds
     */
    private final AtomicInteger runs;

    // ======================== Constructors & factories ========================

    public BasicSwarmComputer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        this(jvm, tid, vid, new AtomicInteger(0));
    }

    private BasicSwarmComputer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid, final AtomicInteger runs) {
        // set before super: the write that files this computer, made there, is trimmed by its processor's history,
        // which asks whether the computer is running (a re-coded copy filed as its run starts is)
        this.runs = runs;
        // ~/processor/computer/<n>: the computer is written into the processor of the machine it is minted in, which
        // indexes it by <n> (~ resolves to that machine's vid on write) -- its evaluation's fails are filed beneath it
        super(jvm, tid, null == vid ? f("~/processor/computer").extend(String.valueOf(PROCESSOR_COUNTER.incrementAndGet())) : vid);
        // A PROFILED EVALUATION'S STATISTICS ARE ITS COMPUTER'S: the first computer minted under a profile claims it and
        // holds it at ~/processor/computer/<n>/analyzer, past the run (the computers nested in the run record into it)
        Analyzer.Helper.claim(this, this.profile);
        Analyzer.Helper.incr(this.profile, FLOW_PROCESSORS_PROBE, 1L);
        // Ensure machine state fields exist with defaults
        final Map<Obj, Obj> cache = new LinkedHashMap<>(this.jvm().getOrDefault(uri(CACHE), rec()).recValue());
        cache.putIfAbsent(uri(RUN), RUNNING_SUPPLIER.get());
        cache.putIfAbsent(uri(BARRIER), lst(new LinkedList<>()));
        // RESULT is an auto-pointer to HALTED — always live, never stale
        this.jvm().put(uri(RESULT), auto_from_(uri(this.vid().extend(HALTED))).tryToInst());
        this.jvm().putIfAbsent(uri(ON_HALT), makeOnHalt());
        this.jvm().put(uri(CACHE), rec(cache));
        // HALTED is objs0() — an appendable noobj (isNoObj() true while empty) — so rec(cache)'s cleanMap
        // strips it. Seed it after the rec is built so the empty halt pool survives the clean.
        this.jvm().get(uri(CACHE)).recValue().putIfAbsent(uri(HALTED), MObjs.objs0());
    }

    public static BasicSwarmComputer of(final Call code) {
        return new BasicSwarmComputer(
                mutableMap(Map.of(uri(CODE), code.isCode() ? code.as() : new MCode(code.insts(), CODE_TID, null))),
                MACH_SWARM_COMPUTER_TID, null);
    }

    public static BasicSwarmComputer of(final Obj start, final Code code) {
        if (!start.isNoObj()) {
            final List<Inst> prepended = new ArrayList<>();
            if (start.isMonad()) {
                // Monad start: no START inst - the monad's obj + state seed the code's
                // first inst via resolve()/runMonadicLoop; the monad's own inst (e.g.
                // repeat) must not be re-applied as the next instruction.
                prepended.addAll(code.codeValue());
            } else {
                prepended.add(MInst.instB(mInstSet.START_INST_TID, lst(start)));
                prepended.addAll(code.codeValue());
            }
            return new BasicSwarmComputer(
                    mutableMap(uri(CODE), MCode.of(prepended)), MACH_SWARM_COMPUTER_TID, null);
        } else {
            return BasicSwarmComputer.of(code);
        }
    }

    // ======================== Machine state accessors ========================

    @Override
    public Map<Obj, Obj> jvm() {
        return super.jvm();
    }

    public Code code() {
        return this.jvm().getOrDefault(uri(CODE), noobj()).asCode();
    }

    public BasicSwarmComputer code(final Code code) {
        return new BasicSwarmComputer(mutableMap(uri(CODE), code), this.tid(), this.vid(), this.runs);
    }

    public Obj halted() {
        return this.jvm().getOrDefault(uri(CACHE), rec()).recValue().getOrDefault(uri(HALTED), MObjs.objs0());
    }

    public Lst barriers() {
        return this.jvm().getOrDefault(uri(CACHE), rec()).recValue().getOrDefault(uri(BARRIER), lst(new LinkedList<>())).as();
    }

    public Obj running() {
        return this.jvm().getOrDefault(uri(CACHE), rec()).recValue().computeIfAbsent(uri(RUN), k -> RUNNING_SUPPLIER.get());
    }

    @Override
    public Rec cache() {
        return this.jvm().getOrDefault(uri(CACHE), rec()).asRec();
    }

    @Override
    public Computer add(final mThread worker) {
        final Lst pool = this.at(THREAD).orElse(lst());
        pool.lstValue().add(worker);
        this.at(THREAD, pool, MUTABLE);
        return this;
    }

    // ======================== Halt callback ========================

    /**
     * Create a fresh onHalt callback bound to this machine instance.
     * Uses direct jvm access (not Rec.at()) to guarantee HALTED is always
     * found and mutated in-place.
     */
    private Inst makeOnHalt() {
        // a halted fail is already filed in this computer's stack by the halt loop, before any hook is invoked
        return MInst.instC(mInstSet.CATCH_INST_TID.dom(ALL_STAR.any()).rng(NOOBJ_TID), lst(), o -> {
            final Obj h = this.jvm().getOrDefault(uri(CACHE), rec()).recValue().get(uri(HALTED));
            if (null != h && h.isObjs())
                ((List<Obj>) h.asObjs().jvm()).add(o);
            else if (null != h)
                h.append(o);
            return noobj();
        });
    }

    public Computer onHalt(final Inst onHalt) {
        this.at(ON_HALT, onHalt, MUTABLE);
        return this;
    }

    public Inst onHalt() {
        return this.atDirect(ON_HALT);
    }

    // ======================== Lifecycle (overrides for machine semantics) ========================

    /**
     * Block until the machine completes, then return the halted objects.
     * Overrides the non-blocking {@code AbstractThread.result()} which just
     * reads the RESULT field without waiting.
     */
    @Override
    public Obj result() {
        synchronized (this) {
            while (!this.jvm().getOrDefault(uri(STATE), noobj()).equals(uri(STOP))) {
                try {
                    this.wait(10);
                } catch (final InterruptedException e) {
                    if (null != this.thread)
                        this.thread.interrupt();
                    throw MTronException.of("interrupted while waiting for machine result");
                }
            }
            return this.atDirect(RESULT); // auto-resolves !*<self>/halted
        }
    }

    /**
     * Allow pausing without requiring a LOOP key (unlike vanilla AbstractThread
     * which only allows pausing of looping threads).
     */
    @Override
    public void pause() {
        synchronized (this) {
            if (this.at(STATE).equals(uri(STOP))) {
                this.logger().warn("cannot pause a stopped machine");
                return;
            }
            this.jvm().put(uri(STATE), uri(PAUSE));
            this.notifyAll();
        }
    }

    // ======================== Resolution ========================

    @Override
    public BasicSwarmComputer resolve(final Obj lhs) {
        final Obj resolveLhs = lhs.isMonad() ? lhs.asMonad().obj() : lhs;
        final Code resolvedCode = this.code().resolve(resolveLhs);
        // boolean-switch: if any inst reads the walked path (?monad_in=state/path), tag the code
        // with ?path so the monads it mints accrue the path (looked up via the shared code, not
        // copied into each monad's state).
        final Code code = Code.Helper.computesPath(resolvedCode) ? resolvedCode.tid(resolvedCode.tid().addQ(PATH)) : resolvedCode;
        final BasicSwarmComputer mach = this.code(code);
        // STATEMENTS RUN IN ORDER (Marko, 2026-12-04: "that lines running threaded is not good ... we have a threading
        // instruction in mtron virtual::[code=> ]"; "keep start(), but only seed the first start()"): a start after an
        // end() that gathers is not seeded. That end() gathers its whole statement and answers noobj, which walks as a
        // zombie into the start (runMonads, past the barrier), so the next statement begins once the previous one has
        // drained. The order holds only behind that end(): after a statement typed {0} (noobj; 7) or typed code::T,
        // end() resolves to code's end(), which is no gather and which no zero reaches, so its start is seeded.
        final List<Inst> insts = mach.code().jvm();
        for (int i = 0; i < insts.size(); i++) {
            final Inst inst = insts.get(i);
            if (inst.isInitial() && !(0 < i && insts.get(i - 1).isGather()
                    && mInstSet.END_INST_TID.equals(insts.get(i - 1).tid().basePath()))) {
                LOG.trace("  {{g}}==>{{/g}} creating {{y}}initial{{/y}} monad at %s", inst);
                this.running().append(statefulMonad(noobj(), inst, lhs.isMonad() ? lhs.asMonad().state() : rec0(), code));
            } else if (inst.isGather()) {
                LOG.trace("  {{m}}==|{{/m}} creating {{y}}barrier{{/y}} monad at %s", inst);
                final StatefulMonad m = statefulMonad(objs0(), inst, lhs.isMonad() ? lhs.asMonad().state() : rec0(), code);
                this.barriers().<LinkedList<Obj>>jvmAs().add(m);
            }
        }
        return mach;
    }

    // ======================== Execution ========================

    /**
     * Synchronous apply — runs the monadic loop on the calling thread
     * and returns the halted objects directly.  This is the standard
     * execution path for {@code Code.apply()} and {@code Space.resolveApply()}.
     */
    @Override
    public Obj apply(final Obj other) {
        synchronized (this) {
            if (null != this.thread && this.thread.getState() != Thread.State.NEW) {
                this.logger().warn("machine currently running, ignoring %s", other);
                return this;
            }
            this.jvm().put(uri(LHS), other);
        }
        return runMonadicLoop();
    }

    /**
     * The monadic processing loop — resolves code, creates initial and barrier
     * monads, and processes the running/barrier queues until completion or
     * interruption.  Shared by {@link #apply(Obj)} (sync) and
     * {@link #createTask()} (async via {@link #applyAsync(Obj)}).
     */
    private Obj runMonadicLoop() {
        final Code submitted = this.code();
        final List<Inst> submittedInsts = submitted.insts();
        if (submittedInsts.size() < 2) {
            // profile()/explain() collapse to a single *_compute inst by design — a 1-inst
            // sequence here is the point, not a smell. suppress the warning for those.
            final String name = submittedInsts.isEmpty() ? "" : submittedInsts.getFirst().tid().name();
            if (null != this.parent && !this.parent.isNoObj() && !"profile".equals(name) && !"explain".equals(name)
                    && !"profile_compute".equals(name) && !"explain_compute".equals(name))
                LOG.debug("processor %s evaluating a %d-instruction code sequence: %s", this.vid(), submittedInsts.size(), submitted);
        }
        // THE RUN IS COUNTED BY THE MACHINE'S PROCESSOR as it starts and timed to its end, into ~/processor/analyzer,
        // which outlives this computer (read off the slot, so a machine with no processor of its own -- mach0 -- or one
        // switched off counts nothing, and a processor template is never applied to count)...
        final Analyzer statistics = Machine.loaded() && Machine.current().atDirect(uri(PROCESSOR)) instanceof Processor processor
                ? processor.analyzer() : null;
        Analyzer.Helper.incr(statistics, Processor.EVAL_PROBE, 1L);
        final long t0 = Analyzer.Helper.start(statistics);
        // ... and PROFILED INTO the analyzer this computer was minted under, on whichever thread runs it; the thread's
        // own is put back after, so a computer minted outside a profile is never measured into one
        final Analyzer outer = Analyzer.PROFILE.get();
        if (this.profile != outer)
            Analyzer.PROFILE.set(this.profile);
        this.runs.incrementAndGet();
        try {
            return this.runMonads(statistics);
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
     * A COMPUTER IS NEVER NAMED: its vid is its number in its processor (~/processor/computer/<n>), and the processor's
     * history keeps or drops it, so the executor lists it under stop like any thread whose vid was minted.
     */
    @Override
    public boolean named() {
        return false;
    }

    private Obj runMonads(final Analyzer statistics) {
        final Code code = this.resolve(this.at(LHS)).code();
        if (this.running().c().isZero()) {
            final Obj start = this.at(LHS);
            // A HEAD THAT GATHERS IS APPLIED ONCE, HERE, to what started: resolve() minted its barrier as it does every
            // gather's, and that barrier ran the head a second time, over nothing (count().plus(1) applied to nothing
            // answered {2}1, and a code headed by a cut, a seeded lane, shipped its program twice). The monad seeded
            // here is the head's application, so its barrier goes: the first, as the head is the first instruction
            if (code.insts().getFirst().isGather())
                this.barriers().<LinkedList<StatefulMonad>>jvmAs().removeFirst();
            this.running().append(statefulMonad(start.isMonad() ? start.asMonad().obj() : start, code.insts().getFirst(), start.isMonad() ? start.asMonad().state() : rec0(), code));
        }

        // Monadic processing loop
        while (!this.at(STATE).equals(uri(STOP)) && this.infiniteFailCounter.get() < MAX_FAILS) {

            // --- Pause check ---
            if (this.at(STATE).equals(uri(PAUSE))) {
                synchronized (this) {
                    while (this.at(STATE).equals(uri(PAUSE))) {
                        try {
                            this.wait();
                        } catch (final InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
                if (this.at(STATE).equals(uri(STOP)))
                    break;
            }

            final StatefulMonad m = (StatefulMonad) this.running().take();
            if (null != m) {
                m.countPropagation();
                LOG.trace("   {{g}}=>{{/g}} processing monad %s [%s]", m, m.inst().isInitial() ? "initial" : "midway");
                final StatefulMonad x = split(this, m);
                x.apply().stream().forEach(y -> {
                    final StatefulMonad n = y.as();
                    LOG.trace(" {{g}}===>{{/g}} post-processing monad %s", n);
                    if (n.obj().isFail())
                        this.infiniteFailCounter.incrementAndGet();
                    if (n.inst().isBatching() && (!n.dead() || n.inst().dom().c().isZeroable())) {
                        if (n.inst().isGather()) {
                            final StatefulMonad barrier = this.barriers().<LinkedList<StatefulMonad>>jvmAs().peek();
                            LOG.trace("{{m}}====|{{/m}} appending living obj to barrier %s", n);
                            if (null == barrier)
                                throw MTronException.of("barrier should exist: %s", n.inst());
                            barrier.obj().append(n.obj());
                        } else {
                            this.running().append(n);
                        }
                    } else if (!n.dead()) {
                        if (n.halted()) {
                            LOG.trace("{{y}}====>{{/y}} halting monad %s", n);
                            n.obj().iterator().forEachRemaining(no -> {
                                // this.halted().append(no); // TODO: make configurable (lazy result or aggregate result)
                                if (no.isUncaughtFail()) {
                                    // counted by the evaluation it halts, as eval counts its run: a boundary that files
                                    // the answer again (the console's, a reply's) files no new fail
                                    Analyzer.Helper.incr(statistics, Processor.FAIL_PROBE, 1L);
                                    MFail.incrStackWrap(no.asFail(), MFail.failStackPattern(this.vid()));
                                }
                                Processor.Helper.apply(no, this.onHalt());
                            });
                        } else {
                            LOG.trace("{{g}}====>{{/g}} propagating monad %s", n);
                            n.obj().iterator().forEachRemaining(no -> {
                                this.running().append(n.obj(no));
                            });
                        }
                    } else if (n.zombie() && n.inst().dom().c().isZeroable()) {
                        LOG.trace("{{c}}====>{{/c}} walking undead zombie monad %s", n);
                        this.running().append(n);
                    } else {
                        LOG.trace("{{r}}====>{{/r}} killing monad %s", n);
                    }
                });
            } else if (!this.barriers().isEmpty()) {
                final StatefulMonad barrier = this.barriers().<LinkedList<StatefulMonad>>jvmAs().poll();
                if (null != barrier) {
                    barrier.countPropagation();
                    LOG.trace("   {{m}}=|{{/m}} processing barrier monad %s", barrier);
                    // through the inst's own apply: a spanned reducer waits here too, and walks its runs
                    final Obj result = barrier.inst().apply(barrier.obj());
                    // a gather emits one result monad carrying its coefficient — record its
                    // out-flow here (the barrier path bypasses StatefulMonad.next()).
                    final fURI barVid = barrier.inst().vid();
                    final Analyzer profile = Analyzer.PROFILE.get();
                    if (null != profile && null != barVid && !result.isNoObj()) {
                        profile.incr(StatefulMonad.PER_INST_PROBE.extend(barVid.extend(MONAD_OUT)), 1L);
                        profile.incr(StatefulMonad.PER_INST_PROBE.extend(barVid.extend(C_OUT)), StatefulMonad.coeffMagnitude(result));
                    }
                    final Inst nextInst = code.nextInst(barrier.inst());
                    if (nextInst.isGather()) {
                        LOG.trace("  {{m}}==|{{/m}} passing barrier obj %s to %s", result, nextInst);
                        final StatefulMonad nextBarrier = this.barriers().<LinkedList<StatefulMonad>>jvmAs().peek();
                        if (null == nextBarrier)
                            throw MTronException.of("barrier should exist: %s", nextInst);
                        nextBarrier.obj().append(result);
                    } else if (mInstSet.END_INST_TID.equals(barrier.inst().tid().basePath()) && nextInst.dom().c().isZeroable()) {
                        // the zombie rule, past end() alone: its noobj walks into the next statement's start, carrying
                        // the state the start was once seeded with (a loop's, a path's); any other gather that answers
                        // noobj still scatters nothing
                        LOG.trace("{{c}}====>{{/c}} walking undead zombie end() obj to %s", nextInst);
                        this.running().append(statefulMonad(result, nextInst, barrier.state(), code));
                    } else if (nextInst.isBatching()) {
                        // a monad born past a barrier starts with an empty state, like every fresh monad above
                        this.running().append(statefulMonad(result, nextInst, rec0(), code));
                    } else {
                        LOG.trace("  {{m}}==|{{/m}} scattering barrier obj %s to %s", result, nextInst);
                        result.forEach(o -> {
                            final StatefulMonad n = statefulMonad(o, nextInst, rec0(), code);
                            LOG.trace(" {{m}}===|{{/m}} scattering %s", n);
                            this.running().append(n);
                        });
                    }
                }
            } else {
                LOG.trace("{{b}}monad {{g}}processing completed{{X}}");
                break;
            }
        }

        // Build result (RESULT already points to HALTED via auto-from set in constructor)
        if (this.at(STATE).equals(uri(STOP))) {
            return fail(MTronException.of(Graphitty.sillyPrint("machine interrupted", false, true)));
        } else if (this.infiniteFailCounter.get() >= MAX_FAILS) {
            return fail(MTronException.of(Graphitty.sillyPrint("machine failed", false, true)),
                    fail(MTronException.of("infinite fail-loop detected"),
                            fail("obj/inst coefficients yielding unsolvable monad")));
        } else {
            return objs(this.halted());
        }
    }

    /**
     * Async execution via {@code ThreadExecutor}.  Called after
     * {@link #applyAsync(Obj)} submits this thread.  Wraps
     * {@link #runMonadicLoop()} with error handling and lifecycle management.
     */
    @Override
    public Runnable createTask() {
        return () -> {
            try {
                this.complete(runMonadicLoop());
            } catch (final Exception e) {
                if (null != this.thread && null != e.getMessage() && !e.getMessage().contains("nterrupt")) {
                    this.complete(fail(e));
                    //this.logger().error("machine execution failed: %s", e.getMessage());
                }
            } finally {
                this.stop();
                synchronized (this) {
                    this.notifyAll();
                }
            }
        };
    }

    // ======================== Monad splitting ========================

    static StatefulMonad split(final BasicSwarmComputer computer, final StatefulMonad monad) {
        if (monad.obj().unique() && (monad.inst().dom().c().isOne() || monad.inst().dom().c().isAny()))
            return monad;
        if (monad.inst().dom().c().isZero() && !monad.obj().c().isZeroable())
            throw MTronException.of("monad obj coefficient is greater than inst dom coefficient:" +
                    "\n\t%s [{%s} X=> {%s}] %s", monad.obj(), monad.obj().c(), monad.inst().dom().c(), monad.inst());
        final Analyzer profile = Analyzer.PROFILE.get();
        final long t0 = null == profile ? 0L : System.nanoTime();
        final Tuple.Pair<Obj, Obj> pair =
                monad.obj().c().gte(monad.inst().dom().c()) ?
                        monad.obj().take(monad.inst().dom().c().most()) :
                        monad.obj().take(monad.obj().c().most());
        if (!pair.get1().isNoObj())
            computer.running().append(monad.obj(pair.get1()));
        computer.logger().trace("{{g}}=>{{/g}} splitting monad %s / %s (inst: %s)", pair.get0(), pair.get1(), monad.inst());
        if (null != profile)
            profile.record(APPLY_SPLIT_PROBE, System.nanoTime() - t0);
        return monad.obj(pair.get0());
    }


    // ======================== Cloning ========================

    @Override
    public BasicSwarmComputer clone(final Object jvm, final fURI tid, final fURI vid) {
        // Return a fresh instance via the no-arg constructor and self(),
        // bypassing the full MObj(obj,tid,vid) constructor to avoid
        // objCheckAndSave → type-resolution StackOverflow.
        final BasicSwarmComputer clone = new BasicSwarmComputer();
        final Map<Obj, Obj> map = new LinkedHashMap<>((Map<Obj, Obj>) jvm);
        map.putIfAbsent(uri(RUN), this.running());
        map.putIfAbsent(uri(BARRIER), this.barriers());
        map.putIfAbsent(uri(HALTED), this.halted());
        ((Map<Obj, Obj>) jvm).put(uri(CACHE), rec(map));
        clone.self(jvm, tid, null == this.vid() ? vid : this.vid());
        // RESULT auto-pointer must point to the clone's own HALTED
        clone.at(uri(f(CACHE).extend(RESULT)), auto_from_(uri(clone.vid().extend(HALTED))).tryToInst(), MUTABLE);
        clone.at(uri(f(CACHE).extend(ON_HALT)), clone.makeOnHalt(), MUTABLE); // fresh callback bound to the clone
        clone.infiniteFailCounter.set(0);
        return clone;
    }

    /**
     * No-arg constructor that skips objCheckAndSave (used by clone).
     */
    protected BasicSwarmComputer() {
        this.runs = new AtomicInteger(0);
        // MObj no-arg constructor — sets parent=noobj, does NOT call objCheckAndSave
        super();
        Analyzer.Helper.incr(this.profile, FLOW_PROCESSORS_PROBE, 1L);
    }

    @Override
    public BasicSwarmComputer self(final Object jvm, final fURI tid, final fURI vid) {
        final Map<Obj, Obj> map = (Map<Obj, Obj>) jvm;
        // Ensure defaults for machine state fields
        final Map<Obj, Obj> cache = map.getOrDefault(uri(CACHE), rec()).recValue();
        map.putIfAbsent(uri(RUN), RUNNING_SUPPLIER.get());
        map.putIfAbsent(uri(BARRIER), lst(new LinkedList<>()));
        map.putIfAbsent(uri(HALTED), MObjs.objs0());
        return (BasicSwarmComputer) super.self(jvm, tid, null == this.vid() ? vid : this.vid());
    }

    @Override
    public BasicSwarmComputer clone() {
        return this;
    }

}
