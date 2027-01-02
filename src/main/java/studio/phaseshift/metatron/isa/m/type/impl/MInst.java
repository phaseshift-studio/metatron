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

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.INST_CTOR_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.TYPE_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.util.Tuple.Triplet;

public class MInst extends MObj implements Inst {

    /**
     * WHETHER EVERY LITERAL IN THIS INSTRUCTION'S ARGUMENTS IS CONSTRUCTED ({@link Inst.Helper#construct(Inst)}), so an
     * apply does not search them again. The one field on an instruction for it (Marko, 2026-12-26: performance over
     * taste): the search goes through every entry of a rec or lst argument, and an instruction is applied once per obj.
     * A change of the arguments clears it ({@link #self}). It is set under the instruction's lock, after the arguments
     * are read and constructed under it, and it is volatile, so a thread that reads it set reads the arguments it was
     * set for.
     */
    private volatile boolean constructed;

    public MInst(final Triplet<Poly, Inst.f, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, null == tid ? Tokens.M_ISA_INST_TID :
                "type".equals(tid.name()) && tid.basePath().equals(fURI.Singleton.f("type"))
                        ? tid.path(TYPE_INST_TID.path()) : tid, vid);
        // T(INST_TID, this.tid(), null, null);
        //if (this.tid().name().equals("inst"))
        //    this.selfTID(this.tid().dom(ALL.maybe()).rng(ALL.maybeSome()));
    }


    @Override
    public Inst clone(final Object jvm, final fURI tid, final fURI vid) {
        return super.clone(jvm, tid, vid);
    }

    @Override
    public Triplet<Poly, Inst.f, Obj> jvm() {
        return (Triplet<Poly, Inst.f, Obj>) this.jvm;
    }

    /**
     * Whether every literal in this instruction's arguments is constructed ({@link #constructed}).
     */
    public boolean constructed() {
        return this.constructed;
    }

    /**
     * State that every literal in this instruction's arguments is constructed ({@link Inst.Helper#construct(Inst)}).
     */
    public void constructed(final boolean constructed) {
        this.constructed = constructed;
    }

    /**
     * New arguments are searched anew: an instruction copied with other arguments (Processor.Helper.applyArgs puts the
     * arguments computed against an lhs on a copy) has not had them searched.
     */
    @Override
    public <O extends Obj> O self(final Object jvm, final fURI tid, final fURI vid) {
        if (jvm != this.jvm)
            this.constructed = false;
        return super.self(jvm, tid, vid);
    }

    @Override
    public Inst c(final cInt c) {
        return (Inst) super.c(c);
    }

    public static Inst instCtor(final fURI rngTID, final Function<Obj, Obj> construct) {
        return instCtor(T(rngTID), construct);
    }

    public static Inst instCtor(final Type rngType, final Function<Obj, Obj> construct) {
        return instC(INST_CTOR_TID.dom(ALL.maybe()).rng(rngType.vid()), lst(rngType), (lhs, inst) -> construct.apply(inst.arg(0)));
    }

    /** Declared types occupy the bracket in slot order. Named arguments retain their keys on the instruction. */
    public static fURI signature(final fURI tid, final Poly args) {
        if (null == tid || null == args || args.isNoObj())
            return tid;
        final List<Obj> slots;
        if (args.isLst())
            slots = args.lstValue();
        else if (args.isRec())
            slots = List.copyOf(args.recValue().values());
        else
            return tid;
        final List<fURI> typeIds = new ArrayList<>(slots.size());
        for (final Obj arg : slots) {
            if (null == arg || arg.isNoObj() || arg.isObjInst())
                return tid;
            final fURI typeId = arg.isType() ? arg.asType().vid() : Obj.Helper.specificTypeId(arg);
            if (null == typeId)
                return tid;
            typeIds.add(typeId);
        }
        return tid.args(typeIds);
    }

    public static Inst instA(final fURI tid) {
        return new MInst(Triplet.with(null, null, NoObj.noobj()), tid, null);
    }

    public static Inst instB(final fURI tid, final Poly args) {
        // An unbound reference can name a declaration without supplying its operands yet.
        final fURI keyed = null != tid && tid.hasArgs() && (null == args || args.isEmpty()) ? tid : signature(tid, args);
        return new MInst(Triplet.with(args, null, NoObj.noobj()), keyed, null);
    }

    public static Inst instC(final fURI tid, final Poly args, final BiFunction<Obj, Inst, Obj> f) {
        final fURI keyed = signature(tid, args);
        return new MInst(Triplet.with(args, Inst.f.of(f), NoObj.noobj()), keyed, null);
    }

    public static Inst instC(final fURI tid, final Poly args, final Function<Obj, Obj> f) {
        final fURI keyed = signature(tid, args);
        return new MInst(Triplet.with(args, Inst.f.of(f), NoObj.noobj()), keyed, null);
    }

    public static Inst instC(final fURI tid, final Poly args, final BiFunction<Obj, Inst, Obj> f, final Obj seed) {
        final fURI keyed = signature(tid, args);
        return new MInst(Triplet.with(args, Inst.f.of(f), seed), keyed, null);
    }

    public static Inst instC(final fURI tid, final Poly args, final String code) {
        final fURI keyed = signature(tid, args);
        return new MInst(Triplet.with(args, Inst.f.of(code), NoObj.noobj()), keyed, null);
    }

    public static Inst instLambda(final BiFunction<Obj, Inst, Obj> f) {
        return instLambda(lst(), f);
    }

    public static Inst instLambda(final Lst args, final BiFunction<Obj, Inst, Obj> f) {
        return instC(Tokens.LAMBDA_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), args, f);
    }

    public static Inst instLambda(final String name, final BiFunction<Obj, Inst, Obj> f) {
        return instC(fURI.Singleton.f(Tokens.LAMBDA + name), lst(), f);
    }

    public static Inst instLambda(final String name, final fURI dom, final fURI rng, final BiFunction<Obj, Inst, Obj> f) {
        return instC(fURI.Singleton.f(Tokens.LAMBDA + name).dom(dom).rng(rng), lst(), f);
    }


    public static Inst instLambda(final fURI dom, final fURI rng, final BiFunction<Obj, Inst, Obj> f) {
        return instC(Tokens.LAMBDA_TID.dom(dom).rng(rng), lst(), f);
    }

    public static Inst instLambda(final fURI dom, final fURI rng, final Poly args, final BiFunction<Obj, Inst, Obj> f) {
        return instC(Tokens.LAMBDA_TID.dom(dom).rng(rng), args, f);
    }

    public static Inst instLambda(final fURI furi, final Poly args, final BiFunction<Obj, Inst, Obj> f) {
        return instC(fURI.Singleton.f(Tokens.LAMBDA + furi.toString()), args, f);
    }

    /**
     * A lambda whose domain is the lhs alone — the {@code inst} argument is simply ignored, so an
     * arm that does not need the instruction itself is written {@code in -> ...} instead of
     * {@code (in, ignored) -> ...}.
     */
    public static Inst instLambda(final Function<Obj, Obj> f) {
        return instC(Tokens.LAMBDA_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(T(ALL.maybeSome())), f);
    }

    public static Inst instLambda(final Lst args, final Function<Obj, Obj> f) {
        return instC(Tokens.LAMBDA_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), args, f);
    }

    public static Inst instLambda(final fURI dom, final fURI rng, final Function<Obj, Obj> f) {
        return instC(Tokens.LAMBDA_TID.dom(dom).rng(rng), lst(T(ALL.maybeSome())), f);
    }

    @Override
    public int hashCode() {
        return this.isNoObj() ? Obj.Helper.objHashCode(this) : Objects.hash(this.tid.polyLess(), this.vid);
    }

    @Override
    public boolean equals(final Object other) {
        // the same instruction is equal at no cost: a fixpoint compares every instruction of a pass, most
        // untouched, and each polyLess() below builds a uri
        if (this == other)
            return true;
        // a zero-coefficient inst is the one zero, as noobj (itself an Inst) already says from its side
        if (this.isNoObj() && other instanceof Obj otherObj && otherObj.isNoObj())
            return true;
        // AN INSTRUCTION'S IDENTITY IS THE OPERATION, NOT THE CONTRACT'S WRITTEN FORM: the tid's `args` component is
        // the declared argument TYPES (a rendering of what the args poly already carries), so it is compared
        // transparently and SYMMETRICALLY — the previous rule stripped it only when `this.args()` was set, which made
        // equality depend on which side asked. The contract itself is compared by `args()` below.
        return (other instanceof Inst otherInst) &&
                Objects.equals(this.tid.polyLess(), otherInst.tid().polyLess()) &&
                Objects.equals(this.args(), otherInst.args()) &&
                Objects.equals(this.f(), otherInst.f()) &&
                Objects.equals(this.vid, otherInst.vid());
        /*Objects.equals(this.value,((Obj) other).value())*/
    }
}
