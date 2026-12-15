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
 * obj_mtron_ui_serializer — THE TEXT A PERSON READS, laid out in the page (Marko, 2026-12-15: the browser lays out what
 * a person reads from the x-mtron+json it holds). A port of ObjmtronUISerializer.prettyPrint(): no clip, no color, no
 * pager, so the text is plain. Every name is the machine's (the redirect redirectOf builds over its ::mem/redirect),
 * and the layout is the machine's rule for rule:
 *   - a rec or lst of two entries or more breaks when its x-mtron reads wider than NESTED_STRING_THRESHOLD columns;
 *     one that begins a line carries its first entry on the opening bracket and hangs the rest under it, unless the
 *     type prefix or the entry column has run too wide, and one nested inside a broken one takes the block shape, one
 *     column in from its parent's entries;
 *   - a stream draws on one line;
 *   - an instruction breaks its arguments only when the line cannot hold them (CODE_LINE_WIDTH), and an mtron body is
 *     a block that breaks between instructions, at every end();
 *   - a real's fraction is capped at four digits, in Java's notation.
 * src/test/resources/lossless_json/pretty.csv holds this writer to the machine's own prettyPrint, row for row.
 */
import { fURI } from './furi.js';
import { noobj } from './mtron-obj.js';
import { bytes, isBaseName, quote, requiresQuoting, wrapUri, write as writeMtron, writeKey } from './obj_mtron_serializer.js';

const INDENT_SIZE = 1;
const NESTED_STRING_THRESHOLD = 40;
const MAX_ENTRY_COLUMN = 40;
const MAX_TYPE_PREFIX = 24;
const CODE_INDENT = 2;
const CODE_LINE_WIDTH = 100;

const FROM_INST_TID = '/m/inst/from';
const END_INST_TID = '/m/inst/end';

/* the languages a str's type may name, whose text the machine sets on lines of its own (NanorcUtil.supportedLanguages:
   the grammars under conf/nanorc) */
const LANGUAGES = new Set(['asciidoc', 'css', 'csv', 'dockerfile', 'html', 'java', 'javascript', 'json', 'markdown',
    'mtron', 'python', 'sql', 'xml', 'yaml']);

/* a double as Java's Double.toString writes it: the shortest digits that read back to it (JavaScript finds the same
   ones), in decimal from 10^-3 to 10^7 and in computerized scientific notation outside it */
function javaDouble(value) {
    if (Number.isNaN(value)) return 'NaN';
    if (value === Infinity) return 'Infinity';
    if (value === -Infinity) return '-Infinity';
    if (value === 0) return Object.is(value, -0) ? '-0.0' : '0.0';
    const magnitude = Math.abs(value);
    const [mantissa, exponentText] = magnitude.toExponential().split('e');
    const exponent = Number(exponentText);
    const digits = mantissa.replace('.', '');
    const sign = value < 0 ? '-' : '';
    if (magnitude >= 1e-3 && magnitude < 1e7) {
        if (exponent < 0) return sign + '0.' + '0'.repeat(-exponent - 1) + digits;
        return sign + digits.slice(0, exponent + 1).padEnd(exponent + 1, '0') + '.' + (digits.slice(exponent + 1) || '0');
    }
    return sign + digits[0] + '.' + (digits.slice(1) || '0') + 'E' + exponent;
}

/* the cycle guard's chain, outermost first: a value that holds itself is drawn as noobj where it repeats */
function isAutoPointer(inst) {
    const name = inst.name() ? inst.name().toString() : '';
    return name === '/m/inst/auto_from' || name === '/m/inst/auto_at';
}

class UiWriter {
    constructor(redirect, sb = '') {
        this.redirect = redirect;
        this.sb = sb;
        this.writing = [];
    }

    // ── the line the buffer is on ──

    /* the column the current line has reached: where the next thing written begins */
    lineWidth() {
        return this.sb.length - (this.sb.lastIndexOf('\n') + 1);
    }

