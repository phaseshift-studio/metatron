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
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;

import static studio.phaseshift.metatron.Tokens.OBJ;
import static studio.phaseshift.metatron.Tokens.QPROC;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Something a {@code vid} can be read from and written to — the one contract every data source a
 * {@link studio.phaseshift.metatron.isa.m.mach.type.Machine} dispatches to shares.
 * <p>
 * The machine is the gatekeeper of a read: {@code Machine.read} asks its {@code network} (authority dispatch),
 * then its {@code memory} (data memory), then its {@code instset} (instruction memory), and each of those is an
 * {@code Addressable} — the same {@code read}/{@code write} signatures, the same {@code noobj}-means-decline
 * convention, so the dispatch is a traversal over uniform sources rather than three special cases. A {@link Space} is
 * the storage-structured refinement of this contract (pattern, routes); a component that is not a place —
 * the network, and eventually instruction memory — is an {@code Addressable} without being a {@code Space}.
 * <p>
 * <b>Q-procs belong to the contract, not to the storage structure.</b> {@link #qs()} declares the query processors
 * a source supports, and the interception itself is one implementation ({@link QProc.Layer}) applied where a vid
 * is handed to a source. That split is deliberate: a source says WHAT it supports and never re-derives the
 * order in which pre/post/broadcast hooks run, so an already-unordered set of hand-rolled sequences
 * ({@code AbstractSpace}, {@code mqttSpace}, {@code AbstractInstSet}) has one place to converge on.
 * <p>
 * The decline convention: a source that cannot answer for a vid returns {@code noobj} rather than throwing, so
 * the caller falls through to the next source. An uncovered address is an ordinary answer, not an error.
 */
public interface Addressable {

    // a lookup key, never stored: an instruction set's read asks for its q-procs twice, and a uri built per ask (a
    // type-checked obj) was most of that ask
    Obj QPROC_KEY = uri(QPROC);

    /**
     * The JURISDICTION: the abstract pattern of addresses this source answers for. A {@link Space}'s is a path
     * (`/usr/#`), an instruction set's is its tid prefix (`/m/math/cat/#`), a network's is the authorities it can
     * reach. Dispatch anywhere is "the most specific jurisdiction covering the vid" — one algorithm over uniform
     * sources.
     */
    fURI pattern();

    /**
     * THE Q-PROCS this source declares: the processors whose interception applies to reads and writes through
     * it. A source backed by a {@link Rec} carries them in its own {@code ?qproc} entry — reflected into mtron
     * and travelling with the rec — while a source with no rec behind it declares nothing.
     * <p>
     * Declaring is all a source does with q-procs: {@link QProc.Layer} applies them at the dispatch. A q-proc
     * attached here therefore affects a read or write that is HANDED to this source, not one this source
     * performs on itself by calling its own {@code read}/{@code write} directly.
     */
    default Lst qs() {
        // a q that is no list -- one q-proc written without its brackets -- is read as the list it should have been, so a
        // slip in it cannot break every access that reads it
        final Obj q = this instanceof Rec rec ? rec.at(QPROC_KEY) : lst0();
        return q.isLst() ? q.asLst() : q instanceof QProc ? lst(List.of(q)) : lst0();
    }

    /**
     * THE ANALYZER THIS SOURCE'S {@code ?analq} HOLDS, or {@code null} when it declares none: where its accesses are
     * measured, read at {@code <holder>/analyzer} for a source that keeps no analyzer of its own (a space,
     * {@code ~::mem/space/<s>/analyzer}; an instruction set, {@code ~::instset/m/math/analyzer}; the memory,
     * {@code ~::mem/analyzer}). A thought of Marko's (2026-11-23) is to
     * make the analyzer a function of addressability; until a component's own analyzer and its analq's are one, this
     * is named apart from {@code Aggregator.analyzer()}.
     */
    default Analyzer analq() {
        for (final Obj q : this.qs().lstValue()) {
            if (q instanceof QProc proc && QCollection.ANALQ_PATTERN.equals(proc.pattern())
                    && proc.asRec().at(uri(OBJ)) instanceof Analyzer analyzer)
                return analyzer;
        }
        return null;
    }

    /**
     * Does this source declare a q-proc whose pattern MATCHES {@code qPattern}? The test is directional: the
     * declared pattern is the pattern, and the query is the candidate — so {@code +/#} asks whether the source
     * declares ANY q-proc at all, and a source that declares none answers false for every query.
     */
    default boolean hasQ(final fURI qPattern) {
        // an entry that is no q-proc is skipped, as QProc.Helper.qProcs skips it
        return this.qs().lstValue().stream().anyMatch(q -> q instanceof QProc proc && proc.pattern().test(qPattern));
    }

    /**
     * Declare a q-proc on this source: added to the {@code ?qproc} entry of the rec behind it.
     *
     * @param qProc the processor to declare
     * @return this source
     * @throws MTronException when the source has no rec to declare it in
     */
    default Addressable addQ(final QProc qProc) {
        if (!(this instanceof Rec rec))
            throw MTronException.of("source %s cannot carry qprocs: it has no rec to declare them in", this.pattern());
        final Obj key = uri(QPROC);
        if (rec.at(key).isNoObj())
            rec.at(key, lst(), MUTABLE);
        rec.at(key).asLst().lstValue().add(qProc);
        return this;
    }

    /**
     * INDEX a constructed obj into this source — the one verb for "a thing that exists enters the
     * jurisdiction": Memory indexes a space, Network indexes a protocol client OR a listener entry (the handle's
     * structure decides which index it enters), an instruction set indexes an inst family. Construction is decoupled from infrastructure indexing (an obj exists whether or not
     * an index observed it), so indexing is a BACKGROUND behavior upon successful construction and this
     * method must never be heavily leveraged for the obj's own validity. Default: this source does not index.
     */
    default Obj index(final Obj member) {
        return noobj();
    }

    /**
     * DROP a member from this source — the dual of {@link #index}: {@code address -> noobj}, the universal
     * close. What indexing granted, dropping retracts: Memory drops a space's claim, Network retracts
     * the member at the address it is named by: a peer key, a route, a bare origin, or a socket's key. Answers what was
     * dropped, or {@code noobj} when the address held nothing here. Default: this source drops nothing.
     */
    default Obj drop(final fURI address) {
        return noobj();
    }

    /**
     * read the obj at {@code vid}, or {@code noobj} when this source does not answer for it.
     */
    Obj read(final fURI vid);

    /**
     * write {@code obj} at {@code vid}, or answer {@code noobj} when this source does not accept it.
     */
    Obj write(final fURI vid, final Obj obj);

    default Obj read(final String vid) {
        return this.read(f(vid));
    }

    default Obj write(final String vid, final Obj obj) {
        return this.write(f(vid), obj);
    }
}
