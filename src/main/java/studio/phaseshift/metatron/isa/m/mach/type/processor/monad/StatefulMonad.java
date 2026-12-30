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

package studio.phaseshift.metatron.isa.m.mach.type.processor.monad;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Monad;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MONAD_TID;

/**
 * A monad that carries its state through the code — and, while a run is profiled ({@link Analyzer#PROFILE}), records
 * its steps into that run as every computer does ({@link Processor.Helper}): its propagation, each apply, and each
 * instruction's flow out and in, plus the move to the next instruction ({@code apply/next}), which only a monad makes.
 * A run nobody profiles reads the thread-local once per step and measures nothing.
 */
public interface StatefulMonad extends Monad<Lst> {

    /**
     * diagnostic: record this monad's propagation into the run's profile — its coefficient magnitude (the number of
     * elements it carries when bulked) is added to the running sum, for the bulk-compression ratio.
     */
    default void countPropagation() {
        final Analyzer profile = Analyzer.PROFILE.get();
        if (null != profile)
            Processor.Helper.countPropagation(profile, this.obj());
    }

    @Override
    StatefulMonad clone(final Object jvm, final fURI tid, final fURI vid);

    @Override
    Lst jvm();

    default StatefulMonad nextInst() {
        return this.jvm(lst(CommonUtil.arrayList(this.obj(), this.code().nextInst(this.inst()), this.state(), this.code())));
    }

    default StatefulMonad next(final Obj obj) {
        final Code code = this.code();
        final Rec state = code.tid().hasQ(PATH) ? this.accruePath(obj) : this.state();
        final Analyzer profile = Analyzer.PROFILE.get();
        final long t0 = null == profile ? 0L : System.nanoTime();
        final Inst nxt = code.nextInst(this.inst());
        if (null != profile) {
            profile.record(Processor.APPLY_NEXT_PROBE, System.nanoTime() - t0);
            Processor.Helper.flowOut(profile, this.inst(), obj);
            Processor.Helper.flowIn(profile, nxt, obj);
        }
        return this.jvm(lst(CommonUtil.arrayList(obj, nxt, state, code)));
    }

    /**
     * accrete the traversed path — append the applied inst and its result obj to the path accumulator
     */
    default Rec accruePath(final Obj obj) {
        return this.state().at(uri(PATH), this.path().add(this.inst()).add(obj)).as();
    }

    default Lst loopStack() {
        return this.state().at(LOOP).orElse(lst0()).asLst();
    }

    default Int loop() {
        final List<Obj> stack = this.loopStack().jvm();
        return stack.isEmpty() ? jnt(0) : jnt(stack.get(stack.size() - 1).intValue());
    }

    default StatefulMonad incrLoop(final int incr) {
        final List<Obj> stack = new ArrayList<>(this.loopStack().jvm());
        if (stack.isEmpty())
            stack.add(jnt(incr));
        else
            stack.set(stack.size() - 1, jnt(stack.get(stack.size() - 1).intValue() + incr));
        return this.state(this.state().at(uri(LOOP), lst(stack)).as());
    }

    default StatefulMonad pushLoop() {
        final List<Obj> stack = new ArrayList<>(this.loopStack().jvm());
        stack.add(jnt(0));
        return this.state(this.state().at(uri(LOOP), lst(stack)).as());
    }

    /**
     * Pop the loop counter stack — called when a repeat invocation exits so a
     * chained repeat starts its counter at 0.
     */
    default StatefulMonad popLoop() {
        final List<Obj> stack = new ArrayList<>(this.loopStack().jvm());
        if (!stack.isEmpty())
            stack.remove(stack.size() - 1);
        return this.state(this.state().at(uri(LOOP), lst(stack)).as());
    }

    default boolean isLoopback() {
        return this.state().at(uri(LOOPBACK)).orElse(BOOL_FALSE).boolValue();
    }

    default StatefulMonad loopback(final boolean loopback) {
        return this.state(this.state().at(uri(LOOPBACK), bool(loopback)).as());
    }

    default Rec state() {
        // a zero (absent) state reads as the empty one
        return this.jvm().asLst().jvm().get(2).orElse(rec0());
    }

    default Inst inst() {
        return this.jvm().asLst().jvm().get(1).c(c -> c.mult(this.c())).as();
    }

    default Obj obj() {
        final Obj inner = this.jvm().asLst().jvm().getFirst();
        return inner.isObjs() ? inner : inner.c(c -> c.mult(this.c()));
    }

    default Code code() {
        final Obj held = this.jvm().asLst().jvm().get(3);
        final Obj code = held.isNoObj() ? MCode.code(List.of(noobj())) : held;
        return code.c(c -> c.mult(this.c())).as();
    }

    /**
     * the traversed path — the accreted chain {@code [morph, obj, morph, obj, …]}
     */
    default Lst path() {
        return this.state().at(uri(PATH)).orElse(lst0()).asLst();
    }

