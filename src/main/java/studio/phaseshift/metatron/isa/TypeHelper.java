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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.Tokens.REL_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.union_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A TYPE STORED IN SPACE HOLDS BELOW ITS ADDRESS AS ITS SPAN SAYS (Marko, 2026-12-04). Space.Helper reads what a poly
 * stored at an address holds below it; these read what a spanned type does. They live here until Space.Helper, which
 * is being reworked, can take them.
 */
public final class TypeHelper {

    private TypeHelper() {
        // static only
    }

    /**
     * THE OBJ WITH ITS SPAN WRITTEN IN PLACE: on its tid, and on a base type's vid too, since a base type is named by
     * its tid, coefficients and all ({@code {2}int::T} has the vid {@code {2}/m/int}), as Type.Helper.unit writes it; a
     * lst lays each index of a run with the span removed here (Lst.Helper.laid). A named type's vid is its name alone
     * ({@code {2}nat::T} has the vid {@code nat}: MType puts a requested span on the tid), so a span never reaches it,
     * spanned or not. A span of one is no span.
     *
     * @param obj  the obj, a type or a value
     * @param span its new span, none when null
     * @return the obj with that span
     */
    public static Obj span(final Obj obj, final cInt span) {
        final cInt written = null == span || span.isOne() ? null : span;
        final Obj spanned = obj.tid(obj.tid().s(written));
        return obj.isType() && null != obj.vid() && obj.vid().cLess().equals(obj.tid().cLess()) ? spanned.vid(obj.vid().s(written)) : spanned;
    }

    /**
     * The obj with the point given, a type named by its own tid renamed with it, as {@link #span} renames one.
     */
    private static Obj point(final Obj obj, final cInt point) {
        final Obj pointed = obj.tid(obj.tid().p(point));
        return obj.isType() && null != obj.vid() && obj.vid().cLess().equals(obj.tid().cLess()) ? pointed.vid(obj.vid().p(point)) : pointed;
    }

    /**
     * A UNION IS READ AS ITS MEMBERS (Marko, 2026-12-24): typeq returns a term whose type is a {@code union} of types as
     * those types, the term's span and point multiplying each member's own, as the expanded sum renders better and is the
     * same sum on the type ring, c·(a{2}+b) being a{2c}+b{c}: {@code {2}#{*}::T[union(a::T,b::T)]} reads as
     * {@code {2}a{*}::T} and {@code {2}b{*}::T}. Where no value is a member twice, union is the filter branch is
     * ({@code 1.union(int::T,real::T)} is {@code 1.branch(int::T,real::T)}); where members overlap, union keeps a value
     * once and branch once a member. Any other term is itself. Only typeq's results are expanded: a write is judged by the
     * union, one term, and a reader that decides by a declaration reads it as stored (QCollection.declaration).
     *
     * @param terms a declaration's terms, a term or a stream of them
     * @return the terms with each union expanded into its members
     */
    public static Obj expanded(final Obj terms) {
        return objs(terms.stream().flatMap(term -> term.isType() && term.asType().isUnionPredicate()
                ? term.asType().getUnionPredicate().stream().map(member -> {
                    final Obj spanned = span(member, member.tid().s().mult(term.tid().s()));
                    return point(spanned, member.tid().p().mult(term.tid().p()));
                })
                : Stream.of(term)).toList());
    }

