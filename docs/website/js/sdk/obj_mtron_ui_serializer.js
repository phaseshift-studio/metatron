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
 *   - a type's predicate breaks as a rec of its place does;
 *   - a rel in a collection or an instruction's arguments draws where it sits, a type side by its name, a domain that
 *     is itself a rel wrapped and a range not;
 *   - a real's fraction is capped at four digits, in Java's notation.
 * src/test/resources/lossless_json/pretty.csv and evaluated.csv hold this writer to the machine's own prettyPrint, row
 * for row.
 */
import { cInt, fURI } from './furi.js';
import { baseName, noobj } from './mtron-obj.js';
import {
    AUTO_AT_INST_TID, AUTO_FROM_INST_TID, AUTO_INST_TID, FROM_INST_TID, FULL_FORM, LAYOUT_FORM, PLAIN_FORM, bareRel, bytes,
    fromTyping, generateInstHead, quote, real, requiresQuoting, wrapUri, write as writeMtron, writeRecKey
} from './obj_mtron_serializer.js';

const INDENT_SIZE = 1;
const NESTED_STRING_THRESHOLD = 40;
const MAX_ENTRY_COLUMN = 40;
const MAX_TYPE_PREFIX = 24;
const CODE_INDENT = 2;
const CODE_LINE_WIDTH = 100;

const END_INST_TID = '/m/inst/end';

/* a type named by a base type or the root, as Java's Type.isBaseType: its name says no refinement of its own */
function isBaseType(type) {
    const id = type.vid || type.tid;
    return baseName(id) != null || id.basePath().toString() === '#';
}

/* the languages a str's type may name, whose text the machine sets on lines of its own (NanorcUtil.supportedLanguages:
   the grammars under conf/nanorc) */
const LANGUAGES = new Set(['asciidoc', 'css', 'csv', 'dockerfile', 'html', 'java', 'javascript', 'json', 'markdown',
    'mtron', 'python', 'sql', 'xml', 'yaml']);

/* a pointer: an instruction that reads (auto_from) or addresses (auto_at) the value at its argument */
function isAutoPointer(inst) {
    const name = inst.name() ? inst.name().toString() : '';
    return name === AUTO_FROM_INST_TID || name === AUTO_AT_INST_TID;
}

/* the columns an obj takes in the machine's x-mtron, which an instruction's arguments are measured by */
function plainWidth(obj) {
    return writeMtron(obj, PLAIN_FORM).length;
}

