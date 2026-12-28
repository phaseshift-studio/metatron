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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.ListMonad;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.MObjs;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SWARM_COMPUTER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.processor.monad.BasicStatefulMonad.statefulMonad;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * BasicSwarmComputer — the execution loop for independently scheduled monads.
 *
 * A BasicSwarmComputer processes code through a monadic step-loop with barrier
 * synchronization and halted-object collection.  It extends {@code VirtualThread}
 * so execution runs on a cheap virtual thread, and it LINES UP WITH A THREAD (Marko, 2026-12-09): its lifecycle
 * (stop, pause, resume, yield, await) is the thread's, its one cycle is a run of its code ({@link #cycle(Obj)}), and
 * it pauses between monad steps where a thread pauses between cycles. Anything else is a computer's extension.
 *
 * Machine state lives in the jvm map:
 *   {@code /code}     — the Code being executed
 *   {@code /rhs}      — the halted objects, once a run ends
 *   {@code /on_halt}  — callback for when a monad halts
 *   {@code /cache/run}      — the active monad queue (ListMonad)
 *   {@code /cache/barrier}  — the barrier monad queue (LinkedList)
 *   {@code /cache/halted}   — collected halted objects, the live view of a run
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BasicSwarmComputer extends AbstractComputer {

    protected final GraphittyLogger LOG = Graphitty.log(this);
    private static final Supplier<Obj> RUNNING_SUPPLIER = ListMonad::of;
    private static final fURI APPLY_SPLIT_PROBE = f(APPLY).extend(SPLIT);
    private final AtomicInteger failCount = new AtomicInteger(0);
    // the insts whose barrier has dispatched a full page: a short remainder from one of them is a subsequent
    // page, out of an exact dom, where a short page with no full page before it is the whole left-hand side
    private final Set<fURI> fullPages = new HashSet<>();

    // The first queued monad of a resumed local body has already applied its instruction.
    private Obj emitted;

    static Obj continueAfter(final Code code, final Inst step, final Obj input, final Obj result) {
        final BasicSwarmComputer computer = (BasicSwarmComputer) Machine.current().processor().apply(code);
        computer.running().append(statefulMonad(input, step, rec0(), code));
        computer.emitted = result;
        return computer.apply(input);
    }

    // ======================== Constructors & factories ========================

    public BasicSwarmComputer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        this(jvm, tid, vid, new AtomicInteger(0));
    }

    private BasicSwarmComputer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid, final AtomicInteger runs) {
        super(jvm, tid, vid, runs);
        // Ensure machine state fields exist with defaults
        final Map<Obj, Obj> cache = new LinkedHashMap<>(this.jvm().getOrDefault(uri(CACHE), rec()).recValue());
        cache.putIfAbsent(uri(RUN), RUNNING_SUPPLIER.get());
        cache.putIfAbsent(uri(BARRIER), lst(new LinkedList<>()));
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

    /**
     * An obj joins the answer: an uncaught fail is counted by the evaluation it halts, as eval counts its run, and filed
     * on this computer's stack first, so a boundary that files the answer again (the console's, a reply's) files no new
     * fail.
     */
    private void halt(final Obj obj, final Analyzer statistics) {
        if (obj.isUncaughtFail()) {
            Analyzer.Helper.incr(statistics, Processor.FAIL_PROBE, 1L);
            MFail.incrStackWrap(obj.asFail(), MFail.failStackPattern(this.vid()));
        }
        Processor.Helper.apply(obj, this.onHalt());
    }

    // ======================== Resolution ========================

    @Override
    public BasicSwarmComputer resolve(final Obj lhs) {
        final Obj resolveLhs = lhs.isMonad() ? lhs.asMonad().obj() : lhs;
        final Code resolvedCode = this.code().resolve(resolveLhs);
        // boolean-switch: if any inst reads the traversed path (?monad_in=state/path), tag the code
        // with ?path so the monads it mints accrue the path (looked up via the shared code, not
        // copied into each monad's state).
        final Code code = Code.Helper.computesPath(resolvedCode) ? resolvedCode.tid(resolvedCode.tid().addQ(PATH)) : resolvedCode;
        final BasicSwarmComputer mach = this.code(code);
        // STATEMENTS RUN IN ORDER (Marko, 2026-12-04: "that lines running threaded is not good ... we have a threading
        // instruction in mtron virtual::[code=> ]"; "keep start(), but only seed the first start()"): a start after an
        // end() that gathers is not seeded. That end() gathers its whole statement and answers noobj, which traversals as a
        // zombie into the start (runMonads, past the barrier), so the next statement begins once the previous one has
        // drained. The order holds only behind that end(): after a statement typed {0} (noobj; 7), end() resolves to
        // code's end(), which is no gather and which no zero reaches, so its start is seeded.
        final List<Inst> insts = mach.code().jvm();
        for (int i = 0; i < insts.size(); i++) {
            final Inst inst = insts.get(i);
            if (inst.isInitial() && !(0 < i && insts.get(i - 1).isGather()
                    && mInstSet.END_INST_TID.equals(insts.get(i - 1).tid().basePath()))) {
                LOG.trace("  {{g}}==>{{/g}} creating {{y}}initial{{/y}} monad at %s", inst);
                this.running().append(statefulMonad(noobj(), inst, lhs.isMonad() ? lhs.asMonad().state() : rec0(), code));
            } else if (inst.isBatching()) {
                // a gather's barrier, and a bounded dom's page (page()), in the code's order, as the drain runs them
                LOG.trace("  {{m}}==|{{/m}} creating {{y}}barrier{{/y}} monad at %s", inst);
                final StatefulMonad m = statefulMonad(objs0(), inst, lhs.isMonad() ? lhs.asMonad().state() : rec0(), code);
                this.barriers().<LinkedList<Obj>>jvmAs().add(m);
            }
        }
        return mach;
    }

    @Override
    protected Obj run(final Analyzer statistics) {
        this.fullPages.clear();
        Obj emitted = this.emitted;
        this.emitted = null;
        final Code code = null == emitted ? this.resolve(this.lhs).code() : this.code();
        if (this.running().c().isZero()) {
            final Obj start = this.lhs;
            // A HEAD THAT GATHERS IS APPLIED ONCE, HERE, to what started: resolve() minted its barrier as it does every
            // gather's, and that barrier ran the head a second time, over nothing (count().plus(1) applied to nothing
            // answered {2}1, and a code headed by a cut, a seeded lane, shipped its program twice). The monad seeded
            // here is the head's application, so its barrier goes: the first, as the head is the first instruction
            if (code.insts().getFirst().isGather())
                this.barriers().<LinkedList<StatefulMonad>>jvmAs().removeFirst();
            this.running().append(statefulMonad(start.isMonad() ? start.asMonad().obj() : start, code.insts().getFirst(), start.isMonad() ? start.asMonad().state() : rec0(), code));
        }

        // A RUN HALTS ONCE ITS FAIL COUNT PASSES THE TRACER'S fail/halt (Marko, 2026-12-21), and answers the fails it
        // counted, at most one past the setting, so a job that falls apart answers a few of its fails, never every one
        final long failHalt = Tracer.Helper.failHalt();
        final List<Obj> counted = new ArrayList<>();
        final Set<Obj> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        // Monadic processing loop
        while (!this.stopping() && this.failCount.get() <= failHalt) {

            // --- Pause check: the computer parks between monad steps, as a thread parks between cycles. Only a stop
            // ends the run there: an interrupt that wakes the park (an awaiting caller's, a timeout's alarm) runs on, as
            // the run ran on before, rather than answer the halted objects so far as if the run had finished ---
            if (this.pausing() && !this.park() && this.stopping())
                break;

            final StatefulMonad m = (StatefulMonad) this.running().take();
            if (null != m) {
                m.countPropagation();
                LOG.trace("   {{g}}=>{{/g}} processing monad %s [%s]", m, m.inst().isInitial() ? "initial" : "midway");
                final StatefulMonad x = split(this, m);
                // A READ THE PROCESSOR TAKES AS IT COMES (Space.Helper#streamed): a from() it runs hands a stream on as
                // a stream, so what follows reads only what it takes. A traversal that keeps its path reads whole, as its
                // path keeps what each step answered, which a stream, consumed as it is taken, cannot be
                final Obj next;
                if (null != emitted) {
                    next = x.next(emitted);
                    emitted = null;
                } else {
                    next = mInstSet.FROM_INST_TID.equals(x.inst().tid().basePath()) && !x.code().tid().hasQ(PATH)
                            ? Space.Helper.streamed(x::apply) : x.apply();
                }
                next.stream().forEach(y -> {
                    final StatefulMonad n = y.as();
                    LOG.trace(" {{g}}===>{{/g}} post-processing monad %s", n);
                    if (n.obj().isFail()) {
                        this.failCount.incrementAndGet();
                        // a fail traversals on step by step, each step counted, so the answer keeps it once
                        if (counted.size() <= failHalt && seen.add(n.obj()))
                            counted.add(n.obj());
                    }
                    if (n.inst().isBatching() && (!n.dead() || n.inst().dom().c().isZeroable())) {
                        if (n.inst().isGather()) {
                            final StatefulMonad barrier = this.gather();
                            LOG.trace("{{m}}====|{{/m}} appending living obj to barrier %s", n);
                            if (null == barrier)
                                throw MTronException.of("barrier should exist: %s", n.inst());
                            // TAKE STOPS READING A STREAM AT ITS COUNT (2026-12-18): a gather drains a stream into its
                            // barrier, but take(n) needs no more than n, so it takes what its count has room for and
                            // closes the stream, never reading (decoding, evaluating) the rest. A full take gathers
                            // nothing more: what reaches it would be past its count, so it is dropped, a stream closed
                            final cInt room = room(n.inst(), barrier.obj().c());
                            if (null == room)
                                barrier.obj().append(n.obj());
                            else if (n.obj() instanceof final LazyObjs stream) {
                                if (!room.isZero())
                                    barrier.obj().append(stream.take(room).get0());
                                stream.close();
                            } else if (!room.isZero())
                                barrier.obj().append(n.obj());
                            if (null != room && room(n.inst(), barrier.obj().c()).isZero())
                                this.cut(code, n.inst());
                        } else {
                            this.page(n);
                        }
                    } else if (!n.dead()) {
                        if (n.halted()) {
                            LOG.trace("{{y}}====>{{/y}} halting monad %s", n);
                            // this.halted().append(no); // TODO: make configurable (lazy result or aggregate result)
                            n.obj().iterator().forEachRemaining(no -> this.halt(no, statistics));
                        } else if (n.obj().isObjs() && null == n.obj().c().max()) {
                            // a stream of unknown count runs on as one monad, its next instruction taking a member at a
                            // time (split), never every member at once
                            LOG.trace("{{g}}====>{{/g}} propagating stream %s", n);
                            this.running().append(n);
                        } else {
                            LOG.trace("{{g}}====>{{/g}} propagating monad %s", n);
                            n.obj().iterator().forEachRemaining(no -> {
                                this.running().append(n.obj(no));
                            });
                        }
                    } else if (n.zombie() && n.inst().dom().c().isZeroable()) {
                        LOG.trace("{{c}}====>{{/c}} traversing undead zombie monad %s", n);
                        this.running().append(n);
                    } else {
                        LOG.trace("{{r}}====>{{/r}} killing monad %s", n);
                    }
                });
            } else if (!this.barriers().isEmpty()) {
                final StatefulMonad barrier = this.barriers().<LinkedList<StatefulMonad>>jvmAs().poll();
                if (null != barrier && !barrier.inst().isGather()) {
                    // A PAGE AT THE DRAIN: what its dom has left runs as the last page, a short one a range admits
                    // ({1,n}) and an exact dom refuses ({n}), as the split refuses it
                    LOG.trace("   {{m}}=|{{/m}} running the last page %s", barrier);
                    if (!barrier.obj().isNoObj()) {
                        if (this.fullPages.contains(barrier.inst().vid()) && barrier.inst().tid().s().isOne()
                                && barrier.obj().c().isExact() && !barrier.obj().c().within(barrier.inst().dom().c()))
                            this.running().append(barrier.obj(MFail.transientFail(MTronException.of(
                                    "lhs range does not match inst domain: %s => %s [%s]",
                                    barrier.obj().rng(), barrier.inst().dom(), barrier.inst()))));
                        else
                            this.running().append(barrier);
                    }
                } else if (null != barrier) {
                    barrier.countPropagation();
                    LOG.trace("   {{m}}=|{{/m}} processing barrier monad %s", barrier);
                    // AN UNCAUGHT FAIL STOPS AT end() (Marko, 2026-12-21: end() catches it and returns it uncaught): the
                    // statement's uncaught fails halt into the answer, and end() contracts the rest to {0}, all that
                    // crosses into the next statement. A caught fail is the user's, so it goes to {0} like any other obj
                    final boolean ends = mInstSet.END_INST_TID.equals(barrier.inst().tid().basePath());
                    final List<Obj> failed =
                            ends ? barrier.obj().stream().filter(Obj::isUncaughtFail).toList() : List.of();
                    failed.forEach(fail -> this.halt(fail, statistics));
                    // through the inst's own apply: a spanned reducer waits here too, and traversals its runs
                    final Obj result = barrier.inst().apply(failed.isEmpty() ? barrier.obj() :
                            objs(barrier.obj().stream().filter(o -> !o.isUncaughtFail()).toList()));
                    // a gather emits one result monad carrying its coefficient — record its
                    // out-flow here (the barrier path bypasses StatefulMonad.next()).
                    final Analyzer profile = Analyzer.PROFILE.get();
                    if (null != profile && !result.isNoObj())
                        Processor.Helper.flowOut(profile, barrier.inst(), result);
                    final Inst nextInst = code.nextInst(barrier.inst());
                    if (nextInst.isGather()) {
                        LOG.trace("  {{m}}==|{{/m}} passing barrier obj %s to %s", result, nextInst);
                        final StatefulMonad nextBarrier = this.gather();
                        if (null == nextBarrier)
                            throw MTronException.of("barrier should exist: %s", nextInst);
                        nextBarrier.obj().append(result);
                    } else if (ends && nextInst.dom().c().isZeroable()) {
                        // the zombie rule, past end() alone: its noobj traversals into the next statement's start, carrying
                        // the state the start was once seeded with (a loop's, a path's); any other gather that answers
                        // noobj still scatters nothing
                        LOG.trace("{{c}}====>{{/c}} traversing undead zombie end() obj to %s", nextInst);
                        this.running().append(statefulMonad(result, nextInst, barrier.state(), code));
                    } else if (nextInst.isBatching()) {
                        // a monad born past a barrier starts with an empty state, like every fresh monad above
                        this.page(statefulMonad(result, nextInst, rec0(), code));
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

        // THE STREAMS A RUN LEAVES ARE CLOSED (2026-12-18): a stopped or failed run leaves its monads where they were,
        // and a stream among them holds its source (a read's open cursor) that nothing will read on
        for (final Obj left : this.running().<List<Obj>>jvmAs())
            if (left instanceof final StatefulMonad monad && monad.obj() instanceof final LazyObjs stream)
                stream.close();
        for (final StatefulMonad barrier : this.barriers().<LinkedList<StatefulMonad>>jvmAs())
            if (barrier.obj() instanceof final LazyObjs stream)
                stream.close();

        // Build the answer: the halted objects, unless the run was stopped, or halted by its fails, where the fails it
        // counted are closed by the fail that says why the run halted
        if (this.stopping()) {
            return fail(MTronException.of(Graphitty.sillyPrint("machine interrupted", false, true)));
        } else if (this.failCount.get() > failHalt) {
            counted.add(fail("fail count forcing machine halt: %d > %d", this.failCount.get(), failHalt));
            return objs(counted);
        } else {
            return objs(this.halted());
        }
    }

    // ======================== Barriers and pages ========================

    /**
     * The barrier a gather fills: the first gather's, in the code's order, past the pages before it ({@link #page}).
     */
    private StatefulMonad gather() {
        for (final StatefulMonad barrier : this.barriers().<LinkedList<StatefulMonad>>jvmAs())
            if (barrier.inst().isGather())
                return barrier;
        return null;
    }

    /**
     * A BOUNDED DOM IS A LAZY BARRIER (Marko, 2026-12-11: the domain coefficient is the window, {@code {n}} a tumbling
     * page and {@code {1,n}} a page of at most n). The objs that reach it wait in its page, each in its own monad after
     * a mapper, until the page holds the dom's most, which then runs as one monad, and what is left when the run drains
     * runs as its last page. Each instruction pages apart, found by its vid as {@link Code#nextInst} finds it. A monad
     * holding nothing, one no page waits for, or a stream of unknown count, which the split pages from its front, runs
     * as it came.
     */
    private void page(final StatefulMonad monad) {
        final LinkedList<StatefulMonad> barriers = this.barriers().jvmAs();
        final Inst inst = monad.inst();
        final boolean stream = monad.obj().isObjs() && null == monad.obj().c().max();
        int at = -1;
        for (int i = 0; !monad.dead() && !stream && 0 > at && i < barriers.size(); i++)
            if (same(barriers.get(i).inst(), inst))
                at = i;
        if (0 > at) {
            this.running().append(monad);
            return;
        }
        final cInt most = inst.dom().c().most();
        Obj page = barriers.get(at).obj();
        page.append(monad.obj());
        while (page.c().gte(most)) {
            final Tuple.Pair<Obj, Obj> full = page.take(most);
            if (null != inst.vid())
                this.fullPages.add(inst.vid());
            this.running().append(barriers.get(at).obj(full.get0()));
            page = full.get1().isNoObj() ? objs0() : full.get1();
        }
        barriers.set(at, barriers.get(at).obj(page));
    }

    private static boolean same(final Inst inst, final Inst other) {
        final fURI vid = inst.vid();
        return inst == other || (null != vid && vid.equals(other.vid()));
    }

    /**
     * A FULL TAKE STOPS ITS UPSTREAM (2026-12-18): once take(n) holds its count, what runs between the gather before it
     * and it could only reach it past its count, so it is dropped: the monads still to run there, a stream among them
     * closed unread, and the pages waiting there. Only a pure upstream is cut, its reads aside (from(), at()): an
     * instruction that writes, or has any other effect, there runs to the end, as it would with no take after it. A take
     * the code does not hold at its own level (an arm's) cuts nothing.
     */
    private void cut(final Code code, final Inst take) {
        final List<Inst> insts = code.jvm();
        int at = -1;
        for (int i = 0; 0 > at && i < insts.size(); i++)
            if (same(insts.get(i), take))
                at = i;
        int from = at;
        while (0 < from && !insts.get(from - 1).isGather())
            from--;
        if (0 >= at - from)
            return;
        final List<Inst> upstream = insts.subList(from, at);
        final List<Obj> running = this.running().jvmAs();
        final LinkedList<StatefulMonad> barriers = this.barriers().jvmAs();
        final Predicate<Inst> within = inst -> upstream.stream().anyMatch(up -> same(up, inst));
        final boolean waiting = running.stream().anyMatch(left -> left instanceof final StatefulMonad monad && within.test(monad.inst()))
                || barriers.stream().anyMatch(page -> !page.inst().isGather() && within.test(page.inst()) && !page.obj().isNoObj());
        if (!waiting || !upstream.stream().allMatch(inst -> inst.isPure() || read(inst)))
            return;
        LOG.trace("{{m}}====|{{/m}} %s is full: cutting what runs before it", take);
        for (final Iterator<Obj> left = running.iterator(); left.hasNext(); ) {
            if (left.next() instanceof final StatefulMonad monad && within.test(monad.inst())) {
                if (monad.obj() instanceof final LazyObjs stream)
                    stream.close();
                left.remove();
            }
        }
        for (int i = 0; i < barriers.size(); i++) {
            final StatefulMonad page = barriers.get(i);
            if (!page.inst().isGather() && within.test(page.inst())) {
                if (page.obj() instanceof final LazyObjs stream)
                    stream.close();
                barriers.set(i, page.obj(objs0()));
            }
        }
    }

    /**
     * whether an instruction reads (from(), at(), pure_from()): a read a full take cuts short is never read on
     */
    private static boolean read(final Inst inst) {
        final fURI base = inst.tid().basePath();
        return mInstSet.FROM_INST_TID.equals(base) || mInstSet.AT_INST_TID.equals(base) || mInstSet.PURE_FROM_INST_TID.equals(base);
    }

    // ======================== Monad splitting ========================

    /**
     * HOW MUCH MORE A TAKE HOLDS (2026-12-18): take(n) has room for n less what it has gathered, none once it is full,
     * so a stream handed to it is read no further. Any other instruction, and a take whose count is computed, negative,
     * spanned or pointed, has no bound: null.
     */
    private static cInt room(final Inst inst, final cInt gathered) {
        if (!mInstSet.TAKE_INST_TID.equals(inst.tid().basePath()) || 1 != inst.args().count()
                || !inst.tid().s().isOne() || !inst.tid().p().isOne() || null == gathered.max())
            return null;
        final Obj count = inst.arg(0);
        return !count.isInt() || count.intValue() < 0L ? null : cInt.of(Math.max(0L, count.intValue() - gathered.max()));
    }

    static StatefulMonad split(final BasicSwarmComputer computer, final StatefulMonad monad) {
        if (monad.obj().unique() && (monad.inst().dom().c().isOne() || monad.inst().dom().c().isAny()))
            return monad;
        // a take at the head of the code is handed the stream whole: it reads the stream to its count and closes it
        if (monad.obj() instanceof final LazyObjs stream) {
            final cInt room = room(monad.inst(), cInt.ZERO());
            if (null != room) {
                final Obj taken = stream.take(room).get0();
                stream.close();
                return monad.obj(taken);
            }
        }
        if (monad.inst().dom().c().isZero() && !monad.obj().c().isZeroable())
            throw MTronException.of("monad obj coefficient is greater than inst dom coefficient:" +
                    "\n\t%s [{%s} X=> {%s}] %s", monad.obj(), monad.obj().c(), monad.inst().dom().c(), monad.inst());
        final Analyzer profile = Analyzer.PROFILE.get();
        final long t0 = null == profile ? 0L : System.nanoTime();
        // A STREAM OF UNKNOWN COUNT ({*}, a LazyObjs) is taken a dom's most at a time, as a bag that holds the dom is
        final Tuple.Pair<Obj, Obj> pair =
                null == monad.obj().c().max() || monad.obj().c().gte(monad.inst().dom().c()) ?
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
        clone.at(uri(f(CACHE).extend(ON_HALT)), clone.makeOnHalt(), MUTABLE); // fresh callback bound to the clone
        clone.failCount.set(0);
        return clone;
    }

    /**
     * No-arg constructor that skips objCheckAndSave (used by clone).
     */
    protected BasicSwarmComputer() {
        super();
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
