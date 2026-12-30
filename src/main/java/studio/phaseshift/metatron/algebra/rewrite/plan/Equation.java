/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */


package studio.phaseshift.metatron.algebra.rewrite.plan;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.List;
import java.util.stream.Collectors;

import static studio.phaseshift.metatron.Tokens.HOP;
import static studio.phaseshift.metatron.Tokens.LOCAL;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;

/**
 * THE EQUATION A PLAN REALIZES (Marko, 2026-11-30), in unicode: the term a code answers, read off its instructions. A
 * read of one place's part is that part, {@code Δ₁g}, indexed by the name the network calls the place, and a read by
 * address, or of several places' parts, is the whole, {@code g}. A read counts as its uri counts
 * (Processor.Helper.read), so a counted read writes its count: {@code 2b}, {@code 2b+c}, {@code 6b+3c} (its copies folded into its
 * address's points as the parser lays it), and
 * {@code b−c} for a negative point. A traversal join is {@code ·} and a sum {@code Σ}. A
 * layout's lanes are summed over the places, {@code Σₚ}, when they differ only in their place (a lane's own part is
 * its {@code Δₚ}), else written out place by place, and a lone lane is its place's term. The input a lane joins is the
 * layout's: a branch copies it whole, a partition keyed by a traversal's tail sends each place the traversals that end at its
 * vertices ({@code x·Δₚ}), and any other partition deals each place its share ({@code xₚ}). The sum after a layout
 * is the fold that recombines its lanes at home. A step keeps its coefficients as the span-and-point article writes
 * them: a run of mult is its argument's power ({@code {n}mult(g)} is {@code ·gⁿ}, a range {@code {m,n}} the sum
 * {@code ·g^[m,n]}, {@code {*}} the star {@code ·g*}), and its point counts the factor ({@code c·gⁿ}). An instruction
 * with no symbol, or any other step with a coefficient, is written by its name as mtron writes it
 * ({@code {n}a{c}(…)}), so an equation never fails, it only grows less symbolic.
 */
public final class Equation {

    private static final String SUBSCRIPTS = "₀₁₂₃₄₅₆₇₈₉";
    private static final String SUPERSCRIPTS = "⁰¹²³⁴⁵⁶⁷⁸⁹";

    private Equation() {
    }

    /**
     * The term a code answers; empty when it cannot be read.
     */
    public static String of(final Code code) {
        try {
            return chain(code.insts(), "", "ₚ", null);
        } catch (final RuntimeException e) {
            return "";
        }
    }

    /**
     * A chain from {@code in}, inside a lane at the place {@code here} (none outside every lane), whose own part is
     * written {@code Δ} with the index {@code p}.
     */
    private static String chain(final List<Inst> insts, final String in, final String p, final String here) {
        String term = in;
        for (int i = 0; i < insts.size(); i++) {
            final Inst inst = insts.get(i);
            final fURI op = inst.tid().basePath();
            if (BRANCH_INST_TID.equals(op) || PARTITION_INST_TID.equals(op)) {
                final boolean folded = i + 1 < insts.size() && SUM_INST_TID.equals(insts.get(i + 1).tid().basePath());
                term = layout(inst, term, folded);
                if (folded)
                    i++;
            } else
                term = step(inst, term, p, here);
        }
        return term;
    }

