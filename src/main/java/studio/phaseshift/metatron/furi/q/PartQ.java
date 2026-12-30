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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Addressable;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;

import static studio.phaseshift.metatron.Tokens.REJECT;
import static studio.phaseshift.metatron.furi.q.QCollection.MIMEQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.PARTQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;

/** A part spans [from, to) in the UTF-8 stream. One Latin-1 character represents one byte during the scan. */
public final class PartQ {
    private PartQ() {}

    public record Content(ByteBuffer bytes, MIME.MIMEType mime) {}

    /** A source with direct byte access can read just the requested range. */
    public interface Source {
        Content readBytes(fURI address, long from, long to);
    }

    static Obj read(final Addressable source, final fURI vid) {
        final Obj reject = source instanceof Space space ? Objects.requireNonNullElse(space.atDirect(REJECT), noobj()) : noobj();
        if (source instanceof Source direct) return read(vid, direct, reject);
        return read(vid, (key, start, end) -> readBytes(null == source ? Machine.read(key) : source.read(key), start, end), reject);
    }

    private static Content readBytes(final Obj value, final long start, final long end) {
        if (value.isNoObj()) return null;
        final ByteBuffer bytes;
        if (value.isBytes()) bytes = value.bytesValue().slice();
        else if (value.isStr()) bytes = StandardCharsets.UTF_8.encode(value.strValue());
        else {
            final String bag = Space.Helper.detach(value).stream().map(member -> ObjmtronSerializer.single().write(member).toString())
                    .collect(java.util.stream.Collectors.joining(",", "{", "}"));
            bytes = StandardCharsets.UTF_8.encode(bag);
        }
        bytes.limit((int) Math.min(end, bytes.limit()));
        bytes.position((int) Math.min(start, bytes.limit()));
        return new Content(bytes, null);
    }

    public static Obj read(final fURI vid, final Source source, final Obj reject) {
        final String partq = vid.q(PARTQ_PATTERN).strip();
        final fURI address = vid.removeQ(PARTQ_PATTERN);
        final fURI key = address.removeQ(MIMEQ_PATTERN);
        final Matcher range = BYTES.matcher(partq);
        final boolean slice = range.matches();
        final long start = slice ? Long.parseLong(range.group(1)) : 0;
        final long end = slice ? Long.parseLong(range.group(2)) : Long.MAX_VALUE;
        final Content content = source.readBytes(key, start, end);
        if (null == content) return noobj();
        final MIME.MIMEType inferred = MIME.MIMEType.fromExtension(key.name(), MIME.MIMEType.APPLICATION_MTRON);
        final MIME.MIMEType mime = address.hasQ(MIMEQ_PATTERN)
                ? MIME.MIMEType.of(address.q(MIMEQ_PATTERN)) : Objects.requireNonNullElse(content.mime(), inferred);
        if (null == mime || !(mime.isJson() || mime.isMtron()))
            throw MTronException.of("?partq expects mtron or newline-delimited JSON at %s", address);
        // A partial HTTP response need not repeat the representation's Content-Type.
        final fURI base = !address.hasQ(MIMEQ_PATTERN) && inferred != mime
                ? address.addQ(MIMEQ_PATTERN.toString(), mime.value) : address;
        final boolean json = mime.isJson();
        final String text = StandardCharsets.ISO_8859_1.decode(content.bytes()).toString();
        if (slice) return LazyObjs.lazyObjs(members(text, 0, text.length(), reject, true, json));
        final int close = json ? text.length() : bagClose(text);
        if (0 > close)
            throw MTronException.of("%s holds no bag, so ?partq=%s has no members to cut", address, partq);
        int from = json ? 0 : text.indexOf('{') + 1;
        int to = close;
        if (partq.startsWith("[")) {
            final List<Obj> labels = ObjmtronSerializer.parse(partq).asLst().lstValue();
            final long[] weights = labels.stream().mapToLong(label -> null == label.c().min() ? 1L : label.c().min()).toArray();
            return parts(base, labels.stream().map(label -> label.c(1L)).toList(), cut(text, from, to, json, weights));
        }
        final String[] path = partq.split("/");
        for (int i = 0; i < path.length; i += 2) {
            final int count = Integer.parseInt(path[i].strip());
            if (1 > count)
                throw MTronException.of("a stream is cut in one part or more, never %s: ?partq=%s", count, partq);
            final int[] bounds = cut(text, from, to, json, java.util.stream.LongStream.generate(() -> 1L).limit(count).toArray());
            if (i + 1 == path.length)
                return parts(base, java.util.stream.IntStream.rangeClosed(1, count).mapToObj(label -> (Obj) jnt(label)).toList(), bounds);
            final int label = Integer.parseInt(path[i + 1].strip());
            if (1 > label || label > count)
                throw MTronException.of("a cut in %s parts has no part %s: ?partq=%s", count, label, partq);
            from = bounds[label - 1];
            to = bounds[label];
        }
        return LazyObjs.lazyObjs(members(text, from, to, reject, true, json));
    }

    /**
     * Each label holds a {@code from} instruction for its byte range. Projection returns the instruction.
     * The machine that applies it reads the part.
     */
    private static Obj parts(final fURI address, final List<Obj> labels, final int[] bounds) {
        final Map<Obj, Obj> parts = new LinkedHashMap<>();
        for (int i = 0; i < labels.size(); i++) {
            final fURI part = address.addQ(PARTQ_PATTERN.toString(), bounds[i] + "-" + bounds[i + 1]);
            parts.put(labels.get(i), from_(uri(part)).tryToInst());
        }
        return MRec.rec(parts);
    }

    /**
     * The bounds of a range cut by weights: each cut is received at the first member's start at or past its share of the
     * range's bytes, so a part may be empty where a member is longer than a share.
     */
    private static int[] cut(final String text, final int from, final int to, final boolean json, final long[] weights) {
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
                at = stop(text, at, to, json) + 1;
            bounds[k++] = Math.min(at, to);
        }
        return bounds;
    }

    /** An ordinary mtron read uses the same scanner. Leave other expressions to the serializer. */
    public static Obj bag(final String text, final Obj reject, final java.util.function.Supplier<Obj> fallback) {
        final int close = bagClose(text);
        return close < 0 ? fallback.get()
                : LazyObjs.lazyObjs(members(text, text.indexOf('{') + 1, close, reject, false, false));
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
     * Read mtron members or return JSON lines as typed strings. Each member of a Latin-1 byte view
     * is decoded as UTF-8. A failed read or a member refused by the space yields a caught fail.
     */
    private static Iterator<Obj> members(final String text, final int from, final int to, final Obj reject, final boolean latin, final boolean json) {
        return new Iterator<>() {
            private int at = from;
            private String member = null;

            @Override
            public boolean hasNext() {
                while (null == this.member && this.at < to) {
                    final int stop = stop(text, this.at, to, json);
                    final String line = text.substring(this.at, stop);
                    final int end = json && line.endsWith("\r") ? line.length() - 1 : line.length();
                    final String next = json ? line.substring(0, end) : line.strip();
                    this.at = stop + 1;
                    if (!next.isBlank())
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
                    obj = json ? str(next, WEB_JSON_TID, null) : ObjmtronSerializer.parse(next);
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

    private static int stop(final String text, final int from, final int to, final boolean json) {
        if (!json) return scan(text, from, to);
        final int lf = text.indexOf('\n', from);
        return lf < 0 ? to : Math.min(lf, to);
    }

    private static final java.util.regex.Pattern BYTES = java.util.regex.Pattern.compile("(\\d+)-(\\d+)");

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

}