    /**
     * WHAT A DECLARATION SAYS {@code depth} LEVELS BELOW ITS ADDRESS. Its span is a run of levels from its address down,
     * the address the first, and it holds where a run ends: a ranged span at the end of every run it ranges over, an exact
     * span at the end of its one run, as {@code 0.{0,10}plus(1)} answers 0 through 10 and {@code 0.{10}plus(1)} answers
     * 10 alone. So {@code {1,3}int::T} at x holds at x, x/+ and x/+/+ (the span sweeps the space), and {@code {3}int::T}
     * at x/+/+ alone, x free; {@code {0}} is the identity and holds nowhere. The point is what each level it reaches holds
     * in total, never raised by the span (Marko, 2026-12-05: "{1,3}int{2}::T ... says at each level for 3 steps, that
     * level has 2 integers"; in mtron {@code {n}a{c}} is c·aⁿ). The runs that reach below the address go on from there one
     * level shorter for each level down, {@code {lo,hi}} at depth d being {@code {max(lo-d,1),hi-d}} ({@code {1,2}int::T}
     * at x/a, {@code int::T} at x/a/b), and a term says nothing where none of its runs reaches. An address holds one term
     * per run of levels it declares (a stream of them), and each is read so. At its own address a declaration is as
     * declared. A negative span, a run up the tree, is not read yet.
     *
     * @param declared the declaration, a term or a stream of terms, each a type or a value
     * @param depth    how many levels below its address
     * @return the terms that reach there as they hold there, noobj where none does
     */
    public static Obj below(final Obj declared, final int depth) {
        if (0 == depth)
            return declared;
        return objs(declared.stream().map(term -> {
            final cInt runs = term.tid().s();
            return null != runs.max() && runs.max() - depth < 1L ? noobj() :
                    span(term, cInt.of(null == runs.min() ? 1L : Math.max(1L, runs.min() - depth), null == runs.max() ? null : runs.max() - depth));
        }).filter(term -> !term.isNoObj()).toList());
    }

    /**
     * THE NEAREST DECLARATION AT OR ABOVE AN ADDRESS: the address it is stored at and its terms, the store read raw,
     * its entries alone (a directReader, as Space.Helper.storedAt reads one), from the address up. The nearest entry
     * SHADOWS every one above it, whether or not its terms reach the address (Marko, 2026-12-04: "with shadowing x/a/b is
     * free. we are using spans to compress data"): a span is the declarations its runs would lay, compressed, and one
     * stored nearer the address replaces that part of the tree. Here Space.Helper.held differs: it reads on past an
     * entry that holds nothing at the address.
     *
     * @param address      the address
     * @param directReader the store's own entries
     * @return the declaring address and its terms, noobj terms (at the address) when none is stored on the way up
     */
    public static Space.IdObj nearest(final fURI address, final Function<fURI, Iterator<Space.IdObj>> directReader) {
        for (fURI at = address; at.segmentLength() > 0; at = at.retract(1)) {
            final Iterator<Space.IdObj> stored = directReader.apply(at);
            while (stored.hasNext()) {
                final Space.IdObj entry = stored.next();
                // a wildcard step of the address matches entries, and only the one at it is stored at it
                if (!at.hasPattern() || entry.furi().equals(at))
                    return entry;
            }
        }
        return Space.IdObj.of(address, noobj());
    }

    /**
     * WHAT HOLDS AT AN ADDRESS, as its {@link #nearest} declaration says there: the terms whose runs reach it
     * ({@link #below}), and below a lst, rec or rel type the declaration holds at a head above the address, its own
     * address or a level its span sweeps ({@code x/+?typeq -> lst[int,str]::T} makes each x/a a lst), the type's
     * {@link #slot} at it (Marko, 2026-12-05: "If they look at x/0, then an int::T ... x/1 a str::T"). It is read one
     * term a level, a union one term. ?typeq reads this, and the write check judges a part below a head that stores no
     * such poly by the same slot.
     *
     * @param nearest the nearest declaration at or above the address
     * @param address the address
     * @return the terms that hold there, noobj when none does
     */
    public static Obj held(final Space.IdObj nearest, final fURI address) {
        if (nearest.obj().isNoObj())
            return noobj();
        final int depth = address.segmentLength() - nearest.furi().segmentLength();
        final Stream<Obj> slots = IntStream.range(0, depth).boxed().flatMap(level -> {
            final fURI head = address.head(nearest.furi().segmentLength() + level);
            return below(nearest.obj(), level).stream()
                    .filter(term -> cInt.ONE().within(term.tid().s()))
                    .map(term -> slot(span(term, null), rest(head, address)))
                    .filter(type -> !type.isNoObj()).limit(1);
        });
        return objs(Stream.concat(below(nearest.obj(), depth).stream(), slots).toList());
    }

