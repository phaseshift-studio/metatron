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

package studio.phaseshift.metatron.isa.m;

import net.objecthunter.exp4j.ExpressionBuilder;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.algebra.AlgebraTool;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.BasicStatefulMonad;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.*;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.*;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * the /m instructions, declared — one slice per carrier, in the structure {@code catInstSet}'s supporting classes use.
 * every entry states all four facets in one chain, documentation colocated with what it documents: the contract
 * ({@code tid(tid, desc)}, {@code dom(dom, desc)}, {@code rng(rng, desc)}, {@code argLst(type, desc)}, {@code seed}),
 * the implementation ({@code body}), the docs ({@code ?docq}, written by the builder) and the process laws
 * ({@code ?decq}, staged by the builder and published on first read). a type's algebra is declared at the type
 * ({@link mTypes}); this class declares what its operations do.
 *
 * <p>what stays in a type's own class: the retired LawTable's rows moved here as the builder learned to state their
 * laws, an {@code inverse} (the sound {@code as} directions) and a {@code derivation} (int's {@code minus}, real's
 * {@code minus}/{@code div}). an entry that remains in its type's class ({@code Int.IntType}, …) declares no law,
 * inverse or derivation, or has a body that needs a helper this slice cannot import; each of those classes says
 * which, and why.
 * <p>a declaration is keyed by the instruction's n-tid ({@code tid(op).dom(A).rng(B)}): the builder stages it at that
 * address's {@code ?decq}, which is where {@link studio.phaseshift.metatron.algebra.Law.Helper} reads it, and
 * {@link studio.phaseshift.metatron.algebra.Law.Helper#derivations()} keeps one defining equation per address.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class mInsts {

    private static long shift(final Obj shift) {
        if (!shift.c().isOne())
            throw MTronException.of("a shift is an integer, and %s, with a point coefficient, is a sum of shifts", shift);
        return shift.intValue();
    }

    /**
     * repeat()'s probes in a profiled run: each pass, and the phases a pass is made of
     */
    private static final fURI REPEAT_LOOP_PROBE = f(REPEAT).extend(LOOP);

    private static final fURI REPEAT_STATE_PROBE = f(REPEAT).extend(STATE);
    private static final fURI REPEAT_ESC_PROBE = f(REPEAT).extend(ESC);
    private static final fURI REPEAT_EMIT_PROBE = f(REPEAT).extend(EMIT);
    private static final fURI REPEAT_UNTIL_PROBE = f(REPEAT).extend(UNTIL);
    private static final fURI REPEAT_CODE_PROBE = f(REPEAT).extend(CODE);

    private static final BiFunction<Obj, Inst, Obj> EQ_PREDICATE = (lhs, inst) -> MBool.bool(equal(lhs, inst.arg(0)));
    private static final BiFunction<Obj, Inst, Obj> NEQ_PREDICATE = (lhs, inst) -> MBool.bool(!equal(lhs, inst.arg(0)));

    /**
     * eq's equality: the rhs in the lhs's type ({@link Law#align}) compared, and the middle true (Marko, 2026-12-18):
     * two renderings of one polynomial, factored, expanded or mixed, are equal, as values compare by their facts
     * ({@link Poly.Helper#normalForm}). nothing equal as written is unequal, and only a rec or a rel, or a bag of one
     * of them, and a lst (Marko, 2026-12-23) are read for their facts. a lst's words are read only against a lst, as
     * equality stays within one carrier, so a lst against anything else builds no word.
     */
    private static boolean equal(final Obj lhs, final Obj rhs) {
        final Obj typed = typed(lhs, rhs);
        if (Objects.equals(lhs, typed))
            return true;
        if (lhs.isLst() != typed.isLst())
            return false;
        final Obj left = Poly.Helper.normalForm(lhs);
        return !left.isNoObj() && left.equals(Poly.Helper.normalForm(typed));
    }

    /**
     * THE RHS IN THE LHS'S TYPE, else as written. Binding took it there for eq and neq over one obj
     * ({@link Law#align}), where it is itself; the overloads over a stream of rels take their lhs whole and declare no
     * alignment, so it is taken into the type the stream's rels share ({@code {knows::(a=>b)}.eq((a=>b))} is true).
     */
    private static Obj typed(final Obj lhs, final Obj rhs) {
        final Obj one = lhs.isObjs() ? lhs.stream().findFirst().orElse(noobj()) : lhs;
        final fURI type = one.isNoObj() ? null : one.tid().basePath();
        if (null == type || (lhs.isObjs() && lhs.stream().anyMatch(member -> !type.equals(member.tid().basePath()))))
            return rhs;
        final Obj met = Inst.Helper.align(one, rhs, false);
        return met.isFail() ? rhs : met;
    }

    /**
     * eq or neq over a stream of rels, taken whole: a rel's sum is its bag of rels, so the stream is one polynomial
     */
    private static Inst polynomialEquality(final fURI op, final BiFunction<Obj, Inst, Obj> predicate, final String answer) {
        return InstBuilder.build()
                .tid(op, "eq or neq over a stream of rels, taken whole: a rel's sum is its bag of rels, so the stream is one polynomial")
                .dom(REL_TID.any(), "the lhs stream, one polynomial")
                .rng(BOOL_TID, answer)
                .argLst(T(A), "the rhs obj")
                .body(predicate)
                .law(Law.pure)
                .form(Inst.Form.gather)
                .create();
    }

    static boolean equalityComparison(final Inst contract) {
        return null != contract && contract.hasf() && (contract.f().func() == EQ_PREDICATE || contract.f().func() == NEQ_PREDICATE);
    }

    private mInsts() {
    }

    /**
     * {@code int::T}'s operations: the ring's own, the comparisons, and the folds.
     */
    public static Set<Inst> int_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the int ring")
                        .dom(INT_TID, "the lhs int")
                        .rng(INT_TID, "zero")
                        .argLst()
                        .body((lhs, inst) -> lhs.asInt().zero())
                        .law(Law.unit, Law.absorbing, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "the one of the int ring")
                        .dom(INT_TID, "the lhs int")
                        .rng(INT_TID, "one")
                        .argLst()
                        .body((lhs, inst) -> lhs.asInt().one())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "the additive inverse of the int")
                        .dom(INT_TID, "the int to negate")
                        .rng(INT_TID, "the negated int")
                        .argLst()
                        .body((lhs, inst) -> lhs.asInt().neg())
                        .converse(NEG_INST_TID.dom(INT_TID).rng(INT_TID))
                        .law(Law.involution, Law.pure, Law.injective)
                        .create(),
                // not mult's inverse. truncating division is not injective (7.div(2).mult(2) is 6, not 7), so no
                // left inverse exists; the declared relation is partial (undefined at 0) and the correct law is
                // `partial`, not `action` -- int models a mul_monoid, never a group.
                InstBuilder.build()
                        .tid(DIV_INST_TID, "divide the lhs int by the argument int")
                        .dom(INT_TID, "the dividend int")
                        .rng(INT_TID, "the truncated quotient")
                        .argLst(INT_TYPE, "the divisor int")
                        .body((lhs, inst) -> {
                            final long divisor = inst.arg(0).intValue();
                            if (0L == divisor)
                                return noobj(); // division by zero has no int answer: the claim is partial
                            return jnt(lhs.intValue() / divisor, lhs.tid(), lhs.vid());
                        })
                        // derivation suspended (bisect: catInstSetTest)
                        .law(Law.partial, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(POW_INST_TID, "raise the lhs int to the argument power")
                        .dom(INT_TID, "the base int")
                        .rng(INT_TID, "the power")
                        .argLst(T(INT_TID), "the exponent int")
                        .body((lhs, inst) -> jnt((long) Math.pow(lhs.intValue(), inst.arg(0).intValue())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MOD_INST_TID, "the remainder of the lhs int over the argument int")
                        .dom(INT_TID, "the dividend int")
                        .rng(INT_TID, "the remainder")
                        .argLst(INT_TYPE, "the modulus int")
                        .body((lhs, inst) -> jnt(lhs.intValue() % inst.arg(0).intValue()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MEAN_INST_TID, "the mean of an int stream")
                        .dom(INT_TID.maybeSome(), "a stream of int")
                        .rng(REAL_TID.maybe(), "the mean of the lhs int stream, or noobj for none")
                        .argLst()
                        .form(Inst.Form.reducer)
                        .body((lhs, inst) -> mean(lhs, Obj::intValue))
                        .example("{1.0,2.0,3.0}.mean()", "2.0", null)
                        .law(Law.magmadic, Law.commutative, Law.pure)
                        .derivation(mean_(INT_TID), liftedMean(INT_TID))
                        .create(),
                InstBuilder.build()
                        .tid(GT_INST_TID, "check whether the lhs int is greater than the argument int")
                        .dom(INT_TID, "the lhs int")
                        .rng(BOOL_TID, "whether the lhs is greater than the rhs")
                        .argLst(INT_TYPE, "the int to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.intValue() > inst.arg(0).intValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(GTE_INST_TID, "check whether the lhs int is greater than or equal to the argument int")
                        .dom(INT_TID, "the lhs int")
                        .rng(BOOL_TID, "whether the lhs is at least the rhs")
                        .argLst(INT_TYPE, "the int to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.intValue() >= inst.arg(0).intValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LT_INST_TID, "check whether the lhs int is less than the argument int")
                        .dom(INT_TID, "the lhs int")
                        .rng(BOOL_TID, "whether the lhs is less than the rhs")
                        .argLst(INT_TYPE, "the int to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.intValue() < inst.arg(0).intValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LTE_INST_TID, "check whether the lhs int is less than or equal to the argument int")
                        .dom(INT_TID, "the lhs int")
                        .rng(BOOL_TID, "whether the lhs is at most the rhs")
                        .argLst(INT_TYPE, "the int to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.intValue() <= inst.arg(0).intValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PROD_INST_TID, "multiply the lhs int stream into a single int")
                        .dom(INT_TID.maybeSome(), "zero or more ints")
                        .rng(INT_TID, "a single product reduced int")
                        .argLst()
                        .seed(jnt(1))
                        // a one multiplies nothing, however many its copies, so an endless one converges: {+}1.prod() is 1
                        .body((lhs, inst) -> inst.seed().jvm(lhs.stream().filter(l -> 1L != l.intValue()).map(l -> l.c().isOne() ? l.intValue() : Math.powExact(l.intValue(), (int) l.c().bound())).reduce(inst.seed().intValue(), (a, b) -> a * b)))
                        .example("{1,2,3,4}.prod()", "24", null)
                        .law(Law.monoidic, Law.commutative, Law.semi_right_distributive, Law.pure)
                        .create(),
                /*InstBuilder.build().tid(ORDER_INST_TID, "order the lhs int stream in ascending order")
                .dom(INT_TID.maybeSome(), "a stream of ints")
                .rng(LST_TID.poly(INT_TID.maybeSome()), "the sorted lst of ints").argLst()
                .body((lhs, inst) -> lst(lhs.stream().sorted(Comparator.comparing(a -> a.asInt().intValue()))))
                .law(Law.pure)
                .create(),*/
                InstBuilder.build()
                        .tid(SUM_INST_TID, "add the lhs int stream into a single int")
                        .dom(INT_TID.maybeSome(), "zero or more ints")
                        .rng(INT_TID, "a single plus reduced int")
                        .argLst()
                        .seed(jnt(0))
                        // a zero adds nothing, however many its copies, so an endless one converges: {*}0.sum() is 0
                        .body((lhs, inst) -> inst.seed().jvm(lhs.stream().filter(b -> 0L != b.intValue()).reduce(inst.seed(), (a, b) -> ((studio.phaseshift.metatron.isa.m.type.Int) a).plus((studio.phaseshift.metatron.isa.m.type.Int) b)).intValue()))
                        .example("{1,2,3,4}.sum()", "10", null)
                        .law(Law.monoidic, Law.commutative, Law.semi_right_distributive, Law.pure)
                        .create(),
                // mult declares no inverse. int is a mul_monoid, not a group: 5.div(2).mult(2) is 4, so div is a
                // one-way retraction at best and never the two-sided inverse `?decq inverse` would claim. minus
                // keeps its defining equation (minus ≡ plus ∘ neg), which is what lets int's add_group derive it
                InstBuilder.build()
                        .tid(MULT_INST_TID, "multiply the lhs int by the argument int")
                        .dom(INT_TID, "the lhs int")
                        .rng(INT_TID, "the result of the multiplication")
                        .argLst(INT_TYPE, "the int to multiply the lhs by")
                        .body((lhs, inst) -> lhs.jvm(lhs.intValue() * inst.arg(0).intValue()))
                        .law(Law.commutative, Law.absorbing, Law.right_distributive, Law.action, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MINUS_INST_TID, "subtract the argument int from the lhs int")
                        .dom(INT_TID, "the lhs int")
                        .rng(INT_TID, "the result of the subtraction")
                        .argLst(INT_TYPE, "the int to subtract from the lhs")
                        .body((lhs, inst) -> lhs.jvm(lhs.intValue() - inst.arg(0).intValue()))
                        .converse(PLUS_INST_TID.dom(INT_TID).rng(INT_TID).args(INT_TID))
                        .derivation(
                                minus_(T(ALL, f("b"), null, null)),
                                plus_(map_(T(ALL, f("b"), null, null)).neg_()))
                        .law(Law.action, Law.pure, Law.injective)
                        // the operation's form, as int's plus states it: rec's and rel's differences are gathers, their
                        // contracts' own (InstBuilder's contract forms)
                        .form(Inst.Form.mapper)
                        .create(),
                // the as pair, declared beside its instructions (the human's ruling): int->str is the sound
                // direction -- print an int, read the printed str back, and the value returns (42 -> "42" -> 42) --
                // so it declares the opposing edge. str->int is lossy: every int renders, but only some strs read
                // back ("007" -> 7 -> "7"), so it declares no inverse. only the sound direction declares one, and
                // it is stated here.
                InstBuilder.build()
                        .tid(AS_INST_TID, "print the lhs int into a str")
                        .dom(INT_TID, "the int to convert")
                        .rng(STR_TID, "the lhs int as a str")
                        .argLst(STR_TYPE, "the str type that receives the value")
                        .body((lhs, inst) -> str(lhs.intValue().toString(), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .inverse(AS_INST_TID.dom(STR_TID).rng(INT_TID))
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "add the argument int to the lhs int")
                        .dom(INT_TID, "the lhs int")
                        .rng(INT_TID, "the result of the addition")
                        .argLst(INT_TYPE, "the int to add to the lhs")
                        .body((lhs, inst) -> lhs.jvm(lhs.intValue() + inst.arg(0).intValue()))
                        .converse(MINUS_INST_TID.dom(INT_TID).rng(INT_TID).args(INT_TID))
                        .example("1.plus(2)", "3", null).example("1+2", "3", "sugar'd form").example("1.plus(plus(1))", "3", "nested application").example("1+(+1)", "3", "sugar nested form")
                        .law(Law.commutative, Law.right_distributive, Law.action, Law.pure, Law.injective)
                        .form(Inst.Form.mapper)
                        // .inverse(MINUS_INST_TID.dom(INT_TID).rng(INT_TID))
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(INT_TID)
                        .rng(BOOL_TID)
                        .argLst(BOOL_TYPE)
                        .body((lhs, inst) -> bool(lhs.intValue() > 0, inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(INT_TID)
                        .rng(BYTES_TID)
                        .argLst(BYTES_TYPE)
                        .body((lhs, inst) -> bytes(ByteBuffer.allocate(8).putLong(lhs.intValue()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(INT_TID)
                        .rng(REAL_TID)
                        .argLst(T(REAL_TID))
                        .body((lhs, inst) -> real(lhs.intValue().doubleValue(), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(INT_TID)
                        .rng(URI_TID)
                        .argLst(T(URI_TID))
                        .body((lhs, inst) -> uri(f(lhs.intValue().toString()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code real::T}'s operations: the field's own, the comparisons, and the folds.
     */
    public static Set<Inst> real_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(GT_INST_TID, "check whether the lhs real is greater than the argument real")
                        .dom(REAL_TID, "a real")
                        .rng(BOOL_TID, "true if the lhs real is greater than the arg real")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> bool(lhs.realValue() > inst.arg(0).realValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(GTE_INST_TID, "check whether the lhs real is greater than or equal to the argument real")
                        .dom(REAL_TID, "a real")
                        .rng(BOOL_TID, "true if the lhs real is greater than or equal to the arg real")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> bool(lhs.realValue() >= inst.arg(0).realValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LT_INST_TID, "check whether the lhs real is less than the argument real")
                        .dom(REAL_TID, "a real")
                        .rng(BOOL_TID, "true if the lhs real is less than the arg real")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> bool(lhs.realValue() < inst.arg(0).realValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LTE_INST_TID, "check whether the lhs real is less than or equal to the argument real")
                        .dom(REAL_TID, "a real")
                        .rng(BOOL_TID, "true if the lhs real is less than or equal to the arg real")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> bool(lhs.realValue() <= inst.arg(0).realValue()))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "a negation function \\(f(x) \\mapsto -x\\): the additive inverse of the lhs real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the negated lhs real")
                        .argLst()
                        .body((lhs, inst) -> lhs.asReal().neg())
                        .converse(NEG_INST_TID.dom(REAL_TID).rng(REAL_TID))
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "a sum function \\(f(x, y) \\mapsto x + y\\): adds the rhs real to the lhs real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the sum")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> lhs.asReal().plus(inst.arg(0).asReal()))
                        .converse(MINUS_INST_TID.dom(REAL_TID).rng(REAL_TID).args(REAL_TID))
                        .law(Law.align, Law.commutative, Law.right_distributive, Law.action, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MULT_INST_TID, "a product function \\(f(x, y) \\mapsto xy\\): multiplies the lhs real by the rhs real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the product")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> lhs.asReal().mult(inst.arg(0).asReal()))
                        .converse(DIV_INST_TID.dom(REAL_TID).rng(REAL_TID).args(REAL_TID))
                        .law(Law.align, Law.commutative, Law.absorbing, Law.right_distributive, Law.action, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "a zero function: the real zero (0.0)")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the real zero")
                        .argLst()
                        .body((lhs, inst) -> lhs.asReal().zero())
                        .law(Law.unit, Law.idempotent, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "a one function: the real one (1.0)")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the real one")
                        .argLst()
                        .body((lhs, inst) -> lhs.asReal().one())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(INV_INST_TID, "an inverse function \\(f(x) \\mapsto 1/x\\): the multiplicative inverse of the lhs real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the multiplicative inverse")
                        .argLst()
                        .body((lhs, inst) -> lhs.asReal().inv())
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SUM_INST_TID, "a sum function: the additive reduction of the lhs reals")
                        .dom(REAL_TID.maybeSome(), "a stream of reals")
                        .rng(REAL_TID, "the sum of the lhs reals")
                        .argLst()
                        .seed(real(0.0))
                        // a zero adds nothing, however many its copies, so an endless one converges
                        .body((lhs, inst) -> inst.seed().jvm(lhs.stream().filter(b -> 0.0 != b.realValue()).reduce(inst.seed(), (a, b) -> real(a.realValue() + (b.realValue() * b.c().bound()))).realValue()))
                        .law(Law.monoidic, Law.commutative, Law.semi_right_distributive, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PROD_INST_TID, "a product function: the multiplicative reduction of the lhs reals")
                        .dom(REAL_TID.maybeSome(), "a stream of reals")
                        .rng(REAL_TID, "the product of the lhs reals")
                        .argLst()
                        .seed(real(1.0))
                        // a one multiplies nothing, however many its copies, so an endless one converges
                        .body((lhs, inst) -> inst.seed().jvm(lhs.stream().filter(l -> 1.0 != l.realValue()).map(l -> l.c().isOne() ? l.realValue() : Math.pow(l.realValue(), l.c().bound())).reduce(inst.seed().realValue(), (a, b) -> a * b)))
                        .law(Law.monoidic, Law.commutative, Law.semi_right_distributive, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MEAN_INST_TID, "the mean of a stream of reals")
                        .dom(REAL_TID.maybeSome(), "a stream of reals")
                        .rng(REAL_TID.maybe(), "the mean of the lhs real stream, or noobj for none")
                        .argLst()
                        .form(Inst.Form.reducer)
                        .body((lhs, inst) -> mean(lhs, Obj::realValue))
                        .example("{1.0,2.0,3.0}.mean()", "2.0", null)
                        .law(Law.magmadic, Law.commutative, Law.pure)
                        .derivation(mean_(REAL_TID), liftedMean(REAL_TID))
                        .create(),
                InstBuilder.build()
                        .tid(POW_INST_TID, "a power function \\(f(x, n) \\mapsto x^n\\): the lhs real raised to the arg real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the lhs real raised to the arg real")
                        .argLst(T(REAL_TID), "the exponent real")
                        .body((lhs, inst) -> real(Math.pow(lhs.realValue(), inst.arg(0).realValue())))
                        .law(Law.pure)
                        .create(),
                // div and minus declare their defining equations, which is what lets real's field (and its
                // add_group) derive the inverse pairs instead of an `inverse` declaring them: div ≡ mult ∘ inv,
                // minus ≡ plus ∘ neg. the carrier states the group; the equation states which instruction it is.
                InstBuilder.build()
                        .tid(DIV_INST_TID, "a quotient function \\(f(x, y) \\mapsto x/y\\): the lhs real divided by the rhs real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the quotient")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> lhs.asReal().div(inst.arg(0).asReal()))
                        .converse(MULT_INST_TID.dom(REAL_TID).rng(REAL_TID).args(REAL_TID))
                        .derivation(
                                div_(T(ALL, f("b"), null, null)),
                                mult_(map_(T(ALL, f("b"), null, null)).inv_()))
                        .law(Law.align, Law.right_distributive, Law.action, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MINUS_INST_TID, "a difference function \\(f(x, y) \\mapsto x - y\\): the rhs real subtracted from the lhs real")
                        .dom(REAL_TID, "a real")
                        .rng(REAL_TID, "the difference")
                        .argLst(T(REAL_TID), "the rhs real")
                        .body((lhs, inst) -> lhs.asReal().minus(inst.arg(0).asReal()))
                        .converse(PLUS_INST_TID.dom(REAL_TID).rng(REAL_TID).args(REAL_TID))
                        .derivation(
                                minus_(T(ALL, f("b"), null, null)),
                                plus_(map_(T(ALL, f("b"), null, null)).neg_()))
                        .law(Law.align, Law.action, Law.pure)
                        .create(),
                // real->str is sound (the printed decimal reads back to the same double), so it declares the
                // opposing edge; str->real is lossy (real's printing is not injective over every str it accepts,
                // and only some strs are reals at all), so it declares none.
                InstBuilder.build()
                        .tid(AS_INST_TID, "print the lhs real into a str")
                        .dom(REAL_TID, "the real to convert")
                        .rng(STR_TID, "the lhs real as a str")
                        .argLst(STR_TYPE, "the str type that receives the value")
                        .body((lhs, inst) -> str(String.valueOf(lhs.realValue()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .inverse(AS_INST_TID.dom(STR_TID).rng(REAL_TID))
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(REAL_TID, "a real")
                        .rng(Tokens.INT_TID, "the lhs real truncated to an int")
                        .argLst(T(Tokens.INT_TID), "the target type (int::T)")
                        .desc("an int function: the lhs real truncated to an int")
                        .law(Law.pure)
                        .body((lhs, inst) -> jnt(lhs.realValue().longValue(), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .create(),
                InstBuilder.build()
                        .tid(MATH_INST_TID)
                        .dom(ALL.maybe(), "a real")
                        .rng(REAL_TID, "the value of the arg math expression")
                        .argLst(T(Tokens.STR_TID), "the math expression to evaluate")
                        .desc("a math function: evaluates the arg math expression over the lhs real, reading named variables from space")
                        .body((lhs, inst) -> {
                            final String equation = inst.arg(0).strValue();
                            final Set<String> variables = MathUtil.getVariables(equation);
                            final double result = new ExpressionBuilder(equation)
                                    .variables(MathUtil.getVariables(equation))
                                    .build()
                                    .setVariables(variables.stream()
                                                          .map(var -> List.of(
                                                                  var,
                                                                  Machine.read(var)
                                                                          .<Number>jvm()
                                                                          .doubleValue()))
                                                          .collect(Collectors.toMap(
                                                                  a -> a.get(0).toString(),
                                                                  b -> (Double) b.get(1),
                                                                  (a, b) -> b,
                                                                  HashMap::new)))
                                    .evaluate();
                            return real(result);
                        })
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code bool::T}'s operations: the Boolean algebra's join, meet and complement, with the two bounds as the
     * monoid identities the type's algebra already states ({@code zero => false}, {@code one => true}).
     */
    public static Set<Inst> bool_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs bool type to a reified rec")
                        .dom(BOOL_TID, "the bool type to convert")
                        .rng(REC_TID, "the bool type deconstructed to its component parts")
                        .argLst(REC_TYPE, "the rec type")
                        .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> fail("a bool value has no rec mapping")))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the Boolean algebra — false, the join identity")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "false")
                        .argLst()
                        .body((lhs, inst) -> lhs.asBool().zero())
                        .law(Law.unit, Law.idempotent, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "the one of the Boolean algebra — true, the meet identity")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "true")
                        .argLst()
                        .body((lhs, inst) -> lhs.asBool().one())
                        .law(Law.unit, Law.idempotent, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "the disjunction (or) of the lhs bool and the argument bool")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "whether either bool is true")
                        .argLst(T(BOOL_TID), "the bool to or with the lhs")
                        .body((lhs, inst) -> lhs.jvm(lhs.boolValue() || inst.arg(0).boolValue()))
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MULT_INST_TID, "the conjunction (and) of the lhs bool and the argument bool")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "whether both bools are true")
                        .argLst(T(BOOL_TID), "the bool to and with the lhs")
                        .body((lhs, inst) -> lhs.jvm(lhs.boolValue() && inst.arg(0).boolValue()))
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.absorbing, Law.pure)
                        .create(),
                // the boolean lattice (2026-12-03): false below true, so the meet is the and and the join the or, the
                // ops
                // bool's lattice declaration binds (its rig and Boolean algebra keep mult and plus)
                InstBuilder.build()
                        .tid(MEET_INST_TID, "the meet of the lhs bool and the argument bool: their and, the lesser with false below true")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "whether both bools are true")
                        .argLst(T(BOOL_TID), "the bool to meet the lhs")
                        .body((lhs, inst) -> lhs.jvm(lhs.boolValue() && inst.arg(0).boolValue()))
                        .example("true.meet(false)", "false", null)
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(JOIN_INST_TID, "the join of the lhs bool and the argument bool: their or, the greater with false below true")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "whether either bool is true")
                        .argLst(T(BOOL_TID), "the bool to join the lhs")
                        .body((lhs, inst) -> lhs.jvm(lhs.boolValue() || inst.arg(0).boolValue()))
                        .example("true.join(false)", "true", null)
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(NOT_INST_TID, "the complement (not) of the lhs bool")
                        .dom(BOOL_TID, "the lhs bool")
                        .rng(BOOL_TID, "the complemented bool")
                        .argLst()
                        .body((lhs, inst) -> lhs.jvm(!lhs.boolValue()))
                        .law(Law.involution, Law.pure)
                        .create(),
                // bool->str is sound ("true"/"false" reads back to the same bool), so it declares the opposing
                // edge; str->bool is lossy (it answers false for every str that does not write true), so it
                // declares none.
                InstBuilder.build()
                        .tid(AS_INST_TID, "map the bool to 'true' or 'false'")
                        .dom(BOOL_TID, "the bool to convert")
                        .rng(STR_TID, "the lhs bool as a str")
                        .argLst(STR_TYPE, "the str type that receives the value")
                        .body((lhs, inst) -> str(Boolean.toString(lhs.boolValue()), inst.arg(0).vidOrTid(), lhs.vid()))
                        .law(Law.pure)
                        .inverse(AS_INST_TID.dom(STR_TID).rng(BOOL_TID))
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "retype the lhs bool to the argument type")
                        .dom(BOOL_TID, "the bool to retype")
                        .rng(BOOL_TID, "the lhs bool at the argument's type")
                        .argLst(BOOL_TYPE, "the type that receives the value")
                        .body((lhs, inst) -> lhs.tid(inst.arg(0).vidOrTid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs bool as bytes, 1 for true and 0 for false")
                        .dom(BOOL_TID, "the bool to convert")
                        .rng(BYTES_TID, "the lhs bool as bytes")
                        .argLst(BYTES_TYPE, "the bytes type that receives the value")
                        .body((lhs, inst) -> bytes(lhs.boolValue() ? ByteBuffer.wrap(new byte[]{1}) : ByteBuffer.wrap(new byte[]{0}), inst.arg(0).vidOrTid(), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs bool as an int, 1 for true and 0 for false")
                        .dom(BOOL_TID, "the bool to convert")
                        .rng(INT_TID, "the lhs bool as an int")
                        .argLst(T(INT_TID), "the int type that receives the value")
                        .body((lhs, inst) -> jnt(lhs.boolValue() ? 1 : 0, inst.arg(0).vidOrTid(), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs bool as a real, 1.0 for true and 0.0 for false")
                        .dom(BOOL_TID, "the bool to convert")
                        .rng(REAL_TID, "the lhs bool as a real")
                        .argLst(T(REAL_TID), "the real type that receives the value")
                        .body((lhs, inst) -> real(lhs.boolValue() ? 1.0d : 0.0d, inst.arg(0).vidOrTid(), lhs.vid()))
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code bytes::T}'s operations: the monoid's identity and its append.
     */
    public static Set<Inst> bytes_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "remove a matching byte prefix, yielding noobj on a miss")
                        .dom(BYTES_TID, "the byte sequence")
                        .rng(BYTES_TID.maybe(), "the remaining bytes")
                        .argLst(T(BYTES_TID), "the prefix to consume")
                        .body((lhs, inst) -> {
                            final ByteBuffer word = lhs.bytesValue().duplicate();
                            final ByteBuffer prefix = inst.arg(0).bytesValue();
                            if (prefix.remaining() > word.remaining()
                                    || !word.slice(word.position(), prefix.remaining()).equals(prefix)) return noobj();
                            word.position(word.position() + prefix.remaining());
                            final byte[] rest = new byte[word.remaining()];
                            word.get(rest);
                            return lhs.jvm(ByteBuffer.wrap(rest));
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs bytes type to a reified rec")
                        .dom(BYTES_TID, "the bytes type to convert")
                        .rng(REC_TID, "the bytes type deconstructed to its component parts")
                        .argLst(REC_TYPE, "the rec type")
                        .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> fail("a bytes value has no rec mapping")))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the bytes monoid — the empty byte sequence")
                        .dom(BYTES_TID, "the lhs bytes")
                        .rng(BYTES_TID, "the empty bytes")
                        .argLst()
                        .body((lhs, inst) -> lhs.asBytes().zero())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "append the argument bytes to the lhs bytes")
                        .dom(BYTES_TID, "the lhs bytes")
                        .rng(BYTES_TID, "the concatenated bytes")
                        .argLst(T(BYTES_TID), "the bytes to append to the lhs")
                        .body((lhs, inst) -> lhs.<studio.phaseshift.metatron.isa.m.type.Bytes>as().plus(inst.arg(0).as()))
                        .law(Law.monoidic, Law.pure)
                        .create(),
                // str->bytes is sound (the bytes of a str are a str again: the UTF-8 round trip holds for every
                // str), so str's side of the pair declares the opposing edge; bytes->str is lossy (arbitrary
                // bytes need not be UTF-8 text), so this side declares none.
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs bytes as a utf-8 str")
                        .dom(BYTES_TID, "the bytes to convert")
                        .rng(STR_TID, "the lhs bytes as a str")
                        .argLst(STR_TYPE, "the str type that receives the value")
                        .body((lhs, inst) -> str(new String(lhs.bytesValue().array(), StandardCharsets.UTF_8), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(Tokens.BYTES_TID)
                        .rng(Tokens.BOOL_TID)
                        .argLst(BOOL_TYPE)
                        .body((lhs, inst) -> bool(!Arrays.stream(lhs.bytesValue().asIntBuffer().array()).allMatch(b -> b == 0), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code str::T}'s operations: the monoid's identity and concatenation, the lexicographic comparisons, reverse, and case.
     */
    public static Set<Inst> str_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "remove a matching string prefix, yielding noobj on a miss")
                        .dom(STR_TID, "the word to differentiate")
                        .rng(STR_TID.maybe(), "the remaining suffix")
                        .argLst(T(STR_TID), "the prefix to consume")
                        .body((lhs, inst) -> {
                            final String word = lhs.strValue();
                            final String prefix = inst.arg(0).strValue();
                            return word.startsWith(prefix) ? lhs.jvm(word.substring(prefix.length())) : noobj();
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(REVERSE_INST_TID, "reverse the characters of the lhs str")
                        .dom(STR_TID, "the str to reverse")
                        .rng(STR_TID, "the reversed str")
                        .argLst()
                        .body((lhs, inst) -> lhs.jvm(new StringBuilder(lhs.strValue()).reverse().toString()))
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the str monoid — the empty str")
                        .dom(STR_TID, "the lhs str")
                        .rng(STR_TID, "the empty str")
                        .argLst()
                        .body((lhs, inst) -> lhs.asStr().zero())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(GT_INST_TID, "check whether the lhs str sorts after the argument str")
                        .dom(STR_TID, "the lhs str")
                        .rng(BOOL_TID, "whether the lhs sorts after the rhs")
                        .argLst(T(STR_TID), "the str to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.strValue().compareTo(inst.arg(0).strValue()) > 0))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(GTE_INST_TID, "check whether the lhs str sorts at or after the argument str")
                        .dom(STR_TID, "the lhs str")
                        .rng(BOOL_TID, "whether the lhs sorts at or after the rhs")
                        .argLst(T(STR_TID), "the str to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.strValue().compareTo(inst.arg(0).strValue()) >= 0))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LT_INST_TID, "check whether the lhs str sorts before the argument str")
                        .dom(STR_TID, "the lhs str")
                        .rng(BOOL_TID, "whether the lhs sorts before the rhs")
                        .argLst(T(STR_TID), "the str to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.strValue().compareTo(inst.arg(0).strValue()) < 0))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LTE_INST_TID, "check whether the lhs str sorts at or before the argument str")
                        .dom(STR_TID, "the lhs str")
                        .rng(BOOL_TID, "whether the lhs sorts at or before the rhs")
                        .argLst(T(STR_TID), "the str to compare against the lhs")
                        .body((lhs, inst) -> bool(lhs.strValue().compareTo(inst.arg(0).strValue()) <= 0))
                        .law(Law.align, Law.poset, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "concatenate two str::T values together")
                        .dom(STR_TID, "a prefix str")
                        .rng(STR_TID, "the concatenated str")
                        .argLst(T(STR_TID), "a postfix str")
                        .body((lhs, inst) -> lhs.jvm(lhs.strValue() + inst.arg(0).strValue()))
                        .example("\"a\" + \"b\"", "\"ab\"", null)
                        .law(Law.monoidic, Law.pure, Law.injective)
                        .create(),
                InstBuilder.build()
                        .tid(SUM_INST_TID, "concatenate a str stream into a single str")
                        .dom(STR_TID.maybeSome(), "zero or more strs")
                        .rng(STR_TID, "a single concatenated str")
                        .argLst(T(STR_TID.maybe()), "the initial str of the fold, empty when omitted")
                        // each member weighs its copies, as every sum does ({3}'a'.sum() is 'aaa', Marko, 2026-12-29), and an
                        // empty str adds nothing, however many its copies, so an endless one converges
                        .body((lhs, inst) -> str(lhs.stream().filter(s -> !s.strValue().isEmpty()).map(mInsts::repeated)
                                .reduce(inst.arg(0).orElse(str("")).strValue(), (a, b) -> a + b)))
                        .law(Law.monoidic, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(UCASE_INST_TID, "upper-case the lhs str")
                        .dom(STR_TID, "the lhs str")
                        .rng(STR_TID, "the upper-cased str")
                        .argLst()
                        .body((lhs, inst) -> lhs.jvm(lhs.strValue().toUpperCase()))
                        .law(Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LCASE_INST_TID, "lower-case the lhs str")
                        .dom(STR_TID, "the lhs str")
                        .rng(STR_TID, "the lower-cased str")
                        .argLst()
                        .body((lhs, inst) -> lhs.jvm(lhs.strValue().toLowerCase()))
                        .law(Law.idempotent, Law.pure)
                        .create(),
                // the five as pairs str is on, declared beside their instructions (the human's ruling). str is the
                // sound side of exactly one: str->bytes, whose bytes read back as the same str -- that direction
                // declares the opposing edge. its other four are lossy (a str is not the type it names: only some
                // strs parse as an int/real, only the two written forms read back as a bool, and only a legal uri is a
                // uri), so they declare no inverse at all.
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the bytes of the lhs str")
                        .dom(STR_TID, "the str to convert")
                        .rng(BYTES_TID, "the lhs str as bytes")
                        .argLst(BYTES_TYPE, "the bytes type that receives the value")
                        .body((lhs, inst) -> bytes(ByteBuffer.wrap(lhs.strValue().getBytes()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .inverse(AS_INST_TID.dom(BYTES_TID).rng(STR_TID))
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs str as a bool — true when it writes true")
                        .dom(STR_TID, "the str to convert")
                        .rng(BOOL_TID, "the lhs str as a bool")
                        .argLst(BOOL_TYPE, "the bool type that receives the value")
                        .body((lhs, inst) -> bool(lhs.strValue().equalsIgnoreCase("true"), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs str as an int")
                        .dom(STR_TID, "the str to convert")
                        .rng(INT_TID, "the lhs str as an int")
                        .argLst(INT_TYPE, "the int type that receives the value")
                        .body((lhs, inst) -> {
                            final String lhsString = lhs.toCleanString().trim();
                            try {
                                return jnt(
                                        Long.parseLong(lhsString),
                                        inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())),
                                        lhs.vid());
                            } catch (final NumberFormatException e) {
                                return ObjmtronSerializer.parse(lhsString);
                            }
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs str as a real")
                        .dom(STR_TID, "the str to convert")
                        .rng(REAL_TID, "the lhs str as a real")
                        .argLst(REAL_TYPE, "the real type that receives the value")
                        .body((lhs, inst) -> real(Double.parseDouble(lhs.strValue()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs str as a uri")
                        .dom(STR_TID, "the str to convert")
                        .rng(URI_TID, "the lhs str as a uri")
                        .argLst(URI_TYPE, "the uri type that receives the value")
                        .body((lhs, inst) -> uri(f(lhs.strValue()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                // split and merge are not preserving in either direction -- an empty segment (a trailing token, an
                // empty field) does not survive the round trip -- so neither direction declares an inverse. their
                // laws: split is pure, merge is the monoid's own op and pure.
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "split the lhs str on the token arg, the components as an ordered lst")
                        .dom(STR_TID, "a str to split")
                        .rng(LST_TID, "lst encoded components of the split lhs str")
                        .argLst(STR_TYPE, "a token to split on")
                        .body((lhs, inst) -> Arrays.stream(CommonUtil.splitSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).strValue(), CommonUtil::guardPattern), lhs.strValue())).map(MStr::str).collect(new CommonUtil.LstCollector()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "join the barrier given the str arg")
                        .dom(STR_TID.maybeSome(), "an str barrier")
                        .rng(STR_TID, "the join of the str barrier")
                        .argLst(STR_TYPE, "the join token")
                        .body((lhs, inst) -> str(lhs.stream().map(Obj::<String>jvmAs).reduce((a, b) -> a + inst.arg(0).strValue() + b).orElse("")))
                        .law(Law.monoidic, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HAS_INST_TID)
                        .dom(STR_TID, "an str to check")
                        .rng(STR_TID.maybe(), "whether the domain matches arg")
                        .argLst(T(STR_TID), "the regex for matching")
                        .desc("check whether the lhs str matches the regex arg")
                        .body((lhs, inst) -> CommonUtil.findSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).strValue(), CommonUtil::guardPattern), lhs.strValue()) ? lhs : noobj())
                        .law(Law.pure, Law.idempotent)
                        .converse(HAS_INST_TID.dom(STR_TID).rng(STR_TID.maybe()))
                        .create(),
                //    Map.of(uri(LAW), laws(Category.Law.boolean_)),
                InstBuilder.build()
                        .tid(SELECT_INST_TID)
                        .dom(STR_TID, "a str to split by regex")
                        .rng(Tokens.LST_TID, "the regex capture groups (or full matches) of the lhs str")
                        .argLst(T(STR_TID), "regex")
                        .desc("split the lhs str by regex matches; if the regex has capture groups, each match is a lst of [fullMatch, group1, group2, ...], otherwise a flat lst of full matches")
                        .example("'abc.cde'.select('[^.]+')", "['abc','cde']", null)
                        .example("'abc.cde'.select('.\\..')", "['c.c']", null)
                        .example("'241G'.select('(\\d+)([KMGT])')", "[['241G','241','G']]", null)
                        .body((lhs, inst) -> {
                            final Pattern pattern =
                                    REGEX_CACHE.computeIfAbsent(inst.arg(0).strValue(), CommonUtil::guardPattern);
                            return CommonUtil.withMatcher(pattern, lhs.strValue(), matcher -> {
                                if (matcher.groupCount() == 0) {
                                    return lst(matcher.results()
                                                       .map(MatchResult::group)
                                                       .map(MStr::str)
                                                       .map(Obj::<Obj>as)
                                                       .toList());
                                } else {
                                    return lst(matcher.results()
                                                       .map(mr -> {
                                                           final List<Obj> groups = new ArrayList<>();
                                                           groups.add(str(mr.group())); // full match
                                                           for (int i = 1; i <= mr.groupCount(); i++) {
                                                               final String g = mr.group(i);
                                                               groups.add(str(g != null ? g : ""));
                                                           }
                                                           return (Obj) lst(groups);
                                                       })
                                                       .toList());
                                }
                            });
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(UPDATE_INST_TID, "apply the argument rec's projections to the lhs str")
                        .dom(STR_TID, "the str to update")
                        .rng(STR_TID, "the updated str")
                        .argLst(REC_TYPE, "the rec whose projections rewrite the lhs str")
                        .body((lhs, inst) -> str(Str.Helper.project(lhs.strValue(), inst.arg(0)), lhs.tid(), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HAS_INST_TID, "check whether the lhs str survives the argument rec's projections")
                        .dom(STR_TID, "the str to check")
                        .rng(STR_TID.maybe(), "the lhs str when the projections hold, otherwise noobj")
                        .argLst(REC_TYPE, "the rec of projections to test")
                        .body((lhs, inst) -> ProjectionFailureException.predicateThrow(lhs, a -> Str.Helper.project(lhs.strValue(), inst.arg(0).asRec())))
                        .law(Law.pure, Law.idempotent)
                        .create()));
    }

    private static final Map<String, Pattern> REGEX_CACHE = new ConcurrentHashMap<>();

    /**
     * {@code uri::T}'s operations: the path ring, the component accessors, and the folds.
     */
    public static Set<Inst> uri_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(M_ISA_INST_TID.extend("components"), "read the named theory realizations and their role bindings")
                        .dom(URI_TID, "an address or pattern of theory types")
                        .rng(REC_TID, "the parent and named component bindings of each matching theory")
                        .body((lhs, inst) -> {
                            final Map<Obj, Obj> theories = new LinkedHashMap<>();
                            for (final Obj type : Machine.read(lhs.uriValue()).stream().toList()) {
                                if (!type.isType() || !type.hasVID() || !type.asType().pathIncludes(T(THEORY_TID)))
                                    continue;
                                final Map<Obj, Obj> components = new LinkedHashMap<>();
                                for (final Obj declarations : TheoryHelper.declarations(type.vid(), THEORY))
                                    components.putAll(declarations.recValue());
                                theories.put(uri(type.vid()), rec(uri(TID), uri(type.tid()), uri(THEORY), rec(components)));
                            }
                            return rec(theories);
                        })
                        .example("</m/theory/+>.components()")
                        .create(),
                // >> ON A URI IS AN INSTRUCTION OF ITS OWN (Marko, 2026-12-27): "uri's >> should be a different
                // instruction, not part of the big rshift switch-style method so that it can have different laws applied
                // to it and evolve separate from the other 'data selection' uses of >>". It reads the uri graph of the
                // machine it runs in, state outside the stream, so it is not pure, as from() is not (Marko, 2026-12-28:
                // pure reads and writes no state outside the stream): law_shard keeps it home
                InstBuilder.build()
                        .tid(RSHIFT_INST_TID, "the uris below the lhs uri in the uri graph")
                        .dom(URI_TID, "the uri to descend from")
                        .rng(URI_TID.maybeSome(), "the uris below the lhs uri")
                        .argLst(T(C.maybeSome()), "the levels to descend (default 1), a pattern of the uris below, or the path to one uri below")
                        .body((lhs, inst) -> Uri.Helper.rshiftUri(lhs.asUri(), inst.arg(0)))
                        .desc("a traversal of the uri graph (sugar'd >>): with no argument the child uris of the lhs, with an int the uris that many levels below it, with a pattern the uris below it that the pattern matches, and with a path the uri at that path below it when data is stored there")
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(URI_TID)
                        .rng(REC_TID)
                        .argLst(REC_TYPE)
                        .desc("the uri components as a rec. In q, repeated keys and semicolon-separated values form one sum, while a bracketed list retains its order")
                        .body((lhs, _) -> Rec.Helper.typeToRec(lhs, () -> Uri.Helper.uriToRec(lhs.asUri())))
                        .law(Law.pure)
                        .inverse(AS_INST_TID.dom(REC_TID).rng(URI_TID))
                        .create(),
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "merge a uri stream into a single uri")
                        .dom(URI_TID.maybeSome(), "zero or more uris")
                        .rng(URI_TID, "a single merged uri")
                        .argLst(T(URI_TID), "the uri placed between each merge")
                        // merging no uris answers the ring's zero (Marko, 2026-11-26). an empty stream does not reach
                        // this
                        // body in a chain today: {<a>,<b>}.is(eq(<x>)).merge(<sep>) answers the separator (open)
                        .body((lhs, inst) -> uri(lhs.stream().map(Obj::uriValue).reduce((a, b) -> a.extend(inst.arg(0).uriValue()).extend(b)).orElse(Uri.ZERO.uriValue())))
                        .law(Law.pure, Law.monoidic, Law.commutative)
                        .create(),
                // merge collects the monomials split expands (Marko, 2026-12-17: "single_polynomial -< a 'sum' of
                // monomials >- single_polynomial"): with no separator a uri stream is one uri, the sum of its members,
                // each counted by its multiplicity, so <x/{a,b}>-<>- is <x/{a,b}> again and no uri at all is the hole
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "collect a uri stream into one uri, the sum of its members")
                        .dom(URI_TID.maybeSome(), "zero or more uris, a polynomial's monomials")
                        .rng(URI_TID, "the one uri the stream sums to")
                        .argLst()
                        .body((lhs, _) -> uri(Uri.Helper.sum(lhs.stream().map(member -> member.uriValue().p(member.uriValue().p().mult(member.c()))))))
                        .law(Law.pure, Law.monoidic, Law.commutative)
                        .create(),
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "split a uri into its component branches")
                        .dom(URI_TID, "a uri with one or more branches")
                        .rng(URI_TID.maybeSome(), "the individual branches of the uri")
                        .argLst()
                        .body((lhs, inst) -> objs(lhs.uriValue().branches().map(MUri::uri)))
                        // an unfold is not a monoid: monoidic is about a binary op or a fold (A{*} => A), and split is
                        // the dual (A => A{*}) -- the fold it pairs with is the merge with no separator, which declares
                        // monoidic. split is pure.
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "consume the matching components named by the argument uri")
                        .dom(URI_TID, "the uri polynomial")
                        .rng(URI_TID.maybe(), "the sum of the residuals")
                        .argLst(T(URI_TID.any()), "the prefixes to consume, with their points")
                        .body((lhs, inst) -> lhs.jvm(Uri.Helper.derivative(lhs.uriValue(), inst.arg(0))))
                        .example("<//{0//a,1//b}>.deriv(<//0>)", "//a", null)
                        .law(Law.pure, Law.left_distributive, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "consume an ordered list of uri prefixes")
                        .dom(URI_TID, "the uri polynomial")
                        .rng(URI_TID, "the residual after the last prefix")
                        .argLst(T(URI_PREFIX_STEPS_TID), "the prefix steps, consumed from left to right")
                        .body((lhs, inst) -> lhs.jvm(Uri.Helper.derivative(lhs.uriValue(), inst.arg(0))))
                        .form(Inst.Form.mapper)
                        .desc("the empty lst leaves the uri unchanged; concatenating two lsts acts as applying the first and then the second, each step consuming the location, data, poly positions and query entries it names")
                        .example("<//h/a/b>.deriv([<//h>,a])", "/b", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(LOCALIZE_INST_TID, "strip location component from the uri")
                        .dom(URI_TID, "a uri to localize")
                        .rng(URI_TID, "the uri with location component removed")
                        .argLst()
                        .body((lhs, inst) -> lhs.jvm(lhs.asUri().uriValue().localize()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(NAME_INST_TID, "the name of the lhs uri")
                        .dom(URI_TID, "the uri to name")
                        .rng(URI_TID, "the name of the lhs uri")
                        .argLst()
                        .body((lhs, inst) -> uri(lhs.uriValue().name()))
                        .law(Law.pure, Law.idempotent)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "the additive inverse of the uri")
                        .dom(URI_TID, "the uri to negate")
                        .rng(URI_TID, "the negated uri")
                        .argLst()
                        .body((lhs, inst) -> lhs.asUri().neg())
                        .converse(NEG_INST_TID.dom(URI_TID).rng(URI_TID))
                        .law(Law.involution, Law.pure)
                        .create(),
                // the ring's difference, the lhs plus the negated argument, so a uri minus itself is the uri zero. it
                // replaced a removal of the argument's text from the lhs's, which no ring law holds of
                InstBuilder.build()
                        .tid(MINUS_INST_TID, "subtract the argument uri from the lhs uri")
                        .dom(URI_TID, "the lhs uri")
                        .rng(URI_TID, "the lhs plus the negated argument")
                        .argLst(T(URI_TID.any()), "the uri to subtract from the lhs, counted by its point")
                        .body((lhs, inst) -> lhs.asUri().plus(inst.arg(0).asUri().neg()))
                        .converse(PLUS_INST_TID.dom(URI_TID).rng(URI_TID.maybe()).args(URI_TID.any()))
                        .derivation(
                                minus_(T(ALL, f("b"), null, null)),
                                plus_(map_(T(ALL, f("b"), null, null)).neg_()))
                        .law(Law.action, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "union the path of the lhs uri with the path of the argument uri")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID.maybe(), "the branch union")
                        .argLst(T(URI_TID.any()), "the rhs uri, counted by its point")
                        .body((lhs, inst) -> lhs.asUri().plus(inst.arg(0).asUri()))
                        .converse(MINUS_INST_TID.dom(URI_TID).rng(URI_TID).args(URI_TID.any()))
                        .desc("a branch function \\(f(x, y) \\mapsto x \\sqcup y\\): the union of the lhs and rhs uri paths")
                        .law(Law.monoidic, Law.commutative, Law.pure)
                        .create(),
                // a pointed uri multiplies (2026-12-01): the argument takes any point, and its point is the ring's
                // scalar, so the product takes it inside its brackets, the path's own point, as points multiply along
                // a path: <a/b/b/c>.mult({-1}<a/b/b/c>{-1}) is <a/b/b/c/c/b/b/a{-1}>, which a sum with the round trip
                // cancels. a point before the lhs's brackets is the stream's point coefficient and rides it, one uri at a time,
                // {-1}<a/b>.mult(<c/d>) being {-1}a/b/c/d. the extension holds one uri, so what follows types as before
                InstBuilder.build()
                        .tid(MULT_INST_TID, "concatenate the paths and the poly positions of two uris")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID.maybe(), "the path extension")
                        .argLst(T(URI_TID.any()), "the rhs uri, of any point")
                        .body((lhs, inst) -> lhs.asUri().mult(uri(inst.arg(0).uriValue().p(inst.arg(0).uriValue().p().mult(inst.arg(0).c())))))
                        .desc("a product function \\(f(x, y) \\mapsto xy\\): concatenates the rhs uri path onto the lhs uri path, an rhs authority as a hop that switches machines: //0 * //1/b is //0//1/b. a uri is a pair, its location and its data, so the hop goes in before the data, which concatenates: //a/b/c * //d/e is //a//d/b/c/e, and a //.. drops the stop before it: //1//2/c/d * //.. is //1/c/d. poly positions concatenate independently, preserving their points and spans as written")
                        .law(Law.monoidic, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(LINK_INST_TID, "compose uri traversals at their shared endpoint")
                        .dom(URI_TID, "the first traversal")
                        .rng(URI_TID, "the linked traversals")
                        .argLst(T(URI_TID.any()), "the second traversal, counted by its point")
                        .body((lhs, inst) -> {
                            final Obj rhs = inst.arg(0);
                            return lhs.asUri().jvm(Uri.Helper.link(lhs.uriValue(), rhs.uriValue().p(rhs.uriValue().p().mult(rhs.c()))));
                        })
                        .desc("joins two traversals where the last letter of the lhs's last defined component, its /data, else its ::machine:: or else its //host hops, is the first letter of the rhs's, that letter written once; a mismatch, two components, or other parts that differ (a scheme, a query, a machine's anchor or closing) are the uri zero")
                        .example("<a/b>.link(<b/c>)", "<a/b/c>", null).example("<//a//b>.link(<//b//c>)", "<//a//b//c>", null).example("<::a::b::>.link(<::b::c::>)", "<::a::b::c::>", null)
                        .law(Law.pure)
                        .create(),
                // the shuffle product (Marko, 2026-12-11): a second product over the path ring's sum, the sum of every
                // interleaving of the two uris' data at one place (Uri.Helper.shuffle). uri declares it beside mult's
                // ring, as shuffle_ring and as a commutative monoid (mTypes), and each law of it is judged in those
                // blocks. the argument's point is the ring's scalar, as mult's is
                InstBuilder.build()
                        .tid(SHUFFLE_INST_TID, "interleave the data, or with no data the //host hops, of the argument uri with those of the lhs uri, every way at once")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID.maybe(), "the sum of the interleavings")
                        .argLst(T(URI_TID.any()), "the rhs uri, of any point")
                        .body((lhs, inst) -> lhs.asUri().jvm(Uri.Helper.shuffle(lhs.uriValue(), inst.arg(0).uriValue().p(inst.arg(0).uriValue().p().mult(inst.arg(0).c())))))
                        .desc("the shuffle product \\(f(x, y) \\mapsto x \\sqcup\\!\\sqcup\\, y\\): the sum of the interleavings of the lhs and rhs uris' data, each keeping the order of its own segments, at one place: a uri at no place (none, or the root alone) takes the other's, the root and the branch marker are kept if either has one, and two places (two hosts, two machines, two queries) interleave nothing (the zero). two uris with no data interleave their //host hops at one place (their scheme and query), a route's own root kept, while a route and data, or two machine stacks, interleave nothing. it is commutative and associative, \\(<>\\) is its one, and it distributes over the sum, a second ring on the path ring's sum")
                        .example("<a>.shuffle(<b>)", "<{a/b,b/a}>", null).example("<a>.shuffle(<a>)", "<a/{2}a>", null).example("</a/b>.shuffle(<>)", "</a/b>", null).example("<//a>.shuffle(<//b>)", "<{//a//b,//b//a}>", null)
                        .law(Law.monoidic, Law.commutative, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "the one of the uri monoid")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID, "the uri one")
                        .argLst()
                        .body((lhs, inst) -> lhs.asUri().one())
                        .desc("a one function: the uri one (<>)")
                        .law(Law.pure, Law.idempotent, Law.unit)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the uri ring")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID, "the uri zero")
                        .argLst()
                        .body((lhs, inst) -> lhs.asUri().zero())
                        .desc("a zero function: the uri zero ({1}noobj, the uri of a hole)")
                        .law(Law.unit, Law.idempotent, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SUM_INST_TID, "add a uri stream into a single uri")
                        .dom(URI_TID.maybeSome(), "zero or more uris")
                        .rng(URI_TID, "a single plus reduced uri")
                        .argLst()
                        // one uri whose value counts every member by its own coefficient, summed at once: a fold from a
                        // seed would float the seed's coefficient over the whole sum, so there is none. the sum knows
                        // the
                        // ring's zero, as plus's does (Uri.Helper.sum): a hole adds nothing, and members that cancel,
                        // or no
                        // members, answer it. an empty stream does not reach this body in a chain today (the reducer
                        // answers noobj first), as merge's does not
                        .body((lhs, inst) -> uri(Uri.Helper.sum(lhs.stream().map(o -> o.uriValue().p(o.uriValue().p().mult(o.c()))))))
                        .law(Law.monoidic, Law.commutative, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PROD_INST_TID, "multiply a uri stream into a single uri")
                        .dom(URI_TID.maybeSome(), "zero or more uris")
                        .rng(URI_TID, "a single mult reduced uri")
                        .argLst()
                        .seed(uri(""))
                        // each member's value multiplied in, its coefficient left out as before, through mult, so the
                        // ring's zero absorbs the product
                        .body((lhs, inst) -> lhs.stream().reduce(inst.seed(), (a, b) -> uri(a.uriValue()).mult(uri(b.uriValue()))))
                        .law(Law.monoidic, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PATH_TID, "the path of the lhs uri")
                        .dom(URI_TID, "the uri to read")
                        .rng(URI_TID, "the path of the lhs uri")
                        .argLst(T(URI_TID), "the uri argument")
                        .body((lhs, inst) -> uri(lhs.uriValue().pathString()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(Q_INST_TID, "set the query string of the lhs uri")
                        .dom(URI_TID, "the uri to write")
                        .rng(URI_TID, "the uri with its query set")
                        .argLst(REC_TYPE, "the query parameters as a rec")
                        .body((lhs, inst) -> lhs.jvm(lhs.uriValue().q((Map<String, String>) inst.arg(0).asRec().elements().collect(Collectors.toMap(kv -> kv.first().uriValue().toString(), kv -> "" + kv.second().jvm(), (a, b) -> b, LinkedHashMap::new)))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(URI_C_TID, "the coefficient bounds of the lhs uri")
                        .dom(URI_TID, "the uri to read")
                        .rng(LST_TID, "the lst of the coefficient's min and max")
                        .argLst(T(URI_TID), "the uri argument")
                        .body((lhs, inst) -> lst(jnt((Long) lhs.uriValue().c().min()), jnt((Long) lhs.uriValue().c().max())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(POW_INST_TID, "concatenate the path of the lhs uri onto itself the argument number of times, its converse for a negative number, the data reversed and a location kept (the span <u>{n})")
                        .dom(URI_TID, "the base uri")
                        .rng(URI_TID, "the repeated uri")
                        .argLst(T(INT_TID), "the number of repetitions: zero is <>, and a negative number repeats the converse, the data reversed")
                        .body((lhs, inst) -> lhs.jvm(fURI.Helper.power(lhs.uriValue(), Typer.Helper.unfolds(Typer.UNFOLD_URI, inst.arg(0).intValue()))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SCHEME_INST_TID, "the scheme of the lhs uri")
                        .dom(URI_TID, "the uri to read")
                        .rng(URI_TID.maybe(), "the scheme of the lhs uri")
                        .argLst()
                        .body((lhs, inst) -> lhs.uriValue().hasScheme() ? uri(lhs.uriValue().scheme()) : noobj())
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SCHEME_INST_TID, "set the scheme of the lhs uri")
                        .dom(URI_TID, "the uri to write")
                        .rng(URI_TID, "the uri with its scheme set")
                        .argLst(T(URI_TID), "the new scheme")
                        .body((lhs, inst) -> uri(lhs.uriValue().scheme(inst.arg(0).uriValue().toString().isEmpty() ? null : inst.arg(0).uriValue().toString())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HOST_INST_TID, "the host of the lhs uri")
                        .dom(URI_TID, "the uri to read")
                        .rng(URI_TID.maybe(), "the host of the lhs uri")
                        .argLst()
                        .body((lhs, inst) -> null != lhs.uriValue().host() ? uri(lhs.uriValue().host()) : noobj())
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HOST_INST_TID, "set the host of the lhs uri")
                        .dom(URI_TID, "the uri to write")
                        .rng(URI_TID, "the uri with its host set")
                        .argLst(T(URI_TID), "the new host")
                        .body((lhs, inst) -> uri(lhs.uriValue().host(inst.arg(0).uriValue().toString().isEmpty() ? null : inst.arg(0).uriValue().toString())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PORT_INST_TID, "the port of the lhs uri")
                        .dom(URI_TID, "the uri to read")
                        .rng(INT_TID.maybe(), "the port of the lhs uri")
                        .argLst()
                        .body((lhs, inst) -> lhs.uriValue().hasPort() ? jnt(lhs.uriValue().port()) : noobj())
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PORT_INST_TID, "set the port of the lhs uri")
                        .dom(URI_TID, "the uri to write")
                        .rng(URI_TID, "the uri with its port set")
                        .argLst(T(INT_TID).predicate(is_(gte_(jnt(-1))).tryToInst()), "the new port")
                        .body((lhs, inst) -> uri(lhs.uriValue().port(inst.arg(0).intValue().intValue())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "project the lhs uri through the argument rec")
                        .dom(URI_TID, "the uri to project")
                        .rng(URI_TID, "the projected uri")
                        .argLst(REC_TYPE, "the projection rules")
                        .body((lhs, inst) -> {
                            // a computed argument is selected by its value (2026-12-10): a select's argument is no
                            // eager arg (Inst.Helper.BLOCKING_INST), so a selector cannot read the type of one written
                            // as code (*m, a sum of masks) and runs the first select over uri: a mask it computes is the
                            // segment-wise select's (Uri.Helper.select)
                            final Obj rules = inst.arg(0).isCall() ? inst.arg(0).apply(lhs) : inst.arg(0);
                            if (rules.isLst())
                                return lhs.asUri().jvm(Uri.Helper.select(lhs.uriValue(), rules.asLst()));
                            final Uri.Helper.UriProjected projected = Uri.Helper.project(
                                    lhs.uriValue(), rules.orElse(rec0()));
                            return uri(
                                    fURI.of(
                                            lhs.uriValue().s(),
                                            projected.scheme(),
                                            projected.host(),
                                            projected.port(),
                                            lhs.uriValue().machine(),
                                            projected.path(),
                                            lhs.uriValue().c(),
                                            lhs.uriValue().poly(),
                                            projected.query(),
                                            List.of()),
                                    lhs.tid(),
                                    lhs.vid());
                        })
                        .law(Law.pure)
                        .create(),
                // the segment-wise select (Marko, 2026-12-10), beside the projection through a rec: a lst of slots, a
                // mask, acts on the lhs uri's data segment by segment (Uri.Helper.select), the action of uri's
                // action_theory (mTypes). its rng is uri{?}, as plus's and mult's are, so its declaration is no other
                // select's: a contract's ?decq is keyed by its operation, the tid without its args
                // (Inst.Helper.operationTid), and the projection's is select?uri<=uri
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "select the data segments of the lhs uri through the argument lst of slots")
                        .dom(URI_TID, "the uri whose data segments are selected")
                        .rng(URI_TID.maybe(), "the uri the slots write, its location and its query kept")
                        .argLst(LST_TYPE, "the slots, one per data segment: _ keeps it, a uri replaces it (<> deletes it), a value replaces it with the text it prints ('' deletes it), ?(u) keeps what it shares with u, and code computes it, an int a segment; {n}_ keeps n segments, and {*}_ as many as the slots after it leave")
                        .body((lhs, inst) -> {
                            // a computed argument is selected by its value, as the projection's is: rules in a rec
                            // are the projection's
                            final Obj mask = inst.arg(0).isCall() ? inst.arg(0).apply(lhs) : inst.arg(0);
                            return mask.isRec() ? select_(mask).apply(lhs)
                                    : lhs.asUri().jvm(Uri.Helper.select(lhs.uriValue(), mask.asLst()));
                        })
                        .desc("an action \\(x \\cdot s\\) of masks on uris: a mask \\(s = [s_1, \\dots, s_n]\\) acts on the data of \\(x = l\\,d_1 \\cdots d_m\\), its location \\(l\\) kept, as \\(x \\cdot s = l\\,s_1(d_1) \\cdots s_k(d_k)\\) with \\(k = \\min(m, n)\\), linear in \\(x\\) and in \\(s\\): \\(x \\cdot 1 = x\\), \\((x + y) \\cdot s = x \\cdot s + y \\cdot s\\), \\(x \\cdot (s + t) = x \\cdot s + x \\cdot t\\), \\(0 \\cdot s = 0\\), and \\((x \\cdot s) \\cdot t = x \\cdot (st)\\), slot by slot for masks that keep the length")
                        .example("a/b/c ==[_,<>,_]", "a/c", null).example("/bodies/jupiter/moons/io ==[_,saturn,_,titan]", "/bodies/saturn/moons/titan", null).example("a/{b,d}/c ==[_,x,_]", "<a/x/{2}c>", null).example("/bodies/+/moons/+ ==[_,?(jupiter),_,_]", "/bodies/jupiter/moons/+", null).example("/bodies/jupiter/moons/io ==[{*}_,mult(radius)]", "/bodies/jupiter/moons/io/radius", null).example("/flybys/1 ==[_,plus(1)]", "/flybys/2", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.left_distributive,
                             Law.right_distributive)
                        .create(),
                // the word a uri writes, the ring homomorphism onto the word ring (Marko, 2026-11-28): its place, its
                // segments and its hops as letters, its sum the lst's, so <a/{b,d}/c> is [a,{b,d},c] and
                // <//0//1/data/g>
                // is [<//0>,<//1>,data,g]. the inverse of as?uri<=lst (Uri.Helper.asLst, Lst.Helper.asUri)
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs uri as the lst of its letters: its place, each segment and each hop")
                        .dom(URI_TID, "the uri to read")
                        .rng(LST_TID, "the lst sum of the uri's words")
                        .argLst(T(LST_TID), "the lst type")
                        .body((lhs, inst) -> Uri.Helper.asLst(lhs.asUri()))
                        .law(Law.pure)
                        .create(),
                // uri->str is sound (a uri prints and the same uri parses back), so it declares the opposing edge;
                // str->uri is lossy (only a legal uri is one; any other str is merely a str), so str's side
                // declares none.
                InstBuilder.build()
                        .tid(AS_INST_TID, "print the lhs uri into a str")
                        .dom(URI_TID, "the uri to convert")
                        .rng(STR_TID, "the lhs uri as a str")
                        .argLst(STR_TYPE, "the str type that receives the value")
                        .body((lhs, inst) -> str(lhs.uriValue().toString(), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .inverse(AS_INST_TID.dom(STR_TID).rng(URI_TID))
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(URI_TID)
                        .rng(INT_TID)
                        .argLst(INT_TYPE)
                        .body((lhs, inst) -> jnt(Integer.parseInt(lhs.uriValue().toString()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), null))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID)
                        .dom(URI_TID)
                        .rng(URI_TID)
                        .argLst(URI_TYPE)
                        .body((lhs, inst) -> uri(lhs.uriValue(), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HAS_INST_TID)
                        .dom(URI_TID, "a uri to check")
                        .rng(URI_TID.maybe(), "whether the domain matches arg regex")
                        .argLst(STR_TYPE, "the regex for matching")
                        .desc("check whether the lhs uri matches the regex arg")
                        .body((lhs, inst) -> CommonUtil.findSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).strValue(), CommonUtil::guardPattern), lhs.uriValue().toString()) ? lhs : noobj())
                        .law(Law.pure, Law.idempotent)
                        .converse(HAS_INST_TID.dom(URI_TID).rng(URI_TID.maybe()))
                        .create(),
                InstBuilder.build()
                        .tid(SPLIT_INST_TID)
                        .dom(URI_TID)
                        .rng(LST_TID)
                        .argLst(URI_TYPE)
                        .law(Law.pure)
                        .body((lhs, inst) -> lst(Arrays.stream(CommonUtil.splitSafely(REGEX_CACHE.computeIfAbsent(inst.arg(0).uriValue().toString(), CommonUtil::guardPattern), lhs.uriValue().toString())).map(MUri::uri)))
                        .create(),
                // the rotation (Marko, 2026-12-11): rot(k) pushes the data forward k positions, cyclically, so
                // a/b/c.rot(1) is c/a/b, the integers acting through it (Uri.Helper.rot). uri declares it a monoid
                // action (mTypes): the integers act through their add_monoid, plus adding two shifts and 0 the one. a
                // shift with a point coefficient ({2}1) is a sum of shifts, no integer, and int's plus drops an argument's point coefficient, so
                // the action law would not hold of it: it is refused until sums of shifts are designed
                InstBuilder.build()
                        .tid(ROT_INST_TID, "push the data segments, or with no data the //host hops, of the lhs uri forward by the argument int, cyclically")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID.maybe(), "the uri with its data, or its //host hops, rotated")
                        .argLst(INT_TYPE, "how many positions each segment or hop moves forward, back where negative")
                        .body((lhs, inst) -> lhs.asUri().jvm(Uri.Helper.rot(lhs.uriValue(), shift(inst.arg(0)))))
                        .desc("a rotation \\(x \\cdot k\\) of a uri's data by an integer: each term's segments move \\(k\\) positions forward, the last wrapping to the front, its location, query and branch marker kept. a term with no data turns its //host hops, one that ends at a ::machine:: stays, and a route whose earlier hop carries a machine part is refused. it is linear in \\(x\\), and the integers act through it: \\(x \\cdot 0 = x\\), \\((x \\cdot j) \\cdot k = x \\cdot (j + k)\\), \\((x + y) \\cdot k = x \\cdot k + y \\cdot k\\) and \\(0 \\cdot k = 0\\)")
                        .example("<a/b/c>.rot(1)", "<c/a/b>", null).example("<a/b/c>.rot(-1)", "<b/c/a>", null).example("</bodies/io>.rot(1)", "</io/bodies>", null).example("<//1//2//3>.rot(1)", "<//3//1//2>", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.right_distributive)
                        .create(),
                // the lattice of paths (2026-12-11; the article session, at Marko's delegation): a uri is a sum of
                // patterns over paths, the points of its terms adding where they overlap, and meet keeps each path at the
                // lesser of its two points, join at the greater, as rec's meet and join do (Uri.Helper.bound). uri
                // declares them as its lattice (mTypes), with no bottom, as a point may be negative, and no top, as no
                // point is greatest. the argument's point coefficient is its point's, as the shuffle's is, and the lhs's is the
                // stream's, which rides along, as rec's does
                InstBuilder.build()
                        .tid(MEET_INST_TID, "the meet of the lhs uri and the argument uri: the paths both match, each at the lesser of its two points")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID.maybe(), "the paths common to both uris")
                        .argLst(T(URI_TID.any()), "the uri to meet the lhs, of any point")
                        .body((lhs, inst) -> {
                            final Obj arg = inst.arg(0);
                            return lhs.asUri().jvm(Uri.Helper.bound(lhs.uriValue(),
                                                                    arg.uriValue().p(arg.uriValue().p().mult(arg.c())), true));
                        })
                        .desc("the meet \\(x \\sqcap y\\) of two uris, path by path: a uri is a sum of patterns over paths (\\(+\\) one segment, \\(\\#\\) a tail), the point it gives a path is the sum of the points of the terms that match it, and the meet keeps each path at the lesser of its two points. a path is matched as a pattern: the bare \\(\\#\\) and a \\(\\#\\) scheme match every path, a dot folds first, a location meets letter by letter as the data does, its \\(+\\) one hop and its \\(\\#\\) every hop after, the first stop's machine labels likewise, and hops and data never meet each other. a query constrains (a key either names is kept, one both name meets at its value), a branch marker that closes a literal is one position more, one after a wildcard reads relations and is kept from either side, a path that is only \\(\\#\\) holds every path at its location, rooted or not, an empty authority is none (file:///a is file:/a), and a root, a bracket and a span are otherwise compared exactly. a template, an open span, a wildcard machine past the first stop and a wildcard query key are refused, as is anything after a \\(\\#\\). it is commutative, associative and idempotent on the uris' points (the lhs's point coefficient is the stream's, and rides along), and has no top, as no point is greatest: \\(x \\sqcap 0\\) is x's negative part")
                        .example("<bodies/+/moons/io>.meet(<bodies/jupiter/moons/+>)", "<bodies/jupiter/moons/io>", null).example("<a/+>.plus(<a/b>).meet(<a/b>)", "<a/b>", "path by path, not term by term").example("<a/b>.meet(<a/c>)", "<noobj>", null)
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(JOIN_INST_TID, "the join of the lhs uri and the argument uri: the paths either matches, each at the greater of its two points")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID.maybe(), "the paths of either uri")
                        .argLst(T(URI_TID.any()), "the uri to join the lhs, of any point")
                        .body((lhs, inst) -> {
                            final Obj arg = inst.arg(0);
                            return lhs.asUri().jvm(Uri.Helper.bound(lhs.uriValue(),
                                                                    arg.uriValue().p(arg.uriValue().p().mult(arg.c())), false));
                        })
                        .desc("the join \\(x \\sqcup y\\) of two uris, path by path: each path at the greater of the points the two uris give it, so \\(x + y = (x \\sqcap y) + (x \\sqcup y)\\) and a path both match is read once. it is commutative, associative and idempotent on the uris' points (the lhs's point coefficient is the stream's, and rides along), and has no bottom, as a point may be negative: \\(x \\sqcup 0\\) is x's positive part, and \\(x = (x \\sqcup 0) + (x \\sqcap 0)\\)")
                        .example("<a/{b,{-1}c}>.join(<noobj>)", "<a/b>", "the positive part").example("<a/+>.meet(<+/b>).plus(<a/+>.join(<+/b>)).eq(<a/+>.plus(<+/b>))", "true", null)
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                // the Hadamard product (Marko, 2026-12-24), sugar =o=, lst's and rel's over uris: each term of the lhs meets
                // each term of the argument as a match (Uri.Helper.hmult, fURI.Helper.meet), the paths both match at the
                // product of their points. uri declares it beside its rings, as hadamard_ring and
                // hadamard_commutative_monoid (mTypes). Its argument is no eager arg, as lst's is not
                InstBuilder.build()
                        .tid(HMULT_INST_TID, "multiply the lhs uri by the argument uri path by path: the Hadamard product of their terms")
                        .dom(URI_TID, "the lhs uri")
                        .rng(URI_TID, "the product, the hole <noobj> when no path survives")
                        .argLst(T(URI_TID.any()), "the uri to multiply by, counted by its point")
                        .blocking()
                        .body((lhs, inst) -> {
                            final Obj arg = inst.arg(0).isCall() ? inst.arg(0).apply(lhs) : inst.arg(0);
                            return arg.isNoObj() ? Uri.ZERO : lhs.asUri().<Obj>jvm(Uri.Helper.hmult(lhs.uriValue(),
                                    arg.uriValue().p(arg.uriValue().p().mult(arg.c()))));
                        })
                        .desc("the Hadamard product \\(f(x, y) \\mapsto x \\odot y\\): each term of the lhs uri meets each term of the argument as a match, at the paths both match, and their points multiply. A uri's location is a word of letters, its host and each later hop, met as its data is: + meets one at that one, and # every one after it with the root and the data that follow, so //+/a meets //1/a at //1/a. The location and the data are two components, whose letters never meet each other, the first stop's machine labels meet as the data's do, a query constrains, a branch marker that closes a literal is one position more and one after a wildcard reads relations, a path that is only # holds every path at its location, an empty authority is none (file:///a is file:/a), and the root and the bracket must agree where no # covers them. Two paths at two locations or of two lengths multiply to the hole <noobj>, the zero, and the bare # matches every path, so it is the one, as a # scheme matches every path too. A template, an open span, a wildcard machine past the first stop, a wildcard query key and anything after a # are refused, as products not taken yet")
                        .example("<//+/a> =o= <//1/a>", "<//1/a>", "a hop's + is a match")
                        .example("<//1> =o= <//+/+>", "<noobj>", "two traversals of two lengths are none")
                        .example("<a/b/c> =o= <#>", "<a/b/c>", "the bare # is the one")
                        .example("<a/{2}b> =o= <a/{3}+>", "<a/{6}b>", "the points multiply")
                        .law(Law.monoidic, Law.commutative, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(CONV_INST_TID, "the converse of the lhs uri, its span {-1}: the data reversed and a location kept")
                        .dom(URI_TID, "a uri")
                        .rng(URI_TID, "the uri with its data reversed")
                        .argLst()
                        .body((lhs, _) -> lhs.asUri().conv())
                        // .derivation(conv_(),)
                        // .desc("an involution \\(r \\mapsto r^{\\top}\\): \\((x \\Rightarrow y)^{\\top} = y^{\\top}
                        // \\Rightarrow x^{\\top}\\), an end that is no rel its own converse, so \\((a \\Rightarrow
                        // b)^{\\top} = b \\Rightarrow a\\) and \\((a \\Rightarrow b)\\,(b \\Rightarrow a) = a
                        // \\Rightarrow a\\)")
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code rel::T}'s operations: the conversions, the selectors, the relation ring (Parametric Identities in Ring
     * theory): the sum of arrows, composition, and the parametric identities, and the cascade that runs a chain. every
     * one is pure, so a chain of them floats and distributes.
     */
    public static Set<Inst> rels_insts() {
        final fURI converseTid = REASSOC_INST_TID.extend(CONVERSE);
        final fURI optionalPath = URI_TID.maybe();
        final fURI result = REL_TID.maybe();
        final String pathDoc = "a relative path of dom and rng steps to the relation to rotate. the default is the outer relation";

        // an end of a rel under the converse: a rel conversed through, any other end kept as it is. rel's recursion is
        // its
        // own (the free monoid): another type's converse is never pushed onto an end, so a lst or a rec end stays put
        final Obj[] conversedEnd = {isa_(T(REL_TID)).conv_(), is_(not_(isa_(T(REL_TID))))};
        return new LinkedHashSet<>(List.of(
                InstBuilder.build().tid(MAPP_INST_TID, "apply arg to the tail and head of the rel")
                        .dom(REL_TID, "the lhs rel containing elements to map")
                        .rng(REL_TID, "the lhs rel with mapped elements")
                        .argLst(ALL_TYPE, "a rel element to obj mapping")
                        .body((lhs, inst) -> lhs.asRel().jvm(Tuple.Pair.with(lhs.asRel().first().apply(inst.arg(0)), lhs.asRel().second().apply(inst.arg(0)))))
                        .law(Law.pure)
                        .form(Inst.Form.mapper)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "the lhs rel as the lst of its two ends")
                        .dom(REL_TID, "the rel to convert")
                        .rng(LST_TID, "the lst [dom,rng]")
                        .argLst(LST_TYPE, "the lst type that receives the ends")
                        .body((lhs, inst) -> lst(List.of(lhs.asRel().jvm().get0(), lhs.asRel().jvm().get1()), inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "the lhs rel as the rec of one entry, its domain keying its range")
                        .dom(REL_TID, "the rel to convert")
                        .rng(REC_TID, "the rec [dom=>rng]")
                        .argLst(T(REC_TID), "the rec type that receives the entry")
                        .body((lhs, _) -> rec(lhs.asRel().jvm().get0(), lhs.asRel().jvm().get1()))
                        .law(Law.pure)
                        .create(),
                // a stream of rels is expanded, a rec of rels compressed (Marko, 2026-12-01): the merge into a rec
                // gathers
                // the arrows, and the split below takes a rel back to them. the merge holds no monoidic claim: the
                // argument's data arrows join every call, so partial merges recombined would count them twice
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "merge the lhs rels into the argument rec, a domain's ranges gathered: rec's own sum of their arrows")
                        .dom(REL_TID.maybeSome(), "the rels to merge")
                        .rng(REC_TID, "the rec of their gathered arrows")
                        .argLst(T(REC_TID), "the rec the arrows merge into: an entry whose ends are each _ or # lays them out (_ keeps that end one obj, # gathers it), any other entry is data")
                        .body((lhs, inst) -> Rel.Helper.merge(lhs, inst.arg(0).asRec()))
                        .law(Law.pure)
                        .create(),
                // with no layout, rels collect into their sum (Marko, 2026-12-17: "we don't want to jump carrier sets"):
                // rel's theories are a bag's, rel{*}, so the polynomial a stream of arrows collects into is that bag in
                // its coupled form, one rel per head (Rel.Helper.sum), never the rec the layout merge above makes:
                // {(a=>1),(a=>2),(b=>3)}>- is {a=>{1,2},b=>3}, an edge list's adjacency list
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "collect a stream of rels into their sum, one rel per head")
                        .dom(REL_TID.maybeSome(), "the rels, a polynomial's monomials")
                        .rng(REL_TID.maybeSome(), "their sum, the rels of one head coupled")
                        .argLst()
                        .body((lhs, _) -> Rel.Helper.sum(lhs))
                        .law(Law.pure, Law.monoidic, Law.commutative)
                        .create(),
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "split the lhs rel into its arrows, one per member of its domain and member of its range")
                        .dom(REL_TID, "a rel, either end a stream")
                        .rng(REL_TID.maybeSome(), "its arrows, each end one obj, counted by its members' counts")
                        .argLst()
                        .body((lhs, _) -> objs(Rel.Helper.arrows(lhs.asRel()).map(Obj::as)))
                        // the unfold of the merge's fold, as uri's split is: {a,b}=>c is (a=>c) + (b=>c)
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "split the lhs into a rel: the argument rel's two ends, each applied to the lhs")
                        .dom(A, "the obj to split")
                        .rng(REL_TID, "the rel of the two results")
                        .argLst(T(REL_TID), "the rel of the two instructions applied to the lhs")
                        .appliesArgumentElements()
                        .appliedCodes(inst -> Inst.Helper.argumentElements(inst.arg(0)))
                        .body((lhs, inst) -> {
                            final Rel argument = inst.arg(0).asRel();
                            return rel(Tuple.Pair.with(
                                               Processor.Helper.applyArgumentElement(lhs, argument.first()),
                                               Processor.Helper.applyArgumentElement(lhs, argument.second())),
                                       argument.tid(), null);
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(DOM_INST_TID, "the domain of the lhs rel, the end it relates from")
                        .dom(REL_TID, "a rel")
                        .rng(ALL.maybeSome(), "its domain")
                        .argLst()
                        .body((lhs, _) -> lhs.relValue().get0())
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(RNG_INST_TID, "the range of the lhs rel, the end it relates to")
                        .dom(REL_TID, "a rel")
                        .rng(ALL.maybeSome(), "its range")
                        .argLst()
                        .body((lhs, _) -> lhs.relValue().get1())
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "the parts of the lhs rel that the argument rel's pattern matches")
                        .dom(REL_TID, "a rel")
                        .rng(REL_TID.maybe(), "the selected rel, or noobj")
                        .argLst(T(REL_TID), "the rel pattern")
                        .body((lhs, inst) -> Rel.Helper.select(lhs, inst.arg(0)))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "select the vertices of each rel traversal through the argument list of slots")
                        .dom(REL_TID.any(), "the traversals")
                        .rng(REL_TID.any(), "the selected traversals with at least two vertices")
                        .argLst(LST_TYPE, "the positional mask")
                        .body((lhs, inst) -> Rel.Helper.select(lhs, inst.arg(0)))
                        .law(Law.pure, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "consume a matching prefix of each rel traversal and sum the residual traversals")
                        .dom(REL_TID.any(), "the traversals")
                        .rng(REL_TID.any(), "the residuals, with the rel unit for a complete match")
                        .argLst(T(REL_TID.any()), "the sum of traversal prefixes")
                        .body((lhs, inst) -> Rel.Helper.derivative(lhs, inst.arg(0)))
                        .law(Law.pure, Law.left_distributive, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "consume a list of rel traversal prefixes from left to right")
                        .dom(REL_TID.any(), "the traversals")
                        .rng(REL_TID.any(), "the residual traversals")
                        .argLst(T(REL_PREFIX_STEPS_TID), "the ordered traversal prefixes")
                        .body((lhs, inst) -> Rel.Helper.derivative(lhs, inst.arg(0)))
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.right_distributive)
                        .create(),
                // a relation is a bag of rels, its heads coupled (Marko, 2026-11-28, 2026-12-01 and 2026-12-04): the
                // sum takes the lhs bag whole, a lone rel a bag of one, and adds the argument's rels once, joining the
                // heads by rec's merge and unwrapping the rec back into rels (Rel.Helper.sum), so rels of one head are
                // one rel, their tails merged below it: (a=>b)+(c=>d) is {a=>b,c=>d}, (a=>b)+(a=>c) is a=>{b,c}, and
                // (a=>(b=>c))+(a=>(b=>d)) is a=>(b=>{c,d}), each exact as => is bilinear, and (x+y)+z and x+(y+z) are
                // both {x,y,z}. a coefficient is its monomial's (Marko, 2026-12-18: "the polynomial coefficient
                // distributes across all monomials multiplicatively"): a counted rel is that many of its arrows, their
                // counts carried onto their tails, never copies of the sum, so {2}(a=>b)+(b=>c) is {{2}(a=>b),(b=>c)},
                // as the stream {(a=>b),(a=>b)} adds (b=>c) once. the zero, an arrow with no object at either end, is
                // no arrow, so it adds nothing, arrows that cancel leave nothing, and a zero the expression states on the
                // left adds as noobj does: (a=>b).zero().plus(x) is x. a zero computed at run time is an empty stream,
                // which no instruction is applied to, a gather's barrier included. parked 2026-12-01 because a gathering
                // dom split the fallback's grain vote for every plus, it returned when the lhs's own kind came to vote
                // a mixed grain (Inst.resolve, 2026-12-18) and when its form became its own contract's, a gather
                // (InstBuilder's contract forms, Marko, 2026-12-18)
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "sum the lhs bag of rels and the argument: one stream of their rels, the argument added once, rels of one head one rel")
                        .dom(REL_TID.any(), "the lhs bag of rels, the zero included")
                        .rng(REL_TID.maybeSome(), "the sum, its rels as a stream")
                        .argLst(T(REL_TID.any()), "the relation to add")
                        .body((lhs, inst) -> Rel.Helper.sum(objs(Stream.concat(lhs.stream(), inst.arg(0).stream()))))
                        .law(Law.commutative, Law.pure)
                        // a gather, never a reducer (Marko, 2026-12-18): the sum takes the stream whole, so no lane runs a
                        // part of it, and it is no fold the partials recombine through, as home would add the argument again
                        .form(Inst.Form.gather)
                        .create(),
                // the difference is the sum with the argument's additive inverse, x-y is x+(-y), its rels negated and
                // added once to the lhs bag taken whole, as plus takes it
                InstBuilder.build()
                        .tid(MINUS_INST_TID, "subtract the argument relation from the lhs bag of rels: the lhs plus the argument's additive inverse")
                        .dom(REL_TID.any(), "the lhs bag of rels, the zero included")
                        .rng(REL_TID.any(), "the difference, its rels as a stream")
                        .argLst(T(REL_TID.any()), "the relation to subtract")
                        .body((lhs, inst) -> Rel.Helper.sum(objs(Stream.concat(lhs.stream(), inst.arg(0).stream().map(Obj::asRel).map(Rel::neg)))))
                        .law(Law.pure)
                        .form(Inst.Form.gather)
                        .create(),
                InstBuilder.build()
                        .tid(MULT_INST_TID, "compose the lhs rel with the argument: (a=>b)·(b=>c) is a=>c")
                        .dom(REL_TID, "the lhs rel")
                        .rng(REL_TID.maybeSome(), "the composite, one arrow per object the join yields, the zero when the arrows do not meet")
                        .argLst(T(REL_TID.maybeSome()), "the rel or rels to compose with")
                        .body((lhs, inst) -> {
                            if (lhs.asRel().isZero()) return lhs.asRel().c(cInt.ZERO());
                            if (inst.arg(0).isObjs()) {
                                return objs(
                                        inst.arg(0).stream().map(Obj::<Rel>as).map(rhs -> {
                                            if (rhs.isZero()) return rhs.c(cInt.ZERO());
                                            if (lhs.asRel().isOne()) return rhs;
                                            else if (rhs.isOne()) return lhs;
                                            return lhs.asRel().mult(rhs);
                                        }));
                            } else {
                                if (lhs.asRel().isOne()) return inst.arg(0);
                                else if (inst.arg(0).asRel().isOne()) return lhs;
                                return lhs.asRel().mult(inst.arg(0).asRel());
                            }
                        })
                        .law(Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MEET_INST_TID, "take the lesser point of each arrow in the two rel streams")
                        .dom(REL_TID.any(), "the lhs graph")
                        .rng(REL_TID.any(), "the meet of the graphs")
                        .argLst(T(REL_TID.any()), "the rhs graph")
                        .body((lhs, inst) -> Rel.Helper.bound(lhs, inst.arg(0), true))
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(JOIN_INST_TID, "take the greater point of each arrow in the two rel streams")
                        .dom(REL_TID.any(), "the lhs graph")
                        .rng(REL_TID.any(), "the join of the graphs")
                        .argLst(T(REL_TID.any()), "the rhs graph")
                        .body((lhs, inst) -> Rel.Helper.bound(lhs, inst.arg(0), false))
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                // the Hadamard product (Marko, 2026-12-23), sugar =o=, lst's (Lst.Helper.hmult) over arrows: the lhs rel
                // meets each rel of the argument end by end (Rel.Helper.hmult), the product written into the lhs, whose
                // type passes through. rel declares it beside composition's ring, as hadamard_ring and
                // hadamard_commutative_monoid (mTypes). Its argument is no eager arg, as lst's is not
                InstBuilder.build()
                        .tid(HMULT_INST_TID, "multiply the lhs rel by each rel of the argument end by end: the Hadamard product of their arrows")
                        .dom(REL_TID, "the lhs rel")
                        .rng(REL_TID.any(), "the products with the rels of the argument, summed: one rel written into the lhs rel, or several, noobj when no arrow survives")
                        .argLst(T(REL_TID.any()), "the rels to multiply by, each counted by its point")
                        .blocking()
                        .body((lhs, inst) -> Rel.Helper.hmult(lhs.asRel(), inst.arg(0).isCall() ? inst.arg(0).apply(lhs) : inst.arg(0)))
                        .desc("the Hadamard product \\(f(x, y) \\mapsto x \\odot y\\): the lhs rel meets each rel of the argument end by end, first with first and second with second, a nested rel meeting a nested rel the same way, a lst end meeting a lst end by lst's product, a rec end a rec end by rec's, entry by entry, and a stream end meeting the other end member by member. At an end the keep _ hands the other on, two values meet when they are equal, two uris with a wildcard between them where either tests the other, keeping the one the other generalizes, and code or a type meets a value for which it returns something, keeping the value, where a fail it returns comes back. The products sum into one rel, written into the lhs rel, whose type passes through, or into several rels of the lhs's type; the points multiply, an arrow with an end that meets nothing is noobj, and (_=>_) is the one. Two equal instructions or types at one end meet as one, and two different ones are refused as a product not taken yet")
                        .example("(a=>{b,c}) =o= (_=>c)", "(a=>c)", "a stream end meets member by member")
                        .example("(a=>b) =o= (a=>c)", "noobj", "two different arrows multiply to nothing")
                        .example("(1=>5) =o= (_=>is(gt(3)))", "(1=>5)", "code keeps a value for which it returns something")
                        .example("(a=>{2}b) =o= (a=>{3}b)", "(a=>{6}b)", "the points multiply")
                        .law(Law.monoidic, Law.commutative, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SHUFFLE_INST_TID, "interleave each pair of traversals from the two rel streams, moving one uri coordinate at a time")
                        .dom(REL_TID.maybeSome(), "the lhs traversals")
                        .rng(REL_TID.maybeSome(), "the sum of the interleaved traversals")
                        .argLst(T(REL_TID.maybeSome()), "the rhs traversals")
                        .body((lhs, inst) -> Rel.Helper.shuffle(lhs, inst.arg(0)))
                        .law(Law.monoidic, Law.left_distributive, Law.right_distributive, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PROD_INST_TID, "compose a rel stream in order: (a=>b)·(b=>c)·(c=>d) is a=>d")
                        .dom(REL_TID.any(), "a rel stream whose member points count positive copies")
                        .rng(REL_TID.any(), "the composite, one arrow per object the joins yield")
                        .argLst()
                        .seed(Rel.rel_noobj().one())
                        .body((lhs, inst) -> {
                            Obj product = inst.seed();
                            for (final Obj member : lhs.stream().toList()) {
                                final cInt copies = Obj.Helper.copies(member);
                                final Rel factor = member.p(cInt.ONE()).asRel();
                                final Long count = copies.isExact() ? copies.min() : null;
                                if (null == count || count < 1L)
                                    throw MTronException.of(
                                            "the product of a rel stream counts %s copies of %s: a point in a stream counts copies, never a span",
                                            copies, factor);
                                for (long i = 0; i < count && !product.isNoObj(); i++) {
                                    product = objs(product.stream().map(arrow ->
                                                                                arrow.isFail() ? arrow : arrow.asRel().mult(factor)));
                                }
                            }
                            return product;
                        })
                        .law(Law.monoidic, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "the additive inverse of the lhs rel: -1 on its point, so a rel and its inverse cancel in a sum")
                        .dom(REL_TID, "a rel")
                        .rng(REL_TID.c(cInt.ANTIONE()), "the additive inverse, its point negated: {-1}<={1}")
                        .argLst()
                        .body((lhs, _) -> lhs.asRel().neg())
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SUM_INST_TID, "the sum of a stream of rel is a stream of rel")
                        .dom(REL_TID.maybeSome(), "a stream of rel")
                        .rng(REL_TID.maybeSome(), "the sum of rels with unique doms aggregating rng")
                        .argLst()
                        .body((lhs, _) -> Rel.Helper.sum(lhs))
                        // a sum of partial sums merges their heads as the sum of the whole does, in any order, so an
                        // unbounded rel sum recombines across places as rec sum does (Marko, 2026-12-17)
                        .law(Law.monoidic, Law.commutative, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(CONV_INST_TID, "the converse of the lhs rel: its ends swapped, each nested rel conversed through, its point kept and its type run backward, (a=>b) to (b=>a), a=>(b=>c) to (c=>b)=>a and created::(marko=>lop) to {-1}created::(lop=>marko), the transpose of its matrix")
                        .dom(REL_TID, "a rel")
                        .rng(REL_TID, "the converse, the inverse under composition at ends that are no rels")
                        .argLst()
                        .body((lhs, _) -> lhs.asRel().conv())
                        .derivation(conv_(), split_(rel(rng_().branch_(conversedEnd), dom_().branch_(conversedEnd))))
                        .desc("an involution \\(r \\mapsto r^{\\top}\\): \\((x \\Rightarrow y)^{\\top} = y^{\\top} \\Rightarrow x^{\\top}\\), an end that is no rel its own converse, so \\((a \\Rightarrow b)^{\\top} = b \\Rightarrow a\\) and \\((a \\Rightarrow b)\\,(b \\Rightarrow a) = a \\Rightarrow a\\)")
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(REASSOC_INST_TID)
                        .dom(REL_TID, "a nested relation")
                        .rng(result, "the reassociated relation, or noobj if the rotation is undefined")
                        .argLst(T(optionalPath), pathDoc)
                        .converse(converseTid.dom(REL_TID).rng(result).args(optionalPath))
                        .body((lhs, inst) -> Rel.Helper.reassociate(lhs.asRel(), inst.arg(0), false))
                        .desc("a rotation grouping one nested relation's first two parts: \\(\\alpha^{-1}\\bigl(a \\Rightarrow (b \\Rightarrow c)\\bigr) = (a \\Rightarrow b) \\Rightarrow c\\), a negative span running the converse \\(\\alpha\\) at the same path. each part can itself be a relation; the rotation preserves their order and values, and the rebuilt relation is an unaddressed rel::T with the original span and point. the inner relation being rotated must be an unaddressed plain rel with unit span and point; if the path reaches no relation or it cannot be rotated, the result is noobj")
                        .example("(a=>b=>c).reassoc()", "((a=>b)=>c)", null)
                        .example("((a=>b)=>c).{-1}reassoc()", "a=>(b=>c)", null)
                        .example("(a=>b=>c=>d).reassoc(rng)", "a=>((b=>c)=>d)", null)
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(converseTid)
                        .dom(REL_TID)
                        .rng(result)
                        .argLst(T(optionalPath), pathDoc)
                        .converse(REASSOC_INST_TID.dom(REL_TID).rng(result).args(optionalPath))
                        .body((lhs, inst) -> Rel.Helper.reassociate(lhs.asRel(), inst.arg(0), true))
                        .desc("rotate \\((a \\Rightarrow b) \\Rightarrow c\\) to \\(a \\Rightarrow (b \\Rightarrow c)\\) at the selected relation")
                        .law(Law.pure)
                        .create(),
                // >| on a rel (Marko, 2026-12-14): the rel dom applied to the rel rng. pure (Marko: "pure is not a function
                // of its arguments but a function of itself")
                InstBuilder.build()
                        .tid(CASCADE_INST_TID, "applies the dom of the rel to the rng of the rel")
                        .dom(REL_TID, "the rel")
                        .rng(ALL.maybeSome(), "the dom applied to the rng")
                        .argLst()
                        .body((lhs, _) -> Rel.Helper.cascade(lhs.asRel()))
                        .desc("the rel dom applied to the rel rng")
                        .example("(1=>plus(2)=>mult(3)).>|", "3=>mult(3)", null)
                        .example("(1=>plus(2)=>mult(3)).{2}>|", "9", null)
                        .example("(3=>({mult(3),plus(5)}=>neg())).>|", "{9=>neg(),8=>neg()}", null)
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(CYCLE_INST_TID, "how often the lhs rel's tail, the value its first end traversals back to, comes back along the chain, its ends read in order: a=>(b=>(c=>b)) has none, its conv() one")
                        .dom(REL_TID, "a rel")
                        .rng(INT_TID, "the count, a stream end summed by its members and each word weighted by its points")
                        .argLst()
                        .body((lhs, _) -> jnt(lhs.asRel().cycles()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "the unity of the relation ring: id()=>id(), the parametric diagonal")
                        .dom(REL_TID.maybe(), "a rel, the zero included: every element has a unity")
                        .rng(REL_TID, "the unity")
                        .argLst()
                        .body((lhs, _) -> lhs.asRel().one())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the relation ring: noobj=>noobj, the empty sum")
                        .dom(REL_TID.maybe(), "a rel, the zero included: every element has a zero")
                        .rng(REL_TID, "the zero")
                        .argLst()
                        .body((lhs, _) -> lhs.asRel().zero())
                        .law(Law.unit, Law.idempotent, Law.absorbing, Law.pure)
                        .create()));
    }

    /**
     * {@code lst::T}'s operations: the word ring, the selectors, and the folds.
     */
    public static Set<Inst> lsts_insts() {
        return new LinkedHashSet<>(List.of(
                // >| on a lst (Claim 22, Lst.Helper.fold): each element applied to what the elements before it answered
                InstBuilder.build()
                        .tid(CASCADE_INST_TID, "applies each element of the lst to what the elements before it returned")
                        .dom(LST_TID, "a lst of objs")
                        .rng(ALL.maybeSome(), "the result of composing the objs of the lst through application")
                        .argLst()
                        .body((lhs, _) -> Lst.Helper.fold(lhs.asLst(), lhs))
                        .example("[1,plus(2),plus(3)].>|", "6", null)
                        .example("[1,plus(2),plus(3)].{*}>|", "{[1,plus(2),plus(3)],{+}6}", null)
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ROT_INST_TID, "rotate the slots of each word in the lhs lst")
                        .dom(LST_TID, "a lst")
                        .rng(LST_TID, "the sum of the rotated words")
                        .argLst(INT_TYPE, "positions forward, backward when negative")
                        .body((lhs, inst) -> Lst.Helper.rot(lhs.asLst(), shift(inst.arg(0))))
                        .desc("rotate each word by the given number of positions modulo its length, wrapping the last slot to the front. "
                              + "A nested lst moves as one letter. The empty word and the zero stay fixed.")
                        .example("[a,b,c].rot(1)", "[c,a,b]", null)
                        .example("[a,b,c].rot(-1)", "[b,c,a]", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "the left quotient of two list word polynomials")
                        .dom(LST_TID, "the word to differentiate")
                        .rng(LST_TID, "the remaining suffix")
                        .argLst(T(LST_TID.any()), "the prefix to consume")
                        .body((lhs, inst) -> Lst.Helper.derivative(lhs.asLst(), inst.arg(0).asLst()))
                        .form(Inst.Form.mapper)
                        .desc("prefix words act by concatenation: the empty word leaves the lst unchanged, a miss contributes [noobj], and the derivative distributes over both sums of words")
                        .example("[a,b,c].deriv([a,b])", "[c]", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive)
                        .create(),
                InstBuilder.build().tid(MAPP_INST_TID, "apply arg to every element of lhs lst")
                        .dom(LST_TID, "the lhs lst containing elements to map")
                        .rng(LST_TID, "the lhs lst with mapped elements")
                        .argLst(ALL_TYPE, "a lst element mapping to obj")
                        .body((lhs, inst) -> lhs.jvm(lhs.lstValue().stream().map(e -> inst.arg(0).apply(e)).collect(CommonUtil.ListCollector.single())))
                        .law(Law.pure)
                        .form(Inst.Form.mapper)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the lst word ring: [noobj], the lst of a hole, what a sum of cancelling lsts answers")
                        .dom(LST_TID, "the lhs lst")
                        .rng(LST_TID, "the zero, [noobj]")
                        .argLst()
                        .body((lhs, _) -> lhs.asLst().zero())
                        .law(Law.unit, Law.idempotent, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "the unity of the lst word ring: the empty lst [,], the identity of concatenation")
                        .dom(LST_TID, "the lhs lst")
                        .rng(LST_TID, "the empty lst")
                        .argLst()
                        .body((lhs, _) -> lhs.asLst().one())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(CYCLE_INST_TID, "how often the lhs lst's letter at [0] comes back in its word: [a,b,a] has one, and a brace sums its words' counts")
                        .dom(LST_TID, "the lhs lst")
                        .rng(INT_TID, "the count, summed over the lst's words by their coefficients")
                        .argLst()
                        .body((lhs, _) -> jnt(lhs.asLst().cycles()))
                        .law(Law.pure)
                        .create(),
                // the word ring's sum (Marko, 2026-11-25): the argument counts by its point, as a uri's does, so the
                // 11-17
                // refusal of a bulked argument ("one lst appends one lst") is retired with the append it guarded
                InstBuilder.build()
                        .tid(PLUS_INST_TID)
                        .dom(LST_TID, "the lhs lst")
                        .rng(LST_TID, "the sum, the zero [noobj] when its words cancel")
                        .argLst(T(LST_TID.c(cInt.ANY())), "the lst to add, counted by its point")
                        .body((lhs, inst) -> lhs.asLst().plus(inst.arg(0).asLst()))
                        .desc("add the argument lst to the lhs lst in the word ring: one lst, their shared prefix and suffix around a brace of what differs; a branch function \\(f(x, y) \\mapsto x + y\\): two timelines as one lst, \\([a,b,c] + [a,d,c] = [a,\\{b,d\\},c]\\)")
                        .law(Law.monoidic, Law.commutative, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "the additive inverse of the lhs lst: -1 on its first letter, a lst being multilinear in its letters")
                        .dom(LST_TID, "a lst")
                        .rng(LST_TID, "the additive inverse")
                        .argLst()
                        .body((lhs, _) -> lhs.asLst().neg())
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MINUS_INST_TID, "subtract the argument lst from the lhs lst in the word ring: the lhs plus the argument's additive inverse")
                        .dom(LST_TID, "the lhs lst")
                        .rng(LST_TID, "the difference, the zero [noobj] when its words cancel")
                        .argLst(T(LST_TID.c(cInt.ANY())), "the lst to subtract, counted by its point")
                        .body((lhs, inst) -> lhs.asLst().minus(inst.arg(0).asLst()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MULT_INST_TID, "concatenate the argument lst onto the lhs lst: the word ring's product, with the unity [,]")
                        .dom(LST_TID, "the lhs lst")
                        .rng(LST_TID.maybe(), "the concatenation, the zero [noobj] when either holds no word, noobj when either is noobj")
                        .argLst(T(LST_TID.c(cInt.ANY())), "the lst to follow the lhs lst, its point on the product's first letter")
                        .body((lhs, inst) -> lhs.asLst().mult(inst.arg(0).asLst()))
                        .desc("a product function \\(f(x, y) \\mapsto xy\\): one timeline after another, \\([1,2] \\cdot [3] = [1,2,3]\\)")
                        .law(Law.monoidic, Law.absorbing, Law.pure)
                        .create(),
                // the Hadamard product (Marko, 2026-12-23), sugar =o=: a second product over the word ring's sum, the
                // words of two lsts multiplied position by position where their lengths agree (Lst.Helper.hmult). lst
                // declares it beside mult's ring, as hadamard_ring and hadamard_commutative_monoid (mTypes), and each
                // law of it is judged in those blocks. Its argument is no eager arg, as select's is not: a mask's keeps
                // and code meet the letters in the body, and a computed argument is multiplied by its value
                InstBuilder.build()
                        .tid(HMULT_INST_TID, "multiply the lhs lst by the argument lst position by position: the word ring's Hadamard product")
                        .dom(LST_TID, "the lhs lst")
                        .rng(LST_TID.maybe(), "the product, the zero [noobj] when no word survives, noobj when the argument is noobj")
                        .argLst(T(LST_TID.c(cInt.ANY())), "the lst to multiply by, counted by its point")
                        .blocking()
                        .body((lhs, inst) -> {
                            final Obj rhs = inst.arg(0).isCall() ? inst.arg(0).apply(lhs) : inst.arg(0);
                            return rhs.isNoObj() ? Lst.lst_noobj() : lhs.jvm(Lst.Helper.hmult(lhs.asLst(), rhs.asLst()).lstValue());
                        })
                        .desc("the Hadamard product \\(f(x, y) \\mapsto x \\odot y\\): each word of the lhs meets each word of the argument position by position, and a pair makes a word only where their lengths agree, a run of keeps ({*}_) stretched to fit. At a position the keep _ hands the other letter on, two values meet when they are equal, two uris with a wildcard between them where either tests the other, keeping the one the other generalizes, and code or a type meets a value for which it returns something, keeping the value, where a fail it returns comes back. A pair that differs anywhere adds nothing, the coefficients multiply, [noobj] is the zero and [{*}_] the one. Two instructions or types at one position, and two runs of keeps neither of which is [{*}_], are refused as products not taken yet")
                        .example("[1,{2,5},3] =o= [_,2,_]", "[1,2,3]", null)
                        .example("[1,2,3] =o= [_,_]", "[noobj]", "the lengths must agree")
                        .example("[1,2,3] =o= [_,{*}_]", "[1,2,3]", "a run of keeps stretches to fit")
                        .example("[{2}a,b] =o= [{3}a,b]", "[{6}a,b]", "the coefficients multiply")
                        .law(Law.monoidic, Law.commutative, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "split the lhs into the slots of the lst the argument inst builds")
                        .dom(A, "the obj to split")
                        .rng(LST_TID, "the lst of split objs")
                        .argLst(LST_TYPE, "the list of instructions, each applied to the lhs")
                        .appliesArgumentElements()
                        .appliedCodes(inst -> Inst.Helper.argumentElements(inst.arg(0)))
                        .body((lhs, inst) -> inst.arg(0).jvm(inst.arg(0).elements().map(e -> Processor.Helper.applyArgumentElement(lhs, e)).toList()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "merge the slots of the lhs lst into an obj stream")
                        // merge?A{*}<=lst[{**}A{*}](): the a the lst's indices hold is the a it hands on (Marko,
                        // 2026-11-18), so order(…).merge() over ints is an int stream and what follows it is typed. an
                        // index holds any point coefficient, a negative point too (Marko, 2026-11-24): [{2}5,{-2}5,7]>- is 7, the 5s
                        // canceling, where {*}, zero to unbounded, refused the anti-member. a bracket reads its entries
                        // as values, {point}value{span} (Type#lstIndices), so the point coefficient is the uri's leading b: {**}A{*}
                        // is A.maybeSome().s(ANY). the range stays A{*} (Marko, 2026-11-24, domain only): the binder
                        // binds a reducer's A{*} dom only from a coefficient within {*}, so under an A{**} range the
                        // sum
                        // after a merge was left unbound and folded per obj ([1,2,3]>-.sum() was {1,2,3}). a lst that
                        // unrolls to a negative total ([{-2}5]>-) is a range fail until stream doms take {**}
                        .dom(LST_TID.poly(A.maybeSome().s(cInt.ANY())), "the lst to merge")
                        .rng(A.maybeSome(), "the merged objs")
                        .argLst()
                        .body((lhs, inst) -> objs(lhs.elements()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "merge the slots of the lhs lst into one uri")
                        .dom(LST_TID, "the lst to merge")
                        .rng(URI_TID, "the merged uri")
                        .argLst(URI_TYPE, "the uri placed between each merge")
                        .body((lhs, inst) -> uri(lhs.elements().map(e -> e.uriValue().toString()).collect(Collectors.joining(inst.arg(0).uriValue().toString()))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "merge the slots of the lhs lst into one str")
                        .dom(LST_TID, "the lst to merge")
                        .rng(STR_TID, "the merged str")
                        .argLst(STR_TYPE, "the str placed between each merge")
                        .body((lhs, inst) -> str(lhs.elements().map(Obj::strValue).collect(Collectors.joining(inst.arg(0).strValue()))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HAS_INST_TID, "check whether any slot of the lhs lst tests true against an argument")
                        .dom(LST_TID, "the lst to check")
                        .rng(LST_TID.maybe(), "the lhs lst when a slot test holds")
                        // no per-argument docs: the docs are positional, so documenting the second of two
                        // ALL.maybe() slots would leave the first and third positions blank prose — the
                        // three slots are named by the description instead
                        .argLst(T(ALL), T(ALL).maybe(), T(ALL).maybe())
                        .body((lhs, inst) -> lhs.<Lst>as().elements().anyMatch(r -> r.test(inst.arg(0)) || r.test(inst.arg(1)) || r.test(inst.arg(2))) ? lhs : noobj())
                        .law(Law.pure, Law.idempotent)
                        .converse(HAS_INST_TID.dom(LST_TID).rng(LST_TID.maybe()))
                        .create(),
                InstBuilder.build()
                        .tid(WITHIN_INST_TID, "apply the argument inst within each slot of the lhs lst")
                        .dom(LST_TID, "the lst to work within")
                        .rng(LST_TID, "the lst of results")
                        .argLst(T(ALL_STAR), "the inst applied within the slots")
                        .body((lhs, inst) -> lst(inst.arg(0).apply(objs(lhs.elements().flatMap(Obj::elements))).stream().toList()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SUM_INST_TID, "add a lst stream into a single lst in the word ring")
                        .dom(LST_TID.maybeSome(), "zero or more lsts")
                        .rng(LST_TID, "a single plus reduced lst, the zero [noobj] when its words cancel or the stream is empty")
                        .argLst()
                        .seed(lst(noobj()))
                        // the stream summed at once, its words expanded once (Lst.Helper.sum), as a uri stream is
                        .body((lhs, inst) -> Lst.Helper.sum(lhs.stream().map(Obj::asLst)))
                        .law(Law.monoidic, Law.commutative, Law.pure)
                        .create(),
                // a lst is a polynomial of words (Marko, 2026-12-23: "split should take the polynomial lst and create a new
                // lst for each monomial within"), as uri, rel and rec are of theirs: split expands it into its monomials,
                // a lst of one word each, counted by that word's coefficient, so a count is one for every rendering, and
                // sum collects them back, the polynomial's factor, as >- spills a lst's slots: [1,{{2}2,7},3]-< is
                // {{2}[1,2,3],[1,7,3]}, and its sum is the lst again. a lst with no word expands into nothing
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "expand the lhs lst into its monomials, a lst of one word each")
                        .dom(LST_TID, "a lst, a sum of words")
                        .rng(LST_TID.maybeSome(), "its monomials, each counted by its word's coefficient")
                        .argLst()
                        .body((lhs, _) -> objs(Lst.Helper.words(lhs.lstValue(), lhs.tid().p()).entrySet().stream()
                                .filter(word -> !word.getValue().isZero())
                                .map(word -> lst(new ArrayList<>(word.getKey())).p(word.getValue()))))
                        .law(Law.pure)
                        .create(),
                // the product of a lst stream is their concatenation, as a uri stream's is its extension, so it
                // declares
                // no commutative law. a stream bulks equal lsts, so it holds them in the order it first meets each, a
                // bulked lst counting as many copies as its point, as {2,{2}3}.prod() is 2*3*3: {[1],[2],[1]}.prod() is
                // [1,1,2]. a point there is a count, never a span, so one that counts no copy is refused, and the
                // copies one
                // counts are the lst's power, bounded as a span's are (Typer.UNFOLD_LST): {101}[a].prod() is refused as
                // [a]{101} is, while {{50}[a],{51}[b]}.prod() answers, as [a]{50} * [b]{51} does
                InstBuilder.build()
                        .tid(PROD_INST_TID, "concatenate a lst stream into a single lst: the word ring's product")
                        .dom(LST_TID.maybeSome(), "zero or more lsts")
                        .rng(LST_TID, "a single mult reduced lst")
                        .argLst()
                        .seed(lst())
                        .body((lhs, inst) -> lhs.stream().map(Obj::asLst).reduce(lst(), (a, b) -> {
                            final Long count =
                                    b.tid().p().isExact() ? b.tid().p().min() : null;
                            if (null == count || count < 1L)
                                throw MTronException.of(
                                        "the product of a lst stream counts %s copies of %s: a point in a stream counts copies, never a span",
                                        b.tid().p(), b.p(cInt.ONE()));
                            return a.mult(Lst.Helper.power(
                                    b.p(cInt.ONE()).asLst(), b.tid().p()));
                        }))
                        .law(Law.monoidic, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZIP_INST_TID, "interleave lst argument with lhs lst")
                        .dom(LST_TID, "elements are lhs of zip")
                        .rng(LST_TID, "lst of zip pairs")
                        .argLst(T(A.some()), "elements are the rhs of zip")
                        .body((lhs, inst) -> {
                            final List<Obj> zipList = new ArrayList<>();
                            final List<Obj> lhsList = lhs.lstValue();
                            final List<Obj> argList = inst.arg(0).lstValue();
                            final int lhsMaxIndex = lhsList.size();
                            final int argMaxIndex = argList.size();
                            final int index = Math.min(lhsMaxIndex, argMaxIndex);
                            for (int i = 0; i < index; i++) {
                                zipList.add(lst(
                                        lhsList.get(i).c(c -> c.mult(lhs.c())),
                                        argList.get(i).c(c -> c.mult(inst.args().c()))));
                            }
                            return lst(zipList);
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "select the slots of the lhs lst at the argument keys")
                        .dom(LST_TID, "the lst to select from")
                        .rng(B.maybeSome(), "the selected slots")
                        .argLst(T(A.some()), "the keys to select")
                        .body((lhs, inst) -> objs(inst.arg(0).stream().map(s -> lhs.asLst().at(s))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "select the slots of the lhs lst through the argument lst of rules")
                        .dom(LST_TID, "the lst to select from")
                        .rng(LST_TID.maybe(), "the selected slots")
                        .argLst(LST_TYPE, "the lst of selection rules")
                        .body((lhs, inst) -> Poly.Helper.selectLstLstRecursion(lhs.asLst(), inst.arg(0).asLst(), false))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "select the slots of the lhs lst through the argument rec of rules")
                        .dom(LST_TID, "the lst to select from")
                        .rng(LST_TID, "the selected slots")
                        .argLst(REC_TYPE, "the rec of selection rules")
                        .body((lhs, inst) -> Poly.Helper.selectLstRecRecursion(lhs.asLst(), inst.arg(0).asRec(), false))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(REMOVE_INST_TID, "remove the slot at the argument index from the lhs lst")
                        .dom(LST_TID, "the lst to remove from")
                        .rng(A.maybeSome(), "the removed slot")
                        .argLst(INT_TYPE, "the index of the slot to remove")
                        .body((lhs, inst) -> {
                            final long index = inst.arg(0).intValue();
                            return index >= 0L && index < lhs.lstValue().size()
                                    ? lhs.lstValue().get((int) index)
                                    : noobj();
                        })
                        .law(Law.pure)
                        .create(),
                // the span at run time (Marko, 2026-11-25): pow(n) is the power a literal's [l]{n} realizes, so pow(-1)
                // is
                // the converse of a computed lst, which reverse() was
                InstBuilder.build()
                        .tid(POW_INST_TID, "concatenate the lhs lst onto itself the argument number of times, its converse for a negative number (the span [l]{n})")
                        .dom(LST_TID, "the base lst")
                        .rng(LST_TID, "the lst's power")
                        .argLst(T(INT_TID), "the power: zero is [,], and a negative number repeats the converse, the slots reversed")
                        .body((lhs, inst) -> Lst.Helper.power(lhs.asLst(), cInt.of(inst.arg(0).intValue())))
                        .law(Law.pure)
                        .create(),
                // the path a lst of atoms writes, the word ring's embedding in the uri ring ([a,b,c].as(uri) is a/b/c):
                // the uri sum of its words, each word the product of its letters with its coefficient for the point, so
                // the sum a lst factors is the sum a uri factors, [a,{b,d},c] denoting <a/{b,d}/c>, a location or a hop
                // letter roots or routes the path, an open authority is a slot its next name names ([http://,a.com,b]
                // denoting http://a.com/b), a mono letter holds its text as a segment (233 is 233), and an lst letter
                // the word it is ([a,[b,c],d] denoting a/b/c/d). the inverse of as?lst<=uri (Lst.Helper.asUri,
                // Uri.Helper.asLst)
                InstBuilder.build()
                        .tid(AS_INST_TID, "write the lhs lst as a uri: the uri sum of its words, each word the product of its letters")
                        .dom(LST_TID, "the lst to write")
                        .rng(URI_TID, "the uri sum of the lst's words")
                        .argLst(T(URI_TID), "the uri type")
                        .body((lhs, inst) -> Lst.Helper.asUri(lhs.asLst()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs lst as the argument lst type, its generics bound by the lhs")
                        .dom(LST_TID, "the lst to read")
                        .rng(LST_TID, "the lhs lst as the argument's lst type")
                        .argLst(LST_TYPE, "the lst type the lhs is read as")
                        .body((lhs, inst) -> lhs.tid(Lst.Helper.boundOrDeclared(lhs.asLst(), inst.arg(0).vidOrTid())).c(c -> c.mult(lhs.c())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "read the lhs lst as code: each instruction it holds a step, and any other obj a map to it")
                        .dom(LST_TID, "the lst to read")
                        .rng(CODE_TID, "the code the lst's slots make")
                        .argLst(T(CODE_TID), "the code type")
                        .body((lhs, inst) -> MCode.code(lhs.asLst().jvm().stream().flatMap(o -> o.isCall() ? o.asCall().insts().stream() : map_(o).tryToInst().insts().stream()).toList()).c(c -> c.mult(lhs.c())))
                        .law(Law.pure)
                        .create(),
                // lst<->rec is not preserving in either direction -- a pair maps to a rel and a lst of rels maps to
                // a rec, but the round trip reorders and re-keys what it carries -- so neither direction declares
                // an inverse.
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs lst into the rel the argument rel type constructs")
                        .dom(LST_TID, "the lst to convert")
                        .rng(REL_TID, "the lhs lst as the argument's rel type")
                        .argLst(REL_TYPE, "the rel type whose constructor is applied to the lhs")
                        .body((lhs, inst) -> rel(Tuple.Pair.with(lhs.asLst().at(0), lhs.asLst().at(1)), inst.arg(0).vid(), null))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs lst into the rec the argument rec type constructs")
                        .dom(LST_TID, "the lst to convert")
                        .rng(REC_TID, "the lhs lst as the argument's rec type")
                        .argLst(REC_TYPE, "the rec type whose constructor is applied to the lhs")
                        .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> Poly.Helper.transformLstToRec(lhs.asLst(), inst.arg(0).vidOrTid(), null)))
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code rec::T}'s operations: the record's merge, its entries, the reads, and the folds.
     */
    public static Set<Inst> rec_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(VERIFY_INST_TID, "verify a selected theory instance over a carrier and its samples")
                        .dom(THEORY_TID, "the theory instance supplying the rule roles")
                        .rng(BOOL_TID, "true when every stored rule holds for the samples")
                        .args(rec(uri("carrier"), LST_TYPE, uri("sample"), LST_TYPE))
                        .body((lhs, inst) -> {
                            final Rec args = inst.args().asRec();
                            final List<Obj> carriers = args.atDirect(uri("carrier")).lstValue();
                            final List<Obj> samples = args.atDirect(uri("sample")).lstValue();
                            if (!carriers.stream().allMatch(Obj::isType) || !samples.stream().allMatch(Obj::isLst))
                                return fail("verify requires carrier types and lists of samples");
                            return bool(AlgebraTool.verify(lhs.asRec(), carriers.stream().map(Obj::asType).toList(),
                                                           samples.stream().map(pool -> pool.lstValue().stream()
                                                                   .map(sample -> sample.isCall() ? sample.apply(lhs) : sample)
                                                                   .toList()).toList()));
                        })
                        .example("*int?decq.>>theory/mul_monoid.verify(carrier=>[int::T],sample=>[[2,3]])", "true", null)
                        .create(),
                InstBuilder.build().tid(MAPP_INST_TID, "apply arg to the relations of a rec")
                        .dom(REC_TID, "the lhs rec containing relations to map")
                        .rng(REC_TID, "the lhs rec with mapped relations")
                        .argLst(ALL_TYPE, "a rel to obj mapping")
                        .body((lhs, inst) -> lhs.asRec().elements().map(inst.arg(0)).map(Obj::asRel).collect(new CommonUtil.RecCollector(lhs.tid(), lhs.vid())))
                        .law(Law.pure)
                        .form(Inst.Form.mapper)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "consume matching prefixes of the paths in a rec")
                        .dom(REC_TID, "a rec")
                        .rng(REC_TID, "the sum of the residual paths")
                        .argLst(T(REC_TID.any()), "the sum of path prefixes")
                        .body((lhs, inst) -> Rec.Helper.derivative(lhs.asRec(), inst.arg(0)))
                        .desc("compare stored vertices without running them. The last vertex of the prefix starts the residual path. "
                              + "A complete match contributes [_=>_], a miss contributes [=>] and the point coefficients multiply.")
                        .example("[a=>[b=>{c,d}]].deriv([a=>b])", "[b=>{c,d}]", null)
                        .law(Law.pure, Law.left_distributive, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(DERIV_INST_TID, "consume a list of rec prefixes from left to right")
                        .dom(REC_TID, "a rec")
                        .rng(REC_TID, "the sum of the residual paths")
                        .argLst(T(REC_PREFIX_STEPS_TID), "the ordered path prefixes")
                        .body((lhs, inst) -> Rec.Helper.derivative(lhs.asRec(), inst.arg(0)))
                        .desc("the empty list leaves the rec unchanged. Concatenating lists composes their actions, "
                              + "\\(D_{S\\cdot T}(R)=D_T(D_S(R))\\).")
                        .example("[a=>[b=>[c=>d]]].deriv([[a=>b],[b=>c]])", "[c=>d]", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(ROT_INST_TID, "rotate the vertices of each path in the lhs rec")
                        .dom(REC_TID, "a rec")
                        .rng(REC_TID, "the sum of the rotated paths")
                        .argLst(INT_TYPE, "positions forward, backward when negative")
                        .body((lhs, inst) -> Rec.Helper.rot(lhs.asRec(), shift(inst.arg(0))))
                        .desc("rotate each path forward by \\(k\\) positions, wrapping the last vertex to the front. "
                              + "Each path turns by its own length and retains its point coefficient. Stored instructions move without running. "
                              + "A rec or rel key cannot turn into the last vertex, where it would extend the path. "
                              + "Where converse is defined, \\(\\mathrm{conv}(\\mathrm{rot}_k(R))=\\mathrm{rot}_{-k}(\\mathrm{conv}(R))\\). "
                              + "For paths of two vertices, \\(\\mathrm{conv}(R)=\\mathrm{rot}_1(R)\\).")
                        .example("[a=>[b=>c]].rot(1)", "[c=>[a=>b]]", null)
                        .law(Law.pure, Law.action, Law.unit, Law.absorbing, Law.right_distributive)
                        .create(),
                InstBuilder.build()
                        .tid(SHUFFLE_INST_TID, "interleave the vertices of each pair of paths in two recs")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the sum of all interleavings")
                        .argLst(T(REC_TID.any()), "the rhs rec")
                        .body((lhs, inst) -> Rec.Helper.shuffle(lhs.asRec(), inst.arg(0)))
                        .desc("each interleaving preserves the order of both paths. Only the point coefficients multiply. "
                              + "Equal paths add, [=>] absorbs and [_=>_] is the empty word. Stored instructions never run.")
                        .example("[a=>a].shuffle([a=>a])", "[a=>[a=>[a=>{6}a]]]", null)
                        .law(Law.monoidic, Law.commutative, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(CONV_INST_TID, "the converse of the lhs rec: each traversal reversed, its multiplicity kept, the rec's span -1 for a rec a read returns")
                        .dom(REC_TID, "a rec")
                        .rng(REC_TID, "the converse, [a=>{b,c}] to [b=>a,c=>a]")
                        .argLst()
                        .body((lhs, _) -> Rec.Helper.conv(lhs.asRec()))
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(CYCLE_INST_TID, "how often each traversal of the lhs rec comes back to its key, summed over the traversals: [a=>b=>a] has one, [a=>b,b=>a] none")
                        .dom(REC_TID, "a rec")
                        .rng(INT_TID, "the count, each traversal weighted by its multiplicity")
                        .argLst()
                        .body((lhs, _) -> jnt(lhs.asRec().cycles()))
                        .law(Law.pure)
                        .create(),
                /*  InstBuilder.build().tid(MAP_INST_TID, "apply arg to every rel of lhs lst. \\(\\mathsf{map} : \\big((k \\mapsto v) \\to (k' \\mapsto v')\\big) \\to \\mathrm{rec}(K,V) \\to \\mathrm{rec}(K',V')\\)")
                .dom(REC_TID, "the lhs rec containing rel fields to map")
                .rng(REC_TID, "the lhs rec with mapped rel fields")
                .argLst(ALL_TYPE, "a rel field mapping to rel")
                .body((lhs, inst) -> lhs.jvm(lhs.asRec().elements().map(e -> inst.arg(0).apply(e).asRel()).collect(CommonUtil.MapCollector.single())))
                .law(Law.pure)
                .form(Inst.Form.mapper)
                .create(),*/
                /* InstBuilder.build().tid(AS_INST_TID, "convert the lhs rec type to a reified rec")
                .dom(REC_TID, "the rec type to convert")
                .rng(REC_TID, "the rec type deconstructed to its component parts")
                .argLst(REC_TYPE, "the rec type")
                .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> lhs.as(inst.arg(0).asType())))
                .law(Law.pure)
                .create(),*/
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert an int into the rec the argument rec type constructs")
                        .dom(INT_TID, "the int to convert")
                        .rng(REC_TID, "the lhs int as the argument's rec type")
                        .argLst(REC_TYPE, "the rec type whose constructor is applied to the lhs")
                        // a rec type with no constructor makes no rec of the value, as str's (2026-12-26); one with a
                        // constructor builds once, type checked as any cast is (Obj.Helper.construct)
                        .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> inst.arg(0).asType().hasConstructor()
                                ? Obj.Helper.construct(lhs, inst.arg(0).asType(), inst.arg(0).vidOrTid().big(), true)
                                : fail("an int value has no rec mapping")))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert a str into the rec the argument rec type constructs, and a str type into its reified rec")
                        .dom(STR_TID, "the str to convert")
                        .rng(REC_TID, "the lhs str as the argument's rec type")
                        .argLst(REC_TYPE, "the rec type whose constructor is applied to the lhs")
                        // a rec type with no constructor makes no rec of the value (one of a signature: the reified-type-or-fail
                        // body that shared it is folded in, 2026-12-26)
                        .body((lhs, inst) -> Rec.Helper.typeToRec(lhs, () -> inst.arg(0).asType().hasConstructor()
                                ? Obj.Helper.construct(lhs, inst.arg(0).asType(), inst.arg(0).vidOrTid().big(), true)
                                : fail("a str value has no rec mapping")))
                        .law(Law.pure)
                        .create(),

                // rec<->lst is not preserving in either direction (the round trip re-keys and reorders), and
                // rec->uri is lossy too (only the component entries a uri can hold survive; any other rec does not
                // read back). both declare no inverse. uri->rec, the sound side of the uri pair,
                // declares its claim beside its body in Uri.UriType (it calls Uri.Helper.parseQ, package-private
                // there).
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs rec into the lst the argument lst type constructs")
                        .dom(REC_TID, "the rec to convert")
                        .rng(LST_TID, "the lhs rec as the argument's lst type")
                        .argLst(LST_TYPE, "the lst type whose constructor is applied to the lhs")
                        .body((lhs, inst) -> Poly.Helper.transformRecToLst(lhs.asRec(), inst.arg(0).vidOrTid(), null))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs rec into the uri its component entries describe")
                        .dom(REC_TID, "the rec to convert")
                        .rng(URI_TID, "the lhs rec as a uri")
                        .argLst(URI_TYPE, "the uri type that receives the value")
                        .body((lhs, inst) -> {
                            final Rec lhsRec = lhs.asRec();
                            fURI furi = fURI.Singleton.empty();
                            if (lhsRec.has(SCHEME))
                                furi = furi.scheme(
                                        lhsRec.at(SCHEME).asUri().uriValue().toString());
                            if (lhsRec.has(f(SUB)))
                                return uri(lhsRec.at(SUB).uriValue().subdomain());
                            if (lhsRec.has(HOST))
                                furi = furi.host(
                                        lhsRec.at(HOST).asUri().uriValue().toString());
                            if (lhsRec.has(PORT))
                                furi = furi.port(
                                        lhsRec.at(PORT).asInt().intValue().intValue());
                            if (lhsRec.has(PATH))
                                furi = furi.path(lhsRec.at(PATH)
                                                         .asLst()
                                                         .elements()
                                                         .map(Obj::uriValue)
                                                         .map(fURI::toString)
                                                         .collect(Collectors.joining("/")));
                            if (lhsRec.has(COEFF))
                                furi = furi.c(cInt.of(cInt.of(
                                                lhsRec.at("c/min").asInt().intValue(),
                                                lhsRec.at("c/max").asInt().intValue())
                                                              .toString()));
                            if (lhsRec.has(QPROC))
                                furi = furi.q(lhsRec.at(QPROC)
                                                      .asRec()
                                                      .elements()
                                                      .map(e -> Tuple.Pair.with(
                                                              e.first().toCleanString(),
                                                              Uri.Helper.writeQ(e.second())))
                                                      .collect(Collectors.toMap(Tuple.Pair::get0, Tuple.Pair::get1)));
                            return uri(furi, inst.arg(0).vidOrTid(), null);
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ZERO_INST_TID, "the zero of the rec ring, the empty rec: no traversal to join")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the empty rec")
                        .argLst()
                        .body((lhs, inst) -> lhs.asRec().zero())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(ONE_INST_TID, "the unity of the rec ring, [_=>_]: the identity arrow, the traversal of length zero at every object")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the rec of the identity arrow")
                        .argLst()
                        .body((lhs, inst) -> lhs.asRec().one())
                        .law(Law.unit, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(REVERSE_INST_TID, "reverse the order of the lhs rec's entries")
                        .dom(REC_TID, "the rec to reverse")
                        .rng(REC_TID, "the rec with its entries reversed")
                        .argLst()
                        .body((lhs, inst) -> new ArrayList<Rel>(lhs.asRec().elements().toList()).reversed().stream().collect(new CommonUtil.RecCollector(lhs.tid(), lhs.vid())))
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(HAS_INST_TID, "check whether the lhs rec holds the argument key, applying the argument code to its value")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID.maybe(), "the lhs rec when the key is held and the check passes, otherwise noobj")
                        .argLst(ALL_TYPE, ALL_TYPE)
                        .body((lhs, inst) -> {
                            final Obj result = inst.arg(1).apply(lhs.asRec().at(inst.arg(0)));
                            return result.isFail() ? result : (result.booleanCheck() ? lhs : noobj());
                        })
                        .law(Law.pure, Law.idempotent)
                        .converse(HAS_INST_TID.dom(REC_TID).rng(REC_TID.maybe()).args(ALL, ALL))
                        .create(),
                InstBuilder.build()
                        .tid(HAS_INST_TID, "check whether the lhs rec holds the argument key or key-value rel")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID.maybe(), "the lhs rec when the key or rel is held, otherwise noobj")
                        .argLst(ALL_TYPE, "the key or key-value rel to look for")
                        .body((lhs, inst) -> inst.arg(0).isRel() ? (lhs.<Rec>as().elements().anyMatch(r -> r.test(inst.arg(0))) ? lhs : noobj()) : (lhs.<Rec>as().elements().map(Rel::first).anyMatch(r -> r.test(inst.arg(0))) ? lhs : noobj()))
                        .law(Law.pure, Law.idempotent)
                        .converse(HAS_INST_TID.dom(REC_TID).rng(REC_TID.maybe()).args(ALL))
                        .create(),
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "split the lhs through the argument rec's key and value code")
                        .dom(A, "any obj")
                        .rng(REC_TID, "the rec the split builds")
                        .argLst(REC_TYPE, "the rec whose key and value code is applied to the lhs")
                        .body((lhs, inst) -> inst.arg(0).asRec().elements().map(e -> rel(e.first().apply(lhs), e.second().apply(lhs))).collect(new CommonUtil.RecCollector(inst.arg(0).tid(), inst.arg(0).vid())))
                        .law(Law.pure)
                        .create(),
                // a rec is a polynomial of arrows (Marko, 2026-12-17: "single_polynomial -< a 'sum' of monomials >-
                // single_polynomial", and "we don't want to jump carrier sets"): split expands a rec into its monomials,
                // a rec of one arrow each, an arrow per member of a key and member of its value, and merge collects recs
                // back into one, each key's values gathered, so [a=>{1,2},b=>3]-< is {[a=>1],[a=>2],[b=>3]} and -<>- is
                // the rec again. a monomial is the merge of its one arrow, so collecting them is that merge too
                InstBuilder.build()
                        .tid(SPLIT_INST_TID, "expand the lhs rec into its monomials, a rec of one arrow each")
                        .dom(REC_TID, "a rec, a sum of arrows")
                        .rng(REC_TID.maybeSome(), "its monomials, counted by its members' counts")
                        .argLst()
                        .body((lhs, _) -> objs(lhs.asRec().elements().flatMap(Rel.Helper::arrows).map(arrow -> Rel.Helper.merge(arrow, rec()))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MERGE_INST_TID, "collect a stream of recs into one rec, each key's values gathered")
                        .dom(REC_TID.maybeSome(), "the recs to collect")
                        .rng(REC_TID, "the one rec they sum to")
                        .argLst()
                        .body((lhs, _) -> Rel.Helper.merge(objs(lhs.stream().flatMap(member -> member.asRec().elements()).map(Obj::as)), rec()))
                        .law(Law.pure, Law.monoidic, Law.commutative)
                        .create(),
                // a rec of one entry as its rel (Marko, 2026-12-18), the inverse of a rel's as(rec::T), and explicit only:
                // mtron converts no type implicitly. in practice it is never needed, as a rec's fields are worked one at
                // a time by its own expand (split), each a rec of one arrow read as a rel is read. a rec of several
                // entries is several rels, and the empty rec none, which one cast to a rel cannot answer
                InstBuilder.build()
                        .tid(AS_INST_TID, "the lhs rec of one entry as the rel its key domains and its value ranges")
                        .dom(REC_TID, "the rec of one entry")
                        .rng(REL_TID, "the rel key=>value")
                        .argLst(T(REL_TID), "the rel type that receives the entry")
                        .body((lhs, _) -> {
                            final List<Rel> entries = lhs.asRec().<Rel>elements().toList();
                            if (1 != entries.size())
                                throw MTronException.of("%s holds %s entries, not the one rel a cast answers: expand it (split) and convert each", lhs, entries.size());
                            return rel(entries.getFirst().jvm().get0(), entries.getFirst().jvm().get1());
                        })
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(DOM_INST_TID, "the keys of the lhs rec, each as many as the values it heads")
                        .dom(REC_TID, "the lhs rec")
                        .rng(A.maybeSome(), "the keys of the rec")
                        .argLst()
                        .body((lhs, inst) -> Rec.Helper.keys(lhs.asRec()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(RNG_INST_TID, "the values of the lhs rec")
                        .dom(REC_TID, "the lhs rec")
                        .rng(A.maybeSome(), "the values of the rec")
                        .argLst()
                        .body((lhs, inst) -> objs(lhs.asRec().elements().map(Rel::second)))
                        .law(Law.pure)
                        .create(),
                // a rec is one rec, its coefficient its monomials' (Marko, 2026-12-18: "it can be expanded or factored,
                // but its one rec"): the sum takes one rec at a time, never the stream whole, which would barrier it,
                // and takes it whole, its coefficient with it, as {c}[x=>y,w=>z] is [x=>{c}y,w=>{c}z]
                // (Rec.Helper.sum): {2}[a=>b] + [c=>d] is [a=>{2}b,c=>d], the argument added once, where copies of the
                // merge counted it twice, and [a=>b] + [a=>b] is {2}[a=>b]. a mapper over a dom of any count
                // (InstBuilder.takesEachWhole), so the processor hands it each rec with its count
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "deep merge the argument rec into the lhs rec, the lhs's coefficient on its monomials")
                        .dom(REC_TID.any(), "the lhs rec, of any coefficient")
                        .rng(REC_TID, "the deep merge of the two recs")
                        .argLst(T(REC_TID.maybeMaybe()), "the rec to merge into the lhs")
                        .body((lhs, inst) -> Rec.Helper.sum(lhs, inst.arg(0)))
                        .law(Law.monoidic, Law.commutative, Law.pure)
                        .form(Inst.Form.mapper)
                        .create(),
                InstBuilder.build()
                        .tid(MINUS_INST_TID, "deep merge the inverted argument rec into the lhs rec, the lhs's coefficient on its monomials")
                        .dom(REC_TID.any(), "the lhs rec, of any coefficient")
                        .rng(REC_TID, "the deep merge of the two opposing sign recs")
                        .argLst(REC_TYPE, "the rec whose matching entries are inverted and merged")
                        .body((lhs, inst) -> Rec.Helper.sum(lhs, objs(inst.arg(0).stream().<Obj>map(arg -> arg.asRec().neg()))))
                        .law(Law.pure)
                        .form(Inst.Form.mapper)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "a negation function \\(f(x) \\mapsto -x\\): the additive inverse of the lhs rec, -1 on each value")
                        .dom(REC_TID, "a rec")
                        .rng(REC_TID, "the additive inverse")
                        .argLst()
                        .body((lhs, _) -> lhs.asRec().neg())
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MULT_INST_TID, "join the lhs rec's traversals to the argument rec's arrows, keeping the middle: [a=>b]·[b=>c] is [a=>(b=>c)]")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the traversals the join builds")
                        .argLst(T(REC_TID.some()), "the rec whose arrows extend the lhs rec's traversals where they end, or the blocks whose sum it is")
                        // a bag of blocks is their sum (Marko, 2026-11-28): a matrix sharded by rows reads as the bag
                        // of
                        // its row blocks (*//{0,1}/data/g), and the join distributes over their merge, A·{B0,B1} =
                        // A·(B0 + B1)
                        .body((lhs, inst) -> lhs.asRec().mult(inst.arg(0).stream().map(Obj::asRec).reduce(Rec::plus).orElse(rec0())))
                        .law(Law.monoidic, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(MEET_INST_TID, "the meet of the lhs rec and the argument rec: the traversals both hold, each at the lesser of its two point coefficients")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the traversals common to both recs")
                        .argLst(T(REC_TID.some()), "the rec to meet the lhs, or the blocks whose sum it is")
                        .body((lhs, inst) -> Rec.Helper.bound(lhs.asRec(), inst.arg(0).stream().map(Obj::asRec).reduce(Rec::plus).orElse(rec0()), true))
                        .example("[a=>{{2}b,c}].meet([a=>{b,d}])", "[a=>b]", null)
                        .example("[a=>1].meet([a=>5])", "[=>]", "no traversal in common")
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(JOIN_INST_TID, "the join of the lhs rec and the argument rec: the traversals either holds, each at the greater of its two point coefficients")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the traversals of either rec")
                        .argLst(T(REC_TID.some()), "the rec to join the lhs, or the blocks whose sum it is")
                        .body((lhs, inst) -> Rec.Helper.bound(lhs.asRec(), inst.arg(0).stream().map(Obj::asRec).reduce(Rec::plus).orElse(rec0()), false))
                        .example("[a=>{{2}b,c}].join([a=>{b,d}])", "[a=>{{2}b,c,d}]", null)
                        .example("[a=>1].join([a=>1])", "[a=>1]", "idempotent, where plus gives [a=>{2}1]")
                        .law(Law.commutative, Law.monoidic, Law.idempotent, Law.unit, Law.pure)
                        .create(),
                // the Hadamard product (Marko, 2026-12-24), sugar =o=, rel's over a rec's entries: each entry of the lhs
                // meets each entry of the argument as two arrows do (Rec.Helper.hmult), the products summed into one rec
                // written into the lhs, whose type passes through. rec declares it beside its ring, as hadamard_ring and
                // hadamard_commutative_monoid (mTypes). Its argument is no eager arg, as lst's is not
                InstBuilder.build()
                        .tid(HMULT_INST_TID, "multiply the lhs rec by the argument rec entry by entry: the Hadamard product of their entries")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the products with the argument's entries, summed into one rec written into the lhs rec, [=>] when no entry survives")
                        .argLst(T(REC_TID.any()), "the rec to multiply by, counted by its point, or the recs whose sum it is")
                        .blocking()
                        .body((lhs, inst) -> Rec.Helper.hmult(lhs.asRec(), inst.arg(0).isCall() ? inst.arg(0).apply(lhs) : inst.arg(0)))
                        .desc("the Hadamard product \\(f(x, y) \\mapsto x \\odot y\\): each entry of the lhs rec meets each entry of the argument as two arrows do, key with key and value with value, a nested rec meeting a nested rec entry by entry, a rel a rel end by end, a lst a lst by lst's product, and a stream meeting the other member by member. The keep _ hands the other on, two values meet when they are equal, two uris with a wildcard between them where either tests the other, keeping the one the other generalizes, and code or a type meets a value for which it returns something, keeping the value, where a fail it returns comes back. The products sum into one rec, written into the lhs rec, whose type and vid pass through; the points multiply, an entry with a side that meets nothing is none, a path key is one key, [=>] is the zero and [_=>_] the one. Two different instructions or types at one key, and a run of keys, are refused as products not taken yet")
                        .example("[a=>1,b=>2] =o= [a=>_]", "[a=>1]", "a key meets a key and a value a value")
                        .example("[a=>[b=>1,c=>2]] =o= [a=>[b=>_]]", "[a=>[b=>1]]", "a nested rec meets entry by entry")
                        .example("[a=>{2}1] =o= [a=>{3}1]", "[a=>{6}1]", "the points multiply")
                        .example("[a=>1] =o= [a=>2]", "[=>]", "two different entries multiply to the zero")
                        .law(Law.monoidic, Law.commutative, Law.absorbing, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "read the value at each argument key from the lhs rec")
                        .dom(REC_TID, "the lhs rec")
                        .rng(B.maybeSome(), "the value at each key")
                        .argLst(T(A.some()), "the keys to read")
                        .body((lhs, inst) -> objs(inst.arg(0).stream().map(s -> lhs.asRec().at(s))))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SELECT_INST_TID, "select the lhs rec's entries matched by the argument rec's pattern")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID.maybe(), "the selected entries as a rec")
                        .argLst(REC_TYPE, "the pattern rec that selects the lhs's entries")
                        .body((lhs, inst) -> Poly.Helper.selectPolyRecursion(lhs.asRec(), inst.arg(0).asRec(), false))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(WITHIN_INST_TID, "apply the argument code to each entry of the lhs rec")
                        .dom(REC_TID, "the lhs rec")
                        .rng(REC_TID, "the rec of transformed entries")
                        .argLst(T(ALL_STAR), "the code applied to each entry")
                        .body((lhs, inst) -> rec(lhs.elements().map(r -> inst.arg(0).apply(r).<Rel>as())))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(SUM_INST_TID, "deep merge the lhs rec stream into one rec")
                        .dom(REC_TID.maybeSome(), "zero or more recs")
                        .rng(REC_TID, "the deep merge of the stream, the zero [=>] when it is empty")
                        .argLst()
                        .seed(rec())
                        .body((lhs, inst) -> lhs.stream().map(Obj::asRec).reduce(rec(), Rec::plus))
                        .law(Law.monoidic, Law.commutative, Law.semi_right_distributive, Law.pure)
                        .create(),
                // >| on a rec (Marko, 2026-12-14): every key applied to its corresponding value. pure, as the rel's
                InstBuilder.build()
                        .tid(CASCADE_INST_TID, "applies every key to its corresponding value")
                        .dom(REC_TID, "the rec")
                        .rng(ALL.maybeSome(), "each key applied to its value")
                        .argLst()
                        .body((lhs, _) -> Rec.Helper.cascade(lhs.asRec()))
                        .example("[a=>[b=>c,d=>e]].>|", "[b=>c,d=>e]", null)
                        .example("[1=>[plus(1)=>neg(),mult(5)=>neg()]].>|", "[2=>neg(),5=>neg()]", null)
                        .example("[1=>plus(1),2=>mult(5)].>|", "{2,10}", null)
                        .law(Law.pure)
                        .create()));
    }

    public static Set<Inst> inst_insts() {
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert an inst into a rec by decomposing its components into keyed values of the rec")
                        .dom(INST_TID, "the inst to convert")
                        .rng(REC_TID, "the inst deconstructed into its args, body, and tid further deconstructed")
                        .argLst(REC_TYPE, "the rec type")
                        .body((lhs, _) -> {
                            Inst lhsInst = lhs.asInst();
                            return rec(
                                    uri(TID),
                                    Uri.Helper.uriToRec(uri(lhsInst.tid())),
                                    uri(ARGS),
                                    lhsInst.args(),
                                    uri(BODY),
                                    lhsInst.f().isLambda()
                                            ? uri(lhsInst.f().toString())
                                            : (Obj) lhsInst.f().func());
                        })
                        .law(Law.pure)
                        .form(Inst.Form.mapper)
                        .create(),
                InstBuilder.build()
                        .tid(ARGS_INST_TID, "the args the lhs inst carries")
                        .dom(M_ISA_INST_TID, "the inst to read")
                        .rng(LST_TID, "the carried args")
                        .argLst()
                        .body((lhs, inst) -> inst.args())
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert the lhs inst into the code that applies it")
                        .dom(INST_TID, "the inst to convert")
                        .rng(CODE_TID, "the lhs inst as a one-step code")
                        .argLst(CODE_TYPE, "the code type that receives the inst")
                        .body((lhs, _) -> code(List.of(lhs.asInst())))
                        .law(Law.pure)
                        .create(),
                // an inst updates its own args as a code updates a run (Call.Helper.update): plus(5) >>= [args=>[+10]]
                InstBuilder.build()
                        .tid(UPDATE_INST_TID, "update the lhs inst's args by the argument rec of rules")
                        .dom(INST_TID, "the inst to update")
                        .rng(INST_TID, "the inst with its args updated")
                        .argLst(REC_TYPE, "the rules, pattern => change")
                        .body((lhs, inst) -> code(Call.Helper.update(List.of(lhs.asInst()), inst.arg(0))).tryToInst())
                        .law(Law.pure)
                        .create(),
                // a rewrite switched off stays in the pool (Marko, 2026-11-10): inactive answers the rewrite's shadow
                // (Helper.shadowed), and a shadow is already off. written where the rewrite is, it switches the rewrite
                // off there; active answers the rewrite a shadow carries, and an active rewrite as it is
                InstBuilder.build()
                        .tid(INACTIVE_INST_TID, "switch the lhs rewrite off, answering its shadow")
                        .dom(INST_TID, "the rewrite to switch off")
                        .rng(INST_TID, "the shadow the rewrite is carried in")
                        .argLst()
                        .body((lhs, inst) -> {
                            final Inst rewrite = lhs.asInst();
                            // noobj is the zero inst, so a shadow is told by isObjInst
                            if (Inst.Helper.shadowed(rewrite).isObjInst()) return rewrite;
                            if (Machine.current().instset().rewrites().stream()
                                    .noneMatch(pooled -> pooled.tid().equals(rewrite.tid())))
                                throw MTronException.of("only a rewrite of the pool is switched off, not %s", rewrite);
                            // the shadow is the rewrite's own tid, exactly: instC signs a tid with the args it mints
                            // (MInst.ARGS_IN_TID), so the shadow's one rec read args=[rec], another identity than a
                            // rewrite that
                            // declares none (gremlin_pushdown, branch_collapse), and the access point filed it beside the
                            // rewrite, which
                            // kept firing. only a rewrite that carries one rec of rules (law_absorbing) agreed, by
                            // accident
                            return instC(rewrite.tid(), lst(rec(uri(INACTIVE), rewrite)), (code, shadow) -> code)
                                    .selfTID(rewrite.tid());
                        })
                        .create(),
                InstBuilder.build()
                        .tid(ACTIVE_INST_TID, "answer the rewrite the lhs shadow carries, or the lhs when it is not a shadow")
                        .dom(INST_TID, "the shadow to switch back on")
                        .rng(INST_TID, "the rewrite the shadow carries, or the lhs when it is not a shadow")
                        .argLst()
                        .body((lhs, inst) -> {
                            final Obj carried = Inst.Helper.shadowed(lhs.asInst());
                            return carried.isObjInst() ? carried : lhs;
                        })
                        .law(Law.pure)
                        .create()));
    }

    /**
     * {@code code::T}'s operations: composition, the branch, and the conversions, with the cast of a lone inst to the lst
     * of its steps beside the code's.
     */
    public static Set<Inst> code_insts() {
        // code moves onto a lst's axis by this cast (Marko, 2026-12-03): an instruction's span is laid along code, so
        // the cast lays its run out as the steps it compresses, {2}plus(1) as [plus(1),plus(1)] and {-2}plus(1) as two
        // converse steps, the point once on the first (a point floats along the run, {n}a{c} being c·aⁿ). a range is a
        // sum of runs, no one word, so it stays one slot. a lone inst is the code of its one step, so it casts as that
        // code, whose coefficient is one: its own point stays on its step and is not counted again on the lst
        final BiFunction<Obj, Inst, Obj> steps = (lhs, _) -> lst(lhs.asCode().codeValue().stream()
                                                                         .flatMap(step -> {
                                                                             final cInt span = step.tid().s();
                                                                             if (span.isOne() || !span.isExact() || null == span.min())
                                                                                 return Stream.<Obj>of(step);
                                                                             final Inst run = step.tid(step.tid().s(span.min() < 0L ? cInt.ANTIONE() : null))
                                                                                     .asInst();
                                                                             final Inst bare = run.tid(run.tid().p(null)).asInst();
                                                                             return Stream.<Obj>concat(Stream.of(run), Stream.generate(() -> (Obj) bare))
                                                                                     .limit(Typer.Helper.unfolds(Typer.UNFOLD_LST, Math.abs(span.min())));
                                                                         })
                                                                         .toList())
                .c(c -> c.mult(lhs.c()));
        return new LinkedHashSet<>(List.of(
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert a code into the lst of its insts, each exact span laid out as the steps of its run")
                        .dom(CODE_TID, "the code to convert")
                        .rng(LST_TID, "the code's insts as a lst")
                        .argLst(LST_TYPE, "the lst type that receives the insts")
                        .body(steps)
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert an inst into the lst of its steps, an exact span laid out as the steps of its run")
                        .dom(INST_TID, "the inst to convert")
                        .rng(LST_TID, "the inst's steps as a lst")
                        .argLst(LST_TYPE, "the lst type that receives the steps")
                        .body((lhs, inst) -> steps.apply(MCode.code(List.of(lhs.asInst())), inst))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(AS_INST_TID, "convert a code into the single inst that applies it")
                        .dom(CODE_TID, "the code to convert")
                        .rng(INST_TID, "the code as one inst")
                        .argLst(INST_TYPE, "the inst type that receives the code")
                        .body((lhs, _) -> lhs.asCode().codeValue().size() == 1 ? lhs.asCode().codeValue().getFirst() : instC(M_ISA_INST_TID.dom(lhs.asCode().insts().getFirst().dom().tid()).rng(lhs.asCode().insts().getLast().rng().tid()), lst(), lhs.asCode()).c(lhs.c()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(COMPOSE_INST_TID, "compose two codes in series, the lhs's insts then the argument's")
                        .dom(CODE_TID, "the code applied first")
                        .rng(CODE_TID, "the serial composition of the two codes")
                        .argLst(CODE_TYPE, "the code applied after the lhs")
                        .body((lhs, inst) -> {
                            final List<Inst> insts = new ArrayList<>();
                            insts.addAll(lhs.asCode().codeValue());
                            insts.addAll(inst.arg(0).asCode().codeValue());
                            return MCode.code(insts);
                        })
                        .law(Law.monoidic, Law.pure)
                        .create(),
                // str::T's update over instructions (Call.Helper.update): a rule's key is a code pattern, its value
                // what
                // each run the pattern matches becomes
                InstBuilder.build()
                        .tid(UPDATE_INST_TID, "change the runs of the lhs code that the rules' patterns match")
                        .dom(CODE_TID, "the code to update")
                        .rng(CODE_TID, "the code with each matched run changed")
                        .argLst(REC_TYPE, "the rules, pattern => change: a code pattern (inst names as uri patterns, args as the types they must be) => the code that replaces each run it matches, or a rec of rules applied inside the run")
                        .body((lhs, inst) -> lhs.jvm(Call.Helper.update(lhs.asCode().insts(), inst.arg(0))).asCall().tryToInst()) // TODO: this is going to bite us one day -- until then, let us live like
                        // kings.
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(END_INST_TID, "the terminal instruction yielding noobj")
                        .dom(CODE_TID, "the lhs code")
                        .rng(CODE_TID.zero())
                        .body((lhs, inst) -> {
                            final List<Inst> insts = new ArrayList<>(lhs.codeValue());
                            insts.add(end_().tryToInst().asInst());
                            return lhs.jvm(insts);
                        })
                        .law(Law.absorbing, Law.pure, Law.unit)
                        .create(),
                InstBuilder.build()
                        .tid(ID_INST_TID, "the identity instruction")
                        .dom(CODE_TID, "the lhs code")
                        .rng(CODE_TID)
                        .body((lhs, inst) -> {
                            final List<Inst> insts = new ArrayList<>(lhs.codeValue());
                            insts.add(id_().tryToInst().asInst());
                            return lhs.jvm(insts);
                        })
                        .law(Law.idempotent, Law.involution, Law.pure, Law.unit)
                        .create(),
                InstBuilder.build()
                        .tid(NEG_INST_TID, "the negation of code inverts its coefficient")
                        .dom(CODE_TID, "the lhs code")
                        .rng(CODE_TID.c(cInt.ANTIONE()), "the code, its coefficient negated: {-1}<={1}")
                        .body((lhs, _) -> lhs.c(cInt::neg))
                        .law(Law.involution, Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(PLUS_INST_TID, "branch two codes in parallel, the results as their coefficient sum")
                        .dom(CODE_TID, "the lhs code")
                        .rng(CODE_TID, "the branch of the two codes")
                        .argLst(CODE_TYPE, "the code branched alongside the lhs")
                        .body((lhs, inst) -> {
                            if (lhs.equals(inst.arg(0)))
                                return lhs.c(c -> c.plus(inst.arg(0).c()));
                            else {
                                // only a local branch flattens: a layout is a route table (BranchInst#isLayout), and
                                // splicing its members into another branch would drop its keys or its deal, so it
                                // joins whole, as one member, as any other code does
                                return branch_(Stream.of(lhs, inst.arg(0))
                                                       .flatMap(side -> 1
                                                               == side.asCode()
                                                               .insts()
                                                               .size()
                                                               && BRANCH_INST_TID.equals(side.asCode()
                                                                                                 .insts()
                                                                                                 .getFirst()
                                                                                                 .tid()
                                                                                                 .basePath())
                                                               && !BranchInst.isLayout(side.asCode()
                                                                                               .insts()
                                                                                               .getFirst())
                                                               ? side.asCode()
                                                               .insts()
                                                               .getFirst()
                                                               .args()
                                                               .<Obj>elements()
                                                               : Stream.of(side))
                                                       .toArray(Obj[]::new))
                                        .as();
                            }
                        })
                        .law(Law.commutative, Law.monoidic, Law.pure)
                        .create()));
    }

    public static Set<Inst> space_insts() {
        return Set.of(InstBuilder.build()
                .tid(AS_INST_TID, "convert a memspace into code that writes its stored objs at their addresses")
                .dom(MEM_SPACE_TID, "the memspace to read")
                .rng(CODE_TID, "one write per stored address, each followed by end()")
                .argLst(CODE_TYPE, "the code type that receives the writes")
                .body((lhs, _) -> {
                    final List<Inst> writes = new ArrayList<>();
                    ((Space) lhs).directReader().apply(ALL).forEachRemaining(entry -> {
                        writes.add(MInst.instB(START_INST_TID, lst(uri(entry.furi()))));
                        writes.add(MInst.instB(REF_INST_TID, lst(entry.obj())));
                        writes.add(MInst.instB(END_INST_TID, lst()));
                    });
                    // A processor iterates unblocked code, which would replay the writes during conversion.
                    return MCode.of(writes, CODE_TID.addQ(BLOCK), null);
                })
                .create());
    }

    public static Set<Inst> fail_insts() {
        return new LinkedHashSet<Inst>(List.of(
                InstBuilder.build()
                        .tid(CAUSE_INST_TID, "the cause of the lhs fail")
                        .dom(FAIL_TID, "the fail to read")
                        .rng(FAIL_TID.maybe(), "the fail's cause, or noobj for none")
                        .argLst()
                        .body((lhs, x) -> lhs.<Fail>as().cause().map(z -> (Obj) z).orElse(noobj())) // necessary cause of type casting
                        .law(Law.pure)
                        .create(),
                // the mtron execution path at access time (clip in flow, unroll here)
                InstBuilder.build()
                        .tid(M_ISA_INST_TID.extend("path"), "the mtron execution path at access time")
                        .dom(FAIL_TID, "the fail to read")
                        .rng(STR_TID, "the mtron execution path")
                        .argLst()
                        .body((lhs, x) -> str(MFail.path()))
                        .law(Law.pure)
                        .create(),
                InstBuilder.build()
                        .tid(REIFY_INST_TID, "reify the lhs fail into a rec of its message, class, method and line")
                        .dom(FAIL_TID, "the fail to reify")
                        .rng(REC_TID, "the fail as a rec of message, class, method and line")
                        .argLst()
                        .body((lhs, x) -> {
                            final StackTraceElement[] element =
                                    lhs.<Fail>as().jvm().getStackTrace();
                            final Map<Obj, Obj> throwable = new LinkedHashMap<>();
                            throwable.put(
                                    uri(Tokens.MESSAGE),
                                    str(lhs.<Fail>as().jvm().getMessage()));
                            if (element.length > 0) {
                                throwable.put(
                                        uri("class"),
                                        uri(element[0].getClassName().replace(".", "/")));
                                throwable.put(
                                        uri("method"),
                                        uri(element[0].getMethodName().replace(".", "/")));
                                throwable.put(uri("line"), jnt(element[0].getLineNumber()));
                            }
                            return rec(throwable);
                        }) // necessary cause of type casting
                        .law(Law.pure)
                        .create()));
    }

    /**
     * the type-agnostic operations: the filters, the comparisons, the coefficient readers, the folds, the
     * distribution instructions, and the reads.
     */
    public static Set<Inst> objs_insts() {
        return Stream.concat(
                        Stream.of(
                                InstBuilder.build()
                                        .tid(START_INST_TID)
                                        .dom(fURI.Singleton.NOOBJ, "noobj")
                                        .rng(A.any(), "initial objs")
                                        .argLst(T(A.any()), "initial objs")
                                        .desc("the initial function f()->x")
                                        .body((lhs, inst) -> objs(inst.args().values()))
                                        .law(Law.pure, Law.once)
                                        .create(),
                                InstBuilder.build()
                                        .tid(FILTER_INST_TID)
                                        .dom(A, "any obj")
                                        .rng(A.maybe(), "the lhs if the arg predicate holds, noobj otherwise")
                                        .argLst(T(ALL.maybe()), "the predicate to apply to the lhs")
                                        .desc("a filter function \\(f(x) \\in \\{x, \\emptyset\\}\\): the lhs mapped if the arg predicate passes")
                                        .body((lhs, inst) -> inst.arg(0).apply(lhs).booleanCheck() ? lhs : noobj())
                                        .law(Law.partial, Law.idempotent, Law.pure)
                                        .converse(FILTER_INST_TID.dom(A).rng(A.maybe()))
                                        .create(),
                                InstBuilder.build()
                                        .tid(RANDOM_INST_TID)
                                        .dom(A.maybe(), "any obj")
                                        .rng(INT_TID, "a randomly generated int")
                                        .argLst(T(INT_TID.maybe()), "the largest int that can be generated")
                                        .desc("a pseudo random int generator")
                                        .body((lhs, inst) -> jnt(inst.arg(0).isNoObj() ? new Random().nextInt() : new Random().nextInt(inst.arg(0).intValue().intValue())))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(IS_INST_TID)
                                        .dom(A.maybe(), "any obj")
                                        .rng(A.maybe(), "the lhs obj if arg is true")
                                        .argLst(BOOL_TYPE, "filter lhs if false")
                                        .desc("filters the lhs obj")
                                        .body((lhs, inst) -> inst.arg(0).orElse(BOOL_FALSE).boolValue() ? lhs : noobj())
                                        .law(Law.partial, Law.idempotent, Law.pure)
                                        .converse(IS_INST_TID.dom(A.maybe()).rng(A.maybe()))
                                        .create(), // TODO: generics are not working for some reason
                                InstBuilder.build()
                                        .tid(DEDUP_INST_TID)
                                        .dom(A.any(), "a barrier of objs")
                                        .rng(A.any(), "the deduplicated objs")
                                        .argLst()
                                        .desc("a deduplication function \\(f(x\\{c\\}) \\mapsto x\\{1\\}\\)")
                                        .body((lhs, _) -> objs(lhs.stream().map(o -> o.c().gt(cInt.ZERO()) ? o.c(cInt::one) : o.c(c -> cInt.of(-1))).distinct()))
                                        .create(),
                                InstBuilder.build()
                                        .tid(SKIP_INST_TID)
                                        .dom(A.maybeSome(), "the input stream")
                                        .rng(A.maybeSome(), "the remaining objs")
                                        .argLst(INT_TYPE, "the signed number of objs to skip")
                                        .desc("skips the first n objs, the last -n for negative n, or none for zero")
                                        .body(Obj.ObjType.SKIP)
                                        .law(Law.window, Law.pure)
                                        // Forward offsets compose under the additive monoid of natural numbers.
                                        .algebra(Algebra.of(rec(uri(RIGHT_MONOID_ACTION_FORM), rec(CommonUtil.mutableMap(
                                                uri(ACTION), auto_from_(SKIP_INST_TID).tryToInst(),
                                                uri(MONOID), uri(ADD_MONOID_FORM)), RIGHT_MONOID_ACTION_THEORY_TID, null))))
                                        .create(),
                                InstBuilder.build()
                                        .tid(TAKE_INST_TID)
                                        .dom(A.maybeSome(), "the input stream")
                                        .rng(A.maybeSome(), "the selected objs")
                                        .argLst(INT_TYPE, "the signed number of objs to take")
                                        .desc("takes up to n objs from the front, up to -n from the back for negative n, or none for zero")
                                        .body(Obj.ObjType.TAKE)
                                        .law(Law.window, Law.pure, Law.once)
                                        .create(),
                                InstBuilder.build()
                                        .tid(RANGE_INST_TID)
                                        .dom(A.maybeSome(), "any objs")
                                        .rng(A.maybeSome(), "a window of the lhs objs")
                                        .argLst(INT_TYPE, "the starting offset", isa_(INT_TYPE).else_(jnt(1)).tryToInst(), "the window length (defaults to 1)")
                                        .desc("a windowing function \\(f(X, i, n) \\mapsto X'\\): up to n objs after the first i (the last -n of them when n is negative), as skip(i).take(n)")
                                        .body(Obj.ObjType.RANGE)
                                        .law(Law.window, Law.pure)
                                        .derivation(RANGE_LHS, RANGE_RHS)
                                        .create(),
                                InstBuilder.build()
                                        .tid(KMERGE_INST_TID)
                                        // a sorted lst may hold several equal objs at one index, so its indices take
                                        // any point coefficient
                                        .dom(LST_TID.poly(A.maybeSome().s(cInt.MAYBESOME())).maybeSome(), "maybe some sorted lists")
                                        .rng(LST_TID.poly(A.maybeSome().s(cInt.MAYBESOME())), "a lst k-way merged by the arg obj")
                                        .argLst(T(ALL.maybe()), "the obj to merge by (natural order when absent)")
                                        .desc("a sorted merge function \\(f(X) \\mapsto X'\\): k-way merges the lhs sorted lists by the arg obj")
                                        .body((lhs, inst) -> {
                                            // no runs merge to the empty lst, the merge's identity, as order of nothing
                                            // is [,]: a
                                            // sharded sort whose lanes were all dealt nothing answers what the sort
                                            // held home answers
                                            if (lhs.isNoObj()) return lst();
                                            // the declared order's ties go by written form, as order's do, so the merge
                                            // sorts as the sort
                                            final Comparator<Obj> cmp =
                                                    inst.arg(0).isNoObj()
                                                            ? CommonUtil.ObjComparator.single()
                                                            .thenComparing(Obj::toString)
                                                            : CommonUtil.ObjProjectionComparator.of(inst.arg(0));
                                            // each obj of the lhs is one sorted run, as the dom states: elements() would
                                            // open the runs and merge their members as runs, a rec split into its
                                            // entries. a run's elements carry its own point coefficient, so a bulked
                                            // run merges as its copies
                                            final List<List<Obj>> streams = lhs.stream()
                                                    .map(run -> run.<Obj>elements().toList())
                                                    .toList();
                                            final PriorityQueue<int[]> heap = new PriorityQueue<>((a, b) -> cmp.compare(
                                                    streams.get(a[0]).get(a[1]),
                                                    streams.get(b[0]).get(b[1])));
                                            for (int i = 0; i < streams.size(); i++)
                                                if (!streams.get(i).isEmpty()) heap.add(new int[]{i, 0});
                                            final List<Obj> merged = new ArrayList<>();
                                            while (!heap.isEmpty()) {
                                                final int[] top = heap.poll();
                                                merged.add(streams.get(top[0]).get(top[1]));
                                                if (top[1] + 1
                                                        < streams.get(top[0]).size())
                                                    heap.add(new int[]{top[0], top[1] + 1});
                                            }
                                            // the merge bulks as order's lhs does (objs() bulks as it builds), so a
                                            // merge of sorted
                                            // runs is the sort of their union. a bulked obj keeps its first place, so
                                            // the merge stays
                                            // sorted, and equals that a projection's ties left apart still share one
                                            // index
                                            return lst(objs(merged.stream()).stream()
                                                               .toList());
                                        })
                                        // causal: the first n of the merge read only the first n of each sorted run, so
                                        // a prefix
                                        // kept after it may be kept in every run first (law_shard's top-k)
                                        .law(Law.monoidic, Law.commutative, Law.causal, Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(NOT_INST_TID)
                                        .dom(ALL, "any obj")
                                        .rng(BOOL_TID, "the negated truth value of the arg")
                                        .argLst(T(ALL.maybe()), "the obj to negate")
                                        .desc("a negation function \\(f(x) \\mapsto x'\\): true if the arg obj is falsy")
                                        .body((lhs, inst) -> bool(!inst.arg(0).booleanCheck()))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(EQ_INST_TID)
                                        .dom(A, "any objs")
                                        .rng(BOOL_TID, "true if lhs equals rhs")
                                        .argLst(T(A), "the rhs obj")
                                        .desc("an equality function \\(f(x) \\mapsto x = \\mathtt{arg}_0\\): true when the lhs equals the arg, false otherwise")
                                        .body(EQ_PREDICATE)
                                        .law(Law.align, Law.pure)
                                        .form(Inst.Form.mapper)
                                        .create(),
                                InstBuilder.build()
                                        .tid(NEQ_INST_TID)
                                        .dom(A, "any objs")
                                        .rng(BOOL_TID, "true if lhs does not equal rhs")
                                        .argLst(T(A), "the rhs obj")
                                        .desc("an inequality function \\(f(x) \\mapsto x \\neq \\mathtt{arg}_0\\): true when the lhs does not equal the arg, false otherwise")
                                        .body(NEQ_PREDICATE)
                                        .law(Law.align, Law.pure)
                                        .form(Inst.Form.mapper)
                                        .create(),
                                // equality is polynomial equality (Marko, 2026-12-18: "that's the middle value true
                                // solution"): a rel's sum is its bag of rels, one per head, so eq and neq take a stream of
                                // rels whole, as plus does, and compare its normal form: {(1=>1),(1=>2),(1=>3)}.eq((1=>{1,2,3}))
                                // is true, where one member at a time answered {3}false. a rec holds its whole sum in one
                                // obj, so its equality stays one obj at a time and barriers nothing, as a stream-wide
                                // instruction does (Marko: "we want to avoid stream wide as much as possible"); a stream of
                                // recs compares as one polynomial once merged, {[a=>b],[a=>c]}>-.eq([a=>{b,c}])
                                polynomialEquality(EQ_INST_TID, EQ_PREDICATE, "true if the lhs rels, one polynomial, equal the rhs"),
                                polynomialEquality(NEQ_INST_TID, NEQ_PREDICATE, "true if the lhs rels, one polynomial, do not equal the rhs"),
                                // the order a type declares (Marko, 2026-12-02): one comparison of each kind for every
                                // type,
                                // read through the order projection its poset states in its ?decq
                                // (CommonUtil.ObjComparator).
                                // int, real and str keep their own comparisons, which outrank these wherever they are
                                // admitted;
                                // any other type is compared here, and one that declares no order fails. Both sides reach
                                // the comparator as they are, never the lhs cast into the rhs's type first, so two types of
                                // one carrier meet as a sort meets them, whichever end hands the pair in (2026-12-24)
                                InstBuilder.build()
                                        .tid(GT_INST_TID)
                                        .dom(A, "an obj whose type declares an order")
                                        .rng(BOOL_TID, "true if the lhs is ordered after the rhs")
                                        .argLst(T(A), "the rhs obj")
                                        .desc("a comparison \\(f(x) \\mapsto x > \\mathtt{arg}_0\\) by the order the lhs's type declares: its poset's order projection of each side")
                                        .body((lhs, inst) -> bool(Inst.Helper.comparable(lhs, inst.arg(0)) && CommonUtil.ObjComparator.single().compare(lhs, inst.arg(0)) > 0))
                                        .law(Law.poset, Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(GTE_INST_TID)
                                        .dom(A, "an obj whose type declares an order")
                                        .rng(BOOL_TID, "true if the lhs is ordered at or after the rhs")
                                        .argLst(T(A), "the rhs obj")
                                        .desc("a comparison \\(f(x) \\mapsto x \\geq \\mathtt{arg}_0\\) by the order the lhs's type declares: its poset's order projection of each side")
                                        .body((lhs, inst) -> bool(Inst.Helper.comparable(lhs, inst.arg(0)) && CommonUtil.ObjComparator.single().compare(lhs, inst.arg(0)) >= 0))
                                        .law(Law.poset, Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(LT_INST_TID)
                                        .dom(A, "an obj whose type declares an order")
                                        .rng(BOOL_TID, "true if the lhs is ordered before the rhs")
                                        .argLst(T(A), "the rhs obj")
                                        .desc("a comparison \\(f(x) \\mapsto x < \\mathtt{arg}_0\\) by the order the lhs's type declares: its poset's order projection of each side")
                                        .body((lhs, inst) -> bool(Inst.Helper.comparable(lhs, inst.arg(0)) && CommonUtil.ObjComparator.single().compare(lhs, inst.arg(0)) < 0))
                                        .law(Law.poset, Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(LTE_INST_TID)
                                        .dom(A, "an obj whose type declares an order")
                                        .rng(BOOL_TID, "true if the lhs is ordered at or before the rhs")
                                        .argLst(T(A), "the rhs obj")
                                        .desc("a comparison \\(f(x) \\mapsto x \\leq \\mathtt{arg}_0\\) by the order the lhs's type declares: its poset's order projection of each side")
                                        .body((lhs, inst) -> bool(Inst.Helper.comparable(lhs, inst.arg(0)) && CommonUtil.ObjComparator.single().compare(lhs, inst.arg(0)) <= 0))
                                        .law(Law.poset, Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(ID_INST_TID)
                                        .dom(A, "the lhs obj to pass to the rhs")
                                        .rng(A, "an rhs obj is the lhs obj")
                                        .argLst()
                                        .desc("the obj identity function \\(f(x) \\mapsto x\\)")
                                        .body((lhs, _) -> lhs)
                                        .converse(ID_INST_TID.dom(A).rng(A))
                                        .law(Law.pure, Law.idempotent, Law.involution, Law.unit)
                                        .create(),
                                // the window identity (Marko, 2026-12-17: id?<=int{1,3}): a call that states a window
                                // selects this id (SpecificitySelector's tie-breaker), and each window passes as its page
                                // gathered it, equal members bulked
                                InstBuilder.build()
                                        .tid(ID_INST_TID)
                                        .dom(A.maybeSome(), "the lhs objs to pass to the rhs")
                                        .rng(A.maybeSome(), "the rhs objs are the lhs objs")
                                        .argLst()
                                        .desc("a objs barrier identity function \\(f(X) \\mapsto X\\)")
                                        .body((lhs, _) -> lhs)
                                        .converse(ID_INST_TID.dom(A.maybeSome()).rng(A.maybeSome()))
                                        .law(Law.pure, Law.idempotent, Law.involution, Law.unit)
                                        .create(),
                                // sup and inf (menu entry H, redundant shards): the join and meet of the order a
                                // stream's members compare
                                // in, the folds that are idempotent as well as a commutative monoid's, x ⊕ x = x.
                                // self-combining, so
                                // law_shard recombines their partials through themselves (A, E); idempotent, so
                                // ?split=copy may ship the
                                // whole seed to every lane and fold every reply (H): each copy answers the same bound,
                                // and the bound of
                                // copies is itself. a bulked member weighs nothing, as the sup of {3}5 is 5. the empty
                                // stream's bound is
                                // noobj: not the order's bottom (sup ∅) or top (inf ∅), but the stream ring's zero,
                                // which an empty lane adds
                                // to the merge as nothing, (noobj + x)·sup = x·sup (no seed: nothing reads one). so the
                                // range is A{?}, and
                                // the reducer form is declared, which the range alone no longer shows. the argument is
                                // the comparator, as
                                // order()'s is: a projection of each member compares the members, so a mixed stream
                                // answers by a key
                                // ({1,'a',2.5}.sup(tid().name())), and the bare form compares the members themselves.
                                // they are
                                // sup and inf, never max and min: an instruction's name shadows an unbound name of the
                                // same written form,
                                // and an optional {?}max read as *max would have read the
                                // instruction.
                                InstBuilder.build()
                                        .tid(SUP_INST_TID)
                                        .dom(A.maybeSome(), "maybe some A to compare")
                                        .rng(A.maybe(), "the greatest A, or noobj for none")
                                        .argLst(T(ALL.maybe()), "a projection of A to compare, as order's")
                                        .desc("the supremum function \\(f(X) \\mapsto \\sup X\\): the greatest member of the lhs in the order a sort compares it (by the arg's projection, when given, as order's), whatever its point coefficient; noobj for the empty stream. a join: commutative, associative and idempotent, so its partials recombine through itself, even when the parts overlap")
                                        .example("{3,1,4,1,5}.sup()", "5", null)
                                        .example("{{3}2,7}.sup()", "7", "a member's point coefficient does not weigh in")
                                        .example("{'b','a','c'}.sup()", "'c'", null)
                                        .example("{[a=>3],[a=>1]}.sup(_>>a)", "[a=>3]", "the argument is the comparator, as order's")
                                        .form(Inst.Form.reducer)
                                        .body((lhs, inst) -> lhs.stream().max(bound(inst)).map(m -> m.c(cInt::one)).orElse(noobj()))
                                        .law(
                                                Law.monoidic,
                                                Law.commutative,
                                                Law.idempotent,
                                                Law.semi_right_distributive,
                                                Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(INF_INST_TID)
                                        .dom(A.maybeSome(), "maybe some A to compare")
                                        .rng(A.maybe(), "the least A, or noobj for none")
                                        .argLst(T(ALL.maybe()), "a projection of A to compare, as order's")
                                        .desc("the infimum function \\(f(X) \\mapsto \\inf X\\): the least member of the lhs in the order a sort compares it (by the arg's projection, when given, as order's), whatever its point coefficient; noobj for the empty stream. a meet: commutative, associative and idempotent, so its partials recombine through itself, even when the parts overlap")
                                        .example("{3,1,4,1,5}.inf()", "1", null)
                                        .example("{'b','a','c'}.inf()", "'a'", null)
                                        .form(Inst.Form.reducer)
                                        .body((lhs, inst) -> lhs.stream().min(bound(inst)).map(m -> m.c(cInt::one)).orElse(noobj()))
                                        .law(
                                                Law.monoidic,
                                                Law.commutative,
                                                Law.idempotent,
                                                Law.semi_right_distributive,
                                                Law.pure)
                                        .create(),
                                // the coefficient, read and set (moved from Obj, Marko 2026-11-22). the reader answers
                                // the point coefficient, which no
                                // floatable function sees (Thm 6 carries the coefficient past it), so a key holding
                                // cc() compares point coefficients and
                                // law_shard keeps its sort home (Law.Helper#coefficientBlind). both are reducers by their
                                // coefficient structure, so
                                // neither floats in a shipped run.
                                InstBuilder.build()
                                        .tid(CC_INST_TID)
                                        .dom(A.maybeSome(), "an obj, or a stream read as one obj")
                                        .rng(INT_TID, "the point coefficient of the lhs")
                                        .argLst()
                                        .desc("the coefficient function \\(f(\\{c\\}x) \\mapsto c\\): the coefficient of the lhs")
                                        .example("{3}5.cc()", "3", null)
                                        .example("{1,1,2}.cc()", "3", "the point coefficient of the stream")
                                        .example("{1,1,1,2,3,3}.order(cc())", "[2,{2}3,{3}1]", "sorted by point coefficient")
                                        .body((lhs, inst) -> jnt(lhs.c().bound()))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(CS_INST_TID)
                                        .dom(A.maybeSome(), "an obj, or a stream read as one obj")
                                        .rng(INT_TID, "the lhs span coefficient")
                                        .argLst()
                                        .desc("the coefficient function \\(f(\\{c\\}x) \\mapsto c\\): the span coefficient of the lhs")
                                        .example("5{3}.cs()", "3", null)
                                        .body((lhs, inst) -> jnt(lhs.tid().s().bound()))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(CP_INST_TID)
                                        .dom(A.maybeSome(), "an obj, or a stream read as one obj")
                                        .rng(INT_TID, "the point coefficient of the lhs")
                                        .argLst()
                                        .desc("the coefficient function \\(f(\\{c\\}x) \\mapsto c\\): the point coefficient of the lhs")
                                        .example("{3}5.cc()", "3", null)
                                        .example("{1,1,1,2,3,3}.order(cc())", "[2,{2}3,{3}1]", "sorted by point coefficient")
                                        .body((lhs, inst) -> jnt(lhs.tid().p().bound()))
                                        .law(Law.pure)
                                        .create(),
                                ///////////////////////////////////////////////////////////////////////////////////////////////////////
                                InstBuilder.build()
                                        .tid(CC_INST_TID)
                                        .dom(A, "an obj, one copy at a time")
                                        .rng(A.any(), "the lhs with the coefficient the arg states")
                                        .argLst(T(INT_TID), "the coefficient of one copy")
                                        .desc("the coefficient-setting function \\(f(x, c) \\mapsto \\{c\\}x\\): one copy of the lhs takes the coefficient c, so each copy of a bulked obj takes it, \\(\\{n\\}x \\mapsto \\{nc\\}x\\)")
                                        .example("5.cc(3)", "{3}5", null)
                                        .example("{2}5.cc(3)", "{6}5", "each of the two copies takes three")
                                        .example("{1,1,2}.split?<=int{*}([mean(),count()]).cc(_>>1)>>0", "{3}1.3333333333333333", "a part's mean weighted by its count")
                                        .body((lhs, inst) -> lhs.c(inst.arg(0).intValue()))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(MAP_INST_TID)
                                        .dom(A.maybe(), "maybe some obj")
                                        .rng(B.maybeSome(), "the lhs obj applied to the arg obj")
                                        .argLst(T(B.maybeSome()), "any obj")
                                        .desc("applies the lhs obj to the arg obj to yield the rhs obj")
                                        .body((lhs, inst) -> inst.arg(0).apply(lhs))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(BRANCH_INST_TID)
                                        // the dom is the shipment grain: {?} feeds one obj at a time, {n} pages it,
                                        // {*} gathers the whole lhs once (a barrier). the branch applies its members,
                                        // so a call that states none takes the grain they admit (Marko, 2026-12-27,
                                        // Inst.Helper#grainOf), a branch of folds gathering, and a distribution
                                        // rewrite states the barrier on the branch it emits
                                        .dom(A.maybe(), "maybe an obj: one obj at a time unless every member's head takes more (`{n}` pages it, `{*}` gathers the whole lhs)")
                                        .rng(B.maybeSome(), "the branch results as objs")
                                        // rec args are routes — `place => program`. the key is a type, not a name, and
                                        // a tail: {*}uri::T speaks for every key the caller writes, each a uri, a place,
                                        // as many as there are (Rec.Helper.runs), so the resolver keeps every one. each
                                        // holds {*}B{+}: a value's point is one or more, and the span {*} holds the many
                                        // branches that go to the same uri (Marko, 2026-12-13). an ordered call is still
                                        // the local branch, so one definition serves both.
                                        .args(rec(
                                                T(URI_TID.s(cInt.MAYBESOME())),
                                                T(B.s(cInt.MAYBESOME()).some())))
                                        .argDocs(Map.of(
                                                T(URI_TID.s(cInt.MAYBESOME())),
                                                "the individual branches key'd by evaluation location"))
                                        .desc("a branching function: the lhs applied to each argument, the + of its members, every member handed the whole lhs. a keyed call is sugar for its lanes, `place => program` compiling to the cut cut(<place>, program): a move-headed member is a lane running on its own virtual::T, so the lanes run concurrently, and a member with no move is a home lane. a branch deals nothing — every lane gets the whole lhs; the deal is partition's, by the placement function, and a ?split is refused")
                                        // the body lives on its class: the definition is minted a BranchInst, and a
                                        // call bound from it is
                                        // a clone of it, so the bound call routes its own lhs
                                        .inst(BranchInst::new)
                                        .appliedCodes(BranchInst::appliedCodes)
                                        .body((lhs, inst) -> ((BranchInst) inst).route(lhs))
                                        // the branch's own law — the additive operation: associative with noobj as its
                                        // identity
                                        // (monoidic) and pure. not commutative: its keys route, its lanes merge in
                                        // order, and its
                                        // lanes may have effects. the lanes' laws never promote the branch's; the
                                        // commutativity a
                                        // shard needs is the cut's combiner.
                                        .law(Law.monoidic, Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(PARTITION_INST_TID)
                                        // a partition is a barrier instruction (Marko, 2026-11-27): its dom, {*} by
                                        // default, gathers the
                                        // whole lhs once, so each lane receives its share once, where a branch's
                                        // default is one obj at a
                                        // time. a smaller maximum makes it a lazy barrier: {n} a page of n, {?} one obj
                                        // at a time
                                        .dom(A.maybeSome(), "the whole lhs, gathered once: a barrier (`{n}` a page, a lazy barrier; `{?}` one obj at a time)")
                                        .rng(B.maybeSome(), "what the lanes answer, merged")
                                        // the args are open-keyed (Inst.Helper.isOpenArgs): the caller's keys are kept
                                        // as written, and the resolver
                                        // does not hold them to the declared uri, so a code, a type or a value keys a
                                        // route too. their programs
                                        // are of any type: never the dom's A, which bound every arg to the lhs and
                                        // compiled the partition function
                                        // and each lane against the barrier (int{*}), so mod(2) was handed a bulk
                                        // (Marko, 2026-11-27)
                                        .args(rec(URI_TYPE, T(ALL.maybeSome())))
                                        .desc("a partitioning function: each obj of the lhs goes down the first route that admits it, where a branch sends every obj down every lane. the routes are a rec of relations, in written order: a relation's key selects or guards, a traversal runs its code at the last place it passes (0 => //0 => plus(1) runs plus(1) at //0), and a key no route admits fails the call. a partition is a barrier: its dom, `{*}` by default, gathers the whole lhs once, so each lane receives its share once, where `{n}` buckets a page of n and `{?}` routes one obj at a time")
                                        // the body lives on its class, as the branch's: a call bound from the
                                        // definition is a clone of it
                                        .inst(PartitionInst::new)
                                        .body((lhs, inst) -> ((PartitionInst) inst).route(lhs))
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(REPEAT_INST_TID.q(MONAD_IN, "+").q(MONAD_OUT, "+"))
                                        .dom(A, "any obj")
                                        // the code is applied to the obj, its predicates judge it: a call that
                                        // states no dom takes the code's grain (Marko, 2026-12-27), so a code that
                                        // gathers makes the loop the bsp form, as a span of it is
                                        .appliedCodes(inst -> List.of(inst.arg(f(CODE), 1)))
                                        .rng(A.maybeSome(), "the repeated application results")
                                        .args(rec(
                                                uri(ESC).maybe().asUri(),
                                                T(A.maybeSome()),
                                                uri(CODE),
                                                T(A.maybeSome()),
                                                uri(UNTIL).maybe(),
                                                BOOL_TYPE,
                                                uri(EMIT).maybe(),
                                                BOOL_TYPE))
                                        .argDocs(Map.of(
                                                uri(ESC).maybe(), "the escape predicate",
                                                uri(CODE), "the code to repeat",
                                                uri(UNTIL).maybe(), "the exit predicate (true stops the loop)",
                                                uri(EMIT).maybe(), "the emit predicate"))
                                        .desc("a repetition function: loopback application of the code with escape/exit/emit predicates, judged per member. with an unbounded dom (repeat?<=A{*}) it is the bsp form: the barrier hands over the whole frontier and each pass applies the code to all of it at once, loop() counting passes and a member that becomes a fail leaving the loop as its answer")
                                        .body((lhs, inst) -> {
                                            // repeat?<=A{*} is the bsp form: the barrier hands repeat the whole
                                            // frontier, a bare stream
                                            // rather than a monad, once (repeatFrontier loops the passes itself)
                                            if (inst.isGather()) return repeatFrontier(lhs, inst);
                                            // a profiled run measures the loop's phases: the escape/emit/until
                                            // predicate applies,
                                            // the repeated code's apply, and the loop-frame bookkeeping (the monad
                                            // state churn) --
                                            // repeat/esc, emit, until, code and state -- and counts each pass
                                            // (repeat/loop)
                                            final Analyzer profile = Analyzer.PROFILE.get();
                                            if (null != profile) profile.incr(REPEAT_LOOP_PROBE, 1L);
                                            final long book0 = null == profile ? 0L : System.nanoTime();
                                            final Obj escPredicate = inst.arg(f(ESC), 0);
                                            final Obj repeatedApply = inst.arg(f(CODE), 1);
                                            final Obj untilPredicate = inst.arg(f(UNTIL), 2);
                                            final Obj emitPredicate = inst.arg(f(EMIT), 3);
                                            final List<Obj> toEmit = new ArrayList<>();
                                            final StatefulMonad monad = StatefulMonad.of(lhs);
                                            if (null != profile)
                                                profile.record(REPEAT_STATE_PROBE, System.nanoTime() - book0);
                                            final long esc0 = null == profile ? 0L : System.nanoTime();
                                            // esc through the same lens as until and emit: applied bare, a
                                            // one-instruction predicate
                                            // (esc=>is(gt(3))) received the whole monad and never fired (Marko,
                                            // 2026-11-22)
                                            final Obj escCode = escPredicate.isCall()
                                                    ? escPredicate.<Call>as().asCode()
                                                    : escPredicate;
                                            final boolean esc =
                                                    escCode.apply(monad).booleanCheck();
                                            if (null != profile)
                                                profile.record(REPEAT_ESC_PROBE, System.nanoTime() - esc0);
                                            if (esc) {
                                                toEmit.add(monad.loopback(false).nextInst());
                                            } else {
                                                if (monad.isNoObj()
                                                        || monad.obj().isNoObj()) {
                                                    toEmit.add(monad.loopback(false)
                                                                       .nextInst());
                                                } else {
                                                    // fresh entry pushes a loop frame; a loopback continuation does not
                                                    final long book1 = null == profile ? 0L : System.nanoTime();
                                                    final boolean loopback = monad.isLoopback();
                                                    final StatefulMonad m = monad.loopback(false);
                                                    final StatefulMonad repeatMonad = loopback ? m : m.pushLoop();
                                                    if (null != profile)
                                                        profile.record(REPEAT_STATE_PROBE, System.nanoTime() - book1);
                                                    final Obj emitCode = emitPredicate.isCall()
                                                            ? emitPredicate
                                                            .<Call>as()
                                                            .asCode()
                                                            : emitPredicate;
                                                    final long emit0 = null == profile ? 0L : System.nanoTime();
                                                    final boolean emit = emitCode.apply(repeatMonad)
                                                            .booleanCheck();
                                                    if (null != profile)
                                                        profile.record(REPEAT_EMIT_PROBE, System.nanoTime() - emit0);
                                                    if (emit)
                                                        toEmit.add(repeatMonad
                                                                           .popLoop()
                                                                           .nextInst());
                                                    // wrap the predicate in code so a single-inst until (is(gt(10)))
                                                    // goes
                                                    // through the monad lens like the multi-inst form
                                                    // (loop().is(gt(3))) —
                                                    // applied bare, is(gt(10)) receives the whole monad and never
                                                    // terminates.
                                                    final Obj untilCode = untilPredicate.isCall()
                                                            ? untilPredicate
                                                            .<Call>as()
                                                            .asCode()
                                                            : untilPredicate;
                                                    final long until0 = null == profile ? 0L : System.nanoTime();
                                                    final boolean until = untilCode
                                                            .apply(repeatMonad)
                                                            .booleanCheck();
                                                    if (null != profile)
                                                        profile.record(REPEAT_UNTIL_PROBE, System.nanoTime() - until0);
                                                    if (until) {
                                                        if (!emit)
                                                            toEmit.add(repeatMonad
                                                                               .popLoop()
                                                                               .nextInst());
                                                    } else {
                                                        final long code0 = null == profile ? 0L : System.nanoTime();
                                                        final Obj codeResult = repeatedApply.apply(repeatMonad.obj());
                                                        if (null != profile)
                                                            profile.record(
                                                                    REPEAT_CODE_PROBE, System.nanoTime() - code0);
                                                        final long book2 = null == profile ? 0L : System.nanoTime();
                                                        final StatefulMonad monadX = repeatMonad
                                                                .obj(codeResult)
                                                                .incrLoop(1)
                                                                .loopback(true);
                                                        if (null != profile)
                                                            profile.record(
                                                                    REPEAT_STATE_PROBE, System.nanoTime() - book2);
                                                        toEmit.add(monadX);
                                                    }
                                                }
                                            }
                                            return objs(toEmit);
                                        })
                                        // repeat is pure (Marko, 2026-11-22): purity is the instruction's own law, not
                                        // its arguments', and
                                        // repeat itself does nothing that is not functionally pure.
                                        // note, open (Marko will address it): Inst.isPure, the test a planner reads
                                        // before it moves a call
                                        // (law_shard's floatable run, law_bsp's dealt code, law_absorbing), is the
                                        // instruction's law and
                                        // every argument's (Inst.Helper.isPure), and since 8506da5fc a keyed argument
                                        // (a Rel: repeat's
                                        // code=>, a branch's //0=>) counts too. so repeat(code=>plus(1).print(_)) reads
                                        // impure and stays
                                        // home, though repeat is pure. the two questions are conflated: what an
                                        // instruction does, and
                                        // whether a call may move with what it is handed. the same holds for branch,
                                        // which never inspects
                                        // its lanes for its own law (monoidic, pure), yet a branch call with an
                                        // effectful lane now reads
                                        // impure. kept as is for now (InstTest's purity rows assert today's behavior).
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(ORDER_INST_TID, "a sorting function \\(f(X) \\mapsto X'\\): the distinct members of the lhs, each once with its whole point coefficient, sorted by the arg's projection of them. a projection that reads the point coefficients (cc()) sorts by it; such a sort ships no lane, since a shard parts each value's point coefficient across its lanes, so the members come home and sort where every point coefficient is whole")
                                        .dom(A.maybeSome(), "maybe some A to sort")
                                        // equal objs sort to one index as a point ({1.1,1.1}.order() is [{2}1.1]), so
                                        // its indices take
                                        // a point coefficient of zero or more: lst[{*}A{*}], the left coefficient a bracket entry's
                                        // point coefficient (Marko, 2026-11-18). not merge's {**}: a negative member is not ruled on here
                                        .rng(LST_TID.poly(A.maybeSome().s(cInt.MAYBESOME())), "a sorted lst of the lhs A{*}")
                                        .argLst(T(ALL.maybe()), "a projection of A to compare")
                                        // bulk, then sort (Marko, 2026-11-20): a stream bulks, and it has no nested
                                        // streams
                                        // ({1,2,{5,3},5,{0,1,1}} is {{3}1,2,{2}5,3,0}). objs() bulks as it builds, so
                                        // the sort meets each
                                        // distinct obj once with its whole point coefficient (equals that arrive apart,
                                        // {1,2,3}.mult(0), sort as one
                                        // entry, not three), and equals share one index even where a projection's ties
                                        // would sort them apart
                                        // a declared order may tie two objs (two zones' written forms of one instant),
                                        // and a tie must not fall to whichever came first: a bag has no first, and
                                        // kmerge, the sharded sort's combiner, declares commutative. its ties go by
                                        // written form, as sup's and inf's do. each obj is projected, met and read once
                                        // (ObjComparator.sorted), never once a comparison
                                        .body((lhs, inst) -> lst(CommonUtil.ObjComparator.sorted(objs(lhs.stream()).stream().toList(),
                                                                                                inst.arg(0))))
                                        .example("{3,1,2}.order()", "[1,2,3]", null)
                                        .example("{3,1,2}.order(neg())", "[3,2,1]", null)
                                        .example("{1,1,1,2,3,3}.order(cc())", "[2,{2}3,{3}1]", "by point coefficient, each value's whole point coefficient")
                                        .example("{1,1,1,2,3,3}.order(cc().neg())==[_]{2}", "[{3}1,{2}3]", "the two heaviest")
                                        .law(Law.pure)
                                        .derivation(
                                                order_(T(ALL.maybe(), f("b"), null, null)),
                                                split_(lst(id_().tryToInst()))
                                                        .kmerge_(T(ALL.maybe(), f("b"), null, null)))
                                        .create(),
                                // group (moved from Obj, Marko 2026-11-22). bulk, then key, as order bulks before it
                                // sorts: the objs it
                                // builds meet each distinct member once with its whole point coefficient, so a key that reads the point coefficients
                                // (cc()) reads all of
                                // it. it once keyed the stream as it flowed, so {1,2,3,4}.mod(2).group([cc()=>count()])
                                // keyed every member
                                // by 1 while {1,1,2}.group([cc()=>count()]) keyed {2}1 by 2: one bag, two answers. a
                                // fold that reads
                                // copies (count, sum, mean) answers as before; a key that reads the point coefficients now reads all of
                                // it, and a value fold
                                // that reads order (take, reduce) meets each group as the bag it is, a bulked member
                                // arriving whole.
                                InstBuilder.build()
                                        .tid(GROUP_INST_TID)
                                        .dom(A.maybeSome(), "any objs")
                                        .rng(REC_TID, "a rec of the grouped results")
                                        .argLst(T(REC_TID), "the grouping key rec, the value inst computing each group")
                                        .desc("a grouping function \\(f(X) \\mapsto x'\\): groups the distinct members of the lhs, each with its whole point coefficient, by the key rec and computes each group (sugar'd %==)")
                                        .example("{1,1,1,2,3,3}.group([mod(2)=>count()])", "[1=>5,0=>1]", null)
                                        .example("{1,1,1,2,3,3}.group([mod(2)=>mean()])", "[1=>1.8,0=>2.0]", "each group's mean weighed by its copies")
                                        .example("{1,2,3,4}.mod(2).group([cc()=>count()])", "[2=>4]", "each member keyed by its whole point coefficient")
                                        .body((lhs, inst) -> {
                                            final Map<Obj, Obj> result = new LinkedHashMap<>();
                                            objs(lhs.stream()).stream()
                                                    .forEach(e -> inst.arg(0)
                                                            .asRec()
                                                            .elements()
                                                            .forEach(kv -> {
                                                                final Obj kk = kv.first()
                                                                        .isObjCall()
                                                                        ? kv.first()
                                                                        .apply(e)
                                                                        : (e.isRec()
                                                                        ? e.asRec()
                                                                        .at(kv.first())
                                                                        : e);
                                                                if (!kk.isNoObj()) // TODO: if the group value is not a
                                                                    // barrier, then process
                                                                    // immediately.
                                                                    // a key is an identity, not a multiplicity: a
                                                                    // bulked member's coefficient is counted by
                                                                    // the group it joins ({2}x keys as x), never
                                                                    // carried on the key
                                                                    result.compute(
                                                                            kk.c(cInt::one),
                                                                            (k, v) -> (v == null)
                                                                                    ? lst(kv.second(), e)
                                                                                    : v.asLst()
                                                                                    .at(
                                                                                            jnt(1),
                                                                                            v.asLst()
                                                                                                    .at(jnt(1))
                                                                                                    .append(e),
                                                                                            MUTABLE));
                                                            }));
                                            return result.entrySet().stream()
                                                    .map(kv -> rel(
                                                            kv.getKey(), // key
                                                            kv.getValue()
                                                                    .asLst()
                                                                    .at(0)
                                                                    .apply(kv.getValue()
                                                                                   .asLst()
                                                                                   .at(jnt(1))))) // compute barriered value
                                                    .collect(new CommonUtil.RecCollector());
                                        })
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build() // SWAP — swap(lhs, g) = g(lhs): the lhs becomes the inst's lhs, the
                                        // inst's lhs becomes its arg
                                        .tid(SWAP_INST_TID)
                                        .dom(A, "the lhs to swap for the swap arg")
                                        .rng(ALL.maybeSome(), "the result of applying the swap arg to the lhs")
                                        .argLst(T(B), "a obj to make the lhs")
                                        .desc("takes the swap argument and makes it the lhs obj (sugar'd ^, which blocks the inst for you). if the argument is an inst, then the original lhs becomes the inst's first arg and that arg becomes the lhs. if an inst arg is wanted for the swap application, then it must be blocked (|) so as to delay its evaluation")
                                        // if an inst arg is double blocked, then the inst arg is treated as a value and
                                        // applied to the original lhs obj.
                                        .example("abc.mult(xyz)", "abc/xyz", null)
                                        .example("abc.swap(|mult(xyz))", "xyz/abc", null)
                                        .example("abc.^mult(xyz)", "xyz/abc", null)
                                        .example("1.^plus({10,20})", "{11,21}", null)
                                        .example("|-<[_,_].swap(6)", "[6,6]", null)
                                        // an involution on code: swap(swap(c)) = c, so the operation is its own inverse
                                        // (its `inverse`
                                        // is itself) and it is pure — a code value in, a code value out, nothing
                                        // written.
                                        .law(Law.involution, Law.pure)
                                        .inverse(SWAP_INST_TID)
                                        .body((lhs, inst) -> {
                                            final Obj arg = inst.arg(0);
                                            if (!arg.isCall()
                                                    || arg.asCall()
                                                    .insts()
                                                    .getFirst()
                                                    .tid()
                                                    .basePath()
                                                    .equals(BLOCK_INST_TID)) return lhs.apply(arg);
                                            // x.swap(|f(y,z).g()) is x.map(y).f(x,z).g(): the operands f would have
                                            // seen, transposed. y is
                                            // evaluated against x as any arg is (x.^mult(^mult(b)) is b/x/x), the args
                                            // and insts after f
                                            // stay, and the code runs in the machine, so a stream y is emitted member
                                            // by member as each
                                            // inst's dom asks, never handed to f as one bag. with no arg to trade
                                            // places with, x.^f() is x.f()
                                            final List<Inst> insts =
                                                    new ArrayList<>(arg.asCall().insts());
                                            final Inst first = insts.getFirst();
                                            if (!first.args().isEmpty()) {
                                                // named args (inst(x=>int::T){…}) trade the first one's value and keep
                                                // its name
                                                final Poly<?, ?> args = first.args();
                                                insts.set(
                                                        0,
                                                        first.args(
                                                                args.isRec()
                                                                        ? rec(Stream.concat(
                                                                        args.<Rel>elements()
                                                                                .limit(1)
                                                                                .map(named -> rel(
                                                                                        named.first(), lhs)),
                                                                        args.<Rel>elements()
                                                                                .skip(1)))
                                                                        : lst(Stream.concat(
                                                                                Stream.of(lhs),
                                                                                args.<Obj>elements()
                                                                                        .skip(1))
                                                                                      .toList())));
                                                insts.addFirst(map_(first.arg(0))
                                                                       .tryToInst()
                                                                       .asInst());
                                            }
                                            return MCode.of(insts).apply(lhs);
                                        })
                                        .create(),
                                docWrap(
                                        InstBuilder.build()
                                                .tid(FROM_INST_TID)
                                                .dom(ALL.maybe())
                                                .rng(B.maybeSome())
                                                .args(lst(URI_TYPE))
                                                .body((lhs, inst) -> {
                                                    // a read the processor takes as it comes is this read's alone
                                                    // (Space.Helper.streamed): what it reads inside reads whole
                                                    final boolean streamed = Space.Helper.streaming();
                                                    final Obj readObj = Space.Helper.whole(() -> Machine.read(
                                                            inst.arg(0).isInt()
                                                                    ? f(inst.arg(0)
                                                                                .intValue()
                                                                                .intValue())
                                                                    : inst.arg(0)
                                                                    .uriValue()));
                                                    // a component is its locus, so a dereference hands it back as
                                                    // itself. types, machines
                                                    // and spaces are exempt from the detaching copy: everything else
                                                    // may be copied and
                                                    // have its address stripped (a dereferenced value is a value, not a
                                                    // place), but a
                                                    // component read through an address is the one object stored there.
                                                    // copying one made
                                                    // every dereference of `*~::instset` a different object from
                                                    // `*<::instset>` — two
                                                    // reads of one slot that could not be compared — and no
                                                    // identity-stable read of a
                                                    // memory, an isa or a mounted space was possible at all. a
                                                    // notDetachable obj (a thread)
                                                    // is one too: a copy shared the thread's Java thread but not its
                                                    // rec, so mtron's stop
                                                    // wrote its state into the copy, and pause and resume reached no
                                                    // thread at all.
                                                    return Space.Helper.detach(readObj, streamed);
                                                })
                                                .create(), // TODO: only resolves when explicit mono args (not code
                                        // args)
                                        "any obj",
                                        "the obj referred to by the arg uri",
                                        Map.of(jnt(0), "the uri to dereference"),
                                        "dereferences a uri to an obj (sugar'd *)",
                                        "*abc        [-- obj at abc                            --]",
                                        "abc.*_      [-- obj at abc via dynamic arg generation --]",
                                        "c.*<ab${_}> [-- obj at abc via uri template parameter --]",
                                        "from(abc)   [-- obj at abc non-sugar form             --]",
                                        "*({2}<abc>) [-- two copies of the obj at abc          --]",
                                        "*<abc{2}>   [-- two copies, by the address's point    --]"),
                                // a read that answers the same on every machine (Marko, 2026-11-28). from() is read
                                // where it runs: a
                                // relative uri names that machine's variable stack, a rooted one its spaces, a //name a
                                // row of its prefix
                                // table, so from() is not pure and law_shard never moves it. an address with a scheme
                                // and a host names its
                                // machine on every machine, so the planner reads it through pure_from, aligning a
                                // //name against the
                                // prefix table of the machine it plans on, and a lane may carry it to any place
                                InstBuilder.build()
                                        .tid(PURE_FROM_INST_TID, "dereference an address that names its machine, the same on every machine")
                                        .dom(ALL.maybe(), "any obj")
                                        .rng(B.maybeSome(), "the obj stored at the address")
                                        .argLst(URI_TYPE, "the address, a scheme and a host, each term of a sum alike, or the path of a copy at every place")
                                        .example("pure_from(<ws://localhost:1111/data/g>)", null, "the obj at /data/g on the machine listening at ws://localhost:1111")
                                        .body((lhs, inst) -> {
                                            final fURI address = inst.arg(0).uriValue();
                                            final List<fURI> terms = address.hasBranches()
                                                    ? address.branches().toList()
                                                    : List.of(address);
                                            // a copy at every place names no machine and reads the same at every one
                                            // (Marko, 2026-12-02):
                                            // its route keeps the whole at each place (Space.Helper.places), so its
                                            // path is read where the
                                            // read runs, a place's own copy at a place
                                            if (terms.stream()
                                                    .anyMatch(term -> (!term.hasScheme() || !term.hasHost())
                                                            && !Space.Helper.placement(term)
                                                            .isUri()))
                                                throw MTronException.of(
                                                        "pure_from reads an address that names its machine, a scheme and a host: %s",
                                                        address);
                                            // a machine no peer serves is not a read of nothing: a read never connects, so
                                            // an address that is
                                            // neither this machine nor one a peer's from or eval answers fails here, as
                                            // from() fails at
                                            // compile time, rather than answering noobj as a successful read of an
                                            // empty address would
                                            final Machine machine = Machine.current();
                                            for (final fURI term : terms)
                                                if (term.hasHost()
                                                        && !Network.Helper.reachesSelf(term)
                                                        && !Network.Helper.reach(machine, term.origin(), FROM_INST_TID)
                                                        .isObjInst()
                                                        && !Network.Helper.reachable(machine, term.origin()))
                                                    throw Network.Helper.unreachable(
                                                            machine, PURE_FROM_INST_TID, term.origin());
                                            return Space.Helper.detach(Machine.read(address));
                                        })
                                        .law(Law.pure)
                                        .create(),
                                // the placement function (Marko, 2026-11-28): law_shard's default partition function
                                // and a space route's
                                // placement. rendezvous hashing: each place scores the obj and the highest score wins,
                                // so an obj always
                                // answers the same place, and adding or removing a place moves only the objs that place
                                // wins or held. a
                                // score is w / -ln(u), weighted rendezvous, with u the murmur3 hash of the obj's text
                                // and the place's
                                // read as a fraction, which every JVM computes alike, so a write placed by it and a
                                // read that looks for
                                // it agree on every machine; every place weighs one until places state weights. an
                                // obj's point coefficient is not its
                                // identity, so {3}x is placed where x is
                                InstBuilder.build()
                                        .tid(HASH_INST_TID, "the place among the argument places the lhs hashes to")
                                        .dom(ALL, "the obj to place")
                                        .rng(URI_TID, "one of the argument places, or every one for a pattern")
                                        .argLst(T(ALL), "the places: a sum of addresses (<//{0,1}>), each weighing one, or a lst of places weighted by their counts ([{2}<//a>,<//b>], //a twice //b's share); a term may be a new prefix at its place (<//{0,1}/data/+>), scored by its place alone")
                                        .example("mtron.hash(<//0>)", "//0", "one place holds everything")
                                        .example("metatron.hash(<//{0,1}>)", "//0", "the same on every call and on every machine")
                                        .example("marko.hash([{2}<//0>,<//1>])", "//1", "a weight is a place's share")
                                        .example("</data/g/+>.hash(<//{0,1}>)", "<//{0,1}>", "a pattern names every key, so it is at every place")
                                        .body((lhs, inst) -> {
                                            // a place and its weight: a sum's terms weigh one, and a lst's entries
                                            // weigh their counts, the
                                            // notation of the bias a branch's ?split once carried; a share below one is
                                            // no place
                                            final Obj arg = inst.arg(0);
                                            final List<Map.Entry<fURI, Long>> places = Space.Helper.weighted(arg);
                                            if (places.stream().anyMatch(place -> place.getValue() < 1L))
                                                throw MTronException.of(
                                                        "hash weighs each place by a count of at least one: %s", arg);
                                            // a pattern names every key below its prefix (Marko, 2026-12-17), so it
                                            // is at every place, their sum: a route run on a data set's every entry
                                            // (/data/g/+) answers each place that holds a part of the set
                                            if (lhs.isUri() && fURI.isPattern(lhs.uriValue().name()))
                                                return arg.isUri()
                                                        ? uri(arg.uriValue())
                                                        : uri(fURI.Helper.sum(places.stream().map(Map.Entry::getKey)));
                                            // a uri is placed by its name (Marko, 2026-11-30), its last segment, so a
                                            // key is received at one
                                            // place in every data set a route places by it (/data/g/marko and
                                            // /data/g2/marko together),
                                            // and any other obj by its text
                                            final String key = lhs.isUri()
                                                    ? lhs.uriValue().name()
                                                    : lhs.c(cInt::one).toString();
                                            // a term is scored by its place (Marko, 2026-12-02): a route's term is a
                                            // new prefix at a place
                                            // (<//{0,1}/data/+>), so its path names where the key is written there and
                                            // moves nothing: a key
                                            // is placed alike by <//{0,1}> and by every data set's terms
                                            return uri(Space.Helper.hash(key, places));
                                        })
                                        .law(Law.pure)
                                        .create(),
                                InstBuilder.build()
                                        .tid(PROFILE_INST_TID, "generates a profile_report::T analysis of the current expression")
                                        .dom(ALL.maybe(), "the expression being profiled")
                                        .rng(PROFILE_REPORT_TID, "a profile_report::T analysis of the expression")
                                        // single machine or distributed, profile() is a reducer: it is the barrier the
                                        // monads stream into, and one compressed report comes out the other side. the
                                        // form
                                        // is declared, not derived — the dom is `maybe` (a bulk dom made the monad loop
                                        // apply this inst *and* flush it through the barrier, answering two reports),
                                        // and
                                        // Form.of reads a maybe-to-one dom as a mapper. the inst this marker mints
                                        // (machInstSet.profileAnalysis) carries the same form and the same three laws,
                                        // so
                                        // the profile() a writer types and the profile_analysis() that runs cannot
                                        // disagree
                                        // about the act: monoidic (the partials regroup across shards), commutative (a
                                        // collation is order-free) and pure (it observes, it does not mutate).
                                        .form(Inst.Form.reducer)
                                        .law(Law.monoidic, Law.commutative, Law.pure)
                                        // the profile_analysis rewrite does the work; bare profile() is a no-op
                                        .body((lhs, inst) -> lhs)
                                        .desc("a profile_report::T analysis of prior instruction in the code — every monad the run produced up to the marker is aggregated into one compressed report (stages, per-instruction times, rewrite rules, flow, cache)")
                                        .example("*<http://markorodriguez.com>.as(rec::T)>>html/head/title.profile()", "*<http://markorodriguez.com>.as(rec::T)>>html/head/title.profile()>>format")
                                        .create()),
                        // isa, one overload per base type, as Obj.Helper declared it before the move (Marko,
                        // 2026-11-28: pure and
                        // idempotent). a single isa?A{?}<=a answered noobj on RecTest's and TypeTest's fibered rows and
                        // broke the
                        // parse of bracketed type references (catInstSetTest, mParserTest)
                        Stream.concat(Stream.of(
                                                      INT_TID,
                                                      REC_TID,
                                                      REL_TID,
                                                      BOOL_TID,
                                                      LST_TID,
                                                      URI_TID,
                                                      STR_TID,
                                                      REAL_TID,
                                                      BYTES_TID,
                                                      CODE_TID,
                                                      TYPE_TID,
                                                      M_ISA_INST_TID)
                                              .map(tid -> InstBuilder.build()
                                                      .tid(ISA_INST_TID)
                                                      .dom(tid, "the obj to test")
                                                      .rng(tid.maybe(), "the lhs obj, or noobj when it fails the test")
                                                      .argLst(ANY_TYPE, "the type, value or code to test the lhs against")
                                                      .desc("a type filter: the lhs passes through when it is an instance of the arg type (a declaration is an instance of type::T), when it matches the arg value (a rec by the entries the arg names), or when the arg code answers an obj on it, and is filtered out otherwise. the arg is read as given, never evaluated against the lhs first")
                                                      .example("5.?(int::T)", "5", null)
                                                      .example("'a'.?(int::T)", "noobj", "a str is not an int")
                                                      .example("{1,'a',2.5}.?(int::T)", "1", "each member is tested on its own: the str and the real are filtered out")
                                                      .example("[a=>1,b=>2].?([a=>int::T])", "[a=>1,b=>2]", "the arg names a, which holds an int")
                                                      .example("5.?(plus(1))", "5", "the code answers 6 on it")
                                                      .body((lhs, inst) -> Type.Helper.matches(lhs, inst.arg(0)) ? lhs : noobj())
                                                      .law(Law.partial, Law.pure, Law.idempotent)
                                                      .converse(ISA_INST_TID.dom(tid).dom(tid.maybe()))
                                                      .create()),
                                      Stream.concat(Stream.of(
                                                                    INT_TID,
                                                                    REC_TID,
                                                                    REL_TID,
                                                                    BOOL_TID,
                                                                    LST_TID,
                                                                    URI_TID,
                                                                    STR_TID,
                                                                    REAL_TID,
                                                                    BYTES_TID,
                                                                    CODE_TID,
                                                                    TYPE_TID,
                                                                    M_ISA_INST_TID)
                                                            .map(tid -> InstBuilder.build()
                                                                    .tid(TEST_INST_TID)
                                                                    .dom(tid, "the obj to test")
                                                                    .rng(BOOL_TID, "whether the lhs fails the test")
                                                                    .argLst(T(ALL_STAR), "the type, value or code to test the lhs against")
                                                                    .desc("the lhs maps to true when it is an instance of the arg")
                                                                    .example("5.test(int::T)", "true", null)
                                                                    .example("'a'.test(int::T)", "false", null)
                                                                    .example("{1,'a',2.5}.test(int::T)", "{true,false,false}", "each member is tested on its own")
                                                                    .example("[a=>1,b=>2].test([a=>int::T])", "true", "the arg names a, which holds an int")
                                                                    .example("5.test(plus(1))", "false", null)
                                                                    .body((lhs, inst) -> bool(Type.Helper.matches(lhs, inst.arg(0))))
                                                                    .law(Law.pure)
                                                                    .create()),
                                                    // >| on a mono (Marko, 2026-12-14): the identity function returning the
                                                    // lhs, idempotent and pure
                                                    Stream.of(
                                                                    INT_TID,
                                                                    BOOL_TID,
                                                                    REAL_TID,
                                                                    STR_TID,
                                                                    URI_TID,
                                                                    BYTES_TID)
                                                            .map(tid -> InstBuilder.build()
                                                                    .tid(CASCADE_INST_TID)
                                                                    .dom(tid, "a mono")
                                                                    .rng(tid, "the lhs")
                                                                    .argLst()
                                                                    .desc("acts as the identity function returning the lhs")
                                                                    .example("5.>|", "5", null)
                                                                    .example("(1=>plus(2)=>mult(3)).{*}>|", "{1=>(plus(2)=>mult(3)),3=>mult(3),{+}9}", null)
                                                                    .example("(1=>plus(2)=>mult(3)).{3,}>|", "{+}9", null)
                                                                    .body((lhs, _) -> lhs)
                                                                    .law(Law.idempotent, Law.pure)
                                                                    .create()))))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * repeat over the whole frontier ({@code repeat?<=A{*}}, Marko 2026-11-22), the bsp form. the swarm's barrier
     * hands repeat everything that reached it, once, as one stream, and each pass applies the code to the whole
     * frontier at once, so a pass is a superstep: a partition in the code
     * ({@code partition?<=A{*}(hash([<//p>,…]) => {<//p> => f, …})}) deals the frontier over the peers and returns only when every lane
     * has, and the next pass starts after it. the barrier fires once and is not re-armed, so the passes loop here
     * rather than back through the processor the way the per-monad form's loopback monads do.
     * <p>
     * {@code loop()} counts the passes and is the same for every member. esc, emit and until are judged per member
     * against it, each on a monad sitting at repeat with the pass on its loop stack, through the same code lens the
     * per-monad form uses: emit keeps a copy and the member goes on, until (or esc) lets it leave. a member that
     * becomes a fail leaves too, as its answer. the members that stay are the next frontier, bulked by the code's own
     * stream, so the traversers at one vertex merge between passes. the loop ends when the frontier is empty, or when
     * its thread is interrupted.
     */
    private static Obj repeatFrontier(final Obj frontier, final Inst inst) {
        final UnaryOperator<Obj> lens = p -> p.isCall() ? p.<Call>as().asCode() : p;
        final Obj esc = lens.apply(inst.arg(f(ESC), 0));
        // the code runs over the frontier as a batching branch's member runs over its bag: start(bag).code, so the
        // start streams the bag and a map meets one obj at a time while a gather (a partition) meets it whole
        final Obj codeArg = inst.arg(f(CODE), 1);
        final List<Inst> code = codeArg.isCall()
                ? codeArg.asCall().insts()
                : List.of((Inst) map_(codeArg).tryToInst());
        final Obj until = lens.apply(inst.arg(f(UNTIL), 2));
        final Obj emit = lens.apply(inst.arg(f(EMIT), 3));
        final List<Obj> left = new ArrayList<>();
        List<Obj> members = frontier.stream().filter(m -> !m.isNoObj()).toList();
        for (int pass = 0; !members.isEmpty(); pass++) {
            // the swarm checks for a stop between steps, and this loop is one step: an interrupt (a stopped threaded
            // computer, a caller's timeout) ends it here, the flag left set for whoever waits on the thread
            if (Thread.currentThread().isInterrupted())
                throw MTronException.of("repeat?<=A{*} interrupted after %s passes", pass);
            final List<Obj> next = new ArrayList<>();
            for (final Obj member : members) {
                // a fail leaves as its member's answer: it passes through every predicate (booleanCheck() is false on
                // a fail), so kept in the frontier it came back every pass and the loop never ended
                if (member.isFail() || member.isCaughtFail()) {
                    left.add(member);
                    continue;
                }
                final StatefulMonad at = BasicStatefulMonad.statefulMonad(
                                member, inst, rec(), MCode.code(List.of(noobj())))
                        .pushLoop()
                        .incrLoop(pass);
                if (esc.apply(at).booleanCheck()) {
                    left.add(member);
                    continue;
                }
                final boolean emitted = emit.apply(at).booleanCheck();
                if (emitted) left.add(member);
                if (until.apply(at).booleanCheck()) {
                    if (!emitted) left.add(member);
                } else next.add(member);
            }
            members = next.isEmpty()
                    ? List.of()
                    : start_(objs(next)).addInsts(code).apply(noobj()).stream()
                    .filter(m -> !m.isNoObj())
                    .toList();
        }
        return objs(left);
    }

    /**
     * the mean of a bag: each member weighs its coefficient, as count() counts it (Marko, 2026-11-22: "that's bad").
     * {1,1,2} is {{2}1,2}, whose mean is 4/3, never the 1.5 of its two distinct members. AN ENDLESS MEMBER OUTWEIGHS
     * THE REST (Marko, 2026-12-29): its copies grow without bound, so the mean tends to its value, and
     * {1,2,35,{*}10}.mean() is 10; endless members, the same infinity, weigh alike. an empty bag's mean is noobj
     * (Marko, 2026-11-22: mean has no seed, so nothing has no mean): a sharded mean's emptied lane runs mean() inside
     * its lift and must vanish in the merge, where a zero-division fail would fail the branch. so the range is real{?},
     * and the reducer form is declared, which the range alone no longer shows.
     */
    private static Obj mean(final Obj lhs, final java.util.function.ToDoubleFunction<Obj> value) {
        final List<Obj> members = lhs.stream().toList();
        // endless as cInt#bound reads it: a named upper bound is no infinity, and refuses there as unstated
        final List<Obj> endless = members.stream().filter(member -> null == member.c().max() && null == member.c().maxName()).toList();
        double sum = 0.0;
        long copies = 0L;
        for (final Obj member : endless.isEmpty() ? members : endless) {
            final long weight = endless.isEmpty() ? member.c().bound() : 1L;
            sum += weight * value.applyAsDouble(member);
            copies += weight;
        }
        return 0L == copies ? noobj() : real(sum / copies);
    }

    /**
     * a str's copies in the str sum, end to end, as many as the typer's unfold for strs admits (Typer.UNFOLD_STR). a str
     * has no inverse, so an anti-copy, which a bag of strs keeps when its total is still a count ({'b','c',{-1}'a'}),
     * refuses first, and so do copies whose length together is past a str's, which String.repeat would throw as an Error
     * no step catches.
     */
    private static String repeated(final Obj str) {
        final long copies = str.c().bound();
        if (copies < 0L)
            throw MTronException.of("the sum of a str stream counts %s copies of %s: a str has no inverse", copies, str);
        Typer.Helper.unfolds(Typer.UNFOLD_STR, copies);
        if (copies > Integer.MAX_VALUE / Math.max(1, str.strValue().length()))
            throw MTronException.of("the sum of a str stream counts %s copies of %s: more than a str holds", copies, str);
        return str.strValue().repeat((int) copies);
    }

    /**
     * the order sup and inf bound in: the arg's projection when given, as order's, else the members themselves, with
     * ties broken by each member's written form. a tie must not fall to whichever member came first, as a bag has no
     * first and both folds declare commutative: {@code {[a=>1,b=>1],[a=>1,b=>2]}.sup(_>>a)} answers the same member
     * written either way round.
     */
    private static Comparator<Obj> bound(final Inst inst) {
        final Comparator<Obj> cmp = inst.arg(0).isNoObj()
                ? CommonUtil.ObjComparator.single()
                : CommonUtil.ObjProjectionComparator.of(inst.arg(0));
        return cmp.thenComparing(Obj::toString);
    }

    /**
     * the mean of a carrier's stream as a chain, {@code mean?real{?}<=carrier{*}()}: the lhs of that overload's equation.
     * it states its domain and range because a keyed mean binds an equation's lhs as a value tests a type, and a bare
     * {@code mean()} declares {@code #} for both, which neither a stream nor a range that admits none fits.
     */
    private static Code mean_(final fURI carrier) {
        return inst_(MInst.instB(MEAN_INST_TID.dom(carrier.maybeSome()).rng(REAL_TID.maybe()), lst()));
    }

    /**
     * mean, lifted (menu entry J, algebraic aggregates): {@code ℓ·mean}, where the lift {@code ℓ} summarizes a part as
     * its mean weighted by its count, {@code {n}m}. the split gathers the whole part ({@code ?<=carrier{*}}), the count
     * becomes the coefficient, and the mean is what the projection keeps. the weighted mean of the summaries is the mean
     * of the whole, and the lift is itself a self-combining fold (two summaries lift to the summary of their union), so
     * mean declares {@code mean ↦ ℓ·mean} and a sharded mean ships the summaries home (Law.Helper#lifted).
     */
    private static Code liftedMean(final fURI carrier) {
        return inst_(MInst.instB(
                SPLIT_INST_TID.dom(carrier.maybeSome()),
                lst(lst(MInst.instB(MEAN_INST_TID, lst()), count_().tryToInst()))))
                .cc_(id_().rshift_(jnt(1)))
                .rshift_(jnt(0))
                .addInst(MInst.instB(MEAN_INST_TID, lst()));
    }
}
