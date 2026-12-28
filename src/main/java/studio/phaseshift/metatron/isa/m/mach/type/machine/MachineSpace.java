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

package studio.phaseshift.metatron.isa.m.mach.type.machine;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.MEM_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ANALYZER_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.LogAnalyzer;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

/**
 * MACHINE SPACE — a machine's own address space (Marko, 2026-10-25: "this space will be the primary space when
 * accessing a Machine and will be used solely for the Machine sphere of influence"), and its ONLY one, answering the
 * machine's LOCATION (docs/design/furi-location-data.md, rulings 11 to 19): {@code ::a::b::}, its parts and its data,
 * the root also every unlocated address ({@code /x} is {@code ::/x}, ruling 9). The data dimension is orthogonal to the
 * machine dimension (Marko, 2026-12-04: {@code ::/#} "isn't a superset of {@code ::a::/#}"), so a child's location and
 * its data are its own space's. A MACHINE'S SPACE ROUTES ITS CHILDREN
 * (Marko, 2026-12-05): its {@code route} table holds, at each child's location, an opaque Java pointer to the child's
 * space ({@code ::a::b:: => λ}), so an address below a child is handed down the table one label at a time. Only the
 * root's space is in memory's index, covering every location ({@code ::#}); a more specific space (one mounted below
 * the location) wins its own addresses, as the most specific space always does. What it answers itself:
 * <ul>
 *     <li>{@code ::a::} — the machine itself, live;</li>
 *     <li>{@code ::a::net/…} — handed to the network, a space of its own (a memSpace store behind it, whose raw
 *     reader the uri tree traversals): its fields, its member maps and their members at their keys' paths are read as any
 *     memSpace's data, a member (a peer, a listener) is constructed, never written, and {@code -> noobj} retracts it
 *     ({@link studio.phaseshift.metatron.isa.m.mach.type.network.BasicNetwork}). The component itself, at
 *     {@code ::a::net}, is read live as every component is;</li>
 *     <li>{@code ::a::proc/…} — the processor, read live and written in place: the computers it indexes
 *     ({@code comp/<n>}) and the fail stacks, the machine's ({@code fail}) and each evaluation's under the computer
 *     that ran it ({@code comp/<n>/fail}), whose {@code ?incrq} keys this space's q-processors mint;</li>
 *     <li>{@code ::a::compiler/…} — written in place: the typer's state lives at {@code ::a::compiler/process/typer/check};</li>
 *     <li>{@code ::a::<component>/analyzer/…} — a measuring component's analyzer (the network's, the processor's): read
 *     live through the component that carries it, written in place (a write declares its settings, never replaces it),
 *     and subscribed to here, so one {@code ?subq} registry hears every analyzer's publication. A data space's metrics
 *     are its {@code ?analq} q-proc, not a component analyzer;</li>
 *     <li>{@code ::a::<component>/…} — any component, read live; a branch answers each match keyed by its path below
 *     the head ({@code key => obj}), as a space's does, which {@code @} extends the head by to anchor a value. A
 *     component is the machine's own mount, never written whole, and takes only what it models: the instset its table
 *     access points ({@code ~::instset/<table>/<name>}), the memory its space index;</li>
 *     <li>{@code ::a::<label>/…} — A PART IS A MOUNT (ruling 17): a write at any other label mounts its obj in this
 *     space's mount table and noobj unmounts it; below the label the mount answers and takes the write (a space
 *     through its own read and write), and where nothing is mounted the write fails;</li>
 *     <li>{@code ::a::route} — the route table, {@code [::a::b:: => λ]}: push writes a child's route and pop deletes
 *     it ({@link #route});</li>
 *     <li>everything else — the machine's data ({@code ::a::/sys/log}, {@code ::a::/thread}, …) — held in this space's
 *     OWN store (it is a {@link memSpace} for that), through its q-processors, which answer every query on the machine
 *     or a part too, over a raw reader that answers a part where it is mounted. A part is never stored here, and the
 *     machine itself reads live.</li>
 * </ul>
 */
public final class MachineSpace extends memSpace {

    private final Machine owner;
    private final LogAnalyzer logAnalyzer = new LogAnalyzer();
    private final fURI logAddress;
    private final fURI logKey;

    /**
     * Peek at the exact local sink for a qless log policy check. A missing entry can still resolve through
     * the ordinary read, for example from a record above it in the store.
     */
    public Obj storedLogSink(final fURI address) {
        if (!this.logAddress.equals(address)) return noobj();
        final Obj sink = this.sjvm().get(this.logKey);
        return sink instanceof Rec && !sink.isAuto() && !sink.isInst() ? sink : noobj();
    }

    public LogAnalyzer logAnalyzer(final fURI address) {
        return this.logAddress.equals(address) || (this.location.equals(f("::")) && address.equals(f("/sys/log")))
                ? this.logAnalyzer
                : null;
    }

