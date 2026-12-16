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

import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;

import static studio.phaseshift.metatron.Tokens.DOM;
import static studio.phaseshift.metatron.Tokens.MONAD_IN;
import static studio.phaseshift.metatron.Tokens.MONAD_OUT;
import static studio.phaseshift.metatron.Tokens.RNG;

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
        boolean scattered = false;
        final var steps = code.codeValue();
        for (int index = 0; index < steps.size(); index++) {
            final Inst step = steps.get(index);
            if (!step.hasf() || !step.f().isLambda() || !unit(step) || step.tid().hasQ(MONAD_OUT))
                return SWARM;
            final Inst.Form form = step.form();
            final var domain = step.dom().c();
            if (step.isGather() || form == Inst.Form.fork || form == Inst.Form.join || form == Inst.Form.catcher
                    || !(domain.isOne() || domain.isMaybe() || (index == 0 && form == Inst.Form.initial))
                    || !(scalarRange(step) || step.isScatter() || step.isFlatMap() || form == Inst.Form.flatmapper))
                return SWARM;
            // Depth-first traversal may interleave siblings differently from the swarm's queue.
            if (scattered && !step.isPure()) return SWARM;
            scattered |= !scalarRange(step);
            if (step.tid().hasQ(MONAD_IN)) {
                final String lens = step.tid().q(MONAD_IN);
                if ("+".equals(lens)) return SWARM;
                needsMonad = true;
            }
        }
        if (!code.isResolved(true) || !Resolver.Helper.isNumbered(code)) return SWARM;
        return needsMonad || scattered ? SINGLE : RAW;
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

}
