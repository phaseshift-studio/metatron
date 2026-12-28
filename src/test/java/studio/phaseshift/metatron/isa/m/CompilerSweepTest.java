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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * THE COMPILER SWEEP (Marko, 2026-12-02: a test suite that "parameter sweeps" the compiler space, so the code does not
 * drift). An expression answers the same whichever equivalent form the compiler is handed, so a case is never written
 * with its answer: it is evaluated in several forms, and every form is held to the reference's outcome, a fail to a fail
 * and a hang to a hang. The forms are the four ways the 2026-12-02 resolution bugs hid:
 * <ol>
 *   <li>WHERE THE VALUES COME FROM: the literal, or a read of the same values ({@code *</usr/sweep/v>}), whenever
 *       something reaches the fold: a read is typed by what it reads, so over nothing it folds as an untyped fold
 *       does, to int's seed (Marko declined answering nothing there, 2026-12-02);</li>
 *   <li>THE TYPER: its boot default, or every check off;</li>
 *   <li>THE MACHINE: here, or past a move to a machine of this server's tree, before the step or between the step and
 *       the fold, so the tail compiles where it is received from the types it ships with;</li>
 *   <li>A STATED TYPE: the fold's dom written as the stream's type ({@code sum?<=real{*}()}), which the compiler infers
 *       anyway.</li>
 * </ol>
 * A fold over nothing answers its own type's seed besides (Marko, 2026-11-22): a sum 0, 0.0, [=>] or the lst ring's
 * zero [noobj] (Marko, 2026-11-25), a prod 1, 1.0 or the empty word [,], a count 0, a mean of numbers nothing, and a
 * sup or an inf nothing. A case is a value kind x a stream structure (one obj or several) x the step before the fold x the
 * fold. Every evaluation runs on a thread of its own and is stopped past its time, so a hang is a finding rather than a
 * stalled run, and a failing case names every form that answered otherwise, each an mtron line.
 */
public class CompilerSweepTest extends AbstractMetatronTest {

    /**
     * A value kind: its type, three members (the first alone is the one-obj structure), the argument a plus takes, and a
     * predicate that keeps some members, null where the kind orders nothing.
     */
    public record Kind(String type, List<String> members, String arg, String keeps) {
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("int", List.of("1", "2", "4"), "1", "gt(1)"),
            new Kind("real", List.of("1.5", "2.5", "4.0"), "1.0", "gt(2.0)"),
            new Kind("str", List.of("'a'", "'bb'", "'ccc'"), "'z'", null),
            new Kind("rec", List.of("[a=>1]", "[b=>2]", "[c=>3]"), "[z=>9]", null),
            new Kind("lst", List.of("[1,2]", "[3]", "[4,5]"), "[9]", null),
            new Kind("uri", List.of("<a>", "<b>", "<c>"), "<z>", null));

    private static final List<String> FOLDS = List.of("sum", "prod", "count", "mean", "sup", "inf");

    /**
     * The machine a moved form is received in, a child of this server's root.
     */
    private static final fURI MOVED_TO = f("~::sweep_m::");

    /**
     * The seed a fold over nothing answers, where it is ruled (Marko, 2026-11-22; lst's, 2026-11-25), by fold and kind,
     * or by fold alone: a mean is a number's, so a mean of another kind has none.
     */
    private static final Map<String, String> SEEDS = Map.ofEntries(
            Map.entry("count", "0"), Map.entry("sup", "noobj"), Map.entry("inf", "noobj"),
            Map.entry("mean/int", "noobj"), Map.entry("mean/real", "noobj"),
            Map.entry("sum/int", "0"), Map.entry("sum/real", "0.0"), Map.entry("sum/rec", "[=>]"), Map.entry("sum/lst", "[noobj]"),
            Map.entry("prod/int", "1"), Map.entry("prod/real", "1.0"), Map.entry("prod/lst", "[,]"));

    /**
     * One case: a kind, a stream structure, the step before the fold ({@code ""} for none), and the fold.
     */
    public record Case(Kind kind, boolean one, String step, String fold) {

        public String values() {
            return this.one ? this.kind.members().getFirst() : "{" + String.join(",", this.kind.members()) + "}";
        }

        public String chain(final String source, final String beforeFold, final String fold) {
            return source + (this.step.isEmpty() ? "" : "." + this.step) + beforeFold + "." + fold;
        }