    /**
     * the machine's location, {@code ::a::b::} (the root's {@code ::})
     */
    private final fURI location;
    /**
     * the location's labels with its closing taken off, {@code ["", "a", "b"]} (the root's {@code [""]}): a part is one
     * label past them
     */
    private final List<String> labels;
    /**
     * the parts the machine mounts itself, in its own rec: its components and its pattern (a write at one is no mount)
     */
    private static final Set<String> MOUNTS_OF_THE_MACHINE = Set.of(MEM, NET, INSTSET, COMPILER, PROC, PATTERN, PARENT);
    /**
     * the route table, {@code [::a::b:: => λ]}: made once with the space, so pushes into one parent never race to make it,
     * and read at its part ({@code ::a::route}, see {@link #read}). It is no field of the space's rec, which would read
     * as data placement (AbstractSpace asks every read and write of a space that holds a {@code route})
     */
    private final Rec table = rec(new ConcurrentHashMap<>());
    /**
     * THE MOUNT TABLE, {@code [notes => [topic=>'rings']]}: what a write mounts at a label the machine does not mount
     * itself (ruling 17: "anything that is a legal uri under the machine space's pattern can be mounted in the
     * MachineSpace"), keyed by its label. It is this space's, as the route table is, and never the machine's rec, whose
     * keys a bare name falls back to (Memory.readAbsolute) and a push copies. A mount is received at any thread, so the table
     * is concurrent
     */
    private final Rec mounts = rec(new ConcurrentHashMap<>());
    /**
     * this space's own store, keyed by the location's labels and then its data ({@link Space.Helper#directReaderWrapper})
     */
    private final Function<fURI, Iterator<IdObj>> store;

    /**
     * The space of {@code machine}, which must have a vid, its location: its pattern is everything at or below the
     * location, with its data ({@code {::a::#,::a::#/#}}, the machine, its parts and its children's), and the root's also
     * every unlocated address ({@code {/#,::#,::#/#}}). Its vid is the location, and the root's is indexed there.
     */
    public MachineSpace(final Machine machine) {
        super(mutableMap(uri(PATTERN), uri(pattern(machine.vid()))), MEM_SPACE_TID, machine.vid(), false);
        this.owner = machine;
        this.location = machine.vid();
        this.logAddress = Machine.Helper.locate(this.location, Machine.Helper.LOG_SINK);
        this.logKey = Space.Helper.stored(this.logAddress).resolve();
        final List<String> closed = this.location.machine();
        this.labels = closed.subList(0, Math.max(1, closed.size() - 1));
        this.store = Space.Helper.directReaderWrapper(super.directReader(), this.location);
        // the q-processors the machine's addresses speak: a ?docq, ?subq, ?lockq or ?mimeq is received here, and so does an
        // ?incrq — a fail's on ~::proc/…/fail among them
        this.addQ(QCollection.docQ());
        this.addQ(QCollection.decQ());
        this.addQ(QCollection.subQ());
        this.addQ(QCollection.incrQ());
        this.addQ(QCollection.mimeQ());
        this.addQ(QCollection.lockQ());
    }

    /**
     * the addresses a machine's space answers: everything at or below its location, with its data (a child's handed
     * down its route), and the root's also the unlocated data (ruling 9), which its own location never names
     */
    private static fURI pattern(final fURI location) {
        final fURI below = Machine.Helper.part(location, "#");
        final fURI own = below.plus(below.extend(ALL));
        return 1 < location.machine().size() ? own : own.plus(f("/#"));
    }

    /**
     * THE CHILD AN ADDRESS LIES IN: a label followed by more labels is a machine's, so {@code ::a::b::} and
     * {@code ::a::b::proc/fail} lie in the child {@code ::a::b::}, where {@code ::a::b} is a part of {@code ::a::}.
     * {@code null} for this machine's own addresses (itself, its parts, its data) and for any other machine's.
     */
    private fURI childOf(final fURI vid) {
        final List<String> at = vid.machine();
        return at.size() > this.labels.size() + 1
                        && at.subList(0, this.labels.size()).equals(this.labels)
                ? fURI.Singleton
                        .empty()
                        .machine(Stream.concat(at.subList(0, this.labels.size() + 1).stream(), Stream.of(""))
                                .toList())
                : null;
    }

    /**
     * the space of the child at {@code location}, a machine's location as {@link #childOf} builds it and as a machine's
     * vid is: {@code null} when no child stands there. The route is an opaque Java pointer, so it is followed by its own
     * function, never applied through the processor. Every address below a child takes this step, so the key is built
     * once and is the pointer's argument too
     */
    public MachineSpace child(final fURI location) {
        final Obj key = uri(location);
        return this.table.<Map<Obj, Obj>>jvm().get(key) instanceof Inst pointer
                        && pointer.f().apply(key, pointer) instanceof MachineSpace space
                ? space
                : null;
    }

    /**
     * THE SPACE FOR AN ADDRESS, followed down the route tables from this one: a child's for an address below that child,
     * this one for its own, and this one where no machine stands below (whose write it refuses). Memory hands an address
     * to this space ({@link studio.phaseshift.metatron.isa.m.mach.type.memory.BasicMemory#findSpace}), so a caller
     * handed the space for an address (a q-proc it declares there, the store it reads) holds the machine's own.
     */
    public MachineSpace spaceFor(final fURI vid) {
        final fURI child = this.childOf(vid.qLess());
        final MachineSpace space = null == child ? null : this.child(child);
        return null == space ? this : space.spaceFor(vid);
    }