    /* the column the current line begins its own content at */
    lineIndent() {
        const start = this.sb.lastIndexOf('\n') + 1;
        let i = start;
        while (i < this.sb.length && this.sb[i] === ' ') i++;
        return i - start;
    }

    cleanEnding() {
        let end = this.sb.length;
        while (end > 0 && (this.sb[end - 1] === ' ' || this.sb[end - 1] === ',' || this.sb[end - 1] === '\n')) end--;
        this.sb = this.sb.slice(0, end);
    }

    beginWrite(obj) {
        if (this.writing.includes(obj)) return false;
        this.writing.push(obj);
        return true;
    }

    endWrite() {
        this.writing.pop();
    }

    // ── ids: a typed value's name before it, its address after it ──

    tid(obj) {
        const tid = obj.tid;
        if (!obj.isFail() && tid != null && !tid.hasPoly() && isBaseName(tid))
            return tid.p().isOne() ? '' : '{' + tid.p().toString() + '}';
        return tid == null ? '' : tid.toString() + (obj.isInst() ? '' : '::');
    }

    vid(obj) {
        return obj.vid == null ? '' : '@' + wrapUri(obj.vid);
    }

    /* handleIds: {point}value{span}@vid, as every scalar is written */
    ids(obj, text) {
        const span = obj.tid != null && !obj.tid.s().isOne() && !obj.tid.hasPoly() && isBaseName(obj.tid)
            ? '{' + obj.tid.s().toString() + '}' : '';
        return this.tid(obj) + text + span + this.vid(obj);
    }

    // ── the top level: one writer per kind, as ObjmtronSerializer.write dispatches ──

    write(obj) {
        if (obj == null || obj.isNoObj()) return 'noobj';
        if (obj.isReal()) return this.writeReal(obj);
        if (obj.isStr()) return this.writeStr(obj);
        if (obj.isUri()) return this.writeUri(obj);
        if (obj.isFail()) return this.writeFail(obj);
        if (obj.isInst()) return this.writeInst(obj);
        if (obj.isCode()) return this.writeCode(obj);
        if (obj.isRel()) return this.writeRel(obj);
        if (obj.isLst() || obj.isRec() || obj.isObjs()) return this.fresh().render(obj, 0, 0);
        if (obj.isBytes()) return this.ids(obj, bytes(obj.js));
        return writeMtron(obj);
    }

    /* a writer on a fresh buffer, sharing this one's names and cycle chain */
    fresh(sb = '') {
        const writer = new UiWriter(this.redirect, sb);
        writer.writing = this.writing;
        return writer;
    }

    /* (a stream is a lst in the model, so it is asked first, wherever both are) */
    render(obj, depth, anchor) {
        if (obj.isObjs()) this.generateObjs(obj, depth, anchor);
        else if (obj.isLst()) this.generateLst(obj, depth, anchor);
        else this.generateRec(obj, depth, anchor);
        return this.sb;
    }

    writeReal(real) {
        const ds = javaDouble(Number(real.js));
        let text = ds;
        if (Number.isFinite(Number(real.js))) {
            const dot = ds.indexOf('.');
            const exp = ds.indexOf('E');
            const hasExp = dot >= 0 && exp > dot;
            const end = dot < 0 ? ds.length : Math.min(hasExp ? exp : ds.length, dot + 5);
            text = ds.slice(0, end) + (hasExp ? ds.slice(exp) : '');
        }
        return this.ids(real, text.endsWith('.') ? text + '0' : text);
    }

    /* a str whose type names a language is set on lines of its own (the console's syntax block, its markup stripped) */
    writeStr(str) {
        const text = this.ids(str, quote(String(str.js)));
        return LANGUAGES.has(str.tid ? str.tid.basePath().name() : '') ? '\n' + text + '\n\n' : text;
    }

    writeUri(uri) {
        const value = uri.js;
        return this.tid(uri) + (requiresQuoting(value) ? '<' + value.toString() + '>' : value.toString()) + this.vid(uri);
    }

