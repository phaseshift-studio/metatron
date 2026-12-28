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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.structure;

import studio.phaseshift.metatron.algebra.rewrite.LocationResolver;
import studio.phaseshift.metatron.algebra.rewrite.LocationResolver.ResolvedLocation;
import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.PlaceSet;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;

import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.HASH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_STRUCT_LANE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Assign the logical parts to places, in the order the read names them.
 */
public interface Assigner extends Component, Compiler.Stage<Rec> {

    @Override
    default Rec apply(final Obj source, final Report report) {
        if (report == Report.NoopReport.INSTANCE) return Compiler.Stage.super.apply(source, report);
        return report.within(() -> StructureCompiler.observe(ASSIGNER, source, report, () -> this.apply(source)));
    }

    @Override
    Rec apply(Obj source);

    /**
     * The route governing this address, or noobj when no placement route applies.
     */
    Obj route(fURI address);

    /**
     * Describe a routed read's addresses and the hash weights where known.
     */
    Rec placement(fURI address);

    final class Helper {

        private Helper() {}

        /**
         * Whether each ordered part carries a place and a read address.
         */
        public static boolean isPlacement(final Obj parts) {
            return parts.isLst() && parts.lstValue().stream().allMatch(part ->
                                                                               part.isRel() && part.asRel().first().isUri() && part.asRel().secondDirect().isUri());
        }

        /**
         * The span or point the process compiler found in the run.
         */
        public record Run(long min, long max, boolean point) {}

        /**
         * Arrange the lanes for a legal cut. Owners assign the lanes of an addressed seed. Otherwise the place set,
         * fan-out and demand choose the lanes. Home shares remain separate when dealing a seed, while a remote
         * authority gets one lane weighted by its shares. Resolve only against the supplied snapshot.
         */
        public static Rec lanes(final Lst ownerParts, final Env env, final Set<fURI> required, final PlaceSet candidates,
                                final int fanout, final boolean copy, final long members, final Run run, final Obj literal) {
            final boolean addressed = !ownerParts.isEmpty();
            final Rec owners = addressed ? StructureCompiler.Helper.groupOwners(ownerParts) : rec();
            final boolean deals = !addressed && null == run && !copy;
            final int cap = (int) Math.min(members, Integer.MAX_VALUE);
            final List<ResolvedLocation> shares = addressed ? List.of()
                    : shares(resolve(env, required, candidates), cap, deals ? Math.min(fanout, cap) : fanout);
            if (addressed ? owners.count() > fanout : shares.size() <= 1 && shares.stream().allMatch(ResolvedLocation::isLocal))
                return rec();

            final Map<fURI, Integer> places = new LinkedHashMap<>();
            owners.keys().forEach(owner -> places.put(owner.uriValue(), 1));
            shares.forEach(share -> places.merge(share.isLocal() ? fURI.Singleton.f("~") : share.authority(), 1, Integer::sum));
            final List<Map.Entry<fURI, Integer>> keys = places.entrySet().stream()
                    .flatMap(key -> !deals || !BranchInst.home(key.getKey()) ? Stream.of(key)
                            : Stream.generate(() -> Map.entry(key.getKey(), 1)).limit(key.getValue()))
                    .toList();
            final int lanes = null == run ? keys.size() : (int) Math.min(keys.size(), members);
            if (null != run && lanes < 2)
                return rec();
            final List<Obj> exponents = null == run ? List.of()
                    : run.point() ? splitEvenly(members, lanes) : splitByCost(run.min(), run.max(), lanes);
            final List<fURI> placed = routeKeys(keys, !literal.isNoObj());
            final Inst hash = instB(HASH_INST_TID, lst(lst(IntStream.range(0, keys.size())
                                                                   .mapToObj(r -> (Obj) uri(placed.get(r)).c(cInt.of(keys.get(r).getValue()))).toList())));
            final List<List<Obj>> parts = deals && !literal.isNoObj() ? deal(literal, hash, placed) : List.of();
            final List<Obj> layout = new ArrayList<>(lanes);
            for (int r = 0; r < lanes; r++) {
                if (!parts.isEmpty() && parts.get(r).isEmpty())
                    continue;
                final fURI place = keys.get(r).getKey();
                final Map<Obj, Obj> fields = new LinkedHashMap<>();
                fields.put(uri(PLACE), uri(place));
                fields.put(uri(KEY), uri(placed.get(r)));
                if (addressed)
                    fields.put(uri(FROM), owners.jvm().get(uri(place)));
                if (!literal.isNoObj())
                    fields.put(uri(START), parts.isEmpty() ? literal : objs(parts.get(r)));
                if (null != run)
                    fields.put(uri(SPAN), exponents.get(r));
                layout.add(rec(fields, MACH_STRUCT_LANE_TID, null));
            }
            // A literal dealt entirely to one home lane already runs where the original chain runs.
            if (!parts.isEmpty() && layout.size() == 1 && BranchInst.home(layout.getFirst().asRec().atDirect(PLACE).uriValue()))
                return rec();
            return deals && literal.isNoObj() ? rec(PARTS, lst(layout), ROUTE, hash) : rec(PARTS, lst(layout));
        }