    /**
     * ROUTE A CHILD (Marko, 2026-12-05: "::'s space has a ::+ route table with a direct Java pointer to the MachineSpace
     * of ::a::"): its location's labels key an opaque lambda answering its space, as no address but the location itself
     * names the child. A location pushed again routes the newer machine: a name is whatever machine stands there now
     * (ruling 4). A LABEL THAT HOLDS A MOUNT NAMES NO CHILD: the check and the route are one step under the lock a mount
     * takes ({@link #directWriter}), so a push and a mount at one label never both succeed, and a push refused here unwinds
     * what it minted.
     */
    public void route(final fURI location, final MachineSpace space) {
        final List<String> labels = location.machine();
        synchronized (this.mounts) {
            if (!this.mounts.atDirect(uri(labels.get(labels.size() - 2))).isNoObj())
                throw MTronException.of(
                        "machine %s has a mount at %s, so no child is routed at %s",
                        this.location, Machine.Helper.part(this.location, labels.get(labels.size() - 2)), location);
            this.table.jvm().put(uri(fURI.Singleton.empty().machine(labels)), instLambda((lhs, inst) -> space));
        }
    }

    /**
     * UNROUTE A CHILD, which pop does, only while the route is {@code machine}'s: a location pushed again since routes
     * the newer machine, and that route stays. Atomic with a push that routes the location meanwhile.
     */
    public void unroute(final fURI location, final Machine machine) {
        this.table
                .<Map<Obj, Obj>>jvm()
                .computeIfPresent(
                        uri(fURI.Singleton.empty().machine(location.machine())),
                        (key, route) -> route instanceof Inst pointer
                                        && pointer.f().apply(key, pointer) instanceof MachineSpace space
                                        && space.owner == machine
                                ? null
                                : route);
    }

    /**
     * A MACHINE'S SPACE PLACES NO DATA: its route table routes its children ({@link #route}), so the placement routes
     * the planners ask of a space (Space.Helper.places) and every redirect asks of it are none here.
     */
    @Override
    public Map<Uri, Obj> routes() {
        return Map.of();
    }

    /**
     * Is {@code vid} the machine itself or one of its parts (a component, its pattern, its route table, a mount) rather
     * than its data? The address must already be absolute: memory resolves {@code ~}.
     */
    public boolean covers(final fURI vid) {
        if (null == this.location) return false;
        final fURI at = vid.qLess();
        // A SCHEME OR A HOST NAMES ANOTHER RESOURCE OR ANOTHER PROCESS: ws://peer:8555::net is the peer's network
        if (at.hasScheme() || at.hasHost()) return false;
        return (at.path().isEmpty() && at.machine().equals(this.location.machine())) || null != this.part(at);
    }

    /**
     * the part an address names, the label one past the machine's location ({@code ::a::proc/fail} names
     * {@code proc}), or {@code null} for the machine itself, its data and any other machine's address
     */
    private String part(final fURI vid) {
        final List<String> at = vid.machine();
        return at.size() == this.labels.size() + 1
                        && !at.getLast().isEmpty()
                        && at.subList(0, this.labels.size()).equals(this.labels)
                ? at.getLast()
                : null;
    }

    /**
     * WHAT A PART HOLDS at {@code key}, a path that starts with its label ({@code proc/fail}, {@code notes/topic}), read
     * where it is mounted: the machine's own mounts in its rec and every other in the mount table, both for a pattern
     * label
     */
    private Obj mounted(final String part, final Obj key) {
        return MOUNTS_OF_THE_MACHINE.contains(part)
                ? this.owner.<Obj>at(key)
                : !f(part).hasPattern()
                        ? this.mounts.<Obj>at(key)
                        : objs(Stream.concat(this.owner.<Obj>at(key).stream(), this.mounts.<Obj>at(key).stream()));
    }

    /**
     * THE MOUNT AT A LABEL THE MACHINE DOES NOT MOUNT ITSELF, from the mount table (noobj where nothing is mounted), or
     * {@code null} for the machine's own mounts, a pattern label and an address that names no part
     */
    private Obj mountAt(final String part) {
        return null == part || MOUNTS_OF_THE_MACHINE.contains(part) || f(part).hasPattern()
                ? null
                : this.mounts.atDirect(uri(part));
    }

    /**
     * whether a child is routed at {@code label}, one label below this machine
     */
    private boolean routes(final String label) {
        return null
                != this.child(fURI.Singleton
                        .empty()
                        .machine(Stream.concat(this.labels.stream(), Stream.of(label, ""))
                                .toList()));
    }

    /**
     * whether an address it covers names a component's analyzer, {@code ::a::<component>/analyzer[/…]}
     */
    private boolean analyzes(final fURI vid) {
        final List<String> branch = vid.qLess().segments();
        return !branch.isEmpty() && ANALYZER.equals(branch.getFirst());
    }

    /**
     * WHAT HOLDS THE ANALYZER AT {@code ::<part>/<below>/analyzer}. Below the instset it is the instruction set the
     * machine's vocabulary is composed of at that path (Marko, 2026-12-25: "There is already an ::instset component to
     * each machine"), so {@code ~::instset/m/math/analyzer} is /m/math's, and a path no member is at holds nothing.
     * Below any other part it is the part's component, traversed field by field ({@code ~::mem/space/<s>}).
     */
    private Obj holder(final String part, final List<String> below) {
        if (INSTSET.equals(part) && !below.isEmpty()) {
            for (final InstSet member : this.owner.instset().members())
                if (null != member.vid() && below.equals(member.vid().segments())) return member;
            return noobj();
        }
        Obj holder = this.owner.atDirect(uri(part));
        for (final String segment : below)
            holder = holder.isRec() ? holder.asRec().atDirect(uri(segment)) : noobj();
        return holder;
    }

