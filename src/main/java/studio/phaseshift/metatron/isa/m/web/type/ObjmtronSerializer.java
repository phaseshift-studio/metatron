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

package studio.phaseshift.metatron.isa.m.web.type;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

/**
 * The mtron string serializer: the de facto computer-to-computer format of the language.
 * <p>
 * This class is deliberately <em>not configurable per instance</em> — there is one access point,
 * {@link #single()}, and everything it reads and writes is the one thing: mtron code.  Its one
 * global switch is {@link #SKIP_RECURSION}, which trades the round trip for an answer when a value
 * holds itself (see {@link #beginWrite}).
 * The contract is
 * <ul>
 *   <li><b>every {@code write(obj)} yields legal mtron</b> — complete (no clipping of
 *       recs, lsts, str, bytes or fail messages), unindented, and parseable back to an
 *       equal obj, so a serialized value can travel — a database row, an http body, a
 *       message between spaces — and be read back without loss.  A value that holds itself
 *       has no such text, so it is reported instead of written;</li>
 *   <li><b>every {@code read(data)} is parse-driven</b> — the same parser mtron itself
 *       uses, so what goes out on one machine comes back on any other;</li>
 *   <li>there are <b>no display concerns here</b> — no indentation, no clipping, no
 *       {@code {{link}}} markup, no pager.  Rendering for a person is the job of
 *       {@link ObjmtronUISerializer}; this is what a machine reads.
 * </ul>
 * The static {@code parse}/{@code splitCodeAtEnd}/{@code eval}
 * helpers are the same parsing service, exposed for callers that only need one side.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ObjmtronSerializer extends AbstractObjSerializer<String> {
    private static final String NOOBJ_STRING = "noobj";

    /**
     * The one instance.  This serializer is not configured per-instance: clipping,
     * indentation and links are display features and live in {@link ObjmtronUISerializer},
     * so there is nothing to hold here but the tid and vid.
     */
    private static final ObjmtronSerializer INSTANCE = new ObjmtronSerializer();

    private static final ScopedValue<ObjmtronSerializer> DECLARATION_WRITER = ScopedValue.newInstance();

    /**
     * The canonical instance.
     */
    public static ObjmtronSerializer single() {
        return INSTANCE;
    }

    public ObjmtronSerializer() {
        super(OBJ_MTRON_SERIALIZER_TID, OBJ_MTRON_STRING_SERIALIZER_VID);
    }

    protected ObjmtronSerializer(final fURI vid) {
        super(OBJ_MTRON_SERIALIZER_TID, vid);
    }

    protected ObjmtronSerializer(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
    }

    // ── Identity ─────────────────────────────────────────────────

    @Override
    public fURI vid() {
        return OBJ_MTRON_STRING_SERIALIZER_VID;
    }

    // ── Parsing ──────────────────────────────────────────────────

    /**
     * The obj {@code code} reads as, a value read ({@link mParser#parseValue}): its literals constructed as they are
     * read, as a value that arrives (a file, a body, a page) is. A program the compiler reads ({@link mParser#parse})
     * leaves its literals to the instructions that take them (Marko, 2026-12-26), so reading it runs nothing.
     */
    @SuppressWarnings("unchecked")
    public static <OBJ extends Obj> OBJ parse(final String code) {
        return (OBJ) mParser.parseValue(code);
    }

    public static List<Code> splitCodeAtEnd(final Code code) {
        return mParser.splitCodeAtEnd(code);
    }

    public static Obj eval(final String expression) {
        // 1. Parse the full input — the parser natively handles ; via end() sugar
        final Obj parsed = ObjmtronSerializer.parse(expression);
        if (null == parsed || parsed.isNoObj()) return noobj();
        // 2. Split into independently executable segments at end() boundaries
        final List<Code> segments;
        if (parsed.isCode()) {
            segments = ObjmtronSerializer.splitCodeAtEnd(parsed.asCode());
        } else {
            // Single expression (bare value or single instruction) — wrap as a one-instruction code
            segments = List.of(MCode.of(List.of(parsed.isInst() ? parsed.as() : instB(START_INST_TID, lst(parsed)))));
        }
        if (segments.isEmpty()) return noobj();
        Obj last = noobj();
        for (final Code segment : segments) {
            try {
                // compile-then-run through the one path every other caller shares (Machine.evaluate):
                // a private resolve + SwarmProcessor shortcut here would skip the compiler's rewrite
                // and type stages — and explain()/profile() ARE whole-chain rewrites, so skipping the
                // rewriter left them reading as the identity functions their registered stubs are
                // ("expected /m/rec (got 3)").
                // EACH STATEMENT STARTS FROM NOTHING (Marko, 2026-11-13): ';' answers noobj{0}, so no statement
                // reads the one before it. Handing the last answer on made y -> {3}5; *y read y once per copy, {9}5
                last = segment.apply(noobj());
            } catch (final Exception e) {
                throw MTronException.of(e);
            }
        }
        return last;
    }

    // ── Byte I/O ─────────────────────────────────────────────────

    /**
     * The declaration's source with its absolute addresses.
     */
    public static String declaration(final Obj obj) {
        return ScopedValue.where(DECLARATION_WRITER, INSTANCE).call(() -> INSTANCE.write(obj));
    }

    private boolean writesDeclaration() {
        return DECLARATION_WRITER.isBound() && DECLARATION_WRITER.get() == this;
    }

    public static ByteBuffer declarationBytes(final Obj obj) {
        return ByteBuffer.wrap(declaration(obj).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public ByteBuffer outputBytes(final Obj obj) {
        // An instruction set read in a fresh frame must define its own addresses, even when its
        // authoring frame had a short name for them.
        return obj instanceof InstSet ? declarationBytes(obj) :
                ByteBuffer.wrap(this.write(obj).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) {
        return this.read(new String(bytes.array(), StandardCharsets.UTF_8));
    }

    // ── ID rendering ─────────────────────────────────────────────

    protected String handleIds(final Obj obj, final String objString) {
        final StringBuilder sb = new StringBuilder();
        if (obj.isObjInst()) {
            this.generateInstHead(sb, obj.asInst()).append(objString);
        } else {
            this.handleSpan(this.handleTID(sb, obj, !obj.isObjInst()).append(objString), obj);
        }
        this.handleVID(sb, obj);
        return sb.toString();
    }

    /**
     * A VALUE IS {point}value{span} (Marko, 2026-11-10): handleTID leads a base-typed value with its point, and its span
     * trails it, so {3}5{3} writes as itself and reads back as itself (a named type writes both in its tid).
     */
    protected StringBuilder handleSpan(final StringBuilder sb, final Obj obj) {
        if (!obj.tid().s().isOne() && !obj.tid().hasPoly() && Tokens.BASE_TYPES.contains(obj.tid().basePath()))
            sb.append('{').append(obj.tid().s()).append('}');
        return sb;
    }

    // ── Scalar writers ───────────────────────────────────────────

    @Override
    public String writeBytes(final Bytes bytes) {
        // the full value, always: this output is data, and a truncated byte value is not the byte value
        final StringBuilder sb = new StringBuilder();
        sb.append("0x").append(java.util.HexFormat.of().formatHex(bytes.<Bytes>as().jvm().array()));
        return this.handleIds(bytes, sb.toString());
    }

    @Override
    public String writeNoObj(final NoObj noobj) {
        return NOOBJ_STRING;
    }

    @Override
    public String writeBool(final Bool dool) {
        return handleIds(dool, dool.jvm().toString());
    }

    @Override
    public String writeFail(final Fail fail) {
        final StringBuilder sb = new StringBuilder();
        // Serialization is data-only: it does NOT emit the stack trace.  Emitting
        // here fired the tracer in the middle of toString() — the [ERROR] line was received
        // before the fail text it describes, and a space write (the tracer's own fail
        // registration) happened during what should be a pure read.  The reporting
        // boundary (console result line, headless -e, WS/MCP reply) emits the trace
        // explicitly after the value is written, via MTronException.emitStackTrace.
        // Traversal the cause chain (outermost first, reading right gets to the
        // root) and serialize each level's OWN message as one bracket. A
        // level whose text is already embedded in the level above's message
        // — e.g. the root's "inst apply failure: <detail>" — is not
        // re-emitted as a second bracket; genuinely distinct levels (even
        // two identical "args do not match" levels) each keep their bracket.
        for (final String msg : ObjSerializer.Helper.failLevels(fail))
            // THE MESSAGE IS WRITTEN AS A STR, NOT AS RAW TEXT. A bracket is an OBJ slot in the grammar
            // (m_fail parses [<obj>]...), so a diagnostic — "inst apply failure: a [value] unable to convert
            // uri::T" — written raw was not mtron at all and the frame could not be read back: the fail left the
            // far side addressed and arrived as a parse error, so a round trip whose answer was a fail could never
            // be matched to its trip. As a str it is escaped and quoted, which the grammar already reads, and its
            // value is the message (see m_fail). The UI serializer renders fails itself, so the console's
            // diagnostics are unchanged.
            sb.append("[").append(this.writeStr(str(msg))).append("]");
        return handleIds(fail, sb.toString());
    }

    @Override
    public String writeStr(final Str str) {
        final String string = str.jvm();
        if (null == string) return null;
        // QUOTING CARRIES THE VALUE; escaping is the fallback. A form is safe when the value cannot write its own
        // closing delimiter, so the delimiter is the one the value does NOT hold, and triple quotes — for a value
        // carrying both quote kinds or spanning lines — only when the value cannot close that either (its own `"""`
        // run, or a quote at the very end, which would leave the render unbalanced).
        final boolean hasSingle = string.contains("'");
        final boolean hasDouble = string.contains("\"");
        if ((string.contains("\n") || (hasSingle && hasDouble)) && !string.contains("\"\"\"") && !string.endsWith("\""))
            return handleIds(str, "\"\"\"" + string + "\"\"\"");
        final char quote = hasSingle ? '"' : '\'';
        return handleIds(str, quote + escaped(string, quote) + quote);
    }

    /**
     * The value with the two characters the reader decodes made unambiguous: the delimiter it would close early and
     * the escape character itself. A backslash is left alone unless the next character is one of those (or the value
     * ends on it), so a regex's {@code \s} and a path's {@code C:\temp} keep the written form their author wrote.
     */
    private static String escaped(final String string, final char quote) {
        final StringBuilder sb = new StringBuilder(string.length() + 2);
        for (int i = 0; i < string.length(); i++) {
            final char c = string.charAt(i);
            if ('\\' == c) {
                final char next = i + 1 < string.length() ? string.charAt(i + 1) : 0;
                sb.append('\\');
                if (0 == next || '\\' == next || '\'' == next || '"' == next) sb.append('\\');
            } else {
                if (quote == c) sb.append('\\');
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public String writeInt(final Int jnt) {
        return handleIds(jnt, jnt.jvm().toString());
    }

    @Override
    public String writeReal(final Real real) {
        // lossless: the machine reading this back must get the exact double it wrote
        return handleIds(real, Double.toString(real.jvm()));
    }

    // ── URI writer ───────────────────────────────────────────────

    /**
     * A TYPE'S NAME AS IT IS WRITTEN BEFORE ITS {@code ::T}: a located name is bracketed, as after a location's data a
     * {@code ::T} reads as data (ruling 6) and after a part's label as a machine's (ruling 11), so a type named at a
     * machine's location is written {@code <::mem/person>::T}. Any other name is written as it reads.
     */
    public static String typeName(final fURI name) {
        return !name.hasMachine() ? name.toString() : "<" + name + ">";
    }

    /**
     * Whether a uri VALUE has to be written in the bracketed written form. The decision is the value's alone — never the
     * value-plus-vid text — so a renderer that draws the brackets itself can ask the same question instead of
     * inferring it from a text that already has the vid appended.
     */
    protected static boolean requiresQuoting(final fURI furi) {
        if (furi.isEmpty()) return true;
        final String uriString = furi.toString();
        // a path segment that holds a :: is bracketed: data that holds one (a file name, Data::Dumper.pm) reads bare as
        // a type's ascription, and a later hop's machine part (//0//1::b/x) is bracketed with it, as the check reads
        // text
        boolean colons = false;
        for (int i = 0; !colons && i < furi.path().size(); i++)
            colons = furi.path().get(i).contains("::");
        // A CHARACTER THE BARE READER REFUSES IS READ INSIDE THE BRACKETS (Marko, 2026-12-25): a bare uri reads letters,
        // digits and the bare-uri characters (mParser.bareUriChar), and the brackets any character but a control and the
        // uri's own delimiters, so an en dash is written <Robertson–Seymour_theorem>. Bare, it failed to parse, or read as
        // other mtron: a(b) a call, a;b two statements. A brace or a square bracket is the uri's own syntax (a branch, a
        // coefficient, a poly), weighed by the rules below. A LEADING = IS WRITTEN AS IT STANDS: the reader opens no bracket
        // on = (<= is the typing arrow), so <=> reads as nothing, and a type report's match marker (=) prints bare
        boolean refused = false;
        for (int i = 0, depth = 0; !refused && i < uriString.length(); i++) {
            final char c = uriString.charAt(i);
            if ('{' == c || '[' == c) depth++;
            else if (('}' == c || ']' == c) && 0 < depth) depth--;
            else refused = 0 == depth && !mParser.bareUriChar(c) && !(0 == i && '=' == c);
        }
        final char startChar = uriString.charAt(0);
        return furi.hasTemplates() || furi.hasBranches() ||
                // a value that leads with its span: bare, a leading {n} is the obj coefficient ({2}/a/b is two
                // /a/b), and before a vid it is the point, so only <{2}/a/b> reads back as one uri spanning 2
                !furi.s().isOne() ||
                // a value whose path carries its own point (a sum's point coefficient: /a + /a is </a{2}>): in the notation a value
                // is {point}value{span}, so a bare trailing {n} is a span's place, and the point is written inside the
                // brackets, which delineate the locus of the coefficient (Marko, 2026-11-24). The parser reads a bare
                // uri's trailing brace as its point and a span only after the brackets, so both written forms of the point
                // read back alike, and a uri retyped onto an exact span holds its power instead (MUri.clone)
                !furi.p().isOne() || CommonUtil.isInt(uriString.substring(0, 1)) || uriString.contains(" ") ||
                startChar == 'T' || startChar == '+' || startChar == '#' ||
                // A URI LED BY A SUGAR'S CHARACTER (Marko, 2026-12-25): bare, -ism reads as minus(ism) (-5 as the int),
                // *a as from(a), !a as auto(a) and _ as id(), so it is bracketed, where a leading - reads too
                startChar == '-' || startChar == '*' || startChar == '!' || startChar == '_' ||
                // a bare uri can no longer hold an '@' (it is the vid separator — see mParser), so a value
                // that really carries one is written wrapped, which keeps the postfix unambiguous
                uriString.contains("@") || uriString.contains(".") ||
                // A LOCATION READS BARE FROM ITS ANCHOR (::, ~::, //host::), so one led by a transport (ws://h::a) is
                // bracketed
                (null != furi.scheme() && furi.hasMachine()) || colons || refused ||
                // A URI THAT CARRIES A QUERY (Marko, 2026-12-01): a bare query reads on to the next delimiter, so what
                // follows it is read into its last value, a vid (/a?b=1@t read back as the one uri </a?b=1@t>) and,
                // after a sugar, a chain's dot (*/r/g?hop=0.sum() as the address /r/g?hop=0.sum()), and a vid reads no
                // query at all (mParser.m_vid_postfix). Only the writer brackets: a human types the bare uri
                furi.hasQ() ||
                // the bare word noobj is the stream's zero (noobj{0}), so the uri of a hole, {1}noobj, is <noobj>. A <true>
                // IS A URI, A true A BOOL (Marko, 2026-12-25): the bare reader takes a literal's keyword before any uri,
                // at the head of a longer word too (trueform did not parse), so a uri one leads is bracketed
                uriString.startsWith(NOOBJ_STRING) || uriString.startsWith("true") || uriString.startsWith("false");
    }

    private static String wrapUri(final fURI furi) {
        // the empty uri is <>, and one that counts carries its point inside: <> + <> is <{2}>
        if (furi.isEmpty()) return "<" + furi + ">";
        return requiresQuoting(furi) ? ("<" + furi + ">") : furi.toString();
    }

    @Override
    public String writeUri(final Uri uri) {
        final fURI value = uri.uriValue();
        return handleIds(uri, value.p().isOne() ? wrapUri(value) : "<" + value.valueString() + ">");
    }

    protected String writeAddress(final Uri uri) {
        return handleIds(uri, wrapUri(uri.uriValue()));
    }

    // ── Cycle guard ──────────────────────────────────────────────
    // A writer descends into the values a poly holds, and a poly can reach itself: a mutable rec
    // set to hold itself, two recs that hold each other, a lst whose member is the lst.  The value
    // cannot be written at all, so without a guard the descent runs until the java stack overflows
    // -- an error that names neither the value nor the writer.  Every writer that descends therefore
    // puts the obj it is about to traversal on a per-thread chain and takes it off when done; reaching an
    // obj already on the chain is the cycle, reported with the chain that closed it.

    /**
     * Whether an obj that would close a recursion is LEFT OUT of the write instead of failing it.
     * A rec that holds itself writes as {@code [a=>1]} rather than throwing, a lst drops the member
     * that points back, and the entry that closes the cycle takes its key and comma with it, so the
     * rest of the value is still written.
     * <p>
     * Off by default, because the plain serializer's contract is that what it writes reads back as
     * the equal obj, and a skipped entry does not.  It is for the renderers that must produce an
     * answer for a value no text can carry whole: a console echoing a mutable rec, a log line, a
     * diagnostic.  What the write cannot show is simply absent from it.
     * <p>
     * A REL has no entry to drop — its two sides are the value — so a side that closes a cycle is
     * written as the absent value ({@code noobj}), the one slot a path can end at.
     */
    public static volatile boolean SKIP_RECURSION = Boolean.getBoolean("mtron.serializer.skip-recursion");

    /**
     * The objs this instance is traversing on this thread, outermost first.  It is an instance
     * field, not a static: the UI serializer measures a poly by rendering it through the plain one
     * (see {@code ObjmtronUISerializer#isNested}), and that render is one of its own — not a
     * descent from the poly being drawn, so it must not see the drawer's chain.
     * <p>
     * Created on first use — a serializer is itself an obj, and building one can write it before
     * its own fields are assigned — and assigned once: two threads may meet here on a first render,
     * and a chain must be the same one when the push and the pop of a level are taken.
     */
    private volatile ThreadLocal<ArrayList<Obj>> writes;

    private ArrayList<Obj> chain() {
        ThreadLocal<ArrayList<Obj>> local = this.writes;
        if (null == local) {
            synchronized (this) {
                local = this.writes;
                if (null == local) this.writes = local = ThreadLocal.withInitial(ArrayList::new);
            }
        }
        return local.get();
    }

    /**
     * Put {@code obj} on this thread's chain, answering whether it may be written: {@code false}
     * means it is already there, which is a cycle and never a value that is merely deep.
     */
    protected boolean beginWrite(final Obj obj) {
        final ArrayList<Obj> chain = this.chain();
        for (int i = 0; i < chain.size(); i++)
            if (chain.get(i) == obj) {
                if (SKIP_RECURSION) return false;
                throw MTronException.of("prevented infinite recursion on %s", cycleText(chain, i));
            }
        chain.add(obj);
        return true;
    }

    /**
     * Take the obj written last off this thread's chain: its own values are done, so the next
     * value at this level is a sibling that may hold the same obj again.
     */
    protected void endWrite() {
        final ArrayList<Obj> chain = this.chain();
        chain.remove(chain.size() - 1);
    }

    /**
     * Whether this instance is inside a write on this thread: a value written from within another (a rec's key, a
     * monad's side) is a part of that write, not a write of its own.
     */
    protected boolean isWriting() {
        return !this.chain().isEmpty();
    }

    /**
     * Whether {@code obj} is already being written above this point — the entry a skip leaves out.
     * A member loop asks this BEFORE it writes the key or the separator, so a dropped value takes
     * its whole entry with it and the text stays well formed.
     */
    protected boolean skipped(final Obj obj) {
        if (!SKIP_RECURSION) return false;
        final ArrayList<Obj> chain = this.chain();
        for (int i = 0; i < chain.size(); i++) if (chain.get(i) == obj) return true;
        return false;
    }

    /**
     * The chain from the repeated obj to the last one written, then the repeat — {@code rec::T ->
     * lst::[..] -> rec::T} — named by type and address, never by the writer (which would descend
     * again, mid-failure).
     */
    private static String cycleText(final List<Obj> chain, final int from) {
        final StringBuilder sb = new StringBuilder();
        for (int i = from; i <= chain.size(); i++) {
            if (i > from) sb.append(" -> ");
            final Obj obj = chain.get(i == chain.size() ? from : i);
            sb.append(null == obj.tid() ? obj.getClass().getSimpleName() : obj.tid());
            if (null != obj.vid()) sb.append('@').append(obj.vid());
        }
        return sb.toString();
    }

    // ── Composite writers ────────────────────────────────────────

    @Override
    public String writeLst(final Lst lst) {
        final StringBuilder sb = new StringBuilder();
        this.handleTID(sb, lst, true);
        if (lst.isEmpty()) {
            sb.append("[,]");
        } else {
            if (!this.beginWrite(lst)) return this.writeNoObj(noobj());
            try {
                // the full list, always: this output is data, and a clipped list is not the list
                sb.append("[");
                final int entriesFrom = sb.length();
                lst.jvm().forEach(v -> {
                    // a member that points back is left out, whole (see SKIP_RECURSION)
                    if (this.skipped(v)) return;
                    this.renderValue(sb, v);
                    sb.append(",");
                });
                this.cleanEnding(sb);
                if (sb.length() == entriesFrom)
                    sb.append(','); // every member closed a cycle: the emptiest lst writes [,]
                sb.append("]");
            } finally {
                this.endWrite();
            }
        }
        return this.handleVID(sb, lst).toString();
    }

    @Override
    public String writeRel(final Rel rel) {
        final Obj first = rel.jvm().get0();
        final Obj second = rel.jvm().get1();
        final boolean firstCyclic = this.skipped(first);
        final boolean secondCyclic = this.skipped(second);
        final boolean firstRel = !firstCyclic && first.isRel();
        final boolean secondRel = !secondCyclic && second.isRel();
        // a relation's type, point and vid stand around its parentheses (mParser): a bare a=>b@x is a=>(b@x)
        final boolean relWrap = !rel.tid().equals(REL_TID) || null != rel.vid();
        final StringBuilder sb = new StringBuilder();
        if (!this.beginWrite(rel)) return this.writeNoObj(noobj());
        try {
            if (relWrap) sb.append("(");
            // A REL HAS NO ENTRY TO DROP: when a side closes a cycle it is drawn as the absent
            // value, the one slot a path can end at
            sb.append(firstRel ? "(" : "").append(firstCyclic ? this.writeNoObj(noobj()) : this.write(first))
                    .append(firstRel ? ")" : "");
            sb.append("=>");
            sb.append(secondRel ? "(" : "").append(secondCyclic ? this.writeNoObj(noobj()) : this.write(second))
                    .append(secondRel ? ")" : "");
        } finally {
            this.endWrite();
        }
        if (relWrap) sb.append(")");
        return handleIds(rel, this.cleanEnding(sb).toString());
    }

    protected Map<Obj, Obj> recordFields(final Rec rec) {
        return ObjSerializer.Helper.dataFields(rec);
    }

    @Override
    public String writeRec(final Rec rec) {
        // Keep the enclosing write chain while rendering a nested instruction set as a declaration.
        if (rec instanceof InstSet && !this.writesDeclaration())
            return ScopedValue.where(DECLARATION_WRITER, this).call(() -> this.writeRec(rec));
        final StringBuilder sb = new StringBuilder();
        this.handleTID(sb, rec, true);
        // A BUILT OBJ TRAVELS AS ITS DATA (ObjSerializer.Helper.dataFields): its constructor's Java bodies are left out
        // and derived again where it is received; every other rec is written whole
        final Map<Obj, Obj> fields = this.recordFields(rec);
        if (fields.isEmpty()) {
            sb.append("[=>]");
        } else {
            if (!this.beginWrite(rec)) return this.writeNoObj(noobj());
            try {
                sb.append("[");
                final int entriesFrom = sb.length();
                // every data field, always: this output is data, and a clipped rec is not the rec
                fields.forEach((k, v) -> {
                    // an entry that points back is left out whole — its key, its arrow and its
                    // comma with it — so the fields that remain still read as the value they are
                    if (this.skipped(k) || this.skipped(v)) return;
                    sb.append(this.writeRecKey(k)).append("=>");
                    this.renderRecValue(sb, v);
                    sb.append(",");
                });
                this.cleanEnding(sb);
                if (sb.length() == entriesFrom)
                    sb.append("=>"); // every field closed a cycle: the emptiest rec writes [=>]
                sb.append("]");
            } finally {
                this.endWrite();
            }
        }
        return this.handleVID(sb, rec).toString();
    }

    @Override
    public String writeInst(final Inst inst) {
        return this.generateInst(new StringBuilder(), inst, 0).toString();
    }

    /**
     * Whether a tid's rng side is the default typing — {@code #{*}} ({@code all.maybeSome()}) — or absent. Calls may omit
     * this default. A declaration must retain an explicit range because its body can return several results.
     */
    protected static boolean defaultRng(final fURI tid) {
        return !tid.hasRng() || tid.rng().equals(ALL.maybeSome());
    }

    /**
     * Whether a tid's dom side is the default typing — {@code #{?}} ({@code all.maybe()}) — or is
     * not there at all ({@code xyz?<=A()}).  See {@link #defaultRng(fURI)}.
     */
    protected static boolean defaultDom(final fURI tid) {
        return !tid.hasDom() || tid.dom().equals(ALL.maybe());
    }

    protected StringBuilder generateInstHead(final StringBuilder sb, final Inst inst) {
        return this.generateInstHead(sb, inst, inst.hasf() && !inst.f().isLambda());
    }

    private StringBuilder generateInstHead(final StringBuilder sb, final Inst inst, final boolean declaration) {
        final fURI tid = inst.tid();
        // THE SPAN IS THE INSTRUCTION'S OWN LEADING COEFFICIENT ({m,n}op), and the parser reads it back into the tid's
        // span. basePath() carries no coefficient, so a run written {0,10}op printed as op — every narrowed share a
        // branch lane carries lost its span on the wire, and a re-parse read the whole span again.
        if (!tid.s().isOne()) sb.append("{").append(tid.s().toString()).append("}");
        sb.append(tid.basePath());
        // THE POINT IS THE INSTRUCTION'S TRAILING COEFFICIENT (op{c}), written after the name and before the query, the
        // one place the parser reads it back into the tid's point (op?q{c} is not read as one). basePath() carries no
        // coefficient, so plus{3}(34) printed as plus(34), and every lane law_shard shipped with a point ran unpointed
        // on its peer: 1.plus{3}(34).plus{3}(34) answered {3}69, the lane count, for {9}69 (Marko, 2026-11-23)
        if (null != tid.p() && !tid.p().isOne()) sb.append("{").append(tid.p().toString()).append("}");
        // the typing pair — rng<=dom — is written around its defaults.  The syntax lets either side
        // stand empty (xyz?A<=(), xyz?<=A()) and an empty side means the default typing, so a side
        // that IS the default is left empty rather than written out: writing #{*} or #{?} there
        // says nothing a reader needs AND re-reading it types the instruction explicitly.  A pair
        // default on both sides is not written at all — xyz?<=() reads xyz(), which is what the tid
        // of an untyped instruction carries, so plus(1,2) reads plus(1,2).  The other q params are
        // drawn whenever they are there, and take the '?' when the pair is absent.
        final StringBuilder params = new StringBuilder();
        // An omitted range on a declaration reads back with a single-result range.
        final String rng = defaultRng(tid) && !(declaration && tid.hasRng()) ? "" : tid.rng().isZero() ? "{0}" : tid.rng().toString();
        final String dom = defaultDom(tid) && !(declaration && tid.hasDom()) ? "" : tid.dom().isZero() ? "{0}" : tid.dom().toString();
        if (!rng.isEmpty() || !dom.isEmpty()) params.append(rng).append("<=").append(dom);
        tid.qMap().forEach((key, value) -> {
            if (!key.equals(Tokens.RNG) && !key.equals(Tokens.DOM)) {
                if (!key.equals(ARGS) || inst.args().isNoObj()) {
                    if (!params.isEmpty()) params.append("&");
                    params.append(key);
                    if (null != value && !value.isEmpty()) params.append("=").append(value);
                }
            }
        });
        if (!params.isEmpty()) sb.append("?").append(params);
        return sb;
    }

    public StringBuilder generateInst(final StringBuilder sb, final Inst inst, final int depth) {
        if (inst.isNoObj()) {
            sb.append(this.writeNoObj(noobj()));
            return sb;
        }
        if (!this.beginWrite(inst)) return sb.append(this.writeNoObj(noobj()));
        try {
            return this.generateInstBody(sb, inst, depth);
        } finally {
            this.endWrite();
        }
    }

    /**
     * An instruction's text, without the cycle guard: {@link #generateInst} is its one guarded access point.
     * The UI writer's sugar branch delegates here rather than through the access point, because the
     * instruction it draws is already on the chain and a second push would read as a cycle.
     */
    protected StringBuilder generateInstBody(final StringBuilder sb, final Inst inst, final int depth) {
        // A SUGAR IS ITS INSTRUCTION WITH NO COEFFICIENT: *a, !*a, !@a and !a have no place to write a span or a point,
        // so an instruction carrying either ({2}*a, from{3}(a)) is written canonically, {2}from(a), where the head
        // writes both. Sugared, it read back as the bare instruction (the arrival review of 6e7122f3d, Marko
        // 2026-11-23)
        final boolean sugar =
                null != inst.tid() && inst.tid().s().isOne() && (null == inst.tid().p() || inst.tid().p().isOne());
        if (null == inst.tid()) {
            sb.append("inst");
            this.renderInstArg(sb, depth + 1, inst.arg(0));
        } else if (sugar && inst.tid().basePath().equals(AUTO_FROM_INST_TID)) {
            sb.append("!*");
            this.renderInstArg(sb, depth + 1, inst.arg(0));
        } else if (sugar && inst.tid().basePath().equals(AUTO_AT_INST_TID) && inst.arg(1).isNoObj()) {
            sb.append("!@");
            this.renderInstArg(sb, depth + 1, inst.arg(0));
        } else if (sugar && inst.tid().basePath().equals(AUTO_INST_TID)) {
            sb.append("!");
            this.renderInstArg(sb, depth + 1, inst.arg(0));
        } else if (sugar && inst.tid().basePath().equals(FROM_INST_TID)) {
            sb.append("*");
            // this was a bug in the serializer where coeffiicents for these sugar instructions were being dropped
            // that is not valid as a coefficient within the bounds of the defined coefficient is a legal instruction
            // whose refined coefficients effect the computation from compilation through to evaluation.
            boolean nonStandard = false;
            if (!inst.tid().rng().c().equals(cInt.ONE())) { // TODO: remove when compiler is strict about # rng
                if (!inst.tid().rng().c().equals(cInt.MAYBESOME())) {
                    sb.append("?{").append(inst.tid().rng().c()).append("}").append("<=");
                    nonStandard = true;
                }
            }
            if (!inst.tid().dom().c().equals(cInt.ONE())) { // TODO: remove when compiler is strict about # dom
                if (!inst.tid().dom().c().equals(cInt.MAYBE())) {
                    if (!nonStandard) sb.append("?").append("<=");
                    sb.append("{").append(inst.tid().dom().c()).append("}");
                }
            }
            this.renderInstArg(sb, depth + 1, inst.arg(0));
        } else {
            sb.append(this.handleIds(inst, this.instArguments(inst, depth) +
                    (inst.f() == null || inst.f().isLambda() ? "" : "{" + inst.f() + "}")));
        }
        return this.cleanEnding(sb);
    }

    private String instArguments(final Inst inst, final int depth) {
        final List<Obj> args = Inst.Helper.arguments(inst).filter(o -> !this.skipped(o)).toList();
        final String internal = args.stream().map(o -> {
            final StringBuilder temp = new StringBuilder();
            this.renderInstArg(temp, depth + 1, o);
            final String written = this.cleanEnding(temp).toString();
            // A POSITIONAL REL IS WRITTEN WRAPPED (Marko, 2026-11-27: "if they are a rel::T, the rel::T has
            // to be ( )-wrapped so as not to confuse it as a key => value rec element"). Written bare, the
            // start(a=>b) a cut ships its lhs in read back as a keyed call, so the peer ran on a uri
            return inst.args().isLst() && o.isRel() ? "(" + written + ")" : written;
        }).reduce(",", (a, b) -> a + b + ",");
        return "(" + (args.isEmpty() ? "" : internal.substring(1, internal.length() - 1)) + ")";
    }

    private void writeTypeInstruction(final StringBuilder sb, final Inst inst, final int depth) {
        this.generateInstHead(sb, inst, true).append(this.instArguments(inst, depth)).append('{');
        if (!inst.hasf()) sb.append('?');
        else if (inst.f().isLambda()) sb.append("<j>");
        else this.renderInstArg(sb, depth, (Obj) inst.f().func());
        this.handleVID(sb.append('}'), inst);
    }

    @Override
    public String writeCode(final Code code) {
        // AN EMPTY CODE IS THE UNIT, id() (Marko, 2026-11-24): f⁰, the composition of no instruction, its coefficient
        // the unit's point, as FixPointRewriter.descend writes a member that cancels to nothing. Joined, it wrote
        // nothing at all, and nothing is no obj: an argument read reply(,<0x91cc5da9>), which the peer's parser refused
        if (code.jvm().isEmpty()) return this.write(code.one().c(code.c()));
        if (!this.beginWrite(code)) return this.writeNoObj(noobj());
        try {
            final List<Inst> insts = IteratorUtil.stream(code.insts()).filter(inst -> !this.skipped(inst)).toList();
            // every instruction closed a cycle: the write is the unit, as a code of no instruction is
            if (insts.isEmpty()) return this.write(code.one().c(code.c()));
            return insts.stream().map(this::writeInst).reduce("", (a, b) -> a + "." + b).substring(1);
        } finally {
            this.endWrite();
        }
    }

    @Override
    public String writeObjs(final Objs objs) {
        return this.writeObjs(objs, false);
    }

    /**
     * a bag, and in a rec ({@link #renderRecValue}) a bare rel member in parens: inside {@code [ ]} a bare arrow is a
     * rec's, so {@code [a=>{(b=>c),d}]} holds the rel it writes
     */
    private String writeObjs(final Objs objs, final boolean inRec) {
        // ZERO MEMBERS IS NOOBJ, not an empty bracket pair: MObjs.isNoObj() is jvm.isEmpty(), and the
        // root writer already renders that value as noobj -- so a nested one must agree. It also has no
        // "a,b" remainder to slice: the reduce seed is "", so the old substring(1) threw
        // "Range [1, 0) out of bounds for length 0" for every value that held an empty objs.
        if (objs.isNoObj()) return this.writeNoObj(noobj());
        if (!this.beginWrite(objs)) return this.writeNoObj(noobj());
        try {
            final String internal = IteratorUtil.stream(objs.jvm()).filter(v -> !this.skipped(v))
                    .map(v -> inRec && bareRel(v) ? "(" + this.write(v) + ")" : this.write(v))
                    .reduce("", (a, b) -> a + "," + b);
            // every member closed a cycle: a stream of no member is noobj
            if (internal.isEmpty()) return this.writeNoObj(noobj());
            return "{" + this.cleanEnding(new StringBuilder(internal.substring(1))) + "}";
        } finally {
            this.endWrite();
        }
    }

    @Override
    public String writeType(final Type type) {
        return this.generateType(new StringBuilder(), type, 0).toString();
    }

    @Override
    public String writeMonad(final StatefulMonad monad) {
        if (!this.beginWrite(monad)) return this.writeNoObj(noobj());
        try {
            // a monad is its obj and its inst, with no entry to drop: a side that closes a cycle is
            // drawn as the absent value, as a rel's side is
            return handleIds(monad, "M[" + this.write(this.skipped(monad.obj()) ? noobj() : monad.obj()) + "<=M=>" +
                    this.write(this.skipped(monad.inst()) ? noobj() : monad.inst()));
        } finally {
            this.endWrite();
        }
    }

    // ── Read ─────────────────────────────────────────────────────

    @Override
    public Obj read(final String data) throws MTronException {
        return this.read(data, ignored -> {});
    }

    /** Observe the input of an evaluating reader before its program runs. */
    public Obj read(final String data, final Consumer<Obj> before) {
        try {
            return Machine.evaluate(data, before);
        } catch (final Exception e) {
            try {
                return ObjmtronSerializer.parse(data);
            } catch (final Exception e2) {
                return fail(e2);
            }
        }
    }

    // ── TID / VID rendering helpers ──────────────────────────────

    protected StringBuilder handleTID(final StringBuilder sb, final Obj obj, final boolean hideBaseTID) {
        if (!obj.isFail() && !obj.isCaughtFail() && hideBaseTID && !obj.tid().hasPoly()) {
            if (Tokens.BASE_TYPES.contains(obj.tid())) return sb;
            else if (Tokens.BASE_TYPES.contains(obj.tid().basePath())) {
                // the point, not the count: a span trails the value (handleIds), and c() = s()*p() would fold it in
                if (!obj.tid().p().isOne()) sb.append('{').append(obj.tid().p()).append('}');
                return sb;
            }
        }
        sb.append(this.renderAddress(obj.tid()));
        if (!obj.isObjInst()) sb.append("::");
        return sb;
    }

    protected fURI renderAddress(final fURI address) {
        return !this.writesDeclaration() && Machine.loaded() ? Machine.current().memory().redirect(address, false) :
                address;
    }

    protected StringBuilder handleVID(final StringBuilder sb, final Obj obj) {
        if (!obj.hasVID()) return sb;
        // through writeUri, not wrapUri: this is a uri written into the output, and a renderer tags
        // uris where the serializer writes them.  Going around it left every vid -- and every type
        // named inside a refinement or a collection -- unclickable while plain uri values were fine
        final fURI vid = this.renderAddress(obj.vid());
        return sb.append("@").append(this.writeAddress(vid.toUri()));
    }

    // ── Value rendering ──────────────────────────────────────────

    /**
     * Render one value (a poly or a scalar) into the stream.  Dispatches through the virtual
     * writers, so a subclass — the UI one, chiefly — gets to draw every leaf and branch in its
     * own way.
     */
    protected void renderValue(final StringBuilder sb, final Obj v) {
        if (null == v) {
            sb.append(this.writeNoObj(noobj()));
        } else {
            this.writeClip(sb, v);
        }
    }

    /**
     * A REL IN A REC IS WRITTEN IN PARENS (Marko, 2026-12-19): inside {@code [ ]} a bare arrow is a rec's, so
     * {@code [a=>b=>c]} reads back as {@code [a=>[b=>c]]}, and a plain rel that is a rec's value, or a member of the bag
     * that is one, is written {@code (b=>c)} to read back as the rel it is. A typed or pointed rel is wrapped by
     * {@link #writeRel} already.
     */
    private void renderRecValue(final StringBuilder sb, final Obj v) {
        if (bareRel(v)) {
            this.renderValue(sb.append("("), v);
            sb.append(")");
        } else if (v.isObjs() && v.stream().anyMatch(ObjmtronSerializer::bareRel))
            sb.append(this.writeObjs(v.asObjs(), true));
        else
            this.renderValue(sb, v);
    }

    /**
     * a rec's key: a rel key is read only in parens ({@code [(a=>b)=>c]}), so a bare one is written so
     */
    protected String writeRecKey(final Obj key) {
        return bareRel(key) ? "(" + this.write(key) + ")" : this.write(key);
    }

    /**
     * a rel {@link #writeRel} writes without its own parentheses: untyped, unpointed and unaddressed
     */
    protected static boolean bareRel(final Obj obj) {
        return obj.isRel() && REL_TID.equals(obj.tid()) && !obj.hasVID();
    }

    protected StringBuilder renderInstArg(final StringBuilder sb, final int depth, final Obj arg) {
        if (arg.isRec()) {
            sb.append(this.writeRec(arg.asRec()));
        } else if (arg.isLst()) {
            sb.append(this.writeLst(arg.asLst()));
        } else {
            this.writeClip(sb, arg);
        }
        return sb;
    }

    /**
     * Write a scalar leaf.  The plain form is a straight dispatch to the value's own writer —
     * complete and legal — with the obj's jvm view for whatever has no writer here.
     * Clipping is a display decision and belongs to the UI serializer, which overrides this.
     */
    protected StringBuilder writeClip(final StringBuilder sb, final Obj obj) {
        if (obj.isNoObj()) {
            // the same guard ObjSerializer.write applies at the root: an empty objs IS a noobj
            // (MObjs.isNoObj is jvm.isEmpty()) and must not fall into the objs branch below
            sb.append(this.writeNoObj(noobj()));
        } else if (obj.isRec()) {
            sb.append(this.writeRec(obj.asRec()));
        } else if (obj.isLst()) {
            sb.append(this.writeLst(obj.asLst()));
        } else if (obj.isObjs()) {
            sb.append(this.writeObjs(obj.asObjs()));
        } else if (obj.isInst()) {
            // through the virtual writeInst: a uri or type inside the instruction is written by
            // the serializer, and only a serializer-written uri is one a renderer can tag
            sb.append(this.writeInst(obj.asInst()));
        } else if (obj.isUri()) {
            sb.append(this.writeUri(obj.asUri()));
        } else if (obj.isFail()) {
            sb.append(this.writeFail(obj.asFail()));
        } else if (obj.isType()) {
            sb.append(this.writeType(obj.asType()));
        } else if (obj.isStr()) {
            sb.append(this.writeStr(obj.asStr()));
        } else if (obj.isBytes()) {
            sb.append(this.writeBytes(obj.asBytes()));
        } else if (obj.isBool()) {
            sb.append(this.writeBool(obj.asBool()));
        } else if (obj.isInt()) {
            sb.append(this.writeInt(obj.asInt()));
        } else if (obj.isReal()) {
            sb.append(this.writeReal(obj.asReal()));
        } else if (obj.isRel()) {
            sb.append(this.writeRel(obj.asRel()));
        } else if (obj.isMonad()) {
            sb.append(this.writeMonad(obj.asMonad()));
        } else if (obj.isCode()) {
            sb.append(this.writeCode(obj.asCode()));
        } else {
            // NOTHING RE-ENTERS THE SERIALIZER FROM INSIDE IT. toString() IS this writer: a
            // description that fell back to it started over at depth zero,
            // so the self-reference a type may carry ({@code percent::T} names itself) could recurse
            // for ever and the depth bound could never see it. every kind above is written through
            // its own writer; this last resort does not serialize.
            sb.append(obj.toCleanString());
        }
        return sb;
    }

    // ── String cleaning ──────────────────────────────────────────

    protected StringBuilder cleanEnding(final StringBuilder sb) {
        // EMPTY IS THE NORMAL END OF THE LADDER, not an error. An argument that renders to nothing (a uri whose path
        // begins with a segment the writer declines to print, an instruction with no printable body) reaches here as
        // an empty builder, and `charAt(-1)` turned every such rendering into "Index -1 out of bounds" -- an opaque
        // crash in the PRINTER that masked the real diagnostic, in the compiler, on a path that only ever prints.
        if (sb.isEmpty()) return sb;
        char last = sb.charAt(sb.length() - 1);
        while (sb.length() > 0 && (last == ' ' || last == ',' || last == '\n')) {
            sb.deleteCharAt(sb.length() - 1);
            if (sb.isEmpty()) break;
            last = sb.charAt(sb.length() - 1);
        }
        return sb;
    }

    // ── Type generation ──────────────────────────────────────────

    protected StringBuilder generateType(final StringBuilder sb, final Type type, final int depth) {
        // the type's own name is a uri too, so it is written through writeUri: a renderer tags uris
        // where the serializer writes them, and appending the raw string left every type named in a
        // result (inst::T, union(…), #::T, uri::T) unclickable while the plain uri values beside it
        // were fine
        final fURI name = this.renderAddress(type.tid());
        // a type is {span}type{point}, and before ::T a leading {n} IS the span (mParser.m_type_prefix), so the span
        // is written as that prefix: inside the name it would be bracketed, as a value that leads with its span is
        if (!name.s().isOne()) sb.append('{').append(name.s()).append('}');
        // ... and the point trails the name bare (int{3}::T), where a uri VALUE's own point is bracketed: only a name
        // that brackets for itself (a branch, a #) or carries a query keeps its point inside, the one place the type
        // grammar reads it there (<a/{b,c}{3}>::T parses, <a/{b,c}>{3}::T does not; after a query a trailing {3}
        // would read as the query value's point)
        final fURI unpointed = name.s(cInt.ONE()).p(cInt.ONE());
        // A LOCATED NAME IS BRACKETED, its point inside: after a location's data a ::T reads as data (ruling 6) and
        // after a part's label as a machine's (ruling 11), so a type named at a machine's location is <::mem/person>::T
        if (unpointed.hasMachine()) sb.append(this.handleIds(name.s(cInt.ONE()).toUri(), typeName(name.s(cInt.ONE()))));
        else if (name.p().isOne() || requiresQuoting(unpointed)) sb.append(this.writeAddress(name.s(cInt.ONE()).toUri()));
        else sb.append(this.writeAddress(unpointed.toUri())).append('{').append(name.p()).append('}');
        sb.append("::T");
        // the predicate and the constructor are the only places a type descends into objs, so the
        // guard belongs around them and not around a name that is written as text
        if (type.hasPredicate() || type.hasConstructor() || !type.insts().isEmpty()) {
            // a predicate that closes a cycle leaves the type written by its name alone: there is
            // no entry to drop inside a type, and the name is already on the buffer
            if (!this.beginWrite(type)) return sb;
            try {
                final boolean predicateWritten = type.hasPredicate() &&
                        !(type.isIsaPredicate() && this.skipped(type.isPredicateObj()));
                final boolean constructorWritten = type.hasConstructor() && !this.skipped(type.constructor());
                if (predicateWritten) {
                    if (type.isIsaPredicate()) {
                        if (!this.skipped(type.isPredicateObj())) {
                            sb.append("[?");
                            // renderInstArg, not renderValue: it carries the depth so a nested type's predicate
                            // rec indents one level deeper than its parent (the same hook generateInst already
                            // uses for inst arguments).  Rendered into THIS buffer, not a fresh one, so the
                            // predicate's entries measure the column they actually sit at and line up under
                            // their first entry instead of breaking against column zero.
                            this.renderInstArg(sb, depth, type.isPredicateObj());
                            sb.append("]");
                        }
                    } else {
                        sb.append("[");
                        if (this.writesDeclaration()) this.renderInstArg(sb, depth, type.predicate());
                        else sb.append(type.predicate());
                        sb.append("]");
                    }
                }
                if (constructorWritten) {
                    if (!predicateWritten) sb.append("[]");
                    sb.append("[");
                    final StringBuilder temp = new StringBuilder();
                    this.renderInstArg(temp, depth, type.constructor());
                    this.cleanEnding(temp);
                    sb.append(temp);
                    sb.append("]");
                }
                if (!type.insts().isEmpty()) {
                    if (!constructorWritten) {
                        if (!predicateWritten) sb.append("[]");
                        sb.append("[]");
                    }
                    sb.append("[");
                    for (int i = 0; i < type.insts().size(); i++) {
                        if (i > 0) sb.append(",");
                        this.writeTypeInstruction(sb, type.insts().get(i), depth + 1);
                    }
                    sb.append("]");
                }
            } finally {
                this.endWrite();
            }
        }
        // nothing is written after the ::T but a name: the {n} that once followed it does not parse (mParser.m_type)
        if (type.hasVID() && !type.tid().basePath().equals(type.vid().basePath())) this.handleVID(sb, type);
        return sb;
    }

    // ── Pretty print ─────────────────────────────────────────────
    // legal mtron, laid out for a reader of code: every line is still parseable.

    public StringBuilder prettyPrintCode(final StringBuilder sb, final Obj call, final int depth) {
        if (call.isCode()) {
            for (final Inst inst : call.<Code>as().codeValue()) {
                this.prettyPrintCode(sb, inst, depth);
            }
        } else if (!call.isNoObj() && call.isObjInst()) {
            final Inst inst = call.as();
            sb.append("  ".repeat(depth)).append(this.write(inst)).append("\n");
            if (null != inst.jvm()) {
                Inst.Helper.arguments(inst).forEach(arg -> {
                    if (arg.isObjCall() || arg.isObjs()) {
                        this.prettyPrintCode(sb, arg, depth + 1);
                    }
                });
            }
        } else if (!call.isNoObj() && call.isObjs()) {
            call.stream().forEach(o -> this.prettyPrintCode(sb, o, depth + 1));
        }
        return sb;
    }

    public static String prettyPrintCode(final Call code) {
        final StringBuilder sb = new StringBuilder();
        return ObjmtronSerializer.single().prettyPrintCode(sb, code, 0).toString();
    }
}
