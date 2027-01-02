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

import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;
import java.util.function.Supplier;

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
        //this.addQ(QCollection.refQ());
        //this.addQ(QCollection.mintQ());
        //this.addQ(QCollection.docQ());
        //this.addQ(QCollection.decQ());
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

    private Obj pendingLhs;
    private Poly<?, ?> pendingArgs;
    // sjvm() hands out a live Stack. Once a caller holds it, even later pushes must be visible immediately.
    private boolean exposed;
    private static final fURI LHS_ADDRESS = fURI.Singleton.f(LHS);
    private static final fURI ARGS_ADDRESS = fURI.Singleton.f(ARGS);

    private void materialize() {
        if (this.pendingArgs == null) return;
        final Obj lhs = this.pendingLhs;
        final Poly<?, ?> args = this.pendingArgs;
        this.pendingArgs = null;
        this.pendingLhs = null;
        final int depth = this.sjvm.size();
        try {
            this.push(rec(LHS, lhs, ARGS, args));
        } finally {
            // Construction may reenter the stack, so hide the pending frame while constructing it.
            // If its push failed, popCall still has only the arguments to remove.
            if (this.sjvm.size() == depth) {
                this.pendingLhs = lhs;
                this.pendingArgs = args;
            }
        }
    }

    @Override
    public Stack<Poly<?, ?>> sjvm() {
        this.materialize();
        this.exposed = true;
        return super.sjvm();
    }

    @Override
    public Space clone() {
        this.sjvm();
        return super.clone();
    }

    /** Push the computed arguments. Defer their two-key caller record until an operation needs the record itself. */
    public void pushCall(final Obj lhs, final Poly<?, ?> args) {
        this.push(args);
        this.pendingLhs = lhs;
        this.pendingArgs = args;
        // A bag can change between empty, singleton and many. Record construction observes it at entry.
        if (this.exposed || !Space.Helper.plain(lhs) || lhs.isObjs() || !Space.Helper.plain(args) || LOG.logger().isTraceEnabled()) {
            try {
                this.materialize();
            } catch (final RuntimeException | Error failure) {
                this.popCall();
                throw failure;
            }
        }
    }

    /** Pop both logical frames. A call can finish without ever constructing its caller record. */
    public void popCall() {
        if (this.pendingArgs == null) this.pop();
        this.pendingArgs = null;
        this.pendingLhs = null;
        this.pop();
    }

    /** Set aside this thread's argument frames while a machine-relative binding is read. */
    public <T> T withoutArgs(final Supplier<T> body) {
        this.materialize();
        final var frames = new ArrayList<>(this.sjvm);
        this.clear();
        try {
            return body.get();
        } finally {
            this.clear();
            this.sjvm.addAll(frames);
        }
    }

    public void clear() {
        this.pendingArgs = null;
        this.pendingLhs = null;
        this.sjvm.clear();
    }

    @Override
    public Obj read(final fURI vid) {
        // A TRAILING '/' READS THE ARROWS BELOW A HEAD (Marko, 2026-12-05), as a space's branch read does
        // (Space.Helper.resolveRead): z/ reads as z/+/ does, z's children
        return this.read(vid.isBranch() && !vid.hasPattern() ? vid.asNode().extend("+").asBranch() : vid, true);
    }

    /**
     * THE BINDING A NAME READS, UNFIRED (Marko, 2026-11-30): the read's own scope traversal, the frames innermost first and
     * the machine's bindings last, each asked with atDirect, so an auto reference bound to the name comes back as bound
     * rather than fired. A planner reads what a name stands for here, never through a read of its value.
     */
    public Obj binding(final fURI vid) {
        return this.read(vid, false);
    }

    private Obj read(final fURI requested, final boolean fire) {
        // a frame's variable is data, read or bound, so a compile that reads one is no compile to keep
        // (Cache), and one that reads no data reads none
        if (!Cache.reads()) return noobj();
        Cache.touch();
        if (this.pendingArgs != null) {
            final Obj value = requested.equals(LHS_ADDRESS) ? this.pendingLhs : requested.equals(ARGS_ADDRESS) ? this.pendingArgs : null;
            if (value != null && !value.isNoObj() && Space.Helper.plain(value) && !value.isObjs())
                return value;
            // The deferred frame has exactly two keys. An ordinary name missing from it is read below.
            if (value != null || !requested.isLocal() || !requested.isRelative() || requested.segmentLength() != 1
                    || requested.hasPattern() || requested.hasTemplates() || requested.hasDotSegments()
                    || !requested.toString().equals(requested.name()))
                this.materialize();
        }
        final fURI vid = fURI.Helper.literalTagPath(requested, false);
        // innermost first. Only a body written in mtron pushes (Processor.invoke): its args, and above them its lhs and
        // args, so *lhs and *args are the top frame's keys and *x falls through to the args frame
        // A poly drops the wildcard's key when it hands the remaining path to a child. A space's branch
        // listing keeps that key, so list a multi-step pattern from the value reached at its literal head.
        final fURI patternHead = fire && vid.isBranch() && vid.hasPattern() ? Space.Helper.head(vid) : null;
        for (int i = this.sjvm.size() - 1; i >= 0; i--) {
            final Poly<?, ?> layer = this.sjvm.get(i);
            if (patternHead != null && patternHead.segmentLength() + 1 < vid.segmentLength()) {
                final Obj held = patternHead.segmentLength() == 0 ? layer : layer.at(patternHead.toUri());
                if (held.isNoObj())
                    continue;
                final Obj listing = Space.Helper.readHeld(requested, patternHead, held);
                if (!listing.isNoObj())
                    return listing;
                continue;
            }
            final Uri index = vid.basePath().toUri();
            final Obj result = fire ? layer.at(index) : layer.atDirect(index);
            if (result.isNoObj())
                continue;
            if (!vid.isBranch())
                return result;
            // Keep the frame's own traversal through references and streams. Quote only the key of a listed relation.
            return objs(result.stream().map(entry -> {
                if (!entry.isRel() || !entry.asRel().jvm().get0().isUri())
                    return entry;
                final fURI key = entry.asRel().jvm().get0().uriValue();
                final fURI slot = key.hasScheme() ? fURI.Singleton.empty().extend(key.toString()) : key;
                final fURI listed = fURI.Helper.literalTagPath(slot, true);
                return listed == slot ? entry : entry.asRel().first(uri(listed));
            }));
        }
        if (!vid.isBranch())
            return fire ? rootFrame().at(vid.toUri()) : rootFrame().atDirect(vid.toUri());
        final fURI head = Space.Helper.head(vid);
        return objs(Space.Helper.unrollPoly(fURI.Singleton.empty(), rootFrame(), vid.qLess().resolve().asNode()).stream()
                .filter(id -> !id.obj().isNoObj())
                .map(id -> rel(fURI.Helper.literalTagPath(Space.Helper.rest(head, id.furi()), true).toUri(), id.obj())));
    }

    @Override
    public Obj write(final fURI requested, final Obj obj) {
        final fURI vid = fURI.Helper.literalTagPath(requested, false);
        // a binding refuses a q-proc the stack does not declare, as a space's write does (AbstractSpace.write), and a
        // value written at a signature first unbinds the instruction the signature names
        // (Space.Helper.replacesSignature). ?decq is the exception: the stack never runs a q-proc, so a relative
        // type's declaration is stored as a bare binding and read back by basePath (QCollection.declaration), so it is
        // checked without it and kept by Space.Helper.key as the name alone
        QProc.Helper.checkQProcs(this, vid.hasQ(QCollection.DECQ) ? vid.removeQ(QCollection.DECQ) : vid, true);
        if (Space.Helper.replacesSignature(vid, obj))
            this.write(Space.Helper.key(vid, noobj()), noobj());
        // A BOUND OBJ HAS NO VID, as a stored one has none (Space.Helper.strip, Marko 2026-12-05): x -> @y binds y's plain
        // value, never an anchor to y. A live obj (an analyzer) is no plain value: strip leaves it as it is, so it keeps the
        // anchor @ gave it, and @x >>= ... still writes to y. The write answers the obj it was handed. A frame a body
        // pushes holds its args as given (Processor.invoke), so an anchor passed into a body stays one there
        final Obj value = Space.Helper.strip(obj);
        final Rec rootFrame = rootFrame();
        LOG.trace("writing %s to %s in %s [{{y}}root{{/y}}: %s]", value, vid, this.sjvm, rootFrame.jvm());
        // a single-segment write is a binding (replace), a nested write is a path (merge into the poly there):
        // `a -> {5,6,7}` overwrites `a`, while `a/b/c -> {4,5,6}` folds into `a`'s c
        // A BINDING IS NAMED BY ITS KEY (Space.Helper.key, Marko, 2026-12-21: "just x is x in space"): x?replace binds
        // x, never a second x, while an instruction keeps its signature, so f?dom=int and f?dom=str bind two overloads.
        // A nested ?replace replaces the slot where a nested write would merge into the bag it holds
        final fURI key = Space.Helper.key(vid, obj);
        if (1 == vid.asNode().segmentLength())
            rootFrame.jvm().put(key.toUri(), value);
        else {
            // a path is resolved first, as a read resolves it, so its head and the segments read below it are the read's
            final fURI path = key.resolve();
            final Uri at = path.toUri();
            // A PATH BELOW A VALUE IS WRITTEN BESIDE IT (Marko, 2026-12-28: "keep both, read the sum"): a path that meets
            // a value that is no poly above its end, at any depth, is a binding of its own, as a store of flat keys keeps
            // it, and a later write or delete at that path replaces or removes that binding. A read adds the value and
            // what is below it, as Rec.at reads [a=>5,a/x=>6]>>a as {5,[x=>6]}, and rebinding or deleting the name
            // leaves the bindings beside it. Merged, the value was replaced by the nesting (Rec.at), so par::T@par/kid
            // erased the type uri::T@par and T(par) turned ephemeral. A pattern path is a path: pp -> 5; pp/+ -> 6 keeps
            // the 5 beside the pattern key
            if (rootFrame.jvm().containsKey(at) || belowAValue(rootFrame.jvm().get(uri(path.path().getFirst())), path)) {
                if (value.isNoObj())
                    rootFrame.jvm().remove(at);
                else
                    rootFrame.jvm().put(at, value);
            } else {
                // THE FRAME IS SHARED ACROSS THREADS, so its concurrent map is only put into and removed from: the path
                // is merged on a copy holding just the binding it starts at, and that binding is put back. Merging on the
                // frame itself (Poly.MUTABLE) would swap in a plain copy, and the next put would break another thread's
                // read. A path merged into a rec bound at the name goes with that rec when the name is rebound
                final Uri head = uri(path.path().getFirst());
                final Obj bound = rootFrame.jvm().get(head);
                rootFrame.jvm().putAll(rec(null == bound ? mutableMap() : mutableMap(head, bound))
                        .at(at, value, vid.hasQ(REPLACE) ? Poly.REPLACE_VALUE : Poly.MUTABLE).jvm());
            }
        }
        return obj;
    }

    /**
     * whether a path meets a value that is no poly above its end: the binding at its first segment, and below it each
     * poly the nesting holds, read down to the segment before the last. An unbound or deleted segment holds nothing,
     * and the nesting is read no further than a pattern segment, which names no one path: the path is merged there, so
     * how many entries the pattern would match never decides where it is written
     */
    private static boolean belowAValue(final Obj head, final fURI path) {
        final List<String> segments = path.segments();
        Obj above = head;
        for (int i = 1; null != above && !above.isNoObj(); i++) {
            if (!above.isPolyStruct())
                return true;
            if (i >= segments.size() - 1 || fURI.isPattern(segments.get(i)))
                return false;
            above = above.<Poly<?, ?>>as().atDirect(segments.get(i));
        }
        return false;
    }

    /**
     * the machine-scoped persistent bindings, shared across threads and dropped with the machine
     */
    private static Rec rootFrame() {
        return Machine.current().memory().stackBaseFrame();
    }

    public Obj peek() {
        this.materialize();
        return this.sjvm.isEmpty() ? noobj() : this.sjvm.getFirst();
    }

    public Obj pop() {
        this.materialize();
        final Poly frame = this.sjvm.pop();
        LOG.trace("popped frame {{_&r}}off{{/r&/_}} stack: %s [{{y}}depth{{/y}}: %d]", frame, this.sjvm.size());
        return frame;
    }

    public void push(final Poly frame) {
        this.materialize();
        this.sjvm.push(frame);
        LOG.trace("pushed frame {{_&g}}on{{/g&/_}} stack: %s [{{y}}depth{{/y}}: %d]", frame, this.sjvm.size());
    }
}
