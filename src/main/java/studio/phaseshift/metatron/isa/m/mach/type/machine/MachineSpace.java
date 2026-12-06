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

import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.util.MTronException;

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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.MEM_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ANALYZER_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * MACHINE SPACE — a machine's own address space (Marko, 2026-10-25: "this space will be the primary space when
 * accessing a Machine and will be used solely for the Machine sphere of influence"), and its ONLY one, answering the
 * machine's LOCATION (docs/design/furi-location-data.md, rulings 11 to 19): {@code ::a::b::}, its parts and its data,
 * the root also every unlocated address ({@code /x} is {@code ::/x}, ruling 9). The data dimension is orthogonal to the
 * machine dimension (Marko, 2026-12-04: {@code ::/#} "isn't a superset of {@code ::a::/#}"), so a child's location and
 * its data are its own space's. A MACHINE'S SPACE ROUTES ITS CHILDREN
 * (Marko, 2026-12-05): its {@code route} table holds, at each child's location, an opaque Java pointer to the child's
 * space ({@code ::a::b:: => λ}), so an address below a child is handed down the table one label at a time. Only the
 * root's space is in memory's index, covering every location ({@code ::#}); a more specific space (a schema instset at
 * {@code ~::mem/space/<name>/instset/#}, a space mounted below the location) wins its own addresses, as the most
 * specific space always does. What it answers itself:
 * <ul>
 *     <li>{@code ::a::} — the machine itself, live;</li>
 *     <li>{@code ::a::net/…} — handed to the network, a space of its own (a memSpace store behind it, whose raw
 *     reader the uri tree walks): its fields, its member maps and their members at their keys' paths are read as any
 *     memSpace's data, a member (a peer, a listener) is constructed, never written, and {@code -> noobj} retracts it
 *     ({@link studio.phaseshift.metatron.isa.m.mach.type.network.BasicNetwork}). The component itself, at
 *     {@code ::a::net}, is read live as every component is;</li>
 *     <li>{@code ::a::proc/…} — the processor, read live and written in place: the computers it indexes
 *     ({@code comp/<n>}) and the fail stacks, the machine's ({@code fail}) and each evaluation's under the computer
 *     that ran it ({@code comp/<n>/fail}), whose {@code ?incrq} keys this space's q-processors mint;</li>
 *     <li>{@code ::a::cmpl/…} — written in place: the typer's state lives at {@code ::a::cmpl/typer/check};</li>
 *     <li>{@code ::a::<component>/analyzer/…} — a measuring component's analyzer (the network's, the processor's): read
 *     live through the component that carries it, written in place (a write declares its settings, never replaces it),
 *     and subscribed to here, so one {@code ?subq} registry hears every analyzer's publication. A data space's metrics
 *     are its {@code ?analq} q-proc, not a component analyzer;</li>
 *     <li>{@code ::a::<component>/…} — any component, read live; a branch pattern answers each match at its address
 *     ({@code vid => obj}), as a space's does, which is what {@code @} needs to anchor a value. What the component
 *     does not hold, the store answers: a write under {@code ~::mem} or {@code ~::isa} that is no part of it lands
 *     there;</li>
 *     <li>{@code ::a::route} — the route table, {@code [::a::b:: => λ]}: push writes a child's route and pop deletes
 *     it ({@link #route});</li>
 *     <li>everything else — the machine's data ({@code ::a::/sys/log}, {@code ::a::/thread}, …) and every query —
 *     held in this space's OWN store (it is a {@link memSpace} for that), through its q-processors. The machine itself
 *     is never stored here.</li>
 * </ul>
 */
public final class MachineSpace extends memSpace {

    private final Machine owner;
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
     * the parts the machine mounts itself: its components and its pattern (a write at one is no mount)
     */
    private static final Set<String> MOUNTS_OF_THE_MACHINE = Set.of(MEM, NET, ISA, CMPL, PROC, PATTERN);
    /**
     * the route table, {@code [::a::b:: => λ]}: made once with the space, so pushes into one parent never race to make it,
     * and read at its part ({@code ::a::route}, see {@link #read}). It is no field of the space's rec, which would read
     * as data placement (AbstractSpace asks every read and write of a space that holds a {@code route})
     */
    private final Rec table = rec(new ConcurrentHashMap<>());

    /**
     * The space of {@code machine}, which must have a vid, its location: its pattern is everything at or below the
     * location, with its data ({@code {::a::#,::a::#/#}}, the machine, its parts and its children's), and the root's also
     * every unlocated address ({@code {/#,::#,::#/#}}). Its vid is the location, and the root's is indexed there.
     */
    public MachineSpace(final Machine machine) {
        super(mutableMap(uri(PATTERN), uri(pattern(machine.vid()))), MEM_SPACE_TID, machine.vid(), false);
        this.owner = machine;
        this.location = machine.vid();
        final List<String> closed = this.location.machine();
        this.labels = closed.subList(0, Math.max(1, closed.size() - 1));
        // the q-processors the machine's addresses speak: a ?docq, ?subq, ?lockq or ?mimeq lands here, and so does an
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
        return at.size() > this.labels.size() + 1 && at.subList(0, this.labels.size()).equals(this.labels)
                ? fURI.Singleton.empty().machine(Stream.concat(at.subList(0, this.labels.size() + 1).stream(), Stream.of("")).toList())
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
        return this.table.<Map<Obj, Obj>>jvm().get(key) instanceof Inst pointer && pointer.f().apply(key, pointer) instanceof MachineSpace space ? space : null;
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
     * (ruling 4).
     */
    public void route(final fURI location, final MachineSpace space) {
        this.table.jvm().put(uri(fURI.Singleton.empty().machine(location.machine())), instLambda((lhs, inst) -> space));
    }

    /**
     * UNROUTE A CHILD, which pop does, only while the route is {@code machine}'s: a location pushed again since routes
     * the newer machine, and that route stays. Atomic with a push that routes the location meanwhile.
     */
    public void unroute(final fURI location, final Machine machine) {
        this.table.<Map<Obj, Obj>>jvm().computeIfPresent(uri(fURI.Singleton.empty().machine(location.machine())),
                (key, route) -> route instanceof Inst pointer && pointer.f().apply(key, pointer) instanceof MachineSpace space
                        && space.owner == machine ? null : route);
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
     * Is {@code vid} one of the machine's own parts — the machine itself, a component, or its route table — rather
     * than its data? The address must already be absolute: memory resolves {@code ~}.
     */
    public boolean covers(final fURI vid) {
        if (null == this.location)
            return false;
        final fURI at = vid.qLess();
        // A SCHEME OR A HOST NAMES ANOTHER RESOURCE OR ANOTHER PROCESS: ws://peer:8555::net is the peer's network
        if (at.hasScheme() || at.hasHost())
            return false;
        return (at.path().isEmpty() && at.machine().equals(this.location.machine())) || null != this.part(at);
    }

    /**
     * the part an address names, the label one past the machine's location ({@code ::a::proc/fail} names
     * {@code proc}), or {@code null} for the machine itself, its data and any other machine's address
     */
    private String part(final fURI vid) {
        final List<String> at = vid.machine();
        return at.size() == this.labels.size() + 1 && !at.getLast().isEmpty() && at.subList(0, this.labels.size()).equals(this.labels)
                ? at.getLast() : null;
    }

    /**
     * whether an address it covers names a component's analyzer, {@code ::a::<component>/analyzer[/…]}
     */
    private boolean analyzes(final fURI vid) {
        final List<String> branch = vid.qLess().segments();
        return !branch.isEmpty() && ANALYZER.equals(branch.getFirst());
    }

    @Override
    public Obj read(final fURI vid) {
        // a location past the root is the anti-machine (Marko, 2026-12-05): no machine stands there to answer
        if (vid.s().isNeg())
            throw MTronException.of("%s refers to the anti-machine which exists in theory, but in practice does not.", vid);
        // A CHILD'S ADDRESS IS ITS SPACE'S, handed down the route table (Marko, 2026-12-05)
        final fURI child = this.childOf(vid.qLess());
        if (null != child) {
            final MachineSpace space = this.child(child);
            return null == space ? noobj() : space.read(vid);
        }
        if (null == this.owner || !this.covers(vid))
            return super.read(vid);
        final String part = this.part(vid.qLess());
        final List<String> branch = vid.qLess().segments();
        if (ROUTE.equals(part) && branch.isEmpty() && !vid.hasQ())
            return this.table;
        // the network answers below itself, a space of its own: fields, and members at their keys' paths (and the
        // q-procs it speaks); the component's own address is read live, as every component's is. ITS ANALYZER is the
        // machine's to answer, as every component's is: one ?subq registry then hears every analyzer
        // (~::+/analyzer/analysis?subq), and the analyzer is read live through the component that carries it
        if (NET.equals(part) && !branch.isEmpty() && !this.analyzes(vid))
            // the network IS a space now: its own read applies the layer, so bracketing here would double the hooks
            return this.owner.network().read(vid);
        // MEMORY'S OWN ?analq answers for the spaces it routes to (::mem/space/<s>?analq), never the store's
        if (MEM.equals(part) && vid.hasQ(QCollection.ANALQ) && QProc.Helper.checkQProcs(this.owner.memory(), vid))
            return QProc.Layer.read(this.owner.memory(), vid, () -> noobj());
        // a query on the machine or a part is the store's: the component itself is no doc
        if (vid.hasQ())
            return super.read(vid);
        if (null == part)
            return this.owner;
        // AN ANALYZER IS READ WHERE ITS HOLDER IS: the holder's own (~::net/analyzer, a profiled computer's), else the
        // one its ?analq holds (~::mem/analyzer, ~::mem/space/<s>/analyzer), the path below it walked into it
        final int held = branch.indexOf(ANALYZER);
        if (held >= 0) {
            Obj holder = this.owner.atDirect(uri(part));
            for (final String segment : branch.subList(0, held))
                holder = holder.isRec() ? holder.asRec().atDirect(uri(segment)) : noobj();
            final Analyzer analyzer = holder instanceof Analyzer.Aggregator aggregator && null != aggregator.analyzer()
                    ? aggregator.analyzer() : holder instanceof Addressable source ? source.analq() : null;
            if (null != analyzer)
                return held + 1 == branch.size() ? analyzer : analyzer.at(uri(String.join("/", branch.subList(held + 1, branch.size()))));
        }
        // any other part, read live: the branch walked into the component as it stands (the whole branch, so
        // ~::mem/previous walks into the memory rather than collapsing to its name). A BRANCH PATTERN (what @ reads)
        // answers each match at its address, vid => obj, as a space's pattern read does: @ stamps the value with it, so
        // a fail read that way from a stack can be caught out of it
        final Obj component = this.owner.at(uri(part));
        final Obj live = vid.isBranch() && vid.hasPattern() && component.isPoly()
                ? objs(Space.Helper.unrollPoly(Machine.Helper.part(this.location, part), component.as(), vid.qLess().asNode())
                        .stream()
                        .filter(id -> !id.obj().isNoObj())
                        .map(id -> rel(id.furi().toUri(), id.obj())))
                : branch.isEmpty() ? component : this.owner.at(uri(part + "/" + String.join("/", branch)));
        // A PART ANSWERS FROM ITS MOUNT, never from the store, which holds the machine's data alone: what the instset
        // does not model is its own store's to answer, through its union (a write below ~::isa lands there), and the rest
        // of a part is what is mounted there or nothing
        return live.isNoObj() && ISA.equals(part) && !branch.isEmpty() ? this.owner.instset().read(f(String.join("/", branch))) : live;
    }

    /**
     * THE RAW READER BELOW THE NETWORK BRANCH IS THE NETWORK'S, as every read and write there is (see {@link #read}):
     * it is what the uri tree walks ({@code ::a::net.>>}, Uri.Helper's child read). Everything else is this space's
     * own store, which keys a location by its labels ({@link Space.Helper#directReaderWrapper}) and holds the
     * machine's data alone: a part is a mount, answered where it is mounted.
     */
    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        final Function<fURI, Iterator<IdObj>> store = Space.Helper.directReaderWrapper(super.directReader(), this.location);
        return vid -> null != this.owner && this.covers(vid) && NET.equals(this.part(vid.qLess())) && !vid.qLess().segments().isEmpty()
                && !this.analyzes(vid) && this.owner.network() instanceof Space network
                ? network.directReader().apply(vid)
                : store.apply(vid);
    }

    /**
     * the store's raw writer, at the keys {@link #directReader} reads
     */
    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        return Space.Helper.directWriterWrapper(super.directWriter());
    }

    @Override
    public Obj write(final fURI vid, final Obj obj) {
        // a location past the root is the anti-machine (Marko, 2026-12-05): no machine stands there to take a write
        if (vid.s().isNeg())
            return transientFail(MTronException.of("%s refers to the anti-machine which exists in theory, but in practice does not.", vid));
        // A CHILD'S ADDRESS IS ITS SPACE'S, handed down the route table (Marko, 2026-12-05). Where no machine stands the
        // write is refused with a fail filed nowhere: a thread standing in a popped frame files its fails in that frame's
        // stack, whose route is gone, so filing would come straight back here
        final fURI child = this.childOf(vid.qLess());
        if (null != child) {
            final MachineSpace space = this.child(child);
            return null == space ? transientFail(MTronException.of("no machine stands at %s to take %s", child, vid)) : space.write(vid, obj);
        }
        final String part = null == this.owner || !this.covers(vid) ? null : this.part(vid.qLess());
        final List<String> branch = vid.qLess().segments();
        // the route table is push's and pop's to write, never an address's
        if (ROUTE.equals(part))
            return transientFail(MTronException.of("a machine's route table is written by push and pop, never at %s", vid));
        final boolean analyzes = null != part && this.analyzes(vid);
        // the network writes below itself: a field into its cache, a member's deletion its retraction, a value at a
        // member refused (BasicNetwork); the component's own address is the store's, as every component's is
        if (NET.equals(part) && !branch.isEmpty() && !analyzes)
            return this.owner.network().write(vid, obj);
        // MEMORY'S OWN ?analq takes the requests for the spaces it routes to: ::mem/space/<s>?analq -> analysis::[…]
        if (MEM.equals(part) && vid.hasQ(QCollection.ANALQ) && QProc.Helper.checkQProcs(this.owner.memory(), vid))
            return QProc.Layer.write(this.owner.memory(), vid, obj, () -> obj);
        // AN ANALYZER IS WRITTEN IN PLACE: the analyzer IS its holder's meters, so a write at it declares its settings
        // (step, profile) field by field, and a write below it sets the one field. Its holder is a component's
        // (::a::<component>/analyzer) or held deeper (a profiled evaluation's, ::a::proc/comp/<n>/analyzer), reached
        // live. OFF IS NOOBJ (Marko, 2026-11-23): noobj at the analyzer removes it -- every verb is then handed null and
        // records nothing -- and a rec written while it is absent installs a new one; noobj at a key of its analysis
        // mutes that probe, and any other value written there lifts the mute. What it derives (the analysis, its
        // mutes) takes no other write, and neither does a key inside a meter's reading. A ?subq registers in this space.
        final int at = null == part || vid.hasQ() ? -1 : branch.indexOf(ANALYZER);
        Obj holder = at >= 0 ? this.owner.atDirect(uri(part)) : noobj();
        for (final String segment : at >= 0 ? branch.subList(0, at) : List.<String>of())
            holder = holder.isRec() ? holder.asRec().atDirect(uri(segment)) : noobj();
        // an analyzer its holder keeps, else the one its ?analq holds (~::mem/analyzer, ~::mem/space/<s>/analyzer),
        // which is written as the holder's own is, but comes and goes with its q-proc, never by a write at it
        final Analyzer analq = holder instanceof Analyzer.Aggregator aggregator && null != aggregator.analyzer() ? null
                : holder instanceof Addressable source ? source.analq() : null;
        if (holder instanceof Analyzer.Aggregator || null != analq) {
            final Obj held = holder;
            final List<String> field = branch.subList(at + 1, branch.size());
            final boolean analysis = !field.isEmpty() && ANALYSIS.equals(field.getFirst());
            final Analyzer analyzer = null != analq ? analq : ((Analyzer.Aggregator) holder).analyzer();
            if (null != analq && field.isEmpty()) {
                LOG.warn("%s's analyzer is its analq's, and comes and goes with that q-proc (write its q): %s refused", holder.vid(), vid);
                return noobj();
            }
            final Set<fURI> meters = Set.of(Analysis.COUNTER_TID, Analysis.GAUGE_TID, Analysis.TIMER_TID);
            if ((analysis && 1 == field.size()) || (!field.isEmpty() && Set.of(Analyzer.MUTE, uri("cap"), uri("request")).contains(uri(field.getFirst())))) {
                LOG.warn("an analyzer's analysis, mutes, cap and requests are derived, not written (mute a probe at analysis/<probe>; ask at <addr>?analq): %s refused", vid);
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
            if (analysis && IntStream.range(2, field.size()).anyMatch(end ->
                    meters.contains(analyzer.analysis().at(uri(String.join("/", field.subList(1, end)))).tid().basePath()))) {
                LOG.warn("a key inside a meter's reading is no probe: %s refused", vid);
                return noobj();
            }
            return QProc.Layer.write(this, vid, obj, () -> {
                if (field.isEmpty() && obj.isNoObj())
                    ((Analyzer.Aggregator) held).analyzer(null);
                else if (null == analyzer && obj.isRec())
                    // a component's publishes at its address; one held deeper is read where it is held
                    ((Analyzer.Aggregator) held).analyzer(new BasicAnalyzer(new LinkedHashMap<>(Space.Helper.strip(obj).asRec().jvm()), MACH_ANALYZER_TID, null,
                            0 == at ? part : null));
                else if (analysis)
                    analyzer.mute(f(String.join("/", field.subList(1, field.size()))), obj.isNoObj());
                else if (!field.isEmpty())
                    analyzer.at(uri(String.join("/", field)), Space.Helper.strip(obj), MUTABLE);
                else if (obj.isRec())
                    Space.Helper.strip(obj).asRec().jvm().forEach((key, value) -> {
                        if (!uri(ANALYSIS).equals(key) && !Analyzer.MUTE.equals(key))
                            analyzer.at(key, value, MUTABLE);
                    });
                return obj;
            });
        }
        // the instset takes every write below it, as the network does: its table doors, ~::isa/<table>/<name>, into this
        // machine's own level, and the rest into its own store (BasicInstSet); each component's data is its own branch
        // (ruling 12)
        if (ISA.equals(part) && !vid.hasQ() && !branch.isEmpty())
            return this.owner.instset().write(f(String.join("/", branch)), obj);
        // A PART IS A MOUNT (Marko, 2026-12-05: the machine component of a fURI "represents a resource (much like the
        // authority aspect of a fURI). If that resource doesn't exist, then fail."). A write at a part the machine does
        // not mount itself mounts its obj there, in the machine's rec beside the components (ruling 17), and noobj
        // unmounts it; a write below a part goes to what is mounted there, and fails where nothing is. The machine mounts
        // its components and its pattern itself, so a write at one of those is no mount
        if (null != part && !vid.hasQ() && !MOUNTS_OF_THE_MACHINE.contains(part)) {
            final Obj mounted = this.owner.atDirect(uri(part));
            if (branch.isEmpty()) {
                if (obj.isNoObj())
                    this.owner.jvm().remove(uri(part));
                else
                    // WHAT A PART STORES HAS NO VID, as what a space stores has none (Space.Helper.strip, Marko
                    // 2026-12-05): a mount, a value below one, a component's field. A live obj is mounted as itself
                    this.owner.jvm().put(uri(part), Space.Helper.strip(obj));
                return obj;
            }
            if (mounted.isNoObj())
                return transientFail(MTronException.of("machine %s has nothing mounted at %s", this.location, Machine.Helper.part(this.location, part)));
            if (mounted instanceof Space space)
                return space.write(f(String.join("/", branch)), obj);
            if (!mounted.isRec())
                return transientFail(MTronException.of("machine %s has %s mounted at %s, which holds nothing below it", this.location, mounted, Machine.Helper.part(this.location, part)));
            mounted.asRec().at(uri(String.join("/", branch)), Space.Helper.strip(obj), MUTABLE);
            return obj;
        }
        if (null != part && !vid.hasQ() && branch.isEmpty() && !CMPL.equals(part) && !PROC.equals(part))
            return transientFail(MTronException.of("machine %s mounts %s itself, so %s is never written whole", this.location, part, vid));
        // a component is the machine's own rec, so its write folds there — through the COMPONENT's own rec, which is
        // the object the machine holds (writing the machine rec itself would re-type the whole machine). The compiler
        // holds the typer's state; the processor indexes its computers and holds the fail stacks, written through the
        // q-processors this space speaks so a fail's ?incrq mints its key in the stack it is filed in. THE MEMORY holds
        // the space index at ::a::mem/space, so a write below it is applied to that index in place
        final boolean folds = (MEM.equals(part) && !branch.isEmpty())
                || (CMPL.equals(part) && !vid.hasQ())
                || (PROC.equals(part) && (!vid.hasQ() || vid.hasQ(QCollection.INCRQ)));
        if (!folds)
            return super.write(vid, obj);
        final Obj below = uri(String.join("/", branch));
        if (MEM.equals(part))
            // THE MEMORY IS THE SOLE OWNER OF ITS SPACES: ::a::mem/space/<mount> reads the LIVE space out of the memory
            // rec, so a write there must land on that space too.
            return QProc.Layer.write(this, vid, obj, () -> {
                // A MOUNT IS THE CONSTRUCTION'S REGISTRATION: addSpace recorded the live space under its mount key,
                // and the value the mount expression carries IS that space. Store it through the index (not as a
                // nested data rec) so the address and the index name the same object.
                if (obj instanceof Space mounted) {
                    this.owner.memory().addSpace(mounted);
                    return obj;
                }
                this.owner.memory().at(below, Space.Helper.strip(obj), MUTABLE);
                return obj;
            });
        if (CMPL.equals(part)) {
            // A COMPILER WRITE IS CHECKED BY THE COMPILER IN FORCE, NEVER BY ITSELF. compiler::T's predicate runs
            // through the processor, and runtime resolution asks the machine's own resolver, so a write typed IN PLACE
            // was checked by the stage it was installing: a first-find selector resolved the predicate first-match
            // and, in a vocabulary wide enough for the first match to be wrong, refused itself. So the write lands in a
            // CANDIDATE: a copy of the compiler and of every stage along the written path (the other stages shared),
            // written in place (MUTABLE installs the very obj given, where an IMMUTABLE copy of an equal map answers the
            // original) and typed at each level while the machine still compiles with the live compiler. Only a
            // candidate that passed becomes the live compiler's stages.
            final Compiler live = this.owner.compiler();
            final Rec candidate = live.clone().asRec();
            Rec level = candidate;
            for (final String stage : branch.subList(0, Math.max(0, branch.size() - 1))) {
                final Obj held = level.atDirect(uri(stage));
                if (!held.isRec())
                    break;
                final Rec copy = held.clone().asRec();
                level.jvm().put(uri(stage), copy);
                level = copy;
            }
            candidate.at(below, Space.Helper.strip(obj), MUTABLE);
            live.self(candidate.jvm(), live.tid(), live.vid());
            return obj;
        }
        return QProc.Layer.write(this, vid, obj, () -> {
            this.owner.processor().at(below, Space.Helper.strip(obj), MUTABLE);
            return obj;
        });
    }
}
