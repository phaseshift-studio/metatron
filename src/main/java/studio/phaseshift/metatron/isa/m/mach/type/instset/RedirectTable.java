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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

import static studio.phaseshift.metatron.Tokens.M_ISA_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * ONE LEVEL'S SHORT NAMES (Marko, 2027-01-01: "::instset/redirect instead of ::mem/redirect"): each name to the homes
 * it may denote ({@code fURI.big()}), and each home to the name it is written by ({@code fURI.small()}). An instruction
 * set registers the names of its instructions and types as it is set up (AbstractInstSet), into the level of the machine
 * that imports it, so a machine's instruction set holds the names its instructions and types are read by
 * ({@link BasicInstSet#big}).
 * <p>
 * A NAME'S HOMES ARE A FACT, THE ONE IT RESOLVES TO A POLICY. Two schemas that name their types alike (modern's and
 * crew's {@code person/prop}) give a name two homes; which one it resolves to is the asking level's precedence (Marko,
 * 2027-01-01: "the precedence is at the instset URI level, NOT the individual instruction level",
 * {@link BasicInstSet#precedence}): the home under the first instruction-set URI it lists, the core instruction set's
 * ({@code /m}) before any, and where the precedence decides nothing, the /m home, then the shortest path, then the
 * text, as a name has always resolved.
 * <p>
 * The keys are raw fURIs, never objs: {@code big()} is asked from inside MObj's constructor, so a table keyed by obj
 * would build an obj to look itself up ({@link NameIndexRec} is the obj view, built on a read).
 */
final class RedirectTable {

    private static final GraphittyLogger LOG = Graphitty.log(RedirectTable.class);

    /**
     * THE ORDER A NAME'S HOMES ARE KEPT IN, the one it resolves by where no precedence decides: the core instruction set's
     * ({@code /m}) first, then the shortest path, then the text, so same-length homes coexist (a comparator that stopped
     * at the length would take two of them for one).
     */
    private static final Comparator<fURI> ORDER = Comparator
            .<fURI>comparingInt(home -> home.hasPrefix(M_ISA_TID) ? 0 : 1)
            .thenComparingInt(fURI::pathLength)
            .thenComparing(fURI::toString);

    /** each name's homes, in {@link #ORDER} */
    private final Map<fURI, List<fURI>> homes = new ConcurrentHashMap<>();
    /** each home's name, the one it is written by */
    private final Map<fURI, fURI> names = new ConcurrentHashMap<>();
    /** moved by every write, so a view of the table knows when it is stale */
    private final AtomicLong version = new AtomicLong();

    long version() {
        return this.version.get();
    }

    /**
     * A HOME FOR A NAME. A second home for a name is reported, unless a prefix binds one of them, as the import then
     * names its own. Registration and a rewrite of a name's homes are serialized, so neither drops the other's home.
     */
    synchronized void register(final fURI small, final fURI big, final Predicate<fURI> prefixed) {
        if (big.isRelative())
            return;
        final fURI home = big.basePath();
        this.homes.compute(small, (name, held) -> {
            final List<fURI> list = null == held ? new CopyOnWriteArrayList<>() : held;
            if (list.contains(home))
                return list;
            if (!list.isEmpty() && !prefixed.test(big) && list.stream().noneMatch(prefixed))
                LOG.warn("multiple redirects for {{b}}%s{{X}}: {{b}}%s {{g}}+ {{b}}%s{{X}} (consider a precedence or prefixing import)",
                        small, big, String.join(", ", list.stream().map(fURI::toString).toList()));
            list.add(position(list, home), home);
            return list;
        });
        // the home's path names it, as resolve() looks it up: a written form's query or coefficient is no part of it
        this.names.put(home, small);
        this.version.incrementAndGet();
    }

    private static int position(final List<fURI> list, final fURI home) {
        int at = 0;
        while (at < list.size() && ORDER.compare(list.get(at), home) <= 0)
            at++;
        return at;
    }

    /** A home a name no longer denotes; a name left with none is no name. */
    synchronized void unregister(final fURI small, final fURI big) {
        if (big.isRelative())
            return;
        final fURI home = big.basePath();
        this.homes.computeIfPresent(small, (name, held) -> {
            held.remove(home);
            return held.isEmpty() ? null : held;
        });
        this.names.remove(home);
        this.version.incrementAndGet();
    }

    /**
     * A NAME'S HOMES WRITTEN: they replace the homes it held, whose paths it writes no more, and none unbinds it.
     */
    synchronized void rewrite(final fURI name, final List<fURI> written) {
        this.homes.remove(name);
        this.names.values().removeIf(name::equals);
        final List<fURI> homes = new ArrayList<>(written.stream().map(fURI::basePath).distinct().toList());
        homes.sort(ORDER);
        if (!homes.isEmpty()) {
            this.homes.put(name, new CopyOnWriteArrayList<>(homes));
            homes.forEach(home -> this.names.put(home, name));
        }
        this.version.incrementAndGet();
    }

    /** A name's homes in {@link #ORDER}; none for a name this level does not hold. */
    List<fURI> homes(final fURI name) {
        final List<fURI> held = this.homes.get(name);
        return null == held ? List.of() : Collections.unmodifiableList(held);
    }

    /** Every name this level holds and its homes, as they stand. */
    Map<fURI, List<fURI>> rows() {
        final Map<fURI, List<fURI>> rows = new LinkedHashMap<>();
        this.homes.forEach((name, held) -> {
            if (!held.isEmpty())
                rows.put(name, List.copyOf(held));
        });
        return rows;
    }

    /**
     * A WRITTEN FORM RESOLVED AT THIS LEVEL: a name to the home the precedence gives it ({@code big}), else a home to its
     * name, the base path looked up and the rest of the written form carried over (its coefficient, query and span), its
     * poly's parts, its domain and its range resolved alike. A form this level names nothing of is returned as written.
     */
    fURI resolve(final fURI furi, final boolean big, final List<fURI> precedence) {
        if (!furi.hasPoly() && furi.isGeneric())
            return furi;
        final fURI named = big ? this.home(furi.basePath(), precedence) : this.names.get(furi.basePath());
        fURI temp = null == named ? furi : named;
        temp = furi.hasPoly()
                ? temp.poly(furi.poly().stream().map(part -> this.resolve(f(part), big, precedence)).map(fURI::toString).toList())
                : temp;
        temp = temp.p(furi.p()).q(furi.qMap()).s(furi.s());
        temp = furi.hasDom() ? temp.dom(this.resolve(furi.dom(), big, precedence)) : temp;
        temp = furi.hasRng() ? temp.rng(this.resolve(furi.rng(), big, precedence)) : temp;
        return temp;
    }

    /** The home a name resolves to under a precedence, null for a name this level does not hold. */
    private fURI home(final fURI name, final List<fURI> precedence) {
        final List<fURI> held = this.homes.get(name);
        return null == held ? null : first(held, precedence);
    }

    /**
     * THE HOME A PRECEDENCE GIVES a name of these homes: the one under the earliest instruction-set URI it lists, a home
     * of the core instruction set before any; among homes it ranks alike, the first in {@link #ORDER}. Null for none.
     */
    static fURI first(final List<fURI> homes, final List<fURI> precedence) {
        fURI first = null;
        int rank = Integer.MAX_VALUE;
        // a snapshot's iterator: a home removed meanwhile leaves no index behind it
        final Iterator<fURI> held = homes.iterator();
        while (held.hasNext()) {
            final fURI home = held.next();
            if (precedence.isEmpty())
                return home;
            final int at = rank(home, precedence);
            if (at < rank) {
                first = home;
                rank = at;
            }
        }
        return first;
    }

    /** the homes in the order a precedence gives them, the first the one the name resolves to */
    static List<fURI> ordered(final List<fURI> homes, final List<fURI> precedence) {
        if (precedence.isEmpty() || homes.size() < 2)
            return homes;
        final List<fURI> ordered = new ArrayList<>(homes);
        ordered.sort(Comparator.comparingInt(home -> rank(home, precedence)));
        return ordered;
    }

    private static int rank(final fURI home, final List<fURI> precedence) {
        if (home.hasPrefix(M_ISA_TID))
            return -1;
        for (int at = 0; at < precedence.size(); at++)
            if (home.hasPrefix(precedence.get(at)))
                return at;
        return precedence.size();
    }
}
