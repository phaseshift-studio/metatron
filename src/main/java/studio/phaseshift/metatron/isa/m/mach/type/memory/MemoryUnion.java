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

package studio.phaseshift.metatron.isa.m.mach.type.memory;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.TypeGraph;
import studio.phaseshift.metatron.isa.m.mach.type.ComponentUnion;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Set;

import static studio.phaseshift.metatron.Tokens.SPACE;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MEMORY_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A {@link Memory} that is a union of a frame's own level ({@link #current()}) and its enclosing level
 * ({@link #previous()}), the latter possibly itself a union — so a traversal recurses to the root.
 * <p>
 * The union rule is the space rule: a space is the atomic unit of access. A read answers from the nearest level
 * that declares the address; a write to an address an ancestor already declares is written through to that
 * ancestor; a write to a new address materializes this level's own memory and is received there. Popping the frame
 * closes only {@link #current()}, so the ancestor's spaces (and any write-through) survive.
 * <p>
 * <b>A name is not an address.</b> The traversal above is for <em>addresses</em> — vids that are absolute, or that
 * carry a scheme or an authority. A <em>relative</em> vid is a NAME: it is bound in this level's own frame (the
 * thread's arg stack, whose root frame is this machine's), and it is answered here and nowhere else. Letting a
 * relative vid into the traversal is what published a machine-local binding to an enclosing machine: the ancestor's
 * catch-all {@code /#} space claims every relative vid, so {@code who -> 1} written in a child was received in the
 * root's space and was readable from a sibling. The split is the one {@link Memory#write} already makes.
 */
public class MemoryUnion extends Component.Base implements Memory, ComponentUnion<Memory> {

    private Memory current;
    private final Memory previous;

    public MemoryUnion(final Memory previous) {
        super(mutableMap(), MACH_MEMORY_TID, null);
        this.previous = previous;
        // the own level routes the instruction sets ITS frame mounted, so it must know the frame: the union's machine
        // (the level itself stays unparented — its machine-key fallback is untouched)
        this.current = new BasicMemory().union(this);
        // the level's type graph is pushed over the enclosing level's, as the level is (TypeGraph#previous)
        this.current.typeGraph().previous(previous.typeGraph());
        // The space index is reflected into the union's OWN bindings, exactly as BasicMemory reflects its own
        // (`this.jvm().put(uri(SPACE), this.spaces)`). MachineSpace.read answers a mounted space by traversing
        // owner.at("mem/space/<name>") through the memory rec's jvm, so without this entry a space mounted in a
        // pushed machine is unreachable-as-live: the read falls through to a flattened copy and the space's tid
        // degrades to /m/rec. `spaces()` delegates to `current.spaces()`, a stable Rec field, so this is the live index.
        this.jvm().put(uri(SPACE), this.spaces());
    }

    // ======================== the union ========================

    @Override
    public Memory current() {
        return this.current;
    }

    @Override
    public Memory previous() {
        return this.previous;
    }

    /**
     * This level's own memory.
     */
    private Memory own() {
        return this.current;
    }

    /**
     * THE FRAME'S MEMORY VERSION ({@link Component#version()}): the largest of the union's own (a write under its
     * {@code ::mem}), its own level's (a space this frame mounted) and the enclosing memory's, so a mount above moves it
     * and a mount here moves nothing above.
     */
    @Override
    public long version() {
        final long own = null == this.current ? super.version() : Math.max(super.version(), this.current.version());
        return Math.max(own, this.previous.version());
    }

    /**
     * the level whose space covers {@code vid} changed: this frame's, when its own level holds the space, else the
     * enclosing level's
     */
    @Override
    public void changed(final fURI vid) {
        if (null != this.current && this.current.hasSpaceFor(vid)) this.changed();
        else this.previous.changed(vid);
    }

    @Override
    public void close() {
        try {
            if (null != this.current)
                this.current.close();
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    // ======================== the union traversal ========================

    @Override
    public boolean hasSpaceFor(final fURI vid) {
        return (null != this.current && this.current.hasSpaceFor(vid)) || this.previous.hasSpaceFor(vid);
    }

    @Override
    public <SPACE extends Space> SPACE findSpace(final fURI vid) {
        if (null != this.current && this.current.hasSpaceFor(vid))
            return this.current.findSpace(vid);
        return this.previous.findSpace(vid);
    }

    @Override
    public <SPACE extends Space> SPACE getSpace(final fURI vid) {
        if (null != this.current && this.current.hasSpaceFor(vid))
            return this.current.getSpace(vid);
        return this.previous.getSpace(vid);
    }

    /**
     * A vid that names an <em>address</em> rather than a machine-local name — the split {@link Memory#write}
     * makes, and which the fall-through below is written for. Only an address may be answered by an enclosing
     * level once no space has spoken.
     */
    private static boolean isAddress(final fURI vid) {
        return vid.isAbsolute() || vid.hasScheme() || vid.hasHost();
    }

    @Override
    public Obj read(final fURI vid) {
        // ~ IS HERE (§6): ~/x is here's data, ~::proc/fail here's part, ~::..::c:: a sibling, resolved to the location
        if (Machine.Helper.fromHere(vid))
            return this.read(Machine.Helper.locate(Machine.current().vid(), vid));
        // A NAME is answered by the innermost frame that bound it, so THIS level answers first and only a miss
        // falls through. Asking `previous` first is what let an ancestor's frame answer for a child — and it is
        // also why the ordering matters rather than the traversal: an ancestor's catch-all # space covers every name,
        // so a name must be given to the level that owns it before any enclosing space is consulted. A miss still
        // falls through, because a short name may really be an address an enclosing level holds (`count` is
        // resolved by the root's `big()` escalation to `/m/inst/count`).
        if (!isAddress(vid)) {
            final Obj local = this.own().read(vid);
            return local.isNoObj() ? this.previous.read(vid) : local;
        }
        // An ADDRESS traversals the levels' spaces, nearest first, and falls through to the enclosing level.
        final Space space = this.findSpace(vid);
        if (null != space) {
            final Obj result = this.through(space, vid);
            if (!result.isNoObj())
                return result;
            // the nearest level declared the vid but answered noobj — the enclosing level may still have it.
        }
        return this.previous.read(vid);
    }

    @Override
    public Obj write(final fURI vid, final Obj obj) {
        // ~ is resolved as Memory.write resolves it, the obj's own ~ vid with it (Machine.write resolves both first)
        if (Machine.Helper.fromHere(vid)) {
            final fURI resolved = Machine.Helper.locate(Machine.current().vid(), vid);
            if (vid.equals(obj.vid()))
                obj.selfVID(resolved);
            return this.write(resolved, obj);
        }
        // A NAME binds in this level's own frame and is never written through to an enclosing level — which is
        // how a child's binding reached the root machine and was readable from its siblings. No alignPrefix here,
        // mirroring Memory.write: a write routes on the vid it was given.
        if (!isAddress(vid))
            return this.own().write(vid, obj);
        final Space space = this.findSpace(vid);
        if (null == space)
            return this.own().write(vid, obj);
        // a write to an address through a level's space tells the type graphs once it has been received, as Memory.write does (a
        // write the own level takes is its, which tells them there): this level's and every level's above it, where the
        // address's type may have been resolved
        try {
            return this.through(space, vid, obj);
        } finally {
            this.typeGraph().onWrite(vid);
        }
    }

    // ======================== redirect to current, else previous ========================

    @Override
    public fURI redirect(final fURI furi, final boolean big) {
        // current's routes win; fall through to previous when current has no route. BasicMemory.redirect echoes the
        // vid unchanged (base path intact) when its routing tables don't cover it — that echo is the "not found here".
        if (null != this.current) {
            final fURI resolved = this.current.redirect(furi, big);
            if (!resolved.basePath().equals(furi.basePath()))
                return resolved;
        }
        return this.previous.redirect(furi, big);
    }

    @Override
    public Set<fURI> redirects(final fURI small) {
        // A NAME MAY BE REGISTERED AT MORE THAN ONE LEVEL, so the candidates are the union, the nearer level's first
        // -- the same current-then-previous traversal redirect() makes, but answering with every candidate rather than
        // the one winner, because the asker supplies the root the winner has to suit.
        final Set<fURI> own = this.current.redirects(small);
        final Set<fURI> outer = this.previous.redirects(small);
        if (own.isEmpty() || outer.isEmpty())
            return own.isEmpty() ? outer : own;
        final Set<fURI> merged = new java.util.LinkedHashSet<>(own);
        merged.addAll(outer);
        return merged;
    }

    @Override
    public Rec spaces() {
        return null != this.current ? this.current.spaces() : this.previous.spaces();
    }

    @Override
    public Rec stackBaseFrame() {
        return null != this.current ? this.current.stackBaseFrame() : this.previous.stackBaseFrame();
    }

    @Override
    public TypeGraph typeGraph() {
        return null != this.current ? this.current.typeGraph() : this.previous.typeGraph();
    }

    // ======================== writes are received in this level ========================

    @Override
    public Rec prefixes() {
        // THIS LEVEL's rows: the union's own memory, never the enclosing one (the parental traversal is the Helper's)
        return null != this.current ? this.current.prefixes() : rec();
    }

    @Override
    public void registerRedirect(final fURI small, final fURI big) {
        this.own().registerRedirect(small, big);
    }

    @Override
    public void unregisterRedirect(final fURI small, final fURI big) {
        this.own().unregisterRedirect(small, big);
    }

    @Override
    public void addSpace(final Space space) {
        // Never evict the parent's space of the same pattern — install ours alongside it and shadow. Shadowing is
        // the UNION working: a frame's own interior speaks for its pattern and every miss still traversals outward, so
        // this is the normal case rather than something to report. (It used to warn on every frame mount.)
        this.own().addSpace(space);
    }

    @Override
    public void removeSpace(final fURI pattern) {
        this.own().removeSpace(pattern);
    }
}
