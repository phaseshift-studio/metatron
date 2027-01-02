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

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.ComponentUnion;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.util.MTronException;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The machine's OWN instset: instruction memory, and the one machine component that is a FACADE as well as a union.
 * <p>
 * It is a UNION because a child's vocabulary is its own level over the enclosing machine's — the same structure as
 * {@link studio.phaseshift.metatron.isa.m.mach.type.memory.MemoryUnion}, and for the same reason: a component belongs
 * to the machine that holds it, so a write made in a child is received in the child's level and the enclosing machine's
 * vocabulary is untouched. What is unioned here is {@link #previous()}; see {@link ComponentUnion}.
 * <p>
 * It is a FACADE because the instruction sets it uses are stored in Memory (imported ISAs are spaces), and a user
 * should not have to wade through a sea of spaces looking for instsets and then search each of those for the items of
 * interest. The own structure plus the ordered {@code reference} list plus {@link #previous()} are the single locus:
 * every read and every kind accessor aggregates them, so "what are my insts, rewrites, sugars and types" is one
 * question asked in one place.
 * <p>
 * Resolution is OWN-FIRST — this level's structure, then the imported instsets in import order, then the enclosing
 * machine's — so a name written here SHADOWS the same name from any instset this one refers to, and among the
 * references IMPORT ORDER IS PRECEDENCE. Writing only ever reaches the own structure, which is what makes an imported
 * library safe to share. (Precedence: own → imports → previous.)
 * <p>
 * <b>The references live IN THE REC, under {@code reference}, and that is what makes this union reflective.</b> The
 * rec holds the referred <em>vids</em> in import order — a vid rather than the object, so that printing the rec never
 * inlines a whole ISA and an import order is legible to mtron. The OBJECT is held beside it (a map on this level), so
 * <em>resolution</em> does not depend on the data index: instruction memory can be a member of a machine without
 * being one of its spaces. Both are written by {@link #refer(InstSet)}, the only way in, so they cannot drift.
 */
public class BasicInstSet extends AbstractInstSet implements ComponentUnion<InstSet> {

    private InstSet previous = null;

    // THIS LEVEL'S SMALL URIS: the ones its imports registered, and the ones written at its address
    private final RedirectTable redirects = new RedirectTable();

    // the obj view of the names this level resolves, minted on the first read of ::instset/redirect (NameIndexRec)
    private volatile NameIndexRec index = null;

    // THIS LEVEL'S PRECEDENCE: the instruction-set URIs a small uri of several big uris prefers, null to read its
    // enclosing machine's (precedence())
    private volatile List<fURI> precedence = null;
    private final AtomicLong precedenceVersion = new AtomicLong();

    public BasicInstSet() {
        super(mutableMap(uri(Tokens.PATTERN), uri(ALL)), INSTSET_TID, null);
        // the jurisdiction is the references' (see pattern()), never the "#" a bare instset is built with: a level
        // that refers nothing reports its enclosing machine's, through at()'s traversal up the chain
        this.jvm().remove(uri(PATTERN));
    }

    /**
     * A level over the enclosing machine's instset.
     */
    public BasicInstSet(final InstSet previous) {
        this();
        this.previous = previous;
    }

    /**
     * THE VOCABULARY'S JURISDICTION: the "lowest common denominator" of the patterns of the instruction sets it refers
     * to (Marko, 2026-10-25: "I would set the pattern to the 'lowerst common denominator' uri. thus /m/#") — the
     * deepest path every member's pattern lies beneath, written into the rec by {@link #refer(InstSet)}. A level that
     * refers nothing answers its enclosing machine's ({@link #at(Obj)} traversals the chain), and a machine with no
     * references at all answers the bare {@code #} it was built with.
     */
    @Override
    public fURI pattern() {
        final Obj pattern = this.at(uri(PATTERN));
        return pattern.isUri() ? pattern.uriValue() : super.pattern();
    }

    /**
     * the deepest path all of {@code members}' patterns lie beneath, as a pattern ({@code /m/#} for /m, /m/math, …;
     * {@code /#} once a member lies elsewhere) — a scheme or a host shares no path with the rest, so it widens the
     * jurisdiction to everything
     */
    private static fURI commonPattern(final List<InstSet> members) {
        List<String> common = null;
        for (final InstSet member : members) {
            final fURI pattern = member.pattern();
            if (null == pattern || pattern.hasScheme() || pattern.hasHost()) return ALL;
            final List<String> segments = pattern.retractPattern().segments();
            if (null == common) common = new ArrayList<>(segments);
            else {
                int shared = 0;
                while (shared < common.size()
                        && shared < segments.size()
                        && common.get(shared).equals(segments.get(shared))) shared++;
                common = new ArrayList<>(common.subList(0, shared));
            }
        }
        return null == common ? ALL : f("/" + String.join("/", common)).extend(ALL);
    }

    // ======================== the frame chain ========================

    /**
     * This level's own component — the ISA itself, whose structure is the level.
     */
    @Override
    public InstSet current() {
        return this;
    }

    /**
     * The enclosing machine's instset, or null at the root.
     */
    @Override
    public InstSet previous() {
        return this.previous;
    }

    public BasicInstSet previous(final InstSet previous) {
        this.previous = previous;
        // the enclosing level IS part of what this level's view answers, so reparenting changes its instruction set
        this.isaChanged();
        return this;
    }

    /**
     * THE PARENTAL CHAIN's next link — the level above this ISA, for the shared prefix traversal.
     */
    @Override
    public Component.Prefix previousLevel() {
        return this.previous;
    }

    /**
     * THE ACCESS POINT ANSWERS WHAT RESOLUTION SEES: the EFFECTIVE prefix table — this level's rows shadowing the enclosing
     * machine's — not this level's own rec. A child that binds one name still shows every name it inherits, because
     * that is the table {@code alignPrefix} traversals; the mirror in the rec is a write, the map is the source, and the
     * access point must not disagree with the resolver.
     */
    @Override
    public <O extends Obj> O at(final Obj key) {
        final Obj names = this.names(key);
        if (null != names)
            return (O) names;
        if (key.isUri() && PREFIX.equals(key.uriValue().name()))
            return (O) Component.Prefix.Helper.effectivePrefixes(this);
        final O own = super.at(key);
        return own.isNoObj() && this.previous instanceof BasicInstSet enclosing ? enclosing.at(key) : own;
    }

    // ======================== small and big uris ========================

    /**
     * THE SMALL URIS AT THEIR ADDRESS (Marko, 2027-01-01: "::instset/redirect instead of ::mem/redirect"; "::instset/redirect>>V
     * and ::instset/redirect/V both work"): {@code redirect} is the small uris this level resolves, its own over its
     * enclosing machine's ({@link NameIndexRec}), each small uri to the big uris it may denote ({@code uri{*}}), the one it
     * resolves to first; {@code redirect/<small>} is a small uri's row, one of several segments ({@code person/prop})
     * included; {@code redirect_version} moves with every write to the small uris or to the precedence, for a reader that
     * holds a copy of them; {@code precedence} is the instruction-set URIs a small uri of several big uris prefers, in
     * order ({@link #precedence}).
     * Null for any other key.
     */
    private Obj names(final Obj key) {
        // every read of this level asks, so a key that is no name's is told by its text, which a uri keeps
        if (!key.isUri())
            return null;
        final String address = key.uriValue().toString();
        if (PRECEDENCE.equals(address))
            return lst(this.precedence().stream().map(root -> (Obj) uri(root)).toList());
        if (!address.startsWith(REDIRECT))
            return null;
        if (REDIRECT.equals(address))
            return this.index();
        if (REDIRECT_VERSION.equals(address))
            return jnt(this.namesVersion());
        if (!address.startsWith(REDIRECT_ROW))
            return null;
        final List<fURI> bigs = this.bigs(key.uriValue().pretract(1));
        return bigs.isEmpty() ? noobj() : NameIndexRec.row(RedirectTable.ordered(bigs, this.precedence()));
    }

    // the text a name's row is read below
    private static final String REDIRECT_ROW = REDIRECT + "/";

    private NameIndexRec index() {
        NameIndexRec lazy = this.index;
        if (null == lazy) {
            synchronized (this.redirects) {
                lazy = this.index;
                if (null == lazy)
                    this.index = lazy = new NameIndexRec(this::rows, this::namesVersion);
            }
        }
        return lazy;
    }

    /** The small uris this level resolves and their big uris, its precedence's choice first: its own, over its enclosing machine's. */
    private Map<fURI, List<fURI>> rows() {
        final List<fURI> precedence = this.precedence();
        final Map<fURI, List<fURI>> rows = new LinkedHashMap<>();
        this.names().forEach((small, bigs) -> rows.put(small, RedirectTable.ordered(bigs, precedence)));
        return rows;
    }

    /** The small uris this level resolves and their big uris: its own, over its enclosing machine's. */
    private Map<fURI, List<fURI>> names() {
        final Map<fURI, List<fURI>> rows = this.previous instanceof BasicInstSet enclosing
                ? enclosing.names()
                : new LinkedHashMap<>();
        rows.putAll(this.redirects.rows());
        return rows;
    }

    /** moved by every write to the names this level resolves or to its precedence, its enclosing machine's included */
    private long namesVersion() {
        return this.redirects.version() + this.precedenceVersion.get()
                + (this.previous instanceof BasicInstSet enclosing ? enclosing.namesVersion() : 0L);
    }

    /** A small uri's big uris as this level resolves it: its own, else its enclosing machine's. */
    private List<fURI> bigs(final fURI small) {
        final List<fURI> own = this.redirects.bigs(small);
        return !own.isEmpty() || !(this.previous instanceof BasicInstSet enclosing) ? own : enclosing.bigs(small);
    }

    /**
     * THE PRECEDENCE OF INSTRUCTION SETS (Marko, 2027-01-01: "the precedence is at the instset URI level, NOT the individual
     * instruction level"): the instruction-set URIs a small uri of several big uris prefers, in order, so two imported
     * schemas that name their types alike ({@code /tp3/modern} and {@code /tp3/crew} both name V, E, person and
     * person/prop) resolve to the first listed that declares one, {@code @::instset/precedence.rot(1)} cycling them. This
     * level's, else its enclosing machine's; none where no level writes one, and a small uri then resolves as it always
     * has ({@link RedirectTable}: the /m big uri, then the shortest path, then the text).
     */
    private List<fURI> precedence() {
        final List<fURI> own = this.precedence;
        if (null != own)
            return own;
        return this.previous instanceof BasicInstSet enclosing ? enclosing.precedence() : List.of();
    }

    /**
     * THE PRECEDENCE WRITTEN AT ITS ADDRESS, at this level: a lst of instruction-set URIs (a uri one of them), paths, and
     * noobj withdraws this level's, so its enclosing machine's is read again. Anything else is refused.
     */
    private Obj precedence(final Obj roots) {
        final List<Obj> written = roots.isNoObj() ? List.of() : roots.isLst() ? roots.lstValue() : List.of(roots);
        if (written.stream().anyMatch(root -> !root.isUri() || root.uriValue().isRelative()))
            throw MTronException.of("a precedence is a lst of instruction-set URIs, not %s (write noobj to withdraw it)", roots);
        // a small uri of several big uris may resolve to another from now on, so a code compiled with its old one is compiled
        // again
        this.isaChanged();
        this.precedence = roots.isNoObj()
                ? null
                : List.copyOf(written.stream().map(root -> root.uriValue().basePath()).distinct().toList());
        this.precedenceVersion.incrementAndGet();
        // ... and once more with the precedence written: a compile made while it changed was kept under the first bump
        this.isaChanged();
        return roots;
    }

    /**
     * A SMALL URI'S BIG URI, as this level's precedence chooses among a small uri's big uris: this level's small uris, else
     * its enclosing machine's, as a frame's imports name their own (a level that holds the written form returns its big
     * uri; one that holds nothing of it returns it as written), the precedence the asking level's all the way up.
     */
    @Override
    public fURI big(final fURI vid) {
        // MObj's constructor asks before this level's fields are set
        return null == this.redirects ? vid : this.named(vid, true, this.precedence());
    }

    @Override
    public fURI small(final fURI vid) {
        return null == this.redirects ? vid : this.named(vid, false, List.of());
    }

    private fURI named(final fURI vid, final boolean big, final List<fURI> precedence) {
        final fURI own = this.redirects.resolve(vid, big, precedence);
        if (!own.basePath().equals(vid.basePath()) || null == this.previous)
            return own;
        if (this.previous instanceof BasicInstSet enclosing)
            return enclosing.named(vid, big, precedence);
        return big ? this.previous.big(vid) : this.previous.small(vid);
    }

    /** A small uri's candidate big uris: this level's, then its enclosing machine's, each once. */
    @Override
    public List<fURI> redirects(final fURI small) {
        if (null == small || null == this.redirects)
            return List.of();
        final List<fURI> own = this.redirects.bigs(small.basePath());
        final List<fURI> outer = null == this.previous ? List.of() : this.previous.redirects(small);
        if (own.isEmpty() || outer.isEmpty())
            return own.isEmpty() ? outer : own;
        final LinkedHashSet<fURI> merged = new LinkedHashSet<>(own);
        merged.addAll(outer);
        return List.copyOf(merged);
    }

    @Override
    public void registerRedirect(final fURI small, final fURI big) {
        this.redirects.register(small, big, this::hasPrefixFor);
        // a small uri given a big uri may resolve to another, so a code compiled with its old one is compiled again
        this.isaChanged();
    }

    @Override
    public void unregisterRedirect(final fURI small, final fURI big) {
        this.redirects.unregister(small, big);
        this.isaChanged();
    }

    /**
     * A SMALL URI'S BIG URIS WRITTEN AT ITS ADDRESS, at this level: a uri, or a stream (or a lst) of uris, the big uris it
     * may denote, which of them it resolves to the precedence's; noobj unbinds it. Big uris are paths: anything else is
     * refused.
     */
    private Obj redirect(final fURI small, final Obj bigs) {
        final List<Obj> written = bigs.isNoObj() ? List.of() : bigs.isLst() ? bigs.lstValue() : bigs.stream().toList();
        if (written.stream().anyMatch(big -> !big.isUri() || big.uriValue().isRelative()))
            throw MTronException.of("the big uris of %s are paths, not %s (write noobj to unbind)", small, bigs);
        // a small uri resolves to another big uri from now on, so a code compiled with its old one is compiled again
        this.isaChanged();
        this.redirects.rewrite(small, written.stream().map(Obj::uriValue).toList());
        // ... and once more with the big uris written: a compile made while they changed was kept under the first bump
        this.isaChanged();
        return bigs;
    }

    /**
     * Refer to an instset out in space — an import, held by reference and never copied. Records the vid in the rec's
     * ordered {@code reference}, so import order IS the rec's order.
     * <p>
     * <b>The entry is WRITTEN, not {@code at(..., MUTABLE)}-saved.</b> {@code Rec.at} APPENDS when the entry already
     * holds an {@code Objs}, and the payload here is the whole membership — so saving it added every member's
     * coefficient to itself and DOUBLED them on every import (measured: 1, then {2}, then {4,2}, then {4,2,1}; i.e.
     * the first import reaches 2^(n-2) after n imports, which is the 1024 in a twelve-import boot). A direct put
     * REPLACES, which is what a set of vids wants.
     * <p>
     * Members are carried at coefficient ONE for the same reason: a multiplicity's coefficients are its cardinality
     * (two {@code /m/math} is {@code {2}/m/math}), and cardinality is meaningful for data and meaningless for
     * membership.
     */
    public BasicInstSet refer(final InstSet isa) {
        if (null == isa || isa == this || null == isa.vid()) return this;
        // MEMBERSHIP IS THIS LEVEL'S CONTRIBUTION: a refer or a re-refer changes what the union answers, and the
        // version says so — otherwise a parent's memoized view of this level would miss it (the same reason the
        // libraries below are recomputed on this path).
        this.isaChanged();
        final fURI vid = isa.vid();
        if (this.ownReferVids().stream()
                .anyMatch(reference -> reference.isUri() && reference.uriValue().equals(vid))) {
            // ALREADY A MEMBER — REFRESH THE OBJECT. A re-mount (a new instance of the same ISA, which is what a test
            // fixture, a reload, or a second `import` does) must resolve to the ISA now in hand rather than to
            // whatever the first refer recorded: the map is what resolution reads, so leaving a retired instance in
            // it would keep answering from an ISA that has been replaced.
            this.imports.put(vid.toString(), isa);
            this.unrouted.remove(vid.toString());
            this.ownLibraries = null;
            // once more, the member now in hand: a view taken while it was swapped in is retaken
            this.isaChanged();
            return this;
        }
        final List<Obj> referred = new ArrayList<>();
        this.ownReferVids().forEach(reference -> referred.add(reference.c(cInt::one)));
        referred.add(uri(vid.toString()));
        // a MULTIPLICITY, not a list: an Objs streams its members, collapses one member to that member and an
        // empty one to noobj — so the reads below cover one reference and many with the same code
        this.jvm().put(uri(REFERENCE), objs(referred.toArray(new Obj[0])));
        // ... AND THE OBJECT BESIDE THE VID. The rec is what mtron reads (import order, precedence, and no inlining
        // when the ISA is printed); this map is what resolution USES, so an import resolves without the data index —
        // which is what lets an instruction set be a member of a machine without being one of its spaces. Both are
        // written here, the only way in, so they cannot drift.
        this.imports.put(vid.toString(), isa);
        this.unrouted.remove(vid.toString());
        this.ownLibraries = null;
        // the jurisdiction follows the membership: the deepest path every referred ISA lies beneath
        this.jvm().put(uri(PATTERN), uri(commonPattern(this.references())));
        // once more, the member now recorded: a view taken while it was added is retaken
        this.isaChanged();
        return this;
    }

    /**
     * the vids this level referred and memory has since UNMOUNTED ({@code removeSpace}): still members — the union
     * reads them (an unmounted instruction set is still a member and answers, {@code InstSetUnionReadTest}) — but no
     * longer routed by address, exactly as removing an ISA from memory's index used to leave it. A re-mount clears it.
     */
    private final Set<String> unrouted = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private volatile List<InstSet> ownLibraries = null;

    /**
     * THE LIBRARIES THIS LEVEL ROUTES — the instruction sets this level referred that hold a jurisdiction of their own
     * ({@link #isLibrary}) and are mounted. Memory's lookup weighs them against the data spaces of the memory level of
     * the same machine (Marko, 2026-10-25: instruction sets live in the instset, not in memory's index): an ISA is
     * routed where it would have been indexed, by the frame that mounted it, so a child's memory level does not
     * claim its parent's libraries ahead of the parent's own, more specific, data spaces. Cached until this level
     * refers or un-routes.
     */
    public List<InstSet> ownLibraries() {
        final List<InstSet> cached = this.ownLibraries;
        if (null != cached) return cached;
        final List<InstSet> fresh = this.ownReferences().stream()
                .filter(isa ->
                                isLibrary(isa) && !this.unrouted.contains(isa.vid().toString()))
                .toList();
        this.ownLibraries = fresh;
        return fresh;
    }

    /**
     * UNMOUNT: {@code vid}, if this level referred it, stops being routed by address and stays a member — what
     * {@code memory().removeSpace(vid)} did to a mounted instruction set while ISAs were indexed in memory.
     */
    public void unroute(final fURI vid) {
        if (this.ownReferVids().stream()
                .anyMatch(reference -> reference.isUri() && reference.uriValue().equals(vid))) {
            this.unrouted.add(vid.toString());
            this.ownLibraries = null;
            // the member stops being routed, which changes the level's view exactly as a refer does
            this.isaChanged();
        }
    }

    /**
     * Does {@code isa} hold a jurisdiction of its own — a vid and a path its pattern names? A frame's own level (a
     * {@link ComponentUnion}, the vocabulary's facade) does not, nor does an ISA whose pattern is everything
     * ({@code #}, {@code /#}): that is pure vocabulary, reached through the union read, and must never outrank memory
     * for an address it does not name.
     */
    public static boolean isLibrary(final InstSet isa) {
        return !(isa instanceof ComponentUnion<?>)
                && null != isa.vid()
                && null != isa.pattern()
                && !isa.pattern().retractPattern().segments().isEmpty();
    }

    /**
     * The imported ISAs, by vid — see {@link #refer(InstSet)}. Resolution reads THIS; the rec is the reflection.
     */
    private final Map<String, InstSet> imports = new LinkedHashMap<>();

    /**
     * The referred vids THIS level recorded, in import order — read straight out of the rec, NEVER through
     * {@link #at(Obj)}: this is the one accessor that must stay own-only, or a level would report its parent's
     * imports as its own. No structure inspection: a multiplicity streams as one or as many, which is the whole reason
     * it is stored as one.
     */
    public List<Obj> ownReferVids() {
        return super.atDirect(uri(REFERENCE)).stream().filter(Obj::isUri).toList();
    }

    /**
     * A REC-KEY READ WALKS THE FRAME CHAIN, own-first — the contract every other component union has
     * ({@code MemoryUnion} answers own then {@code previous}). Without it the membership was not reflectively
     * readable inside a frame: {@code *~::instset/reference} was {@code noobj} in a child even though that child
     * resolved every ISA its parent had imported, so the single locus went unaskable in the one place a frame makes
     * it matter. The rec stays LAZY — nothing is copied up front — so an import the parent makes later is still seen.
     * The PREFIX table is the one key the access point answers from the EFFECTIVE view (see the override where the old
     * skip-table accessor stood); every other key keeps this own-then-parent traversal.
     */
    @Override
    public <O extends Obj> O atDirect(final Obj key) {
        final Obj names = this.names(key);
        if (null != names)
            return (O) names;
        final O own = super.atDirect(key);
        return own.isNoObj() && this.previous instanceof BasicInstSet enclosing ? enclosing.atDirect(key) : own;
    }

    /**
     * The referred vids the union knows: this level's, then the enclosing machine's (which excludes any this level
     * already recorded). The facade's membership, and what makes {@code reference} answer for a child that imported
     * nothing itself.
     */
    public List<Obj> referVids() {
        final List<Obj> vids = new ArrayList<>(this.ownReferVids());
        if (this.previous instanceof BasicInstSet enclosing)
            for (final Obj vid : enclosing.referVids())
                if (vids.stream()
                        .noneMatch(known ->
                                           known.isUri() && vid.isUri() && known.uriValue().equals(vid.uriValue())))
                    vids.add(vid);
        return List.copyOf(vids);
    }

    /**
     * The referred instsets, resolved in import order — THE UNION'S, not this level's: a child that imported nothing
     * itself still uses every ISA its enclosing machine referred, so resolving only {@code ownReferVids()} left
     * {@code references()} disagreeing with {@link #referVids()} (measured: 0 vs 4 in a pushed child) while
     * {@link #read(fURI)} happily resolved through the parent. A vid that no longer resolves is skipped rather than
     * thrown: a reference outlives the thing it names only in a torn-down world, and a broken reference must not
     * take resolution with it.
     */
    public List<InstSet> references() {
        return this.resolveAll(this.referVids());
    }

    /**
     * THE ISAS THIS LEVEL IMPORTED — the libraries, not the union's whole list. The tree order comes from traversing
     * {@link #previous}, so flattening the enclosing machine's imports here would place them AHEAD of that
     * machine's own structure; {@link #references()} (the union's, for reflection) is the list to publish, this one
     * is the list to traversal.
     */
    private List<InstSet> ownReferences() {
        return this.resolveAll(this.ownReferVids());
    }

    private List<InstSet> resolveAll(final List<Obj> vids) {
        final List<InstSet> references = new ArrayList<>();
        for (final Obj reference : vids)
            if (reference.isUri()) {
                final InstSet isa = resolve(reference.uriValue());
                if (null != isa) references.add(isa);
            }
        return List.copyOf(references);
    }

    /**
     * The ISA a referred vid names. RESOLUTION IS BY OBJECT FIRST — every reference this level recorded is held as
     * the ISA itself (see {@link #refer(InstSet)}), so membership never requires the data index: an instruction set
     * can be a member of a machine without being one of its spaces. The index traversal is the FALLBACK, for a reference
     * that only ever had a vid — a persisted ISA, or a level built before the object was held.
     */
    private InstSet resolve(final fURI vid) {
        final InstSet imported = this.imports.get(vid.toString());
        if (null != imported) return imported;
        // AN INHERITED REFERENCE IS HELD BY THE LEVEL THAT MADE IT: a child answers its enclosing machine's imports
        // with the objects that level holds. (The data index below used to answer them too, while ISAs were mounted
        // there; instruction sets are not in memory any more, so the chain is where the objects are.)
        if (this.previous instanceof BasicInstSet enclosing) {
            final InstSet inherited = enclosing.resolve(vid);
            if (null != inherited) return inherited;
        }
        for (Memory memory = Machine.current().memory(); null != memory; memory = memory.previous()) {
            final Obj space = memory.spaces().at(uri(vid.toString()));
            if (space instanceof InstSet isa) return isa;
        }
        return null;
    }

    /**
     * THE UNION READ: the tree is WALKED and candidates ACCUMULATE — this level's structure, then the ISAs this
     * level imported (in import order), then the enclosing machine, recursively. A nearer candidate wins <b>only
     * when it names the same thing</b>: an inst's identity is its {@code tid}, a type's or a const's is its
     * {@code vid}. So a frame that declares its own {@code plus} for a new domain ADDS a candidate — the library's
     * other {@code plus} contracts survive, which is what an overloaded name needs — while a frame that re-declares
     * the very contract the library already has SHADOWS it.
     * <p>
     * This is deliberately NOT "the first level that answers, wins": that would make a local overload erase every
     * imported overload of the same name, and resolution is a question about candidates, not about levels.
     */
    @Override
    public Obj read(final fURI pattern) {
        return this.read(pattern, new LinkedHashSet<>(), false);
    }

    /**
     * The union traversed with {@link InstSet#readDeclared(fURI)} — the form a FALLBACK read uses (the machine's
     * instset hop), so asking the vocabulary after a data-memory miss cannot trigger a member's lazy
     * materialization.
     */
    @Override
    public Obj readDeclared(final fURI pattern) {
        return this.read(pattern, new LinkedHashSet<>(), true);
    }

    /**
     * The traversal, carrying the ISAs already on the stack — an import graph with a cycle in it answers nothing rather
     * than recursing forever. (A frame's {@code previous} chain is a tree; the imports are libraries, and a cycle
     * among them is a wiring mistake, not something to hang on.)
     */
    private Obj read(final fURI pattern, final Set<InstSet> visiting, final boolean declared) {
        if (!visiting.add(this)) return noobj();
        try {
            final List<Obj> candidates = new ArrayList<>();
            final Set<String> seen = new LinkedHashSet<>();
            this.gather(pattern, candidates, seen, visiting, declared);
            // A SMALL URI IS AN ADDRESS IN DISGUISE. The machine's small uris (::instset/redirect) are what turn
            // `plus` into `/m/inst/plus`, and an ISA's tables are keyed by the FULL address — so asking only the
            // pattern as written returned full names and nothing else. Ask the routed written form too (identity dedupe
            // collapses the overlap), by the current machine's names, which hold the frame's own imports
            final fURI routed = Machine.current().instset().big(pattern);
            if (!routed.equals(pattern)) this.gather(routed, candidates, seen, visiting, declared);
            return objs(candidates);
        } finally {
            visiting.remove(this);
        }
    }

    private void gather(
            final fURI pattern,
            final List<Obj> candidates,
            final Set<String> seen,
            final Set<InstSet> visiting,
            final boolean declared) {
        this.gather(super.read(pattern), candidates, seen);
        for (final InstSet isa : this.ownReferences())
            this.gather(
                    declared
                            ? (isa instanceof BasicInstSet basic
                            ? basic.read(pattern, visiting, true)
                            : isa.readDeclared(pattern))
                            : (isa instanceof BasicInstSet basic
                            ? basic.read(pattern, visiting, false)
                            : isa.read(pattern)),
                    candidates,
                    seen);
        if (null != this.previous)
            this.gather(
                    this.previous instanceof BasicInstSet basic
                            ? basic.read(pattern, visiting, declared)
                            : (declared ? this.previous.readDeclared(pattern) : this.previous.read(pattern)),
                    candidates,
                    seen);
    }

    /**
     * Take a level's candidates, dropping any whose identity a nearer level has already answered.
     */
    private void gather(final Obj from, final List<Obj> candidates, final Set<String> seen) {
        if (null == from || from.isNoObj()) return;
        from.stream().forEach(candidate -> {
            final fURI identity = identity(candidate);
            if (null == identity || seen.add(identity.toString())) candidates.add(candidate);
        });
    }

    /**
     * Writes reach only this machine's own structure: the enclosing level and the libraries are read-only here.
     * <p>
     * THE DECLARATION TABLES (Marko, 2026-11-10): {@code <table>/<name>} ({@code rewrite}, {@code inst}, {@code type} or
     * {@code const}) names the entries of a table by name ({@code ~::instset/rewrite/law_absorbing}), and a write there is
     * this level's own, so it declares a DIFFERENCE. An entry (a rewrite's inactive shadow, say) replaces this level's
     * own entry of its identity and overrides what the level inherits, while the very entry this level inherits adds
     * nothing, and noobj clears this level's entries of that name, so a read written back changes nothing. A relative
     * name is an access point or nothing: any other would be filed as a declaration (a const answering every bare name of its
     * written form) that no access point reads back and no noobj removes, so it is refused.
     */
    @Override
    public Obj write(final fURI vid, final Obj obj) {
        if (!vid.isRelative()) return super.write(vid, obj);
        final List<String> segments = vid.segments();
        // the precedence is written whole, and a small uri's big uris at its row, a small uri of several segments
        // (person/prop) included
        if (1 == segments.size() && PRECEDENCE.equals(segments.getFirst()))
            return this.precedence(obj);
        if (segments.size() >= 2 && REDIRECT.equals(segments.getFirst()))
            return this.redirect(vid.pretract(1), obj);
        if (2 != segments.size() || !List.of(REWRITE, INST, TYPE, CONST).contains(segments.getFirst()))
            throw MTronException.of("instset mutation via rewrite, inst, type, const, redirect or precedence declaration: %s", vid);
        final String table = segments.getFirst();
        final String name = segments.get(1);
        if (!obj.isNoObj()
                && !((REWRITE.equals(table) || INST.equals(table)
                ? obj.isObjInst()
                : TYPE.equals(table) ? obj.isType() : null != obj.vid())
                && null != identity(obj)
                && name.equals(identity(obj).name())))
            throw MTronException.of("%s/%s holds a %s named %s, not %s", table, name, table, name, obj);
        // this level's own entries the write replaces: all of that name for noobj, else the one of the entry's identity
        final java.util.function.Predicate<Obj> replaced = obj.isNoObj()
                ? entry ->
                null != identity(entry) && name.equals(identity(entry).name())
                : entry -> identity(obj).equals(identity(entry));
        this.isaChanged();
        try {
            switch (table) {
                case REWRITE -> REWRITE_TABLE.values().removeIf(replaced::test);
                case INST -> INST_TABLE.values().forEach(insts -> insts.removeIf(replaced::test));
                case TYPE -> TYPE_TABLE.values().removeIf(replaced::test);
                default -> CONST_TABLE.values().removeIf(replaced::test);
            }
            if (obj.isNoObj()) return obj;
            // what this level inherits under that identity, its imports' entry else the enclosing machine's: restated,
            // it adds nothing
            final java.util.function.Function<InstSet, Set<? extends Obj>> entries = switch (table) {
                case REWRITE -> InstSet::rewrites;
                case INST -> InstSet::insts;
                case TYPE -> InstSet::types;
                default -> InstSet::consts;
            };
            final Obj inherited = Stream.concat(this.ownReferences().stream(), Stream.ofNullable(this.previous))
                    .flatMap(isa -> entries.apply(isa).stream().map(Obj.class::cast))
                    .filter(entry -> identity(obj).equals(identity(entry)))
                    .findFirst()
                    .orElse(noobj());
            if (obj.equals(inherited)) return obj;
            switch (table) {
                case REWRITE -> REWRITE_TABLE.put(obj.tid(), obj.asInst());
                case INST -> {
                    this.addInstruction(obj.asInst());
                    this.registerRedirect(f(name), obj.tid().basePath());
                }
                case TYPE -> TYPE_TABLE.put(obj.vid(), obj.asType());
                default -> CONST_TABLE.put(obj.vid(), obj);
            }
            return obj;
        } finally {
            // ... and once more where the tables are done: a view a reader memoized while they changed was recorded
            // with the first bump, so this one retakes it
            this.isaChanged();
        }
    }

    /**
     * Every instruction set this machine's vocabulary is composed of: this level, the ISAs it imported (in import
     * order), then the enclosing machine's levels, recursively — each ISA once, nearest first. The traversal carries
     * the visiting set the union read carries, and for the same reason: an import cycle answers a shorter list
     * rather than recursing forever.
     */
    @Override
    public List<InstSet> members() {
        final List<InstSet> members = new ArrayList<>();
        this.members(members, new LinkedHashSet<>());
        return List.copyOf(members);
    }

    private void members(final List<InstSet> members, final Set<InstSet> visiting) {
        if (!visiting.add(this)) return;
        members.add(this);
        for (final InstSet isa : this.ownReferences())
            if (isa instanceof BasicInstSet basic) basic.members(members, visiting);
            else if (visiting.add(isa)) members.add(isa);
        if (null != this.previous) {
            if (this.previous instanceof BasicInstSet basic) basic.members(members, visiting);
            else if (visiting.add(this.previous)) members.add(this.previous);
        }
    }

    // ---- the kind accessors merge by the SAME identity rule, so enumeration sees what resolution sees ----

    @Override
    public Set<Obj> consts() {
        return this.merge(super.consts(), InstSet::consts, Obj::vid);
    }

    @Override
    public Set<Type> types() {
        return this.merge(super.types(), InstSet::types, Type::vid);
    }

    /**
     * A MERGE AND THE ISA VERSION IT WAS TAKEN AT. The insts and rewrites a union answers are asked on every rewrite
     * pass and every law gate, so each is merged once per {@link AbstractInstSet#isaVersion()}. The version is read
     * before the merge, so a change that is received during it leaves the merge stale at once.
     */
    private record View<T>(long version, T value) {}

    private volatile View<Set<Inst>> instsView = null;
    private volatile View<Set<Inst>> rewritesView = null;
    private volatile View<Map<fURI, List<Inst>>> familiesView = null;
    private volatile View<Long> versionView = null;

    /**
     * THE MACHINE'S INSTRUCTION SET VERSION (Marko, 2026-12-25: "the instruction set of the parent is inherited by the
     * child. So any mutations to the instruction set at the child could invalidate the cache without invaliadting the
     * parent's intsruction set cache."): the largest version of the levels this union is composed of
     * ({@link #members()}), this level, its
     * imports and the enclosing machine's levels. Each level's change takes the next component version, so this moves
     * whenever one of them changes, an enclosing machine's included, and never for a level that is not one of them, a
     * pushed child's included. Folded once per ISA version, as the merged views are.
     */
    @Override
    public long version() {
        final long isa = isaVersion();
        final View<Long> view = this.versionView;
        if (null != view && isa == view.version()) return view.value();
        long version = 0L;
        for (final InstSet member : this.members())
            version = Math.max(version, member.runtimeVersion());
        this.versionView = new View<>(isa, version);
        return version;
    }

    @Override
    public Set<Inst> insts() {
        final long version = isaVersion();
        final View<Set<Inst>> view = this.instsView;
        if (null != view && version == view.version()) return view.value();
        final Set<Inst> insts = Collections.unmodifiableSet(this.merge(super.insts(), InstSet::insts, Inst::tid));
        this.instsView = new View<>(version, insts);
        return insts;
    }

    /**
     * One family of the merged insts, scanned once per family and ISA version — the deduction a law gate makes per
     * matched instruction scanned the whole union each time.
     */
    @Override
    public List<Inst> insts(final fURI op) {
        final long version = isaVersion();
        final Set<Inst> insts = this.insts();
        final View<Map<fURI, List<Inst>>> held = this.familiesView;
        final View<Map<fURI, List<Inst>>> families = null != held && version == held.version()
                ? held
                : new View<>(version, new java.util.concurrent.ConcurrentHashMap<>());
        // stored only when retaken: this runs on every law gate's deduction, and a volatile store per call is no read
        if (families != held) this.familiesView = families;
        return families.value()
                .computeIfAbsent(
                        op.basePath().asNode(),
                        family -> Typer.Helper.family(insts.stream(), family).toList());
    }

    @Override
    public Set<Inst> rewrites() {
        final long version = isaVersion();
        final View<Set<Inst>> view = this.rewritesView;
        if (null != view && version == view.version()) return view.value();
        final Set<Inst> rewrites =
                Collections.unmodifiableSet(this.merge(super.rewrites(), InstSet::rewrites, Inst::tid));
        this.rewritesView = new View<>(version, rewrites);
        return rewrites;
    }

    /**
     * Own entries first, then each import's, then the enclosing machine's — dropping an entry whose IDENTITY is
     * already answered by a nearer level. Insts are identified by tid and types/consts by vid, which is the same
     * rule {@link #read(fURI)} applies per candidate: an overloaded name keeps every distinct contract, and a
     * re-declared one keeps only the nearest.
     */
    private <T> Set<T> merge(
            final Set<T> own,
            final java.util.function.Function<InstSet, Set<T>> of,
            final java.util.function.Function<T, fURI> identityOf) {
        final Set<T> merged = new LinkedHashSet<>(own);
        final Set<fURI> seen = new LinkedHashSet<>();
        own.forEach(t -> {
            final fURI id = identityOf.apply(t);
            if (null != id) seen.add(id);
        });
        for (final InstSet isa : this.ownReferences()) this.mergeFrom(merged, seen, of.apply(isa), identityOf);
        if (null != this.previous) this.mergeFrom(merged, seen, of.apply(this.previous), identityOf);
        return merged;
    }

    private <T> void mergeFrom(
            final Set<T> merged,
            final Set<fURI> seen,
            final Set<T> entries,
            final java.util.function.Function<T, fURI> identityOf) {
        for (final T t : entries) {
            final fURI id = identityOf.apply(t);
            if (null == id || seen.add(id)) merged.add(t);
        }
    }
}