        private static List<fURI> routeKeys(final List<Map.Entry<fURI, Integer>> keys, final boolean literal) {
            final List<fURI> placed = new ArrayList<>(keys.size());
            for (final Map.Entry<fURI, Integer> key : keys) {
                final fURI place = key.getKey();
                final boolean home = BranchInst.home(place);
                final fURI named = literal && !home ? Network.Helper.nameOf(Machine.current().network(), place) : null;
                // Literal placement uses the peer's stable name when known. A runtime partition uses its authority.
                placed.add(null != named ? named : !home ? place : fURI.Singleton.f(LOCAL)
                        .extend(String.valueOf(placed.stream().filter(placedKey -> !placedKey.hasHost()).count())));
            }
            return placed;
        }

        private static List<List<Obj>> deal(final Obj literal, final Inst hash, final List<fURI> placed) {
            final List<List<Obj>> parts = new ArrayList<>(placed.size());
            final Map<fURI, List<Obj>> destinations = new LinkedHashMap<>();
            for (final fURI place : placed) {
                final List<Obj> part = new ArrayList<>();
                parts.add(part);
                destinations.putIfAbsent(place.one().qLess(), part);
            }
            literal.stream().forEach(member -> destinations.get(hash.apply(member).uriValue().one().qLess()).add(member));
            return parts;
        }

        /**
         * THE UNROLL INDEX, SPLIT BY WORK. A lane traversals its runs from the whole seed, each step once, the runs sharing their
         * steps (Inst.Helper.runs, Marko 2026-11-15), so a subrange {@code [a, b]} costs the {@code b} steps it traversals and
         * the {@code b - a + 1} runs it emits. No split shortens the top lane's traversal to {@code max}, so the work balances in
         * the runs: equal costs {@code b + (b - a + 1)} halve a lane's share at each lane up, the shares from the top being
         * {@code w, 2w, 4w, …} of the {@code 2^lanes - 1} parts. {@code {0,4}} over two lanes is {@code [0,2]} and
         * {@code [3,4]}, costing 5 and 6. Every range is non-empty and contiguous (a lane's program is one narrowed span),
         * and the ranges cover {@code [min, max]} exactly once.
         */
        private static List<Obj> splitByCost(final long min, final long max, final int lanes) {
            final List<Obj> ranges = new ArrayList<>(lanes);
            long start = min;
            for (int lane = 0; lane < lanes - 1; lane++) {
                // of the lanes left, this one holds 2^(left-1) of the 2^left - 1 parts of the runs left, and leaves a run to
                // each lane above it
                final int left = lanes - lane;
                final double share = (max - start + 1) * Math.pow(2, left - 1) / (Math.pow(2, left) - 1);
                final long end = Math.max(start, Math.min(start + Math.round(share) - 1, max - (left - 1)));
                ranges.add(lst(jnt(start), jnt(end)));
                start = end + 1;
            }
            ranges.add(lst(jnt(start), jnt(max)));
            return ranges;
        }

