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
 * ONE LEVEL'S SMALL URIS (Marko, 2027-01-01: "::instset/redirect instead of ::mem/redirect"): each small uri to the big
 * uris it may denote ({@code fURI.big()}), and each big uri to the small uri it is written by ({@code fURI.small()}). An
 * instruction set registers the small uris of its instructions and types as it is set up (AbstractInstSet), into the
 * level of the machine that imports it, so a machine's instruction set holds the small uris its instructions and types
 * are read by ({@link BasicInstSet#big}).
 * <p>
 * A SMALL URI'S BIG URIS ARE A FACT, THE ONE IT RESOLVES TO A POLICY. Two schemas that name their types alike (modern's
 * and crew's {@code person/prop}) give a small uri two big uris; which one it resolves to is the asking level's
 * precedence (Marko, 2027-01-01: "the precedence is at the instset URI level, NOT the individual instruction level",
 * {@link BasicInstSet#precedence}): the big uri under the first instruction-set URI it lists, the core instruction set's
 * ({@code /m}) before any, and where the precedence decides nothing, the /m one, then the shortest path, then the text,
 * as a small uri has always resolved.
 * <p>
 * The keys are raw fURIs, never objs: {@code big()} is asked from inside MObj's constructor, so a table keyed by obj
 * would build an obj to look itself up ({@link NameIndexRec} is the obj view, built on a read).
 */
final class RedirectTable {

    private static final GraphittyLogger LOG = Graphitty.log(RedirectTable.class);

    /**
     * THE ORDER A SMALL URI'S BIG URIS ARE KEPT IN, the one it resolves by where no precedence decides: the core
     * instruction set's ({@code /m}) first, then the shortest path, then the text, so big uris of one length coexist (a
     * comparator that stopped at the length would take two of them for one).
     */
    private static final Comparator<fURI> ORDER = Comparator
            .<fURI>comparingInt(big -> big.hasPrefix(M_ISA_TID) ? 0 : 1)
            .thenComparingInt(fURI::pathLength)
            .thenComparing(fURI::toString);

    /** each small uri's big uris, in {@link #ORDER} */
    private final Map<fURI, List<fURI>> bigs = new ConcurrentHashMap<>();
    /** each big uri's small uri, the one it is written by */
    private final Map<fURI, fURI> smalls = new ConcurrentHashMap<>();
    /** moved by every write, so a view of the table knows when it is stale */
    private final AtomicLong version = new AtomicLong();

    long version() {
        return this.version.get();
    }

    /**
     * A BIG URI FOR A SMALL URI. A second big uri for a small uri is reported, unless a prefix binds one of them, as the
     * import then names its own. Registration and a rewrite of a small uri's big uris are serialized, so neither drops the
     * other's big uri.
     */
    synchronized void register(final fURI small, final fURI big, final Predicate<fURI> prefixed) {
        if (big.isRelative())
            return;
        final fURI path = big.basePath();
        this.bigs.compute(small, (name, held) -> {
            final List<fURI> list = null == held ? new CopyOnWriteArrayList<>() : held;
            if (list.contains(path))
                return list;
            if (!list.isEmpty() && !prefixed.test(big) && list.stream().noneMatch(prefixed))
                LOG.warn("multiple redirects for {{b}}%s{{X}}: {{b}}%s {{g}}+ {{b}}%s{{X}} (consider a precedence or prefixing import)",
                        small, big, String.join(", ", list.stream().map(fURI::toString).toList()));
            list.add(position(list, path), path);
            return list;
        });
        // the big uri's path names it, as resolve() looks it up: a written form's query or coefficient is no part of it
        this.smalls.put(path, small);
        this.version.incrementAndGet();
    }

    private static int position(final List<fURI> list, final fURI big) {
        int at = 0;
        while (at < list.size() && ORDER.compare(list.get(at), big) <= 0)
            at++;
        return at;
    }

    /** A big uri a small uri no longer denotes; a small uri left with none is no small uri. */
    synchronized void unregister(final fURI small, final fURI big) {
        if (big.isRelative())
            return;
        final fURI path = big.basePath();
        this.bigs.computeIfPresent(small, (name, held) -> {
            held.remove(path);
            return held.isEmpty() ? null : held;
        });
        this.smalls.remove(path);
        this.version.incrementAndGet();
    }

    /**
     * A SMALL URI'S BIG URIS WRITTEN: they replace the big uris it had, which it writes no more, and none unbinds it.
     */
    synchronized void rewrite(final fURI small, final List<fURI> written) {
        this.bigs.remove(small);
        this.smalls.values().removeIf(small::equals);
        final List<fURI> bigs = new ArrayList<>(written.stream().map(fURI::basePath).distinct().toList());
        bigs.sort(ORDER);
        if (!bigs.isEmpty()) {
            this.bigs.put(small, new CopyOnWriteArrayList<>(bigs));
            bigs.forEach(big -> this.smalls.put(big, small));
        }
        this.version.incrementAndGet();
    }

    /** A small uri's big uris in {@link #ORDER}; none for a small uri this level does not hold. */
    List<fURI> bigs(final fURI small) {
        final List<fURI> held = this.bigs.get(small);
        return null == held ? List.of() : Collections.unmodifiableList(held);
    }

    /** Every small uri this level holds and its big uris, as they stand. */
    Map<fURI, List<fURI>> rows() {
        final Map<fURI, List<fURI>> rows = new LinkedHashMap<>();
        this.bigs.forEach((small, held) -> {
            if (!held.isEmpty())
                rows.put(small, List.copyOf(held));
        });
        return rows;
    }

    /**
     * A WRITTEN FORM RESOLVED AT THIS LEVEL: a small uri to the big uri the precedence gives it ({@code big}), else a big
     * uri to its small uri, the base path looked up and the rest of the written form carried over (its coefficient, query
     * and span), its poly's parts, its domain and its range resolved alike. A form this level holds nothing of is
     * returned as written.
     */
    fURI resolve(final fURI furi, final boolean big, final List<fURI> precedence) {
        if (!furi.hasPoly() && furi.isGeneric())
            return furi;
        final List<fURI> bigs = big ? this.bigs.get(furi.basePath()) : null;
        final fURI named = big ? (null == bigs ? null : first(bigs, precedence)) : this.smalls.get(furi.basePath());
        fURI temp = null == named ? furi : named;
        temp = furi.hasPoly()
                ? temp.poly(furi.poly().stream().map(part -> this.resolve(f(part), big, precedence)).map(fURI::toString).toList())
                : temp;
        temp = temp.p(furi.p()).q(furi.qMap()).s(furi.s());
        temp = furi.hasDom() ? temp.dom(this.resolve(furi.dom(), big, precedence)) : temp;
        temp = furi.hasRng() ? temp.rng(this.resolve(furi.rng(), big, precedence)) : temp;
        return temp;
    }

    /**
     * THE BIG URI A PRECEDENCE GIVES a small uri of these big uris: the one under the earliest instruction-set URI it
     * lists, one of the core instruction set before any; among big uris it ranks alike, the first in {@link #ORDER}. Null
     * for none.
     */
    static fURI first(final List<fURI> bigs, final List<fURI> precedence) {
        fURI first = null;
        int rank = Integer.MAX_VALUE;
        // a snapshot's iterator: a big uri removed meanwhile leaves no index behind it
        final Iterator<fURI> held = bigs.iterator();
        while (held.hasNext()) {
            final fURI big = held.next();
            if (precedence.isEmpty())
                return big;
            final int at = rank(big, precedence);
            if (at < rank) {
                first = big;
                rank = at;
            }
        }
        return first;
    }

    /** the big uris in the order a precedence gives them, the first the one the small uri resolves to */
    static List<fURI> ordered(final List<fURI> bigs, final List<fURI> precedence) {
        if (precedence.isEmpty() || bigs.size() < 2)
            return bigs;
        final List<fURI> ordered = new ArrayList<>(bigs);
        ordered.sort(Comparator.comparingInt(big -> rank(big, precedence)));
        return ordered;
    }

    private static int rank(final fURI big, final List<fURI> precedence) {
        if (big.hasPrefix(M_ISA_TID))
            return -1;
        for (int at = 0; at < precedence.size(); at++)
            if (big.hasPrefix(precedence.get(at)))
                return at;
        return precedence.size();
    }
}
