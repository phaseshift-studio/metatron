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

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.TypeHelper;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.util.*;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.QProc.QPROC_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread.virtual;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_DATETIME_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.Type.LOG;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class QCollection {

    //
    public static final fURI REFQ_PATTERN = f("refq");
    public static final fURI REFQ_TID = QPROC_TID.extend(REFQ_PATTERN);
    public static final Type REFQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(REFQ_TID)
            .constructor(QCollection::refQ)
            .create();
    //
    public static final fURI LINEQ_PATTERN = f("lineq");
    public static final fURI LINEQ_TID = QPROC_TID.extend(LINEQ_PATTERN);
    public static final Type LINEQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(LINEQ_TID)
            .constructor(QCollection::lineQ)
            .create();
    //
    public static final fURI PARTQ_PATTERN = f("partq");
    public static final fURI PARTQ_TID = QPROC_TID.extend(PARTQ_PATTERN);
    public static final Type PARTQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(PARTQ_TID)
            .constructor(QCollection::partQ)
            .create();
    //
    public static final fURI MIMEQ_PATTERN = f("mimeq");
    public static final fURI MIMEQ_TID = QPROC_TID.extend(MIMEQ_PATTERN);
    public static final Type MIMEQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(MIMEQ_TID)
            .constructor(QCollection::mimeQ)
            .create();
    //
    public static final fURI MINTQ_PATTERN = f("mintq");
    public static final fURI MINTQ_TID = QPROC_TID.extend(MINTQ_PATTERN);
    public static final Type MINTQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(MINTQ_TID)
            .constructor(QCollection::mintQ)
            .create();
    //
    public static final fURI CONSTQ_PATTERN = f("constq");
    public static final fURI CONSTQ_TID = QPROC_TID.extend(CONSTQ_PATTERN);
    public static final Type CONSTQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(CONSTQ_TID)
            .constructor(QCollection::constQ)
            .create();
    //
    public static final fURI SHORTQ_PATTERN = f("shortq");
    public static final fURI SHORTQ_TID = QPROC_TID.extend(SHORTQ_PATTERN);
    public static final Type SHORTQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(SHORTQ_TID)
            .constructor(QCollection::shortQ)
            .create();
    //
    public static final fURI SAFEQ_PATTERN = f("safeq");
    public static final fURI SAFEQ_TID = QPROC_TID.extend(SAFEQ_PATTERN);
    public static final Type SAFEQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(SAFEQ_TID)
            .constructor(QCollection::safeQ)
            .create();
    //
    public static final String INCRQ = "incrq";
    public static final fURI INCRQ_PATTERN = f(INCRQ);
    public static final fURI INCRQ_TID = QPROC_TID.extend(INCRQ_PATTERN);
    public static final Type INCRQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(INCRQ_TID)
            .constructor(QCollection::incrQ)
            .create();
    //
    public static final String EMBEDQ = "embedq";
    public static final fURI EMBEDQ_PATTERN = f(EMBEDQ);
    public static final fURI EMBEDQ_TID = QPROC_TID.extend(EMBEDQ_PATTERN);
    public static final Type EMBEDQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(EMBEDQ_TID)
            // the rec an embedq is built from may reference the model a space embeds with,
            // embedq::[model=>!*<location>],
            // and the embedq keeps the reference as it is, read with atDirect: at() would resolve it now, and the
            // embedq
            // would hold the model of this moment. Reading embedq>>model resolves it, to the model at the location then
            // (Marko,
            // 2026-11-26: "the !* is just a reference. It references a model. It doesn't pull it into the embedq")
            .constructor(rec -> {
                final QProc embedq = embedQ();
                final Obj model = rec.isRec() ? rec.asRec().atDirect(uri(MODEL)) : noobj();
                if (!model.isNoObj()) embedq.at(uri(MODEL), model, MUTABLE);
                return embedq;
            })
            .create();
    //
    public static final String ANALQ = "analq";
    public static final fURI ANALQ_PATTERN = f(ANALQ);
    public static final fURI ANALQ_TID = QPROC_TID.extend(ANALQ_PATTERN);
    // what an analq measures, of its space and of an address alike: a read, a write, a delete (a write of noobj), a miss
    // (a read that found nothing) -- in the order a request is shown. A delete is a write and a miss a read, so each
    // also counts in the event it is a kind of
    private static final List<String> ANALQ_EVENTS = List.of("read", "write", "delete", "miss");
    // each event's probe, one segment: an analysis is event => meter wherever it is read
    private static final Map<String, fURI> ANALQ_PROBES = ANALQ_EVENTS.stream()
            .collect(Collectors.toUnmodifiableMap(event -> event, event -> f(event)));
    private static final Obj ANALQ_REQUEST = uri(REQUEST);
    private static final Obj ANALQ_CAP = uri(CAP);
    private static final Obj ANALQ_READING = uri(READING);
    // THE CAP, analq::[event=>meter::T, max=>int::T]: what this space lets an address ask for, and how many addresses
    public static final Type ANALQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(ANALQ_TID)
            .constructor(rec -> QCollection.analQ(rec.isRec() ? rec.asRec() : rec()))
            .create();
    //
    public static final String DOCQ = "docq";
    public static final String DECQ = "decq";
    public static final fURI DOCQ_PATTERN = f(DOCQ);
    public static final fURI DECQ_PATTERN = f(DECQ);
    public static final fURI DOCQ_TID = QPROC_TID.extend(DOCQ_PATTERN);
    public static final fURI DECQ_TID = QPROC_TID.extend(DECQ_PATTERN);
    // dual-mode interface doc key: a docs::T carrying 'build' (how to implement the interface)
    // alongside 'desc' (how to use it) is an interface doc.  docQ().preRead branches on the
    // implementation status of the docq'd inst — unimplemented → build docs, implemented → use docs.
    public static final fURI DOC_BUILD = f("build");
    public static final Type DOCQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(DOCQ_TID)
            .constructor(rec -> rec.isNoObj() || rec.asRec().isEmpty() ? QCollection.docQ() : QCollection.docQ(rec))
            .create();
    public static final Type DECQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(DECQ_TID)
            .constructor(rec -> rec.isNoObj() || rec.asRec().isEmpty() ? QCollection.decQ() : QCollection.decQ(rec))
            .create();
    // Construction precedes the type check and the write. Keep every part of the signature except the
    // query being constructed. An unqualified operation can have a shared description across overloads.
    private static Map<Obj, Obj> addressedFields(final Obj input, final String query) {
        final Map<Obj, Obj> fields = input.recValue();
        final fURI address = input.vid();
        if (address == null || !address.hasQ(query) || fields.containsKey(uri(OBJ))) return fields;
        final fURI target = address.removeQ(query);
        final Obj value = Machine.read(target);
        if (value.isFail()) throw value.asFail().asException();
        final List<Obj> matches = value.stream().limit(2).toList();
        if (matches.size() != 1) {
            if (query.equals(DOCQ) && !target.hasRng() && !target.hasDom()) return fields;
            throw MTronException.of("expected one object for %s, found %s", address, matches.isEmpty() ? "none" : "multiple matches");
        }
        final Map<Obj, Obj> completed = new LinkedHashMap<>(fields);
        completed.put(uri(OBJ), matches.getFirst());
        return completed;
    }

    public static final fURI DOCS_TID = DOCQ_TID.extend("docs");
    public static final Type DOCS_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(DOCS_TID)
            .isaPredicate(rec(
                    uri(OBJ).maybe().asUri(), T(ALL.maybeSome()),
                    uri(DOM).maybe(), STR_TYPE,
                    uri(RNG).maybe(), STR_TYPE,
                    uri(ARGS).maybe(), T(ALL), // fix: noobj=>noobj slipping trhough the cracks somewhere
                    // rec(URI_TYPE,STR_TYPE).maybe(),
                    uri(DESC), STR_TYPE,
                    uri(DOC_BUILD).maybe(), STR_TYPE,
                    uri(EXAMPLE).maybe(), LST_TYPE))
            .constructor(input -> new Docs(addressedFields(input, DOCQ), DOCS_TID, null))
            .inst(AS_INST_TID.dom(DOCS_TID).rng(STR_TID), lst(STR_TYPE), (lhs, inst) -> str(lhs.toString()))
            .create();

    //
    public static final String TYPEQ = "typeq";
    public static final fURI TYPEQ_PATTERN = f(TYPEQ);
    public static final fURI TYPEQ_TID = QPROC_TID.extend(TYPEQ_PATTERN);
    public static final Type TYPEQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(TYPEQ_TID)
            .constructor(_ -> QCollection.typeQ())
            .create();
    //
    public static final fURI SUBQ_PATTERN = f("subq");
    public static final fURI SUBQ_TID = QPROC_TID.extend(SUBQ_PATTERN);
    public static final fURI SUBQ_SUB_TID = SUBQ_TID.extend("sub");
    public static final fURI SUBQ_PUB_TID = SUBQ_TID.extend("pub");
    public static Type SUBQ_TYPE;
    //
    public static final fURI LOCKQ_PATTERN = f("lockq");
    public static final fURI LOCKQ_TID = QPROC_TID.extend(LOCKQ_PATTERN);
    public static final fURI LOCKQ_LOCK_TID = LOCKQ_TID.extend("lock");
    public static final Type LOCKQ_TYPE = TypeBuilder.build()
            .tid(QPROC_TID)
            .vid(LOCKQ_TID)
            .constructor(QCollection::lockQ)
            .create();
    public static final Type LOCK_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(LOCKQ_LOCK_TID, "an advisory lock over a region of space")
            .isaPredicate(
                    rec(
                            uri(USR), URI_TYPE,
                            // by reference: DATETIME_TYPE is null until the math set mounts, after this class initializes
                            uri(EXPIRE).maybe(), T(MATH_DATETIME_TID)),
                    mutableMap(
                            uri(USR), "the owner of the lock",
                            uri(EXPIRE).maybe(), "when the lock expires (a datetime::T) — no value means never"))
            .example("cs:src/#?lockq -> lock::[usr=>/usr/agent1,expire=>datetime://...]")
            .example("cs:src/.../Foo.java -> ...  [-- throws while a matching lock is held --]")
            .example("cs:src/#?lockq -> noobj    [-- releases the lock --]")
            .create();
    public static final Type SUB_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(SUBQ_SUB_TID, "subscribe to mutations over regions of space")
            .isaPredicate(
                    rec(uri(TARGET).maybe().asUri(), URI_TYPE, uri(CODE), T(ALL.dom(LST_TID))),
                    mutableMap(
                            uri(TARGET).maybe(),
                            "the pattern that will trigger the code callback (automatically added when new sub created)",
                            uri(CODE), "the code to execute when target state changes"))
            .example("abc?subq -> sub::[code=>print(>>1+1)] [-- mutations to abc generate pub::T objs pass through sub::T code --]")
            .example("abc -> 5                                [-- prints 6 to stdout                                             --]")
            .example("see pub::T")
            .create();
    public static final Type PUB_TYPE = TypeBuilder.build()
            .tid(LST_TID)
            .vid(SUBQ_PUB_TID, "publications are generated when there is a source<=>target match with subscriptions")
            .isaPredicate(
                    lst(URI_TYPE, T(ALL_STAR)),
                    mutableMap(
                            jnt(0), "the uri that triggered this publication",
                            jnt(1), "the obj that triggered this publication"))
            .example("abc?subq -> sub::[code=>>>1+1.println(_).to(abc)] [-- mutations to abc generate pub::T objs passed through sub::T code --]")
            .example("abc      -> 5                                       [-- triggers creation of pub::[abc,5]                      --]")
            .example("see sub::T")
            .create();

    private QCollection() {
        // do nothing
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    private static int[] lineRange(final fURI lineq, final int maxLines) {
        final String lines = lineq.q(LINEQ_PATTERN.toString()).trim();
        if (lines.endsWith("+")) {
            // insert mode: push everything below down, never overwrite.
            // lineq=+ → insert at the end; lineq=N+ → insert before line N; lineq=0+ → at the top.
            final String num = lines.substring(0, lines.length() - 1).trim();
            if (num.isEmpty()) return new int[]{maxLines, maxLines - 1}; // insert at end
            final int insert = Integer.parseInt(num);
            return new int[]{Math.min(insert, maxLines), Math.min(insert, maxLines) - 1};
        }
        final String[] lineRange = lines.split("-");
        if (lineRange.length == 0 || lineRange.length > 2) throw MTronException.of("not a legal line range: %s", lines);
        int start = Integer.parseInt(lineRange[0].trim());
        int stop = lineRange.length == 2 ? Integer.parseInt(lineRange[1].trim()) : start;
        if (start >= maxLines) return new int[]{maxLines, maxLines - 1}; // appending: the position after the last line
        if (stop >= maxLines) stop = maxLines - 1;
        return new int[]{start, stop};
    }

    public static QProc refQ() {
        return QProc.Helper.build(REFQ_TID, REFQ_PATTERN)
                .postRead((u, o) -> objs(Stream.of(u.q(REFQ_PATTERN).split(","))
                                                 .map(fURI.Singleton::f)
                                                 .map(Machine::read))
                        .append(o))
                .create();
    }

    public static QProc lineQ() {
        return QProc.Helper.build(LINEQ_TID, LINEQ_PATTERN)
                .preWrite((furi, obj) -> {
                    final String objString = Str.Helper.cleanString(Machine.read(furi.removeQ(LINEQ_PATTERN)));
                    // split with -1 so trailing empties (and thus blank-line structure) are preserved
                    final String[] split = objString.split("\n", -1);
                    final int[] lineRange = lineRange(furi, split.length);
                    // noobj deletes the lines, as an empty replacement does (Marko, 2026-12-24: writing noobj deletes and
                    // answers noobj), and the rest of the value stays
                    final String cleaned = obj.isNoObj() ? "" : Str.Helper.cleanString(obj);
                    // an empty replacement is a deletion (zero lines); otherwise split the replacement
                    final String[] replacement = cleaned.isEmpty() ? new String[0] : cleaned.split("\n", -1);
                    final List<String> result = new ArrayList<>(split.length + replacement.length);
                    for (int i = 0; i < lineRange[0]; i++) result.add(split[i]);
                    result.addAll(Arrays.asList(replacement));
                    for (int i = lineRange[1] + 1; i < split.length; i++) result.add(split[i]);
                    Machine.write(furi.removeQ(LINEQ_PATTERN), str(String.join("\n", result)));
                    return obj;
                })
                .postRead((furi, obj) -> {
                    final String objString = Str.Helper.cleanString(obj);
                    final String[] split = objString.split("\n");
                    int[] lineRange = lineRange(furi, split.length);
                    final String[] result = new String[(lineRange[1] - lineRange[0]) + 1];
                    int counter = 0;
                    for (int i = lineRange[0]; i <= lineRange[1]; i++) {
                        result[counter++] = split[i];
                    }
                    return str(String.join("\n", result));
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    /** Partition an mtron bag at member boundaries or a newline-delimited JSON stream after each LF. */
    public static QProc partQ() {
        return QProc.Helper.build(PARTQ_TID, PARTQ_PATTERN).preRead((QProc.SourceRead) PartQ::read).create();
    }

    public static QProc mimeQ() {
        return QProc.Helper.build(MIMEQ_TID, MIMEQ_PATTERN)
                .postRead((furi, obj) -> {
                    // On a partition address mimeq describes the source. The part is already decoded.
                    if (furi.hasQ(PARTQ_PATTERN)) return obj;
                    final String mime = furi.q(MIMEQ_PATTERN.toString());
                    final MIME.MIMEType mimeType = MIME.MIMEType.of(mime);
                    if (null == mimeType) throw MTronException.of("unknown mime type: %s", mime);
                    if (!mime.equals(mimeType.value))
                        throw MTronException.of("mime-type mismatch: %s %s", mime, mimeType.value);
                    // A REPRESENTATION IS OF THE VALUE, never of a read's anchor (Space.Helper.anchorPlain): retagged,
                    // an anchored answer wrote itself back to its address, and rendered, it carried the address as text
                    obj = Space.Helper.detach(obj);
                    if (MIME.MIMEType.APPLICATION_OCTET_STREAM == mimeType && obj.isBytes()) return obj;
                    // An explicit text read can contain several JSON documents despite a .json suffix.
                    if (MIME.MIMEType.TEXT_PLAIN == mimeType && STR_TID.equals(obj.tid())) return obj;
                    // Determine the content-specific MIME type from the obj's TID,
                    // falling back to URI/file extension if the TID is bare STR_TID.
                    // This is independent of the ?mimeq= value — ?mimeq= controls what
                    // we DO with the result (tag vs structural parse), not what the content IS.
                    MIME.MIMEType probed = MIME.MIMEType.fromType(obj, null);
                    if (null == probed) probed = MIME.MIMEType.fromExtension(furi.name(), null);
                    // Step 1: tag with probed MIME's TID (triggers predicate validation)
                    if (null != probed) {
                        final fURI tid = probed.toTid();
                        if (null != tid) {
                            obj = obj.tid(tid);
                            // Step 2: application/x-mtron → structural parse via content serializer
                            if (MIME.MIMEType.APPLICATION_MTRON == mimeType && obj.isStr())
                                return probed.serializer()
                                        .inputBytes(
                                                ByteBuffer.wrap(obj.strValue().getBytes(StandardCharsets.UTF_8)));
                            return obj;
                        }
                    }
                    // No content-type match — fall back to mimeq serialization
                    // (e.g. str "hello" with ?mimeq=application/json → "\"hello\"")
                    // A BINARY media type answers its bytes, not a str: the zip archive (and any byte encoding) is
                    // not text, and stringifying its bytes would corrupt every non-ASCII byte in transit.
                    if (mimeType.hasSerializer())
                        return mimeType.isText()
                                ? str(mimeType.serializer().write(obj).toString())
                                : bytes(mimeType.serializer().outputBytes(obj).array());
                    return obj;
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    public static QProc mintQ() {
        return QProc.Helper.build(MINTQ_TID, MINTQ_PATTERN)
                .preWrite((furi, obj) -> {
                    final fURI mint = CommonUtil.mintShortUUID(furi.basePath(), true);
                    final Obj mintedObj = obj.vid(mint);
                    LOG.info("vid %s minted for %s", mint, mintedObj);
                    Machine.write(mintedObj);
                    return mintedObj;
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    public static QProc constQ() {
        final Set<fURI> CONSTQ_FURIS = new HashSet<>();
        return QProc.Helper.build(CONSTQ_TID, CONSTQ_PATTERN)
                .preRead(furi -> bool(CONSTQ_FURIS.contains(furi.noQ())))
                .preWrite((furi, obj) -> {
                    if (obj.isNoObj()) {
                        CONSTQ_FURIS.remove(furi.noQ());
                    } else {
                        CONSTQ_FURIS.add(furi.noQ());
                        return obj;
                    }
                    return noobj();
                })
                .qlessWrite((furi, obj) -> {
                    if (!furi.hasQ(CONSTQ) && CONSTQ_FURIS.contains(furi.noQ()))
                        return fail(MTronException.of("%s is a constant", furi.noQ()));
                    return noobj();
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * WHAT HOLDS AT AN ADDRESS, AS A SOURCE'S TYPEQ STORES IT: the nearest declaration at or above the address read down
     * to it (TypeHelper.held), one term a level, a union unexpanded, as typeq judges by it; noobj where the source
     * declares no typeq or nothing holds. A read of the address's {@code ?typeq} returns the same expanded; a reader that
     * decides by a declaration (SchemaSpace.Helper) reads it here.
     *
     * @param source  the space whose typeq is read
     * @param address the address, its query aside
     * @return the terms that hold there, noobj when none does
     */
    public static Obj held(final Addressable source, final fURI address) {
        for (final Obj q : source.qs().lstValue())
            if (q instanceof QProc proc && TYPEQ_PATTERN.equals(proc.pattern())
                    && proc.asRec().at(uri(OBJ)) instanceof memSpace declarations)
                return TypeHelper.held(TypeHelper.nearest(address.qLess(), declarations.directReader()), address.qLess());
        return noobj();
    }

    /**
     * TYPEQ: WHAT AN ADDRESS MAY HOLD, AND WHAT THE LEVELS BELOW IT MAY HOLD. {@code x?typeq -> T} declares it, and a
     * write the declaration does not admit, a delete included, is a fail that leaves the space as it was. The theory
     * below was worked out with Marko on 2026-12-04 and 2026-12-05; his rulings are quoted where they apply.
     * <p>
     * A DECLARATION IS EXPLICIT. typeq infers nothing from the data: a write never declares, so an address no declaration
     * covers may hold anything. (A first write that declared its own kind, 2026-11-30 to 12-05, was retired: an inferred
     * declaration shadowed every span declared above it later, outlived the data it was read from, and broke the space
     * contract, whose addresses change kind.) A database space's own account of its collections is no such declaration:
     * it describes, below, and neither judges nor shadows.
     * <p>
     * SPACE TYPING IS NOT POLY TYPING. A poly (lst, rec, rel) is a container with its own axis, positions or keys, and its
     * type speaks for each of them apart: {@code lst[int,str]::T} says index 0 is an int and index 1 a str. Space has no
     * such axis. Every address one depth below a declaration stands on equal footing with every other, so a declaration
     * can only say something of a whole depth at once, a LEVEL: "With polys (lst/rec/rel), you create containers with
     * their own internal structure that space can't express when all addresses are on equal footing." The two meet where
     * a lst, rec or rel type is declared at an address: the type holds the poly's parts, and a span describes the uniform
     * levels of space around it.
     * <p>
     * A SPAN IS A RUN OF LEVELS, AND IT STARTS AT {1}. A type is {@code {span}T{point}} (a value reads the other way,
     * {@code {point}v{span}}). In space the span runs down uri segments, the ring's product, one level per step. "{0}int::T
     * is the identity. {1}int::T is the current step. {2}int::T is the current step's children": {@code {0}} is the run of
     * no steps, P⁰, which reaches no level and constrains nothing, so a {@code {0}} declaration only shadows, freeing its
     * subtree from a span above; {@code {1}} is the address itself; {@code {2}} its children; {@code {3}} theirs. A run
     * holds where it ends. An exact span holds at the end of its one run and a ranged span at the end of every run it
     * ranges over, as {@code 0.{10}plus(1)} answers 10 alone and {@code 0.{0,10}plus(1)} answers 0 through 10. So
     * {@code {1,3}int::T} at x sweeps x, x/+ and x/+/+, while {@code {3}int::T} holds at x/+/+ alone ("x can be anything,
     * but x/+/+ better be a int::T"). Below its address a declaration reads one level shorter per level down,
     * {@code {lo,hi}} at depth d being {@code {max(lo-d,1),hi-d}}: {@code {1,3}int{?}::T} at x reads {@code {1,2}int{?}::T}
     * at x/a and {@code int{?}::T} at x/a/b (TypeHelper.below).
     * <p>
     * THE POINT IS WHAT A LEVEL HOLDS IN TOTAL, AND THE SPAN DOES NOT RAISE IT. The point, the right coefficient, is the
     * level's breadth, counted across every address on the level: "{1,3}int{2}::T ... says at each level for 3 steps, that
     * level has 2 integers. {3}int{2}::T ... says nothing about 1 2 depth, but that level 3 has 2 integers." That is the
     * point ON the run, c·aⁿ, which is what {@code {n}a{c}} means in mtron (span-and-point-coefficient-algebra.md,
     * Corollary 3). The run OF the pointed term does raise it, (ca)ⁿ = cⁿaⁿ (Theorem 7 there, the third equality of
     * Theorem 6 of stream ring theory): int{2} run down three levels would hold 2, 4 and 8. mtron writes that term as a
     * span on the branch its point stands for, never as {@code {3}int{2}::T}. The two agree only where cⁿ = c, so with a
     * point of one, {@code {1,3}int::T}, each level holds one int either way. Two ints on a {@code {2}int{2}::T} level go
     * in one write, {@code x/a -> {2}5}; a lone 5 leaves the level holding one.
     * <p>
     * A LEVEL IS CLOSED. Every value on a level a span reaches is the declared type, whatever the point:
     * {@code {2}int{2}::T} puts two ints on x's children and nothing beside them, however they are written: a poly
     * written at x puts its parts on x's levels, so {@code x -> [a=>'s']} is refused as {@code x/a -> 's'} is, and a
     * branch lays its entries out ({@code x/ -> [a=>'s']}). A lst can say "two ints, then anything"
     * with coefficients alone, {@code lst[int{2}]}, because its positions separate the run from its tail. There a finite
     * run leaves the tail open, an infinite one ({@code int{*}}, {@code int{+}}) claims it ("open world is closed world when
     * infinite bounds come into play"), and a trailing zero term, {@code lst[int{1},{0}#{*}]}, closes it outright: zero of
     * anything at every position after ("{0} span is how you also make it closed world"). A level has no positions, so
     * nothing separates the n of T from the rest. Saying "n of T and anything else" takes a union ("you can't express
     * that without a union type"), and even {@code int{2} + #{*}} reads as at least two ints, an extra int counting as #.
     * <p>
     * + IS BREADTH, # IS DEPTH, AND A PATTERN IS A SPAN AT ITS LITERAL HEAD. The store is a memspace, which keeps no + or #
     * key (a pattern write is received at the entries it matches), so a pattern declaration is stored as its span at the
     * address its wildcards hang below. A + is one more level, and what it matches is the level's breadth, counted by the
     * point: the type of a/b/+ over {@code a/b/x -> 1} and {@code a/b/y -> 2} is {@code int{2}::T}. So
     * {@code x/a/+?typeq -> int{+}::T} stores {@code {2}int{+}::T} at x/a ("x/a stores {2}int{+}::T"), and k + steps store
     * {@code {k+1}}. A # is every depth, so it opens the span, and it includes the head ("# includes the parent as it
     * represents the address a/b, a/b/a, a/b/b"): {@code x/a/#?typeq -> int::T} stores {@code {*}int::T}, whose {0} run is
     * the identity, and {@code x/a/+/#} stores {@code {2,}}. Below each address a pattern names, its run of no steps is
     * that identity, no level of the head, so {@code x/+?typeq -> {*}int::T} stores {@code {2,}int::T} and x stays free,
     * and a {@code {0}} span at a pattern, which would free each address it names alone, is refused. So is a step after a
     * wildcard ({@code x/+/c}), which has no span at one address, a pattern that opens with a wildcard, as the root is no
     * address to declare at, and an address with a machine part (Marko, 2026-12-05: "I would not allow machine typing quite
     * yet ... say 'only data paths can be typed'"). An
     * address holds one term per run of levels; a declaration replaces the levels it names and
     * keeps the rest ("write (and/or update) x/a"); a withdrawal at an address clears every level, at a pattern its own.
     * <p>
     * THE NEAREST DECLARATION OWNS ITS SUBTREE. What holds at an address is the nearest declaration at or above it, read
     * below it, and it shadows every declaration above, whether or not it reaches the address: "with shadowing x/a/b is
     * free. we are using spans to compress data". A span is the declarations its runs would lay, compressed, and one
     * stored nearer replaces that part of the tree (a description replaces none, below). The traversal is the memspace's
     * tree: one lookup per level from the address up (TypeHelper.nearest), never a scan of every declaration. A
     * declaration that restates what its address inherits stores nothing, as a copy would shadow the declaration it
     * restates for good (AGENTS.md, API design 6). A read at a pattern is read at its head, as a pattern declares there
     * ({@code x/+?typeq -> T}, then {@code *x/+?typeq} is T); a BRANCH read answers the declarations below its head,
     * each keyed by its path below it, as a branch read of the data keys its arrows (Marko, 2026-12-06:
     * {@code *</usr/dr/?typeq>}, every table's type, by table).
     * <p>
     * WHAT COMES BACK IS WHAT WAS PUT IN: "how the backend stores the data (whether through nested recs, lsts, or mono per
     * address) is up to the backend. However, what comes back must be what the user put in." A lst, rec or rel type
     * declared at x holds its parts, and so does one at a level its span sweeps ({@code x/+?typeq -> lst[int,str]::T} makes
     * each x/a a lst): under {@code lst[int,str]::T}, x/0 reads int::T and x/1 str::T on ?typeq, and a write at x/0 is
     * judged by the lst x holds after it, so "they need not write a lst[int,str]::T to edit index 0", or, where x holds
     * no lst, by that slot ("check against the typeq's registered type"). A lst of only ints is {@code lst[int{*}]::T},
     * its run claiming every index; in {@code lst[{*}int]::T} the {*} is index 0's point coefficient.
     * <p>
     * A UNION IS READ AS ITS MEMBERS (Marko, 2026-12-24): a declared union of types, {@code #::T[union(a::T,b::T)]}, is
     * one term, so a write is judged by it, a value admitted when it is any member, and a read returns it expanded, each
     * member with the union's span and point (TypeHelper.expanded). A part below it is the union of its members' parts.
     * A reader that decides by a declaration reads it unexpanded ({@link #held(Addressable, fURI)}).
     * <p>
     * A DECLARATION READS NO DATA (Marko, 2026-12-26: "Type errors will be found (if they exist) through normal
     * operations"): it is stored without reading what its levels hold, and the writes after it are type checked by it.
     * Open: an address that stores nothing reads as its subtree (Space.Helper.valueAt), so a write to a level whose
     * addresses only lead to data further down is type checked by that view, until Space.Helper can tell a stored value
     * from a view.
     * <p>
     * A TYPE NAMED BY ITS OWN DECLARATION'S ADDRESS DESCRIBES, AND TYPE CHECKS NOTHING. A database space that infers
     * (a table space: a graph, a document and a vector store infer nothing, Marko, 2026-12-26) declares what each
     * collection holds, inferred from its records and widened as they come, at the collection's ?typeq, the type named by
     * the collection's address, no query in it (Marko, 2026-12-25: "No more ?typeq in the type uri"; 2026-12-06: "the
     * address will now be /usr/dr/message?typeq"; SchemaSpace.Helper). It is read as any declaration is, but it is no
     * constraint, so it type checks no write, and a collection holding values beside its records (a document store's
     * wrapped values) keeps them. Nor does it own its subtree: a declaration above it type checks the writes to the
     * collection's records as if it were not there, whichever came first. A type declared there under any other name
     * constrains. The name is the type's own and goes where it goes: the inferred type read back
     * ({@code *db:x/1?typeq}) and declared again at {@code db:x?typeq} still describes, and at any other address it
     * constrains, so a collection's inferred type is frozen at its own ?typeq under a name of its own.
     *
     * @return the typeq q-proc, its declarations held in its own memspace (the q-proc's obj)
     */
    public static QProc typeQ() {
        // THE DECLARATIONS, a memspace keyed by the address each declares (Marko, 2026-12-04), so what holds at an
        // address
        // is found by traversing its tree up to the nearest declaration (TypeHelper.nearest), not by testing every
        // declaration against every write. An address holds one term per run of levels it declares, a stream of them. A
        // declaration is held as written, so the store is read and written raw, its directReader and directWriter: a
        // declared value is never laid out below its address, and an address that only leads to declarations below it
        // declares nothing
        final memSpace declarations = memSpace.unregistered(ALL, null);
        final java.util.function.Function<fURI, Iterator<Space.IdObj>> stored = declarations.directReader();
        final java.util.function.BiFunction<fURI, Obj, Obj> store = declarations.directWriter();
        // WHAT JUDGES: the declarations without the types named by their own declaration's address, which describe and
        // judge nothing, so they own no subtree either: a declaration above one judges what it reaches as if it were not
        // there
        final java.util.function.Function<fURI, Iterator<Space.IdObj>> judging =
                at -> IteratorUtil.stream(stored.apply(at))
                        .map(entry -> Space.IdObj.of(
                                entry.furi(),
                                objs(entry.obj().stream()
                                             .filter(term -> !entry.furi().equals(Type.Helper.unit(term).vid()))
                                             .toList())))
                        .filter(entry -> !entry.obj().isNoObj())
                        .iterator();
        return QProc.Helper.build(TYPEQ_TID, TYPEQ_PATTERN)
                .obj(f(OBJ), declarations)
                // write: ?typeq declares what an address may hold, and its span the levels below it that hold it too:
                // {1,3}int::T at x sweeps x, x/+ and x/+/+, {3}int::T holds at x/+/+ alone (TypeHelper.below). Each
                // level is closed and holds the point in total (typeqJudge). A PATTERN DECLARES AT ITS LITERAL HEAD
                // (Marko, 2026-12-05): the store keeps no + or # key, so the declaration is its span at the address the
                // wildcards hang below, its levels k deeper for k + steps (x/a/+ -> int{+}::T is {2}int{+}::T at x/a)
                // and opened by a trailing # (any depth, the head included: x/a/# -> int::T is {*}int::T, {0} being the
                // identity). A declaration replaces the levels it names and keeps the others its head holds. ?typeq ->
                // noobj withdraws: at an address every level it holds, at a pattern the levels the pattern names. A
                // DECLARATION READS NO DATA (Marko, 2026-12-26): it is stored without reading what its levels hold
                .preWrite((vid, obj) -> {
                    // ONE DECLARATION AT A TIME: a declaration reads what its head holds and stores it back with its
                    // own
                    // levels, so two at one head (x/+ and x/+/+ both store at x) would each keep only their own
                    synchronized (declarations) {
                        final fURI declared = vid.qLess();
                        // ONLY DATA PATHS ARE TYPED (Marko, 2026-12-05: "I would not allow machine typing quite yet")
                        if (declared.hasMachine())
                            return fail(MTronException.of(
                                    TYPEQ_TID, "%s names a machine: only data paths can be typed", declared));
                        final List<String> steps = declared.segments();
                        final int literal = (int) steps.stream()
                                .takeWhile(step -> !"+".equals(step) && !"#".equals(step))
                                .count();
                        final List<String> wild = steps.subList(literal, steps.size());
                        final boolean open = !wild.isEmpty() && "#".equals(wild.getLast());
                        final long deeper = wild.stream().filter("+"::equals).count();
                        if (wild.size() != deeper + (open ? 1 : 0))
                            return fail(MTronException.of(
                                    TYPEQ_TID,
                                    "%s has a step after a wildcard: a declaration spans the levels below one address",
                                    declared));
                        // the root is no address of the store's tree (TypeHelper.nearest traversals up to the first step),
                        // so a
                        // declaration there, or at a pattern that opens with a wildcard, would hold nowhere
                        if (0 == literal)
                            return fail(MTronException.of(
                                    TYPEQ_TID,
                                    "%s has no step before its wildcards: a declaration spans the levels below one address",
                                    declared));
                        // below each address a pattern names, a run of no steps is the identity, a level of none of
                        // them: {0}
                        // at a pattern would shadow every one alone, which no span at their head says
                        final cInt runs = obj.isNoObj() ? cInt.ONE() : obj.tid().s();
                        if (!wild.isEmpty() && null != runs.max() && 0L == runs.max())
                            return fail(MTronException.of(
                                    TYPEQ_TID,
                                    "%s declares the identity {0}, which holds at no level: declare it at the address it frees",
                                    declared));
                        final fURI target = wild.isEmpty() ? declared : declared.head(literal);
                        final long least = null == runs.min() ? 1L : runs.min();
                        final long first = (wild.isEmpty() ? least : Math.max(1L, least)) + deeper;
                        final cInt levels = open && 1L == first
                                ? cInt.MAYBESOME()
                                : cInt.of(first, open || null == runs.max() ? null : runs.max() + deeper);
                        final Iterator<Space.IdObj> held = stored.apply(target);
                        final Obj own = held.hasNext() ? held.next().obj() : noobj();
                        if (obj.isNoObj()) {
                            store.apply(target, wild.isEmpty() ? noobj() : TypeHelper.without(own, levels));
                            // a declaration types the reads a compile keeps: the memory holding the space changed
                            Machine.current().memory().changed(target);
                            // a withdrawal answers what is admitted without the declaration. (Its first reason, that a
                            // noobj answer was no answer and the layer went on to delete the data the declaration held,
                            // is gone since 2026-12-24: BaseQ keeps a pre_write's noobj)
                            final Obj admitted = TypeHelper.expanded(TypeHelper.held(TypeHelper.nearest(declared, stored), declared));
                            return admitted.isNoObj() ? T(ALL.maybeSome()) : admitted;
                        }
                        final Obj term = wild.isEmpty() ? obj : TypeHelper.span(obj, levels);
                        // the span unfolds as a uri's span does, within the typer's bound, so a span with a last
                        // level past it is refused, no data read. A type named by its own declaration's address
                        // describes, and is not bounded
                        if (null != levels.max() && !target.equals(Type.Helper.unit(term).vid()))
                            try {
                                Typer.Helper.unfolds(Typer.UNFOLD_URI, levels.max());
                            } catch (final MTronException e) {
                                return fail(e);
                            }
                        // A WRITE DECLARES DIFFERENCES (AGENTS.md, API design 6): a declaration that restates what the
                        // address
                        // inherits from above stores nothing, as a copy would shadow the declaration it restates for
                        // good, so
                        // long as the address keeps no other level, which would shadow it as well
                        final Obj rest = TypeHelper.without(own, levels);
                        final boolean restates = rest.isNoObj()
                                && TypeHelper.held(TypeHelper.nearest(target.retract(1), stored), target).stream()
                                .anyMatch(term::equals);
                        store.apply(
                                target,
                                restates
                                        ? noobj()
                                        : objs(Stream.concat(rest.stream(), Stream.of(term))
                                                       .toList()));
                        Machine.current().memory().changed(target);
                        return obj;
                    }
                })
                // read: what the address may hold, as the nearest declaration says there, its levels and, below a
                // declared lst, rec or rel type, the slot the type declares at the address, else anything. A BRANCH READS THE
                // DECLARATIONS BELOW ITS HEAD (Marko, 2026-12-06: */usr/dr/?typeq, every table's type), each as stored
                // and keyed by its path below the head, as a branch read of the data keys its arrows (Space.Helper
                // .resolveRead: x/ reads x/+/); with none below, anything (a noobj answer would read the data instead)
                .preRead(vid -> {
                    final fURI at = vid.qLess();
                    if (at.isBranch()) {
                        final fURI asked = at.asNode();
                        final fURI node = asked.hasPattern()
                                ? asked
                                : (0 == asked.segmentLength() ? Space.Helper.root(at) : asked).extend("+");
                        final fURI head = Space.Helper.head(node);
                        final Obj below = objs(IteratorUtil.stream(stored.apply(node))
                                                       .filter(entry -> !entry.obj().isNoObj())
                                                       .map(entry -> rel(uri(Space.Helper.rest(head, entry.furi())),
                                                                         TypeHelper.expanded(entry.obj()))));
                        return below.isNoObj() ? T(ALL.maybeSome()) : below;
                    }
                    // A UNION IS READ AS ITS MEMBERS (TypeHelper.expanded): what holds at the address, read one term a
                    // level as the write check reads it, is returned expanded
                    final Obj declared = TypeHelper.expanded(TypeHelper.held(TypeHelper.nearest(at, stored), at));
                    return declared.isNoObj() ? T(ALL.maybeSome()) : declared;
                })
                // qless write: every write to the space is type checked on each level it is received at, the level of
                // an address being its depth below its nearest declaration and the term that reaches it there. A
                // PATTERN WRITE IS RECEIVED AT THE ADDRESSES IT MATCHES, all at once, so a level is type checked with
                // every change on it, and a BRANCH on the entries it lays out (Space.Helper.resolveWrite: x/ -> [a=>1]
                // writes x/a, the rest of x kept).
                // A LEVEL IS CLOSED WHATEVER WRITES IT: a poly written at an address puts its parts on the levels below
                // (x -> [a=>'s'] puts 's' at x/a, as x/a -> 's' does), so its parts are type checked where a
                // declaration reaches them. A WRITE BELOW A DECLARED POLY EDITS IT (Marko, 2026-12-05: "they need not
                // write a lst[int,str]::T to edit index 0"): where a lst, rec or rel is declared at the nearest
                // declaration's address or at a level its span sweeps, the poly the head holds with the writes set in
                // it (Poly.IMMUTABLE, a clone) is type checked by that type, so x/0 holds what
                // lst[int,str]::T says index 0 holds
                .qlessWrite((vid, obj) -> {
                    final fURI at = vid.qLess();
                    // nothing judging at, above or below what the write reaches: nothing to judge, and a pattern's
                    // matches
                    // go unread (a database space describes every collection, and a bulk write is no reason to read it)
                    final fURI scope = at.hasPattern() ? Space.Helper.head(at) : at.asNode();
                    if (TypeHelper.nearest(scope, judging).obj().isNoObj()
                            && !judging.apply(scope.extend(ALL)).hasNext()) return noobj();
                    final Map<fURI, Obj> changes = new LinkedHashMap<>();
                    // a pattern's matches are judged here together; a store that then writes them one by one
                    // (memSpace's
                    // targets) has each of those writes judged again, alone
                    if (at.hasPattern())
                        // a branch read keys each match below the pattern's head (Space.Helper.head)
                        Machine.read(at.asBranch()).stream()
                                .filter(Obj::isRel)
                                .forEach(entry -> changes.put(
                                        scope.extend(entry.asRel().first().uriValue()), obj));
                    else if (at.isBranch()) changes.putAll(TypeHelper.parts(at.asNode(), obj));
                    else changes.put(at, obj);
                    final Map<fURI, Space.IdObj> nearest = new LinkedHashMap<>();
                    changes.keySet().forEach(address -> nearest.put(address, TypeHelper.nearest(address, judging)));
                    // the parts a value puts below its address, where a run reaches below the address or a declaration
                    // is
                    // stored below it: elsewhere nothing judges them
                    if (!at.isBranch() || at.hasPattern())
                        List.copyOf(changes.entrySet()).forEach(change -> {
                            final Space.IdObj near = nearest.get(change.getKey());
                            if (!TypeHelper.below(
                                            near.obj(),
                                            change.getKey().segmentLength()
                                                    - near.furi().segmentLength()
                                                    + 1)
                                    .isNoObj()
                                    || IteratorUtil.stream(judging.apply(
                                            change.getKey().extend(ALL)))
                                    .anyMatch(entry -> !entry.furi().equals(change.getKey())))
                                changes.putAll(TypeHelper.parts(change.getKey(), change.getValue()));
                        });
                    // the changes by the declaration that holds each, the nearest at or above it that judges
                    final Map<fURI, Obj> declarers = new LinkedHashMap<>();
                    final Map<fURI, Map<fURI, Obj>> governed = new LinkedHashMap<>();
                    changes.forEach((address, value) -> {
                        final Space.IdObj near =
                                nearest.computeIfAbsent(address, part -> TypeHelper.nearest(part, judging));
                        if (!near.obj().isNoObj()) {
                            declarers.putIfAbsent(near.furi(), near.obj());
                            governed.computeIfAbsent(near.furi(), declarer -> new LinkedHashMap<>())
                                    .put(address, value);
                        }
                    });
                    for (final Map.Entry<fURI, Map<fURI, Obj>> declared : governed.entrySet()) {
                        final fURI declarer = declared.getKey();
                        final Obj terms = declarers.get(declarer);
                        final Map<Integer, Map<fURI, Obj>> levels = new TreeMap<>();
                        declared.getValue()
                                .forEach((address, value) -> levels.computeIfAbsent(
                                                address.segmentLength() - declarer.segmentLength(),
                                                depth -> new LinkedHashMap<>())
                                        .put(address, value));
                        for (final Map.Entry<Integer, Map<fURI, Obj>> level : levels.entrySet()) {
                            final int depth = level.getKey();
                            final Obj reaching = TypeHelper.below(terms, depth).stream()
                                    .filter(term -> cInt.ONE().within(term.tid().s()))
                                    .findFirst()
                                    .orElse(noobj());
                            if (reaching.isNoObj()) continue;
                            // the level as it stands, but for what the write replaces: a value written at an address
                            // replaces
                            // the parts it held, its own among the changes (a store's entries below an address that
                            // holds
                            // nothing are kept by the write, and Space.Helper does not yet tell them from a held
                            // poly's)
                            final Obj judged = typeqJudge(
                                    reaching,
                                    () -> {
                                        final Map<fURI, Obj> stands = 0 == depth
                                                ? new LinkedHashMap<>()
                                                : typeqLevel(declarer, depth, judging);
                                        stands.keySet()
                                                .removeIf(address -> changes.keySet().stream()
                                                        .anyMatch(written -> !written.equals(address)
                                                                && address.hasPrefix(written)));
                                        return stands;
                                    },
                                    level.getValue());
                            if (judged.isFail()) return judged;
                        }
                        // the polys a declaration holds, at its own level (x?typeq -> lst[int,str]::T) or at one its
                        // span
                        // sweeps (x/+?typeq -> lst[int,str]::T, stored as {2}lst[int,str]::T at x, makes each x/a a
                        // lst):
                        // each change below one is a write to it, and a poly the write is received at was judged at its level
                        final Map<fURI, Obj> polys = new LinkedHashMap<>();
                        final Map<fURI, Map<fURI, Obj>> edits = new LinkedHashMap<>();
                        final Map<Integer, Obj> reach = new HashMap<>();
                        if (terms.stream().anyMatch(TypeHelper::holdsParts))
                            declared.getValue().forEach((address, value) -> {
                                for (int depth = 0;
                                     declarer.segmentLength() + depth < address.segmentLength();
                                     depth++) {
                                    final fURI head = address.head(declarer.segmentLength() + depth);
                                    if (changes.containsKey(head)) continue;
                                    final Obj poly = TypeHelper.whole(
                                            Space.IdObj.of(
                                                    head,
                                                    reach.computeIfAbsent(
                                                            depth, level -> TypeHelper.below(terms, level))),
                                            address);
                                    if (!poly.isNoObj()) {
                                        polys.putIfAbsent(head, poly);
                                        edits.computeIfAbsent(head, holder -> new LinkedHashMap<>())
                                                .put(address, value);
                                    }
                                }
                            });
                        for (final Map.Entry<fURI, Map<fURI, Obj>> edit : edits.entrySet()) {
                            final fURI head = edit.getKey();
                            final Obj type = Type.Helper.unit(polys.get(head));
                            final boolean lst =
                                    LST_TID.basePath().equals(type.tid().basePath());
                            // each poly of the declared kind the head holds, a bag's every member, with the writes set
                            // in it (Poly.IMMUTABLE, a clone) and tested against the declared type (Obj.test, the test
                            // Type.Helper.typeCheck makes). Each is read as a value, not a place (Space.Helper.detach),
                            // as a poly bound to its store answers an edit by writing it there (a graph's element,
                            // ElementRec.at). Entries below a head that stores no lst read as a rec, no lst to edit
                            final List<Obj> held = Space.Helper.detach(Machine.read(head)).stream()
                                    .filter(member -> member.isPolyStruct() && lst == member.isLst())
                                    .toList();
                            if (held.isEmpty()) {
                                // a head that holds none has each part judged by the type its declaration registers
                                // there,
                                // the slot ?typeq reads, its point the point coefficient at that part (Marko, 2026-12-05: "check
                                // against
                                // the typeq's registered type")
                                for (final Map.Entry<fURI, Obj> change :
                                        edit.getValue().entrySet()) {
                                    final Obj slot = TypeHelper.slot(type, TypeHelper.rest(head, change.getKey()));
                                    if (!slot.isNoObj()
                                            && typeqJudge(
                                            slot,
                                            LinkedHashMap::new,
                                            Map.of(change.getKey(), change.getValue()))
                                            .isFail())
                                        return fail(MTronException.of(
                                                TYPEQ_TID,
                                                "%s at %s is not %s, the slot %s declares there",
                                                change.getValue(),
                                                change.getKey(),
                                                slot,
                                                TypeHelper.span(polys.get(head), null)));
                                }
                                continue;
                            }
                            final Obj broken = held.stream()
                                    .map(member -> {
                                        final Obj edited = edit.getValue().entrySet().stream()
                                                .reduce(
                                                        member,
                                                        (poly, change) -> poly.<Poly<?, ?>>as()
                                                                .at(
                                                                        TypeHelper.rest(head, change.getKey()),
                                                                        change.getValue(),
                                                                        Poly.IMMUTABLE),
                                                        (one, other) -> other);
                                        return Type.Helper.unit(edited).test(type) ? noobj() : edited;
                                    })
                                    .filter(edited -> !edited.isNoObj())
                                    .findFirst()
                                    .orElse(noobj());
                            if (!broken.isNoObj())
                                return fail(MTronException.of(
                                        TYPEQ_TID,
                                        "%s leaves %s holding %s, which is not %s",
                                        edit.getValue().keySet(),
                                        head,
                                        broken,
                                        TypeHelper.span(polys.get(head), null)));
                        }
                    }
                    return noobj();
                })
                .create();
    }

    /**
     * THE LEVEL OF A DECLARATION {@code depth} steps below its address, one or more: each address there with what it
     * holds, read through the space, but for the addresses a nearer declaration owns.
     */
    private static Map<fURI, Obj> typeqLevel(
            final fURI declarer,
            final int depth,
            final java.util.function.Function<fURI, Iterator<Space.IdObj>> stored) {
        final List<fURI> owned = IteratorUtil.stream(stored.apply(declarer.extend(ALL)))
                .map(Space.IdObj::furi)
                .filter(at -> !at.equals(declarer))
                .toList();
        final Map<fURI, Obj> level = new LinkedHashMap<>();
        fURI at = declarer;
        for (int step = 0; step < depth; step++) at = at.extend("+");
        // a branch read keys each address below the declarer, the pattern's literal head (Space.Helper.resolveRead)
        Machine.read(at.asBranch()).stream()
                .filter(Obj::isRel)
                .map(Obj::asRel)
                .map(entry -> Map.entry(declarer.extend(entry.first().uriValue()), entry.second()))
                .filter(entry -> owned.stream().noneMatch(entry.getKey()::hasPrefix))
                .forEach(entry -> level.put(entry.getKey(), entry.getValue()));
        return level;
    }

    /**
     * A LEVEL HOLDS ITS TERM (Marko, 2026-12-05). It is CLOSED: every value written to it is the term's type, whatever
     * the point ("you can't express that without a union type"). And it holds the point in TOTAL across its addresses,
     * the span never raising it ("{1,3}int{2}::T ... says at each level for 3 steps, that level has 2 integers"), so two
     * ints on a {2}int{2}::T level go in one write ({2}5) or none: a lone 5 leaves the level holding one. Each copy is
     * tested against the type, both without their counts: Type.Helper.holds, the index funnel, asks a type at the domain
     * gate, which takes any lst for lst[int,str]::T by its id. changes are what the level takes (address => value, noobj
     * a delete); the level as it stands is read only when the point counts.
     */
    private static Obj typeqJudge(
            final Obj term, final java.util.function.Supplier<Map<fURI, Obj>> stands, final Map<fURI, Obj> changes) {
        final Obj type = Type.Helper.unit(term);
        for (final Map.Entry<fURI, Obj> change : changes.entrySet()) {
            if (!change.getValue().isNoObj()
                    && !change.getValue().stream()
                    .allMatch(member -> Type.Helper.unit(member).test(type)))
                return fail(
                        MTronException.of(TYPEQ_TID, "%s at %s is not %s", change.getValue(), change.getKey(), term));
        }
        final cInt point = term.tid().p();
        if ((null == point.min() || point.min() <= 0L) && null == point.max()) return noobj();
        final Map<fURI, Obj> after = new LinkedHashMap<>(stands.get());
        after.putAll(changes);
        final cInt total = after.values().stream().map(Obj::c).reduce(cInt.ZERO(), cInt::plus);
        if (total.within(point)) return noobj();
        return fail(
                changes.values().stream().allMatch(Obj::isNoObj)
                        ? MTronException.of(
                        TYPEQ_TID, "%s can not be deleted as its level is declared %s", changes.keySet(), term)
                        : MTronException.of(
                        TYPEQ_TID,
                        "%s leaves its level holding %s, where %s is declared",
                        changes.keySet(),
                        total,
                        term));
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    public static final String NO_DOCS_STRING = "no documentation available";
    public static final Rec NO_DOCS = rec(mutableMap(uri(DESC), str(NO_DOCS_STRING)), DOCS_TID, null);

    public static boolean isNoDocs(final Obj obj) {
        if (obj.isNoObj() || !obj.isRec()) return true;
        return obj.asRec().at(DESC).orElse(str("okay")).equals(str(NO_DOCS_STRING));
    }

    public static boolean hasDocs(final Obj obj) {
        if (obj.isNoObj() || !obj.isRec()) return false;
        return !obj.asRec().at(DESC).orElse(str(NO_DOCS_STRING)).equals(str(NO_DOCS_STRING));
    }

    protected static final class DocInstSet extends AbstractInstSet {
        protected final Map<fURI, Set<Rec>> INST_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());
        protected final Map<fURI, Rec> REWRITE_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());

        public DocInstSet() {
            super(INSTSET_TID, null);
        }

        @Override
        public Obj write(final fURI vid, final Obj obj) {
            // if (vid.hasRng()) {
            final Inst inst = obj.asRec().atDirect(OBJ).as();
            if (inst.dom().isCode()) {
                REWRITE_TABLE.put(inst.tid(), obj.asRec());
            } else {
                Machine.current().instset().registerRedirect(f(vid.name()), vid);
                INST_TABLE
                        .computeIfAbsent(inst.tid().basePath(), k -> Collections.synchronizedSet(new LinkedHashSet<>()))
                        .add(obj.asRec());
            }
            return obj;
        }

        @Override
        public Obj read(final fURI pattern) {
            // a trailing / reads the arrows below its head, as u/+/ does (Space.Helper.resolveRead)
            if (pattern.isBranch() && !pattern.hasPattern())
                return this.read(pattern.asNode().extend("+").asBranch());
            // snapshot to avoid ConcurrentModificationException during concurrent writes
            final List<Map.Entry<fURI, Set<Rec>>> entries;
            synchronized (INST_TABLE) {
                entries = new ArrayList<>(INST_TABLE.entrySet());
            }
            // a branch read keys each arrow by its path below the pattern's head (Space.Helper.rest)
            final fURI head = pattern.isNode() ? null : Space.Helper.head(pattern);
            final java.util.function.Function<fURI, Uri> key = at -> uri(Space.Helper.rest(head, at));
            return objs(entries.stream()
                                .filter(kv -> kv.getKey().test(pattern.basePath().asNode()))
                                .flatMap(kv -> {
                                    final Set<Rec> set = kv.getValue();
                                    synchronized (set) {
                                        return new ArrayList<>(set).stream();
                                    }
                                })
                                .filter(i -> !pattern.hasDom()
                                        || i.asRec()
                                        .atDirect(OBJ)
                                        .dom()
                                        .test(T(pattern.dom().big())))
                                .filter(i -> !pattern.hasRng()
                                        || i.asRec()
                                        .atDirect(OBJ)
                                        .rng()
                                        .test(T(pattern.rng().big())))
                                .map(i -> pattern.isNode()
                                        ? i
                                        : rel(key.apply(i.asRec().atDirect(OBJ).tid()), i)))
                    .append(objs(TYPE_TABLE.entrySet().stream()
                                         .filter(kv -> kv.getKey().test(pattern.asNode()))
                                         .map(kv -> pattern.isNode() ? kv.getValue() : rel(key.apply(kv.getKey()), kv.getValue()))))
                    .append(objs(REWRITE_TABLE.entrySet().stream()
                                         .filter(kv -> kv.getKey().test(pattern.asNode()))
                                         .map(kv -> pattern.isNode() ? kv.getValue() : rel(key.apply(kv.getKey()), kv.getValue()))))
                    .append(objs(CONST_TABLE.entrySet().stream()
                                         .filter(kv -> kv.getKey().test(pattern.asNode()))
                                         .map(kv -> pattern.isNode() ? kv.getValue() : rel(key.apply(kv.getKey()), kv.getValue()))));
        }
    }

    /**
     * THE DECLARATION SPACE — the {@code ?decq} store as MACHINE MEMORY, the mirror of {@link DocInstSet}: one
     * instance per q-proc (one per machine), keyed by the DECLARATION ADDRESS (an instruction's {@code operationTid},
     * a type's vid). This is the space `?docq` and `?decq` now share a realization with; {@code Law.Helper} is a
     * READ-ONLY CACHE over it and holds no store of its own.
     */
    protected static final class DecInstSet extends AbstractInstSet {
        private final Map<fURI, Obj> DECL_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());

        public DecInstSet() {
            super(INSTSET_TID, null);
        }

        @Override
        public Obj write(final fURI vid, final Obj obj) {
            DECL_TABLE.put(vid, obj);
            return obj;
        }

        @Override
        public Obj read(final fURI pattern) {
            // a trailing / reads the arrows below its head, as u/+/ does (Space.Helper.resolveRead)
            if (pattern.isBranch() && !pattern.hasPattern())
                return this.read(pattern.asNode().extend("+").asBranch());
            final Obj exact = DECL_TABLE.get(pattern);
            if (null != exact) return exact;
            // a PATTERN read (a wildcard over the declaration space): match by address, then by the queried dom/rng —
            // the type subsumption the InstSet read applies, so `plus?real<=#&decq` answers the contracts whose carrier
            // refines real rather than every plus.
            // a branch read keys each arrow by its path below the pattern's head (Space.Helper.rest)
            final fURI head = pattern.isNode() ? null : Space.Helper.head(pattern);
            final List<Obj> matches;
            synchronized (DECL_TABLE) {
                matches = DECL_TABLE.entrySet().stream()
                        .filter(kv -> kv.getKey().test(pattern.basePath().asNode()))
                        .filter(kv -> !pattern.hasDom()
                                || kv.getKey().hasDom()
                                && T(kv.getKey().dom())
                                .test(T(pattern.dom().big())))
                        .filter(kv -> !pattern.hasRng()
                                || kv.getKey().hasRng()
                                && T(kv.getKey().rng())
                                .test(T(pattern.rng().big())))
                        .map(kv -> pattern.isNode()
                                ? kv.getValue()
                                : (Obj) rel(uri(Space.Helper.rest(head, kv.getKey())), kv.getValue()))
                        .toList();
            }
            return objs(matches);
        }

        @Override
        public String toString() {
            return "DecInstSet[" + DECL_TABLE.size() + "]";
        }
    }

    /**
     * THE READER HOOK FOR LAZY FACETS: a {@code ?docq}/{@code ?decq} is staged by its writer and published the
     * first time a reader asks for it. It is installed by {@code PendingWrites} itself (the class that owns the
     * log), so this package does not import that one and no class-initialisation cycle is created.
     */
    public static volatile java.util.function.Predicate<fURI> LAZY_PUBLISH = address -> false;

    /**
     * THE WRITER HOOK FOR DECLARATIONS: told every {@code ?decq} declaration (noobj, the override, included) the moment
     * the store holds it, in the writer's thread, so a memo derived from declarations evicts before the write returns.
     * Installed by {@code PendingWrites}, for the reason {@link #LAZY_PUBLISH} is.
     */
    public static volatile java.util.function.BiConsumer<fURI, Obj> EVICT = (address, declaration) -> {};

    /**
     * THE WRITER HOOK THAT ADMITS A DECLARATION: asked before the store holds a {@code decs::T}, it answers the refusal
     * (a fail, which the write returns) or noobj. Installed by {@code PendingWrites}, for the reason {@link #LAZY_PUBLISH}
     * is; the rules are {@code Law.Helper.validate}.
     */
    public static volatile java.util.function.Function<Rec, Obj> VALIDATE = declaration -> noobj();

    /**
     * THE CLAIMS ADMITTED IN THIS JVM, BY ADDRESS — a TEST VM's memo across its boots (Marko, 2026-12-16: "when testing,
     * and not for a standard reboot of the VM in production"), installed by the boot when {@code BootLoader.TESTING} and
     * null otherwise. Each boot publishes the same staged declarations into a fresh store, and testing every one against
     * {@code decs::T} and {@link #VALIDATE} again was over 40% of a test's boot; a claim equal to one admitted at its
     * address passed those tests when it was received, as the store's own equal claim did. A production reboot keeps
     * {@code BootLoader.resetMemos}' rule: a fresh VM answers from no previous boot's memo.
     */
    public static volatile Map<fURI, Obj> ADMITTED = null;

    /**
     * THE METRIC RECORDER: every read and write handed to the declaring source through {@link QProc.Layer} is received in a
     * held {@code analyzer::T}, whose {@code analysis} is the space's own, one meter an event, read where the analyzer
     * is held ({@code *::mem/space/<s>/analyzer/analysis}):
     * <pre>
     * analysis::[read => timer, write => timer, delete => timer, miss => timer]
     * </pre>
     * A delete (a write of {@code noobj}) is a write too, and a miss (a read that found nothing) a read too. A timer holds
     * the nanos of the source's OWN access: the pre/post hooks, the qless guards and the meters are outside the clock.
     * <p>
     * An access that ASKS A Q-PROC ({@code /t/a?docq}, {@code /t/a?subq}) is neither counted nor timed, and neither is
     * pulling the analysis itself. An access is MEASURED AT ITS PATH AND THE SIGNATURE IT ASKS WITH, {@code rng},
     * {@code dom} and {@code args}, an instruction's identity (Marko, 2026-12-25: "the tid with dom/rng/arg specified"), so
     * each form of an instruction is measured apart; any other query ({@code /t/a?k=v}) is the access at its path. A timer
     * needs the access's duration, which a source that runs its own q-proc sequence ({@code mqttSpace}) does not state, so
     * it records nothing there.
     */
    public static QProc analQ() {
        return analQ(rec());
    }

    /**
     * THE ANALQ A SPACE DECLARES (Marko, 2026-11-23/24), {@code analq::[event=>meter::T, max=>int::T]}: what the space
     * measures, of itself and at most of an address.
     * <ul>
     *   <li><b>THE DECLARATION IS THE SPACE'S OWN REQUEST</b>: the space measures each event it names as the meter it
     *   names, and nothing it does not name. One that names no event ({@code analq::[=>]}, {@code analq::[max=>100]})
     *   measures every event as a timer.</li>
     *   <li><b>AN ADDRESS ASKS TO BE MEASURED</b>, {@code <addr>?analq -> analysis::[read=>counter::T]}, and A REQUEST IS
     *   THE TYPE OF ITS ANSWER: {@code *<addr>?analq} answers {@code analysis::[read=>counter::12]}. A request fits the
     *   declaration when each event it asks for is one the declaration names, measured no more finely (counter &lt;=
     *   timer: a timer counts too); an empty request asks for all of it. {@code max} bounds how many addresses are
     *   measured, since one pattern request can name many. noobj written there withdraws the request with its
     *   readings, and answers noobj.</li>
     *   <li><b>THE ADDRESS IS THE SCOPE</b> (Marko, 2026-12-24): {@code *<addr>?analq} answers the address's own readings,
     *   {@code analysis::[=>]} where it measured nothing, and a pattern ({@code <addr>/+?analq}, {@code <addr>/#?analq})
     *   collates the readings of the addresses it matches, {@code [<address> => analysis::[…], …]}, which
     *   {@code .>>.sum()} merges.</li>
     * </ul>
     * The analyzer's rec holds the declaration ({@code cap}), the requests ({@code request => [<addr> => analysis::[…]]})
     * and every measured address's readings ({@code reading => [<address> => analysis::[…]]}), where mtron reads them.
     */
    public static QProc analQ(final Rec cap) {
        final BasicAnalyzer analyzer = new BasicAnalyzer();
        // a meter kind, from a request's or the declaration's value: counter::T or timer::T (a gauge is set where it is
        // kept, never asked of an address)
        final java.util.function.Function<Obj, fURI> kind = obj -> Stream.of(obj.tid(), obj.vid())
                .filter(Objects::nonNull)
                .map(fURI::basePath)
                .filter(meter -> Analysis.COUNTER_TID.equals(meter) || Analysis.TIMER_TID.equals(meter))
                .findFirst()
                .orElse(null);
        // A DECLARATION STATES EVENTS, OR NONE: one that states none (analq::[=>], analq::[max=>100]) measures every
        // event as a timer
        final boolean states =
                ANALQ_EVENTS.stream().anyMatch(event -> !cap.at(uri(event)).isNoObj());
        final Map<String, fURI> allowed = new LinkedHashMap<>();
        for (final String event : ANALQ_EVENTS) {
            final fURI most = states ? kind.apply(cap.at(uri(event))) : Analysis.TIMER_TID;
            if (null != most) allowed.put(event, most);
        }
        final long max = cap.at(uri(MAX)).isInt() ? cap.at(uri(MAX)).intValue() : Long.MAX_VALUE;
        // the declaration is read where the analyzer is, beside the requests it governs
        analyzer.jvm().put(ANALQ_CAP, cap);
        // address (or pattern) => event => kind, kept in address order, so which request governs an address never rests
        // on hash order
        final Map<fURI, Map<String, fURI>> requests =
                new java.util.concurrent.ConcurrentSkipListMap<>(Comparator.comparing(fURI::toString));
        // EACH MEASURED ADDRESS HOLDS A SLOT of max: meters of its own, kept apart from the space's in an analyzer of
        // their own, each address under a numbered root, so no address is received where another's events are. In address
        // order, as a collation reads them
        final Map<fURI, AnalQSlot> slots =
                new java.util.concurrent.ConcurrentSkipListMap<>(Comparator.comparing(fURI::toString));
        final BasicAnalyzer readings = new BasicAnalyzer();
        final AtomicLong roots = new AtomicLong();
        // the request an address falls under: its own, else the most specific pattern that covers it
        final java.util.function.Function<fURI, Map<String, fURI>> asked = at -> {
            final Map<String, fURI> own = requests.get(at);
            return null != own
                    ? own
                    : requests.entrySet().stream()
                    .filter(entry -> entry.getKey().hasPattern() && at.test(entry.getKey()))
                    .max(Comparator.<Map.Entry<fURI, Map<String, fURI>>>comparingInt(
                                    entry -> entry.getKey().segments().size())
                                 .thenComparingInt(entry -> (int) entry.getKey().segments().stream()
                                         .filter(segment -> !"+".equals(segment) && !"#".equals(segment))
                                         .count())
                                 .thenComparingInt(
                                         entry -> entry.getKey().segments().contains("#") ? 0 : 1)
                                 // ... and a signature it constrains: /m/inst/+?rng=int before /m/inst/+
                                 .thenComparingInt(entry -> entry.getKey().qMap().size()))
                    .map(Map.Entry::getValue)
                    .orElse(null);
        };
        // A READING IS ALWAYS THE TYPE ITS GOVERNING REQUEST ASKS FOR: an event whose kind changed, or that no request
        // asks for any more, is reset -- that event's meter alone
        final java.util.function.Consumer<fURI> align = at -> {
            final AnalQSlot slot = slots.get(at);
            if (null == slot) return;
            final Map<String, fURI> governing = asked.apply(at);
            for (final String event : ANALQ_EVENTS) {
                final fURI was = slot.kinds().get(event);
                if (null != was && (null == governing || !was.equals(governing.get(event)))) {
                    slot.kinds().remove(event);
                    readings.reset(slot.probes().get(event));
                }
            }
        };
        // the space's own meters: each event the declaration names, as the meter it names
        final java.util.function.ObjLongConsumer<String> total = (event, nanos) -> {
            final fURI meter = allowed.get(event);
            if (null != meter) analQRecord(analyzer, ANALQ_PROBES.get(event), meter, nanos);
        };
        // an address's slot, taken when it has none -- under the lock a withdrawal takes, and only while a request
        // still covers the address and the declaration's max has room -- or null where it may not be measured
        final java.util.function.Function<fURI, AnalQSlot> claim = at -> {
            final AnalQSlot held = slots.get(at);
            if (null != held) return held;
            synchronized (slots) {
                if (slots.containsKey(at)) return slots.get(at);
                if (slots.size() >= max || null == asked.apply(at)) return null;
                final AnalQSlot taken = AnalQSlot.of(roots.getAndIncrement());
                slots.put(at, taken);
                return taken;
            }
        };
        // one event at one address, measured as it asked. The analyzer's state is the readings' too: inactive pauses
        // the space's meters and every address's alike
        final TriConsumer<fURI, String, Long> measure = (vid, event, nanos) -> {
            if (requests.isEmpty() || !analyzer.active()) return;
            final fURI at = analQAddress(vid);
            // a wildcard access names no address
            if (at.hasPattern()) return;
            final Map<String, fURI> request = asked.apply(at);
            final fURI meter = null == request ? null : request.get(event);
            if (null == meter || (Analysis.TIMER_TID.equals(meter) && nanos < 0L)) return;
            final AnalQSlot slot = claim.apply(at);
            if (null == slot) return;
            final fURI probe = slot.probes().get(event);
            final fURI was = slot.kinds().put(event, meter);
            if (null != was && !was.equals(meter)) readings.reset(probe);
            analQRecord(readings, probe, meter, nanos);
            // A RECORDING THAT RACED A WITHDRAWAL OR A NEW KIND is dropped: the withdrawal freed the slot (no collation
            // reads its root again) and the kind's change reset the event, both under the lock, after this recording
            // read them
            if (slots.get(at) != slot || !meter.equals(slot.kinds().get(event))) readings.reset(probe);
        };
        // the requests as mtron reads them, rewritten whole on each change
        final Runnable publish = () -> {
            synchronized (requests) {
                final Map<Obj, Obj> held = new LinkedHashMap<>();
                requests.forEach((address, events) -> {
                    final Map<Obj, Obj> request = new LinkedHashMap<>();
                    events.forEach((event, meter) -> request.put(uri(event), T(meter)));
                    held.put(uri(address), rec(request, Analysis.ANALYSIS_TID, null));
                });
                analyzer.jvm().put(ANALQ_REQUEST, rec(held));
            }
        };
        // every measured address's readings, collated as they stand each time they are read
        analyzer.jvm().put(ANALQ_READING, auto_(instLambda(lhs -> analQCollate(slots, readings, null))).tryToInst());
        return QProc.Helper.build(ANALQ_TID, ANALQ_PATTERN)
                .obj(f(OBJ), analyzer)
                // ALWAYS AN ANALYSIS, never noobj: a pre_read's noobj is no answer, and the read would fall through to
                // the data at the address
                .preRead(vid -> {
                    final fURI at = analQAddress(vid);
                    if (!at.hasPattern()) {
                        final AnalQSlot slot = slots.get(at);
                        return null == slot ? rec(new LinkedHashMap<>(), Analysis.ANALYSIS_TID, null)
                                : readings.analysis(slot.root());
                    }
                    final Rec collated = analQCollate(slots, readings, at);
                    return collated.isEmpty() ? rec(new LinkedHashMap<>(), Analysis.ANALYSIS_TID, null) : collated;
                })
                .preWrite((vid, obj) -> {
                    final fURI at = analQAddress(vid);
                    if (obj.isNoObj()) {
                        // WITHDRAWN: the request goes, and so does what no standing request still covers. A WRITE OF NOOBJ
                        // ANSWERS NOOBJ (Marko, 2026-12-24: "writing noobj should delete the analq entry and return
                        // noobj"), as ref's range says a write answers what it wrote. The pre_write's answer ends the
                        // write, so nothing is written at the address or broadcast
                        synchronized (slots) {
                            requests.remove(at);
                            for (final fURI address : List.copyOf(slots.keySet())) {
                                if (address.equals(at) || (at.hasPattern() && address.test(at))) {
                                    // what no request covers any more frees its slot and drops its readings; what one
                                    // still covers keeps only the readings it asks for
                                    if (null == asked.apply(address)) readings.reset(slots.remove(address).root());
                                    else align.accept(address);
                                }
                            }
                        }
                        publish.run();
                        return noobj();
                    }
                    if (!obj.isRec())
                        return fail(MTronException.of(
                                "an analysis request is a rec, analysis::[event=>meter::T]: %s", obj));
                    final Map<String, fURI> request = new LinkedHashMap<>();
                    if (obj.asRec().isEmpty()) request.putAll(allowed);
                    for (final Map.Entry<Obj, Obj> entry : obj.asRec().jvm().entrySet()) {
                        final String event = entry.getKey().toString();
                        final fURI want = kind.apply(entry.getValue());
                        final fURI most = allowed.get(event);
                        if (null == most
                                || null == want
                                || !(want.equals(most)
                                || (Analysis.COUNTER_TID.equals(want) && Analysis.TIMER_TID.equals(most))))
                            return fail(MTronException.of(
                                    "%s asks for %s=>%s, which its space's analq allows as %s",
                                    at, event, entry.getValue(), null == most ? "nothing" : T(most)));
                        request.put(event, want);
                    }
                    synchronized (slots) {
                        if (!at.hasPattern() && !slots.containsKey(at) && slots.size() >= max)
                            return fail(MTronException.of(
                                    "%s cannot be measured: its space measures at most %s addresses", at, max));
                        // a concrete request holds its slot from the start, and every address it now governs keeps only
                        // readings of the kinds it asks for
                        requests.put(at, request);
                        if (!at.hasPattern()) slots.computeIfAbsent(at, _ -> AnalQSlot.of(roots.getAndIncrement()));
                        for (final fURI address : List.copyOf(slots.keySet()))
                            if (address.equals(at) || (at.hasPattern() && address.test(at))) align.accept(address);
                    }
                    publish.run();
                    return obj;
                })
                .qlessRead((vid, obj) -> {
                    if (vid.hasQProc()) return noobj();
                    final long nanos = QProc.Layer.elapsedNanos();
                    total.accept("read", nanos);
                    measure.accept(vid, "read", nanos);
                    if (obj.isNoObj()) {
                        total.accept("miss", nanos);
                        measure.accept(vid, "miss", nanos);
                    }
                    return noobj();
                })
                .broadcast((vid, obj) -> {
                    if (vid.hasQProc()) return noobj();
                    final long nanos = QProc.Layer.elapsedNanos();
                    total.accept("write", nanos);
                    measure.accept(vid, "write", nanos);
                    if (obj.isNoObj()) {
                        total.accept("delete", nanos);
                        measure.accept(vid, "delete", nanos);
                    }
                    return noobj();
                })
                .create();
    }

    /**
     * ONE EVENT INTO ONE METER, as its kind asks: a counter counts it, a timer times it too. A timer needs the access's
     * duration, so an access whose source states none (one that runs its own q-proc sequence) records nothing there.
     */
    private static void analQRecord(final Analyzer analyzer, final fURI probe, final fURI meter, final long nanos) {
        if (!Analysis.TIMER_TID.equals(meter)) Analyzer.Helper.incr(analyzer, probe, 1L);
        else if (nanos >= 0L) Analyzer.Helper.record(analyzer, probe, nanos);
    }

    /**
     * THE ADDRESS AN ACCESS IS MEASURED AT: its vid less any query but its signature, {@code rng}, {@code dom} and
     * {@code args}. A vid that asks with its signature alone is its own address, and builds nothing.
     */
    private static fURI analQAddress(final fURI vid) {
        for (final String key : vid.qMap().keySet())
            if (!RNG.equals(key) && !DOM.equals(key)) return vid.qLess(RNG, DOM);
        return vid;
    }

    /**
     * A MEASURED ADDRESS'S METERS: a numbered root of its own in the readings' analyzer, each event's probe below it,
     * and the kind each event was recorded as.
     */
    private record AnalQSlot(fURI root, Map<String, fURI> probes, Map<String, fURI> kinds) {
        private static AnalQSlot of(final long number) {
            final fURI root = f(String.valueOf(number));
            return new AnalQSlot(root,
                    ANALQ_EVENTS.stream().collect(Collectors.toUnmodifiableMap(event -> event, root::extend)),
                    new ConcurrentHashMap<>());
        }
    }

    /**
     * THE READINGS OF EVERY MEASURED ADDRESS {@code pattern} MATCHES (of all of them, where it is null), each under its
     * own address: the readings' analysis is built once, and each address's events are read below its root
     */
    private static Rec analQCollate(final Map<fURI, AnalQSlot> slots, final BasicAnalyzer readings, final fURI pattern) {
        final Analysis all = readings.analysis();
        final Map<Obj, Obj> collated = new LinkedHashMap<>();
        slots.forEach((address, slot) -> {
            if (null == pattern || address.test(pattern))
                collated.put(uri(address), rec(new LinkedHashMap<>(all.atDirect(uri(slot.root())).orElse(rec0()).asRec().jvm()),
                        Analysis.ANALYSIS_TID, null));
        });
        return rec(collated);
    }

    public static QProc docQ() {
        return docQ(noobj());
    }

    public static QProc docQ(final Obj initialDocs) {
        // unregistered: a private doc cache, and a registered `#` catch-all would answer every address
        final memSpace OBJ_DOCS = memSpace.unregistered(ALL, null);
        final InstSet INST_DOCS = new DocInstSet();
        final QProc docq = QProc.Helper.build(DOCQ_TID, DOCQ_PATTERN)
                .obj(f(INST), INST_DOCS)
                .obj(f(OBJ), OBJ_DOCS)
                .preWrite((vid, obj) -> {
                    final fURI vidBig = vid.big();
                    if (!vidBig.equals(vid)) return Machine.write(vidBig, obj);
                    final Rec doc = obj.tid().equals(DOCS_TID) ? obj.asRec() : new Docs(obj.toCleanString());
                    if (vid.hasRng()) {
                        INST_DOCS.write(vidBig.removeQ(DOCQ), doc);
                    } else {
                        OBJ_DOCS.write(vidBig.removeQ(DOCQ), doc);
                    }
                    return doc;
                })
                .preRead((vid) -> {
                    final fURI vidBig = vid.big();
                    if (!vidBig.equals(vid)) return Machine.read(vidBig);
                    if (INST_DOCS.read(vidBig.removeQ(DOCQ)).isNoObj()
                            && OBJ_DOCS.read(vidBig.removeQ(DOCQ)).isNoObj()) {
                        LAZY_PUBLISH.test(vid);
                        // A DOC IS ABOUT THE OPERATION: a builder queues it at the full tid (args in tid), while a
                        // reader asks at the operation address -- ask for the operation's own doc as well.
                        final fURI opAddr =
                                Inst.Helper.operationTid(vidBig.removeQ(DOCQ)).addQ(DOCQ);
                        if (INST_DOCS.read(opAddr.removeQ(DOCQ)).isNoObj()
                                && OBJ_DOCS.read(opAddr.removeQ(DOCQ)).isNoObj()) LAZY_PUBLISH.test(opAddr);
                    }
                    // PURE READS ONLY inside a q-proc: a value read of an inst/type address RESOLVES it, and doing
                    // that on every doc miss perturbed type resolution for the rest of the VM. The builder writes
                    // the doc at the bare address as well, so the lookup below finds it without a side effect.
                    final Obj instDoc = INST_DOCS.read(vidBig.removeQ(DOCQ));
                    final Obj doc = instDoc.isNoObj()
                            ? OBJ_DOCS.read(vidBig.removeQ(DOCQ))
                            .orElse(NO_DOCS.plus(rec(
                                    uri(OBJ), Machine.current().memory().read(vidBig.removeQ(DOCQ)))))
                            : instDoc;
                    // dual-mode interface doc: a doc carrying 'build' (how to implement) alongside
                    // 'desc' (how to use).  The branch is implementation status: an interface inst's
                    // tid is the docq'd uri itself, and the watchdog swaps in the implementation on
                    // write — so implemented iff the live inst is no longer the interface.  Unimplemented
                    // → API the build docs; implemented → API the use docs.
                    if (doc.isRec() && doc.asRec().has(DOC_BUILD)) {
                        final Obj live = Machine.current().memory().read(vidBig.removeQ(DOCQ));
                        final boolean implemented = !live.isNoObj()
                                && live.isInst()
                                && !live.<Inst>as().tid().basePath().equals(vidBig.removeQ(DOCQ));
                        if (!implemented)
                            return ((Obj) doc.asRec().at(DESC, doc.asRec().at(DOC_BUILD))).tid(DOCS_TID);
                    }
                    return doc;
                })
                .create();
        if (!initialDocs.isNoObj()) {
            initialDocs.asRec().elements().forEach(doc -> {
                docq.onWrite().get().preWrite(doc.first().uriValue().big().addQ(DOCQ), doc.second());
            });
        }
        return docq;
    }

    // ===================== ?decq — the DECLARATION a type/inst makes =====================
    // The docq pattern, applied to a declaration: the declaration is DATA, written beside the thing it describes
    // (in the OWNING space's ?decq region) and read back through that space's own q-proc. That is what makes
    // an algebra user-declarable and inspectable: nothing is held in a side table, and the declaring instset
    // need not be the one that analyzes it (the category lift merely READS).

    /**
     * the declaration record a {@code ?decq} holds — {@code decs::T}, as {@code docs::T} is to {@code ?docq}: the obj the
     * declaration is about (required) and the facets it declares. The slots are {@code #::T} for now.
     */
    public static final fURI DECS_TID = DECQ_TID.extend("decs");

    public static final Type DECS_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(DECS_TID)
            .isaPredicate(rec(
                    uri(OBJ), ALL_TYPE,
                    uri(THEORY).maybe(), ALL_TYPE,
                    uri(LAW).maybe(), ALL_TYPE,
                    uri(INVERSE).maybe(), ALL_TYPE,
                    uri(CONVERSE).maybe(), ALL_TYPE,
                    uri(DERIVATION).maybe(), ALL_TYPE,
                    uri(FORM).maybe(), ALL_TYPE,
                    uri(INST).maybe(), ALL_TYPE,
                    uri(SCALE).maybe(), ALL_TYPE))
            .constructor(input -> new MRec(addressedFields(input, DECQ), DECS_TID, null))
            .create();
    /**
     * the sub-space KEY the declarations live under, inside the q-proc (docq's {@code inst}/{@code obj}).
     */
    public static final fURI LAWS = f("laws");

    public static QProc decQ() {
        return decQ(noobj());
    }

    /**
     * THE DECLARATION A TYPE READS — the {@code decs::T} its {@code ?decq} returns (its own, each facet it does not
     * declare inherited ({@link #inherited}), or the first on its path: {@link #decQ}), else noobj. A frame's stack
     * reads a relative name in its frames and never runs the q-procs it hosts, so a one-off type's own {@code ?decq}
     * answers its binding (the type itself), or a declaration its frame wrote under that key. A one-off type (one a
     * frame binds by a relative name, or one with no name) therefore has its path traversed here: its own declaration
     * if its frame wrote one, else its parent's (Marko, 2026-12-02: an algebra worth writing is written at a stable
     * address), up to the first absolute address, whose read traversals the rest through this same method. The
     * traversal ends at a base type, at the root, and at a parent whose path returns to the type.
     */
    public static Obj declaration(final Type type) {
        final Obj declared = null == type.vid() || type.isRootType()
                ? noobj()
                : Machine.read(type.vid().addQ(DECQ));
        if (declared.isRec()) return declared;
        final Type parent = type.parentType();
        return (null != type.vid() && type.vid().isAbsolute())
                || type.isBaseType()
                || parent.isRootType()
                || parent.pathIncludes(type)
                ? noobj()
                : declaration(parent);
    }

    /**
     * A TYPE INHERITS EACH FACET IT DOES NOT DECLARE (Marko, 2026-12-30: a unit declares its scale and computes by
     * real's algebra): the declaration the type at {@code address} wrote, with every facet it lacks read from the first
     * declaration on its path that states it ({@link #declaration}), as a type that declares nothing reads the first
     * declaration on its path whole. A declared facet replaces the inherited one whole. The obj names the type whose
     * algebra the declaration carries, as an inherited theory is stated in its declarer's terms:
     * {@code *millis?decq} reads {@code decs::[obj=>real::T,scale=>[…],theory=>[…]]}. A declaration about an
     * instruction is its own, as is a base type's, whose path ends at it.
     */
    private static Obj inherited(final Rec own, final fURI address) {
        final Obj named = own.atDirect(uri(OBJ));
        if (!named.isType() || named.asType().isBaseType())
            return own;
        final Obj declared = Machine.read(address.big());
        if (!declared.isType())
            return own;
        final Type type = declared.asType();
        final Type parent = type.parentType();
        if (type.isBaseType() || parent.isRootType() || null == parent.vid() || parent.pathIncludes(type))
            return own;
        final Obj above = declaration(parent);
        if (!above.isRec())
            return own;
        final Map<Obj, Obj> facets = new LinkedHashMap<>();
        final boolean algebra = !own.atDirect(uri(THEORY)).isNoObj() || above.asRec().atDirect(uri(THEORY)).isNoObj();
        facets.put(uri(OBJ), (algebra ? own : above.asRec()).atDirect(uri(OBJ)));
        own.jvm().forEach(facets::putIfAbsent);
        above.asRec().jvm().forEach(facets::putIfAbsent);
        // built as decs::T's constructor builds it, never through it: this is every read of a unit's ?decq
        return facets.size() == own.jvm().size() ? own : new MRec(facets, DECS_TID, null);
    }

    /**
     * WHAT A WRITE TO A TYPE'S {@code ?decq} DECLARES: the write, or null when it is the read the type returns already,
     * or, for a read the writer edited, what the edit declares ({@link #edited}). Only a declaration whose obj is
     * another type can be a read, so only it is read against.
     */
    private static Obj written(final Obj write, final fURI address, final fURI read, final InstSet declarations) {
        final Obj named = write.isRec() ? write.asRec().atDirect(uri(OBJ)) : noobj();
        if (!named.isType() || null == named.asType().vid() || address.basePath().equals(named.asType().vid().basePath()))
            return write;
        final Obj reads = Machine.read(read);
        if (write.equals(reads))
            return null;
        final Obj own = declarations.read(address);
        return own.isRec() && reads.isRec() ? edited(write.asRec(), reads.asRec(), own.asRec()) : write;
    }

    /**
     * WHAT AN EDITED READ DECLARES: of the facets {@code write} states, those the type declares itself ({@code own})
     * and those the edit changed from what the type reads ({@code reads}), about the type {@code own} is about. A facet
     * it reads unchanged from its path stays its ancestor's ({@link #inherited}).
     */
    private static Obj edited(final Rec write, final Rec reads, final Rec own) {
        final Map<Obj, Obj> facets = new LinkedHashMap<>();
        facets.put(uri(OBJ), own.atDirect(uri(OBJ)));
        write.jvm().forEach((facet, value) -> {
            if (!facet.equals(uri(OBJ)) && (!own.atDirect(facet).isNoObj() || !value.equals(reads.atDirect(facet))))
                facets.put(facet, value);
        });
        return new MRec(facets, DECS_TID, null);
    }

    /** A space whose collection addresses resolve to schema declarations. */
    public interface SchemaDeclarations {
        Obj labelDeclaration(fURI address);
    }

    /**
     * The {@code ?decq} query processor — one unregistered sub-space holding {@code address => declaration rec},
     * routed by {@label DECQ} on write and read. Mirror of {@link #docQ()}: {@code preWrite} strips the q and
     * stores the block under the plain address; {@code preRead} strips it again and answers the block.
     */
    public static QProc decQ(final Obj initialDeclarations) {
        final InstSet declarations = new DecInstSet();
        final QProc decq = QProc.Helper.build(DECQ_TID, DECQ_PATTERN)
                .obj(f(OBJ), declarations)
                .preWrite((vid, obj) -> {
                    final fURI vidBig = vid.big();
                    if (!vidBig.equals(vid)) return Machine.write(vidBig, obj);
                    final fURI bare = vidBig.removeQ(DECQ);
                    final fURI address = bare.hasDom() || bare.hasRng() ? Inst.Helper.operationTid(bare) : bare;
                    if (obj.isNoObj()) {
                        // A CLEAR ANSWERS THE DECLARATION IT WITHDREW (lockq, Marko, 2026-11-30). Its first reason, that
                        // a noobj answer was no answer and the layer went on to delete what the declaration was beside,
                        // is gone since 2026-12-24 (BaseQ keeps a pre_write's noobj). Store the clear and evict here,
                        // and answer what was there, or an empty rec when there was nothing to withdraw
                        final Obj previous = declarations.read(address);
                        if (previous.isNoObj()) return rec0();
                        declarations.write(address, obj);
                        EVICT.accept(address, obj);
                        return previous;
                    }
                    // a claim the store already holds changes nothing, so it evicts nothing: a read that misses
                    // re-writes
                    // every staged sibling of its operation (PendingWrites.publish), most of them already published.
                    // Asked
                    // before the decs::T test: an equal claim (vid, tid and value) passed that test when it was received, and
                    // the
                    // test was most of the cost of every such re-write (measured 2026-11-08, ~270 µs a write)
                    if (obj.equals(declarations.read(address))) return obj;
                    // A READ WRITTEN BACK DECLARES NOTHING (AGENTS.md §6): a type reads each facet it does not declare
                    // from the first declaration on its path that does (preRead), and storing that copy would shadow
                    // the ancestor's for good. What the type reads already is stored as nothing, and a read the writer
                    // edited keeps, beside the type's own facets, only the facets the edit changed (written)
                    final Obj claim = written(obj, address, vidBig, declarations);
                    if (null == claim) return obj;
                    if (claim != obj && claim.equals(declarations.read(address))) return claim;
                    // a claim a test VM admitted at this address in an earlier boot passed the tests below then
                    final Map<fURI, Obj> admitted = ADMITTED;
                    if (null == admitted || claim.isNoObj() || !claim.equals(admitted.get(address))) {
                        // a declaration is about an obj: only a decs::T is stored (noobj, the override, clears it)
                        if (!claim.isNoObj() && !claim.test(DECS_TYPE))
                            return fail(MTronException.of("%s is not a decs::T declaration", claim));
                        // ... and a new claim is stored only when it is sound: a law outside law::T, an equation that
                        // cannot run both ways, or a scale without a factor, is refused (a claim the store holds was
                        // admitted when it was received)
                        final Obj refused = claim.isNoObj() ? noobj() : VALIDATE.apply(claim.asRec());
                        if (refused.isFail()) return refused;
                        if (null != admitted && !claim.isNoObj()) admitted.put(address, claim);
                    }
                    declarations.write(address, claim);
                    EVICT.accept(address, claim);
                    return claim;
                })
                .preRead((vid) -> {
                    final fURI bare = vid.removeQ(DECQ);
                    final fURI key = Inst.Helper.operationTid(bare.big()); // ← the write's own written form
                    Obj decl = bare.hasPoly() ? declarations.read(bare.big()) : noobj();
                    if (decl.isNoObj()) decl = declarations.read(key);
                    if (decl.isNoObj()) { // lazy: publish from the retained log
                        LAZY_PUBLISH.test(key.addQ(DECQ));
                        decl = declarations.read(key);
                    }
                    if (decl.isRec())
                        return inherited(decl.asRec(), bare);
                    if (decl.isNoObj() && Machine.current().memory().hasSpaceFor(bare)
                            && Machine.current().memory().getSpaceFor(bare) instanceof SchemaDeclarations schema)
                        decl = schema.labelDeclaration(bare);
                    if (decl.isNoObj()) {
                        // THE DECLARATION BEHIND A SPECIALIZED ADDRESS (Marko, 2026-11-29): a read binds the
                        // declaration's variables, so an address naming a specialization (int) or another variable
                        // (B, alpha-equivalent to A) answers the claim with the obj at the queried written form
                        final Obj declared = Machine.read(bare.big());
                        if (declared.isObjInst())
                            // THE CLAIM IS THE DECLARATION'S, NOT THE QUERY'S (Marko, 2026-11-29): the facets are
                            // stated in the declaration's variable scope, so the rec answers the FOUND obj (A),
                            // never the queried written form (B or int) — one scope per rec. A consumer wanting the
                            // specialized inst has the inst read, which binds
                            decl = declarations.read(
                                    Inst.Helper.operationTid(declared.asInst().tid()));
                        else if (declared.isType()) {
                            // A TYPE THAT DECLARES NOTHING HAS ITS PARENT'S ALGEBRA (Marko, 2026-12-02): the read traversals
                            // the type's path to the root (second -> time -> real), the path instruction admission
                            // traversals, and answers the first declaration on it unchanged, its obj naming the type that
                            // declared it. A base type ends the path, the root declares nothing, and a parent whose own
                            // path returns to the type ends it too: parentType() can resolve a type back to itself
                            // (Type.predicateStack), and each step of this traversal is a read. The parent is read through
                            // declaration(), the one traversal, so a parent a frame binds by a relative name (whose own
                            // ?decq answers its binding) is traversed past as well
                            final Type type = declared.asType();
                            final Type parent = type.parentType();
                            if (!type.isBaseType()
                                    && !parent.isRootType()
                                    && null != parent.vid()
                                    && !parent.pathIncludes(type)) decl = declaration(parent);
                        }
                    }
                    return decl; // noobj, never the inst
                })
                .create();
        if (!initialDeclarations.isNoObj())
            initialDeclarations
                    .asRec()
                    .elements()
                    .forEach(kv -> decq.onWrite()
                            .get()
                            .preWrite(kv.first().uriValue().big().addQ(DECQ), kv.second()));
        return decq;
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    private static Obj shortObj(final Obj o, final int currentDepth, final int maxLength, final int maxDepth) {
        if (currentDepth >= maxDepth) return noobj();
        if (o.isStr()) {
            final String valueString = o.toCleanString();
            return str(valueString.substring(0, Math.min(valueString.length(), maxLength)));
        } else if (o.isUri()) {
            final String valueString = o.toCleanString();
            return uri(valueString.substring(0, Math.min(valueString.length(), maxLength)));
        } else if (o.isMono()) {
            return o;
        } else if (o.isRec()) {
            return o.asRec().jvm().entrySet().stream()
                    .map(kv -> rel(kv.getKey(), shortObj(kv.getValue(), currentDepth + 1, maxLength, maxDepth)))
                    .collect(new CommonUtil.RecCollector());
        } else if (o.isLst()) {
            return o.asLst().jvm().stream()
                    .map(e -> shortObj(e, currentDepth + 1, maxLength, maxDepth))
                    .collect(new CommonUtil.LstCollector());
        }
        return o;
    }

    public static int DEFAULT_SHORTQ_MAX_LENGTH = 25;

    public static QProc shortQ() {
        return QProc.Helper.build(SHORTQ_TID, SHORTQ_PATTERN)
                .postRead((vid, obj) -> {
                    final Integer maxLength = vid.q(SHORTQ_PATTERN.toString()).isBlank()
                            ? DEFAULT_SHORTQ_MAX_LENGTH
                            : vid.qValue(SHORTQ_PATTERN.toString(), Integer.class);
                    return QCollection.shortObj(obj, 0, maxLength, 2);
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    public static QProc safeQ() {
        return QProc.Helper.build(SAFEQ_TID, SAFEQ_PATTERN)
                .qlessWrite((vid, obj) -> {
                    LOG.warn(
                            "allow {{b}}%s{{m}}::T{{X}} to be written to {{b}}%s{{X}} [{{g}}Y{{X}}/{{r}}n{{X}}]?",
                            obj.tid().small(), vid);
                    final Obj result = instB(f("stdin"), lst()).apply();
                    if (result.strValue().toLowerCase().startsWith("n")) {
                        LOG.warn("{{r}}denying{{X}} writing to %s", vid);
                        return str("access denied");
                    } else {
                        LOG.warn("{{g}}accepting{{X}} writing to %s", vid);
                        return noobj();
                    }
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    public static final String EMBEDQ_INCR_PATTERN = "_";

    public static QProc embedQ() {
        return QProc.Helper.build(EMBEDQ_TID, EMBEDQ_PATTERN)
                .preRead(vid -> {
                    // Derive embedding URI as a parallel collection:
                    //   drdb:msg/1/0?embedq=abc
                    //   → drdb:embedding/abc/{hash(drdb:msg/1/0)}
                    // The space's route (e.g. drdb:embedding/abc => v:abc)
                    // dispatches to the embedding space.
                    final fURI model = vid.qValue(EMBEDQ_PATTERN, fURI.class);
                    final fURI sourceVid = vid.qLess();
                    final String hash = Integer.toHexString(sourceVid.toString().hashCode());
                    final fURI embedVid = f(sourceVid.scheme() + ":embedding/" + model + "/" + hash);
                    final Obj embedding = Machine.read(embedVid);
                    if (!embedding.isNoObj()) return embedding;
                    // Lazy compute: read source, write to embedding URI.
                    final Obj source = Machine.read(sourceVid);
                    if (source.isNoObj()) return source;
                    return Machine.write(embedVid, source);
                })
                .create();
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    public static final String INCRQ_INCR_PATTERN = "_";

    public static QProc incrQ() {
        final java.util.Map<String, AtomicLong> counters = new java.util.concurrent.ConcurrentHashMap<>();
        return QProc.Helper.build(INCRQ_TID, INCRQ_PATTERN)
                .preWrite((vid, obj) -> {
                    final fURI incrPattern = vid.extend(vid.qValue(INCRQ_PATTERN, fURI.class));
                    // Per-collection counter so each typed collection has its own ID sequence.
                    final StringBuilder prefix = new StringBuilder();
                    final List<String> newPath = new ArrayList<>();
                    for (final String p : incrPattern.path()) {
                        if (p.equals(INCRQ_INCR_PATTERN)) {
                            final AtomicLong counter =
                                    counters.computeIfAbsent(prefix.toString(), k -> new AtomicLong(0));
                            newPath.add(counter.incrementAndGet() + "");
                        } else {
                            if (!prefix.isEmpty()) prefix.append("/");
                            prefix.append(p);
                            newPath.add(p);
                        }
                    }
                    final fURI cleaned = vid.removeQ(INCRQ_PATTERN).path(newPath);
                    // the id is attached by selfVID (anchored), and the entry is written once at it through the
                    // machine, which broadcasts it there: cleaned has no ?incrq, so that write never comes back here. A
                    // write a guard refuses returns its fail (a fail each, when guards refuse it together), and an obj
                    // anchored in place names nothing, since nothing holds the id: ?incrq must never be given back on a
                    // vid (Marko, 2026-12-24: "_?incrq is client -write->space qparam. never the other way around")
                    final Obj anchored = anchored(vid, obj, cleaned);
                    final Obj answer = Machine.write(cleaned, anchored);
                    if (anchored == obj && answer.stream().anyMatch(Obj::isFail))
                        obj.selfVID(null);
                    return answer;
                })
                .create();
    }

    /**
     * THE OBJ AN ?incrq ANSWERS, THE ID IT SECURED ATTACHED BY selfVID (Marko, 2026-12-23: "it is to be attached to the
     * person::[...] typically via selfVID() so as not to cause an infinite recurssion"). It is attached to the obj itself
     * when the obj was given the address written ({@code rec@<x/_?incrq>}), which is then the entry's, as Machine.write
     * re-anchors in place only an obj written at its own vid. It is attached to a copy otherwise: a value written there
     * by {@code ->} (a literal a code writes once per run) is never anchored itself: each write returns a copy of it at
     * its own id. The copy is a clone, as a read's anchored copy is (Space.Helper.anchorPlain), so an element a graph
     * read returns keeps its live view of the element.
     */
    public static Obj anchored(final fURI written, final Obj obj, final fURI id) {
        return (written.equals(obj.vid()) ? obj : obj.clone()).selfVID(id);
    }

    /**
     * The address an id a store generated fills for an ?incrq written at {@code address} (its query removed): the
     * {@code _} slot it ends in, else a new entry below a collection-level address ({@code x?incrq}).
     */
    public static fURI slot(final fURI address, final String id) {
        return (INCRQ_INCR_PATTERN.equals(address.name()) ? address.retract(1) : address).extend(id);
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    public static QProc subQ() {
        // ONE REGISTRY, MANY THREADS: a subscriber adds while every writing thread scans. A copy-on-write list gives
        // each scan a snapshot (a plain list may throw when a subscription is received mid-scan) and makes a registration
        // visible to the next writer's scan.
        final Lst subscriptions = lst(new CopyOnWriteArrayList<>());
        return QProc.Helper.build(SUBQ_TID, SUBQ_PATTERN)
                .obj(f(OBJ), subscriptions)
                .preRead(vid -> {
                    subscriptions.logger().debug("reading: %s", vid.basePath());
                    return lst(subscriptions
                                       .elements()
                                       .filter(e -> vid.basePath()
                                               .bimatches(e.asRec().at(TARGET).uriValue())));
                })
                .preWrite((vid, obj) -> {
                    final Obj subscription;
                    // ?subq=<vid> NAMES ONE SUBSCRIPTION (its sub::T's vid): an unsubscribe that names one removes that
                    // one
                    // only, so a subscriber leaving takes nobody else's with it; a bare ?subq removes every
                    // subscription
                    // whose target the address matches
                    final String named = vid.qValue(SUBQ, String.class);
                    final fURI subID = null == named || named.isEmpty() ? null : f(named);
                    if (obj.isNoObj() || obj.isNone()) {
                        subscription = noobj();
                        final boolean unsubscribed = subscriptions
                                .lstValue()
                                .removeIf(existingSub -> null != subID
                                        ? null != existingSub.vid()
                                        && existingSub.vid().bimatches(subID)
                                        : vid.basePath()
                                        .bimatches(existingSub
                                                           .asRec()
                                                           .at(TARGET)
                                                           .uriValue()));
                        if (unsubscribed) {
                            LOG.status(DEBUG, "unsubscribed from %s", vid.basePath());
                        }
                        return bool(unsubscribed);
                    } else if (obj.tid().basePath().equals(SUBQ_SUB_TID)) {
                        subscription = obj;
                        if (!subscription.asRec().has(TARGET))
                            subscription.asRec().at(TARGET, uri(vid.basePath()), MUTABLE);
                        if (subscriptions.lstValue().stream().noneMatch(subscription::equals)) {
                            subscriptions.lstValue().add(subscription);
                            LOG.status(DEBUG, "subscribed to %s", vid.basePath());
                        }
                    } else {
                        subscription =
                                rec(mutableMap(uri(TARGET), uri(vid.basePath()), uri(CODE), obj), SUBQ_SUB_TID, null);
                        subscriptions.lstValue().add(subscription);
                        LOG.status(DEBUG, "subscribed to %s", vid.basePath());
                    }
                    // LOG.debug("current subscriptions: %s", subscriptions);
                    return subscription;
                })
                // A BROADCAST, NOT A GUARD: it runs once the write has been received (QProc.Layer.write), so a subscriber
                // that registers and then reads finds every write in one place or the other
                .broadcast((vid, obj) -> {
                    // subscriptions.logger().info("qless write to %s", vid.basePath());
                    if (vid.hasQ(SUBQ)) return noobj();
                    // NOTHING ARMED is the common case on a hot source: the broadcast runs on every write to a
                    // source that declares subq at all -- the network now does, so every write in the VM passes
                    // here -- and an empty registry must cost one check, not a stream and a match per write
                    if (subscriptions.isEmpty()) return noobj();
                    publish(
                            subscriptions
                                    .elements()
                                    .filter(e -> vid.basePath()
                                            .bimatches(e.asRec().at(TARGET).uriValue())),
                            vid,
                            obj);
                    return noobj();
                })
                .create();
    }

    /**
     * Whether the space holding {@code vid} declares {@code subq}: only there does a write of {@code ?subq} subscribe
     * and a read of it answer the subscriptions. Anywhere else the {@code ?subq} is refused as a query the space never
     * declared ({@link QProc.Helper#checkQProcs}), so a caller that only publishes where it can asks first.
     *
     * @param vid the address (or pattern) to subscribe at or publish to
     * @return true when the space at {@code vid} declares {@code subq}
     */
    public static boolean subscribable(final fURI vid) {
        final Memory memory = Machine.current().memory();
        return memory.hasSpaceFor(vid) && memory.getSpaceFor(vid).hasQ(SUBQ_PATTERN);
    }

    /**
     * PUBLISH {@code obj} at {@code vid} to each subscription: its code runs on a virtual thread of its own, handed
     * {@code pub::[<vid>, <obj>]}, so a slow subscriber holds up neither the publisher nor another subscriber. The one
     * delivery of {@code ?subq}: a write's broadcast and an analyzer's step both hand their subscriptions this.
     *
     * @param subscriptions the {@code sub::T} recs that match {@code vid}
     * @param vid           the address the publication is about
     * @param obj           what was published there
     */
    public static void publish(final Stream<Obj> subscriptions, final fURI vid, final Obj obj) {
        subscriptions.forEach(s -> {
            s.logger().debug("spawning virtual thread for subscription code: %s", s);
            // A DELIVERY IS THE SUBSCRIBER'S, NOT THE WRITER'S: it runs bound to no evaluation's stdout, so what the
            // subscription prints goes where it always went (the terminal), never into the answer of whoever wrote
            mSystem.Helper.unbound(() -> virtual(s.asRec().at(uri(CODE)))
                    .applyAsync(lst(List.of(vid.basePath().toUri(), obj), SUBQ_PUB_TID, null)));
        });
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    public static QProc lockQ() {
        final Lst locks = lst(new ArrayList<>());
        // the locks held over an address: what a read of ?lockq answers, and what a release answers
        final java.util.function.Function<fURI, Obj> held = vid -> lst(locks.elements()
                                                                               .filter(e -> vid.basePath().test(e.asRec().at(TARGET).uriValue())));
        return QProc.Helper.build(LOCKQ_TID, LOCKQ_PATTERN)
                .obj(f(OBJ), locks)
                // read: list the locks matching the read uri pattern
                .preRead(held::apply)
                // write: ?lockq=lock::[usr=>...,expire=>...] registers; ?lockq=noobj releases
                .preWrite((vid, obj) -> {
                    if (obj.isNoObj() || obj.isNone()) {
                        locks.lstValue()
                                .removeIf(existing -> vid.basePath()
                                        .bimatches(existing.asRec().at(TARGET).uriValue()));
                        locks.logger().info("released lock on %s", vid.basePath());
                        // A RELEASE ANSWERS THE LOCKS STILL HELD (Marko, 2026-11-30). Its first reason, that a noobj
                        // answer was no answer and the layer went on to write noobj at the lock's pattern, deleting
                        // every entry the lock covered, is gone since 2026-12-24 (BaseQ keeps a pre_write's noobj)
                        return held.apply(vid);
                    }
                    final Obj lock = obj.asRec().has(TARGET)
                            ? obj
                            : obj.asRec().at(TARGET, uri(vid.basePath())); // registry copy carries the pattern
                    if (locks.lstValue().stream().noneMatch(lock::equals))
                        locks.lstValue().add(lock);
                    locks.logger()
                            .info(
                                    "locked %s by %s",
                                    vid.basePath(), lock.asRec().at(USR));
                    return obj; // the writer receives exactly what they wrote
                })
                // qless write: every write to the space passes through here — the conflict check.
                // a matching, unexpired lock blocks the write (advisory).  The lock's owner may
                // re-enter (their own lock doesn't block them); until threads carry an `owner`
                // field, currentOwner() resolves to noobj so any non-owner write blocks.
                .qlessWrite((vid, obj) -> {
                    final Obj writer = currentOwner();
                    for (final Obj l : locks.elements().toList()) {
                        if (!l.isRec()) continue;
                        final Rec lock = l.asRec();
                        final Obj target = lock.at(TARGET);
                        final Obj usr = lock.at(USR);
                        if (target.isNoObj() || usr.isNoObj()) continue;
                        if (vid.basePath().test(target.uriValue())
                                && !expired(lock.at(EXPIRE))
                                && !usr.equals(writer)) {
                            return fail(MTronException.of("write blocked: %s is locked by %s", vid.toUri(false), usr));
                        }
                    }
                    return noobj(); // no lock held — let the write proceed
                })
                .create();
    }

    /**
     * Resolve the identity of the writing thread by traversing the thread's {@code source}
     * spine to its root and reading {@code owner}.  Threads do not carry an {@code owner}
     * field yet — once they do, resolve via {@code Memory.ARG_STACK}'s thread rec.  A spine
     * can end at an obj that is not a thread: an analyzer's publication names its analyzer.
     */
    private static Obj currentOwner() {
        return noobj(); // TODO: traversal thread source spine → owner when threads carry it
    }

    /**
     * True if the {@code expire} datetime::T is in the past.  No expiry → never expires.
     * <p>
     * An expiry that cannot be READ does not count as expired: this fails <b>closed</b>. For a lock the
     * dangerous direction is passing the write, because the region is one someone believes is guarded, and a
     * silently unguarded write is neither visible nor recoverable. The liveness cost of failing closed — the
     * region stays locked — is both: the warning below names it, and {@code ?lockq=noobj} releases it. A cache
     * should choose the other way; a lock should not.
     */
    private static boolean expired(final Obj expire) {
        if (expire.isNoObj() || !expire.isUri()) return false; // no expiry — never expires
        try {
            return System.currentTimeMillis() > mathInstSet.datetimeToMillis(expire.asUri());
        } catch (final Exception e) {
            LOG.warn(
                    "{{r}}unreadable{{X}} lock expiry {{b}}%s{{X}} — holding the lock (fail-closed): %s",
                    expire, MTronException.translateMessage(e));
            return false;
        }
    }

    /// //////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    private static Docs internalDocWrap(
            final Obj obj,
            final String domDesc,
            final String rngDesc,
            final Map<Obj, String> argDescription,
            final String description,
            final String... examples) {
        if (obj.isNoObj()) return new Docs("nothing").c(cInt.ZERO()).as();
        final fURI objID = obj.isInst() ? obj.tid() : obj.vid();
        if (null == objID) {
            obj.logger().warn("unable to generate docs for a vid-less obj: %s", obj);
            return new Docs("nothing").c(cInt.ZERO()).as();
        }
        final Docs doc = Docs.doc(obj, domDesc, rngDesc, argDescription, description, examples);
        // objID is an ID, not an address: for an inst it is its tid, which during an ISA's own setup can be generic
        // (`#`) — getSpaceFor THROWS on an uncovered id, and a doc for such an id has nowhere to go anyway
        // THE DOC'S OWNER is the space memory's lookup names for the id — the instruction set holding it when one does:
        // an ISA is not in memory's index, but the lookup weighs the instset's libraries, so its own docq keeps the doc
        // local (a fall-through to the enclosing data space's docq cost 52x per ISA setup, asColdProbeTest)
        final Space objSpace = Machine.current().memory().hasSpaceFor(objID)
                ? Machine.current().memory().getSpaceFor(objID)
                : null;
        if (null == objSpace) return doc;
        final Optional<QProc> docq = docqOf(objSpace);
        if (docq.isEmpty()) {
            if (objSpace.hasVID()) // && !obj.tid().equals(NOOBJ_TID))
                objSpace.logger().warn("no doc query attachment mounted on %s for %s", objSpace, objID);
        } else if (obj.isInst()) {
            docq.get().at(INST).<Space>as().write(objID, doc);
        } else {
            docq.get().at(OBJ).<Space>as().write(objID, doc);
        }
        return doc;
    }

    /**
     * DROP THE DOC docWrap filed for the obj at {@code vid}, on the same direct path, never the access point. A doc holds the obj
     * it documents ({@code obj => <the obj>}), so an obj deleted at its vid is still held for as long as its doc stays.
     */
    public static void docDrop(final fURI vid) {
        if (Machine.current().memory().hasSpaceFor(vid))
            docqOf(Machine.current().memory().getSpaceFor(vid))
                    .ifPresent(docq -> docq.at(OBJ).<Space>as().write(vid, noobj()));
    }

    /**
     * the doc query attached to {@code space}: where docWrap files the docs of the objs that space holds
     */
    private static Optional<QProc> docqOf(final Space space) {
        return space.qs().jvm().stream()
                .filter(q -> q.tid().basePath().equals(DOCQ_TID))
                .map(Obj::<QProc>as)
                .findAny();
    }

    public static Inst docWrap(
            final Inst inst,
            final String domDesc,
            final String rngDesc,
            final Map<Obj, String> argDescription,
            final String description,
            final String... examples) {
        final Inst.Form form = Inst.Form.of(inst);
        final String domPrepend = inst.tid().dom().isGeneric() ? "[generic] " : "";
        final String rngPrepend = inst.tid().rng().isGeneric() ? "[generic] " : "";
        final String descPrepend = form != Inst.Form.standard ? ("[" + form.name() + "] ") : "";
        final String descAppend = form != Inst.Form.standard ? form.description : "";
        internalDocWrap(
                inst,
                domPrepend + domDesc,
                rngPrepend + rngDesc,
                argDescription,
                descPrepend + description + (descAppend.isEmpty() || description.isEmpty() ? "" : "\n") + descAppend,
                examples);
        return inst;
    }

    public static Docs docWrapDocs(
            final Inst inst,
            final String domDesc,
            final String rngDesc,
            final Map<Obj, String> argDescription,
            final String description,
            final String... examples) {
        return internalDocWrap(inst, domDesc, rngDesc, argDescription, description, examples);
    }

    public static Inst docWrap(final Inst inst, final String description, final String... examples) {
        docWrap(
                inst,
                inst.tid().dom().toString(),
                inst.tid().rng().toString(),
                inst.args().isRec()
                        ? inst.args()
                        .asRec()
                        .elements()
                        .map(r -> Tuple.Pair.with(
                                r.first(), r.second().tid().toString()))
                        .collect(Collectors.<Tuple.Pair<Obj, String>, Obj, String>toMap(
                                Tuple.Pair::get0, Tuple.Pair::get1))
                        : inst.args()
                        .asLst()
                        .indexedStream()
                        .map(r -> Tuple.Pair.with(
                                r.first(), r.second().tid().toString()))
                        .collect(Collectors.<Tuple.Pair<Obj, String>, Obj, String>toMap(
                                Tuple.Pair::get0, Tuple.Pair::get1)),
                description,
                examples);
        return inst;
    }

    public static <OBJ extends Obj> OBJ docWrap(final OBJ obj, final String description, final String... examples) {
        if (obj.isType()) return (OBJ) docWrap(obj.asType(), null, null, Map.of(), description, examples);
        internalDocWrap(obj, null, null, null, description, examples);
        return obj;
    }

    public static Type docWrap(
            final Type type,
            final String predicate,
            final String constructor,
            final Map<Obj, String> predicateDescription,
            final String description,
            final String... examples) {
        internalDocWrap(
                type,
                predicate,
                constructor,
                predicateDescription,
                (type.isNominal() ? "[nominal] " : "[structural] ") + description,
                examples);
        return type;
    }

    public static Type docWrap(
            final Type type,
            final Map<Obj, String> predicateDescription,
            final String description,
            final String... examples) {
        internalDocWrap(
                type,
                null,
                null,
                predicateDescription,
                (type.isNominal() ? "[nominal] " : "[structural] ") + description,
                examples);
        return type;
    }

    public static Obj docWrap(
            final Obj value,
            final Map<Obj, String> structuralDescription,
            final String description,
            final String... examples) {
        if (value.isType()) return docWrap((Type) value, structuralDescription, description, examples);
        internalDocWrap(value, null, null, structuralDescription, description, examples);
        return value;
    }

    public static InstSet docWrap(final InstSet instSet, final String description, final String... examples) {
        internalDocWrap(instSet, null, null, null, description, examples);
        return instSet;
    }

    public static class Docs extends MRec {

        public Docs(final Map<Obj, Obj> value, final fURI tid, final fURI vid) {
            super(value, tid, vid);
        }

        public Docs(final Rec docRec) {
            this(docRec.jvm(), docRec.tid(), docRec.vid());
        }

        public Docs(final String description) {
            this(mutableMap(uri(DESC), str(description)), DOCS_TID, null);
        }

        public static Docs empty(final Obj obj) {
            return new Docs(mutableMap(uri(OBJ), obj), DOCS_TID, null);
        }

        public Poly<?, ?> args() {
            return this.at(ARGS).orElse(rec0());
        }

        public String description() {
            return this.at(Tokens.DESC).isNoObj() ? null : this.at(Tokens.DESC).strValue();
        }

        public List<String> examples() {
            return this.at(EXAMPLE).elements().map(QCollection.Docs::renderExample).toList();
        }

        /**
         * An {@code example} slot element rendered for display — a {@code {expr, expected, desc}} rec as
         * {@code expr [-- expected: desc --]}, an absent part dropped; a bare str as it is.
         */
        public static String renderExample(final Obj example) {
            if (!example.isRec())
                return example.strValue();
            final Rec rec = example.asRec();
            final String expr = rec.at("expr").isStr() ? rec.at("expr").strValue() : "";
            final String expected = rec.at("expected").isStr() ? rec.at("expected").strValue() : null;
            final String desc = rec.at("desc").isStr() ? rec.at("desc").strValue() : null;
            final StringBuilder sb = new StringBuilder(expr);
            if (null != expected || null != desc) {
                sb.append(" [-- ");
                if (null != expected)
                    sb.append(expected);
                if (null != desc)
                    sb.append(null == expected ? desc : ": " + desc);
                sb.append(" --]");
            }
            return sb.toString();
        }

        public static Docs doc(final Rec docRec) {
            return docRec instanceof Docs ? (Docs) docRec : new Docs(docRec.jvm(), docRec.tid(), docRec.vid());
        }

        public static Docs doc(final String description) {
            return new Docs(description);
        }

        public static Docs doc(
                final Obj inst,
                final String domDesc,
                final String rngDesc,
                final Map<Obj, String> argDescription,
                final String description,
                final String... examples) {
            final List<Str> ex = Arrays.stream(examples).map(MStr::str).toList();
            return new Docs(
                    mutableMap(
                            uri(OBJ), inst,
                            uri(DOM), null == domDesc || domDesc.isBlank() ? noobj() : str(domDesc),
                            uri(RNG), null == rngDesc || rngDesc.isBlank() ? noobj() : str(rngDesc),
                            uri(ARGS),
                            null == argDescription || argDescription.isEmpty()
                                    ? noobj()
                                    : rec(argDescription.entrySet().stream()
                                                  .map(kv -> rel(kv.getKey(), str(kv.getValue())))),
                            uri(DESC), null == description || description.isBlank() ? noobj() : str(description),
                            uri(EXAMPLE), (ex.isEmpty() ? noobj() : lst((List) ex))),
                    DOCS_TID,
                    null);
        }

        public static Docs doc(final Inst inst) {
            return doc(Machine.read(inst.tid().addQ(DOCQ)).stream()
                               .findFirst()
                               .orElse(NO_DOCS)
                               .asRec());
        }
    }
}