        /**
         * THE COPIES OF A POINT, SPLIT EVENLY. A point {@code {p}} is p copies of one term, each costing the same, so the
         * shares are contiguous runs of the copies {@code [1, p]} whose sizes differ by at most one: {@code {5}} over two
         * lanes is three copies and two.
         */
        private static List<Obj> splitEvenly(final long count, final int lanes) {
            final List<Obj> ranges = new ArrayList<>(lanes);
            long start = 1;
            for (int lane = 0; lane < lanes; lane++) {
                final long size = count / lanes + (lane < count % lanes ? 1 : 0);
                ranges.add(lst(jnt(start), jnt(start + size - 1)));
                start += size;
            }
            return ranges;
        }

        private static List<ResolvedLocation> resolve(final Env env, final Set<fURI> required, final PlaceSet places) {
            try {
                return LocationResolver.resolve(places, env, required);
            } catch (final Exception e) {
                return List.of();
            }
        }

        private static List<ResolvedLocation> shares(final List<ResolvedLocation> resolved, final int cap,
                                                     final int fanout) {
            final List<ResolvedLocation> ordered = new ArrayList<>(resolved.size());
            resolved.stream().filter(ResolvedLocation::isLocal).forEach(ordered::add);
            resolved.stream().filter(location -> !location.isLocal()).forEach(ordered::add);
            final List<ResolvedLocation> shares = new ArrayList<>();
            for (final ResolvedLocation location : ordered)
                for (int share = 0; share < asked(location, cap) && shares.size() < fanout; share++)
                    shares.add(location);
            return shares;
        }

        private static int asked(final ResolvedLocation location, final int cap) {
            final cInt demand = location.demand();
            final Long asked = null == demand.max() ? demand.min() : demand.max();
            if (null == asked)
                return Integer.MAX_VALUE == cap ? 1 : cap;
            return (int) Math.min(asked, cap);
        }

        /**
         * Literal destinations of a bare hash. A composed route can transform the key before hashing.
         */
        public static Obj hashPlaces(final Obj route) {
            final Inst call = route.isInst() ? route.asInst()
                    : route.isCode() && route.asCode().insts().size() == 1 ? route.asCode().insts().getFirst() : null;
            if (null == call || !HASH_INST_TID.equals(call.tid().basePath()))
                return noobj();
            final Obj places = call.arg(0);
            return places.isUri() && !places.uriValue().hasTemplates()
                    || places.isLst() && places.lstValue().stream().allMatch(place -> place.isUri() && !place.uriValue().hasTemplates())
                    ? places : noobj();
        }

        /**
         * WHETHER A PLANNER MAY RUN A ROUTE (Marko, 2026-12-17: a route runs on the access it places): a route to places
         * answers itself, and a call that is pure ({@link Call#isPure()}) answers a planner as it answers the access. Any
         * other call may answer otherwise when it runs, so only the access runs it.
         */
        public static boolean pure(final Obj route) {
            return route.isUri() || route.isCall() && route.<Call>as().isPure();
        }

        /**
         * The parts of a routed read, where a route a planner may run ({@link #pure}) sends it. A read through any other
         * route is planned whole.
         */
        public static List<fURI> routedParts(final fURI address, final Obj route) {
            return pure(route) ? Space.Helper.places(address) : List.of();
        }

        /**
         * Full addresses of the parts of a routed read, in route order.
         */
        public static List<fURI> parts(final Rec placement) {
            return placement.atDirect(PARTS).orElse(lst()).lstValue().stream()
                    .map(Obj::uriValue).toList();
        }

        /**
         * The same comparison used for the converse-and-join rewrite.
         */
        public static boolean samePlacement(final Rec left, final Rec right) {
            final Rec weights = left.atDirect(WEIGHTS).orElse(rec());
            return !weights.isEmpty() && weights.jvm().equals(right.atDirect(WEIGHTS).orElse(rec()).jvm());
        }

        /**
         * Pair a left read with its right read at each owner, preserving the left route order.
         */
        public static List<Map.Entry<fURI, fURI>> colocatedParts(final Rec left, final Rec right) {
            final List<fURI> rightParts = parts(right);
            return parts(left).stream().map(own -> Map.entry(own, rightParts.stream()
                    .filter(part -> part.origin().equals(own.origin()))
                    .findFirst().orElseThrow())).toList();
        }
    }
}
