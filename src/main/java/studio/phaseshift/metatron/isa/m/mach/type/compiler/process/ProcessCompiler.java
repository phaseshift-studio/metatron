/*
 * metatron: a ring-oriented distributed virtual machine and language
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import studio.phaseshift.metatron.algebra.rewrite.plan.SumExecution;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.ReplicaHistory;
import java.util.function.Supplier;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;

import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * The compiler's process axis — a schedule over four atomic, overridable stages, each a machine
 * component ({@code parser::T}, {@code rewriter::T}, {@code resolver::T}, {@code typer::T}):
 * <ul>
 *   <li>{@link #parser()} — source text to obj, and the identity for anything that is not a str, so a
 *       compiler accepts a program's text or its parsed obj alike. This is the language boundary: a parser
 *       emitting mtron code is another language hosted on metatron;</li>
 *   <li>{@link #rewriter()} — fixpoint over the rewrite rules;</li>
 *   <li>{@link #resolver()} — threads the type, resolving one inst at a time through its two sub-stages,
 *       the {@code selector} and the {@code binder};</li>
 *   <li>{@link #typer()} — the runtime type assertions.</li>
 * </ul>
 * The stages are the rec entries themselves, never Java-side fallbacks: a write under
 * {@code ~::compiler/process/<stage>} replaces one in place and mtron reads it back.
 */
public interface ProcessCompiler extends Compiler.Branch, Compiler.Stage<Code> {

    fURI CODE_COUNT = f(PROCESS).extend(CODE).extend(COUNT);
    fURI INST_COUNT = f(PROCESS).extend(INST).extend(COUNT);
    fURI INST_PER_CODE = f(PROCESS).extend("inst_per_code");
    /** a program's text answered with the code it compiled to before, and a code kept for its text */
    fURI CACHE_HIT = f(PROCESS).extend(CACHE).extend("hit");
    fURI CACHE_KEPT = f(PROCESS).extend(CACHE).extend("kept");

    // ======================== schedule ========================

    /**
     * The default schedule — {@code parse → rewrite → resolve → type}. Override to re-order, repeat,
     * or interleave the stages; a compiler is the composition, the stages are the vocabulary.
     * <p>
     * The {@code code::T} assertion this schedule used to open with is not lost, it moved: the parse
     * stage now owns the access point and is contractually code-producing ({@link Parser#apply}), so a
     * program handed in as text is accepted where it was previously a type error, and malformed text
     * is reported by the parser as a statement about the source instead of failing a check about the
     * obj that came in.
     */
    @Override
    default Code apply(final Obj source) {
        final Report report = Report.current();
        final Analyzer analyzer = this.activeAnalyzer();
        // A PROGRAM'S TEXT COMPILED AGAIN, WHERE NOTHING IT WAS COMPILED FROM HAS CHANGED, IS THE CODE IT COMPILED TO
        // (Cache), when no report asks for the stages. A reply read (Obj.Helper.SELF_VID bound) takes each value as the far
        // side built it, where a compile here builds and saves it, so it is compiled as it comes
        final Cache cache = report == Report.NoopReport.INSTANCE && source.isStr() && !Obj.Helper.SELF_VID.isBound()
                && this.atDirect(CACHE) instanceof Cache codes ? codes : null;
        final Cache.Version before = null == cache ? null : Cache.Version.of(this);
        if (null != cache) {
            final Code kept = cache.get(source.strValue(), before);
            if (null != kept) {
                Analyzer.Helper.incr(analyzer, CACHE_HIT, 1L);
                return kept;
            }
        }
        // a compile inside another touches state for it too, so either touching it counts against both, and so does
        // typing a read where the machine stands
        final AtomicBoolean touched = Cache.TOUCHED.isBound() ? Cache.TOUCHED.get() : new AtomicBoolean();
        final AtomicBoolean here = Cache.HERE.isBound() ? Cache.HERE.get() : new AtomicBoolean();
        ScopedValue.Carrier compiling = ScopedValue.where(Cache.TOUCHED, touched).where(Cache.HERE, here);
        // A COMPILE THAT READS NO DATA (data => false; Marko, 2026-12-27): its reads of data answer nothing, so it plans
        // nothing against data and types nothing by reading a value (Cache.NO_DATA); the run plans, compiling it again
        final Obj data = this.atDirect(DATA);
        if (data.isBool() && !data.boolValue())
            compiling = compiling.where(Cache.NO_DATA, Boolean.TRUE);
        return compiling.call(() -> {
            final Code parsed = Parser.Helper.toCode(stage(analyzer, "parse", () -> this.parser().apply(source, report)));
            final boolean sum = SumExecution.matches(parsed);
            if (sum && Compiler.current().decider().policy().isUri()) {
                final Report run = report == Report.NoopReport.INSTANCE ? new Report() : report;
                final Rec previous = run.selection();
                final Code compiled = run.within(() -> this.compile(parsed, run, analyzer));
                final Rec selected = run.selection();
                final Obj probe = selected.atDirect(ReplicaHistory.PROBE);
                if (selected != previous && probe.isUri())
                    return compiled.tid(compiled.tid().q(ReplicaHistory.PROBE, probe.uriValue().toString()));
                return compiled;
            }
            final Code compiled = this.compile(parsed, report, analyzer);
            // a sum compiled with no decider policy is never kept: a policy set later (Decider.policy edits its rec in
            // place) decides it
            if (null != cache && !sum && !touched.get() && !compiled.isFail() && Cache.keepable(compiled)
                    && cache.put(source.strValue(), compiled, here.get(), before, Cache.Version.of(this)))
                Analyzer.Helper.incr(analyzer, CACHE_KEPT, 1L);
            return compiled;
        });
    }

