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

package studio.phaseshift.metatron.isa.m.space;

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Stack;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.isa_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

public class variableStack extends AbstractSpace<Stack<Poly<?, ?>>> {

    public static final fURI STACK_SPACE_TID = M_ISA_TID.extend(SPACE).extend(STACK);
    public static final Type STACK_SPACE_TYPE = TypeBuilder.build()
            .tid(SPACE_TID)
            .vid(STACK_SPACE_TID)
            .constructor(instC(Tokens.M_ISA_INST_TID.dom(ALL.maybe()).rng(STACK_SPACE_TID),
                    lst(isa_(rec(uri(PATTERN), URI_TYPE)).tryToInst()), (lhs, inst) -> {
                        return Memory.ARG_STACK.get();
                    })).create();

    private final GraphittyLogger LOG = Graphitty.log(this);
    private final Space root;

    public Space root() {
        return this.root;
    }

    public variableStack(final fURI pattern) {
        // The arg stack is this thread's local variables, reached via Memory.argStack(), not a machine space: its
        // bindings persist through the machine's root frame, never through the space index. So it (and its root)
        // must not auto-register into the current machine — inside a frame its +/# would match /sys and /m and
        // shadow the parent's real spaces.
        super(new Stack<>(), mutableMap(uri(PATTERN), uri(pattern)), STACK_SPACE_TID, null, false);
        this.root = memSpace.unregistered(this.pattern, null);
        this.addQ(QCollection.refQ());
        this.addQ(QCollection.mintQ());
        this.addQ(QCollection.docQ());
        this.addQ(QCollection.decQ());
    }

    @Override
    public Space addQ(final QProc q) {
        this.root.addQ(q);
        return super.addQ(q);
    }

    @Override
    public void close() {
        try {
            this.root.close();
            super.close();
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    public void clear() {
        this.sjvm().clear();
    }

    @Override
    public Obj read(final fURI vid) {
        // A TRAILING '/' NAMES THE RELATION from an address to its obj (Marko, 2026-11-10), keyed by the full relative
        // address as a space keys it: z/0/ is the one rel z/0 => *z/0, the node read as any node is
        if (vid.isBranch() && !vid.hasPattern()) {
            final fURI node = vid.asNode();
            final Obj obj = this.read(node);
            return obj.isNoObj() ? obj : rel(node.toUri(), obj);
        }
        return this.read(vid, true);
    }

    /**
     * THE BINDING A NAME READS, UNFIRED (Marko, 2026-11-30): the read's own scope walk, the frames innermost first and
     * the machine's bindings last, each asked with atDirect, so an auto reference bound to the name comes back as bound
     * rather than fired. A planner reads what a name stands for here, never through a read of its value.
     */
    public Obj binding(final fURI vid) {
        return this.read(vid, false);
    }

    private Obj read(final fURI vid, final boolean fire) {
        // innermost first. Only a body written in mtron pushes (Processor.invoke): its args, and above them its lhs and
        // args, so *lhs and *args are the top frame's keys and *x falls through to the args frame
        for (int i = this.sjvm().size() - 1; i >= 0; i--) {
            final Poly<?, ?> layer = this.sjvm().get(i);
            final Uri index = vid.basePath().toUri();
            final Obj o = fire ? layer.at(index) : layer.atDirect(index);
            if (!o.isNoObj())
                return o;
        }
        // ... and a wildcard's z/+/ is each match at its own address (z/0 => 1): the frame is unrolled from the
        // relative root (the empty address) as a space unrolls a poly. A value-level at() walk keys its rels by the
        // positions inside the value (0 => 1), because a value has no address
        return vid.isBranch()
                ? objs(Space.Helper.unrollPoly(fURI.Singleton.empty(), rootFrame(), vid.qLess().resolve().asNode()).stream()
                .filter(id -> !id.obj().isNoObj())
                .map(id -> rel(id.furi().toUri(), id.obj())))
                : fire ? rootFrame().at(vid.toUri()) : rootFrame().atDirect(vid.toUri());
    }

    @Override
    public Obj write(final fURI vid, final Obj obj) {
        // A BOUND OBJ HAS NO VID, as a stored one has none (Space.Helper.strip, Marko 2026-12-05): x -> @y binds y's value,
        // never an anchor to y. The write answers the obj it was handed. A frame a body pushes holds its args as given
        // (Processor.invoke), so an anchor passed into a body stays one there
        final Obj value = Space.Helper.strip(obj);
        final Rec rootFrame = rootFrame();
        LOG.trace("writing %s to %s in %s [{{y}}root{{/y}}: %s]", value, vid, this.sjvm, rootFrame.jvm());
        // a single-segment write is a binding (replace), a nested write is a path (merge into the poly there):
        // `a -> {5,6,7}` overwrites `a`, while `a/b/c -> {4,5,6}` folds into `a`'s c
        if (1 == vid.asNode().segmentLength())
            rootFrame.jvm().put(vid.toUri(), value);
        else {
            // THE FRAME IS SHARED ACROSS THREADS, so its concurrent map is only ever put into: the path is merged on a
            // copy holding just the binding it starts at, and that binding is put back. Merging on the frame itself
            // (Poly.MUTABLE) would swap in a plain copy, and the next put would break another thread's read.
            final Uri head = uri(vid.resolve().path().getFirst());
            final Obj bound = rootFrame.jvm().get(head);
            rootFrame.jvm().putAll(rec(null == bound ? mutableMap() : mutableMap(head, bound))
                    .at(vid.toUri(), value, Poly.MUTABLE).jvm());
        }
        return obj;
    }

    /**
     * the machine-scoped persistent bindings, shared across threads and dropped with the machine
     */
    private static Rec rootFrame() {
        return Machine.current().memory().stackBaseFrame();
    }

    public Obj peek() {
        return this.sjvm().isEmpty() ? noobj() : this.sjvm().getFirst();
    }

    public Obj pop() {
        final Poly frame = this.sjvm().pop();
        LOG.trace("popped frame {{_&r}}off{{/r&/_}} stack: %s [{{y}}depth{{/y}}: %d]", frame, this.sjvm().size());
        return frame;
    }

    public void push(final Poly frame) {
        this.sjvm().push(frame);
        LOG.trace("pushed frame {{_&g}}on{{/g&/_}} stack: %s [{{y}}depth{{/y}}: %d]", frame, this.sjvm().size());
    }
}
