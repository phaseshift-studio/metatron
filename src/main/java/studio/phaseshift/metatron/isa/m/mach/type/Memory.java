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

import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.space.noobjSpace;
import studio.phaseshift.metatron.isa.m.space.variableStack;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.TypeGraph;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.MTronException;

import java.io.Closeable;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.Tokens.QPROC;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The <b>Memory</b> component of a Machine: the address space a machine holds, in both of its aspects.
 * <p>
 * It is a {@link Rec} — via {@link Component} — for a reason that is not structural convenience: memory
 * is <em>reflected into mtron</em>, so the language that composes machines can read and write it. A component
 * reachable only through Java accessors is invisible to the language that is supposed to be in control of it.
 * <p>
 * The two aspects are separated by {@link fURI#isAbsolute()} and nothing else:
 * <ul>
 *   <li><b>relative</b> — the bindings of the frame you are in. A name, shadowed by the innermost frame that
 *       declared it, visible only while that frame is on the stack, never addressable by anyone else.</li>
 *   <li><b>absolute</b> — the index of spaces. An address, resolved to the space that covers it. A space created
 *       in a frame belongs to that frame, and is reachable by its peers for exactly as long as the frame
 *       lives.</li>
 * </ul>
 * <b>Two projections, one chain.</b> {@link #spaces()} and {@link #stack()} traversal the <em>same</em> parent chain
 * and call themselves on each parent — one gathers the absolute index, the other the relative bindings. They
 * differ only in the combine rule, and the rule follows from what they hold: a pattern is a question whose answer
 * may be spread across the whole chain, so it merges; a name is a single thing, so the innermost owner wins.
 * <p>
 * <b>What is per-level and what is composed.</b> {@link #findSpace} answers for <em>this level only</em> and
 * returns null on a miss, which is what makes it the right primitive for a traversal that must not stop early.
 * {@link #getSpaceFor} is the contract callers depend on. {@link #spaces()} materializes, so it is for reflection
 * and never for resolution — {@code getSpaceFor} is the hottest call in the machine and must not build a map.
 * <p>
 * Memory never <em>renames</em> an address. Prefix alignment belongs to the ISA and authority dispatch belongs to
 * the {@link Network}; both happen before the handoff, so a memory receives an address that is already localized
 * and already aligned.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Memory extends Space, Component, Component.Prefix, Closeable {

    /**
     * A Memory claims EVERYTHING it presents: its jurisdiction is the world of spaces it facades, so its pattern is
     * ALL. This is what distinguishes it from the spaces it holds, each of which claims only its own subgraph.
     */
    @Override
    default fURI pattern() {
        return ALL;
    }

    /**
     * A Memory's JVM context is its own rec map.
     */
    @Override
    default Object sjvm() {
        return this.jvm();
    }

    /**
     *
     * The route table is a memory rec entry ({@code route => [=>]}).
     */
    @Override
    default Map<Uri, Obj> routes() {
        return Map.of();
    }

    fURI redirect(final fURI vid, final boolean big);

    void registerRedirect(final fURI small, final fURI big);

    void unregisterRedirect(final fURI small, final fURI big);

    /**
     * NAME A URI BY ITS LAST SEGMENTS (Marko, 2026-12-27: "register a prefix using 3 parameters: the full uri to prefix,
     * the prefix value, the 'negative depth' at which the prefix value is applied"): the short name is the uri's last
     * {@code depth} segments, after the prefix value when there is one, so {@code /tp3/modern/person/prop} at depth 2
     * is {@code person/prop}, and {@code tp3:person/prop} with the prefix value {@code tp3}.
     */
    default void registerPrefix(final fURI big, final String prefix, final int depth) {
        this.registerRedirect(shortName(big, prefix, depth), big);
    }

    /** Unname a uri named by {@link #registerPrefix(fURI, String, int)}. */
    default void unregisterPrefix(final fURI big, final String prefix, final int depth) {
        this.unregisterRedirect(shortName(big, prefix, depth), big);
    }

    /**
     * THIS LEVEL's short-name rows, {@code <name> => <path>}: the preferred home of each name, the same winner
     * {@link #redirect(fURI, boolean)} prefers. The resolver's table stays the implementation's; this is the prefix
     * contract's view of it, so {@link Component.Prefix.Helper} builds the parental view over a memory exactly as it
     * does over a network's authorities or an ISA's scheme aliases.
     */
    @Override
    Rec prefixes();

    /**
     * THE LEVEL ABOVE this memory (the union's enclosing level), or null at the root.
     */
    @Override
    default Component.Prefix previousLevel() {
        return this.previous();
    }

    @Override
    default Component.Prefix on(final Machine machine) {
        return machine.memory();
    }

    /**
     * DECLARE a short name HERE — the prefix contract's written form of {@link #registerRedirect(fURI, fURI)}. A name may
     * denote several paths; the redirects table keeps them all and the prefix view names the preferred one.
     */
    @Override
    default Obj registerPrefix(final fURI name, final fURI value) {
        // A REDIRECT'S HOME IS A PATH: a relative value names nothing outside this very level, so it is not a row
        if (value.isRelative())
            return noobj();
        this.registerRedirect(name, value);
        return uri(value);
    }

    /**
     * WITHDRAW this level's row for {@code name} — the binding the prefix view reports, never a parent's.
     */
    @Override
    default Obj unregisterPrefix(final fURI name) {
        final Obj held = this.prefixes().at(name);
        if (held.isNoObj())
            return noobj();
        this.unregisterRedirect(name, held.uriValue());
        return held;
    }

    /**
     * RESOLVE a short name to its home path ({@code cos} to {@code /m/inst/cos}); a written form memory does not name is
     * answered unchanged, so a caller may align unconditionally.
     */
    @Override
    default fURI alignPrefix(final fURI id) {
        return this.redirect(id.one(), true);
    }

    /**
     * THE CANDIDATE PATHS a short name may denote, in the order {@link #redirect} prefers them — the whole set the
     * winner is chosen from.
     * <p>
     * A prefix resolver knows the ROOT its name must resolve under ({@code math:cos} must stay under {@code /m/math}), so
     * "which of these home names lives there" is the question it asks; {@code redirect}'s winner is the wrong answer
     * to that question, because the winner may belong to another vocabulary entirely.
     *
     * @param small the short name as written
     * @return the full paths that name may denote; empty when it denotes none
     */
    default Set<fURI> redirects(final fURI small) {
        return Set.of();
    }

    /**
     * REWRITE A NAME — the deliberate, slow write behind the exposed name index. Everything that resolves a short name
     * reads this table, so a rewrite changes what the name MEANS for every reader: it prunes the name's old reverse
     * rows, remaps it, and bumps the table version so the projection follows. Callers should expect to feel it.
     *
     * @param name the short name to retarget
     * @param path its new home ({@code null} to unbind the name)
     * @return the exposed index, after the swap
     */
    default Obj redirect(final fURI name, final fURI path) {
        throw MTronException.of("%s does not expose a rewritable name index", this.vid());
    }

    /**
     * The argument frames of the bodies being evaluated, one stack per thread (the old {@code Router.THREAD_STACK}):
     * each instruction whose body is written in mtron pushes its computed args and, above them, its lhs and args
     * (Processor.invoke), and a read traversals the frames innermost first. A java body reads its args from the
     * instruction and pushes nothing. A sigil-addressed namespace, never a name scope, which is why it is not a
     * {@code Space}: it has no addresses, no index, and no qprocs.
     */
    ThreadLocal<variableStack> ARG_STACK = ThreadLocal.withInitial(() -> new variableStack(fURI.Singleton.f("+/#")));

    /**
     * this thread's arg stack — see {@link #ARG_STACK} for why it exists and why it is temporary
     */
    static variableStack argStack() {
        return ARG_STACK.get();
    }

    /**
     * A RELATIVE URI IS ITS MACHINE'S (Marko, 2026-12-21: "it should move to ::a:: and dereference the x on a"): this
     * thread's arg frames are set aside while {@code body} reads one, so x is the machine's variable, never an arg of the
     * body that reads it, and they are put back after.
     */
    static <T> T withoutArgs(final Supplier<T> body) {
        return argStack().withoutArgs(body);
    }

    /**
     * Read through the chain: a relative vid resolves as a binding, an absolute one to the space that covers it.
     * The routing rule lives here and only here, so every level of memory routes identically.
     */
    /*default Obj read(final fURI vid) {
        // "here" has no written form in either aspect below: it is the zero displacement, so it names no entry in the
        // frame chain and no path in the space index. Resolve it to the CURRENT FRAME's address (or the root's when
        // no frame is live) and let the ordinary absolute path do the work — which is exactly the semantics wanted:
        // inside a frame `.` is that frame's interior, at the root it is the root's.
        if (vid.isId())
            return this.readAbsolute(hereVID());
        return (vid.isAbsolute() || vid.hasScheme() || vid.hasHost()) ? this.readAbsolute(vid) : argStack().read(vid);
    }*/

    /**
     * the key memory's q-procs are read under, read directly on every access memory routes
     */
    Obj Q = uri(QPROC);

    /**
     * AN ACCESS THIS MEMORY HANDS TO THE SPACE THAT COVERS IT passes through this memory's own q-procs (Marko,
     * 2026-11-23): memory is a space whose addresses are its spaces, so its {@code ?analq} measures each space it routes
     * to, the access counted at the space's address (its mount, else its pattern's root). THE GATE COMES FIRST: a memory
     * that declares no q-procs reads one map entry and builds nothing, and a {@code q} that holds anything but q-procs
     * (a bad write) is taken for none, so it cannot break every access memory routes. An access that asks a q-proc
     * ({@code ?docq}, {@code ?subq}) passes straight through, as a space's own analq leaves it unmeasured; one with any
     * other query ({@code ?k=v}) is an access to the space like any other.
     */
    default Obj through(final Space space, final fURI vid) {
        return vid.hasQProc() || !(this.jvm().get(Q) instanceof Lst qs && !qs.isEmpty() && qs.elements().allMatch(QProc.class::isInstance))
                ? space.read(vid)
                : QProc.Layer.read(this, null != space.vid() ? space.vid() : space.pattern().retractPattern(), () -> space.read(vid));
    }

    /**
     * a write this memory hands to the space that covers it, through this memory's own q-procs: see {@link #through(Space, fURI)}
     */
    default Obj through(final Space space, final fURI vid, final Obj obj) {
        return vid.hasQProc() || !(this.jvm().get(Q) instanceof Lst qs && !qs.isEmpty() && qs.elements().allMatch(QProc.class::isInstance))
                ? space.write(vid, obj)
                : QProc.Layer.write(this, null != space.vid() ? space.vid() : space.pattern().retractPattern(), obj, () -> space.write(vid, obj));
    }

    /**
     * An absolute address is a space's to answer, nothing included: the machine's own space ({@code {::a::+,::a::+/#}})
     * answers the machine's components itself. Only when no space covers it does the machine answer with its own rec.
     * <p>
     * The machine is asked with {@code at}, <b>never</b> {@code read}: a read would come straight back here and
     * a root read would re-enter itself.
     */
    default Obj readAbsolute(final fURI vid) {
        // findSpace, not getSpaceFor: the machine's own keys are the fallback, not a space, and resolving them is
        // this method's job — getSpaceFor must never return the machine cast to a Space (Machine is a Rec).
        final Space space = this.findSpace(vid);
        // A COVERING SPACE'S ANSWER IS FINAL: falling through on its noobj traversed a branch pattern into the machine rec
        // with Rec.at, which does not honor a pattern there, and answered every computer for an empty fail stack
        if (null != space)
            return this.through(space, vid);
        final Machine machine = this.machine();
        if (null != machine) {
            final Obj key = machine.at(uri(rootRelative(vid)));
            if (!key.isNoObj())
                return key;
        }
        // No space and no machine key: answer noobj, do NOT throw. Throwing here would pre-empt the caller's big()
        // fallback (small→big routing: count → /m/inst/count) and the traversal-up to an enclosing machine — the exact
        // two things a relative vid needs to resolve through a child's union memory.
        return noobj();
    }

    /**
     * Write into the frame you are in: a relative vid is received in this frame's own bindings, an absolute one in the
     * space that covers it. A frame writes what it introduced and nothing else.
     */
    default Obj write(final fURI vid, final Obj obj) {
        // every write may touch a cached type resolution, so the type graph is told once the write has been received (relative
        // or absolute)
        if (null == vid)
            return obj;
        // ~ IS HERE (§6), resolved to the current machine's location before the relative/absolute split: ~/sys is
        // ::xyz::/sys and ~::proc/fail ::xyz::proc/fail. Machine.write resolves it first, the obj's own vid with it; this
        // serves a caller handed memory directly, as read's does, and does the same: an obj filing itself here (a type
        // registering its name, MType) takes the absolute name, as no vid is ever a relative ~ ("we should never save ~
        // relative uris to the vid of an obj", Marko 2026-12-05)
        if (Machine.Helper.fromHere(vid)) {
            final fURI resolved = Machine.Helper.locate(Machine.current().vid(), vid);
            if (vid.equals(obj.vid()))
                obj.selfVID(resolved);
            return this.write(resolved, obj);
        }
        // A WRITE TELLS THE TYPE GRAPH ONCE IT HAS BEEN RECEIVED (review, 2026-12-26): a type resolved while the write
        // runs (by a q-proc's guard, or by another thread) reads what the write replaces and is cached under the
        // generation it read, so only a notice after the data is received takes it back (TypeGraph.memo watches before
        // it resolves). Told before, the graph moved first, and a resolution in between kept the replaced type for good
        try {
            //     if (vid.isId())
            //         return this.writeAbsolute(hereVID(), obj);
            if (vid.isAbsolute() || vid.hasScheme() || vid.hasHost())
                return this.writeAbsolute(vid, obj);
            this.stack().write(vid, obj);
            return obj;
        } finally {
            this.typeGraph().onWrite(vid);
        }
    }

    /**
     * The space-resolving half of {@link #write}, split out for the same reason {@link #readAbsolute} is: a
     * Machine's write is <em>always</em> space-resolving, whatever the vid's structure. Routing the machine through
     * {@link #write} let the relative branch claim relative vids and send them to the argument stack, so a bulk
     * wildcard write was received at the stack instead of the space it named.
     */
    default Obj writeAbsolute(final fURI vid, final Obj obj) {
        final Space space = this.findSpace(vid);
        if (null != space)
            return this.through(space, vid, obj);
        final Machine machine = this.machine();
        if (null != machine) {
            final Obj key = machine.at(uri(rootRelative(vid)));
            if (!key.isNoObj())
                return machine.at(uri(rootRelative(vid)), obj, MUTABLE);
        }
        // same as readAbsolute: answer obj, do NOT throw — a relative ~/ write resolves via the ~ branch before this,
        // and a child's union write falls through to its own level, so throwing here only cuts off the fallbacks.
        return obj;
    }

    /**
     * The absolute projection: the index of spaces in scope, traversing the chain and calling {@code spaces()} on
     * each parent. This is what mtron reaches as {@code >>space}.
     * <p>
     * A <b>merge</b> rather than a shadow, because the index is not a binding: two levels' spaces are both live,
     * so even an exact key has to combine. And an address means the same thing at every depth, so the winner is
     * the most specific pattern in scope, not the innermost level.
     */
    Rec spaces();

    /**
     * The enclosing level's memory, or {@code null} at the root. A level lists only its OWN index, so this is the
     * accessor that lets generic code traversal the frame chain — {@code MemoryUnion} implements it, the root's
     * {@code BasicMemory} inherits the {@code null}. Mirrors {@code ComponentUnion.previous()} for the component
     * kind (memory, network, …) whose generic form is not on the interface.
     */
    default Memory previous() {
        return null;
    }

    /**
     * The machine-scoped persistent root frame — the relative bindings that survive frame pops and thread
     * boundaries (a console's {@code a -> 13} is received here and is visible from every later command thread), but
     * are dropped when the machine itself is reset. Not the per-thread arg frames: those live in
     * {@link #argStack()}'s {@code sjvm}.
     */
    Rec stackBaseFrame();

    /**
     * The relative projection: the bindings in scope, traversing the <em>same</em> chain and calling {@code stack()}
     * on each parent instead of {@code spaces()}.
     * <p>
     * A <b>shadow</b> rather than a merge, because these are names: the innermost frame that bound one owns it.
     * <p>
     * This replaces {@code variableStack}. The chain is the frame chain, so the {@code size()-2} offset a flat
     * {@code Stack<Poly>} needed — to keep the current instruction's arg frame from being read as a lexical scope
     * — has no reason to exist: args are a key in a frame, and scopes are the chain.
     */
    default Space stack() {
        return argStack();
    }

    /**
     * The machine-scoped type memo: the types this machine has resolved (plus inherited parent types), grown for
     * the machine's lifetime and dropped when the machine is popped. The first entry in the machine's cache.
     */
    TypeGraph typeGraph();

    /**
     * register a space at <em>this</em> level. A frame registers into its own level and nowhere else, which is
     * what lets a popped frame take its spaces with it.
     */
    void addSpace(final Space space);

    /**
     * {@link studio.phaseshift.metatron.isa.Addressable#index} — memory's arm of the one indexing verb: a
     * SPACE that exists enters this jurisdiction. The space analog of the network indexing a protocol
     * client; {@code addSpace} remains the typed workhorse underneath.
     */
    @Override
    default Obj index(final Obj member) {
        if (member instanceof Space space) {
            this.addSpace(space);
            return member;
        }
        return studio.phaseshift.metatron.isa.m.type.NoObj.noobj();
    }

    /**
     * deregister the spaces at this level matching {@code pattern}.
     */
    void removeSpace(final fURI pattern);

    /**
     * SAY THAT WHAT THE SPACE COVERING {@code vid} DECLARES CHANGED (a {@code ?typeq} declaration): the level that holds
     * the space changed, so its version moves, and with it every frame below it ({@link Component#version()}), never a
     * frame above it. A memory of one level is that level.
     */
    default void changed(final fURI vid) {
        this.changed();
    }

    /**
     * {@link studio.phaseshift.metatron.isa.Addressable#drop} — memory's arm of the one retraction verb:
     * {@code address -> noobj} over the space index, with {@code removeSpace} the typed workhorse underneath.
     * Answers the space that held the claim, or {@code noobj} when nothing did.
     */
    @Override
    default Obj drop(final fURI address) {
        final Obj held = this.getSpaceFor(address) instanceof Obj space ? (Obj) space : studio.phaseshift.metatron.isa.m.type.NoObj.noobj();
        this.removeSpace(address);
        return held;
    }

    /**
     * The most specific space at <b>this level</b> covering {@code vid}, or {@code null} when none does.
     * <p>
     * Null-on-miss rather than a fallback is the whole point: a traversal asks each level in turn, and a level that
     * answered with the stack, or threw, or returned the noobj space, would end the traversal at the wrong depth.
     */
    <SPACE extends Space> SPACE findSpace(final fURI vid);

    /**
     * the space registered under exactly this vid, or null.
     */
    <SPACE extends Space> SPACE getSpace(final fURI vid);

    /**
     * whether <em>this level</em> holds a space covering {@code vid}.
     */
    boolean hasSpaceFor(final fURI vid);

    void close();

    /**
     * The space covering {@code vid}: each level in turn via {@link #findSpace}, then the noobj space. This is
     * the address-resolution contract, and it DECLINES RATHER THAN THROWS: "no space contains this address" is an
     * ordinary answer on the read path — {@code Machine.read} falls through to instruction memory on it — so the
     * miss is a sentinel value ({@code noobjSpace}, whose every read answers {@code noobj}), never a control-flow
     * event. A caller that must distinguish a miss asks {@link #hasSpaceFor}.
     */
    default <SPACE extends Space> SPACE getSpaceFor(final fURI vid) {
        if (vid.isZero()) // a {0} address addresses nothing, whatever its name
            return noobjSpace.single();
        final SPACE space = this.findSpace(vid);
        if (null != space)
            return space;
        // The machine's own keys (::proc, ::mem, …) are the read/write path's fallback, handled in
        // readAbsolute/writeAbsolute — never returned here as a cast-to-Space machine (Machine is a Rec, not a Space).
        return noobjSpace.single();
    }

    /**
     * THE MACHINE REC'S KEY for an address no space covers: a part of the root is its label and then its path,
     * {@code ::proc/fail} the key {@code proc/fail} (the whole path, not just {@code name()}, so {@code ::mem/previous}
     * traversals into the memory rather than collapsing to {@code previous} and missing), and any other address its path.
     */
    static String rootRelative(final fURI vid) {
        final List<String> labels = vid.machine();
        final fURI data = vid.machine(List.of()).basePath();
        final String path = (2 == labels.size() && labels.getFirst().isEmpty()
                ? data.isEmpty() ? f(labels.get(1)) : f(labels.get(1)).extend(data.asRelative())
                : vid.basePath()).toString();
        return path.startsWith("/") ? path.substring(1) : path;
    }

    /**
     * EVERY SPACE THE INDEX HOLDS, traversing the mount tree: a mounted space lives at its MOUNT ADDRESS
     * ({@code ~::mem/space/web/http} is {@code space => web => http => space}), so an intermediate node is a
     * grouping rec, not a space. One traversal for every consumer — find/get/has/remove and the tools — so no caller casts
     * an index VALUE and dies on a grouping.
     */
    static java.util.List<Space> spaces(final Rec index) {
        final java.util.List<Space> spaces = new java.util.ArrayList<>();
        collectSpaces(index, spaces);
        return spaces;
    }

    private static void collectSpaces(final Rec level, final java.util.List<Space> spaces) {
        // snapshot: the index is mutable and a mount can happen on another thread mid-iteration
        new java.util.ArrayList<Obj>(level.jvm().values()).forEach(value -> {
            if (value instanceof Space space)
                spaces.add(space);
            else if (value.isRec())
                collectSpaces(value.asRec(), spaces);
        });
    }

    /**
     * The short name {@link #registerPrefix(fURI, String, int)} registers: the uri's last {@code depth} segments, all
     * of them where it has fewer, after {@code prefix:} when a prefix value is given.
     */
    static fURI shortName(final fURI big, final String prefix, final int depth) {
        final List<String> segments = big.segments();
        final String name = String.join("/", segments.subList(Math.max(0, segments.size() - depth), segments.size()));
        return f(null == prefix || prefix.isEmpty() ? name : prefix + ":" + name);
    }

    static <SPACE extends Space> SPACE mostSpecific(final Rec spaces, final fURI vid) {
        return mostSpecific(spaces(spaces), vid);
    }

    /**
     * The space among {@code spaces} whose pattern holds {@code vid} most specifically — the one rule memory picks a
     * space by, and the machine picks an instruction set by ("the most specific gains the write", Marko 2026-10-25). A
     * BRANCHED pattern is as specific as its most specific term that holds the address: the root's space answers every
     * location and its data, and the unlocated data ({@code {/#,::#,::#/#}}), and the order compares one term with one
     * term, as a branch weighed whole compares by its text. The order is {@link fURI#compareTo}'s, a total one (Marko,
     * 2026-12-24), and two spaces that hold the address by one term are told apart by their whole patterns, so the pick
     * hangs on the order the spaces were mounted in only where two spaces share one pattern.
     */
    @SuppressWarnings("unchecked")
    static <SPACE extends Space> SPACE mostSpecific(final java.util.Collection<? extends Space> spaces, final fURI vid) {
        final fURI at = vid.basePath();
        // each candidate's term is found once, not on every comparison: every routed read weighs the index
        return (SPACE) spaces.stream()
                .filter(s -> at.test(s.pattern()))
                .map(s -> Map.entry(s, s.pattern().hasBranches() ? s.pattern().branches().filter(at::test).min(fURI::compareTo).orElse(s.pattern()) : s.pattern()))
                .min(Comparator.comparing((Map.Entry<? extends Space, fURI> held) -> !held.getKey().pattern().hasScheme())
                        .thenComparing(Map.Entry::getValue)
                        .thenComparing(held -> held.getKey().pattern()))
                .map(Map.Entry::getKey)
                .orElse(null);
    }
}
