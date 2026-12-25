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

import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public abstract class AbstractSpace<SJVM> extends MRec implements Space {

    protected fURI pattern;
    protected SJVM sjvm;
    protected GraphittyLogger LOG;

    public AbstractSpace(final SJVM sjvm, final Map<Obj, Obj> config, final fURI tid, final fURI vid) {
        this(sjvm, config, tid, vid, true);
    }

    protected AbstractSpace(final SJVM sjvm, final Map<Obj, Obj> config, final fURI tid, final fURI vid, final boolean autoRegister) {
        super(config, tid, vid);
        InstSet.JREService.Helper.verifyClass(this.getClass(), vid);
        this.sjvm = sjvm;
        this.at(PATTERN, uri(this.pattern = this.at(PATTERN).apply().uriValue()), MUTABLE);
        // A SPACE ALWAYS CARRIES ITS Q-PROC SLOT: an addressable list is what lets `@<space>/q >>= …` append a q-proc
        // after boot (an absent slot reads noobj, and an update on noobj has nothing to write back)
        if (this.at(uri(QPROC)).isNoObj())
            this.at(uri(QPROC), lst(), MUTABLE);
        LOG = Graphitty.log(this);
        // Don't auto-register InstSets - they're registered via import AFTER full construction.
        // A space self-registers into the memory of the machine being constructed IN (current), not the root.
        // autoRegister=false is for spaces that are NOT frame-scoped (the thread-local arg stack, the root type
        // cache): registering one of those into the current frame's own level would shadow the parent's /sys and
        // /m spaces behind an empty catch-all.
        if (autoRegister && Machine.loaded() && !(this instanceof Machine) && !(this instanceof InstSet))
            Machine.current().memory().addSpace(this);
    }

    @Override
    public Obj read(final fURI vid) {
        // A SCHEMA SPACE'S SCHEMA IS READ WHERE ITS ROUTE PUTS IT (SchemaSpace.Helper.mount), never from its own store
        if (this instanceof SchemaSpace schemaSpace && SchemaSpace.Helper.inSchema(schemaSpace, vid))
            return Machine.read(Space.Helper.routeFromSpace(vid, this.routes()));
        // A direct space read projects its named paths through the same door as each ordinary field read.
        if (vid.hasBranches() ? vid.branches().anyMatch(term -> null != term.firstTag()) : null != vid.firstTag())
            return Space.Helper.readPaths(vid, this::read);
        // A ROUTE THAT IS A CALL PLACES WHAT IT COVERS (Space.Helper.places): an access placed elsewhere is read through
        // the door at its place, and the parts of a whole answer together, as the written sum of its places does
        final List<fURI> places = this.jvm().containsKey(ROUTE_KEY) ? Space.Helper.places(this.routes(), vid, false) : List.of();
        // ... and a set read at its address is its places' parts folded back into the shape written (Marko, 2026-12-02:
        // what comes out looks like what went in): recs join into the rec, and anything else, a bag's arrows, streams
        if (!places.isEmpty()) {
            final List<Obj> parts = places.stream().map(place -> Machine.read(Space.Helper.reach(place))).filter(part -> !part.isNoObj()).toList();
            // ... the joined rec is ONE obj, answered from this address, so it is stamped with it (Space.Helper.stamp):
            // a merge keeps its first part's vid, a place's. The join is a new rec (each part a stamped copy), so the
            // stamp is set on it, and no stored obj is touched
            return parts.size() > 1 && parts.stream().allMatch(Obj::isRec)
                    ? parts.stream().map(Obj::asRec).reduce(Rec::plus).orElseThrow().selfVID(vid)
                    : objs(parts.stream().flatMap(Obj::stream));
        }
        // ... and an access already placed (?hop=0) is this store's, the mark spent here: a store keys by the whole
        // address, and memSpace filed a write that kept it under another name
        final fURI address = vid.hasQ(HOP) ? vid.removeQ(HOP) : vid;
        // A SPACE REFUSES A QUERY IT DOES NOT SPEAK. This is the source's own verdict, and it belongs here rather
        // than in the layer: the network is offered every host-bearing address and declines most of them, so a
        // check there would reject a ?incrq that belongs to the space the write is headed for.
        QProc.Helper.checkQProcs(this, address);
        // the q-proc pipeline (pre_read, this space's read, post_read) has one home (QProc.Layer), so a source
        // declares its q-procs and never re-derives the order
        final Obj read = QProc.Layer.read(this, address, () -> Space.Helper.resolveRead(this, address));
        // A PLACED READ OF A WHOLE IS THIS PLACE'S SHARE (Space.Helper.share): a store may hold more than its place is
        // hashed, as every peer that loads the whole graph does
        return vid.hasQ(HOP) && this.jvm().containsKey(ROUTE_KEY) ? Space.Helper.share(this.routes(), vid, read) : read;
    }

    @Override
    public Obj write(final fURI vid, final Obj obj) {
        // ... and never written through it: spaces share a schema, and it changes at its own address
        if (this instanceof SchemaSpace schemaSpace && SchemaSpace.Helper.inSchema(schemaSpace, vid))
            return fail("%s is the schema of %s: it is written at %s", vid, this.vid(), Space.Helper.routeFromSpace(vid, this.routes()));
        if (Space.Helper.hasOpenSpan(vid)) return Space.Helper.writeSpan(this, vid, obj);
        // A WRITE PLACED ELSEWHERE REPLACES ITS SHARES (Space.Helper.shares): each place is written its share of the value,
        // whole and in the shape written, and a refused share is never hidden
        final Map<fURI, Obj> shares = this.jvm().containsKey(ROUTE_KEY) ? Space.Helper.shares(this.routes(), vid, obj) : Map.of();
        if (!shares.isEmpty()) {
            final List<Obj> answers = shares.entrySet().stream()
                    .map(share -> Machine.write(Space.Helper.reach(share.getKey()), share.getValue()))
                    .toList();
            final List<Obj> failed = answers.stream().filter(Obj::isFail).toList();
            // an update, or a replace that names its condition, answers what its places answered (Machine.Helper)
            return !failed.isEmpty() ? objs(failed) : vid.hasQ(UPDATE) || Machine.Helper.conditional(vid) ? objs(answers) : obj;
        }
        final boolean replace = vid.hasQ(REPLACE);
        final fURI unplaced = vid.hasQ(HOP) ? vid.removeQ(HOP) : vid;
        final fURI address = replace ? unplaced.removeQ(REPLACE) : unplaced;
        // Root type enforcement: if this space declares a root type constraint and the write
        // targets a document root (1 or 2 non-branch path segments), reject non-conforming values.
        //   1-segment: e.g. mongo:ddd -> [...] (auto-generated document ID)
        //   2-segment: e.g. mongo:col/docId -> [...] (explicit document write)
        // Deletes (noobj) are always permitted. Sub-field writes (3+ segments) bypass this check.
        if (!obj.isNoObj() && Typer.Helper.objWrite() && this.enforceRootConstraint(address, obj)) {
            final Obj rootConstraint = this.at(uri(ROOT)).orElse(null);
            if (rootConstraint != null && !rootConstraint.isNoObj()
                    && !address.isBranch()
                    && !address.segments().isEmpty() && address.segments().size() <= 2
                    && !obj.test(rootConstraint.as())) {
                return fail("space %s requires %s at root; got %s", this.vid(), rootConstraint, obj.type());
            }
        }
        // a space refuses a query it does not speak (see read: the check is the source's, not the layer's), and a
        // write a ?docq too: a doc written where no docq keeps it would be written to the address itself
        QProc.Helper.checkQProcs(this, address, true);
        // A SCHEMA SPACE ADMITS WHAT A WRITE ASKS A COLLECTION TO HOLD FIRST (SchemaSpace.admit, Marko 2026-12-24): its own
        // type widens to hold it, and a declared type that refuses it refuses the write, before typeq's guard sees it. A
        // q-proc's own write (x?typeq, x?incrq) is the q-proc's
        if (this instanceof SchemaSpace schemaSpace && this.qs().lstValue().stream()
                .noneMatch(q -> q instanceof QProc proc && address.hasQ(proc.pattern()))) {
            try {
                schemaSpace.admit(address, obj);
            } catch (final MTronException e) {
                return fail(e);
            }
        }
        // the write pipeline (pre_write, qless_write, this space's write, post_write) lives in QProc.Layer --
        // the space's own answer is the obj the caller handed in: resolveWrite's return is bookkeeping, and
        // handing it back would change what `x -> y` evaluates to. The store keeps the obj STRIPPED (Space.Helper.strip:
        // a stored obj has no vid), and the caller's obj keeps its own, so an anchor goes on writing back. It keeps it
        // at its KEY (Space.Helper.key): the address's data path and what names the obj, so x?k=v is written to x, and
        // a value written at a signature first deletes the instruction the signature names
        // (Space.Helper.replacesSignature)
        return QProc.Layer.write(this, address, obj, () -> {
            final fURI written = fURI.Helper.literalTagPath(address, false);
            if (Space.Helper.replacesSignature(written, obj))
                Space.Helper.resolveWrite(this.LOG, this, Space.Helper.key(written, noobj()), noobj(),
                        this.directWriter(), this.directReader(), false);
            Space.Helper.resolveWrite(this.LOG, this, Space.Helper.key(written, obj, this.writerQueries()),
                    Space.Helper.strip(obj), this.directWriter(), this.directReader(), replace);
            return obj;
        });
    }

    /**
     * THE QUERIES THIS STORE'S OWN WRITER TAKES, handed to it beside the key of a write (Space.Helper.key): fsSpace's
     * ?mimeq names the encoding a file is written in. A store takes none, as no query names what it keeps.
     *
     * @return the query names kept on the key
     */
    protected String[] writerQueries() {
        return new String[0];
    }

    /**
     * Whether the root type constraint (if any) should be enforced for this
     * write.  Defaults to {@code true}; subclasses with a reserved flat
     * namespace (e.g. dcmntSpace's {@code kv_store}) may override to relax it
     * for that namespace so non-Rec roots are accepted rather than rejected.
     *
     * @param vid the write target address
     * @param obj the value being written
     * @return {@code true} to enforce the root constraint, {@code false} to bypass it
     */
    protected boolean enforceRootConstraint(final fURI vid, final Obj obj) {
        return true;
    }

    // a direct map read: every read and write in the VM asks its space whether it holds a route
    static final Obj ROUTE_KEY = uri(ROUTE);

    @Override
    public Map<Uri, Obj> routes() {
        return this.at(ROUTE).orElse(rec0()).jvmAs();
    }

    @Override
    public fURI redirect(final fURI furi, final boolean external) {
        return external ? Space.Helper.routeFromSpace(furi, this.routes()) : Space.Helper.routeToSpace(furi, this.routes());
    }

    @Override
    public fURI pattern() {
        return this.pattern;
    }

    @Override
    public SJVM sjvm() {
        return this.sjvm;
    }

    @Override
    public Space tid(final fURI tid) {
        //Space.Helper.noCloneWarning(this);
        return this;
    }

    @Override
    public Space clone() {
        // Rely on MRec's clone (AbstractSpace extends MRec): a shallow copy whose jvm map is a FRESH LinkedHashMap,
        // which is the half that matters for a child frame — a naive shallow copy would share the parent's map, so a
        // write in the child would appear in the parent. Stubbing this to `return this` made every clone-based
        // derivation silently return the original (and `Obj.vid(fURI)`, which IS clone(jvm, tid, vid), a no-op on a
        // machine — so `clone().selfVID(v)` retargeted the PARENT instead of minting a child).
        return (Space) super.clone();
    }


    @Override
    public Space clone(final Object jvm, final fURI tid, final fURI vid) {
        return (Space) super.clone(jvm, tid, vid);
    }

    @Override
    public Space self(final Object jvm, final fURI tid, final fURI vid) {
        // Fall back to the current id only when the argument is ABSENT. The previous form was
        // `null == this.tid() ? tid : this.tid()` — it kept the existing value whenever there was one, so an
        // EXPLICIT vid was silently ignored. That is why every clone-based derivation on a space returned the
        // original address: vid(), selfVID() and the 3-arg clone all funnel through here, so `clone().selfVID(v)`
        // could not retarget a clone that already carried its parent's vid. A null argument still means "leave it".
        return (Space) super.self(jvm, null == tid ? this.tid() : tid, null == vid ? this.vid() : vid);
    }

    @Override
    public String toString() {
        return Space.Helper.spaceToString(this);
    }

    @Override
    public int hashCode() {
        return Space.Helper.spaceHashCode(this);
    }

    @Override
    public boolean equals(final Object other) {
        return Space.Helper.spaceEquals(this, other);
    }
}