    /**
     * THE POLY A DECLARATION HOLDS AT A HEAD THAT HOLDS AN ADDRESS BELOW IT AS ITS PART, the declaration read at the
     * head (its own address, or a level its span sweeps, {@link #below}) (Marko, 2026-12-05:
     * "they need not write a lst[int,str]::T to edit index 0"): a lst type holds its indices, a name no index spells
     * lying beside the lst (Space.Helper.resolveWrite), and a rec or rel type each key. A write to the part is a write to
     * the poly, which judges it.
     *
     * @param nearest the head and the declaration's terms as they hold there
     * @param address the address
     * @return the lst, rec or rel term that holds the address, noobj when none does
     */
    public static Obj whole(final Space.IdObj nearest, final fURI address) {
        final fURI rest = rest(nearest.furi(), address);
        return 0 == rest.segmentLength() ? noobj() : nearest.obj().stream()
                .filter(term -> cInt.ONE().within(term.tid().s()))
                .filter(term -> holdsParts(term) && (!LST_TID.basePath().equals(term.tid().basePath()) || CommonUtil.isInt(rest.segments().getFirst())))
                .findFirst().orElse(noobj());
    }

    /**
     * WHETHER A TERM HOLDS PARTS BELOW ITS ADDRESS: a lst, rec or rel type, whose indices or keys are its own
     * ({@link #whole}), a rec type whatever its tid, and a union a member of which does.
     *
     * @param term a declared term
     * @return true for a lst, rec or rel type, or a union with one among its members
     */
    public static boolean holdsParts(final Obj term) {
        if (term.isType() && term.asType().isUnionPredicate())
            return term.asType().getUnionPredicate().stream().anyMatch(TypeHelper::holdsParts);
        final fURI kind = term.tid().basePath();
        return LST_TID.basePath().equals(kind) || REC_TID.basePath().equals(kind) || REL_TID.basePath().equals(kind)
                || (term.isType() && isRecType(term.asType()));
    }

    /**
     * THE PATH OF AN ADDRESS BELOW ONE AT OR ABOVE IT, relative and bare, as a poly at the upper address keys it: the
     * space's rest ({@link Space.Helper#rest}) without the query.
     *
     * @param above   the address at or above
     * @param address the address
     * @return the path between them, empty when they are one
     */
    public static fURI rest(final fURI above, final fURI address) {
        return Space.Helper.rest(above, address).qLess();
    }

    /**
     * WHAT A VALUE PUTS BELOW ITS ADDRESS, at every depth: each slot of the poly it holds, at the address its key names,
     * read as a read below the address reads it (Space.Helper's children walk: x -> [a=>[b=>1]] has x/a hold [b=>1] and
     * x/a/b hold 1), a stream's polys in their normal form (Poly.Helper.normal: a bag's recs fused), and what each of a
     * bag's other polys holds at one address read together there ({['s'],[1]} has x/0 hold {'s',1}). A type is no data,
     * and a value that is no poly puts nothing below its address.
     *
     * @param address the address the value is written at
     * @param value   the value
     * @return each address below with what it holds
     */
    public static Map<fURI, Obj> parts(final fURI address, final Obj value) {
        final Map<fURI, Obj> parts = new LinkedHashMap<>();
        Poly.Helper.normal(value).stream().filter(poly -> poly.isPoly() && !poly.isType())
                .forEach(poly -> poly.<Poly<?, ?>>as().indexedStream().filter(slot -> null != slot.jvm().get1()).forEach(slot -> {
                    final fURI key = f(slot.jvm().get0().jvm().toString());
                    if (key.segmentLength() > 0)
                        parts.merge(address.extend(key), slot.secondDirect(), (one, other) -> objs(Stream.concat(one.stream(), other.stream()).toList()));
                }));
        List.copyOf(parts.entrySet()).forEach(part -> parts.putAll(parts(part.getKey(), part.getValue())));
        return parts;
    }