    /* the bracket chain: one level per distinct cause, its message unquoted (a level already inside the one above is
       the same failure framed twice) */
    writeFail(fail) {
        let text = this.tid(fail);
        let above = null;
        for (let level = fail; level != null; level = level.cause) {
            const message = level.js == null ? '' : String(level.js);
            if (above == null || !(message.length > 0 && above.length > message.length && above.includes(message)))
                text += '[' + message + ']';
            above = message;
        }
        return text + this.vid(fail);
    }

    writeCode(code) {
        return code.insts().map((inst) => this.writeInst(inst)).join('.');
    }

    writeRel(rel) {
        const [first, second] = rel.js;
        const wrap = !(rel.tid != null && rel.tid.toString() === 'rel');
        const side = (obj) => obj.isRel() ? '(' + this.write(obj) + ')' : this.write(obj);
        return this.ids(rel, (wrap ? '(' : '') + side(first) + '=>' + side(second) + (wrap ? ')' : ''));
    }

    // ── instructions ──

    /* a pointer is drawn as its sugar when the sugar says all of it; every other instruction is generated */
    writeInst(inst) {
        const name = inst.name() ? inst.name().toString() : '';
        if (isAutoPointer(inst) && inst.tid.s().isOne() && inst.tid.p().isOne()
                && (name === '/m/inst/auto_from' || inst.arg(1).isNoObj()) && inst.arg(0).isUri())
            return (name === '/m/inst/auto_from' ? '!*' : '!@') + this.writeUri(inst.arg(0));
        return this.fresh().generateInst(inst, 0, true);
    }

    /* the name and typing an instruction is drawn by: its short name, the typing pair around its defaults, and every
       other query parameter but its args */
    instHead(inst) {
        const tid = inst.tid;
        let head = tid.s().isOne() ? '' : '{' + tid.s().toString() + '}';
        head += this.redirect(tid.basePath()).toString();
        if (!tid.p().isOne()) head += '{' + tid.p().toString() + '}';
        const typing = (side) => side.isZero() ? '{0}' : this.redirect(side).toString();
        const rng = !tid.hasRng() || tid.rng().equals(fURI.ALL.maybeSome()) ? '' : typing(tid.rng());
        const dom = !tid.hasDom() || tid.dom().equals(fURI.ALL.maybe()) ? '' : typing(tid.dom());
        let params = rng || dom ? rng + '<=' + dom : '';
        for (const [key, value] of tid.qMap()) {
            if (key === 'rng' || key === 'dom') continue;
            if (key === 'args' && !inst.args().isNoObj()) continue;
            params += (params ? '&' : '') + key + (value != null && value !== '' ? '=' + value : '');
        }
        return params ? head + '?' + params : head;
    }

    /* the columns an instruction's arguments take on one line, each in its plain spelling */
    argsWidth(args) {
        return args.reduce((width, arg) => width + (Array.isArray(arg) ? writeMtron(arg[1]).length + 3
            : writeMtron(arg).length) + 1, 2) - 1;
    }

    generateInst(inst, depth, drawJavaBody) {
        const name = inst.name() ? inst.name().toString() : '';
        if (inst.isNoObj() || inst.tid == null || inst.name().name().startsWith('auto') || name === FROM_INST_TID) {
            this.sb += writeMtron(inst);
            return this.sb;
        }
        if (!this.beginWrite(inst)) {
            this.sb += 'noobj';
            return this.sb;
        }
        try {
            this.sb += this.instHead(inst) + '(';
            /* named arguments are their entries, key=>value, as Java's elements() draws a rec's */
            const named = inst.args() != null && inst.args().isRec() ? inst.args() : null;
            const args = inst.args() == null || inst.args().isNoObj() ? [] : named ? [...named.js] : inst.args().js;
            if (args.length > 0) {
                const nested = args.length >= 2 && this.lineWidth() + this.argsWidth(args) > CODE_LINE_WIDTH;
                const indent = nested ? this.lineWidth() : 0;
                args.forEach((arg, index) => {
                    if (nested && index > 0) this.sb += '\n' + ' '.repeat(indent);
                    if (named) this.sb += writeKey(arg[0], named.keySpellings) + '=>' + this.write(arg[1]);
                    else this.renderInstArg(depth + 1, this.lineWidth(), arg);
                    if (index < args.length - 1) this.sb += ',';
                });
            }
            this.sb += ')';
            this.writeInstBody(inst, depth, drawJavaBody);
            this.cleanEnding();
            return this.sb;
        } finally {
            this.endWrite();
        }
    }