    private static String step(final Inst inst, final String in, final String p, final String here) {
        final fURI op = inst.tid().basePath();
        // the first argument as written: a keyed one's value is read direct, as Inst.arg(0) would evaluate a pointer
        final Obj arg = inst.args().isEmpty() ? null : inst.args().isRec()
                ? Inst.Helper.arguments(inst).findFirst().map(first -> first.asRel().secondDirect()).orElse(null)
                : inst.arg(0);
        final cInt point = inst.tid().p();
        final cInt span = inst.tid().s();
        final boolean pointed = null != point && !point.isOne();
        final boolean spanned = null != span && !span.isOne();
        // {n}a{c} is c·aⁿ, and a run of a·g is a·gⁿ: the point and the span sit on mult's argument
        if (MULT_INST_TID.equals(op) && null != arg) {
            final String c = !pointed ? "" : count(point);
            final String factor = group(term(arg, p, here));
            // a point before a number is grouped from it: 3(5), not 35
            return group(in) + "·" + c + (pointed && !factor.isEmpty() && Character.isDigit(factor.charAt(0)) ? "(" + factor + ")" : factor)
                    + (spanned ? power(span) : "");
        }
        // any other step with a coefficient is written by its name, as mtron writes it: {n}a{c}(…)
        if (!pointed && !spanned) {
            if ((FROM_INST_TID.equals(op) || PURE_FROM_INST_TID.equals(op)) && null != arg && arg.isUri()) {
                // a read counts as its uri counts (Processor.Helper.read): a term by the point that counts it, a negative
                // one written as a difference, and the whole by the copies, grouped where a count is already written
                final List<fURI> terms = arg.uriValue().branches().toList();
                final List<String> written = terms.stream().map(term -> {
                    final cInt c = Processor.Helper.counts(term.p()) ? term.p() : cInt.ONE();
                    final String name = term.p(cInt.ONE()).qLess().name();
                    return c.isNeg() ? "−" + count(c.neg()) + name : count(c) + name;
                }).distinct().toList();
                final String whole = written.stream().reduce((a, b) -> a + (b.startsWith("−") ? b : "+" + b)).orElse("");
                final String copies = count(arg.c());
                if (1 < terms.size())
                    return copies.isEmpty() ? whole : copies + "(" + whole + ")";
                final String at = terms.getFirst().hasHost() ? place(terms.getFirst()) : null;
                final String one = null != at ? "Δ" + (at.equals(here) ? p : subscript(at)) + whole
                        : "0".equals(terms.getFirst().q(HOP)) ? "Δ" + p + whole : whole;
                final boolean counted = !whole.equals(terms.getFirst().p(cInt.ONE()).qLess().name());
                return copies.isEmpty() ? one : copies + (counted ? "(" + one + ")" : one);
            }
            if (START_INST_TID.equals(op) && null != arg)
                return term(arg, p, here);
            if (PLUS_INST_TID.equals(op) && null != arg)
                return in + "+" + term(arg, p, here);
            if (SUM_INST_TID.equals(op))
                return "Σ(" + in + ")";
            if (PROD_INST_TID.equals(op))
                return "Π(" + in + ")";
        }
        // Resolution can fill an omitted positional argument with noobj.
        final boolean omitted = inst.args().isLst() && 1 == inst.args().count() && arg.isNoObj();
        // the arguments as written: an equation states a pointer argument and evaluates none (Inst.Helper.arguments)
        final String args = omitted ? "" : Inst.Helper.arguments(inst).map(a -> term(a, p, here)).collect(Collectors.joining(","));
        return (in.isEmpty() ? "" : group(in) + ".") + (spanned ? "{" + span + "}" : "") + op.name()
                + (pointed ? "{" + point + "}" : "") + "(" + args + ")";
    }

    /**
     * A span as the article writes it: an exact run {@code {n}} is the power {@code aⁿ}, {@code {*}} the star
     * {@code a*}, {@code {+}} the plus {@code a⁺}, and any other range {@code {m,n}} the sum {@code a^[m,n]} (an open
     * end {@code ∞)}).
     */
    private static String power(final cInt span) {
        if (span.isVariable())
            return "^[" + span + "]";
        if (span.isExact())
            return span.toString().chars().mapToObj(c -> String.valueOf('-' == c ? '⁻' : SUPERSCRIPTS.charAt(c - '0'))).collect(Collectors.joining());
        return span.isMaybeSome() ? "*" : span.isSome() ? "⁺" : "^" + range(span);
    }

    /**
     * A count as the equation writes it before what it counts: nothing for one, {@code 2}, or a range {@code [0,1]}.
     */
    private static String count(final cInt c) {
        return c.isOne() ? "" : c.isExact() || c.isVariable() ? c.toString() : range(c);
    }

    /**
     * A range of a coefficient, {@code [m,n]}, an open end written {@code ∞)}.
     */
    private static String range(final cInt range) {
        return (null == range.min() ? "(-∞" : "[" + range.min()) + "," + (null == range.max() ? "∞)" : range.max() + "]");
    }