    /**
     * the {@code monad_in=<uri>} read lens — the component space is a uri path:
     * <ul>
     *   <li>{@code obj}/{@code inst}/{@code code}/{@code state} — the four positional fields</li>
     *   <li>{@code state/<field>} — a nested read into the state rec (e.g. {@code state/loop}, {@code state/path})</li>
     *   <li>{@code +} — the whole monad's contents {@code [obj, inst, state, code]} (never the {@code PCMonad} object)</li>
     * </ul>
     */
    default Obj component(final fURI name) {
        if ("+".equals(name.name()))
            return this.jvm();
        final List<String> path = name.path();
        if ("state".equals(path.isEmpty() ? "" : path.getFirst()) && path.size() > 1) {
            final fURI field = name.tail(path.size() - 1);
            return switch (field.name()) {
                case "loop" -> this.loop();   // the loop counter (top of stack)
                case "path" -> this.path();   // the traversed path
                default -> this.state().at(uri(field)).orElse(noobj());
            };
        }
        return switch (name.name()) {
            case "obj" -> this.obj();
            case "inst" -> this.inst();
            case "code" -> this.code();
            case "state" -> this.state();
            default -> this.state().at(uri(name)).orElse(noobj());
        };
    }

    /**
     * rebuild a monad from its contents {@code [obj, inst, state, code]} — the inverse of
     * {@link #component(fURI) component("+")}. This is the only way a {@code monad_in=+} lens
     * hands an instruction the monad's parts (as a plain list) without exposing the {@code PCMonad}.
     */
    static StatefulMonad of(final Obj contents) {
        final Lst jvm = contents.asLst();
        return BasicStatefulMonad.statefulMonad(
                jvm.jvm().getFirst(),
                jvm.jvm().get(1).as(),
                jvm.jvm().get(2).orElse(rec0()),
                jvm.jvm().get(3).orElse(MCode.code(List.of(noobj()))));
    }


    @Override
    StatefulMonad tid(final fURI tid);

    @Override
    default StatefulMonad c(final cInt c) {
        return (StatefulMonad) Monad.super.c(c);
    }

    @Override
    default StatefulMonad c(final Function<cInt, cInt> func) {
        return (StatefulMonad) Monad.super.c(func);
    }

    @Override
    default StatefulMonad c(final Long exact) {
        return this.c(cInt.of(exact));
    }

    default StatefulMonad obj(final Obj obj) {
        return this.clone(lst(obj, this.inst(), this.state(), this.code()), this.tid(), this.vid());
    }

    default StatefulMonad inst(final Inst inst) {
        return this.clone(lst(this.obj(), inst, this.state(), this.code()), this.tid(), this.vid());
    }

    default StatefulMonad state(final Rec state) {
        return this.clone(lst(this.obj(), this.inst(), state, this.code()), this.tid(), this.vid());
    }


    @Override
    default Type dom() {
        return T(MACH_MONAD_TID);
    } // TODO: is this what we need?

    @Override
    default Type rng() {
        return T(MACH_MONAD_TID);
    }

    @Override
    StatefulMonad clone();

    @Override
    default Obj apply() {
        if (this.halted())
            return this;
        final fURI tid = this.inst().tid();
        // read lens: which component to feed the instruction (default obj)
        final fURI in = tid.hasQ(MONAD_IN) ? f(tid.q(MONAD_IN)) : null;
        final Obj input = null == in ? this.obj() : this.component(in);
        final Analyzer profile = Analyzer.PROFILE.get();
        final long t0 = null == profile ? 0L : System.nanoTime();
        // A SPAN IS A RUN, NOT A POINT: inst() writes the monad's multiplicity into the inst's coefficient with c(count),
        // which folds a span into the point. A spanned inst runs as written, on the obj at the monad's multiplicity, so
        // the multiplicity counts once and never once a step (Inst.apply traversals the run)
        final Inst written = this.jvm().asLst().jvm().get(1).as();
        final Obj result;
        if (written.tid().s().isOne())
            result = this.inst().apply(input);
        else {
            final Obj lhs = this.c().isOne() ? input : input.c(c -> c.mult(this.c()));
            // AN OPEN SPAN A TAKE(N) READS IS RUN AS A STREAM (Inst.Helper#apply): the take is a gather that fires once
            // and the swarm cuts its read, so it reads the prefix it needs of the span's runs and the traversal stops
            // there. A span whose step is not pure runs every run, as the swarm's cut leaves what is not pure running
            final cInt span = written.tid().s();
            final Inst next = null == span.min() || null != span.max() ? null : this.code().nextInst(this.inst());
            result = Inst.Helper.apply(lhs, written, null != next && !next.isNoObj() && next.isGather()
                    && null != Processor.Helper.remainingLHS(next, cInt.ZERO()) && written.isPure());
        }
        if (null != profile) {
            // the clock first: rebuilding the inst (a tid clone for a bulked monad) is no part of the apply
            final long elapsed = System.nanoTime() - t0;
            Processor.Helper.timeApply(profile, this.inst(), elapsed);
        }
        // write lens: where the result is received (default obj). '+' = the monad's new contents,
        // returned raw for the machine to re-queue; other write-targets are future work.
        if (tid.hasQ(MONAD_OUT) && "+".equals(f(tid.q(MONAD_OUT)).name())) {
            // terminal output: next() is never called for this inst (no successor), so record its
            // out-flow here — a gather (sum?int<=int{*}) emits one monad carrying its coefficient.
            if (null != profile && !result.isNoObj())
                Processor.Helper.flowOut(profile, this.inst(), result);
            return result;
        }
        return this.next(result);
    }


}
