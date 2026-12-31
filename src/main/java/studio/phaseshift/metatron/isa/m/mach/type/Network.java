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

import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.NetworkTopology;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Binder;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Selector;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.mach.type.network.NetworkSupervisor;
import studio.phaseshift.metatron.isa.m.mach.type.network.Signatures;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.space.variableStack;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MObjs;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.REPLY_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.ROOT_MACHINE_VID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The <b>Network</b> component of a Machine: the peers this frame can reach, and the origin arithmetic that
 * decides what "reachable" and "mine" mean.
 * <p>
 * It carries two maps, deliberately not one: {@code roster} is what the system <b>knows</b> — connectionless
 * endpoints, read at {@link #ROOT_ROSTER} so every machine reads the one listing — and {@code peer} is what
 * <b>this</b> machine has connected. Knowledge is inherited, reach is not. A third field, {@code listener}, is the
 * machine's <b>presence</b>: the sockets it serves through. A port binds once per physical machine, so presence is
 * inherited down to every child — but each machine keeps its own routes on a socket, and they leave with it.
 * <p>
 * Like Memory and the ISA it is <em>meant</em> to accumulate, so that a frame wraps it with a
 * {@link ComponentUnion} rather than replacing it and a frame that connects a peer adds to its own level while
 * inheriting the rest. <b>The names already do</b>: a row is written to THIS level's table and resolution shadows the
 * frame stack (see {@link Component.Prefix.Helper#effectivePrefix(Component.Prefix, fURI)}), so a name declared at the root is inherited and a frame that needs a
 * different meaning shadows it. <b>Peers do not accumulate yet</b>: a connect made while standing in a child is written
 * at the address, and the address is one address at every depth, so the child's peer table is the parent's. The union
 * is the change that gives a child a level of its own there.
 * <p>
 * Membership is also a <em>capability</em>, unlike an address or a vocabulary. Memory's union is sound because an
 * address means the same thing at every depth, so inheriting is pure extension; read-through on a roster instead
 * answers "may this child connect the parent's peer" with a silent yes. Expressing a frame deliberately NARROWER than
 * its parent is therefore the union's open question, and it needs a shadow-and-deny arm rather than a copy of
 * {@link studio.phaseshift.metatron.isa.m.mach.type.memory.MemoryUnion}.
 * <p>
 * The origin algebra lives here rather than on the Router because it is not routing — it is what the network
 * <em>is</em>. Every question about whether two addresses denote the same service, or whether a host names this
 * machine, is a question about reachability.
 * <p>
 * <b>Denotation accumulates with shadowing; reach does not.</b> A name is inherited down the frame stack — the frame
 * that declares it owns it, a child may override it, and {@code pop} gives the shadowed meaning back — while a connect
 * answers "may THIS level reach the parent's peer" and is therefore never inherited. An unreachable origin still fails
 * loudly rather than resolving elsewhere.
 * <p>
 * <b>The index is kept true.</b> A member whose client is a {@link Link} is supervised for as long as it is
 * indexed: a connection that fails is reconnected in place (on a capped backoff, and at once when a request needs it),
 * and leaves the map when the owner hangs up or the supervisor exhausts its reconnect attempts.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Network extends Addressable, Component.Prefix, Closeable {

    GraphittyLogger WIRE_LOG = Graphitty.log(Network.class);

    /**
     * this machine's connections, and the root's — {@code ~} follows {@code move}.
     */
    fURI CURRENT_PEER = f("~::net/peer");

    fURI ROOT_PEER = f("::net/peer");
    fURI LOCAL_AUTHORITY = f("//local");
    /**
     * known endpoints: knowledge is the root's, reach is this machine's.
     */
    fURI CURRENT_ROSTER = f("~::net/roster");

    fURI ROOT_ROSTER = f("::net/roster");
    /**
     * THE WIRE'S PROBES in a level's analyzer: the frames that crossed its sockets each way, counted where each one
     * crosses, and {@code peer}, a gauge of the peers the level holds, sampled when the analysis is read.
     */
    fURI WIRE_MESSAGE_SENT = f(WIRE).extend(MESSAGE).extend(SENT);
    fURI WIRE_MESSAGE_RECV = f(WIRE).extend(MESSAGE).extend(RECV);
    fURI WIRE_BYTE_SENT = f(WIRE).extend("byte").extend(SENT);
    fURI WIRE_BYTE_RECV = f(WIRE).extend("byte").extend(RECV);
    fURI WIRE_MONAD_SENT = f(WIRE).extend(MONAD).extend(SENT);
    fURI WIRE_MONAD_RECV = f(WIRE).extend(MONAD).extend(RECV);
    fURI PEER_GAUGE = f(PEER);

    default Rec roster() {
        return Machine.read(ROOT_ROSTER).orElse(rec());
    }

    /**
     * The discovery sources this machine declares: {@code <mechanism> => <handler vid>}. A source is how knowledge
     * arrives without anyone connecting anything — and nothing here starts them; {@link Machine.Helper#bootstrap(Machine)} does,
     * for the root, once.
     */
    /**
     * This level's members: {@code <key> => peer::T}, where the KEY is the connect's own address as a valid local path,
     * one per API ({@link fURI#pathEncoding()}: {@code ws://localhost:8555/mtron} is {@code ws/localhost/8555/mtron}). So a
     * member is addressable at {@code ~::net/peer/<key>} — read field by field, deleted to hang it up — and the
     * service it reaches is the {@code origin} it carries, never its key.
     */
    Rec peers();

    /**
     * The directed topology seen by the owning frame. It includes the frame's outgoing row and the
     * rows its live named peers report on the same machine stack.
     */
    default Rec topology() {
        return NetworkTopology.topology(this);
    }

    /**
     * The member at a peer KEY, or noobj.
     */
    default Obj peer(final fURI key) {
        return this.peers()
                .elements()
                .filter(kv -> kv.first().isUri() && kv.first().uriValue().equals(key))
                .map(Rel::second)
                .filter(Obj::isRec)
                .findFirst()
                .orElse(noobj());
    }

    /**
     * This level's PRESENCE: {@code <key> => listener}, one per socket this machine serves through — one it opened, or
     * one inherited from above that it keeps its own route row on — keyed like a peer ({@link fURI#pathEncoding()}:
     * {@code ws://0.0.0.0:8555} is {@code ws/localhost/8555}, a wildcard bind being a loopback alias) and so
     * addressable at {@code ~::net/listener/<key>}. The listener IS the member — one object, shared by every level that
     * serves through the socket. The branches are this level's alone; a machine reaches the sockets above it through
     * {@link Helper#listenerFor}.
     */
    Rec listeners();

    /**
     * The listener at a KEY, or noobj.
     */
    default Obj listener(final fURI key) {
        return this.listeners()
                .elements()
                .filter(kv -> kv.first().isUri() && kv.first().uriValue().equals(key))
                .map(Rel::second)
                .filter(Obj::isRec)
                .findFirst()
                .orElse(noobj());
    }

    /**
     * The inverse of {@link Helper#listen(Network, Listener, Rec)}: this level stops serving through the socket at
     * {@code origin}. Its row leaves the listener's route table, and a socket this level OPENED is released with it.
     * Answers the listener, or noobj when this level served nothing there.
     */
    default Obj unlisten(final fURI origin) {
        // PRESENCE IS RETRACTED BY ITS KEY, and that is the address drop names: one retraction verb for both maps
        return this.drop(origin.pathEncoding());
    }

    /**
     * THE MACHINES the roster knows, as a scheme-keyed connect reaches them: {@code <host> => uri{+}}, every {@code mtron}
     * address whose TRANSPORT IS ITS OWN SCHEME ({@code ws} at {@code ws://…}, {@code http} at {@code http://…}), the
     * addresses whose client the scheme names. mtron carried by {@code mcp} rides {@code ws://} and {@code http://}
     * too, and a scheme's client cannot speak it, so it is read at its own address
     * ({@code ::net/roster/machine/<host>/mtron/mcp}) and not here. KNOWLEDGE, NEVER REACH: a row is not a way to
     * talk to the machine — reaching it is connecting it and the client that connect constructs brings the instructions it
     * is talked to with ({@code inst}).
     * <p>
     * EACH LIST'S NET: a filer adds its row and takes it back as the ring does ({@code Rec.plus}, {@code Rec.minus}),
     * so a list holds every signed term written to it; an address is listed once while its count is positive. A row
     * in another structure (the flat {@code <host> => uri{+}} of old) names no protocol, and is skipped, never thrown on.
     * <p>
     * The roster is a CONTAINER, not the listing: it carries {@code discover} beside {@code machine}, so a
     * consumer that wants machines has to say so. Reading {@code roster()} as the listing traversals
     * {@code {discover, machine}} and probes a discovery handler as though it were a peer.
     * <p>
     * A NAME IS NO SECOND ENDPOINT: discovery lists an endpoint at each address it resolved and again at the name its
     * machine announces ({@code ::net/host}), one service under two written forms, so the view keeps the address, which
     * any box can connect, and counts the endpoint once. The name is what {@link #peerOf} reads the listing for.
     */
    default Rec machines() {
        final Map<Obj, Obj> view = new LinkedHashMap<>();
        Helper.listed(this).forEach((machine, addresses) -> view.put(machine, objs(addresses.stream()
                                                                                           .filter(address -> !Helper.isHostName(address.host())
                                                                                                   || addresses.stream().noneMatch(twin -> !Helper.isHostName(twin.host())
                                                                                                   && twin.equals(address.host(twin.host()))))
                                                                                           .map(address -> (Obj) uri(address))
                                                                                           .toArray(Obj[]::new))));
        return rec(view);
    }

    /**
     * THE NAMES THIS LEVEL DECLARES: {@code <label> => <full origin>} — {@code ginger => ws://ginger.local:8555}.
     * <p>
     * THIS LEVEL'S OWN ROWS, not the effective view: a name is denotation, and denotation ACCUMULATES down the frame
     * stack — a child's row shadows its ancestors', and a machine with none of its own inherits the meaning (see
     * {@link Component.Prefix.Helper#effectivePrefix(Component.Prefix, fURI)}, the resolution rule). Registration is what this accessor exists for; ask
     * {@link Component.Prefix.Helper#effectivePrefixes(Component.Prefix)} what a name means here -- which is what {@code *~::net/prefix} shows.
     * <p>
     * The fourth question this component answers, beside the three it already did: {@code roster} is what the system
     * KNOWS, {@code peer} is what this machine has DIALED, {@code listener} is what it ANSWERS ON, and {@code prefix}
     * is what you CALL it.
     */
    @Override
    Rec prefixes();

    /**
     * THE LEVEL ABOVE this network: the enclosing machine's network (or null at the root). Reach is not inherited, but
     * a NAME is — that traversal is {@link Component.Prefix.Helper}.
     */
    @Override
    default Component.Prefix previousLevel() {
        final Machine enclosing = this.machine().parent();
        return null == enclosing ? null : enclosing.network();
    }

    /**
     * THE SAME SEAT on another machine.
     */
    @Override
    default Component.Prefix on(final Machine machine) {
        return machine.network();
    }

    /**
     * RESOLVE AN AUTHORITY NAME: {@code //ginger/a} → {@code ws://ginger.local:8555/a}.
     * <p>
     * The trigger is precise rather than a guess: an address carrying a HOST BUT NO PORT names no service, and a bound
     * name is exactly what supplies the missing one. An explicit port is taken literally, so {@code //ginger:8555/a}
     * always means that host and port — <b>explicit always beats named</b>.
     * <p>
     * An UNBOUND name is answered as written and fails closed downstream. It must never fall back to a discovered peer
     * that happens to answer, which is the component's standing rule: membership is declared, never emergent.
     * <p>
     * {@code //local} IS THE CURRENT AUTHORITY, bound by no table: it aligns to here, as {@code ~} is read, so
     * {@code //local} is {@code ~}, {@code //local/x} is {@code ~/x}, {@code //local::b::} is this host's
     * {@code ::b::}, and {@code //local:::x} its root's variable {@code :::x}.
     */
    @Override
    default fURI alignPrefix(final fURI vid) {
        // EXACTLY THE HOSTED SLOT: a host with no scheme and no port -- a NAME for a service rather than a service. A
        // real scheme means the author already named the protocol (`loop://self` is the identity client, not a name for
        // it), and an explicit port means the address names a service already; neither may be rewritten by a binding.
        if (!vid.isHosted() || vid.hasTemplates()) return vid;
        // //LOCAL IS THE CURRENT AUTHORITY (Marko, 2026-12-10: "//local as the sentinal meaning, the current authority",
        // "treat it like ~", "//local is the host name"): no table holds it, and none may (plainLabel). Bare, it is the
        // machine the caller stands in ("bare local is the current host and the current machine. push(::a::) puts as at
        // ::a:: ... then //local is ::a::"), so it aligns to here, which is located where it is used, as ~ is: //local
        // is ~, //local/x is ~/x, and a machine part is this host's own, //local::b:: being ::b::. A hop to the current
        // authority is no hop, so a route that leaves from //local is its next hops, //local//1/x being //1/x; a route
        // that leaves from one of this host's machines has no written form, as no host names it, and is refused.
        // //LOCAL'S DATA IS THIS MACHINE'S PART (Marko, 2026-12-20: "if it is a data node, then *//local/data/g/+ should
        // work"): an address a route places aligns placed (?hop=0, Space.Helper.placed), as one shipped to its place
        // does, so this store serves it rather than the route, a read its own part and a write arrival here. The route
        // is asked of the address as its place writes it (localize), as ~ is located only where it is used, and the
        // mark rides the ~. A ?hop the address states is kept as stated
        if (Helper.fromLocal(vid)) {
            final List<fURI> hops = vid.splitByAuthority();
            // a machine part is this host's own, and so is a relative uri: //local:::x is :::x, the root's variable. The
            // span is dropped, as the origin a name aligns to has none
            if (1 == hops.size() && vid.hasMachine()) return vid.localize().s(cInt.ONE());
            if (1 == hops.size()) {
                final fURI here = Component.Prefix.Helper.substitute(f("~"), vid, vid.pathString());
                final String hop = Space.Helper.placed(vid.localize()).q(HOP);
                return null == hop ? here : here.q(HOP, hop);
            }
            if (hops.getFirst().hasMachine())
                throw MTronException.of("a route leaves //local from here, never from one of its machines: %s", vid);
            return this.alignPrefix(hops.subList(1, hops.size()).stream().reduce(fURI::mult).orElseThrow());
        }
        // A SUM ALIGNS TERM BY TERM (Marko, 2026-11-26): //{ginger,chibi}/a is //ginger/a + //chibi/a (fURI.branches),
        // so it aligns to the sum of what each name denotes, which a read and a write take term by term, an unbound
        // name answered as written inside it as it is alone. //+/a is that sum over every name this level sees
        if (vid.hasBranches() || fURI.isOnePattern(vid.host()))
            return fURI.Helper.sum((vid.hasBranches()
                    ? vid.branches()
                    : Component.Prefix.Helper.effectivePrefixes(this)
                    .keys()
                    .filter(Obj::isUri)
                    .map(name -> vid.host(name.uriValue().toString())))
                                           .map(term -> {
                                               if (term.equals(vid))
                                                   throw MTronException.of("cannot expand network prefix %s", vid);
                                               return this.alignPrefix(term);
                                           }));
        // THE SHADOWING LOOKUP, not this level's table: the meaning of a name is the nearest declaration above the
        // machine the caller stands in, so a frame that declares nothing still resolves the root's vocabulary.
        final Obj origin = this.prefixTarget(vid.host());
        if (!origin.isUri()) return vid;
        final fURI full = origin.uriValue();
        if (LOCAL_AUTHORITY.equals(full)) return this.alignPrefix(vid.host(LOCAL));
        // THE VALUE MUST BE A FULL ORIGIN, or the wire dispatch will never claim what this expands to. A half-binding
        // is ignored rather than half-applied, so the written form keeps its fail-closed meaning. A PORT IS NOT REQUIRED:
        // the wire's own gate is the HOST (Network.read), and `loop:` has none besides.
        if (!full.hasScheme() || !full.hasHost()) return vid;
        // THE WHOLE TAIL RIDES, and so do the qualifiers: an aligned written form means what the written-out twin
        // means, coefficient, poly and query included. THE ORIGIN ALONE IS SPLICED: the row keeps the route its connect
        // was declared with (/mtron), and kept in front of every tail it read //ginger/a at /mtron/a. The MACHINE PART
        // rides with the tail: //ginger::a:: names the machine ::a:: there, as ws://ginger.local:8555::a:: does, and a
        // relative uri stays one, //ginger:::x the variable x there. The span is the origin's, none
        return vid.origin(full.origin()).s(cInt.ONE());
    }

    /** Follow bare authority names in this frame's effective table, preserving the final endpoint for connecting. */
    private Obj prefixTarget(final String name) {
        Obj target = Component.Prefix.Helper.effectivePrefix(this, f(name));
        if (!target.isUri() || !Helper.alias(target.uriValue())) return target;
        final Set<String> seen = new LinkedHashSet<>();
        seen.add(name);
        while (target.isUri() && Helper.alias(target.uriValue())) {
            final String next = target.uriValue().host();
            if (!seen.add(next))
                throw MTronException.of("cyclic network prefix: %s -> %s", String.join(" -> ", seen), next);
            target = Component.Prefix.Helper.effectivePrefix(this, f(next));
            if (!target.isUri())
                throw MTronException.of("network prefix //%s refers to unbound //%s", name, next);
        }
        return target;
    }

    /**
     * BIND A NAME to an address — the declaration side of {@link #alignPrefix(fURI)}, and the reason a peer can be
     * written {@code //ginger} instead of {@code ws://ginger.local:8555/mtron}.
     * <p>
     * <b>THE DIAL IS NOT THE DECLARATION.</b> A connection is REACH — per frame, retractable, one member per API —
     * while a name is DENOTATION: a row that accumulates by shadowing, so a {@code pop} gives a shadowed meaning back.
     * This binds the name and nothing else; connect with a client, as always. The address is kept WHOLE, its route
     * included, because a connect by name reaches the endpoint the row states, while a read aligns the name to the row's
     * origin alone:
     * <pre>
     *   network().registerPrefix(&lt;ginger&gt;, &lt;ws://ginger.local:8555/mtron&gt;);   [-- the name --]
     *   ws_client::[pattern= &gt;&lt;ws://ginger.local:8555/mtron&gt;];                [-- the reach --]
     * </pre>
     * The row is received in THIS level's table, so a declaration made in a frame is that frame's to shadow, and one made at
     * the root is inherited by every frame below it.
     */
    default Obj registerPrefix(final fURI name, final fURI origin) {
        if ((!origin.hasScheme() || !origin.hasHost()) && !LOCAL_AUTHORITY.equals(origin) && !Helper.alias(origin))
            throw MTronException.of(
                    "a network prefix names a bare authority or a full origin (scheme://host[:port]): %s => %s", name, origin);
        // EITHER WRITTEN FORM, ONE ROW: the accessor takes the name a caller calls a peer by (`//ginger`) or the label the
        // table is stored under (`ginger`), and binds exactly one row -- under the LABEL, which is the key resolution
        // asks for. A written form that is not a name at all is refused here rather than filed somewhere no read reaches.
        final fURI label = Helper.label(name)
                .orElseThrow(() ->
                                     MTronException.of(
                                             "a network prefix is a single, dot-free label (//name or name) other than local, the current authority: %s",
                                             name));
        // ONE WRITER AT A TIME, exactly as index and drop: the table is READ, extended and written BACK WHOLE,
        // so two declarations racing would each read the table before the other's write and the later write would drop
        // the earlier row. Measured before the lock: sixteen concurrent registrations left ONE row behind.
        synchronized (this) {
            // THE FIELD IS REWRITTEN WHOLE, never addressed entry by entry -- the roster's own rule, and for the same
            // reason: a nested write leaves the component rec in a structure its type has to re-admit on every write. It
            // goes in through the ACCESS POINT, in the written form the access point validates, so the strip happens in exactly one place
            // (and a legacy row the table still holds is repaired by the same pass).
            final Map<Obj, Obj> rows = new LinkedHashMap<>(this.prefixes().jvm());
            // THE ROW KEEPS WHAT WAS DECLARED, its route included (ws://ginger.local:8555/mtron): a connect by name needs
            // the route, and an address aligns to the row's origin alone (alignPrefix) (Marko, 2026-11-27)
            rows.put(uri(label), uri(origin));
            // WRITTEN THROUGH THIS NETWORK's OWN ACCESS POINT, at the field's RELATIVE address, not the machine gatekeeper:
            // Machine.write routes by where the CALLING THREAD stands, so a caller holding a frame's network from
            // outside that frame would file the name somewhere else (measured: an empty child table and a parent's
            // meaning quietly answering). A relative address names no machine at all.
            return this.write(f(PREFIX), Helper.markedTable(rec(rows)));
        }
    }

    /**
     * UNBIND a name: the universal close, at the same address a peer is hung up at and by the same act — a deleted
     * binding denotes nothing rather than denoting somewhere else. Only THIS level's row is removed, which is what
     * makes an unshadowing declaration give the shadowed meaning back.
     */
    default Obj unregisterPrefix(final fURI name) {
        // the written form a caller gave may be marked or not; the row it removes is the one filed under the label
        final Optional<fURI> label = Helper.label(name);
        // the same read-merge-write as registerPrefix, under the same lock (see its note)
        synchronized (this) {
            final Map<Obj, Obj> rows = new LinkedHashMap<>(this.prefixes().jvm());
            // matched by LABEL, never by Obj identity: a uri that has round-tripped through a rec does not equal a
            // freshly minted one even when the two name the same address
            rows.keySet()
                    .removeIf(key -> key.isUri()
                            && label.isPresent()
                            && Helper.label(key.uriValue())
                            .filter(label.get()::equals)
                            .isPresent());
            // ... and deletion through the same access point, for the same reason (see registerPrefix)
            return this.write(f(PREFIX), rows.isEmpty() ? noobj() : Helper.markedTable(rec(rows)));
        }
    }

    /**
     * INDEX — {@link studio.phaseshift.metatron.isa.Addressable#index}, the network's arm, dispatching on the
     * HANDLE: a {@link Listener} is mounted as this level's presence on a socket
     * ({@link Helper#mountListener} — the listener holds the socket and every sharing level's route table);
     * anything else is a
     * CONNECTED writes itself here, at its KEY ({@link fURI#pathEncoding()}), and the peer::T is minted FROM the client. NO
     * TWO EQUIVALENT CONNECTIONS: a fresh construction at a key the level already holds closes the member there and
     * takes its place, while indexing the SAME client again (a constructor's background index, then connect() over
     * that client) is idempotent. The claim is read from the client itself — {@code pattern} (retracted) first,
     * {@code host} second — so {@code index(client)} needs nothing but the client.
     */
    @Override
    default Obj index(final Obj handle) {
        // THE HANDLE SAYS WHICH INDEX IT ENTERS. A listener is a SOCKET this level serves through — it holds the
        // origin, its own state and every sharing level's route table — so indexing it MOUNTS it. Anything else is a
        // protocol CLIENT, whose claim mints a {@code peer::T}. One Addressable verb, two indexes.
        if (handle instanceof Listener server) return Helper.mountListener(this, server);
        final Obj client = handle;
        // THE CLAIM IS THE CLIENT'S OWN: pattern (retracted) first, host second — the same precedence mcpClient connects
        // by — so indexing needs nothing but the client and there is no second, address-carrying form of this method.
        final fURI claim = Helper.claimOf(client);
        if (null == claim) return noobj();
        final fURI key = claim.pathEncoding();
        final boolean inst = client.isRec() && client.asRec().at(uri(INST)).isRec();
        WIRE_LOG.debug("index %s key=%s inst=%s", claim, key, inst ? "set" : "none");
        final Obj peer = Helper.mintPeer(this, key, client, Helper.serviceOf(claim), claim, true);
        // A LINK IS SUPERVISED FROM THE MOMENT IT IS INDEXED: what the index granted, the index keeps true -- a
        // failed connection is reconnected, an owner's hang-up is retracted. Idempotent per level.
        if (client instanceof Link) NetworkSupervisor.watch(this);
        if (client.isRec() && client.asRec().has(PREFIX) && client.asRec().has(HOST))
            Machine.current().network().registerPrefix(client.asRec().at(PREFIX).uriValue(), client.asRec().at(HOST).uriValue());
        return peer;
    }

    /**
     * The first member this level holds for a SERVICE — matched by the origin it carries, so any of its APIs, and
     * after every origin by a name the roster lists its machine under — or noobj. {@link #peer} is the exact lookup,
     * by key.
     * <p>
     * THE SERVICE IS ALIGNED FIRST: a caller may name a peer by its bound alias ({@code //ginger}) as naturally as by
     * its origin, and every membership question — this one, {@link #overrideOf}, {@link #submit}, {@link Helper#reach}
     * — asks here, so the aliases are resolved once, at the boundary, and no consumer has to remember.
     */
    default Obj peerOf(final fURI service) {
        final Machine machine = this.machine();
        final fURI name = null == machine ? service : Component.Prefix.Helper.align(machine, service);
        final List<Obj> members = this.peers().values().toList();
        return members.stream()
                .filter(peer -> Helper.sameService(Helper.originOf(peer), name))
                .findFirst()
                // A MACHINE ANSWERS TO EVERY NAME ITS ROSTER ROW LISTS IT UNDER (namesOf): a vid comes home named by
                // the peer's ::net/host, while the peer was connected at an address or its mDNS name, and the row that
                // lists the two is what says they are one machine, so the member connected at either, at the scheme and
                // port the name states, is the service. Asked only when no origin matched
                .or(() -> {
                    if (members.isEmpty()) return Optional.empty();
                    final Set<String> names = Helper.namesOf(this, name);
                    return members.stream()
                            .filter(peer -> {
                                final fURI origin = Helper.originOf(peer);
                                return null != origin
                                        && names.contains(origin.host())
                                        && origin.port() == name.port()
                                        && Objects.equals(origin.scheme(), name.scheme());
                            })
                            .findFirst();
                })
                // A WILDCARD ORIGIN COVERS WHAT IT MATCHES, after every exact one: http_client::[host=><http://#>] is
                // the web's gateway, and a client built for one site answers for that site before it
                .or(() -> members.stream()
                        .filter(peer -> Helper.covers(Helper.originOf(peer), name))
                        .max(Comparator.comparingInt(peer -> Helper.specificity(Helper.originOf(peer)))))
                .orElse(noobj());
    }

    /**
     * THE DISPATCH PRIMITIVE — the peer's OVERRIDE for an instruction, by the origin that owns it. A peer
     * overrides instructions with its own wire bodies (its mini-instset, {@code inst => { tid => override }}); this
     * answers "does the peer at {@code origin} implement {@code instTID}, and with what body". An override IS the
     * instruction it replaces with another f(): the same signature, within the type system's acceptance
     * ({@link Helper#accepts}), so a call reaches it by swapping f() and nothing else ({@link Helper#dispatch}). The
     * value is that inst, or noobj when the peer does not override the instruction — and an inst of a signature the
     * instruction's own does not accept is not an override of it (the caller then derives it, or falls through to the
     * local definition).
     */
    default Inst overrideOf(final fURI origin, final fURI instTID) {
        final Obj peer = this.peerOf(origin);
        if (!peer.isRec()) return noobj();
        // the capability lives on the CLIENT — the connection — not on the peer: the client's `inst` is the set of
        // instructions you use when talking to that connection.
        return Helper.overrideIn(peer.asRec().at(uri(CLIENT)), instTID);
    }

    /**
     * ACCEPT — the CO-MOUNT: the listener's half of {@link Helper#connect(Network, fURI)}. An INBOUND connection mints a
     * peer exactly as an outbound connect does (server : peer :: constructor : instance), keyed by the
     * remote's socket origin, with the server session as its client: the session's {@code inst} is what the
     * peer is talked to with, over the session's reply channel. The inbound peer is ACCOUNTED FOR BY ITS SURFACE and
     * nothing else — no {@code name}, no {@code host} field, because an ephemeral client port is not a place to connect
     * back to: reach lives exactly as long as the socket, and the listener retracts it with {@link #drop(fURI)} when
     * the socket closes.
     */
    default Obj accept(final fURI remote, final Obj session) {
        // SELF-LOOP: a loopback connector is THIS machine. The outbound half of the connect -- the ws_client
        // constructor's index -- already records the peer (keyed by OUR origin, with a connect-back host and the
        // connector's own client). Minting a second peer keyed by the connector's ephemeral source port would leave one
        // socket as two peers: the twin is anonymous, undialable, and a fan-out target that no one answers. Decline
        // the co-mount; the connector records the peer.
        if (remote.isLoopbackHost()) return noobj();
        // THE SAME MINT AS A DIAL, with two differences the inbound side owns: the peer keeps NO host (an ephemeral
        // client port is not a place to connect back to), and an already-held key wins rather than being displaced --
        // the listener's accept thread does not take over a member the level already holds.
        return Helper.mintPeer(this, remote.pathEncoding(), session, Helper.serviceOf(remote), null, false);
    }

    /**
     * {@link studio.phaseshift.metatron.isa.Addressable#drop} — retract members by what the ADDRESS names. A peer KEY
     * ({@code ws/localhost/8555/mtron}) names that member; a wire uri with a route
     * ({@code ws://localhost:8555/mtron}) names that API; a bare origin ({@code ws://localhost:8555}) names every
     * API of the service; a socket's KEY ({@code ws/localhost/8555}) names that listener and stops serving on it.
     * Answers what was dropped — the members, peers and listeners alike — or noobj when the address held nothing
     * here. Nothing left removes the {@code peer}/{@code listener} field entirely: an EMPTY rec is not the same value
     * as an absent one (the component predicate's map idiom rejects the empty rec's noobj entry — measured).
     * <p>
     * It is the inverse of {@link Helper#connect(Network, fURI)} as well: a fresh connection drops first, exactly as a fresh
     * instruction set is an unbind.
     */
    @Override
    default Obj drop(final fURI address) {
        final java.util.function.Predicate<Rel> named = Helper.naming(address);
        // PRESENCE IS ADDRESSED BY KEY. A wire address WITH a route names REACH (one peer API); a socket is named
        // by its key ({@code ws/localhost/8555}), which is exactly what {@code unlisten} and a listener's own close
        // pass. A bare origin is REACH too: it hangs up the service's connects and leaves the socket serving.
        final java.util.function.Predicate<Rel> namedListener = kv -> !address.hasHost() && named.test(kv);
        // EACH MEMBER LEAVES THROUGH THE LEVEL'S OWN ACCESS POINT, at its key's path, so a member's deletion is one act however
        // it is asked for: the entry leaves first and what it held is released after (Helper.release) -- clear, then
        // close, since closing a link is its owner's hang-up and a hang-up retracts, which would come back here.
        final List<Rel> members = Stream.concat(
                        this.peers()
                                .elements()
                                .filter(kv -> kv.first().isUri() && named.test(kv))
                                .map(kv -> rel(uri(f(PEER).extend(kv.first().uriValue())), kv.second())),
                        this.listeners()
                                .elements()
                                .filter(kv -> kv.first().isUri() && namedListener.test(kv))
                                .map(kv -> rel(uri(f(LISTENER).extend(kv.first().uriValue())), kv.second())))
                .toList();
        members.forEach(member -> this.write(member.first().uriValue(), noobj()));
        return members.isEmpty()
                ? noobj()
                : objs(members.stream().map(Rel::second).toArray(Obj[]::new));
    }

    /**
     * the {@code status} method, as an <b>auto</b> inst that closes over <em>this</em> network.
     * <p>
     * A static method reference would report on whatever network happened to be global; closing over the receiver
     * means the view reports on the component it was minted from.
     * <p>
     * An {@code auto} inst, so the field behaves as a method rather than as data: dereferencing it evaluates it
     * ({@code *x/status} yields the report). The <em>fluent</em> written form does not work for a stored instance —
     * {@code *x.status()} goes through the resolver, which looks for an {@code inst-f} on the stored inst and
     * reports {@code unable to locate inst-f}. That is not a tid choice: it fails identically with a plain inst
     * (measured). Invoke it from Java, or read it by path.
     * <p>
     * rng is {@code ALL_STAR}, not {@code peer::T}: the report is a <em>multiplicity</em> of peers, one per
     * declared peer, and a single-peer rec rng fails the range check as soon as a second peer is declared.
     */
    default Inst status() {
        return auto_(instLambda(this::status)).tryToInst().asInst();
    }

    /**
     * Ask each declared peer whether it is answering, and hand back one {@code peer::T} per peer carrying its own
     * status. A peer that is declared but silent reports {@code down} rather than disappearing — the roster is
     * what was configured, and a report that hid the failures would be worse than no report.
     * <p>
     * Reads its own {@code peer} field first and falls back to the roster path, so the method works both when it
     * is invoked on the stored singleton and when it is applied as a bare inst. A connected peer answers through its
     * client's own {@code status}; a roster row is an address, known and never tried (see {@link Helper#probe}).
     */
    default Obj status(final Obj lhs) {
        // the members of the level it was asked of, when it holds any; else the roster
        final Rec members = lhs instanceof Network level ? level.peers() : rec();
        final Obj roster = !members.isEmpty() ? members : this.machines();
        if (!roster.isRec()) return noobj(); // nothing declared: an empty cluster, not an error
        return objs(roster.asRec().jvm().entrySet().stream()
                            .filter(e -> e.getKey().isUri() && !e.getValue().isNoObj()) // a hollow key is not a machine
                            // a member reports the origin it reaches; its key is only where it sits in this map
                            .map(e -> Helper.probe(
                                    null == Helper.originOf(e.getValue()) ? e.getKey() : uri(Helper.originOf(e.getValue())),
                                    e.getValue())));
    }

    /**
     * SUBMIT — the eval verb: evaluate {@code code} on the peer that owns {@code origin}, and answer its result.
     * This is the general "ship mtron, get the result" that the distribution rewrite and any parallel fan-out use: a
     * peer that declares an {@code eval} override answers {@code eval(code)} with its own f() — the code BLOCKED, so it
     * rides raw as the payload ({@link Helper#evaluate}); one that declares none evaluates nothing: noobj.
     */
    default Obj submit(final fURI origin, final Obj code) {
        final Obj eval = this.overrideOf(origin, EVAL_INST_TID);
        return eval.isObjInst() ? Helper.evaluate(eval.asInst(), origin, code) : noobj();
    }

    /**
     * Authority dispatch — resolve a read against a <em>connected peer</em> rather than the local memory. An
     * address without an origin, or whose origin no connected peer serves, answers {@code noobj} so the
     * caller falls through to {@code memory()}. A connected peer answers through the instructions its client
     * declares: its {@code from}, else its {@code eval} of the destination-relative read ({@code localize()}).
     * <p>
     * A READ NEVER DIALS. Connection is construction and disconnection is destruction — {@code http_client::[…]},
     * {@code ws_client::[…]} or make a peer, and addressing an origin makes none: membership is
     * declared, never emergent. The web's gateway is such a client too: {@code http_client::[host=><http://#>]}, a
     * wildcard origin {@link #peerOf} matches after every exact one. An http(s) address no client covers falls
     * through to memory, which holds no web.
     */
    @Override
    default Obj read(final fURI vid) {
        // THE GATE IS THE HOST, NOT THE PORT. hasAuthority() demands host AND port, but an address is
        // elsewhere-structured the moment it names a host -- ws://host/path on the default port and
        // loop://self are both another machine's to answer, and the port-blind form sent them silently
        // to local memory instead of the peer (measured: the loop peer's reads fell through). An
        // undeclared host still answers noobj below, so index-mounted web spaces keep catching their
        // own patterns on the fall-through exactly as before.
        if (!vid.hasHost()) return noobj();
        final fURI origin = vid.path(List.of());
        // A PLACE-QUALIFIED ACCESS IS THAT PLACE'S PART (Space.Helper.placed): shipped already placed, ?hop=0
        final fURI address = Space.Helper.placed(vid);
        // DISPATCH LADDER: the peer's native `from` override first (a read-only client), then `eval` (the lowering —
        // the read message IS code). Each rung is the instruction's own call with the peer's f(): from(<vid>) — the
        // address exactly as read — on its from, eval(from(<localized>)) on its eval. A client that declares neither
        // is not read through: noobj, and the read stays local.
        final Obj from = this.overrideOf(origin, FROM_INST_TID);
        if (from.isObjInst())
            return Helper.dispatch(from.asInst(), instB(FROM_INST_TID, lst(address.toUri())), noobj());
        final Obj eval = this.overrideOf(origin, EVAL_INST_TID);
        if (!eval.isObjInst()) return noobj(); // no connected peer serves this origin: not a peer this frame may reach
        final Obj message = from_(address.localize().toUri()).tryToInst();
        final Obj answer = Helper.evaluate(eval.asInst(), origin, message);
        WIRE_LOG.debug("read %s message=%s answer=%s", vid, message, answer);
        return answer;
    }

    /**
     * Authority dispatch — write {@code obj} through a connected peer's client: its {@code to}, else its {@code eval} of
     * the destination-relative write. Same local fall-through as {@link #read(fURI)}, and a write never connects either.
     */
    @Override
    default Obj write(final fURI vid, final Obj obj) {
        // host-gated, exactly as read -- see the note there; a fail is not shippable data, so it stays local
        if (!vid.hasHost() || obj.isFail()) return noobj();
        final fURI origin = vid.origin();
        // A PLACE-QUALIFIED ACCESS IS THAT PLACE'S PART, written as read is
        final fURI address = Space.Helper.placed(vid);
        // a bag is written whole, by the barrier call (Helper.to), on either rung
        final Obj target = this.overrideOf(origin, TO_INST_TID);
        if (target.isObjInst())
            return Helper.dispatch(target.asInst(), instB(Helper.to(obj), lst(address.toUri())), obj);
        final Obj eval = this.overrideOf(origin, EVAL_INST_TID);
        if (!eval.isObjInst()) return noobj();
        final Obj message;
        try {
            message = Helper.written(obj, address.localize());
        } catch (final Exception e) {
            // not mtron-parseable source: there is nothing to ship, so it is not a peer's to answer
            return noobj();
        }
        return Helper.evaluate(eval.asInst(), origin, message);
    }

    /**
     * Close this level: its reach ends with it. Supervision stops FIRST -- hanging up the members below is a
     * retraction, not a failure to repair -- and then every member is disconnected, which is what actually hangs up
     * a client: a peer::T is a rec, and closing the rec would close nothing it holds.
     */
    @Override
    default void close() {
        NetworkSupervisor.release(this);
        // REACH AND PRESENCE END WITH THE LEVEL, every member retracted by its key: a client hung up, and a socket's
        // routes withdrawn with the socket itself released when this level opened it -- a child's pop never closes the
        // port its parent serves on
        Stream.concat(this.peers().keys(), this.listeners().keys())
                .filter(Obj::isUri)
                .map(Obj::uriValue)
                .toList()
                .forEach(this::drop);
    }

    /**
     * A LINK — what a protocol client that HOLDS a live connection tells the network about it. The network never
     * learns a protocol: it asks these three questions of any member whose client answers them, and supervises
     * by the answers ({@link studio.phaseshift.metatron.isa.m.mach.type.network.NetworkSupervisor}).
     * <ul>
     *     <li>{@link #connected()} — is the connection up right now? Local and cheap: no round trip.</li>
     *     <li>{@link #hungUp()} — did the client's OWNER close it? That is the one explicit shutdown, and it is
     *     final: a hung-up member is dropped from the peer map and never reconnected. Everything else that ends a
     *     connection — the far side restarting, shutting down, crashing, refusing — is a failure.</li>
     *     <li>{@link #reconnectLink()} — re-establish the connection IN PLACE, bounded, answering whether it came back.</li>
     * </ul>
     * IN PLACE, NOT REBUILT. The client is the connection's identity: a handle stored at an address must stay the
     * live connection, so that deleting it there hangs up what is actually connected. A failure is repaired inside
     * the object rather than by constructing a new one beside it — which would leave the stored handle dead and the
     * deletion closing nothing.
     * <p>
     * A member whose client is not a link — a loop client, a connectionless client (http), a listener's co-mount — is
     * not supervised: it has no connection of its own to lose, or (the co-mount) its connector owns it. Its liveness is
     * its client's own {@code status} ({@link Helper#status}).
     */
    interface Link {

        /**
         * @return true when the connection is up right now
         */
        boolean connected();

        /**
         * @return true once the client's owner closed it — the explicit shutdown, never reconnected
         */
        boolean hungUp();

        /**
         * Re-establish the connection in place, within the link's own connect timeout. A hung-up link declines.
         *
         * @return true when the connection is up afterwards
         */
        boolean reconnectLink();
    }

    /**
     * A PEER'S BODY, BOUND INTO A CALL — the f() of a from/to resolved against a connected peer
     * ({@link Helper#atPeer}). It runs the peer's override inside the network's q-proc layer, because that layer is
     * the one place a vid is handed to a source ({@link Machine#read}, {@link Machine#write}): a local
     * {@code ws://peer/x/#?subq} subscription must still see a write that compiled straight to the peer's {@code to}.
     * Named rather than a lambda so the compiled code says what it bound — explain reports this class, and the
     * string is the origin whose body runs.
     */
    class Helper {
        /**
         * Count the input carried by a program's leading start, before a reducer can replace it with its answer.
         * An ordinary value carries its point multiplicity. An empty input carries zero. A reference, an open
         * coefficient or a signed correction travels as one item. Never project a poly or drain a lazy stream.
         */
        public static long wireMonads(final Obj frame) {
            // A request without a vid travels as reply(program, tag). Only that envelope is transparent.
            final Inst envelope = head(frame);
            final Obj program = null != envelope && REPLY_INST_TID.equals(envelope.tid().basePath())
                    && envelope.args().isLst() && !envelope.args().lstValue().isEmpty()
                    ? envelope.args().lstValue().getFirst() : frame;
            final Inst start = program == frame ? envelope : head(program);
            if (null == start || !START_INST_TID.equals(start.tid().basePath()) || !start.args().isLst())
                return inputSize(program);
            long total = 0L;
            for (final Obj arg : start.args().lstValue()) total += inputSize(arg);
            return total;
        }

        private static Inst head(final Obj value) {
            if (value instanceof Inst inst) return inst;
            if (value instanceof Code code && !code.insts().isEmpty()) return code.insts().getFirst();
            return null;
        }

        private static long inputSize(final Obj value) {
            if (!(value instanceof MObjs bag)) return points(value);
            // The signed sum would cancel corrections. Only visit materialized members, never a lazy iterator.
            long total = 0L;
            for (final Obj member : bag.jvm()) total += points(member);
            return total;
        }

        private static long points(final Obj value) {
            final cInt count = value.tid().p();
            return count.isExact() && null != count.min() && count.min() >= 0 ? count.min() : 1L;
        }

        public static void received(final Analyzer analyzer, final int bytes) {
            Analyzer.Helper.incr(analyzer, WIRE_MESSAGE_RECV, 1L);
            Analyzer.Helper.incr(analyzer, WIRE_BYTE_RECV, bytes);
        }

        public static void received(final Analyzer analyzer, final Obj input) {
            if (null != analyzer)
                analyzer.incr(WIRE_MONAD_RECV, wireMonads(input));
        }

        /**
         * Hosts that all denote "this machine" — a server bound to the first is reachable at the others.
         */
        private Helper() {
            // static only
        }

        /**
         * where a network keeps {@code ::net/host}, the name this host answers to
         */
        private static final fURI HOST_FIELD = f(HOST);

        record AtPeer(Network network, fURI origin, Inst.f body, boolean read, boolean submit)
                implements BiFunction<Obj, Inst, Obj> {
            @Override
            public Obj apply(final Obj lhs, final Inst inst) {
                if (this.submit) return this.body.apply(lhs, inst);
                final fURI vid = inst.arg(0).uriValue();
                // a literal address ships as the run-time access point ships one (Space.Helper.placed), the layer still
                // handed the address as written
                final fURI placed = Space.Helper.placed(vid);
                final Inst call = placed.equals(vid) ? inst : inst.args(lst(placed.toUri()));
                // ... and what a write ships is STRIPPED, as the run-time access point strips it (Machine.write): a vid of ours
                // in
                // the value would be built on the far side as a construction, which writes itself to that vid there
                // ... and what a read answers is DETACHED, as the native from() detaches it: * is the gatekeeper that
                // strips the vid the answer came over the wire with ("For * reads, the vid is stripped and the obj is a
                // clone of its distant remote sibling", Marko 2026-12-10), however the from was bound
                return this.read
                        ? Space.Helper.detach(QProc.Layer.read(this.network, vid, () -> this.body.apply(lhs, call)))
                        : QProc.Layer.write(
                        this.network, vid, lhs, () -> this.body.apply(Space.Helper.strip(lhs), call));
            }

            @Override
            public String toString() {
                return this.origin.toString();
            }
        }

        /**
         * THE DIALECT, IN ONE PLACE: a name is WRITTEN {@code //name} and STORED {@code name}. The marked written form is
         * what a caller calls a peer by and what the access point shows; the label is what the table is filed under — and the
         * key resolution asks for, since {@link Network#alignPrefix(fURI)} looks the address's {@code host} up. A row
         * stored in the other written form is therefore a row no read ever asks for.
         * <p>
         * EITHER WRITTEN FORM IS ANSWERED AS THE LABEL. An empty answer means the written form is not a name at all: a scheme
         * (a transport, already named), a port (a service, already specified), a dotted host (a hostname a binding
         * must not shadow), a path with more than one segment, or a pattern rather than a label.
         */
        public static Optional<fURI> label(final fURI writtenForm) {
            if (null == writtenForm
                    || !writtenForm.poly().isEmpty()
                    || !writtenForm.qMap().isEmpty()) return Optional.empty();
            final String tail = writtenForm.pathString();
            if (writtenForm.hasHost()) // the MARKED written form: //label, with nothing after it
                return writtenForm.isHosted() && tail.isEmpty() && Helper.plainLabel(writtenForm.host())
                        ? Optional.of(f(writtenForm.host()))
                        : Optional.empty();
            // the STORED written form: one plain segment, and no scheme or port (a transport or a service is not a name)
            return !writtenForm.hasScheme() && !writtenForm.hasPort() && Helper.plainLabel(tail)
                    ? Optional.of(f(tail))
                    : Optional.empty();
        }

        private static boolean alias(final fURI target) {
            return target.isHosted() && plainLabel(target.host()) && target.equals(target.origin());
        }

        /**
         * A NAME IS ONE PLAIN LABEL: no dot (a dotted host is a hostname a binding must not shadow), no colon, no
         * pattern and no path — the structures resolution could never ask a table for — and never {@code local}, the current
         * authority, which {@link Network#alignPrefix} resolves before any table.
         */
        private static boolean plainLabel(final String label) {
            return !label.isBlank()
                    && !LOCAL.equals(label)
                    && label.indexOf('.') < 0
                    && label.indexOf(':') < 0
                    && label.indexOf('/') < 0
                    && label.indexOf('{') < 0
                    && label.indexOf('+') < 0
                    && label.indexOf('#') < 0;
        }

        /**
         * A label in the written form a peer is CALLED by — {@code self} becomes {@code //self}, and a marked written form is
         * returned as it stands, so marking is idempotent and a legacy row shows the marker it already carries.
         */
        public static fURI markedName(final fURI label) {
            return label.hasHost() ? label : f("//" + label);
        }

        /**
         * A PLACE'S NAME, AS THE NETWORK CALLS IT (Marko, 2026-11-20: //0, not //localhost:1111): an address read
         * against the network's prefixes, so a peer named zero reads {@code //zero}, and one the network names nothing
         * keeps its authority, {@code //host:port}. The one rule every place a machine reports goes by: the topology's
         * lanes and a profile's places (Marko, 2026-11-22: "align it with //<prefix> or ws://<host>:<port>").
         */
        public static String placeName(final Network network, final fURI address) {
            final fURI named = nameOf(network, address);
            return null != named
                    ? named.toString()
                    : "//" + address.host() + (0 > address.port() ? "" : ":" + address.port());
        }

        /**
         * THE NAME THE NETWORK GIVES A PLACE, the marked key of the first prefix row whose value has the address's host
         * and port ({@code //0}), or null when the network names it nothing ({@link #placeName} then keeps the
         * authority's host and port).
         */
        public static fURI nameOf(final Network network, final fURI address) {
            final List<Rel> prefixes = null == network
                    ? List.of()
                    : Component.Prefix.Helper.effectivePrefixes(network)
                    .<Rel>elements()
                    .toList();
            return prefixes.stream()
                    .filter(row -> row.second().isUri()
                            && address.host().equals(row.second().uriValue().host())
                            && address.port() == row.second().uriValue().port())
                    .map(row -> markedName(row.first().uriValue()))
                    .findFirst()
                    .orElse(null);
        }

        /**
         * THE TABLE AS THE ACCESS POINT SHOWS IT: every row keyed by the marked written form, so what {@code *<::net/prefix>}
         * answers is exactly what may be written back to it — which is what makes a legacy row (a marked key stored
         * beside the component, resolvable by nothing) repairable by writing back what the access point shows.
         */
        public static Rec markedTable(final Rec stored) {
            final Map<Obj, Obj> rows = new LinkedHashMap<>();
            stored.jvm()
                    .forEach((key, value) -> rows.put(
                            key.isUri()
                                    ? uri(Helper.markedName(
                                    Helper.label(key.uriValue()).orElse(key.uriValue())))
                                    : key,
                            value));
            return rec(rows);
        }

        /**
         * THE TABLE AS IT IS STORED, from the written form a caller wrote — {@code //name => origin} becomes
         * {@code name => origin}, once. Empty (a REFUSAL) when a key is not a marked name: a table written that way
         * would be stored under written forms resolution never asks for, which is the silent, unresolvable table this
         * dialect exists to prevent.
         */
        public static Optional<Rec> storedTable(final Obj written) {
            if (!written.isRec()) return Optional.empty();
            final Map<Obj, Obj> rows = new LinkedHashMap<>();
            for (final Map.Entry<Obj, Obj> row : written.asRec().jvm().entrySet()) {
                // THE ACCESS POINT TAKES THE WRITTEN FORM, NOT THE KEY: an unmarked `svc` asks for a relative path, not a name, so
                // it is refused here rather than stripped into one -- the two written forms are one strip apart, never
                // one guess apart.
                final Optional<fURI> label =
                        row.getKey().isUri() && row.getKey().uriValue().hasHost()
                                ? Helper.label(row.getKey().uriValue())
                                : Optional.empty();
                // A ROW IS A NAME AND THE ORIGIN IT DENOTES: a value that is not an address would poison the component
                // rec, which is re-typechecked on every later write, so it is refused with the key rather than stored.
                if (label.isEmpty() || !row.getValue().isUri()) return Optional.empty();
                // ... AS DECLARED, as registerPrefix files it (Marko, 2026-11-27): the route a connect carries
                // (ws://ginger.local:8555/mtron) stays in the row for a connect by name, and alignPrefix splices the
                // origin
                // alone in front of a tail, so //ginger/a never reads /mtron/a. Stored as the origin, a connect by name
                // lost
                // its /mtron and reached no endpoint
                rows.put(uri(label.get()), row.getValue());
            }
            return Optional.of(rec(rows));
        }

        public static Set<fURI> peerAuthorities(final Network network) {
            return network.peers()
                    .values()
                    .map(Helper::originOf)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
        }

        public static Set<fURI> peerAuthorities() {
            return Helper.peerAuthorities(Machine.current().network());
        }

        /**
         * The authorities this machine <b>answers on</b>: the socket of every {@link Listener} in its network and its
         * ancestors'. What discovery announces — deliberately NOT {@link #peerAuthorities()}: that is who we have
         * connected, this is who we are.
         * <p>
         * A LISTENER'S SOCKET, NEVER A BACKEND'S HOST. A space's {@code host} is what it connects OUT to — a tblespace's
         * is its database, and carries the database login ({@code boot/space/tble/mariadb.mtron} puts
         * {@code ?user=…&password=…} on it) — so no space's host is part of who this machine is.
         */
        public static Set<fURI> authorities() {
            return authorities(Machine.current());
        }

        private static Set<fURI> authorities(final Machine owner) {
            final Set<fURI> mine = new LinkedHashSet<>();
            // PRESENCE IS INHERITED: a machine answers on the sockets it opened and on every ancestor's, up to the
            // root -- a port binds once per physical machine, so a child serves through the sockets above it
            for (Machine machine = owner; null != machine; machine = machine.parent())
                machine.network()
                        .listeners()
                        .values()
                        .map(Helper::originOf)
                        .filter(Objects::nonNull)
                        .forEach(mine::add);
            return mine;
        }

        /**
         * INDEXING IS A BACKGROUND BEHAVIOR. Network, Memory and InstSet are INDICES over objs that have
         * their own existence — a client is an obj whether or not any index observed it — so a protocol
         * client's constructor calls this after a successful construction and nothing else: indexing can
         * never fail the construction, and an environment with no machine (early boot, a bare test rig)
         * simply has no index watching. The space analog is a space's constructor indexing into Memory.
         */
        public static void index(final Obj client) {
            try {
                final Machine machine = Machine.current();
                if (null != machine && null != machine.network())
                    machine.network().index(client);
            } catch (final Exception e) {
                // the obj exists either way; the index just didn't observe it
            }
        }

        /**
         * RETRACTION IS A BACKGROUND BEHAVIOR TOO — the dual of {@link #index(Obj)}. A client its OWNER closed calls
         * this from its close, and every level that indexed it drops the member: destruction on deletion, so a
         * client deleted at the address that held it ({@code /usr/peer/x -> noobj}, close-before-clear) leaves no
         * dead peer behind. Like indexing it can never fail the close: the client is closed either way.
         */
        public static void retract(final Obj client) {
            try {
                NetworkSupervisor.retract(client);
            } catch (final Exception e) {
                // the client is closed either way; the index just didn't observe it
            }
        }

        /**
         * Is this member REACHABLE right now? Its client says so: {@link #status} of the client it holds.
         */
        public static boolean online(final Obj peer) {
            return peer.isRec() && Helper.status(peer.asRec().at(uri(CLIENT)));
        }

        /**
         * The owning frame's effective names joined to its live connects by listener origin. The answer
         * contains only prefix and endpoint URIs, so it can travel without the clients that own the connections.
         */
        public static Rec livePrefixes(final Network network) {
            return livePrefixes(network, markedTable(Component.Prefix.Helper.effectivePrefixes(network)));
        }

        private static Rec livePrefixes(final Network network, final Rec names) {
            final List<fURI> connected = network.peers().values()
                    .filter(Helper::online)
                    .map(Helper::originOf)
                    .filter(Objects::nonNull)
                    .toList();
            return rec(names.elements().filter(row -> row.second().isUri()
                    && connected.stream().anyMatch(origin -> sameService(origin, row.second().uriValue()))));
        }

        /**
         * WHETHER A PEER IS ONE OF THE NETWORK'S NAMED LINKS: a row of its effective prefix table names the service the
         * peer reaches, the pair {@link #livePrefixes} draws a topology from, live or not (Marko, 2026-12-25: "what's
         * important in ::net is peer-to-prefix"). A connection no name reaches (a client's request, a tool's session)
         * is no part of the topology.
         */
        public static boolean named(final Network network, final Obj peer) {
            final fURI origin = originOf(peer);
            return null != origin && Component.Prefix.Helper.effectivePrefixes(network).values()
                    .anyMatch(name -> name.isUri() && sameService(origin, name.uriValue()));
        }

        /**
         * A CLIENT'S OR A SERVER'S OWN WORD on whether it is live. Every protocol client and server answers
         * {@code status}: a bool, true while it is live, DERIVED ON READ and never stored — the convention discovery::T
         * set and mcp_client keeps — so a connection that went away reads false rather than a stale true. The field is
         * an auto inst its constructor installs, applied here to the obj that carries it. A {@link Link} that carries
         * none answers {@link Link#connected()}; anything else has not vouched for itself, and is not live.
         */
        public static boolean status(final Obj clientOrServer) {
            if (!clientOrServer.isRec()) return false;
            try {
                // the auto wrapper makes the read evaluate the field, so a status that cannot be computed is caught
                // here
                final Obj status =
                        FutureObj.resolveFuture(clientOrServer.asRec().at(uri(STATUS)));
                return status.isNoObj()
                        ? clientOrServer instanceof Link link && link.connected()
                        : status.isBool() && status.boolValue();
            } catch (final Exception e) {
                return false;
            }
        }

        /**
         * THE STATUS FIELD a client or server installs: an auto inst answering {@code bool}, computed from
         * {@code live} each time it is read and never stored. The auto wrapper is what makes a read of the field a
         * value — {@code client.at(<status>)} answers the bool, as mdns_discovery's does — and {@link #status}
         * applies it.
         */
        public static Obj statusOf(final BooleanSupplier live) {
            return auto_(instLambda(STATUS, ALL.maybe(), BOOL_TID, (_, _) -> bool(live.getAsBoolean())))
                    .tryToInst();
        }

        /**
         * Did this member's OWNER hang it up? The one explicit shutdown: such a member is dropped, never reconnected.
         */
        public static boolean hungUp(final Obj peer) {
            return peer.isRec() && peer.asRec().atDirect(uri(CLIENT)) instanceof Link link && link.hungUp();
        }

        /**
         * The origin a member reaches — the service it carries, never its key — or null for a value that is not
         * a member (a roster row's address).
         */
        public static fURI originOf(final Obj peer) {
            if (!peer.isRec()) return null;
            final Obj origin = peer.asRec().atDirect(uri(ORIGIN));
            return origin.isUri() ? origin.uriValue() : null;
        }

        /**
         * What a retraction's address names (see {@link Network#drop}): a key that member, a wire uri with a
         * route that API, a bare origin every API of the service.
         */
        static java.util.function.Predicate<Rel> naming(final fURI address) {
            if (!address.hasHost()) return kv -> kv.first().uriValue().equals(address);
            final boolean api = address.path().stream().anyMatch(segment -> !segment.isEmpty());
            if (api) {
                final fURI key = address.pathEncoding();
                return kv -> kv.first().uriValue().equals(key);
            }
            final fURI service = serviceOf(address);
            return kv -> sameService(originOf(kv.second()), service);
        }

        /**
         * RELEASE what a member held — the close half of close-before-clear, once the member has left its level. A
         * member is a rec and a rec is not closeable, so its VALUES are what the contract receives: a peer's client is
         * what hangs up. A listener is the exception: one socket may be shared by several levels, so this level's row
         * leaves its table, and the socket itself closes only with the level that opened it.
         */
        public static void release(final Network level, final Obj member) {
            if (member instanceof Listener listener) {
                listener.unshare(level);
                if (listener.owner() == level) CommonUtil.close(listener);
                return;
            }
            if (member.isRec()) member.asRec().values().forEach(value -> Helper.writeComplete(noobj(), value));
            Helper.writeComplete(noobj(), member);
        }

        /**
         * The socket serving {@code origin} as the current machine sees it: one its own level holds, or one
         * inherited from the machines above it, up to the root. A port binds once per physical machine, so a machine
         * that wants to serve at an origin an ancestor already listens on serves through that socket. null when no
         * machine in the chain holds one.
         */
        public static Listener listenerFor(final fURI origin) {
            final fURI key = origin.pathEncoding();
            for (Machine machine = Machine.current(); null != machine; machine = machine.parent()) {
                final Obj entry = machine.network().listener(key);
                if (entry instanceof Listener listener && !listener.closed()) return listener;
            }
            return null;
        }

        /**
         * LISTEN — serve through a socket from {@code level}, with this level's own routes: a socket this machine opened
         * (its level is the {@link Listener#owner()}), or one it inherited ({@link Helper#listenerFor}). The routes are
         * this level's row in the listener's machine aspect, keyed by the level's own address, and the listener's
         * {@code route} field is their flat union; a key another level already serves on the socket is refused, and
         * the row leaves with the level ({@link Network#close()}). Listening again replaces this level's routes on the
         * socket.
         */
        public static Obj listen(final Network network, final Listener server, final Rec routes) {
            // THE LISTENER IS THE MEMBER: it holds every sharing level's table in its machine aspect and their flat
            // union in route; this level's row goes on it and the branch ~::net/listener/<key> holds the listener
            // itself — one object, no wrapper.
            final Rec before = server.routes(network);
            server.serve(network, routes);
            try {
                return network.index(server);
            } catch (final RuntimeException e) {
                // a refused mount leaves the level as it stood: its previous row goes back, and the share never happened
                server.serve(network, before);
                throw e;
            }
        }

        /**
         * MOUNT a listener — the listener arm of {@link studio.phaseshift.metatron.isa.Addressable#index}. The route
         * table is the listener's flat table and its machine aspect keeps each level's own row (an inherited socket
         * is shared; each level keeps its own row), and the claim check and the share are one step per socket, or two
         * levels mounting the same key at once would both pass the check — the level's own lock serializes its map,
         * as the peer mint does.
         */
        static Obj mountListener(final Network network, final Listener server) {
            final fURI origin = server.origin();
            final Rec routes = server.routes(network);
            // a route is keyed by the path it serves: a key that is no path routes nothing, so it fails the mount
            routes.keys().filter(route -> !route.isUri()).findFirst().ifPresent(route -> {
                throw MTronException.of(
                        "a route is keyed by the path it serves, got %s on %s", route, origin);
            });
            final fURI key = origin.pathEncoding();
            synchronized (server) {
                server.refuseClaimed(network, routes);
                // the listener goes in through the level's own access point, at its key's path
                synchronized (network) {
                    network.write(f(LISTENER).extend(key), server);
                }
                server.share(network);
            }
            return server;
        }

        /**
         * THE LEVEL'S OWN ADDRESS — the key of its row in a listener's machine table: {@code ::net} at the root,
         * {@code ::a::b::net} in a child frame, the branch the level's store answers under without the wildcard.
         */
        public static fURI levelKey(final Network level) {
            return level.pattern().retractPattern().asNode();
        }

        /**
         * Is this address a <b>peer</b>? A connection this machine holds, or one the roster declares.
         */
        public static boolean isPeer(final Network network, final fURI address) {
            return address.hasAuthority()
                    && (peerAuthorities(network).stream().anyMatch(peer -> sameService(peer, address))
                    || network.machines()
                    .elements()
                    .flatMap(kv -> Stream.concat(Stream.of(kv.first()), kv.second().stream()))
                    .filter(Obj::isUri)
                    .map(Obj::uriValue)
                    .anyMatch(known -> sameService(known, address)));
        }

        /**
         * THE ONE PEER MINT — put {@code client} into {@code level}'s peer map at {@code key}, with the entry's
         * {@code origin} (the service) and, when the call site HAS a connectable address for it, its {@code host}. The
         * {@code host} is null on the inbound side: an ephemeral client port is not a place to connect back to.
         * <p>
         * The caller owns the POLICIES — the loopback decline (accept), the same-client idempotence and supervision
         * (index) — this owns the SHAPE and the map discipline: read-extend-write under the level's lock, and the
         * displaced member released OUTSIDE it (closing a link is its owner's hang-up, and a hang-up retracts, which
         * would come straight back into this map).
         *
         * @param replace whether a member already at the key for a DIFFERENT client is displaced; false keeps it
         * @return the peer (minted or already held), or noobj when the client declares no inst — nothing to talk to
         */
        static Obj mintPeer(
                final Network level,
                final fURI key,
                final Obj client,
                final fURI origin,
                final fURI host,
                final boolean replace) {
            if (!client.isRec() || !client.asRec().at(uri(INST)).isRec()) return noobj();
            final Obj peer;
            final Obj displaced;
            synchronized (level) {
                final Obj existing = level.peer(key);
                if (existing.isRec() && (client == existing.asRec().<Obj>atDirect(uri(CLIENT)) || !replace))
                    return existing;
                displaced = existing;
                peer = rec(uri(ORIGIN), uri(origin));
                if (null != host) peer.asRec().at(uri(HOST), uri(host), MUTABLE);
                peer.asRec().at(uri(CLIENT), client, MUTABLE);
                peer.selfTID(studio.phaseshift.metatron.isa.m.mach.machInstSet.PEER_TID);
                // the member goes in through the level's own access point, at its key's path
                level.write(f(PEER).extend(key), peer);
            }
            if (displaced.isRec()) release(level, displaced);
            return peer;
        }

        /**
         * The service a client-facing uri names: its ORIGIN — scheme://host:port, path and q removed, which is what
         * {@link fURI#origin()} means and what {@code origin::T} accepts.
         */
        public static fURI serviceOf(final fURI uri) {
            return uri.origin();
        }

        /**
         * A client's CLAIM, read from the client itself: {@code pattern} (retracted to the connectable
         * address) first, {@code host} second — the same precedence mcpClient connects by.
         */
        public static fURI claimOf(final Obj client) {
            if (!client.isRec()) return null;
            final Obj pattern = client.asRec().at(uri(studio.phaseshift.metatron.Tokens.PATTERN));
            if (pattern.isUri()) return pattern.uriValue().retractPattern();
            final Obj host = client.asRec().at(uri(HOST));
            return host.isUri() ? host.uriValue() : null;
        }

        /**
         * Two uris denote the same service: the same origin, or two written forms of THIS BOX at one port. A loopback
         * written form is one ({@code localhost}, {@code 0.0.0.0}, …), and so is this machine's own name,
         * {@code ::net/host}, the name {@link #networkNormalize} gives a vid (Marko, 2026-12-10): a name this machine
         * hands out is a name it answers to, so on booger {@code ws://booger:1111} is the peer connected at
         * {@code ws://localhost:1111}. THE PORT IS THE PROCESS: every JVM on a box shares the box's name, so the name
         * writes a service only at a port it states, and a name with none ({@code //booger}) is no service here.
         */
        public static boolean sameService(final fURI a, final fURI b) {
            if (null == a || null == b) return false;
            if (Objects.equals(a.origin(), b.origin())) return true;
            if (a.port() != b.port()) return false;
            if (a.isLoopbackHost() && b.isLoopbackHost()) return true;
            // the name is read only where a loopback written form meets another host at a port both state
            if (-1 == a.port() || a.isLoopbackHost() == b.isLoopbackHost()) return false;
            final Machine here = Machine.current();
            return null != here
                    && null != here.network()
                    && hostName(here).equals((a.isLoopbackHost() ? b : a).host());
        }

        /**
         * THIS HOST'S NAME on the network: {@code ::net/host}, else {@code localhost}. A vid leaves by it
         * ({@link #networkNormalize}), and mDNS announces it ({@code host=} in the TXT record).
         */
        public static String hostName(final Machine machine) {
            final Obj host = machine.network().read(HOST_FIELD);
            return (host.isUri() ? host.uriValue() : LOCALHOST).toString();
        }

        /**
         * WHETHER A HOST IS WRITTEN BY A NAME, never an address: a name has a letter in it and no colon, where an IPv4
         * address has no letter and an IPv6 one has colons.
         */
        public static boolean isHostName(final String host) {
            return null != host && host.indexOf(':') < 0 && host.chars().anyMatch(Character::isLetter);
        }

        /**
         * THE ROSTER'S LISTING, every written form kept: each machine's {@code mtron} addresses whose transport is their own
         * scheme, by the key of the row that lists them. {@link Network#machines()} counts each endpoint once; a filer
         * asking whether its own row is still listed reads this.
         */
        public static Map<Obj, List<fURI>> listed(final Network network) {
            final Map<Obj, List<fURI>> listed = new LinkedHashMap<>();
            // READ INTO Obj, TESTED BEFORE IT IS A Rec: orElse(rec0()) answers a Rec, and the cast it carries throws on
            // a uri -- which is what a row in another structure holds
            final Obj table = network.roster().at(uri(MACHINE));
            if (!table.isRec()) return listed;
            table.asRec().elements().filter(row -> row.second().isRec()).forEach(row -> {
                final Obj protocol = row.second().asRec().at(uri(MTRON));
                if (!protocol.isRec()) return;
                final List<fURI> addresses = protocol.asRec()
                        .elements()
                        .filter(transport -> transport.first().isUri())
                        .flatMap(transport -> objs(transport.second().stream().toList()).stream()
                                .filter(address -> address.isUri()
                                        && address.c().gt(cInt.ZERO())
                                        && transport
                                        .first()
                                        .uriValue()
                                        .toString()
                                        .equals(address.uriValue().scheme()))
                                .map(Obj::uriValue))
                        .toList();
                if (!addresses.isEmpty()) listed.put(row.first(), addresses);
            });
            return listed;
        }

        /** A routed entry names its API. A bare origin names all APIs at the service. */
        public static boolean matchesEndpoint(final Obj candidate, final fURI endpoint) {
            if (!candidate.isUri()) return false;
            final fURI address = candidate.uriValue();
            return Objects.equals(address.scheme(), endpoint.scheme()) && sameService(address, endpoint)
                    && (address.segments().isEmpty() || address.segments().equals(endpoint.segments()));
        }

        /** Withdraw the failed endpoint from the shared roster, preserving other addresses and discovery sources. */
        public static void forgetEndpoint(final Network network, final fURI endpoint, final List<fURI> retained) {
            synchronized (ROOT_ROSTER) {
                final Rec roster = network.roster();
                final Obj machines = roster.at(uri(MACHINE));
                if (!machines.isRec()) return;
                Rec kept = machines.asRec();
                for (final Rel row : machines.asRec().elements().toList()) {
                    if (!row.second().isRec()) continue;
                    final Rec machine = row.second().asRec();
                    final Obj protocols = machine.at(uri(MTRON));
                    if (!protocols.isRec()) continue;
                    final Obj scheme = uri(endpoint.scheme());
                    final Obj addresses = protocols.asRec().at(scheme);
                    final List<Obj> values = addresses.stream().toList();
                    final List<Obj> remaining = values.stream().filter(address ->
                            !matchesEndpoint(address, endpoint) || retained.stream().anyMatch(peer -> matchesEndpoint(address, peer))).toList();
                    if (remaining.size() == values.size()) continue;
                    final Rec transports = protocols.asRec().at(scheme, objs(remaining), Poly.REPLACE_VALUE);
                    final Rec fields = machine.at(uri(MTRON), transports.isEmpty() ? noobj() : transports);
                    kept = kept.at(row.first(), fields.isEmpty() ? noobj() : fields);
                }
                if (kept != machines)
                    Machine.write(ROOT_ROSTER, roster.at(uri(MACHINE), kept.isEmpty() ? noobj() : kept));
            }
        }

        /**
         * THE NAMES ONE MACHINE IS LISTED UNDER, the machine {@code service} names: the roster row keyed by its host, or
         * listing an address at its origin, answers its key and the host of every address it lists, the name the
         * machine announces among them ({@code host=} in mDNS's TXT record). EMPTY WHERE THE NAME IS NO OTHER
         * MACHINE'S FOR CERTAIN: a service that states no port names no process; this host's own name and a loopback
         * written form name this box ({@link #sameService}); and a name two rows list names two machines, so it reaches
         * neither, rather than whichever was heard first.
         */
        static Set<String> namesOf(final Network network, final fURI service) {
            if (!service.hasHost() || -1 == service.port() || service.isLoopbackHost()) return Set.of();
            final Machine machine = network.machine();
            if (null != machine && hostName(machine).equals(service.host())) return Set.of();
            final fURI origin = service.origin();
            final List<Map.Entry<Obj, List<fURI>>> rows = listed(network).entrySet().stream()
                    .filter(row -> row.getKey().isUri())
                    .filter(row -> service.host().equals(row.getKey().uriValue().toString())
                            || row.getValue().stream().anyMatch(address -> origin.equals(address.origin())))
                    .toList();
            return 1 != rows.size()
                    ? Set.of()
                    : Stream.concat(
                            Stream.of(rows.getFirst().getKey().uriValue().toString()),
                            rows.getFirst().getValue().stream().map(fURI::host))
                    .collect(Collectors.toSet());
        }

        /**
         * THE PLACE IN A PEER: an address's path past the API its peer was connected at, the peer found as every
         * membership question finds it ({@link Network#peerOf}). A peer connected at {@code ws://h:p/mtron} answers there
         * (the route is its endpoint, never one of its machines), so {@code ws://h:p/mtron/a} is its data {@code /a}, as
         * {@code ws://h:p/a} is, {@code ws://h:p::a::/mtron} its machine {@code ::a::}, and the connect's own address names
         * nothing in it: an empty path, the peer itself.
         */
        public static fURI placeIn(final Network network, final fURI address) {
            final Obj peer = network.peerOf(address.origin());
            final Obj connected = peer.isRec() ? peer.asRec().<Obj>atDirect(uri(HOST)) : noobj();
            final List<String> route = connected.isUri() ? connected.uriValue().segments() : List.of();
            final List<String> path = address.segments();
            return !route.isEmpty() && route.size() <= path.size() && route.equals(path.subList(0, route.size()))
                    ? address.pretract(route.size())
                    : address;
        }

        /**
         * WHETHER AN ADDRESS IS WRITTEN FROM {@code //local}, the current authority (ruling 22), as
         * {@link Machine.Helper#fromHere} says one is written from {@code ~}: {@code //local}, {@code //local/x} and
         * {@code //local::b::}, their queries and points riding along. A scheme or a port names a service, so neither
         * {@code //local:8555} nor {@code ws://local} is.
         */
        public static boolean fromLocal(final fURI address) {
            return address.isHosted() && LOCAL.equals(address.host());
        }

        /**
         * AN OBJ LEAVING THIS HOST NAMES ITS PLACE BY THE NETWORK (Marko, 2026-12-10, open 7 of the location/data
         * rulings): "when a obj goes over the wire, its vid, should it have a //local or ~, it's expanded to its
         * network representation, not its machine relative representation". The vid of the obj sent, each obj of a
         * stream in turn, and never what an obj holds ("let's not recurse into an object"). ONLY PLAIN DATA IS RENAMED
         * ({@link Space.Helper#plain}, Marko 2026-12-11): its vid only says where it was written, a place on this host,
         * while a type's, an instruction set's, a space's or a call's vid is its name, the same on either side, and
         * travels as written. A plain obj's vid written by a loopback host ({@code ws://localhost:1111/x}) takes this
         * host's {@code ::net/host} at its own scheme and port ({@code ws://ginger.lan:1111/x}). One that names this host,
         * written from {@code ~} or {@code //local} or rooted with no host ({@code ::a::/x}, {@code /x}), is located
         * and named by {@code ::net/host} over the transport the obj leaves by, at the scheme and port of this
         * machine's listener for it ({@code ws://ginger.lan:8555::a::/x}), else by the bare host name
         * ({@code //ginger.lan::a::/x}), and a name another machine announces too ({@link #contested}) leaves no obj
         * at all, a fail in its place. Any other vid stays: a host's, a vocabulary's ({@code g:V/1}) or a relative
         * one, as a reply's trip tag is. The far side's gatekeepers decide what it keeps: an obj fetched by {@code @}
         * keeps it, so a mutation writes back across the network, and a {@code *} read strips it. A copy is renamed,
         * never the obj sent, and nothing is written (selfVID, never vid()). Called where a protocol serializes what it
         * sends: a ws frame at either end, an mqtt broker's delivery, an mcp tool's answer, an http reply and an http
         * client's body. The mqtt client publishes with no vid at all (Space.Helper.strip), an mcp client sends code,
         * and the loop client never leaves this host.
         *
         * @param obj       what is sent
         * @param transport the address it leaves by: a server's own listener, or the peer a client reaches
         * @return the obj, its vid in network form when it named this host
         */
        public static Obj networkNormalize(final Obj obj, final fURI transport) {
            final Shipping shipping = new Shipping(Machine.current(), transport);
            if (!obj.isObjs()) return shipping.normalize(obj);
            final List<Obj> members = obj.stream().toList();
            final List<Obj> leaving = members.stream().map(shipping::normalize).toList();
            // ... and a stream leaves as itself unless a member was renamed, its own tid and vid kept when one was
            return IntStream.range(0, members.size()).allMatch(i -> members.get(i) == leaving.get(i))
                    ? obj
                    : objs(leaving, obj.tid(), obj.vid());
        }

        /**
         * ONE CALL'S SHIPPING: what this host is named by over the transport an obj leaves by, and whether another
         * machine answers to that name too, each found once a call, and only once a vid needs it.
         */
        private static final class Shipping {
            private final Machine here;
            private final fURI transport;
            private String host;
            private fURI name;
            private List<fURI> announced;

            private Shipping(final Machine here, final fURI transport) {
                this.here = here;
                this.transport = transport;
            }

            private Obj normalize(final Obj obj) {
                final fURI vid = obj.vid();
                if (null == vid || !Space.Helper.plain(obj)) return obj;
                // A LOOPBACK WRITTEN FORM NAMES THIS BOX TOO (Marko, 2026-12-11): ws://localhost:1111/x leaves as
                // ws://<::net/host>:1111/x, its scheme, port and path kept, as the service it names is one of this box's
                final boolean loopback = vid.isLoopbackHost();
                if (!loopback
                        && !(Machine.Helper.fromHere(vid)
                        || fromLocal(vid)
                        || (!vid.hasScheme() && !vid.hasHost() && (vid.hasMachine() || vid.isAbsolute()))))
                    return obj;
                // A NAME TWO MACHINES ANSWER TO NAMES NEITHER (Marko, 2026-12-11: "fail on shipping"): while another
                // machine announces the name an obj would leave by (contested), nothing leaves named by it, as a far
                // side could not tell the two apart and a write back would be received at whichever it reached; the fail says
                // why. The name is this host at a port, so machines on one box, each at its own, never contest it
                // (Marko, 2026-12-16)
                final fURI leaving = loopback ? vid.host(this.host()) : this.name();
                if (this.contested(leaving))
                    return fail(
                            "%s is announced by another machine too, so nothing leaves named by it: give one a distinct"
                                    + " ::net/host",
                            -1 == leaving.port() ? leaving.host() : leaving.host() + ":" + leaving.port());
                if (loopback) return obj.clone().selfVID(leaving);
                final fURI located = Machine.Helper.locate(
                        null == this.here.vid() ? ROOT_MACHINE_VID : this.here.vid(), Machine.Helper.align(this.here, vid));
                return obj.clone().selfVID(located.origin(leaving).s(cInt.ONE()));
            }

            private String host() {
                if (null == this.host) this.host = hostName(this.here);
                return this.host;
            }

            private fURI name() {
                if (null == this.name) this.name = networkName(this.here, this.transport);
                return this.name;
            }

            private boolean contested(final fURI name) {
                if (null == this.announced)
                    this.announced = null == this.here.network() ? List.of()
                            : listed(this.here.network()).values().stream().flatMap(List::stream).toList();
                return Helper.contested(this.announced, name);
            }
        }

        /**
         * WHETHER ANOTHER MACHINE ANSWERS TO {@code name}, the name an obj leaves by: this host at the port it serves the
         * transport at, or its bare host where it serves none. The roster lists an address at that host and port, which
         * only another machine's announcement files there (mDNS's {@code host=}; a hearer never files its own, and a
         * wildcard or loopback bind files no row of its own), and a bare host is any other machine's at that host.
         * Machines on one box answer at their own ports, so they never contest each other's names (Marko, 2026-12-16).
         *
         * @param announced the addresses other machines announce (the roster's {@link #listed})
         * @param name      the name an obj leaves by
         * @return whether a far side could not tell this machine from another by that name
         */
        public static boolean contested(final Collection<fURI> announced, final fURI name) {
            return announced.stream().anyMatch(address -> Objects.equals(name.host(), address.host())
                    && (-1 == name.port() || name.port() == address.port()));
        }

        /**
         * THIS HOST AS THE NETWORK NAMES IT over a transport: {@code ::net/host} at the scheme and port of the listener
         * an obj leaves by, a server's own (the transport is one of this machine's authorities), else this machine's
         * listener for the transport's scheme, as a client's request leaves for a peer, and the bare host name where
         * none serves it.
         */
        private static fURI networkName(final Machine machine, final fURI transport) {
            final String name = hostName(machine);
            final Set<fURI> own = authorities(machine);
            return own.stream()
                    .filter(origin -> sameService(origin, transport))
                    .findFirst()
                    .or(() -> own.stream()
                            .filter(origin -> Objects.equals(origin.scheme(), transport.scheme()))
                            .findFirst())
                    .map(origin -> origin.origin().host(name))
                    .orElse(fURI.Singleton.empty().host(name));
        }

        /**
         * A MACHINE IS NEVER ITS OWN PEER: an address that reaches one of this machine's own listen {@code authorities}
         * ({@link #authorities()}) — its bind connected back as written, or by a loopback alias of it or this host's
         * {@code ::net/host} ({@link #sameService}) — is the machine itself. A lane shipped there is a round trip home,
         * and a tree would plan that lane into itself again. Not caught: an interface address of this machine connected
         * behind a wildcard bind ({@code ws://203.0.113.7:8555} against {@code ws://0.0.0.0:8555}), which writes no
         * loopback and no name.
         */
        public static boolean reachesSelf(final fURI address, final Collection<fURI> authorities) {
            return authorities.stream().anyMatch(own -> sameService(own, address));
        }

        /**
         * WHETHER AN ADDRESS IS THIS MACHINE (Marko, 2026-11-28): it names a machine, as {@link #atPeer} reads one (no
         * scheme, or a scheme a machine is connected over; a space's scheme, docker: or maria:, names its space even when it
         * carries a host), and one of this machine's listeners serves it. The access point reads and writes such an address here
         * ({@link Machine#read}, {@link Machine#write}), as the peer would the localized address it is sent.
         */
        public static boolean reachesSelf(final fURI address) {
            if (!address.hasHost()) return false;
            final String scheme = address.scheme();
            return (null == scheme || null != Signatures.connectorOf(scheme))
                    && reachesSelf(address.origin(), authorities());
        }

        /**
         * WHETHER A MACHINE ADDRESS NAMES A TRANSPORT OF ITS HOST. An address names a host, and every transport that
         * reaches the host is that place: the port is not a selector, so {@code //ginger:9999} is ginger. An address
         * with a scheme and a port is one service instead, and an aligned alias is exactly that: harvest spawns its
         * peers on one host and names each in the prefix table ({@code //0 => ws://localhost:1111}), where the host
         * alone would name every one of them. An alias whose row states no port names the host.
         */
        public static boolean names(final fURI address, final fURI transport) {
            return !address.hasScheme() || !address.hasPort() || sameService(address, transport);
        }

        /**
         * Does a WILDCARD origin cover a service — {@code http://#} every http origin, {@code http://+:8777} any
         * host's 8777? A literal origin covers nothing: it is {@link #sameService}'s to match.
         */
        public static boolean covers(final fURI origin, final fURI service) {
            return null != origin && null != service && origin.hasPattern() && service.test(origin);
        }

        /**
         * How narrowly an origin names its services, for choosing among the wildcards that cover one: a literal
         * host over {@code +} over {@code #}, then a port over none.
         */
        static int specificity(final fURI origin) {
            final String host = origin.host();
            final int named = "#".equals(host) ? 0 : "+".equals(host) ? 1 : 2;
            return 2 * named + (-1 == origin.port() ? 0 : 1);
        }

        /**
         * THE CLOSE-BEFORE-CLEAR CONTRACT, the network's copy of {@code Space.Helper.writeComplete}:
         * writing {@code noobj} over a live value closes what it displaces, so "write to noobj" IS the
         * universal hang-up and no separate retraction machinery exists. Today the Java-side retraction
         * paths route through it; once the peer map is mounted as a writable space, the space write path
         * calls its own copy and a match-write ({@code ==[<x> => close()]}) hangs up the same way.
         */
        public static Obj writeComplete(final Obj newObj, final Obj currentObj) {
            if (newObj.isNoObj()) currentObj.stream().forEach(CommonUtil::close);
            return currentObj;
        }

        /**
         * The override a client declares for {@code instTID} in its mini-instset ({@code inst => { tid => override }})
         * — or noobj: absent, or of a signature the type system does not accept as that instruction's ({@link #accepts}).
         * Read flat, by key equality: {@code at()} would resolve the absolute tid key into nested path segments.
         */
        public static Inst overrideIn(final Obj client, final fURI instTID) {
            final Obj inst = client.isRec() ? client.asRec().at(uri(INST)) : noobj();
            if (!inst.isRec()) return noobj();
            final Obj override = inst.asRec()
                    .elements()
                    .filter(kv -> kv.first().isUri() && kv.first().uriValue().equals(instTID))
                    .map(Rel::second)
                    .findFirst()
                    .orElse(noobj());
            if (!override.isObjInst()) return noobj();
            if (!Helper.accepts(instTID, override.asInst())) {
                WIRE_LOG.debug("override %s rejected: its signature is not %s's", override, instTID);
                return noobj();
            }
            return override.asInst();
        }

        /**
         * The NATIVE definition of an instruction — its signature: the tid's dom/rng and its argument types — read
         * where an instruction comes from (a read of instruction memory, never the wire: an instruction tid names no
         * host), unaddressed so no copy of it stands at the definition's address; null when nothing is declared there.
         */
        public static Inst nativeOf(final fURI instTID) {
            return Machine.read(instTID).stream()
                    .filter(Obj::isObjInst)
                    .map(Obj::asInst)
                    .map(Inst.Helper::unaddressed)
                    .findFirst()
                    .orElse(null);
        }

        /**
         * SAME SIGNATURE, WITHIN THE TYPE SYSTEM'S ACCEPTANCE — may {@code override} stand in for the instruction at
         * {@code instTID}? Its native definition must accept it as itself ({@link Inst#test}: the base, the dom, the
         * rng, every argument type), the function aside: the function is the one thing an override changes. An
         * instruction nothing native declares (a tool only the peer serves) is defined by its override, which is then
         * accepted as it stands.
         */
        public static boolean accepts(final fURI instTID, final Inst override) {
            final Inst definition = Helper.nativeOf(instTID);
            return null == definition || definition.f(null).test(override.f(null));
        }

        /**
         * DECLARE AN OVERRIDE — the native instruction at {@code instTID} with {@code body} as its f(): the same
         * signature by construction, so the network reaches it by swapping f() alone. Answers noobj when nothing native
         * is declared there (a bare rig with no instruction memory): such a client declares no override.
         */
        public static Obj override(final fURI instTID, final BiFunction<Obj, Inst, Obj> body) {
            return Helper.override(instTID, Inst.f.of(body));
        }

        /**
         * THE CALL A VALUE IS WRITTEN BY, wherever the write is shipped or applied (Marko, 2026-11-30). to() is applied to
         * one obj at a time, so a value of several, a bag ({lop,vadas,josh}), is written whole by the barrier call that
         * stores a stream at one address, to?A{*}<=A{*}, as a local write stores it; written as to() it would leave only
         * its last member. One obj, or none, is written by to() itself.
         */
        public static fURI to(final Obj value) {
            return value.c().within(cInt.MAYBE())
                    ? TO_INST_TID
                    : TO_INST_TID.dom(InstSet.A.maybeSome()).rng(InstSet.A.maybeSome());
        }

        /**
         * THE PROGRAM A WRITE SHIPS: start(value) written to the path by the call the value is written by ({@link #to}).
         * The eval rung and every client's to() send it, and the far side runs it where the path is.
         */
        public static Obj written(final Obj value, final fURI path) {
            return start_(value)
                    .addInsts(List.of(instB(Helper.to(value), lst(path.toUri()))))
                    .tryToInst();
        }

        public static Obj override(final fURI instTID, final Inst.f body) {
            final Inst definition = Helper.nativeOf(instTID);
            return null == definition ? noobj() : definition.f(body);
        }

        /**
         * DISPATCH — {@code user}, the instruction as a program issues it ({@code from(<uri>)}, {@code to(<uri>)},
         * {@code eval?block(code)}), applied to {@code lhs} with the override's body. The call is the NATIVE one: the
         * user instruction bound to its native definition by the machine's {@link Binder}, exactly as resolution binds
         * it (the definition structured by the call's own dom and rng, {@link Selector.Helper#hint}, its generics bound to the
         * lhs, its args resolved, the call's own q-procs carried) — and then f() is swapped for the override's body. A
         * bag's write, {@code to?A{*}<=A{*}}, binds the bag whole by its own dom, where {@code to}'s native {@code A{?}}
         * takes one obj at a time (2026-12-02). No argument is repacked and no seat moves, because the override has the
         * signature of the instruction it replaces. An instruction nothing native declares binds to its override's own
         * signature instead.
         */
        public static Obj dispatch(final Inst override, final Inst user, final Obj lhs) {
            final Inst definition = Helper.nativeOf(user.tid().basePath());
            final Inst hinted = null == definition ? override : Selector.Helper.hint(definition, user);
            final Inst call = null == hinted
                    ? null
                    : Machine.current().compiler().process().resolver().binder().apply(lhs, user, hinted);
            return null == call
                    ? fail("no network bound inst %s for lhs: %s", user, lhs)
                    : call.f(override.f()).apply(lhs);
        }

        /**
         * EVALUATE — {@code code} on a peer's {@code eval} override: the native call {@code eval?block(code)} with the
         * override's body.
         * <p>
         * THE CODE IS A PAYLOAD, NOT A COMPUTATION. An inst's args are computed against the lhs before its function
         * runs, so unless the call BLOCKS the code is evaluated HERE and only its result is shipped: a read answers this
         * machine's value and a write is received in this machine's memory (measured across two hosts: on ginger,
         * *<ws://booger.local:8555/x/y> answered the value planted at ginger's own /x/y). ?block keeps the args raw --
         * the processor's own switch, exactly as bindQ applies it -- so the far side is the one that evaluates what it
         * is sent. {@code from} and {@code to} need no block: their argument is an address, which computes to itself.
         */
        public static Obj evaluate(final Inst eval, final fURI origin, final Obj code) {
            final Inst user = instB(EVAL_INST_TID, lst(uri(origin)));
            return Helper.dispatch(eval, user, code);
        }

        /**
         * A MOVE THAT CROSSES TO ANOTHER HOST IS A STATE BOUNDARY, NOT A THREAD BOUNDARY. A wire peer runs a shipped
         * program on its own VM, so none of the caller's frame state is visible there and none of the far side's comes
         * back — that is the whole semantic of moving to a different host. The loop client is the SAME machine, so it
         * has to scope that state away by hand; without it the caller's arg frames ({@code Memory.ARG_STACK}, the
         * {@code +/#} locals) are visible to the shipped program and the shipped program's bindings leak back into the
         * caller — the one thing a move to another host can never do.
         * <p>
         * The perspective is {@link Machine.Helper#evalAt} (the receiver's root, caller restored). The frames are
         * SWAPPED, never cleared: the caller's stack object must be untouched while the far side runs and is put back
         * by REFERENCE, while the far side's stack is discarded whole — a wire peer's locals vanish too, so that is
         * the semantic, not a leak. Only diagnostics cross ({@code ExecutionStack}), and the reentrancy flags
         * ({@code Law.Helper.DERIVING}, {@code MType.RESOLVING}) are deliberately left alone: a nested move is still
         * INSIDE the call that set them.
         * <p>
         * NO THREAD IS SPAWNED. The caller has nothing to do while the shipped program runs, so a worker would only add
         * a context switch and a copy of the same restored state; concurrency belongs to the plan (scatter/star) and
         * to {@link FutureObj}, not to the transport. If one is ever wanted for overlap, it still carries this swap —
         * a fresh thread starts with empty thread-locals, which is exactly the state below.
         *
         * @param receiver the machine the far side stands at
         * @param program  the shipped program to run there
         * @return the program's answer, with the caller's frames and perspective restored
         */
        public static Obj boundary(final Machine receiver, final Supplier<Obj> program) {
            final variableStack callerFrames = Memory.ARG_STACK.get();
            final AbstractThread callerThread = BootLoader.CURRENT_THREAD.get();
            return Machine.Helper.evalAt(receiver, () -> {
                Memory.ARG_STACK.set(new variableStack(f("+/#")));
                BootLoader.CURRENT_THREAD.remove();
                try {
                    return program.get();
                } finally {
                    Memory.ARG_STACK.set(callerFrames);
                    if (null != callerThread) BootLoader.CURRENT_THREAD.set(callerThread);
                }
            });
        }

        /**
         * COMPILE-TIME BINDING (Marko, 2026-10-24) — {@code resolved}, a call the resolver has just bound to its native
         * definition, with the PEER'S body when its address names a connected peer that overrides it: the address
         * instructions, {@code from(<uri>)} and {@code to(<uri>)}, whose literal uri argument carries an origin. The
         * signature, the binding and the typing are the native resolution's, untouched; f() is the one thing swapped,
         * so the compiled code shows which peer's body runs, and nothing is decided later inside {@link Network#read}
         * or {@link Network#write}. The body runs inside the network's q-proc layer ({@link AtPeer}). Every other call — another
         * instruction, an address computed at run time, an origin no peer here overrides — answers as resolved,
         * and a computed address still reaches the peer through the run-time dispatch.
         */
        public static Inst atPeer(final Inst resolved) {
            final fURI base = resolved.tid().basePath();
            final boolean read = FROM_INST_TID.equals(base);
            final boolean submit = EVAL_INST_TID.equals(base);
            if (!read && !submit && !TO_INST_TID.equals(base)) return resolved;
            final Machine machine = Machine.current();
            if (null == machine || null == machine.network()) return resolved;
            // A WRITTEN FORM IS CANONICALIZED BEFORE IT IS BOUND. `from(<self:/x>)` and `from(<//self/x>)` name a peer as
            // surely as the written-out origin does, and binding the RAW written form would miss every one of them --
            // leaving explain() showing a native call for a call that actually runs over the wire.
            final Obj written = resolved.arg(0);
            if (!written.isUri()) return resolved;
            final fURI address = Machine.Helper.align(machine, written.uriValue());
            // A sum of locations stays native. The read or write dispatches each term, but binding still checks
            // reachability for every destination, whether the sum branches at the root or in a location slot.
            final fURI location = address.hasHost() ? address.path(List.of()) : null;
            final boolean singleLocation = null != location && !location.hasBranches();
            final List<fURI> terms = singleLocation ? List.of(address) : address.branches().filter(fURI::hasHost).toList();
            for (final fURI term : terms) {
                final fURI origin = singleLocation ? location : term.path(List.of());
                final Obj override = reach(machine, origin, base);
                if (!override.isObjInst()) {
                    // AN ADDRESSED MACHINE WITH NO PEER HERE IS NOT A LOCAL OPERATION. The hosted form (`//abc` — no
                    // scheme, a host) and a wire scheme (`ws://host/...`) name a machine; with no connected peer the
                    // native
                    // instruction would run LOCALLY and silently drop the authority — `move(//abc)` answered the lhs
                    // and
                    // `from(//abc/x)` read nothing, both indistinguishable from success. A SPACE address is a different
                    // thing and keeps falling through: its scheme has no connector (maria:, docker:, …), so the
                    // instruction is an ordinary local read into that space. THIS MACHINE IS NO PEER EITHER (Marko,
                    // 2026-11-28): an origin that reaches its own listener stays native, and the access point reads or writes
                    // the
                    // address here (Machine.read, Machine.write)
                    final String scheme = term.scheme();
                    if ((null == scheme || null != Signatures.connectorOf(scheme)) && !reachesSelf(origin, authorities()))
                        throw unreachable(machine, resolved.tid().basePath(), origin);
                } else if (singleLocation) {
                    WIRE_LOG.debug("bound %s to the override %s declares", resolved, origin);
                    return resolved.f(Inst.f.of(new AtPeer(
                            machine.network(), origin, override.asInst().f(), read, submit)));
                }
            }
            return resolved;
        }

        /**
         * THE DIAL TABLE, scheme- then handler-routed — the step a description takes to become a peer.
         * {@code loop:} is built here rather than resolved: the machine's own loopback needs no web
         * dependency and no socket — its instructions apply what they are handed against the LOCAL machine,
         * so its {@code from(<path>)} reads the path here and its {@code obj.to(<path>)} writes it here. That makes
         * "a read through a loop peer equals the local read" an executable contract, which is the property every
         * real client must then preserve one origin over.
         * <p>
         * Any other scheme needs a HANDLER — a vocabulary vid resolved through instruction memory at connect
         * time. A protocol CLIENT TYPE is a connector whose constructor takes {@code [host=>...]} (the
         * constructor IS the connect — ws_client, mcp_client); a handler that resolves to an inst is applied
         * to the connect uri instead. No handler, or one that declines: {@code noobj}, and the origin
         * stays known rather than reachable.
         */
        /**
         * CONNECT — the network's MOUNT op, the third copy of memory's {@code addSpace} and the ISA's
         * {@code refer}: take a connectionless description and make it a live member of this machine's reach.
         * ENSURE PEERED, never rebuild: an origin this machine has already connected answers its existing
         * {@code peer::T} — connect is an optimization, never a protection, because a re-connect could not change
         * the far side. A fresh connection is a drop first, exactly as a fresh instruction set is an
         * unmount first.
         * <p>
         * The connect uri may carry the protocol ROUTE ({@code ws://host:port/mtron}); the peer keys on the
         * SERVICE origin alone, so data reads address {@code ws://host:port/<path>} while the peer's
         * {@code host} field remembers where it was connected, route included — peer::T's own words.
         * <p>
         * The handler names the DIALER, resolved through instruction memory at connect time (which is what lets
         * this component stay below {@code /m/web} while web's protocol clients do the connecting); {@code loop:}
         * needs none. No connector answers {@code noobj}: the origin stays known, not reachable from here.
         * <p>
         * SUGAR OVER CONSTRUCTION, and therefore a helper rather than an interface method: the idiomatic act is
         * {@code ws_client::[pattern=><ws://host/mtron?clientq=me>]} — the client's constructor connects and registers
         * itself, exactly as a space's constructor indexes itself into Memory. This form remains for a caller
         * holding a uri and a connector vid rather than a type literal.
         */
        public static Obj connect(final Network network, final fURI connectURI) {
            return connect(network, connectURI, null);
        }

        /**
         * {@link #connect(Network, fURI)} with the connector named explicitly.
         */
        public static Obj connect(final Network network, final fURI connectURI, final fURI handler) {
            // A DIAL IS A WRITTEN FORM TOO: an alias names the origin to connect, and the key the peer is indexed under is
            // that origin's path encoding — so both the ensure-peered lookup and the connect ask the ONE access point. The table
            // is the NETWORK'S LEVEL, not whatever thread happens to be current: a name means what the level that
            // holds the connection says it means.
            final fURI uri = connectAddress(network, connectURI);
            // ENSURE-PEERED, as an optimization: a API this level already holds is not connected twice. A member
            // its owner hung up is not one to answer -- it is retracted, and the connect below replaces it.
            final Obj existing = network.peer(uri.pathEncoding());
            if (!existing.isNoObj() && !Helper.hungUp(existing)) return existing;
            final Obj connected = connectResolved(uri, handler);
            WIRE_LOG.debug(
                    "connect %s handler=%s net=%s connected=%s", uri, handler, System.identityHashCode(network), connected);
            if (connected.isNoObj() || connected.isFail()) return noobj();
            return network.index(connected);
        }

        public static boolean listeningAt(final fURI hostPort, final int timeoutMS) {
            try (Socket socket = new Socket()) {
                // Attempt to connect with a specified timeout
                socket.connect(new InetSocketAddress(hostPort.host(), hostPort.port()), timeoutMS);
                return true; // Connection successful, port is open
            } catch (IOException e) {
                return false; // Connection failed, port is closed or filtered
            }
        }

        public static Obj connect(final fURI connectURI, final fURI handler) {
            final Machine machine = Machine.current();
            return connectResolved(null == machine ? connectURI : connectAddress(machine.network(), connectURI), handler);
        }

        private static fURI connectAddress(final Network network, final fURI connectURI) {
            if (connectURI.isHosted() && connectURI.pathString().isEmpty()) {
                final Obj declared = network.prefixTarget(connectURI.host());
                if (declared.isUri()) return declared.uriValue();
            }
            return Component.Prefix.Helper.align(network.machine(), connectURI);
        }

        private static Obj connectResolved(final fURI uri, final fURI handler) {
            final String scheme = uri.scheme();
            final String connectorTid = null == scheme ? null : Signatures.connectorOf(scheme);
            final fURI connector = null != handler ? handler : null == connectorTid ? null : f(connectorTid);
            if (null == connector) return noobj();
            final Obj resolved = Machine.read(connector);
            WIRE_LOG.debug(
                    "connect %s connector=%s resolved=%s isType=%s hasCtor=%s",
                    uri,
                    connector,
                    resolved,
                    resolved.isType(),
                    resolved.isType() && resolved.asType().hasConstructor());
            if (resolved.isType() && resolved.asType().hasConstructor())
                return resolved.asType()
                        .constructor()
                        .asInst()
                        .args(studio.phaseshift.metatron.isa.m.type.impl.MLst.lst(rec(uri(HOST), uri(uri))))
                        .apply(noobj());
            return resolved.isObjInst() ? resolved.asInst().apply(uri(uri)) : noobj();
        }

        /**
         * THE ONE REACHABILITY ACCESS POINT, asked by every boundary that SHIPS: is a peer connected at {@code origin} from
         * {@code machine}, able to serve {@code instTID}? Answered with that peer's body ({@link Network#overrideOf}),
         * so a caller that needs the body does not ask twice and a caller that only needs the verdict asks
         * {@link #reachable}.
         * <p>
         * THE POLICY IS THE CALLER'S, the question is not: a move's cut MUST ship, so any unreachable origin is a
         * failure; {@code from}/{@code to} may name a SPACE ({@code maria:}, {@code docker:}) that is legitimately
         * local, so they fall through on a scheme with no connector. Both refusals come from
         * {@link #unreachable(Machine, fURI, fURI)} so they cannot drift apart — they had, and the two messages
         * were the same anyway.
         */
        public static Obj reach(final Machine machine, final fURI origin, final fURI instTID) {
            return null == machine || null == machine.network()
                    ? noobj()
                    : machine.network().overrideOf(origin, instTID);
        }

        /**
         * The verdict alone: a peer at {@code origin} this machine can eval through right now.
         */
        public static boolean reachable(final Machine machine, final fURI origin) {
            return reach(machine, origin, EVAL_INST_TID).isObjInst();
        }

        /**
         * THE ONE REFUSAL. It names the target, the level that is asking, and — when an ANCESTOR holds the connect —
         * where the peer actually lives, because {@code "... is not reachable from /a"} is otherwise
         * indistinguishable from "nobody connected it anywhere", and that ambiguity cost a full day on the loop client:
         * the root had connected the peer, the frame had not, and reach belongs to the machine that connected it.
         */
        public static MTronException unreachable(final Machine asking, final fURI target, final fURI origin) {
            final Machine elsewhere = connectedAbove(asking, origin);
            final String where = null == elsewhere
                    ? ""
                    : " (connected at " + elsewhere.vidOrTid() + ", but reach belongs to the machine that connected it)";
            return MTronException.of(
                    "%s is not reachable from %s: no peer is connected at %s%s",
                    target, null == asking ? "?" : asking.vidOrTid(), origin, where);
        }

        /**
         * The nearest ANCIENT holding a connect at {@code origin}, or null — the hint, never a promise of reach.
         */
        private static Machine connectedAbove(final Machine asking, final fURI origin) {
            for (Machine above = null == asking ? null : asking.parent(); null != above; above = above.parent())
                if (reachable(above, origin)) return above;
            return null;
        }

        /**
         * True when {@code host} names this machine. A server declared as {@code 0.0.0.0:8555} (all local
         * interfaces) is the same service as {@code localhost:8555} — and getting this wrong is not cosmetic:
         * the boot binds the wildcard while a peer addresses the loopback name, so an alias-blind comparison
         * makes the Router forward a request to <em>itself</em>.
         */
        /**
         * one reach the network reports, asked once: {@code [origin, status=>[kind=>up|down|known, time=>ms]]}.
         * The time is how long the answer took — a ws client's is its socket state, an http client's is a round trip.
         */
        static Rec probe(final Obj origin, final Obj reach) {
            final long start = System.currentTimeMillis();
            // A DIALED PEER ANSWERS FOR ITSELF: the peer map's value is a peer::T holding its client, and the client's
            // own status (derived on read) says whether it is live. A ROSTER ROW IS AN ADDRESS — knowledge, not reach —
            // and so is a peer::T with no client (a reference that crossed a wire): "known", never tried. "down" stays
            // reserved for a client that was asked and is not live.
            final boolean connected =
                    reach.isRec() && reach.testNominally(studio.phaseshift.metatron.isa.m.mach.machInstSet.PEER_TYPE);
            final Obj client = connected ? reach.asRec().<Obj>atDirect(uri(CLIENT)) : noobj();
            final String kind = client.isNoObj() ? "known" : Helper.status(client) ? "up" : "down";
            final long time = System.currentTimeMillis() - start;
            return rec(uri(ORIGIN), origin, uri(STATUS), rec(uri(KIND), str(kind), uri(TIME), jnt(time)));
        }
    }
}
