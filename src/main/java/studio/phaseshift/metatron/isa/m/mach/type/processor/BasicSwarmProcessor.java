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
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ComputerPlan;
import studio.phaseshift.metatron.isa.m.mach.type.processor.tracer.BasicTracer;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.FIFORec;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import static studio.phaseshift.metatron.Tokens.COMP;
import static studio.phaseshift.metatron.Tokens.PROC;
import static studio.phaseshift.metatron.Tokens.PROFILE;
import static studio.phaseshift.metatron.Tokens.TRACER;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ANALYZER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SWARM_PROCESSOR_TID;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * BasicSwarmProcessor — the machine component that instantiates and indexes computers.
 * {@link #apply(Code)} creates a swarm computer. A compiler execution plan can select a linear computer.
 * The computers index lives in
 * the Rec jvm map under {@code computer}, keyed by each computer's number: a computer is written at
 * {@code ~::proc/comp/<n>} when it is minted, and that write is the indexing. The index is a bounded history
 * ({@link FIFORec}): every running computer and the newest {@link #HISTORY} of the rest.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BasicSwarmProcessor extends Component.Base implements Processor {

    /**
     * how many computers that are not running the index keeps (Marko, 2026-11-25): every running one stays, and past
     * these the eldest of the rest is dropped, its fails and its profile with it. A computer minted and not yet started
     * is not running, so it counts among the rest
     */
    public static final int HISTORY = 100;
    private static final Predicate<Obj> RUNNING = obj -> obj instanceof AbstractComputer computer && computer.isRunning();

    public BasicSwarmProcessor(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
        // A CONSTRUCTED PROCESSOR IS NEW, whatever rec it is built from: a template, or the shallow copy of the processor
        // a pushed machine descends from (Machine.push). It has minted no computer and filed no fail, so its index and
        // its fail stack are its own. The index is a bounded history, so a long-lived machine's evaluations stop piling up
        this.jvm().put(uri(COMP), new FIFORec(HISTORY, RUNNING));
        this.jvm().remove(uri("fail"));
        // its diagnostics, as a compiler carries its typer: a COPY of the tracer it is handed, else the boot default.
        // A copy, because the trace points are a rec a nested write rewrites in place: shared, a change on one side
        // would reach the other
        final Obj tracer = this.jvm().get(uri(TRACER));
        this.jvm().put(uri(TRACER), null == tracer ? new BasicTracer() : Obj.Helper.deepClone(tracer));
        // ... and its statistics (see Analyzer): new meters under the settings of the analyzer it is handed
        this.jvm().put(Analyzer.KEY, new BasicAnalyzer(this.jvm().get(Analyzer.KEY) instanceof Analyzer settings
                ? new LinkedHashMap<>(settings.jvm()) : mutableMap(), MACH_ANALYZER_TID, null, PROC));
    }

    public static BasicSwarmProcessor processor(final Map<Obj, Obj> state, final fURI tid, final fURI vid) {
        return new BasicSwarmProcessor(new LinkedHashMap<>(state), tid, vid);
    }

    public static BasicSwarmProcessor of() {
        return new BasicSwarmProcessor(new LinkedHashMap<>(), MACH_SWARM_PROCESSOR_TID, Machine.Helper.part(Machine.current().vid(), PROC));
    }

    /**
     * Mint a computer for {@code code}. A PROCESSOR THAT PROFILES (its analyzer's {@code profile => true}; switched off,
     * it has no analyzer and profiles nothing) mints each evaluation under an analyzer of the evaluation's own, which its
     * computer claims: the evaluation's profile is at {@code ~::proc/comp/<n>/analyzer}, beside its code and its
     * fails, and the processor's own analyzer keeps the machine's totals. An evaluation already profiled is left to its
     * profile (a {@code profile()} times its runs into an analyzer of its own; a nested evaluation records into its run's).
     */
    @Override
    public BasicSwarmComputer apply(final Code code) {
        if (null == Analyzer.PROFILE.get() && this.analyzer() instanceof Analyzer analyzer
                && analyzer.atDirect(uri(PROFILE)).orElse(BOOL_FALSE).boolValue()) {
            Analyzer.PROFILE.set(new BasicAnalyzer());
            try {
                return BasicSwarmComputer.of(code);
            } finally {
                Analyzer.PROFILE.remove();
            }
        }
        return BasicSwarmComputer.of(code);
    }

    @Override
    public Computer apply(final Code code, final ComputerPlan plan) {
        // The profiled loop records the existing per-monad and per-instruction probes.
        if (plan == ComputerPlan.SWARM || null != Analyzer.PROFILE.get()
                || this.analyzer() instanceof Analyzer analyzer && analyzer.atDirect(uri(PROFILE)).orElse(BOOL_FALSE).boolValue())
            return this.apply(code);
        return plan == ComputerPlan.RAW ? RawComputer.of(code) : SingleComputer.of(code);
    }

    @Override
    public Rec computers() {
        return this.at(uri(COMP)).orElse(rec()).asRec();
    }

    @Override
    public void close() {
        this.computers().values().forEach(obj -> {
            if (obj instanceof Computer computer)
                computer.stop();
        });
        this.at(uri(COMP), new FIFORec(HISTORY, RUNNING), MUTABLE);
    }
}
