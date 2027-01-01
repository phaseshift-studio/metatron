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

package studio.phaseshift.metatron.isa.m.mach.type;

import org.petitparser.context.Token;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.BasicCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.ReplicaHistory;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Parser;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.instset.BasicInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.machine.AbstractMachine;
import studio.phaseshift.metatron.isa.m.mach.type.machine.MachineSpace;
import studio.phaseshift.metatron.isa.m.mach.type.memory.BasicMemory;
import studio.phaseshift.metatron.isa.m.mach.type.memory.MemoryUnion;
import studio.phaseshift.metatron.isa.m.mach.type.network.BasicNetwork;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.mach.type.network.NetworkUnion;
import studio.phaseshift.metatron.isa.m.mach.type.network.RemotePeerNode;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmProcessor;
import studio.phaseshift.metatron.isa.m.parser.mFluent;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.sys.LogObj;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Executor;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyObjLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.BootLoader.ROOT_MACHINE;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MACHINE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Machine: a SPACE OF SPACES -- the address space resolution happens in. Its members ({@code instset}, {@code memory},
 * {@code network}, {@code compiler}, {@code processor}) are rec entries, the structure of {@code machine::T}; {@link Memory}
 * is the facade over the world of spaces, while {@link Compiler} lowers code and {@link Processor} runs it and neither
 * is an address space.
 * <p>
 * Two names, two questions: {@link #root()} is this JVM's bootstrap — one machine per JVM, the one that owns its
 * addresses and that resolution reads, whoever is executing; {@link #current()} is where <em>this thread</em> stands,
 * which a dereference or {@code move} can change. A machine that executes need not be the one that resolves.
 * <p>
 * The members, by role:
 * <ol>
 *     <li><b>identity and place</b> -- {@code root}, {@code mach0}, {@code defaultMachine}: where
 *     things are and who contains whom.</li>
 *     <li><b>the perspective</b> -- {@code CURRENT}, {@code current()}, {@code relativeToCurrent}: where THIS thread
 *     stands, which is what lets the machine be the machine.</li>
 *     <li><b>the address API</b> -- {@code read}, {@code write}, {@code loaded}: the one way in, asking the
 *     network, then data memory — where the machine's own space ({@link MachineSpace}: the machine, its components,
 *     its system information and its data) is mounted — then instruction memory.</li>
 *     <li><b>the component contract</b> -- {@link Component} and its owning machine.</li>
 *     <li><b>execution</b> -- {@code push}, {@code pop}, {@code move}, and {@code evalAt} (the scoped move). {@code
 *     apply} is inherited identity here: the
 *     re-homing of {@code CURRENT} as an apply side effect is disabled, so dereference stays pure and {@code move} is
 *     the only context switch.</li>
 *     <li><b>components</b> -- {@code compiler}, {@code processor}, {@code instset}, {@code memory}, {@code network},
 *     each with its setter and its {@code bootstrap}.</li>
 *     <li><b>inner types</b> -- {@link Component}, {@link Helper}, and {@link Helper.Machine0}, the zero machine.</li>
 * </ol>
 * <p>
 * The machine routes through its address space. The space contract --
 * {@code addSpace}, {@code removeSpace}, {@code getSpaceFor}, {@code spaces}, and the route table -- is
 * {@link Memory}'s, reached through {@code memory()}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Machine extends Rec, AutoCloseable {

    // ======================== identity and place ========================

    /**
     * The enclosing machine frame, or null when this machine has no enclosing frame.
     */
    Machine parent();

    /**
     * Set the enclosing frame when pushing a machine.
     */
    Machine parent(Machine parent);

    static Machine mach0() {
        return Helper.Machine0.single();
    }

    /**
     * This JVM's bootstrap — the machine that owns its addresses and whose spaces answer, one per JVM rather than one
     * per thread (a statement about <em>place</em>, not about where anyone stands). Resolution reads THIS, never
     * {@link #current()}: a machine that EXECUTES code need not be able to RESOLVE it, and a thread parked in a frame
     * still resolves against the machine that owns the address space.
     */
    static Machine root() {
        return null == ROOT_MACHINE ? mach0() : ROOT_MACHINE;
    }

    // ======================== the perspective ========================

    /**
     * Where this thread stands: the machine it is evaluating in, or {@link #root()} when nothing moved it.
     * Moved by a machine dereference or {@link #current(Machine)}, never by an ordinary scope.
     */
    static Machine current() {
        final Machine machine = CURRENT.get();
        return null == machine ? root() : machine;
    }

    /**
     * The machine of reference, per thread: the machine this thread is evaluating in, or {@link #root()} when nothing
     * moved it. A worker starts where its caller stood and publishes where it ended.
     */
    ThreadLocal<Machine> CURRENT = new ThreadLocal<>();

    /**
     * Move this thread's perspective and leave it there -- no lambda, no restore. Use this form when the move IS the
     * statement; use the two-arg form when it is scoped to one fragment.
     */
    static Machine current(final Machine machine) {
        CURRENT.set(machine);
        return machine;
    }

    // ======================== the address API ========================
    // The one way in. A read asks the network, then data memory (where the machine's own space is mounted), then
    // instruction memory; a write mirrors it. The space contract itself -- addSpace/removeSpace/getSpaceFor/spaces and
    // the route table -- is Memory's, reached through memory().

    static Obj read(final fURI vid) {
        if (null == ROOT_MACHINE) return noobj();
        // Ordinary branches add their answers. A named read keeps the matched traversals under their shared heads.
        if (vid.hasBranches() || null != vid.firstTag()) return Space.Helper.readPaths(vid, Machine::read);
        // Authority dispatch comes FIRST, before the handoff to Memory: an address carrying an authority a peer has
        // declared is that peer's to answer, and Memory only ever sees an address already localized. Network.read
        // answers noobj for an address with no authority, or one whose authority is not in the roster, so the local
        // path is untouched (an empty roster is the normal case).
        final Machine machine = Machine.current();
        // THE ROUTER OF ROUTERS ALIGNS THE NAME ONCE. a prefixed written form (ide:command) names the same
        // resource as its aligned form (/m/ide/inst/command), and each component keys by the canonical
        // form -- network authority, memory's index, the instset tables -- so the gatekeeper aligns HERE,
        // once, and every dispatch below sees one name. ONE ACCESS POINT: Helper.align IS that alignment, which is
        // why the compiler's nomadic extractor can canonicalize a written form exactly as the runtime does -- a
        // name resolved one way at compile time and another at run time would ship a tail nowhere.
        // The fallback to instruction memory does not align on its own, and a raw written form can never match
        // tables keyed by full identity. a scheme-less vid passes through untouched: alignPrefix normalizes
        // to coefficient one, which must not be imposed on an ordinary read, and a RELATIVE path (x) stays
        // relative -- "in the machine" is memory's contract to interpret.
        final fURI name = Helper.align(machine, vid);
        // a peer's answer is data, so a compile that reads one is no compile to keep (Cache), and one that reads no
        // data asks no peer
        if (name.hasHost()) {
            if (!Cache.reads()) return noobj();
            Cache.touch();
        }
        // A SUM OF NAMES ALIGNS TO A SUM OF ORIGINS (//{ginger,chibi}/a, //+/a: Network.alignPrefix), read term by term
        // as a written sum is
        if (name.hasBranches()) return Machine.read(name);
        // A RELATIVE URI IS READ BY ITS MACHINE (ruling 23; §8: "the address IS the move"): ::a:::c is the relative uri c
        // in machine a, and :::fs:x the namespace prefix relative uri fs:x as the root's spaces bind fs:, so each is read
        // with its machine current and the reader's arg frames set aside (Marko, 2026-12-21: "it should move to ::a:: and
        // dereference the x on a"), and a machine that does not exist responds fail::T, as a host no peer is connected at
        // does. A peer's (//1:::c) is sent localized, and the peer reads it so. A value anchored at the address its
        // machine's store keeps it at (rnx:k, Space.Helper.anchorPlain) is that machine's, so it is located there, and a change
        // made through @ is written back to it
        if (!name.hasHost() && name.hasMachine() && name.isRelative()) {
            final Obj owner = Helper.owner(machine, name);
            if (!owner.isMachine()) return owner;
            final fURI at = null == owner.vid() ? machInstSet.ROOT_MACHINE_VID : owner.vid();
            final Obj read = Helper.evalAt(owner.asMachine(), () -> Memory.withoutArgs(() -> Machine.read(name.location(null))));
            return objs(read.stream()
                                .map(one -> null != one.vid() && !one.vid().hasHost() && !one.vid().hasMachine() && Space.Helper.plain(one)
                                        ? one.clone().selfVID(one.vid().location(at)) : one)
                                .toList());
        }
        // THE NETWORK'S Q-PROCS APPLY HERE, not inside Network: the layer is the one place a vid is handed to a
        // source, so a `?subq` on a peer address registers in THIS VM (the layer's pre_write consumes the write)
        // instead of riding the wire and registering on the peer.
        // THE GATE IS THE NETWORK'S OWN: it answers only addresses with a host (see Network.read/write). The layer
        // must not run for an address the network does not claim — otherwise the network's subq would capture a
        // purely local `?subq` registration that belongs to the space covering it.
        final Network network = machine.network();
        if (name.hasHost() && name.hasQ(QCollection.ANALQ)) {
            final Listener listener = Network.Helper.listenerFor(name.origin());
            if (null != listener && QProc.Helper.declaresQProcs(listener, name)) return listener.read(name);
        }
        final Obj dispatched = !name.hasHost() ? noobj() : QProc.Layer.read(network, name, () -> network.read(name));
        if (!dispatched.isNoObj()) return dispatched;
        // A MACHINE IS NEVER ITS OWN PEER (Marko, 2026-11-28): a machine address no peer answered that reaches this
        // machine's own listener (Network.Helper.reachesSelf, as a cut to it runs here) is read here, as the peer would
        // read the localized address it is sent, so a route takes its next hop from this machine. The address named its
        // place, so the localized name is marked placed (?hop=0, Marko 2026-11-28: the hop budget that keeps a
        // sub-computation from distributing itself): a space that places its keys by a call serves it from its own
        // store, the place's part, never routed again (Space.Helper.places)
        if (Network.Helper.reachesSelf(name)) {
            // ... BUT A SOCKET'S OWN ADDRESS SPACE IS THE LISTENER'S (Listener.pattern()): `<origin>` and
            // `<origin>/#` are its jurisdiction, never a place data is stored, so a read there declines (a session
            // is not an address; its `?analq` is the socket's own metrics, answered above by the network's layer).
            // Localizing those to the machine root would spill the whole machine rec for a read of the socket.
            final Listener socket = Network.Helper.listenerFor(name.origin());
            if (null != socket && (name.qLess().equals(socket.origin()) || name.qLess().equals(socket.pattern())))
                return socket.read(name);
            return Machine.read(name.localize().q(HOP, 0));
        }
        // Local routing (~ resolution, relative→stack, absolute→space) lives in Memory.read, so there is exactly one
        // place a read is turned into an address. An address an instruction set holds is routed there too: an ISA is
        // not a space in memory's index (it lives in the instset), but memory's lookup weighs the instset's libraries
        // against its own spaces, so the most specific claimant answers, as it always did.
        // A READ THAT MEETS AN INTERRUPT KEEPS IT (2026-11-16): a graph read throws TinkerPop's interruption with the
        // thread's flag cleared, and the catch above a read (resolution's fallback, a fail value) ended the interrupt
        // there, so the access point interrupts the thread again before the throwable passes (MTronException.keepInterrupt).
        final Obj inMemory;
        try {
            inMemory = machine.memory().read(name);
        } catch (final RuntimeException e) {
            throw MTronException.keepInterrupt(e);
        }
        final Obj read;
        if (!inMemory.isNoObj()) read = Helper.withInstructionDeclarations(machine, name, inMemory);
        else {
            // ... AND A READ READS INSTRUCTION MEMORY. A read is the language's ONE way in, so it answers from the
            // machine's own instset when data memory has nothing: that is where an instruction, a type or a declared
            // name comes from once it is not also mounted as a space, and it is what makes a local declaration shadow
            // an import. Fetched through here, NOT by a caller reaching for instset() directly — a selector may do
            // that as an optimization, but the way instructions are fetched is this read.
            // It is asked on a MISS rather than before memory because an ISA read scans that ISA's tables and traversals the
            // machine chain, and every read in the VM comes through this method; memory's lookup already answers each
            // library's own jurisdiction, so this union read is what answers the rest (a frame's own level).
            if (Helper.isReadingInstructionMemory()) return noobj();
            Helper.readingInstructionMemory(true);
            try {
                // readDeclared, NOT read: this is a FALLBACK, and a fallback must not cause work on the reader's
                // behalf. An instset may implement read() as "materialize me, then answer" (the schema instset a
                // SchemaSpace kept until 2026-12-06 inferred a collection's type on demand, right for a deliberate
                // read)
                // — asking that here triggered a catalog traversal from a logger's type lookup while a tbleSpace was still
                // constructing, and the database connection was not open yet.
                read = machine.instset().readDeclared(name);
            } finally {
                Helper.readingInstructionMemory(false);
            }
        }
        // A CONTRACT READ ANSWERS ITS WINNERS (Marko, 2026-12-02: "the ultimate gatekeeper for all data access by
        // uri").
        // Memory's most specific claimant and the instset's union both answer every contract a dom admits, ranked; the
        // access point answers those the best ties with, so *as?datetime<=uri is datetime's cast alone, never uri's own as
        // well.
        // A ranking is one family's: a patterned name (/m/inst/+) is answered whole (Typer.Helper.winners)
        return name.hasDom() && !name.hasPattern() ? objs(Typer.Helper.winners(read.stream().toList(), name)) : read;
    }

    static Obj read(final String vid) {
        return Machine.read(f(vid));
    }

    static Obj write(final fURI vid, final Obj obj) {
        if (null == ROOT_MACHINE) return noobj();
        // a compile that writes is no compile to keep (Cache)
        Cache.touch();
        // ~ IS RESOLVED BEFORE ANYTHING ELSE (Marko, 2026-12-05: "any ~ gets resolved to its absolute form and then
        // matters proceed from there...for all ~ uris"): the branch split, the alignment, the network and memory all
        // see
        // the absolute address, so a peer never receives a ~. An obj written where its own vid says it goes takes the
        // absolute form too, as a writer's anchor: "we should never save ~ relative uris to the vid of an obj"
        if (Helper.fromHere(vid)) {
            final fURI located = Helper.locate(Machine.current().vid(), vid);
            if (vid.equals(obj.vid())) obj.selfVID(located);
            return Machine.write(located, obj);
        }
        // ... and a write to a branch uri writes each of its terms through this access point again, each its own copy, as if
        // the obj were written once per term: a write may change what it is given (a ?subq registration records its
        // target in the sub), and one obj written to n terms would carry the first term's change to the rest. It
        // answers as any write does, with the obj (x -> y is y, terms or not), unless a term's write failed: then
        // the fails, so one refused term is never hidden behind the others
        if (vid.hasBranches()) {
            final List<Obj> failed = vid.branches().map(i -> Machine.write(i, Obj.Helper.deepClone(obj))).filter(Obj::isFail).toList();
            return failed.isEmpty() ? obj : objs(failed);
        }
        // Authority dispatch first, exactly as read: a declared peer's authority takes the write over the wire.
        // Network.write answers noobj for an undeclared authority, so the local path is untouched — but a declared
        // peer that is silent answers a fail, which must NOT be swallowed by the local fall-through.
        final Machine machine = Machine.current();
        // aligned once at the gatekeeper, exactly as read -- a prefixed written form must be received where its
        // aligned form is received, on the wire and in the index alike.
        final fURI name = Helper.align(machine, vid);
        // ... //local, the current authority, aligns to here (Network.alignPrefix), ~/x or ::b::/x, and is written as ~
        // is, the obj's own //local vid located with it ("treat it like ~", Marko 2026-12-10), without the placed mark a
        // routed address aligns with: the mark is the write's, never the obj's name
        if (vid.isHosted() && !name.hasHost()) {
            if (vid.equals(obj.vid()))
                obj.selfVID(Helper.locate(machine.vid(), name.hasQ(HOP) ? name.removeQ(HOP) : name));
            return Machine.write(name, obj);
        }
        // ... and a sum of names, written term by term as a written sum is (see read)
        if (name.hasBranches()) return Machine.write(name, obj);
        // ... and a relative uri is written by its machine, with that machine current (see read)
        if (!name.hasHost() && name.hasMachine() && name.isRelative()) {
            final Obj owner = Helper.owner(machine, name);
            return !owner.isMachine() ? owner : Helper.evalAt(owner.asMachine(), () -> Machine.write(name.location(null), obj));
        }
        // the same layer as read, under the same host gate: a write the network's q-procs answer (a `?subq`
        // registration) never reaches the wire, and the write's own answer is the network's reply. What crosses the
        // wire is STRIPPED (Space.Helper.strip): a vid of ours shipped in the value would be built on the far side as
        // a construction, which writes itself to that vid there
        final Network network = machine.network();
        // AN UPDATE'S CODE CROSSES AS WRITTEN: a write is sent as a program the far side runs (start(obj).to(x)), where
        // a code argument would run on nothing and arrive as its answer, count() as 0; blocked, it arrives as code
        final Obj shipped = name.hasQ(UPDATE) && obj.isCall() ? mFluent.StartLess.block_(obj).tryToInst() : obj;
        final Obj dispatched = !name.hasHost() ? noobj() :
                QProc.Layer.write(network, name, obj, () -> network.write(name, Space.Helper.strip(shipped)));
        // a one-way write (a publish) answers what it was handed: the writer's obj, never the block it crossed in
        if (!dispatched.isNoObj()) return dispatched == shipped ? obj : dispatched;
        // a machine address that reaches this machine is written here, marked placed, as Machine.read reads it
        if (Network.Helper.reachesSelf(name)) return Machine.write(name.localize().q(HOP, 0), obj);
        // an update is applied here, where it is received, unless a route places it elsewhere (Helper.update)
        if (name.hasQ(UPDATE)) return Helper.update(machine, name, obj);
        if (name.hasQ(MERGE)) return Helper.merge(machine, name, obj);
        if (Helper.conditional(name)) return Helper.replace(machine, name, obj);
        // Local pass-through to Memory (see read). An address an instruction set holds is written to it there:
        // memory's lookup weighs the instset's libraries, so "the most specific gains the write" (Marko, 2026-10-25)
        // — /m/math/cat/… to /m/math/cat, /m/math/… to /m/math, the rest of /m/… to /m. A write that meets an interrupt
        // keeps it, as a read does.
        try {
            return machine.memory().write(name, obj);
        } catch (final RuntimeException e) {
            throw MTronException.keepInterrupt(e);
        }
    }

    static Obj write(final String vid, final Obj obj) {
        return Machine.write(f(vid), obj);
    }

    // ======================== the two entry points ========================

    /**
     * Parse {@code source} and nothing else — the {@code parser} stage on its own, as an obj.
     * No rewriting, no resolution, no typing, no evaluation.
     *
     * @param source the mtron source text
     * @return the parsed obj, or the {@code fail::T} that stopped it
     */
    public static Obj parse(final String source) {
        return Machine.current().compiler().process().parser().apply(str(source));
    }

    /**
     * Compile {@code source} (parse → rewrite → resolve → type) and nothing else: the program is not run. Reading it
     * runs none of it (Marko, 2026-12-26): a literal is constructed by the instruction that takes it, when the compiled
     * code runs, save one a rewrite applies ({@code nat::5.apply()}), which is constructed as it compiles. A text
     * compiled before is the code it compiled to ({@code Cache}).
     *
     * @param source the mtron source text
     * @return the compiled code, or the {@code fail::T} that stopped it
     */
    public static Obj compile(final String source) {
        return Machine.current().compiler().process().apply(str(source));
    }

    /**
     * Compile {@code source} ({@link #compile}) and run it on this machine.
     * The one call for "evaluate this source": parse is the parser's job, and running compiled
     * code is the machine's.
     *
     * @param source the mtron source text
     * @return the obj the program computed, or the {@code fail::T} that stopped it
     */
    public static Obj evaluate(final String source) {
        return evaluate(source, ignored -> {});
    }

    /** Observe the compiled input once, before evaluation, including on a compiler cache hit. */
    public static Obj evaluate(final String source, final Consumer<Obj> before) {
        final Obj compiled = compile(source);
        before.accept(compiled);
        // a fail leaves the inst chain; it is returned as itself, never run
        return compiled.isFail() ? compiled : evaluate(noobj(), compiled.asCode(), true);
    }

    /**
     * Compile and run a program that has ALREADY BEEN READ — the {@code code::T} a {@link #parse} lifts to
     * ({@link Parser.Helper#toCode}), or one built as code — on this machine. It is {@link #evaluate(String)}
     * without the text, so no compile of it is kept: a program that arrives as text is handed to
     * {@link #evaluate(String)} as text (Marko, 2026-12-25: "let Machine.evaluate(String) do it"), where the
     * compiler reads it and a text compiled before is the code it compiled to.
     *
     * @param code the program, as code
     * @return the obj the program computed, or the {@code fail::T} that stopped it
     */
    public static Obj evaluate(final Code code) {
        return evaluate(noobj(), code);
    }

    /**
     * APPLY a program to a lhs <em>in this machine</em>: the single place a {@link Code} hands off to a machine, and
     * what makes the machine the unit of execution. Code reaches ANOTHER machine by being shipped there in a plan
     * ({@code law_shard}: {@code branch(<peer> => code, …)}), never by a frame here that stands in it.
     * <p>
     * The lhs is the program's START value, and the MONAD is part of it: a monadic lhs rides {@code start} unchanged
     * so its loop/state context survives into the processor, while a value lhs is prepended as {@code start(value)}.
     * A code that is a single inst dispatches by that inst's own monad flag instead of going through the processor.
     */
    public static Obj evaluate(final Obj lhs, final Code code) {
        return evaluate(lhs, code, false);
    }

    private static Obj evaluate(final Obj lhs, final Code code, final boolean alreadyCompiled) {
        final Machine machine = Machine.current();
        // Collapsing a one-instruction CUT would lose the selected program's caller-side timer.
        final String probe = ReplicaHistory.probe(code.tid());
        if (probe != null) {
            final Code started = Code.wrapStart(lhs, code);
            final Code measured = started == code ? code : started.tid(started.tid().q(ReplicaHistory.PROBE, probe));
            return machine.processor().apply(measured).apply(lhs.isMonad() ? lhs : noobj());
        }
        final Call call = code.tryToInst();
        if (call.isCode()) {
            // wrapStart prepends start(value) for a value lhs; a monadic lhs passes through unchanged and rides
            // START so the monad's loop/state context survives into the processor.
            final Code compiled = alreadyCompiled ? code : machine.compiler().process().apply(Code.wrapStart(lhs, call.as())).asCode();
            return machine.processor().apply(compiled, machine.compiler().process().plan(compiled)).apply(lhs.isMonad() ? lhs : noobj());
        }
        // single inst: dispatch by the inst's own monad flag. A monadic inst (loop()) receives the monad; a value
        // inst is resolved and applied against the monad's obj.
        final boolean monadic = call.isInst() && call.resolve(lhs).tid().hasQ(MONAD_IN);
        final Obj arg = lhs.isMonad() && !monadic ? lhs.asMonad().obj() : lhs;
        return call.resolve(arg).apply(arg);
    }

    static Obj write(final Obj obj) {
        return Machine.write(obj.vid(), obj);
    }

    static boolean loaded() {
        return null != ROOT_MACHINE;
    }

    // ======================== components ========================

    /**
     * The machine's instruction set: instruction memory, and the ONE locus for every instset the machine uses.
     * <p>
     * The slot holds the ISA as <b>itself</b> — an instance bound at construction, the way {@link #memory()} and
     * {@link #network()} are, and never a template the accessor applies. That reversal is the point: an ISA is a
     * component the machine owns, so it is created WITH the machine rather than materialized from a lambda.
     * <p>
     * A machine with no ISA yet gets a stable empty one ({@code AbstractMachine} memoizes it) rather than a slot
     * write: a pushed child shares its parent's rec map, and a rec write on a machine rec fails its own type check.
     */
    default InstSet instset() {
        final Obj proto = this.atDirect(uri(INSTSET));
        return proto instanceof InstSet isa ? isa : new BasicInstSet();
    }

    /**
     * The machine's memory: the facade over the world of spaces, itself a {@link Space}, and the single interface
     * for reading and writing addresses.
     */
    default Memory memory() {
        final Obj proto = this.atDirect(uri(MEM));
        if (proto.isNoObj()) {
            final Memory memory = new BasicMemory();
            this.at(uri(MEM), memory, MUTABLE);
            return memory;
        } else if (proto instanceof Memory) {
            return (Memory) proto;
        } else {
            final Memory memory = (proto.isInst() || proto.isCall()) ? proto.apply().as() : proto.as();
            this.at(uri(MEM), memory, MUTABLE);
            return memory;
        }
    }

    /**
     * Bind this machine's memory — used by {@link #push()} to hand a child machine its {@link MemoryUnion} over the
     * parent's memory.
     */
    default Machine memory(final Memory memory) {
        CommonUtil.close(this.atDirect(uri(MEM)));
        return this.at(uri(MEM), memory, MUTABLE).as();
    }

    /**
     * Bind this machine's network — used by {@link #push(fURI)} to hand a child machine its own
     * {@link studio.phaseshift.metatron.isa.m.mach.type.network.NetworkUnion} level. The close on the
     * displaced value is the close-before-clear contract: whatever reach the old level held hangs up.
     */
    default Machine network(final Network network) {
        CommonUtil.close(this.atDirect(uri(NET)));
        return this.at(uri(NET), network, MUTABLE).as();
    }

    /**
     * This thread's machine stack, not initialized eagerly: until {@link #push()} is used there is no machine, and every
     * component accessor falls through to the machine's own slot.
     */
    /**
     * Push a child machine and make it current, returning the child.
     */
    default Machine push() {
        // an anonymous child is a minted label below here, ~::<label>::
        return this.push(
                fURI.Singleton.empty().machine(List.of("~", CommonUtil.mintShortUUID(null, false).toString(), "")));
    }

    /**
     * Push a child machine one label below this one, at the location {@code extension} names ({@code ~::b::} from
     * {@code ::a::} is {@code ::a::b::}), and return the child. Its label must name no part of this machine, and its
     * route is written into this machine's space (ruling 15).
     * <p>
     * A MACHINE IS A FRAME: it has its own vid and its own space — its own memory structure, ISA level and network
     * level — so it may descend from this one and execute within the process. An extension carrying a <b>HOST</b> is
     * refused, because it names a PEER: a network member with its own identity and lifetime, reached by connecting, not
     * by descending. The test is a host, not {@code hasAuthority()}, which also demands an explicit port. Code reaches
     * a peer by being shipped there in a plan ({@code law_shard}); spawning that instance ({@link RemotePeerNode}) is a
     * mechanism still waiting for its instruction.
     */
    default Machine push(final fURI extension) {
        // A MACHINE IS A FRAME; A PEER IS A NETWORK CONCEPT. push creates a machine: a child frame with its own vid
        // and its own space -- its own memory structure (a union over this machine's), its own ISA level and its own
        // network level -- so it may descend from this one and execute within the process. What must be refused is a
        // PEER: an authority/host with its own identity and lifetime, reached by connecting (Network.index), never by
        // pushing a frame -- the frame that used to stand in one shipped every code application made in it, and was a
        // relic of the distribution the law_shard plans replaced. A HOST is the test rather than hasAuthority(),
        // which also demands an explicit port.
        if (null != extension && extension.hasHost()) throw MTronException.of(
                "push(%s) names an authority: push creates a machine (a frame), while an authority names a peer — reach another instance by shipping code in a plan (law_shard)",
                extension);
        final fURI parentVID = this.vid();
        // The ADDRESS ARITHMETIC IS SHARED with move and pop (Helper.machineAddress): `.`, `..` and `~` mean the
        // same thing to all three, so a written form cannot mean "up" to one instruction and something else to
        // another. What differs is only what the instruction then DOES with the address — push mints it, move
        // traversals to it, pop discards it.
        final fURI childVID = Helper.machineAddress(this, extension);
        // A CHILD IS ONE LABEL BELOW ITS PARENT: the parent routes it (ruling 15), so a location two labels down has no
        // machine to route it, and an address with no location (a wire address, foo:bar) is no machine at all. Print
        // the RESOLVED forms, which are what the check compares. This is the guard for a caller that hands push another
        // location DIRECTLY: the push INSTRUCTION resolves the address and pushes from the
        // machine at the location above it (push(~::..::b::) == move(~::..).push(~::b::)).
        if (!childVID.hasMachine() || !Helper.up(childVID).equals(parentVID))
            throw MTronException.of("push(%s) is no child of %s: resolved %s is not one label below it", extension,
                                    parentVID, childVID);
        // A FRAME ROUTED NOWHERE (popped, while a thread still stands in it) CAN ROUTE NO CHILD, and the push is
        // refused
        // before anything is minted, so the thread stays where it stood
        final MachineSpace routing = Helper.space(this);
        if (null == routing)
            throw MTronException.of("%s is routed nowhere (popped), so %s cannot be pushed from it", parentVID,
                                    childVID);
        // A CHILD'S LABEL NAMES NO PART OF THIS MACHINE (Marko, 2026-12-05: "anything that is a legal uri under the
        // machine
        // space's pattern can be mounted in the MachineSpace"): a part is whatever its space answers at the label (a
        // component, its pattern, its route table, a mount)
        final String label = childVID.machine().get(childVID.machine().size() - 2);
        if (!routing.read(Helper.part(parentVID, label)).isNoObj())
            throw MTronException.of("push(%s): %s is a part of %s, so no child is named %s", extension, label,
                                    parentVID, label);
        // THE CHILD OWNS ITS REC. Passing null keeps the clone's OWN copy of the map instead of handing the child
        // this machine's map object. While the map was shared, `machine.at(<component key>)` — which is how an
        // ADDRESS read of `/xyz/instset` is answered — reported the ENCLOSING machine's component, while the
        // accessor (instset()) reported the child's: the same slot read two ways, disagreeing. A component belongs to
        // the machine that holds it, so the rec holding it must be the machine's too. The child still starts with a
        // SNAPSHOT of this machine's keys (clone() copies them), which is all the machine rec ever offered — `at()`
        // does not traversal the parent chain.
        final Machine child = (Machine) this.clone(null, this.tid(), childVID);
        if (child == this) throw MTronException.of(
                "push(%s) cannot mint a child: clone() returned this machine, so the child would BE the parent",
                extension);
        child.parent(this);
        // A pushed frame has an enclosing machine, but only the spawned root has a process id at ::parent.
        child.jvm().remove(uri(PARENT));
        // The child's memory is a union over this machine's memory: its own fresh level over the enclosing one.
        final MemoryUnion memory = new MemoryUnion(this.memory());
        child.memory(memory);
        // The child's instruction set is its OWN level over this machine's — the same move as the memory union
        // above, and for the same reason: a component belongs to the machine that holds it, so a declaration or an
        // import made while standing in the child is received in the CHILD's level and the enclosing machine's vocabulary
        // is untouched.
        final BasicInstSet childInstSet = new BasicInstSet(this.instset());
        child.instset(childInstSet);
        // ... and the child's own components go into ITS rec, so that an ADDRESS read of a component slot
        // (`*</xyz/instset`) answers with the child's component exactly as the accessor does. Written into the map
        // directly rather than through at(): a rec write on a machine rec fails its own type check (objCheckAndSave
        // -> Lst.test, a null list element), which is why every component is seeded through the constructor map —
        // see AbstractMachine.withMemory — rather than assigned into a live machine.
        // The child's NETWORK is its OWN level too — the same move a third time, under the network's two
        // laws: KNOWLEDGE IS SHARED by addressing (every level reads the one roster at the root address, so
        // no plumbing here), and REACH IS NOT — peers are neither inherited from the parent (not even
        // shadowed) nor shared with children. A connection belongs to exactly the machine that connected it,
        // so a pop retracts precisely this machine's connects and a sibling never sees them.
        final NetworkUnion childNetwork = new NetworkUnion();
        // the SETTER, not just the rec: AbstractMachine caches resolvedNetwork, and the child's clone
        // carries the parent's cached field — without the setter the accessor answers the parent's
        // component forever and the rec slot is dead weight (measured: net= identity equal across push).
        child.network(childNetwork);
        child.jvm().put(uri(MEM), memory);
        child.jvm().put(uri(INSTSET), childInstSet);
        child.jvm().put(uri(NET), childNetwork);
        // THE CHILD IS CURRENT WHILE IT BOOTSTRAPS. bootstrap writes the child's own infra (its space, the
        // per-machine log sink, ~-relative state), and every one of those writes belongs to the
        // CHILD's level. Left on the parent, each self-write was received in the parent's catch-all space instead,
        // so the parent answered for the child's own address with a synthesized rec — and a sibling could not
        // read the child back at its vid, which is what `move(<child>)` resolves.
        CURRENT.set(child);
        try {
            Helper.bootstrap(child);
        } catch (final RuntimeException e) {
            // A PUSH THAT FAILS LEAVES NO FRAME BEHIND: the half-built child is unrouted and the thread is handed back
            routing.unroute(childVID, child);
            CURRENT.set(this);
            throw e;
        }
        // ... and its own PROCESSOR, NEW (Marko, 2026-11-13: never a clone, which runs no constructor), handed a
        // shallow
        // copy of this machine's: a processor indexes the computers its machine mints and holds that machine's fail
        // stacks (~::proc/comp/<n>, ~::proc/fail), and the constructor makes what it is handed its own -- an empty
        // index
        // and stack, a copy of the TRACER (the child traces as this machine did at the push, the fork the compiler's
        // typer gets below), and new meters under the ANALYZER's settings. Minted once the child's space is mounted, so
        // its write at <child>proc is the child's.
        final Processor processor = this.processor();
        final Processor childProcessor = new BasicSwarmProcessor(new LinkedHashMap<>(processor.jvm()), processor.tid(),
                                                                 Helper.part(childVID, PROC));
        childProcessor.machine(child);
        child.jvm().put(uri(PROC), childProcessor);
        // ... and its own COMPILER (Marko, 2026-11-10): a deep clone of this machine's, stages and all, so a write
        // under
        // the child's ~::compiler (its selector, a typer check) is the child's alone, and a write this machine makes
        // after the
        // push stays this machine's. The child compiles as this machine did at the push. Through the setter, which
        // drops
        // the compiler the clone carried in its cache.
        final Compiler compiler = Obj.Helper.deepClone(this.compiler()).as();
        final Analyzer inherited = compiler.analyzer();
        if (null != inherited)
            compiler.jvm().put(Analyzer.KEY, new BasicAnalyzer(new LinkedHashMap<>(inherited.jvm()), inherited.tid(), null));
        // ... and so are its typer's statistics: the deep clone copies the typer's analyzer as a java clone, which shares
        // its cells, so the child's typer counts with new meters under the settings it inherits
        final Typer typer = compiler.process().typer();
        final Analyzer typed = typer.analyzer();
        if (null != typed)
            typer.jvm().put(Analyzer.KEY, new BasicAnalyzer(new LinkedHashMap<>(typed.jvm()), typed.tid(), null));
        child.compiler(compiler);
        // ... AND ITS COMPILE CACHE STARTS WARM (Marko, 2026-12-25): the codes this machine kept answer the child's
        // texts, all but those typed where this machine stands, and from then on each machine keeps its own
        Cache.warm(this, child);
        return child;
    }

    default Machine move(final fURI machineID) {
        return Machine.current(machInstSet.Helper.machineAt(Machine.current(), machineID, "move"));
    }

    /**
     * Discard the current machine and release what it opened.
     */
    default Machine pop() {
        final Machine machine = CURRENT.get();
        if (null == machine) return this;
        // A spawned peer's lifetime is its machine's: a process this machine forked is reaped with the machine (a
        // no-op for a machine that forked none).
        RemotePeerNode.reap(machine);
        final Machine parentMachine = machine.parent();
        if (null == parentMachine) return this;
        machine.close();
        CURRENT.set(parentMachine);
        // POP DISCARDS THE ADDRESS: the route push wrote into the parent's space goes with the frame, or the closed
        // frame
        // and its components still answer at its location and the parent still routes to it. Only a move leaves a frame
        // standing at its address.
        // A parent popped first (frames move across threads) has no space left to route through, and a location pushed
        // again since routes the newer machine, whose route stays (MachineSpace.unroute)
        final MachineSpace routing = Helper.space(parentMachine);
        if (null != routing) routing.unroute(machine.vid(), machine);
        return parentMachine;
    }

    @Override
    default void close() {
        this.logger().info("closing machine %s", this.vid());
        this.network().close();
        this.memory().close();
        this.instset().close();
        this.pop();
    }

    /**
     * The machine's roster of peers. Created rather than defaulted: an absent slot must become a real roster, or
     * every peer registered into it vanishes silently.
     * <p>
     * Resolved the same way {@link #memory()} is, and for the same three reasons. A slot that already holds a
     * network is handed back <b>as itself</b> — no apply, so a component can be bound at construction, before
     * there is any machine to compile with. Whatever is resolved is written <b>back into the slot</b>, so the
     * machine ends up holding its real components rather than a default that is re-minted on every read. And a
     * deferred seed (an inst) is applied, so the older written form still works. Leaving the result unretained is what
     * kept this slot a template.
     */
    default Network network() {
        /*final Obj protoNetwork = this.atDirect(NETWORK).orThrow(MTronException.of("machine has no network: %s", this.type().vid()));
        if (protoNetwork.isCall())
            return protoNetwork.apply().as();
        return protoNetwork.clone().as();*/

        final Obj proto = this.atDirect(uri(NET));
        if (proto.isNoObj()) {
            final Network network = new BasicNetwork();
            this.at(uri(NET), network, MUTABLE);
            return network;
        } else if (proto instanceof Network) {
            return (Network) proto;
        } else {
            // an instLambda is an Inst whose isCall() is false, so the isInst() arm is what runs a deferred seed
            final Network network = (proto.isInst() || proto.isCall()) ? proto.apply().as() : proto.as();
            this.at(uri(NET), network, MUTABLE);
            return network;
        }
    }

    /**
     * @return this machine with the given instruction set bound
     */
    default Machine instset(final InstSet instset) {
        // NO close of the outgoing value: it is a COMPONENT now rather than a template, and on a pushed child the
        // value being replaced is the ENCLOSING machine's ISA — closing it would release the parent's vocabulary.
        return this.at(uri(INSTSET), instset, MUTABLE).as();
    }

    /**
     * @return the machine's compiler, creating one if the slot is unbound
     */
    default Compiler compiler() {
        final Obj protoCompiler =
                this.atDirect(COMPILER).orThrow(MTronException.of("machine has no compiler: %s", this.type().vid()));
        if (protoCompiler.isCall()) return protoCompiler.apply().as();
        return protoCompiler.as();
    }

    /**
     * @return this machine with the given compiler bound
     */
    default Machine compiler(final Compiler compiler) {
        final Machine machine = this.at(uri(COMPILER), compiler, MUTABLE).as();
        compiler.machine(machine);
        return machine;
    }

    default Machine compiler(final Call templateCompiler) {
        return this.at(uri(COMPILER), templateCompiler, MUTABLE).as();
    }

    /**
     * @return the machine's processor, creating one if the slot is unbound
     */
    default Processor processor() {
        final Obj protoProcessor =
                this.atDirect(PROC).orThrow(MTronException.of("machine has no processor: %s", this.type().vid()));
        return protoProcessor.isCall() ? protoProcessor.apply().as() : protoProcessor.as();
    }

    /**
     * @return this machine with the given processor bound
     */
    default Machine processor(final Processor processor) {
        final Machine machine = this.at(uri(PROC), processor, MUTABLE).as();
        processor.machine(machine);
        return machine;
    }

    default Machine processor(final Call templateProcessor) {
        return this.at(uri(PROC), templateProcessor, MUTABLE).as();
    }

    default Machine fetch(final fURI machineID) {
        return machInstSet.Helper.machineAt(this, machineID, "fetch");
    }

    class Helper {

        /**
         * The machine's system directory, {@code ~/sys}: plain machine data since its components became parts (ruling 12,
         * "a 2 refactors ago blemish"), held until it is retired.
         */
        public static final fURI SYS_DIR = f("sys");

        /**
         * Mount this machine's own space. The space ({@link MachineSpace}) answers the machine's location, so every
         * address of the machine resolves there: the machine itself and its parts, its components live (a fail stack, such
         * as {@code ~::proc/fail}, is written into the processor), its route table (its children), and its data
         * ({@code ~/sys/log}, {@code ~/thread}, …) in its store. Called for the root in {@link AbstractMachine}'s
         * constructor and for each child in {@link #push(fURI)}.
         * <p>
         * Everything here goes through {@code machine.memory()} or the space itself at a resolved address, because
         * bootstrap runs before the machine is reachable through {@code Machine.write} or {@code ~}.
         */
        public static Machine bootstrap(final Machine machine) {
            if (machine.hasVID()) {
                // This machine's OWN address space, at its location (MachineSpace: the machine, its parts and its data;
                // the root's also every unlocated address, ruling 9), routed through memory (Marko, 2026-11-05: putting
                // it
                // in memory is "necessary and sufficient"). It is PER MACHINE, and no machine's covers another's: the
                // data dimension is orthogonal to the machine dimension, so ::/# holds none of ::a::/# (Marko,
                // 2026-12-04), and a data space mounted below a location is more specific than the machine's space.
                // The space answers the machine at its location live, so the machine is never stored in it: a stored
                // copy
                // goes stale (a pushed child's kept the processor it had before its own, and its store unrolled the
                // parent's fails for the child's stacks).
                final MachineSpace space = new MachineSpace(machine);
                // A PARENT ROUTES ITS CHILDREN (Marko, 2026-12-05: "the root machine, like any other machine only
                // indexes
                // his children through the route=> table"): a pushed machine's space is reached through its parent's
                // route table, and only a machine with no parent, the root or one built outside push, mounts its space
                // in
                // its own memory, where it covers every location below it
                final Machine parent = machine.parent();
                if (null == parent) machine.memory().addSpace(space);
                else {
                    // a frame whose own route is gone (popped, while a thread still stands in it) can route no child
                    final MachineSpace routing = Helper.space(parent);
                    if (null == routing)
                        throw MTronException.of("%s is routed nowhere (popped), so %s cannot be pushed from it",
                                                parent.vid(), machine.vid());
                    routing.route(machine.vid(), space);
                }
                // THE NETWORK ANSWERS BELOW ITS BRANCH, through the machine's space: every field at its own address and
                // a peer or a listener at its key's path, held in the network's store, and a noobj write on a member
                // that member's retraction. mount sets the network's pattern to the branch; the network is not a space
                // in memory.
                if (machine.network() instanceof BasicNetwork network) network.mount(machine);
                // this machine's log sink, in its space's ~/sys: a machine with none answers noobj, and
                // GraphittyObjLogger.doLog then logs every level
                final fURI sys = machine.vid().resolve().extend(Helper.SYS_DIR);
                final fURI vid = sys.extend(LOGG);
                GraphittyObjLogger.setLogger(Helper.LOG_SINK);
                space.write(vid, LogObj.sink(Helper.logLevels(machine), vid));
            }
            return machine;
        }

        /**
         * THE VM'S EXECUTOR, read at {@code ~::proc/executor} from the root machine: {@code noobj} when this VM has
         * none. It is the VM's, so a caller standing in a pushed frame still reaches it — the frame only says where
         * the work runs.
         */
        public static Obj executor() {
            final Machine root = Machine.root();
            return null == root || !root.hasVID()
                    ? noobj()
                    : Machine.read(f().machine(List.of("", PROC)).extend(EXECUTOR));
        }

        /**
         * FILE THE VM'S EXECUTOR below the machine's processor, {@code ~::proc/executor}, once, for the root machine.
         * It goes below {@code ::proc} and not beside {@code ~/sys/log}: publication and subscription are the
         * processor's traffic, and the machine space's {@code subq} answers every address below {@code ::}, so the
         * stream needs no second address. Called once the components are adopted, because a write below a component
         * needs it mounted.
         */
        public static void mountExecutor(final Machine machine) {
            if (null != machine.parent() || !machine.hasVID())
                return;
            final fURI address = f().machine(List.of("", PROC)).extend(EXECUTOR);
            final MachineSpace machineSpace = Helper.space(machine);
            if (null != machineSpace)
                machineSpace.write(address, new Executor(null, address));
        }

        /**
         * A MACHINE'S OWN SPACE: the root's is in its memory's index, at its location, and every other machine's is
         * routed by its parent's (Marko, 2026-12-05), so it is found from the root, one label at a time.
         */
        public static MachineSpace space(final Machine machine) {
            final Machine parent = machine.parent();
            if (null == parent)
                return machine.memory().spaces().jvm().get(uri(machine.vid())) instanceof MachineSpace space ? space :
                        null;
            // a machine below a popped one is routed nowhere: frames move across threads, so any ancestor may be gone
            final MachineSpace above = space(parent);
            return null == above ? null : above.child(machine.vid());
        }

        /**
         * Evaluate a source FILE as a program: read it, parse it, run each statement in turn.
         */
        public static Obj evaluate(final File file) {
            try {
                return Machine.evaluate(Files.readString(file.toPath()));
            } catch (final IOException e) {
                return MTronException.of(e).asFail();
            }
        }

        /**
         * Evaluate a source FILE statement by statement, reporting the statement that failed.
         * <p>
         * Parsing and applying are INTERLEAVED: a statement is parsed, applied, and only then is the
         * next one read. That ordering is required, not stylistic — a boot statement's construction can
         * have side effects (a {@code @vid} write mounts a space, e.g. the console), and those effects
         * must be in place before the next statement is read.
         */
        public static Stream<Obj> evaluate(final File file, final Consumer<FileParseError> exhandler)
                throws IOException {
            return evaluate(Files.readString(file.toPath()), exhandler);
        }

        /**
         * Evaluate an already-read source with the same statement order and diagnostics. The statements are the ones
         * {@link mParser#endParser()} reads from the text, so a {@code ;} in a str, a comment, a bracketed uri or a
         * body ends none, and a statement that fails is reported at its line: a parse fault at the line it names.
         */
        public static Stream<Obj> evaluate(final String source, final Consumer<FileParseError> exhandler) {
            final List<String> lines = source.lines().toList();
            final String normalized = String.join("\n", lines);
            return mParser.endParser().parse(normalized).<List<Token>>get().stream().map(statement -> {
                // A STATEMENT IS READ WHERE IT STANDS IN THE FILE: the lines and columns before it are read as blank, so
                // a fault or a refused construction states the file's line and column, not the statement's own
                final String before = "\n".repeat(statement.getLine() - 1) + " ".repeat(statement.getColumn() - 1);
                final Obj parsed = mParser.parse(before + statement.getInput());
                if (parsed.stream().anyMatch(Obj::isFail)) {
                    // the statement did not parse: report it and take the next statement
                    final mParser.ParseFault fault = mParser.faultOf(parsed);
                    final int line = null == fault ? statement.getLine() - 1 : fault.line() - 1;
                    exhandler.accept(new FileParseError(line, lines.get(line), parsed.asFail().asException()));
                    return noobj();
                }
                try {
                    // a statement applied by itself constructs its literals, as an instruction constructs its arguments
                    return Obj.Helper.construct(parsed).apply();
                } catch (final Exception e) {
                    final int line = statement.getLine() - 1;
                    exhandler.accept(new FileParseError(line, lines.get(line), e));
                    return noobj();
                }
            }).filter(o -> !o.isNoObj());
        }

        /**
         * A statement of a source file that failed, with its line and the source it came from.
         */
        public record FileParseError(int lineNumber, String lineString, Exception parseException) {
        }

        /**
         * every started discovery source, closed with the VM
         */
        private static final List<Closeable> SOURCES = new ArrayList<>();

        /**
         * stop every discovery source — a responder that outlives the VM keeps announcing a dead address
         */
        public static void closeSources() {
            synchronized (SOURCES) {
                SOURCES.forEach(CommonUtil::close);
                SOURCES.clear();
            }
        }

        /**
         * CANONICALIZE A WRITTEN FORM — the ONE access point a short name is turned into the address it denotes. The composition
         * lives with the contract ({@link Component.Prefix.Helper#align(Machine, fURI)}); this method is the gateway
         * every caller knows, and every boundary that accepts an address asks it: {@link Machine#read},
         * {@link Machine#write}, the network's membership lookup, the connect, and the plan's place designators.
         * <p>
         * Each component owns the slot it can match, and only that slot: the ISA keeps the <b>scheme</b> prefixes
         * ({@code math:cos} → {@code /m/math/inst/cos}) because an import is what gave the name, and the network keeps
         * the <b>authority</b> prefixes ({@code //ginger/a} → {@code ws://ginger.local:8555/a}) because a peer is
         * what the name reaches. The two slots cannot collide, so the order they are asked in never matters — which
         * is what keeps this a canonicalization rather than a precedence ladder — and a second pass is the identity,
         * so a boundary may align defensively.
         * <p>
         * A scheme-less, host-less vid passes through untouched: {@code alignPrefix} normalizes to coefficient one,
         * which must not be imposed on an ordinary read, and a RELATIVE name stays relative — "in the machine" is
         * memory's contract to interpret, not this access point's.
         *
         * @param machine the machine whose components hold the tables ({@code null} passes the vid through)
         * @param vid     the address as written
         * @return the address the written form denotes, or {@code vid} itself when no table holds it
         */
        public static fURI align(final Machine machine, final fURI vid) {
            // THE COMPOSITION LIVES WITH THE CONTRACT (Component.Prefix.Helper.align): this method is the gateway
            // every caller knows, and the slot rules stay on the components that own them.
            return Component.Prefix.Helper.align(machine, vid);
        }

        /**
         * Resolve a machine ADDRESS against the machine it is written in — the ONE definition of what {@code ..} and
         * {@code ~} mean to a machine instruction, shared by {@link Machine#push(fURI) push}, {@code move} and
         * {@code pop} so the three cannot drift apart.
         * <p>
         * A MACHINE IS NAMED ONLY BY A LOCATION (rulings 10 and 11, docs/design/furi-location-data.md): {@code ::a::b::}
         * from the host's root, {@code ~::b::} from here, {@code ~} (or {@code ~::}) here itself and {@code ~::..} the
         * machine above. A path names data and a label left unclosed names a part ({@code ::a::proc}), so both are
         * refused, as is a location with data after it. The traversal is over the machine part's labels: {@code ..} pops one,
         * so {@code ~::..::b::} is the sibling b, and a traversal past the root reaches the anti-machine, refused (ruling 18). A machine with no vid
         * has nothing to traversal from, so its {@code ~} is the root.
         *
         * @param here   the machine the address is written in, whose location {@code ~} names
         * @param target the address as written
         * @return the closed location, or {@code here}'s own vid when the target is null
         */
        public static fURI machineAddress(final Machine here, final fURI target) {
            if (null == target) return null == here ? null : here.vid();
            // A WRITTEN FORM MAY BE A NAME, so canonicalize BEFORE the arithmetic: `push(<//worker::a::>)` and
            // `move(<//worker::a::>)` must mean the same place, and push/pop have no compile-time extractor to lean on
            // the way move does. One access point (align), so a name resolves the same way wherever a frame is addressed.
            final fURI address = align(here, target);
            // a traversal past the root names no machine on any host: a peer's anti-machine is refused here, before the wire
            // address below is taken as written (the location a cut ships keeps only the machine labels, so it would be received
            // at
            // the peer's root)
            if (address.s().isNeg()) throw MTronException.of(
                    "%s refers to the anti-machine which exists in theory, but in practice does not.", address);
            // a wire address names a peer across a process boundary, not a place in this tree: taken as written
            if (address.hasScheme() || address.hasHost()) return address;
            final fURI located =
                    Helper.locate(null == here || null == here.vid() ? machInstSet.ROOT_MACHINE_VID : here.vid(),
                                  address);
            // a location past the root is the anti-machine (Marko, 2026-12-05), which no frame can be made at, entered
            // or
            // discarded
            if (located.s().isNeg()) throw MTronException.of(
                    "%s refers to the anti-machine which exists in theory, but in practice does not.", located);
            // ... and a frame is one machine: a location counted by a point (::a::{-1}, since a location's point reads
            // after
            // its closing) or by a span past one names no single frame
            if (!located.s().isOne() || !located.p().isOne())
                throw MTronException.of("%s is a location counted %s, and a frame is one machine", located,
                                        located.c());
            final List<String> labels = located.machine();
            if (labels.isEmpty() || !located.path().isEmpty()) throw MTronException.of(
                    "%s names no machine: a machine is a location, ::a::b:: from the root or ~::b:: from here (rulings 10 and 11)",
                    target);
            if (labels.size() > 1 && !labels.getLast().isEmpty())
                throw MTronException.of("%s names a part, not a machine: a machine closes with :: (ruling 11)", target);
            return located;
        }

        /**
         * AN UPDATE IS APPLIED WHERE IT IS WRITTEN (Marko, 2026-12-21: "get whats at the uri, apply it to the obj, and
         * put the result back at the uri"): {@code <x?update> -> |plus(2)} comes through the access point as any write
         * does, and at its end, past the network, applies the written code to x, read anchored as {@code @x} reads it.
         * The anchored answer writes itself back as any anchored change does ({@link Obj.Helper#objCheckAndSave}: a vid
         * and a changed jvm), so {@code plus(0)} writes nothing and {@code count()} leaves x as it was; a value is no
         * code, and returns itself. A route that writes x to another location ships the update to its owner, where it
         * is received again and applied. A store applies its updates one at a time, so two updates of one slot
         * never read the same old value.
         */
        static Obj update(final Machine machine, final fURI vid, final Obj obj) {
            final fURI address = vid.removeQ(UPDATE);
            final Space space = machine.memory().findSpace(address);
            if (null != space && !Space.Helper.places(space.routes(), address, true).isEmpty())
                return machine.memory().write(vid, obj);
            synchronized (null == space ? machine.memory() : space) {
                final Obj held = Space.Helper.anchorRead(Machine.read(address), address.removeQ(HOP));
                return obj.isCall() ? Machine.evaluate(held, MCode.code(obj.asCall())) : obj.apply(held);
            }
        }

        /**
         * A MERGE APPENDS WHERE IT IS WRITTEN (Marko, 2026-12-21: "?merge gives you append"): {@code <x?merge> -> v}
         * stores x's value plus v, the sum the rec ring's plus is ({@link Poly.Helper#mergeObjRecursion}): recs join
         * key by key, an empty slot takes v, and any other two values are both kept, so a value merged twice counts
         * twice. Two locations that each wrote part of one key's value both keep their part, where a write keeps the
         * last. A keyed value merged at a branch merges key by key, as a branch write lays it out, and a route that
         * writes x to another location ships the merge to its owners, a set split by its keys. A store applies its
         * merges one at a time, so none is lost.
         */
        static Obj merge(final Machine machine, final fURI vid, final Obj obj) {
            final fURI address = vid.removeQ(MERGE);
            final Space space = machine.memory().findSpace(address);
            if (null != space && !Space.Helper.places(space.routes(), address, true).isEmpty())
                return machine.memory().write(vid, obj);
            if (address.isBranch() && obj.isRec()) {
                obj.asRec().elements().forEach(entry -> merge(machine,
                                                              address.qLess().extend(Space.Helper.keyPath(entry.first())).asNode().q(vid.qMap()), entry.secondDirect()));
                return obj;
            }
            // the sum replaces the slot: a plain write into a rec's slot would append it to the bag the slot holds
            synchronized (null == space ? machine.memory() : space) {
                Machine.write(address.addQ(REPLACE), Poly.Helper.mergeObjRecursion(Space.Helper.detach(Machine.read(address)), obj));
                return obj;
            }
        }

        /**
         * whether a write names the condition its replace holds to: a {@code ?replace} with a value
         */
        public static boolean conditional(final fURI vid) {
            final String condition = vid.q(REPLACE);
            return null != condition && !condition.isEmpty();
        }

        /**
         * A REPLACE THAT NAMES A CONDITION WRITES ONLY WHERE IT HOLDS (Marko, 2026-12-21: "?replace gives you write,
         * writeIfEmpty, writeIfNotEmpty, writeOnCompare"). Each term of the value is a condition on the slot: min (max)
         * holds where the value is less (greater) than the slot's, or the slot is empty, and any other term's point
         * coefficient is the count of values the slot may hold, {@code noobj} ({0}) an empty slot and {@code {1,}_} a held
         * one. A write that holds replaces the slot and returns its obj; one that does not writes nothing and returns
         * noobj, so what streams on from a run of them is the writes that held. A keyed value at a branch holds key by
         * key and returns the keys written, and a route ships it to its owners. A plain ?replace is the space's own.
         */
        static Obj replace(final Machine machine, final fURI vid, final Obj obj) {
            final fURI address = vid.removeQ(REPLACE);
            final Space space = machine.memory().findSpace(address);
            if (null != space && !Space.Helper.places(space.routes(), address, true).isEmpty())
                return machine.memory().write(vid, obj);
            if (address.isBranch() && obj.isRec()) {
                final List<Rel> received = obj.asRec().elements().map(Obj::asRel)
                        .filter(entry -> !replace(machine, address.qLess().extend(Space.Helper.keyPath(entry.first())).asNode()
                                .q(vid.qMap()), entry.secondDirect()).isNoObj())
                        .toList();
                return received.isEmpty() ? noobj() : MRec.rec(received.stream());
            }
            @SuppressWarnings("unchecked") final Obj condition = vid.qValue(REPLACE, (Class<Obj>) (Class<?>) Lst.class);
            synchronized (null == space ? machine.memory() : space) {
                final Obj held = Space.Helper.detach(Machine.read(address));
                if (!(condition.isLst() ? condition.asLst().elements() : Stream.of(condition)).allMatch(term -> holds(term, held, obj)))
                    return noobj();
                Machine.write(address.addQ(REPLACE), obj);
                return obj;
            }
        }

        private static boolean holds(final Obj term, final Obj held, final Obj obj) {
            final String name = term.isUri() ? term.uriValue().toString() : term.isStr() ? term.strValue() : "";
            if (MIN.equals(name) || MAX.equals(name))
                return held.isNoObj() || (MIN.equals(name) ? ordered(obj, held) < 0 : ordered(obj, held) > 0);
            return cInt.of(held.stream().mapToLong(member -> Obj.Helper.copies(member).bound()).sum()).within(term.c());
        }

        @SuppressWarnings("unchecked")
        private static int ordered(final Obj value, final Obj held) {
            final Object x = value.jvm();
            final Object y = held.jvm();
            if (x instanceof Long a && y instanceof Long b) return Long.compare(a, b);
            if (x instanceof Number a && y instanceof Number b) return Double.compare(a.doubleValue(), b.doubleValue());
            if (x instanceof Comparable && null != y && x.getClass().equals(y.getClass()))
                return ((Comparable<Object>) x).compareTo(y);
            throw MTronException.of("min and max compare two ordered values, not %s and %s", value, held);
        }

        /**
         * Whether {@code vid} is written from HERE (§6): {@code ~}, here's data {@code ~/x}, or a location or part traversed
         * from here, {@code ~::proc/fail}.
         */
        public static boolean fromHere(final fURI vid) {
            return vid.hasPrefix(f("~")) || (vid.hasMachine() && "~".equals(vid.machine().getFirst()));
        }

        /**
         * WHERE AN ADDRESS'S MACHINE PART POINTS (§6, ruling 11), absolute: its labels traversed from the root ({@code ::})
         * or from {@code home} ({@code ~}), a {@code ..} popping one, and each {@code ..} at the root a step into the
         * anti-machine, the span -n after n steps (ruling 18 as Marko refined it, 2026-12-05: "it's {-n} for each
         * backwards step past the root"), which whatever needs a machine there refuses. From {@code ::a::b::},
         * {@code ~::proc/fail} is {@code ::a::b::proc/fail}, {@code ~::..::c::} the sibling {@code ::a::c::}, {@code ~::}
         * and {@code ~} here itself, and {@code ~/x} here's data, {@code ::a::b::/x}. An address that names no machine
         * part and does not start at {@code ~} is answered as written. The traversal runs only for an address written from
         * here: memory asks it on every read, so an absolute address passes through untouched.
         */
        public static fURI locate(final fURI home, final fURI vid) {
            final List<String> written = vid.machine();
            if (written.isEmpty()) return !vid.hasPrefix(f("~")) ? vid :
                    vid.equals(f("~")) ? home : home.extend(vid.pretract(1)).resolve();
            if (!"~".equals(written.getFirst()) && !written.contains("..")) return vid;
            final List<String> base = written.getFirst().isEmpty() ? List.of("") : home.machine();
            final List<String> labels = new ArrayList<>(base.subList(0, Math.max(1, base.size() - 1)));
            int pastRoot = 0;
            for (final String label : written.subList(1, written.size()))
                if ("..".equals(label)) {
                    if (1 == labels.size()) pastRoot++;
                    else labels.removeLast();
                } else if (!label.isEmpty() && !".".equals(label)) labels.add(label);
            // a location closes, a part does not: ~::.. and ~:: are machines, ~::proc a part
            if (labels.size() > 1 &&
                    (1 == written.size() || written.getLast().isEmpty() || "..".equals(written.getLast())))
                labels.add("");
            final fURI located = vid.machine(labels);
            return 0 == pastRoot ? located : located.s(located.s().mult(cInt.of(-pastRoot)));
        }

        /**
         * A MACHINE'S PART (ruling 11): the label one past its location, {@code ::a::b::} and {@code proc} making
         * {@code ::a::b::proc} and the root's {@code ::proc}. A component is a part, and so is a space's route table.
         */
        public static fURI part(final fURI location, final String label) {
            return location.mult(fURI.Singleton.empty().machine(List.of("", label)));
        }

        /**
         * The location one machine up, the root saturating: {@code ::a::b::} is below {@code ::a::}, and {@code ::a::}
         * below {@code ::}.
         */
        public static fURI up(final fURI location) {
            final List<String> labels = location.machine();
            return labels.size() <= 3 ? machInstSet.ROOT_MACHINE_VID : fURI.Singleton.empty()
                    .machine(Stream.concat(labels.subList(0, labels.size() - 2).stream(), Stream.of("")).toList());
        }

        /**
         * EVALUATE AT A MACHINE, SCOPED — the {@code finally} that {@link Machine#move(fURI)} is a statement of but
         * does not do: the body runs with this thread standing at the target, and the thread is put back where it
         * stood when the body returns <em>or throws</em>. Reach for it when the perspective is a TOOL rather than a
         * fact: a test evaluating several independent programs, a planner trying a program at a candidate place —
         * anything that must not leave its caller re-homed, which is exactly what a shipped program containing
         * {@code move} would otherwise do.
         * <p>
         * The address is resolved by {@link machInstSet.Helper#machineAt}, the same {@code .}/{@code ..}/{@code ~}
         * arithmetic {@code push} and {@code move} use, so a relative target is written against the caller's machine
         * and a target that names no machine throws — with the caller's perspective restored either way.
         * <p>
         * THREAD-LOCAL BY CONSTRUCTION: {@code CURRENT} is per thread, so the body must run on this one. Handing it to
         * an executor gives the worker the perspective it starts with, not the one set here.
         *
         * @param machineID the machine to stand in, in {@code move}'s address language
         * @param body      what to evaluate there
         * @param <T>       the body's answer type
         * @return whatever the body returned
         */
        public static <T> T evalAt(final fURI machineID, final Supplier<T> body) {
            final Machine here = Machine.current();
            try {
                Machine.current(machInstSet.Helper.machineAt(here, machineID, "evalAt"));
                return body.get();
            } finally {
                Machine.current(here);
            }
        }

        /**
         * The same scope for a machine already in hand: no address arithmetic, no re-resolution — for a caller that
         * has the machine (a test's starting perspective, a decision's target) and only needs the body bracketed.
         */
        /**
         * THE MACHINE A RELATIVE URI IS READ AND WRITTEN BY (§8): its location, resolved as {@code move} resolves one, or
         * fail::T where no machine is (Marko, 2026-12-21: "I'd keep the missing machine fail::T (like // can't find
         * host)").
         */
        static Obj owner(final Machine here, final fURI relative) {
            final fURI where = Helper.machineAddress(here, relative.location());
            final Obj owner = machInstSet.ROOT_MACHINE_VID.equals(where) ? Machine.root() : Machine.read(where);
            return owner.isMachine() ? owner :
                    fail("%s is not reachable from %s: no machine is at %s", relative, here.vidOrTid(), where);
        }

        public static <T> T evalAt(final Machine machine, final Supplier<T> body) {
            final Machine here = Machine.current();
            try {
                Machine.current(machine);
                return body.get();
            } finally {
                Machine.current(here);
            }
        }

        /**
         * The {@code ~}-relative log sink, left unexpanded so {@code GraphittyObjLogger} reads each machine's own.
         */
        public static final fURI LOG_SINK = f("~/sys/log");

        /**
         * The levels a machine's log sink starts with — the enclosing machine's, else the boot profile's default.
         */
        static Rec logLevels(final Machine machine) {
            final Machine enclosing = machine.parent();
            if (null != enclosing && enclosing.hasVID()) {
                // the enclosing machine's own sink, in its space's store
                final Obj sink = enclosing.memory().read(enclosing.vid().resolve().extend(SYS_DIR.extend(LOGG)));
                if (sink.isRec()) {
                    final Obj levels = sink.asRec().at(uri(LEVEL));
                    if (levels.isRec()) return levels.asRec();
                }
            }
            return BootLoader.LOG_LEVELS;
        }

        /**
         * INSTRUCTION MEMORY IS BEING READ — this thread is inside the instset hop of {@link Machine#read(fURI)}. A
         * read made FROM an ISA read is a data read: answering one resolves the dom/rng types of the pattern, and
         * resolving a type is itself a read, so without this the hop re-entered itself until the stack died
         * (measured: seven StackOverflowErrors in MachPushTest, where reads happen while a machine is mid-construction
         * and memory has not been populated yet).
         */
        /**
         * An instruction set can add an overload to a family owned by another set. Include those declarations when
         * memory has already answered the family, without letting instruction memory shadow an ordinary data read.
         */
        private static Obj withInstructionDeclarations(final Machine machine, final fURI name, final Obj answer) {
            // a stream of unknown count ({*}, a LazyObjs) is no contract and is never read to ask: a member looked at
            // is a member taken
            if (!name.isNode() || name.hasPattern() || name.hasNonDomRngQ() || answer.isObjs() && null == answer.c().max()
                    || !answer.stream().allMatch(Obj::isObjInst)) return answer;
            final fURI family = machine.memory().redirect(name, true);
            final List<Obj> contracts = answer.stream().toList();
            if (contracts.stream().anyMatch(contract -> !family.basePath().equals(contract.tid().basePath())))
                return answer;
            // A library may answer before the instruction set. For an identical signature the nearest
            // declaration wins, including one inherited from an enclosing machine. Keep the library order.
            // A DATA SPACE'S ANSWER IS NOT A LIBRARY: an instruction written into a memspace is the nearer
            // override and keeps its body, as instruction memory must not shadow an ordinary data read.
            final boolean fromInstructionSet = machine.memory().findSpace(family) instanceof InstSet;
            final Map<fURI, Inst> declarations = new LinkedHashMap<>();
            machine.instset().insts(family).forEach(inst -> declarations.putIfAbsent(inst.tid(), inst));
            List<Obj> replacements = null;
            for (int i = 0; i < contracts.size(); i++) {
                final Inst contract = contracts.get(i).asInst();
                final Inst nearest = declarations.remove(contract.tid());
                if (!fromInstructionSet || null == nearest || !nearest.hasf() || nearest.f() == contract.f()
                        || !Inst.Helper.signature(nearest).equals(Inst.Helper.signature(contract))) continue;
                if (null == replacements) replacements = new ArrayList<>(contracts);
                replacements.set(i, nearest);
            }
            final Obj visible = null == replacements ? answer : objs(replacements);
            final Collection<Inst> missing = declarations.values();
            if (missing.isEmpty()) return visible;
            final Type dom = family.hasDom() ? T(family.dom()) : null;
            final Type rng = family.hasRng() ? T(family.rng()) : null;
            final List<Inst> additional = Typer.Helper.admitted(missing.stream(), family, dom, rng, true).toList();
            return additional.isEmpty() ? visible : objs(Stream.concat(visible.stream(), additional.stream()));
        }

        private static final ThreadLocal<Boolean> READING_INSTRUCTION_MEMORY = ThreadLocal.withInitial(() -> false);

        static boolean isReadingInstructionMemory() {
            return READING_INSTRUCTION_MEMORY.get();
        }

        static void readingInstructionMemory(final boolean reading) {
            READING_INSTRUCTION_MEMORY.set(reading);
        }

        /**
         * The zero machine: no spaces, components or route table, and every mutator a no-op, so nothing written
         * against it can reach a live machine. It is the fallback {@link Machine#root()} serves before boot, and
         * constructing it has no side effects.
         */
        public static final class Machine0 extends MRec implements Machine {
            private static final Machine0 INSTANCE = new Machine0();

            public static Machine0 single() {
                return INSTANCE;
            }

            private Machine0() {
                super(Map.of(), MACH_MACHINE_TID.zero(), null);
            }

            @Override
            public Machine parent() {
                return null;
            }

            @Override
            public Machine parent(final Machine parent) {
                return this;
            }

            @Override
            public void close() {
            }

            private Memory memory = null;

            @Override
            public Memory memory() {
                if (null == this.memory) this.memory = new BasicMemory();
                return this.memory;
            }

            private Network network = null;

            @Override
            public Network network() {
                if (null == this.network) this.network = new BasicNetwork();
                return this.network;
            }

            private InstSet instset = null;

            @Override
            public InstSet instset() {
                if (null == this.instset) this.instset = new BasicInstSet();
                return this.instset;
            }

            // instruction sets load before the root machine is minted, and resolution goes through the current
            // machine's compiler, so the bootstrap answers one as it answers its other components
            private Compiler compiler = null;

            @Override
            public Compiler compiler() {
                if (null == this.compiler) this.compiler = BasicCompiler.defaults();
                return this.compiler;
            }

            public Obj read(final fURI vid) {
                return noobj();
            }

            public Obj write(final fURI vid, final Obj obj) {
                return noobj();
            }
        }
    }
}
