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

/*
 * obj_mtron_serializer — the mtron string format, both directions, over PlatonicObj.
 *
 * A faithful JavaScript port of the Java ObjmtronSerializer (the C2C serializer):
 *
 *   parse(text)  -> a tree of PlatonicObj instances (mtron-obj.js), structurally
 *                   decomposed — no caller ever hand-parses a string, and parse
 *                   never evaluates mtron, dereferences an address, or computes.
 *   write(obj)   -> mtron text such that parse(write(obj)) round-trips to the
 *                   same structure.
 *
 * The spelling matches the Java writer byte-for-byte: base tids elided, a
 * {point}value{span} coefficient layout for base-typed values, `tid::` for a
 * non-base tid, `@vid` outside the uri brackets, real `.0`, `0x` bytes, the
 * rng<=dom typing pair, `{span}name::T[?pred][ctor]@vid` types, and the `*`/`!`/
 * `!*`/`!@` sugar. Every URI — uri values, rec keys, tids, vids — is an fURI,
 * built and spelled by furi.js, never hand-concatenated.
 *
 * ES module. The objs come from ./mtron-obj.js and the addresses from ./furi.js.
 */
import { COEFFICIENT_BODY_RE, fURI, cInt, f, topLevelQuestion } from './furi.js';
import {
    Bool, Bytes, Int, Real, Str, Uri, Lst, Rec, Rel,
    Fail, Type, Inst, Code, Objs, noobj, baseName
} from './mtron-obj.js';

/* the sugar operations' full tids (mirror mInstSet.java) */
const FROM_INST_TID = '/m/inst/from';
const AUTO_INST_TID = '/m/inst/auto';
const AUTO_FROM_INST_TID = '/m/inst/auto_from';
const AUTO_AT_INST_TID = '/m/inst/auto_at';

/* the four code presentations, richest first — the name toggle walks this
   cycle: full (D) → short names (C) → no vids (B) → bare (A) → full … */
const FULL_FORM = Object.freeze({ short: false, query: true, vid: true });
/* THE MACHINE'S X-MTRON (ObjmtronSerializer.single()): the full form with a lambda's body left out
   (generateInstBody), and a built obj written as its data (ObjSerializer.Helper.dataFields), the Java members that
   travel in x-mtron+json left out. The page cannot ask a type for its constructor, so a rec of a type that is no base
   type and holds such members stands for a built one */
const PLAIN_FORM = Object.freeze({ short: false, query: true, vid: true, lambda: false, data: true });
/* THE SPELLING THE MACHINE'S CONSOLE MEASURES A LAYOUT BY (ObjmtronUISerializer.LAYOUT_WRITER): the plain spelling
   with every member of a built obj kept */
const LAYOUT_FORM = Object.freeze({ short: false, query: true, vid: true, lambda: false });
const FORMS = Object.freeze([
    FULL_FORM,
    Object.freeze({ short: true, query: true, vid: true }),
    Object.freeze({ short: true, query: true, vid: false }),
    Object.freeze({ short: true, query: false, vid: false }),
]);
function nextForm(form) {
    for (let i = 0; i < FORMS.length; i++) {
        const f = FORMS[i];
        if (f.short === form.short && f.query === form.query && f.vid === form.vid)
            return FORMS[(i + 1) % FORMS.length];
    }
    return FULL_FORM;
}

const WS = /\s/;
const WORD = /[A-Za-z0-9_]/;

/* AN INSTRUCTION HEAD'S TYPING, as Java's parser reads it (mParser.m_furi_inst_dom_rng). The query leads with
   rng<=dom and either side may stand empty (rng<=, <=dom), an empty side keeping the default typing, so nothing
   is set for it. A side may be a coefficient alone, the unstated type # in that amount ({2}<={3} is #{2}<=#{3},
   {0} the zero type), and a coefficient alone with no arrow, before an & or the args, is the dom (?{*}, ?{5}).
   The fURI pattern reads only the two-sided arrow, Java's as well, so a head is respelled canonical
   (rng=…&dom=…) before f() reads it. The arrow is the query's lead only: one inside a later value
   (?pre=[…a<=b]) or a generic's brackets (/m/lst[/m/real]<=…) is not it. */
function instTyping(head) {
    /* the query opens at the fURI's own top-level ?, never one in a coefficient (x{?}?int<=) */
    const at = topLevelQuestion(head);
    if (at < 0) return head;
    const query = head.slice(at + 1);
    /* the end of a top-level run: the first & (or, with stopAtKey, = or <=) outside brackets */
    const scan = (from, stopAtKey) => {
        let depth = 0;
        for (let i = from; i < query.length; i++) {
            const c = query[i];
            if (c === '[' || c === '{' || c === '(') depth += 1;
            else if (c === ']' || c === '}' || c === ')') depth -= 1;
            else if (depth === 0 && c === '&') return {end: i, arrow: false};
            else if (depth === 0 && stopAtKey && c === '<' && query[i + 1] === '=') return {end: i, arrow: true};
            else if (depth === 0 && stopAtKey && c === '=') return {end: i, arrow: false};
        }
        return {end: query.length, arrow: false};
    };
    const side = (text) => {
        const coefficient = /^\{([^{}]*)\}$/.exec(text);
        if (!coefficient || !COEFFICIENT_BODY_RE.test(coefficient[1])) return text;
        return cInt.of(coefficient[1]).isZero() ? '{0}' : '#' + text;
    };
    const lead = scan(0, true);
    let typing;
    let rest;
    if (lead.arrow) {
        const rng = query.slice(0, lead.end);
        const domEnd = scan(lead.end + 2, false).end;
        const dom = query.slice(lead.end + 2, domEnd);
        typing = [rng && 'rng=' + side(rng), dom && 'dom=' + side(dom)];
        rest = query.slice(domEnd);
    } else {
        const alone = /^\{([^{}]*)\}(?=&|$)/.exec(query);
        if (!alone || !COEFFICIENT_BODY_RE.test(alone[1])) return head;
        typing = ['dom=' + side(alone[0])];
        rest = query.slice(alone[0].length);
    }
    const params = [...typing, rest.replace(/^&/, '')].filter(Boolean);
    return head.slice(0, at) + (params.length ? '?' + params.join('&') : '');
}

/* ---------------------------------------------------------------------------
 * Small scalar spellers (kept from the original obj_mtron_serializer.js)
 * ------------------------------------------------------------------------- */

/* escape a string for its closing delimiter — the two characters the reader
   decodes made unambiguous: the delimiter and the escape character itself. a
   backslash is doubled only before \, ', " or the end, so a regex's \s and a
   path's C:\temp keep their spelling. */
function escaped(string, quote) {
    let out = '';
    for (let i = 0; i < string.length; i++) {
        const c = string[i];
        if (c === '\\') {
            const next = i + 1 < string.length ? string[i + 1] : '';
            out += '\\';
            if (next === '' || next === '\\' || next === "'" || next === '"') out += '\\';
        } else {
            if (c === quote) out += '\\';
            out += c;
        }
    }
    return out;
}

/* the str body: quoting carries the value, escaping is the fallback */
function writeStrBody(string) {
    const s = String(string);
    const hasSingle = s.includes("'");
    const hasDouble = s.includes('"');
    if ((s.includes('\n') || (hasSingle && hasDouble)) &&
            !s.includes('"""') && !s.endsWith('"'))
        return '"""' + s + '"""';
    const q = hasSingle ? '"' : "'";
    return q + escaped(s, q) + q;
}