    @Override
    public Obj read(final fURI vid) {
        // a location past the root is the anti-machine (Marko, 2026-12-05): no machine stands there to answer
        if (vid.s().isNeg())
            throw MTronException.of(
                    "%s refers to the anti-machine which exists in theory, but in practice does not.", vid);
        // AN ACCESS ALREADY PLACED (?hop=0, what this machine's own listener hands it) IS THIS SPACE'S, the mark spent
        // before the address is asked anything, as AbstractSpace spends it: a placed read answers as a plain one does
        if (vid.hasQ(HOP)) return this.read(vid.removeQ(HOP));
        // A CHILD'S ADDRESS IS ITS SPACE'S, handed down the route table (Marko, 2026-12-05)
        final fURI child = this.childOf(vid.qLess());
        if (null != child) {
            final MachineSpace space = this.child(child);
            return null == space ? noobj() : space.read(vid);
        }
        if (vid.hasQ(QCollection.ANALQ) && vid.qMap().size() == 1 && logAnalyzer(vid.qLess()) != null)
            return this.logAnalyzer.analysis();
        if (null == this.owner || !this.covers(vid)) return super.read(vid);
        final String part = this.part(vid.qLess());
        final List<String> branch = vid.qLess().segments();
        if (ROUTE.equals(part) && branch.isEmpty() && !vid.hasQ()) return this.table;
        // the network answers below itself, a space of its own: fields, and members at their keys' paths (and the
        // q-procs it speaks); the component's own address is read live, as every component's is. ITS ANALYZER is the
        // machine's to answer, as every component's is: one ?subq registry then hears every analyzer
        // (~::+/analyzer/analysis?subq), and the analyzer is read live through the component that carries it
        if (NET.equals(part) && !branch.isEmpty() && !this.analyzes(vid))
            // the network IS a space now: its own read applies the layer, so bracketing here would double the hooks
            return this.owner.network().read(vid);
        // A SPACE MOUNTED AT A LABEL answers below it, its query and all, as the network does below itself: what
        // follows
        // the / is "under the control of the last reference ::obj" (ruling 17). It is handed the path past the label,
        // and what it returns
        // is named where the caller asked: each answer's stamp (Space.Helper.anchorPlain) is its own address,
        // which names nothing in this machine, so an anchor taken there would write elsewhere. A branch read's arrows
        // are keyed below the head (Space.Helper.head), the same path below the mounted space's head as below the
        // caller's, so they pass as they are
        if (!branch.isEmpty() && this.mountAt(part) instanceof Space space) {
            final List<String> at = Machine.Helper.part(this.location, part).machine();
            return objs(space.read(vid.machine(List.of())).stream()
                    .map(one -> vid.isBranch() && one.isRel()
                            ? one
                            : null != one.vid() && Space.Helper.detachable(one)
                                    ? one.clone().selfVID(one.vid().machine(at))
                                    : one)
                    .toList());
        }
        // MEMORY'S OWN ?analq answers for the spaces it routes to (::mem/space/<s>?analq), never the store's
        if (MEM.equals(part) && vid.hasQ(QCollection.ANALQ) && QProc.Helper.checkQProcs(this.owner.memory(), vid))
            return QProc.Layer.read(this.owner.memory(), vid, () -> noobj());
        // A QUERY ON THE MACHINE OR A PART is this space's own read, its q-procs over its raw reader, which answers a
        // part
        // where it is mounted and never from the store (directReader): a component is no doc of its own, a mount reads
        // as data does (a typed read ignoring what no store keys by), and a component is never listed, so a call that
        // names one (~::mem()) finds no definition there
        if (vid.hasQ()) {
            final Obj doc = super.read(vid);
            if (part == null || !vid.hasQ(QCollection.DOCQ) || vid.qMap().size() != 1
                    || !MOUNTS_OF_THE_MACHINE.contains(part) || !QCollection.isNoDocs(doc)) return doc;
            // TypeBuilder publishes field descriptions under args on the enclosing type.
            final Obj holder = branch.isEmpty() ? this.owner : this.holder(part, branch.subList(0, branch.size() - 1));
            if (!holder.isRec() || holder.tid().hasMachine()) return doc;
            final Obj typeDoc = Machine.read(holder.tid().qLess().addQ(QCollection.DOCQ));
            if (!typeDoc.isRec() || !doc.isRec()) return doc;
            final Obj args = typeDoc.asRec().at(ARGS);
            if (!args.isRec()) return doc;
            final Obj key = uri(branch.isEmpty() ? part : branch.getLast());
            final Obj description = args.asRec().atDirect(key).orElse(args.asRec().atDirect(key.maybe().asUri()));
            return description.isStr()
                    ? QCollection.Docs.doc(doc.asRec().at(OBJ), null, null, null, description.strValue())
                    : doc;
        }
        if (null == part) return this.owner;
        // AN ANALYZER IS READ WHERE ITS HOLDER IS: the holder's own (~::net/analyzer, a profiled computer's), else the
        // one its ?analq holds (~::mem/analyzer, ~::mem/space/<s>/analyzer, ~::instset/m/math/analyzer), the path below
        // it traversed into it
        final int held = branch.indexOf(ANALYZER);
        if (held >= 0) {
            final Obj holder = this.holder(part, branch.subList(0, held));
            final Analyzer analyzer = holder instanceof Analyzer.Aggregator aggregator && null != aggregator.analyzer()
                    ? aggregator.analyzer()
                    : holder instanceof Addressable source ? source.analq() : null;
            if (null != analyzer)
                return held + 1 == branch.size()
                        ? analyzer
                        : analyzer.at(uri(String.join("/", branch.subList(held + 1, branch.size()))));
        }
        // ANY OTHER PART IS READ WHERE IT IS MOUNTED, live, and never in the store, which holds the machine's data
        // alone:
        // the branch traversed into the mount as it stands (the whole branch, so ~::mem/previous traversals into the memory
        // rather than collapsing to its name). A BRANCH (what @ reads) reads the arrows below its head, as a space's
        // does: u/ as u/+/, each match keyed by its path below the head (Space.Helper.head), and @ stamps the value
        // with the head extended by it, so a fail read that way from a stack can be caught out of it
        final Obj mount = this.mounted(part, uri(part));
        final Obj live;
        if (vid.isBranch() && mount.isPoly()) {
            final fURI traversed = vid.hasPattern()
                    ? vid.qLess().asNode()
                    : vid.qLess().asNode().extend("+");
            final fURI head = Space.Helper.head(traversed);
            live = objs(Space.Helper.unrollPoly(Machine.Helper.part(this.location, part), mount.as(), traversed).stream()
                    .filter(id -> !id.obj().isNoObj())
                    .map(id -> rel(uri(Space.Helper.rest(head, id.furi())), id.obj())));
        } else live = branch.isEmpty() ? mount : this.mounted(part, uri(part + "/" + String.join("/", branch)));
        // WHAT THE INSTSET'S REC DOES NOT HOLD, ITS OWN READ ANSWERS, under its union: below ::instset is the instset's
        // (ruling 17), so ~::instset/plus reads the plus vocabulary, as a write there is refused by the instset itself
        return live.isNoObj() && INSTSET.equals(part) && !branch.isEmpty()
                ? this.owner.instset().read(vid.qLess().machine(List.of()).asRelative())
                : live;
    }

