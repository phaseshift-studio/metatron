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

package studio.phaseshift.metatron.isa.m.sys.space;

import org.zeroturnaround.exec.ProcessExecutor;
import org.zeroturnaround.exec.stream.LogOutputStream;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.instset.ModuleSource;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.MIMEQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.PARTQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.FS_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class fsSpace extends AbstractSpace<FileSystem> {

    private static final Uri NOOBJ_URI = uri(f(""), URI_TID.zero(), null);

    public static fsSpace of(final FileSystem sjvm, final Rec config, final fURI vid) {
        return new fsSpace(sjvm, config.jvm(), vid);
    }

    private fsSpace(final FileSystem sjvm, final Map<Obj, Obj> jvm, final fURI vid) {
        super(sjvm, jvm, FS_SPACE_TID, vid);
        final Map<Uri, Obj> tempRoutes = new LinkedHashMap<>(this.routes());
        this.at(ROUTE).<Map<Obj, Obj>>jvmAs().clear();
        tempRoutes.entrySet().stream()
                .map(kv -> Map.entry(
                        uri(kv.getKey().toString().replace("~", System.getProperty(USER_HOME))),
                        uri(kv.getValue().toString().replace("~", System.getProperty(USER_HOME)))))
                .forEach(kv -> this.at(ROUTE).<Map<Uri, Obj>>jvmAs().put(kv.getKey(), kv.getValue()));
    }

    /**
     * a file is written in the encoding its ?mimeq names, so the writer takes it beside the key (Space.Helper.key)
     */
    @Override
    protected String[] writerQueries() {
        return new String[]{MIMEQ_PATTERN.toString()};
    }

    public static File staticObjToFile(final Obj obj) {
        try {
            final Space space =
                    Machine.current().memory().getSpaceFor(obj.uriValue().basePath());
            if (space instanceof fsSpace) {
                return new File(space.redirect(obj.uriValue().basePath(), true).toString());
            } else {
                throw MTronException.of("obj not embedded in a %s: %s", FS_SPACE_TID, obj);
            }
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    public static Uri makeFile(final Path path) {
        try {
            if (path.toString().isEmpty()) return NOOBJ_URI;
            return uri(
                    f(path.toString())); // .q("p", PosixFilePermissions.toString(Files.getPosixFilePermissions(path))),
            // path.endsWith("/") ? DIR_TID : FILE_TID, null);
        } /*catch (final NoSuchFileException e) {
              return NOOBJ_URI;
          } */ catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /// ////////////////////////////////////////////////////////////////////////////////////////////////////////////////
    public Obj fileToObj(final File file, final Map<String, String> qMap) {
        try {
            if (file.exists()) {
                if (file.isFile()) {
                    return readFileAsObj(file, qMap).vid(null);
                } else if (file.isDirectory()) {
                    // A directory stores nothing (its value is its subtree, which Space.Helper derives); a
                    // representation query (?mimeq) and a direct caller get its uri, the reference a serializer
                    // renders.
                    return uri(this.redirect(f(file.getPath()), false)); // .asBranch());
                }
            }
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
        return noobj();
    }

    /**
     * Whether these bytes are a well-formed UTF-8 text — the test that decides whether a document can be read as
     * a String at all. Malformed input is reported rather than replaced, since a replacement character is exactly
     * the corruption this guards against.
     */
    private static boolean isUtf8(final byte[] bytes) {
        try {
            StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (final CharacterCodingException e) {
            return false;
        }
    }

    private Obj readFileAsObj(final File file, final Map<String, String> qMap) throws IOException {
        // LOG.info("MIME %s",qMap);
        final MIME.MIMEType mimeType = qMap.containsKey(MIMEQ_PATTERN.toString())
                ? MIME.MIMEType.of(qMap.get(MIMEQ_PATTERN.toString()))
                : MIME.MIMEType.fromProbe(file, MIME.MIMEType.fromExtension(file.getName(), MIME.MIMEType.TEXT_PLAIN));
        // A FILE IN PARTS (?partq) is cut at its members' starts, never read whole to be parsed
        final String partq = qMap.get(PARTQ_PATTERN.toString());
        if (null != partq) {
            if (MIME.MIMEType.APPLICATION_MTRON != mimeType)
                throw MTronException.of("?partq cuts an mtron bag at its members, and %s is %s", file.getPath(), mimeType.value);
            return this.parts(file, partq.strip());
        }
        final FileInputStream fs = new FileInputStream(file);
        byte[] fileBytes = fs.readAllBytes();
        fs.close();
        // final String source = new String(fileBytes, StandardCharsets.UTF_8);
        // final fURI vid = source.startsWith("[-- @<") ? f(source.substring(6, source.indexOf("> --]\n")).trim()) :
        // null;
        LOG.debug("reading %s [mime:%s]", file.getPath(), mimeType.value);
        // Use parse (not eval) to avoid executing potential write-side-effect expressions
        // in the file content (e.g. !* or -> sugar that Machine.write).
        //
        // MIME resolution strategy:
        //
        // 1. Known content TID (HTML, JSON, etc.) → typed string
        //    e.g. html::"<html>...</html>" with predicate validation.
        //    Structural parse (rec::T) is handled by mimeQ postRead.
        //
        // 2. application/x-mtron from query (?mimeq=) → bare string, let mimeQ
        //    postRead handle structural parse with the correct content serializer.
        //
        // 3. application/x-mtron from file extension (.mtron) → parse via
        //    ObjmtronSerializer to produce the native mtron obj.
        //
        // 4. Other serializable MIME types → use the MIME's serializer.
        final boolean fromMimeq = qMap.containsKey(MIMEQ_PATTERN.toString());
        // A document that is not text is bytes — never a String. Decoding binary through UTF-8 and re-encoding it
        // on the way out mangles every non-ASCII byte, so an image reaches the browser as a broken image (a
        // 1337-byte favicon was served as 2231). Two tests, because either one alone leaves a hole: the declared
        // type (an image is not text), and the bytes themselves — an unlisted extension falls back to text/plain
        // (pdf, sqlite, woff2), so the declared type would still feed binary through a String. An explicit
        // ?mimeq= is the client stating the format, so it is honoured either way.
        if (null == mimeType) return bytes(fileBytes);
        if (!mimeType.isText() || (!fromMimeq && !isUtf8(fileBytes))) return bytes(fileBytes);
        if (mimeType == MIME.MIMEType.APPLICATION_MTRON && fromMimeq)
            return str(new String(fileBytes)); // case 2: defer to mimeQ
        if (mimeType.isMtron() && ModuleSource.isModule(f(file.getName())))
            return ModuleSource.readInstaller(f(file.getPath()), new String(fileBytes, StandardCharsets.UTF_8));
        // A FILE WHOSE TOP LEVEL IS A BAG READS AS A STREAM (Marko, 2026-12-17): its members are parsed as they are taken,
        // so a file of a hundred thousand arrows holds the members in hand, and what the space refuses (reject=>…) is a
        // caught fail in its place. Anything else is parsed whole, and a read of it the space refuses fails
        if (MIME.MIMEType.APPLICATION_MTRON == mimeType) {
            final String text = new String(fileBytes, StandardCharsets.UTF_8);
            final Obj reject = this.rejected();
            final int close = bagClose(text);
            if (0 <= close)
                return LazyObjs.lazyObjs(members(text, text.indexOf('{') + 1, close, reject, false));
            // ... tested as written, before it is read: the serializer reads mtron by evaluating it (ObjmtronSerializer.read)
            if (!reject.isNoObj() && ObjmtronSerializer.parse(text).test(reject))
                throw MTronException.of("the space %s refuses %s: it is %s", this.vid(), file.getPath(), reject);
            return mimeType.serializer().inputBytes(fileBytes);
        }
        final fURI contentTid = mimeType.toTid();
        if (null != contentTid) return str(new String(fileBytes), contentTid, /*vid*/ null); // case 1
        if (mimeType.hasSerializer()) return mimeType.serializer().inputBytes(fileBytes); // cases 3 & 4
        return str(new String(fileBytes));
    }

    /**
     * WHAT THE SPACE REFUSES TO READ (Marko, 2026-12-17: {@code reject=>code::T}): a file read whole, or a member of one
     * read as a stream, that tests as the value is refused, so a space of data never runs what it reads (a boot file
     * read here would boot again). What the value is, the user says. None by default.
     */
    private Obj rejected() {
        final Obj reject = this.atDirect(REJECT);
        return null == reject ? noobj() : reject;
    }

    /**
     * Where the bag a text opens with closes: the index of its closing brace when nothing but whitespace follows it,
     * else -1, as the text is no bag, or a bag and more ({@code {1,2}.sum()}).
     */
    private static int bagClose(final String text) {
        int at = 0;
        while (at < text.length() && Character.isWhitespace(text.charAt(at)))
            at++;
        if (at >= text.length() || '{' != text.charAt(at))
            return -1;
        at++;
        while (at < text.length()) {
            final int stop = scan(text, at, text.length());
            if (stop >= text.length())
                return -1;
            if (',' != text.charAt(stop))
                return '}' == text.charAt(stop) && text.substring(stop + 1).isBlank() ? stop : -1;
            at = stop + 1;
        }
        return -1;
    }

    /**
     * The members between two offsets of a bag's text, each parsed as it is taken: a member that does not parse, or
     * that tests as what the space refuses, is a caught fail in its place. A text read as Latin-1, one char a byte, has
     * each member decoded as the UTF-8 it is.
     */
    private static Iterator<Obj> members(final String text, final int from, final int to, final Obj reject, final boolean latin) {
        return new Iterator<>() {
            private int at = from;
            private String member = null;

            @Override
            public boolean hasNext() {
                while (null == this.member && this.at < to) {
                    final int stop = scan(text, this.at, to);
                    final String next = text.substring(this.at, stop).strip();
                    this.at = stop + 1;
                    if (!next.isEmpty())
                        this.member = latin ? new String(next.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8) : next;
                }
                return null != this.member;
            }

            @Override
            public Obj next() {
                if (!this.hasNext())
                    throw new NoSuchElementException("the bag is read");
                final String next = this.member;
                this.member = null;
                final Obj obj;
                try {
                    obj = ObjmtronSerializer.parse(next);
                } catch (final RuntimeException e) {
                    return MFail.fail(e, "unable to read %s", next).caught();
                }
                // the parser answers what does not parse as a fail value
                final Obj failed = obj.stream().filter(Obj::isFail).findFirst().orElse(null);
                if (null != failed)
                    return failed.asFail().caught();
                return reject.isNoObj() || !obj.test(reject) ? obj
                        : MFail.fail("the space refuses %s: it is %s", next, reject).caught();
            }
        };
    }

    private static final java.util.regex.Pattern BYTES = java.util.regex.Pattern.compile("(\\d+)-(\\d+)");

    /**
     * A FILE IN PARTS (Marko, 2026-12-17: ?partq): a .mtron bag cut at its members' starts, so a part holds whole
     * members and every member is in one part. A count cuts it in equal parts labeled 1 to n, a lst by the weights its
     * labels' points state ({@code [{2}//0,//1]}: //0 twice //1's bytes), and a path alternates a cut and the label it
     * takes ({@code 4/3/2/1}: of four the third, of that in two the first). A cut answers a rec of its parts, each label
     * the read of its bytes ({@code *<f?partq=a-b>}, read where it is applied), and a take, or a byte range, answers
     * the members whose text begins there, each parsed as it is taken. Its text is read one char a byte (Latin-1), so an
     * offset is a byte, and a structural char, ASCII, is never part of a member's UTF-8.
     */
    private Obj parts(final File file, final String partq) throws IOException {
        final Obj reject = this.rejected();
        final java.util.regex.Matcher range = BYTES.matcher(partq);
        if (range.matches()) {
            final String text = slice(file, Long.parseLong(range.group(1)), Long.parseLong(range.group(2)));
            return LazyObjs.lazyObjs(members(text, 0, text.length(), reject, true));
        }
        final String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
        final int close = bagClose(text);
        if (0 > close)
            throw MTronException.of("%s holds no bag, so ?partq=%s has no members to cut", file.getPath(), partq);
        int from = text.indexOf('{') + 1;
        int to = close;
        final fURI address = this.redirect(f(file.getPath()), false);
        if (partq.startsWith("[")) {
            final List<Obj> labels = ObjmtronSerializer.parse(partq).asLst().lstValue();
            final long[] weights = labels.stream().mapToLong(label -> null == label.c().min() ? 1L : label.c().min()).toArray();
            return this.parts(address, labels.stream().map(label -> label.c(1L)).toList(), cut(text, from, to, weights));
        }
        final String[] path = partq.split("/");
        for (int i = 0; i < path.length; i += 2) {
            final int count = Integer.parseInt(path[i].strip());
            if (1 > count)
                throw MTronException.of("a file is cut in one part or more, never %s: ?partq=%s", count, partq);
            final int[] bounds = cut(text, from, to, java.util.stream.LongStream.generate(() -> 1L).limit(count).toArray());
            if (i + 1 == path.length)
                return this.parts(address, java.util.stream.IntStream.rangeClosed(1, count).mapToObj(label -> (Obj) jnt(label)).toList(), bounds);
            final int label = Integer.parseInt(path[i + 1].strip());
            if (1 > label || label > count)
                throw MTronException.of("a cut in %s parts has no part %s: ?partq=%s", count, label, partq);
            from = bounds[label - 1];
            to = bounds[label];
        }
        return LazyObjs.lazyObjs(members(text, from, to, reject, true));
    }

    /**
     * the rec of a cut's parts, each label the from of the bytes its part spans (Marko, 2026-12-18: "go with just a *"),
     * so a part is read when its from is applied
     */
    private Obj parts(final fURI address, final List<Obj> labels, final int[] bounds) {
        final Map<Obj, Obj> parts = new LinkedHashMap<>();
        for (int i = 0; i < labels.size(); i++)
            parts.put(labels.get(i), uri(address.addQ(PARTQ_PATTERN.toString(), bounds[i] + "-" + bounds[i + 1])));
        return MRec.rec(parts);
    }

    /**
     * The bounds of a range cut by weights: each cut is received at the first member's start at or past its share of the
     * range's bytes, so a part may be empty where a member is longer than a share.
     */
    private static int[] cut(final String text, final int from, final int to, final long[] weights) {
        final long total = java.util.Arrays.stream(weights).sum();
        if (1 > total || java.util.Arrays.stream(weights).anyMatch(weight -> 0 > weight))
            throw MTronException.of("a part weighs nothing or less: %s", java.util.Arrays.toString(weights));
        final int[] bounds = new int[weights.length + 1];
        bounds[0] = from;
        bounds[weights.length] = to;
        long share = 0;
        int k = 1;
        int at = from;
        while (k < weights.length) {
            share += weights[k - 1];
            final long target = from + (to - from) * share / total;
            while (at < to && at < target)
                at = scan(text, at, to) + 1;
            bounds[k++] = Math.min(at, to);
        }
        return bounds;
    }

    /**
     * the bytes a range spans, one char a byte
     */
    private static String slice(final File file, final long from, final long to) throws IOException {
        try (RandomAccessFile bytes = new RandomAccessFile(file, "r")) {
            final long end = Math.min(to, bytes.length());
            final byte[] range = new byte[(int) Math.max(0L, end - from)];
            bytes.seek(from);
            bytes.readFully(range);
            return new String(range, StandardCharsets.ISO_8859_1);
        }
    }

    /**
     * The index of the first comma or closing bracket at the depth the scan starts at, from {@code from}, else
     * {@code end}: a nested bracket, a quoted string and a {@code [-- --]} comment are passed over whole.
     */
    private static int scan(final String text, final int from, final int end) {
        int depth = 0;
        int at = from;
        while (at < end) {
            final char c = text.charAt(at);
            if ('\'' == c || '"' == c) {
                at = quoted(text, at, end);
            } else if ('[' == c && text.startsWith("--", at + 1)) {
                final int stop = text.indexOf("--]", at + 3);
                at = 0 > stop ? end : stop + 3;
            } else {
                if ('{' == c || '[' == c || '(' == c)
                    depth++;
                else if ('}' == c || ']' == c || ')' == c) {
                    if (0 == depth)
                        return at;
                    depth--;
                } else if (',' == c && 0 == depth)
                    return at;
                at++;
            }
        }
        return end;
    }

    /**
     * the index past the string quoted at {@code at}, its escapes passed over, or past a triple-quoted block
     */
    private static int quoted(final String text, final int at, final int end) {
        if (text.startsWith("\"\"\"", at)) {
            final int stop = text.indexOf("\"\"\"", at + 3);
            return 0 > stop ? end : stop + 3;
        }
        final char quote = text.charAt(at);
        for (int i = at + 1; i < end; i++) {
            final char c = text.charAt(i);
            if ('\\' == c)
                i++;
            else if (quote == c)
                return i + 1;
        }
        return end;
    }

    @Override
    public void close() {
        // do nothing (can't close file system)
    }

    public Obj objToFile(final fURI vid, final Obj obj) {
        MIME.MIMEType mimeType = vid.hasQ(MIMEQ_PATTERN)
                ? MIME.MIMEType.of(vid.q(MIMEQ_PATTERN.toString()))
                : MIME.MIMEType.fromType(obj, MIME.MIMEType.APPLICATION_MTRON);
        // the file is named by the key, a type's bracket and an instruction's signature included (Space.Helper.key)
        final File file = new File(this.redirect(vid.removeQ(MIMEQ_PATTERN), true).toString());
        mimeType = MIME.MIMEType.fromProbe(file, mimeType);
        if (file.isDirectory())
            throw MTronException.of("unable to write obj to an existing directory with same vid: %s", vid);
        LOG.debug("writing %s to %s [mime:%s]", obj, file.getPath(), mimeType.value);
        try {
            if (!file.exists()) {
                // the file's own directory, never its path retracted as a uri, which moves a name's bracket or query
                // onto the directory
                file.getAbsoluteFile().getParentFile().mkdirs();
                file.createNewFile();
            }
            try (final FileOutputStream writer =
                         new FileOutputStream(file, vid.hasQ("append"))) { // TODO: writeq=append/replace?
                // a file holds no vid, at any level (Space.Helper.strip): a vid written into the text would be read
                // back as a construction, which writes itself to that vid
                writer.write(mimeType.toBytes(Space.Helper.strip(obj)));
                writer.flush();
            }
            return obj;
        } catch (final Exception e) {
            throw MTronException.of(e, vid.toString());
        }
    }

    /**
     * ONLY WHAT IS STORED (Marko, 2026-11-19), the filesystem's own way: a file stores its obj, and a directory stores
     * nothing -- its value is its subtree, which Space.Helper derives (a container written at a directory is laid out
     * in it). A pattern traversals the files and directories it reaches, each directory an interior node (noobj) and each
     * file a reference to it ({@link #traversal}), so a {@code +} listing and a directory's subtree name the tree without
     * opening a file. An address inside a stored file (a field of a rec, a slot of a lst) is no file: Space.Helper
     * reads it from the file above it.
     */
    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        return (key) -> {
            if (key.equals(ALL))
                throw MTronException.of("infinite recursive traversals on file system currently prohibited");
            if (key.hasPattern()) return this.traversal(key, false).iterator();
            try {
                // a file is named by its key, which keeps what a write may keep of a name (Space.Helper.key)
                final File file = Path.of(Space.Helper.routeFromSpace(Space.Helper.key(key), this.routes())
                                                  .toString())
                        .toFile();
                if (!file.exists()) return IteratorUtil.of();
                // a directory stores nothing -- except to a representation query (?mimeq), which renders the address
                // itself: the serializer gets the directory's reference (a zip of a directory is its files)
                if (file.isDirectory())
                    return key.hasQ(MIMEQ_PATTERN.toString())
                            ? IteratorUtil.of(IdObj.of(key, this.fileToObj(file, key.qMap())))
                            : IteratorUtil.of();
                // the file is there by its name, and is read only when its value is taken: a write asks only whether
                // something is stored here (Space.Helper.resolveWrite), so writing over a file or deleting it reads it
                // not
                return IteratorUtil.map(IteratorUtil.of(file), stored -> {
                    if (stored.isFile()
                            && stored.canExecute()
                            && !(this.hasQ(MIMEQ_PATTERN) && key.hasQ(MIMEQ_PATTERN.toString()))) {
                        final String engine = checkScriptEvaluation(stored);
                        if (engine != null) {
                            final fURI execTID = this.vid()
                                    .extend("exec")
                                    .extend(stored.getName())
                                    .dom(ALL.maybe())
                                    .rng(ALL_STAR);
                            return IdObj.of(key, instC(execTID, lst(T(ALL.maybeSome())), (lhs, inst) -> {
                                LOG.debug("executing: %s => %s", lhs, inst);
                                return this.executeFile(stored, engine, inst.args());
                            }));
                        }
                    }
                    return IdObj.of(key, this.fileToObj(stored, key.qMap()));
                });
            } catch (final Exception e) {
                throw MTronException.of(e);
            }
        };
    }

    /**
     * the files and directories a pattern reaches, to the depth its wildcards traversal (a {@code +} per level, {@code #}
     * all the way) -- each one the pattern matches (a traversal reaches everything down to its depth): a directory as an
     * interior node (noobj), and a file BY REFERENCE, {@code !*<file>}. A LAZY TREE (Marko, 2026-11-21): the tree is
     * known from the names alone, so a traversal opens no file, and a file is read -- a program in it evaluated -- only when
     * its own key is (a directory read once evaluated every program below it, and reading the web root re-ran the
     * boot helpers in it). A reference is the same data as the obj it reads; only its rendering differs. A pattern
     * WRITE reads the files it reaches, and is received in the slots of each stored poly ({@code unroll}), so a write fills a
     * stored row or column in place.
     */
    private List<IdObj> traversal(final fURI key, final boolean unroll) {
        final fURI keyQless = key.qLess();
        final fURI nodePattern = keyQless.asNode();
        // the directory the traversal starts in: a bracket names the files it matches (fURI.test), never the directory
        final fURI head = Space.Helper.head(nodePattern).polyLess();
        final Path traversalRoot = Path.of(Space.Helper.routeFromSpace(head, this.routes()).toString());
        if (!Files.exists(traversalRoot)) return List.of();
        // Every segment past the literal head takes one level, including a literal after a wildcard.
        final int traversalDepth = keyQless.hasPattern("#") ? Integer.MAX_VALUE : nodePattern.segmentLength() - head.segmentLength();
        try (final Stream<Path> traversal = Files.walk(traversalRoot, traversalDepth)) {
            return traversal.filter(p -> {
                        try {
                            return !p.equals(traversalRoot)
                                    && this.redirect(f(p.toString()), false).test(f("#"));
                        } catch (final Exception e) {
                            LOG.error(e);
                            return false;
                        }
                    })
                    .map(p -> {
                        final fURI routed = Space.Helper.routeToSpace(f(p.toString()), this.routes());
                        // A scheme root accepts both test:x and test:/x. Return the written form the traversal started with.
                        final fURI at = nodePattern.isAbsolute() ? routed.asAbsolute() : routed;
                        final fURI reference = fURI.Helper.literalTagPath(at, true);
                        return IdObj.of(
                                at,
                                p.toFile().isDirectory()
                                        ? noobj()
                                        : unroll
                                        ? this.fileToObj(p.toFile(), key.qMap())
                                        // the reference reads the file as a direct read of it does (a script
                                        // answers its instruction, never its run), in the representation asked
                                        // for
                                        : auto_from_(
                                        key.hasQ(MIMEQ_PATTERN.toString())
                                                ? reference.addQ(
                                                MIMEQ_PATTERN.toString(),
                                                key.q(MIMEQ_PATTERN.toString()))
                                                : reference)
                                        .tryToInst());
                    })
                    .flatMap(id -> Stream.concat(
                            id.furi().test(nodePattern) ? Stream.of(id) : Stream.empty(),
                            unroll && id.obj().isPoly()
                                    ? Space.Helper.unrollPoly(
                                            id.furi(), id.obj().as(), nodePattern.asRelative())
                                    .stream()
                                    : Stream.empty()))
                    .toList();
        } catch (final IOException e) {
            throw MTronException.of(e);
        }
    }

    /**
     * Execute a file with the given engine and arguments.
     * <p>
     * Two modes:
     * <ul>
     *   <li><b>Direct execution</b> — when {@code engine} equals the file's own path.
     *       The file is invoked directly: {@code file arg1 arg2 ...}</li>
     *   <li><b>Script execution</b> — when {@code engine} differs from the file path
     *       (typically resolved from a shebang via {@link #checkScriptEvaluation(File)}).
     *       The engine interprets the script: {@code engine file arg1 arg2 ...}</li>
     * </ul>
     * Each line of stdout is parsed as mtron; parse failures become strings.
     *
     * @param file   the executable or script file
     * @param engine the interpreter path (or the file's own path for direct exec)
     * @param args   the instruction arguments forwarded to the process
     * @return the lines of stdout as objs
     */
    private Obj executeFile(final File file, final String engine, final Poly<?, ?> args) {
        try {
            final boolean isDirectExec = engine.equals(file.getAbsolutePath());
            final List<String> argList = new ArrayList<>();
            argList.add(isDirectExec ? file.getAbsolutePath() : engine);
            if (!isDirectExec) argList.add(file.getAbsolutePath());
            argList.addAll(args.elements().map(Str.Helper::cleanString).toList());
            return objs(new ProcessExecutor()
                                .readOutput(true)
                                .command(argList)
                                .redirectOutput(new LogOutputStream() {
                                    @Override
                                    protected void processLine(final String line) {
                                        // This runs in real-time as the process outputs data
                                        // System.out.println(line);
                                    }
                                })
                                .start()
                                .getFuture()
                                .get()
                                .getOutput()
                                .getLines()
                                .stream()
                                .map(line -> {
                                    // a line of program output is mtron literal only when it parses; the parser
                                    // reports plain text as a fail::T VALUE, not a throw, so test the result
                                    final Obj parsed = ObjmtronSerializer.parse(line);
                                    return parsed.stream().anyMatch(Obj::isFail) ? str(line) : parsed;
                                }));
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /**
     * Determine the execution engine for a file.
     * <p>
     * For files with a shebang ({@code #!}), the shebang line is matched against the
     * space's {@link Tokens#SCRIPT} configuration to resolve the engine path.
     * For executable files without a recognized shebang engine, the file's own
     * absolute path is returned (direct execution mode).
     *
     * @param file the file to inspect
     * @return the engine path, or null if the file is not executable
     */
    private String checkScriptEvaluation(final File file) {
        if (!file.canExecute()) return null;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String firstLine = reader.readLine();
            if (firstLine != null && firstLine.startsWith("#!")) { // shebang denotes script engine
                final String engine = this.at(SCRIPT)
                        .orElse(rec0())
                        .elements()
                        .filter(pair ->
                                        firstLine.contains(pair.first().uriValue().toString()))
                        .map(Rel::second)
                        .map(e -> e.uriValue().toString())
                        .findFirst()
                        .orElse(null);
                if (engine != null) return engine;
            }
        } catch (final IOException e) {
            LOG.warn("error reading script file: %s", file, e);
        }
        // Executable without a recognized shebang engine — execute directly
        return file.getAbsolutePath();
    }

    /**
     * When the exact file for a VID doesn't exist, traversal up to find the nearest
     * parent file, parse it, navigate to the target field with {@code at()},
     * set the value, and write the parent rec back.  This makes field writes
     * (e.g. {@code test:people/1/age >>= 45}) mutate the parent rec file rather
     * than creating orphan child files.
     * <p>
     * Returns the written obj on success, or null if no parent file exists
     * (meaning the caller should create a new file).
     */
    private Obj writeToParentOnField(final File file, final fURI vid, final Obj obj) {
        Path parent = file.toPath().getParent();
        while (parent != null && !Files.exists(parent)) {
            parent = parent.getParent();
        }
        if (parent == null || !Files.exists(parent)) return null;
        final File parentFile = parent.toFile();
        // Parse parent file content
        final Obj parentObj = fileToObj(parentFile, vid.qMap());
        if (parentObj.isNoObj() || !parentObj.isPoly()) return null;
        // Compute the parent VID and the remaining relative path
        final fURI parentVid = Space.Helper.routeToSpace(f(parent.toString()), this.routes());
        final String relative = vid.toString().substring(parentVid.toString().length());
        if (relative.isEmpty()) return null;
        // Navigate into or mutate the parent rec using raw jvm() map access to
        // avoid Poly.MUTABLE → objCheckAndSave → Machine.write (reentrant).
        // Poly.MUTABLE triggers Machine.write on any value with a vid(),
        // which would recreate the stack cycle through resolveWrite.
        final Map<Obj, Obj> jvm = parentObj.asRec().jvm();
        final fURI relativeFuri = f(relative.startsWith("/") ? relative.substring(1) : relative);
        if (parentObj.isRec()) {
            jvm.put(uri(relativeFuri), obj);
            // Replace the old parent file with the merged content.
            // Strip vids on child objs to prevent Router writes on re-read.
            final Rec merged = MRec.rec(jvm, REC_TID, null);
            this.objToFile(
                    vid.hasQ(MIMEQ_PATTERN)
                            ? f(parentFile.getPath()).addQ(MIMEQ_PATTERN.toString(), vid.q(MIMEQ_PATTERN.toString()))
                            : f(parentFile.getPath()),
                    merged);
            return obj;
        }
        return null;
    }

    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        return (pattern, obj) -> {
            if (pattern.hasPattern()) {
                // a pattern write is received at what is stored -- the files and, filling them in place, their slots -- and a
                // delete on every file and directory it matches, each removed whole (deleting the slots of a lst one by
                // one would shrink it under its own indices); a directory holds no value to write otherwise
                this.traversal(pattern, !obj.isNoObj()).stream()
                        .filter(id -> obj.isNoObj() || !id.obj().isNoObj())
                        .forEach(id -> this.write(id.furi(), obj));
            } else {
                // the file is named by the key, a type's bracket and an instruction's signature included
                // (Space.Helper.key)
                final Path path =
                        Paths.get(this.redirect(pattern.removeQ(MIMEQ_PATTERN), true).toString());
                final File file = path.toFile();
                try {
                    if (obj.isNoObj()) {
                        if (file.isDirectory()) CommonUtil.deleteDirectory(file.toPath());
                            // a slot inside a stored poly file (m/2/0 of the row file m/2) is no file of its own:
                            // deleting it deletes nothing, where the filesystem would refuse a path through a file
                        else if (file.exists()) Files.deleteIfExists(file.toPath());
                        return noobj();
                    } else if (!file.exists()) {
                        // File doesn't exist — try merging into a parent rec file
                        final Obj written = writeToParentOnField(file, pattern, obj);
                        if (written != null) return written;
                        // No parent found — create as a new file
                        this.objToFile(
                                pattern.hasQ(MIMEQ_PATTERN)
                                        ? f(path.toString())
                                        .addQ(MIMEQ_PATTERN.toString(), pattern.q(MIMEQ_PATTERN.toString()))
                                        : f(path.toString()),
                                obj);
                    } else if (file.isDirectory()) {
                        // a container written at a directory is laid out in it, an entry per slot (Marko, 2026-11-19:
                        // containers written to a space are laid out in uri space): a rec reads back as itself, a lst
                        // as a rec of its indices. A key with a wildcard is a segment of the data, and a path holding
                        // it would be written as a pattern -- every file it matches -- so such a container is refused
                        if (obj.isPoly()) {
                            final List<Tuple.Pair<fURI, Obj>> slots = obj.<Poly<?, ?>>as()
                                    .indexedStream()
                                    .filter(slot -> null != slot.jvm().get1())
                                    .map(slot -> Tuple.Pair.with(
                                            f(slot.jvm().get0().jvm().toString()),
                                            (Obj) slot.jvm().get1()))
                                    .toList();
                            if (slots.stream().anyMatch(slot -> slot.get0().hasPattern()))
                                throw MTronException.of(
                                        "%s is a directory: a container with a wildcard key cannot be laid out in it: %s",
                                        pattern, obj);
                            slots.forEach(slot -> this.write(pattern.extend(slot.get0()), slot.get1()));
                        }
                    } else {
                        this.objToFile(
                                pattern.hasQ(MIMEQ_PATTERN)
                                        ? f(path.toString())
                                        .addQ(MIMEQ_PATTERN.toString(), pattern.q(MIMEQ_PATTERN.toString()))
                                        : f(path.toString()),
                                obj);
                        /*if (pattern.hasQ("p")) {
                            final Set<PosixFilePermission> currentP = PosixFilePermissions.fromString(Files.getPosixFilePermissions(path).toString());
                            final Set<PosixFilePermission> newP = PosixFilePermissions.fromString(pattern.qValue("p", String.class));
                            if (!currentP.equals(newP))
                                Files.setPosixFilePermissions(file.toPath(), newP);
                        }*/
                    }
                } catch (final Exception e) {
                    throw MTronException.of(e);
                }
            }
            return obj;
        };
    }
}