/* A REAL AS JAVA'S Double.toString WRITES IT: the shortest digits that read back to it, at least two of them, the
   closest such when one would do (Double.MIN_VALUE is 4.9E-324, where the shortest is 5e-324), in decimal from 10^-3
   to 10^7 and in computerized scientific notation outside it; an integral real keeps its .0 */
function real(n) {
    const value = Number(n);
    if (Number.isNaN(value)) return 'NaN';
    if (value === Infinity) return 'Infinity';
    if (value === -Infinity) return '-Infinity';
    if (value === 0) return Object.is(value, -0) ? '-0.0' : '0.0';
    const magnitude = Math.abs(value);
    const [shortest, shortestExponent] = magnitude.toExponential().split('e');
    /* one digit would do: the closest decimal of two digits, its trailing zero dropped */
    const [mantissa, exponentText] = shortest.length === 1
        ? magnitude.toExponential(1).replace(/\.0e/, 'e').split('e') : [shortest, shortestExponent];
    const exponent = Number(exponentText);
    const digits = mantissa.replace('.', '');
    const sign = value < 0 ? '-' : '';
    if (magnitude >= 1e-3 && magnitude < 1e7) {
        if (exponent < 0) return sign + '0.' + '0'.repeat(-exponent - 1) + digits;
        return sign + digits.slice(0, exponent + 1).padEnd(exponent + 1, '0') + '.' + (digits.slice(exponent + 1) || '0');
    }
    return sign + digits[0] + '.' + (digits.slice(1) || '0') + 'E' + exponent;
}

/* AN INT IS ITS NUMBER, AND ITS DIGITS WHEN A NUMBER CANNOT HOLD THEM: past 2^53 a JavaScript number rounds, so the
   int keeps the digits it was spelled with (text), which is what it is written as; arithmetic reads the number */
function intOf(digits, tid = f('int'), vid = null) {
    const written = String(digits).replace(/^\+/, '');
    const int = new Int(parseInt(written, 10), tid, vid);
    if (!Number.isSafeInteger(int.js)) int.text = written;
    return int;
}

/* a forced int */
function int(n) {
    return String(Math.trunc(Number(n)));
}

/* bytes as lowercase hex */
function bytes(v) {
    return '0x' + Array.from(v).map((b) => b.toString(16).padStart(2, '0')).join('');
}

/* ---------------------------------------------------------------------------
 * URI quoting (mirror ObjmtronSerializer.requiresQuoting / wrapUri)
 * ------------------------------------------------------------------------- */

/* a bare uri's own character, Java's mParser.bareUriChar: a letter or digit, tested one UTF-16 unit at a time as
   Character.isLetterOrDigit(char) tests it, or a bare-uri character */