    /**
     * WHAT A POLY TYPE DECLARES BELOW IT (Marko, 2026-12-05: under lst[int,str]::T at x, "if they look at x/0, then an
     * int::T ... x/1 a str::T"; 2026-12-24: "support all polys: lst, rec, rel"): each step of the path names a part, as a
     * value's parts lay out below its address (parts): a lst's index, read along the type's runs (lstSlot), a rec's key,
     * as its predicate declares it, whatever the type's tid (recSlot), and a rel's domain, past which the rest of its
     * path lies (relSlot). A union's part is the union of its members' parts, each read on as its member reads it. The
     * part a step names is read on with the next step. It declares nothing (noobj) where the type does not say what the
     * part is, and below anything but a lst, rec or rel type or a union of them.
     *
     * @param type the declared type, its span stripped
     * @param rest the path below the address it is declared at
     * @return the type declared at the path, noobj where none is
     */
    public static Obj slot(final Obj type, final fURI rest) {
        if (0 == rest.segmentLength())
            return type;
        if (!type.isType())
            return noobj();
        final Type at = type.asType();
        if (at.isUnionPredicate())
            return union(at.getUnionPredicate().stream().map(member -> slot(member, rest)).filter(part -> !part.isNoObj()).toList());
        final String step = rest.segments().getFirst();
        final Obj part = at.isTensored() ? lstSlot(at, step)
                : isRecType(at) ? recSlot(at, step)
                : at.isPathed() ? relSlot(at)
                : noobj();
        return part.isNoObj() ? noobj() : slot(part, rest.pretract(1));
    }

    /** a rec type, whatever its tid: its predicate is the rec of the keys it holds */
    static boolean isRecType(final Type type) {
        return type.isIsaPredicate() && type.isPredicateObj().isRec();
    }

    /** the types as one: none is noobj, one is itself, and more are their union, a type the union of itself and itself */
    static Obj union(final List<Obj> types) {
        final List<Obj> distinct = types.stream().distinct().toList();
        return distinct.isEmpty() ? noobj() : 1 == distinct.size() ? distinct.getFirst() : T(ALL, null, union_(distinct).tryToInst(), null);
    }

    /**
     * WHAT A FILTER BY A TYPE PASSES IS OF THAT TYPE (Marko, 2026-12-26: "isa(T) forces isa's rng to be T{?}"): the meet of
     * the type of what comes in and the type the filter tests, the type of what {@code ?T} lets pass. What comes in
     * within T keeps its own type (a person filtered by V is a person), a union meets T member by member (V filtered by
     * person is a person), a type T is within leaves those of T's members that are within it (a rec filtered by V is V),
     * and anything else is T (a rec filtered by person, or an int), as whatever passes is a T. Within is by name, along
     * the path to the root ({@link Type#pathIncludes}), as a join of types reads it (Type.Helper.findLCD).
     *
     * @param in   the type of what comes in, as a compile types it
     * @param type the type the filter tests
     * @return the type of what passes, at a count of one
     */
    public static Obj meet(final Obj in, final Type type) {
        final Type of = type.c(cInt.ONE()).asType();
        if (!in.isType())
            return of;
        final Type at = in.c(cInt.ONE()).asType();
        if (within(at, of))
            return at;
        if (at.isUnionPredicate())
            return union(at.getUnionPredicate().stream().map(member -> meet(member, of)).toList());
        // a type is the union of itself alone, so this reads T's members whatever form T has; T keeps its name when
        // all of them are within what comes in, or none is
        final List<Type> parts = of.getUnionPredicate();
        final List<Obj> members = parts.stream().filter(member -> within(member, at)).map(Obj.class::cast).toList();
        return members.isEmpty() || members.size() == parts.size() ? of : union(members);
    }

    /** whether every value of one type is a value of another: by name, and a union's when each of its members' is */
    private static boolean within(final Type in, final Type type) {
        if (in.isUnionPredicate())
            return in.getUnionPredicate().stream().allMatch(member -> within(member, type));
        if (type.isUnionPredicate())
            return type.getUnionPredicate().stream().anyMatch(member -> within(in, member));
        return in.pathIncludes(type);
    }

