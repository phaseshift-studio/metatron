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

package studio.phaseshift.metatron.isa;

import com.google.common.hash.Hashing;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Signatures;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MBool;
import studio.phaseshift.metatron.isa.m.type.impl.MBytes;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MInt;
import studio.phaseshift.metatron.isa.m.type.impl.MLst;
import studio.phaseshift.metatron.isa.m.type.impl.MObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MReal;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.type.impl.MRecSingle;
import studio.phaseshift.metatron.isa.m.type.impl.MRel;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.type.impl.MUri;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.io.Closeable;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRecSingle.single;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public interface Space extends Addressable, Rec, Closeable {

    @Override
    default boolean isResolved(final boolean nested) {
        return true;
    }

    /**
     * qs(), hasQ() and the declaration itself live on {@link Addressable}: every source can carry q-procs. A
     * space narrows only the return type, so {@code space.addQ(...)} still chains as a Space.
     */
    @Override
    default Space addQ(final QProc qProc) {
        Addressable.super.addQ(qProc);
        return this;
    }

    fURI pattern();

    Object sjvm();

    Map<Uri, Obj> routes();

    // read(fURI)/write(fURI, Obj) and their String overloads are the Addressable contract: a Space is the
    // storage-structured Addressable (pattern, q-procs, routes) among the machine's uniform read/write sources.
    @Override
    Obj read(final fURI vid);

    @Override
    Obj write(final fURI vid, final Obj obj);

    fURI redirect(final fURI furi, final boolean big);

    @Override
    default void close() {
        try {
            // A space's own farewell must never abandon the teardown around it: on_close is arbitrary
            // mtron -- a reaper that connects a daemon, say -- so its failure is reported and swallowed.
            // Closing sjvm is ours, so a failure there is still a real error.
            try {
                final Obj farewell = this.at(Tokens.ON_CLOSE).apply();
                if (null != farewell && farewell.isFail())
                    this.logger().warn("on_close failed for %s: %s (close continues)",
                            this.hasVID() ? this.vid() : "<no-vid>", farewell);
            } catch (final Exception e) {
                this.logger().warn("on_close failed for %s: %s (close continues)",
                        this.hasVID() ? this.vid() : "<no-vid>", e.getMessage());
            }
            CommonUtil.close(this.sjvm());
        } catch (final Exception e) {
            throw MTronException.of(e);
        } finally {
            Space.Helper.closeSpace(this);
        }
    }

    default Function<fURI, Iterator<IdObj>> directReader() {
        return f -> IteratorUtil.of();
    }

    default BiFunction<fURI, Obj, Obj> directWriter() {
        return (k, v) -> v;
    }

    @Override
    default Obj apply(final Obj other) {
        return Helper.resolveApply(this, other);
    }

    class Helper {

        /**
         * THE KEY A LOCATED ADDRESS IS STORED AT (Marko, 2026-12-04: "::a::b::c::/d/e would be rewritten
         * /::/a/::/b/::/c/::/d/e"): a store keys by path segments, so every {@code ::} of the address is a {@code ::}
         * segment and every label a segment, and the machine nests in the store as data does: {@code ::a::} is above
         * {@code ::a::/b}, and a {@code +} or a {@code #} in the machine is the store's own wildcard. A machine's store
         * holds its data alone, as a part is a mount held where it is mounted, so the {@code /} that opens the data is no
         * segment of its own: {@code ::a::/b} is {@code /::/a/::/b} (Marko, 2026-12-05, of the one that was:
         * "I wouldn't have it if you can avoid it"). An address that names no location is its own key.
         */
        public static fURI stored(final fURI vid) {
            final List<String> machine = vid.machine();
            if (machine.isEmpty())
                return vid;
            final boolean closed = 1 < machine.size() && machine.getLast().isEmpty();
            final List<String> labels = machine.subList(1, closed ? machine.size() - 1 : machine.size());
            final List<String> data = !vid.path().isEmpty() && vid.path().getFirst().isEmpty() ? vid.path().subList(1, vid.path().size()) : vid.path();
            final List<String> key = new ArrayList<>(List.of("", "::"));
            for (int i = 0; i < labels.size(); i++) {
                if (0 < i)
                    key.add("::");
                key.add(labels.get(i));
            }
            if (closed)
                key.add("::");
            key.addAll(data);
            return vid.machine(List.of()).path(key);
        }

        /**
         * THE KEY A WRITE IS STORED AT (Marko, 2026-12-21: "a store's address only contain stripped address. no
         * qparams, no coefficients, no machine ::, no host, no scheme. just data paths ... just x is x in space"): the
         * address's data path, and of its name only what names the obj written. A type keeps its poly bracket ("it
         * should only be allowed if the obj being written is a type"), an instruction its dom, rng and args
         * ("dom/rng/args should only be allow[ed] if the obj being written is an inst"; code is "an inst with code in
         * it", so every call keeps them). Any other query is no part of the key (Marko, 2026-12-24: no query in a name but
         * an instruction's dom, rng and args), nor is a bracket on any other obj. A delete is written as any write is: noobj is no type ("x[int] -> noobj ...
         * x->noobj. yea, noobj is not a type"), so x[int] -> noobj deletes x, and it is a call, so f?dom=int -> noobj
         * deletes the instruction its signature names. The location never reaches a store (Machine.write), nor does a
         * span, which is the path it denotes, or a point coefficient, which the write consumes.
         *
         * @param address the address written
         * @param obj     the obj written there
         * @param taken   the queries a store's own writer takes beside the key (fsSpace's ?mimeq)
         * @return the address the store keeps the obj at
         */
        public static fURI key(final fURI address, final Obj obj, final String... taken) {
            final boolean signature = obj.isCall() && (address.hasDom() || address.hasRng());
            final fURI named = obj.isType() || signature ? address : address.polyLess();
            return named.qLess(Stream.concat(Stream.of(taken), obj.isCall()
                    ? Stream.of(Tokens.DOM, Tokens.RNG)
                    : Stream.<String>empty()).toArray(String[]::new));
        }

        /**
         * WHETHER A WRITE REPLACES THE INSTRUCTION ITS SIGNATURE NAMES (Marko, 2026-12-21: "twice?rng=int&dom=int -> 1
         * ... that should delete twice?rng=int&dom=int and then write 1 to twice"): an obj that is no call keeps no
         * dom, rng or args ({@link #key(fURI, Obj, String...)}), so what the signature names is deleted, at the key a
         * delete there has, before the obj is written at its bare name.
         *
         * @param address the address written
         * @param obj     the obj written there
         * @return whether the address names a signature the obj does not keep
         */
        public static boolean replacesSignature(final fURI address, final Obj obj) {
            return !obj.isCall() && (address.hasDom() || address.hasRng());
        }

        /**
         * THE KEY A READ LOOKS UP: every part of a name a write may keep ({@link #key(fURI, Obj, String...)}), a poly
         * bracket and an instruction's dom, rng and args, as a read does not know the obj it finds. Any other query names
         * nothing stored.
         *
         * @param address the address read
         * @return the address a store reads
         */
        public static fURI key(final fURI address) {
            return address.qLess(Tokens.DOM, Tokens.RNG);
        }

        /**
         * A RAW READER OF A LOCATION'S ADDRESSES over its store ({@link #stored}): the store answers at the key, and each
         * answer is read back as the address its key stands for, the location's own key and the data after it, its
         * query kept (an instruction's dom and rng are part of its key, {@link #key(fURI, Obj, String...)}), so a space
         * keeps its type and its outward form. The store is the location's alone (a child's addresses are its own
         * space's, routed) and holds its data alone (a part is read and written where it is mounted, MachineSpace), so
         * whatever follows the location's key is data. A pattern keeps only what it matches as an address. An address
         * that names no location is the store's as it stands, and a pattern there lists no located key.
         */
        public static Function<fURI, Iterator<IdObj>> directReaderWrapper(final Function<fURI, Iterator<IdObj>> reader, final fURI location) {
            final List<String> own = stored(location).path();
            return vid -> {
                final fURI key = stored(vid);
                if (key == vid)
                    return !vid.hasPattern() ? reader.apply(vid) : IteratorUtil.stream(reader.apply(vid))
                            .filter(id -> id.furi().path().size() < 2 || !"::".equals(id.furi().path().get(1)))
                            .iterator();
                return IteratorUtil.stream(reader.apply(key))
                        .map(id -> {
                            final List<String> segments = id.furi().path();
                            if (segments.size() < own.size() || !segments.subList(0, own.size()).equals(own))
                                return id;
                            final List<String> data = segments.subList(own.size(), segments.size());
                            return IdObj.of(id.furi().path(data.isEmpty() ? List.of() : Stream.concat(Stream.of(""), data.stream()).toList())
                                    .machine(location.machine()), id.obj());
                        })
                        .filter(id -> !vid.hasPattern() || id.furi().test(vid))
                        .iterator();
            };
        }

        /**
         * A RAW WRITER OF LOCATED ADDRESSES over a store's own, at the key {@link #directReaderWrapper} reads back.
         */
        public static BiFunction<fURI, Obj, Obj> directWriterWrapper(final BiFunction<fURI, Obj, Obj> writer) {
            return (vid, obj) -> writer.apply(stored(vid), obj);
        }

        /**
         * A STORED OBJ HAS NO VID (Marko, 2026-12-05: "vids are not store with an obj (nor internal to a poly's objs). The
         * @ vid stamping is stripped (one write) and added (on read) at the Space.read/write boundary"): what a store keeps
         * of a written obj, with no vid at any level, its own, its members', a rec's keys and a rel's ends. A vid is how a
         * writer says where an obj is going, never what is kept there, so the writer's obj is left as it is (an anchor
         * goes on writing back through it) and the store keeps a copy. Data that carries no vid is answered itself,
         * copied nowhere. Only {@link #PLAIN} data is stripped: a live obj, a call or a type is stored as itself.
         */
        public static Obj strip(final Obj obj) {
            if (!addressed(obj))
                return obj;
            if (obj.isObjs())
                return objs(obj.stream().map(Helper::strip).toList());
            if (obj.isRec()) {
                // keys that differ only by a vid are one key once stripped, and their values add (a key's bag)
                final Map<Obj, Obj> container = new LinkedHashMap<>();
                obj.recValue().forEach((key, value) -> container.merge(strip(key), strip(value), (a, b) -> objs(a, b)));
                return obj.clone().self(container, obj.tid(), null);
            }
            if (obj.isLst())
                return obj.clone().self(obj.lstValue().stream().map(Helper::strip).collect(Collectors.toCollection(ArrayList::new)), obj.tid(), null);
            if (obj.isRel())
                return obj.clone().self(Tuple.Pair.with(strip(obj.relValue().get0()), strip(obj.relValue().get1())), obj.tid(), null);
            return obj.clone().selfVID(null);
        }

        /**
         * whether a vid lies anywhere in an obj's plain data: {@link #strip} copies nothing otherwise
         */
        private static boolean addressed(final Obj obj) {
            if (!plain(obj))
                return false;
            if (null != obj.vid())
                return true;
            if (obj.isObjs())
                return obj.stream().anyMatch(Helper::addressed);
            if (obj.isRec())
                return obj.recValue().entrySet().stream().anyMatch(entry -> addressed(entry.getKey()) || addressed(entry.getValue()));
            if (obj.isLst())
                return obj.lstValue().stream().anyMatch(Helper::addressed);
            return obj.isRel() && (addressed(obj.relValue().get0()) || addressed(obj.relValue().get1()));
        }

        /**
         * A READ ANCHORS WHERE IT READ (Marko, 2026-12-05: "Spaces always communicate the stamped obj"): a copy of
         * what the store holds, carrying the address it was read at, so {@code *} detaches the copy and {@code @}
         * anchors mutations to it. The stored obj is never anchored in place. An answer that names itself already is
         * answered as it is: a live obj, a call or a type ({@link #PLAIN}), an element a store built at its own address (a
         * graph's vertex), the referent an {@code !@} fired. A live obj is never copied here, so a Java reader holds
         * the one object stored there. A BAG stored at one address is returned unanchored, a new bag of its members: a
         * member anchored at the bag's address wrote itself back over the whole bag, and a bag anchored whole wrote
         * itself back as the processor split it, so an anchored bag's mutation is left undefined (open, for Marko).
         */
        public static Obj anchorPlain(final Obj obj, final fURI address) {
            if (null != obj.vid() || !plain(obj))
                return obj;
            return obj.isObjs() ? objs(obj.stream().toList()) : obj.clone().selfVID(address);
        }

        /**
         * AN ANCHOR FOR MUTATIONS (Marko, 2026-12-05: "it's a way to maintain an anchor for mutations only"): what
         * {@code @} returns, carrying the address it was read at. An answer with no vid is an anchored copy, a live obj
         * one too, as {@code *} copies it, so a mutation through it writes back to the address. A bag is no anchor, as
         * {@link #anchorPlain} says, and its members keep whatever anchors they carry. What is not {@link #detachable}
         * is the ONE object stored there, returned as itself.
         */
        public static Obj anchorRead(final Obj obj, final fURI address) {
            if (null != obj.vid() || !detachable(obj))
                return obj;
            return obj.isObjs() ? objs(obj.stream().toList()) : obj.clone().selfVID(address);
        }

        /**
         * AN ANCHORED WALK STAYS ANCHORED (Marko, 2026-12-05: "@x>>a is a matter of meaning. The user is saying the thing
         * at x, return its a", and the {@code @} is kept on the rhs): a step {@code >>} takes into an anchored poly is
         * anchored at the poly's address extended by the step's key, so {@code @x>>a} is {@code @x/a} and a mutation
         * through the step writes back, while {@code *x>>a} steps into a detached copy and answers a value. A key names
         * one address below the poly when it is a plain relative path or a lst's slot, counted from the end when
         * negative: a key that is exactly its own path string (no scheme, authority, machine, query, span or point), with
         * no pattern, no branch ({@code {a,b}}, whose write would be received on every term), no trailing {@code /} and no
         * {@code ..}. Any other step answers as it is: the matches of a pattern or a type, a relation, the value at a key
         * that is no path. So does a step into a poly anchored at a q-proc's address ({@code /x?analq}, which
         * {@link fURI#qprocLess} drops), whose key below would be another address's q-proc, while an address query
         * ({@code /x?a=3}) stays on the step's address, as a write drops it. A traversal anchors only plain data
         * ({@link #PLAIN}), as a read anchors only plain data: a live obj, a store's own element among them (a graph's
         * vertex or edge, which names its own place), answers its steps as values, so a traversal's {@code >>name} never
         * writes into the store it traversals.
         */
        public static Obj anchorRead(final Obj step, final Obj poly, final Obj key) {
            if (null == poly.vid() || !poly.vid().equals(poly.vid().qprocLess()) || !plain(poly))
                return step;
            if (poly.isLst() && key.isInt())
                return anchorRead(step, poly.vid().extend((int) (key.intValue() < 0 ? poly.asLst().jvm().size() + key.intValue() : key.intValue())));
            final fURI path = key.isUri() ? key.uriValue() : null;
            return null != path && path.isRelative() && path.isNode() && !path.hasPattern() && !path.hasBranches()
                    && !path.segments().contains("..") && path.toString().equals(path.pathString())
                    ? anchorRead(step, poly.vid().extend(path)) : step;
        }

        /**
         * A DEREFERENCED VALUE IS A VALUE, NOT A PLACE: what {@code *} answers of a read (Marko, 2026-12-05: "* (from)
         * deletes the vid from the obj provided by the space"), each answer a copy with no anchor, one answer or many
         * alike. What is not {@link #detachable} is answered as itself.
         */
        public static Obj detach(final Obj read) {
            return detach(read, false);
        }

        /**
         * {@link #detach(Obj)}, where a stream the processor asked for ({@link #streamed}) is detached member by member,
         * as each is taken, and anything else is read whole
         */
        public static Obj detach(final Obj read, final boolean streamed) {
            if (streamed && read instanceof final LazyObjs stream)
                return stream.mapPreservingCount(Helper::detached);
            return objs(read.stream().map(Helper::detached).toList());
        }

        private static Obj detached(final Obj one) {
            return detachable(one) ? one.clone().selfVID(null) : one;
        }

        /**
         * whether the from() running is asked for a stream: bound true around the from() the processor runs
         * ({@link #streamed}), and false again around what that from() reads whole ({@link #whole})
         */
        private static final ScopedValue<Boolean> STREAMED = ScopedValue.newInstance();

        /**
         * A READ THE PROCESSOR TAKES AS IT COMES (2026-12-18): the swarm computer (BasicSwarmComputer) asks the from() it
         * runs for a stream, which that from() hands on as a stream ({@link #detach(Obj, boolean)}), so what follows
         * reads only what it takes: take(n) reads about n, as a stream reads a member ahead to tell its end. The ask is
         * that from()'s alone ({@link #whole}). A read nested in it (its argument's, a template's, a q-proc's, a program
         * the read starts) is read whole, as is a from() the swarm does not run (a Java caller's apply, the one-step *x,
         * a single computer's), as its caller may count it or traversal it more than once. Java's Machine.read answers a
         * stream as its source hands it over.
         */
        public static Obj streamed(final Supplier<Obj> run) {
            return ScopedValue.where(STREAMED, true).call(run::get);
        }

        /**
         * whether the from() running is asked for a stream ({@link #streamed})
         */
        public static boolean streaming() {
            return STREAMED.isBound() && STREAMED.get();
        }

        /**
         * what runs reads whole, asked for no stream: what a from() reads before its own read (its argument) and inside
         * it, so only the read of the from() the processor asked answers a stream ({@link #streamed})
         */
        public static <A> A whole(final Supplier<A> run) {
            return streaming() ? ScopedValue.where(STREAMED, false).call(run::get) : run.get();
        }

        /**
         * whether a read may copy an obj to detach it ({@code *}) or to anchor it ({@code @}): everything but a type, a
         * machine, an addressable (a space, a network, a listener) and a {@link NotDetachable} obj (a thread), each the
         * ONE object stored at its address. A copy of a thread shared its Java thread but not its rec, so a stop wrote
         * its state into the copy. A type is its name, and a nameless type checks nothing
         */
        public static boolean detachable(final Obj obj) {
            return !(obj.isType() || obj.isMachine() || obj.isAddressable() || obj instanceof NotDetachable);
        }

        /**
         * PLAIN DATA, whose vid only says where it was written: the value classes, the monos, the polys, a stream of them
         * and a fail. Anything else is named by its vid and stored as itself, never copied, and {@link #strip} and
         * {@link #anchorPlain} leave it alone. A live obj (a thread, a console, an executor, a space) is the ONE object stored
         * there, and a copy would split it from its own state ({@link #detachable} says why for {@code *}). A subclass
         * with Java state of its own is no value class.
         * <p>
         * A CALL is not plain data: an instruction's vid may be its binder name ({@code plus(2)@a}, Inst.Helper.name),
         * which a store must keep.
         * <p>
         * A TYPE IS NOT STRIPPED, though the rule holds for it in theory (Marko, 2026-12-05: "a type is specified such
         * that: tid is its refined parent's vid. vid is the type's id (name). Theoretically, the same algorithms works
         * ... But there may be some issues that creep up around coefficients. If so, its okay to ignore the rule for
         * types"). A type's vid is its name, and {@code MType.self} will not set it to null (a nameless type checks
         * nothing), so stripping a type could only store a same-named copy of it in its place; and a type named at a
         * coefficient variant ({@code nat{?*}}) must not be renamed by where it is read, the renaming MType's constructor
         * guards against. So a type is stored as itself, under its name.
         */
        private static final Set<Class<?>> PLAIN = Set.of(MBool.class, MBytes.class, MInt.class, MReal.class, MStr.class,
                MUri.class, MRec.class, MRecSingle.class, MLst.class, MRel.class, MObjs.class, MFail.class, MFail.MCaughtFail.class);

        /**
         * whether an obj is {@link #PLAIN} data, whose vid only says where it was written: what a store strips, a read
         * anchors and a wire renames ({@link Network.Helper#networkNormalize}). Any other obj is named by its vid.
         */
        public static boolean plain(final Obj obj) {
            return PLAIN.contains(obj.getClass());
        }

        public static void spaceCloseLog(final Obj source, final Space space) {
            if (space instanceof InstSet)
                source.logger().info("closed instset {{b}}%s", space.vid());
            else
                source.logger().info("closed space {{b}}%s {{g}}[{{c}}pattern: {{b}}%s{{g}}]", space.hasVID() ? space.vid() : "<no-vid>", space.pattern());
        }

        public static void spaceOpenLog(final Obj source, final Space space) {
            if (space instanceof InstSet)
                source.logger().info("opened inst set {{b}}%s", space.vid());
            else
                source.logger().info("opened space %s", space);
        }

        public static String spaceToString(final Space space) {
            return Obj.Helper.objToString(space);
        }

        public static int spaceHashCode(final Space space) {
            return Objects.hash(space.tid(), space.vid());
        }

        public static boolean spaceEquals(final Space space, final Object other) {
            if (!(other instanceof Space))
                return false;
            final Space that = (Space) other;
            if (!that.tid().equals(space.tid()))
                return false;
            // A space with no vid is not indexed by the Router -- a service's own bookkeeping memory, for itself,
            // unaddressed and ephemeral (qprocs lean on this heavily). Having no position, there is nothing to
            // compare it by, so the answer is identity. Requiring both vids to be non-null made this
            // non-reflexive: space.equals(space) was false for every vid-less space, silently breaking
            // Set/Map membership for exactly the spaces that have no other way to be identified.
            return null == space.vid() || null == that.vid() ? space == that : that.vid().equals(space.vid());
        }

        public static void noCloneWarning(final Space space) {
            space.logger().warn("the clone of a space is the space itself");
        }

        public static fURI routeToSpace(final fURI vid, Map<Uri, Obj> routes) {
            return null == vid ? null : routedToSpace(vid, routes).orElse(vid);
        }

        /**
         * A STORE'S PATH ROUTED OUT OF A SPACE, WITH THE SPACE'S OWN FALLBACK (2026-12-12): the path routed back out by
         * the route that covers it ({@link #routeToSpace(fURI, Map)}), as the space's reads name what they answer, else
         * below the pattern's literal head ({@link #head}), where a space keeps what no route maps (a graph's labels
         * below {@code /g/}, its routes mapping only V, E and its schema; a space mounted with no route). Built from the pattern
         * alone, a branch pattern stayed in the address: {@code /{bodies,laplace}/#} routed {@code [/ => <>]} put the
         * table laplace at {@code /{bodies,laplace}/laplace}, where its rows are read at {@code /laplace/…}
         */
        public static fURI routeToSpace(final Space space, final fURI path) {
            return routedToSpace(path, space.routes())
                    .orElseGet(() -> head(space.pattern()).extend(path).poly(path.poly()));
        }

        private static Optional<fURI> routedToSpace(final fURI vid, final Map<Uri, Obj> routes) {
            final Uri vidURI = uri(vid);
            // THE WAY BACK, matched the same way as the way in: a target is an ADDRESS, not a text prefix, and when two
            // targets both contain the vid the LONGER one owns it. String surgery got both wrong -- /srv/mcp captured
            // /srv/mcp-api and stripped it to "-api", and an earlier, shorter target swallowed a later, more specific
            // one purely because the rec listed it first.
            return routes.entrySet().stream()
                    .filter(e -> !e.getValue().isInst() && !e.getValue().isCode() && !copies(e.getValue()))
                    .map(e -> Map.entry(e.getValue().apply(vidURI).uriValue(), e.getKey()))
                    .filter(route -> vid.hasPrefix(route.getKey()))
                    .max(java.util.Comparator
                            .comparingInt((Map.Entry<fURI, Uri> route) -> route.getKey().pathLength())
                            .thenComparing(route -> route.getKey().toString()))
                    .map(route -> route.getValue().apply(vidURI).uriValue()
                            .extend(vid.removePrefix(route.getKey()).qLess()).q(vid.qMap()))
                    // the bracket goes back on as the query does: a type's bracket is part of its key (Helper.key)
                    .map(routed -> vid.hasPoly() ? routed.poly(vid.poly()) : routed);
        }

        public static fURI routeFromSpace(final fURI vid, Map<Uri, Obj> routes) {
            if (null == vid)
                return null;
            final Uri vidURI = uri(vid);
            // MOST SPECIFIC WINS: several keys can match one vid (`/` matches everything, `/mcp` matches /mcp/...), so
            // routing is a LONGEST-KEY match. findFirst() over the rec's iteration order made the outcome of a read depend
            // on which route the rec happened to list first: a catch-all registered before a specific route swallowed it,
            // and the same table could route differently after a rewrite reordered the rec. The key is resolved ONCE (its
            // apply may compute), the longest wins, and ties break by text so every run answers the same.
            // a route that is a call places its keys (places), and substitutes no prefix
            return routes.entrySet().stream()
                    .filter(e -> !e.getValue().isInst() && !e.getValue().isCode() && !copies(e.getValue()))
                    .map(e -> Map.entry(e.getKey().apply(vidURI).uriValue(), e.getValue()))
                    .filter(route -> vid.hasPrefix(route.getKey()))
                    .max(java.util.Comparator
                            .comparingInt((Map.Entry<fURI, Obj> route) -> route.getKey().pathLength())
                            .thenComparing(route -> route.getKey().toString()))
                    .map(route -> {
                        // When the scheme prefix is stripped (e.g. "db:" -> "") the remainder often starts with "/"
                        // ("/people/+"); extend() on an empty base preserves that leading slash as an empty first
                        // segment, which breaks isTablePath() and hasPattern().
                        final fURI remainder = vid.removePrefix(route.getKey());
                        final fURI routed = route.getValue().apply(vidURI).uriValue()
                                .extend(remainder.qLess()).q(vid.qMap());
                        // the bracket goes back on as the query does: a type's bracket is part of its key (Helper.key)
                        return vid.hasPoly() ? routed.poly(vid.poly()) : routed;
                    })
                    .orElse(vid);
        }

        /**
         * WHERE A ROUTE SENDS AN ACCESS (Marko, 2026-11-28; a prefix mapper, 2026-12-02): a route maps prefix/postfix =>
         * new_prefix/postfix, the same route mounted at every place, and its value names the new prefixes, a term at each
         * place ({@link #mapped}). THE VALUE RUNS ON THE ACCESS ({@link #routed}, Marko, 2026-12-17), as every obj is a
         * function. A ROUTE TO PLACES ({@link #copies}, {@code /data/a=><//{0,1}/data/a>}) answers itself, and keeps the
         * whole data set at every term. A ROUTE THAT IS A CALL ({@code /data/g=>hash(<//{0,1}/data/g>)}, or
         * {@code /data/g=>hash(<//{0,1}>) * /data/g}) places each KEYED address, below the prefix, at the term it answers
         * for the address's entry (the address one segment below the prefix, so an entry and the fields under it are placed
         * together), and the prefix itself, or a pattern below it, at every term it answers for the prefix's every entry
         * ({@code /data/g/+}), read one part each. A target is marked PLACED ({@code ?hop=0}) so its place serves it from
         * its own store. No target: no route covers the address, or the address is already placed.
         * <p>
         * Copies are written all and read one: a write reaches every term, and a read is served by one, this machine's
         * own copy when it is a place, read from its own store and never through the access point, else the first, as the sum
         * of the copies would count the set once per place. A call's parts are each read, and they sum to the whole.
         *
         * @param write whether the access writes, reaching every copy, or reads, served by one
         */
        public static List<fURI> places(final Map<Uri, Obj> routes, final fURI vid, final boolean write) {
            if ("0".equals(vid.q(Tokens.HOP)) || physical(vid))
                return List.of();
            return placing(routes, vid)
                    .map(route -> {
                        final fURI key = route.getKey().uriValue();
                        final boolean copied = copies(route.getValue());
                        final List<fURI> targets = routed(route, vid).map(prefix -> mapped(key, prefix, vid).q(Tokens.HOP, 0))
                                .map(target -> localPlace(target, copied))
                                .toList();
                        return !copied || write ? targets : List.of(targets.stream().filter(target -> !target.hasHost()).findFirst().orElse(targets.getFirst()));
                    })
                    .orElse(List.of());
        }

        /** Resolve a local authority at the space. Copied reads also prefer a local listener. */
        private static fURI localPlace(final fURI target, final boolean includeListener) {
            final fURI aligned = Machine.Helper.align(Machine.current(), target);
            if (!aligned.hasHost()) return aligned;
            return includeListener && Network.Helper.reachesSelf(aligned.origin()) ? target.localize() : target;
        }

        /**
         * THE PREFIXES A ROUTE ANSWERS FOR AN ACCESS (Marko, 2026-12-17: {@code route.at(incomingURI).apply() =>
         * routedUri}): its value run on the entry the access is placed by, the address one segment below the route's
         * prefix, its own key whatever is written below it ({@code /data/g/marko/} is marko's), or, for the prefix itself,
         * its every entry ({@code /data/g/+}), which a call answers with every place a key below the prefix is kept at, as
         * hash() answers a pattern. A route answers a uri, any code that does ({@code code?uri<=uri()}), and each of its
         * terms is a new prefix.
         */
        private static Stream<fURI> routed(final Map.Entry<Uri, Obj> route, final fURI vid) {
            final int depth = route.getKey().uriValue().segmentLength();
            final fURI entry = vid.segmentLength() > depth ? vid.qLess().head(depth + 1).asNode() : vid.qLess().extend("+");
            final Obj prefixes = route.getValue().apply(uri(fURI.Helper.literalTagPath(entry, false)));
            if (!prefixes.isUri())
                throw MTronException.of("the route %s => %s answers %s for %s, where a route answers the address of its places",
                        route.getKey(), route.getValue(), prefixes, entry);
            return prefixes.uriValue().branches().distinct();
        }

        /**
         * WHAT EACH PLACE IS WRITTEN (Marko, 2026-12-02: a route decides where a value is kept, never what it is): a write
         * replaces the value at its address, so each place is written its share of the value, whole and in the structure
         * written, replacing the part it held. A keyed address, or a set kept at one place, is written whole, and a copy
         * at every place is each place's whole, each its own clone. A set written at its address over several places is
         * split by its members' keys, a rec's entries by key and a bag's arrows, or a rel, by tail, each member at the
         * place its entry's address is placed, the address its key writes ({@link #placedKey}: a key that writes no one
         * address refuses the whole write), and a place with none is written noobj, which clears its old part. A value
         * with no keyed member (a number, noobj) and a pattern reach every place, each its own copy. No share: no route
         * places the address.
         * <p>
         * A KEYED VALUE WRITTEN AT ITS BRANCH IS A MERGE (resolveWrite), not a replacement: each place is written its keys
         * at its branch, and a place with none is not written, so it keeps what it holds.
         */
        public static Map<fURI, Obj> shares(final Map<Uri, Obj> routes, final fURI vid, final Obj obj) {
            final List<fURI> targets = places(routes, vid, true);
            final Map<fURI, Obj> shares = new LinkedHashMap<>();
            // a keyed value written at its branch is laid out there at each place, a merge (resolveWrite)
            final boolean merges = vid.isBranch() && keyed(obj);
            final UnaryOperator<fURI> written = target -> merges ? target.qLess().asBranch().q(target.qMap()) : target;
            final List<Obj> members = obj.isRec() ? obj.asRec().elements().map(Obj.class::cast).toList() : obj.stream().toList();
            if (targets.size() < 2 || vid.hasPattern() || placing(routes, vid).map(route -> copies(route.getValue())).orElse(false)
                    || members.isEmpty() || !members.stream().allMatch(Obj::isRel)) {
                targets.forEach(target -> shares.put(written.apply(target), targets.size() < 2 || obj.isNoObj() ? obj : Obj.Helper.deepClone(obj)));
                return shares;
            }
            // EVERY KEY IS WRITTEN BEFORE ANY IS PLACED, so a key that names no address refuses the whole write, and no
            // place is written a part of it
            final List<fURI> keys = members.stream().map(member -> placedKey(member.asRel().first(), vid)).toList();
            final Map<fURI, List<Obj>> placed = new LinkedHashMap<>();
            targets.forEach(target -> placed.put(target.qLess(), new ArrayList<>()));
            for (int i = 0; i < members.size(); i++) {
                final fURI key = keys.get(i);
                placed.computeIfAbsent(places(routes, vid.extend(key), true).getFirst().qLess().retract(key.segmentLength()),
                        at -> new ArrayList<>()).add(members.get(i));
            }
            // ... THE MEMBERS ARE WRITTEN IN GROUPS (Marko, 2026-12-17), each place its members in one write, at the place
            // the route answers for their keys, and a merge leaves a place it writes no key to as it is
            final Map<String, String> q = targets.getFirst().qMap();
            placed.forEach((at, share) -> {
                if (!merges || !share.isEmpty())
                    shares.put(written.apply(at.q(q)), share.isEmpty() ? noobj() : obj.isRec() ? rec(share.stream().map(Obj::asRel)) : objs(share));
            });
            return shares;
        }

        /**
         * AN ADDRESS AT ITS NEW PREFIX: the route's term, its wildcards bound to the segments the key's wildcards matched,
         * in order, extended by the address below the key ({@code /data/+=>…<//1/data/+>} maps /data/g/marko to
         * //1/data/g/marko). AN ADDRESS WITH A NAMESPACE PREFIX OF ITS OWN IS WRITTEN WHOLE AT ITS LOCATION (Marko,
         * 2026-12-01, whole; ruling 23, 2026-12-21, as a relative uri): a machine keeps g:V/1 under its prefix, not under
         * a path, so the address is the location's relative uri //1:::g:V/1 ({@link fURI#location(fURI)}), which //1
         * reads as its spaces bind g:.
         */
        private static fURI mapped(final fURI key, final fURI prefix, final fURI vid) {
            if (null != vid.scheme() && !vid.hasHost())
                return vid.location(prefix).p(prefix.p().mult(vid.p()));
            // A TERM NAMES THE PATH AT ITS PLACE (Marko, 2026-12-03): a term with no path for a key with one throws the key's
            // path away, so /data/g => hash(<//{0,1}>) wrote the set at each place's root, and shipped there as a query-only
            // uri. Refused here, where the route maps, naming the route and the term it means
            if (0 == prefix.segmentLength() && 0 < key.segmentLength())
                throw MTronException.of("the route %s => %s names no path at %s, so %s would be written at its root: name the path, %s => %s",
                        key, prefix, prefix.origin(), vid.qLess(), key, prefix.origin().extend(key.asRelative()));
            final List<String> keyed = key.segments();
            final Iterator<String> matched = IntStream.range(0, keyed.size()).filter(i -> "+".equals(keyed.get(i)))
                    .mapToObj(i -> vid.segments().get(i)).iterator();
            fURI mapped = prefix.origin();
            for (final String segment : prefix.segments())
                mapped = mapped.extend("+".equals(segment) && matched.hasNext() ? matched.next() : segment);
            final fURI tail = vid.qLess().pretract(keyed.size()).asRelative();
            return (tail.isEmpty() ? mapped : mapped.extend(tail)).q(vid.qMap());
        }

        /** Address a logical value at a bare location, keeping a namespace prefix such as {@code g:} (//1:::g:V/1). */
        public static fURI atPlace(final fURI place, final fURI logical) {
            return mapped(fURI.Singleton.empty(), place, logical);
        }

        /**
         * THE SHARE A PLACE HOLDS (Marko, 2026-12-01), the converse of {@link #places(Map, fURI, boolean)}: a placed read of a
         * call route's prefix, or of a pattern below it, keeps the entries the call places at this machine, those whose
         * place reaches itself (Δ_self). A store may hold more than its share, as every peer that loads the whole graph
         * does, and a store holding only its share keeps every entry. An entry's key is its own address, as the anchor
         * every space read puts on its answers ({@link #anchorPlain}) and a graph element carry it, or the read's head
         * extended by the key of the relation it is, as a read postfixed with / answers {@code k => v} ({@link #head}).
         * A keyed placed read is its key's place's, and an obj no keyed address names is kept whole: a whole rec at the
         * prefix, or a bare value a source other than a space answers.
         */
        public static Obj share(final Map<Uri, Obj> routes, final fURI vid, final Obj read) {
            return placing(routes, vid)
                    .map(route -> {
                        // a copy at every place is each place's whole
                        if (copies(route.getValue()))
                            return read;
                        final int depth = route.getKey().uriValue().segmentLength();
                        if (vid.segmentLength() > depth && !vid.qLess().head(depth + 1).hasPattern())
                            return read;
                        final Map<fURI, Boolean> here = new HashMap<>();
                        final fURI head = head(vid);
                        return objs(read.stream().filter(entry -> {
                            final fURI key = entry.hasVID() ? entry.vid()
                                    : entry.isRel() && entry.asRel().first().isUri() ? head.extend(entry.asRel().first().uriValue()) : null;
                            return null == key || key.segmentLength() <= depth
                                    || here.computeIfAbsent(route.getValue().apply(uri(fURI.Helper.literalTagPath(key.qLess().head(depth + 1), false))).uriValue(),
                                    place -> !localPlace(place.q(Tokens.HOP, 0), true).hasHost());
                        }).toList());
                    })
                    .orElse(read);
        }

        /**
         * THE ROUTE THAT PLACES AN ADDRESS: the longest call route or route to places ({@link #copies}) whose prefix holds
         * it, a pattern at the prefix's own depth or above it (/data/+, /#) excepted, as that lists the store, as any read
         * does. At one depth a literal prefix is more specific than a pattern, so /data/a places its set past /data/+.
         */
        private static Optional<Map.Entry<Uri, Obj>> placing(final Map<Uri, Obj> routes, final fURI vid) {
            return routes.entrySet().stream()
                    .filter(route -> route.getValue().isInst() || route.getValue().isCode() || copies(route.getValue()))
                    .filter(route -> vid.hasPrefix(route.getKey().uriValue()) && !vid.head(route.getKey().uriValue().segmentLength()).hasPattern())
                    .max(Comparator.comparingInt((Map.Entry<Uri, Obj> route) -> route.getKey().uriValue().segmentLength())
                            .thenComparing(route -> !route.getKey().uriValue().hasPattern()));
        }

        /**
         * A ROUTE TO PLACES (Marko, 2026-12-02): an address naming machines, every term with a host and a machine's
         * scheme ({@code /data/a=><//{0,1}/data/a>}), keeps the whole data set below its prefix at each place it names,
         * where a call places each key at the one place it answers. It substitutes no prefix: mapped at the access point, a read
         * would answer the sum of the copies.
         */
        private static boolean copies(final Obj route) {
            return route.isUri() && (route.uriValue().hasBranches() ? route.uriValue().branches() : Stream.of(route.uriValue()))
                    .allMatch(term -> term.hasHost() && (null == term.scheme() || null != Signatures.connectorOf(term.scheme())));
        }

        /**
         * A physical access addresses the store at the named location. Unlike a placed read
         * ({@code ?hop=0}), a physical scan includes keys assigned to other locations.
         * Only a route that assigns keys to locations consumes {@code d=p}. Other spaces keep their query.
         */
        private static boolean physical(final fURI address) {
            return address.hasQ() && "p".equals(address.q("d"));
        }

        static boolean physical(final AbstractSpace<?> space, final fURI address) {
            return physical(address) && space.jvm().containsKey(AbstractSpace.ROUTE_KEY) && placing(space.routes(), address).isPresent();
        }

        /**
         * THE CALL THAT PLACES AN ADDRESS (Marko, 2026-11-30), asked of the space that holds it here: the placement a
         * planner sends an obj by, to where its key lives (law_parts); noobj when no function route places it.
         */
        public static Obj placement(final fURI address) {
            if (physical(address)) return noobj();
            // a route is the address's, not its point's (places)
            final fURI at = address.p().isOne() ? address : address.p(cInt.ONE());
            return at.firstTag() == null && Machine.current().memory().getSpaceFor(at) instanceof AbstractSpace<?> routed
                    ? placing(routed.routes(), at).map(Map.Entry::getValue).orElse(noobj()) : noobj();
        }

        /** The same weighted rendezvous choice for a routed key and for a reader assigned before parsing. */
        public static fURI hash(final String key, final List<Map.Entry<fURI, Long>> places) {
            return places.stream().max(Comparator.comparingDouble(place -> {
                final fURI address = place.getKey();
                final long sample = Hashing.murmur3_128().newHasher().putString(key, StandardCharsets.UTF_8)
                        .putString((address.hasHost() ? address.origin() : address).toString(), StandardCharsets.UTF_8)
                        .hash().asLong() >>> 11;
                return place.getValue() / -Math.log((sample + 0.5) / 0x1p53);
            })).map(Map.Entry::getKey).orElseThrow(() ->
                    MTronException.of("hash answers one of its places, and was given none: %s", places));
        }

        /**
         * THE PLACES A HASH DEALS OVER, EACH WITH ITS WEIGHT (Marko, 2026-11-28: a lst weighs each place by its count): a
         * sum's terms weigh one, and a lst's entries their counts. hash() deals by them, and law_parts reads two routes'
         * calls by them to tell whether the two place a key alike
         */
        public static List<Map.Entry<fURI, Long>> weighted(final Obj places) {
            return places.isLst()
                    ? places.asLst().lstValue().stream().map(place -> Map.entry(place.uriValue(), null == place.c().min() ? 0L : place.c().min())).toList()
                    : (places.uriValue().hasBranches() ? places.uriValue().branches() : Stream.of(places.uriValue())).map(place -> Map.entry(place, 1L)).toList();
        }

        /**
         * THE ADDRESS AS SHIPPED (Marko, 2026-11-28): the same route is mounted at every place, so a sender asks its own
         * space whether a function route places this address. One it places names its place, and reads that place's
         * part wherever the place is: it ships already placed ({@code ?hop=0}), so the place serves it from its own
         * store rather than routing it again. Any other address, a component's or one a space substitutes by an address,
         * ships as it is. Both access points to a peer ship through here: the run-time dispatch ({@link Network#read},
         * {@link Network#write}) and a literal address bound at compile time ({@code Network.Helper.atPeer}).
         */
        public static fURI placed(final fURI address) {
            if (null != address.q(Tokens.HOP))
                return address;
            return places(address.localize()).isEmpty() ? address : address.q(Tokens.HOP, "0");
        }

        /**
         * THE PARTS OF A PLACED DATA SET (Marko, 2026-11-30): where a function route sends an access of this one
         * address ({@link #places(Map, fURI, boolean)}), asked of the space that holds the address here, as the same route is
         * mounted at every place. Each part is a place times the address, marked placed; none when no function route
         * covers it. A branch or a template is no one address: split it, or resolve it, first.
         */
        public static List<fURI> places(final fURI address) {
            return places(address, false);
        }

        /** The physical targets of a routed read or write at this logical address. */
        public static List<fURI> places(final fURI address, final boolean write) {
            // Each leg of a projection is routed when read. Hashing the label as data fixes the whole traversal to one peer.
            if (null != address.firstTag())
                return List.of();
            // A PLACE IS THE ADDRESS'S, NOT ITS POINT'S: the address is placed at one copy and each part keeps the point,
            // so a counted read's parts count as it does (folded)
            final cInt point = address.p();
            if (!point.isOne())
                return places(address.p(cInt.ONE()), write).stream().map(part -> part.p(point)).toList();
            // a space with no route places nothing, and is asked nothing more (AbstractSpace.read's guard)
            return Machine.current().memory().getSpaceFor(address) instanceof AbstractSpace<?> routed
                    && routed.jvm().containsKey(AbstractSpace.ROUTE_KEY) ? places(routed.routes(), address, write) : List.of();
        }

        /**
         * A PLACE NO MACHINE SERVES IS A REFUSAL, never an access of nothing: the access point reads an address no machine
         * answers as noobj, so a key sent there would be dropped without a word. A placed access must reach its place
         * (this machine, or a peer it can eval through), and answers its target when it does.
         */
        public static fURI reach(final fURI target) {
            final Machine machine = Machine.current();
            final fURI origin = Machine.Helper.align(machine, target).origin();
            if (null != origin.host() && !Network.Helper.reachesSelf(origin) && !Network.Helper.reachable(machine, origin))
                throw Network.Helper.unreachable(machine, target, origin);
            return target;
        }

        public static Obj resolveApply(final Space space, final Obj rhs) {
            if (rhs.isCode()) {
                return Machine.current().processor().apply(rhs.asCode()).apply();
            } else if (rhs.isInst()) {
                return rhs.<Inst>as().apply();
            } else {
                return rhs;
            }
        }

        public static Tuple.Pair<String, String> extractRewrite(final Map<Obj, Obj> config) {
            final String prefix = config.containsKey(uri(Tokens.REWRITE)) ? config.get(uri(Tokens.REWRITE)).asRel().first().uriValue().toString() : "";
            final String prepend = config.containsKey(uri(Tokens.REWRITE)) ? config.get(uri(Tokens.REWRITE)).asRel().second().uriValue().toString() : "";
            return Tuple.Pair.with(prefix, prepend);
        }


        public static List<IdObj> unrollPoly(final fURI polyvid, final Poly<?, ?> poly, final fURI pattern) {
            final List<IdObj> results = new ArrayList<>();
            if (!pattern.hasPattern()) {
                final Obj value = poly.at(pattern.removePrefix(polyvid));
                if (!value.isNoObj()) {
                    results.add(IdObj.of(pattern, value));
                }
            }
            if (results.isEmpty()) {
                poly.indexedStream()
                        .filter(r -> null != r.jvm().get1())          // a slot's value can be absent (noobj);
                        .forEach(r -> {
                            final fURI slot = keyPath(r.jvm().get0());
                            final fURI key = slot.hasScheme() ? polyvid.extend(slot.toString()) : polyvid.extend(slot);
                            if (key.matches(pattern))
                                results.add(IdObj.of(key, r.jvm().get1()));
                            // A key is data below the holder, even when its written form is itself a schemed uri.
                            else if (r.jvm().get1().isPolyStruct() && reachesBelow(key, pattern))
                                results.addAll(unrollPoly(key, r.jvm().get1().as(), pattern));
                        });
            }
            //poly.logger().error("unrolled poly %s %s %s => %s", polyvid, pattern, poly, results);
            return results;
        }

        /**
         * whether a pattern can match an address below this one, so what is stored here is unrolled for it: # reaches
         * every level, and any other pattern the levels it writes, below an address its head matches. A store reads a
         * row's value only when it must (Space.IdObj#lazy): a row the pattern matches whole is not opened to look inside.
         */
        public static boolean reachesBelow(final fURI address, final fURI pattern) {
            return pattern.hasPattern("#") || (address.segmentLength() < pattern.segmentLength()
                    && address.matches(pattern.asNode().head(address.segmentLength())));
        }

        /**
         * READ, WITH WHAT A READ MEANS — derived once, here, for every space. A space's {@code directReader} answers only
         * what is explicitly in its store: an exact address its stored value, a pattern the stored entries it matches
         * (Marko, 2026-11-19). Everything else follows from Space's law, that every layout of the same data reads alike
         * (docs/website/adoc/uri.adoc; {@code AbstractSpaceTest#testReadsAreInvariantUnderFactorization}):
         * <ul>
         *     <li>an address answers what is stored at it, else what the nearest stored poly above it holds there, else —
         *     an interior address — its whole subtree, nested from the entries stored below it;</li>
         *     <li>a {@code +} step traversals the logical tree one level: a held poly's keys, and the addresses the entries
         *     stored below lie under;</li>
         *     <li>{@code #} answers the leaves, each at its full flattened uri (a poly is structure, not data), and a
         *     value that is no poly beside what lies below its address;</li>
         *     <li>a trailing {@code /} reads arrows below a head, each keyed by its path RELATIVE TO THE HEAD (Marko,
         *     2026-12-05, replacing 2026-11-10's {@code x/} is {@code x => *x}): {@code x/} reads x's children as
         *     {@code x/+/} does ({@code x/a/ -> [b=>1]} then {@code *x/a/} is {@code b=>1}), and a pattern's matches are
         *     keyed below its literal head ({@code *x/+/} is {@code a=>*x/a}). So a branch read is what a branch write
         *     takes: {@code x/ -> *x/} writes x as it is;</li>
         *     <li>every answer is anchored ({@link #anchorPlain}) at the address it was found at: what a space
         *     writes through {@link #strip} keeps no vid.</li>
         * </ul>
         */
        public static Obj resolveRead(final Space space, final fURI requested) {
            return resolveRead(requested, space.directReader());
        }

        /** Read the portion of a path held by this particular value, including its relative branch keys. */
        public static Obj readHeld(final fURI requested, final fURI address, final Obj held) {
            return resolveRead(requested, at -> at.qLess().equals(address)
                    ? IdObj.of(at, held).iterator() : Collections.emptyIterator());
        }

        private static Obj resolveRead(final fURI requested, final Function<fURI, Iterator<IdObj>> directReader) {
            final fURI pattern = fURI.Helper.literalTagPath(requested, false);
            final Stream<IdObj> found;
            if (hasOpenSpan(pattern)) {
                final Function<fURI, Iterator<IdObj>> reader = spanReader(pattern, directReader);
                found = spanPatterns(pattern, reader).stream().flatMap(arm -> readEntries(arm, reader).stream());
            } else found = readEntries(pattern, directReader).stream();
            // each answer is ANCHORED at the address it was found at (anchorPlain): a copy, so the store keeps no vid
            if (!pattern.isBranch())
                return objs(found.map(id -> anchorPlain(id.obj().autoResolve(id.obj()), fURI.Helper.literalTagPath(id.furi(), true))).toList());
            // ... and a branch read answers arrows, each keyed by its path below the pattern's literal head, the obj
            // inside each as stored (a poly's ends carry no vid): @ anchors each end it takes out of one at the head
            // extended by its key
            final fURI head = head(pattern);
            return objs(found.map(id -> rel(uri(fURI.Helper.literalTagPath(rest(head, id.furi()), true)), id.obj())));
        }

        private static List<IdObj> readEntries(final fURI pattern, final Function<fURI, Iterator<IdObj>> directReader) {
            // a dot segment is no level of the tree (test:. is test:): the traversal compares segments literally
            final fURI asked = pattern.asNode().resolve();
            // a trailing / on an address reads its children, as its + does
            final fURI node = pattern.isBranch() && !asked.hasPattern() ? (0 == asked.segmentLength() ? root(pattern) : asked).extend("+") : asked;
            return !node.hasPattern()
                    ? Stream.of(IdObj.of(node, valueAt(node, directReader))).filter(id -> !id.obj().isNoObj()).toList()
                    // a wildcard only in the scheme, the host or the query is no step of the tree: the store's own matches
                    : node.segments().stream().noneMatch(step -> "+".equals(step) || "#".equals(step))
                    ? IteratorUtil.stream(directReader.apply(node)).filter(id -> !id.obj().isNoObj()).toList()
                    : node.hasPattern("#")
                    ? leaves(node, directReader)
                    : located(node, directReader).entrySet().stream()
                    .flatMap(at -> at.getValue().isEmpty()
                            ? Stream.of(IdObj.of(at.getKey(), valueAt(at.getKey(), directReader)))
                            : at.getValue().stream().map(obj -> IdObj.of(at.getKey(), obj)))
                    .filter(id -> !id.obj().isNoObj())
                    .toList();
        }

        /** A linear arm keeps its labels separate from the address presented to a space. */
        private record ReadArm(fURI path, Map<Integer, Obj> labels, List<String> site) {
            static ReadArm of(final fURI term) {
                fURI path = term;
                final Map<Integer, Obj> labels = new LinkedHashMap<>();
                final fURI.SegmentTag first = term.firstTag();
                for (fURI.SegmentTag tag = first; tag != null; tag = path.firstTag()) {
                    labels.put(tag.index(), uri(tag.key()));
                    final List<String> steps = new ArrayList<>(path.path());
                    steps.set(tag.index(), tag.segment());
                    path = path.path(steps);
                }
                return new ReadArm(path, labels, first == null ? List.of(term.asNode().name())
                        : term.path().subList(first.index(), term.path().size()));
            }
        }

        /** The storage path of a single read arm, with its binding labels removed. */
        public static fURI readArmPath(final fURI term) {
            return ReadArm.of(term).path();
        }

        // A shared address identifies a fork. Its concrete address AND its member distinguish two
        // wildcards with equal values and two stream members stored at the same address.
        private record Fork(Set<List<String>> continuations) {}
        private record ProjectionStep(Obj key, boolean label) {}
        private record TraversalState(Obj subject, List<ProjectionStep> steps, Map<Object, Obj> bindings,
                                 fURI listedPrefix, cInt point) {}
        private record Traversal(Obj subject, Map<Object, Obj> bindings, Obj result) {}

        /**
         * A READ'S COPIES ARE ITS ADDRESS'S POINT (Marko, 2026-12-11: in {@code {2}<{3}a/b/c{4}>{5}}, {2} and {4} are
         * both points): {@code uri} with its copies folded into every term's point, {@code {2}<a/{{3}b,c}>} as
         * {@code <a/{{6}b,{2}c}>}, the same read (the processor counts both: Processor.Helper.read). The parser folds a
         * read's argument as it lays it, so whatever re-addresses the read (a planner's lanes, a peer) carries its count
         * in the address it already carries. A named read (its arms are joined, not summed), a term whose point is no
         * exact count, a template, or a count that is no exact one keeps the copies on the uri, where the processor
         * counts them, and the planner reads such a uri at home.
         */
        public static Obj folded(final Obj uri) {
            final cInt copies = uri.c();
            if (!uri.isUri() || copies.isOne() || !copies.isExact() || null == copies.min() || copies.isVariable())
                return uri;
            final fURI address = uri.uriValue();
            if (address.hasTemplates()) return uri;
            final List<fURI> terms = address.hasBranches() ? address.branches().toList() : List.of(address);
            // a named read's arms are joined, not summed, so a count folded into each arm would multiply on the join:
            // its copies stay on the uri, counted once on what the traversals answer
            if (terms.stream().anyMatch(term -> null != term.firstTag()
                    || !term.p().isExact() || null == term.p().min() || term.p().isVariable()))
                return uri;
            return uri(fURI.Helper.sum(terms.stream().map(term -> term.p(term.p().mult(copies)))));
        }

        /** Read named arms as traversals. Labels in series nest; sibling labels share their subject's rec. */
        public static Obj readPaths(final fURI uri, final Function<fURI, Obj> reader) {
            final List<fURI> terms = uri.hasBranches() ? uri.branches().toList() : List.of(uri);
            if (terms.stream().noneMatch(t -> t.firstTag() != null))
                return objs(terms.stream().flatMap(t -> reader.apply(t).stream()));
            final List<ReadArm> arms = terms.stream().map(ReadArm::of).toList();
            final List<List<String>> paths = arms.stream().map(a -> a.path.asNode().path()).toList();
            final boolean samePlace = arms.stream().map(a -> a.path.path(List.of()).p(cInt.ONE())).distinct().count() == 1;
            final int common = samePlace ? fURI.Helper.sharedPrefix(paths) : 0;
            final List<String> first = paths.getFirst();
            final int hops = fURI.Helper.hopsEnd(first);
            int subject = -1;
            for (int i = hops; i < common; i++) {
                if (first.get(i).isEmpty()) continue;
                if ("+".equals(first.get(i)) || "#".equals(first.get(i))) {
                    subject = i;
                    break;
                }
                final int step = i;
                if (arms.stream().anyMatch(a -> a.labels.containsKey(step) || step + 1 == a.path.asNode().path().size()))
                    break;
                subject = i;
            }

            // Arms with the same binding site are alternatives. For distinct sites every arm must
            // have a compatible example; an unlabelled endpoint name is never an equality constraint.
            final Set<List<String>> required = arms.stream().map(ReadArm::site).collect(Collectors.toSet());
            final Map<Obj, Map<List<String>, List<Traversal>>> groups = new LinkedHashMap<>();
            // One read of a shared head, including remote listings and auto references, per query.
            final Map<fURI, Obj> reads = new HashMap<>();
            final Function<fURI, Obj> source = arms.size() == 1 ? reader : address -> reads.computeIfAbsent(address, reader);
            final Map<fURI, Set<List<String>>> shared = new HashMap<>();
            for (int i = 0; i < arms.size(); i++) {
                final ReadArm arm = arms.get(i);
                for (int j = 0; j < i; j++) {
                    final ReadArm other = arms.get(j);
                    if (!arm.path.origin().equals(other.path.origin()) || !arm.path.machine().equals(other.path.machine())) continue;
                    final int n = fURI.Helper.sharedPrefix(List.of(paths.get(i), paths.get(j)));
                    if (n <= fURI.Helper.hopsEnd(paths.get(i)) || paths.get(i).get(n - 1).isEmpty()) continue;
                    final fURI parent = arm.path.path(paths.get(i).subList(0, n)).p(cInt.ONE());
                    // The same fork may occur under alternatives: {m1,m3}/{time:A,depth:B}.
                    final Set<List<String>> suffixes = shared.computeIfAbsent(parent, ignored -> new HashSet<>());
                    suffixes.add(arm.path.path().subList(n, arm.path.path().size()));
                    suffixes.add(other.path.path().subList(n, other.path.path().size()));
                }
            }
            for (final ReadArm arm : arms) {
                final List<Traversal> hits = new ArrayList<>();
                final Map<Integer, Set<List<String>>> forks = new HashMap<>();
                final List<String> path = arm.path.asNode().path();
                for (int n = 1; n <= path.size(); n++) {
                    final Set<List<String>> suffixes = shared.get(arm.path.path(path.subList(0, n)).p(cInt.ONE()));
                    if (suffixes != null) forks.put(n - 1, suffixes);
                }
                final TraversalState initial = new TraversalState(null, List.of(), Map.of(), null, arm.path.p());
                traversalArm(arm, 0, arm.path, source, subject, forks, initial, hits);
                for (final Traversal hit : hits) {
                    if (hit.result.isFail()) return hit.result;
                    groups.computeIfAbsent(hit.subject, ignored -> new LinkedHashMap<>())
                            .computeIfAbsent(arm.site, ignored -> new ArrayList<>()).add(hit);
                }
            }
            final List<Obj> answers = new ArrayList<>();
            for (final Map<List<String>, List<Traversal>> group : groups.values()) {
                if (group.size() != required.size()) continue;
                final List<List<Traversal>> sites = List.copyOf(group.values());
                for (final List<Traversal> site : sites)
                    for (final Traversal hit : site)
                        if (compatible(sites, 0, site, hit.bindings))
                            answers.add(hit.result);
            }
            return Rel.Helper.sum(objs(answers));
        }

        private static boolean compatible(final List<List<Traversal>> sites, final int index,
                                          final List<Traversal> selected, final Map<Object, Obj> bindings) {
            if (index == sites.size()) return true;
            final List<Traversal> site = sites.get(index);
            if (site == selected) return compatible(sites, index + 1, selected, bindings);
            for (final Traversal hit : site) {
                if (hit.bindings.entrySet().stream().anyMatch(e -> bindings.containsKey(e.getKey()) && !bindings.get(e.getKey()).equals(e.getValue())))
                    continue;
                final Map<Object, Obj> joined = new HashMap<>(bindings);
                joined.putAll(hit.bindings);
                if (compatible(sites, index + 1, selected, joined)) return true;
            }
            return false;
        }

        private static void traversalArm(final ReadArm arm, final int start, final fURI remaining,
                                    final Function<fURI, Obj> reader, final int root, final Map<Integer, Set<List<String>>> forks,
                                    final TraversalState state, final List<Traversal> hits) {
            final List<String> path = arm.path.asNode().path();
            final int last = path.size() - 1;
            if (start == 0 && path.stream().skip(fURI.Helper.hopsEnd(path)).allMatch(String::isEmpty)) {
                reader.apply(remaining.p(cInt.ONE())).stream().filter(o -> !o.isNoObj()).forEach(value -> {
                    final Obj result = value.isFail() || value.isRel() ? value : rel(uri(remaining.p(cInt.ONE())), detach(value));
                    hits.add(new Traversal(null, state.bindings, Inst.Helper.pointed(result, state.point)));
                });
                return;
            }
            int stop = Math.max(start, fURI.Helper.hopsEnd(path));
            while (stop < last && (path.get(stop).isEmpty() || stop != root && !forks.containsKey(stop) &&
                    !arm.labels.containsKey(stop) && !"+".equals(path.get(stop)) && !"#".equals(path.get(stop))))
                stop++;
            final int end = stop;
            final boolean terminal = end == last;
            final boolean branch = terminal && arm.path.isBranch();
            final boolean wildcard = "+".equals(path.get(end)) || "#".equals(path.get(end));
            final fURI address = remaining.asNode().retract(last - end).p(cInt.ONE());
            final fURI at = terminal || !address.hasQ() ? address : address.hasQ(Tokens.HOP)
                    ? address.qLess().q(Tokens.HOP, address.q(Tokens.HOP)) : address.qLess();
            final boolean fixed = branch && state.listedPrefix != null && !wildcard;
            final fURI listing = (fixed ? at.retract(1).extend("+") : at).asBranch();
            final Obj found = reader.apply(wildcard || branch ? listing : at);
            if (found.isFail()) {
                hits.add(new Traversal(state.subject, state.bindings, found));
                return;
            }
            // A literal head may span separately mounted children. No stored parent is required to reach them.
            final boolean unstored = found.isNoObj() && !terminal && !wildcard && !arm.labels.containsKey(end);
            final List<Obj> entries;
            final boolean interiorHash = !terminal && "#".equals(path.get(end));
            if (interiorHash) {
                // A # listing supplies leaves. Its match before a suffix can be any interior prefix of
                // those leaves. Ask for each prefix once; the rest of the arm decides which ones match.
                final Set<fURI> prefixes = new LinkedHashSet<>();
                for (final Obj leaf : found.stream().toList()) {
                    if (leaf.isFail()) {
                        hits.add(new Traversal(state.subject, state.bindings, leaf));
                        return;
                    }
                    if (!leaf.isNoObj()) {
                        final fURI key = keyPath(leaf.asRel().first());
                        for (int n = 0; n <= key.segmentLength(); n++) prefixes.add(key.head(n).asRelative());
                    }
                }
                final fURI base = head(listing);
                entries = prefixes.stream().<Obj>map(prefix -> rel(uri(prefix), reader.apply(
                        (prefix.isEmpty() ? base : base.extend(prefix)).q(at.qMap())))).toList();
            } else {
                entries = unstored ? List.of(noobj()) : found.stream().filter(o -> !o.isNoObj()).toList();
            }
            final Set<Obj> sharedSlots = new HashSet<>();
            if (wildcard && !branch) {
                final Set<Obj> seen = new HashSet<>();
                entries.stream().filter(Obj::isRel).map(o -> o.asRel().first()).filter(k -> !seen.add(k)).forEach(sharedSlots::add);
            }
            for (final Obj entry : entries) {
                if (entry.isFail()) {
                    hits.add(new Traversal(state.subject, state.bindings, entry));
                    continue;
                }
                final Rel arrow = wildcard || branch ? entry.asRel() : null;
                final fURI relative = arrow == null ? null : keyPath(arrow.first());
                final fURI concrete = arrow == null ? at : (relative.isEmpty() ? head(listing) : head(listing).extend(relative)).q(at.qMap());
                if (fixed && !concrete.equals(at)) continue;
                final Obj key = wildcard && !relative.isEmpty() ? arrow.first() : uri(wildcard ? concrete.name() : path.get(end));
                final Obj head = end == root ? key : state.subject;
                final List<String> span = new ArrayList<>(path.subList(start, end));
                if (wildcard) span.addAll(keyPath(key).segments());
                else span.add(path.get(end));
                final fURI listed = state.listedPrefix != null ? state.listedPrefix.extend(fURI.Singleton.empty().path(span))
                        : wildcard ? keyPath(key) : null;
                // Only a shared storage slot requires a member-local traversal. A unique wildcard match resumes
                // through the reader so a more specific route below this subject still takes effect.
                final boolean sharedSlot = wildcard && sharedSlots.contains(key);
                final Obj read = branch ? arrow : sharedSlot || interiorHash ? arrow.second() : wildcard ? reader.apply(concrete) : entry;
                final List<Obj> members = unstored ? List.of(noobj()) : read.stream().toList();
                for (final Obj value : members) {
                    if (value.isFail()) {
                        hits.add(new Traversal(head, state.bindings, value));
                        continue;
                    }
                    final Obj unit = detach(value.p(cInt.ONE()));
                    final Map<Object, Obj> bound = new LinkedHashMap<>(state.bindings);
                    if (forks.containsKey(end) && !unstored) {
                        // A literal x/ lists children of x; a wildcard +/ lists the matched node itself.
                        final boolean children = branch && !wildcard && !fixed;
                        final Obj node = children ? reader.apply(at) : branch ? arrow.second() : unit;
                        bound.put(new Fork(forks.get(end)), rel(uri(children ? at : concrete), detach(node.p(1))));
                    }
                    final Obj label = arm.labels.get(end);
                    // a listing captures its arrow, keyed at the address it lists below an earlier match, and under a label
                    // that arrow is a rec of one key (nested rec::T throughout): +:B/ reads [B=>[mesa=>[temp=>18]]] and
                    // +/name:N/ reads [N=>[a/name=>'Sandy']], where an unlabeled listing still answers the rel
                    final Obj listedArrow = branch && state.listedPrefix != null ? arrow.p(1).asRel().first(uri(listed)) : unit;
                    final Obj captured = branch && !arm.labels.isEmpty()
                            ? single(listedArrow.asRel().firstDirect(), listedArrow.asRel().secondDirect()) : listedArrow;
                    if (label != null) {
                        final Obj prior = bound.putIfAbsent(label, captured);
                        if (prior != null && !prior.equals(captured)) continue;
                    }
                    final List<ProjectionStep> steps = new ArrayList<>(state.steps);
                    // The first label names its entire arm below the subject; subsequent labels nest at their step.
                    if (label != null && arm.labels.keySet().iterator().next() == end) steps.addFirst(new ProjectionStep(label, true));
                    for (int i = Math.max(start, root + 1); i < end; i++)
                        if (!path.get(i).isEmpty() && i >= fURI.Helper.hopsEnd(path)) steps.add(new ProjectionStep(uri(path.get(i)), false));
                    if (label != null && arm.labels.keySet().iterator().next() != end) steps.add(new ProjectionStep(label, true));
                    if (end > root && (!branch || !fixed && !wildcard)) {
                        if ("#".equals(path.get(end)) && relative.segmentLength() > 1)
                            relative.segments().forEach(segment -> steps.add(new ProjectionStep(uri(segment), false)));
                        else steps.add(new ProjectionStep(key, false));
                    }
                    final cInt weight = unstored ? state.point : state.point.mult(value.tid().p());
                    if (terminal) {
                        // A LABEL'S STEPS ARE A WALK OF RECS (Marko, 2026-12-19: "nested rec::T throughout"): the first
                        // label holds the arm below it, so a step under a label is a rec of one key, [T=>[temp=>18]],
                        // which is the address the label bound, [T/temp=>18], and the read's own answer stays the rel
                        // that yielded it, mesa=>[T=>[temp=>18]]
                        Obj result = captured;
                        for (final ProjectionStep step : steps.reversed())
                            result = step.label ? rec(step.key, result) : !arm.labels.isEmpty() ? single(step.key, result) : rel(step.key, result);
                        if (head != null) {
                            if (head.isUri() && head.uriValue().segmentLength() > 1)
                                for (final String segment : head.uriValue().segments().reversed()) result = rel(uri(segment), result);
                            else result = rel(head, result);
                        }
                        else if (!steps.isEmpty() && steps.getFirst().label)
                            result = result.asRec().elements().findFirst().orElseThrow();
                        hits.add(new Traversal(head, bound, Inst.Helper.pointed(result, weight)));
                        continue;
                    }
                    final fURI origin = value.vid() == null ? concrete : value.vid();
                    final List<String> next = new ArrayList<>(origin.path());
                    next.addAll(arm.path.path().subList(end + 1, arm.path.path().size()));
                    final fURI tail = origin.path(next).q(arm.path.qMap());
                    final boolean held = !unstored && (sharedSlot || !wildcard && entries.size() > 1 || members.size() > 1 || !value.tid().p().isOne())
                            && origin.qLess().equals(concrete.qLess());
                    final Function<fURI, Obj> below = held ? asked -> readHeld(asked, fURI.Helper.literalTagPath(origin.qLess(), false), unit) : reader;
                    traversalArm(arm, end + 1, tail, below, root, forks, new TraversalState(head, steps, bound, listed, weight), hits);
                }
            }
        }

        /**
         * THE HEAD A BRANCH READ KEYS ITS ARROWS BELOW (resolveRead): a pattern's literal prefix, before its first + or
         * #, and an address itself, as u/ reads u's children. A reader of a branch rebuilds an arrow's address as
         * {@code head(pattern).extend(arrow.first())}.
         *
         * @param pattern the address or pattern read
         * @return its head, the root when the pattern opens with a wildcard
         */
        public static fURI head(final fURI pattern) {
            final fURI node = pattern.qLess().asNode().resolve();
            final int literal = (int) node.segments().stream().takeWhile(step -> !"+".equals(step) && !"#".equals(step) && !fURI.Singleton.openSpan(step)).count();
            // the root is the pattern's: / as a node is the empty path, which extends to the relative +
            return 0 == literal ? root(pattern.qLess()) : node.head(literal);
        }

        /**
         * THE REST OF AN ADDRESS BELOW A HEAD, a bare relative path (no scheme, host or machine part), its query kept:
         * the key a branch read answers an arrow by, below the read's {@link #head}, and the path a poly held at the head
         * keys the address by. {@code head.extend(rest(head, address))} is the address again. The machine part is
         * cleared first: a part keeps no variable, so a relative path under one is refused.
         *
         * @param head    the address at or above
         * @param address the address
         * @return the path between them, empty when they are one
         */
        public static fURI rest(final fURI head, final fURI address) {
            return address.machine(List.of()).pretract(head.segmentLength()).asRelative().scheme(null).host(null);
        }

        /**
         * the addresses a pattern names in a space's logical tree: its literal head, then every child for a {@code +}
         * step, the one child for a literal step, and everything below for {@code #} — so it never names an address no
         * data lies at or below (uri.adoc: navigation never invents an address). A level is read as its listing needs:
         * the store's listing, and the poly held at the address.
         */
        public static List<fURI> addresses(final Space space, final fURI pattern) {
            return new ArrayList<>(located(pattern.asNode().resolve(), space.directReader()).keySet());
        }

        public static boolean hasOpenSpan(final fURI pattern) {
            return pattern.hasPattern() && pattern.path().stream().anyMatch(fURI.Singleton::openSpan);
        }

        static Obj writeSpan(final Space space, final fURI pattern, final Obj obj) {
            final List<fURI> arms = spanPatterns(pattern, spanReader(pattern, space.directReader()));
            for (final fURI arm : arms) {
                final Obj result = space.write(arm, obj);
                if (result.isFail()) return result;
            }
            return obj;
        }

        /** A flat store may list a direct child beside a deeper key whose intervening prefixes it does not store. */
        private static Function<fURI, Iterator<IdObj>> spanReader(final fURI pattern, final Function<fURI, Iterator<IdObj>> directReader) {
            final fURI base = head(pattern);
            final Map<fURI, Set<fURI>> interior = new HashMap<>();
            directReader.apply(base.extend(fURI.Singleton.ALL)).forEachRemaining(id -> {
                if (!id.furi().hasQ() && runsThrough(base, id.furi())) {
                    fURI parent = base;
                    for (int depth = base.segmentLength() + 1; depth < id.furi().segmentLength(); depth++) {
                        final fURI child = id.furi().head(depth);
                        interior.computeIfAbsent(parent.extend(fURI.Singleton.WILD_ONE), ignored -> new LinkedHashSet<>()).add(child);
                        parent = child;
                    }
                }
            });
            return at -> {
                final Iterator<IdObj> rows = directReader.apply(at);
                final Set<fURI> implicit = interior.get(at);
                return null == implicit ? rows : Stream.concat(IteratorUtil.stream(rows),
                        implicit.stream().map(child -> IdObj.of(child, noobj()))).iterator();
            };
        }

        /**
         * Expand an open segment span to the ordinary address patterns supported by this space. Zero copies
         * name the literal arm even when the prefix is absent. Another copy needs another child in the
         * repeated segment's frontier. Suffix matches do not determine whether that frontier can grow.
         * Collect the arms before dispatch so a write cannot add a depth to its own expansion.
         */
        private static List<fURI> spanPatterns(final fURI pattern, final Function<fURI, Iterator<IdObj>> directReader) {
            final List<String> path = pattern.path();
            for (int index = 0; index < path.size(); index++) {
                final String segment = path.get(index);
                if (!fURI.Singleton.openSpan(segment)) continue;
                final int brace = segment.lastIndexOf('{');
                final String atom = segment.substring(0, brace);
                final cInt span = cInt.of(segment.substring(brace + 1, segment.length() - 1));
                final List<String> prefix = new ArrayList<>(path.subList(0, index));
                final List<String> suffix = path.subList(index + 1, path.size());
                final fURI start = pattern.qLess().path(prefix);
                Set<fURI> frontier = located(start, directReader).keySet();
                final Set<Set<fURI>> levels = new HashSet<>();
                levels.add(frontier);
                final List<fURI> arms = new ArrayList<>();
                for (long depth = 0; ; depth++) {
                    final boolean forward = span.contains(cInt.of(depth));
                    final boolean converse = depth > 0 && span.contains(cInt.of(-depth));
                    if (forward || converse) {
                        final List<String> steps = new ArrayList<>(prefix);
                        steps.addAll(suffix);
                        final List<fURI> expanded = spanPatterns(pattern.path(steps), directReader);
                        arms.addAll(expanded);
                        if (forward && converse) arms.addAll(expanded);
                    }
                    final Set<fURI> next = new LinkedHashSet<>();
                    for (final fURI parent : frontier)
                        for (final fURI child : children(parent, directReader).keySet())
                            if ("+".equals(atom) || atom.equals(child.name())) next.add(child);
                    // A provider can return an address elsewhere. Once an entire level recurs it can discover no new level.
                    if (next.isEmpty() || !levels.add(next)) break;
                    frontier = next;
                    prefix.add(atom);
                }
                return arms;
            }
            return List.of(pattern);
        }

        /**
         * the addresses a pattern names, each with the objs the store's own listing answered there — none where nothing
         * was listed (an interior node, a step taken by name) and a read must derive it; several where a store lists
         * several at one address (a graph's traversal). A {@code +} step lists the level once and keeps the objs the
         * listing answered, so a {@code +} read looks up only what was not listed.
         */
        private static Map<fURI, List<Obj>> located(final fURI pattern, final Function<fURI, Iterator<IdObj>> directReader) {
            final List<String> steps = pattern.segments();
            final int literal = (int) steps.stream().takeWhile(step -> !"+".equals(step) && !"#".equals(step)).count();
            Map<fURI, List<Obj>> frontier = new LinkedHashMap<>();
            offer(frontier, 0 == literal ? root(pattern) : pattern.head(literal), List.of());
            for (final String step : steps.subList(literal, steps.size())) {
                final Map<fURI, List<Obj>> next = new LinkedHashMap<>();
                if ("#".equals(step)) {
                    // the frontier and every level below it, until a level lists nothing new
                    for (Map<fURI, List<Obj>> level = frontier; !level.isEmpty(); ) {
                        level.forEach((at, objs) -> offer(next, at, objs));
                        final Map<fURI, List<Obj>> below = new LinkedHashMap<>();
                        level.keySet().forEach(at -> children(at, directReader).forEach((child, objs) -> offer(below, child, objs)));
                        below.keySet().removeAll(next.keySet());
                        level = below;
                    }
                } else if ("+".equals(step))
                    frontier.keySet().forEach(at -> children(at, directReader).forEach((child, objs) -> offer(next, child, objs)));
                else
                    frontier.keySet().forEach(at -> offer(next, at.extend(step), List.of()));
                frontier = next;
            }
            return frontier;
        }

        /**
         * where a pattern that opens with a wildcard starts: its root -- its scheme and host as they are, and the leading
         * {@code /} of an absolute path. {@code head(0)} (and a full retract, and retractPattern) answer an empty, relative
         * path, so {@code /+} would list as the relative {@code +}; extending an empty path by the empty segment is
         * {@code /}.
         */
        public static fURI root(final fURI pattern) {
            final fURI root = pattern.head(0);
            return pattern.isAbsolute() && !pattern.path().isEmpty() ? root.extend("") : root;
        }

        /**
         * an address joins a level once, with every distinct obj a listing answers there ({@code null}: none yet)
         */
        private static void offer(final Map<fURI, List<Obj>> level, final fURI at, final Collection<Obj> objs) {
            final List<Obj> listed = level.computeIfAbsent(at, k -> new ArrayList<>());
            objs.stream().filter(obj -> !listed.contains(obj)).forEach(listed::add);
        }

        /**
         * what an address holds in the logical tree: what {@link #held} finds, else — an interior address — its whole
         * subtree. The first answer, not the sum of every level's: a store may answer one datum at several addresses (a
         * document and its fields, a graph element and its properties), so its levels are views, not terms, and adding
         * them would count the datum again. Summing a space's terms, as Rec.at sums a poly's (Marko, 2026-11-25, "keep
         * every term"), needs a store to tell its terms from its views (open)
         */
        private static Obj valueAt(final fURI address, final Function<fURI, Iterator<IdObj>> directReader) {
            final Obj held = held(address, directReader, false);
            return held.isNoObj() ? subtree(address, directReader) : held;
        }

        /**
         * what is stored at an address, else what the nearest stored entry above it holds there — an entry that is no poly
         * holds nothing below it, and a stream of polys stored at one address (a value written as {@code {…}}) holds what
         * each of them holds. A WALK ({@code traversal}) follows the layout alone (see {@link #within}), so the uri tree it
         * traversals is the one the data lays out, and finite.
         */
        private static Obj held(final fURI address, final Function<fURI, Iterator<IdObj>> directReader, final boolean traversal) {
            final Obj stored = storedAt(address, directReader);
            if (!stored.isNoObj())
                return stored;
            for (fURI base = address.retract(1); base.segmentLength() > 0; base = base.retract(1)) {
                final Obj above = storedAt(base, directReader);
                if (!above.isNoObj()) {
                    // the rest below the base, a bare relative path: a rec's key is a path, never a scheme, a host, a
                    // location (a part keeps no relative path) or a q
                    final fURI rest = rest(base, address).qLess();
                    // what each poly stored there holds below it, read in its normal form (Poly.Helper.readsBelow) one
                    // poly at a time: the polys of a stream stored at one address are the store's answers there, kept
                    // apart (a graph answers a step with each element it reaches)
                    final Obj inside = objs(above.stream()
                            .flatMap(answer -> Poly.Helper.readsBelow(answer, null, poly -> within(poly, rest, traversal)).stream())
                            .filter(obj -> !obj.isNoObj())
                            .toList());
                    // an entry above that holds nothing there does not end the search: a store that answers inside its
                    // documents (a field path) may answer an address no poly is stored at
                    if (!inside.isNoObj())
                        return inside;
                }
            }
            return noobj();
        }

        /**
         * what is stored at exactly this address: every obj the store answers there (a graph answers a traversal step
         * with each element it reaches). An address holding a wildcard segment the layout put there (the key
         * {@code http/#}) names that one entry, where the raw store would read it as a pattern: every entry it matches.
         */
        private static Obj storedAt(final fURI address, final Function<fURI, Iterator<IdObj>> directReader) {
            return objs(IteratorUtil.stream(directReader.apply(address))
                    .filter(id -> !address.hasPattern() || id.furi().equals(address))
                    .map(IdObj::obj)
                    .filter(obj -> !obj.isNoObj())
                    .toList());
        }

        /**
         * whether a value is keyed, its parts the addresses below it: a rec by its keys, and a rel or a bag of rels by their
         * tails (a lst, a keyless bag and a mono are no such value). Only a bag is asked for its members: asking every value
         * written at a branch for its stream turned DistributedComputingWSTest's tree reduction red, the cause untraced
         */
        private static boolean keyed(final Obj obj) {
            return obj.isRec() || obj.isRel() || obj.isObjs() && obj.stream().allMatch(Obj::isRel);
        }

        /**
         * the path a key names below its holder: a uri its own, and any other obj the segment its value writes (the int
         * key 0 is the segment 0), as a rec's key and a rel's tail are read, written and listed
         */
        public static fURI keyPath(final Obj key) {
            return key.isUri() ? key.uriValue() : f(key.jvm().toString());
        }

        /**
         * THE ADDRESS A KEY PLACES ITS MEMBER AT (Marko, 2026-12-17): a set written at its address over several places is
         * split by its members' keys, each member placed where its address below the set is, so a key must write exactly
         * one address. An int, str or bool key writes its jvm value ({@link #keyPath}), never the obj's text, which would
         * carry mtron syntax and type data (a str's quotes): the int key 0 is placed as the uri 0 is, so a set written whole
         * is placed as its entries written one at a time are. A uri key is its own written form. A key of any other type, or
         * one whose written form is no plain path below the set (empty, a scheme, a host or a machine, a query, a template, a
         * dot segment, a branch, a trailing /, a pattern), names no one address, and it refuses the write.
         * <p>
         * A BYTES KEY WAITS ON A WRITTEN FORM: its jvm is a ByteBuffer, whose text names the buffer (its position, limit and
         * capacity), not its bytes, so every bytes key of one length would write one address.
         * <p>
         * A PATTERN KEY IS REFUSED, FOR NOW (Marko, 2026-12-17). {@code <+>} names every child of the set, not one of them,
         * so no one place holds it. A key that names a family could still be placed once its address is resolved, as
         * {@code to(/data/_?incrq)} mints the next address of a set before it writes; until such a rule exists, a pattern
         * key fails rather than being received at whichever location its first term reaches.
         */
        private static fURI placedKey(final Obj key, final fURI vid) {
            if (!key.isInt() && !key.isStr() && !key.isUri() && !key.isBool())
                throw MTronException.of("the key %s writes no address below %s: a placed key is an int, str, uri or bool",
                        key, vid.qLess());
            final fURI path = keyPath(key);
            if (path.toString().isEmpty() || path.hasScheme() || path.hasLocation() || path.hasQ()
                    || path.hasTemplates() || path.hasDotSegments() || path.hasBranches() || path.isBranch() || path.hasPattern())
                throw MTronException.of("the key %s writes %s, which names no one address below %s: a placed key writes a path of plain segments",
                        key, path, vid.qLess());
            return path;
        }

        /**
         * what a poly holds at a relative address. A rec's KEY IS A PATH, whatever obj it is (the int key 0 is the segment
         * 0), compared segment by segment and LITERALLY: a wildcard in a key is a segment of the layout, never a query.
         * Every key that meets the rest adds, as in Rec.at: the key that is the rest; each key the rest runs through, the
         * rest read below it in the key's value in the merge's normal form (Poly.Helper.readsBelow: a bag's recs fused
         * into one, a bulked rec's multiplicity spread); and the keys under the rest, its subtree. On a READ of an address
         * with no wildcard, an auto_from at the key that is the rest, or at a key the rest runs through, fires with the
         * current lexical read scope. A key meets the rest literally, so a literal path answers before a wildcard key that
         * would match it (the web gateway's {@code http/#} beside a connected {@code http/quarry/8777}). Only when the keys'
         * sum is noobj, and only on a READ of an address with no wildcard, does the poly answer by its own traversal, Rec.at
         * (a position, a wildcard key matching a concrete address). A WALK
         * stops at what the layout holds: no auto_from fires and no wildcard key matches deeper, or a key like
         * {@code http/#} would answer every address below it, without end.
         */
        private static Obj within(final Poly<?, ?> poly, final fURI rest, final boolean traversal) {
            if (poly.isRec() || poly.isRel()) {
                // A READ IS LINEAR, as Rec.at's is: the key that is the rest, each key the rest runs through (the rest
                // read below it), and the keys under the rest, its subtree, all add ({@link Poly.Helper#added}). A REL IS
                // KEYED AS A REC IS (Marko, 2026-12-02): its arrow is the one entry, its tail a path whatever obj it is,
                // as the listing names it, so {0=>a} reads a at 0; a tail no path meets (a pattern, a type) is tested below
                final List<Obj> reads = new ArrayList<>();
                final List<IdObj> under = new ArrayList<>();
                final BiConsumer<Obj, Obj> entry = (key, value) -> {
                    final fURI keyPath = keyPath(key);
                    if (keyPath.segments().equals(rest.segments()))
                        // the key's own value, an auto_from firing on a read, as Rec.at's named key: Rec.at itself would
                        // add the keys under it a second time
                        reads.add(traversal || rest.hasPattern() ? value : Poly.Helper.autoToggle(poly, value, true));
                    else if (runsThrough(keyPath, rest)) {
                        // the reads below the key in its value's normal form, as Rec.at's (Poly.Helper.readsBelow). A
                        // read fires an auto_from there first and carries the lexical holder into the recursive read.
                        // A raw traversal or literal wildcard key fires nothing. The rest names one address, so its reads add.
                        final boolean raw = traversal || rest.hasPattern();
                        final Obj holds = raw || value.stream().noneMatch(Obj::isObjCall)
                                ? value : Poly.Helper.autoToggle(poly, value, true);
                        reads.addAll(Poly.Helper.readsBelow(holds, raw ? null : poly,
                                member -> within(member, rest.pretract(keyPath.segmentLength()), traversal)));
                    } else if (runsThrough(rest, keyPath))
                        under.add(IdObj.of(keyPath.pretract(rest.segmentLength()), value));
                };
                if (poly.isRec())
                    poly.asRec().jvm().forEach(entry);
                else
                    entry.accept(poly.asRel().jvm().get0(), poly.asRel().jvm().get1());
                if (!under.isEmpty())
                    reads.add(sum(under));
                final Obj sum = Poly.Helper.added(reads);
                if (traversal || !sum.isNoObj())
                    return sum;
            }
            if (rest.hasPattern())
                return noobj();
            return traversal ? poly.atDirect(uri(rest)) : poly.at(uri(rest));
        }

        /**
         * an interior address's whole subtree: every entry stored below it, nested by its path there. An entry the store
         * answers by reference stays one (fsSpace's files: Marko, 2026-11-21), so the tree is laid out without reading a
         * leaf, and a leaf is read when its key is ({@code Rec.at} fires the reference; {@code atDirect} traversals past it).
         */
        private static Obj subtree(final fURI address, final Function<fURI, Iterator<IdObj>> directReader) {
            final List<IdObj> entries = new ArrayList<>();
            directReader.apply(address.extend(fURI.Singleton.ALL)).forEachRemaining(id -> {
                if (runsThrough(address, id.furi()) && !id.furi().hasQ() && !id.obj().isNoObj())
                    entries.add(IdObj.of(id.furi().pretract(address.segmentLength()).machine(List.of()).asRelative().scheme(null).host(null).qLess(), id.obj()));
            });
            return nest(entries);
        }

        /**
         * a store's entries below an address nested into one rec by their paths, a shallower entry first so a deeper
         * one nests below it, replacing a value there: a store's listing may hold views of one datum at several levels
         * (a document and its fields), and the views collapse to one. On a store of terms this drops a value with
         * entries below it (n/m/r -> 1 and n/m/r/s -> 2 read *n/m as [r=>[s=>2]], where the rule is [r=>{1,[s=>2]}]:
         * open, as {@link #valueAt} says). A lst is the exception: no part of it is named, so an entry a name places
         * below it is a term, and the terms at the lst's address are added beside it once the views are nested ({@code
         * x -> [1,2,3]} and {@code x/y -> 7} read as {@code [x=>{[1,2,3],[y=>7]}]}). The stored objs are never mutated
         * (each step answers a new rec)
         */
        public static Obj nest(final List<IdObj> entries) {
            Rec tree = rec();
            final Map<fURI, List<Obj>> beside = new LinkedHashMap<>();
            for (final IdObj entry : entries.stream().sorted(Comparator.comparingInt(entry -> entry.furi().segmentLength())).toList()) {
                final Rec held = tree;
                final fURI path = entry.furi();
                final int at = IntStream.range(1, path.segmentLength())
                        .filter(k -> held.atDirect(uri(path.head(k))).isLst() && !CommonUtil.isInt(path.segments().get(k)))
                        .findFirst().orElse(0);
                if (0 == at)
                    tree = tree.at(uri(path), entry.obj());
                else
                    beside.computeIfAbsent(path.head(at), lst -> new ArrayList<>()).add(rec().at(uri(path.pretract(at)), entry.obj()));
            }
            for (final Map.Entry<fURI, List<Obj>> terms : beside.entrySet())
                tree = tree.at(uri(terms.getKey()), Poly.Helper.added(Stream.concat(Stream.of(tree.<Obj>atDirect(uri(terms.getKey()))), terms.getValue().stream()).toList()));
            return tree.isEmpty() ? noobj() : tree;
        }

        /**
         * relative entries nested by their paths and ADDED as terms ({@link Poly.Helper#added}), so an address holding a
         * value with entries below it keeps both (Marko, 2026-11-25, "keep every term": [n/m/r=>1,n/m/r/s=>2] reads n/m
         * as [r=>{1,[s=>2]}]). For the keys of one poly, each a term of it (Rec.at, {@link #within}); a store's listing
         * nests as views ({@link #nest})
         */
        public static Obj sum(final List<IdObj> entries) {
            // A suffix of an absolute key keeps its leading slash after pretract. Inside this subtree it is relative.
            final Obj tree = Poly.Helper.added(entries.stream().map(entry -> (Obj) rec().at(uri(entry.furi().asRelative()), entry.obj())).toList());
            return tree.isRec() && tree.asRec().isEmpty() ? noobj() : tree;
        }

        /**
         * the addresses one level below an address in the logical tree, each with the obj the listing answered for it
         * ({@code null}: derive it). The store lists the level itself with one {@code +}: what is stored there, and — a
         * store that keeps its structure (a trie's nodes, a filesystem's directories) — the interior nodes there, as
         * noobj. Each poly the address holds adds its keys, each in its own normal form (a bulked poly's multiplicity
         * spread into them), each slot's obj with the coefficient its rel carries (the node form resolves it): the polys
         * of a bag held there are listed one by one, so a child two of them hold is listed once per distinct value
         * ({@link #offer} keeps one of equal objs), where the bag's normal form holds it once, its values added (open:
         * {@code [b=>[x=>1]]} twice lists {@code [x=>1]} where the sum is {@code [x=>{2}1]}). Only a level that lists
         * nothing is looked for below,
         * with {@code #}: a store keeping flat keys and no node for the levels between (Marko, 2026-11-19: + is the
         * everyday step, # is there for mqtt).
         */
        private static Map<fURI, List<Obj>> children(final fURI address, final Function<fURI, Iterator<IdObj>> directReader) {
            final Map<fURI, List<Obj>> children = new LinkedHashMap<>();
            final int depth = address.segmentLength();
            directReader.apply(address.extend(fURI.Singleton.WILD_ONE)).forEachRemaining(id -> {
                // A STORE MAY ANSWER A CHILD AS A BARE KEY (a scheme space's `V` / `E` collections): the traversal names
                // the level's address, so a key is that address extended by it (`g:` + `V` = `g:V`). An answer that
                // carries a scheme, an authority or an absolute path is an address already and is kept whole.
                final fURI at = null == id.furi().scheme() && !id.furi().hasAuthority() && !id.furi().isAbsolute()
                        ? address.extend(id.furi()) : id.furi();
                final boolean under = runsThrough(address, at);
                if (under && at.segmentLength() == depth + 1) {
                    if (!at.hasQ())
                        offer(children, at, id.obj().isNoObj() ? List.of() : List.of(id.obj()));
                } else if (!id.obj().isNoObj())
                    // a store may answer a level with what lives elsewhere (a database's collections by their types, each
                    // addressed where its type lives): that answer is the child, at the address the store gives it
                    offer(children, at, List.of(id.obj()));
                else if (under && !at.hasQ())
                    offer(children, at.head(depth + 1), List.of());
            });
            // a held poly the store also listed as a child is that child (a graph's step holds the elements it reaches),
            // not a container whose keys are children
            final Set<Obj> listed = children.values().stream().flatMap(List::stream).collect(Collectors.toSet());
            // a bulked poly lists its children in the merge's normal form, its multiplicity spread into them
            held(address, directReader, true).stream().filter(Obj::isPolyStruct).filter(poly -> !listed.contains(poly))
                    .map(Poly.Helper::normal)
                    .filter(Obj::isPolyStruct)
                    .forEach(poly -> poly.<Poly<?, ?>>as().indexedStream()
                            .filter(slot -> null != slot.jvm().get1())
                            .forEach(slot -> {
                                final fURI key = f(slot.jvm().get0().jvm().toString());
                                if (key.segmentLength() > 0)
                                    // the slot's value with the coefficient its rel carries (a bulked poly's multiplicity)
                                    offer(children, address.extend(key.head(1)), key.segmentLength() == 1 ? List.of(slot.secondDirect()) : List.of());
                            }));
            if (children.isEmpty())
                directReader.apply(address.extend(fURI.Singleton.ALL)).forEachRemaining(id -> {
                    if (runsThrough(address, id.furi()) && !id.furi().hasQ())
                        offer(children, id.furi().head(depth + 1), List.of());
                });
            return children;
        }

        /**
         * {@code #}: the LEAVES of the uri tree at or below the addresses the pattern names before its {@code #} — the
         * longest paths, each prefixing no other (Marko, 2026-11-19: the leaf uris of {@code x.{*}>>}) — with the value
         * at each: data, at its full flattened uri, and never a poly, which is structure. A value that is no poly is its
         * address's own, so one stored at an address with entries below it is listed beside them (Marko, 2026-12-02:
         * /m/x=>{1,3,3} and /m/x/y=>4); a type there is their schema, never data, and is not listed.
         */
        private static List<IdObj> leaves(final fURI pattern, final Function<fURI, Iterator<IdObj>> directReader) {
            final fURI before = 1 == pattern.segmentLength() ? root(pattern) : pattern.retract(1);
            final Map<fURI, List<Obj>> leaves = new LinkedHashMap<>();
            for (final fURI base : before.hasPattern() ? located(before, directReader).keySet() : Set.of(before)) {
                held(base, directReader, true).stream().forEach(obj -> leavesOf(base, obj, leaves));
                // a store may answer an entry by reference (fsSpace's lazy files: Marko, 2026-11-21) -- the same data
                // as the obj it reads, so its leaves are the leaves of that obj: # answers data, and reads through it
                directReader.apply(base.extend(fURI.Singleton.ALL)).forEachRemaining(id -> {
                    if (runsThrough(base, id.furi()) && !id.furi().hasQ())
                        id.obj().stream()
                                .flatMap(obj -> obj.isAutoFrom() ? obj.dereference().stream() : Stream.of(obj))
                                .forEach(obj -> leavesOf(id.furi(), obj, leaves));
                });
            }
            // A VALUE KEPT AT AN ADDRESS IS LISTED BESIDE WHAT LIES BELOW IT (Marko, 2026-12-02: /m/x=>{1,3,3} and
            // /m/x/y=>4): a poly lists as its leaves, never itself, and a value that is no poly is the address's own.
            // A TYPE at an address with leaves below it is their schema (a table answers its row type), a view of the
            // data below, never data, so it is no leaf there
            final Set<fURI> inner = leaves.keySet().stream()
                    .flatMap(leaf -> IntStream.range(1, leaf.segmentLength()).mapToObj(leaf::head))
                    .collect(Collectors.toSet());
            return leaves.entrySet().stream()
                    .flatMap(entry -> entry.getValue().stream()
                            .filter(obj -> !obj.isType() || !inner.contains(entry.getKey()))
                            .map(obj -> IdObj.of(entry.getKey(), obj)))
                    .toList();
        }

        private static void leavesOf(final fURI at, final Obj obj, final Map<fURI, List<Obj>> leaves) {
            // a value is traversed in the merge's normal form, a bag's recs fused and a bulked rec's copies spread, as a
            // read below it reads it, and each slot carries the coefficient its rel holds (a bulked lst's)
            final Obj value = Poly.Helper.normal(obj);
            if (value.isPolyStruct())
                value.<Poly<?, ?>>as().indexedStream()
                        .filter(slot -> null != slot.jvm().get1())
                        .forEach(slot -> leavesOf(at.extend(f(slot.jvm().get0().jvm().toString())),
                                slot.secondDirect(), leaves));
            else if (!value.isNoObj())
                offer(leaves, at, List.of(value));
        }

        /**
         * whether {@code prefix} is a proper prefix of {@code address}, segment by segment and literally — in a layout a
         * wildcard is a segment like any other ({@code hasPrefix} would read it as a pattern)
         */
        public static boolean runsThrough(final fURI prefix, final fURI address) {
            // the scheme and authority first, as hasPrefix asks them: an empty path (a store's root, mongo:) prefixes
            // only the addresses of its own store, never every path
            return (!prefix.hasScheme() || prefix.scheme().equals(address.scheme()))
                    && (!prefix.hasAuthority() || prefix.authority().equals(address.authority()))
                    && address.segmentLength() > prefix.segmentLength()
                    && address.head(prefix.segmentLength()).segments().equals(prefix.segments());
        }

        private static Obj writeComplete(final Obj newObj, final Obj currentObj) {
            //Machine.authority().logger().info("write complete for %s: %s => %s", writePattern, currentObj, newObj);
            if (newObj.isNoObj()) {
                currentObj.stream().forEach(CommonUtil::close);
            }
            return currentObj;

        }

        public static Obj resolveWrite(final GraphittyLogger LOG, final Space space, final fURI vid, Obj obj, final BiFunction<fURI, Obj, Obj> directWriter, final Function<fURI, Iterator<IdObj>> directReader, final boolean replace) {
            // if (Obj.Helper.isAuto(obj)) {
            //   LOG.info("evaluating auto %s and yielding result to: %s", obj, vid);
            //     obj = obj.apply();
            //  }

            // A KEYED VALUE WRITTEN AT A BRANCH IS LAID OUT BELOW IT: a rec's entries, and a rel's or a bag's arrows by
            // their tails, each written at its own address, so what the value does not name below the branch is kept --
            // a merge, where a write at the node replaces. Places that write one set's parts, an inbox each sender writes
            // its own keys of, write them so and never over one another. Arrows that share a tail are written there
            // together, and the value at a key is written whole there unless it is plain keyed data, laid out likewise
            if (vid.isBranch() && keyed(obj)) {
                final Map<fURI, List<Obj>> below = new LinkedHashMap<>();
                (obj.isRec() ? obj.asRec().elements().map(Obj.class::cast) : obj.stream()).forEach(arrow ->
                        below.computeIfAbsent(keyPath(arrow.asRel().first()), key -> new ArrayList<>()).add(arrow.asRel().secondDirect()));
                below.forEach((key, values) -> {
                    final Obj value = 1 == values.size() ? values.getFirst() : objs(values);
                    final fURI at = vid.extend(key).asNode();
                    // a value below is laid out in turn only as plain data, which its addresses read back as written: a
                    // value of a named type or a live one (person::[..], a space) is kept whole, as is one with a
                    // wildcard key, which is a segment of a layout and never an address to write at (within)
                    final boolean plain = keyed(value)
                            && value.stream().allMatch(term -> (term.isRec() ? Tokens.REC_TID : Tokens.REL_TID).basePath().equals(term.tid().basePath()))
                            && (value.isRec() ? value.asRec().elements().map(Obj.class::cast) : value.stream())
                            .noneMatch(arrow -> keyPath(arrow.asRel().first()).hasPattern());
                    Helper.resolveWrite(LOG, space, plain ? at.asBranch() : at, value, directWriter, directReader, replace);
                });
                return obj;
            }
            // A WRITE ASKS ONLY WHETHER SOMETHING IS STORED AT ITS ADDRESS, never what (Marko, 2026-11-21): the value is
            // not taken, so a store that answers that without reading (fsSpace, by the file's name) reads nothing to be
            // written over or deleted -- one that decodes in its exact read (tble, grph) still does. A store holding
            // live objects closes what a delete removes itself (AbstractMemorySpace, each member of a stream too).
            final Iterator<IdObj> current = directReader.apply(vid);
            if (current.hasNext() && vid.isNode()) {
                return directWriter.apply(vid.resolve(), obj);
            } else {
                final Iterator<IdPoly> itty = Helper.locateBasePoly(space, vid.basePath().resolve()).iterator();
                if (!itty.hasNext()) {
                    if (vid.isNode() || !obj.isPolyStruct()) {
                        return directWriter.apply(vid.resolve(), obj);
                    } else if (obj.isLst()) {
                        for (int i = 0; i < obj.lstValue().size(); i++) { // branch
                            Helper.resolveWrite(LOG, space, vid.extend(String.valueOf(i)), obj.lstValue().get(i), directWriter, directReader, replace);
                        }
                    }
                } else {
                    final List<IdPoly> bases = IteratorUtil.stream(itty).toList();
                    return bases.stream().map(base -> {
                        if (vid.isNode() || !obj.isPolyStruct()) {
                            final fURI rest = vid.removePrefix(base.furi());
                            if (bases.size() > 1 || base.poly().isRel()) {
                                // A REL, OR A BAG, IS KEYED BY ITS MEMBERS' KEYS (Marko, 2026-12-02): an arrow by its tail,
                                // the path it names as a read below it reads it (keyPath), and a rec or a lst by its own
                                // keys. A write below the bag replaces what its first segment names in every member: the
                                // arrows that segment keys, rewritten as one arrow (a key held twice too), and the entry of
                                // each other poly that holds it. A key no member holds adds an arrow, and a delete leaves
                                // the rest. Below an arrow whose value is no poly, the write lies beside it, as below any
                                // keyless value. The bag is rewritten whole at its address, whatever order its members are
                                // in
                                final Obj step = uri(f(rest.segments().getFirst()));
                                final boolean below = rest.segmentLength() > 1;
                                final List<Obj> members = storedAt(base.furi(), directReader).stream().toList();
                                final List<Obj> named = members.stream().filter(m -> m.isRel()
                                        ? keyPath(m.asRel().jvm().get0()).segments().equals(List.of(rest.segments().getFirst()))
                                        : m.isPolyStruct() && m.<Poly<?, ?>>as().has(step)).toList();
                                if (below && !named.isEmpty() && named.stream().allMatch(m -> m.isRel() && !m.asRel().secondDirect().isPolyStruct()))
                                    return directWriter.apply(vid, obj);
                                final var operation = replace ? Poly.REPLACE_VALUE : Poly.IMMUTABLE;
                                final Stream<Obj> written = members.stream().flatMap(m -> !named.contains(m) ? Stream.of(m)
                                        : !m.isRel() ? Stream.of((Obj) m.<Poly<?, ?>>as().at(uri(rest), obj, operation))
                                        : !below ? Stream.empty()
                                        : !m.asRel().secondDirect().isPolyStruct() ? Stream.of(m)
                                        : Stream.of((Obj) m.asRel().second(m.asRel().secondDirect().<Poly<?, ?>>as().at(uri(rest.pretract(1)), obj, operation))));
                                final Stream<Obj> added = obj.isNoObj() || !(named.isEmpty() || (!below && named.stream().anyMatch(Obj::isRel)))
                                        ? Stream.empty()
                                        : Stream.of(rel(named.stream().filter(Obj::isRel).findFirst().map(m -> m.asRel().first()).orElse(step),
                                        below ? rec0().at(uri(rest.pretract(1)), obj) : obj));
                                return directWriter.apply(base.furi(), objs(Stream.concat(written, added).toList()));
                            } else if (base.poly().isRec()) {
                                // AN ADDRESS THAT REACHES A REC'S VID AND KEEPS GOING WALKS INTO THE REC (Marko, 2026-12-02):
                                // the rec is responsible for its own internal addressing, and the segments past its vid are a
                                // key of its own map, set there, Rec.at(<rest>, value, MUTABLE), as the list's cell is below.
                                // The immutable at(<rest>, value) built the change through clone(jvm, tid, vid), which a
                                // thread answers with itself, so </sys/thread/b/loop> -> millis::60000.0 wrote the unchanged
                                // thread back
                                Helper.resolveWrite(LOG, space, base.furi(), base.poly().asRec().at(uri(rest), obj, replace ? Poly.REPLACE_VALUE : MUTABLE), directWriter, directReader, replace);
                            } else if (base.poly().isLst()) {
                                // A deep write into a list is a POSITIONAL set, not an append: the address names a cell
                                // inside the list (…/grid/0/1), and appending put the value BESIDE the list at the parent
                                // vid instead of in it. Mirror the rec branch above — the relative path is the list's own
                                // key traversal, which Lst.at(uri) sets by index, recursively. Only a numeric tail addresses a
                                // cell. A wildcard (`…/+/2`, `…/4/+`) never arrives here — Space.write expands a pattern
                                // into one concrete key write per match (the pattern.hasPattern() branch), which is the
                                // deliberate way to fill a column or a row.
                                final boolean addressed = !rest.path().isEmpty() && CommonUtil.isInt(rest.path().getFirst());
                                // A NAME NO INDEX WRITES IS NO CELL OF THE LIST (Marko, 2026-12-02): it is an address beside
                                // the list, its value kept there and the list unchanged, as below any keyless value (an
                                // append put the value inside the list)
                                if (!addressed)
                                    return directWriter.apply(vid, obj);
                                Helper.resolveWrite(LOG, space, base.furi(), base.poly().asLst().at(rest, obj, replace ? Poly.REPLACE_VALUE : MUTABLE),
                                        directWriter, directReader, replace);
                            } else {
                                writeComplete(obj, base.poly());
                                return directWriter.apply(vid, obj);
                            }
                        } else if (base.poly().isRec()) {
                            writeComplete(obj, base.poly());
                            return directWriter.apply(vid, obj);
                        } else if (base.poly().isLst()) {
                            Lst newLst = base.poly().asLst().at(uri(vid.removePrefix(base.furi()).pretract(1)), obj, replace ? Poly.REPLACE_VALUE : Lst.IMMUTABLE);
                            Helper.resolveWrite(LOG, space, vid, newLst, directWriter, directReader, replace);
                        }
                        return obj;
                    }).findFirst().orElse(obj);
                }
            }
            return obj;
        }

        public static void closeSpace(final Space space) {
            // UNREGISTER ONLY.  This is close()'s last step (its finally), so calling space.close() here
            // recurses: close -> closeSpace -> close -> StackOverflowError on every single space close,
            // which takes Machine.close()/pop() and therefore shutdown down with it.  The close log lives
            // in Memory.removeSpace (spaceCloseLog), so there is nothing left to do here but unregister.
            if (Machine.loaded()) {
                Machine.current().memory().removeSpace(space.vid());
            }
        }

        /**
         * the mounts made by the constructions running on this thread, innermost construction on top, each
         * construction's newest mount first: see {@link #construct(Supplier)}
         */
        private static final ThreadLocal<Deque<Deque<Runnable>>> CONSTRUCTIONS = ThreadLocal.withInitial(ArrayDeque::new);

        /**
         * Construct a space so that a failed construction mounts nothing.
         * <p>
         * A space mounts itself as the first step of its construction ({@link AbstractSpace}'s constructor), before
         * its own constructor body runs, and it has to: a body that reads or writes through the machine reaches the
         * space being built that way (memSpace loads its persisted data so). The price is that a construction that
         * fails after that point leaves a half-built space claiming its vid. Under this guard every mount made while
         * the construction runs (the space, and whatever it mounts on its way) is kept when the construction returns
         * and retracted when it throws: the claim removed, or the predecessor it displaced put back. A nested
         * construction's mounts are kept only as long as the enclosing construction's are.
         * <p>
         * Retracting is not closing. A half-built space's {@code close()} may assume a whole one (memSpace's saves
         * over its persisted data, and {@code on_close} is user mtron), so what a construction acquired, its factory
         * releases.
         */
        public static <S extends Space> S construct(final Supplier<S> construction) {
            final Deque<Runnable> mounts = new ArrayDeque<>();
            CONSTRUCTIONS.get().push(mounts);
            try {
                final S space = construction.get();
                CONSTRUCTIONS.get().pop();
                if (!CONSTRUCTIONS.get().isEmpty())
                    mounts.descendingIterator().forEachRemaining(CONSTRUCTIONS.get().peek()::push);
                return space;
            } catch (final RuntimeException | Error e) {
                CONSTRUCTIONS.get().pop();
                mounts.forEach(Runnable::run);
                throw e;
            }
        }

        /**
         * Journal a mount for the construction running on this thread, if one is: {@code memory}'s index now maps
         * {@code key} to {@code space}, and mapped it to {@code displaced} (null for nothing) before. Called by the
         * memory that took the mount.
         */
        public static void mounted(final Memory memory, final Obj key, final Obj displaced, final Space space) {
            final Deque<Deque<Runnable>> constructions = CONSTRUCTIONS.get();
            if (constructions.isEmpty())
                return;
            constructions.peek().push(() -> {
                final Map<Obj, Obj> index = memory.spaces().jvm();
                // a later mount at the key outranks the retraction: only this space's claim is withdrawn
                if (index.get(key) != space)
                    return;
                if (null == displaced)
                    index.remove(key);
                else
                    index.put(key, displaced);
                space.logger().debug("retracted the mount at %s: its construction failed", key);
            });
        }


        /**
         * Traversal up the path by successive retractions, yielding every poly found
         * along the way.  Each result is an {@link IdPoly} whose fURI is the poly's
         * concrete address — making it trivial for callers to compute the remaining
         * path segments with {@code originalFuri.removePrefix(poly.furi())}.
         * <p>
         * <p>
         * STORED POLYS ONLY, read off the space's raw store ({@code directReader}): a write is received in the poly that is
         * stored, never in a subtree a read derives (an interior address's container is built for reading, and storing a
         * copy of it would put the flat entries it came from beside it twice).
         */
        public static Stream<IdPoly> locateBasePoly(final Space space, final fURI furi) {
            final Function<fURI, Iterator<IdObj>> directReader = space.directReader();
            fURI newFuri = furi.retract(1).resolve().asNode();
            while (!newFuri.segments().isEmpty()) {
                // an exact lookup answers what is stored AT the address asked, so that is the poly's address -- a store may
                // name its entries in its own terms (a vector collection by document id), and writing back there misses
                final fURI at = newFuri;
                final List<IdPoly> polys = IteratorUtil.stream(directReader.apply(at))
                        .flatMap(id -> id.obj().stream().filter(Obj::isPolyStruct).map(poly -> IdPoly.of(at, poly.as())))
                        .toList();
                if (!polys.isEmpty())
                    return polys.stream();
                newFuri = newFuri.retract(1);
            }
            return Stream.empty();
        }

        public static IdObj locateBaseObj(final Space space, final fURI furi, final fURI stopURI) {
            fURI newFuri = furi.retract(1).resolve().asNode();
            while (!newFuri.segments().isEmpty()) {
                space.logger().debug("checking %s", newFuri);
                Obj obj = space.read(newFuri);
                if (!obj.isNoObj())
                    return IdObj.of(newFuri, obj);
                newFuri = newFuri.retract(1);
                if (newFuri.equals(stopURI))
                    break;
            }
            return null;
        }
    }

    record IdPoly(fURI furi, Poly<?, ?> poly) implements Iterable<IdPoly> {
        public static IdPoly of(final fURI furi, final Poly<?, ?> poly) {
            return new IdPoly(furi, poly);
        }

        public IdObj toIdObj() {
            return IdObj.of(furi, (Obj) poly);
        }

        public Iterator<IdPoly> iterator() {
            return IteratorUtil.of(this);
        }

        public Stream<IdPoly> stream() {
            return Stream.of(this);
        }
    }

    /**
     * AN ADDRESS AND WHAT IS STORED THERE, THE VALUE DECODED WHEN IT IS FIRST TOUCHED (Marko, 2026-12-18: "making IdObj
     * and the whole Space read lazy would be awesome"): a store hands a row over with its value undecoded, so the value
     * is decoded once, by the first reader of {@link #obj()}, and not at all when nothing reads it. A table decodes a row
     * with {@code SERIALIZER.read}, which evaluates it. Two are equal by address and value, as they were.
     */
    record IdObj(fURI furi, Supplier<Obj> value) implements Iterable<IdObj> {
        public IdObj(final fURI furi, final Obj obj) {
            this(furi, (Supplier<Obj>) () -> obj);
        }

        public static IdObj of(final Obj obj) {
            return new IdObj(obj.vid(), obj);
        }

        public static IdObj of(final fURI furi, final Obj obj) {
            return new IdObj(furi, obj);
        }

        /** The row at this address, its value decoded once, on the first touch of {@link #obj()}. */
        public static IdObj lazy(final fURI furi, final Supplier<Obj> decode) {
            return new IdObj(furi, new Decoded(decode));
        }

        public Obj obj() {
            return this.value.get();
        }

        public Iterator<IdObj> iterator() {
            return IteratorUtil.of(this);
        }

        @Override
        public boolean equals(final Object other) {
            return this == other || other instanceof IdObj id && this.furi.equals(id.furi) && this.obj().equals(id.obj());
        }

        @Override
        public int hashCode() {
            return this.furi.hashCode();
        }

        @Override
        public String toString() {
            return "IdObj[furi=" + this.furi + ", obj=" + this.obj() + "]";
        }

        /** a decoding done once, the first time it is asked for */
        private static final class Decoded implements Supplier<Obj> {
            private Supplier<Obj> decode;
            private Obj obj;

            private Decoded(final Supplier<Obj> decode) {
                this.decode = decode;
            }

            @Override
            public synchronized Obj get() {
                if (null != this.decode) {
                    this.obj = this.decode.get();
                    this.decode = null;
                }
                return this.obj;
            }
        }
    }

}
