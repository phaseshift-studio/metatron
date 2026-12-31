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

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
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
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE CODES A PROCESS COMPILER COMPILED FROM TEXT (Marko, 2026-12-24: "from() typing without access, caching
 * compilations"), read at {@code ::compiler/process/cache}, each program's text to its code, the oldest dropped
 * first. A text compiled again answers its code where nothing it was compiled from has changed. A compile is kept
 * only when it touched no state outside its text ({@link #TOUCHED}): it read no data (a read typed by its address's
 * declaration, {@link Typer#type}, reads none, and an instruction set is no data), wrote nothing, and ran no type's
 * constructor, whose obj a parse builds and whose work (a connect, a mount) the code would not do again. The codes hold
 * while the machine compiles as it did, which its {@link Version} says: the same machine and stages, the same check
 * points, the same types ({@link TypeGraph#generation}) and the same version of each component a compile reads
 * ({@link Component#version()}): its instruction set, its memory (what it mounts, routes and declares), its network
 * (the names a hosted address is aligned through) and its compiler. A pushed machine's instruction set, memory and
 * prefix names hold its parent's, so a change above it moves them and a change in it moves nothing above. Its types are
 * one cache with every level's ({@link TypeGraph#generation}), so a write where a type is resolved, at any level, takes
 * back the codes of every level that resolved it. Its compiler is its own, a copy of its parent's at the push, and its
 * cache starts as a warm copy of its parent's ({@link #warm}). A code is run as it is kept, never edited (the processor runs a compiled code as it stands, as a
 * branch runs its compiled members).
 */
public final class Cache extends MRec {

    /** set when a compile that may be kept touches state outside its text ({@link #touch}) */
    public static final ScopedValue<AtomicBoolean> TOUCHED = ScopedValue.newInstance();
    /** set when a compile that may be kept types a read here, where its machine stands ({@link #here}) */
    public static final ScopedValue<AtomicBoolean> HERE = ScopedValue.newInstance();
    /** while a memo's read is made, the measured reads its instruction sets make ({@link #measured}) */
    private static final ScopedValue<List<Measured>> MEASURED = ScopedValue.newInstance();
    private static final int CAP = 1024;
    // each program's text to its code: replaced whole under the cache's lock, never edited, so a reader iterates it
    // unlocked
    private Map<Obj, Obj> codes = new LinkedHashMap<>();
    private Version version;
    // the texts whose codes were typed where their machine stands, which a pushed machine's warm cache leaves behind
    private Set<Obj> here = Set.of();
    // the instructions each name read, and what they were read from: replaced whole, never cleared, so a copy of this
    // cache that holds the same memo reads none of it until it is keyed to its own machine (warm)
    private volatile Memo memo = new Memo(null, -1L, -1L, -1L);

    public Cache() {
        super(new LinkedHashMap<>(), REC_TID, null);
    }

    /**
     * THE CACHE AS IT IS READ (Marko, 2026-12-25: "memo is not at ::compiler/process/cache?"):
     * {@code [code=>[<text>=><code>], inst=>[<name>=><insts>], version=>[instset=>..,mem=>..,net=>..,compiler=>..]]},
     * the codes it keeps, the instructions its memo read, and the versions of the components the codes hold under (the
     * memo holds under the types and the versions of the instruction set and the memory), each as it stands when the
     * cache is read. The compiler keeps them, so a write of this rec changes none of them, but a write below it is a
     * write of the compiler, which moves the compiler's version, so every code is compiled again.
     */
    @Override
    public Map<Obj, Obj> jvm() {
        // MObj's constructor checks this rec before the cache's own fields are set: it is the empty rec it was built with
        if (null == this.codes) return super.jvm();
        synchronized (this) {
            final Map<Obj, Obj> cache = new LinkedHashMap<>();
            cache.put(uri(CODE), rec(new LinkedHashMap<>(this.codes)));
            cache.put(uri(INST), this.memo.read());
            if (null != this.version) cache.put(uri(VERSION), this.version.read());
            return cache;
        }
    }

    @Override
    public Rec clone() {
        synchronized (this) {
            return super.clone();
        }
    }

    /**
     * A CACHE'S REC IS ITS VIEW ({@link #jvm()}), so what a copy of the cache is set to, a deep clone's copy of the view,
     * is not kept: a pushed machine's cache holds no copy of its parent's codes beside its own ({@link #warm} fills it)
     */
    @Override
    public Rec self(final Object jvm, final fURI tid, final fURI vid) {
        return super.self(null == this.codes ? jvm : new LinkedHashMap<>(), tid, vid);
    }

    /**
     * a compile touched state outside its text: it read data (a space's read, a frame's variable, a peer's answer),
     * wrote, or ran a type's constructor. An instruction set is read where no space's read reaches
     * (AbstractInstSet.read), so its instructions, rewrites and types, which the version sees, touch nothing
     */
    public static void touch() {
        if (TOUCHED.isBound()) TOUCHED.get().set(true);
    }

    /**
     * SET WHILE A COMPILE READS NO DATA ({@code ::compiler/process/data => false}, or {@code -c --no-data}; Marko,
     * 2026-12-27): a compile's read of data answers nothing ({@link #reads}), so no rewrite plans against data (a graph's
     * labels, a table space's tables, a document store's collections) and nothing is typed by reading a value. The
     * program is planned when it runs, where it is compiled again.
     */
    public static final ScopedValue<Boolean> NO_DATA = ScopedValue.newInstance();

    /**
     * Whether a read of data may be made here: false in a compile that reads no data ({@link #NO_DATA}), where a read of
     * data answers nothing and touches nothing. The reads it refuses are the ones that {@link #touch}: a read an
     * instruction set or a declared type answers is no data, and is made as ever.
     */
    public static boolean reads() {
        return !NO_DATA.isBound();
    }

    /**
     * a compile typed a read by what is declared here, where its machine stands ({@code ~}; Marko, 2026-12-26: "here"):
     * its code holds for that machine alone, so a pushed machine's warm cache leaves it behind ({@link #warm})
     */
    public static void here() {
        if (HERE.isBound()) HERE.get().set(true);
    }

    /**
     * the code {@code text} compiled to under {@code version}, or null; a version that no longer holds drops them all.
     * The map is read and replaced under the cache's lock, which is held across nothing that can compile
     */
    public Code get(final String text, final Version version) {
        final Obj key = str(text);
        synchronized (this) {
            if (null == this.version || !this.version.holds(version)) {
                this.codes = new LinkedHashMap<>();
                this.here = Set.of();
                this.version = version;
                return null;
            }
            return this.codes.get(key) instanceof Code code ? code : null;
        }
    }

    /**
     * keep the code {@code text} compiled to, when the version it was compiled under held from {@code before} to
     * {@code after} and is the cache's; the oldest code goes when the cache is full. A code typed {@code here}, where its
     * machine stands ({@link #here}), is kept for that machine alone
     */
    public boolean put(final String text, final Code code, final boolean here, final Version before,
                       final Version after) {
        final Obj key = str(text);
        synchronized (this) {
            if (null == this.version || !this.version.holds(before) || !before.holds(after)) return false;
            final Map<Obj, Obj> codes = new LinkedHashMap<>(this.codes);
            if (codes.size() >= CAP && !codes.containsKey(key)) codes.remove(codes.keySet().iterator().next());
            codes.put(key, code);
            final Set<Obj> typed = new HashSet<>(this.here);
            typed.retainAll(codes.keySet());
            if (here) typed.add(key);
            else typed.remove(key);
            this.codes = codes;
            this.here = Set.copyOf(typed);
            return true;
        }
    }

    /**
     * A PUSHED MACHINE'S CACHE IS WARM (Marko, 2026-12-25: "it's possible to then create a new process/cache, copy over
     * the parent's existing cache so the child machine is "warmed" being a clone, it evolves separately from its parent
     * machine's cache."): {@code child}'s compiler is a deep clone of {@code parent}'s, its cache with it. Where the
     * parent's codes and memo still hold for the parent, the child holds them under its own version, every code but
     * those typed where the parent stands ({@link #here}); else it holds none. From then on each cache is its own.
     */
    public static void warm(final Machine parent, final Machine child) {
        if (!(parent.compiler().process().atDirect(CACHE) instanceof Cache held)
                || !(child.compiler().process().atDirect(CACHE) instanceof Cache warm))
            return;
        // the child's version is read first: a change the parent takes between the two reads to what the child holds of
        // the parent's (its instruction set, memory, prefix names, types) is then in the parent's version, which its codes
        // no longer hold, so none is held under a child's version that predates the change. The child's compiler is its
        // own, a clone taken before this, whose version and check points are the parent's as they stood then (a clone
        // copies them): where the parent's now differ, the parent's compiler changed after the clone, and its codes are
        // not the child's to hold (review, 2026-12-26)
        final Version to = Version.of(child, child.compiler());
        final Version from = Version.of(parent, parent.compiler());
        final Map<Obj, Obj> codes = new LinkedHashMap<>();
        synchronized (held) {
            if (null != held.version && held.version.holds(from) && from.compiler() == to.compiler() && from.checks() == to.checks()) {
                codes.putAll(held.codes);
                codes.keySet().removeAll(held.here);
            }
        }
        final Memo memo = held.memo;
        final Memo reads = memo.holds(parent, from.types(), from.instset(), from.memory())
                ? new Memo(child, to.types(), to.instset(), to.memory(), new ConcurrentHashMap<>(memo.reads()))
                : new Memo(null, -1L, -1L, -1L);
        synchronized (warm) {
            warm.codes = codes;
            warm.here = Set.of();
            warm.version = to;
            warm.memo = reads;
        }
    }

    /**
     * THE INSTRUCTIONS A NAME READS (Machine.read), each a member, from the process compiler's cache: a compile's
     * resolution reads an operation's declarations each time it selects one, and the carriers probe selects a chain's
     * every instruction again after each rewrite (2026-12-25 profile: the access point's reads were 39% of a compile).
     */
    public static List<Obj> instructions(final fURI name) {
        // THE SLOT IS A DIRECT MAP READ (2026-12-26), as an aggregator's analyzer is: read through the rec's access point it
        // cloned its key, traversed it and asked the cache whether it was nothing, on every lookup of every selection
        return Compiler.current().process().jvm().get(BasicProcessCompiler.CACHE_KEY) instanceof Cache cache ? cache.read(name) : Machine.read(name).stream().toList();
    }

    /**
     * A CACHE IS NEVER NOTHING, and asking builds nothing: {@link Obj#isNoObj()} reads {@link #jvm()}, which here copies
     * every kept code and the memo's reads into a view, and a reader of the compiler's slot asks it (2026-12-26)
     */
    @Override
    public boolean isNoObj() {
        return this.c().isZero();
    }

    /**
     * a name's instructions, read once while the machine, its types and the versions of its instruction set and its
     * memory ({@link Component#version()}) are the ones read. A read a data space answered (an instruction mounted as
     * data, which a write changes) is read again each time, and so is one that found none (a read of instruction
     * memory inside another answers none). The list is the one kept, never edited.
     * A LOOKUP THE MEMO ANSWERS IS COUNTED AS THE READ IT STANDS IN FOR (Marko, 2026-12-25: "definitely count memo
     * hits"): each measured read the memo's own read made is run again through its instruction set's q-procs, over the
     * answer it gave, so an analq on the set counts the lookup and times what the memo took.
     */
    private List<Obj> read(final fURI name) {
        final Machine machine = Machine.current();
        final long types = machine.memory().typeGraph().generation();
        final long instset = machine.instset().version();
        final long memory = machine.memory().version();
        Memo memo = this.memo;
        if (!memo.holds(machine, types, instset, memory)) {
            // A MEMO IS ITS COMPILER'S MACHINE'S (review, 2026-12-26): only the machine whose compiler holds this cache
            // keys its memo. Another machine reading through it, a pushed machine compiling with its parent's compiler
            // while it bootstraps, reads past the memo, keyed or not: the parent's survives the push for warm to copy,
            // and no machine that pops takes a memo its parent keeps reading
            if (machine != Compiler.current().machine())
                return Machine.read(name).stream().toList();
            this.memo = memo = new Memo(machine, types, instset, memory);
        }
        final Read held = memo.reads().get(name);
        if (null != held) {
            // A HIT IS COUNTED WHERE SOMETHING COUNTS (2026-12-26): the replay's answer is thrown away, so it is run only
            // for a set whose reads a qless hook counts (an analq), as the set's own read takes the layer only for one
            for (final Measured measured : held.measured())
                if (QProc.Helper.readsQless(measured.set().qs()))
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

    /** the reads each name made, while the machine, its types, instruction set and memory are the ones read */
    private record Memo(Machine machine, long types, long instset, long memory, Map<fURI, Read> reads) {

        private Memo(final Machine machine, final long types, final long instset, final long memory) {
            this(machine, types, instset, memory, new ConcurrentHashMap<>());
        }

        private boolean holds(final Machine machine, final long types, final long instset, final long memory) {
            return machine == this.machine && types == this.types && instset == this.instset && memory == this.memory;
        }

        /** each name to the instructions it read, as the cache is read ({@link Cache#jvm()}) */
        private Rec read() {
            final Map<Obj, Obj> read = new LinkedHashMap<>();
            this.reads.forEach((name, held) -> read.put(uri(name), lst(held.members())));
            return rec(read);
        }
    }

    /**
     * WHETHER A RUN CAN BE HANDED THE KEPT CODE ITSELF. A run hands on the values its instructions hold
     * ({@code start(v)} answers v, a write keeps what it is given, and an edit below it changes that in place: the
     * sweep's {@code x -> [a=>1,b=>2]} then {@code x/a -> 9} changed the rec every later parse of
     * {@code [a=>1,b=>2]} was answered), so a code is kept only when it holds no value an edit changes: each argument
     * and seed a bool, an int, a real, a str, a uri, a type or noobj, or a code it runs, never one it hands on
     * ({@code |code}, block's). Nor a literal not yet constructed ({@code nat::2}, {@code 5@x}): the run that applies
     * its instruction constructs it there, so a kept code would hand the next run what the last one constructed, and
     * {@code 5@x} would write x once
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
                || (value.isCall() ? keepable(value.asCall()) : value.isMono() && !(value instanceof Bytes) && !value.tid().isProto());
    }

    /**
     * what a compile is compiled with: the machine and its stages by identity, the rest by value, each component a
     * compile reads by its version
     */
    public record Version(Machine machine, Parser parser, Rewriter rewriter, Selector selector, Binder binder,
                          Typer typer, int checks, long types, long instset, long memory, long network, long compiler) {

        public static Version of(final ProcessCompiler process) {
            return of(Machine.current(), Compiler.current(), process);
        }

        /** what {@code machine} compiles with through {@code compiler}, wherever the thread stands */
        public static Version of(final Machine machine, final Compiler compiler) {
            return of(machine, compiler, compiler.process());
        }

        private static Version of(final Machine machine, final Compiler compiler, final ProcessCompiler process) {
            final Typer typer = process.typer();
            int checks = 0;
            for (int point = 0; point < Typer.CHECKS.size(); point++)
                if (typer.asserts(Typer.CHECKS.get(point))) checks |= 1 << point;
            return new Version(machine, process.parser(), process.rewriter(), process.resolver().selector(),
                               process.resolver().binder(), typer, checks, machine.memory().typeGraph().generation(),
                               machine.instset().version(), machine.memory().version(), machine.network().version(),
                               compiler.version());
        }

        /** the versions of the components the codes hold under, keyed as the machine's parts are ({@link Cache#jvm()}) */
        private Rec read() {
            final Map<Obj, Obj> read = new LinkedHashMap<>();
            read.put(uri(INSTSET), jnt(this.instset));
            read.put(uri(MEM), jnt(this.memory));
            read.put(uri(NET), jnt(this.network));
            read.put(uri(COMPILER), jnt(this.compiler));
            return rec(read);
        }

        /** A reader may outlive a popped machine. Keep its version counters without retaining the machine or stages. */
        public Predicate<Version> weakMatch() {
            final var owner = new WeakReference<>(this.machine);
            final var parserRef = new WeakReference<>(this.parser);
            final var rewriterRef = new WeakReference<>(this.rewriter);
            final var selectorRef = new WeakReference<>(this.selector);
            final var binderRef = new WeakReference<>(this.binder);
            final var typerRef = new WeakReference<>(this.typer);
            final Version counters = new Version(null, null, null, null, null, null, this.checks, this.types,
                    this.instset, this.memory, this.network, this.compiler);
            return other -> owner.refersTo(other.machine) && parserRef.refersTo(other.parser)
                    && rewriterRef.refersTo(other.rewriter) && selectorRef.refersTo(other.selector)
                    && binderRef.refersTo(other.binder) && typerRef.refersTo(other.typer) && counters.sameCounters(other);
        }

        boolean holds(final Version other) {
            return this.machine == other.machine && this.parser == other.parser && this.rewriter == other.rewriter
                    && this.selector == other.selector && this.binder == other.binder && this.typer == other.typer
                    && this.sameCounters(other);
        }

        private boolean sameCounters(final Version other) {
            return this.checks == other.checks && this.types == other.types && this.instset == other.instset
                    && this.memory == other.memory && this.network == other.network && this.compiler == other.compiler;
        }
    }
}