    /**
     * THE RAW READER: what the uri tree traversals ({@code ::a::notes.>>}, Uri.Helper's child read) and what a write asks of
     * the space (Space.Helper.resolveWrite). Below the network branch it is the network's, as every read and write
     * there is (see {@link #read}). The machine's data is this space's own store's, which keys a location by its labels
     * ({@link Space.Helper#directReaderWrapper}) and holds the data alone. A PART IS LISTED WHERE IT IS MOUNTED: a mount
     * at its label and its members below it, and a space, which answers below itself, by its own listing there (its rec
     * is its settings, no address below the label). The machine's own mounts are read live ({@link #read}) and never
     * listed
     */
    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        return vid -> {
            final String part = null == this.owner || !this.covers(vid) ? null : this.part(vid.qLess());
            if (null == part) return this.store.apply(vid);
            final List<String> branch = vid.qLess().segments();
            if (NET.equals(part)
                    && !branch.isEmpty()
                    && !this.analyzes(vid)
                    && this.owner.network() instanceof Space network)
                return network.directReader().apply(vid);
            final fURI asked = f(part);
            final Stream<String> named = !asked.hasPattern()
                    ? Stream.of(part)
                    : this.mounts.<Map<Obj, Obj>>jvm().keySet().stream()
                            .map(Obj::uriValue)
                            .filter(label -> label.test(asked))
                            .map(fURI::toString);
            return named.flatMap(label -> {
                        final fURI at = Machine.Helper.part(this.location, label);
                        final Obj mount = this.mountAt(label);
                        return null == mount
                                ? Stream.<IdObj>empty()
                                : mount instanceof Space space
                                        ? branch.isEmpty()
                                                ? Stream.<IdObj>empty()
                                                : IteratorUtil.stream(space.directReader()
                                                                .apply(vid.qLess()
                                                                        .machine(List.of())))
                                                        .map(id -> IdObj.of(
                                                                id.furi().machine(at.machine()), id.obj()))
                                        : branch.isEmpty()
                                                ? mount.stream().map(held -> IdObj.of(at, held))
                                                : mount.isPoly()
                                                        ? Space.Helper.unrollPoly(
                                                                at,
                                                                mount.as(),
                                                                vid.qLess()
                                                                        .machine(at.machine())
                                                                        .asNode())
                                                                .stream()
                                                        : Stream.<IdObj>empty();
                    })
                    .iterator();
        };
    }

    /**
     * THE RAW WRITER, at the addresses {@link #directReader} reads: the machine's data into its store, and A PART
     * WHERE IT IS MOUNTED ({@link #write} refused what cannot be written there). At a label the machine does not mount itself
     * a write mounts its obj in the mount table, and noobj unmounts it, closing what it held as a store's delete does;
     * below the label the mount takes it, a space through its own write and a poly in place. A pattern is received at every
     * mount it matches, each written as its own address is, as a store's pattern write does (AbstractMemorySpace); the
     * machine's own mounts are never written so
     */
    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        final BiFunction<fURI, Obj, Obj> data = Space.Helper.directWriterWrapper(super.directWriter());
        return (vid, obj) -> {
            final String part = null == this.owner || !this.covers(vid) ? null : this.part(vid.qLess());
            if (null == part) return data.apply(vid, obj);
            final List<String> branch = vid.qLess().segments();
            if (vid.hasPattern()) {
                (branch.isEmpty()
                                ? this.mounts.<Map<Obj, Obj>>jvm().keySet().stream()
                                        .map(label -> Machine.Helper.part(
                                                this.location, label.uriValue().toString()))
                                        .filter(at -> at.test(vid.qLess()))
                                : IteratorUtil.stream(this.directReader().apply(vid))
                                        .map(IdObj::furi))
                        .toList()
                        .forEach(at -> this.write(at, obj));
                return obj;
            }
            final Obj mount = this.mountAt(part);
            if (null == mount || (!branch.isEmpty() && !mount.isPoly())) {
                LOG.warn(
                        "machine %s has nothing mounted at %s that takes %s",
                        this.location, Machine.Helper.part(this.location, part), vid);
                return noobj();
            }
            final Obj label = uri(part);
            if (branch.isEmpty() && obj.isNoObj()) {
                // an unmount closes what it held, as a store's delete does, but never a machine or a component, which a
                // machine holds and closes itself (memSpace.close spares a machine so)
                final Obj unmounted = this.mounts.<Map<Obj, Obj>>jvm().remove(label);
                if (null != unmounted)
                    unmounted.stream()
                            .filter(held -> !(held instanceof Machine) && !(held instanceof Component))
                            .forEach(CommonUtil::close);
                return obj;
            }
            if (branch.isEmpty()) {
                // the routed child is asked under the lock route() takes, so a mount and a push at one label never both
                // succeed
                synchronized (this.mounts) {
                    if (this.routes(part)) {
                        LOG.warn(
                                "machine %s routes a child at the label of %s, so %s mounts nothing",
                                this.location, Machine.Helper.part(this.location, part), vid);
                        return noobj();
                    }
                    this.mounts.<Map<Obj, Obj>>jvm().put(label, obj);
                }
                return obj;
            }
            final fURI path = vid.qLess().machine(List.of());
            return mount instanceof Space space
                    ? space.write(path, obj)
                    : (Obj) mount.<Poly<?, ?>>as().at(uri(path.asRelative()), obj, MUTABLE);
        };
    }

    @Override
    public Obj write(final fURI vid, final Obj obj) {
        // a location past the root is the anti-machine (Marko, 2026-12-05): no machine stands there to take a write
        if (vid.s().isNeg())
            return transientFail(MTronException.of(
                    "%s refers to the anti-machine which exists in theory, but in practice does not.", vid));
        // AN ACCESS ALREADY PLACED (?hop=0: a write through this machine's own listener, Machine.write) IS THIS
        // SPACE'S,
        // the mark spent before the address is asked anything, as AbstractSpace spends it: a placed write meets every
        // refusal and every fold a plain one does
        if (vid.hasQ(HOP)) return this.write(vid.removeQ(HOP), obj);
        // A CHILD'S ADDRESS IS ITS SPACE'S, handed down the route table (Marko, 2026-12-05). Where no machine stands
        // the
        // write is refused with a fail filed nowhere: a thread standing in a popped frame files its fails in that
        // frame's
        // stack, whose route is gone, so filing would come straight back here
        final fURI child = this.childOf(vid.qLess());
        if (null != child) {
            final MachineSpace space = this.child(child);
            return null == space
                    ? transientFail(MTronException.of("no machine stands at %s to take %s", child, vid))
                    : space.write(vid, obj);
        }
        final String part = null == this.owner || !this.covers(vid) ? null : this.part(vid.qLess());
        final List<String> branch = vid.qLess().segments();
        if (PARENT.equals(part))
            return transientFail(MTronException.of("the spawning process id is read-only at %s", vid));
        // the route table is push's and pop's to write, never an address's
        if (ROUTE.equals(part))
            return transientFail(
                    MTronException.of("a machine's route table is written by push and pop, never at %s", vid));
        // ... and the name table's version counter moves with the table's writes, never at an address: a row stored at it,
        // or below it, would sit under the read that answers the version (BasicMemory.at), at every machine
        if (MEM.equals(part) && !branch.isEmpty() && REDIRECT_VERSION.equals(branch.getFirst()))
            return transientFail(MTronException.of(
                    "the name table's version counter moves with the table's writes, never at %s", vid));
        final boolean analyzes = null != part && this.analyzes(vid);
        // the network writes below itself: a field into its cache, a member's deletion its retraction, a value at a
        // member refused (BasicNetwork); the component itself is the machine's own mount, never written whole
        if (NET.equals(part) && !branch.isEmpty() && !analyzes)
            return this.owner.network().write(vid, obj);
        // ... and a space mounted at a label takes every write below it, its query and all, at the path past the label
        if (!branch.isEmpty() && this.mountAt(part) instanceof Space space)
            return space.write(vid.machine(List.of()), obj);
        // MEMORY'S OWN ?analq takes the requests for the spaces it routes to: ::mem/space/<s>?analq -> analysis::[…]
        if (MEM.equals(part) && vid.hasQ(QCollection.ANALQ) && QProc.Helper.checkQProcs(this.owner.memory(), vid))
            return QProc.Layer.write(this.owner.memory(), vid, obj, () -> obj);
        // AN ANALYZER IS WRITTEN IN PLACE: the analyzer IS its holder's meters, so a write at it declares its settings
        // (step, profile) field by field, and a write below it sets the one field. Its holder is a component's
        // (::a::<component>/analyzer) or held deeper (a profiled evaluation's, ::a::proc/comp/<n>/analyzer), reached
        // live. OFF IS NOOBJ (Marko, 2026-11-23): noobj at the analyzer removes it -- every verb is then handed null
        // and
        // records nothing -- and a rec written while it is absent installs a new one; noobj at a key of its analysis
        // mutes that probe, and any other value written there lifts the mute. What it derives (the analysis, its
        // mutes) takes no other write, and neither does a key inside a meter's reading. A ?subq registers in this
        // space.
        final int at = null == part || vid.hasQ() ? -1 : branch.indexOf(ANALYZER);
        final Obj holder = at >= 0 ? this.holder(part, branch.subList(0, at)) : noobj();
        // an analyzer its holder keeps, else the one its ?analq holds (~::mem/analyzer, ~::mem/space/<s>/analyzer,
        // ~::instset/m/math/analyzer), which is written as the holder's own is, but comes and goes with its q-proc, never
        // by a write at it
        final Analyzer analq = holder instanceof Analyzer.Aggregator aggregator && null != aggregator.analyzer()
                ? null
                : holder instanceof Addressable source ? source.analq() : null;
        if (holder instanceof Analyzer.Aggregator || null != analq) {
            final List<String> field = branch.subList(at + 1, branch.size());
            final boolean analysis = !field.isEmpty() && ANALYSIS.equals(field.getFirst());
            final Analyzer analyzer = null != analq ? analq : ((Analyzer.Aggregator) holder).analyzer();
            if (null != analq && field.isEmpty()) {
                LOG.warn(
                        "%s's analyzer is its analq's, and comes and goes with that q-proc (write its q): %s refused",
                        holder.vid(), vid);
                return noobj();
            }
            final Set<fURI> meters = Set.of(Analysis.COUNTER_TID, Analysis.GAUGE_TID, Analysis.TIMER_TID);
            if ((analysis && 1 == field.size())
                    || (!field.isEmpty()
                            && Set.of(Analyzer.MUTE, uri(FORMAT), uri(CAP), uri(REQUEST), uri(READING)).contains(uri(field.getFirst())))) {
                LOG.warn(
                        "an analyzer's analysis, mutes, cap, requests and readings are derived, not written (mute a probe at analysis/<probe>; ask at <addr>?analq): %s refused",
                        vid);
                return noobj();
            }
            if (field.isEmpty() && !obj.isRec() && !obj.isNoObj()) {
                LOG.warn("an analyzer is written a rec (its settings) or noobj (off): %s refused", vid);
                return noobj();
            }
            if (null == analyzer && !field.isEmpty()) {
                LOG.warn("%s keeps no analyzer (a rec written at it installs one): %s refused", holder.vid(), vid);
                return noobj();
            }
            if (analysis
                    && IntStream.range(2, field.size())
                            .anyMatch(end -> meters.contains(analyzer.analysis()
                                    .at(uri(String.join("/", field.subList(1, end))))
                                    .tid()
                                    .basePath()))) {
                LOG.warn("a key inside a meter's reading is no probe: %s refused", vid);
                return noobj();
            }
            return QProc.Layer.write(this, vid, obj, () -> {
                if (field.isEmpty() && obj.isNoObj()) ((Analyzer.Aggregator) holder).analyzer(null);
                else if (null == analyzer && obj.isRec())
                    // a component's publishes at its address; one held deeper is read where it is held
                    ((Analyzer.Aggregator) holder)
                            .analyzer(new BasicAnalyzer(
                                    new LinkedHashMap<>(
                                            Space.Helper.strip(obj).asRec().jvm()),
                                    MACH_ANALYZER_TID,
                                    null,
                                    0 == at ? part : null));
                else if (analysis) analyzer.mute(f(String.join("/", field.subList(1, field.size()))), obj.isNoObj());
                else if (field.equals(List.of(STATE))) analyzer.active(Analyzer.activeState(Space.Helper.strip(obj)));
                else if (!field.isEmpty()) analyzer.at(uri(String.join("/", field)), Space.Helper.strip(obj), MUTABLE);
                else if (obj.isRec()) {
                    final Rec settings = Space.Helper.strip(obj).asRec();
                    if (settings.jvm().containsKey(uri(STATE))) analyzer.active(Analyzer.activeState(settings.at(STATE)));
                    settings.jvm().forEach((key, value) -> {
                        if (!uri(STATE).equals(key) && !uri(FORMAT).equals(key) && !uri(ANALYSIS).equals(key) && !Analyzer.MUTE.equals(key))
                            analyzer.at(key, value, MUTABLE);
                    });
                }
                return obj;
            });
        }
        // THE INSTSET TAKES EVERY WRITE BELOW IT (ruling 17), at its declaration tables, ~::instset/<table>/<name>, into this
        // machine's own level: BasicInstSet refuses any other name
        if (INSTSET.equals(part) && !vid.hasQ() && !branch.isEmpty())
            return this.owner.instset().write(vid.qLess().machine(List.of()).asRelative(), obj);
        // THE PATTERN IS THE MACHINE'S OWN MOUNT, a uri, so it holds nothing below it
        if (PATTERN.equals(part) && !vid.hasQ() && !branch.isEmpty())
            return transientFail(MTronException.of(
                    "machine %s has %s mounted at %s, which holds nothing at %s",
                    this.location,
                    this.owner.atDirect(uri(PATTERN)),
                    Machine.Helper.part(this.location, PATTERN),
                    vid));
        // A PART IS A MOUNT (Marko, 2026-12-05: the machine component of a fURI "represents a resource (much like the
        // authority aspect of a fURI). If that resource doesn't exist, then fail."). The machine mounts its components
        // and
        // its pattern itself, in its rec. Any other label mounts what is written at it, in this space's mount table
        // (ruling 17: "can be mounted in the MachineSpace"), and the write is received through the space's own write (below):
        // its q-procs (a lock guards a mount, a subscription hears one) and its raw writer, which mounts at the label,
        // unmounts at noobj and writes into the mount below the label (directWriter), so a rec written at a branch
        // below
        // the label merges into the mount, as it does into data. Refused here is what cannot be written: a write below a
        // label
        // where nothing is mounted, one below a mount that holds nothing there, and a mount at a label a child is
        // routed
        // under, as push names no child at a part. A pattern is received at every match (directWriter)
        final Obj mount = vid.hasQ() ? null : this.mountAt(part);
        if (null != mount) {
            final fURI mountedAt = Machine.Helper.part(this.location, part);
            if (branch.isEmpty() && !obj.isNoObj() && this.routes(part))
                return transientFail(MTronException.of(
                        "machine %s routes a child at the label of %s, so nothing is mounted there",
                        this.location, mountedAt));
            if (!branch.isEmpty() && mount.isNoObj())
                return transientFail(
                        MTronException.of("machine %s has nothing mounted at %s", this.location, mountedAt));
            if (!branch.isEmpty() && !(mount.isPoly() && (!mount.isLst() || CommonUtil.isInt(branch.getFirst()))))
                return transientFail(MTronException.of(
                        "machine %s has %s mounted at %s, which holds nothing at %s",
                        this.location, mount, mountedAt, vid));
        }
        if (null != part
                && !vid.hasQ()
                && branch.isEmpty()
                && MOUNTS_OF_THE_MACHINE.contains(part)
                && !COMPILER.equals(part)
                && !PROC.equals(part))
            return transientFail(MTronException.of(
                    "machine %s mounts %s itself, so %s is never written whole", this.location, part, vid));
        // a component is the machine's own rec, so its write folds there — through the COMPONENT's own rec, which is
        // the object the machine holds (writing the machine rec itself would re-type the whole machine). The compiler
        // holds the typer's state; the processor indexes its computers and holds the fail stacks, written through the
        // q-processors this space speaks so a fail's ?incrq mints its key in the stack it is filed in. THE MEMORY holds
        // the space index at ::a::mem/space, so a write below it is applied to that index in place
        final boolean folds = (MEM.equals(part) && !branch.isEmpty())
                || (COMPILER.equals(part) && !vid.hasQ())
                || (PROC.equals(part) && (!vid.hasQ() || vid.hasQ(QCollection.INCRQ)));
        if (!folds) return super.write(vid, obj);
        final Obj below = uri(String.join("/", branch));
        if (MEM.equals(part))
            // THE MEMORY IS THE SOLE OWNER OF ITS SPACES: ::a::mem/space/<mount> reads the LIVE space out of the memory
            // rec, so a write there must be written to that space too.
            return QProc.Layer.write(this, vid, obj, () -> {
                // A MOUNT IS THE CONSTRUCTION'S REGISTRATION: addSpace recorded the live space under its mount key,
                // and the value the mount expression carries IS that space. Store it through the index (not as a
                // nested data rec) so the address and the index name the same object.
                if (obj instanceof Space mounted) {
                    this.owner.memory().addSpace(mounted);
                    return obj;
                }
                this.owner.memory().at(below, Space.Helper.strip(obj), MUTABLE);
                // a route, a q-proc or a space's config changes what a compile reads: the memory changed
                this.owner.memory().changed();
                return obj;
            });
        if (COMPILER.equals(part)) {
            // A COMPILER WRITE IS CHECKED BY THE COMPILER IN FORCE, NEVER BY ITSELF. compiler::T's predicate runs
            // through the processor, and runtime resolution asks the machine's own resolver, so a write typed IN PLACE
            // was checked by the stage it was installing: a first-find selector resolved the predicate first-match
            // and, in a vocabulary wide enough for the first match to be wrong, refused itself. So the write is received in a
            // CANDIDATE: a copy of the compiler and of every stage along the written path (the other stages shared),
            // written in place (MUTABLE installs the very obj given, where an IMMUTABLE copy of an equal map answers
            // the
            // original) and typed at each level while the machine still compiles with the live compiler. Only a
            // candidate that passed becomes the live compiler's stages.
            final Compiler live = this.owner.compiler();
            final Rec candidate = live.clone().asRec();
            Rec level = candidate;
            for (final String stage : branch.subList(0, Math.max(0, branch.size() - 1))) {
                final Obj held = level.atDirect(uri(stage));
                if (!held.isRec()) break;
                final Rec copy = held.clone().asRec();
                level.jvm().put(uri(stage), copy);
                level = copy;
            }
            candidate.at(below, Space.Helper.strip(obj), MUTABLE);
            live.self(candidate.jvm(), live.tid(), live.vid());
            // ... and the machine compiles as the written compiler does from now on: the compiler changed
            live.changed();
            return obj;
        }
        return QProc.Layer.write(this, vid, obj, () -> {
            final Processor processor = this.owner.processor();
            processor.at(below, Space.Helper.strip(obj), MUTABLE);
            // the computers a processor minted and the fails it filed are what it ran, never what it is (its tracer,
            // its analyzer): only a write of what it is changes it
            final String field = branch.isEmpty() ? null : branch.getFirst();
            if (!COMP.equals(field) && !"fail".equals(field)) processor.changed();
            return obj;
        });
    }
}