        @Override
        public String toString() {
            return this.chain(this.values(), "", this.fold + "()");
        }
    }

    @BeforeAll
    static void enterMovedTo() {
        final Machine root = Machine.current();
        root.push(MOVED_TO);
        Machine.current(root);
    }

    @AfterAll
    static void leaveMovedTo() {
        Machine.Helper.evalAt(MOVED_TO.asAbsolute(), () -> Machine.current().pop());
        Machine.write(f("/usr/sweep"), noobj());
    }

    /**
     * Every case. The steps a fold follows: none, a filter that keeps all and one that keeps nothing, an identity map
     * (dom {@code A{?}}), a plus whose argument is a literal, a computation and a read, a span range of plus, and for a
     * kind that orders, a filter that keeps some.
     */
    public static Stream<Case> cases() {
        return KINDS.stream().flatMap(kind -> Stream.of(false, true).flatMap(one -> Stream.concat(
                        Stream.of("", "is(true)", "is(false)", "map(_)", "plus(" + kind.arg() + ")", "plus(map(" + kind.arg() + "))",
                                  "plus(*</usr/sweep/arg>)", "{0,2}plus(" + kind.arg() + ")"),
                        Stream.ofNullable(kind.keeps()).map(keeps -> "is(" + keeps + ")"))
                .flatMap(step -> FOLDS.stream().map(fold -> new Case(kind, one, step, fold)))));
    }

    private static Obj value(final String mtron) {
        final Obj parsed = Machine.parse(mtron);
        return parsed.isCall() ? parsed.apply() : parsed;
    }

    @ParameterizedTest
    @MethodSource("cases")
    void anExpressionAnswersAlikeInEveryForm(final Case sweep) {
        // the last case's values are deleted first, so no write joins them
        Machine.write(f("/usr/sweep/v"), noobj());
        Machine.write(f("/usr/sweep/v"), value(sweep.values()));
        Machine.write(f("/usr/sweep/arg"), value(sweep.kind().arg()));
        final String code = sweep.toString();
        final Outcome reference = Outcome.of(code);
        final List<String> otherwise = new ArrayList<>();
        // A HUNG REFERENCE IS THE FINDING: its forms would hang as long, each its whole time
        if ("hang".equals(reference.failure()))
            otherwise.add("the reference hung");
        else {
            final Outcome folded = Outcome.of(sweep.values() + (sweep.step().isEmpty() ? "" : "." + sweep.step()));
            final boolean nothing = null == folded.failure() && folded.answer().isNoObj();
            final String seed = nothing ? SEEDS.getOrDefault(sweep.fold() + "/" + sweep.kind().type(), SEEDS.get(sweep.fold())) : null;
            if (null != seed && !reference.same(new Outcome(value(seed), null)))
                otherwise.add("the seed of a fold over nothing, " + seed);
            final String fold = sweep.fold() + "()";
            final List<Map.Entry<String, String>> forms = new ArrayList<>(List.of(
                    Map.entry("moved first", sweep.chain(sweep.values() + ".move(<" + MOVED_TO + ">)", "", fold)),
                    Map.entry("stated", sweep.chain(sweep.values(), "", sweep.fold() + "?<=" + sweep.kind().type() + "{*}()"))));
            if (!nothing)
                forms.add(Map.entry("read", sweep.chain("*</usr/sweep/v>", "", fold)));
            if (!sweep.step().isEmpty())
                forms.add(Map.entry("moved before the fold", sweep.chain(sweep.values(), ".move(<" + MOVED_TO + ">)", fold)));
            for (final Map.Entry<String, String> form : forms) {
                final Outcome outcome = Outcome.of(form.getValue());
                if (!outcome.same(reference))
                    otherwise.add(form.getKey() + ": " + form.getValue() + " ==> " + outcome);
            }
            final Set<fURI> checked = Typer.Helper.enabled();
            Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, false));
            try {
                final Outcome unchecked = Outcome.of(code);
                if (!unchecked.same(reference))
                    otherwise.add("checks off: " + code + " ==> " + unchecked);
            } finally {
                Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, checked.contains(flag)));
            }
        }
        checkEquality(LOG, str(""), str(otherwise.isEmpty() ? "" : code + " ==> " + reference + "\n  " + String.join("\n  ", otherwise)), true);
    }
}