    /**
     * A lst type's slot at an index, read along its runs (Type.lstIndices, {span}T{mass}: a run of span indices, the
     * mass at each). An infinite run holds every index from where it starts, which closes the lst; an index past finite
     * runs (the lst's open tail), or one a ranged run may or may not reach (the data decides), has none.
     */
    private static Obj lstSlot(final Type lst, final String step) {
        if (!CommonUtil.isInt(step))
            return noobj();
        final long index = Long.parseLong(step);
        long start = 0L;
        for (final Type entry : lst.lstIndices()) {
            final cInt run = entry.tid().s();
            final long least = null == run.min() ? 0L : run.min();
            if (index >= start && (null == run.max() || index < start + least))
                return span(entry, null);
            if (!run.isExact())
                return noobj();
            start += least;
        }
        return noobj();
    }

    /**
     * A rec type's slot at a key, as its predicate declares it: the entry the key names, else the first whose key is a
     * type the key is ({@code uri{?}::T=>#::T}, the rec's open rest). The key's point is the part's too: an optional key
     * ({@code {?}skill}) names an optional part, which a delete may empty.
     */
    private static Obj recSlot(final Type rec, final String step) {
        final fURI key = f(step);
        final Rec shape = rec.isPredicateObj().asRec();
        return Stream.concat(
                        shape.elements().filter(entry -> entry.first().isUri() && !entry.first().isType()
                                && key.equals(entry.first().uriValue().cLess())),
                        shape.elements().filter(entry -> entry.first().isType()
                                && uri(key).test(Type.Helper.unit(entry.first()))))
                .findFirst()
                .map(entry -> point(entry.secondDirect(), entry.secondDirect().tid().p().mult(entry.first().c())))
                .orElse(noobj());
    }

    /**
     * A rel type's slot one step down, past its first vertex, as a rel lays out below its address ((a=>b) at x puts b at
     * x/a, and a=>b=>c puts b=>c there): its other vertex, or the rel of the vertices past the first. Any step reads so:
     * a segment does not say which domain value it spells (a str and a uri both read as a word), so the domain is the
     * data's to judge. A vertex that is a run of vertices ({@code rel[int,person{2}]}) leaves the step to the data.
     */
    private static Obj relSlot(final Type rel) {
        final List<Type> vertices = rel.relPaths();
        if (vertices.size() < 2 || vertices.stream().anyMatch(vertex -> !vertex.tid().s().isOne()))
            return noobj();
        final List<String> path = rel.tid().poly();
        return 2 == vertices.size() ? span(vertices.getLast(), null) : T(REL_TID.poly(path.subList(1, path.size())));
    }

    /**
     * THE TERMS WITHOUT SOME LEVELS: what stays of the terms stored at an address when a declaration there names those
     * levels, as a declaration replaces the levels it names and no other (Marko, 2026-12-05: a pattern declaration
     * writes "and/or updates" its head). A term the levels cut through keeps its levels on either side ({1,3}T without
     * {2} is T and {3}T), and a part that reaches no level, the identity {0} alone, is dropped.
     *
     * @param terms  a term or a stream of terms
     * @param levels the levels to remove
     * @return what is left, noobj when nothing is
     */
    public static Obj without(final Obj terms, final cInt levels) {
        final long cutLo = null == levels.min() ? 0L : levels.min();
        final Long cutHi = levels.max();
        return objs(terms.stream().flatMap(term -> {
            final cInt runs = term.tid().s();
            final long lo = null == runs.min() ? 0L : runs.min();
            final Long hi = runs.max();
            if ((null != hi && hi < cutLo) || (null != cutHi && lo > cutHi))
                return Stream.of(term);
            return Stream.of(lo < cutLo && cutLo - 1L >= 1L ? span(term, cInt.of(lo, cutLo - 1L)) : noobj(),
                    null != cutHi && (null == hi || hi > cutHi) ? span(term, cInt.of(cutHi + 1L, hi)) : noobj());
        }).filter(term -> !term.isNoObj()).toList());
    }
}