    renderInstArg(depth, anchor, arg) {
        if (arg.isRec()) this.generateRec(arg, depth, anchor);
        else if (arg.isLst() && !arg.isObjs()) this.generateLst(arg, depth, anchor);
        else if (arg.isType()) this.sb += this.redirect(arg.tid).toString() + '::T';
        else this.writeClip(arg);
    }

    /* one instruction drawn as though it begins at column `start`, the column its arguments break against */
    instText(inst, depth, start) {
        const scratch = this.fresh(' '.repeat(start));
        scratch.generateInst(inst, depth, false);
        scratch.cleanEnding();
        return scratch.sb.length < start ? '' : scratch.sb.slice(start);
    }

    /* {<j>} for a Java body, drawn only for the instruction asked about; an mtron body inline when it fits, else a
       block that breaks between instructions and after every end() */
    writeInstBody(inst, depth, drawJavaBody) {
        const body = inst.f();
        if (body == null) return;
        if (body.isCode() && body.js === '<j>') {
            if (drawJavaBody) this.sb += '{<j>}';
            return;
        }
        const parts = body.isCode() ? body.insts() : body.isInst() ? [body] : null;
        if (parts == null) {
            this.sb += '{' + writeMtron(body) + '}';
            return;
        }
        if (parts.length === 0) {
            this.sb += '{}';
            return;
        }
        const indent = this.lineIndent() + CODE_INDENT;
        const width = CODE_LINE_WIDTH;
        const inline = [];
        let column = this.lineWidth() + 1;
        let fits = true;
        for (let i = 0; i < parts.length; i++) {
            const text = this.instText(parts[i], depth + 1, column);
            if (text === '') continue;
            if (text.includes('\n') || (i < parts.length - 1 && parts[i].name().toString() === END_INST_TID)) {
                fits = false;
                break;
            }
            inline.push(text);
            column += text.length + 1;
            if (column + 1 > width) {
                fits = false;
                break;
            }
        }
        if (fits) {
            this.sb += '{' + inline.join('.') + '}';
            return;
        }
        this.sb += '{\n' + ' '.repeat(indent);
        column = indent;
        let onLine = 0;
        let ended = false;
        for (let i = 0; i < parts.length; i++) {
            let start = onLine === 0 ? indent : column;
            let text = this.instText(parts[i], depth + 1, start);
            if (text === '') continue;
            const firstLine = text.includes('\n') ? text.slice(0, text.indexOf('\n')) : text;
            if (onLine > 0 && (ended || text.includes('\n') || column + firstLine.length + (i < parts.length - 1 ? 1 : 2) > width)) {
                this.sb += '\n' + ' '.repeat(indent);
                column = indent;
                onLine = 0;
                start = indent;
                text = this.instText(parts[i], depth + 1, start);
            }
            this.sb += text;
            column = text.includes('\n') ? text.length - text.lastIndexOf('\n') - 1 : start + text.length;
            onLine++;
            ended = parts[i].name().toString() === END_INST_TID;
            if (i < parts.length - 1) {
                this.sb += '.';
                column++;
            }
        }
        this.sb += ' }';
    }

    // ── collections ──

    /* a rec or lst breaks when it holds two entries or more and its x-mtron reads wider than the threshold */
    isNested(poly) {
        const count = poly.isRec() ? poly.js.size : poly.js.length;
        return count >= 2 && writeMtron(poly).length > NESTED_STRING_THRESHOLD;
    }

    carriesFirstEntry(depth, prefixFrom, entryColumn) {
        return depth === 0 && entryColumn - prefixFrom <= MAX_TYPE_PREFIX && entryColumn <= MAX_ENTRY_COLUMN;
    }

