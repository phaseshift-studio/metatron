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

package studio.phaseshift.metatron.isa.m.type;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Selector;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;

import static studio.phaseshift.metatron.Tokens.ALL_STAR;
import static studio.phaseshift.metatron.Tokens.PLUS_FURI;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.Tokens.RNG;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.ALL_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MFiberedRec.fiberedRec;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * fibered rec — a {@code rec::T} of a named FIBERED declaration, realized as a BUNDLE (the outer rec) and the FIBERS
 * its declaration's bracket lifts out of it: {@code rec[role]::T[?[…,role=>rec::T]]@person} names the fiber
 * {@code role}, and the instance {@code person[ninja]} gives it a type. A <i>field</i> is any key→value pair of the
 * rec; a <i>fiber</i> is a field (or a path, {@code rec[geo/0]}) that the bracket names.
 * <p>
 * THE LIFT (Marko, 2026-11-09): an instruction about a fiber's value runs on every fiber it is about — the parallel
 * fibers — and each result is written back at its fiber, so {@code dom => rng} on a fiber is {@code bundle => bundle}
 * and the call answers the bundle, not the result of one of its fibers. A slot whose span or branch names several places
 * is a fiber at each ({@link Helper#places}):
 * <pre>
 * person[int]::[name=>'marko',age=>29].plus(1)   =>   person[int]::[name=>'marko',age=>30]
 * </pre>
 * THE PROJECTION (Marko, 2026-11-09): when the instruction CHANGES a fiber's type, the call is a projection, and it
 * answers the instruction's results rather than the bundle:
 * <pre>
 * person[ninja]::[role=>ninja::[…],name=>'marko'].fight()   =>   the str fight answers (fight: ninja => str)
 * </pre>
 * A COUNT IS NO TYPE (Marko, 2026-12-15): a call that changes only how many a fiber holds still lifts, one bundle for
 * each combination of its fibers' answers, so a lifted filter is a conjunction (a fiber that answers nothing leaves no
 * bundle) and a fiber that answers several makes a bundle for each. The call's point is the lift's, so it copies the
 * whole bundle, and each run of a span is a lift of its own.
 * <p>
 * A RANGE THE CALLER WRITES DECIDES (Marko, 2026-12-15): {@code person[ninja]} makes the lift the call's meaning, so
 * {@code hurt(2)} on a person answers the person, {@code hurt?person<=(2)} says so, and {@code hurt?ninja<=(2)} asks
 * for the fibers' answers instead, a projection whose answers must be of that range. A lift writes back what its
 * fibers held, so asking for the bundle when a fiber changes type fails. A call the compiler bound before it reached
 * the bundle carries its overload's own range, which decides nothing.
 * <p>
 * THE LIFT IS TYPED (Marko, 2026-12-15: "it forces the compiler to type hurt as hurt?human<=human()"): the compiler
 * types what a lift answers on a bundle's type ({@link Helper#range}), so {@code hurt} on a human answers the human
 * and the call after it resolves against the human and lifts as it compiles too.
 * <p>
 * An instruction about the bundle ITSELF — a typer, a generic domain, the rec form, or the bundle's own name — is the
 * bundle's, applied to it alone as any instruction is applied to any rec, and the fibers are not asked.
 * <p>
 * The {@link Processor} knows none of this: resolution — when code compiles, and at run time
 * ({@link Selector.Helper#resolve}) — hands it the instruction a call refers to, which on a bundle is either the
 * bundle's own or the lift ({@link Helper#resolve}). The lift carries the call unbound, so fibers of different types
 * each resolve their own overload of it.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface FiberedRec extends Rec {

    /**
     * @return the fibers this bundle exposes, in declaration order: the keys (or paths) its declaration's bracket names
     */
    List<fURI> fibers();

    /**
     * THE LIFT of {@code inst}: run it at every place the bundle's slots name whose value it is about
     * ({@link Helper#applicable}), each place a span or a branch reaches too, and write each result back where its place
     * was — or, when a result changes its place's type, THE PROJECTION: the results
     * ({@link Helper#lift(FiberedRec, Inst)}).
     *
     * @param inst the call, resolved or not (each fiber resolves it against the object it holds), its point already
     *             on the lift ({@link Helper#lift(Inst)})
     * @return the bundles, one for each combination of its fibers' answers (none when a fiber answers nothing); the
     * results, summed, when a fiber's type changes or the call's written range names another type; {@code noobj} when
     * the call is about no fiber; a fail when a written range asks for the bundle and a fiber changes type, or when a
     * projection answers outside the written range; the first uncaught fail
     */
    Obj lift(Inst inst);

    final class Helper {

        private Helper() {
            // do nothing
        }

        /**
         * A KEY ASKED OF A BUNDLE IS ASKED OF EACH OF ITS FIBERS (Marko, 2026-12-15: "every KEY asked of the rec is a
         * KEY asked of registered fibers"; "obj>>name turns into: obj>>{name,fiber/name}"), ONE LEVEL (Marko,
         * 2026-12-15: "we are asking for the fibers of x, not the fibers of x's fibers"). Every key is asked, a uri, an
         * int or a str. A fiber's value is read at the bundle's own level, as the lift reads it, and each poly it holds
         * answers the key's first step at its own level, so a fiber that is a bundle answers its own fields alone; past
         * that step a value answers as itself, so a path is a composition of reads. The answers are the bundle's own
         * and each fiber's, summed: [obj=>32,fiber=>[obj=>22]] answers obj with {32,22}. A trailing / answers as
         * {@code fiber/obj/} does: the relation of the whole read, fiber/obj=>22, at a fiber the bundle writes back at
         * its own path ({@link #writtenBack}), and the relation at the last step through a pattern's match, as a path
         * read through a pattern answers. Depth is written, as a path through the slots, a path slot in the bracket, or
         * a span on a slot ({@link #places}), each place a span reaches read as a fiber is, and a place two of them reach
         * read for each (Marko, 2026-12-15: "There is something to be said about caputring the reverberation"), and a
         * negative span reads the values the bundle was read from ({@link #holders}). "The fiber algorithm is at the
         * at() boundary": a rec whose type is a bundle reads here, so every instruction that reads through at() reads a
         * fiber's keys as the bundle's.
         */
        public static <O extends Obj> O read(final Rec bundle, final Obj key, final boolean auto) {
            final boolean whole = key.isUri() && key.uriValue().isBranch() && !key.uriValue().hasPattern();
            final List<Obj> answers = new ArrayList<>(Rec.Helper.<Obj>atToggle(bundle, key, auto).stream().toList());
            for (final fURI fiber : bundle.type().fibers())
                for (final List<Place> reached : List.of(places(bundle, fiber, auto), holders(bundle, fiber)))
                    for (final Place place : reached)
                        Poly.Helper.readsBelow(place.value(), auto ? bundle : null,
                                        held -> held.isRec() ? Rec.Helper.<Obj>atToggle(held.asRec(), key, auto)
                                                : auto ? held.<Obj>at(key) : held.<Obj>atDirect(key))
                                .stream().flatMap(Obj::stream)
                                .map(answer -> whole && answer.isRel() && writtenBack(fiber) && null != place.path()
                                        ? rel(uri(place.path().extend(answer.asRel().first().uriValue())),
                                              answer.asRel().second()).c(answer.c())
                                        : answer)
                                .forEach(answers::add);
            return (O) objs(answers.stream().filter(answer -> !answer.isNoObj()).iterator());
        }

        /**
         * A WRITE GOES WHERE THE KEY LIVES (Marko, 2026-12-15: "treat fiber keys as flat to the bundle on read and
         * write"), one level, as a read reads: into each rec a fiber holds that holds the key, at that rec's own level,
         * and at the bundle's own key when the bundle holds it or no fiber takes it, so a value never sprouts in a rec
         * that lacked it. Only a fiber the bundle writes back takes a write ({@link #writtenBack}), as only such a fiber
         * takes a lift's answers: a pattern's matches and a namespace's fibers are read, and written at their own
         * addresses. A fiber's recs take the write as new values, so a copy of the bundle that shares one keeps it, and
         * the operation then makes the bundle of the result, once. A place two spans reach is written once: a write
         * is received at a place, where a read counts the ways to it.
         */
        public static Rec write(final Rec bundle, final Obj key, final Obj value,
                                final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> operation) {
            // a fiber's rec is written anew: as REPLACE_VALUE when the write replaces a bag, else as a value that
            // appends to one
            final BiFunction<Poly<?, ?>, Object, Poly<?, ?>> anew = Poly.REPLACE_VALUE == operation ? Poly.REPLACE_VALUE : Poly.IMMUTABLE;
            final List<fURI> taking = bundle.type().fibers().stream().filter(fiber -> writtenBack(fiber)
                    && reach(bundle, fiber).stream().anyMatch(member -> holds(member, key))).toList();
            Rec written = moved(bundle, taking, member -> !holds(member, key) ? member
                    : (Rec) anew.apply(member, MRec.rec(new LinkedHashMap<>(member.jvm())).at(key, value, anew).jvm()));
            if (taking.isEmpty() || holds(bundle, key))
                written = written.at(key, value, operation);
            return (Rec) operation.apply(bundle, written.jvm());
        }

        /**
         * A PLACE A SLOT NAMES: its path from the bundle and what the recs hold there. The path is null for the bundle
         * itself, which a span's power 0 and its empty word name, and for a holder the converse reaches, another value at
         * its own address.
         */
        record Place(fURI path, Obj value) {
        }

        /**
         * THE PLACES A SLOT NAMES. A slot is a bracket entry, {@code {point}slot{span}}, and its span is a power of its
         * path (Marko, 2026-12-15: "person[dojo{3}]::T means you are looking at fiber dojo/dojo/dojo"), a range the sum
         * of its powers (Definition 3 of the span and point coefficient algebra): {@code child{1,3}} names child,
         * child/child and child/child/child, and a branch names each of its words, {@code {left,right}{2}} the four of
         * left/left through right/right. The traversal takes the slot's words one step past the places it reached (Theorem
         * 10), each at a rec's own level or a lst's index, so a node that is itself a bundle answers its own fields, and
         * it halts where no place holds a further step (Corollary 8): a list's last node has no next. Power 0 is the
         * bundle itself, and the empty word ({@code {,next}}, the identity) steps nowhere, so a span over it is the
         * binomial sum, {@code {,next}{2}} the bundle once, next twice and next/next once, and an unbounded one reaches
         * each place infinitely often and is refused. A slot with no span is its one place, its path stepped the same
         * way, or read through its pattern or scheme ({@link #writtenBack}). The traversal follows what the recs hold, not
         * what they read through a reference. It is a traversal of its own beside the run traversal of a spanned read
         * ({@code [a=>[a=>5]].{0,3}>>a}, {@link Inst.Helper#runs}), since a slot steps at each rec's own level and
         * keeps each place's path for a write to be received at. Its negative powers are {@link #holders}.
         */
        static List<Place> places(final Rec bundle, final fURI slot, final boolean auto) {
            // a slot with neither a span nor a branch is its one place; a branch with no span is its words, once. A
            // place is read at its path, the slot's coefficients aside: its point is the point coefficient a type requires there
            if (slot.p().isOne() && !slot.basePath().hasBranches()) {
                final fURI path = slot.basePath();
                // An immediate child selector names one place per matching key. Keep a bag at a
                // single key whole, just as for a named fiber. Deeper paths retain their usual fold.
                if (path.equals(ALL) || path.equals(PLUS_FURI))
                    return bundle.jvm().entrySet().stream()
                            .filter(entry -> path.equals(ALL) || !entry.getKey().isUri() || !entry.getKey().uriValue().hasLocation())
                            .map(entry -> new Place(entry.getKey().isUri() ? entry.getKey().uriValue() : path,
                                                    Poly.Helper.autoToggle(bundle, entry.getValue(), auto)))
                            .toList();
                if (path.hasHost('+') && path.segmentLength() == 0 && !path.hasScheme() && !path.hasMachine() && !path.hasPort())
                    return bundle.jvm().keySet().stream().filter(key -> key.isUri() && key.uriValue().hasLocation())
                            .map(key -> fURI.Step.of(key.uriValue()).first()).distinct()
                            .filter(hop -> hop.bimatches(path))
                            .map(hop -> new Place(hop, Rec.Helper.atToggle(bundle, uri(hop), auto))).toList();
                return List.of(new Place(path, !writtenBack(slot) || 1 == path.segmentLength()
                        ? Rec.Helper.atToggle(bundle, uri(path), auto) : ownAt(bundle, path, auto)));
            }
            final List<fURI> words = slot.basePath().branches().toList();
            final Long least = slot.p().min();
            final long from = null == least ? 0L : Math.max(0L, least);
            final Long to = slot.p().max();
            if (null == to && words.stream().anyMatch(word -> word.segments().isEmpty()))
                throw MTronException.of("%s spans the empty word without bound, so it reaches each place infinitely often", slot);
            final List<Place> places = new ArrayList<>();
            List<Place> level = List.of(new Place(null, bundle));
            for (long power = 0; !level.isEmpty() && (null == to || power <= to); power++) {
                if (power >= from)
                    places.addAll(level);
                final List<Place> next = new ArrayList<>();
                for (final Place place : level)
                    for (final fURI word : words) {
                        final Obj held = ownAt(place.value(), word, false);
                        if (!held.isNoObj())
                            next.add(new Place(word.segments().isEmpty() ? place.path()
                                    : null == place.path() ? word : place.path().extend(word), held));
                    }
                level = next;
            }
            return places;
        }

        /**
         * THE HOLDERS A SLOT'S NEGATIVE POWERS NAME, its converse (Definition 5): the values the bundle was read from
         * (Marko, 2026-12-15: "you'd get the human by dereferencing the retraction of the uri you used to access the
         * ninja"). Power -1 is each value that holds the bundle through a word of the slot, the bundle's address
         * retracted by the word and read, power -2 each value that holds those, and so on down the span, so
         * {@code child{-1,1}} reads the parent, the node and its children (Corollary 10), and a value held through two
         * of the words has a holder through each. A value with no address has no holder: a literal, or a copy {@code *}
         * detaches from its address, where {@code @arthur/mount} and the anchored chain {@code @arthur>>mount} keep it.
         * Nor has a value whose address ends in no word of the slot: it was not reached through it. A holder is another
         * value at its own address, so it is read and never written. The climb ends where an address holds no word
         * above it; an unbounded span over the empty word, which retracts nothing, is refused.
         */
        static List<Place> holders(final Rec bundle, final fURI slot) {
            final Long least = slot.p().min();
            if (null != least && 0L <= least)
                return List.of();
            final List<fURI> words = slot.basePath().branches().toList();
            if (null == least && words.stream().anyMatch(word -> word.segments().isEmpty()))
                throw MTronException.of("%s spans the empty word without bound, so it reaches each place infinitely often", slot);
            final Long to = slot.p().max();
            final List<Place> holders = new ArrayList<>();
            List<Obj> level = List.of(bundle);
            for (long power = -1; !level.isEmpty() && (null == least || power >= least); power--) {
                final List<Obj> next = new ArrayList<>();
                for (final Obj value : level)
                    next.addAll(above(value, words));
                if (null == to || power <= to)
                    next.forEach(holder -> holders.add(new Place(null, holder)));
                level = next;
            }
            return holders;
        }

        /**
         * WHAT HOLDS A VALUE THROUGH THE WORDS: for each word its address ends in, the address retracted by the word,
         * read and anchored there, as {@code @} anchors, so the converse climbs on from it.
         */
        private static List<Obj> above(final Obj value, final List<fURI> words) {
            final fURI address = value.vid();
            if (null == address)
                return List.of();
            final List<String> segments = address.segments();
            final List<Obj> holders = new ArrayList<>();
            for (final fURI word : words) {
                final List<String> steps = word.segments();
                if (segments.size() > steps.size()
                        && segments.subList(segments.size() - steps.size(), segments.size()).equals(steps)) {
                    final fURI retracted = address.retract(steps.size());
                    final Obj holder = Space.Helper.anchorRead(Machine.read(retracted), retracted);
                    if (!holder.isNoObj())
                        holders.add(holder);
                }
            }
            return holders;
        }

        /**
         * WHAT A SLOT REACHES: each obj at a place it names past the bundle itself, as the recs hold it. The holders its
         * converse reaches are not climbed to: they are read and never written.
         */
        static List<Obj> reach(final Rec bundle, final fURI slot) {
            return places(bundle, slot, false).stream().filter(place -> null != place.path())
                    .flatMap(place -> place.value().stream()).toList();
        }

        /**
         * THE BUNDLE'S FIELDS WITH EACH REC THE SLOTS REACH MOVED by {@code move}, once however many of them reach it,
         * in a plain copy of the bundle's fields. The places the slots name ({@link #places}) are gathered into one tree
         * of paths, and the fields are rebuilt along it a step at a time, each holder at its own level and taken back
         * with what it holds moved, as a new value.
         */
        static Rec moved(final Rec bundle, final Collection<fURI> slots, final UnaryOperator<Rec> move) {
            final Paths paths = new Paths();
            for (final fURI slot : slots)
                for (final Place place : places(bundle, slot, false))
                    if (null != place.path())
                        paths.place(place.path().segments());
            Rec result = MRec.rec(new LinkedHashMap<>(bundle.jvm()));
            for (final Map.Entry<String, Paths> step : paths.below.entrySet()) {
                final Obj held = Rec.Helper.atToggle(result, uri(step.getKey()), false);
                if (!held.isNoObj())
                    result = result.at(uri(step.getKey()), moved(held, step.getValue(), move), Poly.REPLACE_VALUE);
            }
            return result;
        }

        private static Obj moved(final Obj holder, final Paths paths, final UnaryOperator<Rec> move) {
            return objs(holder.stream().map(member -> {
                if (!member.isPolyStruct())
                    return member;
                // a rec is stepped into and rebuilt at its own level, a lst at its index
                Poly<?, ?> poly = paths.place && member.isRec() ? move.apply(member.asRec()) : member.<Poly<?, ?>>as();
                for (final Map.Entry<String, Paths> step : paths.below.entrySet()) {
                    final Obj at = uri(step.getKey());
                    final Obj held = poly.isRec() ? Rec.Helper.<Obj>atToggle(poly.asRec(), at, false) : poly.<Obj>atDirect(at);
                    if (held.isNoObj())
                        continue;
                    final Obj next = moved(held, step.getValue(), move);
                    poly = poly.isRec()
                            ? Poly.IMMUTABLE.apply(poly, MRec.rec(new LinkedHashMap<>(poly.asRec().jvm())).at(at, next, Poly.REPLACE_VALUE).jvm())
                            : poly.at(at, next, Poly.REPLACE_VALUE);
                }
                return poly;
            }).toList());
        }

        /**
         * A tree of paths, a step at a time, each node marked where a slot names a place.
         */
        private static final class Paths {
            private boolean place;
            private final Map<String, Paths> below = new LinkedHashMap<>();

            private void place(final List<String> segments) {
                Paths node = this;
                for (final String segment : segments)
                    node = node.below.computeIfAbsent(segment, step -> new Paths());
                node.place = true;
            }
        }

        /**
         * What the polys {@code holder} holds hold at {@code path}, a step at a time, each at a rec's own level, its
         * fields and not its fibers', or at a lst's index.
         */
        private static Obj ownAt(final Obj holder, final fURI path, final boolean auto) {
            Obj at = holder;
            for (final String segment : path.segments()) {
                final Obj key = uri(segment);
                at = objs(at.stream().filter(member -> member.isRec() || member.isLst())
                        .flatMap(member -> ownAt(member, key, auto).stream()));
            }
            return at;
        }

        /**
         * What a rec holds at {@code key} at its own level, or a lst at its index.
         */
        private static Obj ownAt(final Obj poly, final Obj key, final boolean auto) {
            return poly.isRec() ? Rec.Helper.<Obj>atToggle(poly.asRec(), key, auto) : Lst.Helper.<Obj>atToggle(poly.asLst(), key, auto);
        }

        /**
         * DOES THIS REC HOLD THE KEY AT ITS OWN LEVEL, its fields and not its fibers'? Anything else holds no key.
         */
        static boolean holds(final Obj rec, final Obj key) {
            return rec.isRec() && !Rec.Helper.atToggle(rec.asRec(), key, false).isNoObj();
        }

        /**
         * THE OBJ A TYPE JUDGES: a bundle's own fields, none of its fibers' keys, and any other obj as it is: a fiber's
         * keys answer reads, never a structure check. The view has no address, since an obj built at an address is written
         * there.
         */
        public static Obj own(final Obj obj) {
            return obj.isRec() && isBundle(obj.tid()) ? MRec.rec(obj.<Map<Obj, Obj>>jvm(), REC_TID, null) : obj;
        }

        /**
         * IS THIS TID A BUNDLE'S TYPE? A plain rec's never is, before the machine is up no type is read, and a type
         * that cannot be determined (a bracket its declaration no longer names) is no bundle's: its rec reads as a rec.
         */
        public static boolean isBundle(final fURI tid) {
            if (null == tid || REC_TID.basePath().equals(tid.basePath()) || !Machine.loaded())
                return false;
            try {
                return isBundle(T(tid));
            } catch (final MTronException e) {
                return false;
            }
        }

        /**
         * IS THIS VALUE A BUNDLE? A rec of a named FIBERED declaration ({@link #isBundle(Type)}).
         */
        public static boolean isBundle(final Obj lhs) {
            return lhs.isRec() && isBundle(lhs.type());
        }

        /**
         * IS THIS A BUNDLE'S TYPE? A named FIBERED declaration ({@code rec[role]::T[…]@person}, instantiated as
         * {@code person[ninja]} or not). An anonymous bracket ({@code rec[k1,k2]}) names the fields a literal carries
         * and exposes no fibers.
         */
        public static boolean isBundle(final Type type) {
            return type.isFibered() && null != type.vid() && !type.vid().basePath().equals(type.tid().basePath())
                    && !type.fibers().isEmpty();
        }

        /**
         * THE INSTRUCTION A CALL ON {@code lhs} REFERS TO, given {@code cinst}, the one it resolved to there: itself,
         * unless {@code lhs} is a bundle that is not the subject of {@code cinst} ({@link #applicable}) — then it is
         * the LIFT of the call ({@link FiberedRec#lift}).
         *
         * @param lhs   the value the call is applied to
         * @param cinst the instruction the call resolved to against {@code lhs} (noobj, or f-less, when none bound)
         * @param inst  the call before resolution
         * @return {@code cinst}, or its lift on a bundle
         */
        public static Inst resolve(final Obj lhs, final Inst cinst, final Inst inst) {
            return !isBundle(lhs) || applicable(true, lhs, cinst, inst) ? cinst : lift(inst);
        }

        /**
         * The same question when code compiles, asked of the TYPE the call's values have: a call a bundle's type binds
         * through one of its fibers compiles to the LIFT of the call, never to the overload bound for that one fiber.
         *
         * @param type  the type the call is resolved against
         * @param cinst the instruction the call resolved to against {@code type}
         * @param inst  the call before resolution
         * @return {@code cinst}, or its lift on a bundle's type
         */
        public static Inst resolve(final Type type, final Inst cinst, final Inst inst) {
            // A SPANNED CALL STAYS FOR RUN TIME (2026-12-15): its runs are traversed on the bundle (Inst.Helper.runs),
            // each run lifted when it is resolved, so a negative run builds its converse from the call's own arguments
            // and a run after a projection resolves on what the projection answered
            return !isBundle(type) || applicable(true, type, cinst, inst) ? cinst
                    : inst.tid().s().isOne() ? lift(inst) : inst;
        }

        /**
         * THE RANGE THE CALLER WROTE ({@code hurt?ninja<=(2)}), as a call that reaches the bundle unbound carries it. A
         * call the compiler bound before it reached the bundle carries its overload's own range, which decides nothing.
         * A lane that ships a call bound against a type it could not see ({@code #}) states that overload's range on
         * it, which reads as written on the machine it reaches: an open gap.
         *
         * @return the written range, or null when the call is bound, writes none, or writes a generic or pattern range
         */
        public static Type written(final Inst inst) {
            if (inst.hasf() || !inst.hasRng())
                return null;
            final fURI named = Obj.Helper.specificTypeId(inst.rng());
            return named.isGeneric() || named.hasPattern() ? null : inst.rng();
        }

        /**
         * The LIFT of a call: it carries the CALL, unbound, so every fiber resolves its own overload of it (the
         * parallel fibers) — an instruction bound for one subject would be offered to fibers it is not about. It takes
         * any obj and answers any number (the bundle when it lifts, the results when it projects, a value that is no
         * bundle the call's own answer), so a stream of several types lifts member by member.
         * That signature is no contract a lane writes onto the call it ships ({@code Rewriter.Helper}), so the call
         * travels as written and the machine it reaches lifts it again. What the lift answers on a bundle's type is
         * {@link #range}, which types the call after it when code compiles.
         * <p>
         * THE CALL'S POINT IS THE LIFT'S (Marko, 2026-12-15): a point copies the whole lifted call, so the lift carries
         * it and every fiber takes the call without it: {@code hurt{3}(2)} on a duo is three duos each hurt once, not
         * each ninja tripled. A span is traversed on the call before the call meets the bundle ({@link Inst#apply}), so
         * each of its runs is a lift of its own and the runs keep the fibers together. A value the lift is handed that
         * is no bundle, as a projection's answer is, takes the call itself.
         */
        private static Inst lift(final Inst inst) {
            final fURI called = inst.tid();
            final Inst step = inst.tid(called.cLess());
            return instC(called.basePath().dom(ALL).rng(ALL_STAR).p(called.p()), lst(), (lhs, lifted) -> {
                // the call constructs its literals once, before any fiber takes it, as an instruction applied does
                // (Inst.Helper.construct): the lift runs it through the processor, past Inst.apply
                Inst.Helper.construct(step);
                return isBundle(lhs) ? fiberedRec(lhs.asRec()).lift(step) : Processor.Helper.apply(lhs, step);
            });
        }

        /**
         * THE LIFT ({@link FiberedRec#lift}) AT EVERY PLACE THE BUNDLE'S SLOTS NAME past the bundle itself
         * ({@link #places}): a slot's one place, and each place its span or its branch reaches, a fiber of its own (Marko,
         * 2026-12-15: "person[dojo{3}]::T means you are looking at fiber dojo/dojo/dojo"), and a place two slots reach
         * takes the call once, as a write is received once. THE PARALLEL FIBERS: each place responds to the call on what the bundle
         * held there as it was read, and each answer goes back where the place was, so the places below one are grafted
         * into each of its answers that still holds them. ONE LEVEL DEEP: a place resolves the call against the object it
         * holds, so a node that is itself a bundle is applied to as itself and never lifted again, and a holder the
         * converse reaches is another value at its own address, which the call never meets. A place that holds several
         * answers member by member, each member at the count it holds, so copies of one value are folded whole, and
         * holds its answers as they came, each member keeping what is below it. The matches of a pattern are a stream,
         * which the call takes whole.
         */
        public static Obj lift(final FiberedRec bundle, final Inst inst) {
            // A RANGE THE CALLER WRITES DECIDES (Marko, 2026-12-15): ?human<= (the bundle's type) lifts and ?ninja<= (any
            // other) projects, its answers held to that range. It is read from a call that reaches the bundle unbound, as
            // a written call does: a call the compiler bound ahead of the bundle (a stream's member, typed #) carries its
            // overload's own range, which decides nothing, so start(*kai,*jin).hurt(2) lifts. The places take a written
            // range's call without it
            final Type written = written(inst);
            final Lift lift = new Lift(null != written ? inst.tid(inst.tid().removeQ(RNG)) : inst);
            final Paths paths = new Paths();
            for (final fURI fiber : bundle.fibers()) {
                // A NAMESPACE-QUALIFIED OR PATTERNED FIBER IS NEVER HELD: it belongs to the wild fiber (`rec[geo:+]`), and
                // the rec it wraps is a feature whose geometry ANSWERS, so the result APIs rather than being written
                // back
                if (!writtenBack(fiber))
                    for (final Place place : places(bundle, fiber, true))
                        lift.answer(place.value(), false);
                else
                    for (final Place place : places(bundle, fiber, false))
                        if (null != place.path())
                            paths.place(place.path().segments());
            }
            final List<Obj> bundles = lift.ways(MRec.rec(new LinkedHashMap<>(bundle.jvm())), paths);
            if (null != lift.fail)
                return lift.fail;
            if (lift.answers.isEmpty())
                return noobj();
            final boolean lifts = null != written ? bundle.testByID(Type.Helper.unit(written)) : lift.keeps;
            if (lifts && !lift.keeps)
                return fail("%s asks for the bundle, but a fiber's answer is no longer its type or the fiber is never"
                        + " written back", inst);
            if (!lifts) {
                // the results of the instruction, summed (fight: ninja => str answers the str), of the written range if any
                final Obj projected = objs(lift.answers.stream().filter(answer -> !answer.isNoObj()).iterator());
                final Obj range = null != written ? Type.Helper.unit(written) : null;
                return null != range && projected.stream().anyMatch(answer -> !Type.Helper.unit(answer).test(range))
                        ? fail("%s projects to %s, which is not of its written range", inst, projected)
                        : projected;
            }
            // one bundle at one copy is the call's one answer: the bundle as it was read, its fibers moved, written back at
            // its address. Several, or copies, are values, and none of them is written back
            if (1 == bundles.size() && bundles.getFirst().c().isOne())
                return bundle.clone(bundles.getFirst().jvm(), bundle.tid(), bundle.vid());
            return objs(bundles.stream().map(one -> bundle.clone(one.jvm(), bundle.tid(), null).c(c -> c.mult(one.c()))));
        }

        /**
         * ONE LIFT ALONG THE PLACES: the call, every answer it gave, whether each kept its place's type at a place the
         * bundle writes back, and the first uncaught fail.
         */
        private static final class Lift {
            private final Inst step;
            private final List<Obj> answers = new ArrayList<>();
            private boolean keeps = true;
            private Obj fail;

            private Lift(final Inst step) {
                this.step = step;
            }

            /**
             * WHAT THE CALL ANSWERS ON WHAT A PLACE HOLDS: null where the call is not about it
             * ({@link Helper#applicable}) or a call before it failed.
             */
            private Obj answer(final Obj member, final boolean back) {
                if (null != this.fail)
                    return null;
                // ONE LEVEL DEEP: a place resolves the call against the object it holds, so a bundle there is applied to
                // as itself and never lifted again
                final Inst cinst = this.step.hasf() ? this.step : this.step.resolve(member);
                if (!applicable(false, member, cinst, this.step))
                    return null;
                // a SPANNED call traversals its runs on the member (Inst.Helper.runs); any other call is invoked as bound, on
                // the member at the count it holds, so a reducer folds every copy
                final Obj rhs = cinst.tid().s().isOne() ? Processor.Helper.invoke(member, cinst, this.step) : cinst.apply(member);
                if (rhs.isUncaughtFail()) {
                    this.fail = rhs;
                    return null;
                }
                // A FIBER THAT CHANGES TYPE MAKES THE CALL A PROJECTION (Marko, 2026-11-09), judged by type alone: a count
                // is no type (Marko, 2026-12-15), so each answer is compared as one copy. Asked of the place, never of the
                // rebuilt bundle: a bundle is also what any of its fibers is, so the bundle's own test passes on another
                // fiber's account
                final Obj type = Type.Helper.unit(member.type());
                this.keeps = this.keeps && back && rhs.stream().allMatch(answer -> Type.Helper.unit(answer).test(type));
                this.answers.add(rhs);
                return rhs;
            }

            /**
             * THE WAYS A VALUE COMES BACK, traversed along {@code paths}. Where it holds one copy, its member's ways, each
             * counted by the copies it came at (A COUNT IS NO TYPE, Marko, 2026-12-15), so a place that answers nothing
             * leaves no way and one that answers several a way for each. Where it holds several, the one way that holds
             * every member's ways as they came. None once an answer changed its place's type: the call projects, and no
             * bundle is built.
             */
            private List<Obj> ways(final Obj held, final Paths paths) {
                final List<Obj> ways = Obj.Helper.copies(held).isOne() ? this.member(held, paths)
                        : List.of(objs(held.stream().flatMap(member -> this.member(member, paths).stream()).iterator()));
                return this.keeps ? ways : List.of();
            }

            /**
             * THE WAYS ONE MEMBER COMES BACK: the call's answers on it, at the count it holds, so copies of one value are
             * folded whole, where it is a place the call is about, else the member itself, each with what the member
             * held below grafted in.
             */
            private List<Obj> member(final Obj member, final Paths paths) {
                final Obj answers = paths.place ? this.answer(member, true) : null;
                return this.below(member, null == answers ? List.of(member) : answers.stream().toList(), paths);
            }

            /**
             * EACH WAY WITH EVERY COMBINATION OF THE WAYS OF WHAT {@code member} HOLDS BELOW, grafted at the step that
             * holds them, where the way still holds that step. A place is read through a reference, as the lift reads a
             * fiber; a step on the way to one, as the recs hold it.
             */
            private List<Obj> below(final Obj member, final List<Obj> bases, final Paths paths) {
                List<Obj> ways = bases;
                if (!member.isRec() && !member.isLst())
                    return ways;
                for (final Map.Entry<String, Paths> step : paths.below.entrySet()) {
                    final Obj at = uri(step.getKey());
                    final Obj held = ownAt(member, at, step.getValue().place);
                    if (held.isNoObj())
                        continue;
                    final boolean single = Obj.Helper.copies(held).isOne();
                    final List<Obj> below = this.ways(held, step.getValue());
                    final List<Obj> grafted = new ArrayList<>();
                    for (final Obj way : ways) {
                        if (!way.isRec() && !way.isLst() || ownAt(way, at, false).isNoObj()) {
                            grafted.add(way);
                            continue;
                        }
                        for (final Obj value : below) {
                            final Obj put = single ? Obj.Helper.oneCopy(value) : value;
                            final Obj one = way.isRec()
                                    ? (Obj) Poly.IMMUTABLE.apply(way.asRec(), MRec.rec(new LinkedHashMap<>(way.asRec().jvm()))
                                    .at(at, put, Poly.REPLACE_VALUE).jvm())
                                    : way.asLst().at(at, put, Poly.REPLACE_VALUE);
                            grafted.add(single && !Obj.Helper.copies(value).isOne() ? one.c(c -> c.mult(Obj.Helper.copies(value))) : one);
                        }
                    }
                    ways = grafted;
                }
                return ways;
            }
        }

        /**
         * WHAT A LIFT ANSWERS ON A BUNDLE'S TYPE (Marko, 2026-12-15: "it forces the compiler to type hurt as
         * hurt?human<=human()"), asked of each fiber's TYPE as {@link FiberedRec#lift} asks each fiber's value: the
         * compiler types the call after a lift by it, so that call resolves against the bundle and lifts as it compiles
         * too. A lift answers the bundle, counted by the PRODUCT of the counts its fibers answer, one bundle for each
         * combination ({@code slay}'s {@code {?}} on each of two ninjas leaves a duo or none). A projection answers the
         * SUM of its fibers' answers, of the range the caller wrote, else of the answers' common type. It is the
         * compiler's knowledge, never the lift's contract: the lift takes any obj ({@link #lift(Inst)}).
         * <p>
         * Only what the run time is bound to do is typed. A fiber that may be absent ({@link Type.Helper#optional}) may
         * leave nothing to lift. An overload that declares no range answers a type nobody knows, and one whose range is
         * wider than its fiber's type but of the same form ({@code heal: ninja => rec}) may or may not keep the fiber.
         *
         * @param bundle the bundle's type the call is resolved against
         * @param call   the call as written
         * @return the range, or null when the run time decides it: the type gives its fibers no types, the call is
         * about none of them, a fiber it is about may be absent, or an answer's type is unknown or may or may not be
         * the fiber's
         */
        public static Type range(final Type bundle, final Inst call) {
            final List<fURI> names = bundle.fibers();
            final List<Type> fibers = bundle.recFibers();
            // a slot with a span or a branch reaches as many places as the value holds, which only the run time knows
            if (names.size() != fibers.size()
                    || names.stream().anyMatch(name -> !name.p().isOne() || name.basePath().hasBranches()))
                return null;
            final Type written = written(call);
            final Inst step = null == written ? call : call.tid(call.tid().removeQ(RNG));
            final List<Type> answers = new ArrayList<>();
            cInt product = cInt.ONE();
            cInt sum = cInt.ZERO();
            boolean keeps = true;
            for (int i = 0; i < fibers.size(); i++) {
                final Type fiber = Type.Helper.unit(fibers.get(i)).asType();
                // a fiber its declaration types loosely (any obj, a bare rec) may hold what the call is about
                if (fiber.isRootType() || REC_TID.basePath().equals(Obj.Helper.specificTypeId(fiber).basePath()))
                    return null;
                final Inst cinst = step.resolve(fiber);
                if (!applicable(false, fiber, cinst, step))
                    continue;
                final Type answer = cinst.rng();
                final Type unit = Type.Helper.unit(answer).asType();
                final boolean kept = unit.test(fiber);
                if (Type.Helper.optional(bundle, names.get(i)) || answer.isRootType()
                        || Obj.Helper.specificTypeId(answer).isGeneric()
                        || (!kept && unit.baseTypeID().basePath().equals(fiber.baseTypeID().basePath())))
                    return null;
                keeps = keeps && writtenBack(names.get(i)) && kept;
                answers.add(unit);
                product = product.mult(answer.c());
                sum = sum.plus(answer.c());
            }
            if (answers.isEmpty())
                return null;
            if (null != written ? bundle.testByID(Type.Helper.unit(written)) : keeps)
                return T(Obj.Helper.specificTypeId(bundle).cLess().s(null).c(product));
            final Type projected = null != written ? written : Type.Helper.findLCD(answers);
            return T(Obj.Helper.specificTypeId(projected).cLess().s(null).c(sum));
        }

        /**
         * IS A FIBER'S ANSWER WRITTEN BACK? A fiber whose path has a pattern ({@code rec[geo/+]}) or a scheme
         * ({@code rec[geo:+]}) reads several values, a feature whose geometry ANSWERS, so its results API rather
         * than going back into the bundle.
         */
        public static boolean writtenBack(final fURI fiber) {
            return !fiber.hasPattern() && !fiber.hasScheme();
        }

        /**
         * IS THE RESOLVED INSTRUCTION ABOUT THIS SUBJECT — the bundle, or one of its fibers? Each subject is offered
         * the instruction, and the type system says whether it is that subject's.
         * <ol>
         *   <li>The instruction did not resolve to a callable instruction (noobj, or an unresolved fallback with
         *       no function) — the subject simply does not receive it.</li>
         *   <li>A {@code typer} retypes its subject, so it is the bundle's alone and never lifted.</li>
         *   <li>A GENERIC/PATTERN domain ("any obj") is about every subject, the bundle first.</li>
         *   <li>A BASE-typed domain is about every subject whose own FORM it is: a {@code rec} domain reaches the
         *       BUNDLE (and a fiber that is a rec refinement, {@code ninja::T} being a {@code rec::T}); any other base
         *       domain reaches the fibers of that form ({@code ex::[o=>12].plus?<=int} adds at {@code o}, since the
         *       bundle is a rec, not an int). The match is on the base FORM, never on the type's name.</li>
         *   <li>Any other domain NAMES a type, and it reaches the subject whose own type identity is that name:
         *       the fiber's value for a typed call ({@code fight?<=ninja()}), the bundle for its own type
         *       ({@code ponder?<=person()}). The bundle is acceptable where a fiber's type is expected
         *       ({@link Type#recFibers()}), but that is TYPE ACCEPTANCE, NOT dispatch identity.</li>
         *   <li>A named domain that CARRIES PREDICATES names a STRUCTURAL type ({@code weaponed ->
         *       rec::T[?[weapon=>str::T]]}): it is about every FIBER whose OWN value is structured like it
         *       ({@link #ownsShape}). The BUNDLE answers by identity only: neither its own fields nor the acceptance
         *       it borrows from a fiber is an identity.</li>
         * </ol>
         * WHEN THE CALLER NAMES A DOMAIN ({@code ?<=ninja()}), that name is the subject, not the overload the
         * resolver happened to bind. An untyped call has nothing but the resolved instruction's own domain to go on.
         *
         * @param bundle    whether {@code candidate} is the BUNDLE itself (not one of its fibers)
         * @param candidate the value the instruction was resolved against
         * @param cinst     the instruction resolved against {@code candidate}
         * @param original  the instruction before resolution (its named domain, when any, is the subject)
         * @return true when the resolved instruction is about this subject, so it must be invoked
         */
        public static boolean applicable(final boolean bundle, final Obj candidate, final Inst cinst, final Inst original) {
            if (cinst.isNoObj())
                return false;
            // an as() inst is completed by the runtime when it carries no function: every other instance of the
            // no-function fallback is a resolution that could not determine a body
            if (!cinst.hasf() && !cinst.tid().basePath().equals(AS_INST_TID))
                return false;
            if (cinst.form() == Inst.Form.typer)
                return bundle;
            final Type dom = domain(cinst, original);
            final fURI domID = Obj.Helper.specificTypeId(dom);
            if (domID.isGeneric() || domID.hasPattern())
                return true;
            if (dom.isBaseType())
                return candidate.baseTypeID().basePath().equals(dom.baseTypeID().basePath());
            return candidate.testByID(dom) || (!bundle && ownsStructure(candidate, dom));
        }

        /**
         * The DOMAIN the instruction is about: the one the CALLER named ({@code ?<=ninja()}), else the resolved
         * instruction's own.
         */
        private static Type domain(final Inst cinst, final Inst original) {
            final fURI requestedID = original.hasDom() ? Obj.Helper.specificTypeId(original.dom()) : null;
            return null != requestedID && !requestedID.isGeneric() && !requestedID.hasPattern()
                    ? original.dom() : cinst.dom();
        }

        /**
         * IS THIS FIBER'S OWN VALUE SHAPED LIKE THE NAMED TYPE? A named type that carries predicates
         * ({@code weaponed -> rec::T[?[weapon=>str::T]]}) denotes the values that satisfy them, whatever their own
         * name, so it is asked of the value ITSELF. A nested bundle is judged with its declaration set aside — its own
         * fields, none of its fibers — since the acceptance a bundle borrows from a fiber is not its own structure.
         */
        private static boolean ownsStructure(final Obj candidate, final Type dom) {
            final List<Call> predicates = dom.predicateStack().stream().filter(pred -> !pred.isNoObj()).toList();
            if (predicates.isEmpty())
                return false;
            final Obj value = own(candidate);
            return predicates.stream().allMatch(pred -> !pred.dom(ALL_TYPE).apply(value).isNothing());
        }
    }
}