    private static String term(final Obj obj, final String p, final String here) {
        if (obj.isCall() && !obj.isNoObj())
            return chain(obj.asCall().insts(), "", p, here);
        // a keyed argument is its key and its term, a domain that is itself a rel wrapped, as => reads to the right
        if (obj.isRel()) {
            final Obj domain = obj.asRel().jvm().get0();
            return (domain.isRel() ? "(" + term(domain, p, here) + ")" : term(domain, p, here)) + "=>"
                    + term(obj.asRel().jvm().get1(), p, here);
        }
        // a type is named, as the console names an argument's type
        if (obj.isType())
            return (null == obj.vid() ? obj.tid() : obj.vid()).small() + "::T";
        // any other term is written as mtron writes it
        return ObjmtronSerializer.single().write(obj);
    }

    /**
     * A layout's lanes from {@code in}, and the sum after it ({@code folded}) recombining them at home: summed over
     * the places when the lanes differ only in their place, else written out place by place. A lone lane's fold sums
     * what it answers, which is that answer when the lane sums itself.
     */
    private static String layout(final Inst layout, final String in, final boolean folded) {
        final List<BranchInst.Lane> lanes = BranchInst.lanes(layout);
        if (lanes.isEmpty())
            return (in.isEmpty() ? "" : group(in) + ".") + layout.tid().basePath().name() + "(…)";
        final boolean partition = PARTITION_INST_TID.equals(layout.tid().basePath());
        final boolean byTail = partition && layout.args().<Obj>elements().anyMatch(route -> route.isRel()
                && route.asRel().first().isCall() && !route.asRel().first().asCall().insts().isEmpty()
                && RSHIFT_INST_TID.equals(route.asRel().first().asCall().insts().getFirst().tid().basePath()));
        // a layout inside a layout's input sums over another index
        final String p = in.contains("ₚ") ? "ₖ" : "ₚ";
        final List<String> placed = lanes.stream()
                .map(lane -> lane(lane.program(), in, partition, byTail, subscript(place(lane.place())), place(lane.place()))).toList();
        if (1 == lanes.size()) {
            final List<Inst> program = lanes.getFirst().program();
            final boolean summed = !program.isEmpty() && SUM_INST_TID.equals(program.getLast().tid().basePath());
            return folded && !summed ? "Σ(" + placed.getFirst() + ")" : placed.getFirst();
        }
        final List<String> indexed = lanes.stream()
                .map(lane -> lane(lane.program(), in, partition, byTail, p, place(lane.place()))).toList();
        return 1 == indexed.stream().distinct().count() ? "Σ" + p + " " + indexed.getFirst() : String.join(" + ", placed);
    }

    private static String lane(final List<Inst> insts, final String in, final boolean partition, final boolean byTail,
                               final String p, final String here) {
        final fURI head = insts.isEmpty() ? null : insts.getFirst().tid().basePath();
        final boolean seeded = FROM_INST_TID.equals(head) || PURE_FROM_INST_TID.equals(head) || START_INST_TID.equals(head);
        final String input = seeded || in.isEmpty() ? "" : !partition ? in : byTail ? group(in) + "·Δ" + p : group(in) + p;
        return chain(insts, input, p, here);
    }

    /**
     * A place by the name the network calls it, as the topology draws it ({@code //1}): an address with no host, or a
     * lane with no place, is home.
     */
    private static String place(final fURI address) {
        final fURI written = null == address ? null : address.resolve().qLess();
        return null == written || !written.hasHost() ? "//" + LOCAL : Network.Helper.placeName(Machine.current().network(), written);
    }

    /**
     * A place's index: its name in subscript digits, or written {@code _{name}} when it is not a number.
     */
    private static String subscript(final String place) {
        final String name = place.substring(2);
        return name.matches("[0-9]+")
                ? name.chars().mapToObj(c -> String.valueOf(SUBSCRIPTS.charAt(c - '0'))).collect(Collectors.joining())
                : "_{" + name + "}";
    }

    private static String group(final String term) {
        return term.isEmpty() || !(term.contains("·") || term.contains("+") || term.contains(" ") || term.startsWith("Δ")) ? term : "(" + term + ")";
    }
}
