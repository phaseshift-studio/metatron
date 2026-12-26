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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Bytes;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.TypeGraph;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.BLOCK_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * THE CODES A PROCESS COMPILER COMPILED FROM TEXT (Marko, 2026-12-24: "from() typing without access, caching
 * compilations"), read at {@code ::compiler/process/cache}, each program's text to its code, the oldest dropped
 * first. A text compiled again answers its code where nothing it was compiled from has changed. A compile is kept
 * only when it touched no state outside its text ({@link #TOUCHED}): it read no data (a read typed by its address's
 * declaration, {@link Typer#type}, reads none, and an instruction set is no data), wrote nothing, and ran no type's
 * constructor, whose obj a parse builds and whose work (a dial, a mount) the code would not do again. The codes hold
 * while the machine compiles as it did, which its
 * {@link Stamp} says: the same machine and stages, the same check points, and no change to its instruction sets
 * ({@link AbstractInstSet#isaVersion}), its types ({@link TypeGraph#generation}) or what its memory declares and
 * routes ({@link #retire}). A code is run as it is kept, never edited (the processor runs a compiled code as it
 * stands, as a branch runs its compiled members).
 */
public final class Cache extends MRec {

    /** set when a compile that may be kept touches state outside its text ({@link #touch}) */
    public static final ScopedValue<AtomicBoolean> TOUCHED = ScopedValue.newInstance();
    /** while a memo's read is made, the measured reads its instruction sets make ({@link #measured}) */
    private static final ScopedValue<List<Measured>> MEASURED = ScopedValue.newInstance();
    private static final int CAP = 1024;
    private static final AtomicLong VERSION = new AtomicLong();
    private Stamp stamp;
    // the instructions each name read, and what they were read from: replaced whole, never cleared, so a copy of this
    // cache that holds the same memo (a pushed machine's, Machine.push deep-clones its compiler) reads none of it
    private volatile Memo memo = new Memo(null, -1L, -1L, -1L);

    public Cache() {
        super(new LinkedHashMap<>(), REC_TID, null);
    }

    /**
     * the codes as they stand. A map handed out is never changed (get and put replace it under the cache's lock), so
     * a reader iterates it unlocked: a pushed machine's deep clone of its compiler, a write of this rec
     */
    @Override
    public Map<Obj, Obj> jvm() {
        synchronized (this) {
            return super.jvm();
        }
    }

    @Override
    public Rec clone() {
        synchronized (this) {
            return super.clone();
        }
    }

    /**
     * WHAT A COMPILE READS BESIDES DATA CHANGED, so no code kept before it is answered again: a space mounted or
     * removed, a write under {@code ::mem} (a route, a q-proc) or {@code ::compiler}, a peer or a listener joining or
     * leaving the network or its prefix table written, or a {@code ?typeq} declaration. The version counter is every
     * machine's, as an instruction set's is.
     */
    public static void retire() {
        VERSION.incrementAndGet();
    }

    /**
     * a compile touched state outside its text: it read data (a space's read, a frame's variable, a peer's answer),
     * wrote, or ran a type's constructor. An instruction set is read where no space's read reaches
     * (AbstractInstSet.read), so its instructions, rewrites and types, which the stamp sees, touch nothing
     */
    public static void touch() {
        if (TOUCHED.isBound()) TOUCHED.get().set(true);
    }

    /**
     * the code {@code text} compiled to under {@code stamp}, or null; a stamp that no longer holds drops them all. The
     * map is read and replaced under the cache's lock, which is held across nothing that can compile
     */
    public Code get(final String text, final Stamp stamp) {
        final Obj key = str(text);
        synchronized (this) {
            if (null == this.stamp || !this.stamp.holds(stamp)) {
                this.jvm = new LinkedHashMap<>();
                this.stamp = stamp;
                return null;
            }
            return this.jvm().get(key) instanceof Code code ? code : null;
        }
    }

    /**
     * keep the code {@code text} compiled to, when the stamp it was compiled under held from {@code before} to
     * {@code after} and is the cache's; the oldest code goes when the cache is full
     */
    public boolean put(final String text, final Code code, final Stamp before, final Stamp after) {
        final Obj key = str(text);
        synchronized (this) {
            if (null == this.stamp || !this.stamp.holds(before) || !before.holds(after)) return false;
            final Map<Obj, Obj> codes = new LinkedHashMap<>(this.jvm());
            if (codes.size() >= CAP && !codes.containsKey(key)) codes.remove(codes.keySet().iterator().next());
            codes.put(key, code);
            this.jvm = codes;
            return true;
        }
    }

    /**
     * THE INSTRUCTIONS A NAME READS (Machine.read), each a member, from the process compiler's cache: a compile's
     * resolution reads an operation's declarations each time it selects one, and the carriers probe selects a chain's
     * every instruction again after each rewrite (2026-12-25 profile: the door's reads were 39% of a compile).
     */
    public static List<Obj> instructions(final fURI name) {
        return Compiler.current().process().atDirect(CACHE) instanceof Cache cache ? cache.read(name) : Machine.read(name).stream().toList();
    }

    /**
     * a name's instructions, read once while the machine, its instruction sets ({@link AbstractInstSet#isaVersion}),
     * its types and what its memory declares and routes ({@link #retire}) are the ones read. A read a data space
     * answered (an instruction mounted as data, which a write changes) is read again each time, and so is one that
     * found none (a read of instruction memory inside another answers none). The list is the one kept, never edited.
     * A LOOKUP THE MEMO ANSWERS IS COUNTED AS THE READ IT STANDS IN FOR (Marko, 2026-12-25: "definitely count memo
     * hits"): each measured read the memo's own read made is run again through its instruction set's q-procs, over the
     * answer it gave, so an analq on the set counts the lookup and times what the memo took.
     */
    private List<Obj> read(final fURI name) {
        final Machine machine = Machine.current();
        final long isa = AbstractInstSet.isaVersion();
        final long types = machine.memory().typeGraph().generation();
        final long memory = VERSION.get();
        Memo memo = this.memo;
        if (!memo.holds(machine, isa, types, memory))
            this.memo = memo = new Memo(machine, isa, types, memory);
        final Read held = memo.reads().get(name);
        if (null != held) {
            for (final Measured measured : held.measured())
                QProc.Layer.read(measured.set(), measured.pattern(), measured::answer);
            return held.members();
        }
        final AtomicBoolean data = new AtomicBoolean();
        final List<Measured> measured = new ArrayList<>();
        final Obj read = ScopedValue.where(TOUCHED, data).where(MEASURED, measured).call(() -> Machine.read(name));
        final List<Obj> members = read.stream().toList();
        if (data.get()) {
            touch();
            return members;
        }
        // a memo read from what has since moved on is never asked again: the versions only move on
        if (!members.isEmpty())
            memo.reads().put(name, new Read(members, List.copyOf(measured)));
        return members;
    }

    /**
     * an instruction set's measured read of {@code pattern}, which answered {@code answer}: kept with the memo's read it
     * was made for, so a lookup the memo answers runs it again through the set's q-procs ({@link #read(fURI)})
     */
    public static void measured(final AbstractInstSet set, final fURI pattern, final Obj answer) {
        if (MEASURED.isBound()) MEASURED.get().add(new Measured(set, pattern, answer));
    }

    /** a measured read an instruction set made for a memo's read: the set, what it read, and what it answered */
    private record Measured(AbstractInstSet set, fURI pattern, Obj answer) {
    }

    /** a name's instructions and the measured reads that found them */
    private record Read(List<Obj> members, List<Measured> measured) {
    }

    /** the reads each name made, while the machine, its instruction sets, types and memory are the ones read */
    private record Memo(Machine machine, long isa, long types, long memory, Map<fURI, Read> reads) {

        private Memo(final Machine machine, final long isa, final long types, final long memory) {
            this(machine, isa, types, memory, new ConcurrentHashMap<>());
        }

        private boolean holds(final Machine machine, final long isa, final long types, final long memory) {
            return machine == this.machine && isa == this.isa && types == this.types && memory == this.memory;
        }
    }

    /**
     * WHETHER A RUN CAN BE HANDED THE KEPT CODE ITSELF. A run hands on the values its instructions hold
     * ({@code start(v)} answers v, a write keeps what it is given, and an edit below it changes that in place: the
     * sweep's {@code x -> [a=>1,b=>2]} then {@code x/a -> 9} changed the rec every later parse of
     * {@code [a=>1,b=>2]} was answered), so a code is kept only when it holds no value an edit changes: each argument
     * and seed a bool, an int, a real, a str, a uri, a type or noobj, or a code it runs, never one it hands on
     * ({@code |code}, block's)
     */
    public static boolean keepable(final Call code) {
        for (final Inst inst : code.insts()) {
            if (BLOCK_INST_TID.equals(inst.tid().basePath()) || !held(inst.seed())) return false;
            final Poly<?, ?> args = inst.args();
            if (args.isLst() ? !args.lstValue().stream().allMatch(Cache::held)
                    : !args.isRec() || !args.recValue().entrySet().stream().allMatch(arg -> held(arg.getKey()) && held(arg.getValue())))
                return false;
        }
        return true;
    }

    private static boolean held(final Obj value) {
        return null == value || value.isNoObj() || value.isType()
                || (value.isCall() ? keepable(value.asCall()) : value.isMono() && !(value instanceof Bytes));
    }

    /** what a compile is compiled with: the machine and its stages by identity, the rest by value */
    public record Stamp(Machine machine, Parser parser, Rewriter rewriter, Selector selector, Binder binder,
                        Typer typer, int checks, long isa, long types, long memory) {

        public static Stamp of(final ProcessCompiler process) {
            final Machine machine = Machine.current();
            final Typer typer = process.typer();
            int checks = 0;
            for (int point = 0; point < Typer.CHECKS.size(); point++)
                if (typer.asserts(Typer.CHECKS.get(point))) checks |= 1 << point;
            return new Stamp(machine, process.parser(), process.rewriter(), process.resolver().selector(),
                             process.resolver().binder(), typer, checks, AbstractInstSet.isaVersion(),
                             machine.memory().typeGraph().generation(), VERSION.get());
        }

        boolean holds(final Stamp other) {
            return this.machine == other.machine && this.parser == other.parser && this.rewriter == other.rewriter
                    && this.selector == other.selector && this.binder == other.binder && this.typer == other.typer
                    && this.checks == other.checks && this.isa == other.isa && this.types == other.types
                    && this.memory == other.memory;
        }
    }
}
