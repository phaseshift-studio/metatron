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

package studio.phaseshift.metatron.isa.m.type.impl;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.type.FiberedRec;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static studio.phaseshift.metatron.Tokens.RNG;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A {@link FiberedRec} over an {@link MRec}: a bundle's fields, read through its fibers.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MFiberedRec extends MRec implements FiberedRec {

    private MFiberedRec() {
        super();
    }

    /**
     * {@code bundle} as a fibered rec: itself when it is one, else a wrapper over its fields — no copy, no check and no
     * write, since the fields, type and address are the bundle's own.
     */
    public static FiberedRec fiberedRec(final Rec bundle) {
        return bundle instanceof FiberedRec fibered ? fibered
                : (FiberedRec) new MFiberedRec().self(bundle.jvm(), bundle.tid(), bundle.vid());
    }

    @Override
    public List<fURI> fibers() {
        return this.type().fibers();
    }

    @Override
    public Obj lift(final Inst inst) {
        // A RANGE THE CALLER WRITES DECIDES (Marko, 2026-12-15): ?human<= (the bundle's type) lifts and ?ninja<= (any
        // other) projects, its answers held to that range. It is read from a call that reaches the bundle unbound, as
        // a written call does: a call the compiler bound ahead of the bundle (a stream's member, typed #) carries its
        // overload's own range, which decides nothing, so start(*kai,*jin).hurt(2) lifts. The fibers take a written
        // range's call without it
        final Type written = FiberedRec.Helper.written(inst);
        final Inst step = null != written ? inst.tid(inst.tid().removeQ(RNG)) : inst;
        final List<fURI> reached = new ArrayList<>();
        final List<Obj> held = new ArrayList<>();
        final List<Obj> answers = new ArrayList<>();
        boolean keeps = true;
        for (final fURI fiber : this.fibers()) {
            // a slot with a span or a branch is read, written and updated at every place it reaches
            // (FiberedRec.Helper.places); a call does not lift along it yet
            if (!fiber.p().isOne() || fiber.basePath().hasBranches())
                continue;
            // a fiber is read at the bundle's own level: its value, not the keys its sibling fibers share with it
            final Obj value = Rec.Helper.atToggle(this, uri(fiber), true);
            if (value.isNoObj())
                continue;
            // ONE LEVEL DEEP: a fiber resolves the call against the object it holds, so a bundle at a fiber is
            // applied to as itself and never lifted again
            final Inst cinst = step.hasf() ? step : step.resolve(value);
            if (!FiberedRec.Helper.applicable(false, value, cinst, step))
                continue;
            // a SPANNED call walks its runs on the fiber's value (Inst.Helper.runs); any other call is invoked as
            // bound, on the value at the count it holds, so a reducer folds every copy
            final Obj rhs = cinst.tid().s().isOne() ? Processor.Helper.invoke(value, cinst, step) : cinst.apply(value);
            if (rhs.isUncaughtFail())
                return rhs;
            // A FIBER THAT CHANGES TYPE MAKES THE CALL A PROJECTION (Marko, 2026-11-09), judged by type alone: a count
            // is no type (Marko, 2026-12-15), so each answer is compared as one copy. Asked of the fiber, never of the
            // rebuilt bundle: a bundle is also what any of its fibers is, so the bundle's own test passes on another
            // fiber's account.
            // A NAMESPACE-QUALIFIED FIBER IS NEVER HELD: it belongs to the wild fiber (`rec[geo:+]`), and the rec it
            // wraps is a feature whose geometry ANSWERS — the result surfaces rather than being written back
            final Obj type = Type.Helper.unit(value.type());
            keeps = keeps && FiberedRec.Helper.writtenBack(fiber)
                    && rhs.stream().allMatch(answer -> Type.Helper.unit(answer).test(type));
            reached.add(fiber);
            held.add(value);
            answers.add(rhs);
        }
        if (reached.isEmpty())
            return noobj();
        final boolean lifts = null != written ? this.testByID(Type.Helper.unit(written)) : keeps;
        if (lifts && !keeps)
            return fail("%s asks for the bundle, but a fiber's answer is no longer its type or the fiber is never"
                    + " written back", inst);
        if (!lifts) {
            // the results of the instruction, summed (fight: ninja => str answers the str), of the written range if any
            final Obj projected = objs(answers.stream().filter(answer -> !answer.isNoObj()).iterator());
            final Obj range = null != written ? Type.Helper.unit(written) : null;
            return null != range && projected.stream().anyMatch(answer -> !Type.Helper.unit(answer).test(range))
                    ? fail("%s projects to %s, which is not of its written range", inst, projected)
                    : projected;
        }
        // A CHANGE OF COUNT DOES NOT PROJECT BY ITSELF (Marko, 2026-12-15): the bundle takes its fibers' answers one
        // combination at a time, counted by the product of the answers' copies, so a fiber that answers nothing
        // leaves no bundle (a lifted filter is a conjunction) and a fiber that answers several makes a bundle for
        // each. A FIBER HOLDS WHAT IT HELD: an answer goes back as one copy where the fiber held one, and as it came
        // where the fiber held several
        List<Rec> bundles = List.of(rec(new LinkedHashMap<>(this.jvm())));
        for (int i = 0; i < reached.size(); i++) {
            final fURI fiber = reached.get(i);
            final boolean single = Obj.Helper.copies(held.get(i)).isOne();
            final List<Rec> next = new ArrayList<>();
            for (final Rec partial : bundles)
                for (final Obj answer : answers.get(i).stream().toList())
                    next.add(single
                            ? partial.at(fiber, Obj.Helper.oneCopy(answer))
                                    .c(partial.c().mult(Obj.Helper.copies(answer))).asRec()
                            : partial.at(fiber, answer));
            bundles = next;
        }
        // one bundle at one copy is the call's one answer: the bundle as it was read, its fibers moved, written back at
        // its address. Several, or copies, are values, and none of them is written back
        if (1 == bundles.size() && bundles.getFirst().c().isOne())
            return this.clone(bundles.getFirst().jvm(), this.tid(), this.vid());
        return objs(bundles.stream().map(bundle ->
                this.clone(bundle.jvm(), this.tid(), null).c(c -> c.mult(bundle.c()))));
    }
}
