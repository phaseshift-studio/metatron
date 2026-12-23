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
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ComputerPlan;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static studio.phaseshift.metatron.Tokens.BLOCK;
import static studio.phaseshift.metatron.Tokens.CODE;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_RAW_COMPUTER_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** Applies a proved stateless, scalar chain directly to its value. */
public final class RawComputer extends SingleComputer {
    public RawComputer(final Map<Obj, Obj> state, final fURI tid, final fURI vid) {
        super(state, tid, vid, rawPlan(state));
    }

    private static ComputerPlan rawPlan(final Map<Obj, Obj> state) {
        return ComputerPlan.select(state.getOrDefault(uri(CODE), noobj()).asCode()) == ComputerPlan.RAW
                ? ComputerPlan.RAW : ComputerPlan.SWARM;
    }

    private RawComputer(final Code code) {
        super(mutableMap(uri(CODE), code), MACH_RAW_COMPUTER_TID, null, ComputerPlan.RAW);
    }

    static RawComputer of(final Code code) {
        return new RawComputer(code);
    }

    /** Execute a stateless scalar argument inside the caller's computer. */
    public static Obj apply(final Code code, final Obj input) {
        return apply(code, input, () -> true, false);
    }

    /** A local body carries scalar values directly until its result needs swarm scheduling. */
    public static Obj applyLocal(final Code code, final Obj input) {
        System.err.println("DBG applyLocal code=" + code + " failHalt=" + Tracer.Helper.failHalt());
        if (Tracer.Helper.failHalt() < 0)
            return Machine.current().processor().apply(Code.wrapStart(input, code), ComputerPlan.SWARM).apply(noobj());
        return apply(code, input, () -> true, true);
    }

    @Override
    protected Obj runChain(final Code code, final Obj input) {
        return apply(code, input, this::advance, false);
    }

    private static Obj apply(final Code code, final Obj input, final BooleanSupplier advance, final boolean local) {
        // the run's profile, read once: an argument is prepared to run here only while nothing profiles
        // (Processor.Helper), so under a profile this loop is a raw computer's own chain
        final Analyzer profile = Analyzer.PROFILE.get();
        Obj value = input;
        final List<Inst> steps = code.codeValue();
        for (int index = 0; index < steps.size(); index++) {
            if (!advance.getAsBoolean()) return interrupted();
            final Inst step = steps.get(index);
            if (index > 0 && value.isNoObj() && !step.dom().c().isZeroable()) return value;
            final Obj before = value;
            if (local && FROM_INST_TID.equals(step.tid().basePath()))
                value = Space.Helper.streamed(() -> step.apply(before));
            else
                value = null == profile ? step.apply(value) : profiled(profile, steps, index, value);
            if (local && (value.isFail() || value.isObjs() || value.isCode() || !value.isNoObj() && !value.unique())) {
                System.err.println("DBG applyLocal continueAfter step=" + step + " valueClass=" + value.getClass().getSimpleName()
                        + " fail=" + value.isFail() + " objs=" + value.isObjs() + " code=" + value.isCode()
                        + " unique=" + value.unique());
                return BasicSwarmComputer.continueAfter(code, step, before, value);
            }
            if (value.isFail()) return value;
            // Iterating unblocked code runs it. Continue from its answers without replaying this step.
            if (value.isCode() && !value.tid().hasQ(BLOCK))
                return continueWith(code, index + 1, value.iterator(), advance);
        }
        return value;
    }

    /**
     * A PROFILED RAW STEP RECORDS WHAT A MONAD'S STEP RECORDS (Marko, 2026-12-20), so a profile keeps the raw plan: its
     * propagation, its apply, its out-flow and the next step's in-flow. Two differences remain: a raw chain moves to its
     * next step by index, so it records no {@code apply/next}, and it returns at a fail where a monad walks the fail on
     * through the steps after it, so a raw run's rows end at the step that failed.
     */
    private static Obj profiled(final Analyzer profile, final List<Inst> steps, final int index, final Obj value) {
        final Inst step = steps.get(index);
        Processor.Helper.countPropagation(profile, value);
        final long t0 = System.nanoTime();
        final Obj result = step.apply(value);
        Processor.Helper.timeApply(profile, step, System.nanoTime() - t0);
        Processor.Helper.flowOut(profile, step, result);
        if (index + 1 < steps.size() && !result.isFail())
            Processor.Helper.flowIn(profile, steps.get(index + 1), result);
        return result;
    }
}
