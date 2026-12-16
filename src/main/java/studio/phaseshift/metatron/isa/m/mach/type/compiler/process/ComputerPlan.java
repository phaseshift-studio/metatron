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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.process;

import studio.phaseshift.metatron.isa.m.mInsts;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.of;

/**
 * The execution model proved by resolved code. Gathers need shared input. Local scatter is
 * depth-first in a single computer, and a state-free chain of scalar steps can carry raw values.
 * A last instruction's range describes one invocation, so a filter after scatter does not
 * imply that the chain as a whole produces at most one result.
 */
public enum ComputerPlan {
    RAW, SINGLE, SWARM;

    public static ComputerPlan select(final Code code) {
        if (!plain(code)) return SWARM;
        boolean needsMonad = false;
        final var steps = code.codeValue();
        for (int index = 0; index < steps.size(); index++) {
            final Inst step = steps.get(index);
            if (!step.hasf() || !step.f().isLambda() || !unit(step) || step.isCatch()
                    || step.isBranching() || step.isGather() || step.tid().hasQ(MONAD_OUT)
                    || !(scalarRange(step) || step.isScatter() || step.isFlatMap())
                    || !(step.dom().c().isOne() || (index == 0 && literalStart(step))))
                return SWARM;
            if (step.isScatter() || step.isFlatMap()) needsMonad = true;
            // These lenses only read from the current monad. A body receiving the whole
            // monad can return a changed continuation and requires the full execution loop.
            if (step.tid().hasQ(MONAD_IN)) {
                final String lens = step.tid().q(MONAD_IN);
                if (!"obj".equals(lens) && !"state/loop".equals(lens) && !"state/path".equals(lens))
                    return SWARM;
                needsMonad = true;
            }
            if (!literalStart(step) && !Obj.ObjType.isMonadReader(step)
                    && !(Obj.ObjType.isNativeRightShift(step) && step.args().elements().allMatch(Inst.Helper::isPure))
                    && !step.isPure()) return SWARM;
        }
        if (!code.isResolved(true) || !Resolver.Helper.isNumbered(code)) return SWARM;
        return needsMonad ? SINGLE : RAW;
    }

    /** Refine the broad range of the native shift when the caller supplies one integer pair. */
    public static Code refineIntegerPairProjection(final Code code) {
        final var steps = code.codeValue();
        if (plain(code) && steps.size() == 2) {
            final Inst shift = steps.getFirst();
            final Inst eq = steps.getLast();
            if (RSHIFT_INST_TID.equals(shift.tid().basePath()) && Obj.ObjType.isNativeRightShift(shift)
                    && EQ_INST_TID.equals(eq.tid().basePath()) && mInsts.equalityComparison(eq)
                    && INT_TID.equals(shift.arg(0).tid()) && (shift.arg(0).intValue() == 0 || shift.arg(0).intValue() == 1)
                    && INT_TID.equals(eq.arg(0).tid()) && scalarRange(eq)
                    && steps.stream().allMatch(step -> unit(step) && step.dom().c().isOne()
                    && !step.tid().hasQ(MONAD_IN) && !step.tid().hasQ(MONAD_OUT)))
                return of(List.of(shift.rng(INT_TYPE), eq), code.tid(), code.vid());
        }
        return code;
    }

    private static boolean plain(final Code code) {
        return !code.codeValue().isEmpty() && code.c().isOne()
                && code.tid().qMap().keySet().stream().allMatch(key -> DOM.equals(key) || RNG.equals(key));
    }

    private static boolean unit(final Inst step) {
        return step.tid().s().isOne() && step.tid().p().isOne();
    }

    private static boolean scalarRange(final Inst step) {
        return step.rng().c().isOne() || step.rng().c().isMaybe() || step.rng().c().isZero();
    }

    private static boolean literalStart(final Inst step) {
        return step.isInitial() && START_INST_TID.equals(step.tid().basePath())
                && step.arg(0).isValue() && step.arg(0).c().isOne();
    }
}