    entryIndent(depth, anchor, carried) {
        return carried ? this.lineWidth() : Math.max(anchor + INDENT_SIZE, (depth + 1) * INDENT_SIZE);
    }

    /* the entries of a rec or lst, broken or on one line, each written by `entry` */
    generateEntries(poly, depth, anchor, empty, entries, entry) {
        if (!this.beginWrite(poly)) {
            this.sb += 'noobj';
            return;
        }
        try {
            const prefixFrom = this.lineWidth();
            this.sb += this.tid(poly);
            if (entries.length === 0) {
                this.sb += empty;
            } else {
                const nested = this.isNested(poly);
                this.sb += '[';
                const entriesFrom = this.sb.length;
                const entryColumn = this.lineWidth();
                const carried = nested && this.carriesFirstEntry(depth, prefixFrom, entryColumn);
                const indent = nested ? this.entryIndent(depth, anchor, carried) : 0;
                const childDepth = nested ? depth + 1 : 0;
                const childAnchor = nested ? indent : this.lineIndent();
                if (nested && !carried) this.sb += '\n';
                let counter = 0;
                for (const item of entries) {
                    if (nested && (counter++ > 0 || !carried)) this.sb += ' '.repeat(indent);
                    entry(item, childDepth, childAnchor);
                    this.sb += ',';
                    if (nested) this.sb += '\n';
                }
                this.cleanEnding();
                if (this.sb.length === entriesFrom) this.sb += empty.slice(1, -1);
                this.sb += ']';
            }
            this.sb += this.vid(poly);
        } finally {
            this.endWrite();
        }
    }

    generateLst(lst, depth, anchor) {
        this.generateEntries(lst, depth, anchor, '[,]', lst.js, (v, childDepth, childAnchor) => this.renderValue(childDepth, childAnchor, v));
    }

    generateRec(rec, depth, anchor) {
        this.generateEntries(rec, depth, anchor, '[=>]', [...rec.js], ([k, v], childDepth, childAnchor) => {
            this.sb += writeKey(k, rec.keySpellings) + '=>';
            this.renderValue(childDepth, childAnchor, v);
        });
    }

    /* a stream draws on one line, its members at the stream's own anchor */
    generateObjs(objs, depth, anchor) {
        if (objs.js.length === 0 || !this.beginWrite(objs)) {
            this.sb += 'noobj';
            return;
        }
        try {
            this.sb += '{';
            objs.js.forEach((v, index) => {
                if (index > 0) this.sb += ',';
                this.renderValue(depth, anchor, v);
            });
            this.sb += '}';
        } finally {
            this.endWrite();
        }
    }

    renderValue(depth, anchor, v) {
        if (v == null) this.writeClip(noobj);
        else if (v.isStr()) this.sb += this.writeStr(v);
        else if (v.isRec()) this.generateRec(v, depth, anchor);
        else if (v.isObjs()) this.generateObjs(v, depth, anchor);
        else if (v.isLst()) this.generateLst(v, depth, anchor);
        else this.writeClip(v);
    }

    /* a leaf: an instruction into the shared buffer (its broken argument lines indent against the column it sits at),
       a collection at the line's own indent, anything else as its writer draws it */
    writeClip(obj) {
        if (obj.isInst()) {
            if (obj.isNoObj() || isAutoPointer(obj)) this.sb += this.writeInst(obj);
            else this.generateInst(obj, 0, true);
        } else if (obj.isRec()) this.generateRec(obj, 0, this.lineIndent());
        else if (obj.isObjs()) this.generateObjs(obj, 0, this.lineIndent());
        else if (obj.isLst()) this.generateLst(obj, 0, this.lineIndent());
        else this.sb += this.write(obj);
    }
}

/* the text a person reads for an obj decoded from x-mtron+json (fromJSON), named through the machine's redirect */
function prettyPrint(obj, redirect = (id) => id) {
    return new UiWriter(redirect).write(obj);
}

export { prettyPrint, javaDouble };