class UiWriter {
    constructor(redirect, sb = '') {
        this.redirect = redirect;
        this.big = redirect.big || ((id) => id);
        this.sb = sb;
        /* the cycle guard's chain, outermost first: a value that holds itself is drawn as noobj where it repeats */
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

    handleTID(obj) {
        const tid = obj.tid;
        if (!obj.isFail() && tid != null && !tid.hasPoly() && baseName(tid) != null)
            return tid.p().isOne() ? '' : '{' + tid.p().toString() + '}';
        return tid == null ? '' : tid.toString() + (obj.isInst() ? '' : '::');
    }

    /* an address is written in full, as the machine's console writes one */
    handleVID(obj) {
        return obj.vid == null ? '' : '@' + wrapUri(this.big(obj.vid));
    }

    /* the span a base-typed value trails */
    handleSpan(obj) {
        return obj.tid != null && !obj.tid.s().isOne() && !obj.tid.hasPoly() && baseName(obj.tid) != null
            ? '{' + obj.tid.s().toString() + '}' : '';
    }

    /* {point}value{span}@vid, as every scalar is written */
    handleIds(obj, text) {
        return this.handleTID(obj) + text + this.handleSpan(obj) + this.handleVID(obj);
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
        if (obj.isType()) return this.fresh().generateType(obj, 0);
        if (obj.isLst() || obj.isRec() || obj.isObjs()) return this.fresh().render(obj, 0, 0);
        if (obj.isBytes()) return this.handleIds(obj, bytes(obj.js));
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

    writeReal(obj) {
        const ds = real(obj.js);
        let text = ds;
        if (Number.isFinite(Number(obj.js))) {
            const dot = ds.indexOf('.');
            const exp = ds.indexOf('E');
            const hasExp = dot >= 0 && exp > dot;
            const end = dot < 0 ? ds.length : Math.min(hasExp ? exp : ds.length, dot + 5);
            text = ds.slice(0, end) + (hasExp ? ds.slice(exp) : '');
        }
        return this.handleIds(obj, text.endsWith('.') ? text + '0' : text);
    }

    /* a str whose type names a language is set on lines of its own (the console's syntax block, its markup stripped) */
    writeStr(str) {
        const text = this.handleIds(str, quote(String(str.js)));
        return isLanguage(str) ? '\n' + text + '\n\n' : text;
    }

    writeUri(uri) {
        const value = uri.js;
        return this.handleTID(uri) + (requiresQuoting(value) ? '<' + value.toString() + '>' : value.toString()) + this.handleVID(uri);
    }

    /* the bracket chain, a level per cause, its message unquoted: the levels the machine sent, which are already the
       distinct ones (ObjSerializer.Helper.failLevels drops a level whose text is inside the one above) */
    writeFail(fail) {
        let text = this.handleTID(fail);
        for (let level = fail; level != null; level = level.cause)
            text += '[' + (level.js == null ? '' : String(level.js)) + ']';
        return text + this.handleVID(fail);
    }

    writeCode(code) {
        return code.insts().map((inst) => this.writeInst(inst)).join('.');
    }

    writeRel(rel) {
        const [first, second] = rel.js;
        const wrap = !(rel.tid != null && rel.tid.toString() === 'rel');
        const side = (obj) => obj.isRel() ? '(' + this.write(obj) + ')' : this.write(obj);
        return this.handleIds(rel, (wrap ? '(' : '') + side(first) + '=>' + side(second) + (wrap ? ')' : ''));
    }

    // ── instructions ──

    /* a pointer is drawn as its sugar when the sugar says all of it; every other instruction is generated */
    writeInst(inst) {
        const name = inst.name() ? inst.name().toString() : '';
        if (isAutoPointer(inst) && inst.tid.s().isOne() && inst.tid.p().isOne()
                && (name === AUTO_FROM_INST_TID || inst.arg(1).isNoObj()) && inst.arg(0).isUri())
            return (name === AUTO_FROM_INST_TID ? '!*' : '!@') + this.writeUri(inst.arg(0));
        return this.fresh().generateInst(inst, 0, true);
    }

    /* the name and typing an instruction is drawn by: its short name, the typing pair around its defaults, and every
       other query parameter but its args */
    generateInstHead(inst) {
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

    /* the columns an instruction's arguments take on one line: the parens, each argument in its plain spelling (a keyed
       one is its key=>value rel, as a rec's elements are, a rel value wrapped), and the commas between them */
    argsWidth(args, keySpellings) {
        return args.reduce((width, arg) => width + 1 + (Array.isArray(arg)
            ? writeRecKey(arg[0], keySpellings, PLAIN_FORM).length + 2 + (arg[1].isRel() ? 2 : 0) + plainWidth(arg[1])
            : plainWidth(arg)), 2) - 1;
    }

    /* A KEYED ARGUMENT, the key=>value a rec of arguments is made of: its key as the rec spells it, its value as a rel's
       range is drawn */
    keyedArg([key, value], keySpellings, depth, anchor) {
        this.sb += writeRecKey(key, keySpellings) + '=>';
        this.generateRelSide(value, depth, anchor, false);
    }

    /* A REL DRAWN WHERE IT SITS (ObjmtronUISerializer.generateRel): its sides through the nested renderers and a type
       side by its name, as an instruction's argument names one; a domain that is itself a rel wrapped and a range not
       (=> reads to the right, so a walk reads as the path it is); a typed, pointed or addressed rel wrapped whole, its
       name and point before it and its span and address after it */
    generateRel(rel, depth, anchor) {
        if (!this.beginWrite(rel)) {
            this.sb += 'noobj';
            return this.sb;
        }
        try {
            const [first, second] = rel.js;
            const wrapped = !(rel.tid != null && rel.tid.toString() === 'rel') || rel.vid != null;
            this.sb += this.handleTID(rel) + (wrapped ? '(' : '');
            this.generateRelSide(first, depth, anchor, true);
            this.sb += '=>';
            this.generateRelSide(second, depth, anchor, false);
            this.sb += (wrapped ? ')' : '') + this.handleSpan(rel) + this.handleVID(rel);
            return this.sb;
        } finally {
            this.endWrite();
        }
    }

    generateRelSide(side, depth, anchor, domain) {
        if (domain && side.isRel()) {
            this.sb += '(';
            this.generateRel(side, depth, anchor);
            this.sb += ')';
        } else if (side.isType()) this.renderInstArg(depth, anchor, side);
        else this.renderValue(depth, anchor, side);
    }

    generateInst(inst, depth, drawJavaBody) {
        const name = inst.name() ? inst.name().toString() : '';
        if (inst.isNoObj() || inst.tid == null || inst.name().name().startsWith('auto') || name === FROM_INST_TID) {
            if (inst.isNoObj() || !this.beginWrite(inst)) this.sb += 'noobj';
            else {
                try {
                    this.generateInstBody(inst, depth + 1);
                } finally {
                    this.endWrite();
                }
            }
            return this.sb;
        }
        if (!this.beginWrite(inst)) {
            this.sb += 'noobj';
            return this.sb;
        }
        try {
            this.sb += this.generateInstHead(inst) + '(';
            /* named arguments are their entries, each the key=>value rel a rec's elements() are */
            const named = inst.args() != null && inst.args().isRec() ? inst.args() : null;
            const args = inst.args() == null || inst.args().isNoObj() ? [] : named ? [...named.js] : inst.args().js;
            if (args.length > 0) {
                const nested = args.length >= 2 && this.lineWidth() + this.argsWidth(args, named && named.keySpellings) > CODE_LINE_WIDTH;
                const indent = nested ? this.lineWidth() : 0;
                args.forEach((arg, index) => {
                    if (nested && index > 0) this.sb += '\n' + ' '.repeat(indent);
                    if (named) this.keyedArg(arg, named.keySpellings, depth + 1, this.lineWidth());
                    else if (arg.isRel()) {
                        /* a positional rel is wrapped, as instArguments wraps it: bare, start(a=>b) reads as a keyed call */
                        this.sb += '(';
                        this.renderInstArg(depth + 1, this.lineWidth(), arg);
                        this.sb += ')';
                    } else this.renderInstArg(depth + 1, this.lineWidth(), arg);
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

    /* A SUGAR OR A BODILESS FORM, as the plain writer draws it (ObjmtronSerializer.generateInstBody) with this writer's
       head and arguments: a pointer, *a and !a are their sugar when they carry no coefficient, and canonical when they
       do ({2}auto_from(a)) */
    generateInstBody(inst, depth) {
        const tid = inst.tid;
        const name = tid == null ? '' : tid.basePath().toString();
        const sugar = tid != null && tid.s().isOne() && tid.p().isOne();
        if (tid == null) {
            this.sb += 'inst';
            this.renderInstArg(depth + 1, this.lineIndent(), inst.arg(0));
        } else if (sugar && name === AUTO_FROM_INST_TID) {
            this.sb += '!*';
            this.renderInstArg(depth + 1, this.lineIndent(), inst.arg(0));
        } else if (sugar && name === AUTO_AT_INST_TID && inst.arg(1).isNoObj()) {
            this.sb += '!@';
            this.renderInstArg(depth + 1, this.lineIndent(), inst.arg(0));
        } else if (sugar && name === AUTO_INST_TID) {
            this.sb += '!';
            this.renderInstArg(depth + 1, this.lineIndent(), inst.arg(0));
        } else if (sugar && name === FROM_INST_TID) {
            this.sb += '*' + fromTyping(tid);
            this.renderInstArg(depth + 1, this.lineIndent(), inst.arg(0));
        } else {
            const body = inst.f() == null || inst.isLambda() ? '' : '{' + writeMtron(inst.f()) + '}';
            this.sb += this.generateInstHead(inst) + this.instArguments(inst, depth) + body + this.handleVID(inst);
        }
        this.cleanEnding();
    }

    /* the parenthesized arguments, each drawn on its own buffer (a positional rel wrapped, as a keyed one would read) */
    instArguments(inst, depth) {
        const args = inst.args();
        const items = args == null || args.isNoObj() ? [] : args.isRec() ? [...args.js] : args.js;
        return '(' + items.map((item) => {
            const scratch = this.fresh();
            if (Array.isArray(item)) scratch.keyedArg(item, args.keySpellings, depth + 1, 0);
            else scratch.renderInstArg(depth + 1, 0, item);
            scratch.cleanEnding();
            return args.isLst() && item.isRel() ? '(' + scratch.sb + ')' : scratch.sb;
        }).join(',') + ')';
    }

    renderInstArg(depth, anchor, arg) {
        if (arg.isRec()) this.generateRec(arg, depth, anchor);
        else if (arg.isLst() && !arg.isObjs()) this.generateLst(arg, depth, anchor);
        else if (arg.isType()) this.sb += (arg.vid || arg.tid).toString() + '::T';
        else if (arg.isRel()) this.generateRel(arg, depth, anchor);
        else this.writeClip(arg);
    }

    /* one instruction drawn as though it begins at column `start`, the column its arguments break against */
    generateInstText(inst, depth, start) {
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
        if (inst.isLambda()) {
            if (drawJavaBody) this.sb += '{<j>}';
            return;
        }
        const parts = body.isCode() ? body.insts() : body.isInst() ? [body] : null;
        if (parts == null) {
            this.sb += '{' + writeMtron(body) + '}';
            return;
        }
        const indent = this.lineIndent() + CODE_INDENT;
        const width = CODE_LINE_WIDTH;
        const inline = [];
        let column = this.lineWidth() + 1;
        let fits = true;
        for (let i = 0; i < parts.length; i++) {
            const text = this.generateInstText(parts[i], depth + 1, column);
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
            let text = this.generateInstText(parts[i], depth + 1, start);
            if (text === '') continue;
            const firstLine = text.includes('\n') ? text.slice(0, text.indexOf('\n')) : text;
            if (onLine > 0 && (ended || text.includes('\n') || column + firstLine.length + (i < parts.length - 1 ? 1 : 2) > width)) {
                this.sb += '\n' + ' '.repeat(indent);
                column = indent;
                onLine = 0;
                start = indent;
                text = this.generateInstText(parts[i], depth + 1, start);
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

    /* a rec or lst breaks when it holds two entries or more and its plain spelling reads wider than the threshold */
    isNested(poly) {
        const count = poly.isRec() ? poly.js.size : poly.js.length;
        return count >= 2 && writeMtron(poly, LAYOUT_FORM).length > NESTED_STRING_THRESHOLD;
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
            this.sb += this.handleTID(poly);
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
            this.sb += this.handleVID(poly);
        } finally {
            this.endWrite();
        }
    }

    generateLst(lst, depth, anchor) {
        this.generateEntries(lst, depth, anchor, '[,]', lst.js, (v, childDepth, childAnchor) => this.renderValue(childDepth, childAnchor, v));
    }

    generateRec(rec, depth, anchor) {
        this.generateEntries(rec, depth, anchor, '[=>]', [...rec.js], ([k, v], childDepth, childAnchor) => {
            this.sb += writeRecKey(k, rec.keySpellings) + '=>';
            this.renderRecValue(childDepth, childAnchor, v);
        });
    }

    /* A REL IN A REC IS DRAWN IN PARENS (ObjmtronUISerializer.renderRecValue, Marko 2026-12-19): inside [ ] a bare arrow
       is a rec's, so a plain rel that is a rec's value, or a member of the bag that is one, is drawn (b=>c) */
    renderRecValue(depth, anchor, v) {
        if (bareRel(v)) {
            this.sb += '(';
            this.generateRel(v, depth, anchor);
            this.sb += ')';
        } else if (v.isObjs()) this.generateObjs(v, depth, anchor, true);
        /* a type a rec holds is drawn by its name, as a rel's side is, but a base type refined without a name of its own
           is drawn whole (ObjmtronUISerializer.renderRecValue) */
        else if (v.isType() && !(isBaseType(v) && (v.hasPredicate() || v.hasConstructor() || v.declaredInsts().length > 0)))
            this.renderInstArg(depth, anchor, v);
        else this.renderValue(depth, anchor, v);
    }

    /* a stream draws on one line, its members at the stream's own anchor, a bare rel among them in parens when the
       stream is a rec's value (renderRecValue) */
    generateObjs(objs, depth, anchor, inRec = false) {
        if (objs.js.length === 0 || !this.beginWrite(objs)) {
            this.sb += 'noobj';
            return;
        }
        try {
            this.sb += '{';
            objs.js.forEach((v, index) => {
                if (index > 0) this.sb += ',';
                if (inRec && bareRel(v)) {
                    this.sb += '(';
                    this.generateRel(v, depth, anchor);
                    this.sb += ')';
                } else this.renderValue(depth, anchor, v);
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
        else if (v.isType()) this.generateType(v, depth);
        else if (v.isRel()) this.generateRel(v, depth, anchor);
        else this.writeClip(v);
    }

    /* A TYPE: its name, then its predicate as a rec of its place breaks, then its constructor and the instructions it
       declares, then the address it is registered at when that is another (ObjmtronSerializer.generateType) */
    generateType(type, depth) {
        const name = type.tid;
        if (!name.s().isOne()) this.sb += '{' + name.s().toString() + '}';
        const spanless = name.s(cInt.ONE());
        const unpointed = spanless.p(cInt.ONE());
        if (unpointed.machine().length > 0) this.sb += '<' + spanless.toString() + '>';
        else if (spanless.p().isOne() || requiresQuoting(unpointed)) this.sb += wrapUri(spanless);
        else this.sb += wrapUri(unpointed) + '{' + spanless.p().toString() + '}';
        this.sb += '::T';
        const declared = type.declaredInsts();
        if ((type.hasPredicate() || type.hasConstructor() || declared.length) && this.beginWrite(type)) {
            try {
                if (type.hasPredicate()) {
                    if (type.isIsaPredicate()) {
                        this.sb += '[?';
                        this.renderInstArg(depth, this.lineIndent(), type.isPredicateObj());
                    } else this.sb += '[' + writeMtron(type.predicate());
                    this.sb += ']';
                }
                if (type.hasConstructor()) {
                    const scratch = this.fresh();
                    scratch.renderInstArg(depth, 0, type.ctor());
                    scratch.cleanEnding();
                    this.sb += (type.hasPredicate() ? '' : '[]') + '[' + scratch.sb + ']';
                }
                if (declared.length) {
                    if (!type.hasConstructor()) this.sb += (type.hasPredicate() ? '' : '[]') + '[]';
                    this.sb += '[';
                    declared.forEach((inst, index) => {
                        if (index > 0) this.sb += ',';
                        this.typeInstruction(inst, depth + 1);
                    });
                    this.sb += ']';
                }
            } finally {
                this.endWrite();
            }
        }
        if (type.vid != null && String(type.vid.basePath()) !== String(name.basePath())) this.sb += this.handleVID(type);
        return this.sb;
    }

    /* AN INSTRUCTION A TYPE DECLARES (ObjmtronSerializer.writeTypeInstruction): its head as the plain writer writes it,
       its arguments and body as this writer draws them, ? for no body and <j> for a lambda */
    typeInstruction(inst, depth) {
        this.sb += generateInstHead(inst, FULL_FORM, true) + this.instArguments(inst, depth) + '{';
        if (inst.f() == null) this.sb += '?';
        else if (inst.isLambda()) this.sb += '<j>';
        else this.renderInstArg(depth, this.lineIndent(), inst.f());
        this.sb += '}' + this.handleVID(inst);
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

/* whether a str's type names a language the machine's console highlights */
function isLanguage(str) {
    return LANGUAGES.has(str.tid ? str.tid.basePath().name() : '');
}

/* the text a person reads for an obj decoded from x-mtron+json (fromJSON), named through the machine's redirect */
function prettyPrint(obj, redirect = (id) => id) {
    return new UiWriter(redirect).write(obj);
}

export { prettyPrint, LANGUAGES };