    /** Select the execution model after the code has been resolved and typed. */
    default ComputerPlan plan(final Code compiled) {
        return ComputerPlan.select(compiled);
    }

    /** Compile an open argument against the type its caller supplies. */
    default Code prepareArgument(final Code source, final Obj input) {
        final Code rewritten = this.rewriter().apply(MCode.code(new ArrayList<>(source.codeValue())));
        return this.typer().apply(this.resolver().apply(input.type(), rewritten));
    }

    private Code compile(final Code parsed, final Report report, final Analyzer analyzer) {
        final Rewriter rewriter = this.rewriter();
        final Code rewritten;
        if (null == analyzer && !Rewriter.Helper.ANALYZER.isBound()) {
            rewritten = rewriter.apply(parsed, report);
        } else {
            final List<Inst> input = null == analyzer ? List.of() : List.copyOf(parsed.insts());
            rewritten = ScopedValue.where(Rewriter.Helper.ANALYZER, analyzer).call(() -> stage(analyzer, "rewrite", () -> rewriter.apply(parsed, report)));
            if (null != analyzer) {
                analyzer.incr(CODE_COUNT, 1);
                analyzer.incr(INST_COUNT, input.size());
                analyzer.mean(INST_PER_CODE, input.size());
                if (!input.equals(rewritten.insts()))
                    analyzer.incr(f(PROCESS).extend(REWRITER).extend(rewriter.tid().name()).extend(COUNT), 1);
            }
        }
        final Code resolved = stage(analyzer, "resolve", () -> this.resolver().apply(rewritten, report));
        return stage(analyzer, "type", () -> this.typer().apply(resolved, report));
    }

    static <T extends Obj> T observe(final String stage, final Obj source, final Report report, final Supplier<T> operation) {
        final Obj input = snapshot(source);
        final T result = operation.get();
        final Obj output = snapshot(result);
        final Rec data = rec();
        if (input.isObjCall()) data.jvm().put(uri("input_insts"), jnt(input.asCall().insts().size()));
        if (output.isObjCall()) data.jvm().put(uri("output_insts"), jnt(output.asCall().insts().size()));
        report.record(PROCESS, stage, input, output, data);
        return result;
    }

    // A rewrite may replace the instruction list on its input in place.
    private static Obj snapshot(final Obj value) {
        return value.isCode() ? value.clone().self(List.copyOf(value.asCode().insts()), value.tid(), value.vid()) : value;
    }

    private static <T extends Obj> T stage(final Analyzer analyzer, final String name, final Supplier<T> operation) {
        if (null == analyzer) return operation.get();
        final T result;
        try {
            result = operation.get();
        } catch (final RuntimeException failure) {
            analyzer.incr(f(PROCESS).extend(name).extend("fail"), 1);
            throw failure;
        }
        if (result.isUncaughtFail()) analyzer.incr(f(PROCESS).extend(name).extend("fail"), 1);
        return result;
    }

    // ======================== stage components ========================

    /**
     * @return the parse stage component ({@code parser::T}) — {@code mtron_parser::T}, the only
     * parser metatron ships
     */
    default Parser parser() {
        return this.atDirect(PARSER).as();
    }

    /**
     * @return the rewriter stage component ({@code rewriter::T}) — fixpoint_rewriter::T by default
     */
    default Rewriter rewriter() {
        return this.atDirect(REWRITER).as();
    }

    /**
     * @return the resolver stage component ({@code resolver::T}) — scoring_resolver::T by default
     */
    default Resolver resolver() {
        return this.atDirect(RESOLVER).as();
    }

    /**
     * @return the typer stage component ({@code typer::T}) — the rec entry, which CARRIES THE STATE
     * ({@code ::compiler/process/typer/check})
     */
    default Typer typer() {
        return this.atDirect(TYPER).as();
    }
}
