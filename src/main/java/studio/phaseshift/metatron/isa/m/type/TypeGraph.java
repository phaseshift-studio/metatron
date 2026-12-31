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

import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.CACHE;
import static studio.phaseshift.metatron.Tokens.HITS;
import static studio.phaseshift.metatron.Tokens.MISSES;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * a cached view over the type registry.
 * <p>
 * a type's parent chain (and every {@code MType.T(...)} resolution that traversals it) is backed
 * by a space read on each hop. the graph memoizes those resolutions so that a
 * type-hierarchy traversal is a map lookup instead of a {@code Router} read, while staying
 * sound for a dynamic registry:
 * <ul>
 *   <li>keys are the <em>raw</em> arguments as passed (value-equality: fURI / Call),
 *       so equal arguments resolve to the same entry regardless of call site</li>
 *   <li>router writes to a watched type path bump {@link #generation}; entries recorded
 *       with an older generation are dropped, and an entry computed concurrently with a
 *       write is never cached</li>
 *   <li>while the VM is booting the registry is still being assembled -- never memoize
 *       in that window</li>
 *   <li>an <em>ephemeral</em> entry (tid==vid, non-base label synthesized at a
 *       name miss) caches fine, but a write of the name's registered form drops
 *       it, so the next resolution yields the non-ephemeral type</li>
 *   <li>a new router instance (re-boot / reload) rebinds the graph and clears it, so a
 *       second {@code BootLoader.load()} never sees the first registry</li>
 * </ul>
 * <p>
 * the cache is a <em>projection</em>: it holds references to resolved {@link Type}s, never
 * back-pointers inside them, so serialization, cloning, and save semantics of type objects
 * are untouched.
 * <p>
 * note: the hot path must stay class-init-safe -- the resolver supplier runs inside
 * {@code <clinit>} chains (static type constants), so this class must never touch
 * obj serialization (toString) or other half-initialized statics on that path.
 */
public final class TypeGraph {

    /**
     * a canonical memo key over the <em>raw</em> resolution arguments (value-equality
     * types: fURI and Obj both define value-based equals/hashCode).
     */
    public record Key(fURI tid, fURI vid, Call predicate, Call constructor) {
    }

    private record Entry(Type type, long gen) {
    }

    private final ConcurrentHashMap<Key, Entry> resolved = new ConcurrentHashMap<>();
    private final Set<fURI> watched = ConcurrentHashMap.newKeySet();
    private final Set<fURI> watchedBase = ConcurrentHashMap.newKeySet();
    private final AtomicLong generation = new AtomicLong(1);
    private volatile Object builtFor;
    // THE GRAPH OF THE LEVEL THIS ONE IS PUSHED OVER (Memory#previous), or null at the root (Marko, 2026-12-26: "please
    // fix the type graph cache"): each level of a machine's memory keeps its own graph, and a type a level resolved is
    // one any level's write can change. So a path a graph watches is watched by every graph above it, a write tells the
    // graph of its level and every graph above, and an entry holds under the generations of its graph and every graph
    // above ({@link #generation}): a write above takes back what the levels below resolved, one below what the levels
    // above did, and, through the graphs they share, one in a sibling's
    private volatile TypeGraph previous;

    /**
     * diagnostics: when false, {@link #memo} bypasses the cache and re-resolves every
     * call. off by default while the cache is suspected of serving a stale (ephemeral)
     * type — flip to true to restore the memoized path.
     */
    public static volatile boolean CACHE_ENABLED = true;

    /**
     * a profiled lookup's probes
     */
    private static final fURI CACHE_HITS = f(CACHE).extend(HITS);
    private static final fURI CACHE_MISSES = f(CACHE).extend(MISSES);

    public TypeGraph() {
    }

    /**
     * a memoized type factory over raw args. on a generation-current hit the
     * cached type is returned; otherwise {@code resolve} runs and its result is
     * cached under {@code key}.
     * <p>
     * an <em>ephemeral</em> entry (tid==vid, not a base type -- a label synthesized
     * for a name the registry did not know when it was first asked) is a trusted
     * hit on the same terms as anything else; once a non-ephemeral form (tid!=vid,
     * nominal or structural) of the name is written into a space the router routes
     * through, {@link #onWrite(fURI)} retires the label so the next resolution
     * yields the registered form -- see {@link #replaceEphemeralBy(fURI)}
     * <p>
     * every entry records its generation: if an invalidation is received while {@code resolve} is running,
     * the (possibly stale) result is returned to this caller but never cached.
     * <p>
     * a PROFILED run ({@link Analyzer#PROFILE}) counts each lookup's hit or miss into its analyzer
     * ({@code cache/hits}, {@code cache/misses}); the graph keeps no counters of its own, so no profile resets
     * another's. the profile is read only past the boot window, never inside a static type constant's
     * {@code <clinit>} chain.
     */
    public Type memo(final Key key, final Supplier<Type> resolve) {
        this.rebind();
        if (!memoizes() || (null == key.tid() && null == key.vid()))
            return resolve.get();
        final Analyzer profile = Analyzer.PROFILE.get();
        final Entry hit = this.resolved.get(key);
        if (null != hit && hit.gen == this.generation()) {
            Analyzer.Helper.incr(profile, CACHE_HITS, 1L);
            return hit.type;
        }
        Analyzer.Helper.incr(profile, CACHE_MISSES, 1L);
        final long gen = this.generation();
        // WATCH BEFORE RESOLVING: a registration that is received while resolve runs must not lose to it. with
        // the watch in place first, that write's onWrite finds the key watched and bumps the generation,
        // so the stale result -- an ephemeral husk for the very name just registered -- is returned to
        // this caller but never cached. watching early costs at most one spurious invalidation; caching
        // a husk costs every later check of the real type.
        this.watch(key);
        final Type type = resolve.get();
        if (null != type && gen == this.generation()) {
            this.resolved.put(key, new Entry(type, gen));
        }
        return type;
    }

    /**
     * the invalidation hook, called by the router on every space write.
     * <p>
     * a write aliases a watched type path in full fURI form, by base path --
     * registration writes commonly arrive raw-relative or scheme-qualified,
     * and the base path is the one component that is stable across those
     * written forms -- or, for a pattern (wildcard) write, through the router's
     * redirect onto a watched big path.
     * <p>
     * a write also <em>replaces</em> ephemeral labels: an ephemeral entry (a
     * tid==vid label synthesized for a name the registry did not yet know) stands
     * in for the name's registered form, so when that form is written the label
     * is dropped and the next resolution of the name yields the non-ephemeral
     * type. the name is matched through the router's redirect ({@code big()}),
     * the same oracle registration itself uses.
     */
    public void onWrite(final fURI vid) {
        this.rebind();
        if (null == vid || BootLoader.BOOTING)
            return;
        if (this.watched.contains(vid)
                || this.watchedBase.contains(vid.basePath())
                || (vid.hasPattern() && (this.watched.contains(vid.big()) || this.watchedBase.contains(vid.big().basePath())))) {
            this.generation.incrementAndGet();
            this.resolved.clear();
            this.watched.clear();
            this.watchedBase.clear();
        }
        this.replaceEphemeralBy(vid);
        // the write is every level's above this one too: a graph above resolved the type, or watches it for one below
        final TypeGraph above = this.previous;
        if (null != above)
            above.onWrite(vid);
    }

    /**
     * drop every cached ephemeral entry whose name this write is the registered
     * form of. targeted: non-ephemeral entries and unrelated ephemerals are
     * untouched, and a concurrent reader holding the old label converges on its
     * next lookup (the entry is simply gone).
     * <p>
     * the match is order-independent: through the router's redirect
     * ({@code big()}) when it is already registered, and by leaf-name otherwise
     * (registration writes are received as full paths while the cached key is the bare
     * name -- the redirect binding them may not exist until the very next
     * instant). this errs on dropping: a same-name collision between different
     * families costs one re-resolution, never a stale label.
     */
    private void replaceEphemeralBy(final fURI written) {
        if (this.resolved.isEmpty() || null == written.basePath())
            return;
        final fURI writtenBase = written.basePath();
        final String writtenLeaf = written.name();
        for (final var e : this.resolved.entrySet()) {
            final Key k = e.getKey();
            final Entry en = e.getValue();

            final fURI name = null != k.vid() ? k.vid() : k.tid();
            if (null == name)
                continue;
            try {
                if (name.big().basePath().equals(writtenBase)
                        || (null != writtenLeaf && writtenLeaf.equals(name.name())))
                    this.resolved.remove(k);
            } catch (final Exception ignored) {
                // a redirect lookup racing a re-boot is not a reason to keep a label
            }
        }
    }

    public int size() {
        return this.resolved.size();
    }

    /**
     * WHETHER A GENERATION RECORDS THE TYPES WRITTEN: a type written while a boot runs moves none, and none moves one
     * that no memo watches, as nothing is watched while the cache is off ({@link #memo}). A memo recorded with a
     * generation holds only while this holds.
     */
    public static boolean memoizes() {
        return !BootLoader.BOOTING && CACHE_ENABLED;
    }

    /**
     * THE GENERATION AN ENTRY HOLDS UNDER: this graph's and every graph's above it ({@link #previous}), summed. Each only
     * grows, so the sum moves whenever any of them does, and an entry a level below holds is taken back by a write above.
     */
    public long generation() {
        final TypeGraph above = this.previous;
        return this.generation.get() + (null == above ? 0L : above.generation());
    }

    /** the graph of the level this graph's level is pushed over, set when the level is made (MemoryUnion) */
    public TypeGraph previous(final TypeGraph previous) {
        this.previous = previous;
        return this;
    }

    public void clear() {
        this.generation.incrementAndGet();
        this.resolved.clear();
        this.watched.clear();
        this.watchedBase.clear();
    }

    /**
     * watch the key's type paths -- those are the paths a later write would alias
     * the cached value through -- plus their base paths so raw-relative and
     * scheme-qualified written forms of the same path match.
     */
    private void watch(final Key key) {
        this.addWatched(key.tid());
        this.addWatched(key.vid());
        // ... by every graph above as well, so a write in a level above, which tells that level's graph, takes it back
        final TypeGraph above = this.previous;
        if (null != above)
            above.watch(key);
    }

    private void addWatched(final fURI f) {
        if (null == f)
            return;
        this.watched.add(f);
        if (null != f.basePath())
            this.watchedBase.add(f.basePath());
    }

    /**
     * a new router instance is a new type registry: drop and rebind. double-checked so the
     * steady-state (router unchanged) hot path never takes the monitor — {@link #memo} calls
     * this on every lookup, so the lock would otherwise be acquired millions of times.
     */
    private void rebind() {
        final Object router = BootLoader.ROOT_MACHINE;
        if (router != this.builtFor) {
            synchronized (this) {
                if (router != this.builtFor) {
                    this.builtFor = router;
                    this.generation.incrementAndGet();
                    this.resolved.clear();
                    this.watched.clear();
                    this.watchedBase.clear();
                }
            }
        }
    }
}