const BARE_URI_CHAR = /^[\p{L}\p{Nd}~/%$!#_+:*-]$/u;

/* whether the text holds a character the bare reader refuses outside its braces and square brackets, the uri's own
   syntax: an en dash, a parenthesis, a semicolon (<Robertson–Seymour_theorem>, which the brackets read). A leading = is
   written as it stands: the reader opens no bracket on = (<= is the typing arrow), so <=> would read as nothing */
function refusesBare(s) {
    let depth = 0;
    for (let i = 0; i < s.length; i++) {
        const c = s[i];
        if (c === '{' || c === '[') depth += 1;
        else if ((c === '}' || c === ']') && depth > 0) depth -= 1;
        else if (depth === 0 && !BARE_URI_CHAR.test(c) && !(i === 0 && c === '=')) return true;
    }
    return false;
}

/* whether a uri VALUE is written bracketed: Java's ObjmtronSerializer.requiresQuoting, rule for rule */
function requiresQuoting(furi) {
    if (furi.isEmpty()) return true;
    const s = furi.toString();
    const start = s[0];
    return furi.hasTemplates() || furi.hasBranches()
        /* a leading span is the obj's coefficient bare, and a point the path carries is a span's place bare */
        || !furi.s().isOne() || !furi.p().isOne()
        || (start >= '0' && start <= '9')
        || s.includes(' ')
        || start === 'T' || start === '+' || start === '#'
        /* a sugar's character leads it: bare, -ism reads as minus(ism), *a as from(a), !a as auto(a) and _ as id() */
        || start === '-' || start === '*' || start === '!' || start === '_'
        || s.includes('@')
        || s.includes('.')
        /* a location reads bare from its anchor (::, ~::, //host::), so one a transport leads (ws://h::a) is bracketed */
        || (furi.scheme() != null && furi.hasMachine())
        /* data holding a :: (Data::Dumper) reads bare as a type's ascription */
        || furi.path().some((segment) => segment.includes('::'))
        /* a character the bare reader refuses is read inside the brackets */
        || refusesBare(s)
        /* a bare query reads on into whatever follows it: a vid, a chain's dot */
        || furi.hasQ()
        /* the bare word noobj is the stream's zero, and a <true> is a uri, a true a bool: Java's reader takes a
           literal's keyword at the head of any word, so a uri one leads is bracketed */
        || /^(noobj|true|false)/.test(s);
}

function wrapUri(furi) {
    if (furi.isEmpty()) return '<' + furi.toString() + '>';
    return requiresQuoting(furi) ? ('<' + furi.toString() + '>') : furi.toString();
}

/* an address as an EXPRESSION names it: always angle-quoted, so the quotes end the uri
   wherever the expression goes on (`*<a/b>>>format`, `<a/b?docq>.…`), which wrapUri's
   bare spelling cannot promise. takes an fURI, or its spelling with or without quotes. */
function angleQuoted(address) {
    const text = String(address).trim();
    return text.charAt(0) === '<' && text.charAt(text.length - 1) === '>' ? text : '<' + text + '>';
}

/* the read of an address: *<a/b> */
function deref(address) {
    return '*' + angleQuoted(address);
}

/* ---------------------------------------------------------------------------
 * TID / VID rendering
 * ------------------------------------------------------------------------- */

function handleTID(obj, hideBaseTID) {
    let s = '';
    const tid = obj.tid;
    if (!obj.isFail() && hideBaseTID && tid != null && !tid.hasPoly() && baseName(tid) != null) {
        /* a base tid is elided; its point leads the value */
        if (!tid.p().isOne()) s += '{' + tid.p().toString() + '}';
        return s;
    }
    if (tid != null) s += tid.toString();
    if (!obj.isInst()) s += '::';
    return s;
}

function handleVID(obj, form) {
    if ((form && !form.vid) || obj.vid == null) return '';
    return '@' + wrapUri(obj.vid);
}

function handleIds(obj, objString) {
    let s = '';
    if (obj.isInst()) {
        s += generateInstHead(obj);
        s += objString;
    } else {
        s += handleTID(obj, true);
        s += objString;
        /* a base-typed value trails its span */
        if (obj.tid != null && !obj.tid.s().isOne() && !obj.tid.hasPoly() && baseName(obj.tid) != null)
            s += '{' + obj.tid.s().toString() + '}';
    }
    s += handleVID(obj);
    return s;
}

/* ---------------------------------------------------------------------------
 * Writers
 * ------------------------------------------------------------------------- */

function writeBool(obj) { return handleIds(obj, obj.js ? 'true' : 'false'); }
function writeInt(obj) { return handleIds(obj, obj.text != null ? obj.text : String(obj.js)); }
function writeReal(obj) { return handleIds(obj, real(obj.js)); }
function writeBytes(obj) { return handleIds(obj, bytes(obj.js)); }
function writeStr(obj) { return handleIds(obj, writeStrBody(String(obj.js))); }
function writeUri(obj) { return handleIds(obj, wrapUri(obj.js)); }

function writeFail(obj) {
    let body = '';
    let cur = obj;
    while (cur != null) {
        body += '[' + writeStrBody(cur.js == null ? '' : String(cur.js)) + ']';
        cur = cur.cause;
    }
    return handleIds(obj, body);
}

function writeLst(obj, form) {
    let s = handleTID(obj, true);
    if (obj.js.length === 0) s += '[,]';
    else s += '[' + obj.js.map((v) => write(v, form)).join(',') + ']';
    return s + handleVID(obj);
}

/* A BUILT REC KEY, one no text was read for. A js rec keys its entries by fURI, so it cannot tell an optional field
   (Java's {?}host, the key's own coefficient) from a uri carrying that span (Java's <{?}host>): a built key's span is
   written bare, the optional field a js caller means; a read key is written as it was read (writeRecKey) */
function wrapKey(key) {
    if (key.isEmpty() || key.s().isOne()) return wrapUri(key);
    const spanless = key.s(cInt.ONE());
    return requiresQuoting(spanless) ? wrapUri(key) : '{' + key.s().toString() + '}' + spanless.toString();
}

/* A REC KEY AS IT WAS READ: its fURI could not say which key it was (a str key 'a', an instruction, a type pattern,
   a uri carrying its own span <{2}/a/b>, text the uri grammar cannot read), so the rec that read it keeps its
   spelling (Reader.record). Written in a shorter form, that spelling is read and written in the form, as a value
   is; a key with no spelling was built */
function writeRecKey(key, writtenKeys, form) {
    const written = writtenKeys ? writtenKeys.get(key) : undefined;
    if (written === undefined) return wrapKey(key);
    if (!form || (!form.short && form.query && form.vid)) return written;
    try {
        return writeCodeForm(written, form);
    } catch (unreadable) {
        return written;
    }
}

/* A MEMBER A CONSTRUCTOR DERIVES (ObjSerializer.Helper.isJava): an instruction that holds a lambda, in its body or in
   an instruction or code among its arguments (Inst.containsJavaFunction), or a rec of only such */
function isJava(obj) {
    if (obj.isInst() && !obj.isNoObj()) {
        const args = obj.args();
        return obj.isLambda() || (args != null && args.isLst()
            && args.js.some((arg) => (arg.isInst() || arg.isCode()) && arg.insts().some(isJava)));
    }
    return obj.isRec() && obj.js.size > 0 && [...obj.js.values()].every(isJava);
}

/* a key as the reader reads one (key()): its text as a uri, or as its one segment where the uri grammar cannot read it */
function keyOf(text) {
    try {
        return f(text);
    } catch (unreadable) {
        return f().path([text]);
    }
}

function writeRec(obj, form) {
    form = form || FULL_FORM;
    let s = handleTID(obj, true);
    /* a built obj is its data in the machine's x-mtron (PLAIN_FORM) */
    const built = form.data && obj.tid != null && baseName(obj.tid) == null;
    const entries = [...obj.js.entries()].filter(([, v]) => !(built && isJava(v)));
    if (entries.length === 0) s += '[=>]';
    else s += '[' + entries.map(([k, v]) => writeRecKey(k, obj.writtenKeys, form) + '=>' + writeRecValue(v, form)).join(',') + ']';
    return s + handleVID(obj);
}

/* A REL IN A REC IS WRITTEN IN PARENS (ObjmtronSerializer.renderRecValue, Marko 2026-12-19): inside [ ] a bare arrow is
   a rec's, so [a=>b=>c] reads back as [a=>[b=>c]], and a plain rel that is a rec's value, or a member of the bag that
   is one, is written (b=>c) to read back as the rel it is */
function writeRecValue(v, form) {
    if (bareRel(v)) return '(' + write(v, form) + ')';
    if (v.isObjs() && v.js.some(bareRel)) return '{' + v.js.map((m) => bareRel(m) ? '(' + write(m, form) + ')' : write(m, form)).join(',') + '}';
    return write(v, form);
}

/* a rel writeRel writes without its own parentheses: untyped, unpointed and unaddressed */
function bareRel(obj) {
    return obj.isRel() && obj.tid != null && obj.tid.toString() === 'rel' && obj.vid == null;
}

function writeRel(obj, form) {
    const relWrap = !(obj.tid != null && obj.tid.toString() === 'rel');
    const first = obj.js[0];
    const second = obj.js[1];
    const firstRel = first.isRel();
    const secondRel = second.isRel();
    let body = '';
    if (relWrap) body += '(';
    if (firstRel) body += '(';
    body += write(first, form);
    if (firstRel) body += ')';
    body += '=>';
    if (secondRel) body += '(';
    body += write(second, form);
    if (secondRel) body += ')';
    if (relWrap) body += ')';
    return handleIds(obj, body);
}

function writeObjs(obj, form) {
    if (obj.js.length === 0) return 'noobj';
    return '{' + obj.js.map((v) => write(v, form)).join(',') + '}';
}

function writeCode(obj, form) {
    form = form || FULL_FORM;
    /* a parsed code keeps its own text; a built one (sdk/mfluent.js) is its instructions */
    if (!form.short && form.query && form.vid && form.lambda !== false && typeof obj.js === 'string') return obj.js;
    return obj.insts().map((i) => writeInst(i, form)).join('.');
}

/* the instruction head: {span}name{point}?rng<=dom&params */
function defaultRng(tid) { return !tid.hasRng() || tid.rng().equals(fURI.ALL.maybeSome()); }
function defaultDom(tid) { return !tid.hasDom() || tid.dom().equals(fURI.ALL.maybe()); }

/* the head; an instruction a type declares writes the dom it carries, default or not (generateInstHead's declaration) */
function generateInstHead(inst, form, declaration) {
    form = form || FULL_FORM;
    let s = '';
    const tid = inst.tid;
    if (!tid.s().isOne()) s += '{' + tid.s().toString() + '}';
    s += form.short ? tid.name() : tid.basePath().toString();
    /* the point trails the name, before the query, the one place the parser reads it back (Java's generateInstHead:
       plus{3}(34) printed as plus(34) ran unpointed) */
    if (!tid.p().isOne()) s += '{' + tid.p().toString() + '}';
    if (!form.query) return s;
    let params = '';
    const rng = defaultRng(tid) ? '' : (tid.rng().isZero() ? '{0}' : (form.short ? tid.rng().name() : tid.rng().toString()));
    const dom = defaultDom(tid) && !(declaration && tid.hasDom()) ? ''
        : (tid.dom().isZero() ? '{0}' : (form.short ? tid.dom().name() : tid.dom().toString()));
    if (rng !== '' || dom !== '') params += rng + '<=' + dom;
    for (const [k, v] of tid.qMap()) {
        if (k === 'rng' || k === 'dom') continue;
        if (k === 'args' && !inst.args().isNoObj()) continue;
        if (params !== '') params += '&';
        params += k;
        if (v != null && v !== '') params += '=' + v;
    }
    if (params !== '') s += '?' + params;
    return s;
}

function renderInstArg(arg, form) {
    if (arg.isRec()) return writeRec(arg, form);
    if (arg.isLst()) return writeLst(arg, form);
    return write(arg, form);
}

/* THE TYPING A POINTER CARRIES A COEFFICIENT IN (ObjmtronSerializer.generateInstBody's *): *?{2}<={3}x, where *x
   carries none */
function fromTyping(tid) {
    const rng = tid.rng().c();
    const dom = tid.dom().c();
    const typed = !rng.isOne() && !rng.equals(cInt.MAYBESOME());
    let s = typed ? '?{' + rng.toString() + '}<=' : '';
    if (!dom.isOne() && !dom.equals(cInt.MAYBE())) s += (typed ? '' : '?<=') + '{' + dom.toString() + '}';
    return s;
}

/* the parenthesized arguments: a positional rel is wrapped, as Java's generateInstBody wraps it (bare, start(a=>b) reads
   back as a named arg) */
function instArguments(inst, form) {
    const a = inst.args();
    let body = '(';
    if (a != null && a.isLst()) body += a.js.map((v) => v.isRel() ? '(' + write(v, form) + ')' : write(v, form)).join(',');
    else if (a != null && a.isRec())
        body += [...a.js.entries()].map(([k, v]) => writeRecKey(k, a.writtenKeys, form) + '=>' + write(v, form)).join(',');
    return body + ')';
}

/* AN INSTRUCTION A TYPE DECLARES (ObjmtronSerializer.writeTypeInstruction): its head and arguments, then its body, ? for
   none and <j> for a lambda */
function writeTypeInstruction(inst, form) {
    const body = inst.f() == null ? '?' : inst.isLambda() ? '<j>' : renderInstArg(inst.f(), form);
    return generateInstHead(inst, form, true) + instArguments(inst, form) + '{' + body + '}' + handleVID(inst, form);
}

function writeInst(inst, form) {
    form = form || FULL_FORM;
    const bp = inst.name() ? inst.name().toString() : '';
    /* A SUGAR IS ITS INSTRUCTION WITH NO COEFFICIENT (ObjmtronSerializer.generateInstBody): *a, !*a, !@a and !a have no
       place for a span or a point, so one that carries either is written canonically, {2}/m/inst/auto_from(a) */
    if (inst.tid != null && inst.tid.s().isOne() && inst.tid.p().isOne()) {
        if (bp === FROM_INST_TID) return '*' + fromTyping(inst.tid) + renderInstArg(inst.arg(0), form);
        if (bp === AUTO_FROM_INST_TID) return '!*' + renderInstArg(inst.arg(0), form);
        if (bp === AUTO_AT_INST_TID && inst.arg(1).isNoObj()) return '!@' + renderInstArg(inst.arg(0), form);
        if (bp === AUTO_INST_TID) return '!' + renderInstArg(inst.arg(0), form);
    }

    let body = instArguments(inst, form);
    if (inst.f() != null && !(form.lambda === false && inst.isLambda())) body += '{' + write(inst.f(), form) + '}';
    return generateInstHead(inst, form) + body + handleVID(inst, form);
}

function writeType(type, form) {
    const name = type.tid;
    let s = '';
    /* a type is {span}type{point}, as Java writes one: the span is the prefix, a located name is bracketed with its
       point inside (<::mem/person>::T, ::T after a location reads as its data), and any other name's point trails
       it bare (int{3}::T) unless the name brackets for itself (<a/{b,c}{3}>::T) */
    if (!name.s().isOne()) s += '{' + name.s().toString() + '}';
    const spanless = name.s(cInt.ONE());
    const unpointed = spanless.p(cInt.ONE());
    if (unpointed.hasMachine()) s += '<' + spanless.toString() + '>';
    else if (spanless.p().isOne() || requiresQuoting(unpointed)) s += wrapUri(spanless);
    else s += wrapUri(unpointed) + '{' + spanless.p().toString() + '}';
    s += '::T';
    if (type.hasPredicate()) {
        if (type.isIsaPredicate()) {
            s += '[?' + renderInstArg(type.isPredicateObj(), form) + ']';
        } else {
            s += '[' + write(type.predicate(), form) + ']';
        }
    }
    if (type.hasConstructor()) {
        if (!type.hasPredicate()) s += '[]';
        s += '[' + renderInstArg(type.ctor(), form) + ']';
    }
    if (type.declaredInsts().length) {
        if (!type.hasConstructor()) s += (type.hasPredicate() ? '' : '[]') + '[]';
        s += '[' + type.declaredInsts().map((inst) => writeTypeInstruction(inst, form)).join(',') + ']';
    }
    if (type.hasVID()) {
        if (type.vid.basePath().toString() === 'type' && !type.vid.c().isOne())
            s += '{' + type.vid.c().toString() + '}';
        else if (type.tid.basePath().toString() !== type.vid.basePath().toString())
            s += handleVID(type);
    }
    return s;
}

function write(obj, form) {
    form = form || FULL_FORM;
    if (obj == null || obj.isNoObj()) return 'noobj';
    if (obj.isInst()) return writeInst(obj, form);
    if (obj.isType()) return writeType(obj, form);
    if (obj.isCode()) return writeCode(obj, form);
    if (obj.isObjs()) return writeObjs(obj, form);
    if (obj.isRec()) return writeRec(obj, form);
    if (obj.isLst()) return writeLst(obj, form);
    if (obj.isRel()) return writeRel(obj, form);
    if (obj.isUri()) return writeUri(obj);
    if (obj.isFail()) return writeFail(obj);
    if (obj.isStr()) return writeStr(obj);
    if (obj.isBytes()) return writeBytes(obj);
    if (obj.isBool()) return writeBool(obj);
    if (obj.isInt()) return writeInt(obj);
    if (obj.isReal()) return writeReal(obj);
    return String(obj.js);
}

/* an obj as plain JS: a uri is its spelling, a rec an object keyed by its keys' spellings,
   a lst an array, a rel a pair, noobj null; a code, an inst or a type is its mtron text.
   the page config and the panels' projections are read this way; a browsed obj stays
   a PlatonicObj. */
function plain(obj) {
    if (obj == null) return undefined;
    if (typeof obj !== 'object') return obj;
    if (obj.isNoObj()) return null;
    if (obj.isUri()) return obj.js.toString();
    if (obj.isStr() || obj.isInt() || obj.isReal() || obj.isBool() || obj.isBytes() || obj.isFail()) return obj.js;
    /* a lst is its members, and so is a stream (an objs is a lst), as application/json writes one */
    if (obj.isLst()) return obj.js.map(plain);
    if (obj.isRel()) return [plain(obj.js[0]), plain(obj.js[1])];
    if (obj.isRec()) return Object.fromEntries([...obj.js].map(([k, v]) => [k.toString(), plain(v)]));
    return write(obj);
}

/* ---------------------------------------------------------------------------
 * Reader
 * ------------------------------------------------------------------------- */

/* where the comment opening at `start` ends (exclusive), or -1 when none opens there — the java reader's commentEnd: a
   [-- comment ends after its --] or at the end of its line, a [== comment after its first ==], and a source header
   ([== | [k=>v] | ==]) at the | ==] its quoted strings leave standing */
function commentEnd(text, start) {
    if (text.startsWith('[--', start)) {
        const close = text.indexOf('--]', start + 3);
        const newline = text.indexOf('\n', start + 3);
        const lineEnd = newline < 0 ? text.length : newline;
        return close >= 0 && close < lineEnd ? close + 3 : lineEnd;
    }
    if (!text.startsWith('[==', start)) return -1;
    let marker = start + 3;
    while (marker < text.length && WS.test(text[marker])) marker += 1;
    if (text[marker] === '|') {
        const end = headerEnd(text, marker + 1);
        if (end >= 0) return end;
    }
    const close = text.indexOf('==]', start + 3);
    return close < 0 ? -1 : close + 3;
}

/* a source header's end, its contents uninterpreted: a closing | ==] counts only outside its quoted strings */
function headerEnd(text, start) {
    let quote = null;
    for (let i = start; i < text.length; i++) {
        const c = text[i];
        if (quote !== null) {
            if (c === '\\') i += 1;
            else if (c === quote) quote = null;
        } else if (text.startsWith('"""', i)) {
            const end = text.indexOf('"""', i + 3);
            if (end < 0) return -1;
            i = end + 2;
        } else if (c === "'" || c === '"') {
            quote = c;
        } else if (text.startsWith('==]', i)) {
            return -1;
        } else if (c === '|') {
            let end = i + 1;
            while (end < text.length && WS.test(text[end])) end += 1;
            if (text.startsWith('==]', end)) return end + 3;
        }
    }
    return -1;
}

class Reader {
    constructor(text) {
        this.text = String(text == null ? '' : text);
        this.i = 0;
    }

    /* a reading that cannot go on (named error, not fail: fail() below reads a fail::[…] obj,
       and while both were named fail the reader's own checks never threw) */
    error(message) { throw new Error(message + ' at ' + this.i); }

    /* whitespace and comments, which the java reader deletes before it parses (mParser.commentRegions): an answer that
       printed leads with a source header, [== | [std:out=>'3'] | ==] 1, and a reader that kept it read trailing input */
    skip() {
        for (;;) {
            while (this.i < this.text.length && WS.test(this.text[this.i])) this.i += 1;
            const end = commentEnd(this.text, this.i);
            if (end < 0) return;
            this.i = end;
        }
    }
    peek() { return this.text[this.i]; }
    peekAt(k) { return this.text[this.i + k]; }
    startsWith(token) { return this.text.startsWith(token, this.i); }
    eof() { return this.i >= this.text.length; }

    read() {
        const v = this.value();
        this.skip();
        if (!this.eof()) this.error('trailing input');
        return v;
    }

    /* the first top-level `::` (the type/value separator), or -1 */
    findColonColon() {
        let depth = 0;
        for (let i = this.i; i < this.text.length; i++) {
            const c = this.text[i];
            if (c === "'" || c === '"') { i = this.skipString(i) - 1; continue; }
            if (c === '<' && this.text[i + 1] !== '=') { const e = this.text.indexOf('>', i + 1); i = e < 0 ? i : e; continue; }
            if (c === '[' || c === '(' || c === '{') { depth += 1; continue; }
            if (c === ']' || c === ')' || c === '}') {
                if (depth === 0) return -1;   /* closed the value's own bracket — no top-level :: here */
                depth -= 1;
                continue;
            }
            if (depth === 0 && c === ',') return -1;   /* element separator — stop, don't scan the next element */
            /* a type's name holds no chain step and no sugar: a `::` after a `.`, a `*` or a `!` is code's (the
               location in move(::a::).*~::net), never a type's ascription */
            if (depth === 0 && (c === '.' || c === '*' || c === '!')) return -1;
            /* nor a rel's arrow: the `::` after a => is its rhs's (*a=>b::T) */
            if (depth === 0 && c === '=' && this.text[i + 1] === '>') return -1;
            if (depth === 0 && c === ':' && this.text[i + 1] === ':') return i;
        }
        return -1;
    }

    skipString(i) {
        const q = this.text[i];
        if (q === '"' && this.text.startsWith('"""', i)) {
            const e = this.text.indexOf('"""', i + 3);
            return e < 0 ? this.text.length : e + 3;
        }
        i += 1;
        while (i < this.text.length) {
            if (this.text[i] === '\\') { i += 2; continue; }
            if (this.text[i] === q) return i + 1;
            i += 1;
        }
        return i;
    }

    /* a value its tid ascribes (tid::core [@vid]), or a type (tid::T); null when no :: leads the token */
    ascribed() {
        const cc = this.findColonColon();
        if (cc < 0) return null;
        const tidText = this.text.slice(this.i, cc).trim();
        /* A VALUE THAT STARTS AT A MACHINE ANCHOR IS A LOCATION, never a type ascription, which always puts a name
           before its :: (docs/design/furi-location-data.md §12): ::, ~:: and a host's //h:: lead one, and the
           machine writes them bare (vid=>::, vid=>~::net); the bare token reads it whole */
        if (tidText === '' || tidText === '~' || tidText.startsWith('//')) return null;
        this.i = cc + 2;
        this.skip();
        const tid = f(tidText);
        if (this.peek() === 'T' && !WORD.test(this.peekAt(1) || '')) {
            return this.type(tid);
        }
        if (tid.name() === 'fail') {
            return this.fail(tid);
        }
        let obj = this.core();
        obj.tid = tid;
        this.skip();
        if (this.peek() === '@') { this.i += 1; obj.vid = f(this.vid()); }
        return obj;
    }

    /* a full value: [tid ::] core [@vid], with base-typed point/span, or a type,
       or a rel chain */
    /* A CHAIN IN A REC IS A WALK OF RECS (mParser rec_value_parser, Marko 2026-12-19): inside [ ] an arrow is a rec's,
       so a value written as a bare chain is recs of one key each, [a=>b=>c=>d] is [a=>[b=>[c=>d]]], and so is a bare
       arrow in a value's bag, [marko=>{josh=>lop}] is [marko=>[josh=>lop]]; parentheses make a rel, [a=>(b=>c)], as
       a=>b=>c and (a=>b=>c) outside a rec are the rel a=>(b=>c) */
    value(inRec = false) {
        this.skip();
        const head = this.i;
        const ascribed = this.ascribed();
        if (ascribed) return ascribed;

        /* a leading {point} before a base-typed value (not an objs) */
        let point = null;
        if (this.peek() === '{') {
            const save = this.i;
            const c = this.coefficient();
            if (c != null) {
                this.skip();
                const n = this.peek();
                if (n === undefined || n === ',' || n === '}' || n === '=') this.i = save;
                else point = c;
            } else {
                this.i = save;
            }
        }

        let obj = this.core(inRec);
        if (point != null) {
            /* for an instruction the leading {n} is its span; for a value it is the point */
            if (obj.isInst()) obj.tid = obj.tid.s(point);
            else obj.tid = obj.tid.p(point);
        }

        /* a rel: lhs => rhs */
        this.skip();
        if (this.peek() === '=' && this.peekAt(1) === '>') {
            const written = this.text.slice(head, this.i).trim();
            this.i += 2;
            if (!inRec) return new Rel([obj, this.value()], f('rel'), null);
            const key = obj.isStr() ? keyOf(obj.js) : keyOf(written);
            const rec = new Rec(new Map([[key, this.value(true)]]), f('rec'), null);
            rec.writtenKeys = new Map([[key, written]]);
            return rec;
        }

        /* a trailing {span} */
        this.skip();
        if (this.peek() === '{') {
            const c = this.coefficient();
            if (c != null) obj.tid = obj.tid.s(c);
        }

        this.skip();
        if (this.peek() === '@') { this.i += 1; obj.vid = f(this.vid()); }
        return obj;
    }

    /* the bare value (no tid/vid wrapper) */
    core(inRec = false) {
        this.skip();
        const c = this.peek();
        if (c === undefined) this.error('value expected');
        if (c === "'" || c === '"') return this.string();
        if (c === '<') return new Uri(this.bracketedUri(), f('uri'), null);
        if (c === '[') return this.bracket();
        if (c === '{') return this.objs(inRec);
        if (c === '(') return this.parenthesized();
        if (c === '-' || c === '+' || c === '.' || (c >= '0' && c <= '9')) return this.number();
        if (c === '*' || c === '!') return this.sugar();
        if (this.startsWith('true') && !WORD.test(this.peekAt(4) || '')) { this.i += 4; return new Bool(true, f('bool'), null); }
        if (this.startsWith('false') && !WORD.test(this.peekAt(5) || '')) { this.i += 5; return new Bool(false, f('bool'), null); }
        if (this.startsWith('noobj') && !WORD.test(this.peekAt(5) || '')) { this.i += 5; return noobj; }

        /* a bare symbol/path: an inst, a code chain, or a uri (which may carry a
           query, a poly, or a {point} — all read back by f()). A QUERY ARG CARRIES
           QUOTED TEXT AND POLYS (`?reject=['rm','git']`), so the token scan steps over
           strings and balances brackets — to stop at the `,` or `]` INSIDE an arg is
           to end the token mid-uri and close the caller's rec one bracket early. `(`
           still ends the token: that is how an inst call is detected. */
        const start = this.i;
        let j = this.i;
        let brace = 0;
        let square = 0;
        while (j < this.text.length) {
            const ch = this.text[j];
            if (ch === "'" || ch === '"') {
                if (ch === '"' && this.text.startsWith('"""', j)) {
                    const end = this.text.indexOf('"""', j + 3);
                    j = end < 0 ? j + 3 : end + 3;
                    continue;
                }
                j += 1;
                while (j < this.text.length) {
                    const q = this.text[j];
                    j += 1;
                    if (q === '\\') { j += 1; continue; }
                    if (q === ch) break;
                }
                continue;
            }
            if (ch === '[') { square += 1; j += 1; continue; }
            if (ch === ']') { if (square === 0) break; square -= 1; j += 1; continue; }
            if (ch === '{') { brace += 1; j += 1; continue; }
            if (ch === '}') { if (brace === 0) break; brace -= 1; j += 1; continue; }
            /* a bare uri holds no @: it is the vid separator, so a uri that carries one is written <user@mail> */
            if (brace === 0 && square === 0 &&
                    (WS.test(ch) || ch === '(' || ch === '.' || ch === ',' || ch === ')' || ch === '@' ||
                    (ch === '=' && this.text[j + 1] === '>'))) break;
            if (ch === '<' && this.text[j + 1] !== '=') { const e = this.text.indexOf('>', j + 1); j = e < 0 ? j + 1 : e + 1; continue; }
            j += 1;
        }
        const token = this.text.slice(start, j).trim();
        this.i = j;
        if (this.peek() === '(' || this.peek() === '.') {
            this.i = start;
            return this.instOrCode();
        }
        if (!token) this.error('value expected');
        return new Uri(f(token), f('uri'), null);
    }

    /* the {n} coefficient before a value (or a type name) */
    coefficient() {
        if (this.peek() !== '{') return null;
        const end = this.text.indexOf('}', this.i + 1);
        if (end < 0) return null;
        const body = this.text.slice(this.i + 1, end);
        if (!COEFFICIENT_BODY_RE.test(body)) return null;
        let c;
        try { c = cInt.of(body); } catch (e) { return null; }
        this.i = end + 1;
        return c;
    }

    /* a uri value: <...> or a bare path token */
    bracketedUri() {
        this.i += 1;
        const end = this.text.indexOf('>', this.i);
        if (end < 0) this.error('unterminated uri');
        const text = this.text.slice(this.i, end);
        this.i = end + 1;
        return f(text);
    }

    /* a vid token after `@`: a bracketed uri or a bare token */
    vid() {
        this.skip();
        if (this.peek() === '<') return this.bracketedUri().toString();
        const start = this.i;
        while (this.i < this.text.length && !WS.test(this.text[this.i]) && !',]})\'\"'.includes(this.text[this.i]))
            this.i += 1;
        return this.text.slice(start, this.i);
    }

    number() {
        const m = /^[+-]?(?:0x[0-9a-fA-F]+|(?:\d+\.\d*|\.\d+|\d+)(?:[eE][+-]?\d+)?)/.exec(this.text.slice(this.i));
        if (!m) this.error('bad number');
        const raw = m[0];
        this.i += raw.length;
        if (/^[+-]?0x/.test(raw)) {
            const hex = raw.replace(/^[+-]?0x/, '');
            if (hex.length % 2 !== 0) this.error('odd hex byte count');
            return new Bytes(Uint8Array.from(hex.match(/../g).map((p) => parseInt(p, 16))), f('bytes'), null);
        }
        if (/[.eE]/.test(raw)) return new Real(Number(raw), f('real'), null);
        return intOf(raw);
    }

    string() {
        const q = this.peek();
        if (q === '"' && this.startsWith('"""')) {
            this.i += 3;
            const end = this.text.indexOf('"""', this.i);
            if (end < 0) this.error('unterminated triple string');
            const text = this.text.slice(this.i, end);
            this.i = end + 3;
            return new Str(text, f('str'), null);
        }
        this.i += 1;
        let out = '';
        while (this.i < this.text.length) {
            const c = this.text[this.i];
            this.i += 1;
            if (c === '\\') {
                /* THE ESCAPES JAVA'S mParser DECODES (unescape): \\, \' and \" alone, the three the writer makes. Any
                   other \x is the two characters it is written as, so a regex's \s and a path's C:\temp are read as
                   written, and a line break is the character itself, as Java's reader takes it */
                const esc = this.text[this.i];
                this.i += 1;
                out += esc === '\\' || esc === "'" || esc === '"' ? esc : '\\' + esc;
            } else if (c === q) {
                return new Str(out, f('str'), null);
            } else {
                out += c;
            }
        }
        this.error('unterminated string');
    }

    /* [ … ] — a lst or a rec */
    bracket() {
        this.i += 1;
        this.skip();
        if (this.peek() === ']') { this.i += 1; return new Lst([], f('lst'), null); }
        if (this.startsWith('=>')) {
            this.i += 2;
            this.skip();
            if (this.peek() !== ']') this.error('] expected after =>');
            this.i += 1;
            return new Rec(new Map(), f('rec'), null);
        }
        if (this.peek() === ',' && this.text[this.i + 1] === ']') { this.i += 2; return new Lst([], f('lst'), null); }
        return this.pairAhead() ? this.record() : this.list();
    }

    pairAhead() {
        let i = this.i;
        let depth = 0;
        let quote = null;
        for (; i < this.text.length; i++) {
            const c = this.text[i];
            if (quote) {
                if (c === '\\') { i += 1; continue; }
                if (c === quote) quote = null;
                continue;
            }
            if (c === "'" || c === '"') {
                if (c === '"' && this.text.startsWith('"""', i)) {
                    const end = this.text.indexOf('"""', i + 3);
                    if (end < 0) return false;
                    i = end + 2;
                    continue;
                }
                quote = c;
                continue;
            }
            if (c === '<' && this.text[i + 1] !== '=') { const end = this.text.indexOf('>', i + 1); if (end < 0) return false; i = end; continue; }
            if (c === '[' || c === '(' || c === '{') { depth += 1; continue; }
            if (c === ']' || c === ')' || c === '}') { if (depth === 0) return false; depth -= 1; continue; }
            if (depth !== 0) continue;
            if (c === ',') return false;
            if (c === '=' && this.text[i + 1] === '>') return true;
        }
        return false;
    }

    /* a rec's entries up to its closer: the ] of [k=>v], or the ) of an inst's named args. The rec keeps the spelling
       each key was read with (writeRecKey), and keeps it itself: f() interns a key ('' and <> are one fURI), so a
       spelling held by the fURI would follow it into every rec it keys */
    record(close = ']') {
        const out = new Map();
        const writtenKeys = new Map();
        const closed = () => {
            this.i += 1;
            const rec = new Rec(out, f('rec'), null);
            if (writtenKeys.size) rec.writtenKeys = writtenKeys;
            return rec;
        };
        while (true) {
            this.skip();
            if (this.peek() === close) return closed();
            if (this.peek() === ',') this.error('empty rec entry');
            const start = this.i;
            const key = this.key();
            writtenKeys.set(key, this.text.slice(start, this.i).trim());
            this.skip();
            if (!this.startsWith('=>')) this.error('=> expected');
            this.i += 2;
            out.set(key, this.value(close === ']'));
            this.skip();
            if (this.peek() === ',') { this.i += 1; continue; }
            if (this.peek() === close) return closed();
            this.error(close + ' expected');
        }
    }

    key() {
        this.skip();
        const c = this.peek();
        /* a quoted key is a str, its text as written: one the uri grammar cannot read (items[0].name, a poly with
           more after it) keeps that text as its one segment, rather than failing the whole read */
        if (c === "'" || c === '"') {
            return keyOf(this.string().js);
        }
        /* the key ends at the => at its own depth: a key holds brackets of its own, and an instruction key's args
           hold recs ([isa(rec::T[?[{?}provider=>uri::T]])=>id()], choose's branches) */
        const start = this.i;
        let depth = 0;
        while (this.i < this.text.length) {
            const ch = this.text[this.i];
            if (ch === "'" || ch === '"') { this.i = this.skipString(this.i); continue; }
            if (ch === '<' && this.text[this.i + 1] !== '=') { const e = this.text.indexOf('>', this.i + 1); this.i = e < 0 ? this.i + 1 : e + 1; continue; }
            if (ch === '[' || ch === '(' || ch === '{') depth += 1;
            else if (ch === ']' || ch === ')' || ch === '}') depth -= 1;
            else if (depth === 0 && ch === '=' && this.text[this.i + 1] === '>') break;
            this.i += 1;
        }
        const k = this.text.slice(start, this.i).trim();
        if (!k) this.error('key expected');
        /* an unquoted key the uri grammar cannot read (a type pattern, a theory's uri::T[…]@theory_form, an
           instruction) keeps its text as its one segment, as a quoted one does, rather than failing the whole read:
           the machine's instset answers its inst table with such keys, and the panel drew none of it */
        return keyOf(k);
    }

    list() {
        const out = [];
        while (true) {
            this.skip();
            if (this.peek() === ']') { this.i += 1; return new Lst(out, f('lst'), null); }
            if (this.peek() === ',') this.error('empty list entry');
            out.push(this.value());
            this.skip();
            if (this.peek() === ',') { this.i += 1; continue; }
            if (this.peek() === ']') { this.i += 1; return new Lst(out, f('lst'), null); }
            this.error('] expected');
        }
    }

    /* { a, b, c } — an objs (or the empty {,}) */
    objs(inRec = false) {
        this.i += 1;
        this.skip();
        if (this.peek() === ',' && this.text[this.i + 1] === '}') { this.i += 2; return noobj; }
        const out = [];
        while (true) {
            this.skip();
            if (this.peek() === '}') { this.i += 1; break; }
            out.push(this.value(inRec));
            this.skip();
            if (this.peek() === ',') { this.i += 1; continue; }
            if (this.peek() === '}') { this.i += 1; break; }
            this.error('} expected');
        }
        return out.length === 0 ? noobj : (out.length === 1 ? out[0] : new Objs(out, f('objs'), null));
    }

    parenthesized() {
        this.i += 1;
        const inner = this.value();
        this.skip();
        if (this.peek() !== ')') this.error(') expected');
        this.i += 1;
        return inner;
    }

    /* a type: the tid was already read before `::T` */
    type(tid) {
        this.i += 1;   /* the 'T' */
        this.skip();
        let predicate = null;
        let ctor = null;
        if (this.peek() === '[') {
            if (this.text[this.i + 1] === '?' && this.text[this.i + 2] === '[') {
                /* an isa predicate: [?rec] */
                this.i += 2;
                this.skip();
                const rec = this.value();
                predicate = new Inst(new Lst([rec], f('lst'), null), f('isa'), null);
                this.skip();
                if (this.peek() !== ']') this.error('] expected after predicate');
                this.i += 1;
            } else {
                this.i += 1;
                this.skip();
                if (this.peek() === ']') {
                    /* the [] separator before a constructor */
                    this.i += 1;
                } else {
                    const content = this.predicateCode();
                    predicate = new Code(content, f('code'), null);
                }
            }
        }
        this.skip();
        if (this.peek() === '[') {
            this.i += 1;
            const content = this.predicateCode();
            /* [] holds the place of no constructor before the type's instructions */
            if (content.trim()) ctor = new Code(content, f('code'), null);
        }
        this.skip();
        /* the instructions the type declares: name?rng<=dom(args){body}, {?} for none and {<j>} for a lambda */
        const declared = [];
        if (this.peek() === '[') {
            this.i += 1;
            this.skip();
            while (this.peek() !== ']') {
                declared.push(this.inst());
                this.skip();
                if (this.peek() === ',') this.i += 1;
                else if (this.peek() !== ']') this.error('] expected after a type\'s instructions');
                this.skip();
            }
            this.i += 1;
        }
        this.skip();
        let vid = null;
        if (this.peek() === '@') {
            this.i += 1;
            vid = f(this.vid());
        } else if (this.peek() === '{') {
            const c = this.coefficient();
            if (c != null && !c.isOne()) vid = f('type').c(c);
        }
        return new Type([predicate, ctor, declared], tid, vid);
    }

    /* the raw text of a predicate/constructor bracket, up to its closing `]` */
    predicateCode() {
        const start = this.i;
        let depth = 0;
        let quote = null;
        while (this.i < this.text.length) {
            const c = this.text[this.i];
            if (quote) {
                if (c === '\\') { this.i += 2; continue; }
                if (c === quote) quote = null;
                this.i += 1;
                continue;
            }
            if (c === "'" || c === '"') { quote = c; this.i += 1; continue; }
            if (c === '<' && this.text[this.i + 1] !== '=') { const e = this.text.indexOf('>', this.i + 1); this.i = e < 0 ? this.i + 1 : e + 1; continue; }
            if (c === '[' || c === '(' || c === '{') { depth += 1; this.i += 1; continue; }
            if (c === ']') {
                if (depth === 0) break;
                depth -= 1;
                this.i += 1;
                continue;
            }
            if (c === ')' || c === '}') { depth = Math.max(0, depth - 1); this.i += 1; continue; }
            this.i += 1;
        }
        const text = this.text.slice(start, this.i).trim();
        if (this.peek() === ']') this.i += 1;
        return text;
    }

    /* fail::[str][str]… — the message brackets */
    fail(tid) {
        let head = null;
        let tail = null;
        while (this.peek() === '[') {
            this.i += 1;
            this.skip();
            let msg = '';
            if (this.peek() === "'" || this.peek() === '"') msg = this.string().js;
            else {
                const s = this.predicateCode();
                msg = s;
            }
            this.skip();
            if (this.peek() === ']') this.i += 1;
            if (head == null) head = new Fail(msg, tid, null);
            else {
                const next = new Fail(msg, tid, null);
                if (tail == null) { head.cause = next; tail = next; }
                else { tail.cause = next; tail = next; }
            }
        }
        this.skip();
        if (this.peek() === '@') { this.i += 1; if (head != null) head.vid = f(this.vid()); }
        return head == null ? new Fail('', tid, null) : head;
    }

    /* an inst or a code chain. a resolved chain carries a vid on each inst
       (inst@vid.inst@vid …), so the chain's `.` sits after a `@vid` — look past
       one before deciding; a lone `inst@vid` stays an inst, its vid attached by
       value(). */
    instOrCode() {
        const start = this.i;
        const inst = this.inst();
        this.skip();
        if (this.peek() === '.') {
            this.i = start;
            return new Code(this.codeText(), f('code'), null);
        }
        if (this.peek() === '@') {
            const save = this.i;
            this.i += 1;
            this.vid();
            this.skip();
            if (this.peek() === '.') {
                this.i = start;
                return new Code(this.codeText(), f('code'), null);
            }
            this.i = save;
        }
        return inst;
    }

    /* a single instruction: sugar, or name(args){body} */
    inst() {
        this.skip();
        if (this.peek() === '!' || this.peek() === '*') return this.sugar();
        const tid = this.instHead();
        let args = new Lst([], f('lst'), null);
        if (this.peek() === '(') args = this.args();
        let fbody = null;
        if (this.peek() === '{') fbody = this.body();
        return new Inst(args, tid, null, fbody);
    }

    sugar() {
        this.skip();
        const c = this.peek();
        if (c === '!') {
            this.i += 1;
            if (this.peek() === '*') { this.i += 1; return this.sugarInst(AUTO_FROM_INST_TID); }
            if (this.peek() === '@') { this.i += 1; return this.sugarInst(AUTO_AT_INST_TID); }
            return this.sugarInst(AUTO_INST_TID);
        }
        if (c === '*') { this.i += 1; return this.sugarInst(FROM_INST_TID); }
        this.error('sugar expected');
    }

    sugarInst(tid) {
        this.skip();
        /* the sugar's arg is an obj, as Java's sugar_args reads it: a type keeps its ::T (!<#{?}>::T, *uri::T) */
        const arg = this.ascribed() || this.core();
        return new Inst(new Lst([arg], f('lst'), null), f(tid), null, null);
    }

    /* the head of an inst: {span}name{point}?query, as an fURI.
       A QUERY ARG CARRIES QUOTED TEXT AND POLYS (`?pre=[/m/db/+/inst/rewrite]`), so the
       scan steps over strings and balances brackets: stopping at the arg's `]` ended the
       head inside its query and left the call's `()` as trailing input (the compiler
       panel's rewriter list, whose law_bsp/law_shard rules carry `pre=[…]`). */
    instHead() {
        const start = this.i;
        let brace = 0;
        let square = 0;
        while (this.i < this.text.length) {
            const c = this.text[this.i];
            if (c === "'" || c === '"') { this.i = this.skipString(this.i); continue; }
            if (c === '{') { brace += 1; this.i += 1; continue; }
            if (c === '}') { brace -= 1; this.i += 1; continue; }
            if (c === '[') { square += 1; this.i += 1; continue; }
            if (c === ']') {
                if (square === 0) break;
                square -= 1;
                this.i += 1;
                continue;
            }
            if (brace === 0 && square === 0 &&
                    (WS.test(c) || c === '(' || c === '.' || c === ',' || c === ')')) break;
            if (c === '<' && this.text[this.i + 1] !== '=') { const e = this.text.indexOf('>', this.i + 1); this.i = e < 0 ? this.i + 1 : e + 1; continue; }
            this.i += 1;
        }
        return f(instTyping(this.text.slice(start, this.i).trim()));
    }

    args() {
        this.i += 1;
        this.skip();
        const out = [];
        if (this.peek() === ')') { this.i += 1; return new Lst(out, f('lst'), null); }
        /* NAMED ARGS ARE A REC, its entries bare in the parens (repeat({?}esc=>A{*}::T,code=>A{*}::T)): Java's
           m_inst_b tries rec_internal before lst_internal, and its writer wraps a positional rel ((a=>b)) so that
           only a named arg has its => at the top */
        if (this.pairAhead()) return this.record(')');
        while (true) {
            out.push(this.value());
            this.skip();
            if (this.peek() === ',') { this.i += 1; continue; }
            if (this.peek() === ')') { this.i += 1; break; }
            this.error(') expected');
        }
        return new Lst(out, f('lst'), null);
    }

    /* a { … } inst body — kept as code text */
    body() {
        this.i += 1;
        const start = this.i;
        let depth = 1;
        while (this.i < this.text.length && depth > 0) {
            const c = this.text[this.i];
            if (c === "'" || c === '"') { this.i = this.skipString(this.i); continue; }
            if (c === '<' && this.text[this.i + 1] !== '=') { const e = this.text.indexOf('>', this.i + 1); this.i = e < 0 ? this.i + 1 : e + 1; continue; }
            if (c === '{') depth += 1;
            else if (c === '}') depth -= 1;
            this.i += 1;
        }
        const content = this.text.slice(start, this.i - 1).trim();
        return content ? new Code(content, f('code'), null) : null;
    }

    /* raw text of a code chain, up to a top-level delimiter */
    codeText() {
        const start = this.i;
        let depth = 0;
        let quote = null;
        while (this.i < this.text.length) {
            const c = this.text[this.i];
            if (quote) {
                if (c === '\\') { this.i += 2; continue; }
                if (c === quote) quote = null;
                this.i += 1;
                continue;
            }
            if (c === "'" || c === '"') { quote = c; this.i += 1; continue; }
            if (c === '<' && this.text[this.i + 1] !== '=') { const e = this.text.indexOf('>', this.i + 1); this.i = e < 0 ? this.i + 1 : e + 1; continue; }
            if (c === '[' || c === '(' || c === '{') { depth += 1; this.i += 1; continue; }
            if (c === ']' || c === ')' || c === '}') {
                if (depth === 0) break;
                depth -= 1;
                this.i += 1;
                continue;
            }
            if (c === ',' && depth === 0) break;
            this.i += 1;
        }
        return this.text.slice(start, this.i).trim();
    }

    /* a code chain into its insts, each with its tid (name + dom/rng), args,
       body and vid — the JS mirror of Java's Code.insts() */
    insts() {
        const out = [];
        while (true) {
            this.skip();
            const inst = this.inst();
            this.skip();
            if (this.peek() === '@') { this.i += 1; inst.vid = f(this.vid()); }
            out.push(inst);
            this.skip();
            if (this.peek() === '.') { this.i += 1; continue; }
            break;
        }
        return out;
    }
}

function parse(text) {
    return new Reader(text).read();
}

/* a code chain into its insts — the parser Code.insts() leans on */
function parseInsts(text) {
    const s = String(text == null ? '' : text).trim();
    if (!s) return [];
    return new Reader(s).insts();
}

/* re-render code text (a bare chain, or a [chain] list, or a lone inst) in one
   of the FORMS — the name toggle's primitive */
function writeCodeForm(text, form) {
    return write(parse(String(text == null ? '' : text).trim()), form);
}

export {
    parse, write, writeStrBody as quote, angleQuoted, deref, plain, real, int, intOf, bytes, escaped, parseInsts, writeCodeForm,
    FORMS, FULL_FORM, PLAIN_FORM, LAYOUT_FORM, nextForm, generateInstHead, fromTyping, requiresQuoting, wrapUri, writeRecKey,
    bareRel, FROM_INST_TID, AUTO_INST_TID, AUTO_FROM_INST_TID, AUTO_AT_INST_TID
};
export default { parse, write, real, int, bytes };
