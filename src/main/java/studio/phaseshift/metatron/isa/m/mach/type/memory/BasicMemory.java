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

package studio.phaseshift.metatron.isa.m.mach.type.memory;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.machine.MachineSpace;
import studio.phaseshift.metatron.isa.m.mach.type.instset.BasicInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.machine.BasicMachine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.TypeGraph;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MEMORY_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * BasicMemory — one level of a machine's memory: its own relative bindings and the spaces it holds (the short names
 * and the prefixes are the instruction set's).
 * <p>
 * It is a {@link MRec} and holds <b>no state in Java fields</b> apart from its indexes, for the
 * same reason {@link BasicMachine} does not: everything has to be reachable from mtron. The relative
 * bindings <em>are</em> this rec, and the absolute index is the {@code space} entry inside it — so
 * {@code >>space} reaches the index from the language, and no part of memory hides behind an accessor the
 * language cannot call.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BasicMemory extends Component.Base implements Memory {

    private final GraphittyLogger LOG = Graphitty.log(this);

    // the keys at() answers without a row, read on every call: constants, so a read builds no uri to compare against
    private static final Obj SPACE_KEY = uri(SPACE);

    /**
     * The absolute index — one stable rec for the lifetime of this memory. It is a Java field, never re-derived
     * from the rec's own bindings: {@code Rec.at(key, value, MUTABLE)} (the relative write path) rebuilds the
     * memory's backing map on every write, so an index stored as a rec entry would be orphaned by the next
     * relative write. A field cannot be orphaned that way, which is what makes {@code addSpace}'s put stick.
     */
    // SHARED ACROSS THREADS since every pushed machine's space mounts in the root's index (ruling 14): pushes and pops on
    // any thread put and remove here while others route through it, and a plain map handed a reader a null mid-put. The
    // map STAYS concurrent: a path write through the index (an unmount by address, ::mem/space/<s> -> noobj, a space's
    // own field) is applied to it in place, where Rec.at installs a plain copy of the map it wrote
    private final Rec spaces = new MRec(new ConcurrentHashMap<>(), REC_TID, null) {
        @Override
        @SuppressWarnings("unchecked")
        public Rec self(final Object jvm, final fURI tid, final fURI vid) {
            // construction sets the map through here first: only a written map is applied to the one in place
            if (null != this.jvm() && jvm instanceof Map<?, ?> written && written != this.jvm()) {
                this.jvm().keySet().retainAll(written.keySet());
                ((Map<Obj, Obj>) written).forEach((key, value) -> {
                    if (null != value)
                        this.jvm().put(key, value);
                });
                return super.self(this.jvm(), tid, vid);
            }
            return super.self(jvm, tid, vid);
        }
    };
    // SHARED ACROSS THREADS: every thread's relative write is received here while others read it (variableStack), so the
    // map is concurrent. A put into a plain map broke another thread's Rec.at traversal with a
    // ConcurrentModificationException (ten threads defining @names in one machine, CodeUpdateTest).
    private final Rec rootFrame = rec(new ConcurrentHashMap<>());
    private final TypeGraph typeGraph = new TypeGraph();

    public BasicMemory() {
        this(mutableMap(), null);
    }

    /**
     * the union this level is the own level of, when it is one: its machine is the frame this level serves (the level
     * itself is never parented — see {@link MemoryUnion}), and that frame's mounted instruction sets are what this
     * level's lookup weighs
     */
    private Memory union = null;

    public BasicMemory union(final Memory union) {
        this.union = union;
        return this;
    }

    /**
     * the vocabulary this level routes: the instset of the frame it serves — the union's machine for a frame's own
     * level, this level's own machine otherwise (the root's memory)
     */
    private InstSet vocabulary() {
        final Machine machine = null != this.union ? this.union.machine() : this.machine();
        return null == machine ? null : machine.instset();
    }

    /**
     * @param jvm the relative bindings — the rec this memory <em>is</em>
     * @param vid the address of this memory, if it has one; a frame's memory does not
     */
    public BasicMemory(final Map<Obj, Obj> jvm, final fURI vid) {
        super(jvm, MACH_MEMORY_TID, vid);
        // The space index is reflected into the bindings (`>>space` reads it), so register it once here.
        this.jvm().put(uri(SPACE), this.spaces);
    }

    // ======================== hot slot read ========================

    /**
     * The space index is consulted on every address resolution, so it is read from the raw jvm map rather than through
     * {@code Rec.at}, skipping the rec recursion {@code at} does for uri keys. Same structure as {@link BasicMachine}'s
     * processor and compiler short-circuits, and for the same reason: this is the hottest lookup in the machine.
     */
    @Override
    public <OBJ extends Obj> OBJ at(final Obj key) {
        if (key.equals(SPACE_KEY))
            return (OBJ) this.jvm().getOrDefault(SPACE_KEY, noobj());
        return super.at(key);
    }

    // ======================== the two projections ========================

    /**
     * This level's index. A single stable object — a Java field — so the spaces registered into it are never
     * orphaned by a relative write rebuilding the memory's backing map.
     */
    @Override
    public Rec spaces() {
        return this.spaces;
    }

    /**
     * This machine's persistent relative bindings — shared across threads, dropped with the machine.
     */
    @Override
    public Rec stackBaseFrame() {
        return this.rootFrame;
    }

    @Override
    public TypeGraph typeGraph() {
        return this.typeGraph;
    }

    // ======================== index maintenance ========================

    @Override
    public void addSpace(final Space space) {
        // AN INSTRUCTION SET IS NOT A DATA SPACE (Marko, 2026-10-25: "Instsets shouldn't be in Memory as spaces
        // (though they are spaces). They should be in InstSet only."). One handed here — a hand-mounted schema
        // instset, an indexed construction — is referred into the machine's instset instead and is never entered in
        // this index. The addresses it holds stay routable: this level's lookup (findSpace) weighs the
        // libraries its machine mounted against its data spaces, the most specific answering. The guard is the root's
        // own construction: ROOT_MACHINE is assigned after it returns, and no ISA is mounted before that.
        // REFER ONLY — the sugars are the import's to add (InstSet.mount), never this access point's: the parser's sugar set
        // grows with every add (each is a new Parser), and a fixture mounting an ISA per test row (catInstSetTest) made
        // every later parse in the fork pay for thousands of duplicates until it ran out of heap.
        if (space instanceof InstSet isa) {
            if (null != isa.vid() && Machine.loaded())
                Machine.current().instset().refer(isa);
            return;
        }
        // A space with no vid is managed by the object that created it, not by the memory's index: it is reached
        // through its creator's own reference (a field, a closure), never by resolving an address. Indexing one by
        // its pattern would let an anonymous catch-all (the arg stack's +/#, the qproc-internal # spaces) shadow the
        // parent's real spaces from inside a frame. Only addressable (vid'd) spaces enter the index.
        //if (null == space.vid())
        //   return; // TODO: spaces with null vids should not be indexed
        final Obj key = null == space.vid() ? space.pattern().retractPattern().toUri() : this.mountKey(space.vid()).toUri();
        // the index is keyed by the space's MOUNT (the path below <location>mem/space, else its vid), and holds the
        // LIVE space object: ~::mem/space/<name> reads that object, so reads and writes below it reach the space.
        final Obj displaced = this.spaces().jvm().put(key, space);
        Space.Helper.mounted(this, key, displaced, space);
        // a mount changes what a compile reads: the memory's version moves (Component#version)
        this.changed();
    }

    /**
     * A space's key in the index: the path below {@code <location>mem/space} for a space mounted there, so
     * {@code ::mem/space/dev} is indexed as {@code dev} and is addressed as {@code ~::mem/space/dev}; the space's
     * whole vid otherwise (a space mounted anywhere else keeps its own address as its key).
     * <p>
     * The relative key is what makes the memory the SOLE owner of its spaces: the index at {@code ~::mem/space} is
     * the address, the space it holds is the live object, and a mount ({@code memspace::[…]}<code>@~::mem/space/dev</code>)
     * writes that entry rather than a copy into some store beside it.
     */
    private fURI mountKey(final fURI mountVID) {
        // the own level's machine is reached through the union (this level is never parented), exactly as
        // vocabulary() does -- this.machine() answers mach0() here and would key the mount under the wrong address
        final Machine machine = null != this.union ? this.union.machine() : this.machine();
        // a machine-relative mount (~::mem/space/dev) is resolved before keying: the constructor receives the written form
        // the mount expression used, and an unresolved ~ would key the space beside its own address
        final fURI vid = null != Machine.current() && null != Machine.current().vid()
                ? Machine.Helper.locate(Machine.current().vid(), mountVID)
                : mountVID;
        final fURI mount = null == machine || null == machine.vid()
                ? null
                : Machine.Helper.part(machine.vid(), MEM).extend(SPACE);
        return null != mount && vid.hasPrefix(mount) && vid.segmentLength() > mount.segmentLength()
                ? vid.removePrefix(mount)
                : vid;
    }

    @Override
    public void removeSpace(final fURI pattern) {
        if (null == pattern)
            return;
        // a space is removed by its VID or by the mount key it was registered under
        new ArrayList<>(this.spaces().jvm().entrySet()).forEach(kv -> {
            final Obj value = kv.getValue();
            if (value instanceof Space space && ((null != space.vid() && space.vid().test(pattern))
                    || (kv.getKey().isUri() && kv.getKey().uriValue().test(pattern)))) {
                this.spaces().jvm().remove(kv.getKey());
                Space.Helper.spaceCloseLog(this, space);
                this.changed();
            }
        });
        // an instruction set this level's machine mounted is UNMOUNTED here too: no longer routed by address, still a
        // member of the vocabulary — what removing it from this index used to do while ISAs were indexed here
        if (this.vocabulary() instanceof BasicInstSet vocabulary)
            vocabulary.ownReferVids().stream()
                    .filter(reference -> reference.isUri() && reference.uriValue().test(pattern))
                    .forEach(reference -> vocabulary.unroute(reference.uriValue()));
    }

    // ======================== lookup ========================

    /**
     * THE INSTRUCTION SETS THIS LEVEL'S LOOKUP WEIGHS (Marko, 2026-10-25: "Instsets shouldn't be in Memory as spaces
     * (though they are spaces). They should be in InstSet only."). They are not in this index — {@link #spaces()}
     * holds data spaces alone — but the libraries this level's machine mounted ({@link BasicInstSet#ownLibraries()})
     * compete with its data spaces for an address, so the most specific claimant answers exactly as when they were
     * indexed here: "the most specific gains the write" — /m/math/cat/… to /m/math/cat, /m/math/… to /m/math.
     */
    private List<Space> libraries() {
        final InstSet vocabulary = this.vocabulary();
        if (null == vocabulary)
            return List.of();
        return vocabulary instanceof BasicInstSet basic
                ? List.copyOf(basic.ownLibraries())
                : vocabulary.members().stream().filter(BasicInstSet::isLibrary).map(isa -> (Space) isa).toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <SPACE extends Space> SPACE findSpace(final fURI vid) {
        final List<Space> candidates = new ArrayList<>(Memory.spaces(this.spaces()));
        candidates.addAll(this.libraries());
        final Space found = Memory.mostSpecific(candidates, vid);
        // A MACHINE'S SPACE ROUTES ITS CHILDREN (ruling 15): an address below a child is that machine's space's, followed
        // down the route tables, so a caller handed the space (a q-proc it declares, the store it reads) holds that one
        return (SPACE) (found instanceof MachineSpace machine ? machine.spaceFor(vid) : found);
    }

    @Override
    public <SPACE extends Space> SPACE getSpace(final fURI vid) {
        final Space indexed = Memory.spaces(this.spaces()).stream()
                .filter(s -> null != s.vid() && s.vid().test(vid))
                .findFirst()
                .orElse(null);
        if (null != indexed)
            return (SPACE) indexed;
        return (SPACE) this.libraries().stream().filter(s -> s.vid().test(vid)).findFirst().orElse(null);
    }

    /**
     * Release the spaces this level holds, and nothing else.
     * <p>
     * This is what makes the lease real: a frame's spaces were created by that frame, so closing the frame's
     * memory collects them, and an address that existed for the computation stops existing with it. Nothing
     * inherited is reachable from here — an inherited space is in the previous level, not this one — so a frame
     * cannot close its parent's resources by mistake.
     */
    @Override
    public void close() {
        Memory.spaces(this.spaces()).stream()
                .filter(s -> s instanceof AutoCloseable)
                .forEach(space -> CommonUtil.close((AutoCloseable) space));
        this.spaces().jvm().clear();
        LOG.info("closing memory for machine %s", this.machine().vid());
    }

    @Override
    public boolean hasSpaceFor(final fURI vid) {
        // Space selection uses the same address as Memory.mostSpecific. The space reads the full signature.
        final fURI at = vid.basePath();
        return Memory.spaces(this.spaces()).stream().anyMatch(s -> at.test(s.pattern()))
                || this.libraries().stream().anyMatch(s -> at.test(s.pattern()));
    }

    public Obj read(final fURI vid) {
        if (null == vid || vid.isZero()) // || READ_AS_NOOBJ.contains(vid))
            return noobj();
        if (vid.equals(this.vid()) || vid.equals(vid.id()))
            return this;
        // ~ IS HERE (§6), resolved to the current machine's location before the relative/absolute split: ~/sys is
        // ::xyz::/sys, ~::proc/fail ::xyz::proc/fail, and the bare ~ the location itself (:: for the root)
        if (Machine.Helper.fromHere(vid))
            return this.read(Machine.Helper.locate(Machine.current().vid(), vid));

        // the gatekeeper aligned the written form once (Machine.Helper.align), so what reaches here is already canonical
        // and only the coefficient is normalized -- a prefixed written form can no longer match an ISA's tables by a
        // second, private alignment that the instruction-memory fallback never got
        final fURI readableVID = vid.one();
        /// ///////////////////
        if (readableVID.isGeneric())
            return T(readableVID);
        // Resolution belongs to Memory — the guard and the prefix alignment above are the machine's, and the
        // big() fallback below is too, but *which space answers* is memory's question and is asked in one place.
        if (readableVID.test(STACK_PATTERN)) {
            final Obj stackObj = this.stack().read(readableVID);
            if (!stackObj.isNoObj())
                return stackObj;
        }
        // readAbsolute, not read: the machine resolves addresses through spaces whatever the vid's structure. The
        // relative branch is Memory's own contract, where a relative vid means "in the frame" — letting it claim
        // the machine's vids sent bulk relative writes to the argument stack instead of the space they named.
        final Obj obj = this.readAbsolute(readableVID);
        if (obj.isNoObj()) {
            final fURI bigVID = readableVID.big();
            // compare the RECONSTRUCTED retry against what was already tried: big() answers the base
            // path with the q dropped, so a q-carrying miss compared big-to-readable is NEVER equal,
            // and the raw comparison retried the same address forever -- a StackOverflowError at this
            // line, armed by any q-read that misses every space. the retry must carry the q back
            // BEFORE deciding whether it is new.
            final fURI retryVID = bigVID.q(vid.qMap());
            if (!retryVID.equals(readableVID) && !retryVID.equals(vid))
                return this.read(retryVID);
        }
        // NO COUNT HERE (Marko, 2026-12-11): the access point has no reading obj. A read counts in the processor
        // (Processor.Helper.read), its copies folded into its address by the parser (Space.Helper.folded)
        return obj;
    }
}
