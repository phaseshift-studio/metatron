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
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ComputerPlan;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.util.IteratorUtil;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SINGLE_COMPUTER_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.processor.monad.BasicStatefulMonad.statefulMonad;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** Advances one monad at a time, keeping local scatter continuations in encounter order. */
public class SingleComputer extends AbstractComputer {
    private final ComputerPlan plan;
    private final Code plannedCode;
    private boolean started;

    public SingleComputer(final Map<Obj, Obj> state, final fURI tid, final fURI vid) {
        this(state, tid, vid, ComputerPlan.select(state.getOrDefault(uri(CODE), noobj()).asCode()));
    }

    protected SingleComputer(final Map<Obj, Obj> state, final fURI tid, final fURI vid, final ComputerPlan plan) {
        super(state, tid, vid, new AtomicInteger());
        this.plan = plan;
        this.plannedCode = this.code();
    }

    static SingleComputer of(final Code code) {
        return new SingleComputer(mutableMap(uri(CODE), code), MACH_SINGLE_COMPUTER_TID, null, ComputerPlan.SINGLE);
    }

    @Override
    public Obj apply(final Obj input) {
        final Runnable run;
        synchronized (this) {
            if (this.started) return this.future.isDone() ? this.jvm().getOrDefault(uri(RHS), noobj()) : this;
            this.started = true;
            this.lhs = input;
            this.jvm().put(uri(TIME), mathInstSet.nowDatetime());
            run = this.createTask();
        }
        run.run();
        return this.await(0);
    }

    @Override
    public synchronized FutureObj<Obj> applyAsync(final Obj input) {
        if (this.started) return this.future;
        this.started = true;
        return super.applyAsync(input);
    }

    @Override
    boolean isRunning() {
        return !uri(STOP).equals(this.state()) || super.isRunning();
    }

    @Override
    protected final Obj run(final Analyzer statistics) {
        final Obj input = this.lhs.isMonad() ? this.lhs.asMonad().obj() : this.lhs;
        final Code code = this.code();
        if (code != this.plannedCode || !accepts(input, code) || this.plan == ComputerPlan.SWARM)
            return BasicSwarmComputer.of(code).apply(this.lhs);
        final Obj result = this.plan == ComputerPlan.SINGLE ? this.runMonads(code, input) : this.runChain(code, input);
        if (result.isUncaughtFail()) {
            Analyzer.Helper.incr(statistics, Processor.FAIL_PROBE, 1L);
            MFail.incrStackWrap(result.asFail(), MFail.failStackPattern(this.vid()));
        }
        return result;
    }

    private static boolean accepts(final Obj input, final Code code) {
        return !code.codeValue().isEmpty() && (code.codeValue().getFirst().isInitial()
                ? input.isNoObj() : !input.isObjs() && !input.isType() && input.unique());
    }

    protected Obj runChain(final Code code, final Obj input) {
        return this.runMonads(code, input);
    }

    private Obj runMonads(final Code code, final Obj input) {
        return apply(code, input, this.lhs, this::advance);
    }

    /** Execute a proved one-monad argument inside the caller's computer. */
    public static Obj apply(final Code code, final Obj input) {
        return apply(code, input.isMonad() ? input.asMonad().obj() : input, input, () -> true);
    }

    private static Obj apply(final Code code, final Obj input, final Obj source, final BooleanSupplier advance) {
        final Code pathCode = Code.Helper.computesPath(code) ? code.tid(code.tid().addQ(PATH)) : code;
        final StatefulMonad first = statefulMonad(input, pathCode.codeValue().getFirst(),
                source.isMonad() ? source.asMonad().state() : rec0(), pathCode);
        return run(first, new ArrayDeque<>(), advance);
    }

    /** Continue a raw chain from the values emitted by a code result. */
    static Obj continueWith(final Code code, final int index, final Iterator<Obj> values, final BooleanSupplier advance) {
        if (index == code.codeValue().size()) return objs(values);
        final Deque<Iterator<StatefulMonad>> pending = new ArrayDeque<>();
        pending.addLast(IteratorUtil.map(values, value -> statefulMonad(value, code.codeValue().get(index), rec0(), code)));
        return run(next(pending), pending, advance);
    }

    private static Obj run(final StatefulMonad first, final Deque<Iterator<StatefulMonad>> pending, final BooleanSupplier advance) {
        StatefulMonad monad = first;
        final List<Obj> answers = new ArrayList<>();
        while (null != monad) {
            if (!advance.getAsBoolean()) return interrupted();
            if (monad.halted()) {
                monad.obj().iterator().forEachRemaining(answers::add);
                monad = next(pending);
                continue;
            }
            // A scalar with multiple copies feeds a unit input one copy at a time.
            if (!monad.obj().isNoObj() && !monad.obj().unique()) {
                final var parts = monad.obj().take(cInt.ONE());
                if (!parts.get1().isNoObj()) pending.addLast(List.of(monad.obj(parts.get1())).iterator());
                monad = monad.obj(parts.get0());
            }
            monad.countPropagation();
            final StatefulMonad continuation = monad.apply().as();
            final Obj result = continuation.obj();
            if (result.isNoObj()) {
                if (continuation.zombie() && continuation.inst().dom().c().isZeroable())
                    pending.addLast(List.of(continuation).iterator());
            } else if (continuation.halted()) {
                result.iterator().forEachRemaining(answers::add);
            } else if (result.isObjs() || result.isCode() && !result.tid().hasQ(BLOCK)) {
                pending.addLast(IteratorUtil.map(result.iterator(), continuation::obj));
            } else if (pending.isEmpty()) {
                monad = continuation;
                continue;
            } else {
                pending.addLast(List.of(continuation).iterator());
            }
            monad = next(pending);
        }
        return objs(answers);
    }

    private static StatefulMonad next(final Deque<Iterator<StatefulMonad>> pending) {
        while (!pending.isEmpty()) {
            if (pending.getFirst().hasNext()) return pending.getFirst().next();
            pending.removeFirst();
        }
        return null;
    }

    protected final boolean advance() {
        return !this.stopping() && (!this.pausing() || this.park()) && !Thread.currentThread().isInterrupted();
    }

    protected static Obj interrupted() {
        return fail("machine interrupted");
    }
}
