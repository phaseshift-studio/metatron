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

package studio.phaseshift.metatron.furi.q;

import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.TriFunction;

import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Rec.Helper.cleanMap;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class BaseQ extends MRec implements QProc {

    protected final GraphittyLogger LOG = Graphitty.log(this);
    protected OnRead onRead;
    protected OnWrite onWrite;
    protected final fURI queryPattern;

    public BaseQ(final Map<Obj, Obj> jvm, final fURI queryPattern, final fURI tid) {
        this(jvm, queryPattern, tid, false);
    }

    protected BaseQ(final Map<Obj, Obj> jvm, final fURI queryPattern, final fURI tid, final boolean broadcasts) {
        this(jvm, queryPattern, tid, broadcasts, Calls.NONE);
    }

    private BaseQ(final Map<Obj, Obj> jvm, final fURI queryPattern, final fURI tid, final boolean broadcasts,
                  final Calls calls) {
        super(jvm, tid, null);
        this.jvm().put(uri(PATTERN), uri(queryPattern));
        this.queryPattern = queryPattern;
        this.onRead = new BaseOnRead(this.at(PRE_READ).as(), this.at(POST_READ).as(), this.at(QLESS_READ).as(), calls);
        this.onWrite = new BaseOnWrite(this.at(PRE_WRITE).as(), this.at(POST_WRITE).as(), this.at(QLESS_WRITE).as(),
                broadcasts, calls);
    }

    @Override
    public String toString() {
        return QProc.Helper.qToString(this);
    }

    @Override
    public int hashCode() {
        return QProc.Helper.qHashCode(this);
    }

    @Override
    public boolean equals(final Object other) {
        return QProc.Helper.qEquals(this, other);
    }

    @Override
    public fURI pattern() {
        return this.queryPattern;
    }

    @Override
    public Optional<QProc.OnWrite> onWrite() {
        return Optional.ofNullable(this.onWrite);
    }

    @Override
    public Optional<QProc.OnRead> onRead() {
        return Optional.ofNullable(this.onRead);
    }

    @Override
    public boolean readsQless() {
        return null != this.onRead && this.onRead.hasQlessReadHandler();
    }

    @Override
    public BaseQ clone(final Object jvm, final fURI tid, final fURI vid) {
        final BaseQ clone = (BaseQ) this.clone();
        clone.jvm = jvm;
        clone.tid = tid;
        clone.vid = vid;
        return clone;
    }

    @Override
    public Rec clone() {
        return super.clone();
    }

    /**
     * THE JAVA CALLS A Q-PROC WAS BUILT FROM ({@link #create}), one per hook, null where it has none. A hook runs on every
     * access through its source, so it is called as it was given (Marko, 2026-12-25: "We should make BaseQ fast"), where
     * applying the instruction the rec shows for it built a new instruction with its arguments on every access.
     */
    private record Calls(Function<fURI, Obj> preRead, BiFunction<fURI, Obj, Obj> postRead,
                         BiFunction<fURI, Obj, Obj> qlessRead, BiFunction<fURI, Obj, Obj> preWrite,
                         TriFunction<fURI, Obj, Obj, Obj> postWrite, BiFunction<fURI, Obj, Obj> qlessWrite) {
        private static final Calls NONE = new Calls(null, null, null, null, null, null);
    }

    /**
     * a hook the rec holds as an instruction, given its arguments and applied: the call of a q-proc built as a rec
     */
    private static Obj apply(final Inst hook, final Obj... args) {
        final Inst withArgs = hook.args(lst(args));
        return withArgs.f().apply(noobj(), withArgs);
    }

    public static class BaseOnRead extends MRec implements QProc.OnRead {
        // EACH HOOK IS CALLED, NEVER LOOKED UP: fixed at construction (a handler's rec takes no write) as the Java call the
        // q-proc was built from, else as the instruction the rec holds. Null is no hook
        private final Function<fURI, Obj> preRead;
        private final BiFunction<fURI, Obj, Obj> postRead;
        private final BiFunction<fURI, Obj, Obj> qlessRead;

        public BaseOnRead(final Inst preRead, final Inst postRead, final Inst qlessRead) {
            this(preRead, postRead, qlessRead, Calls.NONE);
        }

        private BaseOnRead(final Inst preRead, final Inst postRead, final Inst qlessRead, final Calls calls) {
            super(mutableMap(uri(PRE_READ), preRead, uri(POST_READ), postRead, uri(QLESS_READ), qlessRead), REC_TID, null);
            this.preRead = null != calls.preRead() ? calls.preRead()
                    : preRead.isNoObj() ? null : vid -> BaseQ.apply(preRead, uri(vid));
            this.postRead = null != calls.postRead() ? calls.postRead()
                    : postRead.isNoObj() ? null : (vid, obj) -> BaseQ.apply(postRead, uri(vid), obj);
            this.qlessRead = null != calls.qlessRead() ? calls.qlessRead()
                    : qlessRead.isNoObj() ? null : (vid, obj) -> BaseQ.apply(qlessRead, uri(vid), obj);
        }

        @Override
        public Optional<Obj> preRead(final Addressable source, final fURI vid) {
            if (this.preRead instanceof SourceRead read) return Optional.of(read.read(source, vid));
            return this.preRead(vid);
        }

        public Optional<Obj> preRead(final fURI vid) {
            if (null == this.preRead) return Optional.empty();
            final Obj result = this.preRead.apply(vid);
            return result.isNoObj() ? Optional.empty() : Optional.of(result);
        }

        public Optional<Obj> postRead(final fURI vid, final Obj obj) {
            if (null == this.postRead) return Optional.empty();
            // a handler that returns noobj says there is no such result -- that is a finding, not a no-op, so it
            // is carried out as noobj rather than dropped (which would fall back to the un-augmented read).
            return Optional.of(this.postRead.apply(vid, obj));
        }

        public Optional<Obj> qlessRead(final fURI vid, final Obj obj) {
            if (null == this.qlessRead) return Optional.empty();
            final Obj result = this.qlessRead.apply(vid, obj);
            return result.isNoObj() ? Optional.empty() : Optional.of(result);
        }

        @Override
        public boolean hasQlessReadHandler() {
            return null != this.qlessRead;
        }
    }

    public static class BaseOnWrite extends MRec implements QProc.OnWrite {

        private final boolean broadcasts;
        // each hook is called, never looked up, as a read's are
        private final BiFunction<fURI, Obj, Obj> preWrite;
        private final TriFunction<fURI, Obj, Obj, Obj> postWrite;
        private final BiFunction<fURI, Obj, Obj> qlessWrite;

        public BaseOnWrite(final Inst preWrite, final Inst postWrite, final Inst qlessWrite) {
            this(preWrite, postWrite, qlessWrite, false);
        }

        public BaseOnWrite(final Inst preWrite, final Inst postWrite, final Inst qlessWrite, final boolean broadcasts) {
            this(preWrite, postWrite, qlessWrite, broadcasts, Calls.NONE);
        }

        private BaseOnWrite(final Inst preWrite, final Inst postWrite, final Inst qlessWrite, final boolean broadcasts,
                            final Calls calls) {
            super(mutableMap(uri(PRE_WRITE), preWrite, uri(POST_WRITE), postWrite, uri(QLESS_WRITE), qlessWrite), REC_TID, null);
            this.broadcasts = broadcasts;
            this.preWrite = null != calls.preWrite() ? calls.preWrite()
                    : preWrite.isNoObj() ? null : (vid, obj) -> BaseQ.apply(preWrite, uri(vid), obj);
            this.postWrite = null != calls.postWrite() ? calls.postWrite()
                    : postWrite.isNoObj() ? null : (vid, oldObj, newObj) -> BaseQ.apply(postWrite, uri(vid), oldObj, newObj);
            this.qlessWrite = null != calls.qlessWrite() ? calls.qlessWrite()
                    : qlessWrite.isNoObj() ? null : (vid, obj) -> BaseQ.apply(qlessWrite, uri(vid), obj);
        }

        public Optional<Obj> preWrite(final fURI vid, final Obj obj) {
            if (null == this.preWrite) return Optional.empty();
            // A NOOBJ ANSWER IS AN ANSWER (2026-12-24), as postRead's is: a pre_write runs only for a write whose query
            // names its q-proc, so it has handled that write. Dropped, the layer went on to write noobj at the address
            // the store keeps without its query, deleting the data there (?constq -> noobj deleted the constant it lifted)
            return Optional.of(this.preWrite.apply(vid, obj));
        }

        public Optional<Obj> postWrite(final fURI vid, final Obj oldObj, final Obj newObj) {
            if (null == this.postWrite) return Optional.empty();
            final Obj result = this.postWrite.apply(vid, oldObj, newObj);
            return result.isNoObj() ? Optional.empty() : Optional.of(result);
        }

        public Optional<Obj> qlessWrite(final fURI vid, final Obj obj) {
            if (null == this.qlessWrite) return Optional.empty();
            final Obj result = this.qlessWrite.apply(vid, obj);
            return result.isNoObj() ? Optional.empty() : Optional.of(result);
        }

        @Override
        public boolean hasQlessHandler() {
            return null != this.qlessWrite;
        }

        @Override
        public boolean broadcasts() {
            return this.broadcasts;
        }
    }

    public static QProc create(final fURI tid, final fURI pattern,
                               final Function<fURI, Obj> preRead,
                               final BiFunction<fURI, Obj, Obj> postRead,
                               final BiFunction<fURI, Obj, Obj> preWrite,
                               final TriFunction<fURI, Obj, Obj, Obj> postWrite,
                               final BiFunction<fURI, Obj, Obj> qlessWrite) {
        return create(tid, pattern, preRead, postRead, preWrite, postWrite, qlessWrite, null, false);
    }

    /**
     * A q-proc of Java calls: its rec shows each hook as an instruction, and each access calls the hook itself.
     *
     * @param broadcasts true when {@code qlessWrite} is a broadcast rather than a guard (see
     *                   {@link QProc.OnWrite#broadcasts()})
     */
    public static QProc create(final fURI tid, final fURI pattern,
                               final Function<fURI, Obj> preRead,
                               final BiFunction<fURI, Obj, Obj> postRead,
                               final BiFunction<fURI, Obj, Obj> preWrite,
                               final TriFunction<fURI, Obj, Obj, Obj> postWrite,
                               final BiFunction<fURI, Obj, Obj> qlessWrite,
                               final BiFunction<fURI, Obj, Obj> qlessRead,
                               final boolean broadcasts) {
        return new BaseQ(cleanMap(mutableMap(
                uri(PATTERN), uri(pattern),
                null == preRead ? noobj() : uri(PRE_READ), null == preRead ? noobj() : instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(URI_TYPE), (lhs, inst) -> preRead.apply(inst.arg(0).uriValue())),
                null == postRead ? noobj() : uri(POST_READ), null == postRead ? noobj() : instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(URI_TYPE, T(ALL)), (lhs, inst) -> postRead.apply(inst.arg(0).uriValue(), inst.arg(1))),
                null == preWrite ? noobj() : uri(PRE_WRITE), null == preWrite ? noobj() : instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(URI_TYPE, T(ALL)), (lhs, inst) -> preWrite.apply(inst.arg(0).uriValue(), inst.arg(1))),
                null == postWrite ? noobj() : uri(POST_WRITE), null == postWrite ? noobj() : instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(URI_TYPE, T(ALL), T(ALL)), (lhs, inst) -> postWrite.apply(inst.arg(0).uriValue(), inst.arg(1), inst.arg(2))),
                null == qlessWrite ? noobj() : uri(QLESS_WRITE), null == qlessWrite ? noobj() : instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(URI_TYPE, T(ALL)), (lhs, inst) -> qlessWrite.apply(inst.arg(0).uriValue(), inst.arg(1))),
                null == qlessRead ? noobj() : uri(QLESS_READ), null == qlessRead ? noobj() : instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(URI_TYPE, T(ALL)), (lhs, inst) -> qlessRead.apply(inst.arg(0).uriValue(), inst.arg(1))))),
                pattern, tid, broadcasts, new Calls(preRead, postRead, qlessRead, preWrite, postWrite, qlessWrite));
    }
}
