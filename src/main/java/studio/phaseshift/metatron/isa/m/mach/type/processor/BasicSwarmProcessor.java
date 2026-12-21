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
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.COMP;
import static studio.phaseshift.metatron.Tokens.PROC;
import static studio.phaseshift.metatron.Tokens.PROFILE;
import static studio.phaseshift.metatron.Tokens.TRACER;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ANALYZER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_SWARM_PROCESSOR_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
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
    private static final Obj PROFILE_KEY = uri(PROFILE);
    /**
     * held while a thread looks up the analyzer a profile's uri keeps ({@link #profile}): one lookup at a time
     */
    private final ReentrantLock lookingUp = new ReentrantLock();
    /**
     * the profile setting last looked up and the analyzer kept at its uri, while the setting is the one written
     */
    private volatile Kept kept;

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

    /** Mint a swarm computer for {@code code}, under the processor's profile ({@code minted}). */
    @Override
    public BasicSwarmComputer apply(final Code code) {
        return this.minted(() -> BasicSwarmComputer.of(code));
    }

    /**
     * Mint the computer the plan names. A PROFILE KEEPS THE PLAN (Marko, 2026-12-20): every computer records its steps
     * into the run's profile ({@link Processor.Helper}), so a raw chain minted under a profile is still a raw computer.
     */
    @Override
    public Computer apply(final Code code, final ComputerPlan plan) {
        if (plan == ComputerPlan.SWARM)
            return this.apply(code);
        return this.minted(() -> plan == ComputerPlan.RAW ? RawComputer.of(code) : SingleComputer.of(code));
    }

    /**
     * Mint a computer. A PROCESSOR THAT PROFILES, its analyzer's {@code profile} naming a uri, mints every evaluation
     * under the one analyzer kept there (Marko, 2026-12-18: "if the profile has a uri, it writes its analyzer to that
     * uri"), so a run's profile is read at the address its user named. With no {@code profile} it profiles nothing, and
     * either way the processor's own analyzer keeps the machine's totals. An evaluation already profiled is left to its
     * profile (a {@code profile()} times its runs into an analyzer of its own; a nested evaluation records into its
     * run's).
     */
    private <C extends Computer> C minted(final Supplier<C> mint) {
        final Analyzer profile = null == Analyzer.PROFILE.get() ? this.profile() : null;
        if (null == profile)
            return mint.get();
        Analyzer.PROFILE.set(profile);
        try {
            return mint.get();
        } finally {
            Analyzer.PROFILE.remove();
        }
    }

    /**
     * THE ANALYZER AN EVALUATION MINTED NOW IS PROFILED INTO: the one kept at the profile's uri, or none. A uri that holds
     * nothing has an analyzer minted and written there. The address claims it, so the computers that record into it
     * never hold it at {@code ~::proc/comp/<n>/analyzer}. The lookup is remembered until the setting is written again,
     * so writing the uri again looks it up again: it resumes what is kept there, or fills a uri emptied since. A uri
     * that holds other data, or that no space keeps the analyzer itself at, profiles nothing, and every evaluation still
     * runs, among them the one that turns the profile off. One thread looks up at a time; an evaluation minted while
     * one does (another thread's, or one the lookup runs itself, a route or an auto entry) is no part of the run.
     */
    private Analyzer profile() {
        // read per mint, so the map itself: the setting as it is stored, which a new write replaces
        final Obj setting = this.analyzer() instanceof Analyzer analyzer
                ? analyzer.jvm().getOrDefault(PROFILE_KEY, noobj()) : noobj();
        if (!setting.isUri()) {
            if (null != this.kept)
                this.kept = null;
            return null;
        }
        final Kept last = this.kept;
        if (null != last && last.setting() == setting)
            return last.analyzer();
        if (this.lookingUp.isHeldByCurrentThread() || !this.lookingUp.tryLock())
            return null;
        try {
            final Kept current = this.kept;
            if (null != current && current.setting() == setting)
                return current.analyzer();
            final Kept looked = new Kept(setting, this.keptAt(setting.uriValue()));
            this.kept = looked;
            return looked.analyzer();
        } finally {
            this.lookingUp.unlock();
        }
    }

    /**
     * the analyzer kept at {@code at}, minted and written there when it holds nothing, or null, with a warning, when it
     * holds other data or reads back anything but the one analyzer written (a space that keeps a copy, or none)
     */
    private Analyzer keptAt(final fURI at) {
        try {
            final Obj held = Machine.read(at);
            if (!held.isNoObj() && !(held instanceof Analyzer)) {
                this.logger().warn("profile %s holds data that is no analyzer, so it profiles nothing", at);
                return null;
            }
            final Analyzer analyzer = held instanceof Analyzer stored ? stored : new BasicAnalyzer();
            analyzer.claim(at);
            if (analyzer != held)
                Machine.write(at, analyzer);
            if (Machine.read(at) == analyzer)
                return analyzer;
            this.logger().warn("profile %s keeps no analyzer", at);
        } catch (final RuntimeException e) {
            this.logger().warn("profile %s keeps no analyzer: %s", at, e.getMessage());
        }
        return null;
    }

    /**
     * the profile setting a lookup was made for and the analyzer kept at its uri, or none when the uri keeps none
     */
    private record Kept(Obj setting, Analyzer analyzer) {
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
